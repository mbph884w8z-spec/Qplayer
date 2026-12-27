package com.quarkbox.app.player

import com.quarkbox.app.data.QuarkOriginalMode

/**
 * Pure-Kotlin playback error taxonomy & multi-tier fallback decision engine.
 *
 * Strictly separates network/link errors (eligible for URL refresh and link-fallback transcode)
 * from decode/format/timeout errors, which advance deterministically without skipping levels or
 * falsely claiming that a direct link is dead:
 *  1. DV / original native hardware decode ([PlaybackFallbackStage.DV_NATIVE])
 *     (or pre-check rollback back to Level 1 if a pre-checked skip fails on an OEM ROM that
 *     under-reported capabilities)
 *  2. HDR10 base-layer fallback for DV Profile 8/7 (rewrite to HEVC + strip RPU NALs)
 *  3. Progressive transcode fallback (Quark 4K -> 2K -> 1080P -> 720P; Emby lower version / HLS ->
 *     safe 1080P H.264 8-bit HLS; Quark ONLY mode never auto-downgrades to server transcode)
 *  3.5. Optional software video decode ONLY for <= 1080p streams when no transcode exists
 *  4. Non-fatal diagnostic panel stating the exact stuck stage + full fallback trail
 */
enum class PlaybackErrorKind {
    /** IO / connection failure / timeout / HTTP 403/404/416/5xx / expired direct link */
    NETWORK_LINK,
    /** Unsupported codec or exceeds hardware decoder capabilities */
    UNSUPPORTED_FORMAT,
    /** Container/manifest parse failure (may be chunk misalignment — 1 proxy rebuild allowed) */
    CONTAINER_PARSE,
    /** Runtime decoder failure (check buffer starvation before counting retries) */
    DECODE,
    /** First-frame / stage stall timeout without producing video frames */
    STAGE_TIMEOUT,
    /** Anything else */
    OTHER
}

/**
 * Current position in the video playback fallback ladder.
 */
enum class PlaybackFallbackStage {
    /** Level 1: DV / original native hardware decode (unchanged; working streams never downgrade). */
    DV_NATIVE,
    /** Level 2: DV Profile 8/7 rewritten to plain HEVC with RPU NALs stripped (HDR10 base layer). */
    HDR10_BASE_LAYER,
    /** Level 3: Server transcode stream (Quark / Emby), stepping down quality tiers if needed. */
    TRANSCODE,
    /** Optional software video decode fallback (auto only for <= 1080p when no transcode exists, or manual). */
    SOFTWARE_DECODE,
    /** Level 4: Exhausted all fallback levels -> non-fatal diagnostic panel. */
    DIAGNOSTIC_PANEL
}

/**
 * Renderer format support level extracted from ExoPlaybackException / error message.
 * Only [SUPPORTED] is eligible for buffer-starvation recovery; explicit hardware/format
 * incompatibility must never loop in [ErrorDecision.BufferAndWait].
 */
enum class FormatSupportKind {
    SUPPORTED,
    NO_EXCEEDS_CAPABILITIES,
    NO_UNSUPPORTED_TYPE,
    NO_UNSUPPORTED_DRM
}

