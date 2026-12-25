package com.quarkbox.app.ui.screens

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.quarkbox.app.QuarkBoxApp
import com.quarkbox.app.data.AppStore
import com.quarkbox.app.data.EmbyAuthException
import com.quarkbox.app.data.EmbyClient
import com.quarkbox.app.data.LOCAL_LIBRARY_SOURCE_ID
import com.quarkbox.app.data.Netdisk115Client
import com.quarkbox.app.data.Qr115SessionInfo
import com.quarkbox.app.data.QrSessionInfo
import com.quarkbox.app.data.QuarkClient
import com.quarkbox.app.data.SmbClient
import com.quarkbox.app.data.SourceCredentialStore
import com.quarkbox.app.data.SourceRecord
import com.quarkbox.app.data.WebDavClient
import com.quarkbox.app.data.WebDavUntrustedCertException
import com.quarkbox.app.data.embySourceId
import com.quarkbox.app.ui.components.QrCodeImage
import com.quarkbox.app.ui.library.DiscoveredLanDevice
import com.quarkbox.app.ui.library.LanDiscoveryHandle
import com.quarkbox.app.ui.library.LibraryColors
import com.quarkbox.app.ui.library.LibraryConfirmDialog
import com.quarkbox.app.ui.library.LibraryTheme
import com.quarkbox.app.ui.library.PillButton
import com.quarkbox.app.ui.library.SkeletonBox
import com.quarkbox.app.ui.library.SourceBrandLogo
import com.quarkbox.app.ui.library.discoverLanServices
import com.quarkbox.app.ui.library.tvKeyHandler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

/* ============================================================
 * 资源库重构 · 第 5 步：双栏「添加来源」居中弹窗（1200×680dp 基准）
 *
 * - 左栏仅四种：夸克网盘 / 115 网盘 / SMB / WebDAV。
 * - 右栏跟随左栏焦点实时切换：
 *   - 夸克 / 115：白色圆角大二维码（不含网盘 logo）+ 3 步说明 + 5 分钟倒计时自动刷新 +
 *     「使用其他方式登录」（Cookie 粘贴校验）。登录成功后自动关闭并打开文件夹抽屉。
 *   - SMB / WebDAV：紧凑表单（SMB 默认端口 445 + 共享路径；WebDAV 默认端口 443）+
 *     Android 原生 NsdManager「自动发现局域网设备」（超时自动停、无设备明确提示、不编造设备）。
 * - 零 CircularProgressIndicator（加载统一使用 SkeletonBox），全部尺寸/颜色走 LibraryTheme。
 * ============================================================ */

internal enum class AddStep { LIST, QR, FORM }

private data class AddSourceOption(
    val type: String,
    val title: String,
    val subtitle: String,
    val isCloud: Boolean
)

private val addSourceOptions = listOf(
    AddSourceOption("quark", "夸克网盘", "扫码登录", true),
    AddSourceOption("115", "115 网盘", "扫码登录", true),
    AddSourceOption("smb", "SMB", "局域网共享", false),
    AddSourceOption("webdav", "WebDAV", "网络存储", false),
    AddSourceOption("emby", "Emby", "媒体服务器", false)
)

private fun defaultPortString(type: String): String = when (type.lowercase()) {
    "smb" -> "445"
    "webdav" -> "443"
    "emby" -> "8096"
    else -> "443"
}

private const val QrCountdownSeconds = 300

