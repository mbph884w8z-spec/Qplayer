package com.quarkbox.app

import com.quarkbox.app.player.DolbyVisionProfile
import com.quarkbox.app.player.DolbyVisionProfileDetector
import com.quarkbox.app.player.HevcRpuFilter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class HevcRpuFilterTest {

    /** Builds a synthetic HEVC NAL unit with the given start code and nal_unit_type. */
    private fun nal(startCode: ByteArray, nalType: Int, payload: ByteArray): ByteArray {
        val header0 = ((nalType and 0x3F) shl 1).toByte()
        val header1: Byte = 0x01 // nuh_temporal_id_plus1 = 1
        return startCode + byteArrayOf(header0, header1) + payload
    }

    private val sc4 = byteArrayOf(0x00, 0x00, 0x00, 0x01)
    private val sc3 = byteArrayOf(0x00, 0x00, 0x01)

    @Test
    fun detectDolbyVisionProfile_parsesHev1AndDvheProfilesAndBaseLayerSupport() {
        assertEquals(
            DolbyVisionProfile.PROFILE_8,
            DolbyVisionProfileDetector.detect("hev1.08.06", "video/dolby-vision")
        )
        assertEquals(
            DolbyVisionProfile.PROFILE_8,
            DolbyVisionProfileDetector.detect("hev1.08.06", "video/hevc")
        )
        assertEquals(
            DolbyVisionProfile.PROFILE_8,
            DolbyVisionProfileDetector.detect("dvhe.08.06", null)
        )
        assertEquals(
            DolbyVisionProfile.PROFILE_8,
            DolbyVisionProfileDetector.detect("dvh1.08.09", "video/dolby-vision")
        )
        assertEquals(
            DolbyVisionProfile.PROFILE_5,
            DolbyVisionProfileDetector.detect("dvhe.05.06", "video/dolby-vision")
        )
        assertEquals(
            DolbyVisionProfile.PROFILE_5,
            DolbyVisionProfileDetector.detect("dvh1.05.07", null)
        )
        assertEquals(
            DolbyVisionProfile.PROFILE_7,
            DolbyVisionProfileDetector.detect("dvhe.07.06", "video/dolby-vision")
        )
        assertEquals(
            DolbyVisionProfile.NONE,
            DolbyVisionProfileDetector.detect("hvc1.2.4.L150.B0", "video/hevc")
        )
        assertEquals(
            DolbyVisionProfile.NONE,
            DolbyVisionProfileDetector.detect("avc1.640029", "video/avc")
        )
        assertEquals(
            DolbyVisionProfile.OTHER_DV,
            DolbyVisionProfileDetector.detect(null, "video/dolby-vision")
        )

        assertTrue(DolbyVisionProfileDetector.supportsHdr10BaseLayer(DolbyVisionProfile.PROFILE_8))
        assertTrue(DolbyVisionProfileDetector.supportsHdr10BaseLayer(DolbyVisionProfile.PROFILE_7))
        assertFalse(DolbyVisionProfileDetector.supportsHdr10BaseLayer(DolbyVisionProfile.PROFILE_5))
        assertFalse(DolbyVisionProfileDetector.supportsHdr10BaseLayer(DolbyVisionProfile.OTHER_DV))
        assertFalse(DolbyVisionProfileDetector.supportsHdr10BaseLayer(DolbyVisionProfile.NONE))

        assertNull(DolbyVisionProfileDetector.stripDolbyVisionCodecTag("hev1.08.06", "video/dolby-vision"))
        assertEquals(
            "hvc1.2.4.L150.B0",
            DolbyVisionProfileDetector.stripDolbyVisionCodecTag("hvc1.2.4.L150.B0", "video/hevc")
        )
    }

    @Test
    fun stripRpuNals_removesType62AndPreservesHdr10BaseLayerVpsSpsPpsSeiAndIdr() {
        val vps = nal(sc4, 32, byteArrayOf(0x10, 0x11))
        val sps = nal(sc4, 33, byteArrayOf(0x20, 0x21, 0x22))
        val pps = nal(sc4, 34, byteArrayOf(0x30, 0x31))
        val hdr10Sei = nal(sc4, 39, byteArrayOf(0x40, 0x41, 0x42, 0x43))
        val idr = nal(sc4, 19, byteArrayOf(0x50, 0x51, 0x52, 0x53, 0x54))
        val rpu = nal(sc4, HevcRpuFilter.NAL_TYPE_DV_RPU, byteArrayOf(0x7C, 0x01, 0x02, 0x03, 0x04))

        val input = vps + sps + pps + hdr10Sei + idr + rpu
        val expected = vps + sps + pps + hdr10Sei + idr

        assertEquals(62, HevcRpuFilter.extractHevcNalUnitType(((62 shl 1).toByte())))
        assertArrayEquals(expected, HevcRpuFilter.stripRpuNals(input))
    }

    @Test
    fun stripRpuNals_handles3ByteAnd4ByteStartCodesAndMultipleRpus() {
        val rpuFirst = nal(sc3, 62, byteArrayOf(0x01, 0x02))
        val slice = nal(sc3, 1, byteArrayOf(0x11, 0x22, 0x33))
        val rpuMiddle = nal(sc4, 62, byteArrayOf(0x03, 0x04, 0x05))
        val suffixSei = nal(sc3, 40, byteArrayOf(0x66, 0x77))
        val rpuEnd = nal(sc4, 62, byteArrayOf(0x06))

        val input = rpuFirst + slice + rpuMiddle + suffixSei + rpuEnd
        val expected = slice + suffixSei

        assertArrayEquals(expected, HevcRpuFilter.stripRpuNals(input))
    }

    @Test
    fun stripRpuNals_profile7EnhancementLayerType63ControlledByFlag() {
        val idr = nal(sc4, 20, byteArrayOf(0x0A, 0x0B))
        val el = nal(sc4, HevcRpuFilter.NAL_TYPE_DV_EL, byteArrayOf(0x0C, 0x0D))
        val rpu = nal(sc4, HevcRpuFilter.NAL_TYPE_DV_RPU, byteArrayOf(0x0E, 0x0F))

        val input = idr + el + rpu
        // Default (Profile 8): removes only RPU (62), leaves type 63 intact
        assertArrayEquals(idr + el, HevcRpuFilter.stripRpuNals(input, stripEnhancementLayer = false))
        // Profile 7 mode: removes both RPU (62) and EL (63)
        assertArrayEquals(idr, HevcRpuFilter.stripRpuNals(input, stripEnhancementLayer = true))
    }

    @Test
    fun stripRpuNalsInPlace_worksOnDirectAndHeapByteBuffersAndSkipsCleanFrames() {
        val idr = nal(sc4, 19, byteArrayOf(0x2A, 0x2B, 0x2C))
        val rpu = nal(sc4, 62, byteArrayOf(0x7A, 0x7B, 0x7C, 0x7D))
        val combined = idr + rpu

        // Direct ByteBuffer (simulating MediaCodec.getInputBuffer)
        val directBuf = ByteBuffer.allocateDirect(combined.size + 32)
        directBuf.put(combined)
        directBuf.flip()
        val scratch = ByteArray(1024)
        val stats = HevcRpuFilter.stripRpuNalsInPlace(directBuf, scratch = scratch)
        assertTrue(stats.modified)
        assertEquals(1, stats.removedNalCount)
        assertEquals(combined.size, stats.originalLength)
        assertEquals(idr.size, stats.filteredLength)
        assertEquals(0, directBuf.position())
        assertEquals(idr.size, directBuf.limit())
        val actual = ByteArray(directBuf.remaining())
        directBuf.get(actual)
        assertArrayEquals(idr, actual)

        // Frame without RPU -> fast path untouched
        val cleanBuf = ByteBuffer.wrap(idr.copyOf())
        val cleanStats = HevcRpuFilter.stripRpuNalsInPlace(cleanBuf, scratch = scratch)
        assertFalse(cleanStats.modified)
        assertEquals(0, cleanStats.removedNalCount)
        assertEquals(idr.size, cleanBuf.limit())

        // Non-Annex-B arbitrary payload -> untouched
        val nonAnnexB = byteArrayOf(0x12, 0x34, 0x56, 0x78, 0x7C, 0x01)
        assertArrayEquals(nonAnnexB, HevcRpuFilter.stripRpuNals(nonAnnexB))
    }
}
