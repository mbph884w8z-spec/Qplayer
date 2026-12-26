package com.quarkbox.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quarkbox.app.data.Source
import com.quarkbox.app.data.SourceType
import com.quarkbox.app.ui.library.SourceBrandLogo
import kotlinx.coroutines.delay

/**
 * 纯 Kotlin 顶部导航与来源胶囊焦点链逻辑（便于 JVM 单元测试）。
 */
object SourceCapsuleFocusLogic {
    enum class TopLeftNavTarget {
        CAPSULE,
        TAB,
        HERO,
        NO_OP
    }

    fun onNavTabLeft(
        tabIndex: Int,
        tabCount: Int,
        capsuleVisible: Boolean
    ): Pair<TopLeftNavTarget, Int> {
        if (tabIndex == 0 && capsuleVisible) {
            return TopLeftNavTarget.CAPSULE to -1
        }
        val prev = (tabIndex - 1 + tabCount) % tabCount
        return TopLeftNavTarget.TAB to prev
    }

    fun onCapsuleKey(
        direction: String,
        currentTabIndex: Int
    ): Pair<TopLeftNavTarget, Int> = when (direction.lowercase()) {
        "right" -> TopLeftNavTarget.TAB to currentTabIndex
        "down" -> TopLeftNavTarget.HERO to -1
        else -> TopLeftNavTarget.NO_OP to -1
    }

    fun computeBarAlphaAndEnabled(
        isHomeTab: Boolean,
        homeScrollProgress: Float
    ): Pair<Float, Boolean> {
        val alpha = if (isHomeTab) (1f - homeScrollProgress).coerceIn(0f, 1f) else 1f
        val enabled = if (isHomeTab) alpha > 0.5f else true
        return alpha to enabled
    }
}

/**
 * 纯 Kotlin 来源切换菜单宽度边界计算（便于 JVM 单元测试）：
 * - 菜单宽度由 `IntrinsicSize.Max` 按最长一行（图标 + 名字 + 勾选标记）自适应；
 * - 最小宽度保底不小于「管理来源」一行的自然宽度；
 * - 最大宽度上限不超过屏幕宽度的 40%，超长名字单行省略号截断。
 */
object SourceSwitcherMenuSizing {
    const val MIN_WIDTH_DP: Float = 136f
    const val MAX_WIDTH_SCREEN_FRACTION: Float = 0.40f
    const val RIGHT_SCREEN_MARGIN_DP: Float = 16f

    fun maxWidthDp(screenWidthDp: Int, anchorStartDp: Float = 0f): Float {
        val fractionCap = screenWidthDp * MAX_WIDTH_SCREEN_FRACTION
        val viewportCap = (screenWidthDp - anchorStartDp - RIGHT_SCREEN_MARGIN_DP)
            .coerceAtLeast(MIN_WIDTH_DP)
        return minOf(fractionCap, viewportCap).coerceAtLeast(MIN_WIDTH_DP)
    }
}

/**
 * 屏幕左上角绝对定位的「来源入口」（v76 方案 B 去框去下拉箭头）：
 * - 未聚焦：无边框无底色、仅浮一枚干净来源图标（带柔和暗投影）；
 * - 聚焦：200ms 无框向右展开「图标 + 来源名」（纯白加粗 + 清晰投影，上限 216dp 省略）
 *   + 底部居中 18×3.5dp 纯白短粗条，与中央无框导航栏焦点语言完全一致；
 * - 菜单展开（选中非焦点）：保持展开、文字柔和半亮、底部短条收短降透（12×2.5dp 48% 白），
 *   绝不与菜单内纯白焦点行抢白。
 */
