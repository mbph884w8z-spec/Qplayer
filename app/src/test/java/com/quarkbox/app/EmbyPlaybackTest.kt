package com.quarkbox.app

import com.quarkbox.app.data.EmbyClient
import com.quarkbox.app.data.EmbyPlaybackPlanner
import com.quarkbox.app.data.EmbyUrlHelper
import com.quarkbox.app.data.MediaItemUi
import com.quarkbox.app.data.ScrapingGuard
import com.quarkbox.app.data.SourceType
import com.quarkbox.app.data.embySourceId
import com.quarkbox.app.data.toReadOnlyDetailMediaItem
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference

class EmbyPlaybackTest {

    @Test
    fun playbackPlanner_buildsMultiVersionDirectPlayFirstThenHlsAndSubtitles() {
        val ep = EmbyUrlHelper.parseEndpoint("https://emby.local:8443/emby")
        val json = """
            {
              "PlaySessionId": "sess-123",
              "MediaSources": [
                {
                  "Id": "ms-4k",
                  "Name": "4K HDR Remux",
                  "Container": "mkv",
                  "Size": 22000000000,
                  "Bitrate": 45000000,
                  "SupportsDirectPlay": true,
                  "SupportsDirectStream": true,
                  "SupportsTranscoding": true,
                  "TranscodingUrl": "/emby/Videos/m1/master.m3u8?MediaSourceId=ms-4k&api_key=LEAKED&VideoCodec=h264",
                  "MediaStreams": [
                    {"Type": "Video", "Width": 3840, "Height": 2160, "Codec": "hevc", "VideoRangeType": "HDR10"},
                    {"Type": "Audio", "Codec": "truehd"},
                    {"Type": "Subtitle", "Index": 2, "Codec": "subrip", "DisplayTitle": "简体中文", "Language": "chi", "DeliveryUrl": "/emby/Videos/m1/ms-4k/Subtitles/2/Stream.srt?api_key=LEAKED"},
                    {"Type": "Subtitle", "Index": 3, "Codec": "ass", "DisplayTitle": "中英双语", "Language": "zh"},
                    {"Type": "Subtitle", "Index": 4, "Codec": "pgssub", "DisplayTitle": "PGS Bitmap"}
                  ]
                },
                {
                  "Id": "ms-1080",
                  "Name": "1080P WebDL",
                  "Container": "mp4",
                  "Size": 4500000000,
                  "SupportsDirectPlay": true,
                  "SupportsTranscoding": true,
                  "MediaStreams": [
                    {"Type": "Video", "Width": 1920, "Height": 1080, "Codec": "h264"},
                    {"Type": "Audio", "Codec": "aac"},
                    {"Type": "Subtitle", "Index": 1, "Codec": "webvtt", "DisplayTitle": "English", "Language": "eng"}
                  ]
                }
              ]
            }
        """.trimIndent()

        val plan = EmbyPlaybackPlanner.buildPlaybackPlan(json, "recA", "m1", ep, "dev-01")
        assertEquals("sess-123", plan.playSessionId)
        assertEquals(2, plan.directPlayCount)
        assertEquals(3, plan.transcodeCount) // primary HLS (4K HDR) + safe 1080P H.264 8-bit HLS + primary HLS (1080P)

        val all = plan.streamInfo.all
        assertEquals(5, all.size)

        // Direct Play versions MUST come first with Static=true, MediaSourceId, DeviceId, and ZERO tokens.
        val d0 = all[0]
        assertFalse(d0.isTranscode)
        assertEquals("original", d0.resolution)
        assertEquals("原画直连 · 4K HDR Remux", d0.label)
        assertEquals("4K", d0.shortBadge)
        assertTrue(d0.url.contains("Static=true"))
        assertTrue(d0.url.contains("MediaSourceId=ms-4k"))
        assertTrue(d0.url.contains("DeviceId=dev-01"))
        assertFalse(EmbyUrlHelper.containsSensitiveToken(d0.url))

        val d1 = all[1]
        assertFalse(d1.isTranscode)
        assertEquals("emby_v1", d1.resolution)
        assertEquals("原画直连 · 1080P WebDL", d1.label)
        assertEquals("1080P", d1.shortBadge)

        // HLS transcode fallbacks follow, with any server-included token stripped cleanly and subpath not duplicated.
        val h0 = all[2]
        assertTrue(h0.isTranscode)
        assertEquals("转码", h0.shortBadge)
        assertFalse(h0.url.contains("/emby/emby/"))
        assertFalse(EmbyUrlHelper.containsSensitiveToken(h0.url))
        assertTrue(h0.url.contains("VideoCodec=h264"))

        // Safe 1080P H.264 8-bit HLS fallback is generated for 4K HDR source.
        val hSafe = all[3]
        assertTrue(hSafe.isTranscode)
        assertEquals("hls_safe_1080p", hSafe.resolution)
        assertTrue(hSafe.url.contains("MaxWidth=1920"))
        assertTrue(hSafe.url.contains("MaxHeight=1080"))
        assertTrue(hSafe.url.contains("MaxVideoBitDepth=8"))
        assertTrue(hSafe.url.contains("VideoCodec=h264"))
        assertFalse(EmbyUrlHelper.containsSensitiveToken(hSafe.url))

        val h1 = all[4]
        assertTrue(h1.isTranscode)
        assertTrue(h1.url.contains("master.m3u8"))
        assertFalse(EmbyUrlHelper.containsSensitiveToken(h1.url))

        // Server subtitles: subrip -> srt, ass, webvtt -> vtt; bitmap pgssub skipped; tokens stripped.
        assertEquals(3, plan.serverSubtitles.size)
        assertEquals(listOf("srt", "ass", "vtt"), plan.serverSubtitles.map { it.ext })
        assertTrue(plan.serverSubtitles.all { it.provider == embySourceId("recA") })
        assertTrue(plan.serverSubtitles.none { EmbyUrlHelper.containsSensitiveToken(it.fid) })
        assertFalse(plan.serverSubtitles[0].fid.contains("/emby/emby/"))
    }

