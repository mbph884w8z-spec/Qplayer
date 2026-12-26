package com.quarkbox.app.player

import com.quarkbox.app.data.QuarkOriginalMode

/**
 * Pure-Kotlin playback error taxonomy & 4-level fallback decision engine.
 *
 * Strictly separates network/link errors (eligible for URL refresh and link-fallback transcode)
 * from decode/format errors, which follow the 4-level playback fallback ladder one step at a time
 * without skipping levels or falsely claiming that a direct link is dead:
 *  1. DV / original native hardware decode ([PlaybackFallbackStage.DV_NATIVE])
 *  2. HDR10 base-layer fallback for DV Profile 8/7 (rewrite to HEVC + strip RPU NALs)
 *  3. Transcode fallback (when Level 2 still fails, or DV Profile 5 / unsupported codec;
 *     Quark ONLY mode never auto-downgrades and lets the user choose on the panel)
 *  4. Non-fatal diagnostic panel stating exactly which stage failed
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
    /** Anything else */
    OTHER
}

/**
 * Current position in the 4-level video playback fallback ladder.
 */
enum class PlaybackFallbackStage {
    /** Level 1: DV / original native hardware decode (unchanged; working streams never downgrade). */
    DV_NATIVE,
    /** Level 2: DV Profile 8/7 rewritten to plain HEVC with RPU NALs stripped (HDR10 base layer). */
    HDR10_BASE_LAYER,
    /** Level 3: Server transcode stream (Quark / Emby), preserving playback position. */
    TRANSCODE,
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
    val failedOnHevcFallbackForDv: Boolean = false
)

sealed interface ErrorDecision {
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

    /** Non-fatal overlay panel for decode/format/container failure (never clears video frame). */
    data class ShowDecodeFailurePanel(
        val title: String,
        val message: String,
        val allowSwitchTranscode: Boolean,
        val needForceRefreshTranscodes: Boolean,
        val stuckStage: String = ""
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

            PlaybackErrorKind.CONTAINER_PARSE -> {
                if (!input.containerRebuildRetried) {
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
                // DV Profile 8/7 failing on Media3's internal HEVC fallback (e.g. Error 0x800):
                // MUST NEVER enter BufferAndWait; advance 1 step down the 4-level fallback ladder.
                if (input.formatSupport != FormatSupportKind.SUPPORTED ||
                    !input.allowStarvationBufferWait ||
                    input.failedOnHevcFallbackForDv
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
     * Advances the 4-level video decode fallback ladder by exactly ONE step:
     *  Level 1 (DV_NATIVE) -> Level 2 (HDR10_BASE_LAYER for DV Profile 8/7)
     *                      -> Level 3 (TRANSCODE for Level 2 failure / DV Profile 5 / non-DV)
     *                      -> Level 4 (DIAGNOSTIC_PANEL with exact stuck stage)
     *
     * Rules:
     *  - Never skip Level 2 for DV Profile 8/7.
     *  - Never auto-downgrade to transcode when Quark is in ONLY mode (open Level 4 panel with
     *    manual "切换转码播放" option instead).
     *  - Never misclassify decode failures as expired direct links.
     */
    private fun decideDecodeLadderStep(
        input: ErrorDecisionInput,
        mode: String,
        failurePrefix: String?
    ): ErrorDecision {
        // Level 1 -> Level 2: DV Profile 8 / 7 MUST try HDR10 base-layer fallback first (never skip).
        if (input.fallbackStage == PlaybackFallbackStage.DV_NATIVE &&
            DolbyVisionProfileDetector.supportsHdr10BaseLayer(input.dolbyVisionProfile)
        ) {
            return ErrorDecision.FallbackToHdr10BaseLayer(
                profile = input.dolbyVisionProfile,
                delayMs = 200L
            )
        }

        val spec = input.formatSpecSummary.ifBlank { input.reasonDetail }

        // Already at Level 3 (TRANSCODE) -> Level 4 diagnostic panel.
        if (input.fallbackStage == PlaybackFallbackStage.TRANSCODE) {
            val stage = "第 3 级（转码流解码失败）"
            return ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "卡在$stage（$spec）",
                allowSwitchTranscode = input.hasTranscodeFallback,
                needForceRefreshTranscodes = false,
                stuckStage = stage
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

        // Strict Quark ONLY mode: never auto-downgrade to transcode; show Level 4 diagnostic panel
        // with a manual "切换转码播放" button for the user to choose.
        if (input.isQuarkOriginal && mode == QuarkOriginalMode.ONLY) {
            val suffix = if (input.hasTranscodeFallback) "，可点击「切换转码播放」手动切换" else ""
            return ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "卡在$stuckStage（$spec）。当前为「仅原画直连」模式，未自动降级转码$suffix",
                allowSwitchTranscode = input.hasTranscodeFallback,
                needForceRefreshTranscodes = !input.hasTranscodeFallback && !input.streamListForceRefreshed,
                stuckStage = stuckStage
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

        // Level 3: auto-downgrade to transcode stream (Quark / Emby) when available.
        if (input.hasTranscodeFallback) {
            return ErrorDecision.DegradeToTranscode(
                reasonDetail = input.reasonDetail,
                fromDecodeFailure = true,
                toastMessage = transcodeToast
            )
        }

        // Force-refresh stream list once before concluding no transcode exists (Quark / Emby).
        if (!input.streamListForceRefreshed) {
            return ErrorDecision.RefreshStreamListForFallback(
                fromDecodeFailure = true,
                stuckStageHint = stuckStage
            )
        }

        // Level 4: no transcode stream available -> non-fatal diagnostic panel.
        return ErrorDecision.ShowDecodeFailurePanel(
            title = "解码失败",
            message = "卡在$stuckStage（$spec），无可用转码流",
            allowSwitchTranscode = false,
            needForceRefreshTranscodes = false,
            stuckStage = stuckStage
        )
    }

    private fun buildDecodeFailurePanel(
        input: ErrorDecisionInput,
        prefix: String,
        stuckStage: String
    ): ErrorDecision.ShowDecodeFailurePanel {
        return when {
            input.hasTranscodeFallback -> ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "$prefix，可重试原画或切换转码播放",
                allowSwitchTranscode = true,
                needForceRefreshTranscodes = false,
                stuckStage = stuckStage
            )
            !input.streamListForceRefreshed -> ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "$prefix，正在确认可用转码流…",
                allowSwitchTranscode = false,
                needForceRefreshTranscodes = true,
                stuckStage = stuckStage
            )
            else -> ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "解码失败，无可用转码流（${input.reasonDetail}）",
                allowSwitchTranscode = false,
                needForceRefreshTranscodes = false,
                stuckStage = stuckStage
            )
        }
    }
}
