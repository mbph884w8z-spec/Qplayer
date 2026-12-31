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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.quarkbox.app.data.AppStore
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.WatchProgress
import com.quarkbox.app.data.WatchedStateSnapshot
import com.quarkbox.app.ui.screens.DetailFocusRestore
import com.quarkbox.app.ui.screens.ImmersivePosterCard
import com.quarkbox.app.ui.screens.RlCat
import kotlinx.coroutines.delay

/**
 * 资源库 · 分类海报墙（电影 / 剧集 / 动漫）
 *
 * - 严格按 [RlCat.fromEffective] 过滤真实片库条目；
 * - 复用片库现有的 [ImmersivePosterCard] 卡片组件与焦点反馈；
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
    watchedState: WatchedStateSnapshot = WatchedStateSnapshot()
) {
    val categoryTitle = RlCat.label(categoryKey)
    val filteredItems = remember(library, categoryKey) {
        library
            .filter { RlCat.fromEffective(it.effectiveCategory) == categoryKey }
            .sortedByDescending { it.addedAt }
    }
    val backdropModel = remember(filteredItems) {
        val candidate = filteredItems.firstOrNull {
            !it.meta?.backdropLocal.isNullOrBlank() || !it.meta?.backdropUrl.isNullOrBlank()
        } ?: filteredItems.firstOrNull { store.resolveBackdropModel(it) != null }
        candidate?.let { store.resolveBackdropModel(it) }
    }

    val gridState = rememberLazyGridState()
    val itemReqs = remember { mutableMapOf<String, FocusRequester>() }
    fun reqFor(id: String): FocusRequester = itemReqs.getOrPut(id) { FocusRequester() }
    val backBtnReq = remember { FocusRequester() }
    var lastFocusedIndex by rememberSaveable(categoryKey) { mutableIntStateOf(0) }
    var gridHasFocus by remember { mutableStateOf(false) }

    BackHandler(enabled = !isBackgroundCovered) { onBack() }

    LaunchedEffect(filteredItems.size, restoreFocusItemId, isBackgroundCovered) {
        if (isBackgroundCovered) return@LaunchedEffect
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
                        onBack()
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
                // 顶部标题栏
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
                        Text(
                            text = "${filteredItems.size} 部影视",
                            style = metrics.statUnitStyle,
                            modifier = Modifier.padding(bottom = metrics.itemGapSm),
                            maxLines = 1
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
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Text(
                            text = "暂无$categoryTitle",
                            style = metrics.sectionTitleStyle.copy(color = LibraryColors.TextSecondary)
                        )
                        Spacer(Modifier.height(metrics.itemGapSm))
                        Text(
                            text = "可在资源库勾选相关文件夹并同步后查看",
                            style = metrics.auxStyle
                        )
                        Spacer(Modifier.height(metrics.rowGap))
                        PillButton(
                            text = "返回资源库",
                            onClick = onBack,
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
                                watched = watchedState.isItemWatched(item)
                            )
                        }
                    }
                }
            }
        }
    }
}
