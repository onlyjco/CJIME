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
}
