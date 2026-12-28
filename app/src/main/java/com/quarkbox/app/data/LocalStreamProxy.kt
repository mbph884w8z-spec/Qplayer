/*
 * MIT License
 *
 * Copyright (c) 2026 Kaora (hongyanmo)
 *
 * Adapted from https://github.com/hongyanmo/QuarkBox (commit 4c600cc,
 * android-native/app/src/main/java/com/quarkbox/app/data/LocalStreamProxy.kt).
 * See THIRD_PARTY_NOTICES/QuarkBox-UPSTREAM-LICENSE for the full MIT license text.
 *
 * Local modifications:
 * - Omitted ExternalPlayerLauncher.
 * - Fixed diskAvailable flag update so HTTP fetch failures (data == null) do not disable disk spooling.
 * - Replaced 1.2s reset throughput window with RollingRateMeter (true 5s sliding window average Mbps).
 * - Dropped activeConcurrency directly to MIN_CONCURRENCY (2) on HTTP 429/503 throttling.
 * - Added internal test hooks for deterministic JVM unit testing (production defaults unchanged).
 */
package com.quarkbox.app.data

import com.quarkbox.app.player.RollingRateMeter
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.random.Random

/**
 * Built-in zero-privilege localhost multi-connection HTTP Range streaming accelerator for Android / Android TV.
 * Turns throttled single-connection Quark direct URLs into adaptive multi-connection 1MB streams
 * with streaming-first-chunk, straggler hedging, instant seek preemption, disk chunk pooling,
 * strict 206/Content-Range validation, and expired-URL auto-renewal.
 */
object LocalStreamProxy {
    internal const val CHUNK_SIZE = 1 * 1024 * 1024L // 1 MB default bounded Range chunks
    internal const val LARGE_TIER_CHUNK_SIZE = 2 * 1024 * 1024L // 2 MB chunks for 1GB/2GB disk tiers
    internal const val MIN_CONCURRENCY = 2
    internal const val BASE_CONCURRENCY = 6
    internal const val MAX_CONCURRENCY = 10
    internal const val MAX_RAM_CHUNKS = 32
    internal const val MAX_DISK_CHUNKS = 288
    internal const val DEFAULT_DISK_BUDGET_BYTES = MAX_DISK_CHUNKS * CHUNK_SIZE
    internal const val LARGE_JUMP_INVALIDATE_CHUNKS = 16L
    private const val MIN_FREE_BYTES = 256L * 1024 * 1024
    private const val LARGE_TIER_MIN_FREE_BYTES = 512L * 1024 * 1024
    private const val LARGE_STREAM = 2L * 1024 * 1024 * 1024
    private const val MAX_ACTIVE_STREAMS = 4
    private const val DEFAULT_HEDGE_DELAY_MS = 2200L
    private const val DEFAULT_BACKOFF_HEDGE_DELAY_MS = 6000L
    private const val DEFAULT_BACKOFF_DURATION_MS = 20_000L
    private const val DEFAULT_REFRESH_DEBOUNCE_MS = 15_000L

    data class ActivePrecacheSnapshot(
        val diskEnabled: Boolean = false,
        val diskBudgetBytes: Long = 0L,
        val diskUsedBytes: Long = 0L,
        val bufferedAheadBytes: Long = 0L,
        val windowTargetBytes: Long = 0L,
        val windowFull: Boolean = false,
        val inFlightCount: Int = 0
    )

    // Internal hooks for deterministic JVM unit tests (null in production).
    @Volatile internal var testHttpClient: OkHttpClient? = null
    @Volatile internal var testHedgeDelayMs: Long? = null
    @Volatile internal var testBackoffHedgeDelayMs: Long? = null
    @Volatile internal var testRetryDelays: LongArray? = null
    @Volatile internal var testMinFreeBytes: Long? = null
    @Volatile internal var testRefreshDebounceMs: Long? = null
    @Volatile internal var testBackoffDurationMs: Long? = null

    private fun effectiveHttp(): OkHttpClient = testHttpClient ?: http
    private fun effectiveHedgeDelayMs(): Long = testHedgeDelayMs ?: DEFAULT_HEDGE_DELAY_MS
    private fun effectiveBackoffHedgeDelayMs(): Long = testBackoffHedgeDelayMs ?: DEFAULT_BACKOFF_HEDGE_DELAY_MS
    private fun effectiveRetryDelays(): LongArray = testRetryDelays ?: retryDelays
    private fun effectiveMinFreeBytes(entry: StreamEntry? = null): Long =
        testMinFreeBytes ?: if ((entry?.diskBudgetBytes ?: 0L) >= 512L * 1024 * 1024) LARGE_TIER_MIN_FREE_BYTES else MIN_FREE_BYTES
    private fun effectiveRefreshDebounceMs(): Long = testRefreshDebounceMs ?: DEFAULT_REFRESH_DEBOUNCE_MS
    private fun effectiveBackoffDurationMs(): Long = testBackoffDurationMs ?: DEFAULT_BACKOFF_DURATION_MS

    private class ChunkStreamSink(
        private val out: OutputStream,
        startOffset: Int,
        private val maxRelPos: Int
    ) {
        @Volatile var committedOffset: Int = startOffset
        @Volatile var active: Boolean = true
        @Volatile var aborted: Boolean = false
        private val lock = Any()

        fun emit(chunkRelPos: Int, buf: ByteArray, count: Int) {
            if (!active || aborted || count <= 0 || chunkRelPos >= maxRelPos) return
            synchronized(lock) {
                if (!active || aborted) return
                if (chunkRelPos > committedOffset) return
                val endAvail = minOf(chunkRelPos + count, maxRelPos)
                if (endAvail > committedOffset) {
                    val from = maxOf(chunkRelPos, committedOffset)
                    val writeCount = endAvail - from
                    val bufOff = from
                    if (writeCount > 0 && bufOff >= 0 && bufOff + writeCount <= buf.size) {
                        try {
                            out.write(buf, bufOff, writeCount)
                            out.flush()
                            committedOffset = endAvail
                        } catch (_: Exception) {
                            aborted = true
                            active = false
                        }
                    }
                }
            }
        }

        fun finish(): Int {
            synchronized(lock) {
                active = false
                return committedOffset
            }
        }
    }

