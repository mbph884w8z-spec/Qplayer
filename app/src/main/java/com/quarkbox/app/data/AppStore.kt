package com.quarkbox.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Pure-Kotlin internal SharedPreferences + crash-safe JSON file bridge.
 *
 * Ensures resource configs (`config.json`), player preferences (`prefs.json`), and manual subtitle
 * selections live primarily in internal `MODE_PRIVATE` SharedPreferences (committed synchronously
 * with `.commit()`), while transparently migrating any pre-existing JSON files in
 * `filesDir/quarkbox` on first launch after an in-app update so users never re-configure sources or settings.
 */
internal object AppConfigStorageBridge {
    const val APP_CONFIG_PREFS_NAME = "qplayer_app_config"
    const val KEY_CONFIG_JSON = "app_config_json"
    const val KEY_PREFS_JSON = "player_prefs_json"
    const val KEY_SUBTITLE_SELECTIONS_JSON = "subtitle_selections_json"
    const val KEY_WATCHED_JSON = "watched_state_json"
    const val KEY_MIGRATED_PREFIX = "migrated_v2_"

    fun loadJsonWithMigration(
        prefsStore: StringKeyValueStore?,
        prefKey: String,
        legacyFile: File
    ): JSONObject? {
        if (prefsStore == null) {
            return readJsonObjectWithBackup(legacyFile)
        }
        val rawPref = prefsStore.getString(prefKey)
        if (!rawPref.isNullOrBlank()) {
            val parsed = parseJsonObject(rawPref)
            if (parsed != null) return parsed
        }
        val migratedFlagKey = KEY_MIGRATED_PREFIX + prefKey
        val legacyObj = readJsonObjectWithBackup(legacyFile)
        if (legacyObj != null) {
            // Migrate existing legacy JSON file into internal SharedPreferences immediately.
            prefsStore.putStringSync(prefKey, legacyObj.toString())
            prefsStore.putStringSync(migratedFlagKey, "1")
            return legacyObj
        }
        if (prefsStore.getString(migratedFlagKey).isNullOrBlank()) {
            prefsStore.putStringSync(migratedFlagKey, "1")
        }
        return null
    }

    fun saveJsonToPrefsAndBackupFile(
        prefsStore: StringKeyValueStore?,
        prefKey: String,
        backupFile: File,
        json: JSONObject
    ) {
        val content = json.toString()
        prefsStore?.putStringSync(prefKey, content)
        prefsStore?.putStringSync(KEY_MIGRATED_PREFIX + prefKey, "1")
        writeAtomicSafe(backupFile, content)
    }

