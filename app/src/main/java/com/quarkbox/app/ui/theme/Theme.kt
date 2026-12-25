package com.quarkbox.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 深色「黑曜石」配色（应用唯一配色，浅色主题已整套移除）。
 *
 * 代码中直接引用 `ObsidianColors.Xxx`，字段均为常量（不再有运行时主题切换）。
 *
 * H8 中性色板：大面积平坦色面（Bg/Surface/Card/Border 等）改为真中性灰，
 * 蓝通道最多比红通道高 2（B-R ≤ 2），避免真机电视画面模式放大蓝偏（整页饱和蓝问题）。
 * H8 验收修正：强调 token 语义化命名——Accent*（白系强调：聚焦/选中/勾选/主按钮/进度/涟漪）、
 * StarAmber（评分星星小面积琥珀，唯一非白强调）。红色只用于危险操作。
 */
object ObsidianColors {
    val Bg = Color(0xFF0A0B0C)
    val Surface = Color(0xFF121314)
    val SurfaceElevated = Color(0xFF171819)
    val Card = Color(0xFF1D1E1F)
    val CardHover = Color(0xFF262728)
    val Border = Color(0xFF2A2B2C)
    val BorderSubtle = Color(0xFF1C1D1E)

    val Accent = Color(0xFFFFFFFF)
    val AccentBright = Color(0xFFFFFFFF)
    val AccentDim = Color(0x33FFFFFF)
    val OnAccent = Color(0xFF12151C)
    val StarAmber = Color(0xFFE5A93C)

    val TextPrimary = Color(0xFFF5F7FA)
    val TextSecondary = Color(0xFF9EA7B8)
    val TextMuted = Color(0xFF6B7487)

    val Success = Color(0xFF34D399)
    val Error = Color(0xFFF87171)
    val Info = Color(0xFF60A5FA)
    val Purple4K = Color(0xFFA78BFA)
}

enum class ScreenSizeClass {
    COMPACT,   // Phone portrait (< 600dp)
    MEDIUM,    // Foldable / small tablet / phone landscape (600..839dp)
    EXPANDED   // Tablet / wide landscape (>= 840dp)
}

@Immutable
data class AdaptiveLayout(
    val widthDp: Dp,
    val heightDp: Dp,
    val sizeClass: ScreenSizeClass,
    val isLandscape: Boolean
) {
    val useNavigationRail: Boolean get() = sizeClass != ScreenSizeClass.COMPACT
    val useWideSidebar: Boolean get() = widthDp >= 1060.dp
    val horizontalPadding: Dp
        get() = when (sizeClass) {
            ScreenSizeClass.COMPACT -> 16.dp
            ScreenSizeClass.MEDIUM -> 22.dp
            ScreenSizeClass.EXPANDED -> 28.dp
        }
    val posterColumns: Int
        get() = when {
            widthDp < 420.dp -> 3
            widthDp < 600.dp -> 3
            widthDp < 760.dp -> 4
            widthDp < 960.dp -> 5
            widthDp < 1200.dp -> 6
            else -> 7
        }
    val continueGridColumns: Int
        get() = when (sizeClass) {
            ScreenSizeClass.COMPACT -> 1
            ScreenSizeClass.MEDIUM -> 2
            ScreenSizeClass.EXPANDED -> 3
        }
    val episodeColumns: Int
        get() = when {
            widthDp < 420.dp -> 4
            widthDp < 600.dp -> 5
            widthDp < 840.dp -> 5
            widthDp < 1100.dp -> 6
            else -> 8
        }
    val useSplitDetail: Boolean get() = sizeClass != ScreenSizeClass.COMPACT
}

fun computeAdaptiveLayout(widthDp: Dp, heightDp: Dp): AdaptiveLayout {
    val sizeClass = when {
        widthDp < 600.dp -> ScreenSizeClass.COMPACT
        widthDp < 840.dp -> ScreenSizeClass.MEDIUM
        else -> ScreenSizeClass.EXPANDED
    }
    return AdaptiveLayout(
        widthDp = widthDp,
        heightDp = heightDp,
        sizeClass = sizeClass,
        isLandscape = widthDp > heightDp
    )
}

private val ObsidianColorScheme = darkColorScheme(
    primary = ObsidianColors.Accent,
    onPrimary = ObsidianColors.OnAccent,
    primaryContainer = ObsidianColors.AccentDim,
    onPrimaryContainer = ObsidianColors.AccentBright,
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0E1117),
    background = ObsidianColors.Bg,
    onBackground = ObsidianColors.TextPrimary,
    surface = ObsidianColors.Surface,
    onSurface = ObsidianColors.TextPrimary,
    surfaceVariant = ObsidianColors.Card,
    onSurfaceVariant = ObsidianColors.TextSecondary,
    outline = ObsidianColors.Border,
    error = ObsidianColors.Error,
    onError = Color(0xFF2A0909)
)

private val CinemaTypography = Typography(
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.3).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 21.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.5.sp, lineHeight = 15.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 14.sp)
)

/** 全应用唯一主题（深色黑曜石）。 */
@Composable
fun QuarkBoxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ObsidianColorScheme,
        typography = CinemaTypography,
        content = content
    )
}
