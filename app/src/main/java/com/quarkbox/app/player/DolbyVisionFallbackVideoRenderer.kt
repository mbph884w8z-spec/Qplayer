package com.quarkbox.app.player

import android.content.Context
import android.os.Handler
import androidx.annotation.OptIn
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioOffloadSupportProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.compose.ui.focus.FocusRequester
import com.quarkbox.app.data.EmbyChapterInfo
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Compact state holder for the video playback fallback ladder, capability pre-check,
 * stall watchdog, series-session memory, and codec diagnostics.
 * Keeps these states grouped out of [CinemaPlayerRoot] so R8 register pressure stays well
 * within ART DEX verifier bounds.
 */
@Stable
internal class PlaybackFallbackState {
    val hdr10FallbackActiveRef = AtomicBoolean(false)
    val excludedVideoDecodersRef = AtomicReference<Set<String>>(emptySet())
    val forceSoftwareOnlyVideoRef = AtomicBoolean(false)

    var fallbackStage by mutableStateOf(PlaybackFallbackStage.DV_NATIVE)
    var activeDolbyVisionProfile by mutableStateOf(DolbyVisionProfile.NONE)
    var lastFallbackToastStage by mutableStateOf<PlaybackFallbackStage?>(null)
    var fallbackStatusNote by mutableStateOf<String?>(null)
    var pendingSuccessToast by mutableStateOf<String?>(null)
    var lastSourceVideoCodecs by mutableStateOf<String?>(null)
    var lastSourceVideoMime by mutableStateOf<String?>(null)
    var lastSourceVideoWidth by mutableIntStateOf(0)
    var lastSourceVideoHeight by mutableIntStateOf(0)
    var videoCodecErrorOccurred by mutableStateOf(false)
    var videoDecoderInitCount by mutableIntStateOf(0)
    var consecutiveBufferWaitCount by mutableIntStateOf(0)
    var lastBufferWaitPosMs by mutableLongStateOf(-1L)

    // Pre-check & rollback state
    var precheckApplied by mutableStateOf(false)
    var precheckRolledBack by mutableStateOf(false)
    var nativeLevel1Tried by mutableStateOf(true)
    var softwareFallbackAttempted by mutableStateOf(false)

    // First-frame watchdog & diagnostic trail
    var firstFrameRenderedForAttempt by mutableStateOf(false)
    var attemptGeneration by mutableIntStateOf(0)
    var fallbackTrail by mutableStateOf<List<String>>(emptyList())
    var panelAllowManualSoftware by mutableStateOf(false)

    // Slow-network buffering prompt (non-focus-stealing banner; never auto-degrades when ignored)
    var slowNetworkPromptVisible by mutableStateOf(false)
    var slowNetworkPromptDetail by mutableStateOf("")
    var slowNetworkWaitExtensionCount by mutableIntStateOf(0)
    var slowNetworkPromptFocused by mutableStateOf(false)
    val slowNetworkWaitBtnFocus = FocusRequester()

    // Active resolved buffer tier plan for this playback session
    var resolvedBufferPlan: PlayerBufferConfig.ResolvedBufferPlan = PlayerBufferConfig.resolvePlan()
    var bufferDowngradeToastShown by mutableStateOf(false)

    // Non-fatal error overlay panel state (kept here to minimize CinemaPlayerRoot DEX register pressure)
    var panelTitle by mutableStateOf("")
    var panelMessage by mutableStateOf("")
    var panelPrimaryLabel by mutableStateOf("重试")
    var panelShowTranscodeBtn by mutableStateOf(false)
    var panelIsDecodeFailure by mutableStateOf(false)
    var panelResumePosMs by mutableLongStateOf(0L)
    val panelPrimaryFocus = FocusRequester()
    val panelVisible: Boolean get() = panelTitle.isNotBlank()

    fun clearNonFatalPanel() {
        panelTitle = ""
        panelMessage = ""
        panelShowTranscodeBtn = false
        panelIsDecodeFailure = false
        panelAllowManualSoftware = false
    }

    // In-session series fallback memory (cleared on exit or title switch; never persisted globally)
    var seriesSessionHint by mutableStateOf<SeriesSessionFallbackHint?>(null)

