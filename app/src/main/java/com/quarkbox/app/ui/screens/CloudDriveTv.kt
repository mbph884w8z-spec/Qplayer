package com.quarkbox.app.ui.screens

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import com.quarkbox.app.ui.components.AppPillButton
import com.quarkbox.app.ui.components.GlassToast
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.quarkbox.app.BuildConfig
import com.quarkbox.app.data.Netdisk115AuthException
import com.quarkbox.app.data.Netdisk115Client
import com.quarkbox.app.data.QuarkAuthException
import com.quarkbox.app.data.QuarkClient
import com.quarkbox.app.data.ScanRoot
import com.quarkbox.app.data.formatFileSize
import com.quarkbox.app.ui.theme.ObsidianColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/* ============================================================
 * H10：网盘页接真实目录数据（夸克 / 115 客户端直连）。
 *
 * 真实数据（H10 负责人指示）：
 *  - 目录加载走 QuarkClient.listDir / Netdisk115Client.listDir，
 *    七种状态全部由真实数据源驱动：未登录（真实登录入口，弹 QuarkLoginDialog）、
 *    加载中 / 空目录 / 加载失败（可重试）为真实网络结果；
 *    同步中 / 同步完成 / 同步失败由 onSaveAndSync 的真实结果驱动
 *    （写 scanRoots 配置 + 启动片库扫描）。
 *  - 登录态失效（QuarkAuthException / Netdisk115AuthException）转未登录态。
 *  - 旧页面 CloudBrowserScreen 保留未删（真实目录验收通过前作回退）。
 *
 * 焦点行为（H10 调整）：
 *  - 取消「进入 tab 自动落焦抢焦点」：穿越到网盘页焦点停在导航栏，
 *    按「下」经 contentFocusRequester 显式进列表；页内 OK 进入目录 /
 *    BACK 回上级仍会自动落焦回第一行（仅页内动作触发，不抢导航）。
 *  - 400ms 守卫随之移除：行交互只处理 KeyDown（KeyUp 一律不动作），
 *    幻点击根源（clickable 的 KeyUp 激活 + 程序落焦与在途按键相撞）已消除；
 *    落焦后 ~200ms 的快速连按 OK 不再被吞。
 *  - 未登录 / 加载失败时保存按钮禁用置灰，焦点自动落到「去登录 / 重试」。
 *
 * 视觉修复（H10）：
 *  - 页头（标题+胶囊+面包屑）加不透明底：滚动内容不再从悬浮导航胶囊
 *    后面透出；面包屑超长时中间省略、保留首尾。
 *
 * Debug 红键注入保留（仅 debug 包编译进按键路径，release 不受影响）。
 * ============================================================ */

/** 展示用条目（带相对盘根的完整路径，供父子去重判定；目录附更新时间） */
private data class CloudEntryView(
    val fid: String,
    val name: String,
    val isDir: Boolean,
    val size: Long,
    val path: String,
    val updatedAt: Long = 0L
)

/** 目录页加载状态 */
private sealed interface CloudLoad {
    data object Loading : CloudLoad
    data object NeedsLogin : CloudLoad
    data class Error(val message: String) : CloudLoad
    data class Ready(val entries: List<CloudEntryView>) : CloudLoad
}

/** 保存同步状态 */
private enum class SyncState { Idle, Syncing }

/** Debug 构建的预览态注入（红键循环；release 包不编译进按键路径） */
private enum class DebugForce { LOGIN_LOCKED, LOADING, LOAD_ERROR, SYNCING, SYNC_FAILED }

/** 选中同步目录 ↔ 扁平字符串列表（Bundle 友好）互转 */
private fun encodeRoots(list: List<ScanRoot>): ArrayList<String> =
    ArrayList(list.flatMap { listOf(it.fid, it.name, it.path, it.provider) })

private fun decodeRoots(flat: List<String>): List<ScanRoot> =
    if (flat.size < 4 || flat.size % 4 != 0) emptyList()
    else flat.chunked(4).map { ScanRoot(fid = it[0], name = it[1], path = it[2], provider = it[3]) }

/** 目录更新时间格式化（夸克秒级 / 115 毫秒级，统一判别） */
private fun formatUpdateDate(ts: Long): String {
    if (ts <= 0L) return ""
    val ms = if (ts > 1_000_000_000_000L) ts else ts * 1000L
    return runCatching {
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(ms))
    }.getOrDefault("")
}

