package com.quarkbox.app.data

import org.json.JSONArray
import org.json.JSONObject

data class QuarkUser(
    val nickname: String = "夸克用户",
    val avatar: String = "",
    val mobile: String = "",
    val memberType: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("nickname", nickname)
        put("avatar", avatar)
        put("mobile", mobile)
        put("memberType", memberType)
    }

    companion object {
        fun fromJson(o: JSONObject?): QuarkUser? {
            if (o == null) return null
            return QuarkUser(
                nickname = o.optString("nickname", "夸克用户"),
                avatar = o.optString("avatar", ""),
                mobile = o.optString("mobile", ""),
                memberType = o.optString("memberType", "")
            )
        }
    }
}

data class QuarkMember(
    val memberType: String = "",
    val totalCapacity: Long = 0L,
    val useCapacity: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("memberType", memberType)
        put("totalCapacity", totalCapacity)
        put("useCapacity", useCapacity)
    }

    companion object {
        fun fromJson(o: JSONObject?): QuarkMember? {
            if (o == null) return null
            return QuarkMember(
                memberType = o.optString("memberType", ""),
                totalCapacity = o.optLong("totalCapacity", 0L),
                useCapacity = o.optLong("useCapacity", 0L)
            )
        }
    }
}

data class ScanRoot(
    val fid: String = "0",
    val name: String = "全部文件",
    val path: String = "/",
    val provider: String = "quark", // "quark" | "115"
    // H26：文件夹归类（"" = 自动识别；"movie" | "tv" | "anime"）
    val category: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("fid", fid)
        put("name", name)
        put("path", path)
        put("provider", provider)
        if (category.isNotBlank()) put("category", category)
    }

    companion object {
        fun fromJson(o: JSONObject): ScanRoot = ScanRoot(
            fid = o.optString("fid", "0"),
            name = o.optString("name", "全部文件"),
            path = o.optString("path", "/"),
            provider = o.optString("provider", "quark").ifBlank { "quark" },
            category = o.optString("category", "")
        )
    }
}

/**
 * H26：来源记录（SMB / WebDAV / FTP 本轮仅保存为「待接入」记录，不建立真实连接）。
 * 口令绝不写入本记录、不进 config.json、不进日志：只经 [SourceCredentialStore] 用 Keystore AES/GCM 加密存本机。
 */
data class SourceRecord(
    val id: String = "",
    val type: String = "smb", // "smb" | "webdav" | "ftp" | "emby"
    val name: String = "",
    val remark: String = "",
    val host: String = "",
    val port: Int = 445,
    val sharePath: String = "",
    val username: String = "",
    val status: String = "pending", // "pending"（待接入） | "connected"（已验证连通）
    val certFingerprint: String = "",
    val embyUserId: String = "",
    val embyServerId: String = "",
    val hiddenViewIds: List<String> = emptyList(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type)
        put("name", name)
        put("remark", remark)
        put("host", host)
        put("port", port)
        if (sharePath.isNotBlank()) put("sharePath", sharePath)
        put("username", username)
        put("status", status)
        if (certFingerprint.isNotBlank()) put("certFingerprint", certFingerprint)
        if (embyUserId.isNotBlank()) put("embyUserId", embyUserId)
        if (embyServerId.isNotBlank()) put("embyServerId", embyServerId)
        if (hiddenViewIds.isNotEmpty()) {
            put("hiddenViewIds", JSONArray().apply { hiddenViewIds.forEach { put(it) } })
        }
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
    }

    companion object {
        fun fromJson(o: JSONObject): SourceRecord = SourceRecord(
            id = o.optString("id", ""),
            type = o.optString("type", "smb"),
            name = o.optString("name", ""),
            remark = o.optString("remark", ""),
            host = o.optString("host", ""),
            port = o.optInt("port", defaultPortFor(o.optString("type", "smb"))),
            sharePath = o.optString("sharePath", ""),
            username = o.optString("username", ""),
            status = o.optString("status", "pending"),
            certFingerprint = o.optString("certFingerprint", ""),
            embyUserId = o.optString("embyUserId", ""),
            embyServerId = o.optString("embyServerId", ""),
            hiddenViewIds = o.optJSONArray("hiddenViewIds")?.let { arr ->
                buildList {
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i, "").trim()
                        if (v.isNotEmpty()) add(v)
                    }
                }
            } ?: emptyList(),
            createdAt = o.optLong("createdAt", 0L),
            updatedAt = o.optLong("updatedAt", 0L)
        )

        fun defaultPortFor(type: String): Int = when (type.lowercase()) {
            "smb" -> 445
            "ftp" -> 21
            "webdav" -> 443
            "emby" -> 8096
            else -> 0
        }
    }
}

