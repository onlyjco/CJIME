package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.viewmodel.SchemaSwitchUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalSchemaSwitchesTest {

    @Test
    fun detectsTraditionalizationAndSimplificationAndCustomStateLabels() {
        val rimeIceExt = listOf(
            SchemaSwitchUiState(name = "ascii_mode", states = listOf("中", "A"), currentIndex = 0),
            SchemaSwitchUiState(name = "traditionalization", states = listOf("简", "繁"), currentIndex = 1),
        )
        val found1 = findExternalTraditionalSwitch(rimeIceExt)
        assertEquals("traditionalization", found1?.name)
        assertTrue(isExternalTraditionalSwitchActive(found1!!))

        val simpExt = listOf(
            SchemaSwitchUiState(name = "simplification", states = listOf("漢字", "汉字"), currentIndex = 0),
        )
        val found2 = findExternalTraditionalSwitch(simpExt)
        assertEquals("simplification", found2?.name)
        assertTrue(isExternalTraditionalSwitchActive(found2!!))
        assertFalse(isExternalTraditionalSwitchActive(found2.copy(currentIndex = 1)))

        val multiOptExt = listOf(
            SchemaSwitchUiState(name = "", options = listOf("zh_simp", "zh_trad"), states = listOf("简", "繁"), currentIndex = 1),
        )
        val found3 = findExternalTraditionalSwitch(multiOptExt)
        assertNotNull(found3)
        assertTrue(isExternalTraditionalSwitchActive(found3!!))
        assertFalse(isExternalTraditionalSwitchActive(found3.copy(currentIndex = 0)))

        val customLabelExt = listOf(
            SchemaSwitchUiState(name = "opencc_mode", states = listOf("简体", "正體"), currentIndex = 1),
        )
        val found4 = findExternalTraditionalSwitch(customLabelExt)
        assertEquals("opencc_mode", found4?.name)
        assertTrue(isExternalTraditionalSwitchActive(found4!!))

        val nonTrad = listOf(
            SchemaSwitchUiState(name = "ascii_mode", states = listOf("中", "英"), currentIndex = 0),
            SchemaSwitchUiState(name = "emoji", states = listOf("关", "开"), currentIndex = 0),
        )
        assertNull(findExternalTraditionalSwitch(nonTrad))
    }

    @Test
    fun liveBarLangTapClosesWhenSamePillDismissedPopup() {
        assertNull(liveBarLangTap(open = "src", key = "src", dismissedKey = null, dismissedAt = Long.MIN_VALUE, downAt = 1000L))
        assertNull(liveBarLangTap(open = null, key = "src", dismissedKey = "src", dismissedAt = 1020L, downAt = 1000L))
        assertEquals("src", liveBarLangTap(open = null, key = "src", dismissedKey = "src", dismissedAt = 1000L, downAt = 2000L))
        assertEquals("dst", liveBarLangTap(open = "src", key = "dst", dismissedKey = null, dismissedAt = Long.MIN_VALUE, downAt = 1000L))
    }
}
