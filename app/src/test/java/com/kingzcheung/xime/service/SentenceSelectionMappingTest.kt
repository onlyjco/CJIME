package com.kingzcheung.xime.service

import com.kingzcheung.xime.rime.RimeEngine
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
}
