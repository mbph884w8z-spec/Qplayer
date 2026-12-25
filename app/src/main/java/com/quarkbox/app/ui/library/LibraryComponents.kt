package com.quarkbox.app.ui.library

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.os.Build
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size as CoilSize
import coil.transform.Transformation
import com.quarkbox.app.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/* ============================================================
 * 1. 遥控器按键基础设施（长按 500ms + 吃掉抬起事件 + 播放/暂停键等价 OK 短按）
 * ============================================================ */

/**
 * 统一 TV 遥控器按键拦截修饰符：
 * - OK 短按（DirectionCenter / Enter / NumPadEnter）：抬起时若未触发长按则执行 [onClick]。
 * - OK 长按（按下 >= 500ms）：触发 [onLongPress]，并置位标记吃掉对应 KEY_UP，杜绝松手误触短按。
 * - 菜单键（Key.Menu）：直接触发 [onLongPress]。
 * - 播放/暂停键（MediaPlayPause / MediaPlay / MediaPause）：在所有页面等价 OK 短按。
 */
fun Modifier.tvKeyHandler(
    enabled: Boolean = true,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    onLeft: (() -> Boolean)? = null,
    onRight: (() -> Boolean)? = null,
    onUp: (() -> Boolean)? = null,
    onDown: (() -> Boolean)? = null
): Modifier = composed {
    val scope = rememberCoroutineScope()
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnLeft by rememberUpdatedState(onLeft)
    val currentOnRight by rememberUpdatedState(onRight)
    val currentOnUp by rememberUpdatedState(onUp)
    val currentOnDown by rememberUpdatedState(onDown)

    var okPressJob by remember { mutableStateOf<Job?>(null) }
    var okDownActive by remember { mutableStateOf(false) }
    var longPressFired by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            okPressJob?.cancel()
            okPressJob = null
        }
    }

    this.onPreviewKeyEvent { event ->
        if (!enabled) return@onPreviewKeyEvent false
        val native = event.nativeKeyEvent
        when (event.key) {
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                when (event.type) {
                    KeyEventType.KeyDown -> {
                        // 忽略系统自动连发 repeat 事件
                        if (native.repeatCount > 0) return@onPreviewKeyEvent true
                        if (!okDownActive) {
                            okDownActive = true
                            longPressFired = false
                            if (currentOnLongPress != null) {
                                okPressJob?.cancel()
                                okPressJob = scope.launch {
                                    delay(LibraryMotion.LongPressThresholdMs)
                                    if (okDownActive && !longPressFired) {
                                        longPressFired = true
                                        currentOnLongPress?.invoke()
                                    }
                                }
                            }
                        }
                        true
                    }
                    KeyEventType.KeyUp -> {
                        okPressJob?.cancel()
                        okPressJob = null
                        val wasLong = longPressFired
                        val wasDown = okDownActive
                        okDownActive = false
                        longPressFired = false
                        if (wasLong) {
                            // 吞掉长按后的 KEY_UP，避免松手再触发一次短按
                            true
                        } else if (wasDown && native.flags and AndroidKeyEvent.FLAG_CANCELED == 0) {
                            currentOnClick()
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }

            Key.Menu -> {
                if (event.type == KeyEventType.KeyDown && currentOnLongPress != null) {
                    if (native.repeatCount == 0) {
                        currentOnLongPress?.invoke()
                    }
                    true
                } else {
                    false
                }
            }

            Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                if (event.type == KeyEventType.KeyDown && native.repeatCount == 0) {
                    currentOnClick()
                    true
                } else {
                    event.type == KeyEventType.KeyUp
                }
            }

            Key.DirectionLeft -> if (event.type == KeyEventType.KeyDown) currentOnLeft?.invoke() ?: false else false
            Key.DirectionRight -> if (event.type == KeyEventType.KeyDown) currentOnRight?.invoke() ?: false else false
            Key.DirectionUp -> if (event.type == KeyEventType.KeyDown) currentOnUp?.invoke() ?: false else false
            Key.DirectionDown -> if (event.type == KeyEventType.KeyDown) currentOnDown?.invoke() ?: false else false
            else -> false
        }
    }
}

/* ============================================================
 * 2. 存储来源官方透明底 Logo / 图标
 * ============================================================ */

@Composable
fun SourceBrandLogo(
    provider: String,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val base = provider.lowercase().substringBefore(':')
    val resId = when (base) {
        "quark" -> R.drawable.ic_source_quark
        "115" -> R.drawable.ic_source_115
        "smb" -> R.drawable.ic_source_smb
        "webdav" -> R.drawable.ic_source_webdav
        "emby" -> R.drawable.ic_source_emby
        else -> R.drawable.ic_source_smb
    }
    Image(
        painter = painterResource(id = resId),
        contentDescription = provider,
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size)
    )
}

/* ============================================================
 * 3. TvFocusCard：tvOS 风格可聚焦卡片（仅 graphicsLayer 动画，零 relayout）
 * ============================================================ */

