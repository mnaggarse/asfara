package com.mnaggarse.asfar.core.model

import kotlinx.serialization.Serializable

/**
 * Controls which books appear in the library shelf.
 * Manually added books ([Book.isManual]) are always kept visible across all modes.
 */
@Serializable
enum class LibrarySourceMode {
    MANUAL,
    FOLDER,
    ALL_FILES,
}

/**
 * Visibility rule shared by Library and Collections so hidden discovered books from inactive
 * modes never leak into visible shelves or collection counts.
 */
fun isBookVisibleInMode(
    book: Book,
    mode: LibrarySourceMode,
    activeFolderUri: String?,
): Boolean {
    if (book.isManual) return true
    return when (mode) {
        LibrarySourceMode.MANUAL -> false
        LibrarySourceMode.FOLDER -> !activeFolderUri.isNullOrBlank() && book.sourceFolderUri == activeFolderUri
        LibrarySourceMode.ALL_FILES -> book.inAllFiles
    }
}

/**
 * Builds a canonical deduplication key so the same PDF referenced via `file://`,
 * `ACTION_OPEN_DOCUMENT`, or `ACTION_OPEN_DOCUMENT_TREE` maps to one library entry.
 */
fun canonicalBookKey(uriString: String): String {
    val trimmed = uriString.trim()
    if (trimmed.isEmpty()) return ""

    if (trimmed.startsWith("file://", ignoreCase = true)) {
        val rawPath = trimmed.substringAfter("://")
            .substringBefore('?')
            .substringBefore('#')
        val decoded = percentDecode(rawPath)
        return canonicalPathToKey(decoded)
    }

    if (trimmed.startsWith("content://com.android.externalstorage.documents/", ignoreCase = true)) {
        val afterHost = trimmed.substringAfter("com.android.externalstorage.documents/")
            .substringBefore('?')
            .substringBefore('#')
        val docSegment = when {
            "/document/" in afterHost -> afterHost.substringAfter("/document/")
            afterHost.startsWith("document/") -> afterHost.removePrefix("document/")
            else -> null
        }
        if (docSegment != null) {
            val decodedDocId = percentDecode(docSegment).trim('/')
            val colonIdx = decodedDocId.indexOf(':')
            if (colonIdx > 0) {
                val vol = decodedDocId.substring(0, colonIdx).lowercase()
                val rel = decodedDocId.substring(colonIdx + 1).trim('/').lowercase()
                return "$vol:$rel"
            }
            return decodedDocId.lowercase()
        }
    }

    return trimmed
}

/**
 * Cleans a PDF filename into a readable default book title.
 */
fun cleanPdfTitleFromFilename(displayName: String): String =
    displayName
        .removeSuffix(".pdf")
        .removeSuffix(".PDF")
        .replace('_', ' ')
        .trim()
        .ifBlank { "Untitled PDF" }

/**
 * Formats a SAF tree URI into a human-readable folder path label when possible.
 */
fun formatTreeUriLabel(uriString: String): String? {
    val trimmed = uriString.trim()
    if (trimmed.isEmpty()) return null
    if (!trimmed.startsWith("content://com.android.externalstorage.documents/", ignoreCase = true)) {
        return null
    }
    val afterHost = trimmed.substringAfter("com.android.externalstorage.documents/")
        .substringBefore('?')
        .substringBefore('#')
    val treeSegment = when {
        afterHost.startsWith("tree/") -> afterHost.removePrefix("tree/").substringBefore("/document/")
        else -> return null
    }
    val decoded = percentDecode(treeSegment).trim('/')
    val colonIdx = decoded.indexOf(':')
    if (colonIdx < 0) return decoded.ifBlank { null }
    val volume = decoded.substring(0, colonIdx)
    val relPath = decoded.substring(colonIdx + 1).trim('/')
    return when {
        volume.equals("primary", ignoreCase = true) && relPath.isEmpty() -> "Internal storage"
        volume.equals("primary", ignoreCase = true) -> relPath
        relPath.isEmpty() -> volume
        else -> "$volume/$relPath"
    }
}

private fun canonicalPathToKey(path: String): String {
    val normalized = path.replace('\\', '/')
    val lower = normalized.lowercase()
    val primaryPrefixes = listOf(
        "/storage/emulated/0/",
        "/storage/self/primary/",
        "/sdcard/",
        "/mnt/sdcard/",
    )
    for (prefix in primaryPrefixes) {
        if (lower.startsWith(prefix)) {
            return "primary:${lower.removePrefix(prefix).trim('/')}"
        }
    }
    if (lower.startsWith("/storage/")) {
        val rest = lower.removePrefix("/storage/")
        val slash = rest.indexOf('/')
        if (slash > 0) {
            val vol = rest.substring(0, slash)
            val rel = rest.substring(slash + 1).trim('/')
            return "$vol:$rel"
        }
    }
    return "file:$lower"
}

private fun percentDecode(input: String): String {
    if ('%' !in input) return input
    val bytes = ArrayList<Byte>(input.length)
    var i = 0
    while (i < input.length) {
        val ch = input[i]
        if (ch == '%' && i + 2 < input.length) {
            val hi = input[i + 1].digitToIntOrNull(16)
            val lo = input[i + 2].digitToIntOrNull(16)
            if (hi != null && lo != null) {
                bytes.add(((hi shl 4) or lo).toByte())
                i += 3
                continue
            }
        }
        val encoded = ch.toString().toByteArray(Charsets.UTF_8)
        for (b in encoded) bytes.add(b)
        i++
    }
    return String(bytes.toByteArray(), Charsets.UTF_8)
}
