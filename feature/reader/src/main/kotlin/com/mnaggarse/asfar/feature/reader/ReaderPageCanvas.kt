package com.mnaggarse.asfar.feature.reader

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mnaggarse.asfar.core.model.AnnotTool
import com.mnaggarse.asfar.core.model.AnnotationType
import com.mnaggarse.asfar.core.model.DetectedWordBox
import com.mnaggarse.asfar.core.model.NormalizedPoint
import com.mnaggarse.asfar.core.model.NormalizedRect
import com.mnaggarse.asfar.core.model.PageDimensions
import com.mnaggarse.asfar.core.model.PdfAnnotation
import com.mnaggarse.asfar.core.model.ReadingDirection
import com.mnaggarse.asfar.core.model.TextAlignment
import com.mnaggarse.asfar.core.model.TextHitbox
import com.mnaggarse.asfar.core.model.ToolStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal fun computeEffectivePageAspectRatio(
    dims: PageDimensions,
    cropRect: NormalizedRect,
): Float {
    val w = (dims.widthPt * cropRect.width).coerceAtLeast(1f)
    val h = (dims.heightPt * cropRect.height).coerceAtLeast(1f)
    return (w / h).coerceIn(0.3f, 3.5f)
}

data class PendingTextSelection(
    val pageIndex: Int,
    val text: String,
    val quadRects: List<NormalizedRect>,
    val bounds: NormalizedRect,
    val startIndex: Int = -1,
    val endIndex: Int = -1,
    val startHandle: NormalizedPoint? = null,
    val endHandle: NormalizedPoint? = null,
    val startHandleTopY: Float? = null,
    val endHandleTopY: Float? = null,
    val startHandleExtendRight: Boolean = false,
    val endHandleExtendRight: Boolean = true,
    val isVisualOnly: Boolean = false,
)

data class ViewportZoomState(
    val scale: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val scrollToken: Long = 0L,
)

private data class NormalPageSnapshot(
    val bitmap: Bitmap,
    val revision: Int,
    val cropRect: NormalizedRect,
    val renderEpoch: Int,
    val isPreview: Boolean = false,
)

private data class CleanPageSnapshot(
    val objNum: Int,
    val widthPx: Int,
    val cropRect: NormalizedRect,
    val renderEpoch: Int,
    val bitmap: Bitmap,
)

