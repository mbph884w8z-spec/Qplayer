package com.quarkbox.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.quarkbox.app.data.AppStore
import com.quarkbox.app.data.EmbyAuthException
import com.quarkbox.app.data.EmbyClient
import com.quarkbox.app.data.EmbyMediaRepository
import com.quarkbox.app.data.EmbyUrlHelper
import com.quarkbox.app.data.EmbyView
import com.quarkbox.app.data.LOCAL_LIBRARY_SOURCE_ID
import com.quarkbox.app.data.SourceCredentialStore
import com.quarkbox.app.data.SourceRecord
import com.quarkbox.app.data.embySourceId
import com.quarkbox.app.ui.library.LibraryColors
import com.quarkbox.app.ui.library.LibraryConfirmDialog
import com.quarkbox.app.ui.library.LibraryTheme
import com.quarkbox.app.ui.library.PillButton
import com.quarkbox.app.ui.library.SkeletonBox
import com.quarkbox.app.ui.library.SourceBrandLogo
import com.quarkbox.app.ui.library.tvKeyHandler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun viewCollectionLabel(collectionType: String): String = when (collectionType.lowercase()) {
    "movies" -> "电影库"
    "tvshows" -> "剧集库"
    "boxsets" -> "合集"
    "mixed" -> "混合媒体"
    else -> "媒体库"
}

/**
 * Emby 服务器管理页：
 * - 显示规范化地址（含反代子路径）、连接状态、当前账号；
 * - 实时「连接检测」（显示真实服务器名、版本与往返延迟 ms，或过期提示）；
 * - 媒体分区（Views）显示开关（已过滤音乐/直播分区），即时持久化 `hiddenViewIds` 并刷新隔离仓库；
 * - 支持「编辑 / 重新登录」与「移除来源」（危险操作二次确认，默认焦点在「取消」）。
 */