/** 同步历史日志条目（仅记录真实同步事件） */
data class SyncLogEntry(
    val timestamp: Long = 0L,
    val phase: String = "done", // done | error | cancelled
    val summary: String = "",
    val itemCount: Int = 0,
    val error: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("timestamp", timestamp)
        put("phase", phase)
        put("summary", summary)
        put("itemCount", itemCount)
        if (error.isNotBlank()) put("error", error)
    }

    companion object {
        fun fromJson(o: JSONObject): SyncLogEntry = SyncLogEntry(
            timestamp = o.optLong("timestamp", 0L),
            phase = o.optString("phase", "done"),
            summary = o.optString("summary", ""),
            itemCount = o.optInt("itemCount", 0),
            error = o.optString("error", "")
        )
    }
}

object QuarkOriginalMode {
    const val OFF = "off"
    const val PREFER = "prefer"
    const val ONLY = "only"
    const val DEFAULT = PREFER

    val VALID_MODES = setOf(OFF, PREFER, ONLY)

    fun normalize(raw: String?): String =
        raw?.trim()?.lowercase()?.takeIf { it in VALID_MODES } ?: DEFAULT

    /**
     * 老配置迁移：缺失 quarkOriginalMode 字段时统一落到「优先原画（失败可见降级）」("prefer")，
     * 避免老用户落到关闭；仅当已显式保存有效模式时保留原值。
     */
    fun migrateFromLegacy(rawMode: String?): String =
        rawMode?.trim()?.lowercase()?.takeIf { it in VALID_MODES } ?: DEFAULT
}

data class AppConfig(
    val cookies: String = "",
    val user: QuarkUser? = null,
    val member: QuarkMember? = null,
    val cookies115: String = "",
    val user115: QuarkUser? = null,
    val member115: QuarkMember? = null,
    val scanRoots: List<ScanRoot> = emptyList(),
    val autoMatch: Boolean = true,
    val smartIntentFilter: Boolean = true,
    val preferOriginalStream: Boolean = true,
    val quarkOriginalMode: String = QuarkOriginalMode.DEFAULT,
    val lastScanAt: Long = 0L,
    // H26 资源库改版第一期
    val sources: List<SourceRecord> = emptyList(),
    val autoSync: Boolean = true,
    val foldersPickedOnce: Boolean = false,
    // 资源库 Step 3：来源显示重命名映射（provider -> 自定义显示名）
    val sourceAliases: Map<String, String> = emptyMap(),
    // 资源库 Step 3：真实同步日志（最多保留最近 10 条）
    val syncLogs: List<SyncLogEntry> = emptyList(),
    // Emby + NAS 多来源：当前首页选中的来源 ID（默认自建片库）
    val activeSourceId: String = LOCAL_LIBRARY_SOURCE_ID
)

data class MediaQuality(
    val resolution: String = "",
    val source: String = "",
    val hdr: Boolean = false,
    val codec: String = "",
    val label: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("resolution", resolution)
        put("source", source)
        put("hdr", hdr)
        put("codec", codec)
        put("label", label)
    }

    companion object {
        fun fromJson(o: JSONObject?): MediaQuality {
            if (o == null) return MediaQuality()
            return MediaQuality(
                resolution = o.optString("resolution", ""),
                source = o.optString("source", ""),
                hdr = o.optBoolean("hdr", false),
                codec = o.optString("codec", ""),
                label = o.optString("label", "")
            )
        }
    }
}

