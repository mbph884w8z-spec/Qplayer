package com.quarkbox.app.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.quarkbox.app.data.Netdisk115Client
import com.quarkbox.app.data.Qr115SessionInfo
import com.quarkbox.app.data.QrSessionInfo
import com.quarkbox.app.data.QuarkClient
import com.quarkbox.app.ui.components.QrCodeImage
import com.quarkbox.app.ui.theme.AdaptiveLayout
import com.quarkbox.app.ui.theme.ScreenSizeClass
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val LoginModalBg = Color(0xEB18181C)
private val LoginHairline = Color.White.copy(alpha = 0.12f)
private val LoginTextPrimary = Color(0xFFF2F2F7)
private val LoginTextSecondary = Color(0xFF9A9AA1)
private val LoginTextMuted = Color(0xFF6E6E73)
private val LoginInkOnWhite = Color(0xFF12151C)
private val LoginErrorRed = Color(0xFFFF8A80)

/**
 * Qplayer 统一风格网盘登录弹窗（支持夸克网盘 / 115 网盘，扫码 / 网页 / Cookie 三种登录流程）：
 * - 深色半透明玻璃底 + 极细白边 + 24dp 圆角（与 Qplayer 其余弹窗完全一致）；
 * - 纯白聚焦态、半透勾选选中态一眼可分，150ms 平滑颜色过渡；
 * - 登录验证逻辑完全保持不变，仅统一视觉与交互呈现。
 */
@Composable
fun QuarkLoginDialog(
    quarkClient: QuarkClient,
    netdisk115Client: Netdisk115Client,
    initialProvider: String = "quark",
    adaptive: AdaptiveLayout,
    onDismiss: () -> Unit,
    onLoginSuccess: (String) -> Unit
) {
    var provider by remember(initialProvider) {
        mutableStateOf(if (initialProvider.equals("115", true)) "115" else "quark")
    }
    val defaultTab = if (adaptive.sizeClass == ScreenSizeClass.COMPACT) 0 else 1
    var selectedTab by remember { mutableIntStateOf(defaultTab) }
    val qrTabFocus = remember { FocusRequester() }
    val webTabFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        val target = if (defaultTab == 1) qrTabFocus else webTabFocus
        repeat(8) {
            delay(if (it == 0) 80L else 60L)
            if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    val modalShape = RoundedCornerShape(24.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(enabled = true) { onDismiss() }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.Back) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            Column(
                modifier = Modifier
                    .padding(
                        horizontal = if (adaptive.sizeClass == ScreenSizeClass.COMPACT) 14.dp else 32.dp,
                        vertical = 16.dp
                    )
                    .widthIn(max = 620.dp)
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .clip(modalShape)
                    .background(LoginModalBg)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.06f), Color.Transparent)
                        )
                    )
                    .border(1.dp, LoginHairline, modalShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                // 顶栏：Qplayer 品牌标识 + 标题 + 圆形玻璃关闭键
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 20.dp, top = 20.dp, bottom = 12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(50))
                                    .padding(horizontal = 9.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Qplayer",
                                    color = LoginTextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.3.sp
                                )
                            }
                            Text(
                                text = if (provider == "115") "连接 115 网盘" else "连接夸克网盘",
                                color = LoginTextPrimary,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Qplayer 仅用于读取个人网盘影视目录与播放流，凭据仅存于本机",
                            color = LoginTextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    LoginCloseButton(onClick = onDismiss)
                }

                // 来源切换胶囊 + 登录方式分段条
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LoginChoicePill(
                            label = "夸克网盘",
                            selected = provider == "quark",
                            onClick = { provider = "quark" }
                        )
                        LoginChoicePill(
                            label = "115 网盘",
                            selected = provider == "115",
                            onClick = { provider = "115" }
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(14.dp))
                            .padding(4.dp)
                    ) {
                        LoginSegmentTab(
                            label = "网页登录",
                            icon = Icons.Rounded.Language,
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(webTabFocus)
                        )
                        LoginSegmentTab(
                            label = "扫码登录",
                            icon = Icons.Rounded.QrCode2,
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(qrTabFocus)
                        )
                        LoginSegmentTab(
                            label = "Cookie",
                            icon = Icons.Rounded.Key,
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.08f))
                )

                if (provider == "115") {
                    when (selectedTab) {
                        0 -> Web115LoginTab(netdisk115Client = netdisk115Client, onLoginSuccess = { onLoginSuccess("115") })
                        1 -> Qr115LoginTab(netdisk115Client = netdisk115Client, onLoginSuccess = { onLoginSuccess("115") })
                        2 -> Cookie115LoginTab(netdisk115Client = netdisk115Client, onLoginSuccess = { onLoginSuccess("115") })
                    }
                } else {
                    when (selectedTab) {
                        0 -> WebLoginTab(quarkClient = quarkClient, onLoginSuccess = { onLoginSuccess("quark") })
                        1 -> QrLoginTab(quarkClient = quarkClient, onLoginSuccess = { onLoginSuccess("quark") })
                        2 -> CookieLoginTab(quarkClient = quarkClient, onLoginSuccess = { onLoginSuccess("quark") })
                    }
                }
            }
        }
    }
}