    fun readJsonObjectWithBackup(file: File): JSONObject? {
        val candidates = listOf(
            file,
            File(file.parentFile, "${file.name}.bak"),
            File(file.parentFile, "${file.name}.tmp")
        )
        for (candidate in candidates) {
            val parsed = runCatching {
                if (!candidate.exists() || candidate.length() <= 0L) null
                else parseJsonObject(candidate.readText(Charsets.UTF_8))
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    fun writeAtomicSafe(file: File, content: String) {
        runCatching {
            val parent = file.parentFile
            parent?.mkdirs()
            val tmp = File(parent, "${file.name}.tmp")
            val bak = File(parent, "${file.name}.bak")
            val bytes = content.toByteArray(Charsets.UTF_8)
            FileOutputStream(tmp).use { fos ->
                fos.write(bytes)
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (file.exists() && file.length() > 0L) {
                runCatching { file.copyTo(bak, overwrite = true) }
            }
            if (!tmp.renameTo(file)) {
                // On filesystems where renameTo cannot overwrite an existing target:
                // bak is already safely written, so replacing file is crash-recoverable.
                if (file.exists()) file.delete()
                if (!tmp.renameTo(file)) {
                    tmp.copyTo(file, overwrite = true)
                    tmp.delete()
                }
            }
        }
    }

    private fun parseJsonObject(raw: String): JSONObject? = runCatching {
        val txt = raw.trimStart('\uFEFF').trim()
        if (txt.isEmpty()) null else JSONObject(txt)
    }.getOrNull()
}

class AppStore(context: Context) {

    private val lock = Any()
    // H21：供 MetadataService 读取本机安全存储的 OMDb Key 等应用级配置
    val appContext: Context = context.applicationContext ?: context
    private val configPrefsStore: StringKeyValueStore? = runCatching {
        appContext.getSharedPreferences(AppConfigStorageBridge.APP_CONFIG_PREFS_NAME, Context.MODE_PRIVATE)
    }.getOrNull()?.let { SharedPrefsKeyValueStore(it) }
    val dataDir: File = File(appContext.filesDir, "quarkbox").apply { mkdirs() }
    val coverDir: File = File(dataDir, "covers").apply { mkdirs() }
    val subDir: File = File(dataDir, "subs").apply { mkdirs() }

    private val configFile = File(dataDir, "config.json")
    private val libraryFile = File(dataDir, "library.json")
    private val progressFile = File(dataDir, "progress.json")
    private val prefsFile = File(dataDir, "prefs.json")
    private val subtitleSelectionsFile = File(dataDir, "subtitle_selections.json")
    private val watchedFile = File(dataDir, "watched.json")

    private val subtitleSelections = LinkedHashMap<String, com.quarkbox.app.player.SavedSubtitleSelection>()

    private val _config = MutableStateFlow(AppConfig())
    val configFlow: StateFlow<AppConfig> = _config.asStateFlow()
    var config: AppConfig
        get() = _config.value
        set(value) {
            _config.value = value
            saveConfig(value)
        }

    private val _library = MutableStateFlow<List<MediaItem>>(emptyList())
    val libraryFlow: StateFlow<List<MediaItem>> = _library.asStateFlow()
    val library: List<MediaItem> get() = _library.value

    private val _progress = MutableStateFlow<Map<String, WatchProgress>>(emptyMap())
    val progressFlow: StateFlow<Map<String, WatchProgress>> = _progress.asStateFlow()

    private val _watched = MutableStateFlow(WatchedStateSnapshot())
    val watchedFlow: StateFlow<WatchedStateSnapshot> = _watched.asStateFlow()
    val watchedState: WatchedStateSnapshot get() = _watched.value

    private val _prefs = MutableStateFlow(PlayerPrefs())
    val prefsFlow: StateFlow<PlayerPrefs> = _prefs.asStateFlow()
    var prefs: PlayerPrefs
        get() = _prefs.value
        set(value) {
            _prefs.value = value
            savePrefs(value)
        }

    init {
        loadAll()
    }

    private fun loadAll() {
        synchronized(lock) {
            _config.value = readConfig()
            _library.value = readLibrary()
            _progress.value = readProgress()
            _watched.value = readWatched()
            _prefs.value = readPrefs()
            subtitleSelections.clear()
            subtitleSelections.putAll(readSubtitleSelections())
        }
    }

    fun updateConfig(transform: (AppConfig) -> AppConfig) {
        synchronized(lock) {
            val next = transform(_config.value)
            _config.value = next
            saveConfig(next)
        }
    }

    fun updatePrefs(transform: (PlayerPrefs) -> PlayerPrefs) {
        synchronized(lock) {
            val next = transform(_prefs.value)
            _prefs.value = next
            savePrefs(next)
        }
    }

    fun setLibrary(items: List<MediaItem>) {
        synchronized(lock) {
            _library.value = items
            saveLibrary(items)
        }
    }

    fun updateMediaItem(updated: MediaItem) {
        synchronized(lock) {
            val next = _library.value.map { if (it.id == updated.id) updated else it }
            _library.value = next
            saveLibrary(next)
        }
    }

    /** 更换/保存 OMDb API Key 时，重置所有尚无 OMDb 评分条目的 omdbChecked，允许进详情页重新补查。 */
    fun resetEmptyOmdbChecks() {
        synchronized(lock) {
            var changed = false
            val next = _library.value.map { item ->
                val m = item.meta
                if (m != null && m.omdbChecked && m.imdbRating.isBlank() && m.rottenTomatoes.isBlank() && m.metacritic.isBlank()) {
                    changed = true
                    item.copy(meta = m.copy(omdbChecked = false))
                } else {
                    item
                }
            }
            if (changed) {
                _library.value = next
                saveLibrary(next)
            }
        }
    }

    fun findMediaItem(itemId: String): MediaItem? = _library.value.firstOrNull { it.id == itemId }

    fun saveProgress(entry: WatchProgress) {
        synchronized(lock) {
            val next = _progress.value.toMutableMap()
            next[entry.itemId] = entry
            _progress.value = next
            writeProgress(next)
        }
    }

    fun removeProgress(itemId: String) {
        synchronized(lock) {
            val next = _progress.value.toMutableMap()
            next.remove(itemId)
            _progress.value = next
            writeProgress(next)
        }
    }

    fun getProgress(itemId: String): WatchProgress? = _progress.value[itemId]

    /**
     * 标记整部本地作品已看 / 未看（按作品 TMDB id 主键、兜底键跨源共享；Emby 绝不落本地）。
     * 标已看时清除该作品（含共享同一作品主键的其他来源条目）的续播进度；标未看时不恢复旧进度。
     */
    fun markItemWatched(item: MediaItem, watched: Boolean) {
        if (WatchedKeyResolver.isEmbyItem(item)) return
        synchronized(lock) {
            val nextWatched = _watched.value.withItemMarked(item, watched)
            _watched.value = nextWatched
            writeWatched(nextWatched)
            if (watched) {
                clearResumeProgressForWorkLocked(item, matchingEpisodeKeys = null)
            }
        }
    }

    /**
     * 标记本地剧集单集已看 / 未看（剧集按集；标已看时清除匹配该集的续播进度）。
     */
    fun markEpisodeWatched(item: MediaItem, file: MediaFile, watched: Boolean) {
        if (WatchedKeyResolver.isEmbyItem(item)) return
        synchronized(lock) {
            val nextWatched = _watched.value.withEpisodeMarked(item, file, watched)
            _watched.value = nextWatched
            writeWatched(nextWatched)
            if (watched) {
                clearResumeProgressForWorkLocked(
                    item = item,
                    matchingEpisodeKeys = setOf(WatchedKeyResolver.episodeKey(file)),
                    directFid = file.fid
                )
            }
        }
    }

    /**
     * 标记本地剧集整季已看 / 未看（标已看时清除属于该季的续播进度）。
     */
    fun markSeasonWatched(item: MediaItem, season: Int, watched: Boolean) {
        if (WatchedKeyResolver.isEmbyItem(item)) return
        synchronized(lock) {
            val nextWatched = _watched.value.withSeasonMarked(item, season, watched)
            _watched.value = nextWatched
            writeWatched(nextWatched)
            if (watched) {
                val epKeys = item.files
                    .filter { (it.season ?: 1) == season }
                    .map(WatchedKeyResolver::episodeKey)
                    .toSet()
                clearResumeProgressForWorkLocked(item = item, matchingEpisodeKeys = epKeys)
            }
        }
    }

    private fun clearResumeProgressForWorkLocked(
        item: MediaItem,
        matchingEpisodeKeys: Set<String>?,
        directFid: String? = null
    ) {
        val targetKeys = WatchedKeyResolver.candidateWorkKeys(item).toSet()
        val relatedItems = buildList {
            add(item)
            for (libItem in _library.value) {
                if (libItem.id == item.id) continue
                val libKeys = WatchedKeyResolver.candidateWorkKeys(libItem)
                if (libKeys.any { it in targetKeys }) add(libItem)
            }
        }
        val nextProgress = _progress.value.toMutableMap()
        var changed = false
        for (rel in relatedItems) {
            val existing = nextProgress[rel.id] ?: continue
            val shouldRemove = if (matchingEpisodeKeys == null) {
                true
            } else {
                val matchedFile = rel.files.firstOrNull { it.fid == existing.fid }
                (directFid != null && existing.fid == directFid) ||
                    (matchedFile != null && WatchedKeyResolver.episodeKey(matchedFile) in matchingEpisodeKeys)
            }
            if (shouldRemove) {
                nextProgress.remove(rel.id)
                changed = true
            }
        }
        if (changed) {
            _progress.value = nextProgress
            writeProgress(nextProgress)
        }
    }

    /** v73：读取单文件记忆的手动字幕选择（内封/外挂/在线/无字幕）。 */
    fun getSubtitleSelection(mediaKey: String): com.quarkbox.app.player.SavedSubtitleSelection? {
        if (mediaKey.isBlank()) return null
        return synchronized(lock) { subtitleSelections[mediaKey] }
    }

    /** v73：记住用户手动切换的字幕选择（按最近更新保留最多 200 条）。 */
    fun saveSubtitleSelection(mediaKey: String, selection: com.quarkbox.app.player.SavedSubtitleSelection) {
        if (mediaKey.isBlank()) return
        synchronized(lock) {
            subtitleSelections[mediaKey] = selection
            if (subtitleSelections.size > 200) {
                val oldestKey = subtitleSelections.entries.minByOrNull { it.value.updatedAt }?.key
                if (oldestKey != null) subtitleSelections.remove(oldestKey)
            }
            writeSubtitleSelections(subtitleSelections)
        }
    }

    fun clearSubtitleSelection(mediaKey: String) {
        if (mediaKey.isBlank()) return
        synchronized(lock) {
            if (subtitleSelections.remove(mediaKey) != null) {
                writeSubtitleSelections(subtitleSelections)
            }
        }
    }

    fun clearLibrary() {
        synchronized(lock) {
            _library.value = emptyList()
            saveLibrary(emptyList())
        }
    }

    fun clearCoverCache(): Int {
        var count = 0
        coverDir.listFiles()?.forEach { f ->
            if (f.delete()) count++
        }
        return count
    }

    fun resolveCoverModel(item: MediaItem): Any? {
        if (item.coverLocal.isNotBlank()) {
            val f = File(item.coverLocal)
            if (f.exists() && f.length() > 1500) return f
        }
        val metaLocal = item.meta?.coverLocal.orEmpty()
        if (metaLocal.isNotBlank()) {
            val f = File(metaLocal)
            if (f.exists() && f.length() > 1500) return f
        }
        if (item.coverRemote.isNotBlank()) return item.coverRemote
        val metaUrl = item.meta?.coverUrl.orEmpty()
        if (metaUrl.isNotBlank()) return metaUrl
        return null
    }

    /**
     * 解析横版背景图（backdrop）。优先本地横版图 → 远程横版 URL → 回退竖版海报。
     * 返回 null 表示完全无图（调用方显示纯色兜底）。
     */
    fun resolveBackdropModel(item: MediaItem): Any? {
        val bdLocal = item.meta?.backdropLocal.orEmpty()
        if (bdLocal.isNotBlank()) {
            val f = File(bdLocal)
            if (f.exists() && f.length() > 1500) return f
        }
        val bdUrl = item.meta?.backdropUrl.orEmpty()
        if (bdUrl.isNotBlank()) return bdUrl
        // 回退：竖版海报（模糊放大由 UI 层决定）
        return resolveCoverModel(item)
    }

    fun hasLocalCover(item: MediaItem): Boolean {
        val p = item.coverLocal.ifBlank { item.meta?.coverLocal.orEmpty() }
        if (p.isBlank()) return false
        val f = File(p)
        return f.exists() && f.length() > 1500
    }

    fun getCachedSubtitleFile(fid: String, fileName: String): File? {
        val ext = fileName.substringAfterLast('.', "srt").lowercase().ifBlank { "srt" }
        val file = File(subDir, "${sha1Short(fid, 16)}.$ext")
        if (!file.exists() || file.length() == 0L) return null
        return file
    }

    fun saveSubtitleUtf8(fid: String, fileName: String, rawBytes: ByteArray): File {
        val ext = fileName.substringAfterLast('.', "srt").lowercase().ifBlank { "srt" }
        val dest = File(subDir, "${sha1Short(fid, 16)}.$ext")
        val decoded = SubtitleDecoder.decodeBytes(rawBytes)
        subDir.mkdirs()
        dest.writeText(decoded, Charsets.UTF_8)
        return dest
    }

    /* ==================== JSON Persistence ==================== */

    private fun readConfig(): AppConfig {
        val o = AppConfigStorageBridge.loadJsonWithMigration(
            prefsStore = configPrefsStore,
            prefKey = AppConfigStorageBridge.KEY_CONFIG_JSON,
            legacyFile = configFile
        ) ?: return AppConfig()
        val rootsArr = o.optJSONArray("scanRoots")
        val roots = buildList {
            if (rootsArr != null) {
                for (i in 0 until rootsArr.length()) {
                    rootsArr.optJSONObject(i)?.let { add(ScanRoot.fromJson(it)) }
                }
            }
        }
        val migratedQuarkMode = QuarkOriginalMode.migrateFromLegacy(
            if (o.has("quarkOriginalMode")) o.optString("quarkOriginalMode", "") else null
        )
        return AppConfig(
            cookies = o.optString("cookies", ""),
            user = QuarkUser.fromJson(o.optJSONObject("user")),
            member = QuarkMember.fromJson(o.optJSONObject("member")),
            cookies115 = o.optString("cookies115", ""),
            user115 = QuarkUser.fromJson(o.optJSONObject("user115")),
            member115 = QuarkMember.fromJson(o.optJSONObject("member115")),
            scanRoots = roots,
            autoMatch = o.optBoolean("autoMatch", true),
            smartIntentFilter = o.optBoolean("smartIntentFilter", true),
            preferOriginalStream = migratedQuarkMode != QuarkOriginalMode.OFF,
            quarkOriginalMode = migratedQuarkMode,
            lastScanAt = o.optLong("lastScanAt", 0L),
            sources = buildList {
                val srcArr = o.optJSONArray("sources")
                if (srcArr != null) {
                    for (i in 0 until srcArr.length()) {
                        srcArr.optJSONObject(i)?.let { add(SourceRecord.fromJson(it)) }
                    }
                }
            },
            autoSync = o.optBoolean("autoSync", true),
            foldersPickedOnce = o.optBoolean("foldersPickedOnce", false),
            sourceAliases = buildMap {
                val aliasesObj = o.optJSONObject("sourceAliases")
                if (aliasesObj != null) {
                    val keys = aliasesObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = aliasesObj.optString(k, "").trim()
                        if (v.isNotEmpty()) put(k, v)
                    }
                }
            },
            syncLogs = buildList {
                val logsArr = o.optJSONArray("syncLogs")
                if (logsArr != null) {
                    for (i in 0 until logsArr.length()) {
                        logsArr.optJSONObject(i)?.let { add(SyncLogEntry.fromJson(it)) }
                    }
                }
            },
            activeSourceId = o.optString("activeSourceId", LOCAL_LIBRARY_SOURCE_ID).ifBlank { LOCAL_LIBRARY_SOURCE_ID }
        )
    }

    private fun saveConfig(cfg: AppConfig) {
        val o = JSONObject().apply {
            put("cookies", cfg.cookies)
            if (cfg.user != null) put("user", cfg.user.toJson())
            if (cfg.member != null) put("member", cfg.member.toJson())
            put("cookies115", cfg.cookies115)
            if (cfg.user115 != null) put("user115", cfg.user115.toJson())
            if (cfg.member115 != null) put("member115", cfg.member115.toJson())
            put("scanRoots", JSONArray().apply { cfg.scanRoots.forEach { put(it.toJson()) } })
            put("autoMatch", cfg.autoMatch)
            put("smartIntentFilter", cfg.smartIntentFilter)
            val normMode = QuarkOriginalMode.normalize(cfg.quarkOriginalMode)
            put("quarkOriginalMode", normMode)
            put("preferOriginalStream", normMode != QuarkOriginalMode.OFF)
            put("lastScanAt", cfg.lastScanAt)
            put("sources", JSONArray().apply { cfg.sources.forEach { put(it.toJson()) } })
            put("autoSync", cfg.autoSync)
            put("foldersPickedOnce", cfg.foldersPickedOnce)
            if (cfg.sourceAliases.isNotEmpty()) {
                put("sourceAliases", JSONObject().apply {
                    cfg.sourceAliases.forEach { (k, v) -> put(k, v) }
                })
            }
            if (cfg.syncLogs.isNotEmpty()) {
                put("syncLogs", JSONArray().apply {
                    cfg.syncLogs.forEach { put(it.toJson()) }
                })
            }
            put("activeSourceId", cfg.activeSourceId.ifBlank { LOCAL_LIBRARY_SOURCE_ID })
        }
        AppConfigStorageBridge.saveJsonToPrefsAndBackupFile(
            prefsStore = configPrefsStore,
            prefKey = AppConfigStorageBridge.KEY_CONFIG_JSON,
            backupFile = configFile,
            json = o
        )
    }

    private fun readLibrary(): List<MediaItem> {
        val o = readJsonObject(libraryFile) ?: return emptyList()
        val arr = o.optJSONArray("items") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(MediaItem.fromJson(it)) }
            }
        }
    }