private fun formatCountdown(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

@Composable
internal fun RlAddSourceDialog(
    initialStep: AddStep,
    presetType: String,
    existingRecord: SourceRecord?,
    quarkClient: QuarkClient,
    netdisk115Client: Netdisk115Client,
    store: AppStore,
    onClose: () -> Unit,
    onBackToList: () -> Unit = {},
    onLoginSuccess: (String) -> Unit,
    onPendingSaved: (String) -> Unit,
    onDeleted: () -> Unit,
    webDavClient: WebDavClient = QuarkBoxApp.instance.webDavClient,
    onWebDavConnected: (String) -> Unit = { id -> onPendingSaved(id) },
    smbClient: SmbClient = QuarkBoxApp.instance.smbClient,
    onSmbConnected: (String) -> Unit = { id -> onPendingSaved(id) },
    embyClient: EmbyClient = QuarkBoxApp.instance.embyClient,
    onEmbyConnected: (String) -> Unit = { id -> onPendingSaved(id) }
) {
    val normalizedPreset = when (presetType.lowercase()) {
        "115" -> "115"
        "smb" -> "smb"
        "webdav" -> "webdav"
        "emby" -> "emby"
        else -> "quark"
    }

    var selectedType by remember { mutableStateOf(normalizedPreset) }
    var cloudOtherMode by remember { mutableStateOf(false) }

    // 表单状态（按编辑记录初始化；切回再切入时保留）
    val editingId: String? = remember { existingRecord?.id }
    var smbName by remember { mutableStateOf(if (existingRecord?.type.equals("smb", true)) existingRecord?.name.orEmpty() else "") }
    var smbHost by remember { mutableStateOf(if (existingRecord?.type.equals("smb", true)) existingRecord?.host.orEmpty() else "") }
    var smbPort by remember { mutableStateOf(if (existingRecord?.type.equals("smb", true)) existingRecord?.port?.toString().orEmpty().ifBlank { "445" } else "445") }
    var smbShare by remember { mutableStateOf(if (existingRecord?.type.equals("smb", true)) existingRecord?.sharePath.orEmpty() else "") }
    var smbUser by remember { mutableStateOf(if (existingRecord?.type.equals("smb", true)) existingRecord?.username.orEmpty() else "") }
    var smbPass by remember { mutableStateOf("") }
    var smbTesting by remember { mutableStateOf(false) }
    var smbTestError by remember { mutableStateOf("") }

    var davName by remember { mutableStateOf(if (existingRecord?.type.equals("webdav", true)) existingRecord?.name.orEmpty() else "") }
    var davHost by remember { mutableStateOf(if (existingRecord?.type.equals("webdav", true)) existingRecord?.host.orEmpty() else "") }
    var davPort by remember { mutableStateOf(if (existingRecord?.type.equals("webdav", true)) existingRecord?.port?.toString().orEmpty().ifBlank { "443" } else "443") }
    var davRoot by remember { mutableStateOf(if (existingRecord?.type.equals("webdav", true)) existingRecord?.sharePath.orEmpty() else "") }
    var davUser by remember { mutableStateOf(if (existingRecord?.type.equals("webdav", true)) existingRecord?.username.orEmpty() else "") }
    var davPass by remember { mutableStateOf("") }
    var davTesting by remember { mutableStateOf(false) }
    var davTestError by remember { mutableStateOf("") }
    var untrustedCertPrompt by remember { mutableStateOf<WebDavUntrustedCertException?>(null) }

    var embyName by remember { mutableStateOf(if (existingRecord?.type.equals("emby", true)) existingRecord?.name.orEmpty() else "") }
    var embyHost by remember { mutableStateOf(if (existingRecord?.type.equals("emby", true)) existingRecord?.host.orEmpty() else "") }
    var embyPort by remember { mutableStateOf(if (existingRecord?.type.equals("emby", true)) existingRecord?.port?.toString().orEmpty().ifBlank { "8096" } else "8096") }
    var embyBasePath by remember { mutableStateOf(if (existingRecord?.type.equals("emby", true)) existingRecord?.sharePath.orEmpty() else "") }
    var embyUser by remember { mutableStateOf(if (existingRecord?.type.equals("emby", true)) existingRecord?.username.orEmpty() else "") }
    var embyPass by remember { mutableStateOf("") }
    var embyTesting by remember { mutableStateOf(false) }
    var embyTestError by remember { mutableStateOf("") }
    var embyUntrustedCertPrompt by remember { mutableStateOf<WebDavUntrustedCertException?>(null) }
    val dialogScope = rememberCoroutineScope()

    val leftReqs = remember { addSourceOptions.associate { it.type to FocusRequester() } }
    val rightEntryReq = remember { FocusRequester() }
    // Guard against Android Dialog's initial default focus landing on the first left-rail row
    // ("quark") and overwriting presetType/selectedType before LaunchedEffect moves focus.
    var initialFocusSettled by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val target = if (existingRecord != null && !addSourceOptions.first { it.type == selectedType }.isCloud) {
            rightEntryReq
        } else {
            leftReqs[selectedType] ?: leftReqs.getValue("quark")
        }
        repeat(10) {
            delay(40)
            if (runCatching { target.requestFocus() }.isSuccess) {
                initialFocusSettled = true
                return@LaunchedEffect
            }
        }
        initialFocusSettled = true
    }

    val dialogView = LocalView.current
    DisposableEffect(Unit) {
        val w = (dialogView.parent as? DialogWindowProvider)?.window
        w?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED
        )
        onDispose {}
    }

    val handleBack: () -> Unit = {
        if (cloudOtherMode) {
            cloudOtherMode = false
        } else {
            onClose()
        }
    }

    Dialog(
        onDismissRequest = handleBack,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false
        )
    ) {
        LibraryTheme {
            val metrics = LibraryTheme.metrics
            val modalShape = remember(metrics.menuRadius) { RoundedCornerShape(metrics.menuRadius) }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(LibraryColors.Scrim)
                    .onPreviewKeyEvent { ev ->
                        if (ev.key == Key.Back && ev.type == KeyEventType.KeyDown) {
                            handleBack()
                            true
                        } else {
                            false
                        }
                    }
            ) {
                Row(
                    modifier = Modifier
                        .size(metrics.addSourceWidth, metrics.addSourceHeight)
                        .shadow(
                            metrics.menuShadowElevation,
                            modalShape,
                            clip = false,
                            ambientColor = LibraryColors.FocusShadow,
                            spotColor = LibraryColors.FocusShadow
                        )
                        .clip(modalShape)
                        .background(LibraryColors.SurfaceElevated, modalShape)
                        .border(metrics.hairlineWidth, LibraryColors.Hairline, modalShape)
                ) {
                    // ==================== 左栏：仅 4 种来源 ====================
                    Column(
                        modifier = Modifier
                            .width(metrics.addSourceLeftWidth)
                            .fillMaxHeight()
                            .background(LibraryColors.Surface)
                            .padding(metrics.addSourcePanePadding)
                    ) {
                        Text(
                            text = "添加来源",
                            style = metrics.sectionTitleStyle,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(metrics.itemGapSm / 2))
                        Text(
                            text = "选择存储类型",
                            style = metrics.auxStyle,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(metrics.sectionHeaderGap))

                        Column(verticalArrangement = Arrangement.spacedBy(metrics.itemGapSm)) {
                            addSourceOptions.forEachIndexed { idx, opt ->
                                val isSelected = selectedType == opt.type
                                val isFirst = idx == 0
                                val isLast = idx == addSourceOptions.lastIndex
                                AddSourceLeftRow(
                                    option = opt,
                                    selected = isSelected,
                                    focusRequester = leftReqs.getValue(opt.type),
                                    onFocused = {
                                        if (initialFocusSettled && selectedType != opt.type) {
                                            selectedType = opt.type
                                            cloudOtherMode = false
                                        }
                                    },
                                    onConfirmOrRight = {
                                        selectedType = opt.type
                                        runCatching { rightEntryReq.requestFocus() }
                                        true
                                    },
                                    onUp = {
                                        if (isFirst) true
                                        else {
                                            val prev = addSourceOptions[idx - 1].type
                                            runCatching { leftReqs.getValue(prev).requestFocus() }
                                            true
                                        }
                                    },
                                    onDown = {
                                        if (isLast) true
                                        else {
                                            val next = addSourceOptions[idx + 1].type
                                            runCatching { leftReqs.getValue(next).requestFocus() }
                                            true
                                        }
                                    }
                                )
                            }
                        }

                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "↑ ↓ 切换  → 右侧操作\n返回键 关闭",
                            style = metrics.auxStyle.copy(color = LibraryColors.TextTertiary),
                            maxLines = 2
                        )
                    }

                    // 纵向分隔线
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(metrics.hairlineWidth)
                            .background(LibraryColors.Hairline)
                    )

                    // ==================== 右栏：跟随左栏焦点实时切换 ====================
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(metrics.addSourcePanePadding)
                    ) {
                        when (selectedType) {
                            "quark", "115" -> {
                                if (cloudOtherMode) {
                                    AddSourceCookiePane(
                                        provider = selectedType,
                                        quarkClient = quarkClient,
                                        netdisk115Client = netdisk115Client,
                                        entryRequester = rightEntryReq,
                                        onBackToLeft = {
                                            runCatching { leftReqs.getValue(selectedType).requestFocus() }
                                        },
                                        onBackToQr = {
                                            cloudOtherMode = false
                                            runCatching { rightEntryReq.requestFocus() }
                                        },
                                        onLoginSuccess = { onLoginSuccess(selectedType) }
                                    )
                                } else {
                                    AddSourceQrPane(
                                        provider = selectedType,
                                        quarkClient = quarkClient,
                                        netdisk115Client = netdisk115Client,
                                        entryRequester = rightEntryReq,
                                        onBackToLeft = {
                                            runCatching { leftReqs.getValue(selectedType).requestFocus() }
                                        },
                                        onSwitchOther = { cloudOtherMode = true },
                                        onLoginSuccess = { onLoginSuccess(selectedType) }
                                    )
                                }
                            }

                            "smb" -> AddSourceProtocolFormPane(
                                type = "smb",
                                editing = editingId != null && existingRecord?.type.equals("smb", true),
                                name = smbName,
                                onName = { smbName = it },
                                host = smbHost,
                                onHost = { smbHost = it; smbTestError = "" },
                                port = smbPort,
                                onPort = { v -> if (v.length <= 5 && v.all { it.isDigit() }) { smbPort = v; smbTestError = "" } },
                                sharePath = smbShare,
                                onSharePath = { smbShare = it; smbTestError = "" },
                                username = smbUser,
                                onUsername = { smbUser = it; smbTestError = "" },
                                password = smbPass,
                                onPassword = { smbPass = it; smbTestError = "" },
                                busy = smbTesting,
                                externalError = smbTestError,
                                entryRequester = rightEntryReq,
                                onBackToLeft = {
                                    runCatching { leftReqs.getValue("smb").requestFocus() }
                                },
                                onSave = {
                                    if (smbTesting) return@AddSourceProtocolFormPane
                                    val id = editingId?.takeIf { existingRecord?.type.equals("smb", true) }
                                        ?: UUID.randomUUID().toString()
                                    val now = System.currentTimeMillis()
                                    val p = smbPort.trim().toIntOrNull() ?: 445
                                    val effectivePass = if (smbPass.isNotEmpty()) {
                                        smbPass
                                    } else if (editingId != null && existingRecord?.type.equals("smb", true)) {
                                        SourceCredentialStore.getPassword(store.appContext, id).orEmpty()
                                    } else {
                                        ""
                                    }
                                    val candidate = SourceRecord(
                                        id = id,
                                        type = "smb",
                                        name = smbName.trim(),
                                        host = smbHost.trim(),
                                        port = p,
                                        sharePath = smbShare.trim(),
                                        username = smbUser.trim(),
                                        status = "connected",
                                        createdAt = existingRecord?.createdAt?.takeIf { it > 0L } ?: now,
                                        updatedAt = now
                                    )
                                    smbTesting = true
                                    smbTestError = ""
                                    dialogScope.launch {
                                        try {
                                            smbClient.testConnection(candidate, effectivePass)
                                            if (smbPass.isNotEmpty()) {
                                                SourceCredentialStore.savePassword(store.appContext, id, smbPass)
                                            }
                                            store.updateConfig { cfg ->
                                                cfg.copy(sources = cfg.sources.filterNot { it.id == id } + candidate)
                                            }
                                            smbTesting = false
                                            onSmbConnected(id)
                                        } catch (e: Exception) {
                                            smbTesting = false
                                            smbTestError = e.message ?: "SMB 连接失败，请检查主机、端口或共享路径"
                                        }
                                    }
                                },
                                onDelete = if (editingId != null && existingRecord?.type.equals("smb", true)) {
                                    {
                                        SourceCredentialStore.removePassword(store.appContext, editingId)
                                        store.updateConfig { cfg ->
                                            cfg.copy(sources = cfg.sources.filterNot { it.id == editingId })
                                        }
                                        onDeleted()
                                    }
                                } else null
                            )

                            "webdav" -> {
                                fun executeWebDavConnect(overrideFingerprint: String?) {
                                    if (davTesting) return
                                    val id = editingId?.takeIf { existingRecord?.type.equals("webdav", true) }
                                        ?: UUID.randomUUID().toString()
                                    val now = System.currentTimeMillis()
                                    val p = davPort.trim().toIntOrNull() ?: 443
                                    val savedFp = overrideFingerprint
                                        ?: existingRecord?.certFingerprint?.takeIf { it.isNotBlank() }
                                        ?: SourceCredentialStore.getCertFingerprint(store.appContext, id)
                                    val effectivePass = if (davPass.isNotEmpty()) {
                                        davPass
                                    } else if (editingId != null && existingRecord?.type.equals("webdav", true)) {
                                        SourceCredentialStore.getPassword(store.appContext, id).orEmpty()
                                    } else {
                                        ""
                                    }
                                    val candidate = SourceRecord(
                                        id = id,
                                        type = "webdav",
                                        name = davName.trim(),
                                        host = davHost.trim(),
                                        port = p,
                                        sharePath = davRoot.trim(),
                                        username = davUser.trim(),
                                        status = "connected",
                                        certFingerprint = savedFp.orEmpty(),
                                        createdAt = existingRecord?.createdAt?.takeIf { it > 0L } ?: now,
                                        updatedAt = now
                                    )
                                    davTesting = true
                                    davTestError = ""
                                    dialogScope.launch {
                                        try {
                                            webDavClient.testConnection(
                                                record = candidate,
                                                rawPassword = effectivePass,
                                                trustedFingerprint = savedFp
                                            )
                                            if (davPass.isNotEmpty()) {
                                                SourceCredentialStore.savePassword(store.appContext, id, davPass)
                                            }
                                            if (!savedFp.isNullOrBlank()) {
                                                SourceCredentialStore.saveCertFingerprint(store.appContext, id, savedFp)
                                            }
                                            store.updateConfig { cfg ->
                                                cfg.copy(sources = cfg.sources.filterNot { it.id == id } + candidate)
                                            }
                                            davTesting = false
                                            onWebDavConnected(id)
                                        } catch (e: WebDavUntrustedCertException) {
                                            davTesting = false
                                            untrustedCertPrompt = e
                                        } catch (e: Exception) {
                                            davTesting = false
                                            davTestError = e.message ?: "连接失败，请检查地址与网络"
                                        }
                                    }
                                }

                                AddSourceProtocolFormPane(
                                    type = "webdav",
                                    editing = editingId != null && existingRecord?.type.equals("webdav", true),
                                    name = davName,
                                    onName = { davName = it },
                                    host = davHost,
                                    onHost = { davHost = it; davTestError = "" },
                                    port = davPort,
                                    onPort = { v -> if (v.length <= 5 && v.all { it.isDigit() }) { davPort = v; davTestError = "" } },
                                    sharePath = davRoot,
                                    onSharePath = { davRoot = it; davTestError = "" },
                                    username = davUser,
                                    onUsername = { davUser = it; davTestError = "" },
                                    password = davPass,
                                    onPassword = { davPass = it; davTestError = "" },
                                    busy = davTesting,
                                    externalError = davTestError,
                                    entryRequester = rightEntryReq,
                                    onBackToLeft = {
                                        runCatching { leftReqs.getValue("webdav").requestFocus() }
                                    },
                                    onSave = { executeWebDavConnect(null) },
                                    onDelete = if (editingId != null && existingRecord?.type.equals("webdav", true)) {
                                        {
                                            SourceCredentialStore.removePassword(store.appContext, editingId)
                                            SourceCredentialStore.removeCertFingerprint(store.appContext, editingId)
                                            val provKey = "webdav:$editingId"
                                            store.updateConfig { cfg ->
                                                cfg.copy(
                                                    sources = cfg.sources.filterNot { it.id == editingId },
                                                    scanRoots = cfg.scanRoots.filterNot { it.provider.equals(provKey, true) }
                                                )
                                            }
                                            onDeleted()
                                        }
                                    } else null
                                )

                                val cert = untrustedCertPrompt
                                if (cert != null) {
                                    LibraryConfirmDialog(
                                        visible = true,
                                        title = "信任自签证书？",
                                        message = "服务器证书未受系统信任：\n主题：${cert.subject}\nSHA-256 指纹：\n${cert.fingerprint}",
                                        confirmText = "信任并连接",
                                        cancelText = "取消",
                                        isDanger = false,
                                        onConfirm = {
                                            val fp = cert.fingerprint
                                            untrustedCertPrompt = null
                                            executeWebDavConnect(fp)
                                        },
                                        onCancel = { untrustedCertPrompt = null }
                                    )
                                }
                            }

                            "emby" -> {
                                fun executeEmbyLogin(trustedFp: String?) {
                                    if (embyTesting) return
                                    val isEditingEmby = editingId != null && existingRecord?.type.equals("emby", true)
                                    val id = editingId?.takeIf { isEditingEmby } ?: UUID.randomUUID().toString()
                                    val now = System.currentTimeMillis()
                                    val p = embyPort.trim().toIntOrNull() ?: 8096
                                    val savedFp = trustedFp?.takeIf { it.isNotBlank() }
                                        ?: SourceCredentialStore.getCertFingerprint(store.appContext, id)
                                        ?: existingRecord?.certFingerprint?.takeIf { it.isNotBlank() }

                                    val candidate = SourceRecord(
                                        id = id,
                                        type = "emby",
                                        name = embyName.trim(),
                                        host = embyHost.trim(),
                                        port = p,
                                        sharePath = embyBasePath.trim(),
                                        username = embyUser.trim(),
                                        status = "connected",
                                        certFingerprint = savedFp.orEmpty(),
                                        embyUserId = if (isEditingEmby) existingRecord?.embyUserId.orEmpty() else "",
                                        embyServerId = if (isEditingEmby) existingRecord?.embyServerId.orEmpty() else "",
                                        hiddenViewIds = if (isEditingEmby) existingRecord?.hiddenViewIds.orEmpty() else emptyList(),
                                        createdAt = if (isEditingEmby) (existingRecord?.createdAt ?: now) else now,
                                        updatedAt = now
                                    )

                                    val cleanUser = embyUser.trim()
                                    val prevRecord = existingRecord.takeIf { isEditingEmby }
                                    val canTryReuseToken = shouldTryReuseEmbyToken(
                                        isEditingEmby = isEditingEmby,
                                        password = embyPass,
                                        inputUsername = cleanUser,
                                        existingUsername = existingRecord?.username.orEmpty(),
                                        hasToken = SourceCredentialStore.hasEmbyToken(store.appContext, id)
                                    )

                                    embyTesting = true
                                    embyTestError = ""
                                    dialogScope.launch {
                                        suspend fun authenticateAndSave() {
                                            val auth = embyClient.authenticateByName(
                                                record = candidate,
                                                username = cleanUser,
                                                password = embyPass,
                                                trustedFingerprint = savedFp
                                            )
                                            // Store Token ONLY in Keystore; never persist Emby password.
                                            SourceCredentialStore.saveEmbyToken(store.appContext, id, auth.accessToken)
                                            SourceCredentialStore.removePassword(store.appContext, id)
                                            if (!savedFp.isNullOrBlank()) {
                                                SourceCredentialStore.saveCertFingerprint(store.appContext, id, savedFp)
                                            }
                                            val finalRec = candidate.copy(
                                                name = embyName.trim().ifBlank { auth.serverName }.ifBlank { "Emby" },
                                                username = auth.username,
                                                embyUserId = auth.userId,
                                                embyServerId = auth.serverId
                                            )
                                            embyPass = ""
                                            store.updateConfig { cfg ->
                                                cfg.copy(sources = cfg.sources.filterNot { it.id == id } + finalRec)
                                            }
                                        }

                                        fun restorePreviousRecord() {
                                            if (prevRecord != null) {
                                                store.updateConfig { cfg ->
                                                    cfg.copy(sources = cfg.sources.filterNot { it.id == id } + prevRecord)
                                                }
                                            }
                                        }

                                        try {
                                            if (canTryReuseToken) {
                                                // Re-validate existing Keystore token when editing the same user with blank password.
                                                if (!savedFp.isNullOrBlank()) {
                                                    SourceCredentialStore.saveCertFingerprint(store.appContext, id, savedFp)
                                                }
                                                store.updateConfig { cfg ->
                                                    cfg.copy(sources = cfg.sources.filterNot { it.id == id } + candidate)
                                                }
                                                var reused = false
                                                try {
                                                    val info = embyClient.testConnection(id)
                                                    val updated = candidate.copy(
                                                        name = candidate.name.ifBlank { info.serverName }.ifBlank { "Emby" },
                                                        embyServerId = info.serverId.ifBlank { candidate.embyServerId }
                                                    )
                                                    store.updateConfig { cfg ->
                                                        cfg.copy(sources = cfg.sources.filterNot { it.id == id } + updated)
                                                    }
                                                    reused = true
                                                } catch (e: EmbyAuthException) {
                                                    if (!e.tokenExpired) {
                                                        restorePreviousRecord()
                                                        throw e
                                                    }
                                                    // Existing token expired; fall through to passwordless AuthenticateByName.
                                                } catch (e: Exception) {
                                                    restorePreviousRecord()
                                                    throw e
                                                }
                                                if (!reused) {
                                                    try {
                                                        authenticateAndSave()
                                                    } catch (e: Exception) {
                                                        restorePreviousRecord()
                                                        throw e
                                                    }
                                                }
                                            } else {
                                                authenticateAndSave()
                                            }
                                            embyTesting = false
                                            onEmbyConnected(id)
                                        } catch (e: WebDavUntrustedCertException) {
                                            embyTesting = false
                                            embyUntrustedCertPrompt = e
                                        } catch (e: Exception) {
                                            embyTesting = false
                                            embyTestError = e.message ?: "Emby 登录失败，请检查地址与账号"
                                        }
                                    }
                                }

                                AddSourceProtocolFormPane(
                                    type = "emby",
                                    editing = editingId != null && existingRecord?.type.equals("emby", true),
                                    name = embyName,
                                    onName = { embyName = it },
                                    host = embyHost,
                                    onHost = { embyHost = it; embyTestError = "" },
                                    port = embyPort,
                                    onPort = { v -> if (v.length <= 5 && v.all { it.isDigit() }) { embyPort = v; embyTestError = "" } },
                                    sharePath = embyBasePath,
                                    onSharePath = { embyBasePath = it; embyTestError = "" },
                                    username = embyUser,
                                    onUsername = { embyUser = it; embyTestError = "" },
                                    password = embyPass,
                                    onPassword = { embyPass = it; embyTestError = "" },
                                    busy = embyTesting,
                                    externalError = embyTestError,
                                    entryRequester = rightEntryReq,
                                    onBackToLeft = {
                                        runCatching { leftReqs.getValue("emby").requestFocus() }
                                    },
                                    onSave = { executeEmbyLogin(null) },
                                    onDelete = if (editingId != null && existingRecord?.type.equals("emby", true)) {
                                        {
                                            SourceCredentialStore.removeEmbyToken(store.appContext, editingId)
                                            SourceCredentialStore.removePassword(store.appContext, editingId)
                                            SourceCredentialStore.removeCertFingerprint(store.appContext, editingId)
                                            QuarkBoxApp.instance.embyMediaRepository.clearServer(editingId)
                                            val targetSourceId = embySourceId(editingId)
                                            store.updateConfig { cfg ->
                                                cfg.copy(
                                                    sources = cfg.sources.filterNot { it.id == editingId },
                                                    activeSourceId = if (cfg.activeSourceId == targetSourceId) {
                                                        LOCAL_LIBRARY_SOURCE_ID
                                                    } else cfg.activeSourceId
                                                )
                                            }
                                            onDeleted()
                                        }
                                    } else null
                                )

                                val cert = embyUntrustedCertPrompt
                                if (cert != null) {
                                    LibraryConfirmDialog(
                                        visible = true,
                                        title = "信任自签证书？",
                                        message = "服务器证书未受系统信任：\n主题：${cert.subject}\nSHA-256 指纹：\n${cert.fingerprint}",
                                        confirmText = "信任并登录",
                                        cancelText = "取消",
                                        isDanger = false,
                                        onConfirm = {
                                            val fp = cert.fingerprint
                                            embyUntrustedCertPrompt = null
                                            executeEmbyLogin(fp)
                                        },
                                        onCancel = { embyUntrustedCertPrompt = null }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddSourceLeftRow(
    option: AddSourceOption,
    selected: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onConfirmOrRight: () -> Boolean,
    onUp: () -> Boolean,
    onDown: () -> Boolean
) {
    val metrics = LibraryTheme.metrics
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = remember(metrics.menuItemRadius) { RoundedCornerShape(metrics.menuItemRadius) }

    val bg = when {
        focused -> LibraryColors.AccentLight
        selected -> LibraryColors.SecondaryButtonBg
        else -> LibraryColors.Transparent
    }
    val titleColor = when {
        focused -> LibraryColors.OnLight
        selected -> LibraryColors.TextPrimary
        else -> LibraryColors.TextSecondary
    }
    val subColor = when {
        focused -> LibraryColors.OnLight.copy(alpha = 0.72f)
        else -> LibraryColors.TextTertiary
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(metrics.addSourceLeftRowHeight)
            .clip(shape)
            .background(bg, shape)
            .focusRequester(focusRequester)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .tvKeyHandler(
                onClick = { onConfirmOrRight() },
                onRight = onConfirmOrRight,
                onUp = onUp,
                onDown = onDown,
                onLeft = { true }
            )
            .focusable(interactionSource = interaction)
            .clickable(interactionSource = interaction, indication = null) { onConfirmOrRight() }
            .padding(horizontal = metrics.itemGapMd)
    ) {
        SourceBrandLogo(provider = option.type, size = metrics.menuHeaderIconSize)
        Spacer(Modifier.width(metrics.itemGapMd))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = option.title,
                style = metrics.bodyMediumStyle.copy(
                    color = titleColor,
                    fontWeight = FontWeight.SemiBold
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = option.subtitle,
                style = metrics.auxStyle.copy(color = subColor),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/* ============================================================
 * 右栏：网盘二维码扫码登录（无网盘 logo 在扫码区，含 5 分钟倒计时与自动刷新）
 * ============================================================ */
@Composable
private fun AddSourceQrPane(
    provider: String,
    quarkClient: QuarkClient,
    netdisk115Client: Netdisk115Client,
    entryRequester: FocusRequester,
    onBackToLeft: () -> Unit,
    onSwitchOther: () -> Unit,
    onLoginSuccess: () -> Unit
) {
    val is115 = provider == "115"
    val appTitle = if (is115) "115 App" else "夸克 App"
    var session by remember(provider) { mutableStateOf<QrSessionInfo?>(null) }
    var session115 by remember(provider) { mutableStateOf<Qr115SessionInfo?>(null) }
    var loading by remember(provider) { mutableStateOf(true) }
    var expired by remember(provider) { mutableStateOf(false) }
    var statusText by remember(provider) { mutableStateOf("正在生成登录二维码…") }
    var refreshKey by remember(provider) { mutableIntStateOf(0) }
    var countdownSec by remember(provider, refreshKey) { mutableIntStateOf(QrCountdownSeconds) }

    val refreshBtnReq = remember { FocusRequester() }

    // 倒计时并在归零时自动刷新二维码
    LaunchedEffect(provider, refreshKey, loading, expired) {
        if (loading || expired) return@LaunchedEffect
        countdownSec = QrCountdownSeconds
        while (countdownSec > 0) {
            delay(1000L)
            countdownSec--
        }
        refreshKey++
    }

    // 拉取二维码与轮询扫码状态
    LaunchedEffect(provider, refreshKey) {
        loading = true
        expired = false
        statusText = "正在生成登录二维码…"
        session = null
        session115 = null
        try {
            if (is115) {
                val info = netdisk115Client.startQrLogin()
                session115 = info
                loading = false
                statusText = "等待手机扫码确认"
                while (true) {
                    delay(2000L)
                    val poll = netdisk115Client.pollQrLogin(info)
                    statusText = poll.message
                    when (poll.status) {
                        "success" -> {
                            onLoginSuccess()
                            return@LaunchedEffect
                        }
                        "expired", "failed" -> {
                            expired = true
                            return@LaunchedEffect
                        }
                    }
                }
            } else {
                val info = quarkClient.startQrLogin()
                session = info
                loading = false
                statusText = "等待手机扫码确认"
                while (true) {
                    delay(2000L)
                    val poll = quarkClient.pollQrLogin(info.token)
                    statusText = poll.message
                    when (poll.status) {
                        "success" -> {
                            onLoginSuccess()
                            return@LaunchedEffect
                        }
                        "expired", "failed" -> {
                            expired = true
                            return@LaunchedEffect
                        }
                    }
                }
            }
        } catch (_: Exception) {
            loading = false
            expired = true
            statusText = "二维码获取失败，请检查网络后重试"
        }
    }

    val qrUrl = if (is115) session115?.qrUrl else session?.qrUrl
    AddSourceQrPaneContent(
        appTitle = appTitle,
        qrUrl = qrUrl,
        loading = loading,
        expired = expired,
        statusText = statusText,
        countdownText = "二维码 ${formatCountdown(countdownSec)} 后刷新",
        entryRequester = entryRequester,
        refreshBtnReq = refreshBtnReq,
        onBackToLeft = onBackToLeft,
        onSwitchOther = onSwitchOther,
        onRefresh = { refreshKey++ }
    )
}

@Composable
private fun AddSourceQrPaneContent(
    appTitle: String,
    qrUrl: String?,
    loading: Boolean,
    expired: Boolean,
    statusText: String,
    countdownText: String,
    entryRequester: FocusRequester,
    refreshBtnReq: FocusRequester,
    onBackToLeft: () -> Unit,
    onSwitchOther: () -> Unit,
    onRefresh: () -> Unit
) {
    val metrics = LibraryTheme.metrics
    val qrCardShape = remember(metrics.qrCardRadius) { RoundedCornerShape(metrics.qrCardRadius) }

    Column(
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxSize()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metrics.dialogPadding),
            modifier = Modifier.fillMaxWidth()
        ) {
            // 左侧：白色圆角大二维码（严禁放网盘 logo）
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(metrics.addSourceQrSize + metrics.addSourceQrPad * 2)
                        .clip(qrCardShape)
                        .background(LibraryColors.PrimaryButtonFocusedBg, qrCardShape)
                ) {
                    when {
                        loading -> SkeletonBox(
                            modifier = Modifier.size(metrics.addSourceQrSize),
                            cornerRadius = metrics.skeletonRadius
                        )
                        expired || qrUrl.isNullOrBlank() -> Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(metrics.itemGapMd)
                        ) {
                            Text(
                                text = "二维码已失效",
                                style = metrics.bodyMediumStyle.copy(
                                    color = LibraryColors.Danger,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(metrics.itemGapSm))
                            Text(
                                text = "请按刷新重试",
                                style = metrics.auxStyle.copy(color = LibraryColors.OnLight.copy(alpha = 0.72f)),
                                textAlign = TextAlign.Center
                            )
                        }
                        else -> QrCodeImage(content = qrUrl, sizeDp = metrics.addSourceQrSize)
                    }
                }
                Spacer(Modifier.height(metrics.itemGapMd))
                Text(
                    text = if (expired) "等待手动刷新" else countdownText,
                    style = metrics.auxStyle.copy(
                        color = if (expired) LibraryColors.Danger else LibraryColors.TextSecondary
                    ),
                    maxLines = 1
                )
            }

            // 右侧：标题 + 三步说明 + 操作按钮
            Column(
                verticalArrangement = Arrangement.spacedBy(metrics.itemGapMd),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = "使用 $appTitle 扫码登录",
                    style = metrics.sectionTitleStyle,
                    maxLines = 2
                )

                Column(verticalArrangement = Arrangement.spacedBy(metrics.itemGapSm)) {
                    QrStepRow(index = "1", text = "在手机上打开 $appTitle")
                    QrStepRow(index = "2", text = "使用扫一扫扫描左侧二维码")
                    QrStepRow(index = "3", text = "确认登录后自动进入选文件夹")
                }

                Text(
                    text = statusText,
                    style = metrics.auxStyle.copy(
                        color = if (expired) LibraryColors.Danger else LibraryColors.Success
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(metrics.itemGapSm / 2))

                Row(horizontalArrangement = Arrangement.spacedBy(metrics.itemGapMd)) {
                    PillButton(
                        text = "使用其他方式登录",
                        onClick = onSwitchOther,
                        primary = false,
                        focusRequester = entryRequester,
                        onLeft = { onBackToLeft(); true },
                        onRight = {
                            if (expired) {
                                runCatching { refreshBtnReq.requestFocus() }
                                true
                            } else true
                        },
                        onUp = { true },
                        onDown = { true }
                    )
                    if (expired) {
                        PillButton(
                            text = "刷新二维码",
                            onClick = onRefresh,
                            primary = true,
                            focusRequester = refreshBtnReq,
                            onLeft = { runCatching { entryRequester.requestFocus() }; true },
                            onRight = { true },
                            onUp = { true },
                            onDown = { true }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QrStepRow(index: String, text: String) {
    val metrics = LibraryTheme.metrics
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(metrics.addSourceStepBadge)
                .clip(CircleShape)
                .background(LibraryColors.StatusBadgeBgNeutral)
        ) {
            Text(
                text = index,
                style = metrics.auxStyle.copy(
                    color = LibraryColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                ),
                maxLines = 1
            )
        }
        Spacer(Modifier.width(metrics.itemGapMd))
        Text(
            text = text,
            style = metrics.bodyStyle.copy(color = LibraryColors.TextSecondary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/* ============================================================
 * 右栏：其他方式登录（Cookie 粘贴校验，复用现有 client）
 * ============================================================ */
@Composable
private fun AddSourceCookiePane(
    provider: String,
    quarkClient: QuarkClient,
    netdisk115Client: Netdisk115Client,
    entryRequester: FocusRequester,
    onBackToLeft: () -> Unit,
    onBackToQr: () -> Unit,
    onLoginSuccess: () -> Unit
) {
    val metrics = LibraryTheme.metrics
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val kb = LocalSoftwareKeyboardController.current
    val is115 = provider == "115"
    var cookieText by remember(provider) { mutableStateOf("") }
    var busy by remember(provider) { mutableStateOf(false) }
    var errorMsg by remember(provider) { mutableStateOf("") }

    val inputReq = entryRequester
    val pasteReq = remember { FocusRequester() }
    val submitReq = remember { FocusRequester() }
    val backQrReq = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(40)
        runCatching { inputReq.requestFocus() }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(metrics.itemGapMd),
        modifier = Modifier.fillMaxSize()
    ) {
        Text(
            text = if (is115) "115 网盘 Cookie 登录" else "夸克网盘 Cookie 登录",
            style = metrics.sectionTitleStyle,
            maxLines = 1
        )
        Text(
            text = if (is115) "粘贴包含 UID、CID、SEID 的网页 Cookie" else "粘贴包含 __puus 或 __pus 的网页 Cookie",
            style = metrics.auxStyle,
            maxLines = 1
        )

        val fieldInteraction = remember { MutableInteractionSource() }
        val fieldFocused by fieldInteraction.collectIsFocusedAsState()
        val shape = remember(metrics.skeletonRadius) { RoundedCornerShape(metrics.skeletonRadius) }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(metrics.addSourceCookieHeight)
                .clip(shape)
                .background(LibraryColors.Surface, shape)
                .border(
                    width = if (fieldFocused) metrics.dashedStrokeWidth else metrics.hairlineWidth,
                    color = if (fieldFocused) LibraryColors.AccentLight else LibraryColors.Hairline,
                    shape = shape
                )
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (ev.key) {
                        Key.DirectionLeft -> { onBackToLeft(); true }
                        Key.DirectionDown -> { runCatching { pasteReq.requestFocus() }; true }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            kb?.show()
                            false
                        }
                        else -> false
                    }
                }
                .padding(metrics.itemGapMd)
        ) {
            BasicTextField(
                value = cookieText,
                onValueChange = { cookieText = it; errorMsg = "" },
                textStyle = metrics.bodyStyle,
                cursorBrush = SolidColor(LibraryColors.AccentLight),
                decorationBox = { inner ->
                    if (cookieText.isEmpty()) {
                        Text(
                            text = if (is115) "UID=...; CID=...; SEID=..." else "__pus=...; __puus=...",
                            style = metrics.bodyStyle.copy(color = LibraryColors.TextTertiary)
                        )
                    }
                    inner()
                },
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(inputReq)
                    .focusable(interactionSource = fieldInteraction)
            )
        }

        if (errorMsg.isNotBlank()) {
            Text(
                text = errorMsg,
                style = metrics.auxStyle.copy(color = LibraryColors.Danger),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.weight(1f))

        Row(horizontalArrangement = Arrangement.spacedBy(metrics.itemGapMd)) {
            PillButton(
                text = "粘贴剪贴板",
                onClick = {
                    val clip = clipboard.getText()?.text.orEmpty().trim()
                    if (clip.isNotBlank()) {
                        cookieText = clip
                        errorMsg = ""
                    } else {
                        errorMsg = "剪贴板为空"
                    }
                },
                primary = false,
                focusRequester = pasteReq,
                onUp = { runCatching { inputReq.requestFocus() }; true },
                onLeft = { onBackToLeft(); true },
                onRight = { runCatching { submitReq.requestFocus() }; true },
                onDown = { true }
            )
            PillButton(
                text = if (busy) "验证中…" else "验证并登录",
                onClick = {
                    val trimmed = cookieText.trim()
                    if (trimmed.isBlank()) {
                        errorMsg = "请先粘贴 Cookie"
                        return@PillButton
                    }
                    busy = true
                    errorMsg = ""
                    scope.launch {
                        try {
                            if (is115) {
                                netdisk115Client.setCookie(trimmed, persist = true)
                                netdisk115Client.validateAndSave()
                            } else {
                                quarkClient.setCookie(trimmed, persist = true)
                                quarkClient.validateAndSave()
                            }
                            onLoginSuccess()
                        } catch (e: Exception) {
                            errorMsg = e.message ?: "Cookie 无效或已过期"
                        } finally {
                            busy = false
                        }
                    }
                },
                primary = true,
                enabled = !busy,
                syncing = busy,
                focusRequester = submitReq,
                onUp = { runCatching { inputReq.requestFocus() }; true },
                onLeft = { runCatching { pasteReq.requestFocus() }; true },
                onRight = { runCatching { backQrReq.requestFocus() }; true },
                onDown = { true }
            )
            PillButton(
                text = "返回扫码",
                onClick = onBackToQr,
                primary = false,
                focusRequester = backQrReq,
                onUp = { runCatching { inputReq.requestFocus() }; true },
                onLeft = { runCatching { submitReq.requestFocus() }; true },
                onRight = { true },
                onDown = { true }
            )
        }
    }
}

/* ============================================================
 * 右栏：SMB / WebDAV / Emby 表单 + NsdManager 局域网自动发现
 * ============================================================ */
internal fun validateProtocolSourceForm(
    type: String,
    host: String,
    port: String,
    username: String
): String {
    val h = host.trim()
    val p = port.trim().toIntOrNull()
    val isSmb = type == "smb"
    val isEmby = type == "emby"
    return when {
        h.isBlank() -> if (isSmb) "请填写主机地址" else "请填写服务器地址"
        p == null || p !in 1..65535 -> "端口需为 1–65535 的数字"
        isEmby && username.trim().isBlank() -> "请填写 Emby 用户名"
        else -> ""
    }
}

internal fun shouldTryReuseEmbyToken(
    isEditingEmby: Boolean,
    password: String,
    inputUsername: String,
    existingUsername: String,
    hasToken: Boolean
): Boolean =
    isEditingEmby &&
        password.isEmpty() &&
        hasToken &&
        inputUsername.trim() == existingUsername

@Composable
private fun AddSourceProtocolFormPane(
    type: String,
    editing: Boolean,
    name: String,
    onName: (String) -> Unit,
    host: String,
    onHost: (String) -> Unit,
    port: String,
    onPort: (String) -> Unit,
    sharePath: String,
    onSharePath: (String) -> Unit,
    username: String,
    onUsername: (String) -> Unit,
    password: String,
    onPassword: (String) -> Unit,
    busy: Boolean = false,
    externalError: String = "",
    entryRequester: FocusRequester,
    onBackToLeft: () -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val metrics = LibraryTheme.metrics
    val context = LocalContext.current
    val kb = LocalSoftwareKeyboardController.current
    val isSmb = type == "smb"
    val isEmby = type == "emby"
    val serviceType = if (isSmb) "_smb._tcp." else "_webdav._tcp."
    val defaultPort = defaultPortString(type)

    var passwordVisible by remember(type) { mutableStateOf(false) }
    var formError by remember(type) { mutableStateOf("") }
    var discovering by remember(type) { mutableStateOf(false) }
    var discoveryDone by remember(type) { mutableStateOf(false) }
    val discoveredDevices = remember(type) { mutableStateListOf<DiscoveredLanDevice>() }
    var discoveryHandle by remember(type) { mutableStateOf<LanDiscoveryHandle?>(null) }

    DisposableEffect(type) {
        onDispose {
            discoveryHandle?.stop()
            discoveryHandle = null
        }
    }

    fun startLanDiscovery() {
        discoveryHandle?.stop()
        discoveredDevices.clear()
        discoveryDone = false
        discovering = true
        discoveryHandle = discoverLanServices(
            context = context,
            serviceType = serviceType,
            timeoutMs = 5000L,
            onFound = { dev ->
                if (discoveredDevices.none { it.host == dev.host && it.port == dev.port }) {
                    discoveredDevices.add(dev)
                }
            },
            onFinished = {
                discovering = false
                discoveryDone = true
                discoveryHandle = null
            }
        )
    }

    fun validateAndSave() {
        val err = validateProtocolSourceForm(type = type, host = host, port = port, username = username)
        formError = err
        if (err.isEmpty()) {
            onSave()
        }
    }

    val discoverReq = entryRequester
    val saveReq = remember { FocusRequester() }
    val nameReq = remember { FocusRequester() }
    val hostReq = remember { FocusRequester() }
    val portReq = remember { FocusRequester() }
    val shareReq = remember { FocusRequester() }
    val userReq = remember { FocusRequester() }
    val passReq = remember { FocusRequester() }
    val eyeReq = remember { FocusRequester() }

    Column(
        verticalArrangement = Arrangement.spacedBy(metrics.itemGapSm),
        modifier = Modifier.fillMaxSize()
    ) {
        // 头部：标题 + 自动发现按钮（SMB/WebDAV） + 保存/登录
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = when {
                    isEmby -> "Emby 媒体服务器"
                    isSmb -> "SMB 共享"
                    else -> "WebDAV"
                },
                style = metrics.sectionTitleStyle,
                maxLines = 1
            )
            Row(horizontalArrangement = Arrangement.spacedBy(metrics.itemGapMd)) {
                if (!isEmby) {
                    PillButton(
                        text = if (discovering) "正在发现…" else "自动发现局域网设备",
                        onClick = { if (!discovering) startLanDiscovery() },
                        primary = false,
                        syncing = discovering,
                        focusRequester = discoverReq,
                        onLeft = { onBackToLeft(); true },
                        onRight = { runCatching { saveReq.requestFocus() }; true },
                        onUp = { true },
                        onDown = { runCatching { nameReq.requestFocus() }; true }
                    )
                }
                PillButton(
                    text = when {
                        busy && isEmby -> "正在登录…"
                        busy -> "正在连接…"
                        isEmby -> "登录并连接"
                        else -> "保存"
                    },
                    onClick = { if (!busy) validateAndSave() },
                    primary = true,
                    syncing = busy,
                    focusRequester = if (isEmby) entryRequester else saveReq,
                    onLeft = {
                        if (isEmby) onBackToLeft()
                        else runCatching { discoverReq.requestFocus() }
                        true
                    },
                    onRight = { true },
                    onUp = { true },
                    onDown = { runCatching { nameReq.requestFocus() }; true }
                )
            }
        }

        // 发现状态栏（扫描中骨架呼吸，无设备明确提示，扫到回填主机与端口）
        if (discovering || discoveryDone) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(metrics.addSourceScanBannerHeight)
                    .clip(RoundedCornerShape(metrics.tagRadius))
                    .background(LibraryColors.Surface)
                    .border(metrics.hairlineWidth, LibraryColors.Hairline, RoundedCornerShape(metrics.tagRadius))
                    .padding(horizontal = metrics.itemGapMd)
            ) {
                when {
                    discovering && discoveredDevices.isEmpty() -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(metrics.itemGapMd)
                    ) {
                        SkeletonBox(
                            modifier = Modifier.width(metrics.addSourceLabelWidth).height(metrics.itemGapLg),
                            cornerRadius = metrics.tagRadius
                        )
                        Text(
                            text = "正在扫描局域网 $serviceType 设备…",
                            style = metrics.auxStyle,
                            maxLines = 1
                        )
                    }
                    discoveredDevices.isNotEmpty() -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(metrics.itemGapSm)
                    ) {
                        discoveredDevices.take(2).forEach { dev ->
                            val pillInt = remember { MutableInteractionSource() }
                            val pillFocused by pillInt.collectIsFocusedAsState()
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (pillFocused) LibraryColors.AccentLight else LibraryColors.StatusBadgeBgSuccess)
                                    .tvKeyHandler(
                                        onClick = {
                                            onHost(dev.host)
                                            onPort(dev.port.toString())
                                            if (name.isBlank()) onName(dev.name)
                                            formError = ""
                                        }
                                    )
                                    .focusable(interactionSource = pillInt)
                                    .clickable(interactionSource = pillInt, indication = null) {
                                        onHost(dev.host)
                                        onPort(dev.port.toString())
                                        if (name.isBlank()) onName(dev.name)
                                        formError = ""
                                    }
                                    .padding(horizontal = metrics.itemGapMd, vertical = metrics.itemGapSm / 2)
                            ) {
                                Text(
                                    text = "${dev.name} (${dev.host}:${dev.port})",
                                    style = metrics.auxStyle.copy(
                                        color = if (pillFocused) LibraryColors.OnLight else LibraryColors.Success
                                    ),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    else -> Text(
                        text = "未发现局域网设备，可手动填写",
                        style = metrics.auxStyle.copy(color = LibraryColors.TextSecondary),
                        maxLines = 1
                    )
                }
            }
        }

        // 名称
        CompactFormField(
            label = "名称",
            value = name,
            onValueChange = onName,
            placeholder = when {
                isEmby -> "例如：客厅 Emby（留空取服务器名）"
                isSmb -> "例如：客厅 NAS（可选）"
                else -> "例如：我的 WebDAV（可选）"
            },
            focusRequester = nameReq,
            onOpenIme = { kb?.show() },
            onLeft = { onBackToLeft(); true },
            onUp = { runCatching { (if (isEmby) entryRequester else discoverReq).requestFocus() }; true },
            onDown = { runCatching { hostReq.requestFocus() }; true }
        )

        // 主机 / 服务器地址 + 端口
        Row(
            horizontalArrangement = Arrangement.spacedBy(metrics.itemGapMd),
            modifier = Modifier.fillMaxWidth()
        ) {
            CompactFormField(
                label = if (isSmb) "主机" else "服务器地址",
                value = host,
                onValueChange = { onHost(it); formError = "" },
                placeholder = when {
                    isEmby -> "http://192.168.1.10 或 https://nas.example.com/emby"
                    isSmb -> "192.168.1.10"
                    else -> "https://nas.example.com"
                },
                focusRequester = hostReq,
                onOpenIme = { kb?.show() },
                onLeft = { onBackToLeft(); true },
                onRight = { runCatching { portReq.requestFocus() }; true },
                onUp = { runCatching { nameReq.requestFocus() }; true },
                onDown = { runCatching { shareReq.requestFocus() }; true },
                modifier = Modifier.weight(1f)
            )
            CompactFormField(
                label = "端口",
                value = port,
                onValueChange = { onPort(it); formError = "" },
                placeholder = defaultPort,
                keyboardType = KeyboardType.Number,
                labelWidthOverride = true,
                focusRequester = portReq,
                onOpenIme = { kb?.show() },
                onLeft = { runCatching { hostReq.requestFocus() }; true },
                onRight = { true },
                onUp = { runCatching { nameReq.requestFocus() }; true },
                onDown = { runCatching { shareReq.requestFocus() }; true },
                modifier = Modifier.width(metrics.addSourcePortWidth + metrics.itemGapLg * 4)
            )
        }

        // 共享路径（SMB） / 根路径（WebDAV） / 反代子路径（Emby）
        CompactFormField(
            label = when {
                isEmby -> "子路径"
                isSmb -> "共享路径"
                else -> "根路径"
            },
            value = sharePath,
            onValueChange = onSharePath,
            placeholder = when {
                isEmby -> "可选，例如 /emby（反代时填写）"
                isSmb -> "留空自动列出共享（如 Movies）"
                else -> "/dav 或 /media（可选）"
            },
            focusRequester = shareReq,
            onOpenIme = { kb?.show() },
            onLeft = { onBackToLeft(); true },
            onUp = { runCatching { hostReq.requestFocus() }; true },
            onDown = { runCatching { userReq.requestFocus() }; true }
        )

        // 用户名 + 密码（含显隐按钮）
        Row(
            horizontalArrangement = Arrangement.spacedBy(metrics.itemGapMd),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            CompactFormField(
                label = "用户名",
                value = username,
                onValueChange = onUsername,
                placeholder = if (isEmby) "必填" else "可选",
                focusRequester = userReq,
                onOpenIme = { kb?.show() },
                onLeft = { onBackToLeft(); true },
                onRight = { runCatching { passReq.requestFocus() }; true },
                onUp = { runCatching { (if (isSmb || isEmby) shareReq else hostReq).requestFocus() }; true },
                onDown = { runCatching { (if (isEmby) entryRequester else saveReq).requestFocus() }; true },
                modifier = Modifier.weight(1f)
            )
            CompactFormField(
                label = if (isEmby) "密码（可选）" else "密码",
                value = password,
                onValueChange = onPassword,
                placeholder = when {
                    isEmby && editing -> "留空沿用当前 Token"
                    isEmby -> "仅用于换取 Token"
                    editing -> "留空保持"
                    else -> "可选"
                },
                isPassword = true,
                passwordVisible = passwordVisible,
                labelWidthOverride = isEmby,
                focusRequester = passReq,
                onOpenIme = { kb?.show() },
                onLeft = { runCatching { userReq.requestFocus() }; true },
                onRight = { runCatching { eyeReq.requestFocus() }; true },
                onUp = { runCatching { (if (isSmb || isEmby) shareReq else hostReq).requestFocus() }; true },
                onDown = { runCatching { (if (isEmby) entryRequester else saveReq).requestFocus() }; true },
                modifier = Modifier.weight(1f)
            )
            val eyeInt = remember { MutableInteractionSource() }
            val eyeFocused by eyeInt.collectIsFocusedAsState()
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(metrics.addSourceFieldHeight)
                    .clip(RoundedCornerShape(metrics.skeletonRadius))
                    .background(if (eyeFocused) LibraryColors.AccentLight else LibraryColors.Surface)
                    .border(metrics.hairlineWidth, LibraryColors.Hairline, RoundedCornerShape(metrics.skeletonRadius))
                    .focusRequester(eyeReq)
                    .tvKeyHandler(
                        onClick = { passwordVisible = !passwordVisible },
                        onLeft = { runCatching { passReq.requestFocus() }; true },
                        onRight = { true },
                        onUp = { runCatching { (if (isSmb || isEmby) shareReq else portReq).requestFocus() }; true },
                        onDown = { runCatching { (if (isEmby) entryRequester else saveReq).requestFocus() }; true }
                    )
                    .focusable(interactionSource = eyeInt)
                    .clickable(interactionSource = eyeInt, indication = null) { passwordVisible = !passwordVisible }
            ) {
                Icon(
                    imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = "切换密码显隐",
                    tint = if (eyeFocused) LibraryColors.OnLight else LibraryColors.TextSecondary,
                    modifier = Modifier.size(metrics.iconSm)
                )
            }
        }

        // 错误或说明文字
        val displayError = formError.ifBlank { externalError }
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = displayError.ifBlank {
                    if (isEmby) "仅换取并经 Keystore 加密保存 Token，绝不保存密码 · 无密码的用户留空即可"
                    else "按 OK 唤起系统键盘 · 口令仅加密保存于本机"
                },
                style = metrics.auxStyle.copy(
                    color = if (displayError.isNotBlank()) LibraryColors.Danger else LibraryColors.TextTertiary
                ),
                maxLines = if (isEmby) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (onDelete != null) {
                PillButton(
                    text = "删除",
                    onClick = onDelete,
                    primary = false
                )
            }
        }
    }
}

@Composable
private fun CompactFormField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    focusRequester: FocusRequester,
    onOpenIme: () -> Unit,
    onLeft: () -> Boolean,
    onRight: (() -> Boolean)? = null,
    onUp: () -> Boolean,
    onDown: () -> Boolean,
    modifier: Modifier = Modifier.fillMaxWidth(),
    keyboardType: KeyboardType = KeyboardType.Text,
    isPassword: Boolean = false,
    passwordVisible: Boolean = false,
    labelWidthOverride: Boolean = false
) {
    val metrics = LibraryTheme.metrics
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = remember(metrics.skeletonRadius) { RoundedCornerShape(metrics.skeletonRadius) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(metrics.addSourceFieldHeight)
            .clip(shape)
            .background(if (focused) LibraryColors.FocusBrightenOverlay else LibraryColors.Surface, shape)
            .border(
                width = if (focused) metrics.dashedStrokeWidth else metrics.hairlineWidth,
                color = if (focused) LibraryColors.AccentLight else LibraryColors.Hairline,
                shape = shape
            )
            .padding(horizontal = metrics.itemGapMd)
    ) {
        Text(
            text = label,
            style = metrics.auxStyle.copy(
                color = if (focused) LibraryColors.TextPrimary else LibraryColors.TextSecondary,
                fontWeight = FontWeight.Medium
            ),
            maxLines = 1,
            modifier = if (labelWidthOverride) Modifier.padding(end = metrics.itemGapSm)
            else Modifier.width(metrics.addSourceLabelWidth)
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = metrics.bodyStyle,
                cursorBrush = SolidColor(LibraryColors.AccentLight),
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                visualTransformation = if (isPassword && !passwordVisible) PasswordVisualTransformation() else VisualTransformation.None,
                decorationBox = { inner ->
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = metrics.auxStyle.copy(color = LibraryColors.TextTertiary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    inner()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.key) {
                            Key.DirectionLeft -> onLeft()
                            Key.DirectionRight -> onRight?.invoke() ?: false
                            Key.DirectionUp -> onUp()
                            Key.DirectionDown -> onDown()
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                onOpenIme()
                                false
                            }
                            else -> false
                        }
                    }
                    .focusable(interactionSource = interaction)
            )
        }
    }
}

/* ============================================================
 * Preview（1200×680dp 基准双栏添加来源弹窗假数据预览）
 * ============================================================ */
@Preview(widthDp = 960, heightDp = 540, showBackground = true, backgroundColor = 0xFF0A0A0C)
@Composable
private fun RlAddSourceDialogPreview() {
    LibraryTheme {
        val metrics = LibraryTheme.metrics
        val modalShape = RoundedCornerShape(metrics.menuRadius)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(LibraryColors.BgGradient)
        ) {
            Row(
                modifier = Modifier
                    .size(metrics.addSourceWidth, metrics.addSourceHeight)
                    .clip(modalShape)
                    .background(LibraryColors.SurfaceElevated, modalShape)
                    .border(metrics.hairlineWidth, LibraryColors.Hairline, modalShape)
            ) {
                Column(
                    modifier = Modifier
                        .width(metrics.addSourceLeftWidth)
                        .fillMaxHeight()
                        .background(LibraryColors.Surface)
                        .padding(metrics.addSourcePanePadding)
                ) {
                    Text(text = "添加来源", style = metrics.sectionTitleStyle)
                    Spacer(Modifier.height(metrics.sectionHeaderGap))
                    Column(verticalArrangement = Arrangement.spacedBy(metrics.itemGapSm)) {
                        addSourceOptions.forEach { opt ->
                            AddSourceLeftRow(
                                option = opt,
                                selected = opt.type == "quark",
                                focusRequester = remember { FocusRequester() },
                                onFocused = {},
                                onConfirmOrRight = { true },
                                onUp = { true },
                                onDown = { true }
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(metrics.hairlineWidth)
                        .background(LibraryColors.Hairline)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(metrics.addSourcePanePadding)
                ) {
                    AddSourceQrPaneContent(
                        appTitle = "夸克 App",
                        qrUrl = "https://pan.quark.cn/",
                        loading = false,
                        expired = false,
                        statusText = "等待手机扫码确认",
                        countdownText = "二维码 4:52 后刷新",
                        entryRequester = remember { FocusRequester() },
                        refreshBtnReq = remember { FocusRequester() },
                        onBackToLeft = {},
                        onSwitchOther = {},
                        onRefresh = {}
                    )
                }
            }
        }
    }
}
