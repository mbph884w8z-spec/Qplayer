package com.quarkbox.app.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Typeface
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.quarkbox.app.QuarkBoxApp
import com.quarkbox.app.data.AudioTrackLabelHelper
import com.quarkbox.app.data.EmbyChapterInfo
import com.quarkbox.app.data.EmbyProgressReconciler
import com.quarkbox.app.data.LOCAL_LIBRARY_SOURCE_ID
import com.quarkbox.app.data.LocalStreamProxy
import com.quarkbox.app.data.PlayerPrefs
import com.quarkbox.app.data.embySourceId
import com.quarkbox.app.data.parseEmbyRecordId
import com.quarkbox.app.data.MediaFile
import com.quarkbox.app.data.MediaItem
import com.quarkbox.app.data.MediaInfoStreamModeHelper
import com.quarkbox.app.data.PlayStreamInfo
import com.quarkbox.app.data.QuarkOriginalMode
import com.quarkbox.app.data.QuarkStreamSelector
import com.quarkbox.app.data.SubtitleCue
import com.quarkbox.app.data.SubtitleDecoder
import com.quarkbox.app.data.SubtitleDrawerLabelHelper
import com.quarkbox.app.data.AssrtSubtitleService
import com.quarkbox.app.data.SubtitleTrack
import com.quarkbox.app.data.VideoVariant
import com.quarkbox.app.data.WatchProgress
import com.quarkbox.app.data.formatDurationMs
import com.quarkbox.app.data.formatFileSize
import com.quarkbox.app.data.parseSmbRecordId
import com.quarkbox.app.data.parseWebDavRecordId
import com.quarkbox.app.ui.components.GlassSurface
import com.quarkbox.app.ui.components.GlassSurfaceDefaults
import com.quarkbox.app.ui.theme.ObsidianColors
import com.quarkbox.app.ui.theme.QuarkBoxTheme
import com.quarkbox.app.ui.tv.tvFocusHighlight
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class DrawerType { NONE, QUALITY, SUBTITLE, AUDIO, SPEED, EPISODES, MORE }

private enum class AspectScaleMode(val label: String, val resizeMode: Int) {
    FIT("自适应", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    ZOOM("铺满", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    FILL("拉伸", AspectRatioFrameLayout.RESIZE_MODE_FILL)
}

private data class EmbeddedTrackOption(
    val id: String,
    val label: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val group: Tracks.Group,
    val supported: Boolean = true,
    val sampleMimeType: String? = null
)

private data class LocalSubtitleEntry(
    val name: String,
    val cues: List<SubtitleCue>,
    val isAss: Boolean
)

private val subtitleColorPresets: List<Triple<String, String, Color>> = listOf(
    Triple(PlayerPrefs.SUBTITLE_COLOR_ORIGINAL, "原色", Color.Unspecified),
    Triple("white", "纯白", Color(0xFFFFFFFF)),
    Triple("yellow", "暖黄", Color(0xFFFFBF00)),
    Triple("cyan", "浅青", Color(0xFFB8E8FF)),
    Triple("gray", "柔灰", Color(0xFFD4D8E0))
)

private val subtitleFontPresets: List<Triple<String, String, Pair<FontFamily, FontWeight>>> = listOf(
    Triple("sans", "标准", FontFamily.SansSerif to FontWeight.SemiBold),
    Triple("bold", "粗黑", FontFamily.SansSerif to FontWeight.ExtraBold),
    Triple("serif", "宋体", FontFamily.Serif to FontWeight.SemiBold),
    Triple("mono", "等宽", FontFamily.Monospace to FontWeight.Medium)
)

private fun resolveSubtitleColor(id: String): Color =
    Color(BilingualSubtitleHelper.resolveLineColor(id, null))

private fun resolveSubtitleFont(id: String): Pair<FontFamily, FontWeight> =
    subtitleFontPresets.firstOrNull { it.first == id }?.third ?: (FontFamily.SansSerif to FontWeight.SemiBold)

private fun resolveAndroidSubtitleTypeface(id: String): Typeface {
    val (base, weight) = when (id) {
        "bold" -> Typeface.SANS_SERIF to 800
        "serif" -> Typeface.SERIF to 600
        "mono" -> Typeface.MONOSPACE to 500
        else -> Typeface.SANS_SERIF to 600
    }
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        Typeface.create(base, weight, false)
    } else {
        when (id) {
            "bold" -> Typeface.DEFAULT_BOLD
            "serif" -> Typeface.SERIF
            "mono" -> Typeface.MONOSPACE
            else -> Typeface.DEFAULT_BOLD
        }
    }
}

private enum class GestureOverlayKind { NONE, SEEK, BRIGHTNESS, VOLUME, SPEED_2X, DOUBLE_TAP_LEFT, DOUBLE_TAP_RIGHT }

private val embyReportScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

class PlayerActivity : ComponentActivity() {

    private val isInPipState = mutableStateOf(false)
    private var activePlayerRef: ExoPlayer? = null
    private var saveProgressCallback: (() -> Unit)? = null

    companion object {
        private const val EXTRA_ITEM_ID = "item_id"
        private const val EXTRA_FID = "fid"
        private const val EXTRA_DIRECT_TITLE = "direct_title"
        private const val EXTRA_PROVIDER = "provider"
        private const val EXTRA_PICK_CODE = "pick_code"
        private const val EXTRA_SEASON = "season"

        fun createIntent(context: Context, itemId: String, fid: String, season: Int? = null): Intent =
            Intent(context, PlayerActivity::class.java).apply {
                putExtra(EXTRA_ITEM_ID, itemId)
                putExtra(EXTRA_FID, fid)
                if (season != null) putExtra(EXTRA_SEASON, season)
            }

        fun createDirectIntent(
            context: Context,
            fid: String,
            title: String,
            provider: String = "quark",
            pickCode: String = ""
        ): Intent =
            Intent(context, PlayerActivity::class.java).apply {
                putExtra(EXTRA_FID, fid)
                putExtra(EXTRA_DIRECT_TITLE, title)
                putExtra(EXTRA_PROVIDER, provider)
                putExtra(EXTRA_PICK_CODE, pickCode)
            }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK))
        applyImmersiveSystemBars()

