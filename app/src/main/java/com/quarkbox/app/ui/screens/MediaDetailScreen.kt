package com.quarkbox.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.quarkbox.app.QuarkBoxApp
import com.quarkbox.app.data.AppStore
import com.quarkbox.app.data.DetailPlayMode
import com.quarkbox.app.data.DetailPlayResolver
import com.quarkbox.app.data.EmbyDetailDisplayModel
import com.quarkbox.app.data.EmbyDetailInfoFormatter
import com.quarkbox.app.data.EmbyMediaDetail
import com.quarkbox.app.data.MediaFile
import com.quarkbox.app.data.MediaInfoColumn
import com.quarkbox.app.data.MediaInfoColumnBuilder
import com.quarkbox.app.data.MediaInfoCardWidthAllocator
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.MetaSearchResult
import com.quarkbox.app.data.MetadataService
import com.quarkbox.app.data.OmdbService
import com.quarkbox.app.data.WatchProgress
import com.quarkbox.app.data.WatchedStateSnapshot
import com.quarkbox.app.data.formatFileSize
import com.quarkbox.app.data.parseEmbyRecordId
import com.quarkbox.app.ui.components.ClearLogoCache
import com.quarkbox.app.ui.components.ImdbMark
import com.quarkbox.app.ui.components.MetacriticMark
import com.quarkbox.app.ui.components.RottenTomatoMark
import com.quarkbox.app.ui.components.TmdbMark
import com.quarkbox.app.ui.components.MetaPill
import com.quarkbox.app.ui.components.PosterArtwork
import com.quarkbox.app.ui.library.ContextMenuHeader
import com.quarkbox.app.ui.library.ContextMenuItem
import com.quarkbox.app.ui.library.ContextMenuOverlay
import com.quarkbox.app.ui.library.DownscaleBlurDesatTransformation
import com.quarkbox.app.ui.library.LibraryTheme
import com.quarkbox.app.ui.library.tvKeyHandler
import com.quarkbox.app.ui.theme.AdaptiveLayout
import com.quarkbox.app.ui.theme.ObsidianColors
import com.quarkbox.app.ui.tv.tvFocusHighlight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 3.1 视觉规格：以 1920x1080 为基准画布的等比缩放系数（与 LibraryScreens.kt 同规则）。
 */
@Composable
private fun tvUiScale(): Float {
    val cfg = LocalConfiguration.current
    return minOf(cfg.screenWidthDp / 1920f, cfg.screenHeightDp / 1080f).coerceAtLeast(0.4f)
}

/**
 * H14：详情页内嵌浮层宿主（主窗口 portal）。
 * 选季菜单不再用独立 Popup 窗口，而是把菜单渲染在详情页根 Box 的最上层：
 *  - 主窗口焦点体系内 → 用遥控器或触摸/鼠标点开后都能即时把焦点落到菜单项（纯白可见）；
 *  - 浮层坐标与触发器同窗口坐标系，可直接对齐到季选择器正上方。
 *  H15：详情页取消液态玻璃方向，选季菜单改为深色实心面板（不再采样背景）。
 */
@Stable
private class DetailOverlayHost {
    var content: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? by mutableStateOf(null)
        private set
    private var owner: Any? = null
    fun show(owner: Any, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
        if (this.owner === owner && this.content === content) return
        this.owner = owner
        this.content = content
    }
    fun hide(owner: Any) {
        if (this.owner === owner) {
            this.owner = null
            this.content = null
        }
    }
}
private val LocalDetailOverlay = staticCompositionLocalOf<DetailOverlayHost?> { null }

/** 菜单浮层与屏幕边缘的最小间距（DP） */
private const val MENU_SCREEN_MARGIN_DP = 24

/**
 * v76 补充：详情页主播放键两态配色规范（纯白严格只留给当前焦点，全屏唯一）。
 * - 聚焦：纯白底 #FFFFFF + 浅冷灰进度段 #C9CED8 + 黑字黑图标 #12151C + 1.04x 放大 + 纯白描边
 * - 未聚焦（含菜单展开压制态）：浅灰底 #DBDBDB + 降一档中冷灰进度段 #AEB4BC + 黑字黑图标 #12151C，零纯白像素
 */
internal object DetailPlayButtonStyle {
    val FOCUSED_BG = Color.White
    val FOCUSED_PROGRESS = Color(0xFFC9CED8)
    val FOCUSED_CONTENT = Color(0xFF12151C)
    val FOCUSED_BORDER = Color.White
    const val FOCUSED_SCALE = 1.04f

    val UNFOCUSED_BG = Color(0xFFDBDBDB)
    val UNFOCUSED_PROGRESS = Color(0xFFAEB4BC)
    val UNFOCUSED_CONTENT = Color(0xFF12151C)
    val UNFOCUSED_BORDER = Color.Transparent
    const val UNFOCUSED_SCALE = 1f
}

/** 详情页次级行右槽类型：多季电视剧选季 / 自建库电影多资源选源 / 不显示。 */
internal enum class DetailRightSlotKind {
    NONE,
    SEASON,
    VERSION
}

/** 详情页次级行双半宽（halfWidth + 8dp 间距）槽位决策结果。 */
internal data class DetailSecondaryRowLayout(
    val showLeftEdit: Boolean,
    val showWatchedToggle: Boolean,
    val rightSlot: DetailRightSlotKind
) {
    val showRow: Boolean get() = showLeftEdit || showWatchedToggle || rightSlot != DetailRightSlotKind.NONE
}

/**
 * 详情页次级行规则（总宽与播放键对齐，左半区拆为「海报」+ 纯图标「已看」按钮，右半区选季/选源）：
 * - 左半区：自建库显示「海报」+ 纯图标「已看」；Emby 无「海报」键，保留纯图标「已看」键
 * - 右半区：多季电视剧显示选季；自建库电影多资源显示选源（版本切换）；单资源电影右半区空
 */
internal object DetailSecondaryRowPolicy {
    fun resolve(
        isEmbySource: Boolean,
        isTv: Boolean,
        seasonCount: Int,
        fileCount: Int
    ): DetailSecondaryRowLayout {
        val showLeftEdit = !isEmbySource
        val rightSlot = when {
            isTv && seasonCount > 1 -> DetailRightSlotKind.SEASON
            !isTv && !isEmbySource && fileCount > 1 -> DetailRightSlotKind.VERSION
            else -> DetailRightSlotKind.NONE
        }
        return DetailSecondaryRowLayout(
            showLeftEdit = showLeftEdit,
            showWatchedToggle = true,
            rightSlot = rightSlot
        )
    }
}

/** 自建库电影多资源右槽触发器文案：优先显示清晰度/规格标签，回退「版本 N」。 */
internal fun formatMovieSourceTriggerLabel(file: MediaFile?, index: Int): String {
    if (file == null) return "选源"
    val label = file.quality.label.trim()
    if (label.isNotBlank()) return label
    val res = file.quality.resolution.trim()
    if (res.isNotBlank()) return res
    return "版本 ${index + 1}"
}

/** 自建库电影多资源菜单项文案：规格 + 编码 + 体积，无规格时回退文件名。 */
internal fun formatMovieSourceMenuLabel(file: MediaFile, index: Int): String {
    val parts = listOfNotNull(
        file.quality.label.trim().takeIf { it.isNotBlank() }
            ?: file.quality.resolution.trim().takeIf { it.isNotBlank() },
        file.quality.codec.trim().takeIf { it.isNotBlank() },
        formatFileSize(file.size).takeIf { it.isNotBlank() }
    )
    if (parts.isNotEmpty()) return parts.joinToString(" · ")
    return file.name.trim().ifBlank { "版本 ${index + 1}" }
}

