package com.kingzcheung.xime.rime

/** Owns an uncommitted composition; editing never rewrites host text. */
data class PinyinEditSession(
    val inputSessionId: Long,
    val schemaId: String,
    val expectedInput: String,
    val protectedInput: String,
    val protectedText: String,
    val text: String,
    val caret: Int,
    val isT9: Boolean,
    val t9RemainingDigits: String = "",
    val t9SelectionCount: Long = 0,
) {
    private val active = java.util.concurrent.atomic.AtomicBoolean(true)
    internal fun invalidate() { active.set(false) }
    internal fun isActive(): Boolean = active.get()
}

/** The host and engine can use different separators for the same syllable boundary. */
internal fun PinyinEditSession.inlineOffset(code: String): Int? {
    if (!code.startsWith(protectedText)) return null
    val suffix = code.drop(protectedText.length).replace(' ', '\'').replace('\u00A0', '\'')
    if (suffix == text) return protectedText.length + caret
    if (sameKeySequence(suffix, text)) return protectedText.length + mapCodeOffset(text, suffix, caret)
    doublePinyinCaretMap(suffix)?.let { return protectedText.length + it.displayOffset(caret) }
    if (com.kingzcheung.xime.settings.InputProfiles.describe(schemaId).scheme ==
        com.kingzcheung.xime.settings.InputScheme.EXTERNAL
    ) {
        approximateExternalInlineOffset(code)?.let { return it }
    }
    return null
}

internal fun PinyinEditSession.editOffset(code: String, offset: Int): Int? {
    if (!code.startsWith(protectedText)) return null
    val suffix = code.drop(protectedText.length).replace(' ', '\'').replace('\u00A0', '\'')
    val local = (offset - protectedText.length).coerceIn(0, suffix.length)
    if (suffix == text) return local
    if (sameKeySequence(suffix, text)) return mapCodeOffset(suffix, text, local)
    return doublePinyinCaretMap(suffix)?.rawOffset(local)
}

/** 14 键、自建合并键与九键在删改后读音字母或大小写可能变化，但仍与底层按键逐位一一对应。 */
private fun PinyinEditSession.sameKeySequence(a: String, b: String): Boolean {
    val la = a.replace("'", "")
    val lb = b.replace("'", "")
    if (la == lb) return true
    if (la.length != lb.length) return false
    if (isT9) {
        return la.indices.all { i -> t9KeyOf(la[i].lowercaseChar()) == t9KeyOf(lb[i].lowercaseChar()) }
    }
    val profile = com.kingzcheung.xime.settings.InputProfiles.describe(schemaId)
    val groups = MergedLetterInput.activeGroupsFor(profile.layout, schemaId).toList()
    if (groups.isNotEmpty()) {
        return la.indices.all { i ->
            groupRepresentative(la[i], groups) == groupRepresentative(lb[i], groups)
        }
    }
    return !PinyinEditBuffer.keepsCase(schemaId) && la.equals(lb, ignoreCase = true)
}

/** 外部方案（如万象 Pro）把编辑缓冲光标反向映回带声调/全拼/辅码的展示串位置。 */
internal fun PinyinEditSession.approximateExternalInlineOffset(code: String): Int? {
    if (isT9 || !code.startsWith(protectedText) || text.isEmpty()) return null
    val suffix = code.drop(protectedText.length)
    val totalShownLetters = suffix.count(::isPreeditLetter)
    if (totalShownLetters == 0) return null
    val clampedCaret = caret.coerceIn(0, text.length)
    if (clampedCaret <= 0) return protectedText.length + offsetAfterPreeditLetters(suffix, 0)
    if (clampedCaret >= text.length) return code.length
    val rawParts = text.split('\'').filter { it.isNotEmpty() }
    val shownParts = suffix.split(' ', '\u00A0', '\'', '\u200B', '›').filter { part -> part.any(::isPreeditLetter) }
    val targetShownLetters = if (shownParts.size >= 2 && rawParts.size == shownParts.size) {
        var rawPos = 0
        var shownBefore = 0
        var computed = totalShownLetters
        for (i in rawParts.indices) {
            val partLen = rawParts[i].length
            val shownLen = shownParts[i].count(::isPreeditLetter)
            val partEnd = rawPos + partLen
            if (clampedCaret <= partEnd) {
                val localRaw = (clampedCaret - rawPos).coerceIn(0, partLen)
                val localShown = kotlin.math.round((localRaw.toFloat() / partLen.coerceAtLeast(1)) * shownLen).toInt()
                    .coerceIn(0, shownLen)
                computed = shownBefore + localShown
                break
            }
            shownBefore += shownLen
            rawPos = partEnd + 1
        }
        computed
    } else {
        kotlin.math.round((clampedCaret.toFloat() / text.length) * totalShownLetters).toInt()
            .coerceIn(0, totalShownLetters)
    }
    return protectedText.length + offsetAfterPreeditLetters(suffix, targetShownLetters)
}

