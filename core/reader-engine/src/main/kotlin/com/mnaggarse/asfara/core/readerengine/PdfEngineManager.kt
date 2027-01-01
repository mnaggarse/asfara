package com.mnaggarse.asfara.core.readerengine

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import com.mnaggarse.asfara.core.readerengine.ipc.EraPdfProcess
import com.mnaggarse.asfara.core.readerengine.ipc.StProtocol
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class ExtractedBookInfo(
    val title: String,
    val author: String,
    val pageCount: Int,
    val coverPath: String?,
    val fileSizeBytes: Long,
)

sealed interface OpenSessionResult {
    data class Success(val session: PdfDocumentSession) : OpenSessionResult
    data object NeedsPassword : OpenSessionResult
    data object WrongPassword : OpenSessionResult
    data object FileMissing : OpenSessionResult
    data object PermissionDenied : OpenSessionResult
    data class Error(val message: String) : OpenSessionResult
}

@Singleton
class PdfEngineManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val coversDir: File get() = File(context.filesDir, "covers").apply { mkdirs() }
    private val sessionsDir: File get() = File(context.cacheDir, "sessions").apply { mkdirs() }
    private val ipcDir: File get() = File(context.cacheDir, "ipc").apply { mkdirs() }

    /**
     * Extracts metadata, page count, and page-0 cover JPEG for library import using an isolated
     * `erapdf` subprocess. Falls back cleanly to filename metadata if the PDF is password-protected.
     */
    suspend fun extractBookInfo(uri: Uri): ExtractedBookInfo = withContext(Dispatchers.IO) {
        val (displayName, fileSize) = queryDisplayNameAndSize(uri)
        val cleanFilenameTitle = displayName
            .removeSuffix(".pdf")
            .removeSuffix(".PDF")
            .replace('_', ' ')
            .trim()
            .ifBlank { "Untitled PDF" }

        val hash = sha256Short(uri.toString())
        val coverFile = File(coversDir, "cover_$hash.jpg")
        val proc = EraPdfProcess(context)
        try {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                ?: return@withContext ExtractedBookInfo(cleanFilenameTitle, "", 0, null, fileSize)

            pfd.use { fd ->
                proc.start()
                val openRes = proc.openWithFd(fd, "")
                if (openRes.result != StProtocol.RES_OK) {
                    return@withContext ExtractedBookInfo(cleanFilenameTitle, "", 0, null, fileSize)
                }
                val pageCount = (openRes.items.firstOrNull() as? StProtocol.DataItem.IntItem)?.value ?: 0
                val metaRes = proc.sendCommand(StProtocol.CMD_REQ_PDF_META)
                val metaTitle = metaRes.items.getOrNull(0)?.asCString().orEmpty().trim()
                val metaAuthor = metaRes.items.getOrNull(1)?.asCString().orEmpty().trim()

                // Render page 0 cover thumbnail
                val coverPath = runCatching {
                    val info = proc.sendCommand(
                        StProtocol.CMD_REQ_PAGE_INFO,
                        listOf(StProtocol.DataItem.IntItem(0)),
                    )
                    val arr = info.items.firstOrNull()?.asFloatArray()
                    val pw = if (arr != null && arr.size >= 2 && arr[0] > 0f) arr[0] else 595f
                    val ph = if (arr != null && arr.size >= 2 && arr[1] > 0f) arr[1] else 842f
                    proc.sendCommand(
                        StProtocol.CMD_REQ_PAGE,
                        listOf(StProtocol.DataItem.IntItem(0), StProtocol.DataItem.IntItem(1)),
                    )
                    val w = 360
                    val h = (w * (ph / pw)).toInt().coerceIn(240, 640)
                    val matrix = floatArrayOf(w / pw, 0f, 0f, h / ph, 0f, 0f)
                    val renderRes = proc.sendCommand(
                        StProtocol.CMD_REQ_PAGE_RENDER,
                        listOf(
                            StProtocol.DataItem.IntItem(0),
                            StProtocol.DataItem.IntItem(w),
                            StProtocol.DataItem.IntItem(h),
                            StProtocol.DataItem.floatArray(matrix),
                            StProtocol.DataItem.IntItem(1),
                        ),
                    )
                    val bytes = (renderRes.items.firstOrNull() as? StProtocol.DataItem.BytesItem)?.bytes
                    if (renderRes.result == StProtocol.RES_OK && bytes != null && bytes.size == w * h * 4) {
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(bytes))
                        FileOutputStream(coverFile).use { os ->
                            bmp.compress(Bitmap.CompressFormat.JPEG, 84, os)
                        }
                        bmp.recycle()
                        coverFile.absolutePath
                    } else {
                        null
                    }
                }.getOrNull()

                ExtractedBookInfo(
                    title = metaTitle.ifBlank { cleanFilenameTitle },
                    author = metaAuthor,
                    pageCount = pageCount,
                    coverPath = coverPath,
                    fileSizeBytes = fileSize,
                )
            }
        } catch (_: Throwable) {
            ExtractedBookInfo(cleanFilenameTitle, "", 0, null, fileSize)
        } finally {
            runCatching { proc.close() }
        }
    }

    suspend fun openSession(uri: Uri, password: CharArray? = null): OpenSessionResult = withContext(Dispatchers.IO) {
        val directPfd = try {
            context.contentResolver.openFileDescriptor(uri, "r")
        } catch (_: FileNotFoundException) {
            return@withContext OpenSessionResult.FileMissing
        } catch (_: SecurityException) {
            return@withContext OpenSessionResult.PermissionDenied
        } catch (_: Exception) {
            null
        }
        val canUseDirectFd = directPfd?.use { pfd ->
            runCatching {
                val st = Os.fstat(pfd.fileDescriptor)
                OsConstants.S_ISREG(st.st_mode) && st.st_size > 0L
            }.getOrDefault(false)
        } == true

        if (canUseDirectFd) {
            val directSession = PdfDocumentSession(
                context = context,
                sourceUri = uri,
                workingFile = null,
                passwordChars = password?.copyOf(),
            )
            when (val err = directSession.openInitial()) {
                null -> return@withContext OpenSessionResult.Success(directSession)
                OpenError.NeedsPassword -> {
                    directSession.close()
                    return@withContext OpenSessionResult.NeedsPassword
                }
                OpenError.WrongPassword -> {
                    directSession.close()
                    return@withContext OpenSessionResult.WrongPassword
                }
                is OpenError.Failed -> {
                    directSession.close()
                    // Fall back to private working copy if direct SAF FD fails inside erapdf.
                }
            }
        }

        val workFile = File(sessionsDir, "work_${sha256Short(uri.toString())}_${System.nanoTime()}.pdf")
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return@withContext OpenSessionResult.FileMissing
            input.use { stream ->
                FileOutputStream(workFile).use { out -> stream.copyTo(out, bufferSize = 64 * 1024) }
            }
            if (!workFile.exists() || workFile.length() == 0L) {
                workFile.delete()
                return@withContext OpenSessionResult.FileMissing
            }
        } catch (_: FileNotFoundException) {
            workFile.delete()
            return@withContext OpenSessionResult.FileMissing
        } catch (_: SecurityException) {
            workFile.delete()
            return@withContext OpenSessionResult.PermissionDenied
        } catch (e: Exception) {
            workFile.delete()
            return@withContext OpenSessionResult.Error(e.message ?: "Failed to read PDF")
        }

        val session = PdfDocumentSession(
            context = context,
            sourceUri = uri,
            workingFile = workFile,
            passwordChars = password?.copyOf(),
        )
        when (val err = session.openInitial()) {
            null -> OpenSessionResult.Success(session)
            OpenError.NeedsPassword -> {
                session.close()
                OpenSessionResult.NeedsPassword
            }
            OpenError.WrongPassword -> {
                session.close()
                OpenSessionResult.WrongPassword
            }
            is OpenError.Failed -> {
                session.close()
                OpenSessionResult.Error(err.message)
            }
        }
    }

    /**
     * Writes an updated cover JPEG to a new versioned filename so Compose thumbnail loaders
     * immediately pick up the fresh image, and cleans up the previous cover file if inside [coversDir].
     */
    suspend fun saveCoverBitmap(
        uri: Uri,
        bitmap: Bitmap,
        oldCoverPath: String?,
    ): String? = withContext(Dispatchers.IO) {
        val hash = sha256Short(uri.toString())
        val newFile = File(coversDir, "cover_${hash}_${System.currentTimeMillis()}.jpg")
        try {
            FileOutputStream(newFile).use { os ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 84, os)
            }
            if (!oldCoverPath.isNullOrBlank()) {
                runCatching {
                    val oldFile = File(oldCoverPath)
                    if (oldFile.exists() &&
                        oldFile.canonicalPath != newFile.canonicalPath &&
                        oldFile.parentFile?.canonicalPath == coversDir.canonicalPath
                    ) {
                        oldFile.delete()
                    }
                }
            }
            newFile.absolutePath
        } catch (_: Throwable) {
            runCatching { newFile.delete() }
            null
        }
    }

    fun getCacheSizeBytes(): Long = dirSize(sessionsDir) + dirSize(ipcDir)

    suspend fun clearTemporaryCache(): Long = withContext(Dispatchers.IO) {
        val freed = dirSize(sessionsDir) + dirSize(ipcDir)
        sessionsDir.listFiles()?.forEach { runCatching { it.delete() } }
        ipcDir.listFiles()?.forEach { runCatching { it.delete() } }
        freed
    }

    private fun queryDisplayNameAndSize(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "Book.pdf"
        var size = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun sha256Short(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
