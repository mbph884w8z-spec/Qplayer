package com.quarkbox.app.data

import com.quarkbox.app.BuildConfig

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException

class EmbyAuthException(
    message: String,
    val tokenExpired: Boolean = false
) : Exception(message)

data class EmbyEndpoint(
    val scheme: String,
    val host: String,
    val port: Int,
    val basePath: String
)

data class EmbyAuthResult(
    val accessToken: String,
    val userId: String,
    val serverId: String,
    val serverName: String,
    val username: String
)

data class EmbyServerInfo(
    val serverId: String,
    val serverName: String,
    val version: String
)

data class EmbyView(
    val id: String,
    val name: String,
    val collectionType: String,
    val imageTag: String = ""
)

data class EmbyEpisodeDto(
    val id: String,
    val title: String,
    val season: Int,
    val episode: Int,
    val overview: String,
    val runtimeMs: Long,
    val stillUrl: String,
    val size: Long,
    val resolutionLabel: String,
    val isHdr: Boolean,
    val mediaSources: List<EmbyMediaSourceInfo> = emptyList(),
    val chapters: List<EmbyChapterInfo> = emptyList(),
    val played: Boolean = false,
    val seasonId: String = ""
)

data class EmbyPlaybackPlan(
    val playSessionId: String,
    val streamInfo: PlayStreamInfo,
    val serverSubtitles: List<SubtitleTrack>,
    val directPlayCount: Int,
    val transcodeCount: Int,
    val diagnosticSummary: String = ""
)

/**
 * Pure JDK URL & header helpers for Emby (supports reverse-proxy subpaths and header-only auth).
 */
object EmbyUrlHelper {

    fun parseEndpoint(
        hostInput: String,
        portInput: Int = 8096,
        basePathInput: String = ""
    ): EmbyEndpoint {
        var raw = hostInput.trim()
        require(raw.isNotBlank()) { "Emby 服务器地址不能为空" }

        val scheme = when {
            raw.startsWith("https://", ignoreCase = true) -> {
                raw = raw.substring(8)
                "https"
            }
            raw.startsWith("http://", ignoreCase = true) -> {
                raw = raw.substring(7)
                "http"
            }
            else -> if (portInput == 443) "https" else "http"
        }

        val slashIdx = raw.indexOf('/')
        val hostPortPart = if (slashIdx >= 0) raw.substring(0, slashIdx) else raw
        val pathFromHost = if (slashIdx >= 0) raw.substring(slashIdx).substringBefore('?').substringBefore('#') else ""

        var host = hostPortPart.trim()
        var port = if (portInput in 1..65535) portInput else if (scheme == "https") 443 else 8096
        if (host.startsWith("[")) {
            val endBracket = host.indexOf(']')
            if (endBracket > 0) {
                val afterBracket = host.substring(endBracket + 1)
                if (afterBracket.startsWith(":")) {
                    afterBracket.substring(1).toIntOrNull()?.takeIf { it in 1..65535 }?.let { port = it }
                }
                host = host.substring(0, endBracket + 1)
            }
        } else {
            val colonIdx = host.lastIndexOf(':')
            if (colonIdx > 0) {
                val parsed = host.substring(colonIdx + 1).toIntOrNull()
                if (parsed != null && parsed in 1..65535) {
                    port = parsed
                    host = host.substring(0, colonIdx)
                }
            }
        }
        host = host.trim()
        require(host.isNotBlank()) { "Emby 服务器主机不能为空" }

        val mergedPath = pathFromHost.ifBlank { basePathInput }
        val normalizedPath = normalizeBasePath(mergedPath)

        return EmbyEndpoint(
            scheme = scheme,
            host = host,
            port = port,
            basePath = normalizedPath
        )
    }

    fun normalizeBasePath(raw: String): String {
        val trimmed = raw.trim().replace('\\', '/').trim('/')
        return if (trimmed.isEmpty()) "" else "/$trimmed"
    }

    fun baseUrl(endpoint: EmbyEndpoint): String {
        val defaultPort = if (endpoint.scheme == "https") 443 else 80
        val portSuffix = if (endpoint.port == defaultPort) "" else ":${endpoint.port}"
        return "${endpoint.scheme}://${endpoint.host}$portSuffix${endpoint.basePath}"
    }

    fun buildApiUrl(
        endpoint: EmbyEndpoint,
        apiPath: String,
        query: Map<String, String> = emptyMap()
    ): String {
        val cleanPath = apiPath.trimStart('/')
        val base = baseUrl(endpoint)
        val urlBase = "$base/$cleanPath"
        if (query.isEmpty()) return urlBase
        val qs = query.entries
            .filter { it.key.isNotBlank() && it.value.isNotEmpty() }
            .joinToString("&") { (k, v) ->
                "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
            }
        return if (qs.isEmpty()) urlBase else "$urlBase?$qs"
    }

    /**
     * Builds a token-free Emby image URL so tokens never appear in logs, Coil cache keys, or screenshots.
     * Authentication is injected exclusively via HTTP headers in OkHttp interceptors.
     */
    fun buildImageUrl(
        endpoint: EmbyEndpoint,
        itemId: String,
        imageType: String,
        tag: String = "",
        maxWidth: Int = 0
    ): String {
        val encItem = URLEncoder.encode(itemId.trim(), "UTF-8")
        val encType = URLEncoder.encode(imageType.trim(), "UTF-8")
        val q = LinkedHashMap<String, String>()
        if (tag.isNotBlank()) q["tag"] = tag.trim()
        if (maxWidth > 0) q["maxWidth"] = maxWidth.toString()
        return buildApiUrl(endpoint, "Items/$encItem/Images/$encType", q)
    }

    fun buildPlayedItemUrl(
        endpoint: EmbyEndpoint,
        userId: String,
        embyItemId: String
    ): String {
        val encUser = URLEncoder.encode(userId.trim(), "UTF-8")
        val encItem = URLEncoder.encode(embyItemId.trim(), "UTF-8")
        return buildApiUrl(endpoint, "Users/$encUser/PlayedItems/$encItem")
    }

    fun containsSensitiveToken(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        return lower.contains("api_key=") ||
            lower.contains("x-emby-token=") ||
            lower.contains("x-mediabrowser-token=") ||
            lower.contains("token=")
    }

    fun buildAuthorizationHeader(deviceId: String, token: String? = null): String {
        val safeDevice = deviceId.ifBlank { "qb-android-tv" }
        val base = "MediaBrowser Client=\"Qplayer\", Device=\"Android TV\", DeviceId=\"$safeDevice\", Version=\"${BuildConfig.VERSION_NAME}\""
        return if (!token.isNullOrBlank()) "$base, Token=\"$token\"" else base
    }

    fun ticksToMs(ticks: Long): Long = ticks / 10_000L

    fun msToTicks(ms: Long): Long = ms * 10_000L

    /** Checks whether [requestUrl] matches [endpoint]'s exact scheme, host, port, and basePath prefix. */
    fun isSameOriginAndBasePath(requestUrl: String, endpoint: EmbyEndpoint): Boolean {
        val uri = runCatching { URI(requestUrl) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        val host = uri.host?.lowercase(Locale.US) ?: return false
        if (scheme != endpoint.scheme.lowercase(Locale.US)) return false
        if (host != endpoint.host.lowercase(Locale.US)) return false
        val effectivePort = if (uri.port > 0) uri.port else if (scheme == "https") 443 else 80
        val epPort = if (endpoint.port > 0) endpoint.port else if (endpoint.scheme == "https") 443 else 80
        if (effectivePort != epPort) return false
        if (endpoint.basePath.isNotEmpty()) {
            val reqPath = uri.rawPath.orEmpty()
            if (reqPath != endpoint.basePath && !reqPath.startsWith(endpoint.basePath + "/")) {
                return false
            }
        }
        return true
    }

    /** Removes sensitive token query params (`api_key`, `X-Emby-Token`, `X-MediaBrowser-Token`, `token`). */
    fun stripSensitiveQueryParams(url: String): String {
        val hashIdx = url.indexOf('#')
        val fragment = if (hashIdx >= 0) url.substring(hashIdx) else ""
        val noHash = if (hashIdx >= 0) url.substring(0, hashIdx) else url
        val qIdx = noHash.indexOf('?')
        if (qIdx < 0) return url
        val base = noHash.substring(0, qIdx)
        val query = noHash.substring(qIdx + 1)
        val blocked = setOf("api_key", "x-emby-token", "x-mediabrowser-token", "token")
        val kept = query.split('&').filter { pair ->
            if (pair.isBlank()) return@filter false
            val key = pair.substringBefore('=').lowercase(Locale.US)
            key !in blocked
        }
        return if (kept.isEmpty()) base + fragment else "$base?${kept.joinToString("&")}$fragment"
    }

    /** Resolves an Emby-returned relative or absolute URL against [endpoint] and strips any token query params. */
    fun resolveRelativeOrAbsoluteUrl(endpoint: EmbyEndpoint, rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return stripSensitiveQueryParams(trimmed)
        }
        val defaultPort = if (endpoint.scheme == "https") 443 else 80
        val portSuffix = if (endpoint.port == defaultPort) "" else ":${endpoint.port}"
        val origin = "${endpoint.scheme}://${endpoint.host}$portSuffix"
        val cleanRel = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        val full = if (endpoint.basePath.isNotEmpty() &&
            (cleanRel.equals(endpoint.basePath, ignoreCase = true) ||
                cleanRel.startsWith(endpoint.basePath + "/", ignoreCase = true))
        ) {
            origin + cleanRel
        } else {
            origin + endpoint.basePath + cleanRel
        }
        return stripSensitiveQueryParams(full)
    }

