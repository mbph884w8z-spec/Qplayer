package com.quarkbox.app.player

import com.quarkbox.app.data.SubtitleCue
import org.json.JSONObject
import kotlin.math.abs

/**
 * 四级单字幕仲裁与在线字幕时间轴校验引擎。
 *
 * 设计思路借鉴上游 QuarkBox（https://github.com/hongyanmo/QuarkBox，MIT License，
 * 完整声明见仓库根目录 THIRD_PARTY_NOTICES/QuarkBox-UPSTREAM-LICENSE），
 * 在本仓独立实现纯 Kotlin 仲裁状态机与时长偏差校验。
 *
 * 仲裁规则：
 * 1. 手动选择优先并按影片文件持久记住（内封 / 外挂 / 在线 / 无字幕）。
 * 2. 无手动选择时按四级严格优先级自动择优（单字幕互斥，不叠加）：
 *    内封字幕 (EMBEDDED) > 外挂同名字幕 (EXTERNAL) > 在线下载字幕/射手网 (ONLINE) > 无字幕 (NONE)。
 * 3. 本引擎只决策「激活哪一条字幕」，绝不触碰双语行序、字号或颜色偏好。
 * 4. 不做硬字幕检测（SurfaceView 抓帧不可靠）。
 */
enum class SubtitleTier(val priority: Int, val label: String) {
    EMBEDDED(1, "内封字幕"),
    EXTERNAL(2, "外挂字幕"),
    ONLINE(3, "在线字幕"),
    NONE(4, "无字幕");

    companion object {
        fun fromName(raw: String?): SubtitleTier = when (raw?.trim()?.uppercase()) {
            "EMBEDDED" -> EMBEDDED
            "EXTERNAL" -> EXTERNAL
            "ONLINE" -> ONLINE
            "NONE", "OFF" -> NONE
            else -> NONE
        }
    }
}

/**
 * 用户手动切换并持久化的单文件字幕选择。
 */
data class SavedSubtitleSelection(
    val tier: SubtitleTier,
    val trackId: String,
    val label: String = "",
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("tier", tier.name)
        put("trackId", trackId)
        put("label", label)
        put("updatedAt", updatedAt)
    }

    companion object {
        fun fromJson(o: JSONObject?): SavedSubtitleSelection? {
            if (o == null) return null
            val tierRaw = o.optString("tier", "").trim()
            if (tierRaw.isEmpty()) return null
            val trackId = o.optString("trackId", "").trim()
            val tier = SubtitleTier.fromName(tierRaw)
            if (tier != SubtitleTier.NONE && trackId.isEmpty()) return null
            return SavedSubtitleSelection(
                tier = tier,
                trackId = if (tier == SubtitleTier.NONE) "off" else trackId,
                label = o.optString("label", "").trim(),
                updatedAt = o.optLong("updatedAt", 0L)
            )
        }
    }
}

data class EmbeddedSubCandidate(
    val id: String,
    val label: String,
    val isPlayerSelected: Boolean = false
)

data class ExternalSubCandidate(
    val id: String,
    val name: String,
    val isDefault: Boolean = false
)

data class OnlineSubCandidate(
    val id: String,
    val name: String,
    val langDesc: String = "",
    val downloads: Int = 0
)

data class SubtitleArbitrationInput(
    val embedded: List<EmbeddedSubCandidate> = emptyList(),
    val external: List<ExternalSubCandidate> = emptyList(),
    val online: List<OnlineSubCandidate> = emptyList(),
    val videoFileName: String? = null,
    val videoEpisode: Int? = null,
    val savedSelection: SavedSubtitleSelection? = null,
    val embeddedTracksReady: Boolean = true,
    val onlineSearchCompleted: Boolean = true,
    val hasOnlineToken: Boolean = false
)

data class SubtitleArbitrationDecision(
    val tier: SubtitleTier,
    val selectedId: String,
    val isManualOverride: Boolean = false,
    val shouldTriggerOnlineSearch: Boolean = false,
    val waitForEmbeddedTracks: Boolean = false,
    val reason: String = ""
)

object SubtitleArbitrator {

    private val zhPattern = Regex(
        """(zh|chi|chs|cht|zho|cmn|中文|简|繁|国语|中英|双语)""",
        RegexOption.IGNORE_CASE
    )
    private val langSuffixPattern = Regex(
        """[._\-\s]+(?:zh|zh[-_]?cn|zh[-_]?tw|zh[-_]?hk|zh[-_]?hans|zh[-_]?hant|chi|chs|cht|sc|tc|cn|en|eng|jp|ja|jpn|ko|kor|bilingual|dual|简体|繁体|中英|双语|简英|繁英)$""",
        RegexOption.IGNORE_CASE
    )