        val app = QuarkBoxApp.instance
        val isTablet = resources.configuration.smallestScreenWidthDp >= 600
        if (!isTablet && app.store.prefs.autoLandscapeOnPhone) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        }

        val itemId = intent.getStringExtra(EXTRA_ITEM_ID).orEmpty()
        val initialFid = intent.getStringExtra(EXTRA_FID).orEmpty()
        val directTitle = intent.getStringExtra(EXTRA_DIRECT_TITLE).orEmpty()
        val directProvider = intent.getStringExtra(EXTRA_PROVIDER).orEmpty().ifBlank { "quark" }
        val directPickCode = intent.getStringExtra(EXTRA_PICK_CODE).orEmpty()
        // H7：详情页当前选中的季号（没有则 0 = 未指定）
        val initialSeason = intent.getIntExtra(EXTRA_SEASON, 0).takeIf { it > 0 }

        val mediaItem = if (itemId.isNotBlank()) {
            app.store.findMediaItem(itemId) ?: app.embyMediaRepository.findTransientPlaybackItem(itemId)
        } else null

        setContent {
            QuarkBoxTheme {
                CinemaPlayerRoot(
                    activity = this,
                    mediaItem = mediaItem,
                    initialFid = initialFid,
                    initialSeason = initialSeason,
                    directTitle = directTitle,
                    directProvider = directProvider,
                    directPickCode = directPickCode,
                    isInPip = isInPipState.value,
                    onBindPlayer = { player, saver ->
                        activePlayerRef = player
                        saveProgressCallback = saver
                    },
                    onEnterPip = { enterPipIfSupported() },
                    onToggleOrientation = { toggleScreenOrientation() },
                    onExit = { finish() }
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveSystemBars()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (activePlayerRef?.isPlaying == true) {
            enterPipIfSupported()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipState.value = isInPictureInPictureMode
        if (!isInPictureInPictureMode) {
            applyImmersiveSystemBars()
        }
    }

    override fun onPause() {
        super.onPause()
        saveProgressCallback?.invoke()
        if (!isInPipState.value) {
            activePlayerRef?.pause()
        }
    }

    override fun onStop() {
        super.onStop()
        saveProgressCallback?.invoke()
    }

    private fun applyImmersiveSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun enterPipIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    private fun toggleScreenOrientation() {
        val currentlyLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        requestedOrientation = if (currentlyLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }
}

@OptIn(UnstableApi::class)
private fun createCinemaExoPlayer(
    activity: PlayerActivity,
    smb: com.quarkbox.app.data.SmbClient,
    activeCallFactory: AtomicReference<okhttp3.Call.Factory>,
    httpRateMeter: RollingRateMeter,
    fallbackState: PlaybackFallbackState,
    audioPassthroughState: AudioPassthroughState
): ExoPlayer {
    val mediaTransferListener = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
        override fun onBytesTransferred(
            source: DataSource,
            dataSpec: DataSpec,
            isNetwork: Boolean,
            bytesTransferred: Int
        ) {
            if (!isNetwork || bytesTransferred <= 0) return
            val uriStr = dataSpec.uri.toString()
            // 跳过本地回环代理 URL，避免与代理计量器重复统计
            if (LocalStreamProxy.isProxyUrl(uriStr)) return
            // 仅统计视频/媒体流请求，排除字幕等非媒体资源
            val lowerPath = dataSpec.uri.path?.lowercase().orEmpty()
            if (lowerPath.endsWith(".srt") || lowerPath.endsWith(".ass") ||
                lowerPath.endsWith(".ssa") || lowerPath.endsWith(".vtt") ||
                lowerPath.endsWith(".sub") || lowerPath.endsWith(".sup")
            ) return
            httpRateMeter.record(bytesTransferred.toLong())
        }
    }
    val httpDataSourceFactory = OkHttpDataSource.Factory(
        okhttp3.Call.Factory { req -> activeCallFactory.get().newCall(req) }
    ).setTransferListener(mediaTransferListener)
    val smbDataSourceFactory = DataSource.Factory { SmbDataSource(smb) }
    val dataSourceFactory = RoutingDataSourceFactory(httpDataSourceFactory, smbDataSourceFactory)
    val audioAttrs = audioPassthroughState.audioAttributes
    val renderersFactory = QplayerRenderersFactory(
        context = activity,
        hdr10FallbackActive = { fallbackState.hdr10FallbackActiveRef.get() },
        excludedVideoDecoders = { fallbackState.excludedVideoDecodersRef.get() },
        forceSoftwareOnlyVideo = { fallbackState.forceSoftwareOnlyVideoRef.get() },
        audioPassthroughState = audioPassthroughState
    )
    return ExoPlayer.Builder(activity)
        .setRenderersFactory(renderersFactory)
        .setLoadControl(PlayerBufferConfig.buildLoadControl(fallbackState.resolvedBufferPlan.policy))
        .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
        .setAudioAttributes(audioAttrs, true)
        .setHandleAudioBecomingNoisy(true)
        .build().apply {
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setPreferredTextLanguages("zh", "chi", "zho", "zh-CN", "zh-Hans", "zh-Hant", "cmn", "en")
                .setSelectUndeterminedTextLanguage(true)
                .build()
        }
}

@OptIn(UnstableApi::class)
@Composable
private fun CinemaPlayerRoot(
    activity: PlayerActivity,
    mediaItem: MediaItem?,
    initialFid: String,
    initialSeason: Int? = null,
    directTitle: String,
    directProvider: String,
    directPickCode: String,
    isInPip: Boolean,
    onBindPlayer: (ExoPlayer, () -> Unit) -> Unit,
    onEnterPip: () -> Unit,
    onToggleOrientation: () -> Unit,
    onExit: () -> Unit
) {
    val app = QuarkBoxApp.instance
    val store = app.store
    val quark = app.quarkClient
    val net115 = app.netdisk115Client
    val webDav = app.webDavClient
    val smb = app.smbClient
    val emby = app.embyClient
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current
    val context = LocalContext.current
    val isTablet = config.smallestScreenWidthDp >= 600

    // H7：选集只显示当前季——季号由详情页经 intent 传入；真正识别不出季号（只有一季或全为空）才显示全部
    val allFiles = mediaItem?.files.orEmpty()
    val seasonKnown = mediaItem?.isTv == true &&
        allFiles.mapNotNull { it.season }.distinct().size >= 2
    var activeSeason by remember(mediaItem?.id) {
        mutableIntStateOf(
            initialSeason
                ?: allFiles.firstOrNull { it.fid == initialFid }?.season
                ?: allFiles.firstOrNull()?.season
                ?: 1
        )
    }
    val files = remember(allFiles, activeSeason, seasonKnown) {
        if (seasonKnown) allFiles.filter { (it.season ?: activeSeason) == activeSeason } else allFiles
    }
    var currentFidState by remember { mutableStateOf(initialFid) }
    val currentFileIndex = files.indexOfFirst { it.fid == currentFidState }
        .let { if (it >= 0) it else 0 }

    /** 下一集：本季内顺延；本季最后一集则跨到下一季第一集（自动连播跨季时选集跟着切季） */
    fun nextEpisodeFile(): MediaFile? {
        if (currentFileIndex + 1 < files.size) return files[currentFileIndex + 1]
        if (!seasonKnown) return null
        return allFiles
            .filter { (it.season ?: activeSeason) > activeSeason }
            .minWithOrNull(compareBy({ it.season ?: Int.MAX_VALUE }, { it.episode ?: Int.MAX_VALUE }))
    }
    val currentFile: MediaFile? = files.getOrNull(currentFileIndex)
    val currentFid = currentFile?.fid ?: initialFid
    val currentProvider = (currentFile?.provider?.ifBlank { mediaItem?.provider.orEmpty() } ?: mediaItem?.provider.orEmpty())
        .ifBlank { directProvider }.ifBlank { "quark" }
    val currentPickCode = (currentFile?.pickCode ?: "").ifBlank { directPickCode }
    val is115 = currentProvider.equals("115", ignoreCase = true)
    val webDavRecordId = parseWebDavRecordId(currentProvider)
    val isWebDav = webDavRecordId != null
    val smbRecordId = parseSmbRecordId(currentProvider)
    val isSmb = smbRecordId != null
    val embyRecordId = parseEmbyRecordId(currentProvider)
    val isEmby = embyRecordId != null
    val displayTitle = remember(mediaItem, currentFile, currentFileIndex, directTitle, is115, isWebDav, isSmb, isEmby) {
        when {
            mediaItem == null -> directTitle.ifBlank {
                when {
                    isEmby -> "Emby 视频"
                    isSmb -> "SMB 视频"
                    isWebDav -> "WebDAV 视频"
                    is115 -> "115 视频"
                    else -> "夸克视频"
                }
            }
            mediaItem.isTv && currentFile != null -> "${mediaItem.title} · ${currentFile.displayEpisodeLabel(currentFileIndex)}"
            else -> mediaItem.title
        }
    }

    // Stream & Playback state
    var streamInfo by remember { mutableStateOf<PlayStreamInfo?>(null) }
    var activeVariant by remember { mutableStateOf<VideoVariant?>(null) }
    var embyPlaySessionId by remember { mutableStateOf("") }
    var embyReportedStartForFid by remember { mutableStateOf("") }
    var embyReportedStopForFid by remember { mutableStateOf("") }
    var loadingStream by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }

    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedMs by remember { mutableLongStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubTargetMs by remember { mutableLongStateOf(0L) }
    // 拖动起点位置（用于预览胶囊的偏移量显示）
    var scrubAnchorMs by remember { mutableLongStateOf(0L) }

    // Controls & UX state
    var controlsVisible by remember { mutableStateOf(true) }
    var activeDrawer by remember { mutableStateOf(DrawerType.NONE) }
    var aspectMode by remember { mutableStateOf(AspectScaleMode.FIT) }
    var playbackSpeed by remember { mutableFloatStateOf(store.prefs.defaultSpeed) }
    var hudAutoHideTrigger by remember { mutableIntStateOf(0) }

    // ==================== 阶段 4：TV 焦点体系（G1，移植自已验证的工作副本实现） ====================
    val isTvDevice = remember {
        val pm = activity.packageManager
        pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
            (activity.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
            Configuration.UI_MODE_TYPE_TELEVISION
    }
    // L0 根焦点：控制栏隐藏时焦点驻留此处，方向键含义 = 播放器快捷键
    val rootFocus = remember { FocusRequester() }
    val rootInteraction = remember { MutableInteractionSource() }
    // L1 控制层焦点锚点
    val scrubberFocus = remember { FocusRequester() }
    val bottomBarFocus = remember { FocusRequester() }
    val drawerFirstFocus = remember { FocusRequester() }
    val pillFocusRequesters = remember { DrawerType.entries.associateWith { FocusRequester() } }
    val nextEpBtnFocus = remember { FocusRequester() }
    // 底部圆按钮显式焦点链：(tag, requester, enabled)，由底部栏在重组时登记
    var roundFocusTags by remember { mutableStateOf(emptyList<Triple<String, FocusRequester, Boolean>>()) }
    var focusedRoundTag by remember { mutableStateOf<String?>(null) }
    var menuRowFocused by remember { mutableStateOf(false) }
    var scrubberFocused by remember { mutableStateOf(false) }
    // 根节点子树内是否有焦点（含后代）。用于「焦点看门狗」判断是否完全丢焦点。
    var rootHasFocus by remember { mutableStateOf(false) }
    // 返回键是否已被 onPreviewKeyEvent 消费（保证 KeyUp 也一起吃掉，不漏给系统）
    var backKeyConsumed by remember { mutableStateOf(false) }
    // 仅焦点停留在底部菜单按钮排时阻止 OSD 自动隐藏；默认焦点在进度条时允许正常自动隐藏
    val controlsFocused = menuRowFocused
    var drawerHistory by remember { mutableStateOf(DrawerType.NONE) }
    // 长按连续 seek（拖动进度条）状态
    var keySeekActive by remember { mutableStateOf(false) }
    var keySeekDir by remember { mutableIntStateOf(0) }
    var keySeekStartMs by remember { mutableLongStateOf(0L) }
    var keySeekAccumMs by remember { mutableLongStateOf(0L) }
    var keySeekJob by remember { mutableStateOf<Job?>(null) }

    // ==================== 阶段 4：更多菜单（H10-H13） ====================
    // H10 定时关闭：到期时间戳，0 = 未设置
    var sleepTimerEndAt by remember { mutableLongStateOf(0L) }
    var sleepTimerRemainingSec by remember { mutableIntStateOf(-1) }
    // 3.6 媒体信息三级菜单：媒体信息面板开关（仅在「更多」面板内）；false→true 展开面板，
    // BACK 先退回「更多」面板并把焦点还给「媒体信息 ›」入口行，再按 BACK 才关面板
    var mediaInfoOpen by remember { mutableStateOf(false) }
    var mediaInfoWasOpen by remember { mutableStateOf(false) }
    var advancedInfoExpanded by remember { mutableStateOf(false) }
    val mediaInfoRowFocus = remember { FocusRequester() }
    val advancedInfoToggleFocus = remember { FocusRequester() }
    // 3.6 媒体信息面板滚动状态：遥控器 UP/DOWN 在 handleTvKey 里接管滚动，避免焦点逃出「高级信息」开关
    val mediaInfoScrollState = rememberScrollState()
    // 3.6 解码器名（AnalyticsListener onXxxDecoderInitialized 捕获；仅用于媒体信息高级信息展示）
    var videoDecoderName by remember { mutableStateOf<String?>(null) }
    var audioDecoderName by remember { mutableStateOf<String?>(null) }
    // 第二轮动态指标：本集累计硬解丢帧数 + 1s 刷新 tick + 代理状态 + 非代理 HTTP 5s 滑动窗口计量器
    var droppedVideoFrames by remember { mutableLongStateOf(0L) }
    var mediaInfoTick by remember { mutableIntStateOf(0) }
    var usingProxyForActive by remember { mutableStateOf(false) }
    val activeProxyUrlRef = remember { AtomicReference<String?>(null) }
    val httpRateMeter = remember { RollingRateMeter(windowMs = RollingRateMeter.DEFAULT_WINDOW_MS) }
    // v71 播放错误诊断留痕（主载体：媒体信息「高级信息 → 诊断记录」；辅载体：filesDir 滚动日志）
    var sessionErrorRecords by remember { mutableStateOf<List<PlaybackErrorRecord>>(emptyList()) }
    var mediaInfoOpenedFromError by remember { mutableStateOf(false) }
    // v77/v78 四级播放降级阶梯与解码诊断状态（收拢进独立状态对象，避免 CinemaPlayerRoot 寄存器压力触发 R8 VerifyError）
    val fallbackState = remember {
        PlaybackFallbackState().apply {
            resolvedBufferPlan = PlayerBufferConfig.resolvePlanForCacheDir(
                requestedTierId = store.prefs.bufferTier,
                cacheDir = context.cacheDir
            )
        }
    }
    // HDMI / HAL 音频源码直通状态（同样收拢进独立 @Stable 状态对象）
    val audioPassthroughState = remember {
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val mode = AudioPassthroughMode.normalize(store.prefs.audioPassthroughMode)
        val snapshot = AudioPassthroughHelper.probeHalAudioCapabilities(activity, attrs)
        val plan = AudioPassthroughHelper.resolvePassthroughPlan(snapshot, mode)
        android.util.Log.i(
            AudioPassthroughHelper.LOG_TAG,
            "Resolved passthrough plan: mode=${plan.mode} enabled=${plan.passthroughEnabled} " +
                "effective=${AudioPassthroughHelper.formatEncodingSet(plan.effectiveEncodings)} " +
                "maxCh=${plan.maxChannelCount} forcedEac3=${plan.forcedEac3Injected} " +
                "btSuppressed=${plan.suppressedForBluetooth} iecOnly=${plan.iec61937OnlyDetected}"
        )
        AudioPassthroughState(
            audioAttributes = attrs,
            plan = plan,
            initialSpeed = playbackSpeed
        )
    }

    // Resume prompt & Next episode countdown
    var resumeBannerText by remember { mutableStateOf("") }
    var nextEpCountdown by remember { mutableIntStateOf(-1) }
    var retryToken by remember { mutableIntStateOf(0) }
    var loadGeneration by remember { mutableIntStateOf(0) }
    val triedFallbackUrls = remember { HashSet<String>() }
    var refreshedOnError by remember { mutableStateOf(false) }
    var originalDirectRetryCount by remember { mutableIntStateOf(0) }
    var decodeRetryCount by remember { mutableIntStateOf(0) }
    var otherRetryCount by remember { mutableIntStateOf(0) }
    var keepOriginalRetryAttempt by remember { mutableIntStateOf(0) }
    var keepOriginalToastShown by remember { mutableStateOf(false) }
    var bufferWaitRetryAttempt by remember { mutableIntStateOf(0) }
    var containerRebuildRetried by remember { mutableStateOf(false) }
    var streamListForceRefreshedOnError by remember { mutableStateOf(false) }
    var readyResetJob by remember { mutableStateOf<Job?>(null) }
    var degradedFromOriginalNotice by remember { mutableStateOf(false) }
    // 非终止错误提示面板（区分「解码失败」与「直链不可用」，不清空视频帧）
    var panelTitle by remember { mutableStateOf("") }
    var panelMessage by remember { mutableStateOf("") }
    var panelPrimaryLabel by remember { mutableStateOf("重试") }
    var panelShowTranscodeBtn by remember { mutableStateOf(false) }
    var panelIsDecodeFailure by remember { mutableStateOf(false) }
    var panelResumePosMs by remember { mutableLongStateOf(0L) }
    val panelPrimaryFocus = remember { FocusRequester() }
    val panelVisible = panelTitle.isNotBlank()

    // Subtitles state (External Cloud + Local SAF + Embedded MKV/MP4 Text & PGS/VobSub Bitmap)
    var externalCues by remember { mutableStateOf<List<SubtitleCue>>(emptyList()) }
    var externalSubIsAss by remember { mutableStateOf(false) }
    var embeddedCaptionText by remember { mutableStateOf("") }
    var embeddedCaptionLines by remember { mutableStateOf<List<SubtitleLineInput>>(emptyList()) }
    var embeddedCaptionBitmaps by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var embeddedTrackDetectedBilingual by remember { mutableStateOf(false) }
    var activeSubId by remember { mutableStateOf("auto") } // "auto" | "off" | "cloud:<fid>" | "local:<name>" | "emb_<g>_<t>" | "assrt:<id>"
    var preferredEmbeddedSubLabel by remember { mutableStateOf("") }
    var preferredAudioLabel by remember { mutableStateOf("") }
    var localSubTracks by remember { mutableStateOf<List<LocalSubtitleEntry>>(emptyList()) }
    var subOffsetMs by remember { mutableLongStateOf(0L) }
    var subSizeSp by remember { mutableFloatStateOf(PlayerPrefs.normalizeSubtitleSize(store.prefs.subtitleSizeSp)) }
    var subColorId by remember { mutableStateOf(PlayerPrefs.normalizeSubtitleColor(store.prefs.subtitleColor)) }
    var subBilingualZhColorId by remember { mutableStateOf(PlayerPrefs.normalizeSubtitleColor(store.prefs.bilingualZhColor)) }
    var subBilingualEnColorId by remember { mutableStateOf(PlayerPrefs.normalizeSubtitleColor(store.prefs.bilingualEnColor)) }
    var subFontId by remember { mutableStateOf(PlayerPrefs.normalizeSubtitleFont(store.prefs.subtitleFont)) }
    var bilingualEnZh by remember { mutableStateOf(store.prefs.bilingualEnZh) }
    var subStatusToast by remember { mutableStateOf("") }
    // v73：四级单字幕仲裁与在线字幕时间轴校验状态（不触碰双语行序/字号）
    var embeddedTracksReady by remember { mutableStateOf(false) }
    var onlineSearchDoneForFid by remember { mutableStateOf(false) }
    var userManualSubInSession by remember { mutableStateOf(false) }
    var lastArbitratedKey by remember { mutableStateOf("") }
    var activeSubtitleTier by remember { mutableStateOf(SubtitleTier.NONE) }
    var triedAssrtIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var onlineTimelineWarning by remember { mutableStateOf<TimelineValidationResult?>(null) }
    var timelineWarningDismissed by remember { mutableStateOf(false) }
    val subSelectionKey = remember(mediaItem?.id, currentFid) {
        SubtitleArbitrator.selectionStorageKey(mediaItem?.id, currentFid)
    }

    // Embedded tracks discovered by ExoPlayer
    var embeddedAudioTracks by remember { mutableStateOf<List<EmbeddedTrackOption>>(emptyList()) }
    var embeddedSubTracks by remember { mutableStateOf<List<EmbeddedTrackOption>>(emptyList()) }
    var activeAudioId by remember { mutableStateOf("") }

    // 3.7 射手网在线字幕：按影片键缓存搜索结果（20 次/分钟配额，只搜一次）
    var assrtResults by remember { mutableStateOf<List<AssrtSubtitleService.AssrtResult>>(emptyList()) }
    var assrtKey by remember { mutableStateOf("") }
    var assrtSearching by remember { mutableStateOf(false) }
    var assrtSearchFailed by remember { mutableStateOf(false) }
    var assrtShowResults by remember { mutableStateOf(false) }
    var assrtLoadingId by remember { mutableStateOf("") }
    // H28：明确失败原因（搜索失败 / 加载失败），绝不假装成功
    var assrtError by remember { mutableStateOf("") }
    var assrtLoadError by remember { mutableStateOf("") }
    var assrtFailedResult by remember { mutableStateOf<AssrtSubtitleService.AssrtResult?>(null) }

    // Gesture feedback HUD
    var gestureKind by remember { mutableStateOf(GestureOverlayKind.NONE) }
    var gestureText by remember { mutableStateOf("") }
    var gesturePercent by remember { mutableFloatStateOf(0f) }

    // Dynamic HTTP header holder + Call.Factory so ExoPlayer seamlessly handles Quark, 115, and WebDAV (Digest/Range/pinning)
    val activeStreamHeaders = remember { AtomicReference<Map<String, String>>(quark.playerHeaders()) }
    val defaultPlayerOkHttp = remember {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .addInterceptor { chain ->
                val b = chain.request().newBuilder()
                for ((k, v) in activeStreamHeaders.get()) {
                    if (v.isNotBlank()) b.header(k, v)
                }
                chain.proceed(b.build())
            }
            .build()
    }
    val webDavHttpClients = remember { mutableMapOf<String, OkHttpClient>() }
    val embyHttpClients = remember { mutableMapOf<String, OkHttpClient>() }
    var dynamicSubtitles by remember(currentFid) { mutableStateOf<List<SubtitleTrack>>(emptyList()) }
    val activeCallFactory = remember { AtomicReference<okhttp3.Call.Factory>(defaultPlayerOkHttp) }

    fun clearNonFatalPanel() {
        panelTitle = ""
        panelMessage = ""
        panelShowTranscodeBtn = false
        panelIsDecodeFailure = false
        fallbackState.panelAllowManualSoftware = false
    }

    fun resetPullRateMeters() {
        httpRateMeter.reset()
        LocalStreamProxy.resetActiveSpeedWindow()
    }

    fun recordDiagnosticEvent(record: PlaybackErrorRecord) {
        sessionErrorRecords = (sessionErrorRecords + record).takeLast(20)
        val logFile = java.io.File(activity.filesDir, PlaybackDiagnosticLog.LOG_FILE_NAME)
        scope.launch(Dispatchers.IO) {
            PlaybackDiagnosticLog.appendToRollingFile(logFile, record)
        }
    }

    fun currentRetrySummary(): String =
        "decode=$decodeRetryCount bufWait=$bufferWaitRetryAttempt orig=$originalDirectRetryCount keepOrig=$keepOriginalRetryAttempt other=$otherRetryCount"

    fun isMeasurableHttpPullSource(): Boolean =
        PlaybackErrorClassifier.isMeasurablePullSource(currentProvider)

    fun currentPullSpeedMbpsOrNull(): Double? {
        if (!isMeasurableHttpPullSource()) return null
        // 走代理时仅读代理计量器，避免与 TransferListener 回环流量重复统计
        return if (usingProxyForActive) LocalStreamProxy.currentSpeedMbps else httpRateMeter.mbps()
    }

    fun estimateMediaAverageBps(durMsOverride: Long = 0L): Long {
        val file = currentFile
        val dur = durMsOverride.takeIf { it > 0L } ?: durationMs
        if (file != null && file.size > 0L && dur > 0L) {
            return file.size * 8L * 1000L / dur
        }
        val vb = activeVariant?.bitrate ?: 0L
        if (vb >= 100_000L) return vb
        return 0L
    }

    fun unregisterActiveProxy() {
        activeProxyUrlRef.getAndSet(null)?.let { LocalStreamProxy.unregisterStream(it) }
        usingProxyForActive = false
    }

    fun buildExoMediaItem(variant: VideoVariant, resolvedUrl: String = variant.url): Media3Item {
        val builder = Media3Item.Builder().setUri(resolvedUrl)
        PlaybackFallbackEngine.resolveExplicitMimeType(variant, resolvedUrl)?.let {
            builder.setMimeType(it)
        }
        return builder.build()
    }

    fun applyHeadersForVariant(variant: VideoVariant?, provider: String) {
        val davId = parseWebDavRecordId(provider)
        val smbId = parseSmbRecordId(provider)
        val eId = parseEmbyRecordId(provider)
        when {
            eId != null -> {
                activeStreamHeaders.set(emptyMap())
                val embyClient = embyHttpClients.getOrPut(eId) {
                    emby.buildStreamingOkHttpClient(eId)
                }
                activeCallFactory.set(embyClient)
            }
            smbId != null -> {
                activeStreamHeaders.set(emptyMap())
            }
            davId != null -> {
                activeStreamHeaders.set(emptyMap())
                val davClient = webDavHttpClients.getOrPut(davId) {
                    webDav.buildStreamingOkHttpClient(davId)
                }
                activeCallFactory.set(davClient)
            }
            provider.equals("115", ignoreCase = true) -> {
                activeCallFactory.set(defaultPlayerOkHttp)
                activeStreamHeaders.set(net115.playerHeaders(variant))
            }
            else -> {
                activeCallFactory.set(defaultPlayerOkHttp)
                activeStreamHeaders.set(quark.playerHeaders(variant))
            }
        }
    }

    val isQuarkProvider = embyRecordId == null && smbRecordId == null && webDavRecordId == null && !is115

    fun resolvePlayableUrlAndHeaders(variant: VideoVariant, provider: String, file: MediaFile?): String {
        unregisterActiveProxy()
        val bufPlan = PlayerBufferConfig.resolvePlanForCacheDir(
            requestedTierId = store.prefs.bufferTier,
            cacheDir = context.cacheDir
        )
        fallbackState.resolvedBufferPlan = bufPlan
        if (!fallbackState.bufferDowngradeToastShown && !bufPlan.downgradeNotice.isNullOrBlank()) {
            fallbackState.bufferDowngradeToastShown = true
            subStatusToast = bufPlan.downgradeNotice.orEmpty()
        }

        val isQuarkOrig = isQuarkProvider && QuarkStreamSelector.isOriginalVariant(variant)
        val quarkMode = QuarkOriginalMode.normalize(store.config.quarkOriginalMode)
        val shouldProxyQuark = isQuarkOrig && quarkMode != QuarkOriginalMode.OFF && store.prefs.quarkProxyEnabled

        // 磁盘预缓存仅覆盖夸克原画 + 115 原画；Emby / WebDAV / SMB 保持直连与现有降级不动
        val is115Orig = provider.equals("115", ignoreCase = true) &&
            variant.resolution.equals("original", ignoreCase = true) &&
            !variant.isTranscode
        val shouldProxy115 = is115Orig && bufPlan.effectiveDiskBudgetBytes > 0L

        if (!shouldProxyQuark && !shouldProxy115) {
            applyHeadersForVariant(variant, provider)
            return variant.url
        }

        val extSnap = file?.ext?.ifBlank { "mkv" } ?: "mkv"
        val sizeSnap = if (variant.size > 0L) variant.size else (file?.size ?: 0L)
        return if (shouldProxyQuark) {
            val fidSnap = file?.fid.orEmpty().ifBlank { currentFid }
            val refreshCb: (suspend () -> Pair<String, String>?)? = if (fidSnap.isNotBlank()) {
                {
                    runCatching {
                        val url = quark.getDownloadUrl(fidSnap, force = true)
                        url to quark.cookie
                    }.getOrNull()
                }
            } else null
            runCatching {
                val proxyUrl = LocalStreamProxy.registerStream(
                    remoteUrl = variant.url,
                    cookie = quark.cookie,
                    userAgent = variant.userAgent.ifBlank { com.quarkbox.app.data.QuarkClient.PC_CLIENT_UA },
                    referer = variant.referer.ifBlank { "https://pan.quark.cn/" },
                    origin = "https://pan.quark.cn",
                    knownSize = sizeSnap,
                    ext = extSnap,
                    refreshAuth = refreshCb,
                    diskBudgetBytes = bufPlan.effectiveDiskBudgetBytes
                )
                activeProxyUrlRef.set(proxyUrl)
                usingProxyForActive = true
                // ExoPlayer 连 127.0.0.1 时不带 Cookie/UA/Referer，全部由代理注入
                activeCallFactory.set(defaultPlayerOkHttp)
                activeStreamHeaders.set(emptyMap())
                proxyUrl
            }.getOrElse {
                usingProxyForActive = false
                applyHeadersForVariant(variant, provider)
                subStatusToast = "原画分段加速启动失败，已回退单连接直连"
                variant.url
            }
        } else {
            val pickSnap = file?.pickCode?.ifBlank { currentPickCode } ?: currentPickCode.ifBlank { currentFid }
            val headers115 = net115.playerHeaders(variant)
            val cookie115 = headers115["Cookie"].orEmpty().ifBlank { variant.cookie }
            val ua115 = headers115["User-Agent"].orEmpty().ifBlank { variant.userAgent.ifBlank { com.quarkbox.app.data.QuarkClient.WEB_UA } }
            val referer115 = headers115["Referer"].orEmpty().ifBlank { variant.referer.ifBlank { "https://115.com/" } }
            val refreshCb115: (suspend () -> Pair<String, String>?)? = if (pickSnap.isNotBlank()) {
                {
                    runCatching {
                        val refreshed = net115.getPlayStream(pickSnap, "original", forceRefresh = true)
                        val orig = refreshed.all.firstOrNull { it.resolution.equals("original", ignoreCase = true) }
                            ?: refreshed.selected
                        val refreshedCookie = net115.playerHeaders(orig)["Cookie"].orEmpty().ifBlank { orig.cookie }
                        orig.url to refreshedCookie
                    }.getOrNull()
                }
            } else null
            runCatching {
                val proxyUrl = LocalStreamProxy.registerStream(
                    remoteUrl = variant.url,
                    cookie = cookie115,
                    userAgent = ua115,
                    referer = referer115,
                    origin = "https://115.com",
                    knownSize = sizeSnap,
                    ext = extSnap,
                    refreshAuth = refreshCb115,
                    diskBudgetBytes = bufPlan.effectiveDiskBudgetBytes
                )
                activeProxyUrlRef.set(proxyUrl)
                usingProxyForActive = true
                activeCallFactory.set(defaultPlayerOkHttp)
                activeStreamHeaders.set(emptyMap())
                proxyUrl
            }.getOrElse {
                usingProxyForActive = false
                applyHeadersForVariant(variant, provider)
                variant.url
            }
        }
    }

    fun extractFailedDecoderName(error: PlaybackException): String {
        var curr: Throwable? = error
        var depth = 0
        while (curr != null && depth < 6) {
            when (curr) {
                is MediaCodecDecoderException ->
                    curr.codecInfo?.name?.takeIf { it.isNotBlank() }?.let { return it }
                is MediaCodecRenderer.DecoderInitializationException ->
                    curr.codecInfo?.name?.takeIf { it.isNotBlank() }?.let { return it }
            }
            curr = curr.cause
            depth++
        }
        return videoDecoderName.orEmpty()
    }

    /** 逐档挑选下一条未尝试过的解码兜底流（夸克 4K→2K→1080P→720P 逐档降阶；Emby 低规格直连→主 HLS→安全 1080P HLS）。 */
    fun pickDecodeTranscodeFallback(variants: List<VideoVariant>): VideoVariant? =
        PlaybackFallbackEngine.pickNextDecodeFallback(
            variants = variants,
            triedUrls = triedFallbackUrls,
            currentVariant = activeVariant,
            isQuarkProvider = isQuarkProvider,
            isEmbyProvider = isEmby
        )

    /** 每个降级档位仅 toast 一次，不刷屏。 */
    fun showFallbackToastOnce(stage: PlaybackFallbackStage, message: String) {
        if (message.isBlank()) return
        if (fallbackState.lastFallbackToastStage != stage) {
            fallbackState.lastFallbackToastStage = stage
            subStatusToast = message
        }
    }

    fun resetFallbackLadderState() {
        fallbackState.resetLadder()
    }

    fun classifyPlaybackError(error: PlaybackException, formatSupport: FormatSupportKind): PlaybackErrorKind {
        if (formatSupport != FormatSupportKind.SUPPORTED) {
            return PlaybackErrorKind.UNSUPPORTED_FORMAT
        }
        when (error.errorCode) {
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ->
                return PlaybackErrorKind.UNSUPPORTED_FORMAT
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                return PlaybackErrorKind.CONTAINER_PARSE
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ->
                return PlaybackErrorKind.DECODE
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
            PlaybackException.ERROR_CODE_TIMEOUT ->
                return PlaybackErrorKind.NETWORK_LINK
        }
        var c: Throwable? = error.cause
        var depth = 0
        while (c != null && depth < 6) {
            if (c is HttpDataSource.InvalidResponseCodeException || c is IOException) {
                return PlaybackErrorKind.NETWORK_LINK
            }
            c = c.cause
            depth++
        }
        return PlaybackErrorKind.OTHER
    }

    suspend fun fetchStreamForCurrent(
        prefer: String,
        forceRefresh: Boolean,
        explicitManualResolution: String? = null
    ): PlayStreamInfo {
        return when {
            com.quarkbox.app.BuildConfig.DEBUG && currentProvider == "debug_http" -> {
                val primary = VideoVariant(
                    resolution = "4k",
                    url = currentFid,
                    width = 1920,
                    height = 1080,
                    bitrate = 18_500_000L,
                    customLabel = "4K 原画",
                    customBadge = "4K"
                )
                val v1080 = primary.copy(
                    resolution = "1080p",
                    bitrate = 8_200_000L,
                    customLabel = "1080P 超清",
                    customBadge = "1080P"
                )
                PlayStreamInfo(fid = currentFid, selected = primary, all = listOf(primary, v1080))
            }
            embyRecordId != null -> {
                embyReportScope.launch { runCatching { emby.flushPendingProgress(embyRecordId) } }
                val plan = emby.fetchPlaybackPlan(embyRecordId, currentFid)
                embyPlaySessionId = plan.playSessionId
                dynamicSubtitles = plan.serverSubtitles
                plan.streamInfo
            }
            smbRecordId != null -> smb.getPlayStream(
                recordId = smbRecordId,
                relativePath = currentFid,
                fileSize = currentFile?.size ?: 0L,
                format = currentFile?.ext.orEmpty()
            )
            webDavRecordId != null -> webDav.getPlayStream(
                recordId = webDavRecordId,
                relativePath = currentFid,
                fileSize = currentFile?.size ?: 0L,
                format = currentFile?.ext.orEmpty()
            )
            is115 -> net115.getPlayStream(currentPickCode.ifBlank { currentFid }, prefer, forceRefresh)
            else -> quark.getPlayStream(
                fid = currentFid,
                prefer = prefer,
                forceRefresh = forceRefresh,
                explicitManualResolution = explicitManualResolution
            )
        }
    }

    suspend fun downloadCloudSubtitle(sub: SubtitleTrack): java.io.File {
        val effProvider = sub.provider.ifBlank { currentProvider }
        return when {
            parseEmbyRecordId(effProvider) != null ->
                emby.downloadSubtitleToLocal(sub.copy(provider = effProvider))
            parseSmbRecordId(effProvider) != null ->
                smb.downloadSubtitleToLocal(sub.copy(provider = effProvider))
            parseWebDavRecordId(effProvider) != null ->
                webDav.downloadSubtitleToLocal(sub.copy(provider = effProvider))
            effProvider.equals("115", ignoreCase = true) ->
                net115.downloadSubtitleToLocal(sub)
            else ->
                quark.downloadSubtitleToLocal(sub)
        }
    }

    // Build ExoPlayer with routing DataSource (SMB via SmbDataSource + HTTP via dynamic OkHttpDataSource)
    val exoPlayer = remember {
        createCinemaExoPlayer(
            activity = activity,
            smb = smb,
            activeCallFactory = activeCallFactory,
            httpRateMeter = httpRateMeter,
            fallbackState = fallbackState,
            audioPassthroughState = audioPassthroughState
        )
    }

    fun applyPlaybackSpeed(newSpeed: Float, persistPref: Boolean = false) {
        val wasSpeedBypassed = audioPassthroughState.speedBypassedRef.get()
        val nextSpeedBypassed = abs(newSpeed - 1.0f) > 0.001f
        playbackSpeed = newSpeed
        if (persistPref) {
            store.updatePrefs { it.copy(defaultSpeed = newSpeed) }
        }
        audioPassthroughState.speedBypassedRef.set(nextSpeedBypassed)
        exoPlayer.playbackParameters = PlaybackParameters(newSpeed)
        val curAudioFmt = runCatching { exoPlayer.audioFormat }.getOrNull()
        val curAudioEnc = curAudioFmt?.sampleMimeType?.let { mime ->
            if (mime == MimeTypes.AUDIO_RAW) C.ENCODING_INVALID
            else MimeTypes.getEncoding(mime, curAudioFmt.codecs)
        } ?: C.ENCODING_INVALID
        val isEligibleCompressedTrack = audioPassthroughState.configuredPassthroughRef.get() ||
            (curAudioEnc in audioPassthroughState.plan.effectiveEncodings &&
                AudioPassthroughHelper.isCompressedPassthroughEncoding(curAudioEnc)) ||
            (curAudioEnc == AudioPassthroughHelper.ENC_E_AC3_JOC &&
                AudioPassthroughHelper.ENC_E_AC3 in audioPassthroughState.plan.effectiveEncodings)
        if (audioPassthroughState.plan.passthroughEnabled &&
            !audioPassthroughState.runtimeDisabledRef.get() &&
            wasSpeedBypassed != nextSpeedBypassed &&
            isEligibleCompressedTrack &&
            exoPlayer.playbackState != Player.STATE_IDLE
        ) {
            android.util.Log.i(
                AudioPassthroughHelper.LOG_TAG,
                "Speed changed to ${newSpeed}x -> reselecting audio renderer (passthroughAllowed=${!nextSpeedBypassed})"
            )
            val prevParams = exoPlayer.trackSelectionParameters
            exoPlayer.trackSelectionParameters = prevParams.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            exoPlayer.trackSelectionParameters = prevParams
            subStatusToast = if (nextSpeedBypassed) {
                "${newSpeed}× 倍速：已自动切换 PCM 软解"
            } else {
                "1.0× 常速：已恢复 HDMI 源码直通"
            }
        }
    }

    fun reportEmbyProgressNow(posMs: Long, isPaused: Boolean) {
        val recId = embyRecordId ?: return
        val fid = currentFid
        if (fid.isBlank()) return
        val msId = activeVariant?.mediaSourceId.orEmpty()
        val sessId = embyPlaySessionId
        embyReportScope.launch {
            runCatching {
                emby.reportPlaybackProgress(
                    recordId = recId,
                    embyItemId = fid,
                    mediaSourceId = msId,
                    playSessionId = sessId,
                    positionMs = posMs,
                    isPaused = isPaused
                )
            }
        }
    }

    fun reportEmbyStoppedNow(posMs: Long, force: Boolean = false) {
        val recId = embyRecordId ?: return
        val fid = currentFid
        if (fid.isBlank()) return
        if (!force && embyReportedStopForFid == fid) return
        embyReportedStopForFid = fid
        val msId = activeVariant?.mediaSourceId.orEmpty()
        val sessId = embyPlaySessionId
        embyReportScope.launch {
            runCatching {
                emby.reportPlaybackStopped(
                    recordId = recId,
                    embyItemId = fid,
                    mediaSourceId = msId,
                    playSessionId = sessId,
                    positionMs = posMs
                )
            }
        }
    }

    fun persistProgressNow(isStop: Boolean = false) {
        val item = mediaItem ?: return
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: durationMs
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (pos < 3000L && dur <= 0L) return
        val epLabel = if (item.isTv && currentFile != null) currentFile.displayEpisodeLabel(currentFileIndex) else ""
        store.saveProgress(
            WatchProgress(
                itemId = item.id,
                fid = currentFid,
                positionMs = pos,
                durationMs = dur,
                updatedAt = System.currentTimeMillis(),
                episodeLabel = epLabel,
                sourceId = if (embyRecordId != null) embySourceId(embyRecordId) else LOCAL_LIBRARY_SOURCE_ID
            )
        )
        if (isStop && embyRecordId != null) {
            reportEmbyStoppedNow(pos)
        }
    }

    fun switchToVariantInPlace(
        target: VideoVariant,
        toast: String,
        markDegraded: Boolean,
        resumeAtMs: Long
    ) {
        activeVariant = target
        degradedFromOriginalNotice = markDegraded
        keepOriginalRetryAttempt = 0
        keepOriginalToastShown = false
        bufferWaitRetryAttempt = 0
        otherRetryCount = 0
        clearNonFatalPanel()
        resetPullRateMeters()
        embeddedCaptionText = ""
        embeddedCaptionLines = emptyList()
        embeddedCaptionBitmaps = emptyList()
        fallbackState.markNewAttempt()
        val resolved = resolvePlayableUrlAndHeaders(target, currentProvider, currentFile)
        exoPlayer.setMediaItem(buildExoMediaItem(target, resolved))
        exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
        exoPlayer.prepare()
        if (resumeAtMs > 1000L) exoPlayer.seekTo(resumeAtMs)
        exoPlayer.playWhenReady = true
        if (toast.isNotBlank()) subStatusToast = toast
    }

    fun processPlaybackFailure(
        error: PlaybackException?,
        isTimeout: Boolean,
        timeoutDetail: String = ""
    ) {
        readyResetJob?.cancel()
        readyResetJob = null
        val curr = activeVariant
        val resumeAt = exoPlayer.currentPosition.coerceAtLeast(0L)

        // One-shot automatic PCM fallback when HDMI/HAL bitstream passthrough AudioTrack fails.
        if (!isTimeout && error != null) {
            val isAudioTrackFailure =
                error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
                    error.cause is AudioSink.InitializationException ||
                    error.cause is AudioSink.WriteException ||
                    error.cause is AudioSink.ConfigurationException
            if (isAudioTrackFailure &&
                audioPassthroughState.configuredPassthroughRef.get() &&
                !audioPassthroughState.runtimeDisabledRef.get()
            ) {
                val mimeTag = audioPassthroughState.configuredMimeRef.get().orEmpty().ifBlank { "audio" }
                val errChain = PlaybackDiagnosticLog.extractExceptionChain(error)
                val shortReason = "${error.errorCodeName} ($mimeTag)"
                audioPassthroughState.runtimeDisabledRef.set(true)
                audioPassthroughState.configuredPassthroughRef.set(false)
                audioPassthroughState.fallbackReason = shortReason
                audioPassthroughState.activeAudioTrackConfig = null
                fallbackState.recordTrailStep("音频直通失败($shortReason) → 回退 PCM 软解")
                android.util.Log.w(
                    AudioPassthroughHelper.LOG_TAG,
                    "Passthrough AudioTrack failed ($shortReason), auto-falling back to PCM: $errChain"
                )
                recordDiagnosticEvent(
                    PlaybackErrorRecord(
                        timestampMs = System.currentTimeMillis(),
                        sourceType = PlaybackDiagnosticLog.sourceTypeLabel(currentProvider, usingProxyForActive),
                        usingProxy = usingProxyForActive,
                        errorCode = error.errorCode,
                        errorCodeName = "AUDIO_PASSTHROUGH_FALLBACK",
                        errorKind = "AUDIO_PASSTHROUGH",
                        exceptionChain = errChain,
                        decisionName = "直通失败自动回退 PCM",
                        retrySummary = currentRetrySummary(),
                        bufferedAheadMs = (exoPlayer.bufferedPosition - exoPlayer.currentPosition).coerceAtLeast(0L),
                        positionMs = resumeAt,
                        mediaName = currentFile?.name ?: displayTitle
                    )
                )
                subStatusToast = "音频直通失败，已自动回退 PCM 软解"
                buffering = true
                fallbackState.markNewAttempt()
                val gen = ++loadGeneration
                scope.launch {
                    delay(150L)
                    if (gen != loadGeneration) return@launch
                    exoPlayer.prepare()
                    if (resumeAt > 1000L) exoPlayer.seekTo(resumeAt)
                    exoPlayer.playWhenReady = true
                }
                return
            }
        }

        val quarkMode = QuarkOriginalMode.normalize(store.config.quarkOriginalMode)
        val exoErr = error as? ExoPlaybackException
        val rendererFmtSupport = exoErr?.takeIf { it.type == ExoPlaybackException.TYPE_RENDERER }?.rendererFormatSupport
        val fullErrText = if (error != null) {
            buildString {
                append(error.message.orEmpty())
                error.cause?.message?.let { append(' ').append(it) }
            }
        } else {
            timeoutDetail
        }
        val formatSupport = if (isTimeout) {
            FormatSupportKind.SUPPORTED
        } else {
            PlaybackErrorClassifier.detectFormatSupport(rendererFmtSupport, fullErrText)
        }
        val allowStarvation = !isTimeout && error != null && PlaybackErrorClassifier.isStarvationEligible(
            errorCode = error.errorCode,
            formatSupport = formatSupport,
            decodingFailedErrorCode = PlaybackException.ERROR_CODE_DECODING_FAILED
        )
        val kind = if (isTimeout) {
            PlaybackErrorKind.STAGE_TIMEOUT
        } else {
            classifyPlaybackError(error!!, formatSupport)
        }
        val failedFmt = exoErr?.rendererFormat ?: runCatching { exoPlayer.videoFormat }.getOrNull()
        val trackVideoFmts = runCatching {
            exoPlayer.currentTracks.groups
                .filter { it.type == C.TRACK_TYPE_VIDEO }
                .flatMap { g -> (0 until g.length).map { g.getTrackFormat(it) } }
        }.getOrDefault(emptyList())
        val detectedDvProfile = listOfNotNull(
            DolbyVisionProfileDetector.detect(failedFmt?.codecs, failedFmt?.sampleMimeType)
                .takeIf { it != DolbyVisionProfile.NONE },
            trackVideoFmts.firstNotNullOfOrNull { f ->
                DolbyVisionProfileDetector.detect(f.codecs, f.sampleMimeType)
                    .takeIf { it != DolbyVisionProfile.NONE }
            },
            fallbackState.activeDolbyVisionProfile.takeIf { it != DolbyVisionProfile.NONE },
            DolbyVisionProfileDetector.detect(fallbackState.lastSourceVideoCodecs, fallbackState.lastSourceVideoMime)
                .takeIf { it != DolbyVisionProfile.NONE }
        ).firstOrNull() ?: DolbyVisionProfile.NONE
        if (detectedDvProfile != DolbyVisionProfile.NONE && fallbackState.activeDolbyVisionProfile == DolbyVisionProfile.NONE) {
            fallbackState.activeDolbyVisionProfile = detectedDvProfile
        }
        val effWidth = failedFmt?.width?.takeIf { it > 0 }
            ?: fallbackState.lastSourceVideoWidth.takeIf { it > 0 }
            ?: curr?.width ?: 0
        val effHeight = failedFmt?.height?.takeIf { it > 0 }
            ?: fallbackState.lastSourceVideoHeight.takeIf { it > 0 }
            ?: curr?.height ?: 0
        val formatSpec = failedFmt?.let {
            PlaybackDiagnosticLog.formatVideoSpec(
                it.codecs ?: fallbackState.lastSourceVideoCodecs,
                it.sampleMimeType ?: fallbackState.lastSourceVideoMime,
                effWidth,
                effHeight
            )
        }.orEmpty().ifBlank {
            PlaybackDiagnosticLog.formatVideoSpec(
                fallbackState.lastSourceVideoCodecs,
                fallbackState.lastSourceVideoMime,
                effWidth,
                effHeight
            )
        }
        val failedDecoder = error?.let { extractFailedDecoderName(it) } ?: videoDecoderName.orEmpty()
        val failedOnHevcForDv = fallbackState.fallbackStage == PlaybackFallbackStage.DV_NATIVE &&
            DolbyVisionProfileDetector.supportsHdr10BaseLayer(detectedDvProfile) &&
            (
                DolbyVisionProfileDetector.isHevcDecoderName(failedDecoder) ||
                    (fallbackState.videoCodecErrorOccurred && !DolbyVisionProfileDetector.isDolbyVisionDecoderName(failedDecoder))
            )

        if (fallbackState.lastBufferWaitPosMs >= 0L && abs(resumeAt - fallbackState.lastBufferWaitPosMs) > 1_000L) {
            fallbackState.consecutiveBufferWaitCount = 0
        }

        val isQuarkOrig = isQuarkProvider && curr != null && QuarkStreamSelector.isOriginalVariant(curr)
        val isDecodeOrFormatError = kind == PlaybackErrorKind.UNSUPPORTED_FORMAT ||
            kind == PlaybackErrorKind.DECODE ||
            kind == PlaybackErrorKind.CONTAINER_PARSE ||
            kind == PlaybackErrorKind.STAGE_TIMEOUT
        val decodeTranscodeCandidate = pickDecodeTranscodeFallback(streamInfo?.all.orEmpty())
        val networkTranscodeCandidate = streamInfo?.all.orEmpty()
            .filter { it.url !in triedFallbackUrls }
            .let { list -> QuarkStreamSelector.pickTranscodeFallback(list, store.prefs.preferredResolution) }
        val effectiveTranscodeCandidate = if (isDecodeOrFormatError) {
            decodeTranscodeCandidate
        } else {
            networkTranscodeCandidate
        }
        val aheadMs = (exoPlayer.bufferedPosition - exoPlayer.currentPosition).coerceAtLeast(0L)
        val pullMeasurable = isMeasurableHttpPullSource()
        val pullBps = if (pullMeasurable) {
            (currentPullSpeedMbpsOrNull() ?: 0.0).let { (it * 1_000_000.0).toLong() }
        } else {
            0L
        }
        val mediaBps = estimateMediaAverageBps(exoPlayer.duration.coerceAtLeast(0L))
        val causeTag = error?.cause?.let { PlaybackDiagnosticLog.conciseCauseClass(it) }.orEmpty()
        val errorCodeName = if (isTimeout) "STAGE_TIMEOUT" else (error?.errorCodeName ?: "UNKNOWN")
        val reasonSummary = when {
            isTimeout -> timeoutDetail.ifBlank { "起播超时未出画面" }
            causeTag.isNotBlank() && !errorCodeName.contains(causeTag, ignoreCase = true) ->
                "$errorCodeName · $causeTag"
            else -> errorCodeName
        }
        val devCaps = AndroidDeviceVideoCapabilityProbe.probe()
        val effMime = (failedFmt?.sampleMimeType ?: fallbackState.lastSourceVideoMime).orEmpty().lowercase()
        val hasSwDecoder = when {
            effMime == MimeTypes.VIDEO_H264 -> devCaps.hasSoftwareAvcDecoder || !devCaps.probeSucceeded
            else -> devCaps.hasSoftwareHevcDecoder || !devCaps.probeSucceeded
        }
        val canTryAutoSw = !fallbackState.softwareFallbackAttempted &&
            hasSwDecoder &&
            PlaybackFallbackEngine.isEligibleForAutoSoftwareDecode(effWidth, effHeight)
        val trailSummary = PlaybackFallbackEngine.formatFallbackTrail(fallbackState.fallbackTrail)

        val decision = PlaybackErrorClassifier.decide(
            ErrorDecisionInput(
                kind = kind,
                isQuarkOriginal = isQuarkOrig,
                quarkOriginalMode = quarkMode,
                originalDirectRetryCount = originalDirectRetryCount,
                decodeRetryCount = decodeRetryCount,
                containerRebuildRetried = containerRebuildRetried,
                hasTranscodeFallback = effectiveTranscodeCandidate != null,
                streamListForceRefreshed = streamListForceRefreshedOnError || (!isQuarkProvider && !isEmby),
                bufferedAheadMs = aheadMs,
                pullBps = pullBps,
                mediaBps = mediaBps,
                pullRateMeasurable = pullMeasurable,
                usingProxy = usingProxyForActive,
                reasonDetail = reasonSummary,
                keepOriginalRetryAttempt = keepOriginalRetryAttempt,
                bufferWaitRetryAttempt = bufferWaitRetryAttempt,
                otherRetryCount = otherRetryCount,
                formatSupport = formatSupport,
                allowStarvationBufferWait = allowStarvation,
                consecutiveBufferWaitCount = fallbackState.consecutiveBufferWaitCount,
                failedDecoderName = failedDecoder,
                formatSpecSummary = formatSpec,
                fallbackStage = fallbackState.fallbackStage,
                dolbyVisionProfile = detectedDvProfile,
                failedOnHevcFallbackForDv = failedOnHevcForDv,
                precheckApplied = fallbackState.precheckApplied,
                nativeLevel1Tried = fallbackState.nativeLevel1Tried,
                canTryAutoSoftwareFallback = canTryAutoSw,
                softwareFallbackAttempted = fallbackState.softwareFallbackAttempted,
                fallbackTrailSummary = trailSummary
            )
        )

        recordDiagnosticEvent(
            PlaybackErrorRecord(
                timestampMs = System.currentTimeMillis(),
                sourceType = PlaybackDiagnosticLog.sourceTypeLabel(currentProvider, usingProxyForActive),
                usingProxy = usingProxyForActive,
                errorCode = error?.errorCode ?: -408,
                errorCodeName = errorCodeName,
                errorKind = "${kind.name}${if (formatSupport != FormatSupportKind.SUPPORTED) "/${formatSupport.name}" else ""}",
                exceptionChain = if (isTimeout) timeoutDetail else PlaybackDiagnosticLog.extractExceptionChain(error),
                decisionName = PlaybackDiagnosticLog.describeDecision(decision),
                retrySummary = "${currentRetrySummary()} samePosBuf=${fallbackState.consecutiveBufferWaitCount}",
                bufferedAheadMs = aheadMs,
                positionMs = resumeAt,
                mediaName = currentFile?.name ?: displayTitle
            )
        )

        fun closeOverlaysForError() {
            mediaInfoOpen = false
            if (activeDrawer != DrawerType.NONE) activeDrawer = DrawerType.NONE
        }

        fun scheduleKeepOriginalRetry(targetPosMs: Long) {
            buffering = true
            if (!keepOriginalToastShown) {
                keepOriginalToastShown = true
                subStatusToast = "原画直链暂时受阻且无可用转码流，保留原画继续缓冲…"
            }
            val nextAttempt = ++keepOriginalRetryAttempt
            val waitMs = PlaybackErrorClassifier.keepOriginalRetryDelayMs(nextAttempt)
            val gen = ++loadGeneration
            val proxyUrlSnap = activeProxyUrlRef.get()
            scope.launch {
                delay(waitMs)
                if (gen != loadGeneration || curr == null) return@launch
                if (usingProxyForActive && !proxyUrlSnap.isNullOrBlank()) {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            LocalStreamProxy.refreshStreamAuth(proxyUrlSnap)
                        }
                    }
                }
                if (gen != loadGeneration) return@launch
                fallbackState.markNewAttempt()
                exoPlayer.prepare()
                if (targetPosMs > 1000L) exoPlayer.seekTo(targetPosMs)
                exoPlayer.playWhenReady = true
            }
        }

        when (decision) {
            is ErrorDecision.RollbackPrecheckToNative -> {
                buffering = true
                fallbackState.recordTrailStep("预判档失败($reasonSummary) → 回退原画硬解")
                fallbackState.precheckRolledBack = true
                fallbackState.precheckApplied = false
                fallbackState.nativeLevel1Tried = true
                fallbackState.hdr10FallbackActiveRef.set(false)
                fallbackState.resetDecoderOverrides()
                fallbackState.fallbackStage = PlaybackFallbackStage.DV_NATIVE
                decodeRetryCount = 0
                bufferWaitRetryAttempt = 0
                fallbackState.resetBufferWait()
                fallbackState.fallbackStatusNote = "预判回退：恢复第 1 级原画硬解"
                fallbackState.pendingSuccessToast = "预判回退，已恢复原画硬解播放"
                val origVariant = streamInfo?.all?.firstOrNull { !it.isTranscode }
                if (curr != null && curr.isTranscode && origVariant != null) {
                    triedFallbackUrls.add(curr.url)
                    switchToVariantInPlace(
                        target = origVariant,
                        toast = "正在尝试原画硬解…",
                        markDegraded = false,
                        resumeAtMs = resumeAt
                    )
                } else {
                    fallbackState.markNewAttempt()
                    subStatusToast = "正在尝试原画硬解…"
                    val gen = ++loadGeneration
                    scope.launch {
                        delay(decision.delayMs)
                        if (gen != loadGeneration || curr == null) return@launch
                        exoPlayer.stop()
                        exoPlayer.prepare()
                        if (resumeAt > 1000L) exoPlayer.seekTo(resumeAt)
                        exoPlayer.playWhenReady = true
                    }
                }
            }

            is ErrorDecision.FallbackToHdr10BaseLayer -> {
                buffering = true
                fallbackState.recordTrailStep("第1级失败($reasonSummary) → 第2级 HDR10")
                fallbackState.hdr10FallbackActiveRef.set(true)
                fallbackState.fallbackStage = PlaybackFallbackStage.HDR10_BASE_LAYER
                decodeRetryCount = 0
                bufferWaitRetryAttempt = 0
                fallbackState.resetBufferWait()
                fallbackState.fallbackStatusNote = "第 2 级：HDR10 基础层（HEVC + RPU 过滤）"
                fallbackState.pendingSuccessToast = "杜比视界不兼容，已降级 HDR10 播放"
                fallbackState.markNewAttempt()
                subStatusToast = "正在尝试兼容播放…"
                val gen = ++loadGeneration
                scope.launch {
                    delay(decision.delayMs)
                    if (gen != loadGeneration || curr == null) return@launch
                    exoPlayer.stop()
                    exoPlayer.prepare()
                    if (resumeAt > 1000L) exoPlayer.seekTo(resumeAt)
                    exoPlayer.playWhenReady = true
                }
            }

            is ErrorDecision.FallbackToSoftwareDecoder -> {
                buffering = true
                fallbackState.recordTrailStep("硬解失败($reasonSummary) → 软解兜底")
                fallbackState.hdr10FallbackActiveRef.set(false)
                fallbackState.softwareFallbackAttempted = true
                if (decision.failedDecoderName.isNotBlank()) {
                    fallbackState.excludedVideoDecodersRef.set(
                        fallbackState.excludedVideoDecodersRef.get() + decision.failedDecoderName
                    )
                }
                fallbackState.forceSoftwareOnlyVideoRef.set(true)
                fallbackState.fallbackStage = PlaybackFallbackStage.SOFTWARE_DECODE
                decodeRetryCount = 0
                bufferWaitRetryAttempt = 0
                fallbackState.resetBufferWait()
                fallbackState.fallbackStatusNote = "软解兜底（≤1080P）"
                fallbackState.pendingSuccessToast = "已切换至软件解码播放"
                fallbackState.markNewAttempt()
                subStatusToast = "正在尝试软件解码…"
                val gen = ++loadGeneration
                scope.launch {
                    delay(decision.delayMs)
                    if (gen != loadGeneration || curr == null) return@launch
                    exoPlayer.stop()
                    exoPlayer.prepare()
                    if (resumeAt > 1000L) exoPlayer.seekTo(resumeAt)
                    exoPlayer.playWhenReady = true
                }
            }

            is ErrorDecision.BufferAndWait -> {
                buffering = true
                bufferWaitRetryAttempt++
                fallbackState.consecutiveBufferWaitCount++
                fallbackState.lastBufferWaitPosMs = resumeAt
                if (decision.showStarvationHint) {
                    subStatusToast = "供数不足，正在缓冲等待数据…"
                }
                val gen = ++loadGeneration
                val proxyUrlSnap = activeProxyUrlRef.get()
                scope.launch {
                    delay(decision.delayMs)
                    if (gen != loadGeneration || curr == null) return@launch
                    if (decision.refreshAuthFirst && usingProxyForActive && !proxyUrlSnap.isNullOrBlank()) {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                LocalStreamProxy.refreshStreamAuth(proxyUrlSnap)
                            }
                        }
                    }
                    if (gen != loadGeneration) return@launch
                    exoPlayer.prepare()
                    if (resumeAt > 1000L) exoPlayer.seekTo(resumeAt)
                    exoPlayer.playWhenReady = true
                }
            }

            is ErrorDecision.RetryOriginalDirect -> {
                val gen = ++loadGeneration
                scope.launch {
                    var attempt = decision.attempt
                    while (attempt <= PlaybackErrorClassifier.MAX_ORIGINAL_DIRECT_RETRIES) {
                        originalDirectRetryCount = attempt
                        subStatusToast = "原画直链异常，原地刷新重试中（$attempt/${PlaybackErrorClassifier.MAX_ORIGINAL_DIRECT_RETRIES}）…"
                        delay(PlaybackErrorClassifier.originalDirectRetryDelayMs(attempt))
                        if (gen != loadGeneration) return@launch
                        val fresh = runCatching {
                            fetchStreamForCurrent(
                                prefer = store.prefs.preferredResolution,
                                forceRefresh = true,
                                explicitManualResolution = "original"
                            )
                        }.getOrNull()
                        if (gen != loadGeneration) return@launch
                        val freshOrig = fresh?.all?.firstOrNull { QuarkStreamSelector.isOriginalVariant(it) }
                        if (fresh != null && freshOrig != null) {
                            streamInfo = fresh
                            switchToVariantInPlace(
                                target = freshOrig,
                                toast = "原画直链已刷新，正在恢复播放（$attempt/${PlaybackErrorClassifier.MAX_ORIGINAL_DIRECT_RETRIES}）",
                                markDegraded = false,
                                resumeAtMs = resumeAt
                            )
                            return@launch
                        }
                        attempt++
                    }
                    if (gen != loadGeneration) return@launch
                    if (quarkMode == QuarkOriginalMode.ONLY) {
                        closeOverlaysForError()
                        panelTitle = "直链不可用"
                        panelMessage = "原画直链重试失败（$errorCodeName）。当前为「仅原画直连」模式，未自动降级转码"
                        panelPrimaryLabel = "重试"
                        panelShowTranscodeBtn = false
                        panelIsDecodeFailure = false
                        panelResumePosMs = resumeAt
                        return@launch
                    }
                    val freshAll = if (!streamListForceRefreshedOnError && currentFid.isNotBlank()) {
                        streamListForceRefreshedOnError = true
                        runCatching { fetchStreamForCurrent(store.prefs.preferredResolution, forceRefresh = true) }
                            .getOrNull()?.also { streamInfo = it }?.all.orEmpty()
                    } else streamInfo?.all.orEmpty()
                    if (gen != loadGeneration) return@launch
                    val fb = QuarkStreamSelector.pickTranscodeFallback(
                        variants = freshAll.filter { it.url !in triedFallbackUrls },
                        preferredResolution = store.prefs.preferredResolution
                    )
                    if (fb != null) {
                        switchToVariantInPlace(
                            target = fb,
                            toast = "原画直链不可用，已降级为转码流（${fb.label}）",
                            markDegraded = true,
                            resumeAtMs = resumeAt
                        )
                    } else if (curr != null) {
                        scheduleKeepOriginalRetry(resumeAt)
                    }
                }
            }

            is ErrorDecision.DegradeToTranscode -> {
                if (curr != null) triedFallbackUrls.add(curr.url)
                val fb = if (decision.fromDecodeFailure) {
                    decodeTranscodeCandidate
                } else {
                    networkTranscodeCandidate
                }
                if (fb != null) {
                    if (decision.fromDecodeFailure) {
                        val fromTag = when (fallbackState.fallbackStage) {
                            PlaybackFallbackStage.HDR10_BASE_LAYER -> "第2级 HDR10"
                            PlaybackFallbackStage.TRANSCODE -> curr?.label ?: "转码档"
                            else -> "第1级原画"
                        }
                        fallbackState.recordTrailStep("${fromTag}失败($reasonSummary) → ${fb.label}")
                        fallbackState.hdr10FallbackActiveRef.set(false)
                        fallbackState.resetDecoderOverrides()
                        fallbackState.fallbackStage = PlaybackFallbackStage.TRANSCODE
                        decodeRetryCount = 0
                        bufferWaitRetryAttempt = 0
                        fallbackState.resetBufferWait()
                        fallbackState.fallbackStatusNote = "第 3 级：转码流（${fb.label}）"
                        val baseMsg = decision.toastMessage.ifBlank { "硬件解码不兼容，已降级转码播放" }
                        fallbackState.pendingSuccessToast = "$baseMsg（${fb.label}）"
                        switchToVariantInPlace(
                            target = fb,
                            toast = "正在尝试 ${fb.label} 兼容播放…",
                            markDegraded = isQuarkOrig,
                            resumeAtMs = resumeAt
                        )
                    } else {
                        val toastMsg = if (isQuarkOrig) {
                            "原画直链不可用，已降级为转码流（${fb.label}）"
                        } else {
                            "播放链接不可用，已切换备用流"
                        }
                        switchToVariantInPlace(
                            target = fb,
                            toast = toastMsg,
                            markDegraded = isQuarkOrig,
                            resumeAtMs = resumeAt
                        )
                    }
                }
            }

            is ErrorDecision.RefreshStreamListForFallback -> {
                streamListForceRefreshedOnError = true
                val gen = ++loadGeneration
                scope.launch {
                    if (webDavRecordId != null) webDavHttpClients.remove(webDavRecordId)
                    if (embyRecordId != null) embyHttpClients.remove(embyRecordId)
                    val fresh = runCatching {
                        fetchStreamForCurrent(store.prefs.preferredResolution, forceRefresh = true)
                    }.getOrNull()
                    if (gen != loadGeneration) return@launch
                    if (decision.fromDecodeFailure) {
                        if (fresh != null) streamInfo = fresh
                        val fb = pickDecodeTranscodeFallback(fresh?.all ?: streamInfo?.all.orEmpty())
                        if (fb != null && fb.url != curr?.url) {
                            if (curr != null) triedFallbackUrls.add(curr.url)
                            fallbackState.recordTrailStep("刷新流列表 → ${fb.label}")
                            fallbackState.hdr10FallbackActiveRef.set(false)
                            fallbackState.resetDecoderOverrides()
                            fallbackState.fallbackStage = PlaybackFallbackStage.TRANSCODE
                            decodeRetryCount = 0
                            bufferWaitRetryAttempt = 0
                            fallbackState.resetBufferWait()
                            fallbackState.fallbackStatusNote = "第 3 级：转码流（${fb.label}）"
                            fallbackState.pendingSuccessToast = "硬件解码不兼容，已降级转码播放（${fb.label}）"
                            switchToVariantInPlace(
                                target = fb,
                                toast = "正在尝试 ${fb.label} 兼容播放…",
                                markDegraded = isQuarkOrig,
                                resumeAtMs = resumeAt
                            )
                        } else if (canTryAutoSw) {
                            fallbackState.recordTrailStep("无转码流(≤1080P) → 软解兜底")
                            fallbackState.hdr10FallbackActiveRef.set(false)
                            fallbackState.softwareFallbackAttempted = true
                            fallbackState.forceSoftwareOnlyVideoRef.set(true)
                            fallbackState.fallbackStage = PlaybackFallbackStage.SOFTWARE_DECODE
                            fallbackState.fallbackStatusNote = "软解兜底（≤1080P）"
                            fallbackState.pendingSuccessToast = "已切换至软件解码播放"
                            fallbackState.markNewAttempt()
                            subStatusToast = "正在尝试软件解码…"
                            exoPlayer.stop()
                            exoPlayer.prepare()
                            if (resumeAt > 1000L) exoPlayer.seekTo(resumeAt)
                            exoPlayer.playWhenReady = true
                        } else {
                            closeOverlaysForError()
                            fallbackState.fallbackStage = PlaybackFallbackStage.DIAGNOSTIC_PANEL
                            val stageLabel = decision.stuckStageHint.ifBlank { "第 1 级（硬解失败）" }
                            fallbackState.recordTrailStep("停在$stageLabel")
                            val detail = formatSpec.ifBlank { reasonSummary }
                            val trailLine = PlaybackFallbackEngine.formatFallbackTrail(fallbackState.fallbackTrail)
                                .takeIf { it.isNotBlank() }?.let { "\n轨迹：$it" }.orEmpty()
                            panelTitle = "解码失败"
                            panelMessage = "卡在$stageLabel（$detail），无可用转码流$trailLine"
                            panelPrimaryLabel = "重试原画"
                            panelShowTranscodeBtn = false
                            fallbackState.panelAllowManualSoftware = !fallbackState.softwareFallbackAttempted
                            panelIsDecodeFailure = true
                            panelResumePosMs = resumeAt
                        }
                        return@launch
                    }
                    if (fresh != null) {
                        streamInfo = fresh
                        val fb = if (isQuarkOrig) {
                            QuarkStreamSelector.pickTranscodeFallback(
                                fresh.all.filter { it.url !in triedFallbackUrls },
                                store.prefs.preferredResolution
                            )
                        } else fresh.selected
                        if (fb != null && (fb.url != curr?.url || !isQuarkOrig)) {
                            val toastMsg = when {
                                fb.isTranscode && isQuarkOrig -> "原画直链不可用，已降级为转码流（${fb.label}）"
                                !isQuarkOrig -> "播放链接不可用，已切换备用流"
                                else -> "播放链接已自动刷新"
                            }
                            switchToVariantInPlace(
                                target = fb,
                                toast = toastMsg,
                                markDegraded = isQuarkOrig && fb.isTranscode,
                                resumeAtMs = resumeAt
                            )
                            return@launch
                        }
                    }
                    scheduleKeepOriginalRetry(resumeAt)
                }
            }

            is ErrorDecision.KeepOriginalAndBuffer -> {
                scheduleKeepOriginalRetry(resumeAt)
            }

            is ErrorDecision.RebuildProxyAndRetry -> {
                containerRebuildRetried = true
                val gen = ++loadGeneration
                subStatusToast = "容器解析异常，重建会话重试中…"
                scope.launch {
                    delay(decision.delayMs)
                    if (gen != loadGeneration || curr == null) return@launch
                    fallbackState.markNewAttempt()
                    val resolved = resolvePlayableUrlAndHeaders(curr, currentProvider, currentFile)
                    exoPlayer.setMediaItem(buildExoMediaItem(curr, resolved))
                    exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
                    exoPlayer.prepare()
                    if (resumeAt > 1000L) exoPlayer.seekTo(resumeAt)
                    exoPlayer.playWhenReady = true
                }
            }

            is ErrorDecision.RetryDecodeInPlace -> {
                decodeRetryCount = decision.attempt
                val gen = ++loadGeneration
                subStatusToast = "解码异常，原地重新缓冲（${decision.attempt}/${PlaybackErrorClassifier.MAX_DECODE_FAILURES_BEFORE_PANEL}）…"
                scope.launch {
                    delay(decision.delayMs)
                    if (gen != loadGeneration) return@launch
                    fallbackState.markNewAttempt()
                    exoPlayer.prepare()
                    if (resumeAt > 1000L) exoPlayer.seekTo(resumeAt)
                    exoPlayer.playWhenReady = true
                }
            }

            is ErrorDecision.RetryOtherInPlace -> {
                otherRetryCount = decision.attempt
                val gen = ++loadGeneration
                subStatusToast = "播放异常，原地重试中（${decision.attempt}/${PlaybackErrorClassifier.MAX_OTHER_RETRIES}）…"
                scope.launch {
                    delay(decision.delayMs)
                    if (gen != loadGeneration) return@launch
                    fallbackState.markNewAttempt()
                    exoPlayer.prepare()
                    if (resumeAt > 1000L) exoPlayer.seekTo(resumeAt)
                    exoPlayer.playWhenReady = true
                }
            }

            is ErrorDecision.ShowLinkUnavailablePanel -> {
                closeOverlaysForError()
                panelTitle = decision.title
                panelMessage = decision.message
                panelPrimaryLabel = "重试"
                panelShowTranscodeBtn = false
                fallbackState.panelAllowManualSoftware = false
                panelIsDecodeFailure = false
                panelResumePosMs = resumeAt
            }

            is ErrorDecision.ShowDecodeFailurePanel -> {
                closeOverlaysForError()
                fallbackState.fallbackStage = PlaybackFallbackStage.DIAGNOSTIC_PANEL
                if (decision.stuckStage.isNotBlank()) {
                    fallbackState.recordTrailStep("停在${decision.stuckStage}")
                }
                panelTitle = decision.title
                panelMessage = decision.message
                panelPrimaryLabel = if (decision.allowSwitchTranscode) "重试" else "重试原画"
                panelShowTranscodeBtn = decision.allowSwitchTranscode
                fallbackState.panelAllowManualSoftware = decision.allowManualSoftwareFallback
                panelIsDecodeFailure = true
                panelResumePosMs = resumeAt
                if (decision.needForceRefreshTranscodes && currentFid.isNotBlank()) {
                    streamListForceRefreshedOnError = true
                    val gen = loadGeneration
                    scope.launch {
                        val fresh = runCatching {
                            fetchStreamForCurrent(store.prefs.preferredResolution, forceRefresh = true)
                        }.getOrNull()
                        if (gen != loadGeneration || panelTitle.isBlank()) return@launch
                        if (fresh != null) streamInfo = fresh
                        val fb = pickDecodeTranscodeFallback(fresh?.all ?: streamInfo?.all.orEmpty())
                        if (fb != null) {
                            panelShowTranscodeBtn = true
                            panelPrimaryLabel = "重试"
                            if (!panelMessage.contains("切换转码")) {
                                panelMessage = "${panelMessage.trimEnd('。')}，可点击「切换转码播放」手动切换"
                            }
                        } else {
                            panelShowTranscodeBtn = false
                            panelPrimaryLabel = "重试原画"
                            if (!panelMessage.contains("无可用转码流")) {
                                panelMessage = "${panelMessage.trimEnd('。')}，无可用转码流"
                            }
                        }
                    }
                }
            }
        }
    }

    DisposableEffect(exoPlayer) {
        onBindPlayer(exoPlayer) { persistProgressNow(isStop = true) }
        fun tryApplyFormatPrecheck(
            mimeType: String?,
            codecs: String?,
            width: Int,
            height: Int,
            trackSupportUnsupported: Boolean
        ) {
            if (fallbackState.fallbackStage != PlaybackFallbackStage.DV_NATIVE) return
            if (fallbackState.precheckApplied || fallbackState.precheckRolledBack || fallbackState.firstFrameRenderedForAttempt) return
            val curr = activeVariant
            val isQuarkOrig = isQuarkProvider && curr != null && QuarkStreamSelector.isOriginalVariant(curr)
            val quarkMode = QuarkOriginalMode.normalize(store.config.quarkOriginalMode)
            val nextTranscode = pickDecodeTranscodeFallback(streamInfo?.all.orEmpty())
            val pre = PlaybackFallbackEngine.evaluateTrackPrecheck(
                mimeType = mimeType,
                codecs = codecs,
                width = width,
                height = height,
                trackSupportUnsupported = trackSupportUnsupported,
                capabilities = AndroidDeviceVideoCapabilityProbe.probe(),
                isQuarkOriginal = isQuarkOrig,
                quarkOriginalMode = quarkMode,
                hasTranscodeFallback = nextTranscode != null,
                precheckDisabledForSession = fallbackState.precheckRolledBack
            )
            val posNow = exoPlayer.currentPosition.coerceAtLeast(0L)
            when (pre) {
                is PrecheckDecision.StartHdr10BaseLayer -> {
                    fallbackState.precheckApplied = true
                    fallbackState.nativeLevel1Tried = false
                    fallbackState.hdr10FallbackActiveRef.set(true)
                    fallbackState.fallbackStage = PlaybackFallbackStage.HDR10_BASE_LAYER
                    fallbackState.fallbackStatusNote = "第 2 级：HDR10 基础层（能力预判直达）"
                    fallbackState.pendingSuccessToast =
                        "设备不支持${DolbyVisionProfileDetector.profileDisplayLabel(pre.profile)}，已降级 HDR10 播放"
                    fallbackState.recordTrailStep(pre.reason)
                    fallbackState.markNewAttempt()
                    subStatusToast = "正在尝试兼容播放…"
                    val gen = ++loadGeneration
                    scope.launch {
                        delay(80L)
                        if (gen != loadGeneration) return@launch
                        exoPlayer.stop()
                        exoPlayer.prepare()
                        if (posNow > 1000L) exoPlayer.seekTo(posNow)
                        exoPlayer.playWhenReady = true
                    }
                }
                is PrecheckDecision.StartTranscode -> {
                    if (nextTranscode != null) {
                        if (curr != null) triedFallbackUrls.add(curr.url)
                        fallbackState.precheckApplied = true
                        fallbackState.nativeLevel1Tried = false
                        fallbackState.fallbackStage = PlaybackFallbackStage.TRANSCODE
                        fallbackState.fallbackStatusNote = "第 3 级：转码流（预判直达 · ${nextTranscode.label}）"
                        fallbackState.pendingSuccessToast =
                            if (pre.profile == DolbyVisionProfile.PROFILE_5) {
                                "杜比视界 Profile 5 无基础层，已降级转码播放（${nextTranscode.label}）"
                            } else {
                                "设备不支持当前视频格式，已直切转码播放（${nextTranscode.label}）"
                            }
                        fallbackState.recordTrailStep("${pre.reason} → ${nextTranscode.label}")
                        val gen = ++loadGeneration
                        scope.launch {
                            delay(80L)
                            if (gen != loadGeneration) return@launch
                            switchToVariantInPlace(
                                target = nextTranscode,
                                toast = "正在尝试 ${nextTranscode.label} 兼容播放…",
                                markDegraded = isQuarkOrig,
                                resumeAtMs = posNow
                            )
                        }
                    }
                }
                is PrecheckDecision.StartSoftwareDecode -> {
                    fallbackState.precheckApplied = true
                    fallbackState.nativeLevel1Tried = false
                    fallbackState.hdr10FallbackActiveRef.set(false)
                    fallbackState.forceSoftwareOnlyVideoRef.set(true)
                    fallbackState.softwareFallbackAttempted = true
                    fallbackState.fallbackStage = PlaybackFallbackStage.SOFTWARE_DECODE
                    fallbackState.fallbackStatusNote = "软件解码（能力预判直达）"
                    fallbackState.pendingSuccessToast = "设备硬解不支持，已自动切至软件解码"
                    fallbackState.recordTrailStep(pre.reason)
                    fallbackState.markNewAttempt()
                    subStatusToast = "正在尝试软件解码…"
                    val gen = ++loadGeneration
                    scope.launch {
                        delay(80L)
                        if (gen != loadGeneration) return@launch
                        exoPlayer.stop()
                        exoPlayer.prepare()
                        if (posNow > 1000L) exoPlayer.seekTo(posNow)
                        exoPlayer.playWhenReady = true
                    }
                }
                PrecheckDecision.None -> Unit
            }
        }

        // 3.6 媒体信息：捕获实际使用的音视频解码器名、原始视频格式、首帧渲染确认与能力预判
        val analytics = object : AnalyticsListener {
            override fun onVideoInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: androidx.media3.common.Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
            ) {
                if (format.width > 0) fallbackState.lastSourceVideoWidth = format.width
                if (format.height > 0) fallbackState.lastSourceVideoHeight = format.height
                if (fallbackState.fallbackStage == PlaybackFallbackStage.DV_NATIVE) {
                    val detected = DolbyVisionProfileDetector.detect(format.codecs, format.sampleMimeType)
                    if (detected != DolbyVisionProfile.NONE) {
                        fallbackState.activeDolbyVisionProfile = detected
                    }
                    if (!format.codecs.isNullOrBlank()) fallbackState.lastSourceVideoCodecs = format.codecs
                    if (!format.sampleMimeType.isNullOrBlank()) fallbackState.lastSourceVideoMime = format.sampleMimeType

                    tryApplyFormatPrecheck(
                        mimeType = format.sampleMimeType,
                        codecs = format.codecs,
                        width = format.width,
                        height = format.height,
                        trackSupportUnsupported = false
                    )
                }
            }

            override fun onRenderedFirstFrame(
                eventTime: AnalyticsListener.EventTime,
                output: Any,
                renderTimeMs: Long
            ) {
                if (!fallbackState.firstFrameRenderedForAttempt) {
                    fallbackState.firstFrameRenderedForAttempt = true
                    fallbackState.clearSlowNetworkPrompt()
                    fallbackState.pendingSuccessToast?.takeIf { it.isNotBlank() }?.let { msg ->
                        subStatusToast = msg
                        fallbackState.pendingSuccessToast = null
                    }
                    if (fallbackState.fallbackStage != PlaybackFallbackStage.DV_NATIVE || fallbackState.precheckRolledBack) {
                        val landedLabel = when (fallbackState.fallbackStage) {
                            PlaybackFallbackStage.HDR10_BASE_LAYER -> "HDR10 基础层"
                            PlaybackFallbackStage.TRANSCODE -> activeVariant?.label ?: "转码流"
                            PlaybackFallbackStage.SOFTWARE_DECODE -> "软解"
                            else -> "原画硬解"
                        }
                        fallbackState.recordTrailStep("首帧成功（$landedLabel）")
                        val item = mediaItem
                        if (item?.isTv == true) {
                            fallbackState.seriesSessionHint = SeriesSessionFallbackHint(
                                seriesKey = item.id,
                                preferredStage = fallbackState.fallbackStage,
                                transcodeResolution = activeVariant?.resolution
                                    ?.takeIf { fallbackState.fallbackStage == PlaybackFallbackStage.TRANSCODE },
                                disablePrecheck = fallbackState.precheckRolledBack
                            )
                        }
                    }
                }
            }

            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                elapsedRealtimeMs: Long,
                initializationDurationMs: Long
            ) {
                videoDecoderName = decoderName
                fallbackState.videoDecoderInitCount += 1
            }

            override fun onVideoCodecError(
                eventTime: AnalyticsListener.EventTime,
                videoCodecError: Exception
            ) {
                fallbackState.videoCodecErrorOccurred = true
                recordDiagnosticEvent(
                    PlaybackErrorRecord(
                        timestampMs = System.currentTimeMillis(),
                        sourceType = PlaybackDiagnosticLog.sourceTypeLabel(currentProvider, usingProxyForActive),
                        usingProxy = usingProxyForActive,
                        errorCode = PlaybackException.ERROR_CODE_DECODING_FAILED,
                        errorCodeName = "VIDEO_CODEC_ERROR",
                        errorKind = "DECODE",
                        exceptionChain = PlaybackDiagnosticLog.extractExceptionChain(videoCodecError),
                        decisionName = "解码异常事件",
                        retrySummary = currentRetrySummary(),
                        bufferedAheadMs = (exoPlayer.bufferedPosition - exoPlayer.currentPosition).coerceAtLeast(0L),
                        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                        mediaName = currentFile?.name ?: displayTitle
                    )
                )
            }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                elapsedRealtimeMs: Long,
                initializationDurationMs: Long
            ) {
                audioDecoderName = decoderName
                android.util.Log.i(
                    AudioPassthroughHelper.LOG_TAG,
                    "onAudioDecoderInitialized: decoder=$decoderName"
                )
            }

            override fun onAudioTrackInitialized(
                eventTime: AnalyticsListener.EventTime,
                audioTrackConfig: AudioSink.AudioTrackConfig
            ) {
                audioPassthroughState.activeAudioTrackConfig = audioTrackConfig
                val isPassthrough = AudioPassthroughHelper.isCompressedPassthroughEncoding(audioTrackConfig.encoding)
                if (isPassthrough) {
                    audioDecoderName = null
                }
                android.util.Log.i(
                    AudioPassthroughHelper.LOG_TAG,
                    "onAudioTrackInitialized: passthrough=$isPassthrough " +
                        "encoding=${AudioPassthroughHelper.encodingShortName(audioTrackConfig.encoding)}(${audioTrackConfig.encoding}) " +
                        "ch=${AudioPassthroughHelper.formatChannelConfigLabel(audioTrackConfig.channelConfig)}(0x${Integer.toHexString(audioTrackConfig.channelConfig)}) " +
                        "sr=${audioTrackConfig.sampleRate} offload=${audioTrackConfig.offload} " +
                        "tunneling=${audioTrackConfig.tunneling} buf=${audioTrackConfig.bufferSize}"
                )
            }

            override fun onAudioSinkError(
                eventTime: AnalyticsListener.EventTime,
                audioSinkError: Exception
            ) {
                android.util.Log.w(
                    AudioPassthroughHelper.LOG_TAG,
                    "onAudioSinkError: passthroughConfigured=${audioPassthroughState.configuredPassthroughRef.get()} " +
                        "err=${PlaybackDiagnosticLog.extractExceptionChain(audioSinkError)}"
                )
            }

            // onDroppedVideoFrames 给的是该时段丢帧增量，必须累加
            override fun onDroppedVideoFrames(
                eventTime: AnalyticsListener.EventTime,
                droppedFrames: Int,
                elapsedMs: Long
            ) {
                if (droppedFrames > 0) droppedVideoFrames += droppedFrames.toLong()
            }
        }
        exoPlayer.addAnalyticsListener(analytics)
        fun updateReadyResetTimer() {
            if (exoPlayer.playbackState == Player.STATE_READY && exoPlayer.isPlaying) {
                if (readyResetJob == null || readyResetJob?.isActive != true) {
                    readyResetJob = scope.launch {
                        delay(PlaybackErrorClassifier.READY_RESET_PLAYING_MS)
                        if (exoPlayer.playbackState == Player.STATE_READY && exoPlayer.isPlaying) {
                            originalDirectRetryCount = 0
                            decodeRetryCount = 0
                            otherRetryCount = 0
                            keepOriginalRetryAttempt = 0
                            keepOriginalToastShown = false
                            bufferWaitRetryAttempt = 0
                            fallbackState.resetBufferWait()
                            containerRebuildRetried = false
                            streamListForceRefreshedOnError = false
                        }
                    }
                }
            } else {
                readyResetJob?.cancel()
                readyResetJob = null
            }
        }
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                updateReadyResetTimer()
                if (!playing && usingProxyForActive) {
                    // 暂停时继续后台预载滑动窗口直至窗口满即停
                    LocalStreamProxy.ensurePrefetchRunning(activeProxyUrlRef.get())
                }
                if (!playing && embyRecordId != null && exoPlayer.playbackState == Player.STATE_READY) {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    if (pos > 3_000L) reportEmbyProgressNow(pos, isPaused = true)
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                updateReadyResetTimer()
                if (state == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    embeddedTracksReady = true
                    val recId = embyRecordId
                    val fid = currentFid
                    if (recId != null && fid.isNotBlank() && embyReportedStartForFid != fid) {
                        embyReportedStartForFid = fid
                        embyReportedStopForFid = ""
                        val startPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                        val msId = activeVariant?.mediaSourceId.orEmpty()
                        val sessId = embyPlaySessionId
                        embyReportScope.launch {
                            runCatching {
                                emby.reportPlaybackStart(
                                    recordId = recId,
                                    embyItemId = fid,
                                    mediaSourceId = msId,
                                    playSessionId = sessId,
                                    positionMs = startPos
                                )
                            }
                        }
                    }
                }
                if (state == Player.STATE_ENDED) {
                    unregisterActiveProxy()
                    persistProgressNow(isStop = true)
                    if (mediaItem?.isTv == true && store.prefs.autoPlayNext && nextEpisodeFile() != null) {
                        nextEpCountdown = 5
                    } else {
                        controlsVisible = true
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                // 轨道发现即预检：DV / AV1 / HEVC 10-bit 等已知不支持格式直接跳过，不等出帧超时
                if (fallbackState.fallbackStage == PlaybackFallbackStage.DV_NATIVE &&
                    !fallbackState.precheckApplied &&
                    !fallbackState.precheckRolledBack &&
                    !fallbackState.firstFrameRenderedForAttempt
                ) {
                    val videoGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                    for (vg in videoGroups) {
                        for (tIdx in 0 until vg.length) {
                            val fmt = vg.getTrackFormat(tIdx)
                            if (fmt.width > 0) fallbackState.lastSourceVideoWidth = fmt.width
                            if (fmt.height > 0) fallbackState.lastSourceVideoHeight = fmt.height
                            if (!fmt.codecs.isNullOrBlank()) fallbackState.lastSourceVideoCodecs = fmt.codecs
                            if (!fmt.sampleMimeType.isNullOrBlank()) fallbackState.lastSourceVideoMime = fmt.sampleMimeType
                            val dv = DolbyVisionProfileDetector.detect(fmt.codecs, fmt.sampleMimeType)
                            if (dv != DolbyVisionProfile.NONE) fallbackState.activeDolbyVisionProfile = dv
                            val support = runCatching { vg.getTrackSupport(tIdx) }.getOrDefault(C.FORMAT_HANDLED)
                            val unsupported = support == C.FORMAT_EXCEEDS_CAPABILITIES ||
                                support == C.FORMAT_UNSUPPORTED_SUBTYPE ||
                                support == C.FORMAT_UNSUPPORTED_TYPE
                            tryApplyFormatPrecheck(
                                mimeType = fmt.sampleMimeType,
                                codecs = fmt.codecs,
                                width = fmt.width,
                                height = fmt.height,
                                trackSupportUnsupported = unsupported
                            )
                            if (fallbackState.precheckApplied) break
                        }
                        if (fallbackState.precheckApplied) break
                    }
                }
                val audios = ArrayList<EmbeddedTrackOption>()
                val subs = ArrayList<EmbeddedTrackOption>()
                var selectedSubOpt: EmbeddedTrackOption? = null
                tracks.groups.forEachIndexed { gIdx, group ->
                    when (group.type) {
                        C.TRACK_TYPE_AUDIO -> {
                            for (tIdx in 0 until group.length) {
                                val fmt = group.getTrackFormat(tIdx)
                                val supported = runCatching { group.isTrackSupported(tIdx) }.getOrDefault(true)
                                val lbl = AudioTrackLabelHelper.formatTrackLabel(
                                    AudioTrackLabelHelper.AudioTrackMeta(
                                        label = fmt.label,
                                        language = fmt.language,
                                        codecs = fmt.codecs,
                                        sampleMimeType = fmt.sampleMimeType,
                                        channelCount = fmt.channelCount,
                                        sampleRate = fmt.sampleRate,
                                        bitrate = fmt.bitrate,
                                        supported = supported
                                    ),
                                    fallbackIndex = audios.size
                                )
                                val id = "a_${gIdx}_$tIdx"
                                audios.add(EmbeddedTrackOption(id, lbl, gIdx, tIdx, group, supported = supported))
                                if (group.isTrackSelected(tIdx)) activeAudioId = id
                            }
                        }
                        C.TRACK_TYPE_TEXT -> {
                            for (tIdx in 0 until group.length) {
                                val fmt = group.getTrackFormat(tIdx)
                                // H7：同语言多条字幕要能区分——只用真实字段：轨道标题(label)、
                                // 语言脚本(zh-Hans/zh-Hant)、格式(SRT/ASS/PGS)；都没有时退回真实轨道序号
                                val langRaw = fmt.language.orEmpty()
                                val parts = ArrayList<String>()
                                fmt.label?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
                                subtitleLanguageLabel(langRaw, fmt.label)?.let { parts.add(it) }
                                parseSubtitleFormatLabel(fmt.sampleMimeType)?.let { parts.add(it) }
                                val lbl = parts.joinToString(" · ")
                                    .ifBlank { "内封字幕 ${subs.size + 1}" }
                                val opt = EmbeddedTrackOption(
                                    id = "emb_${gIdx}_$tIdx",
                                    label = lbl,
                                    groupIndex = gIdx,
                                    trackIndex = tIdx,
                                    group = group,
                                    sampleMimeType = fmt.sampleMimeType
                                )
                                subs.add(opt)
                                if (group.isTrackSelected(tIdx)) selectedSubOpt = opt
                            }
                        }
                    }
                }
                val disambiguatedAudioLabels = AudioTrackLabelHelper.disambiguateLabels(audios.map { it.label })
                val finalAudios = audios.mapIndexed { idx, opt -> opt.copy(label = disambiguatedAudioLabels[idx]) }
                embeddedAudioTracks = finalAudios
                // H7：同名字幕轨（典型：两条 ZH）补真实序号，否则列表里无法区分
                val labelCounts = subs.groupingBy { it.label }.eachCount()
                embeddedSubTracks = if (labelCounts.values.any { it > 1 }) {
                    val seen = HashMap<String, Int>()
                    subs.map { o ->
                        val n = (seen[o.label] ?: 0) + 1
                        seen[o.label] = n
                        if ((labelCounts[o.label] ?: 0) > 1) o.copy(label = "${o.label} · 轨 $n") else o
                    }
                } else {
                    subs
                }

                // Restore manually preferred audio track after resolution switch if present
                if (preferredAudioLabel.isNotBlank()) {
                    val matchedAudio = finalAudios.firstOrNull { it.label == preferredAudioLabel }
                    if (matchedAudio != null && matchedAudio.id != activeAudioId) {
                        activeAudioId = matchedAudio.id
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .setOverrideForType(TrackSelectionOverride(matchedAudio.group.mediaTrackGroup, matchedAudio.trackIndex))
                            .build()
                    }
                }

                // Keep subtitle state consistent across initial load & resolution switches
                embeddedTracksReady = true
                val savedSub = store.getSubtitleSelection(subSelectionKey)
                val suppressEmbeddedAuto = savedSub != null &&
                    savedSub.tier != SubtitleTier.EMBEDDED &&
                    !userManualSubInSession
                when {
                    activeSubId == "off" || externalCues.isNotEmpty() || suppressEmbeddedAuto -> {
                        if (!exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)) {
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                        }
                        embeddedCaptionText = ""
                        embeddedCaptionLines = emptyList()
                        embeddedCaptionBitmaps = emptyList()
                    }
                    activeSubId == "auto" && embeddedSubTracks.isNotEmpty() -> {
                        val pick = if (preferredEmbeddedSubLabel.isNotBlank()) {
                            embeddedSubTracks.firstOrNull { it.label == preferredEmbeddedSubLabel }
                        } else if (savedSub?.tier == SubtitleTier.EMBEDDED) {
                            embeddedSubTracks.firstOrNull { it.id == savedSub.trackId }
                                ?: savedSub.label.takeIf { it.isNotBlank() }?.let { lbl ->
                                    embeddedSubTracks.firstOrNull { it.label == lbl }
                                }
                        } else null
                        val best = pick ?: SubtitleArbitrator.pickBestEmbedded(
                            embeddedSubTracks.map { EmbeddedSubCandidate(it.id, it.label, selectedSubOpt?.id == it.id) }
                        )?.let { cand -> embeddedSubTracks.firstOrNull { it.id == cand.id } }
                            ?: selectedSubOpt
                            ?: embeddedSubTracks.first()
                        activeSubId = best.id
                        activeSubtitleTier = SubtitleTier.EMBEDDED
                        preferredEmbeddedSubLabel = best.label
                        embeddedTrackDetectedBilingual = false
                        if (selectedSubOpt?.id != best.id) {
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setSelectUndeterminedTextLanguage(true)
                                .setOverrideForType(TrackSelectionOverride(best.group.mediaTrackGroup, best.trackIndex))
                                .build()
                        }
                    }
                }
            }

            override fun onCues(cueGroup: CueGroup) {
                if (activeSubId != "off" && externalCues.isEmpty() && (activeSubId.startsWith("emb_") || activeSubId == "auto")) {
                    val parsedLines = cueGroup.cues.flatMapIndexed { cueIdx, cue ->
                        val posY = if (cue.line != Cue.DIMEN_UNSET && cue.lineType == Cue.LINE_TYPE_FRACTION && cue.line < 0.7f) {
                            cue.line.coerceIn(0.05f, 0.95f)
                        } else null
                        val posX = if (cue.position != Cue.DIMEN_UNSET && kotlin.math.abs(cue.position - 0.5f) > 0.12f) {
                            cue.position.coerceIn(0.05f, 0.95f)
                        } else if (posY != null) 0.5f else null
                        val isPositionedEffect = posY != null || posX != null
                        val fallbackSize = cue.textSize.takeIf { it != Cue.DIMEN_UNSET && it > 0f }
                        cue.text?.let {
                            BilingualSubtitleHelper.extractLinesFromCharSequence(
                                cs = it,
                                isEffect = isPositionedEffect,
                                cueIndex = cueIdx,
                                fallbackFontSize = fallbackSize,
                                posXFrac = posX,
                                posYFrac = posY
                            )
                        }.orEmpty()
                    }
                    embeddedCaptionLines = parsedLines
                    embeddedCaptionText = parsedLines.joinToString("\n") { it.text }
                    embeddedCaptionBitmaps = cueGroup.cues.mapNotNull { it.bitmap }
                    val embMime = embeddedSubTracks.firstOrNull { it.id == activeSubId }?.sampleMimeType
                    if (!BilingualSubtitleHelper.isBitmapMimeType(embMime) &&
                        embeddedCaptionBitmaps.isEmpty() &&
                        BilingualSubtitleHelper.canTreatNormalLinesAsBilingual(parsedLines.filter { !it.isEffect })
                    ) {
                        embeddedTrackDetectedBilingual = true
                    }
                } else {
                    embeddedCaptionLines = emptyList()
                    embeddedCaptionText = ""
                    embeddedCaptionBitmaps = emptyList()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                processPlaybackFailure(error = error, isTimeout = false)
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            readyResetJob?.cancel()
            readyResetJob = null
            unregisterActiveProxy()
            persistProgressNow(isStop = true)
            exoPlayer.removeAnalyticsListener(analytics)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Local subtitle SAF picker (Zero permissions, Zero root!)
    val localSubLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val bytes = activity.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching
                val name = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "本地字幕.srt" } ?: "本地字幕.srt"
                val decoded = SubtitleDecoder.decodeBytes(bytes)
                val extHint = name.substringAfterLast('.', "srt")
                val isAss = SubtitleDecoder.isAssFormat(decoded, extHint)
                val cues = SubtitleDecoder.parseCues(decoded, extHint)
                if (cues.isNotEmpty()) {
                    localSubTracks = localSubTracks + LocalSubtitleEntry(name, cues, isAss)
                    externalCues = cues
                    externalSubIsAss = isAss
                    embeddedCaptionText = ""
                    embeddedCaptionLines = emptyList()
                    embeddedCaptionBitmaps = emptyList()
                    embeddedTrackDetectedBilingual = false
                    activeSubId = "local:$name"
                    activeSubtitleTier = SubtitleTier.EXTERNAL
                    userManualSubInSession = true
                    onlineTimelineWarning = null
                    timelineWarningDismissed = false
                    store.saveSubtitleSelection(
                        subSelectionKey,
                        SavedSubtitleSelection(SubtitleTier.EXTERNAL, "local:$name", name)
                    )
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                    subStatusToast = "已加载本地字幕：$name（${cues.size} 条）"
                } else {
                    subStatusToast = "字幕文件未解析到有效时间轴"
                }
            }.onFailure {
                subStatusToast = "读取本地字幕失败：${it.message}"
            }
        }
    }

    // Load stream + auto-match cloud subtitle whenever currentFid or retryToken changes
    LaunchedEffect(currentFid, retryToken) {
        if (currentFid.isBlank()) {
            errorMsg = "缺少视频文件 ID"
            loadingStream = false
            return@LaunchedEffect
        }
        loadingStream = true
        errorMsg = ""
        nextEpCountdown = -1
        externalCues = emptyList()
        externalSubIsAss = false
        embeddedCaptionText = ""
        embeddedCaptionLines = emptyList()
        embeddedCaptionBitmaps = emptyList()
        embeddedTrackDetectedBilingual = false
        activeSubId = "auto"
        activeSubtitleTier = SubtitleTier.NONE
        embeddedTracksReady = false
        onlineSearchDoneForFid = false
        userManualSubInSession = false
        lastArbitratedKey = ""
        triedAssrtIds = emptySet()
        onlineTimelineWarning = null
        timelineWarningDismissed = false
        preferredEmbeddedSubLabel = ""
        embyReportedStartForFid = ""
        embyReportedStopForFid = ""
        triedFallbackUrls.clear()
        refreshedOnError = false
        originalDirectRetryCount = 0
        decodeRetryCount = 0
        otherRetryCount = 0
        keepOriginalRetryAttempt = 0
        keepOriginalToastShown = false
        bufferWaitRetryAttempt = 0
        containerRebuildRetried = false
        streamListForceRefreshedOnError = false
        readyResetJob?.cancel()
        readyResetJob = null
        droppedVideoFrames = 0L
        sessionErrorRecords = emptyList()
        mediaInfoOpenedFromError = false
        advancedInfoExpanded = false
        val preservedHint = fallbackState.seriesSessionHint?.takeIf {
            mediaItem?.isTv == true && it.seriesKey == mediaItem.id && retryToken == 0
        }
        fallbackState.resetSession()
        audioPassthroughState.resetForEpisode(playbackSpeed)
        audioDecoderName = null
        fallbackState.seriesSessionHint = preservedHint
        clearNonFatalPanel()
        resetPullRateMeters()
        unregisterActiveProxy()
        degradedFromOriginalNotice = false
        val gen = ++loadGeneration

        try {
            val info = fetchStreamForCurrent(
                prefer = store.prefs.preferredResolution,
                forceRefresh = retryToken > 0
            )
            if (gen != loadGeneration) return@LaunchedEffect
            streamInfo = info
            var initialVariant = info.selected
            if (preservedHint != null) {
                fallbackState.precheckRolledBack = preservedHint.disablePrecheck
                when (preservedHint.preferredStage) {
                    PlaybackFallbackStage.HDR10_BASE_LAYER -> {
                        fallbackState.hdr10FallbackActiveRef.set(true)
                        fallbackState.fallbackStage = PlaybackFallbackStage.HDR10_BASE_LAYER
                        fallbackState.fallbackStatusNote = "第 2 级：HDR10 基础层（同剧集沿用）"
                        fallbackState.recordTrailStep("同剧集沿用 → 第2级 HDR10")
                    }
                    PlaybackFallbackStage.TRANSCODE -> {
                        val matched = preservedHint.transcodeResolution?.let { res ->
                            info.all.firstOrNull { it.resolution.equals(res, ignoreCase = true) }
                        }
                        if (matched != null) {
                            initialVariant = matched
                            fallbackState.fallbackStage = PlaybackFallbackStage.TRANSCODE
                            fallbackState.fallbackStatusNote = "第 3 级：转码流（同剧集沿用 · ${matched.label}）"
                            fallbackState.recordTrailStep("同剧集沿用 → ${matched.label}")
                        }
                    }
                    PlaybackFallbackStage.SOFTWARE_DECODE -> {
                        fallbackState.forceSoftwareOnlyVideoRef.set(true)
                        fallbackState.softwareFallbackAttempted = true
                        fallbackState.fallbackStage = PlaybackFallbackStage.SOFTWARE_DECODE
                        fallbackState.fallbackStatusNote = "软解兜底（同剧集沿用）"
                        fallbackState.recordTrailStep("同剧集沿用 → 软解")
                    }
                    else -> Unit
                }
            }
            activeVariant = initialVariant
            degradedFromOriginalNotice = info.degradedFromOriginal ||
                (initialVariant.isTranscode && !info.selected.isTranscode)
            if (info.degradedFromOriginal) {
                subStatusToast = "原画直链不可用，已降级为转码流（${initialVariant.label}）"
            }
            val resolvedUrl = resolvePlayableUrlAndHeaders(initialVariant, currentProvider, currentFile)
            fallbackState.markNewAttempt()

            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setPreferredTextLanguages("zh", "chi", "zho", "zh-CN", "zh-Hans", "zh-Hant", "cmn", "en")
                .setSelectUndeterminedTextLanguage(true)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .build()
            exoPlayer.setMediaItem(buildExoMediaItem(initialVariant, resolvedUrl))
            exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
            exoPlayer.prepare()

            // Async lightweight MKV chapter probe for Quark / SMB / WebDAV / 115 (never blocks playback startup)
            if (!isEmby) {
                val chapterVariant = info.all.firstOrNull { !it.isTranscode } ?: initialVariant
                val chapterCacheKey = "$currentProvider|$currentFid"
                val cachedChapters = MkvChapterCache.get(chapterCacheKey)
                if (cachedChapters != null) {
                    fallbackState.containerChapters = cachedChapters
                    android.util.Log.i(
                        "MkvChapter",
                        "cache hit provider=${PlaybackDiagnosticLog.sourceTypeLabel(currentProvider, false)} count=${cachedChapters.size}"
                    )
                } else if (!chapterVariant.isTranscode) {
                    val fileNameSnap = currentFile?.name
                    val extSnap = currentFile?.ext
                    val formatSnap = chapterVariant.format
                    val smbIdSnap = smbRecordId
                    val davIdSnap = webDavRecordId
                    val is115Snap = is115
                    val fidSnap = currentFid
                    val providerSnap = currentProvider
                    scope.launch(Dispatchers.IO) {
                        val startedAt = android.os.SystemClock.elapsedRealtime()
                        val res = runCatching {
                            kotlinx.coroutines.withTimeoutOrNull(8_000L) {
                                when {
                                    smbIdSnap != null -> MkvChapterLoader.probeSmb(
                                        smbClient = smb,
                                        recordId = smbIdSnap,
                                        relativePath = fidSnap,
                                        fileName = fileNameSnap,
                                        ext = extSnap
                                    )
                                    davIdSnap != null -> MkvChapterLoader.probeHttpRange(
                                        url = chapterVariant.url,
                                        headers = emptyMap(),
                                        customClient = webDavHttpClients.getOrPut(davIdSnap) {
                                            webDav.buildStreamingOkHttpClient(davIdSnap)
                                        },
                                        fileName = fileNameSnap,
                                        ext = extSnap,
                                        format = formatSnap
                                    )
                                    is115Snap -> MkvChapterLoader.probeHttpRange(
                                        url = chapterVariant.url,
                                        headers = net115.playerHeaders(chapterVariant),
                                        fileName = fileNameSnap,
                                        ext = extSnap,
                                        format = formatSnap
                                    )
                                    else -> MkvChapterLoader.probeHttpRange(
                                        url = chapterVariant.url,
                                        headers = quark.playerHeaders(chapterVariant),
                                        fileName = fileNameSnap,
                                        ext = extSnap,
                                        format = formatSnap
                                    )
                                }
                            }
                        }.getOrNull()
                        val elapsed = android.os.SystemClock.elapsedRealtime() - startedAt
                        val parsedChapters = res?.chapters.orEmpty()
                        MkvChapterCache.put(chapterCacheKey, parsedChapters)
                        android.util.Log.i(
                            "MkvChapter",
                            "probe done provider=${PlaybackDiagnosticLog.sourceTypeLabel(providerSnap, false)} " +
                                "source=${res?.source ?: "timeout_or_error"} reads=${res?.readCount ?: 0} " +
                                "count=${parsedChapters.size} elapsedMs=$elapsed"
                        )
                        withContext(Dispatchers.Main) {
                            if (gen == loadGeneration) {
                                fallbackState.containerChapters = parsedChapters
                            }
                        }
                    }
                }
            }

            // Restore watch progress (for Emby, reconcile local progress.json vs server UserData.PlaybackPositionTicks)
            val saved = mediaItem?.let { store.getProgress(it.id) }
            val localMatch = saved?.takeIf { it.fid == currentFid }
            val resumeTargetMs = if (embyRecordId != null) {
                val remote = runCatching { emby.fetchItemDetail(embyRecordId, currentFid) }.getOrNull()
                val effDur = maxOf(remote?.runtimeMs ?: 0L, localMatch?.durationMs ?: 0L)
                EmbyProgressReconciler.pickResumePositionMs(
                    localPosMs = localMatch?.positionMs ?: 0L,
                    localUpdatedAt = localMatch?.updatedAt ?: 0L,
                    localCompleted = localMatch?.isCompleted == true,
                    serverPosMs = remote?.playbackPositionMs ?: 0L,
                    serverLastPlayedAt = remote?.lastPlayedAt ?: 0L,
                    durationMs = effDur
                )
            } else {
                if (localMatch != null && localMatch.positionMs > 10_000L && !localMatch.isCompleted) {
                    localMatch.positionMs
                } else 0L
            }
            if (resumeTargetMs > 10_000L) {
                exoPlayer.seekTo(resumeTargetMs)
                resumeBannerText = "已从 ${formatDurationMs(resumeTargetMs)} 继续播放"
            }
            exoPlayer.playWhenReady = true
            loadingStream = false
            hudAutoHideTrigger++
        } catch (e: Exception) {
            loadingStream = false
            errorMsg = e.message ?: "获取视频播放流失败"
            controlsVisible = true
            recordDiagnosticEvent(
                PlaybackErrorRecord(
                    timestampMs = System.currentTimeMillis(),
                    sourceType = PlaybackDiagnosticLog.sourceTypeLabel(currentProvider, usingProxyForActive),
                    usingProxy = usingProxyForActive,
                    errorCode = -1,
                    errorCodeName = "STREAM_LOAD_FAILED",
                    errorKind = "NETWORK_LINK",
                    exceptionChain = PlaybackDiagnosticLog.extractExceptionChain(e),
                    decisionName = "ShowLoadErrorPanel",
                    retrySummary = currentRetrySummary(),
                    bufferedAheadMs = 0L,
                    positionMs = 0L,
                    mediaName = currentFile?.name ?: displayTitle
                )
            )
        }

        // v73：字幕加载统一交由下方四级单字幕仲裁 LaunchedEffect（内封 > 外挂同名 > 在线射手网 > 无字幕，尊重手动记忆）
    }

    // 失败超时看门狗：严格区分「解码/出帧失败（自动降级）」与「拉流慢缓冲超时（不自动降级，延长等待并提示用户选择）」
    LaunchedEffect(
        fallbackState.attemptGeneration,
        fallbackState.firstFrameRenderedForAttempt,
        fallbackState.fallbackStage,
        fallbackState.slowNetworkWaitExtensionCount,
        buffering,
        loadingStream,
        panelVisible,
        errorMsg
    ) {
        if (loadingStream || panelVisible || errorMsg.isNotBlank()) return@LaunchedEffect
        if (fallbackState.firstFrameRenderedForAttempt) return@LaunchedEffect
        val stage = fallbackState.fallbackStage
        if (stage == PlaybackFallbackStage.DIAGNOSTIC_PANEL) return@LaunchedEffect
        if (!exoPlayer.playWhenReady) return@LaunchedEffect

        val isReadyWithoutFrame = exoPlayer.playbackState == Player.STATE_READY
        val timeoutMs = PlaybackFallbackEngine.firstFrameTimeoutMs(
            stage = stage,
            isReadyWithoutFrame = isReadyWithoutFrame
        )
        if (timeoutMs <= 0L) return@LaunchedEffect

        val genSnap = fallbackState.attemptGeneration
        val extSnap = fallbackState.slowNetworkWaitExtensionCount
        delay(timeoutMs)
        if (genSnap != fallbackState.attemptGeneration || extSnap != fallbackState.slowNetworkWaitExtensionCount) return@LaunchedEffect
        if (fallbackState.firstFrameRenderedForAttempt || panelVisible || errorMsg.isNotBlank()) return@LaunchedEffect
        if (!exoPlayer.playWhenReady) return@LaunchedEffect

        val readyNow = exoPlayer.playbackState == Player.STATE_READY
        val aheadNow = (exoPlayer.bufferedPosition - exoPlayer.currentPosition).coerceAtLeast(0L)
        val action = PlaybackFallbackEngine.classifyFirstFrameTimeout(
            stage = stage,
            isReadyWithoutFrame = readyNow,
            bufferedAheadMs = aheadNow,
            hadVideoCodecError = fallbackState.videoCodecErrorOccurred
        )
        when (action) {
            FirstFrameTimeoutAction.AUTO_DEGRADE -> {
                fallbackState.clearSlowNetworkPrompt()
                val sec = timeoutMs / 1000L
                val detail = if (readyNow) "出帧超时(${sec}s · READY无画面)" else "解码超时(${sec}s · 数据已缓冲未出帧)"
                processPlaybackFailure(error = null, isTimeout = true, timeoutDetail = detail)
            }
            FirstFrameTimeoutAction.SLOW_NETWORK_WAIT_PROMPT -> {
                // 数据未拉够起播缓冲：绝不自动降级，延长等待并弹出不抢焦点的慢网提示条由用户选择
                val speedText = currentPullSpeedMbpsOrNull()?.let { RollingRateMeter.formatMbps(it) }
                val detailParts = buildList {
                    if (speedText != null) add("拉流 $speedText")
                    if (aheadNow > 0L) add(String.format(Locale.US, "已缓冲 %.1fs", aheadNow / 1000.0))
                }
                fallbackState.slowNetworkPromptDetail = detailParts.joinToString(" · ")
                    .ifBlank { "正在拉取起播数据，未自动降级" }
                fallbackState.slowNetworkPromptVisible = true
                recordDiagnosticEvent(
                    PlaybackErrorRecord(
                        timestampMs = System.currentTimeMillis(),
                        sourceType = PlaybackDiagnosticLog.sourceTypeLabel(currentProvider, usingProxyForActive),
                        usingProxy = usingProxyForActive,
                        errorCode = -408,
                        errorCodeName = "SLOW_NETWORK_BUFFERING",
                        errorKind = "NETWORK_SLOW",
                        exceptionChain = "缓冲起播等待(${timeoutMs / 1000L}s · ${fallbackState.slowNetworkPromptDetail})",
                        decisionName = "延长等待（提示继续等待/手动降级）",
                        retrySummary = currentRetrySummary(),
                        bufferedAheadMs = aheadNow,
                        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                        mediaName = currentFile?.name ?: displayTitle
                    )
                )
            }
            FirstFrameTimeoutAction.IGNORE -> Unit
        }
    }

    // Poll playback position smoothly every 250ms (keeps subtitle overlay & progress bar silky smooth)
    LaunchedEffect(exoPlayer) {
        var tick = 0
        while (true) {
            delay(250L)
            if (!isScrubbing) {
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            }
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            bufferedMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            tick++
            if (tick % 20 == 0 && exoPlayer.isPlaying) {
                persistProgressNow(isStop = false)
            }
            if (tick % 40 == 0 && exoPlayer.isPlaying && embyRecordId != null) {
                reportEmbyProgressNow(exoPlayer.currentPosition.coerceAtLeast(0L), isPaused = false)
            }
        }
    }

    // Auto-hide HUD after 4.5s while playing and no drawer open.
    // TV（G1 配套）：焦点在控制栏内时不隐藏——栏在用户浏览时消失会打断遥控器操作。
    LaunchedEffect(controlsVisible, isPlaying, activeDrawer, hudAutoHideTrigger, controlsFocused) {
        if (controlsVisible && isPlaying && activeDrawer == DrawerType.NONE && !isScrubbing && !controlsFocused) {
            delay(4500L)
            controlsVisible = false
        }
    }

    // Clear resume toast & subtitle toast automatically
    LaunchedEffect(resumeBannerText) {
        if (resumeBannerText.isNotBlank()) {
            delay(5000L)
            resumeBannerText = ""
        }
    }
    LaunchedEffect(subStatusToast) {
        if (subStatusToast.isNotBlank()) {
            delay(3200L)
            subStatusToast = ""
        }
    }

    // Next-episode countdown ticker
    LaunchedEffect(nextEpCountdown) {
        if (nextEpCountdown > 0) {
            delay(1000L)
            nextEpCountdown--
        } else if (nextEpCountdown == 0) {
            // H7：本季最后一集播完 → 自动跨到下一季第一集（选集面板随 activeSeason 切换）
            val nxt = nextEpisodeFile()
            if (nxt != null) {
                persistProgressNow(isStop = true)
                nxt.season?.let { if (seasonKnown) activeSeason = it }
                currentFidState = nxt.fid
            }
            nextEpCountdown = -1
        }
    }

    // ==================== 阶段 4：TV 遥控器按键处理（G1） ====================

    /** 当前按键 seek 的目标位置（基于按下瞬间的位置 + 累计位移） */
    fun keySeekTarget(): Long {
        val dur = durationMs.coerceAtLeast(1L)
        return (keySeekStartMs + keySeekAccumMs).coerceIn(0L, dur)
    }

    /** 复用手势 HUD，仅在控制栏不可见时显示居中提示，控制栏可见时由进度条气泡直接预览 */
    fun showKeySeekHud(targetMs: Long) {
        positionMs = targetMs
        scrubTargetMs = targetMs
        val dur = durationMs
        val sign = if (keySeekAccumMs >= 0L) "+" else "-"
        if (!controlsVisible) {
            gestureKind = GestureOverlayKind.SEEK
            gesturePercent = if (dur > 0L) (targetMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f
            gestureText = "${formatDurationMs(targetMs)} / ${formatDurationMs(dur)}  ($sign${formatDurationMs(abs(keySeekAccumMs))})"
        } else if (gestureKind == GestureOverlayKind.SEEK) {
            gestureKind = GestureOverlayKind.NONE
        }
        hudAutoHideTrigger++
    }

    /** 收尾（不取消 job，供计时器内部调用） */
    fun finishKeySeekInternal() {
        keySeekActive = false
        val target = keySeekTarget()
        resetPullRateMeters()
        exoPlayer.seekTo(target)
        positionMs = target
        isScrubbing = false
        hudAutoHideTrigger++
        if (embyRecordId != null && target > 3_000L) {
            reportEmbyProgressNow(target, isPaused = !exoPlayer.isPlaying)
        }
        scope.launch {
            delay(700L)
            if (!keySeekActive && gestureKind == GestureOverlayKind.SEEK) {
                gestureKind = GestureOverlayKind.NONE
            }
        }
    }

    /** 松手：取消计时器并精确定位到最终目标（只 seek 一次，长按不卡顿） */
    fun finishKeySeek() {
        if (!keySeekActive) return
        keySeekJob?.cancel()
        keySeekJob = null
        finishKeySeekInternal()
    }

    /**
     * 按下方向键：
     * - 短按（< 350ms 松手）：立即跳 ±10s；
     * - 长按（>= 350ms）：每 80ms 平滑加速更新预览位置（不触发 exoPlayer.seekTo，避免 SMB/网盘卡顿），
     *   松手时一次性精准 seek 到目标时间点。
     * 步长随按住时长递增：4s → 12s → 30s → 60s（上限 20s 兜底）。
     */
    fun startKeySeek(dir: Int) {
        if (keySeekActive) return
        keySeekActive = true
        keySeekDir = dir
        keySeekStartMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        keySeekAccumMs = dir * 10_000L
        isScrubbing = true
        scrubAnchorMs = keySeekStartMs // 预览胶囊「目标时间 · 偏移量」的锚点
        showKeySeekHud(keySeekTarget())
        keySeekJob?.cancel()
        keySeekJob = scope.launch {
            var held = 0L
            delay(350L)
            while (keySeekActive && held < 20_000L) {
                val step = when {
                    held < 1_000L -> 4_000L
                    held < 2_800L -> 12_000L
                    held < 5_500L -> 30_000L
                    else -> 60_000L
                }
                keySeekAccumMs += dir * step
                showKeySeekHud(keySeekTarget())
                delay(80L)
                held += 80L
            }
            if (keySeekActive) finishKeySeekInternal()
        }
    }

    /**
     * TV 按键总入口（挂在根节点 onPreviewKeyEvent，优先于 PlayerView 拿到按键）。
     *
     * 分层规则：
     * - 抽屉打开 → 全部交还给控件做焦点导航
     * - 焦点在控制栏内 → 方向键用于移动焦点，OK 由聚焦控件处理
     * - 焦点在根节点（控制栏隐藏）→ 方向键 = 播放器快捷键
     */
    fun handleTvKey(event: KeyEvent): Boolean {
        if (!isTvDevice || isInPip) return false
        val down = event.type == KeyEventType.KeyDown

        // 返回键在应用内自己分层处理，不依赖 Activity 的 back dispatcher。
        // 实测：某些情况下（抽屉打开、焦点在 Surface(onClick) 里）BACK 会被
        // ComposeView 吃掉，BackHandler 完全收不到回调，表现为「按返回没反应」。
        if (event.key == Key.Back || event.key == Key.Escape) {
            if (!down) {
                val consumed = backKeyConsumed
                backKeyConsumed = false
                return consumed
            }
            backKeyConsumed = when {
                activeDrawer != DrawerType.NONE -> {
                    // 3.6 三级：媒体信息面板开着先退回「更多」面板（或直接退回错误面板），再退才是关面板
                    if (activeDrawer == DrawerType.MORE && mediaInfoOpen) {
                        mediaInfoOpen = false
                        if (mediaInfoOpenedFromError) {
                            mediaInfoOpenedFromError = false
                            activeDrawer = DrawerType.NONE
                        }
                    } else {
                        activeDrawer = DrawerType.NONE
                    }
                    true
                }
                panelVisible -> {
                    clearNonFatalPanel()
                    persistProgressNow(isStop = true)
                    onExit()
                    true
                }
                fallbackState.slowNetworkPromptFocused -> {
                    // 从慢网提示条按返回，退回播放控制，不退出播放
                    fallbackState.slowNetworkPromptFocused = false
                    runCatching {
                        if (controlsVisible) scrubberFocus.requestFocus() else rootFocus.requestFocus()
                    }
                    true
                }
                controlsVisible && menuRowFocused -> {
                    // 焦点在底部菜单按钮排：BACK 先退回进度条（触发处）
                    hudAutoHideTrigger++
                    runCatching { scrubberFocus.requestFocus() }
                    true
                }
                controlsVisible -> {
                    controlsVisible = false
                    runCatching { rootFocus.requestFocus() }
                    true
                }
                else -> false
            }
            return backKeyConsumed
        }

        // 3.6 媒体信息面板：焦点驻留在「高级信息」开关行（纯白唯一焦点）；
        // UP/DOWN 接管为面板滚动，LEFT/RIGHT 消费掉避免焦点逃出侧栏，确认键放行给开关行切换展开/收起
        if (activeDrawer == DrawerType.MORE && mediaInfoOpen) {
            if (event.key == Key.DirectionUp || event.key == Key.DirectionDown) {
                if (down) {
                    val delta = if (event.key == Key.DirectionDown) 120f else -120f
                    val target = (mediaInfoScrollState.value + delta)
                        .toInt()
                        .coerceIn(0, mediaInfoScrollState.maxValue)
                    scope.launch { mediaInfoScrollState.animateScrollTo(target) }
                }
                return true
            }
            if (event.key == Key.DirectionLeft || event.key == Key.DirectionRight) {
                return true
            }
            return false
        }

        if (activeDrawer != DrawerType.NONE) return false // 抽屉内交给控件
        if (panelVisible || errorMsg.isNotBlank()) return false // 错误面板按钮（重试/诊断信息/返回）交给控件导航
        if (fallbackState.slowNetworkPromptFocused) {
            // 仅当用户主动从菜单排按 ↑ 进入顶部慢网提示条后，才放行左右/OK；按 ↓ 返回播放控制
            if (event.key == Key.DirectionDown) {
                if (down) {
                    fallbackState.slowNetworkPromptFocused = false
                    runCatching {
                        if (controlsVisible) bottomBarFocus.requestFocus() else rootFocus.requestFocus()
                    }
                }
                return true
            }
            return false
        }
        when (event.key) {
            Key.DirectionLeft, Key.DirectionRight -> {
                if (menuRowFocused) {
                    // H4：底部圆按钮行用显式焦点链导航（默认几何搜索在
                    // 「双层 focusable + 禁用按钮」布局下会静默失效）
                    if (down) {
                        val chain = roundFocusTags
                        val idx = chain.indexOfFirst { it.first == focusedRoundTag }
                        if (idx >= 0) {
                            val step = if (event.key == Key.DirectionRight) 1 else -1
                            var i = idx + step
                            while (i in chain.indices) {
                                val (_, fr, en) = chain[i]
                                if (en && runCatching { fr.requestFocus() }.isSuccess) return true
                                i += step
                            }
                            return true // 已在按钮排首/尾，不溢出到进度条或丢焦点
                        }
                    }
                    return true
                }
                // 默认焦点在进度条（或 OSD 隐藏态）：左右键快退/快进并亮起进度条
                controlsVisible = true
                val dir = if (event.key == Key.DirectionLeft) -1 else 1
                if (down) {
                    if (!keySeekActive) startKeySeek(dir)
                } else {
                    finishKeySeek()
                }
                return true
            }
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                // 关键：焦点在菜单按钮排时必须把 KeyDown 和 KeyUp **都**放行，
                // 只放行 KeyDown 会让 clickable 收不到抬起事件，表现为「按 OK 没反应」。
                if (menuRowFocused) return false
                if (!down) return true
                controlsVisible = true
                hudAutoHideTrigger++
                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                scope.launch {
                    delay(60L)
                    if (controlsVisible && !menuRowFocused && activeDrawer == DrawerType.NONE) {
                        runCatching { scrubberFocus.requestFocus() }
                    }
                }
                return true
            }
            Key.DirectionUp -> {
                if (menuRowFocused) {
                    if (fallbackState.slowNetworkPromptVisible && down) {
                        fallbackState.slowNetworkPromptFocused = true
                        scope.launch {
                            delay(40L)
                            runCatching { fallbackState.slowNetworkWaitBtnFocus.requestFocus() }
                        }
                    }
                    return true
                }
                if (!down) return true
                // 默认焦点在进度条：UP 进菜单按钮排
                controlsVisible = true
                hudAutoHideTrigger++
                scope.launch {
                    delay(60L)
                    if (controlsVisible && activeDrawer == DrawerType.NONE) {
                        runCatching { bottomBarFocus.requestFocus() }
                    }
                }
                return true
            }
            Key.DirectionDown -> {
                if (!down) return true
                if (menuRowFocused) {
                    // 在菜单按钮排按 DOWN 回到进度条
                    hudAutoHideTrigger++
                    runCatching { scrubberFocus.requestFocus() }
                    return true
                }
                // 进度条或 OSD 隐藏态按 DOWN：亮起 OSD 并保持焦点在进度条
                controlsVisible = true
                hudAutoHideTrigger++
                scope.launch {
                    delay(60L)
                    if (controlsVisible && !menuRowFocused && activeDrawer == DrawerType.NONE) {
                        runCatching { scrubberFocus.requestFocus() }
                    }
                }
                return true
            }
        }
        return false
    }

    // TV：进入播放页默认把焦点落在进度条（OSD 可见时），否则驻留根节点；
    // 之后常驻「焦点看门狗」：Compose 在节点被移除（抽屉/控制栏动画、列表重组）时
    // 不会自动把焦点交给别人，一旦整棵树都没焦点，方向键和 OK 会彻底失灵。
    LaunchedEffect(isTvDevice) {
        if (!isTvDevice) return@LaunchedEffect
        delay(350L)
        val landed = if (controlsVisible && activeDrawer == DrawerType.NONE) {
            runCatching { scrubberFocus.requestFocus() }.isSuccess
        } else false
        if (!landed) runCatching { rootFocus.requestFocus() }
        while (true) {
            delay(1_000L)
            if (!rootHasFocus && !isInPip) {
                val restored = when {
                    activeDrawer == DrawerType.MORE && mediaInfoOpen ->
                        runCatching { advancedInfoToggleFocus.requestFocus() }.isSuccess
                    activeDrawer != DrawerType.NONE -> runCatching { drawerFirstFocus.requestFocus() }.isSuccess
                    controlsVisible -> runCatching { scrubberFocus.requestFocus() }.isSuccess
                    else -> false
                }
                if (!restored) runCatching { rootFocus.requestFocus() }
            }
        }
    }

    /** 3.6 媒体信息三级面板：默认只显示用户看得懂的核心项，诊断字段统一收进「高级信息」。
     *  原则：数据不变，只改展示分层；缺失字段隐藏不编造。 */
    fun buildMediaInfoData(): PlayerMediaInfoData {
        val vf = runCatching { exoPlayer.videoFormat }.getOrNull()
        val file = currentFile
        val durMs = runCatching { exoPlayer.duration }.getOrNull()?.takeIf { it > 0L } ?: durationMs
        val audioFormats = embeddedAudioTracks.mapNotNull { opt ->
            runCatching { opt.group.getTrackFormat(opt.trackIndex) }.getOrNull()
        }

        // —— 默认态（普通用户看得懂的 5 项，缺项隐藏）——
        val basicRows = ArrayList<Pair<String, String>>()

        // 1. 清晰度档位
        run {
            val resTier = vf?.let { f ->
                val maxSide = maxOf(f.width, f.height)
                when {
                    maxSide >= 3800 || f.height >= 2000 -> "4K"
                    maxSide >= 2500 || f.height >= 1400 -> "2K"
                    maxSide >= 1900 || f.height >= 1000 -> "1080P"
                    maxSide >= 1200 || f.height >= 700 -> "720P"
                    f.width > 0 && f.height > 0 -> "${f.width}×${f.height}"
                    else -> null
                }
            }
            val variantLbl = activeVariant?.label?.trim()?.takeIf { it.isNotBlank() }
            val qualityText = when {
                variantLbl != null && resTier != null &&
                    !variantLbl.contains(resTier, ignoreCase = true) -> "$variantLbl · $resTier"
                variantLbl != null -> variantLbl
                resTier != null -> resTier
                else -> null
            }
            qualityText?.let { basicRows.add("清晰度" to it) }
        }

        // 2. 动态范围（DV / HDR10 / HLG / SDR）
        run {
            val dynamicRange = when {
                fallbackState.fallbackStage == PlaybackFallbackStage.HDR10_BASE_LAYER -> "HDR10（已降级）"
                else -> parseBasicDynamicRangeLabel(
                    codecs = vf?.codecs ?: fallbackState.lastSourceVideoCodecs,
                    sampleMimeType = vf?.sampleMimeType ?: fallbackState.lastSourceVideoMime,
                    colorTransfer = vf?.colorInfo?.colorTransfer
                )
            }
            dynamicRange?.let { basicRows.add("动态范围" to it) }
        }

        // 3. 音轨（当前生效音轨的 编码 + 声道）
        run {
            val activeAudioOpt = embeddedAudioTracks.firstOrNull { it.id == activeAudioId }
                ?: embeddedAudioTracks.firstOrNull()
            val activeAudioFmt = activeAudioOpt?.let { opt ->
                runCatching { opt.group.getTrackFormat(opt.trackIndex) }.getOrNull()
            }
            activeAudioFmt?.let { af ->
                val codec = af.codecs?.takeIf { it.isNotBlank() }?.let { parseAudioCodecLabel(it) }
                    ?: AudioTrackLabelHelper.parseCodecLabel(af.codecs, af.sampleMimeType)
                val ch = af.channelCount.takeIf { it > 0 }?.let { parseChannelLabel(it) }
                val summary = listOfNotNull(codec, ch).joinToString(" · ")
                if (summary.isNotBlank()) basicRows.add("音轨" to summary)
            }
            AudioPassthroughHelper.formatActiveAudioPath(
                trackConfig = audioPassthroughState.activeAudioTrackConfig,
                speedBypassedForNon1x = audioPassthroughState.speedBypassedRef.get(),
                fallbackReason = audioPassthroughState.fallbackReason
            )?.let { basicRows.add("音频路径" to it) }
        }

        // 4. 字幕（当前字幕状态/语言）
        run {
            val subSummary = when {
                activeSubId == "off" -> {
                    if (embeddedSubTracks.isNotEmpty() || externalCues.isNotEmpty()) "已关闭" else null
                }
                activeSubId.startsWith("assrt:") -> "在线字幕 · 射手网"
                activeSubId.startsWith("local:") || externalCues.isNotEmpty() -> "本地外挂字幕"
                activeSubId.startsWith("emb_") -> {
                    val opt = embeddedSubTracks.firstOrNull { it.id == activeSubId }
                    val tf = opt?.let { runCatching { it.group.getTrackFormat(it.trackIndex) }.getOrNull() }
                    val lang = tf?.let { subtitleLanguageLabel(it.language, it.label) }
                    val fmt = tf?.let { parseSubtitleFormatLabel(it.sampleMimeType) }
                    listOfNotNull(lang, fmt).joinToString(" · ")
                        .ifBlank { opt?.label?.takeIf { it.isNotBlank() } }
                }
                embeddedSubTracks.isNotEmpty() -> "内封 ${embeddedSubTracks.size} 条"
                else -> null
            }
            subSummary?.let { basicRows.add("字幕" to it) }
        }

        // 5. 当前码率（复用原有真实码率口径，无有效值隐藏）
        val totalBps = if (file != null && file.size > 0L && durMs > 0L)
            (file.size * 8L * 1000L / durMs) else 0L
        val isTranscode = activeVariant?.isTranscode == true
        val nominalBps: Long? = activeVariant?.bitrate?.takeIf { it >= 100_000L }
            ?: vf?.bitrate?.toLong()?.takeIf { it >= 100_000L }
        val effectiveBps: Long? = when {
            !isTranscode && totalBps > 0L -> totalBps
            nominalBps != null -> nominalBps
            totalBps > 0L -> totalBps
            else -> null
        }
        val bitrateSourceNote: String? = when {
            !isTranscode && totalBps > 0L -> "原片平均 · 文件大小÷时长"
            nominalBps != null -> if (isTranscode) "转码档位 · 轨道标称" else "轨道标称"
            totalBps > 0L -> "原片平均 · 文件大小÷时长"
            else -> null
        }
        effectiveBps?.let { bps ->
            basicRows.add("当前码率" to RollingRateMeter.formatBpsAsMbps(bps))
        }

        // 6. 已预缓存（内存 + 磁盘合并口径，单位秒）
        val aheadMsForInfo = (exoPlayer.bufferedPosition - exoPlayer.currentPosition).coerceAtLeast(0L)
        val proxySnap = if (usingProxyForActive) LocalStreamProxy.activePrecacheSnapshot() else LocalStreamProxy.ActivePrecacheSnapshot()
        val remainingDurMs = if (durMs > 0L) (durMs - exoPlayer.currentPosition.coerceAtLeast(0L)).coerceAtLeast(0L) else 0L
        val precacheReadout = PlayerBufferConfig.computeCombinedPrecache(
            exoBufferedAheadMs = aheadMsForInfo,
            proxyAheadBytes = proxySnap.bufferedAheadBytes,
            effectiveBitrateBps = effectiveBps ?: 0L,
            remainingDurationMs = remainingDurMs
        )
        basicRows.add("已预缓存" to "${precacheReadout.totalSeconds} 秒")

        // —— 高级信息（折叠收起：所有诊断、编码器、拉流、缓冲、错误码字段）——
        val advancedGroups = ArrayList<MediaInfoGroup>()

        // 视频技术详情
        vf?.let { f ->
            val rows = ArrayList<Pair<String, String>>()
            if (f.width > 0 && f.height > 0) rows.add("分辨率" to "${f.width}×${f.height}")
            // H7：帧率保留真实值（23.976 / 29.97 / 59.94），不要四舍五入成 24
            f.frameRate.takeIf { it > 0f }?.let {
                val rounded = it.roundToInt()
                val txt = if (kotlin.math.abs(it - rounded) < 0.005f) "$rounded fps"
                else "%.3f".format(it).trimEnd('0').trimEnd('.') + " fps"
                rows.add("帧率" to txt)
            }
            (f.codecs?.takeIf { it.isNotBlank() } ?: fallbackState.lastSourceVideoCodecs)?.let { c ->
                parseVideoCodecLabel(c)?.let { rows.add("视频编码" to it) }
                parseBitDepth(c)?.let { rows.add("色深" to it) }
            }
            parseHdrLabel(
                codecs = if (fallbackState.fallbackStage == PlaybackFallbackStage.HDR10_BASE_LAYER) null else (f.codecs ?: fallbackState.lastSourceVideoCodecs),
                colorTransfer = f.colorInfo?.colorTransfer
            )?.let { rows.add("动态范围详情" to it) }
            f.colorInfo?.colorSpace?.let { cs -> parseColorSpace(cs)?.let { rows.add("色彩空间" to it) } }
            bitrateSourceNote?.let { rows.add("码率口径" to it) }
            if (rows.isNotEmpty()) advancedGroups.add(MediaInfoGroup("视频详情", rows))
        }

        // 实时状态（每秒刷新；仅可计量 HTTP 来源显示拉流速率，SMB/本地整行隐藏）
        run {
            val rows = ArrayList<Pair<String, String>>()
            currentPullSpeedMbpsOrNull()?.let { mbps ->
                rows.add("拉流速率（近 5 秒）" to RollingRateMeter.formatMbps(mbps))
            }
            val aheadMs = (exoPlayer.bufferedPosition - exoPlayer.currentPosition).coerceAtLeast(0L)
            rows.add("缓冲档位" to fallbackState.resolvedBufferPlan.formatSummaryLabel())
            rows.add("内存前方缓冲" to String.format(Locale.US, "%.1f s", aheadMs / 1000.0))
            if (usingProxyForActive && proxySnap.diskEnabled && proxySnap.diskBudgetBytes > 0L) {
                val diskUsedTxt = PlayerBufferConfig.formatSizeGb(proxySnap.diskUsedBytes)
                val diskMaxTxt = PlayerBufferConfig.formatSizeGb(proxySnap.diskBudgetBytes)
                val diskAheadSec = (precacheReadout.proxyAheadMs / 1000L).toInt()
                val fullTag = if (proxySnap.windowFull) " · 窗口已满" else ""
                rows.add("磁盘预缓存" to "$diskUsedTxt / $diskMaxTxt（领先约 $diskAheadSec 秒$fullTag）")
            } else if (usingProxyForActive && proxySnap.bufferedAheadBytes > 0L) {
                val proxyMb = PlayerBufferConfig.formatSizeGb(proxySnap.bufferedAheadBytes)
                rows.add("代理预取缓存" to "$proxyMb（纯内存）")
            }
            rows.add("硬解丢帧（本次）" to "$droppedVideoFrames 帧")
            advancedGroups.add(MediaInfoGroup("实时状态", rows))
        }

        // 解码与降级状态
        run {
            val rows = ArrayList<Pair<String, String>>()
            videoDecoderName?.let { rows.add("视频解码器" to "${decodeKind(it)} · $it") }
            AudioPassthroughHelper.formatActiveAudioPath(
                trackConfig = audioPassthroughState.activeAudioTrackConfig,
                speedBypassedForNon1x = audioPassthroughState.speedBypassedRef.get(),
                fallbackReason = audioPassthroughState.fallbackReason
            )?.let { rows.add("音频路径" to it) }
            val isPassthroughNow = audioPassthroughState.activeAudioTrackConfig?.let {
                AudioPassthroughHelper.isCompressedPassthroughEncoding(it.encoding)
            } == true
            when {
                isPassthroughNow -> rows.add("音频解码器" to "旁路直通（交给系统 Audio HAL）")
                audioDecoderName != null -> rows.add("音频解码器" to "${decodeKind(audioDecoderName!!)} · $audioDecoderName")
            }
            rows.add(
                "直通策略" to AudioPassthroughHelper.formatPassthroughProbeSummary(
                    plan = audioPassthroughState.plan,
                    fallbackReason = audioPassthroughState.fallbackReason
                )
            )
            fallbackState.fallbackStatusNote?.let { rows.add("降级档位" to it) }
            if (rows.isNotEmpty()) advancedGroups.add(MediaInfoGroup("解码与降级", rows))
        }

        // 音轨明细（多音轨全部信息）
        if (audioFormats.isNotEmpty()) {
            val rows = audioFormats.mapIndexed { i, af ->
                val bits = ArrayList<String>()
                af.codecs?.takeIf { c -> c.isNotBlank() }?.let { c -> parseAudioCodecLabel(c)?.let { bits.add(it) } }
                    ?: AudioTrackLabelHelper.parseCodecLabel(af.codecs, af.sampleMimeType)?.let { bits.add(it) }
                af.channelCount.takeIf { it > 0 }?.let { parseChannelLabel(it)?.let { lbl -> bits.add(lbl) } }
                af.sampleRate.takeIf { it > 0 }?.let { bits.add(formatSampleRate(it)) }
                af.bitrate.takeIf { it > 100_000L }?.let { bits.add("${it / 1000} kbps") }
                AudioTrackLabelHelper.parseLanguageLabel(af.language)?.let { bits.add(it) }
                "音轨 ${i + 1}" to if (bits.isEmpty()) "未识别" else bits.joinToString(" · ")
            }
            advancedGroups.add(MediaInfoGroup("音轨明细", rows))
        }

        // 字幕明细
        run {
            val rows = ArrayList<Pair<String, String>>()
            if (embeddedSubTracks.isNotEmpty()) {
                rows.add("内封字幕" to "${embeddedSubTracks.size} 条")
                val langs = LinkedHashSet<String>()
                val fmts = LinkedHashSet<String>()
                embeddedSubTracks.forEach { opt ->
                    runCatching { opt.group.getTrackFormat(opt.trackIndex) }.getOrNull()?.let { tf ->
                        subtitleLanguageLabel(tf.language, tf.label)?.let { langs.add(it) }
                        parseSubtitleFormatLabel(tf.sampleMimeType)?.let { fmts.add(it) }
                    }
                }
                if (langs.isNotEmpty()) {
                    val shown = langs.take(8).joinToString(" · ")
                    rows.add("字幕语言" to if (langs.size > 8) "$shown 等" else shown)
                }
                if (fmts.isNotEmpty()) rows.add("字幕格式" to fmts.joinToString(" · "))
            }
            if (externalCues.isNotEmpty()) rows.add("外挂字幕" to "本地文件已加载")
            if (activeSubId.startsWith("assrt:")) rows.add("在线字幕" to "射手网 · 已启用")
            if (rows.isNotEmpty()) advancedGroups.add(MediaInfoGroup("字幕明细", rows))
        }

        // 文件与播放源
        run {
            val rows = ArrayList<Pair<String, String>>()
            activeVariant?.let { v ->
                val baseMode = MediaInfoStreamModeHelper.formatPlaybackModeLabel(
                    provider = currentProvider,
                    variant = v,
                    degradedFromOriginal = isQuarkProvider && degradedFromOriginalNotice
                )
                val modeLabel = if (isQuarkProvider && QuarkStreamSelector.isOriginalVariant(v)) {
                    val accel = if (usingProxyForActive) "分段加速" else "单连接"
                    "$baseMode · $accel"
                } else {
                    baseMode
                }
                rows.add("播放模式" to modeLabel)
            }
            file?.let { f ->
                containerFromName(f.name)?.let { rows.add("容器" to it) }
                if (f.size > 0L) rows.add("大小" to formatFileSize(f.size))
                if (durMs > 0L) rows.add("时长" to formatDurationMs(durMs))
            }
            if (rows.isNotEmpty()) advancedGroups.add(MediaInfoGroup("文件与源", rows))
        }

        // 诊断记录（仅发生过错误或降级时显示；从错误面板进入时高级信息会自动展开）
        run {
            val diagRows = PlaybackDiagnosticLog.formatMediaInfoRows(
                records = sessionErrorRecords,
                softwareFallbackNote = fallbackState.fallbackStatusNote,
                fallbackTrail = fallbackState.fallbackTrail
            )
            if (diagRows.isNotEmpty()) advancedGroups.add(MediaInfoGroup("诊断记录", diagRows))
        }

        return PlayerMediaInfoData(
            basicRows = basicRows,
            advancedGroups = advancedGroups
        )
    }

    // 错误框首次出现时收起既有抽屉避免两层重叠；用户随后主动点「诊断信息」打开媒体信息面板时不再强关
    LaunchedEffect(panelVisible, errorMsg) {
        if ((panelVisible || errorMsg.isNotBlank()) && !mediaInfoOpenedFromError) {
            mediaInfoOpen = false
            if (activeDrawer != DrawerType.NONE) activeDrawer = DrawerType.NONE
        }
    }

    // 3.6 三级菜单：从媒体信息面板退回「更多」面板时，焦点回到「媒体信息 ›」入口行；
    // 若是从错误面板直接打开，默认自动展开「高级信息」，退回时重新聚焦错误面板主按钮；
    // 打开面板时把唯一纯白焦点落到「高级信息」展开/收起按钮上，不丢焦点。
    LaunchedEffect(mediaInfoOpen) {
        if (mediaInfoWasOpen && !mediaInfoOpen) {
            advancedInfoExpanded = false
            delay(120L)
            if (panelVisible) {
                runCatching { panelPrimaryFocus.requestFocus() }
            } else {
                runCatching { mediaInfoRowFocus.requestFocus() }
            }
        }
        mediaInfoWasOpen = mediaInfoOpen
        if (mediaInfoOpen) {
            advancedInfoExpanded = mediaInfoOpenedFromError
            mediaInfoScrollState.scrollTo(0)
            delay(90L)
            runCatching { advancedInfoToggleFocus.requestFocus() }
            while (true) {
                delay(1000L)
                mediaInfoTick++
            }
        }
    }

    LaunchedEffect(advancedInfoExpanded) {
        if (mediaInfoOpen) {
            if (!advancedInfoExpanded) {
                mediaInfoScrollState.animateScrollTo(0)
            }
            runCatching { advancedInfoToggleFocus.requestFocus() }
        }
    }

    // ==================== 3.7 射手网字幕 ====================

    /** 搜索词：电影 = 片名+年份；剧集 = 片名+SxxExx（如 百年孤独 S01E01） */
    fun assrtSearchKey(): String {
        val item = mediaItem ?: return ""
        return if (item.isTv) {
            val f = currentFile
            val s = f?.season ?: item.season ?: 1
            val e = f?.episode
            if (e != null) "${item.title} S%02dE%02d".format(s, e) else "${item.title} 第${s}季"
        } else {
            listOfNotNull(item.title, item.year?.toString()).joinToString(" ")
        }
    }

    fun assrtSearch(force: Boolean = false) {
        val token = AssrtSubtitleService.getToken(context)
        if (token.isNullOrBlank()) {
            assrtError = "未配置射手网 Token（请前往 设置 → 字幕）"
            assrtSearchFailed = true
            return
        }
        val key = assrtSearchKey()
        if (key.isBlank()) {
            assrtError = "缺少片名，无法搜索"
            assrtSearchFailed = true
            return
        }
        if (assrtSearching) return
        if (key == assrtKey && assrtResults.isNotEmpty() && !force) {
            assrtShowResults = true
            return
        }
        assrtSearching = true
        assrtSearchFailed = false
        assrtError = ""
        assrtLoadError = ""
        scope.launch {
            val res = AssrtSubtitleService.search(token, key, force)
            res.onSuccess { list ->
                assrtResults = list
                assrtKey = key
                assrtSearchFailed = list.isEmpty()
                assrtError = if (list.isEmpty()) "未找到在线字幕" else ""
                if (list.isNotEmpty()) assrtShowResults = true
            }.onFailure { e ->
                assrtResults = emptyList()
                assrtSearchFailed = true
                assrtError = e.message?.takeIf { it.isNotBlank() } ?: "在线字幕搜索失败"
            }
            assrtSearching = false
        }
    }

    fun effectiveVideoDurationMs(): Long {
        val exoDur = exoPlayer.duration.takeIf { it > 0L } ?: 0L
        if (exoDur > 0L) return exoDur
        if (durationMs > 0L) return durationMs
        val varDur = ((activeVariant?.durationSec ?: 0.0) * 1000.0).toLong()
        if (varDur > 0L) return varDur
        val fileDur = currentFile?.durationMs ?: 0L
        if (fileDur > 0L) return fileDur
        return 0L
    }

    fun assrtLoad(result: AssrtSubtitleService.AssrtResult, isManual: Boolean = true) {
        if (assrtLoadingId.isNotBlank()) return
        val token = AssrtSubtitleService.getToken(context)
        if (token == null) {
            assrtLoadError = "未配置射手网 Token"
            return
        }
        assrtLoadingId = result.id
        assrtLoadError = ""
        assrtFailedResult = null
        triedAssrtIds = triedAssrtIds + result.id
        scope.launch {
            val res = AssrtSubtitleService.loadSubtitle(
                token, result,
                mediaKey = "${mediaItem?.id ?: ""}_${currentFid}"
            )
            assrtLoadingId = ""
            res.onSuccess { loaded ->
                externalCues = loaded.cues
                externalSubIsAss = loaded.isAss
                embeddedCaptionText = ""
                embeddedCaptionLines = emptyList()
                embeddedCaptionBitmaps = emptyList()
                embeddedTrackDetectedBilingual = false
                preferredEmbeddedSubLabel = ""
                activeSubId = "assrt:${result.id}"
                activeSubtitleTier = SubtitleTier.ONLINE
                if (isManual) {
                    userManualSubInSession = true
                    store.saveSubtitleSelection(
                        subSelectionKey,
                        SavedSubtitleSelection(SubtitleTier.ONLINE, "assrt:${result.id}", result.name)
                    )
                }
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
                val check = SubtitleTimelineValidator.validate(loaded.cues, effectiveVideoDurationMs())
                if (check.isMismatch) {
                    onlineTimelineWarning = check
                    timelineWarningDismissed = false
                    subStatusToast = check.warningMessage
                } else {
                    onlineTimelineWarning = null
                    timelineWarningDismissed = false
                    subStatusToast = "已加载在线字幕：${loaded.display}（${loaded.cues.size} 条）"
                }
                if (isManual) activeDrawer = DrawerType.NONE
            }.onFailure { e ->
                val msg = e.message?.takeIf { it.isNotBlank() } ?: "未知错误"
                assrtFailedResult = result
                assrtLoadError = msg
                subStatusToast = "在线字幕加载失败：$msg"
            }
        }
    }

    fun switchToNextOnlineCandidate() {
        val candidates = assrtResults.map { OnlineSubCandidate(it.id, it.name, it.langDesc, it.downloads) }
        val nextCand = SubtitleArbitrator.nextOnlineCandidate(
            online = candidates,
            currentId = activeSubId,
            triedIds = triedAssrtIds
        )
        val nextResult = nextCand?.let { c -> assrtResults.firstOrNull { it.id == c.id } }
        if (nextResult != null) {
            assrtLoad(nextResult, isManual = true)
        } else {
            subStatusToast = "暂无更多在线候选字幕"
        }
    }

    // 在线字幕加载后若视频时长稍后就绪，补跑一次时间轴偏差校验
    LaunchedEffect(activeSubId, externalCues, durationMs) {
        if (activeSubId.startsWith("assrt:") && externalCues.isNotEmpty() && durationMs > 0L) {
            val check = SubtitleTimelineValidator.validate(externalCues, durationMs)
            if (check.isMismatch) {
                if (onlineTimelineWarning?.subtitleDurationMs != check.subtitleDurationMs ||
                    onlineTimelineWarning?.videoDurationMs != check.videoDurationMs
                ) {
                    onlineTimelineWarning = check
                    timelineWarningDismissed = false
                }
            } else {
                onlineTimelineWarning = null
            }
        } else if (!activeSubId.startsWith("assrt:")) {
            onlineTimelineWarning = null
        }
    }

    fun applyCloudSubtitleInternal(sub: SubtitleTrack, isManual: Boolean) {
        scope.launch {
            if (isManual) subStatusToast = "正在加载字幕：${sub.name}…"
            runCatching {
                val file = downloadCloudSubtitle(sub)
                val rawText = file.readText(Charsets.UTF_8)
                val isAss = SubtitleDecoder.isAssFormat(rawText, sub.ext)
                val cues = SubtitleDecoder.parseCues(rawText, sub.ext)
                if (cues.isEmpty()) throw IllegalStateException("字幕无有效时间轴")
                externalCues = cues
                externalSubIsAss = isAss
                embeddedCaptionText = ""
                embeddedCaptionLines = emptyList()
                embeddedCaptionBitmaps = emptyList()
                embeddedTrackDetectedBilingual = false
                preferredEmbeddedSubLabel = ""
                activeSubId = "cloud:${sub.fid}"
                activeSubtitleTier = SubtitleTier.EXTERNAL
                onlineTimelineWarning = null
                timelineWarningDismissed = false
                if (isManual) {
                    userManualSubInSession = true
                    store.saveSubtitleSelection(
                        subSelectionKey,
                        SavedSubtitleSelection(SubtitleTier.EXTERNAL, "cloud:${sub.fid}", sub.name)
                    )
                }
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
                if (isManual) subStatusToast = "已启用外挂字幕：${sub.name}"
            }.onFailure {
                if (isManual) subStatusToast = "字幕加载失败：${it.message}"
            }
        }
    }

    fun applyEmbeddedSubtitleInternal(opt: EmbeddedTrackOption, isManual: Boolean) {
        externalCues = emptyList()
        externalSubIsAss = false
        embeddedCaptionText = ""
        embeddedCaptionLines = emptyList()
        embeddedCaptionBitmaps = emptyList()
        embeddedTrackDetectedBilingual = false
        activeSubId = opt.id
        activeSubtitleTier = SubtitleTier.EMBEDDED
        preferredEmbeddedSubLabel = opt.label
        onlineTimelineWarning = null
        timelineWarningDismissed = false
        if (isManual) {
            userManualSubInSession = true
            store.saveSubtitleSelection(
                subSelectionKey,
                SavedSubtitleSelection(SubtitleTier.EMBEDDED, opt.id, opt.label)
            )
        }
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setSelectUndeterminedTextLanguage(true)
            .setOverrideForType(TrackSelectionOverride(opt.group.mediaTrackGroup, opt.trackIndex))
            .build()
        if (isManual) subStatusToast = "已切换内封字幕：${opt.label}"
    }

    fun applyDisableSubtitlesInternal(isManual: Boolean) {
        externalCues = emptyList()
        externalSubIsAss = false
        embeddedCaptionText = ""
        embeddedCaptionLines = emptyList()
        embeddedCaptionBitmaps = emptyList()
        embeddedTrackDetectedBilingual = false
        preferredEmbeddedSubLabel = ""
        activeSubId = "off"
        activeSubtitleTier = SubtitleTier.NONE
        onlineTimelineWarning = null
        timelineWarningDismissed = false
        if (isManual) {
            userManualSubInSession = true
            store.saveSubtitleSelection(
                subSelectionKey,
                SavedSubtitleSelection(SubtitleTier.NONE, "off", "关闭字幕")
            )
        }
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    }

    // 兜底：若流迟迟未触发 onTracksChanged，2.5 秒后允许仲裁继续往外挂/在线降级
    LaunchedEffect(currentFid, retryToken) {
        delay(2_500L)
        if (!embeddedTracksReady) embeddedTracksReady = true
    }

    // v73 四级单字幕统一仲裁：手动记忆 > 内封字幕 > 外挂同名字幕 > 在线字幕（射手网） > 无字幕
    LaunchedEffect(
        currentFid,
        retryToken,
        embeddedTracksReady,
        embeddedSubTracks,
        dynamicSubtitles,
        localSubTracks,
        assrtResults,
        onlineSearchDoneForFid,
        userManualSubInSession
    ) {
        if (userManualSubInSession || currentFid.isBlank()) return@LaunchedEffect
        val cloudSubs = (mediaItem?.subtitles.orEmpty() + dynamicSubtitles).distinctBy { it.fid }
        val savedSelection = store.getSubtitleSelection(subSelectionKey)
        val hasToken = AssrtSubtitleService.hasToken(context)
        val decision = SubtitleArbitrator.arbitrate(
            SubtitleArbitrationInput(
                embedded = embeddedSubTracks.map { EmbeddedSubCandidate(it.id, it.label) },
                external = cloudSubs.map { ExternalSubCandidate("cloud:${it.fid}", it.name, it.isDefault) } +
                    localSubTracks.map { ExternalSubCandidate("local:${it.name}", it.name, false) },
                online = assrtResults.map { OnlineSubCandidate(it.id, it.name, it.langDesc, it.downloads) },
                videoFileName = currentFile?.name,
                videoEpisode = currentFile?.episode,
                savedSelection = savedSelection,
                embeddedTracksReady = embeddedTracksReady,
                onlineSearchCompleted = onlineSearchDoneForFid,
                hasOnlineToken = hasToken
            )
        )
        val key = "${decision.tier}|${decision.selectedId}|${decision.shouldTriggerOnlineSearch}|${decision.waitForEmbeddedTracks}"
        if (key == lastArbitratedKey) return@LaunchedEffect
        lastArbitratedKey = key

        if (decision.waitForEmbeddedTracks) return@LaunchedEffect

        if (decision.shouldTriggerOnlineSearch) {
            val searchKey = assrtSearchKey()
            val token = AssrtSubtitleService.getToken(context)
            if (searchKey.isBlank() || token.isNullOrBlank()) {
                onlineSearchDoneForFid = true
                return@LaunchedEffect
            }
            if (searchKey == assrtKey && assrtResults.isNotEmpty()) {
                onlineSearchDoneForFid = true
            } else {
                val res = AssrtSubtitleService.search(token, searchKey)
                res.onSuccess { list ->
                    assrtResults = list
                    assrtKey = searchKey
                    assrtSearchFailed = list.isEmpty()
                    assrtError = if (list.isEmpty()) "未找到在线字幕" else ""
                }.onFailure { e ->
                    assrtSearchFailed = true
                    assrtError = e.message?.takeIf { it.isNotBlank() } ?: "在线字幕搜索失败"
                }
                onlineSearchDoneForFid = true
            }
            return@LaunchedEffect
        }

        when (decision.tier) {
            SubtitleTier.EMBEDDED -> {
                val opt = embeddedSubTracks.firstOrNull { it.id == decision.selectedId } ?: return@LaunchedEffect
                if (activeSubId != opt.id) {
                    applyEmbeddedSubtitleInternal(opt, isManual = false)
                } else {
                    activeSubtitleTier = SubtitleTier.EMBEDDED
                }
            }
            SubtitleTier.EXTERNAL -> {
                if (activeSubId == decision.selectedId && externalCues.isNotEmpty()) {
                    activeSubtitleTier = SubtitleTier.EXTERNAL
                } else if (decision.selectedId.startsWith("cloud:")) {
                    val fid = decision.selectedId.removePrefix("cloud:")
                    cloudSubs.firstOrNull { it.fid == fid }?.let { applyCloudSubtitleInternal(it, isManual = false) }
                } else if (decision.selectedId.startsWith("local:")) {
                    val lname = decision.selectedId.removePrefix("local:")
                    localSubTracks.firstOrNull { it.name == lname }?.let { entry ->
                        externalCues = entry.cues
                        externalSubIsAss = entry.isAss
                        embeddedCaptionText = ""
                        embeddedCaptionLines = emptyList()
                        embeddedCaptionBitmaps = emptyList()
                        embeddedTrackDetectedBilingual = false
                        activeSubId = decision.selectedId
                        activeSubtitleTier = SubtitleTier.EXTERNAL
                        onlineTimelineWarning = null
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            .build()
                    }
                }
            }
            SubtitleTier.ONLINE -> {
                val rawId = decision.selectedId.removePrefix("assrt:")
                if (activeSubId != "assrt:$rawId") {
                    assrtResults.firstOrNull { it.id == rawId }?.let { assrtLoad(it, isManual = false) }
                } else {
                    activeSubtitleTier = SubtitleTier.ONLINE
                }
            }
            SubtitleTier.NONE -> {
                if (activeSubId != "off") {
                    applyDisableSubtitlesInternal(isManual = false)
                } else {
                    activeSubtitleTier = SubtitleTier.NONE
                }
            }
        }
    }

    // TV：抽屉打开时自动聚焦首个选项；关闭时回焦到入口按钮
    LaunchedEffect(activeDrawer) {
        if (!isTvDevice) return@LaunchedEffect
        if (activeDrawer != DrawerType.NONE) {
            drawerHistory = activeDrawer
            // 抽屉内容在 AnimatedVisibility 里首帧可能还没挂上，重试几次更稳
            for (attempt in 0 until 3) {
                delay(if (attempt == 0) 160L else 220L)
                if (runCatching { drawerFirstFocus.requestFocus() }.isSuccess) break
            }
        } else {
            // 等 AnimatedVisibility 重挂底部栏完成后再回焦入口按钮（过晚会落到根节点，过早会静默失败）
            for (attempt in 0 until 3) {
                delay(if (attempt == 0) 250L else 220L)
                if (controlsVisible) {
                    val target = pillFocusRequesters[drawerHistory]
                    val ok = target != null && runCatching { target.requestFocus() }.isSuccess
                    if (ok) return@LaunchedEffect
                }
            }
            if (!rootHasFocus) runCatching { rootFocus.requestFocus() }
        }
    }

    // H10 定时关闭：每秒倒计时，到期保存进度并退出播放页
    LaunchedEffect(sleepTimerEndAt) {
        if (sleepTimerEndAt <= 0L) {
            sleepTimerRemainingSec = -1
            return@LaunchedEffect
        }
        while (true) {
            val remain = ((sleepTimerEndAt - System.currentTimeMillis()) / 1000L).toInt()
            sleepTimerRemainingSec = remain
            if (remain <= 0) {
                persistProgressNow()
                onExit()
                return@LaunchedEffect
            }
            delay(1000L)
        }
    }

    /** H12 媒体信息：从播放器与当前文件快照 */

    // Natural Android Back gesture handling（触屏兜底；TV 返回键在 handleTvKey 分层处理）
    BackHandler {
        when {
            activeDrawer != DrawerType.NONE -> {
                // 3.6 三级：媒体信息面板先退回「更多」面板（或直接退回错误面板），再关面板
                if (activeDrawer == DrawerType.MORE && mediaInfoOpen) {
                    mediaInfoOpen = false
                    if (mediaInfoOpenedFromError) {
                        mediaInfoOpenedFromError = false
                        activeDrawer = DrawerType.NONE
                    }
                } else {
                    activeDrawer = DrawerType.NONE
                }
            }
            panelVisible -> {
                clearNonFatalPanel()
                persistProgressNow(isStop = true)
                onExit()
            }
            else -> {
                persistProgressNow()
                onExit()
            }
        }
    }

    fun switchResolution(variant: VideoVariant, persistPreference: Boolean = true) {
        if (variant.resolution == activeVariant?.resolution && variant.url == activeVariant?.url) {
            activeDrawer = DrawerType.NONE
            return
        }
        val savedPos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val shouldPlay = exoPlayer.playWhenReady
        activeDrawer = DrawerType.NONE
        if (persistPreference && !isEmby) {
            store.updatePrefs { it.copy(preferredResolution = variant.resolution) }
            fallbackState.seriesSessionHint = null
        }

        val gen = ++loadGeneration
        val needRefresh = !isEmby && !isWebDav && !isSmb &&
            (streamInfo?.expiresAt ?: 0L) - System.currentTimeMillis() < 60_000L
        scope.launch {
            var targetVariant = variant
            if (needRefresh && currentFid.isNotBlank()) {
                subStatusToast = "正在刷新 ${variant.label} 播放流…"
                val fresh = runCatching {
                    fetchStreamForCurrent(
                        prefer = store.prefs.preferredResolution,
                        forceRefresh = true,
                        explicitManualResolution = variant.resolution
                    )
                }.getOrNull()
                if (gen != loadGeneration) return@launch
                if (fresh != null) {
                    streamInfo = fresh
                    targetVariant = fresh.selected
                }
            }
            if (gen != loadGeneration) return@launch

            activeVariant = targetVariant
            originalDirectRetryCount = 0
            decodeRetryCount = 0
            otherRetryCount = 0
            keepOriginalRetryAttempt = 0
            keepOriginalToastShown = false
            bufferWaitRetryAttempt = 0
            fallbackState.resetBufferWait()
            resetFallbackLadderState()
            if (targetVariant.isTranscode) {
                fallbackState.fallbackStage = PlaybackFallbackStage.TRANSCODE
                fallbackState.fallbackStatusNote = "手动切换：${targetVariant.label}"
            }
            fallbackState.markNewAttempt()
            containerRebuildRetried = false
            streamListForceRefreshedOnError = false
            clearNonFatalPanel()
            resetPullRateMeters()
            degradedFromOriginalNotice = false
            triedFallbackUrls.clear()
            refreshedOnError = false
            embeddedCaptionText = ""
            embeddedCaptionLines = emptyList()
            embeddedCaptionBitmaps = emptyList()
            val resolvedUrl = resolvePlayableUrlAndHeaders(targetVariant, currentProvider, currentFile)
            // Preserve embedded subtitle preference across resolution switch (re-matched in onTracksChanged)
            if (activeSubId.startsWith("emb_") || activeSubId == "auto") {
                activeSubId = "auto"
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setPreferredTextLanguages("zh", "chi", "zho", "zh-CN", "zh-Hans", "zh-Hant", "cmn", "en")
                    .setSelectUndeterminedTextLanguage(true)
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .build()
            } else if (activeSubId == "off" || externalCues.isNotEmpty()) {
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            }
            exoPlayer.setMediaItem(buildExoMediaItem(targetVariant, resolvedUrl))
            exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
            exoPlayer.prepare()
            if (savedPos > 1000L) exoPlayer.seekTo(savedPos)
            exoPlayer.playWhenReady = shouldPlay
            subStatusToast = "已切换至 ${targetVariant.label}"
        }
    }

    fun selectCloudSubtitle(sub: SubtitleTrack) {
        applyCloudSubtitleInternal(sub, isManual = true)
    }

    fun selectEmbeddedSubtitle(opt: EmbeddedTrackOption) {
        applyEmbeddedSubtitleInternal(opt, isManual = true)
    }

    fun disableSubtitles() {
        applyDisableSubtitlesInternal(isManual = true)
    }

    fun selectAudioTrack(opt: EmbeddedTrackOption) {
        activeAudioId = opt.id
        preferredAudioLabel = opt.label
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(opt.group.mediaTrackGroup, opt.trackIndex))
            .build()
        activeDrawer = DrawerType.NONE
        subStatusToast = "已切换音轨：${opt.label}"
    }

    val activeEmbeddedSubTrack = remember(embeddedSubTracks, activeSubId) {
        embeddedSubTracks.firstOrNull { it.id == activeSubId }
    }
    val isCurrentSubBitmap = remember(activeSubId, externalCues, activeEmbeddedSubTrack, embeddedCaptionBitmaps) {
        activeSubId != "off" && externalCues.isEmpty() &&
            (BilingualSubtitleHelper.isBitmapMimeType(activeEmbeddedSubTrack?.sampleMimeType) ||
                embeddedCaptionBitmaps.isNotEmpty())
    }
    val externalTrackIsBilingual = remember(externalCues) {
        BilingualSubtitleHelper.isBilingualTrack(externalCues)
    }
    val isBilingualSupported = activeSubId != "off" && !isCurrentSubBitmap &&
        if (externalCues.isNotEmpty()) externalTrackIsBilingual else embeddedTrackDetectedBilingual
    val bilingualTransformActive = bilingualEnZh && isBilingualSupported

    val activeCaptionLines = remember(externalCues, embeddedCaptionLines, positionMs, subOffsetMs, activeSubId) {
        when {
            activeSubId == "off" -> emptyList()
            externalCues.isNotEmpty() -> BilingualSubtitleHelper.extractCueLines(
                SubtitleDecoder.activeCuesAt(externalCues, positionMs, subOffsetMs)
            )
            else -> embeddedCaptionLines
        }
    }
    val activeCaption = remember(activeCaptionLines) {
        activeCaptionLines.joinToString("\n") { it.text }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(
                if (isTvDevice) {
                    Modifier
                        .focusRequester(rootFocus)
                        .focusable(interactionSource = rootInteraction)
                        .onFocusChanged { rootHasFocus = it.hasFocus }
                        .onPreviewKeyEvent { handleTvKey(it) }
                } else Modifier
            )
    ) {
        // 1. Native Media3 Hardware Video Surface
        // IMPORTANT: Hide PlayerView's built-in SubtitleView so ONLY our unified Obsidian Compose
        // subtitle overlay renders embedded & external subtitles (prevents duplicate dual captions!).
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    keepScreenOn = true
                    resizeMode = aspectMode.resizeMode
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    setBackgroundColor(android.graphics.Color.BLACK)
                    subtitleView?.visibility = View.GONE
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                view.resizeMode = aspectMode.resizeMode
                if (view.subtitleView?.visibility != View.GONE) {
                    view.subtitleView?.visibility = View.GONE
                }
            }
        )

        // 3. Obsidian Cinema Subtitle Overlay (text + PGS/VobSub bitmap embedded subs, fullscreen & PiP!)
        // 3.4 字幕避让：控制条出现时上移到其上方（打磨后底栏约 75dp）
        val subtitleBottomPad = when {
            isInPip -> 8.dp
            controlsVisible -> 90.dp
            else -> 28.dp
        }
        if (activeSubId != "off" && externalCues.isEmpty() && embeddedCaptionBitmaps.isNotEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(0.86f)
                    .padding(bottom = subtitleBottomPad)
            ) {
                embeddedCaptionBitmaps.forEach { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else if (activeCaptionLines.isNotEmpty()) {
            // Transparent subtitle background (external & embedded text); readability via crisp stroke + shadow
            val captionFontSize = if (isInPip) 11.sp else subSizeSp.sp
            val captionLineHeight = if (isInPip) 14.sp else (subSizeSp * 1.32f).sp
            val strokeWidthPx = if (isInPip) 3f else (subSizeSp * 0.24f).coerceIn(4.5f, 11f)
            val captionColor = resolveSubtitleColor(subColorId)
            val (captionFamily, captionWeight) = resolveSubtitleFont(subFontId)
            val useSpannableRenderer = isBilingualSupported ||
                bilingualTransformActive ||
                activeCaptionLines.any { it.color != null || it.fontSizeHint != null || it.posXFrac != null }
            if (useSpannableRenderer) {
                val baseSizePx = with(LocalDensity.current) { captionFontSize.toPx() }
                val androidTypeface = remember(subFontId) { resolveAndroidSubtitleTypeface(subFontId) }
                val styledLines = remember(
                    activeCaptionLines,
                    baseSizePx,
                    subColorId,
                    subBilingualZhColorId,
                    subBilingualEnColorId,
                    bilingualTransformActive
                ) {
                    BilingualSubtitleHelper.formatLines(
                        lines = activeCaptionLines,
                        baseSizePx = baseSizePx.roundToInt(),
                        defaultColorId = subColorId,
                        bilingualEnZh = bilingualTransformActive,
                        bilingualZhColorId = subBilingualZhColorId,
                        bilingualEnColorId = subBilingualEnColorId
                    )
                }
                val positionedGroups = remember(styledLines) {
                    styledLines
                        .filter { it.posXFrac != null && it.posYFrac != null }
                        .groupBy { (it.posXFrac ?: 0.5f) to (it.posYFrac ?: 0.5f) }
                        .entries
                        .map { it.key to it.value }
                }
                val bottomLines = remember(styledLines) {
                    styledLines.filter { it.posXFrac == null || it.posYFrac == null }
                }
                if (positionedGroups.isNotEmpty()) {
                    androidx.compose.ui.layout.Layout(
                        content = {
                            positionedGroups.forEach { (_, groupLines) ->
                                AndroidView(
                                    factory = { ctx -> OutlinedSpannableSubtitleView(ctx) },
                                    update = { view ->
                                        view.render(
                                            styledLines = groupLines,
                                            baseSizePx = baseSizePx,
                                            strokeWidthPx = strokeWidthPx,
                                            typeface = androidTypeface
                                        )
                                    }
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    ) { measurables, constraints ->
                        val w = constraints.maxWidth
                        val h = constraints.maxHeight
                        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
                        val placeables = measurables.map { it.measure(childConstraints) }
                        layout(w, h) {
                            placeables.forEachIndexed { idx, placeable ->
                                val (px, py) = positionedGroups[idx].first
                                val margin = 16
                                val maxX = (w - placeable.width - margin).coerceAtLeast(margin)
                                val maxY = (h - placeable.height - margin).coerceAtLeast(margin)
                                val x = (w * px - placeable.width / 2f).roundToInt().coerceIn(margin, maxX)
                                val y = (h * py - placeable.height / 2f).roundToInt().coerceIn(margin, maxY)
                                placeable.placeRelative(x, y)
                            }
                        }
                    }
                }
                if (bottomLines.isNotEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = if (isInPip) 10.dp else 36.dp)
                            .padding(bottom = subtitleBottomPad)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        AndroidView(
                            factory = { ctx -> OutlinedSpannableSubtitleView(ctx) },
                            update = { view ->
                                view.render(
                                    styledLines = bottomLines,
                                    baseSizePx = baseSizePx,
                                    strokeWidthPx = strokeWidthPx,
                                    typeface = androidTypeface
                                )
                            }
                        )
                    }
                }
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = if (isInPip) 10.dp else 36.dp)
                        .padding(bottom = subtitleBottomPad)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = activeCaption,
                        style = TextStyle(
                            color = Color.Black.copy(alpha = 0.92f),
                            fontSize = captionFontSize,
                            lineHeight = captionLineHeight,
                            fontFamily = captionFamily,
                            fontWeight = captionWeight,
                            textAlign = TextAlign.Center,
                            drawStyle = Stroke(width = strokeWidthPx, join = StrokeJoin.Round),
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.85f),
                                offset = Offset(0f, 2.5f),
                                blurRadius = 8f
                            )
                        )
                    )
                    Text(
                        text = activeCaption,
                        style = TextStyle(
                            color = captionColor,
                            fontSize = captionFontSize,
                            lineHeight = captionLineHeight,
                            fontFamily = captionFamily,
                            fontWeight = captionWeight,
                            textAlign = TextAlign.Center,
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.55f),
                                offset = Offset(0f, 1.5f),
                                blurRadius = 3f
                            )
                        )
                    )
                }
            }
        }

        // 4. Loading / Buffering / Error Overlays
        if (loadingStream || buffering) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.align(Alignment.Center)
            ) {
                CircularProgressIndicator(color = Color.White.copy(alpha = 0.85f), strokeWidth = 3.dp)
                if (loadingStream) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = when {
                            isEmby -> "正在连接 Emby 视频流…"
                            isSmb -> "正在连接 SMB 视频流…"
                            isWebDav -> "正在连接 WebDAV 视频流…"
                            is115 -> "正在连接 115 高清流…"
                            else -> "正在连接夸克高清流…"
                        },
                        color = ObsidianColors.TextPrimary,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        // 非终止错误提示面板（区分「解码失败」与「直链不可用」；保留视频帧，默认聚焦重试按钮）
        LaunchedEffect(panelTitle, mediaInfoOpen) {
            if (panelTitle.isNotBlank() && !mediaInfoOpen) {
                delay(80L)
                runCatching { panelPrimaryFocus.requestFocus() }
            }
        }
        if (panelVisible && !isInPip && !mediaInfoOpen) {
            val panelShape = RoundedCornerShape(24.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .clip(panelShape)
                    .background(Color(0xEB18181C))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.06f), Color.Transparent)
                        )
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.14f), panelShape)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 26.dp, vertical = 22.dp)
                ) {
                    Text(
                        text = panelTitle,
                        color = if (panelIsDecodeFailure) Color(0xFFFFC857) else Color(0xFFFF8A80),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = panelMessage,
                        color = Color(0xFFF2F2F7).copy(alpha = 0.88f),
                        fontSize = 13.5.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PlayerActionPill(
                            label = panelPrimaryLabel,
                            icon = Icons.Rounded.Refresh,
                            emphasized = true,
                            focusRequester = panelPrimaryFocus,
                            onClick = {
                                val resume = panelResumePosMs
                                val curr = activeVariant
                                clearNonFatalPanel()
                                resetFallbackLadderState()
                                fallbackState.resetBufferWait()
                                decodeRetryCount = 0
                                bufferWaitRetryAttempt = 0
                                if (curr != null) {
                                    fallbackState.markNewAttempt()
                                    resetPullRateMeters()
                                    val resolved = resolvePlayableUrlAndHeaders(curr, currentProvider, currentFile)
                                    exoPlayer.setMediaItem(buildExoMediaItem(curr, resolved))
                                    exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
                                    exoPlayer.prepare()
                                    if (resume > 1000L) exoPlayer.seekTo(resume)
                                    exoPlayer.playWhenReady = true
                                } else {
                                    retryToken++
                                }
                            }
                        )
                        if (panelShowTranscodeBtn) {
                            PlayerActionPill(
                                label = "切换转码播放",
                                emphasized = false,
                                onClick = {
                                    val fb = pickDecodeTranscodeFallback(streamInfo?.all.orEmpty())
                                        ?: QuarkStreamSelector.pickTranscodeFallback(
                                            variants = streamInfo?.all.orEmpty(),
                                            preferredResolution = store.prefs.preferredResolution
                                        )
                                    clearNonFatalPanel()
                                    if (fb != null) {
                                        switchResolution(fb, persistPreference = false)
                                    } else {
                                        subStatusToast = "无可用转码流"
                                    }
                                }
                            )
                        }
                        if (fallbackState.panelAllowManualSoftware) {
                            PlayerActionPill(
                                label = "尝试软解",
                                emphasized = false,
                                onClick = {
                                    val resume = panelResumePosMs
                                    clearNonFatalPanel()
                                    buffering = true
                                    fallbackState.hdr10FallbackActiveRef.set(false)
                                    fallbackState.forceSoftwareOnlyVideoRef.set(true)
                                    fallbackState.softwareFallbackAttempted = true
                                    fallbackState.fallbackStage = PlaybackFallbackStage.SOFTWARE_DECODE
                                    fallbackState.fallbackStatusNote = "手动软解尝试"
                                    fallbackState.pendingSuccessToast = "已切换至软件解码播放"
                                    fallbackState.recordTrailStep("手动触发软解")
                                    fallbackState.markNewAttempt()
                                    subStatusToast = "正在尝试软件解码…"
                                    exoPlayer.stop()
                                    exoPlayer.prepare()
                                    if (resume > 1000L) exoPlayer.seekTo(resume)
                                    exoPlayer.playWhenReady = true
                                }
                            )
                        }
                        PlayerActionPill(
                            label = "诊断信息",
                            emphasized = false,
                            onClick = {
                                mediaInfoOpenedFromError = true
                                activeDrawer = DrawerType.MORE
                                mediaInfoOpen = true
                            }
                        )
                        PlayerActionPill(
                            label = "返回",
                            emphasized = false,
                            onClick = {
                                clearNonFatalPanel()
                                persistProgressNow(isStop = true)
                                onExit()
                            }
                        )
                    }
                }
            }
        }

        if (errorMsg.isNotBlank() && !isInPip && !mediaInfoOpen) {
            val errShape = RoundedCornerShape(24.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .clip(errShape)
                    .background(Color(0xEB18181C))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.06f), Color.Transparent)
                        )
                    )
                    .border(1.dp, Color(0xFFFF8A80).copy(alpha = 0.35f), errShape)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 26.dp, vertical = 22.dp)
                ) {
                    Text(
                        text = errorMsg,
                        color = Color(0xFFFF8A80),
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PlayerActionPill(
                            label = "重新加载",
                            icon = Icons.Rounded.Refresh,
                            emphasized = true,
                            onClick = { retryToken++ }
                        )
                        PlayerActionPill(
                            label = "诊断信息",
                            emphasized = false,
                            onClick = {
                                mediaInfoOpenedFromError = true
                                activeDrawer = DrawerType.MORE
                                mediaInfoOpen = true
                            }
                        )
                        PlayerActionPill(
                            label = "返回",
                            emphasized = false,
                            onClick = onExit
                        )
                    }
                }
            }
        }

        // 5. Gesture Feedback Floating Pill HUD
        if (gestureKind != GestureOverlayKind.NONE && !isInPip) {
            val align = when (gestureKind) {
                GestureOverlayKind.SPEED_2X -> Alignment.TopCenter
                GestureOverlayKind.DOUBLE_TAP_LEFT -> Alignment.CenterStart
                GestureOverlayKind.DOUBLE_TAP_RIGHT -> Alignment.CenterEnd
                else -> Alignment.Center
            }
            Box(
                modifier = Modifier
                    .align(align)
                    .padding(horizontal = 42.dp, vertical = 28.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xEB18181C))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    val icon = when (gestureKind) {
                        GestureOverlayKind.BRIGHTNESS -> Icons.Rounded.Brightness6
                        GestureOverlayKind.VOLUME -> Icons.AutoMirrored.Rounded.VolumeUp
                        GestureOverlayKind.SPEED_2X, GestureOverlayKind.DOUBLE_TAP_RIGHT -> Icons.Rounded.FastForward
                        GestureOverlayKind.DOUBLE_TAP_LEFT -> Icons.Rounded.FastRewind
                        else -> Icons.Rounded.PlayArrow
                    }
                    Icon(icon, null, tint = Color(0xFFF2F2F7), modifier = Modifier.size(18.dp))
                    Text(gestureText, color = Color(0xFFF2F2F7), fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                }
            }
        }

        // 6a. Slow-network buffering prompt (NEVER steals remote focus; user chooses keep waiting or manual downgrade)
        if (!isInPip && fallbackState.slowNetworkPromptVisible && !panelVisible && errorMsg.isBlank() && activeDrawer == DrawerType.NONE) {
            val hasManualDegradeTarget = pickDecodeTranscodeFallback(streamInfo?.all.orEmpty()) != null ||
                QuarkStreamSelector.pickTranscodeFallback(
                    variants = streamInfo?.all.orEmpty(),
                    preferredResolution = store.prefs.preferredResolution
                ) != null
            SlowNetworkWaitBanner(
                detail = fallbackState.slowNetworkPromptDetail,
                isTvDevice = isTvDevice,
                canManualDegrade = hasManualDegradeTarget,
                focusEnabled = !isTvDevice || fallbackState.slowNetworkPromptFocused,
                waitFocusRequester = fallbackState.slowNetworkWaitBtnFocus,
                onKeepWaiting = {
                    fallbackState.clearSlowNetworkPrompt()
                    fallbackState.slowNetworkWaitExtensionCount += 1
                    subStatusToast = "已继续等待缓冲，不自动降级"
                    if (isTvDevice) {
                        runCatching {
                            if (controlsVisible) scrubberFocus.requestFocus() else rootFocus.requestFocus()
                        }
                    }
                },
                onManualDegrade = {
                    val fb = pickDecodeTranscodeFallback(streamInfo?.all.orEmpty())
                        ?: QuarkStreamSelector.pickTranscodeFallback(
                            variants = streamInfo?.all.orEmpty(),
                            preferredResolution = store.prefs.preferredResolution
                        )
                    fallbackState.clearSlowNetworkPrompt()
                    if (fb != null) {
                        val curr = activeVariant
                        if (curr != null) triedFallbackUrls.add(curr.url)
                        fallbackState.fallbackStage = PlaybackFallbackStage.TRANSCODE
                        fallbackState.fallbackStatusNote = "手动降级：${fb.label}"
                        fallbackState.recordTrailStep("弱网手动降级 → ${fb.label}")
                        switchToVariantInPlace(
                            target = fb,
                            toast = "已手动降级至 ${fb.label} 播放",
                            markDegraded = isQuarkProvider && curr != null && QuarkStreamSelector.isOriginalVariant(curr),
                            resumeAtMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                        )
                    } else {
                        subStatusToast = "当前片源无可用降级档位，继续缓冲"
                    }
                    if (isTvDevice) {
                        runCatching {
                            if (controlsVisible) scrubberFocus.requestFocus() else rootFocus.requestFocus()
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .displayCutoutPadding()
                    .padding(top = if (controlsVisible) 84.dp else 26.dp, start = 24.dp, end = 24.dp)
            )
        }

        // 6. Resume / Toast / Timeline Mismatch Pill
        val activeMismatch = onlineTimelineWarning?.takeIf { it.isMismatch && !timelineWarningDismissed }
        if (!isInPip && activeMismatch != null && activeDrawer == DrawerType.NONE) {
            val hasNextCand = assrtResults.size > 1
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xE818181C),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .displayCutoutPadding()
                    .padding(start = 20.dp, bottom = if (controlsVisible) 96.dp else 28.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = SubtitleTimelineValidator.WARNING_TITLE,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "字幕 ${SubtitleTimelineValidator.formatCompactHms(activeMismatch.subtitleDurationMs)} / 视频 ${SubtitleTimelineValidator.formatCompactHms(activeMismatch.videoDurationMs)}",
                            color = Color.White.copy(alpha = 0.68f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (hasNextCand) {
                        SubtitleActionChip(
                            label = "换下一个候选",
                            emphasized = true,
                            onClick = { switchToNextOnlineCandidate() }
                        )
                    }
                    SubtitleActionChip(
                        label = "忽略",
                        emphasized = false,
                        onClick = { timelineWarningDismissed = true }
                    )
                }
            }
        } else if (!isInPip && (resumeBannerText.isNotBlank() || subStatusToast.isNotBlank())) {
            val isResume = resumeBannerText.isNotBlank()
            PlayerStatusToastPill(
                text = if (isResume) resumeBannerText else subStatusToast,
                actionLabel = if (isResume) "从头播放" else null,
                onActionClick = if (isResume) {
                    {
                        exoPlayer.seekTo(0L)
                        positionMs = 0L
                        resumeBannerText = ""
                    }
                } else null,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .displayCutoutPadding()
                    .padding(start = 24.dp, bottom = if (controlsVisible) 98.dp else 28.dp)
            )
        }

        // 7. Auto Next-Episode Countdown Banner
        val nextEpFile = nextEpisodeFile()
        if (!isInPip && nextEpCountdown >= 0 && nextEpFile != null) {
            val nextFile = nextEpFile
            val nextIdx = if (currentFileIndex + 1 < files.size) currentFileIndex + 1 else 0
            val bannerShape = RoundedCornerShape(20.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .displayCutoutPadding()
                    .padding(24.dp)
                    .clip(bannerShape)
                    .background(Color(0xEB18181C))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), bannerShape)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Column {
                        Text(
                            "${nextEpCountdown} 秒后自动播放下一集",
                            color = Color(0xFF9A9AA1),
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            nextFile.displayEpisodeLabel(nextIdx),
                            color = Color(0xFFF2F2F7),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    PlayerActionPill(
                        label = "立即播放",
                        icon = Icons.Rounded.PlayArrow,
                        emphasized = true,
                        onClick = {
                            nextEpCountdown = -1
                            persistProgressNow()
                            nextFile.season?.let { if (seasonKnown) activeSeason = it }
                            currentFidState = nextFile.fid
                        }
                    )
                    PlayerActionPill(
                        label = "取消",
                        emphasized = false,
                        onClick = { nextEpCountdown = -1 }
                    )
                }
            }
        }

        // 8/9. 顶栏与底栏（Q7：屏幕锁定按钮与画中画入口已按项目方要求整体移除）

        // 9. Top & Bottom Obsidian Cinema Control Bars
        if (!isInPip) {
            // Top Bar（3.4 打磨：去掉标题栏与规格行，只留 左上小玻璃返回钮 + 小号时钟）
            AnimatedVisibility(
                visible = controlsVisible && activeDrawer == DrawerType.NONE,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 },
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
                        .displayCutoutPadding()
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                ) {
                    // 3.5：左上角只留小号时钟；返回走遥控器返回键（handleTvKey 分层：抽屉→关OSD→退出）
                    val clockText = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                        .format(java.util.Date())
                    Text(
                        text = clockText,
                        color = Color.White.copy(alpha = 0.80f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )

                    // 旋转（仅触屏设备；TV 上会转成竖屏窗口且无意义，画面比例入口在「更多」抽屉）
                    if (!isTvDevice) {
                        Spacer(Modifier.width(12.dp))
                        val rotInteraction = remember { MutableInteractionSource() }
                        val rotFocused by rotInteraction.collectIsFocusedAsState()
                        val rotScale by animateFloatAsState(
                            targetValue = if (rotFocused) 1.10f else 1f,
                            animationSpec = tween(durationMillis = 200),
                            label = "rotBtnScale"
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .graphicsLayer {
                                    scaleX = rotScale
                                    scaleY = rotScale
                                }
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (rotFocused) Color.White else Color.White.copy(alpha = 0.12f))
                                .border(1.dp, if (rotFocused) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.25f), CircleShape)
                                .clickable(
                                    interactionSource = rotInteraction,
                                    indication = null,
                                    onClick = {
                                        onToggleOrientation()
                                        hudAutoHideTrigger++
                                    }
                                )
                        ) {
                            Icon(
                                Icons.Rounded.ScreenRotation,
                                "旋转画面",
                                tint = if (rotFocused) Color(0xFF12151C) else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Bottom Controls Bar（v75 统一 Qplayer 风格：三层布局 = 信息/按钮行 → 进度条 → 时间行，焦点顺序不变）
            AnimatedVisibility(
                visible = (controlsVisible || store.prefs.playerProgressAlwaysOn) &&
                    activeDrawer == DrawerType.NONE,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                val btnSize = (config.screenHeightDp * 0.062f).dp.coerceIn(32.dp, 38.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.42f to Color.Black.copy(alpha = 0.34f),
                                1f to Color.Black.copy(alpha = 0.72f)
                            )
                        )
                        .displayCutoutPadding()
                        .padding(horizontal = 24.dp, vertical = 10.dp)
                ) {
                    val isTvItem = mediaItem?.isTv == true
                    // 3.4「没有的功能不加假按钮」：对当前媒体不成立的入口直接不显示
                    val showNext = isTvItem && nextEpisodeFile() != null
                    val showEpisodes = isTvItem && files.size > 1
                    val showAudio = embeddedAudioTracks.isNotEmpty()
                    // 码率：源数据明显异常（<100kbps 却是高清流）时不显示，避免误导
                    val bitrateText = activeVariant?.bitrate?.takeIf { it >= 100_000L }?.let {
                        if (it >= 1_000_000L) String.format(java.util.Locale.US, "%.1f Mbps", it / 1_000_000.0)
                        else "${it / 1000} kbps"
                    }

                    // 层1：左下信息（集数+片名两行） / 右下 Qplayer 圆角图标按钮排
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            if (isTvItem && currentFile != null) {
                                Text(
                                    text = currentFile.displayEpisodeLabel(currentFileIndex),
                                    color = Color(0xFFF2F2F7),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(1.dp))
                            }
                            Text(
                                text = mediaItem?.title ?: displayTitle,
                                color = Color(0xFFF2F2F7).copy(alpha = if (isTvItem) 0.72f else 0.92f),
                                fontWeight = if (isTvItem) FontWeight.Medium else FontWeight.SemiBold,
                                fontSize = if (isTvItem) 12.sp else 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.onFocusChanged { menuRowFocused = it.hasFocus }
                        ) {
                            PlayerRoundButton(
                                icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                label = if (isPlaying) "暂停" else "播放",
                                tag = "play",
                                onFocusedTagChange = { focusedRoundTag = it },
                                diameter = btnSize,
                                focusRequester = bottomBarFocus,
                                onClick = {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    hudAutoHideTrigger++
                                }
                            )
                            if (showNext) {
                                PlayerRoundButton(
                                    icon = Icons.Rounded.SkipNext,
                                    label = "下一集",
                                    tag = "next",
                                    onFocusedTagChange = { focusedRoundTag = it },
                                    diameter = btnSize,
                                    focusRequester = nextEpBtnFocus,
                                    onClick = {
                                        persistProgressNow()
                                        nextEpisodeFile()?.let { nf ->
                                            nf.season?.let { if (seasonKnown) activeSeason = it }
                                            currentFidState = nf.fid
                                        }
                                    }
                                )
                            }
                            if (showEpisodes) {
                                PlayerRoundButton(
                                    icon = Icons.AutoMirrored.Rounded.List,
                                    label = "选集",
                                    tag = "episodes",
                                    onFocusedTagChange = { focusedRoundTag = it },
                                    diameter = btnSize,
                                    focusRequester = pillFocusRequesters[DrawerType.EPISODES],
                                    onClick = { activeDrawer = DrawerType.EPISODES }
                                )
                            }
                            if (showAudio) {
                                PlayerRoundButton(
                                    icon = Icons.Rounded.Audiotrack,
                                    label = "音轨",
                                    tag = "audio",
                                    onFocusedTagChange = { focusedRoundTag = it },
                                    highlight = true,
                                    diameter = btnSize,
                                    focusRequester = pillFocusRequesters[DrawerType.AUDIO],
                                    onClick = { activeDrawer = DrawerType.AUDIO }
                                )
                            }
                            PlayerRoundButton(
                                icon = Icons.Rounded.Subtitles,
                                label = "字幕",
                                tag = "subtitle",
                                onFocusedTagChange = { focusedRoundTag = it },
                                highlight = activeSubId != "off" && (externalCues.isNotEmpty() || activeSubId.startsWith("emb_")),
                                diameter = btnSize,
                                focusRequester = pillFocusRequesters[DrawerType.SUBTITLE],
                                onClick = { activeDrawer = DrawerType.SUBTITLE }
                            )
                            PlayerRoundButton(
                                icon = Icons.Rounded.Speed,
                                label = "倍速",
                                tag = "speed",
                                onFocusedTagChange = { focusedRoundTag = it },
                                highlight = playbackSpeed != 1.0f,
                                activeBadgeText = if (playbackSpeed != 1.0f) {
                                    if (playbackSpeed % 1f == 0f) "${playbackSpeed.toInt()}×" else "${playbackSpeed}×"
                                } else null,
                                diameter = btnSize,
                                focusRequester = pillFocusRequesters[DrawerType.SPEED],
                                onClick = { activeDrawer = DrawerType.SPEED }
                            )
                            PlayerRoundButton(
                                icon = Icons.Rounded.Hd,
                                label = activeVariant?.shortBadge?.takeIf { it.isNotBlank() } ?: "画质",
                                tag = "quality",
                                onFocusedTagChange = { focusedRoundTag = it },
                                highlight = activeVariant?.resolution.equals("4k", true),
                                diameter = btnSize,
                                focusRequester = pillFocusRequesters[DrawerType.QUALITY],
                                onClick = { activeDrawer = DrawerType.QUALITY }
                            )
                            PlayerRoundButton(
                                icon = Icons.Rounded.MoreHoriz,
                                label = "更多",
                                tag = "more",
                                onFocusedTagChange = { focusedRoundTag = it },
                                diameter = btnSize,
                                focusRequester = pillFocusRequesters[DrawerType.MORE],
                                onClick = { activeDrawer = DrawerType.MORE }
                            )
                        }
                    }

                    // 登记显式焦点链（视觉顺序 = 组合顺序）；只登记实际显示的按钮
                    SideEffect {
                        roundFocusTags = buildList {
                            add(Triple("play", bottomBarFocus, true))
                            if (showNext) add(Triple("next", nextEpBtnFocus, true))
                            if (showEpisodes) add(Triple("episodes", pillFocusRequesters[DrawerType.EPISODES]!!, true))
                            if (showAudio) add(Triple("audio", pillFocusRequesters[DrawerType.AUDIO]!!, true))
                            add(Triple("subtitle", pillFocusRequesters[DrawerType.SUBTITLE]!!, true))
                            add(Triple("speed", pillFocusRequesters[DrawerType.SPEED]!!, true))
                            add(Triple("quality", pillFocusRequesters[DrawerType.QUALITY]!!, true))
                            add(Triple("more", pillFocusRequesters[DrawerType.MORE]!!, true))
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // 层2：全宽细进度条（默认焦点在此；左右快进/快退，UP 进上方菜单按钮排）
                    // Emby 使用服务端章节；夸克/SMB/WebDAV/115 使用按需解析的 MKV 真实章节；无章节时保持完整整条
                    val activeChapters = remember(isEmby, currentFile, mediaItem?.embyDetail, fallbackState.containerChapters) {
                        PlayerChapterScrubberHelper.resolveActiveChapters(
                            isEmby = isEmby,
                            fileChapters = currentFile?.embyChapters,
                            detailChapters = mediaItem?.embyDetail?.chapters,
                            containerChapters = fallbackState.containerChapters
                        )
                    }
                    CinemaScrubberBar(
                        progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                        buffered = if (durationMs > 0L) (bufferedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                        isScrubbing = isScrubbing,
                        previewMs = if (isScrubbing) scrubTargetMs.takeIf { it > 0L } else null,
                        previewOffsetMs = if (isScrubbing) scrubTargetMs - scrubAnchorMs else null,
                        chapters = activeChapters,
                        durationMs = durationMs,
                        currentPositionMs = positionMs,
                        focusRequester = scrubberFocus,
                        onFocusedChanged = { scrubberFocused = it },
                        onScrubChange = { frac ->
                            if (durationMs <= 0L) return@CinemaScrubberBar // 时长未就绪，忽略拖动
                            if (!isScrubbing) scrubAnchorMs = positionMs
                            isScrubbing = true
                            scrubTargetMs = (frac * durationMs).toLong()
                            positionMs = scrubTargetMs
                            hudAutoHideTrigger++
                        },
                        onScrubFinish = { frac ->
                            if (durationMs <= 0L) return@CinemaScrubberBar // 时长未就绪，忽略点击
                            val target = (frac * durationMs).toLong()
                            scrubTargetMs = target
                            positionMs = target
                            resetPullRateMeters()
                            exoPlayer.seekTo(target)
                            isScrubbing = false
                            hudAutoHideTrigger++
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(2.dp))

                    // 层3：时间行（等宽数字）——左：当前时间 · 码率，右：剩余时间
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = formatDurationMs(positionMs),
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace
                        )
                        if (bitrateText != null) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = bitrateText,
                                color = Color.White.copy(alpha = 0.50f),
                                fontSize = 10.sp
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "-${formatDurationMs((durationMs - positionMs).coerceAtLeast(0L))}",
                            color = Color.White.copy(alpha = 0.75f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        // 10. 右侧全高侧栏（方案 B：Infuse / Apple TV 风格，95% 不透明深黑底彻底杜绝穿字）
        AnimatedVisibility(
            visible = !isInPip && activeDrawer != DrawerType.NONE &&
                !(activeDrawer == DrawerType.MORE && mediaInfoOpen),
            enter = fadeIn() + slideInHorizontally { it },
            exit = fadeOut() + slideOutHorizontally { it },
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            if (activeDrawer == DrawerType.MORE && !mediaInfoOpen) {
                PlayerSideDrawer(
                    width = (config.screenWidthDp * 0.32f).dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp, vertical = 20.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                    // 标题行：功能名 + 当前值
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "更多",
                            color = Color(0xFFF2F2F7),
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            modifier = Modifier.weight(1f)
                        )
                        val badge = activeVariant?.shortBadge?.takeIf { it.isNotBlank() }
                        if (badge != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            ) {
                                Text(badge, color = Color(0xFFF2F2F7), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.08f))
                    )
                    Spacer(Modifier.height(6.dp))

                    GlassSectionLabel("画面比例")
                    val aspectModes = AspectScaleMode.entries
                    GlassPillChoice(
                        options = aspectModes.map { it.label },
                        selectedIndex = aspectModes.indexOf(aspectMode),
                        focusRequester = drawerFirstFocus,
                        onPick = { idx ->
                            aspectMode = aspectModes[idx]
                            subStatusToast = "画面比例：${aspectModes[idx].label}"
                            hudAutoHideTrigger++
                        }
                    )

                    GlassSectionLabel("播放设置")
                    GlassOptionRow(
                        icon = Icons.Rounded.FastForward,
                        title = "自动连播下一集",
                        trailing = if (store.prefs.autoPlayNext) "开" else "关",
                        selected = store.prefs.autoPlayNext,
                        onClick = {
                            store.updatePrefs { it.copy(autoPlayNext = !it.autoPlayNext) }
                            hudAutoHideTrigger++
                        }
                    )
                    GlassOptionRow(
                        icon = Icons.Rounded.Tune,
                        title = "进度条常显",
                        trailing = if (store.prefs.playerProgressAlwaysOn) "开" else "关",
                        selected = store.prefs.playerProgressAlwaysOn,
                        onClick = {
                            store.updatePrefs { it.copy(playerProgressAlwaysOn = !it.playerProgressAlwaysOn) }
                            hudAutoHideTrigger++
                        }
                    )

                    GlassSectionLabel("定时关闭")
                    val remain = sleepTimerRemainingSec
                    if (remain > 0) {
                        GlassOptionRow(
                            icon = Icons.Rounded.TimerOff,
                            title = "取消定时",
                            trailing = "剩 ${remain / 60} 分",
                            selected = true,
                            onClick = { sleepTimerEndAt = 0L }
                        )
                    } else {
                        val sleepMins = listOf(15, 30, 60, 90)
                        GlassPillChoice(
                            options = sleepMins.map { "$it 分" },
                            selectedIndex = -1,
                            onPick = { idx ->
                                sleepTimerEndAt = System.currentTimeMillis() + sleepMins[idx] * 60_000L
                                hudAutoHideTrigger++
                            }
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    // 3.6 三级菜单：媒体信息入口行（BACK 从信息面板回到此行，再 BACK 关面板）
                    GlassOptionRow(
                        icon = Icons.Rounded.Info,
                        title = "媒体信息",
                        trailing = "›",
                        focusRequester = mediaInfoRowFocus,
                        onClick = { mediaInfoOpen = true }
                    )
                    }
                }
            } else if (activeDrawer != DrawerType.MORE) {
                val panelTitle = when (activeDrawer) {
                    DrawerType.QUALITY -> "画质切换"
                    DrawerType.SUBTITLE -> "字幕设置"
                    DrawerType.AUDIO -> "音轨选择"
                    DrawerType.SPEED -> "播放倍速"
                    DrawerType.EPISODES -> when {
                        seasonKnown -> "选集 · 第 $activeSeason 季 (${files.size})"
                        files.size > 1 -> "选集 (${files.size})"
                        else -> "选集"
                    }
                    else -> ""
                }
                val panelBadge = activeVariant?.shortBadge?.takeIf { it.isNotBlank() }
                PlayerSideDrawer(
                    width = (config.screenWidthDp * 0.32f).dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp, vertical = 20.dp)
                    ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            panelTitle,
                            color = Color(0xFFF2F2F7),
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (panelBadge != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            ) {
                                Text(panelBadge, color = Color(0xFFF2F2F7), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.08f))
                    )
                    Spacer(Modifier.height(8.dp))

                    when (activeDrawer) {
                        DrawerType.QUALITY -> {
                            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                val variants = streamInfo?.all.orEmpty()
                                // H8 修正：初始焦点落当前选中清晰度（匹配不到时兜底第一项）
                                val focusVariant = variants.firstOrNull { it.resolution == activeVariant?.resolution }
                                    ?: variants.firstOrNull()
                                variants.forEach { v ->
                                    GlassOptionRow(
                                        title = v.label,
                                        selected = v.resolution == activeVariant?.resolution,
                                        focusRequester = drawerFirstFocus.takeIf { v == focusVariant },
                                        onClick = { switchResolution(v) }
                                    )
                                }
                            }
                        }

                        DrawerType.AUDIO -> {
                            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                val origVariant = streamInfo?.all?.firstOrNull {
                                    it.resolution.equals("original", true) || it.resolution.equals("raw", true)
                                }
                                val isTranscodeSingleAudio = activeVariant != null &&
                                    !activeVariant!!.resolution.equals("original", true) &&
                                    !activeVariant!!.resolution.equals("raw", true) &&
                                    embeddedAudioTracks.size <= 1
                                // H8 修正：初始焦点落当前选中音轨（匹配不到时兜底第一项）
                                val focusTrack = embeddedAudioTracks.firstOrNull { it.id == activeAudioId }
                                    ?: embeddedAudioTracks.firstOrNull()
                                embeddedAudioTracks.forEach { tr ->
                                    GlassOptionRow(
                                        title = tr.label,
                                        trailing = if (!tr.supported) "不支持" else null,
                                        selected = tr.id == activeAudioId,
                                        focusRequester = drawerFirstFocus.takeIf { tr == focusTrack },
                                        onClick = { selectAudioTrack(tr) }
                                    )
                                }
                                if (isTranscodeSingleAudio && origVariant != null) {
                                    Spacer(Modifier.height(8.dp))
                                    GlassOptionRow(
                                        title = "切换原画直链获取完整音轨",
                                        trailing = "提示",
                                        onClick = { switchResolution(origVariant) }
                                    )
                                }
                            }
                        }

                        DrawerType.SPEED -> {
                            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 3.0f)
                                speeds.forEachIndexed { idx, sp ->
                                    GlassOptionRow(
                                        title = "${sp}×",
                                        trailing = if (sp == 1.0f) "正常速度" else null,
                                        selected = playbackSpeed == sp,
                                        focusRequester = drawerFirstFocus.takeIf { sp == playbackSpeed },
                                        onClick = {
                                            applyPlaybackSpeed(sp, persistPref = true)
                                            activeDrawer = DrawerType.NONE
                                        }
                                    )
                                }
                            }
                        }

                        DrawerType.SUBTITLE -> {
                            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                val origVariant = streamInfo?.all?.firstOrNull {
                                    it.resolution.equals("original", true) || it.resolution.equals("raw", true)
                                }
                                val isTranscodeWithoutSubs = activeVariant != null &&
                                    !activeVariant!!.resolution.equals("original", true) &&
                                    !activeVariant!!.resolution.equals("raw", true) &&
                                    embeddedSubTracks.isEmpty()
                                // H8 修正：初始焦点落当前选中字幕项；无匹配（含关闭/未知态）时兜底「关闭字幕」
                                val subFocusTaken = activeSubId.startsWith("assrt:") ||
                                    activeSubId.startsWith("cloud:") || activeSubId.startsWith("local:") ||
                                    embeddedSubTracks.any { it.id == activeSubId }
                                val savedManual = remember(subSelectionKey, activeSubId, userManualSubInSession) {
                                    store.getSubtitleSelection(subSelectionKey)
                                }
                                val tierSummary = buildString {
                                    append("当前：")
                                    append(activeSubtitleTier.label)
                                    if (savedManual != null) append(" · 已记住手动选择")
                                }
                                Text(
                                    text = tierSummary,
                                    color = Color.White.copy(alpha = 0.56f),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )

                                // 在线字幕时间轴偏差提示 + 一键换下一个候选
                                val drawerMismatch = onlineTimelineWarning?.takeIf { it.isMismatch }
                                if (drawerMismatch != null) {
                                    val durNote = "字幕 ${SubtitleTimelineValidator.formatCompactHms(drawerMismatch.subtitleDurationMs)} / 视频 ${SubtitleTimelineValidator.formatCompactHms(drawerMismatch.videoDurationMs)}"
                                    GlassOptionRow(
                                        title = SubtitleTimelineValidator.WARNING_TITLE,
                                        subtitle = if (assrtResults.size > 1) "$durNote · 点击一键换下一个候选" else durNote,
                                        trailing = if (assrtResults.size > 1) "换下一个" else "偏差过大",
                                        onClick = {
                                            if (assrtResults.size > 1) switchToNextOnlineCandidate()
                                        }
                                    )
                                }

                                GlassOptionRow(
                                    title = "关闭字幕",
                                    selected = activeSubId == "off",
                                    focusRequester = drawerFirstFocus.takeIf { !subFocusTaken },
                                    onClick = {
                                        disableSubtitles()
                                        activeDrawer = DrawerType.NONE
                                    }
                                )

                                // 一级：内封字幕轨
                                if (embeddedSubTracks.isNotEmpty()) {
                                    GlassSectionLabel("内封字幕")
                                    embeddedSubTracks.forEach { emb ->
                                        GlassOptionRow(
                                            title = emb.label,
                                            selected = activeSubId == emb.id,
                                            focusRequester = drawerFirstFocus.takeIf { activeSubId == emb.id },
                                            onClick = {
                                                selectEmbeddedSubtitle(emb)
                                                activeDrawer = DrawerType.NONE
                                            }
                                        )
                                    }
                                }

                                // 云端转码流剥离内嵌字幕时提示切换原画直链（保留真实功能，去琥珀）
                                if (isTranscodeWithoutSubs && origVariant != null) {
                                    GlassOptionRow(
                                        title = "切换原画直链加载内嵌字幕",
                                        trailing = "提示",
                                        onClick = { switchResolution(origVariant) }
                                    )
                                }

                                // 二级：外挂字幕（云端/Emby 同名字幕 + 本地导入字幕）
                                val cloudSubs = (mediaItem?.subtitles.orEmpty() + dynamicSubtitles).distinctBy { it.fid }
                                if (cloudSubs.isNotEmpty() || localSubTracks.isNotEmpty()) {
                                    GlassSectionLabel("外挂字幕")
                                }
                                val cloudSubLabels = SubtitleDrawerLabelHelper.formatSubtitleList(cloudSubs)
                                cloudSubs.forEachIndexed { idx, sub ->
                                    val disp = cloudSubLabels[idx]
                                    GlassOptionRow(
                                        title = disp.primary,
                                        subtitle = disp.secondary,
                                        titleMaxLines = 2,
                                        trailing = disp.badge,
                                        selected = activeSubId == "cloud:${sub.fid}",
                                        focusRequester = drawerFirstFocus.takeIf { activeSubId == "cloud:${sub.fid}" },
                                        onClick = {
                                            selectCloudSubtitle(sub)
                                            activeDrawer = DrawerType.NONE
                                        }
                                    )
                                }

                                val localSubLabels = SubtitleDrawerLabelHelper.formatLocalSubtitleList(localSubTracks.map { it.name })
                                localSubTracks.forEachIndexed { idx, entry ->
                                    val (primary, secondary) = localSubLabels[idx]
                                    GlassOptionRow(
                                        title = primary,
                                        subtitle = secondary,
                                        titleMaxLines = 2,
                                        trailing = "本地 · ${entry.cues.size} 条",
                                        selected = activeSubId == "local:${entry.name}",
                                        focusRequester = drawerFirstFocus.takeIf { activeSubId == "local:${entry.name}" },
                                        onClick = {
                                            externalCues = entry.cues
                                            externalSubIsAss = entry.isAss
                                            embeddedCaptionText = ""
                                            embeddedCaptionLines = emptyList()
                                            embeddedCaptionBitmaps = emptyList()
                                            embeddedTrackDetectedBilingual = false
                                            activeSubId = "local:${entry.name}"
                                            activeSubtitleTier = SubtitleTier.EXTERNAL
                                            userManualSubInSession = true
                                            onlineTimelineWarning = null
                                            timelineWarningDismissed = false
                                            store.saveSubtitleSelection(
                                                subSelectionKey,
                                                SavedSubtitleSelection(SubtitleTier.EXTERNAL, "local:${entry.name}", entry.name)
                                            )
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                                .build()
                                            activeDrawer = DrawerType.NONE
                                        }
                                    )
                                }

                                // 三级：在线字幕（射手网）
                                GlassSectionLabel("在线字幕 · 射手网")
                                val hasAssrtToken = AssrtSubtitleService.hasToken(context)
                                if (hasAssrtToken) {
                                    when {
                                        assrtSearching -> GlassOptionRow(
                                            title = "自动匹配 · 射手网",
                                            trailing = "搜索中…",
                                            onClick = {}
                                        )
                                        assrtSearchFailed -> GlassOptionRow(
                                            title = assrtError.ifBlank { "未找到在线字幕" },
                                            trailing = "重试",
                                            onClick = { assrtSearch(force = true) }
                                        )
                                        assrtResults.isNotEmpty() -> GlassOptionRow(
                                            title = "自动匹配 · 射手网",
                                            trailing = if (assrtLoadingId == assrtResults.first().id) "下载中…"
                                                else assrtResults.first().langDesc.ifBlank { assrtResults.first().subtype.ifBlank { null } },
                                            selected = activeSubId.startsWith("assrt:"),
                                            focusRequester = drawerFirstFocus.takeIf { activeSubId.startsWith("assrt:") },
                                            onClick = { assrtLoad(assrtResults.first(), isManual = true) }
                                        )
                                        else -> GlassOptionRow(
                                            title = "自动匹配 · 射手网",
                                            trailing = null,
                                            selected = activeSubId.startsWith("assrt:"),
                                            onClick = { assrtSearch() }
                                        )
                                    }
                                    // H28：加载失败明确提示（可重试），绝不假装成功
                                    if (assrtLoadError.isNotBlank()) {
                                        val failed = assrtFailedResult
                                        GlassOptionRow(
                                            title = assrtLoadError,
                                            trailing = if (failed != null) "重试" else null,
                                            onClick = { if (failed != null) assrtLoad(failed, isManual = true) else assrtLoadError = "" }
                                        )
                                    }
                                    GlassOptionRow(
                                        title = "在线搜索更多…",
                                        trailing = if (assrtShowResults) "收起" else null,
                                        onClick = {
                                            if (assrtResults.isEmpty() && !assrtSearching) assrtSearch()
                                            else assrtShowResults = !assrtShowResults
                                        }
                                    )
                                    if (assrtShowResults) {
                                        assrtResults.take(8).forEach { r ->
                                            GlassOptionRow(
                                                title = r.name.takeLast(26),
                                                trailing = if (assrtLoadingId == r.id) "下载中…"
                                                    else r.langDesc.ifBlank { r.subtype.ifBlank { null } },
                                                selected = activeSubId == "assrt:${r.id}",
                                                onClick = { assrtLoad(r, isManual = true) }
                                            )
                                        }
                                    }
                                } else {
                                    // 无 Token 时仍保留在线搜索入口，点击触发明确报错，不假装成功
                                    if (assrtSearchFailed && assrtError.isNotBlank()) {
                                        GlassOptionRow(
                                            title = assrtError,
                                            trailing = "重试",
                                            onClick = { assrtSearch(force = true) }
                                        )
                                    } else {
                                        GlassOptionRow(
                                            title = "在线搜索字幕 · 射手网",
                                            trailing = "未配置 Token",
                                            onClick = { assrtSearch(force = true) }
                                        )
                                    }
                                }

                                GlassOptionRow(
                                    title = "导入本地字幕 (.srt/.ass/.vtt)",
                                    onClick = { localSubLauncher.launch(arrayOf("*/*")) }
                                )

                                GlassSectionLabel("双语显示")
                                GlassOptionRow(
                                    title = "英中字幕",
                                    subtitle = when {
                                        isBilingualSupported -> "英文在上 · 中文在下（0.75×）"
                                        isCurrentSubBitmap -> "图形字幕暂不支持"
                                        activeSubId == "off" -> "请先开启双语文本字幕"
                                        else -> "仅双语文本字幕可用"
                                    },
                                    trailing = when {
                                        !isBilingualSupported -> "不可用"
                                        bilingualEnZh -> "已开启"
                                        else -> "已关闭"
                                    },
                                    selected = isBilingualSupported && bilingualEnZh,
                                    enabled = isBilingualSupported,
                                    onClick = {
                                        val next = !bilingualEnZh
                                        bilingualEnZh = next
                                        store.updatePrefs { it.copy(bilingualEnZh = next) }
                                        subStatusToast = if (next) "已开启英中字幕" else "已关闭英中字幕"
                                    }
                                )

                                // 字幕调整：通用字号（默认 26sp，18~48sp 步进 2sp）+ 颜色（双语独立/单语通用）+ 字体 + 偏移
                                GlassSectionLabel("字幕字号")
                                GlassPillChoice(
                                    options = listOf("− 减小", "${subSizeSp.roundToInt()} sp", "+ 增大"),
                                    selectedIndex = 1,
                                    onPick = { idx ->
                                        val next = when (idx) {
                                            0 -> PlayerPrefs.normalizeSubtitleSize(subSizeSp - PlayerPrefs.SUBTITLE_SIZE_STEP_SP)
                                            1 -> PlayerPrefs.DEFAULT_SUBTITLE_SIZE_SP
                                            else -> PlayerPrefs.normalizeSubtitleSize(subSizeSp + PlayerPrefs.SUBTITLE_SIZE_STEP_SP)
                                        }
                                        subSizeSp = next
                                        store.updatePrefs { it.copy(subtitleSizeSp = next) }
                                        subStatusToast = "字幕字号：${next.roundToInt()} sp"
                                    }
                                )
                                if (isBilingualSupported) {
                                    GlassSectionLabel("中文颜色")
                                    SubtitleColorRow(
                                        selectedId = subBilingualZhColorId,
                                        onPick = { id ->
                                            subBilingualZhColorId = id
                                            store.updatePrefs { it.copy(bilingualZhColor = id) }
                                        }
                                    )
                                    GlassSectionLabel("英文颜色")
                                    SubtitleColorRow(
                                        selectedId = subBilingualEnColorId,
                                        onPick = { id ->
                                            subBilingualEnColorId = id
                                            store.updatePrefs { it.copy(bilingualEnColor = id) }
                                        }
                                    )
                                } else {
                                    GlassSectionLabel("字幕颜色")
                                    SubtitleColorRow(
                                        selectedId = subColorId,
                                        onPick = { id ->
                                            subColorId = id
                                            store.updatePrefs { it.copy(subtitleColor = id) }
                                        }
                                    )
                                }
                                GlassSectionLabel("字幕字体")
                                GlassPillChoice(
                                    options = subtitleFontPresets.map { it.second },
                                    selectedIndex = subtitleFontPresets.indexOfFirst { it.first == subFontId },
                                    onPick = { idx ->
                                        val picked = subtitleFontPresets[idx].first
                                        subFontId = picked
                                        store.updatePrefs { it.copy(subtitleFont = picked) }
                                    }
                                )
                                GlassSectionLabel("时间偏移")
                                GlassPillChoice(
                                    options = listOf("-0.5s", "0", "+0.5s"),
                                    selectedIndex = -1,
                                    onPick = { idx ->
                                        subOffsetMs += when (idx) { 0 -> -500L; 1 -> -subOffsetMs; else -> 500L }
                                        subStatusToast = String.format("时间偏移 %+.2fs", subOffsetMs / 1000.0)
                                    }
                                )
                            }
                        }

                        DrawerType.EPISODES -> {
                            // 3.6 选集：3 列小片网格，打开时定位当前集（高亮 + 滚动跟随焦点）
                            val gridState = rememberLazyGridState()
                            LaunchedEffect(activeDrawer, currentFileIndex) {
                                if (activeDrawer == DrawerType.EPISODES) {
                                    runCatching { gridState.scrollToItem(currentFileIndex) }
                                }
                            }
                            LazyVerticalGrid(
                                state = gridState,
                                columns = GridCells.Fixed(3),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                itemsIndexed(files, key = { _, f -> f.fid }) { idx, f ->
                                    GlassEpisodeChip(
                                        // 集号按本季重新编号（files 已按季过滤）
                                        label = (idx + 1).toString(),
                                        selected = idx == currentFileIndex,
                                        focusRequester = drawerFirstFocus.takeIf { idx == currentFileIndex },
                                        onClick = {
                                            if (idx != currentFileIndex) {
                                                persistProgressNow()
                                                currentFidState = files[idx].fid
                                            }
                                            activeDrawer = DrawerType.NONE
                                        }
                                    )
                                }
                            }
                        }

                        else -> Unit
                    }
                    }
                }
            }
        }

        // 3.6 三级菜单：媒体信息右侧全高侧栏（默认只展示 5 项易懂信息，诊断字段折叠收进「高级信息」）
        AnimatedVisibility(
            visible = !isInPip && activeDrawer == DrawerType.MORE && mediaInfoOpen,
            enter = fadeIn() + slideInHorizontally { it },
            exit = fadeOut() + slideOutHorizontally { it },
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            val mediaInfoData = remember(
                mediaInfoOpen,
                currentFid,
                mediaInfoTick,
                sessionErrorRecords,
                fallbackState.fallbackStatusNote,
                fallbackState.fallbackStage,
                audioPassthroughState.activeAudioTrackConfig,
                audioPassthroughState.fallbackReason,
                playbackSpeed,
                activeSubId,
                activeAudioId
            ) {
                if (mediaInfoOpen) buildMediaInfoData() else PlayerMediaInfoData(emptyList(), emptyList())
            }
            PlayerSideDrawer(
                width = (config.screenWidthDp * 0.35f).dp
            ) {
                PlayerMediaInfoDrawerContent(
                    data = mediaInfoData,
                    advancedExpanded = advancedInfoExpanded,
                    onToggleAdvanced = { advancedInfoExpanded = !advancedInfoExpanded },
                    backHint = if (mediaInfoOpenedFromError) "返回错误面板" else "返回上一级",
                    onBackClick = {
                        mediaInfoOpen = false
                        if (mediaInfoOpenedFromError) {
                            mediaInfoOpenedFromError = false
                            activeDrawer = DrawerType.NONE
                        }
                    },
                    scrollState = mediaInfoScrollState,
                    advancedToggleFocus = advancedInfoToggleFocus
                )
            }
        }
    }
}

