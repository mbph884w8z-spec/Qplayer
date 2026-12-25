package com.quarkbox.app.ui.components

import android.graphics.Paint
import android.graphics.Path
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Hero 两侧左右箭头（v76）：
 * - 仅显示纯白箭头符号本身，无圆底、无背景块、无边框，带轻微阴影保证在亮色海报上清晰可见；
 * - 仅当焦点落在 Hero 且可轮播（>1 张）时淡入显示，位置、焦点顺序与自动轮播逻辑保持不变；
 * - 箭头本身不可聚焦（canFocus = false），触摸/鼠标点击也不抢走 TV 遥控器焦点。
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
                isLeft = true,
                contentDescription = "上一张海报",
                onClick = onPrev,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 20.dp)
            )
            HeroEdgeArrowButton(
                isLeft = false,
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
    isLeft: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.White.copy(alpha = 0.92f).toArgb()
        }
    }
    val path = remember { Path() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .focusProperties { canFocus = false }
            .semantics { this.contentDescription = contentDescription }
            .pointerInput(onClick) {
                detectTapGestures { onClick() }
            }
    ) {
        Canvas(modifier = Modifier.size(36.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val halfW = 5.5.dp.toPx()
            val halfH = 11.dp.toPx()

            path.reset()
            if (isLeft) {
                path.moveTo(cx + halfW, cy - halfH)
                path.lineTo(cx - halfW, cy)
                path.lineTo(cx + halfW, cy + halfH)
            } else {
                path.moveTo(cx - halfW, cy - halfH)
                path.lineTo(cx + halfW, cy)
                path.lineTo(cx - halfW, cy + halfH)
            }

            paint.strokeWidth = 3.dp.toPx()
            paint.setShadowLayer(
                6.dp.toPx(),
                0f,
                1.5.dp.toPx(),
                Color.Black.copy(alpha = 0.55f).toArgb()
            )
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawPath(path, paint)
            }
        }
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
