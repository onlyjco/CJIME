package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidateLongSentenceAndPagingTest {

    @Test
    fun candidateTwoLineHeightPreservesCompactTopLineRowHeight() {
        assertEquals(40.dp, candidateTwoLineHeight(44.dp))
        assertEquals(32.dp, candidateTwoLineHeight(32.dp))
        assertEquals(30.dp, candidateTwoLineHeight(30.dp))
    }

    @Test
    fun topLineModeDefaultFontSizesKeepValidTwoLineRange() {
        val compactRow = candidateTwoLineHeight(32.dp).value
        for (fontSp in listOf(18f, 19f, 20f, 22f)) {
            val (maxSp, minSp) = candidateTwoLineFontRange(fontSp, compactRow, fontScale = 1.0f)
            assertTrue("fontSp=$fontSp should enter two-line range: $maxSp >= $minSp", maxSp >= minSp)
            assertTrue("fontSp=$fontSp minSp should stay readable: $minSp", minSp >= 9.5f)
            assertTrue("fontSp=$fontSp two-line height fits 28dp content", maxSp * 2f * 1.12f <= 28.05f)
        }
        val (scaledMax, scaledMin) = candidateTwoLineFontRange(19f, compactRow, fontScale = 1.15f)
        assertTrue("scaled fontScale keeps valid range: $scaledMax >= $scaledMin", scaledMax >= scaledMin)
    }

    @Test
    fun pageDownAlignsBottomClippedRowToTopOfNextPage() {
        val rows = listOf(
            CandidatePageVisibleRow(index = 0, offset = 0, size = 40),
            CandidatePageVisibleRow(index = 1, offset = 40, size = 40),
            CandidatePageVisibleRow(index = 2, offset = 80, size = 40),
            CandidatePageVisibleRow(index = 3, offset = 120, size = 40),
            CandidatePageVisibleRow(index = 4, offset = 160, size = 40),
            CandidatePageVisibleRow(index = 5, offset = 200, size = 40), // bottom clipped at 220
        )
        val target = computeCandidatePageScrollTarget(
            direction = 1,
            visibleRows = rows,
            totalItemCount = 30,
            viewportTopPx = 0,
            viewportBottomPx = 220,
        )
        assertEquals(CandidatePageScrollTarget.ToItem(5), target)
    }

    @Test
    fun pageDownMovesToNextRowWhenBottomFitsExactly() {
        val rows = listOf(
            CandidatePageVisibleRow(index = 0, offset = 0, size = 40),
            CandidatePageVisibleRow(index = 1, offset = 40, size = 40),
            CandidatePageVisibleRow(index = 2, offset = 80, size = 40),
        )
        val target = computeCandidatePageScrollTarget(
            direction = 1,
            visibleRows = rows,
            totalItemCount = 20,
            viewportTopPx = 0,
            viewportBottomPx = 120,
        )
        assertEquals(CandidatePageScrollTarget.ToItem(3), target)
    }

    @Test
    fun pageDownAdvancesByPixelsForSingleOversizedLongSentence() {
        val rows = listOf(
            CandidatePageVisibleRow(index = 0, offset = 0, size = 500),
        )
        val target = computeCandidatePageScrollTarget(
            direction = 1,
            visibleRows = rows,
            totalItemCount = 10,
            viewportTopPx = 0,
            viewportBottomPx = 200,
        )
        assertEquals(CandidatePageScrollTarget.ByPixels(170f), target)
    }

    @Test
    fun pageUpReturnsToAlignedPreviousPageAndKeepsTopClippedRowVisible() {
        val alignedPage2 = listOf(
            CandidatePageVisibleRow(index = 5, offset = 0, size = 40),
            CandidatePageVisibleRow(index = 6, offset = 40, size = 40),
            CandidatePageVisibleRow(index = 7, offset = 80, size = 40),
            CandidatePageVisibleRow(index = 8, offset = 120, size = 40),
            CandidatePageVisibleRow(index = 9, offset = 160, size = 40),
            CandidatePageVisibleRow(index = 10, offset = 200, size = 40),
        )
        assertEquals(
            CandidatePageScrollTarget.ToItem(0),
            computeCandidatePageScrollTarget(-1, alignedPage2, 30, 0, 220),
        )

        val topClippedRows = listOf(
            CandidatePageVisibleRow(index = 7, offset = -20, size = 40), // top clipped
            CandidatePageVisibleRow(index = 8, offset = 20, size = 40),
            CandidatePageVisibleRow(index = 9, offset = 60, size = 40),
            CandidatePageVisibleRow(index = 10, offset = 100, size = 40),
            CandidatePageVisibleRow(index = 11, offset = 140, size = 40),
            CandidatePageVisibleRow(index = 12, offset = 180, size = 40),
        )
        assertEquals(
            CandidatePageScrollTarget.ToItem(3),
            computeCandidatePageScrollTarget(-1, topClippedRows, 30, 0, 220),
        )
    }

    @Test
    fun wrappedLongCandidateRowOnlyFlagsOversizedSingleEntryRows() {
        val shortRow = listOf(CandidateEntry("这盒", globalIndex = 0), CandidateEntry("深广", globalIndex = 1))
        val singleShortRow = listOf(CandidateEntry("大厂聚的时候", globalIndex = 0))
        val longRow = listOf(CandidateEntry("大厂聚的时候字号会逐渐缩小甚至变成两行然后继续输入", globalIndex = 0))
        assertFalse(isWrappedLongCandidateRow(shortRow, showComments = false, rowWidthUnits = 11f))
        assertFalse(isWrappedLongCandidateRow(singleShortRow, showComments = false, rowWidthUnits = 11f))
        assertTrue(isWrappedLongCandidateRow(longRow, showComments = false, rowWidthUnits = 11f))
    }
}
