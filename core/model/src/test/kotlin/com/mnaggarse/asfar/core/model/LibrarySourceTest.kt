package com.mnaggarse.asfar.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySourceTest {

    @Test
    fun canonicalBookKey_matchesFileAndSafDocumentVariants() {
        val fileKey = canonicalBookKey("file:///storage/emulated/0/Books/Al%20Muqaddimah.pdf")
        val sdcardKey = canonicalBookKey("file:///sdcard/Books/Al%20Muqaddimah.pdf")
        val openDocKey = canonicalBookKey(
            "content://com.android.externalstorage.documents/document/primary%3ABooks%2FAl%20Muqaddimah.pdf",
        )
        val treeDocKey = canonicalBookKey(
            "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2FAl%20Muqaddimah.pdf",
        )
        assertEquals("primary:books/al muqaddimah.pdf", fileKey)
        assertEquals(fileKey, sdcardKey)
        assertEquals(fileKey, openDocKey)
        assertEquals(fileKey, treeDocKey)
    }

    @Test
    fun canonicalBookKey_decodesArabicAndMatchesSecondaryVolume() {
        val fileArabic = canonicalBookKey("file:///storage/1234-5678/كتب/المقدمة.pdf")
        val safArabic = canonicalBookKey(
            "content://com.android.externalstorage.documents/tree/1234-5678%3A%D9%83%D8%AA%D8%A8/document/1234-5678%3A%D9%83%D8%AA%D8%A8%2F%D8%A7%D9%84%D9%85%D9%82%D8%AF%D9%85%D8%A9.pdf",
        )
        assertEquals("1234-5678:كتب/المقدمة.pdf", fileArabic)
        assertEquals(fileArabic, safArabic)
    }

    @Test
    fun isBookVisibleInMode_alwaysKeepsManualBooksAndScopesDiscoveredBooks() {
        val folderA = "content://com.android.externalstorage.documents/tree/primary%3ABooks"
        val folderB = "content://com.android.externalstorage.documents/tree/primary%3ADownload"

        val manual = Book(id = 1, uri = "content://m", title = "Manual", isManual = true)
        val folderABook = Book(id = 2, uri = "content://fa", title = "FolderA", isManual = false, sourceFolderUri = folderA)
        val folderBBook = Book(id = 3, uri = "content://fb", title = "FolderB", isManual = false, sourceFolderUri = folderB)
        val allFilesBook = Book(id = 4, uri = "file:///storage/emulated/0/x.pdf", title = "AllFiles", isManual = false, inAllFiles = true)
        val overlappingBook = Book(
            id = 5,
            uri = "file:///storage/emulated/0/Books/y.pdf",
            title = "Overlap",
            isManual = false,
            sourceFolderUri = folderA,
            inAllFiles = true,
        )

        // Manual mode: only manually added books
        assertTrue(isBookVisibleInMode(manual, LibrarySourceMode.MANUAL, folderA))
        assertFalse(isBookVisibleInMode(folderABook, LibrarySourceMode.MANUAL, folderA))
        assertFalse(isBookVisibleInMode(allFilesBook, LibrarySourceMode.MANUAL, folderA))

        // Folder A mode: manual + books discovered in Folder A
        assertTrue(isBookVisibleInMode(manual, LibrarySourceMode.FOLDER, folderA))
        assertTrue(isBookVisibleInMode(folderABook, LibrarySourceMode.FOLDER, folderA))
        assertTrue(isBookVisibleInMode(overlappingBook, LibrarySourceMode.FOLDER, folderA))
        assertFalse(isBookVisibleInMode(folderBBook, LibrarySourceMode.FOLDER, folderA))
        assertFalse(isBookVisibleInMode(allFilesBook, LibrarySourceMode.FOLDER, folderA))
        assertFalse(isBookVisibleInMode(folderABook, LibrarySourceMode.FOLDER, null))

        // All files mode: manual + books discovered in all-files scan
        assertTrue(isBookVisibleInMode(manual, LibrarySourceMode.ALL_FILES, folderA))
        assertTrue(isBookVisibleInMode(allFilesBook, LibrarySourceMode.ALL_FILES, folderA))
        assertTrue(isBookVisibleInMode(overlappingBook, LibrarySourceMode.ALL_FILES, folderA))
        assertFalse(isBookVisibleInMode(folderABook, LibrarySourceMode.ALL_FILES, folderA))
    }

    @Test
    fun cleanPdfTitleFromFilename_cleansExtensionAndUnderscores() {
        assertEquals("مختصر منهاج القاصدين", cleanPdfTitleFromFilename("مختصر_منهاج_القاصدين.pdf"))
        assertEquals("Report 2027", cleanPdfTitleFromFilename("Report_2027.PDF"))
        assertEquals("Untitled PDF", cleanPdfTitleFromFilename(".pdf"))
    }

    @Test
    fun formatTreeUriLabel_formatsPrimaryAndSecondaryVolumes() {
        assertEquals(
            "Download/Books",
            formatTreeUriLabel("content://com.android.externalstorage.documents/tree/primary%3ADownload%2FBooks"),
        )
        assertEquals(
            "Internal storage",
            formatTreeUriLabel("content://com.android.externalstorage.documents/tree/primary%3A"),
        )
        assertEquals(
            "ABCD-1234/Library",
            formatTreeUriLabel("content://com.android.externalstorage.documents/tree/ABCD-1234%3ALibrary"),
        )
        assertNull(formatTreeUriLabel("content://other.provider/tree/abc"))
    }
}
