package com.quarkbox.app.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

/**
 * 全应用统一玻璃表面（H14 真液态玻璃）：
 *
 * - 增强档（API 31+、仅非播放页）：传入 [backdrop]（Kyant LayerBackdrop）时
 *   真实背景采样：vibrancy + 系统 RenderEffect 模糊（API 31/32）；
 *   API 33+ 追加 lens（AGSL 折射 + 色散）。表面染色 [enhancedTint] 默认与导航栏
 *   对齐（#151B26 @ 25%），弹层菜单可传更实的深色 tint 保证亮背景字可读。
 * - 基准档（API < 31 或 forceBaseTier）：参数版玻璃——tint 染色底、
 *   纵向明暗渐变（体积感）、rim 外描边高光、顶部 rim 高光线、内高光、
 *   底部暗线、投影。不依赖背景采样，亮/暗画面独立成立。
 *   **基准档必须自己好看、亮背景可读**：高档的真模糊/折射只是加分，
 *   不允许低档因为没采样就糊或看不清字。
 *
 * 红线：聚焦态永远是纯白实底（聚焦/选中区分不因玻璃统一而改变）；
 * 真效果只作用于 UI/海报背景，不碰播放器画面（不 PixelCopy / 不切 TextureView / 不动播放逻辑）。
 */
/** 非播放页增强档背景（MainActivity 导航栏 / 详情页各自注入同窗口 LayerBackdrop） */
val LocalGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }

object GlassSurfaceDefaults {
    /** 默认圆角（与全应用玻璃容器对齐） */
    val CornerRadius: Dp = 16.dp
    /** 基准档 tint 底色（与导航栏染色同源：#151B26） */
    val TintBase: Color = Color(0xFF151B26)
    /** 基准档 tint 不透明度 */
    const val TintAlpha: Float = 0.62f
    /** H14：播放页各面板统一深度回到 H7 参数（黑 52%）：更多 / 选集 / 字幕 / 媒体信息同档 */
    const val PanelDepth: Float = 0.52f
    /** 增强档表面染色（与导航栏 onDrawSurface 的 0x40151B26 一致 = 25%） */
    val SurfaceTint: Color = Color(0x40151B26)
    /** 增强档弹层菜单染色（深色 60%，保证真模糊/折射下亮画面白字可读） */
    val MenuTint: Color = Color(0x99151B26)
    /** 外描边 rim 高光（基准档默认，导航栏对齐到此值） */
    const val RimAlpha: Float = 0.20f
    /** 增强档 blur 半径（与导航栏一致） */
    val BlurRadius: Dp = 10.dp
}

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = GlassSurfaceDefaults.CornerRadius,
    focused: Boolean = false,
    /** 显式增强档背景；为空且未强制基准档时回落 LocalGlassBackdrop */
    backdrop: Backdrop? = null,
    /** 显式强制走基准档（禁用 LocalGlassBackdrop 回落，如播放页 / 菜单内小项） */
    forceBaseTier: Boolean = false,
    // ---- 基准档参数 ----
    tintColor: Color = GlassSurfaceDefaults.TintBase,
    tintAlpha: Float = GlassSurfaceDefaults.TintAlpha,
    sheenAlpha: Float = 0.10f,
    rimAlpha: Float = GlassSurfaceDefaults.RimAlpha,
    topHighlightAlpha: Float = 0.30f,
    innerGlowAlpha: Float = 0.08f,
    bottomShadeAlpha: Float = 0.28f,
    shadowElevation: Dp = 6.dp,
    // ---- 增强档参数 ----
    /** 增强档（真模糊/折射）上的染色；默认与导航栏一致 */
    enhancedTint: Color = GlassSurfaceDefaults.SurfaceTint,
    content: @Composable BoxScope.() -> Unit
) {
    val shape: Shape = RoundedCornerShape(cornerRadius)
    val effectiveBackdrop = if (forceBaseTier) null else (backdrop ?: LocalGlassBackdrop.current)
    val sdkInt = Build.VERSION.SDK_INT
    val useEnhanced = !focused && effectiveBackdrop != null && sdkInt >= 31

    val shadowModifier = if (shadowElevation > 0.dp) {
        Modifier.shadow(elevation = shadowElevation, shape = shape)
    } else {
        Modifier
    }
    val rimModifier = if (rimAlpha > 0f) {
        Modifier.border(1.dp, Color.White.copy(alpha = rimAlpha), shape)
    } else {
        Modifier
    }

    // 单一 Box 调用点：分档只切换绘制 Modifier，不切换 Box 分支。
    // 若按档位写多个 Box 分支，focused 翻转会销毁并重建 content 子树，
    // 导致 content 内的焦点节点与 remember 状态丢失（季选择器聚焦即失焦）。
    val surfaceModifier = modifier
        .then(shadowModifier)
        .clip(shape)
        .then(
            when {
                // 红线：聚焦 = 纯白实底，一眼可辨（与全应用聚焦语义一致）
                focused -> Modifier.background(Color.White)

                // 增强档（API 31+）：Kyant backdrop 真采样。
                // 31/32 = vibrancy + 系统模糊；33+ 追加 AGSL lens 折射 + 色散。
                useEnhanced -> Modifier.drawBackdrop(
                    backdrop = effectiveBackdrop!!,
                    shape = { shape },
                    effects = {
                        vibrancy()
                        blur(GlassSurfaceDefaults.BlurRadius.toPx())
                        if (sdkInt >= 33) {
                            lens(20.dp.toPx(), 40.dp.toPx(), depthEffect = true, chromaticAberration = true)
                        }
                    },
                    onDrawSurface = { drawRect(enhancedTint) }
                )

                // 基准档（API 30 / 无 backdrop）：参数版玻璃，独立成立、亮背景可读
                else -> Modifier.drawBehind {
                    val r = cornerRadius.toPx()
                    val cr = CornerRadius(r, r)
                    // 1) tint 染色底
                    if (tintAlpha > 0f) {
                        drawRoundRect(
                            color = tintColor.copy(alpha = tintAlpha),
                            cornerRadius = cr
                        )
                    }
                    // 2) 纵向明暗渐变（上亮下暗的体积感）
                    if (sheenAlpha > 0f) {
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                0f to Color.White.copy(alpha = sheenAlpha),
                                0.35f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.14f)
                            ),
                            cornerRadius = cr
                        )
                    }
                    // 3) 内高光：inset 2dp 细描边
                    val inset = 2.dp.toPx()
                    if (innerGlowAlpha > 0f && size.width > inset * 2 && size.height > inset * 2) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = innerGlowAlpha),
                            topLeft = Offset(inset, inset),
                            size = Size(size.width - inset * 2, size.height - inset * 2),
                            cornerRadius = CornerRadius(
                                (r - inset).coerceAtLeast(1f),
                                (r - inset).coerceAtLeast(1f)
                            ),
                            style = Stroke(1.5.dp.toPx())
                        )
                    }
                    // 4) 顶部 rim 高光线（玻璃上缘反光）
                    val lineH = 1.5.dp.toPx()
                    val lineInsetX = r * 0.6f
                    if (topHighlightAlpha > 0f && size.width > lineInsetX * 2) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = topHighlightAlpha),
                            topLeft = Offset(lineInsetX, 1.dp.toPx()),
                            size = Size(size.width - lineInsetX * 2, lineH),
                            cornerRadius = CornerRadius(lineH / 2, lineH / 2)
                        )
                    }
                    // 5) 底部暗线（下缘厚度感）
                    if (bottomShadeAlpha > 0f && size.height > lineH * 3) {
                        drawRoundRect(
                            color = Color.Black.copy(alpha = bottomShadeAlpha),
                            topLeft = Offset(lineInsetX, size.height - lineH - 1.dp.toPx()),
                            size = Size(size.width - lineInsetX * 2, lineH),
                            cornerRadius = CornerRadius(lineH / 2, lineH / 2)
                        )
                    }
                }
            }
        )
        .then(rimModifier)

    Box(modifier = surfaceModifier, content = content)
}
