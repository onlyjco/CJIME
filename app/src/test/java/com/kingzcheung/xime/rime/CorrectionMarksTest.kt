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
        // Replace with committed prefix + apostrophe: "今天 zhing'guo" -> 'i' at index 5
        assertEquals(listOf(5..5), CorrectionMarks.inputBoxErrorRanges("今天 zhing'guo", "zhing=zhong guo"))
        // Extra letter: "chxeng" -> 'x' at index 2
        assertEquals(listOf(2..2), CorrectionMarks.inputBoxErrorRanges("chxeng", "chxeng=cheng"))
        // Missing letter: "chen gong" with "chen=cheng gong" -> marks adjacent 'n' at index 3
        assertEquals(listOf(3..3), CorrectionMarks.inputBoxErrorRanges("chen gong", "chen=cheng gong"))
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
        // Double pinyin full display: "shi ni" with "uo=shi ni" -> 'i' at index 2
        assertEquals(
            listOf(2..2),
            CorrectionMarks.inputBoxErrorRanges(
                displayText = "shi ni",
                marks = "uo=shi ni",
                doublePinyinScheme = com.kingzcheung.xime.settings.DoublePinyinScheme.FLYPY,
                doublePinyinRawKeys = false,
            ),
        )
    }
}
