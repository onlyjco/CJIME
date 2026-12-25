package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.*
import org.junit.Test

class SymbolGridGeometryTest {
    @Test fun tabletUsesAvailableHeightInsteadOfFifteenTinySquares() {
        val grid = symbolGridGeometry(760f, 240f)
        assertEquals(9, grid.columns)
        assertEquals(80f, grid.rowHeightDp, 0f)
        assertEquals(240f, grid.rowHeightDp * 3f, 0f)
        // The 32 common symbols occupy the viewport and continue below it.
        assertTrue(kotlin.math.ceil(32f / grid.columns) * grid.rowHeightDp >= 240f)
    }
    @Test fun wideAndNarrowViewportsRetainUsableKeysAndScrollWhenNecessary() {
        for (width in listOf(180f, 360f, 760f, 1400f)) for (height in listOf(60f, 180f, 288f, 480f)) {
            val grid = symbolGridGeometry(width, height)
            assertTrue(grid.columns in 4..12)
            assertTrue(grid.rowHeightDp in 40f..96f)
            assertTrue(width / grid.columns >= 40f)
        }
    }
    @Test fun portraitAndLandscapeUseIdenticalRulesForIdenticalPanelBounds() {
        assertTrue(symbolGridGeometry(700f, 240f).columns < symbolGridGeometry(700f, 120f).columns)
        assertTrue(symbolGridGeometry(700f, 240f).rowHeightDp > symbolGridGeometry(700f, 120f).rowHeightDp)
    }

    @Test fun emojiFitsWholeRowsInMinimumViewportAndShowsMoreOnLargerPanels() {
        for (height in listOf(84f, 104f, 128f, 148f, 220f, 400f)) {
            val grid = emojiGridGeometry(372f, height)
            val rows = ((height + 2f) / (grid.rowHeightDp + 2f)).toInt()
            assertTrue(grid.columns >= 8)
            assertTrue("Readable cells at height $height", grid.rowHeightDp in 40f..52f)
            assertEquals("No clipped last row at height $height", height,
                rows * grid.rowHeightDp + (rows - 1) * 2f, .01f)
        }
        assertTrue(emojiGridGeometry(760f, 148f).columns > emojiGridGeometry(372f, 148f).columns)
    }

    @Test fun emojiGridKeepsFixedColumnsAndSpacingWhileIconFontScales() {
        val compact = emojiGridGeometry(372f, 180f, sizeScale = 0.75f)
        val normal = emojiGridGeometry(372f, 180f, sizeScale = 1.0f)
        val large = emojiGridGeometry(372f, 180f, sizeScale = 1.45f)
        assertEquals(normal.columns, compact.columns)
        assertEquals(normal.columns, large.columns)
        assertEquals(normal.rowHeightDp, compact.rowHeightDp, 0.001f)
        assertEquals(normal.rowHeightDp, large.rowHeightDp, 0.001f)

        val smallIcon = emojiIconFontSp(normal.rowHeightDp, 0.75f, cellWidthDp = 44f)
        val normalIcon = emojiIconFontSp(normal.rowHeightDp, 1.0f, cellWidthDp = 44f)
        val largeIcon = emojiIconFontSp(normal.rowHeightDp, 1.5f, cellWidthDp = 44f)
        val fillIcon = emojiIconFontSp(normal.rowHeightDp, 2.2f, cellWidthDp = 44f)
        assertTrue(smallIcon < normalIcon)
        assertTrue(normalIcon < largeIcon)
        assertTrue(largeIcon < fillIcon)
        assertTrue("Max scale fills cell cleanly", fillIcon >= minOf(normal.rowHeightDp, 44f) * 0.70f)
        assertTrue("Max icon stays within safe emoji advance bounds", fillIcon <= minOf(normal.rowHeightDp, 44f) * 0.76f)
    }

    @Test fun symbolCategorySurfaceUsesGradientAverageInsteadOfPureBlackFallback() {
        val gradient = com.kingzcheung.xime.settings.BackgroundConfig(
            type = "gradient",
            angle = 135,
            colors = listOf(0xEBF1F6L, 0xF5EFF2L, 0xE6F2F2L),
            colorsDark = listOf(0x1F2229L, 0x2B2628L, 0x1B2626L),
        )
        val resolved = resolveSymbolCategorySurface(
            backgroundColor = androidx.compose.ui.graphics.Color.Black,
            themeBackground = gradient,
            isDark = true,
        )
        assertTrue("Resolved dark gradient surface should not be pure black", resolved.red > 0.1f && resolved.green > 0.1f && resolved.blue > 0.1f)
        // Non-gradient pure black theme stays pure black as designed.
        assertEquals(
            androidx.compose.ui.graphics.Color.Black,
            resolveSymbolCategorySurface(androidx.compose.ui.graphics.Color.Black, themeBackground = null, isDark = true),
        )
    }
}
