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
import java.nio.file.Files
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
    fun parseReleaseTag_validAndInvalidFormats() {
        val standard = UpdateService.parseReleaseTag("v1.0.0-74")
        assertNotNull(standard)
        assertEquals("1.0.0", standard?.versionName)
        assertEquals(74, standard?.versionCode)
        assertEquals("v1.0.0-74", standard?.normalizedTag)

        val upperV = UpdateService.parseReleaseTag("  V1.1.1-100  ")
        assertNotNull(upperV)
        assertEquals("1.1.1", upperV?.versionName)
        assertEquals(100, upperV?.versionCode)
        assertEquals("v1.1.1-100", upperV?.normalizedTag)

        val noPrefix = UpdateService.parseReleaseTag("1.0.0-75")
        assertNotNull(noPrefix)
        assertEquals("1.0.0", noPrefix?.versionName)
        assertEquals(75, noPrefix?.versionCode)
        assertEquals("v1.0.0-75", noPrefix?.normalizedTag)

        // Invalid tags
        assertNull(UpdateService.parseReleaseTag(""))
        assertNull(UpdateService.parseReleaseTag("v1.0.0"))
        assertNull(UpdateService.parseReleaseTag("v1.0.0-abc"))
        assertNull(UpdateService.parseReleaseTag("v1.0.0-0"))
        assertNull(UpdateService.parseReleaseTag("v1.0.0--5"))
        assertNull(UpdateService.parseReleaseTag("release-74"))
        assertNull(UpdateService.parseReleaseTag("v3-74"))
    }

    @Test
    fun checkForUpdate_newerVersionCode_returnsUpdateAvailableWithBestApk() = runBlocking {
        val releaseJson = """
            {
              "tag_name": "v1.0.1-75",
              "name": "Qplayer v1.0.1-75",
              "body": "- 新增自动检查更新\n- 优化播放稳定性",
              "html_url": "https://github.com/mbph884w8z-spec/Qplayer/releases/tag/v1.0.1-75",
              "assets": [
                {
                  "name": "SHA256SUMS.txt",
                  "size": 128,
                  "browser_download_url": "https://github.com/mbph884w8z-spec/Qplayer/releases/download/v1.0.1-75/SHA256SUMS.txt"
                },
                {
                  "name": "Qplayer-v1.0.1-75-unsigned.apk",
                  "size": 25000000,
                  "browser_download_url": "https://github.com/mbph884w8z-spec/Qplayer/releases/download/v1.0.1-75/Qplayer-v1.0.1-75-unsigned.apk"
                },
                {
                  "name": "Qplayer-v1.0.1-75-release.apk",
                  "size": 26123456,
                  "browser_download_url": "https://github.com/mbph884w8z-spec/Qplayer/releases/download/v1.0.1-75/Qplayer-v1.0.1-75-release.apk"
                }
              ]
            }
        """.trimIndent()

        val client = mockHttpClient { 200 to releaseJson }
        val result = UpdateService.checkForUpdate(
            currentVersionName = "1.0.0",
            currentVersionCode = 74,
            apiUrl = "https://mock.github.local/repos/mbph884w8z-spec/Qplayer/releases/latest",
            client = client
        )

        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        val info = (result as UpdateCheckResult.UpdateAvailable).info
        assertTrue(info.hasUpdate)
        assertEquals("v1.0.0-74", info.currentDisplayVersion)
        assertEquals("v1.0.1-75", info.latestDisplayVersion)
        assertEquals(75, info.latestVersionCode)
        assertEquals("Qplayer-v1.0.1-75-release.apk", info.assetName)
        assertEquals(26123456L, info.assetSize)
        assertTrue(info.releaseNotes.contains("新增自动检查更新"))
    }

    @Test
    fun checkForUpdate_comparesVersionCodeNumerically() = runBlocking {
        // 100 > 99 numerically (even though "100" < "99" lexicographically)
        val clientNewer = mockHttpClient {
            200 to """
                {
                  "tag_name": "v1.0.0-100",
                  "assets": [
                    {
                      "name": "Qplayer-v1.0.0-100.apk",
                      "size": 1024,
                      "browser_download_url": "https://github.com/mbph884w8z-spec/Qplayer/releases/download/v1.0.0-100/Qplayer-v1.0.0-100.apk"
                    }
                  ]
                }
            """.trimIndent()
        }
        val resNewer = UpdateService.checkForUpdate(
            currentVersionName = "1.0.0",
            currentVersionCode = 99,
            apiUrl = "https://mock.github.local/releases/latest",
            client = clientNewer
        )
        assertTrue(resNewer is UpdateCheckResult.UpdateAvailable)

        // Same versionCode -> UpToDate
        val clientSame = mockHttpClient {
            200 to """{"tag_name": "v1.0.0-74", "assets": []}"""
        }
        val resSame = UpdateService.checkForUpdate(
            currentVersionName = "1.0.0",
            currentVersionCode = 74,
            apiUrl = "https://mock.github.local/releases/latest",
            client = clientSame
        )
        assertTrue(resSame is UpdateCheckResult.UpToDate)
        assertTrue((resSame as UpdateCheckResult.UpToDate).message.contains("v1.0.0-74"))

        // Lower versionCode even with higher versionName -> UpToDate (strictly versionCode numeric)
        val clientLowerCode = mockHttpClient {
            200 to """{"tag_name": "v4.0.0-73", "assets": []}"""
        }
        val resLower = UpdateService.checkForUpdate(
            currentVersionName = "1.0.0",
            currentVersionCode = 74,
            apiUrl = "https://mock.github.local/releases/latest",
            client = clientLowerCode
        )
        assertTrue(resLower is UpdateCheckResult.UpToDate)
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
        assertEquals("v1.1.0-75", noApk.info.latestDisplayVersion)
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
}
