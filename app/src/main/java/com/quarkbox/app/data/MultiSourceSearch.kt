package com.quarkbox.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

enum class SearchSourceStatus {
    IDLE,
    LOADING,
    DONE,
    TIMEOUT,
    OFFLINE,
    AUTH_EXPIRED
}

data class SearchSourceSection(
    val sourceId: String,
    val title: String,
    val provider: String,
    val status: SearchSourceStatus,
    val statusLabel: String = "",
    val items: List<MediaItemUi> = emptyList()
)

/**
 * Pure Kotlin multi-source search orchestration helpers (local filter + per-Emby 4s timeout / cancellation).
 */
object MultiSourceSearchCoordinator {
    const val EMBY_SEARCH_TIMEOUT_MS = 4_000L
    const val SEARCH_DEBOUNCE_MS = 300L

    fun filterLocalLibrary(
        library: List<MediaItem>,
        query: String,
        toUi: (MediaItem) -> MediaItemUi
    ): List<MediaItemUi> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return library.filter { item ->
            item.title.lowercase().contains(q) ||
                item.meta?.originalTitle?.lowercase()?.contains(q) == true ||
                item.meta?.actors?.any { it.lowercase().contains(q) } == true ||
                item.meta?.directors?.any { it.lowercase().contains(q) } == true ||
                item.meta?.genres?.any { it.lowercase().contains(q) } == true
        }.map(toUi)
    }

    /**
     * Executes one Emby server search wrapped in [withTimeout].
     * - [TimeoutCancellationException] maps to [SearchSourceStatus.TIMEOUT] (`"超时"`).
     * - [EmbyAuthException] with `tokenExpired = true` maps to [SearchSourceStatus.AUTH_EXPIRED] (`"登录已过期"`).
     * - Any other [CancellationException] is rethrown so cancelling stale queries propagates cleanly.
     * - All other exceptions map to [SearchSourceStatus.OFFLINE] (`"离线"`) without affecting other sources.
     */
    suspend fun executeEmbySearch(
        sourceId: String,
        title: String,
        timeoutMs: Long = EMBY_SEARCH_TIMEOUT_MS,
        fetcher: suspend () -> List<MediaItemUi>
    ): SearchSourceSection {
        return try {
            val items = withTimeout(timeoutMs) { fetcher() }
            SearchSourceSection(
                sourceId = sourceId,
                title = title,
                provider = "emby",
                status = SearchSourceStatus.DONE,
                statusLabel = "${items.size} 部",
                items = items
            )
        } catch (_: TimeoutCancellationException) {
            SearchSourceSection(
                sourceId = sourceId,
                title = title,
                provider = "emby",
                status = SearchSourceStatus.TIMEOUT,
                statusLabel = "超时",
                items = emptyList()
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (ae: EmbyAuthException) {
            SearchSourceSection(
                sourceId = sourceId,
                title = title,
                provider = "emby",
                status = if (ae.tokenExpired) SearchSourceStatus.AUTH_EXPIRED else SearchSourceStatus.OFFLINE,
                statusLabel = if (ae.tokenExpired) "登录已过期" else "离线",
                items = emptyList()
            )
        } catch (_: Exception) {
            SearchSourceSection(
                sourceId = sourceId,
                title = title,
                provider = "emby",
                status = SearchSourceStatus.OFFLINE,
                statusLabel = "离线",
                items = emptyList()
            )
        }
    }
}
