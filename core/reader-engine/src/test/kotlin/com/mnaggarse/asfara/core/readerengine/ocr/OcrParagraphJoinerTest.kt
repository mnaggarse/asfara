package com.mnaggarse.asfara.core.readerengine.ocr

import com.mnaggarse.asfara.core.model.DetectedWordBox
import com.mnaggarse.asfara.core.model.NormalizedRect
import org.junit.Assert.assertEquals
import org.junit.Test

class OcrParagraphJoinerTest {

    private fun lineBox(
        lineIndex: Int,
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
        bandIndex: Int = 0,
        columnLeft: Float = 0.10f,
    ): DetectedWordBox = DetectedWordBox(
        rect = NormalizedRect(left, top, right, bottom),
        bandIndex = bandIndex,
        columnLeft = columnLeft,
        lineIndex = lineIndex,
    )

    @Test
    fun joinsFullWidthWrappedArabicLinesWithSpace_includingColonAtLineEnd() {
        val allBoxes = listOf(
            lineBox(0, 0.10f, 0.90f, 0.10f, 0.13f),
            lineBox(1, 0.10f, 0.90f, 0.145f, 0.175f),
            lineBox(2, 0.10f, 0.90f, 0.19f, 0.22f),
            lineBox(3, 0.10f, 0.90f, 0.235f, 0.265f),
        )
        // Even a partial selection inside lines 0 and 1 must still join with a space because
        // full-line geometry from allPageBoxes shows the lines wrap across the column.
        val selectedQuads = listOf(
            NormalizedRect(0.25f, 0.10f, 0.75f, 0.13f),
            NormalizedRect(0.20f, 0.145f, 0.80f, 0.175f),
            NormalizedRect(0.10f, 0.19f, 0.90f, 0.22f),
        )
        val texts = listOf(
            "الأعراب الذين قالوا آمنّا فقال",
            "جلّ وعلا مخاطبًا رسوله إلى قوله:",
            "﴿قل أتعلمون الله بدينكم﴾",
        )
        val joined = OcrParagraphJoiner.joinLines(texts, selectedQuads, allBoxes, defaultRtl = true)
        assertEquals(
            "الأعراب الذين قالوا آمنّا فقال جلّ وعلا مخاطبًا رسوله إلى قوله: ﴿قل أتعلمون الله بدينكم﴾",
            joined,
        )
    }

    @Test
    fun preservesNewlineForShortLineIndentAndExtraGap() {
        val allBoxes = listOf(
            lineBox(0, 0.10f, 0.90f, 0.10f, 0.13f), // full width
            lineBox(1, 0.52f, 0.90f, 0.145f, 0.175f), // short paragraph-ending line
            lineBox(2, 0.10f, 0.84f, 0.19f, 0.22f), // indented RTL paragraph start
            lineBox(3, 0.10f, 0.90f, 0.235f, 0.265f), // continuation
            lineBox(4, 0.10f, 0.90f, 0.30f, 0.33f), // extra vertical gap -> new paragraph
        )
        val quads = allBoxes.map { it.rect }
        val texts = listOf(
            "الشافعي ولا أحمد ولا أبي حنيفة",
            "إلا إذا وافق الدليل.",
            "ثالثًا: النية محلها القلب ولا يجوز",
            "التلفظ بها كما نص عليه العلماء",
            "والدليل على ذلك ما جاء في الحديث",
        )
        val joined = OcrParagraphJoiner.joinLines(texts, quads, allBoxes, defaultRtl = true)
        assertEquals(
            "الشافعي ولا أحمد ولا أبي حنيفة إلا إذا وافق الدليل.\n" +
                "ثالثًا: النية محلها القلب ولا يجوز التلفظ بها كما نص عليه العلماء\n" +
                "والدليل على ذلك ما جاء في الحديث",
            joined,
        )
    }

    @Test
    fun preservesNewlineForListMarkersAndDifferentColumns() {
        val allBoxes = listOf(
            lineBox(0, 0.52f, 0.92f, 0.10f, 0.13f, columnLeft = 0.52f),
            lineBox(1, 0.52f, 0.92f, 0.145f, 0.175f, columnLeft = 0.52f),
            lineBox(2, 0.52f, 0.92f, 0.19f, 0.22f, columnLeft = 0.52f),
            lineBox(0, 0.08f, 0.46f, 0.10f, 0.13f, columnLeft = 0.08f),
        )
        val quads = allBoxes.map { it.rect }
        val texts = listOf(
            "١- المسألة الأولى في الطهارة",
            "٢- المسألة الثانية في الصلاة",
            "وتفصيل ذلك في بابها",
            "بداية العمود الثاني",
        )
        val joined = OcrParagraphJoiner.joinLines(texts, quads, allBoxes, defaultRtl = true)
        assertEquals(
            "١- المسألة الأولى في الطهارة\n" +
                "٢- المسألة الثانية في الصلاة وتفصيل ذلك في بابها\n" +
                "بداية العمود الثاني",
            joined,
        )
    }

    @Test
    fun joinsHyphenatedEnglishWordAndFallsBackWithoutPageBoxes() {
        val joinedHyphen = OcrParagraphJoiner.joinLines(
            lines = listOf("This is an inter-", "national standard."),
            quadRects = listOf(
                NormalizedRect(0.10f, 0.10f, 0.90f, 0.13f),
                NormalizedRect(0.10f, 0.145f, 0.45f, 0.175f),
            ),
            allPageBoxes = emptyList(),
            defaultRtl = false,
        )
        assertEquals("This is an international standard.", joinedHyphen)
    }
}
