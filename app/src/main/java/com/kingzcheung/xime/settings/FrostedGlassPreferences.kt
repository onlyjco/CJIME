package com.kingzcheung.xime.settings

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration

data class FrostedGlassConfig(
    val enabled: Boolean = false,
    val blurRadiusDp: Float = 10f,
    val backgroundOpacity: Float = 0.8f,
    val keyOpacity: Float = 0.2f,
    /**
     * 只对浅色外观：用户在浅色页亲手拖过「背景不透明度」。拖过后白色玻璃不再补到 88%，
     * 工具栏也不再单独补厚，整块跟着滑条走（用户反馈 11-03：更新后工具栏不跟着透明度调整）。
     */
    val lightPanelCustom: Boolean = false,
    /** 玻璃模式下为候选栏文字与图标垫反色柔光托底；使用自定义背景图时自动关闭。 */
    val textHaloEnabled: Boolean = true,
) {
    fun normalized(defaults: FrostedGlassConfig = FrostedGlassConfig.defaults(true)): FrostedGlassConfig = copy(
        blurRadiusDp = (blurRadiusDp.takeIf { it.isFinite() } ?: defaults.blurRadiusDp).coerceIn(0f, 40f),
        backgroundOpacity = (backgroundOpacity.takeIf { it.isFinite() } ?: defaults.backgroundOpacity).coerceIn(0f, 1f),
        keyOpacity = (keyOpacity.takeIf { it.isFinite() } ?: defaults.keyOpacity).coerceIn(0f, 1f),
    )

    companion object {
        fun defaults(isDark: Boolean, enabled: Boolean = false) = FrostedGlassConfig(
            enabled = enabled, blurRadiusDp = 10f,
            backgroundOpacity = if (isDark) 0.8f else 0.2f,
            keyOpacity = if (isDark) 0.2f else 0.8f,
        )
    }
}

data class FrostedGlassProfiles(val light: FrostedGlassConfig, val dark: FrostedGlassConfig) {
    fun forAppearance(isDark: Boolean): FrostedGlassConfig = if (isDark) dark else light
    fun withEnabled(enabled: Boolean) = copy(light = light.copy(enabled = enabled), dark = dark.copy(enabled = enabled))
    fun withTextHaloEnabled(enabled: Boolean) = copy(light = light.copy(textHaloEnabled = enabled), dark = dark.copy(textHaloEnabled = enabled))

    /**
     * 只换 [isDark] 这一套；另一套除了共用的玻璃开关都不动。
     * 原来两套共用一对不透明度、切深浅时互换，调浅色就改了深色（用户反馈 11-03：白天黑夜两个设置不能同时保留）。
     */
    fun withAppearance(config: FrostedGlassConfig, isDark: Boolean): FrostedGlassProfiles {
        val current = config.normalized(FrostedGlassConfig.defaults(isDark))
        val opposite = forAppearance(!isDark).copy(enabled = current.enabled, textHaloEnabled = current.textHaloEnabled)
        return if (isDark) FrostedGlassProfiles(opposite, current) else FrostedGlassProfiles(current, opposite)
    }
}

/** One material switch; blur and both opacities are stored per appearance (light and dark never overwrite each other). */
object FrostedGlassPreferences {
    const val KEY_ENABLED = "frosted_glass_enabled"
    const val KEY_BLUR_RADIUS = "frosted_glass_blur_radius_dp"
    const val KEY_BACKGROUND_OPACITY = "frosted_glass_background_opacity"
    const val KEY_KEY_OPACITY = "frosted_glass_key_opacity"
    const val KEY_LIGHT_PANEL_CUSTOM = "frosted_glass_light_panel_custom"
    const val KEY_TEXT_HALO = "frosted_glass_text_halo"
    private val parameterKeys = listOf(KEY_BLUR_RADIUS, KEY_BACKGROUND_OPACITY, KEY_KEY_OPACITY)
    private fun appearanceKey(key: String, dark: Boolean) = key + if (dark) "_dark" else "_light"

    val keys: Set<String> = (parameterKeys.map { appearanceKey(it, true) } +
        parameterKeys.map { appearanceKey(it, false) } +
        listOf(KEY_ENABLED, KEY_LIGHT_PANEL_CUSTOM, KEY_TEXT_HALO, "keyboard_theme", "dark_mode")).toSet()

    fun isDark(context: Context): Boolean = when (SettingsPreferences.getEffectiveDarkMode(context)) {
        0 -> false
        2 -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        else -> true
    }

    fun read(context: Context, isDark: Boolean = FrostedGlassPreferences.isDark(context)): FrostedGlassConfig =
        readProfiles(context).forAppearance(isDark)

    fun readProfiles(context: Context): FrostedGlassProfiles {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val enabled = prefs.getBoolean(KEY_ENABLED, false)
        val textHalo = prefs.getBoolean(KEY_TEXT_HALO, true)
        fun readAppearance(dark: Boolean): FrostedGlassConfig {
            val defaults = FrostedGlassConfig.defaults(dark, enabled)
            return FrostedGlassConfig(
                enabled,
                prefs.getFloat(appearanceKey(KEY_BLUR_RADIUS, dark), defaults.blurRadiusDp),
                prefs.getFloat(appearanceKey(KEY_BACKGROUND_OPACITY, dark), defaults.backgroundOpacity),
                prefs.getFloat(appearanceKey(KEY_KEY_OPACITY, dark), defaults.keyOpacity),
                lightPanelCustom = !dark && prefs.getBoolean(KEY_LIGHT_PANEL_CUSTOM, false),
                textHaloEnabled = textHalo,
            ).normalized(defaults)
        }
        return FrostedGlassProfiles(readAppearance(false), readAppearance(true))
    }

    fun save(context: Context, config: FrostedGlassConfig, isDark: Boolean = FrostedGlassPreferences.isDark(context)) {
        val previous = readProfiles(context)
        saveProfiles(context, previous.withAppearance(config, isDark))
    }

    fun saveProfiles(context: Context, profiles: FrostedGlassProfiles) {
        val enabled = profiles.dark.enabled
        val textHalo = profiles.dark.textHaloEnabled
        val editor = SettingsPreferences.getPrefsPublic(context).edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putBoolean(KEY_LIGHT_PANEL_CUSTOM, profiles.light.lightPanelCustom)
            .putBoolean(KEY_TEXT_HALO, textHalo)
        val dark = profiles.dark.normalized(FrostedGlassConfig.defaults(true))
        val light = profiles.light.normalized(FrostedGlassConfig.defaults(false))
        writeAppearance(editor, dark, true)
        writeAppearance(editor, light, false)
        editor.apply()
    }

    private fun writeAppearance(editor: SharedPreferences.Editor, config: FrostedGlassConfig, dark: Boolean) {
        editor.putFloat(appearanceKey(KEY_BLUR_RADIUS, dark), config.blurRadiusDp)
            .putFloat(appearanceKey(KEY_BACKGROUND_OPACITY, dark), config.backgroundOpacity)
            .putFloat(appearanceKey(KEY_KEY_OPACITY, dark), config.keyOpacity)
    }
}
