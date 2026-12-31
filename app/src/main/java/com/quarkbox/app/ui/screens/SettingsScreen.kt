package com.quarkbox.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.quarkbox.app.BuildConfig
import com.quarkbox.app.QuarkBoxApp
import com.quarkbox.app.data.AppConfig
import com.quarkbox.app.data.AppIcon
import com.quarkbox.app.data.AssrtSubtitleService
import com.quarkbox.app.data.OmdbService
import com.quarkbox.app.data.PlayerPrefs
import com.quarkbox.app.data.TmdbKeyStore
import com.quarkbox.app.data.UpdateService
import com.quarkbox.app.data.formatFileSize
import com.quarkbox.app.ui.library.LibraryColors
import com.quarkbox.app.ui.library.LibraryTheme
import com.quarkbox.app.ui.library.SourceBrandLogo
import com.quarkbox.app.ui.theme.AdaptiveLayout
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 设置页（tvOS 液态玻璃统一风格）：
 * - 背景采用 LibraryTheme 中性深黑渐变 + 纯静态微光（不借用 Hero 剧照）；
 * - 移除旧版顶部实色横条，内容自然承接悬浮液态玻璃导航栏与右上角时钟；
 * - 焦点保持全应用一致的纯白填充 + 深色文字，不使用放大/上浮焦点动效；
 * - 完整保留 5 大分类、全部 20 项设置与默认值，支持 BACK 与方向键逐级返回。
 */
private enum class SettingsCategory(val label: String, val icon: ImageVector) {
    PLAY("播放", Icons.Rounded.PlayArrow),
    SUBTITLE("字幕", Icons.Rounded.Subtitles),
    LIBRARY("媒体库", Icons.Rounded.Movie),
    PREFS("应用偏好", Icons.Rounded.Tune),
    ABOUT("关于", Icons.Rounded.Info)
}

private val FocusDarkInk = Color(0xFF12151C)
private val FocusDangerInk = Color(0xFF8C2D2D)