@Composable
fun MediaDetailScreen(
    item: MediaItem,
    progress: WatchProgress?,
    store: AppStore,
    metadataService: MetadataService,
    adaptive: AdaptiveLayout,
    onBack: () -> Unit,
    onPlay: (MediaItem, MediaFile) -> Unit,
    onItemUpdated: (MediaItem) -> Unit,
    onOpenItem: (MediaItem) -> Unit = {},
    preloadedCast: List<MetadataService.CastMember>? = null,
    preloadedEpisodes: List<MetadataService.EpisodeInfo>? = null,
    initialSeasonMenuOpen: Boolean = false,
    initialScrollToMediaInfo: Boolean = false,
    initialHeroFocusTarget: String = "play",
    watchedState: WatchedStateSnapshot = WatchedStateSnapshot(),
    onToggleItemWatched: (MediaItem, Boolean) -> Unit = { _, _ -> },
    onToggleSeasonWatched: (MediaItem, Int, Boolean) -> Unit = { _, _, _ -> },
    onToggleEpisodeWatched: (MediaItem, MediaFile, Boolean) -> Unit = { _, _, _ -> }
) {
    val isEmbySource = parseEmbyRecordId(item.provider) != null
    var showRematchDialog by remember { mutableStateOf(false) }
    var epContextMenuTarget by remember { mutableStateOf<MediaFile?>(null) }
    var epContextMenuBounds by remember { mutableStateOf<Rect?>(null) }
    val epCardBounds = remember { mutableMapOf<String, Rect>() }
    val editTriggerFocus = remember { FocusRequester() }
    val watchedTriggerFocus = remember { FocusRequester() }
    val rightSlotFocus = remember { FocusRequester() }
    var restoreEditFocusTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(restoreEditFocusTick) {
        if (restoreEditFocusTick <= 0) return@LaunchedEffect
        repeat(10) {
            kotlinx.coroutines.delay(if (it == 0) 80L else 60L)
            if (runCatching { editTriggerFocus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    // 当前选中文件（随季切换重置）：纯界面状态，不写库、不改数据
    var selectedFid by remember(item.id) { mutableStateOf<String?>(null) }

    // 3.1 视觉规格：1920x1080 基准等比缩放 + 屏宽 4% 安全边距
    val scale = tvUiScale()
    val safeMargin = (LocalConfiguration.current.screenWidthDp * 0.04f).dp

    // ===== H1 改版数据：TMDB 单集 / 演职人员 / 类似作品（异步加载，失败静默回退）=====
    val seasons = remember(item.files) { item.files.map { it.season ?: 1 }.distinct().sorted() }
    val watchedSeasons = remember(item, seasons, watchedState) {
        seasons.filter { watchedState.isSeasonWatched(item, it) }.toSet()
    }
    // H7：默认季优先跟随有效续播文件所在季，其次落到第一个含未看集的季
    var selectedSeason by remember(item.id, seasons, progress?.fid) {
        val resumeSeason = progress?.takeIf { it.positionMs > 10_000L && !it.isCompleted }
            ?.let { p -> item.files.firstOrNull { it.fid == p.fid }?.season }
            ?.takeIf { seasons.contains(it) }
        val firstUnwatchedSeason = if (item.isTv) {
            seasons.firstOrNull { s -> !watchedState.isSeasonWatched(item, s) }
        } else null
        mutableStateOf(resumeSeason ?: firstUnwatchedSeason ?: seasons.firstOrNull() ?: 1)
    }

    val playResolution = remember(item, selectedSeason, selectedFid, progress, watchedState) {
        DetailPlayResolver.resolve(
            item = item,
            selectedSeason = selectedSeason,
            selectedFid = selectedFid,
            progress = progress,
            watchedState = watchedState
        )
    }
    val primaryFile = playResolution.file

    val activeEmbyDetail = remember(isEmbySource, item.embyDetail, primaryFile) {
        if (!isEmbySource) {
            null
        } else {
            val base = item.embyDetail
            val epSources = primaryFile?.embyMediaSources.orEmpty()
            val epChapters = primaryFile?.embyChapters.orEmpty()
            val merged = EmbyMediaDetail(
                mediaSources = if (epSources.isNotEmpty()) epSources else base?.mediaSources.orEmpty(),
                chapters = if (epChapters.isNotEmpty()) epChapters else base?.chapters.orEmpty(),
                studios = base?.studios.orEmpty(),
                tags = base?.tags.orEmpty(),
                premiereDate = base?.premiereDate.orEmpty()
            )
            merged.takeIf { it.hasAnyInfo }
        }
    }
    var selectedEmbyVersionIdx by remember(item.id, primaryFile?.fid) { mutableIntStateOf(0) }
    val embyDisplay = remember(activeEmbyDetail, selectedEmbyVersionIdx) {
        activeEmbyDetail?.let { EmbyDetailInfoFormatter.buildDisplayModel(it, selectedEmbyVersionIdx) }
    }
    var episodes by remember(item.id) { mutableStateOf<List<MetadataService.EpisodeInfo>?>(null) }
    var cast by remember(item.id) { mutableStateOf<List<MetadataService.CastMember>?>(null) }
    var similar by remember(item.id) { mutableStateOf<List<MediaItem>?>(null) }

    LaunchedEffect(item.id, selectedSeason, preloadedEpisodes, isEmbySource) {
        if (!item.isTv) return@LaunchedEffect
        if (isEmbySource) {
            episodes = preloadedEpisodes.orEmpty()
            return@LaunchedEffect
        }
        episodes = null
        episodes = runCatching { metadataService.fetchSeasonEpisodes(item, selectedSeason) }.getOrDefault(emptyList())
    }
    LaunchedEffect(item.id, preloadedCast, isEmbySource) {
        if (isEmbySource) {
            cast = preloadedCast.orEmpty()
            similar = emptyList()
            return@LaunchedEffect
        }
        cast = runCatching { metadataService.fetchCast(item) }.getOrDefault(emptyList())
        similar = runCatching { metadataService.fetchSimilarInLibrary(item) }.getOrDefault(emptyList())
    }

    // H21：已有片库补查——进详情页时本地没有 OMDb 评分、有 IMDb ID（或可由 TMDB 取到）且填了 Key，
    // 才补查一次并存本地（omdbChecked/评分写回 library.json）；不批量刷全库，不重复消耗额度。
    val detailContext = LocalContext.current
    LaunchedEffect(item.id, isEmbySource) {
        if (isEmbySource) return@LaunchedEffect
        val meta = item.meta ?: return@LaunchedEffect
        if (meta.omdbChecked || meta.imdbRating.isNotBlank() || meta.rottenTomatoes.isNotBlank() || meta.metacritic.isNotBlank()) {
            return@LaunchedEffect
        }
        if (meta.imdbId.isBlank() && meta.tmdbId <= 0) return@LaunchedEffect
        val apiKey = OmdbService.getKey(detailContext) ?: return@LaunchedEffect
        val updatedMeta = runCatching { metadataService.enrichWithOmdbRatings(item, meta, apiKey) }.getOrNull()
            ?: return@LaunchedEffect
        if (updatedMeta != meta) {
            onItemUpdated(item.copy(meta = updatedMeta))
        }
    }

    // 当前季内按集数排序的文件（切换季时用于把选中集重置到该季第一集/续播集）
    val navFiles = remember(item.files, selectedSeason) {
        val inScope = if (item.isTv) item.files.filter { (it.season ?: 1) == selectedSeason } else item.files
        inScope.sortedBy { it.episode ?: Int.MAX_VALUE }
    }

    // H7：切换季时清空手动选集覆盖，交由 DetailPlayResolver 统一落到本季续播集 → 本季下一未看集 → 本季第 1 集（重播）。
    LaunchedEffect(item.id, selectedSeason) {
        if (item.isTv) {
            selectedFid = null
        } else {
            val defaultMovie = navFiles.firstOrNull { it.fid == item.defaultFid }
            selectedFid = defaultMovie?.fid ?: navFiles.firstOrNull()?.fid
        }
    }

    // 初始焦点交给播放按钮（详情页主操作，3.3 规格默认焦点）。
    // 防御：初始焦点搜索可能在 0–400ms 之间落到首屏折叠线以下的剧集卡上，
    // 焦点系统会把 LazyColumn 滚动约 350px 让它完整可见，导致标题/集信息被顶出视口。
    // 因此先 scrollToItem(0) 归零，再请求播放按钮焦点（播放按钮在首屏内，不会再触发滚动）。
    val playFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    LaunchedEffect(item.id, initialSeasonMenuOpen, initialScrollToMediaInfo, initialHeroFocusTarget, cast) {
        if (initialSeasonMenuOpen) return@LaunchedEffect
        if (initialScrollToMediaInfo) {
            kotlinx.coroutines.delay(180L)
            var targetIdx = 1
            if (item.isTv && item.files.isNotEmpty()) targetIdx++
            if (!cast.isNullOrEmpty()) targetIdx++
            runCatching { listState.scrollToItem(targetIdx) }
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(100L)
        runCatching {
            // 请求焦点后，焦点系统会触发一次 bringIntoView 动画把列表滚 ~200-250px；
            // 等动画结束后把列表拉回顶部，确保标题区完整可见且焦点保持在首屏指定按钮。
            val targetRequester = when (initialHeroFocusTarget) {
                "edit" -> editTriggerFocus
                "right" -> rightSlotFocus
                else -> playFocus
            }
            targetRequester.requestFocus()
            kotlinx.coroutines.delay(180L)
            listState.scrollToItem(0)
        }
    }
    val scope = rememberCoroutineScope()

    // Emby 详情页背景模糊状态：焦点在顶部（播放/编辑/选季）时清晰剧照，下移到演职人员/资料区时切换为缓存模糊版 + 深色罩；
    // 本地媒体详情页不启用该逻辑（严格通过 isEmbySource 隔离）。
    var detailFocusZone by remember(item.id) { mutableStateOf(DetailFocusZone.TOP_HERO) }
    val embyBlurAlpha by animateFloatAsState(
        targetValue = if (EmbyDetailBackdropBlurPolicy.shouldBlurBackdrop(isEmbySource, detailFocusZone)) 1f else 0f,
        animationSpec = tween(
            durationMillis = EmbyDetailBackdropBlurPolicy.CROSSFADE_DURATION_MS,
            easing = FastOutSlowInEasing
        ),
        label = "embyDetailBackdropBlurAlpha"
    )
    val embyBlurTransformation = remember {
        DownscaleBlurDesatTransformation(
            downscaleFactor = EmbyDetailBackdropBlurPolicy.BLUR_DOWNSCALE_FACTOR,
            blurRadius = EmbyDetailBackdropBlurPolicy.BLUR_RADIUS,
            saturation = EmbyDetailBackdropBlurPolicy.BLUR_SATURATION
        )
    }

    // H15 详情页改版：取消液态玻璃方向——播放键、编辑/识别、
    // 季选择器与选季菜单全部改为纯色/半透明实色绘制，不再采样背景做实时折射。
    val detailOverlayHost = remember { DetailOverlayHost() }
    CompositionLocalProvider(LocalDetailOverlay provides detailOverlayHost) {
    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF040812))) {
        // 全屏清晰背景（与 Hero 取图口径统一：本地高清横版图 → 远程高清横版 URL（Emby 原图 / TMDB）→ 竖版海报回退 → 深色渐变）
        val coverModel = remember(item.coverLocal, item.coverRemote, item.meta?.coverLocal, item.meta?.coverUrl) {
            store.resolveCoverModel(item)
        }
        val backdropSource = remember(
            item.meta?.backdropLocal,
            item.meta?.backdropUrl,
            coverModel
        ) {
            DetailBackdropResolver.resolve(
                backdropLocal = item.meta?.backdropLocal,
                backdropUrl = item.meta?.backdropUrl,
                hasCoverModel = coverModel != null
            )
        }
        val embyBlurModel: Any? = remember(isEmbySource, backdropSource, coverModel) {
            if (!isEmbySource) null
            else when (backdropSource) {
                is DetailBackdropSource.LocalFile -> java.io.File(backdropSource.path)
                is DetailBackdropSource.RemoteUrl -> backdropSource.url
                DetailBackdropSource.CoverFallback -> coverModel
                DetailBackdropSource.GradientFallback -> null
            }
        }
        val fallbackGradientBrush = remember {
            Brush.verticalGradient(
                0f to Color(0xFF131A26),
                0.45f to Color(0xFF0C111A),
                1f to Color(0xFF05070C)
            )
        }
        Box(modifier = Modifier.fillMaxSize()) {
            when (backdropSource) {
                is DetailBackdropSource.LocalFile -> {
                    // H17：铺满全屏裁切（自动裁掉剧照自带的黑色竖边，只改裁切范围，不改颜色、不压暗）
                    DetailBackdropImage(path = backdropSource.path, modifier = Modifier.fillMaxSize())
                }
                is DetailBackdropSource.RemoteUrl -> {
                    val req = remember(backdropSource.url, detailContext) {
                        ImageRequest.Builder(detailContext)
                            .data(backdropSource.url)
                            .crossfade(false)
                            .build()
                    }
                    SubcomposeAsyncImage(
                        model = req,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier.fillMaxSize(),
                        loading = {
                            Box(modifier = Modifier.fillMaxSize().background(fallbackGradientBrush))
                        },
                        error = {
                            if (coverModel != null) {
                                PosterArtwork(
                                    item = item,
                                    store = store,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(modifier = Modifier.fillMaxSize().background(fallbackGradientBrush))
                            }
                        }
                    )
                }
                DetailBackdropSource.CoverFallback -> {
                    PosterArtwork(
                        item = item,
                        store = store,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                DetailBackdropSource.GradientFallback -> {
                    Box(modifier = Modifier.fillMaxSize().background(fallbackGradientBrush))
                }
            }
            // H16：取消左侧横向黑色蒙层，改为「从下往上」的暗色渐变——底部最深、向上渐隐，
            // 只压暗底部文字区（左下标题/按钮、右下元信息/简介），海报中部人物完整露出。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.30f to Color.Transparent,
                            0.55f to Color.Black.copy(alpha = 0.50f),
                            0.78f to Color.Black.copy(alpha = 0.82f),
                            1f to Color.Black.copy(alpha = 0.94f)
                        )
                    )
            )
            // Emby 详情页专用：降采样模糊缓存层 + 30% 深色罩（350ms 交叉淡入淡出，无实时 RenderEffect）
            if (isEmbySource && embyBlurModel != null) {
                val blurRequest = remember(embyBlurModel, detailContext) {
                    ImageRequest.Builder(detailContext)
                        .data(embyBlurModel)
                        .size(1920, 1080)
                        .allowHardware(false)
                        .transformations(embyBlurTransformation)
                        .crossfade(false)
                        .build()
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = embyBlurAlpha }
                ) {
                    AsyncImage(
                        model = blurRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Low,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = EmbyDetailBackdropBlurPolicy.BLUR_DARK_SCRIM_ALPHA))
                    )
                }
            }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // H8 修正（用户确认）：移除左上返回箭头——遥控器 BACK 键即返回，
            // 顶栏不再占用一行，信息区直接顶到安全边距。

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    horizontal = safeMargin,
                    vertical = 6.dp
                ),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // ===== 首屏：全屏海报 + 底部左右两列信息区（H16）=====
                item(key = "hero") {
                    val primaryWatched = if (item.isTv) {
                        selectedSeason in watchedSeasons
                    } else {
                        watchedState.isItemWatched(item)
                    }
                    DetailHero(
                        item = item,
                        primaryFile = primaryFile,
                        playMode = playResolution.mode,
                        progress = playResolution.resumeProgress,
                        seasons = seasons,
                        selectedSeason = selectedSeason,
                        watchedSeasons = watchedSeasons,
                        isPrimaryWatched = primaryWatched,
                        onTogglePrimaryWatched = {
                            if (item.isTv) {
                                onToggleSeasonWatched(item, selectedSeason, !primaryWatched)
                            } else {
                                onToggleItemWatched(item, !primaryWatched)
                            }
                        },
                        onSeasonSelected = { selectedSeason = it },
                        onSelectMovieFile = { selectedFid = it },
                        onEdit = { if (!isEmbySource) showRematchDialog = true },
                        isEmbySource = isEmbySource,
                        playFocus = playFocus,
                        editFocus = editTriggerFocus,
                        watchedFocus = watchedTriggerFocus,
                        rightSlotFocus = rightSlotFocus,
                        onPlay = { primaryFile?.let { onPlay(item, it) } },
                        initialSeasonMenuOpen = initialSeasonMenuOpen,
                        // 回归保障：从剧集区向上回到首屏控件（播放/编辑/季选择）时，
                        // 焦点系统的 bringIntoView 只做最小滚动（标题可能仍被裁切）。
                        // 首屏任一控件重新获得焦点后，把列表拉回顶部，标题区完整可见。
                        onHeroControlFocused = {
                            if (!initialScrollToMediaInfo) {
                                detailFocusZone = DetailFocusZone.TOP_HERO
                                scope.launch {
                                    kotlinx.coroutines.delay(350L)
                                    runCatching { listState.scrollToItem(0) }
                                }
                            }
                        }
                    )
                }

                // ===== 剧集（仅电视剧显示选集区；电影不再显示「视频文件」列表）=====
                if (item.isTv && item.files.isNotEmpty()) {
                    item(key = "episodes") {
                        DetailEpisodesSection(
                            item = item,
                            currentFid = primaryFile?.fid,
                            selectedSeason = selectedSeason,
                            isSeasonWatched = selectedSeason in watchedSeasons,
                            episodes = episodes,
                            progress = progress,
                            watchedState = watchedState,
                            onPlayFile = { onPlay(item, it) },
                            onLongPressFile = { file ->
                                epContextMenuBounds = epCardBounds[file.fid]
                                epContextMenuTarget = file
                            },
                            onFileBoundsChanged = { fid, rect -> epCardBounds[fid] = rect },
                            onFocused = if (isEmbySource) {
                                { detailFocusZone = DetailFocusZone.EPISODES }
                            } else {
                                {}
                            }
                        )
                    }
                }

                // ===== 演职人员 =====
                val castList = cast
                if (!castList.isNullOrEmpty()) {
                    item(key = "cast") {
                        DetailCastSection(
                            cast = castList,
                            onFocused = if (isEmbySource) {
                                { detailFocusZone = DetailFocusZone.LOWER_INFO }
                            } else {
                                {}
                            }
                        )
                    }
                }

                // ===== 媒体信息（v76 补充：来源/视频/音频/字幕每类独立毛玻璃卡，按内容分配宽度、等高顶对齐）=====
                if (embyDisplay != null && embyDisplay.hasAnySection) {
                    val embyColumns = MediaInfoColumnBuilder.fromEmbyDisplay(embyDisplay)
                    if (embyColumns.isNotEmpty() || embyDisplay.versions.size > 1) {
                        item(key = "emby_media_info") {
                            DetailEmbyMediaInfoPanel(
                                display = embyDisplay,
                                columns = embyColumns,
                                onSelectVersion = { selectedEmbyVersionIdx = it },
                                onFocused = { detailFocusZone = DetailFocusZone.LOWER_INFO },
                                autoFocusFirstCard = initialScrollToMediaInfo
                            )
                        }
                    }
                    if (embyDisplay.chapterRows.isNotEmpty()) {
                        item(key = "emby_chapters") {
                            DetailEmbyChaptersSection(
                                chapters = embyDisplay.chapterRows,
                                onFocused = { detailFocusZone = DetailFocusZone.LOWER_INFO }
                            )
                        }
                    }
                    if (embyDisplay.extraMetaRows.isNotEmpty()) {
                        item(key = "emby_extra_meta") {
                            DetailEmbyExtraMetaRow(
                                rows = embyDisplay.extraMetaRows,
                                onFocused = { detailFocusZone = DetailFocusZone.LOWER_INFO }
                            )
                        }
                    }
                } else {
                    val localColumns = MediaInfoColumnBuilder.fromLocalItem(item, primaryFile)
                    if (localColumns.isNotEmpty()) {
                        item(key = "resource") {
                            DetailResourceSection(
                                columns = localColumns,
                                autoFocusFirstCard = initialScrollToMediaInfo
                            )
                        }
                    }
                }

                // ===== 类似作品（Q3：只显示片库里有的）=====
                val similarList = similar
                if (!similarList.isNullOrEmpty()) {
                    item(key = "similar") {
                        DetailSimilarSection(similarList, store, watchedState, onOpenItem)
                    }
                }

                item(key = "bottomPad") { Spacer(Modifier.height(20.dp)) }
            }
        }
        // H14/H15：菜单浮层（主窗口最上层，深色实心面板）
        detailOverlayHost.content?.invoke(this)

        // 剧集卡长按单集已看/未看上下文菜单
        val menuEp = epContextMenuTarget
        if (menuEp != null) {
            val epWatched = watchedState.isEpisodeWatched(item, menuEp)
            val epLabel = menuEp.displayEpisodeLabel(0)
            LibraryTheme {
                ContextMenuOverlay(
                    visible = true,
                    header = ContextMenuHeader(
                        title = "${item.title} · $epLabel",
                        status = if (epWatched) "已看" else "未看"
                    ),
                    items = listOf(
                        ContextMenuItem(
                            id = "toggle_ep_watched",
                            label = if (epWatched) "标记本集未看" else "标记本集已看",
                            icon = if (epWatched) Icons.Rounded.RadioButtonUnchecked else Icons.Rounded.CheckCircle,
                            onClick = {
                                onToggleEpisodeWatched(item, menuEp, !epWatched)
                                epContextMenuTarget = null
                            }
                        ),
                        ContextMenuItem(
                            id = "play_ep",
                            label = "播放 $epLabel",
                            icon = Icons.Rounded.PlayArrow,
                            onClick = {
                                epContextMenuTarget = null
                                onPlay(item, menuEp)
                            }
                        )
                    ),
                    anchorBoundsInRoot = epContextMenuBounds,
                    onDismiss = { epContextMenuTarget = null }
                )
            }
        }
    }
    } // CompositionLocalProvider(LocalDetailOverlay)

    if (showRematchDialog) {
        MetadataRematchDialog(
            item = item,
            metadataService = metadataService,
            onDismiss = {
                showRematchDialog = false
                restoreEditFocusTick++
            },
            onApplied = { updated ->
                onItemUpdated(updated)
                showRematchDialog = false
                restoreEditFocusTick++
            }
        )
    }
}

