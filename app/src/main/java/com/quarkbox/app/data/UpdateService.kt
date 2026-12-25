package com.quarkbox.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.quarkbox.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

data class ParsedReleaseTag(
    val versionName: String,
    val versionCode: Int,
    val normalizedTag: String
)

data class AppUpdateInfo(
    val currentVersion: String,
    val currentVersionCode: Int,
    val latestVersion: String,
    val latestVersionCode: Int,
    val tagName: String,
    val releaseName: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val assetName: String,
    val assetUrl: String,
    val assetSize: Long,
    val hasUpdate: Boolean
) {
    val currentDisplayVersion: String
        get() = UpdateService.formatVersionTag(currentVersion, currentVersionCode)

    val latestDisplayVersion: String
        get() = UpdateService.formatVersionTag(latestVersion, latestVersionCode)
}

sealed class UpdateCheckResult {
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckResult()
    data class UpToDate(
        val currentVersionName: String,
        val currentVersionCode: Int,
        val latestTag: String
    ) : UpdateCheckResult() {
        val message: String
            get() = "当前已是最新版本（${UpdateService.formatVersionTag(currentVersionName, currentVersionCode)}）"
    }

    data class NoRelease(
        val message: String = "当前仓库尚未发布正式版本"
    ) : UpdateCheckResult()

    data class NoApkAsset(
        val info: AppUpdateInfo,
        val message: String = "发现新版本 ${info.latestDisplayVersion}，但该版本未附带 APK 安装包"
    ) : UpdateCheckResult()

    data class NetworkError(
        val message: String = "检查更新失败，请检查网络连接后重试"
    ) : UpdateCheckResult()
}

data class UpdateDownloadProgress(
    val stage: String,
    val bytesReceived: Long = 0L,
    val totalBytes: Long = 0L,
    val percent: Float = 0f
)

class UpdateDownloadException(message: String, cause: Throwable? = null) : Exception(message, cause)

object UpdateService {
    const val REPO_URL = "https://github.com/mbph884w8z-spec/Qplayer"
    const val LATEST_API_URL = "https://api.github.com/repos/mbph884w8z-spec/Qplayer/releases/latest"

    private val TAG_REGEX = Regex("""^[vV]?(\d+(?:\.\d+)+)-(\d+)$""")

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun formatVersionTag(
        versionName: String = BuildConfig.VERSION_NAME,
        versionCode: Int = BuildConfig.VERSION_CODE
    ): String {
        val cleanName = versionName.trim().trimStart('v', 'V')
        return "v$cleanName-$versionCode"
    }

    /**
     * 解析 GitHub Release tag：格式必须为 `v<versionName>-<versionCode>`（例如 `v3.5.0-74`）。
     * versionCode 必须为正整数，否则返回 null。
     */
    fun parseReleaseTag(tag: String): ParsedReleaseTag? {
        val trimmed = tag.trim()
        if (trimmed.isEmpty()) return null
        val match = TAG_REGEX.matchEntire(trimmed) ?: return null
        val verName = match.groupValues[1]
        val verCode = match.groupValues[2].toIntOrNull() ?: return null
        if (verCode <= 0) return null
        return ParsedReleaseTag(
            versionName = verName,
            versionCode = verCode,
            normalizedTag = "v$verName-$verCode"
        )
    }

    /**
     * 下载前附件校验：文件名与下载地址路径均必须以 `.apk` 结尾，且为合法 http/https 地址。
     */
    fun isApkAttachment(assetName: String, assetUrl: String): Boolean {
        val name = assetName.trim()
        val url = assetUrl.trim()
        if (name.isEmpty() || url.isEmpty()) return false
        if (!name.lowercase().endsWith(".apk")) return false
        val lowerUrl = url.lowercase()
        if (!lowerUrl.startsWith("https://") && !lowerUrl.startsWith("http://")) return false
        val pathOnly = lowerUrl.substringBefore('?').substringBefore('#')
        return pathOnly.endsWith(".apk")
    }

    private fun newApiRequest(url: String, versionName: String): Request {
        return Request.Builder()
            .url(url)
            .header("User-Agent", "Qplayer-Android/$versionName")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .build()
    }

