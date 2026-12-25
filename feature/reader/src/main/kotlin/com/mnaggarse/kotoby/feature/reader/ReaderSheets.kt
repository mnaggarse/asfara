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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mnaggarse.kotoby.core.designsystem.icons.KotobyIcons
import com.mnaggarse.kotoby.core.designsystem.theme.AnnotationColorSwatches
import com.mnaggarse.kotoby.core.model.AnnotationType
import com.mnaggarse.kotoby.core.model.Bookmark
import com.mnaggarse.kotoby.core.model.CropSettings
import com.mnaggarse.kotoby.core.model.PageColorMode
import com.mnaggarse.kotoby.core.model.PageScrollMode
import com.mnaggarse.kotoby.core.model.PdfAnnotation
import com.mnaggarse.kotoby.core.model.PdfOutlineItem
import com.mnaggarse.kotoby.core.model.ReaderThemeConfig
import com.mnaggarse.kotoby.core.model.ReadingDirection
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
fun DisplaySettingsMenu(
    expanded: Boolean,
    themeConfig: ReaderThemeConfig,
    cropSettings: CropSettings,
    onThemeChange: (ReaderThemeConfig) -> Unit,
    onCropChange: (CropSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val quickModes = remember {
        listOf(PageColorMode.DAY, PageColorMode.SEPIA, PageColorMode.NIGHT)
    }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 264.dp, max = 308.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.rdr_color_mode),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    quickModes.forEachIndexed { idx, mode ->
                        val lbl = when (mode) {
                            PageColorMode.DAY -> R.string.rdr_color_day
                            PageColorMode.SEPIA -> R.string.rdr_color_sepia
                            PageColorMode.NIGHT -> R.string.rdr_color_night
                            else -> R.string.rdr_color_day
                        }
                        ToggleButton(
                            checked = themeConfig.colorMode == mode,
                            onCheckedChange = { onThemeChange(themeConfig.copy(colorMode = mode)) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            shapes = when (idx) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                quickModes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color(mode.defaultBgRgb or 0xFF000000.toInt()))
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), CircleShape),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(lbl),
                                style = MaterialTheme.typography.labelMediumEmphasized,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable { onCropChange(CropSettings(autoCrop = !cropSettings.autoCrop)) }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.rdr_smart_auto_crop),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Switch(
                    checked = cropSettings.autoCrop,
                    onCheckedChange = { enabled -> onCropChange(CropSettings(autoCrop = enabled)) },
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
                                ) {
                                    Text(
                                        text = item.title,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = (item.level.coerceAtMost(4) * 16).dp),
                                    )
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
                        val topLevel = annotations.filter { !it.isReply }
                        if (topLevel.isEmpty()) {
                            item { EmptySheetText(stringResource(R.string.rdr_no_annotations)) }
                        } else {
                            items(topLevel, key = { "${it.pageIndex}_${it.objNum}" }) { annot ->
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
                                                Icon(KotobyIcons.StickyNote, contentDescription = stringResource(R.string.rdr_annot_note))
                                            }
                                            IconButton(onClick = { onDeleteAnnotation(annot) }) {
                                                Icon(KotobyIcons.Delete, contentDescription = stringResource(R.string.rdr_delete))
                                            }
                                        }
                                    },
                                ) {
                                    Text("${stringResource(annotTypeLabelRes(annot.type))} · ${annot.pageIndex + 1}")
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
