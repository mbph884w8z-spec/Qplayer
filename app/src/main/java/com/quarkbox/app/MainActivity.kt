package com.quarkbox.app

import android.os.Bundle
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.quarkbox.app.data.AppIcon
import com.quarkbox.app.data.AppIconManager
import com.quarkbox.app.data.AppUpdateInfo
import com.quarkbox.app.data.LOCAL_LIBRARY_SOURCE_ID
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.MediaItemUi
import com.quarkbox.app.data.MetadataService
import com.quarkbox.app.data.Source
import com.quarkbox.app.data.SourceRepository
import com.quarkbox.app.data.SourceType
import com.quarkbox.app.data.UpdateCheckResult
import com.quarkbox.app.data.UpdateDownloadException
import com.quarkbox.app.data.UpdateDownloadProgress
import com.quarkbox.app.data.UpdateService
import com.quarkbox.app.data.parseEmbyRecordId
import com.quarkbox.app.data.toReadOnlyDetailMediaItem
import com.quarkbox.app.player.PlayerActivity
import com.quarkbox.app.ui.components.GlassToast
import com.quarkbox.app.ui.components.GlassSurfaceDefaults
import com.quarkbox.app.ui.components.SourceCapsule
import com.quarkbox.app.ui.components.SourceCapsuleFocusLogic
import com.quarkbox.app.ui.components.SourceSwitcherMenuOverlay
import com.quarkbox.app.ui.screens.AppUpdateDialog
import com.quarkbox.app.ui.screens.CloudBrowserScreen
import com.quarkbox.app.ui.screens.CloudDriveTvScreen
import com.quarkbox.app.ui.screens.ResourceLibraryScreen
import com.quarkbox.app.ui.screens.ContinueWatchingScreen
import com.quarkbox.app.ui.screens.DetailFocusRestore
import com.quarkbox.app.ui.screens.EmbyHomeFeed
import com.quarkbox.app.ui.screens.EmbyViewPosterWallScreen
import com.quarkbox.app.ui.screens.HomeLibraryScreen
import com.quarkbox.app.ui.screens.MediaDetailScreen
import com.quarkbox.app.ui.screens.SearchScreen
import com.quarkbox.app.ui.screens.QuarkLoginDialog
import com.quarkbox.app.ui.screens.SettingsScreen
import com.quarkbox.app.ui.theme.AdaptiveLayout
import com.quarkbox.app.ui.theme.ObsidianColors
import com.quarkbox.app.ui.theme.QuarkBoxTheme
import com.quarkbox.app.ui.theme.computeAdaptiveLayout
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

internal enum class AppTab(val label: String, val icon: ImageVector) {
    LIBRARY("首页", Icons.Rounded.Home),
    CLOUD("资源库", Icons.Rounded.Cloud),
    SEARCH("搜索", Icons.Rounded.Search),
    SETTINGS("设置", Icons.Rounded.Settings)
}

class MainActivity : ComponentActivity() {
    private var debugScreenState by mutableStateOf<String?>(null)
    private var debugUpdateApiUrlState by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BuildConfig.DEBUG) {
            debugScreenState = intent?.getStringExtra("debug_screen")
            debugUpdateApiUrlState = intent?.getStringExtra("debug_update_api_url")
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            val dbg = if (BuildConfig.DEBUG) debugScreenState else null
            val dbgUpdateApi = if (BuildConfig.DEBUG) debugUpdateApiUrlState else null
            when (dbg) {
                "library_step1_logos" -> com.quarkbox.app.ui.library.LibraryStep1LogosShowcase()
                "library_step1_showcase" -> {
                    val sampleBackdrop = remember {
                        QuarkBoxApp.instance.libraryOrBackdropModel()
                    }
                    com.quarkbox.app.ui.library.LibraryStep1ComponentsShowcase(
                        backdropModel = sampleBackdrop,
                        initialOpenMenu = false
                    )
                }
                "library_step1_menu" -> {
                    val sampleBackdrop = remember {
                        QuarkBoxApp.instance.libraryOrBackdropModel()
                    }
                    com.quarkbox.app.ui.library.LibraryStep1ComponentsShowcase(
                        backdropModel = sampleBackdrop,
                        initialOpenMenu = true
                    )
                }
                "library_step2_empty" -> com.quarkbox.app.ui.screens.LibraryStep2EmptyShowcase()
                "home_source_capsule_showcase" -> HomeSourceCapsuleShowcase()
                "v75_detail_local" -> com.quarkbox.app.ui.screens.V75DetailShowcase(isEmby = false)
                "v75_detail_emby" -> com.quarkbox.app.ui.screens.V75DetailShowcase(isEmby = true)
                "v76_hero_unfocused" -> com.quarkbox.app.ui.screens.V76HeroArrowsShowcase(heroFocused = false)
                "v76_hero_focused" -> com.quarkbox.app.ui.screens.V76HeroArrowsShowcase(heroFocused = true)
                "v76_nav_focus_bar" -> com.quarkbox.app.ui.screens.V76NavBarShowcase(focusZone = "nav", brightScene = false)
                "v76_nav_focus_content" -> com.quarkbox.app.ui.screens.V76NavBarShowcase(focusZone = "content", brightScene = false)
                "v76_nav_bright_bg" -> com.quarkbox.app.ui.screens.V76NavBarShowcase(focusZone = "nav", brightScene = true)
                "v76_detail_season_menu" -> com.quarkbox.app.ui.screens.V76DetailSeasonMenuShowcase()
                "v76_player_osd_scrubber" -> com.quarkbox.app.ui.screens.V76PlayerOsdShowcase(withEmbyChapters = false)
                "v76_player_osd_chapters" -> com.quarkbox.app.ui.screens.V76PlayerOsdShowcase(withEmbyChapters = true)
                "v76_home_bright_poster" -> com.quarkbox.app.ui.screens.V76HomeBrightPosterShowcase()
                "v76_media_info_emby_4cards" -> com.quarkbox.app.ui.screens.V76MediaInfoCardsShowcase(isEmby = true)
                "v76_media_info_local_single" -> com.quarkbox.app.ui.screens.V76MediaInfoCardsShowcase(isEmby = false)
                "v76_detail_local_tv_dual" -> com.quarkbox.app.ui.screens.V76PlayButtonAndSecondaryRowShowcase(mode = "local_tv_dual")
                "v76_detail_local_movie_edit" -> com.quarkbox.app.ui.screens.V76PlayButtonAndSecondaryRowShowcase(mode = "local_movie_edit")
                "v76_detail_emby_tv_season" -> com.quarkbox.app.ui.screens.V76PlayButtonAndSecondaryRowShowcase(mode = "emby_tv_season")
                "v76_detail_play_focused" -> com.quarkbox.app.ui.screens.V76PlayButtonAndSecondaryRowShowcase(mode = "play_focused")
                "v75_login_dialog" -> com.quarkbox.app.ui.screens.V75LoginDialogShowcase()
                "v75_source_menu_short" -> com.quarkbox.app.ui.screens.V75SourceMenuShowcase(longNames = false)
                "v75_source_menu_long" -> com.quarkbox.app.ui.screens.V75SourceMenuShowcase(longNames = true)
                "v77_media_info_default" -> com.quarkbox.app.player.V77PlayerEvidenceShowcase(mode = "media_info_default")
                "v77_media_info_expanded" -> com.quarkbox.app.player.V77PlayerEvidenceShowcase(mode = "media_info_expanded")
                "v77_fallback_toast" -> com.quarkbox.app.player.V77PlayerEvidenceShowcase(mode = "fallback_toast")
                "watched_wall" -> com.quarkbox.app.ui.screens.WatchedPosterWallShowcase(initialHideWatched = false)
                "watched_wall_hidden" -> com.quarkbox.app.ui.screens.WatchedPosterWallShowcase(initialHideWatched = true)
                "watched_detail_replay" -> com.quarkbox.app.ui.screens.WatchedDetailReplayShowcase()
                "v75_player_demo" -> {
                    val demoUrl = remember { intent?.getStringExtra("debug_video_url").orEmpty() }
                    LaunchedEffect(demoUrl) {
                        if (demoUrl.isNotBlank()) {
                            startActivity(
                                PlayerActivity.createDirectIntent(
                                    context = this@MainActivity,
                                    fid = demoUrl,
                                    title = "沙丘2 · 霓虹星海",
                                    provider = "debug_http"
                                )
                            )
                        }
                    }
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black))
                }
                else -> QuarkBoxRootApp(debugUpdateApiUrl = dbgUpdateApi)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (BuildConfig.DEBUG) {
            if (intent.hasExtra("debug_screen")) {
                debugScreenState = intent.getStringExtra("debug_screen")
            }
            if (intent.hasExtra("debug_update_api_url")) {
                debugUpdateApiUrlState = intent.getStringExtra("debug_update_api_url")
            }
        }
    }
}

