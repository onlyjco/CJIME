package com.kingzcheung.xime.association

import com.kingzcheung.xime.glide.EnglishBigrams
import com.kingzcheung.xime.service.AutoCorrectUndoState
import com.kingzcheung.xime.service.EnglishAutoCorrect
import com.kingzcheung.xime.service.EnglishAutoCorrectTracker
import com.kingzcheung.xime.service.englishDisplayAssociations
import com.kingzcheung.xime.service.hasActiveEnglishAutoCorrection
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

    @Test
    fun confidentAutoCorrectionAllowsSingleNonNeighborSubstitutionOnLongWords() {
        val longWords = listOf("hello", "restaurant", "beautiful", "tomorrow")
        val nodes = buildTestTrie(longWords)
        val candidates = EnglishSpellCorrector.correct(nodes, "restaurknt")
        assertEquals("restaurant", candidates.firstOrNull()?.word)
        val confident = EnglishSpellCorrector.isConfidentAutoCorrection("restaurknt", candidates)
        assertNotNull(confident)
        assertEquals("restaurant", confident!!.word)
    }

    @Test
    fun correctionDiffIndicesHighlightsOnlyChangedLetters() {
        assertEquals(listOf(4), EnglishSpellCorrector.correctionDiffIndices("hellp", "hello"))
        assertEquals(listOf(3), EnglishSpellCorrector.correctionDiffIndices("helo", "hello"))
        assertEquals(listOf(1, 2), EnglishSpellCorrector.correctionDiffIndices("teh", "the"))
        assertEquals(listOf(2), EnglishSpellCorrector.correctionDiffIndices("beutif", "beautiful"))
        assertEquals(listOf(0), EnglishSpellCorrector.correctionDiffIndices("i", "I"))
        assertEquals(emptyList<Int>(), EnglishSpellCorrector.correctionDiffIndices("hello", "hello"))
    }

    @Test
    fun parseRimeEnglishDictPreservesCaseAndSkipsContractionAliases() {
        val sample = sequenceOf(
            "---",
            "name: cyime_english",
            "...",
            "I've\ti've\t9901",
            "I've\tive\t9901",
            "the\tthe\t10000",
            "I\ti\t9987",
            "ChatGPT\tchatgpt\t1",
            "iPhone\tiphone\t1",
        )
        val parsed = TrieAssociationEngine.parseRimeEnglishDict(sample)
        assertEquals(
            listOf("the" to "the", "i" to "I", "chatgpt" to "ChatGPT", "iphone" to "iPhone"),
            parsed,
        )
    }

    @Test
    fun trackerClearsRejectionWhenUndoneWordDeletedToEmptyOrForgotten() {
        val confident = SpellCorrectionCandidate("fast", "fast", 0.55f, 10.5f, 930)
        val tracker = EnglishAutoCorrectTracker()

        // Undoing "fsst" -> "fast " and deleting all characters clears the rejection.
        tracker.noteUndoneWord("fsst")
        assertNull(tracker.canAutoCorrect("fsst", confident, isEligibleContext = true))
        tracker.onPendingEnglishTrimmed("fss")
        tracker.onPendingEnglishTrimmed("fs")
        tracker.onPendingEnglishTrimmed("f")
        tracker.onPendingEnglishTrimmed("")
        assertNotNull(tracker.canAutoCorrect("fsst", confident, isEligibleContext = true))

        // Keeping the undone word preserves rejection until explicitly cleared (Forget) or session reset.
        tracker.noteUndoneWord("fsst")
        tracker.finishUndoneTracking()
        assertNull(tracker.canAutoCorrect("fsst", confident, isEligibleContext = true))
        assertTrue(tracker.clearRejected("fsst"))
        assertNotNull(tracker.canAutoCorrect("fsst", confident, isEligibleContext = true))

        tracker.noteRejected("fsst")
        tracker.resetForSession()
        assertNotNull(tracker.canAutoCorrect("fsst", confident, isEligibleContext = true))
    }

    @Test
    fun mergePrefixWordSourcesPromotesFrequentBuiltinWordAndPreservesCase() {
        val forMe = AssociationService.mergePrefixWordSources(
            prefix = "me",
            bundled = listOf("me", "men", "mean", "media", "member"),
            personal = emptyList(),
            frequent = listOf("Meta"),
            imported = emptyList(),
            queryCount = 6,
        ).filter { it != "me" }
        assertEquals("Meta", forMe.first())

        val forLowerMeta = AssociationService.mergePrefixWordSources(
            prefix = "meta",
            bundled = listOf("meta", "metal", "metadata"),
            personal = emptyList(),
            frequent = listOf("Meta"),
            imported = emptyList(),
            queryCount = 6,
        ).filter { it != "meta" }
        assertEquals("Meta", forLowerMeta.first())

        val forM = AssociationService.mergePrefixWordSources(
            prefix = "m",
            bundled = listOf("my", "more", "me", "make"),
            personal = emptyList(),
            frequent = listOf("Meta"),
            imported = emptyList(),
            queryCount = 6,
        ).filter { it != "m" }
        assertEquals(listOf("my", "Meta"), forM.take(2))
    }

    @Test
    fun lowercaseInputDoesNotAutoCorrectToShortAllCapsAcronym() {
        val rss = SpellCorrectionCandidate("RSS", "rss", 0.55f, 8.5f, 650)
        assertNull(EnglishSpellCorrector.isConfidentAutoCorrection("fss", listOf(rss)))
        // Sentence-start capitalized "Fss" must also NOT auto-correct to ALL-CAPS "RSS".
        assertNull(EnglishSpellCorrector.isConfidentAutoCorrection("Fss", listOf(rss)))
        // Explicit ALL-CAPS "FSS" may still auto-correct to "RSS".
        assertEquals("RSS", EnglishSpellCorrector.isConfidentAutoCorrection("FSS", listOf(rss))?.word)

        val html = SpellCorrectionCandidate("HTML", "html", 0.55f, 9.0f, 900)
        assertEquals("HTML", EnglishSpellCorrector.isConfidentAutoCorrection("htnl", listOf(html))?.word)

        val fast = SpellCorrectionCandidate("fast", "fast", 0.55f, 10.5f, 930)
        assertEquals("fast", EnglishSpellCorrector.isConfidentAutoCorrection("fsst", listOf(fast))?.word)
        assertEquals("Fast", EnglishSpellCorrector.isConfidentAutoCorrection("Fsst", listOf(fast.copy(word = "Fast")))?.word)
    }

    @Test
    fun shortNonNeighborSubstitutionIsSuggestOnlyWhileLongTopFreqAutoCorrects() {
        val nodes = buildTestTrie(listOf("hello", "restaurant"))
        // 'hella' (5 letters, non-neighbor 'a' vs 'o') may suggest 'hello', must NOT auto-correct.
        val hellaFixes = EnglishSpellCorrector.correct(nodes, "hella")
        assertEquals("hello", hellaFixes.firstOrNull()?.word)
        assertNull(EnglishSpellCorrector.isConfidentAutoCorrection("hella", hellaFixes))

        // 'restaurknt' (10 letters, single non-neighbor 'k' vs 'a', top 20% rank <= 2000) auto-corrects.
        val restFixes = EnglishSpellCorrector.correct(nodes, "restaurknt")
        assertEquals("restaurant", EnglishSpellCorrector.isConfidentAutoCorrection("restaurknt", restFixes)?.word)

        // Even a >=7 letter word outside top 20% (rank > 2000) must NOT auto-correct on non-neighbor substitution.
        val rareCandidate = SpellCorrectionCandidate("uncommon", "uncommon", 1.25f, 14.0f, 3_500)
        assertNull(EnglishSpellCorrector.isConfidentAutoCorrection("uncomzmon", listOf(rareCandidate)))
    }

    @Test
    fun boundaryAndEditorRulesProtectStandaloneIUrlsSearchAndNoSuggestions() {
        // Standalone i -> I allowed in normal prose / double quote / open paren
        assertTrue(EnglishAutoCorrect.isBoundaryEligibleForWord("i", beforeChar = null, afterChar = null))
        assertTrue(EnglishAutoCorrect.isBoundaryEligibleForWord("i", beforeChar = ' ', afterChar = null))
        assertTrue(EnglishAutoCorrect.isBoundaryEligibleForWord("i", beforeChar = '"', afterChar = null))
        assertTrue(EnglishAutoCorrect.isBoundaryEligibleForWord("i", beforeChar = '(', afterChar = null))
        // Blocked in 'i', foo.i, a@i.com, mid-word (iOS), explicit lowercase
        assertFalse(EnglishAutoCorrect.isBoundaryEligibleForWord("i", beforeChar = '\'', afterChar = null))
        assertFalse(EnglishAutoCorrect.isBoundaryEligibleForWord("i", beforeChar = '.', afterChar = null))
        assertFalse(EnglishAutoCorrect.isBoundaryEligibleForWord("i", beforeChar = '@', afterChar = null))
        assertFalse(EnglishAutoCorrect.isBoundaryEligibleForWord("i", beforeChar = ' ', afterChar = 'O'))
        assertFalse(EnglishAutoCorrect.isBoundaryEligibleForWord("i", beforeChar = ' ', afterChar = null, explicitLower = true))

        // Technical / domain / identifier boundaries
        assertFalse(EnglishAutoCorrect.isBoundaryEligibleForWord("teh", beforeChar = '.', afterChar = null))
        assertFalse(EnglishAutoCorrect.isBoundaryEligibleForWord("teh", beforeChar = '@', afterChar = null))
        assertFalse(EnglishAutoCorrect.isBoundaryEligibleForWord("teh", beforeChar = '_', afterChar = null))
        assertFalse(EnglishAutoCorrect.isBoundaryEligibleForWord("teh", beforeChar = '/', afterChar = null))
        assertFalse(EnglishAutoCorrect.isBoundaryEligibleForWord("teh", beforeChar = '-', afterChar = null))
        assertFalse(EnglishAutoCorrect.isBoundaryEligibleForWord("www", beforeChar = ' ', afterChar = null, triggerPunctuation = "."))
        assertTrue(EnglishAutoCorrect.isBoundaryEligibleForWord("teh", beforeChar = ' ', afterChar = null, triggerPunctuation = "."))

        // EditorInfo search & NO_SUGGESTIONS gating
        val searchInfo = android.view.inputmethod.EditorInfo().apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        }
        assertFalse(EnglishAutoCorrect.isEditorAutoCorrectEligible(searchInfo))
        assertFalse(EnglishAutoCorrect.isEditorDeterministicCapEligible(searchInfo))

        val noSuggestInfo = android.view.inputmethod.EditorInfo().apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        assertFalse(EnglishAutoCorrect.isEditorAutoCorrectEligible(noSuggestInfo))
        assertTrue(EnglishAutoCorrect.isEditorDeterministicCapEligible(noSuggestInfo))

        val normalInfo = android.view.inputmethod.EditorInfo().apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
        }
        assertTrue(EnglishAutoCorrect.isEditorAutoCorrectEligible(normalInfo))
        assertTrue(EnglishAutoCorrect.isEditorDeterministicCapEligible(normalInfo))
    }

    @Test
    fun tehSpaceUndoSpaceRegressionAndPairPersistedRejection() {
        val persistedMap = LinkedHashMap<com.kingzcheung.xime.service.AutoCorrectRejectPair, com.kingzcheung.xime.service.RejectPairRecord>()
        val memoryStore = object : com.kingzcheung.xime.service.RejectPairStore {
            override fun load() = LinkedHashMap(persistedMap)
            override fun save(records: Map<com.kingzcheung.xime.service.AutoCorrectRejectPair, com.kingzcheung.xime.service.RejectPairRecord>) {
                persistedMap.clear()
                persistedMap.putAll(records)
            }
        }
        val tracker = EnglishAutoCorrectTracker(memoryStore)
        val theFix = EnglishSpellCorrector.isConfidentAutoCorrection("teh", EnglishSpellCorrector.correct(trie, "teh"))
        assertNotNull(theFix)
        assertEquals("the", theFix!!.word)

        // Step 1: Type "teh" -> bar highlights "the" at slot 0, "teh" at slot 1
        val highlighted = com.kingzcheung.xime.service.CandidateState(
            pendingEnglishText = "teh",
            associationCandidates = listOf("the", "tehran"),
            englishAutoCorrectionWord = tracker.canAutoCorrect("teh", theFix, isEligibleContext = true)?.word,
        )
        assertTrue(highlighted.hasActiveEnglishAutoCorrection)
        assertEquals(listOf("the", "teh", "tehran"), highlighted.englishDisplayAssociations())

        // Step 2: Press Space -> commits "the " and arms undo
        tracker.armUndo(
            AutoCorrectUndoState(
                originalTyped = "teh",
                correctedWord = "the",
                committedText = "the ",
                sessionId = 1L,
                wasAutoCapped = false,
            ),
        )

        // Step 3: Press Backspace -> undoes to "teh", removes highlight, records pair rejection for session 1
        val undo = tracker.takeUndo(1L)
        assertNotNull(undo)
        assertEquals("teh", undo!!.originalTyped)
        tracker.noteUndoneWord(undo.originalTyped, undo.correctedWord, sessionToken = "s1", allowPersist = true)
        tracker.finishUndoneTracking()

        val afterUndo = com.kingzcheung.xime.service.CandidateState(
            pendingEnglishText = "teh",
            associationCandidates = listOf("the", "tehran"),
            englishAutoCorrectionWord = tracker.canAutoCorrect("teh", theFix, isEligibleContext = true)?.word,
        )
        // Step 4: Bar shows "teh" first, "the" second, NO highlight -> Space commits "teh "
        assertFalse(afterUndo.hasActiveEnglishAutoCorrection)
        assertEquals(listOf("teh", "the", "tehran"), afterUndo.englishDisplayAssociations())

        // Pair-specific: rejecting teh -> the must NOT block teh -> other target
        val otherTarget = SpellCorrectionCandidate("ten", "ten", 0.55f, 8.0f, 300)
        assertNotNull(tracker.canAutoCorrect("teh", otherTarget, isEligibleContext = true))

        // New session (s2): 1 rejection only suppresses the first session; s2 still allows auto-correct once
        tracker.resetForSession()
        assertNotNull(tracker.canAutoCorrect("teh", theFix, isEligibleContext = true))

        // Rejecting the same pair in a second distinct session promotes it to persisted "suggest-only"
        tracker.noteRejected("teh", "the", sessionToken = "s2", allowPersist = true)
        tracker.resetForSession()
        assertNull(tracker.canAutoCorrect("teh", theFix, isEligibleContext = true))

        // Reloading into a fresh tracker preserves persisted rejection
        val reloaded = EnglishAutoCorrectTracker(memoryStore)
        assertNull(reloaded.canAutoCorrect("teh", theFix, isEligibleContext = true))
        assertNotNull(reloaded.canAutoCorrect("teh", otherTarget, isEligibleContext = true))
    }

    @Test
    fun highlightMatchesCommitPromiseForNormalCompletions() {
        // Normal completion "tom" -> "tomorrow" has no auto-correction word, so highlight must be false.
        val tomState = com.kingzcheung.xime.service.CandidateState(
            pendingEnglishText = "tom",
            associationCandidates = listOf("tomorrow", "tomato"),
            englishAutoCorrectionWord = null,
        )
        assertFalse(tomState.hasActiveEnglishAutoCorrection)
        assertEquals(listOf("tom", "tomorrow", "tomato"), tomState.englishDisplayAssociations())
    }

    @Test
    fun reloadRevisionPreventsStaleTrackerFromOverwritingRestoredPairs() {
        val persistedMap = LinkedHashMap<com.kingzcheung.xime.service.AutoCorrectRejectPair, com.kingzcheung.xime.service.RejectPairRecord>()
        val memoryStore = object : com.kingzcheung.xime.service.RejectPairStore {
            override fun load() = LinkedHashMap(persistedMap)
            override fun save(records: Map<com.kingzcheung.xime.service.AutoCorrectRejectPair, com.kingzcheung.xime.service.RejectPairRecord>) {
                persistedMap.clear()
                persistedMap.putAll(records)
            }
        }
        val tracker = EnglishAutoCorrectTracker(memoryStore)
        val theFix = EnglishSpellCorrector.isConfidentAutoCorrection("teh", EnglishSpellCorrector.correct(trie, "teh"))!!
        tracker.noteRejected("teh", "the", sessionToken = "s1", allowPersist = true)

        // Simulate backup restore overwriting the backing store externally.
        val restoredPair = com.kingzcheung.xime.service.AutoCorrectRejectPair("adn", "and")
        persistedMap.clear()
        persistedMap[restoredPair] = com.kingzcheung.xime.service.RejectPairRecord(2, "restored", permanent = true)
        com.kingzcheung.xime.service.EnglishAutoCorrect.notifyRejectedPrefsReloaded()

        tracker.resetForSession()
        assertNotNull(tracker.canAutoCorrect("teh", theFix, isEligibleContext = true))
        val andFix = SpellCorrectionCandidate("and", "and", 0.5f, 8.0f, 100)
        assertNull(tracker.canAutoCorrect("adn", andFix, isEligibleContext = true))
        // Subsequent write must keep the restored entry instead of clobbering it with stale memory.
        tracker.noteRejected("teh", "the", sessionToken = "s2", allowPersist = true)
        assertTrue(persistedMap.containsKey(restoredPair))
    }

    @Test
    fun clearRejectedUndoableRestoresSessionAndPersistedSuppression() {
        val persistedMap = LinkedHashMap<com.kingzcheung.xime.service.AutoCorrectRejectPair, com.kingzcheung.xime.service.RejectPairRecord>()
        val memoryStore = object : com.kingzcheung.xime.service.RejectPairStore {
            override fun load() = LinkedHashMap(persistedMap)
            override fun save(records: Map<com.kingzcheung.xime.service.AutoCorrectRejectPair, com.kingzcheung.xime.service.RejectPairRecord>) {
                persistedMap.clear()
                persistedMap.putAll(records)
            }
        }
        val tracker = EnglishAutoCorrectTracker(memoryStore)
        val theFix = EnglishSpellCorrector.isConfidentAutoCorrection("teh", EnglishSpellCorrector.correct(trie, "teh"))!!
        tracker.noteRejected("teh", "the", sessionToken = "s1", allowPersist = true)
        tracker.noteRejected("teh", "the", sessionToken = "s2", allowPersist = true)
        assertNull(tracker.canAutoCorrect("teh", theFix, isEligibleContext = true))
        assertTrue(persistedMap.isNotEmpty())

        val undo = tracker.clearRejectedUndoable("teh")
        assertNotNull(undo)
        assertTrue(persistedMap.isEmpty())
        assertNotNull(tracker.canAutoCorrect("teh", theFix, isEligibleContext = true))

        undo!!.invoke()
        assertTrue(persistedMap.isNotEmpty())
        assertNull(tracker.canAutoCorrect("teh", theFix, isEligibleContext = true))
        assertNull(tracker.clearRejectedUndoable("nonexistent"))
    }
}
