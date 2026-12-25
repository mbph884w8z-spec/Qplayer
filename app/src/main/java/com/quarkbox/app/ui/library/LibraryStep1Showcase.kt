package com.quarkbox.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private data class ShowcaseSourceItem(
    val id: String,
    val title: String,
    val status: String,
    val isError: Boolean = false
)

@Composable
private fun ShowcaseSourceCardContent(src: ShowcaseSourceItem) {
    val metrics = LibraryTheme.metrics
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .padding(metrics.cardPadding)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metrics.itemGapMd)
        ) {
            SourceBrandLogo(provider = src.id, size = metrics.logoCardSize)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = src.title, style = metrics.cardTitleStyle, maxLines = 1)
                Text(
                    text = src.status,
                    style = metrics.auxStyle.copy(
                        color = if (src.isError) LibraryColors.Danger else LibraryColors.Success
                    ),
                    maxLines = 1
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(metrics.capacityBarHeight)
                .clip(RoundedCornerShape(50))
                .background(LibraryColors.ProgressTrack)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(if (src.id == "quark") 0.36f else if (src.id == "115") 0.62f else 0f)
                    .height(metrics.capacityBarHeight)
                    .clip(RoundedCornerShape(50))
                    .background(LibraryColors.AccentInfo)
            )
        }
    }
}

/**
 * Step 1 组件规范展示页（仅 Debug 构建可通过 intent extra 打开）：
 * 验证 BlurredBackdrop、TvFocusCard（放大上浮/阴影/顶部高光/同行暗化）、
 * PillButton（主/次/同步中）、TriStateCheckbox 三态、SkeletonBox 与 ContextMenu。
 */
