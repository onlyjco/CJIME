package com.kingzcheung.xime.association

import com.kingzcheung.xime.glide.EnglishBigrams
import com.kingzcheung.xime.service.AutoCorrectUndoState
import com.kingzcheung.xime.service.EnglishAutoCorrect
import com.kingzcheung.xime.service.EnglishAutoCorrectTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnglishSpellCorrectorTest {

    private fun buildTestTrie(wordsByRank: List<String>): Array<TrieNodeData> {
        val tempChildren = mutableListOf<ByteArray>(ByteArray(0))
        val tempIndices = mutableListOf<IntArray>(IntArray(0))
        val tempWords = mutableListOf<String?>(null)
        val tempFreqs = mutableListOf(0)

        fun getOrCreateChild(parentIdx: Int, ch: Char): Int {
            val pc = tempChildren[parentIdx]
            val pi = tempIndices[parentIdx]
            val b = ch.code.toByte()
            for (i in pc.indices) {
                if (pc[i] == b) return pi[i]
            }
            val newIdx = tempChildren.size
            tempChildren.add(ByteArray(0))
            tempIndices.add(IntArray(0))
            tempWords.add(null)
            tempFreqs.add(0)

            val nc = ByteArray(pc.size + 1)
            val ni = IntArray(pi.size + 1)
            pc.copyInto(nc)
            pi.copyInto(ni)
            nc[pc.size] = b
            ni[pi.size] = newIdx
            tempChildren[parentIdx] = nc
            tempIndices[parentIdx] = ni
            return newIdx
        }

        wordsByRank.forEachIndexed { idx, raw ->
            val word = raw.lowercase()
            var cur = 0
            for (ch in word) cur = getOrCreateChild(cur, ch)
            if (tempWords[cur] == null) {
                tempWords[cur] = word
                tempFreqs[cur] = idx + 1
            }
        }
        return Array(tempChildren.size) { i ->
            TrieNodeData(tempChildren[i], tempIndices[i], tempWords[i], tempFreqs[i])
        }
    }

    private val vocab = listOf(
        "the", "to", "in", "you", "and", "good", "hello", "help", "world", "morning",
        "thank", "receive", "beautiful", "tomorrow", "dont", "know", "night", "see", "cat", "bat",
        "hat", "car", "bar", "tehran", "a", "i", "is", "it",
    )

    private val trie: Array<TrieNodeData> by lazy { buildTestTrie(vocab) }

    @Test
    fun correctsNeighborSubstitutionTranspositionAndDoubleLetters() {
        assertEquals("hello", EnglishSpellCorrector.correct(trie, "hellp").firstOrNull()?.word)
        assertEquals("good", EnglishSpellCorrector.correct(trie, "gppd").firstOrNull()?.word)
        assertEquals("the", EnglishSpellCorrector.correct(trie, "teh").firstOrNull()?.word)
        assertEquals("world", EnglishSpellCorrector.correct(trie, "wrold").firstOrNull()?.word)
        assertEquals("receive", EnglishSpellCorrector.correct(trie, "recieve").firstOrNull()?.word)
        assertEquals("beautiful", EnglishSpellCorrector.correct(trie, "beutiful").firstOrNull()?.word)
        assertEquals("hello", EnglishSpellCorrector.correct(trie, "helllo").firstOrNull()?.word)
        assertEquals("tomorrow", EnglishSpellCorrector.correct(trie, "tomorow").firstOrNull()?.word)
        // 'helo' matches both QWERTY neighbor 'help' (o<->p) and missing double-l 'hello'
        val heloWords = EnglishSpellCorrector.correct(trie, "helo").map { it.word }
        assertTrue("Expected both help and hello in $heloWords", "help" in heloWords && "hello" in heloWords)
    }

    @Test
    fun supportsPrefixTypoCompletionAndPreservesCasing() {
        assertEquals("beautiful", EnglishSpellCorrector.correct(trie, "beutif").firstOrNull()?.word)
        assertEquals("The", EnglishSpellCorrector.correct(trie, "Teh").firstOrNull()?.word)
        assertEquals("HELLO", EnglishSpellCorrector.correct(trie, "HELLP").firstOrNull()?.word)
        assertEquals(
            "don't",
            EnglishSpellCorrector.correct(
                trie,
                "donr",
                displayFormatter = { if (it == "dont") "don't" else it },
            ).firstOrNull()?.word,
        )
    }

    @Test
    fun splitsMissingSpaceAndSpaceBarSlipWords() {
        val missingSpace = EnglishSpellCorrector.correct(trie, "inthe")
        assertTrue("Expected 'in the' in $missingSpace", missingSpace.any { it.word == "in the" && it.isSplit })

        val thankYou = EnglishSpellCorrector.correct(trie, "thankyou")
        assertEquals("thank you", thankYou.firstOrNull()?.word)
        assertTrue(thankYou.first().isSplit)

        val spaceSlip = EnglishSpellCorrector.correct(trie, "inbthe")
        assertEquals("in the", spaceSlip.firstOrNull()?.word)
        assertTrue(spaceSlip.first().isSplit)
    }

    @Test
    fun usesBigramContextToDisambiguateCandidates() {
        // 'xat' has neighbor 'c' (x->c) and non-neighbor 'h'; make 'cat' and 'bat' equal edit distance by custom neighbors
        val customNeighbors = "x:cb;a:s;t:r"
        val bigrams = EnglishBigrams(
            vocab,
            sequenceOf(
                "good 30",
                "cat 60",
                "bat 60",
                "good bat 10",
                "good cat 90",
            ),
        )
        val rankedWithContext = EnglishSpellCorrector.correct(
            nodes = trie,
            typed = "xat",
            neighborMapEncoded = customNeighbors,
            previousWord = "good",
            bigrams = bigrams,
        )
        assertEquals("bat", rankedWithContext.firstOrNull()?.word)
    }

    @Test
    fun autoCorrectGateProtectsAbbreviationsCamelCaseAndUndoneWords() {
        assertTrue(EnglishAutoCorrect.isEligibleWord("teh"))
        assertTrue(EnglishAutoCorrect.isEligibleWord("Hellp"))
        assertFalse(EnglishAutoCorrect.isEligibleWord("API"))
        assertFalse(EnglishAutoCorrect.isEligibleWord("iPhone"))
        assertFalse(EnglishAutoCorrect.isEligibleWord("v2"))
        assertFalse(EnglishAutoCorrect.isEligibleWord("a"))

        val tehFixes = EnglishSpellCorrector.correct(trie, "teh")
        val confident = EnglishSpellCorrector.isConfidentAutoCorrection("teh", tehFixes)
        assertNotNull(confident)
        assertEquals("the", confident!!.word)

        val tracker = EnglishAutoCorrectTracker()
        assertNotNull(tracker.canAutoCorrect("teh", confident, isEligibleContext = true))
        tracker.armUndo(
            AutoCorrectUndoState(
                originalTyped = "teh",
                correctedWord = "the",
                committedText = "the ",
                sessionId = 42L,
                wasAutoCapped = false,
            ),
        )
        val undo = tracker.takeUndo(42L)
        assertNotNull(undo)
        assertEquals("teh", undo!!.originalTyped)
        // Consumed once
        assertNull(tracker.takeUndo(42L))

        // After user rejects "teh" with backspace, it must not auto-correct again
        tracker.noteRejected("teh")
        assertNull(tracker.canAutoCorrect("teh", confident, isEligibleContext = true))
    }

    @Test
    fun extractsPreviousEnglishWordCleanly() {
        assertEquals("see", EnglishAutoCorrect.extractPreviousWord("I see "))
        assertEquals("don't", EnglishAutoCorrect.extractPreviousWord("I don't "))
        assertEquals("hello", EnglishAutoCorrect.extractPreviousWord("hello wrold", currentPending = "wrold"))
        assertNull(EnglishAutoCorrect.extractPreviousWord("foo"))
        assertNull(EnglishAutoCorrect.extractPreviousWord("123 "))
    }

    @Test
    fun mergePromotesHighConfidenceCorrectionAboveRarePrefix() {
        val corrections = EnglishSpellCorrector.correct(trie, "teh")
        val merged = AssociationService.mergePrefixAndCorrections(
            prefix = "teh",
            isKnownExactWord = false,
            prefixWords = listOf("tehran"),
            corrections = corrections,
            correctionWords = corrections.map { it.word },
            topK = 5,
        )
        assertEquals("the", merged.first())
        assertTrue("tehran" in merged)
    }
}
