package com.mnaggarse.asfara.core.readerengine.ocr

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin line preprocessor matching Waraqa's `ocr.py` inference contract:
 * 1. Composite transparent ARGB pixels over white and convert to 8-bit Rec.601 grayscale.
 * 2. Gentle contrast normalization (dark-mode inversion, uneven paper flattening, faint stretch).
 * 3. Margin framing around ink (matching training lines: ~20% vertical, ~40% horizontal paper border).
 * 4. Aspect-preserving resize to [lineHeight] (clamped to [8..maxWidth]) using Catmull-Rom bicubic
 *    when upscaling and area-averaging when downscaling.
 * 5. Invert normalized values so paper is `0.0f` and ink is `1.0f`.
 */
internal object WaraqaLinePreprocessor {

    const val DEFAULT_LINE_HEIGHT = 64
    const val DEFAULT_MAX_WIDTH = 2048
    const val PAD_RIGHT = 16

    private const val UNEVEN_PAPER_RANGE = 40f
    private const val FAINT_CONTRAST_RANGE = 100f

    data class PreprocessedLine(
        val data: FloatArray,
        val width: Int,
        val height: Int,
    )

    fun preprocessArgb(
        argb: IntArray,
        width: Int,
        height: Int,
        lineHeight: Int = DEFAULT_LINE_HEIGHT,
        maxWidth: Int = DEFAULT_MAX_WIDTH,
    ): PreprocessedLine {
        val rawGray = argbToGray(argb, width, height)
        val norm = normalizeContrastGentle(rawGray, width, height)
        val (framed, fw, fh) = frameLineWithPaperMargin(norm, width, height)
        val resizedWidth = ((fw.toFloat() * lineHeight.toFloat()) / fh.toFloat())
            .roundToInt()
            .coerceIn(8, maxWidth)
        val resized = if (fh < lineHeight) {
            resizeBicubic(framed, fw, fh, resizedWidth, lineHeight)
        } else {
            resizeArea(framed, fw, fh, resizedWidth, lineHeight)
        }
        val data = FloatArray(resized.size) { i -> 1.0f - (resized[i].toInt() and 0xFF) / 255.0f }
        return PreprocessedLine(data = data, width = resizedWidth, height = lineHeight)
    }

    internal fun roundUpToMultiple(n: Int, multiple: Int): Int {
        if (multiple <= 1) return n
        val rem = n % multiple
        return if (rem == 0) n else n + (multiple - rem)
    }

    private fun argbToGray(argb: IntArray, w: Int, h: Int): ByteArray {
        val total = w * h
        val out = ByteArray(total)
        for (i in 0 until total) {
            val c = argb[i]
            val a = (c ushr 24) and 0xFF
            var r = (c ushr 16) and 0xFF
            var g = (c ushr 8) and 0xFF
            var b = c and 0xFF
            if (a < 255) {
                r = (r * a + 255 * (255 - a) + 127) / 255
                g = (g * a + 255 * (255 - a) + 127) / 255
                b = (b * a + 255 * (255 - a) + 127) / 255
            }
            val lum = (77 * r + 150 * g + 29 * b + 128) shr 8
            out[i] = lum.coerceIn(0, 255).toByte()
        }
        return out
    }

    private fun histogram(gray: ByteArray): IntArray {
        val hist = IntArray(256)
        for (b in gray) hist[b.toInt() and 0xFF]++
        return hist
    }

    private fun percentileFromHist(hist: IntArray, total: Int, pct: Float): Float {
        if (total <= 0) return 0f
        val target = ((total - 1) * (pct / 100f)).roundToInt().coerceIn(0, total - 1)
        var acc = 0
        for (v in 0..255) {
            acc += hist[v]
            if (acc > target) return v.toFloat()
        }
        return 255f
    }