@Composable
fun SettingsScreen(
    config: AppConfig,
    prefs: PlayerPrefs,
    libraryCount: Int,
    quarkLoggedIn: Boolean,
    net115LoggedIn: Boolean,
    adaptive: AdaptiveLayout,
    onLoginClick: (String) -> Unit,
    onLogoutQuarkClick: () -> Unit,
    onLogout115Click: () -> Unit,
    onUpdateAutoMatch: (Boolean) -> Unit,
    onUpdateSmartIntentFilter: (Boolean) -> Unit,
    onUpdateAutoSync: (Boolean) -> Unit = {},
    onUpdateQuarkOriginalMode: (String) -> Unit,
    onUpdatePrefs: ((PlayerPrefs) -> PlayerPrefs) -> Unit,
    onSelectAppIcon: (AppIcon) -> Unit,
    onSyncNow: () -> Unit,
    onDeepReorganize: () -> Unit,
    onEnrichPosters: () -> Unit,
    onEnrichOmdbRatings: () -> Unit = {},
    onClearCovers: () -> Unit,
    onClearLibrary: () -> Unit,
    checkingUpdate: Boolean,
    onCheckUpdate: () -> Unit,
    updateCheckMessage: String = "",
    updateCheckFailed: Boolean = false,
    contentFocusRequester: FocusRequester? = null,
    onRequestNavFocus: () -> Unit = {}
) {
    val loggedIn = quarkLoggedIn || net115LoggedIn
    val tvCtx = LocalContext.current
    val isTv = remember(tvCtx) { com.quarkbox.app.ui.tv.isTvUi(tvCtx) }

    var selectedCat by rememberSaveable { mutableStateOf(SettingsCategory.PLAY) }
    var focusInContent by remember { mutableStateOf(false) }
    val contentScroll = rememberScrollState()
    val contentFirstFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(selectedCat) { runCatching { contentScroll.scrollTo(0) } }

    fun focusRailSelected() {
        if (contentFocusRequester != null) {
            scope.launch {
                repeat(6) {
                    if (runCatching { contentFocusRequester.requestFocus() }.isSuccess) return@launch
                    delay(50)
                }
            }
        }
    }

    fun focusContentFirst() {
        scope.launch {
            repeat(8) {
                if (runCatching { contentFirstFocus.requestFocus() }.isSuccess) {
                    focusInContent = true
                    return@launch
                }
                delay(50)
            }
        }
    }

    BackHandler(enabled = focusInContent) {
        focusInContent = false
        focusRailSelected()
    }

    LibraryTheme {
        val metrics = LibraryTheme.metrics
        val hPad = metrics.safeMarginH

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LibraryColors.BgGradient)
        ) {
            // 纯静态中性微光（不借用 Hero 剧照、不解码任何图片资源）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.055f),
                                Color.White.copy(alpha = 0.018f),
                                Color.Transparent
                            ),
                            center = Offset(320f, 0f),
                            radius = 960f
                        )
                    )
            )

            // 主内容区：顶部留足空间（悬浮导航胶囊约 66-72dp），确保左右栏标题及「应用图标」分组不被导航遮挡
            val topClearance = maxOf(metrics.topNavClearance + 32.dp, 88.dp)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = hPad,
                        end = hPad,
                        top = topClearance,
                        bottom = 24.dp
                    )
            ) {
                // ---------------- 左侧分类导航 ----------------
                Column(
                    modifier = Modifier
                        .width(196.dp)
                        .fillMaxHeight()
                ) {
                    Text(
                        text = "设置",
                        color = LibraryColors.TextPrimary,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 6.dp, bottom = 14.dp)
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(metrics.cardRadius))
                            .background(LibraryColors.Surface)
                            .border(1.dp, LibraryColors.Hairline, RoundedCornerShape(metrics.cardRadius))
                            .padding(8.dp)
                    ) {
                        SettingsCategory.entries.forEachIndexed { idx, cat ->
                            val selected = cat == selectedCat
                            SettingsRailItem(
                                label = cat.label,
                                icon = cat.icon,
                                selected = selected,
                                isFirst = idx == 0,
                                modifier = Modifier.then(
                                    if (selected && contentFocusRequester != null) {
                                        Modifier.focusRequester(contentFocusRequester)
                                    } else {
                                        Modifier
                                    }
                                ),
                                onFocused = {
                                    focusInContent = false
                                    if (cat != selectedCat) selectedCat = cat
                                },
                                onOpenContent = { focusContentFirst() },
                                onUpFromFirst = onRequestNavFocus
                            )
                        }
                    }
                }

                Spacer(Modifier.width(24.dp))

                // ---------------- 右侧分组列表 ----------------
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .onFocusChanged { focusInContent = it.hasFocus }
                ) {
                    // 固定分类标题与左侧「设置」齐平，下方分组卡片独立滚动，避免「应用图标」标题滚入顶部被裁剪遮挡
                    Text(
                        text = selectedCat.label,
                        color = LibraryColors.TextPrimary,
                        style = metrics.sectionTitleStyle,
                        modifier = Modifier.padding(start = 4.dp, bottom = 14.dp)
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clipToBounds()
                            .verticalScroll(contentScroll)
                            .padding(top = 2.dp, end = 4.dp, bottom = 24.dp)
                    ) {

                        when (selectedCat) {
                            SettingsCategory.PLAY -> SettingsPlayCategory(
                                config = config,
                                prefs = prefs,
                                onUpdatePrefs = onUpdatePrefs,
                                onUpdateQuarkOriginalMode = onUpdateQuarkOriginalMode,
                                firstFocus = contentFirstFocus
                            )
                            SettingsCategory.SUBTITLE -> SettingsSubtitleCategory(
                                prefs = prefs,
                                onUpdatePrefs = onUpdatePrefs,
                                firstFocus = contentFirstFocus
                            )
                            SettingsCategory.LIBRARY -> SettingsLibraryCategory(
                                config = config,
                                hideWatched = prefs.hideWatched,
                                onUpdateHideWatched = { enabled ->
                                    onUpdatePrefs { it.copy(hideWatched = enabled) }
                                },
                                libraryCount = libraryCount,
                                quarkLoggedIn = quarkLoggedIn,
                                net115LoggedIn = net115LoggedIn,
                                loggedIn = loggedIn,
                                isTv = isTv,
                                onLoginClick = onLoginClick,
                                onLogoutQuarkClick = onLogoutQuarkClick,
                                onLogout115Click = onLogout115Click,
                                onUpdateAutoMatch = onUpdateAutoMatch,
                                onUpdateSmartIntentFilter = onUpdateSmartIntentFilter,
                                onUpdateAutoSync = onUpdateAutoSync,
                                onSyncNow = onSyncNow,
                                onDeepReorganize = onDeepReorganize,
                                onEnrichPosters = onEnrichPosters,
                                onEnrichOmdbRatings = onEnrichOmdbRatings,
                                onClearCovers = onClearCovers,
                                onClearLibrary = onClearLibrary,
                                firstFocus = contentFirstFocus
                            )
                            SettingsCategory.PREFS -> SettingsPrefsCategory(
                                prefs = prefs,
                                isTv = isTv,
                                onUpdatePrefs = onUpdatePrefs,
                                onSelectAppIcon = onSelectAppIcon,
                                firstFocus = contentFirstFocus
                            )
                            SettingsCategory.ABOUT -> SettingsAboutCategory(
                                libraryCount = libraryCount,
                                checkingUpdate = checkingUpdate,
                                updateCheckMessage = updateCheckMessage,
                                updateCheckFailed = updateCheckFailed,
                                onCheckUpdate = onCheckUpdate,
                                firstFocus = contentFirstFocus
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 左侧分类项：聚焦 = 纯白底深色字（无缩放）；选中未聚焦 = 12% 白底 + 左侧小白条 */
@Composable
private fun SettingsRailItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    isFirst: Boolean,
    onFocused: () -> Unit,
    onOpenContent: () -> Unit,
    onUpFromFirst: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(shape)
            .background(
                when {
                    focused -> Color.White
                    selected -> Color.White.copy(alpha = 0.12f)
                    else -> Color.Transparent
                }
            )
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusable(interactionSource = interaction)
            .onKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (ev.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.DirectionRight -> {
                        onOpenContent()
                        true
                    }
                    Key.DirectionUp -> {
                        if (isFirst) {
                            onUpFromFirst()
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
            .clickable(interactionSource = interaction, indication = null) {
                onFocused()
                onOpenContent()
            }
            .padding(horizontal = 12.dp)
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(
                    when {
                        focused -> FocusDarkInk.copy(alpha = 0.55f)
                        selected -> Color.White
                        else -> Color.Transparent
                    }
                )
        )
        Spacer(Modifier.width(9.dp))
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = when {
                focused -> FocusDarkInk
                selected -> LibraryColors.TextPrimary
                else -> LibraryColors.TextSecondary
            },
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            color = when {
                focused -> FocusDarkInk
                selected -> LibraryColors.TextPrimary
                else -> LibraryColors.TextSecondary
            },
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/* ---------------- 播放 ---------------- */

@Composable
private fun SettingsPlayCategory(
    config: AppConfig,
    prefs: PlayerPrefs,
    onUpdatePrefs: ((PlayerPrefs) -> PlayerPrefs) -> Unit,
    onUpdateQuarkOriginalMode: (String) -> Unit,
    firstFocus: FocusRequester
) {
    SettingsGroupSection(title = "画质与播放源") {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = "夸克原画直连策略",
                color = LibraryColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "独立于下方「默认首选画质」：优先原画可保留内嵌字幕与多音轨，不可用时可见降级；仅原画直连失败则报错停留不降级",
                color = LibraryColors.TextSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(10.dp))
            val curMode = com.quarkbox.app.data.QuarkOriginalMode.normalize(config.quarkOriginalMode)
            val modeOptions = listOf(
                com.quarkbox.app.data.QuarkOriginalMode.PREFER to "优先原画（失败可见降级）",
                com.quarkbox.app.data.QuarkOriginalMode.ONLY to "仅原画直连（不降级）",
                com.quarkbox.app.data.QuarkOriginalMode.OFF to "关闭（按首选画质）"
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(modeOptions.size) { idx ->
                    val (modeKey, modeLabel) = modeOptions[idx]
                    SettingsGlassChoicePill(
                        label = modeLabel,
                        selected = curMode == modeKey,
                        onClick = { onUpdateQuarkOriginalMode(modeKey) },
                        modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier
                    )
                }
            }
        }
        SettingsHairlineDivider()
        val proxyCtx = LocalContext.current
        val origEnabled = com.quarkbox.app.data.QuarkOriginalMode.normalize(config.quarkOriginalMode) !=
            com.quarkbox.app.data.QuarkOriginalMode.OFF
        SettingsGlassToggleRow(
            title = "原画分段加速",
            subtitle = if (origEnabled) {
                "多连接拉取夸克原画，关闭后走单连接直连（排查用）"
            } else {
                "原画策略关闭时不生效"
            },
            checked = prefs.quarkProxyEnabled,
            enabled = origEnabled,
            onCheckedChange = { next ->
                onUpdatePrefs { it.copy(quarkProxyEnabled = next) }
                android.widget.Toast.makeText(
                    proxyCtx,
                    "下次播放生效",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        )
        SettingsHairlineDivider()
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = "默认首选画质（转码兜底 / 关闭原画策略时生效）",
                color = LibraryColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(10.dp))
            val resOptions = listOf(
                "auto" to "自动最高",
                "4k" to "4K",
                "2k" to "2K",
                "super" to "超清",
                "high" to "高清",
                "original" to "原画直链"
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(resOptions.size) { idx ->
                    val (key, label) = resOptions[idx]
                    val sel = prefs.preferredResolution.equals(key, ignoreCase = true)
                    SettingsGlassChoicePill(
                        label = label,
                        selected = sel,
                        onClick = { onUpdatePrefs { it.copy(preferredResolution = key) } }
                    )
                }
            }
        }
    }

    Spacer(Modifier.height(18.dp))

    SettingsGroupSection(title = "缓冲与磁盘预缓存") {
        val bufCtx = LocalContext.current
        val bufScope = rememberCoroutineScope()
        val curTierId = com.quarkbox.app.player.BufferTier.normalizeId(prefs.bufferTier)
        val resolvedPlan = remember(curTierId) {
            com.quarkbox.app.player.PlayerBufferConfig.resolvePlanForCacheDir(
                requestedTierId = curTierId,
                cacheDir = bufCtx.cacheDir
            )
        }
        var precacheBytes by remember { mutableLongStateOf(com.quarkbox.app.data.LocalStreamProxy.currentDiskCacheUsageBytes()) }
        var clearingPrecache by remember { mutableStateOf(false) }

        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = "播放缓冲档位",
                color = LibraryColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "磁盘预缓存仅覆盖夸克原画与 115 原画（Emby / WebDAV / SMB 保持直连）；起播 500ms / 恢复 3s / 回退 15s 不变；暂停时自动预载到窗口满即停",
                color = LibraryColors.TextSecondary,
                fontSize = 12.sp
            )
            if (!resolvedPlan.downgradeNotice.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "当前自动降档提示：${resolvedPlan.downgradeNotice}",
                    color = Color(0xFFFFC857),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            } else {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "当前生效：${resolvedPlan.formatSummaryLabel()}",
                    color = LibraryColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(10.dp))
            val tierOptions = listOf(
                com.quarkbox.app.player.BufferTier.STANDARD to "标准（128MB）",
                com.quarkbox.app.player.BufferTier.ENHANCED to "增强（256MB · 默认）",
                com.quarkbox.app.player.BufferTier.LARGE to "大缓冲（+1GB 磁盘）",
                com.quarkbox.app.player.BufferTier.EXTREME to "极致（+2GB 磁盘）"
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tierOptions.size) { idx ->
                    val (tier, label) = tierOptions[idx]
                    SettingsGlassChoicePill(
                        label = label,
                        selected = curTierId == tier.id,
                        onClick = {
                            val planCheck = com.quarkbox.app.player.PlayerBufferConfig.resolvePlanForCacheDir(
                                requestedTierId = tier.id,
                                cacheDir = bufCtx.cacheDir
                            )
                            onUpdatePrefs { it.copy(bufferTier = tier.id) }
                            val toastText = planCheck.downgradeNotice
                                ?: "已切换为「${tier.label}（${tier.shortSummary}）」，下次播放生效"
                            android.widget.Toast.makeText(
                                bufCtx,
                                toastText,
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            }
        }
        SettingsHairlineDivider()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "磁盘预缓存占用",
                    color = LibraryColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(2.dp))
                val usageText = if (precacheBytes <= 0L) "0 MB" else com.quarkbox.app.player.PlayerBufferConfig.formatSizeGb(precacheBytes)
                Text(
                    text = "当前占用：$usageText · 退出、播完、切集及下次启动均会自动清理",
                    color = LibraryColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.width(12.dp))
            SettingsActionPill(
                label = if (clearingPrecache) "清理中…" else "清除预缓存（${if (precacheBytes <= 0L) "0 MB" else com.quarkbox.app.player.PlayerBufferConfig.formatSizeGb(precacheBytes)}）",
                enabled = !clearingPrecache,
                onClick = {
                    clearingPrecache = true
                    bufScope.launch {
                        val freed = withContext(kotlinx.coroutines.Dispatchers.IO) {
                            com.quarkbox.app.data.LocalStreamProxy.clearAllDiskCache()
                        }
                        precacheBytes = com.quarkbox.app.data.LocalStreamProxy.currentDiskCacheUsageBytes()
                        clearingPrecache = false
                        val freedTxt = if (freed <= 0L) "0 MB" else com.quarkbox.app.player.PlayerBufferConfig.formatSizeGb(freed)
                        android.widget.Toast.makeText(
                            bufCtx,
                            "已清除预缓存（释放 $freedTxt）",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            )
        }
    }

    Spacer(Modifier.height(18.dp))

    SettingsGroupSection(title = "音频输出") {
        val audioCtx = LocalContext.current
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = "HDMI 音频源码直通",
                color = LibraryColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "自动模式仅放行系统音频 HAL 实测支持的编码（AC-3 / E-AC-3 / E-AC-3 JOC / DTS / DTS-HD / TrueHD）；兼容模式强制尝试 E-AC-3 直通，不支持或失败自动回退 PCM；非 1.0× 倍速时自动切回 PCM",
                color = LibraryColors.TextSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(10.dp))
            val curPassthrough = PlayerPrefs.normalizeAudioPassthroughMode(prefs.audioPassthroughMode)
            val passthroughOptions = listOf(
                PlayerPrefs.AUDIO_PASSTHROUGH_AUTO to "自动直通（默认）",
                PlayerPrefs.AUDIO_PASSTHROUGH_FORCE_EAC3 to "兼容强制尝试直通（E-AC-3）",
                PlayerPrefs.AUDIO_PASSTHROUGH_OFF to "关闭（PCM 解码）"
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(passthroughOptions.size) { idx ->
                    val (modeKey, modeLabel) = passthroughOptions[idx]
                    SettingsGlassChoicePill(
                        label = modeLabel,
                        selected = curPassthrough == modeKey,
                        onClick = {
                            if (curPassthrough != modeKey) {
                                onUpdatePrefs { it.copy(audioPassthroughMode = modeKey) }
                                android.widget.Toast.makeText(
                                    audioCtx,
                                    "已切换为「$modeLabel」，下次播放生效",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    )
                }
            }
        }
    }
}

/* ---------------- 字幕 ---------------- */

@Composable
private fun SettingsSubtitleCategory(
    prefs: PlayerPrefs,
    onUpdatePrefs: ((PlayerPrefs) -> PlayerPrefs) -> Unit,
    firstFocus: FocusRequester
) {
    SettingsGroupSection(title = "字幕显示") {
        val curSize = PlayerPrefs.normalizeSubtitleSize(prefs.subtitleSizeSp)
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = "默认字幕字号（18–48 sp）",
                color = LibraryColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsGlassChoicePill(
                    label = "− 减小",
                    selected = false,
                    onClick = {
                        val next = PlayerPrefs.normalizeSubtitleSize(curSize - PlayerPrefs.SUBTITLE_SIZE_STEP_SP)
                        onUpdatePrefs { it.copy(subtitleSizeSp = next) }
                    },
                    modifier = Modifier.focusRequester(firstFocus)
                )
                SettingsGlassChoicePill(
                    label = "${curSize.toInt()} sp（重置）",
                    selected = true,
                    onClick = { onUpdatePrefs { it.copy(subtitleSizeSp = PlayerPrefs.DEFAULT_SUBTITLE_SIZE_SP) } }
                )
                SettingsGlassChoicePill(
                    label = "+ 增大",
                    selected = false,
                    onClick = {
                        val next = PlayerPrefs.normalizeSubtitleSize(curSize + PlayerPrefs.SUBTITLE_SIZE_STEP_SP)
                        onUpdatePrefs { it.copy(subtitleSizeSp = next) }
                    }
                )
            }
        }
        SettingsHairlineDivider()
        val colorChoices = listOf(
            PlayerPrefs.SUBTITLE_COLOR_ORIGINAL to "跟随原色",
            "white" to "纯白",
            "yellow" to "暖黄",
            "cyan" to "浅青",
            "gray" to "柔灰"
        )
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = "默认字幕颜色（单语字幕）",
                color = LibraryColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(colorChoices.size) { idx ->
                    val (id, label) = colorChoices[idx]
                    SettingsGlassChoicePill(
                        label = label,
                        selected = PlayerPrefs.normalizeSubtitleColor(prefs.subtitleColor) == id,
                        onClick = { onUpdatePrefs { it.copy(subtitleColor = id) } }
                    )
                }
            }
        }
        SettingsHairlineDivider()
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = "默认字幕字体",
                color = LibraryColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(10.dp))
            val fontChoices = listOf("sans" to "标准", "bold" to "粗黑", "serif" to "宋体", "mono" to "等宽")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fontChoices.forEach { (id, label) ->
                    SettingsGlassChoicePill(
                        label = label,
                        selected = PlayerPrefs.normalizeSubtitleFont(prefs.subtitleFont) == id,
                        onClick = { onUpdatePrefs { it.copy(subtitleFont = id) } }
                    )
                }
            }
        }
    }

    Spacer(Modifier.height(18.dp))

    SettingsGroupSection(title = "双语字幕") {
        SettingsGlassToggleRow(
            title = "英中字幕（英文在上 1.0× · 中文在下 0.75×）",
            subtitle = "关闭时保持原行序与原上下行大小比例并等比缩放；颜色始终与本开关独立",
            checked = prefs.bilingualEnZh,
            onCheckedChange = { enabled -> onUpdatePrefs { it.copy(bilingualEnZh = enabled) } }
        )
        SettingsHairlineDivider()
        val biColorChoices = listOf(
            PlayerPrefs.SUBTITLE_COLOR_ORIGINAL to "跟随原色",
            "white" to "纯白",
            "yellow" to "暖黄",
            "cyan" to "浅青",
            "gray" to "柔灰"
        )
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = "中文颜色",
                color = LibraryColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(biColorChoices.size) { idx ->
                    val (id, label) = biColorChoices[idx]
                    SettingsGlassChoicePill(
                        label = label,
                        selected = PlayerPrefs.normalizeSubtitleColor(prefs.bilingualZhColor) == id,
                        onClick = { onUpdatePrefs { it.copy(bilingualZhColor = id) } }
                    )
                }
            }
        }
        SettingsHairlineDivider()
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = "英文颜色",
                color = LibraryColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(biColorChoices.size) { idx ->
                    val (id, label) = biColorChoices[idx]
                    SettingsGlassChoicePill(
                        label = label,
                        selected = PlayerPrefs.normalizeSubtitleColor(prefs.bilingualEnColor) == id,
                        onClick = { onUpdatePrefs { it.copy(bilingualEnColor = id) } }
                    )
                }
            }
        }
    }

    Spacer(Modifier.height(18.dp))

    SettingsGroupSection(title = "字幕服务") {
        val ctx = LocalContext.current
        var tokenVersion by remember { mutableIntStateOf(0) }
        val tokenMask = remember(tokenVersion) { AssrtSubtitleService.maskToken(ctx) }
        var showTokenDialog by remember { mutableStateOf(false) }
        SecretSettingRow(
            title = "射手网自动匹配字幕",
            statusText = if (tokenMask != null) {
                "已设置 Token（$tokenMask）· 进入播放后自动匹配中文字幕；已有内封中字时不自动替换"
            } else {
                "未设置 Token · 设置后进入播放自动匹配射手网中文字幕"
            },
            hasValue = tokenMask != null,
            footnote = "字幕服务由 assrt.net 提供 · Token 经 Android Keystore 加密存储，仅本机可见",
            setLabel = if (tokenMask != null) "更换" else "设置 Token",
            onSet = { showTokenDialog = true },
            onClear = {
                AssrtSubtitleService.clearToken(ctx)
                tokenVersion++
            }
        )
        if (showTokenDialog) {
            SecretInputDialog(
                title = "设置射手网 Token",
                fieldLabel = "Token（assrt.net 个人中心获取）",
                note = "Token 经 Android Keystore 加密存储于本机，绝不硬编码、绝不提交、日志不打印",
                validate = { t -> if (t.length < 16) "Token 长度不对，请到 assrt.net 个人中心复制完整 Token" else null },
                onSave = { AssrtSubtitleService.saveToken(ctx, it) },
                onDismiss = { showTokenDialog = false },
                onSaved = { tokenVersion++ }
            )
        }
    }
}

