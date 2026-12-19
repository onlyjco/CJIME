package com.kingzcheung.xime.service

import android.content.Context
import android.util.Log
import com.kingzcheung.xime.association.AssociationManager
import com.kingzcheung.xime.association.AssociationService
import com.kingzcheung.xime.association.TypedPhraseTable
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class PredictionManager(
    private val context: Context,
    private val serviceScope: CoroutineScope,
    private val onPredictionResult: (List<String>) -> Unit,
    /** Language of the letters being completed: English, or a [com.kingzcheung.xime.settings.LetterLanguage] on its own keyboard. */
    private val completionLanguage: () -> com.kingzcheung.xime.settings.InputLanguage =
        { com.kingzcheung.xime.settings.InputLanguage.ENGLISH },
    /** 「繁体输出」开着时的简繁转换，关着为 null；见 [ScriptBridge]。 */
    private val traditionalBridge: () -> ScriptBridge? = { null },
) {
    /**
     * 联想表和个人学习都是简体。繁体输出时上文先转简体去查、去学，查出的联想词再转繁体显示，
     * 繁体模式也有联想（以前繁体模式直接不出联想）。
     */
    class ScriptBridge(val toSimplified: (String) -> String, val toTraditional: (String) -> String) {
        /** 一次转完整组联想词（一次 JNI）；换行分隔，行数对不上时逐个转。转完同形的只留一个。 */
        fun traditionalWords(words: List<String>): List<String> {
            if (words.isEmpty()) return words
            val joined = toTraditional(words.joinToString("\n")).split('\n')
            return (if (joined.size == words.size) joined else words.map(toTraditional)).distinct()
        }
    }

    // 繁体时学习要先转简体，放到后台按顺序做，不在上屏的主线程上等转换表加载。
    private val learningLane = Dispatchers.Default.limitedParallelism(1)

    companion object {
        private const val TAG = "PredictionManager"
        private const val MAX_CONTEXT_LENGTH = 25
        const val MAX_ASSOCIATION_COUNT = 20
        // 进程级串行作用域与互斥锁：确保英文学习与落盘不受 Service 销毁取消影响，且跨挂起点保持顺序。
        private val englishLearningScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
        private val englishLearningMutex = Mutex()
    }
    
    private var _lastCommittedText = ""
    val lastCommittedText: String get() = _lastCommittedText

    /**
     * 预测请求代际号：退格/清空等改变上下文的操作调用 [invalidatePendingPredictions]，
     * 使所有在途的异步预测结果失效。否则长按退格删除时，旧的联想结果会迟到并反复
     * 回填 associationCandidates，候选栏在"显示联想词 ↔ 空"之间闪动（一闪一闪）。
     */
    /** 最近一次请求的上文，当它是在整段上屏之后发出的（见 [getPrediction] 的 afterWholeWord）。 */
    @Volatile
    private var wholeWordContext: String? = null

    /** 最近一次请求的上文，当它是选了联想词之后接着联想的（见 [getPrediction] 的 chained）。 */
    @Volatile
    private var chainedContext: String? = null

    @Volatile
    private var lastShownChineseContext: String = ""
    @Volatile
    private var lastShownChineseWords: List<String> = emptyList()
    @Volatile
    private var suppressIgnoreOnce = false

    private val latest = LatestPrediction(serviceScope, predict = { text ->
        try {
            if (!SettingsPreferences.isSmartPredictionEnabled(context)) emptyList()
            else if (!AssociationManager.isInitialized() && !AssociationManager.initialize(context)) emptyList()
            else {
                val afterWholeWord = text == wholeWordContext
                val chained = text == chainedContext
                val bridge = traditionalBridge()
                if (bridge == null) AssociationManager.predict(text, MAX_ASSOCIATION_COUNT, afterWholeWord)
                    .takeIf { !chained || continuesAssociationChain(it) }.orEmpty().map { it.text }
                else withContext(Dispatchers.Default) {
                    bridge.traditionalWords(AssociationManager.predict(bridge.toSimplified(text), MAX_ASSOCIATION_COUNT,
                        afterWholeWord).takeIf { !chained || continuesAssociationChain(it) }.orEmpty().map { it.text })
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (error: Exception) { Log.e(TAG, "Prediction failed", error); emptyList() }
    }, deliver = { words ->
        if (words.isNotEmpty()) {
            lastShownChineseContext = _lastCommittedText
            lastShownChineseWords = words.take(4)
        } else {
            lastShownChineseContext = ""
            lastShownChineseWords = emptyList()
        }
        onPredictionResult(words)
    })

    val hasPendingPrediction: Boolean get() = latest.isPending
    val requestRevision: Long get() = latest.revision
    val pendingRequest: StateFlow<Long> get() = latest.pendingRequest
    val transitionPending: StateFlow<Boolean> get() = latest.transitionPending

    fun invalidatePendingPredictions(): Boolean = latest.invalidate()

    /**
     * 上屏后联想要等一次 Main post 才发请求。这段空档也算“等联想”：期间按退格只取消联想、
     * 不删正文（todo 139，实体键盘按得快时正好落在空档里）。返回值与 [requestRevision] 相同，
     * post 里没有发出请求时用 [releasePrediction] 归还。不会出联想（关了智能联想、单次联想刚用过）
     * 时不登记，退格照常删字。
     */
    fun reservePrediction(): Long =
        if (!suppressNextPrediction && SettingsPreferences.isSmartPredictionEnabled(context)) latest.reserve()
        else latest.revision

    fun releasePrediction(token: Long) = latest.release(token)

    /**
     * 屏幕退格按下：在等的联想立即作废（按住时不让它冒出来），但松手那一下退格仍只算取消联想、
     * 不删正文（todo 139：以前按下就清掉了“在等”，松手时退格当成空闲去删字）。
     */
    fun cancelForDeletePress(): Boolean = latest.invalidateAndHold()

    /**
     * 单次联想抑制标志：联想候选上屏（点击/空格）前置位，使 commitText 触发的下一轮
     * 自动推理被跳过并清空联想候选（候选栏干净），等待用户下一次真实输入。
     * 连续联想模式不置位——commitText 的自动推理即为"一直上屏一直推理"。
     */
    @Volatile
    private var suppressNextPrediction = false

    fun suppressNextPredictionOnce() {
        suppressNextPrediction = true
    }

    // 部分宿主在提交和随后的选区回执中都返回提交前的快照。只给这一次回执留一个核对机会。
    private data class DelayedRead(val before: String, val insertedLength: Int)
    private var delayedRead: DelayedRead? = null
    // 误触单字符直输后按退格恢复联想：发出的 KEYCODE_DEL 是异步的，允许紧随其后的一条删前快照回执不清空刚恢复的联想。
    private var pendingDeletedBefore: String? = null

    internal fun expectAsyncDeletionTo(postBefore: String, preDeleteBefore: String) {
        replaceCommittedText(postBefore)
        pendingDeletedBefore = preDeleteBefore.takeLast(MAX_CONTEXT_LENGTH)
    }

    internal fun committedToEditor(delivered: String, before: String?) {
        val tail = delivered.takeLast(MAX_CONTEXT_LENGTH)
        val known = _lastCommittedText
        // 「哈哈」后再打「哈」，旧快照也以「哈」结尾。旧快照和已知上文相同才按重复字追加。
        if (before != null && before.endsWith(tail) && before != known) {
            // 同一输入框内换了位置，即使两个位置最后几个字相同，也不跨位置学习。
            if (!before.endsWith((known + tail).takeLast(MAX_CONTEXT_LENGTH))) learningHistory.clear()
            replaceCommittedText(before)
        } else {
            // 可能在联想消失后移动过光标。只沿用与回读一致的学习链，草稿仅作显示上下文。
            if (!before.isNullOrEmpty() && before != _lastCommittedText) {
                learningHistory.clear()
                replaceCommittedText(before + tail)
            } else {
                appendCommittedText(delivered)
            }
            val previous = before?.takeIf { it.isNotEmpty() } ?: known
            if (previous.isNotEmpty() && delivered.isNotEmpty()) delayedRead = DelayedRead(previous, delivered.length)
        }
    }

    fun appendCommittedText(text: String) {
        delayedRead = null
        pendingDeletedBefore = null
        learningHistory.contextUpdated()
        _lastCommittedText = (_lastCommittedText + text).takeLast(MAX_CONTEXT_LENGTH)
    }

    fun replaceCommittedText(text: String) {
        delayedRead = null
        pendingDeletedBefore = null
        learningHistory.contextUpdated()
        _lastCommittedText = text.takeLast(MAX_CONTEXT_LENGTH)
    }

    fun matchesCommittedContext(textBeforeCursor: String): Boolean =
        textBeforeCursor.takeLast(MAX_CONTEXT_LENGTH) == _lastCommittedText

    internal fun matchesCommittedContext(textBeforeCursor: String, oldCaret: Int, newCaret: Int): Boolean {
        val pending = delayedRead
        delayedRead = null
        val pendingDel = pendingDeletedBefore
        val actual = textBeforeCursor.takeLast(MAX_CONTEXT_LENGTH)
        if (actual == _lastCommittedText) {
            pendingDeletedBefore = null
            return true
        }
        if (pendingDel != null && actual == pendingDel) {
            pendingDeletedBefore = null
            return true
        }
        pendingDeletedBefore = null
        if (pending == null || oldCaret < 0 || newCaret - oldCaret != pending.insertedLength ||
            pending.before.length != minOf(oldCaret, MAX_CONTEXT_LENGTH)) return false
        if (actual == pending.before) return true
        // 刚切换到已有草稿的输入框，第一次可读的完整上文可能比本地记住的更长。
        if (_lastCommittedText.isNotEmpty() && actual.endsWith(_lastCommittedText) &&
            actual == (pending.before + _lastCommittedText.takeLast(pending.insertedLength)).takeLast(MAX_CONTEXT_LENGTH)) {
            _lastCommittedText = actual
            return true
        }
        return false
    }

    fun clearCommittedText() {
        delayedRead = null
        pendingDeletedBefore = null
        _lastCommittedText = ""
        learningHistory.clear()
    }

    fun deleteLastChar() {
        delayedRead = null
        pendingDeletedBefore = null
        learningHistory.clear()
        if (_lastCommittedText.isNotEmpty()) {
            _lastCommittedText = _lastCommittedText.dropLastCharacter()
        }
    }
    
    fun initialize() {
        FileLogger.i(TAG, "Initializing association system")
        
        serviceScope.launch(Dispatchers.IO) {
            try {
                if (!ExtensionManager.isInitialized()) {
                    FileLogger.d(TAG, "ExtensionManager not initialized, initializing...")
                    ExtensionManager.initialize(context)
                }
                
                if (SettingsPreferences.isSmartPredictionEnabled(context)) {
                    try {
                        val initialized = AssociationManager.initialize(context)
                        if (initialized) {
                            FileLogger.i(TAG, "Smart prediction initialized")
                        } else {
                            FileLogger.w(TAG, "Smart prediction initialization failed")
                        }
                    } catch (e: Exception) {
                        FileLogger.e(TAG, "Failed to initialize smart prediction: ${e.message}")
                    }
                }
            } catch (e: Exception) {
                FileLogger.e(TAG, "Failed to initialize association system: ${e.message}")
            }
        }
    }
    
    /**
     * [afterWholeWord]: 这次上屏的是两个字以上的一段（[endsWithWholeWord]），联想不再补最后一个字开头的词。
     * [chained]: 这次上屏的是选中的联想词（连续联想）：下一批只在把握够大时才出，见 [continuesAssociationChain]。
     */
    fun getPrediction(contextText: String, afterWholeWord: Boolean = false, chained: Boolean = false) {
        latest.invalidate()
        // 单次联想：消费抑制标志——联想上屏引发的本轮推理不执行，回调空结果清空候选栏
        if (suppressNextPrediction) {
            suppressNextPrediction = false
            onPredictionResult(emptyList())
            return
        }

        if (!canPredictAfter(contextText)) {
            onPredictionResult(emptyList())
            return
        }
        
        if (!SettingsPreferences.isSmartPredictionEnabled(context)) {
            onPredictionResult(emptyList())
            return
        }
        
        wholeWordContext = if (afterWholeWord) contextText else null
        chainedContext = if (chained) contextText else null
        latest.submit(contextText)
    }
    
    private val learningHistory = LearningHistory()

    /**
     * 学这次上屏的 [text]。调用方先把它接进联想上下文（[committedToEditor]/[appendCommittedText]/[replaceCommittedText]）
     * 再调这里，宿主原文只用来验证位置，接续只学本输入法在当前输入框连续、获准学习的上屏。
     */
    fun recordInput(text: String) {
        // 无痕只停止学习，联想仍按已有数据给出；也不拿无痕时打的字去接下一次上屏。
        if (com.kingzcheung.xime.settings.IncognitoState.active || !SettingsPreferences.isSmartPredictionEnabled(context)) {
            learningHistory.clear()
            return
        }
        learn(text, learningHistory.accept(_lastCommittedText, text))
    }
    
    fun recordPickedChineseAssociation(sessionId: Long, leftContext: String, pickedWord: String, shownWords: List<String>) {
        if (com.kingzcheung.xime.settings.IncognitoState.active) return
        if (!SettingsPreferences.isSmartPredictionEnabled(context)) return
        suppressIgnoreOnce = true
        lastShownChineseContext = ""
        lastShownChineseWords = emptyList()
        val bridge = traditionalBridge()
        serviceScope.launch(learningLane) {
            val sCtx = bridge?.toSimplified?.invoke(leftContext) ?: leftContext
            val sWord = bridge?.toSimplified?.invoke(pickedWord) ?: pickedWord
            val sShown = if (bridge != null) shownWords.map(bridge.toSimplified) else shownWords
            AssociationManager.recordPickedAssociation(context, sessionId, sCtx, sWord, sShown)
        }
    }

    fun recordSentenceEditAssociationFeedback(
        leftContext: String,
        sentenceBefore: String,
        start: Int,
        end: Int,
        badWord: String,
        goodWord: String,
        sentenceAfter: String,
    ) {
        if (com.kingzcheung.xime.settings.IncognitoState.active) return
        if (!SettingsPreferences.isSmartPredictionEnabled(context)) return
        val bridge = traditionalBridge()
        serviceScope.launch(learningLane) {
            val sLeft = bridge?.toSimplified?.invoke(leftContext) ?: leftContext
            val sBefore = bridge?.toSimplified?.invoke(sentenceBefore) ?: sentenceBefore
            val sBad = bridge?.toSimplified?.invoke(badWord) ?: badWord
            val sGood = bridge?.toSimplified?.invoke(goodWord) ?: goodWord
            val sAfter = bridge?.toSimplified?.invoke(sentenceAfter) ?: sentenceAfter
            AssociationManager.recordSentenceEditFeedback(context, sLeft, sBefore, start, end, sBad, sGood, sAfter)
        }
    }

    fun recordInputPair(lastChar: String, candidate: String, previousContext: String = "") {
        if (com.kingzcheung.xime.settings.IncognitoState.active) return
        // submitText 可能已在回调前把 candidate 拼进 _lastCommittedText，此处务必还原为“本次上屏前的上文”。
        // 普通接续正分已由 LearningHistory + TypedPhraseTable 统一记录，此处仅保留显式「忽略已展示联想」负反馈，
        // 避免同一对词在 Booster 与 TypedPhraseTable 重复加分，并防止未核对的宿主草稿污染学习表。
        val prevFullCtx = when {
            previousContext.isNotEmpty() -> previousContext
            candidate.isNotEmpty() && _lastCommittedText.endsWith(candidate) ->
                _lastCommittedText.dropLast(candidate.length)
            else -> _lastCommittedText
        }
        val shownCtx = lastShownChineseContext
        val shownWords = lastShownChineseWords
        val skippedCheck = !suppressIgnoreOnce && shownWords.isNotEmpty() && shownCtx.isNotEmpty()
        suppressIgnoreOnce = false
        lastShownChineseContext = ""
        lastShownChineseWords = emptyList()
        if (skippedCheck && shownCtx == prevFullCtx && candidate.isNotEmpty()) {
            val bridge = traditionalBridge()
            serviceScope.launch(learningLane) {
                val sShownCtx = bridge?.toSimplified?.invoke(shownCtx) ?: shownCtx
                val sCand = bridge?.toSimplified?.invoke(candidate) ?: candidate
                val sShown = if (bridge != null) shownWords.map(bridge.toSimplified) else shownWords
                AssociationManager.recordIgnoredAssociation(context, sShownCtx, sShown, sCand)
            }
        }
    }

    /** 英文直输手打结束或点选英文补全候选：进观察池或直接转正进常驻英文词库与滑行词表。 */
    fun recordDirectEnglishWord(word: String, picked: Boolean) {
        if (com.kingzcheung.xime.settings.IncognitoState.active) return
        val app = context.applicationContext
        val rimeDir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(app)
        englishLearningScope.launch {
            englishLearningMutex.withLock {
                AssociationService.initialize(app)
                val builtinKnown = AssociationService.isBuiltinEnglishWord(word)
                if (picked) {
                    com.kingzcheung.xime.settings.EnglishWordMemory.recordPickedWord(rimeDir, word, builtinKnown)
                } else {
                    com.kingzcheung.xime.settings.EnglishWordMemory.recordTypedWord(rimeDir, word, builtinKnown)
                }
            }
        }
    }

    fun flushEnglishLearning() {
        val rimeDir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(context.applicationContext)
        englishLearningScope.launch {
            englishLearningMutex.withLock {
                com.kingzcheung.xime.settings.EnglishWordMemory.flush(rimeDir)
            }
        }
    }

    /** 学习记录一律存简体，切回简体后繁体时打的也能联想出来。 */
    private fun learn(text: String, neighbours: LearningNeighbours) {
        val (preceding, previous, wordContext) = neighbours
        val bridge = traditionalBridge()
        if (bridge == null && AssociationManager.isInitialized()) {
            AssociationManager.recordInput(text, preceding, previous, wordContext)
            return
        }
        val generation = AssociationManager.learningGeneration
        serviceScope.launch(learningLane) {
            if (!AssociationManager.isInitialized() && !AssociationManager.initialize(context)) return@launch
            if (generation != AssociationManager.learningGeneration ||
                com.kingzcheung.xime.settings.IncognitoState.active || !SettingsPreferences.isSmartPredictionEnabled(context)
            ) return@launch
            if (bridge == null) {
                AssociationManager.recordInput(text, preceding, previous, wordContext)
            } else {
                AssociationManager.recordInput(
                    bridge.toSimplified(text),
                    bridge.toSimplified(preceding),
                    bridge.toSimplified(previous),
                    bridge.toSimplified(wordContext),
                )
            }
        }
    }
    
    suspend fun getEnglishAssociations(text: String, limit: Int = MAX_ASSOCIATION_COUNT): List<String> =
        getEnglishSuggestions(text = text, limit = limit).words

    suspend fun getEnglishSuggestions(
        text: String,
        limit: Int = MAX_ASSOCIATION_COUNT,
        neighborMapEncoded: String? = null,
        previousWord: String? = null,
        standaloneIAllowed: Boolean = true,
        sentenceStartAutoCapped: Boolean = false,
    ): com.kingzcheung.xime.association.EnglishSuggestionResult {
        return try {
            val letters = com.kingzcheung.xime.settings.LetterLanguage.of(completionLanguage())
            val smartPredictionOn = SettingsPreferences.isSmartPredictionEnabled(context)
            val result = if (letters != null) {
                if (!smartPredictionOn) {
                    com.kingzcheung.xime.association.EnglishSuggestionResult(emptyList())
                } else {
                    val words = when {
                        letters == com.kingzcheung.xime.settings.LetterLanguage.MALAY && '\'' !in text ->
                            com.kingzcheung.xime.association.MalayCompletion.complete(
                                text,
                                limit,
                                { com.kingzcheung.xime.association.WordCompletion.complete(context, letters, it, limit) },
                                { prefix, count -> AssociationService.getAssociations(context, prefix, true, count) },
                            )
                        else -> com.kingzcheung.xime.association.ApostropheCompletion.complete(text, letters.language) {
                            com.kingzcheung.xime.association.WordCompletion.complete(context, letters, it, limit)
                        }
                    }
                    com.kingzcheung.xime.association.EnglishSuggestionResult(words)
                }
            } else {
                val spellEnabled = EnglishAutoCorrect.isSpellCorrectionEnabled(context)
                if (!smartPredictionOn && !spellEnabled) {
                    com.kingzcheung.xime.association.EnglishSuggestionResult(emptyList())
                } else {
                    AssociationService.getEnglishSuggestions(
                        context = context,
                        prefix = text,
                        topK = limit,
                        prefixCompletionEnabled = smartPredictionOn,
                        spellCorrectionEnabled = spellEnabled,
                        neighborMapEncoded = neighborMapEncoded,
                        previousWord = previousWord,
                        standaloneIAllowed = standaloneIAllowed,
                        sentenceStartAutoCapped = sentenceStartAutoCapped,
                    )
                }
            }
            // 英文出短语（默认关）：编码正好是这串字母的「我的短语」排在补全词前面，见 EnglishPhrases。
            if (!EnglishPhrases.isEnabled(context)) result
            else {
                val phrases = withContext(Dispatchers.IO) {
                    EnglishPhrases.matching(text, EnglishPhrases.phrases(context))
                }
                val merged = EnglishPhrases.merge(phrases, result.words, limit)
                // 如果正好命中了用户自定义英文短语编码，不做自动纠正以免误改短语触发词
                result.copy(
                    words = merged,
                    autoCorrection = if (phrases.isNotEmpty()) null else result.autoCorrection,
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "English association failed", e)
            com.kingzcheung.xime.association.EnglishSuggestionResult(emptyList())
        }
    }

    /**
     * 英文直输且词表已在内存就绪时的同步内联查询（在后台 keyProcessingDispatcher 上执行，约 0.5~1.5ms）：
     * 省去多跳协程调度，让输入字母与带红字的纠错候选在同一帧原子落地。
     */
    internal fun getEnglishSuggestionsFast(
        text: String,
        limit: Int = MAX_ASSOCIATION_COUNT,
        neighborMapEncoded: String? = null,
        previousWord: String? = null,
        standaloneIAllowed: Boolean = true,
        sentenceStartAutoCapped: Boolean = false,
    ): com.kingzcheung.xime.association.EnglishSuggestionResult? {
        if (!AssociationService.isReady()) return null
        if (com.kingzcheung.xime.settings.LetterLanguage.of(completionLanguage()) != null) return null
        val smartPredictionOn = SettingsPreferences.isSmartPredictionEnabled(context)
        val spellEnabled = EnglishAutoCorrect.isSpellCorrectionEnabled(context)
        val base = if (!smartPredictionOn && !spellEnabled) {
            com.kingzcheung.xime.association.EnglishSuggestionResult(emptyList())
        } else {
            runCatching {
                AssociationService.getEnglishSuggestionsFast(
                    context = context,
                    prefix = text,
                    topK = limit,
                    prefixCompletionEnabled = smartPredictionOn,
                    spellCorrectionEnabled = spellEnabled,
                    neighborMapEncoded = neighborMapEncoded,
                    previousWord = previousWord,
                    standaloneIAllowed = standaloneIAllowed,
                    sentenceStartAutoCapped = sentenceStartAutoCapped,
                )
            }.getOrNull() ?: return null
        }
        if (!EnglishPhrases.isEnabled(context)) return base
        val phrases = runCatching {
            EnglishPhrases.matching(text, EnglishPhrases.phrases(context))
        }.getOrDefault(emptyList())
        if (phrases.isEmpty()) return base
        return base.copy(
            words = EnglishPhrases.merge(phrases, base.words, limit),
            autoCorrection = null,
        )
    }
    
    suspend fun getChineseAssociations(text: String, limit: Int = MAX_ASSOCIATION_COUNT): List<String> {
        return try {
            if (!AssociationManager.isInitialized()) {
                AssociationManager.initialize(context)
            }
            
            val candidates = AssociationManager.predict(text, limit)
            candidates.map { it.text }
        } catch (e: Exception) {
            Log.e(TAG, "Chinese association failed", e)
            emptyList()
        }
    }
}

internal data class LearningNeighbours(val preceding: String, val previous: String, val wordContext: String)

/**
 * 只保存已允许学习的末两字和最近两个短词。显示用的宿主上文可能来自粘贴、别的输入法或无痕模式，
 * 只能比对位置，绝不能从中截取学习数据。普通上屏先更新一次显示上下文，随即调用 [accept]。
 * 粘贴和移动光标只更新显示，下一次更新时须切断此前的接续，即使两段恰好同字结尾。
 */
internal class LearningHistory {
    private var tail = ""
    private var previousWord = ""
    private var wordPair = ""
    private var pending = false

    fun clear() {
        tail = ""
        previousWord = ""
        wordPair = ""
        pending = false
    }

    fun contextUpdated() {
        if (pending) clear()
        pending = true
    }

    fun accept(context: String, text: String): LearningNeighbours {
        val start = context.length - text.length
        val matches = pending && text.isNotEmpty() && context.endsWith(text) &&
            context.regionMatches(start - tail.length, tail, 0, tail.length)
        val preceding = if (matches) tail else ""
        val previous = if (matches && context.regionMatches(start - previousWord.length, previousWord, 0,
                previousWord.length)) previousWord else ""
        val wordContext = if (previous.isNotEmpty() &&
            context.regionMatches(start - wordPair.length, wordPair, 0, wordPair.length)) wordPair else ""
        pending = false
        tail = if (text.length >= 2) text.takeLast(2) else (preceding + text).takeLast(2)
        previousWord = if (text.length <= 2 * TypedPhraseTable.MAX_LENGTH) text else ""
        wordPair = TypedPhraseTable.wordContext(previous, previousWord)
        return LearningNeighbours(preceding, previous, wordContext)
    }
}

/**
 * 退格删掉的是一个用户看到的字：代理对（😀、𠮷）、带组合符号的字母、ZWJ 拼成的 emoji 都整个删，
 * 联想上下文不能留下半个代理项（审计 F10：以前 dropLast(1) 把 `a😀` 删成 `a\uD83D`）。
 */
internal fun String.dropLastCharacter(): String {
    if (isEmpty()) return this
    val boundaries = java.text.BreakIterator.getCharacterInstance()
    boundaries.setText(this)
    val start = boundaries.preceding(length)
    return if (start == java.text.BreakIterator.DONE) "" else substring(0, start)
}
