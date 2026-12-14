package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardKeyLabelCaseTest {
    @Test
    fun `both input modes follow shift while preserving configured labels and merged keys`() {
        val assetText = """
            keyboard:
              qwerty:
                keys:
                  q: { tap: "q" }
                  qw: { tap: { label: "qw", value: "q" } }
                  r: { tap: { label: "拼音r", value: "r" } }
                  s: { tap: { label: "Shift↑", value: "s" } }
                  t: { tap: { label: "中A", value: "t" } }
              qwerty_en:
                keys:
                  q: { tap: "q" }
                  r: { tap: { label: "英r", value: "r" } }
        """.trimIndent()
        val chinese = requireNotNull(KeysConfigHelper.parseKeyboardYamlSection(assetText, "qwerty"))
        val english = requireNotNull(KeysConfigHelper.parseKeyboardYamlSection(assetText, "qwerty_en"))
        KeysConfigHelper.withGestureConfigsForTest(chinese, english) {
            for (ascii in listOf(false, true)) {
                assertEquals("q", KeysConfigHelper.getKeyDisplayLabel("q", ascii, false))
                assertEquals("Q", KeysConfigHelper.getKeyDisplayLabel("q", ascii, true))
                assertEquals("q", KeysConfigHelper.getKeyDisplayLabel("q", ascii, false))
                // No custom entry: the key identifier still follows the same casing rule.
                assertEquals("x", KeysConfigHelper.getKeyDisplayLabel("x", ascii, false))
                assertEquals("X", KeysConfigHelper.getKeyDisplayLabel("x", ascii, true))
            }
            assertEquals("qw", KeysConfigHelper.getKeyDisplayLabel("qw", false, false))
            assertEquals("QW", KeysConfigHelper.getKeyDisplayLabel("qw", false, true))
            assertEquals("q", KeysConfigHelper.getKeyCommitValue("qw", false))
            for (shifted in listOf(false, true)) {
                assertEquals("拼音r", KeysConfigHelper.getKeyDisplayLabel("r", false, shifted))
                assertEquals("英r", KeysConfigHelper.getKeyDisplayLabel("r", true, shifted))
                assertEquals("Shift↑", KeysConfigHelper.getKeyDisplayLabel("s", false, shifted))
                assertEquals("中A", KeysConfigHelper.getKeyDisplayLabel("t", false, shifted))
            }
        }
    }

    @Test
    fun `schema bindings preserve builtin package custom priority and block shared builtin override`() {
        val merged = KeysConfigHelper.mergeSchemaSectionBindings(
            builtIn = mapOf(
                "pinyin_14jian" to "qwerty_14",
                "t9_pinyin" to "t9",
            ),
            packageBindingsList = listOf(
                mapOf(
                    "pkg_schema" to "qwerty_pkg",
                    "pkg_tries_shared" to "qwerty",
                    "pkg_tries_t9" to "t9",
                    "pinyin_14jian" to "qwerty_pkg_override",
                ),
            ),
            custom = mapOf(
                "pinyin_14jian" to "qwerty_custom",
            ),
        )
        assertEquals("qwerty_custom", merged["pinyin_14jian"])
        assertEquals("qwerty_pkg", merged["pkg_schema"])
        assertEquals("t9", merged["t9_pinyin"])
        assertEquals(null, merged["pkg_tries_shared"])
        assertEquals(null, merged["pkg_tries_t9"])
    }

    @Test
    fun `button layout and chinese gesture priority stay deterministic`() {
        val defaultGesture = KeyGestureConfig(tap = GestureDef(label = "d", value = "d"))
        val pkgGesture = KeyGestureConfig(tap = GestureDef(label = "p", value = "p"))
        val customGesture = KeyGestureConfig(tap = GestureDef(label = "c", value = "c"))
        val sectionGesture = KeyGestureConfig(tap = GestureDef(label = "s", value = "s"))
        val snapshot = KeysConfigHelper.KeysConfigSnapshot(
            buttonLayoutZh = ButtonLayout.STANDARD,
            buttonLayoutEn = ButtonLayout.COMPACT,
            sectionButtonLayouts = mapOf("qwerty_pkg" to ButtonLayout.COMPACT),
            pkgSchemaButtonLayouts = mapOf("s1" to ButtonLayout.COMPACT, "s2" to ButtonLayout.STANDARD),
            customSectionButtonLayouts = mapOf("qwerty_custom" to ButtonLayout.COMPACT),
            keyGestureConfigZhDefault = mapOf("a" to defaultGesture, "b" to defaultGesture),
            keyGestureConfigZhBase = mapOf("a" to customGesture),
            symbolCustomZh = mapOf("a" to customGesture),
            pkgSchemaGestures = mapOf("s1" to mapOf("a" to pkgGesture, "b" to pkgGesture)),
            mergedGestureConfigs = mapOf("qwerty_pkg" to mapOf("a" to sectionGesture)),
        )
        // Custom section > package schema > section > zh default.
        assertEquals(ButtonLayout.COMPACT, KeysConfigHelper.resolveButtonLayout(snapshot, false, "s2", "qwerty_custom"))
        assertEquals(ButtonLayout.COMPACT, KeysConfigHelper.resolveButtonLayout(snapshot, false, "s1", null))
        assertEquals(ButtonLayout.COMPACT, KeysConfigHelper.resolveButtonLayout(snapshot, false, "other", "qwerty_pkg"))
        assertEquals(ButtonLayout.STANDARD, KeysConfigHelper.resolveButtonLayout(snapshot, false, "other", null))
        assertEquals(ButtonLayout.COMPACT, KeysConfigHelper.resolveButtonLayout(snapshot, true, "other", null))

        // Standard 26-key with package gestures: zhDefault < pkg < symbolCustomZh.
        val resolved26 = KeysConfigHelper.resolveChineseGestures(snapshot, "s1", null, null, null)
        assertEquals("c", resolved26["a"]?.tap?.label)
        assertEquals("p", resolved26["b"]?.tap?.label)

        // Merged section: pkg < section gestures.
        val resolvedSection = KeysConfigHelper.resolveChineseGestures(snapshot, "s1", "qwerty_pkg", null, null)
        assertEquals("s", resolvedSection["a"]?.tap?.label)
        assertEquals("p", resolvedSection["b"]?.tap?.label)
    }
}
