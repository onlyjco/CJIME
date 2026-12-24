package com.kingzcheung.xime.service

import com.kingzcheung.xime.rime.PinyinSyllableChoices
import com.kingzcheung.xime.rime.PinyinSyllableOption
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.rime.pinyinSyllableHighlightToken
import com.kingzcheung.xime.ui.keyboard.preeditSelectionRange
import com.kingzcheung.xime.ui.keyboard.sentencePreviewPreedit
import com.kingzcheung.xime.ui.keyboard.stabilizeOptionOrder
import com.kingzcheung.xime.ui.keyboard.stabilizeSyllableOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SentenceSelectionMappingTest {
    private fun session(input: String, text: String, bounds: List<Int>, start: Int, end: Int) =
        SentenceEditSession(1, "double_pinyin_flypy", RimeEngine.SentenceEditSnapshot(input, text, bounds, 1), start, end)

    @Test fun mapsSelectionToRawAndFullPinyinWithoutChangingText() {
        val selected = session("nihk", "你好", listOf(0, 2, 4), 1, 2)
        assertEquals("hk", "nihk".substring(selected.displaySelection("nihk")!!))
        assertEquals("hk", "ni'hk".substring(selected.displaySelection("ni'hk")!!))
        assertEquals("hao", "ni'hao".substring(selected.displaySelection("ni'hao")!!))
    }

    @Test fun mapsSingleLetterCodeAndRejectsUnrelatedDisplay() {
        val selected = session("hnk", "好你", listOf(0, 1, 3), 0, 1)
        assertEquals("h", "h'nk".substring(selected.displaySelection("h'nk")!!))
        assertNull(selected.displaySelection("different"))
    }
    @Test fun originalReadingsFollowTheRemainingUnchangedCode() {
        val selected = session("nihkhv", "你好回", listOf(0, 2, 4, 6), 0, 3)
        assertEquals(0, selected.originalRemainingStart("nihkhv", ""))
        assertEquals(1, selected.originalRemainingStart("hkhv", "ni"))
        assertEquals(2, selected.originalRemainingStart("hv", "nihk"))
        assertNull(selected.originalRemainingStart("hkhv", "xx"))
        assertNull(selected.originalRemainingStart("zz", "ni"))
    }

    @Test fun originalCodeMatchingIgnoresSeparators() {
        val selected = session("ni'hk'hv", "你好回", listOf(0, 3, 6, 8), 0, 3)
        assertEquals(1, selected.originalRemainingStart("hkhv", "ni"))
        assertEquals(2, selected.originalRemainingStart("hv", "ni'hk"))
    }

    @Test fun mapsMixedChineseEnglishInDoubleAndFullPinyinWithoutLeadingSpace() {
        // 小鹤双拼混输：raw="woyshelloma"，展示全拼="wo'yong hello ma"，候选="我用hello吗"
        val dpWord = session("woyshelloma", "我用hello吗", listOf(0, 2, 4, 5, 6, 7, 8, 9, 11), 2, 7)
        assertEquals("hello", "wo'yong hello ma".substring(dpWord.displaySelection("wo'yong hello ma")!!))
        assertEquals("hello", "wo'ys hello ma".substring(dpWord.displaySelection("wo'ys hello ma")!!))

        val dpSub = session("woyshelloma", "我用hello吗", listOf(0, 2, 4, 5, 6, 7, 8, 9, 11), 3, 6)
        assertEquals("ell", "wo'yong hello ma".substring(dpSub.displaySelection("wo'yong hello ma")!!))

        val dpCross = session("woyshelloma", "我用hello吗", listOf(0, 2, 4, 5, 6, 7, 8, 9, 11), 1, 4)
        assertEquals("yong he", "wo'yong hello ma".substring(dpCross.displaySelection("wo'yong hello ma")!!))

        val dpTailCn = session("woyshelloma", "我用hello吗", listOf(0, 2, 4, 5, 6, 7, 8, 9, 11), 7, 8)
        assertEquals("ma", "wo'yong hello ma".substring(dpTailCn.displaySelection("wo'yong hello ma")!!))

        // 全拼混输且英文被拆成多段（i o s）或无分隔符
        val splitEn = session("nihaoios", "你好iOS", listOf(0, 2, 5, 6, 7, 8), 2, 5)
        assertEquals("i o s", "ni'hao i o s".substring(splitEn.displaySelection("ni'hao i o s")!!))
        assertEquals("ios", "nihaoios".substring(splitEn.displaySelection("nihaoios")!!))

        val singleEnLetter = session("nihaoios", "你好iOS", listOf(0, 2, 5, 6, 7, 8), 3, 4)
        assertEquals("o", "ni'hao i o s".substring(singleEnLetter.displaySelection("ni'hao i o s")!!))

        // 含撇号缩写（raw="woysim", text="我用I'm", boundaries=[0,2,4,5,5,6]）
        val apos = session("woysim", "我用I'm", listOf(0, 2, 4, 5, 5, 6), 2, 5)
        assertEquals("im", "wo'yong im".substring(apos.displaySelection("wo'yong im")!!))
        val aposFirst = session("woysim", "我用I'm", listOf(0, 2, 4, 5, 5, 6), 2, 3)
        assertEquals("i", "wo'yong im".substring(aposFirst.displaySelection("wo'yong im")!!))
    }

    @Test fun preeditSelectionRangeMapsSyllableAndSentenceSubTokens() {
        // 展开页普通音节选择（方案 A：前缀累积）：忽略分隔符与 \u200B 折行符，从第 1 个音节连续框选到目标音节。
        val text = "mi'\u200Btian'\u200Bqu"
        assertEquals("mi", text.substring(preeditSelectionRange(text, null, syllableTokenIndex = 0)!!))
        assertEquals("mi'\u200Btian", text.substring(preeditSelectionRange(text, null, syllableTokenIndex = 1)!!))
        assertEquals("mi'\u200Btian'\u200Bqu", text.substring(preeditSelectionRange(text, null, syllableTokenIndex = 2)!!))
        assertNull(preeditSelectionRange(text, null, syllableTokenIndex = 3))

        // 局部修改：未选子音节时框 phraseRange 内第 0 个音节；继续往后选时前缀连续累积；无子音节时高亮整段。
        val owner = session("womgtqqu", "我明天去", listOf(0, 2, 4, 6, 8), 1, 3)
        val shown = "wo'ming'tian'qu"
        assertEquals("ming'tian", shown.substring(preeditSelectionRange(shown, owner, sentenceSubToken = null)!!))
        assertEquals("ming", shown.substring(preeditSelectionRange(shown, owner, sentenceSubToken = 0 to false)!!))
        assertEquals("ming'tian", shown.substring(preeditSelectionRange(shown, owner, sentenceSubToken = 1 to false)!!))
        assertEquals("ming'tian", shown.substring(preeditSelectionRange(shown, owner, sentenceSubToken = 2 to true)!!))

        // 候选栏模式局部修改保留整句与分隔符；改码时仅替换选定区间。
        assertEquals("wo'ming'tian'qu", sentencePreviewPreedit(owner, shown, "mgtq", unchanged = true))
        assertEquals("wo'xm'qu", sentencePreviewPreedit(owner, shown, "xm", unchanged = false))
    }

    @Test fun stabilizeOptionOrderFreezesSameSlotAndUpdatesOnSlotChange() {
        val a = PinyinSyllableOption(1, "qu", 4, 6, selected = false)
        val b = PinyinSyllableOption(2, "qv", 4, 6, selected = false)
        val c = PinyinSyllableOption(3, "chu", 4, 6, selected = false)
        val reordered = listOf(c.copy(selected = true), a, b)
        val stabilized = stabilizeOptionOrder(listOf(a, b, c), reordered)
        assertEquals(listOf("qu", "qv", "chu"), stabilized.map { it.pinyin })
        assertEquals(listOf(false, false, true), stabilized.map { it.selected })

        val nextSlot = listOf(PinyinSyllableOption(9, "de", 6, 8, selected = false))
        assertEquals(nextSlot, stabilizeOptionOrder(listOf(a, b, c), nextSlot))

        val prevChoices = PinyinSyllableChoices(1, "rime_ice", 10, "tianqu", 0, "", listOf(a, b, c), chosen = 2)
        val nextChoices = prevChoices.copy(engineRevision = 11, options = reordered, chosen = 3)
        val out = stabilizeSyllableOrder(prevChoices, nextChoices)!!
        assertEquals(listOf("qu", "qv", "chu"), out.options.map { it.pinyin })
        assertEquals(2, out.selectedIndex)
    }

    @Test fun pinyinSyllableHighlightTokenFollowsPrefixSelection() {
        val opt = PinyinSyllableOption(1, "mi", 0, 2, selected = false)
        val selOpt = opt.copy(selected = true)
        assertNull(pinyinSyllableHighlightToken(null))
        assertNull(pinyinSyllableHighlightToken(PinyinSyllableChoices(1, "rime_ice", 1, "m", 0, "", emptyList(), letterGroup = "mn")))
        assertNull(pinyinSyllableHighlightToken(PinyinSyllableChoices(1, "rime_ice", 1, "mi", 0, "", emptyList())))
        assertNull(pinyinSyllableHighlightToken(PinyinSyllableChoices(1, "rime_ice", 1, "mitian", 0, "", listOf(opt), chosen = 0)))
        assertEquals(0, pinyinSyllableHighlightToken(PinyinSyllableChoices(1, "rime_ice", 1, "mitian", 0, "", listOf(opt), chosen = 1)))
        assertEquals(1, pinyinSyllableHighlightToken(PinyinSyllableChoices(1, "rime_ice", 1, "mitianqu", 0, "", listOf(opt), chosen = 2)))
        assertEquals(1, pinyinSyllableHighlightToken(PinyinSyllableChoices(1, "rime_ice", 1, "mitian", 0, "", listOf(selOpt), chosen = 2)))
    }
}
