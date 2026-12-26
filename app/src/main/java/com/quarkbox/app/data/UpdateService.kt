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
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

data class ParsedReleaseTag(
    val versionName: String,
    val versionCode: Int? = null,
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

    /**
     * GitHub Release APK 下载加速镜像前缀列表（实测可用，按顺序优先尝试，失败或超时自动回退 GitHub 直连）。
     * 仅用于 APK 下载，检查更新的 GitHub API 请求仍走直连；后续如需更换镜像，直接修改此处常量即可。
     */
    val GITHUB_DOWNLOAD_MIRRORS: List<String> = listOf(
        "https://cdn.gh-proxy.org/",
        "https://gh-proxy.com/"
    )

    private const val MIRROR_CONNECT_TIMEOUT_MS = 10_000
    private const val MIRROR_READ_TIMEOUT_MS = 20_000

    private val TAG_REGEX = Regex("""^[vV]?(\d+(?:\.\d+)+)(?:-(\d+))?$""")
    private val HEX64_REGEX = Regex("""\b([0-9a-fA-F]{64})\b""")
    private val LABELED_SHA256_REGEX = Regex(
        """(?i)(?:apk\s*)?sha-?256(?:\s*\([^)]*\))?\s*[*_`]*\s*[:：=]?\s*[*_`]*\s*([0-9a-f]{64})\b"""
    )
    private val SHA256SUM_APK_REGEX = Regex("""(?i)\b([0-9a-f]{64})\s+\*?[^\s]+\.apk\b""")

    internal data class DownloadRoute(
        val url: String,
        val isMirror: Boolean
    )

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
        @Suppress("UNUSED_PARAMETER") versionCode: Int = BuildConfig.VERSION_CODE
    ): String {
        val cleanName = versionName.trim().trimStart('v', 'V').substringBefore('-')
        return "v$cleanName"
    }

    /**
     * 解析 GitHub Release tag：
     * - 标准语义版本：`v<major>.<minor>.<patch>`（例如 `v1.0.3`、`V1.1.0`、`1.0.3`）
     * - 兼容旧版后缀格式：`v<versionName>-<versionCode>`（例如 `v1.0.2-76`），若带后缀则 versionCode 须为正整数。
     * 返回的 [ParsedReleaseTag.normalizedTag] 统一为不带 `-<versionCode>` 的 `v<versionName>` 形式。
     */
    fun parseReleaseTag(tag: String): ParsedReleaseTag? {
        val trimmed = tag.trim()
        if (trimmed.isEmpty()) return null
        val match = TAG_REGEX.matchEntire(trimmed) ?: return null
        val verName = match.groupValues[1]
        val rawCode = match.groupValues[2]
        val verCode: Int? = if (rawCode.isEmpty()) {
            null
        } else {
            val parsedCode = rawCode.toIntOrNull() ?: return null
            if (parsedCode <= 0) return null
            parsedCode
        }
        return ParsedReleaseTag(
            versionName = verName,
            versionCode = verCode,
            normalizedTag = "v$verName"
        )
    }

    /**
     * 按语义版本（点分整数段）比较两个 versionName：
     * - 自动忽略前导 `v`/`V` 与旧版 `-<versionCode>` 后缀
     * - 逐段按数值比较（如 `1.0.10` > `1.0.2`，`1.0` == `1.0.0`）
     * 返回 >0 表示 [a] 新于 [b]，0 表示相等，<0 表示 [a] 旧于 [b]。
     */
    fun compareSemanticVersion(a: String, b: String): Int {
        val partsA = parseSemverSegments(a)
        val partsB = parseSemverSegments(b)
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    private fun parseSemverSegments(version: String): List<Int> {
        val cleaned = version.trim().trimStart('v', 'V').substringBefore('-')
        if (cleaned.isEmpty()) return emptyList()
        return cleaned.split('.').map { seg -> seg.trim().toIntOrNull() ?: 0 }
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

        if (compareSemanticVersion(parsed.versionName, currentVersionName) <= 0) {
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
            latestVersionCode = parsed.versionCode ?: 0,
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

    /**
     * 判断是否为可走 GitHub 加速镜像的下载地址（仅匹配 github.com / githubusercontent.com，
     * 检查更新 API 不经过此方法）。
     */
    fun isGithubDownloadUrl(url: String): Boolean {
        val host = runCatching { URI(url.trim()).host?.lowercase(Locale.US) }.getOrNull().orEmpty()
        return host == "github.com" ||
            host.endsWith(".github.com") ||
            host == "githubusercontent.com" ||
            host.endsWith(".githubusercontent.com")
    }

    /**
     * 生成 APK 下载路由顺序：GitHub 链接优先依次走镜像代理，最后回退 GitHub 直连；非 GitHub 链接直接下载。
     */
    internal fun buildDownloadRoutes(
        assetUrl: String,
        mirrors: List<String> = GITHUB_DOWNLOAD_MIRRORS
    ): List<DownloadRoute> {
        val cleanUrl = assetUrl.trim()
        if (!isGithubDownloadUrl(cleanUrl)) {
            return listOf(DownloadRoute(url = cleanUrl, isMirror = false))
        }
        return buildList {
            mirrors.forEach { rawPrefix ->
                val prefix = rawPrefix.trim().trimEnd('/')
                if (prefix.isNotEmpty()) {
                    add(DownloadRoute(url = "$prefix/$cleanUrl", isMirror = true))
                }
            }
            add(DownloadRoute(url = cleanUrl, isMirror = false))
        }
    }

    /**
     * 从 Release 说明中解析公布的 APK SHA-256 哈希（64 位十六进制，统一小写）。
     * 支持 `APK SHA-256：<hex>`、`SHA-256: <hex>`、Markdown 代码块与 `<hex>  xxx.apk` 格式。
     * 未公布时返回 null。
     */
    fun parseExpectedSha256(releaseNotes: String, assetName: String = ""): String? {
        if (releaseNotes.isBlank()) return null
        val targetAsset = assetName.trim()
        if (targetAsset.isNotEmpty()) {
            releaseNotes.lineSequence().forEach { line ->
                if (line.contains(targetAsset, ignoreCase = true)) {
                    HEX64_REGEX.find(line)?.let { match ->
                        return match.groupValues[1].lowercase(Locale.US)
                    }
                }
            }
        }
        LABELED_SHA256_REGEX.find(releaseNotes)?.let { match ->
            return match.groupValues[1].lowercase(Locale.US)
        }
        SHA256SUM_APK_REGEX.find(releaseNotes)?.let { match ->
            return match.groupValues[1].lowercase(Locale.US)
        }
        return null
    }

    private fun ByteArray.toLowerHex(): String {
        val chars = CharArray(size * 2)
        val hex = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }

    suspend fun downloadApk(
        context: Context,
        info: AppUpdateInfo,
        client: OkHttpClient = httpClient,
        onProgress: (UpdateDownloadProgress) -> Unit
    ): File {
        val updatesDir = File(context.cacheDir, "updates")
        return downloadApkToDir(updatesDir, info, client, GITHUB_DOWNLOAD_MIRRORS, onProgress)
    }

    internal suspend fun downloadApkToDir(
        updatesDir: File,
        info: AppUpdateInfo,
        client: OkHttpClient = httpClient,
        mirrors: List<String> = GITHUB_DOWNLOAD_MIRRORS,
        onProgress: (UpdateDownloadProgress) -> Unit
    ): File = withContext(Dispatchers.IO) {
        if (!isApkAttachment(info.assetName, info.assetUrl)) {
            throw UpdateDownloadException("安装包附件不是有效的 .apk 文件，无法下载")
        }

        updatesDir.mkdirs()
        val tempFile = File(updatesDir, "Qplayer-update.apk.part")
        val targetFile = File(updatesDir, "Qplayer-update.apk")
        if (tempFile.exists()) tempFile.delete()

        val expectedSha256 = parseExpectedSha256(info.releaseNotes, info.assetName)
        val routes = buildDownloadRoutes(info.assetUrl, mirrors)
        val directIndex = routes.indexOfLast { !it.isMirror }.coerceAtLeast(0)

        var routeIndex = 0
        while (routeIndex < routes.size) {
            coroutineContext.ensureActive()
            val route = routes[routeIndex]
            if (tempFile.exists()) tempFile.delete()

            val connectStage = when {
                routeIndex == 0 && route.isMirror -> "正在连接加速下载通道…"
                routeIndex == 0 -> "正在连接下载服务器…"
                route.isMirror -> "正在切换备用加速通道…"
                else -> "正在切换官方直连下载…"
            }
            onProgress(UpdateDownloadProgress(connectStage, 0L, info.assetSize, 0f))

            val routeClient = if (route.isMirror) {
                client.newBuilder()
                    .connectTimeout(
                        minOf(client.connectTimeoutMillis, MIRROR_CONNECT_TIMEOUT_MS).toLong(),
                        TimeUnit.MILLISECONDS
                    )
                    .readTimeout(
                        minOf(client.readTimeoutMillis, MIRROR_READ_TIMEOUT_MS).toLong(),
                        TimeUnit.MILLISECONDS
                    )
                    .build()
            } else {
                client
            }

            val req = Request.Builder()
                .url(route.url)
                .header("User-Agent", "Qplayer-Android/${info.currentVersion}")
                .build()
            val call = routeClient.newCall(req)
            val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
                if (cause is CancellationException) {
                    runCatching { call.cancel() }
                }
            }

            var actualSha256: String? = null
            var routeError: Throwable? = null

            try {
                call.execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw UpdateDownloadException("下载安装包失败，请稍后重试")
                    }
                    val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                    if (route.isMirror && contentType.contains("text/html")) {
                        throw UpdateDownloadException("加速通道返回异常，正在切换通道")
                    }
                    val body = resp.body ?: throw UpdateDownloadException("安装包内容为空，请稍后重试")
                    val total = body.contentLength().takeIf { it > 0L } ?: info.assetSize
                    var received = 0L
                    var lastEmit = 0L
                    val buf = ByteArray(32 * 1024)
                    val digest = MessageDigest.getInstance("SHA-256")

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = input.read(buf)
                                if (n <= 0) break
                                output.write(buf, 0, n)
                                digest.update(buf, 0, n)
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
                    actualSha256 = digest.digest().toLowerHex()
                }
            } catch (e: CancellationException) {
                tempFile.delete()
                throw e
            } catch (e: Throwable) {
                tempFile.delete()
                if (!coroutineContext.isActive) {
                    throw CancellationException("已取消下载")
                }
                routeError = e
            } finally {
                cancelHandle?.dispose()
            }

            if (routeError != null) {
                if (route.isMirror && routeIndex + 1 < routes.size) {
                    routeIndex++
                    continue
                }
                if (routeError is UpdateDownloadException && !route.isMirror) {
                    throw routeError
                }
                throw UpdateDownloadException("下载安装包失败，请检查网络连接后重试", routeError)
            }

            // SHA-256 完整性校验：若 Release 说明公布了哈希，不一致则丢弃文件；
            // 镜像下载不一致时直接回退 GitHub 直连重下一次，直连仍不一致才报错。
            if (expectedSha256 != null && !actualSha256.equals(expectedSha256, ignoreCase = true)) {
                tempFile.delete()
                if (route.isMirror) {
                    onProgress(
                        UpdateDownloadProgress(
                            stage = "安装包校验未通过，正在切换官方直连重新下载…",
                            bytesReceived = 0L,
                            totalBytes = info.assetSize,
                            percent = 0f
                        )
                    )
                    routeIndex = directIndex
                    continue
                }
                throw UpdateDownloadException("安装包校验失败，文件可能已损坏，请稍后重试")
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
            return@withContext targetFile
        }

        tempFile.delete()
        throw UpdateDownloadException("下载安装包失败，请检查网络连接后重试")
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
