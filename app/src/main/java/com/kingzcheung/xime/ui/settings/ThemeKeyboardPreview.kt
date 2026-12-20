package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.rememberKeyCustomStyleConfig
import kotlin.math.roundToInt
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.LocalKeyCornerRadius
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.crispShadowColor
import com.kingzcheung.xime.ui.keyboard.frostedKeyColor
import com.kingzcheung.xime.ui.theme.KeyShapes
import com.kingzcheung.xime.ui.theme.KeyboardColorScheme
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius
import com.kingzcheung.xime.ui.theme.keyCapShape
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

                val inputSettings = LocalKeyboardInputPreferences.current
                val customStyle = rememberKeyCustomStyleConfig()
                val activeForm = remember(context) { detectActiveFormChip(context) }
                val bodyMetrics = rememberStudioKeyBodyMetrics(context, inputSettings)
                val outlineCells = remember(activeForm, customStyle, inputSettings, bodyMetrics) {
                    buildStudioKeyboardOutlineCells(
                        form = activeForm,
                        customStyle = customStyle,
                        inputSettings = inputSettings,
                        bodyMetrics = bodyMetrics,
                    )
                }
                val shiftPainter = rememberVectorPainter(com.kingzcheung.xime.ui.keyboard.ShiftKeyIcons.Off)
                val deletePainter = rememberVectorPainter(Icons.AutoMirrored.Filled.Backspace)
                val langPainter = rememberVectorPainter(Icons.Default.Language)

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    val density = LocalDensity.current
                    val areaW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                    val areaH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                    val gapX = if (seamless) 0f else with(density) { 4.dp.toPx() }
                    val gapY = if (seamless) 0f else with(density) { 4.dp.toPx() }
                    outlineCells.forEach { cell ->
                        val leftPx = (cell.xFraction * areaW + gapX * 0.5f).roundToInt()
                        val topPx = (cell.yFraction * areaH + gapY * 0.5f).roundToInt()
                        val wDp = with(density) { (cell.widthFraction * areaW - gapX).coerceAtLeast(2f).toDp() }
                        val hDp = with(density) { (cell.heightFraction * areaH - gapY).coerceAtLeast(2f).toDp() }
                        val cellBg = when {
                            cell.isEnter -> enterKeyColor
                            cell.isSpecial -> specialKeyColor
                            else -> keyColor
                        }
                        val cellFg = if (cell.isSpecial || cell.isEnter) specialTextColor else textColor
                        val cellIcon = when (cell.keyId) {
                            "shift" -> shiftPainter
                            "delete" -> deletePainter
                            "language" -> langPainter
                            else -> null
                        }
                        val cellFontSize = when {
                            cell.keyId == "space" || cell.label.length >= 3 -> 9.sp
                            cell.label.length == 2 -> 11.sp
                            else -> 13.sp
                        }
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(leftPx, topPx) }
                                .size(wDp, hDp),
                        ) {
                            PreviewKeyCell(
                                label = if (cellIcon != null) "" else if (cell.isEnter) "确定" else cell.label,
                                color = cellBg,
                                textColor = cellFg,
                                icon = cellIcon,
                                fontSize = cellFontSize,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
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
            PreviewCandidate("CJ输入法", true, accent, textColor, selectedTextColor, textSize)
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
private fun PreviewKeyCell(
    label: String,
    color: Color,
    textColor: Color,
    icon: Painter? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = 13.sp,
    modifier: Modifier = Modifier,
) {
    val glass = LocalKeyboardInputPreferences.current.frostedGlass
    val shadow = KeysConfigHelper.getKeyboardShadow()
    val shadowEnabled = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
        .resolveKeyShadowEnabled(shadow.enabled)
    val density = LocalDensity.current
    val shadowModifier = remember(shadow, shadowEnabled, KeyShapes.current, density, color, glass.enabled) {
        if (shadowEnabled && !glass.enabled && !KeyShapes.current.isSeamless) {
            val offsetPx = with(density) { shadow.elevation.dp.toPx() }
            val cornerPx = with(density) { keyCapEffectiveRadius(KeyShapes.current.radius(shadow.shapeRadius).dp).toPx() }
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
        modifier = modifier
            .then(shadowModifier)
            .clip(keyCapShape(LocalKeyCornerRadius.current))
            .background(frostedKeyColor(color, textColor, glass))
            .then(if (KeyShapes.current.hasDividerFrame) Modifier.keyDividerFrame(keyDividerColor(textColor)) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(
                painter = icon,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(16.dp),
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
