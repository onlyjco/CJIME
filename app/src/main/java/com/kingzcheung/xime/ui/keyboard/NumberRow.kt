package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.NumberRowAction
import com.kingzcheung.xime.settings.NumberRowBindings

/**
 * 「数字行」（设置 -> 键盘布局 -> 数字键盘，默认关）：26 键、14 键字母上方加一排。
 * 与字母四排共同按权重分摊键盘统一总高度，不再在外部叠加/还原高度增量。
 */
internal const val NUMBER_ROW_HEIGHT_WEIGHT = 0.8f

/** 分体中缝按行登记位置（[SplitGapSpacer]）；字母行用 0-3，数字行用一个不会撞上的行号。 */
internal const val NUMBER_ROW_SPLIT_ROW = 9

/** 这张字母键盘要不要数字行：注音（大千）首排本身就是数字位，不再加。 */
internal fun numberRowShown(setting: Boolean, zhuyin: Boolean): Boolean = setting && !zhuyin

/** 分体时左半的键数：一半归左手，单数时多出的一个给右手；不分体或只有一个键时 -1。 */
internal fun numberRowSplitAt(count: Int, split: Boolean): Int = if (split && count >= 2) count / 2 else -1

/**
 * 每个键的份数：不分体时平分整行；分体时左右两半各占一半宽，中缝和字母行的中缝对齐，
 * 键数是单数也不会把缝挤偏。
 */
internal fun numberRowSpans(count: Int, splitAt: Int): List<Float> =
    if (splitAt !in 1 until count) List(count) { 1f }
    else List(count) { index -> if (index < splitAt) 1f / splitAt else 1f / (count - splitAt) }

/** 电脑键盘上数字键按 Shift 出的默认符号；保留作为兼容查询工具。 */
private val NUMBER_SHIFT_SYMBOLS = "1234567890".zip("!@#$%^&*()").associate { (digit, symbol) -> digit.toString() to symbol.toString() }

internal fun numberRowShiftSymbol(key: String): String? = NUMBER_SHIFT_SYMBOLS[key]

internal fun dispatchNumberRowAction(
    action: NumberRowAction,
    onInput: (String) -> Unit,
    inputActions: KeyboardInputActions,
) {
    when (action) {
        NumberRowAction.None -> Unit
        is NumberRowAction.Text -> if (action.text.isNotEmpty()) onInput(action.text)
        is NumberRowAction.KeyAction -> inputActions.onLetterSwipeAction?.invoke(action.actionId)
        is NumberRowAction.ToolbarAction -> inputActions.onToolbarAction?.invoke(action.buttonId)
        is NumberRowAction.LaunchApp -> inputActions.onLaunchApp?.invoke(action.packageName, action.appLabel)
    }
}

/**
 * 数字行的一排键：
 * - 点按与长按支持自定义文本、按键功能、工具栏功能（含插件）与启动自定义应用；不再弹出分数菜单。
 * - 上/下角标仅支持符号输入，与点按数字解耦；默认前 10 格保留 `!@#$%^&*()` 上角标符号。
 * - 每个键独立控制是否显示角标（默认关闭）。
 */
