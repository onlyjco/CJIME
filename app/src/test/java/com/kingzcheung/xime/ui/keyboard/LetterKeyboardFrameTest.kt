package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.*
import org.junit.Test

class LetterKeyboardFrameTest {
    private val standard = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").map { it.map(Char::toString) }
    private val fourteen = listOf(listOf("qw", "er", "ty", "ui", "op"),
        listOf("as", "df", "gh", "jk", "l"), listOf("zx", "cv", "bn", "m"))
    private val seventeen = listOf(listOf("q", "we", "rt", "yu", "i", "op"),
        listOf("a", "sd", "fg", "h", "jk", "l"), listOf("z", "xc", "v", "bn", "m"))
    private val eighteen = listOf(listOf("q", "we", "rt", "y", "u", "io", "p"), seventeen[1], seventeen[2])
    private val custom = listOf(listOf("qw", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "df", "g", "h", "j", "k", "l"), listOf("z", "x", "cv", "b", "n", "m"))
    private val cyletix = listOf("qwdrf;jkyp", "asetghliou", "zxcvbnm").map { it.map(Char::toString) }
    private val spareAtTop = listOf(standard[0].filterNot { it == "e" }, standard[1] + "e", standard[2])
    private val spareAtBottom = listOf(standard[0], standard[1] + "z", standard[2].filterNot { it == "z" })
    private val families = listOf(standard, fourteen, seventeen, eighteen, custom, standard.map { it.reversed() },
        cyletix, spareAtTop, spareAtBottom)

    @Test fun familyComesFromCompleteLettersAndRowSpansNotNumberOfButtonsOrSchemaName() {
        families.forEach { rows ->
            val before = rows.map { it.toList() }
            val frame = requireNotNull(letterKeyboardFrame(rows))
            assertEquals(10f, frame.columns, 0f)
            assertEquals(rows.map { row -> row.sumOf(String::length) }, frame.rowUnits)
            assertEquals(before, rows) // inspection cannot reorder user letters or rewrite groups
            assertEquals(10f, letterKeyboardColumns(rows, false), 0f)
            assertEquals(QwertyBottomRowWeights.Standard, letterKeyboardBottomRow(rows, false))
        }
        for (other in listOf(List(3) { List(3) { "abc" } }, listOf(listOf("あ", "か", "さ")),
            listOf(listOf("1", "2", "3")), standard.dropLast(1), standard.map { row -> row.map { "a" } },
            listOf(standard[0].drop(2), standard[1] + standard[0].take(2), standard[2]),
            listOf(standard[0] + "a", standard[1].drop(1), standard[2]),
            listOf(standard[0], standard[1] + "_", standard[2]))) {
            assertNull(letterKeyboardFrame(other))
            assertNull(standardLetterRowGeometry(other, 98.4f, true, false))
        }
    }

    @Test fun narrowTransitionAndWideFramesHaveContinuousOffsetsAndBoundedRows() {
        for (rows in families) {
            for (step in 200..1600) {
                val cell = step / 10f
                val frame = letterKeyboardFrame(rows)!!
                val g = standardLetterRowGeometry(rows, cell, true, false)!!
                val start = g.middleRowInsetDp / cell
                assertEquals((10 - frame.rowUnits[1]).toFloat(),
                    (g.middleRowInsetDp + g.middleRowEndInsetDp) / cell, .0001f)
                assertEquals(frame.rowUnits[2].toFloat(), g.bottomLetterWeight, 0f)
                assertEquals(10f, g.outerKeyWeight + g.bottomLetterWeight + g.deleteKeyWeight, .0001f)
                assertTrue(g.outerKeyWeight > 0f && g.deleteKeyWeight > 0f && g.bottomLetterWeight > 0f)
                assertTrue(g.middleRowInsetDp >= 0f && g.middleRowEndInsetDp >= 0f)
                assertEquals((10 - frame.rowUnits[2]) * .5f, g.outerKeyWeight, 0f)
                assertEquals((10 - frame.rowUnits[2]) * .5f, g.deleteKeyWeight, 0f)
                assertEquals((10 - frame.rowUnits[1]) * .5f, start, .0001f)
            }
            assertNull(standardLetterRowGeometry(rows, 100f, true, true))
        }
    }

