package com.quarkbox.app.player

import com.hierynomus.mssmb2.SMBApiException
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure-Kotlin playback error & decoder-fallback diagnostic tracer.
 *
 * Primary viewing surface on TV is the in-player "媒体信息 → 诊断记录" group (accessible even
 * during black-screen retries or error overlays); rolling file logging (`playback_diagnostics.log`)
 * serves as an auxiliary trace with sensitive tokens/cookies/passwords stripped.
 */
data class PlaybackErrorRecord(
    val timestampMs: Long,
    val sourceType: String,
    val usingProxy: Boolean,
    val errorCode: Int,
    val errorCodeName: String,
    val errorKind: String,
    val exceptionChain: String,
    val decisionName: String,
    val retrySummary: String,
    val bufferedAheadMs: Long,
    val positionMs: Long,
    val mediaName: String = ""
)

object PlaybackDiagnosticLog {

    const val LOG_FILE_NAME = "playback_diagnostics.log"
    const val DEFAULT_MAX_LOG_LINES = 50
    private val fileLock = Any()

    private val HW_EXPECTED_VIDEO_MIMES = setOf(
        "video/avc",
        "video/hevc",
        "video/x-vnd.on2.vp9",
        "video/av01",
        "video/dolby-vision"
    )

    private val SENSITIVE_QUERY_REGEX = Regex(
        """(?i)([?&](?:api_key|x-emby-token|x-mediabrowser-token|token|password|pwd|pass|cookie|auth|signature|sig)=)([^&\s]+)""",
    )
    private val SENSITIVE_HEADER_REGEX = Regex(
        """(?i)\b(Cookie|Authorization|X-Emby-Token|X-Emby-Authorization|Password)\s*[:=]\s*[^\r\n;,]+"""
    )

    fun sourceTypeLabel(provider: String, usingProxy: Boolean = false): String {
        val p = provider.trim().lowercase(Locale.US)
        return when {
            p.startsWith("smb:") || p == "smb" -> "SMB"
            p.startsWith("emby:") || p == "emby" -> "Emby"
            p.startsWith("webdav:") || p == "webdav" -> "WebDAV"
            p == "115" -> "115"
            p == "local" || p == "file" -> "本地"
            else -> if (usingProxy) "夸克（代理）" else "夸克"
        }
    }

    fun isSoftwareDecoderName(decoderName: String?): Boolean {
        val n = decoderName?.trim()?.lowercase(Locale.US).orEmpty()
        if (n.isEmpty()) return false
        return n.startsWith("c2.android") ||
            n.startsWith("omx.google") ||
            n.startsWith("sw.") ||
            n.contains("ffmpeg")
    }

    /**
     * Detects whether video playback landed on a software decoder fallback.
     * Triggers when:
     *  - a software decoder is initialized after a codec error / prior HW decoder attempt, OR
     *  - a standard HW-decoded codec (H.264 / HEVC / VP9 / AV1 / Dolby Vision) is decoded in software.
     */
    fun detectSoftwareFallback(
        decoderName: String?,
        sampleMimeType: String?,
        hadVideoCodecError: Boolean,
        priorDecoderCount: Int = 0
    ): String? {
        if (!isSoftwareDecoderName(decoderName)) return null
        val name = decoderName!!.trim()
        val mime = sampleMimeType?.trim()?.lowercase(Locale.US).orEmpty()
        val isFallback = hadVideoCodecError ||
            priorDecoderCount > 0 ||
            mime in HW_EXPECTED_VIDEO_MIMES ||
            mime.isEmpty()
        return if (isFallback) "已回退软解（$name）" else null
    }

    fun sanitizeMessage(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace('\r', ' ')
            .replace('\n', ' ')
            .replace(SENSITIVE_QUERY_REGEX, "$1***")
            .replace(SENSITIVE_HEADER_REGEX, "$1=***")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(220)
    }

    fun extractExceptionChain(throwable: Throwable?, maxDepth: Int = 5): String {
        if (throwable == null) return "无异常对象"
        val parts = ArrayList<String>(maxDepth)
        var curr: Throwable? = throwable
        var depth = 0
        while (curr != null && depth < maxDepth) {
            val cls = curr::class.java.simpleName.ifBlank { curr::class.java.name }
            val extra = when (curr) {
                is SMBApiException -> runCatching { curr.status?.name }.getOrNull()
                    ?.let { status -> "[$status] ${sanitizeMessage(curr.message)}" }
                    ?: sanitizeMessage(curr.message)
                else -> sanitizeMessage(curr.message)
            }
            val token = if (extra.isNotBlank()) "$cls: $extra" else cls
            if (parts.lastOrNull() != token) {
                parts.add(token)
            }
            curr = curr.cause
            depth++
        }
        return parts.joinToString(" -> ").take(320)
    }

