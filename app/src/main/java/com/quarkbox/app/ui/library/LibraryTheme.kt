package com.quarkbox.app.ui.library

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min

/**
 * 资源库 tvOS 重构统一 Design Tokens（严格按照 Robinson 修订版 2026-12-19 规范定义）。
 *
 * - 全局禁止出现金色、琥珀色、高饱和蓝色。
 * - 所有数值均以 1920×1080 画布为基准，通过 [LibraryMetrics] 按
 *   `scale = min(screenWidthDp / 1920f, screenHeightDp / 1080f).coerceAtLeast(0.4f)` 统一等比换算。
 * - 业务 UI 与通用组件严禁写死颜色、圆角、字号或换算后的尺寸。
 */
object LibraryColors {
    // 基础背景渐变 (#0A0A0C -> #121214)
    val BgTop = Color(0xFF0A0A0C)
    val BgBottom = Color(0xFF121214)
    val BgGradient: Brush = Brush.verticalGradient(listOf(BgTop, BgBottom))

    // 表面色
    val Surface = Color(0xFF1C1C1E).copy(alpha = 0.80f)
    val SurfaceElevated = Color(0xFF2C2C2E).copy(alpha = 0.92f)
    val Scrim = Color(0xFF000000).copy(alpha = 0.55f)

    // 文字色
    val TextPrimary = Color(0xFFF2F2F7)
    val TextSecondary = Color(0xFF8E8E93)
    val TextTertiary = Color(0xFF636366)
    val OnLight = Color(0xFF1C1C1E)

    // 强调与状态色（仅允许淡色/柔和状态色，无高饱和蓝、金、琥珀）
    val AccentLight = Color(0xFFF2F2F7)
    val AccentInfo = Color(0xFFA8C7FA)
    val Success = Color(0xFF8FD3B6)
    val Danger = Color(0xFFFF8A80)
    val Hairline = Color(0xFFFFFFFF).copy(alpha = 0.08f)

    // 派生中性焦点 / 按钮 / 遮罩 token
    val Transparent = Color.Transparent
    val FocusShadow = Color(0xFF000000).copy(alpha = 0.60f)
    val FocusTopHighlightStart = Color(0xFFFFFFFF).copy(alpha = 0.12f)
    val FocusTopHighlightEnd = Color(0xFFFFFFFF).copy(alpha = 0f)
    val FocusBrightenOverlay = Color(0xFFFFFFFF).copy(alpha = 0.08f)
    val SecondaryButtonBg = Color(0xFF3A3A3C).copy(alpha = 0.72f)
    val PrimaryButtonUnfocusedBg = Color(0xFFD2D2D8).copy(alpha = 0.86f)
    val PrimaryButtonFocusedBg = Color(0xFFFFFFFF)
    val DisabledButtonBg = Color(0xFF2C2C2E).copy(alpha = 0.50f)
    val DashedBorder = Color(0xFFFFFFFF).copy(alpha = 0.18f)
    val BackdropScrimTop = Color(0xFF0A0A0C).copy(alpha = 0.45f)
    val BackdropScrimMid = Color(0xFF0A0A0C).copy(alpha = 0.62f)
    val BackdropScrimBottom = BgBottom
    val ProgressTrack = Color(0xFFFFFFFF).copy(alpha = 0.14f)
    val CardPlaceholderBase = Color(0xFF242426)
    val StatusBadgeBgSuccess = Color(0xFF8FD3B6).copy(alpha = 0.16f)
    val StatusBadgeBgDanger = Color(0xFFFF8A80).copy(alpha = 0.16f)
    val StatusBadgeBgNeutral = Color(0xFFFFFFFF).copy(alpha = 0.10f)
    val CategoryScrimDark = Color(0xFF0A0A0C).copy(alpha = 0.94f)
    val CategoryScrimMid = Color(0xFF0A0A0C).copy(alpha = 0.58f)
    val BackdropMaskSolid = Color(0xFF000000)
    val BackdropLeftScrimStrong = Color(0xFF0A0A0C).copy(alpha = 0.90f)
    val BackdropLeftScrimMid = Color(0xFF0A0A0C).copy(alpha = 0.55f)
    val BackdropOverallDim = Color(0xFF0A0A0C).copy(alpha = 0.28f)
}

/** 1920×1080 基准设计数值（文档原始值）。 */
object LibraryDesignBase {
    const val RefWidthDp = 1920f
    const val RefHeightDp = 1080f
    const val MinScale = 0.4f

