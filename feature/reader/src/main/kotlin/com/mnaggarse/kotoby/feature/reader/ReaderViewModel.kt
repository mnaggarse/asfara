package com.mnaggarse.kotoby.feature.reader

import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mnaggarse.kotoby.core.database.repository.LibraryRepository
import com.mnaggarse.kotoby.core.datastore.SettingsRepository
import com.mnaggarse.kotoby.core.model.AnnotCreateRequest
import com.mnaggarse.kotoby.core.model.AnnotTool
import com.mnaggarse.kotoby.core.model.AnnotationType
import com.mnaggarse.kotoby.core.model.Book
import com.mnaggarse.kotoby.core.model.Bookmark
import com.mnaggarse.kotoby.core.model.CropSettings
import com.mnaggarse.kotoby.core.model.NormalizedPoint
import com.mnaggarse.kotoby.core.model.NormalizedRect
import com.mnaggarse.kotoby.core.model.PageColorMode
import com.mnaggarse.kotoby.core.model.PageDimensions
import com.mnaggarse.kotoby.core.model.PageScrollMode
import com.mnaggarse.kotoby.core.model.PdfAnnotation
import com.mnaggarse.kotoby.core.model.PdfOutlineItem
import com.mnaggarse.kotoby.core.model.ReaderThemeConfig
import com.mnaggarse.kotoby.core.model.ReadingDirection
import com.mnaggarse.kotoby.core.model.ReflowParagraph
import com.mnaggarse.kotoby.core.model.SaveResult
import com.mnaggarse.kotoby.core.model.SearchHit
import com.mnaggarse.kotoby.core.model.TextHitbox
import com.mnaggarse.kotoby.core.readerengine.OpenSessionResult
import com.mnaggarse.kotoby.core.readerengine.PdfDocumentSession
import com.mnaggarse.kotoby.core.readerengine.PdfEngineManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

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
    data class OpenFailed(val message: String) : ReaderError
}

sealed class UndoAction {
    data class Added(val annotation: PdfAnnotation) : UndoAction()
    data class Deleted(val annotation: PdfAnnotation) : UndoAction()
    data class Updated(val before: PdfAnnotation, val after: PdfAnnotation) : UndoAction()
}

