package com.quarkbox.app.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.quarkbox.app.QuarkBoxApp
import com.quarkbox.app.data.EmbyAudioStreamInfo
import com.quarkbox.app.data.EmbyChapterInfo
import com.quarkbox.app.data.EmbyMediaDetail
import com.quarkbox.app.data.EmbyMediaSourceInfo
import com.quarkbox.app.data.EmbySubtitleStreamInfo
import com.quarkbox.app.data.EmbyVideoStreamInfo
import com.quarkbox.app.data.LOCAL_LIBRARY_SOURCE_ID
import com.quarkbox.app.data.MediaFile
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.MediaMeta
import com.quarkbox.app.data.MediaQuality
import com.quarkbox.app.data.MetadataService
import com.quarkbox.app.data.Source
import com.quarkbox.app.data.SourceType
import com.quarkbox.app.data.SubtitleTrack
import com.quarkbox.app.data.WatchProgress
import com.quarkbox.app.ui.components.HeroFocusArrows
import com.quarkbox.app.ui.components.HeroPaginationDots
import com.quarkbox.app.ui.components.SourceCapsule
import com.quarkbox.app.ui.components.SourceSwitcherMenuOverlay
import com.quarkbox.app.ui.library.LibraryTheme
import com.quarkbox.app.ui.theme.ObsidianColors
import com.quarkbox.app.ui.theme.QuarkBoxTheme
import com.quarkbox.app.ui.theme.computeAdaptiveLayout
import java.io.File
import java.io.FileOutputStream

/**
 * 仅 BuildConfig.DEBUG 使用的 v75 验收展示页：
 * 不含任何账号凭据或敏感数据，用于 API 30 模拟器验证详情页、登录弹窗、来源切换菜单的真实组件渲染。
 */
internal fun ensureColorfulBackdropPng(context: Context): String {
    val outFile = File(context.cacheDir, "v75_colorful_backdrop.png")
    if (outFile.exists() && outFile.length() > 50_000L) return outFile.absolutePath

    val w = 1280
    val h = 720
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)

    // 鲜明多彩电影剧照风格背景（暖金/洋红/青蓝霓虹 + 高对比细节纹理，专门检验模糊与白字可读性）
    p.shader = LinearGradient(
        0f, 0f, w.toFloat(), h.toFloat(),
        intArrayOf(0xFF1A0B2E.toInt(), 0xFF7B1E7A.toInt(), 0xFFD93B6B.toInt(), 0xFFFF8C42.toInt(), 0xFF00A8E8.toInt()),
        floatArrayOf(0f, 0.25f, 0.52f, 0.76f, 1f),
        Shader.TileMode.CLAMP
    )
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)

    // 亮色光斑 / 霓虹焦外圆点（高饱和度、多处高亮细节）
    val orbs = listOf(
        Triple(240f, 180f, 220f) to 0xCCFF3D9A.toInt(),
        Triple(680f, 220f, 260f) to 0xCCFFD166.toInt(),
        Triple(1040f, 190f, 240f) to 0xCC06D6A0.toInt(),
        Triple(420f, 480f, 240f) to 0xCC3A86FF.toInt(),
        Triple(920f, 520f, 260f) to 0xCCFF006E.toInt(),
        Triple(180f, 560f, 180f) to 0xCCFFBE0B.toInt()
    )
    orbs.forEach { (geom, color) ->
        p.shader = RadialGradient(
            geom.first, geom.second, geom.third,
            intArrayOf(color, color and 0x00FFFFFF),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(geom.first, geom.second, geom.third, p)
    }
    p.shader = null

    // 锐利的高对比几何光束与细线条（清晰态一目了然，模糊态完全柔化）
    p.style = Paint.Style.STROKE
    p.strokeWidth = 3.5f
    for (i in -6..18) {
        val x = i * 96f
        p.color = if (i % 2 == 0) 0x88FFFFFF.toInt() else 0x88FFE66D.toInt()
        c.drawLine(x, 0f, x + 360f, h.toFloat(), p)
    }
    p.strokeWidth = 2.5f
    for (y in 60 until h step 64) {
        p.color = 0x55FFFFFF
        c.drawLine(0f, y.toFloat(), w.toFloat(), y.toFloat(), p)
    }

    // 锐利光点与菱形星芒
    p.style = Paint.Style.FILL
    val stars = listOf(
        180f to 140f, 360f to 280f, 540f to 120f, 760f to 310f, 980f to 160f,
        1140f to 290f, 280f to 460f, 620f to 420f, 880f to 470f, 1080f to 540f
    )
    stars.forEachIndexed { idx, (sx, sy) ->
        p.color = if (idx % 2 == 0) 0xEEFFFFFF.toInt() else 0xEEFFE066.toInt()
        c.drawCircle(sx, sy, 10f + (idx % 3) * 5f, p)
        p.color = 0xAA00F5D4.toInt()
        c.drawRect(sx - 28f, sy - 2f, sx + 28f, sy + 2f, p)
        c.drawRect(sx - 2f, sy - 28f, sx + 2f, sy + 28f, p)
    }

    FileOutputStream(outFile).use { fos ->
        bmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
    }
    bmp.recycle()
    return outFile.absolutePath
}

private fun buildSampleCast(): List<MetadataService.CastMember> = listOf(
    MetadataService.CastMember(name = "提莫西·查拉梅", character = "保罗·厄崔迪", avatarLocal = "", avatarUrl = ""),
    MetadataService.CastMember(name = "赞达亚", character = "契妮", avatarLocal = "", avatarUrl = ""),
    MetadataService.CastMember(name = "丽贝卡·弗格森", character = "杰西卡夫人", avatarLocal = "", avatarUrl = ""),
    MetadataService.CastMember(name = "哈维尔·巴登", character = "斯蒂尔格", avatarLocal = "", avatarUrl = ""),
    MetadataService.CastMember(name = "乔什·布洛林", character = "哥尼·哈莱克", avatarLocal = "", avatarUrl = ""),
    MetadataService.CastMember(name = "奥斯汀·巴特勒", character = "菲德-罗萨", avatarLocal = "", avatarUrl = "")
)

