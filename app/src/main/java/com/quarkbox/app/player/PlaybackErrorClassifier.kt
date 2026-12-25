package com.quarkbox.app.player

import com.quarkbox.app.data.QuarkOriginalMode

/**
 * Pure-Kotlin playback error taxonomy & retry/fallback decision engine.
 *
 * Strictly separates network/link errors (eligible for URL refresh and visible transcode
 * fallback) from decode/parse errors (which must never auto-downgrade or falsely claim
 * that a direct link is dead).
 */
enum class PlaybackErrorKind {
    /** IO / connection failure / timeout / HTTP 403/404/416/5xx / expired direct link */
    NETWORK_LINK,
    /** Unsupported codec or exceeds hardware/software decoder capabilities */
    UNSUPPORTED_FORMAT,
    /** Container/manifest parse failure (may be chunk misalignment — 1 proxy rebuild allowed) */
    CONTAINER_PARSE,
    /** Runtime decoder failure (check buffer starvation before counting retries) */
    DECODE,
    /** Anything else */
    OTHER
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
    val canTrySoftwareFallback: Boolean = false,
    val softwareFallbackAttempted: Boolean = false,
    val failedDecoderName: String = "",
    val formatSpecSummary: String = ""
)

sealed interface ErrorDecision {
    /**
     * Hardware decoder rejected an exceeds-capabilities or unsupported-profile stream.
     * Explicitly exclude [failedDecoderName] in MediaCodecSelector and re-prepare once to
     * force software decoding before showing the decode failure panel.
     */
    data class FallbackToSoftwareDecoder(
        val failedDecoderName: String,
        val delayMs: Long = 300L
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
    data object RefreshStreamListForFallback : ErrorDecision

    /** Visible downgrade to transcode stream (keeps playback position). */
    data class DegradeToTranscode(val reasonDetail: String) : ErrorDecision

    /**
     * No transcode fallback exists after force-refresh: keep original and re-prepare
     * in-place after escalating backoff (3s / 6s / 12s cap) until READY or user exits.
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
        val needForceRefreshTranscodes: Boolean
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
                if (input.canTrySoftwareFallback && !input.softwareFallbackAttempted) {
                    ErrorDecision.FallbackToSoftwareDecoder(
                        failedDecoderName = input.failedDecoderName,
                        delayMs = 300L
                    )
                } else {
                    buildHardwareUnsupportedPanel(input)
                }
            }

            PlaybackErrorKind.CONTAINER_PARSE -> {
                if (!input.containerRebuildRetried) {
                    ErrorDecision.RebuildProxyAndRetry(delayMs = 600L)
                } else {
                    buildDecodeFailurePanel(
                        input = input,
                        prefix = "容器解析失败（${input.reasonDetail}）"
                    )
                }
            }

            PlaybackErrorKind.DECODE -> {
                // Explicit exceeds-capabilities / unsupported format / decoder-init failures
                // MUST NEVER enter BufferAndWait regardless of empty buffer or unmeasurable source.
                if (input.formatSupport != FormatSupportKind.SUPPORTED || !input.allowStarvationBufferWait) {
                    return if (input.canTrySoftwareFallback && !input.softwareFallbackAttempted) {
                        ErrorDecision.FallbackToSoftwareDecoder(
                            failedDecoderName = input.failedDecoderName,
                            delayMs = 300L
                        )
                    } else {
                        buildHardwareUnsupportedPanel(input)
                    }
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
                        buildDecodeFailurePanel(
                            input = input,
                            prefix = "连续 $MAX_CONSECUTIVE_BUFFER_WAIT_AT_SAME_POS 次缓冲等待仍无进展（${input.reasonDetail}）"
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
                        buildDecodeFailurePanel(
                            input = input,
                            prefix = "连续 $MAX_DECODE_FAILURES_BEFORE_PANEL 次解码失败（${input.reasonDetail}）"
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
                        needForceRefreshTranscodes = false
                    )
                }
            }

            PlaybackErrorKind.NETWORK_LINK -> {
                if (!input.isQuarkOriginal) {
                    if (input.hasTranscodeFallback) {
                        ErrorDecision.DegradeToTranscode(input.reasonDetail)
                    } else if (!input.streamListForceRefreshed) {
                        ErrorDecision.RefreshStreamListForFallback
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
                    ErrorDecision.DegradeToTranscode(input.reasonDetail)
                } else if (!input.streamListForceRefreshed) {
                    ErrorDecision.RefreshStreamListForFallback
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

    private fun buildHardwareUnsupportedPanel(
        input: ErrorDecisionInput
    ): ErrorDecision.ShowDecodeFailurePanel {
        val spec = input.formatSpecSummary.ifBlank { input.reasonDetail }
        val swSuffix = if (input.softwareFallbackAttempted) "（软解回退亦失败）" else ""
        val head = "设备硬解不支持此规格（$spec）$swSuffix"
        return when {
            input.hasTranscodeFallback -> ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "$head，可切换转码流播放",
                allowSwitchTranscode = true,
                needForceRefreshTranscodes = false
            )
            !input.streamListForceRefreshed -> ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = head,
                allowSwitchTranscode = false,
                needForceRefreshTranscodes = true
            )
            else -> ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "$head，无可用转码流",
                allowSwitchTranscode = false,
                needForceRefreshTranscodes = false
            )
        }
    }

    private fun buildDecodeFailurePanel(
        input: ErrorDecisionInput,
        prefix: String
    ): ErrorDecision.ShowDecodeFailurePanel {
        return when {
            input.hasTranscodeFallback -> ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "$prefix，可重试原画或切换转码流",
                allowSwitchTranscode = true,
                needForceRefreshTranscodes = false
            )
            !input.streamListForceRefreshed -> ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "$prefix，正在确认可用转码流…",
                allowSwitchTranscode = false,
                needForceRefreshTranscodes = true
            )
            else -> ErrorDecision.ShowDecodeFailurePanel(
                title = "解码失败",
                message = "解码失败，无可用转码流（${input.reasonDetail}）",
                allowSwitchTranscode = false,
                needForceRefreshTranscodes = false
            )
        }
    }
}