    private class InFlightItem {
        val aborted = AtomicBoolean(false)
        var readers = 0
        var independent = false
        @Volatile var isPriority: Boolean = false
        @Volatile var sink: ChunkStreamSink? = null
        @Volatile var future: Future<ByteArray?>? = null
        @Volatile var primaryCall: Call? = null
        @Volatile var hedgeCall: Call? = null
        fun cancelNow() {
            aborted.set(true)
            runCatching { primaryCall?.cancel() }
            runCatching { hedgeCall?.cancel() }
            runCatching { future?.cancel(true) }
        }
    }

    private class StreamEntry(
        val token: String,
        @Volatile var remoteUrl: String,
        @Volatile var cookie: String,
        val userAgent: String,
        val referer: String,
        val origin: String,
        @Volatile var contentType: String,
        @Volatile var totalSize: Long,
        val diskBudgetBytes: Long,
        val chunkSize: Long,
        val refreshUrl: (suspend () -> String?)?,
        val refreshAuth: (suspend () -> Pair<String, String>?)?
    ) {
        val createdAtMs = System.currentTimeMillis()
        val maxDiskChunks: Int = if (diskBudgetBytes > 0L) {
            (diskBudgetBytes / chunkSize).coerceAtLeast(1L).coerceAtMost(4096L).toInt()
        } else 0
        @Volatile var lastReadChunk = -1L
        var readerId = -1L
        var prefetchAhead = computePrefetchAhead(totalSize, maxDiskChunks)
        var activeConcurrency = if (totalSize > LARGE_STREAM) 8 else BASE_CONCURRENCY
        var fastChunkStreak = 0
        @Volatile var backoffUntilMs = 0L
        @Volatile var retryAfterUntilMs = 0L
        var lastRefreshMs = 0L
        var authVersion = 0L
        val refreshLock = Any()
        val probeLock = Any()
        val probe = InFlightItem()
        val cancelled = AtomicBoolean(false)
        val lock = Any()
        val chunks = LinkedHashMap<Long, ByteArray>(MAX_RAM_CHUNKS, 0.75f, true)
        @Volatile var diskGeneration = 0
        @Volatile var diskDir: File? = if (diskBudgetBytes > 0L) cacheRoot?.let { File(it, token) } else null
        val diskLock = Any()
        val disk = LinkedHashMap<Long, Int>(maxDiskChunks.coerceIn(16, 512), 0.75f, true)
        var diskUsedBytes: Long = 0L
        var diskAvailable = diskBudgetBytes > 0L && diskDir != null
        val failedPrefetch = HashSet<Long>()
        val inFlight = HashMap<Long, InFlightItem>()
    }

    private fun computePrefetchAhead(totalSize: Long, maxDiskChunks: Int): Long {
        if (maxDiskChunks <= 0) return (MAX_RAM_CHUNKS - 1).toLong()
        return if (maxDiskChunks > MAX_DISK_CHUNKS) {
            maxDiskChunks.toLong()
        } else {
            val base = if (totalSize > LARGE_STREAM) 192L else 96L
            minOf(base, maxDiskChunks.toLong())
        }
    }