    private fun normalizeContrastGentle(src: ByteArray, w: Int, h: Int): ByteArray {
        if (min(w, h) < 4) return src.copyOf()
        val total = w * h
        var gray = src.copyOf()

        var hist = histogram(gray)
        var lo = percentileFromHist(hist, total, 1f)
        var hi = percentileFromHist(hist, total, 99f)
        if (hi - lo >= 25f) {
            val mid = (lo + hi) * 0.5f
            var brightCount = 0
            for (b in gray) if ((b.toInt() and 0xFF) > mid) brightCount++
            if (brightCount.toFloat() / total.toFloat() < 0.5f) {
                for (i in gray.indices) gray[i] = (255 - (gray[i].toInt() and 0xFF)).toByte()
            }
        }

        if (min(w, h) >= 8) {
            val k = max(3, (min(w, h) / 3) or 1)
            val paper = estimatePaperBackground(gray, w, h, k)
            val pHist = histogram(paper)
            val pLo = percentileFromHist(pHist, total, 5f)
            val pHi = percentileFromHist(pHist, total, 95f)
            if (pHi - pLo > UNEVEN_PAPER_RANGE) {
                for (i in 0 until total) {
                    val pv = max(1, paper[i].toInt() and 0xFF).toFloat()
                    val v = (gray[i].toInt() and 0xFF).toFloat()
                    gray[i] = ((v / pv) * 255f).roundToInt().coerceIn(0, 255).toByte()
                }
            }
        }

        hist = histogram(gray)
        lo = percentileFromHist(hist, total, 1f)
        hi = percentileFromHist(hist, total, 99f)
        if (hi - lo in 25f..(FAINT_CONTRAST_RANGE - 0.01f)) {
            val scale = 255f / (hi - lo)
            for (i in 0 until total) {
                val v = ((gray[i].toInt() and 0xFF) - lo) * scale
                gray[i] = v.roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return gray
    }

    /** Approximates Waraqa's morphological-closing paper estimator in O(w*h) using 1D sliding extrema. */
    private fun estimatePaperBackground(gray: ByteArray, w: Int, h: Int, k: Int): ByteArray {
        val radius = k / 2
        val dilated = separableExtremum(gray, w, h, radius, findMax = true)
        val closed = separableExtremum(dilated, w, h, radius, findMax = false)
        return separableBoxBlur(closed, w, h, radius)
    }

    private fun separableExtremum(src: ByteArray, w: Int, h: Int, radius: Int, findMax: Boolean): ByteArray {
        if (radius <= 0) return src.copyOf()
        val horiz = ByteArray(w * h)
        val dq = IntArray(max(w, h))
        for (y in 0 until h) {
            val row = y * w
            var head = 0
            var tail = 0
            for (x in 0 until w + radius) {
                if (x < w) {
                    val v = src[row + x].toInt() and 0xFF
                    while (tail > head) {
                        val backV = src[row + dq[tail - 1]].toInt() and 0xFF
                        if ((findMax && backV <= v) || (!findMax && backV >= v)) tail-- else break
                    }
                    dq[tail++] = x
                }
                val outX = x - radius
                if (outX >= 0) {
                    while (dq[head] < outX - radius) head++
                    horiz[row + outX] = src[row + dq[head]]
                }
            }
        }
        val out = ByteArray(w * h)
        for (x in 0 until w) {
            var head = 0
            var tail = 0
            for (y in 0 until h + radius) {
                if (y < h) {
                    val v = horiz[y * w + x].toInt() and 0xFF
                    while (tail > head) {
                        val backV = horiz[dq[tail - 1] * w + x].toInt() and 0xFF
                        if ((findMax && backV <= v) || (!findMax && backV >= v)) tail-- else break
                    }
                    dq[tail++] = y
                }
                val outY = y - radius
                if (outY >= 0) {
                    while (dq[head] < outY - radius) head++
                    out[outY * w + x] = horiz[dq[head] * w + x]
                }
            }
        }
        return out
    }

    private fun separableBoxBlur(src: ByteArray, w: Int, h: Int, radius: Int): ByteArray {
        if (radius <= 0) return src.copyOf()
        val horiz = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            var sum = 0
            var count = 0
            for (x in 0..min(w - 1, radius)) {
                sum += src[row + x].toInt() and 0xFF
                count++
            }
            for (x in 0 until w) {
                horiz[row + x] = sum / count
                val remX = x - radius
                if (remX >= 0) {
                    sum -= src[row + remX].toInt() and 0xFF
                    count--
                }
                val addX = x + radius + 1
                if (addX < w) {
                    sum += src[row + addX].toInt() and 0xFF
                    count++
                }
            }
        }
        val out = ByteArray(w * h)
        for (x in 0 until w) {
            var sum = 0
            var count = 0
            for (y in 0..min(h - 1, radius)) {
                sum += horiz[y * w + x]
                count++
            }
            for (y in 0 until h) {
                out[y * w + x] = (sum / count).coerceIn(0, 255).toByte()
                val remY = y - radius
                if (remY >= 0) {
                    sum -= horiz[remY * w + x]
                    count--
                }
                val addY = y + radius + 1
                if (addY < h) {
                    sum += horiz[addY * w + x]
                    count++
                }
            }
        }
        return out
    }

    /**
     * Trims excessive outer whitespace while keeping paper margins matching Waraqa training lines
     * (~20% of ink height vertically, ~40% horizontally) filled with the 90th-percentile paper shade.
     */
    private fun frameLineWithPaperMargin(gray: ByteArray, w: Int, h: Int): Triple<ByteArray, Int, Int> {
        val total = w * h
        val hist = histogram(gray)
        val lo = percentileFromHist(hist, total, 1f)
        val hi = percentileFromHist(hist, total, 99f)
        if (hi - lo < 25f) return Triple(gray, w, h)
        val paper = percentileFromHist(hist, total, 90f).roundToInt().coerceIn(0, 255)
        val thr = min((lo + 0.8f * (hi - lo)), hi - 15f)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if ((gray[row + x].toInt() and 0xFF) <= thr) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return Triple(gray, w, h)
        val th = (maxY - minY + 1).coerceAtLeast(1)
        val pv = max(2, (0.20f * th).roundToInt())
        val ph = max(2, (0.40f * th).roundToInt())

        val wantX0 = minX - ph
        val wantY0 = minY - pv
        val wantX1 = maxX + 1 + ph
        val wantY1 = maxY + 1 + pv
        val outW = (wantX1 - wantX0).coerceAtLeast(1)
        val outH = (wantY1 - wantY0).coerceAtLeast(1)
        val out = ByteArray(outW * outH) { paper.toByte() }
        for (sy in max(0, wantY0) until min(h, wantY1)) {
            val dy = sy - wantY0
            val srcRow = sy * w
            val dstRow = dy * outW
            for (sx in max(0, wantX0) until min(w, wantX1)) {
                out[dstRow + (sx - wantX0)] = gray[srcRow + sx]
            }
        }
        return Triple(out, outW, outH)
    }

    private fun cubicWeight(x: Float): Float {
        val ax = abs(x)
        return when {
            ax <= 1f -> (1.5f * ax - 2.5f) * ax * ax + 1f
            ax < 2f -> ((-0.5f * ax + 2.5f) * ax - 4f) * ax + 2f
            else -> 0f
        }
    }

    private fun resizeBicubic(src: ByteArray, sw: Int, sh: Int, dw: Int, dh: Int): ByteArray {
        val tmp = FloatArray(dw * sh)
        val scaleX = sw.toFloat() / dw.toFloat()
        for (dx in 0 until dw) {
            val sx = (dx + 0.5f) * scaleX - 0.5f
            val base = floor(sx).toInt()
            val wx = FloatArray(4) { k -> cubicWeight(sx - (base + k - 1)) }
            for (y in 0 until sh) {
                val row = y * sw
                var acc = 0f
                var wSum = 0f
                for (k in 0..3) {
                    val ix = (base + k - 1).coerceIn(0, sw - 1)
                    val w = wx[k]
                    acc += (src[row + ix].toInt() and 0xFF) * w
                    wSum += w
                }
                tmp[y * dw + dx] = if (wSum != 0f) acc / wSum else 0f
            }
        }
        val out = ByteArray(dw * dh)
        val scaleY = sh.toFloat() / dh.toFloat()
        for (dy in 0 until dh) {
            val sy = (dy + 0.5f) * scaleY - 0.5f
            val base = floor(sy).toInt()
            val wy = FloatArray(4) { k -> cubicWeight(sy - (base + k - 1)) }
            val dstRow = dy * dw
            for (x in 0 until dw) {
                var acc = 0f
                var wSum = 0f
                for (k in 0..3) {
                    val iy = (base + k - 1).coerceIn(0, sh - 1)
                    val w = wy[k]
                    acc += tmp[iy * dw + x] * w
                    wSum += w
                }
                val v = if (wSum != 0f) acc / wSum else 0f
                out[dstRow + x] = v.roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    private fun resizeArea(src: ByteArray, sw: Int, sh: Int, dw: Int, dh: Int): ByteArray {
        val out = ByteArray(dw * dh)
        val scaleX = sw.toFloat() / dw.toFloat()
        val scaleY = sh.toFloat() / dh.toFloat()
        for (dy in 0 until dh) {
            val sy0 = dy * scaleY
            val sy1 = (dy + 1) * scaleY
            val iy0 = floor(sy0).toInt().coerceIn(0, sh - 1)
            val iy1 = ceil(sy1).toInt().coerceIn(iy0 + 1, sh)
            val dstRow = dy * dw
            for (dx in 0 until dw) {
                val sx0 = dx * scaleX
                val sx1 = (dx + 1) * scaleX
                val ix0 = floor(sx0).toInt().coerceIn(0, sw - 1)
                val ix1 = ceil(sx1).toInt().coerceIn(ix0 + 1, sw)
                var sum = 0f
                var area = 0f
                for (iy in iy0 until iy1) {
                    val wy = min(sy1, iy + 1f) - max(sy0, iy.toFloat())
                    val srcRow = iy * sw
                    for (ix in ix0 until ix1) {
                        val wx = min(sx1, ix + 1f) - max(sx0, ix.toFloat())
                        val wt = wx * wy
                        sum += (src[srcRow + ix].toInt() and 0xFF) * wt
                        area += wt
                    }
                }
                val v = if (area > 0f) sum / area else 0f
                out[dstRow + dx] = v.roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }
}
