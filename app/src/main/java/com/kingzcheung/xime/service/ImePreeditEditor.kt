package com.kingzcheung.xime.service

import com.kingzcheung.xime.rime.PinyinEditBuffer
import com.kingzcheung.xime.rime.approximateExternalEditOffset
import com.kingzcheung.xime.rime.editOffset
import com.kingzcheung.xime.rime.PinyinEditSession
import com.kingzcheung.xime.rime.PinyinEditDisplay
import com.kingzcheung.xime.ui.keyboard.isT9Schema
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** No InputConnection writes: only the unconfirmed Rime code can be edited. */
internal class ImePreeditEditor(private val service: XimeInputMethodService) {
    private var liveOwner: PinyinEditSession? = null
    private var liveSession: PinyinEditSession? = null

    private fun enqueue(schema: String, block: suspend () -> Unit) {
        if (isT9Schema(schema)) service.t9Controller.enqueueLiteralInput(block)
        else service.keyRouter.postRimeJob { block() }
    }

    private fun isExternalSchema(schemaId: String): Boolean =
        com.kingzcheung.xime.settings.InputProfiles.describe(schemaId).scheme ==
            com.kingzcheung.xime.settings.InputScheme.EXTERNAL

    private fun preservesCase(schemaId: String): Boolean =
        PinyinEditBuffer.keepsCase(schemaId) ||
            (isExternalSchema(schemaId) && ('A'..'Z').any { service.rimeEngine.spellerAlphabetHas(schemaId, it) })

    private fun allowsExternalCodeChar(schemaId: String, c: Char): Boolean =
        isExternalSchema(schemaId) && service.rimeEngine.spellerAlphabetHas(schemaId, c)

