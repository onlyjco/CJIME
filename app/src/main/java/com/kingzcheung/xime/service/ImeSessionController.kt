package com.kingzcheung.xime.service

import com.kingzcheung.xime.keyboard.HANDWRITING_SCHEMA_ID
import com.kingzcheung.xime.keyboard.underlyingPage
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.rime.buildT9DisplayState
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputScheme
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.isPunctuationWidthSwitch
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.isT9Schema
import com.kingzcheung.xime.ui.keyboard.isHandwritingSchema
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** CyIME 引擎补丁里的选项：全角默认只换全角标点表；开着时上屏的字母、数字、空格也改成全角（日文全角英数）。 */
internal const val FULL_SHAPE_ASCII_OPTION = "cyime_full_shape_ascii"

/**
 * 字母键盘停一下后要不要让引擎补查一遍。26 键全拼补漏键和打反两种，各跟自己的开关（关掉时方案补丁已让引擎不查）；
 * 双拼补少打一个键、同一个键多按一下、两个键打反，后两种和设置页一样要先开着邻键纠错。
 */
internal fun pauseLookupWanted(
    doublePinyin: Boolean, neighbor: Boolean, typo: (com.kingzcheung.xime.settings.SpellingPatches.Typo) -> Boolean,
): Boolean {
    val omission = typo(com.kingzcheung.xime.settings.SpellingPatches.Typo.OMISSION)
    val swap = typo(com.kingzcheung.xime.settings.SpellingPatches.Typo.TRANSPOSITION)
    return if (!doublePinyin) omission || swap
        else omission || (neighbor && (swap || typo(com.kingzcheung.xime.settings.SpellingPatches.Typo.EXTRA)))
}

/**
 * 停顿纠错/整句补算查的输入：按当前布局的真实编码能力校验，避免把任意自建合并布局当成固定内置 14 键白名单。
 */
internal fun pauseInputLetters(
    input: String,
    encoding: com.kingzcheung.xime.settings.InputEncodingCapability,
    allowSeparator: Boolean = false,
): Boolean = encoding.matchesPauseTapInput(input, allowSeparator)

/** 兼容旧三参数单测调用。 */
internal fun pauseInputLetters(input: String, merged14: Boolean, allowSeparator: Boolean = false): Boolean =
    if (merged14) input.all { it in com.kingzcheung.xime.settings.MergedKeySpec.BUILTIN_14.upperTapAlphabet }
    else if (allowSeparator) input.all { it in 'a'..'z' || it == '\'' } && input.count { it in 'a'..'z' } >= 4
    else input.all { it in 'a'..'z' }

/** 方案里也有、但由设置页开关决定的 Rime 开关：不从 user.yaml 恢复，见 [ImeSessionController.applyCandidateOptions]。 */
private val SETTING_SWITCHES = setOf("traditionalization", "emoji")

/**
 * 影响 [ImeSessionController.applyCandidateOptions] 与 [ImeSessionController.syncDirectAuxTable] 的全部偏好键：
 * 任一键变更均须调用 [ImeSessionController.markCandidateOptionsDirty] 使会话选项缓存失效。
 */
internal val CANDIDATE_OPTION_PREF_KEYS: Set<String> = setOf(
    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.TRADITIONAL_OUTPUT_KEY,
    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CANDIDATE_EMOJI_KEY,
    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CANDIDATE_ALL_EMOJI_KEY,
    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.DATETIME_CANDIDATES_KEY,
    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.SYMBOL_NAMES_KEY,
    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.GREEK_LETTERS_KEY,
    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CYLM_LONG_ALTERNATIVE_KEY,
    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.RARE_CHARACTERS_KEY,
    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.JAPANESE_KANJI_KEY,
    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.KOREAN_HANJA_KEY,
    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CANTONESE_CHARACTERS_KEY,
    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.MIXED_INPUT_KEY,
    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CHINESE_ENGLISH_CANDIDATES_KEY,
    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.DOUBLE_PINYIN_DIRECT_AUX_KEY,
    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.FULL_PINYIN_DIRECT_AUX_KEY,
    com.kingzcheung.xime.settings.SpellingPatches.AUX_CODE_KEY,
    com.kingzcheung.xime.settings.CustomAuxCodeManager.PREF_KEY,
    "neighbor_correction",
    com.kingzcheung.xime.settings.SpellingPatches.Typo.TRANSPOSITION.key,
    com.kingzcheung.xime.settings.SpellingPatches.Typo.EXTRA.key,
    com.kingzcheung.xime.settings.SpellingPatches.Typo.OMISSION.key,
)

internal interface CandidateOptionsBackend {
    val isInitialized: Boolean
    fun currentSessionGeneration(): Long
    fun getCurrentSchema(): String
    var learnAsSimplified: Boolean
    fun getOption(name: String): Boolean
    fun setOption(name: String, value: Boolean)
    fun getUserConfigBool(key: String): Boolean
    fun setUserConfigBool(key: String, value: Boolean)
    fun syncDirectAuxTable(): Boolean
}

/**
 * 输入会话组合/UI 更新与方案开关。
 *
 * 承载 Rime composition 到候选栏状态的映射（applyComposition/updateUIWithResult）、
 * 方案名称/开关刷新与切换、T9 切离提交等逻辑。共享状态通过 service 引用访问。
 */
internal class GlideUnderlineTracker {
    private val lock = Any()
    private val pendingGlideFlags = ArrayDeque<Boolean>()
    private var trackedAlpha: String = ""
    private val trackedAlphaFlags = ArrayList<Boolean>()
    @Volatile private var currentGlideRanges: List<IntRange> = emptyList()

    private fun extractAlpha(text: String): String {
        val sb = StringBuilder(text.length)
        for (i in text.indices) {
            val ch = text[i]
            if (ch.isLetterOrDigit()) sb.append(ch)
        }
        return sb.toString()
    }

    private fun countAlpha(text: String, start: Int, end: Int): Int {
        var count = 0
        for (i in start until end) {
            if (text[i].isLetterOrDigit()) count++
        }
        return count
    }

    fun currentRanges(): List<IntRange> = currentGlideRanges

    fun recordTypedLetters(count: Int, fromGlide: Boolean) = synchronized(lock) {
        repeat(count.coerceAtLeast(0)) { pendingGlideFlags.addLast(fromGlide) }
    }

    fun reset() = synchronized(lock) {
        pendingGlideFlags.clear()
        trackedAlpha = ""
        trackedAlphaFlags.clear()
        currentGlideRanges = emptyList()
    }

    fun applyRawGlideEdit(
        oldRaw: String,
        editStart: Int,
        editEnd: Int,
        replacement: String,
        replacementFlags: List<Boolean>?,
    ) = synchronized(lock) {
        val oldAlpha = extractAlpha(oldRaw)
        if (trackedAlpha != oldAlpha || editStart !in 0..editEnd || editEnd > oldRaw.length) return
        val alphaStart = countAlpha(oldRaw, 0, editStart)
        val alphaEnd = alphaStart + countAlpha(oldRaw, editStart, editEnd)
        val repAlpha = StringBuilder(replacement.length)
        val repAlphaFlags = ArrayList<Boolean>(replacement.length)
        for (i in replacement.indices) {
            val ch = replacement[i]
            if (ch.isLetterOrDigit()) {
                repAlpha.append(ch)
                repAlphaFlags.add(replacementFlags?.getOrElse(i) { false } ?: false)
            }
        }
        val nextFlags = ArrayList<Boolean>(trackedAlphaFlags.size - (alphaEnd - alphaStart) + repAlphaFlags.size)
        for (i in 0 until alphaStart) nextFlags.add(trackedAlphaFlags.getOrElse(i) { false })
        nextFlags.addAll(repAlphaFlags)
        for (i in alphaEnd until trackedAlphaFlags.size) nextFlags.add(trackedAlphaFlags.getOrElse(i) { false })
        trackedAlphaFlags.clear()
        trackedAlphaFlags.addAll(nextFlags)
        trackedAlpha = trackedAlpha.substring(0, alphaStart) + repAlpha.toString() + trackedAlpha.substring(alphaEnd)
        pendingGlideFlags.clear()
    }

