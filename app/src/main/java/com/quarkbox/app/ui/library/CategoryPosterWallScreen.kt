package com.quarkbox.app.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import com.quarkbox.app.data.AppStore
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.WatchProgress
import com.quarkbox.app.data.WatchedStateSnapshot
import com.quarkbox.app.ui.components.HideWatchedFilterPill
import com.quarkbox.app.ui.screens.DetailFocusRestore
import com.quarkbox.app.ui.screens.ImmersivePosterCard
import com.quarkbox.app.ui.screens.RlCat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 资源库 · 分类海报墙（电影 / 剧集 / 动漫）
 *
 * - 严格按 [RlCat.fromEffective] 过滤真实片库条目；
 * - 复用片库现有的 [ImmersivePosterCard] 卡片组件与焦点反馈；
 * - 支持「隐藏已看」筛选胶囊（与设置页媒体库同源持久化）及长按/菜单键「标记已看/未看」；
 * - 支持从详情页返回后精确恢复焦点至原海报，按返回键返回资源库首页。
 */
@Composable
fun CategoryPosterWallScreen(
    categoryKey: String,
    library: List<MediaItem>,
    progressMap: Map<String, WatchProgress>,
    store: AppStore,
    restoreFocusItemId: String? = null,
    onRestoreFocusConsumed: () -> Unit = {},
    isBackgroundCovered: Boolean = false,
    onOpenDetail: (MediaItem) -> Unit,
    onBack: () -> Unit,
    watchedState: WatchedStateSnapshot = WatchedStateSnapshot(),
    hideWatched: Boolean = false,
    onToggleHideWatched: (Boolean) -> Unit = {},
    onToggleItemWatched: (MediaItem, Boolean) -> Unit = { _, _ -> }
) {
    val categoryTitle = RlCat.label(categoryKey)
    val allCategoryItems = remember(library, categoryKey) {
        library
            .filter { RlCat.fromEffective(it.effectiveCategory) == categoryKey }
            .sortedByDescending { it.addedAt }
    }
    val filteredItems = remember(allCategoryItems, watchedState, hideWatched) {
        if (hideWatched) {
            allCategoryItems.filterNot { watchedState.isItemWatched(it) }
        } else {
            allCategoryItems
        }
    }
    val backdropModel = remember(filteredItems, allCategoryItems) {
        val pool = filteredItems.ifEmpty { allCategoryItems }
        val candidate = pool.firstOrNull {
            !it.meta?.backdropLocal.isNullOrBlank() || !it.meta?.backdropUrl.isNullOrBlank()
        } ?: pool.firstOrNull { store.resolveBackdropModel(it) != null }
        candidate?.let { store.resolveBackdropModel(it) }
    }

    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val itemReqs = remember { mutableMapOf<String, FocusRequester>() }
    fun reqFor(id: String): FocusRequester = itemReqs.getOrPut(id) { FocusRequester() }
    val backBtnReq = remember { FocusRequester() }
    val filterPillReq = remember { FocusRequester() }
    var lastFocusedIndex by rememberSaveable(categoryKey) { mutableIntStateOf(0) }
    var gridHasFocus by remember { mutableStateOf(false) }

    // 长按/菜单键上下文菜单状态
    var contextMenuItem by remember { mutableStateOf<MediaItem?>(null) }
    var contextMenuBounds by remember { mutableStateOf<Rect?>(null) }
    val cardBounds = remember { mutableMapOf<String, Rect>() }

    fun restoreGridFocusAfterMenu(preferredItemId: String?) {
        scope.launch {
            delay(48)
            val targetId = preferredItemId?.takeIf { id -> filteredItems.any { it.id == id } }
                ?: filteredItems.getOrNull(lastFocusedIndex.coerceIn(0, (filteredItems.size - 1).coerceAtLeast(0)))?.id
            if (targetId != null) {
                repeat(6) {
                    if (runCatching { reqFor(targetId).requestFocus() }.isSuccess) return@launch
                    delay(24)
                }
            } else {
                runCatching { filterPillReq.requestFocus() }
            }
        }
    }

    BackHandler(enabled = !isBackgroundCovered && contextMenuItem == null) { onBack() }

    LaunchedEffect(filteredItems.size, restoreFocusItemId, isBackgroundCovered) {
        if (isBackgroundCovered || contextMenuItem != null) return@LaunchedEffect
        if (filteredItems.isEmpty()) {
            repeat(6) {
                delay(32)
                if (runCatching { backBtnReq.requestFocus() }.isSuccess) return@LaunchedEffect
            }
            return@LaunchedEffect
        }
        val targetId = DetailFocusRestore.extractItemId(restoreFocusItemId)
        if (targetId != null) {
            val idx = filteredItems.indexOfFirst { it.id == targetId }
            if (idx >= 0) {
                val visible = gridState.layoutInfo.visibleItemsInfo.any { it.index == idx }
                if (!visible) runCatching { gridState.scrollToItem(idx) }
                delay(16)
                repeat(8) {
                    if (runCatching { reqFor(targetId).requestFocus() }.isSuccess) {
                        onRestoreFocusConsumed()
                        return@LaunchedEffect
                    }
                    delay(25)
                }
            }
            onRestoreFocusConsumed()
        } else if (!gridHasFocus) {
            val targetIdx = lastFocusedIndex.coerceIn(0, filteredItems.lastIndex)
            val targetItemId = filteredItems[targetIdx].id
            val visible = gridState.layoutInfo.visibleItemsInfo.any { it.index == targetIdx }
            if (!visible) runCatching { gridState.scrollToItem(targetIdx) }
            delay(16)
            repeat(8) {
                if (runCatching { reqFor(targetItemId).requestFocus() }.isSuccess) return@LaunchedEffect
                delay(25)
            }
        }
    }

    LibraryTheme {
        val metrics = LibraryTheme.metrics
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LibraryColors.BgGradient)
                .onPreviewKeyEvent { ev ->
                    if (ev.key == Key.Back && ev.type == KeyEventType.KeyDown) {
                        if (contextMenuItem != null) {
                            val prevId = contextMenuItem?.id
                            contextMenuItem = null
                            restoreGridFocusAfterMenu(prevId)
                        } else {
                            onBack()
                        }
                        true
                    } else {
                        false
                    }
                }
        ) {
            BlurredBackdrop(
                model = backdropModel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(metrics.heroHeight + metrics.topNavClearance)
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = metrics.safeMarginTop)
            ) {
                // 顶部标题栏：左标题+一致计数，右「隐藏已看」筛选胶囊
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = metrics.safeMarginH)
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = categoryTitle,
                            style = metrics.heroTitleStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(metrics.itemGapLg))
                        val countLabel = if (hideWatched && filteredItems.size != allCategoryItems.size) {
                            "${filteredItems.size} 部未看 · 共 ${allCategoryItems.size} 部"
                        } else {
                            "${filteredItems.size} 部影视"
                        }
                        Text(
                            text = countLabel,
                            style = metrics.statUnitStyle,
                            modifier = Modifier.padding(bottom = metrics.itemGapSm),
                            maxLines = 1
                        )
                    }

                    if (allCategoryItems.isNotEmpty()) {
                        HideWatchedFilterPill(
                            hideWatched = hideWatched,
                            onClick = { onToggleHideWatched(!hideWatched) },
                            focusRequester = filterPillReq
                        )
                    }
                }

                Spacer(Modifier.height(metrics.sectionHeaderGap))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = metrics.safeMarginH)
                        .height(metrics.hairlineWidth)
                        .background(LibraryColors.Hairline)
                )

                if (filteredItems.isEmpty()) {
                    val allWatchedHidden = hideWatched && allCategoryItems.isNotEmpty()
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Text(
                            text = if (allWatchedHidden) "本分类${categoryTitle}已全部看完" else "暂无$categoryTitle",
                            style = metrics.sectionTitleStyle.copy(color = LibraryColors.TextSecondary)
                        )
                        Spacer(Modifier.height(metrics.itemGapSm))
                        Text(
                            text = if (allWatchedHidden) {
                                "可关闭「仅看未看」重新浏览全部 ${allCategoryItems.size} 部作品"
                            } else {
                                "可在资源库勾选相关文件夹并同步后查看"
                            },
                            style = metrics.auxStyle
                        )
                        Spacer(Modifier.height(metrics.rowGap))
                        PillButton(
                            text = if (allWatchedHidden) "显示全部" else "返回资源库",
                            onClick = {
                                if (allWatchedHidden) onToggleHideWatched(false) else onBack()
                            },
                            primary = true,
                            focusRequester = backBtnReq
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(LibraryDesignBase.PosterWallGridCols),
                        state = gridState,
                        horizontalArrangement = Arrangement.spacedBy(metrics.cardGap),
                        verticalArrangement = Arrangement.spacedBy(metrics.rowGap),
                        contentPadding = PaddingValues(
                            horizontal = metrics.safeMarginH,
                            vertical = metrics.rowContentPaddingV
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .onFocusChanged { gridHasFocus = it.hasFocus }
                    ) {
                        itemsIndexed(filteredItems, key = { _, item -> item.id }) { idx, item ->
                            ImmersivePosterCard(
                                item = item,
                                store = store,
                                progress = progressMap[item.id],
                                focused = false,
                                onFocus = { lastFocusedIndex = idx },
                                onClick = {
                                    lastFocusedIndex = idx
                                    onOpenDetail(item)
                                },
                                focusRequester = reqFor(item.id),
                                width = metrics.posterWallCardWidth,
                                strongFocus = true,
                                dimWhenUnfocused = gridHasFocus,
                                watched = watchedState.isItemWatched(item),
                                onLongPress = {
                                    lastFocusedIndex = idx
                                    contextMenuBounds = cardBounds[item.id]
                                    contextMenuItem = item
                                },
                                onBoundsChanged = { rect -> cardBounds[item.id] = rect }
                            )
                        }
                    }
                }
            }

            val menuItem = contextMenuItem
            if (menuItem != null) {
                val isWatched = watchedState.isItemWatched(menuItem)
                ContextMenuOverlay(
                    visible = true,
                    header = ContextMenuHeader(
                        title = menuItem.title,
                        status = if (isWatched) "已看" else "未看"
                    ),
                    items = listOf(
                        ContextMenuItem(
                            id = "toggle_watched",
                            label = if (isWatched) "标记为未看" else "标记为已看",
                            icon = if (isWatched) Icons.Rounded.RadioButtonUnchecked else Icons.Rounded.CheckCircle,
                            onClick = {
                                val targetId = menuItem.id
                                onToggleItemWatched(menuItem, !isWatched)
                                contextMenuItem = null
                                restoreGridFocusAfterMenu(targetId)
                            }
                        ),
                        ContextMenuItem(
                            id = "open_detail",
                            label = "查看详情",
                            icon = Icons.Rounded.Info,
                            onClick = {
                                contextMenuItem = null
                                onOpenDetail(menuItem)
                            }
                        )
                    ),
                    anchorBoundsInRoot = contextMenuBounds,
                    onDismiss = {
                        val prevId = menuItem.id
                        contextMenuItem = null
                        restoreGridFocusAfterMenu(prevId)
                    }
                )
            }
        }
    }
}
