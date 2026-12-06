package com.kingzcheung.xime.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalDigitRoutingTest {

    @Test
    fun wanxiangDefaultSelectKeysDoNotHijackCornerDigitSwipeWhileComposing() {
        assertFalse(
            shouldRouteExternalDigitToRime(
                digit = '1',
                inAlphabet = true,
                isSelectKey = true,
                hasCandidates = true,
                composingInput = "nihao",
                recognizerLeadChars = setOf('R', 'V', 'U', '/', '`'),
            )
        )
    }

    @Test
    fun sbxmNonDigitSelectKeysStillRouteDigitsToRime() {
        assertTrue(
            shouldRouteExternalDigitToRime(
                digit = '1',
                inAlphabet = true,
                isSelectKey = false,
                hasCandidates = true,
                composingInput = "ab",
                recognizerLeadChars = emptySet(),
            )
        )
    }

    @Test
    fun wanxiangRecognizerPrefixStillRoutesDigitsToRime() {
        assertTrue(
            shouldRouteExternalDigitToRime(
                digit = '2',
                inAlphabet = true,
                isSelectKey = true,
                hasCandidates = true,
                composingInput = "V1+",
                recognizerLeadChars = setOf('R', 'V', 'U', '/', '`'),
            )
        )
    }

    @Test
    fun digitNotInAlphabetNeverRoutesToRime() {
        assertFalse(
            shouldRouteExternalDigitToRime(
                digit = '5',
                inAlphabet = false,
                isSelectKey = false,
                hasCandidates = false,
                composingInput = "ni",
                recognizerLeadChars = setOf('V'),
            )
        )
    }
}