    fun open(initialLetters: Int? = null, reply: (PinyinEditSession?) -> Unit) {
        val state = service.uiState.value
        if (state.isAsciiMode || !PinyinEditBuffer.supports(state.currentSchemaId)) { reply(null); return }
        enqueue(state.currentSchemaId) {
            var replied = false
            try {
                // Drain a preceding nine-key UI snapshot before reading its protected partial segments.
                withContext(Dispatchers.Main) { Unit }
                if (service.uiState.value.inputSessionId != state.inputSessionId ||
                    service.uiState.value.currentSchemaId != state.currentSchemaId) return@enqueue
                val engine = service.rimeEngine
                val snapshot = engine.readPinyinEditSnapshot()
                val input = snapshot.getOrNull(0).orEmpty()
                val confirmed = snapshot.getOrNull(2)?.toIntOrNull()?.coerceIn(0, input.length) ?: 0
                val t9 = isT9Schema(state.currentSchemaId)
                val external = isExternalSchema(state.currentSchemaId)
                val keepCase = preservesCase(state.currentSchemaId)
                val rawText = if (t9) t9EditReading(state.currentSchemaId, input, snapshot.getOrNull(4).orEmpty()) else input.drop(confirmed)
                val normalized = if (external) {
                    PinyinEditBuffer.normalizedExternal(rawText, keepCase) { allowsExternalCodeChar(state.currentSchemaId, it) }
                } else {
                    PinyinEditBuffer.normalized(rawText, keepCase)
                }
                val unsupportedCode = rawText.any {
                    it !in 'a'..'z' && it !in 'A'..'Z' && it != '\'' && !it.isWhitespace() && it != 'ü' &&
                        !allowsExternalCodeChar(state.currentSchemaId, it)
                }
                val prefix = if (t9) service.t9PartialSegments.joinToString("") { it.text }
                    else snapshot.getOrNull(3).orEmpty()
                val encoding = com.kingzcheung.xime.settings.InputEncodingResolver.resolve(state.inputProfile, state.currentSchemaId)
                val isMerged14 = encoding.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14
                val groups = encoding.mergedSpec.groups
                val shownReading = snapshot.getOrNull(4).orEmpty().removePrefix(prefix).trim()
                val editReading = if (t9) t9EditReading(state.currentSchemaId, input, shownReading)
                    else doublePinyinEditReading(state.currentSchemaId, normalized, shownReading, groups)
                val display = PinyinEditDisplay(normalized, editReading, t9,
                    isMerged14 = isMerged14, groups = groups)
                val text = display.text
                // Keep the visible separators in the editor buffer. Merely opening/moving
                // does not rewrite Rime or lock a nine-key translation; a real edit does.
                val baseSession = if (input.isEmpty() || text.isEmpty() || unsupportedCode) null
                else PinyinEditSession(state.inputSessionId, state.currentSchemaId, input,
                    if (t9) "" else input.take(confirmed), prefix, text,
                    if (t9) com.kingzcheung.xime.rime.offsetAfterCodeKeys(text, com.kingzcheung.xime.rime.codeKeysBefore(input, snapshot.getOrNull(1)?.toIntOrNull() ?: input.length)) else display.displayOffset(((snapshot.getOrNull(1)?.toIntOrNull() ?: input.length) - confirmed).coerceIn(0, normalized.length)), t9, if (t9) engine.t9GetRemainingDigits() else "", service.uiState.value.t9RightCandidateSelectedCount)
                // 点拼音打开编辑时，直接把编辑光标落到目标位置，但引擎光标始终保留在整句末尾，
                // 让候选栏始终按整句联想，改完中间字母后可直接空格整句上屏。
                var session = baseSession
                var movedResult: com.kingzcheung.xime.rime.RimeProcessResult? = null
                if (baseSession != null && initialLetters != null) {
                    val shownCode = service.candidateState.value.shownPreedit(service.uiState.value.inputProfile)
                    val targetCaret = (baseSession.editOffset(
                        shownCode,
                        com.kingzcheung.xime.rime.offsetAfterPreeditLetters(shownCode, initialLetters),
                    ) ?: if (external) baseSession.approximateExternalEditOffset(shownCode, initialLetters) else null)
                        ?.let { snapDoublePinyin(baseSession, it.coerceIn(0, baseSession.text.length), 0) }
                    if (targetCaret != null && targetCaret != baseSession.caret) {
                        session = baseSession.copy(caret = targetCaret)
                    }
                    val engineCaretNow = snapshot.getOrNull(1)?.toIntOrNull() ?: input.length
                    if (engineCaretNow < input.length) {
                        val result = engine.editPinyinAndReadState {
                            if (baseSession.isT9) {
                                engine.placeT9CodeCaret(
                                    com.kingzcheung.xime.rime.codeKeysBefore(baseSession.text, baseSession.text.length),
                                    baseSession.expectedInput,
                                    baseSession.schemaId,
                                ) { service.uiState.value.inputSessionId == state.inputSessionId }
                            } else {
                                engine.applyPinyinEdit(
                                    baseSession.expectedInput,
                                    baseSession.expectedInput,
                                    baseSession.expectedInput.length,
                                    baseSession.protectedInput.length,
                                    baseSession.protectedText,
                                    baseSession.schemaId,
                                    visibleReading = null,
                                ) { service.uiState.value.inputSessionId == state.inputSessionId }
                            }
                        }
                        if (result != null) {
                            movedResult = result
                            session = (session ?: baseSession).copy(
                                expectedInput = result.inputText,
                                t9RemainingDigits = if (baseSession.isT9) engine.t9GetRemainingDigits() else "",
                            )
                        }
                    }
                }
                withContext(Dispatchers.Main) {
                    if (service.uiState.value.inputSessionId == state.inputSessionId &&
                        service.uiState.value.currentSchemaId == state.currentSchemaId) {
                        if (t9 && unsupportedCode) android.widget.Toast.makeText(service, "请先选择左侧拼音，再编辑编码", android.widget.Toast.LENGTH_SHORT).show()
                        liveOwner = session
                        liveSession = session
                        if (session != null) {
                            if (movedResult != null) {
                                if (session.isT9) service.t9Controller.refreshAfterPreeditEdit()
                                service.sessionController.updateUIWithResult(movedResult, updateInputBoxComposition = false)
                            }
                            if (movedResult != null || session.caret != baseSession?.caret) {
                                service.showInlineEditCaret(session)
                            }
                        }
                        replied = true
                        reply(session)
                    }
                }
            } finally {
                if (!replied) {
                    withContext(NonCancellable + Dispatchers.Main) { reply(null) }
                }
            }
        }
    }

