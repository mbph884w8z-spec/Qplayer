package com.quarkbox.app

import com.quarkbox.app.data.MediaInfoStreamModeHelper
import com.quarkbox.app.data.QuarkClient
import com.quarkbox.app.data.QuarkOriginalMode
import com.quarkbox.app.data.QuarkStreamSelector
import com.quarkbox.app.data.VideoVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuarkStreamSelectorTest {

    private val origVariant = VideoVariant(
        resolution = "original",
        url = "https://dl.quark.cn/raw.mkv",
        format = "direct",
        userAgent = QuarkClient.PC_CLIENT_UA,
        isTranscode = false
    )
    private val v4k = VideoVariant(
        resolution = "4k",
        url = "https://play.quark.cn/4k.m3u8",
        userAgent = QuarkClient.WEB_UA,
        isTranscode = true
    )
    private val v2k = VideoVariant(
        resolution = "2k",
        url = "https://play.quark.cn/2k.m3u8",
        userAgent = QuarkClient.WEB_UA,
        isTranscode = true
    )
    private val allWithOrig = listOf(origVariant, v4k, v2k)
    private val transcodeOnly = listOf(v4k, v2k)

    @Test
    fun quarkOriginalMode_defaultsAndLegacyMigrationFallToPrefer() {
        assertEquals(QuarkOriginalMode.PREFER, QuarkOriginalMode.DEFAULT)
        assertEquals(QuarkOriginalMode.PREFER, QuarkOriginalMode.migrateFromLegacy(null))
        assertEquals(QuarkOriginalMode.PREFER, QuarkOriginalMode.migrateFromLegacy(""))
        assertEquals(QuarkOriginalMode.PREFER, QuarkOriginalMode.migrateFromLegacy("invalid"))
        assertEquals(QuarkOriginalMode.OFF, QuarkOriginalMode.migrateFromLegacy("off"))
        assertEquals(QuarkOriginalMode.ONLY, QuarkOriginalMode.migrateFromLegacy("only"))
    }

    @Test
    fun preferMode_decoupledFromPreferredResolution_picksOriginalEvenWhen4kConfigured() {
        val res = QuarkStreamSelector.selectVariant(
            variants = allWithOrig,
            preferredResolution = "4k",
            quarkOriginalMode = QuarkOriginalMode.PREFER
        )
        assertEquals(origVariant, res.selected)
        assertFalse(res.degradedFromOriginal)
        assertFalse(res.originalRequiredButMissing)
        assertEquals(QuarkClient.PC_CLIENT_UA, res.selected?.userAgent)
    }

    @Test
    fun preferMode_whenOriginalMissing_visiblyDegradesToPreferredTranscode() {
        val res = QuarkStreamSelector.selectVariant(
            variants = transcodeOnly,
            preferredResolution = "2k",
            quarkOriginalMode = QuarkOriginalMode.PREFER
        )
        assertEquals(v2k, res.selected)
        assertTrue(res.degradedFromOriginal)
        assertFalse(res.originalRequiredButMissing)
    }

    @Test
    fun onlyMode_picksOriginalWhenPresent_andRefusesAutoDowngradeWhenMissing() {
        val ok = QuarkStreamSelector.selectVariant(
            variants = allWithOrig,
            preferredResolution = "2k",
            quarkOriginalMode = QuarkOriginalMode.ONLY
        )
        assertEquals(origVariant, ok.selected)
        assertFalse(ok.degradedFromOriginal)
        assertFalse(ok.originalRequiredButMissing)

        val missing = QuarkStreamSelector.selectVariant(
            variants = transcodeOnly,
            preferredResolution = "4k",
            quarkOriginalMode = QuarkOriginalMode.ONLY
        )
        assertNull(missing.selected)
        assertFalse(missing.degradedFromOriginal)
        assertTrue(missing.originalRequiredButMissing)
    }

    @Test
    fun offMode_autoDoesNotSecretlyPrioritizeOriginal() {
        val res = QuarkStreamSelector.selectVariant(
            variants = allWithOrig,
            preferredResolution = "auto",
            quarkOriginalMode = QuarkOriginalMode.OFF
        )
        assertEquals(v4k, res.selected)
        assertFalse(res.degradedFromOriginal)
        assertTrue(res.selected!!.isTranscode)

        val resOrigPref = QuarkStreamSelector.selectVariant(
            variants = transcodeOnly,
            preferredResolution = "original",
            quarkOriginalMode = QuarkOriginalMode.OFF
        )
        assertEquals(v4k, resOrigPref.selected)
        assertTrue(resOrigPref.degradedFromOriginal)
    }

    @Test
    fun manualOverride_allowsExplicitTranscodeEvenInOnlyMode() {
        val res = QuarkStreamSelector.selectVariant(
            variants = allWithOrig,
            preferredResolution = "auto",
            quarkOriginalMode = QuarkOriginalMode.ONLY,
            explicitManualResolution = "4k"
        )
        assertNotNull(res.selected)
        assertEquals(v4k, res.selected)
        assertFalse(res.degradedFromOriginal)
        assertFalse(res.originalRequiredButMissing)
    }

    @Test
    fun mediaInfoStreamMode_onlyQuarkOriginalShowsYuanhuaZhilian() {
        assertEquals(
            "原画直链",
            MediaInfoStreamModeHelper.formatPlaybackModeLabel("quark", origVariant, degradedFromOriginal = false)
        )
        assertEquals(
            "转码流（已从原画降级 · 4K 超高清）",
            MediaInfoStreamModeHelper.formatPlaybackModeLabel("quark", v4k, degradedFromOriginal = true)
        )
        assertEquals(
            "Emby 直连",
            MediaInfoStreamModeHelper.formatPlaybackModeLabel("emby:srv1", origVariant, degradedFromOriginal = false)
        )
        assertEquals(
            "Emby 转码（4K 超高清）",
            MediaInfoStreamModeHelper.formatPlaybackModeLabel("emby:srv1", v4k, degradedFromOriginal = true)
        )
        assertEquals(
            "SMB 局域网直连",
            MediaInfoStreamModeHelper.formatPlaybackModeLabel("smb:nas1", origVariant, degradedFromOriginal = false)
        )
        assertEquals(
            "WebDAV 直连",
            MediaInfoStreamModeHelper.formatPlaybackModeLabel("webdav:dav1", origVariant, degradedFromOriginal = false)
        )
        assertEquals(
            "本地文件",
            MediaInfoStreamModeHelper.formatPlaybackModeLabel("local", origVariant, degradedFromOriginal = false)
        )
    }
}