data class MediaFile(
    val fid: String,
    val name: String,
    val path: String = "",
    val size: Long = 0L,
    val durationMs: Long = 0L,
    val season: Int? = null,
    val episode: Int? = null,
    val quality: MediaQuality = MediaQuality(),
    val ext: String = "",
    val updatedAt: Long = 0L,
    val provider: String = "quark",
    val pickCode: String = "",
    // Memory-only Emby server media sources, chapters & server watched status for detail view (never serialized to library.json)
    val embyMediaSources: List<EmbyMediaSourceInfo> = emptyList(),
    val embyChapters: List<EmbyChapterInfo> = emptyList(),
    val embyPlayed: Boolean = false,
    val embySeasonId: String = ""
) {
    fun displayEpisodeLabel(index: Int): String {
        return when {
            season != null && episode != null -> "S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"
            episode != null -> "第 $episode 集"
            else -> "第 ${index + 1} 集"
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("fid", fid)
        put("name", name)
        put("path", path)
        put("size", size)
        if (durationMs > 0L) put("durationMs", durationMs)
        if (season != null) put("season", season)
        if (episode != null) put("episode", episode)
        put("quality", quality.toJson())
        put("ext", ext)
        put("updatedAt", updatedAt)
        put("provider", provider)
        if (pickCode.isNotBlank()) put("pickCode", pickCode)
    }

    companion object {
        fun fromJson(o: JSONObject): MediaFile = MediaFile(
            fid = o.optString("fid", ""),
            name = o.optString("name", ""),
            path = o.optString("path", ""),
            size = o.optLong("size", 0L),
            durationMs = o.optLong("durationMs", 0L),
            season = if (o.has("season") && !o.isNull("season")) o.optInt("season") else null,
            episode = if (o.has("episode") && !o.isNull("episode")) o.optInt("episode") else null,
            quality = MediaQuality.fromJson(o.optJSONObject("quality")),
            ext = o.optString("ext", ""),
            updatedAt = o.optLong("updatedAt", 0L),
            provider = o.optString("provider", "quark").ifBlank { "quark" },
            pickCode = o.optString("pickCode", "")
        )
    }
}

data class SubtitleTrack(
    val fid: String = "",
    val name: String = "",
    val ext: String = "srt",
    val isDefault: Boolean = false,
    val localPath: String = "",
    val provider: String = "quark",
    val pickCode: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("fid", fid)
        put("name", name)
        put("ext", ext)
        put("isDefault", isDefault)
        put("localPath", localPath)
        put("provider", provider)
        if (pickCode.isNotBlank()) put("pickCode", pickCode)
    }

    companion object {
        fun fromJson(o: JSONObject): SubtitleTrack = SubtitleTrack(
            fid = o.optString("fid", ""),
            name = o.optString("name", ""),
            ext = o.optString("ext", "srt"),
            isDefault = o.optBoolean("isDefault", false),
            localPath = o.optString("localPath", ""),
            provider = o.optString("provider", "quark").ifBlank { "quark" },
            pickCode = o.optString("pickCode", "")
        )
    }
}

