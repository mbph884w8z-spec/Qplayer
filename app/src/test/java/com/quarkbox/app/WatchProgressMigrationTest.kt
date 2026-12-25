package com.quarkbox.app

import com.quarkbox.app.data.LOCAL_LIBRARY_SOURCE_ID
import com.quarkbox.app.data.WatchProgress
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class WatchProgressMigrationTest {

    @Test
    fun legacyJsonWithoutSourceIdMigratesToLocalLibrary() {
        val legacy = JSONObject().apply {
            put("itemId", "movie-1")
            put("fid", "fid-1")
            put("positionMs", 45_000L)
            put("durationMs", 6_000_000L)
            put("updatedAt", 1_700_000_001_000L)
            put("episodeLabel", "")
        }
        val decoded = WatchProgress.fromJson(legacy)
        assertEquals(LOCAL_LIBRARY_SOURCE_ID, decoded.sourceId)
        assertEquals("movie-1", decoded.itemId)
        assertEquals(45_000L, decoded.positionMs)
    }

    @Test
    fun legacyJsonWithBlankSourceIdMigratesToLocalLibrary() {
        val blank = JSONObject().apply {
            put("itemId", "movie-2")
            put("fid", "fid-2")
            put("positionMs", 30_000L)
            put("durationMs", 3_000_000L)
            put("updatedAt", 1_700_000_002_000L)
            put("sourceId", "   ")
        }
        assertEquals(LOCAL_LIBRARY_SOURCE_ID, WatchProgress.fromJson(blank).sourceId)
    }

    @Test
    fun explicitEmbySourceIdRoundTrips() {
        val wp = WatchProgress(
            itemId = "emby-item-9",
            fid = "emby-fid-9",
            positionMs = 120_000L,
            durationMs = 5_000_000L,
            updatedAt = 1_700_000_003_000L,
            episodeLabel = "S01E03",
            sourceId = "emby:srv1"
        )
        val decoded = WatchProgress.fromJson(wp.toJson())
        assertEquals(wp, decoded)
        assertEquals("emby:srv1", decoded.sourceId)
    }

    @Test
    fun filterContinueWatchingIsolatesBySourceAndFiltersInvalidEntries() {
        val map = mapOf(
            "a" to WatchProgress("a", "f1", positionMs = 20_000L, durationMs = 100_000L, updatedAt = 10L, sourceId = LOCAL_LIBRARY_SOURCE_ID),
            "b" to WatchProgress("b", "f2", positionMs = 60_000L, durationMs = 100_000L, updatedAt = 30L, sourceId = LOCAL_LIBRARY_SOURCE_ID),
            // Too short (<= 10s)
            "short" to WatchProgress("short", "f3", positionMs = 5_000L, durationMs = 100_000L, updatedAt = 40L, sourceId = LOCAL_LIBRARY_SOURCE_ID),
            // Completed (> 94% and duration > 60s)
            "done" to WatchProgress("done", "f4", positionMs = 98_000L, durationMs = 100_000L, updatedAt = 50L, sourceId = LOCAL_LIBRARY_SOURCE_ID),
            // Missing from validItemIds
            "orphan" to WatchProgress("orphan", "f5", positionMs = 50_000L, durationMs = 100_000L, updatedAt = 60L, sourceId = LOCAL_LIBRARY_SOURCE_ID),
            // Different Emby servers
            "e1" to WatchProgress("e1", "f6", positionMs = 50_000L, durationMs = 100_000L, updatedAt = 70L, sourceId = "emby:srv1"),
            "e2" to WatchProgress("e2", "f7", positionMs = 50_000L, durationMs = 100_000L, updatedAt = 80L, sourceId = "emby:srv2")
        )

        val localIds = setOf("a", "b", "short", "done", "e1", "e2")
        val localList = WatchProgress.filterContinueWatching(map, LOCAL_LIBRARY_SOURCE_ID, localIds)
        assertEquals(listOf("b", "a"), localList.map { it.itemId })

        val emby1List = WatchProgress.filterContinueWatching(map, "emby:srv1", setOf("e1", "e2", "a"))
        assertEquals(listOf("e1"), emby1List.map { it.itemId })

        val emby2List = WatchProgress.filterContinueWatching(map, "emby:srv2", setOf("e1", "e2", "a"))
        assertEquals(listOf("e2"), emby2List.map { it.itemId })
    }
}
