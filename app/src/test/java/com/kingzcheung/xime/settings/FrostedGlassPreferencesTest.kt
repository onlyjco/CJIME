package com.kingzcheung.xime.settings

import android.content.Context
import android.content.SharedPreferences
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class FrostedGlassPreferencesTest {
    private val context = mock<Context>()
    private val prefs = mock<SharedPreferences>()
    private val editor = mock<SharedPreferences.Editor>()
    private val values = mutableMapOf<String, Any>()

    @Before
    fun setUp() {
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)
        whenever(prefs.edit()).thenReturn(editor)
        whenever(prefs.contains(any())).thenAnswer { values.containsKey(it.getArgument<String>(0)) }
        whenever(prefs.getBoolean(any(), any())).thenAnswer {
            values[it.getArgument<String>(0)] as? Boolean ?: it.getArgument<Boolean>(1)
        }
        whenever(prefs.getInt(any(), any())).thenAnswer {
            values[it.getArgument<String>(0)] as? Int ?: it.getArgument<Int>(1)
        }
        whenever(prefs.getString(any(), any())).thenAnswer {
            values[it.getArgument<String>(0)] as? String ?: it.getArgument<String?>(1)
        }
        whenever(prefs.getFloat(any(), any())).thenAnswer {
            values[it.getArgument<String>(0)] as? Float ?: it.getArgument<Float>(1)
        }
        whenever(editor.putString(any(), any())).thenAnswer {
            values[it.getArgument(0)] = it.getArgument<String>(1); editor
        }
        whenever(editor.putBoolean(any(), any())).thenAnswer {
            values[it.getArgument(0)] = it.getArgument<Boolean>(1); editor
        }
        whenever(editor.putFloat(any(), any())).thenAnswer {
            values[it.getArgument(0)] = it.getArgument<Float>(1); editor
        }
        whenever(editor.putInt(any(), any())).thenAnswer {
            values[it.getArgument(0)] = it.getArgument<Int>(1); editor
        }
    }

    private fun legacy(config: FrostedGlassConfig) {
        values[FrostedGlassPreferences.KEY_BLUR_RADIUS] = config.blurRadiusDp
        values[FrostedGlassPreferences.KEY_BACKGROUND_OPACITY] = config.backgroundOpacity
        values[FrostedGlassPreferences.KEY_KEY_OPACITY] = config.keyOpacity
    }

    @Test fun `fresh appearances have swapped defaults without writing preferences`() {
        assertEquals(FrostedGlassConfig(false, 10f, 0.8f, 0.2f), FrostedGlassPreferences.read(context, true))
        assertEquals(FrostedGlassConfig(false, 10f, 0.2f, 0.8f), FrostedGlassPreferences.read(context, false))
        assertTrue(values.isEmpty())
    }

    @Test fun `light and dark opacities are kept separately`() {
        // 用户反馈 11-03：白天黑夜两个设置不能同时保留。调一套不能改另一套。
        val dark = FrostedGlassConfig(true, 12f, 0.61f, 0.29f)
        SettingsPreferences.setDarkMode(context, 1)
        FrostedGlassPreferences.save(context, dark)
        FrostedGlassPreferences.save(context, dark.copy(backgroundOpacity = 0.47f))
        assertEquals(0.29f, FrostedGlassPreferences.read(context).keyOpacity)
        SettingsPreferences.setDarkMode(context, 0)
        assertEquals(FrostedGlassConfig.defaults(false, enabled = true), FrostedGlassPreferences.read(context))
        val light = FrostedGlassPreferences.read(context)
        FrostedGlassPreferences.save(context, light.copy(keyOpacity = 0.76f))
        assertEquals(light.copy(keyOpacity = 0.76f), FrostedGlassPreferences.read(context))
        SettingsPreferences.setDarkMode(context, 1)
        assertEquals(dark.copy(backgroundOpacity = 0.47f), FrostedGlassPreferences.read(context))
        SettingsPreferences.setDarkMode(context, 0)
        assertEquals(light.copy(keyOpacity = 0.76f), FrostedGlassPreferences.read(context))
    }

    @Test fun `explicit rendered appearance overrides global light mode`() {
        values["dark_mode"] = 0
        assertEquals(FrostedGlassConfig.defaults(false), FrostedGlassPreferences.read(context))
        assertEquals(FrostedGlassConfig.defaults(true), FrostedGlassPreferences.read(context, true))
        values["dark_mode"] = 1
        assertEquals(FrostedGlassConfig.defaults(false), FrostedGlassPreferences.read(context, false))
    }

    @Test fun `saving either appearance keeps the other and shares only the switch`() {
        val dark = FrostedGlassConfig(true, 17f, 0.36f, 0.72f)
        val light = FrostedGlassConfig(true, 13f, 0.27f, 0.83f)
        FrostedGlassPreferences.save(context, dark, true)
        FrostedGlassPreferences.save(context, light, false)
        assertEquals(FrostedGlassProfiles(light, dark), FrostedGlassPreferences.readProfiles(context))
        FrostedGlassPreferences.save(context, dark.copy(enabled = false), true)
        assertEquals(FrostedGlassProfiles(light.copy(enabled = false), dark.copy(enabled = false)),
            FrostedGlassPreferences.readProfiles(context))
    }

    @Test fun `normalization uses the matching appearance defaults and leaves unrelated settings alone`() {
        values["key_glow_enabled"] = true
        values["keyboard_alpha"] = 0.8f
        FrostedGlassPreferences.saveProfiles(context, FrostedGlassProfiles(
            light = FrostedGlassConfig(true, Float.NaN, Float.POSITIVE_INFINITY, -2f),
            dark = FrostedGlassConfig(true, 50f, Float.NaN, 8f),
        ))
        assertEquals(FrostedGlassConfig(true, 10f, 0.2f, 0f), FrostedGlassPreferences.read(context, false))
        assertEquals(FrostedGlassConfig(true, 40f, 0.8f, 1f), FrostedGlassPreferences.read(context, true))
        assertEquals(true, values["key_glow_enabled"])
        assertEquals(0.8f, values["keyboard_alpha"])
    }

    @Test fun `theme selection preserves material switch and both appearances`() {
        val profiles = FrostedGlassProfiles(
            FrostedGlassConfig(true, 13f, 0.3f, 0.6f), FrostedGlassConfig(true, 17f, 0.6f, 0.3f))
        FrostedGlassPreferences.saveProfiles(context, profiles)
        for (palette in listOf("pure_black", "lavender_purple", "soft_blue", "transparent_glass", "custom_user_theme")) {
            SettingsPreferences.setKeyboardTheme(context, palette)
            assertEquals(palette, SettingsPreferences.getKeyboardTheme(context))
            assertEquals(profiles, FrostedGlassPreferences.readProfiles(context))
        }
    }

    @Test fun `changing colour never enables a disabled material`() {
        val profiles = FrostedGlassProfiles(FrostedGlassConfig.defaults(false), FrostedGlassConfig.defaults(true))
        FrostedGlassPreferences.saveProfiles(context, profiles)
        SettingsPreferences.setKeyboardTheme(context, "soft_blue")
        assertEquals(profiles, FrostedGlassPreferences.readProfiles(context))
        assertEquals("soft_blue", SettingsPreferences.getKeyboardTheme(context))
    }

    @Test fun `enabling and disabling glass never replaces the selected colour`() {
        SettingsPreferences.setKeyboardTheme(context, "lavender_purple")
        val customized = FrostedGlassProfiles(
            FrostedGlassConfig(true, 19f, 0.2f, 0.8f), FrostedGlassConfig(true, 15f, 0.8f, 0.2f))
        for (enabled in listOf(true, false, true)) {
            FrostedGlassPreferences.saveProfiles(context, customized.withEnabled(enabled))
            assertEquals("lavender_purple", SettingsPreferences.getKeyboardTheme(context))
            assertEquals(customized.withEnabled(enabled), FrostedGlassPreferences.readProfiles(context))
        }
    }

    @Test fun `reading fixed gradient theme preserves enabled state opacity and blur without migration`() {
        for (enabled in listOf(false, true)) {
            val profiles = FrostedGlassProfiles(
                FrostedGlassConfig(enabled, 12f, 0.3f, 0.6f), FrostedGlassConfig(enabled, 17f, 0.6f, 0.3f))
            FrostedGlassPreferences.saveProfiles(context, profiles)
            values["keyboard_theme"] = "transparent_glass"
            val before = values.toMap()
            assertEquals("transparent_glass", SettingsPreferences.getKeyboardTheme(context))
            assertEquals(profiles, FrostedGlassPreferences.readProfiles(context))
            assertEquals(before, values)
            assertFalse(values.containsKey("glass_palette_split_migrated"))
        }
    }

    @Test fun `selecting fixed gradient and another colour preserves all material parameters`() {
        for (enabled in listOf(false, true)) {
            val profiles = FrostedGlassProfiles(
                FrostedGlassConfig(enabled, 7f, 0.31f, 0.68f), FrostedGlassConfig(enabled, 23f, 0.68f, 0.31f))
            FrostedGlassPreferences.saveProfiles(context, profiles)
            val parameters = values.filterKeys { it != "keyboard_theme" }
            for (theme in listOf("transparent_glass", "soft_blue", "transparent_glass")) {
                SettingsPreferences.setKeyboardTheme(context, theme)
                assertEquals(theme, SettingsPreferences.getKeyboardTheme(context))
                assertEquals(profiles, FrostedGlassPreferences.readProfiles(context))
                assertEquals(parameters, values.filterKeys { it != "keyboard_theme" })
            }
        }
    }

    @Test fun `existing legacy colour migration preserves independent material switch`() {
        values["keyboard_theme"] = "858AdvanceColor"
        values[FrostedGlassPreferences.KEY_ENABLED] = true
        SettingsPreferences.setKeyboardTheme(context, "lavender_purple")
        assertEquals("lavender_purple", SettingsPreferences.getKeyboardTheme(context))
        assertTrue(FrostedGlassPreferences.read(context, true).enabled)
    }

    @Test fun `all appearance and display keys participate in preference updates`() {
        for (suffix in listOf("_dark", "_light")) {
            assertTrue(FrostedGlassPreferences.keys.contains(FrostedGlassPreferences.KEY_BLUR_RADIUS + suffix))
            assertTrue(FrostedGlassPreferences.keys.contains(FrostedGlassPreferences.KEY_BACKGROUND_OPACITY + suffix))
            assertTrue(FrostedGlassPreferences.keys.contains(FrostedGlassPreferences.KEY_KEY_OPACITY + suffix))
        }
        assertTrue(FrostedGlassPreferences.keys.contains(FrostedGlassPreferences.KEY_LIGHT_PANEL_CUSTOM))
        assertTrue(FrostedGlassPreferences.keys.contains("dark_mode"))
    }

    @Test fun `light panel custom mark survives saving either appearance and never reaches dark`() {
        // 浅色页亲手拖过背景不透明度：记下来，之后切深色再保存也不丢；深色外观永远不带这个标记。
        FrostedGlassPreferences.save(context, FrostedGlassConfig(true, 10f, 0.3f, 0.8f, lightPanelCustom = true), false)
        assertTrue(FrostedGlassPreferences.read(context, false).lightPanelCustom)
        assertFalse(FrostedGlassPreferences.read(context, true).lightPanelCustom)
        FrostedGlassPreferences.save(context, FrostedGlassPreferences.read(context, true).copy(blurRadiusDp = 14f), true)
        assertTrue(FrostedGlassPreferences.read(context, false).lightPanelCustom)
        assertEquals(0.3f, FrostedGlassPreferences.read(context, false).backgroundOpacity, 0f)
        assertTrue(FrostedGlassPreferences.keys.contains(FrostedGlassPreferences.KEY_LIGHT_PANEL_CUSTOM))
    }
}
