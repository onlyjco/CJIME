package com.kingzcheung.xime.rime

import com.kingzcheung.xime.rime.CorrectionMark.Extra
import com.kingzcheung.xime.rime.CorrectionMark.Gap
import com.kingzcheung.xime.rime.CorrectionMark.Keep
import com.kingzcheung.xime.rime.CorrectionMark.Missing
import com.kingzcheung.xime.rime.CorrectionMark.Replace
import com.kingzcheung.xime.rime.CorrectionMark.Swap
import org.junit.Assert.assertEquals
import org.junit.Test

class CorrectionMarksTest {
    private fun keep(s: String) = s.map { Keep(it) }

    @Test
    fun `double pinyin correction compares actual keys with corrected keys`() {
        val scheme = com.kingzcheung.xime.settings.DoublePinyinScheme.FLYPY
        val marks = CorrectionMarks.doublePinyin("uo=shi ni", scheme)
        assertEquals("uo=ui ni", marks)
        assertEquals(keep("u") + Replace('o', 'i') + Gap + keep("ni"), CorrectionMarks.parse(marks))
        assertEquals("xx=unknown", CorrectionMarks.doublePinyin("xx=unknown", scheme))
        assertEquals(keep("sh") + Missing('i') + Gap + keep("ni"),
            CorrectionMarks.doublePinyinFull("uo=shi ni", scheme))
        assertEquals(listOf(Missing('s'), Missing('h'), Keep('i')),
            CorrectionMarks.doublePinyinFull("ai=shi", scheme))
    }

    @Test
    fun `missing letter is added`() {
        // chengong -> 成功: "chen" stands for "cheng".
        assertEquals(keep("chen") + Missing('g') + Gap + keep("gong"), CorrectionMarks.parse("chen=cheng gong"))
    }

    @Test
    fun `extra letter is struck`() {
        assertEquals(keep("c") + Extra('h') + keep("heng"), CorrectionMarks.align("chheng", "cheng"))
        assertEquals(keep("ch") + Extra('x') + keep("eng"), CorrectionMarks.align("chxeng", "cheng"))
    }

    @Test
    fun `wrong letter is replaced`() {
        assertEquals(keep("zh") + Replace('i', 'o') + keep("ng"), CorrectionMarks.align("zhing", "zhong"))
    }

    @Test
    fun `swapped neighbours are one swap`() {
        assertEquals(keep("zh") + Swap("on") + keep("g"), CorrectionMarks.align("zhnog", "zhong"))
        assertEquals(keep("l") + Swap("un"), CorrectionMarks.align("lnu", "lun"))
    }

    @Test
    fun `uncorrected input has no marks`() {
        assertEquals(emptyList<CorrectionMark>(), CorrectionMarks.parse(""))
        assertEquals(keep("ni") + Gap + keep("hao"), CorrectionMarks.parse("ni hao"))
    }