data class ErrorDecisionInput(
    val kind: PlaybackErrorKind,
    val isQuarkOriginal: Boolean,
    val quarkOriginalMode: String,
    val originalDirectRetryCount: Int,
    val decodeRetryCount: Int,
    val containerRebuildRetried: Boolean,
    val hasTranscodeFallback: Boolean,
    val streamListForceRefreshed: Boolean,
    val bufferedAheadMs: Long,
    val pullBps: Long,
    val mediaBps: Long,
    val pullRateMeasurable: Boolean = true,
    val usingProxy: Boolean,
    val reasonDetail: String,
    val keepOriginalRetryAttempt: Int = 0,
    val bufferWaitRetryAttempt: Int = 0,
    val otherRetryCount: Int = 0,
    val formatSupport: FormatSupportKind = FormatSupportKind.SUPPORTED,
    val allowStarvationBufferWait: Boolean = true,
    val consecutiveBufferWaitCount: Int = 0,
    val failedDecoderName: String = "",
    val formatSpecSummary: String = "",
    val fallbackStage: PlaybackFallbackStage = PlaybackFallbackStage.DV_NATIVE,
    val dolbyVisionProfile: DolbyVisionProfile = DolbyVisionProfile.NONE,
    /**
     * True when a DV Profile 8/7 stream at Level 1 internally fell back inside Media3 to a
     * non-DV HEVC decoder without RPU filtering and failed (e.g. Error 0x800).
     */
    val failedOnHevcFallbackForDv: Boolean = false,
    /**
     * True when the current stage was entered via capability pre-check without trying native
     * Level 1 first. If that pre-checked stage fails, we roll back once to native Level 1.
     */
    val precheckApplied: Boolean = false,
    /** False only when pre-check skipped Level 1 and Level 1 has not yet been attempted. */
    val nativeLevel1Tried: Boolean = true,
    /** True ONLY when stream is confirmed <= 1080p and a software video decoder is available. */
    val canTryAutoSoftwareFallback: Boolean = false,
    val softwareFallbackAttempted: Boolean = false,
    /** Concise human-readable fallback trail accumulated so far for the Level 4 panel. */
    val fallbackTrailSummary: String = ""
)

sealed interface ErrorDecision {
    /**
     * Pre-check rollback: capability pre-check skipped Level 1, but the pre-checked fallback
     * failed. Roll back once to Level 1 native hardware decode (some TV OEMs under-report DV
     * profiles in MediaCodecList).
     */
    data class RollbackPrecheckToNative(
        val reasonDetail: String,
        val delayMs: Long = 200L
    ) : ErrorDecision

    /**
     * Level 2: DV Profile 8/7 decode failed at Level 1.
     * Rewrite codec/MIME to plain HEVC, strip RPU NALs, and re-prepare at current position
     * to play the HDR10 base layer.
     */
    data class FallbackToHdr10BaseLayer(
        val profile: DolbyVisionProfile,
        val delayMs: Long = 200L
    ) : ErrorDecision

    /**
     * Optional auto software video decoder fallback (only for <= 1080p with no transcode available).
     */
    data class FallbackToSoftwareDecoder(
        val failedDecoderName: String,
        val delayMs: Long = 250L
    ) : ErrorDecision

    /**
     * Buffer is empty; re-prepare in-place without tearing down proxy session or clearing disk cache.
     * When [refreshAuthFirst] is true, refresh auth in-place before re-preparing.
     * [showStarvationHint] is true ONLY when the source has measurable HTTP/proxy pull rate AND
     * measured pull rate is verified below a known positive media bitrate.
     */
    data class BufferAndWait(
        val refreshAuthFirst: Boolean = false,
        val delayMs: Long = 1_500L,
        val showStarvationHint: Boolean = true
    ) : ErrorDecision

    /** Refresh Quark original direct link in-place and resume at current position. */
    data class RetryOriginalDirect(val attempt: Int, val delayMs: Long) : ErrorDecision

    /** Force-refresh the stream list before concluding no transcode fallback exists. */
    data class RefreshStreamListForFallback(
        val fromDecodeFailure: Boolean = false,
        val stuckStageHint: String = ""
    ) : ErrorDecision

    /** Visible downgrade to transcode stream (keeps playback position). */
    data class DegradeToTranscode(
        val reasonDetail: String,
        val fromDecodeFailure: Boolean = false,
        val toastMessage: String = ""
    ) : ErrorDecision

    /**
     * No transcode fallback exists after force-refresh (network/link errors only): keep original
     * and re-prepare in-place after escalating backoff (3s / 6s / 12s cap) until READY or exit.
     */
    data class KeepOriginalAndBuffer(
        val reasonDetail: String,
        val attempt: Int,
        val delayMs: Long
    ) : ErrorDecision

