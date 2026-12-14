package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.Alignment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CornerOpticalAlignmentTest {
    private val eps = 0.01f

    @Test fun detectsFullwidthCornerPunctuationOnly() {
        for (c in listOf('！', '；', '，', '、', '？', '【', '】', '《', '》', '（', '）', '“', '”')) {
            assertTrue("expected fullwidth punctuation: $c", isFullwidthCornerPunctuation(c))
        }
        for (c in listOf('!', ';', ',', '@', '#', ')', 'q', '1', '中', '字')) {
            assertFalse("expected non-fullwidth punctuation: $c", isFullwidthCornerPunctuation(c))
        }
    }

    @Test fun rightAlignedFullwidthExclamationShiftsRightToMatchHalfwidthEdge() {
        // 模拟中文字体全角「！」：字框 30px，笔画偏左在 [4, 10]，右侧多出 16px 空白。
        val shift = cornerOpticalHorizontalShiftPx(30f, inkLeftPx = 4f, inkRightPx = 10f, align = Alignment.End)
        assertEquals(16f, shift, eps)
        // 靠左对齐时「！」本就贴左，不应右移；居中对齐时只移一半。
        assertEquals(0f, cornerOpticalHorizontalShiftPx(30f, 4f, 10f, Alignment.Start), eps)
        assertEquals(8f, cornerOpticalHorizontalShiftPx(30f, 4f, 10f, Alignment.CenterHorizontally), eps)
    }

    @Test fun leftAlignedFullwidthOpeningBracketShiftsLeft() {
        // 模拟全角左括号「【」：字框 30px，笔画偏右在 [16, 27]，左侧多出 13px 空白。
        val shift = cornerOpticalHorizontalShiftPx(30f, inkLeftPx = 16f, inkRightPx = 27f, align = Alignment.Start)
        assertEquals(-13f, shift, eps)
        assertEquals(0f, cornerOpticalHorizontalShiftPx(30f, 16f, 27f, Alignment.End), eps)
        assertEquals(-6.5f, cornerOpticalHorizontalShiftPx(30f, 16f, 27f, Alignment.CenterHorizontally), eps)
    }

    @Test fun balancedGlyphDoesNotShift() {
        assertEquals(0f, cornerOpticalHorizontalShiftPx(20f, 3f, 17f, Alignment.End), eps)
        assertEquals(0f, cornerOpticalHorizontalShiftPx(20f, 3f, 17f, Alignment.Start), eps)
        assertEquals(0f, cornerOpticalHorizontalShiftPx(20f, 3f, 17f, Alignment.CenterHorizontally), eps)
    }
}
