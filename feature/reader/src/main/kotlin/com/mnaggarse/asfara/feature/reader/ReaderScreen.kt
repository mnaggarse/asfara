@file:OptIn(ExperimentalMaterial3Api::class)

package com.mnaggarse.asfara.feature.reader

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mnaggarse.asfara.core.designsystem.components.AsfaraEmptyState
import com.mnaggarse.asfara.core.designsystem.components.AsfaraLoadingOverlay
import com.mnaggarse.asfara.core.designsystem.icons.AsfaraIcons
import com.mnaggarse.asfara.core.model.AnnotTool
import com.mnaggarse.asfara.core.model.AnnotationType
import com.mnaggarse.asfara.core.model.NormalizedPoint
import com.mnaggarse.asfara.core.model.NormalizedRect
import com.mnaggarse.asfara.core.model.PageDimensions
import com.mnaggarse.asfara.core.model.PageScrollMode
import com.mnaggarse.asfara.core.model.ReadingDirection
import com.mnaggarse.asfara.core.model.ToolStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ReaderScreen(
    onBack: () -> Unit,
    viewModel: ReaderViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var showDisplayMenu by remember { mutableStateOf(false) }
    var showNavSheet by rememberSaveable { mutableStateOf(false) }
    var showSearchSheet by rememberSaveable { mutableStateOf(false) }
    var showDiscardConfirm by rememberSaveable { mutableStateOf(false) }

    var pendingNotePlacement by remember { mutableStateOf<Pair<Int, NormalizedPoint>?>(null) }
    var pendingSelection by remember { mutableStateOf<PendingTextSelection?>(null) }
    var isExtractingSelectionText by remember { mutableStateOf(false) }
    var extractSelectionJob by remember { mutableStateOf<Job?>(null) }
    var isExtractingAnnotText by remember { mutableStateOf(false) }
    var extractAnnotJob by remember { mutableStateOf<Job?>(null) }
    fun handleCopySelection(sel: PendingTextSelection) {
        if (!sel.isVisualOnly) {
            copyText(context, sel.text)
            scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.rdr_copied)) }
            return
        }
        if (isExtractingSelectionText) return
        extractSelectionJob?.cancel()
        isExtractingSelectionText = true
        extractSelectionJob = scope.launch {
            try {
                val result = viewModel.extractSelectionText(sel.pageIndex, sel.quadRects)
                val extracted = result.getOrNull().orEmpty()
                val messageRes = when {
                    result.isFailure -> R.string.rdr_ocr_failed
                    extracted.isBlank() -> R.string.rdr_ocr_empty
                    else -> {
                        copyText(context, extracted)
                        R.string.rdr_copied
                    }
                }
                scope.launch { snackbarHostState.showSnackbar(context.getString(messageRes)) }
            } finally {
                isExtractingSelectionText = false
            }
        }
    }
    var inlineFreeTextSession by remember { mutableStateOf<InlineFreeTextSession?>(null) }
    var noteTargetRef by remember { mutableStateOf<Pair<Int, Int>?>(null) } // (pageIndex, objNum)

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffsetX by remember { mutableFloatStateOf(0f) }
    var panOffsetY by remember { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val viewportCoordsRef = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val scrollTokenProviderRef = remember { arrayOf<() -> Long>({ 0L }) }
    val scrollOverflowRef = remember { arrayOfNulls<(Float, Float) -> Unit>(1) }
    val viewportZoomProvider = remember {
        { ViewportZoomState(zoomScale, panOffsetX, panOffsetY, scrollTokenProviderRef[0]()) }
    }
    val viewportCoordsProvider = remember { { viewportCoordsRef[0] } }
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    var pageCounterHeightPx by remember { mutableIntStateOf(0) }
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }
    var isHandleDragging by remember { mutableStateOf(false) }
    var isTwoFingerPaging by remember { mutableStateOf(false) }
    var handlePreviewPage by remember { mutableIntStateOf(0) }
    var scrubScrollCallback by remember { mutableStateOf<((Int) -> Unit)?>(null) }

    val density = LocalDensity.current
    val view = LocalView.current
    val topBarVisible = (state.barsVisible || state.annotateMode) && !state.isLoading && !state.needsPassword
    val bottomBarVisible = state.annotateMode && !state.isLoading && !state.needsPassword && state.pageCount > 0
    val showSystemStatusBar = state.barsVisible || state.annotateMode || state.isLoading || state.needsPassword || state.error != ReaderError.None

    val statusBarInsetTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarInsetBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val effectiveTopBarDp = if (topBarHeightPx > 0) {
        with(density) { topBarHeightPx.toDp() }
    } else {
        statusBarInsetTop + 60.dp
    }
    val effectiveBottomBarDp = if (bottomBarHeightPx > 0) {
        with(density) { bottomBarHeightPx.toDp() }
    } else {
        navBarInsetBottom + 68.dp
    }
    // Keep top padding constant so toggling the top bar overlays pages instead of shifting them down.
    val contentTopPadding = 8.dp
    val contentBottomPadding by animateDpAsState(
        targetValue = if (bottomBarVisible) effectiveBottomBarDp + 8.dp else navBarInsetBottom + 8.dp,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "contentBottomPadding",
    )

    val saveCopyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        if (uri != null) viewModel.saveCopyTo(uri)
    }

    // Hide system status bar together with the reader top bar, restore when leaving.
    LaunchedEffect(activity, view, showSystemStatusBar) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (showSystemStatusBar) {
            controller.show(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.statusBars())
        }
    }

    DisposableEffect(activity, view) {
        onDispose {
            activity?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Keep screen on
    DisposableEffect(activity, state.keepScreenOn) {
        if (activity != null && state.keepScreenOn) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Flush unsaved edits and exact reading position when leaving foreground
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        viewModel.flushProgress()
        viewModel.flushSave()
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { ev ->
            when (ev) {
                ReaderEvent.NeedsSaveCopyPicker -> {
                    snackbarHostState.showSnackbar(context.getString(R.string.rdr_readonly_msg))
                }
                ReaderEvent.SavedCopySuccess -> {
                    snackbarHostState.showSnackbar(context.getString(R.string.rdr_saved_copy))
                }
                is ReaderEvent.ShowMessage -> snackbarHostState.showSnackbar(ev.message)
                is ReaderEvent.JumpToPage -> {
                    zoomScale = 1f
                    panOffsetX = 0f
                    panOffsetY = 0f
                }
            }
        }
    }

    val requestExitAnnotate: () -> Unit = {
        if (state.canUndo) {
            showDiscardConfirm = true
        } else {
            pendingSelection = null
            inlineFreeTextSession = null
            pendingNotePlacement = null
            noteTargetRef = null
            viewModel.discardAnnotateMode()
        }
    }

    BackHandler(enabled = state.annotateMode) {
        requestExitAnnotate()
    }

    val backdropColor = Color(state.themeConfig.effectiveBgRgb or 0xFF000000.toInt())
        .let { if (state.themeConfig.colorMode.twilightEnabled) it else Color(0xFFE7E2DC) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backdropColor)
            .onGloballyPositioned { viewportCoordsRef[0] = it },
    ) {
        when {
            state.isLoading -> {
                AsfaraLoadingOverlay(message = stringResource(R.string.rdr_loading))
            }
            state.needsPassword -> {
                PasswordPromptDialog(
                    wrongPassword = state.wrongPassword,
                    onSubmit = viewModel::submitPassword,
                    onCancel = onBack,
                )
            }
            state.error is ReaderError.FileMissing -> {
                AsfaraEmptyState(
                    icon = AsfaraIcons.Book,
                    title = stringResource(R.string.rdr_file_missing),
                    subtitle = "",
                    actionLabel = stringResource(R.string.rdr_back),
                    onAction = onBack,
                )
            }
            state.error is ReaderError.PermissionDenied -> {
                AsfaraEmptyState(
                    icon = AsfaraIcons.Book,
                    title = stringResource(R.string.rdr_permission_denied),
                    subtitle = "",
                    actionLabel = stringResource(R.string.rdr_back),
                    onAction = onBack,
                )
            }
            state.error is ReaderError.OpenFailed -> {
                val msg = (state.error as ReaderError.OpenFailed).message
                AsfaraEmptyState(
                    icon = AsfaraIcons.Book,
                    title = stringResource(R.string.rdr_error_prefix, msg),
                    subtitle = "",
                    actionLabel = stringResource(R.string.rdr_back),
                    onAction = onBack,
                )
            }
            state.pageCount > 0 -> {
                val latestContainerSize by rememberUpdatedState(containerSize)
                val transformState = rememberTransformableState { zoomChange, panChange, _ ->
                    if ((state.activeTool != AnnotTool.NONE || state.selectedAnnotation != null) && zoomChange == 1f) {
                        return@rememberTransformableState
                    }
                    val nextScale = (zoomScale * zoomChange).coerceIn(1f, 4f)
                    zoomScale = nextScale
                    if (nextScale > 1.01f) {
                        val size = latestContainerSize
                        val maxX = if (size.width > 0) (size.width * (nextScale - 1f)) / 2f else 0f
                        val maxY = if (size.height > 0) (size.height * (nextScale - 1f)) / 2f else 0f
                        val rawX = panOffsetX + panChange.x
                        val rawY = panOffsetY + panChange.y
                        val clampedX = rawX.coerceIn(-maxX, maxX)
                        val clampedY = rawY.coerceIn(-maxY, maxY)
                        panOffsetX = clampedX
                        panOffsetY = clampedY
                        // Forward edge overflow straight into the underlying list/pager so zoomed reading never hits a wall.
                        if (abs(zoomChange - 1f) < 0.01f) {
                            val overflowX = rawX - clampedX
                            val overflowY = rawY - clampedY
                            if (overflowX != 0f || overflowY != 0f) {
                                scrollOverflowRef[0]?.invoke(overflowX, overflowY)
                            }
                        }
                    } else {
                        panOffsetX = 0f
                        panOffsetY = 0f
                    }
                }

                val canPan = remember { { _: Offset -> zoomScale > 1.05f } }

                val pageZoomModifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { size ->
                        containerSize = size
                        if (size.width > 0) viewModel.setPageBaseWidthPx(size.width)
                    }
                    .transformable(
                        state = transformState,
                        canPan = canPan,
                        enabled = (state.activeTool == AnnotTool.NONE && state.selectedAnnotation == null) || zoomScale > 1.05f,
                    )
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = panOffsetX
                        translationY = panOffsetY
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { tapOffset ->
                                if (zoomScale > 1.1f) {
                                    zoomScale = 1f
                                    panOffsetX = 0f
                                    panOffsetY = 0f
                                } else {
                                    val nextScale = 2.2f
                                    val size = latestContainerSize
                                    if (size.width > 0 && size.height > 0) {
                                        val cx = size.width / 2f
                                        val cy = size.height / 2f
                                        val maxX = (size.width * (nextScale - 1f)) / 2f
                                        val maxY = (size.height * (nextScale - 1f)) / 2f
                                        panOffsetX = ((cx - tapOffset.x) * (nextScale - 1f)).coerceIn(-maxX, maxX)
                                        panOffsetY = ((cy - tapOffset.y) * (nextScale - 1f)).coerceIn(-maxY, maxY)
                                    } else {
                                        panOffsetX = 0f
                                        panOffsetY = 0f
                                    }
                                    zoomScale = nextScale
                                }
                            },
                        )
                    }

                if (state.scrollMode == PageScrollMode.VERTICAL_CONTINUOUS) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val anchorPage = state.scrollAnchorPage.coerceIn(0, (state.pageCount - 1).coerceAtLeast(0))
                        val anchorDims = state.pageDimensions[anchorPage] ?: PageDimensions(595f, 842f)
                        val anchorCrop = state.effectiveCropRectForPage(anchorPage)
                        val anchorContentWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                        val anchorAspectRatio = computeEffectivePageAspectRatio(anchorDims, anchorCrop)
                        val initialScrollOffsetPx = remember(anchorPage) {
                            ((anchorContentWidthPx / anchorAspectRatio) * state.scrollOffsetFraction.coerceIn(0f, 1f))
                                .roundToInt()
                                .coerceAtLeast(0)
                        }
                        val listState = rememberLazyListState(
                            initialFirstVisibleItemIndex = anchorPage,
                            initialFirstVisibleItemScrollOffset = initialScrollOffsetPx,
                        )
                        val latestPageCount by rememberUpdatedState(state.pageCount)
                        val latestDragging by rememberUpdatedState(isHandleDragging)
                        var scrubJob by remember { mutableStateOf<Job?>(null) }

                        DisposableEffect(listState) {
                            scrollTokenProviderRef[0] = {
                                (listState.firstVisibleItemIndex.toLong() shl 32) or
                                    (listState.firstVisibleItemScrollOffset.toLong() and 0xFFFFFFFFL)
                            }
                            scrollOverflowRef[0] = { _, overflowY ->
                                if (overflowY != 0f && zoomScale > 1.05f) {
                                    listState.dispatchRawDelta(-overflowY / zoomScale)
                                }
                            }
                            scrubScrollCallback = { pageIdx ->
                                scrubJob?.cancel()
                                scrubJob = scope.launch {
                                    listState.scrollToItem(pageIdx)
                                }
                            }
                            onDispose {
                                scrubJob?.cancel()
                                scrubScrollCallback = null
                                scrollTokenProviderRef[0] = { 0L }
                                scrollOverflowRef[0] = null
                            }
                        }
                        LaunchedEffect(listState) {
                            snapshotFlow { findScrollSnapshot(listState, latestPageCount) }
                                .distinctUntilChanged()
                                .collect { snap ->
                                    if (snap != null && !latestDragging) {
                                        viewModel.onReadingPositionChanged(
                                            pageIndex = snap.centerPage,
                                            scrollAnchorPage = snap.anchorPage,
                                            scrollOffsetFraction = snap.offsetFraction,
                                        )
                                    }
                                }
                        }
                        LaunchedEffect(Unit) {
                            viewModel.events.collect { ev ->
                                if (ev is ReaderEvent.JumpToPage) {
                                    listState.scrollToItem(ev.pageIndex)
                                }
                            }
                        }

                        val twoFingerScrollModifier = if (state.activeTool != AnnotTool.NONE && zoomScale <= 1.05f) {
                            Modifier.pointerInput(listState) {
                                awaitEachGesture {
                                    var multiTouchActive = false
                                    var prevCentroidY: Float? = null
                                    try {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            val pressed = event.changes.filter { it.pressed }
                                            if (pressed.isEmpty()) break
                                            if (pressed.size >= 2) {
                                                multiTouchActive = true
                                                isTwoFingerPaging = true
                                                val cy = pressed.map { it.position.y }.average().toFloat()
                                                prevCentroidY?.let { prev ->
                                                    listState.dispatchRawDelta(-(cy - prev))
                                                }
                                                prevCentroidY = cy
                                                event.changes.forEach { it.consume() }
                                            } else if (multiTouchActive) {
                                                prevCentroidY = null
                                                event.changes.forEach { it.consume() }
                                            } else {
                                                prevCentroidY = null
                                            }
                                        }
                                    } finally {
                                        if (multiTouchActive) isTwoFingerPaging = false
                                    }
                                }
                            }
                        } else {
                            Modifier
                        }

                        LazyColumn(
                            state = listState,
                            userScrollEnabled = zoomScale <= 1.05f && state.activeTool == AnnotTool.NONE && state.selectedAnnotation == null && !isHandleDragging,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(
                                top = contentTopPadding,
                                bottom = contentBottomPadding,
                            ),
                            modifier = pageZoomModifier.then(twoFingerScrollModifier),
                        ) {
                            items(state.pageCount, key = { it }) { pageIdx ->
                                ReaderPageItem(
                                    pageIndex = pageIdx,
                                    state = state,
                                    viewModel = viewModel,
                                    viewportZoomProvider = viewportZoomProvider,
                                    viewportCoordsProvider = viewportCoordsProvider,
                                    inlineEditAnnotObjNum = inlineFreeTextSession?.takeIf { it.pageIndex == pageIdx }?.existing?.objNum,
                                    isTwoFingerPaging = isTwoFingerPaging,
                                    isScrubbing = isHandleDragging,
                                    onTapPlaceNote = { p, pt -> pendingNotePlacement = p to pt },
                                    onTapPlaceFreeText = { p, pt ->
                                        inlineFreeTextSession = InlineFreeTextSession(
                                            pageIndex = p,
                                            existing = null,
                                            rect = NormalizedRect(
                                                left = pt.x.coerceIn(0.02f, 0.72f),
                                                top = pt.y.coerceIn(0.02f, 0.88f),
                                                right = (pt.x + 0.36f).coerceAtMost(0.98f),
                                                bottom = (pt.y + 0.08f).coerceAtMost(0.98f),
                                            ),
                                            initialText = "",
                                            initialStyle = state.annotationPrefs.styleFor(AnnotTool.FREE_TEXT),
                                        )
                                    },
                                    onTextSelected = { pendingSelection = it },
                                    activeTextSelection = pendingSelection?.takeIf { it.pageIndex == pageIdx },
                                    onApplySelectionMarkup = { sel, type ->
                                        val tool = when (type) {
                                            AnnotationType.HIGHLIGHT -> AnnotTool.HIGHLIGHT
                                            AnnotationType.UNDERLINE -> AnnotTool.UNDERLINE
                                            AnnotationType.STRIKEOUT -> AnnotTool.STRIKEOUT
                                            AnnotationType.SQUIGGLY -> AnnotTool.SQUIGGLY
                                            else -> AnnotTool.HIGHLIGHT
                                        }
                                        viewModel.createAnnotation(
                                            sel.pageIndex, type, sel.bounds, "", sel.quadRects,
                                            style = state.annotationPrefs.styleFor(tool),
                                        )
                                        pendingSelection = null
                                    },
                                    isExtractingSelectionText = isExtractingSelectionText,
                                    onCopySelection = ::handleCopySelection,
                                    onShareSelection = { sel ->
                                        shareText(context, sel.text)
                                        pendingSelection = null
                                    },
                                    onDismissSelection = {
                                        extractSelectionJob?.cancel()
                                        isExtractingSelectionText = false
                                        pendingSelection = null
                                    },
                                )
                            }
                        }
                    }
                } else {
                    val pagerState = rememberPagerState(
                        initialPage = state.currentPage,
                        pageCount = { state.pageCount },
                    )
                    val latestDragging by rememberUpdatedState(isHandleDragging)
                    var scrubJob by remember { mutableStateOf<Job?>(null) }

                    val latestIsRtl by rememberUpdatedState(state.readingDirection == ReadingDirection.RTL)
                    val latestPageCount by rememberUpdatedState(state.pageCount)
                    val snapSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

                    DisposableEffect(pagerState) {
                        scrollTokenProviderRef[0] = {
                            (pagerState.currentPage.toLong() shl 32) or
                                (pagerState.currentPageOffsetFraction.toBits().toLong() and 0xFFFFFFFFL)
                        }
                        scrollOverflowRef[0] = { overflowX, _ ->
                            if (overflowX != 0f && zoomScale > 1.05f) {
                                val dirSign = if (latestIsRtl) 1f else -1f
                                pagerState.dispatchRawDelta((overflowX / zoomScale) * dirSign)
                            }
                        }
                        scrubScrollCallback = { pageIdx ->
                            scrubJob?.cancel()
                            scrubJob = scope.launch {
                                pagerState.scrollToPage(pageIdx)
                            }
                        }
                        onDispose {
                            scrubJob?.cancel()
                            scrubScrollCallback = null
                            scrollTokenProviderRef[0] = { 0L }
                            scrollOverflowRef[0] = null
                        }
                    }
                    // Snap the pager cleanly (and align panOffsetX to the entered page edge) once a zoomed edge-drag ends.
                    var zoomedDragStartPage by remember { mutableIntStateOf(-1) }
                    LaunchedEffect(pagerState, transformState) {
                        snapshotFlow { transformState.isTransformInProgress }
                            .distinctUntilChanged()
                            .collectLatest { inProgress ->
                                if (inProgress) {
                                    zoomedDragStartPage = pagerState.currentPage
                                } else if (zoomedDragStartPage >= 0 && abs(pagerState.currentPageOffsetFraction) > 0.001f) {
                                    val startPage = zoomedDragStartPage
                                    zoomedDragStartPage = -1
                                    val currentPos = pagerState.currentPage + pagerState.currentPageOffsetFraction
                                    val deltaFromStart = currentPos - startPage
                                    val maxIdx = (latestPageCount - 1).coerceAtLeast(0)
                                    val targetPage = when {
                                        deltaFromStart > 0.16f -> (startPage + 1).coerceAtLeast((currentPos + 0.5f).toInt())
                                        deltaFromStart < -0.16f -> (startPage - 1).coerceAtMost((currentPos + 0.5f).toInt())
                                        else -> startPage
                                    }.coerceIn(0, maxIdx)
                                    val size = latestContainerSize
                                    val maxX = if (size.width > 0) (size.width * (zoomScale - 1f)) / 2f else 0f
                                    if (targetPage != startPage && zoomScale > 1.05f && maxX > 0f && size.width > 0) {
                                        val dirSign = if (latestIsRtl) 1f else -1f
                                        val targetPanX = if (targetPage > startPage) -dirSign * maxX else dirSign * maxX
                                        val startPanX = panOffsetX
                                        val totalOffsetDelta = targetPage - currentPos
                                        val anim = Animatable(0f)
                                        var prevT = 0f
                                        anim.animateTo(1f, snapSpec) {
                                            val dt = value - prevT
                                            prevT = value
                                            pagerState.dispatchRawDelta(totalOffsetDelta * dt * size.width)
                                            panOffsetX = startPanX + (targetPanX - startPanX) * value
                                        }
                                        pagerState.scrollToPage(targetPage)
                                        panOffsetX = targetPanX
                                    } else {
                                        pagerState.animateScrollToPage(targetPage)
                                    }
                                } else {
                                    zoomedDragStartPage = -1
                                }
                            }
                    }
                    LaunchedEffect(pagerState) {
                        snapshotFlow { pagerState.currentPage }
                            .distinctUntilChanged()
                            .collect { page ->
                                if (!latestDragging) viewModel.onPageChanged(page)
                            }
                    }
                    LaunchedEffect(Unit) {
                        viewModel.events.collect { ev ->
                            if (ev is ReaderEvent.JumpToPage) {
                                pagerState.animateScrollToPage(ev.pageIndex)
                            }
                        }
                    }
                    val layoutDir = if (state.readingDirection == ReadingDirection.RTL) {
                        LayoutDirection.Rtl
                    } else {
                        LayoutDirection.Ltr
                    }
                    val twoFingerPagerModifier = if (state.activeTool != AnnotTool.NONE && zoomScale <= 1.05f) {
                        Modifier.pointerInput(pagerState) {
                            awaitEachGesture {
                                var multiTouchActive = false
                                var prevCentroidX: Float? = null
                                var totalDragX = 0f
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.isEmpty()) break
                                        if (pressed.size >= 2) {
                                            multiTouchActive = true
                                            isTwoFingerPaging = true
                                            val cx = pressed.map { it.position.x }.average().toFloat()
                                            prevCentroidX?.let { prev ->
                                                val dx = cx - prev
                                                totalDragX += dx
                                                val dirSign = if (latestIsRtl) 1f else -1f
                                                pagerState.dispatchRawDelta(dx * dirSign)
                                            }
                                            prevCentroidX = cx
                                            event.changes.forEach { it.consume() }
                                        } else if (multiTouchActive) {
                                            prevCentroidX = null
                                            event.changes.forEach { it.consume() }
                                        } else {
                                            prevCentroidX = null
                                        }
                                    }
                                } finally {
                                    if (multiTouchActive) {
                                        val dirSign = if (latestIsRtl) 1f else -1f
                                        val offset = pagerState.currentPageOffsetFraction
                                        val target = when {
                                            offset > 0.16f -> pagerState.currentPage + 1
                                            offset < -0.16f -> pagerState.currentPage - 1
                                            totalDragX * dirSign > 80f -> pagerState.currentPage + 1
                                            totalDragX * dirSign < -80f -> pagerState.currentPage - 1
                                            else -> pagerState.currentPage
                                        }.coerceIn(0, (latestPageCount - 1).coerceAtLeast(0))
                                        scope.launch { pagerState.animateScrollToPage(target) }
                                        isTwoFingerPaging = false
                                    }
                                }
                            }
                        }
                    } else {
                        Modifier
                    }

                    CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            userScrollEnabled = zoomScale <= 1.05f && state.activeTool == AnnotTool.NONE && state.selectedAnnotation == null && !isHandleDragging,
                            modifier = pageZoomModifier.then(twoFingerPagerModifier),
                        ) { pageIdx ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = contentTopPadding, bottom = contentBottomPadding),
                                contentAlignment = Alignment.Center,
                            ) {
                                ReaderPageItem(
                                    pageIndex = pageIdx,
                                    state = state,
                                    viewModel = viewModel,
                                    viewportZoomProvider = viewportZoomProvider,
                                    viewportCoordsProvider = viewportCoordsProvider,
                                    inlineEditAnnotObjNum = inlineFreeTextSession?.takeIf { it.pageIndex == pageIdx }?.existing?.objNum,
                                    isTwoFingerPaging = isTwoFingerPaging,
                                    isScrubbing = isHandleDragging,
                                    onTapPlaceNote = { p, pt -> pendingNotePlacement = p to pt },
                                    onTapPlaceFreeText = { p, pt ->
                                        inlineFreeTextSession = InlineFreeTextSession(
                                            pageIndex = p,
                                            existing = null,
                                            rect = NormalizedRect(
                                                left = pt.x.coerceIn(0.02f, 0.72f),
                                                top = pt.y.coerceIn(0.02f, 0.88f),
                                                right = (pt.x + 0.36f).coerceAtMost(0.98f),
                                                bottom = (pt.y + 0.08f).coerceAtMost(0.98f),
                                            ),
                                            initialText = "",
                                            initialStyle = state.annotationPrefs.styleFor(AnnotTool.FREE_TEXT),
                                        )
                                    },
                                    onTextSelected = { pendingSelection = it },
                                    activeTextSelection = pendingSelection?.takeIf { it.pageIndex == pageIdx },
                                    onApplySelectionMarkup = { sel, type ->
                                        val tool = when (type) {
                                            AnnotationType.HIGHLIGHT -> AnnotTool.HIGHLIGHT
                                            AnnotationType.UNDERLINE -> AnnotTool.UNDERLINE
                                            AnnotationType.STRIKEOUT -> AnnotTool.STRIKEOUT
                                            AnnotationType.SQUIGGLY -> AnnotTool.SQUIGGLY
                                            else -> AnnotTool.HIGHLIGHT
                                        }
                                        viewModel.createAnnotation(
                                            sel.pageIndex, type, sel.bounds, "", sel.quadRects,
                                            style = state.annotationPrefs.styleFor(tool),
                                        )
                                        pendingSelection = null
                                    },
                                    isExtractingSelectionText = isExtractingSelectionText,
                                    onCopySelection = ::handleCopySelection,
                                    onShareSelection = { sel ->
                                        shareText(context, sel.text)
                                        pendingSelection = null
                                    },
                                    onDismissSelection = {
                                        extractSelectionJob?.cancel()
                                        isExtractingSelectionText = false
                                        pendingSelection = null
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top Bar overlay (with flush reading progress bar attached to its bottom edge)
        val rawReadingProgress = when {
            state.pageCount <= 0 -> 0f
            state.pageCount == 1 -> 1f
            state.currentPage >= state.pageCount - 1 -> 1f
            else -> ((state.currentPage + 1).toFloat() / state.pageCount.toFloat()).coerceIn(0f, 1f)
        }
        val animatedReadingProgress by animateFloatAsState(
            targetValue = rawReadingProgress,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "readingProgress",
        )
        AnimatedVisibility(
            visible = topBarVisible,
            enter = slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { -it } +
                fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = slideOutVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { -it } +
                fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        if (size.height > 0 && topBarVisible) topBarHeightPx = size.height
                    },
            ) {
                if (state.annotateMode) {
                    AnnotateTopBar(
                        activeTool = state.activeTool,
                        saveStatus = state.saveStatus,
                        onDone = requestExitAnnotate,
                        onSaveNow = {
                            pendingSelection = null
                            inlineFreeTextSession = null
                            pendingNotePlacement = null
                            noteTargetRef = null
                            viewModel.saveAndExitAnnotateMode()
                        },
                        onSaveCopy = {
                            val baseName = (state.book?.title ?: "book").replace(Regex("[^\\w\\u0600-\\u06FF ]"), "_")
                            saveCopyLauncher.launch("${baseName}_annotated.pdf")
                        },
                    )
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.statusBarsPadding()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(onClick = {
                                    viewModel.flushProgress()
                                    viewModel.flushSave()
                                    onBack()
                                }, shapes = IconButtonDefaults.shapes()) {
                                    Icon(AsfaraIcons.Back, contentDescription = stringResource(R.string.rdr_back))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = state.book?.title.orEmpty(),
                                        style = MaterialTheme.typography.titleMediumEmphasized,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    SaveStatusCaption(
                                        status = state.saveStatus,
                                        onSaveCopy = {
                                            val baseName = (state.book?.title ?: "book").replace(Regex("[^\\w\\u0600-\\u06FF ]"), "_")
                                            saveCopyLauncher.launch("${baseName}_annotated.pdf")
                                        },
                                    )
                                }
                                // IconButton(onClick = { showSearchSheet = true }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(40.dp)) {
                                //     Icon(AsfaraIcons.Search, contentDescription = stringResource(R.string.rdr_search))
                                // }
                                IconButton(onClick = viewModel::toggleBookmarkCurrentPage, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(40.dp)) {
                                    Icon(
                                        imageVector = if (state.isCurrentPageBookmarked) AsfaraIcons.BookmarkFilled else AsfaraIcons.Bookmark,
                                        contentDescription = stringResource(R.string.rdr_bookmark),
                                        tint = if (state.isCurrentPageBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                IconButton(onClick = {
                                    viewModel.ensureMetadataLoaded()
                                    showNavSheet = true
                                }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(40.dp)) {
                                    Icon(AsfaraIcons.Toc, contentDescription = stringResource(R.string.rdr_toc))
                                }
                                IconButton(onClick = viewModel::enterAnnotateMode, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(40.dp)) {
                                    Icon(AsfaraIcons.Highlight, contentDescription = stringResource(R.string.rdr_annotate))
                                }
                                Box {
                                    IconButton(onClick = { showDisplayMenu = true }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(40.dp)) {
                                        Icon(
                                            imageVector = AsfaraIcons.Tune,
                                            contentDescription = stringResource(R.string.rdr_display_settings),
                                        )
                                    }
                                    DisplaySettingsMenu(
                                        expanded = showDisplayMenu,
                                        themeConfig = state.themeConfig,
                                        cropSettings = state.cropSettings,
                                        onThemeChange = viewModel::updateThemeConfig,
                                        onCropChange = viewModel::updateCropSettings,
                                        onDismiss = { showDisplayMenu = false },
                                    )
                                }
                            }
                            LinearProgressIndicator(
                                progress = { animatedReadingProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                strokeCap = StrokeCap.Butt,
                                gapSize = 0.dp,
                                drawStopIndicator = {},
                            )
                        }
                    }
                }
            }
        }

        // Floating page counter pill pinned to the physical top-left corner (hides with the reader UI)
        val pageCounterVisible = (topBarVisible || isHandleDragging) && state.pageCount > 0 &&
            !state.isLoading && !state.needsPassword && state.error == ReaderError.None
        val counterTopPadding = if (topBarVisible) effectiveTopBarDp + 10.dp else statusBarInsetTop + 10.dp
        val effectivePageCounterDp = if (pageCounterHeightPx > 0) {
            with(density) { pageCounterHeightPx.toDp() }
        } else {
            28.dp
        }
        val displayedPage = if (isHandleDragging) handlePreviewPage else state.currentPage
        AnimatedVisibility(
            visible = pageCounterVisible,
            enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
            modifier = Modifier
                .align(AbsoluteAlignment.TopLeft)
                .padding(horizontal = 12.dp)
                .padding(top = counterTopPadding),
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shadowElevation = 2.dp,
                    border = androidx.compose.foundation.BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.onSizeChanged { size ->
                        if (size.height > 0) pageCounterHeightPx = size.height
                    },
                ) {
                    Text(
                        text = stringResource(R.string.rdr_page_indicator, displayedPage + 1, state.pageCount),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }

        // Left-edge vertical page scrubber handle (hidden while annotating; starts cleanly below the page counter pill)
        val scrubberVisible = (state.barsVisible || isHandleDragging) && !state.annotateMode &&
            state.pageCount > 1 && !state.isLoading && !state.needsPassword && state.error == ReaderError.None
        val scrubberTopPadding = effectiveTopBarDp + 10.dp + effectivePageCounterDp + 12.dp
        AnimatedVisibility(
            visible = scrubberVisible,
            enter = slideInHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()) { -it } +
                fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = slideOutHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()) { -it } +
                fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
            modifier = Modifier
                .align(AbsoluteAlignment.CenterLeft)
                .padding(
                    top = scrubberTopPadding,
                    bottom = if (bottomBarVisible) effectiveBottomBarDp + 12.dp else navBarInsetBottom + 24.dp,
                ),
        ) {
            VerticalPageScrubberHandle(
                currentPage = if (isHandleDragging) handlePreviewPage else state.currentPage,
                pageCount = state.pageCount,
                barsVisible = state.barsVisible,
                isDragging = isHandleDragging,
                onDragStart = { startPage ->
                    isHandleDragging = true
                    handlePreviewPage = startPage
                    viewModel.setScrubbing(true)
                },
                onScrubToPage = { pageIdx ->
                    handlePreviewPage = pageIdx
                    scrubScrollCallback?.invoke(pageIdx)
                },
                onDragEnd = { finalPage ->
                    isHandleDragging = false
                    scrubScrollCallback?.invoke(finalPage)
                    viewModel.setScrubbing(false, finalPage)
                },
            )
        }

        // Floating contextual toolbar when an existing annotation is selected
        val selectedAnnot = state.selectedAnnotation
        AnimatedVisibility(
            visible = selectedAnnot != null && inlineFreeTextSession == null && state.hiddenAnnotObjNum == null,
            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (bottomBarVisible) effectiveBottomBarDp + 12.dp - navBarInsetBottom else 24.dp, start = 12.dp, end = 12.dp),
        ) {
            LaunchedEffect(selectedAnnot?.pageIndex, selectedAnnot?.objNum) {
                extractAnnotJob?.cancel()
                isExtractingAnnotText = false
            }
            selectedAnnot?.let { sel ->
                SelectedAnnotationToolbar(
                    annot = sel,
                    isExtractingText = isExtractingAnnotText,
                    onChangeColor = { rgb ->
                        viewModel.updateAnnotation(sel) { it.copy(colorRgb = rgb) }
                    },
                    onUpdateStyle = { fill, border, width, opacity ->
                        viewModel.updateAnnotation(sel) {
                            it.copy(fillColorRgb = fill, borderColorRgb = border, borderWidth = width, opacity = opacity)
                        }
                    },
                    onEditInline = {
                        inlineFreeTextSession = InlineFreeTextSession(
                            pageIndex = sel.pageIndex,
                            existing = sel,
                            rect = sel.rect,
                            initialText = sel.contents,
                            initialStyle = ToolStyle(
                                colorRgb = sel.colorRgb,
                                fillColorRgb = sel.fillColorRgb,
                                borderColorRgb = sel.borderColorRgb,
                                borderWidth = sel.borderWidth,
                                opacity = sel.opacity,
                                fontSize = sel.fontSize,
                                alignment = sel.alignment,
                            ),
                        )
                    },
                    onOpenNote = { noteTargetRef = sel.pageIndex to sel.objNum },
                    onCopyText = {
                        if (!sel.type.isTextMarkup) {
                            copyText(context, sel.contents)
                            scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.rdr_copied)) }
                        } else if (!isExtractingAnnotText) {
                            extractAnnotJob?.cancel()
                            isExtractingAnnotText = true
                            extractAnnotJob = scope.launch {
                                try {
                                    val result = viewModel.extractAnnotationText(sel)
                                    val extracted = result.getOrNull().orEmpty()
                                    val messageRes = when {
                                        result.isFailure -> R.string.rdr_ocr_failed
                                        extracted.isBlank() -> R.string.rdr_ocr_empty
                                        else -> {
                                            copyText(context, extracted)
                                            R.string.rdr_copied
                                        }
                                    }
                                    scope.launch { snackbarHostState.showSnackbar(context.getString(messageRes)) }
                                } finally {
                                    isExtractingAnnotText = false
                                }
                            }
                        }
                    },
                    onDelete = { viewModel.deleteAnnotation(sel) },
                )
            }
        }

        // Inline FreeText editor overlay (create or edit directly in place)
        inlineFreeTextSession?.let { ftSession ->
            InlineFreeTextEditorOverlay(
                session = ftSession,
                onCommit = { txt, style ->
                    val existing = ftSession.existing
                    if (existing != null) {
                        viewModel.updateAnnotation(existing) {
                            it.copy(
                                colorRgb = style.colorRgb,
                                fillColorRgb = style.fillColorRgb,
                                borderColorRgb = style.borderColorRgb,
                                fontSize = style.fontSize,
                                alignment = style.alignment,
                                contents = txt,
                                rect = ftSession.rect,
                            )
                        }
                    } else {
                        viewModel.createAnnotation(
                            pageIndex = ftSession.pageIndex,
                            type = AnnotationType.FREE_TEXT,
                            rect = ftSession.rect,
                            contents = txt,
                            style = style,
                            selectAfterCreate = true,
                        )
                    }
                    inlineFreeTextSession = null
                },
                onCancel = { inlineFreeTextSession = null },
            )
        }

        // Docked Bottom Bar: shown only during Annotate Mode (all reading controls live in the Top Bar)
        AnimatedVisibility(
            visible = bottomBarVisible,
            enter = slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } +
                fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = slideOutVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } +
                fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        if (size.height > 0 && bottomBarVisible) bottomBarHeightPx = size.height
                    },
            ) {
                AnnotateBottomDock(
                    activeTool = state.activeTool,
                    activeStyle = state.activeToolStyle,
                    canUndo = state.canUndo,
                    canRedo = state.canRedo,
                    eraserMode = state.annotationPrefs.eraserMode,
                    eraserRadiusPt = state.annotationPrefs.eraserRadiusPt,
                    onSelectTool = viewModel::setActiveTool,
                    onUpdateStyle = viewModel::updateActiveToolStyle,
                    onUndo = viewModel::undo,
                    onRedo = viewModel::redo,
                    onSetEraserMode = viewModel::setEraserMode,
                    onSetEraserRadius = viewModel::setEraserRadiusPt,
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (bottomBarVisible) 88.dp else 20.dp),
        )
    }

    // Bottom sheets & dialogs
    if (showNavSheet) {
        NavigationPanelSheet(
            outline = state.outline,
            bookmarks = state.bookmarks,
            annotations = state.allAnnotations,
            onJumpToPage = viewModel::jumpToPage,
            onDeleteBookmark = viewModel::deleteBookmark,
            onEditAnnotation = { noteTargetRef = it.pageIndex to it.objNum },
            onDeleteAnnotation = viewModel::deleteAnnotation,
            onDismiss = { showNavSheet = false },
        )
    }

    if (showSearchSheet) {
        SearchSheet(
            query = state.searchQuery,
            isSearching = state.isSearching,
            results = state.searchResults,
            onQueryChange = viewModel::runSearch,
            onJumpToPage = viewModel::jumpToPage,
            onDismiss = { showSearchSheet = false },
        )
    }

    pendingNotePlacement?.let { (pageIdx, pt) ->
        AnnotationEditorDialog(
            title = stringResource(R.string.rdr_note_dialog_title),
            initialText = "",
            initialColorRgb = state.annotationPrefs.styleFor(AnnotTool.STICKY_NOTE).colorRgb,
            onSave = { text, rgb ->
                if (text.isNotBlank()) {
                    viewModel.createAnnotation(
                        pageIndex = pageIdx,
                        type = AnnotationType.STICKY_NOTE,
                        rect = NormalizedRect(pt.x, pt.y, (pt.x + 0.05f).coerceAtMost(1f), (pt.y + 0.05f).coerceAtMost(1f)),
                        contents = text.trim(),
                        style = state.annotationPrefs.styleFor(AnnotTool.STICKY_NOTE).copy(colorRgb = rgb),
                    )
                }
                pendingNotePlacement = null
            },
            onDismiss = { pendingNotePlacement = null },
        )
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text(stringResource(R.string.rdr_discard_title)) },
            text = { Text(stringResource(R.string.rdr_discard_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardConfirm = false
                        pendingSelection = null
                        inlineFreeTextSession = null
                        pendingNotePlacement = null
                        noteTargetRef = null
                        viewModel.discardAnnotateMode()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.rdr_discard_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text(stringResource(R.string.rdr_keep_editing))
                }
            },
        )
    }

    noteTargetRef?.let { (pageIdx, objNum) ->
        val targetAnnot = state.allAnnotations.firstOrNull { it.pageIndex == pageIdx && it.objNum == objNum }
        if (targetAnnot != null) {
            AnnotationNoteSheet(
                annotation = targetAnnot,
                onSaveNote = { newText ->
                    viewModel.updateAnnotation(targetAnnot) { it.copy(contents = newText) }
                },
                onDelete = { viewModel.deleteAnnotation(targetAnnot) },
                onDismiss = { noteTargetRef = null },
            )
        } else {
            noteTargetRef = null
        }
    }
}

