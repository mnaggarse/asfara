package com.mnaggarse.asfar.feature.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mnaggarse.asfar.core.database.LibraryScanner
import com.mnaggarse.asfar.core.database.LibraryStoragePermissions
import com.mnaggarse.asfar.core.database.repository.LibraryRepository
import com.mnaggarse.asfar.core.datastore.SettingsRepository
import com.mnaggarse.asfar.core.model.Book
import com.mnaggarse.asfar.core.model.BookCollection
import com.mnaggarse.asfar.core.model.BookFilter
import com.mnaggarse.asfar.core.model.BookStatus
import com.mnaggarse.asfar.core.model.LibrarySourceMode
import com.mnaggarse.asfar.core.model.SortOption
import com.mnaggarse.asfar.core.model.ViewMode
import com.mnaggarse.asfar.core.model.isBookVisibleInMode
import com.mnaggarse.asfar.core.readerengine.PdfEngineManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Collections
import javax.inject.Inject

data class LibraryUiState(
    val isLoading: Boolean = true,
    val allBooks: List<Book> = emptyList(),
    val visibleBooks: List<Book> = emptyList(),
    val heroBook: Book? = null,
    val collections: List<BookCollection> = emptyList(),
    val viewMode: ViewMode = ViewMode.GRID,
    val sortOption: SortOption = SortOption.RECENT,
    val activeFilter: BookFilter = BookFilter.ALL,
    val activeCollectionId: Long? = null,
    val searchQuery: String = "",
    val isImporting: Boolean = false,
    val importingCount: Int = 0,
    val isScanning: Boolean = false,
    val librarySourceMode: LibrarySourceMode = LibrarySourceMode.MANUAL,
    val folderDisplayName: String? = null,
    val needsStoragePermission: Boolean = false,
    val needsFolderAccess: Boolean = false,
    val selectedBookIds: Set<Long> = emptySet(),
) {
    val isSelectionMode: Boolean
        get() = selectedBookIds.isNotEmpty()
    val allVisibleSelected: Boolean
        get() = visibleBooks.isNotEmpty() && visibleBooks.all { it.id in selectedBookIds }
    val selectedBooks: List<Book>
        get() = visibleBooks.filter { it.id in selectedBookIds }
}

sealed interface LibraryEvent {
    data class PrunedMissingBooks(val count: Int) : LibraryEvent
    data class OpenBook(val bookId: Long) : LibraryEvent
}

