package com.kingzcheung.xime.ui.theme

import android.content.SharedPreferences
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.SettingsPreferences

private fun hclColor(hue: Float, chroma: Float, lightness: Float): Color {
    val s = (chroma / 100f).coerceIn(0f, 1f)
    val l = (lightness / 100f).coerceIn(0f, 1f)
    return Color(ColorUtils.HSLToColor(floatArrayOf(hue, s, l)))
}

private fun deriveSecondaryHue(hue: Float): Float {
    return (hue + 30f) % 360f
}

private fun deriveTertiaryHue(hue: Float): Float {
    return (hue + 60f) % 360f
}

private fun hslOf(color: Color): FloatArray {
    val argb = color.toArgb()
    val h = FloatArray(3)
    ColorUtils.RGBToHSL(
        (argb shr 16) and 0xFF,
        (argb shr 8) and 0xFF,
        argb and 0xFF,
        h
    )
    return h
}

private fun generateColorScheme(seed: Color, seedContainer: Color, dark: Boolean): ColorScheme {
    val hsl = hslOf(seed)
    val hue = hsl[0]
    val sat = hsl[1]
    val p = sat.coerceAtMost(0.6f)

    if (dark) {
        return darkColorScheme(
            primary = seed,
            onPrimary = hclColor(hue, 0f, 20f),
            primaryContainer = seedContainer,
            onPrimaryContainer = hclColor(hue, p * 20f, 90f),
            secondary = hclColor(deriveSecondaryHue(hue), p * 40f, 80f),
            onSecondary = hclColor(deriveSecondaryHue(hue), p * 0f, 20f),
            secondaryContainer = hclColor(deriveSecondaryHue(hue), p * 30f, 30f),
            onSecondaryContainer = hclColor(deriveSecondaryHue(hue), p * 20f, 90f),
            tertiary = hclColor(deriveTertiaryHue(hue), p * 30f, 80f),
            onTertiary = hclColor(deriveTertiaryHue(hue), p * 0f, 20f),
            tertiaryContainer = hclColor(deriveTertiaryHue(hue), p * 20f, 30f),
            onTertiaryContainer = hclColor(deriveTertiaryHue(hue), p * 0f, 90f),
            background = hclColor(hue, 0f, 6f),
            surface = hclColor(hue, p * 5f, 6f),
            surfaceDim = hclColor(hue, p * 5f, 4f),
            surfaceBright = hclColor(hue, p * 5f, 14f),
            surfaceContainerLowest = hclColor(hue, p * 5f, 2f),
            surfaceContainerLow = hclColor(hue, p * 5f, 18f),
            surfaceContainer = hclColor(hue, p * 5f, 22f),
            surfaceContainerHigh = hclColor(hue, p * 5f, 26f),
            surfaceContainerHighest = hclColor(hue, p * 5f, 30f),
            onBackground = hclColor(hue, 0f, 90f),
            onSurface = hclColor(hue, 0f, 90f),
            surfaceVariant = hclColor(hue, p * 10f, 30f),
            onSurfaceVariant = hclColor(hue, 0f, 80f),
            outline = hclColor(hue, 0f, 60f),
            outlineVariant = hclColor(hue, 0f, 30f),
            inverseSurface = hclColor(hue, 0f, 90f),
            inverseOnSurface = hclColor(hue, 0f, 10f),
            inversePrimary = hclColor(hue, p * 80f, 40f),
            surfaceTint = seed
        )
    } else {
        return lightColorScheme(
            primary = seed,
            onPrimary = hclColor(hue, 0f, 100f),
            primaryContainer = seedContainer,
            onPrimaryContainer = hclColor(hue, p * 20f, 10f),
            secondary = hclColor(deriveSecondaryHue(hue), p * 40f, 40f),
            onSecondary = hclColor(deriveSecondaryHue(hue), p * 0f, 100f),
            secondaryContainer = hclColor(deriveSecondaryHue(hue), p * 30f, 90f),
            onSecondaryContainer = hclColor(deriveSecondaryHue(hue), p * 20f, 10f),
            tertiary = hclColor(deriveTertiaryHue(hue), p * 30f, 40f),
            onTertiary = hclColor(deriveTertiaryHue(hue), p * 0f, 100f),
            tertiaryContainer = hclColor(deriveTertiaryHue(hue), p * 20f, 90f),
            onTertiaryContainer = hclColor(deriveTertiaryHue(hue), p * 0f, 10f),
            background = hclColor(hue, 0f, 96f),
            onBackground = hclColor(hue, 0f, 10f),
            surface = hclColor(hue, p * 5f, 96f),
            surfaceDim = hclColor(hue, p * 5f, 92f),
            surfaceBright = hclColor(hue, p * 5f, 98f),
            surfaceContainerLowest = hclColor(hue, p * 5f, 99f),
            surfaceContainerLow = hclColor(hue, p * 5f, 94f),
            surfaceContainer = hclColor(hue, p * 5f, 92f),
            surfaceContainerHigh = hclColor(hue, p * 5f, 90f),
            surfaceContainerHighest = hclColor(hue, p * 5f, 86f),
            onSurface = hclColor(hue, 0f, 10f),
            surfaceVariant = hclColor(hue, p * 10f, 90f),
            onSurfaceVariant = hclColor(hue, 0f, 35f),
            outline = hclColor(hue, 0f, 50f),
            outlineVariant = hclColor(hue, 0f, 80f),
            inverseSurface = hclColor(hue, 0f, 20f),
            inverseOnSurface = hclColor(hue, 0f, 95f),
            inversePrimary = hclColor(hue, p * 80f, 80f),
            surfaceTint = seed
        )
    }
}

