package com.quarkbox.app.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure-Kotlin watched-status domain layer for local (non-Emby) media items.
 *
 * Design guarantees:
 * 1. Work-level identity: keyed primarily by TMDB ID (`tmdb:movie:<id>` / `tmdb:tv:<id>`),
 *    falling back to Douban ID (`douban:<kind>:<id>`), then normalized resource `key` / `id`.
 *    Multiple sources (Quark / 115 / SMB / WebDAV) pointing to the same work share watched state.
 * 2. TV granularity: episodes are keyed by `SxxExx` under the work key (falling back to `fid:...`
 *    when season/episode numbers are absent), so cross-source TV episodes share watched state too.
 * 3. Emby isolation: items whose provider is `emby:*` are rejected by local watched storage;
 *    Emby watched status is driven exclusively by Emby server `UserData.Played` & `PlayedItems`.
 * 4. Persistence: serialized as JSON via [AppConfigStorageBridge] (internal `MODE_PRIVATE`
 *    SharedPreferences with synchronous `.commit()` + atomic `.bak` file) so in-app overwrite
 *    updates never lose watched state.
 */
object WatchedKeyResolver {

    fun isEmbyItem(item: MediaItem): Boolean = parseEmbyRecordId(item.provider) != null

    /**
     * Primary storage key for a local media work. Returns empty string for Emby items.
     */
    fun primaryWorkKey(item: MediaItem): String {
        if (isEmbyItem(item)) return ""
        val kind = if (item.isTv) "tv" else "movie"
        val tmdbId = item.meta?.tmdbId ?: 0
        if (tmdbId > 0) return "tmdb:$kind:$tmdbId"
        val doubanId = item.meta?.doubanId?.trim().orEmpty()
        if (doubanId.isNotEmpty()) return "douban:$kind:$doubanId"
        val normKey = item.key.trim().lowercase()
        if (normKey.isNotEmpty()) return "key:$normKey"
        val id = item.id.trim()
        return if (id.isNotEmpty()) "item:$id" else ""
    }

    /**
     * All candidate keys (primary first, then fallbacks) so items marked watched before
     * TMDB/Douban scraping finished remain recognized after metadata arrives.
     */
    fun candidateWorkKeys(item: MediaItem): List<String> {
        if (isEmbyItem(item)) return emptyList()
        val kind = if (item.isTv) "tv" else "movie"
        val out = LinkedHashSet<String>()
        val tmdbId = item.meta?.tmdbId ?: 0
        if (tmdbId > 0) out.add("tmdb:$kind:$tmdbId")
        val doubanId = item.meta?.doubanId?.trim().orEmpty()
        if (doubanId.isNotEmpty()) out.add("douban:$kind:$doubanId")
        val normKey = item.key.trim().lowercase()
        if (normKey.isNotEmpty()) out.add("key:$normKey")
        val id = item.id.trim()
        if (id.isNotEmpty()) out.add("item:$id")
        return out.toList()
    }

    /**
     * Stable episode identifier within a TV work, independent of cloud/NAS file ID (`fid`)
     * whenever season/episode metadata is known.
     */
    fun episodeKey(file: MediaFile): String {
        val ep = file.episode
        if (ep != null && ep > 0) {
            val s = (file.season ?: 1).coerceAtLeast(1)
            return "S${s.toString().padStart(2, '0')}E${ep.toString().padStart(2, '0')}"
        }
        return "fid:${file.fid}"
    }
}

data class WorkWatchedRecord(
    val watched: Boolean = false,
    val watchedEpisodes: Set<String> = emptySet(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val isEmpty: Boolean
        get() = !watched && watchedEpisodes.isEmpty()

    fun toJson(): JSONObject = JSONObject().apply {
        put("watched", watched)
        if (watchedEpisodes.isNotEmpty()) {
            put("episodes", JSONArray().apply {
                watchedEpisodes.sorted().forEach { put(it) }
            })
        }
        put("updatedAt", updatedAt)
    }

    companion object {
        fun fromJson(o: JSONObject?): WorkWatchedRecord? {
            if (o == null) return null
            val watched = o.optBoolean("watched", false)
            val eps = LinkedHashSet<String>()
            val arr = o.optJSONArray("episodes")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "").trim()
                    if (v.isNotEmpty()) eps.add(v)
                }
            }
            val updatedAt = o.optLong("updatedAt", 0L)
            val rec = WorkWatchedRecord(
                watched = watched,
                watchedEpisodes = eps,
                updatedAt = updatedAt
            )
            return if (rec.isEmpty) null else rec
        }
    }
}

