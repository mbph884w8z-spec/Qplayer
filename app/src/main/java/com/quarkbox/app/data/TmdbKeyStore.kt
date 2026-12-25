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
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * v73：TMDB API Key 本机安全存储与连通性测试（与 OmdbService 同模式）。
 *
 * 安全约定：
 * - 源码、测试、配置与截图绝不出现真实 TMDB API Key；
 * - Key 由用户在设置页填写，经 Android Keystore AES/GCM 加密后存入本机 SharedPreferences；
 * - 未填写 Key 时 TMDB 刮削自动静默跳过并降级走豆瓣 / 猫眼 / WMDB，不报错、不弹错；
 * - 任何日志/异常信息均不打印 URL 或 API Key，界面仅展示末 4 位掩码。
 */
object TmdbKeyStore {

    private const val TAG = "TmdbKey"
    private const val PREF_NAME = "qplayer_secure_prefs"
    private const val PREF_KEY_ENC = "tmdb_api_key_enc"
    private const val KS_ALIAS = "qplayer_tmdb_key"
    private const val TEST_ENDPOINT = "https://api.tmdb.org/3/configuration"

    const val APPLY_URL_HINT = "themoviedb.org/settings/api"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    fun isValidFormat(raw: String): Boolean {
        val trimmed = raw.trim()
        return trimmed.length in 16..128 && trimmed.none { it.isWhitespace() }
    }

    fun hasKey(context: Context): Boolean = getKey(context) != null

    /** 仅展示末 4 位掩码；未配置或过短返回 null。 */
    fun maskKey(context: Context): String? {
        val k = getKey(context) ?: return null
        return if (k.length < 8) null else "••••••••${k.takeLast(4)}"
    }

    fun saveKey(context: Context, raw: String): Boolean {
        val trimmed = raw.trim()
        if (!isValidFormat(trimmed)) return false
        val enc = runCatching { encrypt(trimmed) }
            .onFailure { Log.w(TAG, "TMDB key encrypt failed: ${it.javaClass.simpleName}") }
            .getOrNull() ?: return false
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(PREF_KEY_ENC, enc).apply()
        return true
    }

    fun clearKey(context: Context) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().remove(PREF_KEY_ENC).apply()
    }

    /** 仅供本机应用内刮削调用；严禁打印到日志或以明文展示。 */
    fun getKey(context: Context): String? {
        val enc = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(PREF_KEY_ENC, null) ?: return null
        return runCatching { decrypt(enc) }
            .onFailure { Log.w(TAG, "TMDB key decrypt failed: ${it.javaClass.simpleName}") }
            .getOrNull()?.takeIf { it.isNotBlank() }
    }

    /** 测试 TMDB API Key 连通性与有效性；绝不打印 URL 或 Key。 */
    suspend fun testApiKey(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isBlank()) return@withContext Result.failure(IllegalArgumentException("未配置 TMDB API Key"))
        runCatching {
            val url = "$TEST_ENDPOINT?api_key=${URLEncoder.encode(key, "UTF-8")}"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                when {
                    res.isSuccessful -> "连接正常，TMDB API Key 有效"
                    res.code == 401 -> throw java.io.IOException("API Key 无效（HTTP 401）")
                    res.code == 429 -> throw java.io.IOException("请求过于频繁，请稍后重试（HTTP 429）")
                    else -> throw java.io.IOException("TMDB 服务异常（HTTP ${res.code}）")
                }
            }
        }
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

    private fun encrypt(plain: String): String {
        val key = keystoreKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val buf = ByteArray(iv.size + ct.size)
        iv.copyInto(buf); ct.copyInto(buf, iv.size)
        return Base64.encodeToString(buf, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val buf = Base64.decode(stored, Base64.NO_WRAP)
        val iv = buf.copyOfRange(0, 12)
        val ct = buf.copyOfRange(12, buf.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }
}
