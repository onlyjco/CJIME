package com.kingzcheung.xime.viewmodel

import com.kingzcheung.xime.settings.DictEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class CustomPhrasePinGroupingTest {
    @Test fun mergesMergedKeyVariantsForSamePhraseAndPlace() {
        val entries = listOf(DictEntry("1720757032@qq.com", "yx"))
        val pins = listOf(
            PinnedWord("BW", "呢", 0),
            PinnedWord("yX", "1720757032@qq.com", 2),
            PinnedWord("yx", "1720757032@qq.com", 2),
        )
        val expanded = mapOf("yx" to listOf("yx", "yX"))

        val groups = groupPinnedWords(pins, entries, expanded)

        assertEquals(
            listOf(
                PinnedWordGroup(listOf("BW"), "呢", 0),
                PinnedWordGroup(listOf("yx", "yX"), "1720757032@qq.com", 2),
            ),
            groups,
        )
        assertEquals("yx / yX", groups[1].displayCode)
    }

    @Test fun keepsDisabledKeyboardLegacyCodeVisibleAsSeparateRow() {
        val entries = listOf(DictEntry("1720757032@qq.com", "yx"))
        val pins = listOf(
            PinnedWord("yX", "1720757032@qq.com", 2),
            PinnedWord("yx", "1720757032@qq.com", 2),
        )
        // 18-key disabled: only raw code remains in expanded map.
        val expanded = mapOf("yx" to listOf("yx"))

        val groups = groupPinnedWords(pins, entries, expanded)

        assertEquals(
            listOf(
                PinnedWordGroup(listOf("yX"), "1720757032@qq.com", 2),
                PinnedWordGroup(listOf("yx"), "1720757032@qq.com", 2),
            ),
            groups,
        )
    }

    @Test fun neverMergesDifferentPlacesOrUnrelatedWords() {
        val entries = listOf(DictEntry("测试", "cs"))
        val pins = listOf(
            PinnedWord("cs", "测试", 1),
            PinnedWord("cS", "测试", 2),
            PinnedWord("27", "其他", 1),
        )
        val expanded = mapOf("cs" to listOf("cs", "cS", "27"))

        val groups = groupPinnedWords(pins, entries, expanded)

        assertEquals(
            listOf(
                PinnedWordGroup(listOf("cs"), "测试", 1),
                PinnedWordGroup(listOf("cS"), "测试", 2),
                PinnedWordGroup(listOf("27"), "其他", 1),
            ),
            groups,
        )
    }
}
