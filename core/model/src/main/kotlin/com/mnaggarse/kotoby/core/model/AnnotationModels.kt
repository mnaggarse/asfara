package com.mnaggarse.kotoby.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AnnotationType(val ipcCode: Int) {
    HIGHLIGHT(1),
    UNDERLINE(2),
    STRIKEOUT(3),
    STICKY_NOTE(4),
    INK(5),
    FREE_TEXT(6);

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
    INK,
    STICKY_NOTE,
    FREE_TEXT,
    ERASER,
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
)

data class AnnotCreateRequest(
    val pageIndex: Int,
    val type: AnnotationType,
    val rect: NormalizedRect,
    val colorRgb: Int,
    val opacity: Float = when (type) {
        AnnotationType.HIGHLIGHT -> 0.42f
        else -> 1f
    },
    val borderWidth: Float = 2.5f,
    val fontSize: Float = 15f,
    val contents: String = "",
    val author: String = "Kotoby",
    val quadRects: List<NormalizedRect> = emptyList(),
    val inkStrokes: List<List<NormalizedPoint>> = emptyList(),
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
