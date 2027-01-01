package com.mnaggarse.asfara.core.readerengine.ocr

import com.mnaggarse.asfara.core.model.DetectedWordBox
import com.mnaggarse.asfara.core.model.NormalizedRect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Joins OCR-recognized lines into natural paragraphs using both page-level line geometry (from
 * [DetectedWordBox]es cached per page) and punctuation/marker cues:
 * - Wrapped lines inside the same paragraph join with a single space `" "`.
 * - Real paragraph breaks (short previous line, indented next line, extra vertical leading,
 *   list/numbering markers, column/band change, or hard-stop punctuation near the end of a line)
 *   preserve `"\n"`.
 */
object OcrParagraphJoiner {

    private data class FullLineMeta(
        val bandIndex: Int,
        val columnLeft: Float,
        val lineIndex: Int,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    ) {
        val height: Float get() = (bottom - top).coerceAtLeast(1e-4f)
        val cy: Float get() = (top + bottom) * 0.5f
    }

    private data class ColumnStats(
        val bandIndex: Int,
        val columnLeft: Float,
        val lineCount: Int,
        val minLeft: Float,
        val maxRight: Float,
        val startEdgeRtl: Float,
        val endEdgeRtl: Float,
        val startEdgeLtr: Float,
        val endEdgeLtr: Float,
        val medianPitch: Float,
        val medianHeight: Float,
    ) {
        val width: Float get() = (maxRight - minLeft).coerceAtLeast(1e-4f)
    }

    private val TRAILING_CLOSERS = setOf('"', '\'', '”', '’', '»', '›', ')', ']', '}', '﴿', '﴾', ' ')
    private val HARD_STOP_CHARS = setOf('.', '؟', '?', '!', '…')
    private val BULLET_START_CHARS = setOf('•', '●', '▪', '◦', '·', '–', '—', '-', '*')
    private val LIST_MARKER_REGEX = Regex(
        """^(?:\(?[0-9\u0660-\u0669]{1,3}[\)\].:\-]|[(\[][0-9\u0660-\u0669]{1,3}[)\]])\s+""",
    )

    fun joinLines(
        lines: List<String>,
        quadRects: List<NormalizedRect>,
        allPageBoxes: List<DetectedWordBox>,
        defaultRtl: Boolean = true,
    ): String {
        val entries = lines.indices
            .mapNotNull { i ->
                val cleaned = lines[i].trim()
                if (cleaned.isEmpty()) null else cleaned to quadRects.getOrNull(i)
            }
        if (entries.isEmpty()) return ""
        if (entries.size == 1) return entries[0].first

        val (fullLines, columnStatsByKey) = buildPageGeometry(allPageBoxes)
        val sb = StringBuilder(entries[0].first)
        for (i in 1 until entries.size) {
            val (prevText, prevRect) = entries[i - 1]
            val (nextText, nextRect) = entries[i]
            val prevMeta = prevRect?.let { matchFullLine(it, fullLines) }
            val nextMeta = nextRect?.let { matchFullLine(it, fullLines) }
            val colStats = prevMeta?.let { columnStatsByKey[columnKey(it.bandIndex, it.columnLeft)] }
            val isRtl = detectLineRtl(prevText, nextText, defaultRtl)

            val shouldBreak = shouldInsertNewline(
                prevText = prevText,
                nextText = nextText,
                prevMeta = prevMeta,
                nextMeta = nextMeta,
                col = colStats,
                isRtl = isRtl,
            )
            when {
                shouldBreak -> sb.append('\n').append(nextText)
                isHyphenatedLtrContinuation(prevText, nextText, isRtl) -> {
                    sb.deleteCharAt(sb.length - 1)
                    sb.append(nextText)
                }
                else -> sb.append(' ').append(nextText)
            }
        }
        return sb.toString()
    }

