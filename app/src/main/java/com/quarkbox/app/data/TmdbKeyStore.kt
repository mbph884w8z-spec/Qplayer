package com.quarkbox.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * v73+：TMDB API Key 本机持久化安全存储与连通性测试。
 *
 * 安全与升级持久化约定：
 * - 源码、测试、配置与截图绝不出现真实 TMDB API Key；
 * - 统一存入内部存储 `SharedPreferences("qplayer_persistent_secrets")`（MODE_PRIVATE + 同步 commit），
 *   采用独立本机 AES-256-GCM 密钥加密，避免电视 ROM 的 AndroidKeyStore 在覆盖安装更新时失效；
 * - 兼容旧版 `qplayer_secure_prefs` + AndroidKeyStore 密文，读取/启动时自动无感迁移；
 * - 未填写 Key 时 TMDB 刮削自动静默跳过并降级走豆瓣 / 猫眼 / WMDB，不报错、不弹错；
 * - 任何日志/异常信息均不打印 URL 或 API Key，界面仅展示末 4 位掩码。
 */
object TmdbKeyStore {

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
        return PersistentSecretStore.saveSecret(context, PersistentSecretStore.KEY_TMDB, trimmed)
    }

    fun clearKey(context: Context) {
        PersistentSecretStore.clearSecret(context, PersistentSecretStore.KEY_TMDB)
    }

    /** 仅供本机应用内刮削调用；严禁打印到日志或以明文展示。 */
    fun getKey(context: Context): String? =
        PersistentSecretStore.getSecret(
            context = context,
            key = PersistentSecretStore.KEY_TMDB,
            legacyKeystoreAlias = PersistentSecretStore.LEGACY_KS_TMDB
        )?.takeIf { it.isNotBlank() }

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
}
