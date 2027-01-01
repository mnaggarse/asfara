@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.mnaggarse.asfara.feature.reader

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.mnaggarse.asfara.core.designsystem.icons.AsfaraIcons
import com.mnaggarse.asfara.core.designsystem.theme.AnnotationColorSwatches
import com.mnaggarse.asfara.core.model.AnnotTool
import com.mnaggarse.asfara.core.model.AnnotationType
import com.mnaggarse.asfara.core.model.EraserMode
import com.mnaggarse.asfara.core.model.NormalizedRect
import com.mnaggarse.asfara.core.model.PdfAnnotation
import com.mnaggarse.asfara.core.model.TextAlignment
import com.mnaggarse.asfara.core.model.ToolStyle
import kotlin.math.roundToInt

private val PaletteRgbInts: List<Int> = AnnotationColorSwatches.map { (it and 0xFFFFFFL).toInt() }
private val MenuPaletteRgbInts: List<Int> = PaletteRgbInts + listOf(0xFFFFFF, 0x000000)
private val ExtendedFillRgbInts: List<Int> = listOf(0xFFFFFF, 0xFEF9C3, 0xDCFCE7, 0xDBEAFE, 0xFCE7F3, 0xFEE2E2, 0x1E293B)

fun annotToolLabelRes(tool: AnnotTool): Int = when (tool) {
    AnnotTool.NONE -> R.string.rdr_annotate_mode
    AnnotTool.SELECT_TEXT -> R.string.rdr_tool_select
    AnnotTool.HIGHLIGHT -> R.string.rdr_tool_highlight
    AnnotTool.UNDERLINE -> R.string.rdr_tool_underline
    AnnotTool.STRIKEOUT -> R.string.rdr_tool_strikeout
    AnnotTool.SQUIGGLY -> R.string.rdr_tool_squiggly
    AnnotTool.INK -> R.string.rdr_tool_ink
    AnnotTool.INK_HIGHLIGHT -> R.string.rdr_tool_ink_highlight
    AnnotTool.SQUARE -> R.string.rdr_tool_square
    AnnotTool.CIRCLE -> R.string.rdr_tool_circle
    AnnotTool.LINE -> R.string.rdr_tool_line
    AnnotTool.ARROW -> R.string.rdr_tool_arrow
    AnnotTool.STICKY_NOTE -> R.string.rdr_tool_note
    AnnotTool.FREE_TEXT -> R.string.rdr_tool_freetext
    AnnotTool.ERASER -> R.string.rdr_tool_eraser
}

fun annotTypeLabelRes(type: AnnotationType): Int = when (type) {
    AnnotationType.HIGHLIGHT -> R.string.rdr_annot_highlight
    AnnotationType.UNDERLINE -> R.string.rdr_annot_underline
    AnnotationType.STRIKEOUT -> R.string.rdr_annot_strikeout
    AnnotationType.SQUIGGLY -> R.string.rdr_annot_squiggly
    AnnotationType.INK -> R.string.rdr_annot_ink
    AnnotationType.INK_HIGHLIGHT -> R.string.rdr_tool_ink_highlight
    AnnotationType.SQUARE -> R.string.rdr_annot_square
    AnnotationType.CIRCLE -> R.string.rdr_annot_circle
    AnnotationType.LINE -> R.string.rdr_annot_line
    AnnotationType.ARROW -> R.string.rdr_annot_arrow
    AnnotationType.STICKY_NOTE -> R.string.rdr_annot_note
    AnnotationType.FREE_TEXT -> R.string.rdr_annot_freetext
}