    fun conciseCauseClass(throwable: Throwable?): String {
        if (throwable == null) return ""
        var curr: Throwable? = throwable
        var leaf: Throwable = throwable
        var depth = 0
        while (curr != null && depth < 6) {
            if (curr is SMBApiException) {
                val st = runCatching { curr.status?.name }.getOrNull().orEmpty()
                return if (st.isNotBlank()) "SMBApiException($st)" else "SMBApiException"
            }
            leaf = curr
            curr = curr.cause
            depth++
        }
        return leaf::class.java.simpleName.ifBlank { "" }
    }

    fun formatVideoSpec(
        codecs: String?,
        sampleMimeType: String?,
        width: Int,
        height: Int
    ): String {
        val codecLabel = parseVideoCodecWithProfile(codecs, sampleMimeType)
        val resLabel = if (width > 0 && height > 0) "${width}×${height}" else ""
        return listOfNotNull(
            codecLabel.takeIf { it.isNotBlank() },
            resLabel.takeIf { it.isNotBlank() }
        ).joinToString(" · ")
    }

    fun parseVideoCodecWithProfile(codecs: String?, sampleMimeType: String? = null): String {
        val c = codecs?.trim()?.lowercase(Locale.US).orEmpty()
        if (c.isNotEmpty()) {
            val dvProfile = DolbyVisionProfileDetector.detect(codecs, sampleMimeType)
            if (dvProfile != DolbyVisionProfile.NONE) {
                val profTag = when (dvProfile) {
                    DolbyVisionProfile.PROFILE_8 -> " Profile 8"
                    DolbyVisionProfile.PROFILE_7 -> " Profile 7"
                    DolbyVisionProfile.PROFILE_5 -> " Profile 5"
                    else -> ""
                }
                return "Dolby Vision$profTag ($codecs)"
            }
            Regex("""avc1\.([0-9a-f]{2})([0-9a-f]{2})([0-9a-f]{2})""").find(c)?.let { m ->
                val profile = when (m.groupValues[1].toInt(16)) {
                    66 -> "Baseline"; 77 -> "Main"; 88 -> "Extended"; 100 -> "High"
                    110 -> "High10"; 122 -> "High422"; 244 -> "High444"
                    else -> null
                }
                val level = m.groupValues[3].toInt(16) / 10f
                return "H.264" + (profile?.let { " $it" } ?: "") + "@L$level"
            }
            // Matches hvc1.2.4.L120.90 / hev1.1.6.H153.B0 (lowercase c, including trailing constraint flags)
            Regex("""(hvc1|hev1)\.(\d)\.(\d+)\.[lh](\d+)""").find(c)?.let { m ->
                val profile = when (m.groupValues[2]) {
                    "1" -> "Main"
                    "2" -> "Main10"
                    "3" -> "MainStill"
                    "4" -> "RExt"
                    else -> null
                }
                val level = m.groupValues[4].toIntOrNull()?.div(30f)
                return "H.265" + (profile?.let { " $it" } ?: "") + (level?.let { "@L$it" } ?: "")
            }
            Regex("""av01\.(\d)\.(\d{2})\w?\.(\d{2})""").find(c)?.let { m ->
                val profile = when (m.groupValues[1]) {
                    "0" -> "Main"; "1" -> "High"; "2" -> "Professional"; else -> null
                }
                val level = m.groupValues[2].toInt() / 10f
                return "AV1" + (profile?.let { " $it" } ?: "") + "@L$level"
            }
            if (c.contains("dvh") || c.contains("dvhe") || c.contains("dva1")) return "Dolby Vision ($codecs)"
            if (c.contains("hevc") || c.contains("h265") || c.contains("h.265") || c.contains("hvc1") || c.contains("hev1")) return "H.265"
            if (c.contains("avc") || c.contains("h264") || c.contains("h.264")) return "H.264"
            if (c.contains("av01") || c.contains("av1")) return "AV1"
            if (c.contains("vp9") || c.contains("vp09")) return "VP9"
        }
        val mime = sampleMimeType?.trim()?.lowercase(Locale.US).orEmpty()
        return when (mime) {
            "video/hevc" -> "H.265"
            "video/avc" -> "H.264"
            "video/av01" -> "AV1"
            "video/x-vnd.on2.vp9" -> "VP9"
            "video/dolby-vision" -> "Dolby Vision"
            "video/mp4v-es" -> "MPEG-4"
            "video/mpeg2" -> "MPEG-2"
            else -> codecs?.trim().orEmpty().ifBlank { sampleMimeType?.trim().orEmpty() }
        }
    }

    /**
     * Filters decoder names by removing explicitly excluded decoders (and optionally requiring
     * software-only decoders), prioritizing software decoders when a hardware decoder failed.
     */
    fun <T> filterVideoDecoders(
        decoders: List<T>,
        nameOf: (T) -> String,
        excludedNames: Set<String>,
        softwareOnly: Boolean
    ): List<T> {
        if (excludedNames.isEmpty() && !softwareOnly) return decoders
        val filtered = decoders.filter { item ->
            val n = nameOf(item)
            val isExcluded = excludedNames.any { it.equals(n, ignoreCase = true) }
            if (isExcluded) false
            else if (softwareOnly) isSoftwareDecoderName(n)
            else true
        }
        return filtered.sortedBy { if (isSoftwareDecoderName(nameOf(it))) 0 else 1 }
    }

