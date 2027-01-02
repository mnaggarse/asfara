@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.mnaggarse.asfar.feature.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PlainTooltip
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
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.animateFloatingActionButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import com.mnaggarse.asfar.core.designsystem.components.AsfarEmptyState
import com.mnaggarse.asfar.core.designsystem.components.AsfarLoadingOverlay
import com.mnaggarse.asfar.core.designsystem.icons.AsfarIcons
import com.mnaggarse.asfar.core.model.Book
import com.mnaggarse.asfar.core.model.BookCollection
import com.mnaggarse.asfar.core.model.BookFilter
import com.mnaggarse.asfar.core.model.BookStatus
import com.mnaggarse.asfar.core.model.LibrarySourceMode
import com.mnaggarse.asfar.core.model.SortOption
import com.mnaggarse.asfar.core.model.ViewMode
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
    var showRemoveSelectedDialog by rememberSaveable { mutableStateOf(false) }
    var deleteCollectionTarget by remember { mutableStateOf<BookCollection?>(null) }
    var showManageBooksCollectionsSheet by rememberSaveable { mutableStateOf(false) }
    var lastSelectedCount by remember { mutableIntStateOf(0) }
    if (state.selectedBookIds.isNotEmpty()) {
        lastSelectedCount = state.selectedBookIds.size
    }

    BackHandler(enabled = state.isSelectionMode) {
        viewModel.clearSelection()
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importBooks(uris)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.verifyLibraryFiles()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        viewModel.pauseEnrichment()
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
                    Icon(AsfarIcons.Back, contentDescription = stringResource(R.string.lib_back))
                }
            },
            trailingIcon = {
                if (searchFieldState.text.isNotEmpty()) {
                    IconButton(onClick = {
                        searchFieldState.setTextAndPlaceCursorAtEnd("")
                        viewModel.setSearchQuery("")
                    }) {
                        Icon(AsfarIcons.Close, contentDescription = stringResource(R.string.lib_cancel))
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
            val motion = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = state.isSelectionMode,
                transitionSpec = {
                    fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.defaultEffectsSpec())
                },
                label = "libraryTopBar",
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
                                    Icon(AsfarIcons.Search, contentDescription = stringResource(R.string.lib_search))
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
                                        imageVector = AsfarIcons.Folder,
                                        contentDescription = stringResource(R.string.lib_manage_collections),
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                val isGrid = state.viewMode == ViewMode.GRID
                                Box {
                                    FilledTonalIconButton(
                                        onClick = { optionsMenuExpanded = true },
                                        shapes = IconButtonDefaults.shapes(),
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                        ),
                                    ) {
                                        Icon(
                                            imageVector = AsfarIcons.Tune,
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
                                            leadingIcon = { Icon(AsfarIcons.GridView, contentDescription = null) },
                                            trailingIcon = if (isGrid) {
                                                { Icon(AsfarIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                            } else null,
                                            onClick = {
                                                viewModel.setViewMode(ViewMode.GRID)
                                                optionsMenuExpanded = false
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.lib_view_list)) },
                                            leadingIcon = { Icon(AsfarIcons.ListView, contentDescription = null) },
                                            trailingIcon = if (!isGrid) {
                                                { Icon(AsfarIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                            } else null,
                                            onClick = {
                                                viewModel.setViewMode(ViewMode.LIST)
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
                                                leadingIcon = { Icon(AsfarIcons.Sort, contentDescription = null) },
                                                trailingIcon = if (state.sortOption == option) {
                                                    { Icon(AsfarIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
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
                                Icon(AsfarIcons.Settings, contentDescription = stringResource(R.string.lib_settings))
                            }
                            Spacer(Modifier.width(6.dp))
                        },
                        scrollBehavior = scrollBehavior,
                    )
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { pickerLauncher.launch(arrayOf("application/pdf")) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.animateFloatingActionButton(
                    visible = !state.isSelectionMode,
                    alignment = Alignment.BottomEnd,
                ),
            ) {
                Icon(AsfarIcons.Add, contentDescription = stringResource(R.string.lib_add_book))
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
            } else if (state.allBooks.isEmpty() && !state.isImporting && !state.isScanning) {
                when {
                    state.needsStoragePermission -> AsfarEmptyState(
                        icon = AsfarIcons.Folder,
                        title = stringResource(R.string.lib_empty_perm_title),
                        subtitle = stringResource(R.string.lib_empty_perm_subtitle),
                        actionLabel = stringResource(R.string.lib_open_settings),
                        onAction = onOpenSettings,
                    )
                    state.needsFolderAccess -> AsfarEmptyState(
                        icon = AsfarIcons.Folder,
                        title = stringResource(R.string.lib_empty_folder_access_title),
                        subtitle = stringResource(R.string.lib_empty_folder_access_subtitle),
                        actionLabel = stringResource(R.string.lib_open_settings),
                        onAction = onOpenSettings,
                    )
                    state.librarySourceMode == LibrarySourceMode.FOLDER -> AsfarEmptyState(
                        icon = AsfarIcons.Folder,
                        title = stringResource(R.string.lib_empty_folder_title),
                        subtitle = stringResource(
                            R.string.lib_empty_folder_subtitle,
                            state.folderDisplayName.orEmpty(),
                        ),
                        actionLabel = stringResource(R.string.lib_add_book),
                        onAction = { pickerLauncher.launch(arrayOf("application/pdf")) },
                    )
                    state.librarySourceMode == LibrarySourceMode.ALL_FILES -> AsfarEmptyState(
                        icon = AsfarIcons.Book,
                        title = stringResource(R.string.lib_empty_all_files_title),
                        subtitle = stringResource(R.string.lib_empty_all_files_subtitle),
                        actionLabel = stringResource(R.string.lib_add_book),
                        onAction = { pickerLauncher.launch(arrayOf("application/pdf")) },
                    )
                    else -> AsfarEmptyState(
                        icon = AsfarIcons.Book,
                        title = stringResource(R.string.lib_empty_title),
                        subtitle = stringResource(R.string.lib_empty_subtitle),
                        actionLabel = stringResource(R.string.lib_add_book),
                        onAction = { pickerLauncher.launch(arrayOf("application/pdf")) },
                    )
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    AnimatedVisibility(visible = state.isImporting || state.isScanning) {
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
                                    text = if (state.isImporting) {
                                        stringResource(R.string.lib_importing, state.importingCount)
                                    } else {
                                        stringResource(R.string.lib_scanning)
                                    },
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
                                        interactive = !state.isSelectionMode,
                                        onHeroClick = { state.heroBook?.let { onOpenBook(it.id) } },
                                        onOpenSettings = onOpenSettings,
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
                                        interactive = !state.isSelectionMode,
                                        onHeroClick = { state.heroBook?.let { onOpenBook(it.id) } },
                                        onOpenSettings = onOpenSettings,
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
                        }
                    }
                }
            }

            if (state.allBooks.isEmpty() && (state.isImporting || state.isScanning)) {
                AsfarLoadingOverlay(
                    message = if (state.isImporting) {
                        stringResource(R.string.lib_importing, state.importingCount)
                    } else {
                        stringResource(R.string.lib_scanning)
                    },
                )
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
                                    imageVector = AsfarIcons.Search,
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

    if (showManageBooksCollectionsSheet) {
        val liveBooks = state.selectedBooks
        if (liveBooks.isNotEmpty()) {
            ManageBooksCollectionsSheet(
                books = liveBooks,
                collections = state.collections,
                onToggle = { colId, included ->
                    viewModel.setBooksInCollection(liveBooks.map { it.id }, colId, included)
                },
                onCreateCollection = viewModel::createCollection,
                onDeleteCollection = { id ->
                    deleteCollectionTarget = state.collections.firstOrNull { it.id == id }
                },
                onDismiss = { showManageBooksCollectionsSheet = false },
            )
        } else {
            showManageBooksCollectionsSheet = false
        }
    }
}

@Composable
private fun LibraryHeaderSection(
    state: LibraryUiState,
    interactive: Boolean,
    onHeroClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollectionSelect: (Long) -> Unit,
    onDeleteCollection: (BookCollection) -> Unit,
    onFilterSelect: (BookFilter) -> Unit,
    onClearActiveChip: () -> Unit,
) {
    val headerAlpha by animateFloatAsState(
        targetValue = if (interactive) 1f else 0.42f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "headerAlpha",
    )
    val statusFilters = remember {
        listOf(BookFilter.ALL, BookFilter.READING, BookFilter.FINISHED, BookFilter.UNREAD)
    }
    val activeCollectionName = state.activeCollectionId?.let { id ->
        state.collections.firstOrNull { it.id == id }?.name
    }
    val activeBannerLabel = when {
        state.searchQuery.isNotBlank() -> state.searchQuery
        activeCollectionName != null -> activeCollectionName
        else -> null
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = headerAlpha }
                .then(if (!interactive) Modifier.clearAndSetSemantics {} else Modifier),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            if (state.needsStoragePermission || state.needsFolderAccess) {
                val warningText = if (state.needsStoragePermission) {
                    stringResource(R.string.lib_banner_all_files_perm)
                } else {
                    stringResource(R.string.lib_banner_folder_access)
                }
                Surface(
                    onClick = onOpenSettings,
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = AsfarIcons.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = warningText,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = AsfarIcons.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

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

            // Categories header + connected expressive ButtonGroup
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
                                imageVector = if (state.searchQuery.isNotBlank()) AsfarIcons.Search else AsfarIcons.Folder,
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
                                imageVector = AsfarIcons.Close,
                                contentDescription = stringResource(R.string.lib_clear_filter),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
        if (!interactive) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    },
            )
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
                    imageVector = AsfarIcons.Book,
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
internal fun SelectionTopAppBar(
    selectedCount: Int,
    allSelected: Boolean,
    onClearSelection: () -> Unit,
    onToggleSelectAll: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val selectAllBg by animateColorAsState(
        targetValue = if (allSelected) colorScheme.primary else colorScheme.surfaceContainerHighest,
        animationSpec = motion.defaultEffectsSpec(),
        label = "selectAllBg",
    )
    val selectAllFg by animateColorAsState(
        targetValue = if (allSelected) colorScheme.onPrimary else colorScheme.onSurface,
        animationSpec = motion.defaultEffectsSpec(),
        label = "selectAllFg",
    )
    val selectAllLabel = stringResource(if (allSelected) R.string.lib_deselect_all else R.string.lib_select_all)
    val selectAllState = stringResource(if (allSelected) R.string.lib_selected_all_state else R.string.lib_selected_partial_state)

    TopAppBar(
        title = {
            Text(
                text = pluralStringResource(R.plurals.lib_selection_count, selectedCount, selectedCount),
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            IconButton(
                onClick = onClearSelection,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    imageVector = AsfarIcons.Close,
                    contentDescription = stringResource(R.string.lib_exit_selection),
                )
            }
        },
        actions = {
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                tooltip = { PlainTooltip { Text(selectAllLabel) } },
                state = rememberTooltipState(),
            ) {
                FilledTonalIconButton(
                    onClick = onToggleSelectAll,
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = selectAllBg,
                        contentColor = selectAllFg,
                    ),
                    modifier = Modifier.semantics {
                        stateDescription = selectAllState
                    },
                ) {
                    Icon(
                        imageVector = AsfarIcons.SelectAll,
                        contentDescription = selectAllLabel,
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = colorScheme.surfaceContainer,
            scrolledContainerColor = colorScheme.surfaceContainerHigh,
            navigationIconContentColor = colorScheme.onSurface,
            titleContentColor = colorScheme.onSurface,
            actionIconContentColor = colorScheme.onSurface,
        ),
        scrollBehavior = scrollBehavior,
    )
}

@Composable
internal fun SelectionFloatingToolbar(
    visible: Boolean,
    selectedCount: Int,
    onManageCollections: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val colorScheme = MaterialTheme.colorScheme
    val canRename = selectedCount == 1
    val collectionsLabel = stringResource(R.string.lib_manage_collections)
    val renameLabel = stringResource(R.string.lib_rename)
    val removeLabel = stringResource(R.string.lib_remove_from_library)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.defaultEffectsSpec()) +
            slideInVertically(motion.defaultSpatialSpec()) { it / 2 } +
            scaleIn(motion.defaultSpatialSpec(), initialScale = 0.92f),
        exit = fadeOut(motion.fastEffectsSpec()) +
            slideOutVertically(motion.fastSpatialSpec()) { it / 2 } +
            scaleOut(motion.fastSpatialSpec(), targetScale = 0.92f),
        modifier = modifier,
    ) {
        HorizontalFloatingToolbar(
            expanded = true,
            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                toolbarContainerColor = colorScheme.surfaceContainerHigh,
                toolbarContentColor = colorScheme.onSurface,
            ),
        ) {
            AnimatedVisibility(
                visible = canRename,
                enter = expandHorizontally(motion.fastSpatialSpec()) +
                    fadeIn(motion.fastEffectsSpec()) +
                    scaleIn(motion.fastSpatialSpec(), initialScale = 0.8f),
                exit = shrinkHorizontally(motion.fastSpatialSpec()) +
                    fadeOut(motion.fastEffectsSpec()) +
                    scaleOut(motion.fastSpatialSpec(), targetScale = 0.8f),
            ) {
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = { PlainTooltip { Text(renameLabel) } },
                    state = rememberTooltipState(),
                ) {
                    IconButton(
                        onClick = onRename,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = AsfarIcons.FreeText,
                            contentDescription = renameLabel,
                        )
                    }
                }
            }
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(collectionsLabel) } },
                state = rememberTooltipState(),
            ) {
                IconButton(
                    onClick = onManageCollections,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = AsfarIcons.Folder,
                        contentDescription = collectionsLabel,
                    )
                }
            }
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(removeLabel) } },
                state = rememberTooltipState(),
            ) {
                IconButton(
                    onClick = onRemove,
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = colorScheme.error,
                    ),
                ) {
                    Icon(
                        imageVector = AsfarIcons.Delete,
                        contentDescription = removeLabel,
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectionCheckBadge(
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val colorScheme = MaterialTheme.colorScheme
    val scale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.88f,
        animationSpec = motion.fastSpatialSpec(),
        label = "badgeScale",
    )
    val badgeShape = MaterialShapes.Cookie9Sided.toShape()

    Box(
        modifier = modifier
            .size(28.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Surface(
                shape = badgeShape,
                color = colorScheme.primary,
                contentColor = colorScheme.onPrimary,
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AsfarIcons.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        } else {
            Surface(
                shape = CircleShape,
                color = colorScheme.surface.copy(alpha = 0.82f),
                border = BorderStroke(2.dp, colorScheme.outline),
                modifier = Modifier.size(24.dp),
            ) {}
        }
    }
}

@Composable
internal fun BookGridCard(
    book: Book,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val motion = MaterialTheme.motionScheme
    val colorScheme = MaterialTheme.colorScheme
    val pct = (book.progress * 100).roundToInt()

    val scale by animateFloatAsState(
        targetValue = if (selected) 0.95f else 1f,
        animationSpec = motion.fastSpatialSpec(),
        label = "gridBookScale",
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (selected) 26.dp else 18.dp,
        animationSpec = motion.fastSpatialSpec(),
        label = "gridBookCorner",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 2.5.dp else 1.dp,
        animationSpec = motion.fastSpatialSpec(),
        label = "gridBookBorderWidth",
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerLow,
        animationSpec = motion.defaultEffectsSpec(),
        label = "gridBookBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.45f),
        animationSpec = motion.defaultEffectsSpec(),
        label = "gridBookBorder",
    )
    val titleColor by animateColorAsState(
        targetValue = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
        animationSpec = motion.defaultEffectsSpec(),
        label = "gridBookTitle",
    )
    val subtitleColor by animateColorAsState(
        targetValue = if (selected) colorScheme.onPrimaryContainer.copy(alpha = 0.78f) else colorScheme.onSurfaceVariant,
        animationSpec = motion.defaultEffectsSpec(),
        label = "gridBookSubtitle",
    )

    val cardShape = RoundedCornerShape(cornerRadius)
    val coverCorner = (cornerRadius - 7.dp).coerceAtLeast(8.dp)
    val selectLabel = stringResource(R.string.lib_select)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Surface(
            shape = cardShape,
            color = containerColor,
            border = BorderStroke(width = borderWidth, color = borderColor),
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClickLabel = if (!selectionMode) selectLabel else null,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick()
                    },
                )
                .then(
                    if (selectionMode) {
                        Modifier.semantics {
                            role = Role.Checkbox
                            toggleableState = ToggleableState(selected)
                        }
                    } else {
                        Modifier
                    },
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
                            .clip(RoundedCornerShape(coverCorner)),
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = selectionMode,
                        enter = fadeIn(motion.fastEffectsSpec()) + scaleIn(motion.fastSpatialSpec(), initialScale = 0.6f),
                        exit = fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastSpatialSpec(), targetScale = 0.6f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp),
                    ) {
                        SelectionCheckBadge(selected = selected)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = titleColor,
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
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.lib_progress_pct, pct),
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = titleColor,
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
                    color = colorScheme.primary,
                    trackColor = titleColor.copy(alpha = 0.14f),
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }
        }
    }
}

