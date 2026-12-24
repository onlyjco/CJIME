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
    /** Keep only syllables that changed (`typed=correct`), used for compact candidate-side hints. */
    fun compactChangedOnly(marks: String): String =
        marks.trim().split(' ').filter { it.isNotEmpty() && '=' in it }.joinToString(" ")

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
     * 编码区 / 输入框模式纠错原地标红（做法 A）：不改变实际显示文本与字符长度，
     * 返回 [displayText] 中被纠错改动的字符区间：
     * - Replace / Extra / Swap 精确标红出错字符；
     * - Missing（漏打）在全拼下按出错的声母或韵母段标红（如 chen->cheng 标红 en），跨界或无法拆分时标红整音节；
     * - 双拼显示全拼（[doublePinyinScheme] != null && ![doublePinyinRawKeys]）时，对比实际敲的两键与正确两键，
     *   按第 1 键（声母）/ 第 2 键（韵母）映射到 [displayText] 对应音节的声韵段（两键都错或无法拆开标整音节）。
     */
    fun inputBoxErrorRanges(
        displayText: String,
        marks: String,
        doublePinyinScheme: com.kingzcheung.xime.settings.DoublePinyinScheme? = null,
        doublePinyinRawKeys: Boolean = false,
    ): List<IntRange> {
        if (displayText.isEmpty() || marks.isBlank()) return emptyList()
        if (doublePinyinScheme != null && !doublePinyinRawKeys) {
            return doublePinyinFullErrorRanges(displayText, marks, doublePinyinScheme)
        }
        val effectiveMarks = if (doublePinyinScheme != null) doublePinyin(marks, doublePinyinScheme) else marks
        val syllables = effectiveMarks.trim().split(' ').filter { it.isNotEmpty() }
        if (syllables.isEmpty()) return emptyList()

        // 收集每个音节期望在 displayText 中出现的字符及其是否标红
        val expectedChars = ArrayList<Pair<Char, Boolean>>()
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
            var hasMissing = false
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
                    is CorrectionMark.Missing -> hasMissing = true
                    CorrectionMark.Gap -> Unit
                }
            }
            val endIdx = expectedChars.size
            if (hasMissing && endIdx > startIdx) {
                val range = if (doublePinyinRawKeys) {
                    0 until (endIdx - startIdx)
                } else {
                    missingSyllableSegment(typed.lowercase(), correct.lowercase())
                }
                for (rel in range) {
                    val idx = startIdx + rel
                    if (idx in startIdx until endIdx) {
                        expectedChars[idx] = expectedChars[idx].first to true
                    }
                }
            }
        }
        if (expectedChars.none { it.second }) return emptyList()

        // 将期望字母序列与 displayText 尾部对齐（跳过已上屏汉字、空格、分词符与零宽断行符等非字母）
        val letterPositions = ArrayList<Int>(displayText.length)
        for (i in displayText.indices) {
            if (isCodeLetter(displayText[i])) {
                letterPositions += i
            }
        }
        if (letterPositions.size < expectedChars.size) return emptyList()
        val offset = letterPositions.size - expectedChars.size
        for (k in expectedChars.indices) {
            val actualChar = displayText[letterPositions[offset + k]].lowercaseChar()
            if (actualChar != expectedChars[k].first) return emptyList()
        }

        return mergeRanges(
            expectedChars.indices
                .filter { expectedChars[it].second }
                .map { letterPositions[offset + it] },
        )
    }

    /** 双拼显示全拼时，引擎 preedit_format 展开的是实际敲的键而非正确读音，需按实际敲的键回映到显示音节。 */
    private fun doublePinyinFullErrorRanges(
        displayText: String,
        marks: String,
        scheme: com.kingzcheung.xime.settings.DoublePinyinScheme,
    ): List<IntRange> {
        val syllables = marks.trim().split(' ').filter { it.isNotEmpty() }
        if (syllables.isEmpty()) return emptyList()
        val tokens = extractCodeTokens(displayText)
        if (tokens.size < syllables.size) return emptyList()
        val offset = tokens.size - syllables.size
        val ranges = ArrayList<IntRange>()
        for (k in syllables.indices) {
            val tokenRange = tokens[offset + k]
            val tokenRaw = displayText.substring(tokenRange).lowercase().replace('ü', 'v')
            val syllable = syllables[k]
            val eq = syllable.indexOf('=')
            val typed = (if (eq < 0) syllable else syllable.substring(0, eq)).lowercase()
            if (matchDoublePinyinToken(tokenRaw, typed, 0, scheme)?.length != typed.length) return emptyList()
            if (eq < 0) continue
            val correct = syllable.substring(eq + 1).lowercase().replace('ü', 'v')
            val correctKeys = scheme.code(correct)
            if (correctKeys == null || typed.length != 2 || correctKeys.length != 2) {
                ranges += tokenRange
                continue
            }
            val key0Wrong = typed[0] != correctKeys[0]
            val key1Wrong = typed[1] != correctKeys[1]
            if (!key0Wrong && !key1Wrong) continue
            val initLen = syllableInitialLength(tokenRaw)
            ranges += when {
                key0Wrong && key1Wrong -> tokenRange
                initLen !in 1 until tokenRaw.length -> tokenRange
                key0Wrong -> tokenRange.first until (tokenRange.first + initLen)
                else -> (tokenRange.first + initLen)..tokenRange.last
            }
        }
        if (ranges.isEmpty()) return emptyList()
        return mergeRanges(ranges.flatMap { it.toList() })
    }

    private fun missingSyllableSegment(typed: String, correct: String): IntRange {
        if (typed.isEmpty()) return IntRange.EMPTY
        val typedInitLen = syllableInitialLength(typed)
        val correctInitLen = syllableInitialLength(correct)
        val typedInit = typed.substring(0, typedInitLen)
        val typedFinal = typed.substring(typedInitLen)
        val correctInit = correct.substring(0, correctInitLen)
        val correctFinal = correct.substring(correctInitLen)
        return when {
            typedInit == correctInit && typedFinal.isNotEmpty() -> typedInitLen until typed.length
            typedFinal == correctFinal && typedInit.isNotEmpty() -> 0 until typedInitLen
            else -> 0 until typed.length
        }
    }

    private fun syllableInitialLength(syllable: String): Int {
        if (syllable.isEmpty()) return 0
        com.kingzcheung.xime.settings.DoublePinyinScheme.SPECIAL_INITIALS
            .firstOrNull { syllable.startsWith(it) }
            ?.let { return it.length }
        return if (syllable[0] in "aeo") 0 else 1
    }

    private fun isCodeLetter(ch: Char): Boolean = ch in 'a'..'z' || ch in 'A'..'Z' || ch == ';' || ch == 'ü' || ch == 'Ü'

    private fun extractCodeTokens(text: String): List<IntRange> {
        val tokens = ArrayList<IntRange>()
        var i = 0
        while (i < text.length) {
            if (!isCodeLetter(text[i])) {
                i++
                continue
            }
            val start = i
            while (i < text.length && isCodeLetter(text[i])) i++
            tokens += start until i
        }
        return tokens
    }

    private fun mergeRanges(rawIndices: List<Int>): List<IntRange> {
        if (rawIndices.isEmpty()) return emptyList()
        val sorted = rawIndices.distinct().sorted()
        val merged = ArrayList<IntRange>()
        var rangeStart = sorted[0]
        var rangeEnd = sorted[0]
        for (idx in 1 until sorted.size) {
            val cur = sorted[idx]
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