@Composable
fun TvFocusCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: (() -> Unit)? = null,
    enabled: Boolean = true,
    rowHasFocus: Boolean = false,
    forceFocusedVisual: Boolean = false,
    hideWhileAnchored: Boolean = false,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    onLeft: (() -> Boolean)? = null,
    onRight: (() -> Boolean)? = null,
    onUp: (() -> Boolean)? = null,
    onDown: (() -> Boolean)? = null,
    backgroundColor: Color = LibraryColors.Surface,
    cornerRadius: Dp = LibraryTheme.metrics.cardRadius,
    drawHairlineBorder: Boolean = true,
    dashedBorder: Boolean = false,
    content: @Composable (focused: Boolean) -> Unit
) {
    val metrics = LibraryTheme.metrics
    val density = LocalDensity.current.density
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val effectiveFocused = isFocused || forceFocusedVisual

    val focusFactor by animateFloatAsState(
        targetValue = if (effectiveFocused) 1f else 0f,
        animationSpec = LibraryMotion.focusSpring(),
        label = "tvCardFocusFactor"
    )
    val scale by animateFloatAsState(
        targetValue = if (effectiveFocused) LibraryMotion.FocusScaleCard else 1f,
        animationSpec = LibraryMotion.focusSpring(),
        label = "tvCardScale"
    )
    val translationYPx by animateFloatAsState(
        targetValue = if (effectiveFocused) metrics.pxOffset(LibraryDesignBase.FocusTranslationYDp, density) else 0f,
        animationSpec = LibraryMotion.focusSpring(),
        label = "tvCardLift"
    )
    val elevationPx by animateFloatAsState(
        targetValue = if (effectiveFocused) metrics.pxOffset(LibraryDesignBase.FocusShadowElevationDp, density) else 0f,
        animationSpec = LibraryMotion.focusSpring(),
        label = "tvCardElevation"
    )
    val targetAlpha = when {
        hideWhileAnchored -> 0f
        effectiveFocused -> 1f
        rowHasFocus -> LibraryMotion.UnfocusedSiblingAlpha
        else -> 1f
    }
    val cardAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = LibraryMotion.focusSpring(),
        label = "tvCardAlpha"
    )

    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }

    Box(
        modifier = modifier
            .zIndex(if (effectiveFocused) 2f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = translationYPx
                alpha = cardAlpha
                shadowElevation = elevationPx
                this.shape = shape
                clip = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ambientShadowColor = LibraryColors.FocusShadow
                    spotShadowColor = LibraryColors.FocusShadow
                }
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { st ->
                if (st.isFocused) onFocused?.invoke()
            }
            .tvKeyHandler(
                enabled = enabled,
                onClick = onClick,
                onLongPress = onLongPress,
                onLeft = onLeft,
                onRight = onRight,
                onUp = onUp,
                onDown = onDown
            )
            .focusable(enabled = enabled, interactionSource = interaction)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .clip(shape)
            .background(backgroundColor, shape)
            .then(
                if (dashedBorder) {
                    Modifier.drawWithContent {
                        drawContent()
                        val strokePx = metrics.dashedStrokeWidth.toPx()
                        val inset = strokePx / 2f
                        val rPx = cornerRadius.toPx()
                        drawRoundRect(
                            color = LibraryColors.DashedBorder,
                            topLeft = Offset(inset, inset),
                            size = Size(size.width - strokePx, size.height - strokePx),
                            cornerRadius = CornerRadius(rPx, rPx),
                            style = Stroke(
                                width = strokePx,
                                pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(metrics.dashedOn.toPx(), metrics.dashedOff.toPx()),
                                    0f
                                )
                            )
                        )
                    }
                } else if (drawHairlineBorder) {
                    Modifier.border(metrics.hairlineWidth, LibraryColors.Hairline, shape)
                } else {
                    Modifier
                }
            )
            .drawWithContent {
                drawContent()
                if (focusFactor > 0.005f) {
                    // 提亮约 8%
                    drawRect(
                        color = LibraryColors.FocusBrightenOverlay.copy(
                            alpha = LibraryColors.FocusBrightenOverlay.alpha * focusFactor
                        )
                    )
                    // 卡片顶部白色渐变高光（alpha 从 0.12 渐变到 0）
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                LibraryColors.FocusTopHighlightStart.copy(
                                    alpha = LibraryColors.FocusTopHighlightStart.alpha * focusFactor
                                ),
                                LibraryColors.FocusTopHighlightEnd
                            ),
                            startY = 0f,
                            endY = size.height * LibraryMotion.HighlightStopRatio
                        )
                    )
                }
            }
    ) {
        content(effectiveFocused)
    }
}

