package com.kingzcheung.xime.settings

import android.content.Context
import android.content.SharedPreferences
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class HardwareKeyboardPreferencesTest {
    private val context = mock<Context>()
    private val prefs = mock<SharedPreferences>()
    private val editor = mock<SharedPreferences.Editor>()
    private val values = mutableMapOf<String, Boolean>()
    private val floatValues = mutableMapOf<String, Float>()
    private val sets = mutableMapOf<String, Set<String>>()
    private val strings = mutableMapOf<String, String>()

    @Before fun setUp() {
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)
        whenever(prefs.edit()).thenReturn(editor)
        whenever(prefs.getBoolean(any(), any())).thenAnswer {
            values[it.getArgument<String>(0)] ?: it.getArgument<Boolean>(1)
        }
        whenever(editor.putBoolean(any(), any())).thenAnswer {
            values[it.getArgument(0)] = it.getArgument<Boolean>(1)
            editor
        }
        whenever(prefs.getFloat(any(), any())).thenAnswer {
            floatValues[it.getArgument<String>(0)] ?: it.getArgument<Float>(1)
        }
        whenever(editor.putFloat(any(), any())).thenAnswer {
            floatValues[it.getArgument(0)] = it.getArgument<Float>(1)
            editor
        }
        whenever(prefs.getStringSet(any(), org.mockito.kotlin.anyOrNull())).thenAnswer { sets[it.getArgument<String>(0)] }
        whenever(editor.putStringSet(any(), any())).thenAnswer {
            sets[it.getArgument(0)] = it.getArgument<Set<String>>(1).toSet()
            editor
        }
        whenever(prefs.getString(any(), org.mockito.kotlin.anyOrNull())).thenAnswer { strings[it.getArgument<String>(0)] }
        whenever(editor.putString(any(), any())).thenAnswer {
            strings[it.getArgument(0)] = it.getArgument<String>(1)
            editor
        }
    }

    @Test fun passthroughAppsAreEmptyByDefaultAndToggle() {
        // #265：默认没有单独直通的应用。
        assertEquals(emptySet<String>(), HardwareKeyboardPreferences.read(context).passthroughApps)
        HardwareKeyboardPreferences.setPassthroughApp(context, "com.example.remote", true)
        HardwareKeyboardPreferences.setPassthroughApp(context, "com.example.emu", true)
        assertEquals(setOf("com.example.remote", "com.example.emu"), HardwareKeyboardPreferences.read(context).passthroughApps)
        HardwareKeyboardPreferences.setPassthroughApp(context, "com.example.remote", false)
        assertEquals(setOf("com.example.emu"), HardwareKeyboardPreferences.read(context).passthroughApps)
    }

    @Test fun lastAppAndRecentAppsAreRememberedForTheSettingsPage() {
        assertNull(HardwareKeyboardPreferences.lastApp(context))
        assertEquals(emptyList<String>(), HardwareKeyboardPreferences.recentApps(context))
        HardwareKeyboardPreferences.noteLastApp(context, "com.example.one")
        HardwareKeyboardPreferences.noteLastApp(context, "com.example.two")
        HardwareKeyboardPreferences.noteLastApp(context, "com.example.three")
        HardwareKeyboardPreferences.noteLastApp(context, "com.example.four")
        HardwareKeyboardPreferences.noteLastApp(context, "com.example.five")
        HardwareKeyboardPreferences.noteLastApp(context, "com.example.six")
        HardwareKeyboardPreferences.noteLastApp(context, "com.example.three")
        assertEquals("com.example.three", HardwareKeyboardPreferences.lastApp(context))
        assertEquals(
            listOf("com.example.three", "com.example.six", "com.example.five", "com.example.four", "com.example.two"),
            HardwareKeyboardPreferences.recentApps(context),
        )
    }

    @Test fun existingUsersKeepAllPagingGroupsWithoutWritingPreferences() {
        values[HardwareKeyboardPreferences.PREFIX + "follow_cursor"] = false
        val original = values.toMap()

        val read = HardwareKeyboardPreferences.read(context)
        assertEquals(HardwareKeyboardOptions(followCursor = false), read)
        assertTrue(read.shiftTap)
        assertTrue(read.avoidEditor)
        assertEquals(original, values)
    }

    @Test fun gamePassthroughIsOffByDefaultAndPersists() {
        assertFalse(HardwareKeyboardPreferences.read(context).gamePassthrough)
        HardwareKeyboardPreferences.set(context, "game_passthrough", true)
        assertEquals(HardwareKeyboardOptions(gamePassthrough = true), HardwareKeyboardPreferences.read(context))
        HardwareKeyboardPreferences.set(context, "game_passthrough", false)
        assertEquals(HardwareKeyboardOptions(), HardwareKeyboardPreferences.read(context))
    }

    @Test fun toolShortcutsAreOnByDefaultAndPersist() {
        assertTrue(HardwareKeyboardPreferences.read(context).toolShortcuts)
        HardwareKeyboardPreferences.set(context, "tool_shortcuts", false)
        assertEquals(HardwareKeyboardOptions(toolShortcuts = false), HardwareKeyboardPreferences.read(context))
        HardwareKeyboardPreferences.set(context, "tool_shortcuts", true)
        assertEquals(HardwareKeyboardOptions(), HardwareKeyboardPreferences.read(context))
    }

    @Test fun eachPagingChoicePersistsIndependentlyAndDoesNotChangeShortcuts() {
        for (mask in 0..7) {
            HardwareKeyboardPreferences.set(context, "page_minus_equals", mask and 1 != 0)
            HardwareKeyboardPreferences.set(context, "page_brackets", mask and 2 != 0)
            HardwareKeyboardPreferences.set(context, "page_comma_period", mask and 4 != 0)
            assertEquals(HardwareKeyboardOptions(
                pageMinusEquals = mask and 1 != 0,
                pageBrackets = mask and 2 != 0,
                pageCommaPeriod = mask and 4 != 0,
            ), HardwareKeyboardPreferences.read(context))
        }
        assertEquals(3, values.size)
    }

    @Test fun quickCandidateShortcutsAreOffByDefaultAndPersistIndependently() {
        val initial = HardwareKeyboardPreferences.read(context)
        assertFalse(initial.selectSecondSemicolon)
        assertFalse(initial.selectThirdApostrophe)

        HardwareKeyboardPreferences.set(context, "select_second_semicolon", true)
        assertEquals(HardwareKeyboardOptions(selectSecondSemicolon = true), HardwareKeyboardPreferences.read(context))

        HardwareKeyboardPreferences.set(context, "select_third_apostrophe", true)
        assertEquals(
            HardwareKeyboardOptions(selectSecondSemicolon = true, selectThirdApostrophe = true),
            HardwareKeyboardPreferences.read(context),
        )

        HardwareKeyboardPreferences.set(context, "select_second_semicolon", false)
        assertEquals(HardwareKeyboardOptions(selectThirdApostrophe = true), HardwareKeyboardPreferences.read(context))
    }

    @Test fun rightAltVoiceHoldCollapseIdleFadeScaleAndPositionPersist() {
        val defaults = HardwareKeyboardPreferences.read(context)
        assertTrue(defaults.rightAltVoiceHold)
        assertFalse(defaults.showAssociations)
        assertFalse(defaults.collapseKeyboard)
        assertFalse(defaults.collapseLanguage)
        assertTrue(defaults.collapseEmoji)
        assertTrue(defaults.collapseClipboard)
        assertTrue(defaults.collapseVoice)
        assertFalse(defaults.collapseSettings)
        assertTrue(defaults.idleFade)
        assertEquals(1f, defaults.toolbarScale, 0.0001f)
        assertNull(HardwareKeyboardPreferences.readToolbarPosition(context))

        HardwareKeyboardPreferences.set(context, "right_alt_voice_hold", false)
        HardwareKeyboardPreferences.set(context, "show_associations", true)
        HardwareKeyboardPreferences.set(context, "collapse_keyboard", true)
        HardwareKeyboardPreferences.set(context, "collapse_emoji", false)
        HardwareKeyboardPreferences.set(context, "collapse_settings", true)
        HardwareKeyboardPreferences.set(context, "idle_fade", false)
        HardwareKeyboardPreferences.setFloat(context, "toolbar_scale", 0.85f)
        HardwareKeyboardPreferences.setToolbarPosition(
            context,
            com.kingzcheung.xime.ui.keyboard.HardwareToolbarPosition(0.25f, 0.7f),
        )

        val changed = HardwareKeyboardPreferences.read(context)
        assertFalse(changed.rightAltVoiceHold)
        assertTrue(changed.showAssociations)
        assertTrue(changed.collapseKeyboard)
        assertFalse(changed.collapseLanguage)
        assertFalse(changed.collapseEmoji)
        assertTrue(changed.collapseClipboard)
        assertTrue(changed.collapseVoice)
        assertTrue(changed.collapseSettings)
        assertFalse(changed.idleFade)
        assertEquals(0.85f, changed.toolbarScale, 0.0001f)
        assertEquals(
            com.kingzcheung.xime.ui.keyboard.HardwareToolbarPosition(0.25f, 0.7f),
            HardwareKeyboardPreferences.readToolbarPosition(context),
        )
        // 验证标准 QWERTY 物理键盘邻键表覆盖 q/e 等相邻键。
        val qwerty = com.kingzcheung.xime.keyboard.standardQwertyLetterNeighbors()
        assertTrue(qwerty.contains("q:wa") || qwerty.contains("q:aw"))
        assertTrue(qwerty.contains("e:") && qwerty.substringAfter("e:").substringBefore(";").contains('w'))
    }
}