@Composable
fun AnnotateTopBar(
    activeTool: AnnotTool,
    saveStatus: SaveStatus,
    onDone: () -> Unit,
    onSaveNow: () -> Unit,
    onSaveCopy: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDone, shapes = IconButtonDefaults.shapes()) {
                    Icon(AsfaraIcons.Close, contentDescription = stringResource(R.string.rdr_cancel))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(annotToolLabelRes(activeTool)),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    when (saveStatus) {
                        SaveStatus.ReadOnlyNeedsCopy -> Text(
                            text = stringResource(R.string.rdr_save_copy),
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable(onClick = onSaveCopy),
                        )
                        is SaveStatus.Error -> Text(
                            text = saveStatus.message,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        else -> Unit
                    }
                }
                IconButton(onClick = onSaveNow, shapes = IconButtonDefaults.shapes()) {
                    Icon(AsfaraIcons.Check, contentDescription = stringResource(R.string.rdr_save), tint = MaterialTheme.colorScheme.primary)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
    }
}

@Composable
fun AnnotateBottomDock(
    activeTool: AnnotTool,
    activeStyle: ToolStyle,
    canUndo: Boolean,
    canRedo: Boolean,
    eraserMode: EraserMode,
    eraserRadiusPt: Float,
    onSelectTool: (AnnotTool) -> Unit,
    onUpdateStyle: ((ToolStyle) -> ToolStyle) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSetEraserMode: (EraserMode) -> Unit,
    onSetEraserRadius: (Float) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            // Direct inline contextual settings: eraser controls OR active tool style controls (no presets)
            if (activeTool == AnnotTool.ERASER) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                        ToggleButton(
                            checked = eraserMode == EraserMode.PARTIAL,
                            onCheckedChange = { onSetEraserMode(EraserMode.PARTIAL) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                            modifier = Modifier.semantics { role = Role.RadioButton },
                        ) {
                            Text(stringResource(R.string.rdr_eraser_partial), style = MaterialTheme.typography.labelMediumEmphasized)
                        }
                        ToggleButton(
                            checked = eraserMode == EraserMode.WHOLE,
                            onCheckedChange = { onSetEraserMode(EraserMode.WHOLE) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                            modifier = Modifier.semantics { role = Role.RadioButton },
                        ) {
                            Text(stringResource(R.string.rdr_eraser_whole), style = MaterialTheme.typography.labelMediumEmphasized)
                        }
                    }
                    val sliderState = remember { SliderState(value = eraserRadiusPt, trackRange = 6f..40f) }
                    LaunchedEffect(eraserRadiusPt) { sliderState.value = eraserRadiusPt }
                    Slider(
                        state = sliderState,
                        onValueChange = { v ->
                            sliderState.value = v
                            onSetEraserRadius(v)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${eraserRadiusPt.roundToInt()}pt",
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            } else if (activeTool.supportsStyle) {
                InlineToolStyleStrip(
                    tool = activeTool,
                    style = activeStyle,
                    onUpdate = onUpdateStyle,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                ) {
                    // Draw group
                    AnnotToolButton(activeTool == AnnotTool.INK, AsfaraIcons.DrawInk, R.string.rdr_tool_ink) {
                        onSelectTool(if (activeTool == AnnotTool.INK) AnnotTool.NONE else AnnotTool.INK)
                    }
                    AnnotToolButton(activeTool == AnnotTool.INK_HIGHLIGHT, AsfaraIcons.HighlighterPen, R.string.rdr_tool_ink_highlight) {
                        onSelectTool(if (activeTool == AnnotTool.INK_HIGHLIGHT) AnnotTool.NONE else AnnotTool.INK_HIGHLIGHT)
                    }
                    VerticalDivider(modifier = Modifier.height(28.dp).padding(horizontal = 2.dp))

                    // Temporarily disabled — uncomment to restore Shapes & FreeText tools.
                    /*
                    // Shapes group
                    AnnotToolButton(activeTool == AnnotTool.SQUARE, AsfaraIcons.SquareShape, R.string.rdr_tool_square) {
                        onSelectTool(if (activeTool == AnnotTool.SQUARE) AnnotTool.NONE else AnnotTool.SQUARE)
                    }
                    AnnotToolButton(activeTool == AnnotTool.CIRCLE, AsfaraIcons.CircleShape, R.string.rdr_tool_circle) {
                        onSelectTool(if (activeTool == AnnotTool.CIRCLE) AnnotTool.NONE else AnnotTool.CIRCLE)
                    }
                    AnnotToolButton(activeTool == AnnotTool.LINE, AsfaraIcons.LineShape, R.string.rdr_tool_line) {
                        onSelectTool(if (activeTool == AnnotTool.LINE) AnnotTool.NONE else AnnotTool.LINE)
                    }
                    AnnotToolButton(activeTool == AnnotTool.ARROW, AsfaraIcons.ArrowShape, R.string.rdr_tool_arrow) {
                        onSelectTool(if (activeTool == AnnotTool.ARROW) AnnotTool.NONE else AnnotTool.ARROW)
                    }
                    VerticalDivider(modifier = Modifier.height(24.dp).padding(horizontal = 2.dp))
                    */

                    // Note & Eraser group
                    /*
                    AnnotToolButton(activeTool == AnnotTool.FREE_TEXT, AsfaraIcons.FreeText, R.string.rdr_tool_freetext) {
                        onSelectTool(if (activeTool == AnnotTool.FREE_TEXT) AnnotTool.NONE else AnnotTool.FREE_TEXT)
                    }
                    */
                    AnnotToolButton(activeTool == AnnotTool.STICKY_NOTE, AsfaraIcons.StickyNote, R.string.rdr_tool_note) {
                        onSelectTool(if (activeTool == AnnotTool.STICKY_NOTE) AnnotTool.NONE else AnnotTool.STICKY_NOTE)
                    }
                    AnnotToolButton(activeTool == AnnotTool.ERASER, AsfaraIcons.Eraser, R.string.rdr_tool_eraser) {
                        onSelectTool(if (activeTool == AnnotTool.ERASER) AnnotTool.NONE else AnnotTool.ERASER)
                    }
                    VerticalDivider(modifier = Modifier.height(28.dp).padding(horizontal = 2.dp))
                    IconButton(onClick = onRedo, enabled = canRedo, shapes = IconButtonDefaults.shapes()) {
                        Icon(AsfaraIcons.Redo, contentDescription = stringResource(R.string.rdr_redo))
                    }
                    IconButton(onClick = onUndo, enabled = canUndo, shapes = IconButtonDefaults.shapes()) {
                        Icon(AsfaraIcons.Undo, contentDescription = stringResource(R.string.rdr_undo))
                    }
                }
            }
        }
    }
}

