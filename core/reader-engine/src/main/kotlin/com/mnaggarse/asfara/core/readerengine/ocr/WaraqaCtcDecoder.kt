package com.mnaggarse.asfara.core.readerengine.ocr

/**
 * Greedy CTC decoder for Waraqa v1 (class 0 = blank, classes 1..N map to `alphabet[k - 1]`),
 * followed by visual-to-logical UAX #9 BiDi conversion via [WaraqaBidi].
 */
internal class WaraqaCtcDecoder(
    private val alphabet: List<String>,
) {
    val numClasses: Int = alphabet.size + 1

    /**
     * Decodes a `[timeSteps, numClasses]` flattened or nested frame array into logical text.
     */
    fun decode(logprobs: Array<FloatArray>, length: Int = logprobs.size): String {
        val visual = decodeVisual(logprobs, length).trim()
        if (visual.isEmpty()) return ""
        return WaraqaBidi.logicalFromVisual(visual).trim()
    }

    internal fun decodeVisual(logprobs: Array<FloatArray>, length: Int = logprobs.size): String {
        val validSteps = length.coerceIn(0, logprobs.size)
        val sb = StringBuilder()
        var previous = 0
        for (t in 0 until validSteps) {
            val frame = logprobs[t]
            var bestIdx = 0
            var bestVal = Float.NEGATIVE_INFINITY
            val limit = minOf(frame.size, numClasses)
            for (c in 0 until limit) {
                val v = frame[c]
                if (v > bestVal) {
                    bestVal = v
                    bestIdx = c
                }
            }
            if (bestIdx != 0 && bestIdx != previous) {
                sb.append(alphabet[bestIdx - 1])
            }
            previous = bestIdx
        }
        return sb.toString()
    }
}