/**
 * 设置页独立护眼配色（方案 1：深海石板蓝），与键盘配色主题彻底解耦。
 * 暗色采用深炭蓝灰底（#121418）配柔和灰白字（#E4E7EE）与冰雾蓝强调色（#7AB8FF），避免纯黑纯白眩光；
 * 浅色采用微灰白底（#F5F6F9）配纯白卡片（#FFFFFF）与沉稳钴蓝强调色（#2563EB）。
 */
private val SettingsDarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF7AB8FF),
    onPrimary = Color(0xFF091E36),
    primaryContainer = Color(0xFF1E3A5F),
    onPrimaryContainer = Color(0xFFD6E9FF),
    secondary = Color(0xFF94B4D8),
    onSecondary = Color(0xFF10253B),
    secondaryContainer = Color(0xFF243347),
    onSecondaryContainer = Color(0xFFD8E6F8),
    tertiary = Color(0xFF7CCAC0),
    onTertiary = Color(0xFF0A2E2A),
    tertiaryContainer = Color(0xFF1C3A37),
    onTertiaryContainer = Color(0xFFCFF5EF),
    background = Color(0xFF121418),
    onBackground = Color(0xFFE4E7EE),
    surface = Color(0xFF121418),
    onSurface = Color(0xFFE4E7EE),
    surfaceDim = Color(0xFF0E1014),
    surfaceBright = Color(0xFF272C36),
    surfaceContainerLowest = Color(0xFF0E1014),
    surfaceContainerLow = Color(0xFF1B1F26),
    surfaceContainer = Color(0xFF20252E),
    surfaceContainerHigh = Color(0xFF252B35),
    surfaceContainerHighest = Color(0xFF2D3441),
    surfaceVariant = Color(0xFF252B35),
    onSurfaceVariant = Color(0xFF939CA8),
    outline = Color(0xFF5A6475),
    outlineVariant = Color(0xFF2E3542),
    inverseSurface = Color(0xFFE4E7EE),
    inverseOnSurface = Color(0xFF171A20),
    inversePrimary = Color(0xFF2563EB),
    surfaceTint = Color(0xFF7AB8FF),
)

private val SettingsLightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF102A63),
    secondary = Color(0xFF475569),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF1E293B),
    tertiary = Color(0xFF0F8B7D),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD4F3EE),
    onTertiaryContainer = Color(0xFF083D37),
    background = Color(0xFFF5F6F9),
    onBackground = Color(0xFF1A1D24),
    surface = Color(0xFFF5F6F9),
    onSurface = Color(0xFF1A1D24),
    surfaceDim = Color(0xFFE9ECF2),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF0F2F7),
    surfaceContainerHigh = Color(0xFFE8EBF2),
    surfaceContainerHighest = Color(0xFFDFE4EE),
    surfaceVariant = Color(0xFFE8EBF2),
    onSurfaceVariant = Color(0xFF5E6674),
    outline = Color(0xFF7C8596),
    outlineVariant = Color(0xFFD7DCE6),
    inverseSurface = Color(0xFF1F242D),
    inverseOnSurface = Color(0xFFF1F3F7),
    inversePrimary = Color(0xFF7AB8FF),
    surfaceTint = Color(0xFF2563EB),
)

@Composable
fun XimeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeId: String? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    var currentThemeId by remember { mutableStateOf(themeId ?: SettingsPreferences.getKeyboardTheme(context)) }
    var configDarkThemeId by remember { mutableStateOf(KeysConfigHelper.loadThemeIdForMode(context, true)) }

    DisposableEffect(context, themeId) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "keyboard_theme" && themeId == null) {
                currentThemeId = SettingsPreferences.getKeyboardTheme(context)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val effectiveThemeId = if (themeId != null) {
        themeId
    } else if (darkTheme) {
        configDarkThemeId.takeIf { it.isNotEmpty() } ?: currentThemeId
    } else {
        currentThemeId
    }
    val colorScheme = if (darkTheme) SettingsDarkColorScheme else SettingsLightColorScheme

    CompositionLocalProvider(
        LocalKeyboardPalette provides resolveKeyboardPalette(effectiveThemeId, darkTheme),
        LocalDensity provides Density(
            density = LocalDensity.current.density,
            fontScale = 1.0f
        )
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
