package com.quarkbox.app.data

import android.content.Context
import android.util.Base64
import android.util.Log
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.zip.ZipFile

/** 射手网 API 业务错误（message 直接面向用户展示，绝不包含 token） */
class AssrtException(message: String) : Exception(message)

/**
 * 3.7 射手网（assrt.net）字幕服务：
 *  - Token：Android Keystore AES/GCM 加密后存本地 prefs。绝不硬编码、绝不入 Git、日志绝不打印。
 *  - 接口：GET https://api.assrt.net/v1/sub/search?q=...&cnt=15&pos=0
 *          GET https://api.assrt.net/v1/sub/detail?id=...
 *    Token 走 Authorization: Bearer 请求头（不进 URL，避免出现在任何 URL 日志/报错里）。
 *  - H28 修正：搜索响应字段是 sub.subs（不是 sub.sublist），语言在 lang.desc；
 *    搜索结果不带 filelist，下载地址必须走 detail 接口取 sub.subs[0].filelist / url。
 *  - 配额 20 次/分钟 → 每部影片只搜一次，结果按影片键缓存（内存），重复打开直接用缓存。
 *  - 下载可能是 zip/rar → 按文件头魔数识别解压取 srt/ass/ssa；编码可能 GBK → SubtitleDecoder.decodeBytes 统一转 UTF-8。
 */
object AssrtSubtitleService {

    private const val TAG = "AssrtSub"
    private const val PREF_NAME = "qplayer_secure_prefs"
    private const val PREF_TOKEN_ENC = "assrt_token_enc"
    private const val KS_ALIAS = "qplayer_assrt_token_key"
    private const val BASE = "https://api.assrt.net/v1"

    data class AssrtResult(
        val id: String,
        val name: String,
        val langDesc: String,
        val downloads: Int,
        /** 搜索响应里已带的下载直链（射手网搜索结果不含，为空时用 detail 接口取） */
        val fileUrl: String?,
        val fileName: String?,
        val subtype: String = ""
    )

    data class LoadedSubtitle(
        val display: String,
        val cues: List<SubtitleCue>,
        val isAss: Boolean = false
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    // —— 内存缓存：按影片键存搜索结果 / 按 mediaKey+字幕id 存已解析字幕 ——
    private val searchCache = LinkedHashMap<String, List<AssrtResult>>()
    private val subCache = LinkedHashMap<String, LoadedSubtitle>()
    private val lastSearchAt = AtomicLong(0L)

    // ==================== Token 管理（Keystore 加密） ====================

    fun hasToken(context: Context): Boolean = getToken(context) != null

    /** 只显示末 4 位；不足 8 位或无 token 返回 null（界面上不显示掩码） */
    fun maskToken(context: Context): String? {
        val t = getToken(context) ?: return null
        return if (t.length < 8) null else "••••••••${t.takeLast(4)}"
    }

    fun saveToken(context: Context, raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.length !in 16..128) return false   // 射手网 token 为 32 位十六进制，宽容校验
        val enc = runCatching { encrypt(context, trimmed) }.getOrNull() ?: return false
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(PREF_TOKEN_ENC, enc).apply()
        return true
    }