/* ==================== Qplayer 统一风格登录弹窗基础控件 ==================== */

@Composable
private fun LoginCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg by animateColorAsState(
        targetValue = if (focused) Color.White else Color.White.copy(alpha = 0.08f),
        animationSpec = tween(150),
        label = "loginCloseBg"
    )
    val border by animateColorAsState(
        targetValue = if (focused) Color.White else Color.White.copy(alpha = 0.14f),
        animationSpec = tween(150),
        label = "loginCloseBorder"
    )
    val fg by animateColorAsState(
        targetValue = if (focused) LoginInkOnWhite else LoginTextPrimary,
        animationSpec = tween(150),
        label = "loginCloseFg"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "关闭",
            tint = fg,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
private fun LoginChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    val bg by animateColorAsState(
        targetValue = when {
            focused -> Color.White
            selected -> Color.White.copy(alpha = 0.20f)
            else -> Color.White.copy(alpha = 0.06f)
        },
        animationSpec = tween(150),
        label = "loginChoiceBg"
    )
    val border by animateColorAsState(
        targetValue = when {
            focused -> Color.White
            selected -> Color.White.copy(alpha = 0.30f)
            else -> Color.White.copy(alpha = 0.10f)
        },
        animationSpec = tween(150),
        label = "loginChoiceBorder"
    )
    val fg by animateColorAsState(
        targetValue = when {
            focused -> LoginInkOnWhite
            selected -> LoginTextPrimary
            else -> LoginTextSecondary
        },
        animationSpec = tween(150),
        label = "loginChoiceFg"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(34.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp)
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun LoginSegmentTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    val bg by animateColorAsState(
        targetValue = when {
            focused -> Color.White
            selected -> Color.White.copy(alpha = 0.16f)
            else -> Color.Transparent
        },
        animationSpec = tween(150),
        label = "loginTabBg"
    )
    val border by animateColorAsState(
        targetValue = when {
            focused -> Color.White
            selected -> Color.White.copy(alpha = 0.24f)
            else -> Color.Transparent
        },
        animationSpec = tween(150),
        label = "loginTabBorder"
    )
    val fg by animateColorAsState(
        targetValue = when {
            focused -> LoginInkOnWhite
            selected -> LoginTextPrimary
            else -> LoginTextSecondary
        },
        animationSpec = tween(150),
        label = "loginTabFg"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(36.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun LoginActionPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    enabled: Boolean = true,
    busy: Boolean = false,
    icon: ImageVector? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    val bg by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.04f)
            focused -> Color.White
            emphasized -> Color.White.copy(alpha = 0.20f)
            else -> Color.White.copy(alpha = 0.09f)
        },
        animationSpec = tween(150),
        label = "loginPillBg"
    )
    val border by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.06f)
            focused -> Color.White
            emphasized -> Color.White.copy(alpha = 0.30f)
            else -> Color.White.copy(alpha = 0.14f)
        },
        animationSpec = tween(150),
        label = "loginPillBorder"
    )
    val fg by animateColorAsState(
        targetValue = when {
            !enabled -> LoginTextMuted
            focused -> LoginInkOnWhite
            else -> LoginTextPrimary
        },
        animationSpec = tween(150),
        label = "loginPillFg"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .then(
                if (enabled) Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                else Modifier
            )
            .padding(horizontal = 18.dp)
    ) {
        if (busy) {
            CircularProgressIndicator(
                color = fg,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp)
            )
        } else {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(16.dp)
                )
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
}