    // 字体（sp）
    const val HeroTitleSp = 48f
    const val SectionTitleSp = 28f
    const val CardTitleSp = 24f
    const val BodySp = 20f
    const val AuxSp = 16f
    const val StatNumberSp = 56f
    const val StatUnitSp = 16f

    // 圆角（dp）
    const val CardRadiusDp = 20f
    const val MenuRadiusDp = 24f
    const val DrawerLeftRadiusDp = 32f
    const val TagRadiusDp = 8f
    const val QrCardRadiusDp = 20f
    const val SkeletonRadiusDp = 12f
    const val MenuItemRadiusDp = 14f

    // 间距（dp）
    const val SafeMarginHDp = 64f
    const val SafeMarginTopDp = 40f
    const val RowGapDp = 40f
    const val CardGapDp = 24f
    const val SectionHeaderGapDp = 20f
    const val CardPaddingDp = 24f
    const val MenuGapDp = 16f
    const val MenuPaddingDp = 16f
    const val DialogPaddingDp = 36f
    const val ItemGapSmDp = 8f
    const val ItemGapMdDp = 12f
    const val ItemGapLgDp = 16f
    const val MenuScreenMarginDp = 32f

    // 组件尺寸（dp）
    const val SourceCardWidthDp = 300f
    const val SourceCardHeightDp = 176f
    const val CategoryCardWidthDp = 420f
    const val CategoryCardHeightDp = 236f
    const val MenuWidthDp = 420f
    const val MenuItemHeightDp = 64f
    const val AddSourceWidthDp = 1200f
    const val AddSourceHeightDp = 680f
    const val ConfirmDialogWidthDp = 560f
    const val InfoDialogWidthDp = 760f
    const val InfoDialogMaxListHeightDp = 240f
    const val DialogToggleRowHeightDp = 72f
    const val DialogToggleTrackWidthDp = 56f
    const val DialogToggleTrackHeightDp = 32f
    const val DialogToggleThumbSizeDp = 26f
    const val FocusTranslationYDp = -6f
    const val FocusShadowElevationDp = 24f
    const val PillFocusTranslationYDp = -4f
    const val PillFocusShadowElevationDp = 20f
    const val MenuShadowElevationDp = 32f
    const val SyncProgressBarHeightDp = 2f
    const val CapacityBarHeightDp = 6f
    const val CheckboxSizeDp = 28f
    const val CheckboxStrokeDp = 2.5f
    const val PillPaddingHDp = 32f
    const val PillPaddingVDp = 14f
    const val IconSmDp = 22f
    const val IconMdDp = 28f
    const val IconLgDp = 48f
    const val LogoCardSizeDp = 48f
    const val LogoCloseupSizeDp = 120f
    const val SpinnerRingSizeDp = 22f
    const val SpinnerRingStrokeDp = 2.5f
    const val HairlineWidthDp = 1f
    const val SkeletonTitleHeightDp = 28f
    const val SkeletonLineHeightDp = 18f
    const val SkeletonWideWidthDp = 320f
    const val SkeletonMediumWidthDp = 220f
    const val SkeletonCardHeightDp = 120f
    const val MenuHeaderIconSizeDp = 40f
    const val MenuFooterPaddingTopDp = 10f
    const val MenuDividerPaddingVDp = 8f
    const val BackdropPreviewHeightDp = 340f

    // Step 2 首页版式基准值（1920×1080）
    const val TopNavClearanceDp = 104f
    const val HeroHeightDp = 340f
    const val HeroStatGapDp = 48f
    const val HeroStatUnitGapDp = 10f
    const val HeroTextTopGapDp = 18f
    const val HeroAuxTopGapDp = 12f
    const val SectionLineGapDp = 18f
    const val StatusBadgePaddingHDp = 14f
    const val StatusBadgePaddingVDp = 5f
    const val StatusDotSizeDp = 8f
    const val CategoryPosterWidthDp = 112f
    const val CategoryPosterHeightDp = 168f
    const val CategoryPosterGapDp = 10f
    const val CategoryFanPosterWidthDp = 128f
    const val CategoryFanPosterHeightDp = 190f
    const val CategoryFanStepXDp = 90f
    const val CategoryFanStartOffsetThreeDp = 100f
    const val CategoryFanStartOffsetFewDp = 26f
    const val CategoryFanSingleWidthDp = 152f
    const val CategoryFanSingleHeightDp = 212f
    const val CategoryFanSingleOffsetXDp = 26f
    const val CategoryFanPairWidthDp = 140f
    const val CategoryFanPairStepXDp = 112f
    const val CategoryFanTopOffsetDp = 14f
    const val CategoryFanTiltDeg = 7f
    const val CategoryFanArcDropDp = 12f
    const val CategoryFanShadowDp = 10f
    const val CategoryAmbientAlphaSingle = 0.28f
    const val CategoryAmbientAlphaPair = 0.20f