    // Real container chapters parsed on-demand from MKV/WebM (Quark / SMB / WebDAV / 115)
    var containerChapters by mutableStateOf<List<EmbyChapterInfo>>(emptyList())

    fun clearSlowNetworkPrompt() {
        slowNetworkPromptVisible = false
        slowNetworkPromptDetail = ""
        slowNetworkPromptFocused = false
    }

    fun recordTrailStep(step: String) {
        val clean = step.trim()
        if (clean.isEmpty()) return
        if (fallbackTrail.lastOrNull() == clean) return
        fallbackTrail = (fallbackTrail + clean).takeLast(12)
    }

    fun markNewAttempt() {
        firstFrameRenderedForAttempt = false
        clearSlowNetworkPrompt()
        slowNetworkWaitExtensionCount = 0
        attemptGeneration += 1
    }

    fun resetDecoderOverrides() {
        excludedVideoDecodersRef.set(emptySet())
        forceSoftwareOnlyVideoRef.set(false)
        softwareFallbackAttempted = false
    }

    fun resetLadder() {
        hdr10FallbackActiveRef.set(false)
        resetDecoderOverrides()
        fallbackStage = PlaybackFallbackStage.DV_NATIVE
        activeDolbyVisionProfile = DolbyVisionProfile.NONE
        lastFallbackToastStage = null
        fallbackStatusNote = null
        pendingSuccessToast = null
        lastSourceVideoCodecs = null
        lastSourceVideoMime = null
        lastSourceVideoWidth = 0
        lastSourceVideoHeight = 0
        precheckApplied = false
        precheckRolledBack = false
        nativeLevel1Tried = true
        firstFrameRenderedForAttempt = false
        clearSlowNetworkPrompt()
        slowNetworkWaitExtensionCount = 0
        fallbackTrail = emptyList()
        panelAllowManualSoftware = false
    }

    fun resetBufferWait() {
        consecutiveBufferWaitCount = 0
        lastBufferWaitPosMs = -1L
    }

    fun resetSession() {
        videoCodecErrorOccurred = false
        videoDecoderInitCount = 0
        containerChapters = emptyList()
        resetLadder()
        resetBufferWait()
    }
}

/**
 * Custom [MediaCodecVideoRenderer] supporting Level 2 (HDR10 base-layer) fallback for
 * Dolby Vision Profile 8 / Profile 7 streams.
 *
 * - Level 1 (`hdr10FallbackActive() == false`): zero-allocation, 100% pass-through directly to
 *   [MediaCodecVideoRenderer]; normal SDR, HDR10, and native DV hardware decoding are untouched.
 * - Level 2 (`hdr10FallbackActive() == true`): rewrites DV Profile 8/7 format metadata to plain
 *   `video/hevc` (clearing the DV codec profile tag so hardware HEVC decoders accept it while
 *   preserving HDR10 ColorInfo) and strips HEVC NAL type 62 (RPU, plus type 63 EL for Profile 7)
 *   in-place right before [MediaCodecAdapter.queueInputBuffer], substituting a spec-compliant
 *   AUD NAL if stripping empties a non-EOS frame.
 */