    /** Reuse the real keyboard. All edits share its FIFO and update composition immediately. */
    fun edit(owner: PinyinEditSession, key: String?, selection: Int?, replacement: String?, reply: (PinyinEditSession?) -> Unit) {
        enqueue(owner.schemaId) {
            val session = liveSession
            if (liveOwner !== owner || !owner.isActive() || session == null || !isOwnerCurrent(session)) {
                withContext(Dispatchers.Main) { reply(null) }; return@enqueue
            }
            var text = session.text
            var caret = (selection ?: session.caret).coerceIn(0, text.length)
            if (selection != null && key == null && replacement == null) caret = snapDoublePinyin(session, caret, 0)
            // 14 键与自建合并键：与编辑缓冲逐字对齐的按键（合并键大写），删改时跟着改，送进引擎的是它而不是显示的读音。
            val encodingOfSchema = com.kingzcheung.xime.settings.InputEncodingResolver.resolve(session.schemaId)
            val layoutOfSchema = encodingOfSchema.layout
            val activeMergedGroups = encodingOfSchema.mergedSpec.groups
            val merged14 = !session.isT9 && encodingOfSchema.hasMultiLetterKeys
            val unconfirmedEngineCode = session.expectedInput.drop(session.protectedInput.length)
            var keys = if (merged14) com.kingzcheung.xime.rime.merged14KeysOf(text,
                unconfirmedEngineCode) ?: text else null
            // 仅外部方案和区分大小写的英文方案原样保留分隔符；其余拼音方案（26 键全拼/双拼、14 键、自建合并键）
            // 区分显式手打 ' 与自动展示 '，送入引擎时不固化自动分词符。
            val preserveSeparators = isExternalSchema(session.schemaId) || PinyinEditBuffer.keepsCase(session.schemaId)
            var explicitSeparators = com.kingzcheung.xime.rime.explicitSeparatorMask(text, unconfirmedEngineCode)
            fun removeMaskRange(mask: BooleanArray, start: Int, end: Int): BooleanArray {
                val out = BooleanArray(mask.size - (end - start))
                System.arraycopy(mask, 0, out, 0, start)
                System.arraycopy(mask, end, out, start, mask.size - end)
                return out
            }
            fun insertMaskAt(mask: BooleanArray, at: Int, inserted: BooleanArray): BooleanArray {
                val out = BooleanArray(mask.size + inserted.size)
                System.arraycopy(mask, 0, out, 0, at)
                System.arraycopy(inserted, 0, out, at, inserted.size)
                System.arraycopy(mask, at, out, at + inserted.size, mask.size - at)
                return out
            }
            // 编码中间点了合并键（qw）：插在光标处，仍是合并键，不关掉编辑。
            // 显式滑选或长按气泡输入的单字母（如左滑 gh 出 g）直接作为精确小写字母插入，不再走旧 multiTap 轮换。
            val mergedTap = merged14 && key != null && com.kingzcheung.xime.rime.MergedLetterInput.isGroup(key, true, activeMergedGroups)
            // A nine-key digit typed at the code caret is the same ambiguous key as one typed
            // at the end: rebuild the editable code as plain keys, never a fixed letter.
            // Backspace likewise removes the key before the caret, as it does at the end.
            val t9Key = session.isT9 && replacement == null && selection == null &&
                (key?.length == 1 && key[0] in '2'..'9' || key == "delete" && text.take(caret).any { it != '\'' })
            if (t9Key) {
                val keys = text.filter { it != '\'' }.map(::t9Digit).joinToString("")
                val before = text.take(caret).count { it != '\'' }
                if (key == "delete") {
                    text = keys.removeRange(before - 1, before)
                    caret = before - 1
                } else {
                    text = keys.take(before) + key + keys.drop(before)
                    caret = before + 1
                }
            } else if (replacement != null) {
                text = if (session.isT9) PinyinEditBuffer.normalizedT9(replacement)
                    else if (isExternalSchema(session.schemaId)) PinyinEditBuffer.normalizedExternal(
                        replacement, preservesCase(session.schemaId)
                    ) { allowsExternalCodeChar(session.schemaId, it) }
                    else PinyinEditBuffer.normalized(replacement, PinyinEditBuffer.keepsCase(session.schemaId))
                keys = keys?.let { text }
                explicitSeparators = BooleanArray(text.length) { text[it] == '\'' }
                caret = text.length
            } else if (key?.startsWith("preedit_cursor:") == true) {
                val movement = key.substringAfter(":")
                caret = when (movement) {
                    "start" -> 0
                    "end" -> text.length
                    // 点气泡、小签、整行打开编辑时点在第几个字母后面：
                    // 按屏上显示的拼音对到编辑缓冲里，对不上（纠错读音、别的方案）就留在原处。
                    else -> if (movement.startsWith("letters:")) {
                        val code = service.candidateState.value.shownPreedit(service.uiState.value.inputProfile)
                        movement.removePrefix("letters:").toIntOrNull()
                            ?.let { letters ->
                                session.editOffset(code, com.kingzcheung.xime.rime.offsetAfterPreeditLetters(code, letters))
                                    ?: if (isExternalSchema(session.schemaId)) session.approximateExternalEditOffset(code, letters) else null
                            }
                            ?.let { snapDoublePinyin(session, it.coerceIn(0, text.length), 0) } ?: caret
                    } else if (movement.startsWith("inline:")) {
                        val code = service.inlinePinyinText()
                            ?: service.candidateState.value.shownPreedit(service.uiState.value.inputProfile)
                        movement.removePrefix("inline:").toIntOrNull()?.let { session.editOffset(code, it) }
                            ?.let { snapDoublePinyin(session, it, 0) } ?: caret
                    } else (movement.toIntOrNull() ?: 0).let { step ->
                        snapDoublePinyin(session, (caret + step).coerceIn(0, text.length), step.coerceIn(-1, 1))
                    }
                }
            } else if (key == "delete") {
                if (caret > 0) {
                    if (text[caret - 1] == '\'' && caret > 1 && !PinyinEditBuffer.keepsCase(session.schemaId)) {
                        text = text.removeRange(caret - 2, caret)
                        keys = keys?.removeRange(caret - 2, caret)
                        explicitSeparators = removeMaskRange(explicitSeparators, caret - 2, caret)
                        caret -= 2
                    } else {
                        text = text.removeRange(caret - 1, caret)
                        keys = keys?.removeRange(caret - 1, caret)
                        explicitSeparators = removeMaskRange(explicitSeparators, caret - 1, caret)
                        caret--
                    }
                }
                else if (if (session.isT9) session.protectedText.isEmpty() else session.protectedInput.isEmpty()) {
                    // 光标在编码最前面：编码里没有可删的，删输入框里编码前面的字，编码留着接着打
                    // （11-09 平板：原来删除键在这里没反应；#615 九键同样处理）。
                    withContext(Dispatchers.Main) {
                        if (owner.isActive() && isOwnerCurrent(session)) service.deleteBeforeComposition()
                        reply(session)
                    }
                    return@enqueue
                }
            } else if (key != null) {
                // 英文单词及带大写辅助码的外部方案（如万象 Pro）保留 Shift 打出的大写字母。
                val insertion = if (session.isT9 && key == "1") "'"
                    else if (mergedTap) com.kingzcheung.xime.rime.merged14TapDisplay(key)
                    else if (preservesCase(session.schemaId)) key else key.lowercase()
                val pressed = if (mergedTap) {
                    val rep = com.kingzcheung.xime.rime.merged14TapKey(key)
                    if (rep.length == 1 && !service.rimeEngine.spellerAlphabetHas(session.schemaId, rep[0])) rep.lowercase() else rep
                } else insertion
                val explicitTap = key == "'" || (session.isT9 && key == "1")
                keys = keys?.let { it.take(caret) + pressed + it.drop(caret) }
                explicitSeparators = insertMaskAt(explicitSeparators, caret, BooleanArray(insertion.length) { explicitTap && insertion[it] == '\'' })
                text = text.take(caret) + insertion + text.drop(caret)
                caret += insertion.length
            }
            if (text != session.text) {
                val (mergedText, mergedMask, mergedCaret) = PinyinEditBuffer.mergeSeparatorsWithMask(text, explicitSeparators, caret)
                keys = keys?.let { PinyinEditBuffer.mergeSeparators(it, caret).first }
                text = mergedText
                explicitSeparators = mergedMask
                caret = mergedCaret
                // 删光前面的音节后，开头剩下的分隔符没用：留着显示成「‘hao」（11-09 平板）。
                // 编码分大小写的方案（英文单词）里开头的撇号可能是单词本身的，不去掉。
                if (!PinyinEditBuffer.keepsCase(session.schemaId)) {
                    val lead = text.takeWhile { it == '\'' }.length
                    val trimmed = PinyinEditBuffer.dropLeadingSeparators(text, caret)
                    keys = keys?.let { PinyinEditBuffer.dropLeadingSeparators(it, caret).first }
                    if (lead > 0 && lead <= explicitSeparators.size) {
                        explicitSeparators = explicitSeparators.copyOfRange(lead, explicitSeparators.size)
                    }
                    text = trimmed.first
                    caret = trimmed.second
                    val trail = text.takeLastWhile { it == '\'' }.length
                    val trailing = PinyinEditBuffer.dropTrailingSeparators(text, caret)
                    keys = keys?.let { PinyinEditBuffer.dropTrailingSeparators(it, caret).first }
                    if (trail > 0 && trail <= explicitSeparators.size) {
                        explicitSeparators = explicitSeparators.copyOfRange(0, explicitSeparators.size - trail)
                    }
                    text = trailing.first
                    caret = trailing.second
                }
            }
            val engine = service.rimeEngine
            val changed = text != session.text
            val rawEngineBody = keys?.takeIf { it.length == text.length } ?: text
            val strippedEngineBody = if (preserveSeparators) rawEngineBody
                else com.kingzcheung.xime.rime.stripAutomaticSeparators(rawEngineBody, explicitSeparators)
            // 编辑光标与 Rime 整句翻译解耦：在编码中间增删字母时仍把引擎光标放在编码末尾，
            // 让候选栏始终按整句联想、光标前后均保持完整分词与全拼显示，改完可直接空格整句上屏。
            val snapshotCaret = if (!changed) engine.readPinyinEditSnapshot().getOrNull(1)?.toIntOrNull() else null
            val needsEngineEnd = !changed && snapshotCaret != null && snapshotCaret < session.expectedInput.length
            val result = if (changed || needsEngineEnd) {
                engine.editPinyinAndReadState {
                    if (session.isT9) (!changed || engine.applyT9PinyinEdit(session.expectedInput, text,
                        session.t9RemainingDigits, session.schemaId) { owner.isActive() && isOwnerCurrent(session) }) &&
                        engine.placeT9CodeCaret(com.kingzcheung.xime.rime.codeKeysBefore(text, text.length),
                            if (changed) null else session.expectedInput, session.schemaId) { owner.isActive() && isOwnerCurrent(session) }
                    else {
                        val engineText = if (changed) session.protectedInput + strippedEngineBody else session.expectedInput
                        engine.applyPinyinEdit(session.expectedInput, engineText,
                            engineText.length, session.protectedInput.length,
                            session.protectedText, session.schemaId, visibleReading = null) { owner.isActive() && isOwnerCurrent(session) }
                    }
                }
            } else null
            if ((changed || needsEngineEnd) && result == null) { withContext(Dispatchers.Main) { reply(null) }; return@enqueue }
            if (t9Key && result != null) {
                // Show the engine's reading of the plain keys, caret right after the new key.
                val display = PinyinEditDisplay(text, t9EditReading(session.schemaId, text,
                    result.preeditText.removePrefix(session.protectedText).trim()), true)
                caret = display.displayOffset(caret)
                text = display.text
            } else if (!session.isT9 && changed && result != null && !preserveSeparators) {
                // 14 键、26 键全拼、双拼及自建合并键删改后，Rime 可能重新分词或切换读音；
                // 同步用新展示串刷新编辑缓冲并经 mapCodeOffset 保留光标在分词符的原始一侧，
                // 避免删改后光标跳到分词符左侧或与输入框展示串失配。
                val shownAfterPrefix = result.preeditText.removePrefix(session.protectedText).trim()
                val editRaw = PinyinEditBuffer.normalized(strippedEngineBody, preservesCase(session.schemaId))
                val editReading = doublePinyinEditReading(session.schemaId, editRaw, shownAfterPrefix, activeMergedGroups.toList())
                val display = PinyinEditDisplay(
                    raw = editRaw,
                    preedit = editReading,
                    isMerged14 = layoutOfSchema == com.kingzcheung.xime.settings.InputLayout.MERGED14,
                    groups = activeMergedGroups.toList(),
                )
                val previousText = text
                text = display.text
                caret = com.kingzcheung.xime.rime.mapCodeOffset(previousText, text, caret)
            }
            val next = session.copy(
                expectedInput = result?.inputText ?: session.expectedInput,
                text = text,
                caret = caret,
                t9RemainingDigits = if (session.isT9) engine.t9GetRemainingDigits() else "",
            )
            liveSession = next
            withContext(Dispatchers.Main) {
                if (!owner.isActive() || !isOwnerCurrent(session)) return@withContext
                if (result != null && session.isT9) service.t9Controller.refreshAfterPreeditEdit()
                // A caret-only move leaves the host's text and composing span intact.
                // 改字/退格且光标在编码中间时，批前预定位组合区起点再同批写入并放回光标，
                // 既避免末尾闪烁，又兼容 Compose/WebView 等缓冲型 InputConnection。
                val restoreInlineCaret = key?.startsWith("preedit_cursor:inline:") != true
                val spanStart = if (changed && restoreInlineCaret) service.resolveInlineCompositionSpanStart() else null
                val batchIc = if (changed && restoreInlineCaret && spanStart != null) service.currentInputConnection else null
                var placedInBatch = false
                batchIc?.beginBatchEdit()
                try {
                    if (result != null) {
                        service.sessionController.updateUIWithResult(result, updateInputBoxComposition = changed)
                    }
                    // A host drag has already placed the cursor. Replaying queued positions here
                    // would pull the handle backwards while the user is still dragging it.
                    if (restoreInlineCaret && spanStart != null) {
                        placedInBatch = service.showInlineEditCaretAt(next, spanStart)
                    }
                } finally {
                    batchIc?.endBatchEdit()
                }
                if (restoreInlineCaret && !placedInBatch) {
                    service.showInlineEditCaret(next)
                }
                reply(next)
            }
        }
    }

