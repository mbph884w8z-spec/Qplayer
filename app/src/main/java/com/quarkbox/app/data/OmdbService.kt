package com.quarkbox.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * H21：OMDb 外部评分服务（IMDb / 烂番茄 / Metacritic）。
 *
 * 安全约定：
 *  - API Key 由用户在设置页「OMDb API Key」输入，经 Android Keystore AES/GCM 加密后存本地
 *    SharedPreferences；绝不硬编码进源码、绝不提交 Git、绝不写入日志、绝不出现在界面明文（仅显示末 4 位）。
 *  - 请求 URL 含 key，任何日志/异常信息都不打印 URL 或 key。
 *  - 免费额度每天 1000 次：只在刮削/识别时或详情页本地无评分且已有 IMDb ID 时查一次，
 *    查过（含 OMDb 明确返回找不到/无评分）写 omdbChecked=true 存本地，之后不再重查。
 */
object OmdbService {

    private const val TAG = "Omdb"
    private const val PREF_NAME = "qplayer_secure_prefs"
    private const val PREF_KEY_ENC = "omdb_api_key_enc"
    private const val KS_ALIAS = "qplayer_omdb_key"
    private const val BASE = "https://www.omdbapi.com/"

    data class OmdbRatings(
        val imdbRating: String = "",
        val rottenTomatoes: String = "",
        val metacritic: String = ""
    ) {
        val isEmpty: Boolean get() = imdbRating.isBlank() && rottenTomatoes.isBlank() && metacritic.isBlank()
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    // ==================== API Key 管理（Keystore 加密） ====================

    fun maskKey(context: Context): String? {
        val k = getKey(context) ?: return null
        return if (k.length < 8) null else "••••••••${k.takeLast(4)}"
    }

    fun saveKey(context: Context, raw: String): Boolean {
        val trimmed = raw.trim()
        // OMDb key 通常为 8 位字母数字；宽容校验 8..64 位且不含空白
        if (trimmed.length !in 8..64 || trimmed.any { it.isWhitespace() }) return false
        val enc = runCatching { encrypt(context, trimmed) }
            .onFailure { Log.w(TAG, "OMDb key encrypt failed: ${it.javaClass.simpleName}") }
            .getOrNull() ?: return false
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(PREF_KEY_ENC, enc).apply()
        return true
    }

    fun clearKey(context: Context) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().remove(PREF_KEY_ENC).apply()
    }

