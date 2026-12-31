package com.quarkbox.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.zIndex
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.quarkbox.app.BuildConfig
import com.quarkbox.app.data.AppConfig
import com.quarkbox.app.data.AppIcon
import com.quarkbox.app.data.AssrtSubtitleService
import com.quarkbox.app.data.EmbyClient
import com.quarkbox.app.data.LocalMediaRepository
import com.quarkbox.app.data.MediaItemUi
import com.quarkbox.app.data.MultiSourceSearchCoordinator
import com.quarkbox.app.data.OmdbService
import com.quarkbox.app.data.SearchSourceSection
import com.quarkbox.app.data.SearchSourceStatus
import com.quarkbox.app.data.embySourceId
import com.quarkbox.app.data.AppStore
import com.quarkbox.app.data.AppUpdateInfo
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.quarkbox.app.data.HeroCarouselHelper
import com.quarkbox.app.data.LOCAL_LIBRARY_SOURCE_ID
import com.quarkbox.app.data.WatchedStateSnapshot
import com.quarkbox.app.ui.library.ContextMenuHeader
import com.quarkbox.app.ui.library.ContextMenuItem
import com.quarkbox.app.ui.library.ContextMenuOverlay
import com.quarkbox.app.ui.library.tvKeyHandler
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.MediaParser
import com.quarkbox.app.data.Netdisk115Client
import com.quarkbox.app.data.PlayerPrefs
import com.quarkbox.app.data.QuarkClient
import com.quarkbox.app.ui.components.ClearLogoCache
import com.quarkbox.app.ui.components.AppPillButton
import com.quarkbox.app.data.UpdateDownloadProgress
import com.quarkbox.app.data.QuarkFileEntry
import com.quarkbox.app.data.ScanProgressState
import com.quarkbox.app.data.ScanRoot
import com.quarkbox.app.data.WatchProgress
import com.quarkbox.app.data.formatFileSize
import com.quarkbox.app.ui.components.ContinueWatchingCard
import com.quarkbox.app.ui.components.EmptyLibraryPrompt
import com.quarkbox.app.ui.components.HeroCarousel
import com.quarkbox.app.ui.components.HeroFocusArrows
import com.quarkbox.app.ui.components.HeroPaginationDots
import com.quarkbox.app.ui.components.PosterArtwork
import com.quarkbox.app.ui.components.PosterCard
import com.quarkbox.app.ui.components.ScanProgressCard
import com.quarkbox.app.ui.components.ImdbMark
import com.quarkbox.app.ui.components.MetacriticMark
import com.quarkbox.app.ui.components.RottenTomatoMark
import com.quarkbox.app.ui.components.TmdbMark
import com.quarkbox.app.ui.library.DownscaleBlurDesatTransformation
import com.quarkbox.app.ui.library.LibraryMotion
import com.quarkbox.app.ui.library.LibraryTheme
import com.quarkbox.app.ui.library.SourceBrandLogo
import com.quarkbox.app.ui.theme.AdaptiveLayout
import com.quarkbox.app.ui.theme.ObsidianColors
import com.quarkbox.app.ui.theme.ScreenSizeClass
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class LibraryFilter(val label: String) {
    ALL("全部"),
    MOVIE("电影"),
    TV("剧集"),
    ANIME("动漫"),
    DOC("纪录片"),
    UHD("4K / HDR")
}

enum class LibrarySort(val label: String) {
    ADDED("最近添加"),
    RATING("豆瓣评分"),
    YEAR("上映年份"),
    TITLE("影片名称")
}

