@file:OptIn(ExperimentalMaterial3Api::class)

package com.mnaggarse.kotoby.feature.settings

import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mnaggarse.kotoby.core.designsystem.icons.KotobyIcons
import com.mnaggarse.kotoby.core.designsystem.theme.PlumLightColors
import com.mnaggarse.kotoby.core.designsystem.theme.SageLightColors
import com.mnaggarse.kotoby.core.designsystem.theme.SlateLightColors
import com.mnaggarse.kotoby.core.designsystem.theme.TealLightColors
import com.mnaggarse.kotoby.core.designsystem.theme.WarmLightColors
import com.mnaggarse.kotoby.core.model.AppLanguage
import com.mnaggarse.kotoby.core.model.PageColorMode
import com.mnaggarse.kotoby.core.model.PageScrollMode
import com.mnaggarse.kotoby.core.model.PalettePreset
import com.mnaggarse.kotoby.core.model.ReadingDirection
import com.mnaggarse.kotoby.core.model.ThemeMode

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var showLicenses by rememberSaveable { mutableStateOf(false) }
    var showLanguageSheet by rememberSaveable { mutableStateOf(false) }
    var showAuthorDialog by rememberSaveable { mutableStateOf(false) }
    val versionName = remember(context) {
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "1.0.0" }
    }
    val dynamicColorActive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && settings.dynamicColor

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshCacheSize()
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is SettingsEvent.CacheCleared -> {
                    val formatted = Formatter.formatShortFileSize(context, event.freedBytes)
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.set_cache_cleared, formatted),
                    )
                }
            }
        }
    }

    val segmentedColors = ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    )
    val toggleColors = ToggleButtonDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = MaterialTheme.colorScheme.primary,
        checkedContentColor = MaterialTheme.colorScheme.onPrimary,
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            MediumFlexibleTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.set_title),
                        style = MaterialTheme.typography.headlineMediumEmphasized,
                    )
                },
                subtitle = { Text(stringResource(R.string.set_subtitle)) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(KotobyIcons.Back, contentDescription = stringResource(R.string.set_back))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Appearance section
            item {
                SectionHeader(stringResource(R.string.set_section_appearance))
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    val appearanceCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 3 else 2
                    var idx = 0

                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index = idx++, count = appearanceCount),
                        colors = segmentedColors,
                        supportingContent = {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                ThemeMode.entries.forEachIndexed { i, mode ->
                                    val label = when (mode) {
                                        ThemeMode.SYSTEM -> R.string.set_theme_system
                                        ThemeMode.LIGHT -> R.string.set_theme_light
                                        ThemeMode.DARK -> R.string.set_theme_dark
                                        ThemeMode.OLED -> R.string.set_theme_oled
                                    }
                                    ToggleButton(
                                        checked = settings.themeMode == mode,
                                        onCheckedChange = { viewModel.setThemeMode(mode) },
                                        colors = toggleColors,
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                                        shapes = when (i) {
                                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                            ThemeMode.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .semantics { role = Role.RadioButton },
                                    ) {
                                        Text(
                                            text = stringResource(label),
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        },
                    ) {
                        Text(stringResource(R.string.set_theme_mode))
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SegmentedListItem(
                            onClick = { viewModel.setDynamicColor(!settings.dynamicColor) },
                            shapes = ListItemDefaults.segmentedShapes(index = idx++, count = appearanceCount),
                            colors = segmentedColors,
                            supportingContent = { Text(stringResource(R.string.set_dynamic_color_desc)) },
                            trailingContent = { Switch(checked = settings.dynamicColor, onCheckedChange = null) },
                            modifier = Modifier.semantics {
                                role = Role.Switch
                                toggleableState = ToggleableState(settings.dynamicColor)
                            },
                        ) {
                            Text(stringResource(R.string.set_dynamic_color))
                        }
                    }

                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index = idx, count = appearanceCount),
                        colors = segmentedColors,
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (dynamicColorActive) {
                                    Text(
                                        text = stringResource(R.string.set_palette_dynamic_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .alpha(if (dynamicColorActive) 0.42f else 1f)
                                        .horizontalScroll(rememberScrollState()),
                                ) {
                                    PaletteSwatchItem(
                                        label = stringResource(R.string.set_palette_warm),
                                        color = WarmLightColors.primary,
                                        selected = settings.palettePreset == PalettePreset.WARM_LITERARY,
                                        enabled = !dynamicColorActive,
                                        onClick = { viewModel.setPalettePreset(PalettePreset.WARM_LITERARY) },
                                    )
                                    PaletteSwatchItem(
                                        label = stringResource(R.string.set_palette_slate),
                                        color = SlateLightColors.primary,
                                        selected = settings.palettePreset == PalettePreset.SLATE_INDIGO,
                                        enabled = !dynamicColorActive,
                                        onClick = { viewModel.setPalettePreset(PalettePreset.SLATE_INDIGO) },
                                    )
                                    PaletteSwatchItem(
                                        label = stringResource(R.string.set_palette_sage),
                                        color = SageLightColors.primary,
                                        selected = settings.palettePreset == PalettePreset.FOREST_SAGE,
                                        enabled = !dynamicColorActive,
                                        onClick = { viewModel.setPalettePreset(PalettePreset.FOREST_SAGE) },
                                    )
                                    PaletteSwatchItem(
                                        label = stringResource(R.string.set_palette_plum),
                                        color = PlumLightColors.primary,
                                        selected = settings.palettePreset == PalettePreset.PLUM_BERRY,
                                        enabled = !dynamicColorActive,
                                        onClick = { viewModel.setPalettePreset(PalettePreset.PLUM_BERRY) },
                                    )
                                    PaletteSwatchItem(
                                        label = stringResource(R.string.set_palette_teal),
                                        color = TealLightColors.primary,
                                        selected = settings.palettePreset == PalettePreset.OCEAN_TEAL,
                                        enabled = !dynamicColorActive,
                                        onClick = { viewModel.setPalettePreset(PalettePreset.OCEAN_TEAL) },
                                    )
                                }
                            }
                        },
                    ) {
                        Text(stringResource(R.string.set_palette))
                    }
                }
            }

            // Language section (opens a native modal bottom sheet picker)
            item {
                SectionHeader(stringResource(R.string.set_section_language))
                val currentLangLabel = stringResource(
                    when (settings.language) {
                        AppLanguage.SYSTEM -> R.string.set_lang_system
                        AppLanguage.ARABIC -> R.string.set_lang_ar
                        AppLanguage.ENGLISH -> R.string.set_lang_en
                    },
                )
                SegmentedListItem(
                    onClick = { showLanguageSheet = true },
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                    colors = segmentedColors,
                    leadingContent = {
                        Icon(
                            imageVector = KotobyIcons.Globe,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    supportingContent = { Text(currentLangLabel) },
                    trailingContent = {
                        Icon(
                            imageVector = KotobyIcons.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                ) {
                    Text(stringResource(R.string.set_section_language))
                }
            }

            // Navigation & layout section
            item {
                SectionHeader(stringResource(R.string.set_section_reading))
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
                        colors = segmentedColors,
                        supportingContent = {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                ToggleButton(
                                    checked = settings.defaultScrollMode == PageScrollMode.VERTICAL_CONTINUOUS,
                                    onCheckedChange = { viewModel.setDefaultScrollMode(PageScrollMode.VERTICAL_CONTINUOUS) },
                                    colors = toggleColors,
                                    shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .semantics { role = Role.RadioButton },
                                ) {
                                    Text(
                                        text = stringResource(R.string.set_scroll_vertical),
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                                ToggleButton(
                                    checked = settings.defaultScrollMode == PageScrollMode.HORIZONTAL_PAGING,
                                    onCheckedChange = { viewModel.setDefaultScrollMode(PageScrollMode.HORIZONTAL_PAGING) },
                                    colors = toggleColors,
                                    shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .semantics { role = Role.RadioButton },
                                ) {
                                    Text(
                                        text = stringResource(R.string.set_scroll_horizontal),
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        },
                    ) { Text(stringResource(R.string.set_scroll_mode)) }

                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                        colors = segmentedColors,
                        supportingContent = {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                ToggleButton(
                                    checked = settings.defaultDirection == ReadingDirection.RTL,
                                    onCheckedChange = { viewModel.setDefaultDirection(ReadingDirection.RTL) },
                                    colors = toggleColors,
                                    shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .semantics { role = Role.RadioButton },
                                ) {
                                    Text(
                                        text = stringResource(R.string.set_dir_rtl),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                                ToggleButton(
                                    checked = settings.defaultDirection == ReadingDirection.LTR,
                                    onCheckedChange = { viewModel.setDefaultDirection(ReadingDirection.LTR) },
                                    colors = toggleColors,
                                    shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .semantics { role = Role.RadioButton },
                                ) {
                                    Text(
                                        text = stringResource(R.string.set_dir_ltr),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        },
                    ) { Text(stringResource(R.string.set_direction)) }
                }
            }

            // Page colors & cropping section
            item {
                SectionHeader(stringResource(R.string.set_section_pages))
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    val pageModes = PageColorMode.entries.filter { it != PageColorMode.CUSTOM }
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 3),
                        colors = segmentedColors,
                        supportingContent = {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                pageModes.forEachIndexed { i, mode ->
                                    val lbl = when (mode) {
                                        PageColorMode.DAY -> R.string.set_page_day
                                        PageColorMode.SEPIA -> R.string.set_page_sepia
                                        PageColorMode.NIGHT -> R.string.set_page_night
                                        PageColorMode.OLED -> R.string.set_page_oled
                                        PageColorMode.CUSTOM -> R.string.set_page_custom
                                    }
                                    ToggleButton(
                                        checked = settings.defaultColorMode == mode,
                                        onCheckedChange = { viewModel.setDefaultColorMode(mode) },
                                        colors = toggleColors,
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                                        shapes = when (i) {
                                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                            pageModes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .semantics { role = Role.RadioButton },
                                    ) {
                                        Text(
                                            text = stringResource(lbl),
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        },
                    ) { Text(stringResource(R.string.set_page_color)) }

                    SegmentedListItem(
                        onClick = { viewModel.setDefaultAutoCrop(!settings.defaultAutoCrop) },
                        shapes = ListItemDefaults.segmentedShapes(index = 1, count = 3),
                        colors = segmentedColors,
                        supportingContent = { Text(stringResource(R.string.set_auto_crop_desc)) },
                        trailingContent = { Switch(checked = settings.defaultAutoCrop, onCheckedChange = null) },
                        modifier = Modifier.semantics {
                            role = Role.Switch
                            toggleableState = ToggleableState(settings.defaultAutoCrop)
                        },
                    ) { Text(stringResource(R.string.set_auto_crop)) }

                    SegmentedListItem(
                        onClick = { viewModel.setDefaultInvertImages(!settings.defaultInvertImages) },
                        shapes = ListItemDefaults.segmentedShapes(index = 2, count = 3),
                        colors = segmentedColors,
                        trailingContent = { Switch(checked = settings.defaultInvertImages, onCheckedChange = null) },
                        modifier = Modifier.semantics {
                            role = Role.Switch
                            toggleableState = ToggleableState(settings.defaultInvertImages)
                        },
                    ) { Text(stringResource(R.string.set_invert_images)) }
                }
            }

            // Screen & controls section
            item {
                SectionHeader(stringResource(R.string.set_section_controls))
                SegmentedListItem(
                    onClick = { viewModel.setKeepScreenOn(!settings.keepScreenOn) },
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                    colors = segmentedColors,
                    trailingContent = { Switch(checked = settings.keepScreenOn, onCheckedChange = null) },
                    modifier = Modifier.semantics {
                        role = Role.Switch
                        toggleableState = ToggleableState(settings.keepScreenOn)
                    },
                ) { Text(stringResource(R.string.set_keep_screen_on)) }
            }

            // Storage & cache section
            item {
                SectionHeader(stringResource(R.string.set_section_storage))
                val formattedCache = if (state.cacheSizeBytes > 0L) {
                    Formatter.formatShortFileSize(context, state.cacheSizeBytes)
                } else {
                    stringResource(R.string.set_cache_empty)
                }
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                    colors = segmentedColors,
                    leadingContent = {
                        Icon(
                            imageVector = KotobyIcons.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    supportingContent = { Text(formattedCache) },
                    trailingContent = {
                        TextButton(
                            onClick = viewModel::clearTemporaryCache,
                            enabled = state.cacheSizeBytes > 0L && !state.isClearingCache,
                        ) {
                            Text(stringResource(R.string.set_clear_cache))
                        }
                    },
                ) { Text(stringResource(R.string.set_cache_title)) }
            }

            // Annotations section
            item {
                SectionHeader(stringResource(R.string.set_section_annotations))
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SegmentedListItem(
                        onClick = { viewModel.setStraightenHighlighter(!settings.straightenHighlighter) },
                        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
                        colors = segmentedColors,
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = {
                            Icon(
                                imageVector = KotobyIcons.HighlighterPen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        supportingContent = { Text(stringResource(R.string.set_straighten_highlighter_desc)) },
                        trailingContent = {
                            Switch(checked = settings.straightenHighlighter, onCheckedChange = null)
                        },
                        modifier = Modifier.semantics {
                            role = Role.Switch
                            toggleableState = ToggleableState(settings.straightenHighlighter)
                        },
                    ) { Text(stringResource(R.string.set_straighten_highlighter)) }

                    SegmentedListItem(
                        onClick = { showAuthorDialog = true },
                        shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                        colors = segmentedColors,
                        leadingContent = {
                            Icon(
                                imageVector = KotobyIcons.FreeText,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        supportingContent = { Text(settings.annotationAuthor) },
                        trailingContent = {
                            Icon(
                                imageVector = KotobyIcons.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    ) { Text(stringResource(R.string.set_annot_author)) }
                }
            }

            // About & Licenses
            item {
                SectionHeader(stringResource(R.string.set_section_about))
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
                        colors = segmentedColors,
                    ) {
                        Text(stringResource(R.string.set_version, versionName))
                    }
                    SegmentedListItem(
                        onClick = { showLicenses = true },
                        shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                        colors = segmentedColors,
                        verticalAlignment = Alignment.CenterVertically,
                        supportingContent = { Text(stringResource(R.string.set_licenses_desc)) },
                        trailingContent = { Icon(KotobyIcons.ChevronRight, contentDescription = null) },
                    ) {
                        Text(stringResource(R.string.set_licenses))
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showLanguageSheet) {
        LanguagePickerSheet(
            selected = settings.language,
            onSelect = { lang ->
                viewModel.setLanguage(lang)
                showLanguageSheet = false
            },
            onDismiss = { showLanguageSheet = false },
        )
    }

    if (showAuthorDialog) {
        var authorDraft by rememberSaveable(settings.annotationAuthor) {
            mutableStateOf(settings.annotationAuthor)
        }
        AlertDialog(
            onDismissRequest = { showAuthorDialog = false },
            title = { Text(stringResource(R.string.set_annot_author)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.set_annot_author_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = authorDraft,
                        onValueChange = { authorDraft = it.take(64) },
                        placeholder = { Text(stringResource(R.string.set_annot_author_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.setAnnotationAuthor(authorDraft)
                        showAuthorDialog = false
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.set_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAuthorDialog = false }) {
                    Text(stringResource(R.string.set_cancel))
                }
            },
        )
    }

    if (showLicenses) {
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            title = { Text(stringResource(R.string.set_licenses)) },
            text = { Text(stringResource(R.string.set_licenses_body)) },
            confirmButton = {
                TextButton(onClick = { showLicenses = false }) {
                    Text(stringResource(R.string.set_close))
                }
            },
        )
    }
}

@Composable
private fun LanguagePickerSheet(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 4.dp),
            ) {
                Icon(
                    imageVector = KotobyIcons.Globe,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.set_lang_picker_title),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                val languages = AppLanguage.entries
                languages.forEachIndexed { index, lang ->
                    val isSelected = selected == lang
                    val (labelRes, descRes) = when (lang) {
                        AppLanguage.SYSTEM -> R.string.set_lang_system to R.string.set_lang_system_desc
                        AppLanguage.ARABIC -> R.string.set_lang_ar to R.string.set_lang_ar_desc
                        AppLanguage.ENGLISH -> R.string.set_lang_en to R.string.set_lang_en_desc
                    }
                    SegmentedListItem(
                        onClick = { onSelect(lang) },
                        shapes = ListItemDefaults.segmentedShapes(index = index, count = languages.size),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                        ),
                        supportingContent = { Text(stringResource(descRes)) },
                        trailingContent = {
                            RadioButton(selected = isSelected, onClick = null)
                        },
                        modifier = Modifier.semantics { role = Role.RadioButton },
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = if (isSelected) {
                                MaterialTheme.typography.titleMediumEmphasized
                            } else {
                                MaterialTheme.typography.bodyLarge
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLargeEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
    )
}

@Composable
private fun PaletteSwatchItem(
    label: String,
    color: Color,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                contentDescription = label
                role = Role.RadioButton
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(color)
                .then(
                    if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                    else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    KotobyIcons.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