/**
 * Immutable snapshot of all locally persisted watched records, safe for Compose state observation.
 */
data class WatchedStateSnapshot(
    val records: Map<String, WorkWatchedRecord> = emptyMap()
) {
    private fun matchingRecords(item: MediaItem): List<WorkWatchedRecord> {
        val keys = WatchedKeyResolver.candidateWorkKeys(item)
        if (keys.isEmpty()) return emptyList()
        return keys.mapNotNull { records[it] }
    }

    fun isEpisodeWatched(item: MediaItem, file: MediaFile): Boolean {
        if (WatchedKeyResolver.isEmbyItem(item)) return file.embyPlayed
        val recs = matchingRecords(item)
        if (recs.isEmpty()) return false
        val epKey = WatchedKeyResolver.episodeKey(file)
        return recs.any { it.watched || epKey in it.watchedEpisodes }
    }

    fun isSeasonWatched(item: MediaItem, season: Int): Boolean {
        val seasonFiles = item.files.filter { (it.season ?: 1) == season }
        if (seasonFiles.isEmpty()) return false
        return seasonFiles.all { isEpisodeWatched(item, it) }
    }

    fun isItemWatched(item: MediaItem): Boolean {
        if (WatchedKeyResolver.isEmbyItem(item)) {
            return if (item.isTv && item.files.isNotEmpty()) {
                item.files.all { it.embyPlayed }
            } else {
                item.embyPlayed
            }
        }
        val recs = matchingRecords(item)
        if (recs.isEmpty()) return false
        if (!item.isTv) {
            return recs.any { it.watched }
        }
        if (item.files.isNotEmpty()) {
            return item.files.all { isEpisodeWatched(item, it) }
        }
        return recs.any { it.watched }
    }

    fun watchedEpisodeCountInSeason(item: MediaItem, season: Int): Int {
        val seasonFiles = item.files.filter { (it.season ?: 1) == season }
        return seasonFiles.count { isEpisodeWatched(item, it) }
    }

    fun withItemMarked(item: MediaItem, watched: Boolean, nowMs: Long = System.currentTimeMillis()): WatchedStateSnapshot {
        if (WatchedKeyResolver.isEmbyItem(item)) return this
        val primary = WatchedKeyResolver.primaryWorkKey(item)
        if (primary.isBlank()) return this
        val allKeys = WatchedKeyResolver.candidateWorkKeys(item)
        val next = records.toMutableMap()

        if (!watched) {
            allKeys.forEach { next.remove(it) }
            return WatchedStateSnapshot(next)
        }

        // Merge any pre-existing fallback records into the primary key
        val existingEps = LinkedHashSet<String>()
        allKeys.forEach { k ->
            next[k]?.watchedEpisodes?.let { existingEps.addAll(it) }
            if (k != primary) next.remove(k)
        }

        val rec = if (item.isTv && item.files.isNotEmpty()) {
            existingEps.addAll(item.files.map(WatchedKeyResolver::episodeKey))
            WorkWatchedRecord(
                watched = false,
                watchedEpisodes = existingEps,
                updatedAt = nowMs
            )
        } else {
            WorkWatchedRecord(
                watched = true,
                watchedEpisodes = existingEps,
                updatedAt = nowMs
            )
        }
        next[primary] = rec
        return WatchedStateSnapshot(next)
    }

    fun withEpisodeMarked(
        item: MediaItem,
        file: MediaFile,
        watched: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): WatchedStateSnapshot {
        if (WatchedKeyResolver.isEmbyItem(item)) return this
        val primary = WatchedKeyResolver.primaryWorkKey(item)
        if (primary.isBlank()) return this
        val allKeys = WatchedKeyResolver.candidateWorkKeys(item)
        val epKey = WatchedKeyResolver.episodeKey(file)
        val next = records.toMutableMap()

        val wasWholeFlag = allKeys.any { next[it]?.watched == true }
        val mergedEps = LinkedHashSet<String>()
        if (wasWholeFlag && item.files.isNotEmpty()) {
            mergedEps.addAll(item.files.map(WatchedKeyResolver::episodeKey))
        }
        allKeys.forEach { k ->
            next[k]?.watchedEpisodes?.let { mergedEps.addAll(it) }
            if (k != primary) next.remove(k)
        }

        if (watched) {
            mergedEps.add(epKey)
            next[primary] = WorkWatchedRecord(
                watched = false,
                watchedEpisodes = mergedEps,
                updatedAt = nowMs
            )
        } else {
            mergedEps.remove(epKey)
            if (mergedEps.isEmpty()) {
                next.remove(primary)
            } else {
                next[primary] = WorkWatchedRecord(
                    watched = false,
                    watchedEpisodes = mergedEps,
                    updatedAt = nowMs
                )
            }
        }
        return WatchedStateSnapshot(next)
    }

    fun withSeasonMarked(
        item: MediaItem,
        season: Int,
        watched: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): WatchedStateSnapshot {
        if (WatchedKeyResolver.isEmbyItem(item)) return this
        val primary = WatchedKeyResolver.primaryWorkKey(item)
        if (primary.isBlank()) return this
        val seasonEpKeys = item.files
            .filter { (it.season ?: 1) == season }
            .map(WatchedKeyResolver::episodeKey)
            .toSet()
        if (seasonEpKeys.isEmpty()) return this

        val allKeys = WatchedKeyResolver.candidateWorkKeys(item)
        val next = records.toMutableMap()

        val wasWholeFlag = allKeys.any { next[it]?.watched == true }
        val mergedEps = LinkedHashSet<String>()
        if (wasWholeFlag && item.files.isNotEmpty()) {
            mergedEps.addAll(item.files.map(WatchedKeyResolver::episodeKey))
        }
        allKeys.forEach { k ->
            next[k]?.watchedEpisodes?.let { mergedEps.addAll(it) }
            if (k != primary) next.remove(k)
        }

        if (watched) {
            mergedEps.addAll(seasonEpKeys)
            next[primary] = WorkWatchedRecord(
                watched = false,
                watchedEpisodes = mergedEps,
                updatedAt = nowMs
            )
        } else {
            mergedEps.removeAll(seasonEpKeys)
            if (mergedEps.isEmpty()) {
                next.remove(primary)
            } else {
                next[primary] = WorkWatchedRecord(
                    watched = false,
                    watchedEpisodes = mergedEps,
                    updatedAt = nowMs
                )
            }
        }
        return WatchedStateSnapshot(next)
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("version", SCHEMA_VERSION)
        val works = JSONObject()
        records.forEach { (k, v) ->
            if (!v.isEmpty) works.put(k, v.toJson())
        }
        put("works", works)
    }

    companion object {
        const val SCHEMA_VERSION = 1

        fun fromJson(o: JSONObject?): WatchedStateSnapshot {
            if (o == null) return WatchedStateSnapshot()
            val works = o.optJSONObject("works") ?: o
            val out = LinkedHashMap<String, WorkWatchedRecord>()
            val keys = works.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (k == "version") continue
                val rec = WorkWatchedRecord.fromJson(works.optJSONObject(k))
                if (rec != null) out[k] = rec
            }
            return WatchedStateSnapshot(out)
        }
    }
}

