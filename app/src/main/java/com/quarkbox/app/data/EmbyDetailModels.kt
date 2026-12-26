package com.quarkbox.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-Kotlin models, parser, and display formatter for Emby server media/stream/metadata details.
 *
 * Loaded strictly on demand when opening the detail page (`fetchItemDetail` / `fetchSeriesEpisodes`),
 * never attached to catalog list items in `parseItems(..., includeDetail = false)`.
 * All formatting strictly omits missing or zero-value server fields — never fabricates or shows "0".
 */
data class EmbyVideoStreamInfo(
    val codec: String = "",
    val profile: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val frameRate: Double = 0.0,
    val bitDepth: Int = 0,
    val hdrType: String = "",
    val bitrate: Long = 0L
)

data class EmbyAudioStreamInfo(
    val codec: String = "",
    val profile: String = "",
    val channelLayout: String = "",
    val channels: Int = 0,
    val sampleRate: Int = 0,
    val language: String = "",
    val displayLanguage: String = "",
    val isDefault: Boolean = false
)

data class EmbySubtitleStreamInfo(
    val language: String = "",
    val displayLanguage: String = "",
    val title: String = "",
    val format: String = "",
    val isExternal: Boolean? = null,
    val isForced: Boolean = false,
    val isDefault: Boolean = false
)

data class EmbyMediaSourceInfo(
    val id: String = "",
    val name: String = "",
    val container: String = "",
    val size: Long = 0L,
    val bitrate: Long = 0L,
    val supportsDirectPlay: Boolean? = null,
    val supportsDirectStream: Boolean? = null,
    val supportsTranscoding: Boolean? = null,
    val videoStreams: List<EmbyVideoStreamInfo> = emptyList(),
    val audioStreams: List<EmbyAudioStreamInfo> = emptyList(),
    val subtitleStreams: List<EmbySubtitleStreamInfo> = emptyList()
)

data class EmbyChapterInfo(
    val name: String = "",
    val startPositionMs: Long = 0L
)

data class EmbyMediaDetail(
    val mediaSources: List<EmbyMediaSourceInfo> = emptyList(),
    val chapters: List<EmbyChapterInfo> = emptyList(),
    val studios: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val premiereDate: String = ""
) {
    val hasAnyInfo: Boolean
        get() = mediaSources.isNotEmpty() ||
            chapters.isNotEmpty() ||
            studios.isNotEmpty() ||
            tags.isNotEmpty() ||
            premiereDate.isNotBlank()
}

data class EmbyVersionDisplay(
    val index: Int,
    val label: String,
    val summary: String
)

data class EmbyDetailDisplayModel(
    val versions: List<EmbyVersionDisplay> = emptyList(),
    val activeVersionIndex: Int = 0,
    val resourceRows: List<Pair<String, String>> = emptyList(),
    val videoStreamGroups: List<List<Pair<String, String>>> = emptyList(),
    val audioStreamLines: List<String> = emptyList(),
    val subtitleStreamLines: List<String> = emptyList(),
    val chapterRows: List<Pair<String, String>> = emptyList(),
    val extraMetaRows: List<Pair<String, String>> = emptyList()
) {
    val hasAnySection: Boolean
        get() = resourceRows.isNotEmpty() ||
            versions.size > 1 ||
            videoStreamGroups.isNotEmpty() ||
            audioStreamLines.isNotEmpty() ||
            subtitleStreamLines.isNotEmpty() ||
            chapterRows.isNotEmpty() ||
            extraMetaRows.isNotEmpty()
}

object EmbyDetailParser {

    private val ISO_DATE_PREFIX_REGEX = Regex("""^(\d{4}-\d{2}-\d{2})""")

    fun parseItemDetail(itemObj: JSONObject): EmbyMediaDetail {
        val sources = parseMediaSources(itemObj)
        val chapters = parseChapters(itemObj.optJSONArray("Chapters"))
        val studios = parseStudios(itemObj.optJSONArray("Studios"))
        val tags = parseTags(itemObj)
        val premiereDate = parsePremiereDate(itemObj.optString("PremiereDate", ""))
        return EmbyMediaDetail(
            mediaSources = sources,
            chapters = chapters,
            studios = studios,
            tags = tags,
            premiereDate = premiereDate
        )
    }

