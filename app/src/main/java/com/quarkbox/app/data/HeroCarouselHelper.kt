package com.quarkbox.app.data

import kotlin.random.Random

/**
 * Pure JVM-testable helper for Hero carousel selection:
 * - Limits the Hero pool to at most [HERO_MAX_ITEMS] items (default 10).
 * - Randomly selects items, preferring those with a landscape backdrop first and
 *   backfilling from remaining items when fewer than [maxCount] have backdrops.
 * - Preserves already-selected IDs across background metadata updates so the
 *   Hero does not jump or reshuffle while the user is browsing or returning from Detail.
 */
object HeroCarouselHelper {
    const val HERO_MAX_ITEMS = 10

    fun <T> selectRandomHeroPool(
        items: List<T>,
        maxCount: Int = HERO_MAX_ITEMS,
        hasBackdrop: (T) -> Boolean,
        random: Random = Random.Default
    ): List<T> {
        if (items.isEmpty() || maxCount <= 0) return emptyList()
        val (withBackdrop, withoutBackdrop) = items.partition(hasBackdrop)
        val picked = ArrayList<T>(minOf(items.size, maxCount))
        val shuffledBackdrops = withBackdrop.shuffled(random)
        picked.addAll(shuffledBackdrops.take(maxCount))
        val remaining = maxCount - picked.size
        if (remaining > 0 && withoutBackdrop.isNotEmpty()) {
            picked.addAll(withoutBackdrop.shuffled(random).take(remaining))
        }
        return picked
    }

    fun <T> reconcileHeroSelection(
        currentIds: List<String>,
        allItems: List<T>,
        idOf: (T) -> String,
        hasBackdrop: (T) -> Boolean,
        maxCount: Int = HERO_MAX_ITEMS,
        random: Random = Random.Default
    ): List<String> {
        if (allItems.isEmpty() || maxCount <= 0) return emptyList()
        val validIds = allItems.map(idOf).toHashSet()
        val kept = currentIds.filter { it in validIds }.distinct().take(maxCount)
        if (kept.isEmpty()) {
            return selectRandomHeroPool(
                items = allItems,
                maxCount = maxCount,
                hasBackdrop = hasBackdrop,
                random = random
            ).map(idOf)
        }
        val targetSize = minOf(maxCount, validIds.size)
        if (kept.size >= targetSize) return kept

        val keptSet = kept.toHashSet()
        val candidates = allItems.filter { idOf(it) !in keptSet }
        val extras = selectRandomHeroPool(
            items = candidates,
            maxCount = targetSize - kept.size,
            hasBackdrop = hasBackdrop,
            random = random
        ).map(idOf)
        return kept + extras
    }
}
