package com.quarkbox.app.data

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mserref.NtStatus
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2Dialect
import com.hierynomus.mssmb2.SMB2ImpersonationLevel
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.PipeShare
import com.hierynomus.smbj.share.File as SmbFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.EnumSet
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class SmbAuthException(message: String) : Exception(message)

class SmbShareEnumFailedException(message: String) : Exception(message)

interface SmbRandomAccessReader : Closeable {
    val fileSize: Long
    val encrypted: Boolean
    fun readAt(offset: Long, dest: ByteArray, destOffset: Int, length: Int): Int
}

data class SmbShareEntry(
    val name: String,
    val type: Int,
    val remark: String = ""
)

data class SmbEndpoint(
    val host: String,
    val port: Int,
    val shareName: String,
    val baseSubPath: String,
    val domain: String,
    val username: String
)

data class SmbResolvedTarget(
    val shareName: String,
    val subPath: String // "" for share root, or "Movies\\Sub"
)

object SmbPathHelper {

    fun parseEndpoint(
        hostInput: String,
        portInput: Int = 445,
        sharePathInput: String = "",
        usernameInput: String = ""
    ): SmbEndpoint {
        var h = hostInput.trim()
        require(h.isNotBlank()) { "服务器主机不能为空" }
        if (h.startsWith("smb://", ignoreCase = true)) {
            h = h.substring(6)
        }
        h = h.trimStart('/', '\\')
        val slashInHost = h.indexOfAny(charArrayOf('/', '\\'))
        var trailingFromHost = ""
        if (slashInHost >= 0) {
            trailingFromHost = h.substring(slashInHost + 1)
            h = h.substring(0, slashInHost)
        }
        val colonIdx = h.lastIndexOf(':')
        var port = if (portInput in 1..65535) portInput else 445
        if (colonIdx > 0 && !h.contains('[')) {
            val parsedPort = h.substring(colonIdx + 1).toIntOrNull()
            if (parsedPort != null && parsedPort in 1..65535) {
                port = parsedPort
                h = h.substring(0, colonIdx)
            }
        }
        h = h.trim()
        require(h.isNotBlank()) { "服务器主机不能为空" }

        val rawShare = sharePathInput.trim().ifBlank { trailingFromHost.trim() }
        val shareParts = rawShare
            .replace('\\', '/')
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." }
        val shareName = shareParts.firstOrNull().orEmpty()
        val baseSubPath = if (shareParts.size > 1) {
            shareParts.drop(1).joinToString("\\")
        } else {
            ""
        }

        val rawUser = usernameInput.trim()
        val (domain, user) = when {
            rawUser.contains('\\') -> {
                val idx = rawUser.indexOf('\\')
                rawUser.substring(0, idx).trim() to rawUser.substring(idx + 1).trim()
            }
            rawUser.contains('@') -> {
                val idx = rawUser.indexOf('@')
                rawUser.substring(idx + 1).trim() to rawUser.substring(0, idx).trim()
            }
            else -> "" to rawUser
        }

        return SmbEndpoint(
            host = h,
            port = port,
            shareName = shareName,
            baseSubPath = baseSubPath,
            domain = domain,
            username = user
        )
    }

    /**
     * Resolves a virtual relative path (rooted at `"/"`) into `(shareName, subPath)`.
     * Returns `null` when in auto-enumerated share mode and [relativePath] is `"/"`.
     */
    fun resolveTarget(endpoint: SmbEndpoint, relativePath: String): SmbResolvedTarget? {
        val parts = relativePath
            .replace('\\', '/')
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." }

        if (endpoint.shareName.isNotBlank()) {
            val baseParts = endpoint.baseSubPath
                .split('\\')
                .filter { it.isNotBlank() }
            val combined = (baseParts + parts).joinToString("\\")
            return SmbResolvedTarget(shareName = endpoint.shareName, subPath = combined)
        }

        if (parts.isEmpty()) return null
        val share = parts.first()
        val sub = parts.drop(1).joinToString("\\")
        return SmbResolvedTarget(shareName = share, subPath = sub)
    }

    fun joinChildRelPath(parentRelPath: String, childName: String): String {
        val cleanParent = parentRelPath.replace('\\', '/').trimEnd('/')
        val cleanChild = childName.trim().trim('/', '\\')
        return if (cleanParent.isEmpty() || cleanParent == "/") {
            "/$cleanChild"
        } else {
            "$cleanParent/$cleanChild"
        }
    }

