package com.quarkbox.app.player

import java.nio.ByteBuffer
import java.util.Locale

/**
 * Dolby Vision profile classification used by the 4-level playback fallback ladder.
 */
enum class DolbyVisionProfile {
    NONE,
    /** Profile 5 (IPT-PQ-C2): NO HDR10/SDR compatible base layer -> must skip Level 2 and go to Level 3 (Transcode). */
    PROFILE_5,
    /** Profile 7 (Blu-ray dual-layer): HDR10 base layer + EL (NAL 63) + RPU (NAL 62). */
    PROFILE_7,
    /** Profile 8 (single-layer HEVC + RPU, e.g. hev1.08.06 / dvhe.08.06 / dvh1.08.06): HDR10/HLG/SDR base layer + RPU (NAL 62). */
    PROFILE_8,
    /** Other/unknown Dolby Vision profile without a guaranteed HEVC HDR10 base layer. */
    OTHER_DV
}

/**
 * Pure-Kotlin Dolby Vision profile & decoder-name detector.
 */
object DolbyVisionProfileDetector {
    // Matches RFC6381 / Media3 DolbyVisionConfig codecs strings such as:
    // hev1.08.06, hvc1.08.06, dvhe.08.06, dvh1.08.06, dvhe.05.06, dvh1.05.07, dvhe.07.06, dvhe.08
    private val DV_HEVC_CODEC_REGEX = Regex(
        """\b(?:dvhe|dvh1|hev1|hvc1)\.(\d{2})(?:\.\d{1,2})?\b""",
        RegexOption.IGNORE_CASE
    )
    private val DV_OTHER_CODEC_REGEX = Regex(
        """\b(?:dvav|dva1)\.(\d{2})(?:\.\d{1,2})?\b""",
        RegexOption.IGNORE_CASE
    )

    fun detect(codecs: String?, sampleMimeType: String?): DolbyVisionProfile {
        val c = codecs?.trim().orEmpty()
        if (c.isNotEmpty()) {
            DV_HEVC_CODEC_REGEX.find(c)?.let { match ->
                return when (match.groupValues[1]) {
                    "08" -> DolbyVisionProfile.PROFILE_8
                    "05" -> DolbyVisionProfile.PROFILE_5
                    "07" -> DolbyVisionProfile.PROFILE_7
                    else -> DolbyVisionProfile.OTHER_DV
                }
            }
            if (DV_OTHER_CODEC_REGEX.containsMatchIn(c)) {
                return DolbyVisionProfile.OTHER_DV
            }
            val lower = c.lowercase(Locale.US)
            if (lower.contains("dvhe") || lower.contains("dvh1") ||
                lower.contains("dvav") || lower.contains("dva1")
            ) {
                return DolbyVisionProfile.OTHER_DV
            }
        }
        if (sampleMimeType.equals("video/dolby-vision", ignoreCase = true)) {
            return DolbyVisionProfile.OTHER_DV
        }
        return DolbyVisionProfile.NONE
    }

    /**
     * Only profiles with an HEVC compatible base layer (Profile 8 and Profile 7)
     * are eligible for Level 2 HDR10 base-layer fallback.
     * Profile 5 has NO base layer and must skip Level 2.
     */
    fun supportsHdr10BaseLayer(profile: DolbyVisionProfile): Boolean =
        profile == DolbyVisionProfile.PROFILE_8 || profile == DolbyVisionProfile.PROFILE_7

    fun isDolbyVision(profile: DolbyVisionProfile): Boolean =
        profile != DolbyVisionProfile.NONE

    fun isDolbyVisionDecoderName(decoderName: String?): Boolean {
        val n = decoderName?.trim()?.lowercase(Locale.US).orEmpty()
        if (n.isEmpty()) return false
        return n.contains("dolby") || n.contains("dovi") ||
            n.contains(".dv.") || n.endsWith(".dv") || n.contains("dv.decoder")
    }

    fun isHevcDecoderName(decoderName: String?): Boolean {
        val n = decoderName?.trim()?.lowercase(Locale.US).orEmpty()
        if (n.isEmpty()) return false
        if (isDolbyVisionDecoderName(n)) return false
        return n.contains("hevc") || n.contains("h265") || n.contains("h.265")
    }

    /**
     * Rewrites a DV HEVC codec tag (e.g. `hev1.08.06`) to null so Media3's MediaCodecUtil
     * queries plain `video/hevc` decoders without rejecting on Dolby Vision profile/level.
     * Non-DV codec strings are preserved unchanged.
     */
    fun stripDolbyVisionCodecTag(codecs: String?, sampleMimeType: String?): String? {
        val profile = detect(codecs, sampleMimeType)
        return if (supportsHdr10BaseLayer(profile)) null else codecs
    }

