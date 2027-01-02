package com.mnaggarse.asfar.core.model

import kotlinx.serialization.Serializable

enum class BookStatus {
    UNREAD,
    READING,
    FINISHED,
}

enum class ViewMode {
    GRID,
    LIST,
}

enum class SortOption {
    RECENT,
    TITLE,
    PROGRESS,
    DATE_ADDED,
}

enum class BookFilter {
    ALL,
    READING,
    FINISHED,
    UNREAD,
}

@Serializable
data class Book(
    val id: Long = 0,
    val uri: String,
    val title: String,
    val author: String = "",
    val pageCount: Int = 0,
    val currentPage: Int = 0,
    val scrollAnchorPage: Int? = null,
    val scrollOffsetFraction: Float = 0f,
    val coverPath: String? = null,
    val fileSizeBytes: Long = 0L,
    val addedAtEpochMs: Long = 0L,
    val lastOpenedAtEpochMs: Long? = null,
    val scrollModeOverride: PageScrollMode? = null,
    val directionOverride: ReadingDirection? = null,
    val autoCropEnabled: Boolean? = null,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 0f,
    val cropBottom: Float = 0f,
    val colorModeOverride: PageColorMode? = null,
    val invertImagesOverride: Boolean? = null,
    val customFgColor: Int? = null,
    val customBgColor: Int? = null,
    val collectionIds: List<Long> = emptyList(),
    val isManual: Boolean = true,
    val sourceFolderUri: String? = null,
    val inAllFiles: Boolean = false,
) {
    val progress: Float
        get() = when {
            pageCount <= 0 -> 0f
            currentPage >= pageCount - 1 -> 1f
            currentPage <= 0 -> 0f
            else -> ((currentPage + 1).toFloat() / pageCount.toFloat()).coerceIn(0f, 1f)
        }

    val status: BookStatus
        get() = when {
            pageCount > 0 && currentPage >= pageCount - 1 -> BookStatus.FINISHED
            lastOpenedAtEpochMs != null -> BookStatus.READING
            else -> BookStatus.UNREAD
        }

    val displayPageNumber: Int
        get() = if (pageCount <= 0) 0 else (currentPage + 1).coerceIn(1, pageCount)

    val effectiveScrollAnchorPage: Int
        get() = (scrollAnchorPage ?: currentPage).coerceAtLeast(0)
}

@Serializable
data class BookCollection(
    val id: Long = 0,
    val name: String,
    val createdAtEpochMs: Long = 0L,
    val bookCount: Int = 0,
)

@Serializable
data class Bookmark(
    val id: Long = 0,
    val bookId: Long,
    val pageIndex: Int,
    val label: String = "",
    val createdAtEpochMs: Long = 0L,
)
