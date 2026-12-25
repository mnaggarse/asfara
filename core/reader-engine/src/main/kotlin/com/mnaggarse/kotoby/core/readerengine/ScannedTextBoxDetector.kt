package com.mnaggarse.kotoby.core.readerengine

import android.graphics.Bitmap
import com.mnaggarse.kotoby.core.model.DetectedWordBox
import com.mnaggarse.kotoby.core.model.NormalizedRect
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Language-agnostic detector that locates word/line bounding boxes on scanned PDF page images.
 * Kept behind a minimal interface so an ML detector (e.g. DBNet) can be dropped in later without
 * touching reader UI, selection logic, or PDF annotation storage.
 */
fun interface TextBoxDetector {
    fun detect(bitmap: Bitmap): List<DetectedWordBox>
}

/**
 * Pure-Kotlin classic computer-vision detector tailored for printed Arabic and Latin books:
 * 1. Bradley-Roth adaptive thresholding (handles yellowed paper, shadows, uneven scans).
 * 2. Isolated speck denoising & thin long rule/border suppression.
 * 3. Horizontal band splitting + vertical column gutter detection (supports multi-column pages).
 * 4. Horizontal projection line detection with dot/diacritic band absorption.
 * 5. Intra-line gap word splitting with consistent line height ribbons for clean highlights.
 */
class ScannedTextBoxDetector : TextBoxDetector {