private data class ZoomTileSnapshot(
    val bitmap: Bitmap,
    val imageBitmap: ImageBitmap,
    val localRect: Rect,
    val layoutWidthPx: Int,
    val layoutHeightPx: Int,
    val zoomScale: Float,
    val revision: Int,
    val renderEpoch: Int,
    val cropRect: NormalizedRect,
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
    activeStyle: ToolStyle,
    eraserRadiusPt: Float,
    straightenHighlighter: Boolean = true,
    annotations: List<PdfAnnotation>,
    pendingOverlays: List<PendingPageOverlay>,
    selectedAnnotation: PdfAnnotation?,
    activeTextSelection: PendingTextSelection?,
    isTwoFingerPaging: Boolean = false,
    isScrubbing: Boolean = false,
    hiddenAnnotObjNum: Int?,
    inlineEditAnnotObjNum: Int?,
    getCachedCleanBitmap: (Int, Int, Int) -> Bitmap?,
    fetchCleanBitmap: suspend (Int, Int, Int) -> Bitmap?,
    getCachedPageBitmap: (Int, Int) -> Bitmap? = { _, _ -> null },
    getCachedPreviewBitmap: (Int) -> Bitmap? = { null },
    renderPreviewBitmap: suspend (Int) -> Bitmap? = { null },
    renderBitmap: suspend (Int, Int, Int?) -> Bitmap?,
    renderPageRegion: suspend (Int, NormalizedRect, Int, Int) -> Bitmap? = { _, _, _, _ -> null },
    viewportZoomProvider: () -> ViewportZoomState = { ViewportZoomState() },
    viewportCoordsProvider: () -> LayoutCoordinates? = { null },
    onPageRevisionRendered: (Int, Int) -> Unit,
    readingDirection: ReadingDirection = ReadingDirection.RTL,
    loadHitboxes: suspend (Int) -> List<TextHitbox>,
    loadVisualBoxes: suspend (Int) -> List<DetectedWordBox> = { emptyList() },
    onToggleBars: () -> Unit,
    onSelectAnnotation: (PdfAnnotation?) -> Unit,
    onStartDraggingAnnot: (Int) -> Unit,
    onCommitMoveResize: (PdfAnnotation, NormalizedRect, NormalizedPoint?, NormalizedPoint?, List<List<NormalizedPoint>>?) -> Unit,
    onTapPlaceNote: (Int, NormalizedPoint) -> Unit,
    onTapPlaceFreeText: (Int, NormalizedPoint) -> Unit,
    onErasePath: (Int, List<NormalizedPoint>, Float, Float) -> Unit,
    onTextSelected: (PendingTextSelection) -> Unit,
    onApplySelectionMarkup: (PendingTextSelection, AnnotationType) -> Unit,
    onCopySelection: (PendingTextSelection) -> Unit,
    onShareSelection: (PendingTextSelection) -> Unit,
    onDismissSelection: () -> Unit,
    isExtractingSelectionText: Boolean = false,
    onCommitInk: (Int, List<NormalizedPoint>, NormalizedRect) -> Unit,
    onCommitShape: (Int, AnnotationType, NormalizedRect, NormalizedPoint?, NormalizedPoint?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()
    val freeTextLayoutCache = remember { HashMap<String, TextLayoutResult>() }
    val reusableStrokePath = remember { Path() }
    val reusableHandlePath = remember { Path() }
    val primaryColor = MaterialTheme.colorScheme.primary
    val handleFill = MaterialTheme.colorScheme.surfaceContainerLowest
    val eraserTrailColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)

    val effectiveRatio = remember(dims, cropRect) {
        computeEffectivePageAspectRatio(dims, cropRect)
    }

    val liveInkPoints = remember(pageIndex) { mutableStateListOf<NormalizedPoint>() }
    val liveEraserPoints = remember(pageIndex) { mutableStateListOf<NormalizedPoint>() }
    var dragPreviewRects by remember(pageIndex) { mutableStateOf<List<NormalizedRect>>(emptyList()) }
    var isDraggingSelectionHandle by remember(pageIndex) { mutableStateOf(false) }
    var liveShapeStart by remember(pageIndex) { mutableStateOf<NormalizedPoint?>(null) }
    var liveShapeEnd by remember(pageIndex) { mutableStateOf<NormalizedPoint?>(null) }

    // Draft transform state while dragging/resizing the selected annotation at 60fps
    var draftRect by remember(pageIndex) { mutableStateOf<NormalizedRect?>(null) }
    var draftLineStart by remember(pageIndex) { mutableStateOf<NormalizedPoint?>(null) }
    var draftLineEnd by remember(pageIndex) { mutableStateOf<NormalizedPoint?>(null) }
    var draftStrokes by remember(pageIndex) { mutableStateOf<List<List<NormalizedPoint>>?>(null) }

    var normalSnapshot by remember(pageIndex) { mutableStateOf<NormalPageSnapshot?>(null) }
    var cleanSnapshot by remember(pageIndex) { mutableStateOf<CleanPageSnapshot?>(null) }
    var zoomTileSnapshot by remember(pageIndex) { mutableStateOf<ZoomTileSnapshot?>(null) }
    val pageCoordsRef = remember(pageIndex) { arrayOfNulls<LayoutCoordinates>(1) }
    val displayedRev = normalSnapshot?.takeIf { !it.isPreview }?.revision ?: -1

    val selectedOnThisPage = selectedAnnotation?.takeIf { it.pageIndex == pageIndex }
    val unrenderedOverlays = pendingOverlays.filter { displayedRev < it.targetRevision }
    val pendingReplaceOverlay = unrenderedOverlays.lastOrNull { it.replacesObjNum != null }
    val activeHiddenObj = when {
        inlineEditAnnotObjNum != null && annotations.any { it.objNum == inlineEditAnnotObjNum } -> inlineEditAnnotObjNum
        hiddenAnnotObjNum != null && annotations.any { it.objNum == hiddenAnnotObjNum } -> hiddenAnnotObjNum
        pendingReplaceOverlay != null -> pendingReplaceOverlay.replacesObjNum
        else -> null
    }
    // Prefetch the clean bitmap the instant an annotation is selected so dragging starts with 0ms ghosting.
    val cleanPrefetchObj = activeHiddenObj ?: selectedOnThisPage?.takeIf { activeTool == AnnotTool.NONE }?.objNum

    val latestSelected by rememberUpdatedState(selectedOnThisPage)
    val latestAnnotations by rememberUpdatedState(annotations)
    val latestCrop by rememberUpdatedState(cropRect)
    val latestDims by rememberUpdatedState(dims)
    val latestEraserRadius by rememberUpdatedState(eraserRadiusPt)
    val latestStraightenHighlighter by rememberUpdatedState(straightenHighlighter)
    val latestOnRevisionRendered by rememberUpdatedState(onPageRevisionRendered)
    val latestOnToggleBars by rememberUpdatedState(onToggleBars)
    val latestOnSelectAnnotation by rememberUpdatedState(onSelectAnnotation)
    val latestOnStartDraggingAnnot by rememberUpdatedState(onStartDraggingAnnot)
    val latestOnCommitMoveResize by rememberUpdatedState(onCommitMoveResize)
    val latestOnTapPlaceNote by rememberUpdatedState(onTapPlaceNote)
    val latestOnTapPlaceFreeText by rememberUpdatedState(onTapPlaceFreeText)
    val latestOnErasePath by rememberUpdatedState(onErasePath)
    val latestOnTextSelected by rememberUpdatedState(onTextSelected)
    val latestOnDismissSelection by rememberUpdatedState(onDismissSelection)
    val latestActiveTextSelection by rememberUpdatedState(activeTextSelection)
    val latestActiveTool by rememberUpdatedState(activeTool)
    val latestReadingDirection by rememberUpdatedState(readingDirection)
    val latestLoadVisualBoxes by rememberUpdatedState(loadVisualBoxes)
    val latestTwoFingerPaging by rememberUpdatedState(isTwoFingerPaging)
    val latestOnCommitInk by rememberUpdatedState(onCommitInk)
    val latestOnCommitShape by rememberUpdatedState(onCommitShape)

    LaunchedEffect(selectedOnThisPage?.objNum) {
        draftRect = null
        draftLineStart = null
        draftLineEnd = null
        draftStrokes = null
    }

    LaunchedEffect(isTwoFingerPaging) {
        if (isTwoFingerPaging) {
            liveInkPoints.clear()
            liveEraserPoints.clear()
            liveShapeStart = null
            liveShapeEnd = null
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(effectiveRatio)
            .background(placeholderBgColor)
            .onGloballyPositioned { pageCoordsRef[0] = it },
        contentAlignment = Alignment.Center,
    ) {
        val targetWidthPx = with(density) { maxWidth.roundToPx() }.coerceIn(320, 1440)
        val cachedInitial = remember(pageIndex, isCropReady, targetWidthPx, cropRect, renderEpoch, pageRevision) {
            if (!isCropReady) {
                null
            } else {
                getCachedPageBitmap(pageIndex, targetWidthPx)?.let {
                    NormalPageSnapshot(it, pageRevision, cropRect, renderEpoch, isPreview = false)
                } ?: getCachedPreviewBitmap(pageIndex)?.let {
                    NormalPageSnapshot(it, -1, cropRect, renderEpoch, isPreview = true)
                }
            }
        }

        // Progressive PDF bitmap loader: sync cache -> fast preview -> crisp full-resolution page.
        // Pauses new renders while scrubbing the side handle so destination pages appear immediately on release.
        LaunchedEffect(pageIndex, isCropReady, isScrubbing, targetWidthPx, cropRect, renderEpoch, pageRevision) {
            if (!isCropReady || isScrubbing) return@LaunchedEffect
            val requestedRev = pageRevision
            val requestedCrop = cropRect
            val requestedEpoch = renderEpoch

            val cachedFull = getCachedPageBitmap(pageIndex, targetWidthPx)
            if (cachedFull != null && !cachedFull.isRecycled) {
                normalSnapshot = NormalPageSnapshot(cachedFull, requestedRev, requestedCrop, requestedEpoch, isPreview = false)
                latestOnRevisionRendered(pageIndex, requestedRev)
                return@LaunchedEffect
            }

            val currentValid = normalSnapshot?.takeIf {
                it.cropRect == requestedCrop && it.renderEpoch == requestedEpoch && !it.bitmap.isRecycled
            }
            if (currentValid == null) {
                val cachedPrev = getCachedPreviewBitmap(pageIndex)
                if (cachedPrev != null && !cachedPrev.isRecycled) {
                    normalSnapshot = NormalPageSnapshot(cachedPrev, -1, requestedCrop, requestedEpoch, isPreview = true)
                } else {
                    val previewBmp = renderPreviewBitmap(pageIndex)
                    if (previewBmp != null && !previewBmp.isRecycled) {
                        val cur = normalSnapshot
                        val alreadyFull = cur != null && !cur.isPreview &&
                            cur.revision == requestedRev && cur.cropRect == requestedCrop && cur.renderEpoch == requestedEpoch
                        if (!alreadyFull) {
                            normalSnapshot = NormalPageSnapshot(previewBmp, -1, requestedCrop, requestedEpoch, isPreview = true)
                        }
                    }
                }
            }

            val rendered = renderBitmap(pageIndex, targetWidthPx, null)
            if (rendered != null && !rendered.isRecycled) {
                normalSnapshot = NormalPageSnapshot(rendered, requestedRev, requestedCrop, requestedEpoch, isPreview = false)
                latestOnRevisionRendered(pageIndex, requestedRev)
            }
        }

        // Crisp viewport slice loader when zoomed in (re-renders only the visible portion at screen DPI).
        LaunchedEffect(pageIndex, isCropReady, targetWidthPx, cropRect, renderEpoch, pageRevision) {
            if (!isCropReady) {
                zoomTileSnapshot = null
                return@LaunchedEffect
            }
            snapshotFlow { viewportZoomProvider() }
                .distinctUntilChanged()
                .collectLatest { zoom ->
                    if (zoom.scale <= 1.1f) {
                        zoomTileSnapshot = null
                        return@collectLatest
                    }
                    delay(120)
                    var pCoords = pageCoordsRef[0]
                    if (pCoords == null) {
                        withFrameNanos { }
                        pCoords = pageCoordsRef[0]
                    }
                    val vCoords = viewportCoordsProvider()
                    if (pCoords == null || !pCoords.isAttached || vCoords == null || !vCoords.isAttached) {
                        return@collectLatest
                    }
                    val layoutW = pCoords.size.width
                    val layoutH = pCoords.size.height
                    if (layoutW <= 0 || layoutH <= 0) return@collectLatest
                    val pageW = layoutW.toFloat()
                    val pageH = layoutH.toFloat()

                    val rawVis = pCoords.localBoundingBoxOf(vCoords, clipBounds = false)
                    if (!rawVis.left.isFinite() || !rawVis.top.isFinite() ||
                        !rawVis.right.isFinite() || !rawVis.bottom.isFinite()
                    ) {
                        return@collectLatest
                    }
                    val clampedL = rawVis.left.coerceIn(0f, pageW)
                    val clampedT = rawVis.top.coerceIn(0f, pageH)
                    val clampedR = rawVis.right.coerceIn(0f, pageW)
                    val clampedB = rawVis.bottom.coerceIn(0f, pageH)
                    if (clampedR - clampedL < 8f || clampedB - clampedT < 8f) {
                        zoomTileSnapshot = null
                        return@collectLatest
                    }

                    val existing = zoomTileSnapshot
                    if (existing != null &&
                        existing.revision == pageRevision &&
                        existing.renderEpoch == renderEpoch &&
                        existing.cropRect == cropRect &&
                        existing.layoutWidthPx == layoutW &&
                        existing.layoutHeightPx == layoutH &&
                        !existing.bitmap.isRecycled &&
                        existing.localRect.left <= clampedL + 1f &&
                        existing.localRect.top <= clampedT + 1f &&
                        existing.localRect.right >= clampedR - 1f &&
                        existing.localRect.bottom >= clampedB - 1f &&
                        abs(existing.zoomScale - zoom.scale) / zoom.scale < 0.05f
                    ) {
                        return@collectLatest
                    }

                    val padX = (clampedR - clampedL) * 0.08f
                    val padY = (clampedB - clampedT) * 0.08f
                    val left = floor((clampedL - padX).coerceIn(0f, pageW))
                    val top = floor((clampedT - padY).coerceIn(0f, pageH))
                    val right = ceil((clampedR + padX).coerceIn(0f, pageW))
                    val bottom = ceil((clampedB + padY).coerceIn(0f, pageH))
                    if (right - left < 8f || bottom - top < 8f) return@collectLatest

                    val u0 = (left / pageW).coerceIn(0f, 1f)
                    val v0 = (top / pageH).coerceIn(0f, 1f)
                    val u1 = (right / pageW).coerceIn(0f, 1f)
                    val v1 = (bottom / pageH).coerceIn(0f, 1f)
                    val region = NormalizedRect(
                        left = cropRect.left + u0 * cropRect.width,
                        top = cropRect.top + v0 * cropRect.height,
                        right = cropRect.left + u1 * cropRect.width,
                        bottom = cropRect.top + v1 * cropRect.height,
                    )
                    val reqW = ((right - left) * zoom.scale).roundToInt().coerceIn(16, 3600)
                    val reqH = ((bottom - top) * zoom.scale).roundToInt().coerceIn(16, 4096)

                    val rendered = renderPageRegion(pageIndex, region, reqW, reqH)
                    if (rendered != null && !rendered.isRecycled) {
                        zoomTileSnapshot = ZoomTileSnapshot(
                            bitmap = rendered,
                            imageBitmap = rendered.asImageBitmap(),
                            localRect = Rect(left, top, right, bottom),
                            layoutWidthPx = layoutW,
                            layoutHeightPx = layoutH,
                            zoomScale = zoom.scale,
                            revision = pageRevision,
                            renderEpoch = renderEpoch,
                            cropRect = cropRect,
                        )
                    }
                }
        }

        // Background clean bitmap prefetch (intentionally unkeyed on pageRevision so pending moves never drop it mid-flight).
        LaunchedEffect(pageIndex, isCropReady, cleanPrefetchObj, targetWidthPx, cropRect, renderEpoch) {
            val obj = cleanPrefetchObj
            if (!isCropReady || obj == null) return@LaunchedEffect
            val cached = getCachedCleanBitmap(pageIndex, obj, targetWidthPx)
            if (cached != null && !cached.isRecycled) {
                cleanSnapshot = CleanPageSnapshot(obj, targetWidthPx, cropRect, renderEpoch, cached)
                return@LaunchedEffect
            }
            val rendered = fetchCleanBitmap(pageIndex, obj, targetWidthPx)
            if (rendered != null && !rendered.isRecycled) {
                cleanSnapshot = CleanPageSnapshot(obj, targetWidthPx, cropRect, renderEpoch, rendered)
            }
        }

        val syncCachedClean = activeHiddenObj?.let { getCachedCleanBitmap(pageIndex, it, targetWidthPx) }
        val activeCleanBitmap = activeHiddenObj?.let { obj ->
            syncCachedClean?.takeIf { !it.isRecycled } ?: cleanSnapshot?.takeIf {
                it.objNum == obj && it.widthPx == targetWidthPx && it.cropRect == cropRect && it.renderEpoch == renderEpoch && !it.bitmap.isRecycled
            }?.bitmap
        }
        val isShowingClean = activeHiddenObj != null && activeCleanBitmap != null
        val activeNormal = normalSnapshot?.takeIf {
            it.cropRect == cropRect && it.renderEpoch == renderEpoch && !it.bitmap.isRecycled
        } ?: cachedInitial
        val currentBmp = if (isShowingClean) activeCleanBitmap else activeNormal?.bitmap
        val contentScale = if (isShowingClean || activeNormal?.cropRect == cropRect) {
            ContentScale.FillBounds
        } else {
            ContentScale.Fit
        }
        if (currentBmp != null && !currentBmp.isRecycled) {
            Image(
                bitmap = currentBmp.asImageBitmap(),
                contentDescription = null,
                contentScale = contentScale,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.fillMaxSize(),
            )
        }
        val activeZoomTile = zoomTileSnapshot?.takeIf {
            !isShowingClean &&
                it.revision == pageRevision &&
                it.renderEpoch == renderEpoch &&
                it.cropRect == cropRect &&
                it.layoutWidthPx > 0 &&
                it.layoutHeightPx > 0 &&
                !it.bitmap.isRecycled
        }
        if (activeZoomTile != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val sx = size.width / activeZoomTile.layoutWidthPx.toFloat()
                val sy = size.height / activeZoomTile.layoutHeightPx.toFloat()
                val dstLeft = (activeZoomTile.localRect.left * sx).roundToInt()
                val dstTop = (activeZoomTile.localRect.top * sy).roundToInt()
                val dstRight = (activeZoomTile.localRect.right * sx).roundToInt()
                val dstBottom = (activeZoomTile.localRect.bottom * sy).roundToInt()
                drawImage(
                    image = activeZoomTile.imageBitmap,
                    dstOffset = IntOffset(dstLeft, dstTop),
                    dstSize = IntSize(
                        (dstRight - dstLeft).coerceAtLeast(1),
                        (dstBottom - dstTop).coerceAtLeast(1),
                    ),
                    filterQuality = FilterQuality.Medium,
                )
            }
        }

        val overlayModifier = Modifier
            .fillMaxSize()
            .pointerInput(pageIndex, cropRect) {
                val handleTolDp = 36.dp
                val bulbOffsetDp = 8.dp
                val lineHalfLiftDp = 8.dp

                awaitEachGesture {
                    // Intercept on Initial pass so handles beat detectTapGestures, long-press, scroll, and pager.
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (latestActiveTool != AnnotTool.NONE) return@awaitEachGesture
                    val sel = latestActiveTextSelection ?: return@awaitEachGesture
                    val sh = sel.startHandle ?: return@awaitEachGesture
                    val eh = sel.endHandle ?: return@awaitEachGesture
                    val c = latestCrop
                    val invScale = 1f / viewportZoomProvider().scale.coerceIn(1f, 4f)
                    val handleTolPx = with(density) { handleTolDp.toPx() } * invScale
                    val bulbOffsetPx = with(density) { bulbOffsetDp.toPx() } * invScale
                    val lineHalfLiftPx = with(density) { lineHalfLiftDp.toPx() } * invScale

                    fun anchorPx(p: NormalizedPoint) = Offset(
                        ((p.x - c.left) / c.width) * size.width,
                        ((p.y - c.top) / c.height) * size.height,
                    )

                    fun handleDist(anchor: NormalizedPoint, extendRight: Boolean): Float {
                        val aPx = anchorPx(anchor)
                        val bPx = Offset(
                            aPx.x + if (extendRight) bulbOffsetPx else -bulbOffsetPx,
                            aPx.y + bulbOffsetPx,
                        )
                        return min(
                            hypot(down.position.x - aPx.x, down.position.y - aPx.y),
                            hypot(down.position.x - bPx.x, down.position.y - bPx.y),
                        )
                    }

                    val dStart = handleDist(sh, sel.startHandleExtendRight)
                    val dEnd = handleDist(eh, sel.endHandleExtendRight)
                    val draggingStart = when {
                        dStart <= handleTolPx && dStart <= dEnd -> true
                        dEnd <= handleTolPx -> false
                        else -> return@awaitEachGesture
                    }

                    down.consume()
                    isDraggingSelectionHandle = true
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val startAnchorPx = anchorPx(if (draggingStart) sh else eh)
                    val grabOffsetY = down.position.y - (startAnchorPx.y - lineHalfLiftPx)
                    var cachedBoxes: List<TextHitbox> = emptyList()
                    val isRtlBook = latestReadingDirection == ReadingDirection.RTL
                    val loadJob = scope.launch {
                        cachedBoxes = if (sel.isVisualOnly) {
                            visualBoxesToHitboxes(latestLoadVisualBoxes(pageIndex), isRtlBook)
                        } else {
                            loadHitboxes(pageIndex)
                        }
                    }
                    val fixedIdx = if (draggingStart) sel.endIndex else sel.startIndex

                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) break
                            if (cachedBoxes.isNotEmpty() && fixedIdx >= 0) {
                                val cNow = latestCrop
                                val nx = (cNow.left + (change.position.x / size.width) * cNow.width).coerceIn(0f, 1f)
                                val ny = (cNow.top + ((change.position.y - grabOffsetY) / size.height) * cNow.height).coerceIn(0f, 1f)
                                val movedIdx = findNearestHitboxIndex(cachedBoxes, NormalizedPoint(nx, ny))
                                if (movedIdx >= 0) {
                                    val updated = buildPendingSelection(
                                        pageIndex = pageIndex,
                                        boxes = cachedBoxes,
                                        rawRange = min(fixedIdx, movedIdx)..max(fixedIdx, movedIdx),
                                        isVisualOnly = sel.isVisualOnly,
                                        isRtlBook = isRtlBook,
                                    )
                                    if (updated != null) latestOnTextSelected(updated)
                                }
                            }
                        }
                    } finally {
                        loadJob.cancel()
                        isDraggingSelectionHandle = false
                    }
                }
            }
            .pointerInput(pageIndex, activeTool, cropRect) {
                detectTapGestures(
                    onTap = { offset ->
                        val c = latestCrop
                        val nx = (c.left + (offset.x / size.width.toFloat()) * c.width).coerceIn(0f, 1f)
                        val ny = (c.top + (offset.y / size.height.toFloat()) * c.height).coerceIn(0f, 1f)
                        val pt = NormalizedPoint(nx, ny)
                        when (activeTool) {
                            AnnotTool.STICKY_NOTE -> latestOnTapPlaceNote(pageIndex, pt)
                            AnnotTool.FREE_TEXT -> latestOnTapPlaceFreeText(pageIndex, pt)
                            AnnotTool.ERASER -> {
                                val visW = (latestDims.widthPt * c.width).coerceAtLeast(1f)
                                val visH = (latestDims.heightPt * c.height).coerceAtLeast(1f)
                                val rx = (latestEraserRadius / visW) * c.width
                                val ry = (latestEraserRadius / visH) * c.height
                                latestOnErasePath(pageIndex, listOf(pt), rx, ry)
                            }
                            AnnotTool.NONE -> {
                                if (latestActiveTextSelection != null) {
                                    latestOnDismissSelection()
                                } else {
                                    val invScale = 1f / viewportZoomProvider().scale.coerceIn(1f, 4f)
                                    val badgeSizePx = with(density) { MARKUP_NOTE_BADGE_SIZE_DP.dp.toPx() } * invScale
                                    val badgePadPx = with(density) { MARKUP_NOTE_BADGE_PAD_DP.dp.toPx() } * invScale
                                    val badgeHitPadPx = with(density) { MARKUP_NOTE_BADGE_HIT_PAD_DP.dp.toPx() } * invScale
                                    val isRtl = latestReadingDirection == ReadingDirection.RTL
                                    val badgeHit = latestAnnotations
                                        .filter { !it.isReply && it.type.isTextMarkup && it.contents.isNotBlank() }
                                        .lastOrNull { annot ->
                                            val r = computeMarkupNoteBadgeRect(
                                                annot = annot,
                                                cropRect = c,
                                                canvasW = size.width.toFloat(),
                                                canvasH = size.height.toFloat(),
                                                badgeSizePx = badgeSizePx,
                                                padPx = badgePadPx,
                                                isRtl = isRtl,
                                            )
                                            offset.x in (r.left - badgeHitPadPx)..(r.right + badgeHitPadPx) &&
                                                offset.y in (r.top - badgeHitPadPx)..(r.bottom + badgeHitPadPx)
                                        }
                                    val hit = badgeHit ?: latestAnnotations
                                        .filter { !it.isReply }
                                        .lastOrNull { AnnotationGeometry.pointHitsAnnotation(it, nx, ny) }
                                    if (hit != null) {
                                        latestOnSelectAnnotation(hit)
                                    } else if (latestSelected != null) {
                                        latestOnSelectAnnotation(null)
                                    } else {
                                        latestOnToggleBars()
                                    }
                                }
                            }
                            else -> {
                                // Allow selecting existing annotation quickly even in annotate mode if tapped away
                                val hit = latestAnnotations
                                    .filter { !it.isReply }
                                    .lastOrNull { AnnotationGeometry.pointHitsAnnotation(it, nx, ny) }
                                if (hit != null) latestOnSelectAnnotation(hit)
                                else if (latestSelected != null) latestOnSelectAnnotation(null)
                            }
                        }
                    },
                )
            }
            .then(
                when {
                    // Direct move / resize drag on currently selected annotation (when no drawing tool blocks)
                    selectedOnThisPage != null && activeTool == AnnotTool.NONE && !selectedOnThisPage.type.isTextMarkup -> {
                        Modifier.pointerInput(pageIndex, selectedOnThisPage.objNum, cropRect) {
                            var draggingHandle: ResizeHandle? = null
                            var isMoving = false
                            var lastPt: NormalizedPoint? = null
                            var startSnapshot: PdfAnnotation? = null

                            detectDragGestures(
                                onDragStart = { start ->
                                    val sel = latestSelected ?: return@detectDragGestures
                                    val c = latestCrop
                                    val nx = (c.left + (start.x / size.width) * c.width).coerceIn(0f, 1f)
                                    val ny = (c.top + (start.y / size.height) * c.height).coerceIn(0f, 1f)
                                    val handleTolPx = with(density) { 26.dp.toPx() }

                                    fun toPx(p: NormalizedPoint) = Offset(
                                        ((p.x - c.left) / c.width) * size.width,
                                        ((p.y - c.top) / c.height) * size.height,
                                    )

                                    draggingHandle = when (sel.type) {
                                        AnnotationType.LINE, AnnotationType.ARROW -> {
                                            val ls = sel.lineStart ?: NormalizedPoint(sel.rect.left, sel.rect.top)
                                            val le = sel.lineEnd ?: NormalizedPoint(sel.rect.right, sel.rect.bottom)
                                            when {
                                                hypot(start.x - toPx(ls).x, start.y - toPx(ls).y) <= handleTolPx -> ResizeHandle.LINE_START
                                                hypot(start.x - toPx(le).x, start.y - toPx(le).y) <= handleTolPx -> ResizeHandle.LINE_END
                                                else -> null
                                            }
                                        }
                                        AnnotationType.STICKY_NOTE -> null
                                        else -> {
                                            val r = sel.rect
                                            val tl = toPx(NormalizedPoint(r.left, r.top))
                                            val tr = toPx(NormalizedPoint(r.right, r.top))
                                            val bl = toPx(NormalizedPoint(r.left, r.bottom))
                                            val br = toPx(NormalizedPoint(r.right, r.bottom))
                                            when {
                                                hypot(start.x - tl.x, start.y - tl.y) <= handleTolPx -> ResizeHandle.TOP_LEFT
                                                hypot(start.x - tr.x, start.y - tr.y) <= handleTolPx -> ResizeHandle.TOP_RIGHT
                                                hypot(start.x - bl.x, start.y - bl.y) <= handleTolPx -> ResizeHandle.BOTTOM_LEFT
                                                hypot(start.x - br.x, start.y - br.y) <= handleTolPx -> ResizeHandle.BOTTOM_RIGHT
                                                else -> null
                                            }
                                        }
                                    }
                                    if (draggingHandle != null || AnnotationGeometry.pointHitsAnnotation(sel, nx, ny, slop = 0.03f)) {
                                        startSnapshot = sel
                                        isMoving = draggingHandle == null
                                        lastPt = NormalizedPoint(nx, ny)
                                        draftRect = sel.rect
                                        draftLineStart = sel.lineStart ?: NormalizedPoint(sel.rect.left, sel.rect.top)
                                        draftLineEnd = sel.lineEnd ?: NormalizedPoint(sel.rect.right, sel.rect.bottom)
                                        draftStrokes = sel.inkStrokes.takeIf { it.isNotEmpty() }
                                        latestOnStartDraggingAnnot(sel.objNum)
                                    } else {
                                        startSnapshot = null
                                    }
                                },
                                onDrag = { change, _ ->
                                    val snap = startSnapshot ?: return@detectDragGestures
                                    val prev = lastPt ?: return@detectDragGestures
                                    change.consume()
                                    val c = latestCrop
                                    val nx = (c.left + (change.position.x / size.width) * c.width).coerceIn(0f, 1f)
                                    val ny = (c.top + (change.position.y / size.height) * c.height).coerceIn(0f, 1f)
                                    val dx = nx - prev.x
                                    val dy = ny - prev.y
                                    lastPt = NormalizedPoint(nx, ny)

                                    val handle = draggingHandle
                                    if (handle != null) {
                                        when (snap.type) {
                                            AnnotationType.LINE, AnnotationType.ARROW -> {
                                                if (handle == ResizeHandle.LINE_START) {
                                                    draftLineStart = NormalizedPoint(nx, ny)
                                                } else if (handle == ResizeHandle.LINE_END) {
                                                    draftLineEnd = NormalizedPoint(nx, ny)
                                                }
                                                val s0 = draftLineStart ?: NormalizedPoint(snap.rect.left, snap.rect.top)
                                                val s1 = draftLineEnd ?: NormalizedPoint(snap.rect.right, snap.rect.bottom)
                                                draftRect = NormalizedRect(min(s0.x, s1.x), min(s0.y, s1.y), max(s0.x, s1.x), max(s0.y, s1.y))
                                            }
                                            AnnotationType.INK, AnnotationType.INK_HIGHLIGHT -> {
                                                val curRect = draftRect ?: snap.rect
                                                val nextRect = AnnotationGeometry.resizeRect(curRect, handle, nx, ny)
                                                draftStrokes?.let { st ->
                                                    draftStrokes = AnnotationGeometry.resizeStrokes(st, curRect, nextRect)
                                                }
                                                draftRect = nextRect
                                            }
                                            else -> {
                                                val curRect = draftRect ?: snap.rect
                                                draftRect = AnnotationGeometry.resizeRect(curRect, handle, nx, ny)
                                            }
                                        }
                                    } else if (isMoving) {
                                        when (snap.type) {
                                            AnnotationType.LINE, AnnotationType.ARROW -> {
                                                val s0 = draftLineStart ?: NormalizedPoint(snap.rect.left, snap.rect.top)
                                                val s1 = draftLineEnd ?: NormalizedPoint(snap.rect.right, snap.rect.bottom)
                                                val (n0, n1) = AnnotationGeometry.moveLine(s0, s1, dx, dy)
                                                draftLineStart = n0
                                                draftLineEnd = n1
                                                draftRect = NormalizedRect(min(n0.x, n1.x), min(n0.y, n1.y), max(n0.x, n1.x), max(n0.y, n1.y))
                                            }
                                            AnnotationType.INK, AnnotationType.INK_HIGHLIGHT -> {
                                                val curRect = draftRect ?: snap.rect
                                                draftRect = AnnotationGeometry.moveRect(curRect, dx, dy)
                                                draftStrokes?.let { st ->
                                                    draftStrokes = AnnotationGeometry.moveStrokes(st, dx, dy)
                                                }
                                            }
                                            else -> {
                                                val curRect = draftRect ?: snap.rect
                                                draftRect = AnnotationGeometry.moveRect(curRect, dx, dy)
                                            }
                                        }
                                    }
                                },
                                onDragEnd = {
                                    val snap = startSnapshot
                                    val finalRect = draftRect
                                    val finalLs = draftLineStart
                                    val finalLe = draftLineEnd
                                    val finalStrokes = draftStrokes
                                    startSnapshot = null
                                    draggingHandle = null
                                    isMoving = false
                                    lastPt = null
                                    if (snap != null && finalRect != null) {
                                        val commitLs = if (snap.type.isLineLike) finalLs else null
                                        val commitLe = if (snap.type.isLineLike) finalLe else null
                                        val commitStrokes = if (snap.type == AnnotationType.INK || snap.type == AnnotationType.INK_HIGHLIGHT) finalStrokes else null
                                        latestOnCommitMoveResize(snap, finalRect, commitLs, commitLe, commitStrokes)
                                    }
                                    draftRect = null
                                    draftLineStart = null
                                    draftLineEnd = null
                                    draftStrokes = null
                                },
                                onDragCancel = {
                                    startSnapshot = null
                                    draggingHandle = null
                                    isMoving = false
                                    lastPt = null
                                    draftRect = null
                                    draftLineStart = null
                                    draftLineEnd = null
                                    draftStrokes = null
                                },
                            )
                        }
                    }
                    activeTool == AnnotTool.INK || activeTool == AnnotTool.INK_HIGHLIGHT -> {
                        Modifier.pointerInput(pageIndex, activeTool, cropRect) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val c = latestCrop
                                    liveInkPoints.clear()
                                    liveInkPoints.add(
                                        NormalizedPoint(
                                            (c.left + (start.x / size.width) * c.width).coerceIn(0f, 1f),
                                            (c.top + (start.y / size.height) * c.height).coerceIn(0f, 1f),
                                        ),
                                    )
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val c = latestCrop
                                    val p = change.position
                                    val next = NormalizedPoint(
                                        (c.left + (p.x / size.width) * c.width).coerceIn(0f, 1f),
                                        (c.top + (p.y / size.height) * c.height).coerceIn(0f, 1f),
                                    )
                                    val prev = liveInkPoints.lastOrNull()
                                    if (prev == null || hypot(next.x - prev.x, next.y - prev.y) > 0.002f) {
                                        liveInkPoints.add(next)
                                    }
                                },
                                onDragEnd = {
                                    val rawPts = liveInkPoints.toList()
                                    if (!latestTwoFingerPaging && rawPts.isNotEmpty()) {
                                        val pts = if (latestActiveTool == AnnotTool.INK_HIGHLIGHT && latestStraightenHighlighter) {
                                            AnnotationGeometry.straightenIfNearLine(
                                                points = rawPts,
                                                widthPt = latestDims.widthPt,
                                                heightPt = latestDims.heightPt,
                                            )
                                        } else {
                                            rawPts
                                        }
                                        val minX = pts.minOf { it.x }
                                        val maxX = pts.maxOf { it.x }
                                        val minY = pts.minOf { it.y }
                                        val maxY = pts.maxOf { it.y }
                                        latestOnCommitInk(pageIndex, pts, NormalizedRect(minX, minY, maxX, maxY))
                                    }
                                    liveInkPoints.clear()
                                },
                                onDragCancel = { liveInkPoints.clear() },
                            )
                        }
                    }
                    activeTool.isShape -> {
                        Modifier.pointerInput(pageIndex, activeTool, cropRect) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val c = latestCrop
                                    val pt = NormalizedPoint(
                                        (c.left + (start.x / size.width) * c.width).coerceIn(0f, 1f),
                                        (c.top + (start.y / size.height) * c.height).coerceIn(0f, 1f),
                                    )
                                    liveShapeStart = pt
                                    liveShapeEnd = pt
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val c = latestCrop
                                    val p = change.position
                                    liveShapeEnd = NormalizedPoint(
                                        (c.left + (p.x / size.width) * c.width).coerceIn(0f, 1f),
                                        (c.top + (p.y / size.height) * c.height).coerceIn(0f, 1f),
                                    )
                                },
                                onDragEnd = {
                                    val s = liveShapeStart
                                    val e = liveShapeEnd
                                    val type = activeTool.toAnnotationType()
                                    if (!latestTwoFingerPaging && s != null && e != null && type != null && hypot(e.x - s.x, e.y - s.y) > 0.01f) {
                                        val bounds = NormalizedRect(min(s.x, e.x), min(s.y, e.y), max(s.x, e.x), max(s.y, e.y))
                                        if (type.isLineLike) {
                                            latestOnCommitShape(pageIndex, type, bounds, s, e)
                                        } else {
                                            latestOnCommitShape(pageIndex, type, bounds, null, null)
                                        }
                                    }
                                    liveShapeStart = null
                                    liveShapeEnd = null
                                },
                                onDragCancel = {
                                    liveShapeStart = null
                                    liveShapeEnd = null
                                },
                            )
                        }
                    }
                    activeTool == AnnotTool.ERASER -> {
                        Modifier.pointerInput(pageIndex, cropRect) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val c = latestCrop
                                    liveEraserPoints.clear()
                                    liveEraserPoints.add(
                                        NormalizedPoint(
                                            (c.left + (start.x / size.width) * c.width).coerceIn(0f, 1f),
                                            (c.top + (start.y / size.height) * c.height).coerceIn(0f, 1f),
                                        ),
                                    )
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val c = latestCrop
                                    val p = change.position
                                    liveEraserPoints.add(
                                        NormalizedPoint(
                                            (c.left + (p.x / size.width) * c.width).coerceIn(0f, 1f),
                                            (c.top + (p.y / size.height) * c.height).coerceIn(0f, 1f),
                                        ),
                                    )
                                },
                                onDragEnd = {
                                    val pts = liveEraserPoints.toList()
                                    liveEraserPoints.clear()
                                    if (!latestTwoFingerPaging && pts.isNotEmpty()) {
                                        val c = latestCrop
                                        val visW = (latestDims.widthPt * c.width).coerceAtLeast(1f)
                                        val visH = (latestDims.heightPt * c.height).coerceAtLeast(1f)
                                        val rx = (latestEraserRadius / visW) * c.width
                                        val ry = (latestEraserRadius / visH) * c.height
                                        latestOnErasePath(pageIndex, pts, rx, ry)
                                    }
                                },
                                onDragCancel = { liveEraserPoints.clear() },
                            )
                        }
                    }
                    activeTool == AnnotTool.NONE && selectedOnThisPage == null -> {
                        Modifier.pointerInput(pageIndex, cropRect) {
                            var startIdx = -1
                            var currentRange: IntRange? = null
                            var cachedBoxes: List<TextHitbox> = emptyList()
                            var cachedVisualOnly = false
                            var cachedRtlBook = false
                            var loadJob: kotlinx.coroutines.Job? = null
                            var isPressing = false
                            var isCanceled = false
                            var activeGestureId = 0
                            var lastDragPt: NormalizedPoint? = null

                            detectDragGesturesAfterLongPress(
                                onDragStart = { offset ->
                                    val c = latestCrop
                                    val nx = (c.left + (offset.x / size.width) * c.width).coerceIn(0f, 1f)
                                    val ny = (c.top + (offset.y / size.height) * c.height).coerceIn(0f, 1f)
                                    val startPt = NormalizedPoint(nx, ny)
                                    val gestureId = ++activeGestureId
                                    isPressing = true
                                    isCanceled = false
                                    currentRange = null
                                    startIdx = -1
                                    lastDragPt = null
                                    cachedBoxes = emptyList()
                                    cachedVisualOnly = false
                                    cachedRtlBook = latestReadingDirection == ReadingDirection.RTL
                                    dragPreviewRects = emptyList()
                                    loadJob?.cancel()
                                    loadJob = scope.launch {
                                        val nativeBoxes = loadHitboxes(pageIndex)
                                        val hasExtractable = nativeBoxes.any { b -> b.text.any { ch -> !ch.isWhitespace() } }
                                        val loadedBoxes: List<TextHitbox>
                                        val loadedVisualOnly: Boolean
                                        if (hasExtractable) {
                                            loadedBoxes = nativeBoxes
                                            loadedVisualOnly = false
                                        } else {
                                            val visualBoxes = latestLoadVisualBoxes(pageIndex)
                                            loadedVisualOnly = visualBoxes.isNotEmpty()
                                            loadedBoxes = if (loadedVisualOnly) {
                                                visualBoxesToHitboxes(visualBoxes, cachedRtlBook)
                                            } else {
                                                emptyList()
                                            }
                                        }
                                        // Keep loading through onDragEnd so first-time uncached long-presses still select.
                                        if (gestureId != activeGestureId || isCanceled || loadedBoxes.isEmpty()) {
                                            return@launch
                                        }
                                        cachedBoxes = loadedBoxes
                                        cachedVisualOnly = loadedVisualOnly
                                        val hitIdx = findNearestHitboxIndex(loadedBoxes, startPt)
                                        if (hitIdx >= 0) {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            startIdx = hitIdx
                                            val dragPt = lastDragPt
                                            val initialRange = if (dragPt != null) {
                                                val endIdx = findNearestHitboxIndex(loadedBoxes, dragPt)
                                                if (endIdx >= 0) min(hitIdx, endIdx)..max(hitIdx, endIdx)
                                                else expandToWord(loadedBoxes, hitIdx, loadedVisualOnly)
                                            } else {
                                                expandToWord(loadedBoxes, hitIdx, loadedVisualOnly)
                                            }
                                            currentRange = initialRange
                                            if (isPressing) {
                                                dragPreviewRects = mergeHitboxesToLines(
                                                    loadedBoxes.slice(initialRange),
                                                    isVisualOnly = loadedVisualOnly,
                                                ).first
                                            }
                                        }
                                    }
                                },
                                onDrag = { change, _ ->
                                    if (!isPressing) return@detectDragGesturesAfterLongPress
                                    change.consume()
                                    val c = latestCrop
                                    val cur = change.position
                                    val ex = (c.left + (cur.x / size.width) * c.width).coerceIn(0f, 1f)
                                    val ey = (c.top + (cur.y / size.height) * c.height).coerceIn(0f, 1f)
                                    val dragPt = NormalizedPoint(ex, ey)
                                    lastDragPt = dragPt
                                    if (cachedBoxes.isEmpty() || startIdx < 0) return@detectDragGesturesAfterLongPress
                                    val endIdx = findNearestHitboxIndex(cachedBoxes, dragPt)
                                    if (endIdx >= 0) {
                                        val range = min(startIdx, endIdx)..max(startIdx, endIdx)
                                        currentRange = range
                                        dragPreviewRects = mergeHitboxesToLines(
                                            cachedBoxes.slice(range),
                                            isVisualOnly = cachedVisualOnly,
                                        ).first
                                    }
                                },
                                onDragEnd = {
                                    isPressing = false
                                    val gestureId = activeGestureId
                                    val pendingLoad = loadJob
                                    loadJob = null
                                    scope.launch {
                                        pendingLoad?.join()
                                        if (gestureId != activeGestureId || isCanceled) return@launch
                                        val range = currentRange
                                        val boxes = cachedBoxes
                                        val isVisual = cachedVisualOnly
                                        val isRtl = cachedRtlBook
                                        currentRange = null
                                        startIdx = -1
                                        lastDragPt = null
                                        if (range != null && boxes.isNotEmpty()) {
                                            buildPendingSelection(
                                                pageIndex = pageIndex,
                                                boxes = boxes,
                                                rawRange = range,
                                                isVisualOnly = isVisual,
                                                isRtlBook = isRtl,
                                            )?.let { sel ->
                                                latestOnTextSelected(sel)
                                            }
                                        }
                                        dragPreviewRects = emptyList()
                                    }
                                },
                                onDragCancel = {
                                    isPressing = false
                                    isCanceled = true
                                    activeGestureId++
                                    loadJob?.cancel()
                                    loadJob = null
                                    currentRange = null
                                    startIdx = -1
                                    lastDragPt = null
                                    cachedBoxes = emptyList()
                                    cachedVisualOnly = false
                                    dragPreviewRects = emptyList()
                                },
                            )
                        }
                    }
                    else -> Modifier
                },
            )

        Canvas(modifier = overlayModifier) {
            val w = size.width
            val h = size.height
            val visibleWidthPt = (dims.widthPt * cropRect.width).coerceAtLeast(1f)
            val ptToPx = w / visibleWidthPt

            fun toCanvas(nx: Float, ny: Float): Offset = Offset(
                x = ((nx - cropRect.left) / cropRect.width) * w,
                y = ((ny - cropRect.top) / cropRect.height) * h,
            )

            // Optimistic overlays for newly added or pending moved/edited annotations (zero flicker / zero blink).
            unrenderedOverlays.forEach { overlay ->
                val isReplace = overlay.replacesObjNum != null
                if (!isReplace || (isShowingClean && overlay.replacesObjNum == activeHiddenObj && inlineEditAnnotObjNum != overlay.replacesObjNum)) {
                    drawAnnotationVector(
                        annot = overlay.annotation,
                        toCanvas = ::toCanvas,
                        ptToPx = ptToPx,
                        textMeasurer = textMeasurer,
                        textLayoutCache = freeTextLayoutCache,
                        strokePath = reusableStrokePath,
                    )
                }
            }

            // Note badges on upper side of text-markup annotations that have a comment.
            val noteInvScale = 1f / viewportZoomProvider().scale.coerceIn(1f, 4f)
            val noteBadgeSizePx = MARKUP_NOTE_BADGE_SIZE_DP.dp.toPx() * noteInvScale
            val noteBadgePadPx = MARKUP_NOTE_BADGE_PAD_DP.dp.toPx() * noteInvScale
            val isRtlBook = latestReadingDirection == ReadingDirection.RTL
            annotations.forEach { annot ->
                if (!annot.isReply && annot.type.isTextMarkup && annot.contents.isNotBlank()) {
                    val r = computeMarkupNoteBadgeRect(
                        annot = annot,
                        cropRect = cropRect,
                        canvasW = w,
                        canvasH = h,
                        badgeSizePx = noteBadgeSizePx,
                        padPx = noteBadgePadPx,
                        isRtl = isRtlBook,
                    )
                    drawMarkupNoteBadge(r, noteInvScale, handleFill)
                }
            }

            // Persistent highlight + draggable handles while text is selected
            val selectionRects = activeTextSelection?.quadRects.orEmpty().ifEmpty { dragPreviewRects }
            if (selectionRects.isNotEmpty()) {
                selectionRects.forEach { r ->
                    val tl = toCanvas(r.left, r.top)
                    val br = toCanvas(r.right, r.bottom)
                    drawRect(
                        color = primaryColor.copy(alpha = 0.28f),
                        topLeft = tl,
                        size = Size((br.x - tl.x).coerceAtLeast(1f), (br.y - tl.y).coerceAtLeast(1f)),
                    )
                }
            }
            if (activeTool == AnnotTool.NONE && activeTextSelection != null) {
                val invScale = 1f / viewportZoomProvider().scale.coerceIn(1f, 4f)
                val handleSize = 16.dp.toPx() * invScale
                val cornerR = CornerRadius(handleSize * 0.5f, handleSize * 0.5f)
                val caretW = 2.dp.toPx() * invScale
                val haloStroke = Stroke(width = 2.5.dp.toPx() * invScale, join = StrokeJoin.Round)

                fun drawTeardropHandle(hp: NormalizedPoint, topY: Float?, extendRight: Boolean) {
                    val anchor = toCanvas(hp.x, hp.y)
                    if (topY != null) {
                        val topPx = toCanvas(hp.x, topY).y
                        drawLine(
                            color = primaryColor,
                            start = Offset(anchor.x, topPx),
                            end = Offset(anchor.x, anchor.y),
                            strokeWidth = caretW,
                            cap = StrokeCap.Butt,
                        )
                    }
                    reusableHandlePath.reset()
                    val roundRect = if (extendRight) {
                        RoundRect(
                            left = anchor.x,
                            top = anchor.y,
                            right = anchor.x + handleSize,
                            bottom = anchor.y + handleSize,
                            topLeftCornerRadius = CornerRadius.Zero,
                            topRightCornerRadius = cornerR,
                            bottomRightCornerRadius = cornerR,
                            bottomLeftCornerRadius = cornerR,
                        )
                    } else {
                        RoundRect(
                            left = anchor.x - handleSize,
                            top = anchor.y,
                            right = anchor.x,
                            bottom = anchor.y + handleSize,
                            topLeftCornerRadius = cornerR,
                            topRightCornerRadius = CornerRadius.Zero,
                            bottomRightCornerRadius = cornerR,
                            bottomLeftCornerRadius = cornerR,
                        )
                    }
                    reusableHandlePath.addRoundRect(roundRect)
                    drawPath(path = reusableHandlePath, color = handleFill, style = haloStroke)
                    drawPath(path = reusableHandlePath, color = primaryColor)
                }

                activeTextSelection.startHandle?.let { hp ->
                    drawTeardropHandle(hp, activeTextSelection.startHandleTopY, activeTextSelection.startHandleExtendRight)
                }
                activeTextSelection.endHandle?.let { hp ->
                    drawTeardropHandle(hp, activeTextSelection.endHandleTopY, activeTextSelection.endHandleExtendRight)
                }
            }

            // Live smooth quadratic Bezier preview for Ink / freehand highlighter
            if (liveInkPoints.isNotEmpty()) {
                val isHl = activeTool == AnnotTool.INK_HIGHLIGHT
                val strokeColor = Color(activeStyle.colorRgb or 0xFF000000.toInt())
                    .copy(alpha = if (isHl) 1f else activeStyle.opacity.coerceIn(0.1f, 1f))
                drawSmoothStroke(
                    points = liveInkPoints,
                    toCanvas = ::toCanvas,
                    path = reusableStrokePath,
                    color = strokeColor,
                    strokeWidthPx = (activeStyle.borderWidth * ptToPx).coerceAtLeast(2f),
                    blendMode = if (isHl) BlendMode.Darken else BlendMode.SrcOver,
                )
            }

            // Live shape preview
            val ls = liveShapeStart
            val le = liveShapeEnd
            if (ls != null && le != null && activeTool.isShape) {
                val sPx = toCanvas(ls.x, ls.y)
                val ePx = toCanvas(le.x, le.y)
                val sc = Color(activeStyle.colorRgb or 0xFF000000.toInt()).copy(alpha = activeStyle.opacity)
                val fc = activeStyle.fillColorRgb?.let { Color(it or 0xFF000000.toInt()).copy(alpha = activeStyle.opacity) }
                val lwPx = (activeStyle.borderWidth * ptToPx).coerceAtLeast(1.5f)
                when (activeTool) {
                    AnnotTool.SQUARE -> {
                        val tl = Offset(min(sPx.x, ePx.x), min(sPx.y, ePx.y))
                        val sz = Size(abs(ePx.x - sPx.x), abs(ePx.y - sPx.y))
                        if (fc != null) drawRect(fc, tl, sz)
                        drawRect(sc, tl, sz, style = Stroke(width = lwPx))
                    }
                    AnnotTool.CIRCLE -> {
                        val tl = Offset(min(sPx.x, ePx.x), min(sPx.y, ePx.y))
                        val sz = Size(abs(ePx.x - sPx.x), abs(ePx.y - sPx.y))
                        if (fc != null) drawOval(fc, tl, sz)
                        drawOval(sc, tl, sz, style = Stroke(width = lwPx))
                    }
                    AnnotTool.LINE -> drawLine(sc, sPx, ePx, strokeWidth = lwPx, cap = StrokeCap.Round)
                    AnnotTool.ARROW -> drawArrow(sc, sPx, ePx, lwPx, ptToPx)
                    else -> Unit
                }
            }

            // Live eraser trail and reticle
            if (activeTool == AnnotTool.ERASER && liveEraserPoints.isNotEmpty()) {
                val rPx = (eraserRadiusPt * ptToPx).coerceAtLeast(10f)
                if (liveEraserPoints.size >= 2) {
                    drawSmoothStroke(
                        points = liveEraserPoints,
                        toCanvas = ::toCanvas,
                        path = reusableStrokePath,
                        color = eraserTrailColor,
                        strokeWidthPx = rPx * 1.8f,
                        blendMode = BlendMode.SrcOver,
                    )
                }
                val lastEraser = liveEraserPoints.last()
                val center = toCanvas(lastEraser.x, lastEraser.y)
                drawCircle(color = primaryColor.copy(alpha = 0.16f), radius = rPx, center = center)
                drawCircle(color = primaryColor, radius = rPx, center = center, style = Stroke(width = 2.dp.toPx()))
            }

            // Live move/resize preview + selection handles for selectedAnnotation
            selectedOnThisPage?.let { sel ->
                val matchingPending = pendingReplaceOverlay?.takeIf { it.replacesObjNum == sel.objNum }
                val activeRect = draftRect ?: matchingPending?.annotation?.rect ?: sel.rect
                val activeLineStart = draftLineStart ?: matchingPending?.annotation?.lineStart ?: sel.lineStart
                val activeLineEnd = draftLineEnd ?: matchingPending?.annotation?.lineEnd ?: sel.lineEnd
                // Only draw the solid moving preview when the clean bitmap (without the old annot) is actually displayed.
                val isActivelyDragging = hiddenAnnotObjNum == sel.objNum && inlineEditAnnotObjNum != sel.objNum
                val drawMovedSolid = isActivelyDragging && isShowingClean && activeHiddenObj == sel.objNum && matchingPending == null

                if (drawMovedSolid) {
                    val movedPreview = sel.copy(
                        rect = activeRect,
                        lineStart = activeLineStart,
                        lineEnd = activeLineEnd,
                        inkStrokes = draftStrokes ?: sel.inkStrokes,
                    )
                    drawAnnotationVector(
                        annot = movedPreview,
                        toCanvas = ::toCanvas,
                        ptToPx = ptToPx,
                        textMeasurer = textMeasurer,
                        textLayoutCache = freeTextLayoutCache,
                        strokePath = reusableStrokePath,
                    )
                }

                // Draw selection frame & resize handles (unless inline editing FreeText)
                if (inlineEditAnnotObjNum != sel.objNum) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    if (sel.type.isLineLike) {
                        val ls0 = activeLineStart ?: NormalizedPoint(sel.rect.left, sel.rect.top)
                        val le0 = activeLineEnd ?: NormalizedPoint(sel.rect.right, sel.rect.bottom)
                        val p0 = toCanvas(ls0.x, ls0.y)
                        val p1 = toCanvas(le0.x, le0.y)
                        drawLine(primaryColor.copy(alpha = 0.7f), p0, p1, strokeWidth = 1.5.dp.toPx(), pathEffect = dash)
                        listOf(p0, p1).forEach { pt ->
                            drawCircle(handleFill, radius = 7.dp.toPx(), center = pt)
                            drawCircle(primaryColor, radius = 7.dp.toPx(), center = pt, style = Stroke(width = 2.dp.toPx()))
                        }
                    } else {
                        val tl = toCanvas(activeRect.left, activeRect.top)
                        val br = toCanvas(activeRect.right, activeRect.bottom)
                        val boxTl = Offset(tl.x - 4.dp.toPx(), tl.y - 4.dp.toPx())
                        val boxSz = Size((br.x - tl.x).coerceAtLeast(8f) + 8.dp.toPx(), (br.y - tl.y).coerceAtLeast(8f) + 8.dp.toPx())
                        drawRect(primaryColor, boxTl, boxSz, style = Stroke(width = 1.5.dp.toPx(), pathEffect = dash))
                        if (!sel.type.isTextMarkup && sel.type != AnnotationType.STICKY_NOTE && activeTool == AnnotTool.NONE) {
                            val corners = listOf(
                                boxTl,
                                Offset(boxTl.x + boxSz.width, boxTl.y),
                                Offset(boxTl.x, boxTl.y + boxSz.height),
                                Offset(boxTl.x + boxSz.width, boxTl.y + boxSz.height),
                            )
                            corners.forEach { c ->
                                drawCircle(handleFill, radius = 6.5.dp.toPx(), center = c)
                                drawCircle(primaryColor, radius = 6.5.dp.toPx(), center = c, style = Stroke(width = 2.dp.toPx()))
                            }
                        }
                    }
                }
            }
        }

        // Floating markup/action popup positioned directly above the selected text (hidden while dragging handles)
        if (!isDraggingSelectionHandle) {
            activeTextSelection?.let { sel ->
                val b = sel.bounds
                val anchorL = ((b.left - cropRect.left) / cropRect.width).coerceIn(0f, 1f)
                val anchorR = ((b.right - cropRect.left) / cropRect.width).coerceIn(0f, 1f)
                val anchorT = ((b.top - cropRect.top) / cropRect.height).coerceIn(0f, 1f)
                val anchorB = ((b.bottom - cropRect.top) / cropRect.height).coerceIn(0f, 1f)
                TextSelectionActionPopup(
                    anchorLeftNorm = anchorL,
                    anchorTopNorm = anchorT,
                    anchorRightNorm = anchorR,
                    anchorBottomNorm = anchorB,
                    onApplyMarkup = { type -> onApplySelectionMarkup(sel, type) },
                    onCopy = { onCopySelection(sel) },
                    onShare = { onShareSelection(sel) },
                    onDismiss = onDismissSelection,
                    showCopyAction = true,
                    showShareAction = !sel.isVisualOnly,
                    isExtractingText = isExtractingSelectionText,
                )
            }
        }
    }
}

