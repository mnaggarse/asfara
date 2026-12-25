package com.mnaggarse.kotoby.core.database.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.mnaggarse.kotoby.core.database.dao.BookDao
import com.mnaggarse.kotoby.core.database.dao.BookmarkDao
import com.mnaggarse.kotoby.core.database.dao.CollectionDao
import com.mnaggarse.kotoby.core.database.entity.BookCollectionCrossRef
import com.mnaggarse.kotoby.core.database.entity.BookEntity
import com.mnaggarse.kotoby.core.database.entity.BookmarkEntity
import com.mnaggarse.kotoby.core.database.entity.CollectionEntity
import com.mnaggarse.kotoby.core.database.entity.toDomain
import com.mnaggarse.kotoby.core.model.Book
import com.mnaggarse.kotoby.core.model.BookCollection
import com.mnaggarse.kotoby.core.model.Bookmark
import com.mnaggarse.kotoby.core.model.CropSettings
import com.mnaggarse.kotoby.core.model.PageScrollMode
import com.mnaggarse.kotoby.core.model.ReaderThemeConfig
import com.mnaggarse.kotoby.core.model.ReadingDirection
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import javax.inject.Inject
import javax.inject.Singleton

interface LibraryRepository {
    fun observeBooks(): Flow<List<Book>>
    fun observeBook(bookId: Long): Flow<Book?>
    fun observeCollections(): Flow<List<BookCollection>>
    fun observeBookmarks(bookId: Long): Flow<List<Bookmark>>
    suspend fun getBookById(bookId: Long): Book?
    suspend fun getBookByUri(uri: String): Book?
    suspend fun upsertBook(
        uri: String,
        title: String,
        author: String,
        pageCount: Int,
        coverPath: String?,
        fileSizeBytes: Long,
    ): Long
    suspend fun updateProgress(bookId: Long, pageIndex: Int)
    suspend fun updateCoverPath(bookId: Long, coverPath: String?)
    suspend fun toggleFavorite(bookId: Long, favorite: Boolean)
    suspend fun renameBook(bookId: Long, newTitle: String)
    suspend fun updatePagingPrefs(bookId: Long, scrollMode: PageScrollMode?, direction: ReadingDirection?)
    suspend fun updateCropPrefs(bookId: Long, crop: CropSettings)
    suspend fun updateColorPrefs(bookId: Long, config: ReaderThemeConfig)
    suspend fun removeBook(bookId: Long, revokePermission: Boolean = true)
    suspend fun pruneMissingBooks(): Int
    suspend fun createCollection(name: String): Long
    suspend fun deleteCollection(collectionId: Long)
    suspend fun setBookInCollection(bookId: Long, collectionId: Long, included: Boolean)
    suspend fun toggleBookmark(bookId: Long, pageIndex: Int, label: String): Boolean
    suspend fun deleteBookmark(bookmarkId: Long)
}

