package com.kingzcheung.xime.clipboard

internal enum class ClipboardDraftSaveResult(val errorMessage: String?) {
    SAVED(null),
    EMPTY_TEXT("内容不能为空"),
    TOO_LARGE("内容过长，超出单条剪贴板容量上限"),
    STORAGE_FULL("剪贴板空间已满，请先清理部分固定项后再保存"),
    MISSING_ITEM("这条记录已不存在，修改内容仍保留在表单中"),
    FAILED("保存失败，修改内容仍保留在表单中"),
}

/** Validate and await real persistence before dismissing the editor. */
internal suspend fun submitClipboardDraft(
    text: String,
    code: String,
    editingItemId: Long?,
    add: suspend (String, String) -> ClipboardDraftSaveResult,
    update: suspend (Long, String, String) -> ClipboardDraftSaveResult,
): ClipboardDraftSaveResult {
    if (text.isEmpty()) return ClipboardDraftSaveResult.EMPTY_TEXT
    val normalizedCode = code.trim()
    return if (editingItemId == null) {
        add(text, normalizedCode)
    } else {
        update(editingItemId, text, normalizedCode)
    }
}
