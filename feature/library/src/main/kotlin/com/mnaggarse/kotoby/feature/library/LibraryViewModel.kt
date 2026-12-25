package com.mnaggarse.kotoby.feature.library

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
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
    val readingCount: Int = 0,
)

sealed interface LibraryEvent {
    data class PrunedMissingBooks(val count: Int) : LibraryEvent
    data class OpenBook(val bookId: Long) : LibraryEvent
}

@HiltViewModel
class LibraryViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val pdfEngineManager: PdfEngineManager,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val activeFilter = MutableStateFlow(BookFilter.ALL)
    private val activeCollectionId = MutableStateFlow<Long?>(null)
    private val importingCount = MutableStateFlow(0)

    private val _events = MutableSharedFlow<LibraryEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    val uiState: StateFlow<LibraryUiState> = combine(
        libraryRepository.observeBooks(),
        libraryRepository.observeCollections(),
        settingsRepository.settings,
        searchQuery,
        combine(activeFilter, activeCollectionId, importingCount) { f, c, i -> Triple(f, c, i) },
    ) { books, collections, settings, query, (filter, colId, importing) ->
        val filtered = books
            .asSequence()
            .filter { book ->
                when {
                    colId != null -> colId in book.collectionIds
                    filter == BookFilter.ALL -> true
                    filter == BookFilter.READING -> book.status == BookStatus.READING
                    filter == BookFilter.FINISHED -> book.status == BookStatus.FINISHED
                    filter == BookFilter.UNREAD -> book.status == BookStatus.UNREAD
                    filter == BookFilter.FAVORITES -> book.isFavorite
                    else -> true
                }
            }
            .filter { book ->
                if (query.isBlank()) true
                else book.title.contains(query.trim(), ignoreCase = true) ||
                    book.author.contains(query.trim(), ignoreCase = true)
            }
            .toList()
            .let { list ->
                when (settings.sortOption) {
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
            viewMode = settings.viewMode,
            sortOption = settings.sortOption,
            activeFilter = filter,
            activeCollectionId = colId,
            searchQuery = query,
            isImporting = importing > 0,
            importingCount = importing,
            readingCount = books.count { it.status == BookStatus.READING },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun verifyLibraryFiles() {
        viewModelScope.launch {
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
                    if (firstBookId == null) firstBookId = id
                }
            } finally {
                importingCount.value = (importingCount.value - uris.size).coerceAtLeast(0)
            }
            if (openFirst && firstBookId != null) {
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
}