/* ---------------- 媒体库 ---------------- */

@Composable
private fun SettingsLibraryCategory(
    config: AppConfig,
    hideWatched: Boolean,
    onUpdateHideWatched: (Boolean) -> Unit,
    libraryCount: Int,
    quarkLoggedIn: Boolean,
    net115LoggedIn: Boolean,
    loggedIn: Boolean,
    isTv: Boolean,
    onLoginClick: (String) -> Unit,
    onLogoutQuarkClick: () -> Unit,
    onLogout115Click: () -> Unit,
    onUpdateAutoMatch: (Boolean) -> Unit,
    onUpdateSmartIntentFilter: (Boolean) -> Unit,
    onUpdateAutoSync: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onDeepReorganize: () -> Unit,
    onEnrichPosters: () -> Unit,
    onEnrichOmdbRatings: () -> Unit = {},
    onClearCovers: () -> Unit,
    onClearLibrary: () -> Unit,
    firstFocus: FocusRequester
) {
    SettingsGroupSection(title = "云盘账号") {
        // 夸克网盘账号
        SettingsAccountRow(
            provider = "quark",
            title = if (quarkLoggedIn) (config.user?.nickname ?: "夸克用户") else "夸克网盘账号 · 未登录",
            subtitle = if (quarkLoggedIn) {
                val member = config.member
                if (member != null && member.totalCapacity > 0L) {
                    "已用 ${formatFileSize(member.useCapacity)} / 共 ${formatFileSize(member.totalCapacity)}"
                } else {
                    "已连接夸克网盘"
                }
            } else {
                if (isTv) "支持扫码登录与 Cookie 导入" else "支持网页一键登录、平板扫码登录与 Cookie 导入"
            },
            avatarUrl = if (quarkLoggedIn) config.user?.avatar.orEmpty() else "",
            actionLabel = if (quarkLoggedIn) "退出" else "登录夸克",
            actionDanger = quarkLoggedIn,
            actionIcon = if (quarkLoggedIn) Icons.AutoMirrored.Rounded.Logout else null,
            onAction = if (quarkLoggedIn) onLogoutQuarkClick else { { onLoginClick("quark") } },
            focusRequester = firstFocus
        )

        SettingsHairlineDivider()

        // 115 网盘账号（双云盘共存）
        SettingsAccountRow(
            provider = "115",
            title = if (net115LoggedIn) (config.user115?.nickname ?: "115 用户") else "115 网盘账号（双云盘共存）",
            subtitle = if (net115LoggedIn) {
                val m115 = config.member115
                if (m115 != null && m115.totalCapacity > 0L) {
                    "已用 ${formatFileSize(m115.useCapacity)} / 共 ${formatFileSize(m115.totalCapacity)}"
                } else {
                    "已连接 115 网盘 · 支持原画直链与在线转码流"
                }
            } else {
                "支持 115 App 扫码、网页登录与 Cookie 导入，可与夸克同库共存"
            },
            avatarUrl = if (net115LoggedIn) config.user115?.avatar.orEmpty() else "",
            actionLabel = if (net115LoggedIn) "断开" else "连接 115",
            actionDanger = net115LoggedIn,
            actionIcon = if (net115LoggedIn) Icons.AutoMirrored.Rounded.Logout else null,
            onAction = if (net115LoggedIn) onLogout115Click else { { onLoginClick("115") } }
        )
    }

    Spacer(Modifier.height(18.dp))

    SettingsGroupSection(title = "影视库与高清海报匹配") {
        val rootsDesc = if (config.scanRoots.isEmpty()) {
            "全部已登录资源库文件（可在「资源库」页勾选专属文件夹）"
        } else {
            config.scanRoots.joinToString("、") {
                (if (it.provider == "115") "[115]" else "[夸克]") + it.name
            }
        }
        Text(
            text = "同步目录：$rootsDesc",
            color = LibraryColors.TextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )
        SettingsHairlineDivider()
        SettingsGlassToggleRow(
            title = "自动同步资源库",
            subtitle = "打开应用或运行期间自动增量刷新片库（可在资源库首页查看状态）",
            checked = config.autoSync,
            onCheckedChange = onUpdateAutoSync
        )
        SettingsHairlineDivider()
        SettingsGlassToggleRow(
            title = "智能影视意图识别与杂项过滤",
            subtitle = "自动过滤花絮/预告/录屏/课程/蓝光碎片，严控置信度杜绝乱匹配陌生电影",
            checked = config.smartIntentFilter,
            onCheckedChange = onUpdateSmartIntentFilter
        )
        SettingsHairlineDivider()
        SettingsGlassToggleRow(
            title = "同步时自动匹配五源高清海报",
            subtitle = "豆瓣 / TMDB / iTunes / Bangumi / TVmaze 五源协同（后三者免 Key），含简介与高清竖版封面",
            checked = config.autoMatch,
            onCheckedChange = onUpdateAutoMatch
        )
        SettingsHairlineDivider()
        SettingsGlassToggleRow(
            title = "分类海报墙隐藏已看影片",
            subtitle = "开启后，电影 / 剧集 / 动漫及 Emby 分区海报墙仅显示未看作品（搜索仍可找到已看影片）",
            checked = hideWatched,
            onCheckedChange = onUpdateHideWatched
        )
        SettingsHairlineDivider()
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsActionPill(
                    label = "同步片库",
                    onClick = onSyncNow,
                    enabled = loggedIn,
                    emphasized = true,
                    icon = Icons.Rounded.Sync
                )
                SettingsActionPill(
                    label = "补全缺失海报",
                    onClick = onEnrichPosters,
                    enabled = libraryCount > 0,
                    icon = Icons.Rounded.AutoAwesome
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsActionPill(
                    label = "深度智能重整片库",
                    onClick = onDeepReorganize,
                    enabled = loggedIn
                )
                SettingsActionPill(
                    label = "清理海报缓存",
                    onClick = onClearCovers
                )
                SettingsActionPill(
                    label = "清空本地片库 ($libraryCount)",
                    onClick = onClearLibrary,
                    danger = true
                )
            }
        }
    }

    Spacer(Modifier.height(18.dp))

    SettingsGroupSection(title = "元数据刮削（TMDB）") {
        val ctx = LocalContext.current
        var tmdbKeyVersion by remember { mutableIntStateOf(0) }
        val tmdbKeyMask = remember(tmdbKeyVersion) { TmdbKeyStore.maskKey(ctx) }
        var showTmdbKeyDialog by remember { mutableStateOf(false) }
        val tmdbScope = rememberCoroutineScope()
        var tmdbTesting by remember { mutableStateOf(false) }
        var tmdbTestMsg by remember { mutableStateOf("") }
        var tmdbTestOk by remember { mutableStateOf<Boolean?>(null) }

        SecretSettingRow(
            title = "TMDB API Key",
            statusText = if (tmdbKeyMask != null) {
                "已设置 Key（$tmdbKeyMask）· 自动获取 TMDB 高清海报、横版背景、艺术字、评分与演职员"
            } else {
                "未设置 Key · 自动跳过 TMDB，降级使用豆瓣 / 猫眼 / WMDB 刮削"
            },
            hasValue = tmdbKeyMask != null,
            footnote = "免费申请地址：${TmdbKeyStore.APPLY_URL_HINT}（注册后申请 API Key v3）· Key 经 Android Keystore 加密存本机，不上传不入库",
            setLabel = if (tmdbKeyMask != null) "更换" else "设置 Key",
            onSet = { showTmdbKeyDialog = true },
            onClear = {
                TmdbKeyStore.clearKey(ctx)
                tmdbTestMsg = ""
                tmdbTestOk = null
                tmdbKeyVersion++
            }
        )

        if (tmdbKeyMask != null) {
            SettingsHairlineDivider()
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsActionPill(
                        label = if (tmdbTesting) "测试中…" else "测试连接",
                        onClick = {
                            if (tmdbTesting) return@SettingsActionPill
                            val key = TmdbKeyStore.getKey(ctx).orEmpty()
                            tmdbTesting = true
                            tmdbTestMsg = "正在测试 TMDB 连通性…"
                            tmdbTestOk = null
                            tmdbScope.launch {
                                val res = TmdbKeyStore.testApiKey(key)
                                tmdbTesting = false
                                res.onSuccess {
                                    tmdbTestOk = true
                                    tmdbTestMsg = it
                                }.onFailure { e ->
                                    tmdbTestOk = false
                                    tmdbTestMsg = e.message?.takeIf { m -> m.isNotBlank() } ?: "连接失败，请检查网络或代理"
                                }
                            }
                        },
                        enabled = !tmdbTesting
                    )
                }
                if (tmdbTestMsg.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = tmdbTestMsg,
                        color = when (tmdbTestOk) {
                            true -> LibraryColors.Success
                            false -> LibraryColors.Danger
                            null -> LibraryColors.TextSecondary
                        },
                        fontSize = 12.sp
                    )
                }
            }
        }

        if (showTmdbKeyDialog) {
            SecretInputDialog(
                title = "设置 TMDB API Key",
                fieldLabel = "TMDB API Key（${TmdbKeyStore.APPLY_URL_HINT} 申请）",
                note = "免费申请地址：https://www.${TmdbKeyStore.APPLY_URL_HINT} · Key 经 Android Keystore 加密存储于本机，绝不硬编码、日志不打印",
                validate = { k ->
                    if (!TmdbKeyStore.isValidFormat(k)) {
                        "Key 格式不对，请复制 TMDB 个人设置页中的 API Key（v3 auth）"
                    } else null
                },
                onSave = { TmdbKeyStore.saveKey(ctx, it) },
                onDismiss = { showTmdbKeyDialog = false },
                onSaved = {
                    tmdbTestMsg = ""
                    tmdbTestOk = null
                    tmdbKeyVersion++
                }
            )
        }
    }

    Spacer(Modifier.height(18.dp))

    SettingsGroupSection(title = "外部评分（OMDb）") {
        val ctx = LocalContext.current
        var omdbKeyVersion by remember { mutableIntStateOf(0) }
        val omdbKeyMask = remember(omdbKeyVersion) { OmdbService.maskKey(ctx) }
        var showOmdbKeyDialog by remember { mutableStateOf(false) }
        val omdbScope = rememberCoroutineScope()
        var omdbTesting by remember { mutableStateOf(false) }
        var omdbTestMsg by remember { mutableStateOf("") }
        var omdbTestOk by remember { mutableStateOf<Boolean?>(null) }

        SecretSettingRow(
            title = "OMDb API Key",
            statusText = if (omdbKeyMask != null) {
                "已设置 Key（$omdbKeyMask）· 详情页评分行显示 TMDB · IMDb · 烂番茄 · Metacritic"
            } else {
                "未设置 Key · 填写后详情页评分行显示 TMDB · IMDb · 烂番茄 · Metacritic"
            },
            hasValue = omdbKeyMask != null,
            footnote = "评分由 omdbapi.com 提供 · Key 经 Android Keystore 加密存储，仅本机可见 · 免费额度每天 1000 次，仅在缺评分时补查一次",
            setLabel = if (omdbKeyMask != null) "更换" else "设置 Key",
            onSet = { showOmdbKeyDialog = true },
            onClear = {
                OmdbService.clearKey(ctx)
                omdbTestMsg = ""
                omdbTestOk = null
                omdbKeyVersion++
            }
        )

        if (omdbKeyMask != null) {
            SettingsHairlineDivider()
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsActionPill(
                        label = if (omdbTesting) "测试中…" else "测试连接",
                        onClick = {
                            if (omdbTesting) return@SettingsActionPill
                            val key = OmdbService.getKey(ctx).orEmpty()
                            omdbTesting = true
                            omdbTestMsg = "正在测试 OMDb 连通性…"
                            omdbTestOk = null
                            omdbScope.launch {
                                val res = OmdbService.testApiKey(key)
                                omdbTesting = false
                                res.onSuccess {
                                    omdbTestOk = true
                                    omdbTestMsg = it
                                }.onFailure { e ->
                                    omdbTestOk = false
                                    omdbTestMsg = e.message?.takeIf { m -> m.isNotBlank() } ?: "连接失败，请检查网络或代理"
                                }
                            }
                        },
                        enabled = !omdbTesting
                    )
                    SettingsActionPill(
                        label = "补齐缺失评分",
                        onClick = onEnrichOmdbRatings,
                        enabled = libraryCount > 0 && !omdbTesting
                    )
                }
                if (omdbTestMsg.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = omdbTestMsg,
                        color = when (omdbTestOk) {
                            true -> LibraryColors.Success
                            false -> LibraryColors.Danger
                            null -> LibraryColors.TextSecondary
                        },
                        fontSize = 12.sp
                    )
                }
            }
        }

        if (showOmdbKeyDialog) {
            SecretInputDialog(
                title = "设置 OMDb API Key",
                fieldLabel = "OMDb API Key（omdbapi.com 申请）",
                note = "Key 经 Android Keystore 加密存储于本机，绝不硬编码、绝不提交、日志不打印；免费额度每天 1000 次，仅在详情页缺评分时补查一次",
                validate = { k ->
                    if (k.length !in 8..64 || k.any { it.isWhitespace() }) {
                        "Key 格式不对，请复制 omdbapi.com 邮件中的完整 Key"
                    } else null
                },
                onSave = { OmdbService.saveKey(ctx, it) },
                onDismiss = { showOmdbKeyDialog = false },
                onSaved = {
                    QuarkBoxApp.instance.store.resetEmptyOmdbChecks()
                    omdbKeyVersion++
                }
            )
        }
    }
}