/**
 * 外部方案（如万象 Pro 开启全拼/声调/› 辅码显示）的展示编码与底层键码字符不等长时，
 * 按音节或字母比例把点击位置映射回底层键码偏移，避免点在编码中间时光标只能停在末尾。
 */
internal fun PinyinEditSession.approximateExternalEditOffset(code: String, initialLetters: Int): Int? {
    if (isT9 || !code.startsWith(protectedText) || text.isEmpty()) return null
    val suffix = code.drop(protectedText.length)
    val totalLetters = suffix.count(::isPreeditLetter)
    if (totalLetters == 0) return null
    if (initialLetters <= 0) return 0
    if (initialLetters >= totalLetters) return text.length

    val shownParts = suffix.split(' ', '\u00A0', '\'', '\u200B', '›').filter { part -> part.any(::isPreeditLetter) }
    val rawParts = text.split('\'').filter { it.isNotEmpty() }
    if (shownParts.size >= 2) {
        var seen = 0
        var partIndex = shownParts.lastIndex
        var offsetInPart = shownParts.last().count(::isPreeditLetter)
        for (i in shownParts.indices) {
            val len = shownParts[i].count(::isPreeditLetter)
            if (initialLetters <= seen + len) {
                partIndex = i
                offsetInPart = initialLetters - seen
                break
            }
            seen += len
        }
        val shownPartLen = shownParts[partIndex].count(::isPreeditLetter).coerceAtLeast(1)
        if (rawParts.size == shownParts.size) {
            var rawStart = 0
            for (i in 0 until partIndex) rawStart += rawParts[i].length + 1
            val rawPartLen = rawParts[partIndex].length
            val local = kotlin.math.round((offsetInPart.toFloat() / shownPartLen) * rawPartLen).toInt()
                .coerceIn(0, rawPartLen)
            return (rawStart + local).coerceIn(0, text.length)
        }
        if (rawParts.size == 1 && text.length == shownParts.size * 2) {
            val local = when {
                offsetInPart <= 0 -> 0
                offsetInPart >= shownPartLen -> 2
                else -> 1
            }
            return (partIndex * 2 + local).coerceIn(0, text.length)
        }
    }
    return kotlin.math.round((initialLetters.toFloat() / totalLetters) * text.length).toInt().coerceIn(0, text.length)
}

/**
 * 双拼（含 26 键、14 键、自建合并键与九键双拼）输入框显示全拼、编辑缓冲是双拼键时，按方案键位对位置。
 */
private fun PinyinEditSession.doublePinyinCaretMap(suffix: String): DoublePinyinCaretMap? {
    val profile = com.kingzcheung.xime.settings.InputProfiles.describe(schemaId)
    if (profile.scheme != com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN) return null
    val groups = if (isT9) emptyList() else MergedLetterInput.activeGroupsFor(profile.layout, schemaId).toList()
    val own = com.kingzcheung.xime.settings.DoublePinyinSchemes.find(schemaId)
    val schemes = if (own != null) listOf(own) else com.kingzcheung.xime.settings.DoublePinyinScheme.BUILTINS
    return schemes.firstNotNullOfOrNull { DoublePinyinCaretMap.build(suffix, text, it, groups) }
}

/** Preserve which side of a visible boundary the user selected when both texts have one. */
internal fun mapCodeOffset(from: String, to: String, offset: Int): Int {
    val position = offset.coerceIn(0, from.length)
    val keys = codeKeysBefore(from, position)
    val fromBoundary = offsetAfterCodeKeys(from, keys)
    val toBoundary = offsetAfterCodeKeys(to, keys)
    val afterSeparator = (position - fromBoundary).coerceAtLeast(0)
    val separatorCount = to.drop(toBoundary).takeWhile { it == '\'' }.length
    return toBoundary + afterSeparator.coerceAtMost(separatorCount)
}

internal object PinyinEditBuffer {
    fun supports(schema: String): Boolean =
        com.kingzcheung.xime.settings.InputProfiles.describe(schema).capabilities.editablePinyin

    fun normalizedT9(text: String): String = text.lowercase().replace('ü', 'v')
        .replace(' ', '\'').replace('\u00A0', '\'').filter { it in 'a'..'z' || it in '2'..'9' || it == '\'' }

    fun normalized(text: String): String = text.lowercase().replace('ü', 'v')
        .replace(' ', '\'').replace('\u00A0', '\'').filter { it in 'a'..'z' || it == '\'' }