    fun profileDisplayLabel(profile: DolbyVisionProfile): String = when (profile) {
        DolbyVisionProfile.PROFILE_8 -> "杜比视界 Profile 8"
        DolbyVisionProfile.PROFILE_7 -> "杜比视界 Profile 7"
        DolbyVisionProfile.PROFILE_5 -> "杜比视界 Profile 5"
        DolbyVisionProfile.OTHER_DV -> "杜比视界"
        DolbyVisionProfile.NONE -> ""
    }
}

/**
 * Pure-Kotlin Annex-B HEVC Dolby Vision RPU (NAL type 62 / UNSPEC62) and optional
 * Enhancement Layer (NAL type 63 / UNSPEC63) filter.
 *
 * Preserves all base-layer HEVC NAL units (VPS=32, SPS=33, PPS=34, HDR10 static SEI=39/40,
 * IDR/TRAIL slices=0..31) verbatim, supporting both 3-byte (`00 00 01`) and 4-byte
 * (`00 00 00 01`) Annex-B start codes.
 *
 * Non-Annex-B buffers (no start codes found) are left completely untouched.
 */
object HevcRpuFilter {
    /** HEVC UNSPEC62: Dolby Vision RPU NAL unit type. */
    const val NAL_TYPE_DV_RPU = 62
    /** HEVC UNSPEC63: Dolby Vision Enhancement Layer (Profile 7) NAL unit type. */
    const val NAL_TYPE_DV_EL = 63
    /**
     * Minimal valid HEVC Access Unit Delimiter (NAL type 35, pic_type=2).
     * Substituted when stripping RPU/EL removes 100% of a non-EOS sample so hardware MediaCodecs
     * never receive an invalid 0-byte input buffer.
     */
    val SAFE_EMPTY_HEVC_AUD: ByteArray = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x46, 0x01, 0x50)

    data class FilterStats(
        val originalLength: Int,
        val filteredLength: Int,
        val removedNalCount: Int,
        val modified: Boolean
    )

    /** Extract 6-bit HEVC nal_unit_type from the first NAL header byte. */
    fun extractHevcNalUnitType(headerByte0: Byte): Int =
        (headerByte0.toInt() ushr 1) and 0x3F

    private fun shouldDropNalType(nalType: Int, stripEnhancementLayer: Boolean): Boolean =
        nalType == NAL_TYPE_DV_RPU || (stripEnhancementLayer && nalType == NAL_TYPE_DV_EL)

    /**
     * Returns a new ByteArray with Dolby Vision RPU NAL units removed, or a copy/slice of the
     * original bytes if no matching NAL units (or no Annex-B start codes) were found.
     */
    fun stripRpuNals(
        input: ByteArray,
        length: Int = input.size,
        stripEnhancementLayer: Boolean = false
    ): ByteArray {
        val len = length.coerceIn(0, input.size)
        if (len < 4) return input.copyOf(len)
        val out = ByteArray(len)
        val stats = filterAnnexB(
            src = input,
            srcLen = len,
            dst = out,
            stripEnhancementLayer = stripEnhancementLayer
        )
        return if (!stats.modified) {
            input.copyOf(len)
        } else {
            out.copyOf(stats.filteredLength)
        }
    }

    /**
     * Strips RPU NAL units from a flipped [ByteBuffer] (position=0, limit=sampleSize) in-place,
     * updating `buffer.position(0)` and `buffer.limit(filteredLength)` when modified.
     *
     * Accepts an optional reusable [scratch] ByteArray (e.g., owned by the video renderer) to
     * avoid per-frame allocations on 4K streams.
     */
    fun stripRpuNalsInPlace(
        buffer: ByteBuffer,
        stripEnhancementLayer: Boolean = false,
        scratch: ByteArray? = null,
        substituteAudIfEmpty: Boolean = false
    ): FilterStats {
        val origPos = buffer.position()
        val origLimit = buffer.limit()
        val len = origLimit - origPos
        if (len < 4) {
            return FilterStats(len, len, 0, modified = false)
        }

        val work = if (scratch != null && scratch.size >= len) scratch else ByteArray(len)
        buffer.get(work, 0, len)
        buffer.position(origPos)

        val stats = filterAnnexBInPlace(
            data = work,
            len = len,
            stripEnhancementLayer = stripEnhancementLayer
        )
        if (!stats.modified) {
            return stats
        }

        if (stats.filteredLength == 0 && substituteAudIfEmpty &&
            buffer.capacity() - origPos >= SAFE_EMPTY_HEVC_AUD.size
        ) {
            buffer.position(origPos)
            buffer.limit(origPos + SAFE_EMPTY_HEVC_AUD.size)
            buffer.put(SAFE_EMPTY_HEVC_AUD)
            buffer.position(origPos)
            buffer.limit(origPos + SAFE_EMPTY_HEVC_AUD.size)
            return FilterStats(
                originalLength = len,
                filteredLength = SAFE_EMPTY_HEVC_AUD.size,
                removedNalCount = stats.removedNalCount,
                modified = true
            )
        }

        buffer.position(origPos)
        buffer.put(work, 0, stats.filteredLength)
        buffer.position(origPos)
        buffer.limit(origPos + stats.filteredLength)
        return stats
    }

    /**
     * Core Annex-B scanner & compactor. Compacts kept NAL units directly into [data]
     * (output is always <= input, so forward compaction never overwrites unread bytes).
     */
    internal fun filterAnnexBInPlace(
        data: ByteArray,
        len: Int,
        stripEnhancementLayer: Boolean
    ): FilterStats {
        if (len < 4) return FilterStats(len, len, 0, modified = false)

        // First pass: check whether Annex-B start codes & any droppable NAL exist.
        // Fast-path avoids any array writes on frames without RPU NALs.
        var pos = findNextStartCode(data, 0, len)
        if (pos < 0) {
            return FilterStats(len, len, 0, modified = false)
        }

        var hasDroppable = false
        var scan = pos
        while (scan >= 0 && scan < len) {
            val scLen = startCodeLengthAt(data, scan, len)
            val headerIdx = scan + scLen
            if (headerIdx < len) {
                val nalType = extractHevcNalUnitType(data[headerIdx])
                if (shouldDropNalType(nalType, stripEnhancementLayer)) {
                    hasDroppable = true
                    break
                }
            }
            scan = findNextStartCode(data, headerIdx, len)
        }
        if (!hasDroppable) {
            return FilterStats(len, len, 0, modified = false)
        }

        // Second pass: compact kept segments forward in-place.
        var writePos = 0
        var removedCount = 0
        // Preserve any bytes before the first start code (typically 0 bytes).
        if (pos > 0) {
            writePos = pos
        }
        while (pos >= 0 && pos < len) {
            val scLen = startCodeLengthAt(data, pos, len)
            val headerIdx = pos + scLen
            val nextStart = findNextStartCode(data, headerIdx, len)
            val nalEnd = if (nextStart >= 0) nextStart else len

            val drop = headerIdx < nalEnd &&
                shouldDropNalType(extractHevcNalUnitType(data[headerIdx]), stripEnhancementLayer)
            if (drop) {
                removedCount++
            } else {
                val segLen = nalEnd - pos
                if (writePos != pos) {
                    System.arraycopy(data, pos, data, writePos, segLen)
                }
                writePos += segLen
            }
            pos = nextStart
        }

        return FilterStats(
            originalLength = len,
            filteredLength = writePos,
            removedNalCount = removedCount,
            modified = removedCount > 0
        )
    }

    private fun filterAnnexB(
        src: ByteArray,
        srcLen: Int,
        dst: ByteArray,
        stripEnhancementLayer: Boolean
    ): FilterStats {
        System.arraycopy(src, 0, dst, 0, srcLen)
        return filterAnnexBInPlace(dst, srcLen, stripEnhancementLayer)
    }

    /**
     * Finds the index of the next Annex-B start code (`00 00 00 01` or `00 00 01`) at or after [from].
     * Prefers the 4-byte start code when `00 00 00 01` appears so trailing zero of a preceding
     * NAL isn't orphaned.
     */
    private fun findNextStartCode(data: ByteArray, from: Int, len: Int): Int {
        var i = from.coerceAtLeast(0)
        val limit3 = len - 3
        while (i <= limit3) {
            if (data[i].toInt() == 0 && data[i + 1].toInt() == 0) {
                val b2 = data[i + 2].toInt()
                if (b2 == 1) {
                    return i
                }
                if (b2 == 0 && i + 3 < len && data[i + 3].toInt() == 1) {
                    return i
                }
            }
            i++
        }
        return -1
    }

    private fun startCodeLengthAt(data: ByteArray, idx: Int, len: Int): Int {
        if (idx + 3 < len &&
            data[idx].toInt() == 0 &&
            data[idx + 1].toInt() == 0 &&
            data[idx + 2].toInt() == 0 &&
            data[idx + 3].toInt() == 1
        ) {
            return 4
        }
        return 3
    }
}
