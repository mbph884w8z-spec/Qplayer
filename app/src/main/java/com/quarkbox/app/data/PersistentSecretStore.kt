package com.quarkbox.app.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Minimal key-value abstraction so persistence & migration logic is 100% JVM unit-testable
 * without Robolectric while backed by Android internal MODE_PRIVATE [SharedPreferences] at runtime.
 */
interface StringKeyValueStore {
    fun getString(key: String): String?
    fun putStringSync(key: String, value: String): Boolean
    fun removeSync(key: String): Boolean
    fun allKeys(): Set<String>
}

class SharedPrefsKeyValueStore(
    private val prefs: SharedPreferences
) : StringKeyValueStore {
    override fun getString(key: String): String? = prefs.getString(key, null)
    override fun putStringSync(key: String, value: String): Boolean =
        prefs.edit().putString(key, value).commit()
    override fun removeSync(key: String): Boolean =
        prefs.edit().remove(key).commit()
    override fun allKeys(): Set<String> = prefs.all.keys.toSet()
}

/**
 * Pure-JVM AES-256-GCM cipher backed by a per-install random 256-bit key stored in internal
 * `MODE_PRIVATE` SharedPreferences (`/data/data/<pkg>/shared_prefs`).
 *
 * Why NOT AndroidKeyStore alone?
 * Many Android TV ROMs (MediaTek / Amlogic / TCL Keymaster HAL) invalidate or wipe
 * AndroidKeyStore entries across APK overwrite updates or OS patches, causing every stored
 * API key & source credential to silently fail decryption and vanish.
 * Keeping the master key in app-private MODE_PRIVATE SharedPreferences (with allowBackup=false)
 * guarantees zero data loss across overwrite updates while still encrypting secrets at rest.
 */
internal object LocalAesGcmCipher {
    private const val MASTER_KEY_PREF = "_master_key_v1"
    private const val GCM_IV_LEN = 12
    private const val GCM_TAG_BITS = 128
    private val rng = SecureRandom()
    private val lock = Any()

    fun getOrCreateMasterKey(store: StringKeyValueStore): SecretKey {
        synchronized(lock) {
            val existing = store.getString(MASTER_KEY_PREF)?.trim()
            if (!existing.isNullOrEmpty()) {
                val decoded = runCatching { decodeBase64(existing) }.getOrNull()
                if (decoded != null && decoded.size == 32) {
                    return SecretKeySpec(decoded, "AES")
                }
            }
            val raw = ByteArray(32)
            rng.nextBytes(raw)
            store.putStringSync(MASTER_KEY_PREF, encodeBase64(raw))
            return SecretKeySpec(raw, "AES")
        }
    }

    fun encrypt(store: StringKeyValueStore, plain: String): String {
        val key = getOrCreateMasterKey(store)
        val iv = ByteArray(GCM_IV_LEN).also { rng.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ct.size)
        iv.copyInto(combined, 0)
        ct.copyInto(combined, iv.size)
        return encodeBase64(combined)
    }

    fun decrypt(store: StringKeyValueStore, encoded: String): String? {
        val raw = runCatching { decodeBase64(encoded.trim()) }.getOrNull() ?: return null
        if (raw.size <= GCM_IV_LEN) return null
        val iv = raw.copyOfRange(0, GCM_IV_LEN)
        val ct = raw.copyOfRange(GCM_IV_LEN, raw.size)
        val key = getOrCreateMasterKey(store)
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun encodeBase64(bytes: ByteArray): String =
        bytes.toByteString().base64()

    private fun decodeBase64(text: String): ByteArray =
        text.decodeBase64()?.toByteArray() ?: throw IllegalArgumentException("Invalid Base64")
}

/**
 * Pure-Kotlin secret persistence & legacy migration coordinator.
 *
 * Reads/writes secrets in internal `qplayer_persistent_secrets` SharedPreferences using synchronous
 * `.commit()`, and transparently migrates any pre-existing values from the legacy
 * `qplayer_secure_prefs` + AndroidKeyStore storage so users never re-enter keys after updating.
 */
object PersistentSecretStore {
    private const val TAG = "SecretStore"
    const val PERSISTENT_PREFS_NAME = "qplayer_persistent_secrets"
    const val LEGACY_PREFS_NAME = "qplayer_secure_prefs"

