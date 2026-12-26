package com.quarkbox.app

import com.quarkbox.app.data.QuarkOriginalMode
import com.quarkbox.app.player.DolbyVisionProfile
import com.quarkbox.app.player.ErrorDecision
import com.quarkbox.app.player.ErrorDecisionInput
import com.quarkbox.app.player.FormatSupportKind
import com.quarkbox.app.player.PlaybackErrorClassifier
import com.quarkbox.app.player.PlaybackErrorKind
import com.quarkbox.app.player.PlaybackFallbackStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackErrorClassifierTest {

    private fun baseInput(kind: PlaybackErrorKind) = ErrorDecisionInput(
        kind = kind,
        isQuarkOriginal = true,
        quarkOriginalMode = QuarkOriginalMode.PREFER,
        originalDirectRetryCount = 0,
        decodeRetryCount = 0,
        containerRebuildRetried = false,
        hasTranscodeFallback = true,
        streamListForceRefreshed = false,
        bufferedAheadMs = 5_000L,
        pullBps = 50_000_000L,
        mediaBps = 40_000_000L,
        usingProxy = true,
        reasonDetail = "TEST_ERR"
    )

    @Test
    fun starvation_includesZeroPullRateAndUnknownMediaBitrate() {
        // Complete stall (pullBps == 0) with empty buffer MUST count as starvation
        assertTrue(
            PlaybackErrorClassifier.isBufferStarvation(
                bufferedAheadMs = 0L,
                pullBps = 0L,
                mediaBps = 40_000_000L
            )
        )
        // Unknown media bitrate (mediaBps <= 0) with empty buffer MUST count as starvation
        assertTrue(
            PlaybackErrorClassifier.isBufferStarvation(
                bufferedAheadMs = 300L,
                pullBps = 0L,
                mediaBps = 0L
            )
        )
        assertTrue(
            PlaybackErrorClassifier.isBufferStarvation(
                bufferedAheadMs = 500L,
                pullBps = 15_000_000L,
                mediaBps = 0L
            )
        )
        // Sufficient pull rate with non-empty buffer is NOT starvation
        assertFalse(
            PlaybackErrorClassifier.isBufferStarvation(
                bufferedAheadMs = 2_000L,
                pullBps = 0L,
                mediaBps = 40_000_000L
            )
        )
        assertFalse(
            PlaybackErrorClassifier.isBufferStarvation(
                bufferedAheadMs = 200L,
                pullBps = 45_000_000L,
                mediaBps = 40_000_000L
            )
        )
    }

    @Test
    fun decodeError_whenStarved_buffersAndNeverCountsRetry() {
        val d1 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.DECODE).copy(
                bufferedAheadMs = 0L,
                pullBps = 0L,
                mediaBps = 40_000_000L,
                pullRateMeasurable = true,
                bufferWaitRetryAttempt = 0
            )
        )
        assertEquals(ErrorDecision.BufferAndWait(refreshAuthFirst = false, delayMs = 1_500L, showStarvationHint = true), d1)

        // Unknown media bitrate (mediaBps == 0L): still buffers in-place without counting decode retry,
        // but does NOT claim "供数不足" since bitrate is unknown.
        val d2 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.DECODE).copy(
                bufferedAheadMs = 100L,
                pullBps = 5_000_000L,
                mediaBps = 0L,
                pullRateMeasurable = true,
                bufferWaitRetryAttempt = 1
            )
        )
        assertEquals(ErrorDecision.BufferAndWait(refreshAuthFirst = true, delayMs = 1_500L, showStarvationHint = false), d2)

        val dExpired = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.DECODE).copy(
                bufferedAheadMs = 0L,
                pullBps = 0L,
                mediaBps = 40_000_000L,
                pullRateMeasurable = true,
                bufferWaitRetryAttempt = 0,
                reasonDetail = "ERROR_CODE_IO_BAD_HTTP_STATUS"
            )
        )
        assertEquals(ErrorDecision.BufferAndWait(refreshAuthFirst = true, delayMs = 1_500L, showStarvationHint = true), dExpired)
    }

    @Test
    fun unmeasurableSource_emptyBuffer_keepsInPlaceRetryWithoutStarvationHint() {
        assertFalse(PlaybackErrorClassifier.isMeasurablePullSource("smb:nas-1"))
        assertFalse(PlaybackErrorClassifier.isMeasurablePullSource("smb"))
        assertFalse(PlaybackErrorClassifier.isMeasurablePullSource("local"))
        assertFalse(PlaybackErrorClassifier.isMeasurablePullSource("file"))
        assertTrue(PlaybackErrorClassifier.isMeasurablePullSource("quark"))
        assertTrue(PlaybackErrorClassifier.isMeasurablePullSource("115"))
        assertTrue(PlaybackErrorClassifier.isMeasurablePullSource("webdav:dav-1"))
        assertTrue(PlaybackErrorClassifier.isMeasurablePullSource("emby:srv-1"))

        // SMB/local pullBps=0 MUST NOT be treated as starvation evidence.
        assertFalse(
            PlaybackErrorClassifier.isBufferStarvation(
                bufferedAheadMs = 0L,
                pullBps = 0L,
                mediaBps = 6_400_000L,
                pullRateMeasurable = false
            )
        )
        assertFalse(
            PlaybackErrorClassifier.shouldShowStarvationHint(
                bufferedAheadMs = 0L,
                pullBps = 0L,
                mediaBps = 6_400_000L,
                pullRateMeasurable = false
            )
        )

        // Classification behavior (non-terminating, in-place retry) stays intact,
        // while showStarvationHint is strictly false so SMB never pops "供数不足".
        val smbDecision = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.DECODE).copy(
                isQuarkOriginal = false,
                usingProxy = false,
                bufferedAheadMs = 0L,
                pullBps = 0L,
                mediaBps = 6_400_000L,
                pullRateMeasurable = false
            )
        )
        assertEquals(
            ErrorDecision.BufferAndWait(
                refreshAuthFirst = false,
                delayMs = 1_500L,
                showStarvationHint = false
            ),
            smbDecision
        )
    }

    @Test
    fun measurableSource_pullBelowMediaBitrate_stillShowsStarvationHint() {
        assertTrue(
            PlaybackErrorClassifier.shouldShowStarvationHint(
                bufferedAheadMs = 200L,
                pullBps = 3_000_000L,
                mediaBps = 12_000_000L,
                pullRateMeasurable = true
            )
        )
        assertFalse(
            PlaybackErrorClassifier.shouldShowStarvationHint(
                bufferedAheadMs = 200L,
                pullBps = 15_000_000L,
                mediaBps = 12_000_000L,
                pullRateMeasurable = true
            )
        )
        val embyStarved = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.DECODE).copy(
                isQuarkOriginal = false,
                usingProxy = false,
                bufferedAheadMs = 100L,
                pullBps = 2_000_000L,
                mediaBps = 8_000_000L,
                pullRateMeasurable = true
            )
        )
        assertEquals(
            ErrorDecision.BufferAndWait(
                refreshAuthFirst = false,
                delayMs = 1_500L,
                showStarvationHint = true
            ),
            embyStarved
        )
    }

    @Test
    fun decodeError_retriesInPlaceWith1sAnd2sBackoff_thenStepsToTranscodeOrPanelOn3rd() {
        val r1 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.DECODE).copy(decodeRetryCount = 0)
        )
        assertEquals(ErrorDecision.RetryDecodeInPlace(attempt = 1, delayMs = 1_000L), r1)

        val r2 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.DECODE).copy(decodeRetryCount = 1)
        )
        assertEquals(ErrorDecision.RetryDecodeInPlace(attempt = 2, delayMs = 2_000L), r2)

        // 3rd failure with transcode available (PREFER mode) -> Level 3 transcode fallback
        val r3 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.DECODE).copy(decodeRetryCount = 2, hasTranscodeFallback = true)
        )
        assertTrue(r3 is ErrorDecision.DegradeToTranscode)
        assertTrue((r3 as ErrorDecision.DegradeToTranscode).fromDecodeFailure)

        // 3rd failure with no transcode -> Level 4 diagnostic panel
        val r3NoTranscode = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.DECODE).copy(
                decodeRetryCount = 2,
                hasTranscodeFallback = false,
                streamListForceRefreshed = true
            )
        )
        assertTrue(r3NoTranscode is ErrorDecision.ShowDecodeFailurePanel)
        val panel = r3NoTranscode as ErrorDecision.ShowDecodeFailurePanel
        assertEquals("解码失败", panel.title)
        assertTrue(panel.message.contains("卡在第 1 级"))
        assertTrue(panel.message.contains("无可用转码流"))
        assertFalse(panel.allowSwitchTranscode)
    }

    @Test
    fun decodeError_noTranscodeAfterRefresh_showsDistinctCopyNeverFatal() {
        val r = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.DECODE).copy(
                decodeRetryCount = 2,
                hasTranscodeFallback = false,
                streamListForceRefreshed = true
            )
        )
        assertTrue(r is ErrorDecision.ShowDecodeFailurePanel)
        val panel = r as ErrorDecision.ShowDecodeFailurePanel
        assertEquals("解码失败", panel.title)
        assertTrue(panel.message.contains("无可用转码流"))
        assertFalse(panel.allowSwitchTranscode)
    }

    @Test
    fun unsupportedFormat_noTranscode_skipsThreeRetriesAndOpensDecodePanelImmediately() {
        val r = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.UNSUPPORTED_FORMAT).copy(
                decodeRetryCount = 0,
                hasTranscodeFallback = false,
                streamListForceRefreshed = true
            )
        )
        assertTrue(r is ErrorDecision.ShowDecodeFailurePanel)
        val panel = r as ErrorDecision.ShowDecodeFailurePanel
        assertEquals("解码失败", panel.title)
        assertTrue(panel.message.contains("卡在第 1 级"))
    }

    @Test
    fun containerParse_rebuildsProxyOnce_thenOpensDecodePanelWithoutLinkDowngrade() {
        val first = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.CONTAINER_PARSE).copy(containerRebuildRetried = false)
        )
        assertTrue(first is ErrorDecision.RebuildProxyAndRetry)

        val second = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.CONTAINER_PARSE).copy(containerRebuildRetried = true)
        )
        assertTrue(second is ErrorDecision.ShowDecodeFailurePanel)
        assertEquals("解码失败", (second as ErrorDecision.ShowDecodeFailurePanel).title)
    }

    @Test
    fun networkError_exhaustedWithNoTranscode_refreshesStreamListThenKeepsOriginalBuffering() {
        val retry = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.NETWORK_LINK).copy(originalDirectRetryCount = 0)
        )
        assertTrue(retry is ErrorDecision.RetryOriginalDirect)

        val refreshFirst = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.NETWORK_LINK).copy(
                originalDirectRetryCount = 2,
                hasTranscodeFallback = false,
                streamListForceRefreshed = false
            )
        )
        assertEquals(ErrorDecision.RefreshStreamListForFallback(fromDecodeFailure = false), refreshFirst)

        val keep1 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.NETWORK_LINK).copy(
                originalDirectRetryCount = 2,
                hasTranscodeFallback = false,
                streamListForceRefreshed = true,
                keepOriginalRetryAttempt = 0
            )
        )
        assertEquals(ErrorDecision.KeepOriginalAndBuffer("TEST_ERR", attempt = 1, delayMs = 3_000L), keep1)

        val keep2 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.NETWORK_LINK).copy(
                originalDirectRetryCount = 2,
                hasTranscodeFallback = false,
                streamListForceRefreshed = true,
                keepOriginalRetryAttempt = 1
            )
        )
        assertEquals(ErrorDecision.KeepOriginalAndBuffer("TEST_ERR", attempt = 2, delayMs = 6_000L), keep2)

        val keep3 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.NETWORK_LINK).copy(
                originalDirectRetryCount = 2,
                hasTranscodeFallback = false,
                streamListForceRefreshed = true,
                keepOriginalRetryAttempt = 2
            )
        )
        assertEquals(ErrorDecision.KeepOriginalAndBuffer("TEST_ERR", attempt = 3, delayMs = 12_000L), keep3)

        val keepCapped = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.NETWORK_LINK).copy(
                originalDirectRetryCount = 2,
                hasTranscodeFallback = false,
                streamListForceRefreshed = true,
                keepOriginalRetryAttempt = 9
            )
        )
        assertEquals(ErrorDecision.KeepOriginalAndBuffer("TEST_ERR", attempt = 10, delayMs = 12_000L), keepCapped)
    }

    @Test
    fun otherError_retriesInPlaceWithoutAutoDowngrade() {
        val r1 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.OTHER).copy(otherRetryCount = 0, hasTranscodeFallback = true)
        )
        assertEquals(ErrorDecision.RetryOtherInPlace(attempt = 1, delayMs = 1_000L), r1)

        val r2 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.OTHER).copy(otherRetryCount = 1, hasTranscodeFallback = true)
        )
        assertEquals(ErrorDecision.RetryOtherInPlace(attempt = 2, delayMs = 2_000L), r2)

        val r3 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.OTHER).copy(otherRetryCount = 2, hasTranscodeFallback = true)
        )
        assertTrue(r3 is ErrorDecision.ShowDecodeFailurePanel)
        val panel = r3 as ErrorDecision.ShowDecodeFailurePanel
        assertEquals("播放失败", panel.title)
        assertFalse(panel.allowSwitchTranscode)
    }

    @Test
    fun networkError_onlyMode_neverAutoDowngrades() {
        val res = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.NETWORK_LINK).copy(
                quarkOriginalMode = QuarkOriginalMode.ONLY,
                originalDirectRetryCount = 2,
                hasTranscodeFallback = true
            )
        )
        assertTrue(res is ErrorDecision.ShowLinkUnavailablePanel)
        assertEquals("直链不可用", (res as ErrorDecision.ShowLinkUnavailablePanel).title)
    }

    @Test
    fun readyResetThreshold_isTenSeconds() {
        assertEquals(10_000L, PlaybackErrorClassifier.READY_RESET_PLAYING_MS)
    }

    @Test
    fun exceedsCapabilities_andUnsupportedOrInitError_withEmptyBufferAndSmb_neverBufferAndWait() {
        assertEquals(
            FormatSupportKind.NO_EXCEEDS_CAPABILITIES,
            PlaybackErrorClassifier.detectFormatSupport(3, null)
        )
        assertEquals(
            FormatSupportKind.NO_EXCEEDS_CAPABILITIES,
            PlaybackErrorClassifier.detectFormatSupport(
                null,
                "MediaCodecVideoRenderer error, format_supported=NO_EXCEEDS_CAPABILITIES"
            )
        )
        assertEquals(
            FormatSupportKind.NO_UNSUPPORTED_TYPE,
            PlaybackErrorClassifier.detectFormatSupport(0, null)
        )
        assertEquals(
            FormatSupportKind.NO_UNSUPPORTED_DRM,
            PlaybackErrorClassifier.detectFormatSupport(2, null)
        )

        // Starvation eligibility: ONLY ERROR_CODE_DECODING_FAILED (4003) + SUPPORTED.
        assertTrue(PlaybackErrorClassifier.isStarvationEligible(4003, FormatSupportKind.SUPPORTED, 4003))
        assertFalse(PlaybackErrorClassifier.isStarvationEligible(4003, FormatSupportKind.NO_EXCEEDS_CAPABILITIES, 4003))
        assertFalse(PlaybackErrorClassifier.isStarvationEligible(4001, FormatSupportKind.SUPPORTED, 4003))
        assertFalse(PlaybackErrorClassifier.isStarvationEligible(4005, FormatSupportKind.NO_UNSUPPORTED_TYPE, 4003))

        // Real-device non-DV HEVC Main10 exceeds HW capabilities, SMB (no transcode), buffer=0:
        // Video software fallback is removed -> directly opens Level 4 diagnostic panel (never BufferAndWait).
        val nonDvSmb = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.UNSUPPORTED_FORMAT).copy(
                isQuarkOriginal = false,
                usingProxy = false,
                hasTranscodeFallback = false,
                streamListForceRefreshed = true,
                bufferedAheadMs = 0L,
                pullBps = 0L,
                mediaBps = 6_400_000L,
                pullRateMeasurable = false,
                formatSupport = FormatSupportKind.NO_EXCEEDS_CAPABILITIES,
                allowStarvationBufferWait = false,
                failedDecoderName = "OMX.qcom.video.decoder.hevc",
                formatSpecSummary = "H.265 Main10@L4.0 · 1920×700"
            )
        )
        assertTrue(nonDvSmb is ErrorDecision.ShowDecodeFailurePanel)
        val panel = nonDvSmb as ErrorDecision.ShowDecodeFailurePanel
        assertEquals("解码失败", panel.title)
        assertTrue(panel.message.contains("卡在第 1 级"))
        assertTrue(panel.message.contains("H.265 Main10@L4.0 · 1920×700"))

        // NO_UNSUPPORTED_TYPE / NO_UNSUPPORTED_DRM with buffer=0 must never BufferAndWait.
        for (support in listOf(FormatSupportKind.NO_UNSUPPORTED_TYPE, FormatSupportKind.NO_UNSUPPORTED_DRM)) {
            val res = PlaybackErrorClassifier.decide(
                baseInput(PlaybackErrorKind.DECODE).copy(
                    bufferedAheadMs = 0L,
                    pullBps = 0L,
                    pullRateMeasurable = false,
                    formatSupport = support,
                    allowStarvationBufferWait = false,
                    hasTranscodeFallback = false,
                    streamListForceRefreshed = true
                )
            )
            assertFalse("Must never BufferAndWait for $support", res is ErrorDecision.BufferAndWait)
            assertTrue(res is ErrorDecision.ShowDecodeFailurePanel)
        }
    }

    @Test
    fun ladder_dvProfile8_failsAtLevel1_stepsToHdr10NeverSkipsToTranscode() {
        // Real-device 《峡湾》 repro 1: hev1.08.06 NO_EXCEEDS_CAPABILITIES even when transcode exists
        val step1 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.UNSUPPORTED_FORMAT).copy(
                hasTranscodeFallback = true,
                formatSupport = FormatSupportKind.NO_EXCEEDS_CAPABILITIES,
                allowStarvationBufferWait = false,
                fallbackStage = PlaybackFallbackStage.DV_NATIVE,
                dolbyVisionProfile = DolbyVisionProfile.PROFILE_8,
                formatSpecSummary = "Dolby Vision Profile 8 (hev1.08.06) · 3840×2160"
            )
        )
        assertEquals(ErrorDecision.FallbackToHdr10BaseLayer(DolbyVisionProfile.PROFILE_8), step1)

        // Real-device 《峡湾》 repro 2: Media3 silently fell back to HEVC decoder without RPU filter -> Error 0x800
        val step1Hevc800 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.DECODE).copy(
                hasTranscodeFallback = true,
                bufferedAheadMs = 0L,
                pullRateMeasurable = false,
                formatSupport = FormatSupportKind.SUPPORTED,
                allowStarvationBufferWait = true,
                fallbackStage = PlaybackFallbackStage.DV_NATIVE,
                dolbyVisionProfile = DolbyVisionProfile.PROFILE_8,
                failedOnHevcFallbackForDv = true,
                failedDecoderName = "c2.amlogic.hevc.decoder",
                reasonDetail = "ERROR_CODE_DECODING_FAILED · CodecException"
            )
        )
        assertEquals(ErrorDecision.FallbackToHdr10BaseLayer(DolbyVisionProfile.PROFILE_8), step1Hevc800)

        // Level 2 HDR10 still fails with transcode available -> Level 3 Transcode
        val step2ToTranscode = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.UNSUPPORTED_FORMAT).copy(
                hasTranscodeFallback = true,
                fallbackStage = PlaybackFallbackStage.HDR10_BASE_LAYER,
                dolbyVisionProfile = DolbyVisionProfile.PROFILE_8,
                formatSpecSummary = "H.265 · 3840×2160"
            )
        )
        assertTrue(step2ToTranscode is ErrorDecision.DegradeToTranscode)
        val degrade = step2ToTranscode as ErrorDecision.DegradeToTranscode
        assertTrue(degrade.fromDecodeFailure)
        assertTrue(degrade.toastMessage.contains("HDR10"))
    }

    @Test
    fun ladder_dvProfile5_skipsHdr10AndGoesDirectToTranscodeOrPanel() {
        // Profile 5 has NO HDR10 base layer -> skip Level 2, go directly to Level 3 Transcode
        val p5ToTranscode = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.UNSUPPORTED_FORMAT).copy(
                hasTranscodeFallback = true,
                fallbackStage = PlaybackFallbackStage.DV_NATIVE,
                dolbyVisionProfile = DolbyVisionProfile.PROFILE_5,
                formatSpecSummary = "Dolby Vision Profile 5 (dvhe.05.06) · 3840×2160"
            )
        )
        assertTrue(p5ToTranscode is ErrorDecision.DegradeToTranscode)
        val degrade = p5ToTranscode as ErrorDecision.DegradeToTranscode
        assertTrue(degrade.fromDecodeFailure)
        assertTrue(degrade.toastMessage.contains("Profile 5"))

        // Profile 5 with no transcode -> Level 4 diagnostic panel explaining stuck at Level 1
        val p5NoTranscode = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.UNSUPPORTED_FORMAT).copy(
                isQuarkOriginal = false,
                hasTranscodeFallback = false,
                streamListForceRefreshed = true,
                fallbackStage = PlaybackFallbackStage.DV_NATIVE,
                dolbyVisionProfile = DolbyVisionProfile.PROFILE_5,
                formatSpecSummary = "Dolby Vision Profile 5 (dvhe.05.06) · 3840×2160"
            )
        )
        assertTrue(p5NoTranscode is ErrorDecision.ShowDecodeFailurePanel)
        val panel = p5NoTranscode as ErrorDecision.ShowDecodeFailurePanel
        assertEquals("解码失败", panel.title)
        assertTrue(panel.message.contains("卡在第 1 级"))
        assertTrue(panel.message.contains("Profile 5"))
        assertTrue(panel.message.contains("无可用转码流"))
        assertFalse(panel.allowSwitchTranscode)
    }

    @Test
    fun ladder_noTranscodeAndLevel3Failure_showDiagnosticPanelWithStuckStage() {
        // Level 2 HDR10 fails with no transcode -> Level 4 panel stating Level 2
        val l2NoTranscode = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.UNSUPPORTED_FORMAT).copy(
                isQuarkOriginal = false,
                hasTranscodeFallback = false,
                streamListForceRefreshed = true,
                fallbackStage = PlaybackFallbackStage.HDR10_BASE_LAYER,
                dolbyVisionProfile = DolbyVisionProfile.PROFILE_8
            )
        )
        assertTrue(l2NoTranscode is ErrorDecision.ShowDecodeFailurePanel)
        val p2 = l2NoTranscode as ErrorDecision.ShowDecodeFailurePanel
        assertTrue(p2.message.contains("卡在第 2 级"))
        assertTrue(p2.message.contains("无可用转码流"))
        assertFalse(p2.allowSwitchTranscode)

        // Level 3 Transcode decode fails -> Level 4 panel stating Level 3
        val l3Fail = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.UNSUPPORTED_FORMAT).copy(
                isQuarkOriginal = false,
                hasTranscodeFallback = false,
                streamListForceRefreshed = true,
                fallbackStage = PlaybackFallbackStage.TRANSCODE,
                dolbyVisionProfile = DolbyVisionProfile.PROFILE_8
            )
        )
        assertTrue(l3Fail is ErrorDecision.ShowDecodeFailurePanel)
        val p3 = l3Fail as ErrorDecision.ShowDecodeFailurePanel
        assertTrue(p3.message.contains("卡在第 3 级"))
        assertFalse(p3.allowSwitchTranscode)
    }

    @Test
    fun ladder_quarkOnlyMode_neverAutoTranscodes_offersManualTranscodeButtonOnPanel() {
        // P8 Level 2 fails in Quark ONLY mode -> opens Level 4 panel with manual transcode switch
        val onlyPanel = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.UNSUPPORTED_FORMAT).copy(
                isQuarkOriginal = true,
                quarkOriginalMode = QuarkOriginalMode.ONLY,
                hasTranscodeFallback = true,
                fallbackStage = PlaybackFallbackStage.HDR10_BASE_LAYER,
                dolbyVisionProfile = DolbyVisionProfile.PROFILE_8
            )
        )
        assertTrue(onlyPanel is ErrorDecision.ShowDecodeFailurePanel)
        val panel = onlyPanel as ErrorDecision.ShowDecodeFailurePanel
        assertEquals("解码失败", panel.title)
        assertTrue(panel.message.contains("仅原画直连"))
        assertTrue(panel.message.contains("卡在第 2 级"))
        assertTrue(panel.allowSwitchTranscode)

        // P5 Level 1 fails in Quark ONLY mode -> also respects ONLY, never auto-downgrades
        val onlyP5 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.UNSUPPORTED_FORMAT).copy(
                isQuarkOriginal = true,
                quarkOriginalMode = QuarkOriginalMode.ONLY,
                hasTranscodeFallback = true,
                fallbackStage = PlaybackFallbackStage.DV_NATIVE,
                dolbyVisionProfile = DolbyVisionProfile.PROFILE_5
            )
        )
        assertTrue(onlyP5 is ErrorDecision.ShowDecodeFailurePanel)
        assertTrue((onlyP5 as ErrorDecision.ShowDecodeFailurePanel).allowSwitchTranscode)
    }

    @Test
    fun ladder_normalWorkingDv_transientStarvationOrNetwork_doesNotMisDowngrade() {
        // Working DV stream hits buffer starvation -> stays Level 1 BufferAndWait (never HDR10 / Transcode)
        val dvStarved = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.DECODE).copy(
                bufferedAheadMs = 100L,
                pullBps = 2_000_000L,
                mediaBps = 25_000_000L,
                pullRateMeasurable = true,
                formatSupport = FormatSupportKind.SUPPORTED,
                allowStarvationBufferWait = true,
                fallbackStage = PlaybackFallbackStage.DV_NATIVE,
                dolbyVisionProfile = DolbyVisionProfile.PROFILE_8,
                failedOnHevcFallbackForDv = false
            )
        )
        assertEquals(
            ErrorDecision.BufferAndWait(refreshAuthFirst = false, delayMs = 1_500L, showStarvationHint = true),
            dvStarved
        )

        // Working DV stream hits transient network error -> existing original direct retry unchanged
        val dvNet = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.NETWORK_LINK).copy(
                originalDirectRetryCount = 0,
                fallbackStage = PlaybackFallbackStage.DV_NATIVE,
                dolbyVisionProfile = DolbyVisionProfile.PROFILE_8
            )
        )
        assertTrue(dvNet is ErrorDecision.RetryOriginalDirect)
    }

    @Test
    fun supportedDecodingFailed_withEmptyBuffer_stillBuffersUntilFiveConsecutiveCap() {
        // 5 consecutive BufferAndWait attempts at same position (0..4) stay in BufferAndWait.
        for (attempt in 0 until PlaybackErrorClassifier.MAX_CONSECUTIVE_BUFFER_WAIT_AT_SAME_POS) {
            val d = PlaybackErrorClassifier.decide(
                baseInput(PlaybackErrorKind.DECODE).copy(
                    isQuarkOriginal = false,
                    usingProxy = false,
                    bufferedAheadMs = 0L,
                    pullBps = 0L,
                    mediaBps = 6_400_000L,
                    pullRateMeasurable = false,
                    formatSupport = FormatSupportKind.SUPPORTED,
                    allowStarvationBufferWait = true,
                    consecutiveBufferWaitCount = attempt
                )
            )
            assertEquals(
                ErrorDecision.BufferAndWait(refreshAuthFirst = false, delayMs = 1_500L, showStarvationHint = false),
                d
            )
        }

        // Exceeding 5 consecutive BufferAndWait attempts at the same position escalates to decode failure panel.
        val escalated = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.DECODE).copy(
                isQuarkOriginal = false,
                usingProxy = false,
                hasTranscodeFallback = false,
                streamListForceRefreshed = true,
                bufferedAheadMs = 0L,
                pullBps = 0L,
                mediaBps = 6_400_000L,
                pullRateMeasurable = false,
                formatSupport = FormatSupportKind.SUPPORTED,
                allowStarvationBufferWait = true,
                consecutiveBufferWaitCount = PlaybackErrorClassifier.MAX_CONSECUTIVE_BUFFER_WAIT_AT_SAME_POS
            )
        )
        assertTrue("Must escalate after >5 BufferAndWait retries", escalated is ErrorDecision.ShowDecodeFailurePanel)
        val panel = escalated as ErrorDecision.ShowDecodeFailurePanel
        assertEquals("解码失败", panel.title)
    }
}
