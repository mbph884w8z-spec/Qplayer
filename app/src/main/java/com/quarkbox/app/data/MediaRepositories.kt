package com.quarkbox.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import java.util.concurrent.ConcurrentHashMap

data class MediaCastUi(
    val name: String,
    val role: String = "",
    val avatarUrl: String = ""
)

/**
 * 跨来源统一 UI 展示模型（自建片库与各 Emby 服务器共用，但底层存储严格隔离）。
 */
data class MediaItemUi(
    val id: String,
    val sourceId: String,
    val sourceType: SourceType,
    val title: String,
    val originalTitle: String = "",
    val year: Int? = null,
    val kind: String = "movie", // "movie" | "tv"
    val category: String = "movie", // "movie" | "tv" | "anime" | "documentary"
    val rating: Double = 0.0,
    val criticRating: Double = 0.0,
    val overview: String = "",
    val genres: List<String> = emptyList(),
    val directors: List<String> = emptyList(),
    val actors: List<String> = emptyList(),
    val cast: List<MediaCastUi> = emptyList(),
    val posterModel: Any? = null,
    val backdropModel: Any? = null,
    val clearLogoModel: Any? = null,
    val resolutionLabel: String = "",
    val isHdr: Boolean = false,
    val runtimeMs: Long = 0L,
    val addedAt: Long = 0L,
    val viewId: String = "",
    val embyItemId: String = "",
    val playbackPositionMs: Long = 0L,
    val lastPlayedAt: Long = 0L,
    val episodeLabel: String = "",
    val localMediaItem: MediaItem? = null,
    val embyDetail: EmbyMediaDetail? = null
)

/**
 * 刮削隔离守卫：Emby 来源严禁进入任何本地扫描 / 豆瓣 / TMDB / OMDb 刮削入口。
 */
object ScrapingGuard {

    fun canRunLocalScraping(sourceType: SourceType): Boolean = sourceType != SourceType.EMBY

    fun canRunLocalScraping(provider: String): Boolean =
        canRunLocalScraping(sourceTypeFromProvider(provider))

    fun filterLocalScanRoots(roots: List<ScanRoot>): List<ScanRoot> =
        roots.filter { canRunLocalScraping(it.provider) }
}

/**
 * 自建片库只读仓库（映射本地 `library.json`，不包含任何 Emby 条目）。
 */
class LocalMediaRepository(private val store: AppStore) {

    fun observeItems() = store.libraryFlow.map { list -> list.map(::toUi) }

    fun toUi(item: MediaItem): MediaItemUi = MediaItemUi(
        id = item.id,
        sourceId = LOCAL_LIBRARY_SOURCE_ID,
        sourceType = sourceTypeFromProvider(item.provider),
        title = item.title,
        originalTitle = item.meta?.originalTitle.orEmpty(),
        year = item.year,
        kind = item.kind,
        category = item.effectiveCategory,
        rating = item.rating,
        overview = item.meta?.intro.orEmpty(),
        genres = item.meta?.genres.orEmpty(),
        directors = item.meta?.directors.orEmpty(),
        actors = item.meta?.actors.orEmpty(),
        cast = emptyList(),
        posterModel = store.resolveCoverModel(item),
        backdropModel = store.resolveBackdropModel(item),
        clearLogoModel = item.clearLogoPath.takeIf { it.isNotBlank() },
        resolutionLabel = item.bestQuality.resolution,
        isHdr = item.hasHdr,
        addedAt = item.addedAt,
        localMediaItem = item
    )
}

data class EmbyServerCatalogState(
    val recordId: String,
    val loading: Boolean = false,
    val error: String = "",
    val tokenExpired: Boolean = false,
    val views: List<EmbyView> = emptyList(),
    val itemsByView: Map<String, List<MediaItemUi>> = emptyMap(),
    val featuredItems: List<MediaItemUi> = emptyList(),
    val resumeItems: List<EmbyResumeEntry> = emptyList(),
    val loadedAt: Long = 0L
)

/**
 * Emby 独立数据仓库：按 `recordId` 在内存中严格隔离多台 Emby 服务器的数据，绝不写入 `library.json`。
 */