    fun selectionStorageKey(mediaItemId: String?, fid: String): String {
        val itemPart = mediaItemId?.trim().orEmpty()
        val fidPart = fid.trim()
        return if (itemPart.isNotEmpty()) "$itemPart|$fidPart" else fidPart
    }

    fun isChineseLabel(text: String): Boolean = zhPattern.containsMatchIn(text)

    /** 剥离扩展名与常见语言后缀，提取用于同名比对的文件主名。 */
    internal fun normalizeStem(fileName: String): String {
        val base = fileName.substringAfterLast('/').substringAfterLast('\\')
            .substringBeforeLast('.')
            .trim()
            .lowercase()
        var stem = base
        repeat(2) {
            val stripped = langSuffixPattern.replace(stem, "").trim()
            if (stripped.isNotEmpty() && stripped != stem) stem = stripped
        }
        return stem
    }

    fun pickBestEmbedded(embedded: List<EmbeddedSubCandidate>): EmbeddedSubCandidate? {
        if (embedded.isEmpty()) return null
        embedded.firstOrNull { isChineseLabel(it.label) }?.let { return it }
        embedded.firstOrNull { it.isPlayerSelected }?.let { return it }
        return embedded.first()
    }

    fun pickBestExternal(
        external: List<ExternalSubCandidate>,
        videoFileName: String?,
        videoEpisode: Int?
    ): ExternalSubCandidate? {
        if (external.isEmpty()) return null
        val videoStem = videoFileName?.takeIf { it.isNotBlank() }?.let(::normalizeStem).orEmpty()
        if (videoStem.isNotEmpty()) {
            // 1. 精确同名（含剥离 .chs/.zh/.en 等语言后缀后的同名）
            val exactSameName = external.filter { normalizeStem(it.name) == videoStem }
            if (exactSameName.isNotEmpty()) {
                return exactSameName.firstOrNull { isChineseLabel(it.name) } ?: exactSameName.first()
            }
        }
        // 2. 剧集集号匹配
        if (videoEpisode != null) {
            val epToken = Regex("""(?:[Ee][Pp]?0?$videoEpisode\b|第\s*0?$videoEpisode\s*[集话話])""")
            val epMatches = external.filter { epToken.containsMatchIn(it.name) }
            if (epMatches.isNotEmpty()) {
                return epMatches.firstOrNull { isChineseLabel(it.name) } ?: epMatches.first()
            }
        }
        // 3. 前缀同名匹配
        if (videoStem.length >= 6) {
            val prefix = videoStem.take(18)
            val prefixMatches = external.filter { normalizeStem(it.name).startsWith(prefix) }
            if (prefixMatches.isNotEmpty()) {
                return prefixMatches.firstOrNull { isChineseLabel(it.name) } ?: prefixMatches.first()
            }
        }
        // 4. 中文外挂优先，其次默认/首条
        return external.firstOrNull { isChineseLabel(it.name) }
            ?: external.firstOrNull { it.isDefault }
            ?: external.first()
    }

    fun pickBestOnline(
        online: List<OnlineSubCandidate>,
        excludeIds: Set<String> = emptySet()
    ): OnlineSubCandidate? {
        val available = online.filter { it.id !in excludeIds }
        if (available.isEmpty()) return null
        return available.sortedWith(
            compareBy<OnlineSubCandidate> { onlineLangRank(it) }
                .thenByDescending { it.downloads }
        ).first()
    }

    private fun onlineLangRank(c: OnlineSubCandidate): Int {
        val s = (c.name + " " + c.langDesc).lowercase()
        val simplified = listOf("简体", "简中", "chs", "gb2312", "gbk", "简英", "中英")
        val dual = listOf("双语", "简繁", "chs&cht", "繁简", "中繁", "english&chinese", "中英双")
        val traditional = listOf("繁体", "繁中", "cht", "big5", "正體", "繁體")
        return when {
            simplified.any { s.contains(it) } -> 0
            dual.any { s.contains(it) } -> 1
            traditional.any { s.contains(it) } -> 2
            else -> 3
        }
    }

    /**
     * 一键换下一个在线候选：优先选未尝试过的候选；若全部试过且候选数 > 1，则按列表顺序循环到下一条。
     */
    fun nextOnlineCandidate(
        online: List<OnlineSubCandidate>,
        currentId: String,
        triedIds: Set<String> = emptySet()
    ): OnlineSubCandidate? {
        if (online.isEmpty()) return null
        val normalizedCurrent = currentId.removePrefix("assrt:")
        val untried = online.firstOrNull { it.id != normalizedCurrent && it.id !in triedIds }
        if (untried != null) return untried
        if (online.size <= 1) return null
        val curIdx = online.indexOfFirst { it.id == normalizedCurrent }
        val nextIdx = if (curIdx >= 0) (curIdx + 1) % online.size else 0
        return online[nextIdx].takeIf { it.id != normalizedCurrent }
    }

