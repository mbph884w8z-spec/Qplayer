package com.quarkbox.app

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSourceException
import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMB2MessageCommandCode
import com.hierynomus.mssmb2.SMBApiException
import com.quarkbox.app.data.SmbClient
import com.quarkbox.app.data.SmbRandomAccessReader
import com.quarkbox.app.player.SmbDataSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class SmbDataSourceTest {

    private fun expectedByte(offset: Long): Byte = ((offset * 31L + 17L) and 0xFFL).toByte()

    private inner class FakeReader(
        override val fileSize: Long,
        override val encrypted: Boolean,
        private val maxReadPerCall: Int = Int.MAX_VALUE,
        private val failOnCall: Int = -1,
        private val readCounter: AtomicInteger = AtomicInteger(0),
        private val closeCounter: AtomicInteger = AtomicInteger(0)
    ) : SmbRandomAccessReader {
        var closed: Boolean = false
            private set

        override fun readAt(offset: Long, dest: ByteArray, destOffset: Int, length: Int): Int {
            val callNo = readCounter.incrementAndGet()
            if (failOnCall > 0 && callNo == failOnCall) {
                throw IOException("simulated transient SMB drop on call $callNo")
            }
            if (offset >= fileSize) return 0
            val count = minOf(length.toLong(), maxReadPerCall.toLong(), fileSize - offset).toInt()
            for (i in 0 until count) {
                dest[destOffset + i] = expectedByte(offset + i.toLong())
            }
            return count
        }

        override fun close() {
            if (!closed) {
                closed = true
                closeCounter.incrementAndGet()
            }
        }
    }

    private fun readExact(ds: SmbDataSource, length: Int): ByteArray {
        val out = ByteArray(length)
        var got = 0
        while (got < length) {
            val n = ds.read(out, got, length - got)
            if (n == C.RESULT_END_OF_INPUT) break
            got += n
        }
        return if (got == length) out else out.copyOf(got)
    }

    @Test
    fun playUri_roundtripUnicodeAndNoCredentials() {
        val recordId = "9e1c9f22-427b-40ce-8af8-b7dd153c95a1"
        val relPath = "/QBoxMovieEncRO/八恶人[简繁英字幕] (2015)/八恶人 1080p.mkv"
        val uri = SmbClient.buildPlayUri(recordId, relPath)

        assertTrue(uri.startsWith("smb-qb://"))
        assertFalse(uri.contains("@"))
        assertFalse(uri.contains("10.0.2.2"))
        assertFalse(uri.contains("password", ignoreCase = true))

        val parsed = SmbClient.parsePlayUri(uri)
        assertNotNull(parsed)
        assertEquals(recordId, parsed!!.first)
        assertEquals(relPath, parsed.second)

        assertNull(SmbClient.parsePlayUri("https://example.com/a.mp4"))
        assertNull(SmbClient.parsePlayUri("smb-qb://only-id-no-query"))
    }

    @Test
    fun subtitleCacheKey_stableAndIsolated() {
        val k1 = SmbClient.subtitleCacheKey("smb:nas-a", "/Movies/Film/sub.srt")
        val k2 = SmbClient.subtitleCacheKey("smb:nas-a", "/Movies/Film/sub.srt")
        val k3 = SmbClient.subtitleCacheKey("smb:nas-b", "/Movies/Film/sub.srt")
        val k4 = SmbClient.subtitleCacheKey("smb:nas-a", "/Movies/Film/sub.en.srt")

        assertEquals(k1, k2)
        assertNotEquals(k1, k3)
        assertNotEquals(k1, k4)
        assertTrue(k1.startsWith("smb_"))
    }

    @Test
    fun cacheBudget_scalesWithHeapAndClampsBounds() {
        val mib = 1024L * 1024L
        assertEquals(2L * mib, SmbDataSource.computeCacheBudgetBytes(32L * mib))
        assertEquals(8L * mib, SmbDataSource.computeCacheBudgetBytes(256L * mib))
        assertEquals(12L * mib, SmbDataSource.computeCacheBudgetBytes(1024L * mib))
    }

    @Test
    fun sequentialSmallReads_servedFromChunkCacheAndAssemblesShortReads() {
        val fileSize = 200 * 1024L
        val chunkSize = 64 * 1024
        val reads = AtomicInteger(0)
        val closes = AtomicInteger(0)

        val ds = SmbDataSource(
            readerFactory = { _, _, _ ->
                FakeReader(
                    fileSize = fileSize,
                    encrypted = true,
                    maxReadPerCall = 7 * 1024, // forces partial-read loop inside each chunk
                    readCounter = reads,
                    closeCounter = closes
                )
            },
            chunkSize = chunkSize,
            cacheBudgetBytes = 4L * chunkSize,
            prefetchChunkCount = 1
        )

        val uri = SmbClient.buildPlayUri("rec1", "/Share/test.mp4")
        val remaining = ds.openRaw(uri, position = 0L, length = C.LENGTH_UNSET.toLong())
        assertEquals(fileSize, remaining)

        // Read 60 small 1 KiB blocks inside the first 64 KiB chunk.
        val block = ByteArray(1024)
        for (i in 0 until 60) {
            val n = ds.read(block, 0, block.size)
            assertEquals(1024, n)
            for (j in block.indices) {
                assertEquals(expectedByte(i * 1024L + j), block[j])
            }
        }
        // Small reads stay within chunk 0 (plus at most 1 background prefetch of chunk 1).
        // 64 KiB / 7 KiB = 10 underlying calls per chunk -> well under 25 total calls (vs 60 uncached).
        assertTrue("Expected chunked reads (<25), got ${reads.get()}", reads.get() in 10..24)

        ds.close()
        assertEquals(1, closes.get())
    }

    @Test
    fun longOffsetSeek_beyond4GiBAndOutOfRange() {
        val virtualSize = 12_000_000_000L // ~11.18 GiB
        val closes = AtomicInteger(0)
        val ds = SmbDataSource(
            readerFactory = { _, _, _ -> FakeReader(virtualSize, encrypted = true, closeCounter = closes) },
            chunkSize = 16 * 1024,
            cacheBudgetBytes = 64L * 1024L
        )
        val uri = SmbClient.buildPlayUri("rec1", "/QBoxMovieEncRO/GroundhogDay.mp4")

        val offsets = listOf(5_368_709_120L, 10_737_418_240L, virtualSize - 500L)
        for (pos in offsets) {
            val reqLen = minOf(4096L, virtualSize - pos)
            val avail = ds.openRaw(uri, position = pos, length = reqLen)
            assertEquals(reqLen, avail)
            val actual = readExact(ds, reqLen.toInt())
            val expected = ByteArray(reqLen.toInt()) { idx -> expectedByte(pos + idx.toLong()) }
            assertArrayEquals("Mismatch at offset $pos", expected, actual)
            assertEquals(C.RESULT_END_OF_INPUT, ds.read(ByteArray(16), 0, 16))
            ds.close()
        }

        // Seeking past EOF must throw ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE.
        var threw = false
        try {
            ds.openRaw(uri, position = virtualSize + 1L, length = 16L)
        } catch (e: DataSourceException) {
            threw = (e.reason == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        assertTrue("Expected out-of-range DataSourceException", threw)
        assertTrue(closes.get() >= 3)
    }

    @Test
    fun transientIoError_reconnectsPreservingEncryptionAndCompletesRead() {
        val fileSize = 64 * 1024L
        val openCount = AtomicInteger(0)
        val closes = AtomicInteger(0)
        val seenEncryptPrefs = mutableListOf<Boolean>()

        val ds = SmbDataSource(
            readerFactory = { _, _, preferEncrypted ->
                seenEncryptPrefs.add(preferEncrypted)
                val attempt = openCount.incrementAndGet()
                // First opened reader succeeds with encryption=true, then fails on first read.
                FakeReader(
                    fileSize = fileSize,
                    encrypted = true,
                    failOnCall = if (attempt == 1) 1 else -1,
                    closeCounter = closes
                )
            },
            chunkSize = 16 * 1024,
            cacheBudgetBytes = 64L * 1024L,
            maxReconnectAttempts = 2,
            reconnectBackoffMs = 1L
        )

        val uri = SmbClient.buildPlayUri("rec1", "/QBoxMovieEncRO/drop.mp4")
        ds.openRaw(uri, position = 0L, length = 8192L)
        val actual = readExact(ds, 8192)
        val expected = ByteArray(8192) { idx -> expectedByte(idx.toLong()) }
        assertArrayEquals(expected, actual)
        assertEquals(2, openCount.get())
        assertEquals(listOf(false, true), seenEncryptPrefs)

        ds.close()
        assertEquals(2, closes.get())
    }

    @Test
    fun concurrentInstances_readDistinctOffsetsWithoutCrossTalk() {
        val virtualSize = 8_000_000_000L
        val pool = Executors.newFixedThreadPool(3)
        try {
            val offsets = listOf(100_000L, 4_500_000_000L, 7_999_000_000L)
            val tasks = offsets.map { start ->
                Callable {
                    val ds = SmbDataSource(
                        readerFactory = { _, _, _ -> FakeReader(virtualSize, encrypted = true) },
                        chunkSize = 16 * 1024,
                        cacheBudgetBytes = 64L * 1024L
                    )
                    try {
                        val len = 24 * 1024
                        ds.openRaw(SmbClient.buildPlayUri("rec1", "/QBoxMovieEncRO/movie.mkv"), start, len.toLong())
                        val actual = readExact(ds, len)
                        val expected = ByteArray(len) { i -> expectedByte(start + i.toLong()) }
                        assertArrayEquals("Concurrent mismatch at $start", expected, actual)
                    } finally {
                        ds.close()
                    }
                    true
                }
            }
            val futures = tasks.map { pool.submit(it) }
            for (f in futures) assertTrue(f.get())
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun multiChunkPrefetch_readsAheadAndCancelsOnSeek() {
        val chunkSize = 16 * 1024
        val fileSize = 12L * chunkSize
        val reads = AtomicInteger(0)
        val ds = SmbDataSource(
            readerFactory = { _, _, _ ->
                FakeReader(
                    fileSize = fileSize,
                    encrypted = true,
                    readCounter = reads
                )
            },
            chunkSize = chunkSize,
            cacheBudgetBytes = 6L * chunkSize,
            prefetchChunkCount = 4
        )
        val uri = SmbClient.buildPlayUri("rec1", "/Share/big4k.mkv")
        ds.openRaw(uri, position = 0L, length = C.LENGTH_UNSET.toLong())

        // Read 1 KiB from chunk 0 -> triggers background prefetch of chunks 1..4 (total up to 5 reads).
        val first = readExact(ds, 1024)
        assertArrayEquals(ByteArray(1024) { i -> expectedByte(i.toLong()) }, first)
        val deadline = System.currentTimeMillis() + 1500L
        while (reads.get() < 5 && System.currentTimeMillis() < deadline) {
            Thread.sleep(15L)
        }
        assertTrue("Expected multi-chunk prefetch to load >= 4 chunks ahead (reads>=5), got ${reads.get()}", reads.get() >= 5)

        // Seek past prefetch window to chunk 10 -> verifies data integrity and clean cancellation.
        ds.close()
        val seekPos = 10L * chunkSize
        ds.openRaw(uri, position = seekPos, length = 2048L)
        val tail = readExact(ds, 2048)
        assertArrayEquals(ByteArray(2048) { i -> expectedByte(seekPos + i.toLong()) }, tail)
        ds.close()
    }

    @Test
    fun transientSmbApiException_reconnectsWhilePermanentFailsFastWithStatus() {
        fun smbException(status: NtStatus): SMBApiException =
            SMBApiException(status.value, SMB2MessageCommandCode.SMB2_READ, "simulated ${status.name}", null)

        // Recoverable STATUS_NETWORK_SESSION_EXPIRED triggers reconnect and succeeds.
        val openCount = AtomicInteger(0)
        val dsRecover = SmbDataSource(
            readerFactory = { _, _, _ ->
                val attempt = openCount.incrementAndGet()
                object : SmbRandomAccessReader {
                    override val fileSize: Long = 32 * 1024L
                    override val encrypted: Boolean = false
                    override fun readAt(offset: Long, dest: ByteArray, destOffset: Int, length: Int): Int {
                        if (attempt == 1) throw smbException(NtStatus.STATUS_NETWORK_SESSION_EXPIRED)
                        val count = minOf(length.toLong(), fileSize - offset).toInt()
                        for (i in 0 until count) dest[destOffset + i] = expectedByte(offset + i.toLong())
                        return count
                    }
                    override fun close() {}
                }
            },
            chunkSize = 16 * 1024,
            cacheBudgetBytes = 64L * 1024L,
            maxReconnectAttempts = 2,
            reconnectBackoffMs = 1L,
            prefetchChunkCount = 0
        )
        val uri = SmbClient.buildPlayUri("rec1", "/Share/hateful8.mkv")
        dsRecover.openRaw(uri, position = 0L, length = 4096L)
        val got = readExact(dsRecover, 4096)
        assertArrayEquals(ByteArray(4096) { i -> expectedByte(i.toLong()) }, got)
        assertEquals(2, openCount.get())
        dsRecover.close()

        // Permanent STATUS_OBJECT_NAME_NOT_FOUND does NOT retry and preserves status in message.
        val permAttempts = AtomicInteger(0)
        val dsPerm = SmbDataSource(
            readerFactory = { _, _, _ ->
                permAttempts.incrementAndGet()
                throw smbException(NtStatus.STATUS_OBJECT_NAME_NOT_FOUND)
            },
            maxReconnectAttempts = 2,
            reconnectBackoffMs = 1L
        )
        var thrown: IOException? = null
        try {
            dsPerm.openRaw(uri, position = 0L, length = 1024L)
        } catch (e: IOException) {
            thrown = e
        }
        assertNotNull(thrown)
        assertEquals(1, permAttempts.get())
        assertTrue(thrown!!.message.orEmpty().contains("STATUS_OBJECT_NAME_NOT_FOUND"))
    }
}
