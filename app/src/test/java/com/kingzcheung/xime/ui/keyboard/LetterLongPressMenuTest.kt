package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.keyboard.GestureAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LetterLongPressMenuTest {
    @Test fun `letter keys show no case bubble unless the option is on`() {
        for (key in listOf("a", "e", "Q", "qw", "er")) {
            assertFalse(key, letterLongPressMenuAllowed(key, enabled = false))
            assertTrue(key, letterLongPressMenuAllowed(key, enabled = true))
        }
    }

    @Test fun `other keys keep their long press and letter menu defaults to enabled`() {
        for (key in listOf("'", "earth", "space", ",", "1")) assertTrue(key, letterLongPressMenuAllowed(key, enabled = false))
        assertTrue(KeyboardInputPreferences().letterLongPressMenu)
        assertEquals(LetterLongPressDefault.UPPERCASE, KeyboardInputPreferences().letterLongPressDefault)
        assertFalse(KeyboardInputPreferences().letterLongPressHideVowelAccents)
    }

    @Test fun `vowel diacritics can be hidden and default slot is configurable`() {
        val withTones = resolveLetterKeyLongPressMenu(
            key = "a",
            isAsciiMode = false,
            isShifted = false,
            letterLongPressMenuEnabled = true,
            letterBindings = emptyMap(),
            onLetterSwipeAction = null,
            swipeUpLabel = "@",
            swipeUpAction = GestureAction.COMMIT,
            swipeUpCommitValue = "@",
            swipeDownLabel = "!",
            swipeDownAction = GestureAction.COMMIT,
            swipeDownValue = "!",
            onCommitText = {},
            onKeyPress = {},
            onGestureAction = null,
            letterLongPressDefault = LetterLongPressDefault.UPPERCASE,
            hideVowelAccents = false,
        )
        assertNotNull(withTones)
        assertTrue(withTones!!.items.contains("ā"))
        assertEquals("A", withTones.items[withTones.defaultIndex])

        val cleanTop = resolveLetterKeyLongPressMenu(
            key = "a",
            isAsciiMode = false,
            isShifted = false,
            letterLongPressMenuEnabled = true,
            letterBindings = emptyMap(),
            onLetterSwipeAction = null,
            swipeUpLabel = "@",
            swipeUpAction = GestureAction.COMMIT,
            swipeUpCommitValue = "@",
            swipeDownLabel = "!",
            swipeDownAction = GestureAction.COMMIT,
            swipeDownValue = "!",
            onCommitText = {},
            onKeyPress = {},
            onGestureAction = null,
            letterLongPressDefault = LetterLongPressDefault.TOP_CORNER,
            hideVowelAccents = true,
        )
        assertNotNull(cleanTop)
        assertEquals(listOf("!", "A", "@"), cleanTop!!.items)
        assertEquals("@", cleanTop.items[cleanTop.defaultIndex])

        val cleanBottom = resolveLetterKeyLongPressMenu(
            key = "i",
            isAsciiMode = false,
            isShifted = false,
            letterLongPressMenuEnabled = true,
            letterBindings = emptyMap(),
            onLetterSwipeAction = null,
            swipeUpLabel = "8",
            swipeUpAction = GestureAction.COMMIT,
            swipeUpCommitValue = "8",
            swipeDownLabel = "*",
            swipeDownAction = GestureAction.COMMIT,
            swipeDownValue = "*",
            onCommitText = {},
            onKeyPress = {},
            onGestureAction = null,
            letterLongPressDefault = LetterLongPressDefault.BOTTOM_CORNER,
            hideVowelAccents = true,
        )
        assertNotNull(cleanBottom)
        assertEquals(listOf("*", "I", "8"), cleanBottom!!.items)
        assertEquals("*", cleanBottom.items[cleanBottom.defaultIndex])
    }

    @Test fun `merged two-letter keys include corner options alongside upper and lower letters`() {
        val committed = mutableListOf<String>()
        val actions = mutableListOf<String>()
        // 默认未反转上下滑方向：qw.down 对应上方角标（右侧）。
        val menu = resolveLetterKeyLongPressMenu(
            key = "qw",
            isAsciiMode = false,
            isShifted = false,
            letterLongPressMenuEnabled = true,
            letterBindings = mapOf("qw.down" to "paste"),
            onLetterSwipeAction = { actions.add(it) },
            swipeUpLabel = "粘贴",
            swipeUpAction = GestureAction.COMMIT,
            swipeUpCommitValue = "1",
            swipeDownLabel = "~",
            swipeDownAction = GestureAction.COMMIT,
            swipeDownValue = "~",
            onCommitText = { committed.add(it) },
            onKeyPress = { committed.add(it) },
            onGestureAction = null,
            letterLongPressDefault = LetterLongPressDefault.TOP_CORNER,
            reverseSymbolSwipe = false,
        )
        assertNotNull(menu)
        assertEquals(listOf("~", "Q", "W", "q", "w", "粘贴"), menu!!.items)
        assertEquals("粘贴", menu.items[menu.defaultIndex])

        menu.onSelect("粘贴")
        menu.onSelect("~")
        menu.onSelect("w")
        assertEquals(listOf("paste"), actions)
        assertEquals(listOf("~", "w"), committed)

        // 反转上下滑方向：qw.down 对应下方角标（左侧）。
        val reversedActions = mutableListOf<String>()
        val reversed = resolveLetterKeyLongPressMenu(
            key = "qw",
            isAsciiMode = false,
            isShifted = false,
            letterLongPressMenuEnabled = true,
            letterBindings = mapOf("qw.down" to "paste"),
            onLetterSwipeAction = { reversedActions.add(it) },
            swipeUpLabel = "1",
            swipeUpAction = GestureAction.COMMIT,
            swipeUpCommitValue = "1",
            swipeDownLabel = "~",
            swipeDownAction = GestureAction.COMMIT,
            swipeDownValue = "~",
            onCommitText = {},
            onKeyPress = {},
            onGestureAction = null,
            letterLongPressDefault = LetterLongPressDefault.BOTTOM_CORNER,
            reverseSymbolSwipe = true,
        )
        assertNotNull(reversed)
        assertEquals(listOf("粘贴", "Q", "W", "q", "w", "1"), reversed!!.items)
        assertEquals("粘贴", reversed.items[reversed.defaultIndex])
        reversed.onSelect("粘贴")
        assertEquals(listOf("paste"), reversedActions)

        // 角标与核心小写字母同名时，核心字母必须保留组字语义且不重复占项。
        val keyPressed = mutableListOf<String>()
        val directCommitted = mutableListOf<String>()
        val collisionActions = mutableListOf<String>()
        val colliding = resolveLetterKeyLongPressMenu(
            key = "qw",
            isAsciiMode = false,
            isShifted = false,
            letterLongPressMenuEnabled = true,
            letterBindings = mapOf("qw.down" to "text:q"),
            onLetterSwipeAction = { collisionActions.add(it) },
            swipeUpLabel = "q",
            swipeUpAction = GestureAction.COMMIT,
            swipeUpCommitValue = "1",
            swipeDownLabel = "~",
            swipeDownAction = GestureAction.COMMIT,
            swipeDownValue = "~",
            onCommitText = { directCommitted.add(it) },
            onKeyPress = { keyPressed.add(it) },
            onGestureAction = null,
            letterLongPressDefault = LetterLongPressDefault.UPPERCASE,
        )
        assertNotNull(colliding)
        assertEquals(listOf("~", "Q", "W", "q", "w"), colliding!!.items)
        colliding.onSelect("q")
        assertEquals(listOf("q"), keyPressed)
        assertTrue(directCommitted.isEmpty())
        assertTrue(collisionActions.isEmpty())

        val shiftedTop = resolveLetterKeyLongPressMenu(
            key = "QW",
            isAsciiMode = false,
            isShifted = true,
            letterLongPressMenuEnabled = true,
            letterBindings = emptyMap(),
            onLetterSwipeAction = null,
            swipeUpLabel = "1",
            swipeUpAction = GestureAction.COMMIT,
            swipeUpCommitValue = "1",
            swipeDownLabel = "~",
            swipeDownAction = GestureAction.COMMIT,
            swipeDownValue = "~",
            onCommitText = {},
            onKeyPress = {},
            onGestureAction = null,
            letterLongPressDefault = LetterLongPressDefault.TOP_CORNER,
        )
        assertNotNull(shiftedTop)
        assertEquals(listOf("~", "q", "w", "Q", "W", "1"), shiftedTop!!.items)
        assertEquals("1", shiftedTop.items[shiftedTop.defaultIndex])
    }
}
