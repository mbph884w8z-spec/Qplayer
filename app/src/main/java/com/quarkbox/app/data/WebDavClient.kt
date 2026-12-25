package com.quarkbox.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URI
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import javax.xml.parsers.DocumentBuilderFactory

class WebDavAuthException(message: String) : Exception(message)

class WebDavUntrustedCertException(
    val fingerprint: String,
    val subject: String,
    val issuer: String
) : Exception("服务器使用自签证书，需要确认信任")

data class WebDavEndpoint(
    val scheme: String,
    val host: String,
    val port: Int,
    val basePath: String // "" or "/dav" (leading slash, no trailing slash)
)

object WebDavUrlHelper {

    fun parseEndpoint(
        hostInput: String,
        portInput: Int,
        rootPathInput: String = ""
    ): WebDavEndpoint {
        val raw = hostInput.trim()
        require(raw.isNotBlank()) { "服务器地址不能为空" }

        val hasScheme = raw.startsWith("http://", ignoreCase = true) ||
            raw.startsWith("https://", ignoreCase = true)
        val inferredScheme = when {
            hasScheme -> raw.substringBefore("://").lowercase()
            portInput == 443 -> "https"
            else -> "http"
        }

        val normalizedForUri = if (hasScheme) raw else "$inferredScheme://$raw"
        val uri = URI(normalizedForUri)
        val host = uri.host?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("无法解析服务器地址：$raw")
        val scheme = (uri.scheme ?: inferredScheme).lowercase()
        val defaultPort = if (scheme == "https") 443 else 80
        val port = when {
            uri.port > 0 -> uri.port
            portInput in 1..65535 -> portInput
            else -> defaultPort
        }

        val pathFromHost = normalizeBasePath(uri.path.orEmpty())
        val pathFromRoot = normalizeBasePath(rootPathInput)
        val combinedBase = normalizeBasePath("$pathFromHost/$pathFromRoot")

        return WebDavEndpoint(
            scheme = scheme,
            host = host,
            port = port,
            basePath = combinedBase
        )
    }

    fun normalizeBasePath(rawPath: String): String {
        val trimmed = rawPath.trim().replace('\\', '/')
        if (trimmed.isEmpty() || trimmed == "/") return ""
        val segs = trimmed.split('/').filter { it.isNotBlank() }
        return if (segs.isEmpty()) "" else "/" + segs.joinToString("/")
    }

    fun normalizeRelativePath(rawPath: String, isDir: Boolean = false): String {
        val trimmed = rawPath.trim().replace('\\', '/')
        val segs = trimmed.split('/').filter { it.isNotBlank() }
        if (segs.isEmpty()) return "/"
        return "/" + segs.joinToString("/") + if (isDir) "/" else ""
    }

    fun buildUrl(
        endpoint: WebDavEndpoint,
        relativePath: String,
        isDir: Boolean = false
    ): String {
        val defaultPort = if (endpoint.scheme == "https") 443 else 80
        val portPart = if (endpoint.port == defaultPort) "" else ":${endpoint.port}"
        val hostPart = if (endpoint.host.contains(':') && !endpoint.host.startsWith("[")) {
            "[${endpoint.host}]"
        } else {
            endpoint.host
        }

        val combinedSegs = buildList {
            endpoint.basePath.split('/').filter { it.isNotBlank() }.forEach { add(it) }
            relativePath.replace('\\', '/').split('/').filter { it.isNotBlank() }.forEach { add(it) }
        }
        val encodedPath = if (combinedSegs.isEmpty()) {
            "/"
        } else {
            "/" + combinedSegs.joinToString("/") { encodePathSegment(it) } + if (isDir) "/" else ""
        }
        return "${endpoint.scheme}://$hostPart$portPart$encodedPath"
    }

    fun buildRequestTargetPath(endpoint: WebDavEndpoint, relativePath: String, isDir: Boolean = false): String {
        val full = buildUrl(endpoint, relativePath, isDir)
        val uri = URI(full)
        return uri.rawPath.ifBlank { "/" }
    }

