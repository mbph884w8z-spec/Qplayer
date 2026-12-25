package com.quarkbox.app.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.quarkbox.app.QuarkBoxApp
import com.quarkbox.app.data.AppConfig
import com.quarkbox.app.data.AppStore
import com.quarkbox.app.data.LOCAL_LIBRARY_SOURCE_ID
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.Netdisk115Client
import com.quarkbox.app.data.QuarkClient
import com.quarkbox.app.data.ScanProgressState
import com.quarkbox.app.data.ScanRoot
import com.quarkbox.app.data.SourceCredentialStore
import com.quarkbox.app.data.SourceRecord
import com.quarkbox.app.data.SourceRepository
import com.quarkbox.app.data.SourceType
import com.quarkbox.app.data.embySourceId
import com.quarkbox.app.data.parseSmbRecordId
import com.quarkbox.app.data.parseWebDavRecordId
import com.quarkbox.app.data.smbProviderKey
import com.quarkbox.app.data.sourceGridOrderRank
import com.quarkbox.app.data.webDavProviderKey
import com.quarkbox.app.ui.components.GlassToast
import com.quarkbox.app.ui.library.BlurredBackdrop
import com.quarkbox.app.ui.library.ContextMenuHeader
import com.quarkbox.app.ui.library.ContextMenuItem
import com.quarkbox.app.ui.library.ContextMenuOverlay
import com.quarkbox.app.ui.library.LibraryColors
import com.quarkbox.app.ui.library.LibraryConfirmDialog
import com.quarkbox.app.ui.library.LibraryDesignBase
import com.quarkbox.app.ui.library.LibraryMotion
import com.quarkbox.app.ui.library.LibraryTheme
import com.quarkbox.app.ui.library.PillButton
import com.quarkbox.app.ui.library.RenameSourceDialog
import com.quarkbox.app.ui.library.SourceAccountDialog
import com.quarkbox.app.ui.library.SourceBrandLogo
import com.quarkbox.app.ui.library.SyncStatusLogDialog
import com.quarkbox.app.ui.library.TvFocusCard
import com.quarkbox.app.ui.library.maskAccountName
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/* ============================================================
 * 资源库重构 · 第 2–3 步：tvOS 首页布局、焦点逻辑、卡片菜单与二次确认弹窗
 *
 * 严格遵循 Robinson 修订版 (2026-12-19)：
 *  - 无未识别胶囊与修复页（已取消）。
 *  - 未接入的来源不生成卡片、不占位；登录过期来源保留并显示 danger 色「登录已过期」。
 *  - 顶部导航右侧为纯文字 HH:mm 时钟（无旁置图标）。
 *  - 长按 OK（>=500ms）或菜单键弹出卡片菜单，底层原卡隐藏（零重影），浮起副本置于 scrim 之上。
 *  - 危险操作置底分隔，执行前弹二次确认且默认焦点在「取消」。
 *  - 关闭任何菜单/弹窗焦点精准回到原卡片。
 *  - 全部尺寸/颜色/动效来自 LibraryTheme，零魔法值、零实时模糊、零 API 31+ 未守卫调用。
 * ============================================================ */

/** 页面路由（已移除 Repair 路由） */
internal sealed interface RlRoute {
    data object Home : RlRoute
    data class Folders(val providerKey: String) : RlRoute
}

/** 菜单目标 */
internal sealed interface RlMenuTarget {
    data class Source(val card: RlHomeSourceCard) : RlMenuTarget
}

/** 弹窗目标 */
internal sealed interface RlActiveDialog {
    data class SyncLog(val card: RlHomeSourceCard) : RlActiveDialog
    data class Account(val card: RlHomeSourceCard) : RlActiveDialog
    data class Rename(val card: RlHomeSourceCard) : RlActiveDialog
    data class ConfirmDisconnect(val card: RlHomeSourceCard) : RlActiveDialog
    data class ConfirmRemoveExpired(val card: RlHomeSourceCard) : RlActiveDialog
}

/** 首页「存储来源」卡片展示模型（仅包含已接入或登录过期的来源） */
internal data class RlHomeSourceCard(
    val key: String,
    val sourceType: SourceType,
    val provider: String, // "quark" | "115" | "smb" | "webdav" | "emby"
    val defaultTitle: String,
    val title: String,
    val statusLabel: String,
    val statusTone: RlStatusTone,
    val capacity: RlCapacityInfo? = null,
    val subtitleFallback: String = "",
    val accountNickname: String = "",
    val connected: Boolean = true,
    val expired: Boolean = false,
    val recordId: String? = null
) {
    val isEmby: Boolean get() = sourceType == SourceType.EMBY
}

/** 统一网格槽位：各存储来源卡 + 末尾「添加来源」虚线卡 */
private sealed interface RlGridSlot {
    data class Source(val card: RlHomeSourceCard) : RlGridSlot
    data object AddSource : RlGridSlot

    val focusKey: String
        get() = when (this) {
            is Source -> card.key
            AddSource -> "source:__add__"
        }
}

/** 夸克真实剩余容量（供 ResourceLibraryFolders.kt 复用） */
internal fun rlQuarkRemaining(cfg: AppConfig): Pair<Float, String>? {
    val m = cfg.member ?: return null
    if (m.totalCapacity <= 0L) return null
    val rem = (m.totalCapacity - m.useCapacity).coerceAtLeast(0L)
    val frac = (rem.toFloat() / m.totalCapacity.toFloat()).coerceIn(0f, 1f)
    return frac to ("剩余 " + formatBytesRl(rem))
}

/** 生效的勾选目录（同 provider 下被祖先目录覆盖的子目录去重） */
internal fun rlEffectiveRoots(roots: List<ScanRoot>): List<ScanRoot> {
    val sorted = roots.sortedWith(compareBy({ it.provider }, { it.path.length }))
    val out = ArrayList<ScanRoot>()
    for (r in sorted) {
        val covered = out.any { p ->
            p.provider == r.provider && p.fid != r.fid &&
                (p.path == "/" || r.path == p.path || r.path.startsWith(p.path.trimEnd('/') + "/"))
        }
        if (!covered) out.add(r)
    }
    return out
}

/** 条目是否归属于某勾选目录（供 ResourceLibraryFolders.kt 复用） */
internal fun rlItemUnderRoot(item: MediaItem, root: ScanRoot): Boolean {
    if (!item.provider.equals(root.provider, ignoreCase = true)) return false
    val prefix = if (root.path == "/" || root.path.isBlank()) "/" else root.path.trimEnd('/') + "/"
    if (prefix == "/") return true
    if (item.files.isEmpty()) return item.sourcePath == root.path || item.sourcePath.startsWith(prefix)
    return item.files.any { f ->
        f.provider.equals(root.provider, ignoreCase = true) &&
            (f.path == root.path || f.path.startsWith(prefix))
    }
}