private fun QuarkBoxApp.libraryOrBackdropModel(): Any? {
    val first = store.library.firstOrNull {
        store.resolveBackdropModel(it) != null
    } ?: return null
    return store.resolveBackdropModel(first)
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun QuarkBoxRootApp(debugUpdateApiUrl: String? = null) {
    val app = QuarkBoxApp.instance
    val store = app.store
    val quark = app.quarkClient
    val net115 = app.netdisk115Client
    val metadata = app.metadataService
    val scanner = app.scanner
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val config by store.configFlow.collectAsState()
    val library by store.libraryFlow.collectAsState()
    val progressMap by store.progressFlow.collectAsState()
    val watchedState by store.watchedFlow.collectAsState()
    val prefs by store.prefsFlow.collectAsState()
    val scanState by scanner.stateFlow.collectAsState()
    val embyCatalogs by app.embyMediaRepository.catalogsFlow.collectAsState()
    val embyPlayedRevision by app.embyMediaRepository.playedRevisionFlow.collectAsState()

    val quarkLoggedIn = config.cookies.contains("__puus=") || config.cookies.contains("__pus=")
    val net115LoggedIn = config.cookies115.contains("UID=") &&
        (config.cookies115.contains("CID=") || config.cookies115.contains("SEID=") || config.cookies115.contains("KID="))
    val loggedIn = quarkLoggedIn || net115LoggedIn

    var currentTab by rememberSaveable { mutableStateOf(AppTab.LIBRARY) }
    var selectedDetailId by rememberSaveable { mutableStateOf<String?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    // 首页海报墙焦点索引：提升到此处用 rememberSaveable 保存，返回详情页后能恢复焦点海报
    var libraryFocusedIndex by rememberSaveable { mutableStateOf(0) }
    // G6：从首页海报进详情页时记录来源海报 id；返回后由首页把焦点送回这张海报，
    // 消费成功后回调清空。rememberSaveable 保证进程重建后仍能恢复。
    var restoreFocusItemId by rememberSaveable { mutableStateOf<String?>(null) }
    // G6：打开详情页时先暂存来源海报 id，关闭详情页时才真正下发 restoreFocusItemId——
    // 首页此时才会（重新）进入组合并启动恢复逻辑；太早下发会在 AnimatedContent
    // 淡出旧页面时被取消，或在首页尚未重新组合时被提前消费掉。
    var pendingRestoreItemId by rememberSaveable { mutableStateOf<String?>(null) }
    // 首页内容区焦点锚点：初始聚焦 Hero，导航栏向下键也 requestFocus 回 Hero
    val contentFocusRequester = remember { FocusRequester() }
    // 导航栏焦点锚点：内容区按 ↑ / 返回键显式回到「当前所在页签」
    val navFocusRequester = remember { FocusRequester() }
    val navTabFocusRequesters = remember { AppTab.entries.map { FocusRequester() } }
    // 设置页内容区焦点锚点：导航栏在设置页按「下」时直接落到首个可聚焦控件
    val settingsFocusRequester = remember { FocusRequester() }
    // H8 焦点审计：搜索页焦点锚点（搜索框），导航栏按「下」时显式落焦
    val searchFocusRequester = remember { FocusRequester() }

    // H26：资源库页（ResourceLibraryScreen）的「导航栏按 ↓」落焦动作由页面内部注册
    var rlNavDownAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    // H26：通过导航左右键切到资源库时不抢焦点（焦点留在导航胶囊），OK 点击进入时才自动落焦左栏
    var rlSuppressAutoLand by remember { mutableStateOf(false) }
    // 资源库全屏覆盖抽屉打开时隐藏顶部浮层导航栏，避免遮挡抽屉头部与动态提示
    var rlDrawerOpen by remember { mutableStateOf(false) }
    // 资源库分类海报墙（movie | tv | anime | null）及返回时需恢复焦点的分类卡片 key
    var rlCategoryWallKey by rememberSaveable { mutableStateOf<String?>(null) }
    var rlHomePendingRestoreCatKey by rememberSaveable { mutableStateOf<String?>(null) }
    // Round 3a：Emby 分区海报墙（recordId to viewId）
    var embyWallState by remember { mutableStateOf<Pair<String, String>?>(null) }
    // Round 3b：Emby 详情复用状态（绝不写入 library.json）
    var selectedEmbyDetail by remember { mutableStateOf<MediaItemUi?>(null) }
    var embyDetailSnapshot by remember { mutableStateOf<MediaItem?>(null) }
    var embyDetailCast by remember { mutableStateOf<List<MetadataService.CastMember>>(emptyList()) }
    var embyDetailEpisodes by remember { mutableStateOf<List<MetadataService.EpisodeInfo>>(emptyList()) }
    var pendingRestoreEmbyTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var restoreEmbyFocusTarget by rememberSaveable { mutableStateOf<String?>(null) }
    // 导航栏是否整体有焦点（焦点在任一导航项上为 true，否则 false）
    var isNavFocused by remember { mutableStateOf(false) }
    // Round 1c：左上角来源胶囊状态
    val sourceCapsuleFocusRequester = remember { FocusRequester() }
    var isCapsuleFocused by remember { mutableStateOf(false) }
    var showSourceMenu by remember { mutableStateOf(false) }
    var homeSourceSwitchTick by remember { mutableIntStateOf(0) }
    // 首页滚动进度（0=顶部 Hero，1=完全滚出首屏）：仅在 graphicsLayer / derivedStateOf 中读取，避免根布局每像素重组
    val homeScrollProgressState = remember { mutableFloatStateOf(0f) }
    var showLoginDialog by remember { mutableStateOf(false) }
    var loginInitialProvider by remember { mutableStateOf("quark") }

    // GitHub Release Auto-Update state
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var updateDownloading by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf<UpdateDownloadProgress?>(null) }
    var updateError by remember { mutableStateOf("") }
    // H22：手动检查更新结果就地显示在「检查更新」按钮旁（不再用全局 toast/弹窗打扰）
    var updateCheckMessage by remember { mutableStateOf("") }
    var updateCheckFailed by remember { mutableStateOf(false) }
    var updateNeedPerm by remember { mutableStateOf(false) }
    var downloadedApk by remember { mutableStateOf<File?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }

    fun triggerCheckUpdate() {
        if (checkingUpdate) return
        checkingUpdate = true
        updateCheckMessage = ""
        updateCheckFailed = false
        scope.launch {
            try {
                val apiUrl = debugUpdateApiUrl
                    ?.takeIf { BuildConfig.DEBUG && it.isNotBlank() }
                    ?: UpdateService.LATEST_API_URL
                when (val result = UpdateService.checkForUpdate(apiUrl = apiUrl)) {
                    is UpdateCheckResult.UpdateAvailable -> {
                        updateError = ""
                        updateProgress = null
                        updateNeedPerm = false
                        downloadedApk = null
                        updateInfo = result.info
                        updateCheckMessage = "发现新版本 ${result.info.latestDisplayVersion}"
                        updateCheckFailed = false
                    }
                    is UpdateCheckResult.UpToDate -> {
                        updateCheckMessage = result.message
                        updateCheckFailed = false
                    }
                    is UpdateCheckResult.NoRelease -> {
                        updateCheckMessage = result.message
                        updateCheckFailed = false
                    }
                    is UpdateCheckResult.NoApkAsset -> {
                        updateCheckMessage = result.message
                        updateCheckFailed = true
                    }
                    is UpdateCheckResult.NetworkError -> {
                        updateCheckMessage = result.message
                        updateCheckFailed = true
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                updateCheckFailed = true
                updateCheckMessage = "检查更新失败，请检查网络连接后重试"
            } finally {
                checkingUpdate = false
            }
        }
    }

    fun installApkIfPermitted(apk: File) {
        if (!UpdateService.canInstallPackages(context)) {
            updateNeedPerm = true
            UpdateService.openInstallPermissionSettings(context)
        } else {
            updateNeedPerm = false
            runCatching { UpdateService.launchApkInstaller(context, apk) }
                .onFailure { updateError = "无法调起系统安装器，请检查系统安装权限后重试" }
        }
    }

    // Silently refresh account info on app launch if already logged in
    LaunchedEffect(quarkLoggedIn, net115LoggedIn) {
        if (quarkLoggedIn && config.user == null) {
            runCatching { quark.validateAndSave() }
        }
        if (net115LoggedIn && config.user115 == null) {
            runCatching { net115.validateAndSave() }
        }
    }

    // Show concise toast when scan finishes.
    // H11 修复②：网盘页可见时不发全局提示（页内玻璃提示已覆盖，二者不同时出现）；
    // 其他页发全局提示，样式统一为深色玻璃（见 snackbarHost 槽位）。
    // 网盘页的提示走一次性 pendingCloudScanToast，页内弹出后即消费，重进 tab 不复弹。
    // 仅用户手动触发扫描时才弹完成 toast；静默自动同步不弹底部 toast 打扰资源库
    var userTriggeredScan by remember { mutableStateOf(false) }
    var pendingCloudScanToast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(scanState.phase, scanState.message) {
        val toastText: String? = when {
            scanState.phase == "done" && scanState.message.isNotBlank() && userTriggeredScan -> scanState.message
            scanState.phase == "error" -> scanState.message.ifBlank { "同步失败，请检查网络或登录状态后重试" }
            scanState.phase == "cancelled" -> scanState.message.ifBlank { "已取消" }
            else -> null
        }
        if (toastText != null) {
            when (currentTab) {
                AppTab.LIBRARY -> {
                    // 首页完全静默：同步和刮削期间及完成/取消/报错均不在首页弹提醒弹窗
                }
                AppTab.CLOUD -> {
                    // 资源库页完成状态已在 Hero 辅助文字呈现「已同步」，仅在出错/取消时弹 toast
                    if (scanState.phase != "done") {
                        pendingCloudScanToast = toastText
                    }
                }
                else -> {
                    val duration = if (scanState.phase == "error") SnackbarDuration.Long else SnackbarDuration.Short
                    scope.launch { snackbarHostState.showSnackbar(toastText, duration = duration) }
                }
            }
        }
        // 扫描完成后记录真实同步日志（最多保留 10 条），重置手动触发标记，并静默补抓横版图
        if (scanState.phase == "done" || scanState.phase == "error" || scanState.phase == "cancelled") {
            val summaryText = when (scanState.phase) {
                "done" -> scanState.message.ifBlank { "已完成同步 · 共 ${library.size} 部影视" }
                "error" -> scanState.error.ifBlank { scanState.message.ifBlank { "同步失败" } }
                else -> "已取消同步"
            }
            val newLog = com.quarkbox.app.data.SyncLogEntry(
                timestamp = System.currentTimeMillis(),
                phase = scanState.phase,
                summary = summaryText,
                itemCount = library.size,
                error = if (scanState.phase == "error") scanState.error else ""
            )
            store.updateConfig { cfg ->
                val dup = cfg.syncLogs.firstOrNull()?.let {
                    it.phase == newLog.phase && kotlin.math.abs(newLog.timestamp - it.timestamp) < 2_500L
                } == true
                if (dup) cfg else cfg.copy(syncLogs = (listOf(newLog) + cfg.syncLogs).take(10))
            }
            userTriggeredScan = false
        }
        if (scanState.phase == "done") {
            scanner.enrichMissingBackdrops()
        }
    }

    // 静默补抓横版背景图（backdrop）：App 启动时对已有 doubanId 但缺背景图的影片异步拉取，
    // 供首页 Hero 全屏背景使用。不打断用户、不弹提示。
    LaunchedEffect(Unit) {
        scanner.enrichMissingBackdrops()
    }

    // Round 3c：启动时补发离线队列中的 Emby 播放停止进度
    LaunchedEffect(Unit) {
        runCatching { app.embyClient.flushPendingProgress() }
    }

    // H26：自动增量同步触发器（只在前台进程存活时生效，不承诺待机 / 杀进程后的后台同步）
    //  - 应用打开时检查：距上次同步不足 30 分钟则跳过；
    //  - 运行期间每 6 小时一次；
    //  - 来源重新登录成功后（见 QuarkLoginDialog onLoginSuccess）也会触发一次。
    // 左栏「自动同步」开关关闭时不触发；手动同步始终可用。
    LaunchedEffect(Unit) {
        val now = System.currentTimeMillis()
        val cfg = store.config
        val last = cfg.lastScanAt
        if (cfg.autoSync && cfg.scanRoots.isNotEmpty() && !scanner.isRunning && (last <= 0L || now - last >= 30L * 60L * 1000L)) {
            runCatching { scanner.startScan() }
        }
        while (true) {
            kotlinx.coroutines.delay(6L * 60L * 60L * 1000L)
            val cur = store.config
            if (cur.autoSync && cur.scanRoots.isNotEmpty() && !scanner.isRunning) {
                runCatching { scanner.startScan() }
            }
        }
    }

    // G6：统一关闭详情页入口（返回键 / 详情页返回按钮共用）
    fun closeDetail() {
        selectedDetailId = null
        restoreFocusItemId = pendingRestoreItemId
        pendingRestoreItemId = null
    }

    fun closeEmbyDetail() {
        selectedEmbyDetail = null
        restoreEmbyFocusTarget = pendingRestoreEmbyTarget
        pendingRestoreEmbyTarget = null
    }

    val switchableHomeSources = remember(config, quarkLoggedIn, net115LoggedIn) {
        SourceRepository.buildSwitchableHomeSources(config, quarkLoggedIn, net115LoggedIn)
    }
    val activeSourceId = remember(config.activeSourceId, switchableHomeSources) {
        SourceRepository.resolveActiveSourceId(config.activeSourceId, switchableHomeSources)
    }
    val activeSource = remember(activeSourceId, switchableHomeSources) {
        switchableHomeSources.firstOrNull { it.id == activeSourceId }
            ?: switchableHomeSources.firstOrNull()
            ?: Source(LOCAL_LIBRARY_SOURCE_ID, SourceType.LOCAL_QUARK, "自建片库")
    }
    val showSourceCapsule = currentTab == AppTab.LIBRARY && selectedEmbyDetail == null && embyWallState == null && rlCategoryWallKey == null &&
        SourceRepository.shouldShowSourceCapsule(switchableHomeSources)

    // Round 3a：选中 Emby 来源时加载该服务器独立的隔离片库（绝不写入 library.json）
    LaunchedEffect(activeSource.id, config.sources) {
        if (activeSource.type == SourceType.EMBY && activeSource.serverId.isNotBlank()) {
            app.embyMediaRepository.loadServerCatalog(activeSource.serverId)
        }
    }

    // Round 3c：从播放器返回时刷新当前 Emby 服务器「最近播放」状态
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, activeSource.id) {
        var sawPause = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                sawPause = true
            } else if (event == Lifecycle.Event.ON_RESUME && sawPause) {
                sawPause = false
                if (activeSource.type == SourceType.EMBY && activeSource.serverId.isNotBlank()) {
                    scope.launch {
                        runCatching { app.embyClient.flushPendingProgress(activeSource.serverId) }
                        app.embyMediaRepository.loadServerCatalog(activeSource.serverId, forceRefresh = true)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Round 3b：打开 Emby 详情时立即构建只读快照并异步拉取完整演职员/剧集，注册到内存播放桥
    LaunchedEffect(selectedEmbyDetail?.id, embyPlayedRevision) {
        val baseUi = selectedEmbyDetail
        if (baseUi == null) {
            embyDetailSnapshot = null
            embyDetailCast = emptyList()
            embyDetailEpisodes = emptyList()
            return@LaunchedEffect
        }
        if (embyDetailSnapshot == null || embyDetailSnapshot?.id != baseUi.id) {
            val initialSnapshot = baseUi.toReadOnlyDetailMediaItem()
            embyDetailSnapshot = initialSnapshot
            embyDetailCast = baseUi.cast.map { c ->
                MetadataService.CastMember(
                    name = c.name,
                    character = c.role,
                    avatarLocal = "",
                    avatarUrl = c.avatarUrl
                )
            }
            embyDetailEpisodes = emptyList()
            app.embyMediaRepository.registerTransientPlaybackItem(initialSnapshot)
        }

        val recId = parseEmbyRecordId(baseUi.sourceId) ?: return@LaunchedEffect
        val itemId = baseUi.embyItemId.ifBlank { return@LaunchedEffect }
        val fullUi = runCatching { app.embyClient.fetchItemDetail(recId, itemId) }.getOrNull() ?: baseUi
        val epsDto = if (fullUi.kind == "tv") {
            runCatching { app.embyClient.fetchSeriesEpisodes(recId, itemId) }.getOrDefault(emptyList())
        } else emptyList()
        if (selectedEmbyDetail?.id != baseUi.id) return@LaunchedEffect
        val enriched = fullUi.toReadOnlyDetailMediaItem(epsDto)
        embyDetailSnapshot = enriched
        embyDetailCast = fullUi.cast.map { c ->
            MetadataService.CastMember(
                name = c.name,
                character = c.role,
                avatarLocal = "",
                avatarUrl = c.avatarUrl
            )
        }
        embyDetailEpisodes = epsDto.map { ep ->
            MetadataService.EpisodeInfo(
                number = ep.episode,
                title = ep.title,
                overview = ep.overview,
                runtimeMin = if (ep.runtimeMs > 0L) (ep.runtimeMs / 60_000L).toInt() else 0,
                stillLocal = "",
                stillUrl = ep.stillUrl
            )
        }
        app.embyMediaRepository.registerTransientPlaybackItem(enriched)
    }

    BackHandler(enabled = selectedEmbyDetail != null || selectedDetailId != null || embyWallState != null || rlCategoryWallKey != null || currentTab != AppTab.LIBRARY) {
        when {
            selectedEmbyDetail != null -> closeEmbyDetail()
            selectedDetailId != null -> closeDetail()
            embyWallState != null -> embyWallState = null
            rlCategoryWallKey != null -> {
                rlHomePendingRestoreCatKey = rlCategoryWallKey
                rlCategoryWallKey = null
            }
            currentTab != AppTab.LIBRARY -> currentTab = AppTab.LIBRARY
        }
    }

    fun launchPlayback(itemId: String, fid: String, season: Int? = null) {
        showSourceMenu = false
        showLoginDialog = false
        context.startActivity(PlayerActivity.createIntent(context, itemId, fid, season))
    }

    fun launchDirectPlayback(fid: String, title: String, provider: String = "quark", pickCode: String = "") {
        showSourceMenu = false
        showLoginDialog = false
        context.startActivity(PlayerActivity.createDirectIntent(context, fid, title, provider, pickCode))
    }

    QuarkBoxTheme {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianColors.Bg)
        ) {
        val adaptive = computeAdaptiveLayout(maxWidth, maxHeight)
        val detailItem = remember(selectedDetailId, library) {
            selectedDetailId?.let { id -> library.firstOrNull { it.id == id } }
        }
        val activeEmbyDetail = if (selectedEmbyDetail != null) embyDetailSnapshot else null
        val activeDetail = if (activeEmbyDetail == null) detailItem else null
        val isDetailOpen = activeEmbyDetail != null || activeDetail != null
        // 缓存最后一帧详情快照，保证 120ms 淡出期间不闪黑屏
        var lastDetailIsEmby by remember { mutableStateOf(false) }
        var lastLocalDetail by remember { mutableStateOf<MediaItem?>(null) }
        var lastEmbyDetail by remember { mutableStateOf<MediaItem?>(null) }
        var lastEmbyCast by remember { mutableStateOf<List<MetadataService.CastMember>>(emptyList()) }
        var lastEmbyEpisodes by remember { mutableStateOf<List<MetadataService.EpisodeInfo>>(emptyList()) }
        if (activeEmbyDetail != null) {
            lastDetailIsEmby = true
            lastEmbyDetail = activeEmbyDetail
            lastEmbyCast = embyDetailCast
            lastEmbyEpisodes = embyDetailEpisodes
        } else if (activeDetail != null) {
            lastDetailIsEmby = false
            lastLocalDetail = activeDetail
        }
        val navBarEnabled by remember(currentTab) {
            derivedStateOf {
                SourceCapsuleFocusLogic.computeBarAlphaAndEnabled(
                    isHomeTab = currentTab == AppTab.LIBRARY,
                    homeScrollProgress = homeScrollProgressState.floatValue
                ).second
            }
        }
        // 顶部导航栏液态玻璃：LayerBackdrop 采样「内容区」写入的背景（海报墙），
        // 导航栏用 drawBackdrop 做真实背景采样 + 折射 + 模糊 + 色散 + 高光。
        // 注意：backdrop 是坐标依赖的，内容必须与玻璃在同一布局树中写入该 layer。
        val navBackdrop = rememberLayerBackdrop {
            drawRect(ObsidianColors.Bg)
            drawContent()
        }
        // H11 玻璃统一注意：不给内容树注入 navBackdrop——GlassSurface 若在
        // layerBackdrop 记录树内部采样同一 layer，渲染节点成环，RenderThread
        // 栈溢出（SIGSEGV，实机复现）。详情页 GlassSurface 用自己的背景层，
        // 见 MediaDetailScreen 内的 LocalGlassBackdrop 提供。

        Scaffold(
            containerColor = ObsidianColors.Bg,
            // H11 修复②：全局提示统一深色玻璃样式（原 Material Snackbar 浅色样式弃用）；
            // 底部抬高 72dp，高于网盘页固定保存栏，不遮保存按钮
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    GlassToast(
                        message = data.visuals.message,
                        modifier = Modifier.padding(bottom = 72.dp)
                    )
                }
            },
            topBar = {
                // 顶部导航栏改为透明浮层（见下方 content 区 Box），此处不再占用 topBar 槽位，
                // 让沉浸式背景海报能一直延伸到屏幕最顶端。
            },
            bottomBar = {
                // Phone Compact mode -> sleek bottom NavigationBar (hidden on Detail page)
                if (!adaptive.useNavigationRail && detailItem == null) {
                    Column {
                        HorizontalDivider(color = ObsidianColors.BorderSubtle)
                        NavigationBar(
                            containerColor = ObsidianColors.Surface,
                            tonalElevation = 0.dp
                        ) {
                            AppTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = ObsidianColors.OnAccent,
                                        selectedTextColor = ObsidianColors.AccentBright,
                                        indicatorColor = ObsidianColors.Accent,
                                        unselectedIconColor = ObsidianColors.TextSecondary,
                                        unselectedTextColor = ObsidianColors.TextMuted
                                    )
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            // 顶部导航栏透明浮层：内容区不再避让 topBar（去掉 top padding），
            // 让沉浸式背景海报一直延伸到屏幕最顶端，导航栏悬浮在背景之上。
            Box(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
                    .statusBarsPadding()
                    .layerBackdrop(backdrop = navBackdrop)
            ) {
                // Layer 1：浏览层保活（详情页打开时不销毁首页/海报墙/搜索页，仅拦截焦点并暂停轮播）
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .focusGroup()
                        .focusProperties {
                            enter = {
                                if (isDetailOpen) FocusRequester.Cancel else FocusRequester.Default
                            }
                        }
                        .onPreviewKeyEvent { isDetailOpen }
                ) {
                    AnimatedContent(
                        targetState = Triple(embyWallState, rlCategoryWallKey, currentTab),
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "rootNav"
                    ) { (activeEmbyWall, activeCatWall, tab) ->
                        if (activeEmbyWall != null) {
                            val (eRecId, eViewId) = activeEmbyWall
                            val eCatalog = embyCatalogs[eRecId]
                            val eView = eCatalog?.views?.firstOrNull { it.id == eViewId }
                            val eItems = eCatalog?.itemsByView?.get(eViewId).orEmpty()
                            val eName = config.sources.firstOrNull { it.id == eRecId }?.name?.ifBlank { "Emby" } ?: "Emby"
                            if (eView != null) {
                                EmbyViewPosterWallScreen(
                                    serverName = eName,
                                    view = eView,
                                    items = eItems,
                                    restoreFocusTarget = restoreEmbyFocusTarget,
                                    onRestoreFocusConsumed = { restoreEmbyFocusTarget = null },
                                    isBackgroundCovered = isDetailOpen,
                                    onItemClick = { clicked, origin ->
                                        pendingRestoreEmbyTarget = origin
                                        selectedEmbyDetail = clicked
                                    },
                                    onBack = { embyWallState = null },
                                    hideWatched = prefs.hideWatched,
                                    onToggleHideWatched = { enabled ->
                                        store.updatePrefs { it.copy(hideWatched = enabled) }
                                    },
                                    onToggleItemPlayed = { targetUi, targetPlayed ->
                                        val recId = parseEmbyRecordId(targetUi.sourceId) ?: return@EmbyViewPosterWallScreen
                                        val itemId = targetUi.embyItemId.ifBlank { return@EmbyViewPosterWallScreen }
                                        scope.launch {
                                            val ok = app.embyMediaRepository.setItemPlayed(recId, itemId, targetPlayed)
                                            if (!ok) {
                                                snackbarHostState.showSnackbar("Emby 已看状态同步失败，请检查网络")
                                            }
                                        }
                                    }
                                )
                            } else {
                                embyWallState = null
                            }
                        } else if (activeCatWall != null) {
                            com.quarkbox.app.ui.library.CategoryPosterWallScreen(
                                categoryKey = activeCatWall,
                                library = library,
                                progressMap = progressMap,
                                store = store,
                                restoreFocusItemId = restoreFocusItemId,
                                onRestoreFocusConsumed = { restoreFocusItemId = null },
                                isBackgroundCovered = isDetailOpen,
                                onOpenDetail = { item ->
                                    pendingRestoreItemId = DetailFocusRestore.forWall(item.id)
                                    selectedDetailId = item.id
                                },
                                onBack = {
                                    rlHomePendingRestoreCatKey = activeCatWall
                                    rlCategoryWallKey = null
                                },
                                watchedState = watchedState,
                                hideWatched = prefs.hideWatched,
                                onToggleHideWatched = { enabled ->
                                    store.updatePrefs { it.copy(hideWatched = enabled) }
                                },
                                onToggleItemWatched = { targetItem, targetWatched ->
                                    store.markItemWatched(targetItem, targetWatched)
                                }
                            )
                        } else {
                            when (tab) {
                                AppTab.LIBRARY -> if (activeSource.type == SourceType.EMBY && activeSource.serverId.isNotBlank()) {
                                    val embyRec = config.sources.firstOrNull { it.id == activeSource.serverId }
                                    EmbyHomeFeed(
                                        serverName = activeSource.name,
                                        hiddenViewIds = embyRec?.hiddenViewIds?.toSet().orEmpty(),
                                        catalogState = embyCatalogs[activeSource.serverId],
                                        adaptive = adaptive,
                                        contentFocusRequester = contentFocusRequester,
                                        navFocusRequester = navFocusRequester,
                                        isBackgroundCovered = isDetailOpen,
                                        restoreFocusTarget = restoreEmbyFocusTarget,
                                        onRestoreFocusConsumed = { restoreEmbyFocusTarget = null },
                                        onScrollProgressChange = { homeScrollProgressState.floatValue = it },
                                        onRetry = {
                                            scope.launch {
                                                app.embyMediaRepository.loadServerCatalog(activeSource.serverId, forceRefresh = true)
                                            }
                                        },
                                        onRelogin = { currentTab = AppTab.CLOUD },
                                        onOpenViewWall = { view ->
                                            embyWallState = activeSource.serverId to view.id
                                        },
                                        onItemClick = { clicked, origin ->
                                            pendingRestoreEmbyTarget = origin
                                            selectedEmbyDetail = clicked
                                        },
                                        sourceResetTick = homeSourceSwitchTick,
                                        onToggleItemPlayed = { targetUi, targetPlayed ->
                                            val recId = parseEmbyRecordId(targetUi.sourceId) ?: return@EmbyHomeFeed
                                            val itemId = targetUi.embyItemId.ifBlank { return@EmbyHomeFeed }
                                            scope.launch {
                                                val ok = app.embyMediaRepository.setItemPlayed(recId, itemId, targetPlayed)
                                                if (!ok) {
                                                    snackbarHostState.showSnackbar("Emby 已看状态同步失败，请检查网络")
                                                }
                                            }
                                        }
                                    )
                                } else HomeLibraryScreen(
                                    library = library,
                                    progressMap = progressMap,
                                    config = config,
                                    scanState = scanState,
                                    store = store,
                                    adaptive = adaptive,
                                    loggedIn = loggedIn,
                                    searchQuery = searchQuery,
                                    onSearchQueryChange = { searchQuery = it },
                                    onLoginClick = { showLoginDialog = true },
                                    onChooseFolders = { currentTab = AppTab.CLOUD },
                                    onSyncNow = { scanner.startScan() },
                                    onCancelScan = { scanner.cancel() },
                                    onOpenDetail = { item, originToken ->
                                        pendingRestoreItemId = originToken
                                        selectedDetailId = item.id
                                    },
                                    onPlayItem = { it, fid ->
                                        launchPlayback(it.id, fid ?: it.defaultFid)
                                    },
                                    focusedIndex = libraryFocusedIndex,
                                    onFocusedIndexChange = { libraryFocusedIndex = it },
                                    contentFocusRequester = contentFocusRequester,
                                    navFocusRequester = navFocusRequester,
                                    restoreFocusItemId = restoreFocusItemId,
                                    onRestoreFocusConsumed = { restoreFocusItemId = null },
                                    navHasFocus = { isNavFocused || isCapsuleFocused || showSourceMenu },
                                    isBackgroundCovered = isDetailOpen,
                                    onScrollProgressChange = { homeScrollProgressState.floatValue = it },
                                    activeSourceId = activeSourceId,
                                    onOpenCategoryWall = { catKey -> rlCategoryWallKey = catKey },
                                    restoreFocusCategoryKey = rlHomePendingRestoreCatKey,
                                    onRestoreCategoryFocusConsumed = { rlHomePendingRestoreCatKey = null },
                                    sourceResetTick = homeSourceSwitchTick,
                                    watchedState = watchedState,
                                    onToggleItemWatched = { targetItem, targetWatched ->
                                        store.markItemWatched(targetItem, targetWatched)
                                    }
                                )

                                // H26：资源库统一网格 + 选文件夹抽屉 + 添加来源弹窗
                                AppTab.CLOUD -> ResourceLibraryScreen(
                                    store = store,
                                    quarkClient = quark,
                                    netdisk115Client = net115,
                                    config = config,
                                    library = library,
                                    scanState = scanState,
                                    quarkLoggedIn = quarkLoggedIn,
                                    net115LoggedIn = net115LoggedIn,
                                    onSaveAndSync = { roots, scanCategory ->
                                        runCatching {
                                            userTriggeredScan = true
                                            store.updateConfig { it.copy(scanRoots = roots, foldersPickedOnce = true) }
                                            scanner.startScan(roots, scanCategory = scanCategory)
                                        }.isSuccess
                                    },
                                    onStartSync = { roots, scanCategory ->
                                        userTriggeredScan = true
                                        runCatching { scanner.startScan(roots, scanCategory = scanCategory) }
                                    },
                                    onForceRevalidateCategory = { roots, scanCategory ->
                                        userTriggeredScan = true
                                        runCatching { scanner.startScan(roots, forceRevalidateMeta = true, scanCategory = scanCategory) }
                                    },
                                    onDisconnectSource = { prov ->
                                        if (prov.equals("115", true)) net115.clearAuth() else quark.clearAuth()
                                    },
                                    onCancelScan = { scanner.cancel() },
                                    onLoginClick = { prov ->
                                        loginInitialProvider = prov
                                        showLoginDialog = true
                                    },
                                    scanDoneMessage = pendingCloudScanToast,
                                    onScanToastShown = { pendingCloudScanToast = null },
                                    onRequestNavFocus = {
                                        runCatching { navTabFocusRequesters[currentTab.ordinal].requestFocus() }
                                            .onFailure { runCatching { navFocusRequester.requestFocus() } }
                                    },
                                    setNavDownAction = { action -> rlNavDownAction = action },
                                    onDrawerOpenChanged = { open -> rlDrawerOpen = open },
                                    onOpenCategoryWall = { catKey -> rlCategoryWallKey = catKey },
                                    initialRestoreFocusKey = null,
                                    onInitialRestoreConsumed = {},
                                    horizontalPadding = adaptive.horizontalPadding,
                                    autoLandOnEnter = !rlSuppressAutoLand
                                )

                                AppTab.SEARCH -> SearchScreen(
                                    library = library,
                                    store = store,
                                    progressMap = progressMap,
                                    adaptive = adaptive,
                                    onOpenDetail = { selectedDetailId = it.id },
                                    onPlayItem = { it, fid ->
                                        launchPlayback(it.id, fid ?: it.defaultFid)
                                    },
                                    contentFocusRequester = searchFocusRequester,
                                    config = config,
                                    embyClient = app.embyClient,
                                    onOpenEmbyDetail = { clicked -> selectedEmbyDetail = clicked },
                                    watchedState = watchedState
                                )

                                AppTab.SETTINGS -> SettingsScreen(
                                    config = config,
                                    prefs = prefs,
                                    libraryCount = library.size,
                                    quarkLoggedIn = quarkLoggedIn,
                                    net115LoggedIn = net115LoggedIn,
                                    adaptive = adaptive,
                                    onLoginClick = { prov ->
                                        loginInitialProvider = prov
                                        showLoginDialog = true
                                    },
                                    onLogoutQuarkClick = {
                                        quark.clearAuth()
                                        scope.launch { snackbarHostState.showSnackbar("已退出夸克账号") }
                                    },
                                    onLogout115Click = {
                                        net115.clearAuth()
                                        scope.launch { snackbarHostState.showSnackbar("已断开 115 网盘") }
                                    },
                                    onUpdateAutoMatch = { enabled ->
                                        store.updateConfig { it.copy(autoMatch = enabled) }
                                    },
                                    onUpdateSmartIntentFilter = { enabled ->
                                        store.updateConfig { it.copy(smartIntentFilter = enabled) }
                                    },
                                    onUpdateAutoSync = { enabled ->
                                        store.updateConfig { it.copy(autoSync = enabled) }
                                    },
                                    onUpdateQuarkOriginalMode = { mode ->
                                        val norm = com.quarkbox.app.data.QuarkOriginalMode.normalize(mode)
                                        store.updateConfig {
                                            it.copy(
                                                quarkOriginalMode = norm,
                                                preferOriginalStream = norm != com.quarkbox.app.data.QuarkOriginalMode.OFF
                                            )
                                        }
                                    },
                                    onUpdatePrefs = { transform -> store.updatePrefs(transform) },
                                    onSelectAppIcon = { icon: AppIcon ->
                                        // 选中立即切换：持久化 + 启用目标入口、禁用其余十一个（DONT_KILL_APP）
                                        // 不重启应用、不丢页面状态、不弹窗；桌面缓存稍后自行刷新
                                        if (store.prefs.appIcon != icon.id) {
                                            store.updatePrefs { it.copy(appIcon = icon.id) }
                                            AppIconManager.apply(context.applicationContext, icon)
                                            scope.launch {
                                                snackbarHostState.currentSnackbarData?.dismiss()
                                                snackbarHostState.showSnackbar(
                                                    "图标已切换，部分电视桌面需重启桌面或设备后刷新",
                                                    duration = SnackbarDuration.Short
                                                )
                                            }
                                        }
                                    },
                                    onSyncNow = {
                                        currentTab = AppTab.LIBRARY
                                        scanner.startScan()
                                    },
                                    onDeepReorganize = {
                                        currentTab = AppTab.LIBRARY
                                        scanner.startScan(forceRevalidateMeta = true)
                                    },
                                    onEnrichPosters = {
                                        currentTab = AppTab.LIBRARY
                                        scanner.enrichMissingPosters()
                                    },
                                    onEnrichOmdbRatings = {
                                        scanner.enrichMissingOmdbRatings()
                                    },
                                    onClearCovers = {
                                        val n = store.clearCoverCache()
                                        scope.launch { snackbarHostState.showSnackbar("已清理 $n 张本地海报缓存") }
                                    },
                                    onClearLibrary = {
                                        store.clearLibrary()
                                        scope.launch { snackbarHostState.showSnackbar("已清空本地片库") }
                                    },
                                    checkingUpdate = checkingUpdate,
                                    updateCheckMessage = updateCheckMessage,
                                    updateCheckFailed = updateCheckFailed,
                                    onCheckUpdate = { triggerCheckUpdate() },
                                    contentFocusRequester = settingsFocusRequester,
                                    onRequestNavFocus = {
                                        runCatching { navTabFocusRequesters[AppTab.SETTINGS.ordinal].requestFocus() }
                                            .onFailure { runCatching { navFocusRequester.requestFocus() } }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // 顶部导航栏透明浮层：悬浮在内容区（背景海报）之上，Tab 页可见（详情页隐藏）
            // G4：片库页向下滚动后导航栏在绘制层淡出，不触发根布局每像素重组；滚出后退出焦点链并跳过 drawBackdrop
            if (adaptive.useNavigationRail && !isDetailOpen && rlCategoryWallKey == null && embyWallState == null && !(currentTab == AppTab.CLOUD && rlDrawerOpen)) {
                TopNavigationBar(
                    currentTab = currentTab,
                    onSelectTab = {
                        rlSuppressAutoLand = false
                        if (it != AppTab.CLOUD) rlCategoryWallKey = null
                        selectedDetailId = null
                        currentTab = it
                    },
                    onSelectTabByDpad = {
                        if (it == AppTab.CLOUD) rlSuppressAutoLand = true else rlCategoryWallKey = null
                        selectedDetailId = null
                        currentTab = it
                    },
                    onNavDown = {
                        when (currentTab) {
                            AppTab.LIBRARY -> {
                                runCatching { contentFocusRequester.requestFocus() }
                                true
                            }
                            AppTab.SETTINGS -> {
                                runCatching { settingsFocusRequester.requestFocus() }
                                true
                            }
                            AppTab.SEARCH -> {
                                runCatching { searchFocusRequester.requestFocus() }
                                true
                            }
                            AppTab.CLOUD -> {
                                rlNavDownAction?.invoke()
                                true
                            }
                        }
                    },
                    navFocusRequester = navFocusRequester,
                    tabFocusRequesters = navTabFocusRequesters,
                    isNavFocused = isNavFocused,
                    onNavFocusChanged = { isNavFocused = it },
                    backdrop = navBackdrop,
                    alphaProvider = {
                        SourceCapsuleFocusLogic.computeBarAlphaAndEnabled(
                            isHomeTab = currentTab == AppTab.LIBRARY,
                            homeScrollProgress = homeScrollProgressState.floatValue
                        ).first
                    },
                    navEnabled = navBarEnabled,
                    showSourceCapsule = showSourceCapsule,
                    activeSource = activeSource,
                    sourceCapsuleFocusRequester = sourceCapsuleFocusRequester,
                    sourceMenuOpen = showSourceMenu,
                    onOpenSourceMenu = { showSourceMenu = true },
                    onCapsuleFocusChanged = { isCapsuleFocused = it },
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }

            // Layer 2：详情页独立叠加层（置于 layerBackdrop 之外与顶栏之上，返回时 120ms 轻淡出露出原位底层）
            AnimatedVisibility(
                visible = isDetailOpen,
                enter = fadeIn(tween(140)),
                exit = fadeOut(tween(120)),
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(20f)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = innerPadding.calculateBottomPadding())
                        .statusBarsPadding()
                        .background(Color(0xFF040812))
                ) {
                    val renderEmby = activeEmbyDetail ?: if (lastDetailIsEmby && activeDetail == null) lastEmbyDetail else null
                    val renderLocal = activeDetail ?: if (!lastDetailIsEmby && activeEmbyDetail == null) lastLocalDetail else null
                    if (renderEmby != null) {
                        MediaDetailScreen(
                            item = renderEmby,
                            progress = progressMap[renderEmby.id],
                            store = store,
                            metadataService = metadata,
                            adaptive = adaptive,
                            onBack = { closeEmbyDetail() },
                            onPlay = { it, file ->
                                app.embyMediaRepository.registerTransientPlaybackItem(it)
                                launchPlayback(it.id, file.fid, file.season)
                            },
                            onItemUpdated = {},
                            onOpenItem = {},
                            preloadedCast = if (activeEmbyDetail != null) embyDetailCast else lastEmbyCast,
                            preloadedEpisodes = if (activeEmbyDetail != null) embyDetailEpisodes else lastEmbyEpisodes,
                            watchedState = watchedState,
                            onToggleItemWatched = { targetItem, targetWatched ->
                                val recId = parseEmbyRecordId(targetItem.provider) ?: return@MediaDetailScreen
                                val embyId = targetItem.id.substringAfterLast(':', "")
                                if (embyId.isBlank()) return@MediaDetailScreen
                                scope.launch {
                                    val ok = app.embyMediaRepository.setItemPlayed(recId, embyId, targetWatched)
                                    if (!ok) snackbarHostState.showSnackbar("Emby 已看状态同步失败，请检查网络")
                                }
                            },
                            onToggleSeasonWatched = { targetItem, season, targetWatched ->
                                val recId = parseEmbyRecordId(targetItem.provider) ?: return@MediaDetailScreen
                                val seriesId = targetItem.id.substringAfterLast(':', "")
                                val seasonFiles = targetItem.files.filter { (it.season ?: 1) == season }
                                val seasonId = seasonFiles.firstOrNull { it.embySeasonId.isNotBlank() }?.embySeasonId.orEmpty()
                                val epIds = seasonFiles.map { it.fid }.filter { it.isNotBlank() }
                                scope.launch {
                                    val ok = app.embyMediaRepository.setSeasonPlayed(recId, seriesId, seasonId, epIds, targetWatched)
                                    if (!ok) snackbarHostState.showSnackbar("Emby 整季已看同步失败，请检查网络")
                                }
                            },
                            onToggleEpisodeWatched = { targetItem, file, targetWatched ->
                                val recId = parseEmbyRecordId(targetItem.provider) ?: return@MediaDetailScreen
                                val seriesId = targetItem.id.substringAfterLast(':', "")
                                scope.launch {
                                    val ok = app.embyMediaRepository.setItemPlayed(
                                        recordId = recId,
                                        embyItemId = file.fid,
                                        played = targetWatched,
                                        seriesEmbyId = seriesId
                                    )
                                    if (!ok) snackbarHostState.showSnackbar("Emby 单集已看同步失败，请检查网络")
                                }
                            }
                        )
                    } else if (renderLocal != null) {
                        MediaDetailScreen(
                            item = renderLocal,
                            progress = progressMap[renderLocal.id],
                            store = store,
                            metadataService = metadata,
                            adaptive = adaptive,
                            onBack = { closeDetail() },
                            onPlay = { it, file -> launchPlayback(it.id, file.fid, file.season) },
                            onItemUpdated = { updated -> store.updateMediaItem(updated) },
                            onOpenItem = { target -> selectedDetailId = target.id },
                            watchedState = watchedState,
                            onToggleItemWatched = { targetItem, targetWatched ->
                                store.markItemWatched(targetItem, targetWatched)
                            },
                            onToggleSeasonWatched = { targetItem, season, targetWatched ->
                                store.markSeasonWatched(targetItem, season, targetWatched)
                            },
                            onToggleEpisodeWatched = { targetItem, file, targetWatched ->
                                store.markEpisodeWatched(targetItem, file, targetWatched)
                            }
                        )
                    }
                }
            }

            Box(modifier = Modifier.fillMaxSize().zIndex(30f)) {
                com.quarkbox.app.ui.library.LibraryTheme {
                    val metrics = com.quarkbox.app.ui.library.LibraryTheme.metrics
                    SourceSwitcherMenuOverlay(
                        visible = showSourceMenu && showSourceCapsule,
                        sources = switchableHomeSources,
                        activeSourceId = activeSourceId,
                        anchorStartPadding = metrics.safeMarginH,
                        anchorTopPadding = 58.dp,
                        onSelectSource = { chosen ->
                            store.updateConfig { it.copy(activeSourceId = chosen.id) }
                            showSourceMenu = false
                            homeSourceSwitchTick++
                            homeScrollProgressState.floatValue = 0f
                            scope.launch {
                                kotlinx.coroutines.delay(60)
                                runCatching { navTabFocusRequesters[AppTab.LIBRARY.ordinal].requestFocus() }
                            }
                        },
                        onManageSources = {
                            showSourceMenu = false
                            rlSuppressAutoLand = false
                            selectedDetailId = null
                            rlCategoryWallKey = null
                            currentTab = AppTab.CLOUD
                        },
                        onDismiss = {
                            showSourceMenu = false
                            scope.launch {
                                kotlinx.coroutines.delay(50)
                                runCatching { sourceCapsuleFocusRequester.requestFocus() }
                            }
                        }
                    )
                }
            }
            }
        }

        if (showLoginDialog) {
            QuarkLoginDialog(
                quarkClient = quark,
                netdisk115Client = net115,
                initialProvider = loginInitialProvider,
                adaptive = adaptive,
                onDismiss = { showLoginDialog = false },
                onLoginSuccess = { prov ->
                    showLoginDialog = false
                    val name = if (prov == "115") "115 网盘" else "夸克网盘"
                    // H26：来源重新登录成功后触发一次自动增量同步（已勾选目录非空且开关开启时）
                    val cfgNow = store.config
                    if (cfgNow.autoSync && cfgNow.scanRoots.isNotEmpty() && !scanner.isRunning) {
                        runCatching { scanner.startScan() }
                    }
                    scope.launch {
                        snackbarHostState.showSnackbar("${name}已连接！可前往「资源库」勾选影视文件夹或直接同步")
                    }
                }
            )
        }

        val activeUpdate = updateInfo
        if (activeUpdate != null) {
            AppUpdateDialog(
                info = activeUpdate,
                downloading = updateDownloading,
                progress = updateProgress,
                errorMsg = updateError,
                needInstallPermission = updateNeedPerm,
                downloadedReady = downloadedApk != null,
                onStartDownload = {
                    if (updateDownloading) return@AppUpdateDialog
                    updateDownloading = true
                    updateError = ""
                    updateNeedPerm = false
                    downloadedApk = null
                    downloadJob = scope.launch {
                        try {
                            val apk = UpdateService.downloadApk(context, activeUpdate) { prog ->
                                updateProgress = prog
                            }
                            downloadedApk = apk
                            updateDownloading = false
                            installApkIfPermitted(apk)
                        } catch (_: kotlinx.coroutines.CancellationException) {
                            updateDownloading = false
                            updateProgress = null
                        } catch (e: UpdateDownloadException) {
                            updateDownloading = false
                            updateError = e.message ?: "下载安装包失败，请重试"
                        } catch (_: Throwable) {
                            updateDownloading = false
                            updateError = "下载安装包失败，请检查网络连接后重试"
                        }
                    }
                },
                onInstallDownloaded = {
                    downloadedApk?.let { installApkIfPermitted(it) }
                },
                onOpenPermissionSettings = {
                    UpdateService.openInstallPermissionSettings(context)
                },
                onDismiss = {
                    val wasDownloading = updateDownloading
                    downloadJob?.cancel()
                    downloadJob = null
                    updateDownloading = false
                    updateProgress = null
                    updateError = ""
                    updateInfo = null
                    if (wasDownloading) {
                        updateCheckMessage = "已取消下载"
                        updateCheckFailed = false
                    }
                }
            )
        }
        }
    }
}

@Composable
internal fun TopNavigationBar(
    currentTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    onSelectTabByDpad: (AppTab) -> Unit = onSelectTab,
    onNavDown: () -> Boolean,
    navFocusRequester: FocusRequester?,
    tabFocusRequesters: List<FocusRequester> = remember { AppTab.entries.map { FocusRequester() } },
    isNavFocused: Boolean,
    onNavFocusChanged: (Boolean) -> Unit,
    backdrop: Backdrop,
    alphaProvider: () -> Float = { 1f },
    navEnabled: Boolean = true,
    showSourceCapsule: Boolean = false,
    activeSource: Source? = null,
    sourceCapsuleFocusRequester: FocusRequester? = null,
    sourceMenuOpen: Boolean = false,
    onOpenSourceMenu: () -> Unit = {},
    onCapsuleFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    // 方案 B 无框影院顶栏：左（去框来源图标）、中（纯文字 + 底部短白条）、右（纯文字时钟）三区统一零边框悬浮
    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = alphaProvider() }
            .padding(horizontal = 28.dp, vertical = 12.dp)
    ) {
        // G5：当前真实焦点所在页签的索引（-1 = 焦点不在导航栏）
        var focusedTabIndex by remember { mutableStateOf(-1) }
        val navTextShadow = Shadow(
            color = Color.Black.copy(alpha = 0.54f),
            offset = Offset(0f, 1.5f),
            blurRadius = 6f
        )
        val navFocusedTextShadow = Shadow(
            color = Color.Black.copy(alpha = 0.64f),
            offset = Offset(0f, 1.5f),
            blurRadius = 8f
        )

        // 记录通过遥控器左右键主动切页的目标索引，重组后若焦点被内容区/动画打断则立即钉回该页签
        var dpadTargetTab by remember { mutableStateOf<Int?>(null) }
        LaunchedEffect(dpadTargetTab, currentTab) {
            val target = dpadTargetTab ?: return@LaunchedEffect
            runCatching { tabFocusRequesters[target].requestFocus() }
            kotlinx.coroutines.delay(80L)
            if (dpadTargetTab == target && currentTab.ordinal == target && focusedTabIndex != target) {
                runCatching { tabFocusRequesters[target].requestFocus() }
            }
            dpadTargetTab = null
        }
        // 同步非方向键切页（点击/代码跳转）：确保顶部导航高亮始终与 currentTab 一致
        LaunchedEffect(currentTab, isNavFocused) {
            if (isNavFocused && focusedTabIndex != currentTab.ordinal) {
                focusedTabIndex = currentTab.ordinal
                runCatching { tabFocusRequesters[currentTab.ordinal].requestFocus() }
            }
        }

        val navClockText = rememberMinuteClockText()
        com.quarkbox.app.ui.library.LibraryTheme {
            val metrics = com.quarkbox.app.ui.library.LibraryTheme.metrics
            // 屏幕左上角绝对定位的去框来源入口（与导航栏同水平行、不进居中 Row，展开绝不挤压导航）
            if (showSourceCapsule && activeSource != null && sourceCapsuleFocusRequester != null) {
                SourceCapsule(
                    activeSource = activeSource,
                    focusRequester = sourceCapsuleFocusRequester,
                    enabled = navEnabled,
                    menuOpen = sourceMenuOpen,
                    onOpenMenu = onOpenSourceMenu,
                    onFocusNav = {
                        runCatching { tabFocusRequesters[currentTab.ordinal].requestFocus() }
                    },
                    onFocusHero = { onNavDown() },
                    onFocusChanged = { focused ->
                        onCapsuleFocusChanged(focused)
                    },
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = metrics.safeMarginH - 28.dp)
                )
            }
            Text(
                text = navClockText,
                style = metrics.clockTextStyle.copy(shadow = navTextShadow),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = metrics.safeMarginH - 28.dp)
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            modifier = Modifier
                .align(Alignment.Center)
                // G4：导航栏淡出后整体退出焦点链（canFocus=false 会连带子项不可聚焦）
                .then(if (navFocusRequester != null) Modifier.focusRequester(navFocusRequester) else Modifier)
                .focusProperties {
                    canFocus = navEnabled
                    onEnter = {
                        tabFocusRequesters[currentTab.ordinal].requestFocus()
                    }
                }
                .onFocusChanged { st -> onNavFocusChanged(st.isFocused || st.hasFocus) }
        ) {
            AppTab.entries.forEachIndexed { index, tab ->
                val interaction = remember { MutableInteractionSource() }
                // 只有当前页签真正获得导航焦点时显示纯白加粗 + 18×3.5dp 短粗白条；
                // 焦点离开顶栏到内容区时，当前页退为柔白半亮文字 + 12×2.5dp 柔白短条，选中与焦点清晰可分
                val isFocusedTab = isNavFocused && focusedTabIndex == index && currentTab == tab
                val isActiveTab = currentTab == tab
                val isContentCurrent = isActiveTab && !isFocusedTab

                val textColor by animateColorAsState(
                    targetValue = when {
                        isFocusedTab -> Color.White
                        isContentCurrent -> Color.White.copy(alpha = 0.88f)
                        else -> Color.White.copy(alpha = 0.70f)
                    },
                    animationSpec = tween(160),
                    label = "navTextColor"
                )
                val textScale by animateFloatAsState(
                    targetValue = if (isFocusedTab) 1.05f else 1f,
                    animationSpec = tween(160),
                    label = "navTextScale"
                )
                val barWidth by animateDpAsState(
                    targetValue = when {
                        isFocusedTab -> 18.dp
                        isContentCurrent -> 12.dp
                        else -> 0.dp
                    },
                    animationSpec = tween(160),
                    label = "navBarW"
                )
                val barHeight by animateDpAsState(
                    targetValue = when {
                        isFocusedTab -> 3.5.dp
                        isContentCurrent -> 2.5.dp
                        else -> 0.dp
                    },
                    animationSpec = tween(160),
                    label = "navBarH"
                )
                val barColor by animateColorAsState(
                    targetValue = when {
                        isFocusedTab -> Color.White
                        isContentCurrent -> Color.White.copy(alpha = 0.45f)
                        else -> Color.Transparent
                    },
                    animationSpec = tween(160),
                    label = "navBarColor"
                )

                val prevIndex = (index - 1 + AppTab.entries.size) % AppTab.entries.size
                val nextIndex = (index + 1) % AppTab.entries.size

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = textScale
                            scaleY = textScale
                        }
                        // 保持 Modifier 链结构在重组间完全稳定，避免切换页签时 FocusTargetNode 被重建
                        .focusRequester(tabFocusRequesters[index])
                        .focusProperties {
                            left = if (index == 0 && showSourceCapsule && sourceCapsuleFocusRequester != null) {
                                sourceCapsuleFocusRequester
                            } else {
                                tabFocusRequesters[prevIndex]
                            }
                            right = tabFocusRequesters[nextIndex]
                        }
                        .onFocusChanged { if (it.isFocused) focusedTabIndex = index }
                        // 必须在 clickable(focusTarget) 之前挂 onPreviewKeyEvent
                        .onPreviewKeyEvent { event ->
                            when (event.key) {
                                Key.DirectionLeft -> {
                                    if (event.type == KeyEventType.KeyDown) {
                                        val (targetKind, targetIdx) = SourceCapsuleFocusLogic.onNavTabLeft(
                                            tabIndex = index,
                                            tabCount = AppTab.entries.size,
                                            capsuleVisible = showSourceCapsule && sourceCapsuleFocusRequester != null
                                        )
                                        if (targetKind == SourceCapsuleFocusLogic.TopLeftNavTarget.CAPSULE) {
                                            runCatching { sourceCapsuleFocusRequester?.requestFocus() }
                                        } else {
                                            dpadTargetTab = targetIdx
                                            onSelectTabByDpad(AppTab.entries[targetIdx])
                                            runCatching { tabFocusRequesters[targetIdx].requestFocus() }
                                        }
                                    }
                                    true
                                }
                                Key.DirectionRight -> {
                                    if (event.type == KeyEventType.KeyDown) {
                                        dpadTargetTab = nextIndex
                                        onSelectTabByDpad(AppTab.entries[nextIndex])
                                        runCatching { tabFocusRequesters[nextIndex].requestFocus() }
                                    }
                                    true
                                }
                                Key.DirectionDown -> {
                                    if (event.type == KeyEventType.KeyDown) onNavDown() else false
                                }
                                else -> false
                            }
                        }
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = {
                                focusedTabIndex = index
                                onSelectTab(tab)
                                runCatching { tabFocusRequesters[index].requestFocus() }
                            }
                        )
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = tab.label,
                        color = textColor,
                        fontWeight = when {
                            isFocusedTab -> FontWeight.Bold
                            isContentCurrent -> FontWeight.SemiBold
                            else -> FontWeight.Medium
                        },
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 15.5.sp,
                            shadow = if (isFocusedTab) navFocusedTextShadow else navTextShadow
                        )
                    )
                    Spacer(Modifier.height(5.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.height(3.5.dp)
                    ) {
                        if (barWidth > 0.dp && barHeight > 0.dp) {
                            Box(
                                modifier = Modifier
                                    .width(barWidth)
                                    .height(barHeight)
                                    .shadow(
                                        elevation = if (isFocusedTab) 6.dp else 0.dp,
                                        shape = CircleShape,
                                        clip = false,
                                        ambientColor = Color.Black.copy(alpha = 0.65f),
                                        spotColor = Color.Black.copy(alpha = 0.65f)
                                    )
                                    .clip(CircleShape)
                                    .background(barColor)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 精确按分钟边界刷新的 HH:mm 纯文字时钟（无旁置图标）。 */
@Composable
internal fun rememberMinuteClockText(): String {
    val fmt = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }
    var text by remember { mutableStateOf(fmt.format(java.util.Date())) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = System.currentTimeMillis()
            text = fmt.format(java.util.Date(now))
            val delayMs = (60_000L - (now % 60_000L)).coerceAtLeast(1_000L)
            kotlinx.coroutines.delay(delayMs)
        }
    }
    return text
}

/** 仅 BuildConfig.DEBUG 使用：多来源左上角 SourceCapsule 交互验证页（不污染生产数据）。 */
@Composable
private fun HomeSourceCapsuleShowcase() {
    val showcaseSources = remember {
        listOf(
            Source(id = "emby:showcase-1", type = SourceType.EMBY, name = "nya", serverId = "showcase-1"),
            Source(id = LOCAL_LIBRARY_SOURCE_ID, type = SourceType.LOCAL_QUARK, name = "自建片库"),
            Source(id = "emby:showcase-2", type = SourceType.EMBY, name = "远程家庭影音服务器超长名称测试", serverId = "showcase-2")
        )
    }
    var activeId by remember { mutableStateOf("emby:showcase-1") }
    val activeSource = showcaseSources.firstOrNull { it.id == activeId } ?: showcaseSources.first()
    var menuOpen by remember { mutableStateOf(false) }
    var isNavFocused by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("当前来源：${activeSource.name}") }
    val tabReqs = remember { AppTab.entries.map { FocusRequester() } }
    val capsuleReq = remember { FocusRequester() }
    val heroReq = remember { FocusRequester() }
    val navReq = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val backdrop = rememberLayerBackdrop {
        drawRect(ObsidianColors.Bg)
        drawContent()
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(250)
        runCatching { tabReqs[AppTab.LIBRARY.ordinal].requestFocus() }
    }

    QuarkBoxTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianColors.Bg)
                .statusBarsPadding()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF1A2436), Color(0xFF0B0E14), Color(0xFF06070A))
                        )
                    )
                    .layerBackdrop(backdrop)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 64.dp)
                ) {
                    Text(
                        text = activeSource.name,
                        color = Color.White,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = statusText,
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 16.sp
                    )
                }
            }

            TopNavigationBar(
                currentTab = AppTab.LIBRARY,
                onSelectTab = {},
                onNavDown = {
                    statusText = "焦点已下移到 Hero（模拟）"
                    runCatching { heroReq.requestFocus() }
                    true
                },
                navFocusRequester = navReq,
                tabFocusRequesters = tabReqs,
                isNavFocused = isNavFocused,
                onNavFocusChanged = { isNavFocused = it },
                backdrop = backdrop,
                alphaProvider = { 1f },
                navEnabled = true,
                showSourceCapsule = true,
                activeSource = activeSource,
                sourceCapsuleFocusRequester = capsuleReq,
                sourceMenuOpen = menuOpen,
                onOpenSourceMenu = { menuOpen = true },
                modifier = Modifier.align(Alignment.TopCenter)
            )

            // Dummy hero focus target
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .size(1.dp)
                    .focusRequester(heroReq)
            )

            if (menuOpen) {
                Box(modifier = Modifier.fillMaxSize().zIndex(30f)) {
                    com.quarkbox.app.ui.library.LibraryTheme {
                        val metrics = com.quarkbox.app.ui.library.LibraryTheme.metrics
                        SourceSwitcherMenuOverlay(
                            visible = true,
                            sources = showcaseSources,
                            activeSourceId = activeId,
                            anchorStartPadding = metrics.safeMarginH,
                            anchorTopPadding = 58.dp,
                            onSelectSource = { chosen ->
                                activeId = chosen.id
                                menuOpen = false
                                statusText = "已切换至：${chosen.name}（焦点已回导航）"
                                scope.launch {
                                    kotlinx.coroutines.delay(60)
                                    runCatching { tabReqs[AppTab.LIBRARY.ordinal].requestFocus() }
                                }
                            },
                            onManageSources = {
                                menuOpen = false
                                statusText = "点击了管理来源"
                                scope.launch {
                                    kotlinx.coroutines.delay(50)
                                    runCatching { capsuleReq.requestFocus() }
                                }
                            },
                            onDismiss = {
                                menuOpen = false
                                scope.launch {
                                    kotlinx.coroutines.delay(50)
                                    runCatching { capsuleReq.requestFocus() }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
