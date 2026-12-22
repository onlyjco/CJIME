package com.kingzcheung.xime.service

/** 剪贴板/常用语/OCR/英文记忆草稿的唯一目标类型，彻底消除单例暂存目标与 UI 状态分置导致的串写风险。 */
enum class QuickSendDraftKind {
    CLIPBOARD_ADD,
    CLIPBOARD_EDIT,
    FAVORITE_ADD,
    FAVORITE_EDIT,
    OCR,
    ENGLISH_WORD,
}

/**
 * Quick-send form transitions. The form's fields in [InputUIState] change only here, so every way
 * of opening it (new, edit, favorite, OCR review) and every way of closing it (its button, the tool panel,
 * the window hiding, the compact toolbar) leaves the same state behind.
 */
internal object QuickSendTransitions {
    fun open(
        state: InputUIState,
        itemId: Long? = null,
        text: String = "",
        code: String = "",
        title: String = "",
        ocr: Boolean = false,
        englishWord: String? = null,
        kind: QuickSendDraftKind = when {
            englishWord != null -> QuickSendDraftKind.ENGLISH_WORD
            ocr -> QuickSendDraftKind.OCR
            itemId != null -> QuickSendDraftKind.CLIPBOARD_EDIT
            else -> QuickSendDraftKind.CLIPBOARD_ADD
        },
        returnToFavorites: Boolean = false,
    ) =
        state.copy(
            showQuickSendForm = true,
            ocrDraft = ocr || kind == QuickSendDraftKind.OCR,
            quickSendFormFocused = true,
            quickSendCodeFocused = false,
            quickSendTitleFocused = false,
            quickSendEditingItemId = itemId,
            quickSendEditingItemText = englishWord ?: text,
            quickSendEditingItemCode = code,
            quickSendEditingItemTitle = title,
            quickSendEditingEnglishWord = englishWord,
            quickSendDraftKind = kind,
            quickSendReturnToFavorites = returnToFavorites,
            quickSendDraftGeneration = state.quickSendDraftGeneration + 1L,
            enterKeyText = if (englishWord != null) "完成" else "换行",
        )

    fun close(state: InputUIState, enterKeyText: String) = state.copy(
        showQuickSendForm = false,
        ocrDraft = false,
        quickSendFormFocused = false,
        quickSendCodeFocused = false,
        quickSendTitleFocused = false,
        quickSendEditingItemId = null,
        quickSendEditingItemText = "",
        quickSendEditingItemCode = "",
        quickSendEditingItemTitle = "",
        quickSendEditingEnglishWord = null,
        quickSendDraftKind = QuickSendDraftKind.CLIPBOARD_ADD,
        quickSendReturnToFavorites = false,
        enterKeyText = enterKeyText,
    )

    /** Draft text always uses a newline key; focus changes never submit the form. */
    fun textFocus(state: InputUIState, focused: Boolean) =
        if (focused) state.copy(
            quickSendFormFocused = true,
            quickSendCodeFocused = false,
            quickSendTitleFocused = false,
            enterKeyText = if (state.quickSendEditingEnglishWord != null) "完成" else "换行",
        )
        else state.copy(quickSendFormFocused = false, quickSendCodeFocused = false, quickSendTitleFocused = false)

    /** Enter in the one-line code field only returns to the text, never saves. */
    fun codeFocus(state: InputUIState, focused: Boolean) =
        if (focused) state.copy(quickSendFormFocused = true, quickSendCodeFocused = true, quickSendTitleFocused = false, enterKeyText = "下一步")
        else state.copy(quickSendCodeFocused = false)

    /** Enter in the one-line title field moves focus to the body text, never saves. */
    fun titleFocus(state: InputUIState, focused: Boolean) =
        if (focused) state.copy(quickSendFormFocused = true, quickSendTitleFocused = true, quickSendCodeFocused = false, enterKeyText = "下一步")
        else state.copy(quickSendTitleFocused = false)
}

/**
 * Opens the quick-send form. Only one keyboard editor takes typed text at a time: clipboard search
 * and the tool panel close, and an overlay (the clipboard board) is left, since its full-screen
 * layer would swallow the form's touches.
 */
internal fun XimeInputMethodService.openQuickSend(
    itemId: Long? = null,
    text: String = "",
    code: String = "",
    title: String = "",
    ocr: Boolean = false,
    kind: QuickSendDraftKind = when {
        ocr -> QuickSendDraftKind.OCR
        itemId != null -> QuickSendDraftKind.CLIPBOARD_EDIT
        else -> QuickSendDraftKind.CLIPBOARD_ADD
    },
    returnToFavorites: Boolean = false,
) {
    closeClipboardSearch(openBoard = false)
    closeToolPanel()
    clearCompositionForPanelSwitch()
    keyboardViewModel.closeOverlay()
    uiState.value = QuickSendTransitions.open(
        state = uiState.value,
        itemId = itemId,
        text = text,
        code = code,
        title = title,
        ocr = ocr,
        kind = kind,
        returnToFavorites = returnToFavorites,
    )
    syncInputTargetGeneration()
}

/** 打开个人记忆英文词的单行悬浮编辑框；先清理当前未上屏组合，避免编辑时串扰宿主输入框。 */
internal fun XimeInputMethodService.openEnglishMemoryEdit(word: String) {
    closeClipboardSearch(openBoard = false)
    closeToolPanel()
    clearCompositionForPanelSwitch()
    keyboardViewModel.closeOverlay()
    keyboardViewModel.setCandidatePageExpanded(false)
    uiState.value = QuickSendTransitions.open(
        state = uiState.value,
        englishWord = word,
        kind = QuickSendDraftKind.ENGLISH_WORD,
    )
    syncInputTargetGeneration()
}

/** Closes the quick-send form if it is open; its editors no longer take input. */
internal fun XimeInputMethodService.closeQuickSend() {
    val state = uiState.value
    if (!state.showQuickSendForm && !state.quickSendFormFocused) return
    stopVoiceForClosedEditor(QuickSendFormEditTextHolder.editText)
    stopVoiceForClosedEditor(QuickSendFormCodeEditTextHolder.editText)
    stopVoiceForClosedEditor(QuickSendFormTitleEditTextHolder.editText)
    clearCompositionForPanelSwitch()
    uiState.value = QuickSendTransitions.close(state, editorEnterKeyText())
    QuickSendFormEditTextHolder.editText = null
    QuickSendFormEditTextHolder.onSubmit = null
    QuickSendFormCodeEditTextHolder.editText = null
    QuickSendFormTitleEditTextHolder.editText = null
    syncInputTargetGeneration()
}
