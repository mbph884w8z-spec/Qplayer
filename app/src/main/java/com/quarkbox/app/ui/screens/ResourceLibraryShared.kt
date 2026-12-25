package com.quarkbox.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quarkbox.app.data.ScanRoot
import com.quarkbox.app.ui.theme.ObsidianColors
import java.util.Locale

/* ============================================================
 * H26 资源库改版第一期：共享语义色 / 小工具 / 焦点约定
 *
 * 视觉口径（定版）：
 *  - 深色哑光，层级靠明度差与细边框，颜色主要留给海报；
 *  - 蓝 = 选中 / 勾选 / 导航选中；绿 = 已同步 / 在线；橙 = 同步中 / 未识别；
 *  - 焦点 = 纯白填充 + 深色文字（圆形同步键 = 纯白 + 放大 + 光晕）；
 *    三者与焦点永不共用表现。
 * ============================================================ */

object RlColors {
    val Blue = Color(0xFF3B82F6)
    val BlueSoft = Color(0x243B82F6)
    val Green = Color(0xFF34D399)
    val Orange = Color(0xFFF59E0B)
    val OrangeText = Color(0xFF2A1A03)
    val Card = Color(0xFF16181C)
    val CardSelected = Color(0xFF23272F)
    val RowHover = Color(0xFF1D2026)
    val Divider = Color(0xFF23262C)
    val TextDim = Color(0xFF9AA3B2)
    val TextFaint = Color(0xFF6C7586)
    val Pending = Color(0xFF8B93A1)
}

/** 分类 key ↔ 中文标签（仅三类：电影 / 剧集 / 动漫） */
object RlCat {
    const val MOVIE = "movie"
    const val TV = "tv"
    const val ANIME = "anime"
    val all = listOf(MOVIE, TV, ANIME)
    fun label(key: String): String = when (key) {
        MOVIE -> "电影"
        TV -> "剧集"
        ANIME -> "动漫"
        else -> "电影"
    }
    fun keyOf(label: String): String = when (label) {
        "电影" -> MOVIE
        "剧集" -> TV
        "动漫" -> ANIME
        else -> MOVIE
    }
    /** 切换：电影 → 剧集 → 动漫 → 电影 */
    fun next(key: String): String = when (key) {
        MOVIE -> TV
        TV -> ANIME
        else -> MOVIE
    }
    /** 把媒体库条目的 effectiveCategory 映射到三类（纪录片/综艺归入剧集；未知归入电影） */
    fun fromEffective(effective: String): String = when (effective) {
        "movie" -> MOVIE
        "tv", "variety", "documentary" -> TV
        "anime" -> ANIME
        else -> MOVIE
    }
}

/** 来源 key（左栏 / 选文件夹页通用） */
object RlSourceKey {
    const val ALL = "all"
    const val QUARK = "quark"
    const val NET115 = "115"
    const val SMB = "smb"
    const val WEBDAV = "webdav"
    const val FTP = "ftp"
    const val EMBY = "emby"
}

/** 提供方中文名 */
fun rlProviderLabel(provider: String): String = when (provider.lowercase()) {
    "115" -> "115 网盘"
    "smb" -> "NAS 共享（SMB）"
    "webdav" -> "WebDAV"
    "ftp" -> "FTP"
    "emby" -> "Emby"
    else -> "夸克网盘"
}

/** 来源记录标题：有名称用名称，否则用占位 */
fun rlSourceDisplayName(record: com.quarkbox.app.data.SourceRecord): String =
    record.name.ifBlank { rlProviderLabel(record.type) }

/** 剩余容量格式化（真实数据才显示；拿不到返回 null 由调用方省略） */
fun rlFormatRemaining(total: Long, use: Long): String? {
    if (total <= 0L) return null
    val rem = (total - use).coerceAtLeast(0L)
    return "剩余 " + formatBytesRl(rem)
}

/** 通用网盘容量信息（返回：已用占比 0..1、剩余字节、"已用 / 总量" 真实文案） */
internal data class RlCapacityInfo(
    val usedFraction: Float,
    val remainingBytes: Long,
    val usageText: String
)