    /** Rebuild proxy session once on container parse error (guards against chunk misalignment). */
    data class RebuildProxyAndRetry(val delayMs: Long) : ErrorDecision

    /** Re-prepare in-place on decode error keeping playback position. */
    data class RetryDecodeInPlace(val attempt: Int, val delayMs: Long) : ErrorDecision

    /** Re-prepare in-place on OTHER errors (never auto-downgrade like network errors). */
    data class RetryOtherInPlace(val attempt: Int, val delayMs: Long) : ErrorDecision

    /** Non-fatal overlay panel for link unavailability (ONLY mode). */
    data class ShowLinkUnavailablePanel(val title: String, val message: String) : ErrorDecision

    /** Non-fatal overlay panel for decode/format/container/timeout failure (never clears video frame). */
    data class ShowDecodeFailurePanel(
        val title: String,
        val message: String,
        val allowSwitchTranscode: Boolean,
        val needForceRefreshTranscodes: Boolean,
        val stuckStage: String = "",
        val allowManualSoftwareFallback: Boolean = false
    ) : ErrorDecision
}

object PlaybackErrorClassifier {
    const val EMPTY_BUFFER_THRESHOLD_MS = 500L
    const val READY_RESET_PLAYING_MS = 10_000L
    const val MAX_ORIGINAL_DIRECT_RETRIES = 2
    const val MAX_DECODE_FAILURES_BEFORE_PANEL = 3
    const val MAX_CONSECUTIVE_BUFFER_WAIT_AT_SAME_POS = 5
    const val MAX_OTHER_RETRIES = 2
    const val KEEP_ORIGINAL_BACKOFF_CAP_MS = 12_000L

    // Media3 C.FORMAT_* integer constants (mirrored here so classifier stays pure JVM-testable)
    private const val MEDIA3_FORMAT_UNSUPPORTED_TYPE = 0
    private const val MEDIA3_FORMAT_UNSUPPORTED_SUBTYPE = 1
    private const val MEDIA3_FORMAT_UNSUPPORTED_DRM = 2
    private const val MEDIA3_FORMAT_EXCEEDS_CAPABILITIES = 3

    fun detectFormatSupport(
        rendererFormatSupport: Int?,
        errorMessage: String?
    ): FormatSupportKind {
        when (rendererFormatSupport) {
            MEDIA3_FORMAT_EXCEEDS_CAPABILITIES -> return FormatSupportKind.NO_EXCEEDS_CAPABILITIES
            MEDIA3_FORMAT_UNSUPPORTED_DRM -> return FormatSupportKind.NO_UNSUPPORTED_DRM
            MEDIA3_FORMAT_UNSUPPORTED_TYPE,
            MEDIA3_FORMAT_UNSUPPORTED_SUBTYPE -> return FormatSupportKind.NO_UNSUPPORTED_TYPE
        }
        val msg = errorMessage.orEmpty()
        return when {
            msg.contains("NO_EXCEEDS_CAPABILITIES", ignoreCase = true) ->
                FormatSupportKind.NO_EXCEEDS_CAPABILITIES
            msg.contains("NO_UNSUPPORTED_DRM", ignoreCase = true) ->
                FormatSupportKind.NO_UNSUPPORTED_DRM
            msg.contains("NO_UNSUPPORTED_TYPE", ignoreCase = true) ||
                msg.contains("NO_UNSUPPORTED_SUBTYPE", ignoreCase = true) ->
                FormatSupportKind.NO_UNSUPPORTED_TYPE
            else -> FormatSupportKind.SUPPORTED
        }
    }

    /**
     * Starvation / BufferAndWait eligibility:
     * ONLY valid when the error is runtime [decodingFailedErrorCode] AND the stream format
     * itself is supported ([FormatSupportKind.SUPPORTED]). Exceeds-capabilities, unsupported
     * format/DRM, and decoder-init failures must NEVER enter BufferAndWait.
     */
    fun isStarvationEligible(
        errorCode: Int,
        formatSupport: FormatSupportKind,
        decodingFailedErrorCode: Int
    ): Boolean = formatSupport == FormatSupportKind.SUPPORTED && errorCode == decodingFailedErrorCode

