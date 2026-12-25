package com.kingzcheung.xime.service

import com.kingzcheung.xime.rime.RimeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val SENTENCE_CODE_HIGHLIGHT_COLOR = 0x663399ff
internal const val SENTENCE_CODE_HIGHLIGHT_COLOR_ALT = 0x663399fe
/** 非零极低透明底色（1/255 灰，奇偶交替最低位）：阻止 Android TextLine / Compose TextField 把相邻同色 BackgroundColorSpan 合并成整段，确保选区边界与末音节字偶距全程零跳动。 */
internal const val SENTENCE_CODE_NEUTRAL_BG = 0x01808080
internal const val SENTENCE_CODE_NEUTRAL_BG_ALT = 0x01808081

private const val INPUT_BOX_CORRECTION_RED = 0xFFE53935.toInt()

/** Use parcelable system spans and keep the same character boundaries for each selection. */
internal fun sentenceCodeHighlight(
    text: String,
    from: Int,
    to: Int,
    underlineRanges: List<IntRange> = emptyList(),
    errorRanges: List<IntRange> = emptyList(),
): android.text.SpannableString =
    android.text.SpannableString(text).apply {
        // 显式附带 NORMAL 样式阻止宿主 EditText 默认给整段组合编码加下划线，仅对滑行片段区间画下划线。
        setSpan(android.text.style.StyleSpan(android.graphics.Typeface.NORMAL), 0, text.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        for (r in underlineRanges) {
            val s = r.first.coerceIn(0, text.length)
            val e = (r.last + 1).coerceIn(s, text.length)
            if (e > s) setSpan(android.text.style.UnderlineSpan(), s, e, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        for (r in errorRanges) {
            val s = r.first.coerceIn(0, text.length)
            val e = (r.last + 1).coerceIn(s, text.length)
            if (e > s) setSpan(
                android.text.style.ForegroundColorSpan(INPUT_BOX_CORRECTION_RED),
                s,
                e,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        // 非局部选区编辑态下的纯 ASCII 含大写英文输入（如 Shift 打出的 API / AV / WA / TA）：
        // 跳过逐字交替 BackgroundColorSpan，保留系统原生 HarfBuzz 字偶距（kerning），避免上屏瞬间字母间距回缩。
        val skipPerCharNeutralBg = to <= from &&
            text.any { it in 'A'..'Z' } &&
            text.all { it.code < 0x80 && it != '\'' }
        if (!skipPerCharNeutralBg) {
            var index = 0
            var charStep = 0
            while (index < text.length) {
                val next = index + Character.charCount(text.codePointAt(index))
                val odd = (charStep and 1) != 0
                val selected = to > from && index < to && next > from
                val color = when {
                    selected && odd -> SENTENCE_CODE_HIGHLIGHT_COLOR_ALT
                    selected -> SENTENCE_CODE_HIGHLIGHT_COLOR
                    odd -> SENTENCE_CODE_NEUTRAL_BG_ALT
                    else -> SENTENCE_CODE_NEUTRAL_BG
                }
                setSpan(android.text.style.BackgroundColorSpan(color), index, next, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                index = next
                charStep++
            }
        }
    }

private fun remapSentenceUnderlineRanges(
    baseRanges: List<IntRange>,
    editStart: Int,
    editEnd: Int,
    replacementLength: Int,
    newLength: Int,
    keepInside: Boolean,
    replacementUnderlines: List<IntRange> = emptyList(),
    rightDelta: Int = replacementLength - (editEnd - editStart),
): List<IntRange> {
    if ((baseRanges.isEmpty() && replacementUnderlines.isEmpty()) || newLength <= 0) return emptyList()
    val out = ArrayList<IntRange>(baseRanges.size + replacementUnderlines.size)
    for (r in baseRanges) {
        val rs = r.first
        val re = r.last + 1
        // 左侧未改动段
        val leftEnd = minOf(re, editStart)
        if (leftEnd > rs) {
            val s = rs.coerceIn(0, newLength)
            val e = leftEnd.coerceIn(s, newLength)
            if (e > s) out.add(s until e)
        }
        // 中间选中段（仅在编码未替换时保留原有滑行下划线）
        if (keepInside) {
            val midStart = maxOf(rs, editStart)
            val midEnd = minOf(re, editEnd)
            if (midEnd > midStart) {
                val s = midStart.coerceIn(0, newLength)
                val e = midEnd.coerceIn(s, newLength)
                if (e > s) out.add(s until e)
            }
        }
        // 右侧未改动段（按实际右移偏移平移，避免清空段时折叠分隔符造成 1 字符错位）
        val rightStart = maxOf(rs, editEnd)
        if (re > rightStart) {
            val s = (rightStart + rightDelta).coerceIn(0, newLength)
            val e = (re + rightDelta).coerceIn(s, newLength)
            if (e > s) out.add(s until e)
        }
    }
    if (!keepInside && replacementLength > 0) {
        for (r in replacementUnderlines) {
            val s = (editStart + r.first).coerceIn(editStart, minOf(editStart + replacementLength, newLength))
            val e = (editStart + r.last + 1).coerceIn(s, minOf(editStart + replacementLength, newLength))
            if (e > s) out.add(s until e)
        }
    }
    return out
}

/** An isolated candidate lookup; the live composition changes only on confirmation. */
data class SentenceEditSession(
        val inputSessionId: Long,
        val schema: String,
        val snapshot: RimeEngine.SentenceEditSnapshot,
        val start: Int,
        val end: Int,
    ) {
        val originalCode: String get() = snapshot.input.substring(snapshot.boundaries[start], snapshot.boundaries[end])
        val originalWord: String get() = snapshot.sentence.substring(start, end)
        fun sentence(word: String) = snapshot.sentence.take(start) + word + snapshot.sentence.drop(end)
    }

/**
 * 改局部时编码泡里显示的编码。14 键（和自建合并键布局）的原编码是合并键的内部码（明天 = mUBGTUAB），
 * 照原样显示看不懂：还是原句那段编码时换成那几个字的读音；自己新打的合并键编码则转成可读小写（不再裸露大写内部码）。
 */
internal fun SentenceEditSession.shownCode(
    code: String,
    confirmedCode: String,
    mergedKeys: Boolean = code.any { it.isUpperCase() },
    keysOf: (String) -> String = { it },
    fullPinyin: Boolean = false,
): String {
    if (!mergedKeys) return code
    val readings = snapshot.readings
    val from = if (readings.size == snapshot.sentence.length) originalRemainingStart(code, confirmedCode) else null
    if (from == null) return code.lowercase()
    fun keys(value: String) = value.count { it != '\'' && !it.isWhitespace() }
    val keyed = readings.map(keysOf)
    if ((from until end).any { keys(snapshot.input.substring(snapshot.boundaries[it], snapshot.boundaries[it + 1])) != keyed[it].length })
        return code.lowercase()
    return (if (fullPinyin) readings else keyed).subList(from, end).joinToString("'")
}

/** Original character where the remaining unchanged code begins, or null after unrelated edits. */
internal fun SentenceEditSession.originalRemainingStart(code: String, confirmedCode: String): Int? {
    fun keys(value: String) = value.filterNot { it == '\'' || it.isWhitespace() }
    val input = snapshot.input
    val bounds = snapshot.boundaries
    val first = bounds[start]
    return (start until end).firstOrNull { index ->
        keys(input.substring(first, bounds[index])) == keys(confirmedCode) &&
            keys(input.substring(bounds[index], bounds[end])) == keys(code)
    }
}

private fun isCodeSeparator(ch: Char): Boolean = ch == '\'' || ch.isWhitespace()

private fun isHanCharacter(ch: Char): Boolean =
    ch in '\u4E00'..'\u9FFF' || ch in '\u3400'..'\u4DBF' || ch in '\uF900'..'\uFAFF'

private fun codeKeysOf(s: String): String = buildString(s.length) {
    for (ch in s) if (!isCodeSeparator(ch)) append(ch.lowercaseChar())
}

private fun tokenizeCodeDisplay(text: String): List<IntRange> {
    val tokens = ArrayList<IntRange>()
    var i = 0
    while (i < text.length) {
        while (i < text.length && isCodeSeparator(text[i])) i++
        val start = i
        while (i < text.length && !isCodeSeparator(text[i])) i++
        if (i > start) tokens.add(start until i)
    }
    return tokens
}

/** Map [keyStart, keyEnd) (counting non-separator keys) onto [text], excluding leading/trailing separators. */
private fun mapKeySliceToDisplayRange(text: String, keyStart: Int, keyEnd: Int): IntRange? {
    if (keyStart < 0 || keyEnd <= keyStart) return null
    var seen = 0
    var startIdx = -1
    var endExclusive = -1
    for (i in text.indices) {
        if (isCodeSeparator(text[i])) continue
        if (seen == keyStart) startIdx = i
        seen++
        if (seen == keyEnd) {
            endExclusive = i + 1
            break
        }
    }
    return if (startIdx >= 0 && endExclusive > startIdx) startIdx until endExclusive else null
}

/** Map sentence characters to the currently displayed spelling, supporting both pure Chinese and mixed Chinese+English (full & double pinyin). */
internal fun SentenceEditSession.displaySelection(text: String): IntRange? {
    if (text.isEmpty() || start < 0 || end <= start || end >= snapshot.boundaries.size) return null
    val tokens = tokenizeCodeDisplay(text)
    if (tokens.isEmpty()) return null

    // 1. Segment-to-token alignment: each Han character maps to one displayed syllable token
    //    (covers both full pinyin and double-pinyin expanded preedit), while each contiguous
    //    non-Han (English/digit) run maps to one or more consecutive tokens matching its raw keys.
    data class MixedSegment(
        val isHan: Boolean,
        val sentStart: Int,
        val sentEnd: Int,
        val rawStart: Int,
        val rawEnd: Int,
    )
    val sentence = snapshot.sentence
    val bounds = snapshot.boundaries
    val segments = ArrayList<MixedSegment>()
    var idx = 0
    while (idx < sentence.length) {
        if (isHanCharacter(sentence[idx])) {
            segments.add(MixedSegment(true, idx, idx + 1, bounds[idx], bounds[idx + 1]))
            idx++
        } else {
            val runStart = idx
            while (idx < sentence.length && !isHanCharacter(sentence[idx])) idx++
            segments.add(MixedSegment(false, runStart, idx, bounds[runStart], bounds[idx]))
        }
    }
    var tokIdx = 0
    val alignedRanges = ArrayList<IntRange?>(segments.size)
    var aligned = true
    for (seg in segments) {
        if (seg.isHan) {
            if (tokIdx >= tokens.size) { aligned = false; break }
            alignedRanges.add(tokens[tokIdx++])
        } else {
            val rawKeys = codeKeysOf(snapshot.input.substring(seg.rawStart, seg.rawEnd))
            if (rawKeys.isEmpty()) {
                alignedRanges.add(null)
                continue
            }
            if (tokIdx >= tokens.size) { aligned = false; break }
            val firstTok = tokIdx
            val acc = StringBuilder(rawKeys.length)
            var matched = false
            while (tokIdx < tokens.size) {
                val tr = tokens[tokIdx]
                acc.append(codeKeysOf(text.substring(tr.first, tr.last + 1)))
                tokIdx++
                if (acc.length == rawKeys.length) {
                    matched = acc.toString() == rawKeys
                    break
                }
                if (acc.length > rawKeys.length || !rawKeys.startsWith(acc)) break
            }
            if (!matched) { aligned = false; break }
            alignedRanges.add(tokens[firstTok].first..tokens[tokIdx - 1].last)
        }
    }
    if (aligned && tokIdx == tokens.size) {
        var mappedStart = Int.MAX_VALUE
        var mappedEnd = Int.MIN_VALUE
        for (sIdx in segments.indices) {
            val seg = segments[sIdx]
            if (seg.sentEnd <= start || seg.sentStart >= end) continue
            val segRange = alignedRanges[sIdx] ?: continue
            val pieceRange = if (seg.isHan) {
                segRange
            } else {
                val ovStart = maxOf(start, seg.sentStart)
                val ovEnd = minOf(end, seg.sentEnd)
                val localKeyStart = codeKeysOf(snapshot.input.substring(seg.rawStart, bounds[ovStart])).length
                val localKeyEnd = codeKeysOf(snapshot.input.substring(seg.rawStart, bounds[ovEnd])).length
                if (localKeyEnd > localKeyStart) {
                    val sub = text.substring(segRange.first, segRange.last + 1)
                    mapKeySliceToDisplayRange(sub, localKeyStart, localKeyEnd)?.let { r ->
                        (segRange.first + r.first)..(segRange.first + r.last)
                    }
                } else {
                    null
                }
            }
            if (pieceRange != null) {
                if (pieceRange.first < mappedStart) mappedStart = pieceRange.first
                if (pieceRange.last + 1 > mappedEnd) mappedEnd = pieceRange.last + 1
            }
        }
        if (mappedStart < mappedEnd) {
            return (mappedStart until mappedEnd).takeIf { it.first >= 0 && it.last < text.length && !it.isEmpty() }
        }
    }

    // 2. Raw-key alignment (handles unseparated display such as "nihk" / "nihaohello" and mixed full-pinyin displays),
    //    trimming separators at the boundaries so selecting an English word never includes its leading space.
    if (codeKeysOf(text) == codeKeysOf(snapshot.input)) {
        val kStart = codeKeysOf(snapshot.input.substring(0, bounds[start])).length
        val kEnd = codeKeysOf(snapshot.input.substring(0, bounds[end])).length
        return mapKeySliceToDisplayRange(text, kStart, kEnd)
            ?.takeIf { it.first >= 0 && it.last < text.length && !it.isEmpty() }
    }

    // 3. Pure-Han syllable fallback (e.g. expanded syllables when input has special marks).
    if (sentence.all(::isHanCharacter) && tokens.size == sentence.length) {
        val range = tokens[start].first until (tokens[end - 1].last + 1)
        return range.takeIf { it.first >= 0 && it.last < text.length && !it.isEmpty() }
    }
    return null
}

internal fun preeditSelectionRange(
    text: String,
    owner: SentenceEditSession?,
    syllableTokenIndex: Int? = null,
    sentenceSubToken: Pair<Int, Boolean>? = null,
): IntRange? {
    fun tokenizeSpan(startOffset: Int, endExclusive: Int): List<IntRange> {
        val tokens = ArrayList<IntRange>()
        var i = startOffset.coerceIn(0, text.length)
        val limit = endExclusive.coerceIn(i, text.length)
        while (i < limit) {
            while (i < limit && (text[i] == '\'' || text[i].isWhitespace() || text[i] == '\u200B')) i++
            val s = i
            while (i < limit && text[i] != '\'' && !text[i].isWhitespace() && text[i] != '\u200B') i++
            if (i > s) tokens.add(s until i)
        }
        return tokens
    }
    if (owner != null) {
        val phraseRange = sentenceSelectionRange(text, owner) ?: return null
        if (sentenceSubToken != null) {
            val (subCount, subSelected) = sentenceSubToken
            val subTokens = tokenizeSpan(phraseRange.first, phraseRange.last + 1)
            val targetIdx = if (subSelected) (subCount - 1).coerceAtLeast(0) else subCount.coerceAtLeast(0)
            if (targetIdx in subTokens.indices) return subTokens.first().first..subTokens[targetIdx].last
        }
        return phraseRange
    }
    if (syllableTokenIndex != null && syllableTokenIndex >= 0) {
        val tokens = tokenizeSpan(0, text.length)
        return tokens.getOrNull(syllableTokenIndex)?.let { tokens.first().first..it.last }
    }
    return null
}

internal fun sentenceSelectionRange(
    text: String,
    owner: SentenceEditSession?,
): IntRange? {
    val plain = text.replace("\u200B", "")
    val range = owner?.displaySelection(plain) ?: return null
    fun displayOffset(offset: Int): Int {
        var plainCount = 0
        for (index in text.indices) {
            if (plainCount == offset) return index
            if (text[index] != '\u200B') plainCount++
        }
        return text.length
    }
    val start = displayOffset(range.first)
    val end = displayOffset(range.last + 1)
    return if (end > start) start until end else null
}

internal class ImeSentenceEditor(private val service: XimeInputMethodService) {
    private var previewOwner: SentenceEditSession? = null
    private var previewConnection: android.view.inputmethod.InputConnection? = null
    private var previewBase: String? = null
    private var previewBaseUnderlines: List<IntRange> = emptyList()
    private var previewWritten: String? = null
    private var previewCaret = 0
    /** 记录最近一次局部修改替换段的逐字滑行标记（不依赖输入框模式，供 apply 精准回写下划线）。 */
    private var lastReplacementOwner: SentenceEditSession? = null
    private var lastReplacementCode: String = ""
    private var lastReplacementFlags: List<Boolean> = emptyList()
    private var lastHighlightSubToken: Pair<Int, Boolean>? = null
    private var dragConnection: android.view.inputmethod.InputConnection? = null
    private var dragText: String? = null
    private var dragCaret = 0
    private var dragOwner: SentenceEditSession? = null
    private var pendingDragOwner: SentenceEditSession? = null
    private var dragPreviewScheduled = false
    private val dragPreviewTask = Runnable {
        dragPreviewScheduled = false
        pendingDragOwner?.let(::applyDragPreview)
    }

    private fun current(owner: SentenceEditSession): Boolean = service.uiState.value.let {
        it.inputSessionId == owner.inputSessionId && it.currentSchemaId == owner.schema && !it.isAsciiMode
    }

    /** Highlight existing composing text without changing its characters or final cursor position. */
    fun dragPreview(owner: SentenceEditSession?) {
        if (owner == null) {
            service.mainHandler.removeCallbacks(dragPreviewTask)
            pendingDragOwner = null
            dragPreviewScheduled = false
            applyDragPreview(null)
        } else {
            pendingDragOwner = owner
            if (!dragPreviewScheduled) {
                dragPreviewScheduled = true
                service.mainHandler.postDelayed(dragPreviewTask, 16)
            }
        }
    }

    private fun applyDragPreview(owner: SentenceEditSession?) {
        val ic = service.currentInputConnection
        if (owner == null) {
            val text = dragText
            if (previewOwner == null && ic != null && ic === dragConnection && text != null && service.inlinePinyinText() == text &&
                service.inlinePinyinCaret() == dragCaret && dragOwner?.let(::current) == true &&
                runCatching { ic.getSelectedText(0).isNullOrEmpty() }.getOrDefault(false)) {
                val spanStart = service.resolveInlineCompositionSpanStart(text)
                var written = false
                var placed = false
                if (spanStart != null) {
                    ic.beginBatchEdit()
                    try {
                        val restored = sentenceCodeHighlight(text, 0, 0, service.candidateState.value.glideUnderlineRanges)
                        if (ic.setComposingText(restored, 1)) {
                            written = true
                            service.markInputBoxComposing(text)
                            placed = service.placeInlinePinyinCaret(text, dragCaret, spanStart)
                        }
                    } finally { ic.endBatchEdit() }
                } else {
                    val restored = sentenceCodeHighlight(text, 0, 0, service.candidateState.value.glideUnderlineRanges)
                    if (ic.setComposingText(restored, 1)) {
                        written = true
                        service.markInputBoxComposing(text)
                    }
                }
                if (written && !placed) service.placeInlinePinyinCaret(text, dragCaret)
            }
            dragConnection = null; dragText = null; dragOwner = null
            return
        }
        if (!current(owner) || service.uiState.value.inputTarget.isInternal ||
            TerminalEditor.inputTextLocation(service) != com.kingzcheung.xime.settings.SettingsPreferences.INPUT_TEXT_INPUT_BOX || ic == null) return
        if (dragConnection == null) {
            dragText = service.inlinePinyinText() ?: return
            dragCaret = service.inlinePinyinCaret()
            dragConnection = ic
        }
        val text = dragText ?: return
        if (ic !== dragConnection || service.inlinePinyinText() != text || service.inlinePinyinCaret() != dragCaret) return
        val range = owner.displaySelection(text) ?: return
        val shown = dragOwner?.let { it.displaySelection(text) }
        if (shown == range) { dragOwner = owner; return }
        if (dragOwner == null && runCatching { !ic.getSelectedText(0).isNullOrEmpty() }.getOrDefault(true)) return
        val styled = sentenceCodeHighlight(text, range.first, range.last + 1, service.candidateState.value.glideUnderlineRanges)
        val spanStart = service.resolveInlineCompositionSpanStart(text)
        var written = false
        var placed = false
        if (spanStart != null) {
            ic.beginBatchEdit()
            try {
                if (ic.setComposingText(styled, 1)) {
                    written = true
                    service.markInputBoxComposing(text)
                    placed = service.placeInlinePinyinCaret(text, dragCaret, spanStart)
                    dragOwner = owner
                }
            } finally { ic.endBatchEdit() }
        } else {
            if (ic.setComposingText(styled, 1)) {
                written = true
                service.markInputBoxComposing(text)
                dragOwner = owner
            }
        }
        if (written && !placed && !service.placeInlinePinyinCaret(text, dragCaret)) dragCaret = text.length
    }

    /** Only replace our own composing span; never touch surrounding host text. */
    fun preview(
        owner: SentenceEditSession,
        code: String,
        replacementUnderlines: List<IntRange> = emptyList(),
    ) {
        lastReplacementOwner = owner
        lastReplacementCode = code
        lastReplacementFlags = if (code.isEmpty() || replacementUnderlines.isEmpty()) List(code.length) { false }
            else List(code.length) { i -> replacementUnderlines.any { i in it } }
        renderPreview(owner, code, replacementUnderlines, highlightSubToken = null)
    }

    /** Update sub-syllable prefix highlight in the host input box without touching stored replacement flags. */
    fun updateSubHighlight(owner: SentenceEditSession, subToken: Pair<Int, Boolean>?) {
        if (previewOwner !== owner || lastReplacementOwner !== owner || lastReplacementCode != owner.originalCode) return
        if (lastHighlightSubToken == subToken) return
        renderPreview(owner, owner.originalCode, emptyList(), highlightSubToken = subToken)
    }

    private fun renderPreview(
        owner: SentenceEditSession,
        code: String,
        replacementUnderlines: List<IntRange>,
        highlightSubToken: Pair<Int, Boolean>?,
    ) {
        if (!current(owner) || service.uiState.value.inputTarget.isInternal ||
            TerminalEditor.inputTextLocation(service) != com.kingzcheung.xime.settings.SettingsPreferences.INPUT_TEXT_INPUT_BOX) return
        val ic = service.currentInputConnection ?: return
        if (previewOwner == null) {
            service.mainHandler.removeCallbacks(dragPreviewTask)
            pendingDragOwner = null
            dragPreviewScheduled = false
        }
        if (previewOwner !== owner) {
            val base = service.inlinePinyinText() ?: return
            if (owner.displaySelection(base) == null) return
            previewOwner = owner; previewConnection = ic; previewBase = base; previewWritten = base
            previewBaseUnderlines = service.candidateState.value.glideUnderlineRanges
            previewCaret = service.inlinePinyinCaret()
            lastHighlightSubToken = null
        }
        if (previewConnection !== ic || service.inlinePinyinText() != previewWritten ||
            service.inlinePinyinCaret() != previewCaret || runCatching { !ic.getSelectedText(0).isNullOrEmpty() }.getOrDefault(true)) return
        val base = previewBase ?: return
        val selectedRange = owner.displaySelection(base) ?: return
        val start = selectedRange.first
        val end = selectedRange.last + 1
        if (start !in 0..end || end > base.length) return
        val before = base.take(start)
        val after = base.drop(end)
        // Keep the original syllable separators while the selected code is unchanged.
        // 14 键与自建合并键在局部改词新打键时用可读小写展示，不把大写内部码（如 GAO）直接写进输入框。
        val isMergedLayout = com.kingzcheung.xime.settings.InputProfiles.describe(owner.schema).layout.kind ==
            com.kingzcheung.xime.settings.LayoutKind.MERGED
        val shownCode = when {
            code == owner.originalCode -> base.substring(start, end)
            isMergedLayout -> code.lowercase()
            else -> code
        }
        val leftTrimmed = before.trimEnd(' ', '\'')
        val rightTrimmed = after.trimStart(' ', '\'')
        val text = if (code.isNotEmpty()) before + shownCode + after else {
            val separator = before.lastOrNull()?.takeIf { it == ' ' || it == '\'' }
                ?: after.firstOrNull()?.takeIf { it == ' ' || it == '\'' }
            leftTrimmed + (if (leftTrimmed.isNotEmpty() && rightTrimmed.isNotEmpty()) separator?.toString().orEmpty() else "") + rightTrimmed
        }
        val caret = if (code.isNotEmpty()) start + shownCode.length else leftTrimmed.length.coerceAtMost(text.length)
        if (code.isEmpty() && text == previewWritten && caret == previewCaret) return
        val rightDelta = if (code.isNotEmpty()) {
            shownCode.length - (end - start)
        } else {
            val oldRightTrimmedStart = base.length - rightTrimmed.length
            val newRightTrimmedStart = text.length - rightTrimmed.length
            newRightTrimmedStart - oldRightTrimmedStart
        }
        val underlines = remapSentenceUnderlineRanges(
            baseRanges = previewBaseUnderlines,
            editStart = start,
            editEnd = end,
            replacementLength = if (code.isNotEmpty()) shownCode.length else 0,
            newLength = text.length,
            keepInside = code == owner.originalCode && replacementUnderlines.isEmpty(),
            replacementUnderlines = replacementUnderlines,
            rightDelta = rightDelta,
        )
        val subHighlight = if (code == owner.originalCode && highlightSubToken != null) {
            preeditSelectionRange(text, owner, sentenceSubToken = highlightSubToken)
        } else null
        val hlFrom = subHighlight?.first ?: start
        val hlTo = subHighlight?.let { it.last + 1 } ?: (start + shownCode.length)
        val styled = if (code.isNotEmpty()) sentenceCodeHighlight(text, hlFrom, hlTo, underlines)
            else if (text.isNotEmpty()) sentenceCodeHighlight(text, 0, 0, underlines) else text
        lastHighlightSubToken = if (code == owner.originalCode) highlightSubToken else null
        val spanStart = service.resolveInlineCompositionSpanStart(previewWritten)
        var written = false
        var placed = false
        if (spanStart != null) {
            ic.beginBatchEdit()
            try {
                if (runCatching { ic.setComposingText(styled, 1) }.getOrDefault(false)) {
                    written = true
                    previewWritten = text
                    service.markInputBoxComposing(text)
                    placed = service.placeInlinePinyinCaret(text, caret, spanStart)
                }
            } finally {
                ic.endBatchEdit()
            }
        } else {
            if (runCatching { ic.setComposingText(styled, 1) }.getOrDefault(false)) {
                written = true
                previewWritten = text
                service.markInputBoxComposing(text)
            }
        }
        if (written) {
            previewCaret = if (placed || service.placeInlinePinyinCaret(text, caret)) caret else text.length
        }
    }

    /** Rebuild the remaining keys as ordinary, unselected composing input. */
    fun prepareEmptyClear(owner: SentenceEditSession, reply: (Boolean) -> Unit) {
        val settled = java.util.concurrent.atomic.AtomicBoolean(false)
        fun finish(applied: Boolean) {
            if (settled.compareAndSet(false, true)) {
                service.mainHandler.post { reply(applied) }
            }
        }
        service.keyRouter.postRimeJob("sentence_edit_empty_clear", onRejected = { finish(false) }) {
            var applied = false
            try {
                val snapshot = owner.snapshot
                val remaining = snapshot.input.removeRange(snapshot.boundaries[owner.start], snapshot.boundaries[owner.end])
                applied = current(owner) && service.rimeEngine.isCandidateRevisionCurrent(snapshot.revision) &&
                    service.rimeEngine.setInput(remaining)
            } finally {
                withContext(Dispatchers.Main) {
                    if (settled.compareAndSet(false, true)) reply(applied && current(owner))
                }
            }
        }
    }

    fun endPreview(owner: SentenceEditSession, restore: Boolean) {
        val ic = service.currentInputConnection
        if (restore && previewOwner === owner && previewConnection === ic && ic != null && current(owner) &&
            service.inlinePinyinText() == previewWritten && service.inlinePinyinCaret() == previewCaret &&
            runCatching { ic.getSelectedText(0).isNullOrEmpty() }.getOrDefault(false)) {
            previewWritten?.let { service.placeInlinePinyinCaret(it, it.length) }
            service.sessionController.refreshInputBoxComposition(forceCaretEnd = true)
        }
        if (previewOwner === owner) {
            previewOwner = null; previewConnection = null; previewBase = null; previewBaseUnderlines = emptyList(); previewWritten = null; previewCaret = 0; lastHighlightSubToken = null
        }
        if (lastReplacementOwner === owner) {
            lastReplacementOwner = null; lastReplacementCode = ""; lastReplacementFlags = emptyList()
        }
    }

    fun open(start: Int, end: Int, revision: Long, reply: (SentenceEditSession?) -> Unit) {
        val state = service.uiState.value
        if (state.isAsciiMode || !com.kingzcheung.xime.ui.keyboard.usesSentenceDragEdit(state.inputProfile)) { reply(null); return }
        val settled = java.util.concurrent.atomic.AtomicBoolean(false)
        fun finish(session: SentenceEditSession?) {
            if (settled.compareAndSet(false, true)) {
                service.mainHandler.post { reply(session) }
            }
        }
        service.keyRouter.postRimeJob("sentence_edit_open", onRejected = { finish(null) }) {
            var owner: SentenceEditSession? = null
            try {
                val snapshot = service.rimeEngine.sentenceEditSnapshot(revision)
                owner = snapshot?.takeIf { start >= 0 && start < end && end < it.boundaries.size &&
                    it.sentence == service.candidateState.value.candidates.firstOrNull() }
                    ?.let { SentenceEditSession(state.inputSessionId, state.currentSchemaId, it, start, end) }
            } finally {
                withContext(Dispatchers.Main) {
                    if (settled.compareAndSet(false, true)) reply(owner?.takeIf(::current))
                }
            }
        }
    }

    fun candidates(owner: SentenceEditSession, code: String, selected: List<com.kingzcheung.xime.rime.PinyinSyllableOption>,
                   confirmedCode: String, reply: (RimeEngine.SentenceEditCandidates) -> Unit) {
        val empty = RimeEngine.SentenceEditCandidates(emptyList(), emptyList())
        val settled = java.util.concurrent.atomic.AtomicBoolean(false)
        fun finish(res: RimeEngine.SentenceEditCandidates) {
            if (settled.compareAndSet(false, true)) {
                service.mainHandler.post { reply(res) }
            }
        }
        service.keyRouter.postRimeJob("sentence_edit_lookup", onRejected = { finish(empty) }) {
            var result = empty
            try {
                val originalStart = owner.originalRemainingStart(code, confirmedCode)
                if (current(owner)) {
                    result = service.rimeEngine.sentenceEditCandidates(owner.snapshot, code, selected,
                        originalStart ?: -1, if (originalStart != null) owner.end else -1)
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (settled.compareAndSet(false, true)) reply(if (current(owner)) result else empty)
                }
            }
        }
    }

    fun apply(owner: SentenceEditSession, segments: List<RimeEngine.SentenceEditCandidate>, commit: Boolean, reply: (Boolean) -> Unit) {
        val leftCtx = service.predictionManager.lastCommittedText
        val schemaKey = service.keyRouter.currentGlideLearningKey()
        val privateSession = com.kingzcheung.xime.settings.IncognitoState.active || service.isSecretEditor()
        val learnGlide = !privateSession && service.keyRouter.personalChineseGlideLearningActive()
        val settled = java.util.concurrent.atomic.AtomicBoolean(false)
        fun finish(success: Boolean) {
            if (settled.compareAndSet(false, true)) {
                service.mainHandler.post { reply(success) }
            }
        }
        service.keyRouter.postRimeJob("sentence_edit_apply", onRejected = { finish(false) }) {
            var succeeded = false
            try {
                val result = if (current(owner)) service.rimeEngine.applySentenceEdit(owner.snapshot,
                    owner.start, owner.end, segments) else null
                if (result != null) {
                    succeeded = true
                    if (!commit && result.inputText.isNotEmpty() && result.candidates.isNotEmpty()) {
                        service.keyRouter.markSentenceEditConfirmed(
                            sessionId = owner.inputSessionId,
                            schemaId = owner.schema,
                            revision = result.engineRevision,
                            inputCode = result.inputText,
                        )
                    } else {
                        service.keyRouter.clearSentenceEditConfirmed()
                    }
                    val goodWord = segments.joinToString("") { it.text }
                    val goodCode = segments.joinToString("") { it.code }
                    val sentenceAfter = owner.sentence(goodWord)
                    if (!privateSession && (goodWord != owner.originalWord || goodCode != owner.originalCode)) {
                        // 局部改字的联想反馈与双侧上下文回选学习一并延后至最终上屏时落盘：
                        // 改来改去（如 有 -> 又 -> 有）自动抵消，取消上屏不留脏记录。
                        SentenceEditPairLearning.onSentenceEditApplied(
                            sessionId = owner.inputSessionId,
                            schemaGroup = SentenceEditPairLearning.schemaGroupFor(owner.schema, schemaKey),
                            leftCommittedCtx = leftCtx,
                            sentenceBefore = owner.snapshot.sentence,
                            start = owner.start,
                            end = owner.end,
                            originalWord = owner.originalWord,
                            chosenWord = goodWord,
                            sentenceAfter = sentenceAfter,
                        )
                        if (learnGlide) {
                            // 仅在内存中更新待提交轨迹的真实编码与原始错码（同步执行避免与紧随其后的 selectCandidateAsync 竞态），
                            // 待真正 onCommitted 上屏时按最终句一次性落盘，消除多步改错中间态。
                            com.kingzcheung.xime.glide.PersonalGlideCalibration.onSentenceEditApplied(
                                service.filesDir, owner.inputSessionId, schemaKey,
                                owner.snapshot.sentence, owner.originalCode, goodCode, sentenceAfter,
                                fullInputCode = owner.snapshot.input,
                                deferredUntilCommit = true,
                            )
                        }
                    }
                    val repFlagsSnapshot = if (lastReplacementOwner === owner && lastReplacementCode == goodCode) lastReplacementFlags else null
                    withContext(Dispatchers.Main) {
                        if (current(owner)) {
                            service.candidateTransform.glideAlternatives.clear()
                            service.sessionController.applyRawGlideEdit(
                                oldRaw = owner.snapshot.input,
                                editStart = owner.snapshot.boundaries[owner.start],
                                editEnd = owner.snapshot.boundaries[owner.end],
                                replacement = goodCode,
                                replacementFlags = repFlagsSnapshot,
                            )
                            service.sessionController.updateUIWithResult(
                                result = result,
                                forceResetInlineCaret = !commit,
                            )
                        }
                    }
                }
                if (result != null && commit && result.candidates.isNotEmpty() && current(owner)) service.keyRouter.selectCandidateAsync(0)
            } finally {
                withContext(Dispatchers.Main) {
                    if (settled.compareAndSet(false, true)) reply(succeeded)
                }
            }
        }
    }
}