    /**
     * 四级单字幕仲裁主入口：
     * 手动记忆 > 内封字幕 (Tier 1) > 外挂同名字幕 (Tier 2) > 在线下载字幕 (Tier 3) > 无字幕 (Tier 4)
     */
    fun arbitrate(input: SubtitleArbitrationInput): SubtitleArbitrationDecision {
        // 0. 手动选择记忆优先
        val saved = input.savedSelection
        if (saved != null) {
            when (saved.tier) {
                SubtitleTier.NONE -> return SubtitleArbitrationDecision(
                    tier = SubtitleTier.NONE,
                    selectedId = "off",
                    isManualOverride = true,
                    reason = "记住手动选择：关闭字幕"
                )
                SubtitleTier.EMBEDDED -> {
                    val matched = input.embedded.firstOrNull { it.id == saved.trackId }
                        ?: saved.label.takeIf { it.isNotBlank() }?.let { lbl ->
                            input.embedded.firstOrNull { it.label == lbl }
                        }
                    if (matched != null) {
                        return SubtitleArbitrationDecision(
                            tier = SubtitleTier.EMBEDDED,
                            selectedId = matched.id,
                            isManualOverride = true,
                            reason = "记住手动选择：内封字幕(${matched.label})"
                        )
                    }
                    if (!input.embeddedTracksReady) {
                        return SubtitleArbitrationDecision(
                            tier = SubtitleTier.NONE,
                            selectedId = "auto",
                            isManualOverride = true,
                            waitForEmbeddedTracks = true,
                            reason = "等待内封字幕轨就绪以恢复手动选择"
                        )
                    }
                }
                SubtitleTier.EXTERNAL -> {
                    val matched = input.external.firstOrNull { it.id == saved.trackId }
                        ?: saved.label.takeIf { it.isNotBlank() }?.let { lbl ->
                            input.external.firstOrNull { it.name == lbl }
                        }
                    if (matched != null) {
                        return SubtitleArbitrationDecision(
                            tier = SubtitleTier.EXTERNAL,
                            selectedId = matched.id,
                            isManualOverride = true,
                            reason = "记住手动选择：外挂字幕(${matched.name})"
                        )
                    }
                }
                SubtitleTier.ONLINE -> {
                    val rawId = saved.trackId.removePrefix("assrt:")
                    val matched = input.online.firstOrNull { it.id == rawId || "assrt:${it.id}" == saved.trackId }
                    if (matched != null) {
                        return SubtitleArbitrationDecision(
                            tier = SubtitleTier.ONLINE,
                            selectedId = "assrt:${matched.id}",
                            isManualOverride = true,
                            reason = "记住手动选择：在线字幕(${matched.name})"
                        )
                    }
                    if (input.hasOnlineToken && !input.onlineSearchCompleted) {
                        return SubtitleArbitrationDecision(
                            tier = SubtitleTier.ONLINE,
                            selectedId = saved.trackId,
                            isManualOverride = true,
                            shouldTriggerOnlineSearch = true,
                            reason = "恢复手动在线字幕选择：先拉取射手网候选"
                        )
                    }
                }
            }
        }

        // Tier 1: 内封字幕
        if (input.embedded.isNotEmpty()) {
            val best = pickBestEmbedded(input.embedded)!!
            return SubtitleArbitrationDecision(
                tier = SubtitleTier.EMBEDDED,
                selectedId = best.id,
                reason = "一级仲裁：内封字幕(${best.label})"
            )
        }
        if (!input.embeddedTracksReady) {
            return SubtitleArbitrationDecision(
                tier = SubtitleTier.NONE,
                selectedId = "auto",
                waitForEmbeddedTracks = true,
                reason = "等待内封轨探测完成"
            )
        }

        // Tier 2: 外挂同名字幕
        if (input.external.isNotEmpty()) {
            val best = pickBestExternal(input.external, input.videoFileName, input.videoEpisode)!!
            return SubtitleArbitrationDecision(
                tier = SubtitleTier.EXTERNAL,
                selectedId = best.id,
                reason = "二级仲裁：外挂字幕(${best.name})"
            )
        }

        // Tier 3: 在线下载字幕（射手网）
        if (input.online.isNotEmpty()) {
            val best = pickBestOnline(input.online)!!
            return SubtitleArbitrationDecision(
                tier = SubtitleTier.ONLINE,
                selectedId = "assrt:${best.id}",
                reason = "三级仲裁：在线字幕(${best.name})"
            )
        }
        if (input.hasOnlineToken && !input.onlineSearchCompleted) {
            return SubtitleArbitrationDecision(
                tier = SubtitleTier.NONE,
                selectedId = "auto",
                shouldTriggerOnlineSearch = true,
                reason = "无内封/外挂字幕，触发射手网在线匹配"
            )
        }

        // Tier 4: 无字幕
        return SubtitleArbitrationDecision(
            tier = SubtitleTier.NONE,
            selectedId = "off",
            reason = "四级仲裁：无可用字幕"
        )
    }
}

