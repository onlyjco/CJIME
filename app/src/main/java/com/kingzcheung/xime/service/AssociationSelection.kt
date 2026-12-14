package com.kingzcheung.xime.service

import android.os.Build
import android.text.Spanned
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection

/**
 * Typed letters are already in the editor:
 * - Pure suffix append (`he` -> `hello`) only commits the new tail (`llo`).
 * - Replacements (`helo` -> `hello `, `dont` -> `don't`) prefer Android 14+ atomic `replaceText`,
 *   then verified `deleteSurroundingText` + `commitText` on the differing tail (zero `setSelection`
 *   highlight flash), and only fall back to `commitVerifiedCandidate` (`setSelection`) if a buggy
 *   editor reports deletion success without actually removing characters.
 */
internal fun InputConnection.commitEnglishCompletion(prefix: String, completion: String): Boolean {
    if (prefix.isEmpty() || completion.isEmpty()) return false
    val host = (this as? TrackedInputConnection)?.base ?: this
    if (completion.startsWith(prefix)) {
        return try {
            val window = host.readSurroundingWindow(prefix.length, 0, 0)
            val before = if (window != null) {
                val end = window.selectionEnd
                if (window.selectionStart != end || end !in prefix.length..window.text.length) return false
                window.text.subSequence(end - prefix.length, end)
            } else {
                if (!host.getSelectedText(0).isNullOrEmpty()) return false
                host.getTextBeforeCursor(prefix.length, 0)
            }
            if (before?.toString() != prefix) return false
            val rest = completion.substring(prefix.length)
            rest.isEmpty() || commitText(rest, 1)
        } catch (_: RuntimeException) {
            false // The host may close the connection when its comment editor loses focus.
        }
    }

    val commonLen = prefix.commonPrefixWith(completion).length
    val deleteLen = prefix.length - commonLen
    val insertText = completion.substring(commonLen)
    val replacedWithoutSelection = runCatching {
        val flags = InputConnection.GET_TEXT_WITH_STYLES
        beginBatchEdit()
        try {
            val window = host.readSurroundingWindow(prefix.length, 0, flags)?.takeIf { it.startOffset >= 0 }
                ?: host.getExtractedText(ExtractedTextRequest().apply { this.flags = flags }, 0)
                ?: return@runCatching false
            val text = window.text ?: return@runCatching false
            val end = window.selectionEnd
            val start = end - prefix.length
            if (window.startOffset < 0 || window.selectionStart != end || end !in prefix.length..text.length ||
                text.subSequence(start, end).toString() != prefix) return@runCatching false
            if (text is Spanned && text.getSpans(0, text.length, Any::class.java)
                    .any { text.getSpanFlags(it) and Spanned.SPAN_COMPOSING != 0 }) return@runCatching false

            val caret = window.startOffset + end
            val replaceStart = caret - deleteLen
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                if (replaceText(replaceStart, caret, insertText, 1, null)) {
                    val after = host.readSurroundingWindow(insertText.length, 0, 0)?.takeIf { it.startOffset >= 0 }
                        ?: host.getExtractedText(ExtractedTextRequest(), 0)
                    val afterCaret = after?.let { it.startOffset + it.selectionEnd }
                    if (afterCaret == replaceStart + insertText.length &&
                        after.text != null &&
                        after.selectionEnd in insertText.length..after.text.length &&
                        after.text.subSequence(after.selectionEnd - insertText.length, after.selectionEnd).toString() == insertText) {
                        return@runCatching true
                    }
                    // If replaceText claimed success without mutating text, continue to verified delete/fallback.
                    if (afterCaret != caret) return@runCatching true
                }
            }

            if (deleteSurroundingText(deleteLen, 0)) {
                val afterDel = host.readSurroundingWindow(commonLen, 0, 0)?.takeIf { it.startOffset >= 0 }
                    ?: host.getExtractedText(ExtractedTextRequest(), 0)
                val delCaret = afterDel?.let { it.startOffset + it.selectionEnd }
                val expectedPrefix = prefix.substring(0, commonLen)
                val deleted = afterDel != null &&
                    afterDel.selectionStart == afterDel.selectionEnd &&
                    delCaret == replaceStart &&
                    (expectedPrefix.isEmpty() || (
                        afterDel.text != null &&
                            afterDel.selectionEnd in expectedPrefix.length..afterDel.text.length &&
                            afterDel.text.subSequence(afterDel.selectionEnd - expectedPrefix.length, afterDel.selectionEnd).toString() == expectedPrefix
                        ))
                if (deleted) {
                    return@runCatching insertText.isEmpty() || commitText(insertText, 1)
                }
            }
            false
        } finally {
            endBatchEdit()
        }
    }.getOrDefault(false)

    if (replacedWithoutSelection) return true
    return commitVerifiedCandidate(prefix, completion)
}

/**
 * No candidate state is changed until the editor accepts the selected text.
 * [suffix] follows an English completion (the auto space); it is never added to Chinese associations.
 */
internal fun commitAssociationSelection(
    state: CandidateState,
    index: Int,
    commit: (String) -> Boolean,
    replace: (String, String) -> Boolean,
    suffix: String = "",
): Boolean {
    val pending = state.pendingEnglishText
    val originalIndex = state.typedEnglishWordIndex
    val word = associationWordAt(state, index) ?: return false
    return when {
        pending.isEmpty() -> commit(word)
        // The original word is already in the editor; only the suffix is new.
        originalIndex >= 0 && index == originalIndex -> suffix.isEmpty() || replace(pending, pending + suffix)
        !state.englishReplaceSupported -> false
        else -> replace(pending, word + suffix) // Stale cursor context must never append the whole word.
    }
}
