package com.mnaggarse.asfara.core.readerengine.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaraqaLinePreprocessorTest {

    @Test
    fun preprocessArgb_outputsHeight64WithInkHighAndPaperLow() {
        val w = 240
        val h = 48
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        val pixels = IntArray(w * h) { white }
        // Draw a dark horizontal text stroke in the center
        for (y in 18..29) {
            for (x in 40..199) pixels[y * w + x] = black
        }

        val out = WaraqaLinePreprocessor.preprocessArgb(pixels, w, h, lineHeight = 64, maxWidth = 2048)
        assertEquals(64, out.height)
        assertTrue("Width must be clamped inside 8..2048, got ${out.width}", out.width in 8..2048)
        assertEquals(out.width * out.height, out.data.size)

        // Outer top-left corner should be near-zero (paper) and center should be near-one (ink).
        val corner = out.data[0]
        val center = out.data[(out.height / 2) * out.width + (out.width / 2)]
        assertTrue("Expected paper corner near 0f, got $corner", corner < 0.15f)
        assertTrue("Expected ink center near 1f, got $center", center > 0.85f)
    }

    @Test
    fun preprocessArgb_invertsDarkModeInputToPaperLowInkHigh() {
        val w = 180
        val h = 40
        val black = 0xFF101010.toInt()
        val white = 0xFFF0F0F0.toInt()
        val pixels = IntArray(w * h) { black }
        for (y in 14..25) {
            for (x in 30..149) pixels[y * w + x] = white
        }

        val out = WaraqaLinePreprocessor.preprocessArgb(pixels, w, h)
        val corner = out.data[0]
        val center = out.data[(out.height / 2) * out.width + (out.width / 2)]
        assertTrue("Dark-mode background must invert to paper (~0f), got $corner", corner < 0.2f)
        assertTrue("Dark-mode text must invert to ink (~1f), got $center", center > 0.8f)
    }

    @Test
    fun preprocessArgb_respectsMaxWidthAndRoundUp() {
        val w = 3000
        val h = 30
        val pixels = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        for (y in 10..20) {
            for (x in 10..2990) pixels[y * w + x] = 0xFF000000.toInt()
        }
        val out = WaraqaLinePreprocessor.preprocessArgb(pixels, w, h, lineHeight = 64, maxWidth = 2048)
        assertEquals(64, out.height)
        assertEquals(2048, out.width)
        assertEquals(20, WaraqaLinePreprocessor.roundUpToMultiple(17, 4))
        assertEquals(16, WaraqaLinePreprocessor.roundUpToMultiple(16, 4))
    }
}
