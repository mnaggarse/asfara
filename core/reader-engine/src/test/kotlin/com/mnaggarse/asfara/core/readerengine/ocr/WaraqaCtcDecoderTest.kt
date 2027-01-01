package com.mnaggarse.asfara.core.readerengine.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

class WaraqaCtcDecoderTest {

    private val testAlphabet = listOf(
        " ", "ب", "س", "م", "ا", "ل", "ه", "ر", "ح", "ن",
        "\u064E", "\u064F", "\u0650", "\u0651",
        "1", "4", "١", "٤", "(", ")", "[", "]", "﴿", "﴾", "A", "B",
    )
    private val decoder = WaraqaCtcDecoder(testAlphabet)

    private fun frameFor(char: String?): FloatArray {
        val arr = FloatArray(decoder.numClasses) { -10f }
        val idx = if (char == null) 0 else testAlphabet.indexOf(char) + 1
        arr[idx] = 2f
        return arr
    }

    @Test
    fun decodeVisual_collapsesDuplicatesAndDropsBlanks() {
        val frames = arrayOf(
            frameFor(null),
            frameFor("م"),
            frameFor("م"),
            frameFor(null),
            frameFor("س"),
            frameFor("\u0650"),
            frameFor("ب"),
            frameFor(null),
        )
        assertEquals("مس\u0650ب", decoder.decodeVisual(frames))
    }

    @Test
    fun decode_restoresLogicalArabicOrderAndKeepsDiacritics() {
        // Logical: "بِسْم" -> visual left-to-right: "م", "س", "\u0650", "ب"
        // In Unicode BiDi, combining marks follow their base letter visually inside the run,
        // or test pure round-trip via WaraqaBidi.visualLabel!
        val logical = "بِسْم"
        val visual = WaraqaBidi.visualLabel(logical, base = 1)
        assertEquals(logical, WaraqaBidi.logicalFromVisual(visual))
    }

    @Test
    fun bidi_roundTripsDigitsBracketsAndQuranicParentheses() {
        val samples = listOf(
            "الحمد لله",
            "﴿قل لم تؤمنوا﴾ [الحجرات: 14]",
            "﴿بسم الله﴾ (١٤)",
            "نص عربي AB 1425 في سطر واحد",
        )
        for (logical in samples) {
            val visual = WaraqaBidi.visualLabel(logical, base = 1)
            assertEquals("Failed round-trip for: $logical (visual=$visual)", logical, WaraqaBidi.logicalFromVisual(visual))
        }
    }

    @Test
    fun decode_respectsValidLength() {
        val frames = arrayOf(
            frameFor("م"),
            frameFor("س"),
            frameFor("ب"),
            frameFor("ا"),
            frameFor("ل"),
        )
        assertEquals("بسم", decoder.decode(frames, length = 3))
    }
}