    private val decodeRetryDelaysMs = longArrayOf(1_000L, 2_000L)
    private val keepOriginalBackoffMs = longArrayOf(3_000L, 6_000L, KEEP_ORIGINAL_BACKOFF_CAP_MS)

    /**
     * Returns true ONLY for sources whose live pull throughput is actually measured
     * (Quark LocalStreamProxy, or HTTP direct TransferListener for Emby / WebDAV / 115 / Quark).
     * SMB and local file sources do NOT have a measurable HTTP pull rate, so pullBps=0 must never
     * be treated as evidence of supply starvation.
     */
    fun isMeasurablePullSource(provider: String): Boolean {
        val p = provider.trim().lowercase()
        if (p.startsWith("smb:") || p == "smb") return false
        if (p == "local" || p == "file") return false
        return true
    }

    /**
     * Starvation guard:
     * Only measurable sources can be classified as buffer starvation based on pull rate.
     * Unmeasurable sources (SMB / local) MUST return false so pullBps=0 is never used as evidence.
     */
    fun isBufferStarvation(
        bufferedAheadMs: Long,
        pullBps: Long,
        mediaBps: Long,
        pullRateMeasurable: Boolean = true,
        emptyBufferThresholdMs: Long = EMPTY_BUFFER_THRESHOLD_MS
    ): Boolean {
        if (!pullRateMeasurable) return false
        if (bufferedAheadMs > emptyBufferThresholdMs) return false
        return mediaBps <= 0L || pullBps < mediaBps
    }

    /**
     * Whether UI may show the explicit "供数不足，正在缓冲等待数据…" starvation toast.
     * Strictly requires: measurable source + empty forward buffer + known positive media bitrate
     * + measured pull rate genuinely below media bitrate.
     */
    fun shouldShowStarvationHint(
        bufferedAheadMs: Long,
        pullBps: Long,
        mediaBps: Long,
        pullRateMeasurable: Boolean,
        emptyBufferThresholdMs: Long = EMPTY_BUFFER_THRESHOLD_MS
    ): Boolean {
        if (!pullRateMeasurable) return false
        if (bufferedAheadMs > emptyBufferThresholdMs) return false
        if (mediaBps <= 0L) return false
        return pullBps < mediaBps
    }

    fun decodeRetryDelayMs(nextAttempt: Int): Long = when (nextAttempt) {
        1 -> decodeRetryDelaysMs[0]
        2 -> decodeRetryDelaysMs[1]
        else -> decodeRetryDelaysMs.last()
    }

    fun originalDirectRetryDelayMs(nextAttempt: Int): Long =
        if (nextAttempt <= 1) 800L else 1_800L

    /** Escalating backoff for KeepOriginalAndBuffer: 3s, 6s, 12s (capped at 12s). */
    fun keepOriginalRetryDelayMs(nextAttempt: Int): Long = when {
        nextAttempt <= 1 -> keepOriginalBackoffMs[0]
        nextAttempt == 2 -> keepOriginalBackoffMs[1]
        else -> KEEP_ORIGINAL_BACKOFF_CAP_MS
    }

    fun mightIndicateExpiredLink(reasonDetail: String): Boolean {
        val lower = reasonDetail.lowercase()
        return lower.contains("403") || lower.contains("410") ||
            lower.contains("bad_http_status") || lower.contains("expired") ||
            lower.contains("unauthorized")
    }