    fun parseMediaSources(itemObj: JSONObject): List<EmbyMediaSourceInfo> {
        val sourcesArr = itemObj.optJSONArray("MediaSources")
        if (sourcesArr != null && sourcesArr.length() > 0) {
            return buildList {
                for (i in 0 until sourcesArr.length()) {
                    val ms = sourcesArr.optJSONObject(i) ?: continue
                    add(parseSingleMediaSource(ms))
                }
            }
        }
        // Some Emby responses put MediaStreams directly on the item without MediaSources wrapper.
        val directStreams = itemObj.optJSONArray("MediaStreams")
        if (directStreams != null && directStreams.length() > 0) {
            val (videos, audios, subs) = parseMediaStreams(directStreams)
            val container = normalizeContainer(itemObj.optString("Container", ""))
            if (videos.isNotEmpty() || audios.isNotEmpty() || subs.isNotEmpty() || container.isNotEmpty()) {
                return listOf(
                    EmbyMediaSourceInfo(
                        id = itemObj.optString("Id", "").trim(),
                        container = container,
                        videoStreams = videos,
                        audioStreams = audios,
                        subtitleStreams = subs
                    )
                )
            }
        }
        return emptyList()
    }

    private fun parseSingleMediaSource(ms: JSONObject): EmbyMediaSourceInfo {
        val (videos, audios, subs) = parseMediaStreams(ms.optJSONArray("MediaStreams"))
        return EmbyMediaSourceInfo(
            id = ms.optString("Id", "").trim(),
            name = ms.optString("Name", "").trim(),
            container = normalizeContainer(ms.optString("Container", "")),
            size = ms.optLong("Size", 0L).coerceAtLeast(0L),
            bitrate = ms.optLong("Bitrate", 0L).coerceAtLeast(0L),
            supportsDirectPlay = optNullableBoolean(ms, "SupportsDirectPlay"),
            supportsDirectStream = optNullableBoolean(ms, "SupportsDirectStream"),
            supportsTranscoding = optNullableBoolean(ms, "SupportsTranscoding"),
            videoStreams = videos,
            audioStreams = audios,
            subtitleStreams = subs
        )
    }