private const val MARKUP_NOTE_BADGE_SIZE_DP = 10f
private const val MARKUP_NOTE_BADGE_PAD_DP = 2f
private const val MARKUP_NOTE_BADGE_HIT_PAD_DP = 10f

private fun computeMarkupNoteBadgeRect(
    annot: PdfAnnotation,
    cropRect: NormalizedRect,
    canvasW: Float,
    canvasH: Float,
    badgeSizePx: Float,
    padPx: Float,
    isRtl: Boolean,
): Rect {
    val quads = annot.quadRects.ifEmpty { listOf(annot.rect) }
    val firstRect = quads.minByOrNull { it.top } ?: annot.rect
    val anchorNormX = if (isRtl) firstRect.right else firstRect.left
    val anchorX = ((anchorNormX - cropRect.left) / cropRect.width) * canvasW
    val anchorY = ((firstRect.top - cropRect.top) / cropRect.height) * canvasH
    val rawLeft = anchorX - badgeSizePx * 0.5f
    val rawTop = anchorY - badgeSizePx * 0.55f
    val maxLeft = (canvasW - badgeSizePx - padPx).coerceAtLeast(padPx)
    val maxTop = (canvasH - badgeSizePx - padPx).coerceAtLeast(padPx)
    val left = rawLeft.coerceIn(padPx, maxLeft)
    val top = rawTop.coerceIn(padPx, maxTop)
    return Rect(left, top, left + badgeSizePx, top + badgeSizePx)
}

