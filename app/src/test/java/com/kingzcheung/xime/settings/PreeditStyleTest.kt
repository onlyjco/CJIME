package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 拼音位置（11-19）：没设过的照原来浮在键盘上方；老开关「拼音放在键盘内」亲手开过的照旧；纠错读音默认照旧在候选旁。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class PreeditStyleTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val prefs get() = SettingsPreferences.getPrefsPublic(app)

    @Before fun clear() { prefs.edit().clear().commit() }

    @Test fun unsetKeepsTheFloatingBubble() {
        assertEquals(SettingsPreferences.PREEDIT_STYLE_BUBBLE, SettingsPreferences.preeditStyle(app))
        assertTrue("拼音编辑栏本身默认照旧打开", SettingsPreferences.showPreeditPreview(app))
    }

    @Test fun chosenStylePersistsAndRejectsInvalidValues() {
        SettingsPreferences.setPreeditStyle(app, SettingsPreferences.PREEDIT_STYLE_LINE)
        assertEquals(SettingsPreferences.PREEDIT_STYLE_LINE, SettingsPreferences.preeditStyle(app))
        SettingsPreferences.setPreeditStyle(app, "nonsense")
        assertEquals(SettingsPreferences.PREEDIT_STYLE_LINE, SettingsPreferences.preeditStyle(app))
    }

    @Test fun resolveTable() {
        assertEquals(SettingsPreferences.PREEDIT_STYLE_BUBBLE, SettingsPreferences.resolvePreeditStyle(null))
        assertEquals(SettingsPreferences.PREEDIT_STYLE_DOCKED, SettingsPreferences.resolvePreeditStyle(SettingsPreferences.PREEDIT_STYLE_LEFT))
        assertEquals(SettingsPreferences.PREEDIT_STYLE_DOCKED, SettingsPreferences.resolvePreeditStyle(SettingsPreferences.PREEDIT_STYLE_DOCKED))
        assertEquals(SettingsPreferences.PREEDIT_STYLE_BUBBLE, SettingsPreferences.resolvePreeditStyle("bubble"))
        assertEquals(SettingsPreferences.PREEDIT_STYLE_BUBBLE, SettingsPreferences.resolvePreeditStyle("x"))
        assertEquals(SettingsPreferences.PREEDIT_STYLE_LINE, SettingsPreferences.resolvePreeditStyle("line"))
    }

    @Test fun correctionMarksBesideCandidatesDefaultOnSavedKept() {
        assertTrue(SettingsPreferences.showCorrectionMarks(app))
        SettingsPreferences.setShowCorrectionMarks(app, false)
        assertFalse(SettingsPreferences.showCorrectionMarks(app))
    }
}