    /** RFC 3986 path-segment percent-encoding (spaces -> %20, '+' -> %2B, UTF-8 bytes -> %XX). */
    fun encodePathSegment(segment: String): String {
        val bytes = segment.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder(bytes.size)
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            val unreserved = (c in 'a'.code..'z'.code) ||
                (c in 'A'.code..'Z'.code) ||
                (c in '0'.code..'9'.code) ||
                c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code ||
                c == '!'.code || c == '$'.code || c == '&'.code || c == '\''.code ||
                c == '('.code || c == ')'.code || c == '*'.code || c == ','.code ||
                c == ';'.code || c == '='.code || c == ':'.code || c == '@'.code
            if (unreserved) {
                sb.append(c.toChar())
            } else {
                sb.append('%')
                sb.append(HEX_CHARS[c ushr 4])
                sb.append(HEX_CHARS[c and 0x0F])
            }
        }
        return sb.toString()
    }

    /** Percent-decode UTF-8 WITHOUT converting '+' into space. */
    fun decodePercentUtf8(raw: String): String {
        val out = ArrayList<Byte>(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '%' && i + 2 < raw.length) {
                val hi = raw[i + 1].digitToIntOrNull(16)
                val lo = raw[i + 2].digitToIntOrNull(16)
                if (hi != null && lo != null) {
                    out.add(((hi shl 4) or lo).toByte())
                    i += 3
                    continue
                }
            }
            ch.toString().toByteArray(Charsets.UTF_8).forEach { out.add(it) }
            i++
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private const val HEX_CHARS = "0123456789ABCDEF"
}

object WebDavXmlParser {

    private val rfc1123Formats = listOf(
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "EEEE, dd-MMM-yy HH:mm:ss zzz",
        "EEE MMM d HH:mm:ss yyyy"
    )
    private val isoFormats = listOf(
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ssXXX"
    )

    fun parsePropfind(
        xml: String,
        requestedRelPath: String,
        basePath: String,
        providerKey: String
    ): List<QuarkFileEntry> {
        val trimmed = xml.trimStart('\uFEFF', ' ', '\r', '\n', '\t')
        if (trimmed.isEmpty()) return emptyList()

        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { isExpandEntityReferences = false }
        }
        val doc = factory.newDocumentBuilder()
            .parse(ByteArrayInputStream(trimmed.toByteArray(Charsets.UTF_8)))

        val normBase = WebDavUrlHelper.normalizeBasePath(basePath)
        val normReq = WebDavUrlHelper.normalizeRelativePath(requestedRelPath, isDir = false)
        val results = ArrayList<QuarkFileEntry>()
        val responses = doc.documentElement.childElementsByLocalName("response")

        for (resp in responses) {
            val rawHref = resp.firstChildText("href")?.trim().orEmpty()
            if (rawHref.isEmpty()) continue

            val rawPath = extractPathFromHref(rawHref)
            val endsWithSlash = rawPath.endsWith("/")
            val decodedPath = WebDavUrlHelper.decodePercentUtf8(rawPath)
            val normDecoded = WebDavUrlHelper.normalizeRelativePath(decodedPath, isDir = false)

            val relPath = stripBasePrefix(normDecoded, normBase)
            if (relPath.equals(normReq, ignoreCase = false)) {
                // Skip self-directory response
                continue
            }

            var isDir = endsWithSlash
            var size = 0L
            var updatedAt = 0L
            var displayName = ""

            for (propstat in resp.childElementsByLocalName("propstat")) {
                val statusText = propstat.firstChildText("status").orEmpty()
                if (statusText.isNotBlank() && !isHttp2xxStatus(statusText)) continue

                val prop = propstat.firstChildElement("prop") ?: continue
                val resType = prop.firstChildElement("resourcetype")
                if (resType != null && resType.firstChildElement("collection") != null) {
                    isDir = true
                }
                prop.firstChildText("getcontentlength")?.trim()?.toLongOrNull()?.let { size = it }
                prop.firstChildText("getlastmodified")?.trim()?.let { lm ->
                    val parsed = parseHttpDate(lm)
                    if (parsed > 0L) updatedAt = parsed
                }
                prop.firstChildText("displayname")?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    displayName = it
                }
            }

            val fallbackName = relPath.trimEnd('/').substringAfterLast('/').trim()
            val name = fallbackName.ifBlank { displayName }
            if (name.isBlank()) continue