    // Step 4 文件夹抽屉（Miller Columns）基准值
    const val DrawerWidthFraction = 0.65f
    const val DrawerHeaderPaddingHDp = 36f
    const val DrawerHeaderPaddingVDp = 24f
    const val DrawerRowHeightDp = 96f
    const val DrawerParentRowHeightDp = 64f
    const val DrawerThumbWidthDp = 52f
    const val DrawerThumbHeightDp = 72f
    const val DrawerBottomBarHeightDp = 112f
    const val DrawerColPaddingDp = 16f
    const val DrawerTagPaddingHDp = 10f
    const val DrawerTagPaddingVDp = 3f
    const val DrawerCheckPillPaddingHDp = 14f
    const val DrawerCheckPillPaddingVDp = 8f
    const val DrawerLooseBannerPaddingHDp = 14f
    const val DrawerLooseBannerPaddingVDp = 10f
    const val DrawerColWeightTwoParent = 0.32f

    // Step 5 添加来源分栏弹窗 / 分类海报墙 / 来源选择弹窗基准值（1920×1080）
    const val AddSourceLeftWidthDp = 340f
    const val AddSourceLeftRowHeightDp = 76f
    const val AddSourceQrSizeDp = 260f
    const val AddSourceQrPadDp = 18f
    const val AddSourceFieldHeightDp = 64f
    const val AddSourcePortWidthDp = 140f
    const val AddSourceLabelWidthDp = 116f
    const val AddSourceStepBadgeDp = 28f
    const val AddSourcePanePaddingDp = 32f
    const val AddSourceCookieHeightDp = 156f
    const val AddSourceScanBannerHeightDp = 46f
    const val PosterWallGridCols = 5
    const val PosterWallCardWidthDp = 310f
    const val PosterWallFocusRingWidthDp = 3f
    const val SourceChooserWidthDp = 600f
    const val SourceChooserRowHeightDp = 82f
    const val DrawerColWeightTwoCurrent = 0.68f
    const val DrawerColWeightThreeFirst = 0.22f
    const val DrawerColWeightThreeSecond = 0.24f
    const val DrawerColWeightThreeCurrent = 0.54f
    const val DashedStrokeWidthDp = 2f
    const val DashedOnDp = 10f
    const val DashedOffDp = 8f
    const val RowContentPaddingVDp = 20f
    const val ClockTextSp = 22f
    const val AddCardPlusSizeDp = 28f
    const val SourceCardTopPaddingDp = 22f
    const val CategoryBackdropHeightDp = 176f
    const val CategoryPosterTopOffsetDp = 12f
    const val CategoryPosterRightOffsetDp = 16f
    const val NavPillPaddingHDp = 22f
    const val NavPillPaddingVDp = 10f
    const val NavOuterPaddingHDp = 8f
    const val NavOuterPaddingVDp = 6f
    const val NavTopPaddingDp = 24f
    const val NavTextSp = 22f
}

/** 动效与交互常量。 */
object LibraryMotion {
    const val FocusScaleCard = 1.08f
    const val FocusScaleButton = 1.05f
    const val UnfocusedSiblingAlpha = 0.75f
    const val PosterWallUnfocusedAlpha = 0.62f
    const val FocusSpringDamping = 0.8f
    const val FocusSpringStiffness = 400f
    const val MenuEnterMs = 160
    const val MenuInitialScale = 0.92f
    const val DrawerSlideMs = 220
    const val LongPressThresholdMs = 500L
    const val SkeletonPulseMs = 1300
    const val SkeletonAlphaMin = 0.42f
    const val SkeletonAlphaMax = 0.85f
    const val SpinnerCycleMs = 850
    const val ButtonColorAnimMs = 140
    const val HighlightStopRatio = 0.52f
    const val ScrimTopStop = 0.0f
    const val ScrimMidStop = 0.58f
    const val ScrimBottomStop = 1.0f

