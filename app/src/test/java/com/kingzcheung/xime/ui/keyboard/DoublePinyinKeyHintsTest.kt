package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.settings.DoublePinyinScheme
import org.junit.Assert.*
import org.junit.Test

class DoublePinyinKeyHintsTest {
    private val flypy = doublePinyinKeyHints(DoublePinyinScheme.FLYPY)

    @Test fun flypyKeysShowTheirInitialsAndFinals() {
        assertEquals(DoublePinyinKeyHint("zh", listOf("ü", "ui")), flypy['v'])
        assertEquals(DoublePinyinKeyHint("sh", emptyList()), flypy['u'])
        assertEquals(DoublePinyinKeyHint(null, listOf("ong", "iong")), flypy['s'])
        assertEquals(DoublePinyinKeyHint(null, listOf("ue", "üe")), flypy['t'])
        assertEquals(DoublePinyinKeyHint(null, listOf("uo")), flypy['o'])
        // a、e 键只代表自己：键上已经写着，不再写一遍。
        assertNull(flypy['a'])
        assertNull(flypy['e'])
    }

    @Test fun sameContentAsTheKeyMapOnTheSchemePage() {
        for (scheme in DoublePinyinScheme.BUILTINS) {
            val hints = doublePinyinKeyHints(scheme)
            for ((key, labels) in scheme.keyLabels()) {
                val expected = labels.second.map { it.replace('v', 'ü') }.filter { it != key.toString() }
                assertEquals("${scheme.id} $key", labels.first, hints[key]?.initial)
                assertEquals("${scheme.id} $key", expected, hints[key]?.finals.orEmpty())
            }
        }
        assertEquals(listOf("ing"), doublePinyinKeyHints(DoublePinyinScheme.BUILTINS.single { it.usesSemicolon })[';']?.finals)
    }

    @Test fun singleAndMergedLetterKeysOfEitherCaseGetAHint() {
        assertEquals(flypy['v'], flypy.forKey("V"))
        assertEquals(flypy['v'], flypy.forKey("v"))
        // 14 键 / 自定义合键合并两字母的声母与韵母
        assertEquals(DoublePinyinKeyHint(null, listOf("iu", "ei")), flypy.forKey("qw"))
        assertEquals(DoublePinyinKeyHint("zh", listOf("ao", "ü", "ui")), flypy.forKey("CV"))
        val shoudao = doublePinyinKeyHints(DoublePinyinScheme.SHOUDAO)
        assertEquals(DoublePinyinKeyHint("sh", listOf("ie")), shoudao.forKey("er"))
        assertNull(flypy.forKey("abc"))
        assertNull(flypy.forKey("，"))
    }

    @Test fun everyLetterAndMergedKeyHidesDefaultCornerLabels() {
        // 开着键位提示时单字母和双字母合键都走双拼注音排布（有角标时由 DoublePinyinCornerFace 分层排开）。
        for (key in listOf("a", "e", "E", "v", "z", "x", "c", "qw", "ER")) assertTrue(key, flypy.hidesCornerLabels(key))
        // 功能键、标点、数字和三字母串照常画。
        for (key in listOf("abc", "，", "1", ";")) assertFalse(key, flypy.hidesCornerLabels(key))
        // 微软双拼的分号键代表 ing，按字母键算。
        assertTrue(doublePinyinKeyHints(DoublePinyinScheme.BUILTINS.single { it.usesSemicolon }).hidesCornerLabels(";"))
    }

    @Test fun finalsFitOnOneLineUnlessTheyWouldShrinkTooMuch() {
        // 手机竖屏一个字母键约 34×46 dp，韵母区占键高的 42%。
        val short = fitDoublePinyinFinals(listOf("uo"), 28f, 46f * 0.42f, 10f, 1f)!!
        assertEquals(listOf("uo"), short.lines)
        assertEquals(10f, short.fontSp, 0.01f)
        val long = fitDoublePinyinFinals(listOf("iang", "uang"), 28f, 46f * 0.42f, 10f, 1f)!!
        assertEquals(listOf("iang", "uang"), long.lines)
        assertTrue(long.fontSp <= 10f && long.heightDp <= 46f * 0.42f + 0.01f)
        // 平板宽键放得下就一行。
        val wide = fitDoublePinyinFinals(listOf("iang", "uang"), 70f, 60f * 0.42f, 10f, 1f)!!
        assertEquals(listOf("iang uang"), wide.lines)
        // 系统字号放大时字号相应变小，仍放得下。
        val scaled = fitDoublePinyinFinals(listOf("ong", "iong"), 28f, 46f * 0.42f, 10f, 1.3f)!!
        assertTrue(scaled.lines.maxOf { it.length } * 0.58f * scaled.fontSp * 1.3f <= 28.01f || scaled.fontSp == 6f)
        assertNull(fitDoublePinyinFinals(emptyList(), 28f, 20f, 10f, 1f))
    }