    fun subtitleCacheKey(provider: String, url: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$provider|$url".toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "emby_${hex.take(24)}"
    }
}

/**
 * Pure Kotlin planner turning Emby `/Items/{id}/PlaybackInfo` JSON into Direct Play variants (first),
 * HLS transcode fallback variants, and text-deliverable Emby server subtitles.
 */
object EmbyPlaybackPlanner {

    private const val MAX_DIRECT_BITRATE = 200_000_000
    private const val DIRECT_VIDEO_CONTAINERS =
        "mkv,mp4,m4v,mov,ts,m2ts,mts,webm,avi,flv,wmv,asf,mpg,mpeg,vob,ogv,3gp"
    private const val DIRECT_VIDEO_CODECS =
        "h264,hevc,h265,vp9,vp8,av1,mpeg4,mpeg2video,vc1,mjpeg,dvhe,dvh1"
    private const val DIRECT_AUDIO_CODECS =
        "aac,mp3,ac3,eac3,dts,dca,truehd,flac,opus,vorbis,pcm,pcm_s16le,pcm_s24le,pcm_s32le,alac,mlp,mp2"
    private const val DIRECT_AUDIO_CONTAINERS =
        "mp3,aac,m4a,flac,opus,ogg,wav,alac,ac3,eac3,dts"

    private val EMBED_SUBTITLE_FORMATS = listOf(
        "srt", "subrip", "ass", "ssa", "vtt", "webvtt",
        "pgssub", "dvdsub", "dvbsub", "mov_text", "tx3g", "sup", "eia_608", "eia_708"
    )
    private val EXTERNAL_SUBTITLE_FORMATS = listOf(
        "srt", "subrip", "vtt", "webvtt", "ass", "ssa"
    )

