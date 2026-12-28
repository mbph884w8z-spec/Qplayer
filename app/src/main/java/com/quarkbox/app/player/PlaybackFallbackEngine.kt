package com.quarkbox.app.player

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import androidx.media3.common.MimeTypes
import com.quarkbox.app.data.QuarkOriginalMode
import com.quarkbox.app.data.QuarkStreamSelector
import com.quarkbox.app.data.VideoVariant
import java.util.Locale

/**
 * Snapshot of the device's hardware/software video decoding capabilities,
 * probed via [MediaCodecList] with conservative fallbacks.
 */
data class DeviceVideoCapabilities(
    val probeSucceeded: Boolean = false,
    val hasDolbyVisionDecoder: Boolean = false,
    val supportedDvProfiles: Set<DolbyVisionProfile> = emptySet(),
    val hasHevcMain10HardwareDecoder: Boolean = true,
    val hasAv1HardwareDecoder: Boolean = true,
    val hasVp9HardwareDecoder: Boolean = true,
    val hasSoftwareHevcDecoder: Boolean = false,
    val hasSoftwareAvcDecoder: Boolean = false,
    val hasSoftwareAv1Decoder: Boolean = false
) {
    /**
     * Returns true ONLY when the probe explicitly confirms the given DV [profile] is unsupported.
     * Ambiguous OEM tables (probe failed, or DV decoder present with empty profileLevels) return
     * false so working streams (e.g. SMB Profile 8) are never falsely pre-skipped.
     */
    fun isDvProfileDefinitelyUnsupported(profile: DolbyVisionProfile): Boolean {
        if (!probeSucceeded || !DolbyVisionProfileDetector.isDolbyVision(profile)) return false
        if (!hasDolbyVisionDecoder) return true
        if (supportedDvProfiles.isEmpty()) return false
        return profile !in supportedDvProfiles
    }
}

/**
 * Result of conservative pre-check evaluation before/at track discovery.
 */
sealed interface PrecheckDecision {
    data object None : PrecheckDecision
    data class StartHdr10BaseLayer(val profile: DolbyVisionProfile, val reason: String) : PrecheckDecision
    data class StartTranscode(val profile: DolbyVisionProfile, val reason: String) : PrecheckDecision
    data class StartSoftwareDecode(val reason: String) : PrecheckDecision
}

/**
 * Outcome of first-frame stall watchdog evaluation: strictly separates decode/render failure
 * (auto-degrade) from slow network buffering (never auto-degrade; prompt user to keep waiting
 * or downgrade manually).
 */
enum class FirstFrameTimeoutAction {
    AUTO_DEGRADE,
    SLOW_NETWORK_WAIT_PROMPT,
    IGNORE
}

/**
 * Session-scoped fallback memory for continuous episode playback within the same series.
 * Never mutates global user preferences; cleared automatically when exiting or switching titles.
 */
data class SeriesSessionFallbackHint(
    val seriesKey: String,
    val preferredStage: PlaybackFallbackStage,
    val transcodeResolution: String? = null,
    val disablePrecheck: Boolean = false
)

/**
 * Pure-Kotlin helpers for:
 *  1. MediaItem explicit MIME type resolution (fixes Quark fmp4 transcodes forced as M3U8).
 *  2. Conservative device capability pre-check & pre-check rollback eligibility.
 *  3. Progressive quality-first decode fallback variant selection (Quark & Emby).
 *  4. Stage-aware playback stall / first-frame timeout thresholds.
 *  5. Auto software-decoder eligibility (<= 1080p & no transcode only; never auto-SW for 4K).
 */
object PlaybackFallbackEngine {

    const val LEVEL1_READY_NO_FRAME_TIMEOUT_MS = 6_000L
    const val LEVEL1_BUFFERING_HANG_TIMEOUT_MS = 12_000L
    const val LEVEL2_HDR10_TIMEOUT_MS = 8_000L
    const val LEVEL3_TRANSCODE_TIMEOUT_MS = 10_000L
    const val SOFTWARE_DECODE_TIMEOUT_MS = 8_000L

    private const val AUTO_SW_MAX_WIDTH = 1920
    private const val AUTO_SW_MAX_HEIGHT = 1088

    private val QUARK_DECODE_DESCENT_ORDER = listOf("4k", "2k", "super", "high", "normal", "low")