    @Test
    fun urlHelper_sameOriginAndStripSensitiveParams() {
        val ep = EmbyUrlHelper.parseEndpoint("https://nas.local:8443/emby")
        assertTrue(EmbyUrlHelper.isSameOriginAndBasePath("https://nas.local:8443/emby/Videos/1/stream", ep))
        assertFalse(EmbyUrlHelper.isSameOriginAndBasePath("https://nas.local:8443/other/file.mp4", ep))
        assertFalse(EmbyUrlHelper.isSameOriginAndBasePath("https://nas.local:9999/emby/Videos/1/stream", ep))
        assertFalse(EmbyUrlHelper.isSameOriginAndBasePath("http://cdn.example.com/emby/Videos/1/stream", ep))

        val stripped = EmbyUrlHelper.stripSensitiveQueryParams(
            "https://nas.local:8443/emby/Videos/1/master.m3u8?api_key=SECRET&MediaSourceId=ms1&X-Emby-Token=TOK2&DeviceId=d1"
        )
        assertEquals(
            "https://nas.local:8443/emby/Videos/1/master.m3u8?MediaSourceId=ms1&DeviceId=d1",
            stripped
        )
    }

    @Test
    fun streamingClient_stripsEmbyAuthHeadersOnCrossOrigin302Redirect() {
        val hop1Headers = AtomicReference<Map<String, String>>()
        val hop2Headers = AtomicReference<Map<String, String>>()

        val cdnServer = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val embyServer = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val cdnPort = cdnServer.localPort
        val embyPort = embyServer.localPort

        fun readHeaders(sock: java.net.Socket): Map<String, String> {
            val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
            reader.readLine() // request line
            val map = LinkedHashMap<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) map[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            }
            return map
        }

