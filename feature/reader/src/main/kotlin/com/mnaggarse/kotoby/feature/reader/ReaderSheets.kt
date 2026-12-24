@file:OptIn(ExperimentalMaterial3Api::class)

package com.mnaggarse.kotoby.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mnaggarse.kotoby.core.designsystem.icons.KotobyIcons
import com.mnaggarse.kotoby.core.designsystem.theme.AnnotationColorSwatches
import com.mnaggarse.kotoby.core.designsystem.theme.ReflowBodyStyle
import com.mnaggarse.kotoby.core.model.AnnotationType
import com.mnaggarse.kotoby.core.model.Bookmark
import com.mnaggarse.kotoby.core.model.CropSettings
import com.mnaggarse.kotoby.core.model.PageColorMode
import com.mnaggarse.kotoby.core.model.PageScrollMode
import com.mnaggarse.kotoby.core.model.PdfAnnotation
import com.mnaggarse.kotoby.core.model.PdfOutlineItem
import com.mnaggarse.kotoby.core.model.ReaderThemeConfig
import com.mnaggarse.kotoby.core.model.ReadingDirection
import com.mnaggarse.kotoby.core.model.ReflowParagraph
import com.mnaggarse.kotoby.core.model.SearchHit

@Composable
fun PasswordPromptDialog(
    wrongPassword: Boolean,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var pwd by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.rdr_password_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (wrongPassword) {
                    Text(
                        text = stringResource(R.string.rdr_password_wrong),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedTextField(
                    value = pwd,
                    onValueChange = { pwd = it },
                    label = { Text(stringResource(R.string.rdr_password_hint)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.rdr_password_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(pwd) },
                enabled = pwd.isNotEmpty(),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.rdr_open))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.rdr_cancel)) }
        },
    )
}

@Composable
fun CropAndNavigationSheet(
    cropSettings: CropSettings,
    scrollMode: PageScrollMode,
    readingDirection: ReadingDirection,
    onCropChange: (CropSettings) -> Unit,
    onScrollModeChange: (PageScrollMode) -> Unit,
    onDirectionChange: (ReadingDirection) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.rdr_crop_sheet_title),
                style = MaterialTheme.typography.titleLargeEmphasized,
            )

            // Smart auto-crop only (manual crop removed)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.rdr_auto_crop), style = MaterialTheme.typography.bodyLarge)
                Switch(
                    checked = cropSettings.autoCrop,
                    onCheckedChange = { enabled ->
                        onCropChange(CropSettings(autoCrop = enabled))
                    },
                )
            }

            HorizontalDivider()

            // Navigation mode + reading direction
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.rdr_scroll_mode), style = MaterialTheme.typography.labelLargeEmphasized)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    ToggleButton(
                        checked = scrollMode == PageScrollMode.VERTICAL_CONTINUOUS,
                        onCheckedChange = { onScrollModeChange(PageScrollMode.VERTICAL_CONTINUOUS) },
                        shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.rdr_vertical), maxLines = 1, softWrap = false) }
                    ToggleButton(
                        checked = scrollMode == PageScrollMode.HORIZONTAL_PAGING,
                        onCheckedChange = { onScrollModeChange(PageScrollMode.HORIZONTAL_PAGING) },
                        shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.rdr_horizontal), maxLines = 1, softWrap = false) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    ToggleButton(
                        checked = readingDirection == ReadingDirection.RTL,
                        onCheckedChange = { onDirectionChange(ReadingDirection.RTL) },
                        shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.rdr_rtl), maxLines = 1, softWrap = false) }
                    ToggleButton(
                        checked = readingDirection == ReadingDirection.LTR,
                        onCheckedChange = { onDirectionChange(ReadingDirection.LTR) },
                        shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.rdr_ltr), maxLines = 1, softWrap = false) }
                }
            }
        }
    }
}

