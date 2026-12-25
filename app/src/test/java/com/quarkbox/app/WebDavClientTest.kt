package com.quarkbox.app

import com.quarkbox.app.data.DigestChallenge
import com.quarkbox.app.data.WebDavClient
import com.quarkbox.app.data.WebDavDigestAuth
import com.quarkbox.app.data.WebDavTlsHelper
import com.quarkbox.app.data.WebDavUrlHelper
import com.quarkbox.app.data.WebDavXmlParser
import com.quarkbox.app.data.parseWebDavRecordId
import com.quarkbox.app.data.webDavProviderKey
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.Closeable
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class WebDavClientTest {

    @Test
    fun parseEndpointHandlesSchemesReverseProxyAndRootPath() {
        val ep1 = WebDavUrlHelper.parseEndpoint("https://nas.example.com/proxy/dav/", 443, "/media/")
        assertEquals("https", ep1.scheme)
        assertEquals("nas.example.com", ep1.host)
        assertEquals(443, ep1.port)
        assertEquals("/proxy/dav/media", ep1.basePath)
        assertEquals(
            "https://nas.example.com/proxy/dav/media/%E7%94%B5%E5%BD%B1%202024/a%2Bb.mkv",
            WebDavUrlHelper.buildUrl(ep1, "/电影 2024/a+b.mkv")
        )

        val ep2 = WebDavUrlHelper.parseEndpoint("192.168.1.20", 8080, "")
        assertEquals("http", ep2.scheme)
        assertEquals("192.168.1.20", ep2.host)
        assertEquals(8080, ep2.port)
        assertEquals("", ep2.basePath)
        assertEquals("http://192.168.1.20:8080/Movies/", WebDavUrlHelper.buildUrl(ep2, "/Movies", isDir = true))
    }

    @Test
    fun propfindParserHandlesNamespacesEncodingReverseProxyMissingLengthAnd404Propstat() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>https://nas.example.com/dav/media/</D:href>
                <D:propstat>
                  <D:prop>
                    <D:resourcetype><D:collection/></D:resourcetype>
                  </D:prop>
                  <D:status>HTTP/1.1 200 OK</D:status>
                </D:propstat>
              </D:response>
              <d:response xmlns:d="DAV:">
                <d:href>/dav/media/%E7%94%B5%E5%BD%B1%204K/</d:href>
                <d:propstat>
                  <d:prop>
                    <d:resourcetype><d:collection/></d:resourcetype>
                    <d:getlastmodified>Sun, 20 Dec 2026 04:00:00 GMT</d:getlastmodified>
                  </d:prop>
                  <d:status>HTTP/1.1 200 OK</d:status>
                </d:propstat>
              </d:response>
              <response xmlns="DAV:">
                <href>/dav/media/Inception+Cut%20(2010).mkv</href>
                <propstat>
                  <prop>
                    <resourcetype/>
                  </prop>
                  <status>HTTP/1.1 200 OK</status>
                </propstat>
                <propstat>
                  <prop>
                    <getcontentlength>999999</getcontentlength>
                  </prop>
                  <status>HTTP/1.1 404 Not Found</status>
                </propstat>
              </response>
              <D:response>
                <D:href>/dav/media/Inception+Cut%20(2010).srt</D:href>
                <D:propstat>
                  <D:prop>
                    <D:resourcetype/>
                    <D:getcontentlength>42100</D:getcontentlength>
                  </D:prop>
                  <D:status>HTTP/1.1 200 OK</D:status>
                </D:propstat>
              </D:response>
            </D:multistatus>
        """.trimIndent()

        val entries = WebDavXmlParser.parsePropfind(
            xml = xml,
            requestedRelPath = "/",
            basePath = "/dav/media",
            providerKey = webDavProviderKey("srv1")
        )

        assertEquals(3, entries.size)
        val dir = entries[0]
        assertTrue(dir.isDir)
        assertEquals("电影 4K", dir.name)
        assertEquals("/电影 4K", dir.path)
        assertEquals("webdav:srv1", dir.provider)
        assertTrue(dir.updatedAt > 0L)

        // Missing getcontentlength in 200 propstat (404 propstat must be ignored)
        val mkv = entries[1]
        assertFalse(mkv.isDir)
        assertEquals("Inception+Cut (2010).mkv", mkv.name)
        assertEquals("/Inception+Cut (2010).mkv", mkv.path)
        assertEquals(0L, mkv.size)

        val srt = entries[2]
        assertFalse(srt.isDir)
        assertEquals("Inception+Cut (2010).srt", srt.name)
        assertEquals(42100L, srt.size)
    }

    @Test
    fun digestChallengeParsingAndHeaderComputationMatchRfc() {
        val header = """Digest realm="Quark, Realm=1", qop="auth,auth-int", nonce="dcd98b7102dd2f0e8b11d0f600bfb0c093", opaque="5ccc069c403ebaf9f0171e9517f40e41", algorithm=SHA-256"""
        val challenge = WebDavDigestAuth.parseChallenge(header)
        assertNotNull(challenge)
        assertEquals("Quark, Realm=1", challenge!!.realm)
        assertEquals("auth", challenge.qop)
        assertEquals("SHA-256", challenge.algorithm)
        assertEquals("5ccc069c403ebaf9f0171e9517f40e41", challenge.opaque)

        val shaAuth = WebDavDigestAuth.buildAuthorizationHeader(
            username = "alice",
            password = "secret",
            method = "PROPFIND",
            requestUri = "/dav/",
            challenge = challenge,
            nc = 1,
            cnonce = "0a4f113b"
        )
        val expectedHa1 = WebDavDigestAuth.hashHex("SHA-256", "alice:Quark, Realm=1:secret")
        val expectedHa2 = WebDavDigestAuth.hashHex("SHA-256", "PROPFIND:/dav/")
        val expectedResp = WebDavDigestAuth.hashHex("SHA-256", "$expectedHa1:${challenge.nonce}:00000001:0a4f113b:auth:$expectedHa2")
        assertTrue(shaAuth.contains("response=\"$expectedResp\""))
        assertTrue(shaAuth.contains("qop=auth"))
        assertTrue(shaAuth.contains("nc=00000001"))

        // Legacy MD5 without qop
        val md5Challenge = DigestChallenge(realm = "Test", nonce = "abc123", qop = null, algorithm = "MD5")
        val md5Auth = WebDavDigestAuth.buildAuthorizationHeader("bob", "pw", "GET", "/a.mkv", md5Challenge)
        val md5Resp = WebDavDigestAuth.hashHex(
            "MD5",
            "${WebDavDigestAuth.hashHex("MD5", "bob:Test:pw")}:abc123:${WebDavDigestAuth.hashHex("MD5", "GET:/a.mkv")}"
        )
        assertTrue(md5Auth.contains("response=\"$md5Resp\""))
        assertFalse(md5Auth.contains("qop="))
    }

    @Test
    fun certFingerprintAndProviderKeyHelpersWork() {
        assertTrue(WebDavTlsHelper.fingerprintsMatch("AA:BB:CC:11", "aabbcc11"))
        assertFalse(WebDavTlsHelper.fingerprintsMatch("AA:BB:CC:11", "AA:BB:CC:12"))
        assertFalse(WebDavTlsHelper.fingerprintsMatch("", ""))

        assertEquals("webdav:abc-123", webDavProviderKey("abc-123"))
        assertEquals("abc-123", parseWebDavRecordId("webdav:abc-123"))
        assertNull(parseWebDavRecordId("quark"))
        assertNull(parseWebDavRecordId("webdav:"))
    }

    @Test
    fun subtitleCacheKeyIsolatesDifferentWebDavSources() {
        val k1 = WebDavClient.subtitleCacheKey(webDavProviderKey("server-a"), "/Movies/a.srt")
        val k2 = WebDavClient.subtitleCacheKey(webDavProviderKey("server-b"), "/Movies/a.srt")
        assertNotEquals(k1, k2)
        assertTrue(k1.contains("server-a"))
        assertTrue(k2.contains("server-b"))

        val ep = WebDavUrlHelper.parseEndpoint("http://192.168.1.10", 8080, "/dav")
        val url = WebDavUrlHelper.buildUrl(ep, "/Movies/My Film (2024)/film.mkv", isDir = false)
        assertEquals("http://192.168.1.10:8080/dav/Movies/My%20Film%20(2024)/film.mkv", url)
        assertFalse(url.contains("@"))
    }

    private data class MiniHttpResp(
        val code: Int,
        val reason: String,
        val headers: Map<String, String> = emptyMap(),
        val body: ByteArray = ByteArray(0)
    )

    private class MiniHttpServer(
        private val handler: (method: String, path: String, headers: Map<String, String>) -> MiniHttpResp
    ) : Closeable {
        private val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        val port: Int get() = socket.localPort

        init {
            Thread {
                while (running.get()) {
                    val conn = runCatching { socket.accept() }.getOrNull() ?: break
                    runCatching {
                        conn.use { s ->
                            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.ISO_8859_1))
                            val reqLine = reader.readLine() ?: return@use
                            val parts = reqLine.split(" ")
                            if (parts.size < 2) return@use
                            val headers = LinkedHashMap<String, String>()
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                                val idx = line.indexOf(':')
                                if (idx > 0) {
                                    headers[line.substring(0, idx).trim().lowercase()] =
                                        line.substring(idx + 1).trim()
                                }
                            }
                            val resp = handler(parts[0], parts[1], headers)
                            val out = s.getOutputStream()
                            val head = buildString {
                                append("HTTP/1.1 ${resp.code} ${resp.reason}\r\n")
                                append("Content-Length: ${resp.body.size}\r\n")
                                append("Connection: close\r\n")
                                resp.headers.forEach { (k, v) -> append("$k: $v\r\n") }
                                append("\r\n")
                            }
                            out.write(head.toByteArray(Charsets.ISO_8859_1))
                            if (resp.body.isNotEmpty()) out.write(resp.body)
                            out.flush()
                        }
                    }
                }
            }.apply {
                isDaemon = true
                start()
            }
        }

        override fun close() {
            running.set(false)
            runCatching { socket.close() }
        }
    }

    @Test
    fun originScopedDigestAuthSupportsPreemptiveRangeAndStripsCrossOriginRedirect() {
        val payload = ByteArray(64) { i -> (i + 1).toByte() }
        val user = "davuser"
        val pass = "davpass123"
        val realm = "TestRealm"
        val nonce = "abcde12345"

        val secondaryAuthHeader = AtomicReference<String?>(null)
        val secondaryServer = MiniHttpServer { _, _, headers ->
            secondaryAuthHeader.set(headers["authorization"])
            MiniHttpResp(200, "OK", body = "ok".toByteArray(Charsets.UTF_8))
        }

        val primaryRequests = AtomicInteger(0)
        val primary401Count = AtomicInteger(0)

        fun verifyDigest(authHeader: String?, method: String, uri: String): Boolean {
            if (authHeader == null || !authHeader.startsWith("Digest ")) return false
            val params = LinkedHashMap<String, String>()
            Regex("""([a-zA-Z0-9_-]+)\s*=\s*(?:"([^"]*)"|([^\s,]+))""")
                .findAll(authHeader.substring(7))
                .forEach { m ->
                    val k = m.groupValues[1].lowercase()
                    val v = if (m.groupValues[2].isNotEmpty() || m.value.contains('"')) m.groupValues[2] else m.groupValues[3]
                    params[k] = v
                }
            if (params["username"] != user || params["realm"] != realm) return false
            val ha1 = WebDavDigestAuth.hashHex("MD5", "$user:$realm:$pass")
            val ha2 = WebDavDigestAuth.hashHex("MD5", "$method:$uri")
            val raw = "$ha1:${params["nonce"]}:${params["nc"]}:${params["cnonce"]}:auth:$ha2"
            return WebDavDigestAuth.hashHex("MD5", raw).equals(params["response"], ignoreCase = true)
        }

        val primaryServer = MiniHttpServer { method, path, headers ->
            if (path == "/redir") {
                return@MiniHttpServer MiniHttpResp(
                    302,
                    "Found",
                    headers = mapOf("Location" to "http://127.0.0.1:${secondaryServer.port}/target")
                )
            }
            primaryRequests.incrementAndGet()
            val auth = headers["authorization"]
            if (!verifyDigest(auth, method, path)) {
                primary401Count.incrementAndGet()
                return@MiniHttpServer MiniHttpResp(
                    401,
                    "Unauthorized",
                    headers = mapOf("WWW-Authenticate" to """Digest realm="$realm", qop="auth", nonce="$nonce", algorithm=MD5""")
                )
            }
            val range = headers["range"]
            if (range != null && range.startsWith("bytes=")) {
                val (sStr, eStr) = range.removePrefix("bytes=").split("-", limit = 2)
                val start = sStr.toInt()
                val end = eStr.toInt().coerceAtMost(payload.lastIndex)
                val slice = payload.copyOfRange(start, end + 1)
                MiniHttpResp(
                    206,
                    "Partial Content",
                    headers = mapOf(
                        "Accept-Ranges" to "bytes",
                        "Content-Range" to "bytes $start-$end/${payload.size}"
                    ),
                    body = slice
                )
            } else {
                MiniHttpResp(200, "OK", body = payload)
            }
        }

        secondaryServer.use {
            primaryServer.use {
                val primaryPort = primaryServer.port
                val client = WebDavDigestAuth.attachAuth(
                    builder = OkHttpClient.Builder().followRedirects(true),
                    originScheme = "http",
                    originHost = "127.0.0.1",
                    originPort = primaryPort,
                    username = user,
                    password = pass
                ).build()

                // First Range request: 401 -> reactive Digest retry -> 206 bytes 0..15
                val req1 = Request.Builder()
                    .url("http://127.0.0.1:$primaryPort/movie.mkv")
                    .header("Range", "bytes=0-15")
                    .build()
                client.newCall(req1).execute().use { resp ->
                    assertEquals(206, resp.code)
                    assertArrayEquals(payload.copyOfRange(0, 16), resp.body!!.bytes())
                }
                assertEquals(1, primary401Count.get())
                assertEquals(2, primaryRequests.get())

                // Second Range request: preemptive Digest on FIRST attempt (no extra 401!)
                val req2 = Request.Builder()
                    .url("http://127.0.0.1:$primaryPort/movie.mkv")
                    .header("Range", "bytes=16-31")
                    .build()
                client.newCall(req2).execute().use { resp ->
                    assertEquals(206, resp.code)
                    assertArrayEquals(payload.copyOfRange(16, 32), resp.body!!.bytes())
                }
                assertEquals(1, primary401Count.get())
                assertEquals(3, primaryRequests.get())

                // Cross-origin redirect (different port) must NOT leak Authorization header
                val req3 = Request.Builder()
                    .url("http://127.0.0.1:$primaryPort/redir")
                    .build()
                client.newCall(req3).execute().use { resp ->
                    assertEquals(200, resp.code)
                    assertEquals("ok", resp.body!!.string())
                }
                assertNull(secondaryAuthHeader.get())
            }
        }
    }
}
