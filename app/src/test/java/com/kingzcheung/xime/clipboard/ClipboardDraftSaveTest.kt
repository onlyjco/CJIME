package com.kingzcheung.xime.clipboard

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ClipboardDraftSaveTest {
    @Test fun emptyDraftIsRejectedWhileNewlineAndWhitespaceAreAccepted() = runBlocking {
        for (id in listOf(null, 7L)) {
            val result = submitClipboardDraft("", "code", id,
                add = { _, _ -> error("Must not add an empty draft") },
                update = { _, _, _ -> error("Must not update an empty draft") },
            )
            assertEquals(ClipboardDraftSaveResult.EMPTY_TEXT, result)
            assertNotNull(result.errorMessage)
        }
        var addedNewline: String? = null
        val newlineResult = submitClipboardDraft("\n", "", null,
            add = { text, _ ->
                addedNewline = text
                ClipboardDraftSaveResult.SAVED
            },
            update = { _, _, _ -> error("New draft should call add") },
        )
        assertEquals(ClipboardDraftSaveResult.SAVED, newlineResult)
        assertEquals("\n", addedNewline)
    }

    @Test fun rejectedUpdateIsReportedWithoutCreatingAReplacementRecord() = runBlocking {
        var updateRequest: Triple<Long, String, String>? = null
        val result = submitClipboardDraft("用户修改的草稿", " code ", 7L,
            add = { _, _ -> error("Missing records must not silently create a new item") },
            update = { id, text, code ->
                updateRequest = Triple(id, text, code)
                ClipboardDraftSaveResult.MISSING_ITEM
            },
        )
        assertEquals(Triple(7L, "用户修改的草稿", "code"), updateRequest)
        assertEquals(ClipboardDraftSaveResult.MISSING_ITEM, result)
        assertNotNull(result.errorMessage)
    }

    @Test fun storageFullAndTooLargeKeepDraftAndReportError() = runBlocking {
        val full = submitClipboardDraft("超长内容", "", null,
            add = { _, _ -> ClipboardDraftSaveResult.STORAGE_FULL },
            update = { _, _, _ -> error("New draft should call add") },
        )
        assertEquals(ClipboardDraftSaveResult.STORAGE_FULL, full)
        assertNotNull(full.errorMessage)

        val tooLarge = submitClipboardDraft("超大单条", "", 9L,
            add = { _, _ -> error("Edit draft should call update") },
            update = { _, _, _ -> ClipboardDraftSaveResult.TOO_LARGE },
        )
        assertEquals(ClipboardDraftSaveResult.TOO_LARGE, tooLarge)
        assertNotNull(tooLarge.errorMessage)
    }

    @Test fun acceptedNewAndEditedDraftsPreserveTextAndNormalizeOnlyCode() = runBlocking {
        var added: Pair<String, String>? = null
        val addedResult = submitClipboardDraft("  正文\n", " code ", null,
            add = { text, code ->
                added = text to code
                ClipboardDraftSaveResult.SAVED
            },
            update = { _, _, _ -> error("A new draft has no existing record") },
        )
        assertEquals("  正文\n" to "code", added)
        assertEquals(ClipboardDraftSaveResult.SAVED, addedResult)
        val editedResult = submitClipboardDraft("修改内容", "", 7L,
            add = { _, _ -> error("An edited draft is not a new record") },
            update = { id, text, code ->
                if (id == 7L && text == "修改内容" && code.isEmpty()) ClipboardDraftSaveResult.SAVED
                else ClipboardDraftSaveResult.FAILED
            },
        )
        assertEquals(ClipboardDraftSaveResult.SAVED, editedResult)
    }
}