    /** 编码分大小写的方案（英文单词，打 Hello 出 Hello）留着大写字母，别的同 [normalized]。 */
    fun normalized(text: String, keepCase: Boolean): String = if (!keepCase) normalized(text)
        else text.replace(' ', '\'').replace('\u00A0', '\'').filter { it in 'a'..'z' || it in 'A'..'Z' || it == '\'' }

    /** 外部方案（如万象 Pro）保留方案字母表里声明的数字声调、辅助符号与大小写。 */
    fun normalizedExternal(text: String, keepCase: Boolean, isAllowed: (Char) -> Boolean): String = buildString(text.length) {
        for (raw in text) {
            val c = when {
                raw == ' ' || raw == '\u00A0' -> '\''
                raw == 'ü' && !isAllowed('ü') -> 'v'
                raw == 'Ü' && !isAllowed('Ü') -> if (keepCase) 'V' else 'v'
                !keepCase && raw in 'A'..'Z' -> raw.lowercaseChar()
                else -> raw
            }
            if (c in 'a'..'z' || (keepCase && c in 'A'..'Z') || c == '\'' || isAllowed(c)) append(c)
        }
    }

    fun keepsCase(schema: String): Boolean =
        com.kingzcheung.xime.settings.InputProfiles.describe(schema).capabilities.caseSensitiveCode

    /** 去掉开头的分隔符（光标跟着往前挪）；编码开头的分隔符不分开任何音节。 */
    fun dropLeadingSeparators(text: String, caret: Int): Pair<String, Int> {
        val lead = text.takeWhile { it == '\'' }.length
        return if (lead == 0) text to caret else text.drop(lead) to (caret - lead).coerceAtLeast(0)
    }

    /** 去掉末尾的分隔符；删光后面的音节时不留悬空的末尾分隔符。 */
    fun dropTrailingSeparators(text: String, caret: Int): Pair<String, Int> {
        val trail = text.takeLastWhile { it == '\'' }.length
        return if (trail == 0) text to caret else text.dropLast(trail) to caret.coerceAtMost(text.length - trail)
    }

    fun mergeSeparators(text: String, caret: Int): Pair<String, Int> {
        val result = StringBuilder()
        var newCaret = 0
        text.forEachIndexed { index, char ->
            if (char != '\'' || result.isEmpty() || result.last() != '\'') result.append(char)
            if (index < caret) newCaret = result.length
        }
        return result.toString() to newCaret
    }

    /** 合并连续分隔符时同步保留显式分隔符标记（任一参与合并的 ' 为显式则结果仍为显式）。 */
    fun mergeSeparatorsWithMask(text: String, mask: BooleanArray, caret: Int): Triple<String, BooleanArray, Int> {
        val result = StringBuilder(text.length)
        val resultMask = ArrayList<Boolean>(text.length)
        var newCaret = 0
        text.forEachIndexed { index, char ->
            val explicit = mask.getOrElse(index) { false }
            if (char == '\'' && result.isNotEmpty() && result.last() == '\'') {
                if (explicit && resultMask.isNotEmpty()) resultMask[resultMask.lastIndex] = true
            } else {
                result.append(char)
                resultMask.add(explicit)
            }
            if (index < caret) newCaret = result.length
        }
        return Triple(result.toString(), resultMask.toBooleanArray(), newCaret)
    }
}

/**
 * 标记 [text] 中每个字符是否为「用户显式输入的分隔符 '」（原本存在于引擎原码 [engineCode] 中），
 * 与自动展示分词符区分开，避免编码编辑后把自动分词符固化进 Rime 阻断重新分词。
 */
internal fun explicitSeparatorMask(text: String, engineCode: String): BooleanArray {
    val explicitBoundaries = HashSet<Int>()
    var keys = 0
    for (c in engineCode) {
        if (c == '\'') explicitBoundaries.add(keys)
        else if (c != '\u00A0' && !c.isWhitespace()) keys++
    }
    val mask = BooleanArray(text.length)
    var textKeys = 0
    for (i in text.indices) {
        if (text[i] == '\'') mask[i] = textKeys in explicitBoundaries
        else textKeys++
    }
    return mask
}

/** 送入 Rime 前剔除仅用于展示的自动分词符，仅保留显式分隔符与实际按键。 */
internal fun stripAutomaticSeparators(engineText: String, explicitMask: BooleanArray): String {
    if (explicitMask.size != engineText.length) return engineText
    return buildString(engineText.length) {
        for (i in engineText.indices) {
            val c = engineText[i]
            if (c != '\'' || explicitMask[i]) append(c)
        }
    }
}

