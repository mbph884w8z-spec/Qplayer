package com.quarkbox.app

import com.quarkbox.app.data.AppConfigStorageBridge
import com.quarkbox.app.data.AutoWatchedDecision
import com.quarkbox.app.data.DetailPlayMode
import com.quarkbox.app.data.DetailPlayResolver
import com.quarkbox.app.data.EmbyParser
import com.quarkbox.app.data.EmbyUrlHelper
import com.quarkbox.app.data.MediaFile
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.MediaMeta
import com.quarkbox.app.data.PlaybackAutoWatchedTracker
import com.quarkbox.app.data.PlaybackWatchedPolicy
import com.quarkbox.app.data.PlayerPrefs
import com.quarkbox.app.data.StringKeyValueStore
import com.quarkbox.app.data.WatchProgress
import com.quarkbox.app.data.WatchedKeyResolver
import com.quarkbox.app.data.WatchedStateSnapshot
import com.quarkbox.app.ui.screens.DetailRightSlotKind
import com.quarkbox.app.ui.screens.DetailSecondaryRowPolicy
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class WatchedStateTest {

    private class InMemoryKvStore : StringKeyValueStore {
        val map = LinkedHashMap<String, String>()
        override fun getString(key: String): String? = map[key]
        override fun putStringSync(key: String, value: String): Boolean {
            map[key] = value
            return true
        }
        override fun removeSync(key: String): Boolean {
            map.remove(key)
            return true
        }
        override fun allKeys(): Set<String> = map.keys.toSet()
    }

    private fun movieItem(
        id: String,
        key: String = id,
        provider: String = "quark",
        tmdbId: Int = 0,
        doubanId: String = "",
        fid: String = "fid_$id",
        embyPlayed: Boolean = false
    ) = MediaItem(
        id = id,
        key = key,
        kind = "movie",
        title = "Movie $id",
        defaultFid = fid,
        files = listOf(MediaFile(fid = fid, name = "$id.mkv", provider = provider, embyPlayed = embyPlayed)),
        meta = if (tmdbId > 0 || doubanId.isNotBlank()) MediaMeta(tmdbId = tmdbId, doubanId = doubanId) else null,
        provider = provider,
        embyPlayed = embyPlayed
    )

    private fun tvItem(
        id: String,
        provider: String = "quark",
        tmdbId: Int = 1396,
        episodes: List<Pair<Int, Int>>,
        fidPrefix: String = id,
        embyPlayedMap: Map<Pair<Int, Int>, Boolean> = emptyMap()
    ) = MediaItem(
        id = id,
        key = id,
        kind = "tv",
        title = "Series $id",
        defaultFid = "${fidPrefix}_s${episodes.first().first}e${episodes.first().second}",
        files = episodes.map { (s, e) ->
            MediaFile(
                fid = "${fidPrefix}_s${s}e${e}",
                name = "S${s}E${e}.mkv",
                season = s,
                episode = e,
                provider = provider,
                embyPlayed = embyPlayedMap[s to e] == true
            )
        },
        meta = if (tmdbId > 0) MediaMeta(isTv = true, tmdbId = tmdbId) else null,
        provider = provider
    )

    @Test
    fun autoWatchedThreshold_triggersAtExact90Percent() {
        assertFalse(PlaybackWatchedPolicy.isAtOrPastThreshold(0L, 0L))
        assertFalse(PlaybackWatchedPolicy.isAtOrPastThreshold(89_999L, 100_000L))
        assertTrue(PlaybackWatchedPolicy.isAtOrPastThreshold(90_000L, 100_000L))
        assertTrue(PlaybackWatchedPolicy.isAtOrPastThreshold(95_000L, 100_000L))
        assertTrue(PlaybackWatchedPolicy.isAtOrPastThreshold(100_000L, 100_000L))
        // Long 3-hour movie (no Long overflow)
        val threeHours = 3L * 3600L * 1000L
        assertFalse(PlaybackWatchedPolicy.isAtOrPastThreshold((threeHours * 90L) / 100L - 1L, threeHours))
        assertTrue(PlaybackWatchedPolicy.isAtOrPastThreshold((threeHours * 90L) / 100L, threeHours))
    }

    @Test
    fun dragSeekPastCredits_triggersOnceAndPreventsResavingResumeProgress() {
        val tracker = PlaybackAutoWatchedTracker()
        tracker.onFileChanged("ep1")

        // Normal playback at 25% -> save progress
        assertEquals(AutoWatchedDecision.SAVE_PROGRESS, tracker.evaluate(250_000L, 1_000_000L))
        assertFalse(tracker.markedInCurrentSession)

        // User drags seekbar to 92% to skip ending credits -> immediately mark watched & clear progress
        assertEquals(
            AutoWatchedDecision.MARK_WATCHED_AND_CLEAR_PROGRESS,
            tracker.evaluate(920_000L, 1_000_000L)
        )
        assertTrue(tracker.markedInCurrentSession)

        // Subsequent periodic persist or onStop must NOT re-save resume progress
        assertEquals(AutoWatchedDecision.SKIP_PROGRESS_SAVE, tracker.evaluate(935_000L, 1_000_000L))
        assertEquals(AutoWatchedDecision.SKIP_PROGRESS_SAVE, tracker.evaluate(1_000_000L, 1_000_000L))

        // Switching to episode 2 resets session guard
        tracker.onFileChanged("ep2")
        assertFalse(tracker.markedInCurrentSession)
        assertEquals(AutoWatchedDecision.SAVE_PROGRESS, tracker.evaluate(120_000L, 1_000_000L))
        assertEquals(
            AutoWatchedDecision.MARK_WATCHED_AND_CLEAR_PROGRESS,
            tracker.evaluate(900_000L, 1_000_000L)
        )
    }

    @Test
    fun multiSourceSharing_sharesWatchedByTmdbIdAcrossProvidersAndFallbackKeys() {
        val quarkMovie = movieItem(id = "q_1", provider = "quark", tmdbId = 550, fid = "q_fid_550")
        val smbMovie = movieItem(id = "s_1", provider = "smb:nas1", tmdbId = 550, fid = "smb_fid_550")
        val tvSameNum = tvItem(id = "tv_550", provider = "quark", tmdbId = 550, episodes = listOf(1 to 1))

        var snap = WatchedStateSnapshot().withItemMarked(quarkMovie, watched = true)
        assertTrue(snap.isItemWatched(quarkMovie))
        assertTrue("Same TMDB movie on SMB should share watched status", snap.isItemWatched(smbMovie))
        assertFalse("TMDB TV namespace must not collide with movie ID", snap.isItemWatched(tvSameNum))

        // Multi-source TV episode sharing (different fids, same TMDB id + S01E01)
        val quarkTv = tvItem(id = "q_bb", provider = "quark", tmdbId = 1396, episodes = listOf(1 to 1, 1 to 2))
        val net115Tv = tvItem(id = "n_bb", provider = "115", tmdbId = 1396, episodes = listOf(1 to 1, 1 to 2))
        snap = snap.withEpisodeMarked(quarkTv, quarkTv.files[0], watched = true)
        assertTrue(snap.isEpisodeWatched(net115Tv, net115Tv.files[0]))
        assertFalse(snap.isEpisodeWatched(net115Tv, net115Tv.files[1]))
        assertFalse(snap.isItemWatched(net115Tv))

        // Fallback key when TMDB id is missing + recognition after TMDB metadata later arrives
        val unscraped = movieItem(id = "local_raw", key = "movie:my_clip", tmdbId = 0)
        snap = snap.withItemMarked(unscraped, watched = true)
        assertTrue(snap.isItemWatched(unscraped))
        val afterScrape = unscraped.copy(meta = MediaMeta(tmdbId = 99911))
        assertTrue("Item marked before TMDB scrape remains watched after scrape", snap.isItemWatched(afterScrape))
    }

    @Test
    fun wholeSeasonMarking_tracksPerSeasonAndWholeSeriesStatus() {
        val show = tvItem(
            id = "show1",
            tmdbId = 4242,
            episodes = listOf(1 to 1, 1 to 2, 1 to 3, 2 to 1, 2 to 2)
        )
        var snap = WatchedStateSnapshot()

        // Mark season 1 watched
        snap = snap.withSeasonMarked(show, season = 1, watched = true)
        assertTrue(snap.isSeasonWatched(show, 1))
        assertFalse(snap.isSeasonWatched(show, 2))
        assertFalse(snap.isItemWatched(show))
        assertEquals(3, snap.watchedEpisodeCountInSeason(show, 1))
        assertEquals(0, snap.watchedEpisodeCountInSeason(show, 2))

        // Mark season 2 watched -> entire series becomes watched
        snap = snap.withSeasonMarked(show, season = 2, watched = true)
        assertTrue(snap.isSeasonWatched(show, 2))
        assertTrue(snap.isItemWatched(show))

        // Unmark season 1 -> only season 1 cleared, season 2 stays watched
        snap = snap.withSeasonMarked(show, season = 1, watched = false)
        assertFalse(snap.isSeasonWatched(show, 1))
        assertTrue(snap.isSeasonWatched(show, 2))
        assertFalse(snap.isItemWatched(show))
    }

    @Test
    fun detailPlayResolver_drivesReplayAndNextUnwatchedEpisode() {
        val movie = movieItem(id = "m1", tmdbId = 101)
        val watchedSnap = WatchedStateSnapshot().withItemMarked(movie, watched = true)

        // Unwatched movie -> PLAY
        val unwatchedRes = DetailPlayResolver.resolve(movie, 1, null, null, WatchedStateSnapshot())
        assertEquals(DetailPlayMode.PLAY, unwatchedRes.mode)

        // Watched movie with no active resume -> REPLAY
        val replayRes = DetailPlayResolver.resolve(movie, 1, null, null, watchedSnap)
        assertEquals(DetailPlayMode.REPLAY, replayRes.mode)

        // Rewatching a watched movie (stopped at 35%) -> RESUME
        val rewatchProg = WatchProgress(movie.id, movie.files[0].fid, positionMs = 350_000L, durationMs = 1_000_000L)
        val resumeRes = DetailPlayResolver.resolve(movie, 1, null, rewatchProg, watchedSnap)
        assertEquals(DetailPlayMode.RESUME, resumeRes.mode)

        // TV: E1 watched, E2 unwatched -> PLAY targeting E2
        val show = tvItem(id = "s1", tmdbId = 202, episodes = listOf(1 to 1, 1 to 2))
        val e1Watched = WatchedStateSnapshot().withEpisodeMarked(show, show.files[0], watched = true)
        val nextEpRes = DetailPlayResolver.resolve(show, 1, null, null, e1Watched)
        assertEquals(DetailPlayMode.PLAY, nextEpRes.mode)
        assertEquals(show.files[1].fid, nextEpRes.file?.fid)

        // TV: entire season 1 watched -> REPLAY targeting E1
        val allWatched = e1Watched.withSeasonMarked(show, 1, watched = true)
        val tvReplayRes = DetailPlayResolver.resolve(show, 1, null, null, allWatched)
        assertEquals(DetailPlayMode.REPLAY, tvReplayRes.mode)
        assertEquals(show.files[0].fid, tvReplayRes.file?.fid)
    }

    @Test
    fun embyItems_neverPersistedLocallyAndUseServerPlayedFlags() {
        val embyMovie = movieItem(id = "emby:srv1:m9", provider = "emby:srv1", tmdbId = 550, embyPlayed = true)
        assertEquals("", WatchedKeyResolver.primaryWorkKey(embyMovie))
        val snap = WatchedStateSnapshot().withItemMarked(embyMovie, watched = true)
        assertTrue("Emby items must never write into local watched map", snap.records.isEmpty())
        assertTrue("Emby watched status comes from server embyPlayed flag", snap.isItemWatched(embyMovie))

        val ep = EmbyUrlHelper.parseEndpoint("http://192.168.1.20", 8096, "")
        val playedUrl = EmbyUrlHelper.buildPlayedItemUrl(ep, "u123", "item99")
        assertEquals("http://192.168.1.20:8096/Users/u123/PlayedItems/item99", playedUrl)
        assertFalse(EmbyUrlHelper.containsSensitiveToken(playedUrl))

        val parsed = EmbyParser.parseItems(
            """{"Items":[{"Id":"item99","Name":"Dune","Type":"Movie","UserData":{"Played":true,"UnplayedItemCount":0}}]}""",
            "srv1",
            ep
        )
        assertEquals(1, parsed.size)
        assertTrue(parsed[0].played)
    }

    @Test
    fun watchedPersistence_survivesInAppUpdateViaAppConfigStorageBridge() {
        val tmpDir = Files.createTempDirectory("qplayer_watched_test").toFile()
        try {
            val backupFile = File(tmpDir, "watched.json")
            val prefsStore = InMemoryKvStore()

            val movie = movieItem(id = "m_persist", tmdbId = 777)
            val show = tvItem(id = "tv_persist", tmdbId = 888, episodes = listOf(1 to 1, 1 to 2))
            val snap = WatchedStateSnapshot()
                .withItemMarked(movie, watched = true)
                .withSeasonMarked(show, season = 1, watched = true)

            AppConfigStorageBridge.saveJsonToPrefsAndBackupFile(
                prefsStore = prefsStore,
                prefKey = AppConfigStorageBridge.KEY_WATCHED_JSON,
                backupFile = backupFile,
                json = snap.toJson()
            )
            assertNotNull(prefsStore.getString(AppConfigStorageBridge.KEY_WATCHED_JSON))

            // Simulate APK overwrite update where filesDir JSON is missing or corrupted
            backupFile.writeText("{CORRUPTED", Charsets.UTF_8)
            val loadedJson = AppConfigStorageBridge.loadJsonWithMigration(
                prefsStore = prefsStore,
                prefKey = AppConfigStorageBridge.KEY_WATCHED_JSON,
                legacyFile = backupFile
            )
            val restored = WatchedStateSnapshot.fromJson(loadedJson)
            assertTrue(restored.isItemWatched(movie))
            assertTrue(restored.isSeasonWatched(show, 1))
            assertTrue(restored.isItemWatched(show))
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun playerPrefs_hideWatchedPersistsAndMigratesDefaultFalse() {
        val legacy = PlayerPrefs.fromJson(JSONObject().put("defaultSpeed", 1.25))
        assertFalse("Missing hideWatched field must default to false", legacy.hideWatched)

        val enabled = legacy.copy(hideWatched = true)
        val roundTripped = PlayerPrefs.fromJson(enabled.toJson())
        assertTrue(roundTripped.hideWatched)
    }

    @Test
    fun detailSecondaryRowPolicy_alwaysExposesWatchedToggleAlongsidePosterAndSeasonSlots() {
        val localMovieSingle = DetailSecondaryRowPolicy.resolve(isEmbySource = false, isTv = false, seasonCount = 1, fileCount = 1)
        assertTrue(localMovieSingle.showRow)
        assertTrue(localMovieSingle.showLeftEdit)
        assertTrue(localMovieSingle.showWatchedToggle)
        assertEquals(DetailRightSlotKind.NONE, localMovieSingle.rightSlot)

        val localMovieMulti = DetailSecondaryRowPolicy.resolve(isEmbySource = false, isTv = false, seasonCount = 1, fileCount = 2)
        assertTrue(localMovieMulti.showLeftEdit)
        assertTrue(localMovieMulti.showWatchedToggle)
        assertEquals(DetailRightSlotKind.VERSION, localMovieMulti.rightSlot)

        val localTvMulti = DetailSecondaryRowPolicy.resolve(isEmbySource = false, isTv = true, seasonCount = 3, fileCount = 24)
        assertTrue(localTvMulti.showLeftEdit)
        assertTrue(localTvMulti.showWatchedToggle)
        assertEquals(DetailRightSlotKind.SEASON, localTvMulti.rightSlot)

        val embyMovie = DetailSecondaryRowPolicy.resolve(isEmbySource = true, isTv = false, seasonCount = 1, fileCount = 1)
        assertTrue(embyMovie.showRow)
        assertFalse(embyMovie.showLeftEdit)
        assertTrue(embyMovie.showWatchedToggle)
        assertEquals(DetailRightSlotKind.NONE, embyMovie.rightSlot)

        val embyTvMulti = DetailSecondaryRowPolicy.resolve(isEmbySource = true, isTv = true, seasonCount = 2, fileCount = 16)
        assertTrue(embyTvMulti.showRow)
        assertFalse(embyTvMulti.showLeftEdit)
        assertTrue(embyTvMulti.showWatchedToggle)
        assertEquals(DetailRightSlotKind.SEASON, embyTvMulti.rightSlot)
    }

    @Test
    fun hideWatchedFilter_andManualUnmarkNeverRestoresOldProgress() {
        val m1 = movieItem(id = "m1", tmdbId = 1001)
        val m2 = movieItem(id = "m2", tmdbId = 1002)
        val m3 = movieItem(id = "m3", tmdbId = 1003)
        val all = listOf(m1, m2, m3)

        val snapWatched = WatchedStateSnapshot().withItemMarked(m1, watched = true)
        val hiddenList = all.filterNot { snapWatched.isItemWatched(it) }
        assertEquals(listOf("m2", "m3"), hiddenList.map { it.id })

        // Manually unmarking m1 reveals it again and has no resume progress restored
        val snapUnmarked = snapWatched.withItemMarked(m1, watched = false)
        assertFalse(snapUnmarked.isItemWatched(m1))
        val afterUnmark = all.filterNot { snapUnmarked.isItemWatched(it) }
        assertEquals(listOf("m1", "m2", "m3"), afterUnmark.map { it.id })
        val res = DetailPlayResolver.resolve(m1, 1, null, null, snapUnmarked)
        assertEquals(DetailPlayMode.PLAY, res.mode)
    }
}