private fun buildSampleEmbyDetail(): EmbyMediaDetail = EmbyMediaDetail(
    mediaSources = listOf(
        EmbyMediaSourceInfo(
            id = "ms-4k-dv",
            name = "4K Dolby Vision Remux",
            container = "MKV",
            size = 58_420_000_000L,
            bitrate = 48_600_000L,
            supportsDirectPlay = true,
            supportsDirectStream = true,
            supportsTranscoding = true,
            videoStreams = listOf(
                EmbyVideoStreamInfo(
                    codec = "HEVC",
                    profile = "Main 10",
                    width = 3840,
                    height = 2160,
                    frameRate = 23.976,
                    bitDepth = 10,
                    hdrType = "Dolby Vision · HDR10",
                    bitrate = 42_100_000L
                )
            ),
            audioStreams = listOf(
                EmbyAudioStreamInfo(
                    codec = "truehd",
                    profile = "Dolby TrueHD + Dolby Atmos",
                    channelLayout = "7.1",
                    channels = 8,
                    sampleRate = 48000,
                    language = "eng",
                    displayLanguage = "English",
                    isDefault = true
                ),
                EmbyAudioStreamInfo(
                    codec = "eac3",
                    profile = "Dolby Digital Plus",
                    channelLayout = "5.1",
                    channels = 6,
                    sampleRate = 48000,
                    language = "zh",
                    displayLanguage = "Chinese",
                    isDefault = false
                ),
                EmbyAudioStreamInfo(
                    codec = "dts",
                    profile = "DTS-HD MA",
                    channelLayout = "5.1",
                    channels = 6,
                    sampleRate = 48000,
                    language = "eng",
                    displayLanguage = "English",
                    isDefault = false
                )
            ),
            subtitleStreams = listOf(
                EmbySubtitleStreamInfo(language = "zh-Hans", displayLanguage = "简体中文", format = "ASS", isExternal = false, isDefault = true),
                EmbySubtitleStreamInfo(language = "zh-Hant", displayLanguage = "繁体中文", format = "SRT", isExternal = true),
                EmbySubtitleStreamInfo(language = "eng", displayLanguage = "English", format = "PGS", isExternal = false),
                EmbySubtitleStreamInfo(language = "jpn", displayLanguage = "日本語", format = "SRT", isExternal = false)
            )
        ),
        EmbyMediaSourceInfo(
            id = "ms-1080p",
            name = "1080P SDR",
            container = "MP4",
            size = 9_650_000_000L,
            bitrate = 8_200_000L,
            supportsDirectPlay = true,
            supportsDirectStream = true,
            supportsTranscoding = false,
            videoStreams = listOf(
                EmbyVideoStreamInfo(
                    codec = "H.264",
                    profile = "High",
                    width = 1920,
                    height = 1080,
                    frameRate = 23.976,
                    bitDepth = 8,
                    hdrType = "SDR",
                    bitrate = 7_600_000L
                )
            ),
            audioStreams = listOf(
                EmbyAudioStreamInfo(codec = "aac", channelLayout = "5.1", channels = 6, sampleRate = 48000, language = "eng", isDefault = true)
            )
        )
    ),
    chapters = listOf(
        EmbyChapterInfo(name = "序幕 · 沙海暗影", startPositionMs = 0L),
        EmbyChapterInfo(name = "弗雷曼伏击", startPositionMs = 920_000L),
        EmbyChapterInfo(name = "骑行沙虫", startPositionMs = 2_460_000L),
        EmbyChapterInfo(name = "生命之水", startPositionMs = 4_810_000L),
        EmbyChapterInfo(name = "南方议会", startPositionMs = 6_900_000L),
        EmbyChapterInfo(name = "帝国决战", startPositionMs = 8_520_000L)
    ),
    studios = listOf("Legendary Pictures", "Warner Bros. Pictures"),
    tags = listOf("科幻史诗", "杜比视界", "IMAX", "太空歌剧", "沙漠"),
    premiereDate = "2024-03-01"
)

@Composable
fun V75DetailShowcase(isEmby: Boolean) {
    val context = LocalContext.current
    val app = QuarkBoxApp.instance
    val backdropPath = remember(context) { ensureColorfulBackdropPng(context) }
    val sampleCast = remember { buildSampleCast() }
    val sampleItem = remember(isEmby, backdropPath) {
        val fid = if (isEmby) "emby-demo-fid-1" else "local-demo-fid-1"
        MediaItem(
            id = if (isEmby) "v75_emby_demo" else "v75_local_demo",
            key = if (isEmby) "v75_emby_demo" else "v75_local_demo",
            title = if (isEmby) "沙丘2 · 霓虹星海" else "沙丘2 · 本地片库",
            kind = "movie",
            category = "movie",
            year = 2024,
            provider = if (isEmby) "emby:showcase-1" else "quark",
            sourceRootName = if (isEmby) "" else "夸克影视 / 4K 蓝光原盘",
            defaultFid = fid,
            files = listOf(
                MediaFile(
                    fid = fid,
                    name = "Dune.Part.Two.2024.2160p.UHD.BluRay.DV.HEVC.TrueHD.7.1.mkv",
                    ext = "mkv",
                    size = 58_420_000_000L,
                    quality = MediaQuality(
                        resolution = "4K",
                        source = "BluRay",
                        hdr = true,
                        codec = "HEVC",
                        label = "4K 杜比视界"
                    ),
                    provider = if (isEmby) "emby:showcase-1" else "quark"
                )
            ),
            subtitles = if (isEmby) emptyList() else listOf(
                SubtitleTrack(
                    fid = "sub-chs",
                    name = "Dune.Part.Two.2024.简体中英特效.ass",
                    ext = "ass",
                    isDefault = true
                ),
                SubtitleTrack(
                    fid = "sub-cht",
                    name = "Dune.Part.Two.2024.繁體中文.srt",
                    ext = "srt",
                    isDefault = false
                ),
                SubtitleTrack(
                    fid = "sub-eng",
                    name = "Dune.Part.Two.2024.English.SDH.srt",
                    ext = "srt",
                    isDefault = false
                )
            ),
            meta = MediaMeta(
                rating = 8.6,
                intro = "保罗·厄崔迪与契妮及弗雷曼人携手踏上复仇之路，在命运与权力的抉择中守护宇宙与所爱之人。本剧照采用高饱和度多色光斑纹理，专门检验模糊背景与毛玻璃资料卡片的可读性。",
                genres = listOf("科幻", "冒险", "动作"),
                durations = listOf("166 分钟"),
                imdbRating = "8.5",
                rottenTomatoes = "92%",
                metacritic = "79",
                backdropLocal = backdropPath
            ),
            embyDetail = if (isEmby) buildSampleEmbyDetail() else null
        )
    }
    val sampleProgress = remember(sampleItem.id) {
        WatchProgress(
            itemId = sampleItem.id,
            fid = sampleItem.defaultFid,
            positionMs = 4_200_000L, // 70 min watched -> ~42%
            durationMs = 9_960_000L  // 166 min total -> 96 min left
        )
    }

    QuarkBoxTheme {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val adaptive = computeAdaptiveLayout(maxWidth, maxHeight)
            MediaDetailScreen(
                item = sampleItem,
                progress = sampleProgress,
                store = app.store,
                metadataService = app.metadataService,
                adaptive = adaptive,
                onBack = {},
                onPlay = { _, _ -> },
                onItemUpdated = {},
                onOpenItem = {},
                preloadedCast = sampleCast
            )
        }
    }
}