    const val KEY_TMDB = "tmdb_api_key_enc"
    const val KEY_OMDB = "omdb_api_key_enc"
    const val KEY_ASSRT = "assrt_token_enc"
    const val KEY_SOURCE_PW_PREFIX = "source_pw_enc_"
    const val KEY_SOURCE_EMBY_TOKEN_PREFIX = "source_emby_tok_enc_"
    const val KEY_SOURCE_CERT_FP_PREFIX = "source_cert_fp_"
    const val KEY_EMBY_DEVICE_ID = "emby_device_id"

    const val LEGACY_KS_TMDB = "qplayer_tmdb_key"
    const val LEGACY_KS_OMDB = "qplayer_omdb_key"
    const val LEGACY_KS_ASSRT = "qplayer_assrt_token_key"
    const val LEGACY_KS_SOURCE_CRED = "qplayer_source_cred"

    private fun persistentStore(context: Context): StringKeyValueStore? = runCatching {
        val ctx = context.applicationContext ?: context
        ctx.getSharedPreferences(PERSISTENT_PREFS_NAME, Context.MODE_PRIVATE)
    }.getOrNull()?.let { SharedPrefsKeyValueStore(it) }

    private fun legacyStore(context: Context): StringKeyValueStore? = runCatching {
        val ctx = context.applicationContext ?: context
        ctx.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
    }.getOrNull()?.let { SharedPrefsKeyValueStore(it) }

    fun saveSecret(context: Context, key: String, plain: String): Boolean {
        val store = persistentStore(context) ?: return false
        return saveSecret(store, key, plain)
    }

    fun saveSecret(store: StringKeyValueStore, key: String, plain: String): Boolean {
        if (key.isBlank() || plain.isEmpty()) return false
        val enc = runCatching { LocalAesGcmCipher.encrypt(store, plain) }
            .onFailure { Log.w(TAG, "Secret encrypt failed for $key: ${it.javaClass.simpleName}") }
            .getOrNull() ?: return false
        return store.putStringSync(key, enc)
    }

    fun getSecret(
        context: Context,
        key: String,
        legacyKeystoreAlias: String? = null
    ): String? {
        val pStore = persistentStore(context) ?: return null
        val lStore = legacyStore(context)
        return getSecretWithMigration(
            persistent = pStore,
            legacy = lStore,
            key = key,
            legacyDecryptor = legacyKeystoreAlias?.let { alias ->
                { enc -> decryptLegacyAndroidKeyStore(alias, enc) }
            }
        )
    }

    /**
     * Pure-Kotlin read-with-migration helper:
     * 1. Reads from [persistent] first.
     * 2. If absent, checks [legacy]; if found and decrypted by [legacyDecryptor], immediately
     *    commits into [persistent] so future reads and APK updates never depend on AndroidKeyStore.
     */
    fun getSecretWithMigration(
        persistent: StringKeyValueStore,
        legacy: StringKeyValueStore?,
        key: String,
        legacyDecryptor: ((String) -> String?)? = null
    ): String? {
        if (key.isBlank()) return null
        val stored = persistent.getString(key)
        if (!stored.isNullOrBlank()) {
            val plain = LocalAesGcmCipher.decrypt(persistent, stored)
            if (!plain.isNullOrEmpty()) return plain
        }
        if (legacy == null || legacyDecryptor == null) return null
        val legacyEnc = legacy.getString(key) ?: return null
        if (legacyEnc.isBlank()) return null
        val migratedPlain = runCatching { legacyDecryptor(legacyEnc) }.getOrNull()
        if (!migratedPlain.isNullOrEmpty()) {
            // Persist synchronously into new store; keep legacy untouched until write succeeds.
            saveSecret(persistent, key, migratedPlain)
            return migratedPlain
        }
        return null
    }

    fun hasSecret(
        context: Context,
        key: String,
        legacyKeystoreAlias: String? = null
    ): Boolean = getSecret(context, key, legacyKeystoreAlias) != null

    fun clearSecret(context: Context, key: String) {
        val pStore = persistentStore(context)
        val lStore = legacyStore(context)
        if (pStore != null) clearSecret(pStore, lStore, key)
    }

    fun clearSecret(
        persistent: StringKeyValueStore,
        legacy: StringKeyValueStore?,
        key: String
    ) {
        if (key.isBlank()) return
        persistent.removeSync(key)
        legacy?.removeSync(key)
    }

    /** Plain (non-secret) persistent values such as Emby device ID & self-signed cert fingerprints. */
    fun savePlainValue(context: Context, key: String, value: String) {
        val pStore = persistentStore(context) ?: return
        savePlainValue(pStore, legacyStore(context), key, value)
    }

