package com.quarkbox.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * 提示 toast（全应用统一提示样式，H23 质感升级）：
 * 哑光深色炭黑底（细渐变、无亮斑/无内高光/无顶部反光线，不油亮）+ 1dp 白 10% 细边框 + 柔和投影。
 * 亮/暗主题下均保持哑光深色观感。
 *
 * 使用方：
 *  - MainActivity 的全局提示（原 Material Snackbar 槽位，浅色 Snackbar 已弃用）；
 *  - CloudDriveTv 的保存反馈（悬于页脚上方，不遮保存按钮）。
 *
 * 放置约定：由调用方决定位置；底部提示统一 padding(bottom = 72.dp)，
 * 高于网盘页固定保存栏，不遮主要按钮；且全局提示与页内提示不同时出现
 * （资源库页可见时 MainActivity 不再发全局提示，扫描完成走页内提示）。
 */
@Composable
fun GlassToast(
    message: String,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .widthIn(max = 560.dp)
            .shadow(10.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            // 哑光深色：接近实色的炭黑纵向微渐变（上 #17191D → 下 #0F1114），克制光泽不反光
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xF716181C), Color(0xF20F1114))
                )
            )
            // 细边框：1dp 白 10%，只勾轮廓
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Text(
            text = message,
            color = Color(0xFFF2F4F7),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