    fun sync(rawInput: String, displayText: String, isComposing: Boolean): List<IntRange> = synchronized(lock) {
        if (!isComposing || rawInput.isEmpty() || displayText.isEmpty()) {
            reset()
            return emptyList()
        }
        // 仅按有效编码字符（忽略 `'` 等分词符）做 diff，避免编辑中间编码写回分词符时
        // 共同前缀/后缀停在首尾 `'` 处而误清中间全部滑行下划线。
        val newAlpha = extractAlpha(rawInput)
        val minLen = minOf(trackedAlpha.length, newAlpha.length)
        var prefix = 0
        while (prefix < minLen && trackedAlpha[prefix] == newAlpha[prefix]) prefix++
        var suffix = 0
        val maxSuffix = minLen - prefix
        while (suffix < maxSuffix &&
            trackedAlpha[trackedAlpha.length - 1 - suffix] == newAlpha[newAlpha.length - 1 - suffix]
        ) suffix++
        if (prefix + suffix < trackedAlpha.length || prefix + suffix < newAlpha.length) {
            val oldTailStart = trackedAlpha.length - suffix
            val newMidEnd = newAlpha.length - suffix
            val nextFlags = ArrayList<Boolean>(newAlpha.length)
            for (i in 0 until prefix) nextFlags.add(trackedAlphaFlags.getOrElse(i) { false })
            for (i in prefix until newMidEnd) {
                nextFlags.add(pendingGlideFlags.removeFirstOrNull() ?: false)
            }
            for (i in oldTailStart until trackedAlpha.length) nextFlags.add(trackedAlphaFlags.getOrElse(i) { false })
            trackedAlphaFlags.clear()
            trackedAlphaFlags.addAll(nextFlags)
            trackedAlpha = newAlpha
        }

        val alphaFlags = trackedAlphaFlags
        if (alphaFlags.isEmpty() || alphaFlags.none { it }) {
            currentGlideRanges = emptyList()
            return emptyList()
        }
        if (alphaFlags.all { it }) {
            val all = listOf(0 until displayText.length)
            currentGlideRanges = all
            return all
        }
        val displayAlphaIndices = ArrayList<Int>(displayText.length)
        for (i in displayText.indices) {
            if (displayText[i].isLetterOrDigit()) displayAlphaIndices.add(i)
        }
        if (displayAlphaIndices.isEmpty()) {
            currentGlideRanges = emptyList()
            return emptyList()
        }
        val charUnderlined = BooleanArray(displayText.length)
        val totalDisplay = displayAlphaIndices.size
        val totalRaw = alphaFlags.size
        for (k in 0 until totalDisplay) {
            val rawIdx = if (totalDisplay == totalRaw) k else (k * totalRaw / totalDisplay).coerceIn(0, totalRaw - 1)
            charUnderlined[displayAlphaIndices[k]] = alphaFlags[rawIdx]
        }
        for (i in 1 until displayText.length - 1) {
            if (!displayText[i].isLetterOrDigit() && charUnderlined[i - 1] && charUnderlined[i + 1]) {
                charUnderlined[i] = true
            }
        }
        val ranges = ArrayList<IntRange>()
        var start = -1
        for (i in charUnderlined.indices) {
            if (charUnderlined[i] && start < 0) start = i
            else if (!charUnderlined[i] && start >= 0) {
                ranges.add(start until i)
                start = -1
            }
        }
        if (start >= 0) ranges.add(start until charUnderlined.size)
        currentGlideRanges = ranges
        return ranges
    }
}

internal class ImeSessionController(private val service: XimeInputMethodService) {
    private var omissionJob: kotlinx.coroutines.Job? = null
    private var omissionRevision = 0L
    private val omissionPause = OmissionPause()
    /** 上一帧九键编码属于哪个输入框和方案；只有同一个才能借上一帧的字母编码，见 [com.kingzcheung.xime.rime.t9RawPreedit]。 */
    private var t9PreeditOwner: Pair<Long, String>? = null

    /**
     * 最近一次交给界面的引擎原始输入（九键是数字串）。九键的 candidateState.inputText 是回显（hua），
     * 九键滑行要按前面已打的数字挑同形编码（先打 hua 再划 xing），得用这个（11-23 平板实测出 华中）。
     */
    @Volatile var engineInput: String = ""
        private set
    private val t9DigitPreeditLog = T9DigitPreeditLog()

    internal fun cancelOmissionRefinement() {
        omissionJob?.cancel()
        omissionJob = null
    }

    private fun scheduleOmission(ascii: Boolean) {
        val state = service.candidateState.value
        if (state.engineRevision == omissionRevision) return
        omissionRevision = state.engineRevision
        omissionJob?.cancel()
        omissionPause.onComposition(state.inputText.length, android.os.SystemClock.uptimeMillis())
        val ui = service.uiState.value
        val profile = ui.inputProfile
        // 双拼 26 键（11-16）停一下后也补：少打一个键、同一个键多按一下、两个键打反。
        val doublePinyin = profile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN
        val zhuyin = profile.scheme == com.kingzcheung.xime.settings.InputScheme.ZHUYIN
        val encoding = com.kingzcheung.xime.settings.InputEncodingResolver.resolve(profile, ui.currentSchemaId)
        val exactLetterLayout = encoding.protocol == com.kingzcheung.xime.settings.InputEncodingProtocol.EXACT_LETTERS
        // 内置 14 键全拼与 14 键双拼均挂载了停顿整句补算与 t9_rerank 神经重排；自建异构合并键不误套固定 14 键白名单。
        val merged14 = (profile.scheme == com.kingzcheung.xime.settings.InputScheme.PINYIN || doublePinyin) &&
            encoding.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14
        if (ascii || !service.isChineseMode || !state.isComposing || state.hasPrevPage ||
            profile.language != InputLanguage.CHINESE ||
            (profile.scheme != com.kingzcheung.xime.settings.InputScheme.PINYIN && !doublePinyin && !zhuyin) ||
            (!exactLetterLayout && !merged14 && !zhuyin) ||
            profile.mode != com.kingzcheung.xime.settings.InputMode.KEYBOARD ||
            state.inputText.length !in 4..80 ||
            (!zhuyin && !pauseInputLetters(state.inputText, encoding, allowSeparator = doublePinyin)) ||
            (zhuyin && !ZhuyinKeys.isPauseRefinableInput(state.inputText))) return
        // 26 键全拼/双拼与内置 14 键全拼/双拼均配置了停顿整句补算（t9/model_sentences_on_pause）与树注意力重排（t9/sentence_model），
        // 即使关闭纠错开关仍需触发停顿补算（底层若未安装模型或无规则会直接零开销返回）。
        val length = state.inputText.length
        omissionJob = service.serviceScope.launch(Dispatchers.Main.immediate) {
            // 停顿按自己的打字节奏算，打字途中不补算；补算占着引擎时退格和下一键都得等（见 OmissionPause）。
            kotlinx.coroutines.delay(omissionPause.delayMs())
            if (service.uiState.value.inputSessionId != ui.inputSessionId ||
                !state.hasSameSelectionSource(service.candidateState.value) || service.inputCommands.hasPendingCommands ||
                !omissionPause.withinBudget(length, android.os.SystemClock.uptimeMillis()))
                return@launch
            var elapsedMs = -1L
            val changed = withContext(service.keyProcessingDispatcher) {
                if (service.inputCommands.hasPendingCommands || service.rimeEngine.hasLockedPinyinSyllables()) {
                    return@withContext false
                }
                val started = android.os.SystemClock.uptimeMillis()
                service.rimeEngine.refineOmission(state.engineRevision).also {
                    elapsedMs = android.os.SystemClock.uptimeMillis() - started
                }
            }
            if (elapsedMs >= 0) {
                omissionPause.onRefined(length, elapsedMs, android.os.SystemClock.uptimeMillis())
                if (KeyLatencyProbe.enabled) android.util.Log.d(KeyLatencyProbe.TAG, "refine len=$length ms=$elapsedMs changed=$changed")
            }
            if (changed && service.uiState.value.inputSessionId == ui.inputSessionId &&
                service.candidateState.value.engineRevision == state.engineRevision &&
                !service.inputCommands.hasPendingCommands) {
                omissionRevision = state.engineRevision + 1
                service.updateUI()
            }
        }
    }

    private data class CompositionSnapshotInput(
        val inputText: String,
        val rawPreedit: String,
        val candidates: List<com.kingzcheung.xime.rime.RimeCandidate>,
        val isAsciiMode: Boolean,
        val hasNextPage: Boolean,
        val hasPrevPage: Boolean,
        val engineRevision: Long,
        val traceEventId: Int?,
        val pluginActions: List<CandidateAction>,
        val t9PluginInjections: List<T9CandidateInjection>,
        val includeT9Actions: Boolean,
        val writeAsciiModeToUiState: Boolean,
        val collapseEmptyCandidatePage: Boolean,
        val updateInputBoxComposition: Boolean,
        val preserveInlineCaret: Boolean,
        val forceResetInlineCaret: Boolean,
    )

    private data class PublishedDisplay(
        val displayText: String,
        val candidates: List<String>,
        val comments: List<String>,
        val actions: List<CandidateAction>,
        val isComposing: Boolean,
    )