@Singleton
class RoomLibraryRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val bookDao: BookDao,
    private val collectionDao: CollectionDao,
    private val bookmarkDao: BookmarkDao,
) : LibraryRepository {

    override fun observeBooks(): Flow<List<Book>> =
        combine(bookDao.observeAllBooks(), collectionDao.observeAllCrossRefs()) { books, refs ->
            val grouped = refs.groupBy({ it.bookId }, { it.collectionId })
            books.map { it.toDomain(grouped[it.id].orEmpty()) }
        }

    override fun observeBook(bookId: Long): Flow<Book?> =
        combine(bookDao.observeBook(bookId), collectionDao.observeAllCrossRefs()) { entity, refs ->
            entity?.toDomain(refs.filter { it.bookId == bookId }.map { it.collectionId })
        }

    override fun observeCollections(): Flow<List<BookCollection>> =
        combine(collectionDao.observeCollections(), collectionDao.observeAllCrossRefs()) { cols, refs ->
            val counts = refs.groupingBy { it.collectionId }.eachCount()
            cols.map { it.toDomain(counts[it.id] ?: 0) }
        }

    override fun observeBookmarks(bookId: Long): Flow<List<Bookmark>> =
        bookmarkDao.observeBookmarksForBook(bookId).map { list -> list.map { it.toDomain() } }

    override suspend fun getBookById(bookId: Long): Book? =
        bookDao.getBookById(bookId)?.toDomain()

    override suspend fun getBookByUri(uri: String): Book? =
        bookDao.getBookByUri(uri)?.toDomain()

    override suspend fun upsertBook(
        uri: String,
        title: String,
        author: String,
        pageCount: Int,
        coverPath: String?,
        fileSizeBytes: Long,
    ): Long = withContext(Dispatchers.IO) {
        val existing = bookDao.getBookByUri(uri)
        if (existing != null) {
            bookDao.updateMetadata(existing.id, pageCount, title.ifBlank { existing.title }, author, coverPath ?: existing.coverPath)
            existing.id
        } else {
            val entity = BookEntity(
                uri = uri,
                title = title.ifBlank { "Untitled PDF" },
                author = author,
                pageCount = pageCount,
                coverPath = coverPath,
                fileSizeBytes = fileSizeBytes,
                addedAtEpochMs = System.currentTimeMillis(),
            )
            bookDao.insertBook(entity)
        }
    }

    override suspend fun updateProgress(bookId: Long, pageIndex: Int) {
        bookDao.updateProgress(bookId, pageIndex.coerceAtLeast(0), System.currentTimeMillis())
    }

    override suspend fun updateCoverPath(bookId: Long, coverPath: String?) {
        bookDao.updateCoverPath(bookId, coverPath)
    }

    override suspend fun toggleFavorite(bookId: Long, favorite: Boolean) {
        bookDao.updateFavorite(bookId, favorite)
    }

    override suspend fun renameBook(bookId: Long, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isNotEmpty()) bookDao.renameBook(bookId, clean)
    }

    override suspend fun updatePagingPrefs(
        bookId: Long,
        scrollMode: PageScrollMode?,
        direction: ReadingDirection?,
    ) {
        bookDao.updatePagingPrefs(bookId, scrollMode?.name, direction?.name)
    }

    override suspend fun updateCropPrefs(bookId: Long, crop: CropSettings) {
        bookDao.updateCropPrefs(
            bookId = bookId,
            autoCrop = crop.autoCrop,
            left = crop.left.coerceIn(0f, 0.42f),
            top = crop.top.coerceIn(0f, 0.42f),
            right = crop.right.coerceIn(0f, 0.42f),
            bottom = crop.bottom.coerceIn(0f, 0.42f),
        )
    }

    override suspend fun updateColorPrefs(bookId: Long, config: ReaderThemeConfig) {
        bookDao.updateColorPrefs(
            bookId = bookId,
            colorMode = config.colorMode.name,
            invertImages = config.invertImages,
            fg = config.customFontRgb,
            bg = config.customBgRgb,
        )
    }

    override suspend fun removeBook(bookId: Long, revokePermission: Boolean) = withContext(Dispatchers.IO) {
        val entity = bookDao.getBookById(bookId) ?: return@withContext
        entity.coverPath?.let { path ->
            runCatching { File(path).delete() }
        }
        if (revokePermission) {
            runCatching {
                val uri = Uri.parse(entity.uri)
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.releasePersistableUriPermission(uri, flags)
            }
        }
        bookDao.deleteBookById(bookId)
    }

    /**
     * Checks each stored book URI and automatically removes entries whose original PDF
     * definitively no longer exists in storage (cleaning up cached covers too).
     */
    override suspend fun pruneMissingBooks(): Int = withContext(Dispatchers.IO) {
        var removed = 0
        val allBooks = bookDao.getAllBooksOnce()
        for (book in allBooks) {
            val missing = isDefinitivelyMissing(Uri.parse(book.uri))
            if (missing) {
                removeBook(book.id, revokePermission = true)
                removed++
            }
        }
        removed
    }

    private fun isDefinitivelyMissing(uri: Uri): Boolean {
        return try {
            when (uri.scheme) {
                "file" -> {
                    val path = uri.path ?: return true
                    !File(path).exists()
                }
                "content" -> {
                    if (DocumentsContract.isDocumentUri(context, uri)) {
                        val doc = DocumentFile.fromSingleUri(context, uri)
                        if (doc == null || !doc.exists()) return true
                    }
                    // Verify stream can still be opened.
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { false } ?: true
                }
                else -> false
            }
        } catch (_: FileNotFoundException) {
            true
        } catch (_: SecurityException) {
            true
        } catch (_: IllegalArgumentException) {
            true
        } catch (_: Exception) {
            // Avoid deleting books on transient I/O errors or temporarily unmounted storage.
            false
        }
    }

    override suspend fun createCollection(name: String): Long {
        val clean = name.trim()
        if (clean.isEmpty()) return -1L
        return collectionDao.insertCollection(
            CollectionEntity(name = clean, createdAtEpochMs = System.currentTimeMillis()),
        )
    }

    override suspend fun deleteCollection(collectionId: Long) {
        collectionDao.deleteCollection(collectionId)
    }

    override suspend fun setBookInCollection(bookId: Long, collectionId: Long, included: Boolean) {
        if (included) {
            collectionDao.addBookToCollection(BookCollectionCrossRef(bookId, collectionId))
        } else {
            collectionDao.removeBookFromCollection(bookId, collectionId)
        }
    }

    override suspend fun toggleBookmark(bookId: Long, pageIndex: Int, label: String): Boolean {
        val existing = bookmarkDao.getBookmark(bookId, pageIndex)
        return if (existing != null) {
            bookmarkDao.deleteBookmarkById(existing.id)
            false
        } else {
            bookmarkDao.insertBookmark(
                BookmarkEntity(
                    bookId = bookId,
                    pageIndex = pageIndex,
                    label = label,
                    createdAtEpochMs = System.currentTimeMillis(),
                ),
            )
            true
        }
    }

    override suspend fun deleteBookmark(bookmarkId: Long) {
        bookmarkDao.deleteBookmarkById(bookmarkId)
    }
}