    const val BackdropDownscaleFactor = 8
    const val BackdropBlurRadius = 25
    const val BackdropSaturation = 0.15f
    const val BackdropDecodeWidth = 1920
    const val BackdropDecodeHeight = 1080
    const val BackdropFadeStartStop = 0.0f
    const val BackdropFadeMidStop = 0.48f
    const val BackdropFadeLowStop = 0.80f
    const val BackdropFadeEndStop = 1.0f
    const val BackdropFadeMidAlpha = 0.88f
    const val BackdropFadeLowAlpha = 0.25f
    const val BackdropLeftStopStart = 0.0f
    const val BackdropLeftStopMid = 0.42f
    const val BackdropLeftStopEnd = 0.78f
    const val SyncDoneFadeDurationMs = 2000L

    fun <T> focusSpring(): SpringSpec<T> = spring(
        dampingRatio = FocusSpringDamping,
        stiffness = FocusSpringStiffness
    )
}

/**
 * 基于当前视口计算的等比度量对象。
 * 所有页面/组件统一从 `LibraryTheme.metrics` 获取换算后的 Dp / TextStyle。
 */
@Immutable
data class LibraryMetrics(val scale: Float) {
    fun dp(base: Float): Dp = (base * scale).dp
    fun sp(base: Float): TextUnit = (base * scale).sp
    fun pxOffset(baseDp: Float, density: Float): Float = baseDp * scale * density

    // 圆角
    val cardRadius: Dp get() = dp(LibraryDesignBase.CardRadiusDp)
    val menuRadius: Dp get() = dp(LibraryDesignBase.MenuRadiusDp)
    val drawerLeftRadius: Dp get() = dp(LibraryDesignBase.DrawerLeftRadiusDp)
    val tagRadius: Dp get() = dp(LibraryDesignBase.TagRadiusDp)
    val qrCardRadius: Dp get() = dp(LibraryDesignBase.QrCardRadiusDp)
    val skeletonRadius: Dp get() = dp(LibraryDesignBase.SkeletonRadiusDp)
    val menuItemRadius: Dp get() = dp(LibraryDesignBase.MenuItemRadiusDp)

    // 间距
    val safeMarginH: Dp get() = dp(LibraryDesignBase.SafeMarginHDp)
    val safeMarginTop: Dp get() = dp(LibraryDesignBase.SafeMarginTopDp)
    val rowGap: Dp get() = dp(LibraryDesignBase.RowGapDp)
    val cardGap: Dp get() = dp(LibraryDesignBase.CardGapDp)
    val sectionHeaderGap: Dp get() = dp(LibraryDesignBase.SectionHeaderGapDp)
    val cardPadding: Dp get() = dp(LibraryDesignBase.CardPaddingDp)
    val menuGap: Dp get() = dp(LibraryDesignBase.MenuGapDp)
    val menuPadding: Dp get() = dp(LibraryDesignBase.MenuPaddingDp)
    val dialogPadding: Dp get() = dp(LibraryDesignBase.DialogPaddingDp)
    val itemGapSm: Dp get() = dp(LibraryDesignBase.ItemGapSmDp)
    val itemGapMd: Dp get() = dp(LibraryDesignBase.ItemGapMdDp)
    val itemGapLg: Dp get() = dp(LibraryDesignBase.ItemGapLgDp)
    val menuScreenMargin: Dp get() = dp(LibraryDesignBase.MenuScreenMarginDp)