@Composable
fun V75LoginDialogShowcase() {
    val app = QuarkBoxApp.instance
    QuarkBoxTheme {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF151822), Color(0xFF0A0B0E))
                    )
                )
        ) {
            val adaptive = computeAdaptiveLayout(maxWidth, maxHeight)
            QuarkLoginDialog(
                quarkClient = app.quarkClient,
                netdisk115Client = app.netdisk115Client,
                initialProvider = "quark",
                adaptive = adaptive,
                onDismiss = {},
                onLoginSuccess = {}
            )
        }
    }
}

@Composable
fun V75SourceMenuShowcase(longNames: Boolean) {
    val sources = remember(longNames) {
        if (longNames) {
            listOf(
                Source(
                    id = "emby:long-1",
                    type = SourceType.EMBY,
                    name = "客厅 4K HDR 蓝光原盘影院超长名称媒体服务器 Emby Server 01",
                    serverId = "long-1"
                ),
                Source(id = LOCAL_LIBRARY_SOURCE_ID, type = SourceType.LOCAL_QUARK, name = "自建片库"),
                Source(id = "emby:short-2", type = SourceType.EMBY, name = "书房 Emby", serverId = "short-2")
            )
        } else {
            listOf(
                Source(id = LOCAL_LIBRARY_SOURCE_ID, type = SourceType.LOCAL_QUARK, name = "自建片库"),
                Source(id = "emby:short-1", type = SourceType.EMBY, name = "Emby", serverId = "short-1")
            )
        }
    }
    var activeId by remember(longNames) { mutableStateOf(sources.first().id) }
    val activeSource = sources.firstOrNull { it.id == activeId } ?: sources.first()
    val capsuleReq = remember { FocusRequester() }

    QuarkBoxTheme {
        LibraryTheme {
            val metrics = LibraryTheme.metrics
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF1A2233), Color(0xFF0C0E14), Color(0xFF06070A))
                        )
                    )
                    .statusBarsPadding()
            ) {
                SourceCapsule(
                    activeSource = activeSource,
                    focusRequester = capsuleReq,
                    enabled = true,
                    menuOpen = true,
                    onOpenMenu = {},
                    onFocusNav = {},
                    onFocusHero = {},
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = metrics.safeMarginH, top = 16.dp)
                )

                Box(modifier = Modifier.fillMaxSize().zIndex(30f)) {
                    SourceSwitcherMenuOverlay(
                        visible = true,
                        sources = sources,
                        activeSourceId = activeId,
                        anchorStartPadding = metrics.safeMarginH,
                        anchorTopPadding = 58.dp,
                        onSelectSource = { activeId = it.id },
                        onManageSources = {},
                        onDismiss = {}
                    )
                }
            }
        }
    }
}

/**
 * 仅 BuildConfig.DEBUG 使用的 v76 首页 Hero 箭头验收页：
 * 在亮色剧照背景下分别验证 Hero 未聚焦与聚焦时的左右箭头渲染（无圆底/无背景块，纯白箭头 + 轻微阴影）。
 */
@Composable
fun V76HeroArrowsShowcase(heroFocused: Boolean) {
    val context = LocalContext.current
    val backdropPath = remember(context) { ensureColorfulBackdropPng(context) }
    var pageIdx by remember { mutableStateOf(2) }
    QuarkBoxTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            coil.compose.AsyncImage(
                model = File(backdropPath),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // 叠加一片亮色柔光区域专门验证浅色海报上的箭头阴影可读性
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to Color.White.copy(alpha = 0.28f),
                            0.25f to Color.Transparent,
                            0.75f to Color.Transparent,
                            1f to Color.White.copy(alpha = 0.28f)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.20f),
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.85f)
                        )
                    )
            )
            androidx.compose.foundation.layout.Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 48.dp, bottom = 36.dp)
            ) {
                androidx.compose.material3.Text(
                    text = "沙丘2 · 霓虹星海",
                    color = Color.White,
                    fontSize = androidx.compose.ui.unit.TextUnit(36f, androidx.compose.ui.unit.TextUnitType.Sp),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
                androidx.compose.foundation.layout.Spacer(
                    modifier = Modifier.padding(top = 6.dp)
                )
                androidx.compose.material3.Text(
                    text = if (heroFocused) "2024 · 科幻 · 4K · HDR（Hero 聚焦态）" else "2024 · 科幻 · 4K · HDR（Hero 未聚焦态）",
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp)
                )
            }
            HeroPaginationDots(
                pageIndex = pageIdx,
                pageCount = 6,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 48.dp, bottom = 32.dp)
            )
            HeroFocusArrows(
                visible = heroFocused,
                onPrev = { pageIdx = (pageIdx + 5) % 6 },
                onNext = { pageIdx = (pageIdx + 1) % 6 },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** 生成用于亮色海报/背景验收的本地晴空雪景图（纯程序绘制，不含敏感数据）。 */
internal fun ensureBrightSnowPng(context: Context, filename: String = "v76_bright_snow.png", w: Int = 1280, h: Int = 720): String {
    val outFile = File(context.cacheDir, filename)
    if (outFile.exists() && outFile.length() > 25_000L) return outFile.absolutePath

    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = LinearGradient(
        0f, 0f, 0f, h.toFloat(),
        intArrayOf(0xFFEAF4FF.toInt(), 0xFFFFFFFF.toInt(), 0xFFD6E7F7.toInt(), 0xFF9CB7D2.toInt()),
        floatArrayOf(0f, 0.34f, 0.68f, 1f),
        Shader.TileMode.CLAMP
    )
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)

    p.shader = RadialGradient(
        w * 0.52f, h * 0.14f, w * 0.42f,
        intArrayOf(0xFFFFFFFF.toInt(), 0x00FFFFFF),
        floatArrayOf(0f, 1f),
        Shader.TileMode.CLAMP
    )
    c.drawCircle(w * 0.52f, h * 0.14f, w * 0.42f, p)
    p.shader = null

    // 明亮雪峰轮廓
    val path = android.graphics.Path().apply {
        moveTo(0f, h * 0.72f)
        lineTo(w * 0.24f, h * 0.44f)
        lineTo(w * 0.44f, h * 0.60f)
        lineTo(w * 0.66f, h * 0.34f)
        lineTo(w * 0.88f, h * 0.56f)
        lineTo(w.toFloat(), h * 0.46f)
        lineTo(w.toFloat(), h.toFloat())
        lineTo(0f, h.toFloat())
        close()
    }
    p.color = 0xFFEBF2F9.toInt()
    c.drawPath(path, p)

    FileOutputStream(outFile).use { fos ->
        bmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
    }
    bmp.recycle()
    return outFile.absolutePath
}

