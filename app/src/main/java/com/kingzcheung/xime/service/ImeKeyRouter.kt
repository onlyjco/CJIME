package com.kingzcheung.xime.service

import android.util.Log
import android.view.KeyEvent
import com.kingzcheung.xime.association.AssociationManager
import com.kingzcheung.xime.keyboard.OverlayRoute
import com.kingzcheung.xime.rime.RimeCandidate
import com.kingzcheung.xime.rime.resolveRimeCandidateIndex
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.KeyboardLayoutState
import com.kingzcheung.xime.ui.keyboard.isT9Schema
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.asContextElement

/**
 * 按键输入路由。
 *
 * 承载按键派发（handleKeyPress）、长按退格合并、候选选择/翻页、计算器候选等逻辑。
 * 所有共享状态通过 service 引用访问（同模块 internal 成员）。
 */
internal enum class TouchShiftLetterRoute {
    /** 直接原样上屏（连同未上屏编码），不进入 Rime 组字、不触发联想。 */
    DIRECT_COMMIT,
    /** 大写字母进入 Rime 组字（中英混输、英文词库联想、Unicode/特殊前缀等）。 */
    COMPOSE_CAPITAL,
    /** 常规 Rime 路由路径。 */
    NORMAL,
}

/** 26 键双拼方案（基于小鹤双拼派生，字母表含 A–Z）；排除九键、14 键、合并键布局版本与自带键盘方案（乱序十七等）。 */
internal fun is26KeyDoublePinyinSchema(id: String): Boolean {
    if (com.kingzcheung.xime.settings.DoublePinyinSchemes.isT9(id) ||
        com.kingzcheung.xime.settings.DoublePinyinSchemes.isK14(id) ||
        com.kingzcheung.xime.settings.DoublePinyinSchemes.isOnLayout(id)) return false
    val dp = com.kingzcheung.xime.settings.DoublePinyinSchemes.find(id)
    if (dp != null) return dp.ownLayout == null
    return (id.startsWith("double_pinyin") ||
        id.startsWith(com.kingzcheung.xime.settings.DoublePinyinScheme.CUSTOM_PREFIX)) &&
        !id.endsWith("_14jian") && !id.endsWith("_t9")
}

/** 26-key schemas whose speller alphabet has A–Z, so a capital joins the composition (rime-ice family):
 *  rime_ice, 26-key double pinyin schemas, and the layouts made from its schema (QWJRTK, Cyletix10 and custom_pinyin_*).
 *  自建布局统一按编码协议判别：缺失布局定义或含多字母合并键时返回 false，绝不误当作普通 26 键。 */
internal fun isRimeIceCapitalSchema(id: String): Boolean {
    if (id == "rime_ice") return true
    if (com.kingzcheung.xime.settings.CustomKeyboardLayouts.isCustom(id)) {
        val cap = com.kingzcheung.xime.settings.InputEncodingResolver.resolve(id)
        return cap.protocol == com.kingzcheung.xime.settings.InputEncodingProtocol.EXACT_LETTERS && !cap.hasMultiLetterKeys
    }
    return is26KeyDoublePinyinSchema(id)
}

/**
 * 大写字母进 Rime 组字（zuogeDNAjiance、Unicode 码 U2603）：雾凇系 26 键全拼、26 键双拼、自定义 26 键布局与英文单词方案。
 */
internal fun typesEnglishCapitals(id: String) =
    isRimeIceCapitalSchema(id) || id == com.kingzcheung.xime.settings.InputModes.ENGLISH_WORDS

/**
 * 统一 26 键中文触控下的 Shift 字母分流规则：
 * - Shift 拖线滑到字母 / 一只手按住 Shift 另一只手点字母（HELD）、Shift 锁定状态（CAPS）：一律直接上屏，不进组字、无联想。
 * - 点按一次 Shift 后再按字母（SINGLE）：进入 Rime 组字（26 键全拼与 26 键双拼统一）。
 * - 物理键盘与英文单词方案保持原规则。
 */
internal fun resolveTouchShiftLetterRoute(
    schemaId: String,
    isChinese: Boolean,
    isLetter: Boolean,
    isShifted: Boolean,
    mergedKey: Boolean,
    hasT9Partial: Boolean,
    isHardware: Boolean,
    touchShiftMode: com.kingzcheung.xime.viewmodel.ShiftMode?,
    externalCapitalInRime: Boolean = false,
): TouchShiftLetterRoute {
    if (!isChinese || !isLetter || mergedKey) return TouchShiftLetterRoute.NORMAL
    if (!isHardware && schemaId != com.kingzcheung.xime.settings.InputModes.ENGLISH_WORDS &&
        (touchShiftMode == com.kingzcheung.xime.viewmodel.ShiftMode.HELD ||
            touchShiftMode == com.kingzcheung.xime.viewmodel.ShiftMode.CAPS)) {
        return TouchShiftLetterRoute.DIRECT_COMMIT
    }
    if (isShifted && !hasT9Partial && (typesEnglishCapitals(schemaId) || externalCapitalInRime)) {
        return TouchShiftLetterRoute.COMPOSE_CAPITAL
    }
    return TouchShiftLetterRoute.NORMAL
}

/**
 * 挂载了 lua/cyime_en_memory.lua 的 26 键方案（雾凇全拼、自定义 26 键、各 26 键双拼方案与英文单词方案）：
 * 支持回车或无候选空格记英文生词、词后接数字记忆（Abc123），以及长按删除遗忘自造词/降权内置英文词。
 * 排除九键与 14/17 合并键双拼（其编码含数字或合并键大写字母，不是纯英文拼写）。
 */
internal fun supportsEnglishMemorySchema(id: String): Boolean {
    if (typesEnglishCapitals(id)) return true
    if (com.kingzcheung.xime.settings.CustomKeyboardLayouts.isCustom(id)) return false
    if (com.kingzcheung.xime.settings.DoublePinyinSchemes.isT9(id) ||
        com.kingzcheung.xime.settings.DoublePinyinSchemes.isK14(id)) return false
    val cap = com.kingzcheung.xime.settings.InputEncodingResolver.resolve(id)
    if (cap.hasMultiLetterKeys) return false
    val dp = com.kingzcheung.xime.settings.DoublePinyinSchemes.find(id)
    if (dp != null) return dp.ownLayout == null
    return id.startsWith("double_pinyin")
}

/**
 * 挂载了 lua/cyime_en_memory.lua 召回个人英文词库（cyime_en_memory.txt）的方案：
 * 除 26 键全拼/双拼/英文单词方案外，还覆盖九键与 14 键（按数字码/合并键码召回），
 * 用于允许在候选栏长按删除或编辑个人英文词。
 */
internal fun supportsEnglishMemoryRecallSchema(id: String): Boolean =
    supportsEnglishMemorySchema(id) ||
        id == "t9_pinyin" ||
        id == "pinyin_14jian" ||
        com.kingzcheung.xime.settings.DoublePinyinSchemes.isT9(id) ||
        com.kingzcheung.xime.settings.DoublePinyinSchemes.isK14(id)

/** 雾凇的 Unicode 码（recognizer `^U[a-f0-9]+`，U2603 → ☃）：大写 U 起头，后面只有数字和小写 a–f。 */
internal fun isUnicodeCodeInput(input: String) =
    input.firstOrNull() == 'U' && input.drop(1).all { it in '0'..'9' || it in 'a'..'f' }

/** 打了数字的 Unicode 码（U2、U26a）：只打字母的 Uber、Ubad 不算，照旧是英文。 */
internal fun isUnicodeCodeWithDigit(input: String) = isUnicodeCodeInput(input) && input.any { it in '0'..'9' }

/**
 * 局部修改确认（未立即上屏）后的待上屏锁定态：
 * 记录确认瞬间的 sessionId / schemaId / engineRevision / inputCode。
 * 只要引擎版本未变（未退格、未选词、未清屏、未切方案），再次输入新编码时自动先将已选好内容上屏，
 * 避免 librime 将原始编码与新按键合并重译冲掉局部修改结果。
 */
internal data class ConfirmedSentenceEditState(
    val sessionId: Long,
    val schemaId: String,
    val revision: Long,
    val inputCode: String,
) {
    fun matches(sessionId: Long, schemaId: String, currentRevision: Long): Boolean =
        revision != 0L &&
            this.sessionId == sessionId &&
            this.schemaId == schemaId &&
            this.revision == currentRevision
}

internal enum class ConfirmedSentenceEditAction {
    NONE,
    COMMIT_BEFORE_INPUT,
    CONTINUE_IN_COMPOSITION,
}

internal fun shouldAutoCommitConfirmedSentenceEdit(
    confirmed: ConfirmedSentenceEditState?,
    sessionId: Long,
    schemaId: String,
    currentRevision: Long,
    isChinese: Boolean,
    isEncodingKey: Boolean,
): Boolean = confirmed != null &&
    isChinese &&
    isEncodingKey &&
    confirmed.matches(sessionId, schemaId, currentRevision)

/**
 * 方案 A：局部修改确认后再输入新编码时的策略分流：
 * - 关闭编码显示（[preeditHidden] = true）：延续原行为先自动上屏，避免盲打时已改前缀不可见；
 * - 有编码显示（输入框内 / 候选上方 / 悬浮）：不上屏，原地推进新段继续组句并吃前文上下文联想。
 */
internal fun resolveConfirmedSentenceEditAction(
    confirmed: ConfirmedSentenceEditState?,
    hasConfirmedInComposition: Boolean,
    sessionId: Long,
    schemaId: String,
    currentRevision: Long,
    isChinese: Boolean,
    isEncodingKey: Boolean,
    preeditHidden: Boolean,
): ConfirmedSentenceEditAction {
    if (!isChinese || !isEncodingKey) return ConfirmedSentenceEditAction.NONE
    if (preeditHidden) {
        return if (shouldAutoCommitConfirmedSentenceEdit(
                confirmed = confirmed,
                sessionId = sessionId,
                schemaId = schemaId,
                currentRevision = currentRevision,
                isChinese = true,
                isEncodingKey = true,
            )
        ) ConfirmedSentenceEditAction.COMMIT_BEFORE_INPUT else ConfirmedSentenceEditAction.NONE
    }
    return if (hasConfirmedInComposition || (confirmed != null && confirmed.sessionId == sessionId && confirmed.schemaId == schemaId)) {
        ConfirmedSentenceEditAction.CONTINUE_IN_COMPOSITION
    } else ConfirmedSentenceEditAction.NONE
}

internal class ImeKeyRouter(private val service: XimeInputMethodService) {
    /** 长按删除候选后的 3 秒内「撤销」。 */
    private val forgetUndo = CandidateForgetUndo(service)
    // Tag only the queued keys from one glide; ordinary typing still publishes every result.
    private var submittingGlide = false
    /** 无论 previewToken 是否存在，只要正在提交一笔滑行编码就为 true，用于精准区分滑行与点按字母。 */
    private var inGlideSubmission = false
    private val glideBatch = ThreadLocal<Boolean>()
    private val chineseGlideDeletes = ChineseGlideDeleteHistory()
    @Volatile private var confirmedSentenceEdit: ConfirmedSentenceEditState? = null
    /** 当前组合周期内是否出现过局部修改已确认段：仅此时才检查推进新段，普通打字零额外 JNI 开销。 */
    @Volatile private var hasConfirmedSentenceEditInComposition: Boolean = false

    private fun isPreeditHiddenForConfirmedSentenceEdit(): Boolean =
        TerminalEditor.inputTextLocation(service) != SettingsPreferences.INPUT_TEXT_INPUT_BOX &&
            !SettingsPreferences.showPreeditPreview(service)

    internal fun markSentenceEditConfirmed(sessionId: Long, schemaId: String, revision: Long, inputCode: String) {
        if (revision != 0L && inputCode.isNotEmpty()) {
            confirmedSentenceEdit = ConfirmedSentenceEditState(sessionId, schemaId, revision, inputCode)
            hasConfirmedSentenceEditInComposition = true
        } else {
            confirmedSentenceEdit = null
            hasConfirmedSentenceEditInComposition = false
        }
    }

    internal fun clearSentenceEditConfirmed() {
        confirmedSentenceEdit = null
        hasConfirmedSentenceEditInComposition = false
    }

    /**
     * 有编码显示时，在局部修改确认态后继续输入新编码前推进一个空尾段，
     * 保持已确认前缀锁定不提前上屏，并让后续编码吃前文上下文联想。
     */
    internal fun continueConfirmedSentenceEditIfNeeded(sessionId: Long, schemaId: String): Boolean {
        if (!hasConfirmedSentenceEditInComposition && confirmedSentenceEdit == null) return false
        val confirmed = confirmedSentenceEdit
        if (confirmed != null && (confirmed.sessionId != sessionId || confirmed.schemaId != schemaId)) {
            confirmedSentenceEdit = null
            hasConfirmedSentenceEditInComposition = false
            return false
        }
        val advanced = service.rimeEngine.advanceConfirmedSentenceEdit()
        if (advanced) {
            confirmedSentenceEdit = null
        }
        return advanced
    }

    /**
     * 若当前处于局部修改确认后的待上屏锁定态（关闭编码显示模式），且引擎版本未变化，
     * 则先将已固定好的整句完整上屏，释放干净的组合态供接下来的新编码输入使用。
     */
    /**
     * 「连滑自动上屏前词」开启时，在下一笔中文滑行入引擎前把当前首选候选直接上屏；
     * 返回是否已完整上屏并释放干净组词态。若宿主拒绝上屏，调用方会通过 [hasPendingCandidateCommit] 中止新滑行。
     */
    /**
     * 「连滑自动上屏前词」开启时，下一笔滑行刚被接管（手指刚滑出）就立即提交上一笔首选候选，
     * 无需等用户滑完下一个词才上屏；与抬手后的 [dispatchChineseGlide] 共用串行 [postRimeJob] 队列，避免竞争与重复上屏。
     */
    internal fun prepareChineseGlideStart() {
        if (hasPendingCandidateCommit || service.uiState.value.isAsciiMode ||
            service.uiState.value.isRadicalLookupMode ||
            service.compositionEditHost.isInSentenceEdit ||
            isPreeditHiddenForConfirmedSentenceEdit() ||
            !SettingsPreferences.getPrefsPublic(service).getBoolean(
                com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CHINESE_GLIDE_AUTO_COMMIT_KEY, false
            )
        ) return
        val sessionId = service.uiState.value.inputSessionId
        val schemaId = service.uiState.value.currentSchemaId
        postRimeJob("glide_auto_commit_start") {
            if (commitCurrentCompositionForNextGlide(sessionId, schemaId) && !service.isSecretEditor()) {
                val committed = service.predictionManager.lastCommittedText
                service.rimeEngine.setLeftContext(committed.takeIf { it.isNotEmpty() })
            }
        }
    }

    internal suspend fun commitCurrentCompositionForNextGlide(sessionId: Long, schemaId: String): Boolean {
        if (hasPendingCandidateCommit || service.uiState.value.isAsciiMode ||
            service.uiState.value.inputSessionId != sessionId ||
            service.uiState.value.currentSchemaId != schemaId ||
            service.uiState.value.inputTarget.isInternal) return false
        val latest = service.rimeEngine.readQueuedResult() ?: return false
        if (latest.inputText.isEmpty() || latest.candidates.isEmpty()) return false
        val selection = service.rimeEngine.selectCandidateAtRevision(0, latest.engineRevision) ?: return false
        if (selection.committedText.isEmpty()) {
            sendTransformedResult(selection)
            return false
        }
        clearTapSpatial()
        service.candidateTransform.glideAlternatives.clear()
        discardPreviousAssociations()
        val commitResult = deliverCandidateCommit(
            PendingCandidateCommit(InputCommandOwner.requireOwner(), selection.committedText, t9 = false)
        )
        if (!commitResult.accepted) return false
        if (selection.inputText.isNotEmpty()) {
            sendTransformedResult(selection)
            return false
        }
        return true
    }

    internal suspend fun commitConfirmedSentenceEditIfNeeded(sessionId: Long, schemaId: String): Boolean {
        val confirmed = confirmedSentenceEdit ?: return false
        val currentRevision = service.rimeEngine.currentCandidateRevision()
        if (!confirmed.matches(sessionId, schemaId, currentRevision)) {
            confirmedSentenceEdit = null
            return false
        }
        confirmedSentenceEdit = null
        hasConfirmedSentenceEditInComposition = false
        val selection = service.rimeEngine.selectCandidateAtRevision(0, confirmed.revision) ?: return false
        val committedText = selection.committedText
        if (committedText.isEmpty()) return false
        clearTapSpatial()
        service.candidateTransform.glideAlternatives.clear()
        discardPreviousAssociations()
        val commitResult = deliverCandidateCommit(
            PendingCandidateCommit(InputCommandOwner.requireOwner(), committedText, t9 = false)
        )
        if (!commitResult.accepted) return false
        if (confirmed.inputCode.isNotEmpty()) {
            recordPersonalChineseGlideCommit(confirmed.inputCode, committedText)
        }
        return true
    }

    private data class PreviousAssociations(
        val words: List<String>,
        val connection: android.view.inputmethod.InputConnection,
        val session: Long,
        val schema: String,
        val before: String,
        val after: String,
        /** 非空表示误触单字符直输（如空格/标点/数字）前拍的快照，删掉该字符且上下文完全一致时恢复联想。 */
        val insertedText: String = "",
    )

    @Volatile private var previousAssociations: PreviousAssociations? = null

    internal fun discardPreviousAssociations() { previousAssociations = null }

    private fun capturePreviousAssociations(state: CandidateState, insertedText: String = ""): PreviousAssociations? {
        if (!SettingsPreferences.isRestorePreviousAssociationsEnabled(service) ||
            state.associationCandidates.isEmpty() || state.isDeletionRecovery || state.isDigitPhraseList ||
            state.isShowingRecentClipboard || state.pendingEnglishText.isNotEmpty() ||
            EmailSuffixes.isSuggestionList(state.associationCandidates)) return null
        val connection = service.currentInputConnection ?: return null
        val before = runCatching { connection.getTextBeforeCursor(25, 0)?.toString() }.getOrNull() ?: return null
        val after = runCatching { connection.getTextAfterCursor(25, 0)?.toString() }.getOrNull() ?: return null
        if (!runCatching { connection.getSelectedText(0).isNullOrEmpty() }.getOrDefault(false)) return null
        val ui = service.uiState.value
        return PreviousAssociations(state.associationCandidates.toList(), connection, ui.inputSessionId,
            ui.currentSchemaId, before, after, insertedText)
    }

    /** 误触单字符直输（空格、单标点、单数字）前记录中文联想快照，紧接着退格删掉该字符时恢复联想。主线程调用。 */
    internal fun captureAssociationsBeforeDirectCommit(insertedText: String) {
        if (insertedText.length != 1) return
        val ui = service.uiState.value
        val state = service.candidateState.value
        if (ui.isAsciiMode || !service.isChineseMode || state.isComposing || state.inputText.isNotEmpty()) return
        capturePreviousAssociations(state, insertedText = insertedText)?.let { previousAssociations = it }
    }

    /** 退格删正文前核对是否正好要删掉刚才误触的单字符直输；完全匹配时返回待恢复的联想快照。主线程调用。 */
    private fun matchDocumentDeletionAssociationRestore(snapshot: PreviousAssociations?): PreviousAssociations? {
        if (snapshot == null || snapshot.insertedText.isEmpty()) return null
        val ui = service.uiState.value
        val connection = service.currentInputConnection
        if (!SettingsPreferences.isRestorePreviousAssociationsEnabled(service) ||
            connection !== snapshot.connection || ui.inputSessionId != snapshot.session ||
            ui.currentSchemaId != snapshot.schema || ui.isAsciiMode) return null
        val matched = runCatching {
            if (!connection.getSelectedText(0).isNullOrEmpty()) return@runCatching false
            val preBefore = connection.getTextBeforeCursor(25 + snapshot.insertedText.length, 0)?.toString()
                ?: return@runCatching false
            if (!preBefore.endsWith(snapshot.insertedText)) return@runCatching false
            val postBefore = preBefore.dropLast(snapshot.insertedText.length)
            val beforeMatches = if (snapshot.before.length < 25) postBefore == snapshot.before
                else postBefore.takeLast(25) == snapshot.before
            val afterMatches = connection.getTextAfterCursor(25, 0)?.toString() == snapshot.after
            beforeMatches && afterMatches
        }.getOrDefault(false)
        return snapshot.takeIf { matched }
    }

    private fun restorePreviousAssociations(snapshot: PreviousAssociations) {
        if (previousAssociations !== snapshot || snapshot.insertedText.isNotEmpty()) return
        previousAssociations = null
        val ui = service.uiState.value
        val current = service.candidateState.value
        val connection = service.currentInputConnection
        if (!SettingsPreferences.isRestorePreviousAssociationsEnabled(service) ||
            connection !== snapshot.connection || ui.inputSessionId != snapshot.session ||
            ui.currentSchemaId != snapshot.schema || ui.isAsciiMode || current.isComposing ||
            current.inputText.isNotEmpty() || current.associationCandidates.isNotEmpty()) return
        val sameContext = runCatching {
            connection.getSelectedText(0).isNullOrEmpty() &&
                connection.getTextBeforeCursor(25, 0)?.toString() == snapshot.before &&
                connection.getTextAfterCursor(25, 0)?.toString() == snapshot.after
        }.getOrDefault(false)
        if (sameContext) {
            service.predictionManager.replaceCommittedText(snapshot.before)
            service.candidateState.value = current.copy(associationCandidates = snapshot.words)
        }
    }


    private fun chineseGlideDeleteEnabled(): Boolean = SettingsPreferences.getPrefsPublic(service).getBoolean(
        com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.DELETE_CHINESE_GLIDE_CHARACTER_KEY, false)

    private fun chineseGlideState(): ChineseGlideDeleteHistory.State? {
        val snapshot = service.rimeEngine.readPinyinEditSnapshot()
        if (snapshot.size < 4) return null
        val caret = snapshot[1].toIntOrNull() ?: return null
        val confirmed = snapshot[2].toIntOrNull() ?: return null
        val ui = service.uiState.value
        return ChineseGlideDeleteHistory.State(snapshot[0], caret, confirmed, snapshot[3],
            ui.currentSchemaId, ui.inputSessionId, ui.inputTarget, service.rimeEngine.currentCandidateRevision())
    }

    private fun chineseCodeSyllables(code: String, result: com.kingzcheung.xime.rime.RimeProcessResult?,
        allowIncomplete: Boolean = false): List<String>? {
        val ui = service.uiState.value
        // 导入方案按用户给它选的编码算（#303）：选了双拼就按两码一字切。
        val isDouble = ui.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN ||
            ui.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.EXTERNAL &&
            com.kingzcheung.xime.glide.ExternalGlideEncodings.parse(SettingsPreferences.getPrefsPublic(service)
                .getString(com.kingzcheung.xime.glide.ExternalGlideEncodings.KEY, null))[ui.currentSchemaId]
                .let { it != null && it != com.kingzcheung.xime.glide.ExternalGlideEncodings.PINYIN }
        return runCatching {
            com.kingzcheung.xime.glide.chineseCodeSyllables(code, isDouble,
                listOf(result?.candidates?.firstOrNull()?.comment.orEmpty(), result?.preeditText.orEmpty()),
                if (isDouble) emptyList() else com.kingzcheung.xime.glide.GlideLexicon.pinyin(service), allowIncomplete)
        }.getOrNull()
    }
    @Volatile internal var letterNeighbors: Pair<String, String> = "" to ""
    /** 仅在串行按键队列线程读写：与当前 Rime raw input 逐字节对齐的 26 键实时落点缓冲。 */
    private val tapSpatialBuffer = com.kingzcheung.xime.keyboard.TapSpatialBuffer()
    @Volatile private var tapCalibrationWarmed = false
    private fun warmUpTapCalibrationIfNeeded() {
        if (tapCalibrationWarmed) return
        tapCalibrationWarmed = true
        val filesDir = service.filesDir
        service.serviceScope.launch(Dispatchers.IO) {
            com.kingzcheung.xime.keyboard.PersonalTapCalibration.ensureLoaded(filesDir)
        }
    }
    private fun recordConfirmedTapOffsets(samples: List<com.kingzcheung.xime.keyboard.TapKeySample>) {
        if (samples.isEmpty()) return
        if (com.kingzcheung.xime.settings.IncognitoState.active || service.isSecretEditor()) return
        val prefs = SettingsPreferences.getPrefsPublic(service)
        val allowLearn = prefs.getBoolean("personal_chinese_glide_learning", true) ||
            SettingsPreferences.isPersonalAssociationLearningEnabled(service)
        if (!allowLearn) return
        val filesDir = service.filesDir
        service.serviceScope.launch(Dispatchers.IO) {
            com.kingzcheung.xime.keyboard.PersonalTapCalibration.recordConfirmedTaps(filesDir, samples)
        }
    }
    private fun clearTapSpatial() {
        tapSpatialBuffer.clear()
        service.rimeEngine.setTapSpatial("")
    }
    private val hardwareNavigation = HardwareCandidateNavigation()
    private val hardwareSelectionRevision = androidx.compose.runtime.mutableIntStateOf(0)
    internal val usesDirectFieldInput: Boolean get() = service.editorInputPolicy.directInput &&
        !service.uiState.value.inputTarget.isInternal

    private var idleSendGeneration: Long = 0L

    /**
     * 没在打字时的回车、Shift+回车、Ctrl+回车，所有入口同一规则（[EnterKeyAction]）：键面写什么就做什么，
     * Shift+回车换行，Ctrl+回车发送。换行直接上屏 "\n"，不发模拟回车键，聊天软件不会把它当实体键盘的回车发出去（用户 11-03）。
     */
    internal fun performIdleEnter(
        connection: android.view.inputmethod.InputConnection? = service.currentInputConnection,
        ctrl: Boolean = false,
        shift: Boolean = false,
        allowDelayedFallback: Boolean = true,
    ) {
        val ic = connection ?: return
        val info = service.currentInputEditorInfo
        val options = info?.imeOptions ?: 0
        val type = info?.inputType ?: 0
        val terminal = service.isTerminalEditor()
        val plan = when {
            ctrl -> EnterKeyAction.ctrlEnter(options, type, terminal)
            shift -> EnterKeyAction.shiftEnter(options, type, terminal)
            else -> EnterKeyAction.enter(options, type, terminal, appSend = SettingsPreferences.isEnterSendsEnabled(service),
                hint = info?.hintText)
        }
        // Ctrl+回车在没声明动作的框里执行「发送」；手动 Ctrl+Enter 允许延迟补发，语音自动发送严格单次绝不延迟补发。
        if (ctrl && !terminal && plan == EnterKeyAction.EditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEND)) {
            if (allowDelayedFallback) return sendWithFallback(ic, info?.packageName)
            idleSendGeneration++
            ic.performEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEND)
            return
        }
        when (plan) {
            is EnterKeyAction.EditorAction -> ic.performEditorAction(plan.action)
            EnterKeyAction.Newline -> ic.commitText("\n", 1)
            EnterKeyAction.EnterKey -> service.sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            EnterKeyAction.CtrlEnterKey -> com.kingzcheung.xime.keyboard.CtrlShortcuts.enterKeyEvents(
                android.os.SystemClock.uptimeMillis()).forEach(ic::sendKeyEvent)
            EnterKeyAction.ShiftEnterKey -> com.kingzcheung.xime.keyboard.CtrlShortcuts.shiftEnterKeyEvents(
                android.os.SystemClock.uptimeMillis()).forEach(ic::sendKeyEvent)
        }
    }

    /**
     * Ctrl+回车发送：先执行「发送」动作（QQ、TIM、微信认这个，11-04 实测）。过一会儿输入框没变，说明应用没接这个动作
     * （用户 11-05：Claude 里 Ctrl+回车发不出去；Compose 写的输入框没设 onSend 时「发送」动作什么都不做），
     * 就补发一次回车键：这类应用一般把实体键盘的回车当发送。补发后输入框只是多了一个换行（应用不拿回车发送），
     * 把这个换行删掉，Ctrl+回车不在里面留东西。空框不补发；输入框换了、切会话或进入内部面板时绝不补发。
     */
    private fun sendWithFallback(ic: android.view.inputmethod.InputConnection, pkg: String?) {
        val before = CtrlEnterSend.snapshot(ic)
        val expectedSession = service.uiState.value.inputSessionId
        val sendGen = ++idleSendGeneration
        ic.performEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEND)
        if (before == null || before.isEmpty) return
        fun stillSameHostTarget(): Boolean =
            idleSendGeneration == sendGen &&
                service.currentInputConnection === ic &&
                service.uiState.value.inputSessionId == expectedSession &&
                !service.uiState.value.inputTarget.isInternal
        service.mainHandler.postDelayed({
            if (!stillSameHostTarget()) return@postDelayed
            if (CtrlEnterSend.outcome(before, CtrlEnterSend.snapshot(ic)) != CtrlEnterSend.Outcome.UNCHANGED) return@postDelayed
            service.sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            service.mainHandler.postDelayed({
                if (!stillSameHostTarget()) return@postDelayed
                when (CtrlEnterSend.outcome(before, CtrlEnterSend.snapshot(ic))) {
                    CtrlEnterSend.Outcome.NEWLINE_ADDED -> {
                        ic.deleteSurroundingText(1, 0)
                        FileLogger.w(XimeInputMethodService.TAG, "Ctrl+Enter: $pkg takes neither send action nor Enter key")
                    }
                    CtrlEnterSend.Outcome.UNCHANGED ->
                        FileLogger.w(XimeInputMethodService.TAG, "Ctrl+Enter: $pkg ignored send action and Enter key")
                    else -> Unit
                }
            }, CtrlEnterSend.SETTLE_MS)
        }, CtrlEnterSend.SETTLE_MS)
    }

    /** Literal field input bypasses the decoder, calculator, learning and candidate snapshots. */
    private suspend fun routeDirectFieldKey(key: String, shifted: Boolean, event: KeyEvent?): Boolean {
        val policy = service.editorInputPolicy
        when {
            key == "ime_switch" -> return policy.locksNativeInput
            key in setOf("shift", "mode_change", "abc", "number", "common_symbol") -> return false
            key.startsWith("hardware_candidate_") -> {
                if (event != null && isHardwareArrow(event.keyCode)) withEditor {
                    service.schemaController.moveHardwareCursor(event)
                }
            }
            key == "\t" && event != null -> withEditor {
                service.currentInputConnection?.let { connection ->
                    connection.sendKeyEvent(event)
                    connection.sendKeyEvent(KeyEvent.changeAction(event, KeyEvent.ACTION_UP))
                }
            }
            key == "enter" -> withEditor { performIdleEnter() }
            key == "clear_all" -> withEditor {
                service.noteKeyboardVoiceDeletion()
                // Never read or retain a password in the clear/undo buffer.
                service.lastClearedText = ""
                service.lastClearedTextAnchor = null
                service.lastClearedComposition = null
                service.lastClearedDocument = null
                service.lastSwipeDelete = null
                service.currentInputConnection?.let { connection ->
                    if (com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(service).getBoolean(
                            com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CLEAR_BEFORE_CURSOR_ONLY_KEY, true)) {
                        // 「只清空光标前的内容」：不读密码，删掉选中的和光标前的，光标后的留着。
                        connection.beginBatchEdit()
                        try {
                            connection.commitText("", 1)
                            connection.deleteSurroundingText(XimeInputMethodService.SAFE_TEXT_LIMIT, 0)
                        } finally {
                            connection.endBatchEdit()
                        }
                    } else if (connection.performContextMenuAction(android.R.id.selectAll)) connection.commitText("", 1)
                }
            }
            key == "undo_clear" || key == "clear_composition" || key == "clear_candidates_and_associations" || key == "emoji" -> Unit
            else -> {
                val literal = when (key) {
                    "space" -> " "
                    "word_separator" -> "'"
                    else -> if (key.length == 1) { if (shifted) key.uppercase() else key } else ""
                }
                commitDirectFieldLiteral(literal)
                // 上屏时已清过候选栏；邮箱框接着可能给了邮箱后缀，别再清掉。
                if (literal.isNotEmpty()) return true
            }
        }
        withEditor {
            service.predictionManager.invalidatePendingPredictions()
            service.candidateState.value = CandidateState()
        }
        return true
    }

    /** Not a paste API: only a keyboard key or explicit keyboard-symbol gesture uses it. */
    internal suspend fun commitDirectFieldLiteral(text: String): Boolean = withEditor {
        if (!usesDirectFieldInput) return@withEditor false
        val literal = service.editorInputPolicy.field.typedLiteral(text)
        service.predictionManager.invalidatePendingPredictions()
        service.candidateState.value = CandidateState()
        if (literal.isEmpty()) return@withEditor true
        if (service.editorInputPolicy.field.kind in keyEventFieldKinds) {
            // PIN views in secure apps (e.g. Samsung Secure Folder, bank SDKs) ignore commitText and
            // only handle key events. sendKeyChar sends digits as KEYCODE_0..9, as stock IMEs do,
            // and still commits any other character as text.
            if (service.currentInputConnection == null) return@withEditor false
            // 数字框的小数点也按键发（KEYCODE_PERIOD）：只认按键的价格框收不到 commitText 的「.」（#92）。
            val numberField = service.editorInputPolicy.field.kind == EditorFieldPolicy.Kind.NUMBER
            literal.forEach { c ->
                if (numberField && c == '.') service.sendDownUpKeyEvents(KeyEvent.KEYCODE_PERIOD)
                else service.sendKeyChar(c)
            }
            return@withEditor true
        }
        val committed = service.currentInputConnection?.commitText(literal, 1) == true
        // 邮箱框里打 @ 和后面的字：给对得上的邮箱后缀（默认开）。
        if (committed && service.editorInputPolicy.field.kind == EditorFieldPolicy.Kind.ADDRESS) offerEmailSuffixes()
        committed
    }

    /**
     * 打 @ 时给邮箱后缀（默认开，见 [EmailSuffixes]）：光标前是「邮箱名@…」就把对得上的后缀放到候选栏；
     * 接着打的字对不上了就收起这一组。开关关着时不读输入框；密码框、键盘里的面板输入框、打着拼音时不给。主线程调用。
     */
    private fun offerEmailSuffixes(justCommitted: String? = null) {
        if (!SettingsPreferences.getPrefsPublic(service).getBoolean(EmailSuffixes.PREF_KEY, true)) return
        if (service.uiState.value.inputTarget.isInternal || service.isSecretEditor()) return
        // 接着实体键盘时数字键、空格会选候选栏上的词：打 126.com 的 1 会选走 qq.com，不给。
        if (service.hasHardwareKeyboard) return
        val state = service.candidateState.value
        if (state.isComposing || state.inputText.isNotEmpty() || service.t9PartialSegments.isNotEmpty()) return
        val ic = service.currentInputConnection ?: return
        val rawBefore = runCatching { ic.getTextBeforeCursor(EmailSuffixes.CONTEXT_LENGTH, 0)?.toString() }.getOrNull() ?: return
        // 部分宿主在 commitText("@") 后紧接着回读仍返回提交前文本，兜底补上刚提交的 @/＠ 再匹配邮箱后缀。
        val before = if (!justCommitted.isNullOrEmpty() && !rawBefore.endsWith(justCommitted)) rawBefore + justCommitted else rawBefore
        val domains = EmailSuffixes.suggestions(before)
        if (domains.isEmpty()) {
            if (EmailSuffixes.isSuggestionList(state.associationCandidates))
                service.candidateState.value = state.copy(associationCandidates = emptyList())
            return
        }
        service.predictionManager.invalidatePendingPredictions()
        // 联想上下文对上光标前的文字：光标更新时才不会当成上下文变了，把后缀清掉。
        service.predictionManager.replaceCommittedText(before)
        service.candidateState.value = state.copy(associationCandidates = domains, pendingEnglishText = "",
            isShowingRecentClipboard = false)
    }

    /** 屏幕键盘、角标、长按和符号面板打的 @ 上屏之后，或给着后缀时接着打的数字、点（不在邮箱框）：重新给邮箱后缀。 */
    internal suspend fun offerEmailSuffixesAfterAt(justCommitted: String? = null) = withEditor { offerEmailSuffixes(justCommitted) }

    /**
     * 数字上屏之后（数字键盘、数字行、角标）：光标前那串数字对得上「我的短语」的编码开头时把短语放到候选栏（默认开，见 [DigitPhrases]），
     * 打过两次以上的常用数字也放进这一组（默认开，见 [NumberHistory]）。
     * 两个开关都关着时不读短语表也不读输入框。短语表、记下的数字在按键队列里读（只读一次），输入框在主线程读。
     */
    internal suspend fun offerDigitPhrases() {
        val numbers = if (NumberHistory.isEnabled(service)) NumberHistory.load(service) else null
        val phrases = if (DigitPhrases.isEnabled(service)) DigitPhrases.phrases(service) else emptyList()
        if (phrases.isEmpty() && numbers == null) return
        val finished = withEditor { showDigitPhrases(phrases, numbers) }
        // 上一串打完了的数字：记一次（文件在后台写）。
        finished?.let { NumberHistory.record(service, it) }
    }

    /**
     * 英文词后面接着点的数字（Abc 上屏后点 1 2 3，2026-11-25 他问 Abc123 能不能记住）：光标前是「字母 + 数字」时连起来记进
     * 英文记忆，之后打 abc 由 lua/cyime_en_memory.lua 补全出 Abc123。只在记英文的键盘（雾凇 26 键、英文单词），
     * 无痕、密码框、键盘里的面板输入框不记。
     */
    internal suspend fun rememberEnglishDigits() {
        if (!supportsEnglishMemorySchema(service.uiState.value.currentSchemaId) ||
            com.kingzcheung.xime.settings.IncognitoState.active) return
        val before = withEditor {
            if (service.uiState.value.inputTarget.isInternal || service.isSecretEditor()) null
            else runCatching { service.currentInputConnection?.getTextBeforeCursor(64, 0)?.toString() }.getOrNull()
        } ?: return
        val (word, digits) = com.kingzcheung.xime.settings.EnglishWordMemory.wordWithDigits(before) ?: return
        com.kingzcheung.xime.settings.EnglishWordMemory.rememberWithDigits(
            com.kingzcheung.xime.settings.SchemaManager.getRimeDir(service), word, digits)
    }

    /** 跟着光标前正在打的那串数字，打完才记（见 [NumberHistory]）。主线程用。 */
    private val numberRun = NumberRunTracker()

    /** 打数字给的那一组：先是「我的短语」，再是记下的常用数字。 */
    private fun digitWords(typed: String, phrases: List<com.kingzcheung.xime.settings.DictEntry>, numbers: NumberMemory?): List<String> {
        val code = DigitPhrases.code(typed)
        val learned = numbers?.suggestions(code).orEmpty()
        return (DigitPhrases.matching(code, phrases) + learned).distinct().take(DigitPhrases.LIMIT)
    }

    /** 光标前读一段给打数字出短语用；有选区、密码框、键盘里的面板输入框、实体键盘、终端、打着字或在算式里时返回 null。主线程调用。 */
    private fun digitPhraseContext(): String? {
        if (service.uiState.value.inputTarget.isInternal || service.isSecretEditor() || service.hasHardwareKeyboard) return null
        if (!service.supportsEnglishCandidateReplace() || service.calculatorEngine.isActive()) return null
        val state = service.candidateState.value
        if (state.isComposing || state.inputText.isNotEmpty() || state.pendingEnglishText.isNotEmpty() ||
            service.t9PartialSegments.isNotEmpty()) return null
        val ic = service.currentInputConnection ?: return null
        if (runCatching { !ic.getSelectedText(0).isNullOrEmpty() }.getOrDefault(true)) return null
        val before = runCatching { ic.getTextBeforeCursor(DigitPhrases.CONTEXT_LENGTH, 0)?.toString() }.getOrNull() ?: return null
        // 邮箱 @ 后面打的数字（abc@1 → 163.com）归邮箱后缀管。
        return before.takeIf { EmailSuffixes.typedDomain(it) == null }
    }

    /** 返回上一串已经打完、该记下的常用数字（没开「联想常用数字」或没有时为 null）。 */
    private fun showDigitPhrases(phrases: List<com.kingzcheung.xime.settings.DictEntry>, numbers: NumberMemory?): String? {
        val before = digitPhraseContext()
        // 算式里的数字、无痕时打的数字不记；这一串也丢掉，不接着算。
        val finished = when {
            numbers == null -> null
            service.calculatorEngine.isActive() || com.kingzcheung.xime.settings.IncognitoState.active -> { numberRun.reset(); null }
            else -> numberRun.onDigit(before)
        }
        val typed = before?.let(DigitPhrases::typedDigits)
        val words = typed?.let { digitWords(it, phrases, numbers) }.orEmpty()
        if (before == null || typed == null || words.isEmpty()) {
            // 接着打的数字对不上了：收起上一位给的那一组，别留着换错数字。
            if (service.candidateState.value.isDigitPhraseList) service.candidateState.value = service.candidateState.value.copy(
                associationCandidates = emptyList(), digitPhrases = emptyList(), digitPhraseText = "")
            return finished
        }
        service.predictionManager.invalidatePendingPredictions()
        // 联想上下文对上光标前的文字：光标更新时才不会当成上下文变了，把短语清掉。
        service.predictionManager.replaceCommittedText(before)
        service.candidateState.value = service.candidateState.value.copy(associationCandidates = words,
            digitPhrases = words, digitPhraseText = typed, pendingEnglishText = "", isShowingRecentClipboard = false)
        return finished
    }

    /** 退格删掉一位后按剩下的数字重新给短语（[remaining] 是删后光标前的文字）；对不上就收起这一组。主线程调用。 */
    private fun refreshDigitPhrasesAfterDelete(remaining: String) {
        val typed = DigitPhrases.typedDigits(remaining)
        val numbers = if (NumberHistory.isEnabled(service)) NumberHistory.loaded() else null
        val phrases = if (DigitPhrases.isEnabled(service)) DigitPhrases.cachedPhrases() else emptyList()
        val words = typed?.let { digitWords(it, phrases, numbers) }.orEmpty()
        service.predictionManager.replaceCommittedText(remaining)
        service.candidateState.value = service.candidateState.value.copy(associationCandidates = words,
            digitPhrases = words, digitPhraseText = if (words.isEmpty()) "" else typed.orEmpty())
    }

    /** 点候选栏上打数字给的短语：把光标前那串数字换成它；光标前已经不是那串数字就什么都不做（不追加整条短语）。主线程调用。 */
    private fun selectDigitPhrase(state: CandidateState, index: Int): Boolean {
        val word = state.associationCandidates.getOrNull(index) ?: return false
        service.predictionManager.invalidatePendingPredictions()
        englishAutoSpace.disarm()
        // 光标前整串数字还是给短语时那一串（不只是结尾对得上：11 不能换掉 1 的短语）。
        val before = runCatching {
            service.currentInputConnection?.getTextBeforeCursor(DigitPhrases.CONTEXT_LENGTH, 0)?.toString()
        }.getOrNull()
        val replaced = DigitPhrases.typedDigits(before) == state.digitPhraseText &&
            service.replaceBeforeCursor(state.digitPhraseText, com.kingzcheung.xime.settings.PhraseLineBreaks.typed(word))
        service.candidateState.value = service.candidateState.value.copy(associationCandidates = emptyList(),
            digitPhrases = emptyList(), digitPhraseText = "")
        // 选了的就是整串，不再按打的那几位记；选的是记下的常用数字时多记一次。
        numberRun.reset()
        if (replaced && NumberHistory.isEnabled(service) && NumberHistory.loaded()?.contains(word) == true &&
            !com.kingzcheung.xime.settings.IncognitoState.active) NumberHistory.record(service, word)
        // 换掉的数字也是计算器正在记的那串，别让下一个运算符接到已经不在的数字上。
        if (replaced) service.calculatorEngine.clear()
        hardwareNavigation.clear()
        publishHardwareCandidateSelection()
        return replaced
    }

    /** 邮箱框里点候选栏的邮箱后缀：只补上还没打的那段；光标前已经对不上就什么都不做。主线程调用。 */
    private fun selectDirectFieldEmailSuffix(index: Int): Boolean {
        val state = service.candidateState.value
        val domain = state.associationCandidates.takeIf(EmailSuffixes::isSuggestionList)?.getOrNull(index) ?: return false
        val ic = service.currentInputConnection ?: return false
        val before = runCatching { ic.getTextBeforeCursor(EmailSuffixes.CONTEXT_LENGTH, 0)?.toString() }.getOrNull()
        service.predictionManager.invalidatePendingPredictions()
        service.candidateState.value = CandidateState()
        val rest = EmailSuffixes.remainder(before, domain)?.let(service.editorInputPolicy.field::typedLiteral)
        return !rest.isNullOrEmpty() && ic.commitText(rest, 1)
    }

    /**
     * 候选栏上是邮箱后缀、没在打字时，这个键是不是接着打后缀：数字都算；字母只在中文、日语以外的拼音类键盘算
     * （英文键盘的字母另有入口）。九键数字是编码，不算。按键队列里调用，只看状态不读输入框。
     */
    private fun typesEmailDomainKey(key: String): Boolean {
        if (key.length != 1) return false
        val c = key[0]
        val digit = c in '0'..'9'
        if (!digit && c !in 'a'..'z' && c !in 'A'..'Z') return false
        val candidates = service.candidateState.value
        if (!EmailSuffixes.isSuggestionList(candidates.associationCandidates)) return false
        if (candidates.isComposing || candidates.inputText.isNotEmpty() || service.t9PartialSegments.isNotEmpty()) return false
        val ui = service.uiState.value
        val english = ui.isAsciiMode || ui.inputProfile.typesLettersDirectly
        if (!digit && english) return false
        if (!english && isT9Schema(ui.currentSchemaId)) return false
        if (!english && ui.inputProfile.language != com.kingzcheung.xime.settings.InputLanguage.CHINESE) return false
        return english || ui.inputProfile.scheme != com.kingzcheung.xime.settings.InputScheme.ZHUYIN
    }

    /** 光标前接上 [text] 还对得上后缀就原样上屏并重新给后缀，返回 true；对不上返回 false，这个键照常处理。主线程调用。 */
    private fun commitEmailDomainKey(text: String): Boolean {
        val ic = service.currentInputConnection ?: return false
        val before = runCatching { ic.getTextBeforeCursor(EmailSuffixes.CONTEXT_LENGTH, 0)?.toString() }.getOrNull()
        if (!EmailSuffixes.continues(before, text)) return false
        service.predictionManager.invalidatePendingPredictions()
        englishAutoSpace.disarm()
        service.candidateState.value = service.candidateState.value.copy(associationCandidates = emptyList(), pendingEnglishText = "")
        if (!service.commitTextAndPredict(text, isPaste = false, allowPrediction = false).accepted) return true
        offerEmailSuffixes()
        return true
    }

    /** 普通输入框里点候选栏的邮箱后缀：把光标前「@ 已经打的」换成「@ 整个后缀」；光标前已经对不上就只收起。主线程调用。 */
    private fun selectEmailSuffix(domain: String): Boolean {
        service.predictionManager.invalidatePendingPredictions()
        englishAutoSpace.disarm()
        val before = runCatching {
            service.currentInputConnection?.getTextBeforeCursor(EmailSuffixes.CONTEXT_LENGTH, 0)?.toString()
        }.getOrNull()
        val replaced = EmailSuffixes.completion(before, domain)?.let { (typed, full) ->
            service.replaceBeforeCursor(typed, full)
        } == true
        // 数字键盘在 @ 后打的数字、点也进了计算器：换成后缀后别让下一个运算符接到它们上。
        if (replaced) service.calculatorEngine.clear()
        service.candidateState.value = service.candidateState.value.copy(pendingEnglishText = "", associationCandidates = emptyList())
        hardwareNavigation.clear()
        publishHardwareCandidateSelection()
        return replaced
    }

    private val keyEventFieldKinds = setOf(EditorFieldPolicy.Kind.NUMBER_PASSWORD, EditorFieldPolicy.Kind.NUMBER,
        EditorFieldPolicy.Kind.PHONE, EditorFieldPolicy.Kind.PASSWORD, EditorFieldPolicy.Kind.VISIBLE_PASSWORD)

    /** 实体键盘打字中（有编码或候选）；按键队列外读界面状态，和 Esc 的判断一样。 */
    internal fun hardwareComposing(): Boolean {
        val state = service.candidateState.value
        return state.isComposing || state.inputText.isNotEmpty() || state.preeditText.isNotEmpty() ||
            service.t9PartialSegments.isNotEmpty()
    }

    /** 注音（大千）中文输入：实体键盘上 , . / ; - 和数字行是注音键，标点在 Shift 上。 */
    internal fun zhuyinHardwareActive(): Boolean = service.uiState.value.let {
        !it.isAsciiMode && it.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.ZHUYIN
    }

    internal fun handleHardwareCandidateKey(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_ESCAPE && hasPendingCandidateCommit) {
            cancelRejectedCommit()
            return true
        }
        if (service.inputReadiness.ticket() == null) {
            // Editor navigation does not require a decoder. Esc must never become
            // an Android window-dismiss key, even while the engine is starting.
            if (isHardwareArrow(keyCode)) {
                service.schemaController.moveHardwareCursor(event)
                return true
            }
            return keyCode == KeyEvent.KEYCODE_ESCAPE
        }
        if (keyCode == KeyEvent.KEYCODE_ESCAPE) {
            val state = service.candidateState.value
            val composing = state.isComposing || state.inputText.isNotEmpty() || state.preeditText.isNotEmpty() ||
                service.t9PartialSegments.isNotEmpty()
            if (!composing) return false
        }
        val key = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> "hardware_candidate_left"
            KeyEvent.KEYCODE_DPAD_RIGHT -> "hardware_candidate_right"
            KeyEvent.KEYCODE_DPAD_UP -> "hardware_candidate_up"
            KeyEvent.KEYCODE_DPAD_DOWN -> "hardware_candidate_down"
            KeyEvent.KEYCODE_ESCAPE -> "hardware_candidate_cancel"
            KeyEvent.KEYCODE_SPACE -> "space"
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> "enter"
            else -> if (hardwareCandidateDigitIndex(keyCode, event.isShiftPressed) != null)
                keyCodeToKey(keyCode, false) ?: return false else return false
        }
        handleKeyPress(key, event.isShiftPressed, hardwareEvent = KeyEvent(event))
        return true
    }

    internal fun releaseHardwareCandidateKey(keyCode: Int) {
        val key = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> HardwareCandidateKey.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> HardwareCandidateKey.RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> HardwareCandidateKey.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> HardwareCandidateKey.DOWN
            else -> return
        }
        postRimeJob { hardwareNavigation.releasePress(key) }
    }

    /** Touch arrow buttons navigate candidates; physical arrows always edit the text. */
    internal fun moveHardwareCandidate(direction: Int) {
        val code = if (direction < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        postRimeJob {
            if (!hasPendingCandidateCommit) {
                processHardwareCandidateKey(KeyEvent(KeyEvent.ACTION_DOWN, code), pageAtBoundary = true)
            }
            hardwareNavigation.releasePress(if (direction < 0) HardwareCandidateKey.LEFT else HardwareCandidateKey.RIGHT)
        }
    }

    internal fun hardwareCandidateHighlight(
        state: CandidateState,
        english: Boolean,
        predictionPending: Boolean = false,
    ): Int {
        return hardwareCandidateSelection(state, english, predictionPending) ?: 0
    }

    internal fun hardwareCandidateSelection(
        state: CandidateState, english: Boolean, predictionPending: Boolean = false,
    ): Int? {
        val snapshot = hardwareCandidateSnapshot(state, english, predictionPending)
        return hardwareSelectionRevision.intValue.let { hardwareNavigation.selectedIndex(snapshot) }
    }

    internal fun resetHardwareCandidateSelection() {
        postRimeJob {
            hardwareNavigation.clear()
            withEditor { publishHardwareCandidateSelection() }
        }
    }

    private fun publishHardwareCandidateSelection() {
        hardwareSelectionRevision.intValue++
    }

    private fun hardwareCandidateSnapshot(
        state: CandidateState,
        english: Boolean,
        predictionPending: Boolean,
    ) = HardwareCandidateSnapshot(service.uiState.value.inputSessionId, service.uiState.value.inputProfile,
        state, english, predictionPending, service.predictionManager.lastCommittedText,
        associationLimit = service.hardwareAssociationLimit(english),
        expanded = !service.uiState.value.isCompact && service.keyboardViewModel.candidatePageExpanded.value,
        singleCharOnly = service.keyboardViewModel.singleCharFilter.value,
        windowStart = if (service.uiState.value.isCompact) hardwareNavigation.windowStart(state) else 0,
        windowStep = if (service.uiState.value.isCompact) hardwareNavigation.step(state) else HARDWARE_PAGE_SIZE)

    /** The physical-keyboard candidate row drew [words] and [count] of them fit; paging follows it. */
    internal fun reportHardwareShown(words: List<String>, count: Int) {
        // 放得下几个变了：工具条按它重新分组（见 hardwareWindowSize），量完再画一次。在布局回调里调用，不能当场改状态。
        if (hardwareNavigation.reportShown(words, count)) service.mainHandler.post { hardwareSelectionRevision.intValue++ }
    }

    /** 切换贴底合并与分体悬浮时清掉旧容器测得的候选显示个数，避免分离后候选栏变短。 */
    internal fun clearHardwareShown() {
        hardwareNavigation.clearShown()
        hardwareNavigation.setBarExpanded(false)
        hardwareSelectionRevision.intValue++
    }

    /** 同步物理键盘悬浮候选卡的展开态，使第 2 行带编号候选的数字键选词与界面一致。 */
    internal fun setHardwareBarExpanded(expanded: Boolean) {
        if (hardwareNavigation.setBarExpanded(expanded)) {
            hardwareSelectionRevision.intValue++
        }
    }

    /** 工具条这一组按几个分（放得下的个数）；在组合里读，量完会重画。 */
    internal fun hardwareWindowStep(state: CandidateState, start: Int): Int = hardwareSelectionRevision.intValue.let {
        if (service.uiState.value.isCompact) hardwareNavigation.step(state, start) else HARDWARE_PAGE_SIZE
    }

    /** First engine-page index the physical-keyboard toolbar shows; read in composition, so window moves redraw it. */
    internal fun hardwareWindowStart(state: CandidateState): Int = hardwareSelectionRevision.intValue.let {
        if (service.uiState.value.isCompact) hardwareNavigation.windowStart(state) else 0
    }

    @Volatile private var pendingCandidateCommit: PendingCandidateCommit? = null
    internal val hasPendingCandidateCommit: Boolean get() = pendingCandidateCommit != null

    internal fun discardPendingCandidateCommit() {
        pendingCandidateCommit = null
        service.uiState.value = service.uiState.value.copy(rejectedCommitText = null)
    }

    internal fun retryRejectedCommit() {
        val pending = pendingCandidateCommit
        if (pending == null) {
            service.retryUncommittedVoiceFinal()
            return
        }
        val snapshot = pending.owner.targetSnapshot
        if (!service.inputReadiness.accepts(pending.owner.admission) ||
            service.uiState.value.inputSessionId != pending.owner.editor ||
            (snapshot != null && !service.isEditorTargetCurrent(snapshot))) {
            discardPendingCandidateCommit()
            return
        }
        pending.owner.runInline {
            postRimeJob {
                if (pendingCandidateCommit === pending) deliverCandidateCommit(pending)
            }
        }
    }

    internal fun cancelRejectedCommit() {
        val pending = pendingCandidateCommit
        if (pending == null) {
            service.cancelUncommittedVoiceFinal()
            return
        }
        if (!service.inputReadiness.accepts(pending.owner.admission) ||
            service.uiState.value.inputSessionId != pending.owner.editor) {
            discardPendingCandidateCommit()
            return
        }
        pending.owner.runInline {
            postRimeJob {
                if (pendingCandidateCommit !== pending) return@postRimeJob
                clearInputStateForKeys()
                withEditor { discardPendingCandidateCommit() }
            }
        }
    }

    private fun commandOwner(
        admission: Long,
        targetSnapshot: EditorTargetSnapshot? = null,
    ): InputCommandOwner {
        val editor = service.uiState.value.inputSessionId
        return InputCommandOwner(admission, editor, targetSnapshot) {
            if (!service.inputReadiness.accepts(admission) || service.uiState.value.inputSessionId != editor) {
                throw kotlinx.coroutines.CancellationException("Expired input command")
            }
        }
    }

    /** Called at the Main user-operation boundary, before work enters the input queue. */
    internal fun captureInputContext(): kotlin.coroutines.CoroutineContext {
        val inherited = InputCommandOwner.current.get()
        if (inherited != null) return inherited.context()
        check(android.os.Looper.myLooper() == android.os.Looper.getMainLooper())
        val admission = service.inputReadiness.ticket()
            ?: throw kotlinx.coroutines.CancellationException("Input is not ready")
        return commandOwner(admission, service.captureEditorTargetSnapshot()).context()
    }

    @Volatile private var englishCompletionPending: String? = null
    private val englishCompletionSequence = java.util.concurrent.atomic.AtomicLong()
    private var englishCacheSession = -1L
    private var englishCacheMode: Pair<String, Boolean>? = null
    private val englishCompletionCache = object : LinkedHashMap<String, com.kingzcheung.xime.association.EnglishSuggestionResult>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, com.kingzcheung.xime.association.EnglishSuggestionResult>?) = size > 8
    }
    /** 当前英文直输词前面紧挨着的词（首字母落下时读取一次，用于 Bigram 纠错重排，零逐键 IPC 开销）。 */
    @Volatile private var directEnglishPreviousWord: String? = null
    /** 当前英文直输词起手时紧贴在左侧/右侧的字符，用于独立 i -> I 与域名/邮箱/标识符边界保护。 */
    @Volatile private var directEnglishWordBoundaryBefore: Char? = null
    @Volatile private var directEnglishAfterCharAtStart: Char? = null
    @Volatile private var directEnglishExplicitLower: Boolean = false
    /** 当前待确认英文词对应的高置信度自动纠正候选（后台算好即缓存，供已高亮项直接命中）。 */
    @Volatile private var pendingEnglishAutoCorrection: Pair<String, com.kingzcheung.xime.association.SpellCorrectionCandidate>? = null
    /** 在途英文补全/纠错任务句柄。 */
    @Volatile private var englishInFlight: Pair<String, kotlinx.coroutines.CompletableDeferred<com.kingzcheung.xime.association.EnglishSuggestionResult?>>? = null
    /** 英文可选空格/标点自动纠正的退格撤销与跨会话拒绝记忆跟踪器。 */
    internal val englishAutoCorrectTracker = EnglishAutoCorrectTracker(EnglishAutoCorrect.createRejectStore(service))

    private fun englishAutoCorrectSessionToken(sessionId: Long): String = "s$sessionId"

    private fun canPersistAutoCorrectReject(): Boolean =
        !service.isSecretEditor() && !com.kingzcheung.xime.settings.IncognitoState.active

    private fun isStandaloneIAllowedHere(): Boolean =
        EnglishAutoCorrect.isBoundaryEligibleForWord(
            typed = "i",
            beforeChar = directEnglishWordBoundaryBefore,
            afterChar = directEnglishAfterCharAtStart,
            explicitLower = directEnglishExplicitLower,
        )

    private fun cachedEnglishCompletions(pending: String): com.kingzcheung.xime.association.EnglishSuggestionResult? {
        val session = service.uiState.value.inputSessionId
        val mode = service.uiState.value.let { it.currentSchemaId to it.isAsciiMode }
        if (englishCacheSession != session || englishCacheMode != mode) {
            englishCompletionCache.clear()
            pendingEnglishAutoCorrection = null
            englishInFlight = null
            englishCacheSession = session; englishCacheMode = mode
        }
        return englishCompletionCache[pending]
    }

    private fun replaceEnglishWordInEditor(prefix: String, replacement: String): Boolean {
        if (service.uiState.value.inputTarget.isInternal) return service.replaceBeforeCursor(prefix, replacement)
        return service.currentInputConnection?.commitEnglishCompletion(prefix, replacement) == true ||
            service.replaceBeforeCursor(prefix, replacement)
    }

    private fun isAutoCorrectContextEligible(
        pendingEnglish: String,
        candState: CandidateState,
        hardwareEvent: KeyEvent?,
        triggerPunctuation: String? = null,
    ): Boolean {
        if (pendingEnglish.isEmpty() || hardwareEvent != null) return false
        if (candState.glidedWord.isNotEmpty() || !candState.englishReplaceSupported) return false
        if (!EnglishAutoCorrect.isSpellCorrectionEnabled(service) || !EnglishAutoCorrect.isAutoCorrectEnabled(service)) {
            return false
        }
        if (service.isSecretEditor() || service.editorInputPolicy.field.scoped || service.isTerminalEditor()) return false
        if (!EnglishAutoCorrect.isEditorAutoCorrectEligible(service.currentInputEditorInfo)) return false
        val ui = service.uiState.value
        if (ui.inputTarget.isInternal) return false
        if (!EnglishAutoCorrect.isEligibleWord(pendingEnglish)) return false
        if (!EnglishAutoCorrect.isBoundaryEligibleForWord(
                typed = pendingEnglish,
                beforeChar = directEnglishWordBoundaryBefore,
                afterChar = directEnglishAfterCharAtStart,
                triggerPunctuation = triggerPunctuation,
                explicitLower = directEnglishExplicitLower,
            )
        ) return false
        return true
    }

    /**
     * 严格遵守「高亮 = 实际提交承诺」：
     * 仅当屏幕上已经明确高亮展示出自动纠正词（[CandidateState.hasActiveEnglishAutoCorrection]）时，
     * 按空格或合格标点才执行替换；若异步结果尚未落屏显示，本次保留原文，不再盲等替换。
     */
    private fun resolveEnglishAutoCorrection(
        pendingEnglish: String,
        candState: CandidateState,
        hardwareEvent: KeyEvent?,
        triggerPunctuation: String? = null,
    ): com.kingzcheung.xime.association.SpellCorrectionCandidate? {
        if (!candState.hasActiveEnglishAutoCorrection) return null
        val shownAutoWord = candState.englishAutoCorrectionWord ?: return null
        if (!isAutoCorrectContextEligible(pendingEnglish, candState, hardwareEvent, triggerPunctuation)) return null
        val candidate = pendingEnglishAutoCorrection
            ?.takeIf { it.first == pendingEnglish && it.second.word == shownAutoWord }
            ?.second
            ?: com.kingzcheung.xime.association.SpellCorrectionCandidate(
                word = shownAutoWord,
                canonical = shownAutoWord.lowercase(),
                editCost = 0.5f,
                totalScore = 0.5f,
                rank = 100,
            )
        return englishAutoCorrectTracker.canAutoCorrect(pendingEnglish, candidate, isEligibleContext = true)
    }

    /**
     * 确定性必大写词（独立代词 `i -> I`、星期、无歧义月份、语言/国籍、常见平台专名）：
     * 不绑死在默认关闭的拼写自动纠正开关下；仍复用安全边界守卫与退格撤销拒绝记忆。
     */
    private fun resolveDeterministicCapitalization(
        pendingEnglish: String,
        candState: CandidateState,
        hardwareEvent: KeyEvent?,
        triggerPunctuation: String? = null,
    ): com.kingzcheung.xime.association.SpellCorrectionCandidate? {
        if (pendingEnglish.isEmpty() || hardwareEvent != null) return null
        if (candState.glidedWord.isNotEmpty() || !candState.englishReplaceSupported) return null
        if (pendingEnglish != pendingEnglish.lowercase()) return null
        val canonical = com.kingzcheung.xime.glide.EnglishCapitalization.canonical(pendingEnglish) ?: return null
        if (canonical == pendingEnglish) return null
        if (service.isSecretEditor() || service.editorInputPolicy.field.scoped || service.isTerminalEditor()) return null
        if (!EnglishAutoCorrect.isEditorDeterministicCapEligible(service.currentInputEditorInfo)) return null
        if (service.uiState.value.inputTarget.isInternal) return null
        if (!EnglishAutoCorrect.isBoundaryEligibleForWord(
                typed = pendingEnglish,
                beforeChar = directEnglishWordBoundaryBefore,
                afterChar = directEnglishAfterCharAtStart,
                triggerPunctuation = triggerPunctuation,
                explicitLower = directEnglishExplicitLower,
            )) return null
        val candidate = com.kingzcheung.xime.association.SpellCorrectionCandidate(
            word = canonical,
            canonical = pendingEnglish,
            editCost = 0f,
            totalScore = 0f,
            rank = 0,
        )
        return englishAutoCorrectTracker.canAutoCorrect(pendingEnglish, candidate, isEligibleContext = true)
    }

    /** 英文（西、德、法、意…）打了一个字母或撇号后，按整个词要补全与纠错建议。 */
    internal fun requestEnglishCompletions(next: CandidateState) {
        val sequence = englishCompletionSequence.incrementAndGet()
        if (service.isSecretEditor() || !next.englishReplaceSupported) {
            englishCompletionPending = null
            pendingEnglishAutoCorrection = null
            englishInFlight = null
            val current = service.candidateState.value
            if ((current.englishFirstCompletionPending || current.englishCompletionUpdating) && current.pendingEnglishText == next.pendingEnglishText)
                service.candidateState.value = current.copy(
                    englishFirstCompletionPending = false,
                    englishCompletionUpdating = false,
                    englishAutoCorrectionWord = null,
                    englishCorrectionWords = emptySet(),
                    englishPins = emptyList(),
                )
            return
        }
        val pending = next.pendingEnglishText
        val session = service.uiState.value.inputSessionId
        val activeSchema = service.uiState.value.currentSchemaId
        val neighborMap = letterNeighbors.let { if (it.first == activeSchema) it.second else "" }
            .ifEmpty { com.kingzcheung.xime.keyboard.standardQwertyLetterNeighbors() }
            .takeIf { it.isNotEmpty() }
        val prevWord = directEnglishPreviousWord
        val standaloneIOk = isStandaloneIAllowedHere()
        val autoCappedWord = directEnglishAutoCapped
        val deferred = kotlinx.coroutines.CompletableDeferred<com.kingzcheung.xime.association.EnglishSuggestionResult?>()
        englishCompletionPending = pending
        englishInFlight = pending to deferred
        service.serviceScope.launch {
            val result = try {
                service.predictionManager.getEnglishSuggestions(
                    text = pending,
                    neighborMapEncoded = neighborMap,
                    previousWord = prevWord,
                    standaloneIAllowed = standaloneIOk,
                    sentenceStartAutoCapped = autoCappedWord,
                ).also { deferred.complete(it) }
            } catch (_: Throwable) {
                com.kingzcheung.xime.association.EnglishSuggestionResult(emptyList())
            } finally {
                if (!deferred.isCompleted) deferred.complete(null)
            }
            val words = result.words
            withContext(Dispatchers.Main) {
                val current = service.candidateState.value
                if (englishCompletionSequence.get() == sequence && current.pendingEnglishText == pending && service.uiState.value.inputSessionId == session && service.uiState.value.let {
                        it.isAsciiMode || it.inputProfile.typesLettersDirectly }) {
                    if (englishCompletionPending == pending) englishCompletionPending = null
                    cachedEnglishCompletions(pending)
                    englishCompletionCache[pending] = result
                    pendingEnglishAutoCorrection = result.autoCorrection?.let { pending to it }
                    val autoWord = if (isAutoCorrectContextEligible(pending, current, hardwareEvent = null)) {
                        englishAutoCorrectTracker.canAutoCorrect(pending, result.autoCorrection, isEligibleContext = true)?.word
                    } else null
                    service.candidateState.value = current.copy(
                        associationCandidates = words,
                        englishAutoCorrectionWord = autoWord,
                        englishCorrectionWords = result.correctionWords,
                        englishPins = result.pins,
                        englishFirstCompletionPending = false,
                        englishCompletionUpdating = false,
                    )
                }
            }
        }
    }

    /** 正在候选栏里的英文下一词（#101）；选词时据此认出是它，选了或换了内容就作废。只在主线程读写。 */
    private var englishNextWordList: List<String>? = null
    private var englishNextWordAnchor: String? = null

    internal fun clearEnglishNextWords() {
        englishNextWordList = null
        englishNextWordAnchor = null
    }

    internal fun matchesEnglishNextWordAnchor(before: String?): Boolean {
        val list = englishNextWordList ?: return false
        val anchor = englishNextWordAnchor ?: return false
        return list == service.candidateState.value.associationCandidates && before?.endsWith(anchor) == true
    }

    private fun canRequestEnglishNextWords(word: String): Boolean {
        if (!EnglishNextWords.isEnabled(service) || service.isSecretEditor()) return false
        val ui = service.uiState.value
        val english = ui.isAsciiMode || ui.inputProfile.typesLettersDirectly &&
            ui.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.ENGLISH
        if (!english || ui.inputTarget.isInternal || service.editorInputPolicy.field.scoped) return false
        return EnglishNextWords.key(word) != null
    }

    /**
     * #101 英文下一词（默认关）：英文打完 [word] 后光标前是「词 + 空格」时，候选栏给出常跟在后面的词。
     * 只管英文（直接上屏的英文、中文键盘切的英文），别的拉丁语言没有双词表；密码、网址邮箱框、面板里的输入框不出。
     * 查表在后台；查完光标前已不是「词 + 空格」、已经在打别的或候选栏有别的东西时不出。
     */
    private fun requestEnglishNextWords(word: String) {
        if (!canRequestEnglishNextWords(word)) {
            if (service.candidateState.value.englishNextWordsPending) {
                service.candidateState.value = service.candidateState.value.copy(englishNextWordsPending = false)
            }
            return
        }
        val ui = service.uiState.value
        val session = ui.inputSessionId
        val context = runCatching { captureInputContext() }.getOrNull() ?: run {
            if (service.candidateState.value.englishNextWordsPending) {
                service.candidateState.value = service.candidateState.value.copy(englishNextWordsPending = false)
            }
            return
        }
        service.serviceScope.launch(context) {
            val words = withContext(Dispatchers.IO) {
                runCatching { EnglishNextWords.predict(service, word) }.getOrDefault(emptyList())
            }
            withEditor {
                val current = service.candidateState.value
                val uiNow = service.uiState.value
                val stillEnglish = uiNow.isAsciiMode || (uiNow.inputProfile.typesLettersDirectly &&
                    uiNow.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.ENGLISH)
                if (words.isEmpty() || !stillEnglish || uiNow.inputSessionId != session || current.pendingEnglishText.isNotEmpty() ||
                    current.isComposing || current.associationCandidates.isNotEmpty() || current.isShowingRecentClipboard) {
                    if (current.englishNextWordsPending) {
                        service.candidateState.value = current.copy(englishNextWordsPending = false)
                    }
                    return@withEditor
                }
                val before = runCatching { service.currentInputConnection?.getTextBeforeCursor(word.length + 1, 0)?.toString() }.getOrNull()
                if (before != "$word ") {
                    if (current.englishNextWordsPending) {
                        service.candidateState.value = current.copy(englishNextWordsPending = false)
                    }
                    return@withEditor
                }
                englishNextWordList = words
                englishNextWordAnchor = "$word "
                service.candidateState.value = current.copy(
                    associationCandidates = words,
                    englishNextWordsPending = false,
                )
            }
        }
    }

    /**
     * 打单词时的撇号（Shift 键分词、逗号键分词、角标、长按都走这里）：光标前是正在打的词时，' 像字母一样上屏并接进这个词，
     * 补全接着按 what'、l'e 找（what's、l'eau）。没在打词、或不是用撇号的语言时返回 false，照旧当标点。
     */
    internal suspend fun commitWordApostrophe(mark: String = WORD_APOSTROPHE): Boolean {
        val next = withEditor {
            val state = service.uiState.value
            if (!state.isAsciiMode && !state.inputProfile.typesLettersDirectly) return@withEditor null
            val language = if (state.isAsciiMode) com.kingzcheung.xime.settings.InputLanguage.ENGLISH else state.inputProfile.language
            val current = service.candidateState.value
            if (!markJoinsWord(mark, language, current.pendingEnglishText)) return@withEditor null
            service.predictionManager.invalidatePendingPredictions()
            val committed = commitEnglishLetter(current, mark, false, service::supportsEnglishCandidateReplace,
                completionOn = SettingsPreferences.isSmartPredictionEnabled(service)) {
                service.commitTextAndPredict(it, isPaste = false, allowPrediction = false).accepted
            }
            if (committed != null) {
                englishCompletionSequence.incrementAndGet()
                englishCompletionPending = committed.pendingEnglishText.takeIf { committed.englishReplaceSupported && !service.isSecretEditor() }
                service.candidateState.value = committed
            }
            // 编辑框没收下也算处理过了，不再当标点补打一次。
            committed ?: current
        } ?: return false
        if (next.pendingEnglishText.endsWith(mark)) requestEnglishCompletions(next)
        return true
    }

    private suspend fun <T> withEditor(block: suspend CoroutineScope.() -> T): T =
        withContext(Dispatchers.Main) {
            InputCommandOwner.requireOwner().requireCurrent(service.inputReadiness, service.uiState.value.inputSessionId)
            block()
        }

    private suspend fun withEditorForTarget(
        snapshot: EditorTargetSnapshot,
        block: suspend CoroutineScope.() -> Unit,
    ) = withEditor {
        if (!service.isEditorTargetCurrent(snapshot)) return@withEditor
        block()
    }

    private fun clearCandidateStateAfterInternalCommit() {
        service.candidateState.value = service.candidateState.value.copy(
            inputText = "",
            preeditText = "",
            pendingEnglishText = "",
            candidates = emptyList(),
            candidateComments = emptyList(),
            associationCandidates = emptyList(),
            favoriteMatches = emptyList(),
            isComposing = false,
            candidateActions = emptyList(),
        )
    }

    private fun publishUi(block: suspend () -> Unit) {
        val owner = InputCommandOwner.requireOwner()
        service.uiEventChannel.trySend {
            if (service.inputReadiness.accepts(owner.admission) && service.uiState.value.inputSessionId == owner.editor) {
                KeyLatencyProbe.handed()
                withContext(owner.context()) { block() }
                KeyLatencyProbe.applied()
            }
        }
    }

    /**
     * 候选词变换（hotPath 插件能力）+ 发送 UI 更新。
     * 必须在 key-processing 线程调用：同步等插件至多 15ms；
     * 超时/失败/插件不干预（null）均回退原始候选（actions 为空 = 纯引擎语义）。
     */
    private fun sendTransformedResult(
        result: com.kingzcheung.xime.rime.RimeProcessResult,
        clearPreviousAssociation: Boolean = false,
        afterUpdate: (suspend () -> Unit)? = null,
    ) {
        if (glideBatch.get() == true) return
        // 日语罗马音的显示归一化收口在 updateUIWithResult（刷新路径同样生效），此处不再单独加工
        val transformed = service.candidateTransform.transformFor(result)
        val state = service.uiState.value
        val caretSnapshot = if (!result.isAsciiMode && result.inputText.isNotEmpty() &&
            service.hasInlinePinyinCaretInside() && com.kingzcheung.xime.rime.PinyinEditBuffer.supports(state.currentSchemaId))
            service.rimeEngine.readPinyinEditSnapshot() else null
        KeyLatencyProbe.posted(result.inputText.length)
        publishUi {
            if (!service.rimeEngine.isCandidateRevisionCurrent(result.engineRevision)) return@publishUi
            if (clearPreviousAssociation) service.candidateState.value = service.candidateState.value.copy(associationCandidates = emptyList())
            val spanStart = if (caretSnapshot != null) service.resolveInlineCompositionSpanStart() else null
            val batchIc = if (caretSnapshot != null && spanStart != null) service.currentInputConnection else null
            var placedInBatch = false
            batchIc?.beginBatchEdit()
            try {
                service.sessionController.updateUIWithResult(
                    transformed?.let { result.copy(candidates = it.candidates.toTypedArray()) } ?: result,
                    transformed?.actions ?: emptyList()
                )
                if (caretSnapshot != null && spanStart != null) {
                    placedInBatch = service.showInlinePinyinCaret(caretSnapshot, state.inputSessionId, state.currentSchemaId, spanStart)
                }
            } finally {
                batchIc?.endBatchEdit()
            }
            if (caretSnapshot != null && !placedInBatch) {
                service.showInlinePinyinCaret(caretSnapshot, state.inputSessionId, state.currentSchemaId)
            }
            if (afterUpdate != null) afterUpdate()
        }
    }

    /** 英文选词后自动补的空格（默认关），只管紧接着的一个键，见 [EnglishAutoSpace]。 */
    internal val englishAutoSpace = EnglishAutoSpace()

    /**
     * 紧跟自动空格的键：空格不再多打，句末标点放到空格前面，右括号去掉空格；返回 true 表示这个键已处理完。
     * 其他键、或光标前已不是刚上屏的“词+空格”时返回 false，键照常处理、空格保留。
     */
    internal suspend fun consumeEnglishAutoSpace(key: String): Boolean {
        if (EnglishAutoSpace.isNeutral(key)) return false
        val armed = englishAutoSpace.take() ?: return false
        val replacement = EnglishAutoSpace.replacementFor(key) ?: return false
        return withEditor {
            if (service.uiState.value.inputTarget.isInternal) return@withEditor false
            val ic = service.currentInputConnection ?: return@withEditor false
            if (!ic.getSelectedText(0).isNullOrEmpty()) return@withEditor false
            val before = runCatching { ic.getTextBeforeCursor(armed.length, 0)?.toString() }.getOrNull()
            if (before != armed) return@withEditor false
            if (replacement.isEmpty()) return@withEditor true
            ic.beginBatchEdit()
            try {
                if (!ic.deleteSurroundingText(1, 0)) return@withEditor false
                // 宿主不收标点就把空格放回去，什么都不丢。
                if (!service.commitTextAndPredict(replacement, isPaste = false, allowPrediction = false).accepted) ic.commitText(" ", 1)
                // 开着「标点后自动加空格」时，换到标点后面的空格同样只管下一个键：连打 ... ?! 空格一直留在最后。
                else if (replacement.length == 2 && replacement[1] == ' ' && englishPunctuationSpaceEnabled())
                    englishAutoSpace.arm(replacement.substring(0, 1))
            } finally {
                ic.endBatchEdit()
            }
            service.candidateState.value = service.candidateState.value.copy(
                pendingEnglishText = "", associationCandidates = emptyList())
            true
        }
    }

    private fun englishPunctuationSpaceEnabled(): Boolean =
        SettingsPreferences.getPrefsPublic(service).getBoolean(EnglishAutoSpace.PUNCTUATION_PREF_KEY, true)

    /**
     * 英文标点后自动加空格（默认关）：英文、西班牙语屏幕键盘在字母后面打 , . ? ! : ; 时上屏“标点+空格”，
     * 补的空格按 [EnglishAutoSpace] 的规则只管下一个键。返回 true 表示已上屏；
     * 中文、日文、实体键盘、数字键盘、网址/邮箱/密码/数字框、终端、有选区或在组字时都返回 false，照常处理。
     */
    internal suspend fun commitEnglishPunctuationSpace(key: String): Boolean {
        if (key.length != 1 || !englishPunctuationSpaceEnabled()) return false
        val preCandidates = service.candidateState.value
        val preAutoFix = if (preCandidates.pendingEnglishText.isNotEmpty()) {
            (if (EnglishAutoCorrect.isAutoCorrectPunctuation(key)) {
                resolveEnglishAutoCorrection(preCandidates.pendingEnglishText, preCandidates, hardwareEvent = null, triggerPunctuation = key)
            } else null) ?: resolveDeterministicCapitalization(preCandidates.pendingEnglishText, preCandidates, hardwareEvent = null, triggerPunctuation = key)
        } else null
        return withEditor {
            val ui = service.uiState.value
            if (ui.inputTarget.isInternal || !(ui.isAsciiMode || ui.inputProfile.typesLettersDirectly ||
                    typesEnglishWords(ui.inputProfile, ui.isAsciiMode))) return@withEditor false
            if (service.editorInputPolicy.field.scoped || service.isSecretEditor() || service.isTerminalEditor()) return@withEditor false
            if (service.keyboardViewModel.keyboardState.value is KeyboardLayoutState.Number) return@withEditor false
            val candidates = service.candidateState.value
            if (candidates.isComposing || candidates.inputText.isNotEmpty() || service.t9PartialSegments.isNotEmpty()) return@withEditor false
            val ic = service.currentInputConnection ?: return@withEditor false
            if (!ic.getSelectedText(0).isNullOrEmpty()) return@withEditor false
            val before = runCatching { ic.getTextBeforeCursor(1, 0) }.getOrNull()
            val after = runCatching { ic.getTextAfterCursor(1, 0) }.getOrNull()
            if (!EnglishAutoSpace.spacesAfterPunctuation(key, before, after)) return@withEditor false
            val finishedWord = candidates.pendingEnglishText
            val wasAutoCapped = directEnglishAutoCapped
            val wasGlided = candidates.glidedWord.isNotEmpty()
            val autoFix = preAutoFix?.takeIf { finishedWord == preCandidates.pendingEnglishText }
            val autoReplaced = autoFix != null && replaceEnglishWordInEditor(finishedWord, "${autoFix.word}$key ")
            if (!autoReplaced) {
                if (!service.commitTextAndPredict("$key ", isPaste = false, allowPrediction = false).accepted) return@withEditor false
            }
            englishAutoCapSuppression.clear()
            directEnglishAutoCapped = false
            pendingEnglishAutoCorrection = null
            englishInFlight = null
            englishAutoCorrectTracker.finishUndoneTracking()
            service.candidateState.value = service.candidateState.value.copy(
                pendingEnglishText = "",
                associationCandidates = emptyList(),
                glidedWord = "",
                englishCompletionUpdating = false,
                englishAutoCorrectionWord = null,
                englishCorrectionWords = emptySet(),
            )
            syncEnglishAutoShift(justCommitted = "$key ")
            englishAutoSpace.arm(key)
            if (autoReplaced && autoFix != null) {
                val rimeDir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(service)
                service.serviceScope.launch(Dispatchers.IO) {
                    runCatching { com.kingzcheung.xime.settings.EnglishWordMemory.discardObserved(rimeDir, finishedWord) }
                }
                englishAutoCorrectTracker.armUndo(
                    AutoCorrectUndoState(
                        originalTyped = finishedWord,
                        correctedWord = autoFix.word,
                        committedText = "${autoFix.word}$key ",
                        sessionId = ui.inputSessionId,
                        wasAutoCapped = wasAutoCapped,
                    )
                )
            } else if (!wasGlided && autoFix == null) {
                recordFinishedDirectEnglishWord(finishedWord, wasAutoCapped, picked = false)
            }
            true
        }
    }

    /** 紧挨着的上一笔英文滑行（候选、大小写），连着划时连同它一起选；屏上不再紧跟它就作废。 */
    private var lastGlide: com.kingzcheung.xime.glide.PreviousGlide? = null
    /** 上一笔英文滑行实际写入编辑器的文本（含自动补的前导空格），供紧随其后的首按退格整词删除。 */
    private var lastGlideInsertedText: String = ""

    /** 英文单词方案这一轮组字的首字母是「首字母大写」自动打成大写的（回车记词时还原，见 [spellingWithoutAutoCap]）。按键线程读写。 */
    private var wordsAutoCapped = false

    /** 英文直输模式下当前词首字母是否由「句首自动大写」触发（自动大写时还原为小写记词，手按 Shift 保留大写）。 */
    private var directEnglishAutoCapped = false

    /** 英文单词方案选词后自动加空格（同「选词后自动加空格」开关，默认关，#311）：只在应用的输入框里、只跟在词后面。 */
    private fun wordsAutoSpaceAfter(text: String): Boolean {
        val ui = service.uiState.value
        return typesEnglishWords(ui.inputProfile, ui.isAsciiMode) && !ui.inputTarget.isInternal && takesWordsAutoSpace(text) &&
            SettingsPreferences.getPrefsPublic(service).getBoolean(EnglishAutoSpace.PREF_KEY, true)
    }

    private fun shouldLearnDirectEnglish(): Boolean {
        val ui = service.uiState.value
        return ui.isAsciiMode && !ui.inputTarget.isInternal &&
            !com.kingzcheung.xime.settings.IncognitoState.active && !service.isSecretEditor()
    }

    private fun recordFinishedDirectEnglishWord(rawWord: String, wasAutoCapped: Boolean, picked: Boolean = false) {
        if (rawWord.isEmpty() || !shouldLearnDirectEnglish()) return
        val word = if (wasAutoCapped) spellingWithoutAutoCap(rawWord) else rawWord
        if (!com.kingzcheung.xime.settings.EnglishWordMemory.isObservable(word)) return
        service.predictionManager.recordDirectEnglishWord(word, picked)
    }

    /** 英文句首自动大写删后/手动取消压制状态（方案 A）。 */
    internal val englishAutoCapSuppression = EnglishAutoCapSuppression()

    private fun readCaretContextForAutoCap(): Triple<String, String, Int?>? {
        val ic = service.editorConnection() ?: return null
        val host = (ic as? TrackedInputConnection)?.base ?: ic
        val window = runCatching { host.readSurroundingWindow(32, 16, 0) }.getOrNull()
        if (window != null && window.selectionStart == window.selectionEnd) {
            val end = window.selectionEnd.coerceIn(0, window.text.length)
            val before = window.text.subSequence(0, end).toString()
            val after = window.text.subSequence(end, window.text.length).toString()
            val sel = if (window.startOffset >= 0) window.startOffset + end else null
            return Triple(before, after, sel)
        }
        val before = runCatching { ic.getTextBeforeCursor(32, 0)?.toString() }.getOrNull() ?: return null
        val after = runCatching { ic.getTextAfterCursor(16, 0)?.toString() }.getOrNull().orEmpty()
        return Triple(before, after, null)
    }

    /** 「首字母大写」：英文和西、德、法、意、俄语键盘都按这一个开关（日语英数、密码、终端等除外）。 */
    private fun capitalizeEnglishHere(): Boolean {
        val state = service.uiState.value
        if (englishAutoCapSuppression.isSuppressed(state.inputSessionId)) return false
        if (state.inputTarget.isInternal || service.editorInputPolicy.field.scoped || service.isSecretEditor() ||
            service.isTerminalEditor()) return false
        return englishSentenceStart(service, service.editorConnection(),
            wordStart = service.candidateState.value.pendingEnglishText.isEmpty())
    }

    /** 方案 A 视觉同步：让英文/拉丁字母键盘的 Shift 键和键帽与句首自动大写状态实时保持一致，同时在进入英文态时后台预热 Trie。主线程调用。 */
    internal fun syncEnglishAutoShift(justCommitted: String? = null) {
        val ui = service.uiState.value
        val activeEnglish = ui.isAsciiMode || ui.inputProfile.typesLettersDirectly ||
            typesEnglishWords(ui.inputProfile, ui.isAsciiMode)
        if (activeEnglish && !ui.inputTarget.isInternal && !service.isSecretEditor()) {
            com.kingzcheung.xime.association.AssociationService.warmupAsync(service)
        }
        if (!SettingsPreferences.getPrefsPublic(service).getBoolean(ENGLISH_SENTENCE_CAPS, true)) {
            service.keyboardViewModel.applyAutoShift(false)
            return
        }
        val cand = service.candidateState.value
        if (!activeEnglish || service.hasHardwareKeyboard || ui.inputTarget.isInternal ||
            service.editorInputPolicy.field.scoped || service.isSecretEditor() || service.isTerminalEditor() ||
            cand.pendingEnglishText.isNotEmpty() || cand.isComposing || cand.inputText.isNotEmpty()) {
            service.keyboardViewModel.applyAutoShift(false)
            return
        }
        // 快速连点中英键或后续按键仍在排队时，暂不抢先点亮自动 Shift，等队列落定后再同步，避免闪白。
        if (service.inputCommands.hasQueuedCommands && justCommitted == null) return
        val committedStartsSentence = justCommitted != null && (
            justCommitted.endsWith("\n") ||
                (justCommitted.length >= 2 && justCommitted.last() == ' ' && justCommitted[justCommitted.length - 2] in ".?!")
            )
        val shouldShift = if (committedStartsSentence && !englishAutoCapSuppression.isSuppressed(ui.inputSessionId)) {
            true
        } else {
            capitalizeEnglishHere()
        }
        service.keyboardViewModel.applyAutoShift(shouldShift)
    }

    /** 用户手动点掉自动点亮的 Shift：在当前位置压制句首自动大写。主线程调用。 */
    internal fun suppressEnglishAutoCapAtCaret() {
        val sessionId = service.uiState.value.inputSessionId
        val ctx = readCaretContextForAutoCap()
        englishAutoCapSuppression.suppress(
            sessionId = sessionId,
            beforeContext = ctx?.first.orEmpty(),
            afterContext = ctx?.second.orEmpty(),
            selectionStart = ctx?.third,
        )
        service.keyboardViewModel.applyAutoShift(false)
    }

    /** 删掉句首大写字母时压制该位自动大写并立即回落键盘小写视觉。主线程调用。 */
    private fun suppressEnglishAutoCapAfterDelete(preBefore: String, preAfter: String, preSelStart: Int?) {
        val postBefore = preBefore.dropLastCharacter()
        val removedLen = preBefore.length - postBefore.length
        val postSel = preSelStart?.let { (it - removedLen).coerceAtLeast(0) }
        englishAutoCapSuppression.suppressAfterDelete(
            sessionId = service.uiState.value.inputSessionId,
            preDeleteBefore = preBefore,
            postDeleteBefore = postBefore,
            afterContext = preAfter,
            postSelectionStart = postSel,
        )
        service.keyboardViewModel.applyAutoShift(false)
    }

    /** 宿主选区更新回报：仅在光标真正移动或文本变化时解除压制，并同步键盘视觉 Shift。主线程调用。 */
    internal fun onEditorSelectionUpdatedForAutoCap(newSelStart: Int, newSelEnd: Int) {
        val sessionId = service.uiState.value.inputSessionId
        if (englishAutoCapSuppression.isSuppressed(sessionId)) {
            val ic = service.editorConnection()
            val before = runCatching { ic?.getTextBeforeCursor(32, 0)?.toString() }.getOrNull()
            val after = runCatching { ic?.getTextAfterCursor(16, 0)?.toString() }.getOrNull()
            englishAutoCapSuppression.onSelectionUpdate(sessionId, newSelStart, newSelEnd, before, after)
        }
        syncEnglishAutoShift()
    }

    private fun glideCase(case: (String) -> String, start: Boolean): (String) -> String =
        if (start) { word ->
            val cased = case(word)
            if (cased.length > 1 && cased.all { it.isUpperCase() }) cased
            else cased.replaceFirstChar(Char::uppercaseChar)
        } else case

    /**
     * 英文滑行整词上屏：与逐字母英文输入同一提交边界。前面紧挨文字时补空格；
     * 按光标前的词选这一笔的词，紧挨着上一笔滑行时前后两个词一起选，必要时先改掉上一个词（I'm done）。
     * 上屏后记为当前英文词，其余候选沿用英文候选的回删替换；整对候选连上一个词一起替换。
     */
    internal fun commitGlideWord(candidates: List<com.kingzcheung.xime.glide.GlideCandidate>, case: (String) -> String) {
        val previewToken = service.heldEnglishGlidePreview()
        if (candidates.isEmpty() || hasPendingCandidateCommit) {
            if (hasPendingCandidateCommit) service.noteInputDropped("glide_word_pending_commit")
            previewToken?.let { service.finishGlidePreview(it, false) }
            return
        }
        postRimeJob {
            withEditor {
                val connection = service.editorConnection()
                val batched = previewToken != null && runCatching { connection?.beginBatchEdit() == true }.getOrDefault(false)
                var keepPreviewOnFinish = false
                try {
                if (!service.uiState.value.isAsciiMode) return@withEditor
                service.predictionManager.invalidatePendingPredictions()
                val state = service.candidateState.value
                val held = previewToken?.takeIf { service.isGlidePreviewHeld(it) }
                val sentenceStart = service.glideEnglishPreview.value?.sentenceStart
                val previewContext = if (held != null && sentenceStart != null)
                    service.glideInputPreview.textBeforePreview(64) else null
                if (previewContext == null) held?.let { service.clearHeldEnglishGlideInput(it) }
                val textBefore = previewContext ?: service.editorConnection()?.getTextBeforeCursor(64, 0)?.toString().orEmpty()
                val replaceSupported = service.supportsEnglishCandidateReplace()
                val previous = previousGlide(state, textBefore, replaceSupported)
                // 点按了独立 `i` 或必大写词（如 `english`）后立刻滑行下一词时，滑行本身构成词边界，
                // 优先把「旧前缀 + 预览」一次性原子替换成「大写词 + 新滑行词」，避免光标回跳闪动。
                val preCapFix = if (previous == null) {
                    resolveDeterministicCapitalization(state.pendingEnglishText, state, hardwareEvent = null)
                } else null
                var effectivePreviewContext = previewContext
                var effectiveTextBefore = if (preCapFix != null && textBefore.endsWith(state.pendingEnglishText)) {
                    textBefore.dropLast(state.pendingEnglishText.length) + preCapFix.word
                } else textBefore
                val wordCase = glideCase(case, previous == null && (if (effectivePreviewContext != null) sentenceStart == true else capitalizeEnglishHere()))
                fun planFor(previous: com.kingzcheung.xime.glide.PreviousGlide?) = com.kingzcheung.xime.glide.planGlideCommit(
                    candidates, wordCase, previous,
                    com.kingzcheung.xime.glide.glideContextWord(if (previous != null) effectiveTextBefore.dropLast(previous.text.length) else effectiveTextBefore),
                    com.kingzcheung.xime.glide.GlideLexicon.loadedBigrams(), com.kingzcheung.xime.glide.GlideLexicon.loadedContractions(),
                    com.kingzcheung.xime.glide.GlideLexicon::extraEnglishCost, com.kingzcheung.xime.glide.GlideLexicon::displayEnglishWord)
                var plan = planFor(previous)
                // Replacing an earlier word requires the temporary composition to be
                // removed first; the ordinary case can commit straight over it.
                val commitOverPreview = effectivePreviewContext != null && plan.replacePrevious == null
                if (effectivePreviewContext != null && !commitOverPreview) held?.let { service.clearHeldEnglishGlideInput(it) }
                val head = if (previous == null) null else plan.replacePrevious?.let { replacement ->
                    if (service.replaceBeforeCursor(previous.text, replacement)) replacement else null
                } ?: previous?.text
                // 换上一个词没成功（宿主拒绝）就只选这一笔，不留整对候选。
                if (previous != null && plan.replacePrevious != null && head == previous.text) plan = planFor(null)
                val word = plan.word
                val text: String
                if (preCapFix != null) {
                    val plannedText = com.kingzcheung.xime.glide.glideCommitText(word, preCapFix.word.lastOrNull())
                    val combined = preCapFix.word + plannedText
                    val atomicCommitted = if (commitOverPreview) {
                        service.glideInputPreview.commitReplacingPrefix(state.pendingEnglishText, combined).also { ok ->
                            if (ok) keepPreviewOnFinish = true
                        }
                    } else {
                        replaceEnglishWordInEditor(state.pendingEnglishText, combined)
                    }
                    if (atomicCommitted) {
                        service.noteAtomicGlideCommit(plannedText)
                        text = plannedText
                    } else {
                        if (effectivePreviewContext != null) {
                            held?.let { service.clearHeldEnglishGlideInput(it) }
                            effectivePreviewContext = null
                        }
                        if (replaceEnglishWordInEditor(state.pendingEnglishText, preCapFix.word)) {
                            effectiveTextBefore = service.editorConnection()?.getTextBeforeCursor(64, 0)?.toString().orEmpty()
                        }
                        val before = service.editorConnection()?.getTextBeforeCursor(1, 0)?.lastOrNull()
                        text = com.kingzcheung.xime.glide.glideCommitText(word, before)
                        if (!service.commitTextAndPredict(text, isPaste = false, allowPrediction = false).accepted) return@withEditor
                    }
                } else {
                    val before = if (commitOverPreview) effectiveTextBefore.lastOrNull()
                        else service.editorConnection()?.getTextBeforeCursor(1, 0)?.lastOrNull()
                    text = com.kingzcheung.xime.glide.glideCommitText(word, before)
                    if (!service.commitTextAndPredict(text, isPaste = false, allowPrediction = false).accepted) return@withEditor
                }
                lastGlide = com.kingzcheung.xime.glide.PreviousGlide(word, candidates.take(com.kingzcheung.xime.glide.PAIR_TOP), wordCase)
                lastGlideInsertedText = text
                pendingEnglishAutoCorrection = null
                service.candidateState.value = state.copy(
                    inputText = "", preeditText = "", isComposing = false,
                    candidates = emptyList(), candidateComments = emptyList(), candidateActions = emptyList(),
                    pendingEnglishText = if (plan.pair && head != null) head + text else word, glidedWord = word,
                    associationCandidates = if (service.isSecretEditor()) emptyList() else plan.alternatives,
                    // 滑行是整词输入，像英文单词方案一样照常给候选，不看「智能联想」。
                    englishReplaceSupported = replaceSupported, englishCompletionOff = false,
                    englishAutoCorrectionWord = null,
                    englishCorrectionWords = emptySet(),
                    englishPins = emptyList(),
                    hasNextPage = false, hasPrevPage = false, isShowingRecentClipboard = false,
                )
                } finally {
                    previewToken?.let { service.finishGlidePreview(it, keepPreviewOnFinish) }
                    if (batched) runCatching { connection?.endBatchEdit() }
                }
            }
        }
    }

    /** 紧挨着光标的上一笔滑行；屏上已经不紧跟它（或宿主不能回改）时为空。 */
    private fun previousGlide(state: CandidateState, textBefore: String, replaceSupported: Boolean) = lastGlide?.takeIf {
        replaceSupported && state.glidedWord.isNotEmpty() && it.text == state.glidedWord &&
            state.pendingEnglishText.endsWith(state.glidedWord) && textBefore.endsWith(state.glidedWord)
    }

    /**
     * 英文滑行实时预览：手指还没抬起时，按和 [commitGlideWord] 同一套上下文规则算出“现在抬手会上屏什么”。
     * 一笔滑行只在开头读一次光标前的文字，返回的函数不再碰输入框，可在后台线程调用。
     */
    internal fun glidePreviewer(): ((List<com.kingzcheung.xime.glide.GlideCandidate>, (String) -> String) -> com.kingzcheung.xime.ui.keyboard.GlideEnglishPreview)? {
        if (!service.uiState.value.isAsciiMode) return null
        val state = service.candidateState.value
        val textBefore = runCatching { service.editorConnection()?.getTextBeforeCursor(64, 0)?.toString() }.getOrNull().orEmpty()
        val previous = previousGlide(state, textBefore, service.supportsEnglishCandidateReplace())
        val before = com.kingzcheung.xime.glide.glideContextWord(if (previous != null) textBefore.dropLast(previous.text.length) else textBefore)
        val sentenceStart = previous == null && capitalizeEnglishHere()
        return { candidates, case ->
            val plan = com.kingzcheung.xime.glide.planGlideCommit(candidates, glideCase(case, sentenceStart), previous, before,
                com.kingzcheung.xime.glide.GlideLexicon.loadedBigrams(), com.kingzcheung.xime.glide.GlideLexicon.loadedContractions(),
                com.kingzcheung.xime.glide.GlideLexicon::extraEnglishCost, com.kingzcheung.xime.glide.GlideLexicon::displayEnglishWord)
            com.kingzcheung.xime.ui.keyboard.GlideEnglishPreview(
                if (plan.replacePrevious != null) plan.preview
                else com.kingzcheung.xime.glide.glideCommitText(plan.word, textBefore.lastOrNull()),
                listOf(plan.word) + plan.alternatives, sentenceStart)
        }
    }

    internal fun currentGlideLearningKey(): String {
        val state = service.uiState.value
        val prefs = SettingsPreferences.getPrefsPublic(service)
        val ext = com.kingzcheung.xime.glide.ExternalGlideEncodings.parse(
            prefs.getString(com.kingzcheung.xime.glide.ExternalGlideEncodings.KEY, null)
        )
        return com.kingzcheung.xime.glide.chineseGlideEncoding(
            state.inputProfile, state.currentSchemaId, ext
        )?.doublePinyin?.id ?: "pinyin"
    }

    internal fun personalChineseGlideLearningActive(): Boolean =
        !com.kingzcheung.xime.settings.IncognitoState.active && !service.isSecretEditor() &&
            SettingsPreferences.getPrefsPublic(service).getBoolean("personal_chinese_glide_learning", true)

    private fun recordPersonalChineseGlideCommit(inputCode: String, committedText: String) {
        val ui = service.uiState.value
        val extGlideConfigured = ui.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.EXTERNAL &&
            com.kingzcheung.xime.glide.ExternalGlideEncodings.parse(
                SettingsPreferences.getPrefsPublic(service)
                    .getString(com.kingzcheung.xime.glide.ExternalGlideEncodings.KEY, null)
            ).containsKey(ui.currentSchemaId)
        if (!personalChineseGlideLearningActive() || ui.isAsciiMode || (!chineseKeyboardActive() && !extGlideConfigured)) return
        val sessionId = ui.inputSessionId
        val schemaKey = currentGlideLearningKey()
        val filesDir = service.filesDir
        service.serviceScope.launch(Dispatchers.IO) {
            com.kingzcheung.xime.glide.PersonalGlideCalibration.onCommitted(
                filesDir, sessionId, schemaKey, inputCode, committedText
            )
        }
    }

    /**
     * 中文连续滑行入口：先用 Rime 隔离预演 + WordNgram 对候选路径做语义重排，
     * 选出最通顺的整句编码送入实打引擎，并同步记录待校验轨迹用于自递进学习。
     */
    internal fun dispatchChineseGlide(dispatch: com.kingzcheung.xime.glide.ChineseGlideDispatch) {
        if (dispatch.candidates.isEmpty() || hasPendingCandidateCommit) {
            if (hasPendingCandidateCommit) service.noteInputDropped("glide_pending_commit")
            dispatch.previewToken?.let { service.finishGlidePreview(it, false) }
            return
        }
        if (service.uiState.value.isRadicalLookupMode) {
            service.schemaController.submitRadicalGlideCandidates(dispatch.candidates, dispatch.previewToken)
            return
        }
        val schemaId = service.uiState.value.currentSchemaId
        val sessionId = service.uiState.value.inputSessionId
        val learn = dispatch.personalLearning && personalChineseGlideLearningActive()
        val inSentenceEditAtDispatch = service.compositionEditHost.isInSentenceEdit
        val preeditHidden = isPreeditHiddenForConfirmedSentenceEdit()
        postRimeJob("glide_rerank") {
            val autoCommitted = if (!inSentenceEditAtDispatch && !service.uiState.value.isAsciiMode && preeditHidden) {
                commitConfirmedSentenceEditIfNeeded(sessionId, schemaId)
            } else if (!inSentenceEditAtDispatch && !service.uiState.value.isAsciiMode &&
                SettingsPreferences.getPrefsPublic(service).getBoolean(
                    com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CHINESE_GLIDE_AUTO_COMMIT_KEY, false
                )
            ) {
                commitCurrentCompositionForNextGlide(sessionId, schemaId)
            } else {
                if (!inSentenceEditAtDispatch && !service.uiState.value.isAsciiMode) {
                    continueConfirmedSentenceEditIfNeeded(sessionId, schemaId)
                }
                false
            }
            if (hasPendingCandidateCommit) {
                withEditor { dispatch.previewToken?.let { service.finishGlidePreview(it, false) } }
                return@postRimeJob
            }
            val confirmedPrefix = if (!autoCommitted && hasConfirmedSentenceEditInComposition) {
                service.rimeEngine.readPinyinEditSnapshot().getOrNull(3).orEmpty()
            } else ""
            val effectiveLeftContext = when {
                autoCommitted -> service.predictionManager.lastCommittedText
                confirmedPrefix.isNotEmpty() -> (dispatch.leftContext + confirmedPrefix).takeLast(32)
                else -> dispatch.leftContext
            }
            if (autoCommitted && !service.isSecretEditor()) {
                service.rimeEngine.setLeftContext(effectiveLeftContext?.takeIf { it.isNotEmpty() })
            }
            val revision = service.rimeEngine.glidePreviewRevision()
            val lm = com.kingzcheung.xime.glide.ChineseGlideContext.model(service.filesDir)
            val reranked = com.kingzcheung.xime.glide.ChineseSentenceGlideScorer.rerank(
                candidates = dispatch.candidates,
                leftContext = effectiveLeftContext,
                lm = lm,
                // GlideLexicon.decodeStroke 已在几何阶段叠加过一次 candidateCostDelta，这里不再重复计分。
                personalDelta = { _, _ -> 0f },
                fixedTwoKey = dispatch.fixedTwoKey,
            ) { code ->
                runCatching {
                    service.rimeEngine.glidePreview(code, revision)?.let { res ->
                        val top3 = res.candidates.take(com.kingzcheung.xime.glide.ChineseSentenceGlideScorer.MAX_RIME_CANDIDATES_PER_CODE)
                            .mapIndexed { idx, cand ->
                                val t = cand.text
                                // glidePreview 首选已拼上已确认前缀供实时预览；重排打分与备选展示时剥离重复前缀。
                                if (idx == 0 && confirmedPrefix.isNotEmpty() && t.startsWith(confirmedPrefix) && t.length > confirmedPrefix.length) {
                                    t.removePrefix(confirmedPrefix)
                                } else t
                            }
                            .filter { it.isNotEmpty() }
                        com.kingzcheung.xime.glide.ChineseSentenceGlideScorer.SentencePreview(
                            topCandidate = top3.firstOrNull().orEmpty(),
                            preeditText = res.preeditText,
                            candidates = top3,
                            inputText = res.inputText,
                        )
                    }
                }.getOrNull()
            }
            val winnerCode = reranked.winnerCode.ifEmpty { dispatch.candidates.first().word }
            val inSentenceEdit = service.compositionEditHost.isInSentenceEdit
            if (learn && !inSentenceEdit && service.uiState.value.currentSchemaId == schemaId &&
                service.uiState.value.inputSessionId == sessionId) {
                com.kingzcheung.xime.glide.PersonalGlideCalibration.noteDispatched(
                    sessionId = sessionId,
                    schemaKey = dispatch.schemaKey,
                    bucket = dispatch.bucket,
                    keyboard = dispatch.keyboard,
                    xs = dispatch.xs,
                    ys = dispatch.ys,
                    ts = dispatch.ts,
                    code = winnerCode,
                )
            }
            withEditor {
                typeGlideCode(
                    code = winnerCode,
                    alternatives = reranked.alternativeCodes,
                    previewToken = dispatch.previewToken,
                    precomputedPreviews = reranked.alternativePreviews,
                    previewRevision = revision,
                )
            }
        }
    }

    /**
     * 中文滑行：一个词的编码按点按同一路径逐键送进 Rime，已打的拼音、分段选词、邻键纠错和候选刷新都不变。
     * 接在未上屏的编码后面时先补音节分隔符（xi 后面划 an 是 xi'an，不会并成 xian）。
     */
    internal fun typeGlideCode(
        code: String,
        alternatives: List<String>,
        previewToken: Long?,
        precomputedPreviews: Map<String, com.kingzcheung.xime.glide.ChineseSentenceGlideScorer.SentencePreview> = emptyMap(),
        previewRevision: Long = -1L,
    ) {
        if (code.isEmpty() || hasPendingCandidateCommit) {
            // 上一次点候选宿主没收、等重试时，这一笔不打；记下来，导出日志能看出是这里丢的。
            if (hasPendingCandidateCommit) service.noteInputDropped("glide_pending_commit")
            previewToken?.let { service.finishGlidePreview(it, false) }
            return
        }
        if (service.compositionEditHost.handleSentenceGlide(code)) {
            previewToken?.let { service.finishGlidePreview(it, false) }
            return
        }
        if (service.uiState.value.isRadicalLookupMode) {
            service.schemaController.submitRadicalGlideCode(code, previewToken)
            return
        }
        prepareGlideAlternatives(code, alternatives, precomputedPreviews, previewRevision)
        // The editor's snapshot predates this glide; queued edits still finish in FIFO order.
        service.compositionEditHost.dismiss()
        val trackGlide = chineseGlideDeleteEnabled()
        var beforeGlide: ChineseGlideDeleteHistory.State? = null
        if (trackGlide) postRimeJob("glide_delete_start") {
            beforeGlide = chineseGlideState()
        }
        val input = service.candidateState.value.inputText
        if (input.isEmpty() && !service.uiState.value.isAsciiMode && service.isChineseMode &&
            SettingsPreferences.isRestorePreviousAssociationsEnabled(service)) {
            capturePreviousAssociations(service.candidateState.value)?.let { previousAssociations = it }
        }
        inGlideSubmission = true
        submittingGlide = previewToken != null
        val ui = service.uiState.value
        val glideSessionId = ui.inputSessionId
        val glideSchemaId = ui.currentSchemaId
        val canBatchInsertGlide = !ui.inputTarget.isInternal &&
            !usesDirectFieldInput &&
            !ui.isAsciiMode &&
            !englishAutoSpace.isArmed &&
            ui.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.ALPHABETIC &&
            ui.inputProfile.scheme in setOf(
                com.kingzcheung.xime.settings.InputScheme.PINYIN,
                com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN,
            ) &&
            code.all { it in 'a'..'z' || it in 'A'..'Z' || it == '\'' || (it == ';' && semicolonIsCode()) }
        try {
            val preeditHidden = isPreeditHiddenForConfirmedSentenceEdit()
            if (canBatchInsertGlide) {
                val letterCount = code.count { it.isLetterOrDigit() }
                postRimeJob("glide_batch_insert") {
                    if (service.lastClearedComposition != null) {
                        service.lastClearedComposition = null
                        service.rimeEngine.discardClearUndo()
                    }
                    if (!service.uiState.value.isAsciiMode && (confirmedSentenceEdit != null || hasConfirmedSentenceEditInComposition)) {
                        if (preeditHidden) {
                            commitConfirmedSentenceEditIfNeeded(glideSessionId, glideSchemaId)
                        } else {
                            continueConfirmedSentenceEditIfNeeded(glideSessionId, glideSchemaId)
                        }
                    }
                    if (service.rimeEngine.insertGlideCode(code)) {
                        if (letterCount > 0) {
                            service.sessionController.recordTypedLetters(letterCount, fromGlide = true)
                        }
                    }
                }
            } else {
                if (!ui.isAsciiMode && (confirmedSentenceEdit != null || hasConfirmedSentenceEditInComposition)) {
                    postRimeJob("sentence_edit_continue_or_commit") {
                        if (preeditHidden) {
                            commitConfirmedSentenceEditIfNeeded(glideSessionId, glideSchemaId)
                        } else {
                            continueConfirmedSentenceEditIfNeeded(glideSessionId, glideSchemaId)
                        }
                    }
                }
                if (input.isNotEmpty() && input.last() != '\'') {
                    // 段首（caret <= confirmed，如局部修改落地后整段处于 kSelected）不补分词符，
                    // 避免 Rime Speller 拒收 '\'' 后落入标点器打断滑行编码。
                    postRimeJob("glide_sep") {
                        val snap = service.rimeEngine.readPinyinEditSnapshot()
                        val raw = snap?.getOrNull(0).orEmpty()
                        val caret = snap?.getOrNull(1)?.toIntOrNull() ?: raw.length
                        val confirmed = snap?.getOrNull(2)?.toIntOrNull() ?: 0
                        if (raw.isNotEmpty() && !raw.endsWith('\'') && caret > confirmed) {
                            service.rimeEngine.processKey('\''.code, 0)
                        }
                    }
                }
                code.forEach { handleKeyPress(it.toString(), false) }
            }
        } finally {
            submittingGlide = false
            inGlideSubmission = false
        }
        // The FIFO barrier reads the final engine state after all of the glide's normal key events.
        val glideSession = glideSessionId
        val glideSchema = glideSchemaId
        postRimeJob("glide_finish") {
            val result = service.rimeEngine.readQueuedResult()
            val caretSnapshot = service.rimeEngine.readPinyinEditSnapshot()
            if (trackGlide) {
                // 只记录本次真正滑行输入的音节；绝不把光标前面原本点按输入的内容转成按音节删除。
                chineseGlideDeletes.record(beforeGlide, chineseGlideState(), code, chineseCodeSyllables(code, result))
            }
            // 批量插入路径（insertGlideCode）不经逐键 handleKeyPress，即使关闭「滑行实时预览」（previewToken == null）
            // 也必须在这里把引擎候选刷新到 UI，否则滑行后候选栏会停留在空白/工具栏态。
            if (previewToken == null && !canBatchInsertGlide) {
                withEditor {
                    if (result != null && service.rimeEngine.isCandidateRevisionCurrent(result.engineRevision))
                        service.showInlinePinyinCaret(caretSnapshot, glideSession, glideSchema)
                }
                return@postRimeJob
            }
            try {
                val transformed = result?.let { service.candidateTransform.transformFor(it) }
                withEditor {
                    if (result != null && service.rimeEngine.isCandidateRevisionCurrent(result.engineRevision)) {
                        // 这一笔的键是成批送的，不经 sendTransformedResult：双拼打第一个键时留到出结果才清的
                        // 上一次联想（deferAssociationClear）要在这里清，否则上屏后接着划，旧联想词还挂在候选栏。
                        service.candidateState.value = service.candidateState.value.copy(associationCandidates = emptyList())
                        val spanStart = service.resolveInlineCompositionSpanStart()
                        val batchIc = if (spanStart != null) service.currentInputConnection else null
                        var placedInBatch = false
                        batchIc?.beginBatchEdit()
                        try {
                            service.sessionController.updateUIWithResult(
                                transformed?.let { result.copy(candidates = it.candidates.toTypedArray()) } ?: result,
                                transformed?.actions ?: emptyList(),
                                updateInputBoxComposition = previewToken == null || service.isGlidePreviewHeld(previewToken),
                            )
                            previewToken?.let { service.finishGlidePreview(it, true) }
                            if (spanStart != null) {
                                placedInBatch = service.showInlinePinyinCaret(caretSnapshot, glideSession, glideSchema, spanStart)
                            }
                        } finally {
                            batchIc?.endBatchEdit()
                        }
                        if (!placedInBatch) {
                            service.showInlinePinyinCaret(caretSnapshot, glideSession, glideSchema)
                        }
                    } else {
                        // 这一笔的键已经进了引擎，只是读到的结果过期了：按引擎现在的状态再刷一次，别让打进去的字看不见。
                        FileLogger.w("GlideDrop", "glide finish stale result=${result != null}")
                        previewToken?.let { service.finishGlidePreview(it, false) }
                        service.updateUI()
                    }
                }
            } finally {
                previewToken?.let { token ->
                    withContext(Dispatchers.Main) { service.finishGlidePreview(token, false) }
                }
            }
        }
    }

    /**
     * 打这一笔之前，在独立会话里把其后几个编码各预览一次，记下各自的第一个候选（[GlideAlternatives]）；
     * 打完后候选栏在首选之后给出。组合里已经选过字（部分上屏）时不给，免得换编码时动到已选的部分。
     */
    private fun prepareGlideAlternatives(
        code: String,
        alternatives: List<String>,
        precomputedPreviews: Map<String, com.kingzcheung.xime.glide.ChineseSentenceGlideScorer.SentencePreview> = emptyMap(),
        expectedRevision: Long = -1L,
    ) {
        val holder = service.candidateTransform.glideAlternatives
        val codes = alternatives.filter { it.isNotEmpty() && it != code }.distinct().take(GlideAlternatives.MAX)
        if (codes.isEmpty()) { holder.clear(); return }
        val schema = service.uiState.value.currentSchemaId
        val session = service.uiState.value.inputSessionId
        postRimeJob("glide_alternatives") {
            holder.clear()
            val snapshot = service.rimeEngine.readPinyinEditSnapshot()
            val input = snapshot.getOrNull(0).orEmpty()
            val caret = snapshot.getOrNull(1)?.toIntOrNull() ?: input.length
            if ((snapshot.getOrNull(2)?.toIntOrNull() ?: 0) > 0) return@postRimeJob
            val revision = service.rimeEngine.glidePreviewRevision()
            val canReuse = expectedRevision >= 0L && revision == expectedRevision && precomputedPreviews.isNotEmpty()
            val choices = codes.mapNotNull { alternative ->
                val (next, nextCaret) = GlideAlternatives.inserted(input, caret, alternative)
                val cached = if (canReuse) precomputedPreviews[alternative] else null
                if (cached != null) {
                    val text = cached.topCandidate.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    if (cached.inputText != next) return@mapNotNull null
                    GlideAlternatives.Choice(text, next, nextCaret, alternative)
                } else {
                    val preview = runCatching { service.rimeEngine.glidePreview(alternative, revision) }.getOrNull() ?: return@mapNotNull null
                    val text = preview.candidates.firstOrNull()?.text?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    if (preview.inputText != next) return@mapNotNull null
                    GlideAlternatives.Choice(text, next, nextCaret, alternative)
                }
            }
            if (choices.isEmpty()) return@postRimeJob
            val typed = GlideAlternatives.inserted(input, caret, code).first
            holder.entry = GlideAlternatives.Entry(typed, schema, session, choices)
        }
    }

    /** Apply the alternative code, then select the same word through Rime. */
    private suspend fun applyGlideAlternative(input: String, snapshot: CandidateState) {
        val holder = service.candidateTransform.glideAlternatives
        val before = holder.entry ?: return
        val state = service.uiState.value
        if (before.schema != state.currentSchemaId || before.session != state.inputSessionId) return
        val choice = holder.find(input) ?: return
        if (!service.rimeEngine.applyPinyinEdit(before.input, choice.input, choice.caret, expectedSchema = before.schema)) return
        // 滑行异码备选替换后保留整段滑行下划线，避免被前缀比对误清成点按样式。
        if (choice.code.isNotEmpty() && choice.input.endsWith(choice.code)) {
            val replaceStart = (choice.input.length - choice.code.length).coerceIn(0, before.input.length)
            service.sessionController.applyRawGlideEdit(
                oldRaw = before.input,
                editStart = replaceStart,
                editEnd = before.input.length,
                replacement = choice.code,
                replacementFlags = List(choice.code.length) { i -> choice.code[i].isLetterOrDigit() },
            )
        }
        holder.clear()
        val updated = service.rimeEngine.readQueuedResult() ?: return
        val index = updated.candidates.indexOfFirst { it.text == choice.text }
        if (index < 0) {
            // The live engine can differ from the earlier preview; never commit another word.
            sendTransformedResult(updated)
            return
        }
        val selection = service.rimeEngine.selectCandidateAtRevision(index, updated.engineRevision)
        if (selection == null) { sendTransformedResult(updated); return }
        com.kingzcheung.xime.stats.TypingStats.onCandidatePicked(index,
            snapshot.correctedCandidates[choice.text].orEmpty())
        if (personalChineseGlideLearningActive()) {
            val chosenSuffix = choice.code.ifEmpty { choice.input }
            val schemaKey = currentGlideLearningKey()
            val filesDir = service.filesDir
            service.serviceScope.launch(Dispatchers.IO) {
                com.kingzcheung.xime.glide.PersonalGlideCalibration.onAlternativeChosen(
                    filesDir, state.inputSessionId, schemaKey, chosenSuffix, choice.text
                )
            }
        }
        if (selection.committedText.isNotEmpty()) {
            deliverCandidateCommit(PendingCandidateCommit(
                InputCommandOwner.requireOwner(), selection.committedText, false
            ))
        } else {
            if (!com.kingzcheung.xime.settings.IncognitoState.active) {
                service.rimeEngine.undemoteZhCandidate(choice.text)
            }
            withEditor { service.updateUI() }
        }
    }

    /**
     * 点了九键滑行的备选（#214）：整个组合就是这一笔，直接上屏这个词，清掉九键的组合（与通讯录候选同一条上屏路）。
     * 组合已经变了（不再是这一笔）时什么也不做。上屏的词不是 Rime 选出来的，不记进九键词频。
     */
    private suspend fun commitT9GlideAlternative(digits: String, text: String) {
        val holder = service.candidateTransform.t9GlideAlternatives
        val state = service.uiState.value
        // 候选的引擎版本上面已经核对过（这一份候选还是当前组合的）；这里再核对这一笔还登记着、没有分段上屏过。
        if (text.isEmpty() || service.t9PartialSegments.isNotEmpty() ||
            !holder.matches(digits, state.currentSchemaId, state.inputSessionId)) {
            FileLogger.w("InputLatency", "t9 glide alternative dropped: composition changed")
            return
        }
        holder.clear()
        val commitResult = commitPreparedText(text, t9 = true)
        // 仅在宿主确认接收上屏后才记住这条轨迹选择（#214）；无痕模式和密码框不记。
        if (commitResult.accepted && !com.kingzcheung.xime.settings.IncognitoState.active && !service.isSecretEditor())
            service.serviceScope.launch(Dispatchers.IO) {
                runCatching { com.kingzcheung.xime.glide.GlideLexicon.rememberT9Choice(service, digits, text) }
            }
    }

    /**
     * 分号是编码键的方案没在打字时点分号键：按全角／半角设置出标点（全角是「；」）。
     * 键面也跟着写（semicolonKeyLabel）；实体键盘的分号空闲时本来就由 Rime 出「；」。
     */
    private fun semicolonPunctuation(): String = punctuationWidth(";", service.textCommit.isFullWidthPunctuation())

    /** 当前方案把分号当编码键：微软双拼的 ing，或自建双拼把某个韵母放在分号上（[DoublePinyinScheme.usesSemicolon]）。 */
    internal fun semicolonIsCode(): Boolean = service.uiState.value.let {
        !it.isAsciiMode && com.kingzcheung.xime.settings.DoublePinyinSchemes.find(it.currentSchemaId)?.usesSemicolon == true
    }

    /**
     * 导入的第三方方案（声笔等）把 ; ' , . / 这类符号写进 speller/alphabet 当编码键（#87）：这些键改成把半角字符交给 Rime，
     * 由方案决定是编码、顶屏还是出标点；空格两侧逗号、句号键打出的「，」「。」也按 , . 算。
     * 只管自定义编码方案（[com.kingzcheung.xime.settings.InputScheme.EXTERNAL]）；内置方案、字母表里没有的符号返回 null，照旧按标点上屏。
     * 字母表里的数字（声笔 sbxm 末尾带 1234567890，#106）也一样，但只在打字中：方案用数字编码还是选词（sbxm 的
     * alternative_select_keys）由 Rime 定；没在打字时数字照旧直接上屏。九键等数字本来就是编码的键盘不经过这里。
     */
    /**
     * 打字中按的数字是在接着打「我的短语」里字母开头、带数字的编码（dz1）：这时数字送进 Rime 当编码（方案的 recognizer
     * 认这些前缀，见 PersonalDictManager.applyPhraseDigitPattern），不在这边当选词键。九键的数字本来就是编码，不经过这里。
     */
    internal fun continuesPhraseCode(key: String): Boolean {
        if (key.length != 1 || key[0] !in '0'..'9') return false
        val state = service.uiState.value
        if (state.isAsciiMode || state.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.T9) return false
        val input = service.rimeEngine.readQueuedComposition()?.input.orEmpty()
        return com.kingzcheung.xime.settings.PersonalDictManager.continuesPhraseCode(service, state.currentSchemaId, input, key[0])
    }

    /**
     * 屏幕键盘数字行、角标、长按打的数字平常先上屏候选再接数字（[ImeTextCommit.literalSubmission]）；接着打带数字的短语编码时
     * 改成把数字送进 Rime（dz → dz1），候选栏出这条短语。返回 false 时照旧。
     */
    internal suspend fun typePhraseCodeDigit(literal: String): Boolean {
        val digit = literal.singleOrNull()?.let { if (it in '０'..'９') '0' + (it - '０') else it } ?: return false
        if (!continuesPhraseCode(digit.toString())) return false
        val result = service.rimeEngine.processQueuedKeyAndGetResult(digit.code, 0)
        if (!result.processed) return false
        if (result.committedText.isNotEmpty()) withEditor { service.commitText(result.committedText) }
        sendTransformedResult(result)
        return true
    }

    internal fun schemeCodeKey(text: String): String? {
        val state = service.uiState.value
        if (auxCodeTrigger(text) || japaneseChoonpuIsCode(text, state.isAsciiMode, state.inputProfile)) return text
        if (text.length != 1 || state.isAsciiMode ||
            state.inputProfile.scheme != com.kingzcheung.xime.settings.InputScheme.EXTERNAL) return null
        val c = schemeCodeChar(text[0])
        if (c.code !in 0x21..0x7E || c.isLetter()) return null
        if (c.isDigit()) {
            val cs = service.candidateState.value
            if (!cs.isComposing || state.inputProfile.layout.kind !in
                    setOf(com.kingzcheung.xime.settings.LayoutKind.ALPHABETIC, com.kingzcheung.xime.settings.LayoutKind.MERGED)) return null
            val routeToRime = shouldRouteExternalDigitToRime(
                digit = c,
                inAlphabet = service.rimeEngine.spellerAlphabetHas(state.currentSchemaId, c),
                isSelectKey = service.rimeEngine.selectKeyHas(state.currentSchemaId, c),
                hasCandidates = cs.candidates.isNotEmpty(),
                composingInput = cs.inputText,
                recognizerLeadChars = com.kingzcheung.xime.settings.SchemaManager.recognizerLeadChars(service, state.currentSchemaId),
            )
            return c.toString().takeIf { routeToRime }
        }
        return c.toString().takeIf { service.rimeEngine.spellerAlphabetHas(state.currentSchemaId, c) || schemeLeadKey(c) }
    }

    /**
     * 双拼辅助码（SpellingPatches.AuxCode）开着、正在打拼音：屏幕上的「辅」和实体键盘的 ` 都送进 Rime，
     * 方案的辅码筛选（search.lua）从这里往后读形码。没在打字时 ` 照旧按标点上屏；辅助码关着时一点不变。
     */
    internal fun auxCodeTrigger(text: String): Boolean {
        if (text != com.kingzcheung.xime.settings.SpellingPatches.AUX_CODE_TRIGGER) return false
        val state = service.uiState.value
        val supportedScheme = state.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN ||
            state.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.PINYIN
        return !state.isAsciiMode && supportedScheme &&
            state.inputProfile.layout.kind != com.kingzcheung.xime.settings.LayoutKind.T9 &&
            service.candidateState.value.isComposing && service.rimeEngine.auxCodeActive(state.currentSchemaId)
    }

    /**
     * 候选栏右侧「辅」键：未开启辅助码时送入引导符 `，已开启时回删至 ` 前退出补码。
     * 主框与剪贴板搜索框共用同一条纯引擎命令，核对会话/方案/候选版本，绝不触达宿主退格。
     */
    internal fun toggleAuxCode() {
        val state = service.uiState.value
        val cs = service.candidateState.value
        if (state.isAsciiMode || !cs.isComposing || cs.inputText.isEmpty()) return
        val supportedScheme = state.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN ||
            state.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.PINYIN
        if (!supportedScheme || state.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.T9) return
        if (!service.rimeEngine.auxCodeActive(state.currentSchemaId)) return
        val trigger = com.kingzcheung.xime.settings.SpellingPatches.AUX_CODE_TRIGGER
        val expectedSession = state.inputSessionId
        val expectedSchema = state.currentSchemaId
        val expectedRevision = cs.engineRevision
        postRimeJob("toggle_aux_code") {
            if (service.uiState.value.inputSessionId != expectedSession ||
                service.uiState.value.currentSchemaId != expectedSchema ||
                service.uiState.value.isAsciiMode) return@postRimeJob
            val result = service.rimeEngine.toggleAuxCodeInEngine(expectedSchema, expectedRevision, trigger)
                ?: return@postRimeJob
            sendTransformedResult(result)
        }
    }

    /**
     * 导入方案自己的 recognizer 规则以这个字符开头（`` ^` `` 部件组字、`^V` 计算，#118），且还没在打字：交给 Rime 起头，
     * 和桌面 Rime 一样；打字中照旧。内置方案不经过这里。
     */
    private fun schemeLeadKey(c: Char): Boolean {
        val state = service.uiState.value
        return state.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.EXTERNAL &&
            !service.candidateState.value.isComposing &&
            c in com.kingzcheung.xime.settings.SchemaManager.recognizerLeadChars(service, state.currentSchemaId)
    }

    /**
     * 雾凇 26 键打着 Unicode 码（大写 U 加十六进制）时，角标、长按打的数字接进编码交给 Rime，
     * 不再把 U 连同数字原样上屏。数字行的数字本来就进 Rime；九键、双拼、英文和数字面板不经过这里。
     */
    internal fun unicodeCodeDigit(text: String): Boolean {
        val state = service.uiState.value
        return text.length == 1 && text[0] in '0'..'9' && !state.isAsciiMode &&
            isRimeIceCapitalSchema(state.currentSchemaId) && isUnicodeCodeInput(service.candidateState.value.inputText)
    }

    /** 导入方案的大写字母交给 Rime（#118）：字母表里有这个大写，或方案的 recognizer 规则以它起头（没在打字时）。 */
    private fun externalCapitalInRime(letter: Char): Boolean {
        val state = service.uiState.value
        if (state.inputProfile.scheme != com.kingzcheung.xime.settings.InputScheme.EXTERNAL) return false
        val upper = letter.uppercaseChar()
        return service.rimeEngine.spellerAlphabetHas(state.currentSchemaId, upper) || schemeLeadKey(upper)
    }

    /**
     * 屏幕字母键按下（主线程，[ImeKeyboardCallbacks] 的按下回调）：按下就开始算、抬手才显示。
     * 正常续打拼音、双拼、合键时先把这个字母排进按键队列送进引擎，抬手确认是点按后直接取先算好的结果。
     * 前一个键还没出字（两只拇指交叠连打）时先登记回调，等前一键结束且只剩本键按着时再算。
     * 关掉（量延迟对比用）：adb shell setprop log.tag.CyIMENoSpec DEBUG。
     */
    internal fun speculateKeyDown(key: String) {
        if (android.util.Log.isLoggable("CyIMENoSpec", android.util.Log.DEBUG)) return
        // 在同步按下调用栈内先捕获空间样本；交叠连打延后回调时该栈已退出。
        val downSample = com.kingzcheung.xime.keyboard.TapSpatialBridge.peekPendingSample()
        if (com.kingzcheung.xime.ui.keyboard.KeyPressOrder.whenOlderSettled { speculatePressedKey(key, downSample) }) return
        speculatePressedKey(key, downSample)
    }

    private fun speculatePressedKey(key: String, tapSample: com.kingzcheung.xime.keyboard.TapKeySample?) {
        val state = service.uiState.value
        val profile = state.inputProfile
        if (state.isAsciiMode || state.toolPanelInputFocused || state.showQuickSendForm || usesDirectFieldInput ||
            hasPendingCandidateCommit || submittingGlide || service.lastClearedComposition != null ||
            englishAutoSpace.isArmed || service.t9PartialSegments.isNotEmpty()) return
        if (profile.scheme != com.kingzcheung.xime.settings.InputScheme.PINYIN &&
            profile.scheme != com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN) return
        val mergedLayout = profile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.MERGED
        if (!mergedLayout && profile.layout.kind != com.kingzcheung.xime.settings.LayoutKind.ALPHABETIC) return
        val activeMergedGroups = com.kingzcheung.xime.rime.MergedLetterInput.activeGroupsFor(
            profile.layout,
            state.currentSchemaId,
        )
        val mergedKey = com.kingzcheung.xime.rime.MergedLetterInput.isGroup(
            key,
            activeMergedGroups.isNotEmpty(),
            activeMergedGroups,
        )
        val letter = when {
            mergedKey -> key[0]
            key.length == 1 && key[0] in 'a'..'z' -> key[0]
            else -> return
        }
        if (service.keyboardViewModel.shiftMode.value.isShifted) return
        if (service.keyboardViewModel.keyboardState.value !is KeyboardLayoutState.Chinese) return
        if (service.compositionEditHost.isInterceptingKeys) return
        val candidates = service.candidateState.value
        // 仅在已有拼音编码时先算：首键抬手时需经 IPC 读光标前文，长句续打收益最大；
        // 翻过页、候选焦点、英文待上屏、Unicode 码、光标在拼音中间时也不先算，避免撤回对不上当时的状态。
        if (candidates.inputText.isEmpty() || candidates.pendingEnglishText.isNotEmpty() ||
            candidates.hasPrevPage || candidates.candidateFocus != null ||
            candidates.inputText.firstOrNull() == 'U' || service.hasInlinePinyinCaretInside()) return
        val admission = service.inputReadiness.ticket() ?: return
        val schemaId = state.currentSchemaId
        val geometry = letterNeighbors
        val neighbors = if (geometry.first == schemaId) geometry.second else ""
        val tapSpatialEligible = neighbors.isNotEmpty() && !mergedKey
        val targetSnapshot = service.captureEditorTargetSnapshot()
        commandOwner(admission, targetSnapshot).runInline {
            service.inputCommands.submit(InputCommandOwner.requireOwner().context(), kind = "key_spec") spec@{
                InputCommandOwner.requireOwner().requireCurrent(service.inputReadiness, service.uiState.value.inputSessionId)
                if (!service.inputReadiness.accepts(admission) || hasPendingCandidateCommit ||
                    service.uiState.value.currentSchemaId != schemaId) return@spec
                val code = if (mergedKey) service.rimeEngine.mergedLetterKeyCode(letter) else letter.code
                val tapSpatialFor: ((String) -> String)? = if (tapSpatialEligible) {
                    { currentInput -> tapSpatialBuffer.previewForAppend(currentInput, letter, tapSample) }
                } else null
                service.rimeEngine.speculateKey(code, schemaId, neighbors, tapSpatialFor)
            }
        }
    }

    internal fun handleKeyPress(key: String, isShifted: Boolean, hardwarePageDirection: Int = 0,
        languageSwitchMode: com.kingzcheung.xime.settings.LanguageSwitchMode? = null,
        hardwareEvent: KeyEvent? = null, mergedKey: Boolean = false,
        touchShiftMode: com.kingzcheung.xime.viewmodel.ShiftMode? = null) {
        forgetUndo.dismiss()
        // 同步在主线程消费本次按下点样本（滑行/实体键绝不带入），不跨帧也不跨异步队列。
        val tapSample = if (hardwareEvent == null && !inGlideSubmission) {
            com.kingzcheung.xime.keyboard.TapSpatialBridge.consumePendingSample()
        } else null
        if (hasPendingCandidateCommit) {
            service.noteInputDropped("key_pending_commit")
            return
        }
        val inherited = InputCommandOwner.current.get()
        if (inherited != null) {
            inherited.requireCurrent(service.inputReadiness, service.uiState.value.inputSessionId)
            val targetSnapshot = inherited.targetSnapshot ?: service.captureEditorTargetSnapshot()
            routeKeyPress(key, isShifted, hardwarePageDirection, languageSwitchMode, hardwareEvent, mergedKey, tapSample, touchShiftMode, targetSnapshot)
            return
        }
        check(android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            "Only a direct Main input entry may create command ownership"
        }
        val admission = service.inputReadiness.ticket() ?: return service.noteInputDropped("key_not_ready")
        // 实体键盘 Tab：手写板上还没确认的字先排队上屏，再处理 Tab（否则 Tab 换了输入框，这些字就丢了）
        if (hardwareEvent?.keyCode == KeyEvent.KEYCODE_TAB) service.keyboardViewModel.confirmPendingHandwriting?.invoke()
        val targetSnapshot = service.captureEditorTargetSnapshot()
        commandOwner(admission, targetSnapshot).runInline {
            routeKeyPress(key, isShifted, hardwarePageDirection, languageSwitchMode, hardwareEvent, mergedKey, tapSample, touchShiftMode, targetSnapshot)
        }
    }

    private fun routeKeyPress(key: String, isShifted: Boolean, hardwarePageDirection: Int,
        languageSwitchMode: com.kingzcheung.xime.settings.LanguageSwitchMode?, hardwareEvent: KeyEvent?, mergedKey: Boolean,
        tapSample: com.kingzcheung.xime.keyboard.TapKeySample? = null,
        touchShiftMode: com.kingzcheung.xime.viewmodel.ShiftMode? = null,
        targetSnapshot: EditorTargetSnapshot = service.captureEditorTargetSnapshot()) {
        // 空键无任何按键语义，且下游 Rime 路由按 key[0] 取码（key.lowercase()[0]），
        // 空串会越界崩溃（2026-09-14 真机实证：滑动手势 commit 值为空时触发）。
        if (key.isEmpty()) return
        val admission = service.inputReadiness.ticket() ?: return
        // Capture what Space meant at touch time; a later Next tap must not change this queued commit.
        val spaceSnapshot = service.candidateState.value.takeIf {
            hardwareEvent == null && key == "space" &&
                (it.candidates.isNotEmpty() || it.focusedT9AssociationIndex != null) &&
                it.usesT9CandidateNavigation(service.uiState.value.inputProfile)
        }
        // A language key does not edit text. Keep an outstanding voice final while the
        // language observer decides whether this is the same native/English pair.
        if (key != "ime_switch") service.voiceRecognitionHandler.abandonPendingOnManualInput()
        if (service.uiState.value.isRadicalLookupMode &&
            service.schemaController.handleRadicalKey(key, isShifted, hardwareEvent)
        ) {
            return
        }
        when (val target = targetSnapshot.target) {
            is InputTarget.QuickSend -> {
                if (target.englishMemory) {
                    when (key) {
                        "enter" -> {
                            postRimeJob("english_memory_enter") {
                                withEditorForTarget(targetSnapshot) {
                                    QuickSendFormEditTextHolder.onSubmit?.invoke()
                                }
                            }
                            return
                        }
                        "delete" -> {
                            handleDeleteKey()
                            return
                        }
                        "space" -> return
                        else -> if (key.length == 1 && !key[0].isISOControl()) {
                            postRimeJob("english_memory_key") {
                                withEditorForTarget(targetSnapshot) {
                                    val editor = target.editText() ?: return@withEditorForTarget
                                    editor.requestFocus()
                                    editor.error = null
                                    val ch = if (isShifted && key[0].isLetter()) key.uppercase() else key
                                    target.replaceSelectionInEditor(ch, clearToolComposing = false, editorOverride = editor)
                                }
                            }
                            return
                        }
                    }
                } else {
                    when (key) {
                        "enter" -> if (target.code || target.title) {
                            // 单行标题/编码框回车：等前面排队按键落盘；有未上屏组合时原样提交并留在当前框，空组词态才切回正文框，不插入换行。
                            postRimeJob("quicksend_code_enter") {
                                val schemaId = service.uiState.value.currentSchemaId
                                val profile = service.uiState.value.inputProfile
                                val t9 = isT9Schema(schemaId)
                                val latest = service.rimeEngine.readQueuedResult()
                                val raw = if (latest != null && latest.inputText.isNotEmpty()) {
                                    val shown = latest.preeditText.ifEmpty { latest.inputText }
                                    val chosen = rawCompositionCommitText(
                                        latest.inputText,
                                        shown,
                                        t9,
                                        usesMergedLetterKeys(profile.layout),
                                    )
                                    endQueuedComposition()
                                    chosen
                                } else ""
                                withEditorForTarget(targetSnapshot) {
                                    if (raw.isNotEmpty()) {
                                        target.replaceSelectionInEditor(raw, clearToolComposing = false)
                                        clearCandidateStateAfterInternalCommit()
                                    } else {
                                        QuickSendFormEditTextHolder.editText?.requestFocus()
                                    }
                                }
                            }
                            return
                        }
                        "delete" -> {
                            handleDeleteKey()
                            return
                        }
                    }
                }
            }
            InputTarget.ToolPanel, InputTarget.ClipboardSearch -> {
                val isClipboardSearch = target === InputTarget.ClipboardSearch
                when (key) {
                    "enter" -> {
                        // 与 tool_panel_key 共用同一串行 postRimeJob 队列：确保最后一个排队字母先落入引擎，
                        // 组词态按正常输入语义上屏原始编码（含九键已选部分词段）；剪贴板搜索上屏编码后留在搜索框，仅空组词态按回车提交。
                        val schemaId = service.uiState.value.currentSchemaId
                        val profile = service.uiState.value.inputProfile
                        val t9 = isT9Schema(schemaId)
                        val mergedKeys = usesMergedLetterKeys(profile.layout)
                        postRimeJob("tool_panel_enter") {
                            val inputToCommit = readInternalRawComposition(t9, mergedKeys)
                            var accepted = inputToCommit.isEmpty()
                            withEditorForTarget(targetSnapshot) {
                                if (inputToCommit.isNotEmpty()) {
                                    accepted = target.replaceSelectionInEditor(inputToCommit, clearToolComposing = true)
                                    if (accepted) {
                                        clearCandidateStateAfterInternalCommit()
                                        if (t9) {
                                            service.t9PartialSegments.clear()
                                            service.t9Controller.resetDisplayAfterCommit()
                                        }
                                    }
                                }
                                if (accepted) {
                                    if (isClipboardSearch) {
                                        if (inputToCommit.isEmpty()) service.submitClipboardSearch()
                                    } else {
                                        service.triggerToolPanelGenerate()
                                    }
                                }
                            }
                            if (accepted && inputToCommit.isNotEmpty()) {
                                service.rimeEngine.endQueuedComposition(t9)
                            }
                        }
                        return
                    }
                    "delete" -> {
                        handleDeleteKey()
                        return
                    }
                    "space" -> {
                        if (hardwareEvent == null) {
                            postRimeJob("tool_panel_space") {
                                val latest = service.rimeEngine.readQueuedResult()
                                val composing = latest != null && latest.inputText.isNotEmpty()
                                if (composing && latest.candidates.isNotEmpty()) {
                                    val snapshot = spaceSnapshot ?: service.candidateState.value
                                    val index = snapshot.spaceCandidateIndex(service.uiState.value.inputProfile)
                                    if (service.rimeEngine.isCandidateRevisionCurrent(snapshot.engineRevision)) {
                                        selectCandidateAsync(index, snapshot = snapshot)
                                    } else {
                                        val selection = service.rimeEngine.selectCandidateAtRevision(0, latest.engineRevision)
                                        if (selection != null) {
                                            if (selection.committedText.isNotEmpty()) {
                                                withEditorForTarget(targetSnapshot) {
                                                    target.replaceSelectionInEditor(selection.committedText, clearToolComposing = true)
                                                }
                                            }
                                            sendTransformedResult(selection)
                                        }
                                    }
                                } else if (!composing) {
                                    withEditorForTarget(targetSnapshot) {
                                        val space = service.textCommit.keyboardLiteral(" ")
                                        target.replaceSelectionInEditor(space, clearToolComposing = true)
                                    }
                                }
                            }
                            return
                        }
                    }
                    else -> {
                        // The clipboard search field is one line: a hardware Tab (or other control
                        // character) has nothing to insert there.
                        if (key.length == 1 && key[0].isISOControl() && isClipboardSearch) return
                        if (key.length == 1) {
                            val isLetter = key[0] in 'a'..'z' || key[0] in 'A'..'Z'
                            val isChineseMode = !service.uiState.value.isAsciiMode
                            val t9 = isT9Schema(service.uiState.value.currentSchemaId)
                            val mergedKeys = usesMergedLetterKeys(service.uiState.value.inputProfile.layout)
                            val fromGlide = inGlideSubmission
                            val batchGlide = submittingGlide
                            postRimeJob("tool_panel_key") {
                                val liveComposing = !service.rimeEngine.readQueuedComposition()?.input.isNullOrEmpty()
                                val semicolonCode = key == ";" && semicolonIsCode()
                                if (semicolonCode && !liveComposing && hardwareEvent == null) {
                                    val punct = semicolonPunctuation()
                                    withEditorForTarget(targetSnapshot) {
                                        service.textCommit.commitLiteralText(punct, preserveWidth = true)
                                    }
                                    return@postRimeJob
                                }
                                if ((isLetter || (semicolonCode || key == "'") && liveComposing) && isChineseMode) {
                                    // 中文模式：字母与组合态下的分词符/双拼分号走串行 FIFO 进 Rime，
                                    // 在后台线程解析 mergedLetterKeyCode，避免主线程同步持锁。
                                    val keyCode = if (mergedKey) service.rimeEngine.mergedLetterKeyCode(key[0]) else key.lowercase()[0].code
                                    val result = service.rimeEngine.processQueuedKeyAndGetResult(keyCode, 0)
                                    if (result.processed) {
                                        if (isLetter && result.inputText.isNotEmpty() && !result.isAsciiMode) {
                                            service.sessionController.recordTypedLetters(1, fromGlide = fromGlide)
                                        }
                                        val committed = result.committedText.orEmpty()
                                        if (committed.isNotEmpty()) {
                                            withEditorForTarget(targetSnapshot) {
                                                target.replaceSelectionInEditor(committed, clearToolComposing = true)
                                            }
                                        }
                                        if (!batchGlide) {
                                            sendTransformedResult(result)
                                        }
                                    }
                                    return@postRimeJob
                                }
                                val char = if (isShifted) key.uppercase() else key
                                val hadPending = liveComposing || (t9 && service.t9PartialSegments.isNotEmpty())
                                val pendingPrefix = if (hadPending) {
                                    readInternalRawComposition(t9, mergedKeys)
                                } else {
                                    ""
                                }
                                var accepted = false
                                withEditorForTarget(targetSnapshot) {
                                    accepted = target.replaceSelectionInEditor(pendingPrefix + char, clearToolComposing = true)
                                    if (accepted && hadPending) {
                                        clearCandidateStateAfterInternalCommit()
                                        if (t9) {
                                            service.t9PartialSegments.clear()
                                            service.t9Controller.resetDisplayAfterCommit()
                                        }
                                    }
                                }
                                if (accepted && hadPending) {
                                    service.rimeEngine.endQueuedComposition(t9)
                                }
                            }
                            return
                        }
                    }
                }
            }
            InputTarget.Host -> Unit
        }
        // 长按只允许一个待处理重复；每次独立点击仍按原始顺序执行。
        if (key == "delete") {
            handleDeleteKey()
            return
        }
        // 只记按键类别，不记具体字符。
        val latencyKind = when {
            key == "space" -> "space"
            key == "enter" -> "enter"
            key.length == 1 && key[0].isLetter() -> "letter"
            key.length == 1 && key[0].isDigit() -> "digit"
            else -> "key"
        }
        if (latencyKind == "letter" && hardwareEvent == null) {
            KeyLatencyProbe.fired(service.uiState.value.inputProfile.layout.id, service.inputCommands.activeKind)
        }
        val fromGlide = inGlideSubmission
        val inputContext = InputCommandOwner.requireOwner().context()
        val commandContext = if (submittingGlide) inputContext + glideBatch.asContextElement(true) else inputContext
        service.inputCommands.submit(commandContext, kind = latencyKind) command@{
            KeyLatencyProbe.started()
            InputCommandOwner.requireOwner().requireCurrent(service.inputReadiness, service.uiState.value.inputSessionId)
            if (!service.inputReadiness.accepts(admission) || hasPendingCandidateCommit) return@command
            if (service.lastClearedComposition != null && (key.length == 1 || key in setOf("enter", "space", "clear_composition", "clear_candidates_and_associations"))) {
                service.lastClearedComposition = null
                service.rimeEngine.discardClearUndo()
            }
            if (usesDirectFieldInput && routeDirectFieldKey(key, isShifted, hardwareEvent)) return@command
            // 双拼也读一次：辅助码开没开（` 送不送进 Rime）跟着方案走，见 [schemeCodeKey]。
            if (service.uiState.value.inputProfile.scheme in setOf(com.kingzcheung.xime.settings.InputScheme.EXTERNAL,
                    com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN) &&
                !service.uiState.value.isAsciiMode &&
                !service.rimeEngine.spellerAlphabetKnown(service.uiState.value.currentSchemaId)) service.rimeEngine.warmSpellerAlphabet()
            val panelKeyboard = service.keyboardViewModel.keyboardState.value.let {
                it is KeyboardLayoutState.Number || it is KeyboardLayoutState.CommonSymbol }
            val schemeCode = if (panelKeyboard) null else schemeCodeKey(key)
            // 分号是编码键的方案（微软双拼）：没在打字时点屏幕上的分号键仍按标点上屏，和以前一样；打字中往下送进 Rime 组成 ing。
            if (hardwareEvent == null && key == ";" && semicolonIsCode() && service.t9PartialSegments.isEmpty() &&
                service.rimeEngine.readQueuedComposition()?.input.isNullOrEmpty()) {
                service.textCommit.literalSubmission(semicolonPunctuation(), preserveWidth = true)?.invoke()
                return@command
            }
            if (key != "delete" && !EnglishAutoSpace.isNeutral(key)) {
                englishAutoCorrectTracker.clearUndo()
            }
            if (englishAutoSpace.isArmed && consumeEnglishAutoSpace(key)) return@command
            // 实体键盘：大写字母组字（N、AGENTS）后打数字、点，原样接在后面上屏，不选词、不翻页（#528）。
            // 屏幕键盘的数字、点本来就把字母原样上屏（literalSubmission），不走这里。
            if (hardwareEvent != null && capitalsKeepLiteralKey(key) && !service.uiState.value.isAsciiMode &&
                service.t9PartialSegments.isEmpty() &&
                !(hardwareEvent.isCtrlPressed || hardwareEvent.isAltPressed || hardwareEvent.isMetaPressed) &&
                compositionIsAllCapitals(service.rimeEngine.readQueuedComposition()?.input)) {
                commitHardwareLiteral(key)
                return@command
            }
            if (hardwareEvent != null && !service.uiState.value.isAsciiMode &&
                service.uiState.value.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.ZHUYIN &&
                routeZhuyinHardwareKey(key)) return@command
            if (hardwareEvent != null) {
                // Idle Tab belongs to the editor: single-line fields move focus (Shift+Tab backwards),
                // multi-line ones insert a tab. Only an unfinished composition keeps Tab in the IME.
                if (hardwareEvent.keyCode == KeyEvent.KEYCODE_TAB && service.t9PartialSegments.isEmpty() &&
                    service.rimeEngine.readQueuedComposition()?.input.isNullOrEmpty()) {
                    withEditor {
                        service.predictionManager.invalidatePendingPredictions()
                        service.candidateState.value = service.candidateState.value.copy(
                            pendingEnglishText = "", associationCandidates = emptyList())
                        service.currentInputConnection?.let { connection ->
                            connection.sendKeyEvent(hardwareEvent)
                            connection.sendKeyEvent(KeyEvent.changeAction(hardwareEvent, KeyEvent.ACTION_UP))
                        }
                    }
                    return@command
                }
                if (hardwareEvent.keyCode == KeyEvent.KEYCODE_TAB) {
                    // 组字时 Tab 换到下一个候选、Shift+Tab 换回上一个，和 Windows 版同一规则（用户 10-21）；
                    // 走候选栏左右按钮那条路（不移动拼音里的光标）。没在组字时上面已把 Tab 交给编辑框跳输入框。
                    val direction = if (hardwareEvent.isShiftPressed) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
                    processHardwareCandidateKey(KeyEvent(KeyEvent.ACTION_DOWN, direction), pageAtBoundary = true)
                    hardwareNavigation.releasePress(if (hardwareEvent.isShiftPressed) HardwareCandidateKey.LEFT else HardwareCandidateKey.RIGHT)
                    return@command
                }
                // 接着打带数字的短语编码（dz 后按 1，有 dz1 这条短语）：数字照普通键送进 Rime，不选词也不原样上屏。
                val phraseDigit = hardwareCandidateDigitIndex(hardwareEvent.keyCode, hardwareEvent.isShiftPressed) != null &&
                    continuesPhraseCode(key)
                if (!phraseDigit && processHardwareCandidateKey(hardwareEvent)) return@command
                if (!phraseDigit && hardwareCandidateDigitIndex(hardwareEvent.keyCode, hardwareEvent.isShiftPressed) != null) {
                    // DefaultInput here means no numbered candidate owns this digit.
                    // Never send it back into the active T9 decoder as a new spelling.
                    commitHardwareLiteral(key)
                    return@command
                }
                // 物理键盘可选快选：组词时 `;` 选第 2 候选、`'` 选第 3 候选；若当前方案将该键用作编码键（如微软双拼 `;=ing` 或外部方案 alphabet）自动让位。
                val quickCandidateIndex = if (schemeCode == null && !(key == ";" && semicolonIsCode())) {
                    hardwareQuickCandidateIndex(
                        keyCode = hardwareEvent.keyCode,
                        shifted = hardwareEvent.isShiftPressed,
                        modified = hardwareEvent.isCtrlPressed || hardwareEvent.isAltPressed || hardwareEvent.isMetaPressed,
                        options = service.uiState.value.hardwareOptions,
                    )
                } else null
                if (quickCandidateIndex != null) {
                    val consumed = processHardwareCandidateKey(hardwareEvent, quickSelectIndex = quickCandidateIndex)
                    hardwareNavigation.releasePress(HardwareCandidateKey.DIGIT)
                    if (consumed) return@command
                }
                if (hardwareSymbolIsLiteral(key, hardwareEvent.isShiftPressed,
                        numpad = hardwareEvent.keyCode in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_EQUALS,
                        chinesePunctuation = !service.uiState.value.isAsciiMode &&
                            service.uiState.value.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE)) {
                    commitHardwareLiteral(key)
                    return@command
                }
                // 物理键盘中文组字期间按标点（非翻页键、非快选键、非方案编码键）：
                // 默认先上屏当前高亮候选（通常为首选），再按空闲时的中文标点规则出符号（如 nihao? → 你好？）。
                // 拼音分隔符 '、分号编码方案（微软双拼）以及全大写字母串+点（已在上面原样上屏）均不受影响。
                if (hardwarePageDirection == 0 && key.length == 1 && key != "'" && !(key == ";" && semicolonIsCode()) &&
                    schemeCode == null && isLiteralPunctuation(key) &&
                    !service.uiState.value.isAsciiMode &&
                    supportsChinesePunctuationPolicy(service.uiState.value.inputProfile) &&
                    (service.rimeEngine.readQueuedComposition()?.input?.isNotEmpty() == true ||
                        service.t9PartialSegments.isNotEmpty()) && !commitHardwareCandidateBeforePunctuation()) return@command
            } else {
                hardwareNavigation.clear()
            }
            if (hardwarePageDirection != 0 &&
                (service.rimeEngine.compositionActiveForDeletion() != false || service.t9PartialSegments.isNotEmpty())) {
                // Consume even at either boundary or when decoding has no candidates yet.
                // Never turn a reserved paging key into punctuation in an unfinished composition.
                if (service.keyboardViewModel.candidatePageExpanded.value) {
                    withEditor { service.expandedPageScroll(hardwarePageDirection) }
                } else {
                    pageHardwareCandidates(service.candidateState.value, hardwarePageDirection)
                    withEditor {
                        if (service.uiState.value.isCompact) service.expandHardwareCandidateBar()
                        service.updateUI()
                    }
                }
                withEditor { publishHardwareCandidateSelection() }
                return@command
            }
            val english = service.uiState.value.let {
                it.isAsciiMode || it.inputProfile.typesLettersDirectly
            }
            // 打单词时的撇号（what's、l'eau）、马来语叠词的连字符（kanak-kanak）接进这个词；没在打词时照旧走下面的标点。
            if (english && (key == WORD_APOSTROPHE || key == WORD_HYPHEN) && hardwareEvent == null && commitWordApostrophe(key)) return@command
            // 西班牙、德、法、意、俄、韩、越、马来语键盘上的扩展字母同样逐字上屏、参与补全或拼字。
            val letterLanguage = service.uiState.value.let {
                if (it.isAsciiMode) null else com.kingzcheung.xime.settings.LetterLanguage.of(it.inputProfile.language)
            }
            // 韩语：字母按两벌식拼成音节，光标前的音节随打随换。
            if (letterLanguage == com.kingzcheung.xime.settings.LetterLanguage.KOREAN && routeHangulKey(key, isShifted)) return@command
            if (english && isDirectLetter(key, letterLanguage?.extraLetters.orEmpty())) {
                // 续打英文词（或物理键盘打首字母）且词表已就绪时，在当前后台按键线程提前算好补全/纠错（~1ms），
                // 使上屏字母与候选在同一 VSync 帧原子渲染，彻底消除「w -> wo -> woo」跨帧跳变和闪烁。
                val preSnap = service.candidateState.value
                val preStartNewWord = hardwareEvent != null && preSnap.pendingEnglishText.isEmpty()
                val precomputed: Pair<String, com.kingzcheung.xime.association.EnglishSuggestionResult>? = if (
                    letterLanguage == null &&
                    (preSnap.pendingEnglishText.isNotEmpty() || preStartNewWord) &&
                    preSnap.glidedWord.isEmpty() &&
                    (preStartNewWord || preSnap.englishReplaceSupported) &&
                    !EmailSuffixes.isSuggestionList(preSnap.associationCandidates) &&
                    !service.isSecretEditor() &&
                    com.kingzcheung.xime.association.AssociationService.isReady()
                ) {
                    val expectedLetter = if (isShifted) key.uppercase().takeIf { it.length == 1 } ?: key else key.lowercase()
                    val expectedPending = preSnap.pendingEnglishText + expectedLetter
                    val activeSchema = service.uiState.value.currentSchemaId
                    val neighborMap = if (hardwareEvent == null) {
                        letterNeighbors.let { if (it.first == activeSchema) it.second else "" }
                    } else {
                        com.kingzcheung.xime.keyboard.standardQwertyLetterNeighbors()
                    }.takeIf { it.isNotEmpty() }
                    service.predictionManager.getEnglishSuggestionsFast(
                        text = expectedPending,
                        neighborMapEncoded = neighborMap,
                        previousWord = if (preStartNewWord) null else directEnglishPreviousWord,
                        standaloneIAllowed = isStandaloneIAllowedHere(),
                        sentenceStartAutoCapped = if (preStartNewWord) false else directEnglishAutoCapped,
                    )?.let { expectedPending to it }
                } else null
                var needsAsyncCompletions = true
                val next = withEditor {
                    service.predictionManager.invalidatePendingPredictions()
                    // 候选栏上是邮箱后缀（刚打了 @）：接着打的字母是后缀的开头，下面只留对得上的。
                    val emailDomainTyping = EmailSuffixes.isSuggestionList(service.candidateState.value.associationCandidates)
                    val current = service.candidateState.value
                    // 滑行出词后直接点字母：光标仍紧跟那个词时自动补空格；空格、删除或标点之后不补。
                    // 连着划两个词时当前英文词是整对（I'm done），光标仍紧跟这一笔的词就算。
                    val afterGlide = current.glidedWord.isNotEmpty() && current.pendingEnglishText.endsWith(current.glidedWord) &&
                        service.currentInputConnection?.getTextBeforeCursor(current.glidedWord.length, 0)
                            ?.toString() == current.glidedWord
                    val fromAutoShift = hardwareEvent == null && isShifted && service.keyboardViewModel.consumeAutoShiftTyped()
                    val explicitLower = ExplicitLowercase.consume(key)
                    val autoCaps = hardwareEvent == null && !explicitLower && (fromAutoShift || (!isShifted && capitalizeEnglishHere()))
                    englishAutoCapSuppression.clear()
                    service.keyboardViewModel.applyAutoShift(false)
                    if (current.pendingEnglishText.isEmpty() || afterGlide) {
                        vietnameseTelex.reset()
                        directEnglishAutoCapped = autoCaps
                        directEnglishExplicitLower = explicitLower
                        if (afterGlide) {
                            directEnglishPreviousWord = current.glidedWord.lowercase()
                            directEnglishWordBoundaryBefore = ' '
                            directEnglishAfterCharAtStart = null
                        } else {
                            val beforeWord = runCatching {
                                service.currentInputConnection?.getTextBeforeCursor(28, 0)
                            }.getOrNull()
                            directEnglishPreviousWord = EnglishAutoCorrect.extractPreviousWord(beforeWord)
                            directEnglishWordBoundaryBefore = beforeWord?.lastOrNull()
                            directEnglishAfterCharAtStart = runCatching {
                                service.currentInputConnection?.getTextAfterCursor(1, 0)?.firstOrNull()
                            }.getOrNull()
                        }
                    }
                    // 越南语 Telex：这个字母给光标前的词加声调或变音（vieet -> viêt），换掉光标前的词；只是追加字母时照常往下走。
                    if (letterLanguage == com.kingzcheung.xime.settings.LetterLanguage.VIETNAMESE && !afterGlide) {
                        val typed = if (isShifted || autoCaps) key.uppercase().takeIf { it.length == 1 } ?: key else key.lowercase()
                        val word = current.pendingEnglishText
                        val telex = vietnameseTelex.type(word, typed[0])
                        if (telex != word + typed) {
                            if (service.replaceBeforeCursor(word, telex)) {
                                englishCompletionSequence.incrementAndGet()
                                val replaced = current.copy(pendingEnglishText = telex, glidedWord = "")
                                englishCompletionPending = replaced.pendingEnglishText.takeIf { replaced.englishReplaceSupported && !service.isSecretEditor() }
                                service.candidateState.value = replaced
                                return@withEditor replaced
                            }
                            vietnameseTelex.reset()
                        }
                    }
                    val next = commitEnglishLetter(current, key, isShifted || autoCaps,
                        service::supportsEnglishCandidateReplace, afterGlide = afterGlide,
                        completionOn = SettingsPreferences.isSmartPredictionEnabled(service)) {
                        service.commitTextAndPredict(it, isPaste = false, allowPrediction = false).accepted
                    }
                    if (next != null) {
                        englishAutoCorrectTracker.finishUndoneTracking()
                        englishCompletionSequence.incrementAndGet()
                        if (current.pendingEnglishText.isEmpty() || afterGlide) englishCompletionCache.clear()
                        englishCompletionPending = next.pendingEnglishText.takeIf { next.englishReplaceSupported && !service.isSecretEditor() }
                        val holdPreviousSuggestions = !afterGlide && !emailDomainTyping &&
                            current.pendingEnglishText.isNotEmpty() && !next.englishCompletionOff &&
                            current.associationCandidates.isNotEmpty()
                        val preHit = precomputed?.takeIf { it.first == next.pendingEnglishText && englishCompletionPending != null }?.second
                        val cachedResult = if (preHit != null) {
                            cachedEnglishCompletions(next.pendingEnglishText)
                            englishCompletionCache[next.pendingEnglishText] = preHit
                            preHit
                        } else if (englishCompletionPending != null) {
                            cachedEnglishCompletions(next.pendingEnglishText)
                        } else null
                        if (cachedResult != null) {
                            pendingEnglishAutoCorrection = cachedResult.autoCorrection?.let { next.pendingEnglishText to it }
                            englishInFlight = null
                            englishCompletionPending = null
                            needsAsyncCompletions = false
                        }
                        val cachedAutoWord = if (cachedResult != null && isAutoCorrectContextEligible(next.pendingEnglishText, next, hardwareEvent = null)) {
                            englishAutoCorrectTracker.canAutoCorrect(next.pendingEnglishText, cachedResult.autoCorrection, isEligibleContext = true)?.word
                        } else null
                        val firstPending = englishCompletionPending != null && cachedResult == null &&
                            (current.pendingEnglishText.isEmpty() || afterGlide || current.englishFirstCompletionPending) && !emailDomainTyping
                        val updatingBar = englishCompletionPending != null && cachedResult == null &&
                            !firstPending && !emailDomainTyping && !next.englishCompletionOff &&
                            com.kingzcheung.xime.association.AssociationService.isReady()
                        service.candidateState.value = next.copy(
                            englishFirstCompletionPending = firstPending,
                            englishCompletionUpdating = updatingBar,
                            associationCandidates =
                            if (next.englishReplaceSupported && !service.isSecretEditor()) {
                                cachedResult?.words
                                    ?: if (holdPreviousSuggestions) current.associationCandidates else next.associationCandidates
                            } else next.associationCandidates,
                            englishAutoCorrectionWord = cachedAutoWord,
                            englishCorrectionWords = cachedResult?.correctionWords ?: emptySet(),
                            englishPins = cachedResult?.pins.orEmpty(),
                        )
                    }
                    // 打邮箱后缀：只给开头对得上的后缀，不出英文补全；都对不上了照常出英文补全。
                    // 按光标前的整段后缀筛（打了点以后 qq.c 的 c 才是一个新词）。
                    val domains = if (next != null && emailDomainTyping && next.englishReplaceSupported && !service.isSecretEditor())
                        EmailSuffixes.suggestions(runCatching {
                            service.currentInputConnection?.getTextBeforeCursor(EmailSuffixes.CONTEXT_LENGTH, 0)
                        }.getOrNull()) else emptyList()
                    if (next != null && domains.isNotEmpty()) {
                        englishCompletionPending = null
                        needsAsyncCompletions = false
                        service.candidateState.value = next.copy(
                            associationCandidates = domains,
                            englishFirstCompletionPending = false,
                            englishCompletionUpdating = false,
                        )
                        return@withEditor null
                    }
                    next
                }
                if (next != null && needsAsyncCompletions) requestEnglishCompletions(next)
                return@command
            }
            // 给着邮箱后缀时接着打的数字（中文键盘下还有字母）：对得上某个后缀就原样上屏、筛后缀，不进拼音。
            if (hardwareEvent == null && schemeCode == null && !mergedKey && typesEmailDomainKey(key) &&
                withEditor { commitEmailDomainKey(if (isShifted) key.uppercase() else key) }) return@command
            // 下面会先清掉联想（含邮箱后缀）；数字键盘走计算器那条路时要知道按键前是不是正给着后缀。
            val startsChineseComposition = key.length == 1 && (
                key[0] in 'a'..'z' || key[0] in 'A'..'Z' ||
                    (isT9Schema(service.uiState.value.currentSchemaId) && key[0] in '2'..'9')
                )
            if (startsChineseComposition &&
                !service.uiState.value.isAsciiMode && service.isChineseMode &&
                SettingsPreferences.isRestorePreviousAssociationsEnabled(service) &&
                service.rimeEngine.compositionActiveForDeletion() == false) {
                previousAssociations = withEditor { capturePreviousAssociations(service.candidateState.value) }
            }
            val priorCandidates = service.candidateState.value
            val emailSuffixesShown = EmailSuffixes.isSuggestionList(priorCandidates.associationCandidates)
            // Keep the old frame until the first pinyin/double-pinyin result can replace it in one UI update.
            val deferAssociationClear = hardwareEvent == null && !isShifted && !mergedKey && !service.uiState.value.isAsciiMode &&
                service.uiState.value.inputProfile.scheme in setOf(
                    com.kingzcheung.xime.settings.InputScheme.PINYIN,
                    com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN,
                ) &&
                key.length == 1 && key[0] in 'a'..'z' && !priorCandidates.isComposing && priorCandidates.inputText.isEmpty() &&
                priorCandidates.associationCandidates.isNotEmpty() && !emailSuffixesShown &&
                !priorCandidates.isShowingRecentClipboard && !priorCandidates.isDigitPhraseList
            // Most composing keys have nothing to clear. Do not make every key wait
            // for a Main round trip before it can even reach the decoder.
            if (key.length == 1) {
                val hadPendingPrediction = service.predictionManager.hasPendingPrediction
                // Also invalidate not-yet-started prediction callbacks. Checking only
                // isPending would let a previous commit post a prediction after this key.
                service.predictionManager.invalidatePendingPredictions()
                if (!deferAssociationClear && (hadPendingPrediction || service.candidateState.value.associationCandidates.isNotEmpty())) {
                    val assocT0 = if (KeyLatencyProbe.enabled) System.nanoTime() else 0L
                    withEditor {
                        service.predictionManager.invalidatePendingPredictions()
                        service.candidateState.value = service.candidateState.value.copy(associationCandidates = emptyList())
                    }
                    if (assocT0 != 0L) KeyLatencyProbe.recordAssocWe(System.nanoTime() - assocT0)
                }
            }
            // Literal English input has no decoder work and must not wait for its lock.
            // 外接键盘同样接通标准 QWERTY 邻键纠错（跟随全局邻键/双拼纠错设置，不依赖触屏落点采样）。
            val geometry = letterNeighbors
            val activeNeighborMap = if (hardwareEvent == null) {
                if (geometry.first == service.uiState.value.currentSchemaId) geometry.second else ""
            } else {
                val prefs = SettingsPreferences.getPrefsPublic(service)
                val neighborOn = prefs.getBoolean("neighbor_correction", true)
                val dpOn = prefs.getBoolean(com.kingzcheung.xime.settings.SpellingPatches.DOUBLE_PINYIN_CORRECTION_KEY, false)
                val isDouble = service.uiState.value.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN
                com.kingzcheung.xime.keyboard.letterNeighborsForEngine(
                    com.kingzcheung.xime.keyboard.standardQwertyLetterNeighbors(),
                    neighborCorrection = !service.uiState.value.isAsciiMode && neighborOn,
                    doublePinyin = isDouble,
                    doublePinyinCorrection = dpOn,
                )
            }
            service.rimeEngine.setNeighborMap(activeNeighborMap)
            val tapSpatialEligible = activeNeighborMap.isNotEmpty() && hardwareEvent == null && !fromGlide && !mergedKey
            if (tapSpatialEligible) warmUpTapCalibrationIfNeeded() else clearTapSpatial()
            // 设置页的候选开关（中英混输、繁体输出、时间日期、表情、符号名、希腊字母、生僻字）：设置一变已由
            // XimeInputMethodService 的设置监听立刻写进引擎；Rime 选项随会话重建而清零，按键前再补一次。
            // 只在变了时写，免得每键触发选项通知；九键数字键也走这里。
            if (key.length == 1 && key[0].isLetterOrDigit()) {
                val optsT0 = if (KeyLatencyProbe.enabled) System.nanoTime() else 0L
                service.sessionController.applyCandidateOptions()
                if (optsT0 != 0L) KeyLatencyProbe.recordOpts(System.nanoTime() - optsT0)
            }
            if (schemeCode != null) {
                // 第三方方案的符号编码键（#87）：先交给 Rime；方案没处理再按空闲时的标点规则上屏。
                val result = service.rimeEngine.processQueuedKeyAndGetResult(schemeCode[0].code, 0)
                if (result.processed) {
                    if (result.committedText.isNotEmpty()) withEditor { service.commitText(result.committedText) }
                    sendTransformedResult(result)
                } else service.textCommit.literalSubmission(key,
                    hardware = hardwareEvent != null)?.invoke()
                return@command
            }
            if (service.japaneseInputController.handleKey(key, isShifted)) return@command
            val state = service.uiState.value
            val candState = service.candidateState.value
            var needsUIUpdate = false
            var pendingResult: com.kingzcheung.xime.rime.RimeProcessResult? = null
            var committedText: String? = null

            if (!state.isAsciiMode && state.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.ZHUYIN &&
                routeZhuyinKey(key, hardwareEvent)) return@command
            
            when (key) {
                "clear_composition" -> {
                    // 只清输入态（预编辑/候选/联想/partial 累积/计算器/左栏），不动已上屏文本。
                    // 清理逻辑见 clearInputStateForKeys()（与 clear_all 输入态分支共用）。
                    val keepClipboardBar = com.kingzcheung.xime.clipboard.clipboardBarKeepsOnDelete(service)
                    val toRestore = previousAssociations.takeIf { candState.isComposing || candState.inputText.isNotEmpty() }
                    clearInputStateForKeys(preserveClipboard = keepClipboardBar)
                    if (toRestore != null) withEditor { restorePreviousAssociations(toRestore) }
                    else if (keepClipboardBar) withEditor {
                        service.syncRecentClipboardPreview(allowDuringActiveCommand = true)
                    }
                }
                "clear_candidates_and_associations" -> {
                    // 显式清空候选与联想：不恢复旧联想，绝不改动宿主正文。
                    val keepClipboardBar = com.kingzcheung.xime.clipboard.clipboardBarKeepsOnDelete(service)
                    clearInputStateForKeys(preserveClipboard = keepClipboardBar)
                    needsUIUpdate = true
                }
                "clear_all", "clear_composition_undoable" -> {
                    // 上滑清空 = 多次退格快捷方式（对标主流输入法）：输入态只清输入态，空闲态清空全部已上屏。
                    // 引擎繁忙时不把未知状态当成空闲，更不能清正文。
                    if (service.rimeEngine.compositionActiveForDeletion() == null) return@command
                    // 「打字中清空整个输入框」（默认关）：打字中也直接清整个输入框，没上屏的拼音丢掉，撤回只放回输入框原来的字。
                    val clearPrefs = com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(service)
                    val wholeField = clearPrefs.getBoolean(
                        com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CLEAR_ALL_WHILE_COMPOSING_KEY, false)
                    // 「只清空光标前的内容」（默认开）：清输入框时光标后的字留着。
                    val beforeOnly = clearPrefs.getBoolean(
                        com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences.CLEAR_BEFORE_CURSOR_ONLY_KEY, true)
                    // 「退格直接删字」同时管滑动清空（原「滑动清空时跳过联想」11-08 并入）。
                    val skipAssociation = SettingsPreferences.isDeleteSkipsAssociation(service)
                    val keepClipboardBar = com.kingzcheung.xime.clipboard.clipboardBarKeepsOnDelete(service)
                    val scope = if (key == "clear_composition_undoable") ClearAllScope.COMPOSITION
                        else ClearAllScope.of(
                            hasInputState(
                                candState,
                                includeAssociation = !skipAssociation,
                                includeClipboard = !keepClipboardBar,
                            ),
                            wholeField,
                        )
                    service.lastClearedComposition = null
                    service.rimeEngine.discardClearUndo()
                    val savedPartials = service.t9PartialSegments.toList()
                    val selectedCount = service.uiState.value.t9RightCandidateSelectedCount
                    val selectedPinyin = service.uiState.value.t9SelectedCandidatePinyin
                    val savedComposition = scope.composition && candState.pendingEnglishText.isEmpty() &&
                        !service.isSecretEditor() && service.rimeEngine.saveClearUndo()
                    // 清的是焦点所在的框：键盘自己的输入框（新增固定等）有焦点时清它，不清后面应用的框。
                    service.lastClearedTarget = service.uiState.value.inputTarget
                    // 清空比之前的左右滑删字新，撤回放回的是这次清空。
                    service.lastSwipeDelete = null
                    if (!scope.field) {
                        service.lastClearedDocument = null
                        // 输入态：只清输入态（等价于 clear_composition），并记录带锚点的 lastClearedText 供下滑撤回。
                        // 需在 clearInputStateForKeys() 之前记录（该函数会清空 preeditText/inputText）。
                        val pendingEnglish = candState.pendingEnglishText
                        var clearedPlainText = ""
                        if (pendingEnglish.isNotEmpty()) {
                            // 直接上屏模式：英文编码已逐字落盘，"清输入态"需回删屏上对应字符；
                            // 校验光标前文本一致才删除并记录撤回，否则只清状态不动已上屏文本。
                            val removed = withEditor {
                                val ic = service.editorConnection() ?: return@withEditor false
                                val before = runCatching {
                                    ic.getTextBeforeCursor(pendingEnglish.length, 0)?.toString()
                                }.getOrNull()
                                before == pendingEnglish && ic.deleteSurroundingText(pendingEnglish.length, 0)
                            }
                            if (removed) clearedPlainText = pendingEnglish
                        } else {
                            // 撤回重放用 inputText（原始键入串）：preeditText 现为带回显分隔符的
                            // 展示串（如 ni'hao），上屏必须无分隔符版本。T9 时 inputText 为合成显示态，
                            // 与 preeditText 同值，行为不变。
                            clearedPlainText = if (key == "clear_composition_undoable") "" else candState.inputText
                        }
                        val toRestore = previousAssociations.takeIf {
                            pendingEnglish.isEmpty() && (candState.isComposing || candState.inputText.isNotEmpty())
                        }
                        clearInputStateForKeys(preserveClipboard = keepClipboardBar)
                        if (clearedPlainText.isNotEmpty() && !service.isSecretEditor()) {
                            service.lastClearedText = clearedPlainText
                            service.lastClearedTextAnchor = withEditor {
                                runCatching {
                                    val ic = service.editorConnection() ?: return@runCatching null
                                    val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return@runCatching null
                                    val after = ic.getTextAfterCursor(64, 0)?.toString() ?: return@runCatching null
                                    if (!ic.getSelectedText(0).isNullOrEmpty()) return@runCatching null
                                    ClearedTextAnchor(clearedPlainText, service.uiState.value.inputSessionId, ic, before, after)
                                }.getOrNull()
                            }
                        } else {
                            service.lastClearedText = ""
                            service.lastClearedTextAnchor = null
                        }
                        if (toRestore != null) withEditor { restorePreviousAssociations(toRestore) }
                        else if (keepClipboardBar) withEditor {
                            service.syncRecentClipboardPreview(allowDuringActiveCommand = true)
                        }
                    } else {
                        // 直接上屏的英文已经在输入框里，跟着下面整框一起删、一起撤回，这里不单独回删。
                        // 输入框本来是空的（只有拼音）时，撤回照原来一样放回拼音。
                        service.predictionManager.invalidatePendingPredictions()
                        val composedText = if (scope.composition && candState.pendingEnglishText.isEmpty()) candState.inputText else ""
                        if (scope.composition) clearInputStateForKeys(preserveClipboard = keepClipboardBar)
                        // 空闲态：清空整个输入框（光标前、选区、光标后），记下来供下滑撤回原位恢复。
                        service.calculatorEngine.clear()
                        updateCalculatorCandidates()
                        // 清空 partial 累积，避免残留词被 buildT9DisplayState 拼进下一轮 preedit。
                        service.t9PartialSegments.clear()
                        endQueuedComposition()
                        service.sessionController.resetGlideTracking()
                        val curAfterCalc = service.candidateState.value
                        val keepClipboardNow = keepClipboardBar && curAfterCalc.isShowingRecentClipboard
                        service.candidateState.value = curAfterCalc.copy(
                            candidates = if (keepClipboardNow) curAfterCalc.candidates else emptyList(),
                            candidateComments = emptyList(),
                            associationCandidates = emptyList(),
                            favoriteMatches = emptyList(),
                            pendingEnglishText = "",
                            englishFirstCompletionPending = false,
                            inputText = "",
                            isComposing = false,
                            glideUnderlineRanges = emptyList(),
                            isShowingRecentClipboard = keepClipboardNow,
                            clipboardImage = if (keepClipboardNow) curAfterCalc.clipboardImage else null,
                            clipboardExtractedCount = if (keepClipboardNow) curAfterCalc.clipboardExtractedCount else 0,
                            clipboardDualItems = if (keepClipboardNow) curAfterCalc.clipboardDualItems else false,
                            smsVerificationCode = if (keepClipboardNow) curAfterCalc.smsVerificationCode else null,
                            candidateActions = emptyList()
                        )
                        var rejected: String? = null
                        withEditor {
                            service.lastClearedText = ""
                            service.lastClearedTextAnchor = null
                            service.lastClearedDocument = null
                            rejected = rejectedCommitBefore(clearing = true)
                            service.editorConnection()?.let { ic ->
                                service.noteKeyboardVoiceDeletion()
                                if (!service.uiState.value.inputTarget.isInternal) service.endComposingInputBox()
                                val limit = XimeInputMethodService.SAFE_TEXT_LIMIT
                                val document = ic.readDocumentForClear(limit) ?: return@let
                                service.lastClearedDocument = ic.clearDocument(document, limit,
                                    stillCurrent = { service.editorConnection() === ic }, beforeOnly = beforeOnly)
                            }
                            if (service.lastClearedDocument == null && composedText.isNotEmpty() && !service.isSecretEditor()) {
                                service.lastClearedText = composedText
                                service.lastClearedTextAnchor = runCatching {
                                    val ic = service.editorConnection() ?: return@runCatching null
                                    val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return@runCatching null
                                    val after = ic.getTextAfterCursor(64, 0)?.toString() ?: return@runCatching null
                                    if (!ic.getSelectedText(0).isNullOrEmpty()) return@runCatching null
                                    ClearedTextAnchor(composedText, service.uiState.value.inputSessionId, ic, before, after)
                                }.getOrNull()
                            }
                        }
                        rejected?.let(::unlearnRejectedCommit)
                        if (keepClipboardBar) withEditor {
                            service.syncRecentClipboardPreview(allowDuringActiveCommand = true)
                        }
                    }
                    if (savedComposition) {
                        val saved = withEditor {
                            runCatching {
                                val ic = service.editorConnection() ?: return@runCatching null
                                val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return@runCatching null
                                val after = ic.getTextAfterCursor(64, 0)?.toString() ?: return@runCatching null
                                if (!ic.getSelectedText(0).isNullOrEmpty()) return@runCatching null
                                ClearedComposition(service.uiState.value.inputSessionId, ic, before, after,
                                    service.rimeEngine.currentCandidateRevision(), savedPartials, selectedCount, selectedPinyin)
                            }.getOrNull()
                        }
                        if (saved != null) {
                            service.lastClearedComposition = saved
                            service.lastClearedText = ""
                            service.lastClearedTextAnchor = null
                        } else service.rimeEngine.discardClearUndo()
                    }
                }
                "undo_clear" -> {
                    // 下滑撤回 = 撤销最近一次删除事务（连删优先于清空），仅空闲态有效；
                    // 每次下滑只尝试最近一次事务：连删撤回失效即止，绝不回退到更旧的清空记录。
                    val swiped = service.lastSwipeDelete.takeUnless { hasInputState(candState) }
                    if (swiped != null) {
                        if (withEditor { swiped.undo() }) {
                            service.lastSwipeDelete = null
                        }
                    } else if (!hasInputState(candState) && service.lastClearedTarget == service.uiState.value.inputTarget) {
                        val composition = service.lastClearedComposition
                        if (composition != null) {
                            val ready = withEditor {
                                runCatching {
                                    val ic = service.editorConnection()
                                    ic === composition.connection && service.uiState.value.inputSessionId == composition.session &&
                                        ic.getTextBeforeCursor(64, 0)?.toString() == composition.before &&
                                        ic.getTextAfterCursor(64, 0)?.toString() == composition.after &&
                                        ic.getSelectedText(0).isNullOrEmpty()
                                }.getOrDefault(false)
                            }
                            if (!ready || !service.rimeEngine.isCandidateRevisionCurrent(composition.revision)) return@command
                            val document = service.lastClearedDocument
                            if (document != null && !withEditor {
                                    composition.connection.restoreDocument(document, XimeInputMethodService.SAFE_TEXT_LIMIT)
                                }) return@command
                            val result = service.rimeEngine.restoreClearUndo(composition.revision) ?: return@command
                            val transformed = service.candidateTransform.transformFor(result)
                            service.lastClearedComposition = null
                            service.lastClearedDocument = null
                            service.t9PartialSegments.clear()
                            service.t9PartialSegments.addAll(composition.partialSegments)
                            withEditor {
                                service.uiState.value = service.uiState.value.copy(
                                    t9RightCandidateSelectedCount = composition.selectedCount,
                                    t9SelectedCandidatePinyin = composition.selectedPinyin)
                                if (isT9Schema(service.uiState.value.currentSchemaId))
                                    service.t9Controller.refreshAfterPreeditEdit()
                                service.sessionController.updateUIWithResult(
                                    transformed?.let { result.copy(candidates = it.candidates.toTypedArray()) } ?: result,
                                    transformed?.actions ?: emptyList())
                            }
                            return@command
                        }
                        val textAnchor = service.lastClearedTextAnchor
                        val document = service.lastClearedDocument
                        if (document != null) withEditor {
                            // 整框清空的撤回：原位放回、光标回原处；清空后输入框被改过就不放（审计 F06）。
                            val ic = service.editorConnection() ?: return@withEditor
                            if (ic.restoreDocument(document, XimeInputMethodService.SAFE_TEXT_LIMIT)) service.lastClearedDocument = null
                        } else if (textAnchor != null) {
                            val restored = withEditor {
                                val ic = service.editorConnection() ?: return@withEditor false
                                val matches = runCatching {
                                    ic === textAnchor.connection &&
                                        service.uiState.value.inputSessionId == textAnchor.session &&
                                        ic.getTextBeforeCursor(64, 0)?.toString() == textAnchor.before &&
                                        ic.getTextAfterCursor(64, 0)?.toString() == textAnchor.after &&
                                        ic.getSelectedText(0).isNullOrEmpty()
                                }.getOrDefault(false)
                                // newCursorPosition=1：光标停在撤回内容末尾；仅写入成功后消费快照。
                                matches && ic.commitText(textAnchor.text, 1)
                            }
                            if (restored) {
                                service.lastClearedText = ""
                                service.lastClearedTextAnchor = null
                            }
                        }
                    }
                    needsUIUpdate = true
                }
                "enter" -> {
                    service.calculatorEngine.clear()
                    val japaneseResult = service.rimeEngine.processJapaneseEnterIfComposing()
                    if (japaneseResult != null) {
                        if (japaneseResult.committedText.isNotEmpty()) {
                            withEditor { service.commitText(japaneseResult.committedText) }
                        }
                        if (japaneseResult.processed || japaneseResult.committedText.isNotEmpty()) {
                            sendTransformedResult(japaneseResult)
                        }
                        return@command
                    }
                    // 注音（大千）屏幕键盘打字中按回车：上屏高亮的候选，和实体键盘回车一样。
                    if (ZhuyinKeys.enterSelectsCandidate(zhuyin = hardwareEvent == null && zhuyinHardwareActive(),
                            composing = candState.isComposing, candidateCount = candState.candidates.size)) {
                        selectCandidateAsync(candState.spaceCandidateIndex(state.inputProfile), snapshot = candState)
                        return@command
                    }
                    val engineInput = service.rimeEngine.getInput()
                    // UI publication may lag the FIFO. Enter consumes unfinished input;
                    // only a subsequent, idle Enter may invoke the editor action.
                    // 西班牙语的字母已逐字上屏，没有可提交的输入：回车照常换行或执行动作。
                    if (engineInput.isNotEmpty() || candState.isComposing ||
                        (!state.isAsciiMode && !state.inputProfile.typesLettersDirectly &&
                            candState.pendingEnglishText.isNotEmpty())) {
                        // T9 和 14 键提交屏上的解码拼音（T9 含 partial commit 累积），其他用 RIME input。
                        val isT9 = isT9Schema(state.currentSchemaId)
                        val input = rawCompositionCommitText(engineInput, candState.shownPreedit(state.inputProfile), isT9,
                            usesMergedLetterKeys(state.inputProfile.layout))
                        if (input.isNotEmpty()) {
                            val accepted = withEditor { service.submitText(input).accepted }
                            if (!accepted) return@command
                            // English typed by hand (Obsidian / astra) is offered again next time, dictionary or not.
                            if (!isT9 && supportsEnglishMemorySchema(state.currentSchemaId)) {
                                val rimeDir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(service)
                                val remembered = if (wordsAutoCapped && typesEnglishWords(state.inputProfile, state.isAsciiMode))
                                    spellingWithoutAutoCap(input) else input
                                // 无痕时不记新词，但删过的词回车打出来照样回到原位：只是从「排到后面」里拿掉，不记下打了什么。
                                if (com.kingzcheung.xime.settings.IncognitoState.active)
                                    com.kingzcheung.xime.settings.EnglishWordMemory.undemote(rimeDir, remembered)
                                else com.kingzcheung.xime.settings.EnglishWordMemory.remember(rimeDir, remembered)
                            }
                        }
                        // 同步清空，避免异步 postRimeJob 延迟导致后续 backspace 拿到旧状态。
                        if (isT9) service.t9PartialSegments.clear()
                        endQueuedComposition()
                        withEditor { service.endComposingInputBox() }
                        needsUIUpdate = true
                    } else {
                        val pendingWord = candState.pendingEnglishText
                        val wasAutoCapped = directEnglishAutoCapped
                        val wasGlided = candState.glidedWord.isNotEmpty()
                        directEnglishAutoCapped = false
                        if (pendingWord.isNotEmpty() && !wasGlided) {
                            recordFinishedDirectEnglishWord(pendingWord, wasAutoCapped, picked = false)
                        }
                        SentenceEditPairLearning.discardSession(state.inputSessionId)
                        service.rimeEngine.clearComposition()
                        withEditor {
                            val quickSendTarget = targetSnapshot.target as? InputTarget.QuickSend
                            if (quickSendTarget != null) {
                                if (!quickSendTarget.englishMemory && !quickSendTarget.code &&
                                    service.isEditorTargetCurrent(targetSnapshot)
                                ) {
                                    quickSendTarget.editText()?.requestFocus()
                                    service.submitText("\n")
                                }
                            } else if (service.isEditorTargetCurrent(targetSnapshot)) {
                                performIdleEnter()
                            }
                        }
                    }
                    withEditor {
                        service.sessionController.resetGlideTracking()
                        val curState = service.candidateState.value
                        val keepClipboard = curState.isShowingRecentClipboard && !candState.isComposing && engineInput.isEmpty()
                        service.candidateState.value = curState.copy(
                            inputText = "",
                            preeditText = "",
                            pendingEnglishText = "",
                            candidates = if (keepClipboard) curState.candidates else emptyList(),
                            candidateComments = if (keepClipboard) curState.candidateComments else emptyList(),
                            associationCandidates = emptyList(),
                            englishCompletionUpdating = false,
                            englishAutoCorrectionWord = null,
                            englishCorrectionWords = emptySet(),
                            isComposing = false,
                            glideUnderlineRanges = emptyList()
                        )
                        if (isT9Schema(state.currentSchemaId)) {
                            service.t9Controller.resetDisplayAfterCommit()
                            service.uiState.value = service.uiState.value.copy(
                                t9RightCandidateSelectedCount = 0,
                                t9SelectedCandidatePinyin = ""
                            )
                        }
                        if (!candState.isComposing && engineInput.isEmpty()) {
                            englishAutoCapSuppression.clear()
                            // 不凭 Enter 按键事件强行点亮 Shift（单行搜索/发送框并未插入换行），交由实际光标状态判断。
                            syncEnglishAutoShift()
                        }
                    }
                }
                "space" -> {
                    if (spaceSnapshot != null) {
                        if (!spaceSnapshot.isComposing) withEditor {
                            if (spaceSnapshot.hasSameSelectionSource(service.candidateState.value) &&
                                spaceSnapshot.associationCandidates == service.candidateState.value.associationCandidates) {
                                selectAssociation(spaceSnapshot.focusedT9AssociationIndex ?: return@withEditor)
                            }
                        } else if (!withEditor { commitHeldCandidateEnglish(spaceSnapshot, spaceSnapshot.highlightedCandidateIndex) }) {
                            selectCandidateAsync(spaceSnapshot.highlightedCandidateIndex, snapshot = spaceSnapshot)
                        }
                        return@command
                    }
                    val pendingEnglish = candState.pendingEnglishText

                    if (pendingEnglish.isNotEmpty()) {
                        val wasAutoCapped = directEnglishAutoCapped
                        val wasGlided = candState.glidedWord.isNotEmpty()
                        val autoFix = resolveEnglishAutoCorrection(pendingEnglish, candState, hardwareEvent)
                            ?: resolveDeterministicCapitalization(pendingEnglish, candState, hardwareEvent)
                        directEnglishAutoCapped = false
                        pendingEnglishAutoCorrection = null
                        englishInFlight = null
                        englishAutoCorrectTracker.finishUndoneTracking()
                        // 直接上屏模式：若开启自动纠正且存在高把握纠错词，原位替换为正确词+空格；否则照旧只提交空格。
                        val autoReplaced = withEditor {
                            englishAutoCapSuppression.clear()
                            val replaced = autoFix != null &&
                                replaceEnglishWordInEditor(pendingEnglish, "${autoFix.word} ")
                            if (!replaced) {
                                service.commitText(" ")
                            }
                            val nextWordSeed = if (hardwareEvent == null) {
                                if (replaced && autoFix != null) autoFix.word.substringAfterLast(' ') else pendingEnglish
                            } else null
                            val willFetchNext = nextWordSeed != null && canRequestEnglishNextWords(nextWordSeed)
                            englishNextWordList = null
                            englishNextWordAnchor = null
                            service.candidateState.value = service.candidateState.value.copy(
                                pendingEnglishText = "",
                                glidedWord = "",
                                associationCandidates = emptyList(),
                                englishCompletionUpdating = false,
                                englishAutoCorrectionWord = null,
                                englishCorrectionWords = emptySet(),
                                englishPins = emptyList(),
                                englishNextWordsPending = willFetchNext,
                            )
                            syncEnglishAutoShift()
                            replaced
                        }
                        if (autoReplaced && autoFix != null) {
                            val rimeDir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(service)
                            service.serviceScope.launch(Dispatchers.IO) {
                                runCatching { com.kingzcheung.xime.settings.EnglishWordMemory.discardObserved(rimeDir, pendingEnglish) }
                            }
                            englishAutoCorrectTracker.armUndo(
                                AutoCorrectUndoState(
                                    originalTyped = pendingEnglish,
                                    correctedWord = autoFix.word,
                                    committedText = "${autoFix.word} ",
                                    sessionId = state.inputSessionId,
                                    wasAutoCapped = wasAutoCapped,
                                )
                            )
                            if (hardwareEvent == null) requestEnglishNextWords(autoFix.word.substringAfterLast(' '))
                        } else {
                            if (!wasGlided && autoFix == null) recordFinishedDirectEnglishWord(pendingEnglish, wasAutoCapped, picked = false)
                            if (hardwareEvent == null) requestEnglishNextWords(pendingEnglish)
                        }
                    } else {
                        val liveSpaceResult = if (!candState.isComposing &&
                            !isT9Schema(state.currentSchemaId) && !state.isAsciiMode &&
                            !service.rimeEngine.readQueuedComposition()?.input.isNullOrEmpty()
                        ) {
                            service.rimeEngine.readQueuedResult()?.takeIf { it.inputText.isNotEmpty() }
                        } else null
                        val effectiveSpaceCand = if (liveSpaceResult != null) {
                            candState.copy(
                                candidates = liveSpaceResult.candidates.map { it.text },
                                candidateComments = liveSpaceResult.candidates.map { it.comment.orEmpty() },
                                inputText = liveSpaceResult.inputText,
                                preeditText = liveSpaceResult.preeditText,
                                isComposing = true,
                                candidateActions = emptyList(),
                                engineRevision = liveSpaceResult.engineRevision,
                            )
                        } else candState
                        if (effectiveSpaceCand.isComposing) {
                            service.sessionController.cancelOmissionRefinement()
                            if (effectiveSpaceCand.candidates.isNotEmpty()) {
                                val index = effectiveSpaceCand.spaceCandidateIndex(state.inputProfile)
                                if (hardwareEvent != null || !withEditor { commitHeldCandidateEnglish(effectiveSpaceCand, index) }) {
                                    selectCandidateAsync(
                                        index,
                                        snapshot = effectiveSpaceCand,
                                        fromSpace = true,
                                        bypassDisplaySourceCheck = liveSpaceResult != null,
                                    )
                                }
                            } else {
                                val input = effectiveSpaceCand.inputText
                                if (input.isNotEmpty()) {
                                    withEditor {
                                        service.commitText(input)
                                        service.sessionController.resetGlideTracking()
                                        service.candidateState.value = service.candidateState.value.copy(
                                            inputText = "",
                                            preeditText = "",
                                            isComposing = false,
                                            glideUnderlineRanges = emptyList(),
                                            pendingEnglishText = "",
                                            candidates = emptyList(),
                                            candidateComments = emptyList(),
                                            associationCandidates = emptyList(),
                                            candidateActions = emptyList()
                                        )
                                    }
                                    if (!isT9Schema(state.currentSchemaId) && supportsEnglishMemorySchema(state.currentSchemaId)) {
                                        val rimeDir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(service)
                                        if (com.kingzcheung.xime.settings.IncognitoState.active)
                                            com.kingzcheung.xime.settings.EnglishWordMemory.undemote(rimeDir, input)
                                        else com.kingzcheung.xime.settings.EnglishWordMemory.remember(rimeDir, input)
                                    }
                                    endQueuedComposition()
                                    // T9模式：清空partialCommit累积文本，避免下一轮输入
                                    // preedit中残留上一轮的提交内容（如"看"→下一轮"看jihua"）
                                    if (isT9Schema(state.currentSchemaId)) {
                                        withEditor {
                                            service.t9PartialSegments.clear()
                                            service.t9Controller.resetDisplayAfterCommit()
                                            service.uiState.value = service.uiState.value.copy(
                                                t9RightCandidateSelectedCount = 0,
                                                t9SelectedCandidatePinyin = ""
                                            )
                                        }
                                    }
                                    needsUIUpdate = true
                                }
                            }
                        } else if (!state.isAsciiMode &&
                            hardwareEvent == null && SettingsPreferences.isSpaceCommitAssociationEnabled(service) &&
                            candState.associationCandidates.isNotEmpty() && !candState.isDeletionRecovery &&
                            // 打数字给的短语只能点选：数字后面按空格还是空格。
                            !candState.isDigitPhraseList &&
                            // 邮箱后缀只能点选：@ 后面按空格还是空格。
                            !EmailSuffixes.isSuggestionList(candState.associationCandidates)
                        ) {
                            // 空格上屏联想候选（中文模式 + 开关开启 + 联想候选存在）：上屏第一个联想词。
                            // 仅中文联想——英文模式此分支不生效，空格保持上屏空格字符；
                            // 连续联想模式：commitText 会自动触发下一轮推理（一直上屏一直推理）；
                            // 单次联想模式：先置抑制标志，上屏引发的那轮推理被跳过并清空联想候选。
                            val association = candState.associationCandidates.first()
                            withEditor {
                                if (SettingsPreferences.isSingleAssociationMode(service)) {
                                    service.predictionManager.suppressNextPredictionOnce()
                                }
                                service.commitTextAndPredict(association, isPaste = false, chained = true)
                            }
                        } else {
                            withEditor {
                                englishAutoCapSuppression.clear()
                                val spaceLiteral = service.textCommit.keyboardLiteral(" ")
                                captureAssociationsBeforeDirectCommit(spaceLiteral)
                                service.commitText(spaceLiteral)
                                if (service.candidateState.value.associationCandidates.isNotEmpty()) {
                                    service.candidateState.value = service.candidateState.value.copy(associationCandidates = emptyList())
                                }
                                syncEnglishAutoShift()
                            }
                        }
                    }
                }
                "word_separator" -> {
                    if (candState.isComposing || candState.inputText.isNotEmpty()) {
                        val result = service.rimeEngine.processQueuedKeyAndGetResult(0x27, 0)
                        if (result.processed) {
                            sendTransformedResult(result)
                        } else {
                            needsUIUpdate = true
                        }
                    } else {
                        needsUIUpdate = true
                    }
                }
                "shift" -> {
                }
                "mode_change" -> {
                }
                "ime_switch" -> {
                    // Preserve the existing immediate ASCII preview for the default behavior.
                    // A configured cycle/pair may select another native language and cannot invert ASCII.
                    val switchOptions = com.kingzcheung.xime.settings.LanguageSwitchPreferences.forRequest(
                        com.kingzcheung.xime.settings.LanguageSwitchPreferences.read(service), languageSwitchMode)
                    if (switchOptions.mode ==
                        com.kingzcheung.xime.settings.LanguageSwitchMode.CURRENT_ENGLISH) {
                        val state = service.uiState.value
                        val schemaId = service.rimeEngine.getCurrentSchema()
                        val nativeLanguageEnabled = com.kingzcheung.xime.settings.InputModes.languageOf(
                            schemaId, state.schemas) in com.kingzcheung.xime.settings.LanguagePreferences.enabled(service)
                        val optimisticTarget = if (nativeLanguageEnabled) !state.isAsciiMode else true
                        withEditor {
                            service.uiState.value = service.uiState.value.copy(isAsciiMode = optimisticTarget)
                            service.keyboardViewModel.dispatch(
                                com.kingzcheung.xime.ui.keyboard.KeyboardDispatchAction.AsciiModeChanged(optimisticTarget, schemaId)
                            )
                            // 乐观预览期切回非英文立即撤回自动 Shift；切进英文等权威 switchInputMethod 落定后再点亮，避免连点闪白。
                            if (!optimisticTarget) service.keyboardViewModel.applyAutoShift(false)
                        }
                    }
                    // 在 key-processing 线程上执行切换：toggleAsciiMode 阻塞等待 rimeLock
                    // （部署/维护持锁时排队，完成后自动切换），不在主线程阻塞避免 ANR。
                    val t0 = System.nanoTime()
                    FileLogger.i(XimeInputMethodService.TAG, "ime_switch dispatched, ui ascii=${service.uiState.value.isAsciiMode}, thread=${Thread.currentThread().name}")
                    if (!service.schemaController.switchInputMethod(useLanguageKeyPreference = true,
                            languageSwitchMode = languageSwitchMode)) {
                        // 失败后继续显示引擎的实际状态。
                        withEditor {
                            val actualAscii = service.rimeEngine.isAsciiMode()
                            service.uiState.value = service.uiState.value.copy(isAsciiMode = actualAscii)
                            service.keyboardViewModel.dispatch(
                                com.kingzcheung.xime.ui.keyboard.KeyboardDispatchAction.AsciiModeChanged(actualAscii, service.rimeEngine.getCurrentSchema())
                            )
                            syncEnglishAutoShift()
                        }
                    }
                    FileLogger.i(XimeInputMethodService.TAG, "ime_switch handled, total ${(System.nanoTime() - t0) / 1_000_000}ms (queue+rimeLock+main)")
                }
                "abc" -> {
                    service.calculatorEngine.clear()
                    updateCalculatorCandidates()
                }
                "number", "common_symbol" -> {
                    // Number/CommonSymbol 内部切换由 KeyboardView 的 key handler 处理
                }
                "emoji" -> {
                    withEditor {
                        service.commitText("😊")
                    }
                }
                else -> {
                    val isNumberKeyboard = service.keyboardViewModel.keyboardState.value is com.kingzcheung.xime.ui.keyboard.KeyboardLayoutState.Number
                    val isCommonSymbolKeyboard = service.keyboardViewModel.keyboardState.value is com.kingzcheung.xime.ui.keyboard.KeyboardLayoutState.CommonSymbol

                    val routeResult = com.kingzcheung.xime.calculator.routeCalculatorKey(
                        key = key,
                        isNumberKeyboard = isNumberKeyboard,
                        isCommonSymbolKeyboard = isCommonSymbolKeyboard,
                        calculatorEngine = service.calculatorEngine,
                    )
                    if (routeResult is com.kingzcheung.xime.calculator.CalculatorRouteResult.Handled) {
                        // 给着邮箱后缀时接着打的数字、点、减号是后缀的一部分（数字键盘以前不给后缀：@ 走这里直接上屏）。
                        // 这时候选栏已经在上面清掉了，按按键前记下的算。
                        val emailDomain = emailSuffixesShown
                        val literal = service.textCommit.keyboardLiteral(routeResult.commitText, numberPanel = isNumberKeyboard)
                        val panelCommit = if (isNumberKeyboard) {
                            service.textCommit.commitCandidateBeforePanelLiteral(literal)
                        } else null
                        withEditor {
                            if (panelCommit == null) {
                                captureAssociationsBeforeDirectCommit(literal)
                                service.commitText(literal)
                            }
                            if (panelCommit != false &&
                                (isNumberKeyboard || isCommonSymbolKeyboard) &&
                                com.kingzcheung.xime.calculator.CalculatorEngine.isCalculatorKey(key)
                            ) {
                                syncCalculatorWithEditor(literal)
                            }
                        }
                        // 数字键盘上打了字：收起候选栏里刚复制的内容（截图后才冒出来的图片也一样），和主键盘一打字就换成候选一样。
                        // 以前只有切到数字键盘那一下清，图片晚到或在数字键盘里截图时一直占着候选栏，数字进不去（#542）。
                        if (isNumberKeyboard && literal.isNotEmpty()) hideClipboardSuggestionsForTyping()
                        if (isNumberKeyboard || isCommonSymbolKeyboard) updateCalculatorCandidates()
                        // 数字键盘、常用符号面板打的 @：和主键盘一样给邮箱后缀（默认开），接着打的数字、点重新筛。
                        if (literal == "@" || literal == "＠" ||
                            emailDomain && literal.isNotEmpty() && literal.all { it == '.' || it == '-' || it in '0'..'9' })
                            offerEmailSuffixesAfterAt(literal.takeIf { it == "@" || it == "＠" })
                        // 数字键盘打的数字：对得上「我的短语」编码的短语放到候选栏（默认开）。
                        if (isNumberKeyboard && key.length == 1 && key[0] in '0'..'9') offerDigitPhrases()
                        needsUIUpdate = true
                        return@command
                    }

                    val pendingEnglish = candState.pendingEnglishText
                    
                    // 非计算器键清除计算器状态
                    if (!com.kingzcheung.xime.calculator.CalculatorEngine.isCalculatorKey(key)) {
                        if (service.calculatorEngine.isActive() || service.calculatorEngine.getCandidate() != null) {
                            service.calculatorEngine.clear()
                            updateCalculatorCandidates()
                        }
                    }

                    // 计算器模式：追踪数字、运算符（含 × ÷ ＋ －）、小数点与半/全角圆括号
                    if (com.kingzcheung.xime.calculator.CalculatorEngine.isCalculatorKey(key)) {
                        service.calculatorEngine.handleKey(key)
                        updateCalculatorCandidates()
                    }
                    
                    // 数字选词拦截（插件候选变换存在时）：数字键不进入引擎——rime 会自行选
                    // 引擎候选并返回 committedText，绕过插件候选；映射为对应位置显示候选的
                    // 点击（selectCandidateAsync 按 candidateActions 分流上屏）。
                    // actions 为空（无变换）时保持原生数字选词行为不变。
                    if (!state.isAsciiMode && candState.isComposing &&
                        key.length == 1 && key[0] in '1'..'9' &&
                        !(isRimeIceCapitalSchema(state.currentSchemaId) && isUnicodeCodeInput(candState.inputText)) &&
                        !continuesPhraseCode(key)
                    ) {
                        val actions = service.candidateState.value.candidateActions
                        val digitIndex = key[0] - '1'
                        if (actions.isNotEmpty() && digitIndex < service.candidateState.value.candidates.size) {
                            selectCandidateAsync(digitIndex)
                            return@command
                        }
                    }

                    // 所有按键统一经过 Rime 引擎
                    // 字母键不进入此分支（即使 pendingEnglish 非空），需要继续积累编码
                    // 英文模式（isAsciiMode）下非字母键（QWERTY 上滑的数字/符号、数字/符号面板）
                    // 直接上屏，不进入 Rime 引擎与 pendingEnglish 累积（上滑字符即输即上）。
                    if ((state.isAsciiMode || pendingEnglish.isNotEmpty()) && !key.matches(Regex("[a-zA-Z]"))) {
                        val finalKey = key
                        val wasAutoCapped = directEnglishAutoCapped
                        val wasGlided = candState.glidedWord.isNotEmpty()
                        val autoFix = (if (EnglishAutoCorrect.isAutoCorrectPunctuation(finalKey)) {
                            resolveEnglishAutoCorrection(pendingEnglish, candState, hardwareEvent, triggerPunctuation = finalKey)
                        } else null) ?: resolveDeterministicCapitalization(pendingEnglish, candState, hardwareEvent, triggerPunctuation = finalKey)
                        directEnglishAutoCapped = false
                        pendingEnglishAutoCorrection = null
                        englishInFlight = null
                        englishAutoCorrectTracker.finishUndoneTracking()
                        val autoReplaced = withEditor {
                            englishAutoCapSuppression.clear()
                            val replaced = autoFix != null &&
                                replaceEnglishWordInEditor(pendingEnglish, "${autoFix.word}$finalKey")
                            if (!replaced) {
                                // 直接上屏模式：pendingEnglish 对应字符已逐字落盘，只提交增量键值。
                                service.commitText(finalKey)
                                if (com.kingzcheung.xime.calculator.CalculatorEngine.isCalculatorKey(finalKey)) {
                                    syncCalculatorWithEditor(finalKey)
                                }
                            }
                            service.candidateState.value = service.candidateState.value.copy(
                                pendingEnglishText = "",
                                glidedWord = "",
                                associationCandidates = emptyList(),
                                englishCompletionUpdating = false,
                                englishAutoCorrectionWord = null,
                                englishCorrectionWords = emptySet(),
                            )
                            if (!replaced && service.calculatorEngine.isActive()) {
                                updateCalculatorCandidates()
                            }
                            syncEnglishAutoShift()
                            replaced
                        }
                        if (autoReplaced && autoFix != null) {
                            val rimeDir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(service)
                            service.serviceScope.launch(Dispatchers.IO) {
                                runCatching { com.kingzcheung.xime.settings.EnglishWordMemory.discardObserved(rimeDir, pendingEnglish) }
                            }
                            englishAutoCorrectTracker.armUndo(
                                AutoCorrectUndoState(
                                    originalTyped = pendingEnglish,
                                    correctedWord = autoFix.word,
                                    committedText = "${autoFix.word}$finalKey",
                                    sessionId = state.inputSessionId,
                                    wasAutoCapped = wasAutoCapped,
                                )
                            )
                        } else if (pendingEnglish.isNotEmpty() && !wasGlided && autoFix == null) {
                            recordFinishedDirectEnglishWord(pendingEnglish, wasAutoCapped, picked = false)
                        }
                        if (finalKey == "@" || finalKey == "＠") {
                            offerEmailSuffixesAfterAt(finalKey)
                        }
                    } else {
                        val isChinese = !state.isAsciiMode
                        val char = key
                        val japaneseCase = JapaneseTyping.usesKanaCase(state.currentSchemaId, state.isAsciiMode)
                        val keyCode = if (japaneseCase) JapaneseTyping.keyCode(key, isShifted) else if (mergedKey) service.rimeEngine.mergedLetterKeyCode(key[0]) else key.lowercase()[0].code
                        val mask = if (isShifted && !japaneseCase) KeyEvent.META_SHIFT_ON else 0
                        val isLetter = key.matches(Regex("[a-zA-Z]"))
                        val isShiftedChinese = isShifted && isChinese && isLetter && !japaneseCase

                        // 非 ASCII 可打印字符（全角符号/中文标点）：直接上屏，不进入 Rime 引擎。
                        // Rime processKey 只接受标准键码，全角键码（如 U+FF0F）无法识别会被静默
                        // 丢弃，导致中文模式下符号面板点击全角字符无输出（与 Trime onText 行为一致）。
                        if (char.isNotEmpty() && char.any { it.code > 0x7E }) {
                            committedText = char
                            needsUIUpdate = true
                        } else if (isShifted && !isLetter) {
                            if (char.length == 1) {
                                val charCode = char[0].code
                                val processed = service.rimeEngine.processKey(charCode, 0)
                                if (processed) {
                                    val result = service.rimeEngine.getProcessResult(processed)
                                    // commitText 不走 CONFLATED channel：channel 会覆盖丢弃未消费事件，
                                    // 快速打字时中间的 commitText 会被吞（吃键）。
                                    if (result.committedText.isNotEmpty()) {
                                        withEditor { service.commitText(result.committedText) }
                                    }
                                    sendTransformedResult(result) { if (service.calculatorEngine.isActive()) updateCalculatorCandidates() }
                                } else {
                                    committedText = char
                                    needsUIUpdate = true
                                }
                            } else {
                                committedText = char
                                needsUIUpdate = true
                            }
                        } else {
                            // 方案 A：局部修改确认后再输入新编码：
                            // - 关闭编码显示时先自动上屏，避免盲打看不到已确认前缀；
                            // - 有编码显示时原地推进新段，不上屏继续组句并吃前文上下文联想。
                            when (
                                resolveConfirmedSentenceEditAction(
                                    confirmed = confirmedSentenceEdit,
                                    hasConfirmedInComposition = hasConfirmedSentenceEditInComposition,
                                    sessionId = state.inputSessionId,
                                    schemaId = state.currentSchemaId,
                                    currentRevision = service.rimeEngine.currentCandidateRevision(),
                                    isChinese = isChinese,
                                    isEncodingKey = isLetter,
                                    preeditHidden = isPreeditHiddenForConfirmedSentenceEdit(),
                                )
                            ) {
                                ConfirmedSentenceEditAction.COMMIT_BEFORE_INPUT -> {
                                    commitConfirmedSentenceEditIfNeeded(state.inputSessionId, state.currentSchemaId)
                                    if (hasPendingCandidateCommit) return@command
                                }
                                ConfirmedSentenceEditAction.CONTINUE_IN_COMPOSITION -> {
                                    continueConfirmedSentenceEditIfNeeded(state.inputSessionId, state.currentSchemaId)
                                }
                                ConfirmedSentenceEditAction.NONE -> Unit
                            }
                            val activeCandState = service.candidateState.value
                            // 注：T9 数字键不经过此处（T9KeyboardLayout 直接调
                            // controller.onDigitPressed → applyComposition）。
                            // 统一 26 键触控 Shift 规则：
                            // - Shift 拖线滑到字母 / 一只手按住 Shift 另一只手点字母（HELD）、Shift 锁定状态（CAPS）：
                            //   直接上屏（不进组字、不触发联想），如有未上屏中文组字则优先上屏第一候选再接该字母（无候选时回退原码）。
                            // - 点按一次 Shift 后再点字母（SINGLE）：进入 Rime 组字（26 键全拼与 26 键双拼统一，
                            //   支持中英混输、英文词库大写及 Unicode 码 U2603）。
                            // 实体键盘保持原规则（Caps Lock 按下先上屏拼音，见 onKeyDown）。
                            val shiftLetterRoute = resolveTouchShiftLetterRoute(
                                schemaId = state.currentSchemaId,
                                isChinese = isChinese,
                                isLetter = isLetter,
                                isShifted = isShifted,
                                mergedKey = mergedKey,
                                hasT9Partial = service.t9PartialSegments.isNotEmpty(),
                                isHardware = hardwareEvent != null,
                                touchShiftMode = touchShiftMode,
                                externalCapitalInRime = isShiftedChinese && !mergedKey && externalCapitalInRime(char[0]),
                            )
                            if (shiftLetterRoute == TouchShiftLetterRoute.DIRECT_COMMIT) {
                                ExplicitLowercase.consume(char)
                                SentenceEditPairLearning.discardSession(state.inputSessionId)
                                commitDirectShiftLiteral(char)
                                return@command
                            }
                            val capitalsInRime = shiftLetterRoute == TouchShiftLetterRoute.COMPOSE_CAPITAL
                            // 其他方案（14 键合并键等）没有大写字母编码：触控锁定/按住 Shift 时同样优先上屏第一候选 + 字母；
                            // 其余路径保持原样连同大写字母上屏。
                            if (isShiftedChinese && !capitalsInRime && (service.rimeEngine.readQueuedComposition()?.input?.isNotEmpty() == true ||
                                    service.t9PartialSegments.isNotEmpty())) {
                                val touchDirectShift = hardwareEvent == null &&
                                    (touchShiftMode == com.kingzcheung.xime.viewmodel.ShiftMode.CAPS ||
                                        touchShiftMode == com.kingzcheung.xime.viewmodel.ShiftMode.HELD)
                                if (touchDirectShift) commitDirectShiftLiteral(char) else commitHardwareLiteral(char)
                                return@command
                            }
                            // 打着带数字的 Unicode 码（U2、U26）接着打 a–f 以外的字母：不是在打码，先把它原样上屏，
                            // 字母照常起新的编码（U2 kanle → U2看了）。先看屏上的编码，不是 U 起头就不读引擎。
                            if (isChinese && isLetter && !mergedKey && char[0] !in 'a'..'f' &&
                                activeCandState.inputText.firstOrNull() == 'U' && isRimeIceCapitalSchema(state.currentSchemaId) &&
                                service.rimeEngine.readQueuedInput()?.let(::isUnicodeCodeWithDigit) == true) {
                                if (!commitHardwareLiteral("")) return@command
                            }
                            // 英文单词方案开着「首字母大写」：句首打的第一个字母按大写进组字区，候选跟着首字母大写（Hello），
                            // 和英文直接输入同一规则（#311）；实体键盘、手动 Shift 不在此列，打到一半不再判断。
                            val preInput = service.rimeEngine.readQueuedInput().orEmpty()
                            val wordsFirstLetter = isLetter && !mergedKey && typesEnglishWords(state.inputProfile, state.isAsciiMode) &&
                                preInput.isEmpty()
                            val wordsSentenceCap = wordsFirstLetter && hardwareEvent == null && !isShifted &&
                                SettingsPreferences.getPrefsPublic(service).getBoolean(ENGLISH_SENTENCE_CAPS, true) &&
                                withEditor { capitalizeEnglishHere() }
                            if (wordsFirstLetter) {
                                wordsAutoCapped = wordsSentenceCap
                                service.rimeEngine.setOption("_cyime_autocap", wordsSentenceCap)
                            }
                            // 26 键/双拼/14 键中文起新输入时传入光标前最多 48 字，让整句词组模型重排参考前文语境。
                            if (preInput.isEmpty() && isChinese && !state.isAsciiMode && !isT9Schema(state.currentSchemaId)) {
                                val lctxT0 = if (KeyLatencyProbe.enabled) System.nanoTime() else 0L
                                var lctxHit: Boolean? = null
                                val leftCtx = withEditor {
                                    if (service.isSecretEditor()) null
                                    else {
                                        val read = readLeftContextForFirstKey(service, 48)
                                        if (lctxT0 != 0L) lctxHit = TrackedInputConnection.consumeLastBeforeCursorHit()
                                        read
                                    }
                                }
                                if (lctxT0 != 0L) KeyLatencyProbe.recordLeftCtx(System.nanoTime() - lctxT0, lctxHit)
                                service.rimeEngine.setLeftContext(leftCtx)
                            }
                            // 在 process_key 之前按当前引擎输入同步逐键落点证据，确保本次构造候选菜单立即可见。
                            val spatialChar = char.singleOrNull()?.lowercaseChar()
                            if (tapSpatialEligible && !state.isAsciiMode && !capitalsInRime && !wordsSentenceCap &&
                                spatialChar != null && (spatialChar in 'a'..'z' || spatialChar == '\'')) {
                                val encodedSpatial = tapSpatialBuffer.prepareForAppend(
                                    preInput,
                                    spatialChar,
                                    if (isShifted || spatialChar == '\'') null else tapSample,
                                )
                                service.rimeEngine.setTapSpatial(encodedSpatial)
                            } else {
                                clearTapSpatial()
                            }
                            val procT0 = if (KeyLatencyProbe.enabled) System.nanoTime() else 0L
                            val result = if (capitalsInRime || wordsSentenceCap) service.rimeEngine.processQueuedKeyAndGetResult(char.uppercase()[0].code, 0)
                                else service.rimeEngine.processQueuedKeyAndGetResult(keyCode, mask)
                            if (procT0 != 0L) KeyLatencyProbe.recordProcOnly(System.nanoTime() - procT0)
                            // 按 Rime 返回的真实 raw input 对齐/裁剪缓冲，防止拒键、自动提交或串改写造成错位。
                            if (tapSpatialEligible) {
                                service.rimeEngine.setTapSpatial(tapSpatialBuffer.reconcile(result.inputText))
                            } else {
                                clearTapSpatial()
                            }
                            if (result.processed) {
                                if (isShiftedChinese && !capitalsInRime && result.committedText != char) {
                                    SentenceEditPairLearning.discardSession(state.inputSessionId)
                                    service.rimeEngine.clearComposition()
                                    committedText = char
                                    needsUIUpdate = true
                                } else {
                                    val committed = result.committedText
                                    val capturesSingleCharAssoc = committed.length == 1 && !candState.isComposing &&
                                        candState.inputText.isEmpty() && !state.isAsciiMode && service.isChineseMode
                                    if (committed.isNotEmpty() && !capturesSingleCharAssoc) discardPreviousAssociations()
                                    if (state.isAsciiMode && committed.isNotEmpty() && result.inputText.isEmpty() && result.candidates.isEmpty()) {
                                        val current = activeCandState.pendingEnglishText
                                        val newPending = current + committed
                                        service.candidateState.value = service.candidateState.value.copy(pendingEnglishText = newPending)
                                        // 直接上屏模式：只提交 Rime 返回的增量字符（如智能引号转换结果），
                                        // 整段 pending 对应的文本已逐字上屏，不可重复提交。
                                        withEditor {
                                            service.commitText(committed)
                                        }
                                        sendTransformedResult(result) { if (service.calculatorEngine.isActive()) updateCalculatorCandidates() }
                                    } else {
                                        if (latencyKind == "letter" && result.inputText.isNotEmpty() && !result.isAsciiMode) {
                                            service.sessionController.recordTypedLetters(1, fromGlide = fromGlide)
                                        }
                                        if (committed.isNotEmpty()) {
                                            if (activeCandState.inputText.isNotEmpty()) {
                                                recordPersonalChineseGlideCommit(activeCandState.inputText, committed)
                                            }
                                            if (result.inputText.isEmpty() && !state.isAsciiMode) {
                                                recordConfirmedTapOffsets(tapSpatialBuffer.snapshotRawSamples())
                                            }
                                            withEditor {
                                                if (capturesSingleCharAssoc) captureAssociationsBeforeDirectCommit(committed)
                                                service.commitText(committed)
                                                if (com.kingzcheung.xime.calculator.CalculatorEngine.isCalculatorKey(committed)) {
                                                    syncCalculatorWithEditor(committed)
                                                }
                                            }
                                        }
                                        if (candState.isComposing && key.length == 1 && key[0].lowercaseChar() in 'a'..'z' &&
                                            !submittingGlide && personalChineseGlideLearningActive()) {
                                            com.kingzcheung.xime.glide.PersonalGlideCalibration.noteManualTypingAfterGlide(
                                                service.uiState.value.inputSessionId
                                            )
                                        }
                                        sendTransformedResult(result, clearPreviousAssociation = deferAssociationClear) { if (service.calculatorEngine.isActive()) updateCalculatorCandidates() }
                                        if ((committed == "@" || committed == "＠") && result.inputText.isEmpty()) {
                                            offerEmailSuffixesAfterAt(committed)
                                        }
                                    }
                                }
                            } else {
                                val isAscii = state.isAsciiMode
                                if (!candState.isComposing || isShiftedChinese) {
                                                    if (isAscii) {
                                                        val charToCommit = if (isShifted) char.uppercase() else char.lowercase()
                                                        val currentPending = candState.pendingEnglishText
                                                        val newPending = currentPending + charToCommit
                                                        // 英文直接上屏模式：字符不经 composing region，即输即落盘；
                                                        // pendingEnglishText 仅作编码记录（供联想与选中候选后回删替换校验）。
                                                        withEditor {
                                                            service.commitText(charToCommit)
                                                        }
                                                        service.candidateState.value = service.candidateState.value.copy(
                                                            pendingEnglishText = newPending,
                                                            associationCandidates = emptyList(),
                                                            englishReplaceSupported = service.supportsEnglishCandidateReplace()
                                                        )
                                                        needsUIUpdate = true
                                    } else {
                                        committedText = char
                                        needsUIUpdate = true
                                    }
                                } else {
                                    val candidateText = if (service.rimeEngine.selectCandidate(0)) {
                                        service.rimeEngine.commit()
                                    } else {
                                        ""
                                    }
                                    committedText = candidateText + char
                                    needsUIUpdate = true
                                }
                            }
                        }
                    }
                }
            }
            
            if (needsUIUpdate) {
                val result = pendingResult
                val textToCommit = committedText
                if (result != null) {
                    if (textToCommit != null) {
                        withEditor {
                            if (textToCommit.length == 1 && !candState.isComposing && candState.inputText.isEmpty()) {
                                captureAssociationsBeforeDirectCommit(textToCommit)
                            }
                            service.commitText(textToCommit)
                            if (com.kingzcheung.xime.calculator.CalculatorEngine.isCalculatorKey(textToCommit)) {
                                syncCalculatorWithEditor(textToCommit)
                            }
                        }
                    }
                    sendTransformedResult(result) {
                        if (service.calculatorEngine.isActive()) {
                            updateCalculatorCandidates()
                        }
                    }
                    if (textToCommit != null && (textToCommit.endsWith("@") || textToCommit.endsWith("＠")) && result.inputText.isEmpty()) {
                        offerEmailSuffixesAfterAt(textToCommit.takeLast(1))
                    }
                } else {
                    val capturedInputText = service.rimeEngine.getInput()
                    val capturedCandidates = service.rimeEngine.getCandidatesWithComments()
                    val capturedIsAscii = service.rimeEngine.isAsciiMode()
                    val capturedHasNext = service.rimeEngine.hasNextPage()
                    val capturedHasPrev = service.rimeEngine.hasPrevPage()
                    // 候选词变换（hotPath 插件能力）：内联刷新路径（无 RimeProcessResult），
                    // key-processing 线程同步调用；ascii 场景不变换（调用点语义与 transformFor 一致）
                    val transformed = if (capturedInputText.isNotEmpty() && !capturedIsAscii) {
                        service.candidateTransform.transform(
                            capturedInputText, "", capturedCandidates.toList(), capturedIsAscii, firstPage = !capturedHasPrev
                        )
                    } else {
                        null
                    }
                    val displayCandidates: List<com.kingzcheung.xime.rime.RimeCandidate> =
                        transformed?.candidates ?: capturedCandidates.toList()
                    if (textToCommit != null) {
                        withEditor {
                            if (textToCommit.length == 1 && !candState.isComposing && candState.inputText.isEmpty()) {
                                captureAssociationsBeforeDirectCommit(textToCommit)
                            }
                            service.commitText(textToCommit)
                            if (com.kingzcheung.xime.calculator.CalculatorEngine.isCalculatorKey(textToCommit)) {
                                syncCalculatorWithEditor(textToCommit)
                            }
                        }
                    }
                    publishUi {
                        val pendingEnglish = service.candidateState.value.pendingEnglishText
                        val (filteredTexts, filteredComments) = if (capturedIsAscii) {
                            val filtered = capturedCandidates.filterNot { candidate ->
                                candidate.text.any { it.code in 0x4E00..0x9FFF }
                            }
                            filtered.map { it.text } to filtered.map { it.comment }
                        } else {
                            displayCandidates.map { it.text } to displayCandidates.map { it.comment }
                        }
                        // 秘密输入框（密码/终端）禁英文联想：联想会泄漏输入前缀，
                        // 回删替换也会破坏受限宿主的输入。NO_SUGGESTIONS 只是宿主
                        // 不要内联补全，候选栏联想仍提供（与退格/applyComposition 路径同口径）。
                        val secret = service.isSecretEditor()
                        service.candidateState.value = service.candidateState.value.copy(
                            inputText = capturedInputText,
                            candidates = filteredTexts,
                            candidateComments = filteredComments,
                            isComposing = capturedInputText.isNotEmpty(),
                            associationCandidates = if (deferAssociationClear || secret || ((capturedIsAscii || !service.isChineseMode) && pendingEnglish.isEmpty())) emptyList() else service.candidateState.value.associationCandidates,
                            isShowingRecentClipboard = false,
                            hasNextPage = capturedHasNext,
                            hasPrevPage = capturedHasPrev,
                            candidateActions = transformed?.actions ?: emptyList()
                        )
                        if (capturedIsAscii != service.uiState.value.isAsciiMode) {
                            FileLogger.i(XimeInputMethodService.TAG, "keyRouter UI refresh: ascii ${service.uiState.value.isAsciiMode}->$capturedIsAscii")
                        }
                        service.uiState.value = service.uiState.value.copy(isAsciiMode = capturedIsAscii)
                        if (pendingEnglish.isNotEmpty() && !secret && service.supportsEnglishCandidateReplace()) {
                            requestEnglishCompletions(service.candidateState.value)
                        }
                        if (service.calculatorEngine.isActive()) {
                            updateCalculatorCandidates()
                        }
                    }
                    if (textToCommit != null && (textToCommit.endsWith("@") || textToCommit.endsWith("＠")) && capturedInputText.isEmpty()) {
                        offerEmailSuffixesAfterAt(textToCommit.takeLast(1))
                    }
                }
            }
        }
    }

    /** Returns false when the key should continue through ordinary input handling. */
    private suspend fun processHardwareCandidateKey(
        event: KeyEvent,
        pageAtBoundary: Boolean = false,
        quickSelectIndex: Int? = null,
    ): Boolean {
        val key = when {
            quickSelectIndex != null -> HardwareCandidateKey.DIGIT
            else -> when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> HardwareCandidateKey.LEFT
                KeyEvent.KEYCODE_DPAD_RIGHT -> HardwareCandidateKey.RIGHT
                KeyEvent.KEYCODE_DPAD_UP -> HardwareCandidateKey.UP
                KeyEvent.KEYCODE_DPAD_DOWN -> HardwareCandidateKey.DOWN
                KeyEvent.KEYCODE_ESCAPE -> HardwareCandidateKey.CANCEL
                KeyEvent.KEYCODE_SPACE -> HardwareCandidateKey.SPACE
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> HardwareCandidateKey.ENTER
                else -> if (hardwareCandidateDigitIndex(event.keyCode, event.isShiftPressed) != null)
                    HardwareCandidateKey.DIGIT else return false
            }
        }
        hardwareNavigation.startPress(key, repeat = event.repeatCount > 0)

        // This read waits for the engine lock and never consumes commit text. In
        // particular, a rapid letter followed by an arrow cannot see an old empty UI.
        val composition = service.rimeEngine.readQueuedComposition()
        if (composition != null &&
            service.candidateState.value.engineRevision != composition.engineRevision) {
            val transformed = service.candidateTransform.transform(composition.input, composition.preedit,
                composition.candidates.toList(), composition.isAsciiMode, firstPage = !composition.hasPrevPage)
            val injections = if (isT9Schema(service.uiState.value.currentSchemaId)) {
                service.candidateTransform.transformForT9(com.kingzcheung.xime.rime.RimeProcessResult(
                    true, "", composition.input, composition.preedit, composition.candidates,
                    composition.isAsciiMode, composition.hasNextPage, composition.hasPrevPage,
                    engineRevision = composition.engineRevision,
                )).orEmpty()
            } else emptyList()
            withEditor {
                if (service.rimeEngine.isCandidateRevisionCurrent(composition.engineRevision)) {
                    service.sessionController.applyComposition(
                        transformed?.let { composition.copy(candidates = it.candidates.toTypedArray()) } ?: composition,
                        transformed?.actions ?: emptyList(), injections,
                    )
                }
            }
        }
        val snapshot = withEditor {
            val ui = service.uiState.value
            hardwareCandidateSnapshot(service.candidateState.value,
                ui.isAsciiMode || ui.inputProfile.typesLettersDirectly,
                service.predictionManager.hasPendingPrediction)
        }
        val engineHasInput = composition
            ?.takeIf { service.rimeEngine.isCandidateRevisionCurrent(it.engineRevision) }
            ?.let { it.input.isNotEmpty() || service.t9PartialSegments.isNotEmpty() }
        val digitIndex = quickSelectIndex ?: hardwareCandidateDigitIndex(event.keyCode, event.isShiftPressed)
        // 快选键（; / '）仅在正在组词时生效，不截走空闲态的联想词，避免正常打标点被误选联想词。
        if (quickSelectIndex != null && (snapshot.presentation.association || engineHasInput != true)) {
            return false
        }
        // While pinyin is being composed, physical arrows move through the candidates (as on
        // Samsung Keyboard and Gboard) instead of committing the raw letters and moving the caret.
        val composingArrow = key in listOf(HardwareCandidateKey.LEFT, HardwareCandidateKey.RIGHT,
            HardwareCandidateKey.UP, HardwareCandidateKey.DOWN) &&
            !snapshot.english && snapshot.state.pendingEnglishText.isEmpty() &&
            (engineHasInput == true || snapshot.state.isComposing) && snapshot.words.isNotEmpty()
        val decision = if (pageAtBoundary || composingArrow) hardwareNavigation.decide(key, snapshot, engineHasInput,
            pageAtBoundary = true, digitIndex = digitIndex)
        // 空格上屏 Tab/方向键移到的高亮（只在组词时；联想不读高亮），见 physicalCandidateDecision 的说明。
        else physicalCandidateDecision(key, snapshot, engineHasInput, digitIndex,
            highlighted = if (key == HardwareCandidateKey.SPACE && !snapshot.presentation.association)
                hardwareNavigation.selectedIndex(snapshot) else null)
        if (com.kingzcheung.xime.BuildConfig.DEBUG) {
            Log.d("HardwareNavigation", "key=$key decision=$decision engineInput=$engineHasInput " +
                "words=${snapshot.words.size} compact=${service.uiState.value.isCompact} " +
                "revision=${snapshot.state.engineRevision}")
        }
        if (decision != HardwareCandidateDecision.Host) hardwareNavigation.retainPress(key)
        when (decision) {
            HardwareCandidateDecision.MoveCursor -> {
                if (commitHardwareLiteral("")) {
                    withEditor { service.schemaController.moveHardwareCursor(event) }
                }
            }
            HardwareCandidateDecision.LiteralSpace -> commitHardwareLiteral(" ")
            HardwareCandidateDecision.CommitTyped -> commitHardwareLiteral("")
            is HardwareCandidateDecision.Highlight -> withEditor { publishHardwareCandidateSelection() }
            is HardwareCandidateDecision.Page -> {
                if (snapshot.expanded) {
                    withEditor {
                        service.expandedPageScroll(decision.direction)
                        publishHardwareCandidateSelection()
                    }
                } else {
                    pageHardwareCandidates(snapshot.state, decision.direction,
                        stride = if (decision.wholeWindow) snapshot.words.size else null)
                    withEditor {
                        if (key == HardwareCandidateKey.LEFT && decision.direction < 0) {
                            val uiNow = service.uiState.value
                            val afterSnap = hardwareCandidateSnapshot(
                                service.candidateState.value,
                                uiNow.isAsciiMode || uiNow.inputProfile.typesLettersDirectly,
                                service.predictionManager.hasPendingPrediction,
                            )
                            hardwareNavigation.highlightTail(afterSnap)
                        }
                        publishHardwareCandidateSelection()
                        service.updateUI()
                    }
                }
            }
            is HardwareCandidateDecision.Confirm -> {
                if (decision.association) {
                    withEditor {
                        val current = hardwareCandidateSnapshot(service.candidateState.value, snapshot.english,
                            service.predictionManager.hasPendingPrediction)
                        if (snapshot.sameSource(current)) {
                            selectAssociation(decision.index)
                        }
                    }
                } else if (snapshot.expandedGlobalIndices != null) {
                    selectCandidateGlobalAsync(snapshot.expandedGlobalIndices[decision.index], snapshot.state)
                    withEditor { publishHardwareCandidateSelection() }
                } else {
                    selectCandidateAsync(snapshot.windowStart + decision.index, snapshot = snapshot.state)
                    withEditor { publishHardwareCandidateSelection() }
                }
            }
            HardwareCandidateDecision.Cancel -> {
                clearInputStateForKeys()
                withEditor {
                    publishHardwareCandidateSelection()
                    service.maybeCollapseCandidatePage()
                }
            }
            // A touch candidate-arrow with no candidates has nothing to navigate.
            HardwareCandidateDecision.Host -> Unit
            HardwareCandidateDecision.Consume -> Unit
            HardwareCandidateDecision.DefaultInput -> {
                if (!snapshot.state.isComposing && snapshot.state.inputText.isEmpty()) {
                    withEditor {
                        service.predictionManager.invalidatePendingPredictions()
                        service.candidateState.value = service.candidateState.value.copy(associationCandidates = emptyList())
                        hardwareNavigation.clear()
                        publishHardwareCandidateSelection()
                    }
                }
                return false
            }
        }
        return true
    }

    /** Caps Lock while composing commits the letters as typed; the system still toggles the lock. */
    internal fun commitCompositionAsTyped() {
        postRimeJob {
            if (hasPendingCandidateCommit) return@postRimeJob
            if (service.rimeEngine.readQueuedComposition()?.input?.isNotEmpty() == true ||
                service.t9PartialSegments.isNotEmpty()) commitHardwareLiteral("")
        }
    }

    /** On the compact toolbar, page through its windows before turning the engine page. */
    private fun pageHardwareCandidates(shown: CandidateState, direction: Int, stride: Int? = null) {
        if (service.uiState.value.isCompact && hardwareNavigation.moveWindow(shown, direction, stride)) return
        val paged = if (direction < 0) service.rimeEngine.hasPrevPage() && service.rimeEngine.pageUp()
            else service.rimeEngine.hasNextPage() && service.rimeEngine.pageDown()
        if (paged) hardwareNavigation.enginePaged(shown, direction)
    }

    /**
     * 注音（大千）：键帽上的注音符号换成方案里的大千键码交给 Rime（[ZhuyinKeys]），空格跟在音节后面是第一声。
     * 声调只跟在音节后面：没打字时照原样上屏这个符号，刚打过声调再按声调不收（Rime 会把它当成上屏键）。
     * 大千里数字和 , . - / ; 也是注音键，屏幕上别处送来的这些符号照符号上屏，不当拼写；实体键盘照大千键位打。
     * 处理了返回 true；音节后已有声调的空格、回车、删除和数字键盘等走原来的路。
     */
    private suspend fun routeZhuyinKey(key: String, hardwareEvent: KeyEvent?): Boolean {
        val input = service.rimeEngine.readQueuedComposition()?.input.orEmpty()
        val code = when {
            key == "space" -> if (ZhuyinKeys.takesTone(input)) ' ' else return false
            hardwareEvent == null && key.length == 1 && key[0].code in 0x21..0x7E -> {
                if (service.keyboardViewModel.keyboardState.value is KeyboardLayoutState.Number) return false
                commitHardwareLiteral(service.textCommit.keyboardLiteral(key))
                return true
            }
            else -> ZhuyinKeys.code(key) ?: return false
        }
        if (ZhuyinKeys.isTone(code) && !ZhuyinKeys.takesTone(input)) {
            if (input.isEmpty()) withEditor { service.commitText(key) }
            return true
        }
        val result = service.rimeEngine.processQueuedKeyAndGetResult(code.code, 0)
        if (result.processed) {
            if (result.committedText.isNotEmpty()) withEditor { service.commitText(result.committedText) }
            sendTransformedResult(result)
        } else if (input.isEmpty()) {
            withEditor { service.commitText(key) }
        }
        return true
    }

    /**
     * 实体键盘打注音（大千）：数字行和 , . / ; - 本身就是大千键码，空格跟在音节后面是第一声，直接交给 Rime
     * （用户 11-18：jp4wu 打不出「問題」，4 被当成选第 4 个候选）。声调只跟在音节后面：没在打字、刚打过声调时按声调键，
     * 或 Rime 不收这个键，返回 false 照原来的路走（选候选、上屏数字、标点、空格选首选）。
     */
    private suspend fun routeZhuyinHardwareKey(key: String): Boolean {
        val code = if (key == "space") ' ' else key.takeIf(ZhuyinKeys::isHardwareSymbolCode)?.single() ?: return false
        val input = service.rimeEngine.readQueuedComposition()?.input.orEmpty()
        if (ZhuyinKeys.isTone(code) && !ZhuyinKeys.takesTone(input)) return false
        val result = service.rimeEngine.processQueuedKeyAndGetResult(code.code, 0)
        if (!result.processed) return false
        if (result.committedText.isNotEmpty()) withEditor { service.commitText(result.committedText) }
        sendTransformedResult(result)
        return true
    }

    /**
     * 触控 Shift 锁定（CAPS）或按住/拖线 Shift（HELD）在中文组字期间按字母直接上屏：
     * 优先上屏第一候选（含插件候选与九键已选前缀），无候选时再回退原码，再紧跟该字母（如「你好」+「A」→「你好A」），
     * 不触发联想。
     */
    private suspend fun commitDirectShiftLiteral(suffix: String): Boolean {
        val state = service.candidateState.value
        val composition = service.rimeEngine.readQueuedComposition()
        val hasComposition = composition?.input?.isNotEmpty() == true || state.isComposing ||
            state.inputText.isNotEmpty() || service.t9PartialSegments.isNotEmpty()
        if (hasComposition && composition == null) return false
        val t9 = isT9Schema(service.uiState.value.currentSchemaId)
        val prefix = if (hasComposition) {
            val partial = if (t9) service.t9PartialSegments.joinToString("") { it.text } else ""
            val action = state.candidateActions.firstOrNull()
            val preview = if (action?.isPluginCandidate == true && !t9) {
                action.commitText
            } else {
                service.rimeEngine.conversionPreview()
            }
            if (partial.isNotEmpty() || preview.isNotEmpty()) {
                partial + preview
            } else {
                val preedit = if (t9) com.kingzcheung.xime.rime.buildT9DisplayState(
                    service.t9PartialSegments.map { it.text }, composition?.preedit.orEmpty(),
                    composition?.input.orEmpty(), emptyList(), emptyList()).displayText
                else composition?.preedit.orEmpty()
                rawCompositionCommitText(
                    composition?.input.orEmpty(),
                    preedit,
                    t9,
                    usesMergedLetterKeys(service.uiState.value.inputProfile.layout),
                )
            }
        } else {
            ""
        }
        val text = prefix + suffix
        if (text.isNotEmpty() && !withEditor { service.commitTextAndPredict(text, false, allowPrediction = false).accepted }) return false
        if (text.isNotEmpty()) withEditor {
            if (!service.uiState.value.inputTarget.isInternal)
                service.finishComposingInputBoxKeepingText()
        }
        clearInputStateForKeys()
        withEditor {
            hardwareNavigation.clear()
            publishHardwareCandidateSelection()
            service.maybeCollapseCandidatePage()
        }
        return true
    }

    /**
     * 物理键盘中文组字期间输入标点前先上屏当前高亮候选（默认首选）：
     * 优先走 Rime selectCandidate + commit 以保留词频学习；若为插件首候选则取其 commitText；
     * 若引擎无候选再回退原编码，随后清空组合区交由后续流程正常输出中文标点。
     */
    private suspend fun commitHardwareCandidateBeforePunctuation(): Boolean {
        val state = service.candidateState.value
        val composition = service.rimeEngine.readQueuedComposition()
        val hasComposition = composition?.input?.isNotEmpty() == true || state.isComposing ||
            state.inputText.isNotEmpty() || service.t9PartialSegments.isNotEmpty()
        if (!hasComposition) return true
        if (composition == null) return false
        val t9 = isT9Schema(service.uiState.value.currentSchemaId)
        val partial = if (t9) service.t9PartialSegments.joinToString("") { it.text } else ""
        val snapshot = hardwareCandidateSnapshot(state, english = false, predictionPending = false)
        val localHighlight = hardwareNavigation.selectedIndex(snapshot) ?: 0
        val highlighted = (hardwareWindowStart(state) + localHighlight).coerceAtLeast(0)
        val highlightedAction = state.candidateActions.getOrNull(highlighted)
        val committed = if (highlightedAction?.isPluginCandidate == true && !t9) {
            highlightedAction.commitText
        } else {
            val fromEngine = if (service.rimeEngine.selectCandidate(highlighted)) {
                service.rimeEngine.commit()
            } else {
                ""
            }
            if (fromEngine.isNotEmpty()) {
                fromEngine
            } else {
                val preview = service.rimeEngine.conversionPreview()
                if (preview.isNotEmpty()) preview
                else {
                    val preedit = if (t9) com.kingzcheung.xime.rime.buildT9DisplayState(
                        service.t9PartialSegments.map { it.text }, composition.preedit,
                        composition.input, emptyList(), emptyList()).displayText
                    else composition.preedit
                    rawCompositionCommitText(
                        composition.input,
                        preedit,
                        t9,
                        usesMergedLetterKeys(service.uiState.value.inputProfile.layout),
                    )
                }
            }
        }
        val text = partial + committed
        if (text.isNotEmpty() && !withEditor { service.commitTextAndPredict(text, false, allowPrediction = false).accepted }) return false
        if (text.isNotEmpty()) withEditor {
            if (!service.uiState.value.inputTarget.isInternal)
                service.finishComposingInputBoxKeepingText()
        }
        clearInputStateForKeys()
        withEditor {
            hardwareNavigation.clear()
            publishHardwareCandidateSelection()
            service.maybeCollapseCandidatePage()
        }
        return true
    }

    /** 在串行 Rime FIFO 队列内读取内部编辑器的未提交编码（含九键已选部分词段），待写入被编辑器接受后再清理状态。 */
    private suspend fun readInternalRawComposition(t9: Boolean, mergedKeys: Boolean): String {
        val latest = service.rimeEngine.readQueuedResult()
        val partialTexts = if (t9) service.t9PartialSegments.map { it.text } else emptyList()
        val rawInput = latest?.inputText.orEmpty()
        if (rawInput.isEmpty() && partialTexts.isEmpty()) return ""
        val shown = if (t9) com.kingzcheung.xime.rime.buildT9DisplayState(
            partialTexts,
            latest?.preeditText.orEmpty(),
            rawInput,
            emptyList(),
            emptyList(),
        ).displayText else latest?.preeditText.orEmpty().ifEmpty { rawInput }
        return if (rawInput.isNotEmpty()) {
            rawCompositionCommitText(rawInput, shown, t9, mergedKeys)
        } else {
            partialTexts.joinToString("")
        }
    }

    /** Finish unfinished raw input without choosing a word; clear only after acceptance. */
    private suspend fun commitHardwareLiteral(suffix: String): Boolean {
        val state = service.candidateState.value
        val composition = service.rimeEngine.readQueuedComposition()
        val hasComposition = composition?.input?.isNotEmpty() == true || state.isComposing ||
            state.inputText.isNotEmpty() || service.t9PartialSegments.isNotEmpty()
        if (hasComposition && composition == null) return false
        val t9 = isT9Schema(service.uiState.value.currentSchemaId)
        // Read the current engine result, not a previous UI frame: rapid typing
        // followed by a shifted symbol must not drop the last letters.
        val preedit = if (t9) com.kingzcheung.xime.rime.buildT9DisplayState(
            service.t9PartialSegments.map { it.text }, composition?.preedit.orEmpty(),
            composition?.input.orEmpty(), emptyList(), emptyList()).displayText
        else composition?.preedit.orEmpty()
        val raw = if (hasComposition) rawCompositionCommitText(composition?.input.orEmpty(), preedit, t9,
            usesMergedLetterKeys(service.uiState.value.inputProfile.layout)) else ""
        val text = raw + suffix
        if (text.isNotEmpty() && !withEditor { service.commitTextAndPredict(text, false, allowPrediction = false).accepted }) return false
        if (text.isNotEmpty()) withEditor {
            if (!service.uiState.value.inputTarget.isInternal)
                service.finishComposingInputBoxKeepingText()
        }
        clearInputStateForKeys()
        withEditor {
            hardwareNavigation.clear()
            publishHardwareCandidateSelection()
            service.maybeCollapseCandidatePage()
        }
        return true
    }

    /** Main-thread commit shared by touch and physical keys; rejection retains the selection. */
    internal fun selectAssociation(index: Int): Boolean {
        if (usesDirectFieldInput) return selectDirectFieldEmailSuffix(index)
        val state = service.candidateState.value
        val originalWordIndex = state.typedEnglishWordIndex
        if (index != originalWordIndex && state.pendingEnglishText.isNotEmpty() && englishCompletionPending == state.pendingEnglishText) return false
        if (state.isDigitPhraseList) return selectDigitPhrase(state, index)
        if (EmailSuffixes.isSuggestionList(state.associationCandidates))
            associationWordAt(state, index)?.takeIf { it in EmailSuffixes.DOMAINS }?.let { return selectEmailSuffix(it) }
        service.predictionManager.invalidatePendingPredictions()
        englishAutoSpace.disarm()
        // 邮箱后缀：上屏后不补空格，也不接着联想。
        val emailSuffix = EmailSuffixes.isSuggestionList(state.associationCandidates)
        // 英文下一词（#101）：和补全词一样跟「选词后自动加空格」。
        val nextWordPick = englishNextWordList != null && englishNextWordList == state.associationCandidates
        englishNextWordList = null
        englishNextWordAnchor = null
        // 英文选词后自动加空格（默认关）：只跟在英文补全词后面，中文联想、邮箱后缀不加。
        val autoSpace = (state.pendingEnglishText.isNotEmpty() || nextWordPick) && !emailSuffix &&
            service.uiState.value.let { (it.isAsciiMode || it.inputProfile.typesLettersDirectly) && !it.inputTarget.isInternal } &&
            SettingsPreferences.getPrefsPublic(service).getBoolean(EnglishAutoSpace.PREF_KEY, true)
        val leftCtxBeforeAssoc = service.predictionManager.lastCommittedText
        val shownAssocSnapshot = state.associationCandidates
        val pickedAssocWord = associationWordAt(state, index)
        val isChineseAssocPick = !service.uiState.value.isAsciiMode && state.pendingEnglishText.isEmpty() &&
            !emailSuffix && !state.isDigitPhraseList
        val accepted = commitAssociationSelection(state, index,
            commit = { text ->
                service.commitTextAndPredict(if (nextWordPick && autoSpace) "$text " else text, isPaste = false,
                    allowPrediction = !emailSuffix && !SettingsPreferences.isSingleAssociationMode(service),
                    chained = true).accepted
            },
            replace = { prefix, completion ->
                replaceEnglishWordInEditor(prefix, completion)
            },
            suffix = if (autoSpace) " " else "")
        if (!accepted) return false
        if (isChineseAssocPick && !pickedAssocWord.isNullOrEmpty()) {
            service.predictionManager.recordPickedChineseAssociation(
                service.uiState.value.inputSessionId, leftCtxBeforeAssoc, pickedAssocWord, shownAssocSnapshot
            )
        }
        val pickedEnglish = if (state.pendingEnglishText.isNotEmpty() && !emailSuffix && !state.isDigitPhraseList) {
            associationWordAt(state, index)
        } else null
        val wasAutoCapped = directEnglishAutoCapped
        directEnglishAutoCapped = false
        pendingEnglishAutoCorrection = null
        englishInFlight = null
        englishAutoCorrectTracker.clearUndo()
        englishAutoCorrectTracker.finishUndoneTracking()
        // 用户在自动纠正置顶时显式点选次位的原输入词，按「原词 -> 纠错词」对记住本次拒绝，避免反复改写。
        if (originalWordIndex > 0 && index == originalWordIndex && state.pendingEnglishText.isNotEmpty()) {
            englishAutoCorrectTracker.noteRejected(
                word = state.pendingEnglishText,
                corrected = state.englishAutoCorrectionWord.orEmpty(),
                sessionToken = englishAutoCorrectSessionToken(service.uiState.value.inputSessionId),
                allowPersist = canPersistAutoCorrectReject(),
            )
        }
        if (pickedEnglish != null) {
            recordFinishedDirectEnglishWord(pickedEnglish, wasAutoCapped && index == originalWordIndex, picked = true)
        }
        associationWordAt(state, index)?.let(com.kingzcheung.xime.stats.TypingStats::onAssociationPicked)
        if (autoSpace) associationWordAt(state, index)?.let(englishAutoSpace::arm)
        val picked = associationWordAt(state, index)
        // 英文下一词没自动加空格：选的词当作刚打的词，接着打字母是在改它，按空格再出下一批。
        val pending = if (nextWordPick && !autoSpace && picked != null && EnglishNextWords.key(picked) != null) picked else ""
        val willFetchNext = autoSpace && picked != null && canRequestEnglishNextWords(picked)
        service.candidateState.value = service.candidateState.value.copy(
            pendingEnglishText = pending,
            glidedWord = "",
            associationCandidates = emptyList(),
            englishCompletionUpdating = false,
            englishAutoCorrectionWord = null,
            englishCorrectionWords = emptySet(),
            englishPins = emptyList(),
            englishNextWordsPending = willFetchNext,
        )
        hardwareNavigation.clear()
        publishHardwareCandidateSelection()
        // 自动加了空格：光标前已是「词 + 空格」，直接出下一批（补全词也一样）。
        if (willFetchNext && picked != null) requestEnglishNextWords(picked)
        return true
    }

    /**
     * 「删字后给同音字」（默认关）：这一下退格要删掉的字和删后光标前的文字（主线程调用）。开关关着、英文、密码框、
     * 实体键盘紧凑模式、有选区（退格删的是选区）时不读输入框，返回 null。
     */
    private fun characterAboutToBeDeleted(): Pair<String, String>? {
        val state = service.uiState.value
        if (!SettingsPreferences.isDeleteRecovery(service) || state.isAsciiMode || !service.isChineseMode ||
            state.isCompact || state.inputTarget.isInternal || service.isSecretEditor()) return null
        val ic = service.currentInputConnection ?: return null
        if (runCatching { !ic.getSelectedText(0).isNullOrEmpty() }.getOrDefault(true)) return null
        // 多读两格：删掉的是代理对时，删后剩下的仍有联想上下文那么长（25）。
        val before = runCatching { ic.getTextBeforeCursor(27, 0)?.toString() }.getOrNull()
        if (before.isNullOrEmpty()) return null
        val remaining = before.dropLastCharacter()
        return before.substring(remaining.length) to remaining
    }

    /**
     * 「删掉刚上屏的词不学习」（默认关）：这一下退格（或上滑清空）把 Rime 刚上屏的那段整个删掉时，返回要减去学习的词。
     * 开关关着、没有在跟踪时不读输入框。主线程调用。
     */
    private fun rejectedCommitBefore(clearing: Boolean): String? {
        val tracker = service.rimeEngine.rejectedCommit
        val needed = tracker.neededLength()
        if (needed == 0) return null
        val ic = service.currentInputConnection
        if (!SettingsPreferences.isUnlearnRejectedCommit(service) || service.uiState.value.inputTarget.isInternal || ic == null) {
            tracker.clear()
            return null
        }
        val before = runCatching { ic.getTextBeforeCursor(needed, 0) }.getOrNull()
        if (clearing) return tracker.beforeClear(before)
        val selected = runCatching { !ic.getSelectedText(0).isNullOrEmpty() }.getOrDefault(true)
        return tracker.beforeBackspace(before, selected)
    }

    /** 在引擎线程上从用户词库减去刚被删掉的那一次上屏（繁体输出时按简体对齐底表）。 */
    private fun unlearnRejectedCommit(word: String) {
        val taken = service.rimeEngine.unlearn("${service.rimeEngine.learnedText(word)}\t1")
        Log.d(XimeInputMethodService.TAG, "rejected commit unlearned: $taken")
    }

    /** 韩语两벌식组字；只在主线程（[withEditor]）里改，别处只看它在不在拼（省掉每次退格切到主线程）。 */
    private val hangul = HangulComposer()
    /** 越南语 Telex 正在打的词按下的原样字母，见 [VietnameseTelex]。 */
    private val vietnameseTelex = VietnameseTelex()

    /**
     * 韩语：字母交给 [HangulComposer]，输入框里光标前那个音节跟着换（替换光标前的字，不用组合区）。
     * 光标前已经不是刚拼的那个音节（点了别处、宿主改了文字）就从这个字母重新拼；不能替换的输入框逐个字母上屏。
     * 返回 false 表示这不是韩文字母（数字、标点、功能键），同时结束当前音节。
     */
    private suspend fun routeHangulKey(key: String, isShifted: Boolean): Boolean {
        val typed = key.singleOrNull()?.let { if (isShifted) HangulComposer.SHIFTED[it] ?: it else it }
        if (typed == null || !HangulComposer.isJamo(typed)) {
            if (hangul.isActive) withEditor { hangul.reset() }
            return false
        }
        withEditor {
            service.predictionManager.invalidatePendingPredictions()
            service.candidateState.value = service.candidateState.value.copy(
                associationCandidates = emptyList(), pendingEnglishText = "")
            val previous = hangul.composing
            val done = hangul.input(typed)
            if (previous.isNotEmpty() && service.replaceBeforeCursor(previous, done + hangul.composing)) return@withEditor
            hangul.reset()
            hangul.input(typed)
            if (!service.commitTextAndPredict(hangul.composing, isPaste = false, allowPrediction = false).accepted) hangul.reset()
        }
        return true
    }

    /** 韩语退格：正在拼音节时去掉最后一个字母（각 -> 가）；没在拼或光标已离开时交给普通退格。 */
    private suspend fun deleteHangulLetter(): Boolean = hangul.isActive && withEditor {
        val previous = hangul.composing
        if (previous.isEmpty()) return@withEditor false
        hangul.backspace()
        service.replaceBeforeCursor(previous, hangul.composing).also { if (!it) hangul.reset() }
    }

    /** Each tap keeps its FIFO position; a hold allows only one outstanding repeat. */
    internal fun handleDeleteKey() {
        forgetUndo.dismiss()
        // Keep this physical action at its original position, including D-D-A and D-A-D.
        val hold = com.kingzcheung.xime.keyboard.RepeatInput.current.get()
        if (hold != null && !hold.acquire()) return
        val queuedAt = if (KeyLatencyProbe.enabled) android.os.SystemClock.uptimeMillis() else 0L
        postTargetedRimeJob("delete") {
            val startedAt = if (queuedAt != 0L) android.os.SystemClock.uptimeMillis() else 0L
            try { if (!hasPendingCandidateCommit && hold?.isActive != false) processDeleteKey(hold) }
            finally {
                hold?.completed()
                // 退格排队等了多久（前面有补算、解码时会变长）、自己算了多久；只在打开延迟探针时记。
                if (queuedAt != 0L) android.util.Log.d(KeyLatencyProbe.TAG, "delete queue=${startedAt - queuedAt} " +
                    "run=${android.os.SystemClock.uptimeMillis() - startedAt} repeat=${hold != null}")
            }
        }
    }

    /** 单次退格处理（service.keyProcessingDispatcher 上执行）。 */
    internal suspend fun processDeleteKey(hold: com.kingzcheung.xime.keyboard.RepeatInput?) {
        val owner = service.uiState.value.inputSessionId
        // 退格照常删掉自动补的空格；之后再打标点、空格不再按自动空格处理。
        englishAutoSpace.disarm()
        // 键盘自有内部输入框（新增固定正文/编码、英文词编辑、工具面板、剪贴板搜索）统一走 FIFO 路由：
        // 有 Rime 组合态时在后台删编码（含滑行词整段删除与孤立分词符清理），无组合态时回主线程校验目标代际并删框内文字，
        // 绝不回退到宿主输入框（用户 10-30 / 11-03）。
        val targetSnapshot = InputCommandOwner.requireOwner().targetSnapshot
        val internalTarget = (targetSnapshot?.target ?: service.uiState.value.inputTarget).takeIf { it.isInternal }
        if (internalTarget != null) {
            val isEnglishMemory = internalTarget is InputTarget.QuickSend && internalTarget.englishMemory
            val compositionActive = if (isEnglishMemory) false else service.rimeEngine.compositionActiveForDeletion()
            if (compositionActive == null) return
            if (compositionActive) {
                if (chineseGlideDeleteEnabled()) {
                    val current = chineseGlideState()
                    val lastGlide = chineseGlideDeletes.last(current)
                    if (current != null && lastGlide != null && service.rimeEngine.isCandidateRevisionCurrent(current.revision) &&
                        service.rimeEngine.applyPinyinEdit(current.input, lastGlide.remainingInput, lastGlide.removeStart,
                            current.confirmed, current.confirmedText, expectedSchema = current.schema)) {
                        chineseGlideDeletes.removed(chineseGlideState())
                        com.kingzcheung.xime.glide.PersonalGlideCalibration.noteGlideDeleted(service.uiState.value.inputSessionId)
                        service.rimeEngine.readQueuedResult()?.let { sendTransformedResult(it) }
                        hold?.allowsDeletion(imeContent = true)
                        return
                    }
                }
                var result = service.rimeEngine.deleteCompositionAndGetResult()
                if (result.inputText.endsWith('\'')) {
                    val prevInput = result.inputText
                    val next = service.rimeEngine.deleteCompositionAndGetResult()
                    if (next.inputText.length < prevInput.length) result = next
                }
                sendTransformedResult(result)
                hold?.allowsDeletion(imeContent = true)
                return
            }
            if (hold != null && !hold.allowsDeletion(imeContent = false)) return
            withEditor {
                if (owner != service.uiState.value.inputSessionId) return@withEditor
                if (targetSnapshot != null && !service.isEditorTargetCurrent(targetSnapshot)) return@withEditor
                service.deleteInInternalEditor(internalTarget)
            }
            return
        }
        if (usesDirectFieldInput) {
            withEditor {
                service.predictionManager.invalidatePendingPredictions()
                service.candidateState.value = CandidateState()
                service.noteKeyboardVoiceDeletion()
                service.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            }
            return
        }
        if (service.japaneseInputController.deleteKana()) {
            hold?.allowsDeletion(imeContent = true)
            return
        }
        if (deleteHangulLetter()) {
            hold?.allowsDeletion(imeContent = true)
            return
        }
        vietnameseTelex.reset()
        // 退格改变输入上下文：使在途的联想预测结果失效，防止过期结果迟到回填
        // associationCandidates，导致长按退格删除时候选栏在"联想词↔空"之间闪动。
        // 先作废再读候选：联想恰好在两步之间送达时，要么算“在等”，要么已经看得到，不会落成删正文。
        val predictionWasPending = service.predictionManager.invalidatePendingPredictions()
        val candState = service.candidateState.value
        // 刚刚触发了英文空格/标点自动纠正时，紧接着按退格可一键撤销回原拼写，并记住该拼写本轮不再自动纠正。
        val undoAutoCorrect = if (candState.pendingEnglishText.isEmpty() && !candState.isComposing && candState.inputText.isEmpty()) {
            englishAutoCorrectTracker.takeUndo(owner)
        } else {
            englishAutoCorrectTracker.clearUndo()
            null
        }
        if (undoAutoCorrect != null) {
            val restored = withEditor {
                if (owner != service.uiState.value.inputSessionId) return@withEditor null
                val ic = service.currentInputConnection ?: return@withEditor null
                if (!ic.commitVerifiedCandidate(undoAutoCorrect.committedText, undoAutoCorrect.originalTyped) &&
                    !service.replaceBeforeCursor(undoAutoCorrect.committedText, undoAutoCorrect.originalTyped)) {
                    return@withEditor null
                }
                englishAutoSpace.disarm()
                englishAutoCorrectTracker.noteUndoneWord(
                    word = undoAutoCorrect.originalTyped,
                    corrected = undoAutoCorrect.correctedWord,
                    sessionToken = englishAutoCorrectSessionToken(owner),
                    allowPersist = canPersistAutoCorrectReject(),
                )
                directEnglishAutoCapped = undoAutoCorrect.wasAutoCapped
                pendingEnglishAutoCorrection = null
                englishInFlight = null
                val updated = service.candidateState.value.copy(
                    pendingEnglishText = undoAutoCorrect.originalTyped,
                    glidedWord = "",
                    candidates = emptyList(),
                    candidateComments = emptyList(),
                    associationCandidates = emptyList(),
                    candidateActions = emptyList(),
                    englishReplaceSupported = true,
                    englishCompletionOff = !SettingsPreferences.isSmartPredictionEnabled(service),
                    englishCompletionUpdating = false,
                    englishAutoCorrectionWord = null,
                    englishCorrectionWords = emptySet(),
                    englishPins = emptyList(),
                )
                service.candidateState.value = updated
                updated
            }
            if (restored != null) {
                requestEnglishCompletions(restored)
                return
            }
        }
        val keepClipboardBar = com.kingzcheung.xime.clipboard.clipboardBarKeepsOnDelete(service)
        val target = deletionTarget(
            engineComposing = service.rimeEngine.compositionActiveForDeletion(),
            uiComposing = candState.isComposing || candState.inputText.isNotEmpty() || candState.preeditText.isNotEmpty(),
            partialSegments = service.t9PartialSegments.isNotEmpty(),
            pendingEnglish = candState.pendingEnglishText.isNotEmpty(),
            // 删字后放回的那一组、打数字给的短语不挡退格：接着删照常删字（见 DeletionRecovery、DigitPhrases）。
            candidatesVisible = (candState.associationCandidates.isNotEmpty() && !candState.isDeletionRecovery &&
                !candState.isDigitPhraseList) ||
                (candState.isShowingRecentClipboard && !keepClipboardBar),
            predictionPending = predictionWasPending,
        ).skippingAssociation(
            SettingsPreferences.isDeleteSkipsAssociation(service),
            candState.isShowingRecentClipboard && !keepClipboardBar,
        )
        if (target == DeletionTarget.WAIT) return
        if (hold?.allowsDeletion(target.consumesImeContent) == false) return
        if (target == DeletionTarget.COMPOSITION && chineseGlideDeleteEnabled()) {
            val current = chineseGlideState()
            val lastGlide = chineseGlideDeletes.last(current)
            if (current != null && lastGlide != null && service.rimeEngine.isCandidateRevisionCurrent(current.revision) &&
                service.rimeEngine.applyPinyinEdit(current.input, lastGlide.remainingInput, lastGlide.removeStart,
                    current.confirmed, current.confirmedText, expectedSchema = current.schema)) {
                chineseGlideDeletes.removed(chineseGlideState())
                com.kingzcheung.xime.glide.PersonalGlideCalibration.noteGlideDeleted(service.uiState.value.inputSessionId)
                service.rimeEngine.readQueuedResult()?.let { sendTransformedResult(it) }
                return
            }
        }
        // 计算器模式：追踪退格
        val calculatorWasActive = service.calculatorEngine.isActive()
        service.calculatorEngine.handleDelete()
        // Only replace candidates owned by the calculator. Clearing ordinary pinyin
        // candidates here momentarily empties the list and collapses its expanded page.
        if (calculatorWasActive || service.calculatorEngine.isActive()) {
            updateCalculatorCandidates()
            if (calculatorWasActive && !service.calculatorEngine.isActive()) {
                withEditor { service.syncRecentClipboardPreview(allowDuringActiveCommand = true) }
            }
        }

        // 数字/符号键盘：直接发送系统退格，不经过 Rime
        // 防止 T9 残留状态被 Rime 退格修改导致 UI 不一致
        val layoutState = service.keyboardViewModel.keyboardState.value
        if ((layoutState is KeyboardLayoutState.Number || layoutState is KeyboardLayoutState.Symbol) &&
            target == DeletionTarget.DOCUMENT) {
            withEditor {
                if (owner != service.uiState.value.inputSessionId) return@withEditor
                val digitsBefore = if (candState.isDigitPhraseList) digitPhraseContext() else null
                // 删过的那串数字不按打的记（接着打时从输入框里重新读整串）。
                numberRun.reset()
                service.sendDeleteKey()
                // 打数字给的短语：按删后剩下的数字重新给。
                if (digitsBefore != null) refreshDigitPhrasesAfterDelete(digitsBefore.dropLastCharacter())
                else if (candState.isDigitPhraseList || candState.favoriteMatches.isNotEmpty()) service.candidateState.value = service.candidateState.value.copy(
                    associationCandidates = emptyList(), digitPhrases = emptyList(), digitPhraseText = "", favoriteMatches = emptyList())
            }
        } else when {
            // 1. 英文待处理文本：滑行刚上屏且光标仍紧跟该词时，首按退格整词删除（含自动补的前导空格）；否则逐个字符删除。
            target == DeletionTarget.ENGLISH -> {
                if (candState.glidedWord.isNotEmpty() && candState.pendingEnglishText.endsWith(candState.glidedWord)) {
                    val deletedWhole = withEditor {
                        if (owner != service.uiState.value.inputSessionId) return@withEditor false
                        val ic = service.currentInputConnection ?: return@withEditor false
                        if (!ic.getSelectedText(0).isNullOrEmpty()) return@withEditor false
                        val deleteText = if (lastGlideInsertedText.endsWith(candState.glidedWord)) {
                            lastGlideInsertedText
                        } else candState.glidedWord
                        val before = runCatching { ic.getTextBeforeCursor(deleteText.length, 0)?.toString() }.getOrNull()
                        if (before != deleteText) return@withEditor false
                        if (!service.replaceBeforeCursor(deleteText, "")) return@withEditor false
                        lastGlide = null
                        lastGlideInsertedText = ""
                        englishAutoSpace.disarm()
                        directEnglishAutoCapped = false
                        pendingEnglishAutoCorrection = null
                        englishInFlight = null
                        service.candidateState.value = service.candidateState.value.copy(
                            pendingEnglishText = "",
                            glidedWord = "",
                            candidates = emptyList(),
                            candidateComments = emptyList(),
                            associationCandidates = emptyList(),
                            candidateActions = emptyList(),
                            englishCompletionUpdating = false,
                            englishAutoCorrectionWord = null,
                            englishCorrectionWords = emptySet(),
                            englishPins = emptyList(),
                            hasNextPage = false,
                            hasPrevPage = false,
                        )
                        syncEnglishAutoShift()
                        true
                    }
                    if (deletedWhole) return
                }
                lastGlide = null
                lastGlideInsertedText = ""
                val newPending = candState.pendingEnglishText.dropLast(1)
                englishAutoCorrectTracker.onPendingEnglishTrimmed(newPending)
                if (newPending.isNotEmpty()) {
                    val preBackResult = if (
                        candState.englishReplaceSupported &&
                        !service.isSecretEditor() &&
                        com.kingzcheung.xime.association.AssociationService.isReady()
                    ) {
                        val activeSchema = service.uiState.value.currentSchemaId
                        val neighborMap = letterNeighbors.let { if (it.first == activeSchema) it.second else "" }.takeIf { it.isNotEmpty() }
                        service.predictionManager.getEnglishSuggestionsFast(
                            text = newPending,
                            neighborMapEncoded = neighborMap,
                            previousWord = directEnglishPreviousWord,
                            standaloneIAllowed = isStandaloneIAllowedHere(),
                            sentenceStartAutoCapped = directEnglishAutoCapped,
                        )
                    } else null
                    var needsAsyncBack = true
                    val next = withEditor {
                        if (owner != service.uiState.value.inputSessionId) return@withEditor null
                        service.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                        val cachedBack = if (!service.isSecretEditor() && candState.englishReplaceSupported) {
                            if (preBackResult != null) {
                                cachedEnglishCompletions(newPending)
                                englishCompletionCache[newPending] = preBackResult
                                preBackResult
                            } else {
                                cachedEnglishCompletions(newPending)
                            }
                        } else null
                        if (cachedBack != null) {
                            pendingEnglishAutoCorrection = cachedBack.autoCorrection?.let { newPending to it }
                            englishInFlight = null
                            englishCompletionPending = null
                            needsAsyncBack = false
                        }
                        val cachedBackAuto = if (cachedBack != null && isAutoCorrectContextEligible(newPending, candState, hardwareEvent = null)) {
                            englishAutoCorrectTracker.canAutoCorrect(newPending, cachedBack.autoCorrection, isEligibleContext = true)?.word
                        } else null
                        val updatingBack = cachedBack == null && !service.isSecretEditor() &&
                            candState.englishReplaceSupported && !candState.englishCompletionOff &&
                            com.kingzcheung.xime.association.AssociationService.isReady()
                        val updated = service.candidateState.value.copy(
                            pendingEnglishText = newPending,
                            candidates = emptyList(),
                            candidateComments = emptyList(),
                            associationCandidates = if (!service.isSecretEditor() && candState.englishReplaceSupported)
                                cachedBack?.words ?: candState.associationCandidates else emptyList(),
                            englishCompletionUpdating = updatingBack,
                            englishAutoCorrectionWord = cachedBackAuto,
                            englishCorrectionWords = cachedBack?.correctionWords ?: emptySet(),
                            englishPins = cachedBack?.pins.orEmpty(),
                            candidateActions = emptyList()
                        )
                        englishCompletionSequence.incrementAndGet()
                        if (needsAsyncBack) {
                            englishCompletionPending = newPending.takeIf { updated.englishReplaceSupported && !service.isSecretEditor() }
                        }
                        service.candidateState.value = updated
                        updated
                    }
                    if (next != null && needsAsyncBack) requestEnglishCompletions(next)
                } else {
                    val deletedFirstChar = candState.pendingEnglishText.firstOrNull()
                    val wasDeletedUpper = deletedFirstChar != null && deletedFirstChar.isUpperCase()
                    directEnglishAutoCapped = false
                    withEditor {
                        if (owner != service.uiState.value.inputSessionId) return@withEditor
                        val autoCapEnabled = SettingsPreferences.getPrefsPublic(service).getBoolean(ENGLISH_SENTENCE_CAPS, true)
                        val preAutoCapCtx = if (wasDeletedUpper && autoCapEnabled) readCaretContextForAutoCap() else null
                        englishCompletionSequence.incrementAndGet()
                        englishCompletionPending = null
                        englishCompletionCache.clear()
                        pendingEnglishAutoCorrection = null
                        englishInFlight = null
                        service.noteKeyboardVoiceDeletion()
                        if (preAutoCapCtx != null && preAutoCapCtx.first.isNotEmpty() &&
                            isPostDeleteSentenceStartBoundary(preAutoCapCtx.first.dropLastCharacter())) {
                            suppressEnglishAutoCapAfterDelete(preAutoCapCtx.first, preAutoCapCtx.second, preAutoCapCtx.third)
                        }
                        service.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                        service.candidateState.value = service.candidateState.value.copy(
                            pendingEnglishText = "",
                            candidates = emptyList(),
                            candidateComments = emptyList(),
                            associationCandidates = emptyList(),
                            englishCompletionUpdating = false,
                            englishAutoCorrectionWord = null,
                            englishCorrectionWords = emptySet(),
                            isShowingRecentClipboard = false,
                            candidateActions = emptyList()
                        )
                        if (preAutoCapCtx == null) syncEnglishAutoShift()
                    }
                    // 待确认英文已删空：候选展开页若开着则收起（无内容可展示）
                    service.maybeCollapseCandidatePage()
                }
            }

            // 2. Rime 编码中：让 Rime 处理退格，更新候选
            target == DeletionTarget.COMPOSITION -> {
                val preDeleteInput = service.rimeEngine.readQueuedComposition()?.input.orEmpty()
                service.rimeEngine.setTapSpatial(tapSpatialBuffer.prepareForBackspace(preDeleteInput))
                val result = service.rimeEngine.deleteCompositionAndGetResult()
                service.rimeEngine.setTapSpatial(tapSpatialBuffer.reconcile(result.inputText))
                if (owner != service.uiState.value.inputSessionId) return
                if (result.inputText.isEmpty()) {
                    // T9 部分提交：剩余编码删完后，已上屏/ composing 的部分候选词无法用
                    // RIME 退格删除，会一直卡在候选栏。这里撤销最近一次部分提交：
                    // 清空自己持有的 composing 区域并从累积列表移除，不删除宿主正文。
                    if (service.t9PartialSegments.isNotEmpty()) {
                        // 已撤销段只存在于输入法状态（候选栏/输入框 composing 的显示），
                        // 从未上屏到正文：候选栏模式不能按段文本长度删宿主文本，
                        // 否则会误删光标前的正文（2026-09-25 真机实证）。
                        val removed = service.t9PartialSegments.rollbackPartialSegments(1)
                        withEditor {
                            if (owner != service.uiState.value.inputSessionId) return@withEditor
                            if (TerminalEditor.inputTextLocation(service)
                                == SettingsPreferences.INPUT_TEXT_INPUT_BOX) {
                                service.endComposingInputBox()
                            }
                            if (removed.isNotEmpty()) {
                                service.uiState.value = service.uiState.value.copy(
                                    t9RightCandidateSelectedCount =
                                        (service.uiState.value.t9RightCandidateSelectedCount - removed.size)
                                            .coerceAtLeast(0L),
                                    t9SelectedCandidatePinyin = ""
                                )
                            }
                        }
                        // undo 联动：撤销段时回滚用户词典调频（按段，不按字符）。
                        // Undo changes composition only; no user dictionary write.
                    }
                }
                val associationsToRestore = previousAssociations.takeIf { result.inputText.isEmpty() }
                if (result.inputText.isEmpty()) {
                    clearSentenceEditConfirmed()
                    SentenceEditPairLearning.discardSession(owner)
                    com.kingzcheung.xime.glide.PersonalGlideCalibration.noteGlideDeleted(owner)
                } else {
                    confirmedSentenceEdit?.takeIf { it.sessionId == owner }?.let { prev ->
                        confirmedSentenceEdit = prev.copy(
                            revision = result.engineRevision,
                            inputCode = result.inputText,
                        )
                    }
                }
                sendTransformedResult(result) {
                    if (associationsToRestore != null) restorePreviousAssociations(associationsToRestore)
                    if (service.calculatorEngine.isActive()) updateCalculatorCandidates()
                    else if (result.candidates.isEmpty() && result.inputText.isEmpty() && result.preeditText.isEmpty() &&
                        associationsToRestore == null) {
                        service.syncRecentClipboardPreview(allowDuringActiveCommand = true)
                    }
                }
            }

            // 3. 联想词或剪贴板：仅清空候选栏，不回删已上屏字符
            target == DeletionTarget.CANDIDATES -> {
                if (candState.isShowingRecentClipboard) {
                    candState.clipboardImage?.let { service.clipboardManager.images.dismissPreview(it.uri) }
                    if (candState.smsVerificationCode != null) service.clipboardManager.dismissVerificationCode()
                    candState.candidates.forEach { service.clipboardManager.markConsumed(it) }
                    service.recentClipboardItemsState.value.forEach { service.clipboardManager.markConsumed(it.text) }
                }
                service.candidateState.value = service.candidateState.value.copy(
                    candidates = emptyList(),
                    candidateComments = emptyList(),
                    associationCandidates = emptyList(),
                    clipboardImage = null,
                    smsVerificationCode = null,
                    isShowingRecentClipboard = false
                )
                // 候选展开页：联想/剪贴板候选清空后无内容，收起
                service.maybeCollapseCandidatePage()
            }

            // 4. 无候选也无编码：直接回删已上屏文本
            else -> {
                if (candState.isShowingRecentClipboard && !keepClipboardBar) {
                    candState.clipboardImage?.let { service.clipboardManager.images.dismissPreview(it.uri) }
                    if (candState.smsVerificationCode != null) service.clipboardManager.dismissVerificationCode()
                    candState.candidates.forEach { service.clipboardManager.markConsumed(it) }
                    service.recentClipboardItemsState.value.forEach { service.clipboardManager.markConsumed(it.text) }
                }
                com.kingzcheung.xime.glide.PersonalGlideCalibration.noteGlideDeleted(owner)
                service.predictionManager.deleteLastChar()

                var deletedBefore: Pair<String, String>? = null
                var digitsBefore: String? = null
                var docAssocRestore: PreviousAssociations? = null
                val rejected = withEditor {

                    if (owner != service.uiState.value.inputSessionId) return@withEditor null
                    val word = rejectedCommitBefore(clearing = false)
                    deletedBefore = characterAboutToBeDeleted()
                    if (candState.isDigitPhraseList) digitsBefore = digitPhraseContext()
                    docAssocRestore = matchDocumentDeletionAssociationRestore(previousAssociations)
                    val uiNow = service.uiState.value
                    val activeEnglish = uiNow.isAsciiMode || uiNow.inputProfile.typesLettersDirectly ||
                        typesEnglishWords(uiNow.inputProfile, uiNow.isAsciiMode)
                    if (activeEnglish && SettingsPreferences.getPrefsPublic(service).getBoolean(ENGLISH_SENTENCE_CAPS, true)) {
                        val preCtx = readCaretContextForAutoCap()
                        val deletedChar = preCtx?.first?.lastOrNull()
                        if (preCtx != null && deletedChar != null && deletedChar.isUpperCase() &&
                            isPostDeleteSentenceStartBoundary(preCtx.first.dropLastCharacter())) {
                            suppressEnglishAutoCapAfterDelete(preCtx.first, preCtx.second, preCtx.third)
                        }
                    }
                    numberRun.reset()
                    service.sendDeleteKey()
                    word
                }
                if (deletedBefore != null) {
                    AssociationManager.noteAssociationDeleted(service, owner, deletedBefore?.first)
                }
                rejected?.let(::unlearnRejectedCommit)

                val recovery = deletedBefore?.let { (deleted, remaining) ->
                    val run = DeletionRecovery.nextRun(
                        candState.takeIf { it.isDeletionRecovery }?.deletionRecovery?.firstOrNull(), deleted) ?: return@let null
                    val homophones = if (service.traditionalChineseOutput()) emptyList()
                        else DeletionHomophones.homophones(service, deleted)
                    // 删后的上下文以输入框为准，选区回报时不会把这一组当成上下文变了而清掉。
                    service.predictionManager.replaceCommittedText(remaining)
                    DeletionRecovery.words(run, homophones)
                }.orEmpty()
                val restoredAssoc = if (recovery.isEmpty() && docAssocRestore != null) {
                    val snap = docAssocRestore!!
                    if (previousAssociations === snap) previousAssociations = null
                    service.predictionManager.expectAsyncDeletionTo(snap.before, snap.before + snap.insertedText)
                    snap.words
                } else emptyList()
                val keepStripNow = keepClipboardBar && candState.isShowingRecentClipboard && deletedBefore != null
                if (keepClipboardBar && candState.isShowingRecentClipboard && deletedBefore == null) {
                    candState.clipboardImage?.let { service.clipboardManager.images.dismissPreview(it.uri) }
                    if (candState.smsVerificationCode != null) service.clipboardManager.dismissVerificationCode()
                    candState.candidates.forEach { service.clipboardManager.markConsumed(it) }
                    service.recentClipboardItemsState.value.forEach { service.clipboardManager.markConsumed(it.text) }
                }
                val baseAfterDelete = if (keepStripNow) clipboardStripOnly(candState) else service.candidateState.value.copy(
                    candidates = emptyList(),
                    candidateComments = emptyList(),
                    isShowingRecentClipboard = false,
                )
                service.candidateState.value = baseAfterDelete.copy(
                    associationCandidates = if (recovery.isNotEmpty()) recovery else restoredAssoc,
                    deletionRecovery = recovery,
                    digitPhrases = emptyList(),
                    digitPhraseText = "",
                    favoriteMatches = emptyList(),
                )
                // 打数字给的短语：删字后没有放回的那一组时，按删后剩下的数字重新给。
                if (recovery.isEmpty()) digitsBefore?.let { withEditor { refreshDigitPhrasesAfterDelete(it.dropLastCharacter()) } }
                // 候选展开页：无候选无编码，收起
                service.maybeCollapseCandidatePage()
            }
        }
    }

    /**
     * Posts a rime operation to the shared input FIFO for sequential execution.
     * Ensures no interleaving with key processing.
     */
    internal fun postRimeJob(
        kind: String = "job",
        block: suspend CoroutineScope.() -> Unit,
    ) = enqueueRimeJob(kind, captureTarget = false, onRejected = null, block = block)

    internal fun postRimeJob(
        kind: String,
        onRejected: () -> Unit,
        block: suspend CoroutineScope.() -> Unit,
    ) = enqueueRimeJob(kind, captureTarget = false, onRejected = onRejected, block = block)

    private fun postTargetedRimeJob(
        kind: String = "job",
        block: suspend CoroutineScope.() -> Unit,
    ) = enqueueRimeJob(kind, captureTarget = true, onRejected = null, block = block)

    private fun enqueueRimeJob(
        kind: String,
        captureTarget: Boolean,
        onRejected: (() -> Unit)? = null,
        block: suspend CoroutineScope.() -> Unit,
    ) {
        val owner = InputCommandOwner.current.get() ?: run {
            check(android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                "A background input job cannot acquire the current editor"
            }
            val ticket = service.inputReadiness.ticket() ?: run {
                onRejected?.let { service.mainHandler.post(it) }
                return
            }
            commandOwner(ticket, if (captureTarget) service.captureEditorTargetSnapshot() else null)
        }
        val job = service.inputCommands.submit(owner.context(), kind = kind) {
            owner.requireCurrent(service.inputReadiness, service.uiState.value.inputSessionId)
            block()
        }
        if (onRejected != null) {
            job.invokeOnCompletion { cause ->
                if (cause != null) service.mainHandler.post(onRejected)
            }
        }
    }

    private fun refinedTapIndex(snapshot: CandidateState, index: Int, global: Boolean, revision: Long): Int? =
        snapshot.refinedTapGlobalIndex(index, global) { offset, count ->
            service.rimeEngine.readCandidateBatch(revision, offset, count)
        }

    suspend fun selectCandidateAsync(
        index: Int,
        expandedCandidate: RimeCandidate? = null,
        snapshot: CandidateState = service.candidateState.value,
        fromTap: Boolean = false,
        fromSpace: Boolean = false,
        bypassDisplaySourceCheck: Boolean = false,
    ) {
        InputCommandOwner.requireOwner().requireCurrent(service.inputReadiness, service.uiState.value.inputSessionId)
        if (usesDirectFieldInput) return
        if (hasPendingCandidateCommit) return
        val isT9 = isT9Schema(service.uiState.value.currentSchemaId)
        val displayed = service.candidateState.value
        val refinedHint = if (fromTap || fromSpace) service.rimeEngine.refinedRevision(snapshot.engineRevision) else null
        if (!bypassDisplaySourceCheck &&
            !snapshot.hasSameSelectionSource(displayed) && !snapshot.stillOffers(displayed, index, expandedCandidate) &&
            (refinedHint == null || snapshot.updatedTapIndex(displayed, index, expandedCandidate != null, refinedHint) == null)) {
            // 只记发生次数，用来统计点击因候选已变化而作废的频率；不记候选内容。
            FileLogger.w("InputLatency", "candidate tap dropped: source changed")
            return
        }
        if (service.japaneseInputController.commit(index)) return
        val plan = resolveSelectionRevisionPlan(
            snapshot = snapshot,
            index = index,
            expanded = expandedCandidate != null,
            isT9 = isT9,
            fromTap = fromTap,
            fromSpace = fromSpace,
            refinedRevision = refinedHint,
            isRevisionCurrent = { service.rimeEngine.isCandidateRevisionCurrent(it) },
            relocateRefined = { rev -> refinedTapIndex(snapshot, index, expandedCandidate != null, rev) },
            readLiveResult = { service.rimeEngine.readQueuedResult() },
        )
        val effectiveSnapshot: CandidateState
        val effectiveIndex: Int
        val revision: Long
        val relocated: Int?
        val ignorePendingAction: Boolean
        when (plan) {
            is SelectionRevisionPlan.Current -> {
                effectiveSnapshot = snapshot
                effectiveIndex = index
                revision = plan.revision
                relocated = null
                ignorePendingAction = false
            }
            is SelectionRevisionPlan.Refined -> {
                effectiveSnapshot = snapshot
                effectiveIndex = index
                revision = plan.revision
                relocated = plan.globalIndex
                ignorePendingAction = plan.fellBackToTop
            }
            is SelectionRevisionPlan.LiveFallback -> {
                effectiveSnapshot = snapshot.copy(
                    candidates = plan.result.candidates.map { it.text },
                    candidateComments = plan.result.candidates.map { it.comment.orEmpty() },
                    inputText = plan.result.inputText,
                    preeditText = plan.result.preeditText,
                    isComposing = true,
                    candidateActions = emptyList(),
                    engineRevision = plan.result.engineRevision,
                )
                effectiveIndex = 0
                revision = plan.result.engineRevision
                relocated = null
                ignorePendingAction = true
            }
            SelectionRevisionPlan.Dropped -> {
                FileLogger.w("InputLatency", "candidate tap dropped: revision changed; syncing UI")
                withEditor { service.updateUI() }
                return
            }
        }
        discardPreviousAssociations()
        // 展开页点选（expandedCandidate 非空）：取词/注释以展开页显示的同一份
        // 全量列表为准（所见即所得）。index 是全量索引，不得用于索引引擎当前页的
        // candidates/candidateComments——部分选拼音（SELECTION 态）或候选超页时
        // 两列表错位，全局索引套在当前页上会取错词（如点长词只上屏另一短词）。
        // 插件候选 actions 按页内索引记录，展开页索引同样不适用，直接跳过检测。
        val pendingAction = if (expandedCandidate == null && !ignorePendingAction) {
            effectiveSnapshot.candidateActions.getOrNull(effectiveIndex)
        } else {
            null
        }
        pendingAction?.glideInput?.let { input ->
            if (isT9) commitT9GlideAlternative(input, pendingAction.commitText)
            else applyGlideAlternative(input, effectiveSnapshot)
            return
        }
        if (pendingAction != null && pendingAction.isPluginCandidate) {
            // 防御：中英/方案切换后引擎组合已清空但 candidateState 残留旧候选+actions，
            // 此时点选必须回落原生路径（引擎侧 selectCandidate 失败自动防呆，与旧行为一致），
            // 否则残留插件候选会绕过引擎校验直接上屏。
            val engineHasComposition = service.rimeEngine.getInput().isNotEmpty() ||
                service.rimeEngine.getCandidates().isNotEmpty()
            if (engineHasComposition) {
                if (pendingAction.isPrivate) commitPrivateText(pendingAction.commitText, isT9)
                else commitSelectedText(pendingAction.commitText)
                return
            }
        }

        val selectedCandidate = expandedCandidate?.text
            ?: if (effectiveIndex < effectiveSnapshot.candidates.size) {
                effectiveSnapshot.candidates[effectiveIndex]
            } else null

        val candidatePinyin = if (isT9) {
            expandedCandidate?.comment
                ?: if (effectiveIndex < effectiveSnapshot.candidateComments.size) {
                    effectiveSnapshot.candidateComments[effectiveIndex]
                } else {
                    null
                }
        } else {
            null
        }

        // 在 RIME 真正 select/commit 之前，先同步通知 T9 控制器消费数字。
        // 控制器返回 true 表示输入序列已被该候选词完整消费，服务层应视为 full commit。
        // 传入候选文本用于 C++ (comment, text) 双条件精确定位（注释歧义防错码）。
        val candidateTextLength = selectedCandidate?.length ?: 0
        val fullyConsumed = if (isT9) {
            service.selectT9RightCandidate(candidatePinyin, selectedCandidate, candidateTextLength, revision) ?: return
        } else {
            false
        }

        // T9：跳过 service.rimeEngine.selectCandidate，消费已由 T9 处理器（t9_processor）
        // 独立完成。selectCandidate 会遗留 [confirmed, phony] 残留 composition 状态，
        // 导致后续 forceSendToRime 的 setInput 无法正常重建候选项（对齐 main 分支）。
        // 非 T9 才调用 selectCandidate，并用 resolveRimeCandidateIndex 修正候选 index，
        // 避免 UI 候选被过滤/重排后上屏错词。
        val selection = if (isT9) {
            null
        } else if (relocated != null) {
            service.rimeEngine.selectCandidateAtRevision(relocated, revision, global = true) ?: run {
                FileLogger.w("InputLatency", "candidate select returned null after refinement: index=$effectiveIndex relocated=$relocated; syncing UI")
                withEditor { service.updateUI() }
                return
            }
        } else {
            val rimeIndex = if (pendingAction != null && pendingAction.engineIndex >= 0) {
                // 变换映射记录的引擎候选索引（比按显示文本回查更准）
                pendingAction.engineIndex
            } else if (selectedCandidate != null) {
                resolveRimeCandidateIndex(effectiveIndex, selectedCandidate, service.rimeEngine.getCandidates().toList())
            } else {
                effectiveIndex
            }
            service.rimeEngine.selectCandidateAtRevision(rimeIndex, revision) ?: run {
                FileLogger.w("InputLatency", "candidate select returned null: index=$effectiveIndex rimeIndex=$rimeIndex; syncing UI")
                withEditor { service.updateUI() }
                return
            }
        }
        service.candidateTransform.glideAlternatives.clear()
        com.kingzcheung.xime.stats.TypingStats.onCandidatePicked(effectiveIndex,
            selectedCandidate?.let { effectiveSnapshot.correctedCandidates[it] }.orEmpty())

        // T9：跳过 service.rimeEngine.commit()，用用户点选的 selectedCandidate 作为权威上屏文本。
        val committedText = selection?.committedText.orEmpty()
        // T9 模式下 fullyConsumed 是判断 full/partial commit 的唯一权威：
        // 当控制器明确 partial commit 时，即使 RIME commit() 返回非空文本
        // （RIME 内部做了 partial commit），也不应走 full commit 路径。
        val isFullCommit = if (isT9) {
            fullyConsumed && selectedCandidate != null
        } else {
            committedText.isNotEmpty()
        }
        val confirmedTapSamples = if (isFullCommit && !isT9) tapSpatialBuffer.snapshotRawSamples() else emptyList()
        if (isFullCommit) {
            clearTapSpatial()
        } else if (!isT9) {
            val remaining = service.rimeEngine.readQueuedComposition()?.input.orEmpty()
            service.rimeEngine.setTapSpatial(tapSpatialBuffer.reconcile(remaining))
        }
        if (isFullCommit) {
            // T9 full commit：以用户点选的候选词文本为权威上屏文本；
            // 非 T9 仍用 RIME committedText（可能含简繁转换等处理）。
            val textToMerge = if (isT9 && selectedCandidate != null) {
                selectedCandidate
            } else if (committedText.isNotEmpty()) {
                committedText
            } else {
                selectedCandidate!!
            }
            // T9 full commit：partial commit 累积文本（未单独上屏，只存在于
            // service.t9PartialSegments 的 composing 区）与本次上屏文本是独立词，必须拼接，
            // 不能去重（mergePartialCommitText 仅用于显示，会吞掉重复的词）。
            // 但若点击的是 partial 词本身（RIME 无菜单、候选栏显示的就是 partial 词，
            // 无拼音注释 candidatePinyin==null），则只提交累积的 partial 文本，避免重复。
            val partialTexts = service.t9PartialSegments.map { it.text }
            val fullCommitText = if (isT9 && partialTexts.isNotEmpty()) {
                if (candidatePinyin == null) {
                    partialTexts.joinToString("")
                } else {
                    partialTexts.joinToString("") + textToMerge
                }
            } else {
                textToMerge
            }
            // 英文单词方案开着「选词后自动加空格」：点候选或按空格上屏的词后面跟一个空格，接着的键按 [EnglishAutoSpace] 处理（#311）。
            val autoSpace = !isT9 && wordsAutoSpaceAfter(fullCommitText)
            val commitResult = deliverCandidateCommit(PendingCandidateCommit(
                InputCommandOwner.requireOwner(), if (autoSpace) "$fullCommitText " else fullCommitText, isT9
            ))
            if (autoSpace && commitResult.accepted) englishAutoSpace.arm(fullCommitText)
            if (commitResult.accepted && !isT9 && effectiveSnapshot.inputText.isNotEmpty()) {
                recordPersonalChineseGlideCommit(effectiveSnapshot.inputText, fullCommitText)
                recordConfirmedTapOffsets(confirmedTapSamples)
            }
        } else {
            if (selectedCandidate != null && !com.kingzcheung.xime.settings.IncognitoState.active) {
                service.rimeEngine.undemoteZhCandidate(selectedCandidate)
            }
            withEditor {
                if (isT9) {
                    // partial commit：累积候选文本与拼音，供合并显示与 full commit 调频拼接。
                    if (selectedCandidate != null) {
                        service.t9PartialSegments.add(T9PartialSegment(selectedCandidate, candidatePinyin ?: ""))
                    }
                    // 保留状态字段，供 UI 层感知右侧选词事件
                    service.uiState.value = service.uiState.value.copy(
                        t9RightCandidateSelectedCount = service.uiState.value.t9RightCandidateSelectedCount + 1,
                        t9SelectedCandidatePinyin = candidatePinyin ?: ""
                    )
                } else {
                    service.updateUI()
                }
            }
            // Rebuild remaining code on the worker, within this selection's FIFO slot.
            if (isT9) service.t9Controller.refreshRemainingInput()
        }
    }

    /**
     * 插件候选直接上屏（所见即所得）：不经引擎 select/commit。
     * 先上屏并清空候选状态（与 enter 提交分支同序），再清引擎组合态。
     */
    internal suspend fun commitSelectedText(text: String) {
        deliverCandidateCommit(PendingCandidateCommit(
            InputCommandOwner.requireOwner(), text, false
        ))
    }

    /**
     * 通讯录的人名、号码上屏：不进 Rime 词库（不经引擎选词）、不记联想（不记上下文，下一次上屏也不和它配对）、
     * 不进打字统计、不发插件事件，上屏后不出联想。
     */
    internal suspend fun commitPrivateText(text: String, t9: Boolean) {
        deliverCandidateCommit(PendingCandidateCommit(InputCommandOwner.requireOwner(), text, t9, learnSelection = false,
            isPrivate = true))
    }

    /** A rejected commit retains its original owner and text. Retry is an explicit user action. */
    internal suspend fun commitPreparedText(text: String, t9: Boolean, caret: CommitCaret = CommitCaret.NONE,
        isPrivate: Boolean = false): TextCommitResult =
        deliverCandidateCommit(PendingCandidateCommit(InputCommandOwner.requireOwner(), text, t9, learnSelection = false,
            caret = caret, isPrivate = isPrivate))

    private suspend fun deliverCandidateCommit(pending: PendingCandidateCommit): TextCommitResult {
        val targetSnapshot = pending.owner.targetSnapshot
        if (targetSnapshot != null) {
            val stillOnTarget = withEditor { service.isEditorTargetCurrent(targetSnapshot) }
            if (!stillOnTarget) return TextCommitResult.NO_CONNECTION
        }
        var staleTarget = false
        // Must run synchronously in the same Main frame as submitText so the candidate bar never lingers while LevelDB learning runs.
        fun clearUiAfterAcceptedCommit() {
            discardPendingCandidateCommit()
            service.sessionController.resetGlideTracking()
            service.keyboardViewModel.setCandidatePageExpanded(false)
            service.t9Controller.resetDisplayAfterCommit()
            service.t9PartialSegments.clear()
            service.candidateState.value = service.candidateState.value.copy(
                inputText = "", preeditText = "", pendingEnglishText = "",
                candidates = emptyList(), candidateComments = emptyList(),
                candidateActions = emptyList(), expandedCandidates = emptyList(),
                expandedCandidateActions = emptyList(), expandedCandidatesLoaded = false, isComposing = false,
                glideUnderlineRanges = emptyList(),
                hasNextPage = false, hasPrevPage = false, isShowingRecentClipboard = false,
            )
            service.uiState.value = service.uiState.value.copy(
                t9RightCandidateSelectedCount = 0, t9SelectedCandidatePinyin = ""
            )
        }
        return pending.deliver(
            submit = { text -> withEditor {
                if (targetSnapshot != null && !service.isEditorTargetCurrent(targetSnapshot)) {
                    staleTarget = true
                    return@withEditor TextCommitResult.NO_CONNECTION
                }
                val previousText = if (pending.isPrivate) "" else service.predictionManager.lastCommittedText
                val outcome = if (pending.isPrivate) {
                    service.submitPrivateText(text, pending.caret)
                } else {
                    service.submitText(text, pending.caret)
                }
                if (outcome.accepted) {
                    clearUiAfterAcceptedCommit()
                    if (!pending.isPrivate && pending.learnSelection && previousText.isNotEmpty() && service.isChineseMode &&
                        SettingsPreferences.isSmartPredictionEnabled(service) && AssociationManager.isInitialized()) {
                        service.predictionManager.recordInputPair(previousText.last().toString(), text, previousText)
                    }
                }
                outcome
            } },
            rejected = {
                // 目标在第二次主线程提交前已切换：直接丢弃，绝不把旧目标候选存入 pendingCandidateCommit 阻挡新目标打字。
                if (staleTarget) return@deliver
                withEditor {
                    if (targetSnapshot != null && !service.isEditorTargetCurrent(targetSnapshot)) return@withEditor
                    pendingCandidateCommit = it
                    service.uiState.value = service.uiState.value.copy(rejectedCommitText = it.text)
                    FileLogger.w("InputLatency", "candidate commit not accepted: retained for retry")
                }
            },
            accepted = {
                clearSentenceEditConfirmed()
                if (!com.kingzcheung.xime.settings.IncognitoState.active) {
                    service.rimeEngine.undemoteZhCandidate(it.text)
                }
                // Learning failure is diagnostic; it must never undo accepted text.
                if (it.t9 && it.learnSelection && !service.rimeEngine.t9MemorizeSelection(it.text)) {
                    FileLogger.w("ImeKeyRouter", "Selected T9 phrase was committed but learning failed (missing captured code or dictionary write failure)")
                }
                if (it.t9) service.rimeEngine.clearQueuedT9Composition() else service.rimeEngine.clearQueuedComposition()
            },
        )
    }
    
    /**
     * 输入态判定（clear_all 与 undo_clear 共用）。
     *
     * 输入态 = 存在未上屏内容：RIME 组合（candidateState 派生字段）或英文输入
     *（pendingEnglishText 非空——英文按键不经 RIME，故 inputText/preeditText/isComposing 恒空，
     * 漏判会让 clear_all 把 composing 区文本与 pendingEnglishText 重复拼接）
     * 或 T9 partial 累积。
     * 不能用 RIME getInput()——tryLocked 锁竞争时静默返回空，会误判空闲态。
     */
    private fun hasInputState(
        candState: CandidateState,
        includeAssociation: Boolean = true,
        includeClipboard: Boolean = true,
    ): Boolean =
        candState.isComposing ||
            candState.inputText.isNotEmpty() ||
            candState.preeditText.isNotEmpty() ||
            candState.pendingEnglishText.isNotEmpty() ||
            service.t9PartialSegments.isNotEmpty() ||
            service.rimeEngine.compositionActiveForDeletion() != false ||
            (includeAssociation && candState.associationCandidates.isNotEmpty() && !candState.isDeletionRecovery && !candState.isDigitPhraseList) ||
            (includeClipboard && candState.isShowingRecentClipboard) ||
            (includeAssociation && service.predictionManager.hasPendingPrediction)

    /** Ends the composition in the input FIFO, T9's own digit state included (see [com.kingzcheung.xime.rime.RimeEngine.endQueuedComposition]). */
    internal fun endQueuedComposition() {
        clearSentenceEditConfirmed()
        clearTapSpatial()
        service.rimeEngine.endQueuedComposition(isT9Schema(service.uiState.value.currentSchemaId))
    }

    /**
     * 翻译栏开着时输入从栏换到应用输入框、或反过来：没打完的拼音和联想收掉，
     * 免得候选上屏、编码、删除一部分去旧框一部分去新框。
     */
    internal fun dropCompositionForTargetChange() {
        postRimeJob("input_target_changed") { clearInputStateForKeys() }
    }

    /**
     * 拼音写在输入框里时，用户把光标点到了编码以外（11-08 红米 K70 反馈：光标挪到中间按删除，删的是末尾）。
     * 原来组词照旧，下一下删除删的是末尾编码的字母，再写回编码时光标被拉回末尾。
     * 这里结束组词：编码字母原样留在输入框里成为普通文字（不替用户删掉看得见的字），候选和引擎清空，
     * 之后的按键作用在新光标处。排进输入队列，和按键保持先后。
     */
    internal fun finishCompositionAfterCaretLeft() {
        postRimeJob("caret_left_composition") { clearInputStateForKeys(keepInlineText = true) }
    }

    /**
     * 清空输入态（预编辑/候选/联想/partial 累积/计算器），不动已上屏文本。
     * 供 clear_composition 与 clear_all 输入态分支共用。
     *
     * 显式清 preeditText（与提交路径"残留根治"一致），不依赖 updateUI 自愈；
     * 输入框模式清 composing 区；T9 方案重置左侧候选区（其他键盘无左栏，跳过）。
     */
    private suspend fun clearInputStateForKeys(
        keepInlineText: Boolean = false,
        preserveClipboard: Boolean = false,
    ) {
        directEnglishAutoCapped = false
        discardPreviousAssociations()
        service.predictionManager.invalidatePendingPredictions()
        service.calculatorEngine.clear()
        updateCalculatorCandidates()
        service.t9PartialSegments.clear()
        endQueuedComposition()
        service.sessionController.resetGlideTracking()
        val curState = service.candidateState.value
        val keepClipboard = preserveClipboard && curState.isShowingRecentClipboard
        service.candidateState.value = curState.copy(
            candidates = if (keepClipboard) curState.candidates else emptyList(),
            candidateComments = emptyList(),
            associationCandidates = emptyList(),
            favoriteMatches = emptyList(),
            pendingEnglishText = "",
            inputText = "",
            preeditText = "",
            isComposing = false,
            glideUnderlineRanges = emptyList(),
            isShowingRecentClipboard = keepClipboard,
            clipboardImage = if (keepClipboard) curState.clipboardImage else null,
            clipboardExtractedCount = if (keepClipboard) curState.clipboardExtractedCount else 0,
            clipboardDualItems = if (keepClipboard) curState.clipboardDualItems else false,
            smsVerificationCode = if (keepClipboard) curState.smsVerificationCode else null,
            candidateActions = emptyList(),
            expandedCandidates = emptyList(),
            expandedCandidateActions = emptyList(),
            expandedCandidatesLoaded = false,
            hasNextPage = false,
            hasPrevPage = false,
            candidateFocus = null
        )
        if (TerminalEditor.inputTextLocation(service) ==
            SettingsPreferences.INPUT_TEXT_INPUT_BOX
        ) {
            withEditor {
                if (keepInlineText) service.finishComposingInputBoxKeepingText()
                else if (service.inlineComposition.active) service.endComposingInputBox()
            }
        }
        withEditor { service.keyboardViewModel.setCandidatePageExpanded(false) }
        if (isT9Schema(service.uiState.value.currentSchemaId)) {
            withEditor {
                service.t9Controller.resetDisplayAfterCommit()
                service.uiState.value = service.uiState.value.copy(
                    t9RightCandidateSelectedCount = 0,
                    t9SelectedCandidatePinyin = ""
                )
            }
        }
    }

    /**
     * 数字键盘上打完一个数字或运算符后，按光标前屏幕上的算式重新对一次（用户 11-13）：
     * 断一会（收起键盘、切走、移过光标、去符号面板打了 ×）再接着打，和前面已经上屏的算式接上算；
     * 选了「= 结果」后接着打，从结果往下算。读不到、密码框、键盘里的面板输入框不读，照原来按键记的算。
     * 刚打的字不在光标前（编辑框没收），或算式比读到的这段还长，也不动。主线程调用。
     */
    internal fun syncCalculatorWithEditor(literal: String) {
        if (literal.isEmpty() || service.uiState.value.inputTarget.isInternal || service.isSecretEditor()) return
        val ic = service.currentInputConnection ?: return
        val before = runCatching { ic.getTextBeforeCursor(CALCULATOR_CONTEXT_LENGTH, 0)?.toString() }.getOrNull() ?: return
        if (!before.endsWith(literal)) return
        val tail = com.kingzcheung.xime.calculator.CalculatorEngine.trailingExpression(before)
        val engine = service.calculatorEngine
        if (tail.isEmpty()) {
            // 光标前不是算式（移到了 abc 后面）：按键记下的旧算式也对不上屏幕了，不再给它的候选。
            if (!before.endsWith(engine.getExpression())) engine.clear()
            return
        }
        if (!tail.endsWith(literal) || tail.length >= CALCULATOR_CONTEXT_LENGTH) return
        if (tail != engine.getExpression()) engine.resume(tail)
    }

    /**
     * 更新计算器候选栏显示
     * 显示两个候选：
     * - index 0: 计算结果（如 "2"），点击直接替换为结果
     * - index 1: 带公式的结果（如 "1+1=2"），点击显示公式和结果
     */
    /** 打字时收起候选栏里的剪贴板（文字和图片）；只是不显示，不算用过，下次弹出键盘照旧按 30 秒规则给。 */
    private fun hideClipboardSuggestionsForTyping() {
        val current = service.candidateState.value
        if (!current.isShowingRecentClipboard) return
        service.candidateState.value = current.copy(candidates = emptyList(), candidateComments = emptyList(),
            clipboardImage = null, clipboardExtractedCount = 0, clipboardDualItems = false, isShowingRecentClipboard = false)
    }

    internal fun updateCalculatorCandidates() {
        val candidate = service.calculatorEngine.getCandidate()
        val result = service.calculatorEngine.getResult()
        service.candidateState.value = if (candidate != null && result.isNotEmpty()) {
            service.candidateState.value.copy(
                candidates = listOf(result, candidate),
                candidateComments = emptyList(),
                calculatorCandidates = listOf(result, candidate),
            )
        } else {
            // 如果计算器之前有显示但现在已清除，也要清空候选栏（不动剪贴板胶囊）
            if (service.candidateState.value.calculatorCandidates.isNotEmpty() && !service.calculatorEngine.isActive()) {
                service.candidateState.value.copy(
                    candidates = emptyList(),
                    candidateComments = emptyList(),
                    calculatorCandidates = emptyList(),
                )
            } else {
                service.candidateState.value
            }
        }
    }

    /** Main-thread display-only action. No engine mutation, buffer consumption or host commit. */
    internal fun highlightNextCandidate(snapshot: CandidateState) = highlightCandidate(snapshot, forward = true)

    internal fun highlightPreviousCandidate(snapshot: CandidateState) = highlightCandidate(snapshot, forward = false)

    private fun highlightCandidate(snapshot: CandidateState, forward: Boolean) {
        if (service.inputReadiness.ticket() == null || hasPendingCandidateCommit) return
        val current = service.candidateState.value
        if (!snapshot.hasSameSelectionSource(current) || snapshot.associationCandidates != current.associationCandidates ||
            (snapshot.isComposing && !service.rimeEngine.isCandidateRevisionCurrent(snapshot.engineRevision))) return
        val profile = service.uiState.value.inputProfile
        service.candidateState.value = if (forward) current.advanceT9Candidate(profile)
            else current.retreatT9Candidate(profile)
        service.sessionController.refreshInputBoxComposition()
    }

    internal fun selectCandidate(index: Int, feedback: Boolean = true) {
        forgetUndo.dismiss()
        if (usesDirectFieldInput && !service.candidateState.value.isShowingRecentClipboard) return
        if (feedback) {
            service.composeViewRef?.let { service.feedbackManager.performKeyPressEffect(view = it) }
        }
        if (service.uiState.value.isRadicalLookupMode &&
            service.schemaController.selectRadicalCandidate(index, global = false)
        ) {
            return
        }

        // 计算器模式（数字/常用符号键盘或候选栏正展示计算器结果时生效）
        val layoutState = service.keyboardViewModel.keyboardState.value
        val isCalculatorKeyboard = layoutState is com.kingzcheung.xime.ui.keyboard.KeyboardLayoutState.Number
                || layoutState is com.kingzcheung.xime.ui.keyboard.KeyboardLayoutState.CommonSymbol
        if (service.calculatorEngine.isActive() && (isCalculatorKeyboard || service.candidateState.value.showsCalculator)) {
            val result = service.calculatorEngine.getResult()
            val expression = service.calculatorEngine.getExpression()
            val formulaResult = service.calculatorEngine.getFormulaResult()
            if (result.isNotEmpty() && expression.isNotEmpty()) {
                // index 0: 纯结果（如 "2"）
                // index 1: 公式结果（如 "1+1=2"）
                val textToCommit = when (index) {
                    0 -> result
                    1 -> formulaResult
                    else -> return
                }
                val displayed = service.candidateState.value.candidates
                if (displayed == listOf(result, service.calculatorEngine.getCandidate()) &&
                    service.editorConnection()?.commitCalculatorCandidate(expression, textToCommit) == true) {
                    service.calculatorEngine.clear()
                    service.candidateState.value = CandidateState()
                }
            }
            return
        }
        
        val recentClipboard = service.recentClipboardItemsState.value
        val presentation = if (service.candidateState.value.isShowingRecentClipboard) {
            service.clipboardBarPresentation(recentClipboard)
        } else null
        val chosen = presentation?.choices?.getOrNull(index)
        if (chosen != null) {
            service.textCommit.selectClipboardItem(chosen.commitText, source = chosen.sourceText)
            // 方案 B：统一按未消费记录顺次递补（[5|4] -> [4|3] -> ... -> [1] -> 空），
            // 与 onStartInput / clipboardCollectorJob / syncRecentClipboardPreview 使用同一份数据源。
            val showCopied = com.kingzcheung.xime.clipboard.clipboardShowsInCandidateBar(service)
            val remaining = service.clipboardManager.getRecentItems(30, includeCopied = showCopied)
            service.updateRecentClipboardAfterSelection(remaining)
        } else {
            val snapshot = service.candidateState.value
            service.sessionController.cancelOmissionRefinement()
            if (commitHeldCandidateEnglish(snapshot, index)) return
            postTargetedRimeJob("select") {
                selectCandidateAsync(index, snapshot = snapshot, fromTap = true)
            }
        }
    }

    /** 中文键盘且不在临时英文状态。物理键盘下 isChineseMode 依赖屏幕键盘上报，改看输入方案的语言。 */
    private fun chineseKeyboardActive(): Boolean = service.uiState.value.let {
        !it.isAsciiMode && it.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE
    }

    /** Read the Shift/drag state on release, before the gesture clears it. Resolve the displayed item's source. */
    private fun commitHeldCandidateEnglish(snapshot: CandidateState, index: Int, global: Boolean = false): Boolean {
        val screenShiftHeld = service.keyboardViewModel.shiftMode.value == com.kingzcheung.xime.viewmodel.ShiftMode.HELD
        if (!com.kingzcheung.xime.gloss.CandidateGlossary.swapHeld(screenShiftHeld) || !chineseKeyboardActive()) return false
        val english = snapshot.englishForHeldSelection(index, global) ?: return false
        val expanded = if (global) snapshot.expandedCandidates[index] else null
        val t9 = isT9Schema(service.uiState.value.currentSchemaId)
        postTargetedRimeJob("select") {
            if (snapshot.stillOffers(service.candidateState.value, index, expanded)) commitPreparedText(english, t9)
        }
        com.kingzcheung.xime.gloss.CandidateGlossary.t9NextHeld.value = false
        if (screenShiftHeld) service.keyboardViewModel.onCharacterTyped()
        return true
    }

    /**
     * 物理键盘按住 Shift 加数字或空格选候选（释义词典已加载、中文正在组词时）：有英文上屏英文，
     * 没有照常上中文。按编码处理完后的候选来定位，与不按 Shift 时选的是同一条。返回是否接管了这个键。
     */
    internal fun selectHardwareCandidateWithShift(keyCode: Int): Boolean {
        val before = service.candidateState.value
        if (!takesOverShiftedCandidateKey(keyCode, shiftPressed = true, chinese = chineseKeyboardActive(),
                glossLoaded = com.kingzcheung.xime.gloss.CandidateGlossary.isLoaded,
                composingWithCandidates = before.isComposing && before.candidates.isNotEmpty())) return false
        postTargetedRimeJob("select") {
            val (state, index) = withEditor {
                val current = service.candidateState.value
                current to hardwareWindowStart(current) + shiftedCandidateOffset(keyCode) {
                    hardwareCandidateHighlight(current, english = false,
                        predictionPending = service.predictionManager.hasPendingPrediction)
                }!!
            }
            val word = state.candidates.getOrNull(index) ?: return@postTargetedRimeJob
            val english = shiftSelectionEnglish(word, com.kingzcheung.xime.gloss.CandidateGlossary::englishFor)
            if (english != null) commitPreparedText(english, isT9Schema(service.uiState.value.currentSchemaId))
            else selectCandidateAsync(index, snapshot = state)
        }
        return true
    }

    internal fun deleteCandidate(displayIndex: Int) = forgetCandidate(displayIndex, global = false)

    private fun forgetCandidate(index: Int, global: Boolean) {
        val snapshot = service.candidateState.value
        val target = snapshot.forgetTarget(index, global)
        if (target == null) {
            showForgetResult("", -1)
            return
        }
        postRimeJob {
            if (!snapshot.hasSameSelectionSource(service.candidateState.value)) {
                showForgetResult(target.text, 0)
                return@postRimeJob
            }
            val text = target.text
            if (forgetEnglishWord(text)) return@postRimeJob
            val engineIndex = if (global) target.index else resolveRimeCandidateIndex(
                target.index, text, service.rimeEngine.getCandidates().toList()
            )
            val outcome = service.rimeEngine.forgetCandidateUndoable(
                engineIndex, snapshot.engineRevision, expectedText = text, global = global,
                snapshotFile = forgetUndo.snapshotFile,
            )
            val result = outcome.result
            FileLogger.i(
                XimeInputMethodService.TAG,
                "ForgetCandidate: len=${text.length} global=$global index=$engineIndex result=$result undo=${outcome.undo != null}"
            )
            if (result == 2) {
                val englishDemoted = demoteEnglishWord(text, showToast = false)
                val mixedDemoted = !englishDemoted && demoteMixedCandidateEnglishWord(text, showToast = false)
                if (englishDemoted || mixedDemoted) {
                    val msgResult = if (mixedDemoted) com.kingzcheung.xime.rime.FORGET_MIXED_DEMOTED else 4
                    val demoteUndo = outcome.undo?.forKind(com.kingzcheung.xime.rime.RimeEngine.ForgetUndoKind.ENGLISH_DEMOTE)
                    if (demoteUndo != null) {
                        withEditor { forgetUndo.offer(demoteUndo, forgetMessage(text, msgResult)) }
                    } else {
                        showForgetResult(text, msgResult)
                    }
                    return@postRimeJob
                }
            }
            val undo = outcome.undo?.takeIf { result in com.kingzcheung.xime.rime.UNDOABLE_FORGET_RESULTS }
            if (undo != null) {
                // 可撤销窗口（3 秒）内延后清理个人联想、句内词对与滑行偏好：撤销直接取消清理，完整保留原学习状态；
                // 超时、继续输入或再次忘记时由 CandidateForgetUndo 统一结算一次。
                withEditor {
                    refreshAfterForget(service.uiState.value.currentSchemaId)
                    forgetUndo.offer(undo, forgetMessage(text, result)) {
                        postRimeJob("forget_aux_settle") { forgetAuxiliaryLearning(text) }
                    }
                }
                return@postRimeJob
            }
            val auxForgot = if (result != 0) forgetAuxiliaryLearning(text) else false
            if (result == 2 && !auxForgot && service.rimeEngine.demoteZhCandidate(text)) {
                val zhUndo = outcome.undo?.forKind(com.kingzcheung.xime.rime.RimeEngine.ForgetUndoKind.ZH_DEMOTE)
                withEditor {
                    refreshAfterForget(service.uiState.value.currentSchemaId)
                    if (zhUndo != null) {
                        forgetUndo.offer(zhUndo, forgetMessage(text, 4))
                    } else {
                        showForgetResult(text, 4)
                    }
                }
                return@postRimeJob
            }
            outcome.undo?.userDict?.delete()
            val effectiveResult = if (result == 2 && auxForgot) 1 else result
            withEditor {
                refreshAfterForget(service.uiState.value.currentSchemaId)
                showForgetResult(text, effectiveResult)
            }
        }
    }

    /** 键盘顶上「撤销」：把刚才删掉的候选放回（用户词库、英文记忆、侧表词频、固定位置），再重出候选。 */
    internal fun undoForgetCandidate() {
        val undo = forgetUndo.take() ?: return
        postRimeJob {
            val restored = service.rimeEngine.undoForget(undo)
            val isEnglishKind = undo.undoKind == com.kingzcheung.xime.rime.RimeEngine.ForgetUndoKind.ENGLISH_DEMOTE ||
                undo.undoKind == com.kingzcheung.xime.rime.RimeEngine.ForgetUndoKind.ENGLISH_MEMORY ||
                undo.undoKind == com.kingzcheung.xime.rime.RimeEngine.ForgetUndoKind.ENGLISH_ASSOCIATION
            if (restored && isEnglishKind) {
                englishCompletionCache.clear()
            }
            FileLogger.i(XimeInputMethodService.TAG, "ForgetCandidate undo: len=${undo.text.length} kind=${undo.undoKind} restored=$restored")
            val refreshAssoc = if (restored && undo.undoKind == com.kingzcheung.xime.rime.RimeEngine.ForgetUndoKind.ENGLISH_ASSOCIATION) {
                withEditor {
                    val current = service.candidateState.value
                    if (!undo.englishPrefix.isNullOrEmpty() && current.pendingEnglishText == undo.englishPrefix) current else null
                }
            } else null
            if (refreshAssoc != null) {
                requestEnglishCompletions(refreshAssoc)
            }
            withEditor {
                refreshAfterForget(service.uiState.value.currentSchemaId)
                val message = if (restored) "已放回「${undo.text}」" else "输入已经变了，没能放回「${undo.text}」"
                android.widget.Toast.makeText(service, message, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** 左右滑走顶部「已忘记...」撤销提示条：仅收起提示，不影响已删除的词库结果。 */
    internal fun dismissForgetUndo() = forgetUndo.dismiss()

    private fun refreshAfterForget(schemaId: String) {
        if (isT9Schema(schemaId)) service.t9Controller.refreshAfterPreeditEdit() else service.updateUI()
    }
    
    internal fun pageDown() {
        postRimeJob {
            service.rimeEngine.pageDown()
            withEditor {
                service.updateUI()
            }
        }
    }
    
    internal fun pageUp() {
        postRimeJob {
            service.rimeEngine.pageUp()
            withEditor {
                service.updateUI()
            }
        }
    }

    /**
     * 候选展开页点选：按跨页全局索引选词（select_candidate，区别于候选栏的
     * 当前页内索引 select_candidate_on_current_page）。
     *
     * 关键：rime 的 select 只是把候选放进内部 commit 缓冲，宿主必须再调
     * [RimeEngine.commit]（get_commit）拉取文本并自行上屏——只刷新 composition
     * 拿不到上屏内容（编码已消费、字却丢失，即此前"展开页点选无法上屏"的根因）。
     */
    internal fun selectCandidateGlobal(globalIndex: Int, feedback: Boolean = true) {
        forgetUndo.dismiss()
        // 点选震动反馈与候选栏同源（performKeyPressEffect），保证手感一致
        if (feedback) {
            service.composeViewRef?.let { service.feedbackManager.performKeyPressEffect(view = it) }
        }
        if (service.uiState.value.isRadicalLookupMode &&
            service.schemaController.selectRadicalCandidate(globalIndex, global = true)
        ) {
            return
        }
        // 入队前先按全局索引取全量候选：调用线程读到的 expandedCandidates 正是
        // UI 渲染的同一份列表；入队后再取可能被编码刷新清空/重建而扑空
        val snapshot = service.candidateState.value
        service.sessionController.cancelOmissionRefinement()
        if (commitHeldCandidateEnglish(snapshot, globalIndex, global = true)) return
        postTargetedRimeJob("select") {
            selectCandidateGlobalAsync(globalIndex, snapshot)
        }
    }

    private suspend fun selectCandidateGlobalAsync(globalIndex: Int, snapshot: CandidateState) {
        InputCommandOwner.requireOwner().requireCurrent(service.inputReadiness, service.uiState.value.inputSessionId)
        if (usesDirectFieldInput) return
        if (hasPendingCandidateCommit) {
            FileLogger.w("InputLatency", "global candidate tap dropped: pending commit")
            return
        }
            val expandedCandidate = snapshot.expandedCandidates.getOrNull(globalIndex) ?: run {
                FileLogger.w("InputLatency", "global candidate tap dropped: index out of range ($globalIndex/${snapshot.expandedCandidates.size})")
                return
            }
            if (service.japaneseInputController.commit(globalIndex)) return
            val displayed = service.candidateState.value
            val refined = service.rimeEngine.refinedRevision(snapshot.engineRevision)
            if (!snapshot.stillOffers(displayed, globalIndex, expandedCandidate) &&
                (refined == null || snapshot.updatedTapIndex(displayed, globalIndex, true, refined) == null)) {
                FileLogger.w("InputLatency", "global candidate tap dropped: source changed")
                return
            }
            val revision = refined ?: snapshot.engineRevision
            if (!service.rimeEngine.isCandidateRevisionCurrent(revision)) {
                FileLogger.w("InputLatency", "global candidate tap dropped: revision changed; syncing UI")
                withEditor { service.updateUI() }
                return
            }
            val pendingAction = snapshot.expandedCandidateActions.getOrNull(globalIndex)
            pendingAction?.glideInput?.let { input ->
                discardPreviousAssociations()
                if (isT9Schema(service.uiState.value.currentSchemaId)) commitT9GlideAlternative(input, pendingAction.commitText)
                else applyGlideAlternative(input, snapshot)
                return
            }
            if (pendingAction != null && pendingAction.isPluginCandidate) {
                val engineHasComposition = service.rimeEngine.getInput().isNotEmpty() ||
                    service.rimeEngine.getCandidates().isNotEmpty()
                if (engineHasComposition) {
                    discardPreviousAssociations()
                    if (pendingAction.isPrivate) commitPrivateText(pendingAction.commitText, isT9Schema(service.uiState.value.currentSchemaId))
                    else commitSelectedText(pendingAction.commitText)
                    return
                }
            }
            val engineIndex = pendingAction?.engineIndex?.takeIf { it >= 0 } ?: globalIndex
            // T9 方案的选词消费由 t9_processor 独立完成，直接调引擎 select 会
            // 遗留 [confirmed, phony] 残留组合态（见 selectCandidateAsync 注释），
            // 降级走候选栏同款路径；取词/注释必须用展开页同一份全量候选——
            // 全局索引与引擎当前页列表错位时会取错词/丢字
            if (isT9Schema(service.uiState.value.currentSchemaId)) {
                selectCandidateAsync(engineIndex, expandedCandidate, snapshot, fromTap = true)
                return
            }
            val resolvedIndex = if (refined == null) engineIndex
                else refinedTapIndex(snapshot, globalIndex, true, refined) ?: run {
                    withEditor { service.updateUI() }
                    return
                }
            val selection = service.rimeEngine.selectCandidateAtRevision(resolvedIndex, revision, global = true) ?: run {
                FileLogger.w("InputLatency", "global candidate select returned null: globalIndex=$globalIndex engineIndex=$resolvedIndex; syncing UI")
                withEditor { service.updateUI() }
                return
            }
            service.candidateTransform.glideAlternatives.clear()
            com.kingzcheung.xime.stats.TypingStats.onCandidatePicked(engineIndex,
                snapshot.correctedCandidates[expandedCandidate.text].orEmpty())
            val committedText = selection.committedText
            if (committedText.isNotEmpty()) {
                clearTapSpatial()
                val autoSpace = wordsAutoSpaceAfter(committedText)
                val delivered = deliverCandidateCommit(PendingCandidateCommit(
                    InputCommandOwner.requireOwner(), if (autoSpace) "$committedText " else committedText, false
                ))
                if (autoSpace && delivered.accepted) englishAutoSpace.arm(committedText)
            } else {
                if (!com.kingzcheung.xime.settings.IncognitoState.active) {
                    service.rimeEngine.undemoteZhCandidate(expandedCandidate.text)
                }
                val remaining = service.rimeEngine.readQueuedComposition()?.input.orEmpty()
                service.rimeEngine.setTapSpatial(tapSpatialBuffer.reconcile(remaining))
                // 引擎未产生 commit（选中后继续组句的多段场景）：刷新组合态
                withEditor {
                    service.updateUI()
                }
            }
    }

    /** 展开页使用同一原生候选版本与全局索引执行反馈，再重读候选。 */
    internal fun deleteCandidateGlobal(globalIndex: Int) = forgetCandidate(globalIndex, global = true)

    /** 长按忘词同步清理句内上下文词对、个人联想正负表、词组接续学习表和滑行短语偏好，防止删后从辅助存储复活。 */
    private fun forgetAuxiliaryLearning(text: String): Boolean {
        if (text.isEmpty()) return false
        val filesDir = service.filesDir
        val rimeDir = java.io.File(filesDir, "rime")
        val f1 = runCatching { SentenceEditPairLearning.forgetWord(rimeDir, text) }.getOrDefault(false)
        val f2 = runCatching { com.kingzcheung.xime.association.PersonalAssociationBooster.forgetWord(filesDir, text) }.getOrDefault(false)
        val f3 = runCatching { com.kingzcheung.xime.glide.PersonalGlideCalibration.forgetWord(filesDir, text) }.getOrDefault(false)
        val f4 = runCatching { com.kingzcheung.xime.association.AssociationManager.forgetWord(text) }.getOrDefault(false)
        return f1 || f2 || f3 || f4
    }

    /**
     * 长按「固定」：这个词在当前编码下排第一，固定多个按先后排；「取消固定」回到原位。
     * 按文字固定，存 cyime_pins.txt（与 Windows 版同一格式）；不在引擎候选里的词（插件注入）固定不了，只提示。
     */
    internal fun pinCandidate(text: String, pinned: Boolean) {
        val snapshot = service.candidateState.value
        postRimeJob {
            if (!snapshot.hasSameSelectionSource(service.candidateState.value)) return@postRimeJob
            val done = service.rimeEngine.setCandidatePinnedAtRevision(text, pinned, snapshot.engineRevision)
            FileLogger.i(XimeInputMethodService.TAG, "PinCandidate: text='$text' pinned=$pinned result=$done")
            if (done) {
                withEditor { service.updateUI() }
            } else if (pinned) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(service, "「$text」不能固定", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /**
     * 长按「固定在第 N 位」：这个词在当前编码下锁在第 [place] 位，别的词照常学习、排在空出来的位置。
     * 和「固定」存在同一个 cyime_pins.txt（第四列是位置）。
     */
    internal fun pinCandidateAt(text: String, place: Int) {
        val snapshot = service.candidateState.value
        postRimeJob {
            if (!snapshot.hasSameSelectionSource(service.candidateState.value)) return@postRimeJob
            val done = service.rimeEngine.setCandidatePinnedAtPlace(text, place, snapshot.engineRevision)
            FileLogger.i(XimeInputMethodService.TAG, "PinCandidateAt: text='$text' place=$place result=$done")
            if (done) {
                withEditor { service.updateUI() }
            } else {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(service, "「$text」不能固定", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /** 查询英文直输候选在当前前缀下的固定状态与当前展示位次：[0-based pinnedIndex (未固定为 -1), 1-based currentPlace]。 */
    internal fun englishAssociationPinPlaces(word: String): IntArray? {
        val current = service.candidateState.value
        val prefix = current.pendingEnglishText
        if (prefix.isEmpty() || word.isEmpty()) return null
        val rimeDir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(service)
        val pinned = com.kingzcheung.xime.settings.EnglishCandidatePins.pinnedIndex(rimeDir, prefix, word)
        val displayIndex = current.englishDisplayAssociations().indexOf(word)
        val place = if (displayIndex >= 0) displayIndex + 1 else 0
        return intArrayOf(pinned, place)
    }

    /** 英文直输长按固定/取消固定候选（place=null 取消固定；1=首位；2..9=第 N 位），立即重排当前候选栏。 */
    internal fun pinEnglishAssociation(word: String, place: Int?) {
        val snapshot = service.candidateState.value
        val prefix = snapshot.pendingEnglishText
        if (prefix.isEmpty() || word.isEmpty()) return
        postRimeJob {
            val rimeDir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(service)
            val changed = if (place == null) {
                com.kingzcheung.xime.settings.EnglishCandidatePins.unpin(rimeDir, prefix, word)
            } else {
                com.kingzcheung.xime.settings.EnglishCandidatePins.pin(rimeDir, prefix, word, place)
            }
            if (!changed) return@postRimeJob
            englishCompletionCache.clear()
            val updatedPins = com.kingzcheung.xime.settings.EnglishCandidatePins.pinsFor(rimeDir, prefix)
            val hasTopPin = updatedPins.any { it.place == 1 }
            if (hasTopPin && pendingEnglishAutoCorrection?.first == prefix) {
                pendingEnglishAutoCorrection = null
            }
            withEditor {
                val current = service.candidateState.value
                if (current.pendingEnglishText == prefix) {
                    service.candidateState.value = current.copy(
                        englishPins = updatedPins,
                        englishAutoCorrectionWord = if (hasTopPin) null else current.englishAutoCorrectionWord,
                    )
                }
            }
        }
    }

    /** 英文直输候选栏长按遗忘英文词（个人记忆词直接移除，内置词降权不再推荐，并解除该词自动纠错屏蔽）：纳入 3 秒撤销条（E-23）。 */
    internal fun deleteEnglishAssociation(text: String) {
        postRimeJob {
            val rimeDir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(service)
            val sideSnapshot = service.rimeEngine.captureSideFiles(
                rimeDir,
                com.kingzcheung.xime.rime.ENGLISH_FORGET_SIDE_FILES,
            )
            val restoreRejected = englishAutoCorrectTracker.clearRejectedUndoable(text)
            val wasRejected = restoreRejected != null
            val forgotten = com.kingzcheung.xime.settings.EnglishWordMemory.forget(rimeDir, text)
            val isBuiltin = com.kingzcheung.xime.association.AssociationService.isBuiltinEnglishWord(text)
            val demoted = if (isBuiltin) {
                com.kingzcheung.xime.settings.EnglishWordMemory.demote(rimeDir, text)
            } else false
            val unpinned = com.kingzcheung.xime.settings.EnglishCandidatePins.unpinWordEverywhere(rimeDir, text)
            if (!forgotten && !demoted && !wasRejected && !unpinned) return@postRimeJob
            englishCompletionCache.clear()
            if (pendingEnglishAutoCorrection?.second?.word?.equals(text, ignoreCase = true) == true) {
                pendingEnglishAutoCorrection = null
            }
            val prefixSnapshot = service.candidateState.value.pendingEnglishText
            val refreshTarget = withEditor {
                val current = service.candidateState.value
                val nextAuto = current.englishAutoCorrectionWord?.takeUnless { it.equals(text, ignoreCase = true) }
                val updated = current.copy(
                    associationCandidates = current.associationCandidates.filterNot { it.equals(text, ignoreCase = true) },
                    englishAutoCorrectionWord = nextAuto,
                    englishCorrectionWords = current.englishCorrectionWords.filterNotTo(HashSet()) { it.equals(text, ignoreCase = true) },
                    englishPins = current.englishPins.filterNot { it.word.equals(text, ignoreCase = true) },
                )
                service.candidateState.value = updated
                if (updated.pendingEnglishText.equals(text, ignoreCase = true)) updated else null
            }
            if (refreshTarget != null) {
                requestEnglishCompletions(refreshTarget)
            }
            val assocUndo = com.kingzcheung.xime.rime.RimeEngine.ForgetSnapshot(
                text = text,
                schemaId = service.uiState.value.currentSchemaId,
                input = "",
                userDict = forgetUndo.snapshotFile,
                englishFiles = sideSnapshot,
                pinnedPlace = null,
                undoKind = com.kingzcheung.xime.rime.RimeEngine.ForgetUndoKind.ENGLISH_ASSOCIATION,
                englishPrefix = prefixSnapshot,
                onUndoRestored = restoreRejected,
            )
            withEditor { forgetUndo.offer(assocUndo, forgetMessage(text, 3)) }
        }
    }

    /** 编辑保存个人英文记忆词后清补全缓存，并强制刷新当前合成与界面。 */
    internal fun onEnglishMemoryUpdated() {
        postRimeJob {
            englishCompletionCache.clear()
            service.rimeEngine.refreshComposition()
            withEditor { service.updateUI() }
        }
    }

    /** A remembered hand-typed English word (lua/cyime_en_memory.lua) has no Rime record: forget it from its file with undo snapshot (E-23). */
    private suspend fun forgetEnglishWord(text: String): Boolean {
        val schemaId = service.uiState.value.currentSchemaId
        if (!supportsEnglishMemoryRecallSchema(schemaId)) return false
        val rimeDir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(service)
        val sideSnapshot = service.rimeEngine.captureSideFiles(
            rimeDir,
            com.kingzcheung.xime.rime.ENGLISH_FORGET_SIDE_FILES,
        )
        val pinBefore = service.rimeEngine.candidatePinInfo(text)?.takeIf { it.pinned }?.pinnedPlace
        val inputBefore = service.rimeEngine.readQueuedComposition()?.input.orEmpty()
        // 精确大小写匹配：忘掉内置小写 gemini 时不误删个人记忆里的大写 Gemini。
        if (!com.kingzcheung.xime.settings.EnglishWordMemory.forget(rimeDir, text, exactCase = true)) return false
        englishCompletionCache.clear()
        // 若该词曾被固定在当前编码下，顺带取消固定，避免删后仍被钉在前排。
        service.rimeEngine.unpinCandidateIfPinned(text)
        // 强制重算当前未确认合成，使候选栏立即刷新（避免 setInput 同串复用旧段缓存）。
        service.rimeEngine.refreshComposition()
        // 词库里也有这个词（回车打过的 appointment）：忘掉记录后它还在候选里，直接按词库英文词降权。
        val stillInCandidates = service.rimeEngine.getCandidates().any { it == text }
        val demotedToo = if (stillInCandidates) demoteEnglishWord(text, showToast = false) else false
        val undoSnapshot = com.kingzcheung.xime.rime.RimeEngine.ForgetSnapshot(
            text = text,
            schemaId = schemaId,
            input = inputBefore,
            userDict = forgetUndo.snapshotFile,
            englishFiles = sideSnapshot,
            pinnedPlace = pinBefore,
            undoKind = com.kingzcheung.xime.rime.RimeEngine.ForgetUndoKind.ENGLISH_MEMORY,
        )
        val message = forgetMessage(text, if (demotedToo) 4 else 3)
        withEditor {
            service.updateUI()
            forgetUndo.offer(undoSnapshot, message)
        }
        return true
    }

    /**
     * 长按删除一个没有学习记录的词库英文词：记进 cyime_en_demoted.txt，lua/cyime_en_memory.lua 把它排到前四个候选之后；
     * 再选它或回车打它就回到原位。覆盖所有挂载 cyime_en_memory.lua 的中文方案（26 键、九键、14 键）；英文单词方案全是英文，不放后面。
     */
    private suspend fun demoteEnglishWord(
        text: String,
        displayText: String = text,
        showToast: Boolean = true,
        messageResult: Int = 4,
    ): Boolean {
        val uiState = service.uiState.value
        val allowSchema = supportsEnglishMemoryRecallSchema(uiState.currentSchemaId) ||
            uiState.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.EXTERNAL
        if (!allowSchema) return false
        val rimeDir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(service)
        if (!com.kingzcheung.xime.settings.EnglishWordMemory.demote(rimeDir, text)) return false
        englishCompletionCache.clear()
        service.rimeEngine.unpinCandidateIfPinned(text)
        if (displayText != text) {
            service.rimeEngine.unpinCandidateIfPinned(displayText)
        }
        service.rimeEngine.refreshComposition()
        withEditor { service.updateUI() }
        if (showToast) showForgetResult(displayText, messageResult)
        return true
    }

    /**
     * 长按忘记「中文+英文」混输候选（例如 `锁甲sith`）：由于该候选由 Lua 混输拼出，不在中文用户词库里，
     * 抽取其中英文词（`sith`）写入降权表并清理其个人英文记忆，使下次小写输入不再自动拼出该英文词；
     * 仍可通过 Shift 大写或回车手打重新启用。
     */
    private suspend fun demoteMixedCandidateEnglishWord(candidateText: String, showToast: Boolean = true): Boolean {
        val word = extractMixedEnglishWordForDemote(candidateText) ?: return false
        val rimeDir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(service)
        com.kingzcheung.xime.settings.EnglishWordMemory.forget(rimeDir, word, exactCase = false)
        return demoteEnglishWord(
            word,
            displayText = candidateText,
            showToast = showToast,
            messageResult = com.kingzcheung.xime.rime.FORGET_MIXED_DEMOTED,
        )
    }

    /**
     * 忘掉学习的结果提示：用户看不到词库内部状态，只有这句话说明发生了什么。
     * result 同 forgetCandidate：1 忘掉后仍是词库里的词、2 没有学习记录、3 忘掉后不再出现（自造词）；
     * 4 词库英文词排到后面（demoteEnglishWord）。
     */
    private fun showForgetResult(text: String, result: Int) {
        val message = forgetMessage(text, result)
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(service, message, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun forgetMessage(text: String, result: Int): String = when (result) {
        -1 -> "这条候选不支持忘记"
        0 -> "未能忘记，请重新长按候选"
        1 -> "已忘掉「$text」的学习记录，回到词库原来的位置"
        3 -> "已删除自造的「$text」，以后再用会重新记住"
        4 -> "「$text」以后排到后面，再选它就回到原位"
        com.kingzcheung.xime.rime.FORGET_SENTENCE_BLOCKED -> "这串编码不再首选这条整句「$text」，手选一次就回到原位"
        com.kingzcheung.xime.rime.FORGET_MIXED_DEMOTED -> {
            val word = extractMixedEnglishWordForDemote(text)
            if (word != null) "已隐藏「$text」混输（大写或手打 $word 恢复）" else "已隐藏「$text」混输"
        }
        else -> "「$text」没有学习记录，不会删掉，排序不变"
    }

}

/** 物理键盘 Shift 加数字（1…9、0）或空格对应的候选位置，相对工具栏当前窗口；空格取高亮项，其它键为 null。 */
internal fun shiftedCandidateOffset(keyCode: Int, highlight: () -> Int): Int? =
    if (keyCode == KeyEvent.KEYCODE_SPACE) highlight() else hardwareCandidateDigitIndex(keyCode, shifted = false)

private val MIXED_EN_TOKEN_REGEX = Regex("[A-Za-z]{2,40}")

/**
 * 从中英混输候选（同时包含非 ASCII 字符与 2-40 位英文字母段，如 `锁甲sith`、`我的code`）中提取需要降权的英文词。
 * 若包含多个英文段，优先选最长段（等长取末尾段）；纯中文或纯英文返回 null。
 */
internal fun extractMixedEnglishWordForDemote(text: String): String? {
    if (text.isEmpty() || text.none { it.code > 0x7F }) return null
    val tokens = MIXED_EN_TOKEN_REGEX.findAll(text).map { it.value }.toList()
    if (tokens.isEmpty()) return null
    var best = tokens.first()
    for (token in tokens.drop(1)) {
        if (token.length >= best.length) best = token
    }
    return best
}

/**
 * 物理键盘带 Shift 的键是否由“按住 Shift 选候选”接管：只在中文组词、有候选时。Shift+空格总是接管
 * （否则它被当成“输入一个空格”：先上中文首选、再多补一个空格）；Shift+数字只在释义词典生效时接管，
 * 平时仍输入 ! @ # 等符号。没按 Shift 的键一律不接管，行为不变。
 */
internal fun takesOverShiftedCandidateKey(
    keyCode: Int, shiftPressed: Boolean, chinese: Boolean, glossLoaded: Boolean, composingWithCandidates: Boolean,
): Boolean = shiftPressed && chinese && composingWithCandidates &&
    (keyCode == KeyEvent.KEYCODE_SPACE || glossLoaded && hardwareCandidateDigitIndex(keyCode, shifted = false) != null)

/**
 * 送进第三方方案前换成半角：中文状态下角标、长按打出的是全角（｀ ； ／ 等，U+FF01–FF5E），
 * 方案的字母表和 recognizer 规则写的是半角（万象的 `` ^` `` 部件组字，#118）；句号 。 按 . 算。
 */
internal fun schemeCodeChar(ch: Char): Char = when (ch) {
    '。' -> '.'
    in '！'..'～' -> (ch.code - 0xFEE0).toChar()
    else -> ch
}

/** 按住 Shift 选中的候选要上屏的英文；null 表示照常上屏中文。两种情况都只上屏这个词本身，不附加空格。 */
internal fun shiftSelectionEnglish(candidate: String, englishFor: (String) -> String?): String? = englishFor(candidate)

/**
 * 第三方外部方案正在打字时，屏幕角标／数字行输入的数字是否交给 Rime 编码：
 * - 若该数字不在方案选词键中（例如声笔 sbxm 将 menu/alternative_select_keys 改为非数字，#106，或方案仅用 1-6 选词、7-0 当声调），交给 Rime 编码；
 * - 若当前输入串以方案 recognizer 前缀起头（例如 V 计算器、R 日期/大写数字、U Unicode、/ 快捷指令），数字属于前缀参数，交给 Rime；
 * - 其余普通打字且有候选时，若数字属于方案选词键（默认 1234567890，如万象方案），不再交给 Rime 触发 selector 选词，
 *   回退到字面上屏（先上屏首选候选再接数字），与内置拼音方案保持一致。
 */
internal fun shouldRouteExternalDigitToRime(
    digit: Char,
    inAlphabet: Boolean,
    isSelectKey: Boolean,
    hasCandidates: Boolean,
    composingInput: String,
    recognizerLeadChars: Set<Char>,
): Boolean {
    if (!inAlphabet) return false
    if (!hasCandidates || !isSelectKey) return true
    return composingInput.isNotEmpty() && composingInput[0] in recognizerLeadChars
}

/** 接算式时读光标前多少字；算式比这还长就不接（读到的只是后半截）。 */
private const val CALCULATOR_CONTEXT_LENGTH = 256

/** 选词／空格上屏前对引擎修订号的解析结果。 */
internal sealed interface SelectionRevisionPlan {
    data class Current(val revision: Long) : SelectionRevisionPlan
    data class Refined(val revision: Long, val globalIndex: Int, val fellBackToTop: Boolean) : SelectionRevisionPlan
    data class LiveFallback(val result: com.kingzcheung.xime.rime.RimeProcessResult) : SelectionRevisionPlan
    data object Dropped : SelectionRevisionPlan
}

/**
 * 决策一次选词或空格上屏应该使用哪个引擎修订号与候选索引：
 * - 点选（[fromTap]）：仅当修订号未变、或停顿补算（[refinedRevision]）中仍能精确定位到同一候选词时提交，否则丢弃防误上屏；
 * - 非九键空格首选（[fromSpace] && ![isT9] && ![expanded] && [index] == 0）：
 *   若停顿补算已推进修订号，优先重定位到界面当时展示的首选词；若首选已被补算替换，则提交补算后的新首选，不静默吞掉空格；
 *   若因其他原因 UI 修订号落后于 FIFO 引擎，则读取最新队列态并提交当前引擎首选。
 */
internal fun resolveSelectionRevisionPlan(
    snapshot: CandidateState,
    index: Int,
    expanded: Boolean,
    isT9: Boolean,
    fromTap: Boolean,
    fromSpace: Boolean,
    refinedRevision: Long?,
    isRevisionCurrent: (Long) -> Boolean,
    relocateRefined: (Long) -> Int?,
    readLiveResult: () -> com.kingzcheung.xime.rime.RimeProcessResult?,
): SelectionRevisionPlan {
    val refined = if (fromTap || fromSpace) refinedRevision else null
    val revision = refined ?: snapshot.engineRevision
    if (!isRevisionCurrent(revision)) {
        if (fromSpace && !isT9 && !expanded && index == 0) {
            val live = readLiveResult()?.takeIf { it.inputText.isNotEmpty() && it.candidates.isNotEmpty() }
            if (live != null) return SelectionRevisionPlan.LiveFallback(live)
        }
        return SelectionRevisionPlan.Dropped
    }
    if (refined != null) {
        val relocated = relocateRefined(refined)
        if (relocated != null) return SelectionRevisionPlan.Refined(refined, relocated, fellBackToTop = false)
        if (fromSpace && !isT9 && !expanded && index == 0) {
            return SelectionRevisionPlan.Refined(refined, globalIndex = 0, fellBackToTop = true)
        }
        return SelectionRevisionPlan.Dropped
    }
    return SelectionRevisionPlan.Current(revision)
}