    private fun saveLibrary(items: List<MediaItem>) {
        val o = JSONObject().apply {
            put("items", JSONArray().apply { items.forEach { put(it.toJson()) } })
        }
        writeAtomic(libraryFile, o.toString())
    }

    private fun readProgress(): Map<String, WatchProgress> {
        val o = readJsonObject(progressFile) ?: return emptyMap()
        val out = LinkedHashMap<String, WatchProgress>()
        var migrated = false
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            o.optJSONObject(k)?.let { entry ->
                if (entry.optString("sourceId", "").isBlank()) {
                    migrated = true
                }
                out[k] = WatchProgress.fromJson(entry)
            }
        }
        // 旧版 progress.json 缺少 sourceId 的记录一次性迁移持久化归入自建片库
        if (migrated) {
            writeProgress(out)
        }
        return out
    }

    private fun writeProgress(map: Map<String, WatchProgress>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v.toJson()) }
        writeAtomic(progressFile, o.toString())
    }

    private fun readWatched(): WatchedStateSnapshot = WatchedStateSnapshot.fromJson(
        AppConfigStorageBridge.loadJsonWithMigration(
            prefsStore = configPrefsStore,
            prefKey = AppConfigStorageBridge.KEY_WATCHED_JSON,
            legacyFile = watchedFile
        )
    )

    private fun writeWatched(snapshot: WatchedStateSnapshot) =
        AppConfigStorageBridge.saveJsonToPrefsAndBackupFile(
            prefsStore = configPrefsStore,
            prefKey = AppConfigStorageBridge.KEY_WATCHED_JSON,
            backupFile = watchedFile,
            json = snapshot.toJson()
        )

    private fun readPrefs(): PlayerPrefs = PlayerPrefs.fromJson(
        AppConfigStorageBridge.loadJsonWithMigration(
            prefsStore = configPrefsStore,
            prefKey = AppConfigStorageBridge.KEY_PREFS_JSON,
            legacyFile = prefsFile
        )
    )

    private fun savePrefs(p: PlayerPrefs) = AppConfigStorageBridge.saveJsonToPrefsAndBackupFile(
        prefsStore = configPrefsStore,
        prefKey = AppConfigStorageBridge.KEY_PREFS_JSON,
        backupFile = prefsFile,
        json = p.toJson()
    )

    private fun readSubtitleSelections(): Map<String, com.quarkbox.app.player.SavedSubtitleSelection> {
        val o = AppConfigStorageBridge.loadJsonWithMigration(
            prefsStore = configPrefsStore,
            prefKey = AppConfigStorageBridge.KEY_SUBTITLE_SELECTIONS_JSON,
            legacyFile = subtitleSelectionsFile
        ) ?: return emptyMap()
        val out = LinkedHashMap<String, com.quarkbox.app.player.SavedSubtitleSelection>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            com.quarkbox.app.player.SavedSubtitleSelection.fromJson(o.optJSONObject(k))?.let {
                out[k] = it
            }
        }
        return out
    }

    private fun writeSubtitleSelections(map: Map<String, com.quarkbox.app.player.SavedSubtitleSelection>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v.toJson()) }
        AppConfigStorageBridge.saveJsonToPrefsAndBackupFile(
            prefsStore = configPrefsStore,
            prefKey = AppConfigStorageBridge.KEY_SUBTITLE_SELECTIONS_JSON,
            backupFile = subtitleSelectionsFile,
            json = o
        )
    }

    private fun readJsonObject(file: File): JSONObject? =
        AppConfigStorageBridge.readJsonObjectWithBackup(file)

    private fun writeAtomic(file: File, content: String) =
        AppConfigStorageBridge.writeAtomicSafe(file, content)

    companion object {
        fun sha1Short(input: String, length: Int = 14): String {
            val md = MessageDigest.getInstance("SHA-1")
            val digest = md.digest(input.toByteArray(Charsets.UTF_8))
            val hex = buildString(digest.size * 2) {
                for (b in digest) {
                    append(String.format("%02x", b))
                }
            }
            return hex.take(length)
        }
    }
}
