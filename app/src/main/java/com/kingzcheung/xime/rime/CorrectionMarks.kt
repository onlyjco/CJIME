package com.kingzcheung.xime.rime

/**
 * How a corrected candidate's pinyin differs from what was typed, letter by letter.
 *
 * The engine reports a corrected candidate's syllables as "typed=correct" (corrected) or "typed"
 * (kept as typed), space separated. Each corrected syllable is aligned with optimal string
 * alignment (insert, delete, replace, swap of two neighbours, each costing 1). Pure and
 * platform free so the Windows client can share the same rule.
 */
sealed interface CorrectionMark {
    /** Typed and correct agree. */
    data class Keep(val letter: Char) : CorrectionMark
    /** Typed one letter too many: shown struck through. */
    data class Extra(val letter: Char) : CorrectionMark
    /** Left a letter out: shown added in red. */
    data class Missing(val letter: Char) : CorrectionMark
    /** Typed a wrong letter: struck through, the right one shown with it. */
    data class Replace(val typed: Char, val correct: Char) : CorrectionMark
    /** Typed two neighbours the wrong way round; [correct] is the right order. */
    data class Swap(val correct: String) : CorrectionMark
    /** Boundary between syllables. */
    data object Gap : CorrectionMark
}

object CorrectionMarks {
    /** The engine's typed side is already keys; its corrected side is dictionary pinyin. */
    fun doublePinyin(marks: String, scheme: com.kingzcheung.xime.settings.DoublePinyinScheme): String =
        marks.split(' ').joinToString(" ") { syllable ->
            val eq = syllable.indexOf('=')
            if (eq < 0) syllable else {
                val corrected = syllable.substring(eq + 1)
                syllable.substring(0, eq + 1) + (scheme.code(corrected.lowercase().replace('ü', 'v')) ?: corrected)
            }
        }

    /** Map changes in the two keys back onto their corresponding pinyin components. */
    fun doublePinyinFull(marks: String, scheme: com.kingzcheung.xime.settings.DoublePinyinScheme): List<CorrectionMark> = buildList {
        marks.trim().split(' ').filter { it.isNotEmpty() }.forEachIndexed { index, syllable ->
            if (index > 0) add(CorrectionMark.Gap)
            val eq = syllable.indexOf('=')
            if (eq < 0) { syllable.forEach { add(CorrectionMark.Keep(it)) }; return@forEachIndexed }
            val typed = syllable.substring(0, eq)
            val correct = syllable.substring(eq + 1)
            val keys = scheme.code(correct.lowercase().replace('ü', 'v'))
            if (keys == null) { addAll(align(typed, correct)); return@forEachIndexed }
            val initialLength = if (correct.startsWith("zh") || correct.startsWith("ch") || correct.startsWith("sh")) 2 else 1
            correct.forEachIndexed { letterIndex, letter ->
                val keyIndex = if (letterIndex < initialLength) 0 else 1
                if (typed.length == 2 && typed[keyIndex] == keys[keyIndex]) add(CorrectionMark.Keep(letter))
                else add(CorrectionMark.Missing(letter))
            }
        }
    }

    fun parse(marks: String): List<CorrectionMark> {
        if (marks.isBlank()) return emptyList()
        val result = ArrayList<CorrectionMark>()
        marks.trim().split(' ').filter { it.isNotEmpty() }.forEachIndexed { i, syllable ->
            if (i > 0) result += CorrectionMark.Gap
            val eq = syllable.indexOf('=')
            if (eq < 0) syllable.forEach { result += CorrectionMark.Keep(it) }
            else result += align(syllable.substring(0, eq), syllable.substring(eq + 1))
        }
        return result
    }