    fun savePlainValue(
        persistent: StringKeyValueStore,
        legacy: StringKeyValueStore?,
        key: String,
        value: String
    ) {
        if (key.isBlank()) return
        if (value.isBlank()) {
            persistent.removeSync(key)
            legacy?.removeSync(key)
        } else {
            persistent.putStringSync(key, value)
        }
    }

    fun getPlainValue(context: Context, key: String): String? {
        val pStore = persistentStore(context) ?: return null
        return getPlainValueWithMigration(pStore, legacyStore(context), key)
    }

    fun getPlainValueWithMigration(
        persistent: StringKeyValueStore,
        legacy: StringKeyValueStore?,
        key: String
    ): String? {
        if (key.isBlank()) return null
        val existing = persistent.getString(key)?.takeIf { it.isNotBlank() }
        if (existing != null) return existing
        val legacyVal = legacy?.getString(key)?.takeIf { it.isNotBlank() } ?: return null
        persistent.putStringSync(key, legacyVal)
        return legacyVal
    }

    fun removePlainValue(context: Context, key: String) {
        if (key.isBlank()) return
        persistentStore(context)?.removeSync(key)
        legacyStore(context)?.removeSync(key)
    }

    /**
     * Proactively migrates ALL existing keys & source credentials from legacy `qplayer_secure_prefs`
     * into `qplayer_persistent_secrets` at app startup, while the old AndroidKeyStore keys are
     * still healthy. Safe & idempotent on every launch.
     */
    fun migrateAllLegacySecrets(context: Context) {
        val pStore = persistentStore(context) ?: return
        val lStore = legacyStore(context) ?: return
        migrateAllLegacySecrets(
            persistent = pStore,
            legacy = lStore,
            legacyDecryptor = { alias, enc -> decryptLegacyAndroidKeyStore(alias, enc) }
        )
    }

    fun migrateAllLegacySecrets(
        persistent: StringKeyValueStore,
        legacy: StringKeyValueStore,
        legacyDecryptor: (alias: String, encoded: String) -> String?
    ): Int {
        var migratedCount = 0
        val fixedPairs = listOf(
            KEY_TMDB to LEGACY_KS_TMDB,
            KEY_OMDB to LEGACY_KS_OMDB,
            KEY_ASSRT to LEGACY_KS_ASSRT
        )
        for ((k, alias) in fixedPairs) {
            if (persistent.getString(k).isNullOrBlank() && !legacy.getString(k).isNullOrBlank()) {
                val ok = getSecretWithMigration(persistent, legacy, k) { enc -> legacyDecryptor(alias, enc) } != null
                if (ok) migratedCount++
            }
        }

        // Migrate dynamic per-source secrets & plain values from legacy prefs
        for (k in legacy.allKeys()) {
            when {
                k.startsWith(KEY_SOURCE_PW_PREFIX) || k.startsWith(KEY_SOURCE_EMBY_TOKEN_PREFIX) -> {
                    if (persistent.getString(k).isNullOrBlank()) {
                        val ok = getSecretWithMigration(persistent, legacy, k) { enc ->
                            legacyDecryptor(LEGACY_KS_SOURCE_CRED, enc)
                        } != null
                        if (ok) migratedCount++
                    }
                }
                k.startsWith(KEY_SOURCE_CERT_FP_PREFIX) || k == KEY_EMBY_DEVICE_ID -> {
                    if (persistent.getString(k).isNullOrBlank()) {
                        if (getPlainValueWithMigration(persistent, legacy, k) != null) {
                            migratedCount++
                        }
                    }
                }
            }
        }
        return migratedCount
    }

    /**
     * Read-only legacy AndroidKeyStore decryptor (NEVER generates a new key if the alias is
     * missing, avoiding overwriting an existing hardware key slot).
     */
    private fun decryptLegacyAndroidKeyStore(alias: String, stored: String): String? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = ks.getKey(alias, null) as? SecretKey ?: return null
        val buf = stored.trim().decodeBase64()?.toByteArray() ?: return null
        if (buf.size <= 12) return null
        val iv = buf.copyOfRange(0, 12)
        val ct = buf.copyOfRange(12, buf.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }.onFailure {
        Log.w(TAG, "Legacy AndroidKeyStore decrypt failed for $alias: ${it.javaClass.simpleName}")
    }.getOrNull()
}
