package com.kingzcheung.xime.service

import com.kingzcheung.xime.rime.RimeCandidate

data class CandidateState(
    val candidates: List<String> = emptyList(),
    val candidateComments: List<String> = emptyList(),
    val inputText: String = "",
    val preeditText: String = "",
    val isComposing: Boolean = false,
    /** 当前组合编码中来自滑行输入的字符区间（仅滑行片段在编码下显示横线，点按片段不显示）。 */
    val glideUnderlineRanges: List<IntRange> = emptyList(),
    val hasNextPage: Boolean = false,
    val hasPrevPage: Boolean = false,
    val associationCandidates: List<String> = emptyList(),
    val pendingEnglishText: String = "",
    /** Hold the idle toolbar until the first English completion lookup finishes. */
    val englishFirstCompletionPending: Boolean = false,
    /** Hold the previous English candidate bar during an in-flight completion/correction lookup to prevent 1-frame un-scored flashes. */
    val englishCompletionUpdating: Boolean = false,
    /** Hold the previous candidate bar while English next-word suggestions are loading so the toolbar does not flash. */
    val englishNextWordsPending: Boolean = false,
    /** 刚由滑行整词上屏的词；光标仍紧跟它时，下一个点按字母先补空格。 */
    val glidedWord: String = "",
    val isShowingRecentClipboard: Boolean = false,
    /** 显示剪贴板时 [candidates] 开头有几项放在左胶囊（拆分模式为提取项数，连续双胶囊为 1），其余放右胶囊。 */
    val clipboardExtractedCount: Int = 0,
    /** 是否为 12 秒内连续复制的两条独立胶囊（左新右旧），区别于单条拆分胶囊。 */
    val clipboardDualItems: Boolean = false,
    /** 当前宿主是否支持英文候选的"回删替换"（终端等受限宿主为 false，不展示英文候选）。 */
    val englishReplaceSupported: Boolean = true,
    /** 英文直接输入打这个词时「智能联想」关着：不补词，原词也不单独放上候选栏，见 [showsTypedEnglishWord]。 */
    val englishCompletionOff: Boolean = false,
    /** 开启「英文空格自动纠正」且当前输入存在高把握纠错词时，首位展示该纠错词、次位展示原输入词（Gboard 风格）。 */
    val englishAutoCorrectionWord: String? = null,
    /** 当前英文直输候选中由拼写纠错产出的词集合，供候选栏红字标出被改动字母。 */
    val englishCorrectionWords: Set<String> = emptySet(),
    /** 当前英文直输前缀下用户手动固定的候选槽位（[com.kingzcheung.xime.settings.EnglishCandidatePins]）。 */
    val englishPins: List<com.kingzcheung.xime.settings.EnglishCandidatePins.PinEntry> = emptyList(),
    /** 候选词变换映射（插件 candidate_transform 能力）：与 [candidates] 平行；
     *  空列表 = 纯引擎语义（显示 index 即引擎 index）。见 CandidateAction。 */
    val candidateActions: List<CandidateAction> = emptyList(),
    /** 当前引擎候选中用户以前打过的词（按文字），候选右上角画学习标记。 */
    val learnedCandidates: Set<String> = emptySet(),
    /** 当前引擎候选中纠错来的词（按文字）→ 引擎给的完整逐音节纠正，供编码区与输入框原地标红及纠错候选旁提示共用。 */
    val correctedCandidates: Map<String, String> = emptyMap(),
    /** 纠错候选旁小字提示需精简为“仅改动音节”的候选文字集合（如停顿补算的 `cyime_omission`），不影响编码区完整对齐。 */
    val compactCorrectionCandidates: Set<String> = emptySet(),
    /** 跨页全量候选（仅候选展开态时由服务层填充，供本地分页与单字筛选）。
     *  空列表 = 未填充或引擎无候选。全局索引用于 selectCandidateByGlobalIndex。 */
    val expandedCandidates: List<RimeCandidate> = emptyList(),
    val expandedCandidateActions: List<CandidateAction> = emptyList(),
    val expandedCandidatesLoaded: Boolean = false,
    /** Identity of the native candidate list, independent of displayed preedit text. */
    val engineRevision: Long = 0L,
    val traceEventId: Int = 0,
    val smsVerificationCode: String? = null,
    val clipboardImage: com.kingzcheung.xime.clipboard.ClipboardImage? = null,
    val candidateFocus: CandidateFocus? = null,
    /** 「删字后给同音字」放上去的那一组（第一项是删掉的那一段）；联想位置换成别的词后自然不再算。见 DeletionRecovery。 */
    val deletionRecovery: List<String> = emptyList(),
    /** 「打数字出短语」放上去的那一组；[digitPhraseText] 是光标前那串数字（原样），选了就换掉它。见 DigitPhrases。 */
    val digitPhrases: List<String> = emptyList(),
    val digitPhraseText: String = "",
    /** 上屏文本精确命中常用语标题或触发编码时展示的轻量替换胶囊（点击前不做额外 IPC 校验）。 */
    val favoriteMatches: List<com.kingzcheung.xime.clipboard.FavoriteTriggerMatch> = emptyList(),
    /**
     * 数字键盘算式放上去的那一组（结果、算式 = 结果）；[candidates] 还是这一组时候选栏按计算器显示（能滑、没有展开键）。
     * 计算器引擎不是界面状态，界面按它判断会停在旧值：长算式被当成打字候选，展开页是空的（GitHub #289）。
     */
    val calculatorCandidates: List<String> = emptyList(),
) {
    /** 候选栏现在放的是不是计算器结果。 */
    val showsCalculator: Boolean get() = calculatorCandidates.isNotEmpty() && calculatorCandidates == candidates
}