@Composable
fun CloudDriveTvScreen(
    quarkClient: QuarkClient,
    netdisk115Client: Netdisk115Client,
    quarkLoggedIn: Boolean,
    net115LoggedIn: Boolean,
    // 已保存的同步目录（config.scanRoots），作为选中态初值
    savedRoots: List<ScanRoot>,
    // 真实保存 + 启动片库同步；返回是否成功（写配置 + 触发扫描）
    onSaveAndSync: (List<ScanRoot>) -> Boolean,
    // 真实登录入口（弹 QuarkLoginDialog，参数为 "quark" / "115"）
    onLoginClick: (String) -> Unit,
    // H11 修复②：扫描完成消息走页内深色玻璃提示（网盘页可见时 MainActivity 不发全局提示，
    // 两者不同时出现）；非空消息变化即弹出一次
    scanDoneMessage: String? = null,
    // 页内玻璃提示弹出后回调消费（一次性：重进 tab 不复弹）
    onScanToastShown: () -> Unit = {},
    // 导航栏按「下」显式进列表的锚点（MainActivity 持有）
    contentFocusRequester: FocusRequester? = null,
    horizontalPadding: Dp = 48.dp
) {
    val scope = rememberCoroutineScope()
    // 初始盘：两盘都未登录默认夸克；仅 115 登录则默认 115
    var activeProvider by remember(quarkLoggedIn, net115LoggedIn) {
        mutableStateOf(if (!quarkLoggedIn && net115LoggedIn) "115" else "quark")
    }
    val providerLoggedIn = if (activeProvider == "115") net115LoggedIn else quarkLoggedIn

    // 面包屑（fid 链 + 名称），每盘独立回根
    val breadcrumbs = remember(activeProvider) {
        mutableStateOf(listOf(ScanRoot("0", if (activeProvider == "115") "115 全部文件" else "夸克全部文件", "/", activeProvider)))
    }

    // 选中同步目录：跨页保留（rememberSaveable 存扁平字符串列表），
    // 初值取已保存配置；切换 tab 后选中不丢
    var selectedFlat by rememberSaveable {
        mutableStateOf(encodeRoots(savedRoots))
    }
    val selectedRoots: List<ScanRoot> by derivedStateOf { decodeRoots(selectedFlat) }
    fun writeSelectedRoots(list: List<ScanRoot>) {
        selectedFlat = encodeRoots(list)
    }

    // 页脚一次性操作提示之外的瞬时反馈
    var statusMsg by remember { mutableStateOf<String?>(null) }
    // 深色玻璃提示（保存反馈等；悬于页脚上方，不遮保存按钮）
    var toastMsg by remember { mutableStateOf<String?>(null) }
    var load by remember { mutableStateOf<CloudLoad>(CloudLoad.Loading) }
    var syncState by remember { mutableStateOf(SyncState.Idle) }
    var debugForce by remember { mutableStateOf<DebugForce?>(null) }
    var retryTick by remember { mutableStateOf(0) }
    var syncTick by remember { mutableStateOf(0) }

    val currentDir = breadcrumbs.value.last()
    val readyEntries = (load as? CloudLoad.Ready)?.entries ?: emptyList()
    val currentDirSelected = selectedRoots.any { it.provider == activeProvider && it.fid == currentDir.fid }
    val selectedCount = selectedRoots.size

    // ---- 父子去重判定（规则不变，跨盘分别计算）----
    fun isCoveredByAncestor(entry: CloudEntryView): Boolean = selectedRoots.any { r ->
        r.provider == activeProvider &&
            entry.path != r.path &&
            entry.path.startsWith(r.path.trimEnd('/') + "/")
    }
    fun coveringAncestorName(entry: CloudEntryView): String? = selectedRoots.firstOrNull { r ->
        r.provider == activeProvider &&
            entry.path != r.path &&
            entry.path.startsWith(r.path.trimEnd('/') + "/")
    }?.name

    fun toggle(entry: CloudEntryView) {
        val exists = selectedRoots.any { it.provider == activeProvider && it.fid == entry.fid }
        if (exists) {
            // 取消选中；被吸收过的子目录不自动恢复（规则第 3 条）
            writeSelectedRoots(selectedRoots.filterNot { it.provider == activeProvider && it.fid == entry.fid })
            statusMsg = "已取消：${entry.name}"
        } else {
            // 先子后父：子目录选择被父目录吸收（规则第 2 条）
            val prefix = entry.path.trimEnd('/') + "/"
            val absorbed = selectedRoots.filter {
                it.provider == activeProvider && it.path != entry.path && it.path.startsWith(prefix)
            }
            writeSelectedRoots(
                selectedRoots.filter { it !in absorbed } +
                    ScanRoot(entry.fid, entry.name, entry.path, activeProvider)
            )
            statusMsg = if (absorbed.isEmpty()) "已选中：${entry.name}"
            else "已选中：${entry.name}（吸收了 ${absorbed.size} 个子目录选择）"
        }
    }

    // H11 修复③：空目录 OK 不再自动加入选择——进入空目录后落焦在「选择当前目录」行，
    // 紧接着的 OK 以前会误把空目录勾进选择（表现为“进目录 OK 变勾选”）。
    // 现在空目录只允许取消勾选（历史遗留选中仍可撤），不允许新增。
    fun toggleCurrentDir() {
        val currentDirEmpty = (load as? CloudLoad.Ready)?.entries?.isEmpty() == true
        if (currentDirEmpty && !currentDirSelected) {
            statusMsg = "空目录没有可同步的内容，无需勾选"
            return
        }
        toggle(
            CloudEntryView(
                fid = currentDir.fid,
                name = currentDir.name,
                isDir = true,
                size = 0L,
                path = currentDir.path
            )
        )
    }

    // ---- 目录加载（真实数据源：夸克 / 115 客户端；登录失效转未登录态）----
    LaunchedEffect(activeProvider, currentDir.fid, retryTick, providerLoggedIn) {
        // Debug 注入态优先（仅 debug 包可达）
        when (debugForce) {
            DebugForce.LOADING -> { load = CloudLoad.Loading; return@LaunchedEffect }
            DebugForce.LOGIN_LOCKED -> { load = CloudLoad.NeedsLogin; return@LaunchedEffect }
            DebugForce.LOAD_ERROR -> { load = CloudLoad.Error("模拟：目录加载失败"); return@LaunchedEffect }
            else -> {}
        }
        if (!providerLoggedIn) {
            load = CloudLoad.NeedsLogin
            return@LaunchedEffect
        }
        load = CloudLoad.Loading
        val result = runCatching {
            if (activeProvider == "115") {
                netdisk115Client.listDir(currentDir.fid)
            } else {
                quarkClient.listDir(currentDir.fid)
            }
        }
        load = result.fold(
            onSuccess = { list ->
                val prefix = if (currentDir.path == "/") "" else currentDir.path.trimEnd('/')
                CloudLoad.Ready(list.map {
                    CloudEntryView(
                        fid = it.fid,
                        name = it.name,
                        isDir = it.isDir,
                        size = it.size,
                        path = "$prefix/${it.name}",
                        updatedAt = it.updatedAt
                    )
                })
            },
            onFailure = { e ->
                when (e) {
                    is QuarkAuthException, is Netdisk115AuthException -> CloudLoad.NeedsLogin
                    else -> CloudLoad.Error(e.message ?: "目录加载失败，请检查网络后重试")
                }
            }
        )
    }

    // 页内自动落焦：仅在「页内动作」（OK 进入目录 / BACK 回上级）后把焦点
    // 送回第一行。进入 tab / 切盘不触发——穿越 tab 焦点停导航栏，按「下」进列表。
    // 守卫窗已随自动落焦取消一并移除：行交互只处理 KeyDown，KeyUp 不再产生
    // 幻点击，落焦后 ~200ms 的快速连按 OK 不会被吞。
    // H9 可达性保留：第一行按「上」显式落当前盘胶囊（几何搜索会被导航栏截走）
    val activeChipFocus = remember { FocusRequester() }
    val readyLoad = load as? CloudLoad.Ready
    val hideSelectCurrentForEmpty = readyLoad != null && readyLoad.entries.isEmpty() && !currentDirSelected

    var pendingLand by remember { mutableStateOf(false) }
    var listHasFocus by remember { mutableStateOf(false) }
    val firstRowFocus = remember { FocusRequester() }
    LaunchedEffect(load, activeProvider, currentDir.fid) {
        if (!pendingLand) return@LaunchedEffect
        val ready = load as? CloudLoad.Ready ?: return@LaunchedEffect
        if (listHasFocus) { // 用户在加载间隙已自行导航：放弃落焦，不抢焦点
            pendingLand = false
            return@LaunchedEffect
        }
        val targetFocus = if (ready.entries.isEmpty() && !currentDirSelected) {
            activeChipFocus
        } else {
            firstRowFocus
        }
        repeat(15) {
            delay(100)
            if (listHasFocus) { pendingLand = false; return@LaunchedEffect }
            if (runCatching { targetFocus.requestFocus() }.isSuccess) {
                pendingLand = false
                return@LaunchedEffect
            }
        }
    }

    // 未登录 / 加载失败：焦点显式落到「去登录 / 重试」按钮（不许假聚焦纯白）
    val loginActionFocus = remember { FocusRequester() }
    val retryActionFocus = remember { FocusRequester() }
    LaunchedEffect(load) {
        val target = when (load) {
            is CloudLoad.NeedsLogin -> loginActionFocus
            is CloudLoad.Error -> retryActionFocus
            else -> null
        } ?: return@LaunchedEffect
        delay(400)
        repeat(12) {
            delay(120)
            if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    // 保存 → 真实同步：写 scanRoots 配置 + 启动片库扫描（onSaveAndSync 返回真实结果）
    LaunchedEffect(syncTick) {
        if (syncTick == 0) return@LaunchedEffect
        delay(900) // 给「同步中」状态可感知的时间（扫描在后台进行）
        when (debugForce) {
            DebugForce.SYNCING -> return@LaunchedEffect // 保持「同步中」预览
            DebugForce.SYNC_FAILED -> {
                syncState = SyncState.Idle
                toastMsg = "同步失败 · 请稍后重试（debug 注入）"
            }
            else -> {
                val ok = onSaveAndSync(selectedRoots.toList())
                syncState = SyncState.Idle
                toastMsg = if (ok) "已保存 $selectedCount 个目录，片库同步已开始"
                else "同步失败 · 保存未生效，请重试"
            }
        }
    }

    // 玻璃提示自动消失
    LaunchedEffect(toastMsg) {
        if (toastMsg != null) {
            delay(2400)
            toastMsg = null
        }
    }

    // 扫描完成（真实同步的收尾）：页内深色玻璃提示，替代全局浅色 Snackbar；
    // 弹出即回调消费（一次性，重进 tab 不复弹）
    LaunchedEffect(scanDoneMessage) {
        if (!scanDoneMessage.isNullOrBlank()) {
            toastMsg = scanDoneMessage
            onScanToastShown()
        }
    }

    // BACK：非根目录时返回上级目录；根目录时不拦截，交给全局（回片库/退出）
    BackHandler(enabled = breadcrumbs.value.size > 1) {
        if (breadcrumbs.value.size > 1) {
            breadcrumbs.value = breadcrumbs.value.dropLast(1)
            pendingLand = true
            statusMsg = "返回上级目录"
        }
    }

    // Debug 红键循环注入预览态（release 包不进按键路径）；切换时重置同步状态，
    // 避免停留在「同步中」预览态出不去
    fun cycleDebugForce() {
        val order = listOf(
            DebugForce.LOGIN_LOCKED, DebugForce.LOADING, DebugForce.LOAD_ERROR,
            DebugForce.SYNCING, DebugForce.SYNC_FAILED, null
        )
        val next = order[(order.indexOf(debugForce) + 1) % order.size]
        debugForce = next
        syncState = SyncState.Idle
        retryTick++ // 触发重新加载
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (BuildConfig.DEBUG) Modifier.onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        event.key == Key(KeyEvent.KEYCODE_PROG_RED)
                    ) {
                        cycleDebugForce()
                        true
                    } else false
                } else Modifier
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
        // ---- 页头（不透明底：滚动内容不会从悬浮导航胶囊后面透出；第二行面包屑整体位于胶囊下沿之下）----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ObsidianColors.Surface)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = horizontalPadding, end = horizontalPadding, top = 10.dp, bottom = 8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "资源库",
                        color = ObsidianColors.TextPrimary,
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "选择要同步到片库的影视文件夹",
                        color = ObsidianColors.TextMuted,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Spacer(Modifier.width(12.dp))
                ProviderChip(
                    label = "夸克网盘",
                    isActive = activeProvider == "quark",
                    isConnected = quarkLoggedIn,
                    modifier = if (activeProvider == "quark") {
                        Modifier
                            .focusRequester(activeChipFocus)
                            .then(
                                if (hideSelectCurrentForEmpty && contentFocusRequester != null) {
                                    Modifier.focusRequester(contentFocusRequester)
                                } else Modifier
                            )
                    } else Modifier,
                    onClick = {
                        if (activeProvider != "quark") {
                            activeProvider = "quark"
                            statusMsg = "已切换到夸克网盘（当前盘）"
                        }
                    }
                )
                Spacer(Modifier.width(8.dp))
                ProviderChip(
                    label = "115 网盘",
                    isActive = activeProvider == "115",
                    isConnected = net115LoggedIn,
                    modifier = if (activeProvider == "115") {
                        Modifier
                            .focusRequester(activeChipFocus)
                            .then(
                                if (hideSelectCurrentForEmpty && contentFocusRequester != null) {
                                    Modifier.focusRequester(contentFocusRequester)
                                } else Modifier
                            )
                    } else Modifier,
                    onClick = {
                        if (activeProvider != "115") {
                            activeProvider = "115"
                            statusMsg = "已切换到 115 网盘（当前盘）"
                        }
                    }
                )
            }

            // ---- 面包屑（一行；超长时中间省略，保留首尾）+ 已选摘要 ----
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
                    .padding(top = 2.dp, bottom = 9.dp)
            ) {
                val crumbs = breadcrumbs.value
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                ) {
                    if (crumbs.size <= 3) {
                        crumbs.forEachIndexed { index, crumb ->
                            val isLast = index == crumbs.lastIndex
                            Text(
                                text = crumb.name,
                                color = if (isLast) ObsidianColors.TextPrimary else ObsidianColors.TextMuted,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!isLast) {
                                Icon(
                                    Icons.Rounded.ChevronRight, null,
                                    tint = ObsidianColors.TextMuted,
                                    modifier = Modifier
                                        .padding(horizontal = 2.dp)
                                        .size(13.dp)
                                )
                            }
                        }
                    } else {
                        // 首尾保留 + 中间省略：首段 → … → 末段（末段占满剩余宽度可截断）
                        Text(
                            text = crumbs.first().name,
                            color = ObsidianColors.TextMuted,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            Icons.Rounded.ChevronRight, null,
                            tint = ObsidianColors.TextMuted,
                            modifier = Modifier
                                .padding(horizontal = 2.dp)
                                .size(13.dp)
                        )
                        Text(
                            text = "…",
                            color = ObsidianColors.TextMuted,
                            style = MaterialTheme.typography.labelMedium
                        )
                        Icon(
                            Icons.Rounded.ChevronRight, null,
                            tint = ObsidianColors.TextMuted,
                            modifier = Modifier
                                .padding(horizontal = 2.dp)
                                .size(13.dp)
                        )
                        Text(
                            text = crumbs.last().name,
                            color = ObsidianColors.TextPrimary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = if (selectedRoots.isEmpty()) "勾选文件夹加入片库"
                    else "已选 ${selectedRoots.size} 个：" + selectedRoots.joinToString("、") {
                        (if (it.provider == "115") "[115] " else "[夸克] ") + it.name
                    },
                    color = if (selectedRoots.isEmpty()) ObsidianColors.TextMuted else ObsidianColors.TextSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 340.dp)
                )
            }
            HorizontalDivider(color = ObsidianColors.BorderSubtle)
        }

        // ---- 目录列表 ----
        LazyColumn(
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .onFocusChanged { listHasFocus = it.hasFocus }
        ) {
            when (val l = load) {
                is CloudLoad.Loading -> item(key = "state-loading") { LoadingStateBlock() }
                is CloudLoad.NeedsLogin -> item(key = "state-login") {
                    LoginStateBlock(
                        providerName = if (activeProvider == "115") "115 网盘" else "夸克网盘",
                        onLoginClick = { onLoginClick(activeProvider) },
                        focusRequester = loginActionFocus
                    )
                }
                is CloudLoad.Error -> item(key = "state-error") {
                    ErrorStateBlock(message = l.message, onRetry = { retryTick++ }, focusRequester = retryActionFocus)
                }
                is CloudLoad.Ready -> {
                    // H11 修复⑥：空目录且未选中时隐藏「选择当前目录」整行，避免与页脚「无需勾选」矛盾
                    if (l.entries.isNotEmpty() || currentDirSelected) {
                        item(key = "select-current") {
                            SelectCurrentDirRow(
                                dirName = currentDir.name,
                                selected = currentDirSelected,
                                onClick = ::toggleCurrentDir,
                                onUp = { runCatching { activeChipFocus.requestFocus() } },
                                modifier = Modifier
                                    .focusRequester(firstRowFocus)
                                    .then(
                                        if (contentFocusRequester != null) {
                                            Modifier.focusRequester(contentFocusRequester)
                                        } else Modifier
                                    )
                            )
                        }
                    }
                    if (l.entries.isEmpty()) {
                        item(key = "state-empty") { EmptyStateBlock() }
                    }
                    items(l.entries.size, key = { "${activeProvider}:${l.entries[it].fid}" }) { index ->
                        val entry = l.entries[index]
                        if (entry.isDir) {
                            val covered = isCoveredByAncestor(entry)
                            CloudDirRow(
                                entry = entry,
                                selected = selectedRoots.any { it.provider == activeProvider && it.fid == entry.fid },
                                coveredByName = if (covered) coveringAncestorName(entry) else null,
                                onEnter = {
                                    breadcrumbs.value = breadcrumbs.value +
                                        ScanRoot(entry.fid, entry.name, entry.path, activeProvider)
                                    pendingLand = true
                                    statusMsg = "进入：${entry.name}"
                                },
                                onToggle = { toggle(entry) }
                            )
                        } else {
                            CloudFileRow(
                                entry = entry,
                                onActivate = {
                                    statusMsg = "文件暂不支持直接播放，请从片库播放：${entry.name}"
                                }
                            )
                        }
                    }
                }
            }
        }

        // ---- 底部固定保存栏 ----
        val syncing = syncState == SyncState.Syncing
        // H10 修复②：未登录 / 加载中 / 加载失败时保存按钮禁用置灰（不可聚焦，
        // 焦点由上方状态块显式落到「去登录 / 重试」，不许假聚焦纯白）
        val canSave = selectedCount > 0 && !syncing && load is CloudLoad.Ready && providerLoggedIn
        var saveFocused by remember { mutableStateOf(false) }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ObsidianColors.SurfaceElevated)
        ) {
            HorizontalDivider(color = ObsidianColors.Border)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding, vertical = 10.dp)
            ) {
                Text(
                    // 每行操作提示已删：操作说明只在页脚保留这一份
                    text = when {
                        hideSelectCurrentForEmpty && (statusMsg == null || statusMsg!!.startsWith("进入：")) ->
                            "空目录没有可同步的内容，无需勾选 · 按返回键回上级"
                        else -> statusMsg ?: "OK 进入目录 · 右键到选择圈勾选 · 勾选后保存加入片库"
                    },
                    color = ObsidianColors.TextMuted,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(16.dp))
                // 保存按钮：胶囊形；未聚焦白 14% 底白字 / 聚焦纯白底深色字 / 禁用置灰不可聚焦；同步中禁用
                val saveInteraction = remember { MutableInteractionSource() }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            when {
                                !canSave -> ObsidianColors.Card
                                saveFocused -> Color.White
                                else -> Color.White.copy(alpha = 0.14f)
                            }
                        )
                        .border(
                            if (saveFocused) 2.dp else 1.dp,
                            when {
                                saveFocused -> Color.White
                                canSave -> Color.White.copy(alpha = 0.28f)
                                else -> ObsidianColors.Border
                            },
                            RoundedCornerShape(50)
                        )
                        .onFocusChanged { saveFocused = it.isFocused }
                        // 禁用（无选中 / 同步中 / 异常态）不挂 focusable → 焦点自动跳过；
                        // OK 在 KeyDown 消费（同步中吞掉 OK 防误触）
                        .then(
                            if (canSave || (selectedCount > 0 && syncing)) Modifier
                                .focusable(interactionSource = saveInteraction)
                                .onKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                                    if (event.key == Key.DirectionCenter) {
                                        if (!syncing && load is CloudLoad.Ready && providerLoggedIn) {
                                            syncState = SyncState.Syncing
                                            syncTick++
                                        }
                                        true // 同步中：吞掉 OK
                                    } else false
                                }
                            else Modifier
                        )
                        .padding(horizontal = 22.dp, vertical = 10.dp)
                ) {
                    Icon(
                        Icons.Rounded.Sync, null,
                        tint = when {
                            !canSave -> ObsidianColors.TextMuted
                            saveFocused -> ObsidianColors.OnAccent
                            else -> Color.White
                        },
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            syncing -> "同步中…"
                            canSave -> "保存并同步 ($selectedCount)"
                            else -> "保存并同步"
                        },
                        color = when {
                            !canSave -> ObsidianColors.TextMuted
                            saveFocused -> ObsidianColors.OnAccent
                            else -> Color.White
                        },
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
        }

        // ---- 深色玻璃提示（保存反馈）：悬于页脚上方居中，不遮保存按钮 ----
        toastMsg?.let { msg ->
            GlassToast(
                message = msg,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 72.dp)
            )
        }
    }
}