    // 尺寸
    val sourceCardWidth: Dp get() = dp(LibraryDesignBase.SourceCardWidthDp)
    val sourceCardHeight: Dp get() = dp(LibraryDesignBase.SourceCardHeightDp)
    val categoryCardWidth: Dp get() = dp(LibraryDesignBase.CategoryCardWidthDp)
    val categoryCardHeight: Dp get() = dp(LibraryDesignBase.CategoryCardHeightDp)
    val menuWidth: Dp get() = dp(LibraryDesignBase.MenuWidthDp)
    val menuItemHeight: Dp get() = dp(LibraryDesignBase.MenuItemHeightDp)
    val addSourceWidth: Dp get() = dp(LibraryDesignBase.AddSourceWidthDp)
    val addSourceHeight: Dp get() = dp(LibraryDesignBase.AddSourceHeightDp)
    val confirmDialogWidth: Dp get() = dp(LibraryDesignBase.ConfirmDialogWidthDp)
    val infoDialogWidth: Dp get() = dp(LibraryDesignBase.InfoDialogWidthDp)
    val infoDialogMaxListHeight: Dp get() = dp(LibraryDesignBase.InfoDialogMaxListHeightDp)
    val dialogToggleRowHeight: Dp get() = dp(LibraryDesignBase.DialogToggleRowHeightDp)
    val dialogToggleTrackWidth: Dp get() = dp(LibraryDesignBase.DialogToggleTrackWidthDp)
    val dialogToggleTrackHeight: Dp get() = dp(LibraryDesignBase.DialogToggleTrackHeightDp)
    val dialogToggleThumbSize: Dp get() = dp(LibraryDesignBase.DialogToggleThumbSizeDp)
    val focusShadowElevation: Dp get() = dp(LibraryDesignBase.FocusShadowElevationDp)
    val menuShadowElevation: Dp get() = dp(LibraryDesignBase.MenuShadowElevationDp)
    val syncProgressBarHeight: Dp get() = dp(LibraryDesignBase.SyncProgressBarHeightDp)
    val capacityBarHeight: Dp get() = dp(LibraryDesignBase.CapacityBarHeightDp)
    val checkboxSize: Dp get() = dp(LibraryDesignBase.CheckboxSizeDp)
    val checkboxStroke: Dp get() = dp(LibraryDesignBase.CheckboxStrokeDp)
    val pillPaddingH: Dp get() = dp(LibraryDesignBase.PillPaddingHDp)
    val pillPaddingV: Dp get() = dp(LibraryDesignBase.PillPaddingVDp)
    val iconSm: Dp get() = dp(LibraryDesignBase.IconSmDp)
    val iconMd: Dp get() = dp(LibraryDesignBase.IconMdDp)
    val iconLg: Dp get() = dp(LibraryDesignBase.IconLgDp)
    val logoCardSize: Dp get() = dp(LibraryDesignBase.LogoCardSizeDp)
    val logoCloseupSize: Dp get() = dp(LibraryDesignBase.LogoCloseupSizeDp)
    val spinnerRingSize: Dp get() = dp(LibraryDesignBase.SpinnerRingSizeDp)
    val spinnerRingStroke: Dp get() = dp(LibraryDesignBase.SpinnerRingStrokeDp)
    val hairlineWidth: Dp get() = LibraryDesignBase.HairlineWidthDp.dp
    val menuHeaderIconSize: Dp get() = dp(LibraryDesignBase.MenuHeaderIconSizeDp)
    val menuFooterPaddingTop: Dp get() = dp(LibraryDesignBase.MenuFooterPaddingTopDp)
    val menuDividerPaddingV: Dp get() = dp(LibraryDesignBase.MenuDividerPaddingVDp)

    // Step 2 首页度量
    val topNavClearance: Dp get() = dp(LibraryDesignBase.TopNavClearanceDp)
    val heroHeight: Dp get() = dp(LibraryDesignBase.HeroHeightDp)
    val heroStatGap: Dp get() = dp(LibraryDesignBase.HeroStatGapDp)
    val heroStatUnitGap: Dp get() = dp(LibraryDesignBase.HeroStatUnitGapDp)
    val heroTextTopGap: Dp get() = dp(LibraryDesignBase.HeroTextTopGapDp)
    val heroAuxTopGap: Dp get() = dp(LibraryDesignBase.HeroAuxTopGapDp)
    val sectionLineGap: Dp get() = dp(LibraryDesignBase.SectionLineGapDp)
    val statusBadgePaddingH: Dp get() = dp(LibraryDesignBase.StatusBadgePaddingHDp)
    val statusBadgePaddingV: Dp get() = dp(LibraryDesignBase.StatusBadgePaddingVDp)
    val statusDotSize: Dp get() = dp(LibraryDesignBase.StatusDotSizeDp)
    val categoryPosterWidth: Dp get() = dp(LibraryDesignBase.CategoryPosterWidthDp)
    val categoryPosterHeight: Dp get() = dp(LibraryDesignBase.CategoryPosterHeightDp)
    val categoryPosterGap: Dp get() = dp(LibraryDesignBase.CategoryPosterGapDp)
    val categoryFanPosterWidth: Dp get() = dp(LibraryDesignBase.CategoryFanPosterWidthDp)
    val categoryFanPosterHeight: Dp get() = dp(LibraryDesignBase.CategoryFanPosterHeightDp)
    val categoryFanStepX: Dp get() = dp(LibraryDesignBase.CategoryFanStepXDp)
    val categoryFanStartOffsetThree: Dp get() = dp(LibraryDesignBase.CategoryFanStartOffsetThreeDp)
    val categoryFanStartOffsetFew: Dp get() = dp(LibraryDesignBase.CategoryFanStartOffsetFewDp)
    val categoryFanTopOffset: Dp get() = dp(LibraryDesignBase.CategoryFanTopOffsetDp)
    val categoryFanArcDrop: Dp get() = dp(LibraryDesignBase.CategoryFanArcDropDp)
    val categoryFanShadow: Dp get() = dp(LibraryDesignBase.CategoryFanShadowDp)
    val categoryFanSingleWidth: Dp get() = dp(LibraryDesignBase.CategoryFanSingleWidthDp)
    val categoryFanSingleHeight: Dp get() = dp(LibraryDesignBase.CategoryFanSingleHeightDp)
    val categoryFanSingleOffsetX: Dp get() = dp(LibraryDesignBase.CategoryFanSingleOffsetXDp)
    val categoryFanPairWidth: Dp get() = dp(LibraryDesignBase.CategoryFanPairWidthDp)
    val categoryFanPairStepX: Dp get() = dp(LibraryDesignBase.CategoryFanPairStepXDp)

