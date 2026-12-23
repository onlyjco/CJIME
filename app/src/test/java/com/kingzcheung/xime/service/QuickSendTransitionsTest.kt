package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doCallRealMethod
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.annotation.Config
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class)
class QuickSendTransitionsTest {
    @Test fun everyOpeningTypesIntoTheFormText() {
        for (state in listOf(
            QuickSendTransitions.open(InputUIState()),
            QuickSendTransitions.open(InputUIState(), itemId = 7, text = "地址", code = "dz"),
            QuickSendTransitions.open(InputUIState(), text = "常用语", kind = QuickSendDraftKind.FAVORITE_ADD),
        )) {
            assertTrue(state.showQuickSendForm)
            assertEquals(InputTarget.QuickSend(code = false), state.inputTarget)
            assertEquals("换行", state.enterKeyText)
        }
        val edit = QuickSendTransitions.open(InputUIState(), itemId = 7, text = "地址", code = "dz")
        assertEquals(7L, edit.quickSendEditingItemId)
        assertEquals("dz", edit.quickSendEditingItemCode)
    }

    /** Closing a favorite draft or an edit leaves nothing of it for the next opening. */
    @Test fun closingLeavesTheSameStateWhateverWasOpen() {
        val fromFavorite = QuickSendTransitions.close(
            QuickSendTransitions.codeFocus(
                QuickSendTransitions.open(InputUIState(), text = "x", kind = QuickSendDraftKind.FAVORITE_ADD),
                true,
            ),
            "搜索",
        )
        val fromEdit = QuickSendTransitions.close(QuickSendTransitions.open(InputUIState(), 3, "a", "b"), "搜索")
        assertEquals(fromFavorite, fromEdit)
        assertEquals(InputTarget.Host, fromFavorite.inputTarget)
        assertFalse(fromFavorite.showQuickSendForm)
        assertNull(fromFavorite.quickSendEditingItemId)
        assertEquals(QuickSendDraftKind.CLIPBOARD_ADD, fromFavorite.quickSendDraftKind)
        assertFalse(fromFavorite.quickSendReturnToFavorites)
        assertEquals("搜索", fromFavorite.enterKeyText)
    }

    @Test fun hidingWindowAfterFavoriteDraftNeverCrossWritesSubsequentClipboardEdit() {
        val favDraft = QuickSendTransitions.open(
            InputUIState(),
            itemId = -12L,
            text = "常用语 A",
            kind = QuickSendDraftKind.FAVORITE_EDIT,
            returnToFavorites = true,
        )
        assertEquals(QuickSendDraftKind.FAVORITE_EDIT, favDraft.quickSendDraftKind)
        assertTrue(favDraft.quickSendReturnToFavorites)
        assertEquals(1L, favDraft.quickSendDraftGeneration)

        // 模拟窗口隐藏仅走 closeQuickSend：清空草稿类型与返回来源，保留单调递增代次。
        val afterHide = QuickSendTransitions.close(favDraft, "发送")
        assertFalse(afterHide.showQuickSendForm)
        assertEquals(QuickSendDraftKind.CLIPBOARD_ADD, afterHide.quickSendDraftKind)
        assertFalse(afterHide.quickSendReturnToFavorites)
        assertNull(afterHide.quickSendEditingItemId)

        // 随后打开普通剪贴板编辑，目标与返回来源完全独立，绝不串写常用语 A。
        val clipboardEdit = QuickSendTransitions.open(
            afterHide,
            itemId = 42L,
            text = "普通条目 B",
            kind = QuickSendDraftKind.CLIPBOARD_EDIT,
            returnToFavorites = false,
        )
        assertEquals(QuickSendDraftKind.CLIPBOARD_EDIT, clipboardEdit.quickSendDraftKind)
        assertEquals(42L, clipboardEdit.quickSendEditingItemId)
        assertFalse(clipboardEdit.quickSendReturnToFavorites)
        assertEquals(2L, clipboardEdit.quickSendDraftGeneration)
    }

