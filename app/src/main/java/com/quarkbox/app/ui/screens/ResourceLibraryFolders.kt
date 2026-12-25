package com.quarkbox.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.quarkbox.app.QuarkBoxApp
import com.quarkbox.app.data.AppConfig
import com.quarkbox.app.data.AppStore
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.MediaParser
import com.quarkbox.app.data.Netdisk115AuthException
import com.quarkbox.app.data.Netdisk115Client
import com.quarkbox.app.data.QuarkAuthException
import com.quarkbox.app.data.QuarkClient
import com.quarkbox.app.data.QuarkFileEntry
import com.quarkbox.app.data.ScanRoot
import com.quarkbox.app.data.SmbAuthException
import com.quarkbox.app.data.SmbClient
import com.quarkbox.app.data.SmbShareEnumFailedException
import com.quarkbox.app.data.WebDavAuthException
import com.quarkbox.app.data.WebDavClient
import com.quarkbox.app.data.parseSmbRecordId
import com.quarkbox.app.data.parseWebDavRecordId
import com.quarkbox.app.data.smbProviderKey
import com.quarkbox.app.data.webDavProviderKey
import com.quarkbox.app.ui.library.LibraryColors
import com.quarkbox.app.ui.library.LibraryConfirmDialog
import com.quarkbox.app.ui.library.LibraryDesignBase
import com.quarkbox.app.ui.library.LibraryMotion
import com.quarkbox.app.ui.library.LibraryTheme
import com.quarkbox.app.ui.library.PillButton
import com.quarkbox.app.ui.library.SkeletonBox
import com.quarkbox.app.ui.library.SourceBrandLogo
import com.quarkbox.app.ui.library.TriCheckState
import com.quarkbox.app.ui.library.TriStateCheckbox
import com.quarkbox.app.ui.library.tvKeyHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/* ============================================================
 * 资源库重构 · 第 4 步：右侧滑入式 Miller Columns 文件夹抽屉
 *
 * - 宽度 65%，全高，左侧露出被压暗的资源库首页；220ms FastOutSlowIn 滑入。
 * - 最多同时显示 3 栏，层级更深时整体向左平移。
 * - 第 1/2 栏为父级目录（较窄，高亮当前路径）；末栏为当前目录（较宽，含缩略图/文件夹图标、
 *   文件名解析标签 REMUX/4K/1080p/HDR、年份/元信息、三态勾选框 TriStateCheckbox）。
 * - 父子勾选双向联动；长按（>=500ms）/ 菜单键全选或取消当前文件夹及其全部子文件夹。
 * - 无 CircularProgressIndicator，加载统一使用 SkeletonBox。
 * - 底部操作栏固定：「已选 N 个文件夹 · 约 M 部」+「取消勾选仅从媒体库移除，不删除网盘文件」
 *   +「保存并同步」/「取消」。
 * - 有未保存改动时返回（已在根目录）或取消弹二次确认，默认焦点落在「继续编辑」。
 * ============================================================ */

internal sealed interface MillerLoadState {
    data object Loading : MillerLoadState
    data object NeedsLogin : MillerLoadState
    data class Error(val message: String) : MillerLoadState
    data class Ready(val dirs: List<QuarkFileEntry>) : MillerLoadState
}

internal data class MillerColumnNode(
    val fid: String,
    val name: String,
    val path: String
)

internal data class MillerPick(
    val fid: String,
    val name: String,
    val path: String,
    val category: String = "",
    val provider: String = "quark"
)

private val yearExtractRegex = Regex("""(?<!\d)(19\d{2}|20\d{2})(?!\d)""")
private val remuxRegex = Regex("""remux""", RegexOption.IGNORE_CASE)

private fun parseFolderTags(folderName: String): List<String> = buildList {
    if (remuxRegex.containsMatchIn(folderName)) add("REMUX")
    val q = MediaParser.parseQuality(folderName)
    when {
        q.resolution.equals("4K", true) -> add("4K")
        q.resolution.equals("2K", true) -> add("2K")
        q.resolution.equals("1080P", true) -> add("1080p")
        q.resolution.equals("720P", true) -> add("720p")
    }
    if (q.hdr) add("HDR")
}.distinct()

private fun parseFolderYear(folderName: String): String? =
    yearExtractRegex.find(folderName)?.groupValues?.getOrNull(1)

private fun pickKey(fid: String, path: String): String = "$fid|$path"