    @Test fun qwertyBottomRowAbsorbsDeltasIntoSpaceAndKeepsEnterWidth() {
        val bottom = QwertyBottomRowWeights.Standard
        // 123 调到回车宽度（1.70）：回车仍保持 1.70，差值 0.50 由空格吸收，总权重守恒 10.0。
        val matchEnter = resolveQwertyBottomRowWeights(
            bottom = bottom,
            symbolVisible = true,
            numberVisible = true,
            commaVisible = true,
            periodVisible = true,
            languageVisible = true,
            symbolScale = 1f,
            numberScale = 1.7f / bottom.mode,
            commaScale = 1f,
            periodScale = 1f,
            languageScale = 1f,
            enterScale = 1f,
        )
        assertEquals(10f, matchEnter.symbol + matchEnter.number + matchEnter.comma + matchEnter.space + matchEnter.period + matchEnter.language + matchEnter.enter, 0.0001f)
        assertEquals(1.7f, matchEnter.number, 0.0001f)
        assertEquals(1.7f, matchEnter.enter, 0.0001f)
        assertEquals(1.2f, matchEnter.symbol, 0.0001f)
        assertEquals(2.4f, matchEnter.space, 0.0001f)

        // 123 调到 1.50：占整排 15.0%，可与上排 Shift 精确对齐。
        val matchShift = resolveQwertyBottomRowWeights(
            bottom = bottom,
            symbolVisible = true,
            numberVisible = true,
            commaVisible = true,
            periodVisible = true,
            languageVisible = true,
            symbolScale = 1f,
            numberScale = 1.5f / bottom.mode,
            commaScale = 1f,
            periodScale = 1f,
            languageScale = 1f,
            enterScale = 1f,
        )
        assertEquals(1.5f, matchShift.number, 0.0001f)
        assertEquals(1.7f, matchShift.enter, 0.0001f)
        assertEquals(2.6f, matchShift.space, 0.0001f)

        // 极端放大：空格触底 1.0f 后非空格键等比缩减，总和仍守恒 10.0。
        val overflow = resolveQwertyBottomRowWeights(
            bottom = bottom,
            symbolVisible = true,
            numberVisible = true,
            commaVisible = true,
            periodVisible = true,
            languageVisible = true,
            symbolScale = 2f,
            numberScale = 2f,
            commaScale = 2f,
            periodScale = 2f,
            languageScale = 2f,
            enterScale = 2f,
        )
        assertEquals(1f, overflow.space, 0.0001f)
        assertEquals(10f, overflow.symbol + overflow.number + overflow.comma + overflow.space + overflow.period + overflow.language + overflow.enter, 0.0001f)

        // 手动调节空格倍率：在解算后的默认空格基准上乘 spaceScale。
        val scaledSpace = resolveQwertyBottomRowWeights(
            bottom = bottom,
            symbolVisible = true,
            numberVisible = true,
            commaVisible = true,
            periodVisible = true,
            languageVisible = true,
            symbolScale = 1f,
            numberScale = 1f,
            commaScale = 1f,
            periodScale = 1f,
            languageScale = 1f,
            enterScale = 1f,
            spaceScale = 1.2f,
        )
        assertEquals(2.9f * 1.2f, scaledSpace.space, 0.0001f)

        // 其余键把空格挤到下限 1.0f 后，若用户显式调空格倍率，应按默认空格基准 2.9f 缩放而非锁死在 1.0f。
        val squeezedThenScaled = resolveQwertyBottomRowWeights(
            bottom = bottom,
            symbolVisible = true,
            numberVisible = true,
            commaVisible = true,
            periodVisible = true,
            languageVisible = true,
            symbolScale = 2f,
            numberScale = 2f,
            commaScale = 2f,
            periodScale = 2f,
            languageScale = 2f,
            enterScale = 2f,
            spaceScale = 1.2f,
        )
        assertEquals(2.9f * 1.2f, squeezedThenScaled.space, 0.0001f)
    }