@Composable
private fun LoginCookieTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val bg by animateColorAsState(
        targetValue = if (focused) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.06f),
        animationSpec = tween(150),
        label = "cookieFieldBg"
    )
    val border by animateColorAsState(
        targetValue = if (focused) Color.White else Color.White.copy(alpha = 0.14f),
        animationSpec = tween(150),
        label = "cookieFieldBorder"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 104.dp, max = 148.dp)
            .clip(shape)
            .background(bg)
            .border(if (focused) 2.dp else 1.dp, border, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                color = LoginTextMuted,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(
                color = LoginTextPrimary,
                fontSize = 13.sp,
                lineHeight = 19.sp
            ),
            cursorBrush = SolidColor(Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
        )
    }
}

/* ==================== Quark Cloud Drive Login Tabs ==================== */

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebLoginTab(
    quarkClient: QuarkClient,
    onLoginSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var statusText by remember { mutableStateOf("在下方登录夸克账号后将自动获取凭据") }
    var validating by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun collectQuarkCookies(): String {
        val cm = CookieManager.getInstance()
        val urls = listOf("https://pan.quark.cn/", "https://drive-pc.quark.cn/", "https://quark.cn/")
        val merged = LinkedHashMap<String, String>()
        for (u in urls) {
            val raw = cm.getCookie(u).orEmpty()
            for (part in raw.split(';')) {
                val idx = part.indexOf('=')
                if (idx <= 0) continue
                val k = part.substring(0, idx).trim()
                val v = part.substring(idx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) merged[k] = v
            }
        }
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun tryCaptureAndValidate(manual: Boolean = false) {
        if (validating) return
        val c = collectQuarkCookies()
        if (!c.contains("__puus=") && !c.contains("__pus=")) {
            if (manual) errorMsg = "尚未检测到登录状态，请先完成夸克网页登录"
            return
        }
        validating = true
        errorMsg = ""
        statusText = "检测到登录凭据，正在校验账号…"
        scope.launch {
            try {
                quarkClient.setCookie(c, persist = true)
                quarkClient.validateAndSave()
                onLoginSuccess()
            } catch (e: Exception) {
                validating = false
                errorMsg = e.message ?: "校验失败，请重试"
                statusText = "在下方登录夸克账号后将自动获取凭据"
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1500L)
            if (!validating) {
                tryCaptureAndValidate(manual = false)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.destroy()
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.04f))
                .padding(horizontal = 20.dp, vertical = 10.dp)
        ) {
            if (validating) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = errorMsg.ifBlank { statusText },
                color = if (errorMsg.isNotBlank()) LoginErrorRed else LoginTextSecondary,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(10.dp))
            LoginActionPill(
                label = "同步凭据",
                emphasized = false,
                enabled = !validating,
                onClick = { tryCaptureAndValidate(manual = true) }
            )
        }

        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(410.dp),
            factory = { ctx ->
                CookieManager.getInstance().setAcceptCookie(true)
                WebView(ctx).apply {
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.userAgentString = QuarkClient.WEB_UA
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val u = request?.url?.toString().orEmpty()
                            return !(u.startsWith("http://") || u.startsWith("https://"))
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            tryCaptureAndValidate(manual = false)
                        }
                    }
                    loadUrl("https://pan.quark.cn/")
                    webViewRef = this
                }
            }
        )
    }
}

