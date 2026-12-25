package com.kingzcheung.xime.ui.theme

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class XimeThemeFontScaleTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun ximeThemeScalesUpToCapAndRespectsLockFontScale() {
        var passedThrough = 0f
        var capped = 0f
        var locked = 0f
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 1.15f)) {
                XimeTheme(darkTheme = false, themeId = PureBlackTheme.ID) {
                    passedThrough = LocalDensity.current.fontScale
                }
            }
            CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 1.8f)) {
                XimeTheme(darkTheme = false, themeId = PureBlackTheme.ID) {
                    capped = LocalDensity.current.fontScale
                }
                XimeTheme(darkTheme = false, themeId = PureBlackTheme.ID, lockFontScale = true) {
                    locked = LocalDensity.current.fontScale
                }
            }
        }
        rule.waitForIdle()
        assertEquals(1.15f, passedThrough, 0.001f)
        assertEquals(1.35f, capped, 0.001f)
        assertEquals(1.0f, locked, 0.001f)
    }
}