    // Step 4 文件夹抽屉度量
    val drawerHeaderPaddingH: Dp get() = dp(LibraryDesignBase.DrawerHeaderPaddingHDp)
    val drawerHeaderPaddingV: Dp get() = dp(LibraryDesignBase.DrawerHeaderPaddingVDp)
    val drawerRowHeight: Dp get() = dp(LibraryDesignBase.DrawerRowHeightDp)
    val drawerParentRowHeight: Dp get() = dp(LibraryDesignBase.DrawerParentRowHeightDp)
    val drawerThumbWidth: Dp get() = dp(LibraryDesignBase.DrawerThumbWidthDp)
    val drawerThumbHeight: Dp get() = dp(LibraryDesignBase.DrawerThumbHeightDp)
    val drawerBottomBarHeight: Dp get() = dp(LibraryDesignBase.DrawerBottomBarHeightDp)
    val drawerColPadding: Dp get() = dp(LibraryDesignBase.DrawerColPaddingDp)
    val drawerTagPaddingH: Dp get() = dp(LibraryDesignBase.DrawerTagPaddingHDp)
    val drawerTagPaddingV: Dp get() = dp(LibraryDesignBase.DrawerTagPaddingVDp)
    val drawerCheckPillPaddingH: Dp get() = dp(LibraryDesignBase.DrawerCheckPillPaddingHDp)
    val drawerCheckPillPaddingV: Dp get() = dp(LibraryDesignBase.DrawerCheckPillPaddingVDp)
    val drawerLooseBannerPaddingH: Dp get() = dp(LibraryDesignBase.DrawerLooseBannerPaddingHDp)
    val drawerLooseBannerPaddingV: Dp get() = dp(LibraryDesignBase.DrawerLooseBannerPaddingVDp)