data class ReaderUiState(
    val isLoading: Boolean = true,
    val error: ReaderError = ReaderError.None,
    val needsPassword: Boolean = false,
    val wrongPassword: Boolean = false,
    val book: Book? = null,
    val pageCount: Int = 0,
    val currentPage: Int = 0,
    val pageDimensions: Map<Int, PageDimensions> = emptyMap(),
    val smartCrops: Map<Int, NormalizedRect> = emptyMap(),
    val scrollMode: PageScrollMode = PageScrollMode.VERTICAL_CONTINUOUS,
    val readingDirection: ReadingDirection = ReadingDirection.RTL,
    val cropSettings: CropSettings = CropSettings(),
    val themeConfig: ReaderThemeConfig = ReaderThemeConfig(),
    val keepScreenOn: Boolean = true,
    val volumeKeysPaging: Boolean = false,
    val brightnessOverride: Float = -1f, // -1f means system brightness
    val reflowEnabled: Boolean = false,
    val reflowFontSizeSp: Float = 18f,
    val reflowParagraphs: List<ReflowParagraph> = emptyList(),
    val supportsTextExtraction: Boolean = false,
    val activeTool: AnnotTool = AnnotTool.NONE,
    val selectedColorRgb: Int = 0xFEF08A,
    val inkStrokeWidth: Float = 2.8f,
    val inkHighlightWidth: Float = 14f,
    val freeTextFontSize: Float = 15f,
    val annotationsByPage: Map<Int, List<PdfAnnotation>> = emptyMap(),
    val allAnnotations: List<PdfAnnotation> = emptyList(),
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
) : ViewModel() {

    private val bookId: Long = savedStateHandle.get<Long>("bookId") ?: -1L

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ReaderEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    private var session: PdfDocumentSession? = null
    private var autoSaveJob: Job? = null
    private var searchJob: Job? = null
    private var prefetchJob: Job? = null
    private var coverRefreshJob: Job? = null
    private var hasUnsavedChanges = false

    private val fullPageRect = NormalizedRect(0f, 0f, 1f, 1f)

    private val undoStack = ArrayDeque<UndoAction>()
    private val redoStack = ArrayDeque<UndoAction>()

    // Bounded LRU cache sized to ~48 MB for crisp, silky-smooth scrolling without OOM.
    private val bitmapCache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    init {
        viewModelScope.launch {
            observeBookmarks()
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
                scrollMode = scrollMode,
                readingDirection = direction,
                cropSettings = crop,
                themeConfig = theme,
                keepScreenOn = appSettings.keepScreenOn,
                volumeKeysPaging = appSettings.volumeKeysPaging,
            )
        }

        when (val result = pdfEngineManager.openSession(Uri.parse(book.uri), password)) {
            is OpenSessionResult.Success -> {
                session?.close()
                session = result.session
                result.session.setThemeConfig(theme)
                val count = result.session.pageCount
                val initialPage = book.currentPage.coerceIn(0, (count - 1).coerceAtLeast(0))
                val initialDims = runCatching {
                    result.session.getPageDimensions(initialPage)
                }.getOrDefault(PageDimensions(595f, 842f))
                val initialSmartCrops = if (crop.autoCrop) {
                    val smart = runCatching { result.session.computeSmartCrop(initialPage) }.getOrNull()
                    mapOf(initialPage to (smart ?: fullPageRect))
                } else {
                    emptyMap()
                }

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        needsPassword = false,
                        wrongPassword = false,
                        pageCount = count,
                        currentPage = initialPage,
                        pageDimensions = mapOf(initialPage to initialDims),
                        smartCrops = initialSmartCrops,
                    )
                }
                libraryRepository.updateProgress(bookId, initialPage)
                loadOutlineAndAnnotations()
                prefetchAround(initialPage)
            }
            OpenSessionResult.NeedsPassword -> {
                _uiState.update { it.copy(isLoading = false, needsPassword = true, wrongPassword = false) }
            }
            OpenSessionResult.WrongPassword -> {
                _uiState.update { it.copy(isLoading = false, needsPassword = true, wrongPassword = true) }
            }
            OpenSessionResult.FileMissing -> {
                // Auto-remove missing book per user specification.
                libraryRepository.removeBook(bookId, revokePermission = true)
                _uiState.update { it.copy(isLoading = false, error = ReaderError.FileMissing) }
            }
            is OpenSessionResult.Error -> {
                _uiState.update { it.copy(isLoading = false, error = ReaderError.OpenFailed(result.message)) }
            }
        }
    }

    fun submitPassword(password: String) {
        val chars = password.toCharArray()
        viewModelScope.launch {
            loadBookAndOpen(chars)
            chars.fill('\u0000')
        }
    }

    private fun loadOutlineAndAnnotations() {
        val s = session ?: return
        viewModelScope.launch {
            val outline = runCatching { s.getOutline() }.getOrDefault(emptyList())
            val annots = runCatching { s.getAnnotations(-1) }.getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    outline = outline,
                    allAnnotations = annots,
                    annotationsByPage = annots.groupBy { a -> a.pageIndex },
                )
            }
            val hasText = runCatching { s.hasExtractableText(_uiState.value.currentPage) }.getOrDefault(false)
            _uiState.update {
                it.copy(
                    supportsTextExtraction = hasText,
                    reflowEnabled = if (hasText) it.reflowEnabled else false,
                )
            }
            refreshBookCover()
        }
    }

    private fun refreshBookCover() {
        val s = session ?: return
        val book = _uiState.value.book ?: return
        coverRefreshJob?.cancel()
        coverRefreshJob = viewModelScope.launch {
            val bmp = runCatching { s.renderCoverBitmap() }.getOrNull() ?: return@launch
            try {
                val uri = Uri.parse(book.uri)
                val currentPath = _uiState.value.book?.coverPath ?: book.coverPath
                val newPath = pdfEngineManager.saveCoverBitmap(uri, bmp, currentPath) ?: return@launch
                libraryRepository.updateCoverPath(bookId, newPath)
                _uiState.update { st ->
                    st.copy(book = st.book?.copy(coverPath = newPath))
                }
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    suspend fun getPageDimensions(pageIndex: Int): PageDimensions {
        _uiState.value.pageDimensions[pageIndex]?.let { return it }
        val s = session ?: return PageDimensions(595f, 842f)
        val dims = runCatching { s.getPageDimensions(pageIndex) }.getOrDefault(PageDimensions(595f, 842f))
        _uiState.update { it.copy(pageDimensions = it.pageDimensions + (pageIndex to dims)) }
        return dims
    }

    suspend fun ensurePagePrepared(pageIndex: Int): PageDimensions {
        val dims = getPageDimensions(pageIndex)
        if (_uiState.value.cropSettings.autoCrop && !_uiState.value.smartCrops.containsKey(pageIndex)) {
            computeSmartCropIfNeeded(pageIndex)
        }
        return dims
    }

    suspend fun renderPageBitmap(pageIndex: Int, widthPx: Int): Bitmap? {
        val s = session ?: return null
        val preState = _uiState.value
        if (preState.cropSettings.autoCrop && !preState.smartCrops.containsKey(pageIndex)) {
            computeSmartCropIfNeeded(pageIndex)
        }
        val state = _uiState.value
        val rev = state.pageRevisions[pageIndex] ?: 0
        val cropRect = state.effectiveCropRectForPage(pageIndex)
        val bucketWidth = ((widthPx + 63) / 64) * 64
        val cacheKey = "${pageIndex}_${bucketWidth}_${cropRect.left}_${cropRect.top}_${cropRect.right}_${cropRect.bottom}_${state.renderEpoch}_$rev"
        bitmapCache.get(cacheKey)?.let { if (!it.isRecycled) return it }

        val bmp = runCatching { s.renderPage(pageIndex, bucketWidth, cropRect, preview = false) }.getOrNull()
        if (bmp != null) {
            bitmapCache.put(cacheKey, bmp)
        }
        return bmp
    }

    suspend fun getPageTextHitboxes(pageIndex: Int): List<TextHitbox> {
        val s = session ?: return emptyList()
        val boxes = runCatching { s.getPageTextHitboxes(pageIndex) }.getOrDefault(emptyList())
        if (!_uiState.value.supportsTextExtraction && boxes.any { box -> box.text.any { ch -> !ch.isWhitespace() } }) {
            _uiState.update { it.copy(supportsTextExtraction = true) }
        }
        return boxes
    }

    fun onPageChanged(pageIndex: Int) {
        val state = _uiState.value
        val clamped = pageIndex.coerceIn(0, (state.pageCount - 1).coerceAtLeast(0))
        if (clamped == state.currentPage) return
        _uiState.update { it.copy(currentPage = clamped) }
        prefetchAround(clamped)
        viewModelScope.launch {
            libraryRepository.updateProgress(bookId, clamped)
            if (state.reflowEnabled) loadReflowForCurrentPage()
        }
    }

    fun jumpToPage(pageIndex: Int) {
        val clamped = pageIndex.coerceIn(0, (_uiState.value.pageCount - 1).coerceAtLeast(0))
        onPageChanged(clamped)
        _events.tryEmit(ReaderEvent.JumpToPage(clamped))
    }

    fun toggleBars() {
        _uiState.update { it.copy(barsVisible = !it.barsVisible) }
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
        _uiState.update {
            it.copy(cropSettings = crop, renderEpoch = it.renderEpoch + 1)
        }
        bitmapCache.evictAll()
        viewModelScope.launch {
            libraryRepository.updateCropPrefs(bookId, crop)
            if (crop.autoCrop) prefetchAround(_uiState.value.currentPage)
        }
    }

    private fun prefetchAround(centerPage: Int) {
        val count = _uiState.value.pageCount
        if (count <= 0) return
        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch {
            val order = listOf(0, 1, 2, -1, 3, 4, -2)
                .map { centerPage + it }
                .filter { it in 0 until count }
            for (page in order) {
                getPageDimensions(page)
                if (_uiState.value.cropSettings.autoCrop) {
                    computeSmartCropIfNeeded(page)
                }
            }
        }
    }

    private suspend fun computeSmartCropIfNeeded(pageIndex: Int) {
        val s = session ?: return
        if (_uiState.value.smartCrops.containsKey(pageIndex)) return
        val smart = runCatching { s.computeSmartCrop(pageIndex) }.getOrNull() ?: fullPageRect
        _uiState.update { st ->
            if (st.smartCrops.containsKey(pageIndex)) st
            else st.copy(smartCrops = st.smartCrops + (pageIndex to smart))
        }
    }

    fun updateThemeConfig(theme: ReaderThemeConfig) {
        _uiState.update { it.copy(themeConfig = theme, renderEpoch = it.renderEpoch + 1) }
        bitmapCache.evictAll()
        viewModelScope.launch {
            libraryRepository.updateColorPrefs(bookId, theme)
            session?.setThemeConfig(theme)
        }
    }

    fun setBrightnessOverride(value: Float) {
        _uiState.update { it.copy(brightnessOverride = value) }
    }

    fun toggleReflow() {
        if (!_uiState.value.supportsTextExtraction) return
        val enable = !_uiState.value.reflowEnabled
        _uiState.update { it.copy(reflowEnabled = enable) }
        if (enable) {
            viewModelScope.launch { loadReflowForCurrentPage() }
        }
    }

    fun setReflowFontSize(sp: Float) {
        _uiState.update { it.copy(reflowFontSizeSp = sp.coerceIn(13f, 32f)) }
    }

    private suspend fun loadReflowForCurrentPage() {
        val s = session ?: return
        val paras = runCatching { s.extractReflowParagraphs(_uiState.value.currentPage) }.getOrDefault(emptyList())
        _uiState.update { it.copy(reflowParagraphs = paras) }
    }

    fun setActiveTool(tool: AnnotTool) {
        _uiState.update {
            it.copy(
                activeTool = tool,
                // Pick sensible default ink/highlight color when switching tools.
                selectedColorRgb = when (tool) {
                    AnnotTool.INK -> if (it.selectedColorRgb == 0xFEF08A) 0xEF4444 else it.selectedColorRgb
                    AnnotTool.INK_HIGHLIGHT -> if (it.selectedColorRgb == 0x1E293B) 0xFEF08A else it.selectedColorRgb
                    AnnotTool.FREE_TEXT -> if (it.selectedColorRgb == 0xFEF08A) 0x1E293B else it.selectedColorRgb
                    else -> it.selectedColorRgb
                },
            )
        }
    }

    fun setSelectedColor(rgb: Int) {
        _uiState.update { it.copy(selectedColorRgb = rgb) }
    }

    fun setInkStrokeWidth(width: Float) {
        _uiState.update { it.copy(inkStrokeWidth = width.coerceIn(1f, 10f)) }
    }

    fun setInkHighlightWidth(width: Float) {
        _uiState.update { it.copy(inkHighlightWidth = width.coerceIn(4f, 36f)) }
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
        colorRgb: Int = _uiState.value.selectedColorRgb,
        borderWidth: Float = if (type == AnnotationType.INK_HIGHLIGHT) {
            _uiState.value.inkHighlightWidth
        } else {
            _uiState.value.inkStrokeWidth
        },
    ) {
        val s = session ?: return
        val req = AnnotCreateRequest(
            pageIndex = pageIndex,
            type = type,
            rect = rect,
            colorRgb = colorRgb,
            borderWidth = borderWidth,
            fontSize = _uiState.value.freeTextFontSize,
            contents = contents,
            quadRects = quadRects,
            inkStrokes = inkStrokes,
        )
        viewModelScope.launch {
            val objNum = runCatching { s.addAnnotation(req) }.getOrNull() ?: return@launch
            val created = PdfAnnotation(
                objNum = objNum,
                pageIndex = pageIndex,
                type = type,
                rect = rect,
                colorRgb = req.colorRgb,
                opacity = req.opacity,
                borderWidth = req.borderWidth,
                fontSize = req.fontSize,
                contents = contents,
                quadRects = quadRects,
                inkStrokes = inkStrokes,
            )
            undoStack.addLast(UndoAction.Added(created))
            redoStack.clear()
            refreshPageAnnotations(pageIndex)
            scheduleAutoSave()
        }
    }

    fun updateAnnotation(annot: PdfAnnotation, newColorRgb: Int, newContents: String) {
        val s = session ?: return
        viewModelScope.launch {
            val ok = runCatching {
                s.updateAnnotation(
                    pageIndex = annot.pageIndex,
                    objNum = annot.objNum,
                    colorRgb = newColorRgb,
                    opacity = annot.opacity,
                    fontSize = annot.fontSize,
                    contents = newContents,
                )
            }.getOrDefault(false)
            if (ok) {
                val after = annot.copy(colorRgb = newColorRgb, contents = newContents)
                undoStack.addLast(UndoAction.Updated(annot, after))
                redoStack.clear()
                refreshPageAnnotations(annot.pageIndex)
                scheduleAutoSave()
            }
        }
    }

    fun deleteAnnotation(annot: PdfAnnotation) {
        val s = session ?: return
        viewModelScope.launch {
            val ok = runCatching { s.deleteAnnotation(annot.pageIndex, annot.objNum) }.getOrDefault(false)
            if (ok) {
                undoStack.addLast(UndoAction.Deleted(annot))
                redoStack.clear()
                refreshPageAnnotations(annot.pageIndex)
                scheduleAutoSave()
            }
        }
    }

    fun undo() {
        val s = session ?: return
        val action = undoStack.removeLastOrNull() ?: return
        viewModelScope.launch {
            when (action) {
                is UndoAction.Added -> {
                    s.deleteAnnotation(action.annotation.pageIndex, action.annotation.objNum)
                    redoStack.addLast(action)
                    refreshPageAnnotations(action.annotation.pageIndex)
                }
                is UndoAction.Deleted -> {
                    val a = action.annotation
                    val newId = s.addAnnotation(
                        AnnotCreateRequest(
                            pageIndex = a.pageIndex,
                            type = a.type,
                            rect = a.rect,
                            colorRgb = a.colorRgb,
                            opacity = a.opacity,
                            borderWidth = a.borderWidth,
                            fontSize = a.fontSize,
                            contents = a.contents,
                            quadRects = a.quadRects,
                            inkStrokes = a.inkStrokes,
                        ),
                    )
                    if (newId != null) {
                        redoStack.addLast(UndoAction.Deleted(a.copy(objNum = newId)))
                    }
                    refreshPageAnnotations(a.pageIndex)
                }
                is UndoAction.Updated -> {
                    val b = action.before
                    s.updateAnnotation(b.pageIndex, b.objNum, b.colorRgb, b.opacity, b.fontSize, b.contents)
                    redoStack.addLast(action)
                    refreshPageAnnotations(b.pageIndex)
                }
            }
            scheduleAutoSave()
        }
    }

    fun redo() {
        val s = session ?: return
        val action = redoStack.removeLastOrNull() ?: return
        viewModelScope.launch {
            when (action) {
                is UndoAction.Added -> {
                    val a = action.annotation
                    val newId = s.addAnnotation(
                        AnnotCreateRequest(
                            pageIndex = a.pageIndex,
                            type = a.type,
                            rect = a.rect,
                            colorRgb = a.colorRgb,
                            opacity = a.opacity,
                            borderWidth = a.borderWidth,
                            fontSize = a.fontSize,
                            contents = a.contents,
                            quadRects = a.quadRects,
                            inkStrokes = a.inkStrokes,
                        ),
                    )
                    if (newId != null) {
                        undoStack.addLast(UndoAction.Added(a.copy(objNum = newId)))
                    }
                    refreshPageAnnotations(a.pageIndex)
                }
                is UndoAction.Deleted -> {
                    s.deleteAnnotation(action.annotation.pageIndex, action.annotation.objNum)
                    undoStack.addLast(action)
                    refreshPageAnnotations(action.annotation.pageIndex)
                }
                is UndoAction.Updated -> {
                    val af = action.after
                    s.updateAnnotation(af.pageIndex, af.objNum, af.colorRgb, af.opacity, af.fontSize, af.contents)
                    undoStack.addLast(action)
                    refreshPageAnnotations(af.pageIndex)
                }
            }
            scheduleAutoSave()
        }
    }

    private suspend fun refreshPageAnnotations(pageIndex: Int) {
        val s = session ?: return
        val pageAnnots = runCatching { s.getAnnotations(pageIndex) }.getOrDefault(emptyList())
        val updatedAll = _uiState.value.allAnnotations.filter { it.pageIndex != pageIndex } + pageAnnots
        val sortedAll = updatedAll.sortedWith(compareBy({ it.pageIndex }, { it.objNum }))
        bitmapCache.evictAll()
        _uiState.update {
            it.copy(
                allAnnotations = sortedAll,
                annotationsByPage = sortedAll.groupBy { a -> a.pageIndex },
                pageRevisions = it.pageRevisions + (pageIndex to ((it.pageRevisions[pageIndex] ?: 0) + 1)),
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
        if (pageIndex == 0) {
            refreshBookCover()
        }
    }

    private fun scheduleAutoSave() {
        hasUnsavedChanges = true
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(1800)
            flushSave()
        }
    }

    fun flushSave() {
        val s = session ?: return
        if (!hasUnsavedChanges) return
        viewModelScope.launch {
            _uiState.update { it.copy(saveStatus = SaveStatus.Saving) }
            when (val res = s.saveToOriginalUri(preferIncremental = true)) {
                is SaveResult.Saved -> {
                    hasUnsavedChanges = false
                    _uiState.update { it.copy(saveStatus = SaveStatus.Saved(res.incremental)) }
                    delay(2000)
                    _uiState.update { st ->
                        if (st.saveStatus is SaveStatus.Saved) st.copy(saveStatus = SaveStatus.Idle) else st
                    }
                }
                SaveResult.ReadOnlyNeedsCopy -> {
                    _uiState.update { it.copy(saveStatus = SaveStatus.ReadOnlyNeedsCopy) }
                    _events.tryEmit(ReaderEvent.NeedsSaveCopyPicker)
                }
                is SaveResult.Error -> {
                    _uiState.update { it.copy(saveStatus = SaveStatus.Error(res.message)) }
                }
            }
        }
    }

    fun saveCopyTo(destUri: Uri) {
        val s = session ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(saveStatus = SaveStatus.Saving) }
            when (val res = s.saveCopyToUri(destUri)) {
                is SaveResult.Saved -> {
                    hasUnsavedChanges = false
                    _uiState.update { it.copy(saveStatus = SaveStatus.Idle) }
                    _events.tryEmit(ReaderEvent.SavedCopySuccess)
                }
                SaveResult.ReadOnlyNeedsCopy -> {
                    _uiState.update { it.copy(saveStatus = SaveStatus.Error("Destination is read-only")) }
                }
                is SaveResult.Error -> {
                    _uiState.update { it.copy(saveStatus = SaveStatus.Error(res.message)) }
                }
            }
        }
    }

    override fun onCleared() {
        autoSaveJob?.cancel()
        prefetchJob?.cancel()
        coverRefreshJob?.cancel()
        bitmapCache.evictAll()
        session?.close()
        session = null
        super.onCleared()
    }
}