@Composable
fun HomeLibraryScreen(
    library: List<MediaItem>,
    progressMap: Map<String, WatchProgress>,
    config: AppConfig,
    scanState: ScanProgressState,
    store: AppStore,
    adaptive: AdaptiveLayout,
    loggedIn: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onLoginClick: () -> Unit,
    onChooseFolders: () -> Unit,
    onSyncNow: () -> Unit,
    onCancelScan: () -> Unit,
    onOpenDetail: (MediaItem, String) -> Unit,
    onPlayItem: (MediaItem, String?) -> Unit,
    focusedIndex: Int = 0,
    onFocusedIndexChange: (Int) -> Unit = {},
    contentFocusRequester: FocusRequester? = null,
    navFocusRequester: FocusRequester? = null,
    restoreFocusItemId: String? = null,
    onRestoreFocusConsumed: () -> Unit = {},
    // H8 小尾巴修正：导航栏焦点状态（上层 isNavFocused 状态的只读透传）。
    // 用于焦点恢复守卫：详情页返回后若用户已按↑把焦点交到导航栏，
    // 恢复逻辑必须放弃，不能把焦点从导航栏拖回来源海报。
    navHasFocus: () -> Boolean = { false },
    isBackgroundCovered: Boolean = false,
    onScrollProgressChange: (Float) -> Unit = {},
    // Round 1b：来源隔离 & 首页媒体分类行上移
    activeSourceId: String = LOCAL_LIBRARY_SOURCE_ID,
    onOpenCategoryWall: (String) -> Unit = {},
    restoreFocusCategoryKey: String? = null,
    onRestoreCategoryFocusConsumed: () -> Unit = {},
    // Round 1c：切换来源时滚动归零、Hero 重置
    sourceResetTick: Int = 0,
    watchedState: WatchedStateSnapshot = WatchedStateSnapshot(),
    onToggleItemWatched: ((MediaItem, Boolean) -> Unit)? = null
) {
    // 「最近播放」仅在存在当前来源的真实观看记录时才展示（按 sourceId 隔离）
    val continueItems = remember(library, progressMap, activeSourceId) {
        val byId = library.associateBy { it.id }
        WatchProgress.filterContinueWatching(
            progressMap = progressMap,
            activeSourceId = activeSourceId,
            validItemIds = byId.keys
        ).mapNotNull { p -> byId[p.itemId]?.let { it to p } }
    }

    // 按搜索词过滤
    val searched = remember(library, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) library
        else library.filter { item ->
            item.title.lowercase().contains(q) ||
                item.meta?.originalTitle?.lowercase()?.contains(q) == true ||
                item.meta?.actors?.any { it.lowercase().contains(q) } == true ||
                item.meta?.directors?.any { it.lowercase().contains(q) } == true ||
                item.meta?.genres?.any { it.lowercase().contains(q) } == true
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 空库态（含未登录入口）：H22 居中放在顶部导航胶囊下方，不再被胶囊压住；
        // 焦点锚点挂到主按钮（导航栏按「下」直接落到「去登录 / 前往资源库」）
        if (library.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 84.dp, bottom = 24.dp)
                    .padding(horizontal = adaptive.horizontalPadding + 16.dp),
                contentAlignment = Alignment.Center
            ) {
                EmptyLibraryPrompt(
                    loggedIn = loggedIn,
                    onLoginClick = onLoginClick,
                    onChooseFolders = onChooseFolders,
                    onScanAll = onSyncNow,
                    focusRequester = contentFocusRequester
                )
            }
        } else {
            // ============ 纵向滚动分类信息流（叠加在全屏背景之上） ============
            CategoryFeed(
                library = searched,
                continueItems = continueItems,
                scanState = scanState,
                store = store,
                progressMap = progressMap,
                adaptive = adaptive,
                onPlayItem = onPlayItem,
                onOpenDetail = onOpenDetail,
                onOpenCategoryWall = onOpenCategoryWall,
                contentFocusRequester = contentFocusRequester,
                navFocusRequester = navFocusRequester,
                restoreFocusItemId = restoreFocusItemId,
                onRestoreFocusConsumed = onRestoreFocusConsumed,
                restoreFocusCategoryKey = restoreFocusCategoryKey,
                onRestoreCategoryFocusConsumed = onRestoreCategoryFocusConsumed,
                navHasFocus = navHasFocus,
                isBackgroundCovered = isBackgroundCovered,
                onScrollProgressChange = onScrollProgressChange,
                sourceResetTick = sourceResetTick,
                watchedState = watchedState,
                onToggleItemWatched = onToggleItemWatched,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/* ==================== 纵向滚动分类信息流（流媒体首页） ==================== */

/** 首页主体：Hero 大图区 + 多个分类区块（纵向滚动，每区块横排海报） */
@Composable
private fun CategoryFeed(
    library: List<MediaItem>,
    continueItems: List<Pair<MediaItem, WatchProgress>>,
    scanState: ScanProgressState,
    store: AppStore,
    progressMap: Map<String, WatchProgress>,
    adaptive: AdaptiveLayout,
    onPlayItem: (MediaItem, String?) -> Unit,
    onOpenDetail: (MediaItem, String) -> Unit,
    onOpenCategoryWall: (String) -> Unit = {},
    contentFocusRequester: FocusRequester? = null,
    navFocusRequester: FocusRequester? = null,
    restoreFocusItemId: String? = null,
    onRestoreFocusConsumed: () -> Unit = {},
    restoreFocusCategoryKey: String? = null,
    onRestoreCategoryFocusConsumed: () -> Unit = {},
    navHasFocus: () -> Boolean = { false },
    isBackgroundCovered: Boolean = false,
    onScrollProgressChange: (Float) -> Unit = {},
    sourceResetTick: Int = 0,
    watchedState: WatchedStateSnapshot = WatchedStateSnapshot(),
    onToggleItemWatched: ((MediaItem, Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    // Hero 轮播：每次启动 App 或切换片库来源时随机选取最多 10 张（优先有横版剧照的影片），
    // 后台补图或从详情页返回时保持稳定不跳变。
    val heroRandom = remember(sourceResetTick) { kotlin.random.Random(kotlin.random.Random.nextLong()) }
    val selectedHeroIdsHolder = remember(sourceResetTick) { mutableStateOf<List<String>>(emptyList()) }
    val libraryIdSignature = remember(library) { library.map { it.id } }
    val selectedHeroIds = remember(libraryIdSignature, sourceResetTick) {
        HeroCarouselHelper.reconcileHeroSelection(
            currentIds = selectedHeroIdsHolder.value,
            allItems = library,
            idOf = { it.id },
            hasBackdrop = { !it.meta?.backdropLocal.isNullOrBlank() || !it.meta?.backdropUrl.isNullOrBlank() },
            random = heroRandom
        ).also { selectedHeroIdsHolder.value = it }
    }
    val heroPool = remember(library, selectedHeroIds) {
        val byId = library.associateBy { it.id }
        selectedHeroIds.mapNotNull { byId[it] }
    }
    var heroIndex by remember(sourceResetTick) { mutableStateOf(0) }
    val safeHeroIndex = if (heroPool.isEmpty()) 0 else heroIndex.coerceIn(0, heroPool.lastIndex)
    val heroItem = heroPool.getOrNull(safeHeroIndex)

    // 滚动状态：用于向下滚动时对背景图做渐进模糊（前景海报墙保持清晰）
    val listState = rememberLazyListState()
    var contextMenuTarget by remember { mutableStateOf<Pair<MediaItem, String>?>(null) }
    var contextMenuBounds by remember { mutableStateOf<Rect?>(null) }
    val cardBounds = remember { mutableMapOf<String, Rect>() }

    // Round 1c：切换来源后重置滚动位置与 Hero 轮播索引
    LaunchedEffect(sourceResetTick) {
        if (sourceResetTick > 0) {
            heroIndex = 0
            runCatching { listState.scrollToItem(0, 0) }
            onScrollProgressChange(0f)
        }
    }

    // 是否停留在顶部（Hero 首屏）：用户向下滚动离开顶部后，停止 Hero 自动轮播
    val isAtTop by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }
    }

    // 自动轮播：每 6 秒切换下一部；仅当片库有多部影片、停留在顶部且未被详情页遮挡时启动。
    LaunchedEffect(heroPool.size, isAtTop, isBackgroundCovered) {
        if (heroPool.size > 1 && isAtTop && !isBackgroundCovered) {
            while (true) {
                delay(6000L)
                heroIndex = (heroIndex + 1) % heroPool.size
            }
        }
    }

    // 首次进入首页时，自动把焦点交给 Hero（焦点锚点）。
    LaunchedEffect(Unit) {
        if (contentFocusRequester != null) {
            delay(300)
            if (!navHasFocus() && restoreFocusCategoryKey == null && restoreFocusItemId == null && !isBackgroundCovered) {
                runCatching { contentFocusRequester.requestFocus() }
            }
        }
    }

    // 媒体分类大卡数据（不再订阅高频刷新的 scanState，避免后台同步时反复重组首页）
    val mediaCategories = remember(library) {
        buildHomeCategories(library, ScanProgressState()) { item -> store.resolveCoverModel(item) }
    }

    // 分类区块数据：精选横排
    val categories = remember(library) {
        buildList {
            add(CategoryRow("电影", library.filter { it.effectiveCategory == "movie" }))
            add(CategoryRow("剧集", library.filter { it.effectiveCategory == "tv" || it.effectiveCategory == "variety" }))
            add(CategoryRow("动漫", library.filter { it.effectiveCategory == "anime" }))
            add(CategoryRow("纪录片", library.filter { it.effectiveCategory == "documentary" }))
            add(CategoryRow("4K / HDR", library.filter { it.has4K || it.hasHdr }))
        }.filter { it.items.isNotEmpty() }
    }

    val recentOffset = if (continueItems.isNotEmpty()) 1 else 0
    val mediaCategoryItemIndex = 1 + recentOffset

    // 从分类海报墙返回首页时，滚动到媒体分类行并把焦点交回原分类卡片
    LaunchedEffect(restoreFocusCategoryKey) {
        if (restoreFocusCategoryKey == null) return@LaunchedEffect
        runCatching { listState.scrollToItem(mediaCategoryItemIndex) }
    }

    // Round 2：详情页改为叠加层且首页保活，关闭详情后立即把焦点还回来源（Hero 或对应行/卡片），
    // 若目标行已在视口内则绝不触发滚动跳动。
    LaunchedEffect(restoreFocusItemId, isBackgroundCovered) {
        val token = restoreFocusItemId ?: return@LaunchedEffect
        if (isBackgroundCovered) return@LaunchedEffect
        if (DetailFocusRestore.isHero(token)) {
            if (contentFocusRequester != null) {
                repeat(6) {
                    if (navHasFocus()) {
                        onRestoreFocusConsumed()
                        return@LaunchedEffect
                    }
                    if (runCatching { contentFocusRequester.requestFocus() }.isSuccess) {
                        onRestoreFocusConsumed()
                        return@LaunchedEffect
                    }
                    delay(24)
                }
            }
            onRestoreFocusConsumed()
            return@LaunchedEffect
        }
        val recentId = DetailFocusRestore.matchRecent(token)
        val targetItemIndex = when {
            recentId != null -> if (continueItems.any { it.first.id == recentId }) 1 else null
            else -> {
                val catIdx = categories.indexOfFirst { row ->
                    DetailFocusRestore.matchCategory(token, row.title) != null
                }
                if (catIdx >= 0) {
                    1 + recentOffset + 1 + catIdx
                } else {
                    val plainId = DetailFocusRestore.extractItemId(token)
                    val fallbackCatIdx = if (plainId != null) categories.indexOfFirst { row -> row.items.any { it.id == plainId } } else -1
                    val fallbackRecentIdx = if (plainId != null) continueItems.indexOfFirst { it.first.id == plainId } else -1
                    when {
                        fallbackCatIdx >= 0 -> 1 + recentOffset + 1 + fallbackCatIdx
                        fallbackRecentIdx >= 0 -> 1
                        else -> null
                    }
                }
            }
        } ?: return@LaunchedEffect
        val alreadyVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == targetItemIndex }
        if (!alreadyVisible) {
            runCatching { listState.scrollToItem(targetItemIndex) }
        }
    }

    // G7：Hero 按下键后的确定性焦点落点 —— 第一个内容行（有「最近播放」取它的第一张，
    // 否则取第一个分类行的第一张）。不交给默认焦点搜索，避免落点随机或丢失。
    val firstRowFocusRequester = remember { FocusRequester() }
    val recentRowVisible = continueItems.isNotEmpty()

    // 首屏 Hero 高度（约一屏），超过后渐显预模糊层；滚动进度仅在 graphicsLayer / snapshotFlow 中读取，避免每像素重组
    val heroHeightPx = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val scrollBlurProgressState = remember(listState, heroHeightPx) {
        derivedStateOf {
            val offset = listState.firstVisibleItemScrollOffset.toFloat()
            val passed = if (listState.firstVisibleItemIndex >= 1) heroHeightPx + offset else offset
            (passed / (heroHeightPx * 0.6f)).coerceIn(0f, 1f)
        }
    }

    // 把滚动进度上报给上层（仅写入 mutableFloatStateOf，不触发根布局重组）
    LaunchedEffect(scrollBlurProgressState) {
        snapshotFlow { scrollBlurProgressState.value }.collect { progress ->
            onScrollProgressChange(progress)
        }
    }

    // ============ 全屏背景层 + 内容信息流（叠加） ============
    Box(modifier = modifier.fillMaxSize()) {
        // 全屏横版背景：清晰原图 + 静态低分辨率预模糊覆盖层（滚动时仅改变 graphicsLayer alpha，零实时 RenderEffect 模糊）
        if (heroItem != null) {
            val heroBackdropModel = remember(
                heroItem.meta?.backdropLocal,
                heroItem.meta?.backdropUrl,
                heroItem.coverLocal,
                heroItem.coverRemote
            ) {
                store.resolveBackdropModel(heroItem)
            }
            AnimatedContent(
                targetState = heroItem.id,
                transitionSpec = { fadeIn(tween(600)) togetherWith fadeOut(tween(600)) },
                label = "homeBackdrop",
                modifier = Modifier.fillMaxSize()
            ) { _ ->
                Box(modifier = Modifier.fillMaxSize()) {
                    BackdropArtwork(
                        item = heroItem,
                        store = store,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    PreBlurredBackdropOverlay(
                        model = heroBackdropModel,
                        alphaProvider = { scrollBlurProgressState.value },
                        darkTintAlpha = 0.55f,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // 多方向渐变遮罩（叠加在背景图之上，不整图压暗）：
        // 顶部轻微暗化(导航栏可读) + 左侧深色(影片信息可读) + 底部加深过渡到深蓝近黑(海报区) + 中间保留原画面
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x73071020), // 顶部轻微暗化（深蓝）
                            Color(0x00071020), // 中部透明，保留画面
                            Color(0x00071020),
                            Color(0xCC040812)  // 底部加深（深蓝→近黑）
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xC6060C18), // 左侧深色（深蓝黑）
                            Color(0x66071020), // 中部轻微
                            Color(0x00071020)  // 右侧透明
                        )
                    )
                )
        )

        // 3.1 背景：很淡的深蓝纵向渐变（避免纯平色，从上到下缓缓加深）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x1A0A1E3C),
                            Color(0x00061026),
                            Color(0x33040812)
                        )
                    )
                )
        )

        // 纵向信息流（背景透明，内容叠加）
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            // ---- Hero 首屏区：透明占位（背景图露出原画面），仅叠信息 + 分页点 ----
            item(key = "hero") {
                if (heroItem != null) {
                    HeroSection(
                        item = heroItem,
                        store = store,
                        onDetail = { onOpenDetail(heroItem, DetailFocusRestore.forHero()) },
                        onPrev = { if (heroPool.size > 1) heroIndex = (safeHeroIndex - 1 + heroPool.size) % heroPool.size },
                        onNext = { if (heroPool.size > 1) heroIndex = (safeHeroIndex + 1) % heroPool.size },
                        focusRequester = contentFocusRequester,
                        navFocusRequester = navFocusRequester,
                        // G7：按下键把焦点交给第一个内容行的第一张（确定性落点）
                        onNavDown = {
                            runCatching { firstRowFocusRequester.requestFocus() }.isSuccess
                        },
                        adaptive = adaptive,
                        pageIndex = safeHeroIndex,
                        pageCount = heroPool.size
                    )
                }
            }

            // ---- 最近播放（仅存在真实观看记录时显示，用横版续看卡）----
            if (continueItems.isNotEmpty()) {
                item(key = "recent") {
                    RecentPlaybackRow(
                        title = "最近播放",
                        entries = continueItems,
                        store = store,
                        onPlay = { item, prog ->
                            onPlayItem(item, prog.fid.ifBlank { item.defaultFid })
                        },
                        onOpenDetail = { item -> onOpenDetail(item, DetailFocusRestore.forRecent(item.id)) },
                        restoreFocusItemId = DetailFocusRestore.matchRecent(restoreFocusItemId),
                        onRestoreFocusConsumed = onRestoreFocusConsumed,
                        restoreGuard = { !navHasFocus() && !isBackgroundCovered },
                        firstCardFocusRequester = if (recentRowVisible) firstRowFocusRequester else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    )
                }
            }

            // ---- 媒体分类行（复用资源库堆叠海报大卡，点击进海报墙）----
            item(key = "media_categories") {
                HomeMediaCategoryRow(
                    categories = mediaCategories,
                    onOpenCategoryWall = onOpenCategoryWall,
                    firstCardFocusRequester = if (!recentRowVisible) firstRowFocusRequester else null,
                    restoreFocusCategoryKey = restoreFocusCategoryKey,
                    onRestoreCategoryFocusConsumed = onRestoreCategoryFocusConsumed,
                    restoreGuard = { !navHasFocus() && !isBackgroundCovered }
                )
            }

            // ---- 其余精选横排区块 ----
            categories.forEachIndexed { _, cat ->
                item(key = "cat_${cat.title}") {
                    CategorySection(
                        title = cat.title,
                        items = cat.items,
                        store = store,
                        progressMap = progressMap,
                        onOpenDetail = { item -> onOpenDetail(item, DetailFocusRestore.forCategory(cat.title, item.id)) },
                        adaptive = adaptive,
                        firstCardFocusRequester = null,
                        restoreFocusItemId = DetailFocusRestore.matchCategory(restoreFocusItemId, cat.title),
                        onRestoreFocusConsumed = onRestoreFocusConsumed,
                        restoreGuard = { !navHasFocus() && !isBackgroundCovered },
                        watchedState = watchedState,
                        onLongPressItem = if (onToggleItemWatched != null) {
                            { item ->
                                contextMenuBounds = cardBounds["${cat.title}:${item.id}"]
                                contextMenuTarget = item to cat.title
                            }
                        } else null,
                        onItemBoundsChanged = { itemId, rect ->
                            cardBounds["${cat.title}:$itemId"] = rect
                        }
                    )
                }
            }
        }

        val menuPair = contextMenuTarget
        if (menuPair != null && onToggleItemWatched != null) {
            val (menuItem, menuCatTitle) = menuPair
            val isWatched = watchedState.isItemWatched(menuItem)
            LibraryTheme {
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
                                onToggleItemWatched(menuItem, !isWatched)
                                contextMenuTarget = null
                            }
                        ),
                        ContextMenuItem(
                            id = "open_detail",
                            label = "查看详情",
                            icon = Icons.Rounded.Info,
                            onClick = {
                                contextMenuTarget = null
                                onOpenDetail(menuItem, DetailFocusRestore.forCategory(menuCatTitle, menuItem.id))
                            }
                        )
                    ),
                    anchorBoundsInRoot = contextMenuBounds,
                    onDismiss = { contextMenuTarget = null }
                )
            }
        }
    }
}

