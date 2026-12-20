package com.kingzcheung.xime.ui.keyboard

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.KeysConfigHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class T9SplitKeyboardTest {
    @Before fun setUp() {
        KeysConfigHelper.loadConfig(ApplicationProvider.getApplicationContext<Application>())
    }

    @Test fun `edge placement keeps both halves equal symmetric and gap-accurate`() {
        val tablet = T9SplitPlacement.edges(width = 1000f, gutter = 0f, gapFraction = 0.25f)
        assertEquals(375f, tablet.half, 0.001f)
        assertEquals(0f, tablet.leftX, 0.001f)
        assertEquals(625f, tablet.rightX, 0.001f)
        assertEquals(500f, tablet.middle, 0.001f)
        assertEquals(250f, tablet.rightX - (tablet.leftX + tablet.half), 0.001f)

        val minWidth = T9SplitPlacement.edges(width = 600f, gutter = 8f, gapFraction = 0.2f)
        assertEquals(232f, minWidth.half, 0.001f)
        assertEquals(8f, minWidth.leftX, 0.001f)
        assertEquals(360f, minWidth.rightX, 0.001f)
        assertEquals(300f, minWidth.middle, 0.001f)
        assertEquals(120f, minWidth.rightX - (minWidth.leftX + minWidth.half), 0.001f)
    }

    @Test fun `invalid dimensions and gap values stay finite and non-negative`() {
        val zero = T9SplitPlacement.edges(0f, 8f, 0.25f)
        assertEquals(T9SplitPlacement(0f, 0f, 0f, 0f), zero)

        val nan = T9SplitPlacement.edges(1000f, Float.NaN, Float.NaN)
        assertEquals(500f, nan.half, 0.001f)
        assertEquals(0f, nan.leftX, 0.001f)
        assertEquals(500f, nan.rightX, 0.001f)
        assertEquals(500f, nan.middle, 0.001f)

        val clampedGap = T9SplitPlacement.edges(800f, 8f, 2f)
        assertEquals(0f, clampedGap.half, 0.001f)
        assertEquals(400f, clampedGap.middle, 0.001f)
    }

    @Test fun `command keys route to handler while digits and symbols commit directly`() {
        for (cmd in listOf("space", "enter", "clear_composition", "clear_all", "undo_clear", "symbol", "abc", "number")) {
            assertTrue("expected command: $cmd", isT9SplitCommandKey(cmd))
        }
        for (literal in listOf("0", "1", "9", ".", ":", "@", "+", "-", "://", "www.")) {
            assertFalse("expected literal commit: $literal", isT9SplitCommandKey(literal))
        }
    }

    @Test fun `splitsFullWidth enables fixed Chinese T9 and keeps floating T9 excluded`() {
        assertTrue(isT9Schema("t9_pinyin"))
        assertFalse(supportsSplitKeyboard("t9_pinyin", asciiMode = false))
        assertTrue(splitsFullWidth("t9_pinyin", asciiMode = false, floating = false))
        assertFalse(splitsFullWidth("t9_pinyin", asciiMode = false, floating = true))
        assertTrue(splitsFullWidth("t9_pinyin", asciiMode = true, floating = false))
        assertTrue(splitsFullWidth("rime_ice", asciiMode = false, floating = false))
        assertTrue(splitsFullWidth("pinyin_14jian", asciiMode = false, floating = false))
        assertFalse(splitsFullWidth("stroke", asciiMode = false, floating = false))
        assertFalse(splitsFullWidth("handwriting", asciiMode = false, floating = false))
    }
}
