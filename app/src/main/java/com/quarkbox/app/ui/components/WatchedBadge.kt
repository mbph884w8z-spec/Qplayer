package com.quarkbox.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
