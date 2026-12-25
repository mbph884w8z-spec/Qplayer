package com.quarkbox.app.ui.library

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import com.quarkbox.app.data.ScanProgressState
import com.quarkbox.app.data.SyncLogEntry
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 通用信息弹窗容器（深色 tvOS 卡片，居中浮层 + scrim 压暗） */
@Composable
private fun LibraryDialogShell(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val metrics = LibraryTheme.metrics
    val shape = remember(metrics.menuRadius) { RoundedCornerShape(metrics.menuRadius) }
    BackHandler(enabled = true) { onDismiss() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .zIndex(30f)
            .background(LibraryColors.Scrim)
            .onPreviewKeyEvent { ev ->
                if (ev.key == Key.Back && ev.type == KeyEventType.KeyDown) {
                    onDismiss()
                    true
                } else {
                    false
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
    ) {
        Column(
            modifier = Modifier
                .width(metrics.infoDialogWidth)
                .clip(shape)
                .background(LibraryColors.SurfaceElevated, shape)
                .border(metrics.hairlineWidth, LibraryColors.Hairline, shape)
                .padding(metrics.dialogPadding)
        ) {
            content()
        }
    }
}

/** 1. 同步状态与日志弹窗（绑定真实 ScanProgressState 与已同步目录） */
@Composable
fun SyncStatusLogDialog(
    visible: Boolean,
    sourceTitle: String,
    provider: String,
    statusLabel: String,
    relativeSyncText: String,
    autoSyncEnabled: Boolean,
    syncedFolders: List<String>,
    mediaCount: Int,
    lastScanAt: Long,
    syncLogs: List<SyncLogEntry>,
    scanState: ScanProgressState,
    onSyncNow: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return
    val metrics = LibraryTheme.metrics
    val closeReq = remember { FocusRequester() }
    val syncReq = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        repeat(6) {
            delay(32)
            if (runCatching { closeReq.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    LibraryDialogShell(onDismiss = onDismiss) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metrics.itemGapMd)
        ) {
            SourceBrandLogo(provider = provider, size = metrics.menuHeaderIconSize)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "$sourceTitle · 同步状态与日志", style = metrics.sectionTitleStyle, maxLines = 1)
                Text(
                    text = "$statusLabel · $relativeSyncText · ${if (autoSyncEnabled) "自动同步已开启" else "自动同步已关闭"}",
                    style = metrics.auxStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(metrics.sectionHeaderGap))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(metrics.hairlineWidth)
                .background(LibraryColors.Hairline)
        )
        Spacer(Modifier.height(metrics.sectionHeaderGap))

        DialogInfoRow("已归属影视", "$mediaCount 部")
        Spacer(Modifier.height(metrics.itemGapSm))
        DialogInfoRow("最近状态", when (scanState.phase) {
            "scanning", "parsing" -> scanState.message.ifBlank { "正在扫描目录…" }
            "metadata" -> scanState.message.ifBlank { "正在匹配海报与信息…" }
            "done" -> scanState.message.ifBlank { "同步已完成" }
            "error" -> scanState.error.ifBlank { scanState.message.ifBlank { "同步失败" } }
            "cancelled" -> "已取消"
            else -> "空闲"
        })
        if (scanState.filesFound > 0) {
            Spacer(Modifier.height(metrics.itemGapSm))
            DialogInfoRow("最近扫描文件", "发现 ${scanState.filesFound} 个视频，过滤 ${scanState.filteredNoiseCount} 个非影视文件")
        }
        Spacer(Modifier.height(metrics.sectionHeaderGap))
        Text(text = "同步记录", style = metrics.bodyMediumStyle)
        Spacer(Modifier.height(metrics.itemGapSm))
        val timeFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
        val displayLogs = remember(syncLogs, lastScanAt, mediaCount) {
            when {
                syncLogs.isNotEmpty() -> syncLogs
                lastScanAt > 0L -> listOf(
                    SyncLogEntry(
                        timestamp = lastScanAt,
                        phase = "done",
                        summary = "上次完成同步 · 当前已收录 $mediaCount 部影视",
                        itemCount = mediaCount
                    )
                )
                else -> emptyList()
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = metrics.infoDialogMaxListHeight)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(metrics.itemGapSm)
        ) {
            if (displayLogs.isEmpty()) {
                Text(
                    text = "暂无同步记录，可点击下方「立即同步」开始首次同步",
                    style = metrics.auxStyle.copy(color = LibraryColors.TextTertiary)
                )
            } else {
                displayLogs.forEach { entry ->
                    val statusTag = when (entry.phase) {
                        "error" -> "失败"
                        "cancelled" -> "已取消"
                        else -> "成功"
                    }
                    val statusColor = when (entry.phase) {
                        "error" -> LibraryColors.Danger
                        "cancelled" -> LibraryColors.TextSecondary
                        else -> LibraryColors.Success
                    }
                    val ts = if (entry.timestamp > 0L) timeFmt.format(Date(entry.timestamp)) else "--"
                    val detailText = entry.error.ifBlank { entry.summary.ifBlank { "已完成同步" } }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(metrics.itemGapMd),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = ts,
                            style = metrics.auxStyle.copy(color = LibraryColors.TextTertiary),
                            maxLines = 1
                        )
                        Text(
                            text = statusTag,
                            style = metrics.auxStyle.copy(color = statusColor, fontWeight = FontWeight.Medium),
                            maxLines = 1
                        )
                        Text(
                            text = detailText,
                            style = metrics.auxStyle.copy(color = LibraryColors.TextPrimary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(metrics.rowGap))
        Row(
            horizontalArrangement = Arrangement.spacedBy(metrics.itemGapLg, Alignment.End),
            modifier = Modifier.fillMaxWidth()
        ) {
            PillButton(
                text = "立即同步",
                onClick = onSyncNow,
                primary = false,
                syncing = scanState.running,
                enabled = !scanState.running,
                focusRequester = syncReq,
                onRight = { runCatching { closeReq.requestFocus() }; true },
                onLeft = { true },
                onUp = { true },
                onDown = { true }
            )
            PillButton(
                text = "关闭",
                onClick = onDismiss,
                primary = true,
                focusRequester = closeReq,
                onLeft = { runCatching { syncReq.requestFocus() }; true },
                onRight = { true },
                onUp = { true },
                onDown = { true }
            )
        }
    }
}

/** 2. 账号与登录信息弹窗 */
@Composable
fun SourceAccountDialog(
    visible: Boolean,
    sourceTitle: String,
    provider: String,
    maskedAccount: String,
    statusLabel: String,
    capacityText: String?,
    capacityFraction: Float?,
    onRelogin: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return
    val metrics = LibraryTheme.metrics
    val closeReq = remember { FocusRequester() }
    val reloginReq = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        repeat(6) {
            delay(32)
            if (runCatching { closeReq.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    LibraryDialogShell(onDismiss = onDismiss) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metrics.itemGapMd)
        ) {
            SourceBrandLogo(provider = provider, size = metrics.menuHeaderIconSize)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "$sourceTitle · 账号与登录", style = metrics.sectionTitleStyle, maxLines = 1)
                Text(text = statusLabel, style = metrics.auxStyle.copy(color = LibraryColors.Success), maxLines = 1)
            }
        }
        Spacer(Modifier.height(metrics.sectionHeaderGap))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(metrics.hairlineWidth)
                .background(LibraryColors.Hairline)
        )
        Spacer(Modifier.height(metrics.sectionHeaderGap))

        DialogInfoRow("当前账号", maskedAccount)
        if (capacityText != null && capacityFraction != null) {
            Spacer(Modifier.height(metrics.itemGapLg))
            DialogInfoRow("空间使用", capacityText)
            Spacer(Modifier.height(metrics.itemGapSm))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(metrics.capacityBarHeight)
                    .clip(RoundedCornerShape(50))
                    .background(LibraryColors.ProgressTrack)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(capacityFraction.coerceIn(0.04f, 1f))
                        .height(metrics.capacityBarHeight)
                        .clip(RoundedCornerShape(50))
                        .background(LibraryColors.AccentInfo)
                )
            }
        }

        Spacer(Modifier.height(metrics.rowGap))
        Row(
            horizontalArrangement = Arrangement.spacedBy(metrics.itemGapLg, Alignment.End),
            modifier = Modifier.fillMaxWidth()
        ) {
            PillButton(
                text = "重新扫码登录",
                onClick = onRelogin,
                primary = false,
                focusRequester = reloginReq,
                onRight = { runCatching { closeReq.requestFocus() }; true },
                onLeft = { true },
                onUp = { true },
                onDown = { true }
            )
            PillButton(
                text = "关闭",
                onClick = onDismiss,
                primary = true,
                focusRequester = closeReq,
                onLeft = { runCatching { reloginReq.requestFocus() }; true },
                onRight = { true },
                onUp = { true },
                onDown = { true }
            )
        }
    }
}

