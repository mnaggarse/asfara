package com.mnaggarse.asfara.core.readerengine.ocr

/**
 * Pure-Kotlin port of Waraqa's UAX #9 visual-to-logical BiDi converter (`src/waraqa/bidi.py`).
 *
 * Waraqa reads text lines left-to-right, outputting characters in visual display order. This helper
 * restores logical reading order while keeping Quranic ornate parentheses (`﴾` U+FD3E, `﴿` U+FD3F)
 * unmirrored and round-tripping mixed Arabic/digits/brackets identically to training.
 */
internal object WaraqaBidi {

    private val MIRROR = mapOf(
        '(' to ')',
        ')' to '(',
        '[' to ']',
        ']' to '[',
        '{' to '}',
        '}' to '{',
        '<' to '>',
        '>' to '<',
        '«' to '»',
        '»' to '«',
        '‹' to '›',
        '›' to '‹',
    )

    private val BRACKETS = mapOf(
        '(' to ')',
        '[' to ']',
        '{' to '}',
    )

    private val CLOSE_BRACKETS = setOf(')', ']', '}')
    private val ARABIC_PUNCT = setOf('،', '؛', '؟', '«', '»')

    fun logicalFromVisual(visual: String): String {
        if (!hasRtl(visual)) return visual
        val candidates = listOf(
            islands(visual, digitsJoin = true),
            reverseRuns(visual),
            islands(visual, digitsJoin = false),
        )
        for (base in intArrayOf(1, 0)) {
            for (candidate in candidates) {
                if (visualLabel(candidate, base) == visual) return candidate
            }
        }
        return candidates[0]
    }

    fun visualLabel(text: String, base: Int = 1): String {
        val levels = bidiLevels(text, base)
        val order = visualOrder(levels)
        val sb = StringBuilder(text.length)
        for (i in order) {
            val ch = text[i]
            sb.append(if (levels[i] % 2 != 0) MIRROR[ch] ?: ch else ch)
        }
        return sb.toString()
    }

    private fun bidiClass(ch: Char): String = when (Character.getDirectionality(ch)) {
        Character.DIRECTIONALITY_LEFT_TO_RIGHT -> "L"
        Character.DIRECTIONALITY_RIGHT_TO_LEFT -> "R"
        Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> "AL"
        Character.DIRECTIONALITY_EUROPEAN_NUMBER -> "EN"
        Character.DIRECTIONALITY_EUROPEAN_NUMBER_SEPARATOR -> "ES"
        Character.DIRECTIONALITY_EUROPEAN_NUMBER_TERMINATOR -> "ET"
        Character.DIRECTIONALITY_ARABIC_NUMBER -> "AN"
        Character.DIRECTIONALITY_COMMON_NUMBER_SEPARATOR -> "CS"
        Character.DIRECTIONALITY_NONSPACING_MARK -> "NSM"
        Character.DIRECTIONALITY_BOUNDARY_NEUTRAL -> "BN"
        Character.DIRECTIONALITY_PARAGRAPH_SEPARATOR -> "B"
        Character.DIRECTIONALITY_SEGMENT_SEPARATOR -> "S"
        Character.DIRECTIONALITY_WHITESPACE -> "WS"
        else -> "ON"
    }