    /**
     * Resolves whether an explicit MIME type must be attached to [androidx.media3.common.MediaItem].
     *
     * Fixes the bug where Quark `fmp4` transcode variants (`isTranscode = true`, `format = "fmp4"`
     * or `.mp4` URL) were forced to `MimeTypes.APPLICATION_M3U8` and crashed HLS manifest parsing.
     */
    fun resolveExplicitMimeType(variant: VideoVariant, resolvedUrl: String = variant.url): String? {
        val fmt = variant.format.trim().lowercase(Locale.US)
        val urlLower = resolvedUrl.trim().lowercase(Locale.US)
        val rawUrlLower = variant.url.trim().lowercase(Locale.US)
        if (fmt == "m3u8" || fmt == "hls" || fmt == "application/x-mpegurl") {
            return MimeTypes.APPLICATION_M3U8
        }
        if (fmt == "fmp4" || fmt == "mp4" || fmt == "mkv" || fmt == "direct" || fmt == "webm") {
            return null
        }
        if (urlLower.contains(".m3u8") || rawUrlLower.contains(".m3u8") ||
            urlLower.contains("master.m3u8") || rawUrlLower.contains("master.m3u8")
        ) {
            return MimeTypes.APPLICATION_M3U8
        }
        return null
    }

    /**
     * Evaluates conservative capability pre-check for a discovered video track.
     * Skips ONLY provably impossible Level 1 paths; ambiguous cases always run native Level 1.
     */
    fun evaluatePrecheck(
        profile: DolbyVisionProfile,
        capabilities: DeviceVideoCapabilities,
        isQuarkOriginal: Boolean,
        quarkOriginalMode: String,
        hasTranscodeFallback: Boolean,
        precheckDisabledForSession: Boolean = false
    ): PrecheckDecision {
        if (precheckDisabledForSession) return PrecheckDecision.None
        if (!capabilities.isDvProfileDefinitelyUnsupported(profile)) return PrecheckDecision.None

        val profLabel = DolbyVisionProfileDetector.profileDisplayLabel(profile).ifBlank { "杜比视界" }
        val mode = QuarkOriginalMode.normalize(quarkOriginalMode)

        return when {
            DolbyVisionProfileDetector.supportsHdr10BaseLayer(profile) -> {
                PrecheckDecision.StartHdr10BaseLayer(
                    profile = profile,
                    reason = "预判设备不支持 $profLabel 硬解，直切 HDR10 基础层"
                )
            }
            profile == DolbyVisionProfile.PROFILE_5 -> {
                if (isQuarkOriginal && mode == QuarkOriginalMode.ONLY) {
                    PrecheckDecision.None
                } else if (hasTranscodeFallback) {
                    PrecheckDecision.StartTranscode(
                        profile = profile,
                        reason = "预判设备不支持 $profLabel 且无 HDR10 基础层，直切转码播放"
                    )
                } else {
                    PrecheckDecision.None
                }
            }
            else -> PrecheckDecision.None
        }
    }

