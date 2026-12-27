package com.quarkbox.app.player

import android.app.UiModeManager
import android.content.Context
import android.content.IntentFilter
import android.content.res.Configuration
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioProfile
import android.media.AudioTrack
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink

/**
 * Standard Android AudioTrack HDMI / HAL bitstream passthrough mode.
 *
 * Uses only public Android AudioManager / AudioTrack / Media3 APIs (no root, no SELinux changes).
 */
object AudioPassthroughMode {
    const val AUTO = "auto"
    const val FORCE_EAC3 = "force_eac3"
    const val OFF = "off"
    const val DEFAULT = AUTO

    val VALID_MODES = setOf(AUTO, FORCE_EAC3, OFF)

    fun normalize(raw: String?): String =
        raw?.trim()?.lowercase()?.takeIf { it in VALID_MODES } ?: DEFAULT

    fun displayLabel(mode: String): String = when (normalize(mode)) {
        AUTO -> "自动直通"
        FORCE_EAC3 -> "兼容强制直通（E-AC-3）"
        OFF -> "关闭（PCM 解码）"
        else -> "自动直通"
    }
}

/**
 * Pure-Kotlin snapshot of system Audio HAL passthrough capabilities gathered across Android APIs.
 * Separated from Android framework calls so resolution logic is 100% JVM unit-testable.
 */
data class HalAudioProbeSnapshot(
    val sdkInt: Int,
    val uiModeIsTv: Boolean,
    val routedDeviceTypes: List<Int> = emptyList(),
    val connectedOutputDeviceTypes: List<Int> = emptyList(),
    val media3DefaultEncodings: Set<Int> = emptySet(),
    val directPlaybackEncodings: Set<Int> = emptySet(),
    val directMaxChannelsByEncoding: Map<Int, Int> = emptyMap(),
    val hdmiPlugEncodings: Set<Int> = emptySet(),
    val hdmiPlugMaxChannelCount: Int = 0,
    val iec61937EncapsulatedEncodings: Set<Int> = emptySet()
)

data class ResolvedPassthroughPlan(
    val mode: String,
    val effectiveEncodings: Set<Int>,
    val maxChannelCount: Int,
    val passthroughEnabled: Boolean,
    val suppressedForBluetooth: Boolean,
    val forcedEac3Injected: Boolean,
    val iec61937OnlyDetected: Boolean,
    val snapshot: HalAudioProbeSnapshot
)

object AudioPassthroughHelper {

    const val LOG_TAG = "QuarkBoxAudio"

    // Mirror integer encoding constants so pure JVM unit tests do not depend on android.media stubs.
    const val ENC_PCM_16BIT = 2
    const val ENC_AC3 = 5
    const val ENC_E_AC3 = 6
    const val ENC_DTS = 7
    const val ENC_DTS_HD = 8
    const val ENC_IEC61937 = 13
    const val ENC_DOLBY_TRUEHD = 14
    const val ENC_E_AC3_JOC = 18

    // Mirror AudioDeviceInfo.TYPE_* constants for pure JVM tests.
    const val DEV_TYPE_BUILTIN_SPEAKER = 2
    const val DEV_TYPE_WIRED_HEADSET = 3
    const val DEV_TYPE_WIRED_HEADPHONES = 4
    const val DEV_TYPE_LINE_DIGITAL = 6
    const val DEV_TYPE_BLUETOOTH_SCO = 7
    const val DEV_TYPE_BLUETOOTH_A2DP = 8
    const val DEV_TYPE_HDMI = 9
    const val DEV_TYPE_HDMI_ARC = 10
    const val DEV_TYPE_USB_DEVICE = 11
    const val DEV_TYPE_USB_HEADSET = 22
    const val DEV_TYPE_BLE_HEADSET = 26
    const val DEV_TYPE_BLE_SPEAKER = 27
    const val DEV_TYPE_HDMI_EARC = 29
    const val DEV_TYPE_BLE_BROADCAST = 30

