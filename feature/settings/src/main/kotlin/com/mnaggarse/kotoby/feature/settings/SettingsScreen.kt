@file:OptIn(ExperimentalMaterial3Api::class)

package com.mnaggarse.kotoby.feature.settings

import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mnaggarse.kotoby.core.designsystem.icons.KotobyIcons
import com.mnaggarse.kotoby.core.designsystem.theme.SageLightColors
import com.mnaggarse.kotoby.core.designsystem.theme.SlateLightColors
import com.mnaggarse.kotoby.core.designsystem.theme.WarmLightColors
import com.mnaggarse.kotoby.core.model.AppLanguage
import com.mnaggarse.kotoby.core.model.PageColorMode
import com.mnaggarse.kotoby.core.model.PageScrollMode
import com.mnaggarse.kotoby.core.model.PalettePreset
import com.mnaggarse.kotoby.core.model.ReadingDirection
import com.mnaggarse.kotoby.core.model.ThemeMode
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var showLicenses by rememberSaveable { mutableStateOf(false) }
    var languageMenuExpanded by remember { mutableStateOf(false) }

    val segmentedColors = ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    )
    val toggleColors = ToggleButtonDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = MaterialTheme.colorScheme.primary,
        checkedContentColor = MaterialTheme.colorScheme.onPrimary,
    )

    LaunchedEffect(Unit) { viewModel.refreshCacheSize() }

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
                                            maxLines = 1,
                                            softWrap = false,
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
                            checked = settings.dynamicColor,
                            onCheckedChange = viewModel::setDynamicColor,
                            shapes = ListItemDefaults.segmentedShapes(index = idx++, count = appearanceCount),
                            colors = segmentedColors,
                            supportingContent = { Text(stringResource(R.string.set_dynamic_color_desc)) },
                            trailingContent = { Switch(checked = settings.dynamicColor, onCheckedChange = null) },
                        ) {
                            Text(stringResource(R.string.set_dynamic_color))
                        }
                    }

                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index = idx, count = appearanceCount),
                        colors = segmentedColors,
                        supportingContent = {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                PaletteSwatchItem(
                                    label = stringResource(R.string.set_palette_warm),
                                    color = WarmLightColors.primary,
                                    selected = settings.palettePreset == PalettePreset.WARM_LITERARY,
                                    onClick = { viewModel.setPalettePreset(PalettePreset.WARM_LITERARY) },
                                )
                                PaletteSwatchItem(
                                    label = stringResource(R.string.set_palette_slate),
                                    color = SlateLightColors.primary,
                                    selected = settings.palettePreset == PalettePreset.SLATE_INDIGO,
                                    onClick = { viewModel.setPalettePreset(PalettePreset.SLATE_INDIGO) },
                                )
                                PaletteSwatchItem(
                                    label = stringResource(R.string.set_palette_sage),
                                    color = SageLightColors.primary,
                                    selected = settings.palettePreset == PalettePreset.FOREST_SAGE,
                                    onClick = { viewModel.setPalettePreset(PalettePreset.FOREST_SAGE) },
                                )
                            }
                        },
                    ) {
                        Text(stringResource(R.string.set_palette))
                    }
                }
            }

            // Language section (single select dropdown inside a segmented card)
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
                    onClick = { languageMenuExpanded = true },
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                    colors = segmentedColors,
                    trailingContent = {
                        Box {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                shape = MaterialTheme.shapes.medium,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = currentLangLabel,
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Icon(
                                        imageVector = KotobyIcons.ChevronDown,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = languageMenuExpanded,
                                onDismissRequest = { languageMenuExpanded = false },
                            ) {
                                AppLanguage.entries.forEach { lang ->
                                    val label = when (lang) {
                                        AppLanguage.SYSTEM -> R.string.set_lang_system
                                        AppLanguage.ARABIC -> R.string.set_lang_ar
                                        AppLanguage.ENGLISH -> R.string.set_lang_en
                                    }
                                    DropdownMenuItem(
                                        text = { Text(stringResource(label)) },
                                        trailingIcon = if (settings.language == lang) {
                                            { Icon(KotobyIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                        } else null,
                                        onClick = {
                                            viewModel.setLanguage(lang)
                                            languageMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }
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
                                        maxLines = 1,
                                        softWrap = false,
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
                                        maxLines = 1,
                                        softWrap = false,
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
                        checked = settings.defaultAutoCrop,
                        onCheckedChange = viewModel::setDefaultAutoCrop,
                        shapes = ListItemDefaults.segmentedShapes(index = 1, count = 3),
                        colors = segmentedColors,
                        supportingContent = { Text(stringResource(R.string.set_auto_crop_desc)) },
                        trailingContent = { Switch(checked = settings.defaultAutoCrop, onCheckedChange = null) },
                    ) { Text(stringResource(R.string.set_auto_crop)) }

                    SegmentedListItem(
                        checked = settings.defaultInvertImages,
                        onCheckedChange = viewModel::setDefaultInvertImages,
                        shapes = ListItemDefaults.segmentedShapes(index = 2, count = 3),
                        colors = segmentedColors,
                        trailingContent = { Switch(checked = settings.defaultInvertImages, onCheckedChange = null) },
                    ) { Text(stringResource(R.string.set_invert_images)) }
                }
            }

            // Screen & controls section
            item {
                SectionHeader(stringResource(R.string.set_section_controls))
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SegmentedListItem(
                        checked = settings.keepScreenOn,
                        onCheckedChange = viewModel::setKeepScreenOn,
                        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
                        colors = segmentedColors,
                        trailingContent = { Switch(checked = settings.keepScreenOn, onCheckedChange = null) },
                    ) { Text(stringResource(R.string.set_keep_screen_on)) }

                    SegmentedListItem(
                        checked = settings.volumeKeysPaging,
                        onCheckedChange = viewModel::setVolumeKeysPaging,
                        shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                        colors = segmentedColors,
                        trailingContent = { Switch(checked = settings.volumeKeysPaging, onCheckedChange = null) },
                    ) { Text(stringResource(R.string.set_volume_keys)) }
                }
            }

            // Storage & Cache
            item {
                SectionHeader(stringResource(R.string.set_section_storage))
                val formatted = Formatter.formatShortFileSize(context, state.cacheSizeBytes)
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                    colors = segmentedColors,
                    supportingContent = { Text(stringResource(R.string.set_cache_size, formatted)) },
                    trailingContent = {
                        FilledTonalButton(
                            onClick = {
                                scope.launch {
                                    val freed = viewModel.clearCache()
                                    val freedStr = Formatter.formatShortFileSize(context, freed)
                                    snackbarHostState.showSnackbar(
                                        context.getString(R.string.set_cache_cleared, freedStr),
                                    )
                                }
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(stringResource(R.string.set_clear_cache))
                        }
                    },
                ) {
                    Text(stringResource(R.string.set_cache_title))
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
                        Text(stringResource(R.string.set_version))
                    }
                    SegmentedListItem(
                        onClick = { showLicenses = true },
                        shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                        colors = segmentedColors,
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
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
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
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