@Composable
fun TextSelectionActionPopup(
    anchorLeftNorm: Float,
    anchorTopNorm: Float,
    anchorRightNorm: Float,
    anchorBottomNorm: Float,
    onApplyMarkup: (AnnotationType) -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    showCopyAction: Boolean = true,
    showShareAction: Boolean = true,
    isExtractingText: Boolean = false,
) {
    val density = LocalDensity.current
    val gapPx = with(density) { 10.dp.roundToPx() }
    val marginPx = with(density) { 12.dp.roundToPx() }
    val topSafePx = with(density) { 56.dp.roundToPx() }
    val provider = remember(anchorLeftNorm, anchorTopNorm, anchorRightNorm, anchorBottomNorm, gapPx, marginPx, topSafePx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val selLeft = anchorBounds.left + (anchorLeftNorm * anchorBounds.width).roundToInt()
                val selRight = anchorBounds.left + (anchorRightNorm * anchorBounds.width).roundToInt()
                val selTop = anchorBounds.top + (anchorTopNorm * anchorBounds.height).roundToInt()
                val selBottom = anchorBounds.top + (anchorBottomNorm * anchorBounds.height).roundToInt()
                val centerX = (selLeft + selRight) / 2
                val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
                val x = (centerX - popupContentSize.width / 2).coerceIn(marginPx, maxX)
                val aboveY = selTop - popupContentSize.height - gapPx
                val maxY = (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx)
                val y = if (aboveY >= topSafePx) aboveY else (selBottom + gapPx).coerceIn(marginPx, maxY)
                return IntOffset(x, y)
            }
        }
    }
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false),
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onApplyMarkup(AnnotationType.HIGHLIGHT) }, modifier = Modifier.size(44.dp)) {
                    Icon(AsfaraIcons.Highlight, contentDescription = stringResource(R.string.rdr_tool_highlight), modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = { onApplyMarkup(AnnotationType.UNDERLINE) }, modifier = Modifier.size(44.dp)) {
                    Icon(AsfaraIcons.Underline, contentDescription = stringResource(R.string.rdr_tool_underline), modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = { onApplyMarkup(AnnotationType.STRIKEOUT) }, modifier = Modifier.size(44.dp)) {
                    Icon(AsfaraIcons.StrikeOut, contentDescription = stringResource(R.string.rdr_tool_strikeout), modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = { onApplyMarkup(AnnotationType.SQUIGGLY) }, modifier = Modifier.size(44.dp)) {
                    Icon(AsfaraIcons.Squiggly, contentDescription = stringResource(R.string.rdr_tool_squiggly), modifier = Modifier.size(19.dp))
                }
                if (showCopyAction || showShareAction) {
                    VerticalDivider(modifier = Modifier.height(22.dp).padding(horizontal = 2.dp))
                }
                if (showCopyAction) {
                    IconButton(
                        onClick = onCopy,
                        enabled = !isExtractingText,
                        modifier = Modifier.size(44.dp),
                    ) {
                        if (isExtractingText) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(AsfaraIcons.Copy, contentDescription = stringResource(R.string.rdr_copy), modifier = Modifier.size(19.dp))
                        }
                    }
                }
                if (showShareAction) {
                    IconButton(onClick = onShare, modifier = Modifier.size(44.dp)) {
                        Icon(AsfaraIcons.Share, contentDescription = stringResource(R.string.rdr_share), modifier = Modifier.size(19.dp))
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                    Icon(AsfaraIcons.Close, contentDescription = stringResource(R.string.rdr_cancel), modifier = Modifier.size(19.dp))
                }
            }
        }
    }
}

