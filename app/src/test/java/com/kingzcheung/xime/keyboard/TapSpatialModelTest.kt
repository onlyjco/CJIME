package com.kingzcheung.xime.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TapSpatialModelTest {

    /** 仓库 typo_bench.py 记录的手机 QWERTY 基准布局：横距 106px、纵距 175px、第二排错开 53px。 */
    private fun phoneQwertyLayout(): Map<Char, LetterKeyRect> {
        val w = 106f
        val h = 175f
        val row0 = "qwertyuiop"
        val row1 = "asdfghjkl"
        val row2 = "zxcvbnm"
        val map = LinkedHashMap<Char, LetterKeyRect>()
        row0.forEachIndexed { i, c -> map[c] = LetterKeyRect(i * w, 0f, w, h) }
        row1.forEachIndexed { i, c -> map[c] = LetterKeyRect(53f + i * w, h, w, h) }
        row2.forEachIndexed { i, c -> map[c] = LetterKeyRect(159f + i * w, 2 * h, w, h) }
        return map
    }

    private fun centerOf(rect: LetterKeyRect): Pair<Float, Float> =
        (rect.x + rect.width * 0.5f) to (rect.y + rect.height * 0.5f)

    @Test
    fun `wwiull five counterfactual tap scenarios match theoretical Gaussian log-cost table`() {
        val layout = phoneQwertyLayout()
        val rectW = layout.getValue('w')
        val (cxW, cyW) = centerOf(rectW)

        fun tapW(dxRatio: Float, dyRatio: Float): TapKeySample {
            val s = TapSpatialModel.computeSample('w', cxW + dxRatio * rectW.width, cyW + dyRatio * rectW.height, layout)
            assertNotNull(s)
            return s!!
        }

        // 1) 两个都在键心：ew 与 wa 同罚 1.00，相对差 0.000
        val center1 = tapW(0f, 0f)
        val center2 = tapW(0f, 0f)
        assertEquals(100, center1.neighborCosts['e'])
        assertEquals(100, center2.neighborCosts['a'])
        assertEquals(0, center2.neighborCosts.getValue('a') - center1.neighborCosts.getValue('e'))

        // 2) 第一个 w 贴右缘 (+0.48, 0)，第二个居中：ew 成本约 0.052，wa 成本 1.000 -> ew 相对优势 +0.948
        val rightEdge = tapW(0.48f, 0f)
        val ewCost2 = rightEdge.neighborCosts.getValue('e') / 100.0
        val waCost2 = center2.neighborCosts.getValue('a') / 100.0
        assertTrue("expected ewCost ~0.05, got $ewCost2", abs(ewCost2 - 0.05) <= 0.02)
        assertEquals(1.00, waCost2, 0.001)
        assertTrue("expected ew advantage ~0.95, got ${waCost2 - ewCost2}", abs((waCost2 - ewCost2) - 0.95) <= 0.02)

        // 3) 第一个居中，第二个靠左下 (-0.25, +0.48)：wa 成本约 0.049，ew 成本 1.000 -> wa 相对优势 +0.951
        val downLeft = tapW(-0.25f, 0.48f)
        val ewCost3 = center1.neighborCosts.getValue('e') / 100.0
        val waCost3 = downLeft.neighborCosts.getValue('a') / 100.0
        assertEquals(1.00, ewCost3, 0.001)
        assertTrue("expected waCost ~0.05, got $waCost3", abs(waCost3 - 0.05) <= 0.02)
        assertTrue("expected wa advantage ~0.95, got ${ewCost3 - waCost3}", abs((ewCost3 - waCost3) - 0.95) <= 0.02)

        // 4) 两个分别贴向各自竞争键：几乎打平
        val diff4 = abs(downLeft.neighborCosts.getValue('a') - rightEdge.neighborCosts.getValue('e'))
        assertTrue("expected near tie <= 2, got $diff4", diff4 <= 2)

        // 5) 第一个略偏右 (+0.30, 0)，第二个居中：ew 相对优势约 +0.48
        val mildRight = tapW(0.30f, 0f)
        val adv5 = (center2.neighborCosts.getValue('a') - mildRight.neighborCosts.getValue('e')) / 100.0
        assertTrue("expected mild ew advantage ~0.48, got $adv5", abs(adv5 - 0.48) <= 0.02)
    }

    @Test
    fun `rejects out-of-bounds edge extension taps and missing keys`() {
        val layout = phoneQwertyLayout()
        val rectQ = layout.getValue('q')
        // 落在最左边缘扩展触区（超出矩形宽 30%）时应跳过样本
        assertNull(TapSpatialModel.computeSample('q', rectQ.x - rectQ.width * 0.30f, rectQ.y + rectQ.height * 0.5f, layout))
        // 缺失布局键（例如分体右侧镜像 G）返回 null
        val withoutG = layout - 'g'
        assertNull(TapSpatialModel.computeSample('g', 500f, 200f, withoutG))
    }

    @Test
    fun `buffer aligns append, apostrophe, backspace, and invalidates on overwrite`() {
        val layout = phoneQwertyLayout()
        val rectW = layout.getValue('w')
        val (cxW, cyW) = centerOf(rectW)
        val rightW = TapSpatialModel.computeSample('w', cxW + 0.48f * rectW.width, cyW, layout)!!
        val centerW = TapSpatialModel.computeSample('w', cxW, cyW, layout)!!

        val buf = TapSpatialBuffer()
        val p1 = buf.prepareForAppend("", 'w', rightW)
        assertTrue(p1.startsWith("v1|w|0:"))
        val p2 = buf.prepareForAppend("w", 'w', centerW)
        assertTrue(p2.startsWith("v1|ww|0:"))
        assertTrue(p2.contains(";1:"))

        // 显式分隔符占 1 个字节但不携带样本
        val p3 = buf.prepareForAppend("ww", '\'', null)
        assertTrue(p3.startsWith("v1|ww'|0:"))
        assertNull(buf.slotAt(2))

        // 末尾退格回到 ww，保留前两位样本
        val p4 = buf.prepareForBackspace("ww'")
        assertTrue(p4.startsWith("v1|ww|0:"))
        assertEquals(rightW, buf.slotAt(0))
        assertEquals(centerW, buf.slotAt(1))

        // 等长改写（如光标改字 ww -> ew）必须清空旧样本，绝不错位沿用
        val p5 = buf.reconcile("ew")
        assertEquals("", p5)
        assertNull(buf.slotAt(0))
        assertNull(buf.slotAt(1))

        // 只读 previewForAppend 与 prepareForAppend 逐字节一致，且不改动缓冲状态
        buf.prepareForAppend("", 'w', rightW)
        val preview = buf.previewForAppend("w", 'w', centerW)
        assertEquals("w", buf.currentRawInput())
        assertNull(buf.slotAt(1))
        assertEquals(preview, buf.prepareForAppend("w", 'w', centerW))

        // 空串清空
        buf.prepareForAppend("", 'w', rightW)
        assertEquals("", buf.reconcile(""))
    }

    @Test
    fun bridgeDeliversOnceAndDoesNotLeakAcrossNestedOrEarlyReturns() {
        val sample1 = TapKeySample('w', mapOf('e' to 4, 'a' to 99))
        val sample2 = TapKeySample('i', mapOf('u' to 10, 'o' to 95))

        assertNull(TapSpatialBridge.peekPendingSample())
        assertNull(TapSpatialBridge.consumePendingSample())
        TapSpatialBridge.withPendingSample(sample1) {
            assertEquals(sample1, TapSpatialBridge.peekPendingSample())
            assertEquals(sample1, TapSpatialBridge.consumePendingSample())
            // 同一同步栈二次消费返回 null（至多交付一次）
            assertNull(TapSpatialBridge.peekPendingSample())
            assertNull(TapSpatialBridge.consumePendingSample())
        }
        assertNull(TapSpatialBridge.consumePendingSample())

        // 提前返回未消费时，finally 清理不泄漏到下一次按键
        TapSpatialBridge.withPendingSample(sample1) {
            // intentionally unconsumed
        }
        assertNull(TapSpatialBridge.consumePendingSample())

        // 两指早结算嵌套调用各自隔离，不串指
        TapSpatialBridge.withPendingSample(sample1) {
            TapSpatialBridge.withPendingSample(sample2) {
                assertEquals(sample2, TapSpatialBridge.consumePendingSample())
            }
            assertEquals(sample1, TapSpatialBridge.consumePendingSample())
        }
        assertNull(TapSpatialBridge.consumePendingSample())
    }

    @Test
    fun personalTapCalibrationLearnsConsistentBiasAndRejectsEdgeSlips() {
        val dir = java.nio.file.Files.createTempDirectory("personal_tap_cal_").toFile()
        try {
            PersonalTapCalibration.clear(dir)
            val layout = phoneQwertyLayout()
            val rectW = layout.getValue('w')
            val (cxW, cyW) = centerOf(rectW)

            // 1. 极端边缘误触（+0.46W）应被过滤，不写入个人指腹中心偏移。
            val edgeSlip = TapSpatialModel.computeSample('w', cxW + 0.46f * rectW.width, cyW, layout)!!
            PersonalTapCalibration.recordConfirmedTaps(dir, List(10) { edgeSlip })
            assertEquals(0, PersonalTapCalibration.stats(dir).calibratedKeys)
            assertTrue(PersonalTapCalibration.snapshotOffsets("p").isEmpty())

            // 2. 稳定的键帽中部轻微偏右习惯（+0.20W）连续确认后应生效，并把该落点视作更贴近本键中心。
            val steadyRight = TapSpatialModel.computeSample('w', cxW + 0.20f * rectW.width, cyW, layout)!!
            PersonalTapCalibration.recordConfirmedTaps(dir, List(12) { steadyRight })
            val learned = PersonalTapCalibration.snapshotOffsets("p")
            assertTrue("Expected learned right offset for 'w', got $learned", (learned['w']?.first ?: 0f) > 0.08f)

            val uncalibrated = TapSpatialModel.computeSample('w', cxW + 0.20f * rectW.width, cyW, layout)!!
            val calibrated = TapSpatialModel.computeSample('w', cxW + 0.20f * rectW.width, cyW, layout, personalOffsets = learned)!!
            // 校准后，用户在自己习惯的 +0.20W 处点击 'w' 时，不再轻易被误判偏向邻键 'e'（对 'e' 的替换代价上升）。
            assertTrue(
                "Expected calibrated e-cost (${calibrated.neighborCosts['e']}) > uncalibrated (${uncalibrated.neighborCosts['e']})",
                calibrated.neighborCosts.getValue('e') > uncalibrated.neighborCosts.getValue('e'),
            )
        } finally {
            PersonalTapCalibration.clear(dir)
            dir.deleteRecursively()
        }
    }
}