/** Maps engine syllables to code. Editor sessions retain these boundaries as editable text. */
internal class PinyinEditDisplay(
    raw: String,
    preedit: String,
    isT9: Boolean = false,
    includeAutomaticBoundaries: Boolean = true,
    isMerged14: Boolean = false,
    groups: List<String> = if (isMerged14) merged14Groups else emptyList(),
    trustReading: Boolean = false,
) {
    val text: String
    private val offsets: List<Int>
    init {
        val visible = PinyinEditBuffer.normalized(preedit)
        val boundaries = mutableSetOf<Int>()
        val reading = visible.replace("'", "")
        val input = raw.replace("'", "")
        fun digit(c: Char): Char = when (c) {
            in 'a'..'c' -> '2'; in 'd'..'f' -> '3'; in 'g'..'i' -> '4'
            in 'j'..'l' -> '5'; in 'm'..'o' -> '6'; in 'p'..'s' -> '7'
            in 't'..'v' -> '8'; in 'w'..'z' -> '9'; else -> c
        }
        // Numeric keys remain ambiguous in the engine, but display its actual reading.
        // Literal letters and caret offsets retain their original identity.
        val matches = input.length == reading.length && (
            trustReading || input.indices.all { idx ->
                val prevReading = reading.getOrNull(idx - 1)
                input[idx] == reading[idx] ||
                    (input[idx] == 'v' && reading[idx] == 'u' && prevReading != null && prevReading in "jqxy") ||
                    (isT9 && input[idx] in '2'..'9' && input[idx] == digit(reading[idx])) ||
                    (groups.isNotEmpty() && mergedKeyCharMatchesReading(
                        rawKey = input[idx],
                        readingChar = reading[idx],
                        groups = groups,
                        strictLowercase = false,
                        prevReadingChar = prevReading,
                    ))
            }
        )
        if (matches) {
            var letters = 0
            visible.forEach { if (it == '\'') boundaries.add(letters) else letters++ }
        }
        val upperReps = if (groups.isNotEmpty()) {
            groups.filter { it.length > 1 }.mapTo(HashSet()) { it.first().uppercaseChar() }
        } else emptySet()
        val mapping = mutableListOf(0)
        text = buildString {
            var letters = 0
            raw.forEachIndexed { index, character ->
                if (includeAutomaticBoundaries && character != '\'' && letters in boundaries && isNotEmpty() && last() != '\'') {
                    append('\''); mapping.add(index)
                }
                val outChar = when {
                    matches && (character in '2'..'9' || (groups.isNotEmpty() && character != '\'')) -> reading[letters]
                    character in upperReps -> character.lowercaseChar()
                    else -> character
                }
                append(outChar); mapping.add(index + 1)
                if (character != '\'') letters++
            }
        }
        offsets = mapping
    }
    fun rawOffset(display: Int): Int = offsets[display.coerceIn(0, offsets.lastIndex)]
    fun displayOffset(raw: Int): Int = offsets.indexOfLast { it <= raw }.coerceAtLeast(0)
}

/**
 * 14 键的编辑缓冲显示读音（hao），引擎里是按过的键（GAO，大写是合并键）。在编码中间删字母或插键时，
 * 没动的字母照旧送当初按的键，只有新插的是新的。不能把显示的字母当精确字母送进引擎：没认出读音的地方
 * 显示的是键上第一个字母，完完全全的 wwqq 会变成精确的 qqqq，hao 变成 gao（11-13 反馈：14 键挪光标后删除、新增就乱了）。
 * 返回与 [text] 逐字对齐的按键（分隔符照抄）；字母数和按键数对不上时 null，调用方照旧送 [text]。
 */
internal fun merged14KeysOf(text: String, engineCode: String): String? {
    val keys = engineCode.filter { it != '\'' && it != '\u00A0' && !it.isWhitespace() }
    if (keys.length != text.count { it != '\'' }) return null
    var next = 0
    return text.map { if (it == '\'') '\'' else keys[next++] }.joinToString("")
}

/** 14 键的合并键（qw）在编辑缓冲里显示键上第一个字母，送进引擎是大写的合并键（Q）；单字母键（l、m）原样。 */
internal fun merged14TapDisplay(group: String): String = group.take(1)
internal fun merged14TapKey(group: String): String = if (group.length > 1) group.take(1).uppercase() else group

/** Nine-key code and its displayed reading match key for key; syllable delimiters are not keys. */
internal fun codeKeysBefore(text: String, caret: Int): Int = text.take(caret.coerceAtLeast(0)).count { it != '\'' }

/** Offset just after the first [keys] keys of [text]; 0 for none, the end when it has fewer. */
internal fun offsetAfterCodeKeys(text: String, keys: Int): Int {
    if (keys <= 0) return 0
    var seen = 0
    text.forEachIndexed { index, c -> if (c != '\'' && ++seen == keys) return index + 1 }
    return text.length
}