data class MediaMeta(
    val doubanId: String = "",
    val isTv: Boolean = false,
    val title: String = "",
    val originalTitle: String = "",
    val year: Int? = null,
    val rating: Double = 0.0,
    val ratingCount: Int = 0,
    val genres: List<String> = emptyList(),
    val countries: List<String> = emptyList(),
    val intro: String = "",
    // H20：简介来源语言标记（"" 未按新规则检查 / "tmdb:zh-CN" 等回退结果 / "none" 已确认各语言均无简介）
    val introLang: String = "",
    val coverUrl: String = "",
    val coverLocal: String = "",
    val backdropUrl: String = "",
    val backdropLocal: String = "",
    val clearLogoUrl: String = "",
    val clearLogoLocal: String = "",
    val directors: List<String> = emptyList(),
    val actors: List<String> = emptyList(),
    val durations: List<String> = emptyList(),
    val episodesCount: Int = 0,
    val tmdbId: Int = 0,
    // H21：外部评分（OMDb，按 TMDB 提供的 IMDb ID 查询；存本地，查过不重复消耗额度）
    val imdbId: String = "",
    val imdbRating: String = "",
    val rottenTomatoes: String = "",
    val metacritic: String = "",
    // 是否已向 OMDb 查过（含明确无评分/找不到；网络失败/Key 无效不置位，便于之后重试）
    val omdbChecked: Boolean = false,
    val detailLoaded: Boolean = false,
    val source: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("doubanId", doubanId)
        put("isTv", isTv)
        put("title", title)
        put("originalTitle", originalTitle)
        if (year != null) put("year", year)
        put("rating", rating)
        put("ratingCount", ratingCount)
        put("genres", JSONArray(genres))
        put("countries", JSONArray(countries))
        put("intro", intro)
        put("introLang", introLang)
        put("coverUrl", coverUrl)
        put("coverLocal", coverLocal)
        put("backdropUrl", backdropUrl)
        put("backdropLocal", backdropLocal)
        put("clearLogoUrl", clearLogoUrl)
        put("clearLogoLocal", clearLogoLocal)
        put("directors", JSONArray(directors))
        put("actors", JSONArray(actors))
        put("durations", JSONArray(durations))
        put("episodesCount", episodesCount)
        if (tmdbId > 0) put("tmdbId", tmdbId)
        if (imdbId.isNotBlank()) put("imdbId", imdbId)
        if (imdbRating.isNotBlank()) put("imdbRating", imdbRating)
        if (rottenTomatoes.isNotBlank()) put("rottenTomatoes", rottenTomatoes)
        if (metacritic.isNotBlank()) put("metacritic", metacritic)
        if (omdbChecked) put("omdbChecked", true)
        put("detailLoaded", detailLoaded)
        put("source", source)
    }

    companion object {
        fun fromJson(o: JSONObject?): MediaMeta? {
            if (o == null) return null
            return MediaMeta(
                doubanId = o.optString("doubanId", ""),
                isTv = o.optBoolean("isTv", false),
                title = o.optString("title", ""),
                originalTitle = o.optString("originalTitle", ""),
                year = if (o.has("year") && !o.isNull("year")) o.optInt("year") else null,
                rating = o.optDouble("rating", 0.0),
                ratingCount = o.optInt("ratingCount", 0),
                genres = o.optJSONArray("genres").toStringList(),
                countries = o.optJSONArray("countries").toStringList(),
                intro = o.optString("intro", ""),
                introLang = o.optString("introLang", ""),
                coverUrl = o.optString("coverUrl", ""),
                coverLocal = o.optString("coverLocal", ""),
                backdropUrl = o.optString("backdropUrl", ""),
                backdropLocal = o.optString("backdropLocal", ""),
                clearLogoUrl = o.optString("clearLogoUrl", ""),
                clearLogoLocal = o.optString("clearLogoLocal", ""),
                directors = o.optJSONArray("directors").toStringList(),
                actors = o.optJSONArray("actors").toStringList(),
                durations = o.optJSONArray("durations").toStringList(),
                episodesCount = o.optInt("episodesCount", 0),
                tmdbId = o.optInt("tmdbId", 0),
                imdbId = o.optString("imdbId", ""),
                // H21：只接受合法格式，兼容清洗旧版本可能写入的 "N/A" 残值
                imdbRating = o.optString("imdbRating", "").takeIf { Regex("""^\d+(\.\d+)?$""").matches(it) } ?: "",
                rottenTomatoes = o.optString("rottenTomatoes", "").takeIf { Regex("""^\d{1,3}%$""").matches(it) } ?: "",
                metacritic = o.optString("metacritic", "").takeIf { Regex("""^\d{1,3}$""").matches(it) } ?: "",
                omdbChecked = o.optBoolean("omdbChecked", false),
                detailLoaded = o.optBoolean("detailLoaded", false),
                source = o.optString("source", "")
            )
        }
    }
}