@OptIn(UnstableApi::class)
internal class DolbyVisionFallbackVideoRenderer(
    context: Context,
    codecAdapterFactory: MediaCodecAdapter.Factory,
    mediaCodecSelector: MediaCodecSelector,
    allowedJoiningTimeMs: Long,
    enableDecoderFallback: Boolean,
    eventHandler: Handler?,
    eventListener: VideoRendererEventListener?,
    maxDroppedFramesToNotify: Int,
    private val hdr10FallbackActive: () -> Boolean,
    private val onHdr10RewriteApplied: ((DolbyVisionProfile) -> Unit)? = null
) : MediaCodecVideoRenderer(
    context,
    codecAdapterFactory,
    mediaCodecSelector,
    allowedJoiningTimeMs,
    enableDecoderFallback,
    eventHandler,
    eventListener,
    maxDroppedFramesToNotify
) {
    private var activeStrippedProfile: DolbyVisionProfile = DolbyVisionProfile.NONE
    private var rpuScratch: ByteArray? = null

    private fun rewriteFormatIfNeeded(format: Format): Pair<Format, DolbyVisionProfile> {
        if (!hdr10FallbackActive()) return format to DolbyVisionProfile.NONE
        val profile = DolbyVisionProfileDetector.detect(format.codecs, format.sampleMimeType)
        if (!DolbyVisionProfileDetector.supportsHdr10BaseLayer(profile)) {
            return format to DolbyVisionProfile.NONE
        }
        val stripEl = profile == DolbyVisionProfile.PROFILE_7
        val cleanedInitData = if (format.initializationData.isNotEmpty()) {
            format.initializationData.map { chunk ->
                HevcRpuFilter.stripRpuNals(chunk, stripEnhancementLayer = stripEl)
            }
        } else {
            format.initializationData
        }
        val rewritten = format.buildUpon()
            .setSampleMimeType(MimeTypes.VIDEO_H265)
            .setCodecs(DolbyVisionProfileDetector.stripDolbyVisionCodecTag(format.codecs, format.sampleMimeType))
            .setInitializationData(cleanedInitData)
            .build()
        return rewritten to profile
    }

    override fun supportsFormat(mediaCodecSelector: MediaCodecSelector, format: Format): Int {
        if (!hdr10FallbackActive()) {
            return super.supportsFormat(mediaCodecSelector, format)
        }
        val (effective, _) = rewriteFormatIfNeeded(format)
        return super.supportsFormat(mediaCodecSelector, effective)
    }

    override fun getDecoderInfos(
        mediaCodecSelector: MediaCodecSelector,
        decoderInputFormat: Format,
        requiresSecureDecoder: Boolean
    ): List<MediaCodecInfo> {
        if (!hdr10FallbackActive()) {
            return super.getDecoderInfos(mediaCodecSelector, decoderInputFormat, requiresSecureDecoder)
        }
        val (effective, _) = rewriteFormatIfNeeded(decoderInputFormat)
        return super.getDecoderInfos(mediaCodecSelector, effective, requiresSecureDecoder)
    }

    override fun onInputFormatChanged(formatHolder: FormatHolder): DecoderReuseEvaluation? {
        if (!hdr10FallbackActive()) {
            activeStrippedProfile = DolbyVisionProfile.NONE
            return super.onInputFormatChanged(formatHolder)
        }
        val fmt = formatHolder.format
        if (fmt != null) {
            val (effective, profile) = rewriteFormatIfNeeded(fmt)
            activeStrippedProfile = profile
            if (profile != DolbyVisionProfile.NONE) {
                formatHolder.format = effective
                onHdr10RewriteApplied?.invoke(profile)
            }
        } else {
            activeStrippedProfile = DolbyVisionProfile.NONE
        }
        return super.onInputFormatChanged(formatHolder)
    }

    override fun onQueueInputBuffer(buffer: DecoderInputBuffer) {
        val profile = activeStrippedProfile
        if (profile != DolbyVisionProfile.NONE &&
            hdr10FallbackActive() &&
            !buffer.isEncrypted &&
            !buffer.isEndOfStream
        ) {
            val data = buffer.data
            if (data != null && data.remaining() >= 4) {
                val needed = data.remaining()
                var scratch = rpuScratch
                if (scratch == null || scratch.size < needed) {
                    scratch = ByteArray(needed.coerceAtLeast(65_536))
                    rpuScratch = scratch
                }
                HevcRpuFilter.stripRpuNalsInPlace(
                    buffer = data,
                    stripEnhancementLayer = profile == DolbyVisionProfile.PROFILE_7,
                    scratch = scratch,
                    substituteAudIfEmpty = true
                )
            }
        }
        super.onQueueInputBuffer(buffer)
    }

    override fun onDisabled() {
        activeStrippedProfile = DolbyVisionProfile.NONE
        super.onDisabled()
    }

    override fun onReset() {
        activeStrippedProfile = DolbyVisionProfile.NONE
        rpuScratch = null
        super.onReset()
    }
}

