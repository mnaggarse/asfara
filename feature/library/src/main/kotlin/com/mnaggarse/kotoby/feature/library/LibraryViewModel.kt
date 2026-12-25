package com.mnaggarse.kotoby.feature.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mnaggarse.kotoby.core.database.repository.LibraryRepository
import com.mnaggarse.kotoby.core.datastore.SettingsRepository
import com.mnaggarse.kotoby.core.model.Book
import com.mnaggarse.kotoby.core.model.BookCollection
import com.mnaggarse.kotoby.core.model.BookFilter
import com.mnaggarse.kotoby.core.model.BookStatus
import com.mnaggarse.kotoby.core.model.SortOption
import com.mnaggarse.kotoby.core.model.ViewMode
import com.mnaggarse.kotoby.core.readerengine.PdfEngineManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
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
)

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
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val activeFilter = MutableStateFlow(BookFilter.ALL)
    private val activeCollectionId = MutableStateFlow<Long?>(null)
    private val importingCount = MutableStateFlow(0)
    private var verifyJob: Job? = null
    private var lastVerifyElapsedMs: Long = 0L

    private val _events = MutableSharedFlow<LibraryEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    private val displayPrefs = settingsRepository.settings
        .map { it.viewMode to it.sortOption }
        .distinctUntilChanged()

    val uiState: StateFlow<LibraryUiState> = combine(
        libraryRepository.observeBooks(),
        libraryRepository.observeCollections(),
        displayPrefs,
        searchQuery,
        combine(activeFilter, activeCollectionId, importingCount) { f, c, i -> Triple(f, c, i) },
    ) { books, collections, (viewMode, sortOption), query, (filter, colId, importing) ->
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
                        BookFilter.FAVORITES -> book.isFavorite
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

        LibraryUiState(
            isLoading = false,
            allBooks = books,
            visibleBooks = filtered,
            heroBook = hero,
            collections = collections,
            viewMode = viewMode,
            sortOption = sortOption,
            activeFilter = filter,
            activeCollectionId = colId,
            searchQuery = query,
            isImporting = importing > 0,
            importingCount = importing,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun verifyLibraryFiles(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && (verifyJob?.isActive == true || (lastVerifyElapsedMs > 0L && now - lastVerifyElapsedMs < VERIFY_COOLDOWN_MS))) {
            return
        }
        verifyJob?.cancel()
        lastVerifyElapsedMs = now
        verifyJob = viewModelScope.launch {
            val pruned = libraryRepository.pruneMissingBooks()
            if (pruned > 0) {
                _events.tryEmit(LibraryEvent.PrunedMissingBooks(pruned))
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
    }

    fun selectCollection(collectionId: Long?) {
        activeCollectionId.value = collectionId
        if (collectionId != null) activeFilter.value = BookFilter.ALL
    }

    fun clearActiveFilterOrCollection() {
        activeCollectionId.value = null
        activeFilter.value = BookFilter.ALL
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun toggleFavorite(book: Book) {
        viewModelScope.launch { libraryRepository.toggleFavorite(book.id, !book.isFavorite) }
    }

    fun renameBook(bookId: Long, newTitle: String) {
        viewModelScope.launch { libraryRepository.renameBook(bookId, newTitle) }
    }

    fun removeBook(bookId: Long) {
        viewModelScope.launch { libraryRepository.removeBook(bookId, revokePermission = true) }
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

    fun setBookInCollection(bookId: Long, collectionId: Long, included: Boolean) {
        viewModelScope.launch { libraryRepository.setBookInCollection(bookId, collectionId, included) }
    }

    companion object {
        private const val VERIFY_COOLDOWN_MS = 15_000L
    }
}
