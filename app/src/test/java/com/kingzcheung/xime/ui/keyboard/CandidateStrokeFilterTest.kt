package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidateStrokeFilterTest {
    @Test fun filtersByFirstCharacterAndPreservesAlternateCodes() {
        val table = CandidateStrokeTable(mapOf("王" to listOf("hhsh"), "重" to listOf("phsh", "shsh")))
        assertTrue(table.matches("王国", "hhs"))
        assertTrue(table.matches("重庆", "sh"))
        assertFalse(table.matches("王国", "hsp"))
        assertFalse(table.matches("未知", "h"))
    }
    @Test fun binaryRoundTripPreservesSupplementaryPlaneAndAlternateStrokes() {
        val extB = String(Character.toChars(0x20000)) // 𠀀
        val source = CandidateStrokeTable(mapOf(
            "王" to listOf("hhsh"),
            "重" to listOf("phsh", "shsh"),
            "雷" to listOf("hnzsnnnnszhsh"),
            extB to listOf("hspnz"),
        ))
        val out = java.io.ByteArrayOutputStream()
        source.writeBinary(out)
        val decoded = CandidateStrokeTable.readBinary(java.io.ByteArrayInputStream(out.toByteArray()))
        assertEquals(source.characterCount, decoded.characterCount)
        assertEquals(source.strokeSequenceCount, decoded.strokeSequenceCount)
        assertEquals(source.totalStrokeBytes, decoded.totalStrokeBytes)
        assertTrue(decoded.matches("王国", "hhs"))
        assertTrue(decoded.matches("重庆", "phsh"))
        assertTrue(decoded.matches("重庆", "shsh"))
        assertTrue(decoded.matches("雷雨", "hN"))
        assertTrue(decoded.matches("${extB}字", "hspn"))
        assertFalse(decoded.matches("${extB}字", "s"))
    }
    @Test fun shortLeftDotMatchesBothDotAndAmbiguousShortFallingStroke() {
        val table = CandidateStrokeTable(mapOf("雷" to listOf("hnzsnnnnszhsh"), "某" to listOf("hpzs")))
        val shortLeft = listOf(Offset(40f, 0f), Offset(26f, 18f))
        assertEquals('N', classifyCandidateStroke(shortLeft))
        assertTrue(table.matches("雷", "hN"))
        assertTrue(table.matches("某", "hN"))
        assertFalse(table.matches("某", "hn"))
        assertEquals("丶", candidateStrokeLabel("N"))
    }

    @Test fun shortDiagonalDotsAreIndependentOfDensityAndLongLeftStrokeRemainsPie() {
        val dot = listOf(Offset(0f, 0f), Offset(12f, 16f))
        assertEquals('n', classifyCandidateStroke(dot))
        assertEquals('n', classifyCandidateStroke(dot.map { it * 3f }, density = 3f))
        assertEquals('p', classifyCandidateStroke(listOf(Offset(60f, 0f), Offset(0f, 70f))))
    }
    @Test fun longerSteepDotsRemainDistinctFromMostlyVerticalStrokes() {
        val rightDot = listOf(Offset(0f, 0f), Offset(14f, 48f))
        val leftDot = listOf(Offset(20f, 0f), Offset(6f, 48f))
        val vertical = listOf(Offset(0f, 0f), Offset(5f, 48f))
        assertEquals('n', classifyCandidateStroke(rightDot))
        assertEquals('n', classifyCandidateStroke(listOf(Offset(0f, 0f), Offset(4f, 20f))))
        assertEquals('N', classifyCandidateStroke(leftDot))
        assertEquals('s', classifyCandidateStroke(vertical))
        assertEquals('n', classifyCandidateStroke(rightDot.map { it * 3f }, density = 3f))
        val table = CandidateStrokeTable(mapOf("雷" to listOf("hnzsnnnnszhsh"), "中" to listOf("szhsh")))
        assertTrue(table.matches("雷", "hN"))
        assertFalse(table.matches("中", "N"))
    }
    @Test fun deletingByDragClearsOnlyOnceEvenWhenMovingBackAndForth() {
        var clearCount = 0
        val drag = strokeFilterDeleteDrag { clearCount++ }
        drag.move(0)
        drag.move(1)
        drag.move(3)
        drag.move(0)
        drag.move(-2)
        drag.finish()
        assertEquals(1, clearCount)
    }
    @Test fun recognizesFiveStrokeDirections() {
        fun stroke(vararg p: Pair<Float, Float>) = classifyCandidateStroke(p.map { Offset(it.first, it.second) })
        assertEquals('h', stroke(0f to 0f, 80f to 2f))
        assertEquals('s', stroke(0f to 0f, 1f to 80f))
        assertEquals('p', stroke(60f to 0f, 0f to 70f))
        assertEquals('n', stroke(0f to 0f, 60f to 70f))
        assertEquals('z', stroke(0f to 0f, 80f to 0f, 80f to 80f))
        // Pure upward swipes belong to key symbol swipes and must not be classified as 竖.
        assertEquals(null, stroke(0f to 80f, 1f to 0f))
    }

    @Test fun keyAreaStrokeYieldsUpwardAndDefersShortDownwardForSymbolSwipes() {
        val slop = 8f
        val actPx = 34f
        val downPx = 80f
        // Upward swipe (straight or slightly slanted thumb swipe) yields immediately to key swipe-up symbol
        assertEquals(
            KeyboardAreaStrokeDecision.YIELD_TO_KEY,
            evaluateKeyboardAreaStrokeActivation(
                dx = 3f, dy = -20f, elapsedMs = 50L,
                touchSlopPx = slop, activationPx = actPx, minActivationMs = 75L,
                deferDownwardSwipe = true, downwardActivationPx = downPx,
            )
        )
        assertEquals(
            KeyboardAreaStrokeDecision.YIELD_TO_KEY,
            evaluateKeyboardAreaStrokeActivation(
                dx = 16f, dy = -16f, elapsedMs = 50L,
                touchSlopPx = slop, activationPx = actPx, minActivationMs = 75L,
                deferDownwardSwipe = true, downwardActivationPx = downPx,
            )
        )
        // Short downward swipe (straight or slightly slanted, < 80px) waits so symbol swipe-down can trigger on release
        assertEquals(
            KeyboardAreaStrokeDecision.WAIT,
            evaluateKeyboardAreaStrokeActivation(
                dx = 4f, dy = 56f, elapsedMs = 110L,
                touchSlopPx = slop, activationPx = actPx, minActivationMs = 75L,
                deferDownwardSwipe = true, downwardActivationPx = downPx,
            )
        )
        assertEquals(
            KeyboardAreaStrokeDecision.WAIT,
            evaluateKeyboardAreaStrokeActivation(
                dx = 30f, dy = 40f, elapsedMs = 110L,
                touchSlopPx = slop, activationPx = actPx, minActivationMs = 75L,
                deferDownwardSwipe = true, downwardActivationPx = downPx,
            )
        )
        // Deliberate long vertical downward stroke (84px >= 80px, 150ms >= 140ms) activates as 丨
        assertEquals(
            KeyboardAreaStrokeDecision.ACTIVATE,
            evaluateKeyboardAreaStrokeActivation(
                dx = 4f, dy = 84f, elapsedMs = 150L,
                touchSlopPx = slop, activationPx = actPx, minActivationMs = 75L,
                deferDownwardSwipe = true, downwardActivationPx = downPx,
            )
        )
        // When swipe symbol protection is off (deferDownwardSwipe = false), vertical down activates at standard 34px / 75ms
        assertEquals(
            KeyboardAreaStrokeDecision.ACTIVATE,
            evaluateKeyboardAreaStrokeActivation(
                dx = 3f, dy = 36f, elapsedMs = 80L,
                touchSlopPx = slop, activationPx = actPx, minActivationMs = 75L,
                deferDownwardSwipe = false, downwardActivationPx = downPx,
            )
        )
        // Horizontal (横) and 45-degree diagonal (撇/捺) strokes stay responsive at standard 34px / 75ms
        assertEquals(
            KeyboardAreaStrokeDecision.ACTIVATE,
            evaluateKeyboardAreaStrokeActivation(
                dx = 38f, dy = 2f, elapsedMs = 80L,
                touchSlopPx = slop, activationPx = actPx, minActivationMs = 75L,
                deferDownwardSwipe = true, downwardActivationPx = downPx,
            )
        )
        assertEquals(
            KeyboardAreaStrokeDecision.ACTIVATE,
            evaluateKeyboardAreaStrokeActivation(
                dx = -28f, dy = 28f, elapsedMs = 80L,
                touchSlopPx = slop, activationPx = actPx, minActivationMs = 75L,
                deferDownwardSwipe = true, downwardActivationPx = downPx,
            )
        )
    }

    @Test fun keyboardStrokeFilterCommitsFirstCandidateOnAnySymbol() {
        // When keyboard stroke filter is ON, non-sentence symbols (e.g. （, -, @) also commit 1st candidate first.
        assertTrue(
            com.kingzcheung.xime.service.shouldCommitCandidateBeforeLiteral(
                hardware = false,
                strokeKeyboard = false,
                keyboardStrokeFilterOn = true,
                isDigit = false,
                isSentencePunctuation = false,
                punctuationCommitsCandidate = false,
            )
        )
        // Active stroke filter (e.g. spacebar stroke filter) also commits 1st candidate before symbol.
        assertTrue(
            com.kingzcheung.xime.service.shouldCommitCandidateBeforeLiteral(
                hardware = false,
                strokeKeyboard = false,
                keyboardStrokeFilterOn = false,
                strokeFiltered = true,
                isDigit = false,
                isSentencePunctuation = false,
                punctuationCommitsCandidate = false,
            )
        )
        // When keyboard stroke filter is OFF and punctuationCommitsCandidate is OFF, symbols keep raw code.
        assertFalse(
            com.kingzcheung.xime.service.shouldCommitCandidateBeforeLiteral(
                hardware = false,
                strokeKeyboard = false,
                keyboardStrokeFilterOn = false,
                isDigit = false,
                isSentencePunctuation = true,
                punctuationCommitsCandidate = false,
            )
        )
        // Hardware keyboard keeps existing raw-code rules even if keyboard stroke filter is ON.
        assertFalse(
            com.kingzcheung.xime.service.shouldCommitCandidateBeforeLiteral(
                hardware = true,
                strokeKeyboard = false,
                keyboardStrokeFilterOn = true,
                isDigit = false,
                isSentencePunctuation = true,
                punctuationCommitsCandidate = true,
            )
        )
    }

    @Test
    fun chinesePunctuationPolicyIncludesUnspecifiedExternalSchemas() {
        val external = com.kingzcheung.xime.settings.InputProfiles.describe("my_custom_rime_schema")
        assertEquals(com.kingzcheung.xime.settings.InputLanguage.UNSPECIFIED, external.language)
        assertEquals(com.kingzcheung.xime.settings.InputScheme.EXTERNAL, external.scheme)
        assertTrue(com.kingzcheung.xime.service.supportsChinesePunctuationPolicy(external))

        val builtinZh = com.kingzcheung.xime.settings.InputProfiles.describe("rime_ice")
        assertTrue(com.kingzcheung.xime.service.supportsChinesePunctuationPolicy(builtinZh))

        val english = com.kingzcheung.xime.settings.InputProfiles.describe(com.kingzcheung.xime.settings.InputModes.ENGLISH)
        assertFalse(com.kingzcheung.xime.service.supportsChinesePunctuationPolicy(english))

        val japanese = com.kingzcheung.xime.settings.InputProfiles.describe(com.kingzcheung.xime.settings.JapaneseSchemas.ROMAJI_ID)
        assertFalse(com.kingzcheung.xime.service.supportsChinesePunctuationPolicy(japanese))

        // All symbols (paired symbols, swipe corner symbols, sentence punctuation) trigger candidate-first when enabled.
        listOf("，", "。", "（", "“", "《", "【", "(", "[", "+", "-", "@", "#", "~", "/", "…").forEach { sym ->
            assertTrue("Expected symbol $sym to match", com.kingzcheung.xime.service.isPunctuationOrSymbol(sym))
        }
        assertFalse(com.kingzcheung.xime.service.isPunctuationOrSymbol(".com"))
        assertFalse(com.kingzcheung.xime.service.isPunctuationOrSymbol("abc"))
    }
}