class EmbyMediaRepository(
    private val store: AppStore,
    private val embyClient: EmbyClient
) {
    private val _catalogs = MutableStateFlow<Map<String, EmbyServerCatalogState>>(emptyMap())
    val catalogsFlow: StateFlow<Map<String, EmbyServerCatalogState>> = _catalogs.asStateFlow()

    /** Memory-only bridge so PlayerActivity can play Emby items without writing to library.json. */
    private val transientPlaybackItems = ConcurrentHashMap<String, MediaItem>()

    fun registerTransientPlaybackItem(item: MediaItem) {
        transientPlaybackItems[item.id] = item
    }

    fun findTransientPlaybackItem(itemId: String): MediaItem? = transientPlaybackItems[itemId]

    fun getCatalog(recordId: String): EmbyServerCatalogState? = _catalogs.value[recordId]

    suspend fun loadServerCatalog(recordId: String, forceRefresh: Boolean = false) {
        val rec = embyClient.findRecord(recordId) ?: return
        val existing = _catalogs.value[recordId]
        if (!forceRefresh && existing != null && existing.loading) return
        if (!forceRefresh && existing != null && existing.loadedAt > 0L && existing.error.isBlank() && !existing.tokenExpired) {
            return
        }

        updateState(recordId) {
            (it ?: EmbyServerCatalogState(recordId)).copy(
                loading = true,
                error = "",
                tokenExpired = false
            )
        }

        try {
            // Replay any offline-queued stop/progress reports before pulling fresh Resume state.
            runCatching { embyClient.flushPendingProgress(recordId) }

            val allViews = embyClient.fetchViews(recordId)
            val hidden = rec.hiddenViewIds.toSet()
            val visibleViews = allViews.filterNot { it.id in hidden }

            val itemsMap = LinkedHashMap<String, List<MediaItemUi>>()
            for (v in visibleViews) {
                val items = runCatching {
                    embyClient.fetchViewItems(recordId, v.id, limit = 80)
                }.getOrElse { e ->
                    if (e is EmbyAuthException && e.tokenExpired) throw e
                    emptyList()
                }
                itemsMap[v.id] = items
            }

            val allDistinct = itemsMap.values.flatten().distinctBy { it.embyItemId.ifBlank { it.id } }
            val catalogLookup = allDistinct.associateBy { it.id }
            val srcId = embySourceId(recordId)

            val serverResume = runCatching {
                embyClient.fetchResumeItems(recordId, limit = 20)
            }.getOrElse { e ->
                if (e is EmbyAuthException && e.tokenExpired) throw e
                emptyList()
            }

            // Reconcile server /Items/Resume into local progress.json (scoped to emby:<recordId>)
            for (entry in serverResume) {
                if (!EmbyProgressReconciler.isResumable(entry.positionMs, entry.durationMs)) continue
                val existingLocal = store.getProgress(entry.item.id)
                val serverTs = entry.updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                if (existingLocal == null || serverTs >= existingLocal.updatedAt) {
                    store.saveProgress(
                        WatchProgress(
                            itemId = entry.item.id,
                            fid = entry.item.embyItemId,
                            positionMs = entry.positionMs,
                            durationMs = entry.durationMs,
                            updatedAt = serverTs,
                            episodeLabel = entry.episodeLabel,
                            sourceId = srcId
                        )
                    )
                }
            }

            val localForServer = store.progressFlow.value.values.filter { it.sourceId == srcId }
            val mergedResume = EmbyProgressReconciler.mergeResumeEntries(
                serverItems = serverResume,
                localProgressForServer = localForServer,
                catalogItemLookup = { catalogLookup[it] },
                limit = 20
            )

            val featured = allDistinct
                .sortedWith(
                    compareByDescending<MediaItemUi> { it.backdropModel != null }
                        .thenByDescending { it.clearLogoModel != null }
                        .thenByDescending { it.posterModel != null }
                        .thenByDescending { it.addedAt }
                )
                .take(10)

            updateState(recordId) {
                EmbyServerCatalogState(
                    recordId = recordId,
                    loading = false,
                    error = "",
                    tokenExpired = false,
                    views = allViews,
                    itemsByView = itemsMap,
                    featuredItems = featured,
                    resumeItems = mergedResume,
                    loadedAt = System.currentTimeMillis()
                )
            }
        } catch (e: EmbyAuthException) {
            updateState(recordId) {
                (it ?: EmbyServerCatalogState(recordId)).copy(
                    loading = false,
                    error = e.message ?: "Emby 认证失效",
                    tokenExpired = e.tokenExpired
                )
            }
        } catch (e: Exception) {
            updateState(recordId) {
                (it ?: EmbyServerCatalogState(recordId)).copy(
                    loading = false,
                    error = e.message ?: "加载 Emby 片库失败",
                    tokenExpired = false
                )
            }
        }
    }

    fun clearServer(recordId: String) {
        val next = _catalogs.value.toMutableMap()
        next.remove(recordId)
        _catalogs.value = next
        val prefix = "${embySourceId(recordId)}:"
        transientPlaybackItems.keys.removeIf { it.startsWith(prefix) }
        embyClient.clearPendingProgressForServer(recordId)
    }

    private fun updateState(recordId: String, transform: (EmbyServerCatalogState?) -> EmbyServerCatalogState) {
        val next = _catalogs.value.toMutableMap()
        next[recordId] = transform(next[recordId])
        _catalogs.value = next
    }
}

