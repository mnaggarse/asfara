package com.mnaggarse.asfara.core.readerengine.ocr

import android.graphics.Bitmap

/**
 * Minimal abstraction for offline OCR recognition of cropped scanned PDF text lines.
 */
fun interface ScannedTextRecognizer {
    /** Recognizes cropped text-line bitmaps (already rendered in standard Day colors). */
    suspend fun recognizeLines(lineBitmaps: List<Bitmap>): List<String>
}