    /**
     * Extended pre-check covering Dolby Vision AND other provably unsupported formats (e.g. AV1
     * without HW decoder, 10-bit HEVC without Main10 HW decoder, or Media3 track-level
     * FORMAT_EXCEEDS_CAPABILITIES / FORMAT_UNSUPPORTED_SUBTYPE) so known-unsupported tracks skip
     * immediately at track discovery instead of waiting for first-frame timeout.
     */
    fun evaluateTrackPrecheck(
        mimeType: String?,
        codecs: String?,
        width: Int,
        height: Int,
        trackSupportUnsupported: Boolean,
        capabilities: DeviceVideoCapabilities,
        isQuarkOriginal: Boolean,
        quarkOriginalMode: String,
        hasTranscodeFallback: Boolean,
        precheckDisabledForSession: Boolean = false
    ): PrecheckDecision {
        if (precheckDisabledForSession) return PrecheckDecision.None

        val dvProfile = DolbyVisionProfileDetector.detect(codecs, mimeType)
        if (dvProfile != DolbyVisionProfile.NONE) {
            val dvDecision = evaluatePrecheck(
                profile = dvProfile,
                capabilities = capabilities,
                isQuarkOriginal = isQuarkOriginal,
                quarkOriginalMode = quarkOriginalMode,
                hasTranscodeFallback = hasTranscodeFallback,
                precheckDisabledForSession = false
            )
            if (dvDecision != PrecheckDecision.None) return dvDecision
            // If Media3 already marked the DV track unsupported even when MediaCodecList was ambiguous:
            if (trackSupportUnsupported) {
                val profLabel = DolbyVisionProfileDetector.profileDisplayLabel(dvProfile).ifBlank { "杜比视界" }
                if (DolbyVisionProfileDetector.supportsHdr10BaseLayer(dvProfile)) {
                    return PrecheckDecision.StartHdr10BaseLayer(
                        profile = dvProfile,
                        reason = "轨道预检确认设备不支持 $profLabel，直切 HDR10 基础层"
                    )
                }
                val mode = QuarkOriginalMode.normalize(quarkOriginalMode)
                if (!(isQuarkOriginal && mode == QuarkOriginalMode.ONLY) && hasTranscodeFallback) {
                    return PrecheckDecision.StartTranscode(
                        profile = dvProfile,
                        reason = "轨道预检确认设备不支持 $profLabel 且无基础层，直切转码播放"
                    )
                }
            }
            return PrecheckDecision.None
        }

        val mime = mimeType.orEmpty().trim().lowercase(Locale.US)
        val codecLower = codecs.orEmpty().trim().lowercase(Locale.US)
        val mode = QuarkOriginalMode.normalize(quarkOriginalMode)
        val isHighRes = width > AUTO_SW_MAX_WIDTH || height > AUTO_SW_MAX_HEIGHT

        val unsupportedLabel: String? = when {
            (mime == MimeTypes.VIDEO_AV1 || codecLower.startsWith("av01")) &&
                ((capabilities.probeSucceeded && !capabilities.hasAv1HardwareDecoder &&
                    (isHighRes || !capabilities.hasSoftwareAv1Decoder)) || trackSupportUnsupported) ->
                "AV1"
            (mime == MimeTypes.VIDEO_H265 || codecLower.startsWith("hvc1") || codecLower.startsWith("hev1")) &&
                isHevc10BitCodec(codecLower) &&
                ((capabilities.probeSucceeded && !capabilities.hasHevcMain10HardwareDecoder) || trackSupportUnsupported) ->
                "HEVC 10-bit"
            (mime == MimeTypes.VIDEO_VP9 || codecLower.startsWith("vp09")) &&
                ((capabilities.probeSucceeded && !capabilities.hasVp9HardwareDecoder && isHighRes) || trackSupportUnsupported) ->
                "VP9"
            trackSupportUnsupported && mime.startsWith("video/") ->
                mime.removePrefix("video/").uppercase(Locale.US)
            else -> null
        }

        if (unsupportedLabel == null) return PrecheckDecision.None
        if (isQuarkOriginal && mode == QuarkOriginalMode.ONLY) return PrecheckDecision.None
        if (hasTranscodeFallback) {
            return PrecheckDecision.StartTranscode(
                profile = DolbyVisionProfile.NONE,
                reason = "预检确认设备不支持 $unsupportedLabel 硬解，直切转码播放"
            )
        }
        val canSw = isEligibleForAutoSoftwareDecode(width, height) && when {
            mime == MimeTypes.VIDEO_H264 -> capabilities.hasSoftwareAvcDecoder
            mime == MimeTypes.VIDEO_AV1 -> capabilities.hasSoftwareAv1Decoder
            else -> capabilities.hasSoftwareHevcDecoder
        }
        if (canSw) {
            return PrecheckDecision.StartSoftwareDecode(
                reason = "预检确认设备不支持 $unsupportedLabel 硬解（≤1080p），直切软解"
            )
        }
        return PrecheckDecision.None
    }

    private fun isHevc10BitCodec(codecLower: String): Boolean {
        if (codecLower.isBlank()) return false
        return codecLower.startsWith("hvc1.2.") ||
            codecLower.startsWith("hev1.2.") ||
            codecLower.contains("main10")
    }