data class MediaItem(
    val id: String,
    val key: String,
    val kind: String, // "movie" | "tv"
    val category: String = "", // "movie" | "tv" | "anime" | "documentary" | "variety"
    val title: String,
    val rawTitle: String = "", // Clean local title before metadata override (plus optional English alias)
    val altTitle: String = "", // Extracted English / secondary title alias for smarter matching
    val year: Int? = null,
    val season: Int? = null,
    val addedAt: Long = 0L,
    val updatedAt: Long = 0L,
    val sourceRootName: String = "",
    val sourcePath: String = "",
    val defaultFid: String = "",
    val files: List<MediaFile> = emptyList(),
    val subtitles: List<SubtitleTrack> = emptyList(),
    val defaultSubtitle: String = "",
    val coverLocal: String = "",
    val coverRemote: String = "",
    val meta: MediaMeta? = null,
    val provider: String = "quark",
    val manualLocked: Boolean = false,
    // Memory-only Emby detail payload & server watched flag loaded on demand (never serialized to library.json)
    val embyDetail: EmbyMediaDetail? = null,
    val embyPlayed: Boolean = false
) {
    val isTv: Boolean get() = kind == "tv"
    val effectiveCategory: String
        get() = when {
            category.isNotBlank() -> category
            meta?.genres?.any { it.contains("动画") || it.contains("动漫") } == true -> "anime"
            meta?.genres?.any { it.contains("纪录") } == true -> "documentary"
            meta?.genres?.any { it.contains("真人秀") || it.contains("脱口秀") || it.contains("综艺") } == true -> "variety"
            isTv -> "tv"
            else -> "movie"
        }
    val rating: Double get() = meta?.rating ?: 0.0
    val bestQuality: MediaQuality get() = files.firstOrNull()?.quality ?: MediaQuality()
    val has4K: Boolean get() = files.any { it.quality.resolution == "4K" }
    val hasHdr: Boolean get() = files.any { it.quality.hdr }
    /** 透明标题 logo 本地路径（Hero 艺术字标题），无则回退普通文字标题 */
    val clearLogoPath: String get() = meta?.clearLogoLocal.orEmpty()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("key", key)
        put("kind", kind)
        put("category", category)
        put("title", title)
        put("rawTitle", rawTitle)
        put("altTitle", altTitle)
        if (year != null) put("year", year)
        if (season != null) put("season", season)
        put("addedAt", addedAt)
        put("updatedAt", updatedAt)
        put("sourceRootName", sourceRootName)
        put("sourcePath", sourcePath)
        put("defaultFid", defaultFid)
        put("files", JSONArray().apply { files.forEach { put(it.toJson()) } })
        put("subtitles", JSONArray().apply { subtitles.forEach { put(it.toJson()) } })
        put("defaultSubtitle", defaultSubtitle)
        put("coverLocal", coverLocal)
        put("coverRemote", coverRemote)
        put("provider", provider)
        put("manualLocked", manualLocked)
        if (meta != null) put("meta", meta.toJson())
    }

    companion object {
        fun fromJson(o: JSONObject): MediaItem {
            val filesArr = o.optJSONArray("files")
            val files = buildList {
                if (filesArr != null) {
                    for (i in 0 until filesArr.length()) {
                        filesArr.optJSONObject(i)?.let { add(MediaFile.fromJson(it)) }
                    }
                }
            }
            val subsArr = o.optJSONArray("subtitles")
            val subs = buildList {
                if (subsArr != null) {
                    for (i in 0 until subsArr.length()) {
                        subsArr.optJSONObject(i)?.let { add(SubtitleTrack.fromJson(it)) }
                    }
                }
            }
            return MediaItem(
                id = o.optString("id", ""),
                key = o.optString("key", ""),
                kind = o.optString("kind", "movie"),
                category = o.optString("category", ""),
                title = o.optString("title", ""),
                rawTitle = o.optString("rawTitle", ""),
                altTitle = o.optString("altTitle", ""),
                year = if (o.has("year") && !o.isNull("year")) o.optInt("year") else null,
                season = if (o.has("season") && !o.isNull("season")) o.optInt("season") else null,
                addedAt = o.optLong("addedAt", 0L),
                updatedAt = o.optLong("updatedAt", 0L),
                sourceRootName = o.optString("sourceRootName", ""),
                sourcePath = o.optString("sourcePath", ""),
                defaultFid = o.optString("defaultFid", files.firstOrNull()?.fid ?: ""),
                files = files,
                subtitles = subs,
                defaultSubtitle = o.optString("defaultSubtitle", ""),
                coverLocal = o.optString("coverLocal", ""),
                coverRemote = o.optString("coverRemote", ""),
                meta = MediaMeta.fromJson(o.optJSONObject("meta")),
                provider = o.optString("provider", "quark").ifBlank { "quark" },
                manualLocked = o.optBoolean("manualLocked", false)
            )
        }
    }
}

data class WatchProgress(
    val itemId: String,
    val fid: String,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis(),
    val episodeLabel: String = "",
    val sourceId: String = LOCAL_LIBRARY_SOURCE_ID
) {
    val fraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val isCompleted: Boolean
        get() = durationMs > 0L && PlaybackWatchedPolicy.isAtOrPastThreshold(positionMs, durationMs)

    fun toJson(): JSONObject = JSONObject().apply {
        put("itemId", itemId)
        put("fid", fid)
        put("positionMs", positionMs)
        put("durationMs", durationMs)
        put("updatedAt", updatedAt)
        put("episodeLabel", episodeLabel)
        put("sourceId", sourceId.ifBlank { LOCAL_LIBRARY_SOURCE_ID })
    }

    companion object {
        fun fromJson(o: JSONObject): WatchProgress = WatchProgress(
            itemId = o.optString("itemId", ""),
            fid = o.optString("fid", ""),
            positionMs = o.optLong("positionMs", 0L),
            durationMs = o.optLong("durationMs", 0L),
            updatedAt = o.optLong("updatedAt", 0L),
            episodeLabel = o.optString("episodeLabel", ""),
            sourceId = o.optString("sourceId", LOCAL_LIBRARY_SOURCE_ID).ifBlank { LOCAL_LIBRARY_SOURCE_ID }
        )

        fun filterContinueWatching(
            progressMap: Map<String, WatchProgress>,
            activeSourceId: String,
            validItemIds: Set<String>,
            limit: Int = 12
        ): List<WatchProgress> {
            val normSource = activeSourceId.ifBlank { LOCAL_LIBRARY_SOURCE_ID }
            return progressMap.values
                .filter {
                    it.sourceId.ifBlank { LOCAL_LIBRARY_SOURCE_ID } == normSource &&
                        it.positionMs > 10_000L &&
                        !it.isCompleted &&
                        it.itemId in validItemIds
                }
                .sortedByDescending { it.updatedAt }
                .take(limit)
        }
    }
}

