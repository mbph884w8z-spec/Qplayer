package com.quarkbox.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.SubcomposeAsyncImage
import com.quarkbox.app.QuarkBoxApp
import com.quarkbox.app.data.EmbyResumeEntry
import com.quarkbox.app.data.EmbyServerCatalogState
import com.quarkbox.app.data.EmbyView
import com.quarkbox.app.data.HeroCarouselHelper
import com.quarkbox.app.data.MediaItemUi
import com.quarkbox.app.ui.components.ClearLogoCache
import com.quarkbox.app.ui.components.FallbackPosterArt
import com.quarkbox.app.ui.components.HeroFocusArrows
import com.quarkbox.app.ui.components.HeroPaginationDots
import com.quarkbox.app.ui.components.TmdbMark
import com.quarkbox.app.ui.library.LibraryColors
import com.quarkbox.app.ui.library.LibraryDesignBase
import com.quarkbox.app.ui.library.LibraryTheme
import com.quarkbox.app.ui.library.PillButton
import com.quarkbox.app.ui.theme.AdaptiveLayout
import com.quarkbox.app.ui.theme.ObsidianColors
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.quarkbox.app.ui.components.HideWatchedFilterPill
import com.quarkbox.app.ui.library.ContextMenuHeader
import com.quarkbox.app.ui.library.ContextMenuItem
import com.quarkbox.app.ui.library.ContextMenuOverlay
import com.quarkbox.app.ui.library.tvKeyHandler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun EmbyHomeFeed(
    serverName: String,
    hiddenViewIds: Set<String>,
    catalogState: EmbyServerCatalogState?,
    adaptive: AdaptiveLayout,
    contentFocusRequester: FocusRequester?,
    navFocusRequester: FocusRequester?,
    onScrollProgressChange: (Float) -> Unit,
    onRetry: () -> Unit,
    onRelogin: () -> Unit,
    onOpenViewWall: (EmbyView) -> Unit,
    onItemClick: (MediaItemUi, String) -> Unit,
    isBackgroundCovered: Boolean = false,
    restoreFocusTarget: String? = null,
    onRestoreFocusConsumed: () -> Unit = {},
    sourceResetTick: Int = 0,
    onToggleItemPlayed: ((MediaItemUi, Boolean) -> Unit)? = null
) {
    val visibleViews = remember(catalogState?.views, hiddenViewIds) {
        catalogState?.views.orEmpty().filterNot { it.id in hiddenViewIds }
    }
    val featuredItems = catalogState?.featuredItems.orEmpty()
    val heroRandom = remember(serverName, sourceResetTick) { kotlin.random.Random(kotlin.random.Random.nextLong()) }
    val selectedHeroIdsHolder = remember(serverName, sourceResetTick) { mutableStateOf<List<String>>(emptyList()) }
    val featuredIdSignature = remember(featuredItems) { featuredItems.map { it.id } }
    val selectedHeroIds = remember(featuredIdSignature, serverName, sourceResetTick) {
        HeroCarouselHelper.reconcileHeroSelection(
            currentIds = selectedHeroIdsHolder.value,
            allItems = featuredItems,
            idOf = { it.id },
            hasBackdrop = { it.backdropModel != null },
            random = heroRandom
        ).also { selectedHeroIdsHolder.value = it }
    }
    val heroPool = remember(featuredItems, selectedHeroIds) {
        val byId = featuredItems.associateBy { it.id }
        selectedHeroIds.mapNotNull { byId[it] }
    }
    var heroIndex by remember(serverName, sourceResetTick) { mutableIntStateOf(0) }
    val safeHeroIndex = if (heroPool.isEmpty()) 0 else heroIndex.coerceIn(0, heroPool.lastIndex)
    val heroItem = heroPool.getOrNull(safeHeroIndex)

    val listState = rememberLazyListState()
    val density = LocalDensity.current
    var contextMenuTarget by remember { mutableStateOf<Pair<MediaItemUi, String>?>(null) }
    var contextMenuBounds by remember { mutableStateOf<Rect?>(null) }
    val cardBounds = remember { mutableMapOf<String, Rect>() }
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val screenHeightPx = with(density) { screenHeightDp.dp.toPx().coerceAtLeast(1f) }

    LaunchedEffect(sourceResetTick) {
        if (sourceResetTick > 0) {
            heroIndex = 0
            runCatching { listState.scrollToItem(0, 0) }
            onScrollProgressChange(0f)
        }
    }

    val isAtTop by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }
    }

    LaunchedEffect(heroPool.size, isAtTop, isBackgroundCovered) {
        if (heroPool.size > 1 && isAtTop && !isBackgroundCovered) {
            while (true) {
                delay(6500L)
                heroIndex = (heroIndex + 1) % heroPool.size
            }
        }
    }

    val scrollProgressState = remember(listState, screenHeightPx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / (screenHeightPx * 0.48f)).coerceIn(0f, 1f)
        }
    }
    LaunchedEffect(scrollProgressState) {
        snapshotFlow { scrollProgressState.value }.collect { onScrollProgressChange(it) }
    }

    val itemReqs = remember(serverName, sourceResetTick) { mutableMapOf<String, FocusRequester>() }
    fun reqFor(key: String): FocusRequester = itemReqs.getOrPut(key) { FocusRequester() }
    val resumeRowState = rememberLazyListState()
    val viewRowStates = remember(serverName, sourceResetTick) { mutableMapOf<String, androidx.compose.foundation.lazy.LazyListState>() }

    LaunchedEffect(restoreFocusTarget, isBackgroundCovered) {
        val token = restoreFocusTarget ?: return@LaunchedEffect
        if (isBackgroundCovered) return@LaunchedEffect
        if (DetailFocusRestore.isHero(token)) {
            if (contentFocusRequester != null) {
                repeat(6) {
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
        val resumeId = DetailFocusRestore.matchEmbyResume(token)
        if (resumeId != null) {
            val idx = catalogState?.resumeItems.orEmpty().indexOfFirst { it.item.id == resumeId }
            if (idx >= 0) {
                if (listState.layoutInfo.visibleItemsInfo.none { it.index == 1 }) {
                    runCatching { listState.scrollToItem(1) }
                }
                if (resumeRowState.layoutInfo.visibleItemsInfo.none { it.index == idx }) {
                    runCatching { resumeRowState.scrollToItem(idx) }
                }
                delay(16)
                repeat(8) {
                    if (runCatching { reqFor("resume:$resumeId").requestFocus() }.isSuccess) {
                        onRestoreFocusConsumed()
                        return@LaunchedEffect
                    }
                    delay(25)
                }
            }
            onRestoreFocusConsumed()
            return@LaunchedEffect
        }
        val matchedView = visibleViews.firstOrNull { v ->
            DetailFocusRestore.matchEmbyRow(token, v.id) != null
        }
        if (matchedView != null) {
            val targetId = DetailFocusRestore.matchEmbyRow(token, matchedView.id)!!
            val items = catalogState?.itemsByView?.get(matchedView.id).orEmpty()
            val idx = items.indexOfFirst { it.id == targetId }
            if (idx >= 0) {
                val rowState = viewRowStates[matchedView.id]
                if (rowState != null && rowState.layoutInfo.visibleItemsInfo.none { it.index == idx }) {
                    runCatching { rowState.scrollToItem(idx) }
                }
                delay(16)
                repeat(8) {
                    if (runCatching { reqFor("row:${matchedView.id}:$targetId").requestFocus() }.isSuccess) {
                        onRestoreFocusConsumed()
                        return@LaunchedEffect
                    }
                    delay(25)
                }
            }
            onRestoreFocusConsumed()
        }
    }

    // Loading / error / tokenExpired / empty states
    when {
        catalogState == null || (catalogState.loading && heroPool.isEmpty()) -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianColors.Bg)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(color = Color.White.copy(alpha = 0.85f), strokeWidth = 3.dp)
                    Text(
                        text = "正在加载 $serverName 媒体库…",
                        color = ObsidianColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            return
        }
        catalogState.tokenExpired -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianColors.Bg)
            ) {
                LibraryTheme {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "$serverName 登录已过期",
                            style = LibraryTheme.metrics.sectionTitleStyle
                        )
                        Text(
                            text = catalogState.error.ifBlank { "请重新登录以继续浏览该 Emby 服务器" },
                            style = LibraryTheme.metrics.bodyStyle.copy(color = LibraryColors.TextSecondary)
                        )
                        PillButton(
                            text = "重新登录",
                            onClick = onRelogin,
                            primary = true,
                            focusRequester = contentFocusRequester
                        )
                    }
                }
            }
            return
        }
        catalogState.error.isNotBlank() && heroPool.isEmpty() -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianColors.Bg)
            ) {
                LibraryTheme {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "无法连接 $serverName",
                            style = LibraryTheme.metrics.sectionTitleStyle
                        )
                        Text(
                            text = catalogState.error,
                            style = LibraryTheme.metrics.bodyStyle.copy(color = LibraryColors.Danger)
                        )
                        PillButton(
                            text = "重试",
                            onClick = onRetry,
                            primary = true,
                            focusRequester = contentFocusRequester
                        )
                    }
                }
            }
            return
        }
        heroPool.isEmpty() -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianColors.Bg)
            ) {
                LibraryTheme {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "$serverName 暂无可显示内容",
                            style = LibraryTheme.metrics.sectionTitleStyle
                        )
                        Text(
                            text = "可在资源库 → $serverName 管理页中调整显示分区",
                            style = LibraryTheme.metrics.bodyStyle.copy(color = LibraryColors.TextSecondary)
                        )
                        PillButton(
                            text = "刷新",
                            onClick = onRetry,
                            primary = false,
                            focusRequester = contentFocusRequester
                        )
                    }
                }
            }
            return
        }
    }

    val scale = minOf(
        LocalConfiguration.current.screenWidthDp / 1920f,
        LocalConfiguration.current.screenHeightDp / 1080f
    ).coerceAtLeast(0.4f)
    val safeMargin = with(density) { (LocalConfiguration.current.screenWidthDp * 0.04f).dp }
    val cardGap = (14f * scale).dp
    val posterWidth = with(density) {
        ((LocalConfiguration.current.screenWidthDp - safeMargin.value - 5f * cardGap.value) / 5.5f).dp
    }

    Box(modifier = Modifier.fillMaxSize().background(ObsidianColors.Bg)) {
        // Full-screen Emby Backdrop layer with smooth crossfade
        if (heroItem != null) {
            AnimatedContent(
                targetState = heroItem,
                transitionSpec = { fadeIn(tween(520)) togetherWith fadeOut(tween(420)) },
                label = "embyBackdrop"
            ) { current ->
                val bgModel = current.backdropModel ?: current.posterModel
                if (bgModel != null) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        SubcomposeAsyncImage(
                            model = bgModel,
                            contentDescription = current.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            loading = { Box(Modifier.fillMaxSize().background(ObsidianColors.Bg)) },
                            error = { Box(Modifier.fillMaxSize().background(ObsidianColors.Bg)) }
                        )
                        PreBlurredBackdropOverlay(
                            model = bgModel,
                            alphaProvider = { scrollProgressState.value },
                            darkTintAlpha = 0.50f,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Box(Modifier.fillMaxSize().background(ObsidianColors.Bg))
                }
            }
        }

        // Subtle dark gradient scrims for crisp readability matching HomeLibraryScreen
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x55040812),
                            Color(0x18040812),
                            Color(0xCC040812),
                            Color(0xF5040812)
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
                            Color(0xCC040812),
                            Color(0x44040812),
                            Color.Transparent
                        )
                    )
                )
        )

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 32.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // 1. Hero
            item(key = "emby_hero") {
                if (heroItem != null) {
                    EmbyHeroSection(
                        item = heroItem,
                        adaptive = adaptive,
                        focusRequester = contentFocusRequester,
                        navFocusRequester = navFocusRequester,
                        pageIndex = safeHeroIndex,
                        pageCount = heroPool.size,
                        onPrev = { if (heroPool.size > 1) heroIndex = (safeHeroIndex - 1 + heroPool.size) % heroPool.size },
                        onNext = { if (heroPool.size > 1) heroIndex = (safeHeroIndex + 1) % heroPool.size },
                        onOpen = { onItemClick(heroItem, DetailFocusRestore.forHero()) }
                    )
                }
            }

            // 1.5 Emby Resume / 最近播放 row (isolated per Emby server)
            val resumeItems = catalogState.resumeItems
            if (resumeItems.isNotEmpty()) {
                item(key = "emby_resume_row") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = (28f * scale).dp)
                    ) {
                        Text(
                            text = "最近播放",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = (LocalConfiguration.current.screenHeightDp * 0.025f).coerceAtLeast(16f).sp,
                            modifier = Modifier.padding(horizontal = safeMargin)
                        )
                        Spacer(Modifier.height((12f * scale).dp))
                        LazyRow(
                            state = resumeRowState,
                            horizontalArrangement = Arrangement.spacedBy(cardGap),
                            contentPadding = PaddingValues(
                                start = safeMargin,
                                end = safeMargin,
                                top = (6f * scale).dp,
                                bottom = (10f * scale).dp
                            )
                        ) {
                            itemsIndexed(resumeItems, key = { _, e -> "resume_${e.item.id}" }) { _, entry ->
                                EmbyResumeCard(
                                    entry = entry,
                                    width = (320f * scale).dp,
                                    focusRequester = reqFor("resume:${entry.item.id}"),
                                    onClick = { onItemClick(entry.item, DetailFocusRestore.forEmbyResume(entry.item.id)) }
                                )
                            }
                        }
                    }
                }
            }

            // 2. Emby Views category row (reuses CategoryItemCard stacked-poster cards)
            if (visibleViews.isNotEmpty()) {
                item(key = "emby_views_row") {
                    LibraryTheme {
                        val metrics = LibraryTheme.metrics
                        var rowHasFocus by remember { mutableStateOf(false) }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = (28f * scale).dp)
                                .onFocusChanged { rowHasFocus = it.hasFocus }
                        ) {
                            Text(
                                text = "媒体分区",
                                style = metrics.sectionTitleStyle,
                                modifier = Modifier.padding(horizontal = safeMargin)
                            )
                            Spacer(Modifier.height(metrics.sectionHeaderGap))
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(metrics.cardGap),
                                contentPadding = PaddingValues(
                                    start = safeMargin,
                                    end = safeMargin,
                                    top = metrics.itemGapSm,
                                    bottom = metrics.itemGapLg
                                )
                            ) {
                                itemsIndexed(visibleViews, key = { _, v -> v.id }) { _, view ->
                                    val viewItems = catalogState.itemsByView[view.id].orEmpty()
                                    val posters = viewItems.mapNotNull { it.posterModel }.take(3)
                                    val catCard = RlHomeCategoryCard(
                                        catKey = view.id,
                                        title = view.name,
                                        count = viewItems.size,
                                        posterModels = posters,
                                        syncing = false,
                                        syncPercent = null
                                    )
                                    CategoryItemCard(
                                        card = catCard,
                                        rowHasFocus = rowHasFocus,
                                        onClick = { onOpenViewWall(view) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Per-View horizontal poster rows
            visibleViews.forEach { view ->
                val items = catalogState.itemsByView[view.id].orEmpty()
                if (items.isNotEmpty()) {
                    item(key = "emby_row_${view.id}") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = (36f * scale).dp)
                        ) {
                            Text(
                                text = view.name,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = (LocalConfiguration.current.screenHeightDp * 0.025f).coerceAtLeast(16f).sp,
                                modifier = Modifier.padding(horizontal = safeMargin)
                            )
                            Spacer(Modifier.height((16f * scale).dp))
                            val rowState = viewRowStates.getOrPut(view.id) { androidx.compose.foundation.lazy.LazyListState() }
                            LazyRow(
                                state = rowState,
                                horizontalArrangement = Arrangement.spacedBy(cardGap),
                                contentPadding = PaddingValues(
                                    start = safeMargin,
                                    end = safeMargin,
                                    top = (14f * scale).dp,
                                    bottom = (28f * scale).dp
                                )
                            ) {
                                itemsIndexed(items, key = { _, it -> it.id }) { _, item ->
                                    EmbyPosterCard(
                                        item = item,
                                        width = posterWidth,
                                        focusRequester = reqFor("row:${view.id}:${item.id}"),
                                        onClick = { onItemClick(item, DetailFocusRestore.forEmbyRow(view.id, item.id)) },
                                        onLongPress = if (onToggleItemPlayed != null) {
                                            {
                                                contextMenuBounds = cardBounds["${view.id}:${item.id}"]
                                                contextMenuTarget = item to view.id
                                            }
                                        } else null,
                                        onBoundsChanged = { rect -> cardBounds["${view.id}:${item.id}"] = rect }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val menuPair = contextMenuTarget
        if (menuPair != null && onToggleItemPlayed != null) {
            val (menuItem, menuViewId) = menuPair
            val isWatched = menuItem.played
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
                                onToggleItemPlayed(menuItem, !isWatched)
                                contextMenuTarget = null
                            }
                        ),
                        ContextMenuItem(
                            id = "open_detail",
                            label = "查看详情",
                            icon = Icons.Rounded.Info,
                            onClick = {
                                contextMenuTarget = null
                                onItemClick(menuItem, DetailFocusRestore.forEmbyRow(menuViewId, menuItem.id))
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

@Composable
private fun EmbyHeroSection(
    item: MediaItemUi,
    adaptive: AdaptiveLayout,
    focusRequester: FocusRequester?,
    navFocusRequester: FocusRequester?,
    pageIndex: Int,
    pageCount: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onOpen: () -> Unit
) {
    val cfg = LocalConfiguration.current
    val screenHeight = cfg.screenHeightDp.dp
    val maxLogoW = (cfg.screenWidthDp * 0.36f).dp
    val maxLogoH = (cfg.screenHeightDp * 0.16f).dp

    val logoUrl = item.clearLogoModel as? String
    var logoBmp by remember(item.id, logoUrl) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(item.id, logoUrl) {
        logoBmp = if (logoUrl.isNullOrBlank()) null
        else ClearLogoCache.loadUrl(logoUrl, QuarkBoxApp.instance.imageOkHttpClient)
    }

    val interaction = remember { MutableInteractionSource() }
    val heroFocused by interaction.collectIsFocusedAsState()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(screenHeight)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusable(interactionSource = interaction)
            .onKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (ev.key) {
                    Key.DirectionLeft -> { onPrev(); true }
                    Key.DirectionRight -> { onNext(); true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { onOpen(); true }
                    Key.DirectionUp -> {
                        if (navFocusRequester != null) runCatching { navFocusRequester.requestFocus() }
                        true
                    }
                    else -> false
                }
            }
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = adaptive.horizontalPadding, end = adaptive.horizontalPadding + 20.dp, bottom = 28.dp)
                .fillMaxWidth(0.62f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(maxLogoH),
                contentAlignment = Alignment.BottomStart
            ) {
                val bmp = logoBmp
                if (bmp != null && bmp.height > 0) {
                    val ratio = bmp.width.toFloat() / bmp.height.toFloat()
                    val h = if (maxLogoH * ratio <= maxLogoW) maxLogoH else maxLogoW / ratio
                    val w = h * ratio
                    Image(
                        bitmap = bmp,
                        contentDescription = item.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(w, h)
                    )
                } else {
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 42.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.displaySmall.copy(
                            shadow = Shadow(color = Color(0xAA000000), blurRadius = 12f)
                        )
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            val metaParts = buildList {
                item.year?.let { add(it.toString()) }
                item.genres.firstOrNull()?.let { add(it) }
                if (item.resolutionLabel.isNotBlank()) add(item.resolutionLabel)
                if (item.isHdr) add("HDR")
            }
            if (metaParts.isNotEmpty()) {
                Text(
                    text = metaParts.joinToString(" · "),
                    color = Color.White.copy(alpha = 0.88f),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }

            if (item.rating > 0.0 || item.criticRating > 0.0) {
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (item.rating > 0.0) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TmdbMark(size = 16.dp)
                            Text(
                                text = String.format(Locale.US, "%.1f", item.rating),
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            )
                        }
                    }
                    if (item.criticRating > 0.0) {
                        Text(
                            text = "新鲜度 ${item.criticRating.toInt()}%",
                            color = Color(0xFF4ADE80),
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp
                        )
                    }
                }
            }

            if (item.overview.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = item.overview,
                    color = Color.White.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        HeroPaginationDots(
            pageIndex = pageIndex,
            pageCount = pageCount,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = adaptive.horizontalPadding + 20.dp, bottom = 26.dp)
        )

        HeroFocusArrows(
            visible = heroFocused && pageCount > 1,
            onPrev = onPrev,
            onNext = onNext,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun EmbyResumeCard(
    entry: EmbyResumeEntry,
    width: Dp,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scaleAnim by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 200),
        label = "embyResumeScale"
    )
    val shape = RoundedCornerShape(12.dp)
    val imgModel = entry.item.backdropModel ?: entry.item.posterModel

    Column(
        modifier = Modifier
            .width(width)
            .zIndex(if (focused) 2f else 0f)
            .graphicsLayer {
                scaleX = scaleAnim
                scaleY = scaleAnim
            }
            .let { m -> if (focusRequester != null) m.focusRequester(focusRequester) else m }
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown &&
                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else false
            }
            .focusable(interactionSource = interaction)
            .clickable(interactionSource = interaction, indication = null) { onClick() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(shape)
                .background(ObsidianColors.SurfaceElevated)
                .border(
                    width = if (focused) 2.dp else 0.8.dp,
                    color = if (focused) Color.White else Color.White.copy(alpha = 0.14f),
                    shape = shape
                )
        ) {
            if (imgModel != null) {
                SubcomposeAsyncImage(
                    model = imgModel,
                    contentDescription = entry.item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        FallbackPosterArt(
                            title = entry.item.title,
                            year = entry.item.year,
                            modifier = Modifier.fillMaxSize()
                        )
                    },
                    error = {
                        FallbackPosterArt(
                            title = entry.item.title,
                            year = entry.item.year,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                )
            } else {
                FallbackPosterArt(
                    title = entry.item.title,
                    year = entry.item.year,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.35f to Color.Transparent,
                            1.0f to Color(0xCC000000)
                        )
                    )
            )

            // Remaining time pill
            if (entry.remainingMin > 0) {
                Text(
                    text = "剩余 ${entry.remainingMin} 分钟",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xA6000000))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            // Bottom title + progress bar
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                    Text(
                        text = entry.item.title,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (entry.episodeLabel.isNotBlank()) {
                        Text(
                            text = entry.episodeLabel,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.24f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(entry.fraction.coerceIn(0.03f, 1f))
                            .height(3.dp)
                            .background(Color.White)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EmbyPosterCard(
    item: MediaItemUi,
    width: Dp,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    onBoundsChanged: ((Rect) -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scaleAnim by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 200),
        label = "embyPosterScale"
    )
    // 与自建片库 ImmersivePosterCard 统一圆角与整卡聚焦抬升口径（不压下方片名、不被右卡遮挡）
    val cornerRadius = (width.value * 0.06f).dp
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }

    Column(
        modifier = Modifier
            .width(width)
            .zIndex(if (focused) 2f else 0f)
            .graphicsLayer {
                scaleX = scaleAnim
                scaleY = scaleAnim
            }
            .let { m ->
                if (onBoundsChanged != null) {
                    m.onGloballyPositioned { coords -> onBoundsChanged(coords.boundsInRoot()) }
                } else m
            }
            .let { m -> if (focusRequester != null) m.focusRequester(focusRequester) else m }
            .tvKeyHandler(onClick = onClick, onLongPress = onLongPress)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongPress
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(shape)
                .background(Color(0xFF23262E))
        ) {
            if (item.posterModel != null) {
                SubcomposeAsyncImage(
                    model = item.posterModel,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        FallbackPosterArt(
                            title = item.title,
                            year = item.year,
                            modifier = Modifier.fillMaxSize()
                        )
                    },
                    error = {
                        FallbackPosterArt(
                            title = item.title,
                            year = item.year,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                )
            } else {
                FallbackPosterArt(
                    title = item.title,
                    year = item.year,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (focused) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = 0.08f))
                )
                val innerShape = RoundedCornerShape((cornerRadius - 2.5.dp).coerceAtLeast(2.dp))
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(2.5.dp)
                        .border(1.dp, Color.Black.copy(alpha = 0.42f), innerShape)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(2.5.dp, Color.White, shape)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(0.5.dp, Color.White.copy(alpha = 0.12f), shape)
                )
            }
            if (item.played) {
                com.quarkbox.app.ui.components.WatchedCornerBadge(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 6.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            color = if (focused) Color.White else ObsidianColors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val sub = listOfNotNull(
            item.year?.toString(),
            if (item.rating > 0.0) String.format(Locale.US, "★ %.1f", item.rating) else null
        ).joinToString(" · ")
        if (sub.isNotBlank()) {
            Text(
                text = sub,
                color = ObsidianColors.TextMuted,
                fontSize = 12.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
fun EmbyViewPosterWallScreen(
    serverName: String,
    view: EmbyView,
    items: List<MediaItemUi>,
    restoreFocusTarget: String? = null,
    onRestoreFocusConsumed: () -> Unit = {},
    isBackgroundCovered: Boolean = false,
    onItemClick: (MediaItemUi, String) -> Unit,
    onBack: () -> Unit,
    hideWatched: Boolean = false,
    onToggleHideWatched: (Boolean) -> Unit = {},
    onToggleItemPlayed: ((MediaItemUi, Boolean) -> Unit)? = null
) {
    val visibleItems = remember(items, hideWatched) {
        if (hideWatched) items.filterNot { it.played } else items
    }
    var contextMenuItem by remember { mutableStateOf<MediaItemUi?>(null) }
    var contextMenuBounds by remember { mutableStateOf<Rect?>(null) }
    val cardBounds = remember { mutableMapOf<String, Rect>() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val filterPillReq = remember { FocusRequester() }

    BackHandler(enabled = !isBackgroundCovered && contextMenuItem == null) { onBack() }
    val bgModel = remember(visibleItems, items) {
        val pool = visibleItems.ifEmpty { items }
        pool.firstOrNull { it.backdropModel != null }?.backdropModel ?: pool.firstOrNull()?.posterModel
    }
    val itemReqs = remember(view.id) { mutableMapOf<String, FocusRequester>() }
    fun reqFor(id: String): FocusRequester = itemReqs.getOrPut(id) { FocusRequester() }
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()

    fun restoreFocusAfterMenu(preferredId: String?) {
        scope.launch {
            delay(48)
            val target = preferredId?.takeIf { id -> visibleItems.any { it.id == id } }
                ?: visibleItems.firstOrNull()?.id
            if (target != null) {
                repeat(6) {
                    if (runCatching { reqFor(target).requestFocus() }.isSuccess) return@launch
                    delay(24)
                }
            } else {
                runCatching { filterPillReq.requestFocus() }
            }
        }
    }

    LaunchedEffect(restoreFocusTarget, isBackgroundCovered) {
        val targetId = DetailFocusRestore.matchWall(restoreFocusTarget) ?: return@LaunchedEffect
        if (isBackgroundCovered) return@LaunchedEffect
        val idx = visibleItems.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            if (gridState.layoutInfo.visibleItemsInfo.none { it.index == idx }) {
                runCatching { gridState.scrollToItem(idx) }
            }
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
    }

    LibraryTheme {
        val metrics = LibraryTheme.metrics
        Box(modifier = Modifier.fillMaxSize().background(ObsidianColors.Bg)) {
            if (bgModel != null) {
                PreBlurredBackdropOverlay(
                    model = bgModel,
                    alphaProvider = { 1f },
                    darkTintAlpha = 0.72f,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = metrics.safeMarginH, vertical = metrics.safeMarginTop)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        PillButton(text = "返回", onClick = onBack, primary = false)
                        Text(
                            text = "$serverName · ${view.name}",
                            style = metrics.sectionTitleStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val countLabel = if (hideWatched && visibleItems.size != items.size) {
                            "${visibleItems.size} 部未看 · 共 ${items.size} 部"
                        } else {
                            "${visibleItems.size} 部"
                        }
                        Text(
                            text = countLabel,
                            style = metrics.auxStyle.copy(color = LibraryColors.TextSecondary)
                        )
                    }
                    if (items.isNotEmpty()) {
                        HideWatchedFilterPill(
                            hideWatched = hideWatched,
                            onClick = { onToggleHideWatched(!hideWatched) },
                            focusRequester = filterPillReq
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
                if (visibleItems.isEmpty() && hideWatched && items.isNotEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Text(
                            text = "本分区影片已全部看完",
                            style = metrics.sectionTitleStyle.copy(color = LibraryColors.TextSecondary)
                        )
                        Spacer(Modifier.height(12.dp))
                        PillButton(
                            text = "显示全部",
                            onClick = { onToggleHideWatched(false) },
                            primary = true
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(LibraryDesignBase.PosterWallGridCols),
                        horizontalArrangement = Arrangement.spacedBy(metrics.cardGap),
                        verticalArrangement = Arrangement.spacedBy(metrics.rowGap),
                        contentPadding = PaddingValues(vertical = metrics.rowContentPaddingV),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(visibleItems, key = { _, it -> it.id }) { _, item ->
                            EmbyPosterCard(
                                item = item,
                                width = metrics.posterWallCardWidth,
                                focusRequester = reqFor(item.id),
                                onClick = { onItemClick(item, DetailFocusRestore.forWall(item.id)) },
                                onLongPress = if (onToggleItemPlayed != null) {
                                    {
                                        contextMenuBounds = cardBounds[item.id]
                                        contextMenuItem = item
                                    }
                                } else null,
                                onBoundsChanged = { rect -> cardBounds[item.id] = rect }
                            )
                        }
                    }
                }
            }

            val menuItem = contextMenuItem
            if (menuItem != null && onToggleItemPlayed != null) {
                val isWatched = menuItem.played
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
                                onToggleItemPlayed(menuItem, !isWatched)
                                contextMenuItem = null
                                restoreFocusAfterMenu(targetId)
                            }
                        ),
                        ContextMenuItem(
                            id = "open_detail",
                            label = "查看详情",
                            icon = Icons.Rounded.Info,
                            onClick = {
                                contextMenuItem = null
                                onItemClick(menuItem, DetailFocusRestore.forWall(menuItem.id))
                            }
                        )
                    ),
                    anchorBoundsInRoot = contextMenuBounds,
                    onDismiss = {
                        val prevId = menuItem.id
                        contextMenuItem = null
                        restoreFocusAfterMenu(prevId)
                    }
                )
            }
        }
    }
}