    @Test
    fun `input box error ranges mark typed letters in place without changing text`() {
        // Swap: "mign tian" with "mign=ming tian" -> "gn" at indices 2..3
        assertEquals(listOf(2..3), CorrectionMarks.inputBoxErrorRanges("mign tian", "mign=ming tian"))
        // Swap on second syllable with separator: "xi'haun" with "xi haun=huan" -> "au" at indices 4..5
        assertEquals(listOf(4..5), CorrectionMarks.inputBoxErrorRanges("xi'haun", "xi haun=huan"))
        // Replace with committed prefix + apostrophe: "今天 zhing'guo" -> 'i' at index 5
        assertEquals(listOf(5..5), CorrectionMarks.inputBoxErrorRanges("今天 zhing'guo", "zhing=zhong guo"))
        // Extra letter: "chxeng" -> 'x' at index 2
        assertEquals(listOf(2..2), CorrectionMarks.inputBoxErrorRanges("chxeng", "chxeng=cheng"))
        // Missing letter in final: "chen gong" with "chen=cheng gong" -> marks final "en" at 2..3
        assertEquals(listOf(2..3), CorrectionMarks.inputBoxErrorRanges("chen gong", "chen=cheng gong"))
        // Missing letter in initial: "zong" with "zong=zhong" -> marks initial "z" at 0..0
        assertEquals(listOf(0..0), CorrectionMarks.inputBoxErrorRanges("zong", "zong=zhong"))
        // Missing letter with soft wrap break: "wo'men'chen'\u200Bgong" -> marks "en" at 9..10
        assertEquals(listOf(9..10), CorrectionMarks.inputBoxErrorRanges("wo'men'chen'\u200Bgong", "wo men chen=cheng gong"))
        // Double pinyin raw keys: "uo ni" with "uo=shi ni" -> 'o' at index 1
        assertEquals(
            listOf(1..1),
            CorrectionMarks.inputBoxErrorRanges(
                displayText = "uo ni",
                marks = "uo=shi ni",
                doublePinyinScheme = com.kingzcheung.xime.settings.DoublePinyinScheme.FLYPY,
                doublePinyinRawKeys = true,
            ),
        )
        // Double pinyin raw keys missing second key: "u ni" with "u=shi ni" -> whole raw key 'u'
        assertEquals(
            listOf(0..0),
            CorrectionMarks.inputBoxErrorRanges(
                displayText = "u ni",
                marks = "u=shi ni",
                doublePinyinScheme = com.kingzcheung.xime.settings.DoublePinyinScheme.FLYPY,
                doublePinyinRawKeys = true,
            ),
        )
        // Double pinyin full display formats typed keys ("uo" -> "shuo", not corrected "shi"): marks final "uo" at 5..6
        assertEquals(
            listOf(5..6),
            CorrectionMarks.inputBoxErrorRanges(
                displayText = "今天 shuo'ni",
                marks = "uo=shi ni",
                doublePinyinScheme = com.kingzcheung.xime.settings.DoublePinyinScheme.FLYPY,
                doublePinyinRawKeys = false,
            ),
        )
        // Double pinyin full display with wrong initial key ("lo" -> "luo" vs "shuo" = "uo"): marks initial "l" at 0..0
        assertEquals(
            listOf(0..0),
            CorrectionMarks.inputBoxErrorRanges(
                displayText = "luo'ni",
                marks = "lo=shuo ni",
                doublePinyinScheme = com.kingzcheung.xime.settings.DoublePinyinScheme.FLYPY,
                doublePinyinRawKeys = false,
            ),
        )
        // Double pinyin full display zero-initial/both keys wrong ("ai" vs "shi" = "ui"): marks whole syllable "ai"
        assertEquals(
            listOf(0..1),
            CorrectionMarks.inputBoxErrorRanges(
                displayText = "ai'ni",
                marks = "ai=shi ni",
                doublePinyinScheme = com.kingzcheung.xime.settings.DoublePinyinScheme.FLYPY,
                doublePinyinRawKeys = false,
            ),
        )
        // Double pinyin full display rejects mismatched token text ("shi ni" does not match typed "uo")
        assertEquals(
            emptyList<IntRange>(),
            CorrectionMarks.inputBoxErrorRanges(
                displayText = "shi ni",
                marks = "uo=shi ni",
                doublePinyinScheme = com.kingzcheung.xime.settings.DoublePinyinScheme.FLYPY,
                doublePinyinRawKeys = false,
            ),
        )
        // Compact hint keeps only changed syllables for candidate-side display, while full marks align preedit
        assertEquals("chen=cheng", CorrectionMarks.compactChangedOnly("chen=cheng gong"))
        assertEquals("uo=ui", CorrectionMarks.compactChangedOnly("uo=ui ni"))
        assertEquals("", CorrectionMarks.compactChangedOnly("ni hao"))
        assertEquals(emptyList<IntRange>(), CorrectionMarks.inputBoxErrorRanges("chen gong", "chen=cheng"))
        assertEquals(listOf(2..3), CorrectionMarks.inputBoxErrorRanges("chen gong", "chen=cheng gong"))
        // SHOUDAO full-correction multi-syllable input aligns all 7 syllables (offsets include apostrophes)
        assertEquals(
            listOf(1..1, 4..4, 6..6, 10..10, 13..13, 16..16, 19..19),
            CorrectionMarks.inputBoxErrorRanges(
                displayText = "jd'hs'us'jj'xb'xb'zb",
                marks = "jd=jie hs=hun us=hou jj=ji xb=xu xb=xian zb=zong",
                doublePinyinScheme = com.kingzcheung.xime.settings.DoublePinyinScheme.SHOUDAO,
                doublePinyinRawKeys = true,
            ),
        )
    }
}
