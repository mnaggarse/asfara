@file:OptIn(ExperimentalMaterial3Api::class)

package com.mnaggarse.kotoby.feature.reader

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FlexibleBottomAppBar
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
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
import com.mnaggarse.kotoby.core.designsystem.components.KotobyEmptyState
import com.mnaggarse.kotoby.core.designsystem.components.KotobyLoadingOverlay
import com.mnaggarse.kotoby.core.designsystem.icons.KotobyIcons
import com.mnaggarse.kotoby.core.designsystem.theme.AnnotationColorSwatches
import com.mnaggarse.kotoby.core.model.AnnotTool
import com.mnaggarse.kotoby.core.model.AnnotationType
import com.mnaggarse.kotoby.core.model.NormalizedPoint
import com.mnaggarse.kotoby.core.model.NormalizedRect
import com.mnaggarse.kotoby.core.model.PageDimensions
import com.mnaggarse.kotoby.core.model.PageScrollMode
import com.mnaggarse.kotoby.core.model.PdfAnnotation
import com.mnaggarse.kotoby.core.model.ReadingDirection
import kotlinx.coroutines.Job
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
    val focusRequester = remember { FocusRequester() }

    var showCropSheet by rememberSaveable { mutableStateOf(false) }
    var showColorsSheet by rememberSaveable { mutableStateOf(false) }
    var showNavSheet by rememberSaveable { mutableStateOf(false) }
    var showSearchSheet by rememberSaveable { mutableStateOf(false) }
    var annotateBarExpanded by rememberSaveable { mutableStateOf(false) }
    var colorMenuExpanded by remember { mutableStateOf(false) }
    var strokeSizeMenuExpanded by remember { mutableStateOf(false) }

    var pendingNotePlacement by remember { mutableStateOf<Pair<Int, NormalizedPoint>?>(null) }
    var pendingFreeTextPlacement by remember { mutableStateOf<Pair<Int, NormalizedPoint>?>(null) }
    var pendingSelection by remember { mutableStateOf<PendingTextSelection?>(null) }
    var editingAnnotation by remember { mutableStateOf<PdfAnnotation?>(null) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffsetX by remember { mutableFloatStateOf(0f) }
    var panOffsetY by remember { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }
    var isHandleDragging by remember { mutableStateOf(false) }
    var handlePreviewPage by remember { mutableIntStateOf(0) }
    var scrubScrollCallback by remember { mutableStateOf<((Int) -> Unit)?>(null) }

    val density = LocalDensity.current
    val view = LocalView.current
    val topBarVisible = state.barsVisible && !state.isLoading && !state.needsPassword
    val bottomBarVisible = (state.barsVisible || state.activeTool != AnnotTool.NONE) &&
        !state.isLoading && !state.needsPassword && state.pageCount > 0
    val showSystemStatusBar = state.barsVisible || state.isLoading || state.needsPassword || state.error != ReaderError.None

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
    val contentTopPadding by animateDpAsState(
        targetValue = if (topBarVisible) effectiveTopBarDp + 8.dp else 8.dp,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "contentTopPadding",
    )
    val contentBottomPadding by animateDpAsState(
        targetValue = if (bottomBarVisible) effectiveBottomBarDp + 8.dp else 8.dp,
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

    // Keep screen on & brightness override
    DisposableEffect(activity, state.keepScreenOn) {
        if (activity != null && state.keepScreenOn) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.let { act ->
                act.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                act.window.attributes = act.window.attributes.apply {
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
        }
    }

    LaunchedEffect(activity, state.brightnessOverride) {
        if (activity != null) {
            activity.window.attributes = activity.window.attributes.apply {
                screenBrightness = if (state.brightnessOverride >= 0f) {
                    state.brightnessOverride.coerceIn(0.05f, 1f)
                } else {
                    WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
        }
    }

    // Flush unsaved edits when leaving foreground
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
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
                is ReaderEvent.JumpToPage -> Unit
            }
        }
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val backdropColor = Color(state.themeConfig.effectiveBgRgb or 0xFF000000.toInt())
        .let { if (state.themeConfig.colorMode.twilightEnabled) it else Color(0xFFE7E2DC) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backdropColor)
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                if (!state.volumeKeysPaging || event.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onKeyEvent false
                when (event.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_VOLUME_DOWN -> {
                        viewModel.jumpToPage(state.currentPage + 1)
                        true
                    }
                    KeyEvent.KEYCODE_VOLUME_UP -> {
                        viewModel.jumpToPage(state.currentPage - 1)
                        true
                    }
                    else -> false
                }
            },
    ) {
        when {
            state.isLoading -> {
                KotobyLoadingOverlay(message = stringResource(R.string.rdr_loading))
            }
            state.needsPassword -> {
                PasswordPromptDialog(
                    wrongPassword = state.wrongPassword,
                    onSubmit = viewModel::submitPassword,
                    onCancel = onBack,
                )
            }
            state.error is ReaderError.FileMissing -> {
                KotobyEmptyState(
                    icon = KotobyIcons.Book,
                    title = stringResource(R.string.rdr_file_missing),
                    subtitle = "",
                    actionLabel = stringResource(R.string.rdr_back),
                    onAction = onBack,
                )
            }
            state.error is ReaderError.OpenFailed -> {
                val msg = (state.error as ReaderError.OpenFailed).message
                KotobyEmptyState(
                    icon = KotobyIcons.Book,
                    title = stringResource(R.string.rdr_error_prefix, msg),
                    subtitle = "",
                    actionLabel = stringResource(R.string.rdr_back),
                    onAction = onBack,
                )
            }
            state.pageCount > 0 -> {
                if (state.reflowEnabled) {
                    ReflowReadingView(
                        paragraphs = state.reflowParagraphs,
                        themeConfig = state.themeConfig,
                        fontSizeSp = state.reflowFontSizeSp,
                        onFontSizeChange = viewModel::setReflowFontSize,
                        modifier = Modifier.pointerInput(Unit) {
                            detectTapGestures(onTap = { viewModel.toggleBars() })
                        },
                    )
                } else {
                    val latestContainerSize by rememberUpdatedState(containerSize)
                    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
                        if (state.activeTool != AnnotTool.NONE && state.activeTool != AnnotTool.ERASER && zoomChange == 1f) {
                            return@rememberTransformableState
                        }
                        val nextScale = (zoomScale * zoomChange).coerceIn(1f, 4f)
                        zoomScale = nextScale
                        if (nextScale > 1.01f) {
                            val size = latestContainerSize
                            val maxX = if (size.width > 0) (size.width * (nextScale - 1f)) / 2f else 0f
                            val maxY = if (size.height > 0) (size.height * (nextScale - 1f)) / 2f else 0f
                            panOffsetX = (panOffsetX + panChange.x).coerceIn(-maxX, maxX)
                            panOffsetY = (panOffsetY + panChange.y).coerceIn(-maxY, maxY)
                        } else {
                            panOffsetX = 0f
                            panOffsetY = 0f
                        }
                    }

                    val pageZoomModifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { containerSize = it }
                        .transformable(
                            state = transformState,
                            enabled = state.activeTool == AnnotTool.NONE || zoomScale > 1.05f,
                        )
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffsetX
                            translationY = panOffsetY
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (zoomScale > 1.1f) {
                                        zoomScale = 1f
                                        panOffsetX = 0f
                                        panOffsetY = 0f
                                    } else {
                                        zoomScale = 2.2f
                                        panOffsetX = 0f
                                        panOffsetY = 0f
                                    }
                                },
                            )
                        }

                    if (state.scrollMode == PageScrollMode.VERTICAL_CONTINUOUS) {
                        val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.currentPage)
                        val latestPageCount by rememberUpdatedState(state.pageCount)
                        val latestDragging by rememberUpdatedState(isHandleDragging)
                        var scrubJob by remember { mutableStateOf<Job?>(null) }

                        DisposableEffect(listState) {
                            scrubScrollCallback = { pageIdx ->
                                scrubJob?.cancel()
                                scrubJob = scope.launch {
                                    listState.scrollToItem(pageIdx)
                                }
                            }
                            onDispose {
                                scrubJob?.cancel()
                                scrubScrollCallback = null
                            }
                        }
                        LaunchedEffect(listState) {
                            snapshotFlow { findCenterPageIndex(listState, latestPageCount) }
                                .distinctUntilChanged()
                                .collect { centerPage ->
                                    if (!latestDragging) viewModel.onPageChanged(centerPage)
                                }
                        }
                        LaunchedEffect(Unit) {
                            viewModel.events.collect { ev ->
                                if (ev is ReaderEvent.JumpToPage) {
                                    listState.scrollToItem(ev.pageIndex)
                                }
                            }
                        }

                        LazyColumn(
                            state = listState,
                            userScrollEnabled = zoomScale <= 1.05f && state.activeTool == AnnotTool.NONE && !isHandleDragging,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(
                                top = contentTopPadding,
                                bottom = contentBottomPadding,
                            ),
                            modifier = pageZoomModifier,
                        ) {
                            items(state.pageCount, key = { it }) { pageIdx ->
                                ReaderPageItem(
                                    pageIndex = pageIdx,
                                    state = state,
                                    viewModel = viewModel,
                                    onTapPlaceNote = { p, pt -> pendingNotePlacement = p to pt },
                                    onTapPlaceFreeText = { p, pt -> pendingFreeTextPlacement = p to pt },
                                    onTapAnnotation = { editingAnnotation = it },
                                    onTextSelected = { pendingSelection = it },
                                )
                            }
                        }
                    } else {
                        val pagerState = rememberPagerState(
                            initialPage = state.currentPage,
                            pageCount = { state.pageCount },
                        )
                        val latestDragging by rememberUpdatedState(isHandleDragging)
                        var scrubJob by remember { mutableStateOf<Job?>(null) }

                        DisposableEffect(pagerState) {
                            scrubScrollCallback = { pageIdx ->
                                scrubJob?.cancel()
                                scrubJob = scope.launch {
                                    pagerState.scrollToPage(pageIdx)
                                }
                            }
                            onDispose {
                                scrubJob?.cancel()
                                scrubScrollCallback = null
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
                        CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
                            HorizontalPager(
                                state = pagerState,
                                beyondViewportPageCount = 1,
                                userScrollEnabled = zoomScale <= 1.05f && state.activeTool == AnnotTool.NONE && !isHandleDragging,
                                modifier = pageZoomModifier,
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
                                        onTapPlaceNote = { p, pt -> pendingNotePlacement = p to pt },
                                        onTapPlaceFreeText = { p, pt -> pendingFreeTextPlacement = p to pt },
                                        onTapAnnotation = { editingAnnotation = it },
                                        onTextSelected = { pendingSelection = it },
                                    )
                                }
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
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        if (size.height > 0 && topBarVisible) topBarHeightPx = size.height
                    },
            ) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = {
                            viewModel.flushSave()
                            onBack()
                        }, shapes = IconButtonDefaults.shapes()) {
                            Icon(KotobyIcons.Back, contentDescription = stringResource(R.string.rdr_back))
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
                        if (state.supportsTextExtraction) {
                            IconButton(onClick = { showSearchSheet = true }, shapes = IconButtonDefaults.shapes()) {
                                Icon(KotobyIcons.Search, contentDescription = stringResource(R.string.rdr_search))
                            }
                        }
                        IconButton(onClick = viewModel::toggleBookmarkCurrentPage, shapes = IconButtonDefaults.shapes()) {
                            Icon(
                                imageVector = if (state.isCurrentPageBookmarked) KotobyIcons.BookmarkFilled else KotobyIcons.Bookmark,
                                contentDescription = stringResource(R.string.rdr_bookmark),
                                tint = if (state.isCurrentPageBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(onClick = { showNavSheet = true }, shapes = IconButtonDefaults.shapes()) {
                            Icon(KotobyIcons.Toc, contentDescription = stringResource(R.string.rdr_toc))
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

        // Quick Text Selection Action Bar
        pendingSelection?.let { sel ->
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 16.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = {
                        viewModel.createAnnotation(sel.pageIndex, AnnotationType.HIGHLIGHT, sel.bounds, sel.text, sel.quadRects)
                        pendingSelection = null
                    }) { Icon(KotobyIcons.Highlight, contentDescription = stringResource(R.string.rdr_tool_highlight)) }
                    IconButton(onClick = {
                        viewModel.createAnnotation(sel.pageIndex, AnnotationType.UNDERLINE, sel.bounds, sel.text, sel.quadRects)
                        pendingSelection = null
                    }) { Icon(KotobyIcons.Underline, contentDescription = stringResource(R.string.rdr_tool_underline)) }
                    IconButton(onClick = {
                        viewModel.createAnnotation(sel.pageIndex, AnnotationType.STRIKEOUT, sel.bounds, sel.text, sel.quadRects)
                        pendingSelection = null
                    }) { Icon(KotobyIcons.StrikeOut, contentDescription = stringResource(R.string.rdr_tool_strikeout)) }
                    IconButton(onClick = {
                        copyText(context, sel.text)
                        scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.rdr_copied)) }
                        pendingSelection = null
                    }) { Icon(KotobyIcons.Copy, contentDescription = stringResource(R.string.rdr_copy)) }
                    IconButton(onClick = {
                        shareText(context, sel.text)
                        pendingSelection = null
                    }) { Icon(KotobyIcons.Share, contentDescription = stringResource(R.string.rdr_share)) }
                    IconButton(onClick = { pendingSelection = null }) {
                        Icon(KotobyIcons.Close, contentDescription = stringResource(R.string.rdr_cancel))
                    }
                }
            }
        }

        // Left-edge vertical page scrubber handle (always on the physical left side, hides with bars)
        val scrubberVisible = (state.barsVisible || isHandleDragging) &&
            state.pageCount > 1 && !state.isLoading && !state.needsPassword && !state.reflowEnabled && state.error == ReaderError.None
        AnimatedVisibility(
            visible = scrubberVisible,
            enter = slideInHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()) { -it } +
                fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = slideOutHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()) { -it } +
                fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
            modifier = Modifier
                .align(AbsoluteAlignment.CenterLeft)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(top = 72.dp, bottom = 92.dp),
        ) {
            VerticalPageScrubberHandle(
                currentPage = if (isHandleDragging) handlePreviewPage else state.currentPage,
                pageCount = state.pageCount,
                barsVisible = state.barsVisible,
                isDragging = isHandleDragging,
                onDragStart = { startPage ->
                    isHandleDragging = true
                    handlePreviewPage = startPage
                },
                onScrubToPage = { pageIdx ->
                    handlePreviewPage = pageIdx
                    scrubScrollCallback?.invoke(pageIdx)
                },
                onDragEnd = { finalPage ->
                    isHandleDragging = false
                    scrubScrollCallback?.invoke(finalPage)
                    viewModel.onPageChanged(finalPage)
                },
            )
        }

        // Docked Bottom Bar (flush with bottom edge, edge-to-edge under system navigation bar)
        AnimatedVisibility(
            visible = bottomBarVisible,
            enter = slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } +
                fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = slideOutVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } +
                fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        if (size.height > 0 && bottomBarVisible) bottomBarHeightPx = size.height
                    },
            ) {
                // Annotation tool strip docked right above the main bottom bar (single sleek row + color picker button)
                AnimatedVisibility(visible = annotateBarExpanded || state.activeTool != AnnotTool.NONE) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        ) {
                            ToolToggle(state.activeTool == AnnotTool.SELECT_TEXT, KotobyIcons.SelectText, R.string.rdr_tool_select) {
                                viewModel.setActiveTool(if (state.activeTool == AnnotTool.SELECT_TEXT) AnnotTool.NONE else AnnotTool.SELECT_TEXT)
                            }
                            ToolToggle(state.activeTool == AnnotTool.HIGHLIGHT, KotobyIcons.Highlight, R.string.rdr_tool_highlight) {
                                viewModel.setActiveTool(if (state.activeTool == AnnotTool.HIGHLIGHT) AnnotTool.NONE else AnnotTool.HIGHLIGHT)
                            }
                            ToolToggle(state.activeTool == AnnotTool.UNDERLINE, KotobyIcons.Underline, R.string.rdr_tool_underline) {
                                viewModel.setActiveTool(if (state.activeTool == AnnotTool.UNDERLINE) AnnotTool.NONE else AnnotTool.UNDERLINE)
                            }
                            ToolToggle(state.activeTool == AnnotTool.STRIKEOUT, KotobyIcons.StrikeOut, R.string.rdr_tool_strikeout) {
                                viewModel.setActiveTool(if (state.activeTool == AnnotTool.STRIKEOUT) AnnotTool.NONE else AnnotTool.STRIKEOUT)
                            }
                            ToolToggle(state.activeTool == AnnotTool.INK, KotobyIcons.DrawInk, R.string.rdr_tool_ink) {
                                viewModel.setActiveTool(if (state.activeTool == AnnotTool.INK) AnnotTool.NONE else AnnotTool.INK)
                            }
                            ToolToggle(state.activeTool == AnnotTool.INK_HIGHLIGHT, KotobyIcons.HighlighterPen, R.string.rdr_tool_ink_highlight) {
                                viewModel.setActiveTool(if (state.activeTool == AnnotTool.INK_HIGHLIGHT) AnnotTool.NONE else AnnotTool.INK_HIGHLIGHT)
                            }
                            ToolToggle(state.activeTool == AnnotTool.STICKY_NOTE, KotobyIcons.StickyNote, R.string.rdr_tool_note) {
                                viewModel.setActiveTool(if (state.activeTool == AnnotTool.STICKY_NOTE) AnnotTool.NONE else AnnotTool.STICKY_NOTE)
                            }
                            ToolToggle(state.activeTool == AnnotTool.FREE_TEXT, KotobyIcons.FreeText, R.string.rdr_tool_freetext) {
                                viewModel.setActiveTool(if (state.activeTool == AnnotTool.FREE_TEXT) AnnotTool.NONE else AnnotTool.FREE_TEXT)
                            }
                            ToolToggle(state.activeTool == AnnotTool.ERASER, KotobyIcons.Eraser, R.string.rdr_tool_eraser) {
                                viewModel.setActiveTool(if (state.activeTool == AnnotTool.ERASER) AnnotTool.NONE else AnnotTool.ERASER)
                            }
                            // Stroke size picker button when Ink or freehand Highlighter pen is active
                            if (state.activeTool == AnnotTool.INK || state.activeTool == AnnotTool.INK_HIGHLIGHT) {
                                val isFreehandHighlighter = state.activeTool == AnnotTool.INK_HIGHLIGHT
                                val activeSize = if (isFreehandHighlighter) state.inkHighlightWidth else state.inkStrokeWidth
                                val sizeRange = if (isFreehandHighlighter) 4f..36f else 1f..10f
                                val dotDp = (activeSize / sizeRange.endInclusive * 18f).coerceIn(4f, 18f).dp
                                Box {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                        modifier = Modifier
                                            .height(36.dp)
                                            .clickable { strokeSizeMenuExpanded = true },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(dotDp)
                                                    .clip(CircleShape)
                                                    .background(Color(state.selectedColorRgb or 0xFF000000.toInt())),
                                            )
                                            Text(
                                                text = "${activeSize.roundToInt()}",
                                                style = MaterialTheme.typography.labelSmallEmphasized,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = strokeSizeMenuExpanded,
                                        onDismissRequest = { strokeSizeMenuExpanded = false },
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .width(220.dp)
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.rdr_stroke_width),
                                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                                )
                                                Text(
                                                    text = "${activeSize.roundToInt()} pt",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            val sizeSliderState = remember(isFreehandHighlighter) {
                                                SliderState(value = activeSize, trackRange = sizeRange)
                                            }
                                            Slider(
                                                state = sizeSliderState,
                                                onValueChange = { v ->
                                                    sizeSliderState.value = v
                                                    if (isFreehandHighlighter) viewModel.setInkHighlightWidth(v)
                                                    else viewModel.setInkStrokeWidth(v)
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                    }
                                }
                            }
                            // Color picker button next to annotation tools
                            Box {
                                val colorLabel = stringResource(R.string.rdr_annot_color)
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                        .semantics { contentDescription = colorLabel }
                                        .clickable { colorMenuExpanded = true },
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(Color(state.selectedColorRgb or 0xFF000000.toInt()))
                                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), CircleShape),
                                    )
                                }
                                DropdownMenu(
                                    expanded = colorMenuExpanded,
                                    onDismissRequest = { colorMenuExpanded = false },
                                ) {
                                    ColorSwatchRow(
                                        colorsRgb = AnnotationColorSwatches.map { (it and 0xFFFFFFL).toInt() },
                                        selectedRgb = state.selectedColorRgb,
                                        onSelect = { rgb ->
                                            viewModel.setSelectedColor(rgb)
                                            colorMenuExpanded = false
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                FlexibleBottomAppBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    windowInsets = BottomAppBarDefaults.windowInsets,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    IconButton(
                        onClick = { showCropSheet = true },
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(KotobyIcons.Crop, contentDescription = stringResource(R.string.rdr_crop_sheet_title))
                    }
                    IconButton(
                        onClick = { showColorsSheet = true },
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(KotobyIcons.Palette, contentDescription = stringResource(R.string.rdr_colors_sheet_title))
                    }
                    if (state.supportsTextExtraction) {
                        IconButton(
                            onClick = viewModel::toggleReflow,
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                imageVector = KotobyIcons.Reflow,
                                contentDescription = stringResource(R.string.rdr_reflow),
                                tint = if (state.reflowEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    IconButton(
                        onClick = viewModel::undo,
                        enabled = state.canUndo,
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(KotobyIcons.Undo, contentDescription = stringResource(R.string.rdr_undo))
                    }
                    IconButton(
                        onClick = viewModel::redo,
                        enabled = state.canRedo,
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(KotobyIcons.Redo, contentDescription = stringResource(R.string.rdr_redo))
                    }
                    val annotateActive = state.activeTool != AnnotTool.NONE || annotateBarExpanded
                    FilledIconToggleButton(
                        checked = annotateActive,
                        onCheckedChange = {
                            if (state.activeTool != AnnotTool.NONE) {
                                viewModel.setActiveTool(AnnotTool.NONE)
                                annotateBarExpanded = false
                            } else {
                                annotateBarExpanded = !annotateBarExpanded
                            }
                        },
                        shapes = IconButtonDefaults.toggleableShapes(),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = if (annotateActive) KotobyIcons.Check else KotobyIcons.Highlight,
                            contentDescription = stringResource(R.string.rdr_annotate),
                        )
                    }
                }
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
    if (showCropSheet) {
        CropAndNavigationSheet(
            cropSettings = state.cropSettings,
            scrollMode = state.scrollMode,
            readingDirection = state.readingDirection,
            onCropChange = viewModel::updateCropSettings,
            onScrollModeChange = viewModel::setScrollMode,
            onDirectionChange = viewModel::setReadingDirection,
            onDismiss = { showCropSheet = false },
        )
    }

    if (showColorsSheet) {
        ColorsAndBrightnessSheet(
            themeConfig = state.themeConfig,
            brightnessOverride = state.brightnessOverride,
            onThemeChange = viewModel::updateThemeConfig,
            onBrightnessChange = viewModel::setBrightnessOverride,
            onDismiss = { showColorsSheet = false },
        )
    }

    if (showNavSheet) {
        NavigationPanelSheet(
            outline = state.outline,
            bookmarks = state.bookmarks,
            annotations = state.allAnnotations,
            onJumpToPage = viewModel::jumpToPage,
            onDeleteBookmark = viewModel::deleteBookmark,
            onEditAnnotation = { editingAnnotation = it },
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
            initialColorRgb = state.selectedColorRgb,
            onSave = { text, rgb ->
                if (text.isNotBlank()) {
                    viewModel.createAnnotation(
                        pageIndex = pageIdx,
                        type = AnnotationType.STICKY_NOTE,
                        rect = NormalizedRect(pt.x, pt.y, (pt.x + 0.05f).coerceAtMost(1f), (pt.y + 0.05f).coerceAtMost(1f)),
                        contents = text.trim(),
                        colorRgb = rgb,
                    )
                }
                pendingNotePlacement = null
            },
            onDismiss = { pendingNotePlacement = null },
        )
    }

    pendingFreeTextPlacement?.let { (pageIdx, pt) ->
        AnnotationEditorDialog(
            title = stringResource(R.string.rdr_freetext_dialog_title),
            initialText = "",
            initialColorRgb = if (state.selectedColorRgb == 0xFEF08A) 0x1E293B else state.selectedColorRgb,
            onSave = { text, rgb ->
                if (text.isNotBlank()) {
                    viewModel.createAnnotation(
                        pageIndex = pageIdx,
                        type = AnnotationType.FREE_TEXT,
                        rect = NormalizedRect(
                            left = pt.x.coerceIn(0.02f, 0.72f),
                            top = pt.y.coerceIn(0.02f, 0.88f),
                            right = (pt.x + 0.36f).coerceAtMost(0.98f),
                            bottom = (pt.y + 0.08f).coerceAtMost(0.98f),
                        ),
                        contents = text.trim(),
                        colorRgb = rgb,
                    )
                }
                pendingFreeTextPlacement = null
            },
            onDismiss = { pendingFreeTextPlacement = null },
        )
    }

    editingAnnotation?.let { annot ->
        AnnotationEditorDialog(
            title = stringResource(R.string.rdr_edit_annot_title),
            initialText = annot.contents,
            initialColorRgb = annot.colorRgb,
            showDelete = true,
            onSave = { text, rgb ->
                viewModel.updateAnnotation(annot, rgb, text.trim())
                editingAnnotation = null
            },
            onDelete = {
                viewModel.deleteAnnotation(annot)
                editingAnnotation = null
            },
            onDismiss = { editingAnnotation = null },
        )
    }
}

@Composable
private fun ReaderPageItem(
    pageIndex: Int,
    state: ReaderUiState,
    viewModel: ReaderViewModel,
    onTapPlaceNote: (Int, NormalizedPoint) -> Unit,
    onTapPlaceFreeText: (Int, NormalizedPoint) -> Unit,
    onTapAnnotation: (PdfAnnotation) -> Unit,
    onTextSelected: (PendingTextSelection) -> Unit,
) {
    val dims = state.pageDimensions[pageIndex] ?: PageDimensions(595f, 842f)
    val isCropReady = !state.cropSettings.autoCrop || state.smartCrops.containsKey(pageIndex)
    LaunchedEffect(pageIndex, state.cropSettings.autoCrop) {
        viewModel.ensurePagePrepared(pageIndex)
    }
    val cropRect = state.effectiveCropRectForPage(pageIndex)
    val placeholderColor = Color(state.themeConfig.effectiveBgRgb or 0xFF000000.toInt())

    Surface(
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (cropRect.left > 0f || cropRect.right < 1f) 4.dp else 0.dp),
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
            selectedColorRgb = state.selectedColorRgb,
            inkStrokeWidth = if (state.activeTool == AnnotTool.INK_HIGHLIGHT) {
                state.inkHighlightWidth
            } else {
                state.inkStrokeWidth
            },
            annotations = state.annotationsByPage[pageIndex].orEmpty(),
            renderBitmap = viewModel::renderPageBitmap,
            loadHitboxes = viewModel::getPageTextHitboxes,
            onToggleBars = viewModel::toggleBars,
            onTapPlaceNote = onTapPlaceNote,
            onTapPlaceFreeText = onTapPlaceFreeText,
            onTapAnnotation = onTapAnnotation,
            onEraseAnnotation = viewModel::deleteAnnotation,
            onCommitMarkup = { page, type, quads, bounds, txt ->
                viewModel.createAnnotation(
                    pageIndex = page,
                    type = type,
                    rect = bounds,
                    contents = txt,
                    quadRects = quads,
                )
            },
            onTextSelected = onTextSelected,
            onCommitInk = { page, pts, bounds ->
                val isFreehandHighlighter = state.activeTool == AnnotTool.INK_HIGHLIGHT
                viewModel.createAnnotation(
                    pageIndex = page,
                    type = if (isFreehandHighlighter) AnnotationType.INK_HIGHLIGHT else AnnotationType.INK,
                    rect = bounds,
                    inkStrokes = listOf(pts),
                    borderWidth = if (isFreehandHighlighter) state.inkHighlightWidth else state.inkStrokeWidth,
                )
            },
        )
    }
}

@Composable
private fun ToolToggle(
    checked: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    labelRes: Int,
    onClick: () -> Unit,
) {
    FilledIconToggleButton(
        checked = checked,
        onCheckedChange = { onClick() },
        modifier = Modifier.size(36.dp),
    ) {
        Icon(icon, contentDescription = stringResource(labelRes), modifier = Modifier.size(18.dp))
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

    // Keep physical left-edge alignment and bubble placement independent of RTL/LTR locale.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            modifier = modifier
                .fillMaxHeight()
                .width(168.dp),
        ) {
            val thumbHeightPx = with(density) { thumbHeight.toPx() }
            val trackHeightPx = constraints.maxHeight.toFloat()
            val maxTravelPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
            val latestMaxTravelPx by rememberUpdatedState(maxTravelPx)
            val thumbOffsetY = (displayedFraction * maxTravelPx).roundToInt()

            // Handle thumb + adjacent opaque page indicator (X / Y) placed 6dp from the visible handle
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

                val badgeContainerColor by animateColorAsState(
                    targetValue = if (isDragging) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    animationSpec = motion.fastEffectsSpec(),
                    label = "badgeContainerColor",
                )
                val badgeContentColor by animateColorAsState(
                    targetValue = if (isDragging) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    animationSpec = motion.fastEffectsSpec(),
                    label = "badgeContentColor",
                )
                Surface(
                    color = badgeContainerColor,
                    contentColor = badgeContentColor,
                    shape = RoundedCornerShape(50),
                    shadowElevation = if (isDragging) 4.dp else 2.dp,
                    border = if (isDragging) null else androidx.compose.foundation.BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                    ),
                    modifier = Modifier.padding(start = thumbWidth + 6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.rdr_page_indicator, currentPage + 1, pageCount),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

private fun copyText(context: Context, text: String) {
    if (text.isBlank()) return
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Kotoby", text))
}

private fun shareText(context: Context, text: String) {
    if (text.isBlank()) return
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, null))
}