    fun decide(input: ErrorDecisionInput): ErrorDecision {
        val mode = QuarkOriginalMode.normalize(input.quarkOriginalMode)
        return when (input.kind) {
            PlaybackErrorKind.UNSUPPORTED_FORMAT -> {
                decideDecodeLadderStep(input, mode, failurePrefix = null)
            }

            PlaybackErrorKind.STAGE_TIMEOUT -> {
                decideDecodeLadderStep(input, mode, failurePrefix = "起播超时未出画面")
            }

            PlaybackErrorKind.CONTAINER_PARSE -> {
                // If a transcode tier itself has broken manifest/container (e.g. bad HLS/fmp4),
                // step down to the next transcode tier instead of stalling forever.
                if (input.fallbackStage == PlaybackFallbackStage.TRANSCODE && input.hasTranscodeFallback) {
                    decideDecodeLadderStep(input, mode, failurePrefix = "转码流容器/清单解析失败")
                } else if (!input.containerRebuildRetried) {
                    ErrorDecision.RebuildProxyAndRetry(delayMs = 600L)
                } else {
                    buildDecodeFailurePanel(
                        input = input,
                        prefix = "容器解析失败（${input.reasonDetail}）",
                        stuckStage = "容器解析阶段"
                    )
                }
            }

            PlaybackErrorKind.DECODE -> {
                // Explicit exceeds-capabilities / unsupported format / decoder-init failures, or
                // DV Profile 8/7 failing on Media3's internal HEVC fallback (e.g. Error 0x800),
                // or already inside an active fallback stage (HDR10 / TRANSCODE / SOFTWARE):
                // MUST NEVER loop in BufferAndWait; advance 1 step down the fallback ladder.
                if (input.formatSupport != FormatSupportKind.SUPPORTED ||
                    !input.allowStarvationBufferWait ||
                    input.failedOnHevcFallbackForDv ||
                    input.fallbackStage != PlaybackFallbackStage.DV_NATIVE
                ) {
                    return decideDecodeLadderStep(input, mode, failurePrefix = null)
                }

                val emptyBuffer = input.bufferedAheadMs <= EMPTY_BUFFER_THRESHOLD_MS
                val shouldBufferWait = if (input.pullRateMeasurable) {
                    isBufferStarvation(
                        bufferedAheadMs = input.bufferedAheadMs,
                        pullBps = input.pullBps,
                        mediaBps = input.mediaBps,
                        pullRateMeasurable = true
                    )
                } else {
                    // Unmeasurable sources (SMB / local): keep non-terminating in-place retry when
                    // buffer is empty, without treating pullBps=0 as starvation evidence.
                    emptyBuffer
                }
                if (shouldBufferWait) {
                    if (input.consecutiveBufferWaitCount >= MAX_CONSECUTIVE_BUFFER_WAIT_AT_SAME_POS) {
                        decideDecodeLadderStep(
                            input = input,
                            mode = mode,
                            failurePrefix = "连续 $MAX_CONSECUTIVE_BUFFER_WAIT_AT_SAME_POS 次缓冲等待仍无进展"
                        )
                    } else {
                        val showHint = shouldShowStarvationHint(
                            bufferedAheadMs = input.bufferedAheadMs,
                            pullBps = input.pullBps,
                            mediaBps = input.mediaBps,
                            pullRateMeasurable = input.pullRateMeasurable
                        )
                        val needRefreshAuth = input.usingProxy &&
                            (input.bufferWaitRetryAttempt >= 1 || mightIndicateExpiredLink(input.reasonDetail))
                        ErrorDecision.BufferAndWait(
                            refreshAuthFirst = needRefreshAuth,
                            delayMs = 1_500L,
                            showStarvationHint = showHint
                        )
                    }
                } else {
                    val nextAttempt = input.decodeRetryCount + 1
                    if (nextAttempt < MAX_DECODE_FAILURES_BEFORE_PANEL) {
                        ErrorDecision.RetryDecodeInPlace(
                            attempt = nextAttempt,
                            delayMs = decodeRetryDelayMs(nextAttempt)
                        )
                    } else {
                        decideDecodeLadderStep(
                            input = input,
                            mode = mode,
                            failurePrefix = "连续 $MAX_DECODE_FAILURES_BEFORE_PANEL 次解码失败"
                        )
                    }
                }
            }

            PlaybackErrorKind.OTHER -> {
                val nextAttempt = input.otherRetryCount + 1
                if (nextAttempt <= MAX_OTHER_RETRIES) {
                    ErrorDecision.RetryOtherInPlace(
                        attempt = nextAttempt,
                        delayMs = decodeRetryDelayMs(nextAttempt)
                    )
                } else {
                    ErrorDecision.ShowDecodeFailurePanel(
                        title = "播放失败",
                        message = "播放出现异常（${input.reasonDetail}），可重试播放",
                        allowSwitchTranscode = false,
                        needForceRefreshTranscodes = false,
                        stuckStage = "播放异常"
                    )
                }
            }

            PlaybackErrorKind.NETWORK_LINK -> {
                if (!input.isQuarkOriginal) {
                    if (input.hasTranscodeFallback) {
                        ErrorDecision.DegradeToTranscode(
                            reasonDetail = input.reasonDetail,
                            fromDecodeFailure = false
                        )
                    } else if (!input.streamListForceRefreshed) {
                        ErrorDecision.RefreshStreamListForFallback(fromDecodeFailure = false)
                    } else {
                        val nextAttempt = input.keepOriginalRetryAttempt + 1
                        ErrorDecision.KeepOriginalAndBuffer(
                            reasonDetail = input.reasonDetail,
                            attempt = nextAttempt,
                            delayMs = keepOriginalRetryDelayMs(nextAttempt)
                        )
                    }
                } else if (input.originalDirectRetryCount < MAX_ORIGINAL_DIRECT_RETRIES) {
                    val nextAttempt = input.originalDirectRetryCount + 1
                    ErrorDecision.RetryOriginalDirect(
                        attempt = nextAttempt,
                        delayMs = originalDirectRetryDelayMs(nextAttempt)
                    )
                } else if (mode == QuarkOriginalMode.ONLY) {
                    ErrorDecision.ShowLinkUnavailablePanel(
                        title = "直链不可用",
                        message = "原画直链不可用（${input.reasonDetail}）。当前为「仅原画直连」模式，未自动降级转码"
                    )
                } else if (input.hasTranscodeFallback) {
                    ErrorDecision.DegradeToTranscode(
                        reasonDetail = input.reasonDetail,
                        fromDecodeFailure = false
                    )
                } else if (!input.streamListForceRefreshed) {
                    ErrorDecision.RefreshStreamListForFallback(fromDecodeFailure = false)
                } else {
                    val nextAttempt = input.keepOriginalRetryAttempt + 1
                    ErrorDecision.KeepOriginalAndBuffer(
                        reasonDetail = input.reasonDetail,
                        attempt = nextAttempt,
                        delayMs = keepOriginalRetryDelayMs(nextAttempt)
                    )
                }
            }
        }
    }