    /**
     * 双拼只挪光标时落到音节分界（[com.kingzcheung.xime.rime.snapDoublePinyinCaret]）。读音取引擎当前的，
     * 去掉已经选好的字。别的方案原样返回。
     */
    private fun snapDoublePinyin(session: PinyinEditSession, caret: Int, direction: Int): Int {
        if (session.isT9) return if (com.kingzcheung.xime.settings.DoublePinyinSchemes.isT9(session.schemaId))
            com.kingzcheung.xime.rime.snapT9DoublePinyinCaret(session.text, caret, direction) else caret
        if (com.kingzcheung.xime.settings.InputProfiles.describe(session.schemaId).scheme !=
            com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN) return caret
        val snapshot = service.rimeEngine.readPinyinEditSnapshot()
        val reading = snapshot.getOrNull(4).orEmpty().removePrefix(snapshot.getOrNull(3).orEmpty())
            .removePrefix(session.protectedText).trim()
        return com.kingzcheung.xime.rime.snapDoublePinyinCaret(session.text, reading,
            com.kingzcheung.xime.settings.DoublePinyinSchemes.find(session.schemaId), caret, direction)
    }

    private fun t9Digit(c: Char): Char = com.kingzcheung.xime.rime.t9KeyOf(c)

    private fun doublePinyinEditReading(schemaId: String, raw: String, reading: String, groups: List<String>): String {
        if (groups.isNotEmpty() || isExternalSchema(schemaId) ||
            com.kingzcheung.xime.settings.InputProfiles.describe(schemaId).scheme !=
            com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN) return reading
        return com.kingzcheung.xime.rime.doublePinyinEditKeys(
            raw, reading, com.kingzcheung.xime.settings.DoublePinyinSchemes.find(schemaId)
        ) ?: reading
    }