@Composable
private fun ReaderPageItem(
    pageIndex: Int,
    state: ReaderUiState,
    viewModel: ReaderViewModel,
    viewportZoomProvider: () -> ViewportZoomState,
    viewportCoordsProvider: () -> LayoutCoordinates?,
    inlineEditAnnotObjNum: Int?,
    isTwoFingerPaging: Boolean,
    isScrubbing: Boolean = false,
    onTapPlaceNote: (Int, NormalizedPoint) -> Unit,
    onTapPlaceFreeText: (Int, NormalizedPoint) -> Unit,
    onTextSelected: (PendingTextSelection) -> Unit,
    activeTextSelection: PendingTextSelection?,
    onApplySelectionMarkup: (PendingTextSelection, AnnotationType) -> Unit,
    isExtractingSelectionText: Boolean = false,
    onCopySelection: (PendingTextSelection) -> Unit,
    onShareSelection: (PendingTextSelection) -> Unit,
    onDismissSelection: () -> Unit,
) {
    val dims = state.pageDimensions[pageIndex] ?: PageDimensions(595f, 842f)
    val isCropReady = !state.cropSettings.autoCrop || state.smartCrops.containsKey(pageIndex)
    LaunchedEffect(pageIndex, state.cropSettings.autoCrop, isScrubbing) {
        if (!isScrubbing) viewModel.ensurePagePrepared(pageIndex)
    }
    val cropRect = state.effectiveCropRectForPage(pageIndex)
    val placeholderColor = Color(state.themeConfig.effectiveBgRgb or 0xFF000000.toInt())

    Surface(
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        ReaderPageView(
            pageIndex = pageIndex,
            dims = dims,
            cropRect = cropRect,
            isCropReady = isCropReady,
            renderEpoch = state.renderEpoch,
            pageRevision = state.pageRevisions[pageIndex] ?: 0,
            placeholderBgColor = placeholderColor,
            activeTool = state.activeTool,
            activeStyle = state.activeToolStyle,
            eraserRadiusPt = state.annotationPrefs.eraserRadiusPt,
            straightenHighlighter = state.straightenHighlighter,
            annotations = state.annotationsByPage[pageIndex].orEmpty(),
            pendingOverlays = state.pendingOverlaysByPage[pageIndex].orEmpty(),
            selectedAnnotation = state.selectedAnnotation,
            activeTextSelection = activeTextSelection,
            isTwoFingerPaging = isTwoFingerPaging,
            isScrubbing = isScrubbing,
            hiddenAnnotObjNum = state.hiddenAnnotObjNum,
            inlineEditAnnotObjNum = inlineEditAnnotObjNum,
            getCachedCleanBitmap = viewModel::getCachedCleanBitmap,
            fetchCleanBitmap = viewModel::getOrRenderCleanBitmap,
            getCachedPageBitmap = viewModel::getCachedPageBitmap,
            getCachedPreviewBitmap = viewModel::getCachedPreviewBitmap,
            renderPreviewBitmap = viewModel::renderPreviewBitmap,
            renderBitmap = viewModel::renderPageBitmap,
            renderPageRegion = viewModel::renderPageRegionBitmap,
            viewportZoomProvider = viewportZoomProvider,
            viewportCoordsProvider = viewportCoordsProvider,
            onPageRevisionRendered = viewModel::onPageRevisionRendered,
            readingDirection = state.readingDirection,
            loadHitboxes = viewModel::getPageTextHitboxes,
            loadVisualBoxes = viewModel::getScannedTextBoxes,
            onToggleBars = viewModel::toggleBars,
            onSelectAnnotation = viewModel::selectAnnotation,
            onStartDraggingAnnot = { objNum -> viewModel.setDraggingAnnotation(objNum) },
            onCommitMoveResize = { annot, newRect, ls, le, strokes ->
                viewModel.updateAnnotation(annot) {
                    it.copy(
                        rect = newRect,
                        lineStart = ls,
                        lineEnd = le,
                        inkStrokes = strokes,
                    )
                }
            },
            onTapPlaceNote = onTapPlaceNote,
            onTapPlaceFreeText = onTapPlaceFreeText,
            onErasePath = viewModel::eraseAlongPath,
            onTextSelected = onTextSelected,
            onApplySelectionMarkup = onApplySelectionMarkup,
            isExtractingSelectionText = isExtractingSelectionText,
            onCopySelection = onCopySelection,
            onShareSelection = onShareSelection,
            onDismissSelection = onDismissSelection,
            onCommitInk = { page, pts, bounds ->
                val isFreehandHighlighter = state.activeTool == AnnotTool.INK_HIGHLIGHT
                viewModel.createAnnotation(
                    pageIndex = page,
                    type = if (isFreehandHighlighter) AnnotationType.INK_HIGHLIGHT else AnnotationType.INK,
                    rect = bounds,
                    inkStrokes = listOf(pts),
                )
            },
            onCommitShape = { page, type, bounds, ls, le ->
                viewModel.createAnnotation(
                    pageIndex = page,
                    type = type,
                    rect = bounds,
                    lineStart = ls,
                    lineEnd = le,
                )
            },
        )
    }
}