    /** 键面上的上角标：26 键默认（xime.yaml qwerty 段）和「Z X C V 改成撤销/剪切/复制/粘贴」。 */
    private val defaultUp = ("qwertyuiop".toList().zip("1234567890".map(Char::toString)) +
        "asdfghjklzxcvbnm".toList().zip(listOf("～", "／", "：", "；", "“", "”", "－", "（", "）", "＊", "＠", "、", "？", "！", "％", "＃"))).toMap()
    private val editUp = mapOf('z' to "撤销", 'x' to "剪切", 'c' to "复制", 'v' to "粘贴")

    /** 互不重叠：上层两段、下层两段各自放得下；未借用顶区时三层高度之和不超键高，借用顶区时主字母与顶角水平留足间距且不超上下边界。 */
    private fun assertNoOverlap(name: String, hint: DoublePinyinKeyHint?, up: String?, down: String?,
                                w: Float, h: Float, fs: Float, l: DoublePinyinCornerLayout, labelChars: Int = 1) {
        val inner = w - 2 * CORNER_SIDE_PADDING_DP
        val top = (cornerTextEm(hint?.initial) + cornerTextEm(up)) * l.topSp * fs +
            (if (hint?.initial != null && up != null) 3f else 0f)
        assertTrue("$name 上层 $top > $inner", top <= inner + 0.01f)
        val letterTop = h / 2f + l.letterOffsetDp - l.letterSp * 1.2f * fs / 2f
        val letterBottom = letterTop + l.letterSp * 1.2f * fs
        if (l.topClearanceBorrowed) {
            val leftOccupied = if (hint?.initial.isNullOrEmpty()) 0f
                else CORNER_SIDE_PADDING_DP + cornerTextEm(hint?.initial) * l.topSp * fs + 4f
            val rightOccupied = if (up.isNullOrEmpty()) 0f
                else CORNER_SIDE_PADDING_DP + cornerTextEm(up) * l.topSp * fs + 4f
            val letterHalfW = (labelChars * 0.72f * l.letterSp * fs) / 2f
            assertTrue("$name 顶区水平间距", maxOf(leftOccupied, rightOccupied) <= w / 2f - letterHalfW + 0.01f)
            assertTrue("$name 字母离顶边", letterTop >= 2f + LETTER_CLEARANCE_DP - 0.01f)
            assertTrue("$name 字母离下层", h - l.bottomBandDp - letterBottom >= 0.99f)
        } else {
            assertTrue("$name 三层高度", l.topBandDp + l.letterSp * 1.2f * fs + l.bottomBandDp + 2 * LETTER_CLEARANCE_DP <= h + 0.01f)
        }
        assertTrue("$name 上层行高", 2f + l.topSp * 1.2f * fs <= l.topBandDp + 0.01f)
        val finalsW = l.finals?.lines?.maxOf { cornerTextEm(it) } ?.times(l.finals.fontSp * fs) ?: 0f
        val bottom = cornerTextEm(down) * l.downSp * fs + (if (down != null && l.finals != null) 3f else 0f) + finalsW
        assertTrue("$name 下层 $bottom > $inner", bottom <= inner + 0.01f)
        assertTrue("$name 韵母高", (l.finals?.heightDp ?: 0f) <= l.bottomBandDp + 0.01f)
        if (down != null) assertTrue("$name 下角标高", 2f + l.downSp * 1.2f * fs <= l.bottomBandDp + 0.01f)
        assertTrue("$name 字号", l.topSp >= 6f && l.downSp >= 6f && (l.finals?.fontSp ?: 6f) >= 6f && l.letterSp >= MIN_LETTER_SP)
        assertEquals(l.finals != null && down != null, l.finalsAtEnd)
    }