    /**
     * Selects the next untried decode-fallback variant in strict quality-preserving descent order.
     *
     * - Quark: strictly steps down `4k -> 2k -> super(1080P) -> high(720P) -> normal -> low`,
     *   skipping any URL in [triedUrls] (and skipping original/raw variants).
     * - Emby:
     *   1. Prefer an untried lower/safer direct version (<= 1080p, non-HDR/H.264) when failing
     *      on a 4K/HDR direct source.
     *   2. Next, pick primary HLS transcode (`hls_fallback` / `hls_v*`) before safe 1080P HLS.
     *   3. Finally, fall back to the guaranteed-safe 1080P H.264 8-bit HLS (`hls_safe_*`).
     * - Other providers (115, etc.): step through untried transcode variants from highest to lowest.
     */
    fun pickNextDecodeFallback(
        variants: List<VideoVariant>,
        triedUrls: Set<String>,
        currentVariant: VideoVariant?,
        isQuarkProvider: Boolean,
        isEmbyProvider: Boolean
    ): VideoVariant? {
        val untried = variants.filter { v ->
            v.url.isNotBlank() &&
                v.url !in triedUrls &&
                v.url != currentVariant?.url
        }
        if (untried.isEmpty()) return null

        if (isEmbyProvider) {
            // 1. If we failed on a high-spec direct stream (e.g. 4K / HEVC / DV), prefer a safer
            //    <= 1080p H.264/non-HEVC direct version if the Emby server provides multiple versions.
            val currentIsHighSpecDirect = currentVariant != null && !currentVariant.isTranscode &&
                (currentVariant.width > 1920 || currentVariant.height > 1088 ||
                    !currentVariant.codec.equals("h264", ignoreCase = true))
            if (currentIsHighSpecDirect) {
                val saferDirect = untried.firstOrNull { v ->
                    !v.isTranscode &&
                        (v.width in 1..1920 || v.height in 1..1088) &&
                        (v.codec.equals("h264", ignoreCase = true) || v.codec.equals("avc", ignoreCase = true))
                }
                if (saferDirect != null) return saferDirect
            }

            // 2. Try primary HLS transcodes (preferring matching mediaSourceId first), then safe 1080p HLS.
            val transcodes = untried.filter { it.isTranscode }
            if (transcodes.isNotEmpty()) {
                val primaryHls = transcodes.filter { !it.resolution.startsWith("hls_safe", ignoreCase = true) }
                val safeHls = transcodes.filter { it.resolution.startsWith("hls_safe", ignoreCase = true) }
                val currMsId = currentVariant?.mediaSourceId.orEmpty()
                if (primaryHls.isNotEmpty()) {
                    return primaryHls.firstOrNull { currMsId.isNotBlank() && it.mediaSourceId == currMsId }
                        ?: primaryHls.first()
                }
                if (safeHls.isNotEmpty()) {
                    return safeHls.firstOrNull { currMsId.isNotBlank() && it.mediaSourceId == currMsId }
                        ?: safeHls.first()
                }
            }
            return null
        }

        val explicitTranscodes = untried.filter { it.isTranscode }
        val pool = when {
            explicitTranscodes.isNotEmpty() -> explicitTranscodes
            isQuarkProvider -> untried.filter { !QuarkStreamSelector.isOriginalVariant(it) }
            else -> emptyList()
        }
        if (pool.isEmpty()) return null

        for (res in QUARK_DECODE_DESCENT_ORDER) {
            pool.firstOrNull { it.resolution.equals(res, ignoreCase = true) }?.let { return it }
        }
        return pool.first()
    }

    /**
     * Auto software video decoding is ONLY allowed for <= 1080p content (never 4K on TV CPUs).
     * Unknown dimensions (0x0) are conservatively treated as NOT auto-eligible unless explicitly
     * confirmed <= 1080p.
     */
    fun isEligibleForAutoSoftwareDecode(width: Int, height: Int): Boolean {
        if (width <= 0 && height <= 0) return false
        val wOk = width <= 0 || width <= AUTO_SW_MAX_WIDTH
        val hOk = height <= 0 || height <= AUTO_SW_MAX_HEIGHT
        return wOk && hOk
    }