    @Test fun nineGridNumberAndSymbolBottomRowsAbsorbIntoElasticSlots() {
        val t9 = resolveNineGridBottomRowWeights(
            showNumber = true, showLanguage = true,
            numberScale = 1.5f, languageScale = 1f,
        )
        assertEquals(4f, t9.number + t9.language + t9.space, 0.0001f)
        assertEquals(1.5f, t9.number, 0.0001f)
        assertEquals(1f, t9.language, 0.0001f)
        assertEquals(1.5f, t9.space, 0.0001f)

        val num = numberKeyboardWeights()
        val numW = resolveNumberBottomRowWeights(
            baseMode1 = num.bottomMode1, baseMode2 = num.bottomMode2, baseZero = num.zero,
            baseFourth = num.fourthBottom, baseEnter = num.enter,
            mode1Scale = 1.2f, mode2Scale = 1f, zeroScale = 1f, fourthScale = 1f, enterScale = 1f,
        )
        assertEquals(6f, numW.mode1 + numW.mode2 + numW.zero + numW.fourth + numW.enter, 0.0001f)
        assertEquals(1.2f, numW.mode1, 0.0001f)
        assertEquals(num.bottomMode2, numW.mode2, 0.0001f)
        assertEquals(num.enter, numW.enter, 0.0001f)
        assertEquals(num.zero - 0.2f, numW.zero, 0.0001f)

        val symW = resolveSymbolBottomRowWeights(
            baseBack = 1f, baseNumber = 1f, baseStrip = 3f, baseEnter = 1f,
            backScale = 1.3f, numberScale = 1.2f, stripScale = 1f, enterScale = 1f,
        )
        assertEquals(6f, symW.back + symW.number + symW.strip + symW.enter, 0.0001f)
        assertEquals(1.3f, symW.back, 0.0001f)
        assertEquals(1.2f, symW.number, 0.0001f)
        assertEquals(1f, symW.enter, 0.0001f)
        assertEquals(2.5f, symW.strip, 0.0001f)
    }

    @Test fun fourteenMMatchesQwertyWithoutStagger() {
        val phone = standardLetterRowGeometry(fourteen, 40f, false, false)!!
        assertEquals(0f, fourteenMBorrowedWeight(phone.outerKeyWeight, phone.deleteKeyWeight), 0f)
        val tablet = standardLetterRowGeometry(fourteen, 98.4f, false, false)!!
        assertEquals(0f, fourteenMBorrowedWeight(tablet.outerKeyWeight, tablet.deleteKeyWeight), 0f)
    }

    @Test fun defaultAndTallResizedFramesShareAllGapsRowsAndBottomBoundaries() {
        for (width in listOf(220f, 360f, 800f, 1000f, 1600f))
            for (height in listOf(180f, 260f, 500f, 900f)) for (floating in listOf(false, true)) {
                val policy = KeyVisualPolicy.Qwerty.copy(maxKeyWidth = Float.MAX_VALUE)
                val expected = keyboardGridMetrics(policy, width, height, 10f,
                    allowShrink = floating, growthSpacing = null to null)
                val referenceBottom = candidateQwertyGeometry(standard, false, false, false)
                for (rows in families) {
                    val actual = keyboardGridMetrics(policy, width, height, letterKeyboardColumns(rows, false),
                        allowShrink = floating, growthSpacing = null to null)
                    assertEquals(expected, actual)
                    val bottom = candidateQwertyGeometry(rows, false, true, false)
                    assertEquals(referenceBottom, bottom)
                    assertEquals(.17f * (width - actual.gutterX * 2),
                        bottom.deleteWidth(width - actual.gutterX * 2), .001f)
                }
            }
    }

    /** 「合并键均匀排布」关：与 26 键键缝严格对齐，合并键占字母数个格；26 键、非加权行每键一份。 */
    @Test fun strictSpanIsLetterCount() {
        (families.flatten().flatten()).forEach { key ->
            assertEquals(key.length.toFloat(), letterKeySpan(key, weighted = true), 0f)
            assertEquals(1f, letterKeySpan(key, weighted = false, evenMerged = true), 0f)
        }
    }

    /**
     * 打开后合并键只比单字母键宽三分之一（参考图里 WE 键帽约是 Q 的 1.32 倍）。
     * 整行宽度仍是 26 键网格给这一行的那份，单字母键因此变宽：18 键第一行 Q 从 1 格到 1.25 格，WE 从 2 格到 1.67 格。
     */
    @Test fun evenSpanNarrowsMergedKeysAndWidensSingles() {
        assertEquals(1f, letterKeySpan("q", true, evenMerged = true), 0f)
        assertEquals(4f / 3f, letterKeySpan("we", true, evenMerged = true), 1e-6f)
        val row = eighteen[0]
        val units = row.sumOf { it.length }.toFloat()
        val spans = row.map { letterKeySpan(it, true, evenMerged = true) }
        val widths = spans.map { it / spans.sum() * units }
        assertEquals(10f, widths.sum(), 1e-4f)
        assertEquals(1.25f, widths[row.indexOf("q")], 1e-4f)
        assertEquals(1.25f * 4f / 3f, widths[row.indexOf("we")], 1e-4f)
        // 每排单字母键宽度接近：第一排 1.25 格，第二排 9/7 格，第三排 7/(17/3) 格，差不到 5%。
        val singles = eighteen.map { r ->
            val s = r.map { letterKeySpan(it, true, evenMerged = true) }
            r.sumOf { it.length } / s.sum()
        }
        assertTrue(singles.max() / singles.min() < 1.05f)
    }

