package com.quarkbox.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/**
 * Hero 两侧半透明左右箭头：仅当焦点落在 Hero 且可轮播（>1 张）时淡入显示，
 * 用于明确指示当前焦点位于 Hero 海报且支持左右切换。
 * 箭头本身不可聚焦（canFocus = false），触摸/鼠标点击也不抢走 TV 遥控器焦点。
 */
@Composable
fun HeroFocusArrows(
    visible: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(180)),
        modifier = modifier
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            HeroEdgeArrowButton(
                icon = Icons.Rounded.ChevronLeft,
                contentDescription = "上一张海报",
                onClick = onPrev,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 20.dp)
            )
            HeroEdgeArrowButton(
                icon = Icons.Rounded.ChevronRight,
                contentDescription = "下一张海报",
                onClick = onNext,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 20.dp)
            )
        }
    }
}

@Composable
private fun HeroEdgeArrowButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .focusProperties { canFocus = false }
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.36f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            .pointerInput(onClick) {
                detectTapGestures { onClick() }
            }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(28.dp)
        )
    }
}

/**
 * Hero 右下角低调静态分页圆点（无胶囊背景、无聚焦白框、无左右小箭头、无缩放动效）。
 */
@Composable
fun HeroPaginationDots(
    pageIndex: Int,
    pageCount: Int,
    modifier: Modifier = Modifier
) {
    if (pageCount <= 1) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        repeat(pageCount) { idx ->
            val active = idx == pageIndex
            Box(
                modifier = Modifier
                    .height(4.dp)
                    .width(if (active) 16.dp else 4.dp)
                    .clip(CircleShape)
                    .background(
                        if (active) Color.White.copy(alpha = 0.88f)
                        else Color.White.copy(alpha = 0.28f)
                    )
            )
        }
    }
}
