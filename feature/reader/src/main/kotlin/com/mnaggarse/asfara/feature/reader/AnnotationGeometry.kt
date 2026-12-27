package com.mnaggarse.asfara.feature.reader

import com.mnaggarse.asfara.core.model.AnnotationType
import com.mnaggarse.asfara.core.model.NormalizedPoint
import com.mnaggarse.asfara.core.model.NormalizedRect
import com.mnaggarse.asfara.core.model.PdfAnnotation
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class ResizeHandle {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    LINE_START,
    LINE_END,
}

object AnnotationGeometry {

    fun distancePointToSegment(
        px: Float,
        py: Float,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float,
    ): Float {
        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-8f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
        val cx = ax + t * dx
        val cy = ay + t * dy
        return hypot(px - cx, py - cy)
    }

    private fun segmentsIntersect(
        ax: Float, ay: Float, bx: Float, by: Float,
        cx: Float, cy: Float, dx: Float, dy: Float,
    ): Boolean {
        fun orient(px: Float, py: Float, qx: Float, qy: Float, rx: Float, ry: Float): Float =
            (qy - py) * (rx - qx) - (qx - px) * (ry - qy)

        fun onSegment(px: Float, py: Float, qx: Float, qy: Float, rx: Float, ry: Float): Boolean =
            qx <= max(px, rx) + 1e-6f && qx >= min(px, rx) - 1e-6f &&
                qy <= max(py, ry) + 1e-6f && qy >= min(py, ry) - 1e-6f

        val o1 = orient(ax, ay, bx, by, cx, cy)
        val o2 = orient(ax, ay, bx, by, dx, dy)
        val o3 = orient(cx, cy, dx, dy, ax, ay)
        val o4 = orient(cx, cy, dx, dy, bx, by)

        if ((o1 > 0f && o2 < 0f || o1 < 0f && o2 > 0f) &&
            (o3 > 0f && o4 < 0f || o3 < 0f && o4 > 0f)
        ) return true

        if (abs(o1) < 1e-6f && onSegment(ax, ay, cx, cy, bx, by)) return true
        if (abs(o2) < 1e-6f && onSegment(ax, ay, dx, dy, bx, by)) return true
        if (abs(o3) < 1e-6f && onSegment(cx, cy, ax, ay, dx, dy)) return true
        if (abs(o4) < 1e-6f && onSegment(cx, cy, bx, by, dx, dy)) return true
        return false
    }

    private fun distanceSegmentToSegment(
        ax: Float, ay: Float, bx: Float, by: Float,
        cx: Float, cy: Float, dx: Float, dy: Float,
    ): Float {
        if (segmentsIntersect(ax, ay, bx, by, cx, cy, dx, dy)) return 0f
        return min(
            min(
                distancePointToSegment(ax, ay, cx, cy, dx, dy),
                distancePointToSegment(bx, by, cx, cy, dx, dy),
            ),
            min(
                distancePointToSegment(cx, cy, ax, ay, bx, by),
                distancePointToSegment(dx, dy, ax, ay, bx, by),
            ),
        )
    }

    fun pointHitsAnnotation(
        annot: PdfAnnotation,
        x: Float,
        y: Float,
        slop: Float = 0.022f,
    ): Boolean {
        if (annot.isReply) return false
        return when (annot.type) {
            AnnotationType.LINE, AnnotationType.ARROW -> {
                val ls = annot.lineStart ?: NormalizedPoint(annot.rect.left, annot.rect.top)
                val le = annot.lineEnd ?: NormalizedPoint(annot.rect.right, annot.rect.bottom)
                distancePointToSegment(x, y, ls.x, ls.y, le.x, le.y) <= max(slop, 0.028f)
            }
            AnnotationType.INK, AnnotationType.INK_HIGHLIGHT -> {
                if (annot.inkStrokes.isEmpty()) return annot.rect.contains(x, y, slop)
                val hitTol = max(slop, (annot.borderWidth / 595f) * 0.7f + 0.015f)
                annot.inkStrokes.any { stroke ->
                    if (stroke.size == 1) {
                        hypot(x - stroke[0].x, y - stroke[0].y) <= hitTol
                    } else {
                        stroke.zipWithNext().any { (a, b) ->
                            distancePointToSegment(x, y, a.x, a.y, b.x, b.y) <= hitTol
                        }
                    }
                }
            }
            AnnotationType.HIGHLIGHT, AnnotationType.UNDERLINE,
            AnnotationType.STRIKEOUT, AnnotationType.SQUIGGLY -> {
                if (annot.quadRects.isNotEmpty()) {
                    annot.quadRects.any { it.contains(x, y, slop * 0.7f) }
                } else {
                    annot.rect.contains(x, y, slop)
                }
            }
            AnnotationType.SQUARE, AnnotationType.CIRCLE,
            AnnotationType.FREE_TEXT, AnnotationType.STICKY_NOTE -> {
                annot.rect.contains(x, y, slop)
            }
        }
    }