/**
 * 仅 BuildConfig.DEBUG 使用的 v76 补充验收页 1：
 * 方案 B 无框顶栏 + 去框来源入口（分别验证焦点在顶栏、焦点在内容区、亮色雪景背景）。
 */
@Composable
fun V76NavBarShowcase(focusZone: String, brightScene: Boolean) {
    val context = LocalContext.current
    val bgPath = remember(context, brightScene) {
        if (brightScene) ensureBrightSnowPng(context) else ensureColorfulBackdropPng(context)
    }
    val tabReqs = remember { com.quarkbox.app.AppTab.entries.map { FocusRequester() } }
    val navReq = remember { FocusRequester() }
    val capsuleReq = remember { FocusRequester() }
    val heroReq = remember { FocusRequester() }
    var isNavFocused by remember { mutableStateOf(focusZone == "nav") }
    val backdrop = com.kyant.backdrop.backdrops.rememberLayerBackdrop {
        drawRect(ObsidianColors.Bg)
        drawContent()
    }
    val activeSource = remember {
        Source(id = LOCAL_LIBRARY_SOURCE_ID, type = SourceType.LOCAL_QUARK, name = "自建片库")
    }

    LaunchedEffect(focusZone) {
        kotlinx.coroutines.delay(220L)
        if (focusZone == "nav") {
            runCatching { tabReqs[com.quarkbox.app.AppTab.LIBRARY.ordinal].requestFocus() }
        } else {
            runCatching { heroReq.requestFocus() }
        }
    }

    QuarkBoxTheme {
        Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            coil.compose.AsyncImage(
                model = File(bgPath),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // 保留首页同款顶部渐隐深色渐变遮罩
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x73071020),
                                Color(0x00071020),
                                Color(0x00071020),
                                Color(0xCC040812)
                            )
                        )
                    )
            )

            // 模拟首页 Hero 内容焦点锚点
            val heroInteraction = remember { MutableInteractionSource() }
            val heroFocused by heroInteraction.collectIsFocusedAsState()
            androidx.compose.foundation.layout.Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 48.dp, bottom = 38.dp)
            ) {
                androidx.compose.material3.Text(
                    text = if (brightScene) "阿尔卑斯白昼 · 亮色剧照" else "沙丘2 · 霓虹星海",
                    color = Color.White,
                    fontSize = androidx.compose.ui.unit.TextUnit(34f, androidx.compose.ui.unit.TextUnitType.Sp),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 6.dp))
                androidx.compose.material3.Text(
                    text = when {
                        brightScene -> "2025 · 剧情 · 4K HDR（亮背景顶栏可读性验收）"
                        focusZone == "content" -> "2024 · 科幻 · 4K HDR（焦点在内容区：顶栏退为柔白短条）"
                        else -> "2024 · 科幻 · 4K HDR（焦点在顶栏：纯白加粗 + 18×3.5dp 短白条）"
                    },
                    color = Color.White.copy(alpha = 0.86f),
                    fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp)
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 48.dp, bottom = 12.dp)
                    .focusRequester(heroReq)
                    .focusable(interactionSource = heroInteraction)
            )
            HeroFocusArrows(
                visible = heroFocused || focusZone == "content",
                onPrev = {},
                onNext = {},
                modifier = Modifier.fillMaxSize()
            )
            HeroPaginationDots(
                pageIndex = 1,
                pageCount = 5,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 48.dp, bottom = 34.dp)
            )

            com.quarkbox.app.TopNavigationBar(
                currentTab = com.quarkbox.app.AppTab.LIBRARY,
                onSelectTab = {},
                onNavDown = { true },
                navFocusRequester = navReq,
                tabFocusRequesters = tabReqs,
                isNavFocused = isNavFocused,
                onNavFocusChanged = { isNavFocused = it },
                backdrop = backdrop,
                alphaProvider = { 1f },
                navEnabled = true,
                showSourceCapsule = true,
                activeSource = activeSource,
                sourceCapsuleFocusRequester = capsuleReq,
                sourceMenuOpen = false,
                onOpenSourceMenu = {},
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}

/**
 * 仅 BuildConfig.DEBUG 使用的 v76 补充验收页 2：
 * 详情页多季选季菜单展开（验证整屏唯一纯白焦点在菜单内，播放键退为 18% 白透底并保留进度条）。
 */
