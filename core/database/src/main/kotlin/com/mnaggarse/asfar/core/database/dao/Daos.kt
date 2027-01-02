package com.mnaggarse.asfar.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.mnaggarse.asfar.core.database.entity.BookCollectionCrossRef
import com.mnaggarse.asfar.core.database.entity.BookEntity
import com.mnaggarse.asfar.core.database.entity.BookmarkEntity
import com.mnaggarse.asfar.core.database.entity.CollectionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY COALESCE(lastOpenedAtEpochMs, addedAtEpochMs) DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books")
    suspend fun getAllBooksOnce(): List<BookEntity>

    @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
    fun observeBook(id: Long): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
    suspend fun getBookById(id: Long): BookEntity?

    @Query("SELECT * FROM books WHERE id IN (:bookIds)")
    suspend fun getBooksByIds(bookIds: List<Long>): List<BookEntity>

    @Query("SELECT * FROM books WHERE uri = :uri LIMIT 1")
    suspend fun getBookByUri(uri: String): BookEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBook(book: BookEntity): Long

    @Query(
        "UPDATE books SET currentPage = :page, scrollAnchorPage = :scrollAnchorPage, " +
            "scrollOffsetFraction = :scrollOffsetFraction, lastOpenedAtEpochMs = :timestamp WHERE id = :bookId",
    )
    suspend fun updateProgress(
        bookId: Long,
        page: Int,
        scrollAnchorPage: Int,
        scrollOffsetFraction: Float,
        timestamp: Long,
    )

    @Query("UPDATE books SET pageCount = :pageCount, title = :title, author = :author, coverPath = :coverPath WHERE id = :bookId")
    suspend fun updateMetadata(bookId: Long, pageCount: Int, title: String, author: String, coverPath: String?)

    @Query("UPDATE books SET pageCount = :pageCount, title = :title, author = :author, coverPath = :coverPath, isManual = :isManual WHERE id = :bookId")
    suspend fun updateMetadataAndManual(
        bookId: Long,
        pageCount: Int,
        title: String,
        author: String,
        coverPath: String?,
        isManual: Boolean,
    )

    @Query("UPDATE books SET isManual = :isManual WHERE id = :bookId")
    suspend fun updateIsManual(bookId: Long, isManual: Boolean)

    @Query("UPDATE books SET sourceFolderUri = :folderUri WHERE id = :bookId")
    suspend fun updateSourceFolderUri(bookId: Long, folderUri: String?)

    @Query("UPDATE books SET inAllFiles = :inAllFiles WHERE id = :bookId")
    suspend fun updateInAllFiles(bookId: Long, inAllFiles: Boolean)

    @Query("UPDATE books SET fileSizeBytes = :fileSizeBytes WHERE id = :bookId")
    suspend fun updateFileSize(bookId: Long, fileSizeBytes: Long)

    @Query("UPDATE books SET uri = :uri WHERE id = :bookId")
    suspend fun updateBookUri(bookId: Long, uri: String)

    @Query("UPDATE books SET coverPath = :coverPath WHERE id = :bookId")
    suspend fun updateCoverPath(bookId: Long, coverPath: String?)

    @Query("UPDATE books SET title = :title WHERE id = :bookId")
    suspend fun renameBook(bookId: Long, title: String)

    @Query("UPDATE books SET scrollModeOverride = :scrollMode, directionOverride = :direction WHERE id = :bookId")
    suspend fun updatePagingPrefs(bookId: Long, scrollMode: String?, direction: String?)

    @Query("UPDATE books SET autoCropEnabled = :autoCrop, cropLeft = :left, cropTop = :top, cropRight = :right, cropBottom = :bottom WHERE id = :bookId")
    suspend fun updateCropPrefs(bookId: Long, autoCrop: Boolean?, left: Float, top: Float, right: Float, bottom: Float)

    @Query("UPDATE books SET colorModeOverride = :colorMode, invertImagesOverride = :invertImages, customFgColor = :fg, customBgColor = :bg WHERE id = :bookId")
    suspend fun updateColorPrefs(bookId: Long, colorMode: String?, invertImages: Boolean?, fg: Int?, bg: Int?)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteBookById(bookId: Long)

    @Query("DELETE FROM books WHERE id IN (:bookIds)")
    suspend fun deleteBooksByIds(bookIds: List<Long>)
}

@Dao
interface CollectionDao {
    @Query("SELECT * FROM collections ORDER BY name COLLATE NOCASE ASC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM book_collection_cross_ref")
    fun observeAllCrossRefs(): Flow<List<BookCollectionCrossRef>>

    @Query("SELECT collectionId FROM book_collection_cross_ref WHERE bookId = :bookId")
    fun observeCollectionIdsForBook(bookId: Long): Flow<List<Long>>

    @Query("SELECT collectionId FROM book_collection_cross_ref WHERE bookId = :bookId")
    suspend fun getCollectionIdsForBook(bookId: Long): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCollection(collection: CollectionEntity): Long

    @Query("DELETE FROM collections WHERE id = :collectionId")
    suspend fun deleteCollection(collectionId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addBookToCollection(ref: BookCollectionCrossRef)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addBooksToCollection(refs: List<BookCollectionCrossRef>)

    @Query("DELETE FROM book_collection_cross_ref WHERE bookId = :bookId AND collectionId = :collectionId")
    suspend fun removeBookFromCollection(bookId: Long, collectionId: Long)

    @Query("DELETE FROM book_collection_cross_ref WHERE collectionId = :collectionId AND bookId IN (:bookIds)")
    suspend fun removeBooksFromCollection(bookIds: List<Long>, collectionId: Long)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY pageIndex ASC")
    fun observeBookmarksForBook(bookId: Long): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId AND pageIndex = :pageIndex LIMIT 1")
    suspend fun getBookmark(bookId: Long, pageIndex: Int): BookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmarkById(id: Long)
}
