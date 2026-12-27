package com.quarkbox.app.data

import android.content.Context
import java.util.UUID

/**
 * H26：来源（SMB / WebDAV / Emby）口令与 Token 的本机持久化加密存储。
 *
 * 约定：
 *  - 统一委托 [PersistentSecretStore] 存入内部存储 SharedPreferences（MODE_PRIVATE + 同步 commit），
 *    自动兼容迁移旧版 `qplayer_secure_prefs` + AndroidKeyStore 密文，覆盖安装更新绝不丢失；
 *  - 绝不明文写入 config.json / 日志 / 证据图；
 *  - 仅在表单「保存」时写入（未填口令则清除旧值），来源删除时一并清除。
 */
object SourceCredentialStore {

    /** 写入（空串 = 清除）。返回是否成功写入密文。 */
    fun savePassword(context: Context, sourceId: String, raw: String): Boolean {
        if (sourceId.isBlank()) return false
        val key = PersistentSecretStore.KEY_SOURCE_PW_PREFIX + sourceId
        if (raw.isEmpty()) {
            PersistentSecretStore.clearSecret(context, key)
            return true
        }
        return PersistentSecretStore.saveSecret(context, key, raw)
    }

    /** 是否已存有该来源的口令（仅用于状态提示，不暴露内容） */
    fun hasPassword(context: Context, sourceId: String): Boolean {
        if (sourceId.isBlank()) return false
        return PersistentSecretStore.hasSecret(
            context = context,
            key = PersistentSecretStore.KEY_SOURCE_PW_PREFIX + sourceId,
            legacyKeystoreAlias = PersistentSecretStore.LEGACY_KS_SOURCE_CRED
        )
    }

    /** 读取明文（仅供协议接入内部使用；不得打印、不得展示） */
    fun getPassword(context: Context, sourceId: String): String? {
        if (sourceId.isBlank()) return null
        return PersistentSecretStore.getSecret(
            context = context,
            key = PersistentSecretStore.KEY_SOURCE_PW_PREFIX + sourceId,
            legacyKeystoreAlias = PersistentSecretStore.LEGACY_KS_SOURCE_CRED
        )?.takeIf { it.isNotEmpty() }
    }

    fun removePassword(context: Context, sourceId: String) {
        if (sourceId.isBlank()) return
        PersistentSecretStore.clearSecret(context, PersistentSecretStore.KEY_SOURCE_PW_PREFIX + sourceId)
    }

    /** 保存自签证书 SHA-256 指纹（按服务器隔离）。 */
    fun saveCertFingerprint(context: Context, sourceId: String, fingerprint: String) {
        if (sourceId.isBlank()) return
        val key = PersistentSecretStore.KEY_SOURCE_CERT_FP_PREFIX + sourceId
        if (fingerprint.isBlank()) {
            PersistentSecretStore.removePlainValue(context, key)
        } else {
            PersistentSecretStore.savePlainValue(context, key, fingerprint.trim().uppercase())
        }
    }

    fun getCertFingerprint(context: Context, sourceId: String): String? {
        if (sourceId.isBlank()) return null
        return PersistentSecretStore.getPlainValue(
            context,
            PersistentSecretStore.KEY_SOURCE_CERT_FP_PREFIX + sourceId
        )
    }

    fun removeCertFingerprint(context: Context, sourceId: String) {
        if (sourceId.isBlank()) return
        PersistentSecretStore.removePlainValue(
            context,
            PersistentSecretStore.KEY_SOURCE_CERT_FP_PREFIX + sourceId
        )
    }

    /** 保存 Emby AccessToken（本机持久化 AES-256-GCM 密文；绝不保存密码）。 */
    fun saveEmbyToken(context: Context, sourceId: String, token: String): Boolean {
        if (sourceId.isBlank()) return false
        val key = PersistentSecretStore.KEY_SOURCE_EMBY_TOKEN_PREFIX + sourceId
        if (token.isBlank()) {
            PersistentSecretStore.clearSecret(context, key)
            return true
        }
        return PersistentSecretStore.saveSecret(context, key, token)
    }

    fun hasEmbyToken(context: Context, sourceId: String): Boolean {
        if (sourceId.isBlank()) return false
        return PersistentSecretStore.hasSecret(
            context = context,
            key = PersistentSecretStore.KEY_SOURCE_EMBY_TOKEN_PREFIX + sourceId,
            legacyKeystoreAlias = PersistentSecretStore.LEGACY_KS_SOURCE_CRED
        )
    }

    /** 读取 Emby AccessToken（仅用于请求头注入；不得打印、不得拼进 URL 或日志）。 */
    fun getEmbyToken(context: Context, sourceId: String): String? {
        if (sourceId.isBlank()) return null
        return PersistentSecretStore.getSecret(
            context = context,
            key = PersistentSecretStore.KEY_SOURCE_EMBY_TOKEN_PREFIX + sourceId,
            legacyKeystoreAlias = PersistentSecretStore.LEGACY_KS_SOURCE_CRED
        )?.takeIf { it.isNotBlank() }
    }

    fun removeEmbyToken(context: Context, sourceId: String) {
        if (sourceId.isBlank()) return
        PersistentSecretStore.clearSecret(context, PersistentSecretStore.KEY_SOURCE_EMBY_TOKEN_PREFIX + sourceId)
    }

    /** 获取或生成持久化的 Emby 设备 ID（用于 X-Emby-Authorization 与后续 PlaybackInfo）。 */
    fun getOrCreateEmbyDeviceId(context: Context): String {
        val existing = PersistentSecretStore.getPlainValue(context, PersistentSecretStore.KEY_EMBY_DEVICE_ID)
        if (existing != null) return existing
        val created = "qb-" + UUID.randomUUID().toString()
        PersistentSecretStore.savePlainValue(context, PersistentSecretStore.KEY_EMBY_DEVICE_ID, created)
        return created
    }
}
