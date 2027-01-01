package com.mnaggarse.asfara.core.database.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import com.mnaggarse.asfara.core.database.AsfaraDatabase
import com.mnaggarse.asfara.core.database.dao.BookDao
import com.mnaggarse.asfara.core.database.dao.BookmarkDao
import com.mnaggarse.asfara.core.database.dao.CollectionDao
import com.mnaggarse.asfara.core.database.entity.BookCollectionCrossRef
import com.mnaggarse.asfara.core.database.entity.BookEntity
import com.mnaggarse.asfara.core.database.entity.BookmarkEntity
import com.mnaggarse.asfara.core.database.entity.CollectionEntity
import com.mnaggarse.asfara.core.database.entity.toDomain
import com.mnaggarse.asfara.core.model.Book
import com.mnaggarse.asfara.core.model.BookCollection
import com.mnaggarse.asfara.core.model.Bookmark
import com.mnaggarse.asfara.core.model.CropSettings
import com.mnaggarse.asfara.core.model.PageScrollMode
import com.mnaggarse.asfara.core.model.ReaderThemeConfig
import com.mnaggarse.asfara.core.model.ReadingDirection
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
    suspend fun updateProgress(
        bookId: Long,
        pageIndex: Int,
        scrollAnchorPage: Int = pageIndex,
        scrollOffsetFraction: Float = 0f,
    )
    suspend fun updateCoverPath(bookId: Long, coverPath: String?)
    suspend fun renameBook(bookId: Long, newTitle: String)
    suspend fun updatePagingPrefs(bookId: Long, scrollMode: PageScrollMode?, direction: ReadingDirection?)
    suspend fun updateCropPrefs(bookId: Long, crop: CropSettings)
    suspend fun updateColorPrefs(bookId: Long, config: ReaderThemeConfig)
    suspend fun removeBook(bookId: Long, revokePermission: Boolean = true)
    suspend fun removeBooks(bookIds: Collection<Long>, revokePermission: Boolean = true)
    suspend fun pruneMissingBooks(): Int
    suspend fun createCollection(name: String): Long
    suspend fun deleteCollection(collectionId: Long)
    suspend fun setBookInCollection(bookId: Long, collectionId: Long, included: Boolean)
    suspend fun setBooksInCollection(bookIds: Collection<Long>, collectionId: Long, included: Boolean)
    suspend fun toggleBookmark(bookId: Long, pageIndex: Int, label: String): Boolean
    suspend fun deleteBookmark(bookmarkId: Long)
}