@Composable
private fun AnnotToolButton(
    checked: Boolean,
    icon: ImageVector,
    labelRes: Int,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    FilledIconToggleButton(
        checked = checked,
        onCheckedChange = { onClick() },
        enabled = enabled,
        modifier = Modifier.size(48.dp),
    ) {
        Icon(icon, contentDescription = stringResource(labelRes), modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun InlineToolStyleStrip(
    tool: AnnotTool,
    style: ToolStyle,
    onUpdate: ((ToolStyle) -> ToolStyle) -> Unit,
) {
    val showFill = tool == AnnotTool.SQUARE || tool == AnnotTool.CIRCLE || tool == AnnotTool.FREE_TEXT
    val showBorderColor = tool == AnnotTool.FREE_TEXT
    val showWidth = tool == AnnotTool.INK || tool == AnnotTool.INK_HIGHLIGHT || tool.isShape ||
        (tool == AnnotTool.FREE_TEXT && style.borderColorRgb != null)
    // Opacity strictly disabled for Highlight & Ink Highlight (always 100% Darken)
    val showOpacity = tool.supportsOpacity
    var colorMenuOpen by remember { mutableStateOf(false) }
    val colorDesc = stringResource(if (tool == AnnotTool.FREE_TEXT) R.string.rdr_custom_fg else R.string.rdr_annot_color)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 188.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Single compact row: color picker button + width / opacity sliders
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { colorMenuOpen = true }
                        .semantics {
                            contentDescription = colorDesc
                            role = Role.Button
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(style.colorRgb or 0xFF000000.toInt()))
                            .border(1.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), CircleShape),
                    )
                }
                DropdownMenu(
                    expanded = colorMenuOpen,
                    onDismissRequest = { colorMenuOpen = false },
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = colorDesc,
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        MenuPaletteRgbInts.chunked(4).forEach { rowColors ->
                            ColorSwatchRow(
                                colorsRgb = rowColors,
                                selectedRgb = style.colorRgb,
                                onSelect = { rgb ->
                                    onUpdate { it.copy(colorRgb = rgb) }
                                    colorMenuOpen = false
                                },
                            )
                        }
                    }
                }
            }

            if (!showWidth && !showOpacity) {
                Text(
                    text = colorDesc,
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (showWidth) {
                val range = if (tool == AnnotTool.INK_HIGHLIGHT) 4f..36f else 1f..12f
                val wSlider = remember(tool) { SliderState(value = style.borderWidth.coerceIn(range), trackRange = range) }
                LaunchedEffect(style.borderWidth) { wSlider.value = style.borderWidth.coerceIn(range) }
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "${style.borderWidth.roundToInt()}pt",
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        state = wSlider,
                        onValueChange = { v ->
                            wSlider.value = v
                            onUpdate { it.copy(borderWidth = v) }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (showOpacity) {
                val oSlider = remember(tool) { SliderState(value = style.opacity.coerceIn(0.1f, 1f), trackRange = 0.1f..1f) }
                LaunchedEffect(style.opacity) { oSlider.value = style.opacity.coerceIn(0.1f, 1f) }
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "${(style.opacity * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        state = oSlider,
                        onValueChange = { v ->
                            oSlider.value = v
                            onUpdate { it.copy(opacity = v) }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Fill color (and border color for FreeText)
        if (showFill) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.rdr_fill_color),
                    style = MaterialTheme.typography.labelSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NullableColorRow(
                    colorsRgb = ExtendedFillRgbInts,
                    selectedRgb = style.fillColorRgb,
                    onSelect = { rgb -> onUpdate { it.copy(fillColorRgb = rgb) } },
                    scrollable = false,
                )
                if (showBorderColor) {
                    VerticalDivider(modifier = Modifier.height(20.dp))
                    Text(
                        text = stringResource(R.string.rdr_border_color),
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    NullableColorRow(
                        colorsRgb = PaletteRgbInts,
                        selectedRgb = style.borderColorRgb,
                        onSelect = { rgb -> onUpdate { it.copy(borderColorRgb = rgb) } },
                        scrollable = false,
                    )
                }
            }
        }

        // Font size & alignment for FreeText
        if (tool == AnnotTool.FREE_TEXT) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                    val aligns = listOf(
                        Triple(TextAlignment.RIGHT, AsfaraIcons.AlignRight, R.string.rdr_align_right),
                        Triple(TextAlignment.CENTER, AsfaraIcons.AlignCenter, R.string.rdr_align_center),
                        Triple(TextAlignment.LEFT, AsfaraIcons.AlignLeft, R.string.rdr_align_left),
                    )
                    aligns.forEachIndexed { idx, (align, icon, labelRes) ->
                        ToggleButton(
                            checked = style.alignment == align,
                            onCheckedChange = { onUpdate { it.copy(alignment = align) } },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            shapes = when (idx) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                aligns.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                        ) { Icon(icon, contentDescription = stringResource(labelRes), modifier = Modifier.size(16.dp)) }
                    }
                }
                val fontSlider = remember { SliderState(value = style.fontSize.coerceIn(10f, 36f), trackRange = 10f..36f) }
                LaunchedEffect(style.fontSize) { fontSlider.value = style.fontSize.coerceIn(10f, 36f) }
                Slider(
                    state = fontSlider,
                    onValueChange = { v ->
                        fontSlider.value = v
                        onUpdate { it.copy(fontSize = v) }
                    },
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${style.fontSize.roundToInt()}pt",
                    style = MaterialTheme.typography.labelSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

    }
}

@Composable
private fun NullableColorRow(
    colorsRgb: List<Int>,
    selectedRgb: Int?,
    onSelect: (Int?) -> Unit,
    scrollable: Boolean = true,
) {
    val noneDesc = stringResource(R.string.rdr_no_color)
    Row(
        modifier = if (scrollable) Modifier.horizontalScroll(rememberScrollState()) else Modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(
                    width = if (selectedRgb == null) 2.5.dp else 1.dp,
                    color = if (selectedRgb == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape,
                )
                .semantics { contentDescription = noneDesc }
                .clickable { onSelect(null) },
        ) {
            Icon(AsfaraIcons.Close, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        colorsRgb.forEach { rgb ->
            val selected = selectedRgb == rgb
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(rgb or 0xFF000000.toInt()))
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                    )
                    .clickable { onSelect(rgb) },
            )
        }
    }
}

@Composable
fun SelectedAnnotationToolbar(
    annot: PdfAnnotation,
    onChangeColor: (Int) -> Unit,
    onUpdateStyle: (fillRgb: Int?, borderRgb: Int?, width: Float, opacity: Float) -> Unit,
    onEditInline: () -> Unit,
    onOpenNote: () -> Unit,
    onCopyText: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var styleOpen by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box {
                IconButton(onClick = { styleOpen = true }, modifier = Modifier.size(44.dp)) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(annot.colorRgb or 0xFF000000.toInt()))
                            .border(1.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), CircleShape),
                    )
                }
                DropdownMenu(expanded = styleOpen, onDismissRequest = { styleOpen = false }) {
                    Column(
                        modifier = Modifier
                            .width(260.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(stringResource(R.string.rdr_annot_color), style = MaterialTheme.typography.labelMediumEmphasized)
                        MenuPaletteRgbInts.chunked(4).forEach { rowColors ->
                            ColorSwatchRow(
                                colorsRgb = rowColors,
                                selectedRgb = annot.colorRgb,
                                onSelect = { rgb -> onChangeColor(rgb) },
                            )
                        }
                        if (annot.type == AnnotationType.SQUARE || annot.type == AnnotationType.CIRCLE || annot.type == AnnotationType.FREE_TEXT) {
                            Text(stringResource(R.string.rdr_fill_color), style = MaterialTheme.typography.labelMediumEmphasized)
                            NullableColorRow(
                                colorsRgb = ExtendedFillRgbInts,
                                selectedRgb = annot.fillColorRgb,
                                onSelect = { f -> onUpdateStyle(f, annot.borderColorRgb, annot.borderWidth, annot.opacity) },
                            )
                        }
                        if (annot.type == AnnotationType.FREE_TEXT) {
                            Text(stringResource(R.string.rdr_border_color), style = MaterialTheme.typography.labelMediumEmphasized)
                            NullableColorRow(
                                colorsRgb = PaletteRgbInts,
                                selectedRgb = annot.borderColorRgb,
                                onSelect = { b -> onUpdateStyle(annot.fillColorRgb, b, annot.borderWidth, annot.opacity) },
                            )
                        }
                        if (annot.type == AnnotationType.INK || annot.type == AnnotationType.INK_HIGHLIGHT || annot.type.isShape) {
                            val range = if (annot.type == AnnotationType.INK_HIGHLIGHT) 4f..36f else 1f..12f
                            Text("${stringResource(R.string.rdr_stroke_width)} (${annot.borderWidth.roundToInt()} pt)", style = MaterialTheme.typography.labelMediumEmphasized)
                            val wSlider = remember(annot.objNum) { SliderState(value = annot.borderWidth.coerceIn(range), trackRange = range) }
                            LaunchedEffect(annot.borderWidth) { wSlider.value = annot.borderWidth.coerceIn(range) }
                            Slider(
                                state = wSlider,
                                onValueChange = { v ->
                                    wSlider.value = v
                                    onUpdateStyle(annot.fillColorRgb, annot.borderColorRgb, v, annot.opacity)
                                },
                            )
                        }
                        // Opacity strictly excluded for HIGHLIGHT & INK_HIGHLIGHT
                        if (annot.supportsOpacity) {
                            Text("${stringResource(R.string.rdr_opacity)} (${(annot.opacity * 100).roundToInt()}%)", style = MaterialTheme.typography.labelMediumEmphasized)
                            val oSlider = remember(annot.objNum) { SliderState(value = annot.opacity.coerceIn(0.1f, 1f), trackRange = 0.1f..1f) }
                            LaunchedEffect(annot.opacity) { oSlider.value = annot.opacity.coerceIn(0.1f, 1f) }
                            Slider(
                                state = oSlider,
                                onValueChange = { v ->
                                    oSlider.value = v
                                    onUpdateStyle(annot.fillColorRgb, annot.borderColorRgb, annot.borderWidth, v)
                                },
                            )
                        }
                    }
                }
            }
            if (annot.type == AnnotationType.FREE_TEXT) {
                IconButton(onClick = onEditInline, modifier = Modifier.size(44.dp)) {
                    Icon(AsfaraIcons.FreeText, contentDescription = stringResource(R.string.rdr_edit_annot_title), modifier = Modifier.size(19.dp))
                }
            }
            IconButton(onClick = onOpenNote, modifier = Modifier.size(44.dp)) {
                Icon(AsfaraIcons.StickyNote, contentDescription = stringResource(R.string.rdr_annot_note), modifier = Modifier.size(19.dp))
            }
            if (annot.contents.isNotBlank()) {
                IconButton(onClick = onCopyText, modifier = Modifier.size(44.dp)) {
                    Icon(AsfaraIcons.Copy, contentDescription = stringResource(R.string.rdr_copy), modifier = Modifier.size(19.dp))
                }
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(44.dp)) {
                Icon(AsfaraIcons.Delete, contentDescription = stringResource(R.string.rdr_delete), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                Icon(AsfaraIcons.Close, contentDescription = stringResource(R.string.rdr_cancel), modifier = Modifier.size(19.dp))
            }
        }
    }
}