/* ---------------- 应用偏好 ---------------- */

@Composable
private fun AppIconTile(
    icon: AppIcon,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val label = stringResource(icon.labelRes)
    val desc = if (icon.darkRow) label else "$label（白底）"
    val plateShape = RoundedCornerShape(17.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(66.dp)
            .clip(plateShape)
            .background(if (focused) Color.White else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onSelect)
    ) {
        Box(modifier = Modifier.size(54.dp)) {
            Image(
                painter = painterResource(icon.iconRes),
                contentDescription = desc,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
            )
            if (selected) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(1.dp, Color.Black.copy(alpha = 0.16f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "当前选中",
                        tint = FocusDarkInk,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsPrefsCategory(
    prefs: PlayerPrefs,
    isTv: Boolean,
    onUpdatePrefs: ((PlayerPrefs) -> PlayerPrefs) -> Unit,
    onSelectAppIcon: (AppIcon) -> Unit,
    firstFocus: FocusRequester
) {
    val selectedIcon = AppIcon.fromId(prefs.appIcon)
    SettingsGroupSection(title = "应用图标") {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                AppIcon.darkRowIcons.forEachIndexed { index, icon ->
                    AppIconTile(
                        icon = icon,
                        selected = icon == selectedIcon,
                        onSelect = { onSelectAppIcon(icon) },
                        modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                AppIcon.whiteRowIcons.forEach { icon ->
                    AppIconTile(
                        icon = icon,
                        selected = icon == selectedIcon,
                        onSelect = { onSelectAppIcon(icon) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "选中即切换，无需重启应用；桌面磁贴稍后刷新。仅更换启动入口图标与 TV banner，不改变应用名称与包名。",
                color = LibraryColors.TextTertiary,
                fontSize = 11.5.sp
            )
        }
    }

    Spacer(Modifier.height(18.dp))

    SettingsGroupSection(title = "播放行为") {
        SettingsGlassToggleRow(
            title = "剧集自动连播下一集",
            subtitle = "单集播完后自动倒计时切换至下一集",
            checked = prefs.autoPlayNext,
            onCheckedChange = { v -> onUpdatePrefs { it.copy(autoPlayNext = v) } }
        )
        SettingsHairlineDivider()
        SettingsGlassToggleRow(
            title = "播放页进度条常显",
            subtitle = "控制栏隐藏时仍保留底部进度条（与播放页「更多」里的开关是同一项）",
            checked = prefs.playerProgressAlwaysOn,
            onCheckedChange = { v -> onUpdatePrefs { it.copy(playerProgressAlwaysOn = v) } }
        )
        if (!isTv) {
            SettingsHairlineDivider()
            SettingsGlassToggleRow(
                title = "手机进入播放页自动横屏",
                subtitle = "平板端默认随设备当前方向自由旋转，手机端自动切换影院横屏",
                checked = prefs.autoLandscapeOnPhone,
                onCheckedChange = { v -> onUpdatePrefs { it.copy(autoLandscapeOnPhone = v) } }
            )
        }
    }
}

/* ---------------- 关于 ---------------- */

@Composable
private fun SettingsAboutCategory(
    libraryCount: Int,
    checkingUpdate: Boolean,
    updateCheckMessage: String,
    updateCheckFailed: Boolean,
    onCheckUpdate: () -> Unit,
    firstFocus: FocusRequester
) {
    val currentVersionTag = remember { UpdateService.formatVersionTag() }

    SettingsGroupSection(title = "版本与更新") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Qplayer Android Native",
                    color = LibraryColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "当前版本 $currentVersionTag",
                    color = LibraryColors.TextPrimary.copy(alpha = 0.88f),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "仓库 ${UpdateService.REPO_URL}",
                    color = LibraryColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(14.dp))
            SettingsActionPill(
                label = if (checkingUpdate) "检查中…" else "检查更新",
                onClick = { if (!checkingUpdate) onCheckUpdate() },
                emphasized = true,
                icon = Icons.Rounded.SystemUpdate,
                modifier = Modifier.focusRequester(firstFocus)
            )
        }

        val status = if (checkingUpdate) "正在检查 GitHub 最新版本…" else updateCheckMessage
        if (status.isNotBlank()) {
            SettingsHairlineDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    text = status,
                    color = when {
                        checkingUpdate -> LibraryColors.TextSecondary
                        updateCheckFailed -> LibraryColors.Danger
                        else -> LibraryColors.TextPrimary.copy(alpha = 0.88f)
                    },
                    fontSize = 12.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    Spacer(Modifier.height(18.dp))

    SettingsGroupSection(title = "应用信息") {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            SettingsInfoRow("本地片库", "$libraryCount 部影视")
            SettingsInfoRow("分类引擎", "智能意图归类 v3")
            SettingsInfoRow("播放内核", "Jetpack Compose + Media3 硬解")
            SettingsInfoRow("运行要求", "免 Root · 仅本机存储")
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Qplayer Android Native $currentVersionTag · 智能意图归类 v3 + Jetpack Compose + Media3 硬解 · 免 Root",
                color = LibraryColors.TextTertiary,
                fontSize = 11.5.sp
            )
        }
    }
}

/* ---------------- 共用玻璃组件（无放大/无上浮焦点，纯白高亮） ---------------- */

@Composable
private fun SettingsGroupSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val metrics = LibraryTheme.metrics
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            color = LibraryColors.TextSecondary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(metrics.cardRadius))
                .background(LibraryColors.Surface)
                .border(1.dp, LibraryColors.Hairline, RoundedCornerShape(metrics.cardRadius))
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsHairlineDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(LibraryColors.Hairline)
    )
}

@Composable
private fun SettingsAccountRow(
    provider: String,
    title: String,
    subtitle: String,
    avatarUrl: String,
    actionLabel: String,
    actionDanger: Boolean,
    actionIcon: ImageVector?,
    onAction: () -> Unit,
    focusRequester: FocusRequester? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.06f))
                .border(1.dp, LibraryColors.Hairline, CircleShape)
        ) {
            if (avatarUrl.isNotBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                SourceBrandLogo(provider = provider, size = 26.dp)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = LibraryColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = LibraryColors.TextSecondary,
                fontSize = 12.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(12.dp))
        SettingsActionPill(
            label = actionLabel,
            onClick = onAction,
            danger = actionDanger,
            icon = actionIcon,
            modifier = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
        )
    }
}

