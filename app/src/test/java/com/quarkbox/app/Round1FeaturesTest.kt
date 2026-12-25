package com.quarkbox.app

import com.quarkbox.app.data.HeroCarouselHelper
import com.quarkbox.app.player.PlayerBufferConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class Round1FeaturesTest {

    private data class DummyItem(val id: String, val hasBackdrop: Boolean)

    @Test
    fun heroPool_capsAtTenAndPrefersBackdrops() {
        val items = (1..15).map { i -> DummyItem("b$i", hasBackdrop = true) } +
            (1..5).map { i -> DummyItem("n$i", hasBackdrop = false) }
        val pool = HeroCarouselHelper.selectRandomHeroPool(
            items = items,
            hasBackdrop = { it.hasBackdrop },
            random = Random(42)
        )
        assertEquals(HeroCarouselHelper.HERO_MAX_ITEMS, pool.size)
        assertTrue(pool.all { it.hasBackdrop })
        assertEquals(pool.size, pool.map { it.id }.toSet().size)
    }

    @Test
    fun heroPool_backfillsWhenFewerThanTenHaveBackdrops() {
        val items = (1..4).map { i -> DummyItem("b$i", hasBackdrop = true) } +
            (1..12).map { i -> DummyItem("n$i", hasBackdrop = false) }
        val pool = HeroCarouselHelper.selectRandomHeroPool(
            items = items,
            hasBackdrop = { it.hasBackdrop },
            random = Random(7)
        )
        assertEquals(10, pool.size)
        assertEquals(4, pool.count { it.hasBackdrop })
        assertEquals(6, pool.count { !it.hasBackdrop })
    }

    @Test
    fun reconcileHeroSelection_preservesOrderAcrossMetadataRefreshAndTopsUpOnRemoval() {
        val initial = (1..12).map { DummyItem("id$it", hasBackdrop = true) }
        val picked = HeroCarouselHelper.reconcileHeroSelection(
            currentIds = emptyList(),
            allItems = initial,
            idOf = { it.id },
            hasBackdrop = { it.hasBackdrop },
            random = Random(99)
        )
        assertEquals(10, picked.size)

        // Same IDs (e.g. poster/meta refreshed in background) -> exact same selection & order
        val same = HeroCarouselHelper.reconcileHeroSelection(
            currentIds = picked,
            allItems = initial,
            idOf = { it.id },
            hasBackdrop = { it.hasBackdrop },
            random = Random(1234)
        )
        assertEquals(picked, same)

        // Remove 2 selected items -> keeps remaining 8 in order and tops up to 10
        val removed = picked.take(2).toSet()
        val afterDelete = initial.filter { it.id !in removed }
        val toppedUp = HeroCarouselHelper.reconcileHeroSelection(
            currentIds = picked,
            allItems = afterDelete,
            idOf = { it.id },
            hasBackdrop = { it.hasBackdrop },
            random = Random(1234)
        )
        assertEquals(10, toppedUp.size)
        assertEquals(picked.drop(2), toppedUp.take(8))
        assertTrue(toppedUp.none { it in removed })
    }

    @Test
    fun bufferPolicy_instantStartupAndHeapAdaptiveCeilings() {
        val mib = 1024L * 1024L

        val lowHeap = PlayerBufferConfig.computeBufferPolicy(128L * mib)
        assertEquals(500, lowHeap.bufferForPlaybackMs)
        assertEquals(3_000, lowHeap.bufferForPlaybackAfterRebufferMs)
        assertEquals(15_000, lowHeap.backBufferDurationMs)
        assertEquals((64L * mib).toInt(), lowHeap.targetBufferBytes)
        assertTrue(lowHeap.targetBufferBytes <= 64L * mib)
        assertEquals(30_000, lowHeap.minBufferMs)
        assertEquals(60_000, lowHeap.maxBufferMs)

        val midHeap = PlayerBufferConfig.computeBufferPolicy(256L * mib)
        assertEquals((97L * mib).toInt(), midHeap.targetBufferBytes)
        assertEquals(45_000, midHeap.minBufferMs)
        assertEquals(90_000, midHeap.maxBufferMs)

        val highHeap = PlayerBufferConfig.computeBufferPolicy(512L * mib)
        assertEquals((194L * mib).toInt(), highHeap.targetBufferBytes)
        assertEquals(60_000, highHeap.minBufferMs)
        assertEquals(120_000, highHeap.maxBufferMs)

        val hugeHeap = PlayerBufferConfig.computeBufferPolicy(2048L * mib)
        assertEquals((256L * mib).toInt(), hugeHeap.targetBufferBytes)
        assertEquals(500, hugeHeap.bufferForPlaybackMs)
        assertEquals(3_000, hugeHeap.bufferForPlaybackAfterRebufferMs)
    }
}