@Composable
fun LibraryStep1ComponentsShowcase(
    backdropModel: Any? = null,
    initialOpenMenu: Boolean = false
) {
    LibraryTheme {
        val metrics = LibraryTheme.metrics
        val sources = remember {
            listOf(
                ShowcaseSourceItem("quark", "夸克网盘", "已连接 · 4.85 TB 可用"),
                ShowcaseSourceItem("115", "115 网盘", "已连接 · 在线"),
                ShowcaseSourceItem("smb", "群晖 NAS", "登录已过期", isError = true)
            )
        }

        val cardReqs = remember { sources.map { FocusRequester() } }
        val cardBounds = remember { mutableStateMapOf<String, Rect>() }
        val syncBtnReq = remember { FocusRequester() }
        val secondaryBtnReq = remember { FocusRequester() }

        var focusedCardIdx by remember { mutableStateOf(0) }
        var rowHasFocus by remember { mutableStateOf(true) }
        var menuOpen by remember { mutableStateOf(false) }
        var menuAnchorIdx by remember { mutableStateOf(0) }
        var lastActionText by remember { mutableStateOf("方向键移动焦点 · OK/长按/菜单键打开卡片菜单 · 播放/暂停键等同 OK") }
        var confirmVisible by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            repeat(8) {
                delay(40)
                if (runCatching { cardReqs[0].requestFocus() }.isSuccess) {
                    if (initialOpenMenu) {
                        delay(260)
                        menuAnchorIdx = 0
                        menuOpen = true
                    }
                    return@LaunchedEffect
                }
            }
        }

        fun closeMenuAndRestore() {
            menuOpen = false
            runCatching { cardReqs[menuAnchorIdx].requestFocus() }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LibraryColors.BgGradient)
        ) {
            // 顶部剧照静态模糊背景
            BlurredBackdrop(
                model = backdropModel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(metrics.dp(LibraryDesignBase.BackdropPreviewHeightDp))
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = metrics.safeMarginH,
                        end = metrics.safeMarginH,
                        top = metrics.safeMarginTop,
                        bottom = metrics.safeMarginTop
                    )
            ) {
                // 标题与状态反馈
                Text(
                    text = "Step 1 · Design Tokens & 通用组件",
                    style = metrics.heroTitleStyle
                )
                Spacer(Modifier.height(metrics.itemGapSm))
                Text(
                    text = lastActionText,
                    style = metrics.auxStyle.copy(color = LibraryColors.TextSecondary)
                )

                Spacer(Modifier.height(metrics.rowGap))

                // 卡片行（TvFocusCard）
                Text(
                    text = "TvFocusCard（焦点 scale 1.08 / 上浮 -6dp / 阴影 / 顶部高光 / 同行未聚焦 0.75）",
                    style = metrics.sectionTitleStyle
                )
                Spacer(Modifier.height(metrics.sectionHeaderGap))
                Row(horizontalArrangement = Arrangement.spacedBy(metrics.cardGap)) {
                    sources.forEachIndexed { idx, src ->
                        val isAnchor = menuOpen && menuAnchorIdx == idx
                        TvFocusCard(
                            onClick = {
                                menuAnchorIdx = idx
                                menuOpen = true
                                lastActionText = "已打开「${src.title}」菜单（OK）"
                            },
                            onLongPress = {
                                menuAnchorIdx = idx
                                menuOpen = true
                                lastActionText = "已打开「${src.title}」菜单（长按 / 菜单键）"
                            },
                            rowHasFocus = rowHasFocus || menuOpen,
                            forceFocusedVisual = isAnchor,
                            focusRequester = cardReqs[idx],
                            onFocused = {
                                focusedCardIdx = idx
                                rowHasFocus = true
                            },
                            onLeft = {
                                if (idx > 0) runCatching { cardReqs[idx - 1].requestFocus() }
                                true
                            },
                            onRight = {
                                if (idx < sources.lastIndex) runCatching { cardReqs[idx + 1].requestFocus() }
                                true
                            },
                            onDown = {
                                rowHasFocus = false
                                runCatching { syncBtnReq.requestFocus() }
                                true
                            },
                            onUp = { true },
                            modifier = Modifier
                                .size(metrics.sourceCardWidth, metrics.sourceCardHeight)
                                .onGloballyPositioned { coords ->
                                    cardBounds[src.id] = coords.boundsInRoot()
                                }
                        ) {
                            ShowcaseSourceCardContent(src)
                        }
                    }
                }

                Spacer(Modifier.height(metrics.rowGap))

                // 按钮 + 三态勾选框
                Row(
                    horizontalArrangement = Arrangement.spacedBy(metrics.rowGap),
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(metrics.sectionHeaderGap)) {
                        Text(text = "PillButton", style = metrics.sectionTitleStyle)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(metrics.itemGapLg),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PillButton(
                                text = "立即同步",
                                onClick = { lastActionText = "点击主按钮：立即同步" },
                                primary = true,
                                focusRequester = syncBtnReq,
                                onUp = {
                                    rowHasFocus = true
                                    runCatching { cardReqs[focusedCardIdx].requestFocus() }
                                    true
                                },
                                onRight = {
                                    runCatching { secondaryBtnReq.requestFocus() }
                                    true
                                },
                                onLeft = { true }
                            )
                            PillButton(
                                text = "同步中 12/26",
                                onClick = {},
                                primary = true,
                                syncing = true,
                                enabled = false
                            )
                            PillButton(
                                text = "取消",
                                onClick = {
                                    confirmVisible = true
                                    lastActionText = "已打开二次确认弹窗（默认焦点：取消）"
                                },
                                primary = false,
                                focusRequester = secondaryBtnReq,
                                onUp = {
                                    rowHasFocus = true
                                    runCatching { cardReqs[focusedCardIdx].requestFocus() }
                                    true
                                },
                                onLeft = {
                                    runCatching { syncBtnReq.requestFocus() }
                                    true
                                },
                                onRight = { true }
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(metrics.sectionHeaderGap)) {
                        Text(text = "TriStateCheckbox", style = metrics.sectionTitleStyle)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(metrics.cardGap),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(metrics.itemGapSm)
                            ) {
                                TriStateCheckbox(TriCheckState.CHECKED)
                                Text("全选", style = metrics.bodyStyle)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(metrics.itemGapSm)
                            ) {
                                TriStateCheckbox(TriCheckState.INDETERMINATE)
                                Text("部分选中", style = metrics.bodyStyle)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(metrics.itemGapSm)
                            ) {
                                TriStateCheckbox(TriCheckState.UNCHECKED)
                                Text("未选", style = metrics.bodyStyle)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(metrics.rowGap))

                // 骨架屏占位
                Text(text = "SkeletonBox（呼吸骨架屏，无转圈 loading）", style = metrics.sectionTitleStyle)
                Spacer(Modifier.height(metrics.sectionHeaderGap))
                Row(horizontalArrangement = Arrangement.spacedBy(metrics.cardGap)) {
                    SkeletonBox(
                        modifier = Modifier.size(
                            metrics.dp(LibraryDesignBase.SkeletonWideWidthDp),
                            metrics.dp(LibraryDesignBase.SkeletonCardHeightDp)
                        )
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(metrics.itemGapMd)) {
                        SkeletonBox(
                            modifier = Modifier.size(
                                metrics.dp(LibraryDesignBase.SkeletonMediumWidthDp),
                                metrics.dp(LibraryDesignBase.SkeletonTitleHeightDp)
                            )
                        )
                        SkeletonBox(
                            modifier = Modifier.size(
                                metrics.dp(LibraryDesignBase.SkeletonWideWidthDp),
                                metrics.dp(LibraryDesignBase.SkeletonLineHeightDp)
                            )
                        )
                        SkeletonBox(
                            modifier = Modifier.size(
                                metrics.dp(LibraryDesignBase.SkeletonMediumWidthDp),
                                metrics.dp(LibraryDesignBase.SkeletonLineHeightDp)
                            )
                        )
                    }
                }
            }

            // 锚定卡片右侧弹出的 ContextMenu
            val anchorSource = sources[menuAnchorIdx]
            ContextMenuOverlay(
                visible = menuOpen,
                header = ContextMenuHeader(
                    title = anchorSource.title,
                    status = "已连接 · 剩余 4.85 TB · 账号 yang***",
                    providerIcon = anchorSource.id
                ),
                items = listOf(
                    ContextMenuItem("browse", "浏览并选择文件夹", Icons.Rounded.FolderOpen) {
                        lastActionText = "菜单动作：浏览并选择文件夹"
                        closeMenuAndRestore()
                    },
                    ContextMenuItem("sync", "立即同步此来源", Icons.Rounded.Sync) {
                        lastActionText = "菜单动作：立即同步此来源"
                        closeMenuAndRestore()
                    },
                    ContextMenuItem("log", "同步状态与日志", Icons.Rounded.History) {
                        lastActionText = "菜单动作：同步状态与日志"
                        closeMenuAndRestore()
                    },
                    ContextMenuItem("account", "账号与登录", Icons.Rounded.AccountCircle) {
                        lastActionText = "菜单动作：账号与登录"
                        closeMenuAndRestore()
                    },
                    ContextMenuItem("rename", "重命名", Icons.Rounded.Edit) {
                        lastActionText = "菜单动作：重命名"
                        closeMenuAndRestore()
                    },
                    ContextMenuItem("disconnect", "断开连接", Icons.Rounded.DeleteOutline, isDanger = true) {
                        menuOpen = false
                        confirmVisible = true
                    }
                ),
                anchorBoundsInRoot = cardBounds[anchorSource.id],
                onDismiss = { closeMenuAndRestore() },
                anchorOverlay = {
                    ShowcaseSourceCardContent(anchorSource)
                }
            )

            // 二次确认弹窗
            LibraryConfirmDialog(
                visible = confirmVisible,
                title = "断开「${anchorSource.title}」？",
                message = "仅从媒体库移除该来源记录，不会删除网盘中的任何文件。",
                confirmText = "断开连接",
                cancelText = "取消",
                isDanger = true,
                onCancel = {
                    confirmVisible = false
                    runCatching { cardReqs[menuAnchorIdx].requestFocus() }
                },
                onConfirm = {
                    confirmVisible = false
                    lastActionText = "已确认（演示模式未修改真实数据）"
                    runCatching { cardReqs[menuAnchorIdx].requestFocus() }
                }
            )
        }
    }
}

