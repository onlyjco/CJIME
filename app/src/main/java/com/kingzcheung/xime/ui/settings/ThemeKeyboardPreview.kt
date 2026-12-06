package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.LocalKeyCornerRadius
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.crispShadowColor
import com.kingzcheung.xime.ui.keyboard.frostedKeyColor
import com.kingzcheung.xime.ui.theme.KeyShapes
import com.kingzcheung.xime.ui.theme.KeyboardColorScheme
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.keyDividerColor
import com.kingzcheung.xime.ui.theme.keyDividerFrame
import com.kingzcheung.xime.ui.theme.keyboardBackground

private val QWERTY_ROW0 = listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P")
private val QWERTY_ROW1 = listOf("A", "S", "D", "F", "G", "H", "J", "K", "L")
private val QWERTY_ROW2 = listOf("Z", "X", "C", "V", "B", "N", "M")

/** 玻璃预览后面的“宿主页面”：浅色时的浅底、深色时的深底。 */
internal fun glassPreviewHost(isDark: Boolean): Color = if (isDark) Color(0xFF121214) else Color(0xFFF4F4F6)

@Composable
internal fun ThemeKeyboardPreview(
    theme: KeyboardColorScheme,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    colorThemeId: String = theme.id,
) {
    val bgColor = if (isDark) theme.keyboardBgDark else theme.keyboardBgLight
    val accent = if (isDark) theme.accentDark else theme.accentLight

    val kbColors = KeysConfigHelper.getKeyboardColors()
    val longToColor: (Long) -> Color = { if (it > 0xFFFFFF) Color(it) else Color(0xFF000000 or it) }
    val specialKeyColor = com.kingzcheung.xime.ui.theme.resolvedSpecialKeyColor(
        theme,
        isDark,
        (if (isDark) kbColors.specialKeyBgColorDark else kbColors.specialKeyBgColor)?.let(longToColor),
    )
    val enterKeyColor = KeyboardThemes.getEnterKeyColor(colorThemeId, isDark)
    val specialTextColor = if (isDark) Color.White else KeyboardThemes.getSpecialKeyTextColor(colorThemeId, false)
    val textColor = KeyboardThemes.getKeyTextColorOverride(colorThemeId, isDark)
        ?: if (isDark) longToColor(kbColors.keyTextColorDark) else longToColor(kbColors.keyTextColor)
    val keyColor = KeyboardThemes.getKeyBgColorOverride(colorThemeId, isDark)
        ?: if (isDark) longToColor(kbColors.keyBgColorDark) else longToColor(kbColors.keyBgColor)
    val candidateTextColor = KeyboardThemes.getCandidateTextColorOverride(colorThemeId, isDark)
        ?: if (isDark) longToColor(kbColors.candidateTextColorDark)
        else longToColor(kbColors.candidateTextColor)
    val selectedTextColor = KeyboardThemes.getCandidateSelectedTextColorOverride(colorThemeId, isDark)
        ?: if (isDark) theme.candidateSelectedTextColorDark else theme.candidateSelectedTextColorLight
    val context = LocalContext.current
    val candidateTextSize = SettingsPreferences.getCandidateTextSize(context)

    val keyShape = KeyShapes.current
    val seamless = keyShape.isSeamless
    val keyGap = if (seamless) 0.dp else 4.dp
    val keyPad = if (seamless) Modifier else Modifier.padding(0.5.dp, 2.dp)
    val cornerRadius = KeysConfigHelper.getKeyboardKeyConfig().cornerRadius.dp

    CompositionLocalProvider(
        LocalKeyCornerRadius provides cornerRadius,
    ) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(12.dp))
                .keyboardBackground(
                    theme.keyboardBackground,
                    isDark,
                    bgColor,
                    LocalKeyboardInputPreferences.current.frostedGlass,
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = if (seamless) 0.dp else 4.dp,
                        end = if (seamless) 0.dp else 4.dp,
                        bottom = if (seamless) 0.dp else 8.dp,
                    ),
            ) {
                CandidateBarPreview(accent, candidateTextColor, selectedTextColor, candidateTextSize)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(keyGap),
                        ) {
                            QWERTY_ROW0.forEach { key ->
                                PreviewKey(key, keyColor, textColor, 1f, extraModifier = keyPad)
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = if (seamless) 0.dp else 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(keyGap),
                        ) {
                            QWERTY_ROW1.forEachIndexed { index, key ->
                                val w = if (seamless && (index == 0 || index == QWERTY_ROW1.lastIndex)) 1.5f else 1f
                                PreviewKey(key, keyColor, textColor, w, extraModifier = keyPad)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .fillMaxHeight(),
                        horizontalArrangement = Arrangement.spacedBy(keyGap),
                    ) {
                        PreviewKey(
                            label = "",
                            icon = rememberVectorPainter(com.kingzcheung.xime.ui.keyboard.ShiftKeyIcons.Off),
                            color = specialKeyColor,
                            textColor = specialTextColor,
                            weight = 1.4f,
                            extraModifier = keyPad,
                        )

                        Row(
                            modifier = Modifier
                                .weight(7f)
                                .fillMaxHeight(),
                            horizontalArrangement = Arrangement.spacedBy(keyGap),
                        ) {
                            QWERTY_ROW2.forEach { key ->
                                PreviewKey(key, keyColor, textColor, 1f, extraModifier = keyPad)
                            }
                        }

                        PreviewKey(
                            label = "",
                            icon = rememberVectorPainter(Icons.AutoMirrored.Filled.Backspace),
                            color = specialKeyColor,
                            textColor = specialTextColor,
                            weight = 1.4f,
                            extraModifier = keyPad,
                        )
                    }

                    val bottom = com.kingzcheung.xime.ui.keyboard.QwertyBottomRowWeights.Standard
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(keyGap),
                    ) {
                        PreviewKey("!@#", specialKeyColor, specialTextColor, bottom.mode, extraModifier = keyPad)
                        PreviewKey("123", specialKeyColor, specialTextColor, bottom.mode, extraModifier = keyPad)
                        PreviewKey("，", keyColor, textColor, bottom.punctuation, extraModifier = keyPad)
                        PreviewKey("空格", keyColor, textColor, bottom.space - bottom.punctuation, fontSize = 9.sp, extraModifier = keyPad)
                        PreviewKey("。", keyColor, textColor, bottom.punctuation, extraModifier = keyPad)
                        PreviewKey(
                            "",
                            specialKeyColor,
                            specialTextColor,
                            bottom.language,
                            icon = rememberVectorPainter(Icons.Default.Language),
                            extraModifier = keyPad,
                        )
                        PreviewKey("确定", enterKeyColor, specialTextColor, bottom.enter, extraModifier = keyPad)
                    }
                }
            }
        }
    }
}

