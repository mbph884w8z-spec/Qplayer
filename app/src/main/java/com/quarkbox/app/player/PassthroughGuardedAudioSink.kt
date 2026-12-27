package com.quarkbox.app.player

import androidx.annotation.OptIn
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

/**
 * Compact `@Stable` state holder for HDMI / AudioTrack bitstream passthrough.
 * Kept grouped outside `CinemaPlayerRoot` so Compose/R8 register pressure stays well within
 * ART DEX verifier bounds (consistent with [PlaybackFallbackState]).
 */
@OptIn(UnstableApi::class)
@Stable
internal class AudioPassthroughState(
    val audioAttributes: AudioAttributes,
    val plan: ResolvedPassthroughPlan,
    initialSpeed: Float
) {
    val runtimeDisabledRef = AtomicBoolean(false)
    val speedBypassedRef = AtomicBoolean(abs(initialSpeed - 1.0f) > 0.001f)
    val configuredPassthroughRef = AtomicBoolean(false)
    val configuredMimeRef = AtomicReference<String?>(null)
    val sinkRef = AtomicReference<PassthroughGuardedAudioSink?>(null)

    var activeAudioTrackConfig by mutableStateOf<AudioSink.AudioTrackConfig?>(null)
    var fallbackReason by mutableStateOf<String?>(null)

    fun isPassthroughAllowed(): Boolean =
        plan.passthroughEnabled && !runtimeDisabledRef.get() && !speedBypassedRef.get()

    fun resetForEpisode(currentSpeed: Float) {
        runtimeDisabledRef.set(false)
        configuredPassthroughRef.set(false)
        configuredMimeRef.set(null)
        speedBypassedRef.set(abs(currentSpeed - 1.0f) > 0.001f)
        activeAudioTrackConfig = null
        fallbackReason = null
    }
}

/**
 * Thin guard around Media3 [DefaultAudioSink] (constructed with `Builder()` so custom
 * [AudioCapabilities] are not overwritten by `AudioCapabilitiesReceiver`).
 *
 * Allows dynamic toggling of compressed bitstream passthrough without rebuilding ExoPlayer:
 *  - When `isPassthroughAllowed()` returns `false` (e.g. non-1.0x playback speed, user mode OFF,
 *    or runtime fallback after passthrough AudioTrack init/write failure), non-PCM formats are
 *    rejected so MediaCodec / FFmpeg decodes to PCM seamlessly.
 *  - Reports whether the current sink configuration is compressed passthrough or PCM so error
 *    handling can accurately trigger one-shot automatic PCM fallback.
 */
@OptIn(UnstableApi::class)
class PassthroughGuardedAudioSink(
    delegate: DefaultAudioSink,
    private val isPassthroughAllowed: () -> Boolean,
    private val onConfigureMode: (isPassthrough: Boolean, inputFormat: Format) -> Unit
) : ForwardingAudioSink(delegate) {

    @Volatile
    private var sinkListener: AudioSink.Listener? = null

    override fun setListener(listener: AudioSink.Listener) {
        sinkListener = listener
        super.setListener(listener)
    }

    override fun supportsFormat(format: Format): Boolean {
        if (!isPassthroughAllowed() && format.sampleMimeType != MimeTypes.AUDIO_RAW) {
            return false
        }
        return super.supportsFormat(format)
    }

    override fun getFormatSupport(format: Format): Int {
        if (!isPassthroughAllowed() && format.sampleMimeType != MimeTypes.AUDIO_RAW) {
            return AudioSink.SINK_FORMAT_UNSUPPORTED
        }
        return super.getFormatSupport(format)
    }

    override fun configure(
        inputFormat: Format,
        specifiedBufferSize: Int,
        outputChannels: IntArray?
    ) {
        val isPassthrough = inputFormat.sampleMimeType != MimeTypes.AUDIO_RAW
        onConfigureMode(isPassthrough, inputFormat)
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    fun notifyCapabilitiesChanged() {
        sinkListener?.onAudioCapabilitiesChanged()
    }
}
