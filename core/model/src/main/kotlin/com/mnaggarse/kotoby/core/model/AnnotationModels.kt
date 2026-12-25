package com.mnaggarse.kotoby.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AnnotationType(val ipcCode: Int) {
    HIGHLIGHT(1),
    UNDERLINE(2),
    STRIKEOUT(3),
    STICKY_NOTE(4),
    INK(5),
    FREE_TEXT(6),
    INK_HIGHLIGHT(7),
    SQUIGGLY(8),
    SQUARE(9),
    CIRCLE(10),
    LINE(11),
    ARROW(12);

    val isTextMarkup: Boolean
        get() = this == HIGHLIGHT || this == UNDERLINE || this == STRIKEOUT || this == SQUIGGLY

    val isHighlighter: Boolean
        get() = this == HIGHLIGHT || this == INK_HIGHLIGHT

    val isShape: Boolean
        get() = this == SQUARE || this == CIRCLE || this == LINE || this == ARROW

    val isLineLike: Boolean
        get() = this == LINE || this == ARROW

    val supportsOpacity: Boolean
        get() = !isHighlighter

    companion object {
        fun fromIpcCode(code: Int): AnnotationType? = entries.firstOrNull { it.ipcCode == code }
    }
}

enum class AnnotTool {
    NONE,
    SELECT_TEXT,
    HIGHLIGHT,
    UNDERLINE,
    STRIKEOUT,
    SQUIGGLY,
    INK,
    INK_HIGHLIGHT,
    SQUARE,
    CIRCLE,
    LINE,
    ARROW,
    STICKY_NOTE,
    FREE_TEXT,
    ERASER;

    val isTextMarkup: Boolean
        get() = this == HIGHLIGHT || this == UNDERLINE || this == STRIKEOUT || this == SQUIGGLY

    val isHighlighter: Boolean
        get() = this == HIGHLIGHT || this == INK_HIGHLIGHT

    val isShape: Boolean
        get() = this == SQUARE || this == CIRCLE || this == LINE || this == ARROW

    val supportsOpacity: Boolean
        get() = !isHighlighter && this != NONE && this != SELECT_TEXT && this != ERASER

    val supportsStyle: Boolean
        get() = this != NONE && this != SELECT_TEXT && this != ERASER

    fun toAnnotationType(): AnnotationType? = when (this) {
        HIGHLIGHT -> AnnotationType.HIGHLIGHT
        UNDERLINE -> AnnotationType.UNDERLINE
        STRIKEOUT -> AnnotationType.STRIKEOUT
        SQUIGGLY -> AnnotationType.SQUIGGLY
        INK -> AnnotationType.INK
        INK_HIGHLIGHT -> AnnotationType.INK_HIGHLIGHT
        SQUARE -> AnnotationType.SQUARE
        CIRCLE -> AnnotationType.CIRCLE
        LINE -> AnnotationType.LINE
        ARROW -> AnnotationType.ARROW
        STICKY_NOTE -> AnnotationType.STICKY_NOTE
        FREE_TEXT -> AnnotationType.FREE_TEXT
        NONE, SELECT_TEXT, ERASER -> null
    }
}

@Serializable
enum class EraserMode {
    PARTIAL,
    WHOLE,
}

@Serializable
enum class TextAlignment(val pdfQuadding: Int) {
    LEFT(0),
    CENTER(1),
    RIGHT(2);

    companion object {
        fun fromPdfQuadding(q: Int): TextAlignment = entries.firstOrNull { it.pdfQuadding == q } ?: RIGHT
    }
}

@Serializable
data class ToolStyle(
    val colorRgb: Int = 0xFEF08A,
    val fillColorRgb: Int? = null,
    val borderColorRgb: Int? = null,
    val borderWidth: Float = 2.5f,
    val opacity: Float = 1f,
    val fontSize: Float = 15f,
    val alignment: TextAlignment = TextAlignment.RIGHT,
)