/**
 * Auto-mark policy & per-playback-file session guard.
 *
 * - Triggers when playback position reaches >= 90% of duration (`positionMs * 100 >= durationMs * 90`),
 *   whether during regular playback, on stream end, or immediately upon dragging/seeking past credits.
 * - Fires at most once per file session; once triggered in a session, subsequent `persistProgressNow`
 *   calls skip writing resume progress so the cleared continue-watching state is never overwritten.
 */
object PlaybackWatchedPolicy {
    const val AUTO_WATCHED_PERCENT = 90

    fun isAtOrPastThreshold(positionMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0L || positionMs < 0L) return false
        return positionMs * 100L >= durationMs * AUTO_WATCHED_PERCENT.toLong()
    }
}

enum class AutoWatchedDecision {
    MARK_WATCHED_AND_CLEAR_PROGRESS,
    SKIP_PROGRESS_SAVE,
    SAVE_PROGRESS
}

class PlaybackAutoWatchedTracker {
    private var activeFid: String = ""
    var markedInCurrentSession: Boolean = false
        private set

    fun onFileChanged(fid: String) {
        if (fid != activeFid) {
            activeFid = fid
            markedInCurrentSession = false
        }
    }

    fun evaluate(positionMs: Long, durationMs: Long): AutoWatchedDecision {
        if (markedInCurrentSession) {
            return AutoWatchedDecision.SKIP_PROGRESS_SAVE
        }
        if (PlaybackWatchedPolicy.isAtOrPastThreshold(positionMs, durationMs)) {
            markedInCurrentSession = true
            return AutoWatchedDecision.MARK_WATCHED_AND_CLEAR_PROGRESS
        }
        return AutoWatchedDecision.SAVE_PROGRESS
    }
}