    /** 自建布局按住 Ctrl 拆开合并键：调过宽度的合并键按调过的格数对半分，其余键不变（用户 11-17）。 */
    @Test fun customSplitUsesAdjustedWidths() {
        val row = listOf("q", "we", "rt", "y", "u", "io", "p")
        val split = splitPairSpans(row, false, mapOf("we" to 3f, "p" to 0.5f))
        assertEquals(listOf(1f, 1.5f, 1.5f, 1f, 1f, 1f, 1f, 1f, 1f, 0.5f), split)
    }

    /** 14 键大写时拆键：均匀排布下拆开的两个字母各占合并键的一半，每个字母的左边缘与拆开前同位；严格对齐时各 1 份。 */
    @Test fun fourteenSplitKeepsLetterPositions() {
        fourteen.forEach { row ->
            for (even in listOf(false, true)) {
                val whole = row.map { letterKeySpan(it, true, even) }
                val split = splitPairSpans(row, even)
                assertEquals(whole.sum(), split.sum(), 1e-5f)
                val letterStarts = mutableListOf<Float>()
                var x = 0f
                row.forEachIndexed { i, key -> key.forEachIndexed { j, _ -> letterStarts += x + whole[i] / key.length * j }; x += whole[i] }
                val splitStarts = split.runningFold(0f) { acc, w -> acc + w }.dropLast(1)
                letterStarts.zip(splitStarts).forEach { (a, b) -> assertEquals(a, b, 1e-5f) }
                if (!even) split.forEach { assertEquals(1f, it, 0f) }
            }
        }
        // 第二排 as df gh jk l：l 从 1/9 行宽变成 1/(4×4/3+1)。
        val spans = fourteen[1].map { letterKeySpan(it, true, true) }
        assertEquals(1f / (16f / 3f + 1f), spans.last() / spans.sum(), 1e-5f)
    }

    @Test fun fourteenHomeRowLastKeyReachesEdgeOnlyWhenStrict() {
        // 严格对齐：l 画到行尾，与 p 右边对齐。
        assertTrue(fourteenHomeRowLastKeyToEdge(true, fourteen[1], evenMerged = false))
        // 均匀排布：l 右边留空和 a 左边一样宽。
        assertFalse(fourteenHomeRowLastKeyToEdge(true, fourteen[1], evenMerged = true))
        // Shift 拆开后最后一个仍是 l，规则相同。
        val split = fourteen[1].flatMap { k -> if (k.length == 2) listOf(k.take(1), k.drop(1)) else listOf(k) }
        assertTrue(fourteenHomeRowLastKeyToEdge(true, split, evenMerged = false))
        assertFalse(fourteenHomeRowLastKeyToEdge(true, split, evenMerged = true))
        // 末尾是合并键、或不是 14 键，都不画到行尾。
        assertFalse(fourteenHomeRowLastKeyToEdge(true, listOf("as", "df", "gh", "jkl"), evenMerged = false))
        assertFalse(fourteenHomeRowLastKeyToEdge(false, standard[1], evenMerged = false))
    }

    @Test
    fun evenMergedFourteenKeyHomeRowGapsAreEqualOnStaggeredTablets() {
        // 平板 26 键第二排错位：左 16、右 48。均匀排布的 14 键两边各 32，总留空不变。
        assertEquals(32f to 32f, fourteenHomeRowInsets(true, evenMerged = true, start = 16f, end = 48f))
        // 严格对齐、或不是 14 键，照旧。
        assertEquals(16f to 48f, fourteenHomeRowInsets(true, evenMerged = false, start = 16f, end = 48f))
        assertEquals(16f to 48f, fourteenHomeRowInsets(false, evenMerged = true, start = 16f, end = 48f))
    }
}
