package com.quarkbox.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * H26：待接入来源（SMB / WebDAV / FTP）口令的本机加密存储。
 *
 * 约定（与 OmdbService 的 Keystore AES/GCM 做法一致，独立 alias / 独立 prefs 键）：
 *  - 口令只以密文形式存在 SharedPreferences，绝不明文写入 config.json / 日志 / 证据图；
 *  - 仅在表单「保存」时写入（未填口令则清除旧值），来源删除时一并清除；
 *  - 读取接口仅供后续第二期协议接入使用，本轮 UI 不回显口令。
 */
object SourceCredentialStore {

    private const val PREF_NAME = "qplayer_secure_prefs"
    private const val KEY_PREFIX = "source_pw_enc_"
    private const val KEY_CERT_PREFIX = "source_cert_fp_"
    private const val KEY_EMBY_TOKEN_PREFIX = "source_emby_tok_enc_"
    private const val KEY_EMBY_DEVICE_ID = "emby_device_id"
    private const val KS_ALIAS = "qplayer_source_cred"

    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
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
        val key = keystoreKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    /** 写入（空串 = 清除）。返回是否成功写入密文。 */
    fun savePassword(context: Context, sourceId: String, raw: String): Boolean {
        if (sourceId.isBlank()) return false
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        if (raw.isEmpty()) {
            prefs.edit().remove(KEY_PREFIX + sourceId).apply()
            return true
        }
        val enc = runCatching { encrypt(raw) }.getOrNull() ?: return false
        prefs.edit().putString(KEY_PREFIX + sourceId, enc).apply()
        return true
    }

    /** 是否已存有该来源的口令（仅用于状态提示，不暴露内容） */
    fun hasPassword(context: Context, sourceId: String): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return !prefs.getString(KEY_PREFIX + sourceId, null).isNullOrBlank()
    }

    /** 读取明文（仅供第二期协议接入内部使用；不得打印、不得展示） */
    fun getPassword(context: Context, sourceId: String): String? {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val enc = prefs.getString(KEY_PREFIX + sourceId, null) ?: return null
        return runCatching { decrypt(enc) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    fun removePassword(context: Context, sourceId: String) {
        if (sourceId.isBlank()) return
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_PREFIX + sourceId).apply()
    }

    /** 保存自签证书 SHA-256 指纹（按服务器隔离）。 */
    fun saveCertFingerprint(context: Context, sourceId: String, fingerprint: String) {
        if (sourceId.isBlank()) return
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        if (fingerprint.isBlank()) {
            prefs.edit().remove(KEY_CERT_PREFIX + sourceId).apply()
        } else {
            prefs.edit().putString(KEY_CERT_PREFIX + sourceId, fingerprint.trim().uppercase()).apply()
        }
    }

    fun getCertFingerprint(context: Context, sourceId: String): String? {
        if (sourceId.isBlank()) return null
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_CERT_PREFIX + sourceId, null)?.takeIf { it.isNotBlank() }
    }

    fun removeCertFingerprint(context: Context, sourceId: String) {
        if (sourceId.isBlank()) return
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_CERT_PREFIX + sourceId).apply()
    }

    /** 保存 Emby AccessToken（Keystore AES/GCM 密文；绝不保存密码）。 */
    fun saveEmbyToken(context: Context, sourceId: String, token: String): Boolean {
        if (sourceId.isBlank()) return false
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        if (token.isBlank()) {
            prefs.edit().remove(KEY_EMBY_TOKEN_PREFIX + sourceId).apply()
            return true
        }
        val enc = runCatching { encrypt(token) }.getOrNull() ?: return false
        prefs.edit().putString(KEY_EMBY_TOKEN_PREFIX + sourceId, enc).apply()
        return true
    }

    fun hasEmbyToken(context: Context, sourceId: String): Boolean {
        if (sourceId.isBlank()) return false
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return !prefs.getString(KEY_EMBY_TOKEN_PREFIX + sourceId, null).isNullOrBlank()
    }

    /** 读取 Emby AccessToken（仅用于请求头注入；不得打印、不得拼进 URL 或日志）。 */
    fun getEmbyToken(context: Context, sourceId: String): String? {
        if (sourceId.isBlank()) return null
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val enc = prefs.getString(KEY_EMBY_TOKEN_PREFIX + sourceId, null) ?: return null
        return runCatching { decrypt(enc) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun removeEmbyToken(context: Context, sourceId: String) {
        if (sourceId.isBlank()) return
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_EMBY_TOKEN_PREFIX + sourceId).apply()
    }

    /** 获取或生成持久化的 Emby 设备 ID（用于 X-Emby-Authorization 与后续 PlaybackInfo）。 */
    fun getOrCreateEmbyDeviceId(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_EMBY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }
        if (existing != null) return existing
        val created = "qb-" + UUID.randomUUID().toString()
        prefs.edit().putString(KEY_EMBY_DEVICE_ID, created).apply()
        return created
    }
}