    suspend fun checkForUpdate(
        currentVersionName: String = BuildConfig.VERSION_NAME,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        apiUrl: String = LATEST_API_URL,
        client: OkHttpClient = httpClient
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val call = client.newCall(newApiRequest(apiUrl, currentVersionName))
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                runCatching { call.cancel() }
            }
        }
        try {
            call.execute().use { resp ->
                if (resp.code == 404) {
                    return@withContext UpdateCheckResult.NoRelease()
                }
                if (!resp.isSuccessful) {
                    return@withContext UpdateCheckResult.NetworkError("检查更新失败，请稍后重试")
                }
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) {
                    return@withContext UpdateCheckResult.NetworkError("检查更新失败，请稍后重试")
                }
                val obj = JSONObject(body)
                parseReleaseResult(obj, currentVersionName, currentVersionCode)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            UpdateCheckResult.NetworkError("网络连接失败，请检查网络后重试")
        } finally {
            cancelHandle?.dispose()
        }
    }

    fun parseReleaseResult(
        obj: JSONObject,
        currentVersionName: String = BuildConfig.VERSION_NAME,
        currentVersionCode: Int = BuildConfig.VERSION_CODE
    ): UpdateCheckResult {
        val rawTag = obj.optString("tag_name", "").trim()
        val parsed = parseReleaseTag(rawTag)
            ?: return UpdateCheckResult.NoRelease("当前仓库尚未发布可识别的版本")

        if (parsed.versionCode <= currentVersionCode) {
            return UpdateCheckResult.UpToDate(
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
                latestTag = parsed.normalizedTag
            )
        }

        val releaseName = obj.optString("name", "").trim().ifBlank { parsed.normalizedTag }
        val releaseNotes = obj.optString("body", "").trim()
        val htmlUrl = obj.optString("html_url", "").trim().ifBlank { "$REPO_URL/releases" }

        val apkAsset = pickBestApkAsset(obj)
        val assetName = apkAsset?.optString("name", "").orEmpty().trim()
        val assetUrl = apkAsset?.optString("browser_download_url", "").orEmpty().trim()
        val assetSize = apkAsset?.optLong("size", 0L)?.coerceAtLeast(0L) ?: 0L

        val info = AppUpdateInfo(
            currentVersion = currentVersionName,
            currentVersionCode = currentVersionCode,
            latestVersion = parsed.versionName,
            latestVersionCode = parsed.versionCode,
            tagName = parsed.normalizedTag,
            releaseName = releaseName,
            releaseNotes = releaseNotes,
            htmlUrl = htmlUrl,
            assetName = assetName,
            assetUrl = assetUrl,
            assetSize = assetSize,
            hasUpdate = true
        )

        return if (isApkAttachment(assetName, assetUrl)) {
            UpdateCheckResult.UpdateAvailable(info)
        } else {
            UpdateCheckResult.NoApkAsset(info)
        }
    }

    private fun pickBestApkAsset(obj: JSONObject): JSONObject? {
        val assets = obj.optJSONArray("assets") ?: return null
        var best: JSONObject? = null
        var bestScore = Int.MIN_VALUE
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name", "").trim()
            val url = a.optString("browser_download_url", "").trim()
            if (!isApkAttachment(name, url)) continue
            val lower = name.lowercase()
            var score = 0
            if (!lower.contains("unsigned")) score += 10
            if (lower.contains("qplayer")) score += 5
            if (lower.contains("release") || lower.contains("android") || lower.contains("native")) score += 3
            if (best == null || score > bestScore) {
                best = a
                bestScore = score
            }
        }
        return best
    }

    suspend fun downloadApk(
        context: Context,
        info: AppUpdateInfo,
        client: OkHttpClient = httpClient,
        onProgress: (UpdateDownloadProgress) -> Unit
    ): File {
        val updatesDir = File(context.cacheDir, "updates")
        return downloadApkToDir(updatesDir, info, client, onProgress)
    }

    internal suspend fun downloadApkToDir(
        updatesDir: File,
        info: AppUpdateInfo,
        client: OkHttpClient = httpClient,
        onProgress: (UpdateDownloadProgress) -> Unit
    ): File = withContext(Dispatchers.IO) {
        if (!isApkAttachment(info.assetName, info.assetUrl)) {
            throw UpdateDownloadException("安装包附件不是有效的 .apk 文件，无法下载")
        }

        updatesDir.mkdirs()
        val tempFile = File(updatesDir, "Qplayer-update.apk.part")
        val targetFile = File(updatesDir, "Qplayer-update.apk")
        if (tempFile.exists()) tempFile.delete()

        onProgress(UpdateDownloadProgress("正在连接下载服务器…", 0L, info.assetSize, 0f))

        val req = Request.Builder()
            .url(info.assetUrl)
            .header("User-Agent", "Qplayer-Android/${info.currentVersion}")
            .build()
        val call = client.newCall(req)
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                runCatching { call.cancel() }
            }
        }

        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw UpdateDownloadException("下载安装包失败，请稍后重试")
                }
                val body = resp.body ?: throw UpdateDownloadException("安装包内容为空，请稍后重试")
                val total = body.contentLength().takeIf { it > 0L } ?: info.assetSize
                var received = 0L
                var lastEmit = 0L
                val buf = ByteArray(32 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            received += n
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 100L || (total > 0L && received >= total)) {
                                lastEmit = now
                                val pct = if (total > 0L) {
                                    (received.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                onProgress(
                                    UpdateDownloadProgress(
                                        stage = "正在下载 ${info.assetName}",
                                        bytesReceived = received,
                                        totalBytes = total,
                                        percent = pct
                                    )
                                )
                            }
                        }
                    }
                }

                if (!coroutineContext.isActive) {
                    throw CancellationException("已取消下载")
                }
                if (received <= 0L) {
                    throw UpdateDownloadException("下载的安装包为空，请稍后重试")
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            onProgress(
                UpdateDownloadProgress(
                    stage = "下载完成，正在调起系统安装器…",
                    bytesReceived = targetFile.length(),
                    totalBytes = targetFile.length(),
                    percent = 1f
                )
            )
            targetFile
        } catch (e: CancellationException) {
            tempFile.delete()
            throw e
        } catch (e: UpdateDownloadException) {
            tempFile.delete()
            throw e
        } catch (e: Throwable) {
            tempFile.delete()
            if (!coroutineContext.isActive) {
                throw CancellationException("已取消下载")
            }
            throw UpdateDownloadException("下载安装包失败，请检查网络连接后重试", e)
        } finally {
            cancelHandle?.dispose()
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openReleasePage(context: Context, url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