            results.add(
                QuarkFileEntry(
                    fid = relPath,
                    name = name,
                    size = if (isDir) 0L else size,
                    isDir = isDir,
                    updatedAt = updatedAt,
                    path = relPath,
                    provider = providerKey
                )
            )
        }
        return results
    }

    private fun extractPathFromHref(href: String): String {
        if (href.startsWith("http://", ignoreCase = true) || href.startsWith("https://", ignoreCase = true)) {
            val afterScheme = href.substringAfter("://")
            val slashIdx = afterScheme.indexOf('/')
            return if (slashIdx >= 0) afterScheme.substring(slashIdx).substringBefore('?').substringBefore('#') else "/"
        }
        return href.substringBefore('?').substringBefore('#')
    }

    private fun stripBasePrefix(fullDecodedPath: String, normBase: String): String {
        if (normBase.isEmpty()) return fullDecodedPath
        return when {
            fullDecodedPath == normBase -> "/"
            fullDecodedPath.startsWith("$normBase/") -> fullDecodedPath.removePrefix(normBase)
            else -> fullDecodedPath
        }
    }

    private fun isHttp2xxStatus(statusLine: String): Boolean {
        val parts = statusLine.trim().split(Regex("""\s+"""))
        val code = parts.getOrNull(1)?.toIntOrNull() ?: return false
        return code in 200..299
    }

    private fun parseHttpDate(raw: String): Long {
        if (raw.isBlank()) return 0L
        for (pattern in rfc1123Formats) {
            runCatching {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT")
                }
                return fmt.parse(raw)?.time ?: 0L
            }
        }
        for (pattern in isoFormats) {
            runCatching {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                return fmt.parse(raw)?.time ?: 0L
            }
        }
        return 0L
    }

    private fun Element.childElementsByLocalName(target: String): List<Element> {
        val out = ArrayList<Element>()
        val list = childNodes
        for (i in 0 until list.length) {
            val n = list.item(i)
            if (n.nodeType == Node.ELEMENT_NODE) {
                val el = n as Element
                val ln = el.localName ?: el.tagName.substringAfter(':')
                if (ln.equals(target, ignoreCase = true)) out.add(el)
            }
        }
        return out
    }

    private fun Element.firstChildElement(target: String): Element? =
        childElementsByLocalName(target).firstOrNull()

    private fun Element.firstChildText(target: String): String? =
        firstChildElement(target)?.textContent
}

data class DigestChallenge(
    val realm: String,
    val nonce: String,
    val qop: String? = null,
    val algorithm: String = "MD5",
    val opaque: String? = null
)

object WebDavDigestAuth {

    private val paramRegex = Regex("""([a-zA-Z0-9_-]+)\s*=\s*(?:"((?:\\.|[^"\\])*)"|([^\s,]+))""")

    fun parseChallenge(headerValue: String): DigestChallenge? {
        val trimmed = headerValue.trim()
        if (!trimmed.startsWith("Digest ", ignoreCase = true)) return null
        val params = LinkedHashMap<String, String>()
        paramRegex.findAll(trimmed.substring(7)).forEach { m ->
            val key = m.groupValues[1].lowercase(Locale.US)
            val value = if (m.groupValues[2].isNotEmpty() || m.value.contains('"')) {
                m.groupValues[2].replace("\\\"", "\"")
            } else {
                m.groupValues[3]
            }
            params[key] = value
        }
        val realm = params["realm"] ?: return null
        val nonce = params["nonce"] ?: return null
        val qopOptions = params["qop"]?.split(',')?.map { it.trim().lowercase(Locale.US) }.orEmpty()
        val chosenQop = when {
            "auth" in qopOptions -> "auth"
            else -> null
        }
        val algorithm = params["algorithm"]?.trim().orEmpty().ifBlank { "MD5" }
        return DigestChallenge(
            realm = realm,
            nonce = nonce,
            qop = chosenQop,
            algorithm = algorithm,
            opaque = params["opaque"]
        )
    }