@Composable
internal fun EmbyManageOverlay(
    record: SourceRecord,
    store: AppStore,
    embyClient: EmbyClient,
    embyMediaRepository: EmbyMediaRepository,
    onEditRelogin: () -> Unit,
    onDeleted: () -> Unit,
    onDismiss: () -> Unit,
    toastHost: (String) -> Unit
) {
    val metrics = LibraryTheme.metrics
    val scope = rememberCoroutineScope()
    val serverUrl = remember(record.host, record.port, record.sharePath) {
        runCatching { EmbyUrlHelper.baseUrl(embyClient.resolveEndpoint(record)) }
            .getOrDefault("${record.host}:${record.port}")
    }

    var views by remember(record.id) { mutableStateOf<List<EmbyView>>(emptyList()) }
    var loadingViews by remember(record.id) { mutableStateOf(true) }
    var viewsError by remember(record.id) { mutableStateOf("") }
    var tokenExpired by remember(record.id) { mutableStateOf(false) }

    var testing by remember(record.id) { mutableStateOf(false) }
    var testSummary by remember(record.id) { mutableStateOf("") }
    var testFailed by remember(record.id) { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val testBtnReq = remember { FocusRequester() }
    val editBtnReq = remember { FocusRequester() }
    val deleteBtnReq = remember { FocusRequester() }
    val closeBtnReq = remember { FocusRequester() }

    LaunchedEffect(record.id) {
        loadingViews = true
        viewsError = ""
        tokenExpired = false
        try {
            views = embyClient.fetchViews(record.id)
        } catch (e: EmbyAuthException) {
            tokenExpired = e.tokenExpired
            viewsError = e.message ?: "Emby 登录已失效"
        } catch (e: Exception) {
            viewsError = e.message ?: "无法加载分区列表"
        } finally {
            loadingViews = false
        }
    }

    LaunchedEffect(Unit) {
        repeat(8) {
            delay(40)
            if (runCatching { testBtnReq.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    fun runConnectionTest() {
        if (testing) return
        testing = true
        testSummary = ""
        testFailed = false
        scope.launch {
            val start = System.currentTimeMillis()
            try {
                val info = embyClient.testConnection(record.id)
                val rtt = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                tokenExpired = false
                testFailed = false
                val verPart = if (info.version.isNotBlank()) " v${info.version}" else ""
                testSummary = "已连通 · ${info.serverName}$verPart · ${rtt} ms"
                if (views.isEmpty()) {
                    viewsError = ""
                    views = runCatching { embyClient.fetchViews(record.id) }.getOrDefault(views)
                }
            } catch (e: EmbyAuthException) {
                testFailed = true
                tokenExpired = e.tokenExpired
                testSummary = e.message ?: "登录已失效，请重新登录"
            } catch (e: Exception) {
                testFailed = true
                testSummary = e.message ?: "连接检测失败"
            } finally {
                testing = false
            }
        }
    }

    fun toggleView(viewId: String) {
        val currentHidden = record.hiddenViewIds.toMutableSet()
        if (currentHidden.contains(viewId)) currentHidden.remove(viewId) else currentHidden.add(viewId)
        val updatedHidden = currentHidden.toList()
        store.updateConfig { cfg ->
            cfg.copy(
                sources = cfg.sources.map { s ->
                    if (s.id == record.id) s.copy(hiddenViewIds = updatedHidden) else s
                }
            )
        }
        scope.launch {
            embyMediaRepository.loadServerCatalog(record.id, forceRefresh = true)
        }
    }

    BackHandler(enabled = !showDeleteConfirm) { onDismiss() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC8000000))
            .zIndex(25f)
            .onPreviewKeyEvent { ev ->
                if (ev.key == Key.Back && ev.type == KeyEventType.KeyDown && !showDeleteConfirm) {
                    onDismiss()
                    true
                } else false
            }
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(780.dp)
                .background(Color(0xFF16181D))
                .border(metrics.hairlineWidth, Color(0x28FFFFFF))
                .padding(horizontal = 32.dp, vertical = 22.dp)
        ) {
            // 顶部标题与状态
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(metrics.itemGapMd),
                modifier = Modifier.fillMaxWidth()
            ) {
                SourceBrandLogo(provider = "emby", size = 44.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = record.name.ifBlank { "Emby" },
                            style = metrics.sectionTitleStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        StatusPillBadge(
                            label = if (tokenExpired) "登录已过期" else "已连接",
                            tone = if (tokenExpired) RlStatusTone.DANGER else RlStatusTone.SUCCESS,
                            showDot = true
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = buildString {
                            append(serverUrl)
                            if (record.username.isNotBlank()) append(" · ${record.username}")
                        },
                        style = metrics.auxStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                PillButton(
                    text = "关闭",
                    onClick = onDismiss,
                    primary = false,
                    focusRequester = closeBtnReq
                )
            }

            Spacer(Modifier.height(14.dp))

            // 操作按钮栏
            Row(
                horizontalArrangement = Arrangement.spacedBy(metrics.itemGapMd),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PillButton(
                    text = if (testing) "检测中…" else "连接检测",
                    onClick = { runConnectionTest() },
                    primary = true,
                    syncing = testing,
                    focusRequester = testBtnReq,
                    onRight = { runCatching { editBtnReq.requestFocus() }; true }
                )
                PillButton(
                    text = "编辑 / 重新登录",
                    onClick = onEditRelogin,
                    primary = false,
                    focusRequester = editBtnReq,
                    onLeft = { runCatching { testBtnReq.requestFocus() }; true },
                    onRight = { runCatching { deleteBtnReq.requestFocus() }; true }
                )
                PillButton(
                    text = "移除来源",
                    onClick = { showDeleteConfirm = true },
                    primary = false,
                    focusRequester = deleteBtnReq,
                    onLeft = { runCatching { editBtnReq.requestFocus() }; true }
                )
            }

            if (testSummary.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = testSummary,
                    style = metrics.auxStyle.copy(
                        color = if (testFailed) LibraryColors.Danger else LibraryColors.Success
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = "首页显示分区（已自动过滤音乐与直播）",
                style = metrics.bodyStyle.copy(fontWeight = FontWeight.SemiBold, color = LibraryColors.TextPrimary),
                maxLines = 1
            )
            Spacer(Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    loadingViews -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(3) {
                            SkeletonBox(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                                cornerRadius = metrics.menuItemRadius
                            )
                        }
                    }
                    viewsError.isNotBlank() -> Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(metrics.menuItemRadius))
                            .background(LibraryColors.Surface)
                            .border(metrics.hairlineWidth, LibraryColors.Hairline, RoundedCornerShape(metrics.menuItemRadius))
                            .padding(20.dp)
                    ) {
                        Text(
                            text = viewsError,
                            style = metrics.bodyStyle.copy(color = LibraryColors.Danger)
                        )
                    }
                    views.isEmpty() -> Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(metrics.menuItemRadius))
                            .background(LibraryColors.Surface)
                            .padding(20.dp)
                    ) {
                        Text(
                            text = "未发现可显示的影视分区",
                            style = metrics.bodyStyle.copy(color = LibraryColors.TextSecondary)
                        )
                    }
                    else -> LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(views, key = { _, v -> v.id }) { _, view ->
                            val visible = view.id !in record.hiddenViewIds
                            EmbyViewToggleRow(
                                view = view,
                                checked = visible,
                                onToggle = { toggleView(view.id) }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = "仅通过 Keystore 加密保存 Token，绝不保存密码 · 按返回键关闭",
                style = metrics.auxStyle.copy(color = LibraryColors.TextTertiary),
                maxLines = 1
            )
        }

        if (showDeleteConfirm) {
            LibraryConfirmDialog(
                visible = true,
                title = "移除「${record.name.ifBlank { "Emby" }}」？",
                message = "将清除本机保存的 Emby Token 与服务器记录，不会修改 Emby 服务器上的任何数据。",
                confirmText = "移除来源",
                cancelText = "取消",
                isDanger = true,
                onConfirm = {
                    showDeleteConfirm = false
                    SourceCredentialStore.removeEmbyToken(store.appContext, record.id)
                    SourceCredentialStore.removePassword(store.appContext, record.id)
                    SourceCredentialStore.removeCertFingerprint(store.appContext, record.id)
                    embyMediaRepository.clearServer(record.id)
                    val targetSrcId = embySourceId(record.id)
                    store.updateConfig { cfg ->
                        cfg.copy(
                            sources = cfg.sources.filterNot { it.id == record.id },
                            activeSourceId = if (cfg.activeSourceId == targetSrcId) {
                                LOCAL_LIBRARY_SOURCE_ID
                            } else cfg.activeSourceId
                        )
                    }
                    toastHost("已移除「${record.name.ifBlank { "Emby" }}」")
                    onDeleted()
                },
                onCancel = { showDeleteConfirm = false }
            )
        }
    }
}

@Composable
private fun EmbyViewToggleRow(
    view: EmbyView,
    checked: Boolean,
    onToggle: () -> Unit
) {
    val metrics = LibraryTheme.metrics
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = remember(metrics.menuItemRadius) { RoundedCornerShape(metrics.menuItemRadius) }

    val bg = if (focused) LibraryColors.AccentLight else Color(0xFF20232A)
    val titleColor = if (focused) LibraryColors.OnLight else LibraryColors.TextPrimary
    val subColor = if (focused) LibraryColors.OnLight.copy(alpha = 0.72f) else LibraryColors.TextSecondary

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(shape)
            .background(bg, shape)
            .border(metrics.hairlineWidth, if (focused) Color.Transparent else Color(0x1EFFFFFF), shape)
            .tvKeyHandler(onClick = onToggle)
            .focusable(interactionSource = interaction)
            .clickable(interactionSource = interaction, indication = null) { onToggle() }
            .padding(horizontal = 16.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = view.name,
                style = metrics.bodyStyle.copy(color = titleColor, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = viewCollectionLabel(view.collectionType),
                style = metrics.auxStyle.copy(color = subColor),
                maxLines = 1
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = { onToggle() },
            modifier = Modifier.scale(0.84f),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = LibraryColors.Success,
                uncheckedThumbColor = LibraryColors.TextSecondary,
                uncheckedTrackColor = Color(0xFF343844)
            )
        )
    }
}
