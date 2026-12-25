package com.quarkbox.app.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.quarkbox.app.data.AppStore
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.ScanProgressState
import com.quarkbox.app.data.WatchProgress
import com.quarkbox.app.data.formatDurationMs
import com.quarkbox.app.ui.theme.AdaptiveLayout
import com.quarkbox.app.ui.theme.ObsidianColors
import com.quarkbox.app.ui.theme.ScreenSizeClass
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun PosterArtwork(
    item: MediaItem,
    store: AppStore,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val model = remember(item.coverLocal, item.coverRemote, item.meta?.coverLocal, item.meta?.coverUrl) {
        store.resolveCoverModel(item)
    }
    if (model != null) {
        SubcomposeAsyncImage(
            model = model,
            contentDescription = item.title,
            contentScale = contentScale,
            modifier = modifier,
            loading = { FallbackPosterArt(title = item.title, year = item.year, modifier = Modifier.fillMaxSize()) },
            error = { FallbackPosterArt(title = item.title, year = item.year, modifier = Modifier.fillMaxSize()) }
        )
    } else {
        FallbackPosterArt(title = item.title, year = item.year, modifier = modifier)
    }
}

@Composable
fun FallbackPosterArt(
    title: String,
    year: Int?,
    modifier: Modifier = Modifier
) {
    // 3.1/3.2 缺图兜底：深灰玻璃底 + 片名文字居中，不出现破图图标或空白。
    // 玻璃质感 = 半透明深灰底 + 1px 白 20% 描边（随调用方的 clip 圆角裁切）。
    Box(
        modifier = modifier
            .background(Color(0xD9262933))
            .border(1.dp, Color.White.copy(alpha = 0.20f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(12.dp)
        ) {
            Text(
                text = title,
                color = Color.White.copy(alpha = 0.9f),
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (year != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = year.toString(),
                    color = Color.White.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun PosterCard(
    item: MediaItem,
    store: AppStore,
    progress: WatchProgress?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // TV 焦点反馈：聚焦时放大 + 金色描边（手机端无 D-pad，聚焦态不影响触摸交互）
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else if (focused) 1.06f else 1f,
        label = "cardScale"
    )

    // 初始焦点：在卡片自身挂载后请求焦点（避免 FocusRequester 未初始化时提前 requestFocus 崩溃）
    if (focusRequester != null) {
        LaunchedEffect(focusRequester) {
            focusRequester.requestFocus()
        }
    }

    Column(
        modifier = modifier
            .scale(scale)
            .let { m ->
                if (focusRequester != null) {
                    m.focusRequester(focusRequester).focusable(interactionSource = interaction)
                } else {
                    m
                }
            }
            .then(
                if (focused) {
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .border(2.dp, ObsidianColors.Accent, RoundedCornerShape(14.dp))
                } else {
                    Modifier
                }
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianColors.Card)
                .border(1.dp, ObsidianColors.Border.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
        ) {
            PosterArtwork(
                item = item,
                store = store,
                modifier = Modifier.fillMaxSize()
            )

            // Subtle bottom vignette for badge legibility
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC06070A)))
                    )
            )

            // Top-left quality badge (4K / 2K / HDR)
            val qLabel = when {
                item.has4K && item.hasHdr -> "4K HDR"
                item.has4K -> "4K"
                item.bestQuality.resolution.isNotBlank() -> item.bestQuality.resolution
                else -> ""
            }
            if (qLabel.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        // 3.8：4K/HDR 徽章琥珀改白系（苹果风白徽章）
                        .background(Color.White.copy(alpha = 0.92f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = qLabel,
                        color = Color(0xFF12151C),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            // Top-right Douban rating
            if (item.rating > 0.1) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xC2090B10))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = ObsidianColors.StarAmber,
                        modifier = Modifier.size(11.dp)
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = String.format("%.1f", item.rating),
                        color = ObsidianColors.StarAmber,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Bottom-left TV episode count
            if (item.isTv && item.files.size > 1) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 7.dp, vertical = 7.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xB8090B10))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "全 ${item.files.size} 集",
                        color = ObsidianColors.TextPrimary,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            // Bottom watch progress bar
            if (progress != null && progress.fraction > 0.02f && !progress.isCompleted) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color(0x66FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress.fraction)
                            .background(Color.White)
                    )
                }
            }
        }

        Spacer(Modifier.height(7.dp))
        Text(
            text = item.title,
            color = ObsidianColors.TextPrimary,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val sub = buildList {
            if (item.year != null) add(item.year.toString())
            item.meta?.genres?.firstOrNull()?.let { add(it) }
            if (item.isTv && item.meta?.genres.isNullOrEmpty()) add("剧集")
        }.joinToString(" · ")
        if (sub.isNotBlank()) {
            Text(
                text = sub,
                color = ObsidianColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ContinueWatchingCard(
    item: MediaItem,
    progress: WatchProgress,
    store: AppStore,
    onPlay: () -> Unit,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Surface(
        onClick = onPlay,
        interactionSource = interaction,
        shape = RoundedCornerShape(14.dp),
        color = ObsidianColors.SurfaceElevated,
        border = BorderStroke(
            if (focused) 2.dp else 1.dp,
            if (focused) ObsidianColors.Accent else ObsidianColors.Border
        ),
        modifier = modifier.focusProperties { canFocus = false }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(98.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .fillMaxHeight()
            ) {
                PosterArtwork(
                    item = item,
                    store = store,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x40000000)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(ObsidianColors.Accent.copy(alpha = 0.92f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "继续播放",
                            tint = ObsidianColors.OnAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.title,
                        color = ObsidianColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onOpenDetail,
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = "详情",
                            tint = ObsidianColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                val epPrefix = if (progress.episodeLabel.isNotBlank()) "${progress.episodeLabel} · " else ""
                val timeText = if (progress.durationMs > 0L) {
                    val remain = (progress.durationMs - progress.positionMs).coerceAtLeast(0L)
                    "${epPrefix}已看 ${formatDurationMs(progress.positionMs)} · 剩 ${formatDurationMs(remain)}"
                } else {
                    "${epPrefix}已看 ${formatDurationMs(progress.positionMs)}"
                }
                Text(
                    text = timeText,
                    color = ObsidianColors.TextSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(ObsidianColors.Border)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress.fraction.coerceIn(0.03f, 1f))
                            .clip(CircleShape)
                            .background(ObsidianColors.Accent)
                    )
                }
            }
        }
    }
}

@Composable
fun HeroCarousel(
    items: List<MediaItem>,
    store: AppStore,
    adaptive: AdaptiveLayout,
    onPlay: (MediaItem) -> Unit,
    onDetail: (MediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val pagerState = rememberPagerState(pageCount = { items.size })

    LaunchedEffect(items.size) {
        if (items.size > 1) {
            while (true) {
                delay(6500L)
                if (!pagerState.isScrollInProgress) {
                    val next = (pagerState.currentPage + 1) % items.size
                    pagerState.animateScrollToPage(next)
                }
            }
        }
    }

    val bannerHeight: Dp = when (adaptive.sizeClass) {
        ScreenSizeClass.COMPACT -> 290.dp
        ScreenSizeClass.MEDIUM -> 330.dp
        ScreenSizeClass.EXPANDED -> 370.dp
    }

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(bannerHeight)
                .clip(RoundedCornerShape(18.dp))
                .background(ObsidianColors.SurfaceElevated)
                .border(1.dp, ObsidianColors.Border, RoundedCornerShape(18.dp))
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val item = items[page]
                HeroSlide(
                    item = item,
                    store = store,
                    isWide = adaptive.sizeClass != ScreenSizeClass.COMPACT,
                    onPlay = { onPlay(item) },
                    onDetail = { onDetail(item) }
                )
            }

            if (items.size > 1) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    repeat(items.size) { idx ->
                        val active = idx == pagerState.currentPage
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(if (active) 20.dp else 6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) ObsidianColors.Accent
                                    else Color.White.copy(alpha = 0.35f)
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroSlide(
    item: MediaItem,
    store: AppStore,
    isWide: Boolean,
    onPlay: () -> Unit,
    onDetail: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onDetail)
    ) {
        // Blurred ambient cinema backdrop
        PosterArtwork(
            item = item,
            store = store,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .blur(if (isWide) 24.dp else 14.dp)
        )

        // Rich obsidian cinema gradient scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xEC08090C),
                            Color(0xC208090C),
                            Color(0x7008090C)
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0x2208090C), Color(0xE808090C))
                    )
                )
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (isWide) 28.dp else 18.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            if (isWide) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                ) {
                    PosterArtwork(item = item, store = store, modifier = Modifier.fillMaxSize())
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Bottom
            ) {
                // Metadata badges row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.rating > 0.1) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(ObsidianColors.AccentDim)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Star,
                                contentDescription = null,
                                tint = ObsidianColors.StarAmber,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                String.format("%.1f", item.rating),
                                color = ObsidianColors.StarAmber,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (item.year != null) {
                        MetaPill(item.year.toString())
                    }
                    if (item.bestQuality.label.isNotBlank()) {
                        MetaPill(item.bestQuality.label)
                    }
                    if (item.isTv && item.files.size > 1) {
                        MetaPill("全 ${item.files.size} 集")
                    }
                }

                Spacer(Modifier.height(10.dp))

                Text(
                    text = item.title,
                    color = ObsidianColors.TextPrimary,
                    style = if (isWide) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                val genres = item.meta?.genres?.take(4)?.joinToString(" / ").orEmpty()
                if (genres.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = genres,
                        color = ObsidianColors.AccentBright.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val intro = item.meta?.intro.orEmpty()
                if (intro.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = intro,
                        color = ObsidianColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = if (isWide) 3 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(16.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onPlay,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ObsidianColors.Accent,
                            contentColor = ObsidianColors.OnAccent
                        ),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("立即播放", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onDetail,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = ObsidianColors.TextPrimary,
                            containerColor = Color(0x44000000)
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text("影片详情")
                    }
                }
            }

            if (!isWide) {
                Box(
                    modifier = Modifier
                        .width(104.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                ) {
                    PosterArtwork(item = item, store = store, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
fun MetaPill(text: String, accent: Boolean = false) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (accent) ObsidianColors.AccentDim else Color(0x88161A24))
            .border(
                1.dp,
                if (accent) ObsidianColors.Accent.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.12f),
                RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            color = if (accent) ObsidianColors.AccentBright else ObsidianColors.TextSecondary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

/**
 * H25 同步 / 更新任务小胶囊（右上角，位置沿用 H23/H24，宽度再收一档）：
 * 「扫描资源 → 匹配海报 / 更新海报」仍是同一个连续流程、同一个小胶囊。
 * 1) 融进背景：半透明深色玻璃（上约 58% → 下约 49%），白 18% 细描边（与顶部导航胶囊同款），
 *    背后亮海报的颜色/明暗能微微透进来，像浮在画面上，不再是实心黑板。
 * 2) 弱化存在感：只剩单行「阶段名 + 真实计数」+ 2.5dp 细进度条；当前文件名不再占第二行。
 * 3) 出现方式：从右上角轻轻滑入 + 淡入；完成 / 取消 / 失败淡出；扫描 → 解析并入同一 key，
 *    只有进入匹配海报才做一次柔和淡入淡出，衔接不闪烁；退出时沿用最后一次运行态快照，不跳字。
 * 全部数值来自真实 ScanProgressState，不伪造百分比；完成 / 失败 / 取消由统一的深色玻璃 toast 提示。
 */
private data class ScanStage(val key: String, val title: String, val count: String?)

@Composable
fun ScanProgressCard(
    state: ScanProgressState,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    // H25：出现从右上角轻轻滑入 + 淡入；完成 / 取消 / 失败时淡出，不硬跳
    AnimatedVisibility(
        visible = state.running,
        enter = fadeIn(tween(280)) +
            slideInHorizontally(
                animationSpec = tween(320, easing = FastOutSlowInEasing),
                initialOffsetX = { it / 3 }
            ) +
            slideInVertically(
                animationSpec = tween(320, easing = FastOutSlowInEasing),
                initialOffsetY = { -it / 2 }
            ),
        exit = fadeOut(tween(220)),
        modifier = modifier
    ) {
        // 退出动画期间 state 已变为 done/cancelled：沿用最后一次运行态快照，避免淡出时标题跳回「扫描资源」
        val lastRunning = remember { mutableStateOf(state) }
        val s = if (state.running) state.also { lastRunning.value = it } else lastRunning.value
        val isPosters = s.task == "posters"
        val isMetadata = s.phase == "metadata"
        val frac: Float? = s.progressFraction
        val animated by animateFloatAsState(
            targetValue = (frac ?: 0f).coerceIn(0f, 1f),
            animationSpec = tween(durationMillis = 360),
            label = "scanProgressFill"
        )
        val stage = when {
            isPosters -> ScanStage(
                key = "posters",
                title = "更新海报",
                count = if (isMetadata && s.metadataTotal > 0) "${s.metadataDone}/${s.metadataTotal}" else null
            )
            isMetadata -> ScanStage(
                key = "metadata",
                title = "匹配海报",
                count = if (s.metadataTotal > 0) "${s.metadataDone}/${s.metadataTotal}" else null
            )
            // 解析阶段与扫描阶段共用同一 key：扫描 → 解析不触发转场，只有进入匹配海报才柔和切换
            else -> ScanStage(
                key = "scanning",
                title = "扫描资源",
                count = when {
                    s.filesFound > 0 -> "已发现 ${s.filesFound} 个视频"
                    s.phase == "parsing" -> "智能归类"
                    else -> null
                }
            )
        }
        val textShadow = Shadow(
            color = Color.Black.copy(alpha = 0.45f),
            offset = Offset(0f, 1f),
            blurRadius = 5f
        )
        val shape = RoundedCornerShape(13.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    8.dp,
                    shape,
                    ambientColor = Color.Black.copy(alpha = 0.30f),
                    spotColor = Color.Black.copy(alpha = 0.30f)
                )
                .clip(shape)
                // 半透明深色玻璃：只压到半透明，亮海报的颜色与明暗能透一点进来（不是实心黑板）
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0x94191C22), Color(0x7D101216))
                    )
                )
                // 与顶部导航胶囊同款细描边：1dp 白 18%
                .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 9.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 单行：阶段名 + 真实计数（计数原地刷新，阶段切换才淡入淡出）
                    AnimatedContent(
                        targetState = stage,
                        contentKey = { it.key },
                        transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(160)) },
                        label = "scanStage",
                        modifier = Modifier.weight(1f)
                    ) { st ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = st.title,
                                style = TextStyle(
                                    color = Color(0xFFF6F7F9),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp,
                                    letterSpacing = 0.2.sp,
                                    shadow = textShadow
                                ),
                                maxLines = 1,
                                softWrap = false
                            )
                            if (st.count != null) {
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = st.count,
                                    style = TextStyle(
                                        color = Color.White.copy(alpha = 0.68f),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        letterSpacing = 0.1.sp,
                                        fontFeatureSettings = "tnum",
                                        shadow = textShadow
                                    ),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    ScanCancelPill(onCancel)
                }
                Spacer(Modifier.height(7.dp))
                // 2.5dp 细进度条：深色轨道 + 白色进度（不定量阶段单段滑块，不伪造百分比）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(1.25.dp))
                        .background(Color.White.copy(alpha = 0.16f))
                ) {
                    if (frac != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(animated)
                                .clip(RoundedCornerShape(1.25.dp))
                                .background(Color.White.copy(alpha = 0.94f))
                        )
                    } else {
                        // 不定量阶段：单段白色滑块匀速滑过（自绘，避免默认指示条出现双段断口）
                        val transition = rememberInfiniteTransition(label = "scanIndeterminate")
                        val slide by transition.animateFloat(
                            initialValue = 0f,
                            targetValue = 1f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 1300, easing = LinearEasing),
                                repeatMode = RepeatMode.Restart
                            ),
                            label = "scanIndeterminateSlide"
                        )
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val segWidth = maxWidth * 0.26f
                            val travel = maxWidth - segWidth
                            Box(
                                modifier = Modifier
                                    .offset(x = travel * slide)
                                    .width(segWidth)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(1.25.dp))
                                    .background(Color.White.copy(alpha = 0.94f))
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 进度胶囊右上角「取消」小胶囊：细描边低调底；聚焦纯白底深色字（一眼可辨，保持可聚焦） */
@Composable
private fun ScanCancelPill(onCancel: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.06f))
            .border(
                1.dp,
                if (focused) Color.White else Color.White.copy(alpha = 0.16f),
                RoundedCornerShape(50)
            )
            .focusable(interactionSource = interaction)
            .onKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionCenter) {
                    onCancel()
                    true
                } else false
            }
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            text = "取消",
            color = if (focused) ObsidianColors.OnAccent else Color.White.copy(alpha = 0.76f),
            fontWeight = FontWeight.Medium,
            fontSize = 9.5.sp
        )
    }
}

