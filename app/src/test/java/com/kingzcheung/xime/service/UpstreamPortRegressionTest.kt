package com.kingzcheung.xime.service

import android.view.ViewGroup
import com.kingzcheung.xime.ui.keyboard.longPressIndexByKeyWidth
import org.junit.Assert.assertEquals
import org.junit.Test

class UpstreamPortRegressionTest {
    @Test fun inlineSuggestionSideClampsAndKeepsWrapContent() {
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, fitInlineSuggestionSide(ViewGroup.LayoutParams.WRAP_CONTENT, 110, 440))
        assertEquals(110, fitInlineSuggestionSide(80, 110, 440))
        assertEquals(440, fitInlineSuggestionSide(600, 110, 440))
        assertEquals(220, fitInlineSuggestionSide(220, 110, 440))
        assertEquals(110, fitInlineSuggestionSide(150, 110, 90))
    }

    @Test fun longPressIndexByKeyWidthGuardsEmptyAndInvalidGeometry() {
        assertEquals(0, longPressIndexByKeyWidth(10f, 100f, 0))
        assertEquals(0, longPressIndexByKeyWidth(10f, 100f, 1))
        assertEquals(0, longPressIndexByKeyWidth(10f, 0f, 3))
        assertEquals(0, longPressIndexByKeyWidth(Float.NaN, 100f, 3))
        assertEquals(0, longPressIndexByKeyWidth(10f, Float.NaN, 3))
    }
}
