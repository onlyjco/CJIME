package com.kingzcheung.xime.glide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EnglishCapitalizationTest {
    @Test fun canonicalizesPronounWeekdaysMonthsLanguagesAndBrands() {
        assertEquals("I", EnglishCapitalization.canonical("i"))
        assertEquals("English", EnglishCapitalization.canonical("english"))
        assertEquals("Chinese", EnglishCapitalization.canonical("chinese"))
        assertEquals("Monday", EnglishCapitalization.canonical("monday"))
        assertEquals("January", EnglishCapitalization.canonical("january"))
        assertEquals("Google", EnglishCapitalization.canonical("google"))
        assertEquals("GitHub", EnglishCapitalization.canonical("github"))
        assertEquals("CJIME", EnglishCapitalization.canonical("cjime"))
    }

    @Test fun avoidsAmbiguousCommonWords() {
        for (word in listOf("may", "march", "august", "polish", "turkey", "hello", "glide")) {
            assertNull("should not force-cap ambiguous/ordinary word: $word", EnglishCapitalization.canonical(word))
        }
    }

    @Test fun expandedGlideVocabularyIncludesGlideProfanityAndStaysWithinBigramLimit() {
        val contractions = EnglishContractions(File("src/main/assets/english_contractions.txt").readLines().asSequence())
        val extra = glideExtraWords(File("src/main/assets/english_glide_words.txt").readLines().asSequence())
        val vocab = contractions.vocabulary(File("src/main/assets/english.txt").readLines(), extra)
        val set = vocab.toHashSet()
        assertTrue("vocab size ${vocab.size} must stay below EnglishBigrams VOCAB_LIMIT (1 shl 20)", vocab.size < (1 shl 20))
        for (required in listOf("glide", "glade", "gliding", "glided", "swamped", "uninstalled", "fuck", "shit", "bitch", "notable", "revival", "bilingual", "renamed", "asserted")) {
            assertTrue("missing required word: $required", required in set)
        }
        assertTrue("didn" !in set && "goin" !in set)
    }

    @Test fun planGlideCommitAppliesCanonicalCapitalizationAndRespectsCapsLock() {
        val cands = listOf(GlideCandidate("english", 0.1f, 0.1f))
        val normal = planGlideCommit(cands, { glideCased(it, shifted = false, capsLocked = false) }, null, null, null, null,
            displayWord = EnglishCapitalization::apply)
        assertEquals("English", normal.word)
        val locked = planGlideCommit(cands, { glideCased(it, shifted = true, capsLocked = true) }, null, null, null, null,
            displayWord = EnglishCapitalization::apply)
        assertEquals("ENGLISH", locked.word)
    }
}
