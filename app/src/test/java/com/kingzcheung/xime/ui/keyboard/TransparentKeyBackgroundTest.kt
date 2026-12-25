package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.kingzcheung.xime.settings.FrostedGlassConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransparentKeyBackgroundTest {

    @Test fun opaqueKeyBackgroundUsesSurfaceLuminanceDirectly() {
        val lightKey = Color(0xFFF5F5F7)
        val darkKey = Color(0xFF2C2C2E)
        assertFalse(isDarkKeyBackground(lightKey, textColor = Color(0xFF1F1F1F)))
        assertTrue(isDarkKeyBackground(darkKey, textColor = Color(0xFFF2F2F7)))
        // Even if custom skin sets unusual text contrast on an opaque cap, alpha >= 0.5f trusts actual cap luminance.
        assertFalse(isDarkKeyBackground(Color.White.copy(alpha = 0.85f), textColor = Color.White))
        assertTrue(isDarkKeyBackground(Color.Black.copy(alpha = 0.85f), textColor = Color.Black))
        assertTrue(isDarkKeyBackground(Color(0xFF2B2D30), textColor = Color(0xFF1A56DB)))
    }

    @Test fun transparentKeyCapInfersDarknessFromTextLuminanceAndSelectsMatchingHighlightFill() {
        val accent = Color(0xFF3079F6)
        // Color.Transparent and Color.Unspecified both have alpha == 0f (and Transparent.luminance() == 0f);
        // a naive luminance() < 0.5f check misclassifies light borderless skins as dark.
        val lightSkinDarkText = Color(0xFF20242C)
        val darkSkinLightText = Color(0xFFF2F2F7)

        val isDarkOnLightTransparent = isDarkKeyBackground(Color.Transparent, lightSkinDarkText)
        val isDarkOnDarkTransparent = isDarkKeyBackground(Color.Transparent, darkSkinLightText)
        assertFalse(isDarkOnLightTransparent)
        assertTrue(isDarkOnDarkTransparent)
        assertFalse(isDarkKeyBackground(Color.Unspecified, lightSkinDarkText))
        assertTrue(isDarkKeyBackground(Color.Unspecified, darkSkinLightText))

        val lightHighlight = candidateHighlightFill(accent, isDarkOnLightTransparent)
        val darkHighlight = candidateHighlightFill(accent, isDarkOnDarkTransparent)
        assertEquals(accent.copy(alpha = 0.2f), lightHighlight)
        assertEquals(lerp(accent, Color.White, 0.45f).copy(alpha = 0.28f), darkHighlight)
        assertNotEquals(lightHighlight, darkHighlight)
    }

    @Test fun alphaHalfThresholdSwitchesCleanlyBetweenTextFallbackAndBackgroundLuminance() {
        // Below 0.5f alpha: background is too translucent, infer from textColor.luminance() > 0.5f.
        assertFalse(isDarkKeyBackground(Color.Black.copy(alpha = 0.49f), textColor = Color(0xFF222222)))
        assertTrue(isDarkKeyBackground(Color.White.copy(alpha = 0.49f), textColor = Color(0xFFEEEEEE)))

        // At 0.50f alpha (inclusive): key fill is substantial enough, judge by keyBackground.luminance() < 0.5f.
        assertTrue(isDarkKeyBackground(Color.Black.copy(alpha = 0.50f), textColor = Color(0xFF222222)))
        assertFalse(isDarkKeyBackground(Color.White.copy(alpha = 0.50f), textColor = Color(0xFFEEEEEE)))
    }

    @Test fun frostedGlassKeyCapsAlignWithThemePolarityAcrossLowAndHighKeyOpacity() {
        val lowOpacityGlass = FrostedGlassConfig(enabled = true, keyOpacity = 0.22f)
        val highOpacityGlass = FrostedGlassConfig(enabled = true, keyOpacity = 0.80f)

        val lightText = Color(0xFF20242C)
        val lightFrostedLow = frostedKeyColor(Color.White, lightText, lowOpacityGlass)
        val lightFrostedHigh = frostedKeyColor(Color.White, lightText, highOpacityGlass)
        assertFalse(isDarkKeyBackground(lightFrostedLow, lightText))
        assertFalse(isDarkKeyBackground(lightFrostedHigh, lightText))

        val darkText = Color.White
        val darkFrostedLow = frostedKeyColor(Color(0xFF2C2C2E), darkText, lowOpacityGlass)
        val darkFrostedHigh = frostedKeyColor(Color(0xFF2C2C2E), darkText, highOpacityGlass)
        assertTrue(isDarkKeyBackground(darkFrostedLow, darkText))
        assertTrue(isDarkKeyBackground(darkFrostedHigh, darkText))
    }
}