    /**
     * Standard compressed AudioTrack encodings supported by Media3 1.5.0 DefaultAudioSink
     * when HAL handles HDMI / IEC61937 encapsulation internally.
     */
    val STANDARD_PASSTHROUGH_ENCODINGS: List<Int> = listOf(
        ENC_AC3,
        ENC_E_AC3,
        ENC_E_AC3_JOC,
        ENC_DTS,
        ENC_DTS_HD,
        ENC_DOLBY_TRUEHD
    )

    private val BLUETOOTH_OUTPUT_TYPES = setOf(
        DEV_TYPE_BLUETOOTH_A2DP,
        DEV_TYPE_BLUETOOTH_SCO,
        DEV_TYPE_BLE_HEADSET,
        DEV_TYPE_BLE_SPEAKER,
        DEV_TYPE_BLE_BROADCAST
    )

    private val DIGITAL_PASSTHROUGH_DEVICE_TYPES = setOf(
        DEV_TYPE_HDMI,
        DEV_TYPE_HDMI_ARC,
        DEV_TYPE_HDMI_EARC,
        DEV_TYPE_LINE_DIGITAL
    )

    /**
     * Pure-Kotlin capability reconciler.
     *
     * Key safety invariants (verified against Media3 1.5.0 AudioCapabilities bytecode):
     * 1. Never include ENCODING_E_AC3_JOC (18) unless HAL direct playback explicitly confirmed it;
     *    otherwise Media3 skips the built-in 18 -> 6 fallback and fails both JOC and E-AC-3.
     * 2. In AUTO mode, only allow standard encodings verified by HAL probing (Media3 default,
     *    API 29-32 multi-channel isDirectPlaybackSupported, API 33+ getDirectPlaybackSupport /
     *    getDirectProfilesForAttributes, or HDMI_AUDIO_PLUG / AudioDeviceInfo).
     * 3. In FORCE_EAC3 mode, if HAL probing missed ENCODING_E_AC3 (6), inject 6 (max 8ch) so
     *    both audio/eac3 and audio/eac3-joc (via 18 -> 6 downgrade) attempt standard AudioTrack
     *    passthrough, guarded by runtime PCM fallback on AudioTrack init/write failure.
     */
    fun resolvePassthroughPlan(
        snapshot: HalAudioProbeSnapshot,
        rawMode: String
    ): ResolvedPassthroughPlan {
        val mode = AudioPassthroughMode.normalize(rawMode)
        if (mode == AudioPassthroughMode.OFF) {
            return ResolvedPassthroughPlan(
                mode = mode,
                effectiveEncodings = setOf(ENC_PCM_16BIT),
                maxChannelCount = 8,
                passthroughEnabled = false,
                suppressedForBluetooth = false,
                forcedEac3Injected = false,
                iec61937OnlyDetected = false,
                snapshot = snapshot
            )
        }

        val routedToBt = isActivelyRoutedToBluetooth(snapshot)
        val hasDirectConfirmation = snapshot.directPlaybackEncodings.any { it in STANDARD_PASSTHROUGH_ENCODINGS }

        // In AUTO mode, if audio is actively routed to Bluetooth and HAL has no direct bitstream
        // confirmation for the active attributes, do not advertise passthrough encodings.
        if (mode == AudioPassthroughMode.AUTO && routedToBt && !hasDirectConfirmation) {
            return ResolvedPassthroughPlan(
                mode = mode,
                effectiveEncodings = setOf(ENC_PCM_16BIT),
                maxChannelCount = 8,
                passthroughEnabled = false,
                suppressedForBluetooth = true,
                forcedEac3Injected = false,
                iec61937OnlyDetected = false,
                snapshot = snapshot
            )
        }

        val effective = LinkedHashSet<Int>()
        effective.add(ENC_PCM_16BIT)

        val candidateUnion = buildSet {
            addAll(snapshot.media3DefaultEncodings)
            addAll(snapshot.directPlaybackEncodings)
            addAll(snapshot.hdmiPlugEncodings)
        }

        for (enc in STANDARD_PASSTHROUGH_ENCODINGS) {
            if (!isEncodingSupportedOnApi(enc, snapshot.sdkInt)) continue
            if (enc == ENC_E_AC3_JOC) {
                // CRITICAL Media3 1.5.0 rule: only advertise E-AC-3 JOC (18) when HAL direct
                // playback (or Media3 default) actually confirmed it; otherwise omit 18 so Media3
                // cleanly downgrades audio/eac3-joc to ENCODING_E_AC3 (6).
                val jocConfirmed = (ENC_E_AC3_JOC in snapshot.directPlaybackEncodings) ||
                    (ENC_E_AC3_JOC in snapshot.media3DefaultEncodings) ||
                    (snapshot.sdkInt < 29 && ENC_E_AC3_JOC in snapshot.hdmiPlugEncodings)
                if (jocConfirmed) {
                    effective.add(ENC_E_AC3_JOC)
                }
            } else if (enc in candidateUnion) {
                effective.add(enc)
            }
        }

        var forcedEac3Injected = false
        if (mode == AudioPassthroughMode.FORCE_EAC3 && ENC_E_AC3 !in effective) {
            effective.add(ENC_E_AC3)
            forcedEac3Injected = true
        }

        val iecOnly = snapshot.iec61937EncapsulatedEncodings.any {
            it in STANDARD_PASSTHROUGH_ENCODINGS && it !in snapshot.directPlaybackEncodings && it !in snapshot.media3DefaultEncodings
        }

        val probedMaxCh = maxOf(
            snapshot.directMaxChannelsByEncoding.values.maxOrNull() ?: 0,
            snapshot.hdmiPlugMaxChannelCount,
            if (effective.size > 1) 8 else 2
        ).coerceIn(2, 10)

        val enabled = effective.any { it in STANDARD_PASSTHROUGH_ENCODINGS }
        return ResolvedPassthroughPlan(
            mode = mode,
            effectiveEncodings = effective,
            maxChannelCount = probedMaxCh,
            passthroughEnabled = enabled,
            suppressedForBluetooth = false,
            forcedEac3Injected = forcedEac3Injected,
            iec61937OnlyDetected = iecOnly,
            snapshot = snapshot
        )
    }

