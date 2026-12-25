package com.mnaggarse.kotoby.core.readerengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScannedTextBoxDetectorTest {

    private val detector = ScannedTextBoxDetector()

    private fun blankPage(w: Int, h: Int, rgb: Int = 0xFFFFFF): IntArray =
        IntArray(w * h) { rgb }

    private fun fillRect(pixels: IntArray, w: Int, h: Int, x0: Int, y0: Int, x1: Int, y1: Int, rgb: Int) {
        val sx = x0.coerceIn(0, w - 1)
        val ex = x1.coerceIn(0, w - 1)
        val sy = y0.coerceIn(0, h - 1)
        val ey = y1.coerceIn(0, h - 1)
        for (y in sy..ey) {
            val row = y * w
            for (x in sx..ex) {
                pixels[row + x] = rgb
            }
        }
    }

    @Test
    fun blankAndSolidDarkPagesReturnEmpty() {
        assertTrue(detector.detectFromArgb(blankPage(400, 600, 0xFFFFFF), 400, 600).isEmpty())
        assertTrue(detector.detectFromArgb(blankPage(400, 600, 0x101010), 400, 600).isEmpty())
        assertTrue(detector.detectFromArgb(blankPage(10, 10, 0xFFFFFF), 10, 10).isEmpty())
    }

    @Test
    fun detectsWordsAcrossUnevenYellowedScan() {
        val w = 600
        val h = 400
        val pixels = IntArray(w * h)
        // Uneven yellowed gradient paper (bright left, shaded right)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val shade = (242 - (x * 55) / w - (y * 15) / h).coerceIn(150, 250)
                pixels[y * w + x] = (shade shl 16) or ((shade - 6) shl 8) or (shade - 18)
            }
        }
        val ink = 0x202020
        // Line 0: 3 words (height 20px, spaces 16px)
        fillRect(pixels, w, h, 80, 70, 160, 89, ink)
        fillRect(pixels, w, h, 178, 70, 270, 89, ink)
        fillRect(pixels, w, h, 288, 70, 390, 89, ink)
        // Line 1: 2 words
        fillRect(pixels, w, h, 80, 130, 180, 149, ink)
        fillRect(pixels, w, h, 200, 130, 320, 149, ink)

        val boxes = detector.detectFromArgb(pixels, w, h)
        assertEquals("Expected 5 words across 2 lines, got: $boxes", 5, boxes.size)
        assertTrue(boxes.all { it.rect.left in 0f..1f && it.rect.right in 0f..1f && it.rect.width > 0f })
        assertTrue(boxes.all { it.rect.top in 0f..1f && it.rect.bottom in 0f..1f && it.rect.height > 0f })

        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }.values.toList()
        assertEquals(2, lines.size)
        assertEquals(3, lines[0].size)
        assertEquals(2, lines[1].size)
    }

    @Test
    fun absorbsArabicDotsAndDiacriticsAndBridgesIntraWordGaps() {
        val w = 600
        val h = 300
        val pixels = blankPage(w, h, 0xFAFAFA)
        val ink = 0x111111

        // Single Arabic-style word split internally by a tiny 3px non-connecting letter gap (e.g. ا / ر / و)
        fillRect(pixels, w, h, 120, 120, 165, 138, ink)
        fillRect(pixels, w, h, 169, 120, 210, 138, ink) // 3px gap inside word
        // Dots above and below the word (3x3 px, separated by 3px)
        fillRect(pixels, w, h, 135, 113, 138, 116, ink)
        fillRect(pixels, w, h, 185, 142, 188, 145, ink)

        // Separate word after an 18px word space
        fillRect(pixels, w, h, 229, 120, 290, 138, ink)

        val boxes = detector.detectFromArgb(pixels, w, h)
        assertEquals("Expected 2 words on 1 line with absorbed dots, got: $boxes", 2, boxes.size)
        val firstWord = boxes.minBy { it.rect.left }
        // First word should cover both inner sub-word glyphs and vertical dot bounds.
        assertTrue(firstWord.rect.top <= 114f / h)
        assertTrue(firstWord.rect.bottom >= 145f / h)
        assertTrue(firstWord.rect.right >= 209f / w)
    }

    @Test
    fun suppressesSinglePixelDustAndThinLongPageBorders() {
        val w = 600
        val h = 500
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x151515

        // Thin page frame borders (2px thick, spanning > 60% of page)
        fillRect(pixels, w, h, 40, 30, 560, 31, ink)
        fillRect(pixels, w, h, 40, 468, 560, 469, ink)
        fillRect(pixels, w, h, 40, 30, 41, 469, ink)
        fillRect(pixels, w, h, 559, 30, 560, 469, ink)

        // Isolated 1-pixel dust specks
        pixels[100 * w + 100] = ink
        pixels[220 * w + 310] = ink
        pixels[350 * w + 480] = ink

        // Two actual words inside the frame
        fillRect(pixels, w, h, 150, 200, 240, 219, ink)
        fillRect(pixels, w, h, 260, 200, 350, 219, ink)

        val boxes = detector.detectFromArgb(pixels, w, h)
        assertEquals("Expected only the 2 real words, got: $boxes", 2, boxes.size)
    }

    @Test
    fun splitsTwoColumnBodyBelowFullWidthHeader() {
        val w = 800
        val h = 600
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x101010

        // Band 0: Full-width header / title spanning across center
        fillRect(pixels, w, h, 200, 40, 380, 62, ink)
        fillRect(pixels, w, h, 410, 40, 590, 62, ink)

        // Band 1: Two distinct columns separated by wide 100px center gutter (x=350..450)
        for (line in 0..3) {
            val y = 140 + line * 48
            // Left column
            fillRect(pixels, w, h, 80, y, 200, y + 18, ink)
            fillRect(pixels, w, h, 216, y, 330, y + 18, ink)
            // Right column
            fillRect(pixels, w, h, 470, y, 590, y + 18, ink)
            fillRect(pixels, w, h, 606, y, 720, y + 18, ink)
        }

        val boxes = detector.detectFromArgb(pixels, w, h)
        val header = boxes.filter { it.bandIndex == 0 }
        val body = boxes.filter { it.bandIndex == 1 }
        assertEquals(2, header.size)
        assertEquals(16, body.size)
        val distinctCols = body.map { it.columnLeft }.distinct()
        assertEquals("Expected 2 distinct column buckets, got: $distinctCols", 2, distinctCols.size)
    }

    @Test
    fun ignoresLargeSolidGraphicBlock() {
        val w = 600
        val h = 600
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        // Giant solid illustration (> 22% of page height)
        fillRect(pixels, w, h, 100, 60, 500, 240, ink)
        // Text line below
        fillRect(pixels, w, h, 120, 320, 230, 339, ink)
        fillRect(pixels, w, h, 250, 320, 360, 339, ink)

        val boxes = detector.detectFromArgb(pixels, w, h)
        assertEquals("Expected only the 2 caption words, got: $boxes", 2, boxes.size)
        assertTrue(boxes.all { it.rect.top > 0.45f })
    }

    @Test
    fun splitsLinesBridgedByHeavyArabicTashkeel() {
        val w = 800
        val h = 500
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        // 3 densely vowelized Arabic-style lines with ZERO completely white row between lines:
        // baselines at y=100..115, 142..157, 184..199 bridged by sparse fatha/kasra/shadda marks.
        val baselines = listOf(100, 142, 184)
        for (by in baselines) {
            // 3 words per line (spaces = 20px)
            fillRect(pixels, w, h, 100, by, 260, by + 15, ink)
            fillRect(pixels, w, h, 280, by, 440, by + 15, ink)
            fillRect(pixels, w, h, 460, by, 640, by + 15, ink)
            // Dense upper tashkeel (above baseline by 13px)
            for (x in listOf(120, 190, 310, 390, 500, 580)) {
                fillRect(pixels, w, h, x, by - 13, x + 7, by - 4, ink)
            }
            // Dense lower tashkeel (below baseline by 13px) bridging right into next line's upper marks
            for (x in listOf(140, 220, 330, 410, 520, 600)) {
                fillRect(pixels, w, h, x, by + 19, x + 7, by + 29, ink)
            }
        }

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }.values.toList()
        assertEquals("Expected 3 separate lines despite bridging tashkeel, got: $lines", 3, lines.size)
        assertEquals("Expected 9 words (3 per line), got: $boxes", 9, boxes.size)
        assertTrue(lines.all { it.size == 3 })
    }

    @Test
    fun splitsContinuouslyTouchingVowelizedLinesViaValleyDetection() {
        val w = 800
        val h = 500
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        // 3 lines where vertical tashkeel/descender stems connect baseline-to-baseline with NO empty rows.
        val baselines = listOf(100, 140, 180)
        for (by in baselines) {
            fillRect(pixels, w, h, 100, by, 260, by + 15, ink)
            fillRect(pixels, w, h, 280, by, 440, by + 15, ink)
            fillRect(pixels, w, h, 460, by, 640, by + 15, ink)
            if (by < 180) {
                for (x in listOf(130, 210, 320, 400, 510, 590)) {
                    fillRect(pixels, w, h, x, by + 16, x + 6, by + 39, ink)
                }
            }
        }

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }.values.toList()
        assertEquals("Expected 3 separate lines from continuously bridged block, got: $lines", 3, lines.size)
        assertEquals("Expected 9 words (3 per line), got: $boxes", 9, boxes.size)
        assertTrue(lines.all { it.size == 3 })
    }

    @Test
    fun attachesLowerAndUpperTashkeelToTheirOwnLine() {
        val w = 600
        val h = 400
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        // Line 0 baseline (100..114) + lower kasra (119..122)
        fillRect(pixels, w, h, 120, 100, 300, 114, ink)
        fillRect(pixels, w, h, 190, 119, 200, 122, ink)

        // Small 2px white gap (123..124)

        // Line 1 upper fatha (125..128) + baseline (133..147)
        fillRect(pixels, w, h, 190, 125, 200, 128, ink)
        fillRect(pixels, w, h, 120, 133, 300, 147, ink)

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }
            .values
            .sortedBy { grp -> grp.minOf { it.rect.top } }
        assertEquals("Expected 2 lines, got: $lines", 2, lines.size)
        val line0BottomPx = lines[0].maxOf { it.rect.bottom } * h
        val line1TopPx = lines[1].minOf { it.rect.top } * h
        assertTrue("Line 0 must stop before line 1 upper fatha, got bottom=$line0BottomPx", line0BottomPx <= 125f)
        assertTrue("Line 1 must include its own upper fatha, got top=$line1TopPx", line1TopPx <= 126f)
    }

    @Test
    fun doesNotExtendShortLineIntoEmptyAreaFromPeekingNeighborOrEdgeStrip() {
        val w = 800
        val h = 500
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        // Dark vertical scanner edge strip on the far left (x=0..4)
        fillRect(pixels, w, h, 0, 80, 4, 240, ink)

        // Line 0 (short RTL paragraph-end line): real text ONLY on right half (x=460..720)
        fillRect(pixels, w, h, 460, 100, 570, 115, ink)
        fillRect(pixels, w, h, 590, 100, 720, 115, ink)
        // Lower diacritic of Line 0 inside its right half
        fillRect(pixels, w, h, 520, 120, 528, 123, ink)

        // Line 1 (full-width line below): spans x=100..720, with tall ascenders/tashkeel peeking
        // up to y=121 on the empty left half of Line 0 (x=130..360)
        fillRect(pixels, w, h, 100, 138, 250, 153, ink)
        fillRect(pixels, w, h, 270, 138, 430, 153, ink)
        fillRect(pixels, w, h, 460, 138, 570, 153, ink)
        fillRect(pixels, w, h, 590, 138, 720, 153, ink)
        for (x in listOf(140, 220, 310, 390)) {
            fillRect(pixels, w, h, x, 121, x + 5, 137, ink)
        }

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }
            .values
            .sortedBy { grp -> grp.minOf { it.rect.top } }
        assertEquals("Expected 2 distinct lines, got: $lines", 2, lines.size)
        val shortLine = lines[0]
        assertEquals("Expected only 2 real words on short line, got: $shortLine", 2, shortLine.size)
        assertTrue(
            "Short line must not extend into empty left side, got minLeft=${shortLine.minOf { it.rect.left }}",
            shortLine.minOf { it.rect.left } >= 450f / w,
        )
        assertTrue("Edge strip must be ignored across all lines, got: $boxes", boxes.all { it.rect.left > 0.05f })
    }

    @Test
    fun splitsVeryDenseTashkeelAndMixedBoldLinesRecursively() {
        val w = 800
        val h = 500
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        // Line 0: heavier bold/heading line (baseline 18px)
        fillRect(pixels, w, h, 100, 90, 700, 107, ink)
        // Dense tashkeel bridge reaching ~45% of line 1/2 peak density
        for (x in 110 until 690 step 20) {
            fillRect(pixels, w, h, x, 108, x + 8, 129, ink)
        }
        // Line 1: normal line (shorter width so peak is smaller than Line 0)
        fillRect(pixels, w, h, 140, 130, 380, 143, ink)
        fillRect(pixels, w, h, 405, 130, 640, 143, ink)
        // Dense tashkeel bridge between Line 1 and Line 2
        for (x in 150 until 630 step 22) {
            fillRect(pixels, w, h, x, 144, x + 9, 165, ink)
        }
        // Line 2: normal line
        fillRect(pixels, w, h, 140, 166, 380, 179, ink)
        fillRect(pixels, w, h, 405, 166, 640, 179, ink)

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }.values.toList()
        assertEquals("Expected 3 separate lines despite bold header & dense bridge, got: $lines", 3, lines.size)
    }
}