private fun DrawScope.drawMarkupNoteBadge(rect: Rect, invScale: Float, haloColor: Color) {
    val cr = CornerRadius(2.5.dp.toPx() * invScale, 2.5.dp.toPx() * invScale)
    val borderColor = Color(0xFF92400E)
    val fillColor = Color(0xFFFDE68A)
    val lineStroke = 0.9.dp.toPx() * invScale
    val topLeft = Offset(rect.left, rect.top)
    val size = Size(rect.width, rect.height)
    drawRoundRect(
        color = haloColor,
        topLeft = topLeft,
        size = size,
        cornerRadius = cr,
        style = Stroke(width = 1.2.dp.toPx() * invScale),
    )
    drawRoundRect(
        color = fillColor,
        topLeft = topLeft,
        size = size,
        cornerRadius = cr,
    )
    drawRoundRect(
        color = borderColor,
        topLeft = topLeft,
        size = size,
        cornerRadius = cr,
        style = Stroke(width = 0.85.dp.toPx() * invScale),
    )
    val padX = rect.width * 0.23f
    val y1 = rect.top + rect.height * 0.37f
    val y2 = rect.top + rect.height * 0.65f
    drawLine(
        color = borderColor,
        start = Offset(rect.left + padX, y1),
        end = Offset(rect.right - padX, y1),
        strokeWidth = lineStroke,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = borderColor,
        start = Offset(rect.left + padX, y2),
        end = Offset(rect.right - padX - rect.width * 0.14f, y2),
        strokeWidth = lineStroke,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawAnnotationVector(
    annot: PdfAnnotation,
    toCanvas: (Float, Float) -> Offset,
    ptToPx: Float,
    textMeasurer: TextMeasurer,
    textLayoutCache: MutableMap<String, TextLayoutResult>,
    strokePath: Path,
) {
    val sc = Color(annot.colorRgb or 0xFF000000.toInt())
        .copy(alpha = if (annot.type.isHighlighter) 1f else annot.opacity.coerceIn(0.05f, 1f))
    val fc = annot.fillColorRgb?.let { Color(it or 0xFF000000.toInt()).copy(alpha = annot.opacity.coerceIn(0.05f, 1f)) }
    val lwPx = (annot.borderWidth * ptToPx).coerceAtLeast(1.5f)
    when (annot.type) {
        AnnotationType.HIGHLIGHT -> {
            val quads = annot.quadRects.ifEmpty { listOf(annot.rect) }
            quads.forEach { r ->
                val tl = toCanvas(r.left, r.top)
                val br = toCanvas(r.right, r.bottom)
                drawRect(
                    color = sc,
                    topLeft = tl,
                    size = Size((br.x - tl.x).coerceAtLeast(1f), (br.y - tl.y).coerceAtLeast(1f)),
                    blendMode = BlendMode.Darken,
                )
            }
        }
        AnnotationType.UNDERLINE -> {
            val quads = annot.quadRects.ifEmpty { listOf(annot.rect) }
            quads.forEach { r ->
                val tl = toCanvas(r.left, r.top)
                val br = toCanvas(r.right, r.bottom)
                val rh = (br.y - tl.y).coerceAtLeast(1f)
                val y = br.y - rh * 0.1f
                drawLine(sc, Offset(tl.x, y), Offset(br.x, y), strokeWidth = (rh * 0.08f).coerceIn(2f, 6f), cap = StrokeCap.Round)
            }
        }
        AnnotationType.STRIKEOUT -> {
            val quads = annot.quadRects.ifEmpty { listOf(annot.rect) }
            quads.forEach { r ->
                val tl = toCanvas(r.left, r.top)
                val br = toCanvas(r.right, r.bottom)
                val rh = (br.y - tl.y).coerceAtLeast(1f)
                val y = tl.y + rh * 0.52f
                drawLine(sc, Offset(tl.x, y), Offset(br.x, y), strokeWidth = (rh * 0.08f).coerceIn(2f, 6f), cap = StrokeCap.Round)
            }
        }
        AnnotationType.SQUIGGLY -> {
            val quads = annot.quadRects.ifEmpty { listOf(annot.rect) }
            quads.forEach { r ->
                val tl = toCanvas(r.left, r.top)
                val br = toCanvas(r.right, r.bottom)
                val rh = (br.y - tl.y).coerceAtLeast(1f)
                drawSquigglyWave(tl.x, br.x, br.y - rh * 0.08f, sc, rh)
            }
        }
        AnnotationType.SQUARE, AnnotationType.CIRCLE -> {
            val tl = toCanvas(annot.rect.left, annot.rect.top)
            val br = toCanvas(annot.rect.right, annot.rect.bottom)
            val sz = Size((br.x - tl.x).coerceAtLeast(1f), (br.y - tl.y).coerceAtLeast(1f))
            val drawBody: DrawScope.() -> Unit = {
                if (annot.type == AnnotationType.SQUARE) {
                    if (fc != null) drawRect(fc, tl, sz)
                    drawRect(sc, tl, sz, style = Stroke(width = lwPx))
                } else {
                    if (fc != null) drawOval(fc, tl, sz)
                    drawOval(sc, tl, sz, style = Stroke(width = lwPx))
                }
            }
            if (annot.eraseMaskStrokes.isEmpty()) {
                drawBody()
            } else {
                val pad = lwPx + 2f
                val layerRect = Rect(tl.x - pad, tl.y - pad, br.x + pad, br.y + pad)
                val canvas = drawContext.canvas
                canvas.saveLayer(layerRect, Paint())
                drawBody()
                annot.eraseMaskStrokes.forEach { mask ->
                    val maskWidthPx = (mask.radiusX * sz.width + mask.radiusY * sz.height).coerceAtLeast(2f)
                    drawSmoothStroke(
                        points = mask.points,
                        toCanvas = { u, v -> Offset(tl.x + u * sz.width, tl.y + v * sz.height) },
                        path = strokePath,
                        color = Color.Black,
                        strokeWidthPx = maskWidthPx,
                        blendMode = BlendMode.Clear,
                    )
                }
                canvas.restore()
            }
        }
        AnnotationType.LINE, AnnotationType.ARROW -> {
            val ls = annot.lineStart ?: NormalizedPoint(annot.rect.left, annot.rect.top)
            val le = annot.lineEnd ?: NormalizedPoint(annot.rect.right, annot.rect.bottom)
            val p0 = toCanvas(ls.x, ls.y)
            val p1 = toCanvas(le.x, le.y)
            if (annot.type == AnnotationType.ARROW) drawArrow(sc, p0, p1, lwPx, ptToPx)
            else drawLine(sc, p0, p1, strokeWidth = lwPx, cap = StrokeCap.Round)
        }
        AnnotationType.INK, AnnotationType.INK_HIGHLIGHT -> {
            annot.inkStrokes.forEach { st ->
                drawSmoothStroke(
                    points = st,
                    toCanvas = toCanvas,
                    path = strokePath,
                    color = sc,
                    strokeWidthPx = lwPx,
                    blendMode = if (annot.type == AnnotationType.INK_HIGHLIGHT) BlendMode.Darken else BlendMode.SrcOver,
                )
            }
        }
        AnnotationType.FREE_TEXT -> {
            val tl = toCanvas(annot.rect.left, annot.rect.top)
            val br = toCanvas(annot.rect.right, annot.rect.bottom)
            val boxW = (br.x - tl.x).coerceAtLeast(16f)
            val boxH = (br.y - tl.y).coerceAtLeast(16f)
            val sz = Size(boxW, boxH)
            if (fc != null) drawRect(fc, tl, sz)
            val bc = annot.borderColorRgb?.let { Color(it or 0xFF000000.toInt()).copy(alpha = annot.opacity.coerceIn(0.05f, 1f)) }
            if (bc != null) drawRect(bc, tl, sz, style = Stroke(width = lwPx))
            if (annot.contents.isNotBlank()) {
                val padPx = (4f * ptToPx).coerceIn(2f, 16f)
                val maxTextW = (boxW - padPx * 2f).toInt().coerceAtLeast(1)
                val textPx = (annot.fontSize * ptToPx).coerceIn(8f, 120f)
                val cacheKey = "${annot.objNum}|${annot.contents}|${annot.alignment}|$maxTextW|${textPx.toInt()}|${sc.value}"
                val layout = textLayoutCache[cacheKey] ?: textMeasurer.measure(
                    text = annot.contents,
                    style = TextStyle(
                        color = sc,
                        fontSize = (textPx / density).sp,
                        textAlign = when (annot.alignment) {
                            TextAlignment.LEFT -> TextAlign.Left
                            TextAlignment.CENTER -> TextAlign.Center
                            TextAlignment.RIGHT -> TextAlign.Right
                        },
                    ),
                    constraints = Constraints(maxWidth = maxTextW),
                ).also {
                    if (textLayoutCache.size > 64) textLayoutCache.clear()
                    textLayoutCache[cacheKey] = it
                }
                val textX = when (annot.alignment) {
                    TextAlignment.LEFT -> tl.x + padPx
                    TextAlignment.CENTER -> tl.x + (boxW - layout.size.width) * 0.5f
                    TextAlignment.RIGHT -> br.x - padPx - layout.size.width
                }
                drawText(textLayoutResult = layout, topLeft = Offset(textX, tl.y + padPx))
            }
        }
        AnnotationType.STICKY_NOTE -> {
            val tl = toCanvas(annot.rect.left, annot.rect.top)
            val noteSz = (20f * ptToPx).coerceIn(18f, 38f)
            drawRoundRect(
                color = sc,
                topLeft = tl,
                size = Size(noteSz, noteSz),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(noteSz * 0.22f, noteSz * 0.22f),
            )
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.25f),
                topLeft = tl,
                size = Size(noteSz, noteSz),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(noteSz * 0.22f, noteSz * 0.22f),
                style = Stroke(width = 1.5f),
            )
        }
    }
}