    private fun optNullableBoolean(obj: JSONObject, key: String): Boolean? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.optBoolean(key)
    }

    private fun parseMediaStreams(
        arr: JSONArray?
    ): Triple<List<EmbyVideoStreamInfo>, List<EmbyAudioStreamInfo>, List<EmbySubtitleStreamInfo>> {
        if (arr == null || arr.length() == 0) {
            return Triple(emptyList(), emptyList(), emptyList())
        }
        val videos = ArrayList<EmbyVideoStreamInfo>()
        val audios = ArrayList<EmbyAudioStreamInfo>()
        val subs = ArrayList<EmbySubtitleStreamInfo>()

        for (i in 0 until arr.length()) {
            val st = arr.optJSONObject(i) ?: continue
            when (st.optString("Type", "").trim().lowercase(Locale.US)) {
                "video" -> {
                    val avgFps = st.optDouble("AverageFrameRate", 0.0).takeIf { !it.isNaN() && it > 0.0 } ?: 0.0
                    val realFps = st.optDouble("RealFrameRate", 0.0).takeIf { !it.isNaN() && it > 0.0 } ?: 0.0
                    videos.add(
                        EmbyVideoStreamInfo(
                            codec = normalizeVideoCodec(st.optString("Codec", "")),
                            profile = st.optString("Profile", "").trim(),
                            width = st.optInt("Width", 0).coerceAtLeast(0),
                            height = st.optInt("Height", 0).coerceAtLeast(0),
                            frameRate = if (avgFps > 0.0) avgFps else realFps,
                            bitDepth = st.optInt("BitDepth", 0).coerceAtLeast(0),
                            hdrType = parseHdrType(st),
                            bitrate = st.optLong("BitRate", 0L).coerceAtLeast(0L)
                        )
                    )
                }
                "audio" -> {
                    audios.add(
                        EmbyAudioStreamInfo(
                            codec = st.optString("Codec", "").trim(),
                            profile = st.optString("Profile", "").trim(),
                            channelLayout = st.optString("ChannelLayout", "").trim(),
                            channels = st.optInt("Channels", 0).coerceAtLeast(0),
                            sampleRate = st.optInt("SampleRate", 0).coerceAtLeast(0),
                            language = st.optString("Language", "").trim(),
                            displayLanguage = st.optString("DisplayLanguage", "").trim(),
                            isDefault = st.optBoolean("IsDefault", false)
                        )
                    )
                }
                "subtitle" -> {
                    subs.add(
                        EmbySubtitleStreamInfo(
                            language = st.optString("Language", "").trim(),
                            displayLanguage = st.optString("DisplayLanguage", "").trim(),
                            title = st.optString("Title", "").trim()
                                .ifBlank { st.optString("DisplayTitle", "").trim() },
                            format = normalizeSubtitleFormat(st.optString("Codec", "")),
                            isExternal = optNullableBoolean(st, "IsExternal"),
                            isForced = st.optBoolean("IsForced", false),
                            isDefault = st.optBoolean("IsDefault", false)
                        )
                    )
                }
            }
        }
        return Triple(videos, audios, subs)
    }

    fun parseChapters(arr: JSONArray?): List<EmbyChapterInfo> {
        if (arr == null || arr.length() == 0) return emptyList()
        val out = ArrayList<EmbyChapterInfo>(arr.length())
        for (i in 0 until arr.length()) {
            val ch = arr.optJSONObject(i) ?: continue
            val hasTicks = ch.has("StartPositionTicks") && !ch.isNull("StartPositionTicks")
            val ticks = if (hasTicks) ch.optLong("StartPositionTicks", -1L) else -1L
            val name = ch.optString("Name", "").trim()
            if (ticks < 0L && name.isEmpty()) continue
            out.add(
                EmbyChapterInfo(
                    name = name,
                    startPositionMs = if (ticks >= 0L) EmbyUrlHelper.ticksToMs(ticks) else 0L
                )
            )
        }
        return out
    }

    private fun parseStudios(arr: JSONArray?): List<String> {
        if (arr == null || arr.length() == 0) return emptyList()
        val out = LinkedHashSet<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i)?.optString("Name", "")?.trim()
                ?: arr.optString(i, "").trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out.toList()
    }

    private fun parseTags(itemObj: JSONObject): List<String> {
        val out = LinkedHashSet<String>()
        itemObj.optJSONArray("Tags")?.let { arr ->
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "").trim()
                if (s.isNotEmpty()) out.add(s)
            }
        }
        if (out.isEmpty()) {
            itemObj.optJSONArray("TagItems")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i)?.optString("Name", "")?.trim().orEmpty()
                    if (s.isNotEmpty()) out.add(s)
                }
            }
        }
        return out.toList()
    }

    fun parsePremiereDate(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val match = ISO_DATE_PREFIX_REGEX.find(trimmed) ?: return ""
        val dateStr = match.groupValues[1]
        return if (dateStr.startsWith("0001-") || dateStr.startsWith("0000-")) "" else dateStr
    }

    fun normalizeContainer(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val tokens = trimmed.split(',').map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return ""
        return when {
            "mkv" in tokens || "matroska" in tokens -> "MKV"
            "mp4" in tokens -> "MP4"
            "m2ts" in tokens -> "M2TS"
            "ts" in tokens || "mpegts" in tokens -> "TS"
            "webm" in tokens -> "WebM"
            "mov" in tokens -> "MOV"
            "avi" in tokens -> "AVI"
            "flv" in tokens -> "FLV"
            else -> tokens.first().uppercase(Locale.US)
        }
    }

    fun normalizeVideoCodec(raw: String): String {
        val c = raw.trim().lowercase(Locale.US)
        if (c.isEmpty()) return ""
        return when (c) {
            "hevc", "h265", "h.265", "hev1", "hvc1" -> "HEVC"
            "h264", "h.264", "avc", "avc1" -> "H.264"
            "av1", "av01" -> "AV1"
            "vp9" -> "VP9"
            "vp8" -> "VP8"
            "mpeg2video", "mpeg2" -> "MPEG-2"
            "mpeg4" -> "MPEG-4"
            "vc1", "wvc1" -> "VC-1"
            else -> raw.trim().uppercase(Locale.US)
        }
    }

    fun normalizeSubtitleFormat(raw: String): String {
        val c = raw.trim().lowercase(Locale.US)
        if (c.isEmpty()) return ""
        return when (c) {
            "subrip", "srt" -> "SRT"
            "ass" -> "ASS"
            "ssa" -> "SSA"
            "pgssub", "pgs", "hdmv_pgs_subtitle" -> "PGS"
            "dvdsub", "dvd_subtitle", "vobsub" -> "VobSub"
            "webvtt", "vtt" -> "VTT"
            "mov_text", "tx3g" -> "TX3G"
            "ttml" -> "TTML"
            "dvbsub", "dvb_subtitle" -> "DVBSub"
            else -> raw.trim().uppercase(Locale.US)
        }
    }

    private fun parseHdrType(st: JSONObject): String {
        val doviTitle = st.optString("VideoDoViTitle", "").trim()
        val rangeType = st.optString("VideoRangeType", "").trim()
        val range = st.optString("VideoRange", "").trim()
        val dvProfile = st.optInt("DvProfile", 0)

        if (doviTitle.isNotEmpty()) {
            return if (doviTitle.startsWith("DV ", ignoreCase = true)) {
                "Dolby Vision " + doviTitle.substring(3).trim()
            } else if (doviTitle.contains("Dolby", ignoreCase = true)) {
                doviTitle
            } else {
                "Dolby Vision · $doviTitle"
            }
        }
        val rtLower = rangeType.lowercase(Locale.US)
        if (rtLower.contains("dovi") || rtLower.contains("dolby")) {
            val base = when {
                rtLower.contains("hdr10plus") || rtLower.contains("hdr10+") -> "Dolby Vision · HDR10+"
                rtLower.contains("hdr10") -> "Dolby Vision · HDR10"
                rtLower.contains("hlg") -> "Dolby Vision · HLG"
                else -> "Dolby Vision"
            }
            return if (dvProfile > 0) "$base (Profile $dvProfile)" else base
        }
        if (dvProfile > 0) {
            return "Dolby Vision (Profile $dvProfile)"
        }
        if (rangeType.isNotEmpty() && !rangeType.equals("Unknown", ignoreCase = true)) {
            return when (rtLower) {
                "hdr10plus", "hdr10+" -> "HDR10+"
                "hdr10" -> "HDR10"
                "hlg" -> "HLG"
                "sdr" -> "SDR"
                else -> rangeType
            }
        }
        if (range.isNotEmpty() && !range.equals("Unknown", ignoreCase = true)) {
            return range.uppercase(Locale.US).takeIf { it == "HDR" || it == "SDR" || it == "HLG" } ?: range
        }
        return ""
    }
}