    /**
     * 编辑条里九键编码的显示：九键全拼就是引擎的读音（一个字母一个键）；九键双拼的读音是全拼、一个字两个键，
     * 换成双拼键字母（#615），换不出来时显示按过的数字，保证一个字符对一个键。读音里有已选的汉字时原样。
     */
    private fun t9EditReading(schemaId: String, keys: String, reading: String): String {
        if (!com.kingzcheung.xime.settings.DoublePinyinSchemes.isT9(schemaId)) return reading
        com.kingzcheung.xime.rime.t9DoublePinyinEditKeys(keys, reading,
            com.kingzcheung.xime.settings.DoublePinyinSchemes.find(schemaId))?.let { return it }
        val digits = keys.filter { it != '\'' && !it.isWhitespace() }
        return if (digits.isNotEmpty() && digits.all { it in '2'..'9' } && reading.all { it.code < 128 }) digits else reading
    }

    private fun isOwnerCurrent(session: PinyinEditSession): Boolean = service.uiState.value.let {
        it.inputSessionId == session.inputSessionId && it.currentSchemaId == session.schemaId && !it.isAsciiMode &&
            (!session.isT9 || (it.t9RightCandidateSelectedCount == session.t9SelectionCount &&
                service.t9PartialSegments.joinToString("") { part -> part.text } == session.protectedText))
    }

}
