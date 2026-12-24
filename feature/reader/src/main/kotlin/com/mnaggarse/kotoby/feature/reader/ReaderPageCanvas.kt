package com.mnaggarse.kotoby.feature.reader

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import com.mnaggarse.kotoby.core.model.AnnotTool
import com.mnaggarse.kotoby.core.model.AnnotationType
import com.mnaggarse.kotoby.core.model.NormalizedPoint
import com.mnaggarse.kotoby.core.model.NormalizedRect
import com.mnaggarse.kotoby.core.model.PageDimensions
import com.mnaggarse.kotoby.core.model.PdfAnnotation
import com.mnaggarse.kotoby.core.model.TextHitbox
import kotlinx.coroutines.launch
import kotlin.math.abs

data class PendingTextSelection(
    val pageIndex: Int,
    val text: String,
    val quadRects: List<NormalizedRect>,
    val bounds: NormalizedRect,
)

@Composable
fun ReaderPageView(
    pageIndex: Int,
    dims: PageDimensions,
    cropRect: NormalizedRect,
    isCropReady: Boolean = true,
    renderEpoch: Int,
    pageRevision: Int,
    placeholderBgColor: Color,
    activeTool: AnnotTool,
    selectedColorRgb: Int,
    inkStrokeWidth: Float,
    annotations: List<PdfAnnotation>,
    renderBitmap: suspend (Int, Int) -> Bitmap?,
    loadHitboxes: suspend (Int) -> List<TextHitbox>,
    onToggleBars: () -> Unit,
    onTapPlaceNote: (Int, NormalizedPoint) -> Unit,
    onTapPlaceFreeText: (Int, NormalizedPoint) -> Unit,
    onTapAnnotation: (PdfAnnotation) -> Unit,
    onEraseAnnotation: (PdfAnnotation) -> Unit,
    onCommitMarkup: (Int, AnnotationType, List<NormalizedRect>, NormalizedRect, String) -> Unit,
    onTextSelected: (PendingTextSelection) -> Unit,
    onCommitInk: (Int, List<NormalizedPoint>, NormalizedRect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val effectiveRatio = remember(dims, cropRect) {
        val w = (dims.widthPt * cropRect.width).coerceAtLeast(1f)
        val h = (dims.heightPt * cropRect.height).coerceAtLeast(1f)
        (w / h).coerceIn(0.3f, 3.5f)
    }

    val liveInkPoints = remember(pageIndex) { mutableStateListOf<NormalizedPoint>() }
    var dragPreviewRects by remember(pageIndex) { mutableStateOf<List<NormalizedRect>>(emptyList()) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(effectiveRatio)
            .background(placeholderBgColor),
        contentAlignment = Alignment.Center,
    ) {
        val targetWidthPx = with(density) { maxWidth.roundToPx() }.coerceIn(320, 1800)

        val bitmap by produceState<Bitmap?>(
            initialValue = null,
            key1 = pageIndex,
            key2 = "${isCropReady}_${targetWidthPx}_${cropRect.left}_${cropRect.top}_${cropRect.right}_${cropRect.bottom}_${renderEpoch}_$pageRevision",
        ) {
            if (isCropReady) {
                value = renderBitmap(pageIndex, targetWidthPx)
            }
        }

        val currentBmp = bitmap
        if (currentBmp != null && !currentBmp.isRecycled) {
            Image(
                bitmap = currentBmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Interaction & live preview overlay layer
        val overlayModifier = Modifier
            .fillMaxSize()
            .pointerInput(pageIndex, activeTool, annotations, cropRect) {
                detectTapGestures(
                    onTap = { offset ->
                        val nx = cropRect.left + (offset.x / size.width.toFloat()) * cropRect.width
                        val ny = cropRect.top + (offset.y / size.height.toFloat()) * cropRect.height
                        val pt = NormalizedPoint(nx.coerceIn(0f, 1f), ny.coerceIn(0f, 1f))
                        when (activeTool) {
                            AnnotTool.STICKY_NOTE -> onTapPlaceNote(pageIndex, pt)
                            AnnotTool.FREE_TEXT -> onTapPlaceFreeText(pageIndex, pt)
                            AnnotTool.ERASER -> {
                                val hit = annotations.lastOrNull { it.rect.contains(nx, ny, slop = 0.025f) }
                                if (hit != null) onEraseAnnotation(hit)
                            }
                            AnnotTool.NONE -> {
                                val hit = annotations.lastOrNull { it.rect.contains(nx, ny, slop = 0.02f) }
                                if (hit != null) onTapAnnotation(hit) else onToggleBars()
                            }
                            else -> Unit
                        }
                    },
                )
            }
            .then(
                if (activeTool == AnnotTool.INK || activeTool == AnnotTool.INK_HIGHLIGHT) {
                    Modifier.pointerInput(pageIndex, activeTool, cropRect, selectedColorRgb, inkStrokeWidth) {
                        detectDragGestures(
                            onDragStart = { start ->
                                liveInkPoints.clear()
                                liveInkPoints.add(
                                    NormalizedPoint(
                                        (cropRect.left + (start.x / size.width) * cropRect.width).coerceIn(0f, 1f),
                                        (cropRect.top + (start.y / size.height) * cropRect.height).coerceIn(0f, 1f),
                                    ),
                                )
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val p = change.position
                                liveInkPoints.add(
                                    NormalizedPoint(
                                        (cropRect.left + (p.x / size.width) * cropRect.width).coerceIn(0f, 1f),
                                        (cropRect.top + (p.y / size.height) * cropRect.height).coerceIn(0f, 1f),
                                    ),
                                )
                            },
                            onDragEnd = {
                                val pts = liveInkPoints.toList()
                                liveInkPoints.clear()
                                if (pts.isNotEmpty()) {
                                    val minX = pts.minOf { it.x }
                                    val maxX = pts.maxOf { it.x }
                                    val minY = pts.minOf { it.y }
                                    val maxY = pts.maxOf { it.y }
                                    onCommitInk(pageIndex, pts, NormalizedRect(minX, minY, maxX, maxY))
                                }
                            },
                            onDragCancel = { liveInkPoints.clear() },
                        )
                    }
                } else if (
                    activeTool == AnnotTool.SELECT_TEXT ||
                    activeTool == AnnotTool.HIGHLIGHT ||
                    activeTool == AnnotTool.UNDERLINE ||
                    activeTool == AnnotTool.STRIKEOUT
                ) {
                    Modifier.pointerInput(pageIndex, activeTool, cropRect, selectedColorRgb) {
                        var startPt: NormalizedPoint? = null
                        var cachedBoxes: List<TextHitbox> = emptyList()
                        detectDragGestures(
                            onDragStart = { offset ->
                                val nx = (cropRect.left + (offset.x / size.width) * cropRect.width).coerceIn(0f, 1f)
                                val ny = (cropRect.top + (offset.y / size.height) * cropRect.height).coerceIn(0f, 1f)
                                startPt = NormalizedPoint(nx, ny)
                                scope.launch {
                                    cachedBoxes = loadHitboxes(pageIndex)
                                }
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val s = startPt ?: return@detectDragGestures
                                val cur = change.position
                                val ex = (cropRect.left + (cur.x / size.width) * cropRect.width).coerceIn(0f, 1f)
                                val ey = (cropRect.top + (cur.y / size.height) * cropRect.height).coerceIn(0f, 1f)
                                val boxRect = NormalizedRect(minOf(s.x, ex), minOf(s.y, ey), maxOf(s.x, ex), maxOf(s.y, ey))
                                dragPreviewRects = if (cachedBoxes.isNotEmpty()) {
                                    mergeHitboxesToLines(cachedBoxes.filter { it.rect.intersect(boxRect) != null }).first
                                } else {
                                    listOf(boxRect)
                                }
                            },
                            onDragEnd = {
                                val s = startPt
                                startPt = null
                                val rects = dragPreviewRects
                                dragPreviewRects = emptyList()
                                if (s != null && rects.isNotEmpty()) {
                                    val selectedText = if (cachedBoxes.isNotEmpty()) {
                                        val union = unionRect(rects)
                                        mergeHitboxesToLines(cachedBoxes.filter { it.rect.intersect(union) != null }).second
                                    } else ""
                                    val bounds = unionRect(rects)
                                    when (activeTool) {
                                        AnnotTool.HIGHLIGHT -> onCommitMarkup(pageIndex, AnnotationType.HIGHLIGHT, rects, bounds, selectedText)
                                        AnnotTool.UNDERLINE -> onCommitMarkup(pageIndex, AnnotationType.UNDERLINE, rects, bounds, selectedText)
                                        AnnotTool.STRIKEOUT -> onCommitMarkup(pageIndex, AnnotationType.STRIKEOUT, rects, bounds, selectedText)
                                        AnnotTool.SELECT_TEXT -> onTextSelected(PendingTextSelection(pageIndex, selectedText, rects, bounds))
                                        else -> Unit
                                    }
                                }
                            },
                            onDragCancel = {
                                startPt = null
                                dragPreviewRects = emptyList()
                            },
                        )
                    }
                } else Modifier,
            )

        Canvas(modifier = overlayModifier) {
            val w = size.width
            val h = size.height
            fun toCanvas(nx: Float, ny: Float): Offset = Offset(
                x = ((nx - cropRect.left) / cropRect.width) * w,
                y = ((ny - cropRect.top) / cropRect.height) * h,
            )

            // Live drag selection / markup preview
            if (dragPreviewRects.isNotEmpty()) {
                val isHighlightTool = activeTool == AnnotTool.HIGHLIGHT
                val baseColor = Color(selectedColorRgb or 0xFF000000.toInt())
                val previewColor = if (isHighlightTool) baseColor else baseColor.copy(alpha = 0.3f)
                dragPreviewRects.forEach { r ->
                    val tl = toCanvas(r.left, r.top)
                    val br = toCanvas(r.right, r.bottom)
                    drawRect(
                        color = previewColor,
                        topLeft = tl,
                        size = Size((br.x - tl.x).coerceAtLeast(1f), (br.y - tl.y).coerceAtLeast(1f)),
                        blendMode = if (isHighlightTool) BlendMode.Darken else BlendMode.SrcOver,
                    )
                }
            }

            // Live Ink / freehand highlighter preview (1:1 PDF-point width; 100% opacity Darken keeps overlap constant)
            if (liveInkPoints.isNotEmpty()) {
                val path = Path()
                val first = toCanvas(liveInkPoints[0].x, liveInkPoints[0].y)
                path.moveTo(first.x, first.y)
                for (i in 1 until liveInkPoints.size) {
                    val p = toCanvas(liveInkPoints[i].x, liveInkPoints[i].y)
                    path.lineTo(p.x, p.y)
                }
                val visibleWidthPt = (dims.widthPt * cropRect.width).coerceAtLeast(1f)
                val strokeWidthPx = (inkStrokeWidth * (w / visibleWidthPt)).coerceAtLeast(2f)
                val isFreehandHighlighter = activeTool == AnnotTool.INK_HIGHLIGHT
                drawPath(
                    path = path,
                    color = Color(selectedColorRgb or 0xFF000000.toInt()),
                    style = Stroke(
                        width = strokeWidthPx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                    blendMode = if (isFreehandHighlighter) BlendMode.Darken else BlendMode.SrcOver,
                )
            }
        }
    }
}

private fun mergeHitboxesToLines(boxes: List<TextHitbox>): Pair<List<NormalizedRect>, String> {
    if (boxes.isEmpty()) return emptyList<NormalizedRect>() to ""
    val filtered = boxes.filter { it.text != "\n" }
    if (filtered.isEmpty()) return emptyList<NormalizedRect>() to ""

    val lines = mutableListOf<MutableList<TextHitbox>>()
    for (box in filtered) {
        val lastLine = lines.lastOrNull()
        if (lastLine != null && abs(lastLine.first().rect.top - box.rect.top) < 0.018f) {
            lastLine.add(box)
        } else {
            lines.add(mutableListOf(box))
        }
    }
    val rects = lines.map { line ->
        NormalizedRect(
            left = line.minOf { it.rect.left },
            top = line.minOf { it.rect.top },
            right = line.maxOf { it.rect.right },
            bottom = line.maxOf { it.rect.bottom },
        )
    }
    val text = lines.joinToString("\n") { line -> line.joinToString("") { it.text }.trim() }.trim()
    return rects to text
}

private fun unionRect(rects: List<NormalizedRect>): NormalizedRect = NormalizedRect(
    left = rects.minOf { it.left },
    top = rects.minOf { it.top },
    right = rects.maxOf { it.right },
    bottom = rects.maxOf { it.bottom },
)
