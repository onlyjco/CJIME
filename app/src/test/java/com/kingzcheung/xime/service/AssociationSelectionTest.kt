package com.kingzcheung.xime.service

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test

class AssociationSelectionTest {
    @Test fun numberRowMapsExactlyToDisplayedLabelsAndShiftNeverSelects() {
        for (number in 1..9) {
            assertEquals(number - 1, hardwareCandidateDigitIndex(KeyEvent.KEYCODE_0 + number, false))
            assertNull(hardwareCandidateDigitIndex(KeyEvent.KEYCODE_0 + number, true))
        }
        assertEquals(9, hardwareCandidateDigitIndex(KeyEvent.KEYCODE_0, false))
        assertEquals("!", keyCodeToKey(KeyEvent.KEYCODE_1, true))
        assertEquals("@", keyCodeToKey(KeyEvent.KEYCODE_2, true))
    }

    @Test fun rejectedCommitIsNotReportedAsSelectionSuccess() {
        val state = CandidateState(associationCandidates = listOf("世界", "朋友"))
        var attempted = ""
        assertFalse(commitAssociationSelection(state, 1, { attempted = it; false }, { _, _ -> error("not a replacement") }))
        assertEquals("朋友", attempted)
        assertTrue(commitAssociationSelection(state, 1, { it == "朋友" }, { _, _ -> false }))
        assertFalse(commitAssociationSelection(state, 9, { error("out of range") }, { _, _ -> false }))
    }

    @Test fun englishOriginalDoesNotDuplicateAndStaleReplacementNeverAppends() {
        val state = CandidateState(pendingEnglishText = "tes", associationCandidates = listOf("test"))
        assertTrue(commitAssociationSelection(state, 0, { error("already typed") }, { _, _ -> error("original") }))
        assertFalse(commitAssociationSelection(state, 1, { error("must not append") }, { old, new ->
            assertEquals("tes", old); assertEquals("test", new); false
        }))
        assertTrue(commitAssociationSelection(state, 1, { error("must replace") }, { _, _ -> true }))
    }

    @Test fun gboardAutoCorrectionPlacesFixFirstAndOriginalSecond() {
        val state = CandidateState(
            pendingEnglishText = "hellp",
            associationCandidates = listOf("hello", "help", "hellp"),
            englishAutoCorrectionWord = "hello",
        )
        assertEquals(listOf("hello", "hellp", "help"), state.englishDisplayAssociations())
        assertEquals(1, state.typedEnglishWordIndex)
        // 点第 0 项（纠错首选）替换原输入
        var replaced: Pair<String, String>? = null
        assertTrue(commitAssociationSelection(state, 0, { error("must replace") }, { old, new ->
            replaced = old to new; true
        }, suffix = " "))
        assertEquals("hellp" to "hello ", replaced)
        // 点第 1 项（原输入）不替换原文，只加可选后缀
        replaced = null
        assertTrue(commitAssociationSelection(state, 1, { error("already typed") }, { old, new ->
            replaced = old to new; true
        }, suffix = ""))
        assertNull(replaced)
        assertTrue(commitAssociationSelection(state, 1, { error("only suffix") }, { old, new ->
            replaced = old to new; true
        }, suffix = " "))
        assertEquals("hellp" to "hellp ", replaced)
    }

    @Test fun decoupledSpellCorrectionStillDisplaysWhenSmartPredictionOff() {
        val noFix = CandidateState(
            pendingEnglishText = "hello",
            associationCandidates = emptyList(),
            englishCompletionOff = true,
        )
        assertFalse(noFix.showsTypedEnglishWord)
        assertEquals(emptyList<String>(), noFix.englishDisplayAssociations())

        val withFix = CandidateState(
            pendingEnglishText = "hellp",
            associationCandidates = listOf("hello"),
            englishCompletionOff = true,
            englishAutoCorrectionWord = "hello",
        )
        assertTrue(withFix.showsTypedEnglishWord)
        assertEquals(listOf("hello", "hellp"), withFix.englishDisplayAssociations())
    }

    @Test fun rawReturnHasNoPresentationSpacingAndKeepsT9PartialText() {
        assertEquals("fuck", rawCompositionCommitText("fuck", "fu c k", false))
        assertEquals("fuck", rawCompositionCommitText("3825", "fu c k", true))
        assertEquals("你好ceshi", rawCompositionCommitText("23744", "你好 ce shi", true))
        assertEquals("xi'an", rawCompositionCommitText("xi'an", "xi an", false))
        assertEquals("", rawCompositionCommitText("", "", false))
    }
}
