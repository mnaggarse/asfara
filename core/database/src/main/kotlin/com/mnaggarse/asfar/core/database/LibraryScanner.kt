package com.mnaggarse.asfar.core.database

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.mnaggarse.asfar.core.database.repository.DiscoveredBookFile
import com.mnaggarse.asfar.core.database.repository.LibraryRepository
import com.mnaggarse.asfar.core.database.repository.LibrarySyncResult
import com.mnaggarse.asfar.core.model.LibrarySourceMode
import com.mnaggarse.asfar.core.model.cleanPdfTitleFromFilename
import com.mnaggarse.asfar.core.model.formatTreeUriLabel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

object LibraryStoragePermissions {
    fun hasAllFilesAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }

    fun hasPersistedFolderReadAccess(context: Context, treeUriString: String?): Boolean {
        if (treeUriString.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return false
        val hasPersistedGrant = context.contentResolver.persistedUriPermissions.any { perm ->
            perm.uri == uri && perm.isReadPermission
        }
        if (!hasPersistedGrant) return false
        return runCatching {
            val doc = DocumentFile.fromTreeUri(context, uri)
            doc != null && doc.exists() && doc.canRead()
        }.getOrDefault(false)
    }

    fun formatFolderDisplayName(context: Context, treeUriString: String?): String? {
        if (treeUriString.isNullOrBlank()) return null
        formatTreeUriLabel(treeUriString)?.let { return it }
        return runCatching {
            val uri = Uri.parse(treeUriString)
            DocumentFile.fromTreeUri(context, uri)?.name ?: uri.lastPathSegment
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}

@Singleton
class LibraryScanner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val libraryRepository: LibraryRepository,
) {
    private val scanMutex = Mutex()
    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    @Volatile private var lastScanKey: String? = null
    @Volatile private var lastScanElapsedMs: Long = 0L

    suspend fun syncSource(
        mode: LibrarySourceMode,
        folderUri: String?,
        force: Boolean = false,
    ): LibrarySyncResult = when (mode) {
        LibrarySourceMode.MANUAL -> LibrarySyncResult(discoveredCount = 0, newlyAddedCount = 0)
        LibrarySourceMode.FOLDER -> syncFolder(folderUri, force = force)
        LibrarySourceMode.ALL_FILES -> syncAllFiles(force = force)
    }

    suspend fun syncFolder(
        treeUriString: String?,
        force: Boolean = true,
    ): LibrarySyncResult {
        val cleanUri = treeUriString?.trim()?.takeIf { it.isNotEmpty() }
            ?: return LibrarySyncResult(0, 0, permissionMissing = true)
        val scanKey = "FOLDER:$cleanUri"
        return scanMutex.withLock {
            if (!force && shouldSkipScan(scanKey)) {
                return@withLock LibrarySyncResult(0, 0)
            }
            if (!LibraryStoragePermissions.hasPersistedFolderReadAccess(context, cleanUri)) {
                return@withLock LibrarySyncResult(0, 0, permissionMissing = true)
            }
            _isScanning.value = true
            try {
                val discovered = withContext(Dispatchers.IO) {
                    scanSafFolderRecursively(Uri.parse(cleanUri))
                }
                val result = libraryRepository.syncDiscoveredBooks(
                    mode = LibrarySourceMode.FOLDER,
                    folderUri = cleanUri,
                    discovered = discovered,
                    canReadFilePaths = LibraryStoragePermissions.hasAllFilesAccess(context),
                )
                lastScanKey = scanKey
                lastScanElapsedMs = SystemClock.elapsedRealtime()
                result
            } finally {
                _isScanning.value = false
            }
        }
    }

    suspend fun syncAllFiles(force: Boolean = true): LibrarySyncResult {
        val scanKey = "ALL_FILES"
        return scanMutex.withLock {
            if (!force && shouldSkipScan(scanKey)) {
                return@withLock LibrarySyncResult(0, 0)
            }
            if (!LibraryStoragePermissions.hasAllFilesAccess(context)) {
                return@withLock LibrarySyncResult(0, 0, permissionMissing = true)
            }
            _isScanning.value = true
            try {
                val discovered = withContext(Dispatchers.IO) {
                    scanAllDevicePdfs()
                }
                val result = libraryRepository.syncDiscoveredBooks(
                    mode = LibrarySourceMode.ALL_FILES,
                    folderUri = null,
                    discovered = discovered,
                    canReadFilePaths = true,
                )
                lastScanKey = scanKey
                lastScanElapsedMs = SystemClock.elapsedRealtime()
                result
            } finally {
                _isScanning.value = false
            }
        }
    }

    private fun shouldSkipScan(scanKey: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        return lastScanKey == scanKey && lastScanElapsedMs > 0L && (now - lastScanElapsedMs) < SCAN_COOLDOWN_MS
    }

    private fun scanSafFolderRecursively(treeUri: Uri): List<DiscoveredBookFile> {
        val results = ArrayList<DiscoveredBookFile>()
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return results
        val queue = ArrayDeque<String>()
        val visitedDirs = HashSet<String>()
        queue.add(rootDocId)
        visitedDirs.add(rootDocId)

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        while (queue.isNotEmpty()) {
            val parentDocId = queue.removeFirst()
            val childrenUri = runCatching {
                DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            }.getOrNull() ?: continue

            runCatching {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        if (idIdx < 0 || cursor.isNull(idIdx)) continue
                        val childDocId = cursor.getString(idIdx)
                        val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else ""
                        val mime = if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) cursor.getString(mimeIdx) else ""
                        val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                        val modified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (visitedDirs.add(childDocId)) {
                                queue.add(childDocId)
                            }
                        } else if (
                            mime.equals(PDF_MIME_TYPE, ignoreCase = true) ||
                            name.endsWith(".pdf", ignoreCase = true)
                        ) {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childDocId)
                            results.add(
                                DiscoveredBookFile(
                                    uri = docUri.toString(),
                                    title = cleanPdfTitleFromFilename(name),
                                    fileSizeBytes = size.coerceAtLeast(0L),
                                    lastModifiedMs = modified.coerceAtLeast(0L),
                                ),
                            )
                        }
                    }
                }
            }
        }
        return results
    }

    private fun scanAllDevicePdfs(): List<DiscoveredBookFile> {
        val results = ArrayList<DiscoveredBookFile>()
        val roots = resolveStorageRoots()
        val visitedDirs = HashSet<String>()
        val seenFiles = HashSet<String>()
        val queue = ArrayDeque<File>()

        for (root in roots) {
            val canonical = runCatching { root.canonicalPath }.getOrNull() ?: continue
            if (visitedDirs.add(canonical)) {
                queue.add(root)
            }
        }

        while (queue.isNotEmpty()) {
            val dir = queue.removeFirst()
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (entry in children) {
                val name = entry.name
                if (name.startsWith(".")) continue
                if (entry.isDirectory) {
                    if (isExcludedSystemDir(entry)) continue
                    val canonical = runCatching { entry.canonicalPath }.getOrNull() ?: continue
                    if (visitedDirs.add(canonical)) {
                        queue.add(entry)
                    }
                } else if (entry.isFile && name.endsWith(".pdf", ignoreCase = true)) {
                    val length = entry.length()
                    if (length <= 0L) continue
                    val canonical = runCatching { entry.canonicalPath }.getOrNull() ?: entry.absolutePath
                    if (!seenFiles.add(canonical)) continue
                    results.add(
                        DiscoveredBookFile(
                            uri = Uri.fromFile(entry).toString(),
                            title = cleanPdfTitleFromFilename(name),
                            fileSizeBytes = length,
                            lastModifiedMs = entry.lastModified().coerceAtLeast(0L),
                        ),
                    )
                }
            }
        }
        return results
    }

    private fun resolveStorageRoots(): List<File> {
        val roots = ArrayList<File>()
        val seen = HashSet<String>()
        fun addIfReadable(dir: File?) {
            if (dir == null || !dir.exists() || !dir.isDirectory || !dir.canRead()) return
            val canonical = runCatching { dir.canonicalPath }.getOrNull() ?: return
            if (seen.add(canonical)) roots.add(dir)
        }

        @Suppress("DEPRECATION")
        addIfReadable(Environment.getExternalStorageDirectory())

        runCatching {
            context.getExternalFilesDirs(null).filterNotNull().forEach { appDir ->
                val path = appDir.absolutePath
                val marker = "/Android/data/"
                val idx = path.indexOf(marker)
                if (idx > 0) {
                    addIfReadable(File(path.substring(0, idx)))
                }
            }
        }
        return roots
    }

    private fun isExcludedSystemDir(dir: File): Boolean {
        val name = dir.name
        if (!name.equals("data", ignoreCase = true) && !name.equals("obb", ignoreCase = true)) {
            return false
        }
        return dir.parentFile?.name.equals("Android", ignoreCase = true)
    }

    private companion object {
        const val PDF_MIME_TYPE = "application/pdf"
        const val SCAN_COOLDOWN_MS = 30_000L
    }
}
