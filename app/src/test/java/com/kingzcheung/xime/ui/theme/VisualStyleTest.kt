package com.kingzcheung.xime.ui.theme

import org.junit.Assert.*
import org.junit.Test

class VisualStyleTest {
    @Test fun materialsNeverOverrideThemeOrBrightness() {
        val original = VisualStyles.current
        try {
            val expected = KeyboardThemes.getThemeById("soft_blue")
            VisualStyle.entries.forEach { style ->
                VisualStyles.current = style
                assertNull(style.dark)
                assertEquals(expected, KeyboardThemes.getRenderingScheme("soft_blue"))
            }
        } finally { VisualStyles.current = original }
    }
    @Test fun storedStyleIdsRemainCompatible() {
        assertEquals(listOf("original", "neon"), VisualStyle.entries.map { it.id })
        assertEquals("默认", VisualStyle.ORIGINAL.title)
        assertEquals(VisualStyle.ORIGINAL, VisualStyle.fromId("unknown"))
        assertEquals(VisualStyle.ORIGINAL, VisualStyle.fromId("glass"))
        assertEquals(VisualStyle.ORIGINAL, VisualStyle.fromId("facet"))
        assertEquals(VisualStyle.ORIGINAL, VisualStyle.fromId("frost"))
        assertEquals(VisualStyle.NEON, VisualStyle.fromId("neon"))
    }
    @Test fun offeredStylesContainOnlyDefaultAndNeon() {
        assertEquals(listOf(VisualStyle.ORIGINAL, VisualStyle.NEON), VisualStyle.offered)
        VisualStyle.offered.forEach { assertEquals(it, VisualStyle.forKeyboard(it)) }
    }
}