    /** 仅供应用内查询使用；严禁打印到日志或展示到界面 */
    fun getKey(context: Context): String? {
        val enc = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(PREF_KEY_ENC, null) ?: return null
        return runCatching { decrypt(context, enc) }
            .onFailure { Log.w(TAG, "OMDb key decrypt failed: ${it.javaClass.simpleName}") }
            .getOrNull()?.takeIf { it.isNotBlank() }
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
        val key = keystoreKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    // ==================== 评分查询 ====================

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /**
     * 按 IMDb ID 查询 OMDb，一次拿 IMDb 评分、烂番茄评分、Metacritic（Ratings 数组里有就取）。
     *
     * 返回语义：
     *  - Result.success(ratings)：请求成功；ratings 可能为空（OMDb 明确查不到 / 无评分），
     *    调用方应标记已查过，避免重复消耗额度；
     *  - Result.failure：网络失败 / HTTP 非 2xx / Key 无效 / 额度用尽等，调用方不标记已查，之后可重试。
     */
    suspend fun fetchRatings(imdbId: String, apiKey: String): Result<OmdbRatings?> = withContext(Dispatchers.IO) {
        runCatching {
            val id = imdbId.trim()
            if (!id.startsWith("tt")) return@runCatching null
            val url = "$BASE?apikey=${enc(apiKey)}&i=${enc(id)}"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    // 不打印异常/URL（含 key）
                    Log.w(TAG, "OMDb HTTP ${res.code} imdb=$id")
                    throw java.io.IOException("OMDb HTTP ${res.code}")
                }
                val body = res.body?.string().orEmpty()
                val json = JSONObject(body)
                if (json.optString("Response").equals("False", ignoreCase = true)) {
                    val err = json.optString("Error")
                    val errLower = err.lowercase()
                    // Key 无效 / 额度用尽：视为可重试失败，不标记已查
                    if (errLower.contains("key") || errLower.contains("limit")) {
                        Log.w(TAG, "OMDb unavailable imdb=$id (key/limit issue)")
                        throw java.io.IOException("OMDb key/limit")
                    }
                    // Movie not found / Incorrect IMDb ID 等：明确无结果，标记已查
                    Log.i(TAG, "OMDb no result imdb=$id error=${err.take(40)}")
                    return@runCatching null
                }
                val ratings = parseRatings(json)
                Log.i(
                    TAG,
                    "OMDb ok imdb=$id imdbRating=${ratings.imdbRating.ifBlank { "-" }} " +
                        "rt=${ratings.rottenTomatoes.ifBlank { "-" }} mc=${ratings.metacritic.ifBlank { "-" }}"
                )
                ratings
            }
        }
    }

    /**
     * 快速测试 OMDb API Key 连通性与有效性（使用《肖申克的救赎》tt0111161）。
     * 绝不打印 URL 或 API Key。返回面向用户的中文诊断消息。
     */
    suspend fun testApiKey(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isBlank()) return@withContext Result.failure(IllegalArgumentException("未配置 OMDb API Key"))
        runCatching {
            val url = "$BASE?apikey=${enc(key)}&i=tt0111161"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val lower = body.lowercase()
                    when {
                        res.code == 401 || lower.contains("invalid api key") ->
                            throw java.io.IOException("API Key 无效或尚未点击邮件激活链接（HTTP ${res.code}）")
                        lower.contains("request limit") ->
                            throw java.io.IOException("今日 OMDb 免费额度已用尽（HTTP ${res.code}）")
                        else ->
                            throw java.io.IOException("OMDb 服务异常（HTTP ${res.code}）")
                    }
                }
                val json = JSONObject(body)
                if (json.optString("Response").equals("False", ignoreCase = true)) {
                    val err = json.optString("Error").trim()
                    val lower = err.lowercase()
                    when {
                        lower.contains("key") ->
                            throw java.io.IOException("API Key 无效或尚未点击邮件激活链接")
                        lower.contains("limit") ->
                            throw java.io.IOException("今日 OMDb 免费额度已用尽")
                        else ->
                            throw java.io.IOException("OMDb 返回错误：${err.ifBlank { "未知原因" }}")
                    }
                }
                val ratings = parseRatings(json)
                val sample = buildList {
                    if (ratings.imdbRating.isNotBlank()) add("IMDb ${ratings.imdbRating}")
                    if (ratings.rottenTomatoes.isNotBlank()) add("烂番茄 ${ratings.rottenTomatoes}")
                    if (ratings.metacritic.isNotBlank()) add("MC ${ratings.metacritic}")
                }.joinToString(" · ")
                if (sample.isNotBlank()) "连接正常（示例：$sample）" else "连接正常，Key 有效"
            }
        }
    }

    private fun parseRatings(json: JSONObject): OmdbRatings {
        var imdb = ""
        var rt = ""
        var mc = ""
        val arr = json.optJSONArray("Ratings")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val src = o.optString("Source").trim()
                val value = o.optString("Value").trim()
                when {
                    src.equals("Internet Movie Database", ignoreCase = true) -> if (imdb.isBlank()) imdb = cleanImdb(value)
                    src.equals("Rotten Tomatoes", ignoreCase = true) -> if (rt.isBlank()) rt = cleanPercent(value)
                    src.equals("Metacritic", ignoreCase = true) -> if (mc.isBlank()) mc = cleanScore(value)
                }
            }
        }
        if (imdb.isBlank()) imdb = cleanImdb(json.optString("imdbRating"))
        if (mc.isBlank()) mc = cleanScore(json.optString("Metascore"))
        return OmdbRatings(imdbRating = imdb, rottenTomatoes = rt, metacritic = mc)
    }

    private fun cleanImdb(raw: String): String {
        val t = raw.trim()
        if (t.isBlank() || t.startsWith("N/A", ignoreCase = true)) return ""
        val v = t.substringBefore("/").trim()
        return if (v.isBlank() || v.equals("N/A", true)) "" else v
    }

    private fun cleanPercent(raw: String): String {
        val t = raw.trim()
        if (t.isBlank() || t.startsWith("N/A", ignoreCase = true)) return ""
        val num = t.substringBefore("%").trim()
        if (num.isBlank() || num.equals("N/A", true)) return ""
        return "$num%"
    }

    private fun cleanScore(raw: String): String {
        val t = raw.trim()
        if (t.isBlank() || t.startsWith("N/A", ignoreCase = true)) return ""
        val v = t.substringBefore("/").trim()
        return if (v.isBlank() || v.equals("N/A", true)) "" else v
    }
}