    @Test fun keyHintsAndCornersShareTheKeyWithoutOverlapOnPhoneAndTablet() {
        // 手机竖屏约 34×46 dp（角标 9sp、字母 18sp），平板横屏约 80×58 dp；系统字号 1.0 和 1.15。
        val sizes = listOf(Triple(34f, 46f, 1f), Triple(34f, 50f, 1.15f), Triple(80f, 58f, 1f), Triple(80f, 58f, 1.15f))
        for (scheme in DoublePinyinScheme.BUILTINS) {
            val hints = doublePinyinKeyHints(scheme)
            for ((w, h, fs) in sizes) for (edit in listOf(false, true)) for (key in ('a'..'z') + ';') {
                if (key == ';' && !scheme.usesSemicolon) continue
                val up = (if (edit) editUp[key] else null) ?: defaultUp[key]
                val name = "${scheme.id} $key ${w}x$h fs=$fs edit=$edit"
                val layout = fitDoublePinyinWithCorners(hints[key]?.initial, hints[key]?.finals.orEmpty(), up, null,
                    w, h, 9f, 18f, fs)
                assertNotNull("$name 放不下", layout)
                assertNoOverlap(name, hints[key], up, null, w, h, fs, layout!!)
                // 平板上字母、角标都是原字号。
                if (w >= 80f && fs == 1f) assertTrue(name, layout.letterSp == 18f && (edit || layout.topSp == 9f))
                // 字母框上下都离开角标层 1dp（未借用顶部空白时离 topBandDp，借用时已在 assertNoOverlap 校验水平间距与顶边间距）。
                val letterTop = h / 2f + layout.letterOffsetDp - layout.letterSp * 1.2f * fs / 2f
                val letterBottom = letterTop + layout.letterSp * 1.2f * fs
                if (!layout.topClearanceBorrowed) {
                    assertTrue("$name 字母离上层", letterTop - layout.topBandDp >= 0.99f)
                }
                assertTrue("$name 字母离下层", h - layout.bottomBandDp - letterBottom >= 0.99f)
            }
        }
    }

    @Test fun numberRowKeysStillShowHintsAndCorners() {
        // 开着数字行，手机竖屏字母键约 34×38 dp（键盘总高不变，多 0.8 排）：多数键角标和键位提示都在，缩小也不重叠
        // （11-30 群友：开数字行后角标全没了）。韵母要排两行的小鹤 s（ong iong）太矮，仍退回只画键位提示。
        val hints = doublePinyinKeyHints(DoublePinyinScheme.FLYPY)
        var shown = 0
        for (key in 'a'..'z') {
            val layout = fitDoublePinyinWithCorners(hints[key]?.initial, hints[key]?.finals.orEmpty(), defaultUp[key], null,
                34f, 38f, 9f, 18f, 1f) ?: continue
            assertNoOverlap("$key 34x38", hints[key], defaultUp[key], null, 34f, 38f, 1f, layout)
            shown++
        }
        assertTrue("开数字行时放得下的键 $shown", shown >= 24)
    }

    @Test fun downCornersShrinkOrFallBackButNeverOverlap() {
        val flypyKeys = doublePinyinKeyHints(DoublePinyinScheme.FLYPY)
        for (down in listOf("'", "撤", "撤销", "金钅𠂊勺")) for ((w, h) in listOf(34f to 46f, 80f to 58f)) for (key in 'a'..'z') {
            val hint = flypyKeys[key]
            val layout = fitDoublePinyinWithCorners(hint?.initial, hint?.finals.orEmpty(), defaultUp[key], down, w, h, 9f, 18f, 1f)
                ?: continue // 放不下时这个键只画键位提示，不画角标，也不重叠。
            assertNoOverlap("$key $down ${w}x$h", hint, defaultUp[key], down, w, h, 1f, layout)
        }
        // 平板上一个字的下角标都放得下。
        for (key in 'a'..'z') assertNotNull(key.toString(), fitDoublePinyinWithCorners(flypyKeys[key]?.initial,
            flypyKeys[key]?.finals.orEmpty(), defaultUp[key], "撤", 80f, 58f, 9f, 18f, 1f))
        // 太小的键（短边 20dp）放不下就退回。
        assertNull(fitDoublePinyinWithCorners("zh", listOf("iang", "uang"), "粘贴", "撤销", 20f, 24f, 9f, 18f, 1f))
    }

