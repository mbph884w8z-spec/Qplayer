package com.quarkbox.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * H7 Hero 艺术字标题：透明 Logo 图处理。
 *
 * 问题：不同影片的 clearLogo 图宽高比、四周透明留白差异极大，直接按原图 Fit 会出现
 * 「细长的看起来很小、方正的看起来很大、有的靠左有的靠中」。
 *
 * 做法：
 * 1) 解码后按 alpha 包围盒裁掉四周透明留白（视觉尺寸才是真实尺寸）；
 * 2) 裁完的图缓存在内存里，同一部片只算一次；
 * 3) 交给调用侧装进统一固定框（最大宽 36% 屏宽、最大高 16% 屏高，等比不拉伸）。
 */
object ClearLogoCache {

    private val cache = HashMap<String, ImageBitmap?>()

    /**
     * H20：详情页艺术标题用的 logo + 不透明像素平均亮度/饱和度 + 透明度标记。
     * 只有原生透明且「低亮度 + 低饱和度」（深色/中性灰黑）才判为需要白描边的深色 logo；
     * 实心黑底 logo 会先经过 [ClearLogoPixelHelper.processLogoPixels] 自动抠除纯黑背景；
     * 不可抠图的杂色实底矩形则返回 null，调用方回退洁净文字标题。
     */
    data class LogoArt(
        val image: ImageBitmap,
        val meanLuma: Float,
        val meanSat: Float,
        val hasTransparency: Boolean = true,
        val keyedFromBlackBg: Boolean = false
    )

    private val rawCache = HashMap<String, LogoArt?>()

    fun clearCache() {
        cache.clear()
        rawCache.clear()
    }

    private fun decodeSampledArgb(filePath: String): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(filePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1024) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeFile(filePath, opts)
    }.getOrNull()

    private fun decodeSampledArgb(bytes: ByteArray): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1024) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }.getOrNull()

    private fun processToLogoArt(bmp: Bitmap, trimMargins: Boolean): LogoArt? {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return null
        val srcPixels = IntArray(w * h)
        bmp.getPixels(srcPixels, 0, w, 0, 0, w, h)
        val processed = ClearLogoPixelHelper.processLogoPixels(srcPixels, w, h, trimMargins = trimMargins)
            ?: return null
        val resultBmp = Bitmap.createBitmap(processed.width, processed.height, Bitmap.Config.ARGB_8888)
        resultBmp.setPixels(processed.pixels, 0, processed.width, 0, 0, processed.width, processed.height)
        return LogoArt(
            image = resultBmp.asImageBitmap(),
            meanLuma = processed.meanLuma,
            meanSat = processed.meanSat,
            hasTransparency = processed.hasTransparency,
            keyedFromBlackBg = processed.keyedFromBlackBg
        )
    }

    suspend fun loadRawWithLuma(path: String): LogoArt? = withContext(Dispatchers.IO) {
        if (rawCache.containsKey(path)) return@withContext rawCache[path]
        val art = decodeSampledArgb(path)?.let { processToLogoArt(it, trimMargins = false) }
        rawCache[path] = art
        art
    }

    /** Remote equivalent of [loadRawWithLuma] for token-free Emby ClearLogo URLs. */
    suspend fun loadRawWithLumaUrl(url: String, client: OkHttpClient): LogoArt? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        if (rawCache.containsKey(url)) return@withContext rawCache[url]
        val art = runCatching {
            val req = Request.Builder().url(url).get().build()
            val bytes = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                resp.body?.bytes() ?: return@runCatching null
            }
            decodeSampledArgb(bytes)?.let { processToLogoArt(it, trimMargins = false) }
        }.getOrNull()
        rawCache[url] = art
        art
    }

    suspend fun load(path: String): ImageBitmap? = withContext(Dispatchers.IO) {
        if (cache.containsKey(path)) return@withContext cache[path]
        val result = decodeSampledArgb(path)?.let { processToLogoArt(it, trimMargins = true)?.image }
        cache[path] = result
        result
    }

    /** Loads a remote ClearLogo (e.g. token-free Emby Logo URL) using an auth-injecting [OkHttpClient]. */
    suspend fun loadUrl(url: String, client: OkHttpClient): ImageBitmap? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        if (cache.containsKey(url)) return@withContext cache[url]
        val result = runCatching {
            val req = Request.Builder().url(url).get().build()
            val bytes = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                resp.body?.bytes() ?: return@runCatching null
            }
            decodeSampledArgb(bytes)?.let { processToLogoArt(it, trimMargins = true)?.image }
        }.getOrNull()
        cache[url] = result
        result
    }
}
