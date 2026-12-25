package com.quarkbox.app.data

import org.json.JSONObject
import kotlin.math.abs

/**
 * 自动刮削片长校验结果（纯 Kotlin，便于 JVM 单元测试）。
 */
enum class RuntimeValidationOutcome {
    /** 手动识别跳过片长拦截 */
    ALLOWED_MANUAL,
    /** 文件实际时长未知：不拦截、照常绑，由调用方记录日志 */
    ALLOWED_FILE_DURATION_UNKNOWN,
    /** 候选条目缺少片长：不拦截、照常绑 */
    ALLOWED_CANDIDATE_DURATION_UNKNOWN,
    /** 片长相符或在容差范围内，允许自动绑定 */
    ALLOWED_MATCHED,
    /** 文件时长与候选片长相差超过 25% 且绝对差超过 15 分钟，拒绝自动绑定 */
    REJECTED_MISMATCH
}

data class RuntimeValidationResult(
    val allowed: Boolean,
    val outcome: RuntimeValidationOutcome,
    val actualMinutes: Double?,
    val candidateMinutes: Int?,
    val absDiffMinutes: Double?,
    val relativeDiff: Double?,
    val summary: String
)

/**
 * 自动刮削片长防错绑校验器：
 * - 文件实际时长与候选条目片长相差 > 25% 且绝对差 > 15 分钟时，不自动绑定，留待手动识别；
 * - 手动识别不受此限；
 * - 文件时长取不到时不拦截、照常绑，但标记给调用方记录日志。
 */
object ScrapingRuntimeValidator {
    const val MAX_RELATIVE_DIFF = 0.25
    const val MAX_ABS_DIFF_MINUTES = 15.0

    fun evaluate(
        actualDurationMs: Long,
        candidateRuntimeMinutes: Int?,
        isManual: Boolean = false
    ): RuntimeValidationResult {
        if (isManual) {
            val actualMin = if (actualDurationMs > 0L) actualDurationMs / 60_000.0 else null
            return RuntimeValidationResult(
                allowed = true,
                outcome = RuntimeValidationOutcome.ALLOWED_MANUAL,
                actualMinutes = actualMin,
                candidateMinutes = candidateRuntimeMinutes?.takeIf { it > 0 },
                absDiffMinutes = null,
                relativeDiff = null,
                summary = "手动识别跳过片长校验"
            )
        }
        if (actualDurationMs <= 0L) {
            return RuntimeValidationResult(
                allowed = true,
                outcome = RuntimeValidationOutcome.ALLOWED_FILE_DURATION_UNKNOWN,
                actualMinutes = null,
                candidateMinutes = candidateRuntimeMinutes?.takeIf { it > 0 },
                absDiffMinutes = null,
                relativeDiff = null,
                summary = "文件实际时长未知，不拦截、照常绑定"
            )
        }
        val actualMin = actualDurationMs / 60_000.0
        if (candidateRuntimeMinutes == null || candidateRuntimeMinutes <= 0) {
            return RuntimeValidationResult(
                allowed = true,
                outcome = RuntimeValidationOutcome.ALLOWED_CANDIDATE_DURATION_UNKNOWN,
                actualMinutes = actualMin,
                candidateMinutes = null,
                absDiffMinutes = null,
                relativeDiff = null,
                summary = "候选条目片长未知（文件=%.1f分钟），不拦截、照常绑定".format(actualMin)
            )
        }

        val candMin = candidateRuntimeMinutes.toDouble()
        val absDiff = abs(actualMin - candMin)
        val relDiff = absDiff / actualMin
        val mismatched = relDiff > MAX_RELATIVE_DIFF && absDiff > MAX_ABS_DIFF_MINUTES
        return if (mismatched) {
            RuntimeValidationResult(
                allowed = false,
                outcome = RuntimeValidationOutcome.REJECTED_MISMATCH,
                actualMinutes = actualMin,
                candidateMinutes = candidateRuntimeMinutes,
                absDiffMinutes = absDiff,
                relativeDiff = relDiff,
                summary = "片长校验拦截：文件=%.1f分钟 候选=%d分钟 绝对差=%.1f分钟(>15) 相对差=%.1f%%(>25%%)"
                    .format(actualMin, candidateRuntimeMinutes, absDiff, relDiff * 100.0)
            )
        } else {
            RuntimeValidationResult(
                allowed = true,
                outcome = RuntimeValidationOutcome.ALLOWED_MATCHED,
                actualMinutes = actualMin,
                candidateMinutes = candidateRuntimeMinutes,
                absDiffMinutes = absDiff,
                relativeDiff = relDiff,
                summary = "片长校验通过：文件=%.1f分钟 候选=%d分钟 绝对差=%.1f分钟 相对差=%.1f%%"
                    .format(actualMin, candidateRuntimeMinutes, absDiff, relDiff * 100.0)
            )
        }
    }