/** 某目录下直接存放（不在任何子文件夹内）的散落影片条目数 */
internal fun rlDirectLooseMediaCount(library: List<MediaItem>, provider: String, dirPath: String): Int {
    val normDir = if (dirPath.isBlank() || dirPath == "/") "/" else dirPath.trimEnd('/')
    val prefix = if (normDir == "/") "/" else "$normDir/"
    return library.count { item ->
        if (!item.provider.equals(provider, ignoreCase = true)) return@count false
        val paths = if (item.files.isEmpty()) listOfNotNull(item.sourcePath.takeIf { it.isNotBlank() })
        else item.files.filter { it.provider.equals(provider, ignoreCase = true) }.map { it.path }
        paths.any { p ->
            p.startsWith(prefix) && !p.removePrefix(prefix).contains('/')
        }
    }
}

/** 归属于已选目录的条目数 */
internal fun rlAttributedCount(library: List<MediaItem>, roots: List<ScanRoot>): Int =
    library.count { item -> roots.any { rlItemUnderRoot(item, it) } }

private fun buildHomeSources(
    config: AppConfig,
    quarkLoggedIn: Boolean,
    net115LoggedIn: Boolean
): List<RlHomeSourceCard> = buildList {
    val quarkRoots = config.scanRoots.filter { it.provider.equals("quark", true) }
    val net115Roots = config.scanRoots.filter { it.provider.equals("115", true) }

    // 夸克网盘：仅已登录，或登录过期但保留有已选目录时成卡
    val quarkAlias = config.sourceAliases[RlSourceKey.QUARK]?.takeIf { it.isNotBlank() }
    when {
        quarkLoggedIn -> add(
            RlHomeSourceCard(
                key = "source:quark",
                sourceType = SourceType.LOCAL_QUARK,
                provider = RlSourceKey.QUARK,
                defaultTitle = "夸克网盘",
                title = quarkAlias ?: "夸克网盘",
                statusLabel = "已连接",
                statusTone = RlStatusTone.SUCCESS,
                capacity = rlMemberCapacity(config.member),
                subtitleFallback = config.user?.nickname?.takeIf { it.isNotBlank() } ?: "已连接",
                accountNickname = config.user?.nickname.orEmpty(),
                connected = true
            )
        )
        quarkRoots.isNotEmpty() -> add(
            RlHomeSourceCard(
                key = "source:quark",
                sourceType = SourceType.LOCAL_QUARK,
                provider = RlSourceKey.QUARK,
                defaultTitle = "夸克网盘",
                title = quarkAlias ?: "夸克网盘",
                statusLabel = "登录已过期",
                statusTone = RlStatusTone.DANGER,
                subtitleFallback = "按确认键重新登录",
                accountNickname = config.user?.nickname.orEmpty(),
                connected = false,
                expired = true
            )
        )
    }

    // 115 网盘：仅已登录，或登录过期但保留有已选目录时成卡
    val n115Alias = config.sourceAliases[RlSourceKey.NET115]?.takeIf { it.isNotBlank() }
    when {
        net115LoggedIn -> add(
            RlHomeSourceCard(
                key = "source:115",
                sourceType = SourceType.LOCAL_115,
                provider = RlSourceKey.NET115,
                defaultTitle = "115 网盘",
                title = n115Alias ?: "115 网盘",
                statusLabel = "已连接",
                statusTone = RlStatusTone.SUCCESS,
                capacity = rlMemberCapacity(config.member115),
                subtitleFallback = config.user115?.nickname?.takeIf { it.isNotBlank() } ?: "在线",
                accountNickname = config.user115?.nickname.orEmpty(),
                connected = true
            )
        )
        net115Roots.isNotEmpty() -> add(
            RlHomeSourceCard(
                key = "source:115",
                sourceType = SourceType.LOCAL_115,
                provider = RlSourceKey.NET115,
                defaultTitle = "115 网盘",
                title = n115Alias ?: "115 网盘",
                statusLabel = "登录已过期",
                statusTone = RlStatusTone.DANGER,
                subtitleFallback = "按确认键重新登录",
                accountNickname = config.user115?.nickname.orEmpty(),
                connected = false,
                expired = true
            )
        )
    }

    // 仅展示已实际接入的 SMB / WebDAV / Emby 来源；未接入（pending）不生成卡片、不占位
    config.sources.filter {
        it.status.equals("connected", ignoreCase = true)
    }.forEach { rec: SourceRecord ->
        val sourceType = when (rec.type.lowercase()) {
            RlSourceKey.SMB -> SourceType.SMB
            RlSourceKey.WEBDAV -> SourceType.WEBDAV
            RlSourceKey.EMBY -> SourceType.EMBY
            else -> null
        } ?: return@forEach

        val defaultTitle = when (sourceType) {
            SourceType.WEBDAV -> "WebDAV"
            SourceType.EMBY -> "Emby"
            else -> "NAS 共享"
        }
        val addr = rec.host + if (rec.port > 0) ":${rec.port}" else ""
        add(
            RlHomeSourceCard(
                key = "source:rec:${rec.id}",
                sourceType = sourceType,
                provider = rec.type.lowercase(),
                defaultTitle = defaultTitle,
                title = rec.name.ifBlank { defaultTitle },
                statusLabel = if (sourceType == SourceType.EMBY) "Emby" else "已连接",
                statusTone = RlStatusTone.SUCCESS,
                subtitleFallback = addr,
                connected = true,
                recordId = rec.id
            )
        )
    }
}.sortedBy { sourceGridOrderRank(it.sourceType) }

/* ============================================================
 * 入口：ResourceLibraryScreen（AppTab.CLOUD 内容）
 * ============================================================ */