    private val clientPool = Executors.newCachedThreadPool()
    private val fetchPool = Executors.newCachedThreadPool()
    private val http: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 24
        })
        .connectionPool(ConnectionPool(24, 90, TimeUnit.SECONDS))
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val entries = ConcurrentHashMap<String, StreamEntry>()
    private val startLock = Any()
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var boundPort: Int = 0

    @Volatile private var cacheRoot: File? = null
    @Volatile private var activeEntry: StreamEntry? = null
    private val readerIds = AtomicLong()
    private val contentRange = Regex("""bytes (\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE)
    private val retryDelays = longArrayOf(400L, 900L, 1800L, 3200L)

    // True 5-second sliding window throughput meter (shared across proxy workers).
    private val rateMeter = RollingRateMeter(windowMs = RollingRateMeter.DEFAULT_WINDOW_MS)

    fun initCacheDir(cacheDir: File) {
        val root = File(cacheDir, "qb_stream_cache")
        runCatching {
            if (!root.isDirectory && !root.mkdirs()) return
            val stale = root.listFiles().orEmpty()
            cacheRoot = root
            clientPool.execute { stale.forEach { runCatching { it.deleteRecursively() } } }
        }
    }

    fun isProxyUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val port = boundPort
        return port > 0 && url.startsWith("http://127.0.0.1:$port/s/")
    }

    val currentBufferedAheadBytes: Long
        get() {
            val entry = activeEntry ?: return 0L
            synchronized(entry.lock) {
                if (entry.cancelled.get() || entry.lastReadChunk < 0 || entry.totalSize <= 0L) return 0L
                val ahead = if (entry.diskAvailable && entry.maxDiskChunks > 0) entry.prefetchAhead else (MAX_RAM_CHUNKS - 1L)
                val lastIdx = minOf((entry.totalSize - 1L) / entry.chunkSize, entry.lastReadChunk + ahead)
                var bytes = 0L
                for (idx in entry.lastReadChunk + 1..lastIdx) {
                    if (idx !in entry.chunks && idx !in entry.disk) break
                    bytes += minOf(entry.chunkSize, entry.totalSize - idx * entry.chunkSize)
                }
                return bytes
            }
        }

    fun activePrecacheSnapshot(): ActivePrecacheSnapshot {
        val entry = activeEntry ?: return ActivePrecacheSnapshot()
        synchronized(entry.lock) {
            if (entry.cancelled.get() || entry.lastReadChunk < 0 || entry.totalSize <= 0L) {
                return ActivePrecacheSnapshot(
                    diskEnabled = entry.diskAvailable && entry.maxDiskChunks > 0,
                    diskBudgetBytes = entry.diskBudgetBytes,
                    diskUsedBytes = entry.diskUsedBytes
                )
            }
            val diskEnabled = entry.diskAvailable && entry.maxDiskChunks > 0
            val ahead = if (diskEnabled) entry.prefetchAhead else (MAX_RAM_CHUNKS - 1L)
            val lastIdx = minOf((entry.totalSize - 1L) / entry.chunkSize, entry.lastReadChunk + ahead)
            var contiguousAhead = 0L
            var targetWindowBytes = 0L
            var missingInWindow = false
            for (idx in entry.lastReadChunk + 1..lastIdx) {
                val len = minOf(entry.chunkSize, entry.totalSize - idx * entry.chunkSize)
                targetWindowBytes += len
                val cached = idx in entry.chunks || idx in entry.disk
                if (cached && !missingInWindow) {
                    contiguousAhead += len
                } else if (!cached) {
                    missingInWindow = true
                }
            }
            val windowFull = !missingInWindow && entry.inFlight.isEmpty()
            return ActivePrecacheSnapshot(
                diskEnabled = diskEnabled,
                diskBudgetBytes = entry.diskBudgetBytes,
                diskUsedBytes = entry.diskUsedBytes,
                bufferedAheadBytes = contiguousAhead,
                windowTargetBytes = targetWindowBytes,
                windowFull = windowFull,
                inFlightCount = entry.inFlight.size
            )
        }
    }

    /**
     * Ensures background sliding-window prefetch is running (e.g. when player is paused),
     * filling up to the active tier's window ceiling and stopping automatically once full.
     */
    fun ensurePrefetchRunning(proxyUrlOrToken: String? = null) {
        val entry = if (proxyUrlOrToken.isNullOrBlank()) activeEntry else entries[extractToken(proxyUrlOrToken)]
        if (entry == null || entry.cancelled.get()) return
        val cur = entry.lastReadChunk
        if (cur >= 0L) {
            fetchPool.execute { triggerPrefetch(entry, cur) }
        }
    }

    /** Total bytes currently stored on disk under the proxy precache root directory. */
    fun currentDiskCacheUsageBytes(): Long {
        val root = cacheRoot ?: return 0L
        return runCatching { dirSizeBytes(root) }.getOrDefault(0L)
    }

    private fun dirSizeBytes(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles().orEmpty().sumOf { dirSizeBytes(it) }
    }

    /**
     * Deletes all disk precache files immediately (used by Settings "清除预缓存").
     * Active stream entries stay alive but rotate to a clean disk generation.
     * @return freed bytes count
     */
    fun clearAllDiskCache(): Long {
        val before = currentDiskCacheUsageBytes()
        for (entry in entries.values) {
            val oldDir = synchronized(entry.lock) {
                entry.disk.clear()
                entry.diskUsedBytes = 0L
                val prev = entry.diskDir
                if (entry.diskBudgetBytes > 0L && cacheRoot != null) {
                    entry.diskGeneration++
                    entry.diskDir = File(cacheRoot, "${entry.token}_g${entry.diskGeneration}")
                }
                prev
            }
            if (oldDir != null) {
                synchronized(entry.diskLock) {
                    runCatching { oldDir.deleteRecursively() }
                }
            }
        }
        val root = cacheRoot
        if (root != null && root.isDirectory) {
            root.listFiles().orEmpty().forEach { child ->
                runCatching { child.deleteRecursively() }
            }
        }
        val after = currentDiskCacheUsageBytes()
        return (before - after).coerceAtLeast(0L)
    }

    val isThrottled: Boolean
        get() = System.currentTimeMillis() < (activeEntry?.backoffUntilMs ?: 0L)

    val currentSpeedBytesPerSec: Double
        get() = rateMeter.bytesPerSec()

    val currentSpeedMbps: Double
        get() = rateMeter.mbps()

    fun resetActiveSpeedWindow() {
        rateMeter.reset()
    }

    /**
     * Refreshes remoteUrl and cookie in-place without unregistering the stream
     * or clearing RAM/disk chunk caches. Safe to call off the main thread.
     */
    fun refreshStreamAuth(proxyUrlOrToken: String, forceBypassDebounce: Boolean = false): Boolean {
        val entry = entries[extractToken(proxyUrlOrToken)] ?: return false
        if (entry.cancelled.get()) return false
        if (entry.refreshAuth == null && entry.refreshUrl == null) return false
        synchronized(entry.refreshLock) {
            if (entry.cancelled.get()) return false
            if (!forceBypassDebounce &&
                System.currentTimeMillis() - entry.lastRefreshMs < effectiveRefreshDebounceMs()
            ) {
                return false
            }
            val auth = runBlocking {
                entry.refreshAuth?.invoke() ?: entry.refreshUrl?.invoke()?.let { it to entry.cookie }
            } ?: return false
            if (auth.first.isBlank()) return false
            synchronized(entry.lock) {
                entry.remoteUrl = auth.first
                entry.cookie = auth.second
                entry.authVersion++
                entry.lastRefreshMs = System.currentTimeMillis()
                entry.failedPrefetch.clear()
            }
            return true
        }
    }

    internal fun activeConcurrencyFor(proxyUrlOrToken: String): Int {
        val token = extractToken(proxyUrlOrToken)
        val entry = entries[token] ?: return 0
        return synchronized(entry.lock) { entry.activeConcurrency }
    }

    internal fun isDiskAvailableFor(proxyUrlOrToken: String): Boolean {
        val token = extractToken(proxyUrlOrToken)
        val entry = entries[token] ?: return false
        return synchronized(entry.lock) { entry.diskAvailable }
    }

    internal fun diskChunkCountFor(proxyUrlOrToken: String): Int {
        val token = extractToken(proxyUrlOrToken)
        val entry = entries[token] ?: return 0
        return synchronized(entry.lock) { entry.disk.size }
    }

    internal fun lastReadChunkFor(proxyUrlOrToken: String): Long {
        val token = extractToken(proxyUrlOrToken)
        val entry = entries[token] ?: return -1L
        return synchronized(entry.lock) { entry.lastReadChunk }
    }

    internal fun currentRemoteUrlFor(proxyUrlOrToken: String): String? {
        val token = extractToken(proxyUrlOrToken)
        return entries[token]?.remoteUrl
    }

    @Synchronized
    internal fun resetForTests() {
        entries.keys.toList().forEach { unregisterStream(it) }
        activeEntry = null
        rateMeter.reset()
        testHttpClient = null
        testHedgeDelayMs = null
        testBackoffHedgeDelayMs = null
        testRetryDelays = null
        testMinFreeBytes = null
        testRefreshDebounceMs = null
        testBackoffDurationMs = null
    }

    private fun extractToken(proxyUrlOrToken: String): String =
        proxyUrlOrToken.substringBefore('?').substringAfterLast('/').substringBefore('.')

    private fun ensureStarted(): Int {
        if (boundPort > 0 && serverSocket?.isClosed == false) return boundPort
        synchronized(startLock) {
            if (boundPort > 0 && serverSocket?.isClosed == false) return boundPort
            val ss = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
            serverSocket = ss
            boundPort = ss.localPort
            clientPool.execute { acceptLoop(ss) }
            return boundPort
        }
    }

    internal fun diskGenerationFor(proxyUrlOrToken: String): Int {
        val token = extractToken(proxyUrlOrToken)
        return entries[token]?.diskGeneration ?: 0
    }

    internal fun diskUsedBytesFor(proxyUrlOrToken: String): Long {
        val token = extractToken(proxyUrlOrToken)
        val entry = entries[token] ?: return 0L
        return synchronized(entry.lock) { entry.diskUsedBytes }
    }

    internal fun inFlightCountFor(proxyUrlOrToken: String): Int {
        val token = extractToken(proxyUrlOrToken)
        val entry = entries[token] ?: return 0
        return synchronized(entry.lock) { entry.inFlight.size }
    }

    @Synchronized
    fun unregisterStream(proxyUrlOrToken: String) {
        val token = extractToken(proxyUrlOrToken)
        val entry = entries.remove(token) ?: return
        entry.cancelled.set(true)
        if (activeEntry === entry) {
            activeEntry = entries.values.maxByOrNull { it.createdAtMs }
            rateMeter.reset()
        }
        val pending = synchronized(entry.lock) {
            entry.chunks.clear()
            entry.disk.clear()
            entry.diskUsedBytes = 0L
            entry.inFlight.values.toList().also { entry.inFlight.clear() }
        }
        entry.probe.cancelNow()
        pending.forEach { it.cancelNow() }
        val dirsToDelete = buildList {
            entry.diskDir?.let { add(it) }
            cacheRoot?.listFiles { f -> f.name == entry.token || f.name.startsWith("${entry.token}_g") }
                ?.forEach { add(it) }
        }.distinctBy { it.absolutePath }
        clientPool.execute {
            synchronized(entry.diskLock) {
                dirsToDelete.forEach { runCatching { it.deleteRecursively() } }
            }
        }
    }

    @Synchronized
    fun registerStream(
        remoteUrl: String,
        cookie: String,
        userAgent: String,
        referer: String,
        origin: String,
        knownSize: Long = 0L,
        ext: String = "mkv",
        refreshUrl: (suspend () -> String?)? = null,
        refreshAuth: (suspend () -> Pair<String, String>?)? = null,
        isExternal: Boolean = false,
        diskBudgetBytes: Long = DEFAULT_DISK_BUDGET_BYTES,
        chunkSizeBytes: Long = if (diskBudgetBytes >= 512L * 1024 * 1024) LARGE_TIER_CHUNK_SIZE else CHUNK_SIZE
    ): String {
        val port = ensureStarted()
        while (entries.size >= MAX_ACTIVE_STREAMS) {
            val oldest = entries.values.minByOrNull { it.createdAtMs } ?: break
            unregisterStream(oldest.token)
        }
        val cleanExt = ext.trim().trimStart('.').lowercase().takeIf { it.isNotEmpty() && it.length <= 6 } ?: "mkv"
        val token = UUID.randomUUID().toString().replace("-", "").take(14)
        val safeChunkSize = chunkSizeBytes.coerceAtLeast(256L * 1024L)
        val safeDiskBudget = diskBudgetBytes.coerceAtLeast(0L)
        val entry = StreamEntry(
            token = token,
            remoteUrl = remoteUrl,
            cookie = cookie,
            userAgent = userAgent.ifBlank { QuarkClient.PC_CLIENT_UA },
            referer = referer.ifBlank { "https://pan.quark.cn/" },
            origin = origin,
            contentType = guessContentType(cleanExt),
            totalSize = if (knownSize > 0L) knownSize else -1L,
            diskBudgetBytes = safeDiskBudget,
            chunkSize = safeChunkSize,
            refreshUrl = refreshUrl,
            refreshAuth = refreshAuth
        )
        entries[token] = entry
        if (!isExternal) {
            activeEntry = entry
            rateMeter.reset()
        }
        return "http://127.0.0.1:$port/s/$token.$cleanExt"
    }

    private fun guessContentType(ext: String): String = when (ext) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "ts", "m2ts" -> "video/mp2t"
        "mov" -> "video/quicktime"
        else -> "application/octet-stream"
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (!ss.isClosed) {
            try {
                val sock = ss.accept()
                sock.tcpNoDelay = true
                sock.sendBufferSize = 512 * 1024
                val readerId = readerIds.incrementAndGet()
                clientPool.execute { handleClient(sock, readerId) }
            } catch (_: Exception) {
                if (ss.isClosed) break
            }
        }
    }

    private fun handleClient(sock: Socket, readerId: Long) {
        sock.use { s ->
            try {
                val input = BufferedInputStream(s.getInputStream(), 8192)
                val out = s.getOutputStream()
                val headerBlock = readHeaders(input)
                if (headerBlock.isBlank()) return
                val lines = headerBlock.split("\r\n").filter { it.isNotBlank() }
                if (lines.isEmpty()) return
                val parts = lines[0].split(' ')
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val path = parts[1].substringBefore('?')
                if (!path.startsWith("/s/")) {
                    writeStatus(out, 404, "Not Found")
                    return
                }
                val token = path.removePrefix("/s/").substringBefore('.')
                val entry = entries[token]
                if (entry == null) {
                    writeStatus(out, 404, "Stream Expired")
                    return
                }

                var rangeHdr: String? = null
                for (i in 1 until lines.size) {
                    val colon = lines[i].indexOf(':')
                    if (colon > 0 && lines[i].substring(0, colon).trim().equals("Range", ignoreCase = true)) {
                        rangeHdr = lines[i].substring(colon + 1).trim()
                        break
                    }
                }

                if (entry.totalSize <= 0L && !probeSize(entry)) {
                    writeStatus(out, 502, "Upstream Error")
                    return
                }

                val total = entry.totalSize
                var rangeStart = 0L
                var rangeEnd = total - 1L
                var isRange = false

                if (!rangeHdr.isNullOrBlank() && rangeHdr.lowercase().startsWith("bytes=")) {
                    val spec = rangeHdr.substring(6).substringBefore(',').trim()
                    val dash = spec.indexOf('-')
                    if (dash >= 0) {
                        val sPart = spec.substring(0, dash).trim()
                        val ePart = spec.substring(dash + 1).trim()
                        if (sPart.isEmpty() && ePart.isNotEmpty()) {
                            val suf = ePart.toLongOrNull() ?: 0L
                            if (suf > 0L) {
                                rangeStart = (total - suf).coerceAtLeast(0L)
                                rangeEnd = total - 1L
                                isRange = true
                            }
                        } else {
                            val st = sPart.toLongOrNull()
                            if (st != null) {
                                rangeStart = st
                                isRange = true
                                val en = ePart.toLongOrNull()
                                rangeEnd = if (en != null) en.coerceAtMost(total - 1L) else (total - 1L)
                            }
                        }
                    }
                }

                if (rangeStart < 0L || rangeStart >= total || rangeEnd < rangeStart) {
                    out.write(
                        "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$total\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                            .toByteArray()
                    )
                    out.flush()
                    return
                }

                val contentLen = rangeEnd - rangeStart + 1L
                val head = buildString {
                    if (isRange) {
                        append("HTTP/1.1 206 Partial Content\r\n")
                        append("Content-Range: bytes $rangeStart-$rangeEnd/$total\r\n")
                    } else {
                        append("HTTP/1.1 200 OK\r\n")
                    }
                    append("Content-Type: ${entry.contentType}\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("Content-Length: $contentLen\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(head.toByteArray(Charsets.US_ASCII))
                out.flush()
                if (method == "HEAD") return

                // Metadata and tail Cues probes share the cache without stealing the playback window.
                val chunkSz = entry.chunkSize
                val probe = contentLen <= chunkSz / 2
                var pos = rangeStart
                while (pos <= rangeEnd && !entry.cancelled.get()) {
                    val chunkIdx = pos / chunkSz
                    val leading = preemptStaleOnJump(entry, chunkIdx, readerId, pos == rangeStart, probe)
                    val off = (pos - chunkIdx * chunkSz).toInt()
                    val chunkEndByte = minOf(total - 1L, chunkIdx * chunkSz + (chunkSz - 1L))
                    val maxRelPos = minOf(chunkEndByte - chunkIdx * chunkSz + 1L, rangeEnd - chunkIdx * chunkSz + 1L).toInt()
                    val sink = ChunkStreamSink(out, off, maxRelPos)

                    val data = getOrFetchChunk(entry, chunkIdx, leading, sink)
                    val writtenUpTo = sink.finish()
                    if (sink.aborted) break

                    if (data == null || data.isEmpty()) {
                        if (writtenUpTo > off) pos += (writtenUpTo - off)
                        break
                    }
                    val actualMax = minOf(maxRelPos, data.size)
                    if (writtenUpTo < actualMax) {
                        out.write(data, writtenUpTo, actualMax - writtenUpTo)
                    }
                    if (actualMax <= off) break
                    pos += (actualMax - off)
                }
                out.flush()
            } catch (_: Exception) {
                // Normal on player seek/close
            }
        }
    }

    private fun readHeaders(input: BufferedInputStream): String {
        val baos = ByteArrayOutputStream()
        var prev3 = 0
        var prev2 = 0
        var prev1 = 0
        while (baos.size() < 16384) {
            val b = input.read()
            if (b < 0) break
            baos.write(b)
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                return baos.toString("US-ASCII").dropLast(4)
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        return ""
    }

    private fun writeStatus(out: OutputStream, code: Int, msg: String) {
        runCatching {
            out.write("HTTP/1.1 $code $msg\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
        }
    }

    private fun buildRequest(entry: StreamEntry, start: Long, end: Long): Request =
        synchronized(entry.lock) {
            Request.Builder()
                .url(entry.remoteUrl)
                .tag(Long::class.javaObjectType, entry.authVersion)
                .header("Range", "bytes=$start-$end")
                .header("Accept-Encoding", "identity")
                .header("User-Agent", entry.userAgent)
                .header("Referer", entry.referer)
                .apply {
                    if (entry.origin.isNotBlank()) header("Origin", entry.origin)
                    if (entry.cookie.isNotBlank()) header("Cookie", entry.cookie)
                }.build()
        }

    private fun refresh(entry: StreamEntry, request: Request) {
        if (entry.refreshAuth == null && entry.refreshUrl == null) return
        synchronized(entry.refreshLock) {
            if (entry.cancelled.get() || Thread.currentThread().isInterrupted ||
                request.tag(Long::class.javaObjectType) != entry.authVersion ||
                System.currentTimeMillis() - entry.lastRefreshMs < effectiveRefreshDebounceMs()
            ) return
            val auth = runBlocking {
                entry.refreshAuth?.invoke() ?: entry.refreshUrl?.invoke()?.let { it to entry.cookie }
            } ?: return
            if (auth.first.isBlank()) return
            synchronized(entry.lock) {
                entry.remoteUrl = auth.first
                entry.cookie = auth.second
                entry.authVersion++
                entry.lastRefreshMs = System.currentTimeMillis()
            }
        }
    }

    private fun throttle(entry: StreamEntry, res: Response) {
        val now = System.currentTimeMillis()
        val retryMs = res.header("Retry-After")?.trim()?.toLongOrNull()?.coerceIn(0L, 10L)?.times(1000L)
            ?: res.headers.getDate("Retry-After")?.let { (it.time - now).coerceIn(0L, 10_000L) }
            ?: 0L
        synchronized(entry.lock) {
            entry.activeConcurrency = MIN_CONCURRENCY
            entry.fastChunkStreak = 0
            entry.retryAfterUntilMs = maxOf(entry.retryAfterUntilMs, now + retryMs)
            entry.backoffUntilMs = maxOf(entry.backoffUntilMs, now + effectiveBackoffDurationMs() + retryMs)
        }
    }

    private fun waitForRetry(entry: StreamEntry, item: InFlightItem, attempt: Int): Boolean {
        val delays = effectiveRetryDelays()
        val delay = if (attempt == 0) 0L else delays.getOrElse(attempt - 1) { delays.last() } + Random.nextLong(0L, 60L)
        val until = System.currentTimeMillis() + delay
        while (!entry.cancelled.get() && !item.aborted.get() && !Thread.currentThread().isInterrupted) {
            val left = maxOf(until, entry.retryAfterUntilMs) - System.currentTimeMillis()
            if (left <= 0L) return true
            Thread.sleep(minOf(100L, left))
        }
        return false
    }

    private fun probeSize(entry: StreamEntry): Boolean = synchronized(entry.probeLock) {
        if (entry.totalSize > 0) return true
        val item = entry.probe
        var previous429 = false
        for (attempt in 0 until 3) {
            if (!waitForRetry(entry, item, attempt)) break
            val req = buildRequest(entry, 0, 0)
            var status = 0
            runCatching {
                val call = effectiveHttp().newCall(req)
                item.primaryCall = call
                if (entry.cancelled.get()) return false
                call.execute().use { res ->
                    status = res.code
                    val size = when (status) {
                        206 -> {
                            val parts = contentRange.matchEntire(res.header("Content-Range").orEmpty())?.groupValues
                            if (parts == null || parts[1] != "0" || parts[2] != "0") return@use
                            parts[3].toLongOrNull()
                        }
                        200 -> res.header("Content-Length")?.toLongOrNull()
                        429, 503 -> {
                            throttle(entry, res)
                            null
                        }
                        else -> null
                    } ?: return@use
                    if (size <= 0L) return@use
                    res.header("Content-Type")?.takeIf { it.isNotBlank() }?.let { entry.contentType = it }
                    if (size > LARGE_STREAM) {
                        entry.prefetchAhead = computePrefetchAhead(size, entry.maxDiskChunks)
                        if (System.currentTimeMillis() >= entry.backoffUntilMs) entry.activeConcurrency = 8
                    }
                    entry.totalSize = size
                    return true
                }
                if (status == 403 || status == 410 || (status == 429 && previous429)) refresh(entry, req)
            }
            previous429 = status == 429
        }
        false
    }

    private fun preemptStaleOnJump(
        entry: StreamEntry,
        idx: Long,
        readerId: Long,
        first: Boolean,
        probe: Boolean
    ): Boolean {
        val stale = ArrayList<InFlightItem>()
        var invalidatedDiskDir: File? = null
        synchronized(entry.lock) {
            val prev = entry.lastReadChunk
            if (entry.cancelled.get() || readerId < entry.readerId) return false
            if (readerId != entry.readerId && prev >= 0 && (probe || (!first && idx <= prev))) return false
            entry.readerId = readerId
            entry.lastReadChunk = idx
            activeEntry = entry
            entry.failedPrefetch.removeAll { it <= idx || it > idx + entry.prefetchAhead }

            val jumpDist = if (prev >= 0) abs(idx - prev) else 0L
            val isLargeJumpOutsideCache = first && !probe && prev >= 0 &&
                jumpDist >= LARGE_JUMP_INVALIDATE_CHUNKS &&
                idx !in entry.chunks && idx !in entry.disk

            if (isLargeJumpOutsideCache) {
                // Large seek out of the cached sliding window: invalidate entire old window and re-fetch cleanly.
                rateMeter.reset()
                entry.chunks.clear()
                entry.disk.clear()
                entry.diskUsedBytes = 0L
                entry.failedPrefetch.clear()
                val oldDir = entry.diskDir
                if (entry.diskBudgetBytes > 0L && cacheRoot != null) {
                    entry.diskGeneration++
                    entry.diskDir = File(cacheRoot, "${entry.token}_g${entry.diskGeneration}")
                    entry.diskAvailable = true
                    invalidatedDiskDir = oldDir
                }
                val iterator = entry.inFlight.iterator()
                while (iterator.hasNext()) {
                    val (_, item) = iterator.next()
                    if (item.readers <= 1 && !item.independent) {
                        iterator.remove()
                        stale.add(item)
                    }
                }
            } else if (first && !probe && prev >= 0 && jumpDist > 4L) {
                rateMeter.reset()
                val iterator = entry.inFlight.iterator()
                while (iterator.hasNext()) {
                    val (key, item) = iterator.next()
                    if (key !in idx..idx + entry.prefetchAhead && item.readers <= 1 && !item.independent) {
                        iterator.remove()
                        stale.add(item)
                    }
                }
            }
        }
        stale.forEach { it.cancelNow() }
        if (invalidatedDiskDir != null) {
            val dirToRemove = invalidatedDiskDir
            clientPool.execute {
                synchronized(entry.diskLock) {
                    runCatching { dirToRemove.deleteRecursively() }
                }
            }
        }
        return true
    }

    private fun triggerPrefetch(entry: StreamEntry, currentChunk: Long) {
        synchronized(entry.lock) {
            if (entry.cancelled.get() || currentChunk < 0 || currentChunk != entry.lastReadChunk || entry.totalSize <= 0L) return
            val conc = if (System.currentTimeMillis() < entry.backoffUntilMs) MIN_CONCURRENCY
            else entry.activeConcurrency.coerceIn(MIN_CONCURRENCY, MAX_CONCURRENCY)
            val ahead = if (entry.diskAvailable && entry.maxDiskChunks > 0) entry.prefetchAhead else (MAX_RAM_CHUNKS - 1L)
            val last = minOf((entry.totalSize - 1) / entry.chunkSize, currentChunk + ahead)
            for (idx in currentChunk + 1..last) {
                if (entry.inFlight.size >= conc) break
                if (idx in entry.chunks || idx in entry.disk || idx in entry.inFlight || idx in entry.failedPrefetch) continue
                scheduleFetchLocked(entry, idx, null)
            }
        }
    }

    // Serialize disk writes and cleanup without holding the lock used by the stats UI.
    private fun spool(entry: StreamEntry, idx: Long, data: ByteArray, expectedGen: Int): Boolean {
        if (entry.diskBudgetBytes <= 0L || entry.maxDiskChunks <= 0) return false
        val dir = entry.diskDir ?: return false
        synchronized(entry.diskLock) {
            if (entry.cancelled.get() || entry.diskGeneration != expectedGen) return false
            if ((dir.parentFile?.usableSpace ?: 0L) < effectiveMinFreeBytes(entry)) return false
            if (!dir.isDirectory && !dir.mkdirs()) return false
            // Evict out-of-window or oldest chunks until within maxDiskChunks & diskBudgetBytes
            while (true) {
                val victim = synchronized(entry.lock) {
                    if (entry.diskGeneration != expectedGen) return false
                    val overCount = entry.disk.size >= entry.maxDiskChunks
                    val overBytes = entry.diskUsedBytes + data.size.toLong() > entry.diskBudgetBytes && entry.disk.isNotEmpty()
                    if (!overCount && !overBytes) null else {
                        entry.disk.keys.firstOrNull {
                            it < entry.lastReadChunk || it > entry.lastReadChunk + entry.prefetchAhead
                        } ?: entry.disk.keys.first()
                    }
                } ?: break
                val old = File(dir, "$victim.chk")
                if (!old.delete() && old.exists()) return false
                synchronized(entry.lock) {
                    val removedSize = entry.disk.remove(victim) ?: 0
                    entry.diskUsedBytes = (entry.diskUsedBytes - removedSize.toLong()).coerceAtLeast(0L)
                }
            }
            val tmp = File(dir, "$idx.tmp")
            try {
                tmp.writeBytes(data)
                if (entry.cancelled.get() || entry.diskGeneration != expectedGen ||
                    !tmp.renameTo(File(dir, "$idx.chk"))
                ) return false
                synchronized(entry.lock) {
                    if (!entry.cancelled.get() && entry.diskGeneration == expectedGen) {
                        val prevSize = entry.disk.put(idx, data.size) ?: 0
                        entry.diskUsedBytes = (entry.diskUsedBytes - prevSize.toLong() + data.size.toLong()).coerceAtLeast(0L)
                    }
                }
                return true
            } finally {
                tmp.delete()
            }
        }
    }

    private fun putRamLocked(entry: StreamEntry, idx: Long, data: ByteArray) {
        entry.chunks[idx] = data
        while (entry.chunks.size > MAX_RAM_CHUNKS) {
            val victim = entry.chunks.keys.firstOrNull {
                it in entry.disk || it <= entry.lastReadChunk || it > entry.lastReadChunk + MAX_RAM_CHUNKS - 1L
            } ?: entry.chunks.keys.first()
            entry.chunks.remove(victim)
        }
    }

    private fun cacheChunkLocked(entry: StreamEntry, idx: Long, item: InFlightItem, data: ByteArray?, expectedGen: Int) {
        val saved = data != null && !item.aborted.get() && entry.diskBudgetBytes > 0L &&
            runCatching { spool(entry, idx, data, expectedGen) }.getOrDefault(false)
        synchronized(entry.lock) {
            if (entry.inFlight[idx] !== item) return
            entry.inFlight.remove(idx)
            if (entry.cancelled.get() || item.aborted.get() || entry.diskGeneration != expectedGen) return
            if (data == null) {
                // Do not disable diskAvailable on HTTP fetch failures; only skip speculative requeue.
                if (!item.isPriority) entry.failedPrefetch.add(idx)
                return
            }
            entry.diskAvailable = if (entry.diskBudgetBytes > 0L) saved else false
            putRamLocked(entry, idx, data)
        }
        if (!entry.cancelled.get() && entry.lastReadChunk >= 0) {
            fetchPool.execute { triggerPrefetch(entry, entry.lastReadChunk) }
        }
    }

    private fun scheduleFetchLocked(entry: StreamEntry, idx: Long, sink: ChunkStreamSink?): InFlightItem {
        val start = idx * entry.chunkSize
        val end = minOf(entry.totalSize - 1, start + (entry.chunkSize - 1))
        val expectedGen = entry.diskGeneration
        val item = InFlightItem().apply {
            this.isPriority = sink != null
            this.sink = sink
        }
        entry.inFlight[idx] = item
        item.future = fetchPool.submit<ByteArray?> {
            var data: ByteArray? = null
            try {
                data = fetchSingleAttempt(entry, start, end, item)
                data
            } finally {
                cacheChunkLocked(entry, idx, item, data, expectedGen)
            }
        }
        return item
    }

    private fun getOrFetchChunk(entry: StreamEntry, idx: Long, leading: Boolean, sink: ChunkStreamSink): ByteArray? {
        val size = synchronized(entry.lock) {
            if (entry.cancelled.get()) return null
            entry.chunks[idx]?.let {
                if (leading) triggerPrefetch(entry, idx)
                return it
            }
            entry.disk[idx]
        }
        if (size != null) {
            val bytes = runCatching {
                val file = File(entry.diskDir, "$idx.chk")
                if (file.length() == size.toLong()) file.readBytes().takeIf { it.size == size } else null
            }.getOrNull()
            synchronized(entry.lock) {
                if (entry.cancelled.get()) return null
                if (bytes != null) {
                    putRamLocked(entry, idx, bytes)
                    if (leading) triggerPrefetch(entry, idx)
                    return bytes
                }
                entry.disk.remove(idx)
            }
        }
        val item = synchronized(entry.lock) {
            if (entry.cancelled.get()) return null
            entry.chunks[idx]?.let { return it }
            val task = entry.inFlight[idx] ?: scheduleFetchLocked(entry, idx, sink)
            task.isPriority = true
            task.readers++
            if (!leading) task.independent = true
            if (task.sink == null) task.sink = sink
            if (leading) triggerPrefetch(entry, idx)
            task
        }
        return try {
            item.future?.get()
        } catch (_: Exception) {
            null
        } finally {
            synchronized(entry.lock) { item.readers-- }
        }
    }

    private data class Attempt(val status: Int = 0, val data: ByteArray? = null)

    internal fun validRange(res: Response, start: Long, end: Long, total: Long): Boolean {
        val length = res.header("Content-Length")?.toLongOrNull()
        if (length != null && length != end - start + 1) return false
        if (res.code == 200) return start == 0L && end == total - 1 && length == total
        if (res.code != 206) return false
        val parts = contentRange.matchEntire(res.header("Content-Range").orEmpty())?.groupValues ?: return false
        return parts[1].toLongOrNull() == start && parts[2].toLongOrNull() == end &&
            (parts[3] == "*" || parts[3].toLongOrNull() == total)
    }

    private fun readChunk(
        entry: StreamEntry,
        item: InFlightItem,
        call: Call,
        start: Long,
        end: Long,
        progressed: AtomicBoolean
    ): Attempt {
        if (entry.cancelled.get() || item.aborted.get() || call.isCanceled()) return Attempt()
        return try {
            call.execute().use { res ->
                if (res.code == 429 || res.code == 503) throttle(entry, res)
                if (!validRange(res, start, end, entry.totalSize)) return Attempt(res.code)
                val body = res.body?.byteStream() ?: return Attempt()
                val data = ByteArray((end - start + 1).toInt())
                var offset = 0
                while (offset < data.size) {
                    if (item.aborted.get() || entry.cancelled.get() || call.isCanceled() ||
                        (item.sink?.aborted == true && item.readers <= 1)
                    ) return Attempt()
                    val n = body.read(data, offset, minOf(65536, data.size - offset))
                    if (n <= 0) return Attempt()
                    progressed.set(true)
                    if (entry === activeEntry) {
                        rateMeter.record(n.toLong())
                    }
                    item.sink?.emit(offset, data, n)
                    offset += n
                }
                Attempt(res.code, data)
            }
        } catch (_: Exception) {
            Attempt()
        }
    }

    private fun fetchSingleAttempt(entry: StreamEntry, start: Long, end: Long, item: InFlightItem): ByteArray? {
        var attempts = 0
        var round = 0
        var consecutive429 = 0
        var rescued = false
        val progressed = AtomicBoolean(false)
        val client = effectiveHttp()
        while (attempts < (if (item.isPriority) 5 else 3)) {
            if (!waitForRetry(entry, item, round++)) return null
            val request = buildRequest(entry, start, end)
            val started = System.currentTimeMillis()
            val results = ExecutorCompletionService<Attempt>(fetchPool)
            val primary = client.newCall(request)
            item.primaryCall = primary
            if (item.aborted.get() || entry.cancelled.get()) return null
            val first = results.submit { readChunk(entry, item, primary, start, end, progressed) }
            attempts++
            var rescue: Future<Attempt>? = null
            var pending = 1
            var renew = false
            try {
                while (pending > 0 && !item.aborted.get() && !entry.cancelled.get()) {
                    val done = results.poll(100, TimeUnit.MILLISECONDS)
                    val now = System.currentTimeMillis()
                    if (done == null) {
                        val waitMs = if (now < entry.backoffUntilMs) effectiveBackoffHedgeDelayMs() else effectiveHedgeDelayMs()
                        if (item.isPriority && !rescued && attempts < 5 && !progressed.get() &&
                            !first.isDone && now - started > waitMs && now >= entry.retryAfterUntilMs
                        ) {
                            rescued = true
                            val call = client.newCall(request)
                            item.hedgeCall = call
                            rescue = results.submit { readChunk(entry, item, call, start, end, progressed) }
                            attempts++
                            pending++
                        }
                        continue
                    }
                    pending--
                    val result = done.get()
                    consecutive429 = if (result.status == 429) consecutive429 + 1 else 0
                    if (result.status == 403 || result.status == 410 || consecutive429 >= 2) renew = true
                    synchronized(entry.lock) {
                        if (result.data != null && now - started < 2000L && now >= entry.backoffUntilMs) {
                            if (++entry.fastChunkStreak >= 4) {
                                entry.activeConcurrency = minOf(MAX_CONCURRENCY, entry.activeConcurrency + 1)
                                entry.fastChunkStreak = 0
                            }
                        } else {
                            entry.fastChunkStreak = 0
                        }
                    }
                    if (result.data != null) return result.data
                }
            } finally {
                if (!first.isDone) primary.cancel()
                if (rescue?.isDone == false) item.hedgeCall?.cancel()
            }
            if (renew && !item.aborted.get() && !entry.cancelled.get()) {
                runCatching { refresh(entry, request) }
            }
        }
        return null
    }
}
