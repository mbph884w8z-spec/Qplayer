package com.quarkbox.app

import androidx.compose.ui.graphics.Color
import com.quarkbox.app.data.EmbyChapterInfo
import com.quarkbox.app.data.MediaFile
import com.quarkbox.app.data.MediaQuality
import com.quarkbox.app.player.PlayerChapterScrubberHelper
import com.quarkbox.app.ui.components.SourceCapsuleFocusLogic
import com.quarkbox.app.ui.components.SourceCapsuleFocusLogic.TopLeftNavTarget
import com.quarkbox.app.ui.screens.DetailPlayButtonStyle
import com.quarkbox.app.ui.screens.DetailRightSlotKind
import com.quarkbox.app.ui.screens.DetailSecondaryRowPolicy
import com.quarkbox.app.ui.screens.formatMovieSourceMenuLabel
import com.quarkbox.app.ui.screens.formatMovieSourceTriggerLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V76NavAndAuditTest {

    @Test
    fun appTab_hasFourEntriesWithHomeFirstAndNoHistory() {
        val labels = AppTab.entries.map { it.label }
        assertEquals(listOf("首页", "资源库", "搜索", "设置"), labels)
        assertEquals(
            TopLeftNavTarget.CAPSULE to -1,
            SourceCapsuleFocusLogic.onNavTabLeft(tabIndex = 0, tabCount = labels.size, capsuleVisible = true)
        )
        assertEquals(
            TopLeftNavTarget.TAB to 3,
            SourceCapsuleFocusLogic.onNavTabLeft(tabIndex = 0, tabCount = labels.size, capsuleVisible = false)
        )
    }

    @Test
    fun playerChapterScrubber_neverFabricatesChaptersForNonEmbySources() {
        val fakeInput = listOf(
            EmbyChapterInfo("序幕", 0L),
            EmbyChapterInfo("第二章", 1_000_000L),
            EmbyChapterInfo("第三章", 2_000_000L)
        )
        val quarkChapters = PlayerChapterScrubberHelper.resolveEmbyChapters(
            isEmby = false,
            fileChapters = fakeInput,
            detailChapters = fakeInput
        )
        assertTrue(quarkChapters.isEmpty())
        assertTrue(PlayerChapterScrubberHelper.chapterNotchFractions(quarkChapters, 3_000_000L).isEmpty())
        assertNull(PlayerChapterScrubberHelper.activeChapterName(quarkChapters, 1_500_000L))
    }

    @Test
    fun playerChapterScrubber_embyRealChaptersProduceNotchesAndLookupNames() {
        val raw = listOf(
            EmbyChapterInfo("骑行沙虫", 2_500_000L),
            EmbyChapterInfo("序幕 · 沙海暗影", 0L),
            EmbyChapterInfo("弗雷曼伏击", 1_000_000L),
            EmbyChapterInfo("终局决战", 4_000_000L)
        )
        val sorted = PlayerChapterScrubberHelper.resolveEmbyChapters(
            isEmby = true,
            fileChapters = null,
            detailChapters = raw
        )
        assertEquals(4, sorted.size)
        assertEquals("序幕 · 沙海暗影", sorted.first().name)

        val notches = PlayerChapterScrubberHelper.chapterNotchFractions(sorted, durationMs = 5_000_000L)
        assertEquals(3, notches.size)
        assertEquals(0.20f, notches[0], 0.001f)
        assertEquals(0.50f, notches[1], 0.001f)
        assertEquals(0.80f, notches[2], 0.001f)

        assertEquals("序幕 · 沙海暗影", PlayerChapterScrubberHelper.activeChapterName(sorted, 120_000L))
        assertEquals("弗雷曼伏击", PlayerChapterScrubberHelper.activeChapterName(sorted, 1_500_000L))
        assertEquals("骑行沙虫", PlayerChapterScrubberHelper.activeChapterName(sorted, 2_500_000L))
        assertEquals("终局决战", PlayerChapterScrubberHelper.activeChapterName(sorted, 4_800_000L))
    }

    @Test
    fun playerChapterScrubber_singleChapterOrUnknownDurationDrawsNoNotches() {
        val one = listOf(EmbyChapterInfo("唯一章节", 0L))
        assertTrue(PlayerChapterScrubberHelper.chapterNotchFractions(one, 3_600_000L).isEmpty())

        val two = listOf(EmbyChapterInfo("A", 0L), EmbyChapterInfo("B", 600_000L))
        assertTrue(PlayerChapterScrubberHelper.chapterNotchFractions(two, 0L).isEmpty())
    }

    @Test
    fun playButtonStyle_keepsPureWhiteExclusiveToFocusedState() {
        assertEquals(Color.White, DetailPlayButtonStyle.FOCUSED_BG)
        assertEquals(Color(0xFFC9CED8), DetailPlayButtonStyle.FOCUSED_PROGRESS)
        assertEquals(Color(0xFF12151C), DetailPlayButtonStyle.FOCUSED_CONTENT)
        assertEquals(1.04f, DetailPlayButtonStyle.FOCUSED_SCALE, 0.0001f)

        assertEquals(Color(0xFFDBDBDB), DetailPlayButtonStyle.UNFOCUSED_BG)
        assertEquals(Color(0xFFAEB4BC), DetailPlayButtonStyle.UNFOCUSED_PROGRESS)
        assertEquals(Color(0xFF12151C), DetailPlayButtonStyle.UNFOCUSED_CONTENT)
        assertEquals(Color.Transparent, DetailPlayButtonStyle.UNFOCUSED_BORDER)
        assertEquals(1f, DetailPlayButtonStyle.UNFOCUSED_SCALE, 0.0001f)

        // 纯白只留给焦点，未聚焦两色和聚焦进度段都不碰纯白
        assertNotEquals(Color.White, DetailPlayButtonStyle.UNFOCUSED_BG)
        assertNotEquals(Color.White, DetailPlayButtonStyle.UNFOCUSED_PROGRESS)
        assertNotEquals(Color.White, DetailPlayButtonStyle.FOCUSED_PROGRESS)
        assertNotEquals(DetailPlayButtonStyle.UNFOCUSED_BG, DetailPlayButtonStyle.UNFOCUSED_PROGRESS)
    }

    @Test
    fun detailSecondaryRowPolicy_coversAllLocalAndEmbySlotCombinations() {
        // 自建多季：左槽编辑 + 右槽选季
        val localMultiSeason = DetailSecondaryRowPolicy.resolve(
            isEmbySource = false,
            isTv = true,
            seasonCount = 4,
            fileCount = 20
        )
        assertTrue(localMultiSeason.showRow)
        assertTrue(localMultiSeason.showLeftEdit)
        assertEquals(DetailRightSlotKind.SEASON, localMultiSeason.rightSlot)

        // 自建单季剧：仅左槽编辑，右槽不显示
        val localSingleSeason = DetailSecondaryRowPolicy.resolve(
            isEmbySource = false,
            isTv = true,
            seasonCount = 1,
            fileCount = 10
        )
        assertTrue(localSingleSeason.showRow)
        assertTrue(localSingleSeason.showLeftEdit)
        assertEquals(DetailRightSlotKind.NONE, localSingleSeason.rightSlot)

        // 自建电影多资源：左槽编辑 + 右槽选源（版本切换）
        val localMovieMulti = DetailSecondaryRowPolicy.resolve(
            isEmbySource = false,
            isTv = false,
            seasonCount = 1,
            fileCount = 3
        )
        assertTrue(localMovieMulti.showRow)
        assertTrue(localMovieMulti.showLeftEdit)
        assertEquals(DetailRightSlotKind.VERSION, localMovieMulti.rightSlot)

        // 自建电影单资源：仅左槽编辑，右槽不显示
        val localMovieSingle = DetailSecondaryRowPolicy.resolve(
            isEmbySource = false,
            isTv = false,
            seasonCount = 1,
            fileCount = 1
        )
        assertTrue(localMovieSingle.showRow)
        assertTrue(localMovieSingle.showLeftEdit)
        assertEquals(DetailRightSlotKind.NONE, localMovieSingle.rightSlot)

        // Emby 多季：左槽空、右槽选季半宽右对齐
        val embyMultiSeason = DetailSecondaryRowPolicy.resolve(
            isEmbySource = true,
            isTv = true,
            seasonCount = 3,
            fileCount = 12
        )
        assertTrue(embyMultiSeason.showRow)
        assertFalse(embyMultiSeason.showLeftEdit)
        assertEquals(DetailRightSlotKind.SEASON, embyMultiSeason.rightSlot)

        // Emby 单季剧：无左槽「海报」，保留纯图标「已看」键，右槽空
        val embySingleSeason = DetailSecondaryRowPolicy.resolve(
            isEmbySource = true,
            isTv = true,
            seasonCount = 1,
            fileCount = 8
        )
        assertTrue(embySingleSeason.showRow)
        assertFalse(embySingleSeason.showLeftEdit)
        assertTrue(embySingleSeason.showWatchedToggle)
        assertEquals(DetailRightSlotKind.NONE, embySingleSeason.rightSlot)

        // Emby 电影（无论单/多文件）：无左槽「海报」，保留纯图标「已看」键，右槽空
        val embyMovieSingle = DetailSecondaryRowPolicy.resolve(
            isEmbySource = true,
            isTv = false,
            seasonCount = 1,
            fileCount = 1
        )
        assertTrue(embyMovieSingle.showRow)
        assertFalse(embyMovieSingle.showLeftEdit)
        assertTrue(embyMovieSingle.showWatchedToggle)
        assertEquals(DetailRightSlotKind.NONE, embyMovieSingle.rightSlot)
        val embyMovieMulti = DetailSecondaryRowPolicy.resolve(
            isEmbySource = true,
            isTv = false,
            seasonCount = 1,
            fileCount = 2
        )
        assertTrue(embyMovieMulti.showRow)
        assertFalse(embyMovieMulti.showLeftEdit)
        assertTrue(embyMovieMulti.showWatchedToggle)
        assertEquals(DetailRightSlotKind.NONE, embyMovieMulti.rightSlot)
    }

    @Test
    fun movieSourceLabelFormatting_prefersQualityAndFallsBackCleanly() {
        val uhd = MediaFile(
            fid = "f1",
            name = "Dune.2024.2160p.mkv",
            size = 58_420_000_000L,
            quality = MediaQuality(resolution = "4K", codec = "HEVC", label = "4K HDR")
        )
        assertEquals("4K HDR", formatMovieSourceTriggerLabel(uhd, 0))
        assertTrue(formatMovieSourceMenuLabel(uhd, 0).startsWith("4K HDR · HEVC"))

        val plain = MediaFile(fid = "f2", name = "Dune.Alt.mkv", size = 0L, quality = MediaQuality())
        assertEquals("版本 2", formatMovieSourceTriggerLabel(plain, 1))
        assertEquals("Dune.Alt.mkv", formatMovieSourceMenuLabel(plain, 1))
    }
}
