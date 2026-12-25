package com.quarkbox.app.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.ScanProgressState
import com.quarkbox.app.ui.library.LibraryColors
import com.quarkbox.app.ui.library.LibraryDesignBase
import com.quarkbox.app.ui.library.LibraryTheme
import com.quarkbox.app.ui.library.TvFocusCard

internal enum class RlStatusTone {
    SUCCESS,
    DANGER,
    NEUTRAL
}

/** 媒体分类卡片展示模型（供资源库抽离与 1b 首页复用）。 */
internal data class RlHomeCategoryCard(
    val catKey: String,
    val title: String,
    val count: Int,
    val posterModels: List<Any>,
    val syncing: Boolean,
    val syncPercent: Int?
)

internal fun buildHomeCategories(
    library: List<MediaItem>,
    scanState: ScanProgressState,
    coverResolver: (MediaItem) -> Any?
): List<RlHomeCategoryCard> {
    val pct: Int? = scanState.rowProgressFraction?.let { (it * 100f).toInt().coerceIn(0, 100) }
    return RlCat.all.map { cat ->
        val items = library
            .filter { RlCat.fromEffective(it.effectiveCategory) == cat }
            .sortedByDescending { it.addedAt }
        val posters = items.mapNotNull { coverResolver(it) }.take(3)
        val isCatSyncing = scanState.running &&
            (scanState.scanCategory == "all" || scanState.scanCategory == cat)
        RlHomeCategoryCard(
            catKey = cat,
            title = RlCat.label(cat),
            count = items.size,
            posterModels = posters,
            syncing = isCatSyncing,
            syncPercent = if (isCatSyncing) pct else null
        )
    }
}

@Composable
internal fun StatusPillBadge(
    label: String,
    tone: RlStatusTone,
    showDot: Boolean = false
) {
    val metrics = LibraryTheme.metrics
    val bgColor = when (tone) {
        RlStatusTone.SUCCESS -> LibraryColors.StatusBadgeBgSuccess
        RlStatusTone.DANGER -> LibraryColors.StatusBadgeBgDanger
        RlStatusTone.NEUTRAL -> LibraryColors.StatusBadgeBgNeutral
    }
    val fgColor = when (tone) {
        RlStatusTone.SUCCESS -> LibraryColors.Success
        RlStatusTone.DANGER -> LibraryColors.Danger
        RlStatusTone.NEUTRAL -> LibraryColors.TextSecondary
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(metrics.itemGapSm),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .padding(horizontal = metrics.statusBadgePaddingH, vertical = metrics.statusBadgePaddingV)
    ) {
        if (showDot) {
            Box(
                modifier = Modifier
                    .size(metrics.statusDotSize)
                    .clip(CircleShape)
                    .background(fgColor)
            )
        }
        Text(
            text = label,
            style = metrics.auxStyle.copy(color = fgColor, fontWeight = FontWeight.Medium),
            maxLines = 1
        )
    }
}

@Composable
internal fun CategoryItemCard(
    card: RlHomeCategoryCard,
    rowHasFocus: Boolean,
    isAnchored: Boolean = false,
    focusRequester: FocusRequester? = null,
    onBoundsChanged: (Rect) -> Unit = {},
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    onLeft: (() -> Boolean)? = null,
    onRight: (() -> Boolean)? = null,
    onUp: (() -> Boolean)? = null,
    onDown: (() -> Boolean)? = null
) {
    val metrics = LibraryTheme.metrics
    TvFocusCard(
        onClick = onClick,
        onLongPress = onLongPress,
        rowHasFocus = rowHasFocus,
        forceFocusedVisual = isAnchored,
        hideWhileAnchored = isAnchored,
        focusRequester = focusRequester,
        onFocused = onFocused,
        onLeft = onLeft,
        onRight = onRight,
        onUp = onUp,
        onDown = onDown,
        modifier = Modifier
            .size(metrics.categoryCardWidth, metrics.categoryCardHeight)
            .onGloballyPositioned { onBoundsChanged(it.boundsInRoot()) }
    ) { focused ->
        CategoryCardBody(card = card, focused = focused || isAnchored)
    }
}

