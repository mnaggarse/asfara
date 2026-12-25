package com.mnaggarse.kotoby.feature.reader

import com.mnaggarse.kotoby.core.model.AnnotationType
import com.mnaggarse.kotoby.core.model.NormalizedPoint
import com.mnaggarse.kotoby.core.model.NormalizedRect
import com.mnaggarse.kotoby.core.model.PdfAnnotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnotationGeometryTest {

    @Test
    fun splitInkStroke_erasesMiddleAndProducesTwoSegments() {
        val stroke = (0..10).map { i -> NormalizedPoint(i * 0.08f, 0.5f) }
        val eraser = listOf(NormalizedPoint(0.4f, 0.45f), NormalizedPoint(0.4f, 0.55f))
        val split = AnnotationGeometry.splitInkStrokesByEraser(
            strokes = listOf(stroke),
            erasePath = eraser,
            radiusX = 0.06f,
            radiusY = 0.06f,
        )
        assertNotNull(split)
        assertEquals(2, split!!.size)
        assertTrue(split[0].all { it.x < 0.35f })
        assertTrue(split[1].all { it.x > 0.45f })
    }

    @Test
    fun splitSparseTwoPointStroke_cutsSegmentMiddleCleanly() {
        val sparseStroke = listOf(NormalizedPoint(0.1f, 0.5f), NormalizedPoint(0.9f, 0.5f))
        val eraser = listOf(NormalizedPoint(0.5f, 0.42f), NormalizedPoint(0.5f, 0.58f))
        val split = AnnotationGeometry.splitInkStrokesByEraser(
            strokes = listOf(sparseStroke),
            erasePath = eraser,
            radiusX = 0.05f,
            radiusY = 0.05f,
        )
        assertNotNull(split)
        assertEquals(2, split!!.size)
        // Step size is 0.25 * radius (0.0125f), so surviving endpoints sit just outside 0.45f and 0.55f.
        assertTrue(split[0].last().x in 0.435f..0.45f)
        assertTrue(split[1].first().x in 0.55f..0.565f)
    }

    @Test
    fun splitLineByEraser_splitsArrowSegment() {
        val pieces = AnnotationGeometry.splitLineByEraser(
            start = NormalizedPoint(0.1f, 0.3f),
            end = NormalizedPoint(0.9f, 0.3f),
            erasePath = listOf(NormalizedPoint(0.5f, 0.3f)),
            radiusX = 0.05f,
            radiusY = 0.05f,
        )
        assertNotNull(pieces)
        assertEquals(2, pieces!!.size)
        assertTrue(pieces[0].second.x < 0.46f)
        assertTrue(pieces[1].first.x > 0.54f)
    }

    @Test
    fun splitQuadRectsByEraser_splitsHighlightHorizontally() {
        val quads = listOf(NormalizedRect(0.1f, 0.2f, 0.9f, 0.24f))
        val eraser = listOf(NormalizedPoint(0.5f, 0.22f))
        val remaining = AnnotationGeometry.splitQuadRectsByEraser(
            quads = quads,
            erasePath = eraser,
            radiusX = 0.06f,
            radiusY = 0.04f,
        )
        assertNotNull(remaining)
        assertEquals(2, remaining!!.size)
        assertEquals(0.1f, remaining[0].left, 1e-3f)
        assertEquals(0.44f, remaining[0].right, 1e-2f)
        assertEquals(0.56f, remaining[1].left, 1e-2f)
        assertEquals(0.9f, remaining[1].right, 1e-3f)
    }

    @Test
    fun shapePerimeterPolyline_partialEraseSquareEdgeLeavesRemainingOutline() {
        val rect = NormalizedRect(0.2f, 0.2f, 0.8f, 0.6f)
        val perimeter = AnnotationGeometry.shapePerimeterPolyline(AnnotationType.SQUARE, rect)
        // Erase across the top edge only; center swipe should leave it untouched.
        val centerSwipe = listOf(NormalizedPoint(0.4f, 0.4f), NormalizedPoint(0.6f, 0.4f))
        assertNull(AnnotationGeometry.splitInkStrokesByEraser(listOf(perimeter), centerSwipe, 0.04f, 0.04f))

        val topEdgeErase = listOf(NormalizedPoint(0.5f, 0.17f), NormalizedPoint(0.5f, 0.23f))
        val split = AnnotationGeometry.splitInkStrokesByEraser(listOf(perimeter), topEdgeErase, 0.05f, 0.05f)
        assertNotNull(split)
        assertTrue(split!!.isNotEmpty())
        assertTrue(split.flatten().any { it.y >= 0.59f })
    }

    @Test
    fun shapePerimeterPolyline_circleProducesClosedLoopAndSplitsCleanly() {
        val rect = NormalizedRect(0.2f, 0.2f, 0.8f, 0.8f)
        val circle = AnnotationGeometry.shapePerimeterPolyline(AnnotationType.CIRCLE, rect)
        assertEquals(65, circle.size)
        val split = AnnotationGeometry.splitInkStrokesByEraser(
            strokes = listOf(circle),
            erasePath = listOf(NormalizedPoint(0.5f, 0.2f)),
            radiusX = 0.06f,
            radiusY = 0.06f,
        )
        assertNotNull(split)
        assertTrue(split!!.isNotEmpty())
    }

    @Test
    fun erasePathHitsAnnotation_detectsFastSwipeAcrossShape() {
        val rect = PdfAnnotation(
            objNum = 7,
            pageIndex = 0,
            type = AnnotationType.SQUARE,
            rect = NormalizedRect(0.45f, 0.45f, 0.55f, 0.55f),
            colorRgb = 0xEF4444,
        )
        val fastSwipe = listOf(NormalizedPoint(0.1f, 0.5f), NormalizedPoint(0.9f, 0.5f))
        assertTrue(AnnotationGeometry.erasePathHitsAnnotation(rect, fastSwipe, 0.02f, 0.02f))
    }

    @Test
    fun splitInkStroke_untouchedReturnsNull() {
        val stroke = listOf(NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.2f, 0.2f))
        val eraser = listOf(NormalizedPoint(0.9f, 0.9f))
        val split = AnnotationGeometry.splitInkStrokesByEraser(listOf(stroke), eraser, 0.04f, 0.04f)
        assertNull(split)
    }

    @Test
    fun pointHitsLine_hitsNearSegmentAndMissesCorner() {
        val line = PdfAnnotation(
            objNum = 10,
            pageIndex = 0,
            type = AnnotationType.ARROW,
            rect = NormalizedRect(0.1f, 0.1f, 0.9f, 0.9f),
            colorRgb = 0xEF4444,
            lineStart = NormalizedPoint(0.1f, 0.1f),
            lineEnd = NormalizedPoint(0.9f, 0.9f),
        )
        assertTrue(AnnotationGeometry.pointHitsAnnotation(line, 0.5f, 0.51f))
        assertFalse(AnnotationGeometry.pointHitsAnnotation(line, 0.15f, 0.85f))
    }

    @Test
    fun moveRect_clampsInsidePageBounds() {
        val r = NormalizedRect(0.7f, 0.8f, 0.9f, 0.95f)
        val moved = AnnotationGeometry.moveRect(r, dx = 0.5f, dy = 0.5f)
        assertEquals(0.8f, moved.left, 1e-4f)
        assertEquals(1.0f, moved.right, 1e-4f)
        assertEquals(0.85f, moved.top, 1e-4f)
        assertEquals(1.0f, moved.bottom, 1e-4f)
    }

    @Test
    fun resizeRect_respectsMinimumSize() {
        val r = NormalizedRect(0.2f, 0.2f, 0.6f, 0.6f)
        val resized = AnnotationGeometry.resizeRect(r, ResizeHandle.TOP_LEFT, nx = 0.9f, ny = 0.9f, minSize = 0.05f)
        assertEquals(0.55f, resized.left, 1e-4f)
        assertEquals(0.55f, resized.top, 1e-4f)
        assertEquals(0.6f, resized.right, 1e-4f)
        assertEquals(0.6f, resized.bottom, 1e-4f)
    }

    @Test
    fun straightenIfNearLine_snapsWobblyHorizontalStrokeToLevelLine() {
        val wobbly = listOf(
            NormalizedPoint(0.1f, 0.50f),
            NormalizedPoint(0.25f, 0.508f),
            NormalizedPoint(0.45f, 0.494f),
            NormalizedPoint(0.65f, 0.505f),
            NormalizedPoint(0.85f, 0.512f),
        )
        val result = AnnotationGeometry.straightenIfNearLine(wobbly, widthPt = 595f, heightPt = 842f)
        assertEquals(2, result.size)
        assertEquals(0.1f, result[0].x, 1e-4f)
        assertEquals(0.85f, result[1].x, 1e-4f)
        assertEquals(result[0].y, result[1].y, 1e-5f)
    }

    @Test
    fun straightenIfNearLine_snapsWobblyVerticalStrokeToVerticalLine() {
        val wobbly = listOf(
            NormalizedPoint(0.40f, 0.1f),
            NormalizedPoint(0.405f, 0.3f),
            NormalizedPoint(0.396f, 0.5f),
            NormalizedPoint(0.403f, 0.7f),
        )
        val result = AnnotationGeometry.straightenIfNearLine(wobbly, widthPt = 595f, heightPt = 842f)
        assertEquals(2, result.size)
        assertEquals(result[0].x, result[1].x, 1e-5f)
        assertEquals(0.1f, result[0].y, 1e-4f)
        assertEquals(0.7f, result[1].y, 1e-4f)
    }

    @Test
    fun straightenIfNearLine_snapsNearStraightDiagonalStroke() {
        val diag = listOf(
            NormalizedPoint(0.1f, 0.2f),
            NormalizedPoint(0.3f, 0.355f),
            NormalizedPoint(0.5f, 0.495f),
            NormalizedPoint(0.7f, 0.65f),
        )
        val result = AnnotationGeometry.straightenIfNearLine(diag, widthPt = 595f, heightPt = 842f)
        assertEquals(2, result.size)
        assertEquals(0.1f, result[0].x, 1e-4f)
        assertEquals(0.2f, result[0].y, 1e-4f)
        assertEquals(0.7f, result[1].x, 1e-4f)
        assertEquals(0.65f, result[1].y, 1e-4f)
    }

    @Test
    fun straightenIfNearLine_keepsCurvedAndShortStrokesUnchanged() {
        val arc = listOf(
            NormalizedPoint(0.1f, 0.5f),
            NormalizedPoint(0.3f, 0.32f),
            NormalizedPoint(0.5f, 0.25f),
            NormalizedPoint(0.7f, 0.32f),
            NormalizedPoint(0.9f, 0.5f),
        )
        assertEquals(arc, AnnotationGeometry.straightenIfNearLine(arc, widthPt = 595f, heightPt = 842f))

        val tiny = listOf(
            NormalizedPoint(0.5f, 0.5f),
            NormalizedPoint(0.51f, 0.502f),
        )
        assertEquals(tiny, AnnotationGeometry.straightenIfNearLine(tiny, widthPt = 595f, heightPt = 842f))
    }
}
