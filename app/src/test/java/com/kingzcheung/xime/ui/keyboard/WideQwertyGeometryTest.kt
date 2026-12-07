package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.*
import org.junit.Test

class WideQwertyGeometryTest {
    private val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").map { it.map(Char::toString) }
    private val target = CALIBRATED_QWERTY_REFERENCE_CELL_DP

    @Test fun standardFrameAlwaysPreservesEqualCellWidthsAndSymmetricMargins() {
        for (cell in listOf(20f, 26.4f, 34.4f, 56f, 68.8f, target, 150f)) {
            val geometry = standardLetterRowGeometry(rows, cell, false, false)!!
            assertEquals(0.5f * cell, geometry.middleRowInsetDp, 0.001f)
            assertEquals(0.5f * cell, geometry.middleRowEndInsetDp, 0.001f)
            assertEquals(1.5f, geometry.outerKeyWeight, 0.001f)
            assertEquals(1.5f, geometry.deleteKeyWeight, 0.001f)
            assertEquals(cell, (10f * cell - geometry.middleRowInsetDp - geometry.middleRowEndInsetDp) / 9f, 0.001f)
            assertEquals(cell, 10f * cell / (geometry.outerKeyWeight + 7 + geometry.deleteKeyWeight), 0.001f)
        }
        val reversed = rows.map { it.reversed() }
        assertEquals(standardLetterRowGeometry(rows, 150f, false, false),
            standardLetterRowGeometry(reversed, 150f, false, false))
        assertEquals(standardLetterRowGeometry(rows, target, false, false),
            standardLetterRowGeometry(rows, target, true, false))
        assertNull(standardLetterRowGeometry(rows, target, false, true))
    }

    @Test fun aDensityChangeKeepsTheSamePhysicalRowOffsets() {
        val physical = 15f
        var last: Pair<Float, Float>? = null
        for (density in listOf(1f, 1.875f, 3f)) {
            val metrics = KeyboardPhysicalMetrics.from(density, 266.471f)!!
            val cell = metrics.dpFromMillimeters(physical.toDouble())
            val geometry = standardLetterRowGeometry(rows, cell, false, false)!!
            val values = metrics.millimetersFromDp(geometry.middleRowInsetDp) to
                metrics.millimetersFromDp(geometry.outerKeyWeight * cell)
            last?.let { assertEquals(it.first, values.first, .001f); assertEquals(it.second, values.second, .001f) }
            last = values
        }
    }
}