@Composable
fun SourceCapsule(
    activeSource: Source,
    focusRequester: FocusRequester,
    enabled: Boolean,
    menuOpen: Boolean,
    onOpenMenu: () -> Unit,
    onFocusNav: () -> Unit,
    onFocusHero: () -> Unit,
    onFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val expanded = isFocused || menuOpen
    val menuAnchored = menuOpen && !isFocused

    val scaleAnim by animateFloatAsState(
        targetValue = if (isFocused) 1.04f else 1f,
        animationSpec = tween(160),
        label = "sourceScale"
    )
    val fgColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color.White
            menuAnchored -> Color.White.copy(alpha = 0.90f)
            else -> Color.White.copy(alpha = 0.78f)
        },
        animationSpec = tween(160),
        label = "sourceFg"
    )
    val barWidth by animateDpAsState(
        targetValue = when {
            isFocused -> 18.dp
            menuAnchored -> 12.dp
            else -> 0.dp
        },
        animationSpec = tween(160),
        label = "sourceBarW"
    )
    val barHeight by animateDpAsState(
        targetValue = when {
            isFocused -> 3.5.dp
            menuAnchored -> 2.5.dp
            else -> 0.dp
        },
        animationSpec = tween(160),
        label = "sourceBarH"
    )
    val barColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color.White
            menuAnchored -> Color.White.copy(alpha = 0.48f)
            else -> Color.Transparent
        },
        animationSpec = tween(160),
        label = "sourceBarColor"
    )
    val textShadow = Shadow(
        color = Color.Black.copy(alpha = if (isFocused) 0.62f else 0.50f),
        offset = Offset(0f, 1.5f),
        blurRadius = if (isFocused) 8f else 6f
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .widthIn(min = 28.dp, max = 216.dp)
            .graphicsLayer {
                scaleX = scaleAnim
                scaleY = scaleAnim
            }
            .focusRequester(focusRequester)
            .focusProperties { canFocus = enabled }
            .onFocusChanged { st -> onFocusChanged(st.isFocused || st.hasFocus) }
            .onPreviewKeyEvent { event ->
                when (event.key) {
                    Key.DirectionRight -> {
                        if (event.type == KeyEventType.KeyDown) onFocusNav()
                        true
                    }
                    Key.DirectionDown -> {
                        if (event.type == KeyEventType.KeyDown) onFocusHero()
                        true
                    }
                    Key.DirectionUp, Key.DirectionLeft -> true
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                            onOpenMenu()
                        }
                        true
                    }
                    else -> false
                }
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onOpenMenu
            )
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(24.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(22.dp)
                    .drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.42f),
                                    Color.Transparent
                                ),
                                radius = size.minDimension * 0.95f
                            )
                        )
                    }
            ) {
                if (activeSource.type == SourceType.EMBY) {
                    SourceBrandLogo(provider = "emby", size = 18.dp)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.VideoLibrary,
                        contentDescription = activeSource.name,
                        tint = fgColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandHorizontally(tween(180), expandFrom = Alignment.Start) + fadeIn(tween(180)),
                exit = shrinkHorizontally(tween(150), shrinkTowards = Alignment.Start) + fadeOut(tween(150))
            ) {
                Text(
                    text = activeSource.name,
                    color = fgColor,
                    style = TextStyle(
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
                        shadow = textShadow,
                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
        }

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
                            elevation = if (isFocused) 6.dp else 0.dp,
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

/**
 * 锚定在「来源入口」下方的来源切换菜单（v76 审计 #5：锚点缩放淡入/淡出，消除硬切）：
 * - 保持 IntrinsicSize.Max + SourceSwitcherMenuSizing 宽度自适应逻辑不变；
 * - 当前来源打勾；底部固定分隔项「管理来源」（跳转资源库页）；
 * - 焦点锁在菜单内，返回键关闭并归还焦点。
 */
@Composable
fun SourceSwitcherMenuOverlay(
    visible: Boolean,
    sources: List<Source>,
    activeSourceId: String,
    anchorStartPadding: Dp,
    anchorTopPadding: Dp,
    onSelectSource: (Source) -> Unit,
    onManageSources: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(enabled = visible) { onDismiss() }

    val rowCount = sources.size + 1 // sources + 管理来源
    val rowRequesters = remember(rowCount) { List(rowCount) { FocusRequester() } }
    val initialIndex = remember(sources, activeSourceId) {
        sources.indexOfFirst { it.id == activeSourceId }.coerceAtLeast(0)
    }

    LaunchedEffect(visible, sources, activeSourceId) {
        if (!visible) return@LaunchedEffect
        delay(45)
        runCatching { rowRequesters[initialIndex].requestFocus() }
    }

    val panelShape = RoundedCornerShape(18.dp)
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val minMenuWidth = SourceSwitcherMenuSizing.MIN_WIDTH_DP.dp
    val maxMenuWidth = SourceSwitcherMenuSizing.maxWidthDp(
        screenWidthDp = screenWidthDp,
        anchorStartDp = anchorStartPadding.value
    ).dp

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(120)),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = visible,
                    onClick = onDismiss
                )
                .onPreviewKeyEvent { event ->
                    if (visible && event.key == Key.Back && event.type == KeyEventType.KeyDown) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = anchorStartPadding, top = anchorTopPadding)
                    .animateEnterExit(
                        enter = scaleIn(
                            initialScale = 0.92f,
                            transformOrigin = TransformOrigin(0f, 0f),
                            animationSpec = tween(160)
                        ) + fadeIn(tween(150)),
                        exit = scaleOut(
                            targetScale = 0.94f,
                            transformOrigin = TransformOrigin(0f, 0f),
                            animationSpec = tween(110)
                        ) + fadeOut(tween(110))
                    )
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = minMenuWidth, max = maxMenuWidth)
                        .width(IntrinsicSize.Max)
                        .shadow(16.dp, panelShape, clip = false)
                        .clip(panelShape)
                        .background(Color(0xF21C1C1E), panelShape)
                        .border(1.dp, Color.White.copy(alpha = 0.14f), panelShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    sources.forEachIndexed { idx, source ->
                        val isSelected = source.id == activeSourceId
                        SourceMenuRow(
                            label = source.name,
                            isSelected = isSelected,
                            isEmby = source.type == SourceType.EMBY,
                            isManage = false,
                            focusRequester = rowRequesters[idx],
                            onUp = {
                                if (idx > 0) runCatching { rowRequesters[idx - 1].requestFocus() }
                                true
                            },
                            onDown = {
                                if (idx + 1 < rowCount) runCatching { rowRequesters[idx + 1].requestFocus() }
                                true
                            },
                            onClick = { onSelectSource(source) }
                        )
                    }

                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.10f),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )

                    SourceMenuRow(
                        label = "管理来源",
                        isSelected = false,
                        isEmby = false,
                        isManage = true,
                        focusRequester = rowRequesters[sources.size],
                        onUp = {
                            if (sources.isNotEmpty()) runCatching { rowRequesters[sources.lastIndex].requestFocus() }
                            true
                        },
                        onDown = { true },
                        onClick = onManageSources
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceMenuRow(
    label: String,
    isSelected: Boolean,
    isEmby: Boolean,
    isManage: Boolean,
    focusRequester: FocusRequester,
    onUp: () -> Boolean,
    onDown: () -> Boolean,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bgColor = when {
        focused -> Color(0xFFF2F2F7)
        isSelected -> Color.White.copy(alpha = 0.12f)
        else -> Color.Transparent
    }
    val fgColor = if (focused) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)
    val subIconColor = if (focused) Color(0xFF1C1C1E) else Color.White.copy(alpha = 0.85f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                when (event.key) {
                    Key.DirectionUp -> {
                        if (event.type == KeyEventType.KeyDown) onUp()
                        true
                    }
                    Key.DirectionDown -> {
                        if (event.type == KeyEventType.KeyDown) onDown()
                        true
                    }
                    Key.DirectionLeft, Key.DirectionRight -> true
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                            onClick()
                        }
                        true
                    }
                    else -> false
                }
            }
            .focusable(interactionSource = interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp)
    ) {
        when {
            isManage -> Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = label,
                tint = subIconColor,
                modifier = Modifier.size(20.dp)
            )
            isEmby -> SourceBrandLogo(provider = "emby", size = 20.dp)
            else -> Icon(
                imageVector = Icons.Rounded.VideoLibrary,
                contentDescription = label,
                tint = subIconColor,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(Modifier.width(12.dp))

        Text(
            text = label,
            color = fgColor,
            fontSize = 14.sp,
            fontWeight = if (focused || isSelected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (isSelected) {
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "当前来源",
                tint = if (focused) Color(0xFF1C1C1E) else Color(0xFF8FD3B6),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