/** 夸克/115 切换胶囊：聚焦 = 纯白底深色字；当前盘（非聚焦）= 灰底白字 + 白描边；未连接 = 透明底细描边 */
@Composable
private fun ProviderChip(
    label: String,
    isActive: Boolean,
    isConnected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(
                when {
                    // 聚焦纯白（唯一全白底），与当前盘灰底明确区分
                    focused -> Color.White
                    isActive -> Color(0xFF3A3F47) // 当前盘 = 选中灰（与设置页选中一致）
                    else -> Color.Transparent
                }
            )
            .border(
                if (focused) 2.dp else 1.dp,
                when {
                    focused -> Color.White
                    isActive -> Color.White.copy(alpha = 0.36f)
                    else -> ObsidianColors.Border
                },
                RoundedCornerShape(50)
            )
            .focusable(interactionSource = interaction)
            .onKeyEvent { event ->
                // OK = 切换当前盘；KeyUp 不动作（防切页幻点击）
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                if (event.key == Key.DirectionCenter) {
                    onClick()
                    true
                } else false
            }
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = when {
                focused -> ObsidianColors.OnAccent
                isActive -> Color.White
                else -> ObsidianColors.TextSecondary
            },
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
            style = MaterialTheme.typography.labelMedium
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = when {
                isActive -> "当前盘"
                isConnected -> "已连接"
                else -> "未连接"
            },
            color = when {
                focused -> ObsidianColors.OnAccent.copy(alpha = 0.85f)
                isActive -> Color.White.copy(alpha = 0.85f)
                else -> ObsidianColors.TextMuted
            },
            style = MaterialTheme.typography.labelSmall
        )
    }
}