/** 分类行数据 */
private data class CategoryRow(val title: String, val items: List<MediaItem>)

/** 首页「媒体分类」横排（复用资源库抽离的堆叠海报大卡，点击进 CategoryPosterWallScreen） */
@Composable
private fun HomeMediaCategoryRow(
    categories: List<RlHomeCategoryCard>,
    onOpenCategoryWall: (String) -> Unit,
    firstCardFocusRequester: FocusRequester? = null,
    restoreFocusCategoryKey: String? = null,
    onRestoreCategoryFocusConsumed: () -> Unit = {},
    restoreGuard: () -> Boolean = { true }
) {
    val rowListState = rememberLazyListState()
    val catReqs = remember { mutableMapOf<String, FocusRequester>() }
    fun catReq(key: String): FocusRequester = catReqs.getOrPut(key) { FocusRequester() }
    var rowHasFocus by remember { mutableStateOf(false) }
    val restoreAnchorKey = remember(restoreFocusCategoryKey) { restoreFocusCategoryKey }
    val scope = rememberCoroutineScope()

    LaunchedEffect(restoreFocusCategoryKey) {
        val target = restoreFocusCategoryKey ?: return@LaunchedEffect
        val idx = categories.indexOfFirst { it.catKey == target }
        if (idx < 0) {
            onRestoreCategoryFocusConsumed()
            return@LaunchedEffect
        }
        runCatching { rowListState.scrollToItem(idx) }
        repeat(12) {
            delay(48)
            if (!restoreGuard()) {
                onRestoreCategoryFocusConsumed()
                return@LaunchedEffect
            }
            if (runCatching { catReq(target).requestFocus() }.isSuccess) {
                onRestoreCategoryFocusConsumed()
                return@LaunchedEffect
            }
        }
        onRestoreCategoryFocusConsumed()
    }

    val scale = tvUiScale()
    val safeMargin = with(LocalDensity.current) { (LocalConfiguration.current.screenWidthDp * 0.04f).dp }

    com.quarkbox.app.ui.library.LibraryTheme {
        val metrics = com.quarkbox.app.ui.library.LibraryTheme.metrics
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = (28f * scale).dp)
                .onFocusChanged { st -> rowHasFocus = st.hasFocus }
        ) {
            Text(
                text = "媒体分类",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (LocalConfiguration.current.screenHeightDp * 0.025f).coerceAtLeast(16f).sp,
                modifier = Modifier.padding(horizontal = safeMargin)
            )
            Spacer(Modifier.height((14f * scale).dp))
            LazyRow(
                state = rowListState,
                horizontalArrangement = Arrangement.spacedBy(metrics.cardGap),
                contentPadding = PaddingValues(
                    start = safeMargin,
                    end = safeMargin,
                    top = metrics.rowContentPaddingV,
                    bottom = metrics.rowContentPaddingV
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(categories, key = { _, it -> it.catKey }) { idx, cat ->
                    val req = when {
                        restoreAnchorKey == cat.catKey -> catReq(cat.catKey)
                        idx == 0 && firstCardFocusRequester != null -> firstCardFocusRequester
                        else -> catReq(cat.catKey)
                    }
                    CategoryItemCard(
                        card = cat,
                        rowHasFocus = rowHasFocus,
                        focusRequester = req,
                        onFocused = {
                            scope.launch { rowListState.animateScrollToItem(idx) }
                        },
                        onClick = { onOpenCategoryWall(cat.catKey) },
                        onLeft = {
                            if (idx > 0) {
                                val prev = categories[idx - 1].catKey
                                val prevReq = if (idx - 1 == 0 && firstCardFocusRequester != null && restoreAnchorKey != prev) {
                                    firstCardFocusRequester
                                } else {
                                    catReq(prev)
                                }
                                runCatching { prevReq.requestFocus() }
                            }
                            true
                        },
                        onRight = {
                            if (idx < categories.lastIndex) {
                                val next = categories[idx + 1].catKey
                                runCatching { catReq(next).requestFocus() }
                            }
                            true
                        },
                        onUp = null,
                        onDown = null
                    )
                }
            }
        }
    }
}

/**
 * 3.1 视觉规格：以 1920x1080 为基准画布的等比缩放系数。
 * 取宽、高缩放比中较小者，保证窗口/屏幕变小时内容等比缩小、不溢出。
 */
@Composable
private fun tvUiScale(): Float {
    val cfg = LocalConfiguration.current
    val byW = cfg.screenWidthDp / 1920f
    val byH = cfg.screenHeightDp / 1080f
    return minOf(byW, byH).coerceAtLeast(0.4f)
}

/** Hero 首屏区：透明占位（背景图由整页背景层提供），仅叠加左下信息 + 分页点。
 *  可聚焦：左右切换轮播、向下到最近播放、向上到导航栏、OK 进详情。 */
@Composable
private fun HeroSection(
    item: MediaItem,
    store: AppStore,
    onDetail: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    focusRequester: FocusRequester?,
    navFocusRequester: FocusRequester?,
    onNavDown: () -> Boolean = { false },
    adaptive: AdaptiveLayout,
    pageIndex: Int,
    pageCount: Int
) {
    // 首屏占位高度：占满一屏，让背景图在首屏完整露出原始画面
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val interaction = remember { MutableInteractionSource() }
    val heroFocused by interaction.collectIsFocusedAsState()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(screenHeight)
            .then(
                if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
            )
            .focusable(interactionSource = interaction)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> { onPrev(); true }
                    Key.DirectionRight -> { onNext(); true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { onDetail(); true }
                    // 向上：把焦点交还给导航栏
                    Key.DirectionUp -> {
                        if (navFocusRequester != null) {
                            runCatching { navFocusRequester.requestFocus() }
                        }
                        true
                    }
                    // 向下键：不拦截，交给 Compose 默认焦点搜索。
                    // 实测默认搜索能落到下方第一个内容行的第一张，并自动把 LazyColumn
                    // 滚动到位；而跨行 FocusRequester 指向视口外未摆放的节点时
                    // requestFocus 只会静默无效，还把事件吃掉，反而更糟。
                    else -> false
                }
            }
    ) {
        // 左下信息区
        // 左边距收紧：艺术字标题直接贴页面边距，比下方分类行（+20dp）更靠左，突出 Hero 的主视觉地位
        FocusedInfoPanel(
            item = item,
            store = store,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = adaptive.horizontalPadding)
                .padding(end = adaptive.horizontalPadding + 20.dp)
                .padding(bottom = 28.dp)
                .fillMaxWidth(0.62f)
        )

        // 分页指示点（右下角）：保持低调静态小点（无白框/无底色/无两侧小箭头/无缩放）
        HeroPaginationDots(
            pageIndex = pageIndex,
            pageCount = pageCount,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = adaptive.horizontalPadding + 20.dp)
                .padding(bottom = 26.dp)
        )

        // Hero 聚焦指示：焦点落在 Hero 时两侧显示半透明左右箭头
        HeroFocusArrows(
            visible = heroFocused && pageCount > 1,
            onPrev = onPrev,
            onNext = onNext,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** 分类区块：标题 + 横排海报 */
@Composable
private fun CategorySection(
    title: String,
    items: List<MediaItem>,
    store: AppStore,
    progressMap: Map<String, WatchProgress>,
    onOpenDetail: (MediaItem) -> Unit,
    adaptive: AdaptiveLayout,
    firstCardFocusRequester: FocusRequester? = null,
    restoreFocusItemId: String? = null,
    onRestoreFocusConsumed: () -> Unit = {},
    // H8 小尾巴修正：恢复守卫——返回 true 才允许把焦点抢到来源海报。
    // 恢复等待期（首试 500ms + 重试循环）内用户已用方向键离开 Hero（↑导航栏 / ↓内容行）
    // 时守卫返回 false，恢复放弃并消费，避免焦点被突然拖走（「按上回导航栏时灵时不灵」根因之一）。
    restoreGuard: () -> Boolean = { true },
    watchedState: WatchedStateSnapshot = WatchedStateSnapshot(),
    onLongPressItem: ((MediaItem) -> Unit)? = null,
    onItemBoundsChanged: ((String, Rect) -> Unit)? = null
) {
    val rowListState = rememberLazyListState()
    val itemReqs = remember { mutableMapOf<String, FocusRequester>() }
    fun reqFor(id: String): FocusRequester = itemReqs.getOrPut(id) { FocusRequester() }

    LaunchedEffect(restoreFocusItemId) {
        val targetId = restoreFocusItemId ?: return@LaunchedEffect
        val restoreIdx = items.indexOfFirst { it.id == targetId }
        if (restoreIdx < 0) {
            onRestoreFocusConsumed()
            return@LaunchedEffect
        }
        val visible = rowListState.layoutInfo.visibleItemsInfo.any { it.index == restoreIdx }
        if (!visible) {
            runCatching { rowListState.scrollToItem(restoreIdx) }
        }
        delay(16)
        val targetReq = if (restoreIdx == 0 && firstCardFocusRequester != null) firstCardFocusRequester else reqFor(targetId)
        repeat(8) {
            if (!restoreGuard()) {
                onRestoreFocusConsumed()
                return@LaunchedEffect
            }
            if (runCatching { targetReq.requestFocus() }.isSuccess) {
                onRestoreFocusConsumed()
                return@LaunchedEffect
            }
            delay(25)
        }
    }

    val scale = tvUiScale()
    // 3.1 安全边距：约屏宽 4%
    val safeMargin = with(LocalDensity.current) { (LocalConfiguration.current.screenWidthDp * 0.04f).dp }
    // 3.2 竖版海报卡：H23 整体小一档——一行露出约 5.5 张（原 4.5 张，一屏多露一些）
    // 卡宽 = (屏宽 - 起始安全边距 - 5 个卡间距) / 5.5
    val cardGap = (14f * scale).dp
    val posterWidth = with(LocalDensity.current) {
        ((LocalConfiguration.current.screenWidthDp - safeMargin.value - 5f * cardGap.value) / 5.5f).dp
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = (40f * scale).dp)
    ) {
        // 3.2 分区标题：左对齐白色粗体，约屏高 2.5%（1080p 下约 28px），与卡片间距约 16px
        Text(
            text = title,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (LocalConfiguration.current.screenHeightDp * 0.025f).coerceAtLeast(16f).sp,
            modifier = Modifier.padding(horizontal = safeMargin)
        )
        Spacer(Modifier.height((16f * scale).dp))
        LazyRow(
            state = rowListState,
            horizontalArrangement = Arrangement.spacedBy(cardGap),
            contentPadding = PaddingValues(
                start = safeMargin,
                end = safeMargin,
                // 上下留白：容纳聚焦放大 1.04 + 海报下方两行标题，且不与下一行分区标题拥挤
                top = (14f * scale).dp,
                bottom = (36f * scale).dp
            )
        ) {
            itemsIndexed(items, key = { _, it -> it.id }) { idx, item ->
                ImmersivePosterCard(
                    item = item,
                    store = store,
                    progress = progressMap[item.id],
                    focused = false,
                    onFocus = {},
                    onClick = { onOpenDetail(item) },
                    focusRequester = if (idx == 0 && firstCardFocusRequester != null) firstCardFocusRequester else reqFor(item.id),
                    width = posterWidth,
                    watched = watchedState.isItemWatched(item),
                    onLongPress = onLongPressItem?.let { cb -> { cb(item) } },
                    onBoundsChanged = onItemBoundsChanged?.let { cb -> { rect -> cb(item.id, rect) } }
                )
            }
        }
    }
}