@Composable
internal fun PlayerStatusToastPill(
    text: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xEB18181C))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
        ) {
            Text(
                text = text,
                color = Color(0xFFF2F2F7),
                style = MaterialTheme.typography.labelLarge
            )
            if (!actionLabel.isNullOrBlank() && onActionClick != null) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = actionLabel,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clickable(onClick = onActionClick)
                )
            }
        }
    }
}

@Composable
internal fun PlayerMediaInfoDrawerContent(
    data: PlayerMediaInfoData,
    advancedExpanded: Boolean,
    onToggleAdvanced: () -> Unit,
    backHint: String,
    onBackClick: () -> Unit,
    scrollState: androidx.compose.foundation.ScrollState,
    advancedToggleFocus: FocusRequester
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp, vertical = 20.dp)
            .verticalScroll(scrollState)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable(onClick = onBackClick)
        ) {
            Text(
                "‹ 媒体信息",
                color = Color(0xFFF2F2F7),
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                backHint,
                color = Color.White.copy(alpha = 0.50f),
                fontSize = 11.sp
            )
        }
        Spacer(Modifier.height(14.dp))
        if (data.basicRows.isEmpty() && data.advancedGroups.isEmpty()) {
            Text(
                "暂无媒体信息",
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 12.sp
            )
        }
        data.basicRows.forEach { (label, value) ->
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
            ) {
                Text(
                    label,
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 13.sp,
                    maxLines = 1,
                    modifier = Modifier.width(88.dp)
                )
                Text(
                    value,
                    color = Color(0xFFF2F2F7),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (data.advancedGroups.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            val toggleInteraction = remember { MutableInteractionSource() }
            val toggleFocused by toggleInteraction.collectIsFocusedAsState()
            val toggleShape = RoundedCornerShape(12.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(toggleShape)
                    .background(
                        if (toggleFocused) Color.White else Color.White.copy(alpha = 0.08f)
                    )
                    .border(
                        width = if (toggleFocused) 1.5.dp else 1.dp,
                        color = if (toggleFocused) Color.White else Color.White.copy(alpha = 0.14f),
                        shape = toggleShape
                    )
                    .focusRequester(advancedToggleFocus)
                    .focusable(interactionSource = toggleInteraction)
                    .onPreviewKeyEvent { ev ->
                        if (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter) {
                            if (ev.type == KeyEventType.KeyDown) {
                                onToggleAdvanced()
                            }
                            true
                        } else {
                            false
                        }
                    }
                    .clickable(
                        interactionSource = toggleInteraction,
                        indication = null,
                        onClick = onToggleAdvanced
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    "高级信息",
                    color = if (toggleFocused) Color(0xFF12151C) else Color(0xFFF2F2F7),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    if (advancedExpanded) "收起 ▴" else "展开 ▾",
                    color = if (toggleFocused) Color(0xFF12151C).copy(alpha = 0.78f) else Color.White.copy(alpha = 0.65f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            if (advancedExpanded) {
                data.advancedGroups.forEach { group ->
                    Text(
                        group.title,
                        color = Color(0xFF8E8E93),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(top = 14.dp, bottom = 4.dp)
                    )
                    group.rows.forEach { (label, value) ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Text(
                                label,
                                color = Color.White.copy(alpha = 0.58f),
                                fontSize = 12.sp,
                                maxLines = 1,
                                modifier = Modifier.width(114.dp)
                            )
                            Text(
                                value,
                                color = Color(0xFFF2F2F7).copy(alpha = 0.94f),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun V77PlayerEvidenceShowcase(mode: String) {
    val config = LocalConfiguration.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val toggleFocus = remember { FocusRequester() }
    var advancedExpanded by remember(mode) { mutableStateOf(mode == "media_info_expanded") }

    val sampleData = remember {
        PlayerMediaInfoData(
            basicRows = listOf(
                "清晰度" to "4K 原画",
                "动态范围" to "HDR10（已降级）",
                "音轨" to "DD+ (E-AC-3) · 5.1",
                "字幕" to "简体中文 · ASS",
                "当前码率" to "26.4 Mbps"
            ),
            advancedGroups = listOf(
                MediaInfoGroup(
                    "视频详情",
                    listOf(
                        "分辨率" to "3840×2160",
                        "帧率" to "23.976 fps",
                        "视频编码" to "Dolby Vision Profile 8 (hev1.08.06)",
                        "色深" to "10-bit",
                        "色彩空间" to "BT.2020"
                    )
                ),
                MediaInfoGroup(
                    "实时状态",
                    listOf(
                        "拉流速率（近 5 秒）" to "48.2 Mbps",
                        "前方缓冲" to "14.2 s",
                        "硬解丢帧（本次）" to "0 帧"
                    )
                ),
                MediaInfoGroup(
                    "解码与降级",
                    listOf(
                        "视频解码器" to "硬解 · c2.amlogic.hevc.decoder",
                        "音频解码器" to "软解 · ffmpeg",
                        "降级档位" to "第 2 级：HDR10 基础层（HEVC + RPU 过滤）"
                    )
                ),
                MediaInfoGroup(
                    "诊断记录",
                    listOf(
                        "来源类型" to "夸克（代理）",
                        "最新错误码" to "ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES (4004)",
                        "错误分类" to "UNSUPPORTED_FORMAT/NO_EXCEEDS_CAPABILITIES · 第2级HDR10降级(PROFILE_8)"
                    )
                )
            )
        )
    }

    LaunchedEffect(mode) {
        if (mode != "fallback_toast") {
            delay(120L)
            runCatching { toggleFocus.requestFocus() }
        }
    }
    LaunchedEffect(advancedExpanded) {
        if (mode != "fallback_toast") {
            if (!advancedExpanded) scrollState.animateScrollTo(0)
            runCatching { toggleFocus.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF0A1424), Color(0xFF152538), Color(0xFF0B1018))
                )
            )
            .onPreviewKeyEvent { ev ->
                if (mode != "fallback_toast" && ev.type == KeyEventType.KeyDown &&
                    (ev.key == Key.DirectionUp || ev.key == Key.DirectionDown)
                ) {
                    val delta = if (ev.key == Key.DirectionDown) 140 else -140
                    val target = (scrollState.value + delta).coerceIn(0, scrollState.maxValue)
                    scope.launch { scrollState.animateScrollTo(target) }
                    true
                } else {
                    false
                }
            }
    ) {
        // Simulated cinema frame ambient glow + title watermark
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(32.dp)
        ) {
            Text(
                text = "峡湾",
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "4K · HDR10 基础层播放中",
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 12.sp
            )
        }

        if (mode == "fallback_toast") {
            PlayerStatusToastPill(
                text = "杜比视界不兼容，已降级 HDR10 播放",
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 28.dp, bottom = 36.dp)
            )
        } else {
            Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                PlayerSideDrawer(width = (config.screenWidthDp * 0.35f).dp) {
                    PlayerMediaInfoDrawerContent(
                        data = sampleData,
                        advancedExpanded = advancedExpanded,
                        onToggleAdvanced = { advancedExpanded = !advancedExpanded },
                        backHint = "返回上一级",
                        onBackClick = {},
                        scrollState = scrollState,
                        advancedToggleFocus = toggleFocus
                    )
                }
            }
        }
    }
}

/**
 * 纯 Kotlin 播放页 Emby 真实章节分段助手（便于 JVM 单元测试）：
 * - 仅当来源为 Emby 且存在真实章节数据（≥ 2 段、总时长有效）时输出分段刻度；
 * - 夸克 / 115 / SMB / WebDAV 或无章节影片一律返回空，绝不造假分段。
 */
internal object PlayerChapterScrubberHelper {
    fun resolveEmbyChapters(
        isEmby: Boolean,
        fileChapters: List<EmbyChapterInfo>?,
        detailChapters: List<EmbyChapterInfo>?
    ): List<EmbyChapterInfo> {
        if (!isEmby) return emptyList()
        val raw = fileChapters?.takeIf { it.isNotEmpty() } ?: detailChapters.orEmpty()
        return raw
            .filter { it.startPositionMs >= 0L }
            .sortedBy { it.startPositionMs }
    }

    /**
     * 统一解析播放页当前生效的真实章节列表：
     * - Emby 优先使用服务端章节；
     * - 夸克 / SMB / WebDAV / 115 使用后台按需解析出的 MKV 容器真实章节；
     * - 无真实章节（或不足 2 段）一律返回空，绝不造假分段。
     */
    fun resolveActiveChapters(
        isEmby: Boolean,
        fileChapters: List<EmbyChapterInfo>?,
        detailChapters: List<EmbyChapterInfo>?,
        containerChapters: List<EmbyChapterInfo>?
    ): List<EmbyChapterInfo> {
        val raw = if (isEmby) {
            fileChapters?.takeIf { it.isNotEmpty() } ?: detailChapters.orEmpty()
        } else {
            containerChapters.orEmpty()
        }
        val cleaned = raw
            .filter { it.startPositionMs >= 0L }
            .sortedBy { it.startPositionMs }
        return if (cleaned.size >= 2) cleaned else emptyList()
    }

    /** 返回 (0, 1) 区间内的章节切分点（不含 0 起点与结尾边界）；不足 2 段或无有效时长返回空。 */
    fun chapterNotchFractions(
        chapters: List<EmbyChapterInfo>,
        durationMs: Long
    ): List<Float> {
        if (durationMs <= 0L || chapters.size < 2) return emptyList()
        return chapters
            .map { (it.startPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) }
            .filter { it > 0.008f && it < 0.992f }
            .distinct()
    }

    /** 查找当前播放/快进时间戳所在的真实章节名；无章节返回 null。 */
    fun activeChapterName(
        chapters: List<EmbyChapterInfo>,
        positionMs: Long
    ): String? {
        if (chapters.isEmpty() || positionMs < 0L) return null
        val matched = chapters.lastOrNull { it.startPositionMs <= positionMs } ?: chapters.firstOrNull()
        return matched?.name?.trim()?.takeIf { it.isNotEmpty() }
    }
}

@Composable
internal fun CinemaScrubberBar(
    progress: Float,
    buffered: Float,
    isScrubbing: Boolean,
    onScrubChange: (Float) -> Unit,
    onScrubFinish: (Float) -> Unit,
    previewMs: Long? = null,
    previewOffsetMs: Long? = null,
    chapters: List<EmbyChapterInfo> = emptyList(),
    durationMs: Long = 0L,
    currentPositionMs: Long = 0L,
    focusRequester: FocusRequester? = null,
    onFocusedChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var dragFraction by remember { mutableFloatStateOf(progress) }
    var isTouchDragging by remember { mutableStateOf(false) }
    val shownProgress = if (isTouchDragging) dragFraction else progress
    var barWidthPx by remember { mutableIntStateOf(0) }
    var bubbleWidthPx by remember { mutableIntStateOf(0) }
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val showActive = isScrubbing || isFocused
    val trackHeightDp by animateDpAsState(
        targetValue = if (showActive) 6.dp else 3.dp,
        animationSpec = tween(durationMillis = 150),
        label = "scrubberTrackH"
    )
    val chapterNotches = remember(chapters, durationMs) {
        PlayerChapterScrubberHelper.chapterNotchFractions(chapters, durationMs)
    }
    val displayPreviewMs = previewMs ?: if (showActive && chapterNotches.isNotEmpty() && durationMs > 0L) {
        currentPositionMs
    } else null
    val activeChapterTitle = remember(chapters, displayPreviewMs) {
        displayPreviewMs?.let { PlayerChapterScrubberHelper.activeChapterName(chapters, it) }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(18.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { onFocusedChanged(it.isFocused) }
            .focusable(interactionSource = interaction)
            .onSizeChanged { barWidthPx = it.width }
            .pointerInput(Unit) {
                // 自定义 tap+drag：必须用 requireUnconsumed = false ——
                // 根节点 Modifier.focusable 会在 Initial pass 消费 down 事件，
                // detectTapGestures/detectHorizontalDragGestures（requireUnconsumed=true）
                // 在本页永远收不到事件（根因：触摸被根焦点节点抢先消费）。
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    var totalX = 0f
                    var dragging = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            // 抬起：单击 = 跳转；拖动 = 落点 seek
                            val f = (change.position.x / w).coerceIn(0f, 1f)
                            if (!dragging) dragFraction = f
                            isTouchDragging = false
                            onScrubFinish(dragFraction)
                            break
                        }
                        if (change.isConsumed) continue
                        totalX += change.positionChange().x
                        if (!dragging && abs(totalX) > viewConfiguration.touchSlop) {
                            dragging = true
                            isTouchDragging = true
                            // 拖动开始：通知父级记录起点锚（预览偏移量基准）
                            val f0 = (change.position.x / w).coerceIn(0f, 1f)
                            dragFraction = f0
                            onScrubChange(f0)
                        }
                        if (dragging) {
                            change.consume()
                            val f = (change.position.x / w).coerceIn(0f, 1f)
                            dragFraction = f
                            onScrubChange(f)
                        }
                    }
                }
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
        ) {
            // v76 审计 #3：未聚焦 3dp 细腻轨道；聚焦/拖动加粗至 6dp + 纯白大拇指点 + 柔和白光
            val trackH = trackHeightDp.toPx()
            val cy = size.height / 2f
            val corner = CornerRadius(trackH / 2f, trackH / 2f)

            drawRoundRect(
                color = Color.White.copy(alpha = if (showActive) 0.34f else 0.24f),
                topLeft = Offset(0f, cy - trackH / 2f),
                size = Size(size.width, trackH),
                cornerRadius = corner
            )
            // Buffered progress track
            val bufW = size.width * buffered.coerceIn(0f, 1f)
            if (bufW > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.42f),
                    topLeft = Offset(0f, cy - trackH / 2f),
                    size = Size(bufW, trackH),
                    cornerRadius = corner
                )
            }
            // 已播放：纯白
            val playW = size.width * shownProgress.coerceIn(0f, 1f)
            if (playW > 0f) {
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(0f, cy - trackH / 2f),
                    size = Size(playW, trackH),
                    cornerRadius = corner
                )
            }
            // 仅当 Emby 存在真实章节数据时画 2dp 深色细缺口分段；无章节来源保持完整整条
            if (chapterNotches.isNotEmpty()) {
                val notchW = 2.dp.toPx()
                chapterNotches.forEach { frac ->
                    val nx = (size.width * frac - notchW / 2f).coerceIn(0f, (size.width - notchW).coerceAtLeast(0f))
                    drawRect(
                        color = Color(0xEB08090C),
                        topLeft = Offset(nx, cy - trackH / 2f),
                        size = Size(notchW, trackH)
                    )
                }
            }
            // 常态不显示拇指；聚焦/拖动时出现纯白圆点 + 柔光环
            if (showActive) {
                val thumbX = playW.coerceIn(0f, size.width)
                drawCircle(
                    color = Color.White.copy(alpha = 0.28f),
                    radius = 11.dp.toPx(),
                    center = Offset(thumbX, cy)
                )
                drawCircle(
                    color = Color.White,
                    radius = 6.dp.toPx(),
                    center = Offset(thumbX, cy)
                )
            }
        }

        // 拖动/Emby 章节预览胶囊：「[章节名 |] 目标时间 [±偏移]」
        if (displayPreviewMs != null && barWidthPx > 0) {
            val density = LocalDensity.current
            val barWidthDp = with(density) { barWidthPx.toDp() }
            val bubbleW = if (bubbleWidthPx > 0) with(density) { bubbleWidthPx.toDp() } else 148.dp
            val xDp = with(density) { (shownProgress.coerceIn(0f, 1f) * barWidthPx).toDp() }
            val bubbleX = (xDp - bubbleW / 2f).coerceIn(0.dp, (barWidthDp - bubbleW).coerceAtLeast(0.dp))
            val offsetText = previewOffsetMs?.let { off ->
                val sign = if (off >= 0L) "+" else "-"
                " $sign${formatDurationMs(abs(off))}"
            }.orEmpty()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = bubbleX, y = (-32).dp)
                    .wrapContentWidth()
                    .widthIn(min = 96.dp, max = 300.dp)
                    .onSizeChanged { bubbleWidthPx = it.width }
                    .height(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xEB10131A))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp)
            ) {
                if (!activeChapterTitle.isNullOrBlank()) {
                    Text(
                        text = activeChapterTitle,
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 148.dp)
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(11.dp)
                            .background(Color.White.copy(alpha = 0.22f))
                    )
                }
                Text(
                    text = "${formatDurationMs(displayPreviewMs)}$offsetText",
                    color = Color.White,
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/** v76 审计 #3 三态圆形控制按钮（照 audit_preview_3）：
 *  - 未开启态：深色半透底（#18181C @74%）+ 白 16% 细描边；
 *  - 已开启态（highlight && !focused）：20% 白底 + 35% 白描边 + 底部居中 4dp 纯白小白点（倍速等支持微标）；
 *  - 聚焦态：纯白实底 + 深色图标 + 1.08 轻放大 + 上方清晰胶囊功能标签（11.5sp）。 */
@Composable
internal fun PlayerRoundButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlight: Boolean = false,
    activeBadgeText: String? = null,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    tag: String? = null,
    onFocusedTagChange: (String?) -> Unit = {},
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: androidx.compose.ui.unit.Dp = 34.dp
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused && enabled) 1.08f else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "roundBtnScale"
    )
    val labelAlpha by animateFloatAsState(
        targetValue = if (focused && enabled) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "roundBtnLabelAlpha"
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.06f)
            focused -> Color(0xFFF2F2F7)
            highlight -> Color.White.copy(alpha = 0.20f)
            else -> Color(0xBD18181C)
        },
        animationSpec = tween(durationMillis = 150),
        label = "roundBtnBg"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.08f)
            focused -> Color.White
            highlight -> Color.White.copy(alpha = 0.35f)
            else -> Color.White.copy(alpha = 0.16f)
        },
        animationSpec = tween(durationMillis = 150),
        label = "roundBtnBorder"
    )
    val iconTint by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.30f)
            focused -> Color(0xFF12151C)
            else -> Color(0xFFF2F2F7)
        },
        animationSpec = tween(durationMillis = 150),
        label = "roundBtnIcon"
    )
    val shadowAnim by animateDpAsState(
        targetValue = if (focused && enabled) 12.dp else 0.dp,
        animationSpec = tween(durationMillis = 150),
        label = "roundBtnShadow"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    shape = CircleShape
                    clip = false
                    shadowElevation = shadowAnim.toPx()
                }
                .size(diameter)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused && tag != null) onFocusedTagChange(tag)
                }
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .clip(CircleShape)
                .background(bgColor)
                .border(width = 1.dp, color = borderColor, shape = CircleShape)
                .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
        ) {
            if (!focused && highlight && !activeBadgeText.isNullOrBlank()) {
                Text(
                    text = activeBadgeText,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconTint,
                    modifier = Modifier.size(diameter * 0.54f)
                )
            }
        }

        // 已开启未聚焦态：底部居中 4dp 纯白微光圆点，与未开启态、纯白聚焦态三态清晰可分
        if (highlight && enabled && !focused) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = 6.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }

        // 聚焦时按钮上方居中浮出清晰胶囊标签
        if (labelAlpha > 0.01f) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer { alpha = labelAlpha }
                    .offset(y = -(diameter + 5.dp))
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xF214171F))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = label,
                    color = Color(0xFFF2F2F7),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/** v75 Qplayer 统一风格右侧菜单抽屉容器：深色半透明玻璃底 + 顶部轻高光 + 24dp 左侧圆角 + 发丝描边。 */
