package com.quarkbox.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class EmbySyncAndSearchTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun ticksConversion_roundTrips() {
        assertEquals(25_350_000_000L, EmbyUrlHelper.msToTicks(2_535_000L))
        assertEquals(2_535_000L, EmbyUrlHelper.ticksToMs(25_350_000_000L))
    }

    @Test
    fun progressReconciler_picksNewerAndIgnoresTinyOrCompleted() {
        // Server newer -> server wins
        assertEquals(
            120_000L,
            EmbyProgressReconciler.pickResumePositionMs(
                localPosMs = 60_000L,
                localUpdatedAt = 1000L,
                localCompleted = false,
                serverPosMs = 120_000L,
                serverLastPlayedAt = 2000L,
                durationMs = 600_000L
            )
        )
        // Local newer -> local wins
        assertEquals(
            180_000L,
            EmbyProgressReconciler.pickResumePositionMs(
                localPosMs = 180_000L,
                localUpdatedAt = 3000L,
                localCompleted = false,
                serverPosMs = 120_000L,
                serverLastPlayedAt = 2000L,
                durationMs = 600_000L
            )
        )
        // Tie prefers server
        assertEquals(
            120_000L,
            EmbyProgressReconciler.pickResumePositionMs(
                localPosMs = 90_000L,
                localUpdatedAt = 2000L,
                localCompleted = false,
                serverPosMs = 120_000L,
                serverLastPlayedAt = 2000L,
                durationMs = 600_000L
            )
        )
        // Tiny (<= 10s) and completed (>= 95%) ignored
        assertEquals(
            0L,
            EmbyProgressReconciler.pickResumePositionMs(
                localPosMs = 8_000L,
                localUpdatedAt = 5000L,
                localCompleted = false,
                serverPosMs = 590_000L,
                serverLastPlayedAt = 6000L,
                durationMs = 600_000L
            )
        )
    }

    @Test
    fun pendingProgressQueue_persistsDedupAndClears() {
        val file = tempFolder.newFile("pending_emby_progress.json")
        val queue = EmbyPendingProgressQueue(file)

        queue.enqueueOrReplace(
            PendingEmbyProgressReport(
                recordId = "srv1",
                embyItemId = "itemA",
                positionTicks = EmbyUrlHelper.msToTicks(30_000L),
                updatedAt = 100L
            )
        )
        // Replace same (recordId, embyItemId)
        queue.enqueueOrReplace(
            PendingEmbyProgressReport(
                recordId = "srv1",
                embyItemId = "itemA",
                positionTicks = EmbyUrlHelper.msToTicks(90_000L),
                updatedAt = 200L
            )
        )
        queue.enqueueOrReplace(
            PendingEmbyProgressReport(
                recordId = "srv2",
                embyItemId = "itemB",
                positionTicks = EmbyUrlHelper.msToTicks(45_000L),
                updatedAt = 150L
            )
        )

        // Reload from disk with a new queue instance
        val reloaded = EmbyPendingProgressQueue(file)
        val all = reloaded.listAll()
        assertEquals(2, all.size)
        val itemA = all.first { it.recordId == "srv1" && it.embyItemId == "itemA" }
        assertEquals(90_000L, EmbyUrlHelper.ticksToMs(itemA.positionTicks))
        assertEquals(200L, itemA.updatedAt)

        reloaded.remove("srv1", "itemA")
        assertEquals(1, reloaded.listAll().size)
        reloaded.clearServer("srv2")
        assertEquals(0, reloaded.listAll().size)
    }

    @Test
    fun embyParser_parsesUserDataAndEpisodeLabel() {
        val ep = EmbyUrlHelper.parseEndpoint("http://10.0.2.2", 18096, "")
        val json = """
            {
              "Items": [
                {
                  "Id": "ep-42",
                  "Name": "风暴降临",
                  "SeriesName": "星际回响",
                  "SeriesId": "ser-1",
                  "Type": "Episode",
                  "ParentIndexNumber": 1,
                  "IndexNumber": 2,
                  "RunTimeTicks": 36000000000,
                  "UserData": {
                    "PlaybackPositionTicks": 12000000000,
                    "LastPlayedDate": "2026-12-20T10:00:00Z"
                  },
                  "ImageTags": { "Primary": "img-ep" }
                }
              ]
            }
        """.trimIndent()
        val items = EmbyParser.parseItems(json, "rec-living", ep)
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals("星际回响", item.title)
        assertEquals("S01E02", item.episodeLabel)
        assertEquals(1_200_000L, item.playbackPositionMs)
        assertEquals(3_600_000L, item.runtimeMs)
        assertTrue(item.lastPlayedAt > 0L)
    }

    @Test
    fun multiSourceSearch_defaultTimeoutIs4SecondsAndIsolatesTimeoutAndOffline() = runBlocking {
        assertEquals(4_000L, MultiSourceSearchCoordinator.EMBY_SEARCH_TIMEOUT_MS)

        val fast = async {
            MultiSourceSearchCoordinator.executeEmbySearch("emby:fast", "客厅 Emby", timeoutMs = 500L) {
                listOf(
                    MediaItemUi(
                        id = "emby:fast:m1",
                        sourceId = "emby:fast",
                        sourceType = SourceType.EMBY,
                        title = "星际回响"
                    )
                )
            }
        }
        val slow = async {
            MultiSourceSearchCoordinator.executeEmbySearch("emby:slow", "慢速 Emby", timeoutMs = 150L) {
                delay(1_000L)
                emptyList()
            }
        }
        val offline = async {
            MultiSourceSearchCoordinator.executeEmbySearch("emby:off", "书房 Emby", timeoutMs = 500L) {
                throw IOException("Connection refused")
            }
        }

        val fastRes = fast.await()
        val slowRes = slow.await()
        val offRes = offline.await()

        assertEquals(SearchSourceStatus.DONE, fastRes.status)
        assertEquals(1, fastRes.items.size)

        assertEquals(SearchSourceStatus.TIMEOUT, slowRes.status)
        assertEquals("超时", slowRes.statusLabel)

        assertEquals(SearchSourceStatus.OFFLINE, offRes.status)
        assertEquals("离线", offRes.statusLabel)
    }

    @Test
    fun multiSourceSearch_rethrowsCancellation() = runBlocking {
        var threwCancel = false
        try {
            MultiSourceSearchCoordinator.executeEmbySearch("emby:c", "Cancelled", timeoutMs = 5_000L) {
                throw CancellationException("query changed")
            }
        } catch (_: CancellationException) {
            threwCancel = true
        }
        assertTrue("Expected CancellationException to propagate", threwCancel)
    }
}