@Composable
fun V76DetailSeasonMenuShowcase() {
    val context = LocalContext.current
    val app = QuarkBoxApp.instance
    val backdropPath = remember(context) { ensureColorfulBackdropPng(context) }
    val sampleCast = remember { buildSampleCast() }
    val sampleItem = remember(backdropPath) {
        MediaItem(
            id = "v76_tv_season_demo",
            key = "v76_tv_season_demo",
            title = "风骚律师",
            kind = "tv",
            category = "tv",
            year = 2015,
            provider = "quark",
            sourceRootName = "夸克影视 / 美剧",
            defaultFid = "s1e5",
            files = listOf(
                MediaFile(fid = "s1e1", name = "Better.Call.Saul.S01E01.2160p.mkv", ext = "mkv", size = 4_800_000_000L, season = 1, episode = 1, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR")),
                MediaFile(fid = "s1e5", name = "Better.Call.Saul.S01E05.2160p.mkv", ext = "mkv", size = 4_920_000_000L, season = 1, episode = 5, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR")),
                MediaFile(fid = "s2e1", name = "Better.Call.Saul.S02E01.2160p.mkv", ext = "mkv", size = 5_100_000_000L, season = 2, episode = 1, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR")),
                MediaFile(fid = "s3e1", name = "Better.Call.Saul.S03E01.2160p.mkv", ext = "mkv", size = 5_200_000_000L, season = 3, episode = 1, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR")),
                MediaFile(fid = "s4e1", name = "Better.Call.Saul.S04E01.2160p.mkv", ext = "mkv", size = 5_050_000_000L, season = 4, episode = 1, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR"))
            ),
            meta = MediaMeta(
                rating = 9.4,
                intro = "讲述小律师吉米·麦吉尔如何在道德与生存的夹缝中一步步蜕变为索尔·古德曼的故事。",
                genres = listOf("剧情", "犯罪"),
                durations = listOf("48 分钟"),
                imdbRating = "9.0",
                rottenTomatoes = "98%",
                metacritic = "86",
                backdropLocal = backdropPath
            )
        )
    }
    val sampleProgress = remember {
        WatchProgress(
            itemId = "v76_tv_season_demo",
            fid = "s1e5",
            episodeLabel = "S01E05",
            positionMs = 1_260_000L,
            durationMs = 2_880_000L
        )
    }
    QuarkBoxTheme {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val adaptive = computeAdaptiveLayout(maxWidth, maxHeight)
            MediaDetailScreen(
                item = sampleItem,
                progress = sampleProgress,
                store = app.store,
                metadataService = app.metadataService,
                adaptive = adaptive,
                onBack = {},
                onPlay = { _, _ -> },
                onItemUpdated = {},
                onOpenItem = {},
                preloadedCast = sampleCast,
                initialSeasonMenuOpen = true
            )
        }
    }
}

/**
 * 仅 BuildConfig.DEBUG 使用的 v76 补充验收页 3：
 * 播放页底栏（复用真实 CinemaScrubberBar 与 PlayerRoundButton，分别验收无章节整条聚焦与 Emby 真实章节分段）。
 */
@Composable
fun V76PlayerOsdShowcase(withEmbyChapters: Boolean) {
    val context = LocalContext.current
    val bgPath = remember(context) { ensureColorfulBackdropPng(context) }
    val scrubberFocus = remember { FocusRequester() }
    val durationMs = 9_960_000L
    val positionMs = 4_860_000L
    val chapters = remember(withEmbyChapters) {
        if (withEmbyChapters) {
            listOf(
                EmbyChapterInfo(name = "序幕 · 沙海暗影", startPositionMs = 0L),
                EmbyChapterInfo(name = "弗雷曼伏击", startPositionMs = 1_650_000L),
                EmbyChapterInfo(name = "骑行沙虫", startPositionMs = 3_900_000L),
                EmbyChapterInfo(name = "生命之水", startPositionMs = 6_450_000L),
                EmbyChapterInfo(name = "帝国决战", startPositionMs = 8_280_000L)
            )
        } else {
            emptyList()
        }
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(220L)
        runCatching { scrubberFocus.requestFocus() }
    }

    QuarkBoxTheme {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            coil.compose.AsyncImage(
                model = File(bgPath),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.45f),
                            0.45f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.88f)
                        )
                    )
            )

            androidx.compose.foundation.layout.Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxSize()
                    .padding(horizontal = 32.dp, vertical = 22.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Bottom
            ) {
                androidx.compose.foundation.layout.Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize().weight(1f)
                ) {}

                androidx.compose.foundation.layout.Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                ) {
                    androidx.compose.foundation.layout.Column {
                        androidx.compose.material3.Text(
                            text = if (withEmbyChapters) "沙丘2 · Emby 真实章节" else "沙丘2 · 夸克原画（无章节整条）",
                            color = Color(0xFFF2F2F7),
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            fontSize = androidx.compose.ui.unit.TextUnit(16f, androidx.compose.ui.unit.TextUnitType.Sp)
                        )
                    }
                    androidx.compose.foundation.layout.Row(
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        com.quarkbox.app.player.PlayerRoundButton(
                            icon = Icons.Rounded.Pause,
                            label = "暂停",
                            onClick = {}
                        )
                        com.quarkbox.app.player.PlayerRoundButton(
                            icon = Icons.AutoMirrored.Rounded.List,
                            label = "选集",
                            onClick = {}
                        )
                        com.quarkbox.app.player.PlayerRoundButton(
                            icon = Icons.Rounded.Subtitles,
                            label = "字幕",
                            highlight = true,
                            onClick = {}
                        )
                        com.quarkbox.app.player.PlayerRoundButton(
                            icon = Icons.Rounded.Speed,
                            label = "倍速",
                            highlight = true,
                            activeBadgeText = "1.5×",
                            onClick = {}
                        )
                        com.quarkbox.app.player.PlayerRoundButton(
                            icon = Icons.Rounded.Hd,
                            label = "4K",
                            highlight = true,
                            onClick = {}
                        )
                        com.quarkbox.app.player.PlayerRoundButton(
                            icon = Icons.Rounded.MoreHoriz,
                            label = "更多",
                            onClick = {}
                        )
                    }
                }

                com.quarkbox.app.player.CinemaScrubberBar(
                    progress = positionMs.toFloat() / durationMs.toFloat(),
                    buffered = 0.68f,
                    isScrubbing = true,
                    previewMs = positionMs,
                    previewOffsetMs = 180_000L,
                    chapters = chapters,
                    durationMs = durationMs,
                    currentPositionMs = positionMs,
                    focusRequester = scrubberFocus,
                    onScrubChange = {},
                    onScrubFinish = {},
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                )

                androidx.compose.foundation.layout.Row(
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    androidx.compose.material3.Text(
                        text = com.quarkbox.app.data.formatDurationMs(positionMs) + "  ·  28.4 Mbps",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp),
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                    )
                    androidx.compose.material3.Text(
                        text = "-" + com.quarkbox.app.data.formatDurationMs(durationMs - positionMs),
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp),
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                    )
                }
            }
        }
    }
}

/**
 * 仅 BuildConfig.DEBUG 使用的 v76 补充验收页 4：
 * 首页亮色海报聚焦（纯白雪景海报上验证 2.5dp 纯白外框 + 1dp 内暗边绝不隐身，以及「最近播放」字号对齐）。
 */