/**
 * 四个存储来源 Logo 特写展示页（供用户审核透明底效果、形状与配色）。
 */
@Composable
fun LibraryStep1LogosShowcase() {
    LibraryTheme {
        val metrics = LibraryTheme.metrics
        val entries = remember {
            listOf(
                Triple("quark", "夸克网盘", "官方透明底 PNG 原图"),
                Triple("115", "115 网盘", "精绘透明底矢量（完整 115 标志）"),
                Triple("smb", "SMB", "透明底共享文件夹矢量"),
                Triple("webdav", "WebDAV", "透明底地球矢量")
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(LibraryColors.BgGradient)
                .padding(horizontal = metrics.safeMarginH, vertical = metrics.safeMarginTop),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "存储来源 Logo 特写审核（4 枚透明底）",
                style = metrics.heroTitleStyle
            )
            Spacer(Modifier.height(metrics.itemGapSm))
            Text(
                text = "上排：特写尺寸（120dp 基准） · 下排：卡片实际尺寸（48dp 基准）",
                style = metrics.auxStyle
            )
            Spacer(Modifier.height(metrics.rowGap))

            val panelShape = remember(metrics.cardRadius) { RoundedCornerShape(metrics.cardRadius) }
            Row(
                horizontalArrangement = Arrangement.spacedBy(metrics.cardGap),
                modifier = Modifier.fillMaxWidth()
            ) {
                entries.forEach { (id, title, note) ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(panelShape)
                            .background(LibraryColors.Surface, panelShape)
                            .border(metrics.hairlineWidth, LibraryColors.Hairline, panelShape)
                            .padding(metrics.dialogPadding)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(metrics.logoCloseupSize + metrics.dialogPadding)
                                .clip(RoundedCornerShape(metrics.menuItemRadius))
                                .background(LibraryColors.CardPlaceholderBase)
                        ) {
                            SourceBrandLogo(provider = id, size = metrics.logoCloseupSize)
                        }
                        Spacer(Modifier.height(metrics.itemGapLg))
                        Text(
                            text = title,
                            style = metrics.cardTitleStyle.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Spacer(Modifier.height(metrics.itemGapSm))
                        Text(
                            text = note,
                            style = metrics.auxStyle,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(metrics.sectionHeaderGap))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(metrics.hairlineWidth)
                                .background(LibraryColors.Hairline)
                        )
                        Spacer(Modifier.height(metrics.sectionHeaderGap))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(metrics.itemGapMd)
                        ) {
                            SourceBrandLogo(provider = id, size = metrics.logoCardSize)
                            Text(
                                text = "卡片尺寸",
                                style = metrics.auxStyle.copy(color = LibraryColors.TextTertiary)
                            )
                        }
                    }
                }
            }
        }
    }
}
