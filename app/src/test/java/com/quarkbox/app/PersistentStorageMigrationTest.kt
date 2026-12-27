package com.quarkbox.app

import com.quarkbox.app.data.AppConfigStorageBridge
import com.quarkbox.app.data.PersistentSecretStore
import com.quarkbox.app.data.StringKeyValueStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PersistentStorageMigrationTest {

    private class InMemoryKeyValueStore : StringKeyValueStore {
        val map = LinkedHashMap<String, String>()
        override fun getString(key: String): String? = map[key]
        override fun putStringSync(key: String, value: String): Boolean {
            map[key] = value
            return true
        }
        override fun removeSync(key: String): Boolean {
            map.remove(key)
            return true
        }
        override fun allKeys(): Set<String> = map.keys.toSet()
    }

    @Test
    fun secretStore_encryptsAtRest_andSurvivesReloadWithoutAndroidKeyStore() {
        val persistent = InMemoryKeyValueStore()

        val fakeTmdb = "test_tmdb_key_1234567890abcdef"
        val fakeOmdb = "omdb1234"
        val fakeAssrt = "assrt_token_abcdef0123456789abcd"
        val fakeSmbPw = "smb_secret_pw_#1"
        val fakeEmbyTok = "emby_access_token_xyz987"

        assertTrue(PersistentSecretStore.saveSecret(persistent, PersistentSecretStore.KEY_TMDB, fakeTmdb))
        assertTrue(PersistentSecretStore.saveSecret(persistent, PersistentSecretStore.KEY_OMDB, fakeOmdb))
        assertTrue(PersistentSecretStore.saveSecret(persistent, PersistentSecretStore.KEY_ASSRT, fakeAssrt))
        assertTrue(PersistentSecretStore.saveSecret(persistent, PersistentSecretStore.KEY_SOURCE_PW_PREFIX + "smb1", fakeSmbPw))
        assertTrue(PersistentSecretStore.saveSecret(persistent, PersistentSecretStore.KEY_SOURCE_EMBY_TOKEN_PREFIX + "emby1", fakeEmbyTok))

        // Stored values must be AES-GCM ciphertext, never plaintext
        assertNotEquals(fakeTmdb, persistent.getString(PersistentSecretStore.KEY_TMDB))
        assertFalse(persistent.getString(PersistentSecretStore.KEY_TMDB).orEmpty().contains(fakeTmdb))
        assertFalse(persistent.getString(PersistentSecretStore.KEY_OMDB).orEmpty().contains(fakeOmdb))
        assertFalse(persistent.getString(PersistentSecretStore.KEY_ASSRT).orEmpty().contains(fakeAssrt))

        // Read back with NO legacy store / NO AndroidKeyStore
        assertEquals(fakeTmdb, PersistentSecretStore.getSecretWithMigration(persistent, null, PersistentSecretStore.KEY_TMDB))
        assertEquals(fakeOmdb, PersistentSecretStore.getSecretWithMigration(persistent, null, PersistentSecretStore.KEY_OMDB))
        assertEquals(fakeAssrt, PersistentSecretStore.getSecretWithMigration(persistent, null, PersistentSecretStore.KEY_ASSRT))
        assertEquals(fakeSmbPw, PersistentSecretStore.getSecretWithMigration(persistent, null, PersistentSecretStore.KEY_SOURCE_PW_PREFIX + "smb1"))
        assertEquals(fakeEmbyTok, PersistentSecretStore.getSecretWithMigration(persistent, null, PersistentSecretStore.KEY_SOURCE_EMBY_TOKEN_PREFIX + "emby1"))
    }

    @Test
    fun legacyMigration_preservesAllKeysAndCredentialsEvenAfterAndroidKeyStoreIsWiped() {
        val persistent = InMemoryKeyValueStore()
        val legacy = InMemoryKeyValueStore()

        // Simulate old v1.0.4 app having keys encrypted in qplayer_secure_prefs
        legacy.putStringSync(PersistentSecretStore.KEY_TMDB, "LEGACY_ENC:tmdb_v104_key_9988776655")
        legacy.putStringSync(PersistentSecretStore.KEY_OMDB, "LEGACY_ENC:omdb9988")
        legacy.putStringSync(PersistentSecretStore.KEY_ASSRT, "LEGACY_ENC:assrt_v104_token_112233445566")
        legacy.putStringSync(PersistentSecretStore.KEY_SOURCE_PW_PREFIX + "nas01", "LEGACY_ENC:nas_pw_2026")
        legacy.putStringSync(PersistentSecretStore.KEY_SOURCE_EMBY_TOKEN_PREFIX + "emby01", "LEGACY_ENC:emby_tok_2026")
        legacy.putStringSync(PersistentSecretStore.KEY_SOURCE_CERT_FP_PREFIX + "emby01", "AA:BB:CC:DD")
        legacy.putStringSync(PersistentSecretStore.KEY_EMBY_DEVICE_ID, "qb-device-old-001")

        // Run startup migration while old AndroidKeyStore is readable
        val migratedCount = PersistentSecretStore.migrateAllLegacySecrets(
            persistent = persistent,
            legacy = legacy,
            legacyDecryptor = { _, enc ->
                if (enc.startsWith("LEGACY_ENC:")) enc.removePrefix("LEGACY_ENC:") else null
            }
        )
        assertEquals(7, migratedCount)

        // Now simulate a subsequent APK overwrite update where TV's AndroidKeyStore was wiped
        // (legacyDecryptor always returns null!) -> ALL keys & credentials must still survive!
        val deadKeystoreDecryptor: (String) -> String? = { null }
        assertEquals(
            "tmdb_v104_key_9988776655",
            PersistentSecretStore.getSecretWithMigration(persistent, legacy, PersistentSecretStore.KEY_TMDB, deadKeystoreDecryptor)
        )
        assertEquals(
            "omdb9988",
            PersistentSecretStore.getSecretWithMigration(persistent, legacy, PersistentSecretStore.KEY_OMDB, deadKeystoreDecryptor)
        )
        assertEquals(
            "assrt_v104_token_112233445566",
            PersistentSecretStore.getSecretWithMigration(persistent, legacy, PersistentSecretStore.KEY_ASSRT, deadKeystoreDecryptor)
        )
        assertEquals(
            "nas_pw_2026",
            PersistentSecretStore.getSecretWithMigration(persistent, legacy, PersistentSecretStore.KEY_SOURCE_PW_PREFIX + "nas01", deadKeystoreDecryptor)
        )
        assertEquals(
            "emby_tok_2026",
            PersistentSecretStore.getSecretWithMigration(persistent, legacy, PersistentSecretStore.KEY_SOURCE_EMBY_TOKEN_PREFIX + "emby01", deadKeystoreDecryptor)
        )
        assertEquals(
            "AA:BB:CC:DD",
            PersistentSecretStore.getPlainValueWithMigration(persistent, legacy, PersistentSecretStore.KEY_SOURCE_CERT_FP_PREFIX + "emby01")
        )
        assertEquals(
            "qb-device-old-001",
            PersistentSecretStore.getPlainValueWithMigration(persistent, legacy, PersistentSecretStore.KEY_EMBY_DEVICE_ID)
        )

        // Clearing a secret removes both persistent & legacy so it never resurrects
        PersistentSecretStore.clearSecret(persistent, legacy, PersistentSecretStore.KEY_TMDB)
        assertNull(
            PersistentSecretStore.getSecretWithMigration(persistent, legacy, PersistentSecretStore.KEY_TMDB) { enc ->
                enc.removePrefix("LEGACY_ENC:")
            }
        )
    }

    @Test
    fun appConfigBridge_migratesLegacyJsonFilesToSharedPreferences_andSurvivesFileLossOrCorruption() {
        val tmpDir = Files.createTempDirectory("qplayer_store_test").toFile()
        try {
            val configFile = File(tmpDir, "config.json")
            val legacyJson = JSONObject().apply {
                put("cookies", "__puus=fake_quark_cookie")
                put("activeSourceId", "emby:srv1")
                put("sources", JSONArray().put(JSONObject().apply {
                    put("id", "srv1")
                    put("type", "emby")
                    put("name", "Home Emby")
                    put("status", "connected")
                }))
                put("scanRoots", JSONArray().put(JSONObject().apply {
                    put("fid", "dir_movies")
                    put("name", "电影")
                    put("provider", "quark")
                }))
            }
            configFile.writeText(legacyJson.toString(), Charsets.UTF_8)

            val prefsStore = InMemoryKeyValueStore()

            // First launch on new version: loads legacy config.json and immediately migrates to SharedPreferences
            val migrated = AppConfigStorageBridge.loadJsonWithMigration(
                prefsStore = prefsStore,
                prefKey = AppConfigStorageBridge.KEY_CONFIG_JSON,
                legacyFile = configFile
            )
            assertNotNull(migrated)
            assertEquals("__puus=fake_quark_cookie", migrated!!.optString("cookies"))
            assertEquals("emby:srv1", migrated.optString("activeSourceId"))
            assertEquals(1, migrated.optJSONArray("sources")!!.length())
            assertNotNull(prefsStore.getString(AppConfigStorageBridge.KEY_CONFIG_JSON))

            // Simulate legacy config.json deleted or corrupted during an update -> SharedPreferences still holds everything!
            configFile.writeText("{BROKEN_TRUNCATED_JSON", Charsets.UTF_8)
            val afterUpdate = AppConfigStorageBridge.loadJsonWithMigration(
                prefsStore = prefsStore,
                prefKey = AppConfigStorageBridge.KEY_CONFIG_JSON,
                legacyFile = configFile
            )
            assertNotNull(afterUpdate)
            assertEquals("__puus=fake_quark_cookie", afterUpdate!!.optString("cookies"))
            assertEquals("Home Emby", afterUpdate.optJSONArray("sources")!!.getJSONObject(0).optString("name"))

            // Crash-safe write creates .bak backup and recovers if primary file gets corrupted
            val updated = JSONObject().put("cookies", "new_cookie_v2").put("activeSourceId", "local")
            AppConfigStorageBridge.saveJsonToPrefsAndBackupFile(
                prefsStore = prefsStore,
                prefKey = AppConfigStorageBridge.KEY_CONFIG_JSON,
                backupFile = configFile,
                json = updated
            )
            val updatedV3 = JSONObject().put("cookies", "new_cookie_v3").put("activeSourceId", "local")
            AppConfigStorageBridge.saveJsonToPrefsAndBackupFile(
                prefsStore = prefsStore,
                prefKey = AppConfigStorageBridge.KEY_CONFIG_JSON,
                backupFile = configFile,
                json = updatedV3
            )
            // Corrupt primary file -> backup file still recovers previous valid state
            configFile.writeText("CORRUPTED", Charsets.UTF_8)
            val recoveredFromBak = AppConfigStorageBridge.readJsonObjectWithBackup(configFile)
            assertNotNull(recoveredFromBak)
            assertEquals("new_cookie_v2", recoveredFromBak!!.optString("cookies"))
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
