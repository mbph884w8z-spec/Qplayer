package com.quarkbox.app.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.common.SMBRuntimeException
import com.quarkbox.app.data.SmbAuthException
import com.quarkbox.app.data.SmbClient
import com.quarkbox.app.data.SmbRandomAccessReader
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicLong

/**
 * Media3 [DataSource] backed by Apache-2.0 `smbj` random-access file reads.
 *
 * Features:
 * - Chunked LRU read-ahead cache sized from device JVM heap ([computeCacheBudgetBytes]).
 * - Full 64-bit `Long` offsets supporting files well over 4 GiB.
 * - Single-chunk background prefetch canceled cleanly on seek / close.
 * - Automatic reconnect & reopen on transient SMB/network I/O errors.
 * - Zero shared mutable state so multiple concurrent instances operate independently.
 */
@UnstableApi
class SmbDataSource(
    private val readerFactory: (recordId: String, relativePath: String, preferEncrypted: Boolean) -> SmbRandomAccessReader,
    private val chunkSize: Int = DEFAULT_CHUNK_SIZE,
    cacheBudgetBytes: Long = computeCacheBudgetBytes(),
    private val maxReconnectAttempts: Int = 2,
    private val reconnectBackoffMs: Long = 150L,
    private val prefetchChunkCount: Int = DEFAULT_PREFETCH_CHUNKS
) : BaseDataSource(/* isNetwork = */ true) {

    constructor(smbClient: SmbClient) : this(
        readerFactory = { recordId, relativePath, preferEncrypted ->
            smbClient.openRandomAccessReader(recordId, relativePath, preferEncrypted)
        }
    )

    companion object {
        const val DEFAULT_CHUNK_SIZE = 512 * 1024 // 512 KiB
        const val DEFAULT_PREFETCH_CHUNKS = 4 // 2 MiB sequential read-ahead window
        private const val MIN_CACHE_BYTES = 2L * 1024L * 1024L // 2 MiB
        private const val MAX_CACHE_BYTES = 12L * 1024L * 1024L // 12 MiB

        fun computeCacheBudgetBytes(maxHeapBytes: Long = Runtime.getRuntime().maxMemory()): Long {
            val safeHeap = maxHeapBytes.coerceAtLeast(0L)
            return (safeHeap / 32L).coerceIn(MIN_CACHE_BYTES, MAX_CACHE_BYTES)
        }
    }

    init {
        require(chunkSize > 0) { "chunkSize must be positive" }
    }

    private val maxChunks: Int = (cacheBudgetBytes / chunkSize.toLong()).toInt().coerceAtLeast(4)

    private val readerLock = Any()
    private val cacheLock = Any()
    private val openGeneration = AtomicLong(0L)
    private val prefetchGeneration = AtomicLong(0L)

    // Access-ordered LRU map keyed by 64-bit chunk index (offset / chunkSize).
    private val chunkCache = object : LinkedHashMap<Long, ByteArray>(maxChunks + 2, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>?): Boolean {
            return size > maxChunks
        }
    }

    private var prefetchExecutor: ExecutorService? = null
    @Volatile
    private var prefetchFuture: Future<*>? = null
    @Volatile
    private var prefetchWindowStart: Long = -1L
    @Volatile
    private var prefetchWindowEnd: Long = -1L

    private var opened = false
    private var currentUri: Uri? = null
    private var recordId: String = ""
    private var relativePath: String = ""
    private var reader: SmbRandomAccessReader? = null
    private var fileSize: Long = 0L
    private var currentPos: Long = 0L
    private var bytesRemaining: Long = 0L
    private var usedEncryption: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val uri = dataSpec.uri
        val remaining = openCore(uri.toString(), dataSpec.position, dataSpec.length)
        currentUri = uri
        transferStarted(dataSpec)
        return remaining
    }

    /** JVM-testable entry point executing the exact same open logic without requiring Android Uri stubs. */
    internal fun openRaw(
        uriString: String,
        position: Long = 0L,
        length: Long = C.LENGTH_UNSET.toLong()
    ): Long = openCore(uriString, position, length)

    private fun openCore(uriString: String, position: Long, length: Long): Long {
        val parsed = SmbClient.parsePlayUri(uriString)
            ?: throw IOException("无效的 SMB 播放地址")
        if (position < 0L) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }

        // Clean any prior open state on this instance before reopening.
        closeInternal(notifyTransferEnd = false)

        val gen = openGeneration.incrementAndGet()
        recordId = parsed.first
        relativePath = parsed.second
        usedEncryption = false

        val openedReader = openWithRetry(preferEncrypted = false)
        val size = openedReader.fileSize.coerceAtLeast(0L)
        if (position > size) {
            runCatching { openedReader.close() }
            currentUri = null
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }

        synchronized(readerLock) {
            if (openGeneration.get() != gen) {
                runCatching { openedReader.close() }
                throw InterruptedIOException("SMB data source closed during open")
            }
            reader = openedReader
            usedEncryption = openedReader.encrypted
            fileSize = size
        }

        currentPos = position
        bytesRemaining = if (length != C.LENGTH_UNSET.toLong()) {
            minOf(length, fileSize - currentPos).coerceAtLeast(0L)
        } else {
            (fileSize - currentPos).coerceAtLeast(0L)
        }

        prefetchExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "smb-prefetch-$gen").apply { isDaemon = true }
        }

        opened = true
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        if (!opened) throw IOException("SMB data source is not open")

        val gen = openGeneration.get()
        val chunkIndex = currentPos / chunkSize.toLong()
        val inChunkOffset = (currentPos % chunkSize.toLong()).toInt()

        val chunkBytes = getOrLoadChunk(chunkIndex, gen)
        if (chunkBytes.size <= inChunkOffset) {
            bytesRemaining = 0L
            return C.RESULT_END_OF_INPUT
        }

        schedulePrefetch(chunkIndex + 1L, gen)

        val availableInChunk = chunkBytes.size - inChunkOffset
        val toCopy = minOf(length.toLong(), bytesRemaining, availableInChunk.toLong()).toInt()
        System.arraycopy(chunkBytes, inChunkOffset, buffer, offset, toCopy)

        currentPos += toCopy.toLong()
        bytesRemaining -= toCopy.toLong()
        bytesTransferred(toCopy)
        return toCopy
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        closeInternal(notifyTransferEnd = true)
    }

    private fun closeInternal(notifyTransferEnd: Boolean) {
        openGeneration.incrementAndGet()
        prefetchGeneration.incrementAndGet()
        prefetchFuture?.cancel(true)
        prefetchFuture = null
        prefetchWindowStart = -1L
        prefetchWindowEnd = -1L

        val exec = prefetchExecutor
        prefetchExecutor = null
        exec?.shutdownNow()

        synchronized(cacheLock) {
            chunkCache.clear()
        }

        val toClose: SmbRandomAccessReader?
        synchronized(readerLock) {
            toClose = reader
            reader = null
        }
        runCatching { toClose?.close() }

        currentUri = null
        fileSize = 0L
        currentPos = 0L
        bytesRemaining = 0L
        if (opened) {
            opened = false
            if (notifyTransferEnd) {
                transferEnded()
            }
        }
    }

    private fun getCachedChunk(chunkIndex: Long): ByteArray? = synchronized(cacheLock) {
        chunkCache[chunkIndex]
    }

    private fun putCachedChunk(chunkIndex: Long, data: ByteArray) {
        synchronized(cacheLock) {
            chunkCache[chunkIndex] = data
        }
    }

    private fun getOrLoadChunk(chunkIndex: Long, gen: Long): ByteArray {
        getCachedChunk(chunkIndex)?.let { return it }

        // If user jumped to a chunk outside the active prefetch window, stop scheduling further
        // prefetch chunks cooperatively (cancel(false) + generation bump) without interrupting an
        // in-flight smbj packet read, which can desync smbj session credits/futures.
        val winStart = prefetchWindowStart
        val winEnd = prefetchWindowEnd
        if (winStart != -1L && (chunkIndex < winStart || chunkIndex > winEnd)) {
            prefetchGeneration.incrementAndGet()
            prefetchFuture?.cancel(false)
            prefetchFuture = null
            prefetchWindowStart = -1L
            prefetchWindowEnd = -1L
        }

        val loaded = readChunkWithReconnect(chunkIndex, gen)
        if (openGeneration.get() == gen && loaded.isNotEmpty()) {
            putCachedChunk(chunkIndex, loaded)
        }
        return loaded
    }

    private fun schedulePrefetch(startChunkIndex: Long, gen: Long) {
        val count = minOf(prefetchChunkCount.coerceAtLeast(0), (maxChunks - 1).coerceAtLeast(1))
        if (count <= 0) return
        val firstStart = startChunkIndex * chunkSize.toLong()
        if (firstStart >= fileSize) return
        val maxLastChunk = ((fileSize - 1L) / chunkSize.toLong()).coerceAtLeast(startChunkIndex)
        val endChunkIndex = minOf(startChunkIndex + count - 1L, maxLastChunk)

        var needsFetch = false
        for (idx in startChunkIndex..endChunkIndex) {
            if (getCachedChunk(idx) == null) {
                needsFetch = true
                break
            }
        }
        if (!needsFetch) return

        if (prefetchFuture?.isDone == false &&
            prefetchWindowStart != -1L &&
            startChunkIndex >= prefetchWindowStart &&
            endChunkIndex <= prefetchWindowEnd
        ) {
            return
        }

        val exec = prefetchExecutor ?: return
        if (exec.isShutdown) return

        val pGen = prefetchGeneration.incrementAndGet()
        prefetchFuture?.cancel(false)
        prefetchWindowStart = startChunkIndex
        prefetchWindowEnd = endChunkIndex
        prefetchFuture = runCatching {
            exec.submit {
                try {
                    for (targetChunk in startChunkIndex..endChunkIndex) {
                        if (openGeneration.get() != gen || prefetchGeneration.get() != pGen || Thread.currentThread().isInterrupted) return@submit
                        if (targetChunk * chunkSize.toLong() >= fileSize) break
                        if (getCachedChunk(targetChunk) != null) continue
                        val data = synchronized(readerLock) {
                            if (openGeneration.get() != gen || prefetchGeneration.get() != pGen) return@submit
                            val r = reader ?: return@submit
                            readFullChunkLocked(r, targetChunk)
                        }
                        if (openGeneration.get() == gen && data.isNotEmpty()) {
                            putCachedChunk(targetChunk, data)
                        }
                    }
                } catch (_: Throwable) {
                    // Best-effort read-ahead; foreground read handles errors and reconnects.
                } finally {
                    if (prefetchWindowStart == startChunkIndex && prefetchWindowEnd == endChunkIndex) {
                        prefetchWindowStart = -1L
                        prefetchWindowEnd = -1L
                    }
                }
            }
        }.getOrNull()
    }

    private fun readChunkWithReconnect(chunkIndex: Long, gen: Long): ByteArray {
        var attempt = 0
        while (true) {
            if (openGeneration.get() != gen) {
                throw InterruptedIOException("SMB data source closed")
            }
            try {
                return synchronized(readerLock) {
                    if (openGeneration.get() != gen) {
                        throw InterruptedIOException("SMB data source closed")
                    }
                    val active = reader ?: reopenLocked(gen)
                    readFullChunkLocked(active, chunkIndex)
                }
            } catch (t: Throwable) {
                if (t is InterruptedException || t is InterruptedIOException) {
                    throw IOException("SMB 读取已中断", t)
                }
                if (!isTransientError(t) || attempt >= maxReconnectAttempts) {
                    throw toIOException(t)
                }
                attempt++
                synchronized(readerLock) {
                    val broken = reader
                    reader = null
                    runCatching { broken?.close() }
                }
                sleepBackoff(attempt)
                synchronized(readerLock) {
                    if (openGeneration.get() != gen) {
                        throw InterruptedIOException("SMB data source closed during reconnect")
                    }
                    if (reader == null) {
                        reader = openWithRetry(preferEncrypted = usedEncryption)
                        usedEncryption = reader!!.encrypted
                        fileSize = reader!!.fileSize.coerceAtLeast(0L)
                    }
                }
            }
        }
    }

    private fun reopenLocked(gen: Long): SmbRandomAccessReader {
        if (openGeneration.get() != gen) {
            throw InterruptedIOException("SMB data source closed")
        }
        val reopened = openWithRetry(preferEncrypted = usedEncryption)
        reader = reopened
        usedEncryption = reopened.encrypted
        fileSize = reopened.fileSize.coerceAtLeast(0L)
        return reopened
    }

    private fun readFullChunkLocked(r: SmbRandomAccessReader, chunkIndex: Long): ByteArray {
        val chunkStart = chunkIndex * chunkSize.toLong()
        if (chunkStart >= fileSize) return ByteArray(0)
        val expected = minOf(chunkSize.toLong(), fileSize - chunkStart).toInt()
        val buf = ByteArray(expected)
        var filled = 0
        while (filled < expected) {
            val n = r.readAt(chunkStart + filled.toLong(), buf, filled, expected - filled)
            if (n <= 0) break
            filled += n
        }
        return if (filled == expected) buf else buf.copyOf(filled)
    }

    private fun openWithRetry(preferEncrypted: Boolean): SmbRandomAccessReader {
        var attempt = 0
        while (true) {
            try {
                return readerFactory(recordId, relativePath, preferEncrypted)
            } catch (t: Throwable) {
                if (!isTransientError(t) || attempt >= maxReconnectAttempts) {
                    throw toIOException(t)
                }
                attempt++
                sleepBackoff(attempt)
            }
        }
    }

    private fun sleepBackoff(attempt: Int) {
        val delayMs = reconnectBackoffMs * attempt
        if (delayMs <= 0L) return
        try {
            Thread.sleep(delayMs)
        } catch (ie: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("SMB 重连已中断").apply { initCause(ie) }
        }
    }

    private fun isTransientError(t: Throwable): Boolean {
        if (t is SmbAuthException || t is IllegalArgumentException) return false
        if (t is SMBApiException) {
            return when (runCatching { t.status?.name }.getOrNull()) {
                "STATUS_NETWORK_SESSION_EXPIRED",
                "STATUS_USER_SESSION_DELETED",
                "STATUS_CONNECTION_DISCONNECTED",
                "STATUS_CONNECTION_RESET",
                "STATUS_NETWORK_NAME_DELETED",
                "STATUS_FILE_CLOSED",
                "STATUS_INVALID_HANDLE",
                "STATUS_INSUFFICIENT_RESOURCES",
                "STATUS_IO_TIMEOUT" -> true
                else -> false
            }
        }
        return t is IOException || t is SMBRuntimeException
    }

    private fun toIOException(t: Throwable): IOException = when (t) {
        is IOException -> t
        is SMBApiException -> {
            val statusName = runCatching { t.status?.name }.getOrNull().orEmpty()
            val prefix = if (statusName.isNotBlank()) "SMB 读取失败 [$statusName]" else "SMB 读取失败"
            val detail = t.message?.takeIf { it.isNotBlank() }?.let { "：$it" }.orEmpty()
            IOException("$prefix$detail", t)
        }
        else -> IOException(t.message ?: "SMB 流读取失败", t)
    }
}

