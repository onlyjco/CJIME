package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import com.kingzcheung.xime.settings.KeysConfigHelper

/**
 * 双拼编码打了单数个键（声母或零声母的第一键已经打了，正等韵母）。分隔符 ' 和空格不算键。
 * 已进入辅助码（含引导符 `）时关闭 ing 切换，避免辅码长度干扰 Shift 键面；普通双拼只看最后一段音码。
 */
internal fun awaitsDoublePinyinFinal(input: String): Boolean {
    if (com.kingzcheung.xime.settings.SpellingPatches.AUX_CODE_TRIGGER in input) return false
    val tail = input.substringAfterLast('\'').substringAfterLast(' ')
    return tail.count { it != '\'' && it != ' ' } % 2 == 1
}

/**
 * 统一辅助码在候选栏右侧是否显示「辅」按钮（各布局含 26 键、14 键及 17/18 键自建合并键统一在候选栏右侧进入，不占 Shift 键）：
 * 辅助码开着、当前方案已写入辅助码补丁、非英文态且正在组词时显示。
 */
internal fun auxCodeChipShown(
    auxEnabled: Boolean,
    doublePinyin: Boolean,
    isAsciiMode: Boolean,
    isComposing: Boolean,
    inputText: String,
    auxActiveInEngine: Boolean,
): Boolean = auxEnabled && doublePinyin && !isAsciiMode && isComposing && inputText.isNotEmpty() && auxActiveInEngine

internal fun auxCodeChipOpened(inputText: String): Boolean =
    com.kingzcheung.xime.settings.SpellingPatches.AUX_CODE_TRIGGER in inputText

/**
 * 保留供单测调用：判断当前编码是否处于待触发辅助码状态。
 */
internal fun auxCodeKeyShown(input: String, ingShown: Boolean): Boolean =
    input.isNotEmpty() && com.kingzcheung.xime.settings.SpellingPatches.AUX_CODE_TRIGGER !in input && !ingShown

/**
 * 左下角那一格：[ingActive] 为真时是 ing 键（点按送分号，微软双拼的 ing）；[auxActive] 为真时是「辅」
 * （点按送辅码引导符 `，接着打形码筛候选，见 SpellingPatches.AuxCode）；否则是平常的 [shift]。
 * 状态在这里读，打字时只重组这一格，不重组整个键盘。
 */
@Composable
internal fun SemicolonShiftKey(
    ingActive: State<Boolean>?,
    auxActive: State<Boolean>? = null,
    onKeyPress: (String) -> Unit,
    onKeyPressDown: ((String) -> Unit)?,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    shadowShapeRadius: Dp,
    shift: @Composable () -> Unit,
) {
    if (ingActive?.value == true) {
        SwipeableKeyButton(
            text = "ing",
            onClick = { onKeyPress(";") },
            // Same press-down feedback (vibration, sound) as the letter keys; GitHub #180.
            onPress = { onKeyPressDown?.invoke(";") },
            backgroundColor = backgroundColor,
            textColor = textColor,
            modifier = modifier.fillMaxHeight().testTag("shift-key-ing"),
            shadowEnabled = shadowEnabled,
            shadowElevation = shadowElevation,
            shadowShapeRadius = shadowShapeRadius,
        )
    } else if (auxActive?.value == true) {
        val trigger = com.kingzcheung.xime.settings.SpellingPatches.AUX_CODE_TRIGGER
        SwipeableKeyButton(
            text = "辅",
            onClick = { onKeyPress(trigger) },
            onPress = { onKeyPressDown?.invoke(trigger) },
            backgroundColor = backgroundColor,
            textColor = textColor,
            modifier = modifier.fillMaxHeight().testTag("shift-key-aux"),
            shadowEnabled = shadowEnabled,
            shadowElevation = shadowElevation,
            shadowShapeRadius = shadowShapeRadius,
        )
    } else shift()
}

/**
 * 微软双拼的分号键：没在打字时点它按全角／半角设置出标点（ImeKeyRouter.semicolonPunctuation），
 * 全角时键面写「；」，和上屏的一样；打字中照旧是 ing。其他方案、英文键盘的分号键不变。
 */
@Composable
internal fun semicolonKeyLabel(key: String, isAsciiMode: Boolean, label: String): String =
    if (key == ";" && label == ";" && LocalKeyboardPunctuation.current?.full == true &&
        KeysConfigHelper.semicolonIsCode(isAsciiMode)) "；" else label