@Composable
internal fun NumberKeyRow(
    keys: List<String>,
    splitAt: Int,
    splitGap: Dp,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    shadowShapeRadius: Dp,
    onInput: (String) -> Unit,
    onKeyPressDown: ((String) -> Unit)?,
    onKeyRelease: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
    /** 长按气泡和按键气泡画在键盘上（[KeyboardLayout] 的 processSwipeState）；null 时不画。 */
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
) {
    val prefs = LocalKeyboardInputPreferences.current
    val inputActions = LocalKeyboardInputActions.current
    val longPressMs = prefs.symbolLongPressMs
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val slotConfigs = NumberRowBindings.alignConfigs(keys.size, prefs.numberRowSlotConfigs)
    val spans = numberRowSpans(keys.size, splitAt)
    Row(modifier.fillMaxWidth().testTag("number-row")) {
        keys.forEachIndexed { index, key ->
            if (index == splitAt) SplitGapSpacer(NUMBER_ROW_SPLIT_ROW, splitGap)
            val slotCfg = slotConfigs[index]
            val tapAction = NumberRowBindings.resolvedTapAction(key, slotCfg)
            val displayLabel = NumberRowBindings.resolvedTapDisplayLabel(key, slotCfg)
            val longPressAction = NumberRowBindings.resolvedLongPressAction(slotCfg)
            val hasLongPress = longPressAction != NumberRowAction.None
            val longPressBubble = if (hasLongPress) NumberRowBindings.compactKeycapLabel(longPressAction, "") else null
            val upSymbol = NumberRowBindings.resolvedUpSymbol(index, slotCfg).takeIf { it.isNotEmpty() }
            val downSymbol = NumberRowBindings.resolvedDownSymbol(slotCfg).takeIf { it.isNotEmpty() }
            val showCorners = slotCfg.showCornerHints
            val disableHiddenCorners = prefs.hideCornerDisablesSwipe && !showCorners
            val activeUpSymbol = upSymbol.takeUnless { disableHiddenCorners }
            val activeDownSymbol = downSymbol.takeUnless { disableHiddenCorners }
            val numStyleId = com.kingzcheung.xime.settings.KeyCustomStyleConfig.numberRowKeyId(index, key)
            val labelFontSize = when {
                displayLabel.length >= 3 -> 11.sp
                displayLabel.length == 2 -> 13.sp
                else -> TextUnit.Unspecified
            }
            val allowIcon = prefs.shortcutActionShowIcons && slotCfg.tapLabel.isNullOrBlank()
            val centerVectorIcon = when (tapAction) {
                is NumberRowAction.KeyAction -> if (allowIcon) ShortcutActionIcons.keyActionIcon(tapAction.actionId) else null
                is NumberRowAction.ToolbarAction -> if (allowIcon) ShortcutActionIcons.toolbarActionIcon(tapAction.buttonId) else null
                else -> null
            }
            val appBitmap = rememberAppIconBitmap((tapAction as? NumberRowAction.LaunchApp)?.packageName)
            val pluginBitmap = rememberPluginToolbarIconBitmap(
                (tapAction as? NumberRowAction.ToolbarAction)?.buttonId?.takeIf { allowIcon && centerVectorIcon == null },
            )
            val centerBitmapIcon = when (tapAction) {
                // 启动手机应用始终显示应用图标，不提供文字形态（图标读取失败时再回退文字）。
                is NumberRowAction.LaunchApp -> appBitmap
                is NumberRowAction.ToolbarAction -> pluginBitmap
                else -> null
            }
            SwipeableKeyButton(
                text = displayLabel,
                onClick = { dispatchNumberRowAction(tapAction, onInput, inputActions) },
                swipeText = activeUpSymbol.takeIf { showCorners },
                swipeDownKeyLabel = activeDownSymbol.takeIf { showCorners },
                symbolInputText = activeUpSymbol,
                symbolInputDownText = activeDownSymbol,
                onSwipe = activeUpSymbol?.let { symbol -> { _: String -> onInput(symbol) } },
                onSwipeDown = activeDownSymbol?.let { symbol -> { _: String -> onInput(symbol) } },
                followSymbolSwipeDirection = true,
                onDirectLongPress = if (hasLongPress) ({ dispatchNumberRowAction(longPressAction, onInput, inputActions) }) else null,
                directLongPressLabel = longPressBubble,
                longPressTimeoutMillis = longPressMs,
                onSwipeStateChange = onSwipeStateChange,
                backgroundColor = keyBackgroundColor,
                textColor = keyTextColor,
                fontSize = labelFontSize,
                iconSizeDp = 18f,
                centerVectorIcon = centerVectorIcon,
                centerBitmapIcon = centerBitmapIcon,
                modifier = Modifier.weight((spans[index] * customStyle.widthScaleFor(numStyleId)).coerceAtLeast(0.35f)).testTag("number-row-key:$index"),
                onPress = { onKeyPressDown?.invoke(key) },
                onRelease = { onKeyRelease?.invoke(key) },
                shadowEnabled = shadowEnabled,
                shadowElevation = shadowElevation,
                shadowShapeRadius = shadowShapeRadius,
                styleKeyIdOverride = numStyleId,
            )
        }
    }
}