    /** Keeps only non-special disk shares (`STYPE_DISKTREE` = 0, excluding `STYPE_SPECIAL` and `$` suffix). */
    fun isHiddenOrAdminShare(name: String, shareType: Int): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.endsWith("$")) return true
        // STYPE_SPECIAL = 0x80000000, base type mask = 0x0FFFFFFF (0 = STYPE_DISKTREE)
        if ((shareType and 0x80000000.toInt()) != 0) return true
        if ((shareType and 0x0FFFFFFF) != 0) return true
        return false
    }
}

/**
 * Pure Kotlin DCE/RPC client for `IPC$\srvsvc` `NetrShareEnum` (Level 1, opnum 15).
 * Runs directly on top of Apache-2.0 `smbj` NamedPipe without any GPL/LGPL dependency.
 */
object SmbSrvSvcRpc {

    private const val PTYPE_REQUEST: Byte = 0
    private const val PTYPE_RESPONSE: Byte = 2
    private const val PTYPE_FAULT: Byte = 3
    private const val PTYPE_BIND: Byte = 11
    private const val PTYPE_BIND_ACK: Byte = 12
    private const val PFC_FIRST_FRAG: Byte = 0x01
    private const val PFC_LAST_FRAG: Byte = 0x02
    private const val OPNUM_NET_SHARE_ENUM: Short = 15

    // SRVSVC UUID: 4b324fc8-1670-01d3-1278-5a47bf6ee188 v3.0 (little-endian mixed)
    private val SRVSVC_UUID = byteArrayOf(
        0xc8.toByte(), 0x4f, 0x32, 0x4b,
        0x70, 0x16,
        0xd3.toByte(), 0x01,
        0x12, 0x78,
        0x5a, 0x47, 0xbf.toByte(), 0x6e, 0xe1.toByte(), 0x88.toByte()
    )

    // NDR32 Transfer Syntax: 8a885d04-1ceb-11c9-9fe8-08002b104860 v2.0
    private val NDR32_UUID = byteArrayOf(
        0x04, 0x5d, 0x88.toByte(), 0x8a.toByte(),
        0xeb.toByte(), 0x1c,
        0xc9.toByte(), 0x11,
        0x9f.toByte(), 0xe8.toByte(),
        0x08, 0x00, 0x2b, 0x10, 0x48, 0x60
    )

    fun buildBindPdu(callId: Int = 1): ByteArray {
        val buf = ByteBuffer.allocate(72).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(5) // rpc_vers
        buf.put(0) // rpc_vers_minor
        buf.put(PTYPE_BIND)
        buf.put((PFC_FIRST_FRAG.toInt() or PFC_LAST_FRAG.toInt()).toByte())
        buf.putInt(0x10) // little-endian, ASCII, IEEE float
        buf.putShort(72) // frag_length
        buf.putShort(0) // auth_length
        buf.putInt(callId)
        buf.putShort(4280) // max_xmit_frag
        buf.putShort(4280) // max_recv_frag
        buf.putInt(0) // assoc_group_id
        buf.put(1) // n_context_elem
        buf.put(0); buf.put(0); buf.put(0) // reserved
        buf.putShort(0) // p_cont_id
        buf.put(1) // n_transfer_syn
        buf.put(0) // reserved
        buf.put(SRVSVC_UUID)
        buf.putShort(3); buf.putShort(0) // v3.0
        buf.put(NDR32_UUID)
        buf.putInt(2) // v2.0
        return buf.array()
    }