    /**
     * 输入框模式纠错原地标红（做法 A）：不改变输入框实际显示文本与字符长度，
     * 返回 [displayText] 中被纠错改动（替换/多余/换位，或漏打邻近字符）的字符区间。
     */
    fun inputBoxErrorRanges(
        displayText: String,
        marks: String,
        doublePinyinScheme: com.kingzcheung.xime.settings.DoublePinyinScheme? = null,
        doublePinyinRawKeys: Boolean = false,
    ): List<IntRange> {
        if (displayText.isEmpty() || marks.isBlank()) return emptyList()
        val effectiveMarks = if (doublePinyinScheme != null && doublePinyinRawKeys) {
            doublePinyin(marks, doublePinyinScheme)
        } else {
            marks
        }
        val useDecodedDoublePinyin = doublePinyinScheme != null && !doublePinyinRawKeys
        val syllables = effectiveMarks.trim().split(' ').filter { it.isNotEmpty() }
        if (syllables.isEmpty()) return emptyList()

        // 收集每个音节期望在 displayText 中出现的字符及其是否标红
        val expectedChars = ArrayList<Pair<Char, Boolean>>()
        if (useDecodedDoublePinyin) {
            val fullMarks = doublePinyinFull(marks, doublePinyinScheme!!)
            for (m in fullMarks) {
                when (m) {
                    is CorrectionMark.Keep -> expectedChars += m.letter.lowercaseChar() to false
                    is CorrectionMark.Missing -> expectedChars += m.letter.lowercaseChar() to true
                    is CorrectionMark.Replace -> expectedChars += m.correct.lowercaseChar() to true
                    is CorrectionMark.Swap -> m.correct.forEach { expectedChars += it.lowercaseChar() to true }
                    is CorrectionMark.Extra, CorrectionMark.Gap -> Unit
                }
            }
        } else {
            for (syllable in syllables) {
                val eq = syllable.indexOf('=')
                if (eq < 0) {
                    syllable.forEach { expectedChars += it.lowercaseChar() to false }
                    continue
                }
                val typed = syllable.substring(0, eq)
                val correct = syllable.substring(eq + 1)
                val aligned = align(typed, correct)
                val startIdx = expectedChars.size
                val missingAt = ArrayList<Int>()
                for (m in aligned) {
                    when (m) {
                        is CorrectionMark.Keep -> expectedChars += m.letter.lowercaseChar() to false
                        is CorrectionMark.Replace -> expectedChars += m.typed.lowercaseChar() to true
                        is CorrectionMark.Extra -> expectedChars += m.letter.lowercaseChar() to true
                        is CorrectionMark.Swap -> {
                            val localStart = expectedChars.size - startIdx
                            if (localStart + 1 < typed.length) {
                                expectedChars += typed[localStart].lowercaseChar() to true
                                expectedChars += typed[localStart + 1].lowercaseChar() to true
                            }
                        }
                        is CorrectionMark.Missing -> missingAt += (expectedChars.size - startIdx)
                        CorrectionMark.Gap -> Unit
                    }
                }
                val endIdx = expectedChars.size
                if (endIdx > startIdx) {
                    for (relPos in missingAt) {
                        val markIdx = (startIdx + (relPos - 1).coerceAtLeast(0)).coerceIn(startIdx, endIdx - 1)
                        expectedChars[markIdx] = expectedChars[markIdx].first to true
                    }
                }
            }
        }
        if (expectedChars.none { it.second }) return emptyList()

        // 将期望字母序列与 displayText 尾部对齐（跳过已上屏汉字、空格、分词符等非字母）
        val letterPositions = ArrayList<Int>(displayText.length)
        for (i in displayText.indices) {
            val ch = displayText[i]
            if (ch in 'a'..'z' || ch in 'A'..'Z' || ch == ';') {
                letterPositions += i
            }
        }
        if (letterPositions.size < expectedChars.size) return emptyList()
        val offset = letterPositions.size - expectedChars.size
        for (k in expectedChars.indices) {
            val actualChar = displayText[letterPositions[offset + k]].lowercaseChar()
            if (actualChar != expectedChars[k].first) return emptyList()
        }

        val rawIndices = expectedChars.indices
            .filter { expectedChars[it].second }
            .map { letterPositions[offset + it] }
        if (rawIndices.isEmpty()) return emptyList()

        val merged = ArrayList<IntRange>()
        var rangeStart = rawIndices[0]
        var rangeEnd = rawIndices[0]
        for (idx in 1 until rawIndices.size) {
            val cur = rawIndices[idx]
            if (cur == rangeEnd + 1) {
                rangeEnd = cur
            } else {
                merged += rangeStart..rangeEnd
                rangeStart = cur
                rangeEnd = cur
            }
        }
        merged += rangeStart..rangeEnd
        return merged
    }

    fun align(typed: String, correct: String): List<CorrectionMark> {
        val n = typed.length
        val m = correct.length
        val d = Array(n + 1) { IntArray(m + 1) }
        for (i in 0..n) d[i][0] = i
        for (j in 0..m) d[0][j] = j
        for (i in 1..n) for (j in 1..m) {
            var best = minOf(
                d[i - 1][j] + 1,
                d[i][j - 1] + 1,
                d[i - 1][j - 1] + if (typed[i - 1] == correct[j - 1]) 0 else 1,
            )
            if (i > 1 && j > 1 && typed[i - 1] == correct[j - 2] && typed[i - 2] == correct[j - 1] &&
                typed[i - 1] != typed[i - 2]
            ) best = minOf(best, d[i - 2][j - 2] + 1)
            d[i][j] = best
        }
        val out = ArrayList<CorrectionMark>()
        var i = n
        var j = m
        while (i > 0 || j > 0) {
            when {
                i > 0 && j > 0 && typed[i - 1] == correct[j - 1] && d[i][j] == d[i - 1][j - 1] -> {
                    out += CorrectionMark.Keep(typed[i - 1]); i--; j--
                }
                i > 1 && j > 1 && typed[i - 1] == correct[j - 2] && typed[i - 2] == correct[j - 1] &&
                    typed[i - 1] != typed[i - 2] && d[i][j] == d[i - 2][j - 2] + 1 -> {
                    out += CorrectionMark.Swap(correct.substring(j - 2, j)); i -= 2; j -= 2
                }
                i > 0 && j > 0 && d[i][j] == d[i - 1][j - 1] + 1 -> {
                    out += CorrectionMark.Replace(typed[i - 1], correct[j - 1]); i--; j--
                }
                j > 0 && d[i][j] == d[i][j - 1] + 1 -> {
                    out += CorrectionMark.Missing(correct[j - 1]); j--
                }
                else -> {
                    out += CorrectionMark.Extra(typed[i - 1]); i--
                }
            }
        }
        return out.asReversed()
    }
}