/** 「选择当前目录」行：OK 直接切换当前文件夹选中态（与目录行同一套视觉：圆角 14dp、聚焦纯白描边、选中灰底） */
@Composable
private fun SelectCurrentDirRow(
    dirName: String,
    selected: Boolean,
    onClick: () -> Unit,
    // H9：第一行按「上」显式落双盘胶囊（几何搜索会被导航栏截走）
    onUp: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                when {
                    focused -> Color.White // 焦点纯白（与详情页/设置页一致）
                    selected -> Color(0xFF3A3F47) // 选中 = 灰底
                    else -> ObsidianColors.Surface
                }
            )
            .border(
                if (focused) 2.dp else 1.dp,
                when {
                    focused -> Color.White
                    selected -> Color.White.copy(alpha = 0.12f)
                    else -> ObsidianColors.BorderSubtle
                },
                RoundedCornerShape(14.dp)
            )
            .focusable(interactionSource = interaction)
            .onKeyEvent { event ->
                // OK = 切换当前目录选中态；KeyUp 一律不动作（防切页幻点击）
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionCenter -> {
                        onClick()
                        true
                    }
                    Key.DirectionUp -> {
                        onUp()
                        true
                    }
                    else -> false
                }
            }
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(
                    when {
                        focused -> ObsidianColors.OnAccent.copy(alpha = 0.10f)
                        selected -> Color.White.copy(alpha = 0.16f)
                        else -> Color.White.copy(alpha = 0.06f)
                    }
                )
        ) {
            Icon(
                if (selected) Icons.Rounded.Check else Icons.Rounded.Folder,
                null,
                tint = when {
                    focused -> ObsidianColors.OnAccent
                    selected -> Color.White
                    else -> ObsidianColors.TextSecondary
                },
                modifier = Modifier.size(17.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = if (selected) "取消选择当前目录：$dirName" else "选择当前目录：$dirName",
            color = if (focused) ObsidianColors.OnAccent else ObsidianColors.TextPrimary,
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Normal,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Text(
                text = "已选",
                color = if (focused) ObsidianColors.OnAccent.copy(alpha = 0.62f) else ObsidianColors.TextSecondary,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

/** 目录行：圆角 14dp 深色行；聚焦 = 白 10% 提亮 + 2dp 纯白描边；选中 = 灰底；行尾选择圈独立聚焦 */
@Composable
private fun CloudDirRow(
    entry: CloudEntryView,
    selected: Boolean,
    coveredByName: String?,
    onEnter: () -> Unit,
    onToggle: () -> Unit
) {
    val rowInteraction = remember { MutableInteractionSource() }
    val rowFocused by rowInteraction.collectIsFocusedAsState()
    val circleInteraction = remember { MutableInteractionSource() }
    val circleFocused by circleInteraction.collectIsFocusedAsState()
    val rowFocus = remember { FocusRequester() }
    val circleFocus = remember { FocusRequester() }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                when {
                    rowFocused -> Color.White // 焦点纯白（与详情页/设置页一致）
                    selected -> Color(0xFF3A3F47) // 选中灰底
                    else -> ObsidianColors.Surface
                }
            )
            .border(
                if (rowFocused) 2.dp else 1.dp,
                when {
                    rowFocused -> Color.White
                    selected -> Color.White.copy(alpha = 0.12f)
                    else -> ObsidianColors.BorderSubtle
                },
                RoundedCornerShape(14.dp)
            )
            .focusRequester(rowFocus)
            .focusable(interactionSource = rowInteraction)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    // OK = 进入目录；KeyUp 一律不动作（切页在途按键不产生幻点击）
                    Key.DirectionCenter -> {
                        onEnter()
                        true
                    }
                    Key.DirectionRight -> {
                        // 右键到选择圈（已包含的不可选，吸收按键防止跳出列表）
                        if (coveredByName == null) {
                            runCatching { circleFocus.requestFocus() }
                        }
                        true
                    }
                    else -> false
                }
            }
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    when {
                        rowFocused -> ObsidianColors.OnAccent.copy(alpha = 0.10f)
                        selected -> Color.White.copy(alpha = 0.16f)
                        else -> Color.White.copy(alpha = 0.06f)
                    }
                )
        ) {
            Icon(
                Icons.Rounded.Folder, null,
                tint = when {
                    rowFocused -> ObsidianColors.OnAccent
                    selected -> Color.White
                    else -> ObsidianColors.TextSecondary
                },
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = entry.name,
            color = if (rowFocused) ObsidianColors.OnAccent else ObsidianColors.TextPrimary,
            fontWeight = if (selected || rowFocused) FontWeight.SemiBold else FontWeight.Normal,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(10.dp))
        // 行尾真实信息：已包含于父目录 / 目录更新日期（真实数据源字段）
        val dateText = formatUpdateDate(entry.updatedAt)
        Text(
            text = when {
                coveredByName != null -> "已包含于「$coveredByName」"
                dateText.isNotBlank() -> "更新 $dateText"
                else -> "目录"
            },
            color = when {
                rowFocused -> ObsidianColors.OnAccent.copy(alpha = 0.62f)
                coveredByName != null -> ObsidianColors.TextMuted
                else -> ObsidianColors.TextSecondary
            },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(12.dp))
        // 行尾选择圈：独立聚焦目标
        val circleEnabled = coveredByName == null
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .then(
                    if (circleEnabled) Modifier
                        .focusRequester(circleFocus)
                        // 注意：不阻断 up/down 几何搜索——早先把 down=Cancel 会把
                        // 「从选择圈往下走到保存按钮」的出口一起堵死；实测 DOWN 的
                        // 几何搜索优先命中行体（行体中心横向更近），圈仅由右键进入
                        .focusable(interactionSource = circleInteraction)
                        .onKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                            when (event.key) {
                                // OK = 切换选中；KeyUp 不动作（防幻点击）
                                Key.DirectionCenter -> {
                                    onToggle()
                                    true
                                }
                                Key.DirectionLeft -> {
                                    // 左键回目录行
                                    runCatching { rowFocus.requestFocus() }
                                    true
                                }
                                Key.DirectionRight -> true // 吸收，不跳出
                                else -> false
                            }
                        }
                    else Modifier
                )
                .background(
                    when {
                        !circleEnabled -> Color.Transparent
                        circleFocused -> Color.White // 选择圈聚焦 = 纯白
                        else -> Color.Transparent
                    }
                )
                .border(
                    2.dp,
                    when {
                        !circleEnabled -> ObsidianColors.BorderSubtle
                        circleFocused -> Color.White
                        rowFocused -> ObsidianColors.OnAccent.copy(alpha = 0.45f)
                        selected -> Color.Transparent
                        else -> ObsidianColors.TextMuted.copy(alpha = 0.45f)
                    },
                    CircleShape
                )
        ) {
            if (selected) {
                // 选中勾：焦点行上为深色勾，灰底选中行上为白勾；选择圈聚焦时白底深勾
                Icon(
                    Icons.Rounded.Check, null,
                    tint = if (circleFocused || rowFocused) ObsidianColors.OnAccent else ObsidianColors.TextPrimary,
                    modifier = Modifier.size(14.dp)
                )
            } else if (!circleEnabled) {
                Icon(
                    Icons.Rounded.Lock, null,
                    tint = if (rowFocused) ObsidianColors.OnAccent.copy(alpha = 0.55f) else ObsidianColors.TextMuted,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

/** 文件行：OK 仅提示，不接播放（播放入口在片库） */
@Composable
private fun CloudFileRow(
    entry: CloudEntryView,
    onActivate: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) Color.White else ObsidianColors.Surface) // 焦点纯白
            .border(
                if (focused) 2.dp else 1.dp,
                if (focused) Color.White else ObsidianColors.BorderSubtle,
                RoundedCornerShape(14.dp)
            )
            .focusable(interactionSource = interaction)
            .onKeyEvent { event ->
                // OK = 提示（不接播放）；KeyUp 不动作（防切页幻点击）
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                if (event.key == Key.DirectionCenter) {
                    onActivate()
                    true
                } else false
            }
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (focused) ObsidianColors.OnAccent.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.05f))
        ) {
            Icon(
                Icons.Rounded.Movie, null,
                tint = if (focused) ObsidianColors.OnAccent else ObsidianColors.TextMuted,
                modifier = Modifier.size(17.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = entry.name,
            color = if (focused) ObsidianColors.OnAccent else ObsidianColors.TextSecondary,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = formatFileSize(entry.size),
            color = if (focused) ObsidianColors.OnAccent.copy(alpha = 0.62f) else ObsidianColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

/** 状态卡（H22 统一：加载 / 未登录 / 失败 / 空目录共用同一套深色面板，与首页资源库入口一致） */
@Composable
private fun CloudStatePanel(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    spinner: Boolean = false,
    action: (@Composable () -> Unit)? = null
) {
    val panelShape = RoundedCornerShape(24.dp)
    val glassBg = Color(0xCC1C1C1E)
    val hairline = Color.White.copy(alpha = 0.10f)
    val textPrimary = Color(0xFFF2F2F7)
    val textSecondary = Color(0xFF9A9AA1)

    Box(modifier = modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.TopCenter) {
        Box(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .clip(panelShape)
                .background(glassBg)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.06f), Color.Transparent)
                    )
                )
                .border(1.dp, hairline, panelShape)
                .padding(horizontal = 30.dp, vertical = 26.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), androidx.compose.foundation.shape.CircleShape)
                    ) {
                        if (spinner) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = textPrimary.copy(alpha = 0.9f)
                            )
                        } else {
                            Icon(
                                icon, null,
                                tint = textPrimary.copy(alpha = 0.90f),
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = title,
                            color = textPrimary,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = subtitle,
                            color = textSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                if (action != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.08f))
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        action()
                    }
                }
            }
        }
    }
}

