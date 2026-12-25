package com.kingzcheung.xime.service

import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.clipboard.ClipboardCard
import com.kingzcheung.xime.clipboard.ClipboardFavoriteStore
import com.kingzcheung.xime.clipboard.ClipboardItem
import com.kingzcheung.xime.speech.SpeechRecognitionManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.robolectric.annotation.Config

/**
 * 针对审计 P0-1（语音撤销防跨输入框误删与超 1000 字/Emoji 撤销）、
 * P0-2（敏感密码记录禁止加入常用语）、P1-1（ACTION_CANCEL 不得触发挂起语音按钮）的回归测试。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class)
class AuditSecurityRegressionTest {

    private class FakeEditableConnection(context: Context, initialText: String) :
        BaseInputConnection(EditText(context), true) {
        val text = StringBuilder(initialText)
        var cursor = initialText.length
        var deleteCalls = 0
        var keyEvents = 0

        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence {
            val start = (cursor - n).coerceAtLeast(0)
            return text.substring(start, cursor)
        }

        override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText =
            ExtractedText().apply {
                text = this@FakeEditableConnection.text.toString()
                startOffset = 0
                selectionStart = cursor
                selectionEnd = cursor
            }

        override fun commitText(committed: CharSequence?, newCursorPosition: Int): Boolean {
            val s = committed?.toString().orEmpty()
            text.insert(cursor, s)
            cursor += s.length
            return true
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            deleteCalls++
            val delBefore = beforeLength.coerceAtMost(cursor).coerceAtLeast(0)
            if (delBefore > 0) {
                text.delete(cursor - delBefore, cursor)
                cursor -= delBefore
            }
            return true
        }

        override fun sendKeyEvent(event: KeyEvent?): Boolean {
            keyEvents++
            return true
        }
    }

    @Test
    fun `voice undo only deletes from bound target and never touches host box`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val hostIc = FakeEditableConnection(context, "宿主输入框原有二十个字不要误删千万别动！")
        val searchIc = FakeEditableConnection(context, "")
        var state = InputUIState(inputSessionId = 42L, isVoiceMode = true, voiceSticky = true)

        val mockManager = mock<SpeechRecognitionManager>()
        val resultCaptor = argumentCaptor<(String) -> Unit>()
        val handler = VoiceRecognitionHandler(
            context = context,
            onStateChanged = { state = it },
            getState = { state },
            getInputConnection = { searchIc },
            managerFactory = { mockManager },
        )
        handler.initialize()
        verify(mockManager).setCallbacks(
            onResult = resultCaptor.capture(),
            onPartialResult = anyOrNull(),
            onStateChange = any(),
            onError = any(),
            onAmplitude = anyOrNull(),
            onSpectrum = anyOrNull(),
        )
        handler.startRecognition()

        // 模拟在剪贴板搜索框里通过真实语音回调写入内容，然后触发撤销
        resultCaptor.firstValue.invoke("搜索词")
        assertEquals("搜索词", searchIc.text.toString())
        handler.undoLastDictation()

        assertEquals("", searchIc.text.toString())
        assertEquals("宿主输入框原有二十个字不要误删千万别动！", hostIc.text.toString())
        assertEquals(0, hostIc.deleteCalls)
        assertEquals(0, hostIc.keyEvents)
    }

    @Test
    fun `voice undo handles more than 1000 chars before cursor with emoji and rejects stale session`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefix = "甲".repeat(1100)
        val hostIc = FakeEditableConnection(context, prefix)
        var state = InputUIState(inputSessionId = 100L, isVoiceMode = true, voiceSticky = true)

        val mockManager = mock<SpeechRecognitionManager>()
        val resultCaptor = argumentCaptor<(String) -> Unit>()
        val handler = VoiceRecognitionHandler(
            context = context,
            onStateChanged = { state = it },
            getState = { state },
            getInputConnection = { hostIc },
            managerFactory = { mockManager },
        )
        handler.initialize()
        verify(mockManager).setCallbacks(
            onResult = resultCaptor.capture(),
            onPartialResult = anyOrNull(),
            onStateChange = any(),
            onError = any(),
            onAmplitude = anyOrNull(),
            onSpectrum = anyOrNull(),
        )
        handler.startRecognition()

        // 通过真实语音回调写入含代理对 Emoji 的正文，校验整段精确撤回且保留 1100 字前文
        resultCaptor.firstValue.invoke("你好😊世界")
        assertEquals(prefix + "你好😊世界", hostIc.text.toString())
        handler.undoLastDictation()
        assertEquals(prefix, hostIc.text.toString())

        // 切换会话编号后再次撤销不得删除任何宿主字符
        handler.startRecognition()
        resultCaptor.firstValue.invoke("旧会话内容")
        assertEquals(prefix + "旧会话内容", hostIc.text.toString())
        state = state.copy(inputSessionId = 101L)
        val callsBefore = hostIc.deleteCalls
        handler.undoLastDictation()
        assertEquals(callsBefore, hostIc.deleteCalls)
        assertEquals(prefix + "旧会话内容", hostIc.text.toString())
    }

    @Test
    fun `sensitive clipboard text card cannot be added to favorites`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("clipboard_favorites", Context.MODE_PRIVATE).edit().clear().commit()
        val store = ClipboardFavoriteStore.getInstance(context)
        store.reload()
        store.removeCards(store.items.value)

        val secretCard = ClipboardCard.Text(
            ClipboardItem(id = 1L, text = "MySecretPassword!99", sensitive = true, timestamp = 1000L)
        )
        val normalCard = ClipboardCard.Text(
            ClipboardItem(id = 2L, text = "普通常用地址", sensitive = false, timestamp = 2000L)
        )

        assertFalse(store.addCard(secretCard))
        assertTrue(store.items.value.none { (it as? ClipboardCard.Text)?.item?.text == "MySecretPassword!99" })
        val rawJson = context.getSharedPreferences("clipboard_favorites", Context.MODE_PRIVATE)
            .getString("items_json", "").orEmpty()
        assertFalse(rawJson.contains("MySecretPassword!99"))

        assertTrue(store.addCard(normalCard))
        assertTrue(store.items.value.any { (it as? ClipboardCard.Text)?.item?.text == "普通常用地址" })
    }

    @Test
    fun `favorites reorder persists custom display order across reloads`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("clipboard_favorites", Context.MODE_PRIVATE).edit().clear().commit()
        val store = ClipboardFavoriteStore.getInstance(context)
        store.reload()
        store.removeCards(store.items.value)

        assertTrue(store.addText("第一条"))
        assertTrue(store.addText("第二条"))
        assertTrue(store.addText("第三条"))
        // 最新添加的在最前：第三条, 第二条, 第一条
        val initial = store.items.value
        assertEquals(listOf("第三条", "第二条", "第一条"), initial.map { (it as ClipboardCard.Text).item.text })

        val reorderedKeys = listOf(initial[2].key, initial[0].key, initial[1].key)
        store.reorder(reorderedKeys)
        assertEquals(listOf("第一条", "第三条", "第二条"), store.items.value.map { (it as ClipboardCard.Text).item.text })

        store.reload()
        assertEquals(listOf("第一条", "第三条", "第二条"), store.items.value.map { (it as ClipboardCard.Text).item.text })
    }

    @Test
    fun `favorites suspending draft edit merges duplicate and preserves pin atomically`() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("clipboard_favorites", Context.MODE_PRIVATE).edit().clear().commit()
        val store = ClipboardFavoriteStore.getInstance(context)
        store.reload()
        store.removeCards(store.items.value)

        assertEquals(
            com.kingzcheung.xime.clipboard.ClipboardDraftSaveResult.SAVED,
            store.addTextDraft("常用一", "cy1"),
        )
        assertEquals(
            com.kingzcheung.xime.clipboard.ClipboardDraftSaveResult.SAVED,
            store.addTextDraft("常用二", "cy2"),
        )
        val firstCard = store.items.value.first { (it as ClipboardCard.Text).item.text == "常用一" } as ClipboardCard.Text
        val secondCard = store.items.value.first { (it as ClipboardCard.Text).item.text == "常用二" } as ClipboardCard.Text
        store.setPinnedKeys(setOf(firstCard.key))

        assertEquals(
            com.kingzcheung.xime.clipboard.ClipboardDraftSaveResult.SAVED,
            store.updateTextDraft(secondCard.item.id, "常用一", "merged"),
        )
        assertEquals(1, store.items.value.size)
        assertTrue(secondCard.key in store.pinnedKeys.value)
        store.reload()
        assertEquals(1, store.items.value.size)
        assertTrue(secondCard.key in store.pinnedKeys.value)
    }

    @Test
    fun `favorite title persists across reload, matches search, and survives empty duplicate edit`() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("clipboard_favorites", Context.MODE_PRIVATE).edit().clear().commit()
        val store = ClipboardFavoriteStore.getInstance(context)
        store.reload()
        store.removeCards(store.items.value)

        assertEquals(
            com.kingzcheung.xime.clipboard.ClipboardDraftSaveResult.SAVED,
            store.addTextDraft("北京市朝阳区某某路1号", "dz", title = "公司地址"),
        )
        assertEquals(
            com.kingzcheung.xime.clipboard.ClipboardDraftSaveResult.SAVED,
            store.addTextDraft("上海市浦东新区", "sh", title = "家里"),
        )
        store.reload()
        val saved = store.items.value.map { (it as ClipboardCard.Text).item }
        assertEquals("公司地址", saved.first { it.text.startsWith("北京") }.title)
        assertEquals(1, store.search(com.kingzcheung.xime.clipboard.ClipboardLiveQuery("公司地址")).size)
        assertEquals(1, store.search(com.kingzcheung.xime.clipboard.ClipboardLiveQuery("朝阳区")).size)
        assertEquals(1, store.search(com.kingzcheung.xime.clipboard.ClipboardLiveQuery("gsdz")).size)

        val home = saved.first { it.text.startsWith("上海") }
        assertEquals(
            com.kingzcheung.xime.clipboard.ClipboardDraftSaveResult.SAVED,
            store.updateTextDraft(home.id, "北京市朝阳区某某路1号", "dz2", newTitle = ""),
        )
        store.reload()
        val merged = (store.items.value.single() as ClipboardCard.Text).item
        assertEquals("公司地址", merged.title)
        assertEquals("dz2", merged.code)
    }

    @Test
    fun `voice container ACTION_CANCEL clears pending action without firing undo or search`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var state = InputUIState(isVoiceMode = true, voiceSticky = false)
        var recording = true
        var undoCount = 0
        var searchCount = 0
        var cancelCount = 0
        var dismissCount = 0

        val container = VoiceKeyboardContainer(
            context = context,
            uiStateProvider = { state },
            onUiStateChanged = { state = it },
            onPerformVibration = {},
            onPerformUndo = { undoCount++ },
            onPerformSearch = { searchCount++ },
            onStopRecognition = {},
            isRecording = { recording },
            setRecording = { recording = it },
            onVoiceDismiss = { dismissCount++ },
            onTouchCancel = { cancelCount++ },
        )
        container.layout(0, 0, 900, 600)
        container.enableVoiceButtonTracking()

        val down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 450f, 300f, 0)
        val moveLeft = MotionEvent.obtain(0L, 20L, MotionEvent.ACTION_MOVE, 60f, 300f, 0)
        val cancel = MotionEvent.obtain(0L, 40L, MotionEvent.ACTION_CANCEL, 60f, 300f, 0)
        try {
            container.dispatchTouchEvent(down)
            container.dispatchTouchEvent(moveLeft)
            assertTrue("sliding left should highlight undo button", state.voiceButtonState.leftActive)
            container.dispatchTouchEvent(cancel)
        } finally {
            down.recycle()
            moveLeft.recycle()
            cancel.recycle()
        }

        assertEquals(1, cancelCount)
        assertEquals(0, undoCount)
        assertEquals(0, searchCount)
        assertFalse(state.voiceButtonState.leftActive)
        assertFalse(state.voiceButtonState.rightActive)
        assertTrue(dismissCount >= 1)
    }
}