@Singleton
class RoomLibraryRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: AsfaraDatabase,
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
        combine(bookDao.observeBook(bookId), collectionDao.observeCollectionIdsForBook(bookId)) { entity, colIds ->
            entity?.toDomain(colIds)
        }

    override fun observeCollections(): Flow<List<BookCollection>> =
        combine(collectionDao.observeCollections(), collectionDao.observeAllCrossRefs()) { cols, refs ->
            val counts = refs.groupingBy { it.collectionId }.eachCount()
            cols.map { it.toDomain(counts[it.id] ?: 0) }
        }

    override fun observeBookmarks(bookId: Long): Flow<List<Bookmark>> =
        bookmarkDao.observeBookmarksForBook(bookId).map { list -> list.map { it.toDomain() } }

    override suspend fun getBookById(bookId: Long): Book? =
        bookDao.getBookById(bookId)?.let { it.toDomain(collectionDao.getCollectionIdsForBook(it.id)) }

    override suspend fun getBookByUri(uri: String): Book? =
        bookDao.getBookByUri(uri)?.let { it.toDomain(collectionDao.getCollectionIdsForBook(it.id)) }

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
            val resolvedCover = coverPath ?: existing.coverPath
            if (coverPath != null && existing.coverPath != null && existing.coverPath != coverPath) {
                deleteCoverIfOwned(existing.coverPath)
            }
            // Preserve a custom renamed title when re-importing an existing book.
            val resolvedTitle = existing.title.ifBlank { title.ifBlank { "Untitled PDF" } }
            bookDao.updateMetadata(
                bookId = existing.id,
                pageCount = if (pageCount > 0) pageCount else existing.pageCount,
                title = resolvedTitle,
                author = author.ifBlank { existing.author },
                coverPath = resolvedCover,
            )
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
            val insertedId = bookDao.insertBook(entity)
            if (insertedId > 0L) insertedId else bookDao.getBookByUri(uri)?.id ?: -1L
        }
    }

    override suspend fun updateProgress(
        bookId: Long,
        pageIndex: Int,
        scrollAnchorPage: Int,
        scrollOffsetFraction: Float,
    ) {
        bookDao.updateProgress(
            bookId = bookId,
            page = pageIndex.coerceAtLeast(0),
            scrollAnchorPage = scrollAnchorPage.coerceAtLeast(0),
            scrollOffsetFraction = scrollOffsetFraction.coerceIn(0f, 1f),
            timestamp = System.currentTimeMillis(),
        )
    }

    override suspend fun updateCoverPath(bookId: Long, coverPath: String?) = withContext(Dispatchers.IO) {
        val oldPath = bookDao.getBookById(bookId)?.coverPath
        bookDao.updateCoverPath(bookId, coverPath)
        if (oldPath != null && oldPath != coverPath) {
            deleteCoverIfOwned(oldPath)
        }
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
        bookDao.deleteBookById(bookId)
        deleteCoverIfOwned(entity.coverPath)
        if (revokePermission) {
            releaseBookUriPermission(entity.uri)
        }
    }

    override suspend fun removeBooks(bookIds: Collection<Long>, revokePermission: Boolean) = withContext(Dispatchers.IO) {
        val ids = bookIds.distinct()
        if (ids.isEmpty()) return@withContext
        val chunks = ids.chunked(SQL_IN_CLAUSE_CHUNK_SIZE)
        val entities = buildList {
            for (chunk in chunks) {
                addAll(bookDao.getBooksByIds(chunk))
            }
        }
        if (entities.isEmpty()) return@withContext
        database.withTransaction {
            for (chunk in chunks) {
                bookDao.deleteBooksByIds(chunk)
            }
        }
        for (entity in entities) {
            deleteCoverIfOwned(entity.coverPath)
            if (revokePermission) {
                releaseBookUriPermission(entity.uri)
            }
        }
    }

    private fun releaseBookUriPermission(uriString: String) {
        val uri = Uri.parse(uriString)
        val both = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.releasePersistableUriPermission(uri, both)
        }.onFailure {
            runCatching { context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            runCatching { context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        }
    }

    private fun deleteCoverIfOwned(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val coversDir = File(context.filesDir, "covers")
            val file = File(path)
            if (file.exists() && file.parentFile?.canonicalPath == coversDir.canonicalPath) {
                file.delete()
            }
        }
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
                        return doc == null || !doc.exists()
                    }
                    // Verify stream can still be opened for non-document content URIs.
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { false } ?: true
                }
                else -> false
            }
        } catch (_: FileNotFoundException) {
            true
        } catch (_: SecurityException) {
            // Do not delete books when URI grants are temporarily revoked or non-persistable.
            false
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

    override suspend fun setBooksInCollection(bookIds: Collection<Long>, collectionId: Long, included: Boolean) {
        val ids = bookIds.distinct()
        if (ids.isEmpty()) return
        val chunks = ids.chunked(SQL_IN_CLAUSE_CHUNK_SIZE)
        database.withTransaction {
            if (included) {
                for (chunk in chunks) {
                    collectionDao.addBooksToCollection(chunk.map { BookCollectionCrossRef(it, collectionId) })
                }
            } else {
                for (chunk in chunks) {
                    collectionDao.removeBooksFromCollection(chunk, collectionId)
                }
            }
        }
    }

    override suspend fun toggleBookmark(bookId: Long, pageIndex: Int, label: String): Boolean =
        database.withTransaction {
            val existing = bookmarkDao.getBookmark(bookId, pageIndex)
            if (existing != null) {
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

    private companion object {
        const val SQL_IN_CLAUSE_CHUNK_SIZE = 500
    }
}