    fun buildNetShareEnumAllPdu(serverHost: String, callId: Int = 2): ByteArray {
        val unc = "\\\\${serverHost.trim().trimStart('\\')}"
        val uncChars = (unc + "\u0000").toByteArray(Charsets.UTF_16LE)
        val charCount = unc.length + 1
        val padAfterStr = (4 - (uncChars.size % 4)) % 4

        val stub = ByteBuffer.allocate(16 + uncChars.size + padAfterStr + 28)
            .order(ByteOrder.LITTLE_ENDIAN)
        // ServerUnc (unique pointer)
        stub.putInt(0x00020000) // referent id
        stub.putInt(charCount) // max count
        stub.putInt(0) // offset
        stub.putInt(charCount) // actual count
        stub.put(uncChars)
        repeat(padAfterStr) { stub.put(0) }
        // InfoStruct (SHARE_ENUM_STRUCT, level 1)
        stub.putInt(1) // level
        stub.putInt(1) // switch_is = 1
        stub.putInt(0x00020004) // ptr to SHARE_INFO_1_CONTAINER
        stub.putInt(0) // entries_read = 0
        stub.putInt(0) // buffer = NULL
        // PreferedMaximumLength = -1 (0xFFFFFFFF)
        stub.putInt(-1)
        // ResumeHandle = NULL
        stub.putInt(0)
        val stubBytes = stub.array()

        val totalLen = 24 + stubBytes.size
        val pdu = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        pdu.put(5) // rpc_vers
        pdu.put(0) // rpc_vers_minor
        pdu.put(PTYPE_REQUEST)
        pdu.put((PFC_FIRST_FRAG.toInt() or PFC_LAST_FRAG.toInt()).toByte())
        pdu.putInt(0x10)
        pdu.putShort(totalLen.toShort())
        pdu.putShort(0) // auth_length
        pdu.putInt(callId)
        pdu.putInt(stubBytes.size) // alloc_hint
        pdu.putShort(0) // p_cont_id
        pdu.putShort(OPNUM_NET_SHARE_ENUM)
        pdu.put(stubBytes)
        return pdu.array()
    }

    /**
     * Parses NDR stub bytes returned by `NetrShareEnum` Level 1 (`SHARE_INFO_1`).
     */
    fun parseNetShareEnumAllResponse(stubData: ByteArray): List<SmbShareEntry> {
        if (stubData.size < 24) return emptyList()
        val buf = ByteBuffer.wrap(stubData).order(ByteOrder.LITTLE_ENDIAN)

        fun align4() {
            val rem = buf.position() % 4
            if (rem != 0) {
                val skip = 4 - rem
                if (buf.remaining() >= skip) buf.position(buf.position() + skip)
            }
        }

        fun readNdrUnicodeString(): String {
            align4()
            if (buf.remaining() < 12) return ""
            val maxCount = buf.int
            val offset = buf.int
            val actualCount = buf.int
            if (actualCount < 0 || actualCount > 1024 || offset < 0 || maxCount < actualCount) return ""
            val byteLen = actualCount * 2
            if (buf.remaining() < byteLen) return ""
            val raw = ByteArray(byteLen)
            buf.get(raw)
            align4()
            return String(raw, Charsets.UTF_16LE).trimEnd('\u0000')
        }

        // InfoStruct: level (4), switch_is (4), ptr_container (4)
        buf.int // level
        buf.int // switch_is
        val containerPtr = buf.int
        if (containerPtr == 0 || buf.remaining() < 8) return emptyList()

        // Container: entries_read (4), ptr_array (4)
        val entriesRead = buf.int
        val arrayPtr = buf.int
        if (entriesRead <= 0 || arrayPtr == 0 || entriesRead > 4096 || buf.remaining() < 4) {
            return emptyList()
        }

        // Conformant array max_count (4)
        val maxCount = buf.int
        if (maxCount < 0 || maxCount > 4096) return emptyList()
        val count = minOf(entriesRead, maxCount)
        if (buf.remaining() < count * 12) return emptyList()

        // Fixed entries: (netname_ptr: 4, type: 4, remark_ptr: 4)
        data class RawEntry(val namePtr: Int, val type: Int, val remarkPtr: Int)
        val rawEntries = ArrayList<RawEntry>(count)
        for (i in 0 until count) {
            rawEntries.add(RawEntry(buf.int, buf.int, buf.int))
        }

        // Deferred strings in exact order
        val result = ArrayList<SmbShareEntry>(count)
        for (raw in rawEntries) {
            val name = if (raw.namePtr != 0) readNdrUnicodeString() else ""
            val remark = if (raw.remarkPtr != 0) readNdrUnicodeString() else ""
            if (name.isNotBlank()) {
                result.add(SmbShareEntry(name = name, type = raw.type, remark = remark))
            }
        }
        return result
    }

