package com.kingzcheung.xime.rime

import com.kingzcheung.xime.settings.EnglishCandidatePins
import com.kingzcheung.xime.settings.EnglishWordMemory
import com.kingzcheung.xime.settings.SentenceBlockList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RimeForgetUndoHelpersTest {

    @Test
    fun restorePinPlaceCallsTopPinForZeroAndIndexedPinForPositive() {
        val calls = mutableListOf<String>()
        assertTrue(
            restorePinPlace(
                place = 0,
                pinTop = { calls += "top"; true },
                pinAt = { target -> calls += "at:$target"; true },
            ),
        )
        assertTrue(
            restorePinPlace(
                place = 2,
                pinTop = { calls += "top"; true },
                pinAt = { target -> calls += "at:$target"; true },
            ),
        )
        assertEquals(listOf("top", "at:2"), calls)
    }

    @Test
    fun forgetSideFilesCoverEnglishAndChineseSideTables() {
        assertEquals(
            setOf(
                EnglishWordMemory.FILE_NAME,
                EnglishWordMemory.FREQ_FILE_NAME,
                EnglishWordMemory.DEMOTED_FILE_NAME,
                EnglishCandidatePins.FILE_NAME,
            ),
            ENGLISH_FORGET_SIDE_FILES.toSet(),
        )
        assertTrue(
            FORGET_SIDE_FILES.containsAll(
                listOf(
                    EnglishWordMemory.FILE_NAME,
                    EnglishWordMemory.FREQ_FILE_NAME,
                    EnglishWordMemory.DEMOTED_FILE_NAME,
                    EnglishCandidatePins.FILE_NAME,
                    SentenceBlockList.FILE_NAME,
                    "cyime_zh_word_freq.txt",
                    "cylm_learned.tsv",
                ),
            ),
        )
    }
}
