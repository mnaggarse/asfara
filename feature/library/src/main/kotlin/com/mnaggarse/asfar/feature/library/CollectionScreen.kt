@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.mnaggarse.asfar.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material3.FloatingToolbarDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import com.mnaggarse.asfar.core.database.repository.LibraryRepository
import com.mnaggarse.asfar.core.datastore.SettingsRepository
import com.mnaggarse.asfar.core.designsystem.components.AsfarEmptyState
import com.mnaggarse.asfar.core.designsystem.icons.AsfarIcons
import com.mnaggarse.asfar.core.model.Book
import com.mnaggarse.asfar.core.model.BookCollection
import com.mnaggarse.asfar.core.model.LibrarySourceMode
import com.mnaggarse.asfar.core.model.SortOption
import com.mnaggarse.asfar.core.model.ViewMode
import com.mnaggarse.asfar.core.model.isBookVisibleInMode
import com.mnaggarse.asfar.core.readerengine.di.ReaderIoScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CollectionUiState(
    val isLoading: Boolean = true,
    val collection: BookCollection? = null,
    val allCollections: List<BookCollection> = emptyList(),
    val books: List<Book> = emptyList(),
    val viewMode: ViewMode = ViewMode.GRID,
    val selectedBookIds: Set<Long> = emptySet(),
) {
    val isSelectionMode: Boolean
        get() = selectedBookIds.isNotEmpty()
    val allVisibleSelected: Boolean
        get() = books.isNotEmpty() && books.all { it.id in selectedBookIds }
    val selectedBooks: List<Book>
        get() = books.filter { it.id in selectedBookIds }
}