@Composable
internal fun CategoryCardBody(
    card: RlHomeCategoryCard,
    focused: Boolean = false
) {
    val metrics = LibraryTheme.metrics
    val context = LocalContext.current
    val density = LocalDensity.current
    val posterWPx = with(density) { metrics.categoryFanPosterWidth.roundToPx().coerceAtLeast(32) }
    val posterHPx = with(density) { metrics.categoryFanPosterHeight.roundToPx().coerceAtLeast(48) }
    val fanShadowPx = with(density) { metrics.categoryFanShadow.toPx() }
    val posterShape = remember(metrics.tagRadius) { RoundedCornerShape(metrics.tagRadius) }

    Box(modifier = Modifier.fillMaxSize()) {
        val posters = card.posterModels
        if (posters.isNotEmpty()) {
            // 不足 3 张时铺一层低透明度氛围底图，避免左侧或右侧大面积黑洞
            if (posters.size < 3) {
                val bgReq = remember(posters.first(), posterWPx, posterHPx) {
                    ImageRequest.Builder(context)
                        .data(posters.first())
                        .size(posterWPx, posterHPx)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = bgReq,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(0f)
                        .graphicsLayer {
                            alpha = if (posters.size == 1) LibraryDesignBase.CategoryAmbientAlphaSingle
                            else LibraryDesignBase.CategoryAmbientAlphaPair
                        }
                )
            }

            posters.forEachIndexed { idx, model ->
                val pWidth = when (posters.size) {
                    1 -> metrics.categoryFanSingleWidth
                    2 -> metrics.categoryFanPairWidth
                    else -> metrics.categoryFanPosterWidth
                }
                val pHeight = when (posters.size) {
                    1 -> metrics.categoryFanSingleHeight
                    else -> metrics.categoryFanPosterHeight
                }
                val offsetX = when (posters.size) {
                    1 -> metrics.categoryFanSingleOffsetX
                    2 -> metrics.categoryFanSingleOffsetX + metrics.categoryFanPairStepX * idx
                    else -> metrics.categoryFanStartOffsetThree + metrics.categoryFanStepX * idx
                }
                val tiltDeg = when (posters.size) {
                    1 -> -LibraryDesignBase.CategoryFanTiltDeg * 0.55f
                    2 -> if (idx == 0) -LibraryDesignBase.CategoryFanTiltDeg * 0.8f else LibraryDesignBase.CategoryFanTiltDeg * 0.65f
                    else -> when (idx) {
                        0 -> -LibraryDesignBase.CategoryFanTiltDeg
                        1 -> 0f
                        else -> LibraryDesignBase.CategoryFanTiltDeg
                    }
                }
                val arcDrop = when {
                    posters.size == 1 -> 0.dp
                    posters.size == 2 -> if (idx == 0) metrics.categoryFanArcDrop * 0.45f else 0.dp
                    idx == 1 -> 0.dp
                    else -> metrics.categoryFanArcDrop
                }
                val req = remember(model, posterWPx, posterHPx) {
                    ImageRequest.Builder(context)
                        .data(model)
                        .size(posterWPx, posterHPx)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = req,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = offsetX, y = metrics.categoryFanTopOffset + arcDrop)
                        .zIndex((idx + 1).toFloat())
                        .graphicsLayer {
                            rotationZ = tiltDeg
                            shadowElevation = fanShadowPx
                            shape = posterShape
                            clip = true
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                ambientShadowColor = LibraryColors.FocusShadow
                                spotShadowColor = LibraryColors.FocusShadow
                            }
                        }
                        .size(pWidth, pHeight)
                        .background(LibraryColors.CardPlaceholderBase, posterShape)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(4f)
                .background(
                    Brush.verticalGradient(
                        0.0f to LibraryColors.Transparent,
                        0.50f to LibraryColors.CategoryScrimMid,
                        1.0f to LibraryColors.CategoryScrimDark
                    )
                )
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(5f)
                .background(
                    Brush.horizontalGradient(
                        0.0f to if (posters.size >= 3) LibraryColors.CategoryScrimDark else LibraryColors.Transparent,
                        0.32f to if (posters.size >= 3) LibraryColors.CategoryScrimMid else LibraryColors.Transparent,
                        0.74f to LibraryColors.Transparent
                    )
                )
        )

        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .zIndex(6f)
                .fillMaxWidth()
                .padding(metrics.cardPadding)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(metrics.itemGapSm / 2)) {
                Text(
                    text = card.title,
                    style = metrics.sectionTitleStyle,
                    maxLines = 1
                )
                Text(
                    text = "${card.count} 部",
                    style = metrics.auxStyle,
                    maxLines = 1
                )
            }

            if (card.syncing) {
                val label = if (card.syncPercent != null) "同步中 ${card.syncPercent}%" else "同步中"
                StatusPillBadge(label = label, tone = RlStatusTone.NEUTRAL, showDot = true)
            } else if (card.count > 0) {
                StatusPillBadge(label = "已同步", tone = RlStatusTone.SUCCESS, showDot = true)
            }
        }

        if (card.syncing) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .zIndex(7f)
                    .fillMaxWidth()
                    .height(metrics.syncProgressBarHeight)
                    .background(LibraryColors.ProgressTrack)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(card.syncPercent?.let { it / 100f }?.coerceIn(0.08f, 1f) ?: 0.35f)
                        .height(metrics.syncProgressBarHeight)
                        .background(LibraryColors.AccentInfo)
                )
            }
        }

        // Round 3a UI fix: unmistakable crisp white focus ring on CategoryItemCard (scoped here only).
        if (focused) {
            val cardShape = remember(metrics.cardRadius) { RoundedCornerShape(metrics.cardRadius) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(8f)
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = 0.14f),
                            0.35f to Color.Transparent
                        ),
                        shape = cardShape
                    )
                    .border(
                        width = 2.5.dp,
                        color = Color.White,
                        shape = cardShape
                    )
            )
        }
    }
}