data class PlayerPrefs(
    val preferredResolution: String = "auto", // auto | 4k | 2k | super | high | normal | low | original
    val subtitleSizeSp: Float = 26f,          // 18..48 step 2, default 26
    val subtitleColor: String = SUBTITLE_COLOR_ORIGINAL, // original | white | yellow | cyan | gray
    val subtitleFont: String = "sans",        // sans | bold | serif | mono
    val subtitleBgOpacity: Float = 0.55f,
    val autoPlayNext: Boolean = true,
    val defaultSpeed: Float = 1.0f,
    val autoLandscapeOnPhone: Boolean = true,
    val playerProgressAlwaysOn: Boolean = false, // H11：播放页进度条常显
    val appIcon: String = AppIcon.DEFAULT.id, // H27：应用图标（默认 graphite_white；老配置缺字段时回落默认，不重置已选值）
    val bilingualEnZh: Boolean = false, // 英中字幕：英文上 1.0x / 中文下 0.75x；关闭保持原行序与原字号比例
    val bilingualZhColor: String = SUBTITLE_COLOR_ORIGINAL, // 双语中文独立颜色（独立于英中开关）
    val bilingualEnColor: String = SUBTITLE_COLOR_ORIGINAL, // 双语英文独立颜色（独立于英中开关）
    val quarkProxyEnabled: Boolean = true, // 夸克原画分段加速（本地多连接 Range 代理），默认开，老配置迁移默认开
    val audioPassthroughMode: String = AUDIO_PASSTHROUGH_AUTO, // HDMI/HAL 标准音频直通：auto | force_eac3 | off
    val bufferTier: String = com.quarkbox.app.player.BufferTier.DEFAULT.id, // 四档缓冲：standard | enhanced | large | extreme
    val hideWatched: Boolean = false // 分类海报墙隐藏已看影片（持久化，默认关闭）
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("preferredResolution", preferredResolution)
        put("subtitleSizeSp", subtitleSizeSp.toDouble())
        put("subtitleColor", subtitleColor)
        put("subtitleFont", subtitleFont)
        put("subtitleBgOpacity", subtitleBgOpacity.toDouble())
        put("autoPlayNext", autoPlayNext)
        put("defaultSpeed", defaultSpeed.toDouble())
        put("autoLandscapeOnPhone", autoLandscapeOnPhone)
        put("playerProgressAlwaysOn", playerProgressAlwaysOn)
        put("appIcon", appIcon)
        put("bilingualEnZh", bilingualEnZh)
        put("bilingualZhColor", bilingualZhColor)
        put("bilingualEnColor", bilingualEnColor)
        put("quarkProxyEnabled", quarkProxyEnabled)
        put("audioPassthroughMode", normalizeAudioPassthroughMode(audioPassthroughMode))
        put("bufferTier", com.quarkbox.app.player.BufferTier.normalizeId(bufferTier))
        put("hideWatched", hideWatched)
    }

    companion object {
        const val MIN_SUBTITLE_SIZE_SP = 18f
        const val MAX_SUBTITLE_SIZE_SP = 48f
        const val DEFAULT_SUBTITLE_SIZE_SP = 26f
        const val SUBTITLE_SIZE_STEP_SP = 2f
        const val SUBTITLE_COLOR_ORIGINAL = "original"
        const val AUDIO_PASSTHROUGH_AUTO = "auto"
        const val AUDIO_PASSTHROUGH_FORCE_EAC3 = "force_eac3"
        const val AUDIO_PASSTHROUGH_OFF = "off"

        val VALID_SUBTITLE_COLORS = setOf(SUBTITLE_COLOR_ORIGINAL, "white", "yellow", "cyan", "gray")
        val VALID_SUBTITLE_FONTS = setOf("sans", "bold", "serif", "mono")
        val VALID_AUDIO_PASSTHROUGH_MODES = setOf(
            AUDIO_PASSTHROUGH_AUTO,
            AUDIO_PASSTHROUGH_FORCE_EAC3,
            AUDIO_PASSTHROUGH_OFF
        )

        fun normalizeSubtitleSize(raw: Float): Float =
            raw.coerceIn(MIN_SUBTITLE_SIZE_SP, MAX_SUBTITLE_SIZE_SP)

        fun normalizeSubtitleColor(raw: String?): String =
            raw?.lowercase()?.takeIf { it in VALID_SUBTITLE_COLORS } ?: SUBTITLE_COLOR_ORIGINAL

        fun normalizeSubtitleFont(raw: String?): String =
            raw?.lowercase()?.takeIf { it in VALID_SUBTITLE_FONTS } ?: "sans"

        fun normalizeAudioPassthroughMode(raw: String?): String =
            raw?.trim()?.lowercase()?.takeIf { it in VALID_AUDIO_PASSTHROUGH_MODES } ?: AUDIO_PASSTHROUGH_AUTO

        fun fromJson(o: JSONObject?): PlayerPrefs {
            if (o == null) return PlayerPrefs()
            return PlayerPrefs(
                preferredResolution = o.optString("preferredResolution", "auto"),
                subtitleSizeSp = normalizeSubtitleSize(
                    o.optDouble("subtitleSizeSp", DEFAULT_SUBTITLE_SIZE_SP.toDouble()).toFloat()
                ),
                subtitleColor = normalizeSubtitleColor(o.optString("subtitleColor", SUBTITLE_COLOR_ORIGINAL)),
                subtitleFont = normalizeSubtitleFont(o.optString("subtitleFont", "sans")),
                subtitleBgOpacity = o.optDouble("subtitleBgOpacity", 0.55).toFloat(),
                autoPlayNext = o.optBoolean("autoPlayNext", true),
                defaultSpeed = o.optDouble("defaultSpeed", 1.0).toFloat(),
                autoLandscapeOnPhone = o.optBoolean("autoLandscapeOnPhone", true),
                playerProgressAlwaysOn = o.optBoolean("playerProgressAlwaysOn", false),
                appIcon = AppIcon.fromId(o.optString("appIcon", AppIcon.DEFAULT.id)).id,
                bilingualEnZh = o.optBoolean("bilingualEnZh", false),
                bilingualZhColor = normalizeSubtitleColor(o.optString("bilingualZhColor", SUBTITLE_COLOR_ORIGINAL)),
                bilingualEnColor = normalizeSubtitleColor(o.optString("bilingualEnColor", SUBTITLE_COLOR_ORIGINAL)),
                quarkProxyEnabled = o.optBoolean("quarkProxyEnabled", true),
                audioPassthroughMode = normalizeAudioPassthroughMode(
                    o.optString("audioPassthroughMode", AUDIO_PASSTHROUGH_AUTO)
                ),
                bufferTier = com.quarkbox.app.player.BufferTier.normalizeId(
                    o.optString("bufferTier", com.quarkbox.app.player.BufferTier.DEFAULT.id)
                ),
                hideWatched = o.optBoolean("hideWatched", false)
            )
        }
    }
}

