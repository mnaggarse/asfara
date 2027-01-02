package com.mnaggarse.asfar.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.mnaggarse.asfar.core.model.Book
import com.mnaggarse.asfar.core.model.BookCollection
import com.mnaggarse.asfar.core.model.Bookmark
import com.mnaggarse.asfar.core.model.PageColorMode
import com.mnaggarse.asfar.core.model.PageScrollMode
import com.mnaggarse.asfar.core.model.ReadingDirection

@Entity(
    tableName = "books",
    indices = [Index(value = ["uri"], unique = true)],
)
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val title: String,
    val author: String = "",
    val pageCount: Int = 0,
    val currentPage: Int = 0,
    val scrollAnchorPage: Int? = null,
    val scrollOffsetFraction: Float = 0f,
    val coverPath: String? = null,
    val fileSizeBytes: Long = 0L,
    // Legacy column retained for Room schema v1 compatibility (favorites feature removed).
    val isFavorite: Boolean = false,
    val addedAtEpochMs: Long = 0L,
    val lastOpenedAtEpochMs: Long? = null,
    val scrollModeOverride: String? = null,
    val directionOverride: String? = null,
    val autoCropEnabled: Boolean? = null,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 0f,
    val cropBottom: Float = 0f,
    val colorModeOverride: String? = null,
    val invertImagesOverride: Boolean? = null,
    val customFgColor: Int? = null,
    val customBgColor: Int? = null,
    val isManual: Boolean = true,
    val sourceFolderUri: String? = null,
    val inAllFiles: Boolean = false,
)

@Entity(
    tableName = "collections",
    indices = [Index(value = ["name"], unique = true)],
)
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAtEpochMs: Long = 0L,
)

@Entity(
    tableName = "book_collection_cross_ref",
    primaryKeys = ["bookId", "collectionId"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CollectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["collectionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("collectionId")],
)
data class BookCollectionCrossRef(
    val bookId: Long,
    val collectionId: Long,
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("bookId")],
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val pageIndex: Int,
    val label: String = "",
    val createdAtEpochMs: Long = 0L,
)

fun BookEntity.toDomain(collectionIds: List<Long> = emptyList()): Book = Book(
    id = id,
    uri = uri,
    title = title,
    author = author,
    pageCount = pageCount,
    currentPage = currentPage,
    scrollAnchorPage = scrollAnchorPage,
    scrollOffsetFraction = scrollOffsetFraction,
    coverPath = coverPath,
    fileSizeBytes = fileSizeBytes,
    addedAtEpochMs = addedAtEpochMs,
    lastOpenedAtEpochMs = lastOpenedAtEpochMs,
    scrollModeOverride = scrollModeOverride?.let { runCatching { PageScrollMode.valueOf(it) }.getOrNull() },
    directionOverride = directionOverride?.let { runCatching { ReadingDirection.valueOf(it) }.getOrNull() },
    autoCropEnabled = autoCropEnabled,
    cropLeft = cropLeft,
    cropTop = cropTop,
    cropRight = cropRight,
    cropBottom = cropBottom,
    colorModeOverride = colorModeOverride?.let { runCatching { PageColorMode.valueOf(it) }.getOrNull() },
    invertImagesOverride = invertImagesOverride,
    customFgColor = customFgColor,
    customBgColor = customBgColor,
    collectionIds = collectionIds,
    isManual = isManual,
    sourceFolderUri = sourceFolderUri,
    inAllFiles = inAllFiles,
)

fun CollectionEntity.toDomain(bookCount: Int = 0): BookCollection = BookCollection(
    id = id,
    name = name,
    createdAtEpochMs = createdAtEpochMs,
    bookCount = bookCount,
)

fun BookmarkEntity.toDomain(): Bookmark = Bookmark(
    id = id,
    bookId = bookId,
    pageIndex = pageIndex,
    label = label,
    createdAtEpochMs = createdAtEpochMs,
)
