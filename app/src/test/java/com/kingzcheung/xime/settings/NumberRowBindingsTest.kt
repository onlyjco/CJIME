package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.keyboard.ToolbarButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class NumberRowBindingsTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        NumberRowBindings.resetAll(app)
    }

    @Test
    fun `action encode and parse round trip for all action kinds`() {
        val samples = listOf(
            NumberRowAction.None,
            NumberRowAction.Text("hello"),
            NumberRowAction.KeyAction("paste"),
            NumberRowAction.ToolbarAction(ToolbarButton.CLIPBOARD.id, ToolbarButton.CLIPBOARD.label),
            NumberRowAction.ToolbarAction("plugin_translate", "翻译"),
            NumberRowAction.LaunchApp("com.tencent.mm", "微信"),
        )
        for (action in samples) {
            val encoded = NumberRowBindings.encodeAction(action)
            assertEquals(action, NumberRowBindings.parseAction(encoded))
        }
    }

    @Test
    fun `default up corner symbols stay decoupled from tap text and showCornerHints defaults off`() {
        val (_, configs) = NumberRowBindings.loadSlots(app)
        assertEquals(10, configs.size)
        for (i in 0 until 10) {
            assertFalse(configs[i].showCornerHints)
            assertEquals(NumberRowBindings.DEFAULT_UP_SYMBOLS[i], NumberRowBindings.resolvedUpSymbol(i, configs[i]))
            assertEquals("", NumberRowBindings.resolvedDownSymbol(configs[i]))
        }

        // 改掉第 0 格点按为启动应用后，上角标依然保留 "!"，不随点按内容变化。
        NumberRowBindings.updateSlot(app, 0) {
            it.copy(tapAction = NumberRowBindings.encodeAction(NumberRowAction.LaunchApp("com.demo.app", "演示")))
        }
        val (keys, updated) = NumberRowBindings.loadSlots(app)
        assertEquals("!", NumberRowBindings.resolvedUpSymbol(0, updated[0]))
        assertEquals("演示", NumberRowBindings.resolvedTapDisplayLabel(keys[0], updated[0]))

        // 显式清空上角标后保持为空，不回退回 "!"。
        NumberRowBindings.updateSlot(app, 0) { it.copy(upSymbol = "", downSymbol = "?", showCornerHints = true) }
        val (_, cleared) = NumberRowBindings.loadSlots(app)
        assertEquals("", NumberRowBindings.resolvedUpSymbol(0, cleared[0]))
        assertEquals("?", NumberRowBindings.resolvedDownSymbol(cleared[0]))
        assertTrue(cleared[0].showCornerHints)
    }

    @Test
    fun `add move delete and reset keep keys and slot configs aligned`() {
        val addedIndex = NumberRowBindings.addSlot(app)
        assertEquals(10, addedIndex)
        val (afterAddKeys, afterAddCfgs) = NumberRowBindings.loadSlots(app)
        assertEquals(11, afterAddKeys.size)
        assertEquals(11, afterAddCfgs.size)
        assertEquals("", NumberRowBindings.resolvedUpSymbol(10, afterAddCfgs[10]))

        // 移动第 0 格到第 1 格：原第 0 格的 "1" 和上角标 "!" 一起移动。
        val movedTo = NumberRowBindings.moveSlot(app, 0, 1)
        assertEquals(1, movedTo)
        val (afterMoveKeys, afterMoveCfgs) = NumberRowBindings.loadSlots(app)
        assertEquals("2", afterMoveKeys[0])
        assertEquals("@", NumberRowBindings.resolvedUpSymbol(0, afterMoveCfgs[0]))
        assertEquals("1", afterMoveKeys[1])
        assertEquals("!", NumberRowBindings.resolvedUpSymbol(1, afterMoveCfgs[1]))

        // 删除第 1 格后长度缩回 10 且不串位。
        val nextSel = NumberRowBindings.deleteSlot(app, 1)
        assertEquals(1, nextSel)
        val (afterDelKeys, afterDelCfgs) = NumberRowBindings.loadSlots(app)
        assertEquals(10, afterDelKeys.size)
        assertEquals("3", afterDelKeys[1])
        assertEquals("#", NumberRowBindings.resolvedUpSymbol(1, afterDelCfgs[1]))

        // 重置恢复默认 10 格。
        NumberRowBindings.resetAll(app)
        val (resetKeys, resetCfgs) = NumberRowBindings.loadSlots(app)
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"), resetKeys)
        assertEquals("!", NumberRowBindings.resolvedUpSymbol(0, resetCfgs[0]))
        assertFalse(resetCfgs[0].showCornerHints)
    }
}
