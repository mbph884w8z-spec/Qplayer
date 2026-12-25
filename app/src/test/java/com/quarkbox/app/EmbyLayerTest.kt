package com.quarkbox.app

import com.quarkbox.app.data.AppConfig
import com.quarkbox.app.data.EmbyParser
import com.quarkbox.app.data.EmbyUrlHelper
import com.quarkbox.app.data.LOCAL_LIBRARY_SOURCE_ID
import com.quarkbox.app.data.ScanRoot
import com.quarkbox.app.data.ScrapingGuard
import com.quarkbox.app.data.SourceRecord
import com.quarkbox.app.data.SourceRepository
import com.quarkbox.app.data.SourceType
import com.quarkbox.app.data.buildEmbyAuthenticateRequest
import com.quarkbox.app.data.embyAuthFailureMessage
import com.quarkbox.app.data.embySourceId
import com.quarkbox.app.data.parseEmbyRecordId
import com.quarkbox.app.data.sourceTypeFromProvider
import com.quarkbox.app.ui.screens.shouldTryReuseEmbyToken
import com.quarkbox.app.ui.screens.validateProtocolSourceForm
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.BufferedInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbyLayerTest {

    @Test
    fun urlHelper_handlesSubpathCustomPortAndNoTokensInUrls() {
        val ep1 = EmbyUrlHelper.parseEndpoint("http://192.168.1.50", 8096)
        assertEquals("http://192.168.1.50:8096", EmbyUrlHelper.baseUrl(ep1))
        assertEquals(
            "http://192.168.1.50:8096/Users/u1/Views",
            EmbyUrlHelper.buildApiUrl(ep1, "/Users/u1/Views")
        )

        val ep2 = EmbyUrlHelper.parseEndpoint("https://nas.example.com:8443/emby/", 8096)
        assertEquals("https://nas.example.com:8443/emby", EmbyUrlHelper.baseUrl(ep2))
        val apiUrl = EmbyUrlHelper.buildApiUrl(ep2, "Users/u2/Items", mapOf("ParentId" to "v1"))
        assertEquals("https://nas.example.com:8443/emby/Users/u2/Items?ParentId=v1", apiUrl)
        assertFalse(EmbyUrlHelper.containsSensitiveToken(apiUrl))

        val ep3 = EmbyUrlHelper.parseEndpoint("https://media.example.com", 443, "proxy/emby/")
        assertEquals("https://media.example.com/proxy/emby", EmbyUrlHelper.baseUrl(ep3))

        val imgUrl = EmbyUrlHelper.buildImageUrl(ep2, "item-123", "Primary", tag = "abc", maxWidth = 480)
        assertEquals("https://nas.example.com:8443/emby/Items/item-123/Images/Primary?tag=abc&maxWidth=480", imgUrl)
        assertFalse(EmbyUrlHelper.containsSensitiveToken(imgUrl))
        assertTrue(EmbyUrlHelper.containsSensitiveToken("https://x/Items/1/Images/Primary?api_key=SECRET"))
        assertTrue(EmbyUrlHelper.containsSensitiveToken("https://x/Items/1/Images/Primary?X-Emby-Token=SECRET"))

        assertEquals(65_000L, EmbyUrlHelper.ticksToMs(650_000_000L))
        assertEquals(650_000_000L, EmbyUrlHelper.msToTicks(65_000L))
    }

    @Test
    fun parseViews_filtersOutMusicAndLiveTv() {
        val json = """
            {
              "Items": [
                {"Id": "v_mov", "Name": "电影", "CollectionType": "movies", "ImageTags": {"Primary": "t1"}},
                {"Id": "v_tv", "Name": "剧集", "CollectionType": "tvshows"},
                {"Id": "v_mix", "Name": "合集", "CollectionType": "mixed"},
                {"Id": "v_mus", "Name": "音乐", "CollectionType": "music"},
                {"Id": "v_live", "Name": "电视直播", "CollectionType": "livetv"},
                {"Id": "v_pho", "Name": "相册", "CollectionType": "photos"},
                {"Id": "v_bk", "Name": "有声书", "CollectionType": "audiobooks"}
              ]
            }
        """.trimIndent()

        val views = EmbyParser.parseViews(json)
        assertEquals(listOf("v_mov", "v_tv", "v_mix"), views.map { it.id })
        assertFalse(EmbyParser.isSupportedView("music"))
        assertFalse(EmbyParser.isSupportedView("LiveTV"))
        assertTrue(EmbyParser.isSupportedView("movies"))
        assertTrue(EmbyParser.isSupportedView("tvshows"))
    }

    @Test
    fun parseItems_extractsArtworkRatingsCastWithoutPlaintextTokens() {
        val ep = EmbyUrlHelper.parseEndpoint("https://emby.local:8443/emby")
        val json = """
            {
              "Items": [
                {
                  "Id": "m99",
                  "Name": "沙丘2",
                  "OriginalTitle": "Dune: Part Two",
                  "Type": "Movie",
                  "ProductionYear": 2024,
                  "CommunityRating": 8.6,
                  "CriticRating": 92,
                  "Overview": "保罗·厄崔迪与弗雷曼人携手展开复仇之旅。",
                  "Genres": ["科幻", "冒险"],
                  "RunTimeTicks": 99600000000,
                  "DateCreated": "2026-12-19T12:00:00.0000000Z",
                  "ImageTags": {"Primary": "pTag1", "Logo": "lTag1"},
                  "BackdropImageTags": ["bTag1"],
                  "People": [
                    {"Id": "d1", "Name": "丹尼斯·维伦纽瓦", "Type": "Director"},
                    {"Id": "a1", "Name": "提莫西·查拉梅", "Type": "Actor", "Role": "Paul Atreides", "PrimaryImageTag": "av1"}
                  ],
                  "MediaSources": [
                    {"MediaStreams": [{"Type": "Video", "Width": 3840, "VideoRangeType": "DOVI"}]}
                  ]
                }
              ]
            }
        """.trimIndent()

        val items = EmbyParser.parseItems(json, recordId = "srvA", endpoint = ep, viewId = "v_mov")
        assertEquals(1, items.size)
        val item = items[0]
        assertEquals(embySourceId("srvA"), item.sourceId)
        assertEquals(SourceType.EMBY, item.sourceType)
        assertEquals("沙丘2", item.title)
        assertEquals(2024, item.year)
        assertEquals(8.6, item.rating, 0.001)
        assertEquals(92.0, item.criticRating, 0.001)
        assertEquals("4K", item.resolutionLabel)
        assertTrue(item.isHdr)
        assertEquals(listOf("丹尼斯·维伦纽瓦"), item.directors)
        assertEquals(1, item.cast.size)

        val poster = item.posterModel as String
        val backdrop = item.backdropModel as String
        val logo = item.clearLogoModel as String
        val avatar = item.cast[0].avatarUrl
        listOf(poster, backdrop, logo, avatar).forEach { url ->
            assertTrue("Expected subpath in URL: $url", url.contains("/emby/Items/"))
            assertFalse("Token leaked in image URL: $url", EmbyUrlHelper.containsSensitiveToken(url))
        }
    }

    @Test
    fun scrapingGuard_blocksAllEmbySourcesAndKeepsSelfBuiltSources() {
        assertFalse(ScrapingGuard.canRunLocalScraping(SourceType.EMBY))
        assertFalse(ScrapingGuard.canRunLocalScraping("emby:srv-1"))
        assertFalse(ScrapingGuard.canRunLocalScraping("EMBY:srv-2"))
        assertTrue(ScrapingGuard.canRunLocalScraping(SourceType.LOCAL_QUARK))
        assertTrue(ScrapingGuard.canRunLocalScraping(SourceType.LOCAL_115))
        assertTrue(ScrapingGuard.canRunLocalScraping(SourceType.SMB))
        assertTrue(ScrapingGuard.canRunLocalScraping(SourceType.WEBDAV))
        assertTrue(ScrapingGuard.canRunLocalScraping("quark"))
        assertTrue(ScrapingGuard.canRunLocalScraping("115"))
        assertTrue(ScrapingGuard.canRunLocalScraping("smb:nas-1"))
        assertTrue(ScrapingGuard.canRunLocalScraping("webdav:dav-1"))

        assertEquals(SourceType.EMBY, sourceTypeFromProvider("emby:abc"))
        assertEquals("abc", parseEmbyRecordId("emby:abc"))
        assertNull(parseEmbyRecordId("webdav:abc"))

        val roots = listOf(
            ScanRoot("0", "Movies", "/Movies", "quark"),
            ScanRoot("1", "DAV", "/DAV", "webdav:d1"),
            ScanRoot("2", "SMB", "/SMB", "smb:s1"),
            ScanRoot("3", "EmbyRoot", "/", "emby:e1")
        )
        val filtered = ScrapingGuard.filterLocalScanRoots(roots)
        assertEquals(listOf("0", "1", "2"), filtered.map { it.fid })
    }

    @Test
    fun sourceRecord_embyFieldsRoundtripAndMultiServerIsolation() {
        val srvA = SourceRecord(
            id = "emby-a",
            type = "emby",
            name = "客厅 Emby",
            host = "http://10.0.2.2",
            port = 18096,
            username = "alice",
            status = "connected",
            embyUserId = "uid-a",
            embyServerId = "sid-a",
            hiddenViewIds = listOf("v_hidden_1", "v_hidden_2")
        )
        val srvB = SourceRecord(
            id = "emby-b",
            type = "emby",
            name = "书房 Emby",
            host = "http://10.0.2.2",
            port = 18097,
            sharePath = "/emby",
            username = "bob",
            status = "connected",
            embyUserId = "uid-b",
            embyServerId = "sid-b"
        )

        val roundtrip = SourceRecord.fromJson(srvA.toJson())
        assertEquals("uid-a", roundtrip.embyUserId)
        assertEquals("sid-a", roundtrip.embyServerId)
        assertEquals(listOf("v_hidden_1", "v_hidden_2"), roundtrip.hiddenViewIds)
        assertNotNull(roundtrip.toJson().optJSONArray("hiddenViewIds"))

        val cfg = AppConfig(sources = listOf(srvA, srvB))
        val switchable = SourceRepository.buildSwitchableHomeSources(
            config = cfg,
            quarkLoggedIn = true,
            net115LoggedIn = false
        )
        assertEquals(
            listOf(LOCAL_LIBRARY_SOURCE_ID, "emby:emby-a", "emby:emby-b"),
            switchable.map { it.id }
        )
    }

    @Test
    fun authFailureMessage_distinguishesEmptyAndNonEmptyPassword() {
        assertEquals(
            "认证失败：该用户可能设有密码，请填写后重试",
            embyAuthFailureMessage(401, "")
        )
        assertEquals(
            "认证失败：该用户可能设有密码，请填写后重试",
            embyAuthFailureMessage(403, "")
        )
        assertEquals(
            "Emby 认证失败（HTTP 401），请检查用户名或密码",
            embyAuthFailureMessage(401, "secret")
        )
        assertEquals(
            "Emby 认证失败（HTTP 403），请检查用户名或密码",
            embyAuthFailureMessage(403, " ")
        )
    }

    @Test
    fun authenticateRequest_sendsEmptyPwToLocalServer() {
        val capturedBody = AtomicReference("")
        val responseCode = AtomicInteger(200)
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val acceptThread = thread(isDaemon = true) {
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    sock.use { s ->
                        val input = BufferedInputStream(s.getInputStream())
                        val headerBuf = StringBuilder()
                        while (true) {
                            val b = input.read()
                            if (b == -1) break
                            headerBuf.append(b.toChar())
                            val len = headerBuf.length
                            if (len >= 4 && headerBuf.substring(len - 4) == "\r\n\r\n") break
                        }
                        val contentLength = headerBuf.toString()
                            .lineSequence()
                            .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                            ?.substringAfter(":")
                            ?.trim()
                            ?.toIntOrNull()
                            ?: 0
                        val bodyBytes = ByteArray(contentLength)
                        var read = 0
                        while (read < contentLength) {
                            val n = input.read(bodyBytes, read, contentLength - read)
                            if (n <= 0) break
                            read += n
                        }
                        capturedBody.set(String(bodyBytes, 0, read, Charsets.UTF_8))

                        val code = responseCode.get()
                        val respBody = if (code == 200) {
                            """{"AccessToken":"tok-empty","ServerId":"srv-1","User":{"Id":"u-1","Name":"guest"}}"""
                                .toByteArray(Charsets.UTF_8)
                        } else {
                            ByteArray(0)
                        }
                        val statusText = when (code) {
                            200 -> "OK"
                            401 -> "Unauthorized"
                            403 -> "Forbidden"
                            else -> "Error"
                        }
                        val out = s.getOutputStream()
                        out.write(
                            (
                                "HTTP/1.1 $code $statusText\r\n" +
                                    "Content-Type: application/json\r\n" +
                                    "Content-Length: ${respBody.size}\r\n" +
                                    "Connection: close\r\n\r\n"
                                ).toByteArray(Charsets.ISO_8859_1)
                        )
                        if (respBody.isNotEmpty()) out.write(respBody)
                        out.flush()
                    }
                }
            }
        }
        try {
            val port = server.localPort
            val endpoint = EmbyUrlHelper.parseEndpoint("http://127.0.0.1", port)
            val client = OkHttpClient()

            val emptyPwReq = buildEmbyAuthenticateRequest(endpoint, "dev-1", " guest ", "")
            client.newCall(emptyPwReq).execute().use { resp ->
                assertEquals(200, resp.code)
                val obj = JSONObject(resp.body!!.string())
                assertEquals("tok-empty", obj.getString("AccessToken"))
            }
            val parsed = JSONObject(capturedBody.get())
            assertEquals("guest", parsed.getString("Username"))
            assertEquals("", parsed.getString("Pw"))

            responseCode.set(401)
            client.newCall(buildEmbyAuthenticateRequest(endpoint, "dev-1", "guest", "")).execute().use { resp ->
                assertEquals(401, resp.code)
                assertEquals(
                    "认证失败：该用户可能设有密码，请填写后重试",
                    embyAuthFailureMessage(resp.code, "")
                )
            }

            responseCode.set(403)
            client.newCall(buildEmbyAuthenticateRequest(endpoint, "dev-1", "guest", "wrong")).execute().use { resp ->
                assertEquals(403, resp.code)
                assertEquals(
                    "Emby 认证失败（HTTP 403），请检查用户名或密码",
                    embyAuthFailureMessage(resp.code, "wrong")
                )
            }
        } finally {
            runCatching { server.close() }
            acceptThread.join(1000)
        }
    }

    @Test
    fun validateProtocolSourceForm_allowsEmptyEmbyPasswordAndChecksRequiredFields() {
        assertEquals("", validateProtocolSourceForm("emby", "http://192.168.1.10", "8096", "guest"))
        assertEquals("请填写服务器地址", validateProtocolSourceForm("emby", "  ", "8096", "guest"))
        assertEquals("端口需为 1–65535 的数字", validateProtocolSourceForm("emby", "http://192.168.1.10", "0", "guest"))
        assertEquals("请填写 Emby 用户名", validateProtocolSourceForm("emby", "http://192.168.1.10", "8096", "   "))
        assertEquals("请填写主机地址", validateProtocolSourceForm("smb", "", "445", ""))
    }

    @Test
    fun shouldTryReuseEmbyToken_coversEditReloginAndUsernameChange() {
        // Creating new source: never reuse token (goes directly to AuthenticateByName with Pw="")
        assertFalse(shouldTryReuseEmbyToken(false, "", "guest", "", false))
        // Editing same user with blank password and valid token: try reuse first (and fallback if expired)
        assertTrue(shouldTryReuseEmbyToken(true, "", "alice", "alice", true))
        // Editing without token (e.g. cleared/relogin): call AuthenticateByName with Pw=""
        assertFalse(shouldTryReuseEmbyToken(true, "", "alice", "alice", false))
        // Editing and switching to another username with blank password: re-auth with Pw=""
        assertFalse(shouldTryReuseEmbyToken(true, "", "guest", "alice", true))
        // Editing with explicit non-empty password: always re-auth
        assertFalse(shouldTryReuseEmbyToken(true, "pw123", "alice", "alice", true))
    }
}
