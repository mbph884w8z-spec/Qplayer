package com.quarkbox.app

import com.quarkbox.app.data.AppIcon
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.SourceRecord
import com.quarkbox.app.data.WatchProgress
import org.junit.Assert.assertEquals
import org.junit.Test

class BaselineModelsTest {

    @Test
    fun appIconRegistryHasTwelveIconsAndFallsBackToDefault() {
        assertEquals(12, AppIcon.entries.size)
        assertEquals(AppIcon.GRAPHITE_WHITE, AppIcon.DEFAULT)
        assertEquals(AppIcon.DEFAULT, AppIcon.fromId("unknown"))
        assertEquals(AppIcon.DEFAULT, AppIcon.fromId(null))
        assertEquals(AppIcon.OCEAN, AppIcon.fromId("ocean"))
        assertEquals(AppIcon.RED, AppIcon.fromId("red"))
    }

    @Test
    fun watchProgressRoundTripPreservesFields() {
        val wp = WatchProgress(
            itemId = "item-1",
            fid = "fid-123",
            positionMs = 123_456L,
            durationMs = 600_000L,
            updatedAt = 1_700_000_000_000L,
            episodeLabel = "S01E02"
        )
        assertEquals(wp, WatchProgress.fromJson(wp.toJson()))
    }

    @Test
    fun sourceRecordDefaultPortsMatchProtocols() {
        assertEquals(445, SourceRecord.defaultPortFor("smb"))
        assertEquals(443, SourceRecord.defaultPortFor("webdav"))
        assertEquals(21, SourceRecord.defaultPortFor("ftp"))
    }

    @Test
    fun mediaItemRoundTripPreservesCoreFields() {
        val item = MediaItem(
            id = "m-1",
            key = "movie_test",
            kind = "movie",
            category = "movie",
            title = "Test Movie",
            provider = "quark"
        )
        val decoded = MediaItem.fromJson(item.toJson())
        assertEquals(item.id, decoded.id)
        assertEquals(item.title, decoded.title)
        assertEquals(item.provider, decoded.provider)
        assertEquals("movie", decoded.effectiveCategory)
    }
}