/**
 * 胶囊操作按钮（H22 统一：设置页 / 未登录面板 / 空库入口 / 资源库页状态页共用）：
 * - 主按钮：未聚焦 = 白 14% 底 + 白字 + 白 28% 描边；聚焦 = 纯白底 + 深色字（一眼可辨）
 * - 次按钮：未聚焦 = 透明底 + 白 22% 描边 + 白 86% 字；聚焦 = 纯白底 + 深色字
 * - 危险按钮：未聚焦 = 淡红描边 + 淡红字；聚焦仍为纯白底 + 深色字
 * - 禁用：灰底灰字，不进入焦点链
 */
@Composable
fun AppPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    focusRequester: FocusRequester? = null,
    enabled: Boolean = true,
    danger: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val dangerColor = Color(0xFFC97A7A)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(
                when {
                    !enabled -> ObsidianColors.Card
                    focused -> Color.White
                    primary -> Color.White.copy(alpha = 0.14f)
                    else -> Color.Transparent
                }
            )
            .border(
                if (focused && enabled) 2.dp else 1.dp,
                when {
                    !enabled -> ObsidianColors.Border
                    focused -> Color.White
                    danger -> Color(0x66B85C5C)
                    primary -> Color.White.copy(alpha = 0.28f)
                    else -> Color.White.copy(alpha = 0.22f)
                },
                RoundedCornerShape(50)
            )
            .then(
                if (enabled) {
                    Modifier
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                        .focusable(interactionSource = interaction)
                        .onKeyEvent { ev ->
                            // 只处理 KeyDown：KeyUp 不动作，避免切页在途按键产生幻点击
                            if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                            when (ev.key) {
                                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                    onClick()
                                    true
                                }
                                else -> false
                            }
                        }
                        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                } else Modifier
            )
            .padding(horizontal = 22.dp, vertical = 10.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    !enabled -> ObsidianColors.TextMuted
                    focused -> ObsidianColors.OnAccent
                    danger -> dangerColor
                    else -> Color.White
                },
                modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            color = when {
                !enabled -> ObsidianColors.TextMuted
                focused -> ObsidianColors.OnAccent
                danger -> dangerColor
                primary -> Color.White
                else -> Color.White.copy(alpha = 0.86f)
            },
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