/** 状态块：加载中（深色面板 + 白色进度圈，不伪造百分比） */
@Composable
private fun LoadingStateBlock() {
    CloudStatePanel(
        icon = Icons.Rounded.Folder,
        title = "正在加载目录…",
        subtitle = "正在读取网盘目录，请稍候",
        spinner = true
    )
}

/** 状态块：空目录（无需勾选，按返回键回上级） */
@Composable
private fun EmptyStateBlock() {
    CloudStatePanel(
        icon = Icons.Rounded.FolderOpen,
        title = "此目录为空",
        subtitle = "没有可同步的子文件夹或文件 · 按返回键回到上级目录"
    )
}

/** 状态块：加载失败（可重试）；H10：焦点显式落到重试按钮 */
@Composable
private fun ErrorStateBlock(message: String, onRetry: () -> Unit, focusRequester: FocusRequester? = null) {
    CloudStatePanel(
        icon = Icons.Rounded.ErrorOutline,
        title = "目录加载失败",
        subtitle = message.ifBlank { "请检查网络后重试" }
    ) {
        AppPillButton(
            label = "重试",
            onClick = onRetry,
            primary = true,
            icon = Icons.Rounded.Refresh,
            focusRequester = focusRequester
        )
    }
}

/** 状态块：未登录（真实登录入口：弹 QuarkLoginDialog；与首页未登录入口同一套面板与胶囊按钮）；H10：焦点显式落「去登录」 */
@Composable
private fun LoginStateBlock(
    providerName: String,
    onLoginClick: () -> Unit,
    focusRequester: FocusRequester? = null
) {
    CloudStatePanel(
        icon = Icons.Rounded.CloudOff,
        title = "资源库未登录",
        subtitle = "未登录 $providerName · 登录后可浏览资源库目录、勾选影视文件夹并同步到片库"
    ) {
        AppPillButton(
            label = "去登录",
            onClick = onLoginClick,
            primary = true,
            focusRequester = focusRequester
        )
    }
}