@Composable
private fun SettingsInfoRow(label: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = LibraryColors.TextSecondary,
            fontSize = 13.5.sp,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            color = LibraryColors.TextPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SecretSettingRow(
    title: String,
    statusText: String,
    hasValue: Boolean,
    footnote: String,
    setLabel: String,
    onSet: () -> Unit,
    onClear: (() -> Unit)?
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = LibraryColors.TextPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = statusText,
                    color = LibraryColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.width(12.dp))
            SettingsActionPill(label = setLabel, onClick = onSet)
            if (hasValue && onClear != null) {
                Spacer(Modifier.width(8.dp))
                SettingsActionPill(label = "清除", onClick = onClear, danger = true)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = footnote,
            color = LibraryColors.TextTertiary,
            fontSize = 11.5.sp
        )
    }
}

@Composable
private fun SecretInputDialog(
    title: String,
    fieldLabel: String,
    note: String,
    validate: (String) -> String?,
    onSave: (String) -> Boolean,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val metrics = LibraryTheme.metrics
    var input by remember { mutableStateOf("") }
    var errorHint by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(metrics.menuRadius),
        containerColor = LibraryColors.SurfaceElevated,
        titleContentColor = LibraryColors.TextPrimary,
        textContentColor = LibraryColors.TextSecondary,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        errorHint = ""
                    },
                    singleLine = true,
                    label = { Text(fieldLabel) },
                    visualTransformation = if (reveal) VisualTransformation.None
                    else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(onClick = { reveal = !reveal }) {
                            Text(
                                text = if (reveal) "隐藏" else "显示",
                                color = LibraryColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.24f),
                        focusedTextColor = LibraryColors.TextPrimary,
                        unfocusedTextColor = LibraryColors.TextPrimary,
                        focusedLabelColor = Color.White.copy(alpha = 0.78f),
                        unfocusedLabelColor = LibraryColors.TextSecondary,
                        cursorColor = Color.White
                    )
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = note,
                    color = LibraryColors.TextTertiary,
                    fontSize = 11.5.sp
                )
                if (errorHint.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = errorHint,
                        color = LibraryColors.Danger,
                        fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {
            SettingsActionPill(
                label = "保存",
                emphasized = true,
                onClick = {
                    val v = input.trim()
                    val err = validate(v)
                    if (err != null) {
                        errorHint = err
                    } else if (onSave(v)) {
                        onSaved()
                        onDismiss()
                    } else {
                        errorHint = "保存失败，请重试"
                    }
                }
            )
        },
        dismissButton = {
            SettingsActionPill(label = "取消", onClick = onDismiss)
        }
    )
}

