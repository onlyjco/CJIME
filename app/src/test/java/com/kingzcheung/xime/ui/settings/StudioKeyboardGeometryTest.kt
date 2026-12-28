package com.kingzcheung.xime.ui.settings

import androidx.compose.ui.graphics.toArgb
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.StudioSkinImageBucket
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.NineGridFrame
import com.kingzcheung.xime.ui.keyboard.QwertyBottomRowWeights
import com.kingzcheung.xime.ui.keyboard.runOwnedAnimatedSkin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class StudioKeyboardGeometryTest {

    @Test
    fun unifiedOverlayAspectRatioExcludesCandidateBarHeight() {
        val screenW = 393f
        val totalH = 280f
        val metrics = resolveStudioKeyBodyMetrics(
            screenWidthDp = screenW,
            totalHeightDp = totalH,
            wideKeys = false,
            seamless = false,
        )
        assertTrue(metrics.bodyHeightDp < totalH - 30f)
        val rawAspect = screenW / totalH
        assertTrue(
            "4-row key body aspect (${metrics.unifiedOverlayAspectRatio()}) should be wider than full keyboard ($rawAspect)",
            metrics.unifiedOverlayAspectRatio() > rawAspect + 0.15f,
        )
    }

    @Test
    fun hidingCommaAndPeriodRedistributesWidthToSpaceAndUpdatesCropAspect() {
        val metrics = resolveStudioKeyBodyMetrics(
            screenWidthDp = 393f,
            totalHeightDp = 280f,
            wideKeys = false,
            seamless = false,
        )
        val style = KeyCustomStyleConfig()
        val withPunct = KeyboardInputPreferences(qwertyCommaKey = true, qwertyPeriodKey = true)
        val noPunct = KeyboardInputPreferences(qwertyCommaKey = false, qwertyPeriodKey = false)

        val bottomWith = resolveStudioBottomRowWeights(metrics, QwertyBottomRowWeights.Standard, style, withPunct)
        val bottomWithout = resolveStudioBottomRowWeights(metrics, QwertyBottomRowWeights.Standard, style, noPunct)

        assertTrue(bottomWith.commaVisible && bottomWith.periodVisible)
        assertFalse(bottomWithout.commaVisible || bottomWithout.periodVisible)
        assertNull(bottomWithout.widthFractionOf("comma"))
        assertNull(bottomWithout.widthFractionOf("period"))

        val spaceFracWith = bottomWith.widthFractionOf("space")!!
        val spaceFracWithout = bottomWithout.widthFractionOf("space")!!
        assertTrue("Expected space to widen significantly when comma/period hidden: $spaceFracWith -> $spaceFracWithout", spaceFracWithout > spaceFracWith + 0.15f)

        val spaceAspectWith = resolveStudioSingleKeyAspectRatio("space", metrics, bottomWith, style)
        val spaceAspectWithout = resolveStudioSingleKeyAspectRatio("space", metrics, bottomWithout, style)
        assertTrue("Space crop aspect should widen when comma/period hidden: $spaceAspectWith -> $spaceAspectWithout", spaceAspectWithout > spaceAspectWith + 1.0f)
    }

    @Test
    fun bottomFunctionKeyIdsUseRealWidthsInsteadOfLetterWidth() {
        val metrics = resolveStudioKeyBodyMetrics(
            screenWidthDp = 393f,
            totalHeightDp = 280f,
            wideKeys = false,
            seamless = false,
        )
        val style = KeyCustomStyleConfig()
        val prefs = KeyboardInputPreferences(qwertyCommaKey = true, qwertyPeriodKey = true)
        val bottom = resolveStudioBottomRowWeights(metrics, QwertyBottomRowWeights.Standard, style, prefs)

        val letterAspect = resolveStudioSingleKeyAspectRatio("a", metrics, bottom, style)
        val symbolAspect = resolveStudioSingleKeyAspectRatio("symbol", metrics, bottom, style)
        val numberAspect = resolveStudioSingleKeyAspectRatio("number", metrics, bottom, style)
        val enterAspect = resolveStudioSingleKeyAspectRatio("enter", metrics, bottom, style)

        assertTrue("symbol ($symbolAspect) should be wider than letter ($letterAspect)", symbolAspect > letterAspect * 1.15f)
        assertTrue("number ($numberAspect) should be wider than letter ($letterAspect)", numberAspect > letterAspect * 1.15f)
        assertTrue("enter ($enterAspect) should be wider than letter ($letterAspect)", enterAspect > letterAspect * 1.3f)
    }

    @Test
    fun numberKeypadZeroAndNumberRowUseActualWidthsAndRowHeightWeight() {
        val metrics = resolveStudioKeyBodyMetrics(
            screenWidthDp = 393f,
            totalHeightDp = 280f,
            wideKeys = false,
            seamless = false,
        )
        val numStyle = KeyCustomStyleConfig().withGeometryScope("number")
        val bottom = resolveStudioBottomRowWeights(
            metrics,
            QwertyBottomRowWeights.Standard,
            numStyle,
            KeyboardInputPreferences(),
        )
        val zeroAligned = resolveStudioSingleKeyAspectRatio(
            keyId = "0",
            bodyMetrics = metrics,
            bottomRow = bottom,
            customStyle = numStyle,
        )
        val digitOne = resolveStudioSingleKeyAspectRatio(
            keyId = "1",
            bodyMetrics = metrics,
            bottomRow = bottom,
            customStyle = numStyle,
        )
        assertEquals("Aligned keypad 0 should match digit 1 width", digitOne, zeroAligned, 0.001f)

        val baseStyle = KeyCustomStyleConfig()
        val numRow10 = resolveStudioSingleKeyAspectRatio("numrow_0", metrics, bottom, baseStyle, numberRowKeyCount = 10)
        val numRow11 = resolveStudioSingleKeyAspectRatio("numrow_0", metrics, bottom, baseStyle, numberRowKeyCount = 11)
        assertTrue("11-slot number row ($numRow11) should be narrower than 10-slot ($numRow10)", numRow11 < numRow10)
        val tallerNumStyle = baseStyle.withRowHeight(KeyCustomStyleConfig.ROW_NUM, 1.3f)
        val numRowTaller = resolveStudioSingleKeyAspectRatio("numrow_0", metrics, bottom, tallerNumStyle, numberRowKeyCount = 10)
        assertTrue("Taller ROW_NUM ($numRowTaller) should reduce aspect ratio vs default ($numRow10)", numRowTaller < numRow10)

        // 默认五列对齐下底排小数点（或互换后的空格）应与 0 键宽度一致；右侧操作列按 1.0 权重（1/6）计算。
        val periodAligned = resolveStudioSingleKeyAspectRatio(
            "period", metrics, bottom, numStyle,
            numberKeyboardSpacePosition = com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RIGHT,
        )
        assertEquals("Aligned period should match 0 aspect", zeroAligned, periodAligned, 0.001f)
        val spaceSwapped = resolveStudioSingleKeyAspectRatio(
            "space", metrics, bottom, numStyle,
            numberKeyboardSpacePosition = com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.DOT,
        )
        assertEquals("Swapped space should match 0 aspect", zeroAligned, spaceSwapped, 0.001f)
        val periodSwapped = resolveStudioSingleKeyAspectRatio(
            "period", metrics, bottom, numStyle,
            numberKeyboardSpacePosition = com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.DOT,
        )
        val enterAligned = resolveStudioSingleKeyAspectRatio(
            "enter", metrics, bottom, numStyle,
            numberKeyboardSpacePosition = com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.DOT,
        )
        assertEquals("Swapped period should move to action column matching enter", enterAligned, periodSwapped, 0.001f)
        val spaceReturn = resolveStudioSingleKeyAspectRatio(
            "space", metrics, bottom, numStyle,
            numberKeyboardSpacePosition = com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RETURN,
        )
        val backReturn = resolveStudioSingleKeyAspectRatio(
            "back", metrics, bottom, numStyle,
            numberKeyboardSpacePosition = com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RETURN,
        )
        assertEquals("Return-swapped space should match digit column aspect", zeroAligned, spaceReturn, 0.001f)
        assertEquals("Return-swapped back should move to action column matching enter", enterAligned, backReturn, 0.001f)

        // 14 键作用域 k14 下单字母键按合并五列 0.20 比例计算（而非 0.10）。
        val k14Style = KeyCustomStyleConfig.EMPTY.withGeometryScope(KeyCustomStyleConfig.SCOPE_FOURTEEN)
        val k14L = resolveStudioSingleKeyAspectRatio("l", metrics, bottom, k14Style)
        val qwertyL = resolveStudioSingleKeyAspectRatio("l", metrics, bottom, KeyCustomStyleConfig.EMPTY)
        assertTrue("k14 single letter L ($k14L) should be wider than qwerty L ($qwertyL)", k14L > qwertyL * 1.6f)
    }

    @Test
    fun outlinePreviewSyncsNumberRowHeightAndCustomModeLabels() {
        val metrics = resolveStudioKeyBodyMetrics(393f, 280f, false, false)
        for (scale in listOf(0.7f, 1f, 1.3f, 1.65f)) {
            val style = KeyCustomStyleConfig.EMPTY.withRowHeight(KeyCustomStyleConfig.ROW_NUM, scale)
            val cells = buildStudioKeyboardOutlineCells(
                KeyboardFormChip.QWERTY,
                style,
                KeyboardInputPreferences(numberRow = true),
                metrics,
            )
            val num = cells.first { it.keyId == "numrow_1" }
            val firstLetter = cells.first { it.keyId == "q" }
            val weight = 0.8f * scale
            val expected = weight / (weight + 4f)
            assertEquals("scale=$scale num height", expected, num.heightFraction, 0.0001f)
            assertEquals("scale=$scale q y", expected, firstLetter.yFraction, 0.0001f)
        }
        val labeled = KeyCustomStyleConfig.EMPTY.withSymbolLabel("符").withNumberLabel("数")
        for (form in listOf(KeyboardFormChip.QWERTY, KeyboardFormChip.FOURTEEN)) {
            val cells = buildStudioKeyboardOutlineCells(form, labeled, KeyboardInputPreferences(), metrics)
            assertEquals("符", cells.single { it.keyId == "symbol" }.label)
            assertEquals("数", cells.single { it.keyId == "number" }.label)
        }
        val t9Cells = buildStudioKeyboardOutlineCells(KeyboardFormChip.T9, labeled, KeyboardInputPreferences(), metrics)
        assertEquals("数", t9Cells.single { it.keyId == "number" }.label)
    }

    @Test
    fun nineGridMergedZeroHasSingleDoubleHeightEnterAndMatchesNineGridFrame() {
        val normal = resolveNineGridPreviewPlan(mergeZeroIntoEnter = false, symbolHidden = false, enterLabel = "↵")
        val merged = resolveNineGridPreviewPlan(mergeZeroIntoEnter = true, symbolHidden = true, enterLabel = "↵")

        assertEquals(NineGridFrame.SIDE, normal.sideWeight, 0.001f)
        assertEquals(NineGridFrame.MAIN, normal.mainWeight, 0.001f)
        assertEquals(NineGridFrame.ACTION, normal.actionWeight, 0.001f)
        assertEquals(listOf("delete", "reset", "0", "enter"), normal.rightSlots.map { it.keyId })
        assertEquals(4, normal.rightSlots.sumOf { it.rowSpan })

        assertEquals(listOf("delete", "reset", "enter"), merged.rightSlots.map { it.keyId })
        assertEquals(1, merged.rightSlots.count { it.keyId == "enter" })
        assertEquals(2, merged.rightSlots.first { it.keyId == "enter" }.rowSpan)
        assertEquals(4, merged.rightSlots.sumOf { it.rowSpan })
        assertEquals(4, merged.sidePanelRowSpan)
        assertFalse(merged.showSymbolKey)
        assertFalse(merged.showLeftNumberKey)
        assertTrue(merged.showBottomNumberKey)
        assertEquals(112, merged.heightForSpan(rowHeightDp = 54, gapDp = 4, span = 2))

        val movedLeft = resolveNineGridPreviewPlan(
            mergeZeroIntoEnter = false,
            symbolHidden = true,
            enterLabel = "↵",
            numberHidden = false,
            extendSideRailWhenSymbolHidden = false,
        )
        assertEquals(3, movedLeft.sidePanelRowSpan)
        assertFalse(movedLeft.showSymbolKey)
        assertTrue(movedLeft.showLeftNumberKey)
        assertFalse(movedLeft.showBottomNumberKey)
    }

    @Test
    fun nineGridOutlineMatchesSideRailExtendOption() {
        val metrics = resolveStudioKeyBodyMetrics(
            screenWidthDp = 390f,
            totalHeightDp = 280f,
            wideKeys = false,
            seamless = false,
        )
        val hiddenSymbolStyle = KeyCustomStyleConfig(enabled = true, hiddenKeys = setOf("t9:symbol"))

        val extended = buildStudioKeyboardOutlineCells(
            form = KeyboardFormChip.T9,
            customStyle = hiddenSymbolStyle,
            inputSettings = KeyboardInputPreferences(nineGridExtendSideRailWhenSymbolHidden = true),
            bodyMetrics = metrics,
        )
        assertEquals(1.0f, extended.first { it.keyId == "side_t9" }.heightFraction, 0.01f)
        val bottomNum = extended.first { it.keyId == "number" }
        assertTrue("123 应留在底排中间列", bottomNum.xFraction > 0.1f)
        val extendedSpace = extended.first { it.keyId == "space" }
        val extendedMainCenter = (NineGridFrame.SIDE + NineGridFrame.MAIN / 2f) /
            (NineGridFrame.SIDE + NineGridFrame.MAIN + NineGridFrame.ACTION)
        assertEquals(extendedMainCenter, extendedSpace.xFraction + extendedSpace.widthFraction / 2f, 0.01f)

        val numberInRail = buildStudioKeyboardOutlineCells(
            form = KeyboardFormChip.T9,
            customStyle = hiddenSymbolStyle,
            inputSettings = KeyboardInputPreferences(nineGridExtendSideRailWhenSymbolHidden = false),
            bodyMetrics = metrics,
        )
        assertEquals(0.75f, numberInRail.first { it.keyId == "side_t9" }.heightFraction, 0.01f)
        val railNum = numberInRail.first { it.keyId == "number" }
        assertEquals(0f, railNum.xFraction, 0.001f)
        assertEquals(0.75f, railNum.yFraction, 0.01f)
    }

    @Test
    fun unifiedWidthRulerMapsBottomKeysAndNineGridToSharedUnits() {
        val symRuler = resolveStudioWidthRuler("symbol", scope = null)!!
        val entRuler = resolveStudioWidthRuler("enter", scope = null)!!
        val shiftRuler = resolveStudioWidthRuler("shift", scope = null)!!
        assertEquals(1.2f, symRuler.baseUnitWidth, 0.001f)
        assertEquals(1.7f, entRuler.baseUnitWidth, 0.001f)
        assertEquals(1.5f, shiftRuler.baseUnitWidth, 0.001f)
        assertEquals(1.25f, symRuler.toWidthScale(1.5f), 0.001f)
        assertEquals(1.5f, symRuler.toUnitWidth(symRuler.toWidthScale(1.5f)), 0.001f)
        assertEquals(1.5f, entRuler.toUnitWidth(entRuler.toWidthScale(1.5f)), 0.001f)
        assertTrue(symRuler.presets.any { it.label == "Shift/删" && kotlin.math.abs(it.unitWidth - 1.5f) < 0.001f })
        assertTrue(entRuler.presets.any { it.label == "Shift/删" && kotlin.math.abs(it.unitWidth - 1.5f) < 0.001f })

        val numSide = resolveStudioWidthRuler("enter", scope = KeyCustomStyleConfig.SCOPE_NUMBER)!!
        val numDigit = resolveStudioWidthRuler("0", scope = KeyCustomStyleConfig.SCOPE_NUMBER)!!
        assertEquals(1f, numSide.baseUnitWidth, 0.001f)
        assertEquals(4f / 3f, numDigit.baseUnitWidth, 0.001f)
        assertEquals(1f, numDigit.toUnitWidth(numDigit.toWidthScale(1f)), 0.001f)

        val numSpaceDefault = resolveStudioWidthRuler(
            "space", scope = KeyCustomStyleConfig.SCOPE_NUMBER,
            numberKeyboardSpacePosition = com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RIGHT,
        )!!
        val numSpaceSwapped = resolveStudioWidthRuler(
            "space", scope = KeyCustomStyleConfig.SCOPE_NUMBER,
            numberKeyboardSpacePosition = com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.DOT,
        )!!
        val numPeriodSwapped = resolveStudioWidthRuler(
            "period", scope = KeyCustomStyleConfig.SCOPE_NUMBER,
            numberKeyboardSpacePosition = com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.DOT,
        )!!
        val numSpaceReturn = resolveStudioWidthRuler(
            "space", scope = KeyCustomStyleConfig.SCOPE_NUMBER,
            numberKeyboardSpacePosition = com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RETURN,
        )!!
        val numBackReturn = resolveStudioWidthRuler(
            "back", scope = KeyCustomStyleConfig.SCOPE_NUMBER,
            numberKeyboardSpacePosition = com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RETURN,
        )!!
        assertEquals(1f, numSpaceDefault.baseUnitWidth, 0.001f)
        assertEquals(4f / 3f, numSpaceSwapped.baseUnitWidth, 0.001f)
        assertEquals(1f, numPeriodSwapped.baseUnitWidth, 0.001f)
        assertEquals(4f / 3f, numSpaceReturn.baseUnitWidth, 0.001f)
        assertEquals(1f, numBackReturn.baseUnitWidth, 0.001f)
        assertEquals(
            com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.DOT,
            com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.fromPref(null, legacySwapDot = true),
        )
        assertEquals(
            com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RIGHT,
            com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.fromPref(null, legacySwapDot = false),
        )
        assertEquals(
            com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RETURN,
            com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.fromPref("return", legacySwapDot = true),
        )

        val t9Number = resolveStudioWidthRuler("number", scope = KeyCustomStyleConfig.SCOPE_T9)!!
        val strokeNumber = resolveStudioWidthRuler("number", scope = KeyCustomStyleConfig.SCOPE_STROKE)!!
        assertEquals(1f, t9Number.baseUnitWidth, 0.001f)
        assertEquals(1f, strokeNumber.baseUnitWidth, 0.001f)

        val symBack = resolveStudioWidthRuler("back", scope = KeyCustomStyleConfig.SCOPE_SYMBOL)!!
        val symStrip = resolveStudioWidthRuler("_symbol_category", scope = KeyCustomStyleConfig.SCOPE_SYMBOL)!!
        assertEquals(1f, symBack.baseUnitWidth, 0.001f)
        assertEquals(3f, symStrip.baseUnitWidth, 0.001f)
        assertTrue(symStrip.presets.any { it.label == "分类栏" && kotlin.math.abs(it.unitWidth - 3f) < 0.001f })

        assertNull(resolveStudioWidthRuler("qw", scope = KeyCustomStyleConfig.SCOPE_FOURTEEN))
        assertNull(resolveStudioWidthRuler("numrow_1", scope = null))

        // 空格标尺基准须对齐实际可见底排解算值（全键可见为 2.90，非未扣双标点的 3.90）。
        val spaceAll = resolveStudioWidthRuler("space", scope = null)!!
        assertEquals(2.9f, spaceAll.baseUnitWidth, 0.001f)
        val noCommaStyle = KeyCustomStyleConfig(enabled = true, hiddenKeys = setOf("comma"))
        val spaceNoComma = resolveStudioWidthRuler("space", scope = null, customStyle = noCommaStyle)!!
        assertEquals(3.9f, spaceNoComma.baseUnitWidth, 0.001f)
        val noPunctStyle = KeyCustomStyleConfig(enabled = true, hiddenKeys = setOf("comma", "period"))
        val spaceNoPunct = resolveStudioWidthRuler("space", scope = null, customStyle = noPunctStyle)!!
        assertEquals(4.9f, spaceNoPunct.baseUnitWidth, 0.001f)
        val t9Space = resolveStudioWidthRuler("space", scope = KeyCustomStyleConfig.SCOPE_T9)!!
        assertEquals(2f, t9Space.baseUnitWidth, 0.001f)
        val t9SpaceNoNum = resolveStudioWidthRuler(
            "space",
            scope = KeyCustomStyleConfig.SCOPE_T9,
            customStyle = KeyCustomStyleConfig(enabled = true, geometryScope = KeyCustomStyleConfig.SCOPE_T9).withKeyHidden("number", true),
        )!!
        assertEquals(3f, t9SpaceNoNum.baseUnitWidth, 0.001f)

        // 验证 isAtPreset 精确匹配 0.01 量化档位，避免点击后不亮或邻档误亮
        val enterModePreset = entRuler.presets.first { it.label == "!@#" }
        assertTrue(entRuler.isAtPreset(entRuler.toUnitWidth(0.71f), enterModePreset))
        assertFalse(entRuler.isAtPreset(entRuler.toUnitWidth(0.70f), enterModePreset))
        assertFalse(entRuler.isAtPreset(entRuler.toUnitWidth(0.72f), enterModePreset))

        val shiftLetterPreset = shiftRuler.presets.first { it.label == "字母" }
        assertTrue(shiftRuler.isAtPreset(shiftRuler.toUnitWidth(0.67f), shiftLetterPreset))
        assertFalse(shiftRuler.isAtPreset(shiftRuler.toUnitWidth(0.66f), shiftLetterPreset))
        assertFalse(shiftRuler.isAtPreset(shiftRuler.toUnitWidth(0.68f), shiftLetterPreset))

        val symLetterPreset = symRuler.presets.first { it.label == "字母" }
        assertTrue(symRuler.isAtPreset(symRuler.toUnitWidth(0.83f), symLetterPreset))
        assertFalse(symRuler.isAtPreset(symRuler.toUnitWidth(0.82f), symLetterPreset))
        assertFalse(symRuler.isAtPreset(symRuler.toUnitWidth(0.84f), symLetterPreset))
    }

    @Test
    fun singleKeyPreviewBucketAvoidsBackgroundBudget() {
        assertEquals(StudioSkinImageBucket.KEY, studioKeyImageBucket("a"))
        assertEquals(StudioSkinImageBucket.KEY, studioKeyImageBucket("shift"))
        assertEquals(StudioSkinImageBucket.KEY, studioKeyImageBucket("delete"))
        assertEquals(StudioSkinImageBucket.KEY_WIDE, studioKeyImageBucket("space"))
        assertEquals(StudioSkinImageBucket.KEY_WIDE, studioKeyImageBucket("enter"))
        assertEquals(StudioSkinImageBucket.KEY_WIDE, studioKeyImageBucket("side_t9"))
    }

    @Test
    fun animatedSkinOwnershipReleasesEvenWhenCancelledDuringAcquire() = runBlocking {
        val acquireEntered = CountDownLatch(1)
        val allowAcquireReturn = CountDownLatch(1)
        val releasedCount = AtomicInteger(0)
        val token = Any()

        val job = launch(Dispatchers.Default) {
            runOwnedAnimatedSkin(
                acquire = {
                    acquireEntered.countDown()
                    allowAcquireReturn.await(3, TimeUnit.SECONDS)
                    token
                },
                release = { released ->
                    if (released === token) releasedCount.incrementAndGet()
                },
                onActiveChange = {},
                ioDispatcher = Dispatchers.IO,
            )
        }

        assertTrue(acquireEntered.await(3, TimeUnit.SECONDS))
        job.cancel(CancellationException("cancelled before IO return"))
        allowAcquireReturn.countDown()
        job.join()

        assertEquals("Acquired handle must be released exactly once even on cancellation", 1, releasedCount.get())
    }

    @Test
    fun outlineCellsFollowActualLayoutHiddenKeysNumberRowAndNineGridMerge() {
        val metrics = resolveStudioKeyBodyMetrics(
            screenWidthDp = 390f,
            totalHeightDp = 280f,
            wideKeys = false,
            seamless = false,
        )
        val qwertyStyle = KeyCustomStyleConfig(
            enabled = true,
            hiddenKeys = setOf("comma", "period", "symbol"),
            row2LeftGapMode = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW,
            row2RightGapMode = KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR,
        )
        val qwertyPrefs = KeyboardInputPreferences(
            numberRow = true,
            languageKeyOnLeft = true,
        )
        val qwertyCells = buildStudioKeyboardOutlineCells(
            form = KeyboardFormChip.QWERTY,
            customStyle = qwertyStyle,
            inputSettings = qwertyPrefs,
            bodyMetrics = metrics,
        )
        // 数字行开启时应包含数字键；隐藏的逗号、句号、符号键不得出现在轮廓中
        assertTrue(qwertyCells.any { it.keyId.startsWith("numrow_") })
        assertFalse(qwertyCells.any { it.keyId == "comma" || it.keyId == "period" || it.keyId == "symbol" })
        // 语言键放空格左侧时应排在空格之前
        val langCell = qwertyCells.first { it.keyId == "language" }
        val spaceCell = qwertyCells.first { it.keyId == "space" }
        assertTrue(langCell.xFraction < spaceCell.xFraction)
        // 第二排左留白隐藏后 'a' 从 0 贴左起始，右延展给 'l' 使 'l' 明显宽于 'a'
        val aCell = qwertyCells.first { it.keyId == "a" }
        val lCell = qwertyCells.first { it.keyId == "l" }
        assertEquals(0f, aCell.xFraction, 0.001f)
        assertTrue(lCell.widthFraction > aCell.widthFraction * 1.4f)

        // 九键：隐藏符号/数字键 + 合并 0 到回车
        val t9Cells = buildStudioKeyboardOutlineCells(
            form = KeyboardFormChip.T9,
            customStyle = KeyCustomStyleConfig(enabled = true, hiddenKeys = setOf("t9:symbol", "t9:number")),
            inputSettings = KeyboardInputPreferences(t9MergeZeroIntoEnter = true),
            bodyMetrics = metrics,
        )
        val t9Side = t9Cells.first { it.keyId == "side_t9" }
        val t9Enter = t9Cells.first { it.keyId == "enter" }
        assertEquals(1.0f, t9Side.heightFraction, 0.01f)
        assertFalse(t9Cells.any { it.keyId == "symbol" || it.keyId == "number" || it.keyId == "0" })
        assertEquals(0.5f, t9Enter.heightFraction, 0.02f)
    }

    @Test
    fun outlineCellsRespectFourteenAndCustomRow2GapScopes() {
        val metrics = resolveStudioKeyBodyMetrics(
            screenWidthDp = 390f,
            totalHeightDp = 280f,
            wideKeys = false,
            seamless = false,
        )
        // 14 键默认：忽略全局 26 键 stretch，左侧保留 0.5 格（0.05），严格对齐时末尾 L 贴右边缘
        val globalStretch = KeyCustomStyleConfig(
            enabled = true,
            row2LeftGapMode = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW,
            row2RightGapMode = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW,
        )
        val fourteenStrict = buildStudioKeyboardOutlineCells(
            form = KeyboardFormChip.FOURTEEN,
            customStyle = globalStretch,
            inputSettings = KeyboardInputPreferences(evenMergedKeys = false),
            bodyMetrics = metrics,
        )
        val asStrict = fourteenStrict.first { it.keyId == "as" }
        val lStrict = fourteenStrict.first { it.keyId == "l" }
        assertEquals(0.05f, asStrict.xFraction, 0.001f)
        assertEquals(0.20f, asStrict.widthFraction, 0.001f)
        assertEquals(1.0f, lStrict.xFraction + lStrict.widthFraction, 0.001f)
        assertEquals(0.15f, lStrict.widthFraction, 0.001f)

        // 14 键开启均匀排布且无覆写时两侧对称留白；作用域覆写为左整排后 AS 从 0 起始
        val fourteenEven = buildStudioKeyboardOutlineCells(
            form = KeyboardFormChip.FOURTEEN,
            customStyle = KeyCustomStyleConfig(enabled = false),
            inputSettings = KeyboardInputPreferences(evenMergedKeys = true),
            bodyMetrics = metrics,
        )
        val asEven = fourteenEven.first { it.keyId == "as" }
        val lEven = fourteenEven.first { it.keyId == "l" }
        assertEquals(0.05f, asEven.xFraction, 0.001f)
        assertEquals(0.95f, lEven.xFraction + lEven.widthFraction, 0.001f)

        val fourteenScoped = KeyCustomStyleConfig(
            enabled = true,
            scopedRow2Gaps = mapOf(
                KeyCustomStyleConfig.SCOPE_FOURTEEN to com.kingzcheung.xime.settings.Row2GapOverride(
                    left = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW,
                ),
            ),
        )
        val asScoped = buildStudioKeyboardOutlineCells(
            form = KeyboardFormChip.FOURTEEN,
            customStyle = fourteenScoped,
            inputSettings = KeyboardInputPreferences(evenMergedKeys = true),
            bodyMetrics = metrics,
        ).first { it.keyId == "as" }
        assertEquals(0f, asScoped.xFraction, 0.001f)

        // 自定义 26 键修改了中排单键宽度时，不再回退全局留白模式（对齐实盘 isStandardNineKeyRow1）
        val customModified = globalStretch.copy(
            geometry = mapOf(
                "${KeyCustomStyleConfig.SCOPE_CUSTOM}:g" to com.kingzcheung.xime.settings.KeyGeometryOverride(widthScale = 1.1f),
            ),
        )
        val customCells = buildStudioKeyboardOutlineCells(
            form = KeyboardFormChip.CUSTOM,
            customStyle = customModified,
            inputSettings = KeyboardInputPreferences(),
            bodyMetrics = metrics,
        )
        assertEquals(0.05f, customCells.first { it.keyId == "a" }.xFraction, 0.001f)
        assertEquals(0.95f, customCells.first { it.keyId == "l" }.let { it.xFraction + it.widthFraction }, 0.001f)
    }

    @Test
    fun previewCandidateDefaultsMatchRealKeyboardNeutralPalette() {
        val blueScheme = com.kingzcheung.xime.ui.theme.KeyboardColorScheme(
            id = "test_blue",
            name = "测试蓝",
            specialKeyLight = androidx.compose.ui.graphics.Color(0xFFD3DCE8),
            specialKeyDark = androidx.compose.ui.graphics.Color(0xFF2B3440),
            candidateTextColorLight = androidx.compose.ui.graphics.Color(0xFF42689B),
            candidateTextColorDark = androidx.compose.ui.graphics.Color(0xFF8AB4F8),
            candidateSelectedTextColorLight = androidx.compose.ui.graphics.Color(0xFF1A73E8),
            candidateSelectedTextColorDark = androidx.compose.ui.graphics.Color(0xFF8AB4F8),
            accentLight = androidx.compose.ui.graphics.Color(0xFF1A73E8),
            accentDark = androidx.compose.ui.graphics.Color(0xFF8AB4F8),
        )
        for (dark in listOf(false, true)) {
            val expected = com.kingzcheung.xime.ui.theme.resolveNeutralCandidateInputPalette(dark)
            assertEquals(
                expected.candidateText.toArgb(),
                fallbackArgbForSlot(PaletteColorSlot.CANDIDATE_TEXT, blueScheme, dark),
            )
            assertEquals(
                expected.selectedText.toArgb(),
                fallbackArgbForSlot(PaletteColorSlot.CANDIDATE_SELECTED, blueScheme, dark),
            )
            val preeditPreview = resolvePreeditPreviewStyle(
                preeditStyle = com.kingzcheung.xime.settings.SettingsPreferences.PREEDIT_STYLE_DOCKED,
                scheme = blueScheme,
                isDark = dark,
                customStyle = KeyCustomStyleConfig(),
            )
            assertEquals(expected.candidateText, preeditPreview.candTextColor)
            assertEquals(expected.selectedText, preeditPreview.candSelectedTextColor)
        }
    }

    @Test
    fun numberKeyboardT9MetricsUseT9SpacingInsteadOfQwerty() {
        val qwerty = resolveStudioKeyBodyMetrics(
            screenWidthDp = 360f,
            totalHeightDp = 280f,
            wideKeys = false,
            seamless = false,
            numberKeyboardT9 = false,
        )
        val t9 = resolveStudioKeyBodyMetrics(
            screenWidthDp = 360f,
            totalHeightDp = 280f,
            wideKeys = false,
            seamless = false,
            numberKeyboardT9 = true,
        )
        assertTrue("T9 horizontal gap (${t9.gapXDp}) should exceed Qwerty (${qwerty.gapXDp})", t9.gapXDp > qwerty.gapXDp)
        assertTrue("T9 vertical gap (${t9.gapYDp}) should exceed Qwerty (${qwerty.gapYDp})", t9.gapYDp > qwerty.gapYDp)
        assertEquals(6f, t9.gapXDp, 0.01f)
        assertEquals(6f, t9.gapYDp, 0.01f)
    }

    @Test
    fun previewGeometryScopeIsolatesFourteenKeyAndT9HiddenKeysAndRowWeights() {
        assertEquals(KeyCustomStyleConfig.SCOPE_FOURTEEN, previewGeometryScopeForForm(KeyboardFormChip.FOURTEEN))
        assertEquals(KeyCustomStyleConfig.SCOPE_CUSTOM, previewGeometryScopeForForm(KeyboardFormChip.CUSTOM))
        assertEquals(KeyCustomStyleConfig.SCOPE_T9, previewGeometryScopeForForm(KeyboardFormChip.T9))
        assertEquals(KeyCustomStyleConfig.SCOPE_STROKE, previewGeometryScopeForForm(KeyboardFormChip.STROKE))
        assertNull(previewGeometryScopeForForm(KeyboardFormChip.QWERTY))
        assertEquals(
            KeyCustomStyleConfig.sectionScope("luan17"),
            previewGeometryScopeForForm(KeyboardFormChip.QWERTY, extraSection = "luan17"),
        )

        // 26 键粉色皮肤不得串入 14 键预览作用域；14 键自身双字分色仅在 14 键作用域下读取。
        val pink = androidx.compose.ui.graphics.Color(0xFFFF4081)
        val cyan = androidx.compose.ui.graphics.Color(0xFF00BCD4)
        val defaultBg = androidx.compose.ui.graphics.Color(0xFF333333)
        val defaultFg = androidx.compose.ui.graphics.Color.White
        val mixed = KeyCustomStyleConfig.EMPTY
            .withSkin("q", isDark = true) { it.copy(bgColorArgb = pink.toArgb()) }
            .withSkin("e", isDark = true) { it.copy(bgColorArgb = pink.toArgb()) }
            .withGeometryScope(KeyCustomStyleConfig.SCOPE_FOURTEEN)
            .withSkin("r", isDark = true) { it.copy(textColorArgb = cyan.toArgb()) }
            .withGeometryScope(null)

        val unscopedQw = mixed.resolveSkinColors("qw", isDark = true, baseBg = defaultBg, baseText = defaultFg)
        assertEquals("未加作用域时会误串读 26 键 q 的粉色底色", pink, unscopedQw?.first)
        val scopedFourteen = mixed.withGeometryScope(previewGeometryScopeForForm(KeyboardFormChip.FOURTEEN))
        assertNull("14 键作用域下未配置的 qw 不应串读 26 键粉色", scopedFourteen.resolveSkinColors("qw", true, defaultBg, defaultFg))
        val mergedEr = scopedFourteen.resolveMergedLetterColors("er", isDark = true)
        assertNull(mergedEr?.first)
        assertEquals(cyan, mergedEr?.second)

        // 轮廓预览同样按作用域读取 T9 隐藏键，且 26 键 Shift/Delete 与 LetterKeyboardFrame 一致为 1.5f。
        val metrics = resolveStudioKeyBodyMetrics(393f, 280f, false, false)
        val t9HiddenSymbol = KeyCustomStyleConfig.EMPTY
            .withGeometryScope(KeyCustomStyleConfig.SCOPE_T9)
            .withKeyHidden("symbol", true)
            .withGeometryScope(null)
        val t9Cells = buildStudioKeyboardOutlineCells(KeyboardFormChip.T9, t9HiddenSymbol, KeyboardInputPreferences(), metrics)
        assertTrue("T9 作用域隐藏符号键后轮廓预览不应再显示 symbol", t9Cells.none { it.keyId == "symbol" })

        val qwertyCells = buildStudioKeyboardOutlineCells(KeyboardFormChip.QWERTY, KeyCustomStyleConfig.EMPTY, KeyboardInputPreferences(), metrics)
        assertEquals(0.15f, qwertyCells.first { it.keyId == "shift" }.widthFraction, 0.001f)
        assertEquals(0.15f, qwertyCells.first { it.keyId == "delete" }.widthFraction, 0.001f)
    }

    @Test
    fun deletePreviewLabelMatchesRealKeyIconOffRules() {
        val noIconDefault = KeyCustomStyleConfig.EMPTY.withDeleteStyle(showIcon = false)
        assertNull("无 inputSettings 时不强行兜底「清空」", resolveDeletePreviewLabel(noIconDefault))
        assertNull(
            "隐藏功能键提示字时应留空",
            resolveDeletePreviewLabel(noIconDefault, KeyboardInputPreferences(hideFunctionKeyHints = true)),
        )
        assertEquals(
            "清空",
            resolveDeletePreviewLabel(noIconDefault, KeyboardInputPreferences(hideFunctionKeyHints = false)),
        )
        assertNull(
            "显式输入空格表示留空",
            resolveDeletePreviewLabel(
                KeyCustomStyleConfig.EMPTY.withDeleteStyle(label = " ", showIcon = false),
                KeyboardInputPreferences(hideFunctionKeyHints = false),
            ),
        )
        assertEquals(
            "删",
            resolveDeletePreviewLabel(
                KeyCustomStyleConfig.EMPTY.withDeleteStyle(label = "删", showIcon = false),
                KeyboardInputPreferences(hideFunctionKeyHints = true),
            ),
        )
        assertNull(
            "删除键上滑改为无动作时不应显示「清空」",
            resolveDeletePreviewLabel(
                noIconDefault,
                KeyboardInputPreferences(
                    hideFunctionKeyHints = false,
                    deleteSwipeTop = com.kingzcheung.xime.ui.keyboard.DeleteSwipeAction.NONE,
                ),
            ),
        )
    }
}