@Serializable
data class AnnotationPreferences(
    val toolStyles: Map<String, ToolStyle> = emptyMap(),
    val eraserMode: EraserMode = EraserMode.PARTIAL,
    val eraserRadiusPt: Float = 14f,
) {
    fun styleFor(tool: AnnotTool): ToolStyle {
        val raw = toolStyles[tool.name] ?: defaultToolStyle(tool)
        return if (tool.isHighlighter) raw.copy(opacity = 1f) else raw
    }
}

fun defaultToolStyle(tool: AnnotTool): ToolStyle = when (tool) {
    AnnotTool.HIGHLIGHT -> ToolStyle(colorRgb = 0xFFFF00, borderWidth = 1f, opacity = 1f)
    AnnotTool.UNDERLINE -> ToolStyle(colorRgb = 0x2563EB, borderWidth = 1.6f, opacity = 1f)
    AnnotTool.STRIKEOUT -> ToolStyle(colorRgb = 0xEF4444, borderWidth = 1.6f, opacity = 1f)
    AnnotTool.SQUIGGLY -> ToolStyle(colorRgb = 0xDC2626, borderWidth = 1.5f, opacity = 1f)
    AnnotTool.INK -> ToolStyle(colorRgb = 0xEF4444, borderWidth = 2.8f, opacity = 1f)
    AnnotTool.INK_HIGHLIGHT -> ToolStyle(colorRgb = 0xFFFF00, borderWidth = 14f, opacity = 1f)
    AnnotTool.SQUARE -> ToolStyle(colorRgb = 0xEF4444, fillColorRgb = null, borderWidth = 2.5f, opacity = 1f)
    AnnotTool.CIRCLE -> ToolStyle(colorRgb = 0x2563EB, fillColorRgb = null, borderWidth = 2.5f, opacity = 1f)
    AnnotTool.LINE -> ToolStyle(colorRgb = 0x1E293B, borderWidth = 2.5f, opacity = 1f)
    AnnotTool.ARROW -> ToolStyle(colorRgb = 0xEF4444, borderWidth = 2.5f, opacity = 1f)
    AnnotTool.STICKY_NOTE -> ToolStyle(colorRgb = 0xFEF08A, borderWidth = 1f, opacity = 1f)
    AnnotTool.FREE_TEXT -> ToolStyle(
        colorRgb = 0x1E293B,
        fillColorRgb = 0xFFFFFF,
        borderColorRgb = null,
        borderWidth = 1f,
        opacity = 0.95f,
        fontSize = 15f,
        alignment = TextAlignment.RIGHT,
    )
    AnnotTool.NONE, AnnotTool.SELECT_TEXT, AnnotTool.ERASER -> ToolStyle()
}

@Serializable
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    fun contains(x: Float, y: Float, slop: Float = 0.015f): Boolean =
        x >= left - slop && x <= right + slop && y >= top - slop && y <= bottom + slop

    fun intersect(other: NormalizedRect): NormalizedRect? {
        val l = maxOf(left, other.left)
        val t = maxOf(top, other.top)
        val r = minOf(right, other.right)
        val b = minOf(bottom, other.bottom)
        return if (r > l && b > t) NormalizedRect(l, t, r, b) else null
    }
}

@Serializable
data class NormalizedPoint(
    val x: Float,
    val y: Float,
)

/**
 * Eraser stroke stored in shape-local normalized [0..1] coordinates relative to the shape's rect
 * so moving or resizing a partially erased filled shape moves/scales its cutouts together.
 */
@Serializable
data class EraseMaskStroke(
    val radiusX: Float,
    val radiusY: Float,
    val points: List<NormalizedPoint>,
)