@Composable
private fun QrLoginTab(
    quarkClient: QuarkClient,
    onLoginSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var session by remember { mutableStateOf<QrSessionInfo?>(null) }
    var status by remember { mutableStateOf("正在生成登录二维码…") }
    var isExpired by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshKey) {
        loading = true
        isExpired = false
        status = "正在生成登录二维码…"
        session = null
        try {
            val info = quarkClient.startQrLogin()
            session = info
            loading = false
            status = "请使用手机「夸克 App」扫描二维码登录"
            while (true) {
                delay(2000L)
                val poll = quarkClient.pollQrLogin(info.token)
                status = poll.message
                when (poll.status) {
                    "success" -> {
                        onLoginSuccess()
                        return@LaunchedEffect
                    }
                    "expired", "failed" -> {
                        isExpired = true
                        return@LaunchedEffect
                    }
                }
            }
        } catch (e: Exception) {
            loading = false
            isExpired = true
            status = "二维码加载失败：${e.message}"
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 14.dp)
    ) {
        if (loading) {
            Box(
                modifier = Modifier
                    .size(148.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
            }
        } else if (session != null) {
            QrCodeImage(content = session!!.qrUrl, sizeDp = 148.dp)
        } else {
            Box(
                modifier = Modifier
                    .size(148.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.QrCode2,
                    contentDescription = null,
                    tint = LoginTextMuted,
                    modifier = Modifier.size(44.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = status,
            color = if (isExpired) LoginErrorRed else LoginTextPrimary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (com.quarkbox.app.ui.tv.isTvUi(context))
                "打开手机夸克 App 扫一扫，免输密码一步授权给 Qplayer"
            else
                "适合平板端或另一台手机扫码，免输密码一步授权给 Qplayer",
            color = LoginTextSecondary,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (session != null && !isExpired && !com.quarkbox.app.ui.tv.isTvUi(context)) {
                LoginActionPill(
                    label = "跳转夸克授权",
                    icon = Icons.Rounded.OpenInNew,
                    emphasized = true,
                    onClick = {
                        runCatching {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(session!!.qrUrl))
                            context.startActivity(intent)
                        }
                    }
                )
            }
            LoginActionPill(
                label = "刷新二维码",
                icon = Icons.Rounded.Refresh,
                emphasized = isExpired || com.quarkbox.app.ui.tv.isTvUi(context),
                onClick = { scope.launch { refreshKey++ } }
            )
        }
    }
}

@Composable
private fun CookieLoginTab(
    quarkClient: QuarkClient,
    onLoginSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var cookieText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Text(
            text = "粘贴夸克网页版 Cookie（需包含 __puus 或 __pus 字段）",
            color = LoginTextSecondary,
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(12.dp))
        LoginCookieTextField(
            value = cookieText,
            onValueChange = { cookieText = it; error = "" },
            placeholder = "例如：__pus=...; __puus=..."
        )
        if (error.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(error, color = LoginErrorRed, style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            LoginActionPill(
                label = "粘贴剪贴板",
                icon = Icons.Rounded.ContentPaste,
                emphasized = false,
                onClick = {
                    val clip = clipboard.getText()?.text.orEmpty().trim()
                    if (clip.isNotBlank()) cookieText = clip
                },
                modifier = Modifier.weight(1f)
            )
            LoginActionPill(
                label = "验证并登录",
                emphasized = true,
                enabled = !busy && cookieText.isNotBlank(),
                busy = busy,
                onClick = {
                    busy = true
                    error = ""
                    scope.launch {
                        try {
                            quarkClient.setCookie(cookieText.trim(), persist = true)
                            quarkClient.validateAndSave()
                            onLoginSuccess()
                        } catch (e: Exception) {
                            error = e.message ?: "Cookie 无效或已过期"
                        } finally {
                            busy = false
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/* ==================== 115 Cloud Drive Login Tabs ==================== */

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Web115LoginTab(
    netdisk115Client: Netdisk115Client,
    onLoginSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var statusText by remember { mutableStateOf("在下方登录 115 账号后将自动获取凭据") }
    var validating by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun collect115Cookies(): String {
        val cm = CookieManager.getInstance()
        val urls = listOf("https://115.com/", "https://webapi.115.com/", "https://my.115.com/")
        val merged = LinkedHashMap<String, String>()
        for (u in urls) {
            val raw = cm.getCookie(u).orEmpty()
            for (part in raw.split(';')) {
                val idx = part.indexOf('=')
                if (idx <= 0) continue
                val k = part.substring(0, idx).trim()
                val v = part.substring(idx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) merged[k] = v
            }
        }
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun tryCaptureAndValidate(manual: Boolean = false) {
        if (validating) return
        val c = collect115Cookies()
        if (!c.contains("UID=") || (!c.contains("CID=") && !c.contains("SEID="))) {
            if (manual) errorMsg = "尚未检测到 115 登录凭据（UID/CID/SEID），请先完成登录"
            return
        }
        validating = true
        errorMsg = ""
        statusText = "检测到 115 凭据，正在校验账号…"
        scope.launch {
            try {
                netdisk115Client.setCookie(c, persist = true)
                netdisk115Client.validateAndSave()
                onLoginSuccess()
            } catch (e: Exception) {
                validating = false
                errorMsg = e.message ?: "115 校验失败，请重试"
                statusText = "在下方登录 115 账号后将自动获取凭据"
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1500L)
            if (!validating) tryCaptureAndValidate(manual = false)
        }
    }

    DisposableEffect(Unit) {
        onDispose { webViewRef?.destroy() }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.04f))
                .padding(horizontal = 20.dp, vertical = 10.dp)
        ) {
            if (validating) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = errorMsg.ifBlank { statusText },
                color = if (errorMsg.isNotBlank()) LoginErrorRed else LoginTextSecondary,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(10.dp))
            LoginActionPill(
                label = "同步凭据",
                emphasized = false,
                enabled = !validating,
                onClick = { tryCaptureAndValidate(manual = true) }
            )
        }

        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(410.dp),
            factory = { ctx ->
                CookieManager.getInstance().setAcceptCookie(true)
                WebView(ctx).apply {
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.userAgentString = Netdisk115Client.UA_115_BROWSER
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val u = request?.url?.toString().orEmpty()
                            return !(u.startsWith("http://") || u.startsWith("https://"))
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            tryCaptureAndValidate(manual = false)
                        }
                    }
                    loadUrl("https://115.com/")
                    webViewRef = this
                }
            }
        )
    }
}

@Composable
private fun Qr115LoginTab(
    netdisk115Client: Netdisk115Client,
    onLoginSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<Qr115SessionInfo?>(null) }
    var status by remember { mutableStateOf("正在生成 115 登录二维码…") }
    var isExpired by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshKey) {
        loading = true
        isExpired = false
        status = "正在生成 115 登录二维码…"
        session = null
        try {
            val info = netdisk115Client.startQrLogin()
            session = info
            loading = false
            status = "请使用手机「115 App」扫一扫登录"
            while (true) {
                delay(2000L)
                val poll = netdisk115Client.pollQrLogin(info)
                status = poll.message
                when (poll.status) {
                    "success" -> {
                        onLoginSuccess()
                        return@LaunchedEffect
                    }
                    "expired", "failed" -> {
                        isExpired = true
                        return@LaunchedEffect
                    }
                }
            }
        } catch (e: Exception) {
            loading = false
            isExpired = true
            status = "115 二维码加载失败：${e.message}"
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 14.dp)
    ) {
        if (loading) {
            Box(
                modifier = Modifier
                    .size(148.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
            }
        } else if (session != null) {
            QrCodeImage(content = session!!.qrUrl, sizeDp = 148.dp)
        } else {
            Box(
                modifier = Modifier
                    .size(148.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.QrCode2,
                    contentDescription = null,
                    tint = LoginTextMuted,
                    modifier = Modifier.size(44.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = status,
            color = if (isExpired) LoginErrorRed else LoginTextPrimary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "打开手机 115 App 右上角扫一扫，支持与夸克网盘在 Qplayer 中同时共存",
            color = LoginTextSecondary,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        LoginActionPill(
            label = "刷新二维码",
            icon = Icons.Rounded.Refresh,
            emphasized = true,
            onClick = { scope.launch { refreshKey++ } }
        )
    }
}

@Composable
private fun Cookie115LoginTab(
    netdisk115Client: Netdisk115Client,
    onLoginSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var cookieText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Text(
            text = "粘贴 115 网页版 Cookie（需包含 UID、CID、SEID 字段）",
            color = LoginTextSecondary,
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(12.dp))
        LoginCookieTextField(
            value = cookieText,
            onValueChange = { cookieText = it; error = "" },
            placeholder = "例如：UID=...; CID=...; SEID=...; KID=..."
        )
        if (error.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(error, color = LoginErrorRed, style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            LoginActionPill(
                label = "粘贴剪贴板",
                icon = Icons.Rounded.ContentPaste,
                emphasized = false,
                onClick = {
                    val clip = clipboard.getText()?.text.orEmpty().trim()
                    if (clip.isNotBlank()) cookieText = clip
                },
                modifier = Modifier.weight(1f)
            )
            LoginActionPill(
                label = "验证并登录 115",
                emphasized = true,
                enabled = !busy && cookieText.isNotBlank(),
                busy = busy,
                onClick = {
                    busy = true
                    error = ""
                    scope.launch {
                        try {
                            netdisk115Client.setCookie(cookieText.trim(), persist = true)
                            netdisk115Client.validateAndSave()
                            onLoginSuccess()
                        } catch (e: Exception) {
                            error = e.message ?: "115 Cookie 无效或已过期"
                        } finally {
                            busy = false
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}