@Composable
internal fun RlFolderDrawerOverlay(
    providerKey: String,
    sourceDisplayTitle: String,
    config: AppConfig,
    library: List<MediaItem>,
    quarkClient: QuarkClient,
    netdisk115Client: Netdisk115Client,
    quarkLoggedIn: Boolean,
    net115LoggedIn: Boolean,
    store: AppStore,
    onSave: (List<ScanRoot>, String) -> Boolean,
    onDismiss: () -> Unit,
    onLoginClick: (String) -> Unit,
    toastHost: (String) -> Unit,
    webDavClient: WebDavClient = QuarkBoxApp.instance.webDavClient,
    smbClient: SmbClient = QuarkBoxApp.instance.smbClient
) {
    val webDavRecordId = parseWebDavRecordId(providerKey)
    val smbRecordId = parseSmbRecordId(providerKey)
    val activeProvider = when {
        webDavRecordId != null -> webDavProviderKey(webDavRecordId)
        smbRecordId != null -> smbProviderKey(smbRecordId)
        providerKey == RlSourceKey.NET115 -> RlSourceKey.NET115
        providerKey == RlSourceKey.ALL && !quarkLoggedIn && net115LoggedIn -> RlSourceKey.NET115
        else -> RlSourceKey.QUARK
    }
    val providerLoggedIn = when {
        webDavRecordId != null -> config.sources.any {
            it.id == webDavRecordId && it.status.equals("connected", ignoreCase = true)
        }
        smbRecordId != null -> config.sources.any {
            it.id == smbRecordId && it.status.equals("connected", ignoreCase = true)
        }
        activeProvider == RlSourceKey.NET115 -> net115LoggedIn
        else -> quarkLoggedIn
    }

    // ---------------- 选择态（草稿） ----------------
    val picks = remember(activeProvider) {
        mutableStateListOf<MillerPick>().apply {
            config.scanRoots.forEach { r ->
                val prov = r.provider.ifBlank { "quark" }.lowercase()
                if (prov == activeProvider.lowercase()) {
                    add(MillerPick(r.fid, rlRootDirName(r), r.path.ifBlank { "/" }, r.category, r.provider.ifBlank { "quark" }))
                }
            }
        }
    }
    val initialSnapshot = remember(activeProvider) {
        picks.map { "${pickKey(it.fid, it.path)}|${it.category}" }.sorted()
    }
    val dirty = picks.map { "${pickKey(it.fid, it.path)}|${it.category}" }.sorted() != initialSnapshot

    // ---------------- Miller Columns 层级与目录缓存 ----------------
    val rootNode = remember(activeProvider) {
        if (webDavRecordId != null || smbRecordId != null) MillerColumnNode("/", "根目录", "/")
        else MillerColumnNode("0", "全部文件", "/")
    }
    val columns = remember(activeProvider) { mutableStateListOf(rootNode) }
    val dirCache = remember(activeProvider) { mutableStateMapOf<String, MillerLoadState>() }
    var retryTick by remember { mutableIntStateOf(0) }
    var showLeaveConfirm by remember { mutableStateOf(false) }

    // 焦点请求与状态
    val rowReqs = remember { mutableStateMapOf<String, FocusRequester>() }
    val checkReqs = remember { mutableStateMapOf<String, FocusRequester>() }
    fun rowReq(key: String): FocusRequester = rowReqs.getOrPut(key) { FocusRequester() }
    fun checkReq(key: String): FocusRequester = checkReqs.getOrPut(key) { FocusRequester() }
    val saveReq = remember { FocusRequester() }
    val cancelReq = remember { FocusRequester() }
    val actionReq = remember { FocusRequester() }

    val scope = rememberCoroutineScope()
    val colListStates = remember(activeProvider) { mutableStateMapOf<String, LazyListState>() }
    val lastFocusedEntryByCol = remember(activeProvider) { mutableStateMapOf<String, String>() }
    val lastFocusedWasCheckByCol = remember(activeProvider) { mutableStateMapOf<String, Boolean>() }

    fun listStateFor(colFid: String): LazyListState =
        colListStates.getOrPut(colFid) { LazyListState() }

    fun focusRowOrScroll(colFid: String, dirs: List<QuarkFileEntry>, targetIdx: Int, focusCheck: Boolean = false) {
        val entry = dirs.getOrNull(targetIdx) ?: return
        val key = "$colFid:${entry.fid}"
        val req = if (focusCheck) checkReq(key) else rowReq(key)
        if (runCatching { req.requestFocus() }.isSuccess) return
        val ls = listStateFor(colFid)
        scope.launch {
            runCatching { ls.scrollToItem(targetIdx) }
            repeat(6) {
                delay(32)
                if (runCatching { req.requestFocus() }.isSuccess) return@launch
            }
        }
    }

    var pendingFocusTarget by remember { mutableStateOf<String?>(null) }
    var focusTick by remember { mutableIntStateOf(0) }
    var focusZone by remember { mutableStateOf("row") } // "parent" | "row" | "check" | "bottom"

    // 滑入动画（220ms FastOutSlowIn）
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }

    val slideProgress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = LibraryMotion.DrawerSlideMs, easing = FastOutSlowInEasing),
        label = "drawerSlide"
    )

    // 加载当前最末栏目录（缓存命中直接复用）
    val currentCol = columns.last()
    LaunchedEffect(activeProvider, currentCol.fid, retryTick, providerLoggedIn) {
        if (!providerLoggedIn) {
            dirCache[currentCol.fid] = MillerLoadState.NeedsLogin
            return@LaunchedEffect
        }
        val cached = dirCache[currentCol.fid]
        if (cached is MillerLoadState.Ready && retryTick == 0) return@LaunchedEffect

        dirCache[currentCol.fid] = MillerLoadState.Loading
        val res = runCatching {
            withContext(Dispatchers.IO) {
                when {
                    webDavRecordId != null -> webDavClient.listDir(webDavRecordId, currentCol.fid)
                    smbRecordId != null -> smbClient.listDir(smbRecordId, currentCol.fid)
                    activeProvider == RlSourceKey.NET115 -> netdisk115Client.listDir(currentCol.fid)
                    else -> quarkClient.listDir(currentCol.fid)
                }
            }
        }
        dirCache[currentCol.fid] = res.fold(
            onSuccess = { entries ->
                val prefix = if (currentCol.path == "/" || currentCol.path.isBlank()) "" else currentCol.path.trimEnd('/')
                val dirs = entries
                    .filter { it.isDir }
                    .map {
                        val nextPath = if ((webDavRecordId != null || smbRecordId != null) && it.path.startsWith("/")) it.path else "$prefix/${it.name}"
                        it.copy(path = nextPath)
                    }
                    .sortedWith(compareByDescending<QuarkFileEntry> { it.updatedAt }.thenBy { it.name })
                MillerLoadState.Ready(dirs)
            },
            onFailure = { e ->
                when (e) {
                    is QuarkAuthException, is Netdisk115AuthException -> MillerLoadState.NeedsLogin
                    is WebDavAuthException -> MillerLoadState.Error(e.message ?: "WebDAV 认证失败，请检查用户名或密码")
                    is SmbAuthException -> MillerLoadState.Error(e.message ?: "SMB 认证失败，请检查用户名或密码")
                    is SmbShareEnumFailedException -> MillerLoadState.Error(e.message ?: "无法自动列出共享目录")
                    else -> MillerLoadState.Error(e.message ?: "目录加载失败，请检查网络后重试")
                }
            }
        )
    }

    // ---------------- 双向父子勾选逻辑 ----------------
    fun isSelf(p: MillerPick, fid: String, path: String): Boolean =
        p.fid == fid && p.path == path && p.provider == activeProvider

    fun isAncestorPath(ancPath: String, targetPath: String): Boolean {
        if (ancPath == "/") return targetPath != "/"
        val prefix = ancPath.trimEnd('/') + "/"
        return targetPath.startsWith(prefix) && targetPath != ancPath
    }

    fun ancestorOf(fid: String, path: String): MillerPick? =
        picks.firstOrNull { it.provider == activeProvider && it.fid != fid && isAncestorPath(it.path, path) }

    fun hasSelectedDescendant(fid: String, path: String): Boolean =
        picks.any { it.provider == activeProvider && it.fid != fid && isAncestorPath(path, it.path) }

    fun computeTriState(fid: String, path: String): TriCheckState {
        if (picks.any { isSelf(it, fid, path) }) return TriCheckState.CHECKED
        if (ancestorOf(fid, path) != null) return TriCheckState.CHECKED
        if (hasSelectedDescendant(fid, path)) return TriCheckState.INDETERMINATE
        // 若子目录已加载且全部被选中，也视为全选
        val children = (dirCache[fid] as? MillerLoadState.Ready)?.dirs.orEmpty()
        if (children.isNotEmpty()) {
            val states = children.map { c ->
                when {
                    picks.any { isSelf(it, c.fid, c.path) } -> TriCheckState.CHECKED
                    hasSelectedDescendant(c.fid, c.path) -> TriCheckState.INDETERMINATE
                    else -> TriCheckState.UNCHECKED
                }
            }
            if (states.all { it == TriCheckState.CHECKED }) return TriCheckState.CHECKED
            if (states.any { it != TriCheckState.UNCHECKED }) return TriCheckState.INDETERMINATE
        }
        return TriCheckState.UNCHECKED
    }

    fun promoteUpwardIfAllSiblingsChecked() {
        for (i in columns.lastIndex downTo 0) {
            val col = columns[i]
            val children = (dirCache[col.fid] as? MillerLoadState.Ready)?.dirs ?: continue
            if (children.isEmpty()) continue
            val allDirect = children.all { ch -> picks.any { isSelf(it, ch.fid, ch.path) } }
            if (allDirect && !picks.any { isSelf(it, col.fid, col.path) } && ancestorOf(col.fid, col.path) == null) {
                picks.removeAll { it.provider == activeProvider && isAncestorPath(col.path, it.path) }
                picks.add(MillerPick(col.fid, col.name, col.path, "", activeProvider))
            }
        }
    }

    fun uncheckWithAncestorSplit(entry: QuarkFileEntry) {
        val direct = picks.firstOrNull { isSelf(it, entry.fid, entry.path) }
        if (direct != null) {
            picks.remove(direct)
            return
        }
        val anc = ancestorOf(entry.fid, entry.path) ?: run {
            // 若未直接选中但有子目录被选（半选），取消全部子目录
            picks.removeAll { it.provider == activeProvider && isAncestorPath(entry.path, it.path) }
            return
        }
        // 找到祖先在 columns 中的索引，沿路径向下拆分，使兄弟节点保持选中、祖先变成半选态
        val ancIdx = columns.indexOfFirst { it.fid == anc.fid && it.path == anc.path }
        if (ancIdx < 0) {
            // 祖先不在当前打开链上：降级提示
            toastHost("已包含在上级「${anc.name}」中，请在上级目录取消")
            return
        }
        picks.remove(anc)
        val looseSplitNotes = mutableListOf<String>()
        for (i in ancIdx until columns.size) {
            val col = columns[i]
            val loose = if (col.path != "/") rlDirectLooseMediaCount(library, activeProvider, col.path) else 0
            if (loose > 0) {
                looseSplitNotes.add("「${col.name}」根目录另有 $loose 部散落影片，拆选子文件夹后不再计入")
            }
            val children = (dirCache[col.fid] as? MillerLoadState.Ready)?.dirs.orEmpty()
            val nextPath = if (i + 1 < columns.size) columns[i + 1].path else entry.path
            children.forEach { sibling ->
                if (sibling.path != nextPath && !picks.any { isSelf(it, sibling.fid, sibling.path) }) {
                    picks.add(MillerPick(sibling.fid, sibling.name, sibling.path, "", activeProvider))
                }
            }
        }
        if (looseSplitNotes.isNotEmpty()) {
            toastHost(looseSplitNotes.last())
        }
    }

    fun toggleFolderCheck(entry: QuarkFileEntry, forceSubtreeToast: Boolean = false) {
        val cur = computeTriState(entry.fid, entry.path)
        if (cur == TriCheckState.CHECKED) {
            uncheckWithAncestorSplit(entry)
            if (forceSubtreeToast) toastHost("已取消「${entry.name}」及其子文件夹")
        } else {
            // 全选当前文件夹及全部子文件夹
            picks.removeAll { it.provider == activeProvider && isAncestorPath(entry.path, it.path) }
            if (!picks.any { isSelf(it, entry.fid, entry.path) }) {
                picks.add(MillerPick(entry.fid, entry.name, entry.path, "", activeProvider))
            }
            promoteUpwardIfAllSiblingsChecked()
            if (forceSubtreeToast) toastHost("已全选「${entry.name}」及其全部子文件夹")
        }
    }

    fun requestDismissWithCheck() {
        if (dirty) showLeaveConfirm = true else onDismiss()
    }

    fun handleBack() {
        when {
            showLeaveConfirm -> showLeaveConfirm = false
            columns.size > 1 -> {
                val popped = columns.removeAt(columns.lastIndex)
                pendingFocusTarget = "row:${columns.last().fid}:${popped.fid}"
                focusTick++
            }
            dirty -> showLeaveConfirm = true
            else -> onDismiss()
        }
    }

    fun doSave() {
        val effective = picks.filter { ancestorOf(it.fid, it.path) == null }
        val newRoots = effective.map {
            ScanRoot(fid = it.fid, name = it.name, path = it.path, provider = it.provider, category = it.category)
        }
        val otherProviders = config.scanRoots.filter { r ->
            !r.provider.ifBlank { "quark" }.equals(activeProvider, ignoreCase = true)
        }
        val ok = onSave(otherProviders + newRoots, "all")
        if (!ok) toastHost("保存失败，请检查存储后重试")
    }

    // 焦点落位（进入抽屉 / 切换层级 / 返回上一级）
    val currentLoad = dirCache[currentCol.fid] ?: MillerLoadState.Loading
    LaunchedEffect(columns.size, currentCol.fid, currentLoad, focusTick) {
        val target = pendingFocusTarget
        if (target != null) {
            repeat(8) {
                delay(32)
                val ok = when {
                    target.startsWith("row:") -> runCatching { rowReq(target.removePrefix("row:")).requestFocus() }.isSuccess
                    target.startsWith("check:") -> runCatching { checkReq(target.removePrefix("check:")).requestFocus() }.isSuccess
                    target == "save" -> runCatching { saveReq.requestFocus() }.isSuccess
                    target == "cancel" -> runCatching { cancelReq.requestFocus() }.isSuccess
                    else -> false
                }
                if (ok) {
                    pendingFocusTarget = null
                    return@LaunchedEffect
                }
            }
            pendingFocusTarget = null
        } else {
            when (currentLoad) {
                is MillerLoadState.Ready -> {
                    val first = currentLoad.dirs.firstOrNull()
                    val key = if (first != null) "${currentCol.fid}:${first.fid}" else null
                    repeat(8) {
                        delay(40)
                        val ok = if (key != null) runCatching { rowReq(key).requestFocus() }.isSuccess
                        else runCatching { cancelReq.requestFocus() }.isSuccess
                        if (ok) return@LaunchedEffect
                    }
                }
                is MillerLoadState.NeedsLogin, is MillerLoadState.Error -> {
                    repeat(6) {
                        delay(40)
                        if (runCatching { actionReq.requestFocus() }.isSuccess) return@LaunchedEffect
                    }
                }
                MillerLoadState.Loading -> {}
            }
        }
    }

    // 实时统计（已选生效目录数 + 归属影片数）
    val effectivePicks = picks.filter { ancestorOf(it.fid, it.path) == null }
    val rootReadyDirs = (dirCache[rootNode.fid] as? MillerLoadState.Ready)?.dirs
    val hasRootAll = effectivePicks.any { it.path == "/" || it.fid == "0" }
    val estimatedMediaCount = remember(library, effectivePicks.size, effectivePicks.map { it.path }) {
        val roots = effectivePicks.map { ScanRoot(it.fid, it.name, it.path, it.provider, it.category) }
        rlAttributedCount(library, roots)
    }
    val bottomStatText = remember(hasRootAll, rootReadyDirs?.size, effectivePicks.size, estimatedMediaCount) {
        val folderPart = when {
            hasRootAll && rootReadyDirs != null && rootReadyDirs.isNotEmpty() ->
                "已选全部文件夹（${rootReadyDirs.size} 个）"
            hasRootAll && rootReadyDirs != null ->
                "已选 0 个文件夹"
            hasRootAll ->
                "已选全部文件"
            else ->
                "已选 ${effectivePicks.size} 个文件夹"
        }
        if (estimatedMediaCount > 0) "$folderPart · 约 $estimatedMediaCount 部" else folderPart
    }

    val dynamicHint = when (focusZone) {
        "check" -> "OK 勾选/取消  ← 返回目录  长按 全选"
        "parent" -> "↑ ↓ 切换分支  → 进入  返回 上一级"
        "bottom" -> "← → 切换按钮  ↑ 返回  返回 关闭"
        else -> "OK 进入  → 勾选  菜单 保存"
    }

    BackHandler(enabled = !showLeaveConfirm) { handleBack() }

    val visibleCols = if (columns.size <= 3) columns.toList() else columns.takeLast(3)
    val startColIdx = columns.size - visibleCols.size

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(25f)
            .onPreviewKeyEvent { ev ->
                when {
                    ev.key == Key.Back && ev.type == KeyEventType.KeyDown && !showLeaveConfirm -> {
                        handleBack()
                        true
                    }
                    ev.key == Key.Menu && ev.type == KeyEventType.KeyDown && !showLeaveConfirm && focusZone != "bottom" -> {
                        runCatching { saveReq.requestFocus() }.isSuccess
                    }
                    else -> false
                }
            }
    ) {
        val metrics = LibraryTheme.metrics
        val density = LocalDensity.current
        val drawerWidthPx = with(density) { (maxWidth * LibraryDesignBase.DrawerWidthFraction).toPx() }
        val drawerShape = remember(metrics.drawerLeftRadius) {
            RoundedCornerShape(topStart = metrics.drawerLeftRadius, bottomStart = metrics.drawerLeftRadius)
        }

        // 左侧露出被压暗的首页
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = slideProgress }
                .background(LibraryColors.Scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { requestDismissWithCheck() }
                )
        )

        // 右侧滑入抽屉本体
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxWidth(LibraryDesignBase.DrawerWidthFraction)
                .fillMaxHeight()
                .graphicsLayer {
                    translationX = drawerWidthPx * (1f - slideProgress)
                }
                .clip(drawerShape)
                .background(LibraryColors.SurfaceElevated, drawerShape)
                .border(metrics.hairlineWidth, LibraryColors.Hairline, drawerShape)
        ) {
            // 1. 头部
            DrawerHeader(
                provider = activeProvider,
                sourceTitle = sourceDisplayTitle,
                pathBreadcrumb = if (columns.size > 3) "… / " + columns.takeLast(3).joinToString(" / ") { it.name }
                else columns.joinToString(" / ") { it.name },
                hintText = dynamicHint
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(metrics.hairlineWidth)
                    .background(LibraryColors.Hairline)
            )

            // 2. 主体：Miller Columns 分栏视图（最多 3 栏）
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                visibleCols.forEachIndexed { localIdx, col ->
                    val globalIdx = startColIdx + localIdx
                    val isCurrent = globalIdx == columns.lastIndex
                    val colWeight = when (visibleCols.size) {
                        1 -> 1f
                        2 -> if (localIdx == 0) LibraryDesignBase.DrawerColWeightTwoParent else LibraryDesignBase.DrawerColWeightTwoCurrent
                        else -> when (localIdx) {
                            0 -> LibraryDesignBase.DrawerColWeightThreeFirst
                            1 -> LibraryDesignBase.DrawerColWeightThreeSecond
                            else -> LibraryDesignBase.DrawerColWeightThreeCurrent
                        }
                    }
                    val colState = dirCache[col.fid] ?: MillerLoadState.Loading
                    val activeChildFid = if (!isCurrent && globalIdx + 1 < columns.size) columns[globalIdx + 1].fid else null

                    if (localIdx > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(metrics.hairlineWidth)
                                .background(LibraryColors.Hairline)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(colWeight)
                            .fillMaxHeight()
                            .padding(horizontal = metrics.drawerColPadding, vertical = metrics.itemGapMd)
                    ) {
                        when (colState) {
                            MillerLoadState.Loading -> DrawerSkeletonList(compact = !isCurrent)

                            MillerLoadState.NeedsLogin -> if (isCurrent) {
                                DrawerEmptyActionState(
                                    title = "登录已过期或尚未授权",
                                    subtitle = "请重新扫码登录后浏览并选择同步文件夹",
                                    buttonText = "去登录",
                                    focusRequester = actionReq,
                                    onAction = { onLoginClick(activeProvider) },
                                    onDown = { runCatching { saveReq.requestFocus() }; true }
                                )
                            }

                            is MillerLoadState.Error -> if (isCurrent) {
                                DrawerEmptyActionState(
                                    title = "加载目录失败",
                                    subtitle = colState.message,
                                    buttonText = "重试",
                                    focusRequester = actionReq,
                                    onAction = { retryTick++ },
                                    onDown = { runCatching { saveReq.requestFocus() }; true }
                                )
                            }

                            is MillerLoadState.Ready -> {
                                if (colState.dirs.isEmpty()) {
                                    if (isCurrent) {
                                        DrawerEmptyActionState(
                                            title = "此目录没有子文件夹",
                                            subtitle = if (columns.size > 1) "可按返回键回到上一级继续选择" else "网盘根目录为空",
                                            buttonText = if (columns.size > 1) "返回上一级" else "关闭",
                                            focusRequester = actionReq,
                                            onAction = { handleBack() },
                                            onDown = { runCatching { saveReq.requestFocus() }; true }
                                        )
                                    }
                                } else {
                                    val directLooseCount = remember(col.path, activeProvider, library) {
                                        if (isCurrent && col.path != "/") rlDirectLooseMediaCount(library, activeProvider, col.path) else 0
                                    }
                                    val listState = listStateFor(col.fid)
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        if (directLooseCount > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(bottom = metrics.itemGapSm)
                                                    .clip(RoundedCornerShape(metrics.tagRadius))
                                                    .background(LibraryColors.Surface)
                                                    .border(metrics.hairlineWidth, LibraryColors.Hairline, RoundedCornerShape(metrics.tagRadius))
                                                    .padding(horizontal = metrics.drawerLooseBannerPaddingH, vertical = metrics.drawerLooseBannerPaddingV)
                                            ) {
                                                Text(
                                                    text = "当前目录另有 $directLooseCount 部散落影片（仅勾选整个「${col.name}」时一并同步）",
                                                    style = metrics.auxStyle.copy(color = LibraryColors.TextSecondary),
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        LazyColumn(
                                            state = listState,
                                            verticalArrangement = Arrangement.spacedBy(metrics.itemGapSm),
                                            contentPadding = PaddingValues(vertical = metrics.itemGapSm / 2),
                                            modifier = Modifier.weight(1f).fillMaxWidth()
                                        ) {
                                        itemsIndexed(colState.dirs, key = { _, e -> "${col.fid}:${e.fid}" }) { idx, entry ->
                                            val itemKey = "${col.fid}:${entry.fid}"
                                            val isLastRow = idx == colState.dirs.lastIndex
                                            if (!isCurrent) {
                                                val isActivePath = entry.fid == activeChildFid
                                                MillerParentRow(
                                                    entry = entry,
                                                    isActivePath = isActivePath,
                                                    focusRequester = rowReq(itemKey),
                                                    onFocused = {
                                                        focusZone = "parent"
                                                        lastFocusedEntryByCol[col.fid] = entry.fid
                                                        lastFocusedWasCheckByCol[col.fid] = false
                                                    },
                                                    onClick = {
                                                        // 切换父栏分支：截断到 globalIdx 并压入该分支
                                                        while (columns.size > globalIdx + 1) {
                                                            columns.removeAt(columns.lastIndex)
                                                        }
                                                        columns.add(MillerColumnNode(entry.fid, entry.name, entry.path))
                                                    },
                                                    onLeft = {
                                                        if (localIdx > 0) {
                                                            val prevCol = visibleCols[localIdx - 1]
                                                            val targetFid = columns.getOrNull(globalIdx)?.fid ?: ""
                                                            runCatching { rowReq("${prevCol.fid}:$targetFid").requestFocus() }
                                                        }
                                                        true
                                                    },
                                                    onRight = {
                                                        val nextCol = visibleCols[localIdx + 1]
                                                        val nextChild = (dirCache[nextCol.fid] as? MillerLoadState.Ready)?.dirs?.firstOrNull()
                                                        if (nextChild != null) {
                                                            runCatching { rowReq("${nextCol.fid}:${nextChild.fid}").requestFocus() }
                                                        }
                                                        true
                                                    },
                                                    onUp = {
                                                        if (idx > 0) {
                                                            focusRowOrScroll(col.fid, colState.dirs, idx - 1, focusCheck = false)
                                                        }
                                                        true
                                                    },
                                                    onDown = {
                                                        if (idx < colState.dirs.lastIndex) {
                                                            focusRowOrScroll(col.fid, colState.dirs, idx + 1, focusCheck = false)
                                                        } else {
                                                            runCatching { saveReq.requestFocus() }
                                                        }
                                                        true
                                                    }
                                                )
                                            } else {
                                                val checkState = computeTriState(entry.fid, entry.path)
                                                val matchedItem = remember(entry.path, library) {
                                                    val prefix = entry.path.trimEnd('/') + "/"
                                                    library.firstOrNull { item ->
                                                        item.sourcePath.startsWith(prefix) ||
                                                            item.files.any { it.path.startsWith(prefix) }
                                                    }
                                                }
                                                val thumbModel = remember(matchedItem) {
                                                    matchedItem?.let { store.resolveCoverModel(it) }
                                                }
                                                val syncedCount = remember(entry.path, library) {
                                                    rlAttributedCount(
                                                        library,
                                                        listOf(ScanRoot(entry.fid, entry.name, entry.path, activeProvider))
                                                    )
                                                }
                                                MillerCurrentRow(
                                                    entry = entry,
                                                    thumbModel = thumbModel,
                                                    syncedCount = syncedCount,
                                                    checkState = checkState,
                                                    rowRequester = rowReq(itemKey),
                                                    checkRequester = checkReq(itemKey),
                                                    onRowFocused = {
                                                        focusZone = "row"
                                                        lastFocusedEntryByCol[col.fid] = entry.fid
                                                        lastFocusedWasCheckByCol[col.fid] = false
                                                    },
                                                    onCheckFocused = {
                                                        focusZone = "check"
                                                        lastFocusedEntryByCol[col.fid] = entry.fid
                                                        lastFocusedWasCheckByCol[col.fid] = true
                                                    },
                                                    onEnterFolder = {
                                                        columns.add(MillerColumnNode(entry.fid, entry.name, entry.path))
                                                    },
                                                    onToggleCheck = { toggleFolderCheck(entry) },
                                                    onLongPressAll = { toggleFolderCheck(entry, forceSubtreeToast = true) },
                                                    onRowLeft = {
                                                        if (localIdx > 0) {
                                                            val prevCol = visibleCols[localIdx - 1]
                                                            runCatching { rowReq("${prevCol.fid}:${col.fid}").requestFocus() }
                                                        }
                                                        true
                                                    },
                                                    onRowRight = {
                                                        runCatching { checkReq(itemKey).requestFocus() }
                                                        true
                                                    },
                                                    onCheckLeft = {
                                                        runCatching { rowReq(itemKey).requestFocus() }
                                                        true
                                                    },
                                                    onUp = {
                                                        if (idx > 0) {
                                                            val wantCheck = focusZone == "check"
                                                            focusRowOrScroll(col.fid, colState.dirs, idx - 1, focusCheck = wantCheck)
                                                        }
                                                        true
                                                    },
                                                    onDown = {
                                                        if (idx < colState.dirs.lastIndex) {
                                                            val wantCheck = focusZone == "check"
                                                            focusRowOrScroll(col.fid, colState.dirs, idx + 1, focusCheck = wantCheck)
                                                        } else {
                                                            runCatching { saveReq.requestFocus() }
                                                        }
                                                        true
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
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(metrics.hairlineWidth)
                    .background(LibraryColors.Hairline)
            )

            // 3. 固定底部操作栏
            DrawerBottomBar(
                statText = bottomStatText,
                saveRequester = saveReq,
                cancelRequester = cancelReq,
                onBottomFocused = { focusZone = "bottom" },
                onSave = { doSave() },
                onCancel = { requestDismissWithCheck() },
                onUp = {
                    val ready = dirCache[currentCol.fid] as? MillerLoadState.Ready
                    val dirs = ready?.dirs.orEmpty()
                    if (dirs.isEmpty()) {
                        runCatching { actionReq.requestFocus() }
                        true
                    } else {
                        val ls = listStateFor(currentCol.fid)
                        val rememberedFid = lastFocusedEntryByCol[currentCol.fid]
                        val wantCheck = lastFocusedWasCheckByCol[currentCol.fid] == true
                        // 1) 优先恢复上次离开前的行
                        if (rememberedFid != null) {
                            val remReq = if (wantCheck) checkReq("${currentCol.fid}:$rememberedFid") else rowReq("${currentCol.fid}:$rememberedFid")
                            if (runCatching { remReq.requestFocus() }.isSuccess) {
                                return@DrawerBottomBar true
                            }
                            if (wantCheck && runCatching { rowReq("${currentCol.fid}:$rememberedFid").requestFocus() }.isSuccess) {
                                return@DrawerBottomBar true
                            }
                        }
                        // 2) 其次落到当前视口最后一个可见项
                        val lastVisIdx = ls.layoutInfo.visibleItemsInfo.lastOrNull()?.index
                        if (lastVisIdx != null) {
                            val visEntry = dirs.getOrNull(lastVisIdx)
                            if (visEntry != null && runCatching { rowReq("${currentCol.fid}:${visEntry.fid}").requestFocus() }.isSuccess) {
                                return@DrawerBottomBar true
                            }
                        }
                        // 3) 兜底：滚动到目标项（优先 rememberedFid，否则末项）并重试请求焦点
                        val fallbackIdx = rememberedFid?.let { fid -> dirs.indexOfFirst { it.fid == fid }.takeIf { it >= 0 } }
                            ?: dirs.lastIndex
                        focusRowOrScroll(currentCol.fid, dirs, fallbackIdx, focusCheck = false)
                        true
                    }
                }
            )
        }

        // 未保存改动二次确认弹窗（默认焦点在「继续编辑」）
        LibraryConfirmDialog(
            visible = showLeaveConfirm,
            title = "放弃更改？",
            message = "你有未保存的文件夹选择更改，退出后将不会生效。",
            confirmText = "放弃更改",
            cancelText = "继续编辑",
            isDanger = true,
            onCancel = {
                showLeaveConfirm = false
                pendingFocusTarget = "cancel"
                focusTick++
            },
            onConfirm = {
                showLeaveConfirm = false
                onDismiss()
            }
        )
    }
}

@Composable
private fun DrawerHeader(
    provider: String,
    sourceTitle: String,
    pathBreadcrumb: String,
    hintText: String
) {
    val metrics = LibraryTheme.metrics
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = metrics.drawerHeaderPaddingH, vertical = metrics.drawerHeaderPaddingV)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metrics.itemGapMd),
            modifier = Modifier.weight(1f)
        ) {
            SourceBrandLogo(provider = provider, size = metrics.menuHeaderIconSize)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "选择同步文件夹", style = metrics.sectionTitleStyle, maxLines = 1)
                Text(
                    text = "$sourceTitle · $pathBreadcrumb",
                    style = metrics.auxStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(metrics.itemGapLg))
        Text(
            text = hintText,
            style = metrics.auxStyle.copy(color = LibraryColors.TextTertiary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MillerParentRow(
    entry: QuarkFileEntry,
    isActivePath: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLeft: () -> Boolean,
    onRight: () -> Boolean,
    onUp: () -> Boolean = { false },
    onDown: () -> Boolean
) {
    val metrics = LibraryTheme.metrics
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = remember(metrics.menuItemRadius) { RoundedCornerShape(metrics.menuItemRadius) }

    val bg = when {
        focused -> LibraryColors.AccentLight
        isActivePath -> LibraryColors.SecondaryButtonBg
        else -> LibraryColors.Transparent
    }
    val fg = when {
        focused -> LibraryColors.OnLight
        isActivePath -> LibraryColors.TextPrimary
        else -> LibraryColors.TextSecondary
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(metrics.drawerParentRowHeight)
            .clip(shape)
            .background(bg, shape)
            .focusRequester(focusRequester)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .tvKeyHandler(
                onClick = onClick,
                onLeft = onLeft,
                onRight = onRight,
                onUp = onUp,
                onDown = onDown
            )
            .focusable(interactionSource = interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = metrics.itemGapMd)
    ) {
        Icon(
            imageVector = Icons.Rounded.Folder,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(metrics.iconSm)
        )
        Spacer(Modifier.width(metrics.itemGapSm))
        Text(
            text = entry.name,
            style = metrics.auxStyle.copy(color = fg, fontWeight = if (isActivePath || focused) FontWeight.SemiBold else FontWeight.Normal),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = fg.copy(alpha = 0.7f),
            modifier = Modifier.size(metrics.iconSm)
        )
    }
}

@Composable
private fun MillerCurrentRow(
    entry: QuarkFileEntry,
    thumbModel: Any?,
    syncedCount: Int,
    checkState: TriCheckState,
    rowRequester: FocusRequester,
    checkRequester: FocusRequester,
    onRowFocused: () -> Unit,
    onCheckFocused: () -> Unit,
    onEnterFolder: () -> Unit,
    onToggleCheck: () -> Unit,
    onLongPressAll: () -> Unit,
    onRowLeft: () -> Boolean,
    onRowRight: () -> Boolean,
    onCheckLeft: () -> Boolean,
    onUp: () -> Boolean = { false },
    onDown: () -> Boolean
) {
    val metrics = LibraryTheme.metrics
    val context = LocalContext.current
    val density = LocalDensity.current
    val rowInteraction = remember { MutableInteractionSource() }
    val rowFocused by rowInteraction.collectIsFocusedAsState()
    val checkInteraction = remember { MutableInteractionSource() }
    val checkFocused by checkInteraction.collectIsFocusedAsState()

    val shape = remember(metrics.menuItemRadius) { RoundedCornerShape(metrics.menuItemRadius) }
    val thumbShape = remember(metrics.tagRadius) { RoundedCornerShape(metrics.tagRadius) }
    val tags = remember(entry.name) { parseFolderTags(entry.name) }
    val year = remember(entry.name) { parseFolderYear(entry.name) }
    val metaLine = remember(year, syncedCount) {
        buildList {
            if (!year.isNullOrBlank()) add(year)
            add("包含子文件夹")
            if (syncedCount > 0) add("已收录 $syncedCount 部")
        }.joinToString(" · ")
    }

    val anyFocused = rowFocused || checkFocused
    val rowBg = if (anyFocused) LibraryColors.AccentLight else LibraryColors.Surface.copy(alpha = 0.55f)
    val titleColor = if (anyFocused) LibraryColors.OnLight else LibraryColors.TextPrimary
    val metaColor = if (anyFocused) LibraryColors.OnLight.copy(alpha = 0.72f) else LibraryColors.TextSecondary
    val tagBg = if (anyFocused) LibraryColors.OnLight.copy(alpha = 0.12f) else LibraryColors.StatusBadgeBgNeutral
    val tagFg = if (anyFocused) LibraryColors.OnLight else LibraryColors.TextSecondary

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(metrics.drawerRowHeight)
            .clip(shape)
            .background(rowBg, shape)
            .padding(horizontal = metrics.itemGapMd)
    ) {
        // 左侧主体：点击进入下一级目录，长按全选/取消子文件夹
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .focusRequester(rowRequester)
                .onFocusChanged { if (it.isFocused) onRowFocused() }
                .tvKeyHandler(
                    onClick = onEnterFolder,
                    onLongPress = onLongPressAll,
                    onLeft = onRowLeft,
                    onRight = onRowRight,
                    onUp = onUp,
                    onDown = onDown
                )
                .focusable(interactionSource = rowInteraction)
                .clickable(interactionSource = rowInteraction, indication = null, onClick = onEnterFolder)
                .padding(end = metrics.itemGapMd)
        ) {
            if (thumbModel != null) {
                val tw = with(density) { metrics.drawerThumbWidth.roundToPx().coerceAtLeast(24) }
                val th = with(density) { metrics.drawerThumbHeight.roundToPx().coerceAtLeast(32) }
                val req = remember(thumbModel, tw, th) {
                    ImageRequest.Builder(context)
                        .data(thumbModel)
                        .size(tw, th)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = req,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(metrics.drawerThumbWidth, metrics.drawerThumbHeight)
                        .clip(thumbShape)
                        .background(LibraryColors.CardPlaceholderBase, thumbShape)
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(metrics.drawerThumbWidth, metrics.drawerThumbHeight)
                        .clip(thumbShape)
                        .background(
                            if (anyFocused) LibraryColors.OnLight.copy(alpha = 0.08f)
                            else LibraryColors.CardPlaceholderBase,
                            thumbShape
                        )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = if (anyFocused) LibraryColors.OnLight else LibraryColors.TextSecondary,
                        modifier = Modifier.size(metrics.iconMd)
                    )
                }
            }

            Spacer(Modifier.width(metrics.itemGapMd))

            Column(
                verticalArrangement = Arrangement.spacedBy(metrics.itemGapSm / 2),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(metrics.itemGapSm)
                ) {
                    Text(
                        text = entry.name,
                        style = metrics.bodyMediumStyle.copy(
                            color = titleColor,
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    tags.take(3).forEach { tag ->
                        Text(
                            text = tag,
                            style = metrics.auxStyle.copy(color = tagFg),
                            modifier = Modifier
                                .clip(RoundedCornerShape(metrics.tagRadius))
                                .background(tagBg)
                                .padding(horizontal = metrics.drawerTagPaddingH, vertical = metrics.drawerTagPaddingV),
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = metaLine,
                    style = metrics.auxStyle.copy(color = metaColor),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = metaColor,
                modifier = Modifier.size(metrics.iconSm)
            )
        }

        // 右侧独立可聚焦三态勾选框（紧凑胶囊，无巨大空心圆圈）
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(
                    if (checkFocused) LibraryColors.OnLight.copy(alpha = 0.14f)
                    else LibraryColors.Transparent,
                    RoundedCornerShape(50)
                )
                .focusRequester(checkRequester)
                .onFocusChanged { if (it.isFocused) onCheckFocused() }
                .tvKeyHandler(
                    onClick = onToggleCheck,
                    onLongPress = onLongPressAll,
                    onLeft = onCheckLeft,
                    onRight = { true },
                    onUp = onUp,
                    onDown = onDown
                )
                .focusable(interactionSource = checkInteraction)
                .clickable(interactionSource = checkInteraction, indication = null, onClick = onToggleCheck)
                .padding(horizontal = metrics.drawerCheckPillPaddingH, vertical = metrics.drawerCheckPillPaddingV)
        ) {
            TriStateCheckbox(state = checkState, onLightSurface = anyFocused)
            if (checkFocused) {
                Spacer(Modifier.width(metrics.itemGapSm))
                Text(
                    text = if (checkState == TriCheckState.CHECKED) "取消" else "勾选",
                    style = metrics.auxStyle.copy(
                        color = LibraryColors.OnLight,
                        fontWeight = FontWeight.SemiBold
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun DrawerSkeletonList(compact: Boolean) {
    val metrics = LibraryTheme.metrics
    Column(verticalArrangement = Arrangement.spacedBy(metrics.itemGapMd)) {
        repeat(if (compact) 5 else 6) {
            SkeletonBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) metrics.drawerParentRowHeight else metrics.drawerRowHeight),
                cornerRadius = metrics.menuItemRadius
            )
        }
    }
}

@Composable
private fun DrawerEmptyActionState(
    title: String,
    subtitle: String,
    buttonText: String,
    focusRequester: FocusRequester,
    onAction: () -> Unit,
    onDown: () -> Boolean
) {
    val metrics = LibraryTheme.metrics
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(metrics.dialogPadding)
    ) {
        Text(text = title, style = metrics.cardTitleStyle)
        Spacer(Modifier.height(metrics.itemGapSm))
        Text(text = subtitle, style = metrics.auxStyle)
        Spacer(Modifier.height(metrics.sectionHeaderGap))
        PillButton(
            text = buttonText,
            onClick = onAction,
            primary = true,
            focusRequester = focusRequester,
            onDown = onDown
        )
    }
}

@Composable
private fun DrawerBottomBar(
    statText: String,
    saveRequester: FocusRequester,
    cancelRequester: FocusRequester,
    onBottomFocused: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onUp: () -> Boolean
) {
    val metrics = LibraryTheme.metrics

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .height(metrics.drawerBottomBarHeight)
            .padding(horizontal = metrics.drawerHeaderPaddingH)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = statText, style = metrics.bodyMediumStyle, maxLines = 1)
            Text(
                text = "取消勾选仅从媒体库移除，不删除网盘文件",
                style = metrics.auxStyle.copy(color = LibraryColors.TextTertiary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(metrics.itemGapLg))
        Row(horizontalArrangement = Arrangement.spacedBy(metrics.itemGapLg)) {
            PillButton(
                text = "取消",
                onClick = onCancel,
                primary = false,
                focusRequester = cancelRequester,
                onFocused = onBottomFocused,
                onUp = onUp,
                onLeft = { true },
                onRight = { runCatching { saveRequester.requestFocus() }; true },
                onDown = { true }
            )
            PillButton(
                text = "保存并同步",
                onClick = onSave,
                primary = true,
                focusRequester = saveRequester,
                onFocused = onBottomFocused,
                onUp = onUp,
                onLeft = { runCatching { cancelRequester.requestFocus() }; true },
                onRight = { true },
                onDown = { true }
            )
        }
    }
}

/* ============================================================
 * Preview（3 栏 Miller Columns 假数据预览，不进正式页面）
 * ============================================================ */
@Preview(widthDp = 960, heightDp = 540, showBackground = true, backgroundColor = 0xFF0A0A0C)
@Composable
private fun RlFolderDrawerPreview() {
    LibraryTheme {
        val metrics = LibraryTheme.metrics
        Box(modifier = Modifier.fillMaxSize().background(LibraryColors.BgGradient)) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxWidth(LibraryDesignBase.DrawerWidthFraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(topStart = metrics.drawerLeftRadius, bottomStart = metrics.drawerLeftRadius))
                    .background(LibraryColors.SurfaceElevated)
                    .border(metrics.hairlineWidth, LibraryColors.Hairline, RoundedCornerShape(topStart = metrics.drawerLeftRadius, bottomStart = metrics.drawerLeftRadius))
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    DrawerHeader(
                        provider = RlSourceKey.QUARK,
                        sourceTitle = "夸克网盘",
                        pathBreadcrumb = "全部文件 / 影视 / 电影",
                        hintText = "← → 切换层级 OK 勾选 长按 全选子文件夹"
                    )
                    Box(modifier = Modifier.fillMaxWidth().height(metrics.hairlineWidth).background(LibraryColors.Hairline))
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        Box(modifier = Modifier.weight(0.22f).fillMaxHeight().padding(metrics.drawerColPadding)) {
                            MillerParentRow(
                                entry = QuarkFileEntry("1", "影视", isDir = true),
                                isActivePath = true,
                                focusRequester = remember { FocusRequester() },
                                onFocused = {}, onClick = {}, onLeft = { true }, onRight = { true }, onDown = { true }
                            )
                        }
                        Box(modifier = Modifier.fillMaxHeight().width(metrics.hairlineWidth).background(LibraryColors.Hairline))
                        Box(modifier = Modifier.weight(0.24f).fillMaxHeight().padding(metrics.drawerColPadding)) {
                            MillerParentRow(
                                entry = QuarkFileEntry("2", "电影", isDir = true),
                                isActivePath = true,
                                focusRequester = remember { FocusRequester() },
                                onFocused = {}, onClick = {}, onLeft = { true }, onRight = { true }, onDown = { true }
                            )
                        }
                        Box(modifier = Modifier.fillMaxHeight().width(metrics.hairlineWidth).background(LibraryColors.Hairline))
                        Box(modifier = Modifier.weight(0.54f).fillMaxHeight().padding(metrics.drawerColPadding)) {
                            Column(verticalArrangement = Arrangement.spacedBy(metrics.itemGapSm)) {
                                MillerCurrentRow(
                                    entry = QuarkFileEntry("3", "沙丘2 2024 4K REMUX HDR", isDir = true, path = "/影视/电影/沙丘2"),
                                    thumbModel = null,
                                    syncedCount = 1,
                                    checkState = TriCheckState.CHECKED,
                                    rowRequester = remember { FocusRequester() },
                                    checkRequester = remember { FocusRequester() },
                                    onRowFocused = {}, onCheckFocused = {}, onEnterFolder = {},
                                    onToggleCheck = {}, onLongPressAll = {},
                                    onRowLeft = { true }, onRowRight = { true }, onCheckLeft = { true }, onDown = { true }
                                )
                                MillerCurrentRow(
                                    entry = QuarkFileEntry("4", "科幻合集 1080p", isDir = true, path = "/影视/电影/科幻合集"),
                                    thumbModel = null,
                                    syncedCount = 4,
                                    checkState = TriCheckState.INDETERMINATE,
                                    rowRequester = remember { FocusRequester() },
                                    checkRequester = remember { FocusRequester() },
                                    onRowFocused = {}, onCheckFocused = {}, onEnterFolder = {},
                                    onToggleCheck = {}, onLongPressAll = {},
                                    onRowLeft = { true }, onRowRight = { true }, onCheckLeft = { true }, onDown = { true }
                                )
                            }
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(metrics.hairlineWidth).background(LibraryColors.Hairline))
                    DrawerBottomBar(
                        statText = "已选 3 个文件夹 · 约 25 部",
                        saveRequester = remember { FocusRequester() },
                        cancelRequester = remember { FocusRequester() },
                        onBottomFocused = {}, onSave = {}, onCancel = {}, onUp = { true }
                    )
                }
            }
        }
    }
}
