package com.kingzcheung.xime.ocr

import android.content.Context
import com.kingzcheung.xime.clipboard.ClipboardDraftSaveResult
import com.kingzcheung.xime.clipboard.ClipboardManager

internal fun saveOcrDraft(context: Context, text: String): ClipboardDraftSaveResult {
    if (text.isBlank()) return ClipboardDraftSaveResult.EMPTY_TEXT
    val manager = ClipboardManager.getInstance(context)
    manager.copyToSystemClipboard(text)
    manager.addItem(text)
    return ClipboardDraftSaveResult.SAVED
}
