package com.quarkbox.app

import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMB2MessageCommandCode
import com.hierynomus.mssmb2.SMBApiException
import com.quarkbox.app.player.ErrorDecision
import com.quarkbox.app.player.PlaybackDiagnosticLog
import com.quarkbox.app.player.PlaybackErrorRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

class PlaybackDiagnosticLogTest {

    @Test
    fun sanitizeMessage_redactsTokensCookiesAndPasswords() {
        val raw = "GET https://emby.local/Videos/1/stream?api_key=SECRET123&Static=true Cookie: sid=abc; X-Emby-Token=XYZ999"
        val clean = PlaybackDiagnosticLog.sanitizeMessage(raw)
        assertFalse(clean.contains("SECRET123"))
        assertFalse(clean.contains("sid=abc"))
        assertFalse(clean.contains("XYZ999"))
        assertTrue(clean.contains("Static=true"))
    }

    @Test
    fun extractExceptionChain_preservesSmbNtStatusAndCauses() {
        val smbEx = SMBApiException(
            NtStatus.STATUS_NETWORK_SESSION_EXPIRED.value,
            SMB2MessageCommandCode.SMB2_READ,
            "Read failed on share",
            null
        )
        val wrapped = IOException("SMB 读取失败 [STATUS_NETWORK_SESSION_EXPIRED]", smbEx)

        val chain = PlaybackDiagnosticLog.extractExceptionChain(wrapped)
        assertTrue(chain.contains("IOException"))
        assertTrue(chain.contains("SMBApiException"))
        assertTrue(chain.contains("STATUS_NETWORK_SESSION_EXPIRED"))
        assertEquals("SMBApiException(STATUS_NETWORK_SESSION_EXPIRED)", PlaybackDiagnosticLog.conciseCauseClass(wrapped))
    }

    @Test
    fun detectSoftwareFallback_marksSwDecodersAndIgnoresHardwareDecoders() {
        assertNull(
            PlaybackDiagnosticLog.detectSoftwareFallback(
                decoderName = "c2.qti.hevc.decoder",
                sampleMimeType = "video/hevc",
                hadVideoCodecError = false,
                priorDecoderCount = 0
            )
        )
        val swAfterErr = PlaybackDiagnosticLog.detectSoftwareFallback(
            decoderName = "c2.android.hevc.decoder",
            sampleMimeType = "video/hevc",
            hadVideoCodecError = true,
            priorDecoderCount = 1
        )
        assertEquals("已回退软解（c2.android.hevc.decoder）", swAfterErr)

        val swForAvc = PlaybackDiagnosticLog.detectSoftwareFallback(
            decoderName = "OMX.google.h264.decoder",
            sampleMimeType = "video/avc",
            hadVideoCodecError = false,
            priorDecoderCount = 0
        )
        assertEquals("已回退软解（OMX.google.h264.decoder）", swForAvc)
    }

    @Test
    fun mediaInfoRowsAndRollingLogFile_includeErrorAndSoftwareFallbackDetails() {
        val tempFile = File.createTempFile("qb_diag_test_", ".log")
        try {
            val rec1 = PlaybackErrorRecord(
                timestampMs = 1_700_000_000_000L,
                sourceType = PlaybackDiagnosticLog.sourceTypeLabel("smb:nas-1"),
                usingProxy = false,
                errorCode = 2000,
                errorCodeName = "ERROR_CODE_IO_UNSPECIFIED",
                errorKind = "NETWORK_LINK",
                exceptionChain = "IOException -> SMBApiException: [STATUS_IO_TIMEOUT]",
                decisionName = PlaybackDiagnosticLog.describeDecision(
                    ErrorDecision.BufferAndWait(refreshAuthFirst = false, delayMs = 1_500L, showStarvationHint = false)
                ),
                retrySummary = "decode=0 bufWait=1 orig=0 keepOrig=0 other=0",
                bufferedAheadMs = 0L,
                positionMs = 0L,
                mediaName = "八恶人 1080p.mkv"
            )
            repeat(5) { idx ->
                PlaybackDiagnosticLog.appendToRollingFile(
                    tempFile,
                    rec1.copy(timestampMs = rec1.timestampMs + idx * 1000L),
                    maxLines = 3
                )
            }
            val lines = tempFile.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
            assertEquals(3, lines.size)
            assertTrue(lines.last().contains("src=SMB(direct)"))
            assertTrue(lines.last().contains("ERROR_CODE_IO_UNSPECIFIED"))
            assertTrue(lines.last().contains("STATUS_IO_TIMEOUT"))

            val rows = PlaybackDiagnosticLog.formatMediaInfoRows(
                records = listOf(rec1),
                softwareFallbackNote = "已回退软解（c2.android.avc.decoder）"
            )
            val map = rows.toMap()
            assertEquals("已回退软解（c2.android.avc.decoder）", map["解码回退"])
            assertEquals("SMB", map["来源类型"])
            assertTrue(map["最新错误码"].orEmpty().contains("ERROR_CODE_IO_UNSPECIFIED"))
            assertTrue(map["异常类型"].orEmpty().contains("STATUS_IO_TIMEOUT"))
            assertNotNull(map["重试次数"])

            // Empty when no errors and no fallback
            assertTrue(PlaybackDiagnosticLog.formatMediaInfoRows(emptyList(), null).isEmpty())
            // Present even when only software fallback triggered without fatal error
            val fallbackOnly = PlaybackDiagnosticLog.formatMediaInfoRows(emptyList(), "已回退软解（c2.android.hevc.decoder）")
            assertEquals(1, fallbackOnly.size)
            assertEquals("解码回退", fallbackOnly[0].first)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun formatVideoSpecAndFilterDecoders_handleHevcMain10AndExcludeFailedHardwareCodec() {
        assertEquals(
            "H.265 Main10@L4.0 · 1920×700",
            PlaybackDiagnosticLog.formatVideoSpec("hvc1.2.4.L120.90", "video/hevc", 1920, 700)
        )
        assertEquals(
            "H.264 High@L4.1 · 1920×1080",
            PlaybackDiagnosticLog.formatVideoSpec("avc1.640029", "video/avc", 1920, 1080)
        )

        val decoders = listOf(
            "OMX.qcom.video.decoder.hevc",
            "c2.qti.hevc.decoder",
            "c2.android.hevc.decoder",
            "OMX.google.hevc.decoder"
        )
        val filtered = PlaybackDiagnosticLog.filterVideoDecoders(
            decoders = decoders,
            nameOf = { it },
            excludedNames = setOf("OMX.qcom.video.decoder.hevc"),
            softwareOnly = false
        )
        assertFalse(filtered.contains("OMX.qcom.video.decoder.hevc"))
        assertEquals("c2.android.hevc.decoder", filtered.first())

        val swOnly = PlaybackDiagnosticLog.filterVideoDecoders(
            decoders = decoders,
            nameOf = { it },
            excludedNames = emptySet(),
            softwareOnly = true
        )
        assertEquals(listOf("c2.android.hevc.decoder", "OMX.google.hevc.decoder"), swOnly)
    }
}