/**
 * 英文直接输入时候选栏第一个放已打的原词，后面接补全。「智能联想」关着又没有别的词（「英文出短语」、邮箱后缀）时
 * 不放：关了联想，直接输入就什么候选都不给（用户 11-23）。英文单词方案、滑行不走这里，照常有候选。
 */
internal val CandidateState.showsTypedEnglishWord: Boolean
    get() = pendingEnglishText.isNotEmpty() && englishReplaceSupported &&
        !(englishCompletionOff && associationCandidates.isEmpty())

/**
 * 英文直接输入时候选栏的展示顺序：
 * - 开启空格自动纠正且存在高把握纠错词（[CandidateState.englishAutoCorrectionWord]）时：
 *   第 0 项为纠错首选，第 1 项为原输入词，其余候选排在后面（去重）；
 * - 否则：第 0 项为原输入词，后面接补全/纠错候选。
 */
internal fun CandidateState.englishDisplayAssociations(fallback: List<String> = associationCandidates): List<String> {
    if (!showsTypedEnglishWord) return fallback
    val autoWord = englishAutoCorrectionWord?.takeIf {
        it.isNotEmpty() && !it.equals(pendingEnglishText, ignoreCase = false)
    }
    val base = if (autoWord != null) {
        val rest = associationCandidates.filterNot { it == autoWord || it == pendingEnglishText }
        listOf(autoWord, pendingEnglishText) + rest
    } else {
        listOf(pendingEnglishText) + associationCandidates
    }
    return com.kingzcheung.xime.settings.EnglishCandidatePins.applyPins(base, englishPins)
}

/** 英文直接输入时候选栏中原输入词所在位置（未展示原词为 -1，自动随自动纠错或手动固定同步）。 */
internal val CandidateState.typedEnglishWordIndex: Int
    get() = if (!showsTypedEnglishWord) -1 else englishDisplayAssociations().indexOf(pendingEnglishText)

/** 英文直输第 0 位是否确实为即将随空格/标点自动替换的纠错词（保证视觉高亮与提交承诺完全一致）。 */
internal val CandidateState.hasActiveEnglishAutoCorrection: Boolean
    get() {
        val auto = englishAutoCorrectionWord?.takeIf {
            it.isNotEmpty() && !it.equals(pendingEnglishText, ignoreCase = false)
        } ?: return false
        return showsTypedEnglishWord && englishDisplayAssociations().firstOrNull() == auto
    }

/** 候选栏上现在是删字后放回的那一组：不挡退格、不被空格上屏、不进九键选词。 */
internal val CandidateState.isDeletionRecovery: Boolean
    get() = deletionRecovery.isNotEmpty() && associationCandidates == deletionRecovery

/** 候选栏上现在是打数字给的短语：不挡退格、不被空格上屏、不进九键选词，选了换掉光标前那串数字。 */
internal val CandidateState.isDigitPhraseList: Boolean
    get() = digitPhrases.isNotEmpty() && digitPhraseText.isNotEmpty() && associationCandidates == digitPhrases

/** Appending expanded pages or updating suggestions does not change existing candidate identities. */
internal fun CandidateState.hasSameSelectionSource(current: CandidateState): Boolean =
    engineRevision == current.engineRevision && inputText == current.inputText &&
        isShowingRecentClipboard == current.isShowingRecentClipboard &&
        candidates == current.candidates && candidateComments == current.candidateComments &&
        candidateActions == current.candidateActions &&
        expandedCandidates.size <= current.expandedCandidates.size &&
        expandedCandidates.indices.all { expandedCandidates[it] == current.expandedCandidates[it] }

/** The expanded strip and grid use global indices, even for items within the first page. */
internal fun CandidateState.englishForHeldSelection(index: Int, global: Boolean): String? {
    val text = if (global) expandedCandidates.getOrNull(index)?.text else candidates.getOrNull(index)
    return text?.let(com.kingzcheung.xime.gloss.CandidateGlossary::englishFor)
}

/** A refreshed row elsewhere in the bar does not invalidate the actual item under the finger. */
internal fun CandidateState.stillOffers(current: CandidateState, index: Int, expanded: RimeCandidate?): Boolean {
    if (engineRevision != current.engineRevision || inputText != current.inputText ||
        isShowingRecentClipboard != current.isShowingRecentClipboard) return false
    if (expanded != null) return expandedCandidates.getOrNull(index) == expanded && current.expandedCandidates.getOrNull(index) == expanded
    return index in candidates.indices && candidates[index] == current.candidates.getOrNull(index) &&
        candidateComments.getOrNull(index) == current.candidateComments.getOrNull(index) &&
        candidateActions.getOrNull(index) == current.candidateActions.getOrNull(index)
}