    /**
     * Advances the video decode fallback ladder by exactly ONE deterministic step:
     *  - Pre-check rollback (once): if pre-check skipped Level 1 and the pre-checked stage failed,
     *    roll back once to native Level 1 before continuing down the ladder.
     *  - Level 1 (DV_NATIVE) -> Level 2 (HDR10_BASE_LAYER for DV Profile 8/7)
     *  - Level 2 / DV Profile 5 / non-DV -> Level 3 (TRANSCODE, stepping down all available tiers)
     *  - Level 3 (TRANSCODE) with more untried tiers -> next lower transcode tier
     *  - No transcode available -> optional auto SW decode (ONLY <= 1080p, never 4K)
     *  - Exhausted -> Level 4 (DIAGNOSTIC_PANEL with exact stuck stage + fallback trail + manual SW)
     */
    private fun decideDecodeLadderStep(
        input: ErrorDecisionInput,
        mode: String,
        failurePrefix: String?
    ): ErrorDecision {
        // 0. Pre-check rollback: if capability pre-check skipped Level 1 and the pre-checked stage
        //    failed, roll back ONCE to native Level 1 in case OEM MediaCodecList under-reported support.
        if (input.precheckApplied &&
            !input.nativeLevel1Tried &&
            (input.fallbackStage == PlaybackFallbackStage.HDR10_BASE_LAYER ||
                input.fallbackStage == PlaybackFallbackStage.TRANSCODE)
        ) {
            return ErrorDecision.RollbackPrecheckToNative(
                reasonDetail = input.reasonDetail,
                delayMs = 200L
            )
        }

        // 1. Level 1 -> Level 2: DV Profile 8 / 7 MUST try HDR10 base-layer fallback first (never skip),
        //    unless pre-check already tried HDR10 and rolled back to Level 1.
        if (input.fallbackStage == PlaybackFallbackStage.DV_NATIVE &&
            !input.precheckApplied &&
            DolbyVisionProfileDetector.supportsHdr10BaseLayer(input.dolbyVisionProfile)
        ) {
            return ErrorDecision.FallbackToHdr10BaseLayer(
                profile = input.dolbyVisionProfile,
                delayMs = 200L
            )
        }

        val spec = input.formatSpecSummary.ifBlank { input.reasonDetail }
        val trailSuffix = input.fallbackTrailSummary.takeIf { it.isNotBlank() }?.let { "\n轨迹：$it" }.orEmpty()

        // 2. Software decode already attempted and failed -> Level 4 diagnostic panel.
        if (input.fallbackStage == PlaybackFallbackStage.SOFTWARE_DECODE) {
            val stage = "软解兜底失败"
            return ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "卡在$stage（$spec）$trailSuffix",
                allowSwitchTranscode = input.hasTranscodeFallback,
                needForceRefreshTranscodes = false,
                stuckStage = stage,
                allowManualSoftwareFallback = false
            )
        }