    fun buildAuthorizationHeader(
        username: String,
        password: String,
        method: String,
        requestUri: String,
        challenge: DigestChallenge,
        nc: Int = 1,
        cnonce: String = randomCnonce()
    ): String {
        val algoUpper = challenge.algorithm.uppercase(Locale.US)
        val digestAlgo = if (algoUpper.startsWith("SHA-256")) "SHA-256" else "MD5"
        val isSess = algoUpper.endsWith("-SESS")

        var ha1 = hashHex(digestAlgo, "$username:${challenge.realm}:$password")
        if (isSess) {
            ha1 = hashHex(digestAlgo, "$ha1:${challenge.nonce}:$cnonce")
        }
        val ha2 = hashHex(digestAlgo, "${method.uppercase(Locale.US)}:$requestUri")
        val ncHex = String.format(Locale.US, "%08x", nc)

        val responseHash = if (challenge.qop == "auth") {
            hashHex(digestAlgo, "$ha1:${challenge.nonce}:$ncHex:$cnonce:auth:$ha2")
        } else {
            hashHex(digestAlgo, "$ha1:${challenge.nonce}:$ha2")
        }

        return buildString {
            append("Digest username=\"${escapeQuoted(username)}\"")
            append(", realm=\"${escapeQuoted(challenge.realm)}\"")
            append(", nonce=\"${escapeQuoted(challenge.nonce)}\"")
            append(", uri=\"${escapeQuoted(requestUri)}\"")
            append(", algorithm=${challenge.algorithm}")
            append(", response=\"$responseHash\"")
            if (!challenge.opaque.isNullOrBlank()) {
                append(", opaque=\"${escapeQuoted(challenge.opaque)}\"")
            }
            if (challenge.qop == "auth") {
                append(", qop=auth")
                append(", nc=$ncHex")
                append(", cnonce=\"$cnonce\"")
            }
        }
    }

    fun hashHex(algorithm: String, input: String): String {
        val md = MessageDigest.getInstance(algorithm)
        val bytes = md.digest(input.toByteArray(Charsets.UTF_8))
        return buildString(bytes.size * 2) {
            for (b in bytes) append(String.format(Locale.US, "%02x", b.toInt() and 0xFF))
        }
    }

    private fun escapeQuoted(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun randomCnonce(): String {
        val buf = ByteArray(8)
        SecureRandom().nextBytes(buf)
        return buildString(16) {
            for (b in buf) append(String.format(Locale.US, "%02x", b.toInt() and 0xFF))
        }
    }

    fun attachAuth(
        builder: OkHttpClient.Builder,
        originScheme: String,
        originHost: String,
        originPort: Int,
        username: String,
        password: String
    ): OkHttpClient.Builder {
        if (username.isBlank() && password.isBlank()) return builder

        val cachedDigest = AtomicReference<DigestChallenge?>(null)
        val useBasic = AtomicBoolean(false)
        val ncCounter = AtomicInteger(0)

        fun matchesOrigin(url: HttpUrl): Boolean {
            if (!url.host.equals(originHost, ignoreCase = true)) return false
            val sameSchemeAndPort = url.scheme.equals(originScheme, ignoreCase = true) && url.port == originPort
            val safeHttpsUpgrade = originScheme.equals("http", ignoreCase = true) &&
                url.scheme.equals("https", ignoreCase = true) &&
                (url.port == 443 || url.port == originPort)
            return sameSchemeAndPort || safeHttpsUpgrade
        }

        fun targetUri(url: HttpUrl): String =
            url.encodedPath + (url.encodedQuery?.let { "?$it" }.orEmpty())

        builder.addInterceptor { chain ->
            val req = chain.request()
            if (!matchesOrigin(req.url) || req.header("Authorization") != null) {
                return@addInterceptor chain.proceed(req)
            }
            val digest = cachedDigest.get()
            val authHeader = when {
                digest != null -> buildAuthorizationHeader(
                    username = username,
                    password = password,
                    method = req.method,
                    requestUri = targetUri(req.url),
                    challenge = digest,
                    nc = ncCounter.incrementAndGet()
                )
                useBasic.get() -> Credentials.basic(username, password, Charsets.UTF_8)
                else -> null
            }
            val outReq = if (authHeader != null) {
                req.newBuilder().header("Authorization", authHeader).build()
            } else {
                req
            }
            chain.proceed(outReq)
        }

        builder.authenticator { _: Route?, response: Response ->
            if (responseCount(response) >= 2) return@authenticator null
            if (!matchesOrigin(response.request.url)) return@authenticator null

            val challenges = response.headers("WWW-Authenticate")
            val digestHeader = challenges.firstNotNullOfOrNull { parseChallenge(it) }
            if (digestHeader != null) {
                cachedDigest.set(digestHeader)
                useBasic.set(false)
                val auth = buildAuthorizationHeader(
                    username = username,
                    password = password,
                    method = response.request.method,
                    requestUri = targetUri(response.request.url),
                    challenge = digestHeader,
                    nc = ncCounter.incrementAndGet()
                )
                return@authenticator response.request.newBuilder()
                    .header("Authorization", auth)
                    .build()
            }

            if (challenges.any { it.trim().startsWith("Basic", ignoreCase = true) }) {
                cachedDigest.set(null)
                useBasic.set(true)
                return@authenticator response.request.newBuilder()
                    .header("Authorization", Credentials.basic(username, password, Charsets.UTF_8))
                    .build()
            }

            null
        }

        return builder
    }

    fun createOkHttpAuthenticator(username: String, password: String): Authenticator {
        val ncCounter = AtomicInteger(0)
        return Authenticator { _: Route?, response: Response ->
            if (responseCount(response) >= 2) return@Authenticator null
            if (username.isBlank() && password.isBlank()) return@Authenticator null

            val challenges = response.headers("WWW-Authenticate")
            val digestHeader = challenges.firstNotNullOfOrNull { parseChallenge(it) }
            if (digestHeader != null) {
                val targetUri = response.request.url.encodedPath +
                    (response.request.url.encodedQuery?.let { "?$it" }.orEmpty())
                val auth = buildAuthorizationHeader(
                    username = username,
                    password = password,
                    method = response.request.method,
                    requestUri = targetUri,
                    challenge = digestHeader,
                    nc = ncCounter.incrementAndGet()
                )
                return@Authenticator response.request.newBuilder()
                    .header("Authorization", auth)
                    .build()
            }

            if (challenges.any { it.trim().startsWith("Basic", ignoreCase = true) }) {
                return@Authenticator response.request.newBuilder()
                    .header("Authorization", Credentials.basic(username, password, Charsets.UTF_8))
                    .build()
            }

            null
        }
    }

    private fun responseCount(response: Response): Int {
        var r: Response? = response
        var count = 1
        while (r?.priorResponse != null) {
            count++
            r = r.priorResponse
        }
        return count
    }
}

object WebDavTlsHelper {