/**
 * 屏上拼音（气泡、小签、整行）里的一个「字母」：拼音字母、带声调的字母、九键数字、双拼的分号。
 * 空格、隔音符、零宽空格、光标竖线、已经选好的汉字都不算。点拼音打开编辑时按「点在第几个字母后面」对位置。
 */
internal fun isPreeditLetter(c: Char): Boolean = c == ';' ||
    (c.isLetterOrDigit() && Character.UnicodeScript.of(c.code) != Character.UnicodeScript.HAN)

/** [text] 里 [offset] 前面有几个 [isPreeditLetter]。 */
internal fun preeditLettersBefore(text: String, offset: Int): Int =
    text.take(offset.coerceIn(0, text.length)).count(::isPreeditLetter)

/** [text] 里第 [letters] 个 [isPreeditLetter] 之后的位置；0 个时是第一个字母前面（跳过前面选好的汉字），不够时是末尾。 */
internal fun offsetAfterPreeditLetters(text: String, letters: Int): Int {
    if (letters <= 0) return text.indexOfFirst(::isPreeditLetter).takeIf { it >= 0 } ?: text.length
    var seen = 0
    text.forEachIndexed { index, c -> if (isPreeditLetter(c) && ++seen == letters) return index + 1 }
    return text.length
}

/** The reading after its first [keys] keys, keeping its own syllable boundaries. */
internal fun dropReadingKeys(reading: String, keys: Int): String {
    val start = offsetAfterCodeKeys(reading.replace(' ', '\'').replace('\u00A0', '\''), keys)
    return reading.drop(start).trimStart(' ', '\u00A0', '\'')
}

/**
 * Preserve confirmed Chinese text and real codes; make Latin syllable and mixed Chinese-English
 * word boundaries visible with unified `'` separators (also collapsing legacy `"  "` boundaries
 * emitted by older deployed `cyime_mixed_input.lua` scripts).
 */
internal fun pinyinPreviewText(preedit: String): String = preedit.trim()
    .replace(Regex("(?<=[a-zA-ZüÜ';|]) +(?=[a-zA-ZüÜ';])"), "'")

/**
 * 光标停在编码中间时，Rime 只对光标前分词、光标后原样输出未分词字母；
 * 用编辑会话保留的 [visibleReading] 恢复光标后那段的音节分隔符（全拼、双拼通用）。
 */
internal fun restorePreeditTailSeparators(
    preedit: String,
    input: String,
    caret: Int,
    confirmed: Int,
    visibleReading: String,
): String {
    if (preedit.isEmpty() || visibleReading.isEmpty() || caret !in confirmed until input.length) return preedit
    fun isSep(c: Char) = c == ' ' || c == '\u00A0' || c == '\''
    val afterLetters = input.substring(caret).filterNot(::isSep)
    if (afterLetters.isEmpty()) return preedit
    var preeditIdx = preedit.length
    var matched = 0
    while (preeditIdx > 0 && matched < afterLetters.length) {
        val c = preedit[preeditIdx - 1]
        if (isSep(c)) { preeditIdx--; continue }
        if (!c.equals(afterLetters[afterLetters.length - 1 - matched], ignoreCase = true)) return preedit
        matched++
        preeditIdx--
    }
    if (matched != afterLetters.length) return preedit
    var readingIdx = visibleReading.length
    var readingMatched = 0
    while (readingIdx > 0 && readingMatched < afterLetters.length) {
        val c = visibleReading[readingIdx - 1]
        if (isSep(c)) { readingIdx--; continue }
        if (!c.equals(afterLetters[afterLetters.length - 1 - readingMatched], ignoreCase = true)) return preedit
        readingMatched++
        readingIdx--
    }
    if (readingMatched != afterLetters.length) return preedit
    val boundaryBefore = readingIdx > 0 && isSep(visibleReading[readingIdx - 1])
    val prefixHasBoundary = preeditIdx > 0 && isSep(preedit[preeditIdx - 1])
    val join = if (boundaryBefore && !prefixHasBoundary && preeditIdx > 0) "'" else ""
    val segmentedTail = visibleReading.substring(readingIdx).trimStart(' ', '\u00A0', '\'')
    return preedit.substring(0, preeditIdx) + join + segmentedTail
}

internal fun editablePreeditText(text: String, schema: String, isAscii: Boolean): String =
    when {
        isAscii -> text
        com.kingzcheung.xime.settings.InputProfiles.describe(schema).scheme ==
            com.kingzcheung.xime.settings.InputScheme.ZHUYIN ->
            com.kingzcheung.xime.service.ZhuyinKeys.formatPreedit(text)
        PinyinEditBuffer.supports(schema) -> pinyinPreviewText(text)
        else -> text
    }