    override fun detect(bitmap: Bitmap): List<DetectedWordBox> {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 16 || h < 16 || bitmap.isRecycled) return emptyList()
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return detectFromArgb(pixels, w, h)
    }

    internal fun detectFromArgb(argb: IntArray, width: Int, height: Int): List<DetectedWordBox> {
        if (width < 16 || height < 16 || argb.size < width * height) return emptyList()

        val binary = binarizeAdaptive(argb, width, height) ?: return emptyList()
        despeckle(binary, width, height)
        removeThinLongRules(binary, width, height)

        val out = mutableListOf<DetectedWordBox>()
        val bands = splitHorizontalBands(binary, width, height, 0, 0, width - 1, height - 1)
        bands.forEachIndexed { bandIdx, band ->
            val columns = splitColumns(binary, width, height, band, depth = 0)
            columns.forEach { col ->
                detectLinesInColumn(binary, width, height, col, bandIdx, out)
            }
        }
        return out
    }

    private data class IntBox(val x0: Int, val y0: Int, val x1: Int, val y1: Int) {
        val w: Int get() = x1 - x0 + 1
        val h: Int get() = y1 - y0 + 1
    }

    private data class RowBand(
        val y0: Int,
        val y1: Int,
        val coreY0: Int = y0,
        val coreY1: Int = y1,
        val locked: Boolean = false,
    ) {
        val h: Int get() = y1 - y0 + 1
        val coreH: Int get() = (coreY1 - coreY0 + 1).coerceAtLeast(1)
    }

    private fun binarizeAdaptive(argb: IntArray, w: Int, h: Int): ByteArray? {
        val total = w * h
        val lum = IntArray(total)
        for (i in 0 until total) {
            val c = argb[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            lum[i] = (77 * r + 150 * g + 29 * b) shr 8
        }

        val stride = w + 1
        val useIntIntegral = total.toLong() * 255L <= Int.MAX_VALUE.toLong()
        val binary = ByteArray(total)
        val radius = (min(w, h) / 40).coerceIn(12, 32)
        var inkCount = 0

        if (useIntIntegral) {
            val integral = IntArray(stride * (h + 1))
            for (y in 0 until h) {
                var rowSum = 0
                val srcRow = y * w
                val prevRow = y * stride
                val curRow = (y + 1) * stride
                for (x in 0 until w) {
                    rowSum += lum[srcRow + x]
                    integral[curRow + x + 1] = integral[prevRow + x + 1] + rowSum
                }
            }
            for (y in 0 until h) {
                val y0 = max(0, y - radius)
                val y1 = min(h - 1, y + radius)
                val r0 = y0 * stride
                val r1 = (y1 + 1) * stride
                val srcRow = y * w
                val bh = y1 - y0 + 1
                for (x in 0 until w) {
                    val x0 = max(0, x - radius)
                    val x1 = min(w - 1, x + radius)
                    val sum = integral[r1 + x1 + 1] - integral[r0 + x1 + 1] - integral[r1 + x0] + integral[r0 + x0]
                    val count = (x1 - x0 + 1) * bh
                    val avg = sum / count
                    val v = lum[srcRow + x]
                    if (v < avg - 16 && v * 100 < avg * 87) {
                        binary[srcRow + x] = 1
                        inkCount++
                    }
                }
            }
        } else {
            val integral = LongArray(stride * (h + 1))
            for (y in 0 until h) {
                var rowSum = 0L
                val srcRow = y * w
                val prevRow = y * stride
                val curRow = (y + 1) * stride
                for (x in 0 until w) {
                    rowSum += lum[srcRow + x]
                    integral[curRow + x + 1] = integral[prevRow + x + 1] + rowSum
                }
            }
            for (y in 0 until h) {
                val y0 = max(0, y - radius)
                val y1 = min(h - 1, y + radius)
                val r0 = y0 * stride
                val r1 = (y1 + 1) * stride
                val srcRow = y * w
                val bh = (y1 - y0 + 1).toLong()
                for (x in 0 until w) {
                    val x0 = max(0, x - radius)
                    val x1 = min(w - 1, x + radius)
                    val sum = integral[r1 + x1 + 1] - integral[r0 + x1 + 1] - integral[r1 + x0] + integral[r0 + x0]
                    val count = (x1 - x0 + 1).toLong() * bh
                    val avg = (sum / count).toInt()
                    val v = lum[srcRow + x]
                    if (v < avg - 16 && v * 100 < avg * 87) {
                        binary[srcRow + x] = 1
                        inkCount++
                    }
                }
            }
        }

        // Skip nearly blank or mostly inverted/solid-dark pages (e.g. dark covers).
        val ratio = inkCount.toFloat() / total.toFloat()
        if (inkCount < 16 || ratio > 0.55f) return null
        return binary
    }

    /** Removes isolated 1-pixel scanner specks while preserving Arabic dots (typically >= 2x2 px). */
    private fun despeckle(binary: ByteArray, w: Int, h: Int) {
        val toClear = BooleanArray(w * h)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                if (binary[idx].toInt() == 0) continue
                var neighbors = 0
                if (binary[idx - w - 1].toInt() != 0) neighbors++
                if (binary[idx - w].toInt() != 0) neighbors++
                if (binary[idx - w + 1].toInt() != 0) neighbors++
                if (binary[idx - 1].toInt() != 0) neighbors++
                if (binary[idx + 1].toInt() != 0) neighbors++
                if (binary[idx + w - 1].toInt() != 0) neighbors++
                if (binary[idx + w].toInt() != 0) neighbors++
                if (binary[idx + w + 1].toInt() != 0) neighbors++
                if (neighbors < 2) toClear[idx] = true
            }
        }
        for (i in binary.indices) {
            if (toClear[i]) binary[i] = 0
        }
    }

    /** Suppresses thin page borders, table rules, and binding lines without erasing crossing glyph stems. */
    private fun removeThinLongRules(binary: ByteArray, w: Int, h: Int) {
        val minHRule = max(100, (w * 0.28f).toInt())
        val minVRule = max(100, (h * 0.28f).toInt())
        val maxHThick = max(6, h / 150)
        val maxVThick = max(7, w / 140)
        val toClear = BooleanArray(w * h)

        for (y in 0 until h) {
            val row = y * w
            var x = 0
            while (x < w) {
                if (binary[row + x].toInt() == 0) {
                    x++
                    continue
                }
                val start = x
                while (x < w && binary[row + x].toInt() != 0) x++
                if (x - start >= minHRule) {
                    for (rx in start until x) {
                        var up = 0
                        while (up <= maxHThick && y - up >= 0 && binary[(y - up) * w + rx].toInt() != 0) up++
                        var down = 0
                        while (down <= maxHThick && y + down < h && binary[(y + down) * w + rx].toInt() != 0) down++
                        if (up + down - 1 <= maxHThick) {
                            toClear[row + rx] = true
                        }
                    }
                }
            }
        }

        for (x in 0 until w) {
            var y = 0
            while (y < h) {
                if (binary[y * w + x].toInt() == 0) {
                    y++
                    continue
                }
                val start = y
                while (y < h && binary[y * w + x].toInt() != 0) y++
                if (y - start >= minVRule) {
                    for (ry in start until y) {
                        var left = 0
                        while (left <= maxVThick && x - left >= 0 && binary[ry * w + (x - left)].toInt() != 0) left++
                        var right = 0
                        while (right <= maxVThick && x + right < w && binary[ry * w + (x + right)].toInt() != 0) right++
                        if (left + right - 1 <= maxVThick) {
                            toClear[ry * w + x] = true
                        }
                    }
                }
            }
        }

        for (i in binary.indices) {
            if (toClear[i]) binary[i] = 0
        }
    }

    private fun trimToInk(binary: ByteArray, w: Int, x0: Int, y0: Int, x1: Int, y1: Int): IntBox? {
        var minX = x1 + 1
        var minY = y1 + 1
        var maxX = x0 - 1
        var maxY = y0 - 1
        for (y in y0..y1) {
            val row = y * w
            for (x in x0..x1) {
                if (binary[row + x].toInt() != 0) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        return if (maxX >= minX && maxY >= minY) IntBox(minX, minY, maxX, maxY) else null
    }

    private fun splitHorizontalBands(
        binary: ByteArray,
        w: Int,
        h: Int,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
    ): List<IntBox> {
        val trimmed = trimToInk(binary, w, x0, y0, x1, y1) ?: return emptyList()
        val bw = trimmed.w
        val rowInk = IntArray(trimmed.h)
        for (y in trimmed.y0..trimmed.y1) {
            val row = y * w
            var c = 0
            for (x in trimmed.x0..trimmed.x1) {
                if (binary[row + x].toInt() != 0) c++
            }
            rowInk[y - trimmed.y0] = c
        }

        val emptyThresh = (bw * 0.002f).toInt()
        val gaps = mutableListOf<Int>()
        var inInk = false
        var emptyRun = 0
        for (c in rowInk) {
            if (c > emptyThresh) {
                if (inInk && emptyRun > 0) gaps.add(emptyRun)
                inInk = true
                emptyRun = 0
            } else if (inInk) {
                emptyRun++
            }
        }
        // Only split into separate horizontal bands on section/header gaps substantially larger
        // than ordinary inter-line spacing so multi-column bodies stay intact across lines.
        val nonTinyGaps = gaps.filter { it >= 4 }.sorted()
        // Only scale band-split gap off line spacing when enough lines exist to establish a rhythm,
        // so a single large gap (e.g. illustration above a caption) still splits cleanly.
        val refLineGap = if (nonTinyGaps.size >= 3) {
            min(nonTinyGaps[nonTinyGaps.size / 2], (h * 0.05f).toInt())
        } else 0
        val minBandGap = max(24, max((h * 0.03f).toInt(), refLineGap * 2))

        val bands = mutableListOf<IntBox>()
        var bandStart = -1
        emptyRun = 0

        for (i in rowInk.indices) {
            if (rowInk[i] > emptyThresh) {
                if (bandStart < 0) bandStart = i
                emptyRun = 0
            } else if (bandStart >= 0) {
                emptyRun++
                if (emptyRun >= minBandGap) {
                    val endIdx = i - emptyRun
                    trimToInk(binary, w, trimmed.x0, trimmed.y0 + bandStart, trimmed.x1, trimmed.y0 + endIdx)?.let {
                        bands.add(it)
                    }
                    bandStart = -1
                    emptyRun = 0
                }
            }
        }
        if (bandStart >= 0) {
            trimToInk(binary, w, trimmed.x0, trimmed.y0 + bandStart, trimmed.x1, trimmed.y1)?.let {
                bands.add(it)
            }
        }
        return bands
    }

    /** Splits genuine multi-column regions on wide vertical white gutters (up to 3 columns). */
    private fun splitColumns(
        binary: ByteArray,
        w: Int,
        h: Int,
        box: IntBox,
        depth: Int,
    ): List<IntBox> {
        if (depth >= 2 || box.w < (w * 0.42f).toInt() || box.h < (h * 0.14f).toInt()) {
            return listOf(box)
        }
        val bw = box.w
        val colInk = IntArray(bw)
        var totalInk = 0
        for (y in box.y0..box.y1) {
            val row = y * w
            for (x in box.x0..box.x1) {
                if (binary[row + x].toInt() != 0) {
                    colInk[x - box.x0]++
                    totalInk++
                }
            }
        }
        if (totalInk == 0) return emptyList()

        val margin = (bw * 0.22f).toInt()
        val minGutter = max(24, (w * 0.04f).toInt())
        val emptyThresh = max(1, (box.h * 0.005f).toInt())
        var bestStart = -1
        var bestEnd = -1
        var curStart = -1

        for (i in margin until (bw - margin)) {
            if (colInk[i] <= emptyThresh) {
                if (curStart < 0) curStart = i
            } else if (curStart >= 0) {
                if (i - curStart > bestEnd - bestStart) {
                    bestStart = curStart
                    bestEnd = i - 1
                }
                curStart = -1
            }
        }
        if (curStart >= 0 && (bw - margin) - curStart > bestEnd - bestStart) {
            bestStart = curStart
            bestEnd = bw - margin - 1
        }

        if (bestStart < 0 || bestEnd - bestStart + 1 < minGutter) return listOf(box)
        val splitX = box.x0 + (bestStart + bestEnd) / 2
        val leftInk = (0..(splitX - box.x0)).sumOf { colInk[it] }
        val rightInk = totalInk - leftInk
        if (leftInk < totalInk * 0.08f || rightInk < totalInk * 0.08f) return listOf(box)

        val leftTrim = trimToInk(binary, w, box.x0, box.y0, splitX - 1, box.y1) ?: return listOf(box)
        val rightTrim = trimToInk(binary, w, splitX + 1, box.y0, box.x1, box.y1) ?: return listOf(box)
        if (leftTrim.h < box.h * 0.60f || rightTrim.h < box.h * 0.60f) return listOf(box)

        return splitColumns(binary, w, h, leftTrim, depth + 1) + splitColumns(binary, w, h, rightTrim, depth + 1)
    }

    private fun detectLinesInColumn(
        binary: ByteArray,
        w: Int,
        h: Int,
        col: IntBox,
        bandIndex: Int,
        out: MutableList<DetectedWordBox>,
    ) {
        val rowInk = IntArray(col.h)
        for (y in col.y0..col.y1) {
            val row = y * w
            var c = 0
            for (x in col.x0..col.x1) {
                if (binary[row + x].toInt() != 0) c++
            }
            rowInk[y - col.y0] = c
        }

        val minRowInk = if (col.w < 80) 1 else 2
        val smoothRowInk = smoothProfile(rowInk)
        val rawBands = mutableListOf<RowBand>()
        var start = -1
        for (i in rowInk.indices) {
            if (rowInk[i] >= minRowInk) {
                if (start < 0) start = i
            } else if (start >= 0) {
                rawBands.add(RowBand(col.y0 + start, col.y0 + i - 1))
                start = -1
            }
        }
        if (start >= 0) {
            rawBands.add(RowBand(col.y0 + start, col.y1))
        }
        if (rawBands.isEmpty()) return

        // Split bands where heavy Arabic tashkeel/diacritics bridge adjacent lines with no empty row.
        val unbridgedBands = mutableListOf<RowBand>()
        for (band in rawBands) {
            unbridgedBands.addAll(splitBridgedBand(band, col.y0, rowInk, smoothRowInk, minRowInk, h, depth = 0))
        }

        val coreLines = mergeDotsAndDiacritics(unbridgedBands, rowInk, col.y0, h)
        val columnLeft = col.x0.toFloat() / w.toFloat()
        var lineIdx = 0

        for (line in coreLines) {
            val lineH = line.h
            if (lineH < 3) continue
            if (isLikelyGraphicBlock(binary, w, h, col.x0, line.y0, col.x1, line.y1)) continue
            val (tightCoreY0, tightCoreY1) = computeCoreSpan(line, rowInk, col.y0)
            val words = splitLineIntoWords(
                binary = binary,
                w = w,
                h = h,
                x0 = col.x0,
                y0 = line.y0,
                x1 = col.x1,
                y1 = line.y1,
                coreY0 = tightCoreY0,
                coreY1 = tightCoreY1,
            )
            if (words.isEmpty()) continue
            val normTop = (line.y0.toFloat() / h.toFloat()).coerceIn(0f, 1f)
            val normBottom = ((line.y1 + 1).toFloat() / h.toFloat()).coerceIn(normTop, 1f)
            for ((wx0, wx1) in words) {
                val normLeft = (wx0.toFloat() / w.toFloat()).coerceIn(0f, 1f)
                val normRight = ((wx1 + 1).toFloat() / w.toFloat()).coerceIn(normLeft, 1f)
                out.add(
                    DetectedWordBox(
                        rect = NormalizedRect(normLeft, normTop, normRight, normBottom),
                        bandIndex = bandIndex,
                        columnLeft = columnLeft,
                        lineIndex = lineIdx,
                    ),
                )
            }
            lineIdx++
        }
    }

    /**
     * Narrows a line's [coreY0..coreY1] onto its true ink-dense baseline so neighbor-line tips
     * peeking into the top/bottom diacritic margins never produce phantom word boxes in empty areas.
     */
    private fun computeCoreSpan(line: RowBand, rawRowInk: IntArray, colY0: Int): Pair<Int, Int> {
        var peak = 0
        for (y in line.coreY0..line.coreY1) {
            val v = rawRowInk[y - colY0]
            if (v > peak) peak = v
        }
        if (peak <= 3) return line.coreY0 to line.coreY1
        val coreThresh = max(2, (peak * 0.25f).roundToInt())
        var c0 = line.coreY0
        while (c0 < line.coreY1 && rawRowInk[c0 - colY0] < coreThresh) c0++
        var c1 = line.coreY1
        while (c1 > c0 && rawRowInk[c1 - colY0] < coreThresh) c1--
        // Pad lightly so punctuation/periods resting on the baseline edge remain included.
        val padded0 = max(line.y0, c0 - 1)
        val padded1 = min(line.y1, c1 + 1)
        return padded0 to padded1
    }

    private fun smoothProfile(src: IntArray): IntArray {
        val n = src.size
        if (n <= 2) return src.copyOf()
        val out = IntArray(n)
        out[0] = (src[0] * 3 + src[1]) / 4
        for (i in 1 until n - 1) {
            out[i] = (src[i - 1] + src[i] * 2 + src[i + 1]) / 4
        }
        out[n - 1] = (src[n - 2] + src[n - 1] * 3) / 4
        return out
    }

    private data class BaselinePeak(val y0: Int, val y1: Int, val peak: Int) {
        val h: Int get() = y1 - y0 + 1
        val centerY: Int get() = (y0 + y1) / 2
    }

    /**
     * Separates multiple Arabic text lines that got glued into a single [RowBand] by dense
     * tashkeel/diacritics overlapping between baselines, cutting at the deepest density valley.
     * Recurses on split sub-bands so a dense/bold line cannot hide fainter glued lines below it.
     */
    private fun splitBridgedBand(
        band: RowBand,
        colY0: Int,
        rawRowInk: IntArray,
        smoothRowInk: IntArray,
        minRowInk: Int,
        pageH: Int,
        depth: Int,
    ): List<RowBand> {
        if (depth >= 4 || band.h < max(20, pageH / 65)) return listOf(band)
        val localStart = band.y0 - colY0
        val localEnd = band.y1 - colY0
        var localPeak = 0
        for (i in localStart..localEnd) {
            if (smoothRowInk[i] > localPeak) localPeak = smoothRowInk[i]
        }
        if (localPeak < minRowInk + 4) return listOf(band)

        var split = extractBaselineSplit(band, colY0, rawRowInk, smoothRowInk, minRowInk, localPeak, pageH, 0.28f, 0.50f)
        // Extra-dense diacritics (stacked shadda + fatha/kasra) can sit around 30–48% of baseline peak.
        if (split.size <= 1 && band.h >= max(34, pageH / 34)) {
            split = extractBaselineSplit(band, colY0, rawRowInk, smoothRowInk, minRowInk, localPeak, pageH, 0.40f, 0.56f)
        }
        if (split.size <= 1 && band.h >= max(46, pageH / 24)) {
            split = extractBaselineSplit(band, colY0, rawRowInk, smoothRowInk, minRowInk, localPeak, pageH, 0.52f, 0.62f)
        }
        if (split.size <= 1) return listOf(band)

        val out = mutableListOf<RowBand>()
        for (sub in split) {
            out.addAll(splitBridgedBand(sub, colY0, rawRowInk, smoothRowInk, minRowInk, pageH, depth + 1))
        }
        return out
    }

    private fun extractBaselineSplit(
        band: RowBand,
        colY0: Int,
        rawRowInk: IntArray,
        smoothRowInk: IntArray,
        minRowInk: Int,
        localPeak: Int,
        pageH: Int,
        peakFraction: Float,
        maxValleyRatio: Float,
    ): List<RowBand> {
        val thresh = max(minRowInk + 1, (localPeak * peakFraction).roundToInt())
        val localStart = band.y0 - colY0
        val localEnd = band.y1 - colY0
        val rawPeaks = mutableListOf<BaselinePeak>()
        var segStart = -1
        var segPeak = 0

        for (i in localStart..localEnd) {
            val v = smoothRowInk[i]
            if (v >= thresh) {
                if (segStart < 0) {
                    segStart = i
                    segPeak = v
                } else if (v > segPeak) {
                    segPeak = v
                }
            } else if (segStart >= 0) {
                rawPeaks.add(BaselinePeak(colY0 + segStart, colY0 + i - 1, segPeak))
                segStart = -1
                segPeak = 0
            }
        }
        if (segStart >= 0) {
            rawPeaks.add(BaselinePeak(colY0 + segStart, band.y1, segPeak))
        }
        if (rawPeaks.size < 2) return listOf(band)

        val maxBaseLineH = max(12, (pageH * 0.09f).toInt())
        val strongHeights = rawPeaks
            .filter { it.peak >= localPeak * 0.45f && it.h <= maxBaseLineH }
            .map { it.h }
            .sorted()
        val refHeights = strongHeights.ifEmpty { rawPeaks.filter { it.h <= maxBaseLineH }.map { it.h }.sorted() }
        if (refHeights.isEmpty()) return listOf(band)
        val medianBaseH = refHeights[refHeights.size / 2]

        val minCandPeak = max(minRowInk + 2, (localPeak * 0.22f).roundToInt())
        // Thin Naskh/traditional Arabic baselines can shrink to 2–3px at higher peak fractions,
        // so rely on minCenterStep to reject diacritic rows rather than forcing tall peaks.
        val minCandH = max(2, (medianBaseH * 0.40f).roundToInt())
        val candidates = rawPeaks.filter { it.peak >= minCandPeak && it.h >= minCandH && it.h <= maxBaseLineH }
        if (candidates.size < 2) return listOf(band)

        val minCenterStep = max(max(12, pageH / 80), (medianBaseH * 1.45f).roundToInt())
        // Two text lines bridged by tashkeel have closely spaced baselines; a huge hollow gap between
        // thin horizontal peaks indicates a bordered/hollowed solid graphic, not glued text lines.
        val maxHollowGap = max(max(40, pageH / 18), (medianBaseH * 3.5f).roundToInt())
        val accepted = mutableListOf(candidates[0])
        val cuts = mutableListOf<Int>()

        for (k in 1 until candidates.size) {
            val prev = accepted.last()
            val cur = candidates[k]
            val vStart = prev.y1 + 1
            val vEnd = cur.y0 - 1
            if (vStart > vEnd) {
                accepted[accepted.lastIndex] = BaselinePeak(prev.y0, max(prev.y1, cur.y1), max(prev.peak, cur.peak))
                continue
            }
            if (vEnd - vStart + 1 > maxHollowGap) return listOf(band)
            // Locate the middle of the deepest density valley between the two baselines.
            var minVal = Int.MAX_VALUE
            var minFirst = vStart
            var minLast = vStart
            for (y in vStart..vEnd) {
                val sv = smoothRowInk[y - colY0]
                if (sv < minVal) {
                    minVal = sv
                    minFirst = y
                    minLast = y
                } else if (sv == minVal) {
                    minLast = y
                }
            }
            val cutY = (minFirst + minLast) / 2
            val isRealValley = minVal <= (min(prev.peak, cur.peak) * maxValleyRatio).roundToInt()
            if (isRealValley && cur.centerY - prev.centerY >= minCenterStep) {
                accepted.add(cur)
                cuts.add(cutY)
            } else if (cur.peak > prev.peak) {
                accepted[accepted.lastIndex] = BaselinePeak(prev.y0, cur.y1, cur.peak)
            } else {
                accepted[accepted.lastIndex] = BaselinePeak(prev.y0, max(prev.y1, cur.y1), prev.peak)
            }
        }

        if (accepted.size < 2) return listOf(band)
        val result = mutableListOf<RowBand>()
        var yStart = band.y0
        for (i in accepted.indices) {
            val yEnd = if (i < cuts.size) cuts[i] else band.y1
            var ty0 = yStart
            var ty1 = yEnd
            while (ty0 < ty1 && rawRowInk[ty0 - colY0] == 0) ty0++
            while (ty1 > ty0 && rawRowInk[ty1 - colY0] == 0) ty1--
            if (ty1 >= ty0) {
                result.add(RowBand(ty0, ty1, coreY0 = accepted[i].y0.coerceIn(ty0, ty1), coreY1 = accepted[i].y1.coerceIn(ty0, ty1), locked = true))
            }
            yStart = yEnd + 1
        }
        return if (result.size >= 2) result else listOf(band)
    }

    /**
     * Merges thin or low-density Arabic dot/tashkeel bands into their nearest core text line so
     * diacritics stay inside the highlight ribbon instead of creating bogus extra lines.
     */
    private fun mergeDotsAndDiacritics(
        rawBands: List<RowBand>,
        rawRowInk: IntArray,
        colY0: Int,
        pageH: Int,
    ): List<RowBand> {
        if (rawBands.size == 1) return rawBands

        fun bandPeak(band: RowBand): Int {
            var p = 0
            for (y in band.y0..band.y1) {
                val v = rawRowInk[y - colY0]
                if (v > p) p = v
            }
            return p
        }

        val bandPeaks = IntArray(rawBands.size) { bandPeak(rawBands[it]) }
        val minCoreFloor = max(6, pageH / 180)
        val maxTextLineH = max(minCoreFloor + 1, (pageH * 0.09f).toInt())
        val heightCandidates = rawBands.filter { it.h in minCoreFloor..maxTextLineH }.map { it.h }.sorted()
        val medianCoreH = if (heightCandidates.isNotEmpty()) heightCandidates[heightCandidates.size / 2] else {
            min(maxTextLineH, rawBands.map { it.h }.sorted()[rawBands.size / 2])
        }
        val peakCandidates = rawBands.indices
            .filter { rawBands[it].h in minCoreFloor..maxTextLineH }
            .map { bandPeaks[it] }
            .sorted()
        val refCorePeak = if (peakCandidates.isNotEmpty()) peakCandidates[(peakCandidates.size * 2) / 3] else 0

        val sliverMaxH = max(5, (medianCoreH * 0.45f).roundToInt())
        val diacriticMaxPeak = (refCorePeak * 0.25f).roundToInt()
        val mergeGap = min(max(12, pageH / 35), max(5, (medianCoreH * 0.55f).roundToInt()))
        // Keep coreTouchGap tiny so two real lines separated by a narrow white gap above tashkeel
        // or ascenders are never glued together (only heal 1px scan dropouts inside a broken line).
        val coreTouchGap = 1

        // A band is treated as diacritics/dots if it is thin vertically OR has very sparse peak ink
        // compared to real baselines (e.g. stacked shadda + fatha / overlapping kasra between lines).
        val isCore = BooleanArray(rawBands.size) { i ->
            val b = rawBands[i]
            b.locked || (b.h > sliverMaxH && (refCorePeak == 0 || bandPeaks[i] >= diacriticMaxPeak))
        }
        if (isCore.none { it }) return rawBands

        val coreOrig = mutableListOf<RowBand>()
        val coreMerged = mutableListOf<RowBand>()
        rawBands.forEachIndexed { idx, band ->
            if (!isCore[idx]) return@forEachIndexed
            val last = coreMerged.lastOrNull()
            // Never re-merge bands that were explicitly split across dense tashkeel valleys.
            if (last != null && !last.locked && !band.locked && band.y0 - last.y1 - 1 <= coreTouchGap) {
                val mergedCoreY0 = min(last.coreY0, band.coreY0)
                val mergedCoreY1 = max(last.coreY1, band.coreY1)
                coreMerged[coreMerged.lastIndex] = RowBand(
                    last.y0,
                    max(last.y1, band.y1),
                    coreY0 = mergedCoreY0,
                    coreY1 = mergedCoreY1,
                )
                coreOrig[coreOrig.lastIndex] = coreMerged[coreMerged.lastIndex]
            } else {
                coreMerged.add(band)
                coreOrig.add(band)
            }
        }

        // Attach each thin/sparse diacritic band to the closest ORIGINAL core baseline (before expansion)
        // so lower tashkeel from line N never steals upper tashkeel from line N+1.
        // If a sparse band bridges two core lines tightly (distance to both <= mergeGap), split it at
        // its lowest-ink row so each line receives only its own diacritics.
        rawBands.forEachIndexed { idx, band ->
            if (isCore[idx]) return@forEachIndexed
            var prevCore = -1
            var prevDist = Int.MAX_VALUE
            var nextCore = -1
            var nextDist = Int.MAX_VALUE
            for (cIdx in coreOrig.indices) {
                val core = coreOrig[cIdx]
                if (core.h > maxTextLineH) continue
                if (core.y1 < band.y0) {
                    val d = band.y0 - core.y1 - 1
                    if (d < prevDist) {
                        prevDist = d
                        prevCore = cIdx
                    }
                } else if (core.y0 > band.y1) {
                    val d = core.y0 - band.y1 - 1
                    if (d < nextDist) {
                        nextDist = d
                        nextCore = cIdx
                    }
                } else {
                    prevCore = cIdx
                    prevDist = 0
                    nextCore = -1
                    break
                }
            }

            if (prevCore >= 0 && nextCore >= 0 && prevDist <= mergeGap && nextDist <= mergeGap && band.h >= 2) {
                var splitY = (band.y0 + band.y1) / 2
                var minInk = Int.MAX_VALUE
                for (y in band.y0..band.y1) {
                    val v = rawRowInk[y - colY0]
                    if (v < minInk) {
                        minInk = v
                        splitY = y
                    }
                }
                val pCur = coreMerged[prevCore]
                coreMerged[prevCore] = RowBand(
                    min(pCur.y0, band.y0),
                    max(pCur.y1, splitY),
                    coreY0 = pCur.coreY0,
                    coreY1 = pCur.coreY1,
                    locked = pCur.locked,
                )
                if (splitY + 1 <= band.y1) {
                    val nCur = coreMerged[nextCore]
                    coreMerged[nextCore] = RowBand(
                        min(nCur.y0, splitY + 1),
                        max(nCur.y1, band.y1),
                        coreY0 = nCur.coreY0,
                        coreY1 = nCur.coreY1,
                        locked = nCur.locked,
                    )
                }
            } else {
                val bestCore = if (prevDist <= nextDist) prevCore else nextCore
                val bestDist = min(prevDist, nextDist)
                if (bestCore >= 0 && bestDist <= mergeGap) {
                    val cur = coreMerged[bestCore]
                    coreMerged[bestCore] = RowBand(
                        min(cur.y0, band.y0),
                        max(cur.y1, band.y1),
                        coreY0 = cur.coreY0,
                        coreY1 = cur.coreY1,
                        locked = cur.locked,
                    )
                } else {
                    coreMerged.add(band)
                }
            }
        }
        coreMerged.sortBy { it.y0 }
        return coreMerged
    }

    private fun isLikelyGraphicBlock(
        binary: ByteArray,
        w: Int,
        h: Int,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
    ): Boolean {
        val bh = y1 - y0 + 1
        if (bh <= (h * 0.12f).toInt()) return false
        if (bh > (h * 0.22f).toInt()) return true
        var ink = 0
        var minX = x1 + 1
        var maxX = x0 - 1
        for (y in y0..y1) {
            val row = y * w
            for (x in x0..x1) {
                if (binary[row + x].toInt() != 0) {
                    ink++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                }
            }
        }
        if (maxX < minX) return true
        val area = (maxX - minX + 1).toLong() * bh.toLong()
        return area > 0L && (ink.toFloat() / area.toFloat()) > 0.35f
    }

    private fun splitLineIntoWords(
        binary: ByteArray,
        w: Int,
        h: Int,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        coreY0: Int,
        coreY1: Int,
    ): List<Pair<Int, Int>> {
        val lineH = y1 - y0 + 1
        val coreH = (coreY1 - coreY0 + 1).coerceAtLeast(1)
        // Cap effective height so heavy tashkeel above/below a line does not inflate wordGapThreshold
        // and accidentally glue adjacent words together.
        val effWordH = min(lineH, max(coreH, (coreH * 1.85f).roundToInt()))
        val lineW = x1 - x0 + 1
        val fullColInk = IntArray(lineW)
        val coreColInk = IntArray(lineW)
        for (y in y0..y1) {
            val row = y * w
            val inCore = y in coreY0..coreY1
            for (x in x0..x1) {
                if (binary[row + x].toInt() != 0) {
                    val lx = x - x0
                    fullColInk[lx]++
                    if (inCore) coreColInk[lx]++
                }
            }
        }

        // Segment strictly on core baseline ink so ascenders/diacritics peeking from neighboring
        // lines or stray specks in the diacritic band never create phantom word boxes in empty areas.
        val rawSegs = mutableListOf<Pair<Int, Int>>()
        var segStart = -1
        for (i in 0 until lineW) {
            if (coreColInk[i] > 0) {
                if (segStart < 0) segStart = i
            } else if (segStart >= 0) {
                rawSegs.add((x0 + segStart) to (x0 + i - 1))
                segStart = -1
            }
        }
        if (segStart >= 0) {
            rawSegs.add((x0 + segStart) to x1)
        }
        if (rawSegs.isEmpty()) return emptyList()

        // Bridge intra-word Arabic gaps (non-connecting letters like ا/د/ر/و) while splitting word spaces.
        val wordGapThreshold = (effWordH * 0.21f).roundToInt().coerceAtLeast(3)
        val merged = mutableListOf<Pair<Int, Int>>()
        var curStart = rawSegs[0].first
        var curEnd = rawSegs[0].second
        for (i in 1 until rawSegs.size) {
            val (ns, ne) = rawSegs[i]
            val gap = ns - curEnd - 1
            if (gap < wordGapThreshold) {
                curEnd = ne
            } else {
                merged.add(curStart to curEnd)
                curStart = ns
                curEnd = ne
            }
        }
        merged.add(curStart to curEnd)

        val maxEdgeArtifactW = max(14, w / 65)
        return merged.filter { (sx, ex) ->
            val sw = ex - sx + 1
            var fullInk = 0
            var coreInk = 0
            for (ix in sx..ex) {
                val lx = ix - x0
                fullInk += fullColInk[lx]
                coreInk += coreColInk[lx]
            }
            val isTinyDust = (sw < 3 && fullInk < 4) || coreInk < 4
            val isEdgeStrip = (sx <= 4 || ex >= w - 5) && sw <= maxEdgeArtifactW
            val isHugeGraphic = sw > (w * 0.45f).toInt() && lineH > (h * 0.08f).toInt() &&
                (fullInk.toFloat() / (sw.toLong() * lineH.toLong()).coerceAtLeast(1L).toFloat()) > 0.35f
            !isTinyDust && !isEdgeStrip && !isHugeGraphic
        }
    }
}
