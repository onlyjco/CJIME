package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.settings.*
import org.junit.Assert.assertEquals
import org.junit.Test

class NumberKeyboardSpacingTest {
    @Test fun numbersInheritTheActiveKeypadSettings() {
        fun profile(layout: InputLayout) = InputProfile(InputLanguage.CHINESE, InputScheme.PINYIN,
            layout, EngineProfile.Direct)
        assertEquals("t9", numberKeyboardSpacingSection(profile(InputLayout.T9), false))
        assertEquals("qwerty", numberKeyboardSpacingSection(profile(InputLayout.T9), true))
        assertEquals("qwerty", numberKeyboardSpacingSection(profile(InputLayout.QWERTY), false))
        assertEquals("number", numberKeyboardSpacingSection(profile(InputLayout.QWERTY), false, hasNumberSpacingOverride = true))
        assertEquals(true, numberKeyboardUsesT9Policy(profile(InputLayout.T9), false))
        assertEquals(false, numberKeyboardUsesT9Policy(profile(InputLayout.T9), true))
        assertEquals(false, numberKeyboardUsesT9Policy(profile(InputLayout.QWERTY), false))
    }
}
