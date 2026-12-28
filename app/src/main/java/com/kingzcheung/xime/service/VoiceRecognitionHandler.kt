package com.kingzcheung.xime.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.widget.Toast
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.speech.AsrBackendFactory
import com.kingzcheung.xime.speech.RecognitionState
import com.kingzcheung.xime.speech.SpeechRecognitionManager
import com.kingzcheung.xime.speech.SpeechSegment
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.util.FileLogger

/** 语音写入一次识别文本后的真实回执，区分本地已接受、远端已派发、跳过（如选区保护）与宿主拒写。 */
internal enum class VoiceWriteOutcome { NONE, LOCAL_ACCEPTED, REMOTE_DISPATCHED, SKIPPED, REJECTED }

/** 与具体输入会话绑定的本地已接受写入回执（一次性消费，供松手自动发送校验）。 */
internal data class VoiceLocalReceipt(val inputSessionId: Long, val textLength: Int)

/** 实时检测宿主输入框是否存在非折叠选区（同时核对 getSelectedText 与 ExtractedText，绕过本地前文缓存）。 */
internal fun hasActiveHostSelection(ic: InputConnection): Boolean {
    val live = (ic as? TrackedInputConnection)?.base ?: ic
    if (!runCatching { live.getSelectedText(0) }.getOrNull().isNullOrEmpty()) return true
    val extracted = runCatching { live.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull() ?: return false
    return extracted.selectionStart >= 0 && extracted.selectionEnd >= 0 && extracted.selectionStart != extracted.selectionEnd
}

class VoiceRecognitionHandler(
    private val context: Context,
    private val onStateChanged: (InputUIState) -> Unit,
    private val getState: () -> InputUIState,
    private val getInputConnection: () -> InputConnection?,
    private val onVoiceComplete: () -> Unit = {},
    /** 录音停止即恢复工具栏；最终文本仍允许后台收尾。 */
    private val onRecordingStopped: () -> Unit = {},
    private val onAmplitudeChanged: (Float) -> Unit = {},
    private val onSpectrumChanged: (FloatArray) -> Unit = {},
    /** 语音向输入框写入 composing 文本时回调（标记 composing 区域存在，供 endComposingInputBox 判断）。 */
    private val onComposingWritten: () -> Unit = {},
    /** manager 工厂，供测试注入 mock。 */
    private val managerFactory: (Context) -> SpeechRecognitionManager = { SpeechRecognitionManager(it) },
    /** 超时调度器，供测试注入并手动推进。 */
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
    /**
     * 隔空输入：开着并且有可发的电脑时返回发送函数（开始说话时取一次）。说完的话交给它发到电脑，
     * 手机输入框里只用 composing 预览，句子说完即清掉，不上屏。
     */
    private val remoteTyping: () -> ((String) -> Unit)? = { null },
    /**
     * 「繁体输出」开着（或当前是注音）时返回简转繁函数（和打字同一张 OpenCC 表），否则 null：
     * 中文语音的预览、上屏、隔空输入都按它出正体。每次出字时取，设置中途改了下一句起生效。
     */
    private val traditionalConverter: () -> ((String) -> String)? = { null },
    /**
     * 每次开始说话、取输入框之前调用：宿主借此定下这次写进哪个框（键盘自己的翻译栏、剪贴板搜索等，见 [VoiceTarget]），
     * 说完前不换。
     */
    private val onSessionStart: () -> Unit = {},
    /**
     * 语音文本即将首次写入宿主输入框前调用：若存在待回退的智能半角标点且新语音以汉字开头，
     * 宿主原地将半角标点回改为全角并返回 `(half, full)`，以便同步修正撤销基准文本。
     */
    private val onBeforeHostVoiceWrite: (InputConnection, String) -> Pair<String, String>? = { _, _ -> null },
    /** 最终识别结果被宿主拒写或因不可读跳过时回调，供宿主展示可重试兜底条而不静默丢稿。 */
    private val onUncommittedFinalText: (String) -> Unit = {},
    /** 通话/焦点丢失/系统静音等外部打断停麦时回调，供宿主收尾语音会话（E-08/E-10）。 */
    private val onInterrupted: (() -> Unit)? = null,
) {
    companion object {
        private const val TAG = "VoiceRecognition"

        /**
         * 松手后等待流式 ASR 引擎最终结果的超时。流式在线插件 stop() 只发送结束信号
         * （finish-task/最后一包标记），弱网或开启二遍精修时服务端异步回调最终结果可能需要
         * 2~5s；放宽至 6s 避免截断定稿，超时仍未收到再回退提交已收到的部分结果。
         */
        private const val FINISH_TIMEOUT_MS = 6000L
    }

    private lateinit var speechRecognitionManager: SpeechRecognitionManager

    var textBeforeVoiceInput = ""
    var textLengthBeforeVoiceInput = 0

    fun initialize() {
        FileLogger.i(TAG, "Initializing speech recognition system")
        if (SettingsPreferences.isSttCorrections(context) &&
            VoiceCorrections.of(SettingsPreferences.getSttCorrectionsText(context)).hasPhoneticTerms) {
            com.kingzcheung.xime.handwriting.HanziPinyin.load(context)
        }

        speechRecognitionManager = managerFactory(context)
        speechRecognitionManager.segmentedTextCallback = { parts, partial ->
            val raw = parts.joinToString(" ") { it.text }
            if (partial) handlePartialResult(raw, parts) else handleSpeechResult(raw, parts)
        }
        speechRecognitionManager.noticeCallback = { showVoiceNotice(it) }
        speechRecognitionManager.modelLoadingCallback = { loading ->
            if ((!loading || acceptsInputSession()) && getState().voiceModelLoading != loading) {
                onStateChanged(getState().copy(voiceModelLoading = loading))
            }
        }
        speechRecognitionManager.finishDeadlineExtendedCallback = { budgetMs -> extendFinishTimeout(budgetMs) }
        speechRecognitionManager.interruptCallback = { reason ->
            if (getState().isVoiceMode) {
                showVoiceNotice(reason)
                if (onInterrupted != null) onInterrupted.invoke()
                else finishRecognition()
            }
        }

        speechRecognitionManager.setCallbacks(
            onResult = { text ->
                handleSpeechResult(text)
            },
            onPartialResult = { text ->
                handlePartialResult(text)
            },
            onStateChange = { state ->
                handleSpeechStateChange(state)
            },
            onError = { error, userVisible ->
                handleSpeechError(error, userVisible)
            },
            onAmplitude = { amplitude ->
                handleAmplitudeUpdate(amplitude)
            },
            onSpectrum = { spectrum ->
                handleSpectrumUpdate(spectrum)
            }
        )

        val providerName = resolveProviderName()

        onStateChanged(getState().copy(voicePluginName = providerName))
        FileLogger.i(TAG, "STT provider: $providerName")
        // 本地模型不随键盘预热：首次点麦克风时才按需加载（数百 MB），“保持引擎常驻”只保留用过的模型。
    }

    private val delayedPreStartRunnable = Runnable {
        val language = getState().voiceKeyboardLanguages.recognitionLanguage
        if (::speechRecognitionManager.isInitialized && language != InputLanguage.UNSPECIFIED &&
            (language == InputLanguage.CHINESE || SettingsPreferences.isSttUseLocal(context) ||
                com.kingzcheung.xime.speech.OnlineSpeechPlugin.supports(context, language))) {
            speechRecognitionManager.startPreStart()
        }
    }

    fun startDelayedPreStart(delayMs: Long = 150) {
        mainHandler.removeCallbacks(delayedPreStartRunnable)
        mainHandler.postDelayed(delayedPreStartRunnable, delayMs)
    }

    fun cancelPreStart() {
        mainHandler.removeCallbacks(delayedPreStartRunnable)
        if (::speechRecognitionManager.isInitialized) {
            speechRecognitionManager.cancelPreStart()
        }
    }

    fun startRecognition() {
        if (!::speechRecognitionManager.isInitialized) {
            Log.e(TAG, "speechRecognitionManager not initialized")
            onStateChanged(getState().copy(
                isVoiceMode = false,
                voiceSticky = false,
                voiceRecognitionState = RecognitionState.ERROR
            ))
            return
        }

        val languages = getState().voiceKeyboardLanguages
        val language = languages.recognitionLanguage
        if (inputLanguage != null && inputLanguage != language) endInputSession()
        // 上一次会话若还在收尾等待中（快速再次开始），直接废弃收尾状态。那份最终结果会随新会话作废，先把已显示的字上屏，
        // 免得它留在组字区里被这一次的临时结果盖掉（2026-11-16 用户：重按会盖掉前一次）。
        if (finishing && !sessionAbandoned) commitPendingOnRelease()
        finishing = false
        mainHandler.removeCallbacks(finishTimeoutRunnable)
        suppressDuplicateFinal = false
        sessionAbandoned = false
        // 新会话开始时立刻清掉上一轮残留提示（如“未识别到语音，请重试”），必须在 remoteTyping() 前执行以免误清本次隔空输入提示。
        dismissVoiceNotice()
        // 先定下这次写进哪个框，下面的隔空输入、光标前文字都按它取。
        onSessionStart()
        inputSession = getState().inputSessionId
        inputLanguages = languages
        requestedRecordingLanguage = language
        toolbarSession = getState().voiceSticky
        remoteSink = remoteTyping()
        remoteSent = ""
        toolbarText.reset()
        toolbarSentencePrefix = null
        lastToolbarFinal = ""
        lastPartialText = ""
        confirmedComposingText = ""
        composingCaretEnd = null
        composingDetachedByCaret = false
        ownedCommittedPrefix = ""
        ownedDictationStartCursor = null
        recentDictation = ""
        dictationCaret = null
        committedTextInCurrentSession = false
        localReceipt = null
        lastWriteOutcome = VoiceWriteOutcome.NONE
        revertedSmartPunctuation = null
        revertedSmartPunctuationCursor = null
        revertedSmartPunctuationContext = null
        lastUncommittedFinalText = null

        val privateSession = com.kingzcheung.xime.settings.IncognitoState.active ||
            com.kingzcheung.xime.settings.IncognitoState.passwordField ||
            com.kingzcheung.xime.settings.IncognitoState.sensitiveEditor
        // 私密/无痕字段在读取前即拦截，绝不拉取光标前 1,000 字符进本地缓存或在线上下文。
        val rawBefore = if (privateSession) null else getInputConnection()?.getTextBeforeCursor(1000, 0)?.toString()
        baselineCaptured = rawBefore != null
        textBeforeVoiceInput = rawBefore.orEmpty()
        textLengthBeforeVoiceInput = textBeforeVoiceInput.length
        voiceStartCursor = cursorOf(getInputConnection())
        ownedDictationStartCursor = voiceStartCursor

        val providerName = resolveProviderName()
        onStateChanged(getState().copy(voicePluginName = providerName))

        // 转换表第一次用要从文件加载：开始说话时在后台先载好，第一个临时结果不在主线程等。
        if (!traditionalWarmed && language == InputLanguage.CHINESE) traditionalConverter()?.let { convert ->
            traditionalWarmed = true
            Thread({ convert("语音") }, "voice-traditional-warm").start()
        }

        smoothedAmplitude = 0f
        recognitionStartedAt = System.currentTimeMillis()
        speechRecognitionManager.onlineSpeechInputContext = com.kingzcheung.xime.speech.OnlineSpeechApi.SpeechInputContext(
            textBeforeCursor = if (privateSession) "" else textBeforeVoiceInput,
            privateSession = privateSession,
        )
        speechRecognitionManager.startRecognition(language)
    }

    private var traditionalWarmed = false
    /** 繁体输出时把语音纠错词表也转成正体：表里原来用简体写的条目照样配得上转换后的文字。 */
    private var traditionalRules: Pair<String, String> = "" to ""

    fun stopRecognition() {
        if (::speechRecognitionManager.isInitialized) {
            // 会话已丢弃（换了输入框等）：结果不会再上屏，模型加载中存着的录音也不必再认
            if (sessionAbandoned) speechRecognitionManager.cancelRecognition()
            else speechRecognitionManager.stopRecognition()
        }
        // handleFinalResult is now called from within handleSpeechResult
        // when the final stopRecognition result arrives
    }

    /** Independent of UI flags: pre-start/model loading can own resources before voice UI appears. */
    fun endInputSession() {
        abandonSession()
        cancelPreStart()
        if (::speechRecognitionManager.isInitialized) speechRecognitionManager.cancelRecognition()
    }

    fun release() {
        mainHandler.removeCallbacks(clearVoiceNotice)
        abandonSession()
        cancelPreStart()
        if (::speechRecognitionManager.isInitialized) {
            speechRecognitionManager.release()
        }
    }

    fun isInitialized(): Boolean = ::speechRecognitionManager.isInitialized

    private fun resolveProviderName(): String {
        // 选「本地离线」时严格只显示本地引擎状态，不回落显示在线接口名
        if (SettingsPreferences.isSttUseLocal(context)) {
            return AsrBackendFactory.getLocalName() ?: "本地离线（未就绪）"
        }
        if (com.kingzcheung.xime.speech.OnlineSpeechApi.isSelected(context) &&
            com.kingzcheung.xime.speech.OnlineSpeechApi.isConfigured(context)) return "在线语音"
        val enabledPlugins = ExtensionManager.getEnabledAsrPlugins(context)
        if (enabledPlugins.isNotEmpty()) {
            val selectedId = SettingsPreferences.getSttOnlinePluginId(context)
            val selected = enabledPlugins.firstOrNull { it.first == selectedId }
                ?: enabledPlugins.firstOrNull()
            if (selected != null) {
                return ExtensionManager.getAllInstalledPlugins()
                    .firstOrNull { it.id == selected.first }?.name ?: selected.first
            }
        }
        return "未配置"
    }

    private var inputSession: Long? = null
    private var inputLanguages: VoiceKeyboardLanguages? = null
    private var requestedRecordingLanguage: InputLanguage? = null
    private val inputLanguage: InputLanguage? get() = inputLanguages?.recognitionLanguage
    // Keep Chinese dictated-punctuation editing across its English keyboard side.
    // This text convention must never select or constrain the acoustic recognizer.
    private val normalizationLanguage: InputLanguage? get() = inputLanguages?.let {
        if (it.nativeLanguage == InputLanguage.CHINESE) InputLanguage.CHINESE else it.recognitionLanguage
    }

    /** English/native keyboard switches are editing actions within the same voice session. */
    fun onInputLanguageChanged() {
        if (inputLanguages == null || sessionAbandoned) cancelPreStart()
        else if (acceptsInputSession() && !finishing) {
            val next = getState().voiceKeyboardLanguages
            if (requestedRecordingLanguage != next.language && ::speechRecognitionManager.isInitialized) {
                speechRecognitionManager.switchRecognitionLanguage(next.recognitionLanguage)
                requestedRecordingLanguage = next.recognitionLanguage
            }
        }
    }

    private fun acceptsInputSession(): Boolean {
        val state = getState()
        if ((inputSession == null || inputSession == state.inputSessionId) &&
            (inputLanguages?.accepts(state.voiceKeyboardLanguages) != false)) return true
        // restartInput 也可能不经 onFinishInput；不允许旧录音继续作用于新会话。
        if (!sessionAbandoned) {
            abandonSession()
            cancelPreStart()
            if (::speechRecognitionManager.isInitialized) speechRecognitionManager.cancelRecognition()
            onVoiceComplete()
        }
        return false
    }

    private var toolbarSession = false
    /** 本次会话发到电脑（隔空输入）；null 时照常写本机输入框。 */
    private var remoteSink: ((String) -> Unit)? = null
    /** 本次会话已发到电脑的上一句，用来在两句英文之间补一个空格。 */
    private var remoteSent = ""
    /** 手机输入框里正显示着隔空输入的预览。 */
    private var remotePreview = false
    private val toolbarText = StreamingVoiceText()
    private var lastToolbarFinal = ""
    private var toolbarSentencePrefix: String? = null
    /** 最新识别到的临时文本（供 UI 显示与超时兜底），不等同于已写入宿主输入框。 */
    private var lastPartialText = ""
    /** 宿主实际返回 true 接受的组合区临时文本，仅以它作为前缀差分或撤销依据。 */
    private var confirmedComposingText = ""
    /** 本次连续语音听写中已确认定稿、且未被手动编辑打断的连续文本前缀（供安全撤销核对）。 */
    private var ownedCommittedPrefix = ""
    private var ownedDictationStartCursor: Int? = null
    private var lastAmplitudeUpdate = 0L
    private var recognitionStartedAt = 0L
    private var smoothedAmplitude = 0f
    private var smoothedSpectrum = FloatArray(16)
    // 抬起时已提交当前识别文本后，置真以忽略随后可能迟到的重复最终结果
    private var suppressDuplicateFinal = false
    // 松手收尾中：已停止送音，等待引擎吐出最终结果（超时由 finishTimeoutRunnable 兜底）
    @Volatile
    private var finishing = false
    // 输入法窗口隐藏等场景：丢弃本会话，迟到结果不得写入任何输入框
    private var sessionAbandoned = false
    /** 本次语音会话是否已向本地输入框实际写入有效文本（隔空/拒写/选区跳过均不置真）。 */
    @Volatile
    var committedTextInCurrentSession: Boolean = false
        private set
    @Volatile
    private var localReceipt: VoiceLocalReceipt? = null
    internal var lastWriteOutcome: VoiceWriteOutcome = VoiceWriteOutcome.NONE
        private set

    /** 一次性消费本地已接受写入回执（用于自动发送门禁）。 */
    internal fun consumeLocalWriteReceipt(): VoiceLocalReceipt? = localReceipt.also { localReceipt = null }

    private fun recordLocalWrite(writtenLen: Int) {
        if (writtenLen <= 0) return
        val sid = inputSession ?: getState().inputSessionId
        committedTextInCurrentSession = true
        lastWriteOutcome = VoiceWriteOutcome.LOCAL_ACCEPTED
        localReceipt = VoiceLocalReceipt(inputSessionId = sid, textLength = writtenLen)
    }

    private fun currentOwnedDictationText(): String =
        if (toolbarSession) ownedCommittedPrefix + toolbarText.totalConfirmedText else ownedCommittedPrefix

    private var errorToast: Toast? = null

    private val finishTimeoutRunnable = Runnable { onFinishTimeout() }

    /** 输入法隐藏/切换输入框时调用：丢弃当前会话的未识别文本，忽略迟到的最终结果 */
    fun abandonPendingOnManualInput() { if (finishing) abandonSession() }

    fun abandonSession() {
        // 隔空输入的预览不能留在手机输入框里变成正文。
        clearRemotePreview()
        sessionAbandoned = true
        toolbarText.reset()
        toolbarSentencePrefix = null
        finishing = false
        mainHandler.removeCallbacks(finishTimeoutRunnable)
        lastPartialText = ""
        confirmedComposingText = ""
        composingCaretEnd = null
        composingDetachedByCaret = false
        ownedCommittedPrefix = ""
        ownedDictationStartCursor = null
        committedTextInCurrentSession = false
        localReceipt = null
    }

    /** 普通 composing 模式下最近一次确认写入后的光标位置与脱离标记（用户移走光标后不再往新位置塞本句残尾）。 */
    private var composingCaretEnd: Int? = null
    private var composingDetachedByCaret: Boolean = false

    /** 说话开始时的光标位置（读不到为 null），上滑取消时用来算这次写进了多少字。 */
    private var voiceStartCursor: Int? = null
    /** 是否真实采集了说话前的正文快照；无痕会话或宿主拒读时为 false，绝不按空前缀匹配回删宿主正文。 */
    private var baselineCaptured: Boolean = false
    /** 本次语音首写触发的智能标点回改 `(half, full)`；取消、撤销或本地空定稿时用于还原原半角标点。 */
    private var revertedSmartPunctuation: Pair<String, String>? = null
    private var revertedSmartPunctuationCursor: Int? = null
    /** 智能标点回改后光标前最多 16 字的上下文快照；在宿主不支持 getExtractedText 时作为 fail-closed 位置校验依据。 */
    private var revertedSmartPunctuationContext: String? = null
    /** 宿主拒绝补写或部分提交失败时保留待重试的最终识别文本，不静默丢失。 */
    internal var lastUncommittedFinalText: String? = null
        private set

    internal fun clearLastUncommittedFinal() {
        lastUncommittedFinalText = null
    }

    internal fun retryLastUncommittedFinal(): Boolean {
        val pending = lastUncommittedFinalText ?: return false
        if (!acceptsInputSession()) {
            lastUncommittedFinalText = null
            return false
        }
        val ic = getInputConnection() ?: return false
        val ok = runCatching {
            ic.finishComposingText()
            ic.commitText(pending, 1)
        }.getOrDefault(false)
        if (ok) lastUncommittedFinalText = null
        return ok
    }

    private fun liveConnection(ic: InputConnection): InputConnection =
        (ic as? TrackedInputConnection)?.base ?: ic

    private fun restoreRevertedSmartPunctuation(ic: InputConnection, allowRestore: Boolean = true) {
        val (half, full) = revertedSmartPunctuation ?: return
        val expectedCursor = revertedSmartPunctuationCursor
        val expectedContext = revertedSmartPunctuationContext
        revertedSmartPunctuation = null
        revertedSmartPunctuationCursor = null
        revertedSmartPunctuationContext = null
        if (!allowRestore) return
        val live = liveConnection(ic)
        // 无任何可复核位置依据（既无光标坐标又无回改上下文快照）时 fail-closed 放弃还原，绝不误改别处标点。
        if (expectedCursor == null && expectedContext == null) return
        if (expectedCursor != null) {
            val nowCursor = cursorOf(live)
            if (nowCursor != expectedCursor) return
        }
        if (expectedContext != null) {
            val nowContext = runCatching { live.getTextBeforeCursor(expectedContext.length, 0)?.toString() }.getOrNull()
            if (nowContext != expectedContext) return
        }
        val before = runCatching { live.getTextBeforeCursor(full.length, 0)?.toString() }.getOrNull()
        if (before == full && ic.deleteSurroundingText(full.length, 0)) {
            ic.commitText(half, 1)
        }
    }

    private fun cursorOf(ic: InputConnection?): Int? = ic?.let(::liveConnection)?.getExtractedText(ExtractedTextRequest(), 0)
        ?.takeIf { it.startOffset >= 0 && it.selectionEnd >= 0 }?.let { it.startOffset + it.selectionEnd }

    /**
     * 按住空格说话上滑取消：工具栏语音是边说边上屏的，把这次写进输入框的字删掉；组合区里的临时结果清掉；
     * 之后迟到的结果一律丢弃。手指一直按在空格上，这期间用户改不了输入框，新写的字都紧挨在光标前。
     */
    fun discardSession() {
        val ic = getInputConnection()
        // 隔空输入的预览由 abandonSession 清；终端里字已经发出去，不能再发退格去删。
        if (ic != null && remoteSink == null && !TerminalEditor.active) {
            val hadCommitted = committedTextInCurrentSession && currentOwnedDictationText().isNotEmpty()
            ic.beginBatchEdit()
            try {
                var deletedOk = false
                if (toolbarSession) {
                    val toDelete = spokenLength(ic)
                    if (toDelete > 0) deletedOk = ic.deleteSurroundingText(toDelete, 0)
                } else {
                    if (confirmedComposingText.isNotEmpty()) {
                        ic.setComposingText("", 1)
                        ic.finishComposingText()
                    }
                    val toDelete = spokenLength(ic)
                    if (toDelete > 0) deletedOk = ic.deleteSurroundingText(toDelete, 0)
                }
                restoreRevertedSmartPunctuation(ic, allowRestore = !hadCommitted || deletedOk)
            } finally { ic.endBatchEdit() }
        }
        revertedSmartPunctuation = null
        revertedSmartPunctuationCursor = null
        revertedSmartPunctuationContext = null
        abandonSession()
    }

    /**
     * 撤销本次语音听写写入的内容（左滑撤销按钮触发）：
     * 严格绑定本次听写的目标输入框与会话编号，仅删除可逐字核对且未被手动编辑打断的连续语音段；
     * 目标变化、会话失效或核对不上时立即放弃删除，绝不误删手动内容或说话前的正文。
     */
    fun undoLastDictation() {
        val ic = if (acceptsInputSession()) getInputConnection() else null
        if (ic != null && remoteSink == null && !TerminalEditor.active) {
            val hadCommitted = committedTextInCurrentSession && currentOwnedDictationText().isNotEmpty()
            ic.beginBatchEdit()
            try {
                if (!toolbarSession && confirmedComposingText.isNotEmpty()) {
                    ic.setComposingText("", 1)
                    ic.finishComposingText()
                }
                val toDelete = spokenLength(ic)
                val deletedOk = if (toDelete > 0) ic.deleteSurroundingText(toDelete, 0) else false
                restoreRevertedSmartPunctuation(ic, allowRestore = !hadCommitted || deletedOk)
            } finally {
                ic.endBatchEdit()
            }
        }
        if (toolbarSession) {
            toolbarText.reset()
            toolbarSentencePrefix = null
            lastToolbarFinal = ""
            recentDictation = ""
            dictationCaret = null
        }
        lastPartialText = ""
        confirmedComposingText = ""
        ownedCommittedPrefix = ""
        ownedDictationStartCursor = null
        textBeforeVoiceInput = ""
        textLengthBeforeVoiceInput = 0
        baselineCaptured = false
        voiceStartCursor = null
        committedTextInCurrentSession = false
        localReceipt = null
        revertedSmartPunctuation = null
        revertedSmartPunctuationCursor = null
        revertedSmartPunctuationContext = null
    }

    /** 本次可安全撤销的连续语音字数：直读真实宿主连接逐字核对光标前尾文与已确认所有权段，绝不依赖本地缓存或误删手打正文。 */
    private fun spokenLength(ic: InputConnection): Int {
        if (!committedTextInCurrentSession) return 0
        val owned = currentOwnedDictationText()
        if (owned.isEmpty()) return 0
        val live = liveConnection(ic)
        val start = ownedDictationStartCursor
        val now = cursorOf(live)
        if (start != null && now != null && now - start != owned.length) return 0
        val seen = live.getTextBeforeCursor(owned.length, 0)?.toString() ?: return 0
        if (seen != owned) return 0
        // 具备起始尾文快照且未经过手打截断时，追加核对撤销点紧接原说话前尾文。
        if (baselineCaptured && textBeforeVoiceInput.isNotEmpty()) {
            val tail = textBeforeVoiceInput.takeLast(32)
            val fullSeen = live.getTextBeforeCursor(owned.length + tail.length, 0)?.toString() ?: return 0
            if (fullSeen.length < owned.length) return 0
            val beforeOwned = fullSeen.dropLast(owned.length)
            if (beforeOwned.isEmpty() || !tail.endsWith(beforeOwned)) return 0
        }
        return owned.length
    }

    // 语音按钮长按抬起时调用：立即提交当前已识别的文本（不依赖可能被断连竞态吞掉的异步最终结果）
    fun commitPendingOnRelease() {
        if (!acceptsInputSession()) return
        if (sessionAbandoned || suppressDuplicateFinal) return
        remoteSink?.let { sink ->
            // 隔空输入：松手时把预览中的这一句发出去，手机输入框清掉预览。
            val partial = lastPartialText
            if (!toolbarSession && partial.isEmpty()) return
            if (partial.isNotBlank()) sendRemote(sink, partial)
            if (toolbarSession) { toolbarText.reset(); toolbarSentencePrefix = null }
            lastPartialText = ""
            suppressDuplicateFinal = true
            return
        }
        if (toolbarSession) {
            if (lastPartialText.isNotBlank()) {
                getInputConnection()?.let { updateToolbarText(it, lastPartialText) }
            }
            if (toolbarText.totalConfirmedText.isNotEmpty()) ownedCommittedPrefix += toolbarText.totalConfirmedText
            toolbarText.reset()
            toolbarSentencePrefix = null
            lastPartialText = ""
            suppressDuplicateFinal = true
            return
        }
        val ic = getInputConnection()
        val partial = lastPartialText
        Log.d(TAG, "commitPendingOnRelease: ic=${ic != null}, partialLen=${partial.length}, suppress=$suppressDuplicateFinal")
        if (ic == null) return
        if (partial.isEmpty()) return
        val finalText = partial
        commitFinal(ic, finalText, confirmedComposingText)
        suppressDuplicateFinal = true
        lastPartialText = ""
    }

    /**
     * 松手/点按结束语音的收尾入口：停止送音后等待引擎最终结果，而不是立即提交
     * 部分结果——在线 ASR 需 1~2s 处理尾点，立即提交会把未处理完的语音截断。
     * 收到最终结果正常提交；超时（[FINISH_TIMEOUT_MS]）才回退提交部分结果。
     * 完成路径（最终结果/超时/错误）统一经 onVoiceComplete 通知宿主恢复键盘。
     */
    fun finishRecognition() {
        if (!::speechRecognitionManager.isInitialized) return
        if (finishing) return
        if (sessionAbandoned) {
            speechRecognitionManager.stopRecognition()
            return
        }
        if (!toolbarSession && lastPartialText.isEmpty()) {
            // 无已识别文本（没说话/极短语音）：无内容可等，直接结束；
            // 迟到的最终结果仍走正常提交路径（说了话就该上屏）
            speechRecognitionManager.stopRecognition()
            onVoiceComplete()
            return
        }
        finishing = true
        // 收尾期间保持"正在识别..."显示：引擎 stop 过程中的 IDLE 状态由
        // handleSpeechStateChange 过滤，直到最终结果/超时才结束
        onStateChanged(getState().copy(voiceRecognitionState = RecognitionState.PROCESSING))
        mainHandler.removeCallbacks(finishTimeoutRunnable)
        mainHandler.postDelayed(finishTimeoutRunnable,
            if (SettingsPreferences.isSttUseLocal(context) ||
                com.kingzcheung.xime.speech.OnlineSpeechPlugin.isBatch(context) ||
                com.kingzcheung.xime.speech.OnlineSpeechApi.isBatch(context))
                speechRecognitionManager.finishTimeoutMs + 500 else FINISH_TIMEOUT_MS)
        speechRecognitionManager.stopRecognition()
        if (toolbarSession) onRecordingStopped()
    }

    private fun extendFinishTimeout(budgetMs: Long) {
        if (!acceptsInputSession() || !finishing) return
        mainHandler.removeCallbacks(finishTimeoutRunnable)
        mainHandler.postDelayed(finishTimeoutRunnable, budgetMs.coerceAtLeast(FINISH_TIMEOUT_MS))
    }

    private fun onFinishTimeout() {
        if (!acceptsInputSession()) return
        if (!finishing) return
        finishing = false
        mainHandler.removeCallbacks(finishTimeoutRunnable)
        Log.d(TAG, "finish timeout: committing partial result as fallback")
        // 超时未收到最终结果：提交已收到的部分结果兜底（会话已丢弃时内部直接跳过）
        // A transport timeout is not an empty recognition result. Preserve the visible
        // partial; the recognizer language was already validated at session start.
        // commitPendingOnRelease also rejects late finals after this fallback.
        commitPendingOnRelease()
        onVoiceComplete()
    }

    private fun handleSpeechResult(text: String, parts: List<SpeechSegment>? = null) {
        if (!acceptsInputSession()) return
        Log.d(TAG, "Speech result (final): len=${text.length}, segments=${parts?.size ?: 0}")

        if (toolbarSession && (sessionAbandoned || suppressDuplicateFinal)) return
        val wasFinishing = finishing
        if (finishing) {
            // 收尾中收到最终结果：取消超时兜底，正常提交完整结果
            finishing = false
            mainHandler.removeCallbacks(finishTimeoutRunnable)
        }

        if (sessionAbandoned) {
            sessionAbandoned = false
            lastPartialText = ""
            onVoiceComplete()
            return
        }

        if (suppressDuplicateFinal) {
            // 抬起时已提交，忽略迟到的重复最终结果
            suppressDuplicateFinal = false
            lastPartialText = ""
            onVoiceComplete()
            return
        }

        val cleanText = normalizeResult(text, parts)
        remoteSink?.let { sink ->
            // 隔空输入：整句发到电脑；规则同本机上屏（错误文字不发，工具栏模式 stop 时重发的上一句只发一次）。
            val error = text.trimStart().startsWith("错误:") || text.trimStart().startsWith("错误：")
            val repeated = toolbarSession && wasFinishing && lastPartialText.isEmpty() && cleanText == lastToolbarFinal
            val piece = when {
                error || repeated -> ""
                cleanText.isNotEmpty() -> cleanText
                // 在线引擎最后给空结果：发已显示的临时结果（本机上屏同样留下它）。
                !SettingsPreferences.isSttUseLocal(context) -> lastPartialText
                else -> ""
            }
            if (piece.isNotBlank()) { sendRemote(sink, piece); lastToolbarFinal = piece }
            else clearRemotePreview()
            if (toolbarSession) { toolbarText.reset(); toolbarSentencePrefix = null }
            lastPartialText = ""
            if (wasFinishing) {
                if (toolbarSession) suppressDuplicateFinal = true
                onVoiceComplete()
            }
            return
        }
        if (toolbarSession) {
            // 部分引擎 stop 时重发上一句 final；没有新 partial 时只保留一次。
            if (cleanText.isNotEmpty() && !text.trimStart().startsWith("错误:") && !text.trimStart().startsWith("错误：") &&
                !(wasFinishing && lastPartialText.isEmpty() && cleanText == lastToolbarFinal)) {
                getInputConnection()?.let { updateToolbarText(it, cleanText, isFinal = true) }
                lastToolbarFinal = cleanText
            } else if (cleanText.isEmpty() && lastPartialText.isNotEmpty() && !SettingsPreferences.isSttUseLocal(context)) {
                getInputConnection()?.let { updateToolbarText(it, lastPartialText, isFinal = true) }
            }
            if (cleanText.isEmpty() && SettingsPreferences.isSttUseLocal(context)) {
                getInputConnection()?.let { ic ->
                    toolbarText.update(ic, "")
                    if (lastToolbarFinal.isEmpty()) restoreRevertedSmartPunctuation(ic)
                }
                if (lastToolbarFinal.isEmpty()) {
                    committedTextInCurrentSession = false
                    localReceipt = null
                }
            }
            if (wasFinishing && cleanText.isEmpty() && lastPartialText.isEmpty() && lastToolbarFinal.isEmpty() &&
                !text.trimStart().startsWith("错误:") && !text.trimStart().startsWith("错误：")
            ) {
                showVoiceNotice("未识别到语音，请重试")
            }
            if (toolbarText.totalConfirmedText.isNotEmpty()) ownedCommittedPrefix += toolbarText.totalConfirmedText
            toolbarText.reset()
            toolbarSentencePrefix = null
            lastPartialText = ""
            if (wasFinishing) {
                suppressDuplicateFinal = true
                onVoiceComplete()
            }
            return
        }
        val ic = getInputConnection()
        if (ic != null && cleanText.isEmpty() && SettingsPreferences.isSttUseLocal(context)) {
            if (confirmedComposingText.isNotEmpty()) {
                ic.setComposingText("", 1)
                ic.finishComposingText()
            }
            confirmedComposingText = ""
            restoreRevertedSmartPunctuation(ic)
            if (ownedCommittedPrefix.isEmpty()) {
                committedTextInCurrentSession = false
                localReceipt = null
            }
        }
        if (ic != null && cleanText.isNotEmpty() && !text.trimStart().startsWith("错误:") && !text.trimStart().startsWith("错误：")) {
            // 终端里临时结果没写进去，或宿主拒绝了 partial composing：按已确认组合区文本决定增量还是整句提交。
            commitFinal(ic, cleanText, if (TerminalEditor.active) "" else confirmedComposingText)
        }
        composingCaretEnd = null
        composingDetachedByCaret = false
        lastPartialText = ""

        if (!wasFinishing) {
            // 用户尚未松手就收到 final：流式在线插件按句回调属正常行为，该句已上屏，
            // 会话继续，等松手才结束。绝不能触发 onVoiceComplete——它会把
            // isVoiceMode/voiceRecordingStarted 清零，松手时容器的停止条件
            // （isVoiceMode || isRecording）全部失效，录音线程会一直在后台运行。
            return
        }
        onVoiceComplete()
    }
    
    private fun applyBeforeHostVoiceWrite(ic: InputConnection, text: String) {
        if (text.isEmpty() || remoteSink != null) return
        val reverted = onBeforeHostVoiceWrite(ic, text) ?: return
        val (half, full) = reverted
        if (!committedTextInCurrentSession) {
            revertedSmartPunctuation = half to full
            revertedSmartPunctuationCursor = cursorOf(ic)
            revertedSmartPunctuationContext = runCatching {
                liveConnection(ic).getTextBeforeCursor(16, 0)?.toString()
            }.getOrNull()?.takeIf { it.endsWith(full) }
        }
        // 仅在本次会话尚未写出任何语音正文且说话前基准文本确实以该半角标点结尾时，同步修正起始基准与光标。
        if (!committedTextInCurrentSession && baselineCaptured && textBeforeVoiceInput.endsWith(half)) {
            textBeforeVoiceInput = textBeforeVoiceInput.dropLast(half.length) + full
            textLengthBeforeVoiceInput = textBeforeVoiceInput.length
            voiceStartCursor = voiceStartCursor?.let { (it - half.length + full.length).coerceAtLeast(0) }
        }
    }

    // 增量语音模式：基于已确认写入的组合区文本 [confirmedPartial] 提交最终结果；
    // 校验宿主返回值，对不可读宿主改用 commitText 原子替换组合区而绝不盲目 deleteSurroundingText。
    private fun commitFinal(ic: InputConnection, finalText: String, confirmedPartial: String) {
        val liveCaret = cursorOf(ic)
        val movedAway = composingDetachedByCaret ||
            (confirmedPartial.isNotEmpty() && composingCaretEnd != null && liveCaret != null && liveCaret != composingCaretEnd)
        if (movedAway) {
            // 用户在整句未出完时移走了光标：保留已写出前缀在原地，放弃本句残尾，不再插进新光标位。
            ic.finishComposingText()
            confirmedComposingText = ""
            composingCaretEnd = null
            composingDetachedByCaret = true
            lastWriteOutcome = VoiceWriteOutcome.SKIPPED
            localReceipt = null
            return
        }
        if (confirmedPartial.isEmpty() && finalText.isNotEmpty()) {
            applyBeforeHostVoiceWrite(ic, finalText)
        }
        var accepted = false
        ic.beginBatchEdit()
        try {
            if (confirmedPartial.isEmpty()) {
                ic.finishComposingText()
                accepted = ic.commitText(finalText, 1)
            } else if (finalText == confirmedPartial) {
                accepted = ic.finishComposingText()
            } else if (finalText.startsWith(confirmedPartial)) {
                val remainder = finalText.substring(confirmedPartial.length)
                val finOk = ic.finishComposingText()
                accepted = if (remainder.isNotEmpty()) {
                    finOk && ic.commitText(remainder, 1)
                } else {
                    Log.d(TAG, "commitFinal: remainder empty, only finished composing")
                    finOk
                }
            } else {
                val before = ic.getTextBeforeCursor(confirmedPartial.length, 0)?.toString()
                when {
                    before == confirmedPartial -> {
                        ic.finishComposingText()
                        val common = commonPrefixLength(confirmedPartial, finalText)
                        val deleteCount = confirmedPartial.length - common
                        val insertText = finalText.substring(common)
                        val delOk = if (deleteCount > 0) ic.deleteSurroundingText(deleteCount, 0) else true
                        accepted = delOk && (insertText.isEmpty() || ic.commitText(insertText, 1))
                    }
                    before == null -> {
                        // 不可读宿主：不先 finishComposingText 也不盲删，直接 commitText 原子替换当前组合区。
                        accepted = ic.commitText(finalText, 1)
                    }
                    else -> {
                        // 宿主改动或截断了组合区内容：绝不按短后缀猜删宿主正文，直接结束组合区并提交最终文本。
                        ic.finishComposingText()
                        accepted = ic.commitText(finalText, 1)
                    }
                }
            }
        } finally {
            ic.endBatchEdit()
        }
        confirmedComposingText = ""
        if (accepted) {
            lastUncommittedFinalText = null
            if (finalText.isNotBlank()) {
                ownedCommittedPrefix += finalText
                recordLocalWrite(finalText.length)
            }
            com.kingzcheung.xime.stats.TypingStats.onCommit(finalText, isPaste = false,
                source = com.kingzcheung.xime.stats.TypingStatsData.Source.VOICE)
        } else {
            lastWriteOutcome = VoiceWriteOutcome.REJECTED
            localReceipt = null
            if (finalText.isNotBlank()) {
                lastUncommittedFinalText = finalText
                onUncommittedFinalText(finalText)
            }
        }
        Log.d(TAG, "commitFinal: finalLen=${finalText.length}, confirmedPartialLen=${confirmedPartial.length}, accepted=$accepted")
    }

    private fun commonPrefixLength(a: String, b: String): Int {
        val limit = minOf(a.length, b.length)
        var i = 0
        while (i < limit && a[i] == b[i]) i++
        return i
    }
    
    /** 隔空输入：清掉手机输入框里的预览，把这一句发到电脑（不产生本地自动发送回执）。 */
    private fun sendRemote(sink: (String) -> Unit, text: String) {
        clearRemotePreview()
        // 两句英文之间补一个空格（电脑上的光标前文读不到，按本次会话上一句判断）；中文不加。
        val gap = if (remoteSent.lastOrNull()?.let { it.isLetterOrDigit() && it.code < 128 || it in ".,!?;:" } == true &&
            text.first().let { it.isLetterOrDigit() && it.code < 128 }) " " else ""
        sink(gap + text)
        remoteSent = text
        lastWriteOutcome = VoiceWriteOutcome.REMOTE_DISPATCHED
    }

    private fun clearRemotePreview() {
        if (!remotePreview) return
        remotePreview = false
        val ic = getInputConnection() ?: return
        // 若宿主自行结束了 composing 后用户重新选中了正文，绝不执行 setComposingText("") 误删选区。
        if (hasActiveHostSelection(ic)) {
            ic.finishComposingText()
            return
        }
        ic.setComposingText("", 1)
        ic.finishComposingText()
    }

    // 引擎逐句返回时，只在下一句真正开始后插入一个分隔空格；句尾不留空格。
    private fun updateToolbarText(ic: InputConnection, text: String, isFinal: Boolean = false) {
        if (toolbarSentencePrefix == null) {
            val preceding = if (lastToolbarFinal.isNotEmpty())
                ic.getTextBeforeCursor(lastToolbarFinal.length, 0)?.toString() else null
            // 「停顿处加空格」关掉时，挨着中文的两句之间也不加空格（英文两句之间照加）。
            toolbarSentencePrefix = if (preceding == lastToolbarFinal && !preceding.isNullOrEmpty() &&
                (SettingsPreferences.isSttPauseSpace(context) || !isCjkText(preceding.last()) && text.firstOrNull()?.let(::isCjkText) != true)) " " else ""
        }
        val fullText = toolbarSentencePrefix.orEmpty() + text
        val incomingDelta = toolbarText.previewIncomingSegment(fullText)
        if (incomingDelta.isNotEmpty()) {
            applyBeforeHostVoiceWrite(ic, incomingDelta)
        }
        val outcome = toolbarText.update(ic, fullText)
        when (outcome) {
            VoiceWriteOutcome.LOCAL_ACCEPTED -> {
                lastUncommittedFinalText = null
                if (ownedDictationStartCursor == null && ownedCommittedPrefix.isEmpty()) {
                    ownedDictationStartCursor = toolbarText.writeEnd?.let { (it - toolbarText.totalConfirmedText.length).coerceAtLeast(0) }
                }
                recordLocalWrite(toolbarText.totalConfirmedText.length)
                recentDictation = toolbarText.confirmedTail
                dictationCaret = toolbarText.writeEnd
            }
            VoiceWriteOutcome.NONE -> {
                // 合法宿主重启续听后若定稿与已有 partial 一致（无新增量且所有权未丢失），刷新已有回执到新 inputSessionId。
                localReceipt = localReceipt?.copy(inputSessionId = getState().inputSessionId)
            }
            VoiceWriteOutcome.REJECTED, VoiceWriteOutcome.SKIPPED -> {
                // 本次写入被宿主拒绝、所有权丢失或因选区/不可读/移走光标跳过：立即撤销旧回执，绝不误发非语音正文。
                // 若此前已成功 commitText 且本次仅因非可编辑宿主（如 Moonlight 串流/终端）无法回读尾文而返回 SKIPPED，
                // 不再误弹「输入框未接受文字」，防止用户点重试导致重复上屏。
                lastWriteOutcome = outcome
                localReceipt = null
                val alreadyAcceptedUnreadable = outcome == VoiceWriteOutcome.SKIPPED &&
                    toolbarText.wasSkippedDueToUnreadableTail
                if (!alreadyAcceptedUnreadable && fullText.isNotBlank() && !toolbarText.isCaretDetached) {
                    lastUncommittedFinalText = fullText
                    if (isFinal) onUncommittedFinalText(fullText)
                }
            }
            VoiceWriteOutcome.REMOTE_DISPATCHED -> {
                lastWriteOutcome = outcome
            }
        }
    }

    /** 语音听写期间用户用键盘确认了候选词或直接输入文本：立即截断所有权并冻结当前语音段尾部，防止撤销或后续识别误删手动正文。 */
    fun onManualTextCommitted() {
        ownedCommittedPrefix = ""
        ownedDictationStartCursor = null
        baselineCaptured = false
        voiceStartCursor = null
        revertedSmartPunctuation = null
        revertedSmartPunctuationCursor = null
        revertedSmartPunctuationContext = null
        if (toolbarSession) {
            toolbarText.freezeCurrent()
            toolbarSentencePrefix = ""
            lastToolbarFinal = ""
            recentDictation = ""
            dictationCaret = null
        } else if (lastPartialText.isNotEmpty() || confirmedComposingText.isNotEmpty()) {
            lastPartialText = ""
            confirmedComposingText = ""
            composingCaretEnd = null
            composingDetachedByCaret = false
        }
    }

    /** 工具栏听写最近写进输入框的字和写完后的光标位置：宿主重启输入框后靠它们回到原处接着写。 */
    private var recentDictation = ""
    private var dictationCaret: Int? = null

    /**
     * 宿主在听写中重启了同一个输入框（B 站评论框写满一行时重设文字，光标被放回开头；11-06 用户：说着说着
     * 自己停了、光标飘到最前面）：核对听写写过的字还在原处，就把光标放回去、接上新的输入会话，听写继续。
     * [hostCarets] 是重启前宿主最近报来的光标（新的在前）。核对不上返回 false，由调用方照旧结束听写。
     */
    fun continueAfterHostRestart(hostCarets: List<Int>): Boolean {
        if (!::speechRecognitionManager.isInitialized || inputSession == null || sessionAbandoned || finishing ||
            suppressDuplicateFinal || remoteSink != null || TerminalEditor.active) return false
        val ic = getInputConnection() ?: return false
        // 按住说话的临时结果在组合区里：重启时框架把它定成了正文，要重新标回组合区，否则下一次临时结果会重复写一遍。
        val composing = !toolbarSession && confirmedComposingText.isNotEmpty()
        val tail = if (composing) confirmedComposingText else recentDictation.takeIf { it.isNotBlank() }?.takeLast(8).orEmpty()
        val candidates = listOfNotNull(dictationCaret.takeIf { toolbarSession }) + hostCarets
        val at = ic.restoreDictationPosition(candidates, tail, composing) ?: return false
        if (composing) onComposingWritten()
        FileLogger.w(TAG, "host restarted the field during dictation: resumed at=$at " +
            "toolbar=$toolbarSession composing=$composing")
        inputSession = getState().inputSessionId
        localReceipt = localReceipt?.copy(inputSessionId = getState().inputSessionId)
        return true
    }

    private fun normalizeResult(text: String, parts: List<SpeechSegment>?): String {
        val language = normalizationLanguage ?: getState().inputProfile.language
        val segments = parts ?: listOf(SpeechSegment(text, inputLanguage ?: language, false))
        val automatic = SettingsPreferences.isSttAutoPunctuation(context)
        val localSentences = SettingsPreferences.isSttUseLocal(context) && SettingsPreferences.isSttWholeSentence(context)
        val marks = voiceMarks()
        // 预览和定稿走同一条转换，说到一半出的 300 和说完的 325 是同一种写法，不会中文、数字来回跳。
        val arabicNumbers = SettingsPreferences.isSttArabicNumbers(context)
        // 繁体输出：识别器只出简体，中文结果按打字同一张表转成正体；预览和定稿同一条路，不会先简后繁地跳。
        val traditional = if (language == InputLanguage.CHINESE) traditionalConverter() else null
        // 语音纠错放在最后：词表里写的是用户看到的结果(已转好数字、标点和繁体)；预览和定稿同样替换，不会先出错词再跳。
        val corrections = if (SettingsPreferences.isSttCorrections(context))
            VoiceCorrections.of(SettingsPreferences.getSttCorrectionsText(context).let { rules ->
                if (traditional == null || rules.isEmpty()) rules
                else traditionalRules.takeIf { it.first == rules }?.second ?: traditional(rules).also { traditionalRules = rules to it }
            }) else null
        val pinyinTable = if (corrections?.hasPhoneticTerms == true) {
            com.kingzcheung.xime.handwriting.HanziPinyin.loadedTable()
                ?: run { com.kingzcheung.xime.handwriting.HanziPinyin.load(context); null }
        } else null
        val fuzzyPinyin = if (pinyinTable != null) {
            com.kingzcheung.xime.settings.SpellingPatches.fuzzy(context)
        } else emptySet()
        return segments.mapIndexed { index, part ->
            val keep = automatic && (part.serverPunctuation || (localSentences && part.language == InputLanguage.CHINESE))
            normalizeVoiceText(part.text, language, keep, if (index == segments.lastIndex) marks else marks.copy(trailing = true),
                arabicNumbers)
        }.filter(String::isNotEmpty).joinToString(" ")
            .let(::collapseSpelledLetters)
            .let { traditional?.invoke(it) ?: it }
            // 「停顿处加空格」关掉：中文里不留停顿和去掉的标点变成的空格，英文单词之间照常空格。在纠错之前做，纠错词表按看到的写。
            .let { if (SettingsPreferences.isSttPauseSpace(context)) it else withoutCjkSpaces(it) }
            .let { corrections?.apply(it, pinyinTable, fuzzyPinyin) ?: it }
    }

    private fun voiceMarks() = VoiceMarks(comma = SettingsPreferences.isSttPunctuationComma(context),
        period = SettingsPreferences.isSttPunctuationPeriod(context), question = SettingsPreferences.isSttPunctuationQuestion(context),
        trailing = SettingsPreferences.isSttPunctuationTrailing(context))

    private fun handlePartialResult(text: String, parts: List<SpeechSegment>? = null) {
        if (!acceptsInputSession()) return
        if (sessionAbandoned || suppressDuplicateFinal) return
        val cleanText = normalizeResult(text, parts)
        if (cleanText == lastPartialText) return
        lastPartialText = cleanText
        Log.d(TAG, "Speech result (partial): len=${cleanText.length}")

        val ic = getInputConnection()
        if (ic != null && remoteSink != null) {
            // 隔空输入：每次 partial 均实时复核宿主选区（即便之前已有 remotePreview，宿主也可能已结束 composing），绝不覆盖选区。
            if (!TerminalEditor.active) {
                if (hasActiveHostSelection(ic)) {
                    remotePreview = false
                } else {
                    val accepted = runCatching { ic.setComposingText(cleanText, 1) }.getOrDefault(false)
                    if (accepted) {
                        remotePreview = true
                        onComposingWritten()
                    }
                }
            }
        } else if (ic != null) {
            if (toolbarSession) {
                // 终端/串流宿主（如 Termux、Moonlight TYPE_NULL）无可靠回读缓冲且不保证执行退格删改：
                // 流式 partial 仅在键盘语音栏预览，等定稿/松手时一次 commitText 上屏，避免重复字与误报拒写。
                if (!TerminalEditor.active) {
                    updateToolbarText(ic, cleanText)
                }
            } else if (!TerminalEditor.active) {
                val liveCaret = cursorOf(ic)
                val movedAway = composingDetachedByCaret ||
                    (confirmedComposingText.isNotEmpty() && composingCaretEnd != null && liveCaret != null && liveCaret != composingCaretEnd)
                if (movedAway) {
                    composingDetachedByCaret = true
                    composingCaretEnd = null
                    confirmedComposingText = ""
                    localReceipt = null
                    lastWriteOutcome = VoiceWriteOutcome.SKIPPED
                    ic.finishComposingText()
                } else {
                    // 终端收到组合区文字就直接发出去，之后每次改写都会再发一遍：临时结果只显示在键盘上。
                    if (cleanText.isNotEmpty()) {
                        applyBeforeHostVoiceWrite(ic, cleanText)
                    }
                    val accepted = ic.setComposingText(cleanText, 1)
                    if (accepted) {
                        confirmedComposingText = cleanText
                        composingCaretEnd = cursorOf(ic)
                        onComposingWritten()
                    } else {
                        lastWriteOutcome = VoiceWriteOutcome.REJECTED
                    }
                }
            }
        }
        onStateChanged(getState().copy(voiceRecognizedText = cleanText))
    }

    private fun handleSpeechStateChange(state: RecognitionState) {
        if (!acceptsInputSession()) return
        Log.d(TAG, "Speech state changed: $state")
        if (toolbarSession && (sessionAbandoned || suppressDuplicateFinal)) return
        if (state == RecognitionState.LISTENING && !toolbarSession) {
            lastPartialText = ""
            suppressDuplicateFinal = false
            sessionAbandoned = false
        }
        // 流式工具栏/语音球会话松手后已经结束 UI 且本句文字已写入输入框时，
        // 不再把后端 stop() 异步抛出的收尾 PROCESSING 写回 UI，避免字已识别完却仍弹出「识别中...」。
        // 批处理模型（尚未写入任何文字）仍照常显示「识别中...」。
        if (toolbarSession && finishing && state == RecognitionState.PROCESSING &&
            committedTextInCurrentSession && !getState().isVoiceMode
        ) {
            return
        }
        // 收尾等待最终结果期间，引擎 stop 产生的 IDLE 不覆盖"正在识别..."显示；
        // 但本地引擎在同步 stop() 完成并回到 IDLE 时若已无待定稿新字，立即收尾而不空等 8.5s 超时。
        if (finishing && state == RecognitionState.IDLE) {
            if (toolbarSession && committedTextInCurrentSession && lastPartialText.isEmpty() &&
                SettingsPreferences.isSttUseLocal(context)
            ) {
                finishing = false
                mainHandler.removeCallbacks(finishTimeoutRunnable)
                onVoiceComplete()
            }
            return
        }
        onStateChanged(getState().copy(voiceRecognitionState = state))
    }

    private fun handleSpeechError(error: String, userVisible: Boolean) {
        if (!acceptsInputSession()) return
        // 不记录原始错误文本，避免在线接口在 error.message 中回显对话上下文或用户输入正文泄漏到日志。
        Log.e(TAG, "Speech error: len=${error.length}, userVisible=$userVisible")
        FileLogger.e(TAG, "Speech error: len=${error.length}, userVisible=$userVisible")
        val wasFinishing = finishing
        if (toolbarSession || remoteSink != null) commitPendingOnRelease()
        finishing = false
        mainHandler.removeCallbacks(finishTimeoutRunnable)
        lastPartialText = ""
        confirmedComposingText = ""
        committedTextInCurrentSession = false
        localReceipt = null
        if (!wasFinishing) {
            // 用户尚未松手时引擎报错：UI 经 onVoiceComplete 恢复后松手停止链即失效，
            // 必须在这里显式停止录音（释放麦克风/引擎连接）；置抑制标志丢弃错误后
            // 可能迟到的部分结果，避免键盘恢复后文字继续往外蹦。
            suppressDuplicateFinal = true
            if (::speechRecognitionManager.isInitialized) {
                speechRecognitionManager.stopRecognition()
            }
        }
        if (userVisible && error.isNotBlank()) {
            errorToast?.cancel()
            errorToast = Toast.makeText(context, error, Toast.LENGTH_LONG)
            errorToast?.show()
        }
        onVoiceComplete()
        if (userVisible && error.isNotBlank()) showVoiceNotice(error)
    }

    private val clearVoiceNotice = Runnable { onStateChanged(getState().copy(voiceNotice = null)) }

    /** 键盘上的一行提示：有的手机（如 vivo）会拦下输入法的 Toast，语音出错不能悄无声息。 */
    fun showVoiceNotice(message: String) {
        mainHandler.removeCallbacks(clearVoiceNotice)
        onStateChanged(getState().copy(voiceNotice = message))
        mainHandler.postDelayed(clearVoiceNotice, 5000)
    }

    /** 左右滑走顶部语音提示条时立即收起。 */
    fun dismissVoiceNotice() {
        mainHandler.removeCallbacks(clearVoiceNotice)
        if (getState().voiceNotice != null) {
            onStateChanged(getState().copy(voiceNotice = null))
        }
    }

    private fun handleAmplitudeUpdate(amplitude: Float) {
        val now = System.currentTimeMillis()
        // 麦克风刚打开的 120ms 内常伴随硬件底噪爆音，跳过首包峰值避免工具栏语音光圈瞬间放大缩小。
        if (now - recognitionStartedAt < 120L) return
        if (now - lastAmplitudeUpdate < 80) return
        lastAmplitudeUpdate = now
        smoothedAmplitude = smoothedAmplitude * 0.45f + amplitude * 0.55f
        onAmplitudeChanged(smoothedAmplitude)
    }

    private fun handleSpectrumUpdate(spectrum: FloatArray) {
        val smoothed = smoothedSpectrum
        for (i in spectrum.indices) {
            smoothed[i] = smoothed[i] * 0.5f + spectrum[i] * 0.5f
        }
        onSpectrumChanged(smoothed.copyOf())
    }
}