/* ============================================================
 * 4. PillButton：胶囊主 / 次要按钮（聚焦 scale 1.05，次要按钮变白底深字）
 * ============================================================ */

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    syncing: Boolean = false,
    leadingIcon: ImageVector? = null,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    onLeft: (() -> Boolean)? = null,
    onRight: (() -> Boolean)? = null,
    onUp: (() -> Boolean)? = null,
    onDown: (() -> Boolean)? = null
) {
    val metrics = LibraryTheme.metrics
    val density = LocalDensity.current.density
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused && enabled) LibraryMotion.FocusScaleButton else 1f,
        animationSpec = LibraryMotion.focusSpring(),
        label = "pillScale"
    )
    val liftPx by animateFloatAsState(
        targetValue = if (isFocused && enabled) metrics.pxOffset(LibraryDesignBase.PillFocusTranslationYDp, density) else 0f,
        animationSpec = LibraryMotion.focusSpring(),
        label = "pillLift"
    )
    val elevationPx by animateFloatAsState(
        targetValue = if (isFocused && enabled) metrics.pxOffset(LibraryDesignBase.PillFocusShadowElevationDp, density) else 0f,
        animationSpec = LibraryMotion.focusSpring(),
        label = "pillElevation"
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            isFocused && (enabled || syncing) -> LibraryColors.PrimaryButtonFocusedBg
            syncing -> LibraryColors.PrimaryButtonUnfocusedBg
            !enabled -> LibraryColors.DisabledButtonBg
            primary -> LibraryColors.PrimaryButtonUnfocusedBg
            else -> LibraryColors.SecondaryButtonBg
        },
        animationSpec = tween(LibraryMotion.ButtonColorAnimMs),
        label = "pillBg"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            syncing -> LibraryColors.OnLight
            !enabled -> LibraryColors.TextTertiary
            primary -> LibraryColors.OnLight
            isFocused -> LibraryColors.OnLight
            else -> LibraryColors.TextPrimary
        },
        animationSpec = tween(LibraryMotion.ButtonColorAnimMs),
        label = "pillContent"
    )
    val shape = remember { RoundedCornerShape(50) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .zIndex(if (isFocused) 2f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = liftPx
                shadowElevation = elevationPx
                this.shape = shape
                clip = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ambientShadowColor = LibraryColors.FocusShadow
                    spotShadowColor = LibraryColors.FocusShadow
                }
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { if (it.isFocused) onFocused?.invoke() }
            .tvKeyHandler(
                enabled = enabled,
                onClick = onClick,
                onLeft = onLeft,
                onRight = onRight,
                onUp = onUp,
                onDown = onDown
            )
            .focusable(enabled = enabled, interactionSource = interaction)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .clip(shape)
            .background(bgColor, shape)
            .padding(horizontal = metrics.pillPaddingH, vertical = metrics.pillPaddingV)
    ) {
        if (syncing) {
            LibrarySpinnerRing(
                color = contentColor,
                size = metrics.spinnerRingSize,
                strokeWidth = metrics.spinnerRingStroke
            )
            Spacer(Modifier.width(metrics.itemGapSm))
        } else if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(metrics.iconSm)
            )
            Spacer(Modifier.width(metrics.itemGapSm))
        }
        Text(
            text = text,
            style = metrics.bodyMediumStyle.copy(
                color = contentColor,
                fontWeight = FontWeight.SemiBold
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 轻量进度环（仅用于「立即同步」按钮同步中状态，替代重型 Material CircularProgressIndicator）。 */
@Composable
private fun LibrarySpinnerRing(
    color: Color,
    size: Dp,
    strokeWidth: Dp
) {
    val transition = rememberInfiniteTransition(label = "spinnerRing")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = LibraryMotion.SpinnerCycleMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spinnerAngle"
    )
    Canvas(modifier = Modifier.size(size)) {
        val strokePx = strokeWidth.toPx()
        val inset = strokePx / 2f
        val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
        drawArc(
            color = color.copy(alpha = 0.24f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokePx)
        )
        drawArc(
            color = color,
            startAngle = angle,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
    }
}

/* ============================================================
 * 5. TriStateCheckbox：三态圆形勾选框（全选 / 半选 / 未选）
 * ============================================================ */

enum class TriCheckState {
    UNCHECKED,
    INDETERMINATE,
    CHECKED
}

@Composable
fun TriStateCheckbox(
    state: TriCheckState,
    modifier: Modifier = Modifier,
    size: Dp = LibraryTheme.metrics.checkboxSize,
    strokeWidth: Dp = LibraryTheme.metrics.checkboxStroke,
    onLightSurface: Boolean = false
) {
    val activeFill = if (onLightSurface) LibraryColors.OnLight else LibraryColors.AccentLight
    val checkMarkColor = if (onLightSurface) LibraryColors.AccentLight else LibraryColors.OnLight
    val uncheckedColor = if (onLightSurface) LibraryColors.OnLight.copy(alpha = 0.50f) else LibraryColors.TextTertiary

    Canvas(modifier = modifier.size(size)) {
        val strokePx = strokeWidth.toPx()
        val radius = (this.size.minDimension - strokePx) / 2f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        when (state) {
            TriCheckState.CHECKED -> {
                drawCircle(
                    color = activeFill,
                    radius = this.size.minDimension / 2f,
                    center = center
                )
                val checkPath = Path().apply {
                    moveTo(this@Canvas.size.width * 0.28f, this@Canvas.size.height * 0.52f)
                    lineTo(this@Canvas.size.width * 0.44f, this@Canvas.size.height * 0.68f)
                    lineTo(this@Canvas.size.width * 0.74f, this@Canvas.size.height * 0.36f)
                }
                drawPath(
                    path = checkPath,
                    color = checkMarkColor,
                    style = Stroke(width = strokePx * 1.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            TriCheckState.INDETERMINATE -> {
                drawCircle(
                    color = activeFill,
                    radius = radius,
                    center = center,
                    style = Stroke(width = strokePx)
                )
                val innerInset = strokePx
                drawArc(
                    color = activeFill,
                    startAngle = 90f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(innerInset, innerInset),
                    size = Size(this.size.width - innerInset * 2f, this.size.height - innerInset * 2f)
                )
            }

            TriCheckState.UNCHECKED -> {
                drawCircle(
                    color = uncheckedColor,
                    radius = radius,
                    center = center,
                    style = Stroke(width = strokePx)
                )
            }
        }
    }
}

/* ============================================================
 * 6. BlurredBackdrop：一次性 1/8 缩小 + StackBlur + 去色缓存（零实时模糊，API 30 完全兼容）
 * ============================================================ */

/**
 * 一次性后台静态模糊与去色 Coil 变换：
 * 先缩小到 1/8，再做去色与整型 StackBlur（视觉等效 1080p 半径约 25 高斯模糊），结果被 Coil 内存/磁盘缓存。
 */
class DownscaleBlurDesatTransformation(
    private val downscaleFactor: Int = LibraryMotion.BackdropDownscaleFactor,
    private val blurRadius: Int = LibraryMotion.BackdropBlurRadius,
    private val saturation: Float = LibraryMotion.BackdropSaturation
) : Transformation {

    private val scaledRadius: Int =
        max(1, (blurRadius.toFloat() / max(1, downscaleFactor)).roundToInt())

    override val cacheKey: String =
        "lib_blur_desat_s${downscaleFactor}_r${blurRadius}_sr${scaledRadius}_sat${saturation}"

    override suspend fun transform(input: Bitmap, size: CoilSize): Bitmap {
        val srcW = max(1, input.width)
        val srcH = max(1, input.height)
        val targetW = max(16, srcW / max(1, downscaleFactor))
        val targetH = max(16, srcH / max(1, downscaleFactor))

        // 确保非 HARDWARE Bitmap 以便像素读写
        val softwareSrc = if (input.config == Bitmap.Config.ARGB_8888 && !isHardware(input)) {
            input
        } else {
            input.copy(Bitmap.Config.ARGB_8888, false)
        }

        val small = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(small)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
            val cm = ColorMatrix().apply { setSaturation(saturation) }
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(
            softwareSrc,
            android.graphics.Rect(0, 0, srcW, srcH),
            android.graphics.Rect(0, 0, targetW, targetH),
            paint
        )
        if (softwareSrc !== input) softwareSrc.recycle()

        // 1920×1080 -> 1/8 缩至 240×135 -> StackBlur(radius = 3)，数学等效 1080p ~24px 模糊
        return stackBlurInPlace(small, scaledRadius)
    }

    private fun isHardware(bmp: Bitmap): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bmp.config == Bitmap.Config.HARDWARE
}

private fun stackBlurInPlace(bitmap: Bitmap, radius: Int): Bitmap {
    if (radius < 1) return bitmap
    val w = bitmap.width
    val h = bitmap.height
    val pix = IntArray(w * h)
    bitmap.getPixels(pix, 0, w, 0, 0, w, h)

    val wm = w - 1
    val hm = h - 1
    val wh = w * h
    val div = radius + radius + 1

    val r = IntArray(wh)
    val g = IntArray(wh)
    val b = IntArray(wh)
    val vmin = IntArray(max(w, h))

    var divsum = (div + 1) shr 1
    divsum *= divsum
    val dv = IntArray(256 * divsum)
    for (i in 0 until 256 * divsum) {
        dv[i] = i / divsum
    }

    val stack = Array(div) { IntArray(3) }
    val r1 = radius + 1

    var yw = 0
    var yi = 0
    for (y in 0 until h) {
        var rinsum = 0
        var ginsum = 0
        var binsum = 0
        var routsum = 0
        var goutsum = 0
        var boutsum = 0
        var rsum = 0
        var gsum = 0
        var bsum = 0
        for (i in -radius..radius) {
            val p = pix[yi + min(wm, max(i, 0))]
            val sir = stack[i + radius]
            sir[0] = (p and 0xff0000) shr 16
            sir[1] = (p and 0x00ff00) shr 8
            sir[2] = p and 0x0000ff
            val rbs = r1 - abs(i)
            rsum += sir[0] * rbs
            gsum += sir[1] * rbs
            bsum += sir[2] * rbs
            if (i > 0) {
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
            } else {
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
            }
        }
        var stackpointer = radius
        for (x in 0 until w) {
            r[yi] = dv[rsum]
            g[yi] = dv[gsum]
            b[yi] = dv[bsum]
            rsum -= routsum
            gsum -= goutsum
            bsum -= boutsum
            val stackstart = stackpointer - radius + div
            var sir = stack[stackstart % div]
            routsum -= sir[0]
            goutsum -= sir[1]
            boutsum -= sir[2]
            if (y == 0) vmin[x] = min(x + radius + 1, wm)
            val p = pix[yw + vmin[x]]
            sir[0] = (p and 0xff0000) shr 16
            sir[1] = (p and 0x00ff00) shr 8
            sir[2] = p and 0x0000ff
            rinsum += sir[0]
            ginsum += sir[1]
            binsum += sir[2]
            rsum += rinsum
            gsum += ginsum
            bsum += binsum
            stackpointer = (stackpointer + 1) % div
            sir = stack[stackpointer % div]
            routsum += sir[0]
            goutsum += sir[1]
            boutsum += sir[2]
            rinsum -= sir[0]
            ginsum -= sir[1]
            binsum -= sir[2]
            yi++
        }
        yw += w
    }

    for (x in 0 until w) {
        var rinsum = 0
        var ginsum = 0
        var binsum = 0
        var routsum = 0
        var goutsum = 0
        var boutsum = 0
        var rsum = 0
        var gsum = 0
        var bsum = 0
        var yp = -radius * w
        for (i in -radius..radius) {
            yi = max(0, yp) + x
            val sir = stack[i + radius]
            sir[0] = r[yi]
            sir[1] = g[yi]
            sir[2] = b[yi]
            val rbs = r1 - abs(i)
            rsum += r[yi] * rbs
            gsum += g[yi] * rbs
            bsum += b[yi] * rbs
            if (i > 0) {
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
            } else {
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
            }
            if (i < hm) yp += w
        }
        yi = x
        var stackpointer = radius
        for (y in 0 until h) {
            pix[yi] = (0xff000000.toInt() and pix[yi]) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
            rsum -= routsum
            gsum -= goutsum
            bsum -= boutsum
            val stackstart = stackpointer - radius + div
            var sir = stack[stackstart % div]
            routsum -= sir[0]
            goutsum -= sir[1]
            boutsum -= sir[2]
            if (x == 0) vmin[y] = min(y + r1, hm) * w
            val p = x + vmin[y]
            sir[0] = r[p]
            sir[1] = g[p]
            sir[2] = b[p]
            rinsum += sir[0]
            ginsum += sir[1]
            binsum += sir[2]
            rsum += rinsum
            gsum += ginsum
            bsum += binsum
            stackpointer = (stackpointer + 1) % div
            sir = stack[stackpointer]
            routsum += sir[0]
            goutsum += sir[1]
            boutsum += sir[2]
            rinsum -= sir[0]
            ginsum -= sir[1]
            binsum -= sir[2]
            yi += w
        }
    }

    bitmap.setPixels(pix, 0, w, 0, 0, w, h)
    return bitmap
}

@Composable
fun BlurredBackdrop(
    model: Any?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val transformation = remember { DownscaleBlurDesatTransformation() }
    val request = remember(model, context) {
        if (model == null) null
        else {
            ImageRequest.Builder(context)
                .data(model)
                .size(LibraryMotion.BackdropDecodeWidth, LibraryMotion.BackdropDecodeHeight)
                .transformations(transformation)
                .allowHardware(false)
                .crossfade(true)
                .build()
        }
    }

    // 透明底离屏合成：底部通过 DstIn 渐变将剧照 alpha 渐隐至 0，
    // 直接融入页面根背景渐变，彻底消除横向接缝。
    Box(
        modifier = modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                // 整体轻压暗
                drawRect(color = LibraryColors.BackdropOverallDim)
                // 左侧压暗，衬托大标题与统计数字
                drawRect(
                    brush = Brush.horizontalGradient(
                        LibraryMotion.BackdropLeftStopStart to LibraryColors.BackdropLeftScrimStrong,
                        LibraryMotion.BackdropLeftStopMid to LibraryColors.BackdropLeftScrimMid,
                        LibraryMotion.BackdropLeftStopEnd to LibraryColors.Transparent
                    )
                )
                // 底部透明渐隐遮罩（无接缝）
                drawRect(
                    brush = Brush.verticalGradient(
                        LibraryMotion.BackdropFadeStartStop to LibraryColors.BackdropMaskSolid,
                        LibraryMotion.BackdropFadeMidStop to LibraryColors.BackdropMaskSolid.copy(
                            alpha = LibraryMotion.BackdropFadeMidAlpha
                        ),
                        LibraryMotion.BackdropFadeLowStop to LibraryColors.BackdropMaskSolid.copy(
                            alpha = LibraryMotion.BackdropFadeLowAlpha
                        ),
                        LibraryMotion.BackdropFadeEndStop to LibraryColors.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        if (request != null) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                LibraryColors.TextTertiary.copy(alpha = 0.28f),
                                LibraryColors.Transparent
                            )
                        )
                    )
            )
        }
    }
}

/* ============================================================
 * 7. SkeletonBox：呼吸骨架屏（禁止转圈 loading）
 * ============================================================ */

@Composable
fun SkeletonBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = LibraryTheme.metrics.skeletonRadius
) {
    val transition = rememberInfiniteTransition(label = "skeletonPulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = LibraryMotion.SkeletonAlphaMin,
        targetValue = LibraryMotion.SkeletonAlphaMax,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = LibraryMotion.SkeletonPulseMs, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeletonAlpha"
    )
    Box(
        modifier = modifier
            .graphicsLayer { alpha = pulseAlpha }
            .clip(RoundedCornerShape(cornerRadius))
            .background(LibraryColors.Surface)
    )
}

/* ============================================================
 * 8. ContextMenu：锚定卡片右侧（空间不足翻左）弹出菜单
 * ============================================================ */

data class ContextMenuHeader(
    val title: String,
    val status: String,
    val providerIcon: String? = null,
    val fallbackIcon: ImageVector? = null
)

data class ContextMenuItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val subtitle: String? = null,
    val isDanger: Boolean = false,
    val onClick: () -> Unit
)