data class InlineFreeTextSession(
    val pageIndex: Int,
    val existing: PdfAnnotation? = null,
    val rect: NormalizedRect,
    val initialText: String,
    val initialStyle: ToolStyle,
)

@Composable
fun InlineFreeTextEditorOverlay(
    session: InlineFreeTextSession,
    onCommit: (text: String, style: ToolStyle) -> Unit,
    onCancel: () -> Unit,
) {
    var text by remember(session) { mutableStateOf(session.initialText) }
    var textColorRgb by remember(session) { mutableIntStateOf(session.initialStyle.colorRgb) }
    var fillColorRgb by remember(session) { mutableStateOf(session.initialStyle.fillColorRgb) }
    var borderColorRgb by remember(session) { mutableStateOf(session.initialStyle.borderColorRgb) }
    var fontSize by remember(session) { mutableFloatStateOf(session.initialStyle.fontSize) }
    var alignment by remember(session) { mutableStateOf(session.initialStyle.alignment) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    fun currentStyle() = session.initialStyle.copy(
        colorRgb = textColorRgb,
        fillColorRgb = fillColorRgb,
        borderColorRgb = borderColorRgb,
        fontSize = fontSize,
        alignment = alignment,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .imePadding()
            .clickable {
                if (text.isNotBlank()) onCommit(text.trim(), currentStyle())
                else onCancel()
            }
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = MaterialTheme.shapes.largeIncreased,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = false) {},
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Live styled text box mirroring final PDF FreeText appearance
                val bgColor = fillColorRgb?.let { Color(it or 0xFF000000.toInt()) } ?: Color.Transparent
                val brdColor = borderColorRgb?.let { Color(it or 0xFF000000.toInt()) } ?: MaterialTheme.colorScheme.outlineVariant
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 76.dp, max = 180.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(bgColor)
                        .border(if (borderColorRgb != null) 2.dp else 1.dp, brdColor, MaterialTheme.shapes.medium)
                        .padding(12.dp),
                ) {
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        textStyle = TextStyle(
                            color = Color(textColorRgb or 0xFF000000.toInt()),
                            fontSize = fontSize.coerceIn(12f, 28f).sp,
                            textAlign = when (alignment) {
                                TextAlignment.LEFT -> TextAlign.Left
                                TextAlignment.CENTER -> TextAlign.Center
                                TextAlignment.RIGHT -> TextAlign.Right
                            },
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                        decorationBox = { inner ->
                            if (text.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.rdr_freetext_hint),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    fontSize = fontSize.coerceIn(12f, 24f).sp,
                                )
                            }
                            inner()
                        },
                    )
                }

                // Alignment & Font size row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                        listOf(
                            Triple(TextAlignment.RIGHT, AsfaraIcons.AlignRight, R.string.rdr_align_right),
                            Triple(TextAlignment.CENTER, AsfaraIcons.AlignCenter, R.string.rdr_align_center),
                            Triple(TextAlignment.LEFT, AsfaraIcons.AlignLeft, R.string.rdr_align_left),
                        ).forEachIndexed { i, (al, ic, labelRes) ->
                            ToggleButton(
                                checked = alignment == al,
                                onCheckedChange = { alignment = al },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                shapes = when (i) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    2 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                            ) { Icon(ic, contentDescription = stringResource(labelRes), modifier = Modifier.size(16.dp)) }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = { fontSize = (fontSize - 2f).coerceAtLeast(10f) }, modifier = Modifier.size(44.dp)) {
                            Text("A-", style = MaterialTheme.typography.labelMediumEmphasized)
                        }
                        Text("${fontSize.roundToInt()} pt", style = MaterialTheme.typography.labelSmallEmphasized)
                        IconButton(onClick = { fontSize = (fontSize + 2f).coerceAtMost(36f) }, modifier = Modifier.size(44.dp)) {
                            Text("A+", style = MaterialTheme.typography.labelMediumEmphasized)
                        }
                    }
                }

                // Text color, fill color, border color
                Text(stringResource(R.string.rdr_custom_fg), style = MaterialTheme.typography.labelSmallEmphasized)
                ColorSwatchRow(PaletteRgbInts, textColorRgb, onSelect = { textColorRgb = it })
                Text(stringResource(R.string.rdr_fill_color), style = MaterialTheme.typography.labelSmallEmphasized)
                NullableColorRow(ExtendedFillRgbInts, fillColorRgb, onSelect = { fillColorRgb = it })
                Text(stringResource(R.string.rdr_border_color), style = MaterialTheme.typography.labelSmallEmphasized)
                NullableColorRow(PaletteRgbInts, borderColorRgb, onSelect = { borderColorRgb = it })

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onCancel) {
                        Icon(AsfaraIcons.Close, contentDescription = stringResource(R.string.rdr_cancel))
                    }
                    Spacer(Modifier.width(4.dp))
                    FilledIconButton(
                        onClick = { if (text.isNotBlank()) onCommit(text.trim(), currentStyle()) else onCancel() },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(AsfaraIcons.Check, contentDescription = stringResource(R.string.rdr_save))
                    }
                }
            }
        }
    }
}

