package com.quarkbox.app

import com.quarkbox.app.data.PlayerPrefs
import com.quarkbox.app.data.SubtitleCue
import com.quarkbox.app.data.SubtitleDecoder
import com.quarkbox.app.player.BilingualSubtitleHelper
import com.quarkbox.app.player.SubtitleLineInput
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Round3BilingualSubtitleTest {

    @Test
    fun playerPrefs_bilingualFields_defaultsAndRoundTrip() {
        val defaults = PlayerPrefs()
        assertFalse(defaults.bilingualEnZh)
        assertEquals(26f, defaults.subtitleSizeSp, 0.001f)
        assertEquals(PlayerPrefs.SUBTITLE_COLOR_ORIGINAL, defaults.subtitleColor)
        assertEquals(PlayerPrefs.SUBTITLE_COLOR_ORIGINAL, defaults.bilingualZhColor)
        assertEquals(PlayerPrefs.SUBTITLE_COLOR_ORIGINAL, defaults.bilingualEnColor)

        val customized = defaults.copy(
            bilingualEnZh = true,
            subtitleColor = "yellow",
            bilingualZhColor = "yellow",
            bilingualEnColor = "white"
        )
        val json = customized.toJson()
        assertTrue(json.getBoolean("bilingualEnZh"))
        assertEquals("yellow", json.getString("bilingualZhColor"))
        assertEquals("white", json.getString("bilingualEnColor"))
        val parsed = PlayerPrefs.fromJson(json)
        assertTrue(parsed.bilingualEnZh)
        assertEquals("yellow", parsed.subtitleColor)
        assertEquals("yellow", parsed.bilingualZhColor)
        assertEquals("white", parsed.bilingualEnColor)

        // Legacy JSON missing new bilingual fields preserves old subtitleColor and defaults new fields cleanly
        val legacyJson = JSONObject().apply {
            put("subtitleSizeSp", 26.0)
            put("subtitleColor", "cyan")
        }
        val fromLegacy = PlayerPrefs.fromJson(legacyJson)
        assertFalse(fromLegacy.bilingualEnZh)
        assertEquals("cyan", fromLegacy.subtitleColor)
        assertEquals(PlayerPrefs.SUBTITLE_COLOR_ORIGINAL, fromLegacy.bilingualZhColor)
        assertEquals(PlayerPrefs.SUBTITLE_COLOR_ORIGINAL, fromLegacy.bilingualEnColor)
    }

    @Test
    fun subtitleDecoder_isAssFormat_detectsExtensionAndContent() {
        val assContent = """
            [Script Info]
            Title: Demo
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:04.00,Default,,0,0,0,,你好\NHello
        """.trimIndent()
        val srtContent = """
            1
            00:00:01,000 --> 00:00:04,000
            你好
            Hello
        """.trimIndent()

        assertTrue(SubtitleDecoder.isAssFormat(srtContent, "ass"))
        assertTrue(SubtitleDecoder.isAssFormat(srtContent, ".SSA"))
        assertTrue(SubtitleDecoder.isAssFormat(assContent, "txt"))
        assertFalse(SubtitleDecoder.isAssFormat(srtContent, "srt"))
        assertFalse(SubtitleDecoder.isAssFormat(srtContent, "vtt"))
    }

    @Test
    fun subtitleDecoder_extractsSrtFontColorsAndSizes() {
        val srt = """
            1
            00:00:01,000 --> 00:00:04,000
            <font color="#FFFFFF" size="24">我们走吧</font>
            <font color="#FFBF00" size="18">Let's go</font>

            2
            00:00:05,000 --> 00:00:08,000
            <font color="yellow">Line one
            第二行</font>

            3
            00:00:09,000 --> 00:00:12,000
            无颜色中文
            No color English
        """.trimIndent()

        val cues = SubtitleDecoder.parseCues(srt, "srt")
        assertEquals(3, cues.size)

        assertEquals("我们走吧\nLet's go", cues[0].text)
        assertEquals(listOf(0xFFFFFFFF.toInt(), 0xFFFFBF00.toInt()), cues[0].lineColors)
        assertEquals(listOf(24f, 18f), cues[0].lineFontSizes)

        assertEquals("Line one\n第二行", cues[1].text)
        assertEquals(listOf(0xFFFFFF00.toInt(), 0xFFFFFF00.toInt()), cues[1].lineColors)

        assertEquals("无颜色中文\nNo color English", cues[2].text)
        assertTrue(cues[2].lineColors.isEmpty())
    }

    @Test
    fun subtitleDecoder_parseAss_extractsStylesInlineColorsSizesAndEffectGuards() {
        val ass = """
            [Script Info]
            Title: Bilingual ASS
            [V4+ Styles]
            Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
            Style: CN,Arial,24,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,2,0,2,10,10,10,1
            Style: EN,Arial,16,&H0000BFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,2,0,2,10,10,10,1
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:04.00,CN,,0,0,0,,今晚月色真美\N{\fs16\c&H0000BFFF&}The moon is beautiful tonight
            Dialogue: 0,0:00:05.00,0:00:08.00,CN,,0,0,0,,别回头看
            Dialogue: 0,0:00:05.00,0:00:08.00,EN,,0,0,0,,Don't look back
            Dialogue: 0,0:00:09.00,0:00:12.00,CN,,0,0,0,,{\pos(320,80)}第1集 序幕\NEpisode 1 Prologue
            Dialogue: 0,0:00:13.00,0:00:16.00,CN,,0,0,0,,{\k40}卡拉{\k30}OK\N{\k50}Karaoke
            Dialogue: 0,0:00:17.00,0:00:19.00,CN,,0,0,0,,{\p1}m 0 0 l 100 100
        """.trimIndent()

        val cues = SubtitleDecoder.parseCues(ass, "ass")
        // Drawing cue (\p1) is skipped, all 5 readable cues are preserved (never dropped)
        assertEquals(5, cues.size)

        // Single Dialogue \N with inline \fs & \c (#FFBF00 = &H0000BFFF&)
        assertFalse(cues[0].isEffectCue)
        assertEquals("今晚月色真美\nThe moon is beautiful tonight", cues[0].text)
        assertEquals(listOf(0xFFFFFFFF.toInt(), 0xFFFFBF00.toInt()), cues[0].lineColors)
        assertEquals(listOf(24f, 16f), cues[0].lineFontSizes)

        // Split two Dialogue lines at exact same timestamp with different styles
        assertFalse(cues[1].isEffectCue)
        assertEquals("别回头看", cues[1].text)
        assertEquals(listOf(0xFFFFFFFF.toInt()), cues[1].lineColors)
        assertEquals(listOf(24f), cues[1].lineFontSizes)

        assertFalse(cues[2].isEffectCue)
        assertEquals("Don't look back", cues[2].text)
        assertEquals(listOf(0xFFFFBF00.toInt()), cues[2].lineColors)
        assertEquals(listOf(16f), cues[2].lineFontSizes)

        // Effect cues (\pos and \k) are flagged isEffectCue = true and text preserved
        assertTrue(cues[3].isEffectCue)
        assertEquals("第1集 序幕\nEpisode 1 Prologue", cues[3].text)
        assertEquals(320f / 384f, cues[3].posXFrac!!, 0.01f)
        assertEquals(80f / 288f, cues[3].posYFrac!!, 0.01f)
        assertTrue(cues[4].isEffectCue)
        assertEquals("卡拉OK\nKaraoke", cues[4].text)

        // PlayResX/PlayResY + \pos + proportional font-size ratio on effect cue
        val positionedAss = """
            [Script Info]
            PlayResX: 1280
            PlayResY: 720
            [V4+ Styles]
            Format: Name, Fontname, Fontsize, PrimaryColour
            Style: CN,Arial,28,&H00FFFFFF
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:04.00,CN,,0,0,0,,{\pos(640,120)\k40}特效标题\N{\fs18}Effect Title
        """.trimIndent()
        val posCues = SubtitleDecoder.parseCues(positionedAss, "ass")
        assertEquals(1, posCues.size)
        assertTrue(posCues[0].isEffectCue)
        assertEquals(0.5f, posCues[0].posXFrac!!, 0.001f)
        assertEquals(120f / 720f, posCues[0].posYFrac!!, 0.001f)
        assertEquals(listOf(28f, 18f), posCues[0].lineFontSizes)
        val styledPos = BilingualSubtitleHelper.formatLines(
            lines = BilingualSubtitleHelper.extractCueLines(posCues),
            baseSizePx = 56,
            defaultColorId = PlayerPrefs.SUBTITLE_COLOR_ORIGINAL,
            bilingualEnZh = true
        )
        assertEquals("特效标题", styledPos[0].text)
        assertEquals(56, styledPos[0].sizePx)
        assertEquals(0.5f, styledPos[0].posXFrac!!, 0.001f)
        assertEquals("Effect Title", styledPos[1].text)
        assertEquals(36, styledPos[1].sizePx) // 56 * (18/28) = 36
        assertEquals(120f / 720f, styledPos[1].posYFrac!!, 0.001f)

        // Track-level detection supports ASS (both \N and split exact-overlap dialogues)
        assertTrue(BilingualSubtitleHelper.isBilingualTrack(cues, isAss = true))
    }

    @Test
    fun bilingualTrackDetection_splitDialoguesRequireExactOverlap() {
        val exactOverlap = listOf(
            SubtitleCue(1000, 4000, "你好"),
            SubtitleCue(1000, 4000, "Hello"),
            SubtitleCue(5000, 8000, "再见"),
            SubtitleCue(5000, 8000, "Goodbye")
        )
        assertTrue(BilingualSubtitleHelper.isBilingualTrack(exactOverlap, isAss = true))

        val partialOverlap = listOf(
            SubtitleCue(1000, 4000, "你好"),
            SubtitleCue(1500, 4500, "Hello"),
            SubtitleCue(5000, 8000, "再见"),
            SubtitleCue(5200, 8200, "Goodbye")
        )
        assertFalse(BilingualSubtitleHelper.isBilingualTrack(partialOverlap, isAss = true))

        // Effect-only track should NOT be detected as bilingual
        val effectOnly = listOf(
            SubtitleCue(1000, 4000, "片名\nTitle", isEffectCue = true),
            SubtitleCue(5000, 8000, "字幕\nSubtitle", isEffectCue = true)
        )
        assertFalse(BilingualSubtitleHelper.isBilingualTrack(effectOnly, isAss = true))
    }

    @Test
    fun formatLines_toggleOff_preservesOrderAndProportionalSizes() {
        // ASS cue with CN=24, EN=16 (ratio 1.0 : 0.667) scaled to baseSizePx=60 -> 60 and 40
        val input = listOf(
            SubtitleLineInput("今晚月色真美", color = 0xFFFFFFFF.toInt(), fontSizeHint = 24f, cueIndex = 0, startMs = 1000, endMs = 4000),
            SubtitleLineInput("The moon is beautiful tonight", color = 0xFF00FFFF.toInt(), fontSizeHint = 16f, cueIndex = 0, startMs = 1000, endMs = 4000)
        )
        val out = BilingualSubtitleHelper.formatLines(
            lines = input,
            baseSizePx = 60,
            defaultColorId = PlayerPrefs.SUBTITLE_COLOR_ORIGINAL,
            bilingualEnZh = false,
            bilingualZhColorId = PlayerPrefs.SUBTITLE_COLOR_ORIGINAL,
            bilingualEnColorId = PlayerPrefs.SUBTITLE_COLOR_ORIGINAL
        )
        assertEquals(2, out.size)
        assertEquals("今晚月色真美", out[0].text)
        assertEquals(60, out[0].sizePx)
        assertEquals(0xFFFFFFFF.toInt(), out[0].color)
        assertEquals("The moon is beautiful tonight", out[1].text)
        assertEquals(40, out[1].sizePx) // 60 * (16/24) = 40
        assertEquals(0xFF00FFFF.toInt(), out[1].color)
    }

    @Test
    fun formatLines_toggleOn_swapsOrderAndApplies075ScaleWithoutChangingColors() {
        // 26sp base (e.g. 52px at 2x density) -> EN 52px (1.0x), ZH 39px (0.75x); colors untouched!
        val input = listOf(
            SubtitleLineInput("今晚月色真美", color = 0xFF00FF00.toInt(), fontSizeHint = 24f, cueIndex = 0, startMs = 1000, endMs = 4000),
            SubtitleLineInput("The moon is beautiful tonight", color = null, fontSizeHint = 16f, cueIndex = 0, startMs = 1000, endMs = 4000)
        )
        val out = BilingualSubtitleHelper.formatLines(
            lines = input,
            baseSizePx = 52,
            defaultColorId = PlayerPrefs.SUBTITLE_COLOR_ORIGINAL,
            bilingualEnZh = true,
            bilingualZhColorId = PlayerPrefs.SUBTITLE_COLOR_ORIGINAL,
            bilingualEnColorId = PlayerPrefs.SUBTITLE_COLOR_ORIGINAL
        )
        assertEquals(2, out.size)
        assertEquals("The moon is beautiful tonight", out[0].text)
        assertEquals(52, out[0].sizePx)
        // Uncolored line under "original" falls back to white (NOT swapped with ZH green!)
        assertEquals(0xFFFFFFFF.toInt(), out[0].color)

        assertEquals("今晚月色真美", out[1].text)
        assertEquals(39, out[1].sizePx) // round(52 * 0.75) = 39
        // Original ZH green stays 100% alpha green (NO 80% dimming, NO color swap!)
        assertEquals(0xFF00FF00.toInt(), out[1].color)
    }

    @Test
    fun formatLines_independentColors_overrideSourceTagsRegardlessOfToggle() {
        val input = listOf(
            SubtitleLineInput("别回头看", color = 0xFF00FF00.toInt(), cueIndex = 0, startMs = 5000, endMs = 8000),
            SubtitleLineInput("Don't look back", color = 0xFFFF0000.toInt(), cueIndex = 1, startMs = 5000, endMs = 8000)
        )
        // Toggle OFF: original order (ZH top, EN bottom), independent colors force-override source colors
        val offOut = BilingualSubtitleHelper.formatLines(
            lines = input,
            baseSizePx = 52,
            defaultColorId = PlayerPrefs.SUBTITLE_COLOR_ORIGINAL,
            bilingualEnZh = false,
            bilingualZhColorId = "yellow", // #FFBF00
            bilingualEnColorId = "cyan"    // #B8E8FF
        )
        assertEquals("别回头看", offOut[0].text)
        assertEquals(0xFFFFBF00.toInt(), offOut[0].color)
        assertEquals("Don't look back", offOut[1].text)
        assertEquals(0xFFB8E8FF.toInt(), offOut[1].color)

        // Toggle ON: EN top (52px, cyan), ZH bottom (39px, #FFBF00)
        val onOut = BilingualSubtitleHelper.formatLines(
            lines = input,
            baseSizePx = 52,
            defaultColorId = PlayerPrefs.SUBTITLE_COLOR_ORIGINAL,
            bilingualEnZh = true,
            bilingualZhColorId = "yellow",
            bilingualEnColorId = "cyan"
        )
        assertEquals("Don't look back", onOut[0].text)
        assertEquals(52, onOut[0].sizePx)
        assertEquals(0xFFB8E8FF.toInt(), onOut[0].color)
        assertEquals("别回头看", onOut[1].text)
        assertEquals(39, onOut[1].sizePx)
        assertEquals(0xFFFFBF00.toInt(), onOut[1].color)
    }

    @Test
    fun formatLines_effectCuesAndPartialOverlapFallback_neverRearrangeOrDrop() {
        // Effect cue stays in original order & full size even when bilingualEnZh = true
        val effectLines = listOf(
            SubtitleLineInput("第1集 序幕", color = 0xFFFFBF00.toInt(), isEffect = true, cueIndex = 0, startMs = 1000, endMs = 4000),
            SubtitleLineInput("Episode 1 Prologue", color = 0xFFFFFFFF.toInt(), isEffect = true, cueIndex = 0, startMs = 1000, endMs = 4000)
        )
        val effOut = BilingualSubtitleHelper.formatLines(
            lines = effectLines,
            baseSizePx = 52,
            defaultColorId = PlayerPrefs.SUBTITLE_COLOR_ORIGINAL,
            bilingualEnZh = true,
            bilingualZhColorId = "cyan",
            bilingualEnColorId = "gray"
        )
        assertEquals(2, effOut.size)
        assertEquals("第1集 序幕", effOut[0].text)
        assertEquals(52, effOut[0].sizePx)
        assertEquals(0xFFFFBF00.toInt(), effOut[0].color)
        assertEquals("Episode 1 Prologue", effOut[1].text)
        assertEquals(52, effOut[1].sizePx)

        // Partially overlapping split dialogues must NOT be rearranged or dropped
        val partialLines = listOf(
            SubtitleLineInput("你好", cueIndex = 0, startMs = 1000, endMs = 4000),
            SubtitleLineInput("Hello", cueIndex = 1, startMs = 1500, endMs = 4500)
        )
        val partialOut = BilingualSubtitleHelper.formatLines(
            lines = partialLines,
            baseSizePx = 52,
            defaultColorId = PlayerPrefs.SUBTITLE_COLOR_ORIGINAL,
            bilingualEnZh = true
        )
        assertEquals(2, partialOut.size)
        assertEquals("你好", partialOut[0].text)
        assertEquals(52, partialOut[0].sizePx)
        assertEquals("Hello", partialOut[1].text)
        assertEquals(52, partialOut[1].sizePx)
    }
}