    fun formatSha256Fingerprint(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return digest.joinToString(":") { String.format(Locale.US, "%02X", it.toInt() and 0xFF) }
    }

    fun fingerprintsMatch(a: String, b: String): Boolean {
        val na = a.replace(":", "").replace(" ", "").uppercase(Locale.US)
        val nb = b.replace(":", "").replace(" ", "").uppercase(Locale.US)
        return na.isNotEmpty() && na == nb
    }

    fun buildPinningTrustManager(trustedFingerprint: String?): X509TrustManager {
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(null as KeyStore?)
        val systemTm = tmf.trustManagers.filterIsInstance<X509TrustManager>().first()

        return object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {
                systemTm.checkClientTrusted(chain, authType)
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
                try {
                    systemTm.checkServerTrusted(chain, authType)
                } catch (e: CertificateException) {
                    val leaf = chain.firstOrNull() ?: throw e
                    val fp = formatSha256Fingerprint(leaf)
                    if (!trustedFingerprint.isNullOrBlank() && fingerprintsMatch(fp, trustedFingerprint)) {
                        return
                    }
                    throw CertificateException(
                        WebDavUntrustedCertException(
                            fingerprint = fp,
                            subject = leaf.subjectX500Principal?.name.orEmpty(),
                            issuer = leaf.issuerX500Principal?.name.orEmpty()
                        )
                    )
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = systemTm.acceptedIssuers
        }
    }

    fun unwrapUntrustedCert(t: Throwable): WebDavUntrustedCertException? {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is WebDavUntrustedCertException) return cur
            cur = cur.cause
        }
        return null
    }
}

class WebDavClient(private val store: AppStore) {

    companion object {
        fun subtitleCacheKey(provider: String, relativePath: String): String =
            "$provider:$relativePath"
    }

    private val propfindBody =
        """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:allprop/></d:propfind>"""
            .toRequestBody("application/xml; charset=utf-8".toMediaType())

    fun findRecord(recordId: String): SourceRecord? =
        store.config.sources.firstOrNull {
            it.id == recordId && it.type.equals("webdav", ignoreCase = true)
        }

    fun resolvePassword(recordId: String): String =
        SourceCredentialStore.getPassword(store.appContext, recordId).orEmpty()

    fun resolveTrustedFingerprint(record: SourceRecord): String? =
        SourceCredentialStore.getCertFingerprint(store.appContext, record.id)
            ?: record.certFingerprint.takeIf { it.isNotBlank() }