@Composable
fun ContextMenuOverlay(
    visible: Boolean,
    header: ContextMenuHeader,
    items: List<ContextMenuItem>,
    anchorBoundsInRoot: Rect?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    anchorOverlay: (@Composable () -> Unit)? = null
) {
    if (!visible) return

    val metrics = LibraryTheme.metrics
    val density = LocalDensity.current
    val itemRequesters = remember(items.map { it.id }) { items.map { FocusRequester() } }
    var focusedIdx by remember(items.map { it.id }) { mutableIntStateOf(0) }
    var menuSizePx by remember { mutableStateOf(IntSize.Zero) }
    var entered by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        entered = true
        repeat(6) {
            delay(32)
            if (itemRequesters.isNotEmpty() && runCatching { itemRequesters[0].requestFocus() }.isSuccess) {
                return@LaunchedEffect
            }
        }
    }

    val enterScale by animateFloatAsState(
        targetValue = if (entered) 1f else LibraryMotion.MenuInitialScale,
        animationSpec = tween(durationMillis = LibraryMotion.MenuEnterMs, easing = FastOutSlowInEasing),
        label = "menuScale"
    )
    val enterAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = LibraryMotion.MenuEnterMs, easing = FastOutSlowInEasing),
        label = "menuAlpha"
    )

    BackHandler(enabled = true) { onDismiss() }

    val normalItems = remember(items) { items.filterNot { it.isDanger } }
    val dangerItems = remember(items) { items.filter { it.isDanger } }
    val orderedItems = remember(normalItems, dangerItems) { normalItems + dangerItems }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .zIndex(20f)
    ) {
        val containerWPx = with(density) { maxWidth.toPx() }
        val containerHPx = with(density) { maxHeight.toPx() }
        val menuWPx = with(density) { metrics.menuWidth.toPx() }
        val gapPx = with(density) { metrics.menuGap.toPx() }
        val screenMarginPx = with(density) { metrics.menuScreenMargin.toPx() }

        val placeOnRight = if (anchorBoundsInRoot == null) {
            true
        } else {
            (containerWPx - anchorBoundsInRoot.right - gapPx - screenMarginPx) >= menuWPx
        }

        val menuOffsetX = when {
            anchorBoundsInRoot == null -> ((containerWPx - menuWPx) / 2f).roundToInt()
            placeOnRight -> (anchorBoundsInRoot.right + gapPx).coerceAtMost(containerWPx - menuWPx - screenMarginPx).roundToInt()
            else -> (anchorBoundsInRoot.left - gapPx - menuWPx).coerceAtLeast(screenMarginPx).roundToInt()
        }
        val measuredH = if (menuSizePx.height > 0) menuSizePx.height.toFloat() else containerHPx * 0.5f
        val menuOffsetY = when {
            anchorBoundsInRoot == null -> ((containerHPx - measuredH) / 2f).roundToInt()
            else -> anchorBoundsInRoot.top
                .coerceIn(screenMarginPx, max(screenMarginPx, containerHPx - measuredH - screenMarginPx))
                .roundToInt()
        }

        // 背后 scrim 压暗（点击外侧关闭）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = enterAlpha }
                .background(LibraryColors.Scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )

        // 被操作的卡片在 scrim 之上保持浮起焦点态（anchorBoundsInRoot 已含原卡片 scale/translation，不再二次缩放）
        if (anchorOverlay != null && anchorBoundsInRoot != null) {
            val anchorShape = remember(metrics.cardRadius) { RoundedCornerShape(metrics.cardRadius) }
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            anchorBoundsInRoot.left.roundToInt(),
                            anchorBoundsInRoot.top.roundToInt()
                        )
                    }
                    .size(
                        with(density) { anchorBoundsInRoot.width.toDp() },
                        with(density) { anchorBoundsInRoot.height.toDp() }
                    )
                    .graphicsLayer {
                        shadowElevation = metrics.pxOffset(LibraryDesignBase.FocusShadowElevationDp, density.density)
                        shape = anchorShape
                        clip = false
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            ambientShadowColor = LibraryColors.FocusShadow
                            spotShadowColor = LibraryColors.FocusShadow
                        }
                    }
                    .clip(anchorShape)
                    .background(LibraryColors.Surface, anchorShape)
                    .border(metrics.hairlineWidth, LibraryColors.Hairline, anchorShape)
                    .drawWithContent {
                        drawContent()
                        drawRect(color = LibraryColors.FocusBrightenOverlay)
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    LibraryColors.FocusTopHighlightStart,
                                    LibraryColors.FocusTopHighlightEnd
                                ),
                                startY = 0f,
                                endY = size.height * LibraryMotion.HighlightStopRatio
                            )
                        )
                    }
            ) {
                anchorOverlay()
            }
        }

        val menuShape = remember(metrics.menuRadius) { RoundedCornerShape(metrics.menuRadius) }
        val pivotX = if (placeOnRight) 0f else 1f

        Column(
            modifier = Modifier
                .offset { IntOffset(menuOffsetX, menuOffsetY) }
                .width(metrics.menuWidth)
                .onSizeChanged { menuSizePx = it }
                .graphicsLayer {
                    scaleX = enterScale
                    scaleY = enterScale
                    alpha = enterAlpha
                    transformOrigin = TransformOrigin(pivotX, 0.25f)
                    shadowElevation = metrics.pxOffset(LibraryDesignBase.MenuShadowElevationDp, density.density)
                    shape = menuShape
                    clip = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        ambientShadowColor = LibraryColors.FocusShadow
                        spotShadowColor = LibraryColors.FocusShadow
                    }
                }
                .clip(menuShape)
                .background(LibraryColors.SurfaceElevated, menuShape)
                .border(metrics.hairlineWidth, LibraryColors.Hairline, menuShape)
                .padding(metrics.menuPadding)
        ) {
            // 顶部头部信息：图标 + 名称 + 一行状态
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = metrics.itemGapMd, vertical = metrics.itemGapSm)
            ) {
                if (header.providerIcon != null) {
                    SourceBrandLogo(provider = header.providerIcon, size = metrics.menuHeaderIconSize)
                } else if (header.fallbackIcon != null) {
                    Icon(
                        imageVector = header.fallbackIcon,
                        contentDescription = null,
                        tint = LibraryColors.TextPrimary,
                        modifier = Modifier.size(metrics.menuHeaderIconSize)
                    )
                }
                Spacer(Modifier.width(metrics.itemGapMd))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = header.title,
                        style = metrics.cardTitleStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = header.status,
                        style = metrics.auxStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(metrics.itemGapSm))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(metrics.hairlineWidth)
                    .background(LibraryColors.Hairline)
            )
            Spacer(Modifier.height(metrics.itemGapSm))

            // 菜单项列表（危险操作置底，以分隔线隔开）
            orderedItems.forEachIndexed { idx, item ->
                if (item.isDanger && idx == normalItems.size && normalItems.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = metrics.menuDividerPaddingV)
                            .height(metrics.hairlineWidth)
                            .background(LibraryColors.Hairline)
                    )
                }
                ContextMenuRow(
                    item = item,
                    focused = focusedIdx == idx,
                    focusRequester = itemRequesters[idx],
                    onFocused = { focusedIdx = idx },
                    onClick = { item.onClick() },
                    onUp = {
                        if (idx > 0) {
                            runCatching { itemRequesters[idx - 1].requestFocus() }
                        }
                        true
                    },
                    onDown = {
                        if (idx < orderedItems.lastIndex) {
                            runCatching { itemRequesters[idx + 1].requestFocus() }
                        }
                        true
                    },
                    onLeft = { true },
                    onRight = { true }
                )
            }

            // 底部按键提示
            Text(
                text = "返回键 关闭",
                style = metrics.auxStyle.copy(color = LibraryColors.TextTertiary),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = metrics.menuFooterPaddingTop, bottom = metrics.itemGapSm)
            )
        }
    }
}