    private fun shouldInsertNewline(
        prevText: String,
        nextText: String,
        prevMeta: FullLineMeta?,
        nextMeta: FullLineMeta?,
        col: ColumnStats?,
        isRtl: Boolean,
    ): Boolean {
        if (startsWithParagraphMarker(nextText)) return true

        // Different horizontal band or vertical column always starts a new line.
        if (prevMeta != null && nextMeta != null) {
            if (prevMeta.bandIndex != nextMeta.bandIndex || abs(prevMeta.columnLeft - nextMeta.columnLeft) > 0.01f) {
                return true
            }
        }

        if (prevMeta != null && nextMeta != null && col != null && col.lineCount >= 3) {
            // Distinct heading/title height jump.
            if (prevMeta.height >= col.medianHeight * 1.35f || nextMeta.height >= col.medianHeight * 1.35f) {
                return true
            }

            // Extra vertical spacing (inter-paragraph leading).
            if (col.medianPitch > 0f && (nextMeta.cy - prevMeta.cy) >= col.medianPitch * 1.25f) {
                return true
            }

            val startEdge = if (isRtl) col.startEdgeRtl else col.startEdgeLtr
            val endEdge = if (isRtl) col.endEdgeRtl else col.endEdgeLtr

            // First-line paragraph indent on the next line.
            val nextIndent = if (isRtl) startEdge - nextMeta.right else nextMeta.left - startEdge
            val indentThresh = max(col.medianHeight * 0.45f, col.width * 0.025f)
            if (nextIndent >= indentThresh) return true

            // Previous line width fill compared to the column span.
            val prevFill = if (isRtl) {
                (startEdge - prevMeta.left) / col.width
            } else {
                (prevMeta.right - startEdge) / col.width
            }
            val prevGapToEnd = if (isRtl) {
                prevMeta.left - endEdge
            } else {
                endEdge - prevMeta.right
            }
            val shortMargin = max(col.medianHeight * 1.2f, col.width * 0.08f)
            if (prevFill < 0.84f && prevGapToEnd > shortMargin) return true

            // Slightly shorter line ending with hard-stop punctuation is very likely a paragraph end.
            if (prevFill < 0.93f && endsWithHardStop(prevText)) return true

            return false
        }

        // Fallback when page geometry is missing or column has too few lines for statistics.
        return endsWithHardStop(prevText)
    }

    private fun buildPageGeometry(
        boxes: List<DetectedWordBox>,
    ): Pair<List<FullLineMeta>, Map<Pair<Int, Int>, ColumnStats>> {
        if (boxes.isEmpty()) return emptyList<FullLineMeta>() to emptyMap()
        val grouped = LinkedHashMap<Triple<Int, Int, Int>, MutableList<DetectedWordBox>>()
        for (box in boxes) {
            val colBucket = (box.columnLeft * 1000f).toInt()
            grouped.getOrPut(Triple(box.bandIndex, colBucket, box.lineIndex)) { mutableListOf() }.add(box)
        }
        val lines = grouped.values.map { grp ->
            val first = grp.first()
            FullLineMeta(
                bandIndex = first.bandIndex,
                columnLeft = first.columnLeft,
                lineIndex = first.lineIndex,
                left = grp.minOf { it.rect.left },
                top = grp.minOf { it.rect.top },
                right = grp.maxOf { it.rect.right },
                bottom = grp.maxOf { it.rect.bottom },
            )
        }
        val statsMap = HashMap<Pair<Int, Int>, ColumnStats>()
        val byColumn = lines.groupBy { columnKey(it.bandIndex, it.columnLeft) }
        for ((key, colLines) in byColumn) {
            val sorted = colLines.sortedBy { it.cy }
            val lefts = sorted.map { it.left }.sorted()
            val rights = sorted.map { it.right }.sorted()
            val heights = sorted.map { it.height }.sorted()
            // Use outer quartile (80th percentile for right edge, 20th for left edge) so a few
            // short paragraph-end lines or indents do not shrink the estimated column margins.
            val p20Idx = (sorted.size / 5).coerceIn(0, sorted.lastIndex)
            val p80Idx = ((sorted.size * 4) / 5).coerceIn(0, sorted.lastIndex)
            val startEdgeRtl = rights[p80Idx]
            val endEdgeRtl = lefts[p20Idx]
            val startEdgeLtr = lefts[p20Idx]
            val endEdgeLtr = rights[p80Idx]
            val steps = ArrayList<Float>()
            for (k in 1 until sorted.size) {
                val dy = sorted[k].cy - sorted[k - 1].cy
                if (dy > heights[heights.size / 2] * 0.6f) steps.add(dy)
            }
            steps.sort()
            val medianPitch = if (steps.isNotEmpty()) steps[steps.size / 2] else 0f
            statsMap[key] = ColumnStats(
                bandIndex = sorted.first().bandIndex,
                columnLeft = sorted.first().columnLeft,
                lineCount = sorted.size,
                minLeft = endEdgeRtl,
                maxRight = startEdgeRtl,
                startEdgeRtl = startEdgeRtl,
                endEdgeRtl = endEdgeRtl,
                startEdgeLtr = startEdgeLtr,
                endEdgeLtr = endEdgeLtr,
                medianPitch = medianPitch,
                medianHeight = heights[heights.size / 2],
            )
        }
        return lines to statsMap
    }