    /**
     * Builds a complete Emby `PlaybackInfo` POST body with explicit Direct Play containers/codecs
     * and embedded+external subtitle capabilities so Emby 4.7/4.8+ servers and reverse proxies
     * prefer Direct Play instead of forcing unnecessary HLS transcoding.
     */
    fun buildPlaybackInfoRequestBody(userId: String): String {
        val subtitleProfiles = JSONArray().apply {
            for (fmt in EMBED_SUBTITLE_FORMATS) {
                put(JSONObject().put("Format", fmt).put("Method", "Embed"))
            }
            for (fmt in EXTERNAL_SUBTITLE_FORMATS) {
                put(JSONObject().put("Format", fmt).put("Method", "External"))
            }
        }
        val deviceProfile = JSONObject().apply {
            put("Name", "Qplayer Android TV")
            put("MaxStreamingBitrate", MAX_DIRECT_BITRATE)
            put("MaxStaticBitrate", MAX_DIRECT_BITRATE)
            put("MusicStreamingTranscodingBitrate", 384_000)
            put(
                "DirectPlayProfiles",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("Container", DIRECT_VIDEO_CONTAINERS)
                            .put("Type", "Video")
                            .put("VideoCodec", DIRECT_VIDEO_CODECS)
                            .put("AudioCodec", DIRECT_AUDIO_CODECS)
                    )
                    .put(
                        JSONObject()
                            .put("Container", DIRECT_AUDIO_CONTAINERS)
                            .put("Type", "Audio")
                    )
            )
            put(
                "TranscodingProfiles",
                JSONArray().put(
                    JSONObject()
                        .put("Container", "ts")
                        .put("Type", "Video")
                        .put("VideoCodec", "h264")
                        .put("AudioCodec", "aac")
                        .put("Protocol", "hls")
                        .put("MaxAudioChannels", "2")
                        .put("CopyTimestamps", true)
                )
            )
            put("SubtitleProfiles", subtitleProfiles)
        }
        return JSONObject().apply {
            if (userId.isNotBlank()) put("UserId", userId)
            put("MaxStreamingBitrate", MAX_DIRECT_BITRATE)
            put("EnableDirectPlay", true)
            put("EnableDirectStream", true)
            put("EnableTranscoding", true)
            put("AllowVideoStreamCopy", true)
            put("AllowAudioStreamCopy", true)
            put("AutoOpenLiveStream", true)
            put("IsPlayback", true)
            put("DeviceProfile", deviceProfile)
        }.toString()
    }

    fun buildPlaybackPlan(
        jsonStr: String,
        recordId: String,
        embyItemId: String,
        endpoint: EmbyEndpoint,
        deviceId: String
    ): EmbyPlaybackPlan {
        val root = JSONObject(jsonStr)
        val playSessionId = root.optString("PlaySessionId", "").trim()
        val sources = root.optJSONArray("MediaSources") ?: JSONArray()
        val srcId = embySourceId(recordId)

        val directVariants = ArrayList<VideoVariant>()
        val transcodeVariants = ArrayList<VideoVariant>()
        val subtitles = ArrayList<SubtitleTrack>()
        val seenSubUrls = HashSet<String>()
        val diagItems = ArrayList<String>()

        for (idx in 0 until sources.length()) {
            val ms = sources.optJSONObject(idx) ?: continue
            val msId = ms.optString("Id", embyItemId).ifBlank { embyItemId }
            val container = ms.optString("Container", "").substringBefore(',').trim()
            val size = ms.optLong("Size", 0L).coerceAtLeast(0L)
            val bitrate = ms.optLong("Bitrate", 0L).coerceAtLeast(0L)
            val msName = ms.optString("Name", "").trim()
            val streams = ms.optJSONArray("MediaStreams") ?: JSONArray()

            var width = 0
            var height = 0
            var vCodec = ""
            var aCodec = ""
            var isHdr = false
            for (s in 0 until streams.length()) {
                val st = streams.optJSONObject(s) ?: continue
                when (st.optString("Type", "").lowercase(Locale.US)) {
                    "video" -> {
                        if (width == 0) width = st.optInt("Width", 0)
                        if (height == 0) height = st.optInt("Height", 0)
                        if (vCodec.isBlank()) vCodec = st.optString("Codec", "").trim()
                        val vr = st.optString("VideoRange", "")
                        val vrt = st.optString("VideoRangeType", "")
                        if (vr.contains("HDR", true) || vrt.contains("HDR", true) ||
                            vrt.contains("DOVI", true) || vrt.contains("Dolby", true)
                        ) {
                            isHdr = true
                        }
                    }
                    "audio" -> {
                        if (aCodec.isBlank()) aCodec = st.optString("Codec", "").trim()
                    }
                    "subtitle" -> {
                        val rawCodec = st.optString("Codec", "").trim().lowercase(Locale.US)
                        val mappedExt = when (rawCodec) {
                            "srt", "subrip" -> "srt"
                            "vtt", "webvtt" -> "vtt"
                            "ass" -> "ass"
                            "ssa" -> "ssa"
                            else -> null
                        } ?: continue
                        val streamIndex = st.optInt("Index", -1)
                        val deliveryUrl = st.optString("DeliveryUrl", "").trim()
                        val subUrl = when {
                            deliveryUrl.isNotBlank() ->
                                EmbyUrlHelper.resolveRelativeOrAbsoluteUrl(endpoint, deliveryUrl)
                            streamIndex >= 0 ->
                                EmbyUrlHelper.buildApiUrl(
                                    endpoint,
                                    "Videos/$embyItemId/$msId/Subtitles/$streamIndex/Stream.$mappedExt"
                                )
                            else -> ""
                        }
                        if (subUrl.isNotBlank() && seenSubUrls.add(subUrl)) {
                            val titlePart = st.optString("DisplayTitle", "").trim()
                                .ifBlank { st.optString("Title", "").trim() }
                                .ifBlank { st.optString("Language", "").trim().uppercase(Locale.US) }
                                .ifBlank { "字幕 ${streamIndex.coerceAtLeast(1)}" }
                            val subName = if (titlePart.endsWith(".$mappedExt", ignoreCase = true)) titlePart else "$titlePart.$mappedExt"
                            subtitles.add(
                                SubtitleTrack(
                                    fid = subUrl,
                                    name = subName,
                                    ext = mappedExt,
                                    provider = srcId
                                )
                            )
                        }
                    }
                }
            }

            val resTag = when {
                width >= 3600 -> if (isHdr) "4K HDR" else "4K"
                width >= 2400 -> if (isHdr) "2K HDR" else "2K"
                width >= 1800 -> "1080P"
                width >= 1100 -> "720P"
                else -> ""
            }
            val shortTag = when {
                width >= 3600 -> "4K"
                width >= 2400 -> "2K"
                width >= 1800 -> "1080P"
                width >= 1100 -> "720P"
                else -> "原画"
            }
            val versionName = msName.ifBlank { resTag }.ifBlank { "版本 ${idx + 1}" }

            val supportsDirectPlay = ms.optBoolean("SupportsDirectPlay", true)
            val supportsDirectStream = ms.optBoolean("SupportsDirectStream", true)
            val directStreamRaw = ms.optString("DirectStreamUrl", "").trim()
            val transcodeRaw = ms.optString("TranscodingUrl", "").trim()
            val supportsTranscode = ms.optBoolean("SupportsTranscoding", true)
            val tcReason = extractQueryParam(transcodeRaw, "TranscodeReasons")
            diagItems.add(
                "ms#$idx(c=$container,v=$vCodec,a=$aCodec,${width}x${height},hdr=$isHdr," +
                    "dp=$supportsDirectPlay,ds=$supportsDirectStream,tc=$supportsTranscode," +
                    "hasDirectUrl=${directStreamRaw.isNotBlank()},hasTcUrl=${transcodeRaw.isNotBlank()}" +
                    "${if (tcReason.isNotBlank()) ",tcReason=$tcReason" else ""})"
            )

            if (supportsDirectPlay || supportsDirectStream || directStreamRaw.isNotBlank()) {
                val directUrl = if (directStreamRaw.isNotBlank()) {
                    EmbyUrlHelper.resolveRelativeOrAbsoluteUrl(endpoint, directStreamRaw)
                } else {
                    EmbyUrlHelper.buildApiUrl(
                        endpoint = endpoint,
                        apiPath = "Videos/$embyItemId/stream",
                        query = linkedMapOf(
                            "Static" to "true",
                            "MediaSourceId" to msId,
                            "DeviceId" to deviceId
                        )
                    )
                }
                directVariants.add(
                    VideoVariant(
                        resolution = if (idx == 0) "original" else "emby_v$idx",
                        url = directUrl,
                        width = width,
                        height = height,
                        size = size,
                        format = container,
                        codec = vCodec,
                        audioCodec = aCodec,
                        bitrate = bitrate,
                        customLabel = if (sources.length() > 1) "原画直连 · $versionName" else "原画直连",
                        customBadge = shortTag,
                        mediaSourceId = msId,
                        isTranscode = false
                    )
                )
            }

            if (transcodeRaw.isNotBlank() || supportsTranscode) {
                val hlsUrl = if (transcodeRaw.isNotBlank()) {
                    EmbyUrlHelper.resolveRelativeOrAbsoluteUrl(endpoint, transcodeRaw)
                } else {
                    EmbyUrlHelper.buildApiUrl(
                        endpoint = endpoint,
                        apiPath = "Videos/$embyItemId/master.m3u8",
                        query = linkedMapOf(
                            "MediaSourceId" to msId,
                            "DeviceId" to deviceId,
                            "PlaySessionId" to playSessionId,
                            "VideoCodec" to "h264",
                            "AudioCodec" to "aac",
                            "TranscodingMaxAudioChannels" to "2",
                            "SegmentContainer" to "ts"
                        )
                    )
                }
                transcodeVariants.add(
                    VideoVariant(
                        resolution = if (idx == 0) "hls_fallback" else "hls_v$idx",
                        url = hlsUrl,
                        width = width,
                        height = height,
                        format = "m3u8",
                        codec = "h264",
                        audioCodec = "aac",
                        customLabel = if (sources.length() > 1) "HLS 转码 · $versionName" else "HLS 转码回退",
                        customBadge = "转码",
                        mediaSourceId = msId,
                        isTranscode = true
                    )
                )

                // For high-spec (>1080p) or HDR/DV sources, append a guaranteed-safe 1080p H.264 8-bit
                // SDR HLS tier so Level 3 can step down cleanly if primary HLS still fails TV hardware decode.
                val needsSafe1080pTier = width > 1920 || height > 1088 || isHdr
                if (needsSafe1080pTier) {
                    val safeHlsUrl = EmbyUrlHelper.buildApiUrl(
                        endpoint = endpoint,
                        apiPath = "Videos/$embyItemId/master.m3u8",
                        query = linkedMapOf(
                            "MediaSourceId" to msId,
                            "DeviceId" to deviceId,
                            "PlaySessionId" to playSessionId,
                            "VideoCodec" to "h264",
                            "AudioCodec" to "aac",
                            "MaxWidth" to "1920",
                            "MaxHeight" to "1080",
                            "VideoBitrate" to "12000000",
                            "Profile" to "high",
                            "Level" to "41",
                            "MaxVideoBitDepth" to "8",
                            "TranscodingMaxAudioChannels" to "2",
                            "SegmentContainer" to "ts"
                        )
                    )
                    if (safeHlsUrl != hlsUrl) {
                        transcodeVariants.add(
                            VideoVariant(
                                resolution = if (idx == 0) "hls_safe_1080p" else "hls_safe_v$idx",
                                url = safeHlsUrl,
                                width = 1920,
                                height = 1080,
                                format = "m3u8",
                                codec = "h264",
                                audioCodec = "aac",
                                bitrate = 12_000_000L,
                                customLabel = if (sources.length() > 1) "HLS 安全转码(1080P) · $versionName" else "HLS 安全转码 · 1080P",
                                customBadge = "1080P",
                                mediaSourceId = msId,
                                isTranscode = true
                            )
                        )
                    }
                }
            }
        }

        val allVariants = (directVariants + transcodeVariants).distinctBy { it.url }
        require(allVariants.isNotEmpty()) { "Emby 服务器未返回可用的播放地址" }

        val diagSummary = "sources=${sources.length()} direct=${directVariants.size} " +
            "transcode=${transcodeVariants.size} selected=${allVariants.first().resolution} " +
            "[${diagItems.joinToString("; ")}]"

        return EmbyPlaybackPlan(
            playSessionId = playSessionId,
            streamInfo = PlayStreamInfo(
                fid = embyItemId,
                selected = allVariants.first(),
                all = allVariants,
                defaultResolution = allVariants.first().resolution,
                expiresAt = 0L
            ),
            serverSubtitles = subtitles,
            directPlayCount = directVariants.size,
            transcodeCount = transcodeVariants.size,
            diagnosticSummary = diagSummary
        )
    }

    private fun extractQueryParam(rawUrl: String, paramName: String): String {
        val qIdx = rawUrl.indexOf('?')
        if (qIdx < 0) return ""
        val query = rawUrl.substring(qIdx + 1).substringBefore('#')
        for (pair in query.split('&')) {
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            if (pair.substring(0, eq).equals(paramName, ignoreCase = true)) {
                return runCatching { java.net.URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }
                    .getOrDefault(pair.substring(eq + 1))
                    .take(120)
            }
        }
        return ""
    }
}

/**
 * Pure Kotlin parser for Emby JSON responses (Views & Items), strictly filtering music/livetv partitions.
 */
object EmbyParser {

    val EXCLUDED_COLLECTION_TYPES = setOf(
        "music",
        "livetv",
        "audiobooks",
        "books",
        "photos",
        "playlists",
        "podcasts",
        "musicvideos"
    )

    fun isSupportedView(collectionType: String): Boolean =
        collectionType.trim().lowercase(Locale.US) !in EXCLUDED_COLLECTION_TYPES