@Composable
private fun ContextMenuRow(
    item: ContextMenuItem,
    focused: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onUp: () -> Boolean,
    onDown: () -> Boolean,
    onLeft: () -> Boolean,
    onRight: () -> Boolean
) {
    val metrics = LibraryTheme.metrics
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val highlighted = isFocused || focused
    val itemShape = remember(metrics.menuItemRadius) { RoundedCornerShape(metrics.menuItemRadius) }
    val fgColor = when {
        highlighted && item.isDanger -> LibraryColors.OnLight
        highlighted -> LibraryColors.OnLight
        item.isDanger -> LibraryColors.Danger
        else -> LibraryColors.TextPrimary
    }
    val subColor = when {
        highlighted -> LibraryColors.OnLight.copy(alpha = 0.72f)
        else -> LibraryColors.TextTertiary
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(metrics.menuItemHeight)
            .clip(itemShape)
            .background(if (highlighted) LibraryColors.AccentLight else LibraryColors.Transparent, itemShape)
            .focusRequester(focusRequester)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .tvKeyHandler(
                onClick = onClick,
                onUp = onUp,
                onDown = onDown,
                onLeft = onLeft,
                onRight = onRight
            )
            .focusable(interactionSource = interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = metrics.itemGapLg)
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = fgColor,
            modifier = Modifier.size(metrics.iconMd)
        )
        Spacer(Modifier.width(metrics.itemGapMd))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.label,
                style = metrics.bodyMediumStyle.copy(color = fgColor),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!item.subtitle.isNullOrBlank()) {
                Text(
                    text = item.subtitle,
                    style = metrics.auxStyle.copy(color = subColor),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/* ============================================================
 * 9. LibraryConfirmDialog：二次确认弹窗（默认焦点落在「取消」上）
 * ============================================================ */

@Composable
fun LibraryConfirmDialog(
    visible: Boolean,
    title: String,
    message: String,
    confirmText: String,
    cancelText: String = "取消",
    isDanger: Boolean = false,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    if (!visible) return

    val metrics = LibraryTheme.metrics
    val cancelReq = remember { FocusRequester() }
    val confirmReq = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        repeat(6) {
            delay(32)
            if (runCatching { cancelReq.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    BackHandler(enabled = true) { onCancel() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .zIndex(30f)
            .background(LibraryColors.Scrim)
    ) {
        val shape = remember(metrics.menuRadius) { RoundedCornerShape(metrics.menuRadius) }
        Column(
            modifier = Modifier
                .width(metrics.confirmDialogWidth)
                .clip(shape)
                .background(LibraryColors.SurfaceElevated, shape)
                .border(metrics.hairlineWidth, LibraryColors.Hairline, shape)
                .padding(metrics.dialogPadding)
        ) {
            Text(
                text = title,
                style = metrics.sectionTitleStyle
            )
            Spacer(Modifier.height(metrics.itemGapMd))
            Text(
                text = message,
                style = metrics.bodyStyle.copy(color = LibraryColors.TextSecondary)
            )
            Spacer(Modifier.height(metrics.rowGap))
            Row(
                horizontalArrangement = Arrangement.spacedBy(metrics.itemGapLg, Alignment.End),
                modifier = Modifier.fillMaxWidth()
            ) {
                PillButton(
                    text = cancelText,
                    onClick = onCancel,
                    primary = false,
                    focusRequester = cancelReq,
                    onRight = { runCatching { confirmReq.requestFocus() }; true },
                    onLeft = { true },
                    onUp = { true },
                    onDown = { true }
                )
                PillButton(
                    text = confirmText,
                    onClick = onConfirm,
                    primary = !isDanger,
                    focusRequester = confirmReq,
                    onLeft = { runCatching { cancelReq.requestFocus() }; true },
                    onRight = { true },
                    onUp = { true },
                    onDown = { true }
                )
            }
        }
    }
}

/* ============================================================
 * Previews
 * ============================================================ */

@Preview(widthDp = 960, heightDp = 540, showBackground = true, backgroundColor = 0xFF0A0A0C)
@Composable
private fun LibraryComponentsPreview() {
    LibraryTheme {
        val metrics = LibraryTheme.metrics
        Box(modifier = Modifier.fillMaxSize()) {
            BlurredBackdrop(model = null, modifier = Modifier.fillMaxSize())
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = metrics.safeMarginH, vertical = metrics.safeMarginTop),
                verticalArrangement = Arrangement.spacedBy(metrics.rowGap)
            ) {
                Text("资源库组件规范预览", style = metrics.heroTitleStyle)
                Row(horizontalArrangement = Arrangement.spacedBy(metrics.cardGap)) {
                    TvFocusCard(
                        onClick = {},
                        forceFocusedVisual = true,
                        rowHasFocus = true,
                        modifier = Modifier.size(metrics.sourceCardWidth, metrics.sourceCardHeight)
                    ) {
                        Column(modifier = Modifier.padding(metrics.cardPadding)) {
                            SourceBrandLogo("quark", metrics.logoCardSize)
                            Spacer(Modifier.height(metrics.itemGapSm))
                            Text("夸克网盘", style = metrics.cardTitleStyle)
                            Text("已连接 · 4.85 TB 可用", style = metrics.auxStyle)
                        }
                    }
                    TvFocusCard(
                        onClick = {},
                        rowHasFocus = true,
                        modifier = Modifier.size(metrics.sourceCardWidth, metrics.sourceCardHeight)
                    ) {
                        Column(modifier = Modifier.padding(metrics.cardPadding)) {
                            SourceBrandLogo("115", metrics.logoCardSize)
                            Spacer(Modifier.height(metrics.itemGapSm))
                            Text("115 网盘", style = metrics.cardTitleStyle)
                            Text("已连接", style = metrics.auxStyle)
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(metrics.itemGapLg),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PillButton(text = "立即同步", onClick = {}, primary = true)
                    PillButton(text = "同步中 12/26", onClick = {}, primary = true, syncing = true)
                    PillButton(text = "取消", onClick = {}, primary = false)
                    TriStateCheckbox(TriCheckState.CHECKED)
                    TriStateCheckbox(TriCheckState.INDETERMINATE)
                    TriStateCheckbox(TriCheckState.UNCHECKED)
                }
            }
        }
    }
}

@Preview(widthDp = 960, heightDp = 540, showBackground = true, backgroundColor = 0xFF0A0A0C)
@Composable
private fun ContextMenuPreview() {
    LibraryTheme {
        val metrics = LibraryTheme.metrics
        Box(modifier = Modifier.fillMaxSize().background(LibraryColors.BgGradient)) {
            ContextMenuOverlay(
                visible = true,
                header = ContextMenuHeader(
                    title = "夸克网盘",
                    status = "已连接 · 剩余 4.85 TB · 账号 yang***",
                    providerIcon = "quark"
                ),
                items = listOf(
                    ContextMenuItem("browse", "浏览并选择文件夹", Icons.Rounded.FolderOpen) {},
                    ContextMenuItem("sync", "立即同步此来源", Icons.Rounded.Sync) {},
                    ContextMenuItem("disconnect", "断开连接", Icons.Rounded.Sync, isDanger = true) {}
                ),
                anchorBoundsInRoot = Rect(
                    metrics.safeMarginH.value,
                    metrics.safeMarginTop.value * 2,
                    metrics.safeMarginH.value + metrics.sourceCardWidth.value,
                    metrics.safeMarginTop.value * 2 + metrics.sourceCardHeight.value
                ),
                onDismiss = {}
            )
        }
    }
}

@Preview(widthDp = 960, heightDp = 540, showBackground = true, backgroundColor = 0xFF0A0A0C)
@Composable
private fun SourceLogosPreview() {
    LibraryStep1LogosShowcase()
}
