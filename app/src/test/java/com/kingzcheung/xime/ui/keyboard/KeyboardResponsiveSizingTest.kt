package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardResponsiveSizingTest {
    private val tolerance = 0.0001f

    @Test
    fun phoneSizedKeyKeepsOriginalSizing() {
        assertEquals(1f, adaptiveKeyContentScale(keyHeightDp = 56f), tolerance)
        assertEquals(1f, adaptiveHintScale(contentScale = 1f), tolerance)
        assertEquals(14f, adaptiveHintOffsetDp(contentScale = 1f), tolerance)
    }

    @Test
    fun largerKeyScalesLabelsAndHintsWithinLimits() {
        assertEquals(1.25f, adaptiveKeyContentScale(keyHeightDp = 70f), tolerance)
        assertEquals(1.7f, adaptiveHintScale(contentScale = 1.5f), tolerance)
        assertEquals(1.5f, adaptiveBubbleScale(contentScale = 1.5f), tolerance)
        assertEquals(24f, adaptiveHintOffsetDp(contentScale = 1.5f), tolerance)
    }

    @Test
    fun smallerKeysAreNotShrunkAndLargeKeysAreClamped() {
        assertEquals(1f, adaptiveKeyContentScale(keyHeightDp = 20f), tolerance)
        assertEquals(1.5f, adaptiveKeyContentScale(keyHeightDp = 120f), tolerance)
    }

    @Test fun phoneLabelsAndFunctionIconsKeepTheirEstablishedSize() {
        assertEquals(16f, KeyboardKeyMetrics.labelSizeSp("あ", 16f, 64f, 48f, 1f), tolerance)
        assertEquals(16f, KeyboardKeyMetrics.labelSizeSp("記号", 16f, 64f, 48f, 1f), tolerance)
        assertEquals(20f, KeyboardKeyMetrics.iconSizeDp(64f, 48f), tolerance)
    }

    @Test fun tabletKanaFunctionLabelsAndIconsGrowTogether() {
        listOf("変換", "123", "記号", "あ", "わ").forEach {
            assertEquals(24f, KeyboardKeyMetrics.labelSizeSp(it, 16f, 150f, 96f, 1f), tolerance)
        }
        assertEquals(30f, KeyboardKeyMetrics.iconSizeDp(150f, 96f), tolerance)
    }

    @Test fun tallNarrowReturnKeyDoesNotEnlargeItsIconBeyondOtherFunctionKeys() {
        assertEquals(KeyboardKeyMetrics.iconSizeDp(52f, 48f), KeyboardKeyMetrics.iconSizeDp(52f, 104f), tolerance)
    }

    @Test fun narrowFloatingKeysDoNotInheritTabletFontSizing() {
        assertEquals(1f, KeyboardKeyMetrics.contentScale(48f, 46f), tolerance)
        assertEquals(16f, KeyboardKeyMetrics.labelSizeSp("あ", 16f, 48f, 46f, 1f), tolerance)
    }

    @Test fun largeAccessibilityFontsAndLongLabelsRemainInsideTheKey() {
        val width = 46f
        val height = 28f
        val fontScale = 1.5f
        val size = KeyboardKeyMetrics.labelSizeSp("変換", 16f, width, height, fontScale, 1.6f)
        assertTrue(size * fontScale * 2f <= width - 4f)
        assertTrue(size * fontScale * 1.4f <= height - 2f + tolerance)
        assertTrue(KeyboardKeyMetrics.iconSizeDp(width, height) <= height - 4f)
    }

    @Test fun lowKeyHintsStayInsideTheVisualBounds() {
        val offset = KeyboardKeyMetrics.hintOffsetDp(24f, 9f, 1.3f, 1f)
        assertTrue(offset + 9f * 1.3f / 2f <= 12f)
    }

    /** 九键退格「清空」：默认高度的键（约 60dp）留字，最小高度的键（约 40dp）只留图标（用户截图 10-30）。 */
    @Test fun iconHintDropsInsteadOfOverlappingTheIcon() {
        fun fits(height: Float, fontScale: Float = 1f): Boolean {
            val offset = KeyboardKeyMetrics.hintOffsetDp(height, 10f, fontScale, 1f)
            return KeyboardKeyMetrics.hintClearsIcon(offset, 10f, fontScale, 20f)
        }
        assertTrue(fits(56f))
        assertTrue(!fits(40f))
        assertTrue(!fits(46f, fontScale = 1.3f))
        // 留字时文字字形下沿一定在图标字形上沿之上。
        for (h in 20..90) for (fs in listOf(0.85f, 1f, 1.15f, 1.3f, 1.5f)) {
            val offset = KeyboardKeyMetrics.hintOffsetDp(h.toFloat(), 10f, fs, 1f)
            if (KeyboardKeyMetrics.hintClearsIcon(offset, 10f, fs, 20f)) assertTrue(offset - 10f * fs / 2f > 7.5f)
        }
    }

    @Test fun equalWeightCellsUseTheSameFontDespitePhysicalPixelRounding() {
        assertEquals(KeyboardKeyMetrics.contentScale(67f, 58.42f),
            KeyboardKeyMetrics.contentScale(67.4f, 58.79f), tolerance)
        assertEquals(KeyboardKeyMetrics.labelSizeSp("変換", 16f, 67f, 58.42f, 1f, 1.2f),
            KeyboardKeyMetrics.labelSizeSp("記号", 16f, 67.4f, 58.79f, 1f, 1.2f), tolerance)
    }

    @Test fun qwertySingleLetterScalesUniformlyAcrossStandardAndExtendedKeys() {
        val standardKey = KeyboardKeyMetrics.labelSizeSp("s", 18f, 32f, 36f, 1f, 1.5f)
        val extendedKey = KeyboardKeyMetrics.labelSizeSp("a", 18f, 48f, 36f, 1f, 1.5f)
        assertEquals(27f, extendedKey, tolerance)
        assertEquals(extendedKey, standardKey, tolerance)
        // 压低到 5 排矮键帽（34dp）时，150% 主字仍明显大于默认 18sp。
        val shortRow = KeyboardKeyMetrics.labelSizeSp("s", 18f, 32f, 34f, 1f, 1.5f)
        assertTrue("expected > 25sp on 34dp key, got $shortRow", shortRow > 25f)
    }

    @Test fun fitIconKeyHintsAdaptsTightKeysWithoutOverlappingIcon() {
        // 默认高度（56dp、10sp、20dp）保持原值零变化。
        val normal = KeyboardKeyMetrics.fitIconKeyHints(56f, 10f, 20f, fontScale = 1f, contentScale = 1f)
        assertTrue(normal.fits)
        assertEquals(10f, normal.hintSizeSp, tolerance)
        assertEquals(20f, normal.iconSizeDp, tolerance)
        assertEquals(14f, normal.hintOffsetDp, tolerance)

        // 5 排主键盘（44dp）+ 放大角标（12sp）：先收敛提示字号，不直接把「清空/撤回/发送」藏没。
        val fiveRow = KeyboardKeyMetrics.fitIconKeyHints(44f, 12f, 20f, fontScale = 1f, contentScale = 1f)
        assertTrue(fiveRow.fits)
        assertTrue(fiveRow.hintSizeSp >= 7f && fiveRow.hintSizeSp < 12f)
        assertTrue(KeyboardKeyMetrics.hintClearsIcon(fiveRow.hintOffsetDp, fiveRow.hintSizeSp, 1f, fiveRow.iconSizeDp))

        // 更矮键（34dp）必要时微收图标到底线 16dp 仍能不重叠地保留提示字。
        val tight = KeyboardKeyMetrics.fitIconKeyHints(34f, 10f, 20f, fontScale = 1f, contentScale = 1f)
        assertTrue(tight.fits)
        assertEquals(16f, tight.iconSizeDp, tolerance)
        assertTrue(tight.hintSizeSp >= 7f)
        assertTrue(KeyboardKeyMetrics.hintClearsIcon(tight.hintOffsetDp, tight.hintSizeSp, 1f, tight.iconSizeDp))

        // 极端矮键（26dp）连底线都压图标时隐藏提示字并恢复原图标尺寸。
        val tiny = KeyboardKeyMetrics.fitIconKeyHints(26f, 10f, 20f, fontScale = 1f, contentScale = 1f)
        assertTrue(!tiny.fits)
        assertEquals(20f, tiny.iconSizeDp, tolerance)

        // 全组合不变量：只要 fits=true，文字字形下沿一定高于图标字形上沿 >= 1dp。
        for (h in 24..72 step 2) for (fs in listOf(0.85f, 1f, 1.15f, 1.3f, 1.5f)) for (sub in listOf(10f, 12f, 14f, 16f)) {
            val fit = KeyboardKeyMetrics.fitIconKeyHints(h.toFloat(), sub, 20f, fontScale = fs, contentScale = 1f)
            if (fit.fits) {
                assertTrue("overlap at h=$h fs=$fs sub=$sub: $fit",
                    KeyboardKeyMetrics.hintClearsIcon(fit.hintOffsetDp, fit.hintSizeSp, fs, fit.iconSizeDp))
            }
        }
    }
}
