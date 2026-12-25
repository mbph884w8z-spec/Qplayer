package com.quarkbox.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

/**
 * H22 评分行图标（全部自绘简笔版，不使用任何官网素材/商标文件）：
 *  - TMDB：琥珀色五角星（与全应用唯一非白强调 StarAmber 一致）
 *  - IMDb：黄色圆角徽标 + 深色 IMDb 字样
 *  - 烂番茄：小番茄（≥60% 红色新鲜 / <60% 绿色烂，带白色裂口）
 *  - Metacritic：M 徽标，按分数分档 绿(≥61) / 黄(40-60) / 红(<40)
 * 尺寸与评分行文字同高对齐（调用方传入同一 iconSize），间距由调用方统一控制。
 */

private val TmdbAmber = Color(0xFFE5A93C)
private val ImdbYellow = Color(0xFFF5C518)
private val BadgeDark = Color(0xFF12151C)
private val TomatoFresh = Color(0xFFFA320A)
private val TomatoRotten = Color(0xFF43A047)
private val LeafFresh = Color(0xFF3C9A3C)
private val LeafRotten = Color(0xFF2E7D32)
private val McGreen = Color(0xFF00CE7A)
private val McYellow = Color(0xFFFFCC33)
private val McRed = Color(0xFFFF5A5A)

/** TMDB：五角星标 */
@Composable
fun TmdbMark(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val outer = this.size.minDimension * 0.48f
        val inner = outer * 0.44f
        val path = Path()
        for (i in 0 until 10) {
            val radius = if (i % 2 == 0) outer else inner
            val ang = (-90.0 + i * 36.0) * Math.PI / 180.0
            val x = cx + (radius * cos(ang)).toFloat()
            val y = cy + (radius * sin(ang)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, TmdbAmber)
    }
}

/** IMDb：黄色圆角徽标 + 深色 IMDb 字样（简笔版） */
@Composable
fun ImdbMark(size: Dp, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(size)
            .width(size * 1.9f)
            .clip(RoundedCornerShape(size * 0.22f))
            .background(ImdbYellow)
    ) {
        // 显式给出 lineHeight：避免继承主题正文行高（24sp）导致小徽标内文字被裁切
        Text(
            text = "IMDb",
            style = TextStyle(
                color = BadgeDark,
                fontWeight = FontWeight.Black,
                fontSize = (size.value * 0.54f).sp,
                lineHeight = (size.value * 0.60f).sp,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            softWrap = false
        )
    }
}

/** 烂番茄：小番茄（≥60% 红色新鲜，<60% 绿色烂 + 白色裂口） */
@Composable
fun RottenTomatoMark(percent: Int, size: Dp, modifier: Modifier = Modifier) {
    val fresh = percent >= 60
    val body = if (fresh) TomatoFresh else TomatoRotten
    val leaf = if (fresh) LeafFresh else LeafRotten
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.5f
        val cy = h * 0.60f
        val r = w * 0.35f
        // 番茄身体（略扁的圆）
        drawOval(
            color = body,
            topLeft = Offset(cx - r, cy - r * 0.90f),
            size = Size(r * 2f, r * 1.82f)
        )
        // 顶部小蒂
        drawRoundRect(
            color = leaf,
            topLeft = Offset(cx - w * 0.065f, h * 0.08f),
            size = Size(w * 0.13f, h * 0.18f),
            cornerRadius = CornerRadius(w * 0.05f, w * 0.05f)
        )
        // 两片叶子
        drawOval(
            color = leaf,
            topLeft = Offset(cx - r * 0.66f, cy - r * 1.10f),
            size = Size(r * 0.74f, r * 0.42f)
        )
        drawOval(
            color = leaf,
            topLeft = Offset(cx - r * 0.08f, cy - r * 1.10f),
            size = Size(r * 0.74f, r * 0.42f)
        )
        // 左上高光
        drawCircle(
            color = Color.White.copy(alpha = 0.55f),
            radius = r * 0.13f,
            center = Offset(cx - r * 0.40f, cy - r * 0.34f)
        )
        if (!fresh) {
            // 烂番茄：白色裂口（简笔）
            drawLine(
                color = Color.White.copy(alpha = 0.78f),
                start = Offset(cx - r * 0.12f, cy - r * 0.30f),
                end = Offset(cx + r * 0.16f, cy + r * 0.36f),
                strokeWidth = r * 0.14f,
                cap = StrokeCap.Round
            )
        }
    }
}

/** Metacritic：M 徽标，按分数分档 绿(≥61) / 黄(40-60) / 红(<40) */
@Composable
fun MetacriticMark(score: Int, size: Dp, modifier: Modifier = Modifier) {
    val bg = when {
        score >= 61 -> McGreen
        score >= 40 -> McYellow
        else -> McRed
    }
    val fg = if (score in 40..60) BadgeDark else Color.White
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.22f))
            .background(bg)
    ) {
        // 显式给出 lineHeight：避免继承主题正文行高导致 M 被裁切
        Text(
            text = "M",
            style = TextStyle(
                color = fg,
                fontWeight = FontWeight.Black,
                fontSize = (size.value * 0.72f).sp,
                lineHeight = (size.value * 0.78f).sp,
                letterSpacing = 0.sp
            ),
            maxLines = 1,
            softWrap = false
        )
    }
}