internal val merged14Groups = listOf("qw", "er", "ty", "ui", "op", "as", "df", "gh", "jk", "l", "zx", "cv", "bn", "m")
internal fun merged14Representative(c: Char): Char = merged14Groups.firstOrNull { c in it }?.first() ?: c

/** Only substitute a dictionary reading when every entered key is accounted for. */
internal fun groupRepresentative(c: Char, groups: List<String>): Char = groups.firstOrNull { c.lowercaseChar() in it }?.first() ?: c

/**
 * 校验单个按键字符与读音字符是否匹配：
 * - [strictLowercase] = true（大写歧义协议）：小写字母表示用户精确滑选/单键输入，只能匹配自身；大写代表字母可匹配整组。
 * - [strictLowercase] = false（旧小写合并协议）：按所属键组匹配。
 * - 拼音 `v` 等价于 `ü`，且在 `j/q/x/y` 后与 Rime `derive/^([jqxy])u/$1v/` 对应的读音 `u` 视作匹配。
 */
internal fun mergedKeyCharMatchesReading(
    rawKey: Char,
    readingChar: Char,
    groups: List<String>,
    strictLowercase: Boolean = false,
    prevReadingChar: Char? = null,
): Boolean {
    val target = readingChar.lowercaseChar()
    val effectiveTarget = when {
        target == 'ü' -> 'v'
        target == 'u' && prevReadingChar != null && prevReadingChar.lowercaseChar() in "jqxy" &&
            (rawKey == 'v' || (rawKey in 'A'..'Z' && groupRepresentative(rawKey, groups) == groupRepresentative('v', groups))) -> 'v'
        else -> target
    }
    if (strictLowercase && rawKey in 'a'..'z') return rawKey == effectiveTarget
    return groupRepresentative(rawKey, groups) == groupRepresentative(effectiveTarget, groups)
}

/**
 * 将 Rime 未分段尾部（如输入非法音节 "av" 后进入 fallback_segmentor，绕过了 translator/preedit_format）
 * 残留的合并键内部大写协议字母（如 QETUOADGJZCB）统一转回小写显示，避免编码栏突然变成大写。
 */
internal fun lowercaseMergedTokens(preedit: String, groups: List<String> = merged14Groups): String {
    if (preedit.isEmpty()) return preedit
    val upperReps = groups.filter { it.length > 1 }.mapTo(HashSet()) { it.first().uppercaseChar() }
    if (upperReps.isEmpty() || preedit.none { it in upperReps }) return preedit
    val sb = StringBuilder(preedit.length)
    for (ch in preedit) sb.append(if (ch in upperReps) ch.lowercaseChar() else ch)
    return sb.toString()
}

internal fun merged14Preedit(
    raw: String,
    preedit: String,
    spelling: String,
    groups: List<String> = merged14Groups,
    strictLowercase: Boolean = false,
): String {
    val full = spelling.trim()
    val fallback = lowercaseMergedTokens(preedit, groups)
    if (full.isEmpty() || full.any { it !in 'a'..'z' && it != '\'' && !it.isWhitespace() && it != 'ü' }) return fallback
    val input = PinyinEditBuffer.normalized(raw, keepCase = strictLowercase).replace("'", "")
    fun fits(reading: String): Boolean {
        val letters = PinyinEditBuffer.normalized(reading).replace("'", "")
        return input.isNotEmpty() && input.length == letters.length && input.indices.all {
            mergedKeyCharMatchesReading(input[it], letters[it], groups, strictLowercase, letters.getOrNull(it - 1))
        }
    }
    val reading = full.takeIf(::fits)
        ?: shortenedReading(preedit, full, groups, rawInput = input, strictLowercase = strictLowercase)?.takeIf(::fits)
        ?: return fallback
    return PinyinEditDisplay(raw, reading, groups = groups).text
}

/**
 * 最后（或中间）的音节只按了开头几个键时（GUABGG 的首选广告，gao 只按了 g），读音按 Rime 编码里每段的键数截短：
 * guang g。读音比键多就对不上，编码条以前退回键上第一个字母 guabg'g（11-29 平板 14 键）。
 * 段数和音节数不同、或某段的键不是那个音节的开头时 null。一个键只算一个字母，zh 打了 z 就显示 z。
 */