@HiltViewModel
class CollectionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    @param:ReaderIoScope private val ioScope: CoroutineScope,
) : ViewModel() {

    private val collectionId: Long = savedStateHandle.get<Long>("collectionId") ?: -1L
    private val selectedBookIds = MutableStateFlow<Set<Long>>(emptySet())

    private data class CollectionDisplayPrefs(
        val viewMode: ViewMode,
        val sortOption: SortOption,
        val sourceMode: LibrarySourceMode,
        val folderUri: String?,
    )

    private val displayPrefs = settingsRepository.settings
        .map { CollectionDisplayPrefs(it.viewMode, it.sortOption, it.librarySourceMode, it.libraryFolderUri) }
        .distinctUntilChanged()

    val uiState: StateFlow<CollectionUiState> = combine(
        libraryRepository.observeCollections(),
        libraryRepository.observeBooks(),
        displayPrefs,
        selectedBookIds,
    ) { collections, allBooks, prefs, selectedIds ->
        val (viewMode, sortOption, sourceMode, folderUri) = prefs
        val current = collections.firstOrNull { it.id == collectionId }
        val filtered = allBooks
            .filter { collectionId in it.collectionIds && isBookVisibleInMode(it, sourceMode, folderUri) }
            .let { list ->
                when (sortOption) {
                    SortOption.RECENT -> list.sortedByDescending { it.lastOpenedAtEpochMs ?: it.addedAtEpochMs }
                    SortOption.TITLE -> list.sortedBy { it.title.lowercase() }
                    SortOption.PROGRESS -> list.sortedByDescending { it.progress }
                    SortOption.DATE_ADDED -> list.sortedByDescending { it.addedAtEpochMs }
                }
            }
        val visibleIds = filtered.mapTo(HashSet(filtered.size)) { it.id }
        val validSelectedIds = if (selectedIds.isEmpty()) {
            emptySet()
        } else {
            selectedIds.filterTo(LinkedHashSet()) { it in visibleIds }
        }
        CollectionUiState(
            isLoading = false,
            collection = current,
            allCollections = collections,
            books = filtered,
            viewMode = viewMode,
            selectedBookIds = validSelectedIds,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CollectionUiState())

    fun setViewMode(mode: ViewMode) {
        viewModelScope.launch { settingsRepository.setViewMode(mode) }
    }

    fun toggleBookSelection(bookId: Long) {
        selectedBookIds.update { current ->
            if (bookId in current) current - bookId else current + bookId
        }
    }

    fun toggleSelectAll() {
        val visibleIds = uiState.value.books.mapTo(LinkedHashSet()) { it.id }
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

    fun deleteCollection(id: Long) {
        viewModelScope.launch { libraryRepository.deleteCollection(id) }
    }

    fun deleteCollectionAfterExit(id: Long) {
        ioScope.launch {
            delay(250L)
            libraryRepository.deleteCollection(id)
        }
    }

    fun setBooksInCollection(bookIds: Collection<Long>, colId: Long, included: Boolean) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch { libraryRepository.setBooksInCollection(bookIds, colId, included) }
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
    var showRemoveSelectedDialog by rememberSaveable { mutableStateOf(false) }
    var deleteCollectionTarget by remember { mutableStateOf<BookCollection?>(null) }
    var showManageBooksCollectionsSheet by rememberSaveable { mutableStateOf(false) }
    var isExitingAfterDelete by remember { mutableStateOf(false) }
    var lastSelectedCount by remember { mutableIntStateOf(0) }
    if (state.selectedBookIds.isNotEmpty()) {
        lastSelectedCount = state.selectedBookIds.size
    }

    BackHandler(enabled = state.isSelectionMode) {
        viewModel.clearSelection()
    }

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
            val motion = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = state.isSelectionMode,
                transitionSpec = {
                    fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.defaultEffectsSpec())
                },
                label = "collectionTopBar",
            ) { inSelectionMode ->
                if (inSelectionMode) {
                    SelectionTopAppBar(
                        selectedCount = if (state.selectedBookIds.isNotEmpty()) state.selectedBookIds.size else lastSelectedCount,
                        allSelected = state.allVisibleSelected,
                        onClearSelection = viewModel::clearSelection,
                        onToggleSelectAll = viewModel::toggleSelectAll,
                        scrollBehavior = scrollBehavior,
                    )
                } else {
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
                                Icon(AsfarIcons.Back, contentDescription = stringResource(R.string.lib_back))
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
                                    imageVector = if (isGrid) AsfarIcons.ListView else AsfarIcons.GridView,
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
                                        imageVector = AsfarIcons.Delete,
                                        contentDescription = stringResource(R.string.lib_delete_collection),
                                    )
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                        },
                        scrollBehavior = scrollBehavior,
                    )
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val bottomPadding = if (state.isSelectionMode) 112.dp else 32.dp
            if (!state.isLoading && state.books.isEmpty()) {
                AsfarEmptyState(
                    icon = AsfarIcons.Folder,
                    title = stringResource(R.string.lib_collection_empty_title),
                    subtitle = stringResource(R.string.lib_collection_empty_subtitle),
                )
            } else if (state.viewMode == ViewMode.GRID) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.books, key = { it.id }) { book ->
                        val isSelected = book.id in state.selectedBookIds
                        BookGridCard(
                            book = book,
                            selectionMode = state.isSelectionMode,
                            selected = isSelected,
                            onClick = {
                                if (state.isSelectionMode) {
                                    viewModel.toggleBookSelection(book.id)
                                } else {
                                    onOpenBook(book.id)
                                }
                            },
                            onLongClick = { viewModel.toggleBookSelection(book.id) },
                            modifier = Modifier.animateItem(
                                placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                            ),
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.books, key = { it.id }) { book ->
                        val isSelected = book.id in state.selectedBookIds
                        BookListCard(
                            book = book,
                            selectionMode = state.isSelectionMode,
                            selected = isSelected,
                            onClick = {
                                if (state.isSelectionMode) {
                                    viewModel.toggleBookSelection(book.id)
                                } else {
                                    onOpenBook(book.id)
                                }
                            },
                            onLongClick = { viewModel.toggleBookSelection(book.id) },
                            modifier = Modifier.animateItem(
                                placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                            ),
                        )
                    }
                }
            }

            SelectionFloatingToolbar(
                visible = state.isSelectionMode,
                selectedCount = if (state.selectedBookIds.isNotEmpty()) state.selectedBookIds.size else lastSelectedCount,
                onManageCollections = {
                    if (state.selectedBooks.isNotEmpty()) showManageBooksCollectionsSheet = true
                },
                onRename = {
                    state.selectedBooks.singleOrNull()?.let { renameTarget = it }
                },
                onRemove = {
                    if (state.selectedBookIds.isNotEmpty()) showRemoveSelectedDialog = true
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = FloatingToolbarDefaults.ScreenOffset),
            )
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

    if (showRemoveSelectedDialog) {
        val count = state.selectedBookIds.size
        if (count > 0) {
            RemoveBooksConfirmDialog(
                count = count,
                onDismiss = { showRemoveSelectedDialog = false },
                onConfirm = {
                    val ids = state.selectedBookIds
                    showRemoveSelectedDialog = false
                    viewModel.removeBooks(ids)
                },
            )
        } else {
            showRemoveSelectedDialog = false
        }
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

    if (showManageBooksCollectionsSheet) {
        val liveBooks = state.selectedBooks
        if (liveBooks.isNotEmpty()) {
            ManageBooksCollectionsSheet(
                books = liveBooks,
                collections = state.allCollections,
                onToggle = { colId, included ->
                    viewModel.setBooksInCollection(liveBooks.map { it.id }, colId, included)
                },
                onCreateCollection = viewModel::createCollection,
                onDeleteCollection = { id ->
                    deleteCollectionTarget = state.allCollections.firstOrNull { it.id == id }
                },
                onDismiss = { showManageBooksCollectionsSheet = false },
            )
        } else {
            showManageBooksCollectionsSheet = false
        }
    }
}