@Composable
private fun PlayerSideDrawer(
    width: androidx.compose.ui.unit.Dp,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(width)
            .graphicsLayer {
                this.shape = shape
                clip = true
                shadowElevation = 24.dp.toPx()
            }
            .background(Color(0xEB18181C), shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.05f), Color.Transparent)
                ),
                shape
            )
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
    ) {
        content()
    }
}

/** Qplayer 统一风格播放页弹窗胶囊按钮（错误面板 / 自动连播提示共用）。 */
@Composable
private fun PlayerActionPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    emphasized: Boolean = false,
    focusRequester: FocusRequester? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    val bg by animateColorAsState(
        targetValue = when {
            focused -> Color.White
            emphasized -> Color.White.copy(alpha = 0.20f)
            else -> Color.White.copy(alpha = 0.09f)
        },
        animationSpec = tween(150),
        label = "playerPillBg"
    )
    val border by animateColorAsState(
        targetValue = when {
            focused -> Color.White
            emphasized -> Color.White.copy(alpha = 0.30f)
            else -> Color.White.copy(alpha = 0.14f)
        },
        animationSpec = tween(150),
        label = "playerPillBorder"
    )
    val fg by animateColorAsState(
        targetValue = if (focused) Color(0xFF12151C) else Color(0xFFF2F2F7),
        animationSpec = tween(150),
        label = "playerPillFg"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(36.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (focused || emphasized) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

/** 字幕颜色 5 档选择行（跟随原色 + 4 档实体色，聚焦纯白底深字、选中半透白框一眼可分）。 */
@Composable
private fun SubtitleColorRow(
    selectedId: String,
    onPick: (String) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
        subtitleColorPresets.forEach { (id, label, swatch) ->
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val selected = id == selectedId
            val bg by animateColorAsState(
                targetValue = when {
                    focused -> Color.White
                    selected -> Color.White.copy(alpha = 0.20f)
                    else -> Color.White.copy(alpha = 0.07f)
                },
                animationSpec = tween(150),
                label = "subColorBg"
            )
            val border by animateColorAsState(
                targetValue = when {
                    focused -> Color.White
                    selected -> Color.White.copy(alpha = 0.30f)
                    else -> Color.White.copy(alpha = 0.10f)
                },
                animationSpec = tween(150),
                label = "subColorBorder"
            )
            val fg by animateColorAsState(
                targetValue = when {
                    focused -> Color(0xFF12151C)
                    selected -> Color.White
                    else -> Color(0xFFF2F2F7).copy(alpha = 0.86f)
                },
                animationSpec = tween(150),
                label = "subColorFg"
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(50))
                    .background(bg)
                    .border(1.dp, border, RoundedCornerShape(50))
                    .clickable(interactionSource = interaction, indication = null, onClick = { onPick(id) })
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .then(
                            if (id == PlayerPrefs.SUBTITLE_COLOR_ORIGINAL) {
                                Modifier.background(
                                    Brush.sweepGradient(
                                        listOf(
                                            Color.White,
                                            Color(0xFFFFBF00),
                                            Color(0xFFB8E8FF),
                                            Color.White
                                        )
                                    )
                                )
                            } else {
                                Modifier.background(swatch)
                            }
                        )
                        .border(1.dp, Color.Black.copy(alpha = 0.35f), CircleShape)
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    text = label,
                    color = fg,
                    fontSize = 10.sp,
                    fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun GlassSectionLabel(text: String) {
    Text(
        text = text,
        color = Color(0xFF9A9AA1),
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        maxLines = 1,
        modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 6.dp)
    )
}

@Composable
private fun GlassPillChoice(
    options: List<String>,
    selectedIndex: Int,
    focusRequester: FocusRequester? = null,
    onPick: (Int) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { idx, label ->
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val selected = idx == selectedIndex
            val bg by animateColorAsState(
                targetValue = when {
                    focused -> Color.White
                    selected -> Color.White.copy(alpha = 0.20f)
                    else -> Color.White.copy(alpha = 0.07f)
                },
                animationSpec = tween(150),
                label = "pillChoiceBg"
            )
            val border by animateColorAsState(
                targetValue = when {
                    focused -> Color.White
                    selected -> Color.White.copy(alpha = 0.30f)
                    else -> Color.White.copy(alpha = 0.10f)
                },
                animationSpec = tween(150),
                label = "pillChoiceBorder"
            )
            val fg by animateColorAsState(
                targetValue = when {
                    focused -> Color(0xFF12151C)
                    selected -> Color.White
                    else -> Color(0xFFF2F2F7).copy(alpha = 0.86f)
                },
                animationSpec = tween(150),
                label = "pillChoiceFg"
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(50))
                    .background(bg)
                    .border(1.dp, border, RoundedCornerShape(50))
                    .then(
                        if (idx == 0 && focusRequester != null) Modifier.focusRequester(focusRequester)
                        else Modifier
                    )
                    .clickable(interactionSource = interaction, indication = null, onClick = { onPick(idx) })
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                if (selected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    text = label,
                    color = fg,
                    fontSize = 11.5.sp,
                    fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun GlassOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    title: String,
    subtitle: String? = null,
    titleMaxLines: Int = 1,
    trailing: String? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val isFocused = enabled && focused
    val rowShape = RoundedCornerShape(12.dp)
    val bg by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.04f)
            isFocused -> Color.White
            selected -> Color.White.copy(alpha = 0.16f)
            else -> Color.Transparent
        },
        animationSpec = tween(150),
        label = "optRowBg"
    )
    val border by animateColorAsState(
        targetValue = when {
            !enabled -> Color.Transparent
            isFocused -> Color.White
            selected -> Color.White.copy(alpha = 0.24f)
            else -> Color.Transparent
        },
        animationSpec = tween(150),
        label = "optRowBorder"
    )
    val titleColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color(0xFFF2F2F7).copy(alpha = 0.34f)
            isFocused -> Color(0xFF12151C)
            else -> Color(0xFFF2F2F7).copy(alpha = 0.94f)
        },
        animationSpec = tween(150),
        label = "optRowTitle"
    )
    val subColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.26f)
            isFocused -> Color(0xFF12151C).copy(alpha = 0.65f)
            else -> Color(0xFF9A9AA1)
        },
        animationSpec = tween(150),
        label = "optRowSub"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .heightIn(min = 38.dp)
            .clip(rowShape)
            .background(bg)
            .border(1.dp, border, rowShape)
            .then(if (enabled && focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .then(
                if (enabled) Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                else Modifier
            )
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = when {
                    !enabled -> Color(0xFFF2F2F7).copy(alpha = 0.30f)
                    isFocused -> Color(0xFF12151C)
                    else -> Color(0xFFF2F2F7).copy(alpha = 0.88f)
                },
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(10.dp))
        }
        if (subtitle.isNullOrBlank()) {
            Text(
                text = title,
                color = titleColor,
                fontSize = 13.sp,
                fontWeight = if (isFocused || (enabled && selected)) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = titleMaxLines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        } else {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = titleColor,
                    fontSize = 13.sp,
                    fontWeight = if (isFocused || (enabled && selected)) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = subColor,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = trailing,
                color = when {
                    !enabled -> Color.White.copy(alpha = 0.30f)
                    isFocused -> Color(0xFF12151C).copy(alpha = 0.78f)
                    selected -> Color.White.copy(alpha = 0.90f)
                    else -> Color(0xFF9A9AA1)
                },
                fontSize = 11.5.sp
            )
        }
        if (enabled && selected) {
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = if (isFocused) Color(0xFF12151C) else Color(0xFF8FD3B6),
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

/** v75 选集网格小片：聚焦纯白底深字，当前集半透白底+薄荷绿勾+发丝描边一眼可分，未选轻玻璃底。 */
@Composable
private fun GlassEpisodeChip(
    label: String,
    selected: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val chipShape = RoundedCornerShape(11.dp)
    val bg by animateColorAsState(
        targetValue = when {
            focused -> Color.White
            selected -> Color.White.copy(alpha = 0.20f)
            else -> Color.White.copy(alpha = 0.08f)
        },
        animationSpec = tween(150),
        label = "epChipBg"
    )
    val border by animateColorAsState(
        targetValue = when {
            focused -> Color.White
            selected -> Color.White.copy(alpha = 0.30f)
            else -> Color.White.copy(alpha = 0.12f)
        },
        animationSpec = tween(150),
        label = "epChipBorder"
    )
    val fg by animateColorAsState(
        targetValue = when {
            focused -> Color(0xFF12151C)
            selected -> Color.White
            else -> Color(0xFFF2F2F7).copy(alpha = 0.88f)
        },
        animationSpec = tween(150),
        label = "epChipFg"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .clip(chipShape)
            .background(bg)
            .border(1.dp, border, chipShape)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        if (selected) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = if (focused) Color(0xFF12151C) else Color(0xFF8FD3B6),
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(3.dp))
        }
        Text(
            text = label,
            color = fg,
            fontSize = 12.5.sp,
            fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun SmallOffsetChip(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        color = ObsidianColors.TextPrimary,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(ObsidianColors.SurfaceElevated)
            .clickable(onClick = onClick)
            .tvFocusHighlight(scaleWhenFocused = 1.08f, cornerRadius = 6.dp)
            .padding(horizontal = 7.dp, vertical = 4.dp)
    )
}

private fun pickBestSubtitleForFile(subs: List<SubtitleTrack>, file: MediaFile?): SubtitleTrack? {
    if (subs.isEmpty()) return null
    if (file == null) return subs.firstOrNull { it.isDefault } ?: subs.first()
    val ep = file.episode
    if (ep != null) {
        val epToken = Regex("""(?:[Ee][Pp]?0?$ep\b|第\s*0?$ep\s*[集话話])""")
        subs.firstOrNull { epToken.containsMatchIn(it.name) }?.let { return it }
    }
    val base = file.name.substringBeforeLast('.').lowercase()
    subs.firstOrNull { it.name.lowercase().startsWith(base.take(18)) }?.let { return it }
    return subs.firstOrNull { it.isDefault } ?: subs.first()
}

// ==================== 3.6 媒体信息解析辅助（真实数据优先，拿不到不显示） ====================

/** 媒体信息分组：组名 + 标签-值行 */
internal data class MediaInfoGroup(val title: String, val rows: List<Pair<String, String>>)

/** 播放页媒体信息分层数据：默认核心行 + 折叠高级分组 */
internal data class PlayerMediaInfoData(
    val basicRows: List<Pair<String, String>>,
    val advancedGroups: List<MediaInfoGroup>
)

/** avc1.PPCC LL → "H.264 High@L4.0"；hvc1/hev1（含 .90 约束后缀）→ "H.265 Main10@L4.0"；av01 → "AV1 Main@L4.0" */
private fun parseVideoCodecLabel(codecs: String?): String? =
    PlaybackDiagnosticLog.parseVideoCodecWithProfile(codecs, null).takeIf { it.isNotBlank() }

/** 色深：只报有把握的——av01 末段位深、hevc Main10、avc High10；其余不显示 */
private fun parseBitDepth(codecs: String?): String? {
    if (codecs.isNullOrBlank()) return null
    val c = codecs.trim().lowercase()
    Regex("""av01\.[\d.]+\.(\d{2})""").find(c)?.let {
        return when (it.groupValues[1]) { "08" -> "8bit"; "10" -> "10bit"; "12" -> "12bit"; else -> null }
    }
    if (Regex("""(hvc1|hev1)\.\d\.2\.""").containsMatchIn(c)) return "10bit"   // Main10
    if (c.contains("avc1.6e") || c.contains("avc1.6d")) return "10bit"              // High10
    return null
}

/** HDR 类型：区分 杜比视界 / HDR10 / HLG / SDR，识别不出不显示 */
/** HDR 类型：只依据真实元数据判定，并标注依据——
 *  杜比视界 = 编码串带 dvh/dvhe/dva1；HDR10 = 传递函数 PQ(ST2084)；HLG = ARIB STD-B67。
 *  传递函数拿不到就返回 null（不显示），绝不按 BT.2020 色域反推 HDR10。 */
private fun parseBasicDynamicRangeLabel(
    codecs: String?,
    sampleMimeType: String?,
    colorTransfer: Int?
): String? {
    if (DolbyVisionProfileDetector.detect(codecs, sampleMimeType) != DolbyVisionProfile.NONE) {
        return "杜比视界"
    }
    return when (colorTransfer) {
        C.COLOR_TRANSFER_ST2084 -> "HDR10"
        C.COLOR_TRANSFER_HLG -> "HLG"
        C.COLOR_TRANSFER_SDR -> "SDR"
        else -> null
    }
}

private fun parseHdrLabel(codecs: String?, colorTransfer: Int?): String? {
    if (DolbyVisionProfileDetector.detect(codecs, null) != DolbyVisionProfile.NONE) {
        return "杜比视界（元数据）"
    }
    return when (colorTransfer) {
        C.COLOR_TRANSFER_ST2084 -> "HDR10（PQ）"
        C.COLOR_TRANSFER_HLG -> "HLG（ARIB-B67）"
        C.COLOR_TRANSFER_SDR -> "SDR"
        else -> null
    }
}

private fun parseColorSpace(colorSpace: Int): String? = when (colorSpace) {
    C.COLOR_SPACE_BT709 -> "BT.709"
    C.COLOR_SPACE_BT2020 -> "BT.2020"
    C.COLOR_SPACE_BT601 -> "BT.601"
    else -> null
}

/** 音频编码：mp4a.40.x=AAC、dts*=DTS、ec-3=DD+、ac-3=AC-3、truehd、flac、opus、ac4 */
private fun parseAudioCodecLabel(codecs: String?): String? {
    if (codecs.isNullOrBlank()) return null
    val c = codecs.trim().lowercase()
    return when {
        c.startsWith("mp4a.40") -> "AAC"
        c.startsWith("mp4a.a5") || c.startsWith("mp4a.a6") -> "AC-3"
        c.startsWith("ec-3") || c.startsWith("ec3") -> "DD+ (E-AC-3)"
        c.startsWith("ac-3") || c.startsWith("ac3") -> "AC-3"
        c.startsWith("truehd") -> "TrueHD"
        c.startsWith("dts") -> "DTS"
        c.startsWith("flac") -> "FLAC"
        c.startsWith("opus") -> "Opus"
        c.startsWith("ac4") -> "AC-4"
        c.startsWith("vorbis") -> "Vorbis"
        else -> null
    }
}

private fun parseChannelLabel(ch: Int): String? = when (ch) {
    1 -> "1.0"; 2 -> "2.0"; 6 -> "5.1"; 8 -> "7.1"
    else -> if (ch > 0) "$ch 声道" else null
}

/** 采样率：44.1 kHz / 48 kHz / 22.05 kHz（保留真实小数，不做整数截断） */
private fun formatSampleRate(hz: Int): String {
    val k = hz / 1000.0
    val s = if (k % 1.0 == 0.0) k.toInt().toString()
    else "%.2f".format(k).trimEnd('0').trimEnd('.')
    return "$s kHz"
}

/** 字幕语言：优先按真实脚本标签区分简体/繁体（zh-Hans / zh-Hant），
 *  并兼容轨道标题明确标明 Indonesian（部分 MKV 封装把印尼语语言码错标为 ms/msa）与旧 ISO 码 in；
 *  拿不到返回 null，不猜。 */
private fun subtitleLanguageLabel(lang: String?, trackLabel: String? = null): String? {
    val lbl = trackLabel?.lowercase().orEmpty()
    if (lbl.contains("indonesian") || lbl.contains("bahasa indonesia")) {
        return "印尼语"
    }
    if (lang.isNullOrBlank()) return null
    val l = lang.lowercase()
    return when {
        l.contains("hant") || l.contains("big5") || l.contains("tw") || l.contains("hk") -> "繁体中文"
        l.contains("hans") || l.contains("gb") || l.contains("cn") || l.contains("sg") -> "简体中文"
        else -> parseLanguageLabel(lang)
    }
}

private fun parseLanguageLabel(lang: String?): String? {
    if (lang.isNullOrBlank()) return null
    val l = lang.lowercase()
    return when {
        l.startsWith("zh") || l == "chi" || l == "zho" || l == "cmn" -> "中文"
        l.startsWith("en") -> "英语"
        l.startsWith("ja") -> "日语"
        l.startsWith("ko") -> "韩语"
        l.startsWith("fr") -> "法语"
        l.startsWith("de") -> "德语"
        l.startsWith("es") -> "西班牙语"
        l.startsWith("ru") -> "俄语"
        l.startsWith("th") -> "泰语"
        // H7：补齐常见语言，避免列表里只剩裸语言代码
        l.startsWith("ar") -> "阿拉伯语"
        l.startsWith("cs") -> "捷克语"
        l.startsWith("da") -> "丹麦语"
        l.startsWith("el") || l.startsWith("gre") -> "希腊语"
        l.startsWith("fi") -> "芬兰语"
        l.startsWith("he") || l.startsWith("heb") -> "希伯来语"
        l.startsWith("hi") -> "印地语"
        l.startsWith("hu") -> "匈牙利语"
        // 印尼语：含 ISO 639-1 现行 id / 旧码 in（Android Locale 兼容） / ISO 639-2 ind / ms-ID
        l.startsWith("id") || l.startsWith("ind") || l == "in" || l.startsWith("in-") || l.startsWith("in_") ||
            l.startsWith("ms-id") || l.startsWith("ms_id") -> "印尼语"
        l.startsWith("it") -> "意大利语"
        l.startsWith("nl") -> "荷兰语"
        l.startsWith("no") || l.startsWith("nb") -> "挪威语"
        l.startsWith("pl") -> "波兰语"
        l.startsWith("pt") -> "葡萄牙语"
        l.startsWith("sv") -> "瑞典语"
        l.startsWith("tr") -> "土耳其语"
        l.startsWith("uk") -> "乌克兰语"
        l.startsWith("vi") -> "越南语"
        l.startsWith("ro") -> "罗马尼亚语"
        l.startsWith("sk") -> "斯洛伐克语"
        l.startsWith("sl") -> "斯洛文尼亚语"
        l.startsWith("bg") -> "保加利亚语"
        l.startsWith("hr") -> "克罗地亚语"
        l.startsWith("fa") -> "波斯语"
        l.startsWith("ms") || l == "may" || l == "msa" || l == "zsm" -> "马来语"
        l.startsWith("tl") || l.startsWith("fil") -> "菲律宾语"
        else -> lang
    }
}

/** 内封字幕格式：MIME → SRT/ASS/PGS/VTT/TTML */
private fun parseSubtitleFormatLabel(mime: String?): String? {
    if (mime.isNullOrBlank()) return null
    return when (mime.lowercase()) {
        "application/x-subrip" -> "SRT"
        "text/x-ssa", "text ass" -> "ASS"
        "application/pgs", "application/x-pgs" -> "PGS"
        "text/vtt" -> "VTT"
        "application/ttml+xml" -> "TTML"
        else -> null
    }
}

private fun containerFromName(name: String?): String? {
    if (name.isNullOrBlank()) return null
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "mkv" -> "MKV"; "mp4" -> "MP4"; "mov" -> "MOV"; "avi" -> "AVI"
        "ts" -> "TS"; "m2ts" -> "M2TS"; "webm" -> "WebM"; "flv" -> "FLV"
        else -> null
    }
}