internal fun normalizeArabicForSearch(input: String): String {
    val sb = StringBuilder(input.length)
    for (ch in input.lowercase()) {
        when (ch) {
            in '\u064B'..'\u065F', '\u0670', '\u0640' -> continue
            '\u0622', '\u0623', '\u0625', '\u0671' -> sb.append('\u0627')
            '\u0629' -> sb.append('\u0647')
            '\u0649' -> sb.append('\u064A')
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}

@HiltViewModel
class LibraryViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val pdfEngineManager: PdfEngineManager,
    private val libraryScanner: LibraryScanner,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val activeFilter = MutableStateFlow(BookFilter.ALL)
    private val activeCollectionId = MutableStateFlow<Long?>(null)
    private val importingCount = MutableStateFlow(0)
    private val selectedBookIds = MutableStateFlow<Set<Long>>(emptySet())
    private val storageAccessVersion = MutableStateFlow(0)
    private var verifyJob: Job? = null
    private var enrichJob: Job? = null
    private var lastVerifyElapsedMs: Long = 0L
    private var isForeground: Boolean = true
    private val attemptedEnrichUris: MutableSet<String> = Collections.synchronizedSet(HashSet())

    private val _events = MutableSharedFlow<LibraryEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    private data class DisplayAndSourcePrefs(
        val viewMode: ViewMode,
        val sortOption: SortOption,
        val sourceMode: LibrarySourceMode,
        val folderUri: String?,
    )

    private val displayAndSourcePrefs = settingsRepository.settings
        .map { DisplayAndSourcePrefs(it.viewMode, it.sortOption, it.librarySourceMode, it.libraryFolderUri) }
        .distinctUntilChanged()

    private data class QueryAndSelectionState(
        val filter: BookFilter,
        val collectionId: Long?,
        val importingCount: Int,
        val selectedIds: Set<Long>,
        val isScanning: Boolean,
        val storageVersion: Int,
    )

    private val auxState = combine(
        activeFilter,
        activeCollectionId,
        importingCount,
        selectedBookIds,
        combine(libraryScanner.isScanning, storageAccessVersion, ::Pair),
    ) { filter, colId, importing, selectedIds, (scanning, storageVersion) ->
        QueryAndSelectionState(
            filter = filter,
            collectionId = colId,
            importingCount = importing,
            selectedIds = selectedIds,
            isScanning = scanning,
            storageVersion = storageVersion,
        )
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        libraryRepository.observeBooks(),
        libraryRepository.observeCollections(),
        displayAndSourcePrefs,
        searchQuery,
        auxState,
    ) { rawBooks, collections, prefs, query, aux ->
        val (viewMode, sortOption, sourceMode, folderUri) = prefs
        val (filter, colId, importing, selectedIds, scanning, _) = aux
        val books = rawBooks.filter { isBookVisibleInMode(it, sourceMode, folderUri) }
        val visibleCollectionCounts = HashMap<Long, Int>()
        for (book in books) {
            for (cId in book.collectionIds) {
                visibleCollectionCounts[cId] = (visibleCollectionCounts[cId] ?: 0) + 1
            }
        }
        val scopedCollections = collections.map { col ->
            col.copy(bookCount = visibleCollectionCounts[col.id] ?: 0)
        }

        val normQuery = normalizeArabicForSearch(query.trim())
        val filtered = books
            .asSequence()
            .filter { book ->
                if (colId != null) {
                    colId in book.collectionIds
                } else {
                    when (filter) {
                        BookFilter.ALL -> true
                        BookFilter.READING -> book.status == BookStatus.READING
                        BookFilter.FINISHED -> book.status == BookStatus.FINISHED
                        BookFilter.UNREAD -> book.status == BookStatus.UNREAD
                    }
                }
            }
            .filter { book ->
                if (normQuery.isEmpty()) true
                else normalizeArabicForSearch(book.title).contains(normQuery) ||
                    normalizeArabicForSearch(book.author).contains(normQuery)
            }
            .toList()
            .let { list ->
                when (sortOption) {
                    SortOption.RECENT -> list.sortedByDescending { it.lastOpenedAtEpochMs ?: it.addedAtEpochMs }
                    SortOption.TITLE -> list.sortedBy { it.title.lowercase() }
                    SortOption.PROGRESS -> list.sortedByDescending { it.progress }
                    SortOption.DATE_ADDED -> list.sortedByDescending { it.addedAtEpochMs }
                }
            }

        val hero = books
            .filter { it.lastOpenedAtEpochMs != null }
            .maxByOrNull { it.lastOpenedAtEpochMs!! }

        val visibleIds = filtered.mapTo(HashSet(filtered.size)) { it.id }
        val validSelectedIds = if (selectedIds.isEmpty()) {
            emptySet()
        } else {
            selectedIds.filterTo(LinkedHashSet()) { it in visibleIds }
        }

        val needsAllFilesPerm = sourceMode == LibrarySourceMode.ALL_FILES &&
            !LibraryStoragePermissions.hasAllFilesAccess(context)
        val needsFolderAccess = sourceMode == LibrarySourceMode.FOLDER &&
            !LibraryStoragePermissions.hasPersistedFolderReadAccess(context, folderUri)
        val folderName = if (sourceMode == LibrarySourceMode.FOLDER) {
            LibraryStoragePermissions.formatFolderDisplayName(context, folderUri)
        } else {
            null
        }

        LibraryUiState(
            isLoading = false,
            allBooks = books,
            visibleBooks = filtered,
            heroBook = hero,
            collections = scopedCollections,
            viewMode = viewMode,
            sortOption = sortOption,
            activeFilter = filter,
            activeCollectionId = colId,
            searchQuery = query,
            isImporting = importing > 0,
            importingCount = importing,
            isScanning = scanning,
            librarySourceMode = sourceMode,
            folderDisplayName = folderName,
            needsStoragePermission = needsAllFilesPerm,
            needsFolderAccess = needsFolderAccess,
            selectedBookIds = validSelectedIds,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    init {
        viewModelScope.launch {
            settingsRepository.settings
                .map { it.librarySourceMode to it.libraryFolderUri }
                .distinctUntilChanged()
                .collect { (mode, folderUri) ->
                    storageAccessVersion.value++
                    enrichJob?.cancel()
                    if (mode != LibrarySourceMode.MANUAL) {
                        libraryScanner.syncSource(mode, folderUri, force = false)
                        storageAccessVersion.value++
                        if (isForeground) {
                            startMetadataEnrichment(mode, folderUri)
                        }
                    }
                }
        }
    }

    fun verifyLibraryFiles(force: Boolean = false) {
        isForeground = true
        storageAccessVersion.value++
        val now = SystemClock.elapsedRealtime()
        if (!force && (verifyJob?.isActive == true || (lastVerifyElapsedMs > 0L && now - lastVerifyElapsedMs < VERIFY_COOLDOWN_MS))) {
            viewModelScope.launch {
                val settings = settingsRepository.settings.first()
                if (settings.librarySourceMode != LibrarySourceMode.MANUAL) {
                    startMetadataEnrichment(settings.librarySourceMode, settings.libraryFolderUri)
                }
            }
            return
        }
        verifyJob?.cancel()
        lastVerifyElapsedMs = now
        verifyJob = viewModelScope.launch {
            val settings = settingsRepository.settings.first()
            val mode = settings.librarySourceMode
            val folderUri = settings.libraryFolderUri
            val hasAllFiles = LibraryStoragePermissions.hasAllFilesAccess(context)
            if (mode != LibrarySourceMode.MANUAL) {
                libraryScanner.syncSource(mode, folderUri, force = force)
                storageAccessVersion.value++
            }
            val pruned = libraryRepository.pruneMissingBooks(
                mode = mode,
                activeFolderUri = folderUri,
                hasAllFilesAccess = hasAllFiles,
            )
            if (pruned > 0) {
                _events.tryEmit(LibraryEvent.PrunedMissingBooks(pruned))
            }
            if (isForeground && mode != LibrarySourceMode.MANUAL) {
                startMetadataEnrichment(mode, folderUri)
            }
        }
    }

    fun pauseEnrichment() {
        isForeground = false
        enrichJob?.cancel()
    }

    private fun startMetadataEnrichment(mode: LibrarySourceMode, folderUri: String?) {
        if (enrichJob?.isActive == true) return
        enrichJob = viewModelScope.launch {
            try {
                val hasAllFiles = LibraryStoragePermissions.hasAllFilesAccess(context)
                val candidates = libraryRepository.observeBooks()
                    .first()
                    .filter { book ->
                        isBookVisibleInMode(book, mode, folderUri) &&
                            book.coverPath == null &&
                            book.pageCount == 0 &&
                            book.uri !in attemptedEnrichUris &&
                            (!book.uri.startsWith("file://") || hasAllFiles)
                    }
                    .sortedByDescending { it.lastOpenedAtEpochMs ?: it.addedAtEpochMs }

                for (book in candidates) {
                    if (!currentCoroutineContext().isActive || !isForeground) break
                    if (!attemptedEnrichUris.add(book.uri)) continue
                    val info = pdfEngineManager.extractBookInfo(Uri.parse(book.uri))
                    if (info.pageCount > 0 || info.coverPath != null || info.author.isNotBlank()) {
                        libraryRepository.updateDiscoveredMetadata(
                            bookId = book.id,
                            author = info.author,
                            pageCount = info.pageCount,
                            coverPath = info.coverPath,
                            fileSizeBytes = info.fileSizeBytes,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Best-effort enrichment; books remain usable with filename titles.
            }
        }
    }

    fun importBooks(uris: List<Uri>, openFirst: Boolean = false) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            importingCount.value += uris.size
            var firstBookId: Long? = null
            try {
                for (uri in uris) {
                    runCatching {
                        val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        context.contentResolver.takePersistableUriPermission(uri, takeFlags)
                    }.onFailure {
                        runCatching {
                            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    }
                    val info = pdfEngineManager.extractBookInfo(uri)
                    val id = libraryRepository.upsertBook(
                        uri = uri.toString(),
                        title = info.title,
                        author = info.author,
                        pageCount = info.pageCount,
                        coverPath = info.coverPath,
                        fileSizeBytes = info.fileSizeBytes,
                        isManual = true,
                    )
                    if (firstBookId == null && id > 0L) firstBookId = id
                }
            } finally {
                importingCount.value = (importingCount.value - uris.size).coerceAtLeast(0)
            }
            if (openFirst && firstBookId != null && firstBookId > 0L) {
                _events.tryEmit(LibraryEvent.OpenBook(firstBookId))
            }
        }
    }

    fun setViewMode(mode: ViewMode) {
        viewModelScope.launch { settingsRepository.setViewMode(mode) }
    }

    fun setSortOption(option: SortOption) {
        viewModelScope.launch { settingsRepository.setSortOption(option) }
    }

    fun setFilter(filter: BookFilter) {
        activeCollectionId.value = null
        activeFilter.value = filter
        selectedBookIds.value = emptySet()
    }

    fun selectCollection(collectionId: Long?) {
        activeCollectionId.value = collectionId
        if (collectionId != null) activeFilter.value = BookFilter.ALL
        selectedBookIds.value = emptySet()
    }

    fun clearActiveFilterOrCollection() {
        activeCollectionId.value = null
        activeFilter.value = BookFilter.ALL
        selectedBookIds.value = emptySet()
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
        selectedBookIds.value = emptySet()
    }

    fun toggleBookSelection(bookId: Long) {
        selectedBookIds.update { current ->
            if (bookId in current) current - bookId else current + bookId
        }
    }

    fun toggleSelectAll() {
        val visibleIds = uiState.value.visibleBooks.mapTo(LinkedHashSet()) { it.id }
        if (visibleIds.isEmpty()) return
        selectedBookIds.update { current ->
            if (visibleIds.all { it in current }) emptySet() else visibleIds
        }
    }

    fun clearSelection() {
        selectedBookIds.value = emptySet()
    }

    fun renameBook(bookId: Long, newTitle: String) {
        viewModelScope.launch { libraryRepository.renameBook(bookId, newTitle) }
    }

    fun removeBooks(bookIds: Collection<Long>) {
        if (bookIds.isEmpty()) return
        val ids = bookIds.toSet()
        selectedBookIds.update { it - ids }
        viewModelScope.launch { libraryRepository.removeBooks(ids, revokePermission = true) }
    }

    fun createCollection(name: String) {
        viewModelScope.launch { libraryRepository.createCollection(name) }
    }

    fun deleteCollection(collectionId: Long) {
        viewModelScope.launch {
            if (activeCollectionId.value == collectionId) activeCollectionId.value = null
            libraryRepository.deleteCollection(collectionId)
        }
    }

    fun setBooksInCollection(bookIds: Collection<Long>, collectionId: Long, included: Boolean) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch { libraryRepository.setBooksInCollection(bookIds, collectionId, included) }
    }

    companion object {
        private const val VERIFY_COOLDOWN_MS = 15_000L
    }
}