object EmbyDetailInfoFormatter {

    fun formatBitrate(bps: Long): String {
        if (bps <= 0L) return ""
        return if (bps >= 1_000_000L) {
            String.format(Locale.US, "%.1f Mbps", bps / 1_000_000.0)
        } else {
            val kbps = (bps / 1000L).coerceAtLeast(1L)
            "$kbps kbps"
        }
    }

    fun formatFrameRate(fps: Double): String {
        if (fps <= 0.0 || fps.isNaN()) return ""
        val rounded = fps.roundToInt()
        return if (abs(fps - rounded.toDouble()) < 0.005) {
            "$rounded fps"
        } else {
            String.format(Locale.US, "%.3f", fps).trimEnd('0').trimEnd('.') + " fps"
        }
    }

    fun formatSampleRate(hz: Int): String {
        if (hz <= 0) return ""
        val k = hz / 1000.0
        val num = if (k % 1.0 == 0.0) {
            k.toInt().toString()
        } else {
            String.format(Locale.US, "%.2f", k).trimEnd('0').trimEnd('.')
        }
        return "$num kHz"
    }

    fun formatSupportLabel(
        supportsDirectPlay: Boolean?,
        supportsDirectStream: Boolean?,
        supportsTranscoding: Boolean?
    ): String {
        val direct: Boolean? = when {
            supportsDirectPlay == true || supportsDirectStream == true -> true
            supportsDirectPlay == false && (supportsDirectStream == null || supportsDirectStream == false) -> false
            supportsDirectStream == false && supportsDirectPlay == null -> false
            else -> null
        }
        return when {
            direct == true && supportsTranscoding == true -> "直连 / 转码"
            direct == true && supportsTranscoding == false -> "仅直连"
            direct == true && supportsTranscoding == null -> "支持直连"
            direct == false && supportsTranscoding == true -> "仅转码"
            direct == null && supportsTranscoding == true -> "支持转码"
            direct == false && supportsTranscoding == false -> "不支持直连/转码"
            direct == false && supportsTranscoding == null -> "不支持直连"
            direct == null && supportsTranscoding == false -> "不支持转码"
            else -> ""
        }
    }

    fun formatAudioCodec(codec: String, profile: String): String {
        val p = profile.trim()
        val c = codec.trim()
        val pLower = p.lowercase(Locale.US)
        val cLower = c.lowercase(Locale.US)
        if (pLower.contains("atmos")) {
            return when {
                cLower.contains("truehd") || pLower.contains("truehd") -> "TrueHD Atmos"
                cLower.contains("eac3") || cLower.contains("ec-3") || pLower.contains("digital plus") -> "DD+ Atmos"
                else -> p
            }
        }
        if (pLower.contains("dts-hd ma") || pLower.contains("dts:x")) {
            return p
        }
        val baseCodec = AudioTrackLabelHelper.parseCodecLabel(c, null)
            ?: when (cLower) {
                "eac3", "ec3", "ec-3" -> "DD+"
                "ac3", "ac-3" -> "AC-3"
                "truehd" -> "TrueHD"
                "dts" -> "DTS"
                "aac" -> "AAC"
                "flac" -> "FLAC"
                "opus" -> "Opus"
                "alac" -> "ALAC"
                "mp3" -> "MP3"
                else -> if (cLower.startsWith("pcm")) "PCM" else c.uppercase(Locale.US)
            }
        if (baseCodec.isEmpty()) return p
        if (p.isEmpty() || p.equals(baseCodec, ignoreCase = true) || p.equals(c, ignoreCase = true)) {
            return baseCodec
        }
        if (pLower.contains(baseCodec.lowercase(Locale.US))) return p
        return "$baseCodec ($p)"
    }