internal fun shortenedReading(
    preedit: String,
    reading: String,
    groups: List<String>,
    rawInput: String? = null,
    strictLowercase: Boolean = false,
): String? {
    val segments = PinyinEditBuffer.normalized(preedit).split('\'').filter { it.isNotEmpty() }
    val syllables = PinyinEditBuffer.normalized(reading).split('\'').filter { it.isNotEmpty() }
    if (segments.isEmpty() || segments.size != syllables.size) return null
    val rawAligned = rawInput?.takeIf { it.length == segments.sumOf { s -> s.length } }
    var offset = 0
    val shortened = segments.zip(syllables).map { (keys, syllable) ->
        val rawSlice = rawAligned?.substring(offset, offset + keys.length) ?: keys
        offset += keys.length
        if (keys.length > syllable.length || keys.indices.any {
                !mergedKeyCharMatchesReading(rawSlice[it], syllable[it], groups, strictLowercase && rawAligned != null, syllable.getOrNull(it - 1))
            }) return null
        syllable.take(keys.length)
    }
    return shortened.joinToString(" ").takeIf { it != syllables.joinToString(" ") }
}

/**
 * 「双拼编码显示全拼」开着时合并键（14 键、自建布局）上的双拼：打的键和首选读音换成的双拼键 [keysReading] 逐个对得上，
 * 就显示首选的全拼 [spelling]（shuang'pin），和 26 键双拼一样；首选只盖住前面几个键时，后面没对上的键照打的显示。
 * 一个键都对不上时返回 null，照原来显示双拼键。
 */
internal fun mergedDoublePinyinFullPreedit(
    raw: String,
    keysReading: String,
    spelling: String,
    groups: List<String>,
    strictLowercase: Boolean = false,
): String? {
    val input = PinyinEditBuffer.normalized(raw, keepCase = strictLowercase).replace("'", "")
    val codeParts = PinyinEditBuffer.normalized(keysReading).split(' ', '\'').filter { it.isNotEmpty() }
    val keys = codeParts.joinToString("")
    val syllables = spelling.trim().split(' ', '\'').filter { it.isNotEmpty() }
    if (input.isEmpty() || keys.isEmpty() || syllables.isEmpty() || codeParts.size != syllables.size) return null
    if (syllables.any { syllable -> syllable.any { it !in 'a'..'z' && it != 'ü' } }) return null
    val matchLen = minOf(input.length, keys.length)
    if ((0 until matchLen).any { !mergedKeyCharMatchesReading(input[it], keys[it], groups, strictLowercase) }) return null
    if (keys.length <= input.length) {
        val rest = input.drop(keys.length).lowercase()
        return syllables.joinToString("'") + if (rest.isEmpty()) "" else "'$rest"
    }
    // 输入停在下一音节的声母（keys 比 input 长）时，保留已按完音节的全拼，避免整排来回闪成双拼键。
    var consumed = 0
    val completed = ArrayList<String>(syllables.size)
    for (i in codeParts.indices) {
        val len = codeParts[i].length
        if (consumed + len <= input.length) {
            completed += syllables[i]
            consumed += len
        } else {
            break
        }
    }
    val rest = keys.substring(consumed, input.length).lowercase()
    return if (rest.isEmpty()) completed.joinToString("'")
    else (completed + rest).joinToString("'")
}

/** 14 键编码条找读音时，除了首选再往后看几个候选。 */
internal const val MERGED14_READING_LOOKAHEAD = 8

/**
 * 依次用 [readings] 里的读音换合并键编码，优先使用第一个把每个键都对上的完整读音；
 * 若所有候选都因局部邻键纠错、模糊音或仅覆盖前缀而无法全串严格匹配，再退到逐段/前缀对齐替换，
 * 保留未受影响音节的真实读音，避免整句回退成合并键最左字母（如 `da'jia'hao` 掉成 `da'jua'gao`）。
 */
internal fun merged14PreeditFrom(
    raw: String,
    preedit: String,
    readings: List<String>,
    groups: List<String> = merged14Groups,
    strictLowercase: Boolean = false,
): String {
    val fallback = lowercaseMergedTokens(preedit, groups)
    for (reading in readings) {
        if (reading.isBlank()) continue
        val shown = merged14Preedit(raw, preedit, reading, groups, strictLowercase)
        if (shown != fallback) return shown
    }
    for (reading in readings) {
        if (reading.isBlank()) continue
        val shown = partialMerged14Preedit(raw, preedit, reading, groups, prefixOnly = false, strictLowercase = strictLowercase)
        if (shown != null) return shown
    }
    for (reading in readings) {
        if (reading.isBlank()) continue
        val shown = partialMerged14Preedit(raw, preedit, reading, groups, prefixOnly = true, strictLowercase = strictLowercase)
        if (shown != null) return shown
    }
    return fallback
}

/**
 * 逐段/前缀降级替换：仅在 [preedit] 按音节拆开后的总字母数与 [raw] 一致时生效。
 * - [prefixOnly] = false：音节段数相同时，逐段替换长度和键组匹配（或前缀截短匹配）的段，
 *   被邻键纠错或模糊音改写的那一段保留原键字母，保证总键数与键组对齐不被破坏。
 * - [prefixOnly] = true：候选仅覆盖前 k 段且这 k 段全部匹配时，替换前 k 段、保留后段。
 */