/**
 * 静态低分辨率预模糊覆盖层（复用 DownscaleBlurDesatTransformation）：
 * 解码阶段一次性生成模糊缩略图，滚动期间仅在 graphicsLayer 绘制阶段修改 alpha，
 * 彻底消除逐帧 Modifier.blur RenderEffect 重建与父级每像素重组。
 */
@Composable
internal fun PreBlurredBackdropOverlay(
    model: Any?,
    alphaProvider: () -> Float,
    darkTintAlpha: Float = 0.50f,
    modifier: Modifier = Modifier
) {
    if (model == null) return
    val context = LocalContext.current
    val transformation = remember { DownscaleBlurDesatTransformation() }
    val request = remember(model, context) {
        ImageRequest.Builder(context)
            .data(model)
            .size(LibraryMotion.BackdropDecodeWidth, LibraryMotion.BackdropDecodeHeight)
            .transformations(transformation)
            .allowHardware(false)
            .build()
    }
    Box(
        modifier = modifier.graphicsLayer { alpha = alphaProvider().coerceIn(0f, 1f) }
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (darkTintAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF040812).copy(alpha = darkTintAlpha))
            )
        }
    }
}

/** 横版背景图：优先 backdrop（本地/远程），回退竖版海报居中裁剪（不模糊，保持构图） */
@Composable
private fun BackdropArtwork(
    item: MediaItem,
    store: AppStore,
    contentScale: ContentScale = ContentScale.Crop,
    modifier: Modifier = Modifier
) {
    val model = remember(item.meta?.backdropLocal, item.meta?.backdropUrl, item.coverLocal, item.coverRemote) {
        store.resolveBackdropModel(item)
    }
    if (model != null) {
        SubcomposeAsyncImage(
            model = model,
            contentDescription = item.title,
            contentScale = contentScale,
            modifier = modifier,
            loading = {
                Box(Modifier.fillMaxSize().background(ObsidianColors.Bg))
            },
            error = {
                // 回退：竖版海报放大模糊（仅在横版图加载失败时）
                PosterArtwork(item = item, store = store, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(20.dp).scale(1.1f))
            }
        )
    } else {
        PosterArtwork(item = item, store = store, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(20.dp).scale(1.1f))
    }
}

