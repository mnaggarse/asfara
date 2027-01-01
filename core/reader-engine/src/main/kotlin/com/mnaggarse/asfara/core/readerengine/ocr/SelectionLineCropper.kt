package com.mnaggarse.asfara.core.readerengine.ocr

import com.mnaggarse.asfara.core.model.NormalizedRect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Expands selected line rectangles slightly so edge dots and stacked Arabic diacritics are never
 * clipped before OCR, while clamping vertical expansion between adjacent selected lines so neighbor
 * baselines never bleed into a crop.
 */
object SelectionLineCropper {

    fun computePaddedLineRegions(quadRects: List<NormalizedRect>): List<NormalizedRect> {
        if (quadRects.isEmpty()) return emptyList()
        return quadRects.mapIndexed { idx, cur ->
            val h = cur.height.coerceAtLeast(1e-4f)
            val padX = (h * 0.28f).coerceAtLeast(0.004f)
            val padY = (h * 0.14f).coerceAtLeast(0.002f)

            var top = (cur.top - padY).coerceIn(0f, 1f)
            var bottom = (cur.bottom + padY).coerceIn(0f, 1f)
            val left = (cur.left - padX).coerceIn(0f, 1f)
            val right = (cur.right + padX).coerceIn(0f, 1f)
            val curCy = (cur.top + cur.bottom) * 0.5f

            for (otherIdx in quadRects.indices) {
                if (otherIdx == idx) continue
                val other = quadRects[otherIdx]
                val xOverlap = min(right, other.right) - max(left, other.left)
                if (xOverlap <= 0f) continue
                val otherCy = (other.top + other.bottom) * 0.5f
                if (otherCy < curCy && abs(otherCy - curCy) > h * 0.25f) {
                    val mid = (other.bottom + cur.top) * 0.5f
                    if (mid > top) top = mid.coerceAtMost(cur.top)
                } else if (otherCy > curCy && abs(otherCy - curCy) > h * 0.25f) {
                    val mid = (cur.bottom + other.top) * 0.5f
                    if (mid < bottom) bottom = mid.coerceAtLeast(cur.bottom)
                }
            }

            NormalizedRect(
                left = left,
                top = top.coerceIn(0f, 0.9999f),
                right = right.coerceAtLeast(left + 0.0001f).coerceAtMost(1f),
                bottom = bottom.coerceAtLeast(top + 0.0001f).coerceAtMost(1f),
            )
        }
    }

    fun unionRegion(rects: List<NormalizedRect>): NormalizedRect? {
        if (rects.isEmpty()) return null
        return NormalizedRect(
            left = rects.minOf { it.left }.coerceIn(0f, 0.9999f),
            top = rects.minOf { it.top }.coerceIn(0f, 0.9999f),
            right = rects.maxOf { it.right }.coerceIn(0.0001f, 1f),
            bottom = rects.maxOf { it.bottom }.coerceIn(0.0001f, 1f),
        )
    }
}
