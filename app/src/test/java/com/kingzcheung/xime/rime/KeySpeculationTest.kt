package com.kingzcheung.xime.rime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeySpeculationTest {
    /** 假引擎：编码是字符串，送一个键就接一个字符；[commitOn] 的键顶出上屏文字，[ignored] 的键不收。 */
    private class FakeEngine(var input: String = "", var revision: Long = 1L) : KeySpeculation.Ops<String> {
        val commitOn = mutableSetOf<Int>()
        val ignored = mutableSetOf<Int>()
        var processedKeys = 0
        var restores = 0
        val reports = mutableListOf<String>()
        override fun input() = input
        override fun process(keycode: Int): String {
            processedKeys++
            if (keycode in ignored) return "ignored"
            if (keycode in commitOn) {
                input = keycode.toChar().toString()
                return "commit:$input"
            }
            input += keycode.toChar()
            return "result:$input"
        }
        override fun processed(result: String) = result != "ignored"
        override fun committed(result: String) = if (result.startsWith("commit:")) "上屏" else ""
        override fun restore(input: String): Boolean {
            restores++
            this.input = input
            return true
        }
        override fun revision() = revision
        override fun report(event: String) { reports += event }
    }

    @Test fun aTapTakesTheResultComputedAtPressWithoutTouchingTheEngineAgain() {
        val engine = FakeEngine("ni")
        val spec = KeySpeculation(engine)
        assertTrue(spec.begin('h'.code, "map"))
        assertEquals("nih", engine.input)
        assertEquals("ni", spec.pendingBefore)
        assertEquals("result:nih", spec.take('h'.code, 0, "map"))
        assertEquals(1, engine.processedKeys)
        assertEquals(0, engine.restores)
        assertFalse(spec.hasPending)
        assertNull(spec.pendingBefore)
        assertEquals(1L, spec.hits)
    }

    @Test fun anyOtherAccessRestoresTheInputFromBeforeThePress() {
        val engine = FakeEngine("ni")
        val spec = KeySpeculation(engine)
        assertTrue(spec.begin('h'.code, "map"))
        spec.revert("access")
        assertEquals("ni", engine.input)
        assertFalse(spec.hasPending)
        assertNull(spec.pendingBefore)
        assertNull(spec.take('h'.code, 0, "map"))
        assertEquals(1L, spec.reverts)
        assertTrue(engine.reports.isEmpty())
    }

    @Test fun aDifferentKeyModifierTagOrRevisionIsNotTaken() {
        for (case in 0..4) {
            val engine = FakeEngine("ni")
            val spec = KeySpeculation(engine)
            assertTrue(spec.begin('h'.code, "map"))
            val taken = when (case) {
                0 -> spec.take('g'.code, 0, "map")
                1 -> spec.take('h'.code, 1, "map")
                2 -> spec.take('h'.code, 0, "other map")
                3 -> { engine.revision++; spec.take('h'.code, 0, "map") }
                else -> { engine.input = "nihao"; spec.take('h'.code, 0, "map") }
            }
            assertNull("case $case", taken)
            assertEquals("case $case", "ni", engine.input)
            assertFalse("case $case", spec.hasPending)
        }
    }

    @Test fun aKeyThatCommitsOrDoesNotAppendOneCharacterIsNeverLeftPending() {
        val committing = FakeEngine("ni").apply { commitOn += 'x'.code }
        val spec = KeySpeculation(committing)
        assertFalse(spec.begin('x'.code, ""))
        assertEquals("ni", committing.input)
        assertFalse(spec.hasPending)

        val ignoring = FakeEngine("ni").apply { ignored += '1'.code }
        val second = KeySpeculation(ignoring)
        assertFalse(second.begin('1'.code, ""))
        assertEquals("ni", ignoring.input)
        assertEquals(0, ignoring.restores)
        assertEquals(1L, second.declined)
    }

    @Test fun theFirstLetterOfAWordRestoresToAnEmptyComposition() {
        val engine = FakeEngine("")
        val spec = KeySpeculation(engine)
        assertTrue(spec.begin('w'.code, ""))
        assertEquals("w", engine.input)
        assertEquals("", spec.pendingBefore)
        spec.revert("long press")
        assertEquals("", engine.input)
    }

    @Test fun aNewPressReplacesAnOlderPendingOne() {
        val engine = FakeEngine("ni")
        val spec = KeySpeculation(engine)
        assertTrue(spec.begin('h'.code, ""))
        assertTrue(spec.begin('g'.code, ""))
        assertEquals("nig", engine.input)
        assertNull(spec.take('h'.code, 0, ""))
        assertEquals("ni", engine.input)
    }

    @Test fun anInputChangedBehindItsBackIsReportedAndStillRestored() {
        val engine = FakeEngine("ni")
        val spec = KeySpeculation(engine)
        assertTrue(spec.begin('h'.code, ""))
        engine.input = "something else"
        spec.revert("worker")
        assertEquals("ni", engine.input)
        assertEquals(listOf("speculation_input_changed:worker"), engine.reports)
    }

    @Test fun dropForgetsWithoutTouchingTheEngine() {
        val engine = FakeEngine("ni")
        val spec = KeySpeculation(engine)
        assertTrue(spec.begin('h'.code, ""))
        spec.drop()
        assertFalse(spec.hasPending)
        assertNull(spec.pendingBefore)
        assertEquals(0, engine.restores)
    }
}