@Composable
fun V76HomeBrightPosterShowcase() {
    val context = LocalContext.current
    val app = QuarkBoxApp.instance
    val brightPoster = remember(context) { ensureBrightSnowPng(context, filename = "v76_bright_poster.png", w = 480, h = 720) }
    val colorfulPoster = remember(context) { ensureColorfulBackdropPng(context) }
    val focusReq = remember { FocusRequester() }
    val items = remember(brightPoster, colorfulPoster) {
        listOf(
            MediaItem(id = "bp1", key = "bp1", title = "白日梦想家", kind = "movie", year = 2013, coverLocal = brightPoster, meta = MediaMeta(genres = listOf("剧情"), rating = 8.6)),
            MediaItem(id = "bp2", key = "bp2", title = "雪国列车", kind = "movie", year = 2014, coverLocal = brightPoster, meta = MediaMeta(genres = listOf("科幻"), rating = 8.1)),
            MediaItem(id = "bp3", key = "bp3", title = "沙丘2", kind = "movie", year = 2024, coverLocal = colorfulPoster, meta = MediaMeta(genres = listOf("冒险"), rating = 8.6)),
            MediaItem(id = "bp4", key = "bp4", title = "银翼杀手", kind = "movie", year = 2017, coverLocal = colorfulPoster, meta = MediaMeta(genres = listOf("科幻"), rating = 8.4)),
            MediaItem(id = "bp5", key = "bp5", title = "极地冰川", kind = "movie", year = 2025, coverLocal = brightPoster, meta = MediaMeta(genres = listOf("纪录片"), rating = 8.9))
        )
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(220L)
        runCatching { focusReq.requestFocus() }
    }

    QuarkBoxTheme {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF141821), Color(0xFF0A0B0C)))
                )
                .padding(horizontal = 38.dp, vertical = 28.dp)
        ) {
            androidx.compose.material3.Text(
                text = "最近播放",
                color = Color.White,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                fontSize = androidx.compose.ui.unit.TextUnit(
                    (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.025f).coerceAtLeast(16f),
                    androidx.compose.ui.unit.TextUnitType.Sp
                )
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 18.dp))
            androidx.compose.material3.Text(
                text = "精选电影（亮色海报聚焦描边验收）",
                color = Color.White,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                fontSize = androidx.compose.ui.unit.TextUnit(
                    (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.025f).coerceAtLeast(16f),
                    androidx.compose.ui.unit.TextUnitType.Sp
                )
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 14.dp))
            androidx.compose.foundation.layout.Row(
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp)
            ) {
                items.forEachIndexed { idx, item ->
                    ImmersivePosterCard(
                        item = item,
                        store = app.store,
                        progress = null,
                        focused = idx == 0,
                        onFocus = {},
                        onClick = {},
                        focusRequester = if (idx == 0) focusReq else null,
                        width = 148.dp
                    )
                }
            }
        }
    }
}

/**
 * 仅 BuildConfig.DEBUG 使用的 v76 补充媒体信息独立卡片验收页：
 * - isEmby = true：Emby 四张独立毛玻璃卡（来源/视频/音频/字幕）横向并排、按内容分配宽度、等高顶对齐、焦点触发背景模糊；
 * - isEmby = false：自建片库仅「来源信息」一类数据，单张独立毛玻璃卡按内容自适应宽度、绝不拉满整行。
 */
@Composable
fun V76MediaInfoCardsShowcase(isEmby: Boolean) {
    val context = LocalContext.current
    val app = QuarkBoxApp.instance
    val backdropPath = remember(context) { ensureColorfulBackdropPng(context) }
    val sampleCast = remember { buildSampleCast() }
    val sampleItem = remember(isEmby, backdropPath) {
        if (isEmby) {
            MediaItem(
                id = "v76_mi_emby",
                key = "v76_mi_emby",
                title = "沙丘2 · 霓虹星海",
                kind = "movie",
                category = "movie",
                year = 2024,
                provider = "emby:showcase-1",
                defaultFid = "emby-mi-fid-1",
                files = listOf(
                    MediaFile(
                        fid = "emby-mi-fid-1",
                        name = "Dune.Part.Two.2024.2160p.UHD.BluRay.DV.HEVC.TrueHD.7.1.mkv",
                        ext = "mkv",
                        size = 58_420_000_000L,
                        quality = MediaQuality(resolution = "4K", source = "BluRay", hdr = true, codec = "HEVC", label = "4K 杜比视界"),
                        provider = "emby:showcase-1"
                    )
                ),
                meta = MediaMeta(
                    rating = 8.6,
                    intro = "Emby 详情页独立四卡验收：来源信息 / 视频流 / 音频流 / 字幕流各占独立毛玻璃卡片。",
                    genres = listOf("科幻", "冒险"),
                    durations = listOf("166 分钟"),
                    backdropLocal = backdropPath
                ),
                embyDetail = buildSampleEmbyDetail()
            )
        } else {
            // 自建库仅含来源信息（无视频编码/分辨率字段、无外挂字幕），验证单张卡片按内容自适应且不拉满整行
            MediaItem(
                id = "v76_mi_local_single",
                key = "v76_mi_local_single",
                title = "极地纪录片 · 自建单卡",
                kind = "movie",
                category = "movie",
                year = 2025,
                provider = "quark",
                sourceRootName = "夸克影视 / 纪录片",
                defaultFid = "local-single-fid",
                files = listOf(
                    MediaFile(
                        fid = "local-single-fid",
                        name = "Arctic_Journey_2025_Master.mkv",
                        ext = "mkv",
                        size = 14_280_000_000L,
                        quality = MediaQuality(),
                        provider = "quark"
                    )
                ),
                subtitles = emptyList(),
                meta = MediaMeta(
                    rating = 8.9,
                    intro = "自建片库仅来源信息单卡验收：单张毛玻璃卡片按内容自适应宽度，不拉满整行。",
                    genres = listOf("纪录片"),
                    durations = listOf("92 分钟"),
                    backdropLocal = backdropPath
                )
            )
        }
    }

    QuarkBoxTheme {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val adaptive = computeAdaptiveLayout(maxWidth, maxHeight)
            MediaDetailScreen(
                item = sampleItem,
                progress = null,
                store = app.store,
                metadataService = app.metadataService,
                adaptive = adaptive,
                onBack = {},
                onPlay = { _, _ -> },
                onItemUpdated = {},
                onOpenItem = {},
                preloadedCast = sampleCast,
                initialScrollToMediaInfo = true
            )
        }
    }
}

/**
 * 仅 BuildConfig.DEBUG 使用的 v76 播放键配色 + 次级行双槽验收页：
 * - mode = "local_tv_dual"   : 自建多季双键（左槽编辑聚焦纯白 + 右槽选季半透明灰 + 上方播放未聚焦 #DBDBDB/#AEB4BC）
 * - mode = "local_movie_edit": 自建电影单资源（仅左槽编辑聚焦纯白 + 右槽空 + 上方播放未聚焦 #DBDBDB/#AEB4BC）
 * - mode = "emby_tv_season"  : Emby 多季（左槽空 + 右槽选季半宽右对齐聚焦纯白 + 上方播放未聚焦 #DBDBDB/#AEB4BC）
 * - mode = "play_focused"    : 播放聚焦带进度（播放纯白 #FFFFFF + #C9CED8 进度段 + 1.04x 放大，次级键半透明灰）
 */