    fun enumerateShares(session: Session, serverHost: String): List<SmbShareEntry> {
        val pipeShare = session.connectShare("IPC$") as PipeShare
        pipeShare.use { ipc ->
            val pipe = ipc.open(
                "srvsvc",
                SMB2ImpersonationLevel.Impersonation,
                EnumSet.of(
                    AccessMask.GENERIC_READ,
                    AccessMask.GENERIC_WRITE,
                    AccessMask.MAXIMUM_ALLOWED
                ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            )
            pipe.use { p ->
                // 1. Bind
                val bindPdu = buildBindPdu(1)
                val bindResp = ByteArray(4096)
                val bindLen = p.transact(bindPdu, 0, bindPdu.size, bindResp, 0, bindResp.size)
                if (bindLen < 16 || bindResp[2] != PTYPE_BIND_ACK) {
                    throw SmbShareEnumFailedException("SRVSVC Bind 失败")
                }

                // 2. NetrShareEnum (handle multi-fragment DCE/RPC responses)
                val reqPdu = buildNetShareEnumAllPdu(serverHost, 2)
                p.write(reqPdu)

                val stubOut = ByteArrayOutputStream()
                val fragBuf = ByteArray(8192)
                while (true) {
                    val n = p.read(fragBuf)
                    if (n < 24) break
                    val hdr = ByteBuffer.wrap(fragBuf, 0, n).order(ByteOrder.LITTLE_ENDIAN)
                    val ptype = hdr.get(2)
                    val pfcFlags = hdr.get(3).toInt()
                    if (ptype == PTYPE_FAULT) {
                        throw SmbShareEnumFailedException("服务器拒绝共享枚举请求")
                    }
                    if (ptype != PTYPE_RESPONSE) {
                        throw SmbShareEnumFailedException("共享枚举响应异常")
                    }
                    val fragLen = (hdr.getShort(8).toInt() and 0xFFFF).coerceAtMost(n)
                    if (fragLen > 24) {
                        stubOut.write(fragBuf, 24, fragLen - 24)
                    }
                    if ((pfcFlags and PFC_LAST_FRAG.toInt()) != 0) break
                }

                val allShares = parseNetShareEnumAllResponse(stubOut.toByteArray())
                return allShares
                    .filterNot { SmbPathHelper.isHiddenOrAdminShare(it.name, it.type) }
                    .sortedBy { it.name.lowercase(Locale.US) }
            }
        }
    }
}

class SmbClient(private val store: AppStore) {

    companion object {
        const val SMBJ_VERSION = "0.15.0"
        const val SMB_PLAY_URI_SCHEME = "smb-qb"
        private const val MAX_SMALL_FILE_BYTES = 16L * 1024L * 1024L

        fun isSmb3Dialect(dialect: SMB2Dialect?): Boolean =
            dialect == SMB2Dialect.SMB_3_0 ||
                dialect == SMB2Dialect.SMB_3_0_2 ||
                dialect == SMB2Dialect.SMB_3_1_1

        fun buildPlayUri(recordId: String, relativePath: String): String {
            val encId = URLEncoder.encode(recordId, "UTF-8")
            val encPath = URLEncoder.encode(relativePath, "UTF-8")
            return "$SMB_PLAY_URI_SCHEME://$encId?path=$encPath"
        }

        fun parsePlayUri(uriString: String): Pair<String, String>? {
            val prefix = "$SMB_PLAY_URI_SCHEME://"
            if (!uriString.startsWith(prefix, ignoreCase = true)) return null
            val rest = uriString.substring(prefix.length)
            val qIdx = rest.indexOf('?')
            if (qIdx <= 0) return null
            val encId = rest.substring(0, qIdx)
            val query = rest.substring(qIdx + 1).substringBefore('#')
            val encPath = query.split('&')
                .firstOrNull { it.startsWith("path=") }
                ?.substringAfter("path=")
                ?: return null
            val recordId = runCatching { URLDecoder.decode(encId, "UTF-8") }.getOrNull()?.trim().orEmpty()
            val relPath = runCatching { URLDecoder.decode(encPath, "UTF-8") }.getOrNull().orEmpty()
            if (recordId.isBlank() || relPath.isBlank()) return null
            return recordId to relPath
        }

        fun subtitleCacheKey(provider: String, relativePath: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$provider|$relativePath".toByteArray(Charsets.UTF_8))
            val hex = digest.joinToString("") { "%02x".format(it) }
            return "smb_${hex.take(24)}"
        }

        fun buildConfig(encryptData: Boolean = false, requireSigning: Boolean = false): SmbConfig =
            SmbConfig.builder()
                .withSecurityProvider(BCSecurityProvider())
                .withSigningRequired(requireSigning)
                .withEncryptData(encryptData)
                .withTimeout(15, TimeUnit.SECONDS)
                .withSoTimeout(20, TimeUnit.SECONDS)
                .build()
    }