/**
 * Converts an isolated [MediaItemUi] (Emby) into a read-only [MediaItem] snapshot strictly for
 * reusing `MediaDetailScreen` & `PlayerActivity` — NEVER persisted into `library.json`.
 */
fun MediaItemUi.toReadOnlyDetailMediaItem(
    episodes: List<EmbyEpisodeDto> = emptyList()
): MediaItem {
    val coverUrl = posterModel as? String ?: ""
    val backdropUrl = backdropModel as? String ?: ""
    val logoUrl = clearLogoModel as? String ?: ""
    val durationMin = if (runtimeMs > 0L) (runtimeMs / 60_000L).toInt() else 0

    val files = if (kind == "tv" && episodes.isNotEmpty()) {
        episodes.map { ep ->
            val ms0 = ep.mediaSources.firstOrNull()
            val effSize = ep.size.takeIf { it > 0L } ?: (ms0?.size ?: 0L)
            MediaFile(
                fid = ep.id,
                name = ep.title,
                path = ep.id,
                size = effSize,
                quality = EmbyDetailInfoFormatter.buildQualityForSource(ms0, ep.resolutionLabel, ep.isHdr),
                ext = ms0?.container.orEmpty(),
                season = ep.season,
                episode = ep.episode,
                provider = sourceId,
                embyMediaSources = ep.mediaSources,
                embyChapters = ep.chapters
            )
        }
    } else {
        val ms0 = embyDetail?.mediaSources?.firstOrNull()
        listOf(
            MediaFile(
                fid = embyItemId.ifBlank { id },
                name = ms0?.name?.ifBlank { title } ?: title,
                path = embyItemId.ifBlank { id },
                size = ms0?.size ?: 0L,
                quality = EmbyDetailInfoFormatter.buildQualityForSource(ms0, resolutionLabel, isHdr),
                ext = ms0?.container.orEmpty(),
                provider = sourceId,
                embyMediaSources = embyDetail?.mediaSources.orEmpty(),
                embyChapters = embyDetail?.chapters.orEmpty()
            )
        )
    }

    return MediaItem(
        id = id,
        key = id,
        rawTitle = title,
        title = title,
        kind = kind,
        category = category,
        year = year,
        coverRemote = coverUrl,
        files = files,
        subtitles = emptyList(),
        meta = MediaMeta(
            isTv = kind == "tv",
            title = title,
            originalTitle = originalTitle,
            year = year,
            rating = rating,
            rottenTomatoes = if (criticRating > 0.0) "${criticRating.toInt()}%" else "",
            intro = overview,
            genres = genres,
            directors = directors,
            actors = actors,
            coverUrl = coverUrl,
            backdropUrl = backdropUrl,
            clearLogoUrl = logoUrl,
            clearLogoLocal = logoUrl,
            durations = if (durationMin > 0) listOf("${durationMin}分钟") else emptyList(),
            source = "emby"
        ),
        manualLocked = true,
        addedAt = addedAt,
        provider = sourceId,
        embyDetail = embyDetail
    )
}
