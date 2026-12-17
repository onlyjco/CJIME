package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpandedRailAndZhuyinLayoutTest {

    @Test
    fun `expanded candidate rails stay compact on phone and aligned on t9`() {
        val (phoneLeft, phoneRight) = expandedCandidateRailWidths(
            maxWidth = 390.dp,
            t9 = false,
            qwerty = null,
            alignWithNumberGrid = true,
            fallbackLeft = 40.dp,
            fallbackRight = 46.dp,
        )
        assertTrue("Phone left rail should stay within 46..56dp", phoneLeft in 46.dp..56.dp)
        assertTrue("Phone right rail should stay within 50..62dp", phoneRight in 50.dp..62.dp)
        assertTrue("Center area should get over 70% width", (390.dp - phoneLeft - phoneRight) > 270.dp)

        val (t9Left, t9Right) = expandedCandidateRailWidths(
            maxWidth = 360.dp,
            t9 = true,
            qwerty = null,
            alignWithNumberGrid = true,
            fallbackLeft = 40.dp,
            fallbackRight = 46.dp,
        )
        assertEquals(57.6f, t9Left.value, 0.1f)
        assertEquals(57.6f, t9Right.value, 0.1f)

        val (tabletT9Left, tabletT9Right) = expandedCandidateRailWidths(
            maxWidth = 800.dp,
            t9 = true,
            qwerty = null,
            alignWithNumberGrid = true,
            fallbackLeft = 40.dp,
            fallbackRight = 46.dp,
        )
        assertEquals(64f, tabletT9Left.value, 0.1f)
        assertEquals(64f, tabletT9Right.value, 0.1f)
    }

    @Test
    fun `zhuyin defaults to straight 10-column on phones and staggers on toggle or full-size width`() {
        assertFalse(resolveZhuyinStaggered(preferenceEnabled = false, keyboardWidthDp = 390f))
        assertTrue(resolveZhuyinStaggered(preferenceEnabled = true, keyboardWidthDp = 390f))
        assertTrue(resolveZhuyinStaggered(preferenceEnabled = false, keyboardWidthDp = 600f))
        assertTrue(resolveZhuyinStaggered(preferenceEnabled = false, keyboardWidthDp = 820f))

        val staggered = listOf(
            listOf("ㄅ", "ㄉ", "ˇ", "ˋ", "ㄓ", "ˊ", "˙", "ㄚ", "ㄞ", "ㄢ", "ㄦ"),
            listOf("ㄆ", "ㄊ", "ㄍ", "ㄐ", "ㄔ", "ㄗ", "ㄧ", "ㄛ", "ㄟ", "ㄣ"),
            listOf("ㄇ", "ㄋ", "ㄎ", "ㄑ", "ㄕ", "ㄘ", "ㄨ", "ㄜ", "ㄠ", "ㄤ"),
            listOf("ㄈ", "ㄌ", "ㄏ", "ㄒ", "ㄖ", "ㄙ", "ㄩ", "ㄝ", "ㄡ", "ㄥ"),
        )
        val straight = zhuyinStraightRows(staggered)
        assertEquals(4, straight.size)
        assertTrue(straight.all { it.size == 10 })
        assertFalse("ㄦ" in straight[0])
        assertEquals("ㄢ", straight[0].last())
    }
}