@Composable
internal fun BookListCard(
    book: Book,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val motion = MaterialTheme.motionScheme
    val colorScheme = MaterialTheme.colorScheme
    val pct = (book.progress * 100).roundToInt()

    val scale by animateFloatAsState(
        targetValue = if (selected) 0.97f else 1f,
        animationSpec = motion.fastSpatialSpec(),
        label = "listBookScale",
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (selected) 28.dp else 22.dp,
        animationSpec = motion.fastSpatialSpec(),
        label = "listBookCorner",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 2.5.dp else 1.dp,
        animationSpec = motion.fastSpatialSpec(),
        label = "listBookBorderWidth",
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerLow,
        animationSpec = motion.defaultEffectsSpec(),
        label = "listBookBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.45f),
        animationSpec = motion.defaultEffectsSpec(),
        label = "listBookBorder",
    )
    val titleColor by animateColorAsState(
        targetValue = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
        animationSpec = motion.defaultEffectsSpec(),
        label = "listBookTitle",
    )
    val subtitleColor by animateColorAsState(
        targetValue = if (selected) colorScheme.onPrimaryContainer.copy(alpha = 0.78f) else colorScheme.onSurfaceVariant,
        animationSpec = motion.defaultEffectsSpec(),
        label = "listBookSubtitle",
    )

    val cardShape = RoundedCornerShape(cornerRadius)
    val coverCorner = (cornerRadius - 12.dp).coerceAtLeast(8.dp)
    val selectLabel = stringResource(R.string.lib_select)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Surface(
            shape = cardShape,
            color = containerColor,
            border = BorderStroke(width = borderWidth, color = borderColor),
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClickLabel = if (!selectionMode) selectLabel else null,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick()
                    },
                )
                .then(
                    if (selectionMode) {
                        Modifier.semantics {
                            role = Role.Checkbox
                            toggleableState = ToggleableState(selected)
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BookCoverThumbnail(
                    coverPath = book.coverPath,
                    title = book.title,
                    placeholderLabel = stringResource(R.string.lib_book_cover_tag),
                    modifier = Modifier
                        .width(58.dp)
                        .height(81.dp)
                        .clip(RoundedCornerShape(coverCorner)),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = titleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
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
                                color = subtitleColor,
                                maxLines = 1,
                            )
                            Text(
                                text = stringResource(R.string.lib_progress_pct, pct),
                                style = MaterialTheme.typography.labelSmallEmphasized,
                                color = titleColor,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { book.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50)),
                            color = colorScheme.primary,
                            trackColor = titleColor.copy(alpha = 0.14f),
                            strokeCap = StrokeCap.Round,
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                        )
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = selectionMode,
                    enter = fadeIn(motion.fastEffectsSpec()) + scaleIn(motion.fastSpatialSpec(), initialScale = 0.6f),
                    exit = fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastSpatialSpec(), targetScale = 0.6f),
                ) {
                    SelectionCheckBadge(selected = selected)
                }
            }
        }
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
internal fun RemoveBooksConfirmDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(pluralStringResource(R.plurals.lib_remove_selected_confirm_title, count, count))
        },
        text = {
            Text(pluralStringResource(R.plurals.lib_remove_selected_confirm_body, count, count))
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(stringResource(R.string.lib_remove))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.lib_cancel))
            }
        },
    )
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
                imageVector = AsfarIcons.Book,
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
                    imageVector = AsfarIcons.Folder,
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
            Icon(AsfarIcons.Add, contentDescription = stringResource(R.string.lib_create))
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
                        imageVector = AsfarIcons.Folder,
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
                            imageVector = AsfarIcons.Book,
                            contentDescription = null,
                            tint = if (allSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    supportingContent = { Text(stringResource(R.string.lib_collection_book_count, allBooksCount)) },
                    trailingContent = if (allSelected) {
                        { Icon(AsfarIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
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
                                imageVector = AsfarIcons.Folder,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        supportingContent = { Text(stringResource(R.string.lib_collection_book_count, col.bookCount)) },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isSelected) {
                                    Icon(
                                        AsfarIcons.Check,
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
                                        AsfarIcons.Delete,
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
internal fun ManageBooksCollectionsSheet(
    books: List<Book>,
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
    val subtitle = if (books.size == 1) {
        books.first().title
    } else {
        pluralStringResource(R.plurals.lib_selection_count, books.size, books.size)
    }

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
                subtitle = subtitle,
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
                        val matchingCount = books.count { col.id in it.collectionIds }
                        val checkState = when (matchingCount) {
                            0 -> ToggleableState.Off
                            books.size -> ToggleableState.On
                            else -> ToggleableState.Indeterminate
                        }
                        val nextIncluded = checkState != ToggleableState.On
                        val rowContainer = when (checkState) {
                            ToggleableState.On -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            ToggleableState.Indeterminate -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                            ToggleableState.Off -> MaterialTheme.colorScheme.surfaceContainer
                        }
                        SegmentedListItem(
                            onClick = { onToggle(col.id, nextIncluded) },
                            shapes = ListItemDefaults.segmentedShapes(index = index, count = collections.size),
                            colors = ListItemDefaults.segmentedColors(
                                containerColor = rowContainer,
                            ),
                            leadingContent = {
                                TriStateCheckbox(state = checkState, onClick = null)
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
                                        AsfarIcons.Delete,
                                        contentDescription = stringResource(R.string.lib_delete_collection),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            modifier = Modifier.semantics {
                                role = Role.Checkbox
                                toggleableState = checkState
                            },
                        ) {
                            Text(
                                text = col.name,
                                style = if (checkState != ToggleableState.Off) {
                                    MaterialTheme.typography.titleSmallEmphasized
                                } else {
                                    MaterialTheme.typography.bodyLarge
                                },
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