    private fun resolvePublishedDisplay(
        inputText: String,
        preeditText: String,
        candidatesWithComments: List<com.kingzcheung.xime.rime.RimeCandidate>,
        filteredTexts: List<String>,
        filteredComments: List<String>,
        isT9Schema: Boolean,
        pluginActions: List<CandidateAction>,
        t9PluginInjections: List<T9CandidateInjection>,
        includeT9Actions: Boolean,
    ): PublishedDisplay {
        if (!isT9Schema) {
            // 非 T9 方案：preeditText 用引擎回显（带音节分隔符，如全拼 ni'hao）供候选栏展示；
            // inputText 保留原始键入串（无分隔）——空格/切模式等提交路径会把它直接上屏，
            // 不能混入回显字符。
            return PublishedDisplay(
                displayText = preeditText.ifEmpty { inputText },
                candidates = filteredTexts,
                comments = filteredComments,
                actions = pluginActions,
                isComposing = inputText.isNotEmpty(),
            )
        }
        // T9 编码显示永不回退原始数字 input：preedit 缺失，或含未转换数字
        //（合成切不出词时引擎把原始输入当编码回退，如全拼+简拼混合态）时，
        // 仅在上一帧归属同一会话且同一方案时才保留上一帧字母编码，防止跨方案借用旧编码。
        val ui = service.uiState.value
        val owner = ui.inputSessionId to ui.currentSchemaId
        val previous = service.candidateState.value
        val rawPreedit = com.kingzcheung.xime.rime.t9RawPreedit(
            preeditText,
            inputText,
            previous.preeditText,
            previous.isComposing,
            t9PreeditOwner == owner,
        )
        t9PreeditOwner = if (inputText.isEmpty()) null else owner
        if (inputText.isNotEmpty() && preeditText.any { it.isDigit() }) {
            t9DigitPreeditLog.note(
                inputText.length,
                preeditText.count { it.isDigit() },
                candidatesWithComments.size,
                candidatesWithComments.firstOrNull()?.comment?.count { it != ' ' && it != '\'' } ?: 0,
                rawPreedit.isNotEmpty(),
            )
        }
        FileLogger.i(XimeInputMethodService.TAG) {
            "T9 display: enginePreedit='$preeditText' rawPreedit='$rawPreedit' input='$inputText' partials=${service.t9PartialSegments.size}"
        }
        // preedit 转换由 C++ t9_filter 完成，Kotlin 侧直接使用引擎输出的 preedit
        val display = buildT9DisplayState(
            service.t9PartialSegments.map { it.text },
            rawPreedit,
            inputText,
            filteredTexts,
            filteredComments,
        )
        if (!includeT9Actions && t9PluginInjections.isEmpty()) {
            return PublishedDisplay(
                displayText = display.displayText,
                candidates = display.displayCandidates,
                comments = display.displayComments,
                actions = emptyList(),
                isComposing = display.isComposing,
            )
        }
        // T9 插件候选按引擎锚点插入（transformForT9 已把插件输出顺序折叠为
        // anchorEngineIndex；编码命中→锚 0→第二候选位，内容命中→跟随对应候选；
        // 无锚点追加末尾）。引擎段 actions 用平行 index 引用（T9 点击走引擎分支，
        // 不实际消费 engineIndex，仅用于插件候选分流）
        val baseCands = display.displayCandidates
        val baseComments = display.displayComments
        val byAnchor = t9PluginInjections.filter { it.contactName == null && it.glideInput == null }
            .groupBy { it.anchorEngineIndex }
        val mergedCands = ArrayList<String>(baseCands.size + t9PluginInjections.size)
        val mergedComments = ArrayList<String>(mergedCands.size)
        val mergedActions = ArrayList<CandidateAction>(mergedCands.size)
        for ((idx, cand) in baseCands.withIndex()) {
            byAnchor[idx]?.forEach { inj ->
                mergedCands.add(inj.snapshot.text)
                mergedComments.add(inj.snapshot.comment)
                mergedActions.add(CandidateAction.plugin(inj.snapshot.text))
            }
            mergedCands.add(cand)
            mergedComments.add(baseComments.getOrElse(idx) { "" })
            mergedActions.add(CandidateAction.engine(idx))
        }
        byAnchor[null]?.forEach { inj ->
            mergedCands.add(inj.snapshot.text)
            mergedComments.add(inj.snapshot.comment)
            mergedActions.add(CandidateAction.plugin(inj.snapshot.text))
        }
        // 九键滑行的备选（#214）：插在首选之后；已经分段上屏了一部分时不给（这一笔已不是整个组合）。
        if (service.t9PartialSegments.isEmpty() && mergedCands.isNotEmpty()) {
            val glide = t9PluginInjections.filter { it.glideInput != null && it.snapshot.text !in mergedCands }
            glide.forEachIndexed { i, inj ->
                mergedCands.add(1 + i, inj.snapshot.text)
                mergedComments.add(1 + i, inj.snapshot.comment)
                mergedActions.add(1 + i, CandidateAction.glide(inj.snapshot.text, inj.glideInput!!))
            }
        }
        // 通讯录的人名、号码（不学习）：已经分段上屏了一部分时不给，免得只上屏名字丢了前面的字。
        val contacts = if (service.t9PartialSegments.isNotEmpty()) emptyList() else t9PluginInjections.mapNotNull { inj ->
            inj.contactName?.let { com.kingzcheung.xime.contacts.ContactItem(inj.snapshot.text, inj.snapshot.comment, it) }
        }
        val rows = com.kingzcheung.xime.contacts.ContactCandidates.merge(
            com.kingzcheung.xime.contacts.CandidateRows(mergedCands, mergedComments, mergedActions),
            contacts,
        )
        return PublishedDisplay(
            displayText = display.displayText,
            candidates = rows.texts,
            comments = rows.comments,
            actions = rows.actions,
            isComposing = display.isComposing,
        )
    }

    private fun publishCompositionSnapshot(snapshot: CompositionSnapshotInput) {
        if (suppressFieldComposition()) return
        val inputText = snapshot.inputText
        val isAsciiMode = snapshot.isAsciiMode
        val candidatesWithComments = snapshot.candidates
        val preeditText = service.japaneseInputController.normalizePreedit(inputText, snapshot.rawPreedit)
        val previousState = service.candidateState.value
        val pendingEnglish = previousState.pendingEnglishText

        val (filteredTexts, filteredComments) = if (isAsciiMode) {
            val filtered = candidatesWithComments.filterNot { candidate ->
                candidate.text.any { it.code in 0x4E00..0x9FFF }
            }
            filtered.map { it.text } to filtered.map { it.comment }
        } else {
            candidatesWithComments.map { it.text } to candidatesWithComments.map { it.comment }
        }

        val currentSchemaId = service.uiState.value.currentSchemaId
        val isT9Schema = isT9Schema(currentSchemaId)
        val published = resolvePublishedDisplay(
            inputText = inputText,
            preeditText = preeditText,
            candidatesWithComments = candidatesWithComments,
            filteredTexts = filteredTexts,
            filteredComments = filteredComments,
            isT9Schema = isT9Schema,
            pluginActions = snapshot.pluginActions,
            t9PluginInjections = snapshot.t9PluginInjections,
            includeT9Actions = snapshot.includeT9Actions,
        )
        val displayText = com.kingzcheung.xime.rime.editablePreeditText(
            published.displayText,
            currentSchemaId,
            isAsciiMode,
        )
        // 用户开始实际输入时，清除候选栏中残留的 inline suggestions
        if (displayText.isNotEmpty() || published.candidates.isNotEmpty()) {
            service.dismissInlineSuggestions()
        }

        val glideRanges = syncGlideUnderlineRanges(inputText, displayText, published.isComposing)
        engineInput = inputText
        val latestBeforeWrite = service.candidateState.value
        if (!published.isComposing || displayText.isEmpty()) {
            inputBoxSyllableToken = null
        }
        val nextAssociations = if ((isAsciiMode || !service.isChineseMode) && pendingEnglish.isEmpty() &&
            !EmailSuffixes.isSuggestionList(latestBeforeWrite.associationCandidates)
        ) {
            emptyList()
        } else {
            latestBeforeWrite.associationCandidates
        }
        service.candidateState.value = latestBeforeWrite.copy(
            traceEventId = snapshot.traceEventId ?: latestBeforeWrite.traceEventId,
            engineRevision = snapshot.engineRevision,
            // T9 保持合成显示态同源；非 T9 仅显示层用 preedit 回显，inputText 保留原始键入串
            inputText = if (isT9Schema) displayText else inputText,
            preeditText = displayText,
            candidates = published.candidates,
            candidateComments = published.comments,
            learnedCandidates = candidatesWithComments.filter { it.learned }.mapTo(HashSet()) { it.text },
            correctedCandidates = candidatesWithComments.filter { it.correction.isNotEmpty() }.associate { it.text to it.correction },
            compactCorrectionCandidates = candidatesWithComments
                .filter { it.correction.isNotEmpty() && it.compactCorrection }
                .mapTo(HashSet()) { it.text },
            isComposing = published.isComposing,
            glideUnderlineRanges = glideRanges,
            associationCandidates = nextAssociations,
            favoriteMatches = if (published.isComposing) emptyList() else latestBeforeWrite.favoriteMatches,
            isShowingRecentClipboard = false,
            hasNextPage = snapshot.hasNextPage,
            hasPrevPage = snapshot.hasPrevPage,
            candidateActions = published.actions,
        )
        if (snapshot.writeAsciiModeToUiState) {
            service.uiState.value = service.uiState.value.copy(isAsciiMode = isAsciiMode)
        } else if (isAsciiMode != service.uiState.value.isAsciiMode) {
            FileLogger.i(XimeInputMethodService.TAG, "applyComposition: ascii ${service.uiState.value.isAsciiMode}->$isAsciiMode")
        }
        // 展开态时刷新跨页全量候选并重置页码（编码已变化）
        scheduleOmission(isAsciiMode)
        service.refreshExpandedCandidates()
        if (snapshot.collapseEmptyCandidatePage) {
            // 候选展开页：编码删空（候选与联想均空）时自动收起，不留空页
            service.maybeCollapseCandidatePage()
        }
        // composing 快照 → 插件（input_changed 事件；T9 与候选栏同源显示态）
        service.pluginEvents.dispatchInputChanged(if (isT9Schema) displayText else inputText)

        if (pendingEnglish.isNotEmpty() && !service.isSecretEditor() && service.supportsEnglishCandidateReplace() &&
            !EmailSuffixes.isSuggestionList(service.candidateState.value.associationCandidates)
        ) {
            service.keyRouter.requestEnglishCompletions(service.candidateState.value)
        }

        // 在键盘自己的输入栏里打字（翻译栏等）：编码在栏里，不去动应用输入框（翻译栏写在那里的译文是组合区，
        // 这里收尾会把它定下来，下一次译文就接在后面了）。
        if (snapshot.updateInputBoxComposition && !service.uiState.value.inputTarget.isInternal) {
            syncInputBoxComposition(
                ic = service.currentInputConnection,
                isComposing = published.isComposing,
                displayText = displayText,
                isT9Schema = isT9Schema,
                preserveInlineCaret = snapshot.preserveInlineCaret,
                forceCaretEnd = snapshot.forceResetInlineCaret,
            )
        }
    }