/**
 * v73 tvOS 统一风格未登录 / 空库状态卡片：
 * - 深色半透明玻璃面 + 极细白边 + 克制中性灰白文字（去除旧灰蓝大卡与居中大图标块）；
 * - 焦点为纯白胶囊 + 深色文字，未登录态默认落焦「去登录」，遥控器方向键 / OK / Enter 均可达。
 */
@Composable
fun EmptyLibraryPrompt(
    loggedIn: Boolean,
    onLoginClick: () -> Unit,
    onChooseFolders: () -> Unit,
    onScanAll: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null
) {
    val internalFocus = remember { FocusRequester() }
    val primaryFocus = focusRequester ?: internalFocus

    // 默认焦点落在主操作按钮（「去登录」/「前往资源库」），遥控器进入即高亮可达
    LaunchedEffect(loggedIn) {
        repeat(8) {
            kotlinx.coroutines.delay(if (it == 0) 90L else 80L)
            if (runCatching { primaryFocus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    val panelShape = RoundedCornerShape(24.dp)
    val glassBg = Color(0xCC1C1C1E)
    val hairline = Color.White.copy(alpha = 0.10f)
    val textPrimary = Color(0xFFF2F2F7)
    val textSecondary = Color(0xFF9A9AA1)

    Box(
        modifier = modifier
            .widthIn(max = 580.dp)
            .fillMaxWidth()
            .clip(panelShape)
            .background(glassBg)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.06f),
                        Color.Transparent
                    )
                )
            )
            .border(1.dp, hairline, panelShape)
            .padding(horizontal = 32.dp, vertical = 28.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                ) {
                    Icon(
                        imageVector = if (loggedIn) Icons.Rounded.FolderOpen else Icons.Rounded.CloudDone,
                        contentDescription = null,
                        tint = textPrimary.copy(alpha = 0.90f),
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (loggedIn) "还没有同步影视库" else "资源库未登录",
                        color = textPrimary,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (loggedIn) {
                            "前往资源库选择网盘或局域网文件夹，自动整理高清海报、评分与字幕。"
                        } else {
                            "登录夸克网盘或 115 网盘后，即可浏览目录、勾选影视文件夹并同步片库。"
                        },
                        color = textSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.08f))
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (!loggedIn) {
                    AppPillButton(
                        label = "去登录",
                        onClick = onLoginClick,
                        primary = true,
                        focusRequester = primaryFocus
                    )
                } else {
                    AppPillButton(
                        label = "前往资源库",
                        onClick = onChooseFolders,
                        primary = true,
                        focusRequester = primaryFocus
                    )
                    AppPillButton(
                        label = "同步全部资源",
                        onClick = onScanAll,
                        primary = false
                    )
                }
            }
        }
    }
}

@Composable
fun QrCodeImage(content: String, sizeDp: Dp = 210.dp) {
    val bitmap = remember(content) { generateQrBitmap(content, 512) }
    if (bitmap != null) {
        Box(
            modifier = Modifier
                .size(sizeDp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "夸克扫码登录二维码",
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

private fun generateQrBitmap(text: String, sizePx: Int): Bitmap? = runCatching {
    val hints = mapOf(
        EncodeHintType.MARGIN to 1,
        EncodeHintType.CHARACTER_SET to "UTF-8"
    )
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
    for (x in 0 until sizePx) {
        for (y in 0 until sizePx) {
            bmp.setPixel(x, y, if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE)
        }
    }
    bmp
}.getOrNull()