/** 3. 重命名来源弹窗 */
@Composable
fun RenameSourceDialog(
    visible: Boolean,
    defaultTitle: String,
    currentName: String,
    onSave: (String) -> Unit,
    onCancel: () -> Unit
) {
    if (!visible) return
    val metrics = LibraryTheme.metrics
    var text by remember(visible, currentName) { mutableStateOf(currentName) }
    val fieldReq = remember { FocusRequester() }
    val cancelReq = remember { FocusRequester() }
    val saveReq = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        repeat(6) {
            delay(32)
            if (runCatching { fieldReq.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    LibraryDialogShell(onDismiss = onCancel) {
        Text(text = "重命名来源", style = metrics.sectionTitleStyle)
        Spacer(Modifier.height(metrics.itemGapSm))
        Text(
            text = "留空则恢复默认名称「$defaultTitle」",
            style = metrics.auxStyle
        )
        Spacer(Modifier.height(metrics.sectionHeaderGap))
        OutlinedTextField(
            value = text,
            onValueChange = { if (it.length <= 24) text = it },
            singleLine = true,
            textStyle = metrics.bodyStyle,
            placeholder = { Text(defaultTitle, style = metrics.bodyStyle.copy(color = LibraryColors.TextTertiary)) },
            shape = RoundedCornerShape(metrics.menuItemRadius),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = LibraryColors.AccentLight,
                unfocusedBorderColor = LibraryColors.Hairline,
                focusedContainerColor = LibraryColors.Surface,
                unfocusedContainerColor = LibraryColors.Surface,
                focusedTextColor = LibraryColors.TextPrimary,
                unfocusedTextColor = LibraryColors.TextPrimary,
                cursorColor = LibraryColors.AccentLight
            ),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(fieldReq)
        )
        Spacer(Modifier.height(metrics.rowGap))
        Row(
            horizontalArrangement = Arrangement.spacedBy(metrics.itemGapLg, Alignment.End),
            modifier = Modifier.fillMaxWidth()
        ) {
            PillButton(
                text = "取消",
                onClick = onCancel,
                primary = false,
                focusRequester = cancelReq,
                onRight = { runCatching { saveReq.requestFocus() }; true },
                onUp = { runCatching { fieldReq.requestFocus() }; true },
                onLeft = { true },
                onDown = { true }
            )
            PillButton(
                text = "保存",
                onClick = { onSave(text.trim()) },
                primary = true,
                focusRequester = saveReq,
                onLeft = { runCatching { cancelReq.requestFocus() }; true },
                onUp = { runCatching { fieldReq.requestFocus() }; true },
                onRight = { true },
                onDown = { true }
            )
        }
    }
}

/** 4. 分类设置弹窗（命名规则 / 刮削源，直连真实 config.smartIntentFilter 与 config.autoMatch） */
@Composable
fun CategorySettingsDialog(
    visible: Boolean,
    categoryTitle: String,
    smartIntentFilter: Boolean,
    autoMatch: Boolean,
    mappedFolders: List<String>,
    onToggleSmartIntentFilter: (Boolean) -> Unit,
    onToggleAutoMatch: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return
    val metrics = LibraryTheme.metrics
    val firstReq = remember { FocusRequester() }
    val secondReq = remember { FocusRequester() }
    val closeReq = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        repeat(6) {
            delay(32)
            if (runCatching { firstReq.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    LibraryDialogShell(onDismiss = onDismiss) {
        Text(text = "$categoryTitle · 分类设置", style = metrics.sectionTitleStyle)
        Spacer(Modifier.height(metrics.itemGapSm))
        Text(
            text = "作用于全局同步与刮削规则",
            style = metrics.auxStyle
        )
        Spacer(Modifier.height(metrics.sectionHeaderGap))

        DialogToggleRow(
            title = "命名规则与杂项过滤",
            subtitle = "自动解析年份/画质并过滤花絮、预告、录屏等非影视文件",
            checked = smartIntentFilter,
            focusRequester = firstReq,
            onToggle = { onToggleSmartIntentFilter(!smartIntentFilter) },
            onDown = { runCatching { secondReq.requestFocus() }; true },
            onUp = { true }
        )
        Spacer(Modifier.height(metrics.itemGapMd))
        DialogToggleRow(
            title = "自动刮削海报与信息",
            subtitle = "使用豆瓣 / TMDB 自动匹配海报、评分与简介",
            checked = autoMatch,
            focusRequester = secondReq,
            onToggle = { onToggleAutoMatch(!autoMatch) },
            onUp = { runCatching { firstReq.requestFocus() }; true },
            onDown = { runCatching { closeReq.requestFocus() }; true }
        )

        Spacer(Modifier.height(metrics.sectionHeaderGap))
        Text(
            text = "关联目录（${mappedFolders.size}）",
            style = metrics.bodyMediumStyle
        )
        Spacer(Modifier.height(metrics.itemGapSm))
        Text(
            text = if (mappedFolders.isEmpty()) "按文件类型自动归类" else mappedFolders.joinToString("、"),
            style = metrics.auxStyle,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.height(metrics.rowGap))
        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth()
        ) {
            PillButton(
                text = "关闭",
                onClick = onDismiss,
                primary = true,
                focusRequester = closeReq,
                onUp = { runCatching { secondReq.requestFocus() }; true },
                onLeft = { true },
                onRight = { true },
                onDown = { true }
            )
        }
    }
}

@Composable
private fun DialogInfoRow(label: String, value: String) {
    val metrics = LibraryTheme.metrics
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            style = metrics.auxStyle.copy(color = LibraryColors.TextSecondary)
        )
        Spacer(Modifier.width(metrics.cardGap))
        Text(
            text = value,
            style = metrics.bodyMediumStyle,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DialogToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    focusRequester: FocusRequester,
    onToggle: () -> Unit,
    onUp: () -> Boolean,
    onDown: () -> Boolean
) {
    val metrics = LibraryTheme.metrics
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = remember(metrics.menuItemRadius) { RoundedCornerShape(metrics.menuItemRadius) }
    val bg = if (focused) LibraryColors.AccentLight else LibraryColors.Surface
    val fg = if (focused) LibraryColors.OnLight else LibraryColors.TextPrimary
    val sub = if (focused) LibraryColors.OnLight.copy(alpha = 0.72f) else LibraryColors.TextSecondary

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(metrics.dialogToggleRowHeight)
            .clip(shape)
            .background(bg, shape)
            .border(metrics.hairlineWidth, LibraryColors.Hairline, shape)
            .focusRequester(focusRequester)
            .tvKeyHandler(
                onClick = onToggle,
                onUp = onUp,
                onDown = onDown,
                onLeft = { true },
                onRight = { true }
            )
            .focusable(interactionSource = interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onToggle)
            .padding(horizontal = metrics.itemGapLg)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = metrics.bodyMediumStyle.copy(color = fg, fontWeight = FontWeight.SemiBold), maxLines = 1)
            Text(text = subtitle, style = metrics.auxStyle.copy(color = sub), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(metrics.itemGapMd))
        Box(
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
            modifier = Modifier
                .size(metrics.dialogToggleTrackWidth, metrics.dialogToggleTrackHeight)
                .clip(RoundedCornerShape(50))
                .background(
                    when {
                        focused && checked -> LibraryColors.OnLight
                        focused -> LibraryColors.TextTertiary
                        checked -> LibraryColors.Success
                        else -> LibraryColors.TextTertiary
                    }
                )
                .padding(metrics.itemGapSm / 2)
        ) {
            Box(
                modifier = Modifier
                    .size(metrics.dialogToggleThumbSize)
                    .clip(CircleShape)
                    .background(LibraryColors.AccentLight)
            )
        }
    }
}

/** 5. 选择要管理文件夹的来源弹窗（「+ 添加文件夹」入口先选来源） */
@Composable
fun SelectFolderSourceDialog(
    visible: Boolean,
    sources: List<Pair<String, String>>, // (providerKey, displayTitle)
    onSelectProvider: (String) -> Unit,
    onAddNewSource: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return
    val metrics = LibraryTheme.metrics
    val firstReq = remember { FocusRequester() }
    val addReq = remember { FocusRequester() }
    val cancelReq = remember { FocusRequester() }

    LaunchedEffect(sources.size) {
        repeat(6) {
            delay(32)
            val target = if (sources.isNotEmpty()) firstReq else addReq
            if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    LibraryDialogShell(onDismiss = onDismiss) {
        Text(text = "选择来源", style = metrics.sectionTitleStyle, maxLines = 1)
        Spacer(Modifier.height(metrics.itemGapSm / 2))
        Text(
            text = "请选择要管理同步文件夹的网盘来源",
            style = metrics.auxStyle,
            maxLines = 1
        )
        Spacer(Modifier.height(metrics.sectionHeaderGap))

        Column(verticalArrangement = Arrangement.spacedBy(metrics.itemGapSm)) {
            sources.forEachIndexed { idx, (provider, title) ->
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                val shape = remember(metrics.menuItemRadius) { RoundedCornerShape(metrics.menuItemRadius) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(metrics.itemGapMd),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(metrics.sourceChooserRowHeight)
                        .clip(shape)
                        .background(if (focused) LibraryColors.AccentLight else LibraryColors.Surface, shape)
                        .border(metrics.hairlineWidth, LibraryColors.Hairline, shape)
                        .then(if (idx == 0) Modifier.focusRequester(firstReq) else Modifier)
                        .tvKeyHandler(
                            onClick = { onSelectProvider(provider) },
                            onLeft = { true },
                            onRight = { true },
                            onUp = { if (idx == 0) true else false },
                            onDown = {
                                if (idx == sources.lastIndex) {
                                    runCatching { cancelReq.requestFocus() }
                                    true
                                } else false
                            }
                        )
                        .focusable(interactionSource = interaction)
                        .clickable(interactionSource = interaction, indication = null) {
                            onSelectProvider(provider)
                        }
                        .padding(horizontal = metrics.itemGapLg)
                ) {
                    SourceBrandLogo(provider = provider, size = metrics.menuHeaderIconSize)
                    Text(
                        text = title,
                        style = metrics.bodyMediumStyle.copy(
                            color = if (focused) LibraryColors.OnLight else LibraryColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(Modifier.height(metrics.sectionHeaderGap))
        Row(
            horizontalArrangement = Arrangement.spacedBy(metrics.itemGapLg, Alignment.End),
            modifier = Modifier.fillMaxWidth()
        ) {
            PillButton(
                text = "取消",
                onClick = onDismiss,
                primary = false,
                focusRequester = cancelReq,
                onRight = { runCatching { addReq.requestFocus() }; true }
            )
            PillButton(
                text = "添加新来源",
                onClick = onAddNewSource,
                primary = sources.isEmpty(),
                focusRequester = addReq,
                onLeft = { runCatching { cancelReq.requestFocus() }; true }
            )
        }
    }
}

/** 对账号昵称进行脱敏显示（如 yang***） */
fun maskAccountName(raw: String?): String {
    val s = raw?.trim().orEmpty()
    if (s.isEmpty()) return "已授权用户"
    return when {
        s.length <= 2 -> "${s.first()}***"
        else -> "${s.take(2)}***${s.takeLast(1)}"
    }
}
