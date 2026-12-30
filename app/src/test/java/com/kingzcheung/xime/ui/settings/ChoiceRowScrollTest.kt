package com.kingzcheung.xime.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChoiceRowScrollTest {
    @Test fun `fully visible second card does not trigger scroll`() {
        assertNull(choiceRowScrollPlan(selectedIndex = 1, viewportStart = 0, viewportEnd = 900, visibleItemOffset = 280, visibleItemSize = 260))
    }

    @Test fun `partially clipped right card scrolls by exact overflow`() {
        assertEquals(80, choiceRowScrollPlan(selectedIndex = 2, viewportStart = 0, viewportEnd = 900, visibleItemOffset = 720, visibleItemSize = 260))
    }

    @Test fun `left clipped or offscreen card jumps into view`() {
        assertEquals(Int.MIN_VALUE, choiceRowScrollPlan(selectedIndex = 0, viewportStart = 0, viewportEnd = 900, visibleItemOffset = -40, visibleItemSize = 260))
        assertEquals(Int.MIN_VALUE, choiceRowScrollPlan(selectedIndex = 4, viewportStart = 0, viewportEnd = 900, visibleItemOffset = null, visibleItemSize = null))
    }

    @Test fun `invalid index or unmeasured viewport skips scroll`() {
        assertNull(choiceRowScrollPlan(selectedIndex = -1, viewportStart = 0, viewportEnd = 900, visibleItemOffset = null, visibleItemSize = null))
        assertNull(choiceRowScrollPlan(selectedIndex = 1, viewportStart = 0, viewportEnd = 0, visibleItemOffset = 100, visibleItemSize = 200))
    }
}
