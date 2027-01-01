package com.mnaggarse.asfara.core.readerengine

import android.graphics.Bitmap
import com.mnaggarse.asfara.core.model.DetectedWordBox
import com.mnaggarse.asfara.core.model.NormalizedRect
import kotlin.math.abs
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
        val numStrips = (col.w / 90).coerceIn(1, 8)
        val rawRowInk = IntArray(col.h)
        val stripInk = Array(numStrips) { IntArray(col.h) }
        for (y in col.y0..col.y1) {
            val ry = y - col.y0
            val row = y * w
            for (x in col.x0..col.x1) {
                if (binary[row + x].toInt() != 0) {
                    rawRowInk[ry]++
                    val s = (((x - col.x0) * numStrips) / col.w).coerceIn(0, numStrips - 1)
                    stripInk[s][ry]++
                }
            }
        }

        val skewShift = estimateColumnSkew(stripInk, col.x0, col.w, col.h)
        val rowInk: IntArray
        val alignedStrips: Array<IntArray>
        if (skewShift != 0) {
            val stripOffsets = IntArray(numStrips) { s ->
                val cx = col.x0 + ((s * 2 + 1) * col.w) / (2 * numStrips)
                skewDyAtX(cx, col.x0, col.w, skewShift)
            }
            val deskewedRow = IntArray(col.h)
            val deskewedStrips = Array(numStrips) { IntArray(col.h) }
            for (i in 0 until col.h) {
                var sum = 0
                for (s in 0 until numStrips) {
                    val srcIdx = i + stripOffsets[s]
                    if (srcIdx in 0 until col.h) {
                        val v = stripInk[s][srcIdx]
                        deskewedStrips[s][i] = v
                        sum += v
                    }
                }
                deskewedRow[i] = sum
            }
            rowInk = deskewedRow
            alignedStrips = deskewedStrips
        } else {
            rowInk = rawRowInk
            alignedStrips = stripInk
        }

        val minRowInk = if (col.w < 80) 1 else 2
        val smooth1 = smoothProfile(rowInk)
        val smooth2 = smoothProfile(smooth1)
        val rhythm = estimateColumnRhythm(
            binary = binary,
            w = w,
            h = h,
            colX0 = col.x0,
            colW = col.w,
            colY0 = col.y0,
            rawRowInk = rowInk,
            smooth1 = smooth1,
            smooth2 = smooth2,
            stripInk = alignedStrips,
            skewShift = skewShift,
            minRowInk = minRowInk,
            colH = col.h,
        )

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

        // Split bands where heavy Arabic tashkeel, superscripts, or tight leading bridge adjacent lines.
        val unbridgedBands = mutableListOf<RowBand>()
        for (band in rawBands) {
            unbridgedBands.addAll(
                splitBridgedBand(
                    binary = binary,
                    w = w,
                    pageH = h,
                    band = band,
                    colX0 = col.x0,
                    colY0 = col.y0,
                    colW = col.w,
                    rawRowInk = rowInk,
                    smooth1 = smooth1,
                    smooth2 = smooth2,
                    stripInk = alignedStrips,
                    skewShift = skewShift,
                    rhythm = rhythm,
                    minRowInk = minRowInk,
                ),
            )
        }

        val coreLines = mergeDotsAndDiacritics(
            binary = binary,
            w = w,
            pageH = h,
            colX0 = col.x0,
            colW = col.w,
            colY0 = col.y0,
            rawBands = unbridgedBands,
            rawRowInk = rowInk,
            stripInk = alignedStrips,
            skewShift = skewShift,
            rhythm = rhythm,
        )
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
                skewShift = skewShift,
            )
            if (words.isEmpty()) continue
            for ((wx0, wx1) in words) {
                val dy0 = skewDyAtX(wx0, col.x0, col.w, skewShift)
                val dy1 = skewDyAtX(wx1, col.x0, col.w, skewShift)
                val wy0 = (line.y0 + min(dy0, dy1)).coerceIn(0, h - 1)
                val wy1 = (line.y1 + max(dy0, dy1)).coerceIn(wy0, h - 1)
                val normTop = (wy0.toFloat() / h.toFloat()).coerceIn(0f, 1f)
                val normBottom = ((wy1 + 1).toFloat() / h.toFloat()).coerceIn(normTop, 1f)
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

    private fun skewDyAtX(x: Int, colX0: Int, colW: Int, shift: Int): Int {
        if (shift == 0 || colW <= 1) return 0
        val norm = ((x - colX0).toFloat() / (colW - 1).toFloat()) - 0.5f
        return (shift * norm).roundToInt()
    }

    /**
     * Estimates subtle scanner page tilt across a text column using adjacent-strip cross-correlation.
     * Comparing only neighboring strips keeps per-pair vertical offsets tiny (<= 4px), preventing
     * cross-line aliasing and ensuring short paragraph-end lines never induce false skew on straight pages.
     */
    private fun estimateColumnSkew(
        stripInk: Array<IntArray>,
        colX0: Int,
        colW: Int,
        colH: Int,
    ): Int {
        val numStrips = stripInk.size
        if (numStrips < 4 || colH < 48 || colW < 240) return 0
        val maxSkew = min(24, (colW * 0.04f).toInt())
        if (maxSkew < 2) return 0

        val smoothStrips = Array(numStrips) { smoothProfile(stripInk[it]) }
        val stripCenters = IntArray(numStrips) { s ->
            colX0 + ((s * 2 + 1) * colW) / (2 * numStrips)
        }

        fun adjacentCorrelation(shift: Int): Long {
            val offsets = IntArray(numStrips) { s -> skewDyAtX(stripCenters[s], colX0, colW, shift) }
            var total = 0L
            for (s in 0 until numStrips - 1) {
                val d0 = offsets[s]
                val d1 = offsets[s + 1]
                val s0 = smoothStrips[s]
                val s1 = smoothStrips[s + 1]
                val yMin = max(0, max(-d0, -d1))
                val yMax = min(colH, min(colH - d0, colH - d1))
                for (i in yMin until yMax) {
                    total += s0[i + d0].toLong() * s1[i + d1].toLong()
                }
            }
            return total
        }

        val zeroCorr = adjacentCorrelation(0)
        if (zeroCorr <= 0L) return 0
        var bestShift = 0
        var bestCorr = zeroCorr
        var sh = -maxSkew
        while (sh <= maxSkew) {
            if (sh != 0) {
                val c = adjacentCorrelation(sh)
                if (c > bestCorr) {
                    bestCorr = c
                    bestShift = sh
                }
            }
            sh += 2
        }
        for (fine in intArrayOf(bestShift - 1, bestShift + 1)) {
            if (fine != 0 && fine in -maxSkew..maxSkew) {
                val c = adjacentCorrelation(fine)
                if (c > bestCorr) {
                    bestCorr = c
                    bestShift = fine
                }
            }
        }
        return if (bestCorr * 100L > zeroCorr * 103L) bestShift else 0
    }

    private data class ColumnRhythm(
        val refFwhm: Int,
        val refPitch: Int,
        val refPeak: Int,
        val refStripPeak: Int = 0,
        val refRunLen: Float = 0f,
    )

    private data class BandMetrics(
        val meanRunLen: Float,
        val maxStripPeak: Int,
    )

    private data class CandidatePeak(
        val cy: Int,
        val peak: Int,
        val f0: Int,
        val f1: Int,
        val b0: Int,
        val b1: Int,
        val maxStripPeak: Int = 0,
        val meanRunLen: Float = 0f,
    ) {
        val fwhm: Int get() = (f1 - f0 + 1).coerceAtLeast(2)
    }

    /**
     * Measures how horizontally continuous (baseline-like) vs fragmented (tashkeel/dot-like) a row
     * band is across its peak-density rows (>= 78% of local peak), along with its strongest
     * single-strip density. Sampling peak rows only avoids diluting razor-thin Arabic baselines
     * with non-connector letter rows above/below the baseline.
     */
    private fun measureBandMetrics(
        binary: ByteArray,
        w: Int,
        h: Int,
        colX0: Int,
        colW: Int,
        y0: Int,
        y1: Int,
        colY0: Int,
        rawRowInk: IntArray,
        stripInk: Array<IntArray>,
        skewShift: Int,
    ): BandMetrics {
        val numStrips = stripInk.size
        val ly0 = (y0 - colY0).coerceAtLeast(0)
        val ly1 = (y1 - colY0).coerceAtMost(rawRowInk.lastIndex).coerceAtMost(stripInk[0].lastIndex)
        var peakInk = 0
        for (y in ly0..ly1) {
            if (rawRowInk[y] > peakInk) peakInk = rawRowInk[y]
        }
        val rowThresh = if (peakInk > 3) max(2, (peakInk * 0.78f).roundToInt()) else 1

        var maxStripPeak = 0
        for (y in ly0..ly1) {
            if (rawRowInk[y] < rowThresh) continue
            for (s in 0 until numStrips) {
                val sv = stripInk[s][y]
                if (sv > maxStripPeak) maxStripPeak = sv
            }
        }
        val colX1 = colX0 + colW - 1
        var totalInk = 0
        var totalRuns = 0
        if (skewShift == 0) {
            for (y in (colY0 + ly0)..(colY0 + ly1)) {
                if (y !in 0 until h || rawRowInk[y - colY0] < rowThresh) continue
                val row = y * w
                var inRun = false
                for (x in colX0..colX1) {
                    if (binary[row + x].toInt() != 0) {
                        totalInk++
                        if (!inRun) {
                            totalRuns++
                            inRun = true
                        }
                    } else {
                        inRun = false
                    }
                }
            }
        } else {
            val dys = IntArray(colW) { lx -> skewDyAtX(colX0 + lx, colX0, colW, skewShift) }
            for (y in (colY0 + ly0)..(colY0 + ly1)) {
                if (rawRowInk[y - colY0] < rowThresh) continue
                var inRun = false
                for (lx in 0 until colW) {
                    val imgY = y + dys[lx]
                    if (imgY in 0 until h && binary[imgY * w + colX0 + lx].toInt() != 0) {
                        totalInk++
                        if (!inRun) {
                            totalRuns++
                            inRun = true
                        }
                    } else {
                        inRun = false
                    }
                }
            }
        }
        val meanRunLen = if (totalRuns > 0) totalInk.toFloat() / totalRuns.toFloat() else 0f
        return BandMetrics(meanRunLen = meanRunLen, maxStripPeak = maxStripPeak)
    }

    /**
     * Real printed Arabic baselines are razor-thin with long connected strokes, while stacked
     * tashkeel bands are often vertically taller yet fragmented and weaker in every strip.
     */
    private fun isDiacriticSignature(
        maxStripPeak: Int,
        meanRunLen: Float,
        refStripPeak: Int,
        refRunLen: Float,
    ): Boolean {
        if (refRunLen <= 0f || refStripPeak <= 0) return false
        val weakStrip = maxStripPeak < (refStripPeak * 0.74f).roundToInt()
        val fragmented = meanRunLen < refRunLen * 0.68f
        return weakStrip && fragmented
    }

    /**
     * Estimates the column's dominant baseline thickness (55%-FWHM), typical peak density, local
     * strip density, horizontal run continuity, and line-to-line pitch from the upper baseline
     * cluster so dense full-width tashkeel bands cannot poison column rhythm statistics.
     */
    private fun estimateColumnRhythm(
        binary: ByteArray,
        w: Int,
        h: Int,
        colX0: Int,
        colW: Int,
        colY0: Int,
        rawRowInk: IntArray,
        smooth1: IntArray,
        smooth2: IntArray,
        stripInk: Array<IntArray>,
        skewShift: Int,
        minRowInk: Int,
        colH: Int,
    ): ColumnRhythm {
        var colMaxPeak = 0
        for (v in smooth2) if (v > colMaxPeak) colMaxPeak = v
        val fallbackFwhm = max(8, h / 120)
        if (colMaxPeak < minRowInk + 4) {
            return ColumnRhythm(refFwhm = fallbackFwhm, refPitch = 0, refPeak = colMaxPeak)
        }

        val strongThresh = max(minRowInk + 4, (colMaxPeak * 0.30f).roundToInt())
        val maxBaseH = max(14, (h * 0.085f).toInt())
        val rawStrong = mutableListOf<CandidatePeak>()
        var idx = 0
        while (idx < colH) {
            val p0 = idx
            val v = smooth2[idx]
            while (idx + 1 < colH && smooth2[idx + 1] == v) idx++
            val p1 = idx
            idx++
            if (v < strongThresh) continue
            val leftLower = p0 == 0 || smooth2[p0 - 1] < v
            val rightLower = p1 == colH - 1 || smooth2[p1 + 1] < v
            if (!leftLower || !rightLower) continue

            var pk = 0
            for (k in p0..p1) if (smooth1[k] > pk) pk = smooth1[k]
            val half = max(minRowInk + 1, (pk * 0.55f).roundToInt())
            var f0 = p0
            while (f0 > 0 && smooth1[f0 - 1] >= half && smooth2[f0 - 1] <= smooth2[f0] + 1) f0--
            var f1 = p1
            while (f1 < colH - 1 && smooth1[f1 + 1] >= half && smooth2[f1 + 1] <= smooth2[f1] + 1) f1++
            if (f1 - f0 + 1 <= maxBaseH) {
                rawStrong.add(CandidatePeak((p0 + p1) / 2, pk, f0, f1, f0, f1))
            }
        }
        if (rawStrong.isEmpty()) {
            return ColumnRhythm(refFwhm = fallbackFwhm, refPitch = 0, refPeak = colMaxPeak)
        }

        // Suppress secondary descender/ascender shoulders among strong candidates before measuring pitch.
        val minQuickStep = max(11, h / 105)
        val sortedByPk = rawStrong.sortedByDescending { it.peak }
        val kept = mutableListOf<CandidatePeak>()
        for (cand in sortedByPk) {
            val clash = kept.any { k ->
                val d = abs(k.cy - cand.cy)
                if (d < minQuickStep) {
                    true
                } else {
                    val v0 = min(k.cy, cand.cy) + 1
                    val v1 = max(k.cy, cand.cy) - 1
                    var minV = Int.MAX_VALUE
                    for (y in v0..v1) if (smooth1[y] < minV) minV = smooth1[y]
                    d < max(18, h / 55) && minV > (min(k.peak, cand.peak) * 0.66f).roundToInt()
                }
            }
            if (!clash) {
                val m = measureBandMetrics(
                    binary = binary,
                    w = w,
                    h = h,
                    colX0 = colX0,
                    colW = colW,
                    y0 = colY0 + cand.f0,
                    y1 = colY0 + cand.f1,
                    colY0 = colY0,
                    rawRowInk = rawRowInk,
                    stripInk = stripInk,
                    skewShift = skewShift,
                )
                kept.add(cand.copy(maxStripPeak = m.maxStripPeak, meanRunLen = m.meanRunLen))
            }
        }

        // Anchor references on the 80th percentile so even when 2/3 of peaks are upper/lower
        // tashkeel bands, the reference lands cleanly on genuine baseline rows.
        val p80Idx = (kept.size * 4) / 5
        val upperPeak = kept.map { it.peak }.sorted()[p80Idx.coerceIn(0, kept.lastIndex)]
        val upperStripPeak = kept.map { it.maxStripPeak }.sorted()[p80Idx.coerceIn(0, kept.lastIndex)]
        val upperRunLen = kept.map { it.meanRunLen }.sorted()[p80Idx.coerceIn(0, kept.lastIndex)]

        val baselines = kept.filter { cand ->
            !isDiacriticSignature(
                maxStripPeak = cand.maxStripPeak,
                meanRunLen = cand.meanRunLen,
                refStripPeak = upperStripPeak,
                refRunLen = upperRunLen,
            ) && (
                cand.peak >= (upperPeak * 0.68f).roundToInt() ||
                    cand.maxStripPeak >= (upperStripPeak * 0.78f).roundToInt()
                )
        }.ifEmpty { kept }.sortedBy { it.cy }

        val fwhms = baselines.map { it.fwhm }.sorted()
        val refFwhm = fwhms[fwhms.size / 2]
        val peaks = baselines.map { it.peak }.sorted()
        val refPeak = peaks[(peaks.size * 3) / 5]
        val stripPeaks = baselines.map { it.maxStripPeak }.sorted()
        val refStripPeak = stripPeaks[stripPeaks.size / 2]
        val runLens = baselines.map { it.meanRunLen }.sorted()
        val refRunLen = runLens[runLens.size / 2]

        val minPlausibleStep = max(11, (refFwhm * 1.35f).roundToInt())
        val maxPlausibleStep = max(refFwhm * 6, h / 9)
        val steps = mutableListOf<Int>()
        for (k in 1 until baselines.size) {
            val step = baselines[k].cy - baselines[k - 1].cy
            if (step in minPlausibleStep..maxPlausibleStep) steps.add(step)
        }
        steps.sort()
        val refPitch = if (steps.isNotEmpty()) steps[steps.size / 2] else 0
        return ColumnRhythm(
            refFwhm = refFwhm,
            refPitch = refPitch,
            refPeak = refPeak,
            refStripPeak = refStripPeak,
            refRunLen = refRunLen,
        )
    }

    /**
     * Narrows a line's [coreY0..coreY1] outward from its densest baseline row, stopping at the
     * valley before upper/lower tashkeel so heavy diacritics neither inflate wordGapThreshold nor
     * fill inter-word gaps inside coreColInk.
     */
    private fun computeCoreSpan(line: RowBand, rawRowInk: IntArray, colY0: Int): Pair<Int, Int> {
        var peak = 0
        var yPeak = line.coreY0
        for (y in line.coreY0..line.coreY1) {
            val v = rawRowInk[y - colY0]
            if (v > peak) {
                peak = v
                yPeak = y
            }
        }
        if (peak <= 3) return line.coreY0 to line.coreY1
        val coreThresh = max(2, (peak * 0.42f).roundToInt())
        val valleyThresh = (peak * 0.72f).roundToInt()
        val climbStep = max(2, peak / 20)

        var c0 = yPeak
        var minSeen = peak
        while (c0 > line.coreY0) {
            val nextV = rawRowInk[c0 - 1 - colY0]
            if (nextV < coreThresh) break
            if (minSeen < valleyThresh && nextV > minSeen + climbStep) break
            if (nextV < minSeen) minSeen = nextV
            c0--
        }

        var c1 = yPeak
        minSeen = peak
        while (c1 < line.coreY1) {
            val nextV = rawRowInk[c1 + 1 - colY0]
            if (nextV < coreThresh) break
            if (minSeen < valleyThresh && nextV > minSeen + climbStep) break
            if (nextV < minSeen) minSeen = nextV
            c1++
        }

        val padded0 = if (c0 > line.coreY0 && rawRowInk[c0 - 1 - colY0] <= rawRowInk[c0 - colY0]) c0 - 1 else c0
        val padded1 = if (c1 < line.coreY1 && rawRowInk[c1 + 1 - colY0] <= rawRowInk[c1 - colY0]) c1 + 1 else c1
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

    /**
     * Separates multiple text lines that got glued into a single [RowBand] by heavy tashkeel,
     * interlinear superscript words/footnote markers ("كلمة علوية"), or tight line spacing:
     * - Detects local baseline peaks using each peak's own 55%-FWHM core thickness (so short
     *   paragraph-ending lines next to full-width lines are never lost below a global threshold).
     * - Applies Peak-Strength Non-Maximum Suppression (strongest baselines first) so weak intermediate
     *   superscripts/shoulders never swallow adjacent valleys or shift neighbor baseline centers.
     * - Uses per-strip valley checks when localized superscripts or tall ligatures bridge multi-word lines.
     */
    private fun splitBridgedBand(
        binary: ByteArray,
        w: Int,
        pageH: Int,
        band: RowBand,
        colX0: Int,
        colY0: Int,
        colW: Int,
        rawRowInk: IntArray,
        smooth1: IntArray,
        smooth2: IntArray,
        stripInk: Array<IntArray>,
        skewShift: Int,
        rhythm: ColumnRhythm,
        minRowInk: Int,
    ): List<RowBand> {
        val minSplitBandH = max(16, (rhythm.refFwhm * 1.85f).roundToInt())
        if (band.h < minSplitBandH) return listOf(band)

        val localStart = band.y0 - colY0
        val localEnd = band.y1 - colY0
        val minBaseInk = max(minRowInk + 4, min(14, max(4, colW / 48)))
        var bandMax = 0
        for (i in localStart..localEnd) {
            if (smooth2[i] > bandMax) bandMax = smooth2[i]
        }
        if (bandMax < minBaseInk) return listOf(band)

        val numStrips = stripInk.size
        val minStripConc = if (numStrips <= 1) minBaseInk else max(3, minRowInk + 2)
        val maxBaseH = max(14, (pageH * 0.085f).toInt())
        val candidates = mutableListOf<CandidatePeak>()

        var idx = localStart
        while (idx <= localEnd) {
            val p0 = idx
            val v = smooth2[idx]
            while (idx + 1 <= localEnd && smooth2[idx + 1] == v) idx++
            val p1 = idx
            idx++
            if (v < minBaseInk) continue
            val leftLower = p0 == localStart || smooth2[p0 - 1] < v
            val rightLower = p1 == localEnd || smooth2[p1 + 1] < v
            if (!leftLower || !rightLower) continue

            val cy = (p0 + p1) / 2
            var maxSingleStrip = 0
            for (s in 0 until numStrips) {
                val sv = stripInk[s][cy]
                if (sv > maxSingleStrip) maxSingleStrip = sv
            }
            if (maxSingleStrip < minStripConc) continue

            var pk = 0
            for (k in p0..p1) if (smooth1[k] > pk) pk = smooth1[k]

            val halfThresh = max(minRowInk + 1, (pk * 0.55f).roundToInt())
            var f0 = p0
            while (f0 > localStart && smooth1[f0 - 1] >= halfThresh && smooth2[f0 - 1] <= smooth2[f0] + 1) f0--
            var f1 = p1
            while (f1 < localEnd && smooth1[f1 + 1] >= halfThresh && smooth2[f1 + 1] <= smooth2[f1] + 1) f1++
            val fw = f1 - f0 + 1
            if (fw > maxBaseH) continue

            val bodyThresh = max(minRowInk + 1, (pk * 0.44f).roundToInt())
            var b0 = f0
            while (b0 > localStart && smooth1[b0 - 1] >= bodyThresh && smooth2[b0 - 1] <= smooth2[b0] + 2) b0--
            var b1 = f1
            while (b1 < localEnd && smooth1[b1 + 1] >= bodyThresh && smooth2[b1 + 1] <= smooth2[b1] + 2) b1++

            val metrics = measureBandMetrics(
                binary = binary,
                w = w,
                h = pageH,
                colX0 = colX0,
                colW = colW,
                y0 = colY0 + f0,
                y1 = colY0 + f1,
                colY0 = colY0,
                rawRowInk = rawRowInk,
                stripInk = stripInk,
                skewShift = skewShift,
            )
            candidates.add(
                CandidatePeak(
                    cy = cy,
                    peak = pk,
                    f0 = f0,
                    f1 = f1,
                    b0 = b0,
                    b1 = b1,
                    maxStripPeak = metrics.maxStripPeak,
                    meanRunLen = metrics.meanRunLen,
                ),
            )
        }
        if (candidates.size < 2) return listOf(band)

        fun hasRealValley(upper: CandidatePeak, lower: CandidatePeak): Boolean {
            val dist = lower.cy - upper.cy
            val pairCore = min(max(upper.fwhm, lower.fwhm), max(4, (rhythm.refFwhm * 1.35f).roundToInt()))
            var minStep = max(max(11, pageH / 108), (pairCore * 1.50f).roundToInt())
            val weakerPk = min(upper.peak, lower.peak)
            val strongerPk = max(upper.peak, lower.peak)
            val refNormalPk = if (rhythm.refPeak > 0) min(strongerPk, rhythm.refPeak) else strongerPk
            if (weakerPk < (refNormalPk * 0.44f).roundToInt()) {
                val localRefPitch = if (rhythm.refPitch > 0) {
                    rhythm.refPitch
                } else {
                    (max(upper.fwhm, lower.fwhm) * 3.2f).roundToInt()
                }
                minStep = max(minStep, (localRefPitch * 0.60f).roundToInt())
            }
            if (dist < minStep) return false

            var v0 = min(upper.f1 + 1, upper.cy + 1)
            var v1 = max(lower.f0 - 1, lower.cy - 1)
            if (v0 > v1) {
                v0 = upper.cy + 1
                v1 = lower.cy - 1
            }
            if (v0 > v1) return false

            val maxHollowGap = max(max(80, pageH / 8), (pairCore * 9.0f).roundToInt())
            if (v1 - v0 + 1 > maxHollowGap) return false

            var minVal = Int.MAX_VALUE
            for (vy in v0..v1) {
                val sv = smooth1[vy]
                if (sv < minVal) minVal = sv
            }
            val ratioLimit = when {
                weakerPk < (refNormalPk * 0.16f).roundToInt() -> 0.45f
                dist >= max(20, (pairCore * 2.0f).roundToInt()) -> 0.62f
                else -> 0.54f
            }
            if (minVal <= (weakerPk * ratioLimit).roundToInt()) return true

            // Localized bridge fallback: when a superscript word or tall ligature bridges 1–2 strips
            // between two genuinely multi-strip lines, shared active strips still drop to white space.
            if (numStrips >= 4 &&
                weakerPk >= (refNormalPk * 0.25f).roundToInt() &&
                minVal <= (weakerPk * 0.76f).roundToInt()
            ) {
                val stripThr = max(3, colW / (numStrips * 12))
                val sharedStrips = BooleanArray(numStrips)
                val stripRefPk = IntArray(numStrips)
                var sharedCount = 0
                for (s in 0 until numStrips) {
                    var uMax = 0
                    for (y in upper.f0..upper.f1) if (stripInk[s][y] > uMax) uMax = stripInk[s][y]
                    var lMax = 0
                    for (y in lower.f0..lower.f1) if (stripInk[s][y] > lMax) lMax = stripInk[s][y]
                    val mn = min(uMax, lMax)
                    if (mn >= stripThr) {
                        sharedStrips[s] = true
                        stripRefPk[s] = mn
                        sharedCount++
                    }
                }
                if (sharedCount >= 3) {
                    var bestEmpty = 0
                    for (vy in v0..v1) {
                        var empty = 0
                        for (s in 0 until numStrips) {
                            if (sharedStrips[s] && stripInk[s][vy] <= max(1, (stripRefPk[s] * 0.14f).toInt())) {
                                empty++
                            }
                        }
                        if (empty > bestEmpty) bestEmpty = empty
                    }
                    if (bestEmpty * 100 >= sharedCount * 60) return true
                }
            }
            return false
        }

        val sortedCands = candidates.sortedWith(
            compareByDescending<CandidatePeak> { it.peak }.thenByDescending { it.fwhm },
        )
        val accepted = mutableListOf<CandidatePeak>()
        for (cand in sortedCands) {
            if (accepted.isEmpty()) {
                accepted.add(cand)
                continue
            }
            var prevA: CandidatePeak? = null
            var nextA: CandidatePeak? = null
            for (a in accepted) {
                if (a.cy <= cand.cy && (prevA == null || a.cy > prevA.cy)) prevA = a
                if (a.cy >= cand.cy && (nextA == null || a.cy < nextA.cy)) nextA = a
            }
            if (prevA != null && prevA.cy == cand.cy) continue

            // Sandwich rule: two adjacent baselines separated by ~1 line pitch never contain a real
            // third line between them; weaker peaks inside that single gap are superscripts/tashkeel.
            if (prevA != null && nextA != null) {
                val neighborMinPk = min(prevA.peak, nextA.peak)
                if (cand.peak < (neighborMinPk * 0.58f).roundToInt()) {
                    val effPitch = if (rhythm.refPitch > 0) {
                        rhythm.refPitch
                    } else {
                        (max(prevA.fwhm, nextA.fwhm) * 3.1f).roundToInt()
                    }
                    if (nextA.cy - prevA.cy < (effPitch * 1.48f).roundToInt()) {
                        continue
                    }
                }
            }

            // Guard topmost/bottommost lines and dense full-width tashkeel bands from being locked
            // as independent text lines when they hug a stronger baseline with fragmented marks.
            val effPitch = if (rhythm.refPitch > 0) {
                rhythm.refPitch
            } else {
                (max(rhythm.refFwhm, cand.fwhm) * 3.2f).roundToInt()
            }
            val refStripPk = if (rhythm.refStripPeak > 0) {
                rhythm.refStripPeak
            } else {
                max(prevA?.maxStripPeak ?: 0, nextA?.maxStripPeak ?: 0)
            }
            val refRun = if (rhythm.refRunLen > 0f) {
                rhythm.refRunLen
            } else {
                max(prevA?.meanRunLen ?: 0f, nextA?.meanRunLen ?: 0f)
            }
            val nearPrev = prevA != null && cand.cy - prevA.cy < (effPitch * 0.62f).roundToInt()
            val nearNext = nextA != null && nextA.cy - cand.cy < (effPitch * 0.62f).roundToInt()
            if ((nearPrev || nearNext) &&
                isDiacriticSignature(
                    maxStripPeak = cand.maxStripPeak,
                    meanRunLen = cand.meanRunLen,
                    refStripPeak = refStripPk,
                    refRunLen = refRun,
                )
            ) {
                continue
            }

            if (prevA != null && !hasRealValley(prevA, cand)) continue
            if (nextA != null && !hasRealValley(cand, nextA)) continue
            accepted.add(cand)
        }
        if (accepted.size < 2) return listOf(band)

        accepted.sortBy { it.cy }
        val cuts = IntArray(accepted.size - 1)
        for (k in 1 until accepted.size) {
            val prevA = accepted[k - 1]
            val curA = accepted[k]
            var v0 = prevA.f1 + 1
            var v1 = curA.f0 - 1
            if (v0 > v1) {
                v0 = prevA.cy + 1
                v1 = curA.cy - 1
            }
            val midY = (v0 + v1) * 0.5f
            val halfSpan = max(1f, (v1 - v0) * 0.5f)
            val refPk = min(prevA.peak, curA.peak).toFloat()
            var bestLocalY = (v0 + v1) / 2
            var bestScore = Float.MAX_VALUE
            for (vy in v0..v1) {
                val normD = (vy - midY) / halfSpan
                val score = smooth1[vy].toFloat() + 0.04f * refPk * (normD * normD)
                if (score < bestScore) {
                    bestScore = score
                    bestLocalY = vy
                }
            }
            cuts[k - 1] = colY0 + bestLocalY
        }

        val result = mutableListOf<RowBand>()
        var yStart = band.y0
        for (i in accepted.indices) {
            val yEnd = if (i < cuts.size) cuts[i] else band.y1
            var ty0 = yStart
            var ty1 = yEnd
            while (ty0 < ty1 && rawRowInk[ty0 - colY0] == 0) ty0++
            while (ty1 > ty0 && rawRowInk[ty1 - colY0] == 0) ty1--
            if (ty1 >= ty0) {
                val acc = accepted[i]
                result.add(
                    RowBand(
                        y0 = ty0,
                        y1 = ty1,
                        coreY0 = (colY0 + acc.b0).coerceIn(ty0, ty1),
                        coreY1 = (colY0 + acc.b1).coerceIn(ty0, ty1),
                        locked = true,
                    ),
                )
            }
            yStart = yEnd + 1
        }
        return if (result.size >= 2) result else listOf(band)
    }

    /**
     * Merges thin or low-density Arabic dot/tashkeel/superscript bands into their nearest core text
     * line without ever gluing two full-height adjacent text lines separated by a narrow 1px gap.
     */
    private fun mergeDotsAndDiacritics(
        binary: ByteArray,
        w: Int,
        pageH: Int,
        colX0: Int,
        colW: Int,
        colY0: Int,
        rawBands: List<RowBand>,
        rawRowInk: IntArray,
        stripInk: Array<IntArray>,
        skewShift: Int,
        rhythm: ColumnRhythm,
    ): List<RowBand> {
        if (rawBands.size == 1) return rawBands

        val bandPeaks = IntArray(rawBands.size)
        val bandMetrics = Array(rawBands.size) { i ->
            val band = rawBands[i]
            var peak = 0
            for (y in band.y0..band.y1) {
                val v = rawRowInk[y - colY0]
                if (v > peak) peak = v
            }
            bandPeaks[i] = peak
            measureBandMetrics(
                binary = binary,
                w = w,
                h = pageH,
                colX0 = colX0,
                colW = colW,
                y0 = band.y0,
                y1 = band.y1,
                colY0 = colY0,
                rawRowInk = rawRowInk,
                stripInk = stripInk,
                skewShift = skewShift,
            )
        }

        val minCoreFloor = max(6, pageH / 180)
        val maxTextLineH = max(minCoreFloor + 1, (pageH * 0.09f).toInt())
        val eligible = rawBands.indices.filter { rawBands[it].h in minCoreFloor..maxTextLineH }

        // Anchor height/peak/run-length references on the 80th percentile so fully vowelized pages
        // (where upper + lower tashkeel outnumber baselines 2:1) never collapse medianCoreH.
        val upperH: Int
        val upperPeak: Int
        val upperStripPeak: Int
        val upperRunLen: Float
        if (eligible.isNotEmpty()) {
            val p80 = ((eligible.size * 4) / 5).coerceIn(0, eligible.lastIndex)
            upperH = eligible.map { rawBands[it].h }.sorted()[p80]
            upperPeak = eligible.map { bandPeaks[it] }.sorted()[p80]
            upperStripPeak = eligible.map { bandMetrics[it].maxStripPeak }.sorted()[p80]
            upperRunLen = eligible.map { bandMetrics[it].meanRunLen }.sorted()[p80]
        } else {
            upperH = min(maxTextLineH, max(rhythm.refFwhm * 2, rawBands.map { it.h }.sorted()[rawBands.size / 2]))
            upperPeak = rhythm.refPeak
            upperStripPeak = rhythm.refStripPeak
            upperRunLen = rhythm.refRunLen
        }

        val baselineIndices = eligible.filter { i ->
            val b = rawBands[i]
            val m = bandMetrics[i]
            b.h > max(5, (upperH * 0.42f).roundToInt()) &&
                (upperPeak == 0 || bandPeaks[i] >= (upperPeak * 0.25f).roundToInt()) &&
                !isDiacriticSignature(
                    maxStripPeak = m.maxStripPeak,
                    meanRunLen = m.meanRunLen,
                    refStripPeak = upperStripPeak,
                    refRunLen = upperRunLen,
                )
        }
        val refCoreH = if (baselineIndices.isNotEmpty()) {
            baselineIndices.map { rawBands[it].h }.sorted()[baselineIndices.size / 2]
        } else {
            upperH
        }
        val refCorePeak = if (baselineIndices.isNotEmpty()) {
            val sortedP = baselineIndices.map { bandPeaks[it] }.sorted()
            sortedP[(sortedP.size * 2) / 3]
        } else {
            upperPeak
        }
        val refStripPeak = if (baselineIndices.isNotEmpty()) {
            baselineIndices.map { bandMetrics[it].maxStripPeak }.sorted()[baselineIndices.size / 2]
        } else {
            upperStripPeak
        }
        val refRunLen = if (baselineIndices.isNotEmpty()) {
            baselineIndices.map { bandMetrics[it].meanRunLen }.sorted()[baselineIndices.size / 2]
        } else {
            upperRunLen
        }

        val sliverMaxH = max(5, (refCoreH * 0.42f).roundToInt())
        val diacriticMaxPeak = (refCorePeak * 0.25f).roundToInt()
        val mergeGap = min(max(16, pageH / 28), max(8, (refCoreH * 0.78f).roundToInt()))

        // A band is treated as diacritics/dots if it is thin, sparse, or exhibits fragmented
        // full-width tashkeel metrics relative to the column's baseline cluster.
        val isCore = BooleanArray(rawBands.size) { i ->
            val b = rawBands[i]
            val m = bandMetrics[i]
            b.locked || (
                b.h > sliverMaxH &&
                    (refCorePeak == 0 || bandPeaks[i] >= diacriticMaxPeak) &&
                    !isDiacriticSignature(
                        maxStripPeak = m.maxStripPeak,
                        meanRunLen = m.meanRunLen,
                        refStripPeak = refStripPeak,
                        refRunLen = refRunLen,
                    )
                )
        }
        if (isCore.none { it }) return rawBands

        val coreOrig = mutableListOf<RowBand>()
        val coreMerged = mutableListOf<RowBand>()
        val maxBrokenSingleLineH = (refCoreH * 1.12f).roundToInt()
        rawBands.forEachIndexed { idx, band ->
            if (!isCore[idx]) return@forEachIndexed
            val last = coreMerged.lastOrNull()
            // Only heal a 1px horizontal scan dropout when BOTH fragments together still fit inside
            // a single normal line height — never glue two separate text lines separated by 1px!
            if (last != null &&
                !last.locked &&
                !band.locked &&
                band.y0 - last.y1 - 1 <= 1 &&
                band.y1 - last.y0 + 1 <= maxBrokenSingleLineH
            ) {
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
        // so lower tashkeel from line N never steals upper tashkeel/superscripts from line N+1.
        // Only split an intermediate sparse band when it bridges both core lines nearly equally.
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

            if (prevCore >= 0 &&
                nextCore >= 0 &&
                prevDist <= mergeGap &&
                nextDist <= mergeGap &&
                band.h >= 2 &&
                abs(prevDist - nextDist) <= 2
            ) {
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
        skewShift: Int = 0,
    ): List<Pair<Int, Int>> {
        val lineH = y1 - y0 + 1
        val coreH = (coreY1 - coreY0 + 1).coerceAtLeast(1)
        val lineW = x1 - x0 + 1
        val fullColInk = IntArray(lineW)
        val coreColInk = IntArray(lineW)
        if (skewShift == 0) {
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
        } else {
            for (x in x0..x1) {
                val lx = x - x0
                val dy = skewDyAtX(x, x0, lineW, skewShift)
                for (y in y0..y1) {
                    val imgY = y + dy
                    if (imgY in 0 until h && binary[imgY * w + x].toInt() != 0) {
                        fullColInk[lx]++
                        if (y in coreY0..coreY1) coreColInk[lx]++
                    }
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

        // Bridge intra-word Arabic gaps (non-connecting letters like ا/د/ر/و) while splitting word spaces,
        // scaling strictly off baseline coreH so absorbed tashkeel never glues the whole line into one word.
        val wordGapThreshold = (coreH * 0.25f).roundToInt().coerceAtLeast(3)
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