    internal fun applyComposition(
        composition: com.kingzcheung.xime.rime.RimeComposition,
        pluginActions: List<CandidateAction> = emptyList(),
        t9PluginInjections: List<T9CandidateInjection> = emptyList(),
    ) = publishCompositionSnapshot(
        CompositionSnapshotInput(
            inputText = composition.input,
            rawPreedit = composition.preedit,
            candidates = composition.candidates.toList(),
            isAsciiMode = composition.isAsciiMode,
            hasNextPage = composition.hasNextPage,
            hasPrevPage = composition.hasPrevPage,
            engineRevision = composition.engineRevision,
            traceEventId = composition.traceEventId,
            pluginActions = pluginActions,
            t9PluginInjections = t9PluginInjections,
            includeT9Actions = true,
            writeAsciiModeToUiState = false,
            collapseEmptyCandidatePage = false,
            updateInputBoxComposition = true,
            preserveInlineCaret = true,
            forceResetInlineCaret = false,
        )
    )

    /** 九键「下一项」换了高亮或局部修改结束后：刷新输入框编码，必要时将光标强制归回编码尾部。 */
    internal fun refreshInputBoxComposition(forceCaretEnd: Boolean = false) {
        if (TerminalEditor.inputTextLocation(service) != SettingsPreferences.INPUT_TEXT_INPUT_BOX ||
            service.uiState.value.inputTarget.isInternal) return
        val state = service.candidateState.value
        val text = state.shownPreedit(service.uiState.value.inputProfile)
        if (state.isComposing && text.isNotEmpty()) {
            showInputBoxComposition(service.currentInputConnection, text, forceCaretEnd = forceCaretEnd)
        }
    }

    /** 按字母记录输入来源（true = 滑行，false = 点按），用于给混合输入里的滑行片段精准加下划线。 */
    private val glideTracker = GlideUnderlineTracker()

    internal fun recordTypedLetters(count: Int, fromGlide: Boolean) = glideTracker.recordTypedLetters(count, fromGlide)

    internal fun resetGlideTracking() = glideTracker.reset()

    /**
     * 局部修改或滑行异码替换落地前，直接按 [editStart, editEnd) 拼接更新 [trackedRawInput] 与
     * [trackedRawFlags]，保留修改点左右两侧原有滑行标记，同时精准写入替换段的滑行/点按来源。
     */
    internal fun applyRawGlideEdit(
        oldRaw: String,
        editStart: Int,
        editEnd: Int,
        replacement: String,
        replacementFlags: List<Boolean>?,
    ) = glideTracker.applyRawGlideEdit(oldRaw, editStart, editEnd, replacement, replacementFlags)

    internal fun syncGlideUnderlineRanges(rawInput: String, displayText: String, isComposing: Boolean): List<IntRange> =
        glideTracker.sync(rawInput, displayText, isComposing)

    /** 宿主输入框模式下当前展开页音节选择的连续前缀高亮 token 索引（null = 无高亮）。 */
    @Volatile
    internal var inputBoxSyllableToken: Int? = null
        private set

    internal fun updateInputBoxSyllableToken(token: Int?, refresh: Boolean = true) {
        if (inputBoxSyllableToken == token) return
        inputBoxSyllableToken = token
        if (refresh && !service.compositionEditHost.isInSentenceEdit) {
            refreshInputBoxComposition()
        }
    }

    /** 仅滑行片段在输入框组合编码下显示横线；并附带当前高亮候选的纠错原地标红（统一常开）及选音节前缀蓝底框选。 */
    internal fun styledInputBoxComposing(text: String): CharSequence =
        styledInputBoxComposing(text, glideTracker.currentRanges())

    private fun currentCorrectionErrorRanges(text: String): List<IntRange> {
        if (text.isEmpty()) return emptyList()
        val cs = service.candidateState.value
        if (!cs.isComposing || service.uiState.value.isAsciiMode || cs.correctedCandidates.isEmpty()) return emptyList()
        val highlighted = cs.candidates.getOrNull(cs.candidateFocus?.index ?: 0) ?: cs.candidates.firstOrNull() ?: return emptyList()
        val marks = cs.correctedCandidates[highlighted] ?: return emptyList()
        val scheme = com.kingzcheung.xime.settings.DoublePinyinSchemes.find(service.uiState.value.currentSchemaId)
        val rawKeys = com.kingzcheung.xime.settings.SpellingPatches.doublePinyinRawPreedit(service)
        return com.kingzcheung.xime.rime.CorrectionMarks.inputBoxErrorRanges(text, marks, scheme, rawKeys)
    }

    private fun styledInputBoxComposing(text: String, ranges: List<IntRange>): CharSequence {
        if (text.isEmpty()) return text
        val errorRanges = currentCorrectionErrorRanges(text)
        val highlight = inputBoxSyllableToken?.let { token ->
            preeditSelectionRange(text, null, syllableTokenIndex = token)
        }
        return sentenceCodeHighlight(
            text = text,
            from = highlight?.first ?: 0,
            to = highlight?.let { it.last + 1 } ?: 0,
            underlineRanges = ranges,
            errorRanges = errorRanges,
        )
    }

    /**
     * 同步宿主输入框组合显示：
     * - 「编码显示在输入框」开启时显示完整编码（含滑行下划线与纠错标红）；
     * - 关闭「显示编码预览」时保持输入框不出现任何拼音字母，但在长句分步选词后将已选定的汉字前缀实时显示到输入框，
     *   避免关编码用户看不到已选段；整句上屏或退格撤销时自动替换/清理，保留完整退格撤销与整句学习。
     */
    private fun syncInputBoxComposition(
        ic: android.view.inputmethod.InputConnection?,
        isComposing: Boolean,
        displayText: String,
        isT9Schema: Boolean,
        forceCaretEnd: Boolean = false,
        preserveInlineCaret: Boolean = false,
    ) {
        if (TerminalEditor.inputTextLocation(service) == SettingsPreferences.INPUT_TEXT_INPUT_BOX) {
            if (isComposing && displayText.isNotEmpty()) {
                showInputBoxComposition(
                    ic,
                    displayText,
                    forceCaretEnd = forceCaretEnd,
                    preserveInlineCaret = preserveInlineCaret,
                )
            } else {
                service.endComposingInputBox()
            }
            return
        }
        if (!SettingsPreferences.showPreeditPreview(service) &&
            !TerminalEditor.active &&
            !TerminalEditor.voiceActive &&
            !service.uiState.value.isRadicalLookupMode &&
            !service.uiState.value.isAsciiMode
        ) {
            val confirmedPrefix = if (isComposing) {
                if (isT9Schema) {
                    service.t9PartialSegments.joinToString("") { it.text }
                } else {
                    extractConfirmedPreeditPrefix(displayText)
                }
            } else {
                ""
            }
            if (confirmedPrefix.isNotEmpty()) {
                showConfirmedPrefixInInputBox(ic, confirmedPrefix)
            } else {
                service.endComposingInputBox()
            }
        }
    }

    /** 关闭编码预览时仅把已选定的汉字前缀写入输入框组合区（纯文本，无下划线/标红），隐藏剩余拼音编码。 */
    private fun showConfirmedPrefixInInputBox(ic: android.view.inputmethod.InputConnection?, confirmedPrefix: String) {
        if (ic == null || service.uiState.value.inputTarget.isInternal) return
        if (service.inlinePinyinText() == confirmedPrefix) return
        if (ic.setComposingText(confirmedPrefix, 1)) service.markInputBoxComposing(confirmedPrefix)
    }