    fun formatChannelLayout(layout: String, channels: Int): String {
        val raw = layout.trim()
        if (raw.isNotEmpty()) {
            val l = raw.lowercase(Locale.US)
            return when {
                l == "mono" -> "1.0"
                l == "stereo" -> "2.0"
                l.startsWith("5.1") -> "5.1"
                l.startsWith("7.1") -> "7.1"
                l.startsWith("6.1") -> "6.1"
                l.startsWith("2.1") -> "2.1"
                l.startsWith("4.0") || l == "quad" -> "4.0"
                else -> raw
            }
        }
        return if (channels > 0) AudioTrackLabelHelper.parseChannelLabel(channels).orEmpty() else ""
    }

    fun formatSubtitleLanguage(lang: String, displayLang: String, title: String): String {
        val l = lang.trim().lowercase(Locale.US)
        val t = title.trim().lowercase(Locale.US)
        val dl = displayLang.trim()
        if (l.isNotEmpty() && l != "und" && l != "undetermined" && l != "unknown") {
            if (l.contains("hant") || l.contains("big5") || l.contains("tw") || l.contains("hk")) return "繁体中文"
            if (l.contains("hans") || l.contains("gb") || l.contains("cn") || l.contains("sg")) return "简体中文"
            val mapped = AudioTrackLabelHelper.parseLanguageLabel(lang)
            if (mapped == "中文") {
                if (t.contains("繁") || t.contains("cht") || t.contains("hant") || t.contains("traditional")) return "繁体中文"
                if (t.contains("简") || t.contains("chs") || t.contains("hans") || t.contains("simplified")) return "简体中文"
            }
            if (!mapped.isNullOrBlank()) return mapped
        }
        if (dl.isNotEmpty() && !dl.equals("und", true) && !dl.equals("undetermined", true) && !dl.equals("unknown", true)) {
            return AudioTrackLabelHelper.parseLanguageLabel(dl) ?: dl
        }
        if (t.contains("简")) return "简体中文"
        if (t.contains("繁")) return "繁体中文"
        return ""
    }

    fun formatAudioLanguage(lang: String, displayLang: String): String {
        val mapped = AudioTrackLabelHelper.parseLanguageLabel(lang)
        if (!mapped.isNullOrBlank()) return mapped
        val dl = displayLang.trim()
        if (dl.isNotEmpty() && !dl.equals("und", true) && !dl.equals("undetermined", true) && !dl.equals("unknown", true)) {
            return AudioTrackLabelHelper.parseLanguageLabel(dl) ?: dl
        }
        return ""
    }