@Composable
private fun CandidateBarPreview(
    accent: Color,
    textColor: Color,
    selectedTextColor: Color,
    textSize: Int,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PreviewCandidate("CJIME", true, accent, textColor, selectedTextColor, textSize)
            Spacer(modifier = Modifier.width(4.dp))
            PreviewCandidate("输入法", false, accent, textColor, selectedTextColor, textSize)
        }
    }
}

@Composable
private fun PreviewCandidate(
    text: String,
    isSelected: Boolean,
    accent: Color,
    textColor: Color,
    selectedTextColor: Color,
    textSize: Int,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (isSelected) accent.copy(alpha = 0.2f) else Color.Transparent)
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            color = if (isSelected) selectedTextColor else textColor,
            fontSize = textSize.sp,
            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun RowScope.PreviewKey(
    label: String,
    color: Color,
    textColor: Color,
    weight: Float,
    icon: Painter? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = 14.sp,
    extraModifier: Modifier = Modifier,
) {
    val glass = LocalKeyboardInputPreferences.current.frostedGlass
    val shadow = KeysConfigHelper.getKeyboardShadow()
    val density = LocalDensity.current
    val shadowModifier = remember(shadow, KeyShapes.current, density, color, glass.enabled) {
        if (shadow.enabled && !glass.enabled && !KeyShapes.current.isSeamless) {
            val offsetPx = with(density) { shadow.elevation.dp.toPx() }
            val cornerPx = with(density) { KeyShapes.current.radius(shadow.shapeRadius).dp.toPx() }
            Modifier.drawBehind {
                drawRoundRect(
                    color = crispShadowColor(color),
                    topLeft = Offset(0f, offsetPx),
                    size = size,
                    cornerRadius = CornerRadius(cornerPx),
                )
            }
        } else Modifier
    }

    Box(
        modifier = extraModifier
            .weight(weight)
            .fillMaxHeight()
            .fillMaxWidth()
            .then(shadowModifier)
            .clip(RoundedCornerShape(LocalKeyCornerRadius.current))
            .background(frostedKeyColor(color, textColor, glass))
            .then(if (KeyShapes.current.hasDividerFrame) Modifier.keyDividerFrame(keyDividerColor(textColor)) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(
                painter = icon,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(20.dp),
            )
        } else {
            Text(
                text = label,
                fontSize = fontSize,
                color = textColor,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}
