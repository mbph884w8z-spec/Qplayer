package com.quarkbox.app

import androidx.media3.common.MimeTypes
import com.quarkbox.app.data.QuarkOriginalMode
import com.quarkbox.app.data.VideoVariant
import com.quarkbox.app.player.DeviceVideoCapabilities
import com.quarkbox.app.player.DolbyVisionProfile
import com.quarkbox.app.player.DolbyVisionProfileDetector
import com.quarkbox.app.player.ErrorDecision
import com.quarkbox.app.player.ErrorDecisionInput
import com.quarkbox.app.player.FirstFrameTimeoutAction
import com.quarkbox.app.player.FormatSupportKind
import com.quarkbox.app.player.HevcRpuFilter
import com.quarkbox.app.player.PlaybackErrorClassifier
import com.quarkbox.app.player.PlaybackErrorKind
import com.quarkbox.app.player.PlaybackFallbackEngine
import com.quarkbox.app.player.PlaybackFallbackStage
import com.quarkbox.app.player.PrecheckDecision
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class PlaybackFallbackEngineTest {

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
    fun resolveExplicitMimeType_doesNotForceM3u8OnQuarkFmp4Transcodes() {
        val fmp4 = VideoVariant(
            resolution = "4k",
            url = "https://play.quark.cn/stream/4k.mp4?token=abc",
            format = "fmp4",
            isTranscode = true
        )
        assertNull(PlaybackFallbackEngine.resolveExplicitMimeType(fmp4))

        val mp4NoFmt = VideoVariant(
            resolution = "super",
            url = "https://play.quark.cn/stream/1080p.mp4",
            format = "",
            isTranscode = true
        )
        assertNull(PlaybackFallbackEngine.resolveExplicitMimeType(mp4NoFmt))

        val m3u8ByFmt = VideoVariant(
            resolution = "4k",
            url = "https://play.quark.cn/stream/video?id=123",
            format = "m3u8",
            isTranscode = true
        )
        assertEquals(MimeTypes.APPLICATION_M3U8, PlaybackFallbackEngine.resolveExplicitMimeType(m3u8ByFmt))

        val m3u8ByUrl = VideoVariant(
            resolution = "hls_safe_1080p",
            url = "https://emby.local/Videos/1/master.m3u8?MaxWidth=1920",
            format = "",
            isTranscode = true
        )
        assertEquals(MimeTypes.APPLICATION_M3U8, PlaybackFallbackEngine.resolveExplicitMimeType(m3u8ByUrl))
    }

    @Test
    fun pickNextDecodeFallback_quarkStepsDownQualityFirstWithoutRepeatingTriedUrls() {
        val orig = VideoVariant(resolution = "original", url = "https://dl.quark.cn/orig.mkv", isTranscode = false)
        val v4k = VideoVariant(resolution = "4k", url = "https://play.quark.cn/4k.mp4", format = "fmp4", isTranscode = true)
        val v2k = VideoVariant(resolution = "2k", url = "https://play.quark.cn/2k.mp4", format = "fmp4", isTranscode = true)
        val v1080 = VideoVariant(resolution = "super", url = "https://play.quark.cn/1080.m3u8", format = "m3u8", isTranscode = true)
        val v720 = VideoVariant(resolution = "high", url = "https://play.quark.cn/720.m3u8", format = "m3u8", isTranscode = true)
        val all = listOf(orig, v4k, v2k, v1080, v720)

        val tried = HashSet<String>()
        tried.add(orig.url)

        val step1 = PlaybackFallbackEngine.pickNextDecodeFallback(all, tried, orig, isQuarkProvider = true, isEmbyProvider = false)
        assertEquals(v4k, step1)

        tried.add(v4k.url)
        val step2 = PlaybackFallbackEngine.pickNextDecodeFallback(all, tried, v4k, isQuarkProvider = true, isEmbyProvider = false)
        assertEquals(v2k, step2)

        tried.add(v2k.url)
        val step3 = PlaybackFallbackEngine.pickNextDecodeFallback(all, tried, v2k, isQuarkProvider = true, isEmbyProvider = false)
        assertEquals(v1080, step3)

        tried.add(v1080.url)
        val step4 = PlaybackFallbackEngine.pickNextDecodeFallback(all, tried, v1080, isQuarkProvider = true, isEmbyProvider = false)
        assertEquals(v720, step4)

        tried.add(v720.url)
        val exhausted = PlaybackFallbackEngine.pickNextDecodeFallback(all, tried, v720, isQuarkProvider = true, isEmbyProvider = false)
        assertNull(exhausted)
    }

    @Test
    fun pickNextDecodeFallback_embyPrefersSaferDirectThenPrimaryHlsThenSafe1080pHls() {
        val d4k = VideoVariant(
            resolution = "original", url = "https://emby/stream?ms=4k", width = 3840, height = 2160,
            codec = "hevc", mediaSourceId = "ms4k", isTranscode = false
        )
        val d1080 = VideoVariant(
            resolution = "emby_v1", url = "https://emby/stream?ms=1080", width = 1920, height = 1080,
            codec = "h264", mediaSourceId = "ms1080", isTranscode = false
        )
        val hlsPrimary = VideoVariant(
            resolution = "hls_fallback", url = "https://emby/master.m3u8?ms=4k", width = 3840, height = 2160,
            codec = "h264", format = "m3u8", mediaSourceId = "ms4k", isTranscode = true
        )
        val hlsSafe = VideoVariant(
            resolution = "hls_safe_1080p", url = "https://emby/master.m3u8?ms=4k&MaxWidth=1920", width = 1920, height = 1080,
            codec = "h264", format = "m3u8", mediaSourceId = "ms4k", isTranscode = true
        )
        val all = listOf(d4k, d1080, hlsPrimary, hlsSafe)

        val tried = hashSetOf(d4k.url)
        val s1 = PlaybackFallbackEngine.pickNextDecodeFallback(all, tried, d4k, isQuarkProvider = false, isEmbyProvider = true)
        assertEquals(d1080, s1)

        tried.add(d1080.url)
        val s2 = PlaybackFallbackEngine.pickNextDecodeFallback(all, tried, d1080, isQuarkProvider = false, isEmbyProvider = true)
        assertEquals(hlsPrimary, s2)

        tried.add(hlsPrimary.url)
        val s3 = PlaybackFallbackEngine.pickNextDecodeFallback(all, tried, hlsPrimary, isQuarkProvider = false, isEmbyProvider = true)
        assertEquals(hlsSafe, s3)
    }

    @Test
    fun precheck_isConservativeOnAmbiguousTablesAndSkipsProvablyUnsupportedDv() {
        // Probe failed -> never pre-skip
        assertEquals(
            PrecheckDecision.None,
            PlaybackFallbackEngine.evaluatePrecheck(
                profile = DolbyVisionProfile.PROFILE_8,
                capabilities = DeviceVideoCapabilities(probeSucceeded = false),
                isQuarkOriginal = true,
                quarkOriginalMode = QuarkOriginalMode.PREFER,
                hasTranscodeFallback = true
            )
        )

        // Device supports DV P8 (e.g. TCL TV where SMB P8 works) -> do NOT pre-skip P8, DO pre-skip P7 & P5
        val p8OnlyTv = DeviceVideoCapabilities(
            probeSucceeded = true,
            hasDolbyVisionDecoder = true,
            supportedDvProfiles = setOf(DolbyVisionProfile.PROFILE_8)
        )
        assertEquals(
            PrecheckDecision.None,
            PlaybackFallbackEngine.evaluatePrecheck(
                profile = DolbyVisionProfile.PROFILE_8,
                capabilities = p8OnlyTv,
                isQuarkOriginal = true,
                quarkOriginalMode = QuarkOriginalMode.PREFER,
                hasTranscodeFallback = true
            )
        )
        val p7Decision = PlaybackFallbackEngine.evaluatePrecheck(
            profile = DolbyVisionProfile.PROFILE_7,
            capabilities = p8OnlyTv,
            isQuarkOriginal = true,
            quarkOriginalMode = QuarkOriginalMode.PREFER,
            hasTranscodeFallback = true
        )
        assertTrue(p7Decision is PrecheckDecision.StartHdr10BaseLayer)

        val p5Decision = PlaybackFallbackEngine.evaluatePrecheck(
            profile = DolbyVisionProfile.PROFILE_5,
            capabilities = p8OnlyTv,
            isQuarkOriginal = true,
            quarkOriginalMode = QuarkOriginalMode.PREFER,
            hasTranscodeFallback = true
        )
        assertTrue(p5Decision is PrecheckDecision.StartTranscode)

        // Quark ONLY mode -> P5 must NOT auto-precheck to server transcode
        assertEquals(
            PrecheckDecision.None,
            PlaybackFallbackEngine.evaluatePrecheck(
                profile = DolbyVisionProfile.PROFILE_5,
                capabilities = p8OnlyTv,
                isQuarkOriginal = true,
                quarkOriginalMode = QuarkOriginalMode.ONLY,
                hasTranscodeFallback = true
            )
        )

        // DV decoder exists with empty profileLevels -> conservative, never pre-skip
        assertEquals(
            PrecheckDecision.None,
            PlaybackFallbackEngine.evaluatePrecheck(
                profile = DolbyVisionProfile.PROFILE_8,
                capabilities = DeviceVideoCapabilities(
                    probeSucceeded = true,
                    hasDolbyVisionDecoder = true,
                    supportedDvProfiles = emptySet()
                ),
                isQuarkOriginal = true,
                quarkOriginalMode = QuarkOriginalMode.PREFER,
                hasTranscodeFallback = true
            )
        )
    }

    @Test
    fun precheckRollback_rollsBackOnceToNativeLevel1WhenPrecheckedStageFails() {
        // Pre-check jumped to HDR10 (skipping Level 1), and HDR10 failed -> roll back ONCE to native Level 1
        val rollback = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.UNSUPPORTED_FORMAT).copy(
                fallbackStage = PlaybackFallbackStage.HDR10_BASE_LAYER,
                dolbyVisionProfile = DolbyVisionProfile.PROFILE_8,
                precheckApplied = true,
                nativeLevel1Tried = false,
                hasTranscodeFallback = true
            )
        )
        assertTrue(rollback is ErrorDecision.RollbackPrecheckToNative)

        // After rolling back to native Level 1, if Level 1 STILL fails -> do NOT loop back to HDR10;
        // go straight to Level 3 transcode!
        val afterRollback = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.UNSUPPORTED_FORMAT).copy(
                fallbackStage = PlaybackFallbackStage.DV_NATIVE,
                dolbyVisionProfile = DolbyVisionProfile.PROFILE_8,
                precheckApplied = true,
                nativeLevel1Tried = true,
                hasTranscodeFallback = true
            )
        )
        assertTrue(afterRollback is ErrorDecision.DegradeToTranscode)
    }

    @Test
    fun progressiveTranscodeStepDown_continuesToLowerTiersInsteadOfStoppingAtFirstFailure() {
        // First transcode (4K) fails while 2K/1080P still remain -> keep stepping down
        val nextTier = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.UNSUPPORTED_FORMAT).copy(
                fallbackStage = PlaybackFallbackStage.TRANSCODE,
                hasTranscodeFallback = true,
                formatSpecSummary = "H.265 · 3840×2160"
            )
        )
        assertTrue(nextTier is ErrorDecision.DegradeToTranscode)
        assertTrue((nextTier as ErrorDecision.DegradeToTranscode).fromDecodeFailure)

        // Runtime DECODE error on a transcode tier also steps down immediately (no BufferAndWait loop)
        val runtimeNextTier = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.DECODE).copy(
                fallbackStage = PlaybackFallbackStage.TRANSCODE,
                hasTranscodeFallback = true,
                bufferedAheadMs = 0L,
                pullBps = 0L
            )
        )
        assertTrue(runtimeNextTier is ErrorDecision.DegradeToTranscode)

        // Stage timeout on Level 1 / Level 2 / Level 3 advances cleanly
        val timeoutL1 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.STAGE_TIMEOUT).copy(
                fallbackStage = PlaybackFallbackStage.DV_NATIVE,
                dolbyVisionProfile = DolbyVisionProfile.PROFILE_8,
                hasTranscodeFallback = true
            )
        )
        assertEquals(ErrorDecision.FallbackToHdr10BaseLayer(DolbyVisionProfile.PROFILE_8), timeoutL1)

        val timeoutL3 = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.STAGE_TIMEOUT).copy(
                fallbackStage = PlaybackFallbackStage.TRANSCODE,
                hasTranscodeFallback = true
            )
        )
        assertTrue(timeoutL3 is ErrorDecision.DegradeToTranscode)
    }

    @Test
    fun softwareDecodeBoundary_autoOnlyFor1080pNoTranscodeAndManualFor4k() {
        assertTrue(PlaybackFallbackEngine.isEligibleForAutoSoftwareDecode(1920, 1080))
        assertTrue(PlaybackFallbackEngine.isEligibleForAutoSoftwareDecode(1280, 720))
        assertFalse(PlaybackFallbackEngine.isEligibleForAutoSoftwareDecode(3840, 2160))
        assertFalse(PlaybackFallbackEngine.isEligibleForAutoSoftwareDecode(2560, 1440))
        assertFalse(PlaybackFallbackEngine.isEligibleForAutoSoftwareDecode(0, 0))

        // <=1080p with no transcode -> auto software decode
        val autoSw = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.UNSUPPORTED_FORMAT).copy(
                isQuarkOriginal = false,
                hasTranscodeFallback = false,
                streamListForceRefreshed = true,
                canTryAutoSoftwareFallback = true,
                softwareFallbackAttempted = false,
                failedDecoderName = "c2.mtk.hevc.decoder"
            )
        )
        assertEquals(
            ErrorDecision.FallbackToSoftwareDecoder("c2.mtk.hevc.decoder"),
            autoSw
        )

        // 4K with no transcode -> NO auto SW; shows diagnostic panel with manual SW button enabled
        val panel4k = PlaybackErrorClassifier.decide(
            baseInput(PlaybackErrorKind.UNSUPPORTED_FORMAT).copy(
                isQuarkOriginal = false,
                hasTranscodeFallback = false,
                streamListForceRefreshed = true,
                canTryAutoSoftwareFallback = false,
                softwareFallbackAttempted = false
            )
        )
        assertTrue(panel4k is ErrorDecision.ShowDecodeFailurePanel)
        assertTrue((panel4k as ErrorDecision.ShowDecodeFailurePanel).allowManualSoftwareFallback)
    }

    @Test
    fun timeoutEscalationGuard_separatesDecodeFailureFromSlowNetworkBuffering() {
        // Buffering startup timeout (< 500ms buffered, not READY, no codec error) -> NEVER auto-degrade;
        // prompt user to keep waiting or manually downgrade (both Level 1 and fallback stages).
        assertEquals(
            FirstFrameTimeoutAction.SLOW_NETWORK_WAIT_PROMPT,
            PlaybackFallbackEngine.classifyFirstFrameTimeout(
                stage = PlaybackFallbackStage.DV_NATIVE,
                isReadyWithoutFrame = false,
                bufferedAheadMs = 0L,
                hadVideoCodecError = false
            )
        )
        assertEquals(
            FirstFrameTimeoutAction.SLOW_NETWORK_WAIT_PROMPT,
            PlaybackFallbackEngine.classifyFirstFrameTimeout(
                stage = PlaybackFallbackStage.HDR10_BASE_LAYER,
                isReadyWithoutFrame = false,
                bufferedAheadMs = 200L,
                hadVideoCodecError = false
            )
        )
        assertFalse(
            PlaybackFallbackEngine.shouldEscalateFirstFrameTimeout(
                stage = PlaybackFallbackStage.DV_NATIVE,
                isReadyWithoutFrame = false,
                bufferedAheadMs = 0L,
                pullRateMeasurable = true,
                pullBps = 0L,
                hadVideoCodecError = false
            )
        )

        // STATE_READY without rendering first frame -> decoder hung -> AUTO_DEGRADE!
        assertEquals(
            FirstFrameTimeoutAction.AUTO_DEGRADE,
            PlaybackFallbackEngine.classifyFirstFrameTimeout(
                stage = PlaybackFallbackStage.DV_NATIVE,
                isReadyWithoutFrame = true,
                bufferedAheadMs = 0L,
                hadVideoCodecError = false
            )
        )
        // Buffered enough data (>= 500ms) yet still no frame -> decode failure -> AUTO_DEGRADE!
        assertEquals(
            FirstFrameTimeoutAction.AUTO_DEGRADE,
            PlaybackFallbackEngine.classifyFirstFrameTimeout(
                stage = PlaybackFallbackStage.DV_NATIVE,
                isReadyWithoutFrame = false,
                bufferedAheadMs = 600L,
                hadVideoCodecError = false
            )
        )
        // Video codec error observed -> AUTO_DEGRADE immediately!
        assertEquals(
            FirstFrameTimeoutAction.AUTO_DEGRADE,
            PlaybackFallbackEngine.classifyFirstFrameTimeout(
                stage = PlaybackFallbackStage.DV_NATIVE,
                isReadyWithoutFrame = false,
                bufferedAheadMs = 0L,
                hadVideoCodecError = true
            )
        )
        assertEquals(
            FirstFrameTimeoutAction.IGNORE,
            PlaybackFallbackEngine.classifyFirstFrameTimeout(
                stage = PlaybackFallbackStage.DIAGNOSTIC_PANEL,
                isReadyWithoutFrame = true,
                bufferedAheadMs = 1000L,
                hadVideoCodecError = true
            )
        )
    }

    @Test
    fun trackPrecheck_skipsKnownUnsupportedDvAv1AndHevc10BitWithoutWaitingForTimeout() {
        val noDvNoAv1Tv = DeviceVideoCapabilities(
            probeSucceeded = true,
            hasDolbyVisionDecoder = false,
            hasHevcMain10HardwareDecoder = false,
            hasAv1HardwareDecoder = false,
            hasSoftwareHevcDecoder = true,
            hasSoftwareAv1Decoder = true
        )

        // DV Profile 8 on non-DV TV -> direct HDR10 base layer
        val dvP8 = PlaybackFallbackEngine.evaluateTrackPrecheck(
            mimeType = MimeTypes.VIDEO_DOLBY_VISION,
            codecs = "dvhe.08.06",
            width = 3840,
            height = 2160,
            trackSupportUnsupported = true,
            capabilities = noDvNoAv1Tv,
            isQuarkOriginal = true,
            quarkOriginalMode = QuarkOriginalMode.PREFER,
            hasTranscodeFallback = true
        )
        assertTrue(dvP8 is PrecheckDecision.StartHdr10BaseLayer)

        // 4K AV1 on non-AV1 TV with transcode -> direct transcode (do not wait for first-frame timeout)
        val av14k = PlaybackFallbackEngine.evaluateTrackPrecheck(
            mimeType = MimeTypes.VIDEO_AV1,
            codecs = "av01.0.12M.10",
            width = 3840,
            height = 2160,
            trackSupportUnsupported = false,
            capabilities = noDvNoAv1Tv,
            isQuarkOriginal = true,
            quarkOriginalMode = QuarkOriginalMode.PREFER,
            hasTranscodeFallback = true
        )
        assertTrue(av14k is PrecheckDecision.StartTranscode)

        // HEVC Main10 on TV without Main10 HW decoder -> direct transcode
        val hevc10 = PlaybackFallbackEngine.evaluateTrackPrecheck(
            mimeType = MimeTypes.VIDEO_H265,
            codecs = "hvc1.2.4.L150.B0",
            width = 3840,
            height = 2160,
            trackSupportUnsupported = false,
            capabilities = noDvNoAv1Tv,
            isQuarkOriginal = true,
            quarkOriginalMode = QuarkOriginalMode.PREFER,
            hasTranscodeFallback = true
        )
        assertTrue(hevc10 is PrecheckDecision.StartTranscode)

        // <=1080p HEVC 10-bit with no transcode but SW decoder available -> direct SW decode
        val hevc10Sw = PlaybackFallbackEngine.evaluateTrackPrecheck(
            mimeType = MimeTypes.VIDEO_H265,
            codecs = "hev1.2.4.L120.90",
            width = 1920,
            height = 1080,
            trackSupportUnsupported = true,
            capabilities = noDvNoAv1Tv,
            isQuarkOriginal = false,
            quarkOriginalMode = QuarkOriginalMode.PREFER,
            hasTranscodeFallback = false
        )
        assertTrue(hevc10Sw is PrecheckDecision.StartSoftwareDecode)

        // Quark ONLY mode never auto-skips to server transcode
        val onlyModeAv1 = PlaybackFallbackEngine.evaluateTrackPrecheck(
            mimeType = MimeTypes.VIDEO_AV1,
            codecs = "av01.0.12M.10",
            width = 3840,
            height = 2160,
            trackSupportUnsupported = true,
            capabilities = noDvNoAv1Tv,
            isQuarkOriginal = true,
            quarkOriginalMode = QuarkOriginalMode.ONLY,
            hasTranscodeFallback = true
        )
        assertEquals(PrecheckDecision.None, onlyModeAv1)
    }

    @Test
    fun rpuFilter_substitutesSafeAudWhenEntireNonEosSampleWasRpuOnly() {
        val sc4 = byteArrayOf(0x00, 0x00, 0x00, 0x01)
        val rpuOnly = sc4 + byteArrayOf(((62 shl 1).toByte()), 0x01, 0x7C, 0x01, 0x02)
        val buf = ByteBuffer.allocateDirect(32)
        buf.put(rpuOnly)
        buf.flip()

        val stats = HevcRpuFilter.stripRpuNalsInPlace(buf, substituteAudIfEmpty = true)
        assertTrue(stats.modified)
        assertEquals(HevcRpuFilter.SAFE_EMPTY_HEVC_AUD.size, stats.filteredLength)
        val actual = ByteArray(buf.remaining())
        buf.get(actual)
        assertArrayEquals(HevcRpuFilter.SAFE_EMPTY_HEVC_AUD, actual)

        // Short DV codec tag without level also detected cleanly
        assertEquals(DolbyVisionProfile.PROFILE_8, DolbyVisionProfileDetector.detect("dvhe.08", "video/dolby-vision"))
        assertEquals(DolbyVisionProfile.PROFILE_7, DolbyVisionProfileDetector.detect("dvh1.07", null))
    }

    @Test
    fun filterAudioDecoders_routesEac3ToFfmpegAndLeavesOtherCodecsUntouched() {
        val eac3Decoders = listOf("OMX.amlogic.audio.decoder.eac3", "c2.vendor.eac3.decoder")
        // When FFmpeg supports E-AC-3 -> yield all MediaCodec decoders so FfmpegAudioRenderer handles it
        assertEquals(
            emptyList<String>(),
            PlaybackFallbackEngine.filterAudioDecoders(
                mimeType = MimeTypes.AUDIO_E_AC3,
                decoders = eac3Decoders,
                nameOf = { it },
                ffmpegSupportsMime = true
            )
        )
        assertEquals(
            emptyList<String>(),
            PlaybackFallbackEngine.filterAudioDecoders(
                mimeType = MimeTypes.AUDIO_E_AC3_JOC,
                decoders = eac3Decoders,
                nameOf = { it },
                ffmpegSupportsMime = true
            )
        )
        // Even if FFmpeg were unavailable -> still exclude broken OMX.amlogic.audio.decoder.eac3
        assertEquals(
            listOf("c2.vendor.eac3.decoder"),
            PlaybackFallbackEngine.filterAudioDecoders(
                mimeType = MimeTypes.AUDIO_E_AC3,
                decoders = eac3Decoders,
                nameOf = { it },
                ffmpegSupportsMime = false
            )
        )
        // Other codecs (AC-3, DTS, TrueHD, AAC) MUST remain completely untouched
        val ac3Decoders = listOf("OMX.amlogic.audio.decoder.ac3")
        assertEquals(
            ac3Decoders,
            PlaybackFallbackEngine.filterAudioDecoders(MimeTypes.AUDIO_AC3, ac3Decoders, { it }, ffmpegSupportsMime = true)
        )
        val dtsDecoders = listOf("OMX.amlogic.audio.decoder.dtshd")
        assertEquals(
            dtsDecoders,
            PlaybackFallbackEngine.filterAudioDecoders(MimeTypes.AUDIO_DTS, dtsDecoders, { it }, ffmpegSupportsMime = true)
        )
        val trueHdDecoders = listOf("OMX.vendor.truehd")
        assertEquals(
            trueHdDecoders,
            PlaybackFallbackEngine.filterAudioDecoders(MimeTypes.AUDIO_TRUEHD, trueHdDecoders, { it }, ffmpegSupportsMime = true)
        )
    }
}