    @Test fun mainLetterSizeRespondsToFontScaleInDoublePinyinWithCorners() {
        // 手机竖屏 34×46dp 键帽上，主字号从 14sp -> 18sp -> 21.5sp 时，双拼同显下的 letterSp 应真实递增且不重叠。
        val hint = flypy['o']!! // 单行韵母 uo
        val small = fitDoublePinyinWithCorners(hint.initial, hint.finals, "9", "(", 34f, 46f, 9f, 14f, 1f)!!
        val normal = fitDoublePinyinWithCorners(hint.initial, hint.finals, "9", "(", 34f, 46f, 9f, 18f, 1f)!!
        val large = fitDoublePinyinWithCorners(hint.initial, hint.finals, "9", "(", 34f, 46f, 9f, 21.5f, 1f)!!
        assertNoOverlap("o small", hint, "9", "(", 34f, 46f, 1f, small)
        assertNoOverlap("o normal", hint, "9", "(", 34f, 46f, 1f, normal)
        assertNoOverlap("o large", hint, "9", "(", 34f, 46f, 1f, large)
        assertTrue("expected small(${small.letterSp}) < normal(${normal.letterSp})", small.letterSp < normal.letterSp - 1f)
        assertTrue("expected normal(${normal.letterSp}) < large(${large.letterSp})", normal.letterSp < large.letterSp - 1f)
    }

    @Test fun fourteenKeyGhKeepsFullLetterSizeWithTwoLineFinals() {
        // 14 键双拼 GH：两行韵母（ing uai / ong iong）+ 右上角 8，在 66x46dp 宽键上应借用顶部中间空白保持与 DF 相同的满字号。
        val ghHint = DoublePinyinKeyHint(initial = null, finals = listOf("ing", "uai", "ong", "iong"))
        val dfHint = DoublePinyinKeyHint(initial = null, finals = listOf("ao", "eng"))
        val gh = fitDoublePinyinWithCorners(ghHint.initial, ghHint.finals, "8", null, 66f, 46f, 9f, 18f, 1f, labelChars = 2)!!
        val df = fitDoublePinyinWithCorners(dfHint.initial, dfHint.finals, "7", "@", 66f, 46f, 9f, 18f, 1f, labelChars = 2)!!
        assertNoOverlap("14-key GH", ghHint, "8", null, 66f, 46f, 1f, gh, labelChars = 2)
        assertNoOverlap("14-key DF", dfHint, "7", "@", 66f, 46f, 1f, df, labelChars = 2)
        assertEquals(18f, df.letterSp, 0.01f)
        assertEquals(18f, gh.letterSp, 0.01f)
        assertTrue("GH 应保持两行清晰韵母", (gh.finals?.lines?.size ?: 0) == 2)
    }

    @Test fun lxsq17XKeyStaysAlignedWithNeighborsAcrossHintSizes() {
        // 乱序十七 x 键（o ü uan uai + 右上 5 + 左下 %）在最小角标字号与默认字号下都不应退回无角标模式，
        // 且主字母高度与同排 b 键（ao iong）对齐。
        val xFinals = listOf("o", "ü", "uan", "uai")
        val bFinals = listOf("ao", "iong")
        for (hintSp in listOf(6f, 7f, 9f)) {
            val xLayout = fitDoublePinyinWithCorners(null, xFinals, "5", "%", 56f, 52f, hintSp, 20f, 1f, labelChars = 1)
            val bLayout = fitDoublePinyinWithCorners(null, bFinals, "4", "/", 56f, 52f, hintSp, 20f, 1f, labelChars = 1)
            assertNotNull("hintSp=$hintSp x 不应退回无角标", xLayout)
            assertNotNull("hintSp=$hintSp b 应能排版", bLayout)
            assertNoOverlap("lxsq17 x hint=$hintSp", DoublePinyinKeyHint(null, xFinals), "5", "%", 56f, 52f, 1f, xLayout!!)
            val drift = kotlin.math.abs(xLayout.letterOffsetDp - bLayout!!.letterOffsetDp)
            assertTrue("hintSp=$hintSp x 与 b 偏移过大: drift=$drift (x=${xLayout.letterOffsetDp}, b=${bLayout.letterOffsetDp})", drift <= 4f)
        }
    }