/**
 * 设置页自研选项胶囊（替代 Material3 FilterChip）：
 * - 聚焦 = 纯白底 + 深色字/勾（全应用统一焦点语义，无缩放/上浮）；
 * - 选中（未聚焦）= 18% 白底 + 勾 + 白字；
 * - 未选 = 6% 白底 + 极细描边 + 次文字色。
 */
@Composable
private fun SettingsGlassChoicePill(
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
        selected -> Color.White.copy(alpha = 0.18f)
        else -> Color.White.copy(alpha = 0.06f)
    }
    val fg = when {
        focused -> FocusDarkInk
        selected -> LibraryColors.TextPrimary
        else -> LibraryColors.TextSecondary
    }
    val borderColor = when {
        focused -> Color.Transparent
        selected -> Color.White.copy(alpha = 0.22f)
        else -> LibraryColors.Hairline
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

/**
 * 设置页操作胶囊按钮：聚焦 = 纯白底深色字（无缩放/上浮），禁用态降透明。
 */
@Composable
private fun SettingsActionPill(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    emphasized: Boolean = false,
    danger: Boolean = false,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    val bg = when {
        !enabled -> Color.White.copy(alpha = 0.04f)
        focused -> Color.White
        emphasized -> Color.White.copy(alpha = 0.20f)
        danger -> LibraryColors.Danger.copy(alpha = 0.12f)
        else -> Color.White.copy(alpha = 0.10f)
    }
    val fg = when {
        !enabled -> LibraryColors.TextTertiary
        focused -> if (danger) FocusDangerInk else FocusDarkInk
        danger -> LibraryColors.Danger
        else -> LibraryColors.TextPrimary
    }
    val borderColor = when {
        !enabled -> LibraryColors.Hairline
        focused -> Color.Transparent
        danger -> LibraryColors.Danger.copy(alpha = 0.35f)
        emphasized -> Color.White.copy(alpha = 0.28f)
        else -> LibraryColors.Hairline
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(36.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .then(
                if (enabled) {
                    Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 16.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (focused || emphasized) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

/**
 * 开关行：聚焦 = 纯白底深色字 + 反色开关（无缩放）；
 * 注意：绝不吞掉 Key.DirectionLeft，确保按左键可自然返回左侧分类栏。
 */
@Composable
private fun SettingsGlassToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val effectiveFocused = enabled && focused
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (effectiveFocused) Color.White else Color.Transparent)
            .then(
                if (enabled) {
                    Modifier
                        .onKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown &&
                                (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                            ) {
                                onCheckedChange(!checked)
                                true
                            } else {
                                false
                            }
                        }
                        .clickable(interactionSource = interaction, indication = null) {
                            onCheckedChange(!checked)
                        }
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = when {
                    !enabled -> LibraryColors.TextTertiary
                    effectiveFocused -> FocusDarkInk
                    else -> LibraryColors.TextPrimary
                },
                fontWeight = if (effectiveFocused) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 14.5.sp
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = when {
                    !enabled -> LibraryColors.TextTertiary.copy(alpha = 0.75f)
                    effectiveFocused -> FocusDarkInk.copy(alpha = 0.65f)
                    else -> LibraryColors.TextSecondary
                },
                fontSize = 12.sp
            )
        }
        Spacer(Modifier.width(12.dp))
        LiquidSwitch(
            checked = checked,
            onWhite = effectiveFocused,
            enabled = enabled
        )
    }
}

@Composable
private fun LiquidSwitch(checked: Boolean, onWhite: Boolean = false, enabled: Boolean = true) {
    val trackColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.08f)
            onWhite && checked -> FocusDarkInk
            onWhite -> Color(0xFFC9CED8)
            checked -> Color.White
            else -> Color.White.copy(alpha = 0.14f)
        },
        animationSpec = tween(durationMillis = 160),
        label = "switchTrack"
    )
    val knobColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.30f)
            onWhite -> Color.White
            checked -> Color(0xFF1C1C1E)
            else -> Color.White.copy(alpha = 0.68f)
        },
        animationSpec = tween(durationMillis = 160),
        label = "switchKnob"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.10f)
            onWhite -> Color.Transparent
            else -> Color.White.copy(alpha = 0.18f)
        },
        animationSpec = tween(durationMillis = 160),
        label = "switchBorder"
    )
    val knobStart by animateDpAsState(
        targetValue = if (checked) 24.dp else 4.dp,
        animationSpec = tween(durationMillis = 160),
        label = "switchKnobOffset"
    )
    Box(
        modifier = Modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(RoundedCornerShape(50))
            .background(trackColor)
            .border(1.dp, borderColor, RoundedCornerShape(50))
    ) {
        Box(
            modifier = Modifier
                .padding(start = knobStart)
                .align(Alignment.CenterStart)
                .size(20.dp)
                .clip(CircleShape)
                .background(knobColor)
        )
    }
}