    fun parseViews(jsonStr: String): List<EmbyView> {
        if (jsonStr.isBlank()) return emptyList()
        val root = JSONObject(jsonStr)
        val arr = root.optJSONArray("Items") ?: return emptyList()
        val out = ArrayList<EmbyView>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("Id", "").trim()
            val name = o.optString("Name", "").trim()
            val colType = o.optString("CollectionType", "").trim().lowercase(Locale.US)
            if (id.isEmpty() || name.isEmpty()) continue
            if (!isSupportedView(colType)) continue
            val imgTag = o.optJSONObject("ImageTags")?.optString("Primary", "").orEmpty()
            out.add(EmbyView(id = id, name = name, collectionType = colType, imageTag = imgTag))
        }
        return out
    }

    fun parseItems(
        jsonStr: String,
        recordId: String,
        endpoint: EmbyEndpoint,
        viewId: String = "",
        includeDetail: Boolean = false
    ): List<MediaItemUi> {
        if (jsonStr.isBlank()) return emptyList()
        val root = JSONObject(jsonStr)
        val arr = root.optJSONArray("Items") ?: return emptyList()
        val srcId = embySourceId(recordId)
        val out = ArrayList<MediaItemUi>(arr.length())

        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val embyId = o.optString("Id", "").trim()
            val title = o.optString("Name", "").trim()
            if (embyId.isEmpty() || title.isEmpty()) continue

            val type = o.optString("Type", "").trim()
            val isEpisode = type.equals("Episode", ignoreCase = true)
            val isTv = type.equals("Series", ignoreCase = true)
            val seriesName = o.optString("SeriesName", "").trim()
            val epLabel = if (isEpisode) {
                val sNum = o.optInt("ParentIndexNumber", 0)
                val eNum = o.optInt("IndexNumber", 0)
                when {
                    sNum > 0 && eNum > 0 -> "S${sNum.toString().padStart(2, '0')}E${eNum.toString().padStart(2, '0')}"
                    eNum > 0 -> "第 $eNum 集"
                    else -> ""
                }
            } else ""
            val displayTitle = if (isEpisode && seriesName.isNotBlank()) seriesName else title
            val userData = o.optJSONObject("UserData")
            val playbackPositionMs = userData?.optLong("PlaybackPositionTicks", 0L)
                ?.let { if (it > 0L) EmbyUrlHelper.ticksToMs(it) else 0L } ?: 0L
            val lastPlayedAt = userData?.optString("LastPlayedDate", "")
                ?.let { parseIsoDateMs(it) } ?: 0L
            val played = userData?.optBoolean("Played", false) ?: false
            val unplayedItemCount = userData?.optInt("UnplayedItemCount", 0)?.coerceAtLeast(0) ?: 0
            val year = o.optInt("ProductionYear", 0).takeIf { it in 1900..2100 }
            val rating = o.optDouble("CommunityRating", 0.0).takeIf { !it.isNaN() && it > 0.0 } ?: 0.0
            val criticRating = o.optDouble("CriticRating", 0.0).takeIf { !it.isNaN() && it > 0.0 } ?: 0.0
            val overview = o.optString("Overview", "").trim()
            val originalTitle = o.optString("OriginalTitle", "").trim()
            val runtimeMs = o.optLong("RunTimeTicks", 0L).let { if (it > 0L) EmbyUrlHelper.ticksToMs(it) else 0L }
            val addedAt = parseIsoDateMs(o.optString("DateCreated", ""))

            val genres = buildList {
                o.optJSONArray("Genres")?.let { ga ->
                    for (g in 0 until ga.length()) {
                        val txt = ga.optString(g, "").trim()
                        if (txt.isNotEmpty()) add(txt)
                    }
                }
            }

            val directors = ArrayList<String>()
            val actors = ArrayList<String>()
            val castList = ArrayList<MediaCastUi>()
            o.optJSONArray("People")?.let { pa ->
                for (p in 0 until pa.length()) {
                    val po = pa.optJSONObject(p) ?: continue
                    val pName = po.optString("Name", "").trim()
                    if (pName.isEmpty()) continue
                    val pType = po.optString("Type", "").trim()
                    when {
                        pType.equals("Director", true) -> directors.add(pName)
                        pType.equals("Actor", true) -> {
                            actors.add(pName)
                            val pId = po.optString("Id", "").trim()
                            val pTag = po.optString("PrimaryImageTag", "").trim()
                            val avatar = if (pId.isNotEmpty() && pTag.isNotEmpty()) {
                                EmbyUrlHelper.buildImageUrl(endpoint, pId, "Primary", tag = pTag, maxWidth = 240)
                            } else ""
                            castList.add(
                                MediaCastUi(
                                    name = pName,
                                    role = po.optString("Role", "").trim(),
                                    avatarUrl = avatar
                                )
                            )
                        }
                    }
                }
            }

            val imgTags = o.optJSONObject("ImageTags")
            val primaryTag = imgTags?.optString("Primary", "").orEmpty()
            val logoTag = imgTags?.optString("Logo", "").orEmpty()
            val backdropTag = o.optJSONArray("BackdropImageTags")?.optString(0, "").orEmpty()
            val parentBackdropItemId = o.optString("ParentBackdropItemId", "").trim()
            val parentBackdropTag = o.optJSONArray("ParentBackdropImageTags")?.optString(0, "").orEmpty()
            val seriesPrimaryTag = o.optString("SeriesPrimaryImageTag", "").trim()
            val seriesId = o.optString("SeriesId", "").trim()

            val posterUrl = when {
                isEpisode && seriesId.isNotBlank() && seriesPrimaryTag.isNotBlank() ->
                    EmbyUrlHelper.buildImageUrl(endpoint, seriesId, "Primary", tag = seriesPrimaryTag, maxWidth = 600)
                primaryTag.isNotBlank() ->
                    EmbyUrlHelper.buildImageUrl(endpoint, embyId, "Primary", tag = primaryTag, maxWidth = 600)
                else -> null
            }
            val backdropUrl = when {
                // Emby Backdrop 使用原图直出（不传 maxWidth 避免服务端二次压缩/缩略图档），Hero 与详情页统一口径
                backdropTag.isNotBlank() ->
                    EmbyUrlHelper.buildImageUrl(endpoint, embyId, "Backdrop", tag = backdropTag, maxWidth = 0)
                parentBackdropItemId.isNotBlank() && parentBackdropTag.isNotBlank() ->
                    EmbyUrlHelper.buildImageUrl(endpoint, parentBackdropItemId, "Backdrop", tag = parentBackdropTag, maxWidth = 0)
                isEpisode && primaryTag.isNotBlank() ->
                    EmbyUrlHelper.buildImageUrl(endpoint, embyId, "Primary", tag = primaryTag, maxWidth = 1920)
                else -> null
            }
            val clearLogoUrl = if (logoTag.isNotBlank()) {
                EmbyUrlHelper.buildImageUrl(endpoint, embyId, "Logo", tag = logoTag, maxWidth = 900)
            } else null

            val (resLabel, isHdr) = parseResolutionAndHdr(o)
            val detail = if (includeDetail) {
                EmbyDetailParser.parseItemDetail(o).takeIf { it.hasAnyInfo }
            } else {
                null
            }

            val category = when {
                genres.any { it.contains("纪录") || it.equals("Documentary", true) } -> "documentary"
                genres.any { it.contains("动画") || it.equals("Animation", true) || it.equals("Anime", true) } -> "anime"
                isTv || isEpisode -> "tv"
                else -> "movie"
            }

            out.add(
                MediaItemUi(
                    id = "$srcId:$embyId",
                    sourceId = srcId,
                    sourceType = SourceType.EMBY,
                    title = displayTitle,
                    originalTitle = if (isEpisode && seriesName.isNotBlank() && title != seriesName) title else originalTitle,
                    year = year,
                    kind = if (isTv) "tv" else "movie",
                    category = category,
                    rating = rating,
                    criticRating = criticRating,
                    overview = overview,
                    genres = genres,
                    directors = directors,
                    actors = actors,
                    cast = castList,
                    posterModel = posterUrl,
                    backdropModel = backdropUrl,
                    clearLogoModel = clearLogoUrl,
                    resolutionLabel = resLabel,
                    isHdr = isHdr,
                    runtimeMs = runtimeMs,
                    addedAt = addedAt,
                    viewId = viewId,
                    embyItemId = embyId,
                    playbackPositionMs = playbackPositionMs,
                    lastPlayedAt = lastPlayedAt,
                    played = played,
                    unplayedItemCount = unplayedItemCount,
                    episodeLabel = epLabel,
                    localMediaItem = null,
                    embyDetail = detail
                )
            )
        }
        return out
    }

    private fun parseResolutionAndHdr(itemObj: JSONObject): Pair<String, Boolean> {
        var width = itemObj.optInt("Width", 0)
        var hdr = false
        val sources = itemObj.optJSONArray("MediaSources")
        val streams = sources?.optJSONObject(0)?.optJSONArray("MediaStreams")
            ?: itemObj.optJSONArray("MediaStreams")
        if (streams != null) {
            for (s in 0 until streams.length()) {
                val st = streams.optJSONObject(s) ?: continue
                if (!st.optString("Type", "").equals("Video", true)) continue
                width = maxOf(width, st.optInt("Width", 0))
                val vRange = st.optString("VideoRange", "")
                val vRangeType = st.optString("VideoRangeType", "")
                if (vRange.contains("HDR", true) ||
                    vRangeType.contains("HDR", true) ||
                    vRangeType.contains("DOVI", true) ||
                    vRangeType.contains("Dolby", true)
                ) {
                    hdr = true
                }
            }
        }
        val label = when {
            width >= 3600 -> "4K"
            width >= 2400 -> "2K"
            width >= 1800 -> "1080P"
            width >= 1100 -> "720P"
            else -> ""
        }
        return label to hdr
    }

    private fun parseIsoDateMs(raw: String): Long {
        if (raw.isBlank()) return 0L
        val clean = raw.trim().replace(Regex("""\.\d+"""), "")
        val patterns = listOf("yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ssX")
        for (p in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(p, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(clean)?.time
            }.getOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }
        return 0L
    }
}