    @Test fun lxsq17XKeyStaysSingleLineAndAlignedOnFloatingKeyboardWidth() {
        // 悬浮键盘键帽更窄（46~52dp）：x 键（o ü uan uai + 右上 5 + 左下 %）应优先紧凑单行排布，
        // 主字母与同排 b 键（ao iong）严格齐平，不提前折行把 x 顶歪。
        val xFinals = listOf("o", "ü", "uan", "uai")
        val bFinals = listOf("ao", "iong")
        for (widthDp in listOf(46f, 48f, 52f)) {
            val xLayout = fitDoublePinyinWithCorners(null, xFinals, "5", "%", widthDp, 48f, 9f, 20f, 1f, labelChars = 1)!!
            val bLayout = fitDoublePinyinWithCorners(null, bFinals, "4", "/", widthDp, 48f, 9f, 20f, 1f, labelChars = 1)!!
            assertNoOverlap("floating lxsq17 x w=$widthDp", DoublePinyinKeyHint(null, xFinals), "5", "%", widthDp, 48f, 1f, xLayout)
            assertEquals("w=$widthDp x 应保持单行韵母", 1, xLayout.finals?.lines?.size)
            assertEquals("w=$widthDp x 与 b 主字垂直偏移应齐平", bLayout.letterOffsetDp, xLayout.letterOffsetDp, 0.01f)
        }
    }

    @Test fun floatingLxsq17PairedBracketsAndGuillemetsMatchCornerFontSize() {
        // 悬浮乱序十七同一排里单字母键（y / q）与双字母键（wz / ch）使用统一的 labelChars=2 预算，
        // 保证 ( 与 )、《 与 》以及右上数字 8 / 9 的角标字号在悬浮与常规宽度下完全一致。
        for (widthDp in listOf(46f, 48f, 52f, 56f)) {
            val yLayout = fitDoublePinyinWithCorners(null, listOf("eng", "ing"), "8", "(", widthDp, 46f, 9.5f, 20f, 1f, labelChars = 2)!!
            val wzLayout = fitDoublePinyinWithCorners(null, listOf("e"), "9", ")", widthDp, 46f, 9.5f, 20f, 1f, labelChars = 2)!!
            val chLayout = fitDoublePinyinWithCorners(null, listOf("ui", "iang"), "!", "《", widthDp, 46f, 9.5f, 20f, 1f, labelChars = 2)!!
            val qLayout = fitDoublePinyinWithCorners(null, listOf("ian", "uang"), ":", "》", widthDp, 46f, 9.5f, 20f, 1f, labelChars = 2)!!
            assertEquals("w=$widthDp ( 与 ) 下角标字号应一致", yLayout.downSp, wzLayout.downSp, 0.01f)
            assertEquals("w=$widthDp 8 与 9 上角标字号应一致", yLayout.topSp, wzLayout.topSp, 0.01f)
            assertEquals("w=$widthDp 《 与 》 下角标字号应一致", chLayout.downSp, qLayout.downSp, 0.01f)
            assertEquals("w=$widthDp ! 与 : 上角标字号应一致", chLayout.topSp, qLayout.topSp, 0.01f)
        }
    }

    @Test fun explicitCornerScaleChangesCornerSizeOnLxsq17WithoutOverlap() {
        // 乱序十七开着双拼键位提示时，用户显式调大角标字号缩放（respectHintSize = true），
        // 角标字号必须真实随设置增大，不能被保主字循环压回 6~7sp。
        val small = fitDoublePinyinWithCorners(null, listOf("eng", "ing"), "8", "(", 56f, 52f, 8f, 20f, 1f, labelChars = 2, respectHintSize = true)!!
        val medium = fitDoublePinyinWithCorners(null, listOf("eng", "ing"), "8", "(", 56f, 52f, 11f, 20f, 1f, labelChars = 2, respectHintSize = true)!!
        val large = fitDoublePinyinWithCorners(null, listOf("eng", "ing"), "8", "(", 56f, 52f, 13.5f, 20f, 1f, labelChars = 2, respectHintSize = true)!!
        assertNoOverlap("lxsq17 corner small", DoublePinyinKeyHint(null, listOf("eng", "ing")), "8", "(", 56f, 52f, 1f, small, labelChars = 2)
        assertNoOverlap("lxsq17 corner medium", DoublePinyinKeyHint(null, listOf("eng", "ing")), "8", "(", 56f, 52f, 1f, medium, labelChars = 2)
        assertNoOverlap("lxsq17 corner large", DoublePinyinKeyHint(null, listOf("eng", "ing")), "8", "(", 56f, 52f, 1f, large, labelChars = 2)
        assertTrue("Expected small(${small.topSp}) < medium(${medium.topSp})", small.topSp < medium.topSp - 1.5f)
        assertTrue("Expected medium(${medium.topSp}) < large(${large.topSp})", medium.topSp < large.topSp - 1.5f)
        assertEquals(medium.topSp, medium.downSp, 0.01f)
        assertEquals(large.topSp, large.downSp, 0.01f)
    }
}