/** 硬解/软解：MediaCodec 名 c2.android.* / OMX.google.* 为软解，其余（厂商 OMX/c2）为硬解 */
private fun decodeKind(decoderName: String): String =
    if (PlaybackDiagnosticLog.isSoftwareDecoderName(decoderName)) "软解" else "硬解"

/** v73：在线字幕时间轴偏差浮层内的 tvOS 胶囊动作键（聚焦纯白底深色字）。 */
@Composable
private fun SubtitleActionChip(
    label: String,
    emphasized: Boolean,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    val bg = when {
        focused -> Color.White
        emphasized -> Color.White.copy(alpha = 0.18f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val fg = when {
        focused -> Color(0xFF12151C)
        else -> Color.White
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(
                1.dp,
                if (focused) Color.White else Color.White.copy(alpha = if (emphasized) 0.30f else 0.14f),
                shape
            )
            .focusable(interactionSource = interaction)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown &&
                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (focused || emphasized) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

/**
 * 弱网缓冲起播提示条（非抢焦点）：
 * - 出现时绝不抢夺遥控器播放控制焦点，不选则持续等待缓冲、绝不自动降级；
 * - 触屏/鼠标可直接点击「继续等待 / 手动降级」；TV 端可按菜单排 ↑ 主动移焦选择，按 ↓ / 返回退回播放控制。
 */
@Composable
private fun SlowNetworkWaitBanner(
    detail: String,
    isTvDevice: Boolean,
    canManualDegrade: Boolean,
    focusEnabled: Boolean,
    waitFocusRequester: FocusRequester,
    onKeepWaiting: () -> Unit,
    onManualDegrade: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xEC18181C),
        border = BorderStroke(1.dp, Color(0xFFFFC857).copy(alpha = 0.34f)),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "网络慢，正在持续缓冲…",
                    color = Color(0xFFFFD57A),
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelLarge
                )
                val subLine = buildString {
                    append(detail.ifBlank { "未自动降级，可继续等待或手动降级" })
                    if (isTvDevice) append(" · 不抢播放控制（菜单 ↑ 可选）")
                }
                Text(
                    text = subLine,
                    color = Color.White.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            SlowNetworkActionChip(
                label = "继续等待",
                emphasized = true,
                focusEnabled = focusEnabled,
                onClick = onKeepWaiting,
                modifier = Modifier.focusRequester(waitFocusRequester)
            )
            if (canManualDegrade) {
                SlowNetworkActionChip(
                    label = "手动降级",
                    emphasized = false,
                    focusEnabled = focusEnabled,
                    onClick = onManualDegrade
                )
            }
        }
    }
}

@Composable
private fun SlowNetworkActionChip(
    label: String,
    emphasized: Boolean,
    focusEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    val bg = when {
        focused -> Color.White
        emphasized -> Color.White.copy(alpha = 0.20f)
        else -> Color.White.copy(alpha = 0.09f)
    }
    val fg = if (focused) Color(0xFF12151C) else Color.White
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(
                1.dp,
                if (focused) Color.White else Color.White.copy(alpha = if (emphasized) 0.34f else 0.16f),
                shape
            )
            .focusProperties { canFocus = focusEnabled }
            .focusable(enabled = focusEnabled, interactionSource = interaction)
            .onPreviewKeyEvent { ev ->
                if (focusEnabled && ev.type == KeyEventType.KeyDown &&
                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (focused || emphasized) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}