data class QuarkFileEntry(
    val fid: String,
    val name: String,
    val size: Long = 0L,
    val durationMs: Long = 0L,
    val isDir: Boolean = false,
    val category: Int = 0,
    val updatedAt: Long = 0L,
    val path: String = "",
    val provider: String = "quark",
    val pickCode: String = ""
)

data class VideoVariant(
    val resolution: String, // original | 4k | 2k | super | high | normal | low
    val url: String,
    val width: Int = 0,
    val height: Int = 0,
    val durationSec: Double = 0.0,
    val size: Long = 0L,
    val format: String = "",
    val codec: String = "",
    val audioCodec: String = "",
    val bitrate: Long = 0L,
    val userAgent: String = "",
    val cookie: String = "",
    val referer: String = "",
    val customLabel: String = "",
    val customBadge: String = "",
    val mediaSourceId: String = "",
    val isTranscode: Boolean = false
) {
    val label: String
        get() = customLabel.ifBlank {
            when (resolution.lowercase()) {
                "4k" -> "4K 超高清"
                "2k" -> "2K 蓝光"
                "super" -> "1080P 超清"
                "high" -> "720P 高清"
                "normal" -> "标清"
                "low" -> "流畅"
                "original", "raw" -> "原画直链"
                else -> resolution.uppercase()
            }
        }

    val shortBadge: String
        get() = customBadge.ifBlank {
            when (resolution.lowercase()) {
                "4k" -> "4K"
                "2k" -> "2K"
                "super" -> "超清"
                "high" -> "高清"
                "normal" -> "标清"
                "low" -> "流畅"
                "original", "raw" -> "原画"
                else -> resolution.uppercase()
            }
        }

    val techSpec: String
        get() {
            if (resolution.equals("original", true) || resolution.equals("raw", true)) {
                return "含内嵌字幕 · 多音轨 · 杜比视界"
            }
            return buildList {
                if (width > 0 && height > 0) add("${width}×${height}")
                if (codec.isNotBlank()) add(codec.uppercase())
                if (format.isNotBlank()) add(format.uppercase())
            }.joinToString(" · ")
        }
}