    /**
     * Returns the stall timeout (ms) for waiting on the first rendered video frame in [stage].
     */
    fun firstFrameTimeoutMs(
        stage: PlaybackFallbackStage,
        isReadyWithoutFrame: Boolean
    ): Long = when (stage) {
        PlaybackFallbackStage.DV_NATIVE ->
            if (isReadyWithoutFrame) LEVEL1_READY_NO_FRAME_TIMEOUT_MS else LEVEL1_BUFFERING_HANG_TIMEOUT_MS
        PlaybackFallbackStage.HDR10_BASE_LAYER -> LEVEL2_HDR10_TIMEOUT_MS
        PlaybackFallbackStage.TRANSCODE -> LEVEL3_TRANSCODE_TIMEOUT_MS
        PlaybackFallbackStage.SOFTWARE_DECODE -> SOFTWARE_DECODE_TIMEOUT_MS
        PlaybackFallbackStage.DIAGNOSTIC_PANEL -> 0L
    }

    /**
     * Classifies a first-frame stall timeout into either:
     *  - [FirstFrameTimeoutAction.AUTO_DEGRADE]: decoder/render failure (STATE_READY without frame,
     *    observed video codec error, or enough buffered data >= 500ms without rendering a frame).
     *  - [FirstFrameTimeoutAction.SLOW_NETWORK_WAIT_PROMPT]: buffering startup timeout because not
     *    enough stream data has arrived yet (< 500ms buffered and no codec error) — NEVER
     *    auto-degrade; extend wait and let the user choose "继续等待 / 手动降级".
     *  - [FirstFrameTimeoutAction.IGNORE]: terminal diagnostic panel state.
     */
    fun classifyFirstFrameTimeout(
        stage: PlaybackFallbackStage,
        isReadyWithoutFrame: Boolean,
        bufferedAheadMs: Long,
        hadVideoCodecError: Boolean
    ): FirstFrameTimeoutAction {
        if (stage == PlaybackFallbackStage.DIAGNOSTIC_PANEL) return FirstFrameTimeoutAction.IGNORE
        if (isReadyWithoutFrame || hadVideoCodecError) return FirstFrameTimeoutAction.AUTO_DEGRADE
        if (bufferedAheadMs >= PlaybackErrorClassifier.EMPTY_BUFFER_THRESHOLD_MS) {
            return FirstFrameTimeoutAction.AUTO_DEGRADE
        }
        // Data has not reached startup buffer threshold and no decode error occurred -> slow network.
        return FirstFrameTimeoutAction.SLOW_NETWORK_WAIT_PROMPT
    }

    /**
     * Legacy boolean wrapper kept for callers/tests: returns true ONLY when the timeout is a
     * confirmed decode/render failure that should auto-degrade, never for slow-network buffering.
     */
    fun shouldEscalateFirstFrameTimeout(
        stage: PlaybackFallbackStage,
        isReadyWithoutFrame: Boolean,
        bufferedAheadMs: Long,
        pullRateMeasurable: Boolean,
        pullBps: Long,
        hadVideoCodecError: Boolean
    ): Boolean {
        @Suppress("UNUSED_VARIABLE")
        val unusedMeasurable = pullRateMeasurable
        @Suppress("UNUSED_VARIABLE")
        val unusedPull = pullBps
        return classifyFirstFrameTimeout(
            stage = stage,
            isReadyWithoutFrame = isReadyWithoutFrame,
            bufferedAheadMs = bufferedAheadMs,
            hadVideoCodecError = hadVideoCodecError
        ) == FirstFrameTimeoutAction.AUTO_DEGRADE
    }

    /**
     * Audio decoder filter for [QplayerRenderersFactory]:
     * - For `audio/eac3` and `audio/eac3-joc` (DDP / Atmos):
     *   - When built-in FFmpeg supports the format, return an empty MediaCodec list so
     *     [MediaCodecAudioRenderer] cleanly yields to [androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer]
     *     (avoiding Amlogic/SELinux `OMX.amlogic.audio.decoder.eac3` init error -22).
     *   - Otherwise, still exclude broken `OMX.amlogic.audio.decoder.eac3` / `c2.amlogic.*eac3*`.
     * - All other audio MIME types (AC-3, DTS, TrueHD, AAC, FLAC, Opus, etc.) are untouched.
     */
    fun <T> filterAudioDecoders(
        mimeType: String,
        decoders: List<T>,
        nameOf: (T) -> String,
        ffmpegSupportsMime: Boolean
    ): List<T> {
        val lowerMime = mimeType.trim().lowercase(Locale.US)
        val isEac3 = lowerMime == MimeTypes.AUDIO_E_AC3 || lowerMime == MimeTypes.AUDIO_E_AC3_JOC
        if (!isEac3) return decoders
        if (ffmpegSupportsMime) return emptyList()
        return decoders.filterNot { item ->
            val n = nameOf(item).trim().lowercase(Locale.US)
            n == "omx.amlogic.audio.decoder.eac3" ||
                (n.contains("amlogic") && n.contains("eac3"))
        }
    }