        val tCdn = Thread {
            cdnServer.accept().use { s ->
                hop2Headers.set(readHeaders(s))
                val body = "OK_CDN_STREAM".toByteArray()
                s.getOutputStream().write(
                    ("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray() + body
                )
            }
        }.apply { isDaemon = true; start() }

        val tEmby = Thread {
            embyServer.accept().use { s ->
                hop1Headers.set(readHeaders(s))
                val loc = "http://127.0.0.1:$cdnPort/cdn/movie.mp4"
                s.getOutputStream().write(
                    "HTTP/1.1 302 Found\r\nLocation: $loc\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()
                )
            }
        }.apply { isDaemon = true; start() }

        try {
            val ep = EmbyUrlHelper.parseEndpoint("http://127.0.0.1:$embyPort")
            val client = EmbyClient.buildAuthScopedStreamingClient(ep, token = "SUPER_SECRET_TOK", deviceId = "dev-x")
            val req = Request.Builder().url("http://127.0.0.1:$embyPort/Videos/1/stream?Static=true").get().build()
            client.newCall(req).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals("OK_CDN_STREAM", resp.body?.string())
            }
            tEmby.join(2000)
            tCdn.join(2000)

            // Hop 1 (same origin) MUST carry both auth headers.
            val h1 = hop1Headers.get()
            assertNotNull(h1)
            assertEquals("SUPER_SECRET_TOK", h1["x-emby-token"])
            assertTrue(h1["x-emby-authorization"].orEmpty().contains("dev-x"))

            // Hop 2 (cross-origin CDN port) MUST strip BOTH auth headers!
            val h2 = hop2Headers.get()
            assertNotNull(h2)
            assertNull("X-Emby-Token leaked on cross-origin 302!", h2["x-emby-token"])
            assertNull("X-Emby-Authorization leaked on cross-origin 302!", h2["x-emby-authorization"])
        } finally {
            runCatching { embyServer.close() }
            runCatching { cdnServer.close() }
        }
    }

    @Test
    fun readOnlyDetailSnapshot_preservesEmbyProviderAndBlocksScraping() {
        val ui = MediaItemUi(
            id = "emby:srv1:m42",
            sourceId = "emby:srv1",
            sourceType = SourceType.EMBY,
            title = "星际回响",
            year = 2025,
            kind = "movie",
            rating = 8.8,
            criticRating = 94.0,
            overview = "简介",
            genres = listOf("科幻"),
            posterModel = "http://10.0.2.2:18096/Items/m42/Images/Primary",
            backdropModel = "http://10.0.2.2:18096/Items/m42/Images/Backdrop",
            clearLogoModel = "http://10.0.2.2:18096/Items/m42/Images/Logo",
            embyItemId = "m42"
        )
        val detail = ui.toReadOnlyDetailMediaItem()
        assertEquals("emby:srv1", detail.provider)
        assertEquals("m42", detail.files.first().fid)
        assertEquals("emby:srv1", detail.files.first().provider)
        assertFalse(ScrapingGuard.canRunLocalScraping(detail.provider))
        assertTrue(detail.manualLocked)
    }

    @Test
    fun deviceProfileRequestBody_declaresExplicitDirectPlayAndEmbedSubtitles() {
        val body = EmbyPlaybackPlanner.buildPlaybackInfoRequestBody("user-42")
        val root = org.json.JSONObject(body)
        assertEquals("user-42", root.getString("UserId"))
        assertTrue(root.getBoolean("EnableDirectPlay"))
        assertTrue(root.getBoolean("EnableDirectStream"))
        assertTrue(root.getBoolean("IsPlayback"))
        assertTrue(root.getBoolean("AutoOpenLiveStream"))

        val dp = root.getJSONObject("DeviceProfile")
        assertEquals(200_000_000, dp.getInt("MaxStaticBitrate"))
        assertEquals(200_000_000, dp.getInt("MaxStreamingBitrate"))

        val videoProfile = dp.getJSONArray("DirectPlayProfiles").getJSONObject(0)
        assertEquals("Video", videoProfile.getString("Type"))
        assertTrue(videoProfile.getString("Container").contains("mkv"))
        assertTrue(videoProfile.getString("Container").contains("mp4"))
        assertTrue(videoProfile.getString("VideoCodec").contains("hevc"))
        assertTrue(videoProfile.getString("VideoCodec").contains("h264"))
        assertTrue(videoProfile.getString("AudioCodec").contains("eac3"))
        assertTrue(videoProfile.getString("AudioCodec").contains("truehd"))
        assertTrue(videoProfile.getString("AudioCodec").contains("dts"))

        val subProfiles = dp.getJSONArray("SubtitleProfiles")
        val pairs = (0 until subProfiles.length()).map { i ->
            val o = subProfiles.getJSONObject(i)
            o.getString("Format") to o.getString("Method")
        }.toSet()
        assertTrue(("pgssub" to "Embed") in pairs)
        assertTrue(("ass" to "Embed") in pairs)
        assertTrue(("srt" to "Embed") in pairs)
        assertTrue(("srt" to "External") in pairs)
    }

    @Test
    fun playbackPlanner_prefersServerDirectStreamUrlAndSanitizesDiagnostics() {
        val ep = EmbyUrlHelper.parseEndpoint("https://emby.example.com:8096")
        val json = """
            {
              "PlaySessionId": "sess-direct",
              "MediaSources": [
                {
                  "Id": "ms-1",
                  "Container": "mkv",
                  "SupportsDirectPlay": false,
                  "SupportsDirectStream": true,
                  "SupportsTranscoding": true,
                  "DirectStreamUrl": "/Videos/99/original.mkv?MediaSourceId=ms-1&api_key=SECRET123&PlaySessionId=sess-direct",
                  "TranscodingUrl": "/Videos/99/master.m3u8?MediaSourceId=ms-1&api_key=SECRET123&TranscodeReasons=SubtitleCodecNotSupported",
                  "MediaStreams": [
                    {"Type": "Video", "Width": 3840, "Height": 1920, "Codec": "hevc", "VideoRangeType": "HDR10"},
                    {"Type": "Audio", "Codec": "eac3"}
                  ]
                }
              ]
            }
        """.trimIndent()

        val plan = EmbyPlaybackPlanner.buildPlaybackPlan(json, "rec1", "99", ep, "dev-tv")
        assertEquals(1, plan.directPlayCount)
        assertEquals("original", plan.streamInfo.selected.resolution)
        assertFalse(plan.streamInfo.selected.isTranscode)
        assertTrue(plan.streamInfo.selected.url.contains("/Videos/99/original.mkv"))
        assertFalse(EmbyUrlHelper.containsSensitiveToken(plan.streamInfo.selected.url))
        assertTrue(plan.diagnosticSummary.contains("tcReason=SubtitleCodecNotSupported"))
        assertFalse(plan.diagnosticSummary.contains("SECRET123"))
    }
}