@Composable
fun ResourceLibraryScreen(
    store: AppStore,
    quarkClient: QuarkClient,
    netdisk115Client: Netdisk115Client,
    config: AppConfig,
    library: List<MediaItem>,
    scanState: ScanProgressState,
    quarkLoggedIn: Boolean,
    net115LoggedIn: Boolean,
    onSaveAndSync: (List<ScanRoot>, String) -> Boolean,
    onStartSync: (List<ScanRoot>, String) -> Unit,
    onForceRevalidateCategory: (List<ScanRoot>, String) -> Unit = { roots, cat -> onStartSync(roots, cat) },
    onDisconnectSource: (String) -> Unit = {},
    onCancelScan: () -> Unit,
    onLoginClick: (String) -> Unit,
    scanDoneMessage: String?,
    onScanToastShown: () -> Unit,
    onRequestNavFocus: () -> Unit,
    setNavDownAction: ((() -> Unit) -> Unit),
    onDrawerOpenChanged: (Boolean) -> Unit = {},
    onOpenCategoryWall: (String) -> Unit = {},
    initialRestoreFocusKey: String? = null,
    onInitialRestoreConsumed: () -> Unit = {},
    horizontalPadding: Dp = 28.dp,
    autoLandOnEnter: Boolean = true
) {
    val embyScope = rememberCoroutineScope()
    var toastMsg by remember { mutableStateOf<String?>(null) }
    var showAddSource by remember { mutableStateOf(false) }
    var addStep by remember { mutableStateOf(AddStep.LIST) }
    var addPresetType by remember { mutableStateOf(RlSourceKey.QUARK) }
    var addPresetRecordId by remember { mutableStateOf<String?>(null) }
    var drawerProvider by remember { mutableStateOf<String?>(null) }
    var managingEmbyRecordId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(drawerProvider, managingEmbyRecordId) {
        onDrawerOpenChanged(drawerProvider != null || managingEmbyRecordId != null)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onDrawerOpenChanged(false) }
    }
    var homeNavDown by remember { mutableStateOf<(() -> Unit)?>(null) }
    var contentHasFocus by remember { mutableStateOf(false) }
    var justSynced by remember { mutableStateOf(false) }
    var prevRunning by remember { mutableStateOf(scanState.running) }
    var homeLandTick by remember { mutableIntStateOf(0) }

    // 菜单 / 弹窗状态及焦点归还锚点
    var activeMenu by remember { mutableStateOf<RlMenuTarget?>(null) }
    var activeDialog by remember { mutableStateOf<RlActiveDialog?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                showAddSource = false
                activeMenu = null
                activeDialog = null
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var pendingRestoreKey by remember { mutableStateOf<String?>(null) }
    var restoreTick by remember { mutableIntStateOf(0) }
    val cardBounds = remember { mutableStateMapOf<String, Rect>() }

    // 从分类海报墙返回资源库时，精准恢复焦点到原分类卡片
    LaunchedEffect(initialRestoreFocusKey) {
        if (!initialRestoreFocusKey.isNullOrBlank()) {
            pendingRestoreKey = initialRestoreFocusKey
            restoreTick++
            onInitialRestoreConsumed()
        }
    }

    fun closeOverlayAndRestore(keyToRestore: String? = pendingRestoreKey) {
        activeMenu = null
        activeDialog = null
        if (keyToRestore != null) {
            pendingRestoreKey = keyToRestore
            restoreTick++
        }
    }

    LaunchedEffect(scanState.running, scanState.phase) {
        if (prevRunning && !scanState.running && scanState.phase == "done") {
            justSynced = true
            delay(LibraryMotion.SyncDoneFadeDurationMs)
            justSynced = false
        }
        prevRunning = scanState.running
    }

    LaunchedEffect(scanDoneMessage) {
        if (!scanDoneMessage.isNullOrBlank()) {
            toastMsg = scanDoneMessage
            onScanToastShown()
        }
    }
    LaunchedEffect(toastMsg) {
        if (toastMsg != null) {
            delay(2600L)
            toastMsg = null
        }
    }

    // 导航栏按 ↓ 落焦动作
    setNavDownAction {
        if (drawerProvider == null) homeNavDown?.invoke()
    }

    // 仅首页内容区无弹层/抽屉时拦截返回键回到顶部导航栏
    BackHandler(
        enabled = contentHasFocus && drawerProvider == null &&
            !showAddSource && activeMenu == null && activeDialog == null
    ) {
        onRequestNavFocus()
    }

    val sourceCards = remember(config, quarkLoggedIn, net115LoggedIn) {
        buildHomeSources(config, quarkLoggedIn, net115LoggedIn)
    }
    val heroBackdropModel = remember(library) {
        val candidate = library.firstOrNull { !it.meta?.backdropLocal.isNullOrBlank() || !it.meta?.backdropUrl.isNullOrBlank() }
            ?: library.firstOrNull { store.resolveBackdropModel(it) != null }
        candidate?.let { store.resolveBackdropModel(it) }
    }

    fun openAddDialog(type: String, step: AddStep, recordId: String? = null) {
        addPresetType = type
        addPresetRecordId = recordId
        addStep = step
        showAddSource = true
    }

    val anchoredKey: String? = when (val m = activeMenu) {
        is RlMenuTarget.Source -> m.card.key
        null -> null
    }

    LibraryTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LibraryColors.BgGradient)
        ) {
            ResourceLibraryHomeContent(
                backdropModel = heroBackdropModel,
                lastScanAt = config.lastScanAt,
                autoSyncEnabled = config.autoSync,
                scanState = scanState,
                justSynced = justSynced,
                sources = sourceCards,
                autoLandOnEnter = autoLandOnEnter && initialRestoreFocusKey == null && pendingRestoreKey == null,
                homeLandTick = homeLandTick,
                anchoredCardKey = anchoredKey,
                restoreFocusKey = pendingRestoreKey,
                restoreFocusTick = restoreTick,
                onRestoreConsumed = { pendingRestoreKey = null },
                onCardBoundsChanged = { key, rect -> cardBounds[key] = rect },
                onContentFocusChanged = { contentHasFocus = it },
                onRegisterNavDown = { homeNavDown = it },
                onRequestNavFocus = onRequestNavFocus,
                onSyncAll = {
                    if (!scanState.running) {
                        if (sourceCards.isEmpty()) {
                            openAddDialog(RlSourceKey.QUARK, AddStep.LIST)
                        } else {
                            onStartSync(config.scanRoots, "all")
                        }
                    }
                },
                onSourceClick = { src ->
                    when {
                        src.expired -> onLoginClick(src.provider)
                        src.isEmby && src.recordId != null -> {
                            pendingRestoreKey = src.key
                            managingEmbyRecordId = src.recordId
                        }
                        src.sourceType == SourceType.WEBDAV && src.recordId != null -> {
                            pendingRestoreKey = src.key
                            drawerProvider = webDavProviderKey(src.recordId)
                        }
                        src.sourceType == SourceType.SMB && src.recordId != null -> {
                            pendingRestoreKey = src.key
                            drawerProvider = smbProviderKey(src.recordId)
                        }
                        src.recordId != null -> openAddDialog(src.provider, AddStep.FORM, src.recordId)
                        src.provider == RlSourceKey.QUARK || src.provider == RlSourceKey.NET115 -> {
                            pendingRestoreKey = src.key
                            drawerProvider = src.provider
                        }
                    }
                },
                onSourceLongPress = { src ->
                    pendingRestoreKey = src.key
                    activeMenu = RlMenuTarget.Source(src)
                },
                onAddSourceClick = {
                    pendingRestoreKey = "source:__add__"
                    openAddDialog(RlSourceKey.QUARK, AddStep.LIST)
                }
            )

            // ==================== 右侧滑入文件夹抽屉（Miller Columns） ====================
            val activeDrawerProv = drawerProvider
            if (activeDrawerProv != null) {
                val davId = parseWebDavRecordId(activeDrawerProv)
                val smbId = parseSmbRecordId(activeDrawerProv)
                val drawerTitle = when {
                    davId != null -> config.sources.firstOrNull { it.id == davId }?.name?.ifBlank { "WebDAV" } ?: "WebDAV"
                    smbId != null -> config.sources.firstOrNull { it.id == smbId }?.name?.ifBlank { "SMB" } ?: "SMB"
                    activeDrawerProv == RlSourceKey.NET115 -> config.sourceAliases[RlSourceKey.NET115]?.takeIf { it.isNotBlank() } ?: "115 网盘"
                    activeDrawerProv == RlSourceKey.ALL -> if (!quarkLoggedIn && net115LoggedIn) "115 网盘" else "夸克网盘"
                    else -> config.sourceAliases[RlSourceKey.QUARK]?.takeIf { it.isNotBlank() } ?: "夸克网盘"
                }
                RlFolderDrawerOverlay(
                    providerKey = activeDrawerProv,
                    sourceDisplayTitle = drawerTitle,
                    config = config,
                    library = library,
                    quarkClient = quarkClient,
                    netdisk115Client = netdisk115Client,
                    quarkLoggedIn = quarkLoggedIn,
                    net115LoggedIn = net115LoggedIn,
                    store = store,
                    onSave = { mergedRoots, scanCategory ->
                        val ok = onSaveAndSync(mergedRoots, scanCategory)
                        if (ok) {
                            drawerProvider = null
                            restoreTick++
                        }
                        ok
                    },
                    onDismiss = {
                        drawerProvider = null
                        restoreTick++
                    },
                    onLoginClick = onLoginClick,
                    toastHost = { msg -> toastMsg = msg }
                )
            }

            // ==================== Emby 服务器管理页 ====================
            val activeEmbyRec = managingEmbyRecordId?.let { eid ->
                config.sources.firstOrNull { it.id == eid && it.type.equals("emby", true) }
            }
            if (activeEmbyRec != null) {
                EmbyManageOverlay(
                    record = activeEmbyRec,
                    store = store,
                    embyClient = QuarkBoxApp.instance.embyClient,
                    embyMediaRepository = QuarkBoxApp.instance.embyMediaRepository,
                    onEditRelogin = {
                        pendingRestoreKey = "source:rec:${activeEmbyRec.id}"
                        openAddDialog(RlSourceKey.EMBY, AddStep.FORM, activeEmbyRec.id)
                    },
                    onDeleted = {
                        managingEmbyRecordId = null
                        homeLandTick++
                    },
                    onDismiss = {
                        managingEmbyRecordId = null
                        restoreTick++
                    },
                    toastHost = { msg -> toastMsg = msg }
                )
            }

            // ==================== 卡片菜单（ContextMenuOverlay） ====================
            when (val m = activeMenu) {
                is RlMenuTarget.Source -> {
                    val src = m.card
                    val statusHeader = buildString {
                        append(src.statusLabel)
                        if (src.capacity != null) {
                            append(" · 剩余 ${formatBytesRl(src.capacity.remainingBytes)}")
                        }
                        if (src.accountNickname.isNotBlank()) {
                            append(" · 账号 ${maskAccountName(src.accountNickname)}")
                        }
                    }
                    val isWebDavCard = src.sourceType == SourceType.WEBDAV && src.recordId != null
                    val isSmbCard = src.sourceType == SourceType.SMB && src.recordId != null
                    val isEmbyCard = src.sourceType == SourceType.EMBY && src.recordId != null
                    val items = when {
                        src.expired -> listOf(
                            ContextMenuItem("relogin", "重新登录", Icons.Rounded.Refresh) {
                                closeOverlayAndRestore(src.key)
                                onLoginClick(src.provider)
                            },
                            ContextMenuItem("remove_source", "移除来源", Icons.Rounded.DeleteOutline, isDanger = true) {
                                activeMenu = null
                                activeDialog = RlActiveDialog.ConfirmRemoveExpired(src)
                            }
                        )
                        isEmbyCard -> {
                            val recId = src.recordId!!
                            listOf(
                                ContextMenuItem("emby_manage", "管理分区与连接", Icons.Rounded.FolderOpen) {
                                    activeMenu = null
                                    pendingRestoreKey = src.key
                                    managingEmbyRecordId = recId
                                },
                                ContextMenuItem("emby_edit", "编辑 / 重新登录", Icons.Rounded.Edit) {
                                    activeMenu = null
                                    pendingRestoreKey = src.key
                                    openAddDialog(RlSourceKey.EMBY, AddStep.FORM, recId)
                                },
                                ContextMenuItem("remove_source", "移除来源", Icons.Rounded.DeleteOutline, isDanger = true) {
                                    activeMenu = null
                                    activeDialog = RlActiveDialog.ConfirmRemoveExpired(src)
                                }
                            )
                        }
                        isWebDavCard || isSmbCard -> {
                            val recId = src.recordId!!
                            val provKey = if (isSmbCard) smbProviderKey(recId) else webDavProviderKey(recId)
                            val presetType = if (isSmbCard) RlSourceKey.SMB else RlSourceKey.WEBDAV
                            listOf(
                                ContextMenuItem("browse", "浏览并选择文件夹", Icons.Rounded.FolderOpen) {
                                    activeMenu = null
                                    pendingRestoreKey = src.key
                                    drawerProvider = provKey
                                },
                                ContextMenuItem("sync_source", "立即同步此来源", Icons.Rounded.Sync) {
                                    val rootsForProv = config.scanRoots.filter { it.provider.equals(provKey, true) }
                                    closeOverlayAndRestore(src.key)
                                    if (rootsForProv.isEmpty()) {
                                        toastMsg = "请先为「${src.title}」选择同步文件夹"
                                    } else {
                                        onStartSync(rootsForProv, "all")
                                    }
                                },
                                ContextMenuItem("edit_conn", "编辑连接信息", Icons.Rounded.Edit) {
                                    activeMenu = null
                                    pendingRestoreKey = src.key
                                    openAddDialog(presetType, AddStep.FORM, recId)
                                },
                                ContextMenuItem("remove_source", "移除来源", Icons.Rounded.DeleteOutline, isDanger = true) {
                                    activeMenu = null
                                    activeDialog = RlActiveDialog.ConfirmRemoveExpired(src)
                                }
                            )
                        }
                        else -> listOf(
                            ContextMenuItem("browse", "浏览并选择文件夹", Icons.Rounded.FolderOpen) {
                                activeMenu = null
                                pendingRestoreKey = src.key
                                drawerProvider = src.provider
                            },
                            ContextMenuItem("sync_source", "立即同步此来源", Icons.Rounded.Sync) {
                                val rootsForProv = config.scanRoots.filter { it.provider.equals(src.provider, true) }
                                closeOverlayAndRestore(src.key)
                                if (rootsForProv.isEmpty()) {
                                    toastMsg = "请先为「${src.title}」选择同步文件夹"
                                } else {
                                    onStartSync(rootsForProv, "all")
                                }
                            },
                            ContextMenuItem("sync_log", "同步状态与日志", Icons.Rounded.History) {
                                activeMenu = null
                                activeDialog = RlActiveDialog.SyncLog(src)
                            },
                            ContextMenuItem("account", "账号与登录", Icons.Rounded.AccountCircle) {
                                activeMenu = null
                                activeDialog = RlActiveDialog.Account(src)
                            },
                            ContextMenuItem("rename", "重命名", Icons.Rounded.Edit) {
                                activeMenu = null
                                activeDialog = RlActiveDialog.Rename(src)
                            },
                            ContextMenuItem("disconnect", "断开连接", Icons.Rounded.DeleteOutline, isDanger = true) {
                                activeMenu = null
                                activeDialog = RlActiveDialog.ConfirmDisconnect(src)
                            }
                        )
                    }
                    val isSyncingSource = scanState.running && src.connected
                    ContextMenuOverlay(
                        visible = true,
                        header = ContextMenuHeader(
                            title = src.title,
                            status = statusHeader,
                            providerIcon = src.provider
                        ),
                        items = items,
                        anchorBoundsInRoot = cardBounds[src.key],
                        onDismiss = { closeOverlayAndRestore(src.key) },
                        anchorOverlay = {
                            SourceCardBody(
                                card = src,
                                syncing = isSyncingSource,
                                syncFraction = if (isSyncingSource) scanState.rowProgressFraction else null
                            )
                        }
                    )
                }

                null -> {}
            }

            // ==================== 次级信息弹窗与二次确认弹窗 ====================
            when (val d = activeDialog) {
                is RlActiveDialog.SyncLog -> {
                    val src = d.card
                    val rootsForProv = config.scanRoots.filter { it.provider.equals(src.provider, true) }
                    val mediaCountForProv = library.count { it.provider.equals(src.provider, true) }
                    SyncStatusLogDialog(
                        visible = true,
                        sourceTitle = src.title,
                        provider = src.provider,
                        statusLabel = src.statusLabel,
                        relativeSyncText = rlFormatRelativeSyncTime(config.lastScanAt),
                        autoSyncEnabled = config.autoSync,
                        syncedFolders = rootsForProv.map { it.path.ifBlank { it.name } },
                        mediaCount = mediaCountForProv,
                        lastScanAt = config.lastScanAt,
                        syncLogs = config.syncLogs,
                        scanState = scanState,
                        onSyncNow = {
                            if (rootsForProv.isEmpty()) toastMsg = "请先勾选要同步的文件夹"
                            else onStartSync(rootsForProv, "all")
                        },
                        onDismiss = { closeOverlayAndRestore(src.key) }
                    )
                }

                is RlActiveDialog.Account -> {
                    val src = d.card
                    SourceAccountDialog(
                        visible = true,
                        sourceTitle = src.title,
                        provider = src.provider,
                        maskedAccount = maskAccountName(src.accountNickname),
                        statusLabel = src.statusLabel,
                        capacityText = src.capacity?.usageText,
                        capacityFraction = src.capacity?.usedFraction,
                        onRelogin = {
                            closeOverlayAndRestore(src.key)
                            onLoginClick(src.provider)
                        },
                        onDismiss = { closeOverlayAndRestore(src.key) }
                    )
                }

                is RlActiveDialog.Rename -> {
                    val src = d.card
                    RenameSourceDialog(
                        visible = true,
                        defaultTitle = src.defaultTitle,
                        currentName = config.sourceAliases[src.provider].orEmpty(),
                        onSave = { newName ->
                            store.updateConfig { cfg ->
                                val nextAliases = cfg.sourceAliases.toMutableMap()
                                if (newName.isBlank()) nextAliases.remove(src.provider)
                                else nextAliases[src.provider] = newName
                                cfg.copy(sourceAliases = nextAliases)
                            }
                            toastMsg = "已更新名称"
                            closeOverlayAndRestore(src.key)
                        },
                        onCancel = { closeOverlayAndRestore(src.key) }
                    )
                }

                is RlActiveDialog.ConfirmDisconnect -> {
                    val src = d.card
                    LibraryConfirmDialog(
                        visible = true,
                        title = "断开「${src.title}」？",
                        message = "断开后将清除本机登录凭据，已选文件夹会保留以便下次重新登录；不会删除网盘中的任何文件。",
                        confirmText = "断开连接",
                        cancelText = "取消",
                        isDanger = true,
                        onConfirm = {
                            onDisconnectSource(src.provider)
                            toastMsg = "已断开「${src.title}」"
                            closeOverlayAndRestore(src.key)
                        },
                        onCancel = { closeOverlayAndRestore(src.key) }
                    )
                }

                is RlActiveDialog.ConfirmRemoveExpired -> {
                    val src = d.card
                    LibraryConfirmDialog(
                        visible = true,
                        title = "移除「${src.title}」？",
                        message = "将从资源库移除该来源及其已选目录记录，不会删除网盘中的任何文件。",
                        confirmText = "移除来源",
                        cancelText = "取消",
                        isDanger = true,
                        onConfirm = {
                            val recId = src.recordId
                            if (recId != null && src.sourceType == SourceType.EMBY) {
                                SourceCredentialStore.removeEmbyToken(store.appContext, recId)
                                SourceCredentialStore.removePassword(store.appContext, recId)
                                SourceCredentialStore.removeCertFingerprint(store.appContext, recId)
                                QuarkBoxApp.instance.embyMediaRepository.clearServer(recId)
                                val targetSrcId = embySourceId(recId)
                                store.updateConfig { cfg ->
                                    cfg.copy(
                                        sources = cfg.sources.filterNot { it.id == recId },
                                        activeSourceId = if (cfg.activeSourceId == targetSrcId) {
                                            LOCAL_LIBRARY_SOURCE_ID
                                        } else cfg.activeSourceId
                                    )
                                }
                            } else if (recId != null && (src.sourceType == SourceType.WEBDAV || src.sourceType == SourceType.SMB)) {
                                val provKey = if (src.sourceType == SourceType.SMB) smbProviderKey(recId) else webDavProviderKey(recId)
                                SourceCredentialStore.removePassword(store.appContext, recId)
                                if (src.sourceType == SourceType.WEBDAV) {
                                    SourceCredentialStore.removeCertFingerprint(store.appContext, recId)
                                }
                                store.updateConfig { cfg ->
                                    cfg.copy(
                                        sources = cfg.sources.filterNot { it.id == recId },
                                        scanRoots = cfg.scanRoots.filterNot { it.provider.equals(provKey, true) }
                                    )
                                }
                            } else {
                                onDisconnectSource(src.provider)
                                store.updateConfig { cfg ->
                                    cfg.copy(scanRoots = cfg.scanRoots.filterNot { it.provider.equals(src.provider, true) })
                                }
                            }
                            toastMsg = "已移除「${src.title}」"
                            closeOverlayAndRestore(null)
                            homeLandTick++
                        },
                        onCancel = { closeOverlayAndRestore(src.key) }
                    )
                }

                null -> {}
            }

            // 页内深色玻璃提示
            toastMsg?.let { msg ->
                GlassToast(
                    message = msg,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = LibraryTheme.metrics.safeMarginTop)
                        .zIndex(40f)
                )
            }

            if (showAddSource) {
                RlAddSourceDialog(
                    initialStep = addStep,
                    presetType = addPresetType,
                    existingRecord = addPresetRecordId?.let { id -> config.sources.firstOrNull { it.id == id } },
                    quarkClient = quarkClient,
                    netdisk115Client = netdisk115Client,
                    store = store,
                    onClose = {
                        showAddSource = false
                        addStep = AddStep.LIST
                        if (pendingRestoreKey != null) restoreTick++ else homeLandTick++
                    },
                    onBackToList = { addStep = AddStep.LIST },
                    onLoginSuccess = { provider ->
                        showAddSource = false
                        addStep = AddStep.LIST
                        val key = if (provider == RlSourceKey.NET115) RlSourceKey.NET115 else RlSourceKey.QUARK
                        pendingRestoreKey = "source:$key"
                        drawerProvider = key
                    },
                    onPendingSaved = {
                        showAddSource = false
                        addStep = AddStep.LIST
                        if (pendingRestoreKey != null) restoreTick++ else homeLandTick++
                        toastMsg = "已保存来源"
                    },
                    onWebDavConnected = { recId ->
                        showAddSource = false
                        addStep = AddStep.LIST
                        pendingRestoreKey = "source:rec:$recId"
                        drawerProvider = webDavProviderKey(recId)
                        toastMsg = "WebDAV 已连接"
                    },
                    onSmbConnected = { recId ->
                        showAddSource = false
                        addStep = AddStep.LIST
                        pendingRestoreKey = "source:rec:$recId"
                        drawerProvider = smbProviderKey(recId)
                        toastMsg = "SMB 已连接"
                    },
                    onEmbyConnected = { recId ->
                        showAddSource = false
                        addStep = AddStep.LIST
                        pendingRestoreKey = "source:rec:$recId"
                        embyScope.launch {
                            QuarkBoxApp.instance.embyMediaRepository.loadServerCatalog(recId, forceRefresh = true)
                        }
                        restoreTick++
                        toastMsg = "Emby 已连接"
                    },
                    onDeleted = {
                        showAddSource = false
                        addStep = AddStep.LIST
                        managingEmbyRecordId = null
                        if (pendingRestoreKey != null) restoreTick++ else homeLandTick++
                    }
                )
            }
        }
    }
}