    /** 在输入框模式向编辑器写入编码文本。 */
    private fun showInputBoxComposition(
        ic: android.view.inputmethod.InputConnection?,
        displayText: String,
        forceCaretEnd: Boolean = false,
        preserveInlineCaret: Boolean = false,
    ) {
        // Android may detach the editor while a queued candidate snapshot is being delivered.
        if (ic == null) return
        // Typing into the keyboard's own field (clipboard search, tool panel, quick send): the pinyin
        // belongs there, never in the app behind it. 26-key search wrote it into the app's field and it
        // stayed after search closed (10-30 device check); all three callers pass through here.
        if (service.uiState.value.inputTarget.isInternal) return
        if (!forceCaretEnd && service.keepInlineEditCaret(displayText)) return
        // 停顿补算（scheduleOmission / updateUI）在编码中间编辑时刷新了新读音：
        // 按键位映射保留原中间光标，防止光标突然被弹回编码末尾导致下一键打偏。
        if (!forceCaretEnd && preserveInlineCaret && service.hasInlinePinyinCaretInside()) {
            val previous = service.inlinePinyinText()
            if (previous != null && previous != displayText) {
                val mappedCaret = com.kingzcheung.xime.rime.mapCodeOffset(previous, displayText, service.inlinePinyinCaret())
                showInputBoxCompositionWithCaret(ic, displayText, mappedCaret)
                return
            }
        }
        // 第二参数为 1：光标相对编码起始偏移 1 个字符，使光标落在编码末尾，
        // 避免传 displayText.length 时被 AOSP 钳制到整段文本末尾（光标跑到最右边）。
        // 标记输入框存在 composing 区域：endComposingInputBox 仅在此标记下执行 setComposingText("") 清空，
        // 否则该调用会在光标处插入空串，光标处有选中文字时等于删除选区。
        val styled = styledInputBoxComposing(displayText, glideTracker.currentRanges())
        val prelocatedStart = if (forceCaretEnd && service.hasInlinePinyinCaretInside()) {
            service.resolveInlineCompositionSpanStart()
        } else {
            null
        }
        if (prelocatedStart != null) {
            ic.beginBatchEdit()
            try {
                if (ic.setComposingText(styled, 1)) {
                    service.markInputBoxComposing(displayText)
                    val endPos = prelocatedStart + displayText.length
                    if (endPos >= 0) ic.setSelection(endPos, endPos)
                }
            } finally {
                ic.endBatchEdit()
            }
        } else {
            if (ic.setComposingText(styled, 1)) service.markInputBoxComposing(displayText)
        }
    }