/** 焦点影片信息面板（Cinematic Hero 左下方）：纯文字叠加在背景上，无独立卡片 */
@Composable
private fun FocusedInfoPanel(
    item: MediaItem,
    store: AppStore,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        // 片名：优先显示海报同款透明标题 logo（艺术字），无 logo 时回退普通白色大字标题。
        ClearLogoTitle(
            item = item,
            title = item.title,
            modifier = Modifier.fillMaxWidth()
        )

        // 元信息行：年份 · 类型 · 画质/HDR
        val metaParts = buildList {
            item.year?.let { add(it.toString()) }
            item.meta?.genres?.firstOrNull()?.let { add(it) }
            item.bestQuality.resolution.takeIf { it.isNotBlank() }?.let { add(it) }
            if (item.hasHdr) add("HDR")
        }
        if (metaParts.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = metaParts.joinToString(" · "),
                color = Color.White.copy(alpha = 0.75f),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // 评分行：H23 与详情页统一四评分图标（TMDB 星标 / IMDb 黄徽标 / 烂番茄小番茄 / Metacritic M 徽标），
        // 只读本地已存评分（不在 Hero 触发 OMDb 查询，进详情页补查存下后 Hero 自然显示）；
        // 查不到的评分不显示图标也不占位。
        val imdbRating = item.meta?.imdbRating.orEmpty()
        val rtRating = item.meta?.rottenTomatoes.orEmpty()
        val mcRating = item.meta?.metacritic.orEmpty()
        val isTmdb = item.meta?.source == "tmdb"
        val hasTmdb = item.rating > 0.1
        val hasAnyRating = hasTmdb || imdbRating.isNotBlank() || rtRating.isNotBlank() || mcRating.isNotBlank()
        if (hasAnyRating) {
            Spacer(Modifier.height(6.dp))
            val ratingIcon = 13.5.dp
            val valueStyle = TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (hasTmdb) {
                    HeroRatingItem(
                        icon = {
                            if (isTmdb) {
                                TmdbMark(ratingIcon)
                            } else {
                                Icon(Icons.Rounded.Star, null, tint = ObsidianColors.StarAmber, modifier = Modifier.size(ratingIcon))
                            }
                        },
                        value = String.format("%.1f", item.rating),
                        style = valueStyle
                    )
                    Spacer(Modifier.width(10.dp))
                }
                if (imdbRating.isNotBlank()) {
                    HeroRatingItem(
                        icon = { ImdbMark(ratingIcon) },
                        value = imdbRating,
                        style = valueStyle.copy(color = Color.White.copy(alpha = 0.92f))
                    )
                    Spacer(Modifier.width(10.dp))
                }
                if (rtRating.isNotBlank()) {
                    val pct = rtRating.removeSuffix("%").toIntOrNull() ?: 0
                    HeroRatingItem(
                        icon = { RottenTomatoMark(pct, ratingIcon) },
                        value = rtRating,
                        style = valueStyle.copy(color = Color.White.copy(alpha = 0.92f))
                    )
                    Spacer(Modifier.width(10.dp))
                }
                if (mcRating.isNotBlank()) {
                    val score = mcRating.toIntOrNull() ?: 0
                    HeroRatingItem(
                        icon = { MetacriticMark(score, ratingIcon) },
                        value = mcRating,
                        style = valueStyle.copy(color = Color.White.copy(alpha = 0.88f))
                    )
                    Spacer(Modifier.width(10.dp))
                }
                if (!isTmdb) {
                    item.meta?.source?.takeIf { it.isNotBlank() }?.let { src ->
                        Text(
                            text = when (src) {
                                "douban" -> "豆瓣"
                                "maoyan" -> "猫眼"
                                else -> src.uppercase()
                            },
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // 简介（约三行）
        val intro = item.meta?.intro.orEmpty()
        if (intro.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = intro,
                color = Color.White.copy(alpha = 0.82f),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }

    }
}

/** Hero 评分项：图标 + 数字，图标与数字同高对齐（与详情页评分行同规格） */
@Composable
private fun HeroRatingItem(
    icon: @Composable () -> Unit,
    value: String,
    style: TextStyle
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        icon()
        Spacer(Modifier.width(4.dp))
        Text(
            text = value,
            style = style,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Hero 片名：统一规格的艺术字标题框。
 *
 * H7 规格（不同影片必须视觉一致）：
 * - 先裁掉 Logo 图四周透明留白（见 [ClearLogoCache]），再按裁后真实比例测量；
 * - 所有 Logo 装进同一固定框：最大宽 36% 屏宽、最大高 16% 屏高，等比缩放不拉伸；
 * - 统一左对齐 + 底边对齐（框内 BottomStart），与下方元信息行同左边界；
 * - 无 Logo / 加载中 / 加载失败：文字标题放在同一个框里，位置不跳。
 */
@Composable
private fun ClearLogoTitle(
    item: MediaItem,
    title: String,
    modifier: Modifier = Modifier
) {
    val logoPath = item.clearLogoPath
    var logo by remember(item.id, logoPath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(item.id, logoPath) {
        logo = if (logoPath.isBlank()) null else ClearLogoCache.load(logoPath)
    }

    val cfg = LocalConfiguration.current
    val maxW = (cfg.screenWidthDp * 0.36f).dp
    val maxH = (cfg.screenHeightDp * 0.16f).dp

    Box(
        modifier = modifier.height(maxH),
        contentAlignment = Alignment.BottomStart
    ) {
        val bmp = logo
        if (bmp != null && bmp.height > 0) {
            val ratio = bmp.width.toFloat() / bmp.height.toFloat()
            // 等比缩放进固定框：先按高度贴合，宽度超限则改按宽度贴合
            val h = if (maxH * ratio <= maxW) maxH else maxW / ratio
            val w = h * ratio
            Image(
                bitmap = bmp,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(w, h)
            )
        } else {
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 40.sp,
                    lineHeight = 46.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.shadow(12.dp, RoundedCornerShape(4.dp), spotColor = Color(0x99000000))
            )
        }
    }
}

/** 单张竖版海报卡（3.2 规格 + 项目方修订）：2:3 海报 + 下方两行标题（片名 / 年份·类型或评分）。
 *  聚焦 = 放大 1.04 + 提亮 + 很淡的白色细描边，200ms 平滑过渡；聚焦时标题变纯白。
 *  rank 非空时在海报左上角叠加超大排名数字（榜单行用；普通分类行不传）。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ImmersivePosterCard(
    item: MediaItem,
    store: AppStore,
    progress: WatchProgress?,
    focused: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    focusRequester: FocusRequester?,
    width: Dp,
    rank: Int? = null,
    strongFocus: Boolean = false,
    dimWhenUnfocused: Boolean = false,
    watched: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    onBoundsChanged: ((Rect) -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    // 用真实焦点状态（collectIsFocusedAsState）作为视觉事实来源，
    // 同时兼顾父级 focused（用于初始恢复焦点时，焦点尚未落到 clickable 上的过渡态）。
    val isFocused by interaction.collectIsFocusedAsState()
    val effectivelyFocused = focused || isFocused
    val density = LocalDensity.current.density
    val libMetrics = if (strongFocus) com.quarkbox.app.ui.library.LibraryTheme.metrics else null

    val scale by animateFloatAsState(
        targetValue = when {
            effectivelyFocused && strongFocus -> com.quarkbox.app.ui.library.LibraryMotion.FocusScaleCard
            effectivelyFocused -> 1.04f
            else -> 1f
        },
        animationSpec = if (strongFocus) com.quarkbox.app.ui.library.LibraryMotion.focusSpring() else tween(durationMillis = 200),
        label = "posterScale"
    )
    val liftPx by animateFloatAsState(
        targetValue = if (effectivelyFocused && libMetrics != null) {
            libMetrics.pxOffset(com.quarkbox.app.ui.library.LibraryDesignBase.FocusTranslationYDp, density)
        } else 0f,
        animationSpec = com.quarkbox.app.ui.library.LibraryMotion.focusSpring(),
        label = "posterLift"
    )
    val elevationPx by animateFloatAsState(
        targetValue = if (effectivelyFocused && libMetrics != null) {
            libMetrics.pxOffset(com.quarkbox.app.ui.library.LibraryDesignBase.FocusShadowElevationDp, density)
        } else 0f,
        animationSpec = com.quarkbox.app.ui.library.LibraryMotion.focusSpring(),
        label = "posterElevation"
    )
    val cardAlpha by animateFloatAsState(
        targetValue = when {
            !strongFocus -> 1f
            effectivelyFocused -> 1f
            dimWhenUnfocused -> com.quarkbox.app.ui.library.LibraryMotion.PosterWallUnfocusedAlpha
            else -> 1f
        },
        animationSpec = com.quarkbox.app.ui.library.LibraryMotion.focusSpring(),
        label = "posterAlpha"
    )

    // 3.1 大圆角：约卡片宽度的 6%
    val cornerRadius = (width.value * 0.06f).dp
    val posterShape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val sh = LocalConfiguration.current.screenHeightDp.toFloat()

    // 卡片下方标题：第一行片名（白色半粗体），第二行年份 · 类型（或评分），白色 60%
    val genre = item.meta?.genres?.firstOrNull()
    val subLine = buildString {
        if (item.year != null) append(item.year)
        if (!genre.isNullOrBlank()) {
            if (isNotEmpty()) append(" · ")
            append(genre)
        }
        if (isEmpty() && item.rating > 0.1) {
            append("评分 ${String.format("%.1f", item.rating)}")
        }
    }

    Box(
        modifier = Modifier
            .width(width)
            .zIndex(if (effectivelyFocused) 2f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = liftPx
                alpha = cardAlpha
                val effectiveShadow = when {
                    strongFocus -> elevationPx
                    effectivelyFocused -> 14.dp.toPx()
                    else -> 0f
                }
                if (effectiveShadow > 0f) {
                    shadowElevation = effectiveShadow
                    shape = posterShape
                    clip = false
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                        ambientShadowColor = com.quarkbox.app.ui.library.LibraryColors.FocusShadow
                        spotShadowColor = com.quarkbox.app.ui.library.LibraryColors.FocusShadow
                    }
                }
            }
            // 关键：只用 clickable（自带 focusable + 方向键导航 + OK 键），
            // 不再额外叠加 .focusable()——叠加会造成「双重焦点节点」，方向键
            // 在两张海报之间导航时焦点会迷失，表现为「卡在第一张不动」。
            // focusRequester 直接挂在 clickable 上即可。
            .let { m ->
                if (onBoundsChanged != null) {
                    m.onGloballyPositioned { coords -> onBoundsChanged(coords.boundsInRoot()) }
                } else m
            }
            .let { m ->
                if (focusRequester != null) m.focusRequester(focusRequester) else m
            }
            .onFocusChanged { st ->
                if (st.isFocused) onFocus()
            }
            .let { m ->
                if (onLongPress != null) {
                    m.tvKeyHandler(onClick = onClick, onLongPress = onLongPress)
                        .combinedClickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = onClick,
                            onLongClick = onLongPress
                        )
                } else {
                    m.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                }
            }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(posterShape)
                    // 缺图时的兜底底色（深灰玻璃底，由 FallbackPosterArt 接管内容）
                    .background(Color(0xFF23262E))
            ) {
                PosterArtwork(item = item, store = store, modifier = Modifier.fillMaxSize())

                // 3.2 聚焦提亮 + v76 审计 #4：强化纯白聚焦描边 + 极细内暗边，亮色海报上绝不隐身
                if (effectivelyFocused) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.White.copy(alpha = 0.08f))
                    )
                    if (strongFocus) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to com.quarkbox.app.ui.library.LibraryColors.FocusTopHighlightStart,
                                        com.quarkbox.app.ui.library.LibraryMotion.HighlightStopRatio to com.quarkbox.app.ui.library.LibraryColors.FocusTopHighlightEnd
                                    )
                                )
                        )
                    }
                    val ringW = if (strongFocus && libMetrics != null) libMetrics.posterWallFocusRingWidth else 2.5.dp
                    val innerShape = RoundedCornerShape((cornerRadius - ringW).coerceAtLeast(2.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(ringW)
                            .border(1.dp, Color.Black.copy(alpha = 0.42f), innerShape)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .border(ringW, Color.White, posterShape)
                    )
                }

                // 榜单排名数字：白色 85%，字号约为卡片宽度的 25%，压在海报图上层左上角
                if (rank != null) {
                    Text(
                        text = rank.toString(),
                        color = Color.White.copy(alpha = 0.85f),
                        fontWeight = FontWeight.Black,
                        fontSize = (width.value * 0.25f).sp,
                        lineHeight = (width.value * 0.28f).sp,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = (width.value * 0.05f).dp)
                    )
                }

                // 已看徽标：右上角半透明深底 + 白勾，不遮海报主体，不与纯白焦点混淆
                if (watched) {
                    com.quarkbox.app.ui.components.WatchedCornerBadge(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 6.dp)
                    )
                }
            }

            // 海报下方标题（不叠加在海报图上）
            Spacer(Modifier.height((6f * tvUiScale()).dp))
            Text(
                text = item.title,
                color = when {
                    strongFocus && effectivelyFocused -> com.quarkbox.app.ui.library.LibraryColors.TextPrimary
                    strongFocus -> com.quarkbox.app.ui.library.LibraryColors.TextSecondary
                    effectivelyFocused -> Color.White
                    else -> Color.White.copy(alpha = 0.8f)
                },
                fontWeight = if (strongFocus && effectivelyFocused) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = (sh * 0.024f).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subLine.isNotBlank()) {
                Spacer(Modifier.height((2f * tvUiScale()).dp))
                Text(
                    text = subLine,
                    color = when {
                        strongFocus && effectivelyFocused -> com.quarkbox.app.ui.library.LibraryColors.TextPrimary.copy(alpha = 0.80f)
                        strongFocus -> com.quarkbox.app.ui.library.LibraryColors.TextTertiary
                        else -> Color.White.copy(alpha = if (effectivelyFocused) 0.65f else 0.6f)
                    },
                    fontSize = (sh * 0.02f).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/* ==================== 最近播放（首页分类下方横向续看） ==================== */

@Composable
private fun RecentPlaybackRow(
    title: String = "最近播放",
    entries: List<Pair<MediaItem, WatchProgress>>,
    store: AppStore,
    onPlay: (MediaItem, WatchProgress) -> Unit,
    onOpenDetail: (MediaItem) -> Unit,
    firstCardFocusRequester: FocusRequester? = null,
    restoreFocusItemId: String? = null,
    onRestoreFocusConsumed: () -> Unit = {},
    // H8 小尾巴修正：同 CategorySection——用户已在恢复等待期开始导航则放弃恢复
    restoreGuard: () -> Boolean = { true },
    modifier: Modifier = Modifier
) {
    val rowListState = rememberLazyListState()
    val itemReqs = remember { mutableMapOf<String, FocusRequester>() }
    fun reqFor(id: String): FocusRequester = itemReqs.getOrPut(id) { FocusRequester() }
    LaunchedEffect(restoreFocusItemId) {
        val targetId = restoreFocusItemId ?: return@LaunchedEffect
        val restoreIdx = entries.indexOfFirst { it.first.id == targetId }
        if (restoreIdx < 0) {
            onRestoreFocusConsumed()
            return@LaunchedEffect
        }
        val visible = rowListState.layoutInfo.visibleItemsInfo.any { it.index == restoreIdx }
        if (!visible) {
            runCatching { rowListState.scrollToItem(restoreIdx) }
        }
        delay(16)
        val targetReq = if (restoreIdx == 0 && firstCardFocusRequester != null) firstCardFocusRequester else reqFor(targetId)
        repeat(8) {
            if (!restoreGuard()) {
                onRestoreFocusConsumed()
                return@LaunchedEffect
            }
            if (runCatching { targetReq.requestFocus() }.isSuccess) {
                onRestoreFocusConsumed()
                return@LaunchedEffect
            }
            delay(25)
        }
    }

    val scale = tvUiScale()
    val safeMargin = with(LocalDensity.current) { (LocalConfiguration.current.screenWidthDp * 0.04f).dp }

    Column(
        modifier = modifier.padding(top = (28f * scale).dp)
    ) {
        // v76 审计 #4：分区标题字号与「媒体分类 / 精选分类 / Emby 最近播放」完全对齐
        Text(
            text = title,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (LocalConfiguration.current.screenHeightDp * 0.025f).coerceAtLeast(16f).sp,
            modifier = Modifier.padding(horizontal = safeMargin)
        )
        Spacer(Modifier.height((14f * scale).dp))
        LazyRow(
            state = rowListState,
            horizontalArrangement = Arrangement.spacedBy((14f * scale).dp),
            contentPadding = PaddingValues(
                start = safeMargin,
                end = safeMargin,
                top = (10f * scale).dp,
                bottom = (16f * scale).dp
            )
        ) {
            itemsIndexed(entries, key = { _, it -> it.first.id }) { idx, (item, prog) ->
                RecentPlaybackCard(
                    item = item,
                    progress = prog,
                    store = store,
                    onPlay = { onPlay(item, prog) },
                    onOpenDetail = { onOpenDetail(item) },
                    focusRequester = if (idx == 0 && firstCardFocusRequester != null) firstCardFocusRequester else reqFor(item.id)
                )
            }
        }
    }
}

@Composable
private fun RecentPlaybackCard(
    item: MediaItem,
    progress: WatchProgress,
    store: AppStore,
    onPlay: () -> Unit,
    onOpenDetail: () -> Unit,
    focusRequester: FocusRequester? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.05f else 1f,
        animationSpec = tween(durationMillis = 200),
        label = "recentScale"
    )

    // 横版 16:9 续看卡（3.2 规格）：
    // 全幅横版剧照铺满 + 左下角叠加「播放小图标 + 进度条 + 剩余/总时长文字」，
    // 不再做中央播放圆钮；聚焦 = 放大 1.05 + 提亮，200ms 过渡。
    Box(
        modifier = Modifier
            .width(240.dp)
            .aspectRatio(16f / 9f)
            .let { m -> if (focusRequester != null) m.focusRequester(focusRequester) else m }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .zIndex(if (isFocused) 1f else 0f)
            .clip(RoundedCornerShape((240f * 0.06f).dp))
            // H10 修复③：聚焦补 2dp 纯白描边（此前仅放大 1.05 + 提亮，
            // 深色剧照底上辨识不足；描边画在 clip 形状内）
            .border(
                width = if (isFocused) 2.dp else 0.dp,
                color = if (isFocused) Color.White else Color.Transparent,
                shape = RoundedCornerShape((240f * 0.06f).dp)
            )
            .background(Color(0xFF23262E))
            .clickable(interactionSource = interaction, indication = null, onClick = onPlay)
    ) {
        // 横版剧照背景（回退竖版海报裁剪）
        BackdropArtwork(
            item = item,
            store = store,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // 底部压暗渐变，突出左下信息
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x00000000),
                            Color(0x00000000),
                            Color(0x00000000),
                            Color(0xCC000000)
                        )
                    )
                )
        )

        // 聚焦提亮（白色薄纱）
        if (isFocused) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.08f))
            )
        }

        // 左下：片名 + 「播放图标 + 进度条 + 时长」单行（白色，左下角对齐）
        val remainMs = (progress.durationMs - progress.positionMs).coerceAtLeast(0L)
        val remainStr = if (remainMs > 0L) {
            val mins = (remainMs / 60_000L).coerceAtLeast(1L)
            if (mins >= 60L) "${mins / 60L} 小时 ${mins % 60L} 分" else "$mins 分钟"
        } else ""
        val remainLabel = buildString {
            append(if (progress.episodeLabel.isNotBlank()) progress.episodeLabel else "续播")
            if (remainStr.isNotBlank()) append(" · 剩 $remainStr")
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
        ) {
            Text(
                item.title,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.shadow(4.dp, RoundedCornerShape(2.dp), spotColor = Color(0x99000000))
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 播放小图标
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(6.dp))
                // 内嵌进度条：轨道白 30%，已播放纯白
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.3f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress.fraction.coerceIn(0.03f, 1f))
                            .background(Color.White)
                    )
                }
                Spacer(Modifier.width(8.dp))
                // 剩余/总时长文字（白 80%）
                Text(
                    text = remainLabel,
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/* ==================== 独立搜索页 ==================== */

@Composable
fun SearchScreen(
    library: List<MediaItem>,
    store: AppStore,
    progressMap: Map<String, WatchProgress>,
    adaptive: AdaptiveLayout,
    onOpenDetail: (MediaItem) -> Unit,
    onPlayItem: (MediaItem, String?) -> Unit,
    // H8 焦点审计：导航栏按「下」时把焦点显式交给搜索框（几何搜索在本页不可靠，
    // 与设置页 contentFocusRequester 同一先例）
    contentFocusRequester: FocusRequester? = null,
    config: AppConfig = store.config,
    embyClient: EmbyClient? = null,
    onOpenEmbyDetail: (MediaItemUi) -> Unit = {},
    watchedState: WatchedStateSnapshot = WatchedStateSnapshot()
) {
    var query by remember { mutableStateOf("") }
    var selectedSourceId by remember { mutableStateOf("all") }
    val localRepo = remember(store) { LocalMediaRepository(store) }

    val connectedEmbyServers = remember(config.sources) {
        config.sources.filter {
            it.type.equals("emby", ignoreCase = true) && it.status.equals("connected", ignoreCase = true)
        }
    }

    // If selected Emby server was removed/disconnected, fall back to "all"
    LaunchedEffect(connectedEmbyServers) {
        if (selectedSourceId != "all" && selectedSourceId != LOCAL_LIBRARY_SOURCE_ID) {
            val validIds = connectedEmbyServers.map { embySourceId(it.id) }.toSet()
            if (selectedSourceId !in validIds) selectedSourceId = "all"
        }
    }

    val localResults = remember(library, query) {
        MultiSourceSearchCoordinator.filterLocalLibrary(library, query) { localRepo.toUi(it) }
    }

    var embySections by remember { mutableStateOf<Map<String, SearchSourceSection>>(emptyMap()) }

    // Concurrent debounced Emby search: cancels previous in-flight HTTP calls on every query change.
    LaunchedEffect(query, connectedEmbyServers, embyClient) {
        val clean = query.trim()
        if (clean.isEmpty() || embyClient == null || connectedEmbyServers.isEmpty()) {
            embySections = emptyMap()
            return@LaunchedEffect
        }
        // Mark all connected Emby servers as LOADING immediately so the user sees responsive feedback.
        embySections = connectedEmbyServers.associate { rec ->
            rec.id to SearchSourceSection(
                sourceId = embySourceId(rec.id),
                title = rec.name.ifBlank { "Emby" },
                provider = "emby",
                status = SearchSourceStatus.LOADING,
                statusLabel = "搜索中…"
            )
        }
        kotlinx.coroutines.delay(MultiSourceSearchCoordinator.SEARCH_DEBOUNCE_MS)

        connectedEmbyServers.forEach { rec ->
            launch {
                val res = MultiSourceSearchCoordinator.executeEmbySearch(
                    sourceId = embySourceId(rec.id),
                    title = rec.name.ifBlank { "Emby" },
                    timeoutMs = MultiSourceSearchCoordinator.EMBY_SEARCH_TIMEOUT_MS
                ) {
                    embyClient.searchItems(rec.id, clean, limit = 24)
                }
                embySections = embySections + (rec.id to res)
            }
        }
    }

    val allSections = remember(localResults, embySections, connectedEmbyServers, query) {
        if (query.trim().isEmpty()) {
            emptyList()
        } else {
            buildList {
                add(
                    SearchSourceSection(
                        sourceId = LOCAL_LIBRARY_SOURCE_ID,
                        title = "自建片库",
                        provider = "quark",
                        status = SearchSourceStatus.DONE,
                        statusLabel = "${localResults.size} 部",
                        items = localResults
                    )
                )
                connectedEmbyServers.forEach { rec ->
                    val sec = embySections[rec.id] ?: SearchSourceSection(
                        sourceId = embySourceId(rec.id),
                        title = rec.name.ifBlank { "Emby" },
                        provider = "emby",
                        status = SearchSourceStatus.LOADING,
                        statusLabel = "搜索中…"
                    )
                    add(sec)
                }
            }
        }
    }

    val visibleSections = remember(allSections, selectedSourceId) {
        if (selectedSourceId == "all") allSections
        else allSections.filter { it.sourceId == selectedSourceId }
    }

    val filterPills = remember(connectedEmbyServers) {
        buildList {
            add("all" to "全部")
            add(LOCAL_LIBRARY_SOURCE_ID to "自建片库")
            connectedEmbyServers.forEach { rec ->
                add(embySourceId(rec.id) to rec.name.ifBlank { "Emby" })
            }
        }
    }

    val horizPad = adaptive.horizontalPadding + 20.dp

    Column(modifier = Modifier.fillMaxSize()) {
        // 顶部搜索输入框
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
            placeholder = {
                Text(
                    if (connectedEmbyServers.isNotEmpty()) "搜索自建片库与 Emby 服务器…" else "搜索影片、演员、类型…",
                    color = Color.White.copy(alpha = 0.5f)
                )
            },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Color.White.copy(alpha = 0.6f)) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, "清空", tint = Color.White.copy(alpha = 0.7f))
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color.White.copy(alpha = 0.48f),
                unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                focusedContainerColor = Color(0x1AFFFFFF),
                unfocusedContainerColor = Color(0x1AFFFFFF),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            ),
            modifier = Modifier
                .let { m -> if (contentFocusRequester != null) m.focusRequester(contentFocusRequester) else m }
                .fillMaxWidth()
                .padding(horizontal = horizPad)
                .padding(top = 84.dp, bottom = 10.dp)
                .defaultMinSize(minHeight = 48.dp)
        )

        // 来源筛选胶囊（连接了至少一台 Emby 时显示）
        if (connectedEmbyServers.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = horizPad, vertical = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                items(filterPills, key = { "pill_${it.first}" }) { (id, label) ->
                    val selected = selectedSourceId == id
                    val interaction = remember { MutableInteractionSource() }
                    val focused by interaction.collectIsFocusedAsState()
                    val pillBg = when {
                        focused -> Color.White
                        selected -> Color.White.copy(alpha = 0.22f)
                        else -> Color(0xFF1E2026)
                    }
                    val pillFg = when {
                        focused -> Color(0xFF0E1014)
                        selected -> Color.White
                        else -> Color.White.copy(alpha = 0.72f)
                    }
                    val pillBorder = when {
                        focused -> Color.White
                        selected -> Color.White.copy(alpha = 0.45f)
                        else -> Color.White.copy(alpha = 0.12f)
                    }
                    Text(
                        text = label,
                        color = pillFg,
                        fontSize = 13.sp,
                        fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(pillBg)
                            .border(1.dp, pillBorder, RoundedCornerShape(50))
                            .onKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown &&
                                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                                ) {
                                    selectedSourceId = id
                                    true
                                } else false
                            }
                            .focusable(interactionSource = interaction)
                            .clickable(interactionSource = interaction, indication = null) {
                                selectedSourceId = id
                            }
                            .padding(horizontal = 16.dp, vertical = 7.dp)
                    )
                }
            }
        }

        if (query.isBlank()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Rounded.Search,
                        null,
                        tint = Color.White.copy(alpha = 0.3f),
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (connectedEmbyServers.isNotEmpty()) "输入关键词同时搜索自建片库与 Emby" else "输入关键词搜索片库",
                        color = Color.White.copy(alpha = 0.45f),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        } else {
            // 多源分段结果列表（固定 section key，异步 Emby 返回绝不抢夺或跳转焦点）
            LazyColumn(
                contentPadding = PaddingValues(
                    top = 6.dp,
                    bottom = 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    items = visibleSections,
                    key = { sec -> "sec_${sec.sourceId}" }
                ) { section ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizPad, vertical = 4.dp)
                        ) {
                            LibraryTheme {
                                SourceBrandLogo(
                                    provider = if (section.provider == "emby") "emby" else "quark",
                                    size = 24.dp
                                )
                            }
                            Text(
                                text = section.title,
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val badgeTone = when (section.status) {
                                SearchSourceStatus.OFFLINE,
                                SearchSourceStatus.TIMEOUT,
                                SearchSourceStatus.AUTH_EXPIRED -> RlStatusTone.DANGER
                                SearchSourceStatus.DONE -> if (section.items.isNotEmpty()) RlStatusTone.SUCCESS else RlStatusTone.NEUTRAL
                                else -> RlStatusTone.NEUTRAL
                            }
                            val badgeText = section.statusLabel.ifBlank {
                                when (section.status) {
                                    SearchSourceStatus.LOADING -> "搜索中…"
                                    SearchSourceStatus.TIMEOUT -> "超时"
                                    SearchSourceStatus.OFFLINE -> "离线"
                                    SearchSourceStatus.AUTH_EXPIRED -> "登录已过期"
                                    else -> "${section.items.size} 部"
                                }
                            }
                            LibraryTheme {
                                StatusPillBadge(
                                    label = badgeText,
                                    tone = badgeTone,
                                    showDot = section.status != SearchSourceStatus.IDLE
                                )
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        when {
                            section.items.isNotEmpty() -> {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    contentPadding = PaddingValues(horizontal = horizPad, vertical = 6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(
                                        items = section.items,
                                        key = { it.id }
                                    ) { item ->
                                        val localItem = item.localMediaItem
                                        if (localItem != null) {
                                            ImmersivePosterCard(
                                                item = localItem,
                                                store = store,
                                                progress = progressMap[localItem.id],
                                                focused = false,
                                                onFocus = {},
                                                onClick = { onOpenDetail(localItem) },
                                                focusRequester = null,
                                                width = 148.dp,
                                                watched = watchedState.isItemWatched(localItem)
                                            )
                                        } else {
                                            EmbyPosterCard(
                                                item = item,
                                                width = 148.dp,
                                                onClick = { onOpenEmbyDetail(item) }
                                            )
                                        }
                                    }
                                }
                            }
                            section.status == SearchSourceStatus.LOADING -> {
                                Text(
                                    text = "正在搜索「${query.trim()}」…",
                                    color = Color.White.copy(alpha = 0.50f),
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = horizPad, vertical = 6.dp)
                                )
                            }
                            section.status == SearchSourceStatus.TIMEOUT -> {
                                Text(
                                    text = "请求超过 4 秒已超时，不影响其他来源搜索",
                                    color = Color(0xFFFFB74D),
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = horizPad, vertical = 6.dp)
                                )
                            }
                            section.status == SearchSourceStatus.OFFLINE -> {
                                Text(
                                    text = "该来源当前离线或不可达，不影响其他来源搜索",
                                    color = Color(0xFFFF8A80),
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = horizPad, vertical = 6.dp)
                                )
                            }
                            section.status == SearchSourceStatus.AUTH_EXPIRED -> {
                                Text(
                                    text = "登录已过期，请前往资源库重新登录",
                                    color = Color(0xFFFF8A80),
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = horizPad, vertical = 6.dp)
                                )
                            }
                            else -> {
                                Text(
                                    text = "未找到与「${query.trim()}」匹配的影片",
                                    color = Color.White.copy(alpha = 0.45f),
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = horizPad, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ==================== Continue Watching Tab ==================== */

@Composable
fun ContinueWatchingScreen(
    library: List<MediaItem>,
    progressMap: Map<String, WatchProgress>,
    store: AppStore,
    adaptive: AdaptiveLayout,
    onPlayItem: (MediaItem, String) -> Unit,
    onOpenDetail: (MediaItem) -> Unit,
    onRemoveProgress: (String) -> Unit
) {
    val entries = remember(library, progressMap) {
        val byId = library.associateBy { it.id }
        progressMap.values
            .filter { byId.containsKey(it.itemId) && it.positionMs > 0L }
            .sortedByDescending { it.updatedAt }
            .mapNotNull { p -> byId[p.itemId]?.let { it to p } }
    }

    val hPad = adaptive.horizontalPadding

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = hPad, vertical = 16.dp)
        ) {
            Icon(Icons.Rounded.History, null, tint = ObsidianColors.TextSecondary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Text("观看记录", color = ObsidianColors.TextPrimary, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.weight(1f))
            if (entries.isNotEmpty()) {
                Text("${entries.size} 条记录", color = ObsidianColors.TextMuted, style = MaterialTheme.typography.labelLarge)
            }
        }

        if (entries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Rounded.PlayCircle,
                        null,
                        tint = ObsidianColors.TextMuted.copy(alpha = 0.5f),
                        modifier = Modifier.size(54.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("还没有观看记录", color = ObsidianColors.TextSecondary, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text("开始观看任意影片后，这里会自动记录续播进度", color = ObsidianColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(adaptive.continueGridColumns),
                contentPadding = PaddingValues(horizontal = hPad, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(entries, key = { it.first.id }) { (item, prog) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ContinueWatchingCard(
                            item = item,
                            progress = prog,
                            store = store,
                            onPlay = { onPlayItem(item, prog.fid.ifBlank { item.defaultFid }) },
                            onOpenDetail = { onOpenDetail(item) },
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onRemoveProgress(item.id) }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "删除记录",
                                tint = ObsidianColors.TextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

/* ==================== Cloud Drive Folder Browser ==================== */

@Composable
fun CloudBrowserScreen(
    quarkClient: QuarkClient,
    netdisk115Client: Netdisk115Client,
    config: AppConfig,
    quarkLoggedIn: Boolean,
    net115LoggedIn: Boolean,
    adaptive: AdaptiveLayout,
    onLoginClick: (String) -> Unit,
    onSaveRootsAndScan: (List<ScanRoot>) -> Unit,
    onDirectPlayFile: (QuarkFileEntry) -> Unit
) {
    val scope = rememberCoroutineScope()
    var activeProvider by remember(quarkLoggedIn, net115LoggedIn) {
        mutableStateOf(if (!quarkLoggedIn && net115LoggedIn) "115" else "quark")
    }
    val providerLoggedIn = if (activeProvider == "115") net115LoggedIn else quarkLoggedIn
    val breadcrumbs = remember(activeProvider) {
        mutableStateListOf(ScanRoot("0", if (activeProvider == "115") "115 全部文件" else "夸克全部文件", "/", activeProvider))
    }
    var entries by remember { mutableStateOf<List<QuarkFileEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    var selectedRoots by remember(config.scanRoots) {
        mutableStateOf(config.scanRoots.associateBy { "${it.provider}:${it.fid}" })
    }

    val currentDir = breadcrumbs.last()

    fun loadFolder(dir: ScanRoot) {
        if (!providerLoggedIn) return
        loading = true
        errorMsg = ""
        scope.launch {
            try {
                val rawList = if (activeProvider == "115") {
                    netdisk115Client.listDir(dir.fid)
                } else {
                    quarkClient.listDir(dir.fid)
                }
                entries = rawList.map {
                    val prefix = if (dir.path == "/") "" else dir.path.trimEnd('/')
                    it.copy(path = "$prefix/${it.name}", provider = activeProvider)
                }
            } catch (e: Exception) {
                errorMsg = e.message ?: "读取目录失败"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(activeProvider, providerLoggedIn, currentDir.fid) {
        entries = emptyList()
        errorMsg = ""
        if (providerLoggedIn) loadFolder(currentDir)
    }

    val hPad = adaptive.horizontalPadding

    Column(modifier = Modifier.fillMaxSize()) {
        // Header + Action button
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = hPad, vertical = 14.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (activeProvider == "115") "115 网盘目录" else "夸克网盘目录",
                    color = ObsidianColors.TextPrimary,
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = if (selectedRoots.isEmpty()) "勾选影视文件夹加入片库，或直接点击视频播放"
                    else "已选 ${selectedRoots.size} 个同步目录：${selectedRoots.values.joinToString("、") { (if (it.provider == "115") "[115]" else "[夸克]") + it.name }}",
                    color = ObsidianColors.TextSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (providerLoggedIn) {
                Button(
                    onClick = {
                        val list = if (selectedRoots.isEmpty()) listOf(currentDir) else selectedRoots.values.toList()
                        onSaveRootsAndScan(list)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianColors.Accent,
                        contentColor = ObsidianColors.OnAccent
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.Sync, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (selectedRoots.isEmpty()) "同步当前目录" else "保存并同步 (${selectedRoots.size})",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Cloud Provider Switcher Bar
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = hPad)
                .padding(bottom = 8.dp)
        ) {
            FilterChip(
                selected = activeProvider == "quark",
                onClick = { activeProvider = "quark" },
                label = { Text(if (quarkLoggedIn) "夸克网盘 · 已连" else "夸克网盘") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = ObsidianColors.AccentDim,
                    selectedLabelColor = ObsidianColors.AccentBright,
                    containerColor = ObsidianColors.Card,
                    labelColor = ObsidianColors.TextSecondary
                )
            )
            FilterChip(
                selected = activeProvider == "115",
                onClick = { activeProvider = "115" },
                label = { Text(if (net115LoggedIn) "115 网盘 · 已连" else "115 网盘") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = ObsidianColors.AccentDim,
                    selectedLabelColor = ObsidianColors.AccentBright,
                    containerColor = ObsidianColors.Card,
                    labelColor = ObsidianColors.TextSecondary
                )
            )
        }

        if (!providerLoggedIn) {
            Box(modifier = Modifier.fillMaxSize().padding(hPad), contentAlignment = Alignment.Center) {
                EmptyLibraryPrompt(
                    loggedIn = false,
                    onLoginClick = { onLoginClick(activeProvider) },
                    onChooseFolders = {},
                    onScanAll = {}
                )
            }
            return
        }

        // Breadcrumb Navigation Bar
        LazyRow(
            contentPadding = PaddingValues(horizontal = hPad),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(ObsidianColors.Surface)
                .padding(vertical = 8.dp)
        ) {
            items(breadcrumbs.size) { index ->
                val crumb = breadcrumbs[index]
                val isLast = index == breadcrumbs.lastIndex
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = crumb.name,
                        color = if (isLast) ObsidianColors.AccentBright else ObsidianColors.TextSecondary,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = !isLast) {
                                while (breadcrumbs.size > index + 1) {
                                    breadcrumbs.removeAt(breadcrumbs.lastIndex)
                                }
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                    if (!isLast) {
                        Icon(
                            Icons.Rounded.ChevronRight,
                            null,
                            tint = ObsidianColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = ObsidianColors.BorderSubtle)

        when {
            loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ObsidianColors.Accent)
                }
            }
            errorMsg.isNotBlank() -> {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(errorMsg, color = ObsidianColors.Error)
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = { loadFolder(currentDir) }) {
                            Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("重新加载", color = ObsidianColors.TextPrimary)
                        }
                    }
                }
            }
            entries.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("此文件夹为空", color = ObsidianColors.TextMuted)
                }
            }
            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = hPad, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(entries, key = { "${it.provider}:${it.fid}" }) { entry ->
                        val isVideo = !entry.isDir && MediaParser.isVideo(entry.name)
                        val isSub = !entry.isDir && MediaParser.isSubtitle(entry.name)
                        val rootKey = "${entry.provider}:${entry.fid}"
                        val checked = selectedRoots.containsKey(rootKey)

                        Surface(
                            onClick = {
                                when {
                                    entry.isDir -> breadcrumbs.add(ScanRoot(entry.fid, entry.name, entry.path, entry.provider))
                                    isVideo -> onDirectPlayFile(entry)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianColors.Surface,
                            border = BorderStroke(
                                1.dp,
                                if (checked) ObsidianColors.Accent.copy(alpha = 0.65f) else ObsidianColors.BorderSubtle
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Icon(
                                    imageVector = when {
                                        entry.isDir -> Icons.Rounded.Folder
                                        isVideo -> Icons.Rounded.Movie
                                        isSub -> Icons.Rounded.Subtitles
                                        else -> Icons.Rounded.Folder
                                    },
                                    contentDescription = null,
                                    tint = when {
                                        entry.isDir -> ObsidianColors.Accent
                                        isVideo -> ObsidianColors.Info
                                        isSub -> ObsidianColors.Success
                                        else -> ObsidianColors.TextMuted
                                    },
                                    modifier = Modifier.size(26.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.name,
                                        color = ObsidianColors.TextPrimary,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = when {
                                        entry.isDir -> "文件夹 · 点击进入"
                                        isVideo -> "${formatFileSize(entry.size)} · 点击直接播放"
                                        isSub -> "外挂字幕 · ${formatFileSize(entry.size)}"
                                        else -> formatFileSize(entry.size)
                                    }
                                    Text(sub, color = ObsidianColors.TextMuted, style = MaterialTheme.typography.labelSmall)
                                }

                                if (entry.isDir) {
                                    IconButton(
                                        onClick = {
                                            selectedRoots = selectedRoots.toMutableMap().apply {
                                                if (checked) remove(rootKey)
                                                else put(rootKey, ScanRoot(entry.fid, entry.name, entry.path, entry.provider))
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                            contentDescription = "选为影视目录",
                                            tint = if (checked) ObsidianColors.Accent else ObsidianColors.TextMuted
                                        )
                                    }
                                } else if (isVideo) {
                                    Icon(
                                        Icons.Rounded.PlayCircle,
                                        contentDescription = "播放",
                                        tint = ObsidianColors.Accent,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ==================== Adaptive Settings Screen ==================== */

/* ==================== GitHub Release Auto-Update Dialog ==================== */

@Composable
fun AppUpdateDialog(
    info: AppUpdateInfo,
    downloading: Boolean,
    progress: UpdateDownloadProgress?,
    errorMsg: String,
    needInstallPermission: Boolean,
    downloadedReady: Boolean,
    onStartDownload: () -> Unit,
    onInstallDownloaded: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val primaryFocus = remember { FocusRequester() }
    val cancelFocus = remember { FocusRequester() }

    LaunchedEffect(downloading, downloadedReady, needInstallPermission) {
        val target = if (downloading) cancelFocus else primaryFocus
        repeat(6) {
            kotlinx.coroutines.delay(50L)
            if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        com.quarkbox.app.ui.library.LibraryTheme {
            val metrics = com.quarkbox.app.ui.library.LibraryTheme.metrics
            val cardShape = RoundedCornerShape(metrics.menuRadius)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(com.quarkbox.app.ui.library.LibraryColors.Scrim)
                    .padding(horizontal = 32.dp, vertical = 24.dp)
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 540.dp)
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(com.quarkbox.app.ui.library.LibraryColors.SurfaceElevated, cardShape)
                        .border(1.dp, com.quarkbox.app.ui.library.LibraryColors.Hairline, cardShape)
                        .padding(24.dp)
                ) {
                    Text(
                        text = "发现新版本",
                        color = com.quarkbox.app.ui.library.LibraryColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.14f))
                                .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${info.currentDisplayVersion} → ${info.latestDisplayVersion}",
                                color = com.quarkbox.app.ui.library.LibraryColors.TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (info.assetSize > 0L) {
                            Text(
                                text = formatFileSize(info.assetSize),
                                color = com.quarkbox.app.ui.library.LibraryColors.TextSecondary,
                                fontSize = 12.5.sp
                            )
                        }
                    }
                    if (info.assetName.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "安装包：${info.assetName}",
                            color = com.quarkbox.app.ui.library.LibraryColors.TextTertiary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "更新说明",
                        color = com.quarkbox.app.ui.library.LibraryColors.TextSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(164.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .border(1.dp, com.quarkbox.app.ui.library.LibraryColors.Hairline, RoundedCornerShape(12.dp))
                    ) {
                        val notesScroll = rememberScrollState()
                        Text(
                            text = info.releaseNotes.ifBlank { "本次更新包含功能升级与体验优化，建议更新到最新版本。" },
                            color = com.quarkbox.app.ui.library.LibraryColors.TextPrimary.copy(alpha = 0.88f),
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier
                                .verticalScroll(notesScroll)
                                .padding(14.dp)
                        )
                    }

                    if (downloading) {
                        val prog = progress ?: UpdateDownloadProgress("正在准备下载…")
                        val pctInt = (prog.percent.coerceIn(0f, 1f) * 100f).toInt()
                        val sizeText = if (prog.totalBytes > 0L) {
                            "${formatFileSize(prog.bytesReceived)} / ${formatFileSize(prog.totalBytes)} · $pctInt%"
                        } else if (prog.bytesReceived > 0L) {
                            formatFileSize(prog.bytesReceived)
                        } else {
                            ""
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = prog.stage,
                                color = com.quarkbox.app.ui.library.LibraryColors.TextPrimary.copy(alpha = 0.90f),
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (sizeText.isNotBlank()) {
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = sizeText,
                                    color = com.quarkbox.app.ui.library.LibraryColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (prog.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { prog.percent.coerceIn(0f, 1f) },
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.16f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        } else {
                            LinearProgressIndicator(
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.16f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }
                    }

                    if (needInstallPermission && downloadedReady) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "安装包已下载完成。请先开启「安装未知应用」权限，授权后点击「立即安装」由系统安装器完成校验并更新。",
                            color = com.quarkbox.app.ui.library.LibraryColors.TextPrimary.copy(alpha = 0.88f),
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp
                        )
                    } else if (downloadedReady && !downloading && errorMsg.isBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "安装包已下载完成，正在调起系统安装器…",
                            color = com.quarkbox.app.ui.library.LibraryColors.TextSecondary,
                            fontSize = 12.5.sp
                        )
                    }

                    if (errorMsg.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = errorMsg,
                            color = com.quarkbox.app.ui.library.LibraryColors.Danger,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp
                        )
                    }

                    Spacer(Modifier.height(20.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        when {
                            downloading -> {
                                UpdateDialogPill(
                                    label = "取消下载",
                                    emphasized = true,
                                    onClick = onDismiss,
                                    modifier = Modifier.focusRequester(cancelFocus)
                                )
                            }
                            needInstallPermission && downloadedReady -> {
                                UpdateDialogPill(
                                    label = "暂不安装",
                                    emphasized = false,
                                    onClick = onDismiss
                                )
                                UpdateDialogPill(
                                    label = "去授权",
                                    emphasized = false,
                                    onClick = onOpenPermissionSettings
                                )
                                UpdateDialogPill(
                                    label = "立即安装",
                                    emphasized = true,
                                    onClick = onInstallDownloaded,
                                    modifier = Modifier.focusRequester(primaryFocus)
                                )
                            }
                            downloadedReady -> {
                                UpdateDialogPill(
                                    label = "关闭",
                                    emphasized = false,
                                    onClick = onDismiss
                                )
                                UpdateDialogPill(
                                    label = "立即安装",
                                    emphasized = true,
                                    onClick = onInstallDownloaded,
                                    modifier = Modifier.focusRequester(primaryFocus)
                                )
                            }
                            else -> {
                                UpdateDialogPill(
                                    label = "暂不更新",
                                    emphasized = false,
                                    onClick = onDismiss
                                )
                                UpdateDialogPill(
                                    label = if (errorMsg.isNotBlank()) "重试下载" else "立即更新",
                                    emphasized = true,
                                    onClick = onStartDownload,
                                    modifier = Modifier.focusRequester(primaryFocus)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateDialogPill(
    label: String,
    emphasized: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    val bg = when {
        focused -> Color.White
        emphasized -> Color.White.copy(alpha = 0.20f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val fg = when {
        focused -> Color(0xFF12151C)
        else -> com.quarkbox.app.ui.library.LibraryColors.TextPrimary
    }
    val borderColor = when {
        focused -> Color.Transparent
        emphasized -> Color.White.copy(alpha = 0.28f)
        else -> com.quarkbox.app.ui.library.LibraryColors.Hairline
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp)
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 13.5.sp,
            fontWeight = if (focused || emphasized) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

