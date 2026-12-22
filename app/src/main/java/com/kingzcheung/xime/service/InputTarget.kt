package com.kingzcheung.xime.service

import android.widget.EditText

/**
 * Where typed and committed text goes: the host editor or one of the keyboard's own editors.
 * Clipboard search types through the tool-panel editor. When both internal flags are set, quick
 * send wins, as the commit and cursor paths always did.
 */
internal sealed interface InputTarget {
    object Host : InputTarget
    data class QuickSend(val code: Boolean, val englishMemory: Boolean = false, val title: Boolean = false) : InputTarget
    object ToolPanel : InputTarget
    object ClipboardSearch : InputTarget

    val isInternal: Boolean get() = this !== Host
    val usesToolPanelField: Boolean get() = this === ToolPanel || this === ClipboardSearch

    /** The keyboard's own editor for this target; null for the host or a panel not composed yet. */
    fun editText(): EditText? = when (this) {
        Host -> null
        is QuickSend -> when {
            title -> QuickSendFormTitleEditTextHolder.editText
            code -> QuickSendFormCodeEditTextHolder.editText
            else -> QuickSendFormEditTextHolder.editText
        }
        ToolPanel, ClipboardSearch -> ToolPanelEditTextHolder.editText
    }
}

/**
 * Snapshot of the active editor target captured at enqueue time (Main thread).
 * Switching between internal editors within the same host session bumps [targetGeneration],
 * ensuring stale queued actions from a previous internal editor never leak into the new one.
 */
internal data class EditorTargetSnapshot(
    val sessionId: Long,
    val target: InputTarget,
    val targetGeneration: Long,
    val editText: EditText? = null,
    val toolPanelEpoch: Long = 0L,
) {
    fun matches(state: InputUIState, currentGeneration: Long): Boolean {
        if (state.inputSessionId != sessionId || state.inputTarget != target || currentGeneration != targetGeneration) {
            return false
        }
        if (target === InputTarget.ToolPanel && state.toolPanelRequestEpoch != toolPanelEpoch) {
            return false
        }
        if (target.isInternal && editText != null && target.editText() !== editText) {
            return false
        }
        return true
    }
}

/**
 * Replaces the active selection (normal or reversed) in this internal editor on the Main thread.
 * Returns false if this target is not internal or its editor is not mounted (never falls back to host).
 */
internal fun InputTarget.replaceSelectionInEditor(
    text: CharSequence,
    clearToolComposing: Boolean = usesToolPanelField,
    editorOverride: EditText? = null,
): Boolean {
    if (!isInternal) return false
    val editor = editorOverride ?: editText() ?: return false
    if (clearToolComposing && editor === ToolPanelEditTextHolder.editText) {
        ToolPanelEditTextHolder.clearInlineComposing(editor)
    }
    val editable = editor.text ?: return false
    val rawStart = editor.selectionStart.coerceIn(0, editable.length)
    val rawEnd = editor.selectionEnd.coerceIn(0, editable.length)
    val from = minOf(rawStart, rawEnd)
    val to = maxOf(rawStart, rawEnd)
    editable.replace(from, to, text)
    try {
        editor.setSelection((from + text.length).coerceIn(0, editable.length))
    } catch (_: Exception) {}
    return true
}

/**
 * Deletes the active selection or one complete grapheme cluster before the caret in this internal editor.
 * Returns false if this target is not internal or its editor is not mounted.
 */
internal fun InputTarget.deleteSelectionOrCharInEditor(editorOverride: EditText? = null): Boolean {
    if (!isInternal) return false
    val editor = editorOverride ?: editText() ?: return false
    if (usesToolPanelField && editor === ToolPanelEditTextHolder.editText) {
        ToolPanelEditTextHolder.clearInlineComposing(editor)
    }
    val editable = editor.text ?: return false
    val range = internalBackspaceRange(editable, editor.selectionStart, editor.selectionEnd) ?: return true
    editable.delete(range.first, range.last + 1)
    try {
        editor.setSelection(range.first.coerceIn(0, editable.length))
    } catch (_: Exception) {}
    return true
}

/**
 * The tool-panel focus flag after its field gains or loses view focus. While clipboard search is
 * open its field is the only place keys go, so a lost view focus (switching layout from the
 * toolbar, 10-30) must not send typing to the app behind it; only closing search ends it.
 */
internal fun InputUIState.toolPanelFocusAfter(viewFocused: Boolean): Boolean = viewFocused || clipboardSearchVisible

internal val InputUIState.inputTarget: InputTarget get() = when {
    quickSendFormFocused -> InputTarget.QuickSend(
        code = quickSendCodeFocused && !quickSendTitleFocused && quickSendEditingEnglishWord == null,
        englishMemory = quickSendEditingEnglishWord != null,
        title = quickSendTitleFocused && quickSendEditingEnglishWord == null,
    )
    toolPanelInputFocused -> if (clipboardSearchVisible) InputTarget.ClipboardSearch else InputTarget.ToolPanel
    else -> InputTarget.Host
}

/**
 * 键盘自己的输入框（新增固定、剪贴板搜索、工具面板）里点一下删除删哪一段，和应用里的退格一样：
 * 有选区删选区，否则删光标前一个完整的字（表情、国旗、带变体的字不拆成半个）。没东西可删时为 null。
 */
internal fun internalBackspaceRange(text: CharSequence, selectionStart: Int, selectionEnd: Int): IntRange? {
    // 往回拖出的选区起点在终点后面；没有光标时是 -1。
    val start = minOf(selectionStart, selectionEnd).coerceIn(0, text.length)
    val end = maxOf(selectionStart, selectionEnd).coerceIn(start, text.length)
    if (end > start) return start until end
    if (start == 0) return null
    // 只看光标前一小段：长草稿每删一下不整段拷贝；最长的组合表情也远短于这个窗口。
    val windowStart = (start - 64).coerceAtLeast(0)
    val window = text.subSequence(windowStart, start).toString()
    val breaks = java.text.BreakIterator.getCharacterInstance()
    breaks.setText(window)
    val previous = breaks.preceding(window.length).takeIf { it != java.text.BreakIterator.DONE } ?: (window.length - 1)
    return (windowStart + previous) until start
}