private fun partialMerged14Preedit(
    raw: String,
    preedit: String,
    spelling: String,
    groups: List<String>,
    prefixOnly: Boolean,
    strictLowercase: Boolean = false,
): String? {
    val full = spelling.trim()
    if (full.isEmpty() || full.any { it !in 'a'..'z' && it != '\'' && !it.isWhitespace() && it != 'ü' }) return null
    val input = PinyinEditBuffer.normalized(raw, keepCase = strictLowercase).replace("'", "")
    if (input.isEmpty()) return null
    val segments = PinyinEditBuffer.normalized(preedit).split('\'').filter { it.isNotEmpty() }
    if (segments.isEmpty() || segments.sumOf { it.length } != input.length) return null
    val syllables = PinyinEditBuffer.normalized(full).split('\'').filter { it.isNotEmpty() }
    if (syllables.isEmpty()) return null
    fun matchSegment(rawSlice: String, syllable: String): String? {
        if (rawSlice.length > syllable.length) return null
        if (rawSlice.indices.any {
                !mergedKeyCharMatchesReading(rawSlice[it], syllable[it], groups, strictLowercase, syllable.getOrNull(it - 1))
            }) return null
        return syllable.take(rawSlice.length)
    }
    val rawSegments = buildList {
        var cursor = 0
        for (seg in segments) {
            add(input.substring(cursor, cursor + seg.length))
            cursor += seg.length
        }
    }
    val resolved: List<String>
    if (!prefixOnly) {
        if (segments.size == syllables.size) {
            var matched = 0
            resolved = segments.indices.map { i ->
                val sub = matchSegment(rawSegments[i], syllables[i])
                if (sub != null) { matched++; sub } else segments[i]
            }
            if (matched == 0) return null
        } else {
            // 邻键纠错偶尔合并或拆分前段音节导致段数不同，但总字母数相同（如 qo'ao'da'jua'gao 对 qiao da jia hao）：
            // 按字符偏移逐段检查，后段同组匹配的音节依然保留真实读音。
            val letters = syllables.joinToString("")
            if (letters.length != input.length) return null
            var offset = 0
            var matched = 0
            resolved = segments.indices.map { i ->
                val seg = segments[i]
                val slice = letters.substring(offset, offset + seg.length)
                offset += seg.length
                val sub = matchSegment(rawSegments[i], slice)
                if (sub != null) { matched++; sub } else seg
            }
            if (matched == 0) return null
        }
    } else {
        if (syllables.size >= segments.size) return null
        val prefix = syllables.indices.map { i -> matchSegment(rawSegments[i], syllables[i]) ?: return null }
        resolved = prefix + segments.drop(syllables.size)
    }
    if (resolved == segments) {
        val lowered = lowercaseMergedTokens(preedit, groups)
        return lowered.takeIf { it != preedit }
    }
    val display = PinyinEditDisplay(raw, resolved.joinToString(" "), groups = groups, trustReading = true).text
    return display.takeIf { it != preedit }
}
/** Multi-tap exists only in the explicit pinyin editor, never in ordinary composition. */
internal class PinyinMultiTap {
    private var group = ""
    private var previousText = ""
    private var previousCaret = -1
    private var previousTime = Long.MIN_VALUE
    private var index = 0
    fun reset() { group = ""; previousCaret = -1 }
    fun press(text: String, caret: Int, letters: String, timeMs: Long): Pair<String, Int> {
        val cycling = group == letters && text == previousText && caret == previousCaret &&
            caret > 0 && timeMs - previousTime in 0..650
        index = if (cycling) (index + 1) % letters.length else 0
        val position = if (cycling) caret - 1 else caret
        val next = text.take(position) + letters[index] + text.drop(caret)
        group = letters; previousText = next; previousCaret = position + 1; previousTime = timeMs
        return next to previousCaret
    }
}

/**
 * 合并键（14 键/自定义合键）计算显示编码前，核对引擎返回的 [preedit] 是否真的以已确认汉字 [prefix] 开头。
 * 局部改词确认态（`cyime_sentence_edit`）会由 C++ 层将 [preedit] 格式化为纯拼音（不含汉字前缀），
 * 若不校验而直接 `prefix + preedit.removePrefix(prefix)`，会把整句汉字硬贴在纯拼音前造成重复残留。
 */
internal fun resolveMergedPreeditPrefix(
    preedit: String,
    confirmed: Int,
    prefix: String,
): Pair<Int, String> = if (prefix.isNotEmpty() && preedit.startsWith(prefix)) {
    confirmed to prefix
} else {
    0 to ""
}
