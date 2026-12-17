package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.service.HardwareCursorAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareBarSteadyTest {
    @Test fun fitRowSynchronouslyComputesTightWidthWithoutMaxWidthFlash() {
        // 10 items each 60px text + 16px pad = 76px, spacing 16px, chrome 80px, maxWidth 560px:
        // item 1: 80+76 = 156; 2: 248; 3: 340; 4: 432; 5: 524; 6: 616 > 560 -> fit=5, tightWidth=524 (never flashes 560!)
        val fit = fitHardwareCandidateRow(
            itemTextWidthsPx = List(10) { 60 },
            maxCardWidthPx = 560,
            minCardWidthPx = 64,
            itemHorizontalPaddingPx = 16,
            itemSpacingPx = 16,
            chromeWidthPx = 80,
        )
        assertEquals(5, fit.fitCount)
        assertEquals(524, fit.tightWidthPx)

        // Short list (2 items) fits tightly with exact width.
        val shortFit = fitHardwareCandidateRow(
            itemTextWidthsPx = listOf(40, 50),
            maxCardWidthPx = 560,
            minCardWidthPx = 64,
            itemHorizontalPaddingPx = 16,
            itemSpacingPx = 16,
            chromeWidthPx = 80,
        )
        assertEquals(2, shortFit.fitCount)
        assertEquals(80 + 56 + 16 + 66, shortFit.tightWidthPx)
    }

    @Test fun steadyAnchorLocksHorizontalStartWhileFollowingVerticalLine() {
        val start = HardwareCursorAnchor(100f, 200f, 102f, 230f)
        val nextKey = HardwareCursorAnchor(140f, 200f, 142f, 230f)
        val wrapped = HardwareCursorAnchor(40f, 260f, 42f, 290f)
        assertEquals(HardwareCursorAnchor(100f, 200f, 102f, 230f), hardwareSteadyAnchor(nextKey, start))
        assertEquals(HardwareCursorAnchor(100f, 260f, 102f, 290f), hardwareSteadyAnchor(wrapped, start))
        // 瞬时上报 null 光标时沿用已锁定的起始锚点，防止候选条掉到屏幕底部。
        assertEquals(start, hardwareSteadyAnchor(null, start))
    }

    @Test fun steadyPlacementKeepsPreviousPositionAcrossSmallLineJitter() {
        val line1 = HardwareCandidateExclusion(0, 300, 1000, 340)
        val first = steadyHardwarePlacement(
            preferred = HardwareCandidatePosition(100, 348),
            previous = null,
            line = line1,
            viewWidth = 1000,
            viewHeight = 800,
            cardWidth = 300,
            cardHeight = 60,
            marginPx = 8,
            minGapPx = 4,
        )
        val line2 = HardwareCandidateExclusion(0, 302, 1000, 342)
        val second = steadyHardwarePlacement(
            preferred = HardwareCandidatePosition(100, 230),
            previous = first,
            line = line2,
            viewWidth = 1000,
            viewHeight = 800,
            cardWidth = 340,
            cardHeight = 60,
            marginPx = 8,
            minGapPx = 4,
        )
        assertEquals(first.position, second.position)
    }

    @Test fun steadyPlacementReturnsBelowCaretWhenPreferredMovesBackBelow() {
        val line = HardwareCandidateExclusion(0, 300, 1000, 340)
        val above = steadyHardwarePlacement(
            preferred = HardwareCandidatePosition(100, 232),
            previous = null,
            line = line,
            viewWidth = 1000,
            viewHeight = 800,
            cardWidth = 280,
            cardHeight = 60,
            marginPx = 8,
            minGapPx = 4,
        )
        assertTrue(above.position.y + 60 <= line.top)

        val returned = steadyHardwarePlacement(
            preferred = HardwareCandidatePosition(100, 348),
            previous = above,
            line = line,
            viewWidth = 1000,
            viewHeight = 800,
            cardWidth = 280,
            cardHeight = 60,
            marginPx = 8,
            minGapPx = 4,
        )
        assertEquals(HardwareCandidatePosition(100, 348), returned.position)
    }
}
