package com.quarkbox.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 海报卡右上角「已看」小对勾徽标：
 * - 半透明深底 + 细淡描边 + 白勾，在深色/浅色海报上都清晰可读；
 * - 严格避免纯白实心大块，杜绝与纯白焦点混淆；
 * - 体积克制（默认 22dp），置于右上角不遮海报主体。
 */
@Composable
fun WatchedCornerBadge(
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    iconSize: Dp = 13.dp
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0xB80E1117))
            .border(0.75.dp, Color.White.copy(alpha = 0.24f), CircleShape)
    ) {
        Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = "已看",
            tint = Color.White,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * 分类海报墙顶部栏右侧「隐藏已看」筛选胶囊开关：
 * - 聚焦：纯白底 + 深色文字图标 + 1.04x 放大（全应用统一焦点语言）；
 * - 未聚焦且开启（已隐藏已看）：中灰半透明底 + 白字 + 小勾，一眼可区分开启态与焦点态；
 * - 未聚焦且关闭（显示全部）：深灰半透明底 + 淡白字。
 */
@Composable
fun HideWatchedFilterPill(
    hideWatched: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "hideWatchedScale"
    )
    val bg by animateColorAsState(
        targetValue = when {
            focused -> Color.White
            hideWatched -> Color.White.copy(alpha = 0.24f)
            else -> Color.White.copy(alpha = 0.12f)
        },
        animationSpec = tween(durationMillis = 150),
        label = "hideWatchedBg"
    )
    val border by animateColorAsState(
        targetValue = when {
            focused -> Color.White
            hideWatched -> Color.White.copy(alpha = 0.36f)
            else -> Color.White.copy(alpha = 0.18f)
        },
        animationSpec = tween(durationMillis = 150),
        label = "hideWatchedBorder"
    )
    val fg by animateColorAsState(
        targetValue = when {
            focused -> Color(0xFF12151C)
            hideWatched -> Color.White
            else -> Color.White.copy(alpha = 0.84f)
        },
        animationSpec = tween(durationMillis = 150),
        label = "hideWatchedFg"
    )
    val shape = RoundedCornerShape(50)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.shape = shape
                clip = false
            }
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .let { m -> if (focusRequester != null) m.focusRequester(focusRequester) else m }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .height(36.dp)
            .padding(horizontal = 14.dp)
    ) {
        Icon(
            imageVector = if (hideWatched) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (hideWatched) "仅看未看" else "隐藏已看",
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (focused || hideWatched) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
        if (hideWatched) {
            Spacer(Modifier.width(5.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}