    fun findRecord(recordId: String): SourceRecord? =
        store.config.sources.firstOrNull {
            it.id == recordId && it.type.equals("smb", ignoreCase = true)
        }

    fun resolvePassword(recordId: String): String =
        SourceCredentialStore.getPassword(store.appContext, recordId).orEmpty()

    private fun translateAuthError(t: Throwable): Throwable {
        if (t is SMBApiException) {
            when (t.status) {
                NtStatus.STATUS_LOGON_FAILURE,
                NtStatus.STATUS_PASSWORD_EXPIRED,
                NtStatus.STATUS_ACCOUNT_DISABLED,
                NtStatus.STATUS_LOGON_TYPE_NOT_GRANTED -> {
                    return SmbAuthException("SMB 认证失败（${t.status.name}），请检查用户名或密码")
                }
                else -> Unit
            }
        }
        return t
    }

    private fun isAccessDenied(t: Throwable): Boolean =
        t is SMBApiException && t.status == NtStatus.STATUS_ACCESS_DENIED

    private fun <T> withDiskShare(
        endpoint: SmbEndpoint,
        password: String,
        shareName: String,
        block: (DiskShare) -> T
    ): T {
        fun attempt(encrypt: Boolean): Pair<Boolean, Result<T>> {
            var canEncrypt = false
            val res = runCatching {
                SMBClient(buildConfig(encryptData = encrypt)).use { client ->
                    client.connect(endpoint.host, endpoint.port).use { conn ->
                        // On SMB 3.1.1, ConnectionContext.supportsEncryption() is false unless the client
                        // offered encryption in negotiate (so cipherId != null). Check negotiated dialect directly.
                        canEncrypt = isSmb3Dialect(conn.connectionContext.negotiatedProtocol.dialect)
                        val auth = AuthenticationContext(endpoint.username, password.toCharArray(), endpoint.domain)
                        conn.authenticate(auth).use { session ->
                            (session.connectShare(shareName) as DiskShare).use { share ->
                                block(share)
                            }
                        }
                    }
                }
            }
            return canEncrypt to res
        }

        val (canEncrypt, first) = attempt(encrypt = false)
        if (first.isSuccess) return first.getOrThrow()
        val firstErr = first.exceptionOrNull()!!
        // Round 2c finding: Windows shares with EncryptData=True reject unencrypted tree-connect with STATUS_ACCESS_DENIED.
        if (canEncrypt && isAccessDenied(firstErr)) {
            val (_, retry) = attempt(encrypt = true)
            if (retry.isSuccess) return retry.getOrThrow()
            throw translateAuthError(retry.exceptionOrNull()!!)
        }
        throw translateAuthError(firstErr)
    }

    suspend fun listShares(record: SourceRecord, rawPassword: String): List<SmbShareEntry> =
        withContext(Dispatchers.IO) {
            val endpoint = SmbPathHelper.parseEndpoint(record.host, record.port, record.sharePath, record.username)
            fun attempt(encrypt: Boolean): Pair<Boolean, Result<List<SmbShareEntry>>> {
                var canEncrypt = false
                val res = runCatching {
                    SMBClient(buildConfig(encryptData = encrypt)).use { client ->
                        client.connect(endpoint.host, endpoint.port).use { conn ->
                            canEncrypt = isSmb3Dialect(conn.connectionContext.negotiatedProtocol.dialect)
                            val auth = AuthenticationContext(endpoint.username, rawPassword.toCharArray(), endpoint.domain)
                            conn.authenticate(auth).use { session ->
                                SmbSrvSvcRpc.enumerateShares(session, endpoint.host)
                            }
                        }
                    }
                }
                return canEncrypt to res
            }

            val (canEncrypt, first) = attempt(encrypt = false)
            if (first.isSuccess) return@withContext first.getOrThrow()
            val err = first.exceptionOrNull()!!
            if (canEncrypt && isAccessDenied(err)) {
                val (_, retry) = attempt(encrypt = true)
                if (retry.isSuccess) return@withContext retry.getOrThrow()
                val retryErr = translateAuthError(retry.exceptionOrNull()!!)
                if (retryErr is SmbAuthException) throw retryErr
                throw SmbShareEnumFailedException("无法自动列出共享目录，请在「共享路径」中手动填写共享名（如 Movies）")
            }
            val translated = translateAuthError(err)
            if (translated is SmbAuthException) throw translated
            throw SmbShareEnumFailedException(
                "无法自动列出共享目录，请在「共享路径」中手动填写共享名（如 Movies）"
            )
        }