@Composable
fun ColorsAndBrightnessSheet(
    themeConfig: ReaderThemeConfig,
    brightnessOverride: Float,
    onThemeChange: (ReaderThemeConfig) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.rdr_colors_sheet_title),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            }

            // Page colors
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.rdr_color_mode), style = MaterialTheme.typography.labelLargeEmphasized)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PageColorMode.entries.forEach { mode ->
                            val lbl = when (mode) {
                                PageColorMode.DAY -> R.string.rdr_color_day
                                PageColorMode.SEPIA -> R.string.rdr_color_sepia
                                PageColorMode.NIGHT -> R.string.rdr_color_night
                                PageColorMode.OLED -> R.string.rdr_color_oled
                                PageColorMode.CUSTOM -> R.string.rdr_color_custom
                            }
                            ToggleButton(
                                checked = themeConfig.colorMode == mode,
                                onCheckedChange = { onThemeChange(themeConfig.copy(colorMode = mode)) },
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(Color(mode.defaultBgRgb or 0xFF000000.toInt()))
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(lbl))
                            }
                        }
                    }

                    if (themeConfig.colorMode == PageColorMode.CUSTOM) {
                        val fgPalette = listOf(0x1E1B18, 0xE6DED2, 0xFFF8E7, 0xD1E4FF, 0xC8E6C9)
                        val bgPalette = listOf(0xFFFFFF, 0xF5ECD7, 0x201D1A, 0x0F172A, 0x101A14)
                        Text(stringResource(R.string.rdr_custom_fg), style = MaterialTheme.typography.labelSmall)
                        ColorSwatchRow(
                            colorsRgb = fgPalette,
                            selectedRgb = themeConfig.customFontRgb,
                            onSelect = { rgb -> onThemeChange(themeConfig.copy(customFontRgb = rgb)) },
                        )
                        Text(stringResource(R.string.rdr_custom_bg), style = MaterialTheme.typography.labelSmall)
                        ColorSwatchRow(
                            colorsRgb = bgPalette,
                            selectedRgb = themeConfig.customBgRgb,
                            onSelect = { rgb -> onThemeChange(themeConfig.copy(customBgRgb = rgb)) },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(R.string.rdr_invert_images), style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = themeConfig.invertImages,
                            onCheckedChange = { onThemeChange(themeConfig.copy(invertImages = it)) },
                        )
                    }
                }
            }

            // Brightness override + Auto (system brightness) toggle
            item {
                HorizontalDivider()
                Spacer(Modifier.height(10.dp))
                val isAutoBrightness = brightnessOverride < 0f
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(KotobyIcons.Brightness, contentDescription = null)
                        Text(stringResource(R.string.rdr_brightness), style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                    ToggleButton(
                        checked = isAutoBrightness,
                        onCheckedChange = { checked ->
                            if (checked) onBrightnessChange(-1f)
                            else onBrightnessChange(0.5f)
                        },
                    ) {
                        Text(stringResource(R.string.rdr_brightness_auto))
                    }
                }
                Spacer(Modifier.height(8.dp))
                val initial = if (isAutoBrightness) 0.5f else brightnessOverride
                val state = remember(isAutoBrightness) { SliderState(value = initial, trackRange = 0.05f..1f) }
                Slider(
                    state = state,
                    onValueChange = { v ->
                        state.value = v
                        onBrightnessChange(v)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
fun ColorSwatchRow(
    colorsRgb: List<Int>,
    selectedRgb: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        colorsRgb.forEach { rgb ->
            val selected = (rgb and 0xFFFFFF) == (selectedRgb and 0xFFFFFF)
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(rgb or 0xFF000000.toInt()))
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                    )
                    .clickable { onSelect(rgb and 0xFFFFFF) },
            )
        }
    }
}

