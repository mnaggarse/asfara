package com.mnaggarse.asfara.core.readerengine.ocr

import com.mnaggarse.asfara.core.model.NormalizedRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionLineCropperTest {

    @Test
    fun computePaddedLineRegions_padsSingleLineWithinUnitBounds() {
        val input = listOf(NormalizedRect(0.001f, 0.20f, 0.999f, 0.24f))
        val out = SelectionLineCropper.computePaddedLineRegions(input)
        assertEquals(1, out.size)
        val r = out[0]
        assertTrue(r.left == 0f)
        assertTrue(r.right == 1f)
        assertTrue(r.top < 0.20f && r.top >= 0f)
        assertTrue(r.bottom > 0.24f && r.bottom <= 1f)
    }

    @Test
    fun computePaddedLineRegions_preventsOverlapBetweenAdjacentSelectedLines() {
        val line0 = NormalizedRect(0.10f, 0.20f, 0.90f, 0.23f)
        val line1 = NormalizedRect(0.10f, 0.234f, 0.90f, 0.264f)
        val out = SelectionLineCropper.computePaddedLineRegions(listOf(line0, line1))
        assertEquals(2, out.size)
        assertTrue(
            "Adjacent padded line regions must not overlap vertically: ${out[0]} vs ${out[1]}",
            out[0].bottom <= out[1].top + 1e-5f,
        )
        val union = SelectionLineCropper.unionRegion(out)
        assertNotNull(union)
        assertTrue(union!!.top <= out[0].top && union.bottom >= out[1].bottom)
    }
}