/**
 * Lightweight [DataSource.Factory] routing `smb-qb://` URIs to [smbFactory] and
 * all other URIs (HTTP/HTTPS for Quark, 115, WebDAV) to [httpFactory].
 */
@UnstableApi
class RoutingDataSourceFactory(
    private val httpFactory: DataSource.Factory,
    private val smbFactory: DataSource.Factory
) : DataSource.Factory {

    override fun createDataSource(): DataSource = RoutingDataSource(httpFactory, smbFactory)

    private class RoutingDataSource(
        private val httpFactory: DataSource.Factory,
        private val smbFactory: DataSource.Factory
    ) : DataSource {
        private val listeners = ArrayList<TransferListener>()
        private var delegate: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            listeners.add(transferListener)
            delegate?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val isSmb = dataSpec.uri.scheme.equals(SmbClient.SMB_PLAY_URI_SCHEME, ignoreCase = true)
            val target = if (isSmb) smbFactory.createDataSource() else httpFactory.createDataSource()
            for (listener in listeners) {
                target.addTransferListener(listener)
            }
            delegate = target
            return target.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            return delegate?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
        }

        override fun getUri(): Uri? = delegate?.uri

        override fun getResponseHeaders(): Map<String, List<String>> =
            delegate?.responseHeaders ?: emptyMap()

        override fun close() {
            val active = delegate
            delegate = null
            active?.close()
        }
    }
}