    // Step 5 度量
    val addSourceLeftWidth: Dp get() = dp(LibraryDesignBase.AddSourceLeftWidthDp)
    val addSourceLeftRowHeight: Dp get() = dp(LibraryDesignBase.AddSourceLeftRowHeightDp)
    val addSourceQrSize: Dp get() = dp(LibraryDesignBase.AddSourceQrSizeDp)
    val addSourceQrPad: Dp get() = dp(LibraryDesignBase.AddSourceQrPadDp)
    val addSourceFieldHeight: Dp get() = dp(LibraryDesignBase.AddSourceFieldHeightDp)
    val addSourcePortWidth: Dp get() = dp(LibraryDesignBase.AddSourcePortWidthDp)
    val addSourceLabelWidth: Dp get() = dp(LibraryDesignBase.AddSourceLabelWidthDp)
    val addSourceStepBadge: Dp get() = dp(LibraryDesignBase.AddSourceStepBadgeDp)
    val addSourcePanePadding: Dp get() = dp(LibraryDesignBase.AddSourcePanePaddingDp)
    val addSourceCookieHeight: Dp get() = dp(LibraryDesignBase.AddSourceCookieHeightDp)
    val addSourceScanBannerHeight: Dp get() = dp(LibraryDesignBase.AddSourceScanBannerHeightDp)
    val posterWallCardWidth: Dp get() = dp(LibraryDesignBase.PosterWallCardWidthDp)
    val posterWallFocusRingWidth: Dp get() = dp(LibraryDesignBase.PosterWallFocusRingWidthDp)
    val sourceChooserWidth: Dp get() = dp(LibraryDesignBase.SourceChooserWidthDp)
    val sourceChooserRowHeight: Dp get() = dp(LibraryDesignBase.SourceChooserRowHeightDp)
    val dashedStrokeWidth: Dp get() = dp(LibraryDesignBase.DashedStrokeWidthDp)
    val dashedOn: Dp get() = dp(LibraryDesignBase.DashedOnDp)
    val dashedOff: Dp get() = dp(LibraryDesignBase.DashedOffDp)
    val rowContentPaddingV: Dp get() = dp(LibraryDesignBase.RowContentPaddingVDp)
    val addCardPlusSize: Dp get() = dp(LibraryDesignBase.AddCardPlusSizeDp)
    val categoryPosterTopOffset: Dp get() = dp(LibraryDesignBase.CategoryPosterTopOffsetDp)
    val categoryPosterRightOffset: Dp get() = dp(LibraryDesignBase.CategoryPosterRightOffsetDp)
    val clockTextStyle: TextStyle
        get() = TextStyle(
            fontSize = sp(LibraryDesignBase.ClockTextSp),
            fontWeight = FontWeight.Medium,
            color = LibraryColors.TextPrimary,
            fontFeatureSettings = "tnum"
        )

    // 排版样式
    val heroTitleStyle: TextStyle
        get() = TextStyle(
            fontSize = sp(LibraryDesignBase.HeroTitleSp),
            fontWeight = FontWeight.Bold,
            color = LibraryColors.TextPrimary
        )

    val sectionTitleStyle: TextStyle
        get() = TextStyle(
            fontSize = sp(LibraryDesignBase.SectionTitleSp),
            fontWeight = FontWeight.SemiBold,
            color = LibraryColors.TextPrimary
        )

    val cardTitleStyle: TextStyle
        get() = TextStyle(
            fontSize = sp(LibraryDesignBase.CardTitleSp),
            fontWeight = FontWeight.SemiBold,
            color = LibraryColors.TextPrimary
        )

    val bodyStyle: TextStyle
        get() = TextStyle(
            fontSize = sp(LibraryDesignBase.BodySp),
            fontWeight = FontWeight.Normal,
            color = LibraryColors.TextPrimary
        )

    val bodyMediumStyle: TextStyle
        get() = TextStyle(
            fontSize = sp(LibraryDesignBase.BodySp),
            fontWeight = FontWeight.Medium,
            color = LibraryColors.TextPrimary
        )

    val auxStyle: TextStyle
        get() = TextStyle(
            fontSize = sp(LibraryDesignBase.AuxSp),
            fontWeight = FontWeight.Normal,
            color = LibraryColors.TextSecondary
        )

    val statNumberStyle: TextStyle
        get() = TextStyle(
            fontSize = sp(LibraryDesignBase.StatNumberSp),
            fontWeight = FontWeight.Bold,
            color = LibraryColors.TextPrimary
        )

    val statUnitStyle: TextStyle
        get() = TextStyle(
            fontSize = sp(LibraryDesignBase.StatUnitSp),
            fontWeight = FontWeight.Normal,
            color = LibraryColors.TextSecondary
        )
}

val LocalLibraryMetrics = staticCompositionLocalOf { LibraryMetrics(scale = 0.5f) }

object LibraryTheme {
    val metrics: LibraryMetrics
        @Composable get() = LocalLibraryMetrics.current

    val colors: LibraryColors = LibraryColors
}

@Composable
fun LibraryTheme(
    content: @Composable () -> Unit
) {
    val cfg = LocalConfiguration.current
    val scale = remember(cfg.screenWidthDp, cfg.screenHeightDp) {
        val byW = cfg.screenWidthDp / LibraryDesignBase.RefWidthDp
        val byH = cfg.screenHeightDp / LibraryDesignBase.RefHeightDp
        min(byW, byH).coerceAtLeast(LibraryDesignBase.MinScale)
    }
    val metrics = remember(scale) { LibraryMetrics(scale = scale) }
    CompositionLocalProvider(
        LocalLibraryMetrics provides metrics,
        content = content
    )
}