/* ============================================================
 * 核心资源库布局（单一多行网格，无统计数字块、无分类大卡区）
 * ============================================================ */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ResourceLibraryHomeContent(
    backdropModel: Any?,
    lastScanAt: Long,
    autoSyncEnabled: Boolean,
    scanState: ScanProgressState,
    justSynced: Boolean,
    sources: List<RlHomeSourceCard>,
    autoLandOnEnter: Boolean,
    homeLandTick: Int,
    anchoredCardKey: String? = null,
    restoreFocusKey: String? = null,
    restoreFocusTick: Int = 0,
    onRestoreConsumed: () -> Unit = {},
    onCardBoundsChanged: (String, Rect) -> Unit = { _, _ -> },
    onContentFocusChanged: (Boolean) -> Unit,
    onRegisterNavDown: (() -> Unit) -> Unit,
    onRequestNavFocus: () -> Unit,
    onSyncAll: () -> Unit,
    onSourceClick: (RlHomeSourceCard) -> Unit,
    onSourceLongPress: (RlHomeSourceCard) -> Unit,
    onAddSourceClick: () -> Unit
) {
    val metrics = LibraryTheme.metrics
    val scope = rememberCoroutineScope()
    val columnState = rememberLazyListState()

    val syncBtnReq = remember { FocusRequester() }
    val slotReqs = remember { mutableStateMapOf<String, FocusRequester>() }
    fun slotReq(key: String): FocusRequester = slotReqs.getOrPut(key) { FocusRequester() }

    val addSourceKey = "source:__add__"
    val isEmptySources = sources.isEmpty()
    val gridSlots = remember(sources) {
        buildList {
            sources.forEach { add(RlGridSlot.Source(it)) }
            add(RlGridSlot.AddSource)
        }
    }

    var lastSourceKey by remember { mutableStateOf(sources.firstOrNull()?.key ?: addSourceKey) }
    var gridHasFocus by remember { mutableStateOf(false) }

    val resolvedSourceKey = if (lastSourceKey == addSourceKey || sources.any { it.key == lastSourceKey }) {
        lastSourceKey
    } else {
        sources.firstOrNull()?.key ?: addSourceKey
    }

    val anchoredInGrid = anchoredCardKey != null && sources.any { it.key == anchoredCardKey }

    fun focusHero() {
        scope.launch { columnState.animateScrollToItem(0) }
        runCatching { syncBtnReq.requestFocus() }
    }

    val syncProgressLabel = when {
        scanState.phase == "metadata" && scanState.metadataTotal > 0 ->
            "正在同步 ${scanState.metadataDone} / ${scanState.metadataTotal}"
        (scanState.phase == "scanning" || scanState.phase == "parsing") && (scanState.dirsDone + scanState.dirsPending) > 0 ->
            "正在同步 ${scanState.dirsDone} / ${scanState.dirsDone + scanState.dirsPending}"
        else -> "正在同步…"
    }
    val syncBtnText = when {
        !scanState.running -> "立即同步"
        scanState.phase == "metadata" && scanState.metadataTotal > 0 ->
            "同步中 ${scanState.metadataDone}/${scanState.metadataTotal}"
        (scanState.phase == "scanning" || scanState.phase == "parsing") && (scanState.dirsDone + scanState.dirsPending) > 0 ->
            "同步中 ${scanState.dirsDone}/${scanState.dirsDone + scanState.dirsPending}"
        else -> "同步中…"
    }
    val baseAuxText = "${rlFormatRelativeSyncTime(lastScanAt)} · ${if (autoSyncEnabled) "自动同步已开启" else "自动同步已关闭"}"
    val auxLineText = when {
        scanState.running -> syncProgressLabel
        justSynced -> "已同步 · $baseAuxText"
        else -> baseAuxText
    }
    val auxLineColor = when {
        scanState.running -> LibraryColors.AccentInfo
        justSynced -> LibraryColors.Success
        else -> LibraryColors.TextSecondary
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(LibraryColors.BgGradient)
            .onFocusChanged { st ->
                val focusedNow = st.hasFocus
                onContentFocusChanged(focusedNow)
                if (!focusedNow && anchoredCardKey == null) gridHasFocus = false
            }
    ) {
        val availableWidthDp = (maxWidth - metrics.safeMarginH * 2).value.coerceAtLeast(metrics.sourceCardWidth.value)
        val gridCols = remember(availableWidthDp, metrics.sourceCardWidth, metrics.cardGap) {
            SourceRepository.computeGridColumns(
                availableWidthDp = availableWidthDp,
                cardWidthDp = metrics.sourceCardWidth.value,
                gapDp = metrics.cardGap.value
            )
        }
        val gridRows = remember(gridSlots, gridCols) { gridSlots.chunked(gridCols) }

        fun rowIndexOfKey(key: String): Int =
            gridRows.indexOfFirst { row -> row.any { it.focusKey == key } }.coerceAtLeast(0)

        fun focusSourceGrid() {
            val target = resolvedSourceKey
            val rowIdx = rowIndexOfKey(target)
            scope.launch { columnState.animateScrollToItem(rowIdx + 2) }
            runCatching { slotReq(target).requestFocus() }
        }

        onRegisterNavDown {
            if (isEmptySources) focusSourceGrid() else focusHero()
        }

        // 弹层或抽屉关闭后精准恢复焦点至原触发卡片
        LaunchedEffect(restoreFocusTick, gridRows) {
            if (restoreFocusTick == 0) return@LaunchedEffect
            val key = restoreFocusKey ?: return@LaunchedEffect
            val targetKey = if (key == addSourceKey || sources.any { it.key == key }) key else resolvedSourceKey
            lastSourceKey = targetKey
            val rowIdx = rowIndexOfKey(targetKey)
            runCatching { columnState.scrollToItem(rowIdx + 2) }
            repeat(12) {
                delay(48)
                if (runCatching { slotReq(targetKey).requestFocus() }.isSuccess) {
                    onRestoreConsumed()
                    return@LaunchedEffect
                }
            }
            onRestoreConsumed()
        }

        // 初始焦点：落在第一张来源卡片；无来源时落在「＋ 添加来源」
        var initialLanded by remember { mutableStateOf(false) }
        LaunchedEffect(homeLandTick, autoLandOnEnter, isEmptySources) {
            if (restoreFocusKey != null) return@LaunchedEffect
            if (!autoLandOnEnter && !initialLanded && homeLandTick == 0) return@LaunchedEffect
            if (initialLanded && homeLandTick == 0) return@LaunchedEffect
            initialLanded = true
            val targetKey = if (homeLandTick > 0) resolvedSourceKey else (sources.firstOrNull()?.key ?: addSourceKey)
            repeat(10) {
                delay(45)
                if (runCatching { slotReq(targetKey).requestFocus() }.isSuccess) {
                    return@LaunchedEffect
                }
            }
        }

        BlurredBackdrop(
            model = backdropModel,
            modifier = Modifier
                .fillMaxWidth()
                .height(metrics.heroHeight + metrics.topNavClearance)
        )

        LazyColumn(
            state = columnState,
            contentPadding = PaddingValues(bottom = metrics.safeMarginTop),
            modifier = Modifier.fillMaxSize()
        ) {
            // ==================== 1. 标题与「立即同步」（无统计数字块） ====================
            item(key = "hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = metrics.safeMarginH,
                            end = metrics.safeMarginH,
                            top = metrics.topNavClearance
                        )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = "资源库", style = metrics.heroTitleStyle)

                        if (!isEmptySources) {
                            PillButton(
                                text = syncBtnText,
                                onClick = onSyncAll,
                                primary = true,
                                syncing = scanState.running,
                                leadingIcon = if (scanState.running) null else Icons.Rounded.Sync,
                                focusRequester = syncBtnReq,
                                onFocused = { gridHasFocus = false },
                                onUp = {
                                    onRequestNavFocus()
                                    true
                                },
                                onDown = {
                                    focusSourceGrid()
                                    true
                                },
                                onLeft = { true },
                                onRight = { true }
                            )
                        }
                    }

                    if (!isEmptySources) {
                        Spacer(Modifier.height(metrics.heroAuxTopGap))
                        Text(
                            text = auxLineText,
                            style = metrics.auxStyle.copy(color = auxLineColor),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(metrics.rowGap))
                }
            }

            // ==================== 2. 区块标题 ====================
            item(key = "sources_header") {
                LibrarySectionHeader(
                    title = "存储来源",
                    modifier = Modifier
                        .padding(horizontal = metrics.safeMarginH)
                        .padding(bottom = metrics.sectionHeaderGap)
                )
            }

            // ==================== 3. 单一多行网格（夸克 → 115 → SMB → WebDAV → 各 Emby → + 添加来源） ====================
            itemsIndexed(
                items = gridRows,
                key = { rowIdx, _ -> "source_grid_row_$rowIdx" }
            ) { rowIdx, rowSlots ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(metrics.cardGap),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = metrics.safeMarginH,
                            vertical = metrics.cardGap / 2
                        )
                ) {
                    rowSlots.forEachIndexed { colIdx, slot ->
                        val moveLeft: () -> Boolean = {
                            if (colIdx > 0) {
                                val target = rowSlots[colIdx - 1].focusKey
                                runCatching { slotReq(target).requestFocus() }
                            }
                            true
                        }
                        val moveRight: () -> Boolean = {
                            if (colIdx < rowSlots.lastIndex) {
                                val target = rowSlots[colIdx + 1].focusKey
                                runCatching { slotReq(target).requestFocus() }
                            }
                            true
                        }
                        val moveUp: () -> Boolean = {
                            if (rowIdx > 0) {
                                val prevRow = gridRows[rowIdx - 1]
                                val target = prevRow[colIdx.coerceAtMost(prevRow.lastIndex)].focusKey
                                runCatching { slotReq(target).requestFocus() }
                            } else if (isEmptySources) {
                                onRequestNavFocus()
                            } else {
                                focusHero()
                            }
                            true
                        }
                        val moveDown: () -> Boolean = {
                            if (rowIdx < gridRows.lastIndex) {
                                val nextRow = gridRows[rowIdx + 1]
                                val target = nextRow[colIdx.coerceAtMost(nextRow.lastIndex)].focusKey
                                runCatching { slotReq(target).requestFocus() }
                            }
                            true
                        }

                        when (slot) {
                            is RlGridSlot.Source -> {
                                val src = slot.card
                                val isSyncingSource = scanState.running && src.connected && !src.isEmby
                                val isAnchored = anchoredCardKey == src.key
                                SourceItemCard(
                                    card = src,
                                    syncing = isSyncingSource,
                                    syncFraction = if (isSyncingSource) scanState.rowProgressFraction else null,
                                    rowHasFocus = gridHasFocus || anchoredInGrid,
                                    isAnchored = isAnchored,
                                    focusRequester = slotReq(src.key),
                                    onBoundsChanged = { rect -> onCardBoundsChanged(src.key, rect) },
                                    onFocused = {
                                        gridHasFocus = true
                                        lastSourceKey = src.key
                                        scope.launch { columnState.animateScrollToItem(rowIdx + 2) }
                                    },
                                    onClick = { onSourceClick(src) },
                                    onLongPress = { onSourceLongPress(src) },
                                    onLeft = moveLeft,
                                    onRight = moveRight,
                                    onUp = moveUp,
                                    onDown = moveDown
                                )
                            }

                            RlGridSlot.AddSource -> {
                                DashedAddCard(
                                    label = "添加来源",
                                    width = metrics.sourceCardWidth,
                                    height = metrics.sourceCardHeight,
                                    rowHasFocus = gridHasFocus || anchoredInGrid,
                                    focusRequester = slotReq(addSourceKey),
                                    onFocused = {
                                        gridHasFocus = true
                                        lastSourceKey = addSourceKey
                                        scope.launch { columnState.animateScrollToItem(rowIdx + 2) }
                                    },
                                    onClick = onAddSourceClick,
                                    onLeft = moveLeft,
                                    onRight = moveRight,
                                    onUp = moveUp,
                                    onDown = moveDown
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
private fun LibrarySectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    val metrics = LibraryTheme.metrics
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(metrics.sectionLineGap),
        modifier = modifier.fillMaxWidth()
    ) {
        Text(text = title, style = metrics.sectionTitleStyle, maxLines = 1)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(metrics.hairlineWidth)
                .background(LibraryColors.Hairline)
        )
    }
}

@Composable
private fun SourceItemCard(
    card: RlHomeSourceCard,
    syncing: Boolean,
    syncFraction: Float?,
    rowHasFocus: Boolean,
    isAnchored: Boolean,
    focusRequester: FocusRequester,
    onBoundsChanged: (Rect) -> Unit,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onLeft: () -> Boolean,
    onRight: () -> Boolean,
    onUp: () -> Boolean,
    onDown: () -> Boolean
) {
    val metrics = LibraryTheme.metrics
    TvFocusCard(
        onClick = onClick,
        onLongPress = onLongPress,
        rowHasFocus = rowHasFocus,
        forceFocusedVisual = isAnchored,
        hideWhileAnchored = isAnchored,
        focusRequester = focusRequester,
        onFocused = onFocused,
        onLeft = onLeft,
        onRight = onRight,
        onUp = onUp,
        onDown = onDown,
        modifier = Modifier
            .size(metrics.sourceCardWidth, metrics.sourceCardHeight)
            .onGloballyPositioned { onBoundsChanged(it.boundsInRoot()) }
    ) {
        SourceCardBody(card = card, syncing = syncing, syncFraction = syncFraction)
    }
}

@Composable
private fun SourceCardBody(
    card: RlHomeSourceCard,
    syncing: Boolean,
    syncFraction: Float?
) {
    val metrics = LibraryTheme.metrics
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .padding(metrics.cardPadding)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                SourceBrandLogo(provider = card.provider, size = metrics.logoCardSize)
                StatusPillBadge(
                    label = card.statusLabel,
                    tone = card.statusTone,
                    showDot = card.isEmby
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(metrics.itemGapSm / 2)) {
                Text(
                    text = card.title,
                    style = metrics.cardTitleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (card.capacity != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(metrics.capacityBarHeight)
                            .clip(RoundedCornerShape(50))
                            .background(LibraryColors.ProgressTrack)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(card.capacity.usedFraction.coerceAtLeast(0.04f))
                                .height(metrics.capacityBarHeight)
                                .clip(RoundedCornerShape(50))
                                .background(LibraryColors.AccentInfo)
                        )
                    }
                    Text(
                        text = card.capacity.usageText,
                        style = metrics.auxStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (card.subtitleFallback.isNotBlank()) {
                    Text(
                        text = card.subtitleFallback,
                        style = metrics.auxStyle.copy(
                            color = if (card.expired) LibraryColors.Danger else LibraryColors.TextSecondary
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (syncing) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(metrics.syncProgressBarHeight)
                    .background(LibraryColors.ProgressTrack)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(syncFraction?.coerceIn(0.08f, 1f) ?: 0.35f)
                        .height(metrics.syncProgressBarHeight)
                        .background(LibraryColors.AccentInfo)
                )
            }
        }
    }
}

@Composable
private fun DashedAddCard(
    label: String,
    width: Dp,
    height: Dp,
    rowHasFocus: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLeft: () -> Boolean,
    onRight: () -> Boolean,
    onUp: () -> Boolean,
    onDown: () -> Boolean
) {
    val metrics = LibraryTheme.metrics
    TvFocusCard(
        onClick = onClick,
        rowHasFocus = rowHasFocus,
        focusRequester = focusRequester,
        onFocused = onFocused,
        onLeft = onLeft,
        onRight = onRight,
        onUp = onUp,
        onDown = onDown,
        backgroundColor = LibraryColors.Surface.copy(alpha = 0.45f),
        drawHairlineBorder = false,
        dashedBorder = true,
        modifier = Modifier.size(width, height)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = label,
                tint = LibraryColors.TextPrimary,
                modifier = Modifier.size(metrics.addCardPlusSize)
            )
            Spacer(Modifier.width(metrics.itemGapSm))
            Text(
                text = label,
                style = metrics.cardTitleStyle,
                maxLines = 1
            )
        }
    }
}

/* ============================================================
 * Debug 空态展示（供 Step 2 验收截图使用，无需清空模拟器登录态）
 * ============================================================ */
@Composable
fun LibraryStep2EmptyShowcase() {
    LibraryTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            ResourceLibraryHomeContent(
                backdropModel = null,
                lastScanAt = 0L,
                autoSyncEnabled = true,
                scanState = ScanProgressState(),
                justSynced = false,
                sources = emptyList(),
                autoLandOnEnter = true,
                homeLandTick = 0,
                onContentFocusChanged = {},
                onRegisterNavDown = {},
                onRequestNavFocus = {},
                onSyncAll = {},
                onSourceClick = {},
                onSourceLongPress = {},
                onAddSourceClick = {}
            )
            val metrics = LibraryTheme.metrics
            val clockText = com.quarkbox.app.rememberMinuteClockText()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = metrics.safeMarginH, vertical = metrics.dp(LibraryDesignBase.NavTopPaddingDp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(50))
                        .background(LibraryColors.Surface)
                        .border(metrics.hairlineWidth, LibraryColors.Hairline, RoundedCornerShape(50))
                        .padding(
                            horizontal = metrics.dp(LibraryDesignBase.NavOuterPaddingHDp),
                            vertical = metrics.dp(LibraryDesignBase.NavOuterPaddingVDp)
                        )
                ) {
                    listOf("片库", "资源库", "搜索", "设置").forEach { tab ->
                        val active = tab == "资源库"
                        Text(
                            text = tab,
                            style = metrics.bodyMediumStyle.copy(
                                color = if (active) LibraryColors.OnLight else LibraryColors.TextPrimary,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (active) LibraryColors.AccentLight else LibraryColors.Transparent)
                                .padding(
                                    horizontal = metrics.dp(LibraryDesignBase.NavPillPaddingHDp),
                                    vertical = metrics.dp(LibraryDesignBase.NavPillPaddingVDp)
                                )
                        )
                    }
                }
                Text(
                    text = clockText,
                    style = metrics.clockTextStyle,
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }
        }
    }
}

