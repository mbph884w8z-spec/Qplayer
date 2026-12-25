package com.quarkbox.app.ui.components

import java.util.ArrayDeque

/**
 * 纯 JVM 可测的 ClearLogo 像素分析与黑底抠图工具。
 *
 * 解决的问题：
 *  - 部分 TMDB 中文 Logo（如《让子弹飞》）实际上是不透明纯黑底矩形 PNG/JPG，
 *    旧逻辑计算全图平均亮度时被黑底拉低（meanLuma < 90），误触发 16 向白描边，
 *    导致整块黑矩形被画出一圈白框。
 *
 * 规则：
 *  1. 检查外圈 2px 边框像素的不透明比例 `opaqueBorderFrac`：
 *     - `< 0.85f` → 认为是原生透明底 Logo，仅统计不透明像素平均亮度/饱和度；
 *     - `>= 0.85f` → 认为是实心矩形图：
 *       - 若外圈均匀近黑（`darkBorderFrac >= 0.85f`）且内部存在明亮前景（`brightInteriorFrac >= 0.02f`），
 *         执行「黑底抠图」（从边缘深色像素 flood-fill 去背 + 内部低亮度中性暗洞按亮度羽化去背 + 轻度反预乘去黑边）；
 *         抠图后若前景像素占比 >= 1%，返回透明化像素并标记 `keyedFromBlackBg = true`；
 *       - 否则（杂色实底/海报误作 Logo），返回 `UnkeyableOpaque`，调用方应跳过或回退洁净文字标题。
 */
object ClearLogoPixelHelper {

    enum class LogoBackgroundKind {
        NATIVE_TRANSPARENT,
        KEYABLE_BLACK_BG,
        UNKEYABLE_OPAQUE
    }

    data class ProcessedLogo(
        val pixels: IntArray,
        val width: Int,
        val height: Int,
        val meanLuma: Float,
        val meanSat: Float,
        val hasTransparency: Boolean,
        val keyedFromBlackBg: Boolean
    )