    private fun bidiLevels(text: String, base: Int = 1): IntArray {
        val n = text.length
        if (n == 0) return IntArray(0)
        val types = Array(n) { bidiClass(text[it]) }
        val real = ArrayList<Int>(n)
        for (i in 0 until n) if (types[i] != "BN") real.add(i)
        val t = Array(real.size) { types[real[it]] }
        val sos = if (base % 2 != 0) "R" else "L"
        val embedding = sos

        // W1: non-spacing marks take previous type
        for (k in t.indices) {
            if (t[k] == "NSM") t[k] = if (k > 0) t[k - 1] else sos
        }
        // W2: EN following AL becomes AN
        var last = sos
        for (k in t.indices) {
            when {
                t[k] == "R" || t[k] == "L" || t[k] == "AL" -> last = t[k]
                t[k] == "EN" && last == "AL" -> t[k] = "AN"
            }
        }
        // W3: AL -> R
        for (k in t.indices) if (t[k] == "AL") t[k] = "R"
        // W4: separators between numbers
        for (k in 1 until t.size - 1) {
            if (t[k] == "ES" && t[k - 1] == "EN" && t[k + 1] == "EN") {
                t[k] = "EN"
            } else if (t[k] == "CS" && t[k - 1] == t[k + 1] && (t[k - 1] == "EN" || t[k - 1] == "AN")) {
                t[k] = t[k - 1]
            }
        }
        // W5: terminators adjacent to EN become EN
        for ((start, end) in runs(t.size) { t[it] == "ET" }) {
            if ((start > 0 && t[start - 1] == "EN") || (end < t.size && t[end] == "EN")) {
                for (k in start until end) t[k] = "EN"
            }
        }
        // W6: remaining separators/terminators become ON
        for (k in t.indices) {
            if (t[k] == "ES" || t[k] == "ET" || t[k] == "CS") t[k] = "ON"
        }
        // W7: EN following L becomes L
        last = sos
        for (k in t.indices) {
            when {
                t[k] == "R" || t[k] == "L" -> last = t[k]
                t[k] == "EN" && last == "L" -> t[k] = "L"
            }
        }

        // N0: paired brackets adopt the direction inside them
        val chars = CharArray(real.size) { text[real[it]] }
        val pairs = bracketPairs(chars, t).sortedWith(compareBy({ it.first }, { it.second }))
        for ((openIdx, closeIdx) in pairs) {
            val inside = HashSet<String>()
            for (k in (openIdx + 1) until closeIdx) {
                strong(t[k])?.let { inside.add(it) }
            }
            if (inside.isEmpty()) continue
            val dir = if (embedding in inside) {
                embedding
            } else {
                var before = sos
                for (q in (openIdx - 1) downTo 0) {
                    val s = strong(t[q])
                    if (s != null) {
                        before = s
                        break
                    }
                }
                before
            }
            t[openIdx] = dir
            t[closeIdx] = dir
        }

        // N1, N2: neutrals
        for ((start, end) in runs(t.size) { isNeutral(t[it]) }) {
            val before = if (start > 0) asStrong(t[start - 1]) else sos
            val after = if (end < t.size) asStrong(t[end]) else sos
            val fill = if (before == after) before else embedding
            for (k in start until end) t[k] = fill
        }

        // I1, I2: resolved embedding levels
        val levels = IntArray(n) { base }
        for (idx in real.indices) {
            val x = t[idx]
            val lvl = if (base % 2 == 0) {
                base + when (x) {
                    "R" -> 1
                    "AN", "EN" -> 2
                    else -> 0
                }
            } else {
                base + if (x == "L" || x == "EN" || x == "AN") 1 else 0
            }
            levels[real[idx]] = lvl
        }
        // Boundary neutrals inherit neighbor level
        for (i in 0 until n) {
            if (types[i] == "BN") {
                levels[i] = when {
                    i > 0 -> levels[i - 1]
                    i + 1 < n -> levels[i + 1]
                    else -> base
                }
            }
        }
        // L1: trailing whitespace resets to base level
        var i = n - 1
        while (i >= 0 && (types[i] == "WS" || types[i] == "BN")) {
            levels[i] = base
            i--
        }
        return levels
    }

    private fun visualOrder(levels: IntArray): IntArray {
        val order = IntArray(levels.size) { it }
        var maxLvl = 0
        var minOdd = Int.MAX_VALUE
        for (lvl in levels) {
            if (lvl > maxLvl) maxLvl = lvl
            if (lvl % 2 != 0 && lvl < minOdd) minOdd = lvl
        }
        if (minOdd == Int.MAX_VALUE) return order
        for (lvl in maxLvl downTo minOdd) {
            for ((start, end) in runs(order.size) { levels[order[it]] >= lvl }) {
                reverseSlice(order, start, end)
            }
        }
        return order
    }

    private fun reverseSlice(arr: IntArray, start: Int, endExclusive: Int) {
        var l = start
        var r = endExclusive - 1
        while (l < r) {
            val tmp = arr[l]
            arr[l] = arr[r]
            arr[r] = tmp
            l++
            r--
        }
    }

    private fun strong(x: String): String? = when (x) {
        "R", "EN", "AN" -> "R"
        "L" -> "L"
        else -> null
    }

