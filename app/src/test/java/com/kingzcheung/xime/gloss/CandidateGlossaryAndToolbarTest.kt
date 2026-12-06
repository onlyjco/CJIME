package com.kingzcheung.xime.gloss

import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.keyboard.ToolbarButtonItem
import com.kingzcheung.xime.settings.InputProfiles
import com.kingzcheung.xime.ui.keyboard.stateLabel
import com.kingzcheung.xime.ui.settings.MenuSettingsTitles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidateGlossaryAndToolbarTest {

    @Test
    fun `chinese pinyin uses gloss while stroke and radical lookup keep native comments`() {
        val pinyin = InputProfiles.describe("rime_ice")
        val doublePinyin = InputProfiles.describe("double_pinyin_flypy")
        val stroke = InputProfiles.describe("stroke")

        assertTrue(CandidateGlossary.shouldUseChineseGloss(false, false, pinyin, "ni'hao"))
        assertTrue(CandidateGlossary.shouldUseChineseGloss(false, false, doublePinyin, "ni'hc"))

        assertFalse(CandidateGlossary.shouldUseChineseGloss(true, false, pinyin, "hello"))
        assertFalse(CandidateGlossary.shouldUseChineseGloss(false, true, pinyin, "mu'zi"))
        assertFalse(CandidateGlossary.shouldUseChineseGloss(false, false, pinyin, "〔拆字〕mu'zi"))
        assertFalse(CandidateGlossary.shouldUseChineseGloss(false, false, stroke, "hsp"))
    }

    @Test
    fun `dark mode toolbar button is an icon-state toggle without active highlight fill`() {
        assertTrue(ToolbarButton.DARK_MODE in ToolbarButton.TOGGLES)
        assertTrue(ToolbarButton.DARK_MODE in ToolbarButton.ICON_STATE_TOGGLES)
        assertTrue(ToolbarButton.DARK_MODE in ToolbarButton.DEFAULT_MENU)
        assertEquals("显示模式", MenuSettingsTitles[ToolbarButton.DARK_MODE])

        val item = ToolbarButtonItem.Builtin(ToolbarButton.DARK_MODE)
        assertEquals("浅色", item.stateLabel(active = false, darkMode = 0))
        assertEquals("深色", item.stateLabel(active = true, darkMode = 1))
        assertEquals("深浅自动", item.stateLabel(active = false, darkMode = 2))
    }
}
