package com.kingzcheung.xime.settings

import com.kingzcheung.xime.service.CandidateState
import com.kingzcheung.xime.service.englishDisplayAssociations
import com.kingzcheung.xime.service.typedEnglishWordIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EnglishCandidatePinsTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    @Test
    fun pinUnpinAndApplyToDisplayAssociations() {
        val dir = tempDir.root
        assertTrue(EnglishCandidatePins.pin(dir, "he", "hello", 1))
        assertEquals(0, EnglishCandidatePins.pinnedIndex(dir, "he", "hello"))
        assertTrue(EnglishCandidatePins.pin(dir, "he", "help", 3))
        assertEquals(2, EnglishCandidatePins.pinnedIndex(dir, "he", "help"))

        val state = CandidateState(
            pendingEnglishText = "he",
            associationCandidates = listOf("her", "here", "help", "hello"),
            englishPins = EnglishCandidatePins.pinsFor(dir, "he"),
        )
        assertEquals(listOf("hello", "he", "help", "her", "here"), state.englishDisplayAssociations())
        assertEquals(1, state.typedEnglishWordIndex)

        assertTrue(EnglishCandidatePins.unpin(dir, "he", "hello"))
        assertEquals(-1, EnglishCandidatePins.pinnedIndex(dir, "he", "hello"))
        assertTrue(EnglishCandidatePins.unpinWordEverywhere(dir, "HELP"))
        assertFalse(EnglishCandidatePins.unpin(dir, "he", "help"))
    }
}
