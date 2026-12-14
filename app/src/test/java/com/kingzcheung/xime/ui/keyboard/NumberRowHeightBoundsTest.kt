package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NumberRowHeightBoundsTest {

    @Test
    fun fixedHeightFloorIsUnifiedAt220Dp() {
        val portrait = keyboardHeightBounds(screenHeight = 880, landscape = false)
        assertEquals(220, portrait.first)
        assertEquals(440, portrait.last)

        val landscape = keyboardHeightBounds(screenHeight = 411, landscape = true)
        assertEquals(220, landscape.first)
    }

    @Test
    fun numberRowShownExcludesZhuyin() {
        assertTrue(numberRowShown(setting = true, zhuyin = false))
        assertFalse(numberRowShown(setting = true, zhuyin = true))
        assertFalse(numberRowShown(setting = false, zhuyin = false))
    }
}
