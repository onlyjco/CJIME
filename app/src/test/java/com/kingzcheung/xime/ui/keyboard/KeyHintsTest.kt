package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyHintsTest {
    @Test fun hintsHideOnlyOnPhysicallyTinyKeys() {
        // 6.3 dp/mm ≈ 160dpi 的名义值；普通手机键帽约 32dp，仍显示提示。
        assertTrue(showKeyHints(32f, 48f, 6.3f))
        // 缩小的悬浮键盘，短边约 3.6mm：只留主字符。
        assertFalse(showKeyHints(23f, 40f, 6.3f))
        // 读不到物理尺寸时不隐藏。
        assertTrue(showKeyHints(10f, 10f, null))
    }

    @Test fun loweredResolutionDoesNotHideLetterHints() {
        // #172 荣耀 V20：面板 1080 宽、约 403dpi，「智能分辨率」调到 720p 后 density 2.0，xdpi 仍报 403。
        val raw = 403f / 25.4f / 2.0f
        // 字母键帽短边约 30dp：直接按 xdpi 算只有 3.8mm，角标被藏
        assertFalse(showKeyHints(30f, 48f, raw))
        // 按 720/1080 折回后约 5.7mm，角标照常显示
        assertTrue(showKeyHints(30f, 48f, raw * resolutionOverrideScale(720, 1080)))
        // 分辨率没调低、或只差一点（取整误差）时不改
        assertEquals(1f, resolutionOverrideScale(1080, 1080), 0f)
        assertEquals(1f, resolutionOverrideScale(1070, 1080), 0f)
        assertEquals(1f, resolutionOverrideScale(0, 1080), 0f)
    }

    @Test fun hintTextIsSmallerAndGrowsLessOnLargeScreens() {
        assertEquals(9f, swipeHintFontSp(10f, 1f), 0.001f)
        // 平板最大约 13sp（旧版到 17sp）。
        assertEquals(13.05f, swipeHintFontSp(10f, 3f), 0.01f)
    }

    @Test fun defaultCornerHintScalesProportionallyWithShortKeysAndSmallMainLabels() {
        // 正常手机高度与默认 18sp 主字保持原 9sp。
        assertEquals(9f, resolvedSwipeHintFontSp(10f, 1f, 18f, 46f, 1f, null), 0.01f)
        // 5 排矮键帽（32dp）下，默认角标自动按高度比例收敛。
        val shortHint = resolvedSwipeHintFontSp(10f, 1f, 18f, 32f, 1f, null)
        assertTrue("expected < 7.5sp on 32dp key, got $shortHint", shortHint in 6.5f..7.5f)
        // 主字调小时，默认角标跟随主字按比例缩小但不低于 6.5sp 保底。
        assertEquals(6.75f, resolvedSwipeHintFontSp(10f, 1f, 13.5f, 46f, 1f, null), 0.01f)
        assertEquals(6.5f, resolvedSwipeHintFontSp(10f, 1f, 10f, 30f, 1f, null), 0.01f)
        // 用户手动调过角标字号时，尊重用户设定；图标尺寸同步放开下限至 7.5dp。
        assertEquals(6.3f, resolvedSwipeHintFontSp(10f, 1f, 18f, 46f, 1f, 0.7f), 0.01f)
        assertEquals(12.6f, resolvedSwipeHintFontSp(10f, 1f, 18f, 32f, 1f, 1.4f), 0.01f)
        assertEquals(7.56f, cornerActionIconSizeDp(6.3f), 0.01f)
        assertEquals(7.5f, cornerActionIconSizeDp(5.5f), 0.01f)
    }
}
