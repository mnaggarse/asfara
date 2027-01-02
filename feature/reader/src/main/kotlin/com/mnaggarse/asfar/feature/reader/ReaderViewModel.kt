package com.mnaggarse.asfar.feature.reader

import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mnaggarse.asfar.core.database.repository.LibraryRepository
import com.mnaggarse.asfar.core.datastore.SettingsRepository
import com.mnaggarse.asfar.core.model.AnnotCreateRequest
import com.mnaggarse.asfar.core.model.AnnotTool
import com.mnaggarse.asfar.core.model.AnnotUpdateRequest
import com.mnaggarse.asfar.core.model.AnnotationPreferences
import com.mnaggarse.asfar.core.model.AnnotationType
import com.mnaggarse.asfar.core.model.Book
import com.mnaggarse.asfar.core.model.Bookmark
import com.mnaggarse.asfar.core.model.CropSettings
import com.mnaggarse.asfar.core.model.DetectedWordBox
import com.mnaggarse.asfar.core.model.EraseMaskStroke
import com.mnaggarse.asfar.core.model.EraserMode
import com.mnaggarse.asfar.core.model.NormalizedPoint
import com.mnaggarse.asfar.core.model.NormalizedRect
import com.mnaggarse.asfar.core.model.PageColorMode
import com.mnaggarse.asfar.core.model.PageDimensions
import com.mnaggarse.asfar.core.model.PageScrollMode
import com.mnaggarse.asfar.core.model.PdfAnnotation
import com.mnaggarse.asfar.core.model.PdfOutlineItem
import com.mnaggarse.asfar.core.model.ReaderThemeConfig
import com.mnaggarse.asfar.core.model.ReadingDirection
import com.mnaggarse.asfar.core.model.SaveResult
import com.mnaggarse.asfar.core.model.SearchHit
import com.mnaggarse.asfar.core.model.TextHitbox
import com.mnaggarse.asfar.core.model.ToolStyle
import com.mnaggarse.asfar.core.readerengine.OpenSessionResult
import com.mnaggarse.asfar.core.readerengine.PdfDocumentSession
import com.mnaggarse.asfar.core.readerengine.PdfEngineManager
import com.mnaggarse.asfar.core.readerengine.di.ReaderIoScope
import com.mnaggarse.asfar.core.readerengine.ocr.OcrParagraphJoiner
import com.mnaggarse.asfar.core.readerengine.ocr.ScannedTextRecognizer
import com.mnaggarse.asfar.core.readerengine.ocr.SelectionLineCropper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import javax.inject.Inject
import kotlin.math.roundToInt

sealed interface SaveStatus {
    data object Idle : SaveStatus
    data object Saving : SaveStatus
    data class Saved(val incremental: Boolean) : SaveStatus
    data object ReadOnlyNeedsCopy : SaveStatus
    data class Error(val message: String) : SaveStatus
}

sealed interface ReaderError {
    data object None : ReaderError
    data object FileMissing : ReaderError
    data object PermissionDenied : ReaderError
    data class OpenFailed(val message: String) : ReaderError
}

sealed class UndoAction {
    data class Added(val annotation: PdfAnnotation) : UndoAction()
    data class Deleted(val annotation: PdfAnnotation) : UndoAction()
    data class Updated(val before: PdfAnnotation, val after: PdfAnnotation) : UndoAction()
    data class Batch(val actions: List<UndoAction>) : UndoAction()
}

data class PendingPageOverlay(
    val id: Long,
    val pageIndex: Int,
    val annotation: PdfAnnotation,
    val replacesObjNum: Int? = null,
    val targetRevision: Int = Int.MAX_VALUE,
)

data class ReaderUiState(
    val isLoading: Boolean = true,
    val error: ReaderError = ReaderError.None,
    val needsPassword: Boolean = false,
    val wrongPassword: Boolean = false,
    val book: Book? = null,
    val pageCount: Int = 0,
    val currentPage: Int = 0,
    val scrollAnchorPage: Int = 0,
    val scrollOffsetFraction: Float = 0f,
    val pageDimensions: Map<Int, PageDimensions> = emptyMap(),
    val smartCrops: Map<Int, NormalizedRect> = emptyMap(),
    val scrollMode: PageScrollMode = PageScrollMode.VERTICAL_CONTINUOUS,
    val readingDirection: ReadingDirection = ReadingDirection.RTL,
    val cropSettings: CropSettings = CropSettings(),
    val themeConfig: ReaderThemeConfig = ReaderThemeConfig(),
    val keepScreenOn: Boolean = true,
    val straightenHighlighter: Boolean = true,
    val supportsTextExtraction: Boolean = false,
    val annotateMode: Boolean = false,
    val activeTool: AnnotTool = AnnotTool.NONE,
    val annotationAuthor: String = "Asfar",
    val annotationPrefs: AnnotationPreferences = AnnotationPreferences(),
    val selectedAnnotation: PdfAnnotation? = null,
    val hiddenAnnotObjNum: Int? = null,
    val annotationsByPage: Map<Int, List<PdfAnnotation>> = emptyMap(),
    val allAnnotations: List<PdfAnnotation> = emptyList(),
    val pendingOverlaysByPage: Map<Int, List<PendingPageOverlay>> = emptyMap(),
    val outline: List<PdfOutlineItem> = emptyList(),
    val bookmarks: List<Bookmark> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<SearchHit> = emptyList(),
    val isSearching: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val saveStatus: SaveStatus = SaveStatus.Idle,
    val pageRevisions: Map<Int, Int> = emptyMap(),
    val renderEpoch: Int = 0,
    val barsVisible: Boolean = true,
) {
    val isCurrentPageBookmarked: Boolean
        get() = bookmarks.any { it.pageIndex == currentPage }

    val activeToolStyle: ToolStyle
        get() = annotationPrefs.styleFor(activeTool)

    val topLevelAnnotations: List<PdfAnnotation>
        get() = allAnnotations.filter { !it.isReply }

    fun effectiveCropRectForPage(pageIndex: Int): NormalizedRect {
        if (cropSettings.autoCrop) {
            smartCrops[pageIndex]?.let { return it }
        }
        return cropSettings.safeRect
    }
}

sealed interface ReaderEvent {
    data object NeedsSaveCopyPicker : ReaderEvent
    data class ShowMessage(val message: String) : ReaderEvent
    data object SavedCopySuccess : ReaderEvent
    data class JumpToPage(val pageIndex: Int) : ReaderEvent
}