    private fun columnKey(bandIndex: Int, columnLeft: Float): Pair<Int, Int> =
        bandIndex to (columnLeft * 1000f).toInt()

    private fun matchFullLine(rect: NormalizedRect, fullLines: List<FullLineMeta>): FullLineMeta? {
        if (fullLines.isEmpty()) return null
        val rCy = (rect.top + rect.bottom) * 0.5f
        var best: FullLineMeta? = null
        var bestScore = Float.MIN_VALUE
        for (line in fullLines) {
            val yOverlap = min(rect.bottom, line.bottom) - max(rect.top, line.top)
            val xOverlap = min(rect.right, line.right) - max(rect.left, line.left)
            if (yOverlap <= 0f || xOverlap <= 0f) continue
            val minH = min(rect.height, line.height).coerceAtLeast(1e-4f)
            val vScore = yOverlap / minH
            val distPenalty = abs(line.cy - rCy) * 2f
            val score = vScore + (xOverlap * 0.2f) - distPenalty
            if (score > bestScore) {
                bestScore = score
                best = line
            }
        }
        return best
    }

    private fun endsWithHardStop(text: String): Boolean {
        var i = text.lastIndex
        while (i >= 0 && text[i] in TRAILING_CLOSERS) i--
        return i >= 0 && text[i] in HARD_STOP_CHARS
    }

    private fun startsWithParagraphMarker(text: String): Boolean {
        val trimmed = text.trimStart()
        if (trimmed.isEmpty()) return false
        if (trimmed[0] in BULLET_START_CHARS && (trimmed.length == 1 || trimmed[1].isWhitespace())) return true
        return LIST_MARKER_REGEX.containsMatchIn(trimmed)
    }

    private fun detectLineRtl(prevText: String, nextText: String, defaultRtl: Boolean): Boolean {
        for (s in arrayOf(prevText, nextText)) {
            for (ch in s) {
                if (ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' ||
                    ch in '\u08A0'..'\u08FF' || ch in '\uFB50'..'\uFDFF' ||
                    ch in '\uFE70'..'\uFEFC' || ch in '\u0590'..'\u05FF'
                ) return true
                if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '\u00C0'..'\u024F') return false
            }
        }
        return defaultRtl
    }

    private fun isHyphenatedLtrContinuation(prevText: String, nextText: String, isRtl: Boolean): Boolean =
        !isRtl &&
            prevText.length >= 2 &&
            prevText.endsWith('-') &&
            prevText[prevText.lastIndex - 1].isLetter() &&
            nextText.firstOrNull()?.isLetter() == true
}