    /**
     * 从豆瓣 / 猫眼 / WMDB 的 durations 列表解析首个合法片长（分钟）。
     * 支持格式：「87分钟」「46 分钟(澳大利亚)」「1小时27分钟」「1h 27m」「87 min」「87」。
     */
    fun parseCandidateDurationMinutes(durations: List<String>): Int? {
        for (raw in durations) {
            val mins = parseSingleDurationMinutes(raw)
            if (mins != null && mins in 1..600) return mins
        }
        return null
    }

    fun parseSingleDurationMinutes(raw: String): Int? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        // 1小时27分钟 / 1时27分 / 1h 27m / 1h27min
        Regex("""(\d{1,2})\s*(?:小时|时|h|hr|hrs|hours?)\s*(\d{1,2})\s*(?:分钟|分|m|min|mins|minutes?)?""", RegexOption.IGNORE_CASE)
            .find(s)?.let { m ->
                val h = m.groupValues[1].toIntOrNull() ?: return@let
                val min = m.groupValues[2].toIntOrNull() ?: 0
                val total = h * 60 + min
                if (total in 1..600) return total
            }
        // 87分钟 / 87 min / 87m
        Regex("""(\d{1,3})\s*(?:分钟|分|min|mins|minutes?|m\b)""", RegexOption.IGNORE_CASE)
            .find(s)?.let { m ->
                val total = m.groupValues[1].toIntOrNull() ?: return@let
                if (total in 1..600) return total
            }
        // 纯数字（分钟）
        Regex("""^(\d{1,3})$""").matchEntire(s)?.let { m ->
            val total = m.groupValues[1].toIntOrNull() ?: return@let
            if (total in 1..600) return total
        }
        return null
    }

    /**
     * 将网盘接口返回的时长数值规范化为毫秒：
     * - <= 0 或 NaN -> 0L
     * - <= 86400（24 小时内秒数）-> 按秒转毫秒
     * - > 86400 -> 视为毫秒直接保留
     */
    fun parseCloudVideoDurationMs(rawValue: Double): Long {
        if (rawValue.isNaN() || rawValue.isInfinite() || rawValue <= 0.0) return 0L
        return if (rawValue <= 86_400.0) (rawValue * 1000.0).toLong() else rawValue.toLong()
    }

    /** 夸克 /file/sort 条目防御性解析视频时长（有则取，无则返回 0L）。 */
    fun extractQuarkListDurationMs(itemObj: JSONObject): Long {
        val direct = itemObj.optDouble("duration", 0.0)
            .takeIf { !it.isNaN() && it > 0.0 }
            ?: itemObj.optDouble("video_duration", 0.0).takeIf { !it.isNaN() && it > 0.0 }
            ?: itemObj.optJSONObject("video_info")?.optDouble("duration", 0.0)?.takeIf { !it.isNaN() && it > 0.0 }
            ?: itemObj.optJSONObject("extra")?.optDouble("duration", 0.0)?.takeIf { !it.isNaN() && it > 0.0 }
            ?: 0.0
        return parseCloudVideoDurationMs(direct)
    }

    /** 115 /files 条目解析 play_long（秒 -> 毫秒）。 */
    fun extract115ListDurationMs(itemObj: JSONObject): Long {
        val playLong = itemObj.optDouble("play_long", 0.0)
        return if (!playLong.isNaN() && playLong > 0.0) (playLong * 1000.0).toLong() else 0L
    }
}
