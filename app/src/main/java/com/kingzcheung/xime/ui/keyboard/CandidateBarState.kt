package com.kingzcheung.xime.ui.keyboard

sealed interface CandidateBarState {

    data object Idle : CandidateBarState

    data class ChineseCandidates(
        val candidates: List<String> = emptyList(),
        val comments: List<String> = emptyList(),
        val inputText: String = "",
        val preeditText: String = "",
        val hasMore: Boolean = false,
        val associationCandidates: List<String> = emptyList(),
        val highlightIndex: Int = 0,
    ) : CandidateBarState

    data class AssociationOnly(
        val candidates: List<String> = emptyList(),
        val comments: List<String> = emptyList(),
        val hasMore: Boolean = false,
        val highlightIndex: Int = -1,
        val autoCorrectHighlightWord: String? = null,
        val favoriteMatches: List<com.kingzcheung.xime.clipboard.FavoriteTriggerMatch> = emptyList(),
    ) : CandidateBarState

    data class EnglishCandidates(
        val candidates: List<String> = emptyList(),
        val comments: List<String> = emptyList(),
        val pendingText: String = "",
    ) : CandidateBarState

    data class ClipboardDisplay(
        val candidates: List<String> = emptyList(),
        val smsVerificationCode: String? = null,
        val image: com.kingzcheung.xime.clipboard.ClipboardImage? = null,
        /** [candidates] 开头这几项放在左侧胶囊（链接拆分为提取项数，12 秒连续双胶囊为 1）；0 时只有单个胶囊。 */
        val extractedCount: Int = 0,
        /** 是否为 12 秒内连续两条独立复制（左新右旧）。 */
        val dualItems: Boolean = false,
    ) : CandidateBarState

    data class Calculator(
        val candidates: List<String> = emptyList(),
        val comments: List<String> = emptyList(),
        val expression: String = "",
        val result: String = "",
    ) : CandidateBarState

    companion object {
        /** 只留刚到的短信验证码，别的复制内容都不出；没有验证码就是空栏。 */
        fun smsCodeOnly(display: ClipboardDisplay): CandidateBarState =
            display.smsVerificationCode?.let { ClipboardDisplay(candidates = listOf(it), smsVerificationCode = it) } ?: Idle

        fun from(
            candidates: List<String>,
            candidateComments: List<String>,
            inputText: String,
            preeditText: String = "",
            isComposing: Boolean,
            associationCandidates: List<String>,
            isShowingRecentClipboard: Boolean,
            hasNextPage: Boolean,
            isCalculatorActive: Boolean = false,
            smsVerificationCode: String? = null,
            clipboardImage: com.kingzcheung.xime.clipboard.ClipboardImage? = null,
            clipboardExtractedCount: Int = 0,
            clipboardDualItems: Boolean = false,
            highlightIndex: Int = 0,
            hardwareHighlightIndex: Int? = null,
            associationHighlightIndex: Int? = null,
            autoCorrectHighlightWord: String? = null,
            expandAssociations: Boolean = true,
            favoriteMatches: List<com.kingzcheung.xime.clipboard.FavoriteTriggerMatch> = emptyList(),
        ): CandidateBarState {
            val hasCandidates = candidates.isNotEmpty()
            val hasAssociations = associationCandidates.isNotEmpty()
            val hasInput = inputText.isNotEmpty()
            return when {
                isShowingRecentClipboard && (hasCandidates || clipboardImage != null) ->
                    ClipboardDisplay(candidates = candidates, smsVerificationCode = smsVerificationCode, image = clipboardImage,
                        extractedCount = clipboardExtractedCount.coerceIn(0, candidates.size),
                        dualItems = clipboardDualItems && clipboardImage == null && clipboardExtractedCount > 0)
                isCalculatorActive && hasCandidates ->
                    Calculator(candidates = candidates, comments = candidateComments)
                isComposing && (hasCandidates || hasInput) ->
                    ChineseCandidates(
                        candidates = candidates,
                        comments = candidateComments,
                        inputText = inputText,
                        preeditText = preeditText,
                        hasMore = hasCandidates && hasNextPage,
                        associationCandidates = associationCandidates,
                        highlightIndex = hardwareHighlightIndex ?: highlightIndex,
                    )
                !isComposing && !hasInput && (hasAssociations || favoriteMatches.isNotEmpty()) && !hasCandidates ->
                    AssociationOnly(
                        candidates = associationCandidates,
                        hasMore = expandAssociations && associationCandidates.size > 1,
                        highlightIndex = hardwareHighlightIndex ?: associationHighlightIndex ?: -1,
                        autoCorrectHighlightWord = autoCorrectHighlightWord,
                        favoriteMatches = favoriteMatches,
                    )
                hasCandidates || hasInput ->
                    ChineseCandidates(
                        candidates = candidates,
                        comments = candidateComments,
                        inputText = inputText,
                        preeditText = preeditText,
                        hasMore = hasCandidates && hasNextPage,
                        highlightIndex = hardwareHighlightIndex ?: highlightIndex,
                    )
                else -> Idle
            }
        }
    }
}