@Composable
fun NavigationPanelSheet(
    outline: List<PdfOutlineItem>,
    bookmarks: List<Bookmark>,
    annotations: List<PdfAnnotation>,
    onJumpToPage: (Int) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onEditAnnotation: (PdfAnnotation) -> Unit,
    onDeleteAnnotation: (PdfAnnotation) -> Unit,
    onDismiss: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.rdr_toc)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.rdr_bookmarks)) })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(stringResource(R.string.rdr_annotations)) })
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
                contentPadding = PaddingValues(12.dp),
            ) {
                when (tab) {
                    0 -> {
                        if (outline.isEmpty()) {
                            item { EmptySheetText(stringResource(R.string.rdr_no_toc)) }
                        } else {
                            items(outline) { item ->
                                ListItem(
                                    onClick = { onJumpToPage(item.pageIndex); onDismiss() },
                                    trailingContent = {
                                        Text(
                                            text = "${item.pageIndex + 1}",
                                            style = MaterialTheme.typography.labelMediumEmphasized,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    },
                                    modifier = Modifier.padding(start = (item.level.coerceAtMost(4) * 16).dp),
                                ) {
                                    Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    1 -> {
                        if (bookmarks.isEmpty()) {
                            item { EmptySheetText(stringResource(R.string.rdr_no_bookmarks)) }
                        } else {
                            items(bookmarks, key = { it.id }) { bm ->
                                ListItem(
                                    onClick = { onJumpToPage(bm.pageIndex); onDismiss() },
                                    leadingContent = { Icon(KotobyIcons.BookmarkFilled, contentDescription = null) },
                                    trailingContent = {
                                        IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                            Icon(KotobyIcons.Delete, contentDescription = stringResource(R.string.rdr_delete))
                                        }
                                    },
                                ) {
                                    Text(stringResource(R.string.rdr_page_label, bm.pageIndex + 1))
                                }
                            }
                        }
                    }
                    else -> {
                        if (annotations.isEmpty()) {
                            item { EmptySheetText(stringResource(R.string.rdr_no_annotations)) }
                        } else {
                            items(annotations, key = { "${it.pageIndex}_${it.objNum}" }) { annot ->
                                val typeLabel = when (annot.type) {
                                    AnnotationType.HIGHLIGHT -> R.string.rdr_annot_highlight
                                    AnnotationType.UNDERLINE -> R.string.rdr_annot_underline
                                    AnnotationType.STRIKEOUT -> R.string.rdr_annot_strikeout
                                    AnnotationType.STICKY_NOTE -> R.string.rdr_annot_note
                                    AnnotationType.INK -> R.string.rdr_annot_ink
                                    AnnotationType.INK_HIGHLIGHT -> R.string.rdr_tool_ink_highlight
                                    AnnotationType.FREE_TEXT -> R.string.rdr_annot_freetext
                                }
                                ListItem(
                                    onClick = { onJumpToPage(annot.pageIndex); onDismiss() },
                                    leadingContent = {
                                        Box(
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clip(CircleShape)
                                                .background(Color(annot.colorRgb or 0xFF000000.toInt())),
                                        )
                                    },
                                    supportingContent = {
                                        val desc = annot.contents.ifBlank { stringResource(R.string.rdr_page_label, annot.pageIndex + 1) }
                                        Text(desc, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    },
                                    trailingContent = {
                                        Row {
                                            IconButton(onClick = { onDismiss(); onEditAnnotation(annot) }) {
                                                Icon(KotobyIcons.FreeText, contentDescription = stringResource(R.string.rdr_edit_annot_title))
                                            }
                                            IconButton(onClick = { onDeleteAnnotation(annot) }) {
                                                Icon(KotobyIcons.Delete, contentDescription = stringResource(R.string.rdr_delete))
                                            }
                                        }
                                    },
                                ) {
                                    Text("${stringResource(typeLabel)} · ${annot.pageIndex + 1}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SearchSheet(
    query: String,
    isSearching: Boolean,
    results: List<SearchHit>,
    onQueryChange: (String) -> Unit,
    onJumpToPage: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text(stringResource(R.string.rdr_search_hint)) },
                leadingIcon = { Icon(KotobyIcons.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp),
            ) {
                if (!isSearching && query.length >= 2 && results.isEmpty()) {
                    item { EmptySheetText(stringResource(R.string.rdr_no_search_results)) }
                }
                items(results) { hit ->
                    ListItem(
                        onClick = { onJumpToPage(hit.pageIndex); onDismiss() },
                        supportingContent = { Text(hit.preview, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        trailingContent = {
                            Text(
                                text = "${hit.pageIndex + 1}",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelMediumEmphasized,
                            )
                        },
                    ) {
                        Text(stringResource(R.string.rdr_page_label, hit.pageIndex + 1))
                    }
                }
            }
        }
    }
}

@Composable
fun AnnotationEditorDialog(
    title: String,
    initialText: String,
    initialColorRgb: Int,
    showDelete: Boolean = false,
    onSave: (String, Int) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initialText) }
    var colorRgb by remember { mutableIntStateOf(initialColorRgb) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(stringResource(R.string.rdr_note_hint)) },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                ColorSwatchRow(
                    colorsRgb = AnnotationColorSwatches.map { (it and 0xFFFFFFL).toInt() },
                    selectedRgb = colorRgb,
                    onSelect = { colorRgb = it },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(text, colorRgb) },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.rdr_save))
            }
        },
        dismissButton = {
            Row {
                if (showDelete && onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.rdr_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.rdr_cancel)) }
            }
        },
    )
}

@Composable
fun ReflowReadingView(
    paragraphs: List<ReflowParagraph>,
    themeConfig: ReaderThemeConfig,
    fontSizeSp: Float,
    onFontSizeChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = Color(themeConfig.effectiveBgRgb or 0xFF000000.toInt())
    val fg = Color(themeConfig.effectiveFontRgb or 0xFF000000.toInt())

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
            .padding(horizontal = 22.dp, vertical = 72.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(stringResource(R.string.rdr_reflow_font_size), color = fg.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onFontSizeChange(fontSizeSp - 2f) }) { Text("A-", color = fg) }
                TextButton(onClick = { onFontSizeChange(fontSizeSp + 2f) }) { Text("A+", color = fg) }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (paragraphs.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.rdr_reflow_empty), color = fg.copy(alpha = 0.7f))
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 120.dp),
            ) {
                items(paragraphs) { p ->
                    val dir = if (p.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                    CompositionLocalProvider(LocalLayoutDirection provides dir) {
                        Text(
                            text = p.text,
                            color = fg,
                            style = ReflowBodyStyle.copy(
                                fontSize = if (p.isHeading) (fontSizeSp + 5f).sp else fontSizeSp.sp,
                                lineHeight = if (p.isHeading) ((fontSizeSp + 5f) * 1.45f).sp else (fontSizeSp * 1.75f).sp,
                                fontWeight = if (p.isHeading) FontWeight.Bold else FontWeight.Normal,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptySheetText(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