@Composable
fun AnnotationNoteSheet(
    annotation: PdfAnnotation,
    onSaveNote: (String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var noteDraft by remember(annotation.objNum, annotation.contents) { mutableStateOf(annotation.contents) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color(annotation.colorRgb or 0xFF000000.toInt())),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(annotTypeLabelRes(annotation.type)),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                    Text(
                        text = "${annotation.author.ifBlank { "Asfara" }} · ${stringResource(R.string.rdr_page_label, annotation.pageIndex + 1)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { onDelete(); onDismiss() }) {
                    Icon(AsfaraIcons.Delete, contentDescription = stringResource(R.string.rdr_delete), tint = MaterialTheme.colorScheme.error)
                }
            }

            OutlinedTextField(
                value = noteDraft,
                onValueChange = { noteDraft = it },
                placeholder = { Text(stringResource(R.string.rdr_note_hint)) },
                minLines = 3,
                maxLines = 6,
                shape = MaterialTheme.shapes.large,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(AsfaraIcons.Close, contentDescription = stringResource(R.string.rdr_cancel))
                }
                Spacer(Modifier.width(4.dp))
                FilledIconButton(
                    onClick = {
                        onSaveNote(noteDraft.trim())
                        onDismiss()
                    },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(AsfaraIcons.Check, contentDescription = stringResource(R.string.rdr_save))
                }
            }
        }
    }
}
