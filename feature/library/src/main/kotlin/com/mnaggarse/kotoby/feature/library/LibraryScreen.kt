@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.mnaggarse.kotoby.feature.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mnaggarse.kotoby.core.designsystem.components.KotobyEmptyState
import com.mnaggarse.kotoby.core.designsystem.components.KotobyLoadingOverlay
import com.mnaggarse.kotoby.core.designsystem.icons.KotobyIcons
import com.mnaggarse.kotoby.core.model.Book
import com.mnaggarse.kotoby.core.model.BookCollection
import com.mnaggarse.kotoby.core.model.BookFilter
import com.mnaggarse.kotoby.core.model.BookStatus
import com.mnaggarse.kotoby.core.model.SortOption
import com.mnaggarse.kotoby.core.model.ViewMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@Composable
fun LibraryScreen(
    onOpenBook: (Long) -> Unit,
    onOpenCollection: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val scope = rememberCoroutineScope()

    val searchBarState = rememberSearchBarState()
    val searchFieldState = rememberTextFieldState(initialText = state.searchQuery)

    var optionsMenuExpanded by remember { mutableStateOf(false) }
    var showCollectionsSheet by rememberSaveable { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Book?>(null) }
    var removeTarget by remember { mutableStateOf<Book?>(null) }
    var deleteCollectionTarget by remember { mutableStateOf<BookCollection?>(null) }
    var collectionTargetId by rememberSaveable { mutableStateOf<Long?>(null) }

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importBooks(uris)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.verifyLibraryFiles()
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is LibraryEvent.PrunedMissingBooks -> {
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.lib_pruned_notice, event.count),
                    )
                }
                is LibraryEvent.OpenBook -> onOpenBook(event.bookId)
            }
        }
    }

    val searchInputField: @Composable () -> Unit = {
        SearchBarDefaults.InputField(
            textFieldState = searchFieldState,
            searchBarState = searchBarState,
            onSearch = { q ->
                viewModel.setSearchQuery(q)
                scope.launch { searchBarState.animateToCollapsed() }
            },
            placeholder = {
                Text(
                    text = stringResource(R.string.lib_search_hint),
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            leadingIcon = {
                IconButton(onClick = { scope.launch { searchBarState.animateToCollapsed() } }) {
                    Icon(KotobyIcons.Back, contentDescription = stringResource(R.string.lib_back))
                }
            },
            trailingIcon = {
                if (searchFieldState.text.isNotEmpty()) {
                    IconButton(onClick = {
                        searchFieldState.setTextAndPlaceCursorAtEnd("")
                        viewModel.setSearchQuery("")
                    }) {
                        Icon(KotobyIcons.Close, contentDescription = stringResource(R.string.lib_cancel))
                    }
                }
            },
            colors = SearchBarDefaults.inputFieldColors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.lib_title),
                        style = MaterialTheme.typography.headlineMediumEmphasized,
                    )
                },
                actions = {
                    if (state.allBooks.isNotEmpty()) {
                        FilledTonalIconButton(
                            onClick = { scope.launch { searchBarState.animateToExpanded() } },
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                        ) {
                            Icon(KotobyIcons.Search, contentDescription = stringResource(R.string.lib_search))
                        }
                        Spacer(Modifier.width(4.dp))
                        val collectionActive = state.activeCollectionId != null
                        FilledTonalIconButton(
                            onClick = { showCollectionsSheet = true },
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (collectionActive) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                                contentColor = if (collectionActive) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            ),
                        ) {
                            Icon(
                                imageVector = KotobyIcons.Folder,
                                contentDescription = stringResource(R.string.lib_manage_collections),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        val favoritesActive = state.activeFilter == BookFilter.FAVORITES
                        val isGrid = state.viewMode == ViewMode.GRID
                        Box {
                            FilledTonalIconButton(
                                onClick = { optionsMenuExpanded = true },
                                shapes = IconButtonDefaults.shapes(),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = if (favoritesActive) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                    contentColor = if (favoritesActive) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                ),
                                modifier = Modifier.semantics {
                                    stateDescription = if (favoritesActive) {
                                        context.getString(R.string.lib_filter_favorites)
                                    } else {
                                        context.getString(R.string.lib_view_and_filter)
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = KotobyIcons.Tune,
                                    contentDescription = stringResource(R.string.lib_view_and_filter),
                                )
                            }
                            DropdownMenu(
                                expanded = optionsMenuExpanded,
                                onDismissRequest = { optionsMenuExpanded = false },
                            ) {
                                MenuSectionLabel(stringResource(R.string.lib_menu_view))
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.lib_view_grid)) },
                                    leadingIcon = { Icon(KotobyIcons.GridView, contentDescription = null) },
                                    trailingIcon = if (isGrid) {
                                        { Icon(KotobyIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                    } else null,
                                    onClick = {
                                        viewModel.setViewMode(ViewMode.GRID)
                                        optionsMenuExpanded = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.lib_view_list)) },
                                    leadingIcon = { Icon(KotobyIcons.ListView, contentDescription = null) },
                                    trailingIcon = if (!isGrid) {
                                        { Icon(KotobyIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                    } else null,
                                    onClick = {
                                        viewModel.setViewMode(ViewMode.LIST)
                                        optionsMenuExpanded = false
                                    },
                                )
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                MenuSectionLabel(stringResource(R.string.lib_menu_filter))
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.lib_filter_favorites)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (favoritesActive) KotobyIcons.HeartFilled else KotobyIcons.Heart,
                                            contentDescription = null,
                                            tint = if (favoritesActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    },
                                    trailingIcon = if (favoritesActive) {
                                        { Icon(KotobyIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                    } else null,
                                    onClick = {
                                        viewModel.setFilter(if (favoritesActive) BookFilter.ALL else BookFilter.FAVORITES)
                                        optionsMenuExpanded = false
                                    },
                                )
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                MenuSectionLabel(stringResource(R.string.lib_sort))
                                SortOption.entries.forEach { option ->
                                    val labelRes = when (option) {
                                        SortOption.RECENT -> R.string.lib_sort_recent
                                        SortOption.TITLE -> R.string.lib_sort_title
                                        SortOption.PROGRESS -> R.string.lib_sort_progress
                                        SortOption.DATE_ADDED -> R.string.lib_sort_added
                                    }
                                    DropdownMenuItem(
                                        text = { Text(stringResource(labelRes)) },
                                        leadingIcon = { Icon(KotobyIcons.Sort, contentDescription = null) },
                                        trailingIcon = if (state.sortOption == option) {
                                            { Icon(KotobyIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                        } else null,
                                        onClick = {
                                            viewModel.setSortOption(option)
                                            optionsMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    FilledTonalIconButton(
                        onClick = onOpenSettings,
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                    ) {
                        Icon(KotobyIcons.Settings, contentDescription = stringResource(R.string.lib_settings))
                    }
                    Spacer(Modifier.width(6.dp))
                },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { pickerLauncher.launch(arrayOf("application/pdf")) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(KotobyIcons.Add, contentDescription = stringResource(R.string.lib_add_book))
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (state.isLoading) {
                Box(modifier = Modifier.fillMaxSize())
            } else if (state.allBooks.isEmpty() && !state.isImporting) {
                KotobyEmptyState(
                    icon = KotobyIcons.Book,
                    title = stringResource(R.string.lib_empty_title),
                    subtitle = stringResource(R.string.lib_empty_subtitle),
                    actionLabel = stringResource(R.string.lib_add_book),
                    onAction = { pickerLauncher.launch(arrayOf("application/pdf")) },
                )
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    AnimatedVisibility(visible = state.isImporting) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            shape = MaterialTheme.shapes.large,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                LinearWavyProgressIndicator(modifier = Modifier.weight(1f))
                                Text(
                                    text = stringResource(R.string.lib_importing, state.importingCount),
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }

                    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                    AnimatedContent(
                        targetState = state.viewMode,
                        transitionSpec = {
                            fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec)
                        },
                        label = "viewMode",
                    ) { mode ->
                        if (mode == ViewMode.GRID) {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 104.dp),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    LibraryHeaderSection(
                                        state = state,
                                        onHeroClick = { state.heroBook?.let { onOpenBook(it.id) } },
                                        onCollectionSelect = onOpenCollection,
                                        onDeleteCollection = { col -> deleteCollectionTarget = col },
                                        onFilterSelect = viewModel::setFilter,
                                        onClearActiveChip = {
                                            viewModel.clearActiveFilterOrCollection()
                                            searchFieldState.setTextAndPlaceCursorAtEnd("")
                                            viewModel.setSearchQuery("")
                                        },
                                    )
                                }
                                if (state.visibleBooks.isEmpty()) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        NoResultsRow()
                                    }
                                } else {
                                    items(state.visibleBooks, key = { it.id }) { book ->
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
                            }
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                item {
                                    LibraryHeaderSection(
                                        state = state,
                                        onHeroClick = { state.heroBook?.let { onOpenBook(it.id) } },
                                        onCollectionSelect = onOpenCollection,
                                        onDeleteCollection = { col -> deleteCollectionTarget = col },
                                        onFilterSelect = viewModel::setFilter,
                                        onClearActiveChip = {
                                            viewModel.clearActiveFilterOrCollection()
                                            searchFieldState.setTextAndPlaceCursorAtEnd("")
                                            viewModel.setSearchQuery("")
                                        },
                                    )
                                }
                                if (state.visibleBooks.isEmpty()) {
                                    item { NoResultsRow() }
                                } else {
                                    items(state.visibleBooks, key = { it.id }) { book ->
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
                }
            }

            if (state.allBooks.isEmpty() && state.isImporting) {
                KotobyLoadingOverlay(message = stringResource(R.string.lib_importing, state.importingCount))
            }
        }
    }

    ExpandedFullScreenSearchBar(
        state = searchBarState,
        inputField = searchInputField,
        colors = SearchBarDefaults.colors(
            containerColor = MaterialTheme.colorScheme.background,
            dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            inputFieldColors = SearchBarDefaults.inputFieldColors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
        ),
    ) {
        val q = searchFieldState.text.toString().trim()
        val normQ = normalizeArabicForSearch(q)
        val matches = if (normQ.isEmpty()) state.allBooks
        else state.allBooks.filter {
            normalizeArabicForSearch(it.title).contains(normQ) ||
                normalizeArabicForSearch(it.author).contains(normQ)
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    text = if (q.isEmpty()) {
                        stringResource(R.string.lib_search_all_books, matches.size)
                    } else {
                        stringResource(R.string.lib_search_results_count, matches.size)
                    },
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
            if (matches.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 56.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.size(64.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = KotobyIcons.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.lib_no_results),
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(matches, key = { it.id }) { book ->
                    SearchResultCard(
                        book = book,
                        onClick = {
                            // Clear search after opening a result so returning to Library shows the full shelf.
                            searchFieldState.setTextAndPlaceCursorAtEnd("")
                            viewModel.setSearchQuery("")
                            scope.launch { searchBarState.animateToCollapsed() }
                            onOpenBook(book.id)
                        },
                    )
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
                        viewModel.deleteCollection(target.id)
                        deleteCollectionTarget = null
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

    if (showCollectionsSheet) {
        CollectionsFilterSheet(
            allBooksCount = state.allBooks.size,
            collections = state.collections,
            activeCollectionId = state.activeCollectionId,
            onSelectCollection = { colId ->
                showCollectionsSheet = false
                if (colId == null) {
                    viewModel.selectCollection(null)
                } else {
                    onOpenCollection(colId)
                }
            },
            onCreateCollection = viewModel::createCollection,
            onDeleteCollection = { id ->
                deleteCollectionTarget = state.collections.firstOrNull { it.id == id }
            },
            onDismiss = { showCollectionsSheet = false },
        )
    }

    collectionTargetId?.let { targetId ->
        val liveBook = state.allBooks.firstOrNull { it.id == targetId }
        if (liveBook != null) {
            ManageBookCollectionsSheet(
                book = liveBook,
                collections = state.collections,
                onToggle = { colId, included -> viewModel.setBookInCollection(liveBook.id, colId, included) },
                onCreateCollection = viewModel::createCollection,
                onDeleteCollection = { id ->
                    deleteCollectionTarget = state.collections.firstOrNull { it.id == id }
                },
                onDismiss = { collectionTargetId = null },
            )
        } else {
            collectionTargetId = null
        }
    }
}

@Composable
private fun LibraryHeaderSection(
    state: LibraryUiState,
    onHeroClick: () -> Unit,
    onCollectionSelect: (Long) -> Unit,
    onDeleteCollection: (BookCollection) -> Unit,
    onFilterSelect: (BookFilter) -> Unit,
    onClearActiveChip: () -> Unit,
) {
    val statusFilters = remember {
        listOf(BookFilter.ALL, BookFilter.READING, BookFilter.FINISHED, BookFilter.UNREAD)
    }
    val activeCollectionName = state.activeCollectionId?.let { id ->
        state.collections.firstOrNull { it.id == id }?.name
    }
    val activeBannerLabel = when {
        state.searchQuery.isNotBlank() -> state.searchQuery
        activeCollectionName != null -> activeCollectionName
        state.activeFilter == BookFilter.FAVORITES -> stringResource(R.string.lib_filter_favorites)
        else -> null
    }

    Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
        state.heroBook?.let { hero ->
            ContinueReadingHeroCard(
                book = hero,
                onClick = onHeroClick,
            )
        }

        // Collections folders section (shown above Categories once at least one collection exists)
        if (state.collections.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.lib_collections_header),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    state.collections.chunked(3).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowItems.forEach { collection ->
                                CollectionFolderCard(
                                    collection = collection,
                                    onClick = { onCollectionSelect(collection.id) },
                                    onLongClick = { onDeleteCollection(collection) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(3 - rowItems.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Categories header + connected expressive ButtonGroup (without Favorites)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.lib_categories_header),
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                statusFilters.forEachIndexed { index, filter ->
                    val labelRes = when (filter) {
                        BookFilter.ALL -> R.string.lib_filter_all
                        BookFilter.READING -> R.string.lib_filter_reading
                        BookFilter.FINISHED -> R.string.lib_filter_finished
                        BookFilter.UNREAD -> R.string.lib_filter_unread
                        BookFilter.FAVORITES -> R.string.lib_filter_favorites
                    }
                    ToggleButton(
                        checked = state.activeCollectionId == null && state.activeFilter == filter,
                        onCheckedChange = { onFilterSelect(filter) },
                        colors = ToggleButtonDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            checkedContainerColor = MaterialTheme.colorScheme.primary,
                            checkedContentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            statusFilters.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        modifier = Modifier.semantics { role = Role.RadioButton },
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            if (activeBannerLabel != null) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    onClick = onClearActiveChip,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = when {
                                state.searchQuery.isNotBlank() -> KotobyIcons.Search
                                activeCollectionName != null -> KotobyIcons.Folder
                                else -> KotobyIcons.HeartFilled
                            },
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = activeBannerLabel,
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = KotobyIcons.Close,
                            contentDescription = stringResource(R.string.lib_clear_filter),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionFolderCard(
    collection: BookCollection,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bodyColor = MaterialTheme.colorScheme.primaryContainer
    val backTabColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
    val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    val contentColor = MaterialTheme.colorScheme.onPrimaryContainer

    val folderShape = remember {
        GenericShape { size, layoutDirection ->
            val w = size.width
            val h = size.height
            val isRtl = layoutDirection == LayoutDirection.Rtl
            fun fx(x: Float): Float = if (isRtl) w - x else x

            val r = h * 0.13f
            val tabH = h * 0.18f
            val tabEnd = w * 0.42f
            val slopeW = w * 0.11f

            moveTo(fx(0f), r)
            quadraticTo(fx(0f), 0f, fx(r), 0f)
            lineTo(fx(tabEnd - r * 0.4f), 0f)
            cubicTo(
                fx(tabEnd + slopeW * 0.25f), 0f,
                fx(tabEnd + slopeW * 0.45f), tabH,
                fx(tabEnd + slopeW), tabH,
            )
            lineTo(fx(w - r), tabH)
            quadraticTo(fx(w), tabH, fx(w), tabH + r)
            lineTo(fx(w), h - r)
            quadraticTo(fx(w), h, fx(w - r), h)
            lineTo(fx(r), h)
            quadraticTo(fx(0f), h, fx(0f), h - r)
            close()
        }
    }

    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Box(
        modifier = modifier
            .aspectRatio(1.28f)
            .clip(folderShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            fun fx(x: Float): Float = if (isRtl) w - x else x

            val r = h * 0.13f
            val tabH = h * 0.18f
            val tabEnd = w * 0.42f
            val slopeW = w * 0.11f

            // Back folder flap visible along the top-end behind the pocket
            val backPath = Path().apply {
                moveTo(fx(0f), r)
                quadraticTo(fx(0f), 0f, fx(r), 0f)
                lineTo(fx(tabEnd - r * 0.4f), 0f)
                cubicTo(
                    fx(tabEnd + slopeW * 0.25f), 0f,
                    fx(tabEnd + slopeW * 0.45f), tabH,
                    fx(tabEnd + slopeW), tabH,
                )
                lineTo(fx(w - r), tabH)
                quadraticTo(fx(w), tabH, fx(w), tabH + r)
                lineTo(fx(w), h - r)
                quadraticTo(fx(w), h, fx(w - r), h)
                lineTo(fx(r), h)
                quadraticTo(fx(0f), h, fx(0f), h - r)
                close()
            }
            drawPath(path = backPath, color = backTabColor)

            // Front pocket slightly lower to create a recognizable layered folder icon
            val pocketTop = tabH + h * 0.08f
            val pocketPath = Path().apply {
                moveTo(fx(0f), pocketTop + r * 0.85f)
                quadraticTo(fx(0f), pocketTop, fx(r), pocketTop)
                lineTo(fx(w - r), pocketTop)
                quadraticTo(fx(w), pocketTop, fx(w), pocketTop + r * 0.85f)
                lineTo(fx(w), h - r)
                quadraticTo(fx(w), h, fx(w - r), h)
                lineTo(fx(r), h)
                quadraticTo(fx(0f), h, fx(0f), h - r)
                close()
            }
            drawPath(path = pocketPath, color = bodyColor)
            drawPath(path = backPath, color = borderColor, style = Stroke(width = 1.2.dp.toPx()))
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 8.dp, end = 8.dp, top = 22.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = collection.name,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.lib_collection_book_count, collection.bookCount),
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ContinueReadingHeroCard(
    book: Book,
    onClick: () -> Unit,
) {
    val isFinished = book.status == BookStatus.FINISHED
    val ctaText = if (isFinished) {
        stringResource(R.string.lib_read_again)
    } else {
        stringResource(R.string.lib_continue_with_page, book.displayPageNumber)
    }
    val pct = (book.progress * 100).roundToInt()

    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.largeIncreased,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Cover + Title / Author
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BookCoverThumbnail(
                    coverPath = book.coverPath,
                    title = book.title,
                    placeholderLabel = stringResource(R.string.lib_book_cover_tag),
                    modifier = Modifier
                        .width(58.dp)
                        .aspectRatio(0.70f)
                        .clip(RoundedCornerShape(10.dp)),
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (book.author.isNotBlank()) {
                        Text(
                            text = book.author,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Page count + percentage + wavy progress bar
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (book.pageCount > 0) {
                            stringResource(R.string.lib_page_of, book.displayPageNumber, book.pageCount)
                        } else "",
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.lib_progress_pct, pct),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                LinearWavyProgressIndicator(
                    progress = { book.progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }

            // Compact full-width pill CTA button
            val ctaHeight = ButtonDefaults.MinHeight
            Button(
                onClick = onClick,
                shapes = ButtonDefaults.shapesFor(ctaHeight),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ctaHeight),
            ) {
                Icon(
                    imageVector = KotobyIcons.Book,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.iconSizeFor(ctaHeight)),
                )
                Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(ctaHeight)))
                Text(
                    text = ctaText,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun BookGridCard(
    book: Book,
    onClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onRename: () -> Unit,
    onManageCollections: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val pct = (book.progress * 100).roundToInt()

    val cardShape = MaterialTheme.shapes.large
    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            shape = cardShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuOpen = true },
                ),
        ) {
            Column(
                modifier = Modifier.padding(
                    start = 7.dp,
                    end = 7.dp,
                    top = 7.dp,
                    bottom = 14.dp,
                ),
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    BookCoverThumbnail(
                        coverPath = book.coverPath,
                        title = book.title,
                        placeholderLabel = book.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.74f)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                    if (book.isFavorite) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(5.dp)
                                .size(22.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = KotobyIcons.HeartFilled,
                                    contentDescription = stringResource(R.string.lib_favorite),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (book.pageCount > 0) {
                            stringResource(R.string.lib_page_of, book.displayPageNumber, book.pageCount)
                        } else {
                            stringResource(R.string.lib_page_number, book.displayPageNumber)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.lib_progress_pct, pct),
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { book.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }
        }
        BookOverflowMenu(
            expanded = menuOpen,
            isFavorite = book.isFavorite,
            onDismiss = { menuOpen = false },
            onToggleFavorite = { menuOpen = false; onFavoriteClick() },
            onRename = { menuOpen = false; onRename() },
            onManageCollections = { menuOpen = false; onManageCollections() },
            onRemove = { menuOpen = false; onRemove() },
        )
    }
}

@Composable
internal fun BookListCard(
    book: Book,
    onClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onRename: () -> Unit,
    onManageCollections: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val pct = (book.progress * 100).roundToInt()

    val cardShape = MaterialTheme.shapes.largeIncreased
    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            shape = cardShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuOpen = true },
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                BookCoverThumbnail(
                    coverPath = book.coverPath,
                    title = book.title,
                    placeholderLabel = stringResource(R.string.lib_book_cover_tag),
                    modifier = Modifier
                        .width(58.dp)
                        .height(81.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = book.title,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (book.isFavorite) {
                            Icon(
                                imageVector = KotobyIcons.HeartFilled,
                                contentDescription = stringResource(R.string.lib_favorite),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(18.dp),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (book.pageCount > 0) {
                                    stringResource(R.string.lib_page_of, book.displayPageNumber, book.pageCount)
                                } else {
                                    stringResource(R.string.lib_page_number, book.displayPageNumber)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                            Text(
                                text = stringResource(R.string.lib_progress_pct, pct),
                                style = MaterialTheme.typography.labelSmallEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { book.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                            strokeCap = StrokeCap.Round,
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                        )
                    }
                }
            }
        }
        BookOverflowMenu(
            expanded = menuOpen,
            isFavorite = book.isFavorite,
            onDismiss = { menuOpen = false },
            onToggleFavorite = { menuOpen = false; onFavoriteClick() },
            onRename = { menuOpen = false; onRename() },
            onManageCollections = { menuOpen = false; onManageCollections() },
            onRemove = { menuOpen = false; onRemove() },
        )
    }
}

@Composable
private fun SearchResultCard(
    book: Book,
    onClick: () -> Unit,
) {
    val pct = (book.progress * 100).roundToInt()
    val cardShape = MaterialTheme.shapes.largeIncreased
    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        ),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BookCoverThumbnail(
                coverPath = book.coverPath,
                title = book.title,
                placeholderLabel = stringResource(R.string.lib_book_cover_tag),
                modifier = Modifier
                    .width(48.dp)
                    .aspectRatio(0.72f)
                    .clip(RoundedCornerShape(10.dp)),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (book.pageCount > 0) {
                            stringResource(R.string.lib_page_of, book.displayPageNumber, book.pageCount)
                        } else {
                            stringResource(R.string.lib_page_number, book.displayPageNumber)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.lib_progress_pct, pct),
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                LinearProgressIndicator(
                    progress = { book.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }
        }
    }
}

@Composable
private fun MenuSectionLabel(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

@Composable
private fun BookOverflowMenu(
    expanded: Boolean,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onManageCollections: () -> Unit,
    onRemove: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = {
                Text(
                    stringResource(
                        if (isFavorite) R.string.lib_remove_from_favorites else R.string.lib_add_to_favorites,
                    ),
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = if (isFavorite) KotobyIcons.HeartFilled else KotobyIcons.Heart,
                    contentDescription = null,
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            onClick = onToggleFavorite,
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.lib_manage_collections)) },
            leadingIcon = { Icon(KotobyIcons.Folder, contentDescription = null) },
            onClick = onManageCollections,
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.lib_rename)) },
            leadingIcon = { Icon(KotobyIcons.FreeText, contentDescription = null) },
            onClick = onRename,
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.lib_remove_from_library)) },
            leadingIcon = { Icon(KotobyIcons.Delete, contentDescription = null) },
            onClick = onRemove,
        )
    }
}

private val coverBitmapCache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
}

@Composable
private fun BookCoverThumbnail(
    coverPath: String?,
    title: String,
    modifier: Modifier = Modifier,
    placeholderLabel: String? = null,
) {
    val cachedInitial = remember(coverPath) {
        if (coverPath.isNullOrBlank()) null
        else coverBitmapCache.get(coverPath)?.takeIf { !it.isRecycled }
    }
    val bitmap by produceState<Bitmap?>(initialValue = cachedInitial, key1 = coverPath) {
        if (coverPath.isNullOrBlank()) {
            value = null
            return@produceState
        }
        coverBitmapCache.get(coverPath)?.takeIf { !it.isRecycled }?.let {
            value = it
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(coverPath)
                if (f.exists()) {
                    BitmapFactory.decodeFile(f.absolutePath)?.also { decoded ->
                        coverBitmapCache.put(coverPath, decoded)
                    }
                } else {
                    null
                }
            }.getOrNull()
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val (bgStart, bgEnd, contentColor) = when ((title.hashCode() and 0x7FFFFFFF) % 3) {
        0 -> Triple(colorScheme.primary, colorScheme.primary.copy(alpha = 0.78f), colorScheme.onPrimary)
        1 -> Triple(colorScheme.tertiary, colorScheme.secondary, colorScheme.onTertiary)
        else -> Triple(colorScheme.secondary, colorScheme.primary, colorScheme.onSecondary)
    }

    Box(
        modifier = modifier.background(Brush.verticalGradient(listOf(bgStart, bgEnd))),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (!placeholderLabel.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                contentAlignment = Alignment.BottomStart,
            ) {
                Text(
                    text = placeholderLabel,
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Icon(
                imageVector = KotobyIcons.Book,
                contentDescription = null,
                tint = contentColor.copy(alpha = 0.85f),
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

@Composable
private fun NoResultsRow() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.lib_no_results),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun RenameBookDialog(
    currentTitle: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var title by rememberSaveable(currentTitle) { mutableStateOf(currentTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lib_rename)) },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { if (title.isNotBlank()) onSave(title) },
                enabled = title.isNotBlank(),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.lib_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.lib_cancel)) }
        },
    )
}

@Composable
private fun CollectionSheetHeader(
    title: String,
    subtitle: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = KotobyIcons.Folder,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CreateCollectionInputRow(
    onCreateCollection: (String) -> Unit,
) {
    var newName by rememberSaveable { mutableStateOf("") }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            placeholder = { Text(stringResource(R.string.lib_collection_name)) },
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
            ),
            modifier = Modifier.weight(1f),
        )
        FilledIconButton(
            onClick = {
                val trimmed = newName.trim()
                if (trimmed.isNotEmpty()) {
                    onCreateCollection(trimmed)
                    newName = ""
                }
            },
            enabled = newName.isNotBlank(),
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(52.dp),
        ) {
            Icon(KotobyIcons.Add, contentDescription = stringResource(R.string.lib_create))
        }
    }
}

@Composable
private fun CollectionsEmptyBox() {
    Surface(
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(50),
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = KotobyIcons.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Text(
                text = stringResource(R.string.lib_no_collections),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CollectionsFilterSheet(
    allBooksCount: Int,
    collections: List<BookCollection>,
    activeCollectionId: Long?,
    onSelectCollection: (Long?) -> Unit,
    onCreateCollection: (String) -> Unit,
    onDeleteCollection: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CollectionSheetHeader(
                title = stringResource(R.string.lib_manage_collections),
                subtitle = if (collections.isNotEmpty()) {
                    stringResource(R.string.lib_collections_count, collections.size)
                } else null,
            )

            CreateCollectionInputRow(onCreateCollection = onCreateCollection)

            val totalRows = 1 + collections.size
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                val allSelected = activeCollectionId == null
                SegmentedListItem(
                    onClick = { onSelectCollection(null) },
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = totalRows),
                    colors = ListItemDefaults.segmentedColors(
                        containerColor = if (allSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                    ),
                    leadingContent = {
                        Icon(
                            imageVector = KotobyIcons.Book,
                            contentDescription = null,
                            tint = if (allSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    supportingContent = { Text(stringResource(R.string.lib_collection_book_count, allBooksCount)) },
                    trailingContent = if (allSelected) {
                        { Icon(KotobyIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                    } else null,
                ) {
                    Text(
                        text = stringResource(R.string.lib_all_books),
                        style = if (allSelected) MaterialTheme.typography.titleSmallEmphasized else MaterialTheme.typography.bodyLarge,
                    )
                }

                collections.forEachIndexed { i, col ->
                    val isSelected = activeCollectionId == col.id
                    SegmentedListItem(
                        onClick = { onSelectCollection(col.id) },
                        shapes = ListItemDefaults.segmentedShapes(index = i + 1, count = totalRows),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                        ),
                        leadingContent = {
                            Icon(
                                imageVector = KotobyIcons.Folder,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        supportingContent = { Text(stringResource(R.string.lib_collection_book_count, col.bookCount)) },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isSelected) {
                                    Icon(
                                        KotobyIcons.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(end = 4.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteCollection(col.id) },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        KotobyIcons.Delete,
                                        contentDescription = stringResource(R.string.lib_delete_collection),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        },
                    ) {
                        Text(
                            text = col.name,
                            style = if (isSelected) MaterialTheme.typography.titleSmallEmphasized else MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (collections.isEmpty()) {
                CollectionsEmptyBox()
            }
        }
    }
}

@Composable
internal fun ManageBookCollectionsSheet(
    book: Book,
    collections: List<BookCollection>,
    onToggle: (Long, Boolean) -> Unit,
    onCreateCollection: (String) -> Unit,
    onDeleteCollection: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CollectionSheetHeader(
                title = stringResource(R.string.lib_manage_collections),
                subtitle = book.title,
            )

            CreateCollectionInputRow(onCreateCollection = onCreateCollection)

            if (collections.isEmpty()) {
                CollectionsEmptyBox()
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    collections.forEachIndexed { index, col ->
                        val checked = col.id in book.collectionIds
                        SegmentedListItem(
                            onClick = { onToggle(col.id, !checked) },
                            shapes = ListItemDefaults.segmentedShapes(index = index, count = collections.size),
                            colors = ListItemDefaults.segmentedColors(
                                containerColor = if (checked) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                            ),
                            leadingContent = {
                                Checkbox(checked = checked, onCheckedChange = null)
                            },
                            supportingContent = {
                                Text(stringResource(R.string.lib_collection_book_count, col.bookCount))
                            },
                            trailingContent = {
                                IconButton(
                                    onClick = { onDeleteCollection(col.id) },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        KotobyIcons.Delete,
                                        contentDescription = stringResource(R.string.lib_delete_collection),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            modifier = Modifier.semantics {
                                role = Role.Checkbox
                                toggleableState = ToggleableState(checked)
                            },
                        ) {
                            Text(
                                text = col.name,
                                style = if (checked) MaterialTheme.typography.titleSmallEmphasized else MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text(
                    text = stringResource(R.string.lib_done),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        }
    }
}
