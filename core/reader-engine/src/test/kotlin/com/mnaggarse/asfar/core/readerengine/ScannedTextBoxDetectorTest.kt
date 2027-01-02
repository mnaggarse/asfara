package com.mnaggarse.asfar.core.readerengine

import com.mnaggarse.asfar.core.model.NormalizedRect
import com.mnaggarse.asfar.core.model.TextHitbox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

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

    @Test
    fun separatesAdjacentLinesWithSuperscriptFootnoteLeavingOnePixelGap() {
        val w = 900
        val h = 600
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        // Line 0 (y=120..163 total: ascenders 120..129, baseline 130..145, descenders/kasra 146..163)
        fillRect(pixels, w, h, 100, 130, 320, 145, ink)
        fillRect(pixels, w, h, 345, 130, 560, 145, ink)
        fillRect(pixels, w, h, 585, 130, 800, 145, ink)
        for (x in listOf(150, 280, 410, 520, 640, 760)) {
            fillRect(pixels, w, h, x, 120, x + 5, 129, ink)
            fillRect(pixels, w, h, x + 12, 146, x + 18, 163, ink)
        }

        // Single 1px white row at y=164, immediately followed by superscript "(١)" on Line 1 at y=165..175!
        fillRect(pixels, w, h, 420, 165, 444, 175, ink)

        // Line 1 (ascenders 172..179, baseline 180..195, descenders 196..209)
        fillRect(pixels, w, h, 100, 180, 310, 195, ink)
        fillRect(pixels, w, h, 335, 180, 555, 195, ink)
        fillRect(pixels, w, h, 580, 180, 800, 195, ink)
        for (x in listOf(140, 260, 390, 500, 630, 740)) {
            fillRect(pixels, w, h, x, 172, x + 5, 179, ink)
            fillRect(pixels, w, h, x + 10, 196, x + 16, 209, ink)
        }

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }
            .values
            .sortedBy { grp -> grp.minOf { it.rect.top } }
        assertEquals("Expected 2 separate lines despite 1px gap above superscript, got: $lines", 2, lines.size)
        assertEquals(3, lines[0].size)
        assertEquals(3, lines[1].size)
        assertTrue(lines[0].maxOf { it.rect.bottom } <= lines[1].minOf { it.rect.top } + 1e-4f)
    }

    @Test
    fun separatesLinesBridgedByTouchingInterlinearSuperscriptWord() {
        val w = 900
        val h = 600
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        // 3 closely spaced Arabic lines (pitch = 38px) where a 2-word superscript ("كلمة علوية")
        // sits between Line 1 and Line 2 and touches both lines with zero empty rows.
        val baselines = listOf(110, 148, 186)
        for (by in baselines) {
            fillRect(pixels, w, h, 100, by, 310, by + 13, ink)
            fillRect(pixels, w, h, 335, by, 550, by + 13, ink)
            fillRect(pixels, w, h, 575, by, 790, by + 13, ink)
            for (x in listOf(140, 270, 400, 510, 620, 740)) {
                fillRect(pixels, w, h, x, by - 8, x + 5, by - 1, ink)
                fillRect(pixels, w, h, x + 10, by + 14, x + 15, by + 21, ink)
            }
        }
        // Superscript 2-word gloss between Line 1 (bottom ~169) and Line 2 (top ~178), bridging y=168..179!
        fillRect(pixels, w, h, 360, 170, 405, 177, ink)
        fillRect(pixels, w, h, 412, 170, 452, 177, ink)
        // Touching bridge strokes connecting Line 1 descender to superscript and superscript to Line 2
        fillRect(pixels, w, h, 380, 168, 384, 170, ink)
        fillRect(pixels, w, h, 430, 177, 434, 179, ink)

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }
            .values
            .sortedBy { grp -> grp.minOf { it.rect.top } }
        assertEquals("Expected 3 separate lines without merging or creating a fake 4th superscript line, got: $lines", 3, lines.size)
        assertTrue(lines.all { it.size == 3 })
    }

    @Test
    fun separatesShortParagraphEndingLineTouchingFullWidthLineAbove() {
        val w = 900
        val h = 500
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        // Line 0 & Line 1: full-width Arabic lines (x=100..800, pitch = 36px)
        for (by in listOf(100, 136)) {
            fillRect(pixels, w, h, 100, by, 315, by + 13, ink)
            fillRect(pixels, w, h, 340, by, 560, by + 13, ink)
            fillRect(pixels, w, h, 585, by, 800, by + 13, ink)
        }
        // Tashkeel bridge between Line 0 and Line 1
        for (x in listOf(160, 380, 620, 740)) {
            fillRect(pixels, w, h, x, 114, x + 6, 135, ink)
        }
        // Line 2: short 2-word RTL paragraph ending ("طبقات الحنابلة .") on right side ONLY (x=610..800),
        // bridged directly to Line 1 above it with zero empty rows!
        fillRect(pixels, w, h, 610, 172, 695, 184, ink)
        fillRect(pixels, w, h, 715, 172, 800, 184, ink)
        fillRect(pixels, w, h, 650, 150, 656, 171, ink)
        fillRect(pixels, w, h, 755, 150, 761, 171, ink)

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }
            .values
            .sortedBy { grp -> grp.minOf { it.rect.top } }
        assertEquals("Expected 3 separate lines including short paragraph-end line, got: $lines", 3, lines.size)
        assertEquals(2, lines[2].size)
        assertTrue(lines[2].minOf { it.rect.left } >= 600f / w)
    }

    @Test
    fun separatesCloselySpacedTiltedScanLines() {
        val w = 900
        val h = 550
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        // 4 closely spaced lines (pitch = 30px) tilted by +14px across the column width (global rowInk overlaps!)
        val colX0 = 100
        val colX1 = 800
        val colW = colX1 - colX0
        for (lineIdx in 0..3) {
            val baseCenterY = 120 + lineIdx * 30
            for (wordRange in listOf(100..310, 335..555, 580..800)) {
                for (x in wordRange) {
                    val tiltDy = (((x - colX0).toFloat() / colW.toFloat() - 0.5f) * 14f).roundToInt()
                    val y0 = baseCenterY + tiltDy
                    fillRect(pixels, w, h, x, y0, x, y0 + 12, ink)
                }
            }
        }

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }
            .values
            .sortedBy { grp -> grp.minOf { it.rect.top } }
        assertEquals("Expected 4 distinct lines despite 14px scan skew, got: $lines", 4, lines.size)
        assertTrue(lines.all { it.size == 3 })
    }

    @Test
    fun assignNativeTextLineKeys_separatesTightLinesAndKeepsSuperscriptsOnHostLine() {
        // Two tightly spaced RTL lines with pitch = 0.013f (< old 0.018f threshold),
        // where Line 1 contains an inline superscript "(١)" and combining shadda/fatha!
        val raw = listOf(
            // Line 0 (top=0.400, bottom=0.411)
            TextHitbox(NormalizedRect(0.80f, 0.400f, 0.88f, 0.411f), "المؤلف"),
            TextHitbox(NormalizedRect(0.70f, 0.400f, 0.78f, 0.411f), "في"),
            TextHitbox(NormalizedRect(0.20f, 0.400f, 0.68f, 0.411f), "الإجابة"),
            // Line 1 (top=0.413, bottom=0.424 -> top delta is only 0.013f!)
            TextHitbox(NormalizedRect(0.78f, 0.413f, 0.88f, 0.424f), "الأخرى"),
            // Inline superscript "(١)" raised into y=0.408..0.416!
            TextHitbox(NormalizedRect(0.74f, 0.408f, 0.77f, 0.416f), "(١)"),
            // Separate combining tashkeel glyph
            TextHitbox(NormalizedRect(0.68f, 0.410f, 0.70f, 0.414f), "\u0651\u064E"),
            TextHitbox(NormalizedRect(0.20f, 0.413f, 0.73f, 0.424f), "ولكن"),
        )
        val keyed = PdfDocumentSession.assignNativeTextLineKeys(raw)
        assertEquals(raw.size, keyed.size)
        val line0Keys = keyed.subList(0, 3).map { it.lineKey }.distinct()
        val line1Keys = keyed.subList(3, 7).map { it.lineKey }.distinct()
        assertEquals(1, line0Keys.size)
        assertEquals(1, line1Keys.size)
        assertFalse("Tight lines must receive distinct lineKeys", line0Keys.first() == line1Keys.first())
    }

    @Test
    fun keepsFullyVowelizedArabicLinesAndTightWordSpacesIntact_withWhiteGap() {
        val w = 1280
        val h = 1800
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        // 4 fully vowelized lines with 2:1 tashkeel bands to baselines (white gaps between them)
        // and tight 11px inter-word spaces that previously collapsed the whole line into 1 word.
        val baselines = listOf(220, 304, 388, 472)
        val wordRanges = listOf(140..380, 392..620, 632..870, 882..1120)
        for (by in baselines) {
            for (wr in wordRanges) {
                fillRect(pixels, w, h, wr.first, by, wr.last, by + 23, ink)
            }
            // Upper tashkeel band (h=14px, 4px white gap above baseline): ~42% density, short marks
            for (x in 148..1100 step 32) {
                fillRect(pixels, w, h, x, by - 18, x + 12, by - 5, ink)
            }
            // Lower tashkeel band (h=12px, 4px white gap below baseline): ~33% density, short marks
            for (x in 154..1090 step 36) {
                fillRect(pixels, w, h, x, by + 28, x + 11, by + 39, ink)
            }
        }

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }
            .values
            .sortedBy { grp -> grp.minOf { it.rect.top } }
        assertEquals("Expected 4 lines (no standalone tashkeel lines), got: ${lines.size}", 4, lines.size)
        assertEquals("Expected 16 words (4 per line), got: ${boxes.size}", 16, boxes.size)
        lines.forEachIndexed { idx, line ->
            val by = baselines[idx]
            assertEquals("Line $idx expected 4 distinct words, got: $line", 4, line.size)
            assertTrue("Line $idx top must include upper tashkeel", line.minOf { it.rect.top } <= (by - 16f) / h)
            assertTrue("Line $idx bottom must include lower tashkeel", line.maxOf { it.rect.bottom } >= (by + 38f) / h)
        }
    }

    @Test
    fun keepsFullyVowelizedArabicLinesAndTightWordSpacesIntact_whenAscenderBridged() {
        val w = 1280
        val h = 1800
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        // Same 4 fully vowelized lines, but vertical ascender stems bridge upper tashkeel to
        // baseline across all lines including the topmost and bottommost line.
        val baselines = listOf(220, 304, 388, 472)
        val wordRanges = listOf(140..380, 392..620, 632..870, 882..1120)
        for (by in baselines) {
            for (wr in wordRanges) {
                fillRect(pixels, w, h, wr.first, by, wr.last, by + 23, ink)
                // Thin ascender stems bridging word interior (never inside word spaces)
                fillRect(pixels, w, h, wr.first + 50, by - 18, wr.first + 54, by, ink)
                fillRect(pixels, w, h, wr.first + 140, by - 18, wr.first + 144, by, ink)
            }
            // Dense upper tashkeel overhanging near inter-word spaces
            for (x in 148..1100 step 32) {
                fillRect(pixels, w, h, x, by - 18, x + 12, by - 5, ink)
            }
            // Dense lower tashkeel
            for (x in 154..1090 step 36) {
                fillRect(pixels, w, h, x, by + 28, x + 11, by + 39, ink)
            }
        }

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }
            .values
            .sortedBy { grp -> grp.minOf { it.rect.top } }
        assertEquals("Expected 4 lines (top/bottom tashkeel must not split off), got: ${lines.size}", 4, lines.size)
        assertEquals("Expected 16 words (4 per line), got: ${boxes.size}", 16, boxes.size)
        assertTrue(lines.all { it.size == 4 })
    }

    @Test
    fun keepsLatinLinesSeparateWhenAllLinesHaveShortStrokeRuns() {
        val w = 900
        val h = 700
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        // Simulate Latin-like vertical letter stems (uniform short horizontal runs on every line).
        val wordRanges = listOf(120..300, 326..520, 546..740)
        for (lineIdx in 0 until 5) {
            val y = 100 + lineIdx * 52
            for (wr in wordRanges) {
                for (x in wr.first..wr.last step 8) {
                    fillRect(pixels, w, h, x, y, x + 3, y + 19, ink)
                }
            }
        }

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }.values.toList()
        assertEquals("Expected 5 separate Latin-style lines, got: ${lines.size}", 5, lines.size)
        assertTrue(lines.all { it.size == 3 })
    }

    @Test
    fun assignNativeTextLineKeys_attachesPresentationFormAndLeadingTashkeelToHostLine() {
        val raw = listOf(
            // Line 0 base chars + Presentation Form-B fatha (\uFE76) & shadda (\uFE7C)
            TextHitbox(NormalizedRect(0.80f, 0.400f, 0.86f, 0.415f), "ب"),
            TextHitbox(NormalizedRect(0.80f, 0.394f, 0.82f, 0.399f), "\uFE76"),
            TextHitbox(NormalizedRect(0.72f, 0.400f, 0.79f, 0.415f), "س"),
            TextHitbox(NormalizedRect(0.72f, 0.392f, 0.74f, 0.398f), "\uFE7C"),
            // Line 1 emitted with ALL upper tashkeel BEFORE its base letters (triggers X wrap!)
            TextHitbox(NormalizedRect(0.82f, 0.436f, 0.84f, 0.441f), "\u064E"),
            TextHitbox(NormalizedRect(0.55f, 0.436f, 0.57f, 0.441f), "\u064F"),
            TextHitbox(NormalizedRect(0.28f, 0.436f, 0.30f, 0.441f), "\u0651\u064E"),
            TextHitbox(NormalizedRect(0.80f, 0.442f, 0.86f, 0.457f), "ال"),
            TextHitbox(NormalizedRect(0.52f, 0.442f, 0.79f, 0.457f), "حمد"),
            TextHitbox(NormalizedRect(0.25f, 0.442f, 0.50f, 0.457f), "لله"),
        )
        val keyed = PdfDocumentSession.assignNativeTextLineKeys(raw)
        val line0Keys = keyed.subList(0, 4).map { it.lineKey }.distinct()
        val line1Keys = keyed.subList(4, 10).map { it.lineKey }.distinct()
        assertEquals("Line 0 base chars and FE7x tashkeel must share 1 lineKey", 1, line0Keys.size)
        assertEquals("Line 1 leading tashkeel batch and base chars must share 1 lineKey", 1, line1Keys.size)
        assertFalse("Line 0 and Line 1 must have distinct lineKeys", line0Keys.first() == line1Keys.first())
    }

    @Test
    fun keepsThinArabicBaselinesAttachedToTallerStackedTashkeel() {
        // Mirrors real printed Arabic geometry measured from a fully vowelized scan:
        // razor-thin baseline connector (5-7px thick, strong continuous runs) beneath a vertically
        // taller, flatter upper tashkeel band (13-15px thick, 35% peak density, 20-24px above baseline)
        // with inter-line pitch ~67px and ascenders bridging baseline to tashkeel.
        val w = 1075
        val h = 1500
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        val baselines = listOf(220, 287, 354, 421)
        val wordRanges = listOf(126..310, 326..520, 536..730, 746..950)
        for (by in baselines) {
            for (wr in wordRanges) {
                // Thin 5px baseline connector stroke
                fillRect(pixels, w, h, wr.first, by, wr.last, by + 4, ink)
                // Narrow vertical ascenders rising into the upper tashkeel band
                fillRect(pixels, w, h, wr.first + 40, by - 25, wr.first + 43, by, ink)
                fillRect(pixels, w, h, wr.first + 120, by - 25, wr.first + 123, by, ink)
            }
            // Vertically taller (14px) stacked shadda+fatha/damma band centered ~21px above baseline
            for (x in 135..940 step 22) {
                fillRect(pixels, w, h, x, by - 28, x + 7, by - 15, ink)
            }
            // Lower kasra/descender band
            for (x in 140..935 step 28) {
                fillRect(pixels, w, h, x, by + 7, x + 6, by + 15, ink)
            }
        }

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }
            .values
            .sortedBy { grp -> grp.minOf { it.rect.top } }
        assertEquals("Expected 4 lines without splitting taller upper tashkeel off, got: ${lines.size}", 4, lines.size)
        lines.forEachIndexed { idx, line ->
            val by = baselines[idx]
            assertEquals("Line $idx expected 4 words, got: $line", 4, line.size)
            assertTrue("Line $idx must include upper tashkeel", line.minOf { it.rect.top } <= (by - 25f) / h)
            assertTrue("Line $idx must include baseline and lower tashkeel", line.maxOf { it.rect.bottom } >= (by + 12f) / h)
        }
    }

    @Test
    fun keepsShortSubheadingLineLikeAmmaBaadSeparateAndAttachesItsOwnHamza() {
        // Mirrors real page geometry where a narrow 2-word line ("أما بعد:", ~88px wide out of ~1020px
        // column, narrower than a single strip) sits between dense full-width Arabic lines.
        val w = 1280
        val h = 1800
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        fun drawFullVowelizedLine(by: Int) {
            for (wr in listOf(130..360, 380..610, 630..860, 880..1130)) {
                fillRect(pixels, w, h, wr.first, by, wr.last, by + 5, ink)
                fillRect(pixels, w, h, wr.first + 35, by - 24, wr.first + 39, by, ink)
                fillRect(pixels, w, h, wr.first + 130, by - 20, wr.first + 134, by, ink)
                fillRect(pixels, w, h, wr.first + 80, by + 6, wr.first + 86, by + 15, ink)
            }
            for (x in 145..1115 step 26) {
                fillRect(pixels, w, h, x, by - 28, x + 7, by - 18, ink)
            }
        }

        // Line 0: full-width line ending above "أما بعد:" (bottom ~356)
        drawFullVowelizedLine(340)

        // Line 1: very short 2-word RTL line ("أما بعد:", x=982..1070, width=89px < 1 strip!)
        // Detached hamza above alif at y=386..392 (2px white gap above alif stem at y=395..424)
        fillRect(pixels, w, h, 1064, 386, 1068, 392, ink)
        // Word "أما": alif (1064..1068, y=395..424) + 1px intra-word gap + "ما" (1036..1062)
        fillRect(pixels, w, h, 1064, 395, 1068, 424, ink)
        fillRect(pixels, w, h, 1036, 418, 1062, 424, ink)
        fillRect(pixels, w, h, 1036, 396, 1040, 424, ink)
        // 10px word space, then word "بعد:" (x=984..1025) with dot below 'ب' and attached colon
        fillRect(pixels, w, h, 989, 418, 1025, 424, ink)
        fillRect(pixels, w, h, 1004, 408, 1012, 418, ink)
        fillRect(pixels, w, h, 1018, 426, 1022, 428, ink)
        fillRect(pixels, w, h, 984, 411, 987, 414, ink)
        fillRect(pixels, w, h, 984, 420, 987, 423, ink)

        // Lines 2 & 3: full-width body lines below (baselines 500, 568 -> pitch = 68px)
        drawFullVowelizedLine(500)
        drawFullVowelizedLine(568)

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }
            .values
            .sortedBy { grp -> grp.minOf { it.rect.top } }

        assertEquals("Expected 4 distinct lines (short 'أما بعد:' must not merge into line above), got: ${lines.size}", 4, lines.size)
        val lineAbove = lines[0]
        val ammaBaad = lines[1]
        assertTrue(
            "Line above must end before 'أما بعد:', got bottomPx=${lineAbove.maxOf { it.rect.bottom } * h}",
            lineAbove.maxOf { it.rect.bottom } * h <= 362f,
        )
        assertEquals("Expected 2 words on 'أما بعد:', got: $ammaBaad", 2, ammaBaad.size)
        assertTrue(
            "'أما بعد:' must absorb its own detached hamza at y=386, got topPx=${ammaBaad.minOf { it.rect.top } * h}",
            ammaBaad.minOf { it.rect.top } * h <= 388f,
        )
        assertTrue(ammaBaad.minOf { it.rect.left } >= 975f / w)
    }

    @Test
    fun keepsShortParagraphEndLineAndSuppressesFootnoteRuleBelowIt() {
        // Mirrors real genealogy/footnote layout: full-width lines -> short paragraph-end line
        // ("معد بن عدنان(٣).", ~21% column width, 10px white gap below previous line) ->
        // 1/3-width tilted footnote separator rule -> full-width footnote lines.
        val w = 1280
        val h = 1800
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        fun drawFullLine(by: Int) {
            for (wr in listOf(120..350, 370..600, 620..850, 870..1130)) {
                fillRect(pixels, w, h, wr.first, by, wr.last, by + 6, ink)
                fillRect(pixels, w, h, wr.first + 40, by - 24, wr.first + 44, by, ink)
                fillRect(pixels, w, h, wr.first + 95, by + 7, wr.first + 101, by + 18, ink)
            }
        }

        // Two full-width body lines (baselines 400 and 468, bottom ~487)
        drawFullLine(400)
        drawFullLine(468)

        // Short 3-word paragraph-end line on right side (x=910..1130, baseline 535, top=502, bottom=544)
        for (wr in listOf(910..975, 990..1035, 1050..1130)) {
            fillRect(pixels, w, h, wr.first, 535, wr.last, 540, ink)
            fillRect(pixels, w, h, wr.first + 20, 504, wr.first + 24, 535, ink)
        }
        // Detached lower kasra under short line at y=544..548 (3px gap)
        fillRect(pixels, w, h, 1075, 544, 1082, 548, ink)

        // Gently tilted 2px footnote separator rule on the right (~25% of page width, x=810..1130)
        // with a 1px scan dropout in the middle, sitting between body and footnotes at y=596..599
        for (x in 810..1130) {
            if (x == 960) continue // 1px binarization dropout
            val ry = 596 + ((x - 810) * 2) / 321
            fillRect(pixels, w, h, x, ry, x, ry + 1, ink)
        }

        // Two full-width footnote lines below the rule (baselines 648 and 708)
        drawFullLine(648)
        drawFullLine(708)

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }
            .values
            .sortedBy { grp -> grp.minOf { it.rect.top } }

        assertEquals("Expected 5 text lines (2 body + 1 short end + 2 footnote, zero rule lines), got: ${lines.size}", 5, lines.size)
        val secondBody = lines[1]
        val shortEnd = lines[2]
        val firstFootnote = lines[3]

        assertTrue(
            "Second body line must not absorb short paragraph-end line, got bottomPx=${secondBody.maxOf { it.rect.bottom } * h}",
            secondBody.maxOf { it.rect.bottom } * h <= 492f,
        )
        assertEquals("Short paragraph-end line must keep its 3 words", 3, shortEnd.size)
        assertTrue(
            "Short line must include its lower kasra without extending to footnote rule, got bottomPx=${shortEnd.maxOf { it.rect.bottom } * h}",
            shortEnd.maxOf { it.rect.bottom } * h in 547f..560f,
        )
        assertTrue(
            "First footnote line must start below footnote rule, got topPx=${firstFootnote.minOf { it.rect.top } * h}",
            firstFootnote.minOf { it.rect.top } * h >= 615f,
        )
    }

    @Test
    fun suppressesFootnoteRuleDirectlyBelowFullWidthLineWhilePreservingKashidaWord() {
        // Mirrors Case 2: full-width body line right above a 1/4-page footnote separator rule
        // (~24% of page width), plus a body word stretched with a long thin Arabic kashida ("بــــــــاب").
        val w = 1280
        val h = 1800
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        // Line 0: contains a word with a 215px thin kashida connector bounded by letter stems & dot
        fillRect(pixels, w, h, 140, 250, 360, 256, ink)
        fillRect(pixels, w, h, 140, 226, 146, 256, ink) // left 'ا'/'ب' stem
        fillRect(pixels, w, h, 354, 236, 360, 256, ink) // right 'ب' tooth
        fillRect(pixels, w, h, 350, 260, 356, 265, ink) // dot below 'ب'
        for (wr in listOf(385..620, 645..880, 905..1130)) {
            fillRect(pixels, w, h, wr.first, 244, wr.last, 258, ink)
        }

        // Line 1: last body line before footnote separator (y=290..335)
        for (wr in listOf(140..370, 395..630, 655..890, 915..1130)) {
            fillRect(pixels, w, h, wr.first, 314, wr.last, 322, ink)
            fillRect(pixels, w, h, wr.first + 45, 290, wr.first + 49, 314, ink)
            fillRect(pixels, w, h, wr.first + 110, 323, wr.first + 116, 335, ink)
        }

        // Footnote separator rule 26px below Line 1 (x=825..1130, width=306px = 23.9% of w < old 28%!)
        fillRect(pixels, w, h, 825, 362, 1130, 364, ink)

        // Line 2: first footnote line (y=390..434)
        for (wr in listOf(140..370, 395..630, 655..890, 915..1130)) {
            fillRect(pixels, w, h, wr.first, 414, wr.last, 422, ink)
            fillRect(pixels, w, h, wr.first + 50, 390, wr.first + 54, 414, ink)
            fillRect(pixels, w, h, wr.first + 100, 423, wr.first + 106, 434, ink)
        }

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }
            .values
            .sortedBy { grp -> grp.minOf { it.rect.top } }

        assertEquals("Expected 3 text lines with footnote rule completely ignored, got: ${lines.size}", 3, lines.size)
        // Kashida word on Line 0 must stay intact as 1 unbroken word spanning 140..360
        assertEquals("Line 0 must preserve all 4 words including stretched kashida word", 4, lines[0].size)
        val kashidaWord = lines[0].minBy { it.rect.left }
        assertTrue(kashidaWord.rect.left <= 142f / w && kashidaWord.rect.right >= 358f / w)

        // Line 1 (last body line) must stop at ~336px and NEVER stretch down to the footnote rule at y=364
        val lastBodyBottomPx = lines[1].maxOf { it.rect.bottom } * h
        assertTrue("Last body line must not absorb footnote separator rule, got bottomPx=$lastBodyBottomPx", lastBodyBottomPx <= 340f)
    }

    @Test
    fun separatesShortParagraphEndLineWhenUpperLineLeftDescendersOverlapVertically() {
        // Zero global empty row between full-width Line 1 and short RTL Line 2: Line 1's lower
        // descenders/kasras on the left half (x=130..680) reach y=506 while short Line 2's
        // ascenders on the right (x=930..1120) start at y=500.
        val w = 1280
        val h = 1800
        val pixels = blankPage(w, h, 0xFFFFFF)
        val ink = 0x111111

        // Line 0 & Line 1: full-width lines (baselines 400 and 468)
        for (by in listOf(400, 468)) {
            for (wr in listOf(120..350, 375..610, 635..870, 895..1120)) {
                fillRect(pixels, w, h, wr.first, by, wr.last, by + 12, ink)
                fillRect(pixels, w, h, wr.first + 40, by - 18, wr.first + 45, by, ink)
            }
        }
        // Heavy lower descenders/tashkeel under Line 1 across left/middle strips (reaching y=506!)
        for (x in 135..760 step 24) {
            fillRect(pixels, w, h, x, 481, x + 7, 506, ink)
        }

        // Short Line 2 on right side (x=940..1120, ascenders y=500..535 overlapping y=500..506, baseline 536..547)
        fillRect(pixels, w, h, 940, 536, 1020, 547, ink)
        fillRect(pixels, w, h, 1038, 536, 1120, 547, ink)
        fillRect(pixels, w, h, 980, 500, 985, 536, ink)
        fillRect(pixels, w, h, 1090, 500, 1095, 536, ink)

        val boxes = detector.detectFromArgb(pixels, w, h)
        val lines = boxes.groupBy { Triple(it.bandIndex, it.columnLeft, it.lineIndex) }
            .values
            .sortedBy { grp -> grp.minOf { it.rect.top } }

        assertEquals("Expected 3 distinct lines despite Y-overlap with left-side descenders, got: ${lines.size}", 3, lines.size)
        assertEquals(2, lines[2].size)
        assertTrue(lines[2].minOf { it.rect.left } >= 930f / w)
        assertTrue("Line 1 must not stretch down to Line 2 baseline", lines[1].maxOf { it.rect.bottom } * h <= 512f)
    }
}
