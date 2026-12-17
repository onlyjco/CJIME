package com.kingzcheung.xime.service

import org.junit.Assert.*
import org.junit.Test

class HardwareCandidatePresentationTest {
    @Test fun pendingChinesePredictionHidesOldWordsUntilTheRequestFinishes() {
        val state = CandidateState(associationCandidates = listOf("旧联想"))
        val waiting = hardwareCandidatePresentation(state, false, predictionPending = true)
        assertTrue(waiting.association)
        assertTrue(waiting.words.isEmpty())
        assertEquals(listOf("新联想"), hardwareCandidatePresentation(
            state.copy(associationCandidates = listOf("新联想")), false).words)
        assertTrue(hardwareCandidatePresentation(state.copy(associationCandidates = emptyList()), false).words.isEmpty())
    }

    @Test fun pendingPredictionDoesNotHideCompositionOrEnglishCompletion() {
        assertEquals(listOf("测试"), hardwareCandidatePresentation(CandidateState(
            inputText = "ceshi", candidates = listOf("测试")), false, predictionPending = true).words)
        assertEquals(listOf("tes", "test"), hardwareCandidatePresentation(CandidateState(
            pendingEnglishText = "tes", associationCandidates = listOf("test")), true, predictionPending = true).words)
    }

    @Test fun englishUsesTheSameTypedWordAndCompletionIndicesAsScreenKeyboard() {
        val result = hardwareCandidatePresentation(CandidateState(pendingEnglishText = "tes",
            associationCandidates = listOf("test", "testing", "tests")), true)
        assertEquals(listOf("tes", "test", "testing", "tests"), result.words)
        assertTrue(result.association)
        assertTrue(result.activeEnglish)
        assertEquals(result.words, result.standaloneWords)
        assertEquals(result.words, result.windowWords())
        assertFalse(result.hasNextPage)
    }
    @Test fun idleEnglishNeverExposesStaleChinesePagesOrClipboard() {
        val result = hardwareCandidatePresentation(CandidateState(candidates = listOf("旧候选"),
            hasNextPage = true, hasPrevPage = true, isShowingRecentClipboard = true), true)
        assertTrue(result.words.isEmpty())
        assertFalse(result.hasNextPage)
        assertFalse(result.hasPreviousPage)
    }
    @Test fun unsupportedReplacementDoesNotOfferTypedTextAsAReplacement() {
        assertTrue(hardwareCandidatePresentation(CandidateState(pendingEnglishText = "secret",
            englishReplaceSupported = false), true).words.isEmpty())
    }
    @Test fun chineseCompositionRetainsEnginePagingAndComments() {
        val result = hardwareCandidatePresentation(CandidateState(candidates = listOf("敬酒"),
            candidateComments = listOf("jing jiu"), inputText = "jingjiu", hasNextPage = true), false)
        assertFalse(result.association)
        assertEquals(result.words, result.standaloneWords)
        assertTrue(result.hasNextPage)
        assertEquals(listOf("jing jiu"), result.comments)
    }

    @Test fun chineseSuggestionsFollowFloatingCandidateWindowLayout() {
        val result = hardwareCandidatePresentation(CandidateState(
            associationCandidates = listOf("你好", "世界", "朋友")), false)
        assertEquals(listOf("你好", "世界", "朋友"), result.words)
        assertTrue(result.association)
        assertEquals(listOf("你好", "世界", "朋友"), result.standaloneWords)
        assertEquals(listOf("你好", "世界", "朋友"), result.windowWords())
        val composing = hardwareCandidatePresentation(CandidateState(candidates = listOf("敬酒"), inputText = "jingjiu"), false)
        assertEquals(composing.words, composing.windowWords())
    }

    @Test fun horizontalSuggestionsIncludeTenSelectableWordsRatherThanThree() {
        val words = (1..20).map { "词$it" }
        assertEquals(words.take(10), hardwareCandidatePresentation(CandidateState(associationCandidates = words), false).words)
    }

    @Test fun englishFirstLetterPendingDoesNotFlashSingleRawLetter() {
        val pendingFirst = CandidateState(
            pendingEnglishText = "w",
            associationCandidates = emptyList(),
            englishFirstCompletionPending = true,
        )
        assertTrue(hardwareCandidatePresentation(pendingFirst, english = true).words.isEmpty())
    }

    @Test fun stabilizeHardwareEnglishHoldsPreviousListDuringUpdatingToPreventFlicker() {
        val prev = HardwareCandidatePresentation(listOf("w", "with", "was", "we"), association = true)
        val updatingState = CandidateState(
            pendingEnglishText = "wo",
            associationCandidates = listOf("with", "was", "we"),
            englishCompletionUpdating = true,
        )
        val rawUpdating = hardwareCandidatePresentation(updatingState, english = true)
        assertEquals(prev, stabilizeHardwareEnglishPresentation(rawUpdating, prev, updatingState, english = true))

        val settledState = CandidateState(
            pendingEnglishText = "wo",
            associationCandidates = listOf("work", "would", "world"),
            englishCompletionUpdating = false,
        )
        val rawSettled = hardwareCandidatePresentation(settledState, english = true)
        assertEquals(listOf("wo", "work", "would", "world"),
            stabilizeHardwareEnglishPresentation(rawSettled, prev, settledState, english = true).words)
    }

    @Test fun staleEnglishSelectionEchoIsRecognizedDuringFastTyping() {
        assertTrue(isStaleEnglishSelectionEcho("w", "wo", oldSelStart = 0, newSelStart = 1, newSelEnd = 1))
        assertTrue(isStaleEnglishSelectionEcho("hello wo", "woo", oldSelStart = 7, newSelStart = 8, newSelEnd = 8))
        assertFalse(isStaleEnglishSelectionEcho("hello", "woo", oldSelStart = 5, newSelStart = 5, newSelEnd = 5))
        assertFalse(isStaleEnglishSelectionEcho("w", "wo", oldSelStart = 2, newSelStart = 1, newSelEnd = 1))
        assertFalse(isStaleEnglishSelectionEcho("w", "wo", oldSelStart = 0, newSelStart = 1, newSelEnd = 2))
    }
}
