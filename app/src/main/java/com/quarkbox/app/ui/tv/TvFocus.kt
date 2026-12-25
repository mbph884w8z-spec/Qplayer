package com.quarkbox.app.ui.tv

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.quarkbox.app.ui.theme.ObsidianColors

/**
 * 阶段 2：Android TV 焦点导航地基。
 *
 * 设计思路（最小侵入）：
 * - 不引入 androidx.tv 库（避免与现有 Material3 版本冲突、避免大面积重写 LazyGrid）。
 * - 复用 Compose 原生焦点体系：`Modifier.clickable` 本身在 TV 上会自动响应 D-pad
 *   Center/OK 键触发 onClick，同时 `collectIsFocusedAsState` 可读取「是否聚焦」。
 * - 本文件提供「聚焦即放大 + 金色描边」等视觉反馈封装，让现有卡片无需大改即可获得
 *   清晰的 TV 焦点反馈。
 */

/**
 * TV / 大屏判定：Leanback、TV 系统特性，或 uiMode 为 TELEVISION。
 * 用于「手机专属功能在电视端隐藏」（不删代码，只不显示）。
 */
fun isTvUi(context: Context): Boolean {
    val pm = context.packageManager
    return pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
        (context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
        Configuration.UI_MODE_TYPE_TELEVISION
}

/**
 * TV 焦点卡片：聚焦时放大 + 金色描边，未聚焦时恢复。
 *
 * 用法（替换原 `Modifier.clickable(...)`）：
 * ```
 * PosterCard(
 *     ...
 *     modifier = Modifier.tvFocusCard(onClick = onClick)
 * )
 * ```
 *
 * 注意：需与原组件内部的 clickable 二选一，避免重复触发。详见各组件改造说明。
 */
@Composable
fun Modifier.tvFocusCard(
    onClick: () -> Unit,
    scaleWhenFocused: Float = 1.06f,
    focusedBorderColor: Color = ObsidianColors.Accent,
    borderWidth: Dp = 2.dp,
    cornerRadius: Dp = 12.dp
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) scaleWhenFocused else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "tvFocusScale"
    )
    return this
        .scale(scale)
        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
        .then(
            if (focused) {
                Modifier.border(borderWidth, focusedBorderColor, RoundedCornerShape(cornerRadius))
            } else {
                Modifier
            }
        )
}

/**
 * TV 焦点列表项：聚焦时改变背景色（用于横向/纵向列表的行项目）。
 */
@Composable
fun Modifier.tvFocusRow(
    onClick: () -> Unit,
    focusedColor: Color = ObsidianColors.CardHover,
    unfocusedColor: Color = Color.Transparent
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    return this
        .clip(RoundedCornerShape(12.dp))
        .background(if (focused) focusedColor else unfocusedColor)
        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
}

/**
 * 仅提供「聚焦状态读取」的最小封装：把一个 InteractionSource 的聚焦态暴露为 Boolean。
 * 用于需要在调用侧自定义高亮样式的场景（如侧栏、按钮）。
 */
@Composable
fun rememberTvFocusState(interactionSource: MutableInteractionSource): Boolean {
    val focused by interactionSource.collectIsFocusedAsState()
    return focused
}

/**
 * 通用 TV 可聚焦高亮封装：聚焦时金色描边 + 轻微放大，可挂接外部 [FocusRequester]。
 *
 * 适用于那些「已经自带 clickable 交互、但不带焦点态视觉反馈」的组件（如 Surface、Button、
 * Tab、列表项）。用法：在原组件 modifier 链上追加 `.tvFocusable(focusRequester = ...)`，
 * 组件内部的 onClick 保持不变，本封装只负责「聚焦高亮 + OK 键触发」与「初始焦点」。
 *
 * 注意：本封装会额外叠加一个 `clickable`，用于在 TV 上响应 D-pad Center/OK 键。
 * 若宿主组件本身已用 `Modifier.clickable` 处理点击，请改用 [tvFocusHighlight]（纯视觉高亮，
 * 不重复挂 clickable），避免重复触发 onClick。
 */
@Composable
fun Modifier.tvFocusable(
    focusRequester: FocusRequester? = null,
    scaleWhenFocused: Float = 1.03f,
    focusedBorderColor: Color = ObsidianColors.Accent,
    borderWidth: Dp = 2.dp,
    cornerRadius: Dp = 12.dp,
    onClick: (() -> Unit)? = null
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (focused) scaleWhenFocused else 1f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 140),
        label = "tvFocusableScale"
    )
    var mod = this
        .scale(scale)
        .clickable(interactionSource = interaction, indication = null) { onClick?.invoke() }
        .then(
            if (focused) {
                Modifier.border(borderWidth, focusedBorderColor, RoundedCornerShape(cornerRadius))
            } else {
                Modifier
            }
        )
    if (focusRequester != null) {
        mod = mod
            .focusRequester(focusRequester)
            .focusable(interactionSource = interaction)
    }
    return mod
}

/**
 * 纯视觉焦点高亮（不新增焦点节点、不接管点击）——全应用统一白色系焦点：
 * 聚焦 = 轻微放大 + 提亮（白色薄纱叠加）+ 一圈很淡的白色细描边，200ms 平滑过渡。
 *
 * 通过 `onFocusChanged` 监听宿主组件自身 clickable 所产生的焦点变化。适用于已经自带
 * `onClick` 的组件（`Surface(onClick)`、`Button`、`OutlinedButton`、`Tab`、`FilterChip` 等）。
 *
 * 注意：modifier 顺序需将本修饰符放在宿主 clickable 之后（外层）才能正确监听焦点，
 * 例如 `Surface(onClick=...) { ... Modifier.tvFocusHighlight() }` 时，应把
 * `tvFocusHighlight` 加在 Surface 的 `modifier` 参数而非内部 content 上。
 */
@Composable
fun Modifier.tvFocusHighlight(
    scaleWhenFocused: Float = 1.03f,
    cornerRadius: Dp = 12.dp
): Modifier {
    var focused by remember { mutableStateOf(false) }
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (focused) scaleWhenFocused else 1f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 200),
        label = "tvFocusHighlightScale"
    )
    return this
        .onFocusChanged { focused = it.isFocused }
        .scale(scale)
        .drawWithContent {
            drawContent()
            // 聚焦提亮：白色薄纱叠加（与首页/详情页卡片同规则）
            if (focused) drawRect(Color.White.copy(alpha = 0.10f))
        }
        .then(
            if (focused) {
                Modifier.border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(cornerRadius))
            } else {
                Modifier
            }
        )
}