/* ============================================================
 * Previews
 * ============================================================ */
@Preview(widthDp = 960, heightDp = 540, showBackground = true, backgroundColor = 0xFF0A0A0C)
@Composable
private fun ResourceLibraryHomePreview() {
    LibraryTheme {
        val sampleSources = listOf(
            RlHomeSourceCard(
                key = "source:quark",
                sourceType = SourceType.LOCAL_QUARK,
                provider = RlSourceKey.QUARK,
                defaultTitle = "夸克网盘",
                title = "夸克网盘",
                statusLabel = "已连接",
                statusTone = RlStatusTone.SUCCESS,
                capacity = RlCapacityInfo(0.53f, 2_800_000_000_000L, "3.20 TB / 6.00 TB")
            )
        )
        ResourceLibraryHomeContent(
            backdropModel = null,
            lastScanAt = System.currentTimeMillis() - 120_000L,
            autoSyncEnabled = true,
            scanState = ScanProgressState(),
            justSynced = false,
            sources = sampleSources,
            autoLandOnEnter = false,
            homeLandTick = 0,
            onContentFocusChanged = {},
            onRegisterNavDown = {},
            onRequestNavFocus = {},
            onSyncAll = {},
            onSourceClick = {},
            onSourceLongPress = {},
            onAddSourceClick = {}
        )
    }
}

@Preview(widthDp = 960, heightDp = 540, showBackground = true, backgroundColor = 0xFF0A0A0C)
@Composable
private fun ResourceLibraryConfirmDialogPreview() {
    LibraryTheme {
        Box(modifier = Modifier.fillMaxSize().background(LibraryColors.BgGradient)) {
            LibraryConfirmDialog(
                visible = true,
                title = "移除「电影」分类条目？",
                message = "仅从媒体库移除该分类下 20 部影视记录，不删除网盘文件。",
                confirmText = "移除此分类",
                cancelText = "取消",
                isDanger = true,
                onConfirm = {},
                onCancel = {}
            )
        }
    }
}