    suspend fun testConnection(record: SourceRecord, rawPassword: String): Int =
        withContext(Dispatchers.IO) {
            val endpoint = SmbPathHelper.parseEndpoint(record.host, record.port, record.sharePath, record.username)
            if (endpoint.shareName.isBlank()) {
                val shares = listShares(record, rawPassword)
                if (shares.isEmpty()) {
                    throw SmbShareEnumFailedException("未发现可用共享目录，请在「共享路径」中手动填写共享名（如 Movies）")
                }
                shares.size
            } else {
                withDiskShare(endpoint, rawPassword, endpoint.shareName) { share ->
                    share.list(endpoint.baseSubPath).count { it.fileName != "." && it.fileName != ".." }
                }
            }
        }

    suspend fun listDir(
        recordId: String,
        relativePath: String = "/"
    ): List<QuarkFileEntry> = withContext(Dispatchers.IO) {
        val record = findRecord(recordId) ?: throw SmbAuthException("SMB 来源不存在或已移除")
        val pass = resolvePassword(record.id)
        val endpoint = SmbPathHelper.parseEndpoint(record.host, record.port, record.sharePath, record.username)
        val target = SmbPathHelper.resolveTarget(endpoint, relativePath)
        val provKey = smbProviderKey(record.id)

        if (target == null) {
            return@withContext listShares(record, pass).map { s ->
                val rel = "/${s.name}"
                QuarkFileEntry(
                    fid = rel,
                    name = s.name,
                    size = 0L,
                    isDir = true,
                    updatedAt = 0L,
                    path = rel,
                    provider = provKey
                )
            }
        }

        withDiskShare(endpoint, pass, target.shareName) { share ->
            share.list(target.subPath)
                .filter { it.fileName != "." && it.fileName != ".." }
                .map { info ->
                    val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                    val childRel = SmbPathHelper.joinChildRelPath(relativePath, info.fileName)
                    val updatedAt = runCatching { info.changeTime.toEpochMillis() }.getOrDefault(0L)
                    QuarkFileEntry(
                        fid = childRel,
                        name = info.fileName,
                        size = if (isDir) 0L else info.endOfFile,
                        isDir = isDir,
                        updatedAt = updatedAt,
                        path = childRel,
                        provider = provKey
                    )
                }
                .sortedWith(compareByDescending<QuarkFileEntry> { it.isDir }.thenBy { it.name.lowercase(Locale.US) })
        }
    }

    suspend fun downloadBytes(
        recordId: String,
        relativePath: String,
        maxBytes: Long = MAX_SMALL_FILE_BYTES
    ): ByteArray = withContext(Dispatchers.IO) {
        val record = findRecord(recordId) ?: throw SmbAuthException("SMB 来源不存在或已移除")
        val pass = resolvePassword(record.id)
        val endpoint = SmbPathHelper.parseEndpoint(record.host, record.port, record.sharePath, record.username)
        val target = SmbPathHelper.resolveTarget(endpoint, relativePath)
            ?: throw IllegalArgumentException("无效的 SMB 文件路径：$relativePath")

        withDiskShare(endpoint, pass, target.shareName) { share ->
            share.openFile(
                target.subPath,
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            ).use { file: SmbFile ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(65536)
                var offset = 0L
                while (offset < maxBytes) {
                    val toRead = minOf(buf.size.toLong(), maxBytes - offset).toInt()
                    val n = file.read(buf, offset, 0, toRead)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    offset += n
                }
                out.toByteArray()
            }
        }
    }

