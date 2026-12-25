@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.mnaggarse.kotoby.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mnaggarse.kotoby.core.database.repository.LibraryRepository
import com.mnaggarse.kotoby.core.datastore.SettingsRepository
import com.mnaggarse.kotoby.core.designsystem.components.KotobyEmptyState
import com.mnaggarse.kotoby.core.designsystem.icons.KotobyIcons
import com.mnaggarse.kotoby.core.model.Book
import com.mnaggarse.kotoby.core.model.BookCollection
import com.mnaggarse.kotoby.core.model.SortOption
import com.mnaggarse.kotoby.core.model.ViewMode
import com.mnaggarse.kotoby.core.readerengine.di.ReaderIoScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CollectionUiState(
    val isLoading: Boolean = true,
    val collection: BookCollection? = null,
    val allCollections: List<BookCollection> = emptyList(),
    val books: List<Book> = emptyList(),
    val viewMode: ViewMode = ViewMode.GRID,
)

@HiltViewModel
class CollectionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    @param:ReaderIoScope private val ioScope: CoroutineScope,
) : ViewModel() {

    private val collectionId: Long = savedStateHandle.get<Long>("collectionId") ?: -1L

    private val displayPrefs = settingsRepository.settings
        .map { it.viewMode to it.sortOption }
        .distinctUntilChanged()

    val uiState: StateFlow<CollectionUiState> = combine(
        libraryRepository.observeCollections(),
        libraryRepository.observeBooks(),
        displayPrefs,
    ) { collections, allBooks, (viewMode, sortOption) ->
        val current = collections.firstOrNull { it.id == collectionId }
        val filtered = allBooks
            .filter { collectionId in it.collectionIds }
            .let { list ->
                when (sortOption) {
                    SortOption.RECENT -> list.sortedByDescending { it.lastOpenedAtEpochMs ?: it.addedAtEpochMs }
                    SortOption.TITLE -> list.sortedBy { it.title.lowercase() }
                    SortOption.PROGRESS -> list.sortedByDescending { it.progress }
                    SortOption.DATE_ADDED -> list.sortedByDescending { it.addedAtEpochMs }
                }
            }
        CollectionUiState(
            isLoading = false,
            collection = current,
            allCollections = collections,
            books = filtered,
            viewMode = viewMode,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CollectionUiState())

    fun setViewMode(mode: ViewMode) {
        viewModelScope.launch { settingsRepository.setViewMode(mode) }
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

    fun deleteCollection(id: Long) {
        viewModelScope.launch { libraryRepository.deleteCollection(id) }
    }

    fun deleteCollectionAfterExit(id: Long) {
        ioScope.launch {
            delay(250L)
            libraryRepository.deleteCollection(id)
        }
    }

    fun setBookInCollection(bookId: Long, colId: Long, included: Boolean) {
        viewModelScope.launch { libraryRepository.setBookInCollection(bookId, colId, included) }
    }
}

@Composable
fun CollectionScreen(
    onBack: () -> Unit,
    onOpenBook: (Long) -> Unit,
    viewModel: CollectionViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    var renameTarget by remember { mutableStateOf<Book?>(null) }
    var removeTarget by remember { mutableStateOf<Book?>(null) }
    var deleteCollectionTarget by remember { mutableStateOf<BookCollection?>(null) }
    var collectionTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var isExitingAfterDelete by remember { mutableStateOf(false) }

    // If the currently viewed collection is deleted externally, exit cleanly back to the library.
    LaunchedEffect(state.isLoading, state.collection, isExitingAfterDelete) {
        if (!isExitingAfterDelete && !state.isLoading && state.collection == null) {
            onBack()
        }
    }

    val currentCollection = state.collection

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = currentCollection?.name.orEmpty(),
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (currentCollection != null) {
                            Text(
                                text = stringResource(R.string.lib_collection_book_count, state.books.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(KotobyIcons.Back, contentDescription = stringResource(R.string.lib_back))
                    }
                },
                actions = {
                    val isGrid = state.viewMode == ViewMode.GRID
                    FilledTonalIconButton(
                        onClick = { viewModel.setViewMode(if (isGrid) ViewMode.LIST else ViewMode.GRID) },
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                    ) {
                        Icon(
                            imageVector = if (isGrid) KotobyIcons.ListView else KotobyIcons.GridView,
                            contentDescription = stringResource(if (isGrid) R.string.lib_view_list else R.string.lib_view_grid),
                        )
                    }
                    if (currentCollection != null) {
                        Spacer(Modifier.width(4.dp))
                        FilledTonalIconButton(
                            onClick = { deleteCollectionTarget = currentCollection },
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                        ) {
                            Icon(
                                imageVector = KotobyIcons.Delete,
                                contentDescription = stringResource(R.string.lib_delete_collection),
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (!state.isLoading && state.books.isEmpty()) {
                KotobyEmptyState(
                    icon = KotobyIcons.Folder,
                    title = stringResource(R.string.lib_collection_empty_title),
                    subtitle = stringResource(R.string.lib_collection_empty_subtitle),
                )
            } else if (state.viewMode == ViewMode.GRID) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.books, key = { it.id }) { book ->
                        BookGridCard(
                            book = book,
                            onClick = { onOpenBook(book.id) },
                            onFavoriteClick = { viewModel.toggleFavorite(book) },
                            onRename = { renameTarget = book },
                            onManageCollections = { collectionTargetId = book.id },
                            onRemove = { removeTarget = book },
                            modifier = Modifier.animateItem(
                                placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                            ),
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.books, key = { it.id }) { book ->
                        BookListCard(
                            book = book,
                            onClick = { onOpenBook(book.id) },
                            onFavoriteClick = { viewModel.toggleFavorite(book) },
                            onRename = { renameTarget = book },
                            onManageCollections = { collectionTargetId = book.id },
                            onRemove = { removeTarget = book },
                            modifier = Modifier.animateItem(
                                placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                            ),
                        )
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        RenameBookDialog(
            currentTitle = target.title,
            onDismiss = { renameTarget = null },
            onSave = { newName ->
                viewModel.renameBook(target.id, newName)
                renameTarget = null
            },
        )
    }

    removeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text(stringResource(R.string.lib_remove_confirm_title)) },
            text = { Text(stringResource(R.string.lib_remove_confirm_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeBook(target.id)
                        removeTarget = null
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.lib_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { removeTarget = null }) {
                    Text(stringResource(R.string.lib_cancel))
                }
            },
        )
    }

    deleteCollectionTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCollectionTarget = null },
            title = { Text(stringResource(R.string.lib_delete_collection_confirm_title)) },
            text = { Text(stringResource(R.string.lib_delete_collection_confirm_body, target.name)) },
            confirmButton = {
                Button(
                    onClick = {
                        val isCurrent = target.id == currentCollection?.id
                        deleteCollectionTarget = null
                        if (isCurrent) {
                            isExitingAfterDelete = true
                            onBack()
                            viewModel.deleteCollectionAfterExit(target.id)
                        } else {
                            viewModel.deleteCollection(target.id)
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.lib_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCollectionTarget = null }) {
                    Text(stringResource(R.string.lib_cancel))
                }
            },
        )
    }

    collectionTargetId?.let { targetId ->
        val liveBook = state.books.firstOrNull { it.id == targetId }
        if (liveBook != null) {
            ManageBookCollectionsSheet(
                book = liveBook,
                collections = state.allCollections,
                onToggle = { colId, included -> viewModel.setBookInCollection(liveBook.id, colId, included) },
                onCreateCollection = viewModel::createCollection,
                onDeleteCollection = { id ->
                    deleteCollectionTarget = state.allCollections.firstOrNull { it.id == id }
                },
                onDismiss = { collectionTargetId = null },
            )
        } else {
            collectionTargetId = null
        }
    }
}
