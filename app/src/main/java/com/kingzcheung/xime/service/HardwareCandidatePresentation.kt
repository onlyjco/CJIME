package com.kingzcheung.xime.service

/** Hardware and screen keyboards share candidate data and selection semantics. */
internal data class HardwareCandidatePresentation(
    val words: List<String>,
    val comments: List<String> = emptyList(),
    val association: Boolean = false,
    val hasPreviousPage: Boolean = false,
    val hasNextPage: Boolean = false,
    /** 正在输入英文单词（pendingEnglishText 非空）：和中文组词一样走独立光标跟随浮窗，不拉长悬浮工具栏合体。 */
    val activeEnglish: Boolean = false,
) {
    // 分离悬浮形态下，组词、英文补全和上屏后中文联想统一走跟随光标的候选浮窗，不再拉长小工具条合体。
    val standaloneWords: List<String> get() = words

    /** 独立候选浮窗展示的候选列表（跟随当前形态，不再单独把联想拆回工具条）。 */
    fun windowWords(): List<String> = words

    /**
     * The physical-keyboard toolbar numbers at most [HARDWARE_PAGE_SIZE] candidates. A longer engine
     * page is shown as consecutive windows; paging moves through them before turning the engine page.
     * [step] is how many of them the row actually shows in full: the rest of the page still lies ahead.
     */
    fun window(start: Int, step: Int = HARDWARE_PAGE_SIZE): HardwareCandidatePresentation {
        val stride = step.coerceIn(1, HARDWARE_PAGE_SIZE)
        if (association || (start == 0 && words.size <= stride)) return this
        val size = hardwareWindowSize(words.size - start, stride)
        return copy(words = words.drop(start).take(size),
            comments = comments.drop(start).take(size),
            hasPreviousPage = start > 0 || hasPreviousPage,
            hasNextPage = start + size < words.size || hasNextPage)
    }
}

/**
 * 一页引擎候选（默认 20 个）按行内实际能完整放下的个数 [fit] 依次切窗（[minOf(remaining, fit)]）。
 * 不再对末尾两窗做「(remaining+1)/2」折半重切：首帧已按 [fit] 紧包画好后，第二帧若把 7 个折半砍成 5 个，
 * 会在打字和翻页时造成明显的宽度与词数回跳闪烁。
 */
internal fun hardwareWindowSize(remaining: Int, fit: Int): Int {
    if (remaining <= 0) return 0
    return minOf(remaining, fit.coerceIn(1, HARDWARE_PAGE_SIZE))
}

internal const val HARDWARE_PAGE_SIZE = 10

internal fun hardwareCandidatePresentation(
    state: CandidateState,
    english: Boolean,
    predictionPending: Boolean = false,
    associationLimit: Int = 10,
): HardwareCandidatePresentation {
    if (!english && (state.isComposing || state.inputText.isNotEmpty())) {
        return HardwareCandidatePresentation(state.candidates, state.candidateComments,
            hasPreviousPage = state.candidates.isNotEmpty() && state.hasPrevPage,
            hasNextPage = state.candidates.isNotEmpty() && state.hasNextPage)
    }
    // The shared state may still contain the previous association while the next
    // request runs. Hide its text and click targets only in the physical toolbar.
    if (!english && predictionPending) return HardwareCandidatePresentation(emptyList(), association = true)
    // 与屏幕候选栏一致：英文首字母异步补全尚未返回时，不先闪出一帧仅含单字母的残缺候选条。
    val isActiveEnglish = english && state.pendingEnglishText.isNotEmpty()
    if (english && state.englishFirstCompletionPending && state.associationCandidates.isEmpty()) {
        return HardwareCandidatePresentation(emptyList(), association = true, activeEnglish = isActiveEnglish)
    }
    val words = state.englishDisplayAssociations()
    return HardwareCandidatePresentation(
        words.take(associationLimit.coerceAtLeast(0)),
        association = true,
        activeEnglish = isActiveEnglish,
    )
}

/**
 * 物理键盘英文直输期间的跨帧防闪稳定器：
 * 正在异步更新补全/纠错列表（[CandidateState.englishCompletionUpdating]）或首字母过渡态时，
 * 若上一帧已经展示着有效英文候选，继续沿用上一帧直至新结果原子到位，避免「w -> wo -> woo」逐键空闪或错位旧列表闪动。
 */
internal fun stabilizeHardwareEnglishPresentation(
    current: HardwareCandidatePresentation,
    previous: HardwareCandidatePresentation?,
    state: CandidateState,
    english: Boolean,
): HardwareCandidatePresentation {
    if (!english || previous == null || !previous.association || previous.words.isEmpty()) return current
    val pending = state.englishCompletionUpdating ||
        (state.englishFirstCompletionPending && state.associationCandidates.isEmpty()) ||
        (state.englishNextWordsPending && current.words.isEmpty())
    return if (pending) previous else current
}

/**
 * 判断一次 [android.inputmethodservice.InputMethodService.onUpdateSelection] 是否是物理键盘连打英文词时
 * 宿主发出的「落后 1~4 个字母的延迟回执」（例如刚连敲 w -> o -> o，宿主先报回 w 时的选区）：
 * 此时光标仍在向前推进且光标前文字恰好以当前 [pendingEnglishText] 的非空真前缀结尾，
 * 不应视为用户移走光标，以免中途清空 [pendingEnglishText] 导致候选栏反复闪烁。
 */
internal fun isStaleEnglishSelectionEcho(
    beforeCursor: String,
    pendingEnglishText: String,
    oldSelStart: Int,
    newSelStart: Int,
    newSelEnd: Int,
): Boolean {
    if (pendingEnglishText.length < 2 || beforeCursor.isEmpty()) return false
    if (newSelStart != newSelEnd || newSelStart < oldSelStart) return false
    val minPrefixLen = (pendingEnglishText.length - 4).coerceAtLeast(1)
    for (len in pendingEnglishText.length - 1 downTo minPrefixLen) {
        if (beforeCursor.endsWith(pendingEnglishText.substring(0, len))) return true
    }
    return false
}