internal fun rlMemberCapacity(member: com.quarkbox.app.data.QuarkMember?): RlCapacityInfo? {
    if (member == null || member.totalCapacity <= 0L) return null
    val total = member.totalCapacity
    val used = member.useCapacity.coerceIn(0L, total)
    val remaining = (total - used).coerceAtLeast(0L)
    val frac = (used.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    return RlCapacityInfo(
        usedFraction = frac,
        remainingBytes = remaining,
        usageText = "${formatBytesRl(used)} / ${formatBytesRl(total)}"
    )
}

/** 相对同步时间文案（仅真实 lastScanAt，0L 显示「尚未同步」） */
internal fun rlFormatRelativeSyncTime(
    lastScanAt: Long,
    nowMs: Long = System.currentTimeMillis()
): String {
    if (lastScanAt <= 0L) return "尚未同步"
    val diffSec = ((nowMs - lastScanAt) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "上次同步 刚刚"
        diffSec < 3600L -> "上次同步 ${diffSec / 60L} 分钟前"
        diffSec < 86_400L -> "上次同步 ${diffSec / 3600L} 小时前"
        else -> "上次同步 ${diffSec / 86_400L} 天前"
    }
}

fun formatBytesRl(bytes: Long): String {
    if (bytes <= 0L) return "0 GB"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    val tb = gb / 1024.0
    return when {
        tb >= 1.0 -> String.format(Locale.US, "%.2f TB", tb)
        gb >= 1.0 -> String.format(Locale.US, "%.1f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.0f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", kb)
    }
}

/** 取路径的最后一段（真实文件夹名） */
fun rlRootDirName(root: ScanRoot): String {
    val trimmed = root.path.trimEnd('/')
    val last = trimmed.substringAfterLast('/').trim()
    return last.ifBlank { root.name.ifBlank { "全部文件" } }
}

/**
 * H26 焦点键约定：所有 TV 可聚焦行只处理 KeyDown（避免 KeyUp 幻点击）。
 * `onCenter` 返回 true 表示已消费 OK。
 */
fun Modifier.rlFocusableKey(
    interaction: MutableInteractionSource,
    onCenter: () -> Boolean = { false },
    onLeft: (() -> Boolean)? = null,
    onRight: (() -> Boolean)? = null,
    onUp: (() -> Boolean)? = null,
    onDown: (() -> Boolean)? = null,
    onLongCenter: (() -> Boolean)? = null
): Modifier = this
    .focusable(interactionSource = interaction)
    .onKeyEvent { ev ->
        if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
        when (ev.key) {
            Key.DirectionCenter -> onCenter()
            Key.DirectionLeft -> onLeft?.invoke() ?: false
            Key.DirectionRight -> onRight?.invoke() ?: false
            Key.DirectionUp -> onUp?.invoke() ?: false
            Key.DirectionDown -> onDown?.invoke() ?: false
            else -> false
        }
    }

/** 左栏来源行的图标块（圆角方块 + 图标着色；聚焦时反转为深色图标） */
@Composable
internal fun RlIconBlock(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    focused: Boolean,
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(size)
            .height(size)
            .clip(RoundedCornerShape((size.value * 0.28f).dp))
            .background(if (focused) ObsidianColors.OnAccent.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.06f))
    ) {
        androidx.compose.material3.Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (focused) ObsidianColors.OnAccent else tint,
            modifier = Modifier.width(size * 0.56f).height(size * 0.56f)
        )
    }
}

/** 状态圆点（绿 = 已同步/在线；橙 = 同步中/未识别；灰 = 待接入/未登录；聚焦纯白底上转深色） */
@Composable
internal fun RlStatusDot(color: Color, focused: Boolean) {
    Box(
        modifier = Modifier
            .width(6.dp)
            .height(6.dp)
            .clip(RoundedCornerShape(50))
            .background(if (focused) ObsidianColors.OnAccent.copy(alpha = 0.72f) else color)
    )
}

/** 哑光卡片底 + 1dp 细边（未聚焦态） */
@Composable
fun RlCardBox(
    modifier: Modifier = Modifier,
    fill: Color = RlColors.Card,
    borderColor: Color = Color.White.copy(alpha = 0.06f),
    radius: Int = 14,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(radius.dp))
            .background(fill)
            .border(1.dp, borderColor, RoundedCornerShape(radius.dp)),
        contentAlignment = Alignment.CenterStart
    ) { content() }
}

/**
 * 可聚焦胶囊按钮：
 *  - primary（主按钮，如「保存」「保存并同步」）= 白色实心 + 深色字；聚焦时再加白色光晕 + 2dp 亮边，一眼可辨；
 *  - 非 primary（次级按钮）= 未聚焦透明描边 / 聚焦纯白底 + 深色字。
 */