    fun describeDecision(decision: ErrorDecision): String = when (decision) {
        is ErrorDecision.RollbackPrecheckToNative ->
            "预判回退(恢复第1级原生硬解)"
        is ErrorDecision.FallbackToHdr10BaseLayer ->
            "第2级HDR10降级(${decision.profile.name})"
        is ErrorDecision.FallbackToSoftwareDecoder ->
            if (decision.failedDecoderName.isNotBlank()) "软解兜底(排除 ${decision.failedDecoderName})"
            else "软解兜底"
        is ErrorDecision.BufferAndWait ->
            if (decision.showStarvationHint) "BufferAndWait(供数提示)" else "BufferAndWait(静默缓冲)"
        is ErrorDecision.RetryOriginalDirect -> "RetryOriginalDirect(#${decision.attempt})"
        is ErrorDecision.RefreshStreamListForFallback ->
            if (decision.fromDecodeFailure) "RefreshStreamList(解码降级)" else "RefreshStreamList"
        is ErrorDecision.DegradeToTranscode ->
            if (decision.fromDecodeFailure) "第3级转码降级(解码)" else "DegradeToTranscode"
        is ErrorDecision.KeepOriginalAndBuffer -> "KeepOriginalAndBuffer(#${decision.attempt})"
        is ErrorDecision.RebuildProxyAndRetry -> "RebuildSessionRetry"
        is ErrorDecision.RetryDecodeInPlace -> "RetryDecodeInPlace(#${decision.attempt})"
        is ErrorDecision.RetryOtherInPlace -> "RetryOtherInPlace(#${decision.attempt})"
        is ErrorDecision.ShowLinkUnavailablePanel -> "ShowLinkUnavailablePanel"
        is ErrorDecision.ShowDecodeFailurePanel ->
            if (decision.stuckStage.isNotBlank()) "诊断面板(${decision.stuckStage})" else "ShowDecodeFailurePanel"
    }

    fun formatTimestamp(timestampMs: Long): String {
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        return fmt.format(Date(timestampMs))
    }

    fun formatLogLine(record: PlaybackErrorRecord): String {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(record.timestampMs))
        val proxyTag = if (record.usingProxy) "proxy" else "direct"
        val mediaPart = record.mediaName.takeIf { it.isNotBlank() }?.let { " media=${sanitizeMessage(it)}" }.orEmpty()
        return "$ts | src=${record.sourceType}($proxyTag) | code=${record.errorCodeName}(${record.errorCode}) " +
            "| kind=${record.errorKind} | dec=${record.decisionName} | retry=${record.retrySummary} " +
            "| ahead=${record.bufferedAheadMs}ms pos=${record.positionMs}ms$mediaPart | ex=${record.exceptionChain}"
    }

    /**
     * Builds rows for the in-player "媒体信息 → 诊断记录" group.
     * Returns empty list when there are neither errors nor software fallback notices.
     */
    fun formatMediaInfoRows(
        records: List<PlaybackErrorRecord>,
        softwareFallbackNote: String? = null,
        fallbackTrail: List<String> = emptyList()
    ): List<Pair<String, String>> {
        if (records.isEmpty() && softwareFallbackNote.isNullOrBlank() && fallbackTrail.isEmpty()) return emptyList()
        val rows = ArrayList<Pair<String, String>>()
        if (!softwareFallbackNote.isNullOrBlank()) {
            rows.add("解码回退" to softwareFallbackNote)
        }
        if (fallbackTrail.isNotEmpty()) {
            rows.add("降级轨迹" to PlaybackFallbackEngine.formatFallbackTrail(fallbackTrail))
        }
        val latest = records.lastOrNull()
        if (latest != null) {
            rows.add("来源类型" to latest.sourceType)
            rows.add("最新错误码" to "${latest.errorCodeName} (${latest.errorCode})")
            rows.add("错误分类" to "${latest.errorKind} · ${latest.decisionName}")
            rows.add("异常类型" to latest.exceptionChain)
            rows.add("重试次数" to latest.retrySummary)
            rows.add("错误计数" to "本次共 ${records.size} 次（缓冲 ${latest.bufferedAheadMs}ms）")
            if (records.size > 1) {
                val recent = records.takeLast(3).reversed().joinToString("\n") { r ->
                    "${formatTimestamp(r.timestampMs)} ${r.errorCodeName} · ${r.decisionName}"
                }
                rows.add("最近记录" to recent)
            }
        }
        return rows
    }

    fun appendToRollingFile(
        file: File,
        record: PlaybackErrorRecord,
        maxLines: Int = DEFAULT_MAX_LOG_LINES
    ) {
        val line = formatLogLine(record)
        synchronized(fileLock) {
            runCatching {
                file.parentFile?.mkdirs()
                val existing = if (file.exists()) {
                    file.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
                } else {
                    emptyList()
                }
                val combined = (existing + line).takeLast(maxLines.coerceAtLeast(1))
                file.writeText(combined.joinToString("\n") + "\n", Charsets.UTF_8)
            }
        }
    }
}
