package com.kingzcheung.xime.service

import android.app.Application
import android.text.Selection
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.rime.PinyinEditSession
import com.kingzcheung.xime.rime.snapT9DoublePinyinCaret
import com.kingzcheung.xime.rime.t9DoublePinyinEditKeys
import com.kingzcheung.xime.settings.DoublePinyinScheme
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.CursorGestureMode
import com.kingzcheung.xime.ui.keyboard.InputGestureConflicts
import com.kingzcheung.xime.ui.keyboard.InputGestureLock
import com.kingzcheung.xime.ui.keyboard.InputGestureLocks
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.settings.settingsJumpEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doCallRealMethod
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class InlineCaretAndGestureConflictsTest {

    /**
     * 模拟 Jetpack Compose RecordingInputConnection / WebView 缓冲型批编辑连接：
     * beginBatchEdit 期间 setComposingText 与 setSelection 先入队，直到 endBatchEdit 才一并落盘，
     * 期间调用 getExtractedText 返回的是批前旧文本与旧光标。
     */
    private class BufferedBatchConnection : BaseInputConnection(View(ApplicationProvider.getApplicationContext()), true) {
        private var batchDepth = 0
        private val pending = mutableListOf<() -> Unit>()

        override fun beginBatchEdit(): Boolean {
            batchDepth++
            return true
        }

        override fun endBatchEdit(): Boolean {
            if (batchDepth > 0) batchDepth--
            if (batchDepth == 0 && pending.isNotEmpty()) {
                val ops = pending.toList()
                pending.clear()
                ops.forEach { it() }
            }
            return batchDepth > 0
        }

        override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
            if (batchDepth > 0) {
                pending += { super.setComposingText(text, newCursorPosition) }
                return true
            }
            return super.setComposingText(text, newCursorPosition)
        }

        override fun setSelection(start: Int, end: Int): Boolean {
            if (batchDepth > 0) {
                pending += { super.setSelection(start, end) }
                return true
            }
            return super.setSelection(start, end)
        }

        override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText = ExtractedText().apply {
            text = editable.toString()
            startOffset = 0
            selectionStart = Selection.getSelectionStart(editable)
            selectionEnd = Selection.getSelectionEnd(editable)
        }
    }

    @Test
    fun bufferedBatchDeleteKeepsVisualCaretAtMiddleAndSubsequentInsertStaysAligned() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        SettingsPreferences.setShowPreeditPreview(app, true)
        SettingsPreferences.setInputTextLocation(app, SettingsPreferences.INPUT_TEXT_INPUT_BOX)

        val ic = BufferedBatchConnection()
        ic.commitText("前缀后缀", 1)
        ic.setSelection(2, 2)

        val service = mock<XimeInputMethodService>()
        val tracker = InlineCompositionTracker()
        val ui = mutableStateOf(InputUIState())
        whenever(service.getSharedPreferences(any(), any())).thenReturn(SettingsPreferences.getPrefsPublic(app))
        doReturn(ic).whenever(service).currentInputConnection
        doReturn(ui).whenever(service).uiState
        XimeInputMethodService::class.java.getDeclaredField("inlineComposition").apply { isAccessible = true }.set(service, tracker)
        XimeInputMethodService::class.java.getDeclaredField("uiState").apply { isAccessible = true }.set(service, ui)
        doCallRealMethod().whenever(service).markInputBoxComposing(anyOrNull())
        doCallRealMethod().whenever(service).moveInlineCompositionCaret(any())
        doCallRealMethod().whenever(service).resolveInlineCompositionSpanStart(anyOrNull())
        doCallRealMethod().whenever(service).showInlineEditCaretAt(any(), anyOrNull())
        doCallRealMethod().whenever(service).showInlineEditCaret(any())
        doCallRealMethod().whenever(service).inlinePinyinCaret()

        // 1. 写入初始编码 ni'hao，光标先挪到中间 ni'h|ao (offset = 4)
        ic.setComposingText("ni'hao", 1)
        service.markInputBoxComposing("ni'hao")
        tracker.selectionReported(2 + 6, 2 + 6, 2, 2 + 6)
        val initialMoved = PinyinEditSession(1L, "pinyin", "nihao", "", "", "ni'hao", 4, false)
        service.showInlineEditCaret(initialMoved)
        assertEquals("前缀ni'hao后缀", ic.editable.toString())
        assertEquals(2 + 4, Selection.getSelectionStart(ic.editable))
        assertEquals(4, service.inlinePinyinCaret())

        // 2. 在中间按退格删掉 h -> ni'|ao (offset = 3)，走批前预定位 + 批内原子提交
        val deletedFrame = PinyinEditSession(1L, "pinyin", "ni'ao", "", "", "ni'ao", 3, false)
        val spanStartBeforeDelete = service.resolveInlineCompositionSpanStart()
        assertEquals(2, spanStartBeforeDelete)
        ic.beginBatchEdit()
        try {
            assertTrue(ic.setComposingText("ni'ao", 1))
            service.markInputBoxComposing("ni'ao")
            assertTrue(service.showInlineEditCaretAt(deletedFrame, spanStartBeforeDelete))
        } finally {
            ic.endBatchEdit()
        }
        assertEquals("前缀ni'ao后缀", ic.editable.toString())
        assertEquals("缓冲型连接按删除后视觉光标必须留在中间，不能跳到编码末尾", 2 + 3, Selection.getSelectionStart(ic.editable))
        assertEquals(3, service.inlinePinyinCaret())

        // 3. 接着在中间补回字母 h -> ni'h|ao (offset = 4)
        val reinsertedFrame = PinyinEditSession(1L, "pinyin", "ni'hao", "", "", "ni'hao", 4, false)
        val spanStartBeforeInsert = service.resolveInlineCompositionSpanStart()
        assertEquals(2, spanStartBeforeInsert)
        ic.beginBatchEdit()
        try {
            assertTrue(ic.setComposingText("ni'hao", 1))
            service.markInputBoxComposing("ni'hao")
            assertTrue(service.showInlineEditCaretAt(reinsertedFrame, spanStartBeforeInsert))
        } finally {
            ic.endBatchEdit()
        }
        assertEquals("前缀ni'hao后缀", ic.editable.toString())
        assertEquals(2 + 4, Selection.getSelectionStart(ic.editable))
        assertEquals(4, service.inlinePinyinCaret())
    }

    @Test
    fun t9DoublePinyinEditReadingAndCaretSnapAlignTwoKeysPerSyllable() {
        val keys = t9DoublePinyinEditKeys("748495", "qi shi ying", DoublePinyinScheme.FLYPY)
        assertEquals("qi'ui'yk", keys)
        assertEquals(2, snapT9DoublePinyinCaret("qi'ui'yk", 1, 1))
        assertEquals(0, snapT9DoublePinyinCaret("qi'ui'yk", 1, -1))
        assertEquals(2, snapT9DoublePinyinCaret("748495", 1, 1))
    }

    @Test
    fun gestureConflictsAutoDisableMutuallyExclusiveTogglesAndPreserveEnglishStrokeCoexistence() {
        val allOn = KeyboardInputPreferences(
            chineseGlideTyping = true,
            glideTyping = true,
            t9GlideTyping = true,
            keyboardStrokeFilter = true,
            cursorGesture = CursorGestureMode.SPACE,
        )
        val cursorOn = InputGestureConflicts.setKeyboardSwipeCursor(allOn, true)
        assertEquals(CursorGestureMode.KEYBOARD, cursorOn.settings.cursorGesture)
        assertFalse(cursorOn.settings.chineseGlideTyping)
        assertFalse(cursorOn.settings.glideTyping)
        assertFalse(cursorOn.settings.t9GlideTyping)
        // 按键区笔画筛选与键盘面板滑动光标可共存（有中文候选时优先筛选，无候选时移光标）
        assertTrue(cursorOn.settings.keyboardStrokeFilter)
        assertTrue(cursorOn.disabledNames.containsAll(listOf("中文 26 键滑行输入", "英文 26 键滑行输入", "九键滑行输入")))
        assertFalse("按键区笔画筛选" in cursorOn.disabledNames)

        // 对称锁校验：键盘面板滑动光标开启时，三项滑行均被 InputGestureLocks 识别为锁定，按键区笔画筛选不再被锁
        assertNotNull(InputGestureLocks.lockFor(cursorOn.settings, InputGestureLock.Option.GLIDE_TYPING, true))
        assertNotNull(InputGestureLocks.lockFor(cursorOn.settings, InputGestureLock.Option.CHINESE_GLIDE_TYPING, true))
        assertNotNull(InputGestureLocks.lockFor(cursorOn.settings, InputGestureLock.Option.T9_GLIDE_TYPING, true))
        assertEquals(null, InputGestureLocks.lockFor(cursorOn.settings, InputGestureLock.Option.KEYBOARD_STROKE_FILTER, true))
        assertEquals(null, InputGestureLocks.lockFor(cursorOn.settings, InputGestureLock.Option.CURSOR_GESTURE, CursorGestureMode.KEYBOARD))

        // 反向开启按键区笔画筛选同样保留键盘面板滑动光标
        val strokeWithCursor = InputGestureConflicts.setKeyboardStrokeFilter(
            KeyboardInputPreferences(cursorGesture = CursorGestureMode.KEYBOARD, chineseGlideTyping = true),
            true,
        )
        assertTrue(strokeWithCursor.settings.keyboardStrokeFilter)
        assertEquals(CursorGestureMode.KEYBOARD, strokeWithCursor.settings.cursorGesture)
        assertFalse(strokeWithCursor.settings.chineseGlideTyping)
        assertFalse("键盘面板滑动光标" in strokeWithCursor.disabledNames)

        // 英文滑行与中文按键区笔画筛选可共存，但会关闭键盘面板滑动光标（长按空格非移动光标时回退到 NONE）
        val strokeAndEnglish = InputGestureConflicts.setEnglishGlideTyping(
            KeyboardInputPreferences(
                spaceHold = com.kingzcheung.xime.ui.keyboard.SpaceHoldAction.VOICE_TOGGLE,
                cursorGesture = CursorGestureMode.KEYBOARD,
                keyboardStrokeFilter = true,
            ),
            true,
        )
        assertTrue(strokeAndEnglish.settings.glideTyping)
        assertTrue(strokeAndEnglish.settings.keyboardStrokeFilter)
        assertEquals(CursorGestureMode.NONE, strokeAndEnglish.settings.cursorGesture)

        // 开启中文滑行会关闭键盘面板滑动光标与按键区笔画筛选（默认 spaceHold=CURSOR 时恢复为 SPACE）
        val zhGlide = InputGestureConflicts.setChineseGlideTyping(
            KeyboardInputPreferences(cursorGesture = CursorGestureMode.KEYBOARD, keyboardStrokeFilter = true),
            true,
        )
        assertTrue(zhGlide.settings.chineseGlideTyping)
        assertFalse(zhGlide.settings.keyboardStrokeFilter)
        assertEquals(CursorGestureMode.SPACE, zhGlide.settings.cursorGesture)

        // Shift 键占用组互斥（与微软双拼 ing 放 Shift 键互斥，与候选栏「辅」键共存）
        val shiftSplit = InputGestureConflicts.setShiftSyllableSplit(
            KeyboardInputPreferences(doublePinyinSemicolonOnShift = true, doublePinyinAuxCode = true),
            true,
        )
        assertTrue(shiftSplit.settings.shiftSyllableSplit)
        assertFalse(shiftSplit.settings.doublePinyinSemicolonOnShift)
        assertTrue(shiftSplit.settings.doublePinyinAuxCode)
        assertFalse(shiftSplit.clearAuxCode)
    }

    @Test
    fun allCrossPageAndCrossTabSubtitleJumpsResolveInSearchIndex() {
        val labels = listOf(
            "滑行输入",
            "按键区笔画筛选",
            "键盘面板滑动光标",
            "中文滑行",
            "九键滑行",
            "拂动选字母",
            "微软双拼 ing 放 Shift 键",
            "辅助码",
            "Shift 键分词",
            "显示编码预览",
            "剪贴板同步",
            "扩展 › 插件",
            "WebDAV 同步与备份",
        )
        for (label in labels) {
            assertNotNull("副标题跳转标签无法解析: $label", settingsJumpEntry(label))
        }
    }
}
