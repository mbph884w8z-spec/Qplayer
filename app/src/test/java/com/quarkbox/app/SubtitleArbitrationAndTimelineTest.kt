package com.quarkbox.app

import com.quarkbox.app.data.PlayerPrefs
import com.quarkbox.app.data.SubtitleCue
import com.quarkbox.app.player.BilingualSubtitleHelper
import com.quarkbox.app.player.EmbeddedSubCandidate
import com.quarkbox.app.player.ExternalSubCandidate
import com.quarkbox.app.player.OnlineSubCandidate
import com.quarkbox.app.player.SavedSubtitleSelection
import com.quarkbox.app.player.SubtitleArbitrationInput
import com.quarkbox.app.player.SubtitleArbitrator
import com.quarkbox.app.player.SubtitleLineInput
import com.quarkbox.app.player.SubtitleTier
import com.quarkbox.app.player.SubtitleTimelineValidator
import com.quarkbox.app.player.TimelineValidationStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleArbitrationAndTimelineTest {

    @Test
    fun arbitrationPriority_strictFourTierOrder() {
        val embedded = listOf(
            EmbeddedSubCandidate("emb_0_0", "英语 · SRT"),
            EmbeddedSubCandidate("emb_0_1", "简体中文 · ASS")
        )
        val external = listOf(
            ExternalSubCandidate("cloud:sub_other", "OtherMovie.srt"),
            ExternalSubCandidate("cloud:sub_same_en", "Inception.2010.en.srt"),
            ExternalSubCandidate("cloud:sub_same_zh", "Inception.2010.chs.srt")
        )
        val online = listOf(
            OnlineSubCandidate("101", "盗梦空间 繁体", "繁体", downloads = 500),
            OnlineSubCandidate("102", "盗梦空间 简英双语", "简体", downloads = 300)
        )

        // Tier 1 > Tier 2 > Tier 3 > Tier 4: 有内封字幕时优先内封（且优先中文轨）
        val d1 = SubtitleArbitrator.arbitrate(
            SubtitleArbitrationInput(
                embedded = embedded,
                external = external,
                online = online,
                videoFileName = "Inception.2010.mkv",
                embeddedTracksReady = true,
                onlineSearchCompleted = true,
                hasOnlineToken = true
            )
        )
        assertEquals(SubtitleTier.EMBEDDED, d1.tier)
        assertEquals("emb_0_1", d1.selectedId)
        assertFalse(d1.isManualOverride)

        // Tier 2 > Tier 3 > Tier 4: 无内封字幕时优先外挂同名字幕（同名且中文优先）
        val d2 = SubtitleArbitrator.arbitrate(
            SubtitleArbitrationInput(
                embedded = emptyList(),
                external = external,
                online = online,
                videoFileName = "Inception.2010.mkv",
                embeddedTracksReady = true,
                onlineSearchCompleted = true,
                hasOnlineToken = true
            )
        )
        assertEquals(SubtitleTier.EXTERNAL, d2.tier)
        assertEquals("cloud:sub_same_zh", d2.selectedId)

        // Tier 3 > Tier 4: 无内封/外挂时启用在线下载字幕（射手网，简体优先）
        val d3 = SubtitleArbitrator.arbitrate(
            SubtitleArbitrationInput(
                embedded = emptyList(),
                external = emptyList(),
                online = online,
                videoFileName = "Inception.2010.mkv",
                embeddedTracksReady = true,
                onlineSearchCompleted = true,
                hasOnlineToken = true
            )
        )
        assertEquals(SubtitleTier.ONLINE, d3.tier)
        assertEquals("assrt:102", d3.selectedId)

        // 无内封/外挂且有射手网 Token 但尚未搜索 -> 触发在线搜索
        val d3Search = SubtitleArbitrator.arbitrate(
            SubtitleArbitrationInput(
                embedded = emptyList(),
                external = emptyList(),
                online = emptyList(),
                embeddedTracksReady = true,
                onlineSearchCompleted = false,
                hasOnlineToken = true
            )
        )
        assertTrue(d3Search.shouldTriggerOnlineSearch)

        // Tier 4: 均无可用字幕 -> 无字幕
        val d4 = SubtitleArbitrator.arbitrate(
            SubtitleArbitrationInput(
                embedded = emptyList(),
                external = emptyList(),
                online = emptyList(),
                embeddedTracksReady = true,
                onlineSearchCompleted = true,
                hasOnlineToken = false
            )
        )
        assertEquals(SubtitleTier.NONE, d4.tier)
        assertEquals("off", d4.selectedId)
    }

    @Test
    fun arbitration_waitsForEmbeddedTracksBeforeFallingBack() {
        val external = listOf(ExternalSubCandidate("cloud:s1", "Movie.2024.srt"))
        val d = SubtitleArbitrator.arbitrate(
            SubtitleArbitrationInput(
                embedded = emptyList(),
                external = external,
                embeddedTracksReady = false
            )
        )
        assertTrue(d.waitForEmbeddedTracks)
        assertEquals("auto", d.selectedId)
    }

    @Test
    fun manualSelectionMemory_overridesAutoPriorityAndRoundTripsJson() {
        val embedded = listOf(
            EmbeddedSubCandidate("emb_0_0", "简体中文 · ASS"),
            EmbeddedSubCandidate("emb_0_1", "英语 · SRT")
        )
        val external = listOf(ExternalSubCandidate("cloud:ext1", "Movie.chs.srt"))
        val online = listOf(OnlineSubCandidate("201", "在线中英", "简体", 100))

        // 1. 手动关闭字幕必须压过内封/外挂/在线
        val savedOff = SavedSubtitleSelection(SubtitleTier.NONE, "off", "关闭字幕", 123456L)
        val parsedOff = SavedSubtitleSelection.fromJson(savedOff.toJson())
        assertNotNull(parsedOff)
        assertEquals(SubtitleTier.NONE, parsedOff!!.tier)
        val dOff = SubtitleArbitrator.arbitrate(
            SubtitleArbitrationInput(embedded, external, online, savedSelection = parsedOff)
        )
        assertEquals(SubtitleTier.NONE, dOff.tier)
        assertEquals("off", dOff.selectedId)
        assertTrue(dOff.isManualOverride)

        // 2. 手动选择外挂字幕压过内封字幕
        val savedExt = SavedSubtitleSelection(SubtitleTier.EXTERNAL, "cloud:ext1", "Movie.chs.srt", 123457L)
        val parsedExt = SavedSubtitleSelection.fromJson(savedExt.toJson())!!
        val dExt = SubtitleArbitrator.arbitrate(
            SubtitleArbitrationInput(embedded, external, online, savedSelection = parsedExt)
        )
        assertEquals(SubtitleTier.EXTERNAL, dExt.tier)
        assertEquals("cloud:ext1", dExt.selectedId)
        assertTrue(dExt.isManualOverride)

        // 3. 手动选择在线字幕压过内封和外挂
        val savedOnline = SavedSubtitleSelection(SubtitleTier.ONLINE, "assrt:201", "在线中英", 123458L)
        val parsedOnline = SavedSubtitleSelection.fromJson(savedOnline.toJson())!!
        val dOnline = SubtitleArbitrator.arbitrate(
            SubtitleArbitrationInput(embedded, external, online, savedSelection = parsedOnline)
        )
        assertEquals(SubtitleTier.ONLINE, dOnline.tier)
        assertEquals("assrt:201", dOnline.selectedId)
        assertTrue(dOnline.isManualOverride)

        // 4. 手动选择特定内封英文轨（不自动切回中文轨）
        val savedEmbEn = SavedSubtitleSelection(SubtitleTier.EMBEDDED, "emb_0_1", "英语 · SRT", 123459L)
        val dEmbEn = SubtitleArbitrator.arbitrate(
            SubtitleArbitrationInput(embedded, external, online, savedSelection = savedEmbEn)
        )
        assertEquals(SubtitleTier.EMBEDDED, dEmbEn.tier)
        assertEquals("emb_0_1", dEmbEn.selectedId)
        assertTrue(dEmbEn.isManualOverride)
    }

    @Test
    fun nextOnlineCandidate_cyclesUntriedThenWraps() {
        val list = listOf(
            OnlineSubCandidate("1", "候选A"),
            OnlineSubCandidate("2", "候选B"),
            OnlineSubCandidate("3", "候选C")
        )
        val n1 = SubtitleArbitrator.nextOnlineCandidate(list, currentId = "assrt:1", triedIds = setOf("1"))
        assertEquals("2", n1?.id)

        val n2 = SubtitleArbitrator.nextOnlineCandidate(list, currentId = "assrt:2", triedIds = setOf("1", "2"))
        assertEquals("3", n2?.id)

        // 全部试过后允许按顺序循环回下一条
        val n3 = SubtitleArbitrator.nextOnlineCandidate(list, currentId = "assrt:3", triedIds = setOf("1", "2", "3"))
        assertEquals("1", n3?.id)

        // 仅 1 条候选时返回 null
        assertNull(SubtitleArbitrator.nextOnlineCandidate(list.take(1), currentId = "assrt:1", triedIds = setOf("1")))
    }

    @Test
    fun timelineValidator_allowsNormalCreditsAndFlagsLargeDeviations() {
        val twoHoursMs = 120 * 60 * 1000L
        val fortyFiveMinMs = 45 * 60 * 1000L
        val twoMinMs = 2 * 60 * 1000L

        // 正常 120 分钟电影，片尾 8 分钟无字幕（112 分钟）-> OK
        val normalCredits = SubtitleTimelineValidator.validateDurations(112 * 60 * 1000L, twoHoursMs)
        assertEquals(TimelineValidationStatus.OK, normalCredits.status)
        assertFalse(normalCredits.isMismatch)

        // 轻微超出 30 秒 -> OK
        val minorOverflow = SubtitleTimelineValidator.validateDurations(twoHoursMs + 30_000L, twoHoursMs)
        assertEquals(TimelineValidationStatus.OK, minorOverflow.status)

        // 明显超出（128 分钟 vs 120 分钟，+8 分钟 / +6.7%）-> MISMATCH
        val bigOverflow = SubtitleTimelineValidator.validateDurations(128 * 60 * 1000L, twoHoursMs)
        assertEquals(TimelineValidationStatus.MISMATCH, bigOverflow.status)
        assertTrue(bigOverflow.isMismatch)
        assertTrue(bigOverflow.warningMessage.contains("字幕可能对不上轴"))

        // 明显偏短（90 分钟 vs 120 分钟，-30 分钟 / -25%）-> MISMATCH
        val bigUnderflow = SubtitleTimelineValidator.validateDurations(90 * 60 * 1000L, twoHoursMs)
        assertEquals(TimelineValidationStatus.MISMATCH, bigUnderflow.status)
        assertTrue(bigUnderflow.warningMessage.contains("字幕可能对不上轴"))

        // 45 分钟剧集：42 分钟正常 OK；24 分钟偏短 MISMATCH
        assertEquals(
            TimelineValidationStatus.OK,
            SubtitleTimelineValidator.validateDurations(42 * 60 * 1000L, fortyFiveMinMs).status
        )
        assertEquals(
            TimelineValidationStatus.MISMATCH,
            SubtitleTimelineValidator.validateDurations(24 * 60 * 1000L, fortyFiveMinMs).status
        )

        // 短片（2 分钟）：1 分 50 秒 OK；4 分钟超长 MISMATCH；40 秒过短 MISMATCH
        assertEquals(
            TimelineValidationStatus.OK,
            SubtitleTimelineValidator.validateDurations(110_000L, twoMinMs).status
        )
        assertEquals(
            TimelineValidationStatus.MISMATCH,
            SubtitleTimelineValidator.validateDurations(240_000L, twoMinMs).status
        )
        assertEquals(
            TimelineValidationStatus.MISMATCH,
            SubtitleTimelineValidator.validateDurations(40_000L, twoMinMs).status
        )

        // 使用 Cue 列表校验 + 未知时长不误报
        val cues = listOf(
            SubtitleCue(1_000L, 4_000L, "Hello\n你好"),
            SubtitleCue(5_390_000L, 5_400_000L, "End\n结束") // 90 min
        )
        assertEquals(
            TimelineValidationStatus.MISMATCH,
            SubtitleTimelineValidator.validate(cues, twoHoursMs).status
        )
        assertEquals(
            TimelineValidationStatus.UNKNOWN,
            SubtitleTimelineValidator.validate(cues, 0L).status
        )
        assertEquals(
            TimelineValidationStatus.UNKNOWN,
            SubtitleTimelineValidator.validate(emptyList(), twoHoursMs).status
        )
    }

    @Test
    fun arbitrationDoesNotAlterBilingualLineOrderOrFontSizeSettings() {
        val decision = SubtitleArbitrator.arbitrate(
            SubtitleArbitrationInput(
                online = listOf(OnlineSubCandidate("99", "双语字幕", "简体", 200)),
                embeddedTracksReady = true,
                onlineSearchCompleted = true
            )
        )
        assertEquals(SubtitleTier.ONLINE, decision.tier)

        val lines = listOf(
            SubtitleLineInput("你好世界", cueIndex = 0, startMs = 1000, endMs = 4000),
            SubtitleLineInput("Hello World", cueIndex = 0, startMs = 1000, endMs = 4000)
        )
        val styled = BilingualSubtitleHelper.formatLines(
            lines = lines,
            baseSizePx = 52,
            defaultColorId = PlayerPrefs.SUBTITLE_COLOR_ORIGINAL,
            bilingualEnZh = true,
            bilingualZhColorId = "yellow",
            bilingualEnColorId = "white"
        )
        assertEquals(2, styled.size)
        assertEquals("Hello World", styled[0].text)
        assertEquals(52, styled[0].sizePx)
        assertEquals("你好世界", styled[1].text)
        assertEquals(39, styled[1].sizePx)
    }
}