    /** 写读音后把输入框光标挪到读音里第 [caret] 个字后面（setComposingText 只能把光标放在两头）；批前预定位起点再同批提交，兼顾无闪烁与缓冲型连接。 */
    private fun showInputBoxCompositionWithCaret(ic: android.view.inputmethod.InputConnection, text: String, caret: Int) {
        val styled = styledInputBoxComposing(text, glideTracker.currentRanges())
        val prelocatedStart = service.resolveInlineCompositionSpanStart() ?: run {
            if (service.inlinePinyinText() != null) null
            else runCatching { ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0) }.getOrNull()
                ?.takeIf { it.startOffset >= 0 && it.selectionStart >= 0 && it.selectionStart == it.selectionEnd }
                ?.let { it.startOffset + it.selectionStart }
        }
        var written = false
        var placed = false
        if (prelocatedStart != null) {
            ic.beginBatchEdit()
            try {
                if (!ic.setComposingText(styled, 1)) return
                written = true
                service.markInputBoxComposing(text)
                val position = prelocatedStart + caret
                if (position >= 0 && ic.setSelection(position, position)) {
                    service.moveInlineCompositionCaret(caret)
                    placed = true
                }
            } finally {
                ic.endBatchEdit()
            }
        } else {
            if (!ic.setComposingText(styled, 1)) return
            written = true
            service.markInputBoxComposing(text)
        }
        if (written && !placed) {
            val value = runCatching { ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0) }.getOrNull() ?: return
            if (value.startOffset < 0 || value.selectionStart != value.selectionEnd) return
            val position = value.startOffset + value.selectionStart - (text.length - caret)
            if (position >= 0 && ic.setSelection(position, position)) service.moveInlineCompositionCaret(caret)
        }
    }

    internal fun updateUIWithResult(
        result: com.kingzcheung.xime.rime.RimeProcessResult,
        pluginActions: List<CandidateAction> = emptyList(),
        updateInputBoxComposition: Boolean = true,
        forceResetInlineCaret: Boolean = false,
    ) = publishCompositionSnapshot(
        CompositionSnapshotInput(
            inputText = result.inputText,
            rawPreedit = result.preeditText,
            candidates = result.candidates.toList(),
            isAsciiMode = result.isAsciiMode,
            hasNextPage = result.hasNextPage,
            hasPrevPage = result.hasPrevPage,
            engineRevision = result.engineRevision,
            traceEventId = null,
            pluginActions = pluginActions,
            t9PluginInjections = emptyList(),
            includeT9Actions = false,
            writeAsciiModeToUiState = true,
            collapseEmptyCandidatePage = true,
            updateInputBoxComposition = updateInputBoxComposition,
            preserveInlineCaret = false,
            forceResetInlineCaret = forceResetInlineCaret,
        )
    )

    private val schemaRefreshRevision = java.util.concurrent.atomic.AtomicLong()

    internal fun updateSchemaName() {
        val revision = schemaRefreshRevision.incrementAndGet()
        val context = service
        service.serviceScope.launch(Dispatchers.IO) {
            val page = service.keyboardViewModel.page.value
            val isHandwritingMode = (page.underlyingPage() as? com.kingzcheung.xime.keyboard.KeyboardPage.Main)?.type == com.kingzcheung.xime.keyboard.MainType.HANDWRITING
            val engineSchemaId = service.rimeEngine.getCurrentSchema()
            // session 未就绪时 getCurrentSchema() 返回空串：用持久化方案兜底，
            // 避免空值覆盖已正确的 currentSchemaId/schemaName 导致键盘退化为全键盘
            val currentSchemaId = when {
                // 引擎已切到非手写方案时以引擎为准：键盘若仍停留手写页（部署期间
                // fallback 的残留），钉死 handwriting 会让 UI 与引擎永久脱节，
                // 表现为选完方案后键盘卡在手写页
                engineSchemaId.isNotEmpty() && !isHandwritingSchema(engineSchemaId) -> engineSchemaId
                // 手写页在态时报告当前持久化的手写方案 id（内置为 handwriting，
                // 第三方手写方案报告其自身 id，方案名/图标显示才正确）
                isHandwritingMode -> SettingsPreferences.getCurrentSchema(context)
                    .takeIf { isHandwritingSchema(it) } ?: HANDWRITING_SCHEMA_ID
                engineSchemaId.isNotEmpty() -> engineSchemaId
                else -> SettingsPreferences.getCurrentSchema(context)
            }
            val name = SchemaManager.getSchemaDisplayName(context, currentSchemaId)

            val schemas = SchemaManager.keyboardMenuSchemas(context)

            withContext(Dispatchers.Main) {
                if (revision != schemaRefreshRevision.get()) return@withContext
                if (service.uiState.value.isRadicalLookupMode) {
                    service.uiState.value = service.uiState.value.copy(
                        schemaName = ImeSchemaController.RADICAL_LOOKUP_LABEL,
                        schemas = schemas,
                    )
                    return@withContext
                }
                service.uiState.value = service.uiState.value.copy(
                    schemaName = name ?: currentSchemaId,
                    currentSchemaId = currentSchemaId,
                    schemas = schemas
                )
                refreshSchemaSwitches()
            }
        }
    }

    /** 读取当前引擎方案 `switches` 的实际取值，组装成菜单栏可展示的状态。 */
    private fun loadSchemaSwitches(schemaId: String): List<com.kingzcheung.xime.viewmodel.SchemaSwitchUiState> {
        if (schemaId.isEmpty()) return emptyList()
        val defs = SchemaManager.getSchemaSwitches(service, schemaId)
        // 不能取英文态下恒为半角的值：切回中文不会重新读取，角标就会显示半角而实际上屏全角。
        val fullPunctuation = service.textCommit.punctuationWidthChoice()
        // 全角/半角是标点宽度的唯一入口：方案里的 full_shape / half_shape / ascii_punct
        //（含 options 选项组）不再作为独立菜单项重复列出；引擎选项改由 applyPunctuationWidth 同步。
        val switches = defs.filterNot { isPunctuationWidthSwitch(it) }.map { def ->
            val index = when {
                def.name.isNotEmpty() && def.states.isNotEmpty() ->
                    if (service.rimeEngine.getOption(def.name)) minOf(1, def.states.size - 1) else 0
                def.options.isNotEmpty() -> {
                    val active = def.options.indexOfFirst { service.rimeEngine.getOption(it) }
                    if (active < 0) 0 else active
                }
                else -> 0
            }
            com.kingzcheung.xime.viewmodel.SchemaSwitchUiState(
                name = def.name,
                options = def.options,
                states = def.states,
                abbrev = def.abbrev,
                currentIndex = index
            )
        }
        // All layouts, including schemas without a native full_shape switch, share this control.
        return switches + com.kingzcheung.xime.viewmodel.SchemaSwitchUiState(
            name = "full_shape", states = listOf("半角", "全角"), currentIndex = if (fullPunctuation) 1 else 0)
    }

    /** 在当前引擎命令队列内直接读取并同步菜单栏方案开关状态（不二次入队，避免非主线程调用崩溃或插队）。 */
    internal suspend fun syncSchemaSwitchesInCommand() {
        val schemaId = service.rimeEngine.getCurrentSchema()
        val switches = loadSchemaSwitches(schemaId)
        withContext(Dispatchers.Main) {
            service.uiState.value = service.uiState.value.copy(schemaSwitches = switches)
        }
    }

    /** 在引擎线程队列里刷新菜单栏方案开关状态（与按键串行，避免插队）。 */
    internal fun refreshSchemaSwitches() {
        service.keyRouter.postRimeJob(kind = "switches") {
            syncSchemaSwitchesInCommand()
        }
    }

    /** Share the punctuation preference and serialize the shortcut with typed keys. */
    internal fun togglePunctuationWidth(notifyAscii: Boolean = false) {
        service.keyRouter.postRimeJob {
            if (service.uiState.value.isAsciiMode) {
                if (notifyAscii) withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(service, "英文模式使用半角标点", android.widget.Toast.LENGTH_SHORT).show()
                }
                return@postRimeJob
            }
            val full = !service.textCommit.isFullWidthPunctuation()
            SettingsPreferences.setPunctuationFullWidth(service, full)
            applyPunctuationWidth(asciiMode = false)
            service.updateUI()
            syncSchemaSwitchesInCommand()
        }
    }

    /** 菜单栏方案开关点击：全局代理开关统一写偏好由监听入队同步，其余外部开关在引擎命令队列内串行切换。 */
    internal fun toggleSchemaSwitch(sw: com.kingzcheung.xime.viewmodel.SchemaSwitchUiState) {
        if (sw.name == "full_shape" || sw.name == "ascii_punct") { togglePunctuationWidth(); return }
        val prefs = SettingsPreferences.getPrefsPublic(service)
        val currentScheme = service.uiState.value.inputProfile.scheme
        when (sw.name) {
            "traditionalization" -> {
                prefs.edit().putBoolean(
                    KeyboardInputPreferences.TRADITIONAL_OUTPUT_KEY,
                    !prefs.getBoolean(KeyboardInputPreferences.TRADITIONAL_OUTPUT_KEY, false),
                ).apply()
                return
            }
            "emoji" -> {
                prefs.edit().putBoolean(
                    KeyboardInputPreferences.CANDIDATE_EMOJI_KEY,
                    !prefs.getBoolean(KeyboardInputPreferences.CANDIDATE_EMOJI_KEY, false),
                ).apply()
                return
            }
            "simplification" -> if (currentScheme == InputScheme.CANGJIE) {
                prefs.edit().putBoolean(
                    KeyboardInputPreferences.TRADITIONAL_OUTPUT_KEY,
                    !prefs.getBoolean(KeyboardInputPreferences.TRADITIONAL_OUTPUT_KEY, false),
                ).apply()
                return
            }
            "zhuyin_simplified" -> if (currentScheme == InputScheme.ZHUYIN) {
                prefs.edit().putBoolean(
                    KeyboardInputPreferences.TRADITIONAL_OUTPUT_KEY,
                    !prefs.getBoolean(KeyboardInputPreferences.TRADITIONAL_OUTPUT_KEY, false),
                ).apply()
                return
            }
        }
        service.keyRouter.postRimeJob(kind = "toggle-switch") {
            if (sw.name == "ascii_mode") {
                service.schemaController.switchInputMethod()
            } else if (sw.name.isNotEmpty()) {
                val newValue = !service.rimeEngine.getOption(sw.name)
                if (sw.name in SETTING_SWITCHES) markCandidateOptionsDirty()
                service.rimeEngine.setOption(sw.name, newValue)
                persistSchemaOption(sw.name, newValue)
                service.updateUI()
            } else if (sw.options.isNotEmpty()) {
                val liveIndex = sw.options.indexOfFirst { service.rimeEngine.getOption(it) }.let { if (it < 0) sw.currentIndex else it }
                val nextIndex = (liveIndex + 1) % sw.options.size
                sw.options.forEachIndexed { i, opt ->
                    service.rimeEngine.setOption(opt, i == nextIndex)
                    persistSchemaOption(opt, i == nextIndex)
                }
                service.updateUI()
            }
            syncSchemaSwitchesInCommand()
        }
    }

    /**
     * 把用户持久化的标点宽度选择写回引擎选项，让菜单/键面显示与实际输出同源。
     *
     * 全角/半角只作用于中文与日文：英文（ASCII）模式固定半角，只清掉全角字符输出
     * （ascii_punct 在英文态由 ascii_composer 接管，不动它，退出英文后中文标点不会被改写）。
     * 用户从未选择过宽度时同样不动引擎——此时界面显示值取自方案自身的 ascii_punct，两者本来一致。
     *
     * @param asciiMode 权威的中英状态，由调用方给出；不要读 uiState，切换方案/退出英文时
     *   uiState 尚未同步，会误判成英文而把中文键盘按半角处理。
     */
    internal fun applyPunctuationWidth(asciiMode: Boolean) {
        // 中文的全角只管标点：候选里的英文、数字和空格照候选栏显示的半角上屏（GitHub 不会变成 ＧｉｔＨｕｂ）。
        // 日文的全角英数是常用写法，仍由引擎整段转成全角。
        val language = InputLanguage.forSchema(service.rimeEngine.getCurrentSchema())
        val japanese = language == InputLanguage.JAPANESE
        service.rimeEngine.setOption(FULL_SHAPE_ASCII_OPTION, japanese)
        // 英文单词方案不开 ascii 也是英文：和英文模式一样固定半角，不随中文的全角选择。
        if (asciiMode || language == InputLanguage.ENGLISH) {
            service.rimeEngine.setOption("full_shape", false)
            return
        }
        if (!SettingsPreferences.hasPunctuationFullWidth(service)) return
        val full = SettingsPreferences.punctuationFullWidth(service, true)
        service.rimeEngine.setOption("ascii_punct", !full)
        service.rimeEngine.setOption("full_shape", full)
    }

    /**
     * 设置页里直接改 Rime 候选的开关写进引擎，按键路径、打开输入框和设置监听共用一处，设置是唯一来源：
     * 中英混输、繁体输出（雾凇系方案是 traditionalization；仓颉码表是繁体，反过来用 simplification）、
     * 时间日期候选（选项是反的）、候选里显示表情、打符号名出符号、希腊字母、生僻字。只在值不同时写，返回是否有改动。
     * [persist] 时把方案开关 traditionalization、emoji 同步进 user.yaml：librime 自己重建会话时按
     * switcher/save_options 从那里恢复，旧值不能再盖过设置。按键路径不写文件。
     */
    private data class AppliedCandidateOptionsKey(
        val version: Int,
        val sessionGen: Long,
        val scheme: InputScheme,
        val schemaId: String,
    )

    private val candidateOptionsVersion = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile private var appliedCandidateOptionsKey: AppliedCandidateOptionsKey? = null

    private val defaultCandidateOptionsBackend = object : CandidateOptionsBackend {
        override val isInitialized: Boolean get() = RimeEngine.isInitialized()
        override fun currentSessionGeneration(): Long = service.rimeEngine.currentSessionGeneration()
        override fun getCurrentSchema(): String = service.rimeEngine.getCurrentSchema()
        override var learnAsSimplified: Boolean
            get() = service.rimeEngine.learnAsSimplified
            set(value) { service.rimeEngine.learnAsSimplified = value }
        override fun getOption(name: String): Boolean = service.rimeEngine.getOption(name)
        override fun setOption(name: String, value: Boolean) {
            service.rimeEngine.setOption(name, value)
        }
        override fun getUserConfigBool(key: String): Boolean = service.rimeEngine.getUserConfigBool(key)
        override fun setUserConfigBool(key: String, value: Boolean) {
            service.rimeEngine.setUserConfigBool(key, value)
        }
        override fun syncDirectAuxTable(): Boolean = this@ImeSessionController.syncDirectAuxTable()
    }

    internal fun markCandidateOptionsDirty() {
        candidateOptionsVersion.incrementAndGet()
        appliedCandidateOptionsKey = null
    }

    internal fun applyCandidateOptions(
        scheme: InputScheme = service.uiState.value.inputProfile.scheme,
        persist: Boolean = false,
    ): Boolean = applyCandidateOptions(scheme, persist, defaultCandidateOptionsBackend)

    internal fun applyCandidateOptions(
        scheme: InputScheme,
        persist: Boolean,
        backend: CandidateOptionsBackend,
    ): Boolean {
        if (!backend.isInitialized) return false
        val version = candidateOptionsVersion.get()
        val sessionGen = backend.currentSessionGeneration()
        val currentSchemaId = backend.getCurrentSchema()
        val cached = appliedCandidateOptionsKey
        if (!persist && cached != null &&
            cached.version == version &&
            cached.sessionGen == sessionGen &&
            cached.scheme == scheme &&
            cached.schemaId == currentSchemaId
        ) return false
        val prefs = SettingsPreferences.getPrefsPublic(service)
        val traditional = prefs.getBoolean(KeyboardInputPreferences.TRADITIONAL_OUTPUT_KEY, false)
        // 繁体输出时学词、减学习按简体对词条（#698）。仅对词库是简体、靠 traditionalization 显示繁体的中文方案生效。
        backend.learnAsSimplified = traditional &&
            InputLanguage.forSchema(currentSchemaId) == InputLanguage.CHINESE &&
            scheme in setOf(
                InputScheme.PINYIN, InputScheme.DOUBLE_PINYIN, InputScheme.WUBI, InputScheme.WUBI_PINYIN, InputScheme.STROKE,
            )
        val chineseEnglishMode = KeyboardInputPreferences.normalizeChineseEnglishMode(
            prefs.getString(KeyboardInputPreferences.CHINESE_ENGLISH_CANDIDATES_KEY, KeyboardInputPreferences.CHINESE_ENGLISH_COMMON)
        )
        val options = buildList {
            add("cyime_mixed_input" to prefs.getBoolean(KeyboardInputPreferences.MIXED_INPUT_KEY, true))
            add("cyime_english_candidates_off" to (chineseEnglishMode == KeyboardInputPreferences.CHINESE_ENGLISH_OFF))
            add("cyime_english_candidates_all" to (chineseEnglishMode == KeyboardInputPreferences.CHINESE_ENGLISH_ALL))
            add("traditionalization" to traditional)
            if (scheme == InputScheme.CANGJIE) add("simplification" to !traditional)
            if (scheme == InputScheme.ZHUYIN) {
                add("zh_tw" to true) // 声调表使用台湾字形，简体输出在声调筛选后转换。
                add("zhuyin_simplified" to !traditional) // 注音也跟「繁体输出」：关时转简体。
            }
            add("_cyime_datetime_off" to !prefs.getBoolean(KeyboardInputPreferences.DATETIME_CANDIDATES_KEY, true))
            val showEmoji = prefs.getBoolean(KeyboardInputPreferences.CANDIDATE_EMOJI_KEY, false)
            add("emoji" to showEmoji)
            add("cyime_emoji_all" to (showEmoji && prefs.getBoolean(KeyboardInputPreferences.CANDIDATE_ALL_EMOJI_KEY, false)))
            add("cyime_symbol_names" to prefs.getBoolean(KeyboardInputPreferences.SYMBOL_NAMES_KEY, true))
            add("cyime_greek_letters" to prefs.getBoolean(KeyboardInputPreferences.GREEK_LETTERS_KEY, false))
            val cylmAlternative = prefs.getBoolean(KeyboardInputPreferences.CYLM_LONG_ALTERNATIVE_KEY, false)
            add("cyime_cylm_alternative" to cylmAlternative)
            add("cyime_rare_chars" to prefs.getBoolean(KeyboardInputPreferences.RARE_CHARACTERS_KEY, false))
            // 日文汉字、韩文汉字、粤语字（11-20 从生僻字分出来），同一个 lua 按各自的选项查各自的表。
            add("cyime_japanese_kanji" to KeyboardInputPreferences.splitFromRare(prefs, KeyboardInputPreferences.JAPANESE_KANJI_KEY))
            add("cyime_korean_hanja" to KeyboardInputPreferences.splitFromRare(prefs, KeyboardInputPreferences.KOREAN_HANJA_KEY))
            add("cyime_cantonese_chars" to KeyboardInputPreferences.splitFromRare(prefs, KeyboardInputPreferences.CANTONESE_CHARACTERS_KEY))
            // 九键停一下后的数字纠错跟「拼音纠错」的开关走：按到上下左右的键跟邻键纠错，两个数字按反跟顺序纠错
            // （设置页里它要先开邻键纠错），少按一个跟漏键纠错。选项为真 = 关，没写过时都开。
            val neighbor = prefs.getBoolean("neighbor_correction", true)
            add("_cyime_digit_tap_off" to !neighbor)
            add("_cyime_digit_swap_off" to
                !(neighbor && com.kingzcheung.xime.settings.SpellingPatches.typo(service, com.kingzcheung.xime.settings.SpellingPatches.Typo.TRANSPOSITION)))
            add("_cyime_digit_omission_off" to
                !com.kingzcheung.xime.settings.SpellingPatches.typo(service, com.kingzcheung.xime.settings.SpellingPatches.Typo.OMISSION))
            // 双拼停一下后的纠错跟同样三个开关走：少打一个键跟漏键纠错，同一个键多按一下跟多键纠错，两个键打反跟顺序纠错
            // （后两个在设置页里要先开邻键纠错）。
            add("_cyime_pause_omission_off" to
                !com.kingzcheung.xime.settings.SpellingPatches.typo(service, com.kingzcheung.xime.settings.SpellingPatches.Typo.OMISSION))
            add("_cyime_pause_extra_off" to
                !(neighbor && com.kingzcheung.xime.settings.SpellingPatches.typo(service, com.kingzcheung.xime.settings.SpellingPatches.Typo.EXTRA)))
            add("_cyime_pause_swap_off" to
                !(neighbor && com.kingzcheung.xime.settings.SpellingPatches.typo(service, com.kingzcheung.xime.settings.SpellingPatches.Typo.TRANSPOSITION)))
            // 14 键打字时的邻键纠错（固定键位表，见 pinyin_14jian 的 cyime_merged_key_neighbors）跟「邻键纠错」走。
            add("_cyime_merged_neighbor_off" to !neighbor)
        }
        var changed = false
        for ((name, value) in options) {
            if (backend.getOption(name) != value) {
                backend.setOption(name, value)
                changed = true
            }
            if (persist && name in SETTING_SWITCHES && backend.getUserConfigBool("var/option/$name") != value) {
                backend.setUserConfigBool("var/option/$name", value)
            }
        }
        if (backend.syncDirectAuxTable()) changed = true
        appliedCandidateOptionsKey = AppliedCandidateOptionsKey(version, sessionGen, scheme, currentSchemaId)
        return changed
    }

    private data class DirectAuxKey(
        val schemaId: String,
        val auxSchemaId: String,
        val localStamp: Long,
        val fullPinyin: Boolean,
        val mergedGroups: List<String>,
    )

    @Volatile
    private var lastDirectAuxKey: DirectAuxKey? = null

    /**
     * 按当前方案与开关同步句中直接辅助码表到 Rime（`cyime_aux_auto`）。
     * 内置码表（自然码、小鹤、首右 2.0、首右 Plus）与用户导入的自定义码表走同一条链路。
     */
    internal fun syncDirectAuxTable(
        schemaId: String = service.rimeEngine.getCurrentSchema().ifEmpty { service.uiState.value.currentSchemaId },
    ): Boolean {
        if (!RimeEngine.isInitialized()) return false
        val prefs = SettingsPreferences.getPrefsPublic(service)
        val doubleDirect = prefs.getBoolean(KeyboardInputPreferences.DOUBLE_PINYIN_DIRECT_AUX_KEY, false)
        val fullDirect = prefs.getBoolean(KeyboardInputPreferences.FULL_PINYIN_DIRECT_AUX_KEY, false)
        val aux = if (doubleDirect || fullDirect) com.kingzcheung.xime.settings.SpellingPatches.selectedAuxCode(service) else null
        val nextKey = if (aux != null && schemaId.isNotEmpty()) {
            val profile = com.kingzcheung.xime.settings.InputProfiles.describe(schemaId)
            val isDoublePinyin = profile.scheme == InputScheme.DOUBLE_PINYIN &&
                !com.kingzcheung.xime.settings.DoublePinyinSchemes.isT9(schemaId)
            val isFullPinyin26 = profile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE &&
                profile.scheme == InputScheme.PINYIN &&
                profile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.ALPHABETIC
            val rimeDir = SchemaManager.getRimeDir(service)
            val localDict = java.io.File(rimeDir, "${aux.schemaId}.dict.yaml")
            val stamp = if (localDict.isFile) (localDict.lastModified() * 31L + localDict.length()) else 0L
            when {
                isDoublePinyin && doubleDirect -> {
                    val groups = when {
                        com.kingzcheung.xime.settings.DoublePinyinSchemes.isK14(schemaId) ->
                            com.kingzcheung.xime.rime.AuxCodeTables.K14_GROUPS
                        else -> {
                            val layoutId = com.kingzcheung.xime.settings.DoublePinyinScheme.splitLayoutVariant(schemaId)?.second
                            if (layoutId != null) {
                                runCatching { com.kingzcheung.xime.settings.CustomKeyboardLayouts.load(service) }
                                    .getOrDefault(emptyList())
                                    .firstOrNull { it.id == layoutId }
                                    ?.mergedGroups
                                    .orEmpty()
                            } else emptyList()
                        }
                    }
                    DirectAuxKey(schemaId, aux.schemaId, stamp, fullPinyin = false, mergedGroups = groups)
                }
                isFullPinyin26 && fullDirect -> {
                    val hasMerged = if (com.kingzcheung.xime.settings.CustomKeyboardLayouts.isCustom(schemaId)) {
                        runCatching { com.kingzcheung.xime.settings.CustomKeyboardLayouts.load(service) }
                            .getOrDefault(emptyList())
                            .firstOrNull { it.id == schemaId }
                            ?.mergedGroups
                            ?.isNotEmpty() == true
                    } else false
                    if (hasMerged) null else DirectAuxKey(schemaId, aux.schemaId, stamp, fullPinyin = true, mergedGroups = emptyList())
                }
                else -> null
            }
        } else null

        if (nextKey == lastDirectAuxKey) return false
        val tableBytes = if (nextKey == null) {
            ByteArray(0)
        } else {
            runCatching {
                com.kingzcheung.xime.rime.AuxCodeTables.directTable(
                    context = service,
                    shapeSchema = nextKey.auxSchemaId,
                    groups = nextKey.mergedGroups,
                    fullPinyin = nextKey.fullPinyin,
                )
            }.getOrElse { ByteArray(0) }
        }
        service.rimeEngine.setAuxAuto(tableBytes)
        lastDirectAuxKey = if (nextKey != null && tableBytes.isNotEmpty()) nextKey else null
        return true
    }

    /** 将方案选项状态写入 librime user.yaml（var/option/<name>）。 */
    internal fun persistSchemaOption(name: String, value: Boolean) {
        // 中/英状态只属于当前会话，不写入 user.yaml；否则下次冷启动会被恢复成上次的英文。
        if (name == "ascii_mode") return
        if (RimeEngine.isInitialized()) {
            service.rimeEngine.setUserConfigBool("var/option/$name", value)
        }
    }

    /** 从 librime user.yaml 恢复方案选项（中/西、简/繁等），在切换方案后调用。 */
    internal fun restorePersistedSchemaOptions() {
        if (!RimeEngine.isInitialized()) return
        val schemaId = service.rimeEngine.getCurrentSchema()
        if (schemaId.isEmpty()) return
        val rimeAsciiBefore = service.rimeEngine.isAsciiMode()
        val defs = SchemaManager.getSchemaSwitches(service, schemaId)
        val scheme = com.kingzcheung.xime.settings.InputProfiles.describe(schemaId).scheme
        // 方案写的默认值（reset）只给导入的方案用；APK 自带的方案保持原来的行为（没切过就是关），不改内置默认。
        val useDeclaredDefault = !SchemaManager.isBundledSchema(service, schemaId)
        for (def in defs) {
            // 标点宽度不从 user.yaml 恢复：它的权威来源是用户的「全角／半角」选择，
            // 由 applyPunctuationWidth 统一回写（否则这里会把用户选择覆盖成旧值）。
            if (def.name == "ascii_mode") continue
            if (isPunctuationWidthSwitch(def)) continue
            // 简繁、表情也不从 user.yaml 恢复：权威来源是设置页的开关，由下面的 applyCandidateOptions 写回。
            if (def.name in SETTING_SWITCHES || def.name == "simplification" && scheme == InputScheme.CANGJIE) continue
            if ((def.name == "zh_tw" || def.name == "zhuyin_simplified") && scheme == InputScheme.ZHUYIN) continue
            if (def.name.isNotEmpty()) {
                // 导入的方案用户没切过（user.yaml 里没有这一项）就按方案写的默认值（reset），不能一律当成关：
                // 导入的声笔 sbxm 写 pro_char reset: 1（单字），原来被改成 0（词组）（GitHub #105）。
                val key = "var/option/${def.name}"
                val value = if (service.rimeEngine.getUserConfigString(key) != null) service.rimeEngine.getUserConfigBool(key)
                    else useDeclaredDefault && def.reset == 1
                service.rimeEngine.setOption(def.name, value)
            } else if (def.options.isNotEmpty()) {
                val activeIndex = def.options.indexOfFirst { service.rimeEngine.getUserConfigBool("var/option/$it") }
                if (activeIndex >= 0) {
                    def.options.forEachIndexed { i, opt -> service.rimeEngine.setOption(opt, i == activeIndex) }
                }
            }
        }
        // A disabled language may still be the real Rime fallback for the virtual English mode.
        if (com.kingzcheung.xime.settings.InputLanguage.forSchema(schemaId) !in
            com.kingzcheung.xime.settings.LanguagePreferences.enabled(service)) {
            service.rimeEngine.setOption("ascii_mode", true)
            persistSchemaOption("ascii_mode", true)
        }
        service.editorInputPolicy.engineAsciiOverride()?.let { service.rimeEngine.setOption("ascii_mode", it) }
        applyPunctuationWidth(service.rimeEngine.isAsciiMode())
        // 切方案后 uiState 可能还没跟上，使用引擎刚刚切到的方案。
        applyCandidateOptions(scheme = scheme, persist = true)
        val rimeAsciiAfter = service.rimeEngine.isAsciiMode()
        if (rimeAsciiBefore != rimeAsciiAfter) {
            FileLogger.i(XimeInputMethodService.TAG, "restorePersistedSchemaOptions: ascii $rimeAsciiBefore -> $rimeAsciiAfter (ui=${service.uiState.value.isAsciiMode})")
        }
    }

    /**
     * T9 键盘切换离开时：提交右侧候选词列表首位候选词并清理 T9 和 Rime 状态。
     * 运行在 keyProcessingDispatcher 线程。
     */
    internal suspend fun commitFirstCandidateAndClearT9() {
        // 「下一项」换了高亮：先走空格那条路上屏高亮的候选，剩下的编码再按首选上屏（用户 10-27：处处跟高亮一致）。
        val snapshot = service.candidateState.value
        snapshot.modeChangeCandidateIndex(service.uiState.value.inputProfile)?.let {
            service.keyRouter.selectCandidateAsync(it, snapshot = snapshot)
        }
        service.textCommit.commitCompositionAndLiteral()
    }

    /** Late engine snapshots cannot reopen composition in a field that requires literal input. */
    private fun suppressFieldComposition(): Boolean {
        val state = service.uiState.value
        if (!service.editorInputPolicy.directInput || state.inputTarget.isInternal) return false
        service.uiState.value = state.copy(isAsciiMode = true)
        engineInput = ""
        val candidates = service.candidateState.value
        if (!candidates.isShowingRecentClipboard) service.candidateState.value = CandidateState()
        return true
    }

}