/**
 * Pure-Kotlin detail screen play target & button state resolver.
 */
enum class DetailPlayMode {
    PLAY,
    RESUME,
    REPLAY
}

data class DetailPlayResolution(
    val file: MediaFile?,
    val mode: DetailPlayMode,
    val resumeProgress: WatchProgress?
)

object DetailPlayResolver {

    fun isResumableForFile(progress: WatchProgress?, file: MediaFile): Boolean {
        if (progress == null) return false
        if (progress.positionMs <= 10_000L || progress.isCompleted) return false
        if (progress.durationMs <= progress.positionMs) return false
        return progress.fid.isBlank() || progress.fid == file.fid
    }

    /**
     * Resolves which file the primary detail Play button should launch and its display mode:
     * - Active valid resume progress → [DetailPlayMode.RESUME] ("继续播放 …").
     * - Movie watched with no resume progress → [DetailPlayMode.REPLAY] ("重新播放").
     * - TV: automatically advances to the first unwatched episode in [selectedSeason] ("播放 S01E02");
     *   if all episodes in [selectedSeason] (or the whole series) are watched → [DetailPlayMode.REPLAY] ("重新播放").
     */
    fun resolve(
        item: MediaItem,
        selectedSeason: Int,
        selectedFid: String?,
        progress: WatchProgress?,
        watchedState: WatchedStateSnapshot
    ): DetailPlayResolution {
        if (item.files.isEmpty()) {
            return DetailPlayResolution(null, DetailPlayMode.PLAY, null)
        }

        if (!item.isTv) {
            val file = item.files.firstOrNull { it.fid == selectedFid }
                ?: progress?.fid?.takeIf { it.isNotBlank() }?.let { pfid -> item.files.firstOrNull { it.fid == pfid } }
                ?: item.files.firstOrNull { it.fid == item.defaultFid }
                ?: item.files.first()
            val resume = progress?.takeIf { isResumableForFile(it, file) }
            val mode = when {
                resume != null -> DetailPlayMode.RESUME
                watchedState.isItemWatched(item) -> DetailPlayMode.REPLAY
                else -> DetailPlayMode.PLAY
            }
            return DetailPlayResolution(file, mode, resume)
        }

        val seasonFiles = item.files.filter { (it.season ?: 1) == selectedSeason }
        val pool = seasonFiles.ifEmpty { item.files }

        // 1. Explicit user-selected file in current season
        val explicit = selectedFid?.let { sfid -> pool.firstOrNull { it.fid == sfid } }
        if (explicit != null) {
            val resume = progress?.takeIf { isResumableForFile(it, explicit) }
            val mode = when {
                resume != null -> DetailPlayMode.RESUME
                watchedState.isEpisodeWatched(item, explicit) -> DetailPlayMode.REPLAY
                else -> DetailPlayMode.PLAY
            }
            return DetailPlayResolution(explicit, mode, resume)
        }

        // 2. Resumable progress matching a file in the selected season
        val resumeFile = progress?.fid?.takeIf { it.isNotBlank() }
            ?.let { pfid -> pool.firstOrNull { it.fid == pfid } }
            ?.takeIf { isResumableForFile(progress, it) }
        if (resumeFile != null) {
            return DetailPlayResolution(resumeFile, DetailPlayMode.RESUME, progress)
        }

        // 3. First unwatched episode in the selected season
        val firstUnwatched = pool.firstOrNull { !watchedState.isEpisodeWatched(item, it) }
        if (firstUnwatched != null) {
            return DetailPlayResolution(firstUnwatched, DetailPlayMode.PLAY, null)
        }

        // 4. All episodes in the selected season are watched -> Replay from first episode of season
        return DetailPlayResolution(pool.first(), DetailPlayMode.REPLAY, null)
    }
}