    fun isActivelyRoutedToBluetooth(snapshot: HalAudioProbeSnapshot): Boolean {
        if (snapshot.routedDeviceTypes.isNotEmpty()) {
            val hasDigital = snapshot.routedDeviceTypes.any { it in DIGITAL_PASSTHROUGH_DEVICE_TYPES }
            val hasBt = snapshot.routedDeviceTypes.any { it in BLUETOOTH_OUTPUT_TYPES }
            return hasBt && !hasDigital
        }
        // On API < 33 without getAudioDevicesForAttributes, only suppress if Bluetooth is connected
        // AND no HDMI/ARC/SPDIF output device is present.
        val hasDigital = snapshot.connectedOutputDeviceTypes.any { it in DIGITAL_PASSTHROUGH_DEVICE_TYPES }
        val hasBt = snapshot.connectedOutputDeviceTypes.any { it in BLUETOOTH_OUTPUT_TYPES }
        return hasBt && !hasDigital
    }

    fun isEncodingSupportedOnApi(encoding: Int, sdkInt: Int): Boolean = when (encoding) {
        ENC_AC3, ENC_E_AC3 -> sdkInt >= 21
        ENC_DTS, ENC_DTS_HD -> sdkInt >= 23
        ENC_DOLBY_TRUEHD -> sdkInt >= 28
        ENC_E_AC3_JOC -> sdkInt >= 29
        else -> true
    }

    fun isCompressedPassthroughEncoding(encoding: Int): Boolean =
        encoding in STANDARD_PASSTHROUGH_ENCODINGS || encoding == ENC_IEC61937

    @OptIn(UnstableApi::class)
    @Suppress("DEPRECATION")
    fun buildAudioCapabilities(plan: ResolvedPassthroughPlan): AudioCapabilities {
        if (!plan.passthroughEnabled) {
            return AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES
        }
        return AudioCapabilities(plan.effectiveEncodings.toIntArray(), plan.maxChannelCount)
    }