@Composable
private fun PlayPrimaryButton(
    item: MediaItem,
    primaryFile: MediaFile,
    playMode: DetailPlayMode,
    progress: WatchProgress?,
    onClick: () -> Unit,
    width: Dp,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    suppressFocusHighlight: Boolean = false,
    onFocused: () -> Unit = {},
    // H8 小尾巴修正：下键回调（多季内容返回 true 表示已显式落焦季选择器，拦截默认搜索）
    onDown: () -> Boolean = { false }
) {
    // H17：单行紧凑版胶囊播放键。三种内容全部来自真实 WatchProgress 与已看状态：
    //  - RESUME：「▶ 继续播放 [S01E01] · 剩余 X 分钟」+ 键内进度填充
    //  - REPLAY：「▶ 重新播放」（已看且无活跃续播进度）
    //  - PLAY：「▶ 播放」（电影）/「▶ 播放 S01E01」（剧集下一未看集）
    val resume = if (playMode == DetailPlayMode.RESUME) progress else null
    val progressFraction = (resume?.fraction ?: 0f).coerceIn(0f, 1f)
    // 剩余时间：总时长 - 已看时长，向下取整到分钟（与首页最近播放「剩 X 小时 Y 分」口径一致），最少 1 分钟
    val remainingMinutes = resume?.let {
        ((it.durationMs - it.positionMs) / 60_000L).coerceAtLeast(1L)
    } ?: 0L
    // 电视剧续看的集号：优先用播放记录自带的集号，缺失时回退当前文件集号（记录与文件同属一集，不跨集）
    val resumeEpisode = if (item.isTv) {
        resume?.episodeLabel?.takeIf { it.isNotBlank() } ?: primaryFile.displayEpisodeLabel(0)
    } else ""

    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val effectiveFocused = focused && !suppressFocusHighlight
    // v76 补充播放键两态配色（纯白只留给当前焦点，全屏唯一）：
    // - 聚焦：纯白底 #FFFFFF + 浅冷灰进度段 #C9CED8 + 黑字黑图标 #12151C + 1.04x 放大 + 描边投影
    // - 未聚焦 / 次级菜单展开：浅灰底 #DBDBDB + 降一档中冷灰进度段 #AEB4BC + 黑字黑图标 #12151C，零纯白像素
    val scaleAnim by animateFloatAsState(
        targetValue = if (effectiveFocused) DetailPlayButtonStyle.FOCUSED_SCALE else DetailPlayButtonStyle.UNFOCUSED_SCALE,
        animationSpec = tween(durationMillis = 150),
        label = "playBtnScale"
    )
    val shadowAnim by animateDpAsState(
        targetValue = if (effectiveFocused) 24.dp else 0.dp,
        animationSpec = tween(durationMillis = 150),
        label = "playBtnShadow"
    )
    val bgColor by animateColorAsState(
        targetValue = if (effectiveFocused) DetailPlayButtonStyle.FOCUSED_BG else DetailPlayButtonStyle.UNFOCUSED_BG,
        animationSpec = tween(durationMillis = 150),
        label = "playBtnBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (effectiveFocused) DetailPlayButtonStyle.FOCUSED_CONTENT else DetailPlayButtonStyle.UNFOCUSED_CONTENT,
        animationSpec = tween(durationMillis = 150),
        label = "playBtnContent"
    )
    val progressFillColor by animateColorAsState(
        targetValue = if (effectiveFocused) DetailPlayButtonStyle.FOCUSED_PROGRESS else DetailPlayButtonStyle.UNFOCUSED_PROGRESS,
        animationSpec = tween(durationMillis = 150),
        label = "playBtnProgress"
    )
    val borderColor by animateColorAsState(
        targetValue = if (effectiveFocused) DetailPlayButtonStyle.FOCUSED_BORDER else DetailPlayButtonStyle.UNFOCUSED_BORDER,
        animationSpec = tween(durationMillis = 150),
        label = "playBtnBorder"
    )

    val shape = RoundedCornerShape(50)
    val focusMod = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                scaleX = scaleAnim
                scaleY = scaleAnim
                this.shape = shape
                clip = false
                shadowElevation = shadowAnim.toPx()
            }
            .clip(shape)
            .background(bgColor)
            .border(1.dp, borderColor, shape)
            .then(focusMod)
            // H17：宽度由调用方给定（约 1/4 屏宽，与次级键行同宽）、高度收一档到 44dp；内容居中
            .width(width)
            .height(44.dp)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                    onDown()
                } else {
                    false
                }
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        // 看过一部分：键内整块进度填充从左向右按真实已播比例铺满（聚焦 #C9CED8，未聚焦 #AEB4BC，永不碰纯白）
        if (resume != null && progressFraction > 0f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawBehind {
                        drawRect(
                            color = progressFillColor,
                            size = Size(size.width * progressFraction, size.height)
                        )
                    }
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp)
        ) {
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(6.dp))
            if (resume != null) {
                // 看过一部分：「▶ 继续播放 S01E01 · 剩余 25 分钟」（电影不带集数），单行完整显示不截断
                Text(
                    text = buildAnnotatedString {
                        append(if (item.isTv) "继续播放 $resumeEpisode" else "继续播放")
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                            append(" · 剩余 $remainingMinutes 分钟")
                        }
                    },
                    style = TextStyle(
                        color = contentColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    ),
                    maxLines = 1,
                    softWrap = false
                )
            } else if (playMode == DetailPlayMode.REPLAY) {
                // 已看且无活跃续播进度：「▶ 重新播放」
                Text(
                    text = "重新播放",
                    color = contentColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1
                )
            } else {
                // 没看过：「▶ 播放」（电影）/「▶ 播放 S01E01」（电视剧下一未看集）
                Text(
                    text = if (item.isTv) "播放 ${primaryFile.displayEpisodeLabel(0)}" else "播放",
                    color = contentColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1
                )
            }
        }
    }
}

/* ==================== H1 新版区块 ==================== */

/**
 * H17 全屏海报：铺满全屏裁切，并自动裁掉剧照自带的黑色竖边。
 *
 * 背景：部分 TMDB 横版剧照本身带有近黑竖条（如《风骚律师》剧照右侧的暗门区域），
 * ContentScale.Crop 只能裁掉超出容器的部分，裁不掉图内黑边，看起来像「右侧黑边」。
 * 做法：解码前用低分辨率扫描每列亮度，找出靠右的近黑竖条（宽度 ≥ 5% 图宽、≥ 90% 像素近黑），
 * 把裁切源矩形右边界收到黑条左沿，再按 Crop 规则等比放大铺满全屏——只改裁切范围，
 * 不改颜色、不额外压暗（底部渐变仍由调用方单独叠加，保持现状）。
 */
private data class BackdropCrop(val left: Float, val top: Float, val right: Float, val bottom: Float)

private val FULL_BACKDROP_CROP = BackdropCrop(0f, 0f, 1f, 1f)

private class BackdropData(
    val image: androidx.compose.ui.graphics.ImageBitmap,
    val crop: BackdropCrop
)

/** 扫描剧照右侧自带的近黑竖条，返回归一化后的内容裁切矩形；没有黑边时返回整图。
 *  先把图缩到 240px 宽再按列统计：平均亮度 < 10 且 > 90% 像素近黑（亮度 < 24）的列算「黑条列」。 */
private fun detectBackdropCrop(bmp: android.graphics.Bitmap): BackdropCrop {
    return runCatching {
        val bw = bmp.width
        val bh = bmp.height
        if (bw <= 0 || bh <= 0) return@runCatching FULL_BACKDROP_CROP
        val sw = 240
        val sh = (bh.toLong() * sw / bw).toInt().coerceAtLeast(1)
        val small = android.graphics.Bitmap.createScaledBitmap(bmp, sw, sh, true)
        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        if (small !== bmp) small.recycle()

        val colMean = FloatArray(sw)
        val colDarkFrac = FloatArray(sw)
        for (x in 0 until sw) {
            var sum = 0L
            var dark = 0
            for (y in 0 until sh) {
                val c = px[y * sw + x]
                val luma = (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
                sum += luma
                if (luma < 24) dark++
            }
            colMean[x] = sum.toFloat() / sh
            colDarkFrac[x] = dark.toFloat() / sh
        }
        fun isBlackBarColumn(x: Int) = colMean[x] < 10f && colDarkFrac[x] > 0.9f

        val minBandCols = (sw * 0.05f).toInt().coerceAtLeast(3)
        // 最右端允许有很窄的「残边」（< 4% 宽，例如黑门右侧露出的一条墙），跳过它再找黑条
        val maxSliverCols = (sw * 0.04f).toInt().coerceAtLeast(1)
        var r = sw - 1
        var skipped = 0
        while (r > sw / 2 && skipped < maxSliverCols && !isBlackBarColumn(r)) {
            r--
            skipped++
        }
        if (r > sw / 2 && skipped < maxSliverCols && isBlackBarColumn(r)) {
            var k = r
            while (k > sw / 2 && isBlackBarColumn(k)) k--
            val bandCols = r - k
            if (bandCols >= minBandCols) {
                val right = (k + 1).toFloat() / sw
                if (right >= 0.5f) return@runCatching BackdropCrop(0f, 0f, right, 1f)
            }
        }
        FULL_BACKDROP_CROP
    }.getOrDefault(FULL_BACKDROP_CROP)
}

/** IO 线程解码剧照（上限 1920 宽，避免 4K 剧照占内存）并计算内容裁切矩形。 */
private fun loadBackdrop(path: String): BackdropData? {
    return runCatching {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(path, bounds)
        val fullW = bounds.outWidth
        if (fullW <= 0) return@runCatching null
        var sample = 1
        while (fullW / (sample * 2) >= 1920) sample *= 2
        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = android.graphics.BitmapFactory.decodeFile(path, opts) ?: return@runCatching null
        BackdropData(bmp.asImageBitmap(), detectBackdropCrop(bmp))
    }.getOrNull()
}

/** H17 全屏海报绘制：按内容裁切矩形铺满全屏（与 ContentScale.Crop 同规则：等比放大、居中裁掉溢出）。
 *  在 IO 线程解码一次，不依赖图片加载器状态机；离开页面即释放。 */
@Composable
private fun DetailBackdropImage(path: String, modifier: Modifier = Modifier) {
    val data by produceState<BackdropData?>(initialValue = null, key1 = path) {
        value = withContext(Dispatchers.IO) { loadBackdrop(path) }
    }
    val current = data
    if (current != null) {
        val image = current.image
        val crop = current.crop
        Canvas(modifier = modifier) {
            val iw = image.width.toFloat()
            val ih = image.height.toFloat()
            val sx = iw * crop.left
            val sy = ih * crop.top
            val sw = iw * (crop.right - crop.left)
            val sh = ih * (crop.bottom - crop.top)
            if (sw <= 0f || sh <= 0f) return@Canvas
            val scale = maxOf(size.width / sw, size.height / sh)
            val dw = sw * scale
            val dh = sh * scale
            drawImage(
                image = image,
                srcOffset = IntOffset(sx.roundToInt(), sy.roundToInt()),
                srcSize = IntSize(sw.roundToInt().coerceAtLeast(1), sh.roundToInt().coerceAtLeast(1)),
                dstOffset = IntOffset(
                    ((size.width - dw) / 2f).roundToInt(),
                    ((size.height - dh) / 2f).roundToInt()
                ),
                dstSize = IntSize(dw.roundToInt().coerceAtLeast(1), dh.roundToInt().coerceAtLeast(1)),
                filterQuality = FilterQuality.High
            )
        }
    }
}

/**
 * 详情页背景图源统一解析器（与 Hero 口径对齐，纯 Kotlin 便于单测）：
 * 优先本地高清横版文件 → 远程高清横版 URL（Emby 原图 / TMDB）→ 竖版封面回退 → 深色渐变。
 */
internal sealed class DetailBackdropSource {
    data class LocalFile(val path: String) : DetailBackdropSource()
    data class RemoteUrl(val url: String) : DetailBackdropSource()
    object CoverFallback : DetailBackdropSource()
    object GradientFallback : DetailBackdropSource()
}

/**
 * Emby 详情页背景模糊跟随焦点策略（纯 Kotlin 便于 JVM 单测）：
 * - 仅 Emby 详情页启用，本地媒体详情页恒为 false；
 * - 焦点在顶部区域（播放/编辑/选季）时保持清晰剧照，下移到演职人员/资料区时切换为降采样缓存模糊 + 深色罩；
 * - 清晰↔模糊交叉淡入淡出 350ms（300~400ms 区间），禁用实时 RenderEffect。
 */
internal enum class DetailFocusZone {
    TOP_HERO,
    EPISODES,
    LOWER_INFO
}

internal object EmbyDetailBackdropBlurPolicy {
    const val CROSSFADE_DURATION_MS: Int = 350
    const val BLUR_DARK_SCRIM_ALPHA: Float = 0.30f
    const val BLUR_DOWNSCALE_FACTOR: Int = 8
    const val BLUR_RADIUS: Int = 32
    const val BLUR_SATURATION: Float = 0.88f

    fun shouldBlurBackdrop(isEmbySource: Boolean, focusZone: DetailFocusZone): Boolean {
        return isEmbySource && focusZone == DetailFocusZone.LOWER_INFO
    }
}

internal object DetailBackdropResolver {
    fun resolve(
        backdropLocal: String?,
        backdropUrl: String?,
        hasCoverModel: Boolean,
        fileExistsAndValid: (String) -> Boolean = { p ->
            val f = java.io.File(p)
            f.exists() && f.length() > 1500L
        }
    ): DetailBackdropSource {
        val local = backdropLocal.orEmpty().trim()
        if (local.isNotEmpty() && fileExistsAndValid(local)) {
            return DetailBackdropSource.LocalFile(local)
        }
        val remote = backdropUrl.orEmpty().trim()
        if (remote.isNotEmpty()) {
            return DetailBackdropSource.RemoteUrl(remote)
        }
        return if (hasCoverModel) DetailBackdropSource.CoverFallback else DetailBackdropSource.GradientFallback
    }
}

/** H17 首屏底部信息区：全屏海报上，底部左列（艺术标题 → 播放键 → 次级键一行）与右列（评分·年份·类型 /
 *  规格 / 简介 2 行）底对齐。播放键与次级键行同宽（约 1/4 屏宽，两个次级键平分）；右列左边缘与播放键
 *  右边缘留 40dp 间距、不贴屏幕右边缘。 */
@Composable
private fun DetailHero(
    item: MediaItem,
    primaryFile: MediaFile?,
    playMode: DetailPlayMode,
    progress: WatchProgress?,
    seasons: List<Int>,
    selectedSeason: Int,
    watchedSeasons: Set<Int> = emptySet(),
    isPrimaryWatched: Boolean = false,
    onTogglePrimaryWatched: () -> Unit = {},
    onSeasonSelected: (Int) -> Unit,
    onSelectMovieFile: (String) -> Unit,
    onEdit: () -> Unit,
    isEmbySource: Boolean = false,
    playFocus: FocusRequester,
    editFocus: FocusRequester? = null,
    watchedFocus: FocusRequester? = null,
    rightSlotFocus: FocusRequester? = null,
    onPlay: () -> Unit,
    initialSeasonMenuOpen: Boolean = false,
    onHeroControlFocused: () -> Unit = {}
) {
    val scale = tvUiScale()
    val cfg = LocalConfiguration.current
    val sh = cfg.screenHeightDp.toFloat()
    // H17：播放键 / 次级键行同宽 ≈ 1/4 屏宽（960dp 画布下约 251dp）
    val playWidth = (cfg.screenWidthDp * 0.262f).dp
    // H19：艺术标题与播放键同宽（左对齐），logo 按播放键宽度等比缩放，不再单独占 35.5%
    // 右列：左边缘位置不变（与播放键右边缘留 40dp），H18 起宽度放宽到右边缘距屏边约 4%
    // 内容区宽度 = 屏宽 - 左右各 4% 安全边距；右列宽 = 内容区宽 - 播放键宽 - 间距
    val metaGap = 40.dp
    val metaWidth = (cfg.screenWidthDp * 0.92f).dp - playWidth - metaGap
    // LazyColumn 上下各有 6dp contentPadding：首屏高度 = 屏高 - 12dp，让首屏正好是一整屏海报
    val heroHeight = (cfg.screenHeightDp - 12).dp

    // 次级行双半宽槽位布局：左槽编辑/识别（仅自建库），右槽选季/选源（Emby 电影整行隐藏）
    val secondaryLayout = remember(isEmbySource, item.isTv, seasons.size, item.files.size) {
        DetailSecondaryRowPolicy.resolve(
            isEmbySource = isEmbySource,
            isTv = item.isTv,
            seasonCount = seasons.size,
            fileCount = item.files.size
        )
    }
    val fallbackEditFocus = remember { FocusRequester() }
    val fallbackWatchedFocus = remember { FocusRequester() }
    val fallbackRightFocus = remember { FocusRequester() }
    val effectiveEditFocus = editFocus ?: fallbackEditFocus
    val effectiveWatchedFocus = watchedFocus ?: fallbackWatchedFocus
    val effectiveRightFocus = rightSlotFocus ?: fallbackRightFocus
    var secondaryMenuOpen by remember(item.id, initialSeasonMenuOpen) { mutableStateOf(initialSeasonMenuOpen) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight),
        contentAlignment = Alignment.BottomStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 26.dp)
        ) {
            // ===== 左列：艺术标题 → 播放键 → 次级行（左槽编辑/识别 + 右槽选季/选源），整列与播放键同宽 =====
            Column(modifier = Modifier.width(playWidth).align(Alignment.BottomStart)) {
                DetailArtTitle(item, playWidth)

                if (primaryFile != null) {
                    Spacer(Modifier.height(12.dp))
                    PlayPrimaryButton(
                        item = item,
                        primaryFile = primaryFile,
                        playMode = playMode,
                        progress = progress,
                        onClick = onPlay,
                        width = playWidth,
                        focusRequester = playFocus,
                        suppressFocusHighlight = secondaryMenuOpen,
                        onFocused = onHeroControlFocused,
                        // 次级行存在时，按「下键」确定性落到次级行（自建库落「海报」，Emby 落纯图标「已看」），不穿透剧集行
                        onDown = if (secondaryLayout.showRow) {
                            {
                                val target = when {
                                    secondaryLayout.showLeftEdit -> effectiveEditFocus
                                    secondaryLayout.showWatchedToggle -> effectiveWatchedFocus
                                    else -> effectiveRightFocus
                                }
                                runCatching { target.requestFocus() }.isSuccess
                            }
                        } else {
                            { false }
                        }
                    )
                }

                // 次级行规则：总宽与播放键对齐，左半区拆为「海报」+ 纯图标「已看」按钮（等高、同排、纯白焦点语言一致），右半区选季/选源
                if (secondaryLayout.showRow) {
                    Spacer(Modifier.height(8.dp))
                    val btnGap = 8.dp
                    val halfWidth = (playWidth - btnGap) / 2
                    val quarterWidth = (halfWidth - btnGap) / 2
                    Row(
                        modifier = Modifier.width(playWidth),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(btnGap)
                    ) {
                        if (secondaryLayout.showLeftEdit) {
                            GlassPillButton(
                                icon = Icons.Rounded.Image,
                                label = "海报",
                                onClick = onEdit,
                                modifier = Modifier
                                    .width(quarterWidth)
                                    .focusRequester(effectiveEditFocus),
                                suppressFocusHighlight = secondaryMenuOpen,
                                onFocused = onHeroControlFocused,
                                compact = true
                            )
                        }

                        if (secondaryLayout.showWatchedToggle) {
                            WatchedIconPillButton(
                                isWatched = isPrimaryWatched,
                                contentDesc = if (item.isTv) {
                                    if (isPrimaryWatched) "取消第 $selectedSeason 季已看" else "标记第 $selectedSeason 季已看"
                                } else {
                                    if (isPrimaryWatched) "标记为未看" else "标记为已看"
                                },
                                onClick = onTogglePrimaryWatched,
                                modifier = Modifier
                                    .width(quarterWidth)
                                    .focusRequester(effectiveWatchedFocus),
                                suppressFocusHighlight = secondaryMenuOpen,
                                onFocused = onHeroControlFocused
                            )
                        }

                        if (!secondaryLayout.showLeftEdit && secondaryLayout.rightSlot != DetailRightSlotKind.NONE) {
                            // Emby 多季：左半区无「海报」键，用同宽占位让右半区「选季」严格与播放键右缘对齐
                            Spacer(Modifier.width(quarterWidth))
                        }

                        when (secondaryLayout.rightSlot) {
                            DetailRightSlotKind.SEASON -> {
                                SeasonSelector(
                                    seasons = seasons,
                                    selected = selectedSeason,
                                    watchedSeasons = watchedSeasons,
                                    onSelected = onSeasonSelected,
                                    modifier = Modifier.width(halfWidth),
                                    onFocused = onHeroControlFocused,
                                    externalFocusRequester = effectiveRightFocus,
                                    initialOpen = initialSeasonMenuOpen,
                                    onOpenChanged = { secondaryMenuOpen = it }
                                )
                            }
                            DetailRightSlotKind.VERSION -> {
                                MovieSourceSelector(
                                    files = item.files,
                                    selectedFid = primaryFile?.fid,
                                    onSelected = onSelectMovieFile,
                                    modifier = Modifier.width(halfWidth),
                                    onFocused = onHeroControlFocused,
                                    externalFocusRequester = effectiveRightFocus,
                                    onOpenChanged = { secondaryMenuOpen = it }
                                )
                            }
                            DetailRightSlotKind.NONE -> Unit
                        }
                    }
                }
            }

            // ===== 右列：评分·年份·类型 / 规格 / 简介 3 行，与左列底对齐 =====
            DetailHeroMetaColumn(
                item = item,
                primaryFile = primaryFile,
                width = metaWidth,
                screenH = sh,
                scale = scale,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = playWidth + metaGap)
            )
        }
    }
}