    fun clearToken(context: Context) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().remove(PREF_TOKEN_ENC).apply()
    }

    /** 供应用内使用；严禁打印到日志 */
    fun getToken(context: Context): String? {
        val enc = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(PREF_TOKEN_ENC, null) ?: return null
        return runCatching { decrypt(context, enc) }.getOrNull()
    }

    private fun keystoreKey(): SecretKey {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KS_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KS_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun encrypt(context: Context, plain: String): String {
        val key = keystoreKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val buf = ByteArray(iv.size + ct.size)
        iv.copyInto(buf); ct.copyInto(buf, iv.size)
        return Base64.encodeToString(buf, Base64.NO_WRAP)
    }

    private fun decrypt(context: Context, stored: String): String {
        val buf = Base64.decode(stored, Base64.NO_WRAP)
        val iv = buf.copyOfRange(0, 12)
        val ct = buf.copyOfRange(12, buf.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    // ==================== 搜索（按影片缓存 + 限速） ====================

    /**
     * 搜索字幕。20 次/分钟配额：同一影片键直接用缓存；两次真实请求至少间隔 3.2s。
     * force = true 用于用户手动「重试/换一批」。
     * 返回 Result：成功 = 字幕列表（可为空列表，表示确实没有结果）；失败 = AssrtException（明确原因）。
     */
    suspend fun search(token: String, query: String, force: Boolean = false): Result<List<AssrtResult>> =
        withContext(Dispatchers.IO) {
            val raw = query.trim()
            if (raw.isBlank()) return@withContext Result.failure(AssrtException("缺少片名，无法搜索"))
            if (token.isBlank()) return@withContext Result.failure(AssrtException("未配置射手网 Token"))
            val key = raw.lowercase()
            if (!force) {
                synchronized(searchCache) { searchCache[key] }?.let { return@withContext Result.success(it) }
            }
            // 简单限速：距上次真实请求 < 3.2s 就等待
            val wait = lastSearchAt.get() + 3_200L - System.currentTimeMillis()
            if (wait > 0) Thread.sleep(wait)
            lastSearchAt.set(System.currentTimeMillis())
            // 射手网要求关键词至少 3 个字符（否则返回 101）；过短时重复关键词补足，仍可命中
            val q = if (raw.length >= 3) raw else "$raw $raw"
            val result = runCatching {
                val root = requestApi("$BASE/sub/search?q=${urlEncode(q)}&cnt=15&pos=0", token)
                parseSearchResponse(root)
            }
            result.onSuccess { list ->
                synchronized(searchCache) {
                    searchCache[key] = list
                    if (searchCache.size > 24) searchCache.remove(searchCache.keys.first())
                }
            }
            result
        }

    private fun parseSearchResponse(root: JSONObject): List<AssrtResult> {
        val out = ArrayList<AssrtResult>()
        val sub = root.optJSONObject("sub") ?: return out
        // H28：真实字段为 sub.subs（旧代码读 sub.sublist 永远为空）
        val arr = sub.optJSONArray("subs") ?: return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "")
            if (id.isBlank()) continue
            val name = o.optString("native_name", "")
                .ifBlank { o.optString("videoname", "") }
                .ifBlank { o.optString("title", "") }
            val revision = o.optString("revision", "").trim()
            val fullName = when {
                revision.isBlank() || name.contains(revision) -> name
                else -> "$name $revision"
            }
            // H28：语言描述在 lang.desc（旧代码读顶层 langu_name 数组，永远为空）
            val langObj = o.optJSONObject("lang")
            var langs = langObj?.optString("desc", "").orEmpty().trim()
            if (langs.isBlank()) {
                val ll = langObj?.optJSONObject("langlist")
                if (ll != null) {
                    val sb = StringBuilder()
                    val it = ll.keys()
                    while (it.hasNext()) {
                        val k = it.next()
                        if (sb.isNotEmpty()) sb.append(" / ")
                        sb.append(k)
                    }
                    langs = sb.toString()
                }
            }
            val downs = o.optString("vote_score", "0").toIntOrNull() ?: 0
            out.add(
                AssrtResult(
                    id = id,
                    name = fullName.ifBlank { "字幕 #$id" },
                    langDesc = langs,
                    downloads = downs,
                    fileUrl = null,
                    fileName = null,
                    subtype = o.optString("subtype", "")
                )
            )
        }
        return sortByLanguagePreference(out)
    }

    /** 排序：简体优先 → 简繁/双语 → 繁体靠后；同语言按评分/下载量 */
    private fun sortByLanguagePreference(list: List<AssrtResult>): List<AssrtResult> =
        list.sortedWith(
            compareBy<AssrtResult> { languageScore(it) }.thenByDescending { it.downloads }
        )

    private fun languageScore(r: AssrtResult): Int {
        val s = (r.name + " " + r.langDesc).lowercase()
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

    // ==================== 字幕文件获取（detail → 下载 → 解压 → 解析） ====================

    /**
     * 加载一条字幕：优先用搜索结果里的直链，否则调 detail 拿 sub.subs[0] 的下载地址。
     * zip/rar 按魔数识别解压取体积最大的 srt/ass/ssa；解码/解析交给 SubtitleDecoder（含 GBK→UTF-8）。
     * 成功结果按 mediaKey + 字幕 id 缓存；失败返回 AssrtException 明确原因（不缓存失败）。
     */
    suspend fun loadSubtitle(token: String, result: AssrtResult, mediaKey: String): Result<LoadedSubtitle> =
        withContext(Dispatchers.IO) {
            val cacheKey = "$mediaKey|${result.id}"
            synchronized(subCache) { subCache[cacheKey] }?.let { return@withContext Result.success(it) }
            runCatching {
                if (token.isBlank()) throw AssrtException("未配置射手网 Token")
                var url = result.fileUrl
                var fname = result.fileName
                if (url.isNullOrBlank()) {
                    val detail = requestApi("$BASE/sub/detail?id=${urlEncode(result.id)}", token)
                    val pair = parseDetailFileUrl(detail)
                        ?: throw AssrtException("详情无可用下载地址")
                    url = pair.first
                    fname = pair.second
                }
                val bytes = httpDownload(url)
                if (bytes.isEmpty()) throw AssrtException("字幕文件下载为空")
                val extracted = extractSubtitleFile(bytes, fname ?: "subtitle.zip")
                    ?: throw AssrtException("压缩包解压失败或无字幕")
                val innerName = extracted.first
                val subtitleBytes = extracted.second
                val display = (fname ?: result.name).substringBeforeLast('.').takeLast(48)
                    .ifBlank { innerName.substringBeforeLast('.').takeLast(48) }
                    .ifBlank { result.name.takeLast(48) }
                val decoded = SubtitleDecoder.decodeBytes(subtitleBytes)
                val extHint = innerName.substringAfterLast('.', "srt").lowercase()
                val isAss = SubtitleDecoder.isAssFormat(decoded, extHint)
                val cues = SubtitleDecoder.parseCues(decoded, extHint)
                if (cues.isEmpty()) throw AssrtException("字幕解析失败（无时间轴）")
                val loaded = LoadedSubtitle(display, cues, isAss)
                synchronized(subCache) {
                    subCache[cacheKey] = loaded
                    if (subCache.size > 12) subCache.remove(subCache.keys.first())
                }
                loaded
            }
        }

    /** detail 响应 → (下载地址, 文件名)。取 sub.subs[0].filelist 中体积最大的条目，回退到 subs[0].url */
    private fun parseDetailFileUrl(root: JSONObject): Pair<String, String>? {
        val subObj = root.optJSONObject("sub") ?: return null
        // H28：真实结构是 sub.subs[0].filelist（旧代码读 sub.subtitle.filelist 永远为 null）
        val arr = subObj.optJSONArray("subs") ?: return null
        val st = arr.optJSONObject(0) ?: return null
        var url: String? = null
        var fname: String? = null
        val fl = st.optJSONArray("filelist")
        if (fl != null) {
            var best: JSONObject? = null
            var bestSize = -1L
            for (i in 0 until fl.length()) {
                val f = fl.optJSONObject(i) ?: continue
                val sz = f.optString("s", f.optString("size", "0")).toLongOrNull() ?: 0L
                if (best == null || sz > bestSize) {
                    best = f
                    bestSize = sz
                }
            }
            best?.let { b ->
                url = b.optString("url", "").ifBlank { null }
                fname = b.optString("f", "").ifBlank { b.optString("filename", "").ifBlank { null } }
            }
        }
        if (url.isNullOrBlank()) url = st.optString("url", "").ifBlank { null }
        if (fname.isNullOrBlank()) fname = st.optString("filename", "").ifBlank { null }
        if (url.isNullOrBlank()) return null
        return url to (fname ?: "subtitle.zip")
    }

    /**
     * 压缩包 / 裸字幕识别：优先看文件头魔数（PK.. zip / Rar! rar），不盲信扩展名。
     * 返回 (包内字幕文件名, 字幕字节)。
     */
    private fun extractSubtitleFile(bytes: ByteArray, name: String): Pair<String, ByteArray>? {
        val lower = name.lowercase()
        val isZip = bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte() || bytes[2] == 0x07.toByte())
        val isRar = bytes.size >= 4 && bytes[0] == 0x52.toByte() && bytes[1] == 0x61.toByte() &&
            bytes[2] == 0x72.toByte() && bytes[3] == 0x21.toByte()
        return when {
            isZip -> unzipPick(bytes)
            isRar -> unrarPick(bytes)
            lower.endsWith(".zip") -> unzipPick(bytes)
            lower.endsWith(".rar") -> unrarPick(bytes)
            else -> name.ifBlank { "subtitle.srt" } to bytes
        }
    }

    private fun unzipPick(bytes: ByteArray): Pair<String, ByteArray>? = runCatching {
        val tmp = File.createTempFile("assrt", ".zip")
        try {
            tmp.writeBytes(bytes)
            ZipFile(tmp).use { zf ->
                var bestName: String? = null
                var bestSize = -1L
                val entries = zf.entries().toList()
                for (e in entries) {
                    if (e.isDirectory) continue
                    val n = e.name.lowercase()
                    if ((n.endsWith(".srt") || n.endsWith(".ass") || n.endsWith(".ssa") || n.endsWith(".vtt")) && e.size > bestSize) {
                        bestName = e.name; bestSize = e.size
                    }
                }
                val pick = bestName ?: return null
                pick to zf.getInputStream(zf.getEntry(pick)).readBytes()
            }
        } finally { tmp.delete() }
    }.getOrNull()

    private fun unrarPick(bytes: ByteArray): Pair<String, ByteArray>? = runCatching {
        val tmp = File.createTempFile("assrt", ".rar")
        try {
            tmp.writeBytes(bytes)
            val archive = com.github.junrar.Archive(tmp)
            archive.use { ar ->
                var bestEntry: com.github.junrar.rarfile.FileHeader? = null
                var bestSize = -1L
                var fh = ar.nextFileHeader()
                while (fh != null) {
                    val n = fh.fileNameString.lowercase()
                    if ((n.endsWith(".srt") || n.endsWith(".ass") || n.endsWith(".ssa") || n.endsWith(".vtt")) && fh.fullUnpackSize > bestSize) {
                        bestEntry = fh; bestSize = fh.fullUnpackSize
                    }
                    fh = ar.nextFileHeader()
                }
                val pick = bestEntry ?: return null
                val os = java.io.ByteArrayOutputStream()
                ar.extractFile(pick, os)
                pick.fileNameString to os.toByteArray()
            }
        } finally { tmp.delete() }
    }.getOrNull()

    // ==================== HTTP ====================

    /** 调射手网 API：统一处理网络异常 / HTTP 状态 / status 错误码 → 抛出面向用户的 AssrtException */
    private fun requestApi(url: String, token: String): JSONObject {
        val req = Request.Builder().url(url)
            .header("User-Agent", "Qplayer-Android/3.4.0")
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $token")
            .build()
        val code: Int
        val body: String
        try {
            client.newCall(req).execute().use { resp ->
                code = resp.code
                body = resp.body?.string() ?: ""
            }
        } catch (e: java.io.IOException) {
            throw AssrtException("网络连接失败，请检查网络")
        }
        val json = runCatching { JSONObject(body) }.getOrNull()
        if (json == null) {
            throw AssrtException(
                if (code in 200..299) "返回内容异常（非 JSON）"
                else "请求失败（HTTP $code）"
            )
        }
        val status = json.optString("status", "-1").toIntOrNull() ?: -1
        if (status != 0 || code !in 200..299) {
            throw AssrtException(describeError(if (status != 0) status else code, json))
        }
        return json
    }

    /** 错误码 → 明确中文提示（不拼接可能含敏感信息的原始响应） */
    private fun describeError(code: Int, json: JSONObject): String {
        // 实测错误响应形如 {"status":20001,"errmsg":"invalid token"}；兼容 error 字段
        val serverMsg = when (val err = json.opt("error")) {
            is JSONObject -> err.optString("message", "").ifBlank { err.optString("error", "") }
            is String -> err
            else -> ""
        }.ifBlank { json.optString("errmsg", "") }.trim()
        return when (code) {
            101 -> "关键词过短（至少3字）"
            1 -> "搜索参数有误"
            20000 -> "请求参数有误"
            20001 -> "Token 无效或已失效"
            20400 -> "请求被拒绝，请检查权限"
            20900 -> "请求被拒绝，请稍后再试"
            30000, 30001, 30002, 30300 -> "服务器繁忙，请稍后再试"
            30900 -> "配额已用尽，请稍后再试"
            else -> serverMsg.takeIf { it.isNotBlank() && it.length <= 60 }
                ?.let { it }
                ?: "请求失败（码 $code）"
        }
    }

    private fun httpDownload(url: String): ByteArray {
        val req = Request.Builder().url(url)
            .header("User-Agent", "Qplayer-Android/3.4.0")
            .build()
        try {
            client.newCall(req).execute().use { resp ->
                if (resp.code !in 200..299) throw AssrtException("字幕下载失败（${resp.code}）")
                val src: InputStream = resp.body?.byteStream() ?: return ByteArray(0)
                val buf = java.io.ByteArrayOutputStream()
                src.copyTo(buf, 64 * 1024)
                return buf.toByteArray()
            }
        } catch (e: AssrtException) {
            throw e
        } catch (e: java.io.IOException) {
            throw AssrtException("字幕下载失败，请检查网络")
        }
    }

    private fun urlEncode(s: String): String =
        java.net.URLEncoder.encode(s, "UTF-8")

    private fun md5(s: String): String =
        MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