class EmbyClient(private val store: AppStore) {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val pendingQueue = EmbyPendingProgressQueue(File(store.dataDir, "pending_emby_progress.json"))

    fun clearPendingProgressForServer(recordId: String) = pendingQueue.clearServer(recordId)

    fun pendingProgressCount(recordId: String? = null): Int = pendingQueue.listAll(recordId).size

    private fun deviceId(): String = SourceCredentialStore.getOrCreateEmbyDeviceId(store.appContext)

    fun findRecord(recordId: String): SourceRecord? =
        store.config.sources.firstOrNull {
            it.id == recordId && it.type.equals("emby", ignoreCase = true)
        }

    fun resolveToken(recordId: String): String =
        SourceCredentialStore.getEmbyToken(store.appContext, recordId).orEmpty()

    fun resolveEndpoint(record: SourceRecord): EmbyEndpoint =
        EmbyUrlHelper.parseEndpoint(record.host, record.port, record.sharePath)

    private fun resolveFingerprint(record: SourceRecord, overrideFp: String?): String? =
        overrideFp?.takeIf { it.isNotBlank() }
            ?: SourceCredentialStore.getCertFingerprint(store.appContext, record.id)
            ?: record.certFingerprint.takeIf { it.isNotBlank() }

    /**
     * Returns `(token, authHeader)` if [url] belongs to a configured Emby server's origin + basePath.
     * Used by OkHttp interceptors so image URLs never carry plaintext tokens.
     */
    fun resolveAuthHeadersForUrl(url: String): Pair<String, String>? {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return null
        val lowerUrl = url.lowercase(Locale.US)
        val devId = deviceId()
        for (rec in store.config.sources) {
            if (!rec.type.equals("emby", ignoreCase = true)) continue
            if (!rec.status.equals("connected", ignoreCase = true)) continue
            val ep = runCatching { resolveEndpoint(rec) }.getOrNull() ?: continue
            val prefix = (EmbyUrlHelper.baseUrl(ep) + "/").lowercase(Locale.US)
            if (!lowerUrl.startsWith(prefix)) continue
            val token = resolveToken(rec.id)
            if (token.isBlank()) continue
            return token to EmbyUrlHelper.buildAuthorizationHeader(devId, token)
        }
        return null
    }

