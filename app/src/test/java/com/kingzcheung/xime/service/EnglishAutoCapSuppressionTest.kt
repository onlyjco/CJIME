package com.kingzcheung.xime.service

import com.kingzcheung.xime.settings.EnglishWordMemory
import com.kingzcheung.xime.viewmodel.KeyboardShiftState
import com.kingzcheung.xime.viewmodel.ShiftMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class EnglishAutoCapSuppressionTest {
    @Test
    fun deleteUppercaseSuppressesUntilRealMoveOrTyping() {
        val suppression = EnglishAutoCapSuppression()
        // 删掉空框句首的大写 A：删前 "A"，删后 ""
        suppression.suppressAfterDelete(
            sessionId = 10L,
            preDeleteBefore = "A",
            postDeleteBefore = "",
            afterContext = "",
            postSelectionStart = 0,
        )
        assertTrue(suppression.isSuppressed(10L))

        // 延迟到达的删前选区回调（仍是 "A"）不能误解除压制
        suppression.onSelectionUpdate(10L, 1, 1, "A", "")
        assertTrue(suppression.isSuppressed(10L))

        // 删后选区回调到达（""，offset 0）：锁定压制状态
        suppression.onSelectionUpdate(10L, 0, 0, "", "")
        assertTrue(suppression.isSuppressed(10L))

        // 空输入框再次点击或原地拖动光标摇杆：偏移与文本都未变，仍保持压制
        suppression.onSelectionUpdate(10L, 0, 0, "", "")
        assertTrue(suppression.isSuppressed(10L))

        // 切换到新会话：解除压制
        assertFalse(suppression.isSuppressed(11L))
    }

    @Test
    fun movingCaretToDifferentOffsetClearsSuppression() {
        val suppression = EnglishAutoCapSuppression()
        suppression.suppressAfterDelete(
            sessionId = 20L,
            preDeleteBefore = "Hello. A",
            postDeleteBefore = "Hello. ",
            afterContext = "",
            postSelectionStart = 7,
        )
        suppression.onSelectionUpdate(20L, 7, 7, "Hello. ", "")
        assertTrue(suppression.isSuppressed(20L))

        // 光标真正移到开头 offset 0：解除压制
        suppression.onSelectionUpdate(20L, 0, 0, "", "Hello. ")
        assertFalse(suppression.isSuppressed(20L))
    }

    @Test
    fun autoShiftVisualSyncDoesNotOverrideManualShiftOrCaps() {
        val shift = KeyboardShiftState()
        assertEquals(ShiftMode.OFF, shift.mode.value)

        // 自动点亮句首大写
        shift.applyAutoShift(true)
        assertEquals(ShiftMode.SINGLE, shift.mode.value)

        // 打字后消费自动大写标记并回落 OFF
        shift.onCharacterTyped()
        assertEquals(ShiftMode.OFF, shift.mode.value)
        assertTrue(shift.consumeAutoShiftTyped())
        assertFalse(shift.consumeAutoShiftTyped())

        // 自动点亮后手动点掉：返回 true 表示主动取消自动大写
        shift.applyAutoShift(true)
        assertTrue(shift.singleTap())
        assertEquals(ShiftMode.OFF, shift.mode.value)

        // 手动按下 Shift 后，applyAutoShift(false) 不得撤回手动 Shift
        assertFalse(shift.singleTap())
        assertEquals(ShiftMode.SINGLE, shift.mode.value)
        shift.applyAutoShift(false)
        assertEquals(ShiftMode.SINGLE, shift.mode.value)

        // 手动大写锁定同理不受 applyAutoShift(false) 影响
        shift.doubleTap()
        assertEquals(ShiftMode.CAPS, shift.mode.value)
        shift.applyAutoShift(false)
        assertEquals(ShiftMode.CAPS, shift.mode.value)
    }

    @Test
    fun demotedEnglishWordTracksDemoteAndUndemote() {
        val dir = Files.createTempDirectory("cyime-en-demote").toFile()
        try {
            assertTrue(EnglishWordMemory.demotedSet(dir).isEmpty())
            assertTrue(EnglishWordMemory.demote(dir, "Hello"))
            assertTrue("hello" in EnglishWordMemory.demotedSet(dir))
            EnglishWordMemory.undemote(dir, "HELLO")
            assertFalse("hello" in EnglishWordMemory.demotedSet(dir))
        } finally {
            dir.deleteRecursively()
        }
    }
}
