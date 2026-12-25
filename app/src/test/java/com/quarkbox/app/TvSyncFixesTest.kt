package com.quarkbox.app

import com.quarkbox.app.data.AudioTrackLabelHelper
import com.quarkbox.app.data.MetadataService
import com.quarkbox.app.data.PlayerPrefs
import com.quarkbox.app.ui.components.ClearLogoPixelHelper
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvSyncFixesTest {

    // ==================== PlayerPrefs ====================

    @Test
    fun playerPrefs_defaultsAndRoundTrip() {
        val def = PlayerPrefs.fromJson(JSONObject())
        assertEquals(26f, def.subtitleSizeSp, 0.01f)
        assertEquals(PlayerPrefs.SUBTITLE_COLOR_ORIGINAL, def.subtitleColor)
        assertEquals("sans", def.subtitleFont)

        val custom = PlayerPrefs(
            subtitleSizeSp = 34f,
            subtitleColor = "yellow",
            subtitleFont = "serif"
        )
        val restored = PlayerPrefs.fromJson(custom.toJson())
        assertEquals(34f, restored.subtitleSizeSp, 0.01f)
        assertEquals("yellow", restored.subtitleColor)
        assertEquals("serif", restored.subtitleFont)
    }

    @Test
    fun playerPrefs_clampsSizeAndFallsBackInvalidValues() {
        val json = JSONObject().apply {
            put("subtitleSizeSp", 99.0)
            put("subtitleColor", "neon_pink")
            put("subtitleFont", "comic_sans")
        }
        val restored = PlayerPrefs.fromJson(json)
        assertEquals(PlayerPrefs.MAX_SUBTITLE_SIZE_SP, restored.subtitleSizeSp, 0.01f)
        assertEquals(PlayerPrefs.SUBTITLE_COLOR_ORIGINAL, restored.subtitleColor)
        assertEquals("sans", restored.subtitleFont)

        val tooSmall = JSONObject().apply { put("subtitleSizeSp", 8.0) }
        assertEquals(PlayerPrefs.MIN_SUBTITLE_SIZE_SP, PlayerPrefs.fromJson(tooSmall).subtitleSizeSp, 0.01f)
    }

    // ==================== AudioTrackLabelHelper ====================

    @Test
    fun audioTrackHelper_distinguishesChannelsAndCodecsFromMime() {
        val dtsHd71 = AudioTrackLabelHelper.formatTrackLabel(
            AudioTrackLabelHelper.AudioTrackMeta(
                label = null,
                language = "en",
                codecs = null,
                sampleMimeType = "audio/vnd.dts.hd",
                channelCount = 8
            ),
            fallbackIndex = 0
        )
        assertEquals("英语 · DTS-HD · 7.1", dtsHd71)

        val trueHd51 = AudioTrackLabelHelper.formatTrackLabel(
            AudioTrackLabelHelper.AudioTrackMeta(
                label = "国语配音",
                language = "cmn",
                codecs = null,
                sampleMimeType = "audio/true-hd",
                channelCount = 6
            ),
            fallbackIndex = 1
        )
        assertEquals("国语 · 国语配音 · TrueHD · 5.1", trueHd51)

        val undAac = AudioTrackLabelHelper.formatTrackLabel(
            AudioTrackLabelHelper.AudioTrackMeta(
                label = null,
                language = "und",
                codecs = "mp4a.40.2",
                sampleMimeType = "audio/mp4a-latm",
                channelCount = 2
            ),
            fallbackIndex = 2
        )
        assertEquals("AAC · 2.0", undAac)

        val yueAtmos = AudioTrackLabelHelper.formatTrackLabel(
            AudioTrackLabelHelper.AudioTrackMeta(
                label = null,
                language = "yue",
                codecs = null,
                sampleMimeType = "audio/eac3-joc",
                channelCount = 6
            ),
            fallbackIndex = 3
        )
        assertEquals("粤语 · DD+ Atmos · 5.1", yueAtmos)
    }

    @Test
    fun audioTrackHelper_disambiguatesDuplicateLabels() {
        val out = AudioTrackLabelHelper.disambiguateLabels(
            listOf("中文 · DTS · 5.1", "中文 · DTS · 5.1", "英语 · AC-3 · 5.1")
        )
        assertEquals(
            listOf("中文 · DTS · 5.1 · 轨 1", "中文 · DTS · 5.1 · 轨 2", "英语 · AC-3 · 5.1"),
            out
        )
    }

    // ==================== MetadataService Poster & Logo Ranking ====================

    @Test
    fun selectBestPosterPath_strictZhCnFirst_thenOtherZh_thenEnTextless() {
        assertEquals("tmdb_v3_", MetadataService.POSTER_FILE_PREFIX)

        val postersWithZeroVoteZhCn = JSONArray().apply {
            put(JSONObject().apply {
                put("file_path", "/en_high.jpg"); put("iso_639_1", "en"); put("iso_3166_1", "US")
                put("aspect_ratio", 0.667); put("width", 1200); put("vote_average", 9.5); put("vote_count", 50)
            })
            put(JSONObject().apply {
                put("file_path", "/zh_tw_good.jpg"); put("iso_639_1", "zh"); put("iso_3166_1", "TW")
                put("aspect_ratio", 0.667); put("width", 1000); put("vote_average", 8.0); put("vote_count", 10)
            })
            put(JSONObject().apply {
                put("file_path", "/zh_cn_zero_vote.jpg"); put("iso_639_1", "zh"); put("iso_3166_1", "CN")
                put("aspect_ratio", 0.667); put("width", 800); put("vote_average", 0.0); put("vote_count", 0)
            })
            put(JSONObject().apply {
                put("file_path", "/tiny_bad.jpg"); put("iso_639_1", "zh"); put("iso_3166_1", "CN")
                put("aspect_ratio", 0.667); put("width", 200); put("vote_average", 10.0); put("vote_count", 50)
            })
        }
        assertEquals("/zh_cn_zero_vote.jpg", MetadataService.selectBestPosterPath(postersWithZeroVoteZhCn, "/fallback.jpg"))

        val postersWithOnlyTwAndEn = JSONArray().apply {
            put(JSONObject().apply {
                put("file_path", "/en_high.jpg"); put("iso_639_1", "en"); put("iso_3166_1", "US")
                put("aspect_ratio", 0.667); put("width", 1200); put("vote_average", 9.5); put("vote_count", 50)
            })
            put(JSONObject().apply {
                put("file_path", "/zh_tw_low.jpg"); put("iso_639_1", "zh"); put("iso_3166_1", "TW")
                put("aspect_ratio", 0.667); put("width", 600); put("vote_average", 0.0); put("vote_count", 0)
            })
        }
        assertEquals("/zh_tw_low.jpg", MetadataService.selectBestPosterPath(postersWithOnlyTwAndEn, "/fallback.jpg"))

        val postersWithoutValidZh = JSONArray().apply {
            put(JSONObject().apply {
                put("file_path", "/tiny_zh.jpg"); put("iso_639_1", "zh"); put("iso_3166_1", "CN")
                put("aspect_ratio", 0.667); put("width", 200); put("vote_average", 10.0); put("vote_count", 50)
            })
            put(JSONObject().apply {
                put("file_path", "/bad_ratio_zh.jpg"); put("iso_639_1", "zh"); put("iso_3166_1", "CN")
                put("aspect_ratio", 1.778); put("width", 1280); put("vote_average", 9.0); put("vote_count", 20)
            })
            put(JSONObject().apply {
                put("file_path", "/textless_best.jpg"); put("iso_639_1", JSONObject.NULL); put("iso_3166_1", "")
                put("aspect_ratio", 0.667); put("width", 1200); put("vote_average", 8.8); put("vote_count", 15)
            })
        }
        assertEquals("/textless_best.jpg", MetadataService.selectBestPosterPath(postersWithoutValidZh, "/fallback.jpg"))
    }

    @Test
    fun sortLogoCandidates_prefersPngOverJpg() {
        val logos = JSONArray().apply {
            put(JSONObject().apply {
                put("file_path", "/black_bg.jpg"); put("iso_639_1", "zh"); put("iso_3166_1", "CN")
                put("vote_average", 9.0); put("vote_count", 10)
            })
            put(JSONObject().apply {
                put("file_path", "/clear_en.png"); put("iso_639_1", "en"); put("iso_3166_1", "US")
                put("vote_average", 6.0); put("vote_count", 2)
            })
            put(JSONObject().apply {
                put("file_path", "/clear_zh.png"); put("iso_639_1", "zh"); put("iso_3166_1", "CN")
                put("vote_average", 5.5); put("vote_count", 3)
            })
        }
        val sorted = MetadataService.sortLogoCandidates(logos)
        assertEquals("/clear_zh.png", sorted[0].path)
        assertEquals("/clear_en.png", sorted[1].path)
        assertEquals("/black_bg.jpg", sorted[2].path)
    }

    // ==================== ClearLogoPixelHelper ====================

    @Test
    fun clearLogoHelper_keysOutOpaqueBlackBackgroundAndPreservesBrightGlyph() {
        val w = 20
        val h = 20
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        val px = IntArray(w * h) { black }
        // 在中心画一个白色空心方框（模拟中文笔画包围内部纯黑孔洞）
        for (y in 5..14) {
            for (x in 5..14) {
                val isBorder = (y in 5..7 || y in 12..14 || x in 5..7 || x in 12..14)
                if (isBorder) px[y * w + x] = white
            }
        }
        assertEquals(
            ClearLogoPixelHelper.LogoBackgroundKind.KEYABLE_BLACK_BG,
            ClearLogoPixelHelper.classifyBackground(px, w, h)
        )
        val processed = ClearLogoPixelHelper.processLogoPixels(px, w, h, trimMargins = true)
        assertNotNull(processed)
        processed!!
        assertTrue(processed.keyedFromBlackBg)
        assertTrue(processed.hasTransparency)
        // 裁剪后应正好贴合白色方框 10×10
        assertEquals(10, processed.width)
        assertEquals(10, processed.height)
        // 中心内部黑洞应已被抠成透明
        val centerAlpha = (processed.pixels[5 * processed.width + 5] ushr 24) and 0xFF
        assertEquals(0, centerAlpha)
        // 白色笔画应保持不透明
        val strokeAlpha = (processed.pixels[0] ushr 24) and 0xFF
        assertEquals(255, strokeAlpha)
        // 平均亮度应接近白色而非被黑底拉低
        assertTrue("Expected bright meanLuma > 200, got ${processed.meanLuma}", processed.meanLuma > 200f)
    }

    @Test
    fun clearLogoHelper_rejectsOpaqueColoredRectangle() {
        val w = 16
        val h = 16
        val red = 0xFFCC2222.toInt()
        val px = IntArray(w * h) { red }
        assertEquals(
            ClearLogoPixelHelper.LogoBackgroundKind.UNKEYABLE_OPAQUE,
            ClearLogoPixelHelper.classifyBackground(px, w, h)
        )
        assertNull(ClearLogoPixelHelper.processLogoPixels(px, w, h, trimMargins = false))
    }

    @Test
    fun clearLogoHelper_recognizesNativeTransparentLogo() {
        val w = 16
        val h = 16
        val px = IntArray(w * h) { 0 }
        for (y in 4..11) for (x in 4..11) px[y * w + x] = 0xFF111111.toInt()
        assertEquals(
            ClearLogoPixelHelper.LogoBackgroundKind.NATIVE_TRANSPARENT,
            ClearLogoPixelHelper.classifyBackground(px, w, h)
        )
        val processed = ClearLogoPixelHelper.processLogoPixels(px, w, h, trimMargins = false)
        assertNotNull(processed)
        assertTrue(!processed!!.keyedFromBlackBg)
        assertTrue(processed.hasTransparency)
    }
}
