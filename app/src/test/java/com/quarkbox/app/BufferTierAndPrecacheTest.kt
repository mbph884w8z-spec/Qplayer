package com.quarkbox.app

import com.quarkbox.app.data.LocalStreamProxy
import com.quarkbox.app.data.PlayerPrefs
import com.quarkbox.app.player.BufferTier
import com.quarkbox.app.player.PlayerBufferConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class BufferTierAndPrecacheTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private class MiniRangeServer(private val payload: ByteArray) {
        val requestCount = AtomicInteger(0)
        private val socket = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 64)
        }
        private val pool = Executors.newCachedThreadPool()
        @Volatile private var stopped = false

        val baseUrl: String get() = "http://127.0.0.1:${socket.localPort}"

        init {
            pool.execute {
                while (!stopped && !socket.isClosed) {
                    val client: Socket = try { socket.accept() } catch (_: Exception) { break }
                    pool.execute {
                        client.use { s ->
                            runCatching {
                                val input = BufferedInputStream(s.getInputStream(), 8192)
                                val out = s.getOutputStream()
                                val baos = ByteArrayOutputStream()
                                var p3 = 0; var p2 = 0; var p1 = 0
                                while (baos.size() < 16384) {
                                    val b = input.read()
                                    if (b < 0) return@use
                                    baos.write(b)
                                    if (p3 == '\r'.code && p2 == '\n'.code && p1 == '\r'.code && b == '\n'.code) break
                                    p3 = p2; p2 = p1; p1 = b
                                }
                                val lines = baos.toString("US-ASCII").split("\r\n").filter { it.isNotBlank() }
                                val rangeLine = lines.firstOrNull { it.startsWith("Range:", ignoreCase = true) }
                                    ?.substringAfter(':')?.trim().orEmpty()
                                var start = 0
                                var end = payload.size - 1
                                if (rangeLine.startsWith("bytes=")) {
                                    val parts = rangeLine.removePrefix("bytes=").substringBefore(',').split('-')
                                    start = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: 0
                                    end = parts.getOrNull(1)?.trim()?.toIntOrNull()?.coerceAtMost(payload.size - 1)
                                        ?: (payload.size - 1)
                                }
                                requestCount.incrementAndGet()
                                val len = end - start + 1
                                val head = "HTTP/1.1 206 Partial Content\r\n" +
                                    "Content-Range: bytes $start-$end/${payload.size}\r\n" +
                                    "Accept-Ranges: bytes\r\n" +
                                    "Content-Length: $len\r\n" +
                                    "Connection: close\r\n\r\n"
                                out.write(head.toByteArray(Charsets.US_ASCII))
                                out.write(payload, start, len)
                                out.flush()
                            }
                        }
                    }
                }
            }
        }

        fun stop() {
            stopped = true
            runCatching { socket.close() }
            pool.shutdownNow()
        }
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    @Before
    fun setUp() {
        LocalStreamProxy.resetForTests()
    }

    @After
    fun tearDown() {
        LocalStreamProxy.resetForTests()
    }

    @Test
    fun fourTiers_preserveStartupRebufferBackBufferInvariants() {
        val bigHeap = 1024L * PlayerBufferConfig.MIB
        val plentyDisk = 10L * PlayerBufferConfig.GIB

        val standard = PlayerBufferConfig.resolvePlan(BufferTier.STANDARD.id, bigHeap, plentyDisk)
        assertEquals(BufferTier.STANDARD, standard.effectiveTier)
        assertEquals(128L * PlayerBufferConfig.MIB, standard.effectiveRamBytes)
        assertEquals(0L, standard.effectiveDiskBudgetBytes)
        assertFalse(standard.ramDowngraded)
        assertFalse(standard.diskDowngraded)

        val enhanced = PlayerBufferConfig.resolvePlan(BufferTier.ENHANCED.id, bigHeap, plentyDisk)
        assertEquals(BufferTier.ENHANCED, enhanced.effectiveTier)
        assertEquals(256L * PlayerBufferConfig.MIB, enhanced.effectiveRamBytes)
        assertEquals(0L, enhanced.effectiveDiskBudgetBytes)
        assertNull(enhanced.downgradeNotice)

        val large = PlayerBufferConfig.resolvePlan(BufferTier.LARGE.id, bigHeap, plentyDisk)
        assertEquals(BufferTier.LARGE, large.effectiveTier)
        assertEquals(256L * PlayerBufferConfig.MIB, large.effectiveRamBytes)
        assertEquals(1024L * PlayerBufferConfig.MIB, large.effectiveDiskBudgetBytes)

        val extreme = PlayerBufferConfig.resolvePlan(BufferTier.EXTREME.id, bigHeap, plentyDisk)
        assertEquals(BufferTier.EXTREME, extreme.effectiveTier)
        assertEquals(256L * PlayerBufferConfig.MIB, extreme.effectiveRamBytes)
        assertEquals(2048L * PlayerBufferConfig.MIB, extreme.effectiveDiskBudgetBytes)

        // All four tiers MUST keep 500ms startup, 3000ms rebuffer, 15s back buffer unchanged
        for (plan in listOf(standard, enhanced, large, extreme)) {
            assertEquals(500, plan.policy.bufferForPlaybackMs)
            assertEquals(3_000, plan.policy.bufferForPlaybackAfterRebufferMs)
            assertEquals(15_000, plan.policy.backBufferDurationMs)
        }
    }

    @Test
    fun heapAndDiskHeadroom_autoDownshiftWithExplicitNotices() {
        // Low heap (256MB): 256MB RAM target must auto-downshift below 50% of heap
        val lowHeap = PlayerBufferConfig.resolvePlan(
            requestedTierId = BufferTier.ENHANCED.id,
            maxHeapBytes = 256L * PlayerBufferConfig.MIB,
            usableDiskBytes = 10L * PlayerBufferConfig.GIB
        )
        assertTrue(lowHeap.ramDowngraded)
        assertTrue(lowHeap.effectiveRamBytes <= 128L * PlayerBufferConfig.MIB)
        assertEquals(BufferTier.STANDARD, lowHeap.effectiveTier)
        assertNotNull(lowHeap.ramDowngradeNote)

        // Extreme (2GB + 512MB = 2.5GB required) with 2.0GB free -> steps down to LARGE (1GB)
        val stepToLarge = PlayerBufferConfig.resolvePlan(
            requestedTierId = BufferTier.EXTREME.id,
            maxHeapBytes = 1024L * PlayerBufferConfig.MIB,
            usableDiskBytes = 2048L * PlayerBufferConfig.MIB
        )
        assertTrue(stepToLarge.diskDowngraded)
        assertEquals(BufferTier.LARGE, stepToLarge.effectiveTier)
        assertEquals(1024L * PlayerBufferConfig.MIB, stepToLarge.effectiveDiskBudgetBytes)
        assertTrue(stepToLarge.diskDowngradeNote.orEmpty().contains("大缓冲"))

        // Large (1GB + 512MB = 1.5GB required) with 1.2GB free -> steps down to ENHANCED (0 disk)
        val stepToEnhanced = PlayerBufferConfig.resolvePlan(
            requestedTierId = BufferTier.LARGE.id,
            maxHeapBytes = 1024L * PlayerBufferConfig.MIB,
            usableDiskBytes = 1200L * PlayerBufferConfig.MIB
        )
        assertTrue(stepToEnhanced.diskDowngraded)
        assertEquals(BufferTier.ENHANCED, stepToEnhanced.effectiveTier)
        assertEquals(0L, stepToEnhanced.effectiveDiskBudgetBytes)
        assertTrue(stepToEnhanced.diskDowngradeNote.orEmpty().contains("增强"))
    }

    @Test
    fun combinedPrecacheSeconds_mergesMemoryAndDiskAndCapsAtRemainingDuration() {
        // 10s in ExoPlayer memory + 20MB ahead on disk at 8 Mbps (= 20s) -> 30s merged
        val readout = PlayerBufferConfig.computeCombinedPrecache(
            exoBufferedAheadMs = 10_000L,
            proxyAheadBytes = 20_000_000L,
            effectiveBitrateBps = 8_000_000L,
            remainingDurationMs = 120_000L
        )
        assertEquals(30, readout.totalSeconds)
        assertEquals(10_000L, readout.memoryAheadMs)
        assertEquals(20_000L, readout.proxyAheadMs)

        // Capped at remaining duration when near end of video
        val capped = PlayerBufferConfig.computeCombinedPrecache(
            exoBufferedAheadMs = 10_000L,
            proxyAheadBytes = 50_000_000L,
            effectiveBitrateBps = 8_000_000L,
            remainingDurationMs = 18_000L
        )
        assertEquals(18, capped.totalSeconds)
    }

    @Test
    fun playerPrefs_persistsBufferTierAndDefaultsLegacyToEnhanced() {
        val defaultPrefs = PlayerPrefs()
        assertEquals(BufferTier.ENHANCED.id, defaultPrefs.bufferTier)

        val saved = defaultPrefs.copy(bufferTier = BufferTier.EXTREME.id).toJson()
        assertEquals(BufferTier.EXTREME.id, PlayerPrefs.fromJson(saved).bufferTier)

        // Legacy prefs without bufferTier field default cleanly to enhanced
        saved.remove("bufferTier")
        assertEquals(BufferTier.ENHANCED.id, PlayerPrefs.fromJson(saved).bufferTier)
    }

    @Test
    fun proxyDiskPrecache_memoryOnlyTierWritesZeroDisk_andPausePrefetchStopsWhenWindowFull() {
        val cacheDir = tempDir.newFolder("precache_test")
        LocalStreamProxy.initCacheDir(cacheDir)
        LocalStreamProxy.testMinFreeBytes = 1024L

        // 8 MB synthetic stream (8 x 1MB chunks)
        val payload = ByteArray(8 * 1024 * 1024) { idx -> (idx and 0xFF).toByte() }
        val server = MiniRangeServer(payload)
        try {
            // 1. Standard / Enhanced (diskBudgetBytes = 0L): MUST NOT write any disk files
            val memOnlyUrl = LocalStreamProxy.registerStream(
                remoteUrl = "${server.baseUrl}/stream.mkv",
                cookie = "",
                userAgent = "TestUA",
                referer = "https://pan.quark.cn/",
                origin = "https://pan.quark.cn",
                knownSize = payload.size.toLong(),
                ext = "mkv",
                diskBudgetBytes = 0L
            )
            httpClient.newCall(
                Request.Builder().url(memOnlyUrl).header("Range", "bytes=0-1048575").get().build()
            ).execute().use { res ->
                assertEquals(206, res.code)
                res.body?.bytes()
            }
            Thread.sleep(250L)
            assertEquals(0, LocalStreamProxy.diskChunkCountFor(memOnlyUrl))
            assertEquals(0L, LocalStreamProxy.diskUsedBytesFor(memOnlyUrl))
            LocalStreamProxy.unregisterStream(memOnlyUrl)

            // 2. Disk precache tier with 3MB disk budget (3 x 1MB chunks window):
            // Read chunk 0 then simulate pause (no further player reads) -> background prefetch
            // must fill chunks 1..3 (3MB window) and STOP automatically once window is full.
            server.requestCount.set(0)
            val diskUrl = LocalStreamProxy.registerStream(
                remoteUrl = "${server.baseUrl}/stream.mkv",
                cookie = "",
                userAgent = "TestUA",
                referer = "https://115.com/",
                origin = "https://115.com",
                knownSize = payload.size.toLong(),
                ext = "mkv",
                diskBudgetBytes = 3L * LocalStreamProxy.CHUNK_SIZE,
                chunkSizeBytes = LocalStreamProxy.CHUNK_SIZE
            )
            httpClient.newCall(
                Request.Builder().url(diskUrl).header("Range", "bytes=0-1048575").get().build()
            ).execute().use { res ->
                assertEquals(206, res.code)
                res.body?.bytes()
            }
            // Simulate pause trigger
            LocalStreamProxy.ensurePrefetchRunning(diskUrl)

            val deadline = System.currentTimeMillis() + 5_000L
            var snap = LocalStreamProxy.activePrecacheSnapshot()
            while (System.currentTimeMillis() < deadline && !snap.windowFull) {
                Thread.sleep(50L)
                snap = LocalStreamProxy.activePrecacheSnapshot()
            }
            assertTrue("Expected sliding window to reach full while paused: $snap", snap.windowFull)
            assertEquals(0, snap.inFlightCount)
            assertTrue("Expected ahead bytes capped at 3MB window, got ${snap.bufferedAheadBytes}",
                snap.bufferedAheadBytes in (2L * LocalStreamProxy.CHUNK_SIZE)..(3L * LocalStreamProxy.CHUNK_SIZE))
            assertTrue("Disk usage must not exceed 3MB budget, got ${snap.diskUsedBytes}",
                snap.diskUsedBytes <= 3L * LocalStreamProxy.CHUNK_SIZE)

            // Confirm prefetch stopped once window is full (no further upstream requests)
            val reqAfterFull = server.requestCount.get()
            Thread.sleep(350L)
            assertEquals(reqAfterFull, server.requestCount.get())

            // 3. Clear disk cache frees all bytes
            assertTrue(LocalStreamProxy.currentDiskCacheUsageBytes() > 0L)
            LocalStreamProxy.clearAllDiskCache()
            assertEquals(0L, LocalStreamProxy.currentDiskCacheUsageBytes())

            LocalStreamProxy.unregisterStream(diskUrl)
        } finally {
            server.stop()
        }
    }

    @Test
    fun proxyLargeSeek_invalidatesEntireOldWindowAndRotatesDiskGeneration() {
        val cacheDir = tempDir.newFolder("seek_invalidate_test")
        LocalStreamProxy.initCacheDir(cacheDir)
        LocalStreamProxy.testMinFreeBytes = 1024L

        // 24 MB stream (24 x 1MB chunks) so jump from chunk 0 -> chunk 20 exceeds LARGE_JUMP_INVALIDATE_CHUNKS (16)
        val payload = ByteArray(24 * 1024 * 1024) { idx -> (idx and 0xFF).toByte() }
        val server = MiniRangeServer(payload)
        try {
            val proxyUrl = LocalStreamProxy.registerStream(
                remoteUrl = "${server.baseUrl}/big.mkv",
                cookie = "",
                userAgent = "TestUA",
                referer = "https://pan.quark.cn/",
                origin = "https://pan.quark.cn",
                knownSize = payload.size.toLong(),
                ext = "mkv",
                diskBudgetBytes = 4L * LocalStreamProxy.CHUNK_SIZE,
                chunkSizeBytes = LocalStreamProxy.CHUNK_SIZE
            )
            // Read chunk 0 and wait for some disk chunks to spool
            httpClient.newCall(
                Request.Builder().url(proxyUrl).header("Range", "bytes=0-1048575").get().build()
            ).execute().use { it.body?.bytes() }
            Thread.sleep(300L)
            assertEquals(0, LocalStreamProxy.diskGenerationFor(proxyUrl))

            // Large jump to chunk 20 (outside old window)
            val start20 = 20L * LocalStreamProxy.CHUNK_SIZE
            val end20 = start20 + LocalStreamProxy.CHUNK_SIZE - 1
            httpClient.newCall(
                Request.Builder().url(proxyUrl).header("Range", "bytes=$start20-$end20").get().build()
            ).execute().use { res ->
                assertEquals(206, res.code)
                res.body?.bytes()
            }
            assertEquals(1, LocalStreamProxy.diskGenerationFor(proxyUrl))
            assertEquals(20L, LocalStreamProxy.lastReadChunkFor(proxyUrl))

            LocalStreamProxy.unregisterStream(proxyUrl)
        } finally {
            server.stop()
        }
    }

    @Test
    fun initCacheDir_cleansStaleResidueOnStartup() {
        val cacheDir = tempDir.newFolder("startup_clean_test")
        val staleDir = File(File(cacheDir, "qb_stream_cache"), "stale_session_g2").apply { mkdirs() }
        val staleFile = File(staleDir, "0.chk").apply { writeBytes(ByteArray(4096) { 1 }) }
        assertTrue(staleFile.exists())

        LocalStreamProxy.initCacheDir(cacheDir)
        val deadline = System.currentTimeMillis() + 3_000L
        while (System.currentTimeMillis() < deadline && staleFile.exists()) {
            Thread.sleep(30L)
        }
        assertFalse("Startup initCacheDir must remove stale precache residue", staleFile.exists())
    }
}