@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val pdfEngineManager: PdfEngineManager,
    private val scannedTextRecognizer: ScannedTextRecognizer,
    @param:ReaderIoScope private val readerIoScope: CoroutineScope,
) : ViewModel() {

    private val bookId: Long = savedStateHandle.get<Long>("bookId") ?: -1L

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ReaderEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    private var session: PdfDocumentSession? = null
    private val renderScheduler = PageRenderScheduler(viewModelScope, maxPrefetchDistance = 8)
    private var autoSaveJob: Job? = null
    private var searchJob: Job? = null
    private var prefetchJob: Job? = null
    private var coverRefreshJob: Job? = null
    private var activeThemeJob: Job? = null
    @Volatile private var isScrubbing: Boolean = false
    @Volatile private var basePageWidthPx: Int = 0
    @Volatile private var outlineLoaded: Boolean = false
    @Volatile private var fullAnnotationsLoaded: Boolean = false
    @Volatile private var textSupportChecked: Boolean = false
    private val loadedAnnotationPages = HashSet<Int>()
    private data class SavedReadingPosition(
        val page: Int,
        val anchorPage: Int,
        val offsetFraction: Float,
    )

    private var progressSaveJob: Job? = null
    private var pendingProgress: SavedReadingPosition? = null
    private val saveMutex = Mutex()
    @Volatile private var dirtyVersion: Long = 0L
    @Volatile private var savedVersion: Long = 0L
    @Volatile private var isCleared = false
    private val hasUnsavedChanges: Boolean get() = dirtyVersion > savedVersion

    private val fullPageRect = NormalizedRect(0f, 0f, 1f, 1f)
    private val failedSmartCropPages = mutableSetOf<Int>()

    private val undoStack = ArrayDeque<UndoAction>()
    private val redoStack = ArrayDeque<UndoAction>()
    private var annotateSessionStartUndoDepth = 0
    private var preAnnotateRedoSnapshot: List<UndoAction> = emptyList()
    private var hadUnsavedBeforeAnnotate = false
    private val activeAnnotJobs = mutableListOf<Job>()
    private var nextPendingOverlayId = -1L
    private var cleanBitmapEntry: Pair<String, Bitmap>? = null

    private fun trackAnnotJob(block: suspend () -> Unit): Job {
        val job = viewModelScope.launch { block() }
        activeAnnotJobs.add(job)
        job.invokeOnCompletion { activeAnnotJobs.remove(job) }
        return job
    }

    private suspend fun <T> runSafelyOrNull(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }

    private val fullResCacheMaxBytes = (Runtime.getRuntime().maxMemory() / 6L)
        .coerceIn(24L * 1024 * 1024, 72L * 1024 * 1024)
        .toInt()

    private val fullResCache = object : LruCache<String, Bitmap>(fullResCacheMaxBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val previewCacheMaxBytes = 10 * 1024 * 1024

    private val previewCache = object : LruCache<String, Bitmap>(previewCacheMaxBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private fun cropKeyFor(crop: CropSettings, rect: NormalizedRect): String =
        "${crop.autoCrop}_${rect.left}_${rect.top}_${rect.right}_${rect.bottom}"

    private fun fullResCacheKey(pageIndex: Int, widthPx: Int, state: ReaderUiState = _uiState.value): String {
        val rev = state.pageRevisions[pageIndex] ?: 0
        val cropRect = state.effectiveCropRectForPage(pageIndex)
        val exactWidth = widthPx.coerceIn(64, MAX_BASE_WIDTH_PX)
        return "${pageIndex}_${exactWidth}_${cropKeyFor(state.cropSettings, cropRect)}_${state.renderEpoch}_$rev"
    }

    private fun previewCacheKey(pageIndex: Int, state: ReaderUiState = _uiState.value): String {
        val rev = state.pageRevisions[pageIndex] ?: 0
        val cropRect = state.effectiveCropRectForPage(pageIndex)
        return "p_${pageIndex}_${PREVIEW_WIDTH_PX}_${cropKeyFor(state.cropSettings, cropRect)}_${state.renderEpoch}_$rev"
    }

    fun setPageBaseWidthPx(widthPx: Int) {
        val clamped = widthPx.coerceIn(320, MAX_BASE_WIDTH_PX)
        if (clamped == basePageWidthPx) return
        val wasUnset = basePageWidthPx == 0
        basePageWidthPx = clamped
        if (wasUnset && _uiState.value.pageCount > 0) {
            prefetchAround(_uiState.value.currentPage)
        }
    }

    fun getCachedPageBitmap(pageIndex: Int, widthPx: Int): Bitmap? {
        val key = fullResCacheKey(pageIndex, widthPx)
        return fullResCache.get(key)?.takeIf { !it.isRecycled }
    }

    fun getCachedPreviewBitmap(pageIndex: Int): Bitmap? {
        val key = previewCacheKey(pageIndex)
        return previewCache.get(key)?.takeIf { !it.isRecycled }
    }

    init {
        viewModelScope.launch {
            observeBookmarks()
            observeAnnotationPrefs()
            loadBookAndOpen(password = null)
        }
    }

    private fun observeBookmarks() {
        if (bookId <= 0L) return
        viewModelScope.launch {
            libraryRepository.observeBookmarks(bookId).collect { list ->
                _uiState.update { it.copy(bookmarks = list) }
            }
        }
    }

    private fun observeAnnotationPrefs() {
        viewModelScope.launch {
            settingsRepository.annotationPrefs.collect { prefs ->
                _uiState.update { it.copy(annotationPrefs = prefs) }
            }
        }
        viewModelScope.launch {
            settingsRepository.settings
                .map { it.straightenHighlighter }
                .distinctUntilChanged()
                .collect { enabled ->
                    _uiState.update { it.copy(straightenHighlighter = enabled) }
                }
        }
    }

    private suspend fun loadBookAndOpen(password: CharArray?) {
        val book = libraryRepository.getBookById(bookId)
        if (book == null) {
            _uiState.update { it.copy(isLoading = false, error = ReaderError.FileMissing) }
            return
        }
        val appSettings = settingsRepository.settings.first()
        val scrollMode = book.scrollModeOverride ?: appSettings.defaultScrollMode
        val direction = book.directionOverride ?: appSettings.defaultDirection
        val crop = CropSettings(
            autoCrop = book.autoCropEnabled ?: appSettings.defaultAutoCrop,
            left = book.cropLeft,
            top = book.cropTop,
            right = book.cropRight,
            bottom = book.cropBottom,
        )
        val theme = ReaderThemeConfig(
            colorMode = book.colorModeOverride ?: appSettings.defaultColorMode,
            invertImages = book.invertImagesOverride ?: appSettings.defaultInvertImages,
            customFontRgb = book.customFgColor ?: PageColorMode.CUSTOM.defaultFontRgb,
            customBgRgb = book.customBgColor ?: PageColorMode.CUSTOM.defaultBgRgb,
        )

        _uiState.update {
            it.copy(
                isLoading = true,
                error = ReaderError.None,
                book = book,
                currentPage = book.currentPage.coerceAtLeast(0),
                scrollAnchorPage = book.effectiveScrollAnchorPage,
                scrollOffsetFraction = book.scrollOffsetFraction.coerceIn(0f, 1f),
                scrollMode = scrollMode,
                readingDirection = direction,
                cropSettings = crop,
                themeConfig = theme,
                keepScreenOn = appSettings.keepScreenOn,
                straightenHighlighter = appSettings.straightenHighlighter,
                annotationAuthor = appSettings.annotationAuthor,
            )
        }

        when (val result = pdfEngineManager.openSession(Uri.parse(book.uri), password)) {
            is OpenSessionResult.Success -> {
                session?.close()
                session = result.session
                result.session.setThemeConfig(theme)
                val count = result.session.pageCount
                val maxIndex = (count - 1).coerceAtLeast(0)
                val initialPage = book.currentPage.coerceIn(0, maxIndex)
                val rawAnchorPage = book.effectiveScrollAnchorPage
                val initialAnchorPage = rawAnchorPage.coerceIn(0, maxIndex)
                val initialOffsetFraction = if (rawAnchorPage in 0 until count) {
                    book.scrollOffsetFraction.coerceIn(0f, 1f)
                } else {
                    0f
                }
                val pagesToPreload = if (initialAnchorPage != initialPage) {
                    listOf(initialPage, initialAnchorPage)
                } else {
                    listOf(initialPage)
                }
                val initialDims = mutableMapOf<Int, PageDimensions>()
                val initialSmartCrops = mutableMapOf<Int, NormalizedRect>()
                val initialAnnots = mutableListOf<PdfAnnotation>()
                val initialLoadedAnnotPages = mutableSetOf<Int>()
                for (page in pagesToPreload) {
                    initialDims[page] = runSafelyOrNull {
                        result.session.getPageDimensions(page)
                    } ?: PageDimensions(595f, 842f)
                    if (crop.autoCrop) {
                        val smart = runSafelyOrNull { result.session.computeSmartCrop(page) }
                        if (smart == null) failedSmartCropPages.add(page)
                        initialSmartCrops[page] = smart ?: fullPageRect
                    }
                    runSafelyOrNull { result.session.getAnnotations(page) }?.let { annots ->
                        initialLoadedAnnotPages.add(page)
                        initialAnnots.addAll(annots)
                    }
                }
                val sortedInitialAnnots = initialAnnots.sortedWith(compareBy({ it.pageIndex }, { it.objNum }))

                outlineLoaded = false
                fullAnnotationsLoaded = false
                textSupportChecked = false
                loadedAnnotationPages.clear()
                loadedAnnotationPages.addAll(initialLoadedAnnotPages)

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        needsPassword = false,
                        wrongPassword = false,
                        pageCount = count,
                        currentPage = initialPage,
                        scrollAnchorPage = initialAnchorPage,
                        scrollOffsetFraction = initialOffsetFraction,
                        pageDimensions = initialDims,
                        smartCrops = initialSmartCrops,
                        allAnnotations = sortedInitialAnnots,
                        annotationsByPage = sortedInitialAnnots.groupBy { a -> a.pageIndex },
                    )
                }
                libraryRepository.updateProgress(
                    bookId = bookId,
                    pageIndex = initialPage,
                    scrollAnchorPage = initialAnchorPage,
                    scrollOffsetFraction = initialOffsetFraction,
                )
                prefetchAround(initialPage, immediate = true)
                scheduleDeferredMetadata(initialPage)
            }
            OpenSessionResult.NeedsPassword -> {
                _uiState.update { it.copy(isLoading = false, needsPassword = true, wrongPassword = false) }
            }
            OpenSessionResult.WrongPassword -> {
                _uiState.update { it.copy(isLoading = false, needsPassword = true, wrongPassword = true) }
            }
            OpenSessionResult.FileMissing -> {
                libraryRepository.removeBook(bookId, revokePermission = true)
                _uiState.update { it.copy(isLoading = false, error = ReaderError.FileMissing) }
            }
            OpenSessionResult.PermissionDenied -> {
                _uiState.update { it.copy(isLoading = false, error = ReaderError.PermissionDenied) }
            }
            is OpenSessionResult.Error -> {
                _uiState.update { it.copy(isLoading = false, error = ReaderError.OpenFailed(result.message)) }
            }
        }
    }

    fun submitPassword(password: String) {
        val chars = password.toCharArray()
        viewModelScope.launch {
            try {
                loadBookAndOpen(chars)
            } finally {
                chars.fill('\u0000')
            }
        }
    }

    private fun scheduleDeferredMetadata(initialPage: Int) {
        val s = session ?: return
        viewModelScope.launch {
            if (!fullAnnotationsLoaded && initialPage !in loadedAnnotationPages) {
                renderScheduler.enqueue(
                    key = "meta:page_annots:$initialPage",
                    pageIndex = initialPage,
                    priority = RenderPriority.VISIBLE_PREVIEW,
                ) {
                    loadAnnotationsForPageLocked(s, initialPage)
                }
            }
            renderScheduler.enqueue(
                key = "meta:outline",
                pageIndex = null,
                priority = RenderPriority.METADATA,
            ) {
                if (!outlineLoaded) {
                    val outline = runCatching { s.getOutline() }.getOrDefault(emptyList())
                    outlineLoaded = true
                    _uiState.update { it.copy(outline = outline) }
                }
            }
            renderScheduler.enqueue(
                key = "meta:text_support",
                pageIndex = null,
                priority = RenderPriority.METADATA,
            ) {
                if (!textSupportChecked) {
                    val boxes = runCatching { s.getPageTextHitboxes(_uiState.value.currentPage) }.getOrDefault(emptyList())
                    val hasText = boxes.any { box -> box.text.any { ch -> !ch.isWhitespace() } }
                    if (hasText) {
                        textSupportChecked = true
                        _uiState.update { it.copy(supportsTextExtraction = true) }
                    }
                }
            }
            // Never run getAnnotations(-1) automatically on background open: scanning every page object
            // in large PDFs blocks the single native worker for seconds during scrubbing/fast scrolling.
            val coverPath = _uiState.value.book?.coverPath
            if (coverPath.isNullOrBlank() || !File(coverPath).exists()) {
                renderScheduler.enqueue(
                    key = "meta:cover",
                    pageIndex = null,
                    priority = RenderPriority.METADATA,
                ) {
                    refreshBookCoverSuspend()
                }
            }
        }
    }

    fun ensureMetadataLoaded() {
        val s = session ?: return
        viewModelScope.launch {
            if (!outlineLoaded) {
                renderScheduler.enqueue(
                    key = "meta:outline",
                    pageIndex = null,
                    priority = RenderPriority.ADJACENT_FULL,
                ) {
                    if (!outlineLoaded) {
                        val outline = runCatching { s.getOutline() }.getOrDefault(emptyList())
                        outlineLoaded = true
                        _uiState.update { it.copy(outline = outline) }
                    }
                }
            }
            if (!fullAnnotationsLoaded && dirtyVersion == 0L) {
                renderScheduler.enqueue(
                    key = "meta:all_annots",
                    pageIndex = null,
                    priority = RenderPriority.ADJACENT_FULL,
                ) {
                    loadAllAnnotationsIfNeeded(s)
                }
            }
            if (!textSupportChecked) {
                renderScheduler.enqueue(
                    key = "meta:text_support_full",
                    pageIndex = null,
                    priority = RenderPriority.ADJACENT_FULL,
                ) {
                    if (!textSupportChecked) {
                        val hasText = runCatching { s.hasExtractableText(_uiState.value.currentPage) }.getOrDefault(false)
                        textSupportChecked = true
                        _uiState.update { it.copy(supportsTextExtraction = hasText) }
                    }
                }
            }
        }
    }

    private suspend fun loadAnnotationsForPageLocked(s: PdfDocumentSession, pageIndex: Int) {
        if (fullAnnotationsLoaded || pageIndex in loadedAnnotationPages) return
        val pageAnnots = runCatching { s.getAnnotations(pageIndex) }.getOrDefault(emptyList())
        loadedAnnotationPages.add(pageIndex)
        if (pageAnnots.isEmpty()) return
        _uiState.update { st ->
            if (fullAnnotationsLoaded) return@update st
            val merged = (st.allAnnotations.filter { it.pageIndex != pageIndex } + pageAnnots)
                .sortedWith(compareBy({ it.pageIndex }, { it.objNum }))
            st.copy(
                allAnnotations = merged,
                annotationsByPage = merged.groupBy { it.pageIndex },
            )
        }
    }

    private suspend fun loadAllAnnotationsIfNeeded(s: PdfDocumentSession) {
        if (fullAnnotationsLoaded || dirtyVersion > 0L || _uiState.value.annotateMode) return
        val annots = runCatching { s.getAnnotations(-1) }.getOrDefault(emptyList())
        if (dirtyVersion > 0L || _uiState.value.annotateMode) return
        fullAnnotationsLoaded = true
        _uiState.update {
            it.copy(
                allAnnotations = annots,
                annotationsByPage = annots.groupBy { a -> a.pageIndex },
            )
        }
    }

    private fun refreshBookCover() {
        coverRefreshJob?.cancel()
        coverRefreshJob = viewModelScope.launch {
            renderScheduler.enqueue(
                key = "meta:cover_refresh",
                pageIndex = null,
                priority = RenderPriority.METADATA,
            ) {
                refreshBookCoverSuspend()
            }
        }
    }

    private suspend fun refreshBookCoverSuspend() {
        val s = session ?: return
        val book = _uiState.value.book ?: return
        val bmp = runCatching { s.renderCoverBitmap() }.getOrNull() ?: return
        try {
            val uri = Uri.parse(book.uri)
            val currentPath = _uiState.value.book?.coverPath ?: book.coverPath
            val newPath = pdfEngineManager.saveCoverBitmap(uri, bmp, currentPath) ?: return
            libraryRepository.updateCoverPath(bookId, newPath)
            _uiState.update { st ->
                st.copy(book = st.book?.copy(coverPath = newPath))
            }
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    suspend fun getPageDimensions(pageIndex: Int): PageDimensions {
        _uiState.value.pageDimensions[pageIndex]?.let { return it }
        val s = session ?: return PageDimensions(595f, 842f)
        val priority = priorityForPage(pageIndex, isPreview = false, isPrefetch = false)
        return renderScheduler.submit(
            key = "dims:$pageIndex",
            pageIndex = pageIndex,
            priority = priority,
        ) {
            _uiState.value.pageDimensions[pageIndex]?.let { return@submit it }
            val dims = runSafelyOrNull { s.getPageDimensions(pageIndex) } ?: return@submit PageDimensions(595f, 842f)
            _uiState.update { it.copy(pageDimensions = it.pageDimensions + (pageIndex to dims)) }
            dims
        }
    }

    suspend fun ensurePagePrepared(pageIndex: Int): PageDimensions {
        val dims = _uiState.value.pageDimensions[pageIndex] ?: getPageDimensions(pageIndex)
        if (_uiState.value.cropSettings.autoCrop && !_uiState.value.smartCrops.containsKey(pageIndex)) {
            val priority = priorityForPage(pageIndex, isPreview = true, isPrefetch = false)
            renderScheduler.submit(
                key = "crop:$pageIndex",
                pageIndex = pageIndex,
                priority = priority,
            ) {
                computeSmartCropIfNeeded(pageIndex)
            }
        }
        return dims
    }

    fun setScrubbing(active: Boolean, targetPage: Int? = null) {
        isScrubbing = active
        if (active) {
            prefetchJob?.cancel()
            viewModelScope.launch {
                renderScheduler.cancelQueuedPrefetch(keepWithinDistance = -1)
            }
        } else if (targetPage != null) {
            val clamped = targetPage.coerceIn(0, (_uiState.value.pageCount - 1).coerceAtLeast(0))
            _uiState.update {
                it.copy(
                    currentPage = clamped,
                    scrollAnchorPage = clamped,
                    scrollOffsetFraction = 0f,
                    selectedAnnotation = if (clamped != it.currentPage) null else it.selectedAnnotation,
                    hiddenAnnotObjNum = if (clamped != it.currentPage) null else it.hiddenAnnotObjNum,
                )
            }
            viewModelScope.launch {
                renderScheduler.updateFocusPage(clamped, cancelPrefetchBeyond = 1)
            }
            prefetchAround(clamped, immediate = true)
            pendingProgress = SavedReadingPosition(clamped, clamped, 0f)
            progressSaveJob?.cancel()
            progressSaveJob = viewModelScope.launch {
                delay(1_000L)
                flushProgress()
            }
        }
    }

    private fun priorityForPage(pageIndex: Int, isPreview: Boolean, isPrefetch: Boolean): RenderPriority {
        val dist = kotlin.math.abs(pageIndex - _uiState.value.currentPage)
        return when {
            isPrefetch && isPreview -> RenderPriority.PREFETCH_PREVIEW
            isPrefetch -> if (dist <= 1) RenderPriority.ADJACENT_FULL else RenderPriority.PREFETCH_FULL
            isPreview && dist == 0 -> RenderPriority.VISIBLE_PREVIEW
            dist == 0 -> RenderPriority.VISIBLE_FULL
            dist == 1 -> if (isPreview) RenderPriority.VISIBLE_PREVIEW else RenderPriority.ADJACENT_FULL
            isPreview -> RenderPriority.PREFETCH_PREVIEW
            else -> RenderPriority.PREFETCH_FULL
        }
    }

    private fun cleanBitmapKey(pageIndex: Int, hiddenAnnotObjNum: Int, widthPx: Int): String {
        val state = _uiState.value
        val cropRect = state.effectiveCropRectForPage(pageIndex)
        val exactWidth = widthPx.coerceIn(64, 3600)
        return "${pageIndex}_${hiddenAnnotObjNum}_${exactWidth}_${cropRect.left}_${cropRect.top}_${cropRect.right}_${cropRect.bottom}_${state.renderEpoch}"
    }

    fun getCachedCleanBitmap(pageIndex: Int, hiddenAnnotObjNum: Int, widthPx: Int): Bitmap? {
        val key = cleanBitmapKey(pageIndex, hiddenAnnotObjNum, widthPx)
        val entry = cleanBitmapEntry ?: return null
        return if (entry.first == key && !entry.second.isRecycled) entry.second else null
    }

    suspend fun getOrRenderCleanBitmap(pageIndex: Int, hiddenAnnotObjNum: Int, widthPx: Int): Bitmap? {
        activeThemeJob?.join()
        val s = session ?: return null
        val key = cleanBitmapKey(pageIndex, hiddenAnnotObjNum, widthPx)
        cleanBitmapEntry?.let { if (it.first == key && !it.second.isRecycled) return it.second }
        val state = _uiState.value
        val cropRect = state.effectiveCropRectForPage(pageIndex)
        val exactWidth = widthPx.coerceIn(64, 3600)
        val bmp = runSafelyOrNull {
            s.renderPageWithoutAnnotation(pageIndex, hiddenAnnotObjNum, exactWidth, cropRect)
        } ?: return null
        cleanBitmapEntry = key to bmp
        return bmp
    }

    private fun evictPageFromBitmapCache(pageIndex: Int) {
        val fullPrefix = "${pageIndex}_"
        fullResCache.snapshot().keys.filter { it.startsWith(fullPrefix) }.forEach { fullResCache.remove(it) }
        val prevPrefix = "p_${pageIndex}_"
        previewCache.snapshot().keys.filter { it.startsWith(prevPrefix) }.forEach { previewCache.remove(it) }
    }

    fun onPageRevisionRendered(pageIndex: Int, renderedRevision: Int) {
        val currentList = _uiState.value.pendingOverlaysByPage[pageIndex].orEmpty()
        if (currentList.isEmpty()) return
        val remaining = currentList.filter { it.targetRevision > renderedRevision }
        if (remaining.size == currentList.size) return
        val removedReplaces = currentList
            .filter { it.targetRevision <= renderedRevision }
            .mapNotNull { it.replacesObjNum }
            .toSet()
        if (removedReplaces.isNotEmpty()) {
            cleanBitmapEntry?.let { (key, _) ->
                if (removedReplaces.any { obj -> key.startsWith("${pageIndex}_${obj}_") }) {
                    cleanBitmapEntry = null
                }
            }
        }
        _uiState.update { st ->
            val nextMap = if (remaining.isEmpty()) {
                st.pendingOverlaysByPage - pageIndex
            } else {
                st.pendingOverlaysByPage + (pageIndex to remaining)
            }
            st.copy(pendingOverlaysByPage = nextMap)
        }
    }

    suspend fun renderPreviewBitmap(pageIndex: Int): Bitmap? {
        activeThemeJob?.join()
        val s = session ?: return null
        val state = _uiState.value
        val cacheKey = previewCacheKey(pageIndex, state)
        previewCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return it }

        val priority = priorityForPage(pageIndex, isPreview = true, isPrefetch = false)
        return renderScheduler.submit(
            key = "prev:$cacheKey",
            pageIndex = pageIndex,
            priority = priority,
        ) {
            renderPreviewInternalLocked(s, pageIndex)
        }
    }

    private suspend fun renderPreviewInternalLocked(s: PdfDocumentSession, pageIndex: Int): Bitmap? {
        val state = _uiState.value
        if (state.cropSettings.autoCrop && !state.smartCrops.containsKey(pageIndex)) {
            computeSmartCropIfNeeded(pageIndex)
        }
        val latest = _uiState.value
        val cacheKey = previewCacheKey(pageIndex, latest)
        previewCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return it }
        val cropRect = latest.effectiveCropRectForPage(pageIndex)
        val bmp = runSafelyOrNull {
            s.renderPage(pageIndex, PREVIEW_WIDTH_PX, cropRect, preview = true, useRgb565 = true)
        }
        if (bmp != null) {
            previewCache.put(cacheKey, bmp)
        }
        return bmp
    }

    suspend fun renderPageBitmap(pageIndex: Int, widthPx: Int, hiddenAnnotObjNum: Int? = null): Bitmap? {
        activeThemeJob?.join()
        val s = session ?: return null
        if (hiddenAnnotObjNum != null) {
            return getOrRenderCleanBitmap(pageIndex, hiddenAnnotObjNum, widthPx)
        }
        val exactWidth = widthPx.coerceIn(64, MAX_BASE_WIDTH_PX)
        val initialKey = fullResCacheKey(pageIndex, exactWidth)
        fullResCache.get(initialKey)?.takeIf { !it.isRecycled }?.let { return it }

        val priority = priorityForPage(pageIndex, isPreview = false, isPrefetch = false)
        return renderScheduler.submit(
            key = "full:$initialKey",
            pageIndex = pageIndex,
            priority = priority,
        ) {
            renderFullResInternalLocked(s, pageIndex, exactWidth)
        }
    }

    private suspend fun renderFullResInternalLocked(
        s: PdfDocumentSession,
        pageIndex: Int,
        exactWidth: Int,
    ): Bitmap? {
        val preState = _uiState.value
        if (preState.cropSettings.autoCrop && !preState.smartCrops.containsKey(pageIndex)) {
            computeSmartCropIfNeeded(pageIndex)
        }
        val state = _uiState.value
        val cacheKey = fullResCacheKey(pageIndex, exactWidth, state)
        fullResCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return it }
        val cropRect = state.effectiveCropRectForPage(pageIndex)
        val bmp = runSafelyOrNull {
            s.renderPage(pageIndex, exactWidth, cropRect, preview = false, useRgb565 = true)
        }
        if (bmp != null) {
            fullResCache.put(cacheKey, bmp)
        }
        return bmp
    }

    suspend fun renderPageRegionBitmap(
        pageIndex: Int,
        region: NormalizedRect,
        widthPx: Int,
        heightPx: Int,
    ): Bitmap? {
        activeThemeJob?.join()
        val s = session ?: return null
        return runSafelyOrNull {
            s.renderPageRegion(pageIndex, region, widthPx, heightPx)
        }
    }

    suspend fun getPageTextHitboxes(pageIndex: Int): List<TextHitbox> {
        val s = session ?: return emptyList()
        val boxes = runCatching { s.getPageTextHitboxes(pageIndex) }.getOrDefault(emptyList())
        if (!_uiState.value.supportsTextExtraction && boxes.any { box -> box.text.any { ch -> !ch.isWhitespace() } }) {
            _uiState.update { it.copy(supportsTextExtraction = true) }
        }
        return boxes
    }

    suspend fun getScannedTextBoxes(pageIndex: Int): List<DetectedWordBox> {
        activeThemeJob?.join()
        val s = session ?: return emptyList()
        return runSafelyOrNull { s.getScannedTextBoxes(pageIndex) }.orEmpty()
    }

    suspend fun extractAnnotationText(annot: PdfAnnotation): Result<String> {
        val quads = annot.quadRects.ifEmpty { listOf(annot.rect) }
        if (quads.isEmpty()) return Result.success("")
        val nativeBoxes = getPageTextHitboxes(annot.pageIndex)
        if (nativeBoxes.isNotEmpty()) {
            val matched = nativeBoxes.filter { box ->
                box.text != "\n" && quads.any { q ->
                    val epsX = (q.width * 0.02f).coerceAtMost(0.002f)
                    val epsY = (q.height * 0.05f).coerceAtMost(0.002f)
                    val cx = (box.rect.left + box.rect.right) * 0.5f
                    val cy = (box.rect.top + box.rect.bottom) * 0.5f
                    cx in (q.left - epsX)..(q.right + epsX) && cy in (q.top - epsY)..(q.bottom + epsY)
                }
            }
            if (matched.isNotEmpty()) {
                val (_, text) = mergeHitboxesToLines(matched, isVisualOnly = false)
                if (text.isNotBlank()) return Result.success(text)
            }
        }
        return extractSelectionText(annot.pageIndex, quads)
    }

    suspend fun extractSelectionText(
        pageIndex: Int,
        quadRects: List<NormalizedRect>,
    ): Result<String> {
        if (quadRects.isEmpty()) return Result.success("")
        activeThemeJob?.join()
        val s = session ?: return Result.failure(IllegalStateException("Reader session is closed"))
        val paddedLines = SelectionLineCropper.computePaddedLineRegions(quadRects)
        val union = SelectionLineCropper.unionRegion(paddedLines) ?: return Result.success("")
        val dims = _uiState.value.pageDimensions[pageIndex] ?: PageDimensions(595f, 842f)
        val minLineH = paddedLines.minOf { it.height }.coerceAtLeast(0.005f)
        val targetH = ((union.height / minLineH) * 96f).roundToInt().coerceIn(96, 2600)
        val aspect = (union.width * dims.widthPt) / (union.height * dims.heightPt).coerceAtLeast(1f)
        val targetW = (targetH * aspect).roundToInt().coerceIn(64, 3200)

        return try {
            val unionBmp = s.renderDayPageRegion(pageIndex, union, targetW, targetH)
                ?: return Result.failure(IllegalStateException("Failed to render OCR selection region"))
            val crops = ArrayList<Bitmap>(paddedLines.size)
            try {
                val uW = union.width.coerceAtLeast(1e-4f)
                val uH = union.height.coerceAtLeast(1e-4f)
                for (r in paddedLines) {
                    val cx = (((r.left - union.left) / uW) * unionBmp.width).roundToInt().coerceIn(0, unionBmp.width - 1)
                    val cy = (((r.top - union.top) / uH) * unionBmp.height).roundToInt().coerceIn(0, unionBmp.height - 1)
                    val cw = ((r.width / uW) * unionBmp.width).roundToInt().coerceIn(1, unionBmp.width - cx)
                    val ch = ((r.height / uH) * unionBmp.height).roundToInt().coerceIn(1, unionBmp.height - cy)
                    crops.add(Bitmap.createBitmap(unionBmp, cx, cy, cw, ch))
                }
                val lines = scannedTextRecognizer.recognizeLines(crops)
                val allPageBoxes = runCatching { s.getScannedTextBoxes(pageIndex) }.getOrDefault(emptyList())
                val joined = OcrParagraphJoiner.joinLines(
                    lines = lines,
                    quadRects = quadRects,
                    allPageBoxes = allPageBoxes,
                    defaultRtl = _uiState.value.readingDirection == ReadingDirection.RTL,
                )
                Result.success(joined)
            } finally {
                for (crop in crops) {
                    if (crop !== unionBmp && !crop.isRecycled) crop.recycle()
                }
                if (!unionBmp.isRecycled) unionBmp.recycle()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun onPageChanged(pageIndex: Int) {
        onReadingPositionChanged(
            pageIndex = pageIndex,
            scrollAnchorPage = pageIndex,
            scrollOffsetFraction = 0f,
        )
    }

    fun onReadingPositionChanged(
        pageIndex: Int,
        scrollAnchorPage: Int,
        scrollOffsetFraction: Float,
    ) {
        val state = _uiState.value
        if (state.pageCount <= 0) return
        val maxIndex = state.pageCount - 1
        val clampedPage = pageIndex.coerceIn(0, maxIndex)
        val clampedAnchor = scrollAnchorPage.coerceIn(0, maxIndex)
        val clampedOffset = (scrollOffsetFraction.coerceIn(0f, 1f) * 1000f).roundToInt() / 1000f
        val pageChanged = clampedPage != state.currentPage
        val scrollChanged = clampedAnchor != state.scrollAnchorPage || clampedOffset != state.scrollOffsetFraction
        if (!pageChanged && !scrollChanged) return

        _uiState.update {
            it.copy(
                currentPage = clampedPage,
                scrollAnchorPage = clampedAnchor,
                scrollOffsetFraction = clampedOffset,
                selectedAnnotation = if (pageChanged) null else it.selectedAnnotation,
                hiddenAnnotObjNum = if (pageChanged) null else it.hiddenAnnotObjNum,
            )
        }
        if (pageChanged) {
            cleanBitmapEntry = null
            prefetchAround(clampedPage)
        }
        pendingProgress = SavedReadingPosition(clampedPage, clampedAnchor, clampedOffset)
        progressSaveJob?.cancel()
        progressSaveJob = viewModelScope.launch {
            delay(1_000L)
            flushProgress()
        }
    }

    fun flushProgress() {
        val position = pendingProgress ?: return
        pendingProgress = null
        progressSaveJob?.cancel()
        if (bookId <= 0L) return
        readerIoScope.launch {
            runCatching {
                libraryRepository.updateProgress(
                    bookId = bookId,
                    pageIndex = position.page,
                    scrollAnchorPage = position.anchorPage,
                    scrollOffsetFraction = position.offsetFraction,
                )
            }
        }
    }

    fun jumpToPage(pageIndex: Int) {
        val clamped = pageIndex.coerceIn(0, (_uiState.value.pageCount - 1).coerceAtLeast(0))
        onReadingPositionChanged(clamped, clamped, 0f)
        _events.tryEmit(ReaderEvent.JumpToPage(clamped))
    }

    fun toggleBars() {
        _uiState.update { it.copy(barsVisible = !it.barsVisible, selectedAnnotation = null) }
    }

    fun enterAnnotateMode() {
        if (_uiState.value.annotateMode) return
        autoSaveJob?.cancel()
        hadUnsavedBeforeAnnotate = hasUnsavedChanges
        annotateSessionStartUndoDepth = undoStack.size
        preAnnotateRedoSnapshot = redoStack.toList()
        redoStack.clear()
        _uiState.update {
            it.copy(
                annotateMode = true,
                barsVisible = true,
                selectedAnnotation = null,
                canUndo = false,
                canRedo = false,
            )
        }
        ensureMetadataLoaded()
        val s = session ?: return
        viewModelScope.launch {
            s.prepareForEditing()
        }
    }

    fun saveAndExitAnnotateMode() {
        if (!_uiState.value.annotateMode) return
        _uiState.update {
            it.copy(
                annotateMode = false,
                activeTool = AnnotTool.NONE,
                selectedAnnotation = null,
                hiddenAnnotObjNum = null,
            )
        }
        cleanBitmapEntry = null
        viewModelScope.launch {
            activeAnnotJobs.toList().forEach { it.join() }
            annotateSessionStartUndoDepth = undoStack.size
            preAnnotateRedoSnapshot = emptyList()
            hadUnsavedBeforeAnnotate = false
            flushSave(force = true)
        }
    }

    fun discardAnnotateMode() {
        if (!_uiState.value.annotateMode) return
        val s = session
        val targetDepth = annotateSessionStartUndoDepth
        val restoreRedo = preAnnotateRedoSnapshot
        val restoreUnsaved = hadUnsavedBeforeAnnotate
        _uiState.update {
            it.copy(
                annotateMode = false,
                activeTool = AnnotTool.NONE,
                selectedAnnotation = null,
                hiddenAnnotObjNum = null,
                pendingOverlaysByPage = emptyMap(),
                canUndo = false,
                canRedo = false,
            )
        }
        cleanBitmapEntry = null
        viewModelScope.launch {
            activeAnnotJobs.toList().forEach { it.join() }
            val touchedPages = mutableSetOf<Int>()
            if (s != null) {
                while (undoStack.size > targetDepth) {
                    val action = undoStack.removeLastOrNull() ?: break
                    executeUndoAction(s, action, touchedPages)
                }
            }
            redoStack.clear()
            restoreRedo.forEach { redoStack.addLast(it) }
            preAnnotateRedoSnapshot = emptyList()
            annotateSessionStartUndoDepth = undoStack.size
            if (restoreUnsaved) {
                dirtyVersion++
                scheduleAutoSave()
            } else {
                savedVersion = dirtyVersion
            }
            hadUnsavedBeforeAnnotate = false
            if (touchedPages.isNotEmpty()) {
                _uiState.update { st ->
                    val cleanedMap = st.pendingOverlaysByPage.filterKeys { it !in touchedPages }
                    st.copy(pendingOverlaysByPage = cleanedMap)
                }
                touchedPages.forEach { refreshPageAnnotations(it) }
            }
            _uiState.update {
                it.copy(
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty(),
                )
            }
        }
    }

    fun setScrollMode(mode: PageScrollMode) {
        _uiState.update { it.copy(scrollMode = mode) }
        viewModelScope.launch {
            libraryRepository.updatePagingPrefs(bookId, mode, _uiState.value.readingDirection)
        }
    }

    fun setReadingDirection(direction: ReadingDirection) {
        _uiState.update { it.copy(readingDirection = direction) }
        viewModelScope.launch {
            libraryRepository.updatePagingPrefs(bookId, _uiState.value.scrollMode, direction)
        }
    }

    fun updateCropSettings(crop: CropSettings) {
        _uiState.update { st ->
            val nextSmartCrops = if (crop.autoCrop && failedSmartCropPages.isNotEmpty()) {
                st.smartCrops - failedSmartCropPages
            } else {
                st.smartCrops
            }
            st.copy(
                cropSettings = crop,
                smartCrops = nextSmartCrops,
                renderEpoch = st.renderEpoch + 1,
            )
        }
        if (crop.autoCrop) failedSmartCropPages.clear()
        fullResCache.evictAll()
        previewCache.evictAll()
        cleanBitmapEntry = null
        viewModelScope.launch {
            renderScheduler.cancelQueuedByPrefix("full:")
            renderScheduler.cancelQueuedByPrefix("prev:")
            libraryRepository.updateCropPrefs(bookId, crop)
            prefetchAround(_uiState.value.currentPage)
        }
    }

    private fun prefetchAround(centerPage: Int, immediate: Boolean = false) {
        if (isScrubbing) return
        val s = session ?: return
        val count = _uiState.value.pageCount
        if (count <= 0) return
        val widthPx = basePageWidthPx
        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch {
            renderScheduler.updateFocusPage(centerPage)
            if (!fullAnnotationsLoaded && centerPage !in loadedAnnotationPages) {
                renderScheduler.enqueue(
                    key = "meta:page_annots:$centerPage",
                    pageIndex = centerPage,
                    priority = RenderPriority.VISIBLE_PREVIEW,
                ) {
                    loadAnnotationsForPageLocked(s, centerPage)
                }
            }
            if (!immediate) {
                delay(90L)
                if (isScrubbing) return@launch
            }

            val adjacentPages = listOf(1, -1)
                .map { centerPage + it }
                .filter { it in 0 until count }
            val previewOffsets = listOf(2, -2, 3, 4, -3, 5, 6)
                .map { centerPage + it }
                .filter { it in 0 until count }
            val fullPrefetchOffsets = listOf(2, -2, 3)
                .map { centerPage + it }
                .filter { it in 0 until count }

            // Adjacent pages (±1) get annotations + full-res right after the active visible page.
            for (page in adjacentPages) {
                if (!fullAnnotationsLoaded && page !in loadedAnnotationPages) {
                    renderScheduler.enqueue(
                        key = "meta:page_annots:$page",
                        pageIndex = page,
                        priority = RenderPriority.ADJACENT_FULL,
                    ) {
                        loadAnnotationsForPageLocked(s, page)
                    }
                }
                if (widthPx > 0) {
                    val key = fullResCacheKey(page, widthPx)
                    if (fullResCache.get(key) == null) {
                        renderScheduler.enqueue(
                            key = "full:$key",
                            pageIndex = page,
                            priority = RenderPriority.ADJACENT_FULL,
                        ) {
                            getPageDimensionsInternal(s, page)
                            renderFullResInternalLocked(s, page, widthPx)
                        }
                    }
                } else {
                    renderScheduler.enqueue(
                        key = "prep:$page",
                        pageIndex = page,
                        priority = RenderPriority.ADJACENT_FULL,
                    ) {
                        getPageDimensionsInternal(s, page)
                        if (_uiState.value.cropSettings.autoCrop) {
                            computeSmartCropIfNeeded(page)
                        }
                    }
                }
            }

            // Fast low-res previews for fast scrolling across nearby pages.
            for (page in previewOffsets) {
                val pKey = previewCacheKey(page)
                if (previewCache.get(pKey) == null) {
                    renderScheduler.enqueue(
                        key = "prev:$pKey",
                        pageIndex = page,
                        priority = RenderPriority.PREFETCH_PREVIEW,
                    ) {
                        getPageDimensionsInternal(s, page)
                        renderPreviewInternalLocked(s, page)
                    }
                }
            }

            // Full-res background upgrade for pages ±2..+3 when idle.
            if (widthPx > 0) {
                for (page in fullPrefetchOffsets) {
                    val fKey = fullResCacheKey(page, widthPx)
                    if (fullResCache.get(fKey) == null) {
                        renderScheduler.enqueue(
                            key = "full:$fKey",
                            pageIndex = page,
                            priority = RenderPriority.PREFETCH_FULL,
                        ) {
                            getPageDimensionsInternal(s, page)
                            renderFullResInternalLocked(s, page, widthPx)
                        }
                    }
                }
            }
        }
    }

    private suspend fun getPageDimensionsInternal(s: PdfDocumentSession, pageIndex: Int): PageDimensions {
        _uiState.value.pageDimensions[pageIndex]?.let { return it }
        val dims = runSafelyOrNull { s.getPageDimensions(pageIndex) } ?: return PageDimensions(595f, 842f)
        _uiState.update { it.copy(pageDimensions = it.pageDimensions + (pageIndex to dims)) }
        return dims
    }

    private suspend fun computeSmartCropIfNeeded(pageIndex: Int) {
        val s = session ?: return
        if (_uiState.value.smartCrops.containsKey(pageIndex)) return
        val smart = runSafelyOrNull { s.computeSmartCrop(pageIndex) }
        if (smart == null) {
            failedSmartCropPages.add(pageIndex)
        } else {
            failedSmartCropPages.remove(pageIndex)
        }
        val resolved = smart ?: fullPageRect
        _uiState.update { st ->
            if (st.smartCrops.containsKey(pageIndex)) st
            else st.copy(smartCrops = st.smartCrops + (pageIndex to resolved))
        }
    }

    fun updateThemeConfig(theme: ReaderThemeConfig) {
        _uiState.update { it.copy(themeConfig = theme, renderEpoch = it.renderEpoch + 1) }
        fullResCache.evictAll()
        previewCache.evictAll()
        cleanBitmapEntry = null
        val prevThemeJob = activeThemeJob
        activeThemeJob = viewModelScope.launch {
            renderScheduler.cancelQueuedByPrefix("full:")
            renderScheduler.cancelQueuedByPrefix("prev:")
            prevThemeJob?.join()
            libraryRepository.updateColorPrefs(bookId, theme)
            session?.setThemeConfig(theme)
            prefetchAround(_uiState.value.currentPage)
        }
    }

    fun setActiveTool(tool: AnnotTool) {
        if ((tool.isTextMarkup || tool == AnnotTool.SELECT_TEXT) && !_uiState.value.supportsTextExtraction) return
        _uiState.update {
            it.copy(
                activeTool = tool,
                selectedAnnotation = null,
                hiddenAnnotObjNum = null,
            )
        }
    }

    fun updateActiveToolStyle(transform: (ToolStyle) -> ToolStyle) {
        val tool = _uiState.value.activeTool
        if (!tool.supportsStyle) return
        val prefs = _uiState.value.annotationPrefs
        val current = prefs.styleFor(tool)
        val rawNext = transform(current)
        val normalized = if (tool.isHighlighter) rawNext.copy(opacity = 1f) else rawNext.copy(opacity = rawNext.opacity.coerceIn(0.1f, 1f))
        val updated = prefs.copy(toolStyles = prefs.toolStyles + (tool.name to normalized))
        _uiState.update { it.copy(annotationPrefs = updated) }
        viewModelScope.launch { settingsRepository.saveAnnotationPrefs(updated) }
    }

    fun setEraserMode(mode: EraserMode) {
        val updated = _uiState.value.annotationPrefs.copy(eraserMode = mode)
        _uiState.update { it.copy(annotationPrefs = updated) }
        viewModelScope.launch { settingsRepository.saveAnnotationPrefs(updated) }
    }

    fun setEraserRadiusPt(radius: Float) {
        val updated = _uiState.value.annotationPrefs.copy(eraserRadiusPt = radius.coerceIn(6f, 40f))
        _uiState.update { it.copy(annotationPrefs = updated) }
        viewModelScope.launch { settingsRepository.saveAnnotationPrefs(updated) }
    }

    fun selectAnnotation(annot: PdfAnnotation?) {
        _uiState.update {
            it.copy(
                selectedAnnotation = annot?.takeIf { a -> !a.isReply },
                hiddenAnnotObjNum = null,
            )
        }
    }

    fun setDraggingAnnotation(objNum: Int?) {
        _uiState.update { it.copy(hiddenAnnotObjNum = objNum) }
    }

    fun toggleBookmarkCurrentPage() {
        val page = _uiState.value.currentPage
        viewModelScope.launch {
            libraryRepository.toggleBookmark(bookId, page, "Page ${page + 1}")
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch { libraryRepository.deleteBookmark(bookmarkId) }
    }

    fun runSearch(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        if (query.trim().length < 2) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        val s = session ?: return
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            delay(280)
            val hits = runCatching { s.searchDocument(query.trim()) }.getOrDefault(emptyList())
            _uiState.update { it.copy(searchResults = hits, isSearching = false) }
        }
    }

    fun createAnnotation(
        pageIndex: Int,
        type: AnnotationType,
        rect: NormalizedRect,
        contents: String = "",
        quadRects: List<NormalizedRect> = emptyList(),
        inkStrokes: List<List<NormalizedPoint>> = emptyList(),
        style: ToolStyle? = null,
        lineStart: NormalizedPoint? = null,
        lineEnd: NormalizedPoint? = null,
        inReplyToObjNum: Int? = null,
        selectAfterCreate: Boolean = false,
    ) {
        val s = session ?: return
        val resolvedStyle = style ?: _uiState.value.activeToolStyle
        val opacity = if (type.isHighlighter) 1f else resolvedStyle.opacity.coerceIn(0.05f, 1f)
        val author = _uiState.value.annotationAuthor
        val req = AnnotCreateRequest(
            pageIndex = pageIndex,
            type = type,
            rect = rect,
            colorRgb = resolvedStyle.colorRgb,
            opacity = opacity,
            borderWidth = resolvedStyle.borderWidth,
            fontSize = resolvedStyle.fontSize,
            contents = contents,
            author = author,
            quadRects = quadRects,
            inkStrokes = inkStrokes,
            fillColorRgb = resolvedStyle.fillColorRgb,
            borderColorRgb = resolvedStyle.borderColorRgb,
            alignment = resolvedStyle.alignment,
            lineStart = lineStart,
            lineEnd = lineEnd,
            inReplyToObjNum = inReplyToObjNum,
        )
        // Optimistic overlay added synchronously so the annotation never blinks out between finger-up and bitmap render.
        val overlayId = nextPendingOverlayId--
        val optimistic = PdfAnnotation(
            objNum = overlayId.toInt(),
            pageIndex = pageIndex,
            type = type,
            rect = rect,
            colorRgb = req.colorRgb,
            opacity = req.effectiveOpacity,
            borderWidth = req.borderWidth,
            fontSize = req.fontSize,
            contents = contents,
            author = author,
            quadRects = quadRects,
            inkStrokes = inkStrokes,
            fillColorRgb = req.fillColorRgb,
            borderColorRgb = req.borderColorRgb,
            alignment = req.alignment,
            lineStart = lineStart,
            lineEnd = lineEnd,
            inReplyToObjNum = inReplyToObjNum,
            replyType = if (inReplyToObjNum != null) "Reply" else "",
        )
        if (inReplyToObjNum == null) {
            val overlay = PendingPageOverlay(id = overlayId, pageIndex = pageIndex, annotation = optimistic)
            _uiState.update { st ->
                val list = st.pendingOverlaysByPage[pageIndex].orEmpty() + overlay
                st.copy(pendingOverlaysByPage = st.pendingOverlaysByPage + (pageIndex to list))
            }
        }
        trackAnnotJob {
            val objNum = runCatching { s.addAnnotation(req) }.getOrNull()
            if (objNum == null) {
                removePendingOverlay(pageIndex, overlayId)
                return@trackAnnotJob
            }
            val created = optimistic.copy(objNum = objNum)
            undoStack.addLast(UndoAction.Added(created))
            redoStack.clear()
            refreshPageAnnotations(
                pageIndex = pageIndex,
                selectObjNum = if (selectAfterCreate) objNum else null,
                resolveOverlayId = if (inReplyToObjNum == null) overlayId else null,
            )
            scheduleAutoSave()
        }
    }

    fun updateAnnotation(before: PdfAnnotation, transform: (AnnotUpdateRequest) -> AnnotUpdateRequest) {
        val s = session ?: return
        val base = AnnotUpdateRequest(
            pageIndex = before.pageIndex,
            objNum = before.objNum,
            colorRgb = before.colorRgb,
            opacity = if (before.type.isHighlighter) 1f else before.opacity,
            borderWidth = before.borderWidth,
            fontSize = before.fontSize,
            contents = before.contents,
            fillColorRgb = before.fillColorRgb,
            borderColorRgb = before.borderColorRgb,
            alignment = before.alignment,
            rect = null,
            lineStart = null,
            lineEnd = null,
            inkStrokes = null,
            quadRects = null,
        )
        val rawReq = transform(base)
        val req = if (before.type.isHighlighter) rawReq.copy(opacity = 1f) else rawReq
        val after = before.copy(
            colorRgb = req.colorRgb,
            opacity = req.opacity,
            borderWidth = req.borderWidth,
            fontSize = req.fontSize,
            contents = req.contents,
            fillColorRgb = req.fillColorRgb,
            borderColorRgb = req.borderColorRgb,
            alignment = req.alignment,
            rect = req.rect ?: before.rect,
            lineStart = req.lineStart ?: before.lineStart,
            lineEnd = req.lineEnd ?: before.lineEnd,
            inkStrokes = req.inkStrokes ?: before.inkStrokes,
            quadRects = req.quadRects ?: before.quadRects,
        )
        // Hold the moved/edited preview over the clean bitmap synchronously until the updated native bitmap lands.
        val overlayId = nextPendingOverlayId--
        val overlay = PendingPageOverlay(
            id = overlayId,
            pageIndex = before.pageIndex,
            annotation = after,
            replacesObjNum = before.objNum,
        )
        _uiState.update { st ->
            val list = st.pendingOverlaysByPage[before.pageIndex].orEmpty() + overlay
            st.copy(pendingOverlaysByPage = st.pendingOverlaysByPage + (before.pageIndex to list))
        }
        trackAnnotJob {
            val ok = runCatching { s.updateAnnotation(req) }.getOrDefault(false)
            if (ok) {
                undoStack.addLast(UndoAction.Updated(before, after))
                redoStack.clear()
                val keepSelected = _uiState.value.selectedAnnotation?.let {
                    it.pageIndex == before.pageIndex && it.objNum == before.objNum
                } == true
                refreshPageAnnotations(
                    pageIndex = before.pageIndex,
                    selectObjNum = if (keepSelected) before.objNum else null,
                    resolveOverlayId = overlayId,
                )
                _uiState.update { st ->
                    if (st.hiddenAnnotObjNum == before.objNum) st.copy(hiddenAnnotObjNum = null) else st
                }
                scheduleAutoSave()
            } else {
                removePendingOverlay(before.pageIndex, overlayId)
                _uiState.update { st ->
                    if (st.hiddenAnnotObjNum == before.objNum) st.copy(hiddenAnnotObjNum = null) else st
                }
            }
        }
    }

    private fun removePendingOverlay(pageIndex: Int, overlayId: Long) {
        _uiState.update { st ->
            val cur = st.pendingOverlaysByPage[pageIndex].orEmpty()
            val next = cur.filterNot { it.id == overlayId }
            val nextMap = if (next.isEmpty()) st.pendingOverlaysByPage - pageIndex else st.pendingOverlaysByPage + (pageIndex to next)
            st.copy(pendingOverlaysByPage = nextMap)
        }
    }

    fun deleteAnnotation(annot: PdfAnnotation) {
        val s = session ?: return
        trackAnnotJob {
            val ok = runCatching { s.deleteAnnotation(annot.pageIndex, annot.objNum) }.getOrDefault(false)
            if (ok) {
                undoStack.addLast(UndoAction.Deleted(annot))
                redoStack.clear()
                if (_uiState.value.selectedAnnotation?.let {
                        it.pageIndex == annot.pageIndex && it.objNum == annot.objNum
                    } == true
                ) {
                    _uiState.update { it.copy(selectedAnnotation = null, hiddenAnnotObjNum = null) }
                }
                refreshPageAnnotations(annot.pageIndex)
                scheduleAutoSave()
            }
        }
    }

    fun eraseAlongPath(
        pageIndex: Int,
        erasePath: List<NormalizedPoint>,
        radiusNormX: Float,
        radiusNormY: Float,
    ) {
        val s = session ?: return
        val mode = _uiState.value.annotationPrefs.eraserMode
        val pageAnnots = _uiState.value.annotationsByPage[pageIndex].orEmpty().filter { !it.isReply }
        if (pageAnnots.isEmpty() || erasePath.isEmpty()) return
        val dims = _uiState.value.pageDimensions[pageIndex] ?: PageDimensions(595f, 842f)

        trackAnnotJob {
            val batchActions = mutableListOf<UndoAction>()
            val deletedObjNums = mutableSetOf<Int>()

            for (annot in pageAnnots) {
                if (mode == EraserMode.PARTIAL) {
                    when (annot.type) {
                        AnnotationType.INK, AnnotationType.INK_HIGHLIGHT -> {
                            val halfStrokeX = (annot.borderWidth * 0.5f) / dims.widthPt.coerceAtLeast(1f)
                            val halfStrokeY = (annot.borderWidth * 0.5f) / dims.heightPt.coerceAtLeast(1f)
                            val split = AnnotationGeometry.splitInkStrokesByEraser(
                                strokes = annot.inkStrokes,
                                erasePath = erasePath,
                                radiusX = radiusNormX + halfStrokeX * 0.55f,
                                radiusY = radiusNormY + halfStrokeY * 0.55f,
                            )
                            if (split != null) {
                                if (split.isEmpty()) {
                                    if (runCatching { s.deleteAnnotation(pageIndex, annot.objNum) }.getOrDefault(false)) {
                                        deletedObjNums.add(annot.objNum)
                                        batchActions.add(UndoAction.Deleted(annot))
                                    }
                                } else {
                                    val newBounds = AnnotationGeometry.boundsOfStrokes(split)
                                    val req = AnnotUpdateRequest(
                                        pageIndex = pageIndex,
                                        objNum = annot.objNum,
                                        colorRgb = annot.colorRgb,
                                        opacity = if (annot.type.isHighlighter) 1f else annot.opacity,
                                        borderWidth = annot.borderWidth,
                                        fontSize = annot.fontSize,
                                        contents = annot.contents,
                                        rect = newBounds,
                                        inkStrokes = split,
                                    )
                                    if (runCatching { s.updateAnnotation(req) }.getOrDefault(false)) {
                                        batchActions.add(UndoAction.Updated(annot, annot.copy(rect = newBounds, inkStrokes = split)))
                                    }
                                }
                            }
                        }
                        AnnotationType.HIGHLIGHT, AnnotationType.UNDERLINE,
                        AnnotationType.STRIKEOUT, AnnotationType.SQUIGGLY -> {
                            val sourceQuads = annot.quadRects.ifEmpty { listOf(annot.rect) }
                            val remaining = AnnotationGeometry.splitQuadRectsByEraser(
                                quads = sourceQuads,
                                erasePath = erasePath,
                                radiusX = radiusNormX,
                                radiusY = radiusNormY,
                            )
                            if (remaining != null) {
                                if (remaining.isEmpty()) {
                                    if (runCatching { s.deleteAnnotation(pageIndex, annot.objNum) }.getOrDefault(false)) {
                                        deletedObjNums.add(annot.objNum)
                                        batchActions.add(UndoAction.Deleted(annot))
                                    }
                                } else {
                                    val newBounds = AnnotationGeometry.unionRect(remaining)
                                    val req = AnnotUpdateRequest(
                                        pageIndex = pageIndex,
                                        objNum = annot.objNum,
                                        colorRgb = annot.colorRgb,
                                        opacity = if (annot.type.isHighlighter) 1f else annot.opacity,
                                        borderWidth = annot.borderWidth,
                                        fontSize = annot.fontSize,
                                        contents = annot.contents,
                                        rect = newBounds,
                                        quadRects = remaining,
                                    )
                                    if (runCatching { s.updateAnnotation(req) }.getOrDefault(false)) {
                                        batchActions.add(UndoAction.Updated(annot, annot.copy(rect = newBounds, quadRects = remaining)))
                                    }
                                }
                            }
                        }
                        AnnotationType.LINE, AnnotationType.ARROW -> {
                            val ls = annot.lineStart ?: NormalizedPoint(annot.rect.left, annot.rect.top)
                            val le = annot.lineEnd ?: NormalizedPoint(annot.rect.right, annot.rect.bottom)
                            val halfStrokeX = (annot.borderWidth * 0.5f) / dims.widthPt.coerceAtLeast(1f)
                            val halfStrokeY = (annot.borderWidth * 0.5f) / dims.heightPt.coerceAtLeast(1f)
                            val pieces = AnnotationGeometry.splitLineByEraser(
                                start = ls,
                                end = le,
                                erasePath = erasePath,
                                radiusX = radiusNormX + halfStrokeX * 0.55f,
                                radiusY = radiusNormY + halfStrokeY * 0.55f,
                            )
                            if (pieces != null) {
                                if (pieces.isEmpty()) {
                                    if (runCatching { s.deleteAnnotation(pageIndex, annot.objNum) }.getOrDefault(false)) {
                                        deletedObjNums.add(annot.objNum)
                                        batchActions.add(UndoAction.Deleted(annot))
                                    }
                                } else if (pieces.size == 1) {
                                    val (p0, p1) = pieces[0]
                                    val newBounds = NormalizedRect(
                                        minOf(p0.x, p1.x), minOf(p0.y, p1.y),
                                        maxOf(p0.x, p1.x), maxOf(p0.y, p1.y),
                                    )
                                    val req = AnnotUpdateRequest(
                                        pageIndex = pageIndex,
                                        objNum = annot.objNum,
                                        colorRgb = annot.colorRgb,
                                        opacity = annot.opacity,
                                        borderWidth = annot.borderWidth,
                                        fontSize = annot.fontSize,
                                        contents = annot.contents,
                                        rect = newBounds,
                                        lineStart = p0,
                                        lineEnd = p1,
                                    )
                                    if (runCatching { s.updateAnnotation(req) }.getOrDefault(false)) {
                                        batchActions.add(UndoAction.Updated(annot, annot.copy(rect = newBounds, lineStart = p0, lineEnd = p1)))
                                    }
                                } else {
                                    // Split into multiple segments; delete original and add each surviving piece.
                                    if (runCatching { s.deleteAnnotation(pageIndex, annot.objNum) }.getOrDefault(false)) {
                                        deletedObjNums.add(annot.objNum)
                                        batchActions.add(UndoAction.Deleted(annot))
                                        for ((p0, p1) in pieces) {
                                            val keepsArrowHead = annot.type == AnnotationType.ARROW &&
                                                kotlin.math.hypot(p1.x - le.x, p1.y - le.y) < 0.015f
                                            val pieceType = if (keepsArrowHead) AnnotationType.ARROW else AnnotationType.LINE
                                            val newBounds = NormalizedRect(
                                                minOf(p0.x, p1.x), minOf(p0.y, p1.y),
                                                maxOf(p0.x, p1.x), maxOf(p0.y, p1.y),
                                            )
                                            val addReq = AnnotCreateRequest(
                                                pageIndex = pageIndex,
                                                type = pieceType,
                                                rect = newBounds,
                                                colorRgb = annot.colorRgb,
                                                opacity = annot.opacity,
                                                borderWidth = annot.borderWidth,
                                                fontSize = annot.fontSize,
                                                contents = "",
                                                author = annot.author,
                                                lineStart = p0,
                                                lineEnd = p1,
                                            )
                                            val newObj = runCatching { s.addAnnotation(addReq) }.getOrNull()
                                            if (newObj != null) {
                                                batchActions.add(
                                                    UndoAction.Added(
                                                        annot.copy(
                                                            objNum = newObj,
                                                            type = pieceType,
                                                            rect = newBounds,
                                                            contents = "",
                                                            lineStart = p0,
                                                            lineEnd = p1,
                                                        ),
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        AnnotationType.SQUARE, AnnotationType.CIRCLE -> {
                            val halfStrokeX = (annot.borderWidth * 0.5f) / dims.widthPt.coerceAtLeast(1f)
                            val halfStrokeY = (annot.borderWidth * 0.5f) / dims.heightPt.coerceAtLeast(1f)
                            if (annot.fillColorRgb != null) {
                                // Filled shape: carve out only the erased region via an ISO 32000-1 luminosity /SMask
                                // so both the fill and border stay intact everywhere else (and stay vector-sharp).
                                if (AnnotationGeometry.erasePathHitsAnnotation(annot, erasePath, radiusNormX + halfStrokeX * 0.5f, radiusNormY + halfStrokeY * 0.5f)) {
                                    val w = annot.rect.width.coerceAtLeast(1e-4f)
                                    val h = annot.rect.height.coerceAtLeast(1e-4f)
                                    val localStroke = EraseMaskStroke(
                                        radiusX = radiusNormX / w,
                                        radiusY = radiusNormY / h,
                                        points = erasePath.map { pt ->
                                            NormalizedPoint((pt.x - annot.rect.left) / w, (pt.y - annot.rect.top) / h)
                                        },
                                    )
                                    val nextMask = annot.eraseMaskStrokes + localStroke
                                    val req = AnnotUpdateRequest(
                                        pageIndex = pageIndex,
                                        objNum = annot.objNum,
                                        colorRgb = annot.colorRgb,
                                        opacity = annot.opacity,
                                        borderWidth = annot.borderWidth,
                                        fontSize = annot.fontSize,
                                        contents = annot.contents,
                                        fillColorRgb = annot.fillColorRgb,
                                        borderColorRgb = annot.borderColorRgb,
                                        alignment = annot.alignment,
                                        rect = annot.rect,
                                        eraseMaskStrokes = nextMask,
                                    )
                                    if (runCatching { s.updateAnnotation(req) }.getOrDefault(false)) {
                                        batchActions.add(UndoAction.Updated(annot, annot.copy(eraseMaskStrokes = nextMask)))
                                    }
                                }
                            } else {
                                // Unfilled shape: slice the perimeter into editable Ink strokes.
                                val perimeter = AnnotationGeometry.shapePerimeterPolyline(annot.type, annot.rect)
                                val split = AnnotationGeometry.splitInkStrokesByEraser(
                                    strokes = listOf(perimeter),
                                    erasePath = erasePath,
                                    radiusX = radiusNormX + halfStrokeX * 0.55f,
                                    radiusY = radiusNormY + halfStrokeY * 0.55f,
                                )
                                if (split != null) {
                                    if (runCatching { s.deleteAnnotation(pageIndex, annot.objNum) }.getOrDefault(false)) {
                                        deletedObjNums.add(annot.objNum)
                                        batchActions.add(UndoAction.Deleted(annot))
                                        if (split.isNotEmpty()) {
                                            val newBounds = AnnotationGeometry.boundsOfStrokes(split)
                                            val inkReq = AnnotCreateRequest(
                                                pageIndex = pageIndex,
                                                type = AnnotationType.INK,
                                                rect = newBounds,
                                                colorRgb = annot.colorRgb,
                                                opacity = annot.opacity,
                                                borderWidth = annot.borderWidth,
                                                fontSize = annot.fontSize,
                                                contents = "",
                                                author = annot.author,
                                                inkStrokes = split,
                                            )
                                            val newObj = runCatching { s.addAnnotation(inkReq) }.getOrNull()
                                            if (newObj != null) {
                                                batchActions.add(
                                                    UndoAction.Added(
                                                        PdfAnnotation(
                                                            objNum = newObj,
                                                            pageIndex = pageIndex,
                                                            type = AnnotationType.INK,
                                                            rect = newBounds,
                                                            colorRgb = annot.colorRgb,
                                                            opacity = annot.opacity,
                                                            borderWidth = annot.borderWidth,
                                                            fontSize = annot.fontSize,
                                                            contents = "",
                                                            author = annot.author,
                                                            inkStrokes = split,
                                                        ),
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        AnnotationType.FREE_TEXT, AnnotationType.STICKY_NOTE -> {
                            if (AnnotationGeometry.erasePathHitsAnnotation(annot, erasePath, radiusNormX, radiusNormY)) {
                                if (runCatching { s.deleteAnnotation(pageIndex, annot.objNum) }.getOrDefault(false)) {
                                    deletedObjNums.add(annot.objNum)
                                    batchActions.add(UndoAction.Deleted(annot))
                                }
                            }
                        }
                    }
                } else {
                    if (AnnotationGeometry.erasePathHitsAnnotation(annot, erasePath, radiusNormX, radiusNormY)) {
                        if (runCatching { s.deleteAnnotation(pageIndex, annot.objNum) }.getOrDefault(false)) {
                            deletedObjNums.add(annot.objNum)
                            batchActions.add(UndoAction.Deleted(annot))
                        }
                    }
                }
            }
            if (batchActions.isNotEmpty()) {
                undoStack.addLast(if (batchActions.size == 1) batchActions[0] else UndoAction.Batch(batchActions))
                redoStack.clear()
                if (_uiState.value.selectedAnnotation?.let {
                        it.pageIndex == pageIndex && it.objNum in deletedObjNums
                    } == true
                ) {
                    _uiState.update { it.copy(selectedAnnotation = null, hiddenAnnotObjNum = null) }
                }
                refreshPageAnnotations(pageIndex)
                scheduleAutoSave()
            }
        }
    }

    private suspend fun executeUndoAction(s: PdfDocumentSession, action: UndoAction, touchedPages: MutableSet<Int>): UndoAction? {
        return when (action) {
            is UndoAction.Added -> {
                s.deleteAnnotation(action.annotation.pageIndex, action.annotation.objNum)
                touchedPages.add(action.annotation.pageIndex)
                action
            }
            is UndoAction.Deleted -> {
                val a = action.annotation
                val newId = s.addAnnotation(
                    AnnotCreateRequest(
                        pageIndex = a.pageIndex,
                        type = a.type,
                        rect = a.rect,
                        colorRgb = a.colorRgb,
                        opacity = if (a.type.isHighlighter) 1f else a.opacity,
                        borderWidth = a.borderWidth,
                        fontSize = a.fontSize,
                        contents = a.contents,
                        author = a.author,
                        quadRects = a.quadRects,
                        inkStrokes = a.inkStrokes,
                        fillColorRgb = a.fillColorRgb,
                        borderColorRgb = a.borderColorRgb,
                        alignment = a.alignment,
                        lineStart = a.lineStart,
                        lineEnd = a.lineEnd,
                        inReplyToObjNum = a.inReplyToObjNum,
                        eraseMaskStrokes = a.eraseMaskStrokes,
                    ),
                )
                touchedPages.add(a.pageIndex)
                newId?.let {
                    if (it != a.objNum) remapObjNumInStacks(a.pageIndex, a.objNum, it)
                    UndoAction.Deleted(a.copy(objNum = it))
                }
            }
            is UndoAction.Updated -> {
                val b = action.before
                s.updateAnnotation(
                    AnnotUpdateRequest(
                        pageIndex = b.pageIndex,
                        objNum = b.objNum,
                        colorRgb = b.colorRgb,
                        opacity = if (b.type.isHighlighter) 1f else b.opacity,
                        borderWidth = b.borderWidth,
                        fontSize = b.fontSize,
                        contents = b.contents,
                        fillColorRgb = b.fillColorRgb,
                        borderColorRgb = b.borderColorRgb,
                        alignment = b.alignment,
                        rect = b.rect,
                        lineStart = b.lineStart,
                        lineEnd = b.lineEnd,
                        inkStrokes = b.inkStrokes.takeIf { it.isNotEmpty() },
                        quadRects = b.quadRects.takeIf { it.isNotEmpty() },
                        eraseMaskStrokes = b.eraseMaskStrokes,
                    ),
                )
                touchedPages.add(b.pageIndex)
                action
            }
            is UndoAction.Batch -> {
                val inverse = mutableListOf<UndoAction>()
                for (sub in action.actions.asReversed()) {
                    executeUndoAction(s, sub, touchedPages)?.let { inverse.add(it) }
                }
                if (inverse.isNotEmpty()) UndoAction.Batch(inverse.asReversed()) else null
            }
        }
    }

    private suspend fun executeRedoAction(s: PdfDocumentSession, action: UndoAction, touchedPages: MutableSet<Int>): UndoAction? {
        return when (action) {
            is UndoAction.Added -> {
                val a = action.annotation
                val newId = s.addAnnotation(
                    AnnotCreateRequest(
                        pageIndex = a.pageIndex,
                        type = a.type,
                        rect = a.rect,
                        colorRgb = a.colorRgb,
                        opacity = if (a.type.isHighlighter) 1f else a.opacity,
                        borderWidth = a.borderWidth,
                        fontSize = a.fontSize,
                        contents = a.contents,
                        author = a.author,
                        quadRects = a.quadRects,
                        inkStrokes = a.inkStrokes,
                        fillColorRgb = a.fillColorRgb,
                        borderColorRgb = a.borderColorRgb,
                        alignment = a.alignment,
                        lineStart = a.lineStart,
                        lineEnd = a.lineEnd,
                        inReplyToObjNum = a.inReplyToObjNum,
                        eraseMaskStrokes = a.eraseMaskStrokes,
                    ),
                )
                touchedPages.add(a.pageIndex)
                newId?.let {
                    if (it != a.objNum) remapObjNumInStacks(a.pageIndex, a.objNum, it)
                    UndoAction.Added(a.copy(objNum = it))
                }
            }
            is UndoAction.Deleted -> {
                s.deleteAnnotation(action.annotation.pageIndex, action.annotation.objNum)
                touchedPages.add(action.annotation.pageIndex)
                action
            }
            is UndoAction.Updated -> {
                val af = action.after
                s.updateAnnotation(
                    AnnotUpdateRequest(
                        pageIndex = af.pageIndex,
                        objNum = af.objNum,
                        colorRgb = af.colorRgb,
                        opacity = if (af.type.isHighlighter) 1f else af.opacity,
                        borderWidth = af.borderWidth,
                        fontSize = af.fontSize,
                        contents = af.contents,
                        fillColorRgb = af.fillColorRgb,
                        borderColorRgb = af.borderColorRgb,
                        alignment = af.alignment,
                        rect = af.rect,
                        lineStart = af.lineStart,
                        lineEnd = af.lineEnd,
                        inkStrokes = af.inkStrokes.takeIf { it.isNotEmpty() },
                        quadRects = af.quadRects.takeIf { it.isNotEmpty() },
                        eraseMaskStrokes = af.eraseMaskStrokes,
                    ),
                )
                touchedPages.add(af.pageIndex)
                action
            }
            is UndoAction.Batch -> {
                val inverse = mutableListOf<UndoAction>()
                for (sub in action.actions) {
                    executeRedoAction(s, sub, touchedPages)?.let { inverse.add(it) }
                }
                if (inverse.isNotEmpty()) UndoAction.Batch(inverse) else null
            }
        }
    }

    fun undo() {
        val s = session ?: return
        if (_uiState.value.annotateMode && undoStack.size <= annotateSessionStartUndoDepth) return
        val action = undoStack.removeLastOrNull() ?: return
        trackAnnotJob {
            val touchedPages = mutableSetOf<Int>()
            executeUndoAction(s, action, touchedPages)?.let { redoStack.addLast(it) }
            touchedPages.forEach { refreshPageAnnotations(it) }
            scheduleAutoSave()
        }
    }

    fun redo() {
        val s = session ?: return
        val action = redoStack.removeLastOrNull() ?: return
        trackAnnotJob {
            val touchedPages = mutableSetOf<Int>()
            executeRedoAction(s, action, touchedPages)?.let { undoStack.addLast(it) }
            touchedPages.forEach { refreshPageAnnotations(it) }
            scheduleAutoSave()
        }
    }

    private suspend fun refreshPageAnnotations(
        pageIndex: Int,
        selectObjNum: Int? = null,
        resolveOverlayId: Long? = null,
    ) {
        val s = session ?: return
        val pageAnnots = runCatching { s.getAnnotations(pageIndex) }.getOrDefault(emptyList())
        val updatedAll = _uiState.value.allAnnotations.filter { it.pageIndex != pageIndex } + pageAnnots
        val sortedAll = updatedAll.sortedWith(compareBy({ it.pageIndex }, { it.objNum }))
        evictPageFromBitmapCache(pageIndex)
        val updatedSelected = selectObjNum?.let { num ->
            sortedAll.firstOrNull { it.pageIndex == pageIndex && it.objNum == num && !it.isReply }
        } ?: _uiState.value.selectedAnnotation?.let { sel ->
            sortedAll.firstOrNull { it.pageIndex == sel.pageIndex && it.objNum == sel.objNum && !it.isReply }
        }
        _uiState.update {
            val nextRev = (it.pageRevisions[pageIndex] ?: 0) + 1
            val nextPending = if (resolveOverlayId != null) {
                val curList = it.pendingOverlaysByPage[pageIndex].orEmpty()
                val updatedList = curList.map { ov ->
                    if (ov.id == resolveOverlayId) ov.copy(targetRevision = nextRev) else ov
                }
                it.pendingOverlaysByPage + (pageIndex to updatedList)
            } else {
                it.pendingOverlaysByPage
            }
            it.copy(
                allAnnotations = sortedAll,
                annotationsByPage = sortedAll.groupBy { a -> a.pageIndex },
                pendingOverlaysByPage = nextPending,
                selectedAnnotation = updatedSelected,
                pageRevisions = it.pageRevisions + (pageIndex to nextRev),
                canUndo = if (it.annotateMode) undoStack.size > annotateSessionStartUndoDepth else undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
        // Only invalidate cached clean bitmap when no pending move overlay is still using it.
        val hasActivePendingReplace = _uiState.value.pendingOverlaysByPage[pageIndex].orEmpty()
            .any { it.replacesObjNum != null }
        if (!hasActivePendingReplace) {
            cleanBitmapEntry?.let { (key, _) ->
                if (key.startsWith("${pageIndex}_")) cleanBitmapEntry = null
            }
        }
        if (pageIndex == 0) refreshBookCover()
    }

    private fun remapObjNumInAction(action: UndoAction, pageIndex: Int, oldObjNum: Int, newObjNum: Int): UndoAction {
        return when (action) {
            is UndoAction.Added -> if (action.annotation.pageIndex == pageIndex && action.annotation.objNum == oldObjNum) {
                UndoAction.Added(action.annotation.copy(objNum = newObjNum))
            } else action
            is UndoAction.Deleted -> if (action.annotation.pageIndex == pageIndex && action.annotation.objNum == oldObjNum) {
                UndoAction.Deleted(action.annotation.copy(objNum = newObjNum))
            } else action
            is UndoAction.Updated -> {
                val b = if (action.before.pageIndex == pageIndex && action.before.objNum == oldObjNum) {
                    action.before.copy(objNum = newObjNum)
                } else action.before
                val af = if (action.after.pageIndex == pageIndex && action.after.objNum == oldObjNum) {
                    action.after.copy(objNum = newObjNum)
                } else action.after
                if (b !== action.before || af !== action.after) UndoAction.Updated(b, af) else action
            }
            is UndoAction.Batch -> UndoAction.Batch(action.actions.map { remapObjNumInAction(it, pageIndex, oldObjNum, newObjNum) })
        }
    }

    private fun remapObjNumInStacks(pageIndex: Int, oldObjNum: Int, newObjNum: Int) {
        val remappedUndo = undoStack.map { remapObjNumInAction(it, pageIndex, oldObjNum, newObjNum) }
        undoStack.clear()
        remappedUndo.forEach { undoStack.addLast(it) }
        val remappedRedo = redoStack.map { remapObjNumInAction(it, pageIndex, oldObjNum, newObjNum) }
        redoStack.clear()
        remappedRedo.forEach { redoStack.addLast(it) }
    }

    private fun scheduleAutoSave() {
        dirtyVersion++
        // Never auto-write edits made inside annotate mode until the user explicitly taps Save.
        if (_uiState.value.annotateMode) return
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(1800)
            flushSave()
        }
    }

    fun flushSave(force: Boolean = false) {
        val s = session ?: return
        if (!force && _uiState.value.annotateMode) return
        if (!hasUnsavedChanges) return
        readerIoScope.launch {
            saveMutex.withLock {
                while (dirtyVersion > savedVersion) {
                    val targetVersion = dirtyVersion
                    if (!isCleared) {
                        _uiState.update { it.copy(saveStatus = SaveStatus.Saving) }
                    }
                    when (val res = s.saveToOriginalUri(preferIncremental = true)) {
                        is SaveResult.Saved -> {
                            savedVersion = targetVersion
                            if (!isCleared && dirtyVersion == savedVersion) {
                                _uiState.update { it.copy(saveStatus = SaveStatus.Saved(res.incremental)) }
                                readerIoScope.launch {
                                    delay(2000)
                                    if (!isCleared) {
                                        _uiState.update { st ->
                                            if (st.saveStatus is SaveStatus.Saved) st.copy(saveStatus = SaveStatus.Idle) else st
                                        }
                                    }
                                }
                            }
                        }
                        SaveResult.ReadOnlyNeedsCopy -> {
                            if (!isCleared) {
                                _uiState.update { it.copy(saveStatus = SaveStatus.ReadOnlyNeedsCopy) }
                                _events.tryEmit(ReaderEvent.NeedsSaveCopyPicker)
                            }
                            break
                        }
                        is SaveResult.Error -> {
                            if (!isCleared) {
                                _uiState.update { it.copy(saveStatus = SaveStatus.Error(res.message)) }
                            }
                            break
                        }
                    }
                }
            }
        }
    }

    fun saveCopyTo(destUri: Uri) {
        val s = session ?: return
        readerIoScope.launch {
            saveMutex.withLock {
                val targetVersion = dirtyVersion
                if (!isCleared) _uiState.update { it.copy(saveStatus = SaveStatus.Saving) }
                when (val res = s.saveCopyToUri(destUri)) {
                    is SaveResult.Saved -> {
                        savedVersion = targetVersion
                        if (!isCleared) {
                            _uiState.update { it.copy(saveStatus = SaveStatus.Idle) }
                            _events.tryEmit(ReaderEvent.SavedCopySuccess)
                        }
                    }
                    SaveResult.ReadOnlyNeedsCopy -> {
                        if (!isCleared) _uiState.update { it.copy(saveStatus = SaveStatus.Error("Destination is read-only")) }
                    }
                    is SaveResult.Error -> {
                        if (!isCleared) _uiState.update { it.copy(saveStatus = SaveStatus.Error(res.message)) }
                    }
                }
            }
        }
    }

    override fun onCleared() {
        isCleared = true
        renderScheduler.close()
        autoSaveJob?.cancel()
        progressSaveJob?.cancel()
        prefetchJob?.cancel()
        coverRefreshJob?.cancel()
        activeThemeJob?.cancel()
        fullResCache.evictAll()
        previewCache.evictAll()
        cleanBitmapEntry = null

        val lastPosition = pendingProgress
        pendingProgress = null
        val closingSession = session
        session = null
        val shouldFlush = hasUnsavedChanges && !_uiState.value.annotateMode

        readerIoScope.launch {
            if (lastPosition != null && bookId > 0L) {
                runCatching {
                    libraryRepository.updateProgress(
                        bookId = bookId,
                        pageIndex = lastPosition.page,
                        scrollAnchorPage = lastPosition.anchorPage,
                        scrollOffsetFraction = lastPosition.offsetFraction,
                    )
                }
            }
            if (closingSession != null) {
                saveMutex.withLock {
                    if (shouldFlush) {
                        runCatching { closingSession.saveToOriginalUri(preferIncremental = true) }
                    }
                    closingSession.close()
                }
            }
        }
        super.onCleared()
    }

    companion object {
        private const val PREVIEW_WIDTH_PX = 360
        private const val MAX_BASE_WIDTH_PX = 1440
    }
}