    fun buildPinnedClient(trustedFingerprint: String? = null): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)

        if (trustedFingerprint != null || store.config.sources.any {
                it.type.equals("emby", true) && it.certFingerprint.isNotBlank()
            }
        ) {
            val tm = WebDavTlsHelper.buildPinningTrustManager(trustedFingerprint)
            val sslCtx = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf(tm), null)
            }
            builder.sslSocketFactory(sslCtx.socketFactory, tm)
            if (!trustedFingerprint.isNullOrBlank()) {
                builder.hostnameVerifier { _, _ -> true }
            }
        }
        return builder.build()
    }

    private fun executeRequest(
        client: OkHttpClient,
        req: Request
    ): Pair<Int, String> {
        try {
            client.newCall(req).execute().use { resp ->
                return resp.code to (resp.body?.string().orEmpty())
            }
        } catch (e: SSLException) {
            WebDavTlsHelper.unwrapUntrustedCert(e)?.let { throw it }
            throw e
        } catch (e: Exception) {
            WebDavTlsHelper.unwrapUntrustedCert(e)?.let { throw it }
            throw e
        }
    }

    suspend fun authenticateByName(
        record: SourceRecord,
        username: String,
        password: String,
        trustedFingerprint: String? = null
    ): EmbyAuthResult = withContext(Dispatchers.IO) {
        val cleanUser = username.trim()
        require(cleanUser.isNotBlank()) { "用户名不能为空" }
        val endpoint = resolveEndpoint(record)
        val fp = resolveFingerprint(record, trustedFingerprint)
        val client = buildPinnedClient(fp)
        val devId = deviceId()

        val req = buildEmbyAuthenticateRequest(endpoint, devId, cleanUser, password)

        val (code, body) = executeRequest(client, req)
        when (code) {
            in 200..299 -> {
                val obj = JSONObject(body)
                val token = obj.optString("AccessToken", "").trim()
                val userObj = obj.optJSONObject("User")
                val userId = userObj?.optString("Id", "").orEmpty().trim()
                val serverId = obj.optString("ServerId", "").trim()
                if (token.isEmpty() || userId.isEmpty()) {
                    throw EmbyAuthException("Emby 登录响应缺少 Token 或 UserId")
                }
                val serverName = runCatching {
                    val infoReq = Request.Builder()
                        .url(EmbyUrlHelper.buildApiUrl(endpoint, "System/Info"))
                        .header("X-Emby-Authorization", EmbyUrlHelper.buildAuthorizationHeader(devId, token))
                        .header("X-Emby-Token", token)
                        .get()
                        .build()
                    val (ic, ib) = executeRequest(client, infoReq)
                    if (ic in 200..299) JSONObject(ib).optString("ServerName", "").trim() else ""
                }.getOrDefault("")
                EmbyAuthResult(
                    accessToken = token,
                    userId = userId,
                    serverId = serverId,
                    serverName = serverName,
                    username = userObj?.optString("Name", cleanUser).orEmpty().ifBlank { cleanUser }
                )
            }
            401, 403 -> throw EmbyAuthException(embyAuthFailureMessage(code, password))
            404 -> throw Exception("未找到 Emby 接口（HTTP 404），请检查地址或反代子路径")
            else -> throw Exception("Emby 登录失败（HTTP $code）")
        }
    }

    suspend fun testConnection(recordId: String): EmbyServerInfo = withContext(Dispatchers.IO) {
        val record = findRecord(recordId) ?: throw EmbyAuthException("Emby 来源不存在或已移除")
        val token = resolveToken(record.id)
        if (token.isBlank()) throw EmbyAuthException("Emby Token 已失效，请重新登录", tokenExpired = true)
        val endpoint = resolveEndpoint(record)
        val fp = resolveFingerprint(record, null)
        val client = buildPinnedClient(fp)
        val devId = deviceId()

        val req = Request.Builder()
            .url(EmbyUrlHelper.buildApiUrl(endpoint, "System/Info"))
            .header("X-Emby-Authorization", EmbyUrlHelper.buildAuthorizationHeader(devId, token))
            .header("X-Emby-Token", token)
            .get()
            .build()

        val (code, body) = executeRequest(client, req)
        when (code) {
            in 200..299 -> {
                val obj = JSONObject(body)
                EmbyServerInfo(
                    serverId = obj.optString("Id", record.embyServerId),
                    serverName = obj.optString("ServerName", record.name),
                    version = obj.optString("Version", "")
                )
            }
            401, 403 -> throw EmbyAuthException("Emby 登录已失效（HTTP $code），请重新登录", tokenExpired = true)
            else -> throw Exception("Emby 连接失败（HTTP $code）")
        }
    }

    suspend fun fetchViews(recordId: String): List<EmbyView> = withContext(Dispatchers.IO) {
        val record = findRecord(recordId) ?: throw EmbyAuthException("Emby 来源不存在或已移除")
        val token = resolveToken(record.id)
        if (token.isBlank() || record.embyUserId.isBlank()) {
            throw EmbyAuthException("Emby 登录已失效，请重新登录", tokenExpired = true)
        }
        val endpoint = resolveEndpoint(record)
        val client = buildPinnedClient(resolveFingerprint(record, null))
        val devId = deviceId()

        val req = Request.Builder()
            .url(EmbyUrlHelper.buildApiUrl(endpoint, "Users/${record.embyUserId}/Views"))
            .header("X-Emby-Authorization", EmbyUrlHelper.buildAuthorizationHeader(devId, token))
            .header("X-Emby-Token", token)
            .get()
            .build()

        val (code, body) = executeRequest(client, req)
        when (code) {
            in 200..299 -> EmbyParser.parseViews(body)
            401, 403 -> throw EmbyAuthException("Emby 登录已失效（HTTP $code），请重新登录", tokenExpired = true)
            else -> throw Exception("获取 Emby 分区失败（HTTP $code）")
        }
    }

    suspend fun fetchViewItems(
        recordId: String,
        parentId: String,
        limit: Int = 80
    ): List<MediaItemUi> = withContext(Dispatchers.IO) {
        val record = findRecord(recordId) ?: throw EmbyAuthException("Emby 来源不存在或已移除")
        val token = resolveToken(record.id)
        if (token.isBlank() || record.embyUserId.isBlank()) {
            throw EmbyAuthException("Emby 登录已失效，请重新登录", tokenExpired = true)
        }
        val endpoint = resolveEndpoint(record)
        val client = buildPinnedClient(resolveFingerprint(record, null))
        val devId = deviceId()

        val url = EmbyUrlHelper.buildApiUrl(
            endpoint = endpoint,
            apiPath = "Users/${record.embyUserId}/Items",
            query = linkedMapOf(
                "ParentId" to parentId,
                "Recursive" to "true",
                "IncludeItemTypes" to "Movie,Series",
                "Fields" to "Overview,Genres,People,CommunityRating,CriticRating,OriginalTitle,ProductionYear,DateCreated,RunTimeTicks,UserData,MediaSources,MediaStreams,BackdropImageTags,ImageTags",
                "SortBy" to "DateCreated,SortName",
                "SortOrder" to "Descending",
                "Limit" to limit.toString()
            )
        )
        val req = Request.Builder()
            .url(url)
            .header("X-Emby-Authorization", EmbyUrlHelper.buildAuthorizationHeader(devId, token))
            .header("X-Emby-Token", token)
            .get()
            .build()

        val (code, body) = executeRequest(client, req)
        when (code) {
            in 200..299 -> EmbyParser.parseItems(body, record.id, endpoint, parentId)
            401, 403 -> throw EmbyAuthException("Emby 登录已失效（HTTP $code），请重新登录", tokenExpired = true)
            else -> throw Exception("获取 Emby 片库失败（HTTP $code）")
        }
    }

    companion object {
        /**
         * Builds an OkHttpClient whose **network** interceptor attaches Emby auth headers ONLY
         * when a request targets [endpoint]'s exact origin + basePath, and explicitly strips
         * both headers on cross-origin 302 redirects.
         */
        fun buildAuthScopedStreamingClient(
            endpoint: EmbyEndpoint,
            token: String,
            deviceId: String,
            trustedFingerprint: String? = null
        ): OkHttpClient {
            val authHeader = EmbyUrlHelper.buildAuthorizationHeader(deviceId, token)
            val builder = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .addNetworkInterceptor { chain ->
                    val req = chain.request()
                    val urlStr = req.url.toString()
                    val nextReq = if (EmbyUrlHelper.isSameOriginAndBasePath(urlStr, endpoint)) {
                        req.newBuilder()
                            .header("X-Emby-Token", token)
                            .header("X-Emby-Authorization", authHeader)
                            .build()
                    } else {
                        // Cross-origin 302 redirect (e.g. CDN / signed object storage): strip Emby auth headers!
                        req.newBuilder()
                            .removeHeader("X-Emby-Token")
                            .removeHeader("X-Emby-Authorization")
                            .build()
                    }
                    chain.proceed(nextReq)
                }
            if (!trustedFingerprint.isNullOrBlank()) {
                val tm = WebDavTlsHelper.buildPinningTrustManager(trustedFingerprint)
                val sslCtx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }
                builder.sslSocketFactory(sslCtx.socketFactory, tm)
                builder.hostnameVerifier { _, _ -> true }
            }
            return builder.build()
        }
    }

    fun buildStreamingOkHttpClient(recordId: String): OkHttpClient {
        val record = findRecord(recordId) ?: throw EmbyAuthException("Emby 来源不存在或已移除")
        val token = resolveToken(record.id)
        if (token.isBlank()) throw EmbyAuthException("Emby 登录已失效，请重新登录", tokenExpired = true)
        return buildAuthScopedStreamingClient(
            endpoint = resolveEndpoint(record),
            token = token,
            deviceId = deviceId(),
            trustedFingerprint = resolveFingerprint(record, null)
        )
    }

    suspend fun fetchItemDetail(recordId: String, embyItemId: String): MediaItemUi = withContext(Dispatchers.IO) {
        val record = findRecord(recordId) ?: throw EmbyAuthException("Emby 来源不存在或已移除")
        val token = resolveToken(record.id)
        if (token.isBlank() || record.embyUserId.isBlank()) {
            throw EmbyAuthException("Emby 登录已失效，请重新登录", tokenExpired = true)
        }
        val endpoint = resolveEndpoint(record)
        val client = buildPinnedClient(resolveFingerprint(record, null))
        val devId = deviceId()

        val url = EmbyUrlHelper.buildApiUrl(
            endpoint = endpoint,
            apiPath = "Users/${record.embyUserId}/Items/$embyItemId",
            query = linkedMapOf(
                "Fields" to "Overview,Genres,People,CommunityRating,CriticRating,OriginalTitle,ProductionYear,DateCreated,RunTimeTicks,UserData,MediaSources,MediaStreams,Chapters,Studios,Tags,PremiereDate,BackdropImageTags,ImageTags"
            )
        )
        val req = Request.Builder()
            .url(url)
            .header("X-Emby-Authorization", EmbyUrlHelper.buildAuthorizationHeader(devId, token))
            .header("X-Emby-Token", token)
            .get()
            .build()

        val (code, body) = executeRequest(client, req)
        when (code) {
            in 200..299 -> {
                val wrapped = JSONObject().put("Items", JSONArray().put(JSONObject(body))).toString()
                EmbyParser.parseItems(wrapped, record.id, endpoint, includeDetail = true).firstOrNull()
                    ?: throw Exception("未找到 Emby 影片详情")
            }
            401, 403 -> throw EmbyAuthException("Emby 登录已失效（HTTP $code），请重新登录", tokenExpired = true)
            else -> throw Exception("获取 Emby 详情失败（HTTP $code）")
        }
    }

    suspend fun fetchSeriesEpisodes(recordId: String, seriesId: String): List<EmbyEpisodeDto> = withContext(Dispatchers.IO) {
        val record = findRecord(recordId) ?: throw EmbyAuthException("Emby 来源不存在或已移除")
        val token = resolveToken(record.id)
        if (token.isBlank() || record.embyUserId.isBlank()) {
            throw EmbyAuthException("Emby 登录已失效，请重新登录", tokenExpired = true)
        }
        val endpoint = resolveEndpoint(record)
        val client = buildPinnedClient(resolveFingerprint(record, null))
        val devId = deviceId()

        val url = EmbyUrlHelper.buildApiUrl(
            endpoint = endpoint,
            apiPath = "Shows/$seriesId/Episodes",
            query = linkedMapOf(
                "UserId" to record.embyUserId,
                "Fields" to "Overview,MediaSources,MediaStreams,Chapters,ImageTags,RunTimeTicks,UserData"
            )
        )
        val req = Request.Builder()
            .url(url)
            .header("X-Emby-Authorization", EmbyUrlHelper.buildAuthorizationHeader(devId, token))
            .header("X-Emby-Token", token)
            .get()
            .build()

        val (code, body) = executeRequest(client, req)
        when (code) {
            in 200..299 -> {
                val arr = JSONObject(body).optJSONArray("Items") ?: return@withContext emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val eid = o.optString("Id", "").trim()
                        if (eid.isEmpty()) continue
                        val tag = o.optJSONObject("ImageTags")?.optString("Primary", "").orEmpty()
                        val stillUrl = if (tag.isNotBlank()) {
                            EmbyUrlHelper.buildImageUrl(endpoint, eid, "Primary", tag = tag, maxWidth = 960)
                        } else ""
                        var size = 0L
                        var width = 0
                        var hdr = false
                        val ms0 = o.optJSONArray("MediaSources")?.optJSONObject(0)
                        if (ms0 != null) {
                            size = ms0.optLong("Size", 0L).coerceAtLeast(0L)
                            val sts = ms0.optJSONArray("MediaStreams")
                            if (sts != null) {
                                for (s in 0 until sts.length()) {
                                    val st = sts.optJSONObject(s) ?: continue
                                    if (!st.optString("Type", "").equals("Video", true)) continue
                                    width = maxOf(width, st.optInt("Width", 0))
                                    val vrt = st.optString("VideoRangeType", "")
                                    val vr = st.optString("VideoRange", "")
                                    if (vr.contains("HDR", true) || vrt.contains("HDR", true) || vrt.contains("DOVI", true)) hdr = true
                                }
                            }
                        }
                        val res = when {
                            width >= 3600 -> "4K"
                            width >= 2400 -> "2K"
                            width >= 1800 -> "1080P"
                            width >= 1100 -> "720P"
                            else -> ""
                        }
                        val epSources = EmbyDetailParser.parseMediaSources(o)
                        val epChapters = EmbyDetailParser.parseChapters(o.optJSONArray("Chapters"))
                        val epPlayed = o.optJSONObject("UserData")?.optBoolean("Played", false) ?: false
                        val epSeasonId = o.optString("SeasonId", "").trim()
                        add(
                            EmbyEpisodeDto(
                                id = eid,
                                title = o.optString("Name", "第 ${o.optInt("IndexNumber", i + 1)} 集").trim(),
                                season = o.optInt("ParentIndexNumber", 1).coerceAtLeast(1),
                                episode = o.optInt("IndexNumber", i + 1).coerceAtLeast(1),
                                overview = o.optString("Overview", "").trim(),
                                runtimeMs = o.optLong("RunTimeTicks", 0L).let { if (it > 0L) EmbyUrlHelper.ticksToMs(it) else 0L },
                                stillUrl = stillUrl,
                                size = size,
                                resolutionLabel = res,
                                isHdr = hdr,
                                mediaSources = epSources,
                                chapters = epChapters,
                                played = epPlayed,
                                seasonId = epSeasonId
                            )
                        )
                    }
                }.sortedWith(compareBy({ it.season }, { it.episode }))
            }
            401, 403 -> throw EmbyAuthException("Emby 登录已失效（HTTP $code），请重新登录", tokenExpired = true)
            else -> throw Exception("获取 Emby 剧集列表失败（HTTP $code）")
        }
    }

    suspend fun fetchPlaybackPlan(recordId: String, embyItemId: String): EmbyPlaybackPlan = withContext(Dispatchers.IO) {
        val record = findRecord(recordId) ?: throw EmbyAuthException("Emby 来源不存在或已移除")
        val token = resolveToken(record.id)
        if (token.isBlank() || record.embyUserId.isBlank()) {
            throw EmbyAuthException("Emby 登录已失效，请重新登录", tokenExpired = true)
        }
        val endpoint = resolveEndpoint(record)
        val client = buildPinnedClient(resolveFingerprint(record, null))
        val devId = deviceId()

        val profileJson = EmbyPlaybackPlanner.buildPlaybackInfoRequestBody(record.embyUserId)

        val url = EmbyUrlHelper.buildApiUrl(
            endpoint = endpoint,
            apiPath = "Items/$embyItemId/PlaybackInfo",
            query = linkedMapOf(
                "UserId" to record.embyUserId,
                "IsPlayback" to "true",
                "AutoOpenLiveStream" to "true"
            )
        )
        val req = Request.Builder()
            .url(url)
            .header("X-Emby-Authorization", EmbyUrlHelper.buildAuthorizationHeader(devId, token))
            .header("X-Emby-Token", token)
            .header("Content-Type", "application/json")
            .post(profileJson.toRequestBody(jsonMediaType))
            .build()

        val (code, body) = executeRequest(client, req)
        when (code) {
            in 200..299 -> EmbyPlaybackPlanner.buildPlaybackPlan(body, record.id, embyItemId, endpoint, devId).also { plan ->
                runCatching {
                    android.util.Log.w("EmbyPlayback", "PlaybackInfo item=$embyItemId ${plan.diagnosticSummary}")
                }
            }
            401, 403 -> throw EmbyAuthException("Emby 登录已失效（HTTP $code），请重新登录", tokenExpired = true)
            else -> throw Exception("获取 Emby 播放信息失败（HTTP $code）")
        }
    }

    suspend fun downloadSubtitleToLocal(sub: SubtitleTrack): File = withContext(Dispatchers.IO) {
        if (sub.localPath.isNotBlank()) {
            val existing = File(sub.localPath)
            if (existing.exists() && existing.length() > 0L) return@withContext existing
        }
        val cacheKey = EmbyUrlHelper.subtitleCacheKey(sub.provider, sub.fid)
        store.getCachedSubtitleFile(cacheKey, sub.name)?.let { cached ->
            val raw = cached.readBytes()
            val decoded = SubtitleDecoder.decodeBytes(raw)
            if (decoded != cached.readText(Charsets.UTF_8)) {
                cached.writeText(decoded, Charsets.UTF_8)
            }
            return@withContext cached
        }
        val recordId = parseEmbyRecordId(sub.provider) ?: throw EmbyAuthException("无效的 Emby 字幕来源")
        val client = buildStreamingOkHttpClient(recordId)
        val req = Request.Builder().url(sub.fid).get().build()
        val bytes = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw Exception("下载 Emby 字幕失败（HTTP ${resp.code}）")
            resp.body?.bytes() ?: ByteArray(0)
        }
        store.saveSubtitleUtf8(cacheKey, sub.name, bytes)
    }

    private suspend fun executeRequestCancellable(
        client: OkHttpClient,
        req: Request
    ): Pair<Int, String> = suspendCancellableCoroutine { cont ->
        val call = client.newCall(req)
        cont.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isActive) return
                val unwrapped = WebDavTlsHelper.unwrapUntrustedCert(e)
                cont.resumeWithException(unwrapped ?: e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    if (!cont.isActive) return
                    val body = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                    cont.resume(resp.code to body)
                }
            }
        })
    }

    private fun buildPlaybackReportJson(
        embyItemId: String,
        mediaSourceId: String,
        playSessionId: String,
        positionTicks: Long,
        isPaused: Boolean? = null
    ): String = JSONObject().apply {
        put("ItemId", embyItemId)
        if (mediaSourceId.isNotBlank()) put("MediaSourceId", mediaSourceId)
        if (playSessionId.isNotBlank()) put("PlaySessionId", playSessionId)
        put("PositionTicks", positionTicks.coerceAtLeast(0L))
        if (isPaused != null) put("IsPaused", isPaused)
        put("CanSeek", true)
    }.toString()

    suspend fun setItemPlayed(
        recordId: String,
        embyItemId: String,
        played: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        val record = findRecord(recordId) ?: return@withContext false
        val token = resolveToken(record.id)
        if (token.isBlank() || record.embyUserId.isBlank() || embyItemId.isBlank()) return@withContext false
        val endpoint = runCatching { resolveEndpoint(record) }.getOrNull() ?: return@withContext false
        val client = buildPinnedClient(resolveFingerprint(record, null))
        val devId = deviceId()
        val url = EmbyUrlHelper.buildPlayedItemUrl(endpoint, record.embyUserId, embyItemId)
        val reqBuilder = Request.Builder()
            .url(url)
            .header("X-Emby-Authorization", EmbyUrlHelper.buildAuthorizationHeader(devId, token))
            .header("X-Emby-Token", token)
        val req = if (played) {
            reqBuilder.post("".toRequestBody(jsonMediaType)).build()
        } else {
            reqBuilder.delete().build()
        }
        runCatching { executeRequest(client, req).first in 200..299 }.getOrDefault(false)
    }

    suspend fun reportPlaybackStart(
        recordId: String,
        embyItemId: String,
        mediaSourceId: String,
        playSessionId: String,
        positionMs: Long
    ): Boolean = withContext(Dispatchers.IO) {
        val record = findRecord(recordId) ?: return@withContext false
        val token = resolveToken(record.id)
        if (token.isBlank()) return@withContext false
        val endpoint = runCatching { resolveEndpoint(record) }.getOrNull() ?: return@withContext false
        val client = buildPinnedClient(resolveFingerprint(record, null))
        val devId = deviceId()
        val body = buildPlaybackReportJson(
            embyItemId = embyItemId,
            mediaSourceId = mediaSourceId,
            playSessionId = playSessionId,
            positionTicks = EmbyUrlHelper.msToTicks(positionMs.coerceAtLeast(0L)),
            isPaused = false
        )
        val req = Request.Builder()
            .url(EmbyUrlHelper.buildApiUrl(endpoint, "Sessions/Playing"))
            .header("X-Emby-Authorization", EmbyUrlHelper.buildAuthorizationHeader(devId, token))
            .header("X-Emby-Token", token)
            .header("Content-Type", "application/json")
            .post(body.toRequestBody(jsonMediaType))
            .build()
        runCatching { executeRequest(client, req).first in 200..299 }.getOrDefault(false)
    }

    suspend fun reportPlaybackProgress(
        recordId: String,
        embyItemId: String,
        mediaSourceId: String,
        playSessionId: String,
        positionMs: Long,
        isPaused: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        val record = findRecord(recordId) ?: return@withContext false
        val token = resolveToken(record.id)
        if (token.isBlank()) return@withContext false
        val endpoint = runCatching { resolveEndpoint(record) }.getOrNull() ?: return@withContext false
        val client = buildPinnedClient(resolveFingerprint(record, null))
        val devId = deviceId()
        val body = buildPlaybackReportJson(
            embyItemId = embyItemId,
            mediaSourceId = mediaSourceId,
            playSessionId = playSessionId,
            positionTicks = EmbyUrlHelper.msToTicks(positionMs.coerceAtLeast(0L)),
            isPaused = isPaused
        )
        val req = Request.Builder()
            .url(EmbyUrlHelper.buildApiUrl(endpoint, "Sessions/Playing/Progress"))
            .header("X-Emby-Authorization", EmbyUrlHelper.buildAuthorizationHeader(devId, token))
            .header("X-Emby-Token", token)
            .header("Content-Type", "application/json")
            .post(body.toRequestBody(jsonMediaType))
            .build()
        runCatching { executeRequest(client, req).first in 200..299 }.getOrDefault(false)
    }

    suspend fun reportPlaybackStopped(
        recordId: String,
        embyItemId: String,
        mediaSourceId: String,
        playSessionId: String,
        positionMs: Long
    ): Boolean = withContext(Dispatchers.IO) {
        val ticks = EmbyUrlHelper.msToTicks(positionMs.coerceAtLeast(0L))
        val queued = PendingEmbyProgressReport(
            recordId = recordId,
            embyItemId = embyItemId,
            mediaSourceId = mediaSourceId,
            playSessionId = playSessionId,
            positionTicks = ticks,
            isPaused = true,
            eventType = "stopped",
            updatedAt = System.currentTimeMillis()
        )
        val record = findRecord(recordId) ?: return@withContext false
        val token = resolveToken(record.id)
        if (token.isBlank()) return@withContext false
        val endpoint = runCatching { resolveEndpoint(record) }.getOrNull() ?: run {
            pendingQueue.enqueueOrReplace(queued)
            return@withContext false
        }
        val client = buildPinnedClient(resolveFingerprint(record, null))
        val devId = deviceId()
        val body = buildPlaybackReportJson(
            embyItemId = embyItemId,
            mediaSourceId = mediaSourceId,
            playSessionId = playSessionId,
            positionTicks = ticks
        )
        val req = Request.Builder()
            .url(EmbyUrlHelper.buildApiUrl(endpoint, "Sessions/Playing/Stopped"))
            .header("X-Emby-Authorization", EmbyUrlHelper.buildAuthorizationHeader(devId, token))
            .header("X-Emby-Token", token)
            .header("Content-Type", "application/json")
            .post(body.toRequestBody(jsonMediaType))
            .build()
        try {
            val (code, _) = executeRequest(client, req)
            when (code) {
                in 200..299 -> {
                    pendingQueue.remove(recordId, embyItemId)
                    true
                }
                401, 403 -> false // auth expired — do not loop retry stale token
                else -> {
                    pendingQueue.enqueueOrReplace(queued)
                    false
                }
            }
        } catch (_: Exception) {
            pendingQueue.enqueueOrReplace(queued)
            false
        }
    }

    suspend fun flushPendingProgress(recordId: String? = null): Int = withContext(Dispatchers.IO) {
        val pending = pendingQueue.listAll(recordId)
        if (pending.isEmpty()) return@withContext 0
        var flushed = 0
        for (report in pending) {
            val rec = findRecord(report.recordId) ?: run {
                pendingQueue.remove(report.recordId, report.embyItemId)
                continue
            }
            val token = resolveToken(rec.id)
            if (token.isBlank()) continue
            val ep = runCatching { resolveEndpoint(rec) }.getOrNull() ?: continue
            val client = buildPinnedClient(resolveFingerprint(rec, null))
            val devId = deviceId()
            val body = buildPlaybackReportJson(
                embyItemId = report.embyItemId,
                mediaSourceId = report.mediaSourceId,
                playSessionId = report.playSessionId,
                positionTicks = report.positionTicks
            )
            val req = Request.Builder()
                .url(EmbyUrlHelper.buildApiUrl(ep, "Sessions/Playing/Stopped"))
                .header("X-Emby-Authorization", EmbyUrlHelper.buildAuthorizationHeader(devId, token))
                .header("X-Emby-Token", token)
                .header("Content-Type", "application/json")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            val code = runCatching { executeRequest(client, req).first }.getOrDefault(0)
            if (code in 200..299) {
                pendingQueue.remove(report.recordId, report.embyItemId)
                flushed++
            }
        }
        flushed
    }

    suspend fun fetchResumeItems(
        recordId: String,
        limit: Int = 20
    ): List<EmbyResumeEntry> = withContext(Dispatchers.IO) {
        val record = findRecord(recordId) ?: throw EmbyAuthException("Emby 来源不存在或已移除")
        val token = resolveToken(record.id)
        if (token.isBlank() || record.embyUserId.isBlank()) {
            throw EmbyAuthException("Emby 登录已失效，请重新登录", tokenExpired = true)
        }
        val endpoint = resolveEndpoint(record)
        val client = buildPinnedClient(resolveFingerprint(record, null))
        val devId = deviceId()
        val url = EmbyUrlHelper.buildApiUrl(
            endpoint = endpoint,
            apiPath = "Users/${record.embyUserId}/Items/Resume",
            query = linkedMapOf(
                "Recursive" to "true",
                "MediaTypes" to "Video",
                "Fields" to "Overview,Genres,People,CommunityRating,CriticRating,OriginalTitle,ProductionYear,DateCreated,RunTimeTicks,UserData,MediaSources,MediaStreams,BackdropImageTags,ImageTags",
                "Limit" to limit.toString()
            )
        )
        val req = Request.Builder()
            .url(url)
            .header("X-Emby-Authorization", EmbyUrlHelper.buildAuthorizationHeader(devId, token))
            .header("X-Emby-Token", token)
            .get()
            .build()
        val (code, body) = executeRequest(client, req)
        when (code) {
            in 200..299 -> {
                EmbyParser.parseItems(body, record.id, endpoint).mapNotNull { item ->
                    if (!EmbyProgressReconciler.isResumable(item.playbackPositionMs, item.runtimeMs)) {
                        null
                    } else {
                        EmbyResumeEntry(
                            item = item,
                            positionMs = item.playbackPositionMs,
                            durationMs = item.runtimeMs,
                            updatedAt = item.lastPlayedAt.takeIf { it > 0L } ?: item.addedAt,
                            episodeLabel = item.episodeLabel
                        )
                    }
                }
            }
            401, 403 -> throw EmbyAuthException("Emby 登录已失效（HTTP $code），请重新登录", tokenExpired = true)
            else -> throw Exception("获取 Emby 最近播放失败（HTTP $code）")
        }
    }

    suspend fun searchItems(
        recordId: String,
        query: String,
        limit: Int = 24
    ): List<MediaItemUi> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val record = findRecord(recordId) ?: throw EmbyAuthException("Emby 来源不存在或已移除")
        val token = resolveToken(record.id)
        if (token.isBlank() || record.embyUserId.isBlank()) {
            throw EmbyAuthException("Emby 登录已失效，请重新登录", tokenExpired = true)
        }
        val endpoint = resolveEndpoint(record)
        val client = buildPinnedClient(resolveFingerprint(record, null))
        val devId = deviceId()
        val url = EmbyUrlHelper.buildApiUrl(
            endpoint = endpoint,
            apiPath = "Users/${record.embyUserId}/Items",
            query = linkedMapOf(
                "SearchTerm" to clean,
                "Recursive" to "true",
                "IncludeItemTypes" to "Movie,Series",
                "Fields" to "Overview,Genres,People,CommunityRating,CriticRating,OriginalTitle,ProductionYear,DateCreated,RunTimeTicks,UserData,MediaSources,MediaStreams,BackdropImageTags,ImageTags",
                "Limit" to limit.toString()
            )
        )
        val req = Request.Builder()
            .url(url)
            .header("X-Emby-Authorization", EmbyUrlHelper.buildAuthorizationHeader(devId, token))
            .header("X-Emby-Token", token)
            .get()
            .build()
        val (code, body) = executeRequestCancellable(client, req)
        when (code) {
            in 200..299 -> EmbyParser.parseItems(body, record.id, endpoint)
            401, 403 -> throw EmbyAuthException("Emby 登录已失效（HTTP $code），请重新登录", tokenExpired = true)
            else -> throw Exception("搜索 Emby 失败（HTTP $code）")
        }
    }
}

internal fun embyAuthFailureMessage(httpCode: Int, password: String): String =
    if (password.isEmpty()) "认证失败：该用户可能设有密码，请填写后重试"
    else "Emby 认证失败（HTTP $httpCode），请检查用户名或密码"

internal fun buildEmbyAuthenticateRequest(
    endpoint: EmbyEndpoint,
    deviceId: String,
    username: String,
    password: String
): Request {
    val bodyJson = JSONObject().apply {
        put("Username", username.trim())
        put("Pw", password)
    }.toString()
    return Request.Builder()
        .url(EmbyUrlHelper.buildApiUrl(endpoint, "Users/AuthenticateByName"))
        .header("X-Emby-Authorization", EmbyUrlHelper.buildAuthorizationHeader(deviceId))
        .header("Content-Type", "application/json")
        .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
        .build()
}