    @Test fun focusMovesBetweenTextAndCode() {
        val open = QuickSendTransitions.open(InputUIState())
        val code = QuickSendTransitions.codeFocus(open, true)
        assertEquals(InputTarget.QuickSend(code = true), code.inputTarget)
        assertEquals("下一步", code.enterKeyText)
        val back = QuickSendTransitions.textFocus(code, true)
        assertEquals(InputTarget.QuickSend(code = false), back.inputTarget)
        assertEquals("换行", back.enterKeyText)
        // Leaving both fields keeps the form shown but types into the host again.
        val away = QuickSendTransitions.textFocus(back, false)
        assertTrue(away.showQuickSendForm)
        assertEquals(InputTarget.Host, away.inputTarget)
    }

    @Test fun dismissingQuickSendFormViaBackReturnsToClipboard() {
        val service = mock<XimeInputMethodService>()
        val uiState = androidx.compose.runtime.mutableStateOf(
            QuickSendTransitions.open(
                InputUIState(),
                kind = QuickSendDraftKind.FAVORITE_ADD,
                returnToFavorites = true,
            )
        )
        val viewModel = mock<com.kingzcheung.xime.viewmodel.KeyboardViewModel>()
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        XimeInputMethodService::class.java.getDeclaredField("uiState").apply {
            isAccessible = true
            set(service, uiState)
        }
        whenever(service.uiState).thenReturn(uiState)
        whenever(service.keyboardViewModel).thenReturn(viewModel)
        whenever(service.editorEnterKeyText()).thenReturn("发送")
        whenever(service.applicationContext).thenReturn(app)
        doCallRealMethod().whenever(service).dismissQuickSendFormToClipboard()
        service.dismissQuickSendFormToClipboard()
        assertFalse(uiState.value.showQuickSendForm)
        assertFalse(uiState.value.quickSendReturnToFavorites)
        verify(viewModel).showOverlay(com.kingzcheung.xime.keyboard.OverlayRoute.Clipboard(0, favorites = true))
    }

    @Test fun internalReplaceSelectionHandlesReversedSelectionAndUnmountedEditor() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val editor = android.widget.EditText(app)
        try {
            QuickSendFormEditTextHolder.editText = null
            // Unmounted internal editor never falls back or crashes.
            assertFalse(InputTarget.QuickSend(code = false).replaceSelectionInEditor("X"))

            QuickSendFormEditTextHolder.editText = editor
            editor.setText("abcd")
            // Reversed selection (start=3, end=1) must replace "bc", not insert at 3.
            editor.setSelection(3, 1)
            assertTrue(InputTarget.QuickSend(code = false).replaceSelectionInEditor("Z"))
            assertEquals("aZd", editor.text.toString())
            assertEquals(2, editor.selectionStart)
            assertEquals(2, editor.selectionEnd)
        } finally {
            QuickSendFormEditTextHolder.editText = null
        }
    }

    @Test fun internalDeleteHandlesReversedSelectionAndFlagEmoji() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val editor = android.widget.EditText(app)
        try {
            ToolPanelEditTextHolder.editText = editor
            editor.setText("ab\uD83C\uDDE8\uD83C\uDDF3")
            editor.setSelection(editor.text.length)
            assertTrue(InputTarget.ClipboardSearch.deleteSelectionOrCharInEditor())
            assertEquals("ab", editor.text.toString())

            editor.setText("hello")
            editor.setSelection(4, 1)
            assertTrue(InputTarget.ClipboardSearch.deleteSelectionOrCharInEditor())
            assertEquals("ho", editor.text.toString())
        } finally {
            ToolPanelEditTextHolder.editText = null
        }
    }

    @Test fun editorTargetSnapshotRejectsReplacedEditTextInstance() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val first = android.widget.EditText(app)
        val second = android.widget.EditText(app)
        try {
            ToolPanelEditTextHolder.editText = first
            val state = InputUIState(inputSessionId = 2L, toolPanelInputFocused = true, clipboardSearchVisible = true)
            val snapshot = EditorTargetSnapshot(
                sessionId = 2L,
                target = state.inputTarget,
                targetGeneration = 1L,
                editText = first,
            )
            assertTrue(snapshot.matches(state, 1L))
            ToolPanelEditTextHolder.editText = second
            assertFalse(snapshot.matches(state, 1L))
        } finally {
            ToolPanelEditTextHolder.editText = null
        }
    }
}
