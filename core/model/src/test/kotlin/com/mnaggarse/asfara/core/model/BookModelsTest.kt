package com.mnaggarse.asfara.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookModelsTest {

    @Test
    fun bookProgressAndStatus_computedCorrectly() {
        val unread = Book(uri = "content://a", title = "A", pageCount = 100, currentPage = 0)
        assertEquals(0f, unread.progress, 0.001f)
        assertEquals(BookStatus.UNREAD, unread.status)

        val reading = unread.copy(currentPage = 49, lastOpenedAtEpochMs = 1000L)
        assertEquals(0.5f, reading.progress, 0.001f)
        assertEquals(BookStatus.READING, reading.status)
        assertEquals(50, reading.displayPageNumber)

        val finished = unread.copy(currentPage = 99, lastOpenedAtEpochMs = 2000L)
        assertEquals(1f, finished.progress, 0.001f)
        assertEquals(BookStatus.FINISHED, finished.status)
    }

    @Test
    fun bookEffectiveScrollAnchorPage_defaultsToCurrentPage() {
        val legacy = Book(uri = "content://a", title = "A", pageCount = 50, currentPage = 12)
        assertEquals(12, legacy.effectiveScrollAnchorPage)

        val exact = legacy.copy(scrollAnchorPage = 11, scrollOffsetFraction = 0.65f)
        assertEquals(11, exact.effectiveScrollAnchorPage)
        assertEquals(0.65f, exact.scrollOffsetFraction, 0.0001f)

        val negative = legacy.copy(scrollAnchorPage = -3)
        assertEquals(0, negative.effectiveScrollAnchorPage)
    }

    @Test
    fun cropSettings_safeRectClampsExcessiveMargins() {
        val crop = CropSettings(left = 0.6f, top = 0.1f, right = 0.6f, bottom = 0.1f)
        val rect = crop.safeRect
        assertTrue(rect.width >= 0.16f - 0.0001f)
        assertEquals(0.1f, rect.top, 0.0001f)
        assertEquals(0.9f, rect.bottom, 0.0001f)
    }

    @Test
    fun normalizedRect_containsAndIntersect() {
        val a = NormalizedRect(0.1f, 0.2f, 0.5f, 0.6f)
        val b = NormalizedRect(0.3f, 0.4f, 0.8f, 0.9f)
        assertTrue(a.contains(0.2f, 0.3f))
        assertFalse(a.contains(0.9f, 0.9f))
        val inter = a.intersect(b)
        assertNotNull(inter)
        assertEquals(0.3f, inter!!.left, 0.0001f)
        assertEquals(0.4f, inter.top, 0.0001f)
        assertEquals(0.5f, inter.right, 0.0001f)
        assertEquals(0.6f, inter.bottom, 0.0001f)
        assertNull(a.intersect(NormalizedRect(0.7f, 0.7f, 0.9f, 0.9f)))
    }

    @Test
    fun annotationType_roundTripsIpcCode() {
        AnnotationType.entries.forEach { type ->
            assertEquals(type, AnnotationType.fromIpcCode(type.ipcCode))
        }
        assertNull(AnnotationType.fromIpcCode(999))
    }
}