    fun buildDisplayModel(
        detail: EmbyMediaDetail,
        selectedSourceIndex: Int = 0
    ): EmbyDetailDisplayModel {
        val sources = detail.mediaSources
        val safeIdx = if (sources.isNotEmpty()) selectedSourceIndex.coerceIn(0, sources.lastIndex) else 0
        val active = sources.getOrNull(safeIdx)

        val versions = sources.mapIndexed { idx, ms ->
            val v0 = ms.videoStreams.firstOrNull()
            val resHint = when {
                (v0?.width ?: 0) >= 3600 -> "4K"
                (v0?.width ?: 0) >= 2400 -> "2K"
                (v0?.width ?: 0) >= 1800 -> "1080P"
                (v0?.width ?: 0) >= 1100 -> "720P"
                else -> ""
            }
            val label = ms.name.ifBlank {
                listOfNotNull(
                    resHint.takeIf { it.isNotEmpty() },
                    v0?.hdrType?.takeIf { it.isNotEmpty() && !it.equals("SDR", true) },
                    ms.container.takeIf { it.isNotEmpty() }
                ).joinToString(" ").ifBlank { "版本 ${idx + 1}" }
            }
            val summary = listOfNotNull(
                ms.container.takeIf { it.isNotEmpty() },
                formatFileSize(ms.size).takeIf { it.isNotEmpty() },
                formatBitrate(ms.bitrate).takeIf { it.isNotEmpty() },
                formatSupportLabel(ms.supportsDirectPlay, ms.supportsDirectStream, ms.supportsTranscoding)
                    .takeIf { it.isNotEmpty() }
            ).joinToString(" · ")
            EmbyVersionDisplay(index = idx, label = label, summary = summary)
        }

        val resourceRows = buildList {
            if (active != null) {
                if (active.name.isNotBlank()) {
                    add((if (sources.size > 1) "当前版本" else "版本名") to active.name)
                }
                if (active.container.isNotBlank()) add("容器" to active.container)
                val sizeStr = formatFileSize(active.size)
                if (sizeStr.isNotBlank()) add("大小" to sizeStr)
                val totalBr = formatBitrate(active.bitrate)
                if (totalBr.isNotBlank()) add("总码率" to totalBr)
                val support = formatSupportLabel(
                    active.supportsDirectPlay,
                    active.supportsDirectStream,
                    active.supportsTranscoding
                )
                if (support.isNotBlank()) add("播放支持" to support)
            }
        }

        val videoStreamGroups = active?.videoStreams.orEmpty().mapNotNull { v ->
            val rows = buildList {
                val codecProfile = listOfNotNull(
                    v.codec.takeIf { it.isNotBlank() },
                    v.profile.takeIf { it.isNotBlank() && !it.equals(v.codec, ignoreCase = true) }
                ).joinToString(" · ")
                if (codecProfile.isNotBlank()) add("编码 / Profile" to codecProfile)
                if (v.width > 0 && v.height > 0) add("分辨率" to "${v.width}×${v.height}")
                val fps = formatFrameRate(v.frameRate)
                if (fps.isNotBlank()) add("帧率" to fps)
                if (v.bitDepth > 0) add("位深" to "${v.bitDepth} bit")
                if (v.hdrType.isNotBlank()) add("动态范围" to v.hdrType)
                val vbr = formatBitrate(v.bitrate)
                if (vbr.isNotBlank()) add("视频码率" to vbr)
            }
            rows.takeIf { it.isNotEmpty() }
        }

        val audioStreamLines = active?.audioStreams.orEmpty().mapNotNull { a ->
            val parts = buildList {
                formatAudioLanguage(a.language, a.displayLanguage).takeIf { it.isNotBlank() }?.let { add(it) }
                formatAudioCodec(a.codec, a.profile).takeIf { it.isNotBlank() }?.let { add(it) }
                formatChannelLayout(a.channelLayout, a.channels).takeIf { it.isNotBlank() }?.let { add(it) }
                formatSampleRate(a.sampleRate).takeIf { it.isNotBlank() }?.let { add(it) }
                if (a.isDefault) add("默认")
            }
            parts.joinToString(" · ").takeIf { it.isNotBlank() }
        }

        val subtitleStreamLines = active?.subtitleStreams.orEmpty().mapNotNull { s ->
            val parts = buildList {
                formatSubtitleLanguage(s.language, s.displayLanguage, s.title)
                    .takeIf { it.isNotBlank() }?.let { add(it) }
                s.format.takeIf { it.isNotBlank() }?.let { add(it) }
                when (s.isExternal) {
                    true -> add("外挂")
                    false -> add("内封")
                    null -> Unit
                }
                if (s.isForced) add("强制")
            }
            parts.joinToString(" · ").takeIf { it.isNotBlank() }
        }

        val chapterRows = detail.chapters.map { ch ->
            formatDurationMs(ch.startPositionMs) to ch.name
        }

        val extraMetaRows = buildList {
            if (detail.premiereDate.isNotBlank()) add("首映日期" to detail.premiereDate)
            if (detail.studios.isNotEmpty()) add("工作室" to detail.studios.joinToString(" · "))
            if (detail.tags.isNotEmpty()) add("标签" to detail.tags.joinToString(" · "))
        }

        return EmbyDetailDisplayModel(
            versions = versions,
            activeVersionIndex = safeIdx,
            resourceRows = resourceRows,
            videoStreamGroups = videoStreamGroups,
            audioStreamLines = audioStreamLines,
            subtitleStreamLines = subtitleStreamLines,
            chapterRows = chapterRows,
            extraMetaRows = extraMetaRows
        )
    }

    /** Builds a primary [MediaQuality] label from an Emby video stream (only real fields). */
    fun buildQualityForSource(ms: EmbyMediaSourceInfo?, fallbackRes: String, fallbackHdr: Boolean): MediaQuality {
        val v0 = ms?.videoStreams?.firstOrNull()
        val width = v0?.width ?: 0
        val res = when {
            width >= 3600 -> "4K"
            width >= 2400 -> "2K"
            width >= 1800 -> "1080P"
            width >= 1100 -> "720P"
            else -> fallbackRes
        }
        val hdrType = v0?.hdrType.orEmpty()
        val isHdr = fallbackHdr || (hdrType.isNotBlank() && !hdrType.equals("SDR", ignoreCase = true))
        val hdrBadge = when {
            hdrType.contains("Dolby Vision", ignoreCase = true) -> "杜比视界"
            hdrType.isNotBlank() && !hdrType.equals("SDR", ignoreCase = true) -> hdrType
            isHdr -> "HDR"
            else -> ""
        }
        val label = listOfNotNull(
            res.takeIf { it.isNotBlank() },
            hdrBadge.takeIf { it.isNotBlank() }
        ).joinToString(" ")
        return MediaQuality(
            resolution = res,
            hdr = isHdr,
            codec = v0?.codec.orEmpty(),
            label = label
        )
    }
}