    private fun asStrong(x: String): String = when (x) {
        "R", "EN", "AN" -> "R"
        else -> x
    }

    private fun isNeutral(x: String): Boolean = x == "B" || x == "S" || x == "WS" || x == "ON"

    private inline fun runs(size: Int, predicate: (Int) -> Boolean): List<Pair<Int, Int>> {
        val out = mutableListOf<Pair<Int, Int>>()
        var start = -1
        for (k in 0 until size) {
            if (predicate(k)) {
                if (start < 0) start = k
            } else if (start >= 0) {
                out.add(start to k)
                start = -1
            }
        }
        if (start >= 0) out.add(start to size)
        return out
    }

    private fun bracketPairs(chars: CharArray, types: Array<String>): List<Pair<Int, Int>> {
        val stack = ArrayList<Pair<Char, Int>>()
        val pairs = ArrayList<Pair<Int, Int>>()
        for (k in chars.indices) {
            if (types[k] != "ON") continue
            val ch = chars[k]
            val closing = BRACKETS[ch]
            if (closing != null) {
                if (stack.size < 63) stack.add(closing to k)
            } else if (ch in CLOSE_BRACKETS) {
                for (depth in stack.lastIndex downTo 0) {
                    if (stack[depth].first == ch) {
                        pairs.add(stack[depth].second to k)
                        while (stack.size > depth) stack.removeAt(stack.lastIndex)
                        break
                    }
                }
            }
        }
        return pairs
    }

    private fun hasRtl(s: String): Boolean {
        for (ch in s) {
            val c = bidiClass(ch)
            if (c == "R" || c == "AL") return true
        }
        for (ch in s) {
            if (bidiClass(ch) == "L") return false
        }
        for (ch in s) {
            if (bidiClass(ch) == "AN" || ch in ARABIC_PUNCT) return true
        }
        return false
    }

    private fun reverseRuns(visual: String): String {
        val reversed = CharArray(visual.length) { idx ->
            val ch = visual[visual.lastIndex - idx]
            MIRROR[ch] ?: ch
        }
        val revStr = String(reversed)
        val levels = bidiLevels(revStr, 1)
        val out = StringBuilder(reversed.size)
        var i = 0
        while (i < reversed.size) {
            if (levels[i] % 2 == 0) {
                var j = i
                while (j < reversed.size && levels[j] % 2 == 0) j++
                for (k in j - 1 downTo i) {
                    val ch = reversed[k]
                    out.append(MIRROR[ch] ?: ch)
                }
                i = j
            } else {
                out.append(reversed[i])
                i++
            }
        }
        return out.toString()
    }

    private fun islands(visual: String, digitsJoin: Boolean): String {
        val n = visual.length
        val kinds = Array(n) { idx ->
            val b = bidiClass(visual[idx])
            when {
                b == "L" || (digitsJoin && (b == "EN" || b == "AN")) -> "ltr"
                b == "R" || b == "AL" -> "rtl"
                b == "EN" || b == "AN" -> "digit"
                else -> "neutral"
            }
        }
        val tokens = ArrayList<String>()
        var i = 0
        while (i < n) {
            val k = kinds[i]
            if (k == "ltr" || k == "digit") {
                var j = i
                var last = i
                while (j < n && kinds[j] != "rtl" && !((kinds[j] == "ltr" || kinds[j] == "digit") && kinds[j] != k)) {
                    if (kinds[j] == k) last = j
                    j++
                }
                while (last + 1 < n && visual[last + 1] in CLOSE_BRACKETS && openBrackets(visual.substring(i, last + 1)) > 0) {
                    last++
                }
                tokens.add(visual.substring(i, last + 1))
                i = last + 1
            } else {
                val ch = visual[i]
                tokens.add((MIRROR[ch] ?: ch).toString())
                i++
            }
        }
        val sb = StringBuilder(n)
        for (idx in tokens.lastIndex downTo 0) sb.append(tokens[idx])
        return sb.toString()
    }

    private fun openBrackets(s: String): Int {
        var balance = 0
        for (ch in s) {
            when (ch) {
                '(', '[', '{' -> balance++
                ')', ']', '}' -> balance--
            }
        }
        return balance
    }
}