    private fun buildClientInternal(
        record: SourceRecord,
        rawPassword: String?,
        trustedFingerprint: String?,
        connectTimeoutSec: Long,
        readTimeoutSec: Long,
        writeTimeoutSec: Long
    ): OkHttpClient {
        val tm = WebDavTlsHelper.buildPinningTrustManager(trustedFingerprint)
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(tm), SecureRandom())
        }
        val endpoint = WebDavUrlHelper.parseEndpoint(record.host, record.port, record.sharePath)
        val originUrl = WebDavUrlHelper.buildUrl(endpoint, "/", isDir = true).toHttpUrlOrNull()
        val builder = OkHttpClient.Builder()
            .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
            .writeTimeout(writeTimeoutSec, TimeUnit.SECONDS)
            .followRedirects(true)
            .sslSocketFactory(sslContext.socketFactory, tm)
            .hostnameVerifier { hostname, session ->
                val leaf = runCatching { session.peerCertificates.firstOrNull() as? X509Certificate }.getOrNull()
                if (leaf != null && !trustedFingerprint.isNullOrBlank()) {
                    val fp = WebDavTlsHelper.formatSha256Fingerprint(leaf)
                    if (WebDavTlsHelper.fingerprintsMatch(fp, trustedFingerprint)) {
                        return@hostnameVerifier true
                    }
                }
                okhttp3.internal.tls.OkHostnameVerifier.verify(hostname, session)
            }
        val pass = rawPassword.orEmpty()
        if (originUrl != null) {
            WebDavDigestAuth.attachAuth(
                builder = builder,
                originScheme = originUrl.scheme,
                originHost = originUrl.host,
                originPort = originUrl.port,
                username = record.username,
                password = pass
            )
        } else {
            builder.authenticator(WebDavDigestAuth.createOkHttpAuthenticator(record.username, pass))
        }
        return builder.build()
    }

    fun buildOkHttpClient(
        record: SourceRecord,
        rawPassword: String?,
        trustedFingerprint: String? = null
    ): OkHttpClient = buildClientInternal(
        record = record,
        rawPassword = rawPassword,
        trustedFingerprint = trustedFingerprint,
        connectTimeoutSec = 12,
        readTimeoutSec = 25,
        writeTimeoutSec = 20
    )

    fun buildStreamingOkHttpClient(recordId: String): OkHttpClient {
        val record = findRecord(recordId) ?: throw WebDavAuthException("WebDAV 来源不存在或已移除")
        return buildClientInternal(
            record = record,
            rawPassword = resolvePassword(record.id),
            trustedFingerprint = resolveTrustedFingerprint(record),
            connectTimeoutSec = 15,
            readTimeoutSec = 45,
            writeTimeoutSec = 20
        )
    }

    fun buildFileUrl(record: SourceRecord, relativePath: String): String {
        val endpoint = WebDavUrlHelper.parseEndpoint(record.host, record.port, record.sharePath)
        return WebDavUrlHelper.buildUrl(endpoint, relativePath, isDir = false)
    }

    fun getPlayStream(
        recordId: String,
        relativePath: String,
        fileSize: Long = 0L,
        format: String = ""
    ): PlayStreamInfo {
        val record = findRecord(recordId) ?: throw WebDavAuthException("WebDAV 来源不存在或已移除")
        val url = buildFileUrl(record, relativePath)
        val variant = VideoVariant(
            resolution = "original",
            url = url,
            size = fileSize,
            format = format
        )
        return PlayStreamInfo(
            fid = relativePath,
            selected = variant,
            all = listOf(variant),
            defaultResolution = "original",
            expiresAt = 0L
        )
    }

    suspend fun downloadSubtitleToLocal(sub: SubtitleTrack): File = withContext(Dispatchers.IO) {
        if (sub.localPath.isNotBlank()) {
            val existing = File(sub.localPath)
            if (existing.exists() && existing.length() > 0L) return@withContext existing
        }
        val cacheKey = subtitleCacheKey(sub.provider, sub.fid)
        store.getCachedSubtitleFile(cacheKey, sub.name)?.let { cached ->
            val raw = cached.readBytes()
            val decoded = SubtitleDecoder.decodeBytes(raw)
            if (decoded != cached.readText(Charsets.UTF_8)) {
                cached.writeText(decoded, Charsets.UTF_8)
            }
            return@withContext cached
        }
        val recordId = parseWebDavRecordId(sub.provider) ?: throw WebDavAuthException("无效的 WebDAV 字幕来源")
        val bytes = downloadBytes(recordId, sub.fid)
        store.saveSubtitleUtf8(cacheKey, sub.name, bytes)
    }

    suspend fun testConnection(
        record: SourceRecord,
        rawPassword: String?,
        trustedFingerprint: String? = null
    ): Int = withContext(Dispatchers.IO) {
        val endpoint = WebDavUrlHelper.parseEndpoint(record.host, record.port, record.sharePath)
        val url = WebDavUrlHelper.buildUrl(endpoint, "/", isDir = true)
        val client = buildOkHttpClient(record, rawPassword, trustedFingerprint)
        val req = Request.Builder()
            .url(url)
            .method("PROPFIND", propfindBody)
            .header("Depth", "1")
            .header("Content-Type", "application/xml; charset=utf-8")
            .build()
        try {
            client.newCall(req).execute().use { resp ->
                when (resp.code) {
                    207, 200 -> {
                        val body = resp.body?.string().orEmpty()
                        val entries = WebDavXmlParser.parsePropfind(
                            xml = body,
                            requestedRelPath = "/",
                            basePath = endpoint.basePath,
                            providerKey = webDavProviderKey(record.id)
                        )
                        entries.size
                    }
                    401, 403 -> throw WebDavAuthException("认证失败（HTTP ${resp.code}），请检查用户名或密码")
                    404 -> throw Exception("根路径不存在（HTTP 404）")
                    405 -> throw Exception("服务器不支持 WebDAV PROPFIND（HTTP 405）")
                    else -> throw Exception("连接失败（HTTP ${resp.code}）")
                }
            }
        } catch (e: SSLException) {
            WebDavTlsHelper.unwrapUntrustedCert(e)?.let { throw it }
            throw e
        } catch (e: Exception) {
            WebDavTlsHelper.unwrapUntrustedCert(e)?.let { throw it }
            throw e
        }
    }

    suspend fun listDir(
        recordId: String,
        relativePath: String = "/"
    ): List<QuarkFileEntry> = withContext(Dispatchers.IO) {
        val record = findRecord(recordId) ?: throw WebDavAuthException("WebDAV 来源不存在或已移除")
        val endpoint = WebDavUrlHelper.parseEndpoint(record.host, record.port, record.sharePath)
        val url = WebDavUrlHelper.buildUrl(endpoint, relativePath, isDir = true)
        val client = buildOkHttpClient(
            record = record,
            rawPassword = resolvePassword(record.id),
            trustedFingerprint = resolveTrustedFingerprint(record)
        )
        val req = Request.Builder()
            .url(url)
            .method("PROPFIND", propfindBody)
            .header("Depth", "1")
            .header("Content-Type", "application/xml; charset=utf-8")
            .build()
        try {
            client.newCall(req).execute().use { resp ->
                when (resp.code) {
                    207, 200 -> {
                        val body = resp.body?.string().orEmpty()
                        WebDavXmlParser.parsePropfind(
                            xml = body,
                            requestedRelPath = relativePath,
                            basePath = endpoint.basePath,
                            providerKey = webDavProviderKey(record.id)
                        )
                    }
                    401, 403 -> throw WebDavAuthException("WebDAV 认证失败（HTTP ${resp.code}）")
                    else -> throw Exception("列目录失败（HTTP ${resp.code}）")
                }
            }
        } catch (e: SSLException) {
            WebDavTlsHelper.unwrapUntrustedCert(e)?.let { throw it }
            throw e
        } catch (e: Exception) {
            WebDavTlsHelper.unwrapUntrustedCert(e)?.let { throw it }
            throw e
        }
    }

    suspend fun downloadBytes(
        recordId: String,
        relativePath: String
    ): ByteArray = withContext(Dispatchers.IO) {
        val record = findRecord(recordId) ?: throw WebDavAuthException("WebDAV 来源不存在或已移除")
        val endpoint = WebDavUrlHelper.parseEndpoint(record.host, record.port, record.sharePath)
        val url = WebDavUrlHelper.buildUrl(endpoint, relativePath, isDir = false)
        val client = buildOkHttpClient(
            record = record,
            rawPassword = resolvePassword(record.id),
            trustedFingerprint = resolveTrustedFingerprint(record)
        )
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw Exception("下载失败（HTTP ${resp.code}）")
            resp.body?.bytes() ?: ByteArray(0)
        }
    }
}