data class PlayStreamInfo(
    val fid: String,
    val selected: VideoVariant,
    val all: List<VideoVariant>,
    val defaultResolution: String = "",
    val expiresAt: Long = 0L,
    val degradedFromOriginal: Boolean = false
)

data class MetaSearchResult(
    val id: String,
    val title: String,
    val originalTitle: String = "",
    val year: Int? = null,
    val img: String = "",
    val isTv: Boolean = false,
    val rating: Double = 0.0,
    val ratingCount: Int = 0,
    val genres: List<String> = emptyList(),
    val countries: List<String> = emptyList(),
    val intro: String = "",
    val directors: List<String> = emptyList(),
    val actors: List<String> = emptyList(),
    val durations: List<String> = emptyList(),
    val episodesCount: Int = 0,
    val source: String = ""
)

data class ScanProgressState(
    val running: Boolean = false,
    val phase: String = "idle", // idle | scanning | parsing | metadata | done | cancelled | error
    val message: String = "",
    val filesFound: Int = 0,
    val filteredNoiseCount: Int = 0,
    val itemsTotal: Int = 0,
    val metadataDone: Int = 0,
    val metadataTotal: Int = 0,
    val error: String = "",
    // H22：任务类型（sync = 同步资源/刮削，posters = 更新海报）与当前正在处理的条目名，
    // 供进度卡显示「进度条 + 当前项 + 数量（如 23/120）」，全部来自真实任务状态
    val task: String = "sync",
    val currentItem: String = "",
    // H26：目录队列真实计数（已列目录 / 仍在队列中的目录），供资源库分类行显示「正在同步 N%」
    val dirsDone: Int = 0,
    val dirsPending: Int = 0,
    // H26：本次同步针对的分类（movie / tv / anime / all），资源库分类行据此高亮「同步中」
    val scanCategory: String = "all"
) {
    val progressFraction: Float?
        get() = when {
            phase == "metadata" && metadataTotal > 0 -> (metadataDone.toFloat() / metadataTotal.toFloat()).coerceIn(0f, 1f)
            else -> null
        }

    /**
     * H26：资源库分类行的真实同步百分比（阶段内真实计数，不伪造）：
     *  - 扫描/解析阶段：已列完目录 / (已列完 + 队列中待列目录)；
     *  - 匹配阶段：已匹配条目 / 待匹配条目总数。
     * 无真实计数时返回 null（调用方只显示「正在同步…」）。
     */
    val rowProgressFraction: Float?
        get() = when {
            !running -> null
            phase == "metadata" && metadataTotal > 0 ->
                (metadataDone.toFloat() / metadataTotal.toFloat()).coerceIn(0f, 1f)
            (phase == "scanning" || phase == "parsing") && (dirsDone + dirsPending) > 0 ->
                (dirsDone.toFloat() / (dirsDone + dirsPending).toFloat()).coerceIn(0f, 1f)
            else -> null
        }
}

data class QrSessionInfo(
    val token: String,
    val qrUrl: String,
    val expiresAt: Long
)

data class QrPollResult(
    val status: String, // waiting | success | expired | failed
    val message: String
)

fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    return buildList {
        for (i in 0 until length()) {
            val s = optString(i, "").trim()
            if (s.isNotEmpty()) add(s)
        }
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    val tb = gb / 1024.0
    return when {
        tb >= 1.0 -> String.format("%.2f TB", tb)
        gb >= 1.0 -> String.format("%.2f GB", gb)
        mb >= 1.0 -> String.format("%.1f MB", mb)
        else -> String.format("%.0f KB", kb)
    }
}

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) {
        String.format("%d:%02d:%02d", h, m, s)
    } else {
        String.format("%02d:%02d", m, s)
    }
}