/** H22 评分项：自绘图标 + 数值（图标与文字同高居中对齐，间距由外层统一控制） */
@Composable
private fun DetailRatingItem(
    icon: @Composable () -> Unit,
    value: String,
    style: TextStyle
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        icon()
        Spacer(Modifier.width(4.dp))
        Text(text = value, style = style, maxLines = 1, softWrap = false)
    }
}

/** H18 首屏右列：左边缘位置不变，宽度放宽到右边缘距屏边约 4%；评分·年份·类型一行 → 规格一行 →
 *  简介 3 行截断（字号/行距保持 H17：≈12sp / ≈16sp）；灰白分层：评分纯白、年份/类型次白、规格灰、
 *  简介更灰。只使用真实数据，缺失项直接省略，不编造。 */
@Composable
private fun DetailHeroMetaColumn(
    item: MediaItem,
    primaryFile: MediaFile?,
    width: Dp,
    screenH: Float,
    scale: Float,
    modifier: Modifier = Modifier
) {
    val metaFont = (screenH * 0.0222f).sp   // ≈ 12sp
    val smallFont = (screenH * 0.0195f).sp  // ≈ 10.5sp
    val introFont = (screenH * 0.0222f).sp  // ≈ 12sp
    val introLine = (screenH * 0.0296f).sp  // ≈ 16sp（行距收紧）
    val genres = item.meta?.genres?.joinToString(" · ").orEmpty()
    val f = primaryFile ?: item.files.firstOrNull()
    val techLine = f?.let {
        listOfNotNull(
            item.meta?.durations?.firstOrNull(),
            it.quality.label.ifBlank { null },
            it.quality.codec.ifBlank { null },
            formatFileSize(it.size).ifBlank { null }
        ).joinToString(" · ")
    }.orEmpty()
    val intro = item.meta?.intro.orEmpty()
    // H21：OMDb 外部评分（本地库已有才显示；缺失项直接省略，不显示 N/A、不留占位）
    val imdbRating = item.meta?.imdbRating.orEmpty()
    val rtRating = item.meta?.rottenTomatoes.orEmpty()
    val mcRating = item.meta?.metacritic.orEmpty()

    Column(modifier = modifier.width(width)) {
        // 行 1：评分（H22 图标化：TMDB 星标 / IMDb 黄色徽标 / 烂番茄小番茄 / Metacritic M 徽标 + 数字，无文字标签）
        // · 年份 · 类型；查不到的评分不显示图标也不占位
        val hasTmdb = item.rating > 0.1
        val hasExternal = imdbRating.isNotBlank() || rtRating.isNotBlank() || mcRating.isNotBlank()
        // 图标与评分文字同高对齐：12sp 粗体数字的可视高度约 12dp，图标取 12.5dp（画布 540dp 高时）
        val iconSize = (screenH * 0.0232f).dp
        val valueBase = TextStyle(color = Color.White, fontSize = metaFont, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (hasTmdb || hasExternal) {
                if (hasTmdb) {
                    DetailRatingItem(
                        icon = { TmdbMark(iconSize) },
                        value = String.format("%.1f", item.rating),
                        style = valueBase
                    )
                    Spacer(Modifier.width(10.dp))
                }
                if (imdbRating.isNotBlank()) {
                    DetailRatingItem(
                        icon = { ImdbMark(iconSize) },
                        value = imdbRating,
                        style = valueBase.copy(color = Color.White.copy(alpha = 0.92f))
                    )
                    Spacer(Modifier.width(10.dp))
                }
                if (rtRating.isNotBlank()) {
                    val pct = rtRating.removeSuffix("%").toIntOrNull() ?: 0
                    DetailRatingItem(
                        icon = { RottenTomatoMark(pct, iconSize) },
                        value = rtRating,
                        style = valueBase.copy(color = Color.White.copy(alpha = 0.92f))
                    )
                    Spacer(Modifier.width(10.dp))
                }
                if (mcRating.isNotBlank()) {
                    val score = mcRating.toIntOrNull() ?: 0
                    DetailRatingItem(
                        icon = { MetacriticMark(score, iconSize) },
                        value = mcRating,
                        style = valueBase.copy(color = Color.White.copy(alpha = 0.88f))
                    )
                    Spacer(Modifier.width(10.dp))
                }
                // 评分组与年份之间留稍宽间隔，视觉上分组更清楚
                Spacer(Modifier.width(2.dp))
            }
            if (item.year != null) {
                Text(
                    text = item.year.toString(),
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = metaFont,
                    fontWeight = FontWeight.SemiBold
                )
                if (genres.isNotBlank()) Spacer(Modifier.width(7.dp))
            }
            if (genres.isNotBlank()) {
                Text(
                    text = genres,
                    color = Color.White.copy(alpha = 0.66f),
                    fontSize = metaFont,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }

        // 行 2：规格（灰）
        if (techLine.isNotBlank()) {
            Spacer(Modifier.height(5.dp))
            Text(
                text = techLine,
                color = Color.White.copy(alpha = 0.56f),
                fontSize = smallFont,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // 行 3：简介（更灰，最多 3 行截断；底部渐变 0.82~0.94 不透明度保证延伸后的可读性）
        if (intro.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = intro,
                color = Color.White.copy(alpha = 0.48f),
                fontSize = introFont,
                lineHeight = introLine,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 详情页次级胶囊按钮（编辑 / 识别）：v75 统一焦点语言——
 *  未聚焦 = 半透明灰底（白 20%）+ 白字；聚焦 = 纯白底黑字 + 轻微放大 + 阴影，150ms 平滑颜色过渡。
 *  宽度由调用方分配：与播放键同宽，有选季时两键平分，只有本键时占满整行。 */
@Composable
private fun GlassPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    suppressFocusHighlight: Boolean = false,
    onFocused: () -> Unit = {},
    compact: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val effectiveFocused = focused && !suppressFocusHighlight
    val scaleAnim by animateFloatAsState(
        targetValue = if (effectiveFocused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "pillBtnScale"
    )
    val shadowAnim by animateDpAsState(
        targetValue = if (effectiveFocused) 10.dp else 0.dp,
        animationSpec = tween(durationMillis = 150),
        label = "pillBtnShadow"
    )
    val bgColor by animateColorAsState(
        targetValue = if (effectiveFocused) Color.White else Color.White.copy(alpha = 0.16f),
        animationSpec = tween(durationMillis = 150),
        label = "pillBtnBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (effectiveFocused) Color.White else Color.White.copy(alpha = 0.18f),
        animationSpec = tween(durationMillis = 150),
        label = "pillBtnBorder"
    )
    val contentColor by animateColorAsState(
        targetValue = if (effectiveFocused) Color(0xFF12151C) else Color.White,
        animationSpec = tween(durationMillis = 150),
        label = "pillBtnFg"
    )
    val shape = RoundedCornerShape(50)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .graphicsLayer {
                scaleX = scaleAnim
                scaleY = scaleAnim
                this.shape = shape
                clip = false
                shadowElevation = shadowAnim.toPx()
            }
            .background(bgColor, shape)
            .border(1.dp, borderColor, shape)
            // 注意：onFocusChanged 必须放在 clickable（focusTarget）之前——
            // 焦点事件沿祖先链向上传播，放在 clickable 之后收不到事件。
            .onFocusChanged { if (it.isFocused) onFocused() }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .height(36.dp)
            .padding(horizontal = if (compact) 4.dp else 8.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(if (compact) 14.dp else 16.dp)
        )
        Spacer(Modifier.width(if (compact) 3.dp else 5.dp))
        Text(
            label,
            color = contentColor,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (compact) 12.sp else 13.sp,
            maxLines = 1
        )
    }
}

/**
 * 详情页次级行纯图标「已看」切换按钮（无文字，仅图标，与「海报」/「选季」同排等高 36dp，纯白焦点语言一致）：
 * - 聚焦：纯白底 + 深色图标 + 1.04x 放大 + 投影；
 * - 未聚焦已看：略提亮半透明灰底 + 实心打勾圆图标（与纯白焦点一眼可分）；
 * - 未聚焦未看：常态半透明灰底 + 空心打勾圆图标。
 */
@Composable
private fun WatchedIconPillButton(
    isWatched: Boolean,
    contentDesc: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    suppressFocusHighlight: Boolean = false,
    onFocused: () -> Unit = {}
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val effectiveFocused = focused && !suppressFocusHighlight
    val scaleAnim by animateFloatAsState(
        targetValue = if (effectiveFocused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "watchedBtnScale"
    )
    val shadowAnim by animateDpAsState(
        targetValue = if (effectiveFocused) 10.dp else 0.dp,
        animationSpec = tween(durationMillis = 150),
        label = "watchedBtnShadow"
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            effectiveFocused -> Color.White
            isWatched -> Color.White.copy(alpha = 0.26f)
            else -> Color.White.copy(alpha = 0.16f)
        },
        animationSpec = tween(durationMillis = 150),
        label = "watchedBtnBg"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            effectiveFocused -> Color.White
            isWatched -> Color.White.copy(alpha = 0.36f)
            else -> Color.White.copy(alpha = 0.18f)
        },
        animationSpec = tween(durationMillis = 150),
        label = "watchedBtnBorder"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            effectiveFocused -> Color(0xFF12151C)
            isWatched -> Color.White
            else -> Color.White.copy(alpha = 0.85f)
        },
        animationSpec = tween(durationMillis = 150),
        label = "watchedBtnFg"
    )
    val shape = RoundedCornerShape(50)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                scaleX = scaleAnim
                scaleY = scaleAnim
                this.shape = shape
                clip = false
                shadowElevation = shadowAnim.toPx()
            }
            .background(bgColor, shape)
            .border(1.dp, borderColor, shape)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .height(36.dp)
    ) {
        Icon(
            imageVector = if (isWatched) Icons.Rounded.CheckCircle else Icons.Rounded.CheckCircleOutline,
            contentDescription = contentDesc,
            tint = contentColor,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * 季选择器（H17）：深色半透明胶囊按钮（黑底约 40% 透明 + 白字 + 大圆角）+ H16 深色实心选季菜单。
 *
 * 规格（H17）：
 * - 触发器与「编辑 / 识别」同风格：黑底约 40% 透明 + 白字；聚焦 = 纯白底黑字 + 轻微放大 + 阴影；
 *   菜单打开时触发器降为常态（非白），杜绝双白；宽度由调用方分配（与播放键同宽、两键平分）；
 * - 菜单保持 H16 现状：锚定选择器正上方展开、左边缘对齐、深色实心面板、行距收紧、
 *   当前季 = 勾 + 灰字、焦点行 = 白底黑字胶囊（打开时落焦当前季）、> 6 季限高滚动焦点跟随；
 * - OK 选定后关闭、焦点回选择器、剧集切换；BACK 关闭不换季、焦点回选择器。
 */
@Composable
private fun SeasonSelector(
    seasons: List<Int>,
    selected: Int,
    watchedSeasons: Set<Int> = emptySet(),
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    externalFocusRequester: FocusRequester? = null,
    initialOpen: Boolean = false,
    onOpenChanged: (Boolean) -> Unit = {}
) {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(initialOpen) {
        if (initialOpen) {
            kotlinx.coroutines.delay(350L)
            open = true
        }
    }
    var menuWasOpen by remember { mutableStateOf(false) }
    var triggerRect by remember { mutableStateOf(IntRect.Zero) }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var triggerFocused by remember { mutableStateOf(false) }
    val triggerFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val selectedIdx = remember(seasons, selected) { seasons.indexOf(selected).coerceAtLeast(0) }
    val listState = rememberLazyListState()
    val itemFocusRequesters = remember(seasons) { List(seasons.size) { FocusRequester() } }
    val overlayHost = LocalDetailOverlay.current
    val overlayOwner = remember { Any() }
    val latestOnSelected by rememberUpdatedState(onSelected)
    val latestOnOpenChanged by rememberUpdatedState(onOpenChanged)

    // 同步菜单开关态给上层 DetailHero（用于压制播放键/编辑键纯白高亮，确保单焦点）
    LaunchedEffect(open) {
        latestOnOpenChanged(open)
        if (!open && menuWasOpen) {
            repeat(12) {
                kotlinx.coroutines.delay(70L)
                if (triggerFocused) return@LaunchedEffect
                runCatching { triggerFocus.requestFocus() }
            }
        }
        menuWasOpen = open
    }

    // 打开时 >6 季先把当前季滚到可见
    LaunchedEffect(open) {
        if (open && seasons.size > 6) {
            listState.scrollToItem((selectedIdx - 2).coerceAtLeast(0))
        }
    }

    // 浮层内容（remember 保持 lambda 身份稳定，避免宿主状态循环刷新）
    val overlayContent: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? =
        remember(open, seasons, selectedIdx, watchedSeasons, triggerRect) {
            if (open) {
                {
                    SeasonMenuOverlay(
                        seasons = seasons,
                        selectedIdx = selectedIdx,
                        watchedSeasons = watchedSeasons,
                        triggerRect = triggerRect,
                        listState = listState,
                        itemFocusRequesters = itemFocusRequesters,
                        onDismiss = { open = false },
                        onPick = {
                            latestOnSelected(it)
                            open = false
                        },
                        onItemFocused = { idx ->
                            scope.launch {
                                val info = listState.layoutInfo.visibleItemsInfo
                                val firstIdx = info.firstOrNull()?.index ?: 0
                                val lastIdx = info.lastOrNull()?.index ?: 0
                                when {
                                    idx <= firstIdx && idx > 0 ->
                                        listState.animateScrollToItem((idx - 1).coerceAtLeast(0))
                                    idx >= lastIdx && idx < seasons.lastIndex ->
                                        listState.animateScrollToItem((idx - 4).coerceAtLeast(0))
                                }
                            }
                        }
                    )
                }
            } else {
                null
            }
        }
    if (overlayContent != null) {
        SideEffect { overlayHost?.show(overlayOwner, overlayContent) }
    } else {
        SideEffect { overlayHost?.hide(overlayOwner) }
    }
    DisposableEffect(Unit) { onDispose { overlayHost?.hide(overlayOwner) } }

    Box(modifier = modifier.onGloballyPositioned {
        val pos = it.positionInWindow()
        val sz = it.size
        triggerRect = IntRect(pos.x.toInt(), pos.y.toInt(), pos.x.toInt() + sz.width, pos.y.toInt() + sz.height)
    }) {
        // 打开菜单时选择器降为常态半透明灰底（focused = false），杜绝双白；150ms 平滑颜色过渡
        val triggerActive = focused && !open
        val triggerScale by animateFloatAsState(
            targetValue = if (triggerActive) 1.04f else 1f,
            animationSpec = tween(durationMillis = 150),
            label = "seasonTriggerScale"
        )
        val triggerShadow by animateDpAsState(
            targetValue = if (triggerActive) 10.dp else 0.dp,
            animationSpec = tween(durationMillis = 150),
            label = "seasonTriggerShadow"
        )
        val triggerBg by animateColorAsState(
            targetValue = when {
                triggerActive -> Color.White
                open -> Color.White.copy(alpha = 0.16f)
                else -> Color.White.copy(alpha = 0.16f)
            },
            animationSpec = tween(durationMillis = 150),
            label = "seasonTriggerBg"
        )
        val triggerBorder by animateColorAsState(
            targetValue = when {
                triggerActive -> Color.White
                open -> Color.White.copy(alpha = 0.30f)
                else -> Color.White.copy(alpha = 0.18f)
            },
            animationSpec = tween(durationMillis = 150),
            label = "seasonTriggerBorder"
        )
        val contentColor by animateColorAsState(
            targetValue = if (triggerActive) Color(0xFF12151C) else Color.White,
            animationSpec = tween(durationMillis = 150),
            label = "seasonTriggerFg"
        )
        val shape = RoundedCornerShape(50)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = triggerScale
                    scaleY = triggerScale
                    this.shape = shape
                    clip = false
                    shadowElevation = triggerShadow.toPx()
                }
                .background(triggerBg, shape)
                .border(1.dp, triggerBorder, shape)
                .focusRequester(triggerFocus)
                .then(
                    if (externalFocusRequester != null) Modifier.focusRequester(externalFocusRequester)
                    else Modifier
                )
                // onFocusChanged 必须放在 clickable 之前（焦点事件沿祖先链传播）
                .onFocusChanged {
                    triggerFocused = it.isFocused
                    if (it.isFocused) onFocused()
                }
                .clickable(interactionSource = interaction, indication = null, onClick = { open = true })
                // H17：与「编辑 / 识别」同高（36dp，比播放键 44dp 矮一档）
                .height(36.dp)
                .padding(horizontal = 8.dp)
        ) {
            Text(
                "第 $selected 季",
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1
            )
            if (selected in watchedSeasons) {
                Spacer(Modifier.width(3.dp))
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = "本季已看完",
                    tint = contentColor,
                    modifier = Modifier.size(13.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/**
 * 选季菜单浮层（H15）：主窗口内嵌，锚定触发器正上方、左边缘对齐。
 * 深色实心面板（接近纯黑、不透明），圆角 20dp，行距拉开；
 * 当前季 = 勾 + 灰字；焦点行 = 白底黑字胶囊（打开自动落焦当前季）；> 6 季限高滚动、焦点跟随。
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.SeasonMenuOverlay(
    seasons: List<Int>,
    selectedIdx: Int,
    watchedSeasons: Set<Int> = emptySet(),
    triggerRect: IntRect,
    listState: LazyListState,
    itemFocusRequesters: List<FocusRequester>,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
    onItemFocused: (Int) -> Unit
) {
    BackHandler(onBack = onDismiss)
    val density = LocalDensity.current
    val gapPx = with(density) { 8.dp.roundToPx() }
    val marginPx = with(density) { MENU_SCREEN_MARGIN_DP.dp.roundToPx() }
    // H16：行距收紧。菜单高度上限 = 6 行（每行 38dp + 行距 2dp + 面板内边距 8dp×2 = 254dp），
    // 在 1080p 电视上不再占掉大半屏；> 6 季超出上限，在面板内滚动、焦点跟随。
    val visibleMaxDp = 254.dp
    val menuWidthDp = 196.dp
    val itemHeightDp = 38.dp
    val itemGapDp = 2.dp
    val panelPadDp = 8.dp
    val panelShape = RoundedCornerShape(18.dp)
    // 触发器在浮层容器内的坐标（同一窗口坐标系）
    var hostWindowPos by remember { mutableStateOf(Offset.Zero) }
    var hostSize by remember { mutableStateOf(IntSize.Zero) }
    var menuSize by remember { mutableStateOf(IntSize.Zero) }
    val menuWidthPx = with(density) { menuWidthDp.roundToPx() }
    val relLeft = triggerRect.left - hostWindowPos.x.toInt()
    val relTop = triggerRect.top - hostWindowPos.y.toInt()
    val availableAboveDp = if (relTop > gapPx + 40) {
        with(density) { (relTop - gapPx - 12.dp.roundToPx()).coerceAtLeast(120).toDp() }
    } else visibleMaxDp
    val menuMaxHeightDp = minOf(visibleMaxDp, availableAboveDp)
    val estimatedHeightPx = with(density) {
        minOf(
            itemHeightDp * seasons.size + itemGapDp * (seasons.size - 1).coerceAtLeast(0) + panelPadDp * 2,
            menuMaxHeightDp
        ).roundToPx()
    }
    val menuHeightPx = if (menuSize.height > 0) menuSize.height else estimatedHeightPx
    val screenW = if (hostSize.width > 0) hostSize.width else 1920
    val maxX = (screenW - menuWidthPx - marginPx).coerceAtLeast(marginPx)
    val x = relLeft.coerceIn(marginPx, maxX)
    val y = (relTop - menuHeightPx - gapPx).coerceAtLeast(marginPx)

    val measured = menuSize.height > 0
    val panelAlpha by animateFloatAsState(
        targetValue = if (measured) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "seasonMenuAlpha"
    )
    val panelScale by animateFloatAsState(
        targetValue = if (measured) 1f else 0.94f,
        animationSpec = tween(durationMillis = 160),
        label = "seasonMenuScale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                hostWindowPos = it.positionInWindow()
                hostSize = it.size
            }
    ) {
        // 轻压暗底层 + 点击菜单外空白关闭，突出选季菜单内唯一纯白焦点
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Color.Black.copy(alpha = 0.32f * panelAlpha))
                .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) }
        )
        // 深色实心面板：从触发器上沿锚点轻缩放淡入
        Box(
            modifier = Modifier
                .offset { IntOffset(x, y) }
                .onSizeChanged { menuSize = it }
                .width(menuWidthDp)
                .heightIn(max = menuMaxHeightDp)
                .graphicsLayer {
                    shadowElevation = 22.dp.toPx()
                    shape = panelShape
                    clip = false
                    alpha = panelAlpha
                    scaleX = panelScale
                    scaleY = panelScale
                    transformOrigin = TransformOrigin(0f, 1f)
                }
                .clip(panelShape)
                .background(Color(0xFF0B0D12))
                .border(1.dp, Color.White.copy(alpha = 0.10f), panelShape)
                .focusGroup()
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = panelPadDp),
                verticalArrangement = Arrangement.spacedBy(itemGapDp),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        val fadePx = 22.dp.toPx()
                        if (listState.canScrollBackward && size.height > fadePx) {
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    1f to Color.Black,
                                    startY = 0f,
                                    endY = fadePx
                                ),
                                size = androidx.compose.ui.geometry.Size(size.width, fadePx),
                                blendMode = BlendMode.DstIn
                            )
                        }
                        if (listState.canScrollForward && size.height > fadePx) {
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Black,
                                    1f to Color.Transparent,
                                    startY = size.height - fadePx,
                                    endY = size.height
                                ),
                                topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - fadePx),
                                size = androidx.compose.ui.geometry.Size(size.width, fadePx),
                                blendMode = BlendMode.DstIn
                            )
                        }
                    }
            ) {
                items(seasons.size, key = { seasons[it] }) { idx ->
                    val s = seasons[idx]
                    SeasonMenuItem(
                        label = "第 $s 季",
                        highlight = idx == selectedIdx,
                        isSeasonWatched = s in watchedSeasons,
                        focusRequester = itemFocusRequesters[idx],
                        autoFocus = idx == selectedIdx,
                        onFocused = { onItemFocused(idx) },
                        onClick = { onPick(s) }
                    )
                }
            }
        }
    }
}

/**
 * 电影多资源选源（版本切换）选择器：与 SeasonSelector 保持同一套半透明灰底白字 / 聚焦纯白黑字胶囊语言，
 * 展开锚定于触发器正上方的深色实心版本菜单；打开时压制上层焦点高亮，保证全屏唯一纯白焦点。
 */
@Composable
private fun MovieSourceSelector(
    files: List<MediaFile>,
    selectedFid: String?,
    onSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    externalFocusRequester: FocusRequester? = null,
    onOpenChanged: (Boolean) -> Unit = {}
) {
    var open by remember { mutableStateOf(false) }
    var menuWasOpen by remember { mutableStateOf(false) }
    var triggerRect by remember { mutableStateOf(IntRect.Zero) }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var triggerFocused by remember { mutableStateOf(false) }
    val triggerFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val selectedIdx = remember(files, selectedFid) {
        files.indexOfFirst { it.fid == selectedFid }.coerceAtLeast(0)
    }
    val selectedFile = files.getOrNull(selectedIdx)
    val listState = rememberLazyListState()
    val itemFocusRequesters = remember(files) { List(files.size) { FocusRequester() } }
    val overlayHost = LocalDetailOverlay.current
    val overlayOwner = remember { Any() }
    val latestOnSelected by rememberUpdatedState(onSelected)
    val latestOnOpenChanged by rememberUpdatedState(onOpenChanged)

    LaunchedEffect(open) {
        latestOnOpenChanged(open)
        if (!open && menuWasOpen) {
            repeat(12) {
                kotlinx.coroutines.delay(70L)
                if (triggerFocused) return@LaunchedEffect
                runCatching { triggerFocus.requestFocus() }
            }
        }
        menuWasOpen = open
    }

    LaunchedEffect(open) {
        if (open && files.size > 6) {
            listState.scrollToItem((selectedIdx - 2).coerceAtLeast(0))
        }
    }

    val overlayContent: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? =
        remember(open, files, selectedIdx, triggerRect) {
            if (open) {
                {
                    MovieSourceMenuOverlay(
                        files = files,
                        selectedIdx = selectedIdx,
                        triggerRect = triggerRect,
                        listState = listState,
                        itemFocusRequesters = itemFocusRequesters,
                        onDismiss = { open = false },
                        onPick = {
                            latestOnSelected(it.fid)
                            open = false
                        },
                        onItemFocused = { idx ->
                            scope.launch {
                                val info = listState.layoutInfo.visibleItemsInfo
                                val firstIdx = info.firstOrNull()?.index ?: 0
                                val lastIdx = info.lastOrNull()?.index ?: 0
                                when {
                                    idx <= firstIdx && idx > 0 ->
                                        listState.animateScrollToItem((idx - 1).coerceAtLeast(0))
                                    idx >= lastIdx && idx < files.lastIndex ->
                                        listState.animateScrollToItem((idx - 4).coerceAtLeast(0))
                                }
                            }
                        }
                    )
                }
            } else {
                null
            }
        }
    if (overlayContent != null) {
        SideEffect { overlayHost?.show(overlayOwner, overlayContent) }
    } else {
        SideEffect { overlayHost?.hide(overlayOwner) }
    }
    DisposableEffect(Unit) { onDispose { overlayHost?.hide(overlayOwner) } }

    Box(modifier = modifier.onGloballyPositioned {
        val pos = it.positionInWindow()
        val sz = it.size
        triggerRect = IntRect(pos.x.toInt(), pos.y.toInt(), pos.x.toInt() + sz.width, pos.y.toInt() + sz.height)
    }) {
        val triggerActive = focused && !open
        val triggerScale by animateFloatAsState(
            targetValue = if (triggerActive) 1.04f else 1f,
            animationSpec = tween(durationMillis = 150),
            label = "movieSrcTriggerScale"
        )
        val triggerShadow by animateDpAsState(
            targetValue = if (triggerActive) 10.dp else 0.dp,
            animationSpec = tween(durationMillis = 150),
            label = "movieSrcTriggerShadow"
        )
        val triggerBg by animateColorAsState(
            targetValue = if (triggerActive) Color.White else Color.White.copy(alpha = 0.16f),
            animationSpec = tween(durationMillis = 150),
            label = "movieSrcTriggerBg"
        )
        val triggerBorder by animateColorAsState(
            targetValue = when {
                triggerActive -> Color.White
                open -> Color.White.copy(alpha = 0.30f)
                else -> Color.White.copy(alpha = 0.18f)
            },
            animationSpec = tween(durationMillis = 150),
            label = "movieSrcTriggerBorder"
        )
        val contentColor by animateColorAsState(
            targetValue = if (triggerActive) Color(0xFF12151C) else Color.White,
            animationSpec = tween(durationMillis = 150),
            label = "movieSrcTriggerFg"
        )
        val shape = RoundedCornerShape(50)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = triggerScale
                    scaleY = triggerScale
                    this.shape = shape
                    clip = false
                    shadowElevation = triggerShadow.toPx()
                }
                .background(triggerBg, shape)
                .border(1.dp, triggerBorder, shape)
                .focusRequester(triggerFocus)
                .then(
                    if (externalFocusRequester != null) Modifier.focusRequester(externalFocusRequester)
                    else Modifier
                )
                .onFocusChanged {
                    triggerFocused = it.isFocused
                    if (it.isFocused) onFocused()
                }
                .clickable(interactionSource = interaction, indication = null, onClick = { open = true })
                .height(36.dp)
                .padding(horizontal = 8.dp)
        ) {
            Text(
                formatMovieSourceTriggerLabel(selectedFile, selectedIdx),
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/** 自建库电影多资源版本切换浮层，样式与选季菜单一致。 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.MovieSourceMenuOverlay(
    files: List<MediaFile>,
    selectedIdx: Int,
    triggerRect: IntRect,
    listState: LazyListState,
    itemFocusRequesters: List<FocusRequester>,
    onDismiss: () -> Unit,
    onPick: (MediaFile) -> Unit,
    onItemFocused: (Int) -> Unit
) {
    BackHandler(onBack = onDismiss)
    val density = LocalDensity.current
    val gapPx = with(density) { 8.dp.roundToPx() }
    val marginPx = with(density) { MENU_SCREEN_MARGIN_DP.dp.roundToPx() }
    val visibleMaxDp = 254.dp
    val menuWidthDp = 256.dp
    val itemHeightDp = 38.dp
    val itemGapDp = 2.dp
    val panelPadDp = 8.dp
    val panelShape = RoundedCornerShape(18.dp)
    var hostWindowPos by remember { mutableStateOf(Offset.Zero) }
    var hostSize by remember { mutableStateOf(IntSize.Zero) }
    var menuSize by remember { mutableStateOf(IntSize.Zero) }
    val menuWidthPx = with(density) { menuWidthDp.roundToPx() }
    val relLeft = triggerRect.left - hostWindowPos.x.toInt()
    val relTop = triggerRect.top - hostWindowPos.y.toInt()
    val availableAboveDp = if (relTop > gapPx + 40) {
        with(density) { (relTop - gapPx - 12.dp.roundToPx()).coerceAtLeast(120).toDp() }
    } else visibleMaxDp
    val menuMaxHeightDp = minOf(visibleMaxDp, availableAboveDp)
    val estimatedHeightPx = with(density) {
        minOf(
            itemHeightDp * files.size + itemGapDp * (files.size - 1).coerceAtLeast(0) + panelPadDp * 2,
            menuMaxHeightDp
        ).roundToPx()
    }
    val menuHeightPx = if (menuSize.height > 0) menuSize.height else estimatedHeightPx
    val screenW = if (hostSize.width > 0) hostSize.width else 1920
    val maxX = (screenW - menuWidthPx - marginPx).coerceAtLeast(marginPx)
    val x = relLeft.coerceIn(marginPx, maxX)
    val y = (relTop - menuHeightPx - gapPx).coerceAtLeast(marginPx)

    val measured = menuSize.height > 0
    val panelAlpha by animateFloatAsState(
        targetValue = if (measured) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "movieSrcMenuAlpha"
    )
    val panelScale by animateFloatAsState(
        targetValue = if (measured) 1f else 0.94f,
        animationSpec = tween(durationMillis = 160),
        label = "movieSrcMenuScale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                hostWindowPos = it.positionInWindow()
                hostSize = it.size
            }
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Color.Black.copy(alpha = 0.32f * panelAlpha))
                .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) }
        )
        Box(
            modifier = Modifier
                .offset { IntOffset(x, y) }
                .onSizeChanged { menuSize = it }
                .width(menuWidthDp)
                .heightIn(max = menuMaxHeightDp)
                .graphicsLayer {
                    shadowElevation = 22.dp.toPx()
                    shape = panelShape
                    clip = false
                    alpha = panelAlpha
                    scaleX = panelScale
                    scaleY = panelScale
                    transformOrigin = TransformOrigin(0f, 1f)
                }
                .clip(panelShape)
                .background(Color(0xFF0B0D12))
                .border(1.dp, Color.White.copy(alpha = 0.10f), panelShape)
                .focusGroup()
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = panelPadDp),
                verticalArrangement = Arrangement.spacedBy(itemGapDp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(files.size, key = { files[it].fid.ifBlank { "file_$it" } }) { idx ->
                    val f = files[idx]
                    SeasonMenuItem(
                        label = formatMovieSourceMenuLabel(f, idx),
                        highlight = idx == selectedIdx,
                        focusRequester = itemFocusRequesters[idx],
                        autoFocus = idx == selectedIdx,
                        onFocused = { onItemFocused(idx) },
                        onClick = { onPick(f) }
                    )
                }
            }
        }
    }
}

/** 详情页艺术字标题（3.3）：logo 就绪前显示文字标题，就绪后替换为艺术字标题。
 *  H16：从左上角挪到左下角压在底部渐变上，左对齐。
 *  H19：标题宽度与播放键一致（左对齐），logo 等比缩放（不拉伸变形），高度上限 = 左列宽 × 0.44。
 *  H20：① 深色 logo 可读性——解码后统计不透明像素平均亮度与饱和度，只有「低亮度 + 低饱和」
 *         （中性黑/深灰，如《平屋慢生活》HIRAYASUMI）才判为深色 logo；亮色/彩色 logo 的饱和度
 *         或亮度高，完全不处理、不发灰（如《怪物》红色艺术字、《风骚律师》红黄艺术字）。
 *  H23：深色 logo 去掉 H20 的增亮 + 椭圆柔光（过头了），只保留贴合轮廓的白色描边/白边；
 *       logo 本体像素仍原样绘制，不增亮、不改色。
 *       ② 高度上限放宽到 左列宽 × 0.60，让窄 logo（如《霸道横行》1.63:1）宽度更接近播放键，
 *         仍不溢出左列、不压右列；无 logo / 加载失败回退文字标题，字号/行高随列宽等比匹配。 */
private const val DARK_LOGO_LUMA = 90f
private const val DARK_LOGO_SAT = 0.45f

@Composable
private fun DetailArtTitle(item: MediaItem, columnWidth: Dp) {
    val logoPath = item.clearLogoPath
    val art by produceState<ClearLogoCache.LogoArt?>(initialValue = null, key1 = item.id, key2 = logoPath) {
        value = when {
            logoPath.isBlank() -> null
            logoPath.startsWith("http://", ignoreCase = true) || logoPath.startsWith("https://", ignoreCase = true) ->
                ClearLogoCache.loadRawWithLumaUrl(logoPath, QuarkBoxApp.instance.imageOkHttpClient)
            else -> ClearLogoCache.loadRawWithLuma(logoPath)
        }
    }
    // H20：高度上限 0.44 → 0.60（列宽 251.5dp 时约 150.9dp），让偏窄 logo 更接近播放键宽
    val maxLogoHeight = columnWidth * 0.60f
    val density = LocalDensity.current
    Box(contentAlignment = Alignment.BottomStart) {
        val current = art
        if (current != null) {
            val dark = current.hasTransparency && current.meanLuma < DARK_LOGO_LUMA && current.meanSat < DARK_LOGO_SAT
            val wPx = with(density) { columnWidth.toPx() }
            val maxHPx = with(density) { maxLogoHeight.toPx() }
            val iw = current.image.width.toFloat()
            val ih = current.image.height.toFloat()
            val fit = minOf(wPx / iw, maxHPx / ih)
            val dw = iw * fit
            val dh = ih * fit
            val boxH = with(density) { dh.toDp() }
            Canvas(
                modifier = Modifier
                    .width(columnWidth)
                    .height(boxH)
            ) {
                val top = size.height - dh
                if (dark) {
                    // H23：只加白色描边/白边（去掉 H20 的椭圆柔光与增亮）——
                    // 把 logo 不透明像素染成白色、沿圆周偏移一圈压在真实 logo 下方，形成均匀白边；
                    // 白边只垫在轮廓外沿，不改 logo 本体像素亮度/颜色。
                    val ring = 2.0.dp.toPx()
                    val whiteTint = ColorFilter.tint(Color.White.copy(alpha = 0.85f), BlendMode.SrcIn)
                    for (k in 0 until 16) {
                        val ang = (k * Math.PI / 8.0).toFloat()
                        drawImage(
                            image = current.image,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(current.image.width, current.image.height),
                            dstOffset = IntOffset(
                                (cos(ang) * ring).roundToInt(),
                                (top + sin(ang) * ring).roundToInt()
                            ),
                            dstSize = IntSize(dw.roundToInt().coerceAtLeast(1), dh.roundToInt().coerceAtLeast(1)),
                            colorFilter = whiteTint,
                            filterQuality = FilterQuality.Medium
                        )
                    }
                }
                // 真实 logo 原样绘制（不改颜色、不压灰、不增亮）
                drawImage(
                    image = current.image,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(current.image.width, current.image.height),
                    dstOffset = IntOffset(0, top.roundToInt()),
                    dstSize = IntSize(dw.roundToInt().coerceAtLeast(1), dh.roundToInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.Medium
                )
            }
        }
        Text(
            text = item.title,
            color = Color.White,
            fontSize = (columnWidth.value * 0.095f).sp,
            lineHeight = (columnWidth.value * 0.112f).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.graphicsLayer { alpha = if (art != null) 0f else 1f }
        )
    }
}

/** 剧集区（3.3）：仅电视剧显示横向剧集卡片行；翻页靠焦点在剧集卡上左右移动、横向列表自动滚动（LazyRow bringIntoView）。
 *  H14：删除「更多」圆形触发按钮及其菜单，以及「上一集 / 下一集」两个圆形箭头按钮；电影不再显示「视频文件」列表。
 *  H17：卡片间距收紧到 12dp、单卡 240dp 宽，一屏约露 3 张半提示可横滚；真实播放记录（progress）透传给卡片。 */
@Composable
private fun DetailEpisodesSection(
    item: MediaItem,
    currentFid: String?,
    selectedSeason: Int,
    isSeasonWatched: Boolean = false,
    episodes: List<MetadataService.EpisodeInfo>?,
    progress: WatchProgress?,
    watchedState: WatchedStateSnapshot = WatchedStateSnapshot(),
    onPlayFile: (MediaFile) -> Unit,
    onLongPressFile: ((MediaFile) -> Unit)? = null,
    onFileBoundsChanged: ((String, Rect) -> Unit)? = null,
    onFocused: () -> Unit = {}
) {
    Column(modifier = Modifier.onFocusChanged { if (it.hasFocus) onFocused() }) {
        // H9 口径修正：区分全剧总数与当前季集数（显式标注两口径）
        val seasonFiles = remember(item.files, selectedSeason) {
            item.files.filter { (it.season ?: 1) == selectedSeason }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("剧集", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(8.dp))
            Text(
                "全剧 ${item.files.size} 集 · 第 $selectedSeason 季 ${seasonFiles.size} 集",
                color = Color.White.copy(alpha = 0.5f),
                style = MaterialTheme.typography.labelMedium
            )
            if (isSeasonWatched) {
                Spacer(Modifier.width(5.dp))
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = "本季已看完",
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        val eps = episodes
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!eps.isNullOrEmpty()) {
                items(eps, key = { "tmdb_${it.number}" }) { ep ->
                    val file = seasonFiles.firstOrNull { it.episode == ep.number }
                        ?: seasonFiles.getOrNull(eps.indexOf(ep))
                    // 真实播放记录只属于当前条目的一条 fid：只有与该集文件 fid 一致且看过 > 0 才算有进度
                    val epProgress = progress?.takeIf {
                        file != null && it.fid == file.fid && it.positionMs > 0L && it.durationMs > 0L
                    }
                    val epWatched = file != null && watchedState.isEpisodeWatched(item, file)
                    DetailEpisodeCard(
                        episodeNumber = ep.number,
                        runtime = ep.runtimeMin,
                        stillLocal = ep.stillLocal,
                        stillUrl = ep.stillUrl,
                        isCurrent = file != null && currentFid == file.fid,
                        enabled = file != null,
                        progress = epProgress,
                        isWatched = epWatched,
                        onClick = { file?.let(onPlayFile) },
                        onLongPress = if (file != null && onLongPressFile != null) {
                            { onLongPressFile(file) }
                        } else null,
                        onBoundsChanged = if (file != null && onFileBoundsChanged != null) {
                            { rect -> onFileBoundsChanged(file.fid, rect) }
                        } else null
                    )
                }
                // 本地文件数多于 TMDB 单集数时，剩余文件补集数卡片（保证每个文件可达可播）
                val extraCount = seasonFiles.size - eps.size
                if (extraCount > 0) {
                    items(extraCount, key = { "local_extra_$it" }) { idx ->
                        val file = seasonFiles[eps.size + idx]
                        ExtraEpisodeChip(
                            label = file.displayEpisodeLabel(eps.size + idx),
                            isCurrent = currentFid == file.fid,
                            isWatched = watchedState.isEpisodeWatched(item, file),
                            onClick = { onPlayFile(file) },
                            onLongPress = onLongPressFile?.let { cb -> { cb(file) } },
                            onBoundsChanged = onFileBoundsChanged?.let { cb -> { rect -> cb(file.fid, rect) } }
                        )
                    }
                }
            } else {
                // Q1 回退：没有 TMDB 单集数据时用集数卡片
                items(seasonFiles.size, key = { "local_$it" }) { idx ->
                    val file = seasonFiles[idx]
                    ExtraEpisodeChip(
                        label = file.displayEpisodeLabel(idx),
                        isCurrent = currentFid == file.fid,
                        isWatched = watchedState.isEpisodeWatched(item, file),
                        onClick = { onPlayFile(file) },
                        onLongPress = onLongPressFile?.let { cb -> { cb(file) } },
                        onBoundsChanged = onFileBoundsChanged?.let { cb -> { rect -> cb(file.fid, rect) } }
                    )
                }
            }
        }

        // H14：「更多」按钮与「上一集 / 下一集」两个圆形箭头按钮均已整体删除，仅保留剧集卡横向列表
        Spacer(Modifier.height(12.dp))
    }
}

/** 本地集数卡片（无 TMDB 缩略图时的玻璃小卡片，当前集白色描边高亮） */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExtraEpisodeChip(
    label: String,
    isCurrent: Boolean,
    isWatched: Boolean = false,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    onBoundsChanged: ((Rect) -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scaleAnim by animateFloatAsState(
        targetValue = if (focused) 1.05f else 1f,
        animationSpec = tween(durationMillis = 160),
        label = "extraEpScale"
    )
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .width(150.dp)
            .height(56.dp)
            .let { m ->
                if (onBoundsChanged != null) {
                    m.onGloballyPositioned { coords -> onBoundsChanged(coords.boundsInRoot()) }
                } else m
            }
            .graphicsLayer {
                scaleX = scaleAnim
                scaleY = scaleAnim
            }
            .clip(shape)
            .background(if (focused) Color.White else Color(0xB312161F))
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = when {
                    focused -> Color.White
                    isCurrent -> Color.White.copy(alpha = 0.72f)
                    else -> Color.White.copy(alpha = 0.18f)
                },
                shape = shape
            )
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
        val ink = if (focused) Color(0xFF12151C) else if (isCurrent) Color.White else Color.White.copy(alpha = 0.85f)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp)
        ) {
            Text(
                text = label,
                color = ink,
                fontWeight = if (focused || isCurrent) FontWeight.Bold else FontWeight.Medium,
                fontSize = 14.sp,
                maxLines = 1
            )
            if (isWatched) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = "已看完",
                    tint = ink,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/** TMDB 单集卡片（H17 质感增强）：剧照全幅铺满整张卡片、底部渐变压暗；
 *  信息行压在渐变左下：「第 X 集」白字 + 当前集标记 + 时长灰字；简介不再显示、图片上无集数标签。
 *  - 已播进度：卡片最底部白色细条（来自真实播放记录；无记录不画）；看完的集在集数后加小勾；
 *  - 焦点卡：白框 + 轻微放大 + 阴影、剧照提亮；非焦点卡：无框、剧照略暗；
 *  - 当前集：中央播放圆钮（H17 缩小到 34dp）；圆角统一 12dp。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DetailEpisodeCard(
    episodeNumber: Int,
    runtime: Int,
    stillLocal: String,
    stillUrl: String = "",
    isCurrent: Boolean,
    enabled: Boolean,
    progress: WatchProgress?,
    isWatched: Boolean = false,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    onBoundsChanged: ((Rect) -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scaleAnim by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 170),
        label = "epCardScale"
    )
    val shadowAnim by animateDpAsState(
        targetValue = if (focused) 16.dp else 0.dp,
        animationSpec = tween(durationMillis = 170),
        label = "epCardShadow"
    )
    val dimAnim by animateFloatAsState(
        targetValue = if (focused) 0f else 0.26f,
        animationSpec = tween(durationMillis = 170),
        label = "epCardDim"
    )
    val fraction = progress?.fraction?.coerceIn(0f, 1f) ?: 0f
    val completed = isWatched || progress?.isCompleted == true
    val shape = RoundedCornerShape(12.dp)

    Box(
        modifier = Modifier
            .width(240.dp)
            .let { m ->
                if (onBoundsChanged != null) {
                    m.onGloballyPositioned { coords -> onBoundsChanged(coords.boundsInRoot()) }
                } else m
            }
            .graphicsLayer {
                scaleX = scaleAnim
                scaleY = scaleAnim
                this.shape = shape
                clip = false
                shadowElevation = shadowAnim.toPx()
            }
            .clip(shape)
            .background(Color(0xFF1B1D22))
            // 焦点卡白框（画在内容之上）；非焦点无框
            .then(if (focused) Modifier.border(2.dp, Color.White, shape) else Modifier)
            .let { m ->
                if (enabled && onLongPress != null) {
                    m.tvKeyHandler(enabled = enabled, onClick = onClick, onLongPress = onLongPress)
                        .combinedClickable(
                            interactionSource = interaction,
                            indication = null,
                            enabled = enabled,
                            onClick = onClick,
                            onLongClick = onLongPress
                        )
                } else {
                    m.clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        ) {
            val stillModel: Any? = remember(stillLocal, stillUrl) {
                when {
                    stillLocal.isNotBlank() && java.io.File(stillLocal).exists() -> java.io.File(stillLocal)
                    stillUrl.isNotBlank() -> stillUrl
                    else -> null
                }
            }
            if (stillModel != null) {
                AsyncImage(
                    model = stillModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF23262E))
                )
            }
            // 非焦点剧照略暗，焦点到达变亮（只压暗剧照，不压暗信息行文字）
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color.Black.copy(alpha = dimAnim))
            )
            // 底部渐变：压暗剧照保证左下角文字可读
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.40f to Color.Transparent,
                            0.70f to Color.Black.copy(alpha = 0.52f),
                            1f to Color.Black.copy(alpha = 0.90f)
                        )
                    )
            )
            // 当前集：中央播放圆钮（H17 缩小：44dp → 34dp，图标 28dp → 20dp）
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.34f))
                        .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            // 信息行：第 X 集（白）[✓ 看完] · 当前（白）· 时长（灰）
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
            ) {
                Text(
                    text = "第 $episodeNumber 集",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                if (completed) {
                    Spacer(Modifier.width(3.dp))
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "已看完",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
                if (isCurrent) {
                    Text(
                        text = " · 当前",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                if (runtime > 0) {
                    Text(
                        text = " · $runtime 分钟",
                        color = Color.White.copy(alpha = 0.60f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
            // 已播进度：最底部白色细条，按真实已播比例从左铺满（无记录不画）
            if (progress != null && fraction > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(fraction)
                        .height(3.dp)
                        .background(Color.White)
                )
            }
        }
    }
}

/** 演职人员区（H8，TMDB/Emby 共用）：头像 + 姓名 + 所饰角色（不可点击，纯展示）；
 *  onFocused 默认空实现，仅 Emby 详情页传入以触发背景模糊，本地媒体详情页无变化。 */
@Composable
private fun DetailCastSection(
    cast: List<MetadataService.CastMember>,
    onFocused: () -> Unit = {}
) {
    Column {
        Text("演职人员", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(cast, key = { it.name + it.avatarUrl }) { c ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    // 可聚焦（无点击动作）：TV 上信息卡持有焦点以便 D-pad 纵向导航穿透本区
                    modifier = Modifier
                        .width(110.dp)
                        .onFocusChanged { if (it.isFocused) onFocused() }
                        .focusable()
                        .tvFocusHighlight(scaleWhenFocused = 1.05f, cornerRadius = 16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF23262E))
                            .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                    ) {
                        val avatarModel: Any? = remember(c.avatarLocal, c.avatarUrl) {
                            when {
                                c.avatarLocal.isNotBlank() && java.io.File(c.avatarLocal).exists() -> java.io.File(c.avatarLocal)
                                c.avatarUrl.isNotBlank() -> c.avatarUrl
                                else -> null
                            }
                        }
                        if (avatarModel != null) {
                            AsyncImage(
                                model = avatarModel,
                                contentDescription = c.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                Icons.Rounded.Person,
                                null,
                                tint = ObsidianColors.TextMuted,
                                modifier = Modifier.align(Alignment.Center).size(36.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        c.name,
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (c.character.isNotBlank()) {
                        Text(
                            c.character,
                            color = Color.White.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** 自建片库详情页媒体信息区（v76 补充：每类一张独立毛玻璃卡片，单卡按内容自适应不拉满整行）。 */
@Composable
private fun DetailResourceSection(
    columns: List<MediaInfoColumn>,
    autoFocusFirstCard: Boolean = false
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "媒体信息",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            lineHeight = 20.sp
        )
        MediaInfoIndependentCardsRow(
            columns = columns,
            autoFocusFirstCard = autoFocusFirstCard
        )
    }
}

/* ==================== 详情页下方资料区（v76 补充：独立毛玻璃卡片并排：来源 / 视频 / 音频 / 字幕） ==================== */

/** 详情页毛玻璃卡片：白 12% 半透明填充 + 白 15% 发丝描边 + 14dp 圆角（Emby 与自建片库共用）。 */
@Composable
private fun EmbyFrostedGlassCard(
    modifier: Modifier = Modifier,
    focusableCard: Boolean = true,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val cardShape = RoundedCornerShape(14.dp)
    val bgColor by animateColorAsState(
        targetValue = if (focusableCard && focused) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.12f),
        animationSpec = tween(durationMillis = 150),
        label = "embyFrostedBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (focusableCard && focused) Color.White.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.15f),
        animationSpec = tween(durationMillis = 150),
        label = "embyFrostedBorder"
    )
    Box(
        modifier = modifier
            .clip(cardShape)
            .background(bgColor)
            .border(
                width = if (focusableCard && focused) 1.5.dp else 1.dp,
                color = borderColor,
                shape = cardShape
            )
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { if (it.isFocused || it.hasFocus) onFocused() }
            .then(
                if (focusableCard) Modifier.focusable(interactionSource = interaction)
                else Modifier
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content
        )
    }
}

/**
 * 独立毛玻璃卡片横向并排容器（来源信息 / 视频流 / 音频流 / 字幕流各占一张卡）：
 * - 宽屏 / TV（>= 600dp）：单行横向并排，卡间留 14dp 间距；
 *   - 只有 1 张卡时按内容自适应宽度，绝不拉满整行；
 *   - 多张卡时由 [MediaInfoCardWidthAllocator] 按各自内容分配宽度，长值自动换行不截断；
 *   - 外层 Row 使用 `IntrinsicSize.Max` + 每卡 `fillMaxHeight()`，高度对齐最高卡片且内容顶对齐。
 * - 窄屏（< 600dp）：每行最多 2 张卡，同样独立卡片 + 等高顶对齐。
 */
@Composable
private fun MediaInfoIndependentCardsRow(
    columns: List<MediaInfoColumn>,
    onCardFocused: () -> Unit = {},
    autoFocusFirstCard: Boolean = false
) {
    if (columns.isEmpty()) return
    val firstCardFocus = remember { FocusRequester() }
    LaunchedEffect(autoFocusFirstCard, columns.size) {
        if (autoFocusFirstCard) {
            kotlinx.coroutines.delay(320L)
            runCatching { firstCardFocus.requestFocus() }
        }
    }

    val isWide = LocalConfiguration.current.screenWidthDp >= 600
    val gapDp = MediaInfoCardWidthAllocator.CARD_GAP_DP.dp
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val availableWidthDp = maxWidth.value
        if (isWide) {
            val widthsDp = remember(columns, availableWidthDp) {
                MediaInfoCardWidthAllocator.allocateRowWidthsDp(
                    columns = columns,
                    availableWidthDp = availableWidthDp,
                    gapDp = MediaInfoCardWidthAllocator.CARD_GAP_DP
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(gapDp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max)
            ) {
                columns.forEachIndexed { idx, col ->
                    EmbyFrostedGlassCard(
                        focusableCard = true,
                        focusRequester = if (idx == 0 && autoFocusFirstCard) firstCardFocus else null,
                        onFocused = onCardFocused,
                        modifier = Modifier
                            .width(widthsDp[idx].dp)
                            .fillMaxHeight()
                    ) {
                        MediaInfoCardBody(column = col)
                    }
                }
            }
        } else {
            val rows = remember(columns) { columns.chunked(2) }
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                rows.forEachIndexed { rowIdx, pair ->
                    val widthsDp = remember(pair, availableWidthDp) {
                        MediaInfoCardWidthAllocator.allocateRowWidthsDp(
                            columns = pair,
                            availableWidthDp = availableWidthDp,
                            gapDp = MediaInfoCardWidthAllocator.CARD_GAP_DP
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(gapDp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max)
                    ) {
                        pair.forEachIndexed { colIdx, col ->
                            EmbyFrostedGlassCard(
                                focusableCard = true,
                                focusRequester = if (rowIdx == 0 && colIdx == 0 && autoFocusFirstCard) firstCardFocus else null,
                                onFocused = onCardFocused,
                                modifier = Modifier
                                    .width(widthsDp[colIdx].dp)
                                    .fillMaxHeight()
                            ) {
                                MediaInfoCardBody(column = col)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaInfoCardBody(
    column: MediaInfoColumn,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(9.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = column.title,
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.3.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.10f))
            )
        }
        column.fields.forEach { (label, value) ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    color = Color.White.copy(alpha = 0.56f),
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = value,
                    color = Color.White.copy(alpha = 0.95f),
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Medium,
                    softWrap = true
                )
            }
        }
    }
}

/** Emby「媒体信息」区：顶部标题 + 多版本切换 chips，下方每类一张独立毛玻璃卡片横向并排。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailEmbyMediaInfoPanel(
    display: EmbyDetailDisplayModel,
    columns: List<MediaInfoColumn>,
    onSelectVersion: (Int) -> Unit,
    onFocused: () -> Unit,
    autoFocusFirstCard: Boolean = false
) {
    val hasVersions = display.versions.size > 1
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "媒体信息",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                lineHeight = 20.sp
            )
            if (hasVersions) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    display.versions.forEach { ver ->
                        val selected = ver.index == display.activeVersionIndex
                        val interaction = remember { MutableInteractionSource() }
                        val focused by interaction.collectIsFocusedAsState()
                        val chipBg by animateColorAsState(
                            targetValue = when {
                                focused -> Color.White
                                selected -> Color.White.copy(alpha = 0.22f)
                                else -> Color.White.copy(alpha = 0.12f)
                            },
                            animationSpec = tween(150),
                            label = "embyVerBg"
                        )
                        val chipFg by animateColorAsState(
                            targetValue = if (focused) Color(0xFF12151C) else Color.White.copy(alpha = if (selected) 0.96f else 0.80f),
                            animationSpec = tween(150),
                            label = "embyVerFg"
                        )
                        val chipBorder by animateColorAsState(
                            targetValue = when {
                                focused -> Color.White
                                selected -> Color.White.copy(alpha = 0.40f)
                                else -> Color.White.copy(alpha = 0.15f)
                            },
                            animationSpec = tween(150),
                            label = "embyVerBorder"
                        )
                        val chipShape = RoundedCornerShape(8.dp)
                        Box(
                            modifier = Modifier
                                .clip(chipShape)
                                .background(chipBg)
                                .border(1.dp, chipBorder, chipShape)
                                .onFocusChanged { if (it.isFocused) onFocused() }
                                .clickable(interactionSource = interaction, indication = null) {
                                    onSelectVersion(ver.index)
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = ver.label,
                                color = chipFg,
                                fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (columns.isNotEmpty()) {
            MediaInfoIndependentCardsRow(
                columns = columns,
                onCardFocused = onFocused,
                autoFocusFirstCard = autoFocusFirstCard
            )
        }
    }
}

/** Emby 章节区：每个章节 chip 采用同款毛玻璃底（白 12% + 白 15% 描边），聚焦纯白底黑字。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailEmbyChaptersSection(
    chapters: List<Pair<String, String>>,
    onFocused: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "章节（${chapters.size}）",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            chapters.forEach { (time, name) ->
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                val chipShape = RoundedCornerShape(10.dp)
                val bgColor by animateColorAsState(
                    targetValue = if (focused) Color.White else Color.White.copy(alpha = 0.12f),
                    animationSpec = tween(150),
                    label = "chapterChipBg"
                )
                val borderColor by animateColorAsState(
                    targetValue = if (focused) Color.White else Color.White.copy(alpha = 0.15f),
                    animationSpec = tween(150),
                    label = "chapterChipBorder"
                )
                val timeColor by animateColorAsState(
                    targetValue = if (focused) Color(0xFF12151C).copy(alpha = 0.72f) else Color.White.copy(alpha = 0.65f),
                    animationSpec = tween(150),
                    label = "chapterChipTime"
                )
                val nameColor by animateColorAsState(
                    targetValue = if (focused) Color(0xFF12151C) else Color.White.copy(alpha = 0.94f),
                    animationSpec = tween(150),
                    label = "chapterChipName"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(chipShape)
                        .background(bgColor)
                        .border(1.dp, borderColor, chipShape)
                        .onFocusChanged { if (it.isFocused) onFocused() }
                        .focusable(interactionSource = interaction)
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = time,
                        color = timeColor,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    if (name.isNotBlank()) {
                        Text(
                            text = name,
                            color = nameColor,
                            fontSize = 12.sp,
                            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** Emby 发行与标签紧凑行：不单独占大框，紧凑呈现首映日期 / 工作室 / 标签。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailEmbyExtraMetaRow(
    rows: List<Pair<String, String>>,
    onFocused: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    val bgColor by animateColorAsState(
        targetValue = if (focused) Color.White.copy(alpha = 0.12f) else Color.Transparent,
        animationSpec = tween(150),
        label = "embyExtraMetaBg"
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bgColor)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusable(interactionSource = interaction)
            .padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        rows.forEach { (label, value) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = label,
                    color = Color.White.copy(alpha = 0.58f),
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
                Text(
                    text = value,
                    color = Color.White.copy(alpha = 0.90f),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** 类似作品区（Q3）：TMDB similar 与片库匹配后的条目，点击跳对应详情页 */
@Composable
private fun DetailSimilarSection(
    similarItems: List<MediaItem>,
    store: AppStore,
    watchedState: WatchedStateSnapshot,
    onOpenItem: (MediaItem) -> Unit
) {
    Column {
        Text("类似作品", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            items(similarItems, key = { it.id }) { m ->
                Surface(
                    onClick = { onOpenItem(m) },
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
                    modifier = Modifier.tvFocusHighlight(scaleWhenFocused = 1.06f, cornerRadius = 12.dp)
                ) {
                    Column(modifier = Modifier.width(170.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(topStart = 11.dp, topEnd = 11.dp))
                        ) {
                            PosterArtwork(item = m, store = store, modifier = Modifier.fillMaxSize())
                            if (watchedState.isItemWatched(m)) {
                                com.quarkbox.app.ui.components.WatchedCornerBadge(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 6.dp, end = 6.dp)
                                )
                            }
                        }
                        Text(
                            m.title,
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

/* ==================== Manual Poster / Metadata Rematch Dialog ==================== */

@Composable
private fun MetadataRematchDialog(
    item: MediaItem,
    metadataService: MetadataService,
    onDismiss: () -> Unit,
    onApplied: (MediaItem) -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(item.title) }
    var yearText by remember { mutableStateOf(item.year?.toString().orEmpty()) }
    var kind by remember { mutableStateOf(item.kind.ifBlank { "movie" }) }
    var searching by remember { mutableStateOf(false) }
    var applyingId by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<MetaSearchResult>>(emptyList()) }
    var showPosterPicker by remember { mutableStateOf(false) }
    var loadingPosters by remember { mutableStateOf(false) }
    var posterCandidates by remember { mutableStateOf<List<MetadataService.PosterCandidate>>(emptyList()) }
    var applyingPosterUrl by remember { mutableStateOf<String?>(null) }
    val tmdbId = item.meta?.tmdbId ?: 0
    val hasTmdbKey = remember { metadataService.hasTmdbApiKey() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val queryInputFocus = remember { FocusRequester() }
    val yearInputFocus = remember { FocusRequester() }
    val closeBtnFocus = remember { FocusRequester() }
    val movieChipFocus = remember { FocusRequester() }
    val searchBtnFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        repeat(10) {
            kotlinx.coroutines.delay(if (it == 0) 100L else 90L)
            if (runCatching { queryInputFocus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    fun doSearch() {
        val q = query.trim()
        if (q.isEmpty()) return
        searching = true
        scope.launch {
            results = runCatching { metadataService.search(q) }.getOrDefault(emptyList())
            searching = false
        }
    }

    LaunchedEffect(Unit) { doSearch() }

    val modalShape = RoundedCornerShape(24.dp)
    val modalBg = Color(0xEB18181C)
    val hairline = Color.White.copy(alpha = 0.12f)
    val textPrimary = Color(0xFFF2F2F7)
    val textSecondary = Color(0xFF9A9AA1)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .imePadding()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Back) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 36.dp, start = 20.dp, end = 20.dp)
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .heightIn(max = 468.dp)
                    .clip(modalShape)
                    .background(modalBg)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.06f), Color.Transparent)
                        )
                    )
                    .border(1.dp, hairline, modalShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
                    // 顶栏：标题 + 圆角玻璃关闭键
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "编辑片名 / 手动识别",
                                color = textPrimary,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "仅修改本机片库并永久锁定，绝不改动网盘原文件名",
                                color = textSecondary,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        RematchCloseButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .focusRequester(closeBtnFocus)
                                .focusProperties { down = searchBtnFocus }
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    // 第一行：片名输入 + 年份输入（圆角深色半透明，聚焦纯白边）
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        RematchGlassInput(
                            value = query,
                            onValueChange = { query = it },
                            label = "片名",
                            placeholder = "输入正确片名或英文原名…",
                            onMoveDown = {
                                keyboardController?.hide()
                                runCatching { movieChipFocus.requestFocus() }.isSuccess
                            },
                            modifier = Modifier.weight(1f),
                            inputModifier = Modifier
                                .focusRequester(queryInputFocus)
                                .focusProperties {
                                    right = yearInputFocus
                                    down = movieChipFocus
                                }
                        )
                        RematchGlassInput(
                            value = yearText,
                            onValueChange = { if (it.length <= 4) yearText = it.filter { ch -> ch.isDigit() } },
                            label = "年份",
                            placeholder = "可选",
                            onMoveDown = {
                                keyboardController?.hide()
                                runCatching { searchBtnFocus.requestFocus() }.isSuccess
                            },
                            modifier = Modifier.width(126.dp),
                            inputModifier = Modifier
                                .focusRequester(yearInputFocus)
                                .focusProperties {
                                    left = queryInputFocus
                                    right = closeBtnFocus
                                    down = searchBtnFocus
                                }
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    // 第二行：类型胶囊（电影/剧集，选中与焦点一眼可分）+ 圆角操作胶囊
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        RematchChoicePill(
                            label = "电影",
                            selected = kind == "movie",
                            onClick = { kind = "movie" },
                            modifier = Modifier
                                .focusRequester(movieChipFocus)
                                .focusProperties { up = queryInputFocus }
                        )
                        RematchChoicePill(
                            label = "剧集",
                            selected = kind == "tv",
                            onClick = { kind = "tv" },
                            modifier = Modifier.focusProperties { up = queryInputFocus }
                        )
                        Spacer(Modifier.weight(1f))
                        RematchActionPill(
                            label = "仅保存片名",
                            enabled = query.isNotBlank() && applyingId == null,
                            emphasized = false,
                            onClick = {
                                val newTitle = query.trim()
                                val newYear = yearText.toIntOrNull()?.takeIf { it in 1900..2099 }
                                val updated = item.copy(
                                    title = newTitle,
                                    year = newYear ?: item.year,
                                    kind = kind,
                                    category = if (kind == "tv") "tv" else "movie",
                                    manualLocked = true,
                                    updatedAt = System.currentTimeMillis()
                                )
                                onApplied(updated)
                            },
                            modifier = Modifier.focusProperties { up = queryInputFocus }
                        )
                        RematchActionPill(
                            label = "搜海报",
                            icon = Icons.Rounded.Search,
                            emphasized = true,
                            onClick = {
                                showPosterPicker = false
                                doSearch()
                            },
                            modifier = Modifier
                                .focusRequester(searchBtnFocus)
                                .focusProperties { up = yearInputFocus }
                        )
                        if (tmdbId > 0) {
                            RematchActionPill(
                                label = if (showPosterPicker) "返回结果" else "更换海报",
                                enabled = applyingPosterUrl == null,
                                emphasized = showPosterPicker,
                                onClick = {
                                    showPosterPicker = !showPosterPicker
                                    if (showPosterPicker && posterCandidates.isEmpty() && !loadingPosters) {
                                        loadingPosters = true
                                        scope.launch {
                                            posterCandidates = runCatching {
                                                metadataService.fetchTmdbPosterCandidates(tmdbId, item.isTv)
                                            }.getOrDefault(emptyList())
                                            loadingPosters = false
                                        }
                                    }
                                },
                                modifier = Modifier.focusProperties { up = yearInputFocus }
                            )
                        }
                    }

                    // 锁定状态行：可一键解除锁定
                    if (item.manualLocked) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "当前已锁定手动识别结果，重新同步不会被覆盖",
                                color = textSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            RematchActionPill(
                                label = "解除锁定",
                                emphasized = false,
                                compact = true,
                                onClick = {
                                    onApplied(item.copy(manualLocked = false, updatedAt = System.currentTimeMillis()))
                                }
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.08f))
                    )
                    Spacer(Modifier.height(12.dp))

                    // 候选列表 / 海报选择器
                    when {
                        showPosterPicker -> {
                            when {
                                loadingPosters -> {
                                    Box(modifier = Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                                    }
                                }
                                posterCandidates.isEmpty() -> {
                                    Box(modifier = Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = if (hasTmdbKey) "TMDB 暂无可选海报" else "未配置 TMDB API Key，请先在设置 → 媒体库中填写",
                                            color = textSecondary,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                                else -> {
                                    Text(
                                        text = "选择 TMDB 官方海报（选中后自动锁定，不被自动同步覆盖）",
                                        color = textSecondary,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(bottom = 10.dp)
                                    )
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        items(posterCandidates, key = { it.url }) { cand ->
                                            val isCurrent = item.coverRemote == cand.url || item.meta?.coverUrl == cand.url
                                            val isApplyingThis = applyingPosterUrl == cand.url
                                            val pInter = remember { MutableInteractionSource() }
                                            val pFocused by pInter.collectIsFocusedAsState()
                                            val pShape = RoundedCornerShape(14.dp)
                                            Box(
                                                modifier = Modifier
                                                    .width(98.dp)
                                                    .clip(pShape)
                                                    .background(Color.White.copy(alpha = 0.06f))
                                                    .border(
                                                        width = if (pFocused) 2.5.dp else if (isCurrent) 1.5.dp else 1.dp,
                                                        color = when {
                                                            pFocused -> Color.White
                                                            isCurrent -> Color.White.copy(alpha = 0.45f)
                                                            else -> Color.White.copy(alpha = 0.12f)
                                                        },
                                                        shape = pShape
                                                    )
                                                    .clickable(interactionSource = pInter, indication = null) {
                                                        if (applyingPosterUrl != null) return@clickable
                                                        applyingPosterUrl = cand.url
                                                        scope.launch {
                                                            val updated = runCatching {
                                                                metadataService.applyCustomPoster(item, cand.url)
                                                            }.getOrNull()
                                                            applyingPosterUrl = null
                                                            if (updated != null) onApplied(updated)
                                                        }
                                                    }
                                            ) {
                                                AsyncImage(
                                                    model = cand.url,
                                                    contentDescription = cand.langLabel,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .aspectRatio(2f / 3f)
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopStart)
                                                        .padding(6.dp)
                                                        .clip(RoundedCornerShape(50))
                                                        .background(
                                                            if (pFocused) Color.White else Color.Black.copy(alpha = 0.72f)
                                                        )
                                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        text = if (isCurrent) "当前" else cand.langLabel,
                                                        color = if (pFocused) Color(0xFF12151C) else Color.White,
                                                        fontSize = 9.5.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                                if (isApplyingThis) {
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .matchParentSize()
                                                            .background(Color.Black.copy(alpha = 0.55f))
                                                    ) {
                                                        CircularProgressIndicator(
                                                            color = Color.White,
                                                            strokeWidth = 2.dp,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        searching -> {
                            Box(modifier = Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                            }
                        }
                        results.isEmpty() -> {
                            Box(modifier = Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "未找到海报结果，可精简片名重试，或点击「仅保存片名」直接锁定",
                                    color = textSecondary,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f, fill = false)
                            ) {
                                items(results, key = { "${it.source}_${it.id}_${it.title}" }) { r ->
                                    val isApplying = applyingId == r.id
                                    RematchCandidateRow(
                                        result = r,
                                        isApplying = isApplying,
                                        onClick = {
                                            if (applyingId != null) return@RematchCandidateRow
                                            applyingId = r.id
                                            scope.launch {
                                                val base = item.copy(kind = kind, manualLocked = true)
                                                val applied = metadataService.applySearchResult(base, r)
                                                    .copy(kind = kind, manualLocked = true)
                                                val updated = runCatching {
                                                    metadataService.enrichAppliedWithTmdb(applied, skipRuntimeCheck = true)
                                                }.getOrNull() ?: applied
                                                onApplied(updated.copy(kind = kind, manualLocked = true))
                                            }
                                        }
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

/** v73：tvOS 圆角深色半透明输入框（白聚焦边 + 深色玻璃底，替代旧描边 OutlinedTextField）。 */
@Composable
private fun RematchGlassInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    onMoveDown: () -> Boolean = { false },
    modifier: Modifier = Modifier,
    inputModifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(44.dp)
            .clip(shape)
            .background(if (focused) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.07f))
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Color.White else Color.White.copy(alpha = 0.14f),
                shape = shape
            )
            .padding(horizontal = 14.dp)
    ) {
        Text(
            text = label,
            color = if (focused) Color.White else Color(0xFF9A9AA1),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = Color(0xFF6E6E73),
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = Color(0xFFF2F2F7),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium
                ),
                cursorBrush = SolidColor(Color.White),
                modifier = inputModifier
                    .fillMaxWidth()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown) {
                            onMoveDown()
                        } else {
                            false
                        }
                    }
                    .onFocusChanged { focused = it.isFocused }
            )
        }
    }
}

/** v73：tvOS 圆形关闭玻璃键（聚焦纯白圆底深色图标）。 */
@Composable
private fun RematchCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.08f))
            .border(1.dp, if (focused) Color.White else Color.White.copy(alpha = 0.14f), CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "关闭",
            tint = if (focused) Color(0xFF12151C) else Color(0xFFF2F2F7),
            modifier = Modifier.size(17.dp)
        )
    }
}

/** v73：tvOS 胶囊单选键（聚焦=纯白底深色字；选中未聚焦=20%白底+对勾+白字；未选=6%白底灰字）。 */
@Composable
private fun RematchChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    val bg = when {
        focused -> Color.White
        selected -> Color.White.copy(alpha = 0.20f)
        else -> Color.White.copy(alpha = 0.06f)
    }
    val fg = when {
        focused -> Color(0xFF12151C)
        selected -> Color(0xFFF2F2F7)
        else -> Color(0xFF9A9AA1)
    }
    val borderColor = when {
        focused -> Color.White
        selected -> Color.White.copy(alpha = 0.30f)
        else -> Color.White.copy(alpha = 0.10f)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(34.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp)
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

/** v73：tvOS 胶囊动作键（聚焦唯一纯白底深色字，未聚焦采用半透明强调/次级玻璃底）。 */
@Composable
private fun RematchActionPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    emphasized: Boolean = false,
    compact: Boolean = false,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    val bg = when {
        !enabled -> Color.White.copy(alpha = 0.04f)
        focused -> Color.White
        emphasized -> Color.White.copy(alpha = 0.20f)
        else -> Color.White.copy(alpha = 0.09f)
    }
    val fg = when {
        !enabled -> Color(0xFF636366)
        focused -> Color(0xFF12151C)
        else -> Color(0xFFF2F2F7)
    }
    val borderColor = when {
        !enabled -> Color.White.copy(alpha = 0.06f)
        focused -> Color.White
        emphasized -> Color.White.copy(alpha = 0.30f)
        else -> Color.White.copy(alpha = 0.14f)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(if (compact) 28.dp else 34.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .then(
                if (enabled) Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                else Modifier
            )
            .padding(horizontal = if (compact) 11.dp else 14.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = label,
            color = fg,
            fontSize = if (compact) 11.5.sp else 13.sp,
            fontWeight = if (focused || emphasized) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

/** v73：候选识别结果行（圆角深色玻璃卡，聚焦=纯白底深色字，选中态与聚焦态一目了然）。 */
@Composable
private fun RematchCandidateRow(
    result: MetaSearchResult,
    isApplying: Boolean,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(16.dp)
    val titleColor = if (focused) Color(0xFF12151C) else Color(0xFFF2F2F7)
    val subColor = if (focused) Color(0xFF12151C).copy(alpha = 0.72f) else Color(0xFF9A9AA1)
    val mutedColor = if (focused) Color(0xFF12151C).copy(alpha = 0.58f) else Color(0xFF7A7A82)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.06f))
            .border(
                width = 1.dp,
                color = if (focused) Color.White else Color.White.copy(alpha = 0.10f),
                shape = shape
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(10.dp)
    ) {
        AsyncImage(
            model = result.img,
            contentDescription = result.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(54.dp)
                .height(80.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.08f))
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = result.title,
                color = titleColor,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val metaLine = listOfNotNull(
                result.year?.toString(),
                if (result.rating > 0.1) "★ ${String.format("%.1f", result.rating)}" else null,
                if (result.isTv) "剧集" else "电影",
                result.source.uppercase()
            ).joinToString(" · ")
            Text(
                text = metaLine,
                color = subColor,
                style = MaterialTheme.typography.labelMedium
            )
            if (result.genres.isNotEmpty() || result.actors.isNotEmpty()) {
                Text(
                    text = (result.genres.take(3) + result.actors.take(3)).joinToString(" / "),
                    color = mutedColor,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (isApplying) {
            CircularProgressIndicator(
                color = if (focused) Color(0xFF12151C) else Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/* ==================== 3.8 自绘玻璃下拉菜单（替代 Material DropdownMenu 实色黑板） ==================== */

/**
 * 选季菜单项（H15）：
 * - 聚焦行 = 白底黑字胶囊（唯一纯白，打开时自动落焦当前季）
 * - 当前季（未聚焦）= 勾 + 灰字，与焦点行一眼可分
 * - 普通未聚焦 = 透明底 + 白字
 */
@Composable
private fun SeasonMenuItem(
    label: String,
    onClick: () -> Unit,
    highlight: Boolean = false,
    isSeasonWatched: Boolean = false,
    autoFocus: Boolean = false,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {}
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val itemFocus = remember { FocusRequester() }
    val targetFocus = focusRequester ?: itemFocus
    // 打开菜单时可靠落焦当前季（浮层就绪后重试直到真正聚焦）
    LaunchedEffect(autoFocus) {
        if (!autoFocus) return@LaunchedEffect
        repeat(30) {
            if (focused) return@LaunchedEffect
            runCatching { targetFocus.requestFocus() }
            kotlinx.coroutines.delay(70L)
        }
    }
    val ink = Color(0xFF0B0D12)
    val shape = RoundedCornerShape(50)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            // H16：行高收紧到 38dp（与 SeasonMenuOverlay 的 itemHeightDp 保持一致）
            .height(38.dp)
            .clip(shape)
            .background(if (focused) Color.White else Color.Transparent)
            .then(
                when {
                    focusRequester != null -> Modifier.focusRequester(focusRequester)
                    autoFocus -> Modifier.focusRequester(itemFocus)
                    else -> Modifier
                }
            )
            .onFocusChanged { if (it.isFocused) onFocused() }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp)
    ) {
        if (highlight) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = if (focused) ink else Color(0xFF8E95A3),
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
        } else {
            // 无勾的行保留同宽占位，文字左边缘与当前季对齐
            Spacer(Modifier.width(24.dp))
        }
        Text(
            label,
            color = when {
                focused -> ink
                highlight -> Color(0xFF8E95A3)
                else -> Color.White.copy(alpha = 0.94f)
            },
            fontWeight = if (focused) FontWeight.Bold else if (highlight) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 14.sp,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        if (isSeasonWatched) {
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.Rounded.Check,
                contentDescription = "本季已看完",
                tint = if (focused) ink else Color.White.copy(alpha = 0.80f),
                modifier = Modifier.size(14.dp)
            )
        }
    }
}