private fun DrawScope.drawSmoothStroke(
    points: List<NormalizedPoint>,
    toCanvas: (Float, Float) -> Offset,
    path: Path,
    color: Color,
    strokeWidthPx: Float,
    blendMode: BlendMode,
) {
    if (points.isEmpty()) return
    path.reset()
    val p0 = toCanvas(points[0].x, points[0].y)
    path.moveTo(p0.x, p0.y)
    if (points.size == 1) {
        path.lineTo(p0.x + 0.5f, p0.y + 0.5f)
    } else if (points.size == 2) {
        val p1 = toCanvas(points[1].x, points[1].y)
        path.lineTo(p1.x, p1.y)
    } else {
        var cur = toCanvas(points[1].x, points[1].y)
        for (i in 1 until points.size - 1) {
            val next = toCanvas(points[i + 1].x, points[i + 1].y)
            path.quadraticTo(cur.x, cur.y, (cur.x + next.x) * 0.5f, (cur.y + next.y) * 0.5f)
            cur = next
        }
        path.lineTo(cur.x, cur.y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
        blendMode = blendMode,
    )
}

private fun DrawScope.drawArrow(
    color: Color,
    p0: Offset,
    p1: Offset,
    strokeWidthPx: Float,
    ptToPx: Float,
) {
    drawLine(color, p0, p1, strokeWidth = strokeWidthPx, cap = StrokeCap.Round)
    val dx = p1.x - p0.x
    val dy = p1.y - p0.y
    if (hypot(dx, dy) > 4f) {
        val lwPt = (strokeWidthPx / ptToPx).coerceAtLeast(1f)
        val headLen = (lwPt * 4.5f).coerceIn(9f, 26f) * ptToPx
        val angle = atan2(dy, dx)
        val spread = 0.488692f
        val wx1 = p1.x - headLen * cos(angle - spread)
        val wy1 = p1.y - headLen * sin(angle - spread)
        val wx2 = p1.x - headLen * cos(angle + spread)
        val wy2 = p1.y - headLen * sin(angle + spread)
        drawLine(color, Offset(wx1, wy1), p1, strokeWidth = strokeWidthPx, cap = StrokeCap.Round)
        drawLine(color, p1, Offset(wx2, wy2), strokeWidth = strokeWidthPx, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawSquigglyWave(
    startX: Float,
    endX: Float,
    baselineY: Float,
    color: Color,
    lineHeightPx: Float,
) {
    val len = (endX - startX).coerceAtLeast(4f)
    val amp = (lineHeightPx * 0.09f).coerceIn(2f, 5f)
    val step = max(4f, amp * 1.9f)
    val segs = max(2, (len / step).toInt())
    val actualStep = len / segs
    val path = Path()
    path.moveTo(startX, baselineY)
    for (i in 1..segs) {
        val x = startX + i * actualStep
        val y = baselineY + if (i % 2 == 1) -amp else amp * 0.6f
        path.lineTo(x, y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = (lineHeightPx * 0.065f).coerceIn(1.5f, 3.5f), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun visualBoxesToHitboxes(
    boxes: List<DetectedWordBox>,
    isRtl: Boolean,
): List<TextHitbox> {
    if (boxes.isEmpty()) return emptyList()
    val sorted = boxes.sortedWith(
        compareBy<DetectedWordBox> { it.bandIndex }
            .thenBy { if (isRtl) -it.columnLeft else it.columnLeft }
            .thenBy { it.lineIndex }
            .thenBy { if (isRtl) -it.rect.right else it.rect.left },
    )
    return sorted.map { box ->
        val colBucket = (box.columnLeft * 1000f).roundToInt().toLong() and 0xFFFFL
        val lineKey = ((box.bandIndex.toLong() and 0xFFFFL) shl 32) or
            (colBucket shl 16) or
            (box.lineIndex.toLong() and 0xFFFFL)
        TextHitbox(rect = box.rect, text = "", lineKey = lineKey)
    }
}

internal fun findNearestHitboxIndex(boxes: List<TextHitbox>, pt: NormalizedPoint): Int {
    if (boxes.isEmpty()) return -1
    var strictBestIdx = -1
    var strictBestScore = Float.MAX_VALUE
    boxes.forEachIndexed { idx, box ->
        if (box.text == "\n") return@forEachIndexed
        val r = box.rect
        if (pt.x in r.left..r.right && pt.y in r.top..r.bottom) {
            val cy = (r.top + r.bottom) * 0.5f
            val cx = (r.left + r.right) * 0.5f
            val score = abs(pt.y - cy) * 4f + abs(pt.x - cx) * 0.25f
            if (score < strictBestScore) {
                strictBestScore = score
                strictBestIdx = idx
            }
        }
    }
    if (strictBestIdx >= 0) return strictBestIdx

    var bestIdx = -1
    var bestDist = Float.MAX_VALUE
    boxes.forEachIndexed { idx, box ->
        if (box.text == "\n") return@forEachIndexed
        val r = box.rect
        val dx = when {
            pt.x < r.left -> r.left - pt.x
            pt.x > r.right -> pt.x - r.right
            else -> 0f
        }
        val dy = when {
            pt.y < r.top -> r.top - pt.y
            pt.y > r.bottom -> pt.y - r.bottom
            else -> 0f
        }
        val cy = (r.top + r.bottom) * 0.5f
        val score = dy * 6f + abs(pt.y - cy) * 0.45f + dx
        if (score < bestDist) {
            bestDist = score
            bestIdx = idx
        }
    }
    return bestIdx
}

private fun isCombiningArabicMarkOnly(text: String): Boolean {
    if (text.isEmpty()) return false
    return text.all { ch ->
        ch in '\u0610'..'\u061A' ||
            ch in '\u064B'..'\u065F' ||
            ch == '\u0670' ||
            ch in '\u06D6'..'\u06ED' ||
            ch in '\uFE70'..'\uFE7F'
    }
}

private fun isWordSeparatorChar(ch: Char): Boolean =
    ch.isWhitespace() ||
        Character.isSpaceChar(ch) ||
        ch == '\u00A0' ||
        ch == '\u2007' ||
        ch == '\u202F' ||
        ch == '\u200B' ||
        ch == '\uFEFF'

internal fun expandToWord(boxes: List<TextHitbox>, index: Int, isVisualOnly: Boolean = false): IntRange {
    if (index !in boxes.indices) return 0..0
    if (isVisualOnly) return index..index
    val anchor = boxes[index]
    val anchorKey = anchor.lineKey
    val refH = anchor.rect.height.coerceAtLeast(0.008f)
    val maxGap = max(0.008f, refH * 0.45f)

    fun sameWordNeighbor(prevBase: TextHitbox?, candidate: TextHitbox): Boolean {
        if (candidate.text == "\n") return false
        if (candidate.text.all { isWordSeparatorChar(it) }) return false
        if (anchorKey >= 0L && candidate.lineKey >= 0L && candidate.lineKey != anchorKey) return false
        if (prevBase != null && !isCombiningArabicMarkOnly(candidate.text)) {
            val gap = max(
                candidate.rect.left - prevBase.rect.right,
                prevBase.rect.left - candidate.rect.right,
            )
            if (gap > maxGap) return false
        }
        return true
    }

    var s = index
    var prevBaseLeft: TextHitbox? = if (!isCombiningArabicMarkOnly(anchor.text)) anchor else null
    while (s > 0 && sameWordNeighbor(prevBaseLeft, boxes[s - 1])) {
        s--
        if (!isCombiningArabicMarkOnly(boxes[s].text)) prevBaseLeft = boxes[s]
    }
    var e = index
    var prevBaseRight: TextHitbox? = if (!isCombiningArabicMarkOnly(anchor.text)) anchor else null
    while (e < boxes.lastIndex && sameWordNeighbor(prevBaseRight, boxes[e + 1])) {
        e++
        if (!isCombiningArabicMarkOnly(boxes[e].text)) prevBaseRight = boxes[e]
    }
    return s..e
}

internal fun isLineRtl(boxes: List<TextHitbox>, index: Int): Boolean {
    val ref = boxes.getOrNull(index) ?: return false
    val refCy = (ref.rect.top + ref.rect.bottom) * 0.5f
    val yTol = max(0.006f, ref.rect.height * 0.55f)
    val lineBoxes = boxes.filter { b ->
        b.text != "\n" && if (ref.lineKey >= 0L && b.lineKey >= 0L) {
            b.lineKey == ref.lineKey
        } else {
            abs(((b.rect.top + b.rect.bottom) * 0.5f) - refCy) < yTol
        }
    }
    for (b in lineBoxes) {
        for (ch in b.text) {
            if (ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' ||
                ch in '\u08A0'..'\u08FF' || ch in '\uFB50'..'\uFDFF' ||
                ch in '\uFE70'..'\uFEFC' || ch in '\u0590'..'\u05FF'
            ) return true
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '\u00C0'..'\u024F') return false
        }
    }
    val next = boxes.getOrNull(index + 1)
    if (next != null && next.text != "\n") {
        val sameLine = if (ref.lineKey >= 0L && next.lineKey >= 0L) {
            next.lineKey == ref.lineKey
        } else {
            abs(((next.rect.top + next.rect.bottom) * 0.5f) - refCy) < yTol
        }
        if (sameLine) return next.rect.left < ref.rect.left
    }
    return false
}

private fun buildPendingSelection(
    pageIndex: Int,
    boxes: List<TextHitbox>,
    rawRange: IntRange,
    isVisualOnly: Boolean = false,
    isRtlBook: Boolean = false,
): PendingTextSelection? {
    val start = rawRange.first.coerceIn(0, boxes.lastIndex)
    val end = rawRange.last.coerceIn(0, boxes.lastIndex)
    val range = min(start, end)..max(start, end)
    val slice = if (isVisualOnly) boxes.slice(range) else boxes.slice(range).filter { it.text != "\n" }
    if (slice.isEmpty()) return null
    val (rects, text) = mergeHitboxesToLines(slice, isVisualOnly = isVisualOnly)
    if (rects.isEmpty()) return null
    val bounds = AnnotationGeometry.unionRect(rects)

    val firstNonNl = if (isVisualOnly) range.first else {
        (range.first..range.last).firstOrNull { boxes[it].text != "\n" } ?: range.first
    }
    val lastNonNl = if (isVisualOnly) range.last else {
        (range.last downTo range.first).firstOrNull { boxes[it].text != "\n" } ?: range.last
    }
    val firstBox = boxes[firstNonNl]
    val lastBox = boxes[lastNonNl]
    val firstRtl = if (isVisualOnly) isRtlBook else isLineRtl(boxes, firstNonNl)
    val lastRtl = if (isVisualOnly) isRtlBook else isLineRtl(boxes, lastNonNl)

    val firstLineRect = rects.first()
    val lastLineRect = rects.last()
    val startHandle = NormalizedPoint(
        x = if (firstRtl) firstBox.rect.right else firstBox.rect.left,
        y = firstLineRect.bottom,
    )
    val endHandle = NormalizedPoint(
        x = if (lastRtl) lastBox.rect.left else lastBox.rect.right,
        y = lastLineRect.bottom,
    )
    return PendingTextSelection(
        pageIndex = pageIndex,
        text = text,
        quadRects = rects,
        bounds = bounds,
        startIndex = firstNonNl,
        endIndex = lastNonNl,
        startHandle = startHandle,
        endHandle = endHandle,
        startHandleTopY = firstLineRect.top,
        endHandleTopY = lastLineRect.top,
        startHandleExtendRight = firstRtl,
        endHandleExtendRight = !lastRtl,
        isVisualOnly = isVisualOnly,
    )
}

internal fun mergeHitboxesToLines(
    boxes: List<TextHitbox>,
    isVisualOnly: Boolean = false,
): Pair<List<NormalizedRect>, String> {
    if (boxes.isEmpty()) return emptyList<NormalizedRect>() to ""
    if (isVisualOnly) {
        val grouped = LinkedHashMap<Long, MutableList<TextHitbox>>()
        for (box in boxes) {
            grouped.getOrPut(box.lineKey) { mutableListOf() }.add(box)
        }
        val rects = grouped.values.map { line ->
            NormalizedRect(
                left = line.minOf { it.rect.left },
                top = line.minOf { it.rect.top },
                right = line.maxOf { it.rect.right },
                bottom = line.maxOf { it.rect.bottom },
            )
        }
        return rects to ""
    }
    val filtered = boxes.filter { it.text != "\n" }
    if (filtered.isEmpty()) return emptyList<NormalizedRect>() to ""

    val lines = if (filtered.all { it.lineKey >= 0L }) {
        val grouped = LinkedHashMap<Long, MutableList<TextHitbox>>()
        for (box in filtered) {
            grouped.getOrPut(box.lineKey) { mutableListOf() }.add(box)
        }
        grouped.values.toList()
    } else {
        groupUnkeyedNativeHitboxesIntoLines(filtered)
    }

    val rawRects = lines.map { line ->
        NormalizedRect(
            left = line.minOf { it.rect.left },
            top = line.minOf { it.rect.top },
            right = line.maxOf { it.rect.right },
            bottom = line.maxOf { it.rect.bottom },
        )
    }.toMutableList()

    // Prevent superscript/tashkeel protrusions on adjacent selected lines from overlapping vertically.
    for (i in 0 until rawRects.size - 1) {
        val upper = rawRects[i]
        val lower = rawRects[i + 1]
        val upperCy = (upper.top + upper.bottom) * 0.5f
        val lowerCy = (lower.top + lower.bottom) * 0.5f
        if (lowerCy > upperCy && upper.bottom > lower.top) {
            val mid = ((upper.bottom + lower.top) * 0.5f).coerceIn(upper.top, lower.bottom)
            rawRects[i] = upper.copy(bottom = max(upper.top, mid))
            rawRects[i + 1] = lower.copy(top = min(lower.bottom, mid))
        }
    }

    val text = lines.joinToString("\n") { line -> line.joinToString("") { it.text }.trim() }.trim()
    return rawRects to text
}

private fun groupUnkeyedNativeHitboxesIntoLines(filtered: List<TextHitbox>): List<List<TextHitbox>> {
    val heights = filtered.asSequence()
        .filter { b -> b.text.any { !it.isWhitespace() } && b.rect.height in 0.004f..0.12f }
        .map { it.rect.height }
        .sorted()
        .toList()
    val medH = if (heights.isNotEmpty()) heights[heights.size / 2] else 0.018f

    val lines = mutableListOf<MutableList<TextHitbox>>()
    var coreTop = 0f
    var coreBottom = 0f
    var startedSmall = false
    var minL = 1f
    var maxR = 0f
    var prevL = Float.NaN
    var prevR = Float.NaN
    var dir = 0

    for (box in filtered) {
        val r = box.rect
        val bh = r.height.coerceAtLeast(1e-4f)
        val cy = (r.top + r.bottom) * 0.5f
        val isWs = box.text.all { isWordSeparatorChar(it) }
        val isMark = !isWs && isCombiningArabicMarkOnly(box.text)
        val current = lines.lastOrNull()
        if (current == null) {
            lines.add(mutableListOf(box))
            coreTop = r.top
            coreBottom = r.bottom
            startedSmall = bh < medH * 0.78f
            if (!isWs) {
                minL = r.left
                maxR = r.right
                prevL = r.left
                prevR = r.right
                if (box.text.any { it in '\u0600'..'\u06FF' || it in '\uFB50'..'\uFEFC' }) dir = -1
                else if (box.text.any { it in 'A'..'Z' || it in 'a'..'z' }) dir = 1
            }
            continue
        }
        if (isMark) {
            current.add(box)
            continue
        }
        val coreH = (coreBottom - coreTop).coerceAtLeast(medH * 0.5f).coerceAtLeast(1e-4f)
        val coreCy = (coreTop + coreBottom) * 0.5f
        val overlapY = min(coreBottom, r.bottom) - max(coreTop, r.top)
        val spanX = (maxR - minL).coerceAtLeast(0f)
        val xWrapped = !isWs && !prevL.isNaN() && spanX >= medH * 2.5f && when {
            dir < 0 -> r.right - prevR > max(medH * 2.2f, spanX * 0.45f)
            dir > 0 -> prevL - r.left > max(medH * 2.2f, spanX * 0.45f)
            else -> false
        }
        val upgradesSmall = startedSmall && !xWrapped && bh >= coreH * 1.22f &&
            r.top <= coreBottom + bh * 0.25f && r.bottom >= coreTop
        val isSuperscript = !xWrapped && bh <= max(coreH * 0.84f, medH * 0.84f) &&
            r.bottom >= coreTop - coreH * 0.32f && cy <= coreBottom + coreH * 0.15f &&
            (prevL.isNaN() || min(abs(r.left - prevR), abs(prevL - r.right)) <= max(0.08f, coreH * 3.2f))
        val sameBase = !xWrapped && overlapY >= min(coreH, bh) * 0.40f &&
            abs(cy - coreCy) <= max(coreH, bh) * 0.54f

        if (upgradesSmall || isSuperscript || sameBase || (isWs && abs(cy - coreCy) <= coreH * 0.65f)) {
            current.add(box)
            if (upgradesSmall) {
                coreTop = r.top
                coreBottom = r.bottom
                startedSmall = false
            } else if (!isWs && !isSuperscript && bh >= coreH * 0.80f) {
                coreTop = coreTop * 0.75f + r.top * 0.25f
                coreBottom = coreBottom * 0.75f + r.bottom * 0.25f
            }
        } else {
            lines.add(mutableListOf(box))
            coreTop = r.top
            coreBottom = r.bottom
            startedSmall = bh < medH * 0.78f
            minL = 1f
            maxR = 0f
            prevL = Float.NaN
            prevR = Float.NaN
            dir = 0
        }
        if (!isWs) {
            if (dir == 0) {
                if (box.text.any { it in '\u0600'..'\u06FF' || it in '\uFB50'..'\uFEFC' }) dir = -1
                else if (box.text.any { it in 'A'..'Z' || it in 'a'..'z' }) dir = 1
                else if (!prevL.isNaN()) {
                    val stepX = ((r.left + r.right) - (prevL + prevR)) * 0.5f
                    if (abs(stepX) > medH * 0.4f) dir = if (stepX < 0f) -1 else 1
                }
            }
            minL = min(minL, r.left)
            maxR = max(maxR, r.right)
            prevL = r.left
            prevR = r.right
        }
    }
    return lines
}