    private fun lumaOf(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    private fun satOf(argb: Int): Float {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        val mx = maxOf(r, g, b)
        if (mx <= 0) return 0f
        val mn = minOf(r, g, b)
        return (mx - mn).toFloat() / mx.toFloat()
    }

    fun classifyBackground(pixels: IntArray, width: Int, height: Int): LogoBackgroundKind {
        if (width <= 0 || height <= 0 || pixels.size < width * height) {
            return LogoBackgroundKind.UNKEYABLE_OPAQUE
        }
        val ring = minOf(2, minOf(width, height))
        var borderTotal = 0
        var borderOpaque = 0
        var borderDark = 0

        for (y in 0 until height) {
            val inYBand = y < ring || y >= height - ring
            val rowOff = y * width
            for (x in 0 until width) {
                val inXBand = x < ring || x >= width - ring
                if (!inYBand && !inXBand) continue
                val c = pixels[rowOff + x]
                val a = (c ushr 24) and 0xFF
                borderTotal++
                if (a > 240) {
                    borderOpaque++
                    if (lumaOf(c) < 32 && satOf(c) < 0.35f) {
                        borderDark++
                    }
                }
            }
        }
        if (borderTotal == 0) return LogoBackgroundKind.UNKEYABLE_OPAQUE
        val opaqueBorderFrac = borderOpaque.toFloat() / borderTotal.toFloat()
        if (opaqueBorderFrac < 0.85f) {
            return LogoBackgroundKind.NATIVE_TRANSPARENT
        }
        val darkBorderFrac = borderDark.toFloat() / borderOpaque.coerceAtLeast(1).toFloat()
        if (darkBorderFrac < 0.85f) {
            return LogoBackgroundKind.UNKEYABLE_OPAQUE
        }

        // 检查内部是否有足够的明亮前景像素（白/亮灰/彩色字）
        val step = maxOf(1, minOf(width, height) / 120)
        var interiorTotal = 0
        var brightInterior = 0
        var y = ring
        while (y < height - ring) {
            val rowOff = y * width
            var x = ring
            while (x < width - ring) {
                val c = pixels[rowOff + x]
                val a = (c ushr 24) and 0xFF
                if (a > 200) {
                    interiorTotal++
                    if (lumaOf(c) > 90) brightInterior++
                }
                x += step
            }
            y += step
        }
        if (interiorTotal == 0) return LogoBackgroundKind.UNKEYABLE_OPAQUE
        val brightFrac = brightInterior.toFloat() / interiorTotal.toFloat()
        return if (brightFrac >= 0.02f) {
            LogoBackgroundKind.KEYABLE_BLACK_BG
        } else {
            LogoBackgroundKind.UNKEYABLE_OPAQUE
        }
    }

    /**
     * 处理 Logo 像素数组：
     * - 原生透明 Logo：原样保留，仅统计不透明像素的平均亮度/饱和度；
     * - 可抠图黑底 Logo：抠除纯黑背景与字内暗洞，羽化抗锯齿边缘，裁剪透明边距；
     * - 不可抠图实底矩形：返回 null（由调用方回退洁净文字标题）。
     */
    fun processLogoPixels(
        srcPixels: IntArray,
        width: Int,
        height: Int,
        trimMargins: Boolean = false
    ): ProcessedLogo? {
        if (width <= 0 || height <= 0 || srcPixels.size < width * height) return null
        val kind = classifyBackground(srcPixels, width, height)
        if (kind == LogoBackgroundKind.UNKEYABLE_OPAQUE) return null

        val outPixels = if (kind == LogoBackgroundKind.KEYABLE_BLACK_BG) {
            keyOutBlackBackground(srcPixels, width, height) ?: return null
        } else {
            srcPixels.copyOf(width * height)
        }

        val (finalPixels, fw, fh) = if (trimMargins) {
            trimTransparentPixels(outPixels, width, height)
        } else {
            Triple(outPixels, width, height)
        }

        val (meanLuma, meanSat) = computeMeanLumaSat(finalPixels, fw, fh)
        return ProcessedLogo(
            pixels = finalPixels,
            width = fw,
            height = fh,
            meanLuma = meanLuma,
            meanSat = meanSat,
            hasTransparency = true,
            keyedFromBlackBg = (kind == LogoBackgroundKind.KEYABLE_BLACK_BG)
        )
    }

    private fun keyOutBlackBackground(src: IntArray, w: Int, h: Int): IntArray? {
        val total = w * h
        val out = src.copyOf(total)
        val visited = BooleanArray(total)
        val queue = ArrayDeque<Int>()

        fun isBgSeed(argb: Int): Boolean {
            val a = (argb ushr 24) and 0xFF
            if (a <= 16) return true
            return lumaOf(argb) < 56 && satOf(argb) < 0.40f
        }

        // 从四条边缘的深色像素出发 BFS 标记连通背景
        for (x in 0 until w) {
            val top = x
            if (!visited[top] && isBgSeed(src[top])) {
                visited[top] = true; queue.add(top)
            }
            val bot = (h - 1) * w + x
            if (!visited[bot] && isBgSeed(src[bot])) {
                visited[bot] = true; queue.add(bot)
            }
        }
        for (y in 0 until h) {
            val left = y * w
            if (!visited[left] && isBgSeed(src[left])) {
                visited[left] = true; queue.add(left)
            }
            val right = y * w + (w - 1)
            if (!visited[right] && isBgSeed(src[right])) {
                visited[right] = true; queue.add(right)
            }
        }

        while (queue.isNotEmpty()) {
            val idx = queue.removeFirst()
            val x = idx % w
            val y = idx / w
            if (x > 0) {
                val n = idx - 1
                if (!visited[n] && isBgSeed(src[n])) { visited[n] = true; queue.add(n) }
            }
            if (x + 1 < w) {
                val n = idx + 1
                if (!visited[n] && isBgSeed(src[n])) { visited[n] = true; queue.add(n) }
            }
            if (y > 0) {
                val n = idx - w
                if (!visited[n] && isBgSeed(src[n])) { visited[n] = true; queue.add(n) }
            }
            if (y + 1 < h) {
                val n = idx + w
                if (!visited[n] && isBgSeed(src[n])) { visited[n] = true; queue.add(n) }
            }
        }

        var foregroundCount = 0
        for (i in 0 until total) {
            val c = src[i]
            val a = (c ushr 24) and 0xFF
            if (a <= 16) {
                out[i] = 0
                continue
            }
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val luma = lumaOf(c)
            val sat = satOf(c)

            val newAlpha: Int
            var nr = r
            var ng = g
            var nb = b

            if (visited[i]) {
                // 外围背景区域：纯黑完全透明，过渡抗锯齿像素按亮度羽化并提亮去黑边
                newAlpha = when {
                    luma <= 16 -> 0
                    luma >= 64 -> a
                    else -> ((luma - 16) * a / 48).coerceIn(0, a)
                }
                if (newAlpha in 1..254) {
                    val scale = 255f / newAlpha.toFloat()
                    nr = (r * scale).toInt().coerceIn(0, 255)
                    ng = (g * scale).toInt().coerceIn(0, 255)
                    nb = (b * scale).toInt().coerceIn(0, 255)
                }
            } else if (luma < 56 && sat < 0.25f) {
                // 被笔画包围的内部纯黑孔洞（如「让 / 弹 / 飞」内部空白）：同样按亮度平滑透明化
                newAlpha = when {
                    luma <= 12 -> 0
                    else -> ((luma - 12) * a / 44).coerceIn(0, a)
                }
                if (newAlpha in 1..254) {
                    val scale = 255f / newAlpha.toFloat()
                    nr = (r * scale).toInt().coerceIn(0, 255)
                    ng = (g * scale).toInt().coerceIn(0, 255)
                    nb = (b * scale).toInt().coerceIn(0, 255)
                }
            } else {
                newAlpha = a
            }

            if (newAlpha == 0) {
                out[i] = 0
            } else {
                if (newAlpha > 128) foregroundCount++
                out[i] = (newAlpha shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }

        val fgFrac = foregroundCount.toFloat() / total.toFloat()
        return if (fgFrac >= 0.01f) out else null
    }

    fun trimTransparentPixels(pixels: IntArray, w: Int, h: Int): Triple<IntArray, Int, Int> {
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val a = (pixels[row + x] ushr 24) and 0xFF
                if (a > 8) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return Triple(pixels, w, h)
        val cw = maxX - minX + 1
        val ch = maxY - minY + 1
        if (cw == w && ch == h) return Triple(pixels, w, h)
        val cropped = IntArray(cw * ch)
        for (y in 0 until ch) {
            System.arraycopy(pixels, (minY + y) * w + minX, cropped, y * cw, cw)
        }
        return Triple(cropped, cw, ch)
    }

    fun computeMeanLumaSat(pixels: IntArray, w: Int, h: Int): Pair<Float, Float> {
        val step = maxOf(1, minOf(w, h) / 160)
        var sum = 0.0
        var satSum = 0.0
        var count = 0
        var y = 0
        while (y < h) {
            val row = y * w
            var x = 0
            while (x < w) {
                val c = pixels[row + x]
                val a = (c ushr 24) and 0xFF
                if (a > 128) {
                    sum += lumaOf(c)
                    satSum += satOf(c)
                    count++
                }
                x += step
            }
            y += step
        }
        val meanLuma = if (count > 0) (sum / count).toFloat() else 255f
        val meanSat = if (count > 0) (satSum / count).toFloat() else 0f
        return meanLuma to meanSat
    }
}