    /**
     * Probes the Android Audio HAL using only standard non-privileged APIs.
     * Bypasses Media3's strict UiModeManager.UI_MODE_TYPE_TELEVISION gate and probes
     * 7.1 / 5.1 / 2.0 channel masks so TVs & boxes that reject 2.0 E-AC-3 queries still succeed.
     */
    @OptIn(UnstableApi::class)
    fun probeHalAudioCapabilities(
        context: Context,
        audioAttributes: AudioAttributes
    ): HalAudioProbeSnapshot {
        val sdkInt = Build.VERSION.SDK_INT
        val uiModeMgr = runCatching {
            context.applicationContext.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        }.getOrNull()
        val uiModeIsTv = uiModeMgr?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

        val audioManager = runCatching {
            context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        }.getOrNull()

        val platformAttrs = audioAttributes.audioAttributesV21.audioAttributes

        val routedTypes = if (sdkInt >= Build.VERSION_CODES.TIRAMISU && audioManager != null) {
            probeRoutedDevicesApi33(audioManager, platformAttrs)
        } else {
            emptyList()
        }

        val connectedOutputs = if (audioManager != null) {
            runCatching {
                audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val connectedTypes = connectedOutputs.map { it.type }.distinct()

        // 1. Baseline: what stock Media3 AudioCapabilities sees on this device.
        val media3DefaultEncodings = LinkedHashSet<Int>()
        runCatching {
            val defaultCaps = AudioCapabilities.getCapabilities(context, audioAttributes, null)
            for (enc in STANDARD_PASSTHROUGH_ENCODINGS) {
                if (defaultCaps.supportsEncoding(enc)) {
                    media3DefaultEncodings.add(enc)
                }
            }
        }

        // 2. Modern direct-playback probing (API 33+ AudioManager / API 29-32 AudioTrack).
        val directEncodings = LinkedHashSet<Int>()
        val directMaxChannels = LinkedHashMap<Int, Int>()
        val iec61937OnlyProfiles = LinkedHashSet<Int>()

        if (sdkInt >= Build.VERSION_CODES.TIRAMISU && audioManager != null) {
            probeDirectApi33(
                audioManager = audioManager,
                platformAttrs = platformAttrs,
                outDirectEncodings = directEncodings,
                outMaxChannels = directMaxChannels,
                outIec61937Encodings = iec61937OnlyProfiles
            )
        } else if (sdkInt >= Build.VERSION_CODES.Q) {
            probeDirectApi29(
                platformAttrs = platformAttrs,
                outDirectEncodings = directEncodings,
                outMaxChannels = directMaxChannels
            )
        }

        // 3. HDMI sticky broadcast + AudioDeviceInfo encodings (fallback & cross-check).
        val hdmiEncodings = LinkedHashSet<Int>()
        var hdmiMaxChannels = 0
        runCatching {
            val intent = context.registerReceiver(
                null,
                IntentFilter(AudioManager.ACTION_HDMI_AUDIO_PLUG)
            )
            if (intent != null && intent.getIntExtra(AudioManager.EXTRA_AUDIO_PLUG_STATE, 0) == 1) {
                intent.getIntArrayExtra(AudioManager.EXTRA_ENCODINGS)?.forEach { enc ->
                    if (enc in STANDARD_PASSTHROUGH_ENCODINGS) hdmiEncodings.add(enc)
                }
                hdmiMaxChannels = intent.getIntExtra(AudioManager.EXTRA_MAX_CHANNEL_COUNT, 0)
            }
        }
        for (dev in connectedOutputs) {
            if (dev.type in DIGITAL_PASSTHROUGH_DEVICE_TYPES) {
                runCatching {
                    dev.encodings.forEach { enc ->
                        if (enc in STANDARD_PASSTHROUGH_ENCODINGS) hdmiEncodings.add(enc)
                    }
                    val maxDevCh = dev.channelCounts.maxOrNull() ?: 0
                    if (maxDevCh > hdmiMaxChannels) hdmiMaxChannels = maxDevCh
                }
                if (sdkInt >= Build.VERSION_CODES.S) {
                    collectDeviceProfilesApi31(dev, hdmiEncodings, iec61937OnlyProfiles)
                }
            }
        }

        val snapshot = HalAudioProbeSnapshot(
            sdkInt = sdkInt,
            uiModeIsTv = uiModeIsTv,
            routedDeviceTypes = routedTypes,
            connectedOutputDeviceTypes = connectedTypes,
            media3DefaultEncodings = media3DefaultEncodings,
            directPlaybackEncodings = directEncodings,
            directMaxChannelsByEncoding = directMaxChannels,
            hdmiPlugEncodings = hdmiEncodings,
            hdmiPlugMaxChannelCount = hdmiMaxChannels,
            iec61937EncapsulatedEncodings = iec61937OnlyProfiles
        )
        Log.i(
            LOG_TAG,
            "HAL probe: sdk=$sdkInt uiTv=$uiModeIsTv routed=${routedTypes.map(::deviceTypeName)} " +
                "outputs=${connectedTypes.map(::deviceTypeName)} " +
                "media3Default=${formatEncodingSet(media3DefaultEncodings)} " +
                "direct=${formatEncodingSet(directEncodings)} maxCh=$directMaxChannels " +
                "hdmiPlug=${formatEncodingSet(hdmiEncodings)}(maxCh=$hdmiMaxChannels) " +
                "iec61937Profiles=${formatEncodingSet(iec61937OnlyProfiles)}"
        )
        return snapshot
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun probeRoutedDevicesApi33(
        audioManager: AudioManager,
        platformAttrs: android.media.AudioAttributes
    ): List<Int> = runCatching {
        audioManager.getAudioDevicesForAttributes(platformAttrs).map { it.type }
    }.getOrDefault(emptyList())

    @RequiresApi(Build.VERSION_CODES.S)
    private fun collectDeviceProfilesApi31(
        device: AudioDeviceInfo,
        outEncodings: MutableSet<Int>,
        outIec61937Encodings: MutableSet<Int>
    ) {
        runCatching {
            for (profile in device.audioProfiles) {
                val fmt = profile.format
                if (fmt !in STANDARD_PASSTHROUGH_ENCODINGS) continue
                if (profile.encapsulationType == AudioProfile.AUDIO_ENCAPSULATION_TYPE_IEC61937) {
                    outIec61937Encodings.add(fmt)
                } else {
                    outEncodings.add(fmt)
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun probeDirectApi33(
        audioManager: AudioManager,
        platformAttrs: android.media.AudioAttributes,
        outDirectEncodings: MutableSet<Int>,
        outMaxChannels: MutableMap<Int, Int>,
        outIec61937Encodings: MutableSet<Int>
    ) {
        // First inspect direct profiles reported for these AudioAttributes.
        runCatching {
            val profiles = audioManager.getDirectProfilesForAttributes(platformAttrs)
            for (profile in profiles) {
                val fmt = profile.format
                if (fmt !in STANDARD_PASSTHROUGH_ENCODINGS) continue
                if (profile.encapsulationType == AudioProfile.AUDIO_ENCAPSULATION_TYPE_IEC61937) {
                    outIec61937Encodings.add(fmt)
                } else {
                    outDirectEncodings.add(fmt)
                    val ch = profile.channelMasks.maxOfOrNull { Integer.bitCount(it) } ?: 0
                    val prev = outMaxChannels[fmt] ?: 0
                    if (ch > prev) outMaxChannels[fmt] = ch
                }
            }
        }

        // Cross-check each standard encoding explicitly via getDirectPlaybackSupport across
        // 7.1, 5.1, and 2.0 channel masks at 48 kHz (catches HALs whose profile list omits
        // channelMasks or only validates specific channel counts).
        val channelCandidates = listOf(
            8 to AudioFormat.CHANNEL_OUT_7POINT1_SURROUND,
            6 to AudioFormat.CHANNEL_OUT_5POINT1,
            2 to AudioFormat.CHANNEL_OUT_STEREO
        )
        for (enc in STANDARD_PASSTHROUGH_ENCODINGS) {
            if (!isEncodingSupportedOnApi(enc, Build.VERSION.SDK_INT)) continue
            for ((chCount, chMask) in channelCandidates) {
                val support = runCatching {
                    val fmt = AudioFormat.Builder()
                        .setEncoding(enc)
                        .setSampleRate(48_000)
                        .setChannelMask(chMask)
                        .build()
                    AudioManager.getDirectPlaybackSupport(fmt, platformAttrs)
                }.getOrDefault(AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED)
                if (support == AudioManager.DIRECT_PLAYBACK_BITSTREAM_SUPPORTED ||
                    support == AudioManager.DIRECT_PLAYBACK_OFFLOAD_SUPPORTED ||
                    support == AudioManager.DIRECT_PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED
                ) {
                    outDirectEncodings.add(enc)
                    val prev = outMaxChannels[enc] ?: 0
                    if (chCount > prev) outMaxChannels[enc] = chCount
                    break
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @Suppress("DEPRECATION")
    private fun probeDirectApi29(
        platformAttrs: android.media.AudioAttributes,
        outDirectEncodings: MutableSet<Int>,
        outMaxChannels: MutableMap<Int, Int>
    ) {
        val channelCandidates = listOf(
            8 to AudioFormat.CHANNEL_OUT_7POINT1_SURROUND,
            6 to AudioFormat.CHANNEL_OUT_5POINT1,
            2 to AudioFormat.CHANNEL_OUT_STEREO
        )
        for (enc in STANDARD_PASSTHROUGH_ENCODINGS) {
            if (!isEncodingSupportedOnApi(enc, Build.VERSION.SDK_INT)) continue
            for ((chCount, chMask) in channelCandidates) {
                val ok = runCatching {
                    val fmt = AudioFormat.Builder()
                        .setEncoding(enc)
                        .setSampleRate(48_000)
                        .setChannelMask(chMask)
                        .build()
                    AudioTrack.isDirectPlaybackSupported(fmt, platformAttrs)
                }.getOrDefault(false)
                if (ok) {
                    outDirectEncodings.add(enc)
                    val prev = outMaxChannels[enc] ?: 0
                    if (chCount > prev) outMaxChannels[enc] = chCount
                    break
                }
            }
        }
    }

    fun encodingShortName(encoding: Int): String = when (encoding) {
        ENC_PCM_16BIT -> "PCM 16-bit"
        C.ENCODING_PCM_FLOAT -> "PCM Float"
        C.ENCODING_PCM_24BIT -> "PCM 24-bit"
        C.ENCODING_PCM_32BIT -> "PCM 32-bit"
        ENC_AC3 -> "AC-3"
        ENC_E_AC3 -> "DD+ (E-AC-3)"
        ENC_E_AC3_JOC -> "DD+ Atmos (E-AC-3 JOC)"
        ENC_DTS -> "DTS"
        ENC_DTS_HD -> "DTS-HD"
        ENC_DOLBY_TRUEHD -> "TrueHD"
        ENC_IEC61937 -> "IEC61937"
        else -> "ENC#$encoding"
    }

    fun formatEncodingSet(encodings: Set<Int>): String {
        val compressed = encodings.filter { it in STANDARD_PASSTHROUGH_ENCODINGS || it == ENC_IEC61937 }
        if (compressed.isEmpty()) return "仅 PCM"
        return compressed.sorted().joinToString(" / ") { encodingShortName(it) }
    }

    fun deviceTypeName(type: Int): String = when (type) {
        DEV_TYPE_HDMI_EARC -> "HDMI eARC"
        DEV_TYPE_HDMI_ARC -> "HDMI ARC"
        DEV_TYPE_HDMI -> "HDMI"
        DEV_TYPE_LINE_DIGITAL -> "光纤/同轴 SPDIF"
        DEV_TYPE_BUILTIN_SPEAKER -> "内置扬声器"
        DEV_TYPE_BLUETOOTH_A2DP -> "蓝牙 A2DP"
        DEV_TYPE_BLUETOOTH_SCO -> "蓝牙 SCO"
        DEV_TYPE_BLE_HEADSET -> "LE Audio 耳机"
        DEV_TYPE_BLE_SPEAKER -> "LE Audio 音箱"
        DEV_TYPE_BLE_BROADCAST -> "LE Audio 广播"
        DEV_TYPE_USB_HEADSET, DEV_TYPE_USB_DEVICE -> "USB 音频"
        DEV_TYPE_WIRED_HEADSET, DEV_TYPE_WIRED_HEADPHONES -> "有线耳机"
        else -> "设备#$type"
    }

    fun formatChannelConfigLabel(channelConfig: Int): String {
        val chCount = Integer.bitCount(channelConfig and 0x3FFFFFFC)
        return when (chCount) {
            1 -> "1.0"
            2 -> "2.0"
            4 -> "4.0"
            6 -> "5.1"
            8 -> "7.1"
            else -> if (chCount > 0) "${chCount} 声道" else ""
        }
    }

    /**
     * Formats the real active AudioTrack output path for the in-player "媒体信息 → 解码" panel.
     */
    @OptIn(UnstableApi::class)
    fun formatActiveAudioPath(
        trackConfig: AudioSink.AudioTrackConfig?,
        speedBypassedForNon1x: Boolean,
        fallbackReason: String?
    ): String? {
        if (trackConfig == null) return null
        val isPassthrough = isCompressedPassthroughEncoding(trackConfig.encoding)
        val encLabel = encodingShortName(trackConfig.encoding)
        val chLabel = formatChannelConfigLabel(trackConfig.channelConfig)
        val rateLabel = if (trackConfig.sampleRate > 0) {
            val khz = trackConfig.sampleRate / 1000.0
            if (trackConfig.sampleRate % 1000 == 0) "${trackConfig.sampleRate / 1000} kHz"
            else "%.1f kHz".format(khz)
        } else ""
        val detail = listOf(encLabel, chLabel, rateLabel).filter { it.isNotBlank() }.joinToString(" · ")
        return when {
            isPassthrough -> "源码直通 · $detail"
            !fallbackReason.isNullOrBlank() -> "软解 PCM（直通失败已回退）· $detail"
            speedBypassedForNon1x -> "软解 PCM（倍速自动切换）· $detail"
            else -> "软解 PCM · $detail"
        }
    }

    /**
     * Formats concise passthrough capability diagnostics for the in-player "媒体信息 → 解码" panel.
     */
    fun formatPassthroughProbeSummary(
        plan: ResolvedPassthroughPlan,
        fallbackReason: String? = null
    ): String {
        val modeLabel = AudioPassthroughMode.displayLabel(plan.mode)
        if (plan.mode == AudioPassthroughMode.OFF) {
            return "$modeLabel（已关闭直通）"
        }
        val parts = ArrayList<String>(4)
        parts.add(modeLabel)
        val routed = plan.snapshot.routedDeviceTypes.ifEmpty { plan.snapshot.connectedOutputDeviceTypes }
            .distinct()
            .take(3)
            .joinToString("/") { deviceTypeName(it) }
        if (routed.isNotBlank()) parts.add(routed)
        if (plan.suppressedForBluetooth) {
            parts.add("当前蓝牙路由已暂停直通")
        } else {
            val effStr = formatEncodingSet(plan.effectiveEncodings)
            parts.add(if (plan.forcedEac3Injected) "兼容尝试：$effStr" else "HAL 支持：$effStr")
        }
        if (plan.iec61937OnlyDetected) {
            parts.add("HAL 仅上报 IEC61937 封装")
        }
        if (!fallbackReason.isNullOrBlank()) {
            parts.add("已回退：$fallbackReason")
        }
        return parts.joinToString(" · ")
    }
}