@Composable
private fun SaveStatusCaption(
    status: SaveStatus,
    onSaveCopy: () -> Unit,
) {
    when (status) {
        SaveStatus.Idle, SaveStatus.Saving, is SaveStatus.Saved -> Unit
        SaveStatus.ReadOnlyNeedsCopy -> TextButton(
            onClick = onSaveCopy,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.height(22.dp),
        ) {
            Text(
                text = stringResource(R.string.rdr_save_copy),
                style = MaterialTheme.typography.labelSmallEmphasized,
            )
        }
        is SaveStatus.Error -> Text(
            text = status.message,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private data class ScrollSnapshot(
    val centerPage: Int,
    val anchorPage: Int,
    val offsetFraction: Float,
)

private fun findScrollSnapshot(listState: LazyListState, pageCount: Int): ScrollSnapshot? {
    val layoutInfo = listState.layoutInfo
    val items = layoutInfo.visibleItemsInfo
    if (items.isEmpty() || pageCount <= 0) return null

    val centerPage = findCenterPageIndex(listState, pageCount)
    val firstIndex = listState.firstVisibleItemIndex
    val firstOffset = listState.firstVisibleItemScrollOffset
    val firstItem = items.firstOrNull { it.index == firstIndex } ?: items.first()
    val anchorItem = if (firstItem.size > 0 && firstOffset >= firstItem.size) {
        items.firstOrNull { it.index == firstItem.index + 1 }
    } else {
        firstItem
    }
    val anchorPage = (anchorItem?.index ?: firstIndex).coerceIn(0, pageCount - 1)
    val rawFraction = if (anchorItem != null && anchorItem.size > 0 && anchorItem.index == firstItem.index) {
        firstOffset.toFloat() / anchorItem.size.toFloat()
    } else {
        0f
    }
    val quantizedFraction = (rawFraction.coerceIn(0f, 1f) * 1000f).roundToInt() / 1000f
    return ScrollSnapshot(
        centerPage = centerPage,
        anchorPage = anchorPage,
        offsetFraction = quantizedFraction,
    )
}

private fun findCenterPageIndex(listState: LazyListState, pageCount: Int): Int {
    val layoutInfo = listState.layoutInfo
    val items = layoutInfo.visibleItemsInfo
    if (items.isEmpty() || pageCount <= 0) return 0

    // Treat the final page as active when scrolled to the bottom even if shorter than half the viewport.
    val lastItem = items.last()
    if (!listState.canScrollForward &&
        lastItem.index == pageCount - 1 &&
        lastItem.offset + lastItem.size <= layoutInfo.viewportEndOffset
    ) {
        return lastItem.index
    }

    val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
    val containing = items.firstOrNull { item ->
        item.offset <= viewportCenter && item.offset + item.size >= viewportCenter
    }
    if (containing != null) return containing.index

    // When viewportCenter sits inside the inter-page gap, pick the page whose midpoint is closest.
    return items.minByOrNull { item ->
        abs((item.offset + item.size / 2) - viewportCenter)
    }?.index ?: listState.firstVisibleItemIndex
}

@Composable
private fun VerticalPageScrubberHandle(
    currentPage: Int,
    pageCount: Int,
    barsVisible: Boolean,
    isDragging: Boolean,
    onDragStart: (Int) -> Unit,
    onScrubToPage: (Int) -> Unit,
    onDragEnd: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val maxPageIndex = (pageCount - 1).coerceAtLeast(1)
    val density = LocalDensity.current
    val motion = MaterialTheme.motionScheme
    val scrubberDesc = stringResource(R.string.rdr_page_scrubber)

    var dragFraction by remember { mutableFloatStateOf(currentPage.toFloat() / maxPageIndex) }
    val latestPage by rememberUpdatedState(currentPage)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnScrubToPage by rememberUpdatedState(onScrubToPage)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)

    val displayedFraction = if (isDragging) {
        dragFraction
    } else {
        (currentPage.toFloat() / maxPageIndex).coerceIn(0f, 1f)
    }

    val thumbWidth by animateDpAsState(
        targetValue = when {
            isDragging -> 28.dp
            barsVisible -> 22.dp
            else -> 16.dp
        },
        animationSpec = motion.fastSpatialSpec(),
        label = "thumbWidth",
    )
    val thumbHeight by animateDpAsState(
        targetValue = when {
            isDragging -> 58.dp
            barsVisible -> 52.dp
            else -> 44.dp
        },
        animationSpec = motion.fastSpatialSpec(),
        label = "thumbHeight",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = motion.fastEffectsSpec(),
        label = "thumbColor",
    )
    val gripColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = motion.fastEffectsSpec(),
        label = "gripColor",
    )

    // Keep physical left-edge alignment independent of RTL/LTR locale.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            modifier = modifier
                .fillMaxHeight()
                .width(44.dp),
        ) {
            val thumbHeightPx = with(density) { thumbHeight.toPx() }
            val trackHeightPx = constraints.maxHeight.toFloat()
            val maxTravelPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
            val latestMaxTravelPx by rememberUpdatedState(maxTravelPx)
            val thumbOffsetY = (displayedFraction * maxTravelPx).roundToInt()

            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.offset { IntOffset(x = 0, y = thumbOffsetY) },
            ) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .size(width = 40.dp, height = 58.dp)
                        .semantics { contentDescription = scrubberDesc }
                        // Key only on pageCount so animating thumb size never restarts the drag gesture.
                        .pointerInput(pageCount) {
                            var lastEmittedPage = -1
                            detectVerticalDragGestures(
                                onDragStart = {
                                    val startPage = latestPage.coerceIn(0, maxPageIndex)
                                    dragFraction = startPage.toFloat() / maxPageIndex
                                    lastEmittedPage = startPage
                                    latestOnDragStart(startPage)
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    val travel = latestMaxTravelPx.coerceAtLeast(1f)
                                    dragFraction = (dragFraction + dragAmount / travel).coerceIn(0f, 1f)
                                    val targetPage = (dragFraction * maxPageIndex).roundToInt().coerceIn(0, maxPageIndex)
                                    if (targetPage != lastEmittedPage) {
                                        lastEmittedPage = targetPage
                                        latestOnScrubToPage(targetPage)
                                    }
                                },
                                onDragEnd = {
                                    val finalPage = (dragFraction * maxPageIndex).roundToInt().coerceIn(0, maxPageIndex)
                                    latestOnDragEnd(finalPage)
                                },
                                onDragCancel = {
                                    val finalPage = (dragFraction * maxPageIndex).roundToInt().coerceIn(0, maxPageIndex)
                                    latestOnDragEnd(finalPage)
                                },
                            )
                        },
                ) {
                    val thumbShape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(width = thumbWidth, height = thumbHeight)
                            .clip(thumbShape)
                            .background(thumbColor)
                            .border(
                                width = if (isDragging) 0.dp else 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                                shape = thumbShape,
                            ),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            repeat(3) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 8.dp, height = 2.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(gripColor),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun copyText(context: Context, text: String) {
    if (text.isBlank()) return
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Asfara", text))
}

private fun shareText(context: Context, text: String) {
    if (text.isBlank()) return
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, null))
}