enum class TimelineValidationStatus {
    OK,
    MISMATCH,
    UNKNOWN
}

data class TimelineValidationResult(
    val status: TimelineValidationStatus,
    val subtitleDurationMs: Long,
    val videoDurationMs: Long,
    val diffMs: Long,
    val diffRatio: Double,
    val warningMessage: String
) {
    val isMismatch: Boolean get() = status == TimelineValidationStatus.MISMATCH
}

/**
 * 在线字幕时间轴总时长偏差校验：
 * - 允许正常片尾无字幕留白（视频长于字幕 <=15% 或 <=90s）；
 * - 字幕总时长明显超出视频时长（>5% 且 >60s），或显著短于视频时长（>15% 且 >90s）时判定偏差过大，
 *   提示「字幕可能对不上轴」并允许用户一键切换下一个候选。
 * - 短片（<10 分钟）使用独立比例与秒级阈值，避免误报或漏报。
 */
object SubtitleTimelineValidator {

    const val WARNING_TITLE = "字幕可能对不上轴"

    private const val SHORT_VIDEO_BOUNDARY_MS = 600_000L // 10 min

    private const val STANDARD_OVERFLOW_RATIO = 0.05
    private const val STANDARD_OVERFLOW_MIN_MS = 60_000L
    private const val STANDARD_UNDERFLOW_RATIO = 0.15
    private const val STANDARD_UNDERFLOW_MIN_MS = 90_000L

    private const val SHORT_OVERFLOW_RATIO = 0.10
    private const val SHORT_OVERFLOW_MIN_MS = 15_000L
    private const val SHORT_UNDERFLOW_RATIO = 0.25
    private const val SHORT_UNDERFLOW_MIN_MS = 30_000L

    fun validate(cues: List<SubtitleCue>, videoDurationMs: Long): TimelineValidationResult {
        if (cues.isEmpty() || videoDurationMs <= 0L) {
            return TimelineValidationResult(
                status = TimelineValidationStatus.UNKNOWN,
                subtitleDurationMs = 0L,
                videoDurationMs = videoDurationMs.coerceAtLeast(0L),
                diffMs = 0L,
                diffRatio = 0.0,
                warningMessage = ""
            )
        }
        val maxEndMs = cues.maxOfOrNull { it.endMs } ?: 0L
        return validateDurations(maxEndMs, videoDurationMs)
    }

    fun validateDurations(subtitleMaxEndMs: Long, videoDurationMs: Long): TimelineValidationResult {
        if (subtitleMaxEndMs <= 0L || videoDurationMs <= 0L) {
            return TimelineValidationResult(
                status = TimelineValidationStatus.UNKNOWN,
                subtitleDurationMs = subtitleMaxEndMs.coerceAtLeast(0L),
                videoDurationMs = videoDurationMs.coerceAtLeast(0L),
                diffMs = 0L,
                diffRatio = 0.0,
                warningMessage = ""
            )
        }
        val signedDiff = subtitleMaxEndMs - videoDurationMs
        val absDiff = abs(signedDiff)
        val ratio = absDiff.toDouble() / videoDurationMs.toDouble()
        val isShort = videoDurationMs < SHORT_VIDEO_BOUNDARY_MS

        val mismatch = if (signedDiff > 0L) {
            if (isShort) ratio > SHORT_OVERFLOW_RATIO && absDiff > SHORT_OVERFLOW_MIN_MS
            else ratio > STANDARD_OVERFLOW_RATIO && absDiff > STANDARD_OVERFLOW_MIN_MS
        } else {
            if (isShort) ratio > SHORT_UNDERFLOW_RATIO && absDiff > SHORT_UNDERFLOW_MIN_MS
            else ratio > STANDARD_UNDERFLOW_RATIO && absDiff > STANDARD_UNDERFLOW_MIN_MS
        }

        val warning = if (mismatch) {
            "$WARNING_TITLE（字幕 ${formatCompactHms(subtitleMaxEndMs)} / 视频 ${formatCompactHms(videoDurationMs)}）"
        } else {
            ""
        }

        return TimelineValidationResult(
            status = if (mismatch) TimelineValidationStatus.MISMATCH else TimelineValidationStatus.OK,
            subtitleDurationMs = subtitleMaxEndMs,
            videoDurationMs = videoDurationMs,
            diffMs = absDiff,
            diffRatio = ratio,
            warningMessage = warning
        )
    }

    fun formatCompactHms(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) String.format("%d:%02d:%02d", h, m, s)
        else String.format("%02d:%02d", m, s)
    }
}