    fun getPlayStream(
        recordId: String,
        relativePath: String,
        fileSize: Long = 0L,
        format: String = ""
    ): PlayStreamInfo {
        if (findRecord(recordId) == null) throw SmbAuthException("SMB 来源不存在或已移除")
        val variant = VideoVariant(
            resolution = "original",
            url = buildPlayUri(recordId, relativePath),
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
        val recordId = parseSmbRecordId(sub.provider) ?: throw SmbAuthException("无效的 SMB 字幕来源")
        val bytes = downloadBytes(recordId, sub.fid)
        store.saveSubtitleUtf8(cacheKey, sub.name, bytes)
    }

    /**
     * Opens a persistent random-access SMB file session for streaming/seeking.
     * Automatically retries with SMB3 encryption when an encrypted share rejects unencrypted tree-connect.
     */
    fun openRandomAccessReader(
        recordId: String,
        relativePath: String,
        preferEncrypted: Boolean = false
    ): SmbRandomAccessReader {
        val record = findRecord(recordId) ?: throw SmbAuthException("SMB 来源不存在或已移除")
        val pass = resolvePassword(record.id)
        val endpoint = SmbPathHelper.parseEndpoint(record.host, record.port, record.sharePath, record.username)
        val target = SmbPathHelper.resolveTarget(endpoint, relativePath)
            ?: throw IllegalArgumentException("无效的 SMB 文件路径：$relativePath")

        fun openOnce(encrypt: Boolean): Pair<Boolean, Result<SmbRandomAccessReader>> {
            var canEncrypt = false
            var client: SMBClient? = null
            var conn: com.hierynomus.smbj.connection.Connection? = null
            var session: Session? = null
            var share: DiskShare? = null
            var file: SmbFile? = null

            fun cleanupHandles() {
                runCatching { file?.close() }
                runCatching { share?.close() }
                runCatching { session?.close() }
                runCatching { conn?.close() }
                runCatching { client?.close() }
            }

            val res = runCatching {
                val c = SMBClient(buildConfig(encryptData = encrypt))
                client = c
                val cn = c.connect(endpoint.host, endpoint.port)
                conn = cn
                // On SMB 3.1.1, ConnectionContext.supportsEncryption() is false unless cipher was offered.
                canEncrypt = isSmb3Dialect(cn.connectionContext.negotiatedProtocol.dialect)
                val auth = AuthenticationContext(endpoint.username, pass.toCharArray(), endpoint.domain)
                val s = cn.authenticate(auth)
                session = s
                val sh = s.connectShare(target.shareName) as DiskShare
                share = sh
                val f = sh.openFile(
                    target.subPath,
                    EnumSet.of(AccessMask.GENERIC_READ),
                    null,
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_OPEN,
                    null
                )
                file = f
                val size = f.fileInformation.standardInformation.endOfFile
                val ownedFile = f
                val ownedShare = sh
                val ownedSession = s
                val ownedConn = cn
                val ownedClient = c
                val closed = AtomicBoolean(false)

                object : SmbRandomAccessReader {
                    override val fileSize: Long = size
                    override val encrypted: Boolean = encrypt

                    override fun readAt(offset: Long, dest: ByteArray, destOffset: Int, length: Int): Int {
                        return ownedFile.read(dest, offset, destOffset, length)
                    }

                    override fun close() {
                        if (!closed.compareAndSet(false, true)) return
                        runCatching { ownedFile.close() }
                        runCatching { ownedShare.close() }
                        runCatching { ownedSession.close() }
                        runCatching { ownedConn.close() }
                        runCatching { ownedClient.close() }
                    }
                }
            }
            if (res.isFailure) {
                cleanupHandles()
            }
            return canEncrypt to res
        }

        val (canEncrypt, first) = openOnce(encrypt = preferEncrypted)
        if (first.isSuccess) return first.getOrThrow()
        val firstErr = first.exceptionOrNull()!!
        if (!preferEncrypted && canEncrypt && isAccessDenied(firstErr)) {
            val (_, retry) = openOnce(encrypt = true)
            if (retry.isSuccess) return retry.getOrThrow()
            throw translateAuthError(retry.exceptionOrNull()!!)
        }
        throw translateAuthError(firstErr)
    }
}
