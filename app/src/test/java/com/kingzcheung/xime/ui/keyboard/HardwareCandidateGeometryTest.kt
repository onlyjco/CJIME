package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.service.HardwareCursorAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareCandidateGeometryTest {
    private fun position(
        anchor: HardwareCursorAnchor? = null,
        width: Int = 500,
        height: Int = 400,
        cardWidth: Int = 180,
        cardHeight: Int = 100,
        originX: Int = 0,
        originY: Int = 0,
        margin: Int = 8,
        gap: Int = 8,
        caretLine: HardwareCandidateExclusion? = null,
    ) = hardwareCandidatePosition(width, height, cardWidth, cardHeight, anchor, originX, originY, margin, gap, caretLine)

    @Test fun followsCursorBelowItsStartInHostCoordinates() {
        val anchor = HardwareCursorAnchor(350f, 270f, 350f, 290f)
        assertEquals(HardwareCandidatePosition(250, 98), position(anchor, originX = 100, originY = 200))
        assertEquals(HardwareCandidatePosition(290, 98), position(anchor.copy(left = 390f, right = 390f), originX = 100, originY = 200))
    }

    @Test fun insufficientSpaceBelowMovesCardAboveCursor() {
        val anchor = HardwareCursorAnchor(100f, 350f, 100f, 365f)
        assertEquals(HardwareCandidatePosition(100, 242), position(anchor))
    }

    @Test fun rightEdgeUsesMeasuredCardWidth() {
        val anchor = HardwareCursorAnchor(490f, 100f, 490f, 120f)
        assertEquals(HardwareCandidatePosition(372, 128), position(anchor, cardWidth = 120))
        assertEquals(HardwareCandidatePosition(192, 128), position(anchor, cardWidth = 300))
    }

    @Test fun missingAndFullyOutsideAnchorsUseStableBottomCenter() {
        val fallback = HardwareCandidatePosition(160, 292)
        val anchors = listOf(
            null,
            HardwareCursorAnchor(-280f, 50f, -260f, 70f),
            HardwareCursorAnchor(760f, 50f, 780f, 70f),
            HardwareCursorAnchor(100f, -20f, 100f, -1f),
            HardwareCursorAnchor(100f, 401f, 100f, 420f),
        )
        anchors.forEach { assertEquals("anchor $it", fallback, position(it)) }
    }

    @Test fun mildHorizontalOvershootClampsToEdgeInsteadOfDroppingToBottom() {
        // 单行长输入框横向滚出边缘时仍沿用光标行 Y，贴齐左右边界，不再掉到屏幕底部。
        assertEquals(HardwareCandidatePosition(312, 78), position(HardwareCursorAnchor(510f, 50f, 515f, 70f)))
        assertEquals(HardwareCandidatePosition(8, 78), position(HardwareCursorAnchor(-15f, 50f, -10f, 70f)))
    }

    @Test fun zeroAndPartiallyVisibleAnchorsRemainUsable() {
        assertEquals(HardwareCandidatePosition(8, 8), position(HardwareCursorAnchor(0f, 0f, 0f, 0f)))
        assertEquals(HardwareCandidatePosition(8, 28), position(HardwareCursorAnchor(-3f, 0f, 2f, 20f)))
        assertEquals(HardwareCandidatePosition(8, 292), position(HardwareCursorAnchor(0f, 400f, 0f, 400f)))
    }

    @Test fun portraitLandscapeAndSplitWindowsClampToTheirOwnViewport() {
        for ((width, height) in listOf(400 to 800, 800 to 400, 240 to 380, 380 to 240)) {
            val originX = 600
            val originY = 120
            val anchor = HardwareCursorAnchor((originX + width - 2).toFloat(),
                (originY + height - 30).toFloat(), (originX + width - 2).toFloat(), (originY + height - 10).toFloat())
            assertEquals(HardwareCandidatePosition(width - 180 - 8, height - 30 - 100 - 8),
                position(anchor, width, height, originX = originX, originY = originY))
        }
    }

    @Test fun tinyAndNotYetMeasuredWindowsDoNotProduceInvalidRanges() {
        assertEquals(HardwareCandidatePosition(0, 0), position(width = 5, height = 7, cardWidth = 20, cardHeight = 30))
        assertEquals(HardwareCandidatePosition(0, 0), position(HardwareCursorAnchor(0f, 0f, 0f, 0f), width = 0, height = 0))
        assertEquals(HardwareCandidatePosition(10, 3), position(width = 120, height = 50, cardWidth = 100, cardHeight = 44, margin = 12))
    }

    @Test fun unusableAnchorGeometryFallsBackWithoutMovingToTop() {
        val fallback = position()
        assertEquals(fallback, position(HardwareCursorAnchor(Float.NaN, 50f, 100f, 70f)))
        assertEquals(fallback, position(HardwareCursorAnchor(100f, 50f, Float.POSITIVE_INFINITY, 70f)))
        assertEquals(fallback, position(HardwareCursorAnchor(100f, 80f, 100f, 70f)))
    }

    @Test fun tallExpandedCardNearBottomFlipsAboveCaretLineCleanly() {
        val anchor = HardwareCursorAnchor(120f, 300f, 122f, 330f)
        val line = HardwareCandidateExclusion(0, 300, 500, 330)
        val result = position(anchor, width = 500, height = 400, cardWidth = 240, cardHeight = 140, caretLine = line)
        assertEquals(120, result.x)
        assertTrue("Expected expanded card above typing line, got $result", result.y + 140 <= line.top)
    }

    @Test fun fallbackCoveringTypingLineMovesAboveCaretLine() {
        val line = HardwareCandidateExclusion(0, 340, 500, 380)
        val result = position(anchor = null, width = 500, height = 400, cardWidth = 180, cardHeight = 60, caretLine = line)
        assertTrue("Expected card above typing line, got $result", result.y + 60 <= line.top)
    }
}