@Composable
fun RlPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    onFocused: () -> Unit = {},
    onLeft: (() -> Boolean)? = null,
    onRight: (() -> Boolean)? = null,
    onUp: (() -> Boolean)? = null,
    onDown: (() -> Boolean)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    if (enabled) {
        androidx.compose.runtime.LaunchedEffect(focused) { if (focused) onFocused() }
    }
    val shape = RoundedCornerShape(50)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .then(
                if (enabled && focused) {
                    Modifier
                        .drawBehind {
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.26f),
                                topLeft = androidx.compose.ui.geometry.Offset(-5.dp.toPx(), -5.dp.toPx()),
                                size = androidx.compose.ui.geometry.Size(size.width + 10.dp.toPx(), size.height + 10.dp.toPx()),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f + 5.dp.toPx())
                            )
                        }
                        .shadow(
                            14.dp,
                            shape,
                            ambientColor = Color.White.copy(alpha = 0.55f),
                            spotColor = Color.White.copy(alpha = 0.65f)
                        )
                } else Modifier
            )
            .clip(shape)
            .background(
                when {
                    !enabled -> Color(0xFF1B1D22)
                    focused -> Color.White
                    primary -> Color.White
                    else -> Color.Transparent
                }
            )
            .border(
                when {
                    !enabled -> 1.dp
                    focused -> 2.dp
                    else -> 1.dp
                },
                when {
                    !enabled -> Color(0xFF23262C)
                    focused -> Color.White
                    primary -> Color.White
                    else -> Color.White.copy(alpha = 0.22f)
                },
                shape
            )
            .then(
                if (enabled) {
                    Modifier.rlFocusableKey(
                        interaction,
                        onCenter = { onClick(); true },
                        onLeft = onLeft,
                        onRight = onRight,
                        onUp = onUp,
                        onDown = onDown
                    )
                } else Modifier
            )
            .padding(horizontal = 18.dp, vertical = 9.dp)
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = when {
                !enabled -> RlColors.TextFaint
                focused -> ObsidianColors.OnAccent
                primary -> ObsidianColors.OnAccent
                else -> Color.White
            },
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            maxLines = 1
        )
    }
}

/** 圆形图标按钮（返回 / 关闭 / 进入子文件夹等）：未聚焦 = 淡白圆底；聚焦 = 纯白底 + 深色图标 */
@Composable
internal fun RlCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 36.dp,
    iconSize: androidx.compose.ui.unit.Dp = 16.dp,
    onFocused: () -> Unit = {},
    onLeft: (() -> Boolean)? = null,
    onRight: (() -> Boolean)? = null,
    onUp: (() -> Boolean)? = null,
    onDown: (() -> Boolean)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    androidx.compose.runtime.LaunchedEffect(focused) { if (focused) onFocused() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(size)
            .height(size)
            .clip(RoundedCornerShape(50))
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.07f))
            .border(1.dp, if (focused) Color.White else Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
            .rlFocusableKey(
                interaction,
                onCenter = { onClick(); true },
                onLeft = onLeft,
                onRight = onRight,
                onUp = onUp,
                onDown = onDown
            )
    ) {
        androidx.compose.material3.Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (focused) ObsidianColors.OnAccent else Color(0xFFD5DAE3),
            modifier = Modifier.width(iconSize).height(iconSize)
        )
    }
}

/**
 * 开关行（纯视觉 + 焦点）：聚焦 = 纯白底深色字，轨道变深；
 * OK 直接切换且不丢焦点（回调由上层改状态）。
 */
@Composable
fun RlSwitch(
    checked: Boolean,
    title: String,
    subtitle: String? = null,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    focusable: Boolean = true,
    onFocused: () -> Unit = {},
    onUp: (() -> Boolean)? = null,
    onDown: (() -> Boolean)? = null,
    onRight: (() -> Boolean)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    if (focusable) {
        androidx.compose.runtime.LaunchedEffect(focused) { if (focused) onFocused() }
    }
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(shape)
            .background(if (focused && focusable) Color.White else Color(0xFF15171B))
            .border(1.dp, if (focused && focusable) Color.White else Color.White.copy(alpha = 0.05f), shape)
            .then(
                if (focusable) {
                    Modifier.rlFocusableKey(
                        interaction,
                        onCenter = { onToggle(); true },
                        onUp = onUp,
                        onDown = onDown,
                        onRight = onRight
                    )
                } else Modifier
            )
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (focused) ObsidianColors.OnAccent else ObsidianColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                maxLines = 1
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = if (focused) ObsidianColors.OnAccent.copy(alpha = 0.66f) else RlColors.TextFaint,
                    fontSize = 10.5.sp,
                    maxLines = 1
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        // 轨道：开 = 蓝（未聚焦）/ 深色（聚焦）；关 = 灰
        Box(
            modifier = Modifier
                .width(34.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(50))
                .background(
                    when {
                        focused -> ObsidianColors.OnAccent.copy(alpha = 0.85f)
                        checked -> RlColors.Blue
                        else -> Color(0xFF3A3F49)
                    }
                )
                .padding(horizontal = 2.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .width(14.dp)
                    .height(14.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        when {
                            focused -> Color.White
                            checked -> Color.White
                            else -> Color(0xFF9AA3B2)
                        }
                    )
            )
        }
    }
}
