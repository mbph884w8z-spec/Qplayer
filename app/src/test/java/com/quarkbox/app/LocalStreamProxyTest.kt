package com.quarkbox.app

import com.quarkbox.app.data.LocalStreamProxy
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Self-contained JVM test suite for [LocalStreamProxy] using a zero-dependency
 * [ServerSocket] Range server (avoids jdk.httpserver which is hidden by Android SDK stubs).
 */
class LocalStreamProxyTest {

    private data class MiniReq(
        val method: String,
        val path: String,
        val headers: Map<String, String>
    ) {
        fun header(name: String): String =
            headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value.orEmpty()
    }

    private class MiniServer {
        private val socket = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 64)
        }
        private val pool = Executors.newCachedThreadPool()
        private val routes = ConcurrentHashMap<String, (MiniReq, OutputStream) -> Unit>()
        @Volatile private var stopped = false

        val port: Int get() = socket.localPort
        val baseUrl: String get() = "http://127.0.0.1:$port"

        init {
            pool.execute {
                while (!stopped && !socket.isClosed) {
                    val client: Socket = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    pool.execute {
                        client.use { s ->
                            runCatching {
                                val input = BufferedInputStream(s.getInputStream(), 8192)
                                val out = s.getOutputStream()
                                val req = readRequest(input) ?: return@use
                                val handler = routes[req.path]
                                if (handler != null) {
                                    handler(req, out)
                                } else {
                                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                                }
                                out.flush()
                            }
                        }
                    }
                }
            }
        }

        fun route(path: String, handler: (MiniReq, OutputStream) -> Unit) {
            routes[path] = handler
        }

        fun stop() {
            stopped = true
            runCatching { socket.close() }
            pool.shutdownNow()
        }

        private fun readRequest(input: BufferedInputStream): MiniReq? {
            val baos = ByteArrayOutputStream()
            var p3 = 0; var p2 = 0; var p1 = 0
            while (baos.size() < 16384) {
                val b = input.read()
                if (b < 0) return null
                baos.write(b)
                if (p3 == '\r'.code && p2 == '\n'.code && p1 == '\r'.code && b == '\n'.code) break
                p3 = p2; p2 = p1; p1 = b
            }
            val text = baos.toString("US-ASCII").trimEnd('\r', '\n')
            val lines = text.split("\r\n").filter { it.isNotBlank() }
            if (lines.isEmpty()) return null
            val first = lines[0].split(' ')
            if (first.size < 2) return null
            val headers = LinkedHashMap<String, String>()
            for (i in 1 until lines.size) {
                val idx = lines[i].indexOf(':')
                if (idx > 0) headers[lines[i].substring(0, idx).trim()] = lines[i].substring(idx + 1).trim()
            }
            return MiniReq(first[0].uppercase(), first[1].substringBefore('?'), headers)
        }
    }

    @get:Rule
    val tempDir = TemporaryFolder()

    private lateinit var server: MiniServer
    private lateinit var payload: ByteArray
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    @Before
    fun setUp() {
        LocalStreamProxy.resetForTests()
        LocalStreamProxy.initCacheDir(tempDir.newFolder("proxy_cache"))
        // 3.5 MB deterministic synthetic media payload (3 full 1MB chunks + 1 partial 512KB chunk)
        payload = ByteArray(3 * 1024 * 1024 + 512 * 1024) { idx -> ((idx * 31 + 17) and 0xFF).toByte() }
        server = MiniServer()
    }

    @After
    fun tearDown() {
        LocalStreamProxy.resetForTests()
        server.stop()
    }

    private fun parseRange(req: MiniReq, total: Int): Pair<Int, Int>? {
        val hdr = req.header("Range")
        if (!hdr.startsWith("bytes=")) return null
        val parts = hdr.removePrefix("bytes=").substringBefore(',').split('-')
        if (parts.size != 2) return null
        val s = parts[0].trim().toIntOrNull() ?: return null
        val e = parts[1].trim().toIntOrNull()?.coerceAtMost(total - 1) ?: (total - 1)
        if (s < 0 || s >= total || e < s) return null
        return s to e
    }

    private fun writeRange(
        out: OutputStream,
        data: ByteArray,
        start: Int,
        end: Int,
        bytesPerSecPerConn: Long = 0L
    ) {
        val len = end - start + 1
        val head = "HTTP/1.1 206 Partial Content\r\n" +
            "Content-Range: bytes $start-$end/${data.size}\r\n" +
            "Accept-Ranges: bytes\r\n" +
            "Content-Length: $len\r\n" +
            "Connection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.US_ASCII))
        if (bytesPerSecPerConn <= 0L) {
            out.write(data, start, len)
            out.flush()
            return
        }
        val step = 32 * 1024
        val startNs = System.nanoTime()
        var sent = 0
        while (sent < len) {
            val n = minOf(step, len - sent)
            out.write(data, start + sent, n)
            out.flush()
            sent += n
            val targetNs = (sent.toDouble() / bytesPerSecPerConn * 1_000_000_000.0).toLong()
            val remainMs = (targetNs - (System.nanoTime() - startNs)) / 1_000_000L
            if (remainMs > 0L) Thread.sleep(remainMs)
        }
    }

    private fun writeStatus(out: OutputStream, code: Int, msg: String, extraHeaders: String = "") {
        val head = "HTTP/1.1 $code $msg\r\n${extraHeaders}Content-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.US_ASCII))
        out.flush()
    }

    @Test
    fun chunkStitching_injectsHeaders_andReassemblesExactBytes() {
        val seenUa = AtomicReference("")
        val seenCookie = AtomicReference("")
        val seenReferer = AtomicReference("")
        server.route("/video.mkv") { req, out ->
            seenUa.set(req.header("User-Agent"))
            seenCookie.set(req.header("Cookie"))
            seenReferer.set(req.header("Referer"))
            val (s, e) = parseRange(req, payload.size) ?: (0 to payload.size - 1)
            writeRange(out, payload, s, e)
        }

        val proxyUrl = LocalStreamProxy.registerStream(
            remoteUrl = "${server.baseUrl}/video.mkv",
            cookie = "__puus=secret_cookie",
            userAgent = "TestQuarkPC/3.14.2",
            referer = "https://pan.quark.cn/",
            origin = "https://pan.quark.cn",
            knownSize = payload.size.toLong(),
            ext = "mkv"
        )
        assertTrue(LocalStreamProxy.isProxyUrl(proxyUrl))

        httpClient.newCall(Request.Builder().url(proxyUrl).get().build()).execute().use { res ->
            assertEquals(200, res.code)
            val got = res.body?.bytes()
            assertNotNull(got)
            assertArrayEquals(payload, got)
        }

        assertEquals("TestQuarkPC/3.14.2", seenUa.get())
        assertEquals("__puus=secret_cookie", seenCookie.get())
        assertEquals("https://pan.quark.cn/", seenReferer.get())
        LocalStreamProxy.unregisterStream(proxyUrl)
    }

    @Test
    fun validRange_strictlyRejectsMisalignedOrWrongStatus() {
        val req = Request.Builder().url("http://127.0.0.1/test").build()

        fun fakeResponse(code: Int, contentRange: String?, contentLength: Long?): Response {
            val b = Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("OK")
                .body(ByteArray(0).toResponseBody(null))
            if (contentRange != null) b.header("Content-Range", contentRange)
            if (contentLength != null) b.header("Content-Length", contentLength.toString())
            return b.build()
        }

        val total = 4_000_000L
        assertTrue(LocalStreamProxy.validRange(fakeResponse(206, "bytes 0-1048575/$total", 1_048_576L), 0, 1_048_575, total))
        assertFalse(LocalStreamProxy.validRange(fakeResponse(206, "bytes 1-1048576/$total", 1_048_576L), 0, 1_048_575, total))
        assertFalse(LocalStreamProxy.validRange(fakeResponse(206, null, 1_048_576L), 0, 1_048_575, total))
        assertFalse(LocalStreamProxy.validRange(fakeResponse(206, "bytes 0-1048575/$total", 999L), 0, 1_048_575, total))
        assertFalse(LocalStreamProxy.validRange(fakeResponse(200, null, total), 1_048_576, 2_097_151, total))
        assertTrue(LocalStreamProxy.validRange(fakeResponse(200, null, total), 0, total - 1, total))
        assertFalse(LocalStreamProxy.validRange(fakeResponse(403, null, 0), 0, 1_048_575, total))
    }

    @Test
    fun throttle429_parsesRetryAfterAndDropsConcurrencyToTwo() {
        LocalStreamProxy.testRetryDelays = longArrayOf(40L, 60L, 80L, 100L)
        LocalStreamProxy.testBackoffDurationMs = 5_000L
        val hits = AtomicInteger(0)

        server.route("/throttled.mkv") { req, out ->
            if (hits.incrementAndGet() == 1) {
                writeStatus(out, 429, "Too Many Requests", "Retry-After: 1\r\n")
                return@route
            }
            val (s, e) = parseRange(req, payload.size) ?: (0 to payload.size - 1)
            writeRange(out, payload, s, e)
        }

        val proxyUrl = LocalStreamProxy.registerStream(
            remoteUrl = "${server.baseUrl}/throttled.mkv",
            cookie = "c=1",
            userAgent = "UA",
            referer = "https://pan.quark.cn/",
            origin = "https://pan.quark.cn",
            knownSize = payload.size.toLong(),
            ext = "mkv"
        )
        assertEquals(LocalStreamProxy.BASE_CONCURRENCY, LocalStreamProxy.activeConcurrencyFor(proxyUrl))

        httpClient.newCall(Request.Builder().url(proxyUrl).header("Range", "bytes=0-1023").build()).execute().use { res ->
            assertEquals(206, res.code)
            assertArrayEquals(payload.copyOfRange(0, 1024), res.body?.bytes())
        }
        assertEquals(LocalStreamProxy.MIN_CONCURRENCY, LocalStreamProxy.activeConcurrencyFor(proxyUrl))
        assertTrue(LocalStreamProxy.isThrottled)
        LocalStreamProxy.unregisterStream(proxyUrl)
    }

    @Test
    fun expiredUrl403_triggersRefreshAuthAndResumesSeamlessly() {
        LocalStreamProxy.testRetryDelays = longArrayOf(20L, 40L, 60L, 80L)
        LocalStreamProxy.testRefreshDebounceMs = 0L
        val refreshCount = AtomicInteger(0)
        val seenNewCookie = AtomicReference("")

        server.route("/old.mkv") { _, out -> writeStatus(out, 403, "Forbidden") }
        server.route("/new.mkv") { req, out ->
            seenNewCookie.set(req.header("Cookie"))
            val (s, e) = parseRange(req, payload.size) ?: (0 to payload.size - 1)
            writeRange(out, payload, s, e)
        }

        val proxyUrl = LocalStreamProxy.registerStream(
            remoteUrl = "${server.baseUrl}/old.mkv",
            cookie = "old_ck=1",
            userAgent = "UA",
            referer = "https://pan.quark.cn/",
            origin = "https://pan.quark.cn",
            knownSize = payload.size.toLong(),
            ext = "mkv",
            refreshAuth = {
                refreshCount.incrementAndGet()
                "${server.baseUrl}/new.mkv" to "new_ck=2"
            }
        )

        httpClient.newCall(Request.Builder().url(proxyUrl).header("Range", "bytes=0-4095").build()).execute().use { res ->
            assertEquals(206, res.code)
            assertArrayEquals(payload.copyOfRange(0, 4096), res.body?.bytes())
        }
        assertEquals(1, refreshCount.get())
        assertEquals("new_ck=2", seenNewCookie.get())
        assertEquals("${server.baseUrl}/new.mkv", LocalStreamProxy.currentRemoteUrlFor(proxyUrl))
        LocalStreamProxy.unregisterStream(proxyUrl)
    }

    @Test
    fun refreshStreamAuth_updatesUrlAndCookieWithoutClearingDiskCache() {
        LocalStreamProxy.testRefreshDebounceMs = 0L
        LocalStreamProxy.testMinFreeBytes = 1L
        val refreshCount = AtomicInteger(0)
        val seenCookieOnChunk1 = AtomicReference("")

        server.route("/cache_old.mkv") { req, out ->
            val (s, e) = parseRange(req, payload.size) ?: (0 to payload.size - 1)
            writeRange(out, payload, s, e)
        }
        server.route("/cache_new.mkv") { req, out ->
            seenCookieOnChunk1.set(req.header("Cookie"))
            val (s, e) = parseRange(req, payload.size) ?: (0 to payload.size - 1)
            writeRange(out, payload, s, e)
        }

        val proxyUrl = LocalStreamProxy.registerStream(
            remoteUrl = "${server.baseUrl}/cache_old.mkv",
            cookie = "old_ck=1",
            userAgent = "UA",
            referer = "https://pan.quark.cn/",
            origin = "https://pan.quark.cn",
            knownSize = payload.size.toLong(),
            ext = "mkv",
            refreshAuth = {
                refreshCount.incrementAndGet()
                "${server.baseUrl}/cache_new.mkv" to "fresh_ck=9"
            }
        )

        // Read chunk 0 so it is written into the disk chunk cache
        httpClient.newCall(Request.Builder().url(proxyUrl).header("Range", "bytes=0-1048575").build()).execute().use { res ->
            assertEquals(206, res.code)
            assertArrayEquals(payload.copyOfRange(0, 1_048_576), res.body?.bytes())
        }
        val deadline = System.currentTimeMillis() + 1_500L
        while (LocalStreamProxy.diskChunkCountFor(proxyUrl) < 1 && System.currentTimeMillis() < deadline) {
            Thread.sleep(25L)
        }
        val diskBefore = LocalStreamProxy.diskChunkCountFor(proxyUrl)
        assertTrue("Expected cached disk chunks before refreshAuth, got $diskBefore", diskBefore >= 1)

        // In-place auth refresh (as used by BufferAndWait / KeepOriginalAndBuffer) must preserve disk cache
        val refreshed = LocalStreamProxy.refreshStreamAuth(proxyUrl, forceBypassDebounce = true)
        assertTrue(refreshed)
        assertEquals(1, refreshCount.get())
        assertEquals("${server.baseUrl}/cache_new.mkv", LocalStreamProxy.currentRemoteUrlFor(proxyUrl))
        assertTrue(
            "Disk chunk cache must be preserved across refreshStreamAuth",
            LocalStreamProxy.diskChunkCountFor(proxyUrl) >= diskBefore
        )
        LocalStreamProxy.unregisterStream(proxyUrl)
    }

    @Test
    fun slowChunkHedging_startsRescueAndWinsFast() {
        LocalStreamProxy.testHedgeDelayMs = 200L
        LocalStreamProxy.testRetryDelays = longArrayOf(20L, 40L, 60L, 80L)
        val reqNum = AtomicInteger(0)

        server.route("/hedge.mkv") { req, out ->
            val n = reqNum.incrementAndGet()
            val (s, e) = parseRange(req, payload.size) ?: (0 to payload.size - 1)
            if (s == 0 && n == 1) {
                Thread.sleep(2_500L)
                runCatching { writeRange(out, payload, s, e) }
                return@route
            }
            writeRange(out, payload, s, e)
        }

        val proxyUrl = LocalStreamProxy.registerStream(
            remoteUrl = "${server.baseUrl}/hedge.mkv",
            cookie = "c=1",
            userAgent = "UA",
            referer = "https://pan.quark.cn/",
            origin = "https://pan.quark.cn",
            knownSize = payload.size.toLong(),
            ext = "mkv"
        )

        val startMs = System.currentTimeMillis()
        httpClient.newCall(Request.Builder().url(proxyUrl).header("Range", "bytes=0-1023").build()).execute().use { res ->
            assertEquals(206, res.code)
            assertArrayEquals(payload.copyOfRange(0, 1024), res.body?.bytes())
        }
        val elapsedMs = System.currentTimeMillis() - startMs
        assertTrue("Expected hedge rescue (<1800ms), got ${elapsedMs}ms", elapsedMs < 1_800L)
        assertTrue("Expected >= 2 upstream requests (primary + hedge), got ${reqNum.get()}", reqNum.get() >= 2)
        LocalStreamProxy.unregisterStream(proxyUrl)
    }

    @Test
    fun seekAndTailProbe_cancelsStaleInFlight_andProbeDoesNotStealWindow() {
        val bigPayload = ByteArray(10 * 1024 * 1024) { idx -> (idx * 13 and 0xFF).toByte() }
        val cancelledOldChunks = AtomicInteger(0)
        server.route("/big.mkv") { req, out ->
            val (s, e) = parseRange(req, bigPayload.size) ?: (0 to bigPayload.size - 1)
            if (s in (1 * 1024 * 1024)..(3 * 1024 * 1024)) {
                try {
                    val len = e - s + 1
                    val head = "HTTP/1.1 206 Partial Content\r\n" +
                        "Content-Range: bytes $s-$e/${bigPayload.size}\r\n" +
                        "Accept-Ranges: bytes\r\n" +
                        "Content-Length: $len\r\n" +
                        "Connection: close\r\n\r\n"
                    out.write(head.toByteArray(Charsets.US_ASCII))
                    out.flush()
                    var sent = 0
                    while (sent < len) {
                        val n = minOf(8 * 1024, len - sent)
                        out.write(bigPayload, s + sent, n)
                        out.flush()
                        sent += n
                        Thread.sleep(60L)
                    }
                } catch (_: Exception) {
                    cancelledOldChunks.incrementAndGet()
                }
                return@route
            }
            writeRange(out, bigPayload, s, e)
        }

        val proxyUrl = LocalStreamProxy.registerStream(
            remoteUrl = "${server.baseUrl}/big.mkv",
            cookie = "c=1",
            userAgent = "UA",
            referer = "https://pan.quark.cn/",
            origin = "https://pan.quark.cn",
            knownSize = bigPayload.size.toLong(),
            ext = "mkv"
        )

        // Read chunk 0 (triggers slow prefetch for chunks 1..3)
        httpClient.newCall(Request.Builder().url(proxyUrl).header("Range", "bytes=0-1048575").build()).execute().use {
            assertEquals(206, it.code)
            assertArrayEquals(bigPayload.copyOfRange(0, 1_048_576), it.body?.bytes())
        }
        assertEquals(0L, LocalStreamProxy.lastReadChunkFor(proxyUrl))

        // Tail probe (<= 512KB) at chunk 9 must NOT steal playback window
        val tailStart = bigPayload.size - 4096
        httpClient.newCall(
            Request.Builder().url(proxyUrl).header("Range", "bytes=$tailStart-${bigPayload.size - 1}").build()
        ).execute().use {
            assertEquals(206, it.code)
            assertArrayEquals(bigPayload.copyOfRange(tailStart, bigPayload.size), it.body?.bytes())
        }
        assertEquals(0L, LocalStreamProxy.lastReadChunkFor(proxyUrl))

        // Seek to chunk 8 cancels stale in-flight prefetch in chunks 1..3
        val seekStart = 8 * 1024 * 1024
        val seekEnd = seekStart + 1_048_575
        httpClient.newCall(
            Request.Builder().url(proxyUrl).header("Range", "bytes=$seekStart-$seekEnd").build()
        ).execute().use {
            assertEquals(206, it.code)
            assertArrayEquals(bigPayload.copyOfRange(seekStart, seekEnd + 1), it.body?.bytes())
        }
        assertEquals(8L, LocalStreamProxy.lastReadChunkFor(proxyUrl))
        val deadline = System.currentTimeMillis() + 2_000L
        while (cancelledOldChunks.get() < 1 && System.currentTimeMillis() < deadline) {
            Thread.sleep(50L)
        }
        assertTrue("Expected stale prefetch cancellation on seek", cancelledOldChunks.get() >= 1)
        LocalStreamProxy.unregisterStream(proxyUrl)
    }

    @Test
    fun lowDiskSpace_fallsBackToRamOnly_andHttpFailureDoesNotDisableDisk() {
        server.route("/disk.mkv") { req, out ->
            val (s, e) = parseRange(req, payload.size) ?: (0 to payload.size - 1)
            writeRange(out, payload, s, e)
        }
        server.route("/fail500.mkv") { _, out -> writeStatus(out, 500, "Server Error") }

        LocalStreamProxy.testMinFreeBytes = Long.MAX_VALUE / 2
        val ramUrl = LocalStreamProxy.registerStream(
            remoteUrl = "${server.baseUrl}/disk.mkv",
            cookie = "c=1",
            userAgent = "UA",
            referer = "https://pan.quark.cn/",
            origin = "https://pan.quark.cn",
            knownSize = payload.size.toLong(),
            ext = "mkv"
        )
        httpClient.newCall(Request.Builder().url(ramUrl).header("Range", "bytes=0-1023").build()).execute().use {
            assertEquals(206, it.code)
            assertArrayEquals(payload.copyOfRange(0, 1024), it.body?.bytes())
        }
        val waitDiskDeadline = System.currentTimeMillis() + 1_000L
        while (LocalStreamProxy.isDiskAvailableFor(ramUrl) && System.currentTimeMillis() < waitDiskDeadline) {
            Thread.sleep(25L)
        }
        assertFalse(LocalStreamProxy.isDiskAvailableFor(ramUrl))
        assertEquals(0, LocalStreamProxy.diskChunkCountFor(ramUrl))
        LocalStreamProxy.unregisterStream(ramUrl)

        LocalStreamProxy.testMinFreeBytes = 1L
        LocalStreamProxy.testRetryDelays = longArrayOf(10L, 10L, 10L, 10L)
        val failUrl = LocalStreamProxy.registerStream(
            remoteUrl = "${server.baseUrl}/fail500.mkv",
            cookie = "c=1",
            userAgent = "UA",
            referer = "https://pan.quark.cn/",
            origin = "https://pan.quark.cn",
            knownSize = payload.size.toLong(),
            ext = "mkv"
        )
        runCatching {
            httpClient.newCall(Request.Builder().url(failUrl).header("Range", "bytes=0-1023").build()).execute().use { res ->
                val baos = ByteArrayOutputStream()
                res.body?.byteStream()?.copyTo(baos)
            }
        }
        assertTrue(
            "HTTP fetch failure must NOT disable diskAvailable",
            LocalStreamProxy.isDiskAvailableFor(failUrl)
        )
        LocalStreamProxy.unregisterStream(failUrl)
    }

    @Test
    fun multiConnection_exceeds45Mbps_underPerConnection10MbpsThrottle() {
        // 12 MB payload, each upstream HTTP connection capped at 10 Mbps (1.25 MB/s).
        // Single connection takes ~9.6s (~10 Mbps); 6+ concurrent proxy workers should beat 45 Mbps!
        val totalSize = 12 * 1024 * 1024
        val bigData = ByteArray(totalSize) { idx -> (idx * 7 and 0xFF).toByte() }
        val perConnBps = 10_000_000L / 8L // 10 Mbps per connection
        server.route("/40mbps.mkv") { req, out ->
            val (s, e) = parseRange(req, bigData.size) ?: (0 to bigData.size - 1)
            writeRange(out, bigData, s, e, bytesPerSecPerConn = perConnBps)
        }

        val proxyUrl = LocalStreamProxy.registerStream(
            remoteUrl = "${server.baseUrl}/40mbps.mkv",
            cookie = "c=1",
            userAgent = "UA",
            referer = "https://pan.quark.cn/",
            origin = "https://pan.quark.cn",
            knownSize = totalSize.toLong(),
            ext = "mkv"
        )

        val t0 = System.nanoTime()
        val got = httpClient.newCall(Request.Builder().url(proxyUrl).get().build()).execute().use { res ->
            assertEquals(200, res.code)
            res.body?.bytes()
        }
        val elapsedSec = (System.nanoTime() - t0) / 1_000_000_000.0
        val effectiveMbps = (totalSize * 8.0 / 1_000_000.0) / elapsedSec
        assertNotNull(got)
        assertArrayEquals(bigData, got)
        assertTrue(
            "Expected multi-connection throughput > 45 Mbps (per-conn capped at 10 Mbps), got %.1f Mbps in %.2fs".format(effectiveMbps, elapsedSec),
            effectiveMbps > 45.0
        )
        LocalStreamProxy.unregisterStream(proxyUrl)
    }
}