/**
 * 媒体信息竖排分列模型（Emby 详情与自建库详情共用，纯 Kotlin 便于单测）：
 * 固定顺序：来源信息 → 视频流 → 音频流 → 字幕流；
 * 无数据的类别直接不生成列，由 UI 将其余列等宽平分，绝不编造缺失字段。
 */
enum class MediaInfoColumnKind {
    SOURCE,
    VIDEO,
    AUDIO,
    SUBTITLE
}

data class MediaInfoColumn(
    val kind: MediaInfoColumnKind,
    val title: String,
    val fields: List<Pair<String, String>>
)

object MediaInfoColumnBuilder {

    fun fromEmbyDisplay(display: EmbyDetailDisplayModel): List<MediaInfoColumn> = buildList {
        if (display.resourceRows.isNotEmpty()) {
            add(
                MediaInfoColumn(
                    kind = MediaInfoColumnKind.SOURCE,
                    title = "来源信息",
                    fields = display.resourceRows
                )
            )
        }
        val videoFields = if (display.videoStreamGroups.size == 1) {
            display.videoStreamGroups[0]
        } else {
            display.videoStreamGroups.flatMapIndexed { idx, rows ->
                rows.map { (k, v) -> "轨 ${idx + 1} · $k" to v }
            }
        }
        if (videoFields.isNotEmpty()) {
            add(
                MediaInfoColumn(
                    kind = MediaInfoColumnKind.VIDEO,
                    title = "视频流",
                    fields = videoFields
                )
            )
        }
        if (display.audioStreamLines.isNotEmpty()) {
            add(
                MediaInfoColumn(
                    kind = MediaInfoColumnKind.AUDIO,
                    title = "音频流（${display.audioStreamLines.size}）",
                    fields = display.audioStreamLines.mapIndexed { idx, line -> "音轨 ${idx + 1}" to line }
                )
            )
        }
        if (display.subtitleStreamLines.isNotEmpty()) {
            add(
                MediaInfoColumn(
                    kind = MediaInfoColumnKind.SUBTITLE,
                    title = "字幕流（${display.subtitleStreamLines.size}）",
                    fields = display.subtitleStreamLines.mapIndexed { idx, line -> "字幕 ${idx + 1}" to line }
                )
            )
        }
    }

    fun fromLocalItem(
        item: MediaItem,
        activeFile: MediaFile? = item.files.firstOrNull()
    ): List<MediaInfoColumn> = buildList {
        val f = activeFile ?: item.files.firstOrNull()

        val sourceFields = buildList {
            if (f != null) {
                f.name.trim().takeIf { it.isNotBlank() }?.let { add("文件名" to it) }
                if (item.files.size > 1) {
                    add("文件数" to "共 ${item.files.size} 个文件")
                }
                f.ext.trim().uppercase(Locale.US).takeIf { it.isNotBlank() }?.let { add("容器" to it) }
                formatFileSize(f.size).takeIf { it.isNotBlank() }?.let { add("大小" to it) }
                f.quality.source.trim().takeIf { it.isNotBlank() }?.let { add("片源" to it) }
            }
            item.sourceRootName.trim().takeIf { it.isNotBlank() }?.let { add("来源目录" to it) }
        }
        if (sourceFields.isNotEmpty()) {
            add(
                MediaInfoColumn(
                    kind = MediaInfoColumnKind.SOURCE,
                    title = "来源信息",
                    fields = sourceFields
                )
            )
        }

        val videoFields = buildList {
            if (f != null) {
                val q = f.quality
                val codec = q.codec.trim()
                val res = q.resolution.trim()
                if (codec.isNotBlank()) add("编码" to codec)
                if (res.isNotBlank()) add("分辨率" to res)
                if (q.hdr) {
                    val hdrLabel = if (q.label.contains("杜比视界") || q.label.contains("Dolby Vision", ignoreCase = true)) {
                        "杜比视界"
                    } else {
                        "HDR"
                    }
                    add("动态范围" to hdrLabel)
                }
                if (isEmpty()) {
                    q.label.trim().takeIf { it.isNotBlank() }?.let { add("画质规格" to it) }
                }
            }
        }
        if (videoFields.isNotEmpty()) {
            add(
                MediaInfoColumn(
                    kind = MediaInfoColumnKind.VIDEO,
                    title = "视频流",
                    fields = videoFields
                )
            )
        }

        // 自建库暂无音轨元数据，音频流列不编造、不出现

        val subtitleLines = item.subtitles.mapNotNull { sub ->
            val cleanName = sub.name.trim()
            val cleanExt = sub.ext.trim().uppercase(Locale.US)
            val parts = buildList {
                if (cleanName.isNotBlank()) add(cleanName)
                if (cleanExt.isNotBlank() && !cleanName.lowercase(Locale.US).endsWith(".${cleanExt.lowercase(Locale.US)}")) {
                    add(cleanExt)
                }
                if (sub.isDefault) add("默认")
            }
            parts.joinToString(" · ").takeIf { it.isNotBlank() }
        }
        if (subtitleLines.isNotEmpty()) {
            add(
                MediaInfoColumn(
                    kind = MediaInfoColumnKind.SUBTITLE,
                    title = "字幕流（${subtitleLines.size}）",
                    fields = subtitleLines.mapIndexed { idx, line -> "字幕 ${idx + 1}" to line }
                )
            )
        }
    }
}

