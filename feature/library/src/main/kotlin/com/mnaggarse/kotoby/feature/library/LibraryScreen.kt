@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.mnaggarse.kotoby.feature.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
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

    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showCreateCollectionDialog by rememberSaveable { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Book?>(null) }
    var removeTarget by remember { mutableStateOf<Book?>(null) }
    var collectionTarget by remember { mutableStateOf<Book?>(null) }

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
            placeholder = { Text(stringResource(R.string.lib_search_hint)) },
            leadingIcon = { Icon(KotobyIcons.Search, contentDescription = null) },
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
                        val isGrid = state.viewMode == ViewMode.GRID
                        val currentModeLabel = stringResource(if (isGrid) R.string.lib_view_grid else R.string.lib_view_list)
                        FilledTonalIconButton(
                            onClick = {
                                viewModel.setViewMode(if (isGrid) ViewMode.LIST else ViewMode.GRID)
                            },
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                            modifier = Modifier.semantics { stateDescription = currentModeLabel },
                        ) {
                            Icon(
                                imageVector = if (isGrid) KotobyIcons.ListView else KotobyIcons.GridView,
                                contentDescription = stringResource(if (isGrid) R.string.lib_view_list else R.string.lib_view_grid),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Box {
                            FilledTonalIconButton(
                                onClick = { sortMenuExpanded = true },
                                shapes = IconButtonDefaults.shapes(),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                ),
                            ) {
                                Icon(KotobyIcons.Sort, contentDescription = stringResource(R.string.lib_sort))
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                            ) {
                                SortOption.entries.forEach { option ->
                                    val labelRes = when (option) {
                                        SortOption.RECENT -> R.string.lib_sort_recent
                                        SortOption.TITLE -> R.string.lib_sort_title
                                        SortOption.PROGRESS -> R.string.lib_sort_progress
                                        SortOption.DATE_ADDED -> R.string.lib_sort_added
                                    }
                                    DropdownMenuItem(
                                        text = { Text(stringResource(labelRes)) },
                                        trailingIcon = if (state.sortOption == option) {
                                            { Icon(KotobyIcons.Check, contentDescription = null) }
                                        } else null,
                                        onClick = {
                                            viewModel.setSortOption(option)
                                            sortMenuExpanded = false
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
            if (state.allBooks.isEmpty() && !state.isImporting) {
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
                                columns = GridCells.Adaptive(minSize = 152.dp),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    LibraryHeaderSection(
                                        state = state,
                                        onHeroClick = { state.heroBook?.let { onOpenBook(it.id) } },
                                        onAddBooks = { pickerLauncher.launch(arrayOf("application/pdf")) },
                                        onFilterSelect = viewModel::setFilter,
                                        onCollectionSelect = viewModel::selectCollection,
                                        onNewCollection = { showCreateCollectionDialog = true },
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
                                            isActiveBook = book.id == state.heroBook?.id,
                                            onClick = { onOpenBook(book.id) },
                                            onFavoriteClick = { viewModel.toggleFavorite(book) },
                                            onRename = { renameTarget = book },
                                            onManageCollections = { collectionTarget = book },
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
                                        onAddBooks = { pickerLauncher.launch(arrayOf("application/pdf")) },
                                        onFilterSelect = viewModel::setFilter,
                                        onCollectionSelect = viewModel::selectCollection,
                                        onNewCollection = { showCreateCollectionDialog = true },
                                    )
                                }
                                if (state.visibleBooks.isEmpty()) {
                                    item { NoResultsRow() }
                                } else {
                                    items(state.visibleBooks, key = { it.id }) { book ->
                                        BookListCard(
                                            book = book,
                                            isActiveBook = book.id == state.heroBook?.id,
                                            onClick = { onOpenBook(book.id) },
                                            onFavoriteClick = { viewModel.toggleFavorite(book) },
                                            onRename = { renameTarget = book },
                                            onManageCollections = { collectionTarget = book },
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

    ExpandedFullScreenSearchBar(state = searchBarState, inputField = searchInputField) {
        val q = searchFieldState.text.toString().trim()
        val matches = if (q.isEmpty()) state.allBooks
        else state.allBooks.filter {
            it.title.contains(q, ignoreCase = true) || it.author.contains(q, ignoreCase = true)
        }
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            items(matches, key = { it.id }) { book ->
                ListItem(
                    onClick = {
                        viewModel.setSearchQuery(q)
                        scope.launch { searchBarState.animateToCollapsed() }
                        onOpenBook(book.id)
                    },
                    leadingContent = {
                        BookCoverThumbnail(
                            coverPath = book.coverPath,
                            title = book.title,
                            modifier = Modifier
                                .width(40.dp)
                                .aspectRatio(0.7f)
                                .clip(MaterialTheme.shapes.small),
                        )
                    },
                    supportingContent = {
                        Text(stringResource(R.string.lib_pages_count, book.pageCount))
                    },
                ) {
                    Text(book.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    if (showCreateCollectionDialog) {
        CreateCollectionDialog(
            onDismiss = { showCreateCollectionDialog = false },
            onCreate = { name ->
                viewModel.createCollection(name)
                showCreateCollectionDialog = false
            },
        )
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

    collectionTarget?.let { target ->
        ManageBookCollectionsDialog(
            book = target,
            collections = state.collections,
            onToggle = { colId, included -> viewModel.setBookInCollection(target.id, colId, included) },
            onCreateCollection = { name -> viewModel.createCollection(name) },
            onDeleteCollection = { colId -> viewModel.deleteCollection(colId) },
            onDismiss = { collectionTarget = null },
        )
    }
}

@Composable
private fun LibraryHeaderSection(
    state: LibraryUiState,
    onHeroClick: () -> Unit,
    onAddBooks: () -> Unit,
    onFilterSelect: (BookFilter) -> Unit,
    onCollectionSelect: (Long?) -> Unit,
    onNewCollection: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        state.heroBook?.let { hero ->
            ContinueReadingHeroCard(
                book = hero,
                onClick = onHeroClick,
            )
        }

        // Categories header + connected expressive ButtonGroup
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.lib_categories_header),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BookFilter.entries.forEachIndexed { index, filter ->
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
                            BookFilter.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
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
        }

        // My Library section header with count badge + "+ Add PDF" action
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.lib_my_library_header),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = CircleShape,
                    ) {
                        Text(
                            text = state.visibleBooks.size.toString(),
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                TextButton(
                    onClick = onAddBooks,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.lib_add_pdf_short),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            // Custom collections row
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.collections, key = { "col_${it.id}" }) { col ->
                    FilterChip(
                        selected = state.activeCollectionId == col.id,
                        onClick = {
                            if (state.activeCollectionId == col.id) onCollectionSelect(null)
                            else onCollectionSelect(col.id)
                        },
                        leadingIcon = { Icon(KotobyIcons.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(col.name) },
                    )
                }
                item(key = "add_col") {
                    FilterChip(
                        selected = false,
                        onClick = onNewCollection,
                        leadingIcon = { Icon(KotobyIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.lib_new_collection)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueReadingHeroCard(
    book: Book,
    onClick: () -> Unit,
) {
    val isFinished = book.status == BookStatus.FINISHED
    val badgeText = if (isFinished) {
        stringResource(R.string.lib_finished_badge)
    } else {
        stringResource(R.string.lib_currently_reading)
    }
    val ctaText = if (isFinished) {
        stringResource(R.string.lib_read_again)
    } else {
        stringResource(R.string.lib_continue_with_page, book.displayPageNumber)
    }
    val pct = (book.progress * 100).roundToInt()

    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLargeIncreased,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Top badge + page summary
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
                if (book.pageCount > 0) {
                    Text(
                        text = stringResource(R.string.lib_page_of, book.displayPageNumber, book.pageCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Cover + Title / Author / Hint
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BookCoverThumbnail(
                    coverPath = book.coverPath,
                    title = book.title,
                    placeholderLabel = stringResource(R.string.lib_book_cover_tag),
                    modifier = Modifier
                        .width(82.dp)
                        .aspectRatio(0.68f)
                        .clip(RoundedCornerShape(16.dp)),
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (book.author.isNotBlank()) {
                        Text(
                            text = book.author,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (book.pageCount > 0) {
                        Text(
                            text = stringResource(R.string.lib_page_of, book.displayPageNumber, book.pageCount) +
                                " · " + stringResource(R.string.lib_tap_to_read),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Progress label + wavy progress bar
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.lib_completion_rate),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.lib_progress_pct, pct),
                        style = MaterialTheme.typography.labelLargeEmphasized,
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

            // Full-width medium pill CTA button
            val ctaHeight = ButtonDefaults.MediumContainerHeight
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
private fun BookGridCard(
    book: Book,
    isActiveBook: Boolean,
    onClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onRename: () -> Unit,
    onManageCollections: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val pct = (book.progress * 100).roundToInt()

    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.largeIncreased,
        colors = CardDefaults.cardColors(
            containerColor = if (isActiveBook) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        border = BorderStroke(
            width = if (isActiveBook) 1.5.dp else 1.dp,
            color = if (isActiveBook) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            },
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(modifier = Modifier.fillMaxWidth()) {
                BookCoverThumbnail(
                    coverPath = book.coverPath,
                    title = book.title,
                    placeholderLabel = book.title,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.76f)
                        .clip(RoundedCornerShape(14.dp)),
                )
                // Favorite pill badge
                IconButton(
                    onClick = onFavoriteClick,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(32.dp)
                        .background(
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            RoundedCornerShape(50),
                        ),
                ) {
                    Icon(
                        imageVector = if (book.isFavorite) KotobyIcons.HeartFilled else KotobyIcons.Heart,
                        contentDescription = stringResource(R.string.lib_favorite),
                        tint = if (book.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp),
                    )
                }
                // Overflow menu pill badge
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                ) {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier
                            .size(32.dp)
                            .background(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                RoundedCornerShape(50),
                            ),
                    ) {
                        Icon(
                            KotobyIcons.MoreVert,
                            contentDescription = stringResource(R.string.lib_more_options),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    BookOverflowMenu(
                        expanded = menuOpen,
                        onDismiss = { menuOpen = false },
                        onRename = { menuOpen = false; onRename() },
                        onManageCollections = { menuOpen = false; onManageCollections() },
                        onRemove = { menuOpen = false; onRemove() },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = book.title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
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
            } else {
                Spacer(Modifier.height(16.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        text = stringResource(R.string.lib_pages_short, book.pageCount),
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.lib_progress_pct, pct),
                    style = MaterialTheme.typography.labelSmallEmphasized,
                    color = if (isActiveBook) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { book.progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(50)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
            )
        }
    }
}

@Composable
private fun BookListCard(
    book: Book,
    isActiveBook: Boolean,
    onClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onRename: () -> Unit,
    onManageCollections: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val pct = (book.progress * 100).roundToInt()

    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.largeIncreased,
        colors = CardDefaults.cardColors(
            containerColor = if (isActiveBook) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        border = BorderStroke(
            width = if (isActiveBook) 1.5.dp else 1.dp,
            color = if (isActiveBook) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            },
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BookCoverThumbnail(
                coverPath = book.coverPath,
                title = book.title,
                placeholderLabel = stringResource(R.string.lib_book_cover_tag),
                modifier = Modifier
                    .width(64.dp)
                    .aspectRatio(0.72f)
                    .clip(RoundedCornerShape(12.dp)),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(
                            text = stringResource(R.string.lib_pages_short, book.pageCount),
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.lib_progress_pct, pct),
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = if (isActiveBook) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
                LinearProgressIndicator(
                    progress = { book.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = onFavoriteClick, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = if (book.isFavorite) KotobyIcons.HeartFilled else KotobyIcons.Heart,
                        contentDescription = stringResource(R.string.lib_favorite),
                        tint = if (book.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                        Icon(KotobyIcons.MoreVert, contentDescription = stringResource(R.string.lib_more_options))
                    }
                    BookOverflowMenu(
                        expanded = menuOpen,
                        onDismiss = { menuOpen = false },
                        onRename = { menuOpen = false; onRename() },
                        onManageCollections = { menuOpen = false; onManageCollections() },
                        onRemove = { menuOpen = false; onRemove() },
                    )
                }
            }
        }
    }
}

@Composable
private fun BookOverflowMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onManageCollections: () -> Unit,
    onRemove: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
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

@Composable
private fun BookCoverThumbnail(
    coverPath: String?,
    title: String,
    modifier: Modifier = Modifier,
    placeholderLabel: String? = null,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = coverPath) {
        value = if (coverPath.isNullOrBlank()) null
        else withContext(Dispatchers.IO) {
            runCatching {
                val f = File(coverPath)
                if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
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
private fun CreateCollectionDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lib_new_collection)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.lib_collection_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onCreate(name) },
                enabled = name.isNotBlank(),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.lib_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.lib_cancel)) }
        },
    )
}

@Composable
private fun RenameBookDialog(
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
private fun ManageBookCollectionsDialog(
    book: Book,
    collections: List<BookCollection>,
    onToggle: (Long, Boolean) -> Unit,
    onCreateCollection: (String) -> Unit,
    onDeleteCollection: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lib_manage_collections)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text(stringResource(R.string.lib_collection_name)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            if (newName.isNotBlank()) {
                                onCreateCollection(newName)
                                newName = ""
                            }
                        },
                        enabled = newName.isNotBlank(),
                    ) {
                        Icon(KotobyIcons.Add, contentDescription = stringResource(R.string.lib_create))
                    }
                }
                if (collections.isEmpty()) {
                    Text(
                        text = stringResource(R.string.lib_no_collections),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    collections.forEach { col ->
                        val checked = col.id in book.collectionIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggle(col.id, !checked) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onToggle(col.id, it) })
                            Text(col.name, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onDeleteCollection(col.id) }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    KotobyIcons.Delete,
                                    contentDescription = stringResource(R.string.lib_delete_collection),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.lib_save)) }
        },
    )
}
