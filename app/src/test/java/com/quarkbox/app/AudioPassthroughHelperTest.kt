package com.quarkbox.app

import com.quarkbox.app.data.PlayerPrefs
import com.quarkbox.app.player.AudioPassthroughHelper
import com.quarkbox.app.player.AudioPassthroughMode
import com.quarkbox.app.player.HalAudioProbeSnapshot
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPassthroughHelperTest {

    @Test
    fun autoMode_nonTvUiMode_usesMultiChannelDirectPlaybackProbing() {
        // Simulates a TV box / projector where UiModeManager is NORMAL (so stock Media3 skips
        // Api29/Api33 probing and sees empty media3DefaultEncodings), while HAL direct probing
        // confirms AC-3, E-AC-3, E-AC-3 JOC, DTS, DTS-HD, and TrueHD.
        val snap = HalAudioProbeSnapshot(
            sdkInt = 34,
            uiModeIsTv = false,
            routedDeviceTypes = listOf(AudioPassthroughHelper.DEV_TYPE_HDMI_EARC),
            connectedOutputDeviceTypes = listOf(AudioPassthroughHelper.DEV_TYPE_HDMI_EARC),
            media3DefaultEncodings = emptySet(),
            directPlaybackEncodings = setOf(
                AudioPassthroughHelper.ENC_AC3,
                AudioPassthroughHelper.ENC_E_AC3,
                AudioPassthroughHelper.ENC_E_AC3_JOC,
                AudioPassthroughHelper.ENC_DTS,
                AudioPassthroughHelper.ENC_DTS_HD,
                AudioPassthroughHelper.ENC_DOLBY_TRUEHD
            ),
            directMaxChannelsByEncoding = mapOf(
                AudioPassthroughHelper.ENC_E_AC3 to 6,
                AudioPassthroughHelper.ENC_E_AC3_JOC to 8,
                AudioPassthroughHelper.ENC_DOLBY_TRUEHD to 8
            )
        )

        val plan = AudioPassthroughHelper.resolvePassthroughPlan(snap, AudioPassthroughMode.AUTO)

        assertTrue(plan.passthroughEnabled)
        assertFalse(plan.forcedEac3Injected)
        assertFalse(plan.suppressedForBluetooth)
        assertEquals(8, plan.maxChannelCount)
        assertTrue(AudioPassthroughHelper.ENC_AC3 in plan.effectiveEncodings)
        assertTrue(AudioPassthroughHelper.ENC_E_AC3 in plan.effectiveEncodings)
        assertTrue(AudioPassthroughHelper.ENC_E_AC3_JOC in plan.effectiveEncodings)
        assertTrue(AudioPassthroughHelper.ENC_DTS in plan.effectiveEncodings)
        assertTrue(AudioPassthroughHelper.ENC_DTS_HD in plan.effectiveEncodings)
        assertTrue(AudioPassthroughHelper.ENC_DOLBY_TRUEHD in plan.effectiveEncodings)
    }

    @Test
    fun autoMode_omitsJocWhenOnlyEac3Confirmed_preservingMedia3Downgrade() {
        // CRITICAL regression guard: if HAL supports ENCODING_E_AC3 (6) but NOT ENCODING_E_AC3_JOC (18),
        // we MUST NOT include 18 in effectiveEncodings so Media3 downgrades audio/eac3-joc -> 6.
        val snap = HalAudioProbeSnapshot(
            sdkInt = 31,
            uiModeIsTv = true,
            connectedOutputDeviceTypes = listOf(AudioPassthroughHelper.DEV_TYPE_HDMI_ARC),
            media3DefaultEncodings = setOf(AudioPassthroughHelper.ENC_AC3, AudioPassthroughHelper.ENC_E_AC3),
            directPlaybackEncodings = setOf(AudioPassthroughHelper.ENC_AC3, AudioPassthroughHelper.ENC_E_AC3),
            hdmiPlugEncodings = setOf(
                AudioPassthroughHelper.ENC_AC3,
                AudioPassthroughHelper.ENC_E_AC3,
                AudioPassthroughHelper.ENC_E_AC3_JOC
            ),
            hdmiPlugMaxChannelCount = 6
        )

        val plan = AudioPassthroughHelper.resolvePassthroughPlan(snap, AudioPassthroughMode.AUTO)

        assertTrue(plan.passthroughEnabled)
        assertTrue(AudioPassthroughHelper.ENC_E_AC3 in plan.effectiveEncodings)
        assertFalse(
            "JOC (18) must not be enabled when API>=29 direct playback did not confirm it",
            AudioPassthroughHelper.ENC_E_AC3_JOC in plan.effectiveEncodings
        )
    }

    @Test
    fun autoMode_unsupportedHal_staysPcmOnly() {
        val snap = HalAudioProbeSnapshot(
            sdkInt = 30,
            uiModeIsTv = true,
            connectedOutputDeviceTypes = listOf(AudioPassthroughHelper.DEV_TYPE_BUILTIN_SPEAKER),
            media3DefaultEncodings = emptySet(),
            directPlaybackEncodings = emptySet(),
            hdmiPlugEncodings = emptySet()
        )

        val plan = AudioPassthroughHelper.resolvePassthroughPlan(snap, AudioPassthroughMode.AUTO)

        assertFalse(plan.passthroughEnabled)
        assertEquals(setOf(AudioPassthroughHelper.ENC_PCM_16BIT), plan.effectiveEncodings)
    }

    @Test
    fun autoMode_bluetoothRoutedWithoutDirectSupport_suppressesPassthrough() {
        val snap = HalAudioProbeSnapshot(
            sdkInt = 33,
            uiModeIsTv = true,
            routedDeviceTypes = listOf(AudioPassthroughHelper.DEV_TYPE_BLUETOOTH_A2DP),
            connectedOutputDeviceTypes = listOf(
                AudioPassthroughHelper.DEV_TYPE_HDMI,
                AudioPassthroughHelper.DEV_TYPE_BLUETOOTH_A2DP
            ),
            hdmiPlugEncodings = setOf(AudioPassthroughHelper.ENC_E_AC3)
        )

        val plan = AudioPassthroughHelper.resolvePassthroughPlan(snap, AudioPassthroughMode.AUTO)

        assertFalse(plan.passthroughEnabled)
        assertTrue(plan.suppressedForBluetooth)
        assertEquals(setOf(AudioPassthroughHelper.ENC_PCM_16BIT), plan.effectiveEncodings)
    }

    @Test
    fun forceEac3Mode_injectsEac3WithoutBlindlyInjectingJoc() {
        val snap = HalAudioProbeSnapshot(
            sdkInt = 30,
            uiModeIsTv = true,
            connectedOutputDeviceTypes = listOf(AudioPassthroughHelper.DEV_TYPE_HDMI),
            media3DefaultEncodings = emptySet(),
            directPlaybackEncodings = emptySet(),
            hdmiPlugEncodings = emptySet()
        )

        val plan = AudioPassthroughHelper.resolvePassthroughPlan(snap, AudioPassthroughMode.FORCE_EAC3)

        assertTrue(plan.passthroughEnabled)
        assertTrue(plan.forcedEac3Injected)
        assertTrue(AudioPassthroughHelper.ENC_E_AC3 in plan.effectiveEncodings)
        assertFalse(AudioPassthroughHelper.ENC_E_AC3_JOC in plan.effectiveEncodings)
        assertEquals(8, plan.maxChannelCount)
    }

    @Test
    fun offMode_alwaysForcesPcmOnlyEvenWhenHalSupportsSurround() {
        val snap = HalAudioProbeSnapshot(
            sdkInt = 34,
            uiModeIsTv = true,
            routedDeviceTypes = listOf(AudioPassthroughHelper.DEV_TYPE_HDMI_EARC),
            media3DefaultEncodings = setOf(
                AudioPassthroughHelper.ENC_E_AC3,
                AudioPassthroughHelper.ENC_E_AC3_JOC
            ),
            directPlaybackEncodings = setOf(
                AudioPassthroughHelper.ENC_E_AC3,
                AudioPassthroughHelper.ENC_E_AC3_JOC
            )
        )

        val plan = AudioPassthroughHelper.resolvePassthroughPlan(snap, AudioPassthroughMode.OFF)

        assertFalse(plan.passthroughEnabled)
        assertEquals(setOf(AudioPassthroughHelper.ENC_PCM_16BIT), plan.effectiveEncodings)
        assertTrue(
            AudioPassthroughHelper.formatPassthroughProbeSummary(plan).contains("已关闭直通")
        )
    }

    @Test
    fun iec61937OnlyProfiles_flaggedInDiagnosticsWithoutFalseStandardEnable() {
        val snap = HalAudioProbeSnapshot(
            sdkInt = 34,
            uiModeIsTv = true,
            routedDeviceTypes = listOf(AudioPassthroughHelper.DEV_TYPE_HDMI_ARC),
            media3DefaultEncodings = emptySet(),
            directPlaybackEncodings = emptySet(),
            iec61937EncapsulatedEncodings = setOf(AudioPassthroughHelper.ENC_E_AC3)
        )

        val plan = AudioPassthroughHelper.resolvePassthroughPlan(snap, AudioPassthroughMode.AUTO)

        assertFalse(plan.passthroughEnabled)
        assertTrue(plan.iec61937OnlyDetected)
        val summary = AudioPassthroughHelper.formatPassthroughProbeSummary(plan)
        assertTrue(summary.contains("IEC61937"))
    }

    @Test
    fun playerPrefs_audioPassthroughMode_roundTripsAndNormalizesLegacy() {
        val legacy = PlayerPrefs.fromJson(JSONObject("{}"))
        assertEquals(PlayerPrefs.AUDIO_PASSTHROUGH_AUTO, legacy.audioPassthroughMode)

        val invalid = PlayerPrefs.fromJson(JSONObject("""{"audioPassthroughMode":"bogus"}"""))
        assertEquals(PlayerPrefs.AUDIO_PASSTHROUGH_AUTO, invalid.audioPassthroughMode)

        val force = PlayerPrefs(audioPassthroughMode = PlayerPrefs.AUDIO_PASSTHROUGH_FORCE_EAC3)
        val parsedForce = PlayerPrefs.fromJson(force.toJson())
        assertEquals(PlayerPrefs.AUDIO_PASSTHROUGH_FORCE_EAC3, parsedForce.audioPassthroughMode)

        val off = PlayerPrefs(audioPassthroughMode = PlayerPrefs.AUDIO_PASSTHROUGH_OFF)
        val parsedOff = PlayerPrefs.fromJson(off.toJson())
        assertEquals(PlayerPrefs.AUDIO_PASSTHROUGH_OFF, parsedOff.audioPassthroughMode)
    }

    @Test
    fun encodingAndChannelLabelFormatting_matchesExpectedHumanNames() {
        assertEquals("DD+ (E-AC-3)", AudioPassthroughHelper.encodingShortName(AudioPassthroughHelper.ENC_E_AC3))
        assertEquals("DD+ Atmos (E-AC-3 JOC)", AudioPassthroughHelper.encodingShortName(AudioPassthroughHelper.ENC_E_AC3_JOC))
        assertEquals("5.1", AudioPassthroughHelper.formatChannelConfigLabel(0xFC))
        assertEquals("7.1", AudioPassthroughHelper.formatChannelConfigLabel(0x18FC))
        assertEquals("2.0", AudioPassthroughHelper.formatChannelConfigLabel(0xC))
    }

    @Test
    fun softwareDecoderDetection_identifiesFfmpegAudioDecoders() {
        assertTrue(com.quarkbox.app.player.PlaybackDiagnosticLog.isSoftwareDecoderName("ffmpegLavc60.3.100-eac3"))
        assertTrue(com.quarkbox.app.player.PlaybackDiagnosticLog.isSoftwareDecoderName("ffmpegLavc60.3.100-truehd"))
        assertFalse(com.quarkbox.app.player.PlaybackDiagnosticLog.isSoftwareDecoderName("OMX.amlogic.hevc.decoder.awesome"))
    }
}