/**
 * 纯 Kotlin 媒体信息独立毛玻璃卡片宽度分配器（便于 JVM 单元测试）：
 * - 单张卡片：仅按内容所需自然宽度排布（受单卡最小/最大宽度约束），绝不拉满整行；
 * - 多张卡片：按每张卡片实际文本视觉长度计算自然宽度；
 *   - 若总宽度（含间距）不超过可用行宽，则每张保持各自自然宽度（不强行拉宽）；
 *   - 若总宽度超出可用行宽，则按自然宽度比例分配剩余空间，同时保底单卡最小可读宽，长值自动换行不截断。
 */
object MediaInfoCardWidthAllocator {
    const val CARD_GAP_DP: Float = 14f
    const val MIN_CARD_DP: Float = 132f
    const val MIN_SINGLE_CARD_DP: Float = 200f
    const val MAX_SINGLE_CARD_FRACTION: Float = 0.46f
    const val MAX_MULTI_CARD_PREFERRED_DP: Float = 340f
    private const val HORIZONTAL_PADDING_DP: Float = 36f
    private const val CHAR_UNIT_DP: Float = 7.4f

    /** 计算字符串在 12.5sp 下的视觉宽度单位（CJK/全角字符按 1.75 计，ASCII 按 1.0 计）。 */
    internal fun visualCharUnits(text: String): Float {
        var units = 0f
        for (ch in text) {
            units += when {
                ch.code >= 0x2E80 -> 1.75f
                ch.isUpperCase() -> 1.12f
                ch == ' ' || ch == '.' || ch == '·' || ch == ':' || ch == '|' -> 0.55f
                else -> 0.95f
            }
        }
        return units
    }

    /** 估算单张卡片的自然内容宽度（dp）。 */
    fun estimatePreferredWidthDp(column: MediaInfoColumn, isSingle: Boolean, availableWidthDp: Float): Float {
        val titleUnits = visualCharUnits(column.title) * 1.05f
        val maxFieldUnits = column.fields.maxOfOrNull { (label, value) ->
            maxOf(visualCharUnits(label) * 0.90f, visualCharUnits(value))
        } ?: 0f
        val rawDp = maxOf(titleUnits, maxFieldUnits) * CHAR_UNIT_DP + HORIZONTAL_PADDING_DP
        return if (isSingle) {
            val singleCap = minOf(availableWidthDp, maxOf(MIN_SINGLE_CARD_DP, availableWidthDp * MAX_SINGLE_CARD_FRACTION))
            rawDp.coerceIn(minOf(MIN_SINGLE_CARD_DP, availableWidthDp), singleCap)
        } else {
            rawDp.coerceIn(MIN_CARD_DP, MAX_MULTI_CARD_PREFERRED_DP)
        }
    }

    /**
     * 为同一行中的若干卡片计算实际分配宽度（dp 列表，顺序与 [columns] 一一对应）。
     */
    fun allocateRowWidthsDp(
        columns: List<MediaInfoColumn>,
        availableWidthDp: Float,
        gapDp: Float = CARD_GAP_DP
    ): List<Float> {
        if (columns.isEmpty() || availableWidthDp <= 0f) return emptyList()
        if (columns.size == 1) {
            return listOf(estimatePreferredWidthDp(columns[0], isSingle = true, availableWidthDp = availableWidthDp))
        }
        val totalGap = gapDp * (columns.size - 1)
        val usable = (availableWidthDp - totalGap).coerceAtLeast(columns.size * 80f)
        val preferred = columns.map { estimatePreferredWidthDp(it, isSingle = false, availableWidthDp = usable) }
        val preferredSum = preferred.sum()
        if (preferredSum <= usable) {
            return preferred
        }

        val floorPerCard = minOf(MIN_CARD_DP, usable / columns.size)
        val remaining = (usable - floorPerCard * columns.size).coerceAtLeast(0f)
        val extras = preferred.map { (it - floorPerCard).coerceAtLeast(0f) }
        val extrasSum = extras.sum()
        return if (extrasSum <= 0.001f) {
            List(columns.size) { usable / columns.size }
        } else {
            extras.map { ex -> floorPerCard + remaining * (ex / extrasSum) }
        }
    }
}