    /**
     * Resamples an eraser polyline in normalized coordinates so fast swipes never skip small
     * annotations or thin borders.
     */
    private fun resampleErasePath(
        erasePath: List<NormalizedPoint>,
        rx: Float,
        ry: Float,
    ): List<NormalizedPoint> {
        if (erasePath.size <= 1) return erasePath
        val out = mutableListOf<NormalizedPoint>()
        out.add(erasePath[0])
        for (i in 0 until erasePath.size - 1) {
            val a = erasePath[i]
            val b = erasePath[i + 1]
            val scaledDist = hypot((b.x - a.x) / rx, (b.y - a.y) / ry)
            val steps = ceil(scaledDist / 0.35f).toInt().coerceIn(1, 128)
            for (s in 1..steps) {
                val t = s.toFloat() / steps.toFloat()
                out.add(NormalizedPoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
            }
        }
        return out
    }

    /**
     * Tests whether the continuous swept eraser capsule intersects an annotation of any type.
     */
    fun erasePathHitsAnnotation(
        annot: PdfAnnotation,
        erasePath: List<NormalizedPoint>,
        radiusX: Float,
        radiusY: Float,
    ): Boolean {
        if (annot.isReply || erasePath.isEmpty()) return false
        val rx = radiusX.coerceAtLeast(0.005f)
        val ry = radiusY.coerceAtLeast(0.005f)

        return when (annot.type) {
            AnnotationType.LINE, AnnotationType.ARROW -> {
                val ls = annot.lineStart ?: NormalizedPoint(annot.rect.left, annot.rect.top)
                val le = annot.lineEnd ?: NormalizedPoint(annot.rect.right, annot.rect.bottom)
                segmentMinDistToErasePath(ls, le, erasePath, rx, ry) <= 1f
            }
            AnnotationType.INK, AnnotationType.INK_HIGHLIGHT -> {
                if (annot.inkStrokes.isEmpty()) {
                    val slop = max(rx, ry)
                    return resampleErasePath(erasePath, rx, ry).any { annot.rect.contains(it.x, it.y, slop) }
                }
                annot.inkStrokes.any { stroke ->
                    if (stroke.size == 1) {
                        isPointErased(stroke[0], erasePath, rx, ry)
                    } else {
                        stroke.zipWithNext().any { (a, b) ->
                            segmentMinDistToErasePath(a, b, erasePath, rx, ry) <= 1f
                        }
                    }
                }
            }
            AnnotationType.HIGHLIGHT, AnnotationType.UNDERLINE,
            AnnotationType.STRIKEOUT, AnnotationType.SQUIGGLY -> {
                val quads = if (annot.quadRects.isNotEmpty()) annot.quadRects else listOf(annot.rect)
                val samples = resampleErasePath(erasePath, rx, ry)
                quads.any { q ->
                    samples.any { s ->
                        s.x >= q.left - rx && s.x <= q.right + rx &&
                            s.y >= q.top - ry && s.y <= q.bottom + ry
                    }
                }
            }
            AnnotationType.SQUARE, AnnotationType.CIRCLE,
            AnnotationType.FREE_TEXT, AnnotationType.STICKY_NOTE -> {
                val r = annot.rect
                resampleErasePath(erasePath, rx, ry).any { s ->
                    s.x >= r.left - rx && s.x <= r.right + rx &&
                        s.y >= r.top - ry && s.y <= r.bottom + ry
                }
            }
        }
    }

    private fun isPointErased(
        pt: NormalizedPoint,
        erasePath: List<NormalizedPoint>,
        rx: Float,
        ry: Float,
    ): Boolean {
        val sx = pt.x / rx
        val sy = pt.y / ry
        if (erasePath.size == 1) {
            val e = erasePath[0]
            return hypot(sx - e.x / rx, sy - e.y / ry) <= 1f
        }
        return erasePath.zipWithNext().any { (a, b) ->
            distancePointToSegment(sx, sy, a.x / rx, a.y / ry, b.x / rx, b.y / ry) <= 1f
        }
    }

    private fun segmentMinDistToErasePath(
        a: NormalizedPoint,
        b: NormalizedPoint,
        erasePath: List<NormalizedPoint>,
        rx: Float,
        ry: Float,
    ): Float {
        val ax = a.x / rx
        val ay = a.y / ry
        val bx = b.x / rx
        val by = b.y / ry
        if (erasePath.size == 1) {
            val e = erasePath[0]
            return distancePointToSegment(e.x / rx, e.y / ry, ax, ay, bx, by)
        }
        var best = Float.MAX_VALUE
        for (i in 0 until erasePath.size - 1) {
            val e0 = erasePath[i]
            val e1 = erasePath[i + 1]
            val d = distanceSegmentToSegment(
                ax, ay, bx, by,
                e0.x / rx, e0.y / ry, e1.x / rx, e1.y / ry,
            )
            if (d < best) best = d
            if (best <= 0f) return 0f
        }
        return best
    }

    /**
     * Splits a polyline stroke wherever its segments pass through the elliptical normalized eraser
     * capsule. Subdivides only segments intersecting the eraser so sparse fast strokes cut cleanly
     * at the exact eraser edge.
     */
    private fun splitPolylineByEraser(
        stroke: List<NormalizedPoint>,
        erasePath: List<NormalizedPoint>,
        rx: Float,
        ry: Float,
        dropSinglePointResiduals: Boolean,
    ): Pair<Boolean, List<List<NormalizedPoint>>> {
        if (stroke.isEmpty()) return false to emptyList()
        if (stroke.size == 1) {
            return if (isPointErased(stroke[0], erasePath, rx, ry)) {
                true to emptyList()
            } else {
                false to listOf(stroke)
            }
        }

        var changed = false
        val out = mutableListOf<List<NormalizedPoint>>()
        val current = mutableListOf<NormalizedPoint>()

        fun flushCurrent() {
            if (current.size >= 2 || (!dropSinglePointResiduals && current.isNotEmpty())) {
                out.add(current.toList())
            }
            current.clear()
        }

        fun pushUnique(pt: NormalizedPoint) {
            val prev = current.lastOrNull()
            if (prev == null || hypot(pt.x - prev.x, pt.y - prev.y) > 1e-5f) {
                current.add(pt)
            }
        }

        for (i in 0 until stroke.size - 1) {
            val a = stroke[i]
            val b = stroke[i + 1]
            if (segmentMinDistToErasePath(a, b, erasePath, rx, ry) > 1f) {
                // Fast path: entire segment misses the eraser completely.
                pushUnique(a)
                pushUnique(b)
            } else {
                // Segment touches/crosses the eraser capsule: subdivide densely for clean cutting.
                val scaledLen = hypot((b.x - a.x) / rx, (b.y - a.y) / ry)
                val steps = ceil(scaledLen / 0.25f).toInt().coerceIn(2, 256)
                for (s in 0..steps) {
                    val t = s.toFloat() / steps.toFloat()
                    val pt = NormalizedPoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
                    if (isPointErased(pt, erasePath, rx, ry)) {
                        changed = true
                        if (current.isNotEmpty()) flushCurrent()
                    } else {
                        pushUnique(pt)
                    }
                }
            }
        }
        if (current.isNotEmpty()) flushCurrent()
        return changed to if (changed) out else listOf(stroke)
    }

    /**
     * Splits ink strokes wherever any segment comes within the elliptical normalized eraser path.
     * Returns null if nothing changed, or the remaining list of strokes (empty if completely erased).
     */
    fun splitInkStrokesByEraser(
        strokes: List<List<NormalizedPoint>>,
        erasePath: List<NormalizedPoint>,
        radiusX: Float,
        radiusY: Float,
    ): List<List<NormalizedPoint>>? {
        if (strokes.isEmpty() || erasePath.isEmpty()) return null
        val rx = radiusX.coerceAtLeast(0.005f)
        val ry = radiusY.coerceAtLeast(0.005f)
        var changed = false
        val out = mutableListOf<List<NormalizedPoint>>()

        for (stroke in strokes) {
            if (stroke.isEmpty()) continue
            val (strokeChanged, pieces) = splitPolylineByEraser(
                stroke = stroke,
                erasePath = erasePath,
                rx = rx,
                ry = ry,
                dropSinglePointResiduals = stroke.size > 1,
            )
            if (strokeChanged) changed = true
            out.addAll(pieces)
        }
        return if (changed) out else null
    }

    /**
     * Splits a straight LINE/ARROW segment wherever the eraser capsule crosses it.
     * Returns null if untouched, emptyList if fully erased, or surviving (start, end) segments.
     */
    fun splitLineByEraser(
        start: NormalizedPoint,
        end: NormalizedPoint,
        erasePath: List<NormalizedPoint>,
        radiusX: Float,
        radiusY: Float,
    ): List<Pair<NormalizedPoint, NormalizedPoint>>? {
        if (erasePath.isEmpty()) return null
        val rx = radiusX.coerceAtLeast(0.005f)
        val ry = radiusY.coerceAtLeast(0.005f)
        val (changed, pieces) = splitPolylineByEraser(
            stroke = listOf(start, end),
            erasePath = erasePath,
            rx = rx,
            ry = ry,
            dropSinglePointResiduals = true,
        )
        if (!changed) return null
        return pieces.mapNotNull { seg ->
            val p0 = seg.first()
            val p1 = seg.last()
            if (hypot(p1.x - p0.x, p1.y - p0.y) >= 0.008f) p0 to p1 else null
        }
    }

    /**
     * Trims or splits text-markup quad rects (Highlight/Underline/Strikeout/Squiggly) horizontally
     * wherever the eraser ellipse intersects each quad's vertical band.
     * Returns null if untouched, emptyList if completely erased, or the remaining quads.
     */
    fun splitQuadRectsByEraser(
        quads: List<NormalizedRect>,
        erasePath: List<NormalizedPoint>,
        radiusX: Float,
        radiusY: Float,
    ): List<NormalizedRect>? {
        if (quads.isEmpty() || erasePath.isEmpty()) return null
        val rx = radiusX.coerceAtLeast(0.005f)
        val ry = radiusY.coerceAtLeast(0.005f)
        val samples = resampleErasePath(erasePath, rx, ry)
        var changed = false
        val out = mutableListOf<NormalizedRect>()

        for (q in quads) {
            val erasedIntervals = mutableListOf<Pair<Float, Float>>()
            for (s in samples) {
                val dy = when {
                    s.y < q.top -> q.top - s.y
                    s.y > q.bottom -> s.y - q.bottom
                    else -> 0f
                }
                if (dy < ry) {
                    val ratio = dy / ry
                    val dx = rx * sqrt((1f - ratio * ratio).coerceAtLeast(0f))
                    val x0 = max(q.left, s.x - dx)
                    val x1 = min(q.right, s.x + dx)
                    if (x1 > x0) erasedIntervals.add(x0 to x1)
                }
            }
            if (erasedIntervals.isEmpty()) {
                out.add(q)
                continue
            }
            changed = true
            // Merge overlapping horizontal erased intervals
            erasedIntervals.sortBy { it.first }
            val merged = mutableListOf<Pair<Float, Float>>()
            for (iv in erasedIntervals) {
                val last = merged.lastOrNull()
                if (last != null && iv.first <= last.second + 1e-4f) {
                    merged[merged.lastIndex] = last.first to max(last.second, iv.second)
                } else {
                    merged.add(iv)
                }
            }
            // Emit surviving left/right slices wider than 0.005f
            var cursor = q.left
            for ((e0, e1) in merged) {
                if (e0 - cursor >= 0.005f) {
                    out.add(NormalizedRect(cursor, q.top, e0, q.bottom))
                }
                cursor = max(cursor, e1)
            }
            if (q.right - cursor >= 0.005f) {
                out.add(NormalizedRect(cursor, q.top, q.right, q.bottom))
            }
        }
        return if (changed) out else null
    }

    fun moveRect(rect: NormalizedRect, dx: Float, dy: Float): NormalizedRect {
        val w = rect.width.coerceAtLeast(0.02f)
        val h = rect.height.coerceAtLeast(0.02f)
        val newL = (rect.left + dx).coerceIn(0f, (1f - w).coerceAtLeast(0f))
        val newT = (rect.top + dy).coerceIn(0f, (1f - h).coerceAtLeast(0f))
        return NormalizedRect(newL, newT, (newL + w).coerceAtMost(1f), (newT + h).coerceAtMost(1f))
    }

    fun moveLine(
        start: NormalizedPoint,
        end: NormalizedPoint,
        dx: Float,
        dy: Float,
    ): Pair<NormalizedPoint, NormalizedPoint> {
        val minX = min(start.x, end.x)
        val maxX = max(start.x, end.x)
        val minY = min(start.y, end.y)
        val maxY = max(start.y, end.y)
        val clampedDx = dx.coerceIn(-minX, 1f - maxX)
        val clampedDy = dy.coerceIn(-minY, 1f - maxY)
        return NormalizedPoint(start.x + clampedDx, start.y + clampedDy) to
            NormalizedPoint(end.x + clampedDx, end.y + clampedDy)
    }

    fun moveStrokes(
        strokes: List<List<NormalizedPoint>>,
        dx: Float,
        dy: Float,
    ): List<List<NormalizedPoint>> {
        val allPts = strokes.flatten()
        if (allPts.isEmpty()) return strokes
        val minX = allPts.minOf { it.x }
        val maxX = allPts.maxOf { it.x }
        val minY = allPts.minOf { it.y }
        val maxY = allPts.maxOf { it.y }
        val cdx = dx.coerceIn(-minX, 1f - maxX)
        val cdy = dy.coerceIn(-minY, 1f - maxY)
        return strokes.map { s -> s.map { NormalizedPoint(it.x + cdx, it.y + cdy) } }
    }

    fun resizeStrokes(
        strokes: List<List<NormalizedPoint>>,
        fromRect: NormalizedRect,
        toRect: NormalizedRect,
    ): List<List<NormalizedPoint>> {
        val fw = fromRect.width.coerceAtLeast(1e-4f)
        val fh = fromRect.height.coerceAtLeast(1e-4f)
        return strokes.map { s ->
            s.map { pt ->
                val nx = toRect.left + ((pt.x - fromRect.left) / fw) * toRect.width
                val ny = toRect.top + ((pt.y - fromRect.top) / fh) * toRect.height
                NormalizedPoint(nx.coerceIn(0f, 1f), ny.coerceIn(0f, 1f))
            }
        }
    }

    fun resizeRect(
        rect: NormalizedRect,
        handle: ResizeHandle,
        nx: Float,
        ny: Float,
        minSize: Float = 0.03f,
    ): NormalizedRect {
        val x = nx.coerceIn(0f, 1f)
        val y = ny.coerceIn(0f, 1f)
        return when (handle) {
            ResizeHandle.TOP_LEFT -> NormalizedRect(
                left = min(x, rect.right - minSize),
                top = min(y, rect.bottom - minSize),
                right = rect.right,
                bottom = rect.bottom,
            )
            ResizeHandle.TOP_RIGHT -> NormalizedRect(
                left = rect.left,
                top = min(y, rect.bottom - minSize),
                right = max(x, rect.left + minSize),
                bottom = rect.bottom,
            )
            ResizeHandle.BOTTOM_LEFT -> NormalizedRect(
                left = min(x, rect.right - minSize),
                top = rect.top,
                right = rect.right,
                bottom = max(y, rect.top + minSize),
            )
            ResizeHandle.BOTTOM_RIGHT -> NormalizedRect(
                left = rect.left,
                top = rect.top,
                right = max(x, rect.left + minSize),
                bottom = max(y, rect.top + minSize),
            )
            else -> rect
        }
    }

    fun unionRect(rects: List<NormalizedRect>): NormalizedRect = NormalizedRect(
        left = rects.minOf { it.left },
        top = rects.minOf { it.top },
        right = rects.maxOf { it.right },
        bottom = rects.maxOf { it.bottom },
    )

    /**
     * Builds a high-resolution closed outline polyline for a geometric shape (SQUARE or CIRCLE)
     * so partial erasing can slice away only the crossed edge segments while keeping the rest intact.
     */
    fun shapePerimeterPolyline(
        type: AnnotationType,
        rect: NormalizedRect,
    ): List<NormalizedPoint> {
        return when (type) {
            AnnotationType.SQUARE -> {
                val l = rect.left
                val t = rect.top
                val r = rect.right
                val b = rect.bottom
                val steps = 16
                val pts = ArrayList<NormalizedPoint>(steps * 4 + 1)
                for (i in 0 until steps) pts.add(NormalizedPoint(l + (r - l) * (i.toFloat() / steps), t))
                for (i in 0 until steps) pts.add(NormalizedPoint(r, t + (b - t) * (i.toFloat() / steps)))
                for (i in 0 until steps) pts.add(NormalizedPoint(r - (r - l) * (i.toFloat() / steps), b))
                for (i in 0 until steps) pts.add(NormalizedPoint(l, b - (b - t) * (i.toFloat() / steps)))
                pts.add(NormalizedPoint(l, t))
                pts
            }
            AnnotationType.CIRCLE -> {
                val cx = (rect.left + rect.right) * 0.5f
                val cy = (rect.top + rect.bottom) * 0.5f
                val rx = rect.width * 0.5f
                val ry = rect.height * 0.5f
                val segments = 64
                (0..segments).map { i ->
                    val theta = (2.0 * Math.PI * i) / segments
                    NormalizedPoint(
                        (cx + rx * kotlin.math.cos(theta).toFloat()).coerceIn(0f, 1f),
                        (cy + ry * kotlin.math.sin(theta).toFloat()).coerceIn(0f, 1f),
                    )
                }
            }
            else -> emptyList()
        }
    }

    fun boundsOfStrokes(strokes: List<List<NormalizedPoint>>): NormalizedRect {
        val pts = strokes.flatten()
        if (pts.isEmpty()) return NormalizedRect(0f, 0f, 0.1f, 0.1f)
        return NormalizedRect(
            left = pts.minOf { it.x },
            top = pts.minOf { it.y },
            right = pts.maxOf { it.x },
            bottom = pts.maxOf { it.y },
        )
    }

    /**
     * Snaps a freehand highlighter stroke into a perfectly straight 2-point segment when the
     * drawn path is close to linear. Snaps near-horizontal and near-vertical strokes to the
     * average perpendicular position so lines sit cleanly across text.
     */
    fun straightenIfNearLine(
        points: List<NormalizedPoint>,
        widthPt: Float,
        heightPt: Float,
    ): List<NormalizedPoint> {
        if (points.size < 2) return points
        val w = widthPt.coerceAtLeast(1f)
        val h = heightPt.coerceAtLeast(1f)

        val sx = points.first().x * w
        val sy = points.first().y * h
        val ex = points.last().x * w
        val ey = points.last().y * h
        val dx = ex - sx
        val dy = ey - sy
        val chordLen = hypot(dx, dy)
        if (chordLen < 18f) return points

        var pathLen = 0f
        for (i in 0 until points.size - 1) {
            pathLen += hypot(
                (points[i + 1].x - points[i].x) * w,
                (points[i + 1].y - points[i].y) * h,
            )
        }
        if (pathLen <= 1e-4f || chordLen / pathLen < 0.92f) return points

        val maxAllowedDev = min(18f, max(10f, chordLen * 0.085f))
        var maxPerp = 0f
        for (p in points) {
            val d = distancePointToSegment(p.x * w, p.y * h, sx, sy, ex, ey)
            if (d > maxPerp) maxPerp = d
            if (maxPerp > maxAllowedDev) return points
        }

        val first = points.first()
        val last = points.last()
        return when {
            abs(dy) <= abs(dx) * 0.15f -> {
                val avgY = (points.sumOf { it.y.toDouble() } / points.size).toFloat().coerceIn(0f, 1f)
                listOf(
                    NormalizedPoint(first.x.coerceIn(0f, 1f), avgY),
                    NormalizedPoint(last.x.coerceIn(0f, 1f), avgY),
                )
            }
            abs(dx) <= abs(dy) * 0.15f -> {
                val avgX = (points.sumOf { it.x.toDouble() } / points.size).toFloat().coerceIn(0f, 1f)
                listOf(
                    NormalizedPoint(avgX, first.y.coerceIn(0f, 1f)),
                    NormalizedPoint(avgX, last.y.coerceIn(0f, 1f)),
                )
            }
            else -> listOf(
                NormalizedPoint(first.x.coerceIn(0f, 1f), first.y.coerceIn(0f, 1f)),
                NormalizedPoint(last.x.coerceIn(0f, 1f), last.y.coerceIn(0f, 1f)),
            )
        }
    }
}