        // 3. Already at Level 3 (TRANSCODE): keep stepping down remaining untried lower tiers
        //    (e.g. Quark 4K -> 2K -> 1080P -> 720P; Emby primary HLS -> safe 1080P HLS) before giving up!
        if (input.fallbackStage == PlaybackFallbackStage.TRANSCODE) {
            if (input.hasTranscodeFallback) {
                return ErrorDecision.DegradeToTranscode(
                    reasonDetail = input.reasonDetail,
                    fromDecodeFailure = true,
                    toastMessage = "当前转码档不兼容，已继续降阶播放"
                )
            }
            if (input.canTryAutoSoftwareFallback && !input.softwareFallbackAttempted) {
                return ErrorDecision.FallbackToSoftwareDecoder(
                    failedDecoderName = input.failedDecoderName,
                    delayMs = 250L
                )
            }
            val stage = "第 3 级（转码流解码失败）"
            return ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "卡在$stage（$spec）$trailSuffix",
                allowSwitchTranscode = false,
                needForceRefreshTranscodes = false,
                stuckStage = stage,
                allowManualSoftwareFallback = !input.softwareFallbackAttempted
            )
        }

        val stuckStage = when {
            input.fallbackStage == PlaybackFallbackStage.HDR10_BASE_LAYER ->
                "第 2 级（HDR10 降级失败）"
            input.dolbyVisionProfile == DolbyVisionProfile.PROFILE_5 ->
                "第 1 级（杜比视界 Profile 5 不兼容且无 HDR10 基础层）"
            DolbyVisionProfileDetector.isDolbyVision(input.dolbyVisionProfile) ->
                "第 1 级（杜比视界原画硬解失败）"
            !failurePrefix.isNullOrBlank() ->
                "第 1 级（$failurePrefix）"
            else ->
                "第 1 级（设备硬解不支持此规格）"
        }

        // 4. Strict Quark ONLY mode: allow Level 2 HDR10 (still original direct stream), but NEVER
        //    auto-downgrade to server transcode; open Level 4 panel with manual transcode & SW buttons.
        if (input.isQuarkOriginal && mode == QuarkOriginalMode.ONLY) {
            val suffix = if (input.hasTranscodeFallback) "，可点击「切换转码播放」手动切换" else ""
            return ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "卡在$stuckStage（$spec）。当前为「仅原画直连」模式，未自动降级转码$suffix$trailSuffix",
                allowSwitchTranscode = input.hasTranscodeFallback,
                needForceRefreshTranscodes = !input.hasTranscodeFallback && !input.streamListForceRefreshed,
                stuckStage = stuckStage,
                allowManualSoftwareFallback = !input.softwareFallbackAttempted
            )
        }

        val transcodeToast = when {
            input.fallbackStage == PlaybackFallbackStage.HDR10_BASE_LAYER ->
                "HDR10 降级仍不兼容，已降级转码播放"
            input.dolbyVisionProfile == DolbyVisionProfile.PROFILE_5 ->
                "杜比视界 Profile 5 无基础层，已降级转码播放"
            DolbyVisionProfileDetector.isDolbyVision(input.dolbyVisionProfile) ->
                "杜比视界不兼容，已降级转码播放"
            else ->
                "硬件解码不兼容，已降级转码播放"
        }

        // 5. Level 3: auto-downgrade to transcode stream (Quark / Emby) when available.
        if (input.hasTranscodeFallback) {
            return ErrorDecision.DegradeToTranscode(
                reasonDetail = input.reasonDetail,
                fromDecodeFailure = true,
                toastMessage = transcodeToast
            )
        }

        // 6. Force-refresh stream list once before concluding no transcode exists (Quark / Emby).
        if (!input.streamListForceRefreshed) {
            return ErrorDecision.RefreshStreamListForFallback(
                fromDecodeFailure = true,
                stuckStageHint = stuckStage
            )
        }

        // 7. No transcode stream available: auto software decode ONLY if confirmed <= 1080p.
        if (input.canTryAutoSoftwareFallback && !input.softwareFallbackAttempted) {
            return ErrorDecision.FallbackToSoftwareDecoder(
                failedDecoderName = input.failedDecoderName,
                delayMs = 250L
            )
        }

        // 8. Level 4: exhausted -> non-fatal diagnostic panel (with manual SW decode button for 4K/high-spec).
        return ErrorDecision.ShowDecodeFailurePanel(
            title = "解码失败",
            message = "卡在$stuckStage（$spec），无可用转码流$trailSuffix",
            allowSwitchTranscode = false,
            needForceRefreshTranscodes = false,
            stuckStage = stuckStage,
            allowManualSoftwareFallback = !input.softwareFallbackAttempted
        )
    }

    private fun buildDecodeFailurePanel(
        input: ErrorDecisionInput,
        prefix: String,
        stuckStage: String
    ): ErrorDecision.ShowDecodeFailurePanel {
        val trailSuffix = input.fallbackTrailSummary.takeIf { it.isNotBlank() }?.let { "\n轨迹：$it" }.orEmpty()
        return when {
            input.hasTranscodeFallback -> ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "$prefix，可重试原画或切换转码播放$trailSuffix",
                allowSwitchTranscode = true,
                needForceRefreshTranscodes = false,
                stuckStage = stuckStage,
                allowManualSoftwareFallback = !input.softwareFallbackAttempted
            )
            !input.streamListForceRefreshed -> ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "$prefix，正在确认可用转码流…$trailSuffix",
                allowSwitchTranscode = false,
                needForceRefreshTranscodes = true,
                stuckStage = stuckStage,
                allowManualSoftwareFallback = !input.softwareFallbackAttempted
            )
            else -> ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "解码失败，无可用转码流（${input.reasonDetail}）$trailSuffix",
                allowSwitchTranscode = false,
                needForceRefreshTranscodes = false,
                stuckStage = stuckStage,
                allowManualSoftwareFallback = !input.softwareFallbackAttempted
            )
        }
    }
}