    /**
     * Formats the concise fallback trail for the diagnostic panel & media info drawer.
     */
    fun formatFallbackTrail(steps: List<String>, maxSteps: Int = 6): String {
        if (steps.isEmpty()) return ""
        return steps.takeLast(maxSteps).joinToString(" → ")
    }
}

/**
 * Android runtime [MediaCodecList] capability prober (cached once per process).
 */
object AndroidDeviceVideoCapabilityProbe {
    @Volatile
    private var cached: DeviceVideoCapabilities? = null

    fun probe(): DeviceVideoCapabilities {
        cached?.let { return it }
        val result = runCatching {
            val list = MediaCodecList(MediaCodecList.ALL_CODECS)
            var hasDv = false
            val dvProfiles = HashSet<DolbyVisionProfile>()
            var hasHevcMain10Hw = false
            var hasAv1Hw = false
            var hasVp9Hw = false
            var hasSwHevc = false
            var hasSwAvc = false
            var hasSwAv1 = false

            for (info in list.codecInfos) {
                if (info.isEncoder) continue
                val name = info.name.orEmpty()
                val isSw = PlaybackDiagnosticLog.isSoftwareDecoderName(name)
                for (type in info.supportedTypes) {
                    val mime = type.lowercase(Locale.US)
                    if (mime == MimeTypes.VIDEO_DOLBY_VISION) {
                        hasDv = true
                        val caps = runCatching { info.getCapabilitiesForType(type) }.getOrNull()
                        val levels = caps?.profileLevels.orEmpty()
                        for (pl in levels) {
                            when (pl.profile) {
                                MediaCodecInfo.CodecProfileLevel.DolbyVisionProfileDvheSt ->
                                    dvProfiles.add(DolbyVisionProfile.PROFILE_8)
                                MediaCodecInfo.CodecProfileLevel.DolbyVisionProfileDvheDtb,
                                MediaCodecInfo.CodecProfileLevel.DolbyVisionProfileDvheDtr,
                                MediaCodecInfo.CodecProfileLevel.DolbyVisionProfileDvheDen ->
                                    dvProfiles.add(DolbyVisionProfile.PROFILE_7)
                                MediaCodecInfo.CodecProfileLevel.DolbyVisionProfileDvheStn ->
                                    dvProfiles.add(DolbyVisionProfile.PROFILE_5)
                            }
                        }
                    } else if (mime == MimeTypes.VIDEO_H265) {
                        if (isSw) {
                            hasSwHevc = true
                        } else {
                            val caps = runCatching { info.getCapabilitiesForType(type) }.getOrNull()
                            val levels = caps?.profileLevels.orEmpty()
                            if (levels.isEmpty() || levels.any {
                                    it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 ||
                                        it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 ||
                                        it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus
                                }
                            ) {
                                hasHevcMain10Hw = true
                            }
                        }
                    } else if (mime == MimeTypes.VIDEO_H264 && isSw) {
                        hasSwAvc = true
                    } else if (mime == MimeTypes.VIDEO_AV1) {
                        if (isSw) hasSwAv1 = true else hasAv1Hw = true
                    } else if (mime == MimeTypes.VIDEO_VP9 && !isSw) {
                        hasVp9Hw = true
                    }
                }
            }

            DeviceVideoCapabilities(
                probeSucceeded = true,
                hasDolbyVisionDecoder = hasDv,
                supportedDvProfiles = dvProfiles,
                hasHevcMain10HardwareDecoder = hasHevcMain10Hw,
                hasAv1HardwareDecoder = hasAv1Hw,
                hasVp9HardwareDecoder = hasVp9Hw,
                hasSoftwareHevcDecoder = hasSwHevc,
                hasSoftwareAvcDecoder = hasSwAvc,
                hasSoftwareAv1Decoder = hasSwAv1
            )
        }.getOrElse {
            DeviceVideoCapabilities(probeSucceeded = false)
        }
        cached = result
        return result
    }
}
