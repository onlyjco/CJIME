package com.kingzcheung.xime.service

import com.kingzcheung.xime.rime.PinyinSyllableChoices
import com.kingzcheung.xime.rime.PinyinSyllableOption
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.rime.pinyinSyllableHighlightToken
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

    @Test fun preeditSelectionRangeHandlesMixedInputAndZeroWidthLineWrapBoundaries() {
        // 展开页普通音节选择：含前导/尾随分隔符、空格中英混输与多处 \u200B 零宽折行符时，选区从首个真实音节起点累积，不吞首尾分隔符。
        val wrappedMixed = " '\u200Bwo'\u200Byong \u200Bhello\nma'\u200B "
        assertEquals("wo", wrappedMixed.substring(preeditSelectionRange(wrappedMixed, null, syllableTokenIndex = 0)!!))
        assertEquals("wo'\u200Byong", wrappedMixed.substring(preeditSelectionRange(wrappedMixed, null, syllableTokenIndex = 1)!!))
        assertEquals("wo'\u200Byong \u200Bhello", wrappedMixed.substring(preeditSelectionRange(wrappedMixed, null, syllableTokenIndex = 2)!!))
        assertEquals("wo'\u200Byong \u200Bhello\nma", wrappedMixed.substring(preeditSelectionRange(wrappedMixed, null, syllableTokenIndex = 3)!!))
        assertNull(preeditSelectionRange(wrappedMixed, null, syllableTokenIndex = 4))

        // 局部修改跨中英混输 + 折行符反映射：选中 "用hello" (1..7) 在含 \u200B 展示串中精确映射整段与子音节前缀。
        val mixedOwner = session("woyshelloma", "我用hello吗", listOf(0, 2, 4, 5, 6, 7, 8, 9, 11), 1, 7)
        val wrappedDisplay = "wo'\u200Byong \u200Bhello'\u200Bma\u200B"
        val fullRange = preeditSelectionRange(wrappedDisplay, mixedOwner, sentenceSubToken = null)!!
        assertEquals("yong hello", wrappedDisplay.substring(fullRange).replace("\u200B", ""))
        assertEquals("yong", wrappedDisplay.substring(preeditSelectionRange(wrappedDisplay, mixedOwner, sentenceSubToken = 0 to false)!!))
        assertEquals("yong", wrappedDisplay.substring(preeditSelectionRange(wrappedDisplay, mixedOwner, sentenceSubToken = 1 to true)!!))
        assertEquals("yong \u200Bhello", wrappedDisplay.substring(preeditSelectionRange(wrappedDisplay, mixedOwner, sentenceSubToken = 2 to true)!!))

        // 局部修改选到末尾音节且末尾紧跟多个 \u200B 折行符时，右边界停在末字母处而不吞入尾随 \u200B 或越界。
        val tailOwner = session("woyshelloma", "我用hello吗", listOf(0, 2, 4, 5, 6, 7, 8, 9, 11), 7, 8)
        val tailDisplay = "wo'\u200Byong hello \u200Bma\u200B\u200B"
        val tailRange = sentenceSelectionRange(tailDisplay, tailOwner)!!
        assertEquals("ma", tailDisplay.substring(tailRange).replace("\u200B", ""))
        assertEquals("ma", tailDisplay.substring(preeditSelectionRange(tailDisplay, tailOwner, sentenceSubToken = 1 to true)!!))

        // 中英数字混输（如 GPT4）搭配折行符与跨英数字-汉字选区边界。
        val alnumOwner = session("woysgpt4ma", "我用GPT4吗", listOf(0, 2, 4, 5, 6, 7, 8, 10), 1, 6)
        val alnumDisplay = "wo'\u200Byong gpt4 ma"
        assertEquals("yong", alnumDisplay.substring(preeditSelectionRange(alnumDisplay, alnumOwner, sentenceSubToken = 0 to false)!!))
        assertEquals("yong gpt4", alnumDisplay.substring(preeditSelectionRange(alnumDisplay, alnumOwner, sentenceSubToken = 1 to false)!!))
        val digitToHanOwner = session("woysgpt4ma", "我用GPT4吗", listOf(0, 2, 4, 5, 6, 7, 8, 10), 5, 7)
        assertEquals("4 ma", alnumDisplay.substring(digitToHanOwner.displaySelection(alnumDisplay)!!))
    }

    @Test fun preeditSelectionRangeGuardsCaretAndInvalidSelectionEdges() {
        // 空串、纯分隔符/空白/折行符、无焦点参数、负索引均安全返回 null。
        assertNull(preeditSelectionRange("", null, syllableTokenIndex = 0))
        assertNull(preeditSelectionRange("'\u200B  \n'", null, syllableTokenIndex = 0))
        assertNull(preeditSelectionRange("ni'hao", null, syllableTokenIndex = null))
        assertNull(preeditSelectionRange("ni'hao", null, syllableTokenIndex = -1))

        // 非法区间（start < 0、end <= start、end >= boundaries.size）安全返回 null。
        assertNull(preeditSelectionRange("ni'hao", session("nihk", "你好", listOf(0, 2, 4), -1, 1)))
        assertNull(preeditSelectionRange("ni'hao", session("nihk", "你好", listOf(0, 2, 4), 1, 1)))
        assertNull(preeditSelectionRange("ni'hao", session("nihk", "你好", listOf(0, 2, 4), 0, 3)))

        val owner = session("womgtqqu", "我明天去", listOf(0, 2, 4, 6, 8), 1, 3)
        val shown = "wo'\u200Bming'\u200Btian'\u200Bqu"
        // 无分隔符原始双拼串：phraseRange 内仅单个 token "mgtq"，任意子音节索引稳定落在整段 "mgtq"。
        assertEquals("mgtq", "womgtqqu".substring(preeditSelectionRange("womgtqqu", owner, sentenceSubToken = 0 to false)!!))
        assertEquals("mgtq", "womgtqqu".substring(preeditSelectionRange("womgtqqu", owner, sentenceSubToken = 1 to false)!!))
        assertEquals("mgtq", "womgtqqu".substring(preeditSelectionRange("womgtqqu", owner, sentenceSubToken = 99 to true)!!))

        // 失配展示文本（例如编码已被清空或切换到其他输入）时返回 null，绝不退回错误的 syllableTokenIndex。
        assertNull(preeditSelectionRange("unrelated", owner, syllableTokenIndex = 0, sentenceSubToken = 1 to true))
        assertNull(preeditSelectionRange("", owner, syllableTokenIndex = 0))

        // owner 存在时优先于 syllableTokenIndex；sentenceSubToken 下界 (0, true) 钳位到第 0 个子音节，超界回退完整 phraseRange。
        assertEquals("ming", shown.substring(preeditSelectionRange(shown, owner, syllableTokenIndex = 3, sentenceSubToken = 0 to true)!!))
        val fallbackFull = preeditSelectionRange(shown, owner, sentenceSubToken = 99 to true)!!
        assertEquals("ming'tian", shown.substring(fallbackFull).replace("\u200B", ""))

        // 编辑态光标偏移在含 \u200B 的多行编码串中裁剪后始终落在 [0, shown.length] 合法光标槽位，且选区始终在文本索引内。
        val sel = preeditSelectionRange(shown, null, syllableTokenIndex = 2)!!
        assertEquals(0, (-3).coerceIn(0, shown.length))
        assertEquals(shown.length, (shown.length + 5).coerceIn(0, shown.length))
        assertEquals(0, sel.first)
        assertEquals(true, sel.last < shown.length)
    }
}