@Composable
fun V76PlayButtonAndSecondaryRowShowcase(mode: String) {
    val context = LocalContext.current
    val app = QuarkBoxApp.instance
    val backdropPath = remember(context) { ensureColorfulBackdropPng(context) }
    val sampleCast = remember { buildSampleCast() }

    val (sampleItem, sampleProgress, focusTarget) = remember(mode, backdropPath) {
        when (mode) {
            "local_movie_edit" -> {
                val item = MediaItem(
                    id = "v76_local_movie_edit",
                    key = "v76_local_movie_edit",
                    title = "沙丘2 · 自建单资源",
                    kind = "movie",
                    category = "movie",
                    year = 2024,
                    provider = "quark",
                    sourceRootName = "夸克影视 / 4K 原盘",
                    defaultFid = "movie-fid-1",
                    files = listOf(
                        MediaFile(
                            fid = "movie-fid-1",
                            name = "Dune.Part.Two.2024.2160p.UHD.BluRay.DV.HEVC.mkv",
                            ext = "mkv",
                            size = 58_420_000_000L,
                            quality = MediaQuality(resolution = "4K", source = "BluRay", hdr = true, codec = "HEVC", label = "4K 杜比视界"),
                            provider = "quark"
                        )
                    ),
                    meta = MediaMeta(
                        rating = 8.6,
                        intro = "自建电影单资源验收：次级行仅左槽半宽「编辑 / 识别」（纯白聚焦），右槽不显示；上方播放键未聚焦浅灰底 #DBDBDB + 进度段 #AEB4BC。",
                        genres = listOf("科幻", "冒险", "动作"),
                        durations = listOf("166 分钟"),
                        imdbRating = "8.5",
                        rottenTomatoes = "92%",
                        metacritic = "79",
                        backdropLocal = backdropPath
                    )
                )
                val progress = WatchProgress(
                    itemId = item.id,
                    fid = "movie-fid-1",
                    positionMs = 3_960_000L,
                    durationMs = 9_960_000L
                )
                Triple(item, progress, "edit")
            }

            "emby_tv_season" -> {
                val item = MediaItem(
                    id = "v76_emby_tv_season",
                    key = "v76_emby_tv_season",
                    title = "风骚律师 · Emby 多季",
                    kind = "tv",
                    category = "tv",
                    year = 2015,
                    provider = "emby:showcase-1",
                    defaultFid = "emby-s1e5",
                    files = listOf(
                        MediaFile(fid = "emby-s1e1", name = "Better.Call.Saul.S01E01.mkv", ext = "mkv", size = 4_800_000_000L, season = 1, episode = 1, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR"), provider = "emby:showcase-1"),
                        MediaFile(fid = "emby-s1e5", name = "Better.Call.Saul.S01E05.mkv", ext = "mkv", size = 4_920_000_000L, season = 1, episode = 5, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR"), provider = "emby:showcase-1"),
                        MediaFile(fid = "emby-s2e1", name = "Better.Call.Saul.S02E01.mkv", ext = "mkv", size = 5_100_000_000L, season = 2, episode = 1, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR"), provider = "emby:showcase-1"),
                        MediaFile(fid = "emby-s3e1", name = "Better.Call.Saul.S03E01.mkv", ext = "mkv", size = 5_200_000_000L, season = 3, episode = 1, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR"), provider = "emby:showcase-1")
                    ),
                    meta = MediaMeta(
                        rating = 9.4,
                        intro = "Emby 多季电视剧验收：左槽空、右槽「第 1 季」半宽右对齐（纯白聚焦）；上方播放键未聚焦浅灰底 #DBDBDB + 进度段 #AEB4BC。",
                        genres = listOf("剧情", "犯罪"),
                        durations = listOf("48 分钟"),
                        imdbRating = "9.0",
                        rottenTomatoes = "98%",
                        metacritic = "86",
                        backdropLocal = backdropPath
                    ),
                    embyDetail = buildSampleEmbyDetail()
                )
                val progress = WatchProgress(
                    itemId = item.id,
                    fid = "emby-s1e5",
                    episodeLabel = "S01E05",
                    positionMs = 1_260_000L,
                    durationMs = 2_880_000L
                )
                Triple(item, progress, "right")
            }

            else -> {
                // "local_tv_dual" 与 "play_focused" 共用自建多季双键样本，分别聚焦编辑键与播放键
                val focus = if (mode == "play_focused") "play" else "edit"
                val item = MediaItem(
                    id = "v76_local_tv_$mode",
                    key = "v76_local_tv_$mode",
                    title = "风骚律师",
                    kind = "tv",
                    category = "tv",
                    year = 2015,
                    provider = "quark",
                    sourceRootName = "夸克影视 / 美剧",
                    defaultFid = "s1e5",
                    files = listOf(
                        MediaFile(fid = "s1e1", name = "Better.Call.Saul.S01E01.2160p.mkv", ext = "mkv", size = 4_800_000_000L, season = 1, episode = 1, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR")),
                        MediaFile(fid = "s1e5", name = "Better.Call.Saul.S01E05.2160p.mkv", ext = "mkv", size = 4_920_000_000L, season = 1, episode = 5, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR")),
                        MediaFile(fid = "s2e1", name = "Better.Call.Saul.S02E01.2160p.mkv", ext = "mkv", size = 5_100_000_000L, season = 2, episode = 1, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR")),
                        MediaFile(fid = "s3e1", name = "Better.Call.Saul.S03E01.2160p.mkv", ext = "mkv", size = 5_200_000_000L, season = 3, episode = 1, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR")),
                        MediaFile(fid = "s4e1", name = "Better.Call.Saul.S04E01.2160p.mkv", ext = "mkv", size = 5_050_000_000L, season = 4, episode = 1, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR"))
                    ),
                    meta = MediaMeta(
                        rating = 9.4,
                        intro = "讲述小律师吉米·麦吉尔如何在道德与生存的夹缝中一步步蜕变为索尔·古德曼的故事。",
                        genres = listOf("剧情", "犯罪"),
                        durations = listOf("48 分钟"),
                        imdbRating = "9.0",
                        rottenTomatoes = "98%",
                        metacritic = "86",
                        backdropLocal = backdropPath
                    )
                )
                val progress = WatchProgress(
                    itemId = item.id,
                    fid = "s1e5",
                    episodeLabel = "S01E05",
                    positionMs = 1_260_000L,
                    durationMs = 2_880_000L
                )
                Triple(item, progress, focus)
            }
        }
    }

    QuarkBoxTheme {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val adaptive = computeAdaptiveLayout(maxWidth, maxHeight)
            MediaDetailScreen(
                item = sampleItem,
                progress = sampleProgress,
                store = app.store,
                metadataService = app.metadataService,
                adaptive = adaptive,
                onBack = {},
                onPlay = { _, _ -> },
                onItemUpdated = {},
                onOpenItem = {},
                preloadedCast = sampleCast,
                initialHeroFocusTarget = focusTarget
            )
        }
    }
}

/**
 * 仅 BuildConfig.DEBUG 使用的「已看状态」海报墙验收页：
 * - 6 部示例影片，其中 2 部已看（右上角半透明深底白勾徽标）、4 部未看；
 * - 支持实时遥控器长按 OK / 菜单键呼出「标记为已看/未看」菜单，及「隐藏已看」开关前后对比。
 */
@Composable
fun WatchedPosterWallShowcase(initialHideWatched: Boolean) {
    val context = LocalContext.current
    val app = QuarkBoxApp.instance
    val backdropPath = remember(context) { ensureColorfulBackdropPng(context) }

    val sampleMovies = remember(context, backdropPath) {
        val palettes = listOf(
            Triple(0xFF1D3557.toInt(), 0xFFE63946.toInt(), "沙丘 2"),
            Triple(0xFF0B132B.toInt(), 0xFF3A86FF.toInt(), "星际穿越"),
            Triple(0xFF2B2D42.toInt(), 0xFFFFB703.toInt(), "银翼杀手 2049"),
            Triple(0xFF1B4332.toInt(), 0xFF52B788.toInt(), "奥本海默"),
            Triple(0xFF3C096C.toInt(), 0xFFFF6D00.toInt(), "盗梦空间"),
            Triple(0xFF242423.toInt(), 0xFFF5CB5C.toInt(), "布达佩斯大饭店")
        )
        palettes.mapIndexed { idx, (c1, c2, title) ->
            val file = File(context.cacheDir, "watched_showcase_poster_$idx.png")
            if (!file.exists() || file.length() < 1500) {
                val bmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, 400f, 600f,
                        intArrayOf(c1, c2, 0xFF10131A.toInt()),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, 400f, 600f, paint)
                val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.argb(72, 255, 255, 255)
                }
                canvas.drawCircle(200f, 230f, 110f, circlePaint)
                FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 92, it) }
                bmp.recycle()
            }
            MediaItem(
                id = "watched_demo_$idx",
                key = "movie:watched_demo_$idx",
                kind = "movie",
                category = "movie",
                title = title,
                year = 2024 - idx,
                addedAt = 1_700_000_000_000L - idx * 1000L,
                coverLocal = file.absolutePath,
                defaultFid = "demo_fid_$idx",
                files = listOf(MediaFile(fid = "demo_fid_$idx", name = "$title.mkv", provider = "quark")),
                meta = MediaMeta(
                    tmdbId = 60000 + idx,
                    rating = 8.9 - idx * 0.2,
                    genres = listOf(if (idx % 2 == 0) "科幻" else "剧情"),
                    coverLocal = file.absolutePath,
                    backdropLocal = backdropPath
                )
            )
        }
    }

    var watchedState by remember(sampleMovies) {
        mutableStateOf(
            com.quarkbox.app.data.WatchedStateSnapshot()
                .withItemMarked(sampleMovies[0], watched = true)
                .withItemMarked(sampleMovies[2], watched = true)
        )
    }
    var hideWatched by remember(initialHideWatched) { mutableStateOf(initialHideWatched) }

    QuarkBoxTheme {
        com.quarkbox.app.ui.library.CategoryPosterWallScreen(
            categoryKey = "movie",
            library = sampleMovies,
            progressMap = emptyMap(),
            store = app.store,
            onOpenDetail = {},
            onBack = {},
            watchedState = watchedState,
            hideWatched = hideWatched,
            onToggleHideWatched = { hideWatched = it },
            onToggleItemWatched = { target, marked ->
                watchedState = watchedState.withItemMarked(target, marked)
            }
        )
    }
}

/**
 * 仅 BuildConfig.DEBUG 使用的「已看状态」详情页重新播放验收页：
 * - 展示主播放键文案「重新播放」；
 * - 展示次级行：半宽「海报」+ 纯图标「已看」按钮（已激活态）+ 「第 1 季 ✓」选季键；
 * - 展示已看剧集卡打勾。
 */
@Composable
fun WatchedDetailReplayShowcase() {
    val context = LocalContext.current
    val app = QuarkBoxApp.instance
    val backdropPath = remember(context) { ensureColorfulBackdropPng(context) }
    val sampleCast = remember { buildSampleCast() }

    val sampleTv = remember(backdropPath) {
        MediaItem(
            id = "watched_detail_tv",
            key = "tv:watched_detail_tv",
            title = "风骚律师",
            kind = "tv",
            category = "tv",
            year = 2015,
            provider = "quark",
            sourceRootName = "夸克影视 / 美剧",
            defaultFid = "wd_s1e1",
            files = listOf(
                MediaFile(fid = "wd_s1e1", name = "Better.Call.Saul.S01E01.mkv", ext = "mkv", size = 4_800_000_000L, season = 1, episode = 1, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR")),
                MediaFile(fid = "wd_s1e2", name = "Better.Call.Saul.S01E02.mkv", ext = "mkv", size = 4_900_000_000L, season = 1, episode = 2, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR")),
                MediaFile(fid = "wd_s1e3", name = "Better.Call.Saul.S01E03.mkv", ext = "mkv", size = 4_750_000_000L, season = 1, episode = 3, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR")),
                MediaFile(fid = "wd_s2e1", name = "Better.Call.Saul.S02E01.mkv", ext = "mkv", size = 5_100_000_000L, season = 2, episode = 1, quality = MediaQuality(resolution = "4K", hdr = true, codec = "HEVC", label = "4K HDR"))
            ),
            meta = MediaMeta(
                isTv = true,
                tmdbId = 60059,
                rating = 9.4,
                intro = "讲述小律师吉米·麦吉尔如何在道德与生存的夹缝中一步步蜕变为索尔·古德曼的故事。",
                genres = listOf("剧情", "犯罪"),
                durations = listOf("48 分钟"),
                imdbRating = "9.0",
                rottenTomatoes = "98%",
                metacritic = "86",
                backdropLocal = backdropPath
            )
        )
    }

    var watchedState by remember(sampleTv) {
        mutableStateOf(
            com.quarkbox.app.data.WatchedStateSnapshot()
                .withSeasonMarked(sampleTv, season = 1, watched = true)
                .withSeasonMarked(sampleTv, season = 2, watched = true)
        )
    }

    QuarkBoxTheme {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val adaptive = computeAdaptiveLayout(maxWidth, maxHeight)
            MediaDetailScreen(
                item = sampleTv,
                progress = null,
                store = app.store,
                metadataService = app.metadataService,
                adaptive = adaptive,
                onBack = {},
                onPlay = { _, _ -> },
                onItemUpdated = {},
                onOpenItem = {},
                preloadedCast = sampleCast,
                initialHeroFocusTarget = "play",
                watchedState = watchedState,
                onToggleItemWatched = { item, w -> watchedState = watchedState.withItemMarked(item, w) },
                onToggleSeasonWatched = { item, s, w -> watchedState = watchedState.withSeasonMarked(item, s, w) },
                onToggleEpisodeWatched = { item, f, w -> watchedState = watchedState.withEpisodeMarked(item, f, w) }
            )
        }
    }
}