/**
 * RenderersFactory unifying the video fallback ladder (HDR10 base-layer rewrite + optional
 * software-decoder / excluded-decoder filtering) while preserving FFmpeg software audio decoding
 * (`EXTENSION_RENDERER_MODE_ON` via `media3-ffmpeg-decoder`) and exact
 * [DefaultRenderersFactory.getCodecAdapterFactory] wiring.
 */
@OptIn(UnstableApi::class)
internal class QplayerRenderersFactory(
    context: Context,
    private val hdr10FallbackActive: () -> Boolean,
    private val excludedVideoDecoders: () -> Set<String> = { emptySet() },
    private val forceSoftwareOnlyVideo: () -> Boolean = { false },
    private val onHdr10RewriteApplied: ((DolbyVisionProfile) -> Unit)? = null,
    private val audioPassthroughState: AudioPassthroughState? = null
) : DefaultRenderersFactory(context) {

    init {
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
        setEnableDecoderFallback(true)
        setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            val all = MediaCodecSelector.DEFAULT.getDecoderInfos(
                mimeType,
                requiresSecureDecoder,
                requiresTunnelingDecoder
            )
            when {
                mimeType.startsWith("video/", ignoreCase = true) -> {
                    val excluded = excludedVideoDecoders()
                    val swOnly = forceSoftwareOnlyVideo()
                    if (excluded.isEmpty() && !swOnly) {
                        all
                    } else {
                        PlaybackDiagnosticLog.filterVideoDecoders(
                            decoders = all,
                            nameOf = { it.name },
                            excludedNames = excluded,
                            softwareOnly = swOnly
                        ).toMutableList()
                    }
                }
                mimeType.startsWith("audio/", ignoreCase = true) -> {
                    val ffmpegHandlesEac3 = runCatching {
                        androidx.media3.decoder.ffmpeg.FfmpegLibrary.isAvailable() &&
                            androidx.media3.decoder.ffmpeg.FfmpegLibrary.supportsFormat(mimeType)
                    }.getOrDefault(false)
                    PlaybackFallbackEngine.filterAudioDecoders(
                        mimeType = mimeType,
                        decoders = all,
                        nameOf = { it.name },
                        ffmpegSupportsMime = ffmpegHandlesEac3
                    ).toMutableList()
                }
                else -> all
            }
        }
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink? {
        val ptState = audioPassthroughState
            ?: return super.buildAudioSink(context, enableFloatOutput, enableAudioTrackPlaybackParams)
        @Suppress("DEPRECATION")
        val delegate = DefaultAudioSink.Builder()
            .setAudioCapabilities(AudioPassthroughHelper.buildAudioCapabilities(ptState.plan))
            .setAudioOffloadSupportProvider(DefaultAudioOffloadSupportProvider(context))
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .build()
        val guarded = PassthroughGuardedAudioSink(
            delegate = delegate,
            isPassthroughAllowed = { ptState.isPassthroughAllowed() },
            onConfigureMode = { isPassthrough, inputFormat ->
                ptState.configuredPassthroughRef.set(isPassthrough)
                ptState.configuredMimeRef.set(inputFormat.sampleMimeType)
                android.util.Log.i(
                    AudioPassthroughHelper.LOG_TAG,
                    "AudioSink.configure: passthrough=$isPassthrough mime=${inputFormat.sampleMimeType} " +
                        "codecs=${inputFormat.codecs} ch=${inputFormat.channelCount} sr=${inputFormat.sampleRate}"
                )
            }
        )
        ptState.sinkRef.set(guarded)
        return guarded
    }

    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>
    ) {
        out.add(
            DolbyVisionFallbackVideoRenderer(
                context = context,
                codecAdapterFactory = codecAdapterFactory,
                mediaCodecSelector = mediaCodecSelector,
                allowedJoiningTimeMs = allowedVideoJoiningTimeMs,
                enableDecoderFallback = enableDecoderFallback,
                eventHandler = eventHandler,
                eventListener = eventListener,
                maxDroppedFramesToNotify = MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY,
                hdr10FallbackActive = hdr10FallbackActive,
                onHdr10RewriteApplied = onHdr10RewriteApplied
            )
        )
    }
}