@Serializable
data class PdfAnnotation(
    val objNum: Int,
    val pageIndex: Int,
    val type: AnnotationType,
    val rect: NormalizedRect,
    val colorRgb: Int,
    val opacity: Float = 0.5f,
    val borderWidth: Float = 2f,
    val fontSize: Float = 14f,
    val contents: String = "",
    val author: String = "Kotoby",
    val modDate: String = "",
    val quadRects: List<NormalizedRect> = emptyList(),
    val inkStrokes: List<List<NormalizedPoint>> = emptyList(),
    val fillColorRgb: Int? = null,
    val borderColorRgb: Int? = null,
    val alignment: TextAlignment = TextAlignment.RIGHT,
    val lineStart: NormalizedPoint? = null,
    val lineEnd: NormalizedPoint? = null,
    val inReplyToObjNum: Int? = null,
    val replyType: String = "",
    val eraseMaskStrokes: List<EraseMaskStroke> = emptyList(),
) {
    val isReply: Boolean get() = inReplyToObjNum != null
    val supportsOpacity: Boolean get() = type.supportsOpacity
}

data class AnnotCreateRequest(
    val pageIndex: Int,
    val type: AnnotationType,
    val rect: NormalizedRect,
    val colorRgb: Int,
    val opacity: Float = 1f,
    val borderWidth: Float = 2.5f,
    val fontSize: Float = 15f,
    val contents: String = "",
    val author: String = "Kotoby",
    val quadRects: List<NormalizedRect> = emptyList(),
    val inkStrokes: List<List<NormalizedPoint>> = emptyList(),
    val fillColorRgb: Int? = null,
    val borderColorRgb: Int? = null,
    val alignment: TextAlignment = TextAlignment.RIGHT,
    val lineStart: NormalizedPoint? = null,
    val lineEnd: NormalizedPoint? = null,
    val inReplyToObjNum: Int? = null,
    val eraseMaskStrokes: List<EraseMaskStroke> = emptyList(),
) {
    val effectiveOpacity: Float
        get() = if (type.isHighlighter) 1f else opacity.coerceIn(0.05f, 1f)
}

data class AnnotUpdateRequest(
    val pageIndex: Int,
    val objNum: Int,
    val colorRgb: Int,
    val opacity: Float = 1f,
    val borderWidth: Float = 2f,
    val fontSize: Float = 14f,
    val contents: String = "",
    val fillColorRgb: Int? = null,
    val borderColorRgb: Int? = null,
    val alignment: TextAlignment = TextAlignment.RIGHT,
    val rect: NormalizedRect? = null,
    val lineStart: NormalizedPoint? = null,
    val lineEnd: NormalizedPoint? = null,
    val inkStrokes: List<List<NormalizedPoint>>? = null,
    val quadRects: List<NormalizedRect>? = null,
    val eraseMaskStrokes: List<EraseMaskStroke>? = null,
)

data class PdfOutlineItem(
    val level: Int,
    val title: String,
    val pageIndex: Int,
    val uri: String? = null,
)

data class TextHitbox(
    val rect: NormalizedRect,
    val text: String,
    val lineKey: Long = -1L,
)

data class DetectedWordBox(
    val rect: NormalizedRect,
    val bandIndex: Int,
    val columnLeft: Float,
    val lineIndex: Int,
)

data class SearchHit(
    val pageIndex: Int,
    val preview: String,
    val query: String,
)

data class PdfDocumentMeta(
    val title: String = "",
    val author: String = "",
    val subject: String = "",
    val pageCount: Int = 0,
)

data class ReflowParagraph(
    val text: String,
    val isHeading: Boolean = false,
    val isRtl: Boolean = false,
)

sealed interface SaveResult {
    data class Saved(val incremental: Boolean) : SaveResult
    data object ReadOnlyNeedsCopy : SaveResult
    data class Error(val message: String) : SaveResult
}

data class PageDimensions(
    val widthPt: Float,
    val heightPt: Float,
) {
    val aspectRatio: Float
        get() = if (heightPt > 0f) (widthPt / heightPt).coerceIn(0.25f, 4f) else 0.707f
}
