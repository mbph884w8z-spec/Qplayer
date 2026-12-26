package com.quarkbox.app

import com.quarkbox.app.data.AppUpdateInfo
import com.quarkbox.app.data.UpdateCheckResult
import com.quarkbox.app.data.UpdateDownloadException
import com.quarkbox.app.data.UpdateDownloadProgress
import com.quarkbox.app.data.UpdateService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class UpdateServiceTest {

    private fun mockHttpClient(handler: (String) -> Pair<Int, String>): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                val (code, body) = handler(url)
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code in 200..299) "OK" else "ERR")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
    }

    @Test
    fun parseReleaseTag_supportsSemverAndLegacySuffixAndRejectsInvalid() {
        val semver = UpdateService.parseReleaseTag("v1.0.3")
        assertNotNull(semver)
        assertEquals("1.0.3", semver?.versionName)
        assertNull(semver?.versionCode)
        assertEquals("v1.0.3", semver?.normalizedTag)

        val upperSemver = UpdateService.parseReleaseTag("  V2.1.0  ")
        assertNotNull(upperSemver)
        assertEquals("2.1.0", upperSemver?.versionName)
        assertNull(upperSemver?.versionCode)
        assertEquals("v2.1.0", upperSemver?.normalizedTag)

        val bareSemver = UpdateService.parseReleaseTag("1.2.3")
        assertNotNull(bareSemver)
        assertEquals("1.2.3", bareSemver?.versionName)
        assertEquals("v1.2.3", bareSemver?.normalizedTag)

        // Legacy v<versionName>-<versionCode> compatibility
        val legacy = UpdateService.parseReleaseTag("v1.0.2-76")
        assertNotNull(legacy)
        assertEquals("1.0.2", legacy?.versionName)
        assertEquals(76, legacy?.versionCode)
        assertEquals("v1.0.2", legacy?.normalizedTag)

        val legacyUpper = UpdateService.parseReleaseTag("  V1.1.1-100  ")
        assertNotNull(legacyUpper)
        assertEquals("1.1.1", legacyUpper?.versionName)
        assertEquals(100, legacyUpper?.versionCode)
        assertEquals("v1.1.1", legacyUpper?.normalizedTag)

        // Format tag omits -versionCode suffix
        assertEquals("v1.0.3", UpdateService.formatVersionTag("1.0.3", 77))
        assertEquals("v1.0.3", UpdateService.formatVersionTag("v1.0.3-77", 77))

        // Invalid tags
        assertNull(UpdateService.parseReleaseTag(""))
        assertNull(UpdateService.parseReleaseTag("v1.0.0-abc"))
        assertNull(UpdateService.parseReleaseTag("v1.0.0-0"))
        assertNull(UpdateService.parseReleaseTag("v1.0.0--5"))
        assertNull(UpdateService.parseReleaseTag("release-74"))
        assertNull(UpdateService.parseReleaseTag("v3-74"))
        assertNull(UpdateService.parseReleaseTag("v3"))
    }

    @Test
    fun compareSemanticVersion_comparesNumericallyAndHandlesLegacySuffix() {
        assertTrue(UpdateService.compareSemanticVersion("1.0.3", "1.0.2") > 0)
        assertTrue(UpdateService.compareSemanticVersion("1.0.10", "1.0.2") > 0)
        assertTrue(UpdateService.compareSemanticVersion("1.1.0", "1.0.9") > 0)
        assertTrue(UpdateService.compareSemanticVersion("2.0.0", "1.9.9") > 0)
        assertEquals(0, UpdateService.compareSemanticVersion("1.0.3", "v1.0.3"))
        assertEquals(0, UpdateService.compareSemanticVersion("1.0.2", "v1.0.2-76"))
        assertEquals(0, UpdateService.compareSemanticVersion("1.0", "1.0.0"))
        assertTrue(UpdateService.compareSemanticVersion("1.0.2", "1.0.3") < 0)
    }

    @Test
    fun checkForUpdate_newerVersionName_returnsUpdateAvailableWithBestApk() = runBlocking {
        val releaseJson = """
            {
              "tag_name": "v1.0.3",
              "name": "Qplayer v1.0.3",
              "body": "- 新增播放降级阶梯\n- 简化播放页媒体信息",
              "html_url": "https://github.com/mbph884w8z-spec/Qplayer/releases/tag/v1.0.3",
              "assets": [
                {
                  "name": "SHA256SUMS.txt",
                  "size": 128,
                  "browser_download_url": "https://github.com/mbph884w8z-spec/Qplayer/releases/download/v1.0.3/SHA256SUMS.txt"
                },
                {
                  "name": "Qplayer-v1.0.3-unsigned.apk",
                  "size": 25000000,
                  "browser_download_url": "https://github.com/mbph884w8z-spec/Qplayer/releases/download/v1.0.3/Qplayer-v1.0.3-unsigned.apk"
                },
                {
                  "name": "Qplayer-v1.0.3.apk",
                  "size": 26123456,
                  "browser_download_url": "https://github.com/mbph884w8z-spec/Qplayer/releases/download/v1.0.3/Qplayer-v1.0.3.apk"
                }
              ]
            }
        """.trimIndent()

        val client = mockHttpClient { 200 to releaseJson }
        val result = UpdateService.checkForUpdate(
            currentVersionName = "1.0.2",
            currentVersionCode = 76,
            apiUrl = "https://mock.github.local/repos/mbph884w8z-spec/Qplayer/releases/latest",
            client = client
        )

        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        val info = (result as UpdateCheckResult.UpdateAvailable).info
        assertTrue(info.hasUpdate)
        assertEquals("v1.0.2", info.currentDisplayVersion)
        assertEquals("v1.0.3", info.latestDisplayVersion)
        assertEquals("v1.0.3", info.tagName)
        assertEquals("Qplayer-v1.0.3.apk", info.assetName)
        assertEquals(26123456L, info.assetSize)
        assertTrue(info.releaseNotes.contains("播放降级阶梯"))
    }

    @Test
    fun checkForUpdate_comparesSemanticVersionAndHandlesLegacyTags() = runBlocking {
        // 1.0.10 > 1.0.2 numerically (even though "1.0.10" < "1.0.2" lexicographically)
        val clientNewer = mockHttpClient {
            200 to """
                {
                  "tag_name": "v1.0.10",
                  "assets": [
                    {
                      "name": "Qplayer-v1.0.10.apk",
                      "size": 1024,
                      "browser_download_url": "https://github.com/mbph884w8z-spec/Qplayer/releases/download/v1.0.10/Qplayer-v1.0.10.apk"
                    }
                  ]
                }
            """.trimIndent()
        }
        val resNewer = UpdateService.checkForUpdate(
            currentVersionName = "1.0.2",
            currentVersionCode = 76,
            apiUrl = "https://mock.github.local/releases/latest",
            client = clientNewer
        )
        assertTrue(resNewer is UpdateCheckResult.UpdateAvailable)

        // Legacy tag v1.0.2-76 is newer than 1.0.1 -> UpdateAvailable
        val clientLegacyNewer = mockHttpClient {
            200 to """
                {
                  "tag_name": "v1.0.2-76",
                  "assets": [
                    {
                      "name": "Qplayer-v1.0.2-76.apk",
                      "size": 1024,
                      "browser_download_url": "https://github.com/mbph884w8z-spec/Qplayer/releases/download/v1.0.2-76/Qplayer-v1.0.2-76.apk"
                    }
                  ]
                }
            """.trimIndent()
        }
        val resLegacyNewer = UpdateService.checkForUpdate(
            currentVersionName = "1.0.1",
            currentVersionCode = 75,
            apiUrl = "https://mock.github.local/releases/latest",
            client = clientLegacyNewer
        )
        assertTrue(resLegacyNewer is UpdateCheckResult.UpdateAvailable)

        // Same versionName (including legacy tag) -> UpToDate
        val clientSame = mockHttpClient {
            200 to """{"tag_name": "v1.0.2-76", "assets": []}"""
        }
        val resSame = UpdateService.checkForUpdate(
            currentVersionName = "1.0.2",
            currentVersionCode = 76,
            apiUrl = "https://mock.github.local/releases/latest",
            client = clientSame
        )
        assertTrue(resSame is UpdateCheckResult.UpToDate)
        assertTrue((resSame as UpdateCheckResult.UpToDate).message.contains("v1.0.2"))

        // Older release v1.0.2-76 compared against 1.0.3 -> UpToDate
        val resOlder = UpdateService.checkForUpdate(
            currentVersionName = "1.0.3",
            currentVersionCode = 77,
            apiUrl = "https://mock.github.local/releases/latest",
            client = clientSame
        )
        assertTrue(resOlder is UpdateCheckResult.UpToDate)
    }

    @Test
    fun checkForUpdate_noRelease404_returnsNoReleaseWithoutErrorCode() = runBlocking {
        val client = mockHttpClient { 404 to """{"message":"Not Found"}""" }
        val result = UpdateService.checkForUpdate(
            currentVersionName = "1.0.0",
            currentVersionCode = 74,
            apiUrl = "https://mock.github.local/releases/latest",
            client = client
        )

        assertTrue(result is UpdateCheckResult.NoRelease)
        val msg = (result as UpdateCheckResult.NoRelease).message
        assertTrue(msg.isNotBlank())
        assertFalse("Message should not expose HTTP 404 code: $msg", msg.contains("404"))
    }

    @Test
    fun checkForUpdate_noApkAsset_returnsNoApkAssetWithoutErrorCode() = runBlocking {
        val releaseWithoutApk = """
            {
              "tag_name": "v1.1.0-75",
              "name": "v1.1.0-75",
              "body": "源码发布，暂未上传 APK",
              "assets": [
                {
                  "name": "source-notes.txt",
                  "size": 512,
                  "browser_download_url": "https://github.com/mbph884w8z-spec/Qplayer/releases/download/v1.1.0-75/source-notes.txt"
                },
                {
                  "name": "Qplayer-v1.1.0-75.zip",
                  "size": 1048576,
                  "browser_download_url": "https://github.com/mbph884w8z-spec/Qplayer/releases/download/v1.1.0-75/Qplayer-v1.1.0-75.zip"
                }
              ]
            }
        """.trimIndent()

        val client = mockHttpClient { 200 to releaseWithoutApk }
        val result = UpdateService.checkForUpdate(
            currentVersionName = "1.0.0",
            currentVersionCode = 74,
            apiUrl = "https://mock.github.local/releases/latest",
            client = client
        )

        assertTrue(result is UpdateCheckResult.NoApkAsset)
        val noApk = result as UpdateCheckResult.NoApkAsset
        assertEquals("v1.1.0", noApk.info.latestDisplayVersion)
        assertTrue(noApk.message.contains("APK"))
    }

    @Test
    fun checkForUpdate_networkFailureAndServerError_returnNetworkErrorWithoutStatusCodes() = runBlocking {
        val ioErrorClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { throw IOException("simulated timeout") })
            .build()
        val ioRes = UpdateService.checkForUpdate(
            currentVersionName = "1.0.0",
            currentVersionCode = 74,
            apiUrl = "https://mock.github.local/releases/latest",
            client = ioErrorClient
        )
        assertTrue(ioRes is UpdateCheckResult.NetworkError)
        assertFalse((ioRes as UpdateCheckResult.NetworkError).message.contains("IOException"))

        val server500Client = mockHttpClient { 500 to "Internal Server Error" }
        val res500 = UpdateService.checkForUpdate(
            currentVersionName = "1.0.0",
            currentVersionCode = 74,
            apiUrl = "https://mock.github.local/releases/latest",
            client = server500Client
        )
        assertTrue(res500 is UpdateCheckResult.NetworkError)
        val msg500 = (res500 as UpdateCheckResult.NetworkError).message
        assertFalse("Message should not expose HTTP 500 code: $msg500", msg500.contains("500"))
    }

    @Test
    fun preDownloadValidation_rejectsNonApkBeforeNetworkCall() = runBlocking {
        assertTrue(
            UpdateService.isApkAttachment(
                "Qplayer-v1.1.0-75.apk",
                "https://github.com/mbph884w8z-spec/Qplayer/releases/download/v1.1.0-75/Qplayer-v1.1.0-75.apk"
            )
        )
        assertFalse(
            UpdateService.isApkAttachment(
                "Qplayer-v1.1.0-75.zip",
                "https://github.com/mbph884w8z-spec/Qplayer/releases/download/v1.1.0-75/Qplayer-v1.1.0-75.zip"
            )
        )
        assertFalse(
            UpdateService.isApkAttachment(
                "Qplayer-v1.1.0-75.apk",
                "https://example.com/payload.exe"
            )
        )

        val called = AtomicBoolean(false)
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                called.set(true)
                chain.proceed(chain.request())
            })
            .build()

        val tempDir = Files.createTempDirectory("qplayer_update_invalid_").toFile()
        tempDir.deleteOnExit()
        val badInfo = AppUpdateInfo(
            currentVersion = "1.0.0",
            currentVersionCode = 74,
            latestVersion = "1.1.0",
            latestVersionCode = 75,
            tagName = "v1.1.0-75",
            releaseName = "v1.1.0-75",
            releaseNotes = "",
            htmlUrl = UpdateService.REPO_URL,
            assetName = "not-an-apk.zip",
            assetUrl = "https://example.com/not-an-apk.zip",
            assetSize = 100L,
            hasUpdate = true
        )

        var caught: Throwable? = null
        try {
            UpdateService.downloadApkToDir(tempDir, badInfo, client) {}
        } catch (e: Throwable) {
            caught = e
        }
        assertTrue(caught is UpdateDownloadException)
        assertFalse("Network should not be called for non-.apk attachment", called.get())
    }

    @Test
    fun downloadApkToDir_reportsProgressAndSupportsCancellation() = runBlocking {
        val payload = ByteArray(128 * 1024) { (it % 251).toByte() }
        val successClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(payload.toResponseBody("application/vnd.android.package-archive".toMediaType()))
                    .build()
            })
            .build()

        val dir = Files.createTempDirectory("qplayer_update_ok_").toFile()
        dir.deleteOnExit()
        val info = AppUpdateInfo(
            currentVersion = "1.0.0",
            currentVersionCode = 74,
            latestVersion = "1.1.0",
            latestVersionCode = 75,
            tagName = "v1.1.0-75",
            releaseName = "v1.1.0-75",
            releaseNotes = "notes",
            htmlUrl = UpdateService.REPO_URL,
            assetName = "Qplayer-v1.1.0-75.apk",
            assetUrl = "https://mock.github.local/Qplayer-v1.1.0-75.apk",
            assetSize = payload.size.toLong(),
            hasUpdate = true
        )

        val progressEvents = mutableListOf<UpdateDownloadProgress>()
        val file = UpdateService.downloadApkToDir(dir, info, successClient) { progressEvents.add(it) }
        assertTrue(file.exists())
        assertEquals(payload.size.toLong(), file.length())
        assertTrue(progressEvents.any { it.percent >= 1f })

        // Cancellation test: cancel mid-stream and confirm .part cleanup
        val cancelDir = Files.createTempDirectory("qplayer_update_cancel_").toFile()
        cancelDir.deleteOnExit()
        val reads = AtomicInteger(0)
        val slowClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val rawBody = ByteArray(512 * 1024) { 1 }
                    .toResponseBody("application/vnd.android.package-archive".toMediaType())
                val slowSource: BufferedSource = object : ForwardingSource(rawBody.source()) {
                    override fun read(sink: Buffer, byteCount: Long): Long {
                        reads.incrementAndGet()
                        Thread.sleep(30)
                        return super.read(sink, minOf(byteCount, 8192L))
                    }
                }.buffer()
                val body = object : okhttp3.ResponseBody() {
                    override fun contentType() = rawBody.contentType()
                    override fun contentLength() = 512L * 1024L
                    override fun source() = slowSource
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body)
                    .build()
            })
            .build()

        var cancelled = false
        val job = launch {
            try {
                UpdateService.downloadApkToDir(cancelDir, info, slowClient) { prog ->
                    if (prog.bytesReceived > 0L) {
                        cancel()
                    }
                }
            } catch (_: CancellationException) {
                cancelled = true
            }
        }
        job.join()
        assertTrue("Expected download job to cancel cleanly", cancelled)
        assertFalse("Expected temp .part file to be cleaned up", cancelDir.resolve("Qplayer-update.apk.part").exists())
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    @Test
    fun parseExpectedSha256_extractsFromReleaseNotesFormats() {
        val hash = "5d6b02b9482b41c19d675b5e3871f90cf4838140accaac1c0085918fe5907a48"
        val notesFullWidth = """
            ## 更新内容
            - 媒体信息四列竖排

            APK SHA-256：$hash
        """.trimIndent()
        assertEquals(hash, UpdateService.parseExpectedSha256(notesFullWidth, "Qplayer-v1.0.2-76.apk"))

        val notesMarkdown = "校验值：**SHA-256**: `${hash.uppercase()}`"
        assertEquals(hash, UpdateService.parseExpectedSha256(notesMarkdown, "Qplayer-v1.0.2-76.apk"))

        val otherHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        val notesSumList = """
            $otherHash  Qplayer-v1.0.2-76-unsigned.apk
            $hash  Qplayer-v1.0.2-76.apk
        """.trimIndent()
        assertEquals(hash, UpdateService.parseExpectedSha256(notesSumList, "Qplayer-v1.0.2-76.apk"))

        assertNull(UpdateService.parseExpectedSha256("本次更新修复若干问题", "Qplayer-v1.0.2-76.apk"))
    }

    @Test
    fun downloadApkToDir_mirrorSuccessAndFallbackOnTimeoutOrError() = runBlocking {
        val directUrl = "https://github.com/mbph884w8z-spec/Qplayer/releases/download/v1.0.2-76/Qplayer-v1.0.2-76.apk"
        val validBytes = "QPLAYER-VALID-APK-PAYLOAD-V76".toByteArray()
        val expectedHash = sha256Hex(validBytes)
        val info = AppUpdateInfo(
            currentVersion = "1.0.1",
            currentVersionCode = 75,
            latestVersion = "1.0.2",
            latestVersionCode = 76,
            tagName = "v1.0.2-76",
            releaseName = "Qplayer v1.0.2-76",
            releaseNotes = "APK SHA-256：$expectedHash",
            htmlUrl = UpdateService.REPO_URL,
            assetName = "Qplayer-v1.0.2-76.apk",
            assetUrl = directUrl,
            assetSize = validBytes.size.toLong(),
            hasUpdate = true
        )
        val testMirrors = listOf("https://mirror1.test/", "https://mirror2.test/")

        // Case 1: Mirror 1 succeeds and hash matches -> never touches mirror 2 or direct
        val requested1 = CopyOnWriteArrayList<String>()
        val client1 = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                requested1.add(url)
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(validBytes.toResponseBody("application/vnd.android.package-archive".toMediaType()))
                    .build()
            })
            .build()
        val dir1 = Files.createTempDirectory("qplayer_mirror_ok_").toFile().apply { deleteOnExit() }
        val file1 = UpdateService.downloadApkToDir(dir1, info, client1, testMirrors) {}
        assertTrue(file1.exists())
        assertEquals(validBytes.size.toLong(), file1.length())
        assertEquals(listOf("https://mirror1.test/$directUrl"), requested1.toList())

        // Case 2: Mirror 1 times out, Mirror 2 returns HTML error page -> falls back to GitHub direct and succeeds
        val requested2 = CopyOnWriteArrayList<String>()
        val client2 = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                requested2.add(url)
                when {
                    url.startsWith("https://mirror1.test/") -> throw SocketTimeoutException("mirror1 timeout")
                    url.startsWith("https://mirror2.test/") -> Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Content-Type", "text/html; charset=utf-8")
                        .body("<html>proxy blocked</html>".toResponseBody("text/html".toMediaType()))
                        .build()
                    else -> Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(validBytes.toResponseBody("application/vnd.android.package-archive".toMediaType()))
                        .build()
                }
            })
            .build()
        val dir2 = Files.createTempDirectory("qplayer_mirror_fb_").toFile().apply { deleteOnExit() }
        val file2 = UpdateService.downloadApkToDir(dir2, info, client2, testMirrors) {}
        assertTrue(file2.exists())
        assertEquals(validBytes.size.toLong(), file2.length())
        assertEquals(
            listOf(
                "https://mirror1.test/$directUrl",
                "https://mirror2.test/$directUrl",
                directUrl
            ),
            requested2.toList()
        )
    }

    @Test
    fun downloadApkToDir_sha256Mismatch_fallsBackToDirectAndFailsCleanlyIfDirectAlsoMismatches() = runBlocking {
        val directUrl = "https://github.com/mbph884w8z-spec/Qplayer/releases/download/v1.0.2-76/Qplayer-v1.0.2-76.apk"
        val validBytes = "QPLAYER-GENUINE-SIGNED-APK-V76".toByteArray()
        val corruptedBytes = "TAMPERED-MIRROR-APK-PAYLOAD".toByteArray()
        val expectedHash = sha256Hex(validBytes)
        val info = AppUpdateInfo(
            currentVersion = "1.0.1",
            currentVersionCode = 75,
            latestVersion = "1.0.2",
            latestVersionCode = 76,
            tagName = "v1.0.2-76",
            releaseName = "Qplayer v1.0.2-76",
            releaseNotes = "APK SHA-256：$expectedHash",
            htmlUrl = UpdateService.REPO_URL,
            assetName = "Qplayer-v1.0.2-76.apk",
            assetUrl = directUrl,
            assetSize = validBytes.size.toLong(),
            hasUpdate = true
        )
        val testMirrors = listOf("https://mirror1.test/", "https://mirror2.test/")

        // Case 1: Mirror 1 returns corrupted bytes -> discards file, jumps straight to direct (skips mirror 2) -> succeeds
        val requested1 = CopyOnWriteArrayList<String>()
        val client1 = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                requested1.add(url)
                val payload = if (url == directUrl) validBytes else corruptedBytes
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(payload.toResponseBody("application/vnd.android.package-archive".toMediaType()))
                    .build()
            })
            .build()
        val dir1 = Files.createTempDirectory("qplayer_hash_recover_").toFile().apply { deleteOnExit() }
        val file1 = UpdateService.downloadApkToDir(dir1, info, client1, testMirrors) {}
        assertTrue(file1.exists())
        assertEquals(validBytes.size.toLong(), file1.length())
        assertEquals(expectedHash, sha256Hex(file1.readBytes()))
        assertEquals(
            listOf("https://mirror1.test/$directUrl", directUrl),
            requested1.toList()
        )

        // Case 2: Both mirror and direct return mismatched hashes -> discards file and throws human-friendly error without code
        val requested2 = CopyOnWriteArrayList<String>()
        val client2 = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                requested2.add(url)
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(corruptedBytes.toResponseBody("application/vnd.android.package-archive".toMediaType()))
                    .build()
            })
            .build()
        val dir2 = Files.createTempDirectory("qplayer_hash_fail_").toFile().apply { deleteOnExit() }
        var caught: UpdateDownloadException? = null
        try {
            UpdateService.downloadApkToDir(dir2, info, client2, testMirrors) {}
        } catch (e: UpdateDownloadException) {
            caught = e
        }
        assertNotNull("Expected UpdateDownloadException when direct hash also mismatches", caught)
        val msg = caught!!.message.orEmpty()
        assertTrue("Expected human-friendly verification error message: $msg", msg.contains("校验"))
        assertFalse("Error message must not expose status/error codes: $msg", Regex("""\b\d{3}\b""").containsMatchIn(msg))
        assertFalse("Error message must not expose raw hash: $msg", msg.contains(expectedHash))
        assertFalse("Corrupted target file must not remain", dir2.resolve("Qplayer-update.apk").exists())
        assertFalse("Corrupted temp file must be discarded", dir2.resolve("Qplayer-update.apk.part").exists())
        assertEquals(
            listOf("https://mirror1.test/$directUrl", directUrl),
            requested2.toList()
        )
    }
}
