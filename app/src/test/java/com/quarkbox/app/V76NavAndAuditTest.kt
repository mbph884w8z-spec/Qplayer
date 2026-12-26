package com.quarkbox.app

import com.quarkbox.app.data.EmbyChapterInfo
import com.quarkbox.app.player.PlayerChapterScrubberHelper
import com.quarkbox.app.ui.components.SourceCapsuleFocusLogic
import com.quarkbox.app.ui.components.SourceCapsuleFocusLogic.TopLeftNavTarget
import org.junit.Assert.assertEquals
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
}