/**
 * 从 Rime 组合态 [preeditText] 开头提取已选定的非编码前缀（如 `我现在 qu chi fan` -> `我现在`）。
 * 遇到拼音编码字符（ASCII 字母、分词符 `'`、双拼 `;`、`ü`）立即截断，确保关闭编码预览时绝不泄漏任何未选拼音字母；
 * 若开头全是拼音或纯 ASCII 字符，返回空串。
 */
internal fun extractConfirmedPreeditPrefix(preeditText: String): String {
    if (preeditText.isEmpty()) return ""
    fun isCodeChar(ch: Char): Boolean =
        ch in 'a'..'z' || ch in 'A'..'Z' || ch == '\'' || ch == ';' || ch == 'ü' || ch == 'Ü'
    var end = 0
    var hasNonAscii = false
    while (end < preeditText.length) {
        val ch = preeditText[end]
        if (isCodeChar(ch)) break
        if (ch.isWhitespace()) {
            var look = end
            while (look < preeditText.length && preeditText[look].isWhitespace()) look++
            if (look < preeditText.length && isCodeChar(preeditText[look])) break
        }
        if (ch.code > 0x7F) hasNonAscii = true
        end++
    }
    if (!hasNonAscii || end <= 0) return ""
    return preeditText.substring(0, end).trimEnd()
}

/**
 * 九键编码里还有没转成字母的数字（整串没有出整句，首选只盖住前面一段）时记一行 W 日志，
 * 只记长度和个数，不记按键和文字；同一串只记一次，最多每 2 秒一行。11-10 录屏「突然什么都输入不了」用。
 */
internal class T9DigitPreeditLog(private val now: () -> Long = { android.os.SystemClock.uptimeMillis() }) {
    private var lastAt = Long.MIN_VALUE / 2
    private var lastInput = -1

    fun note(inputLength: Int, digits: Int, candidates: Int, topSpellingLetters: Int, borrowed: Boolean) {
        val t = now()
        if (inputLength == lastInput || t - lastAt < 2_000L) return
        lastAt = t
        lastInput = inputLength
        com.kingzcheung.xime.util.FileLogger.w("T9Display", "digit preedit: input_len=$inputLength " +
            "digits_left=$digits candidates=$candidates top_spelling_letters=$topSpellingLetters borrowed=$borrowed")
    }
}
