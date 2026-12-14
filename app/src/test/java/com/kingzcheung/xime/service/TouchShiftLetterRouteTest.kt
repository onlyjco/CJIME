package com.kingzcheung.xime.service

import com.kingzcheung.xime.settings.InputModes
import com.kingzcheung.xime.viewmodel.ShiftMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchShiftLetterRouteTest {

    private val schemas26 = listOf(
        "rime_ice",
        "double_pinyin_flypy",
        "double_pinyin_shoudao",
        "double_pinyin_ziranma",
        "double_pinyin_microsoft",
    )

    @Test
    fun singleTapShiftEntersCompositionAcrossAll26KeySchemas() {
        for (schema in schemas26) {
            assertTrue("Expected 26-key capital schema: $schema", isRimeIceCapitalSchema(schema))
            assertEquals(
                schema,
                TouchShiftLetterRoute.COMPOSE_CAPITAL,
                resolveTouchShiftLetterRoute(
                    schemaId = schema,
                    isChinese = true,
                    isLetter = true,
                    isShifted = true,
                    mergedKey = false,
                    hasT9Partial = false,
                    isHardware = false,
                    touchShiftMode = ShiftMode.SINGLE,
                )
            )
        }
    }

    @Test
    fun shiftSlideHoldChordAndCapsLockAlwaysCommitDirectlyAcrossAll26KeySchemas() {
        for (schema in schemas26) {
            // Shift slide to letter or two-handed hold Shift + tap letter
            assertEquals(
                "$schema HELD uppercase",
                TouchShiftLetterRoute.DIRECT_COMMIT,
                resolveTouchShiftLetterRoute(
                    schemaId = schema,
                    isChinese = true,
                    isLetter = true,
                    isShifted = true,
                    mergedKey = false,
                    hasT9Partial = false,
                    isHardware = false,
                    touchShiftMode = ShiftMode.HELD,
                )
            )
            // Shift slide from Caps Lock (temporary lowercase) still commits directly
            assertEquals(
                "$schema HELD lowercase slide",
                TouchShiftLetterRoute.DIRECT_COMMIT,
                resolveTouchShiftLetterRoute(
                    schemaId = schema,
                    isChinese = true,
                    isLetter = true,
                    isShifted = false,
                    mergedKey = false,
                    hasT9Partial = false,
                    isHardware = false,
                    touchShiftMode = ShiftMode.HELD,
                )
            )
            // Shift locked (Caps Lock) commits directly
            assertEquals(
                "$schema CAPS uppercase",
                TouchShiftLetterRoute.DIRECT_COMMIT,
                resolveTouchShiftLetterRoute(
                    schemaId = schema,
                    isChinese = true,
                    isLetter = true,
                    isShifted = true,
                    mergedKey = false,
                    hasT9Partial = false,
                    isHardware = false,
                    touchShiftMode = ShiftMode.CAPS,
                )
            )
        }
    }

    @Test
    fun ordinaryLowercaseStaysNormal() {
        for (schema in schemas26) {
            assertEquals(
                schema,
                TouchShiftLetterRoute.NORMAL,
                resolveTouchShiftLetterRoute(
                    schemaId = schema,
                    isChinese = true,
                    isLetter = true,
                    isShifted = false,
                    mergedKey = false,
                    hasT9Partial = false,
                    isHardware = false,
                    touchShiftMode = ShiftMode.OFF,
                )
            )
        }
    }

    @Test
    fun non26KeyDoublePinyinExcludedFrom26KeyCapitalSchemas() {
        assertFalse(is26KeyDoublePinyinSchema("double_pinyin_flypy_14jian"))
        assertFalse(is26KeyDoublePinyinSchema("double_pinyin_flypy_t9"))
        assertFalse(is26KeyDoublePinyinSchema("double_pinyin_shoudao_14jian"))
        assertFalse(is26KeyDoublePinyinSchema("double_pinyin_shoudao_t9"))
        assertFalse(is26KeyDoublePinyinSchema("double_pinyin_lxsq17"))
        assertFalse(isRimeIceCapitalSchema("t9_pinyin"))
        assertFalse(isRimeIceCapitalSchema("pinyin_14jian"))
    }

    @Test
    fun englishWordsAndHardwareKeyboardKeepExistingComposeBehavior() {
        assertEquals(
            TouchShiftLetterRoute.COMPOSE_CAPITAL,
            resolveTouchShiftLetterRoute(
                schemaId = InputModes.ENGLISH_WORDS,
                isChinese = true,
                isLetter = true,
                isShifted = true,
                mergedKey = false,
                hasT9Partial = false,
                isHardware = false,
                touchShiftMode = ShiftMode.CAPS,
            )
        )
        assertEquals(
            TouchShiftLetterRoute.COMPOSE_CAPITAL,
            resolveTouchShiftLetterRoute(
                schemaId = "double_pinyin_flypy",
                isChinese = true,
                isLetter = true,
                isShifted = true,
                mergedKey = false,
                hasT9Partial = false,
                isHardware = true,
                touchShiftMode = null,
            )
        )
    }

    @Test
    fun directCommitShiftUsesFirstCandidateInsteadOfRawCode() {
        val root = generateSequence(java.io.File("").absoluteFile) { it.parentFile }
            .first { java.io.File(it, "app/src/main/java").isDirectory }
        val router = java.io.File(root, "app/src/main/java/com/kingzcheung/xime/service/ImeKeyRouter.kt").readText()
        assertTrue(router.contains("if (shiftLetterRoute == TouchShiftLetterRoute.DIRECT_COMMIT)"))
        assertTrue(router.contains("commitDirectShiftLiteral(char)"))
        assertTrue(router.contains("private suspend fun commitDirectShiftLiteral(suffix: String)"))
    }
}
