package com.kingzcheung.xime.ui.settings

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.StudioPaletteOverride
import com.kingzcheung.xime.settings.StudioPreeditStyleConfig
import com.kingzcheung.xime.ui.theme.TransparentGlassTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PreeditPreviewStyleTest {

    @Test fun dockedPreeditInheritsGradientKeyboardBackgroundOnlyWithoutCustomPaletteOverrides() {
        val gradientScheme = TransparentGlassTheme.create()

        // No custom palette or preedit bg override: docked preview inherits keyboard gradient/image background.
        val inherited = resolvePreeditPreviewStyle(
            preeditStyle = SettingsPreferences.PREEDIT_STYLE_DOCKED,
            scheme = gradientScheme,
            isDark = true,
            customStyle = KeyCustomStyleConfig(),
        )
        assertTrue(inherited.isDocked)
        assertTrue(inherited.inheritKeyboardBg)
        assertTrue(inherited.inheritKeyboardBgImage)
        assertEquals(28.dp, inherited.heightDp)
        assertEquals(0.dp, inherited.cornerRadiusDp)

        // V2.6 regression: overriding keyboardBgArgb (when customStyle.enabled) must disable inheritKeyboardBg and use custom keyboard color.
        val customKbColor = Color(0xFF1E2430)
        val disabledCustom = resolvePreeditPreviewStyle(
            preeditStyle = SettingsPreferences.PREEDIT_STYLE_DOCKED,
            scheme = gradientScheme,
            isDark = true,
            customStyle = KeyCustomStyleConfig(
                enabled = false,
                darkPalette = StudioPaletteOverride(keyboardBgArgb = customKbColor.toArgb()),
            ),
        )
        assertTrue(disabledCustom.inheritKeyboardBg)

        val withKbOverride = resolvePreeditPreviewStyle(
            preeditStyle = SettingsPreferences.PREEDIT_STYLE_DOCKED,
            scheme = gradientScheme,
            isDark = true,
            customStyle = KeyCustomStyleConfig(
                enabled = true,
                darkPalette = StudioPaletteOverride(keyboardBgArgb = customKbColor.toArgb()),
            ),
        )
        assertFalse(withKbOverride.inheritKeyboardBg)
        assertFalse(withKbOverride.inheritKeyboardBgImage)
        assertEquals(customKbColor, withKbOverride.defaultBgColor)
        assertEquals(customKbColor, withKbOverride.bgColor)

        // Overriding candidateBarBgArgb takes precedence over keyboardBgArgb and disables inheritKeyboardBg.
        val customCandColor = Color(0xFF2B3548)
        val withCandOverride = resolvePreeditPreviewStyle(
            preeditStyle = SettingsPreferences.PREEDIT_STYLE_DOCKED,
            scheme = gradientScheme,
            isDark = true,
            customStyle = KeyCustomStyleConfig(
                enabled = true,
                darkPalette = StudioPaletteOverride(
                    keyboardBgArgb = customKbColor.toArgb(),
                    candidateBarBgArgb = customCandColor.toArgb(),
                ),
            ),
        )
        assertFalse(withCandOverride.inheritKeyboardBg)
        assertEquals(customCandColor, withCandOverride.defaultBgColor)
        assertEquals(customCandColor, withCandOverride.bgColor)
    }

    @Test fun inlineLineAndFloatingBubbleEnforceTheirRespectiveVisualContracts() {
        val scheme = TransparentGlassTheme.create()
        val configured = KeyCustomStyleConfig(
            enabled = true,
            dockedPreedit = StudioPreeditStyleConfig(
                bgImageLightFile = "preedit_bg.png",
                borderWidthDp = 2f,
                textWeight = 700,
                fontFile = "custom.ttf",
            ),
            floatingPreedit = StudioPreeditStyleConfig(
                cornerRadiusDp = 12f,
                bgAlpha = 0.65f,
            ),
        )

        // Inline minimal line ignores docked bg image, border, weight and custom font file.
        val inlineLine = resolvePreeditPreviewStyle(
            preeditStyle = SettingsPreferences.PREEDIT_STYLE_LINE,
            scheme = scheme,
            isDark = false,
            customStyle = configured,
        )
        assertTrue(inlineLine.isInlineLine)
        assertFalse(inlineLine.isDocked)
        assertFalse(inlineLine.inheritKeyboardBg)
        assertEquals(Color.Transparent, inlineLine.bgColor)
        assertEquals(0.dp, inlineLine.borderWidthDp)
        assertEquals(FontWeight.Normal, inlineLine.fontWeight)
        assertNull(inlineLine.fontFile)
        assertNull(inlineLine.bgImageFile)

        // Floating bubble uses rounded corners, default floating backdrop colors, and configured alpha.
        val floatingDark = resolvePreeditPreviewStyle(
            preeditStyle = SettingsPreferences.PREEDIT_STYLE_BUBBLE,
            scheme = scheme,
            isDark = true,
            customStyle = configured,
        )
        assertTrue(floatingDark.isFloating)
        assertFalse(floatingDark.inheritKeyboardBg)
        assertEquals(12.dp, floatingDark.cornerRadiusDp)
        assertEquals(34.dp, floatingDark.heightDp)
        assertEquals(Color(0xFF2D2F31), floatingDark.defaultBgColor)
        assertEquals(0.65f, floatingDark.bgColor.alpha, 0.005f)
    }
}
