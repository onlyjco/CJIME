package com.kingzcheung.xime.ui.keyboard

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.NavigateNext
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class KeyboardKeyColors(val background: Color, val foreground: Color)
val LocalEnterKeyColors = androidx.compose.runtime.staticCompositionLocalOf<KeyboardKeyColors?> { null }
val LocalFunctionKeyColors = androidx.compose.runtime.staticCompositionLocalOf<KeyboardKeyColors?> { null }

/** 主键盘与编辑页使用同一组动作图标，文字保留为无障碍说明。 */
@Composable
fun ActionKeyButton(
    text: String,
    onClick: () -> Unit,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    /** 长按做的事；为空时长按照旧算点一下。 */
    onLongClick: (() -> Unit)? = null,
) {
    val enter = if (text == "删除") LocalFunctionKeyColors.current else LocalEnterKeyColors.current
    if (text == "取消") {
        KeyButton(
            text = text,
            onClick = onClick,
            backgroundColor = enter?.background ?: backgroundColor,
            textColor = enter?.foreground ?: textColor,
            modifier = modifier,
            fontSize = if (fontSize != TextUnit.Unspecified) fontSize else 14.sp,
            onPress = onPress,
            onRelease = onRelease,
            onLongClick = onLongClick,
            shadowEnabled = shadowEnabled,
            shadowElevation = shadowElevation,
            shadowShapeRadius = shadowShapeRadius,
            styleKeyIdOverride = "enter",
        )
        return
    }
    val icon = actionKeyIcon(text)
    val isDelete = text == "删除"
    val inputPrefs = LocalKeyboardInputPreferences.current
    val letterSwipeExecutor = LocalKeyboardInputActions.current.onLetterSwipeAction
    val topAction = if (!isDelete) inputPrefs.enterSwipeTop else EnterSwipeAction.NONE
    val bottomAction = if (!isDelete) inputPrefs.enterSwipeBottom else EnterSwipeAction.NONE
    if (!isDelete && (topAction != EnterSwipeAction.NONE || bottomAction != EnterSwipeAction.NONE)) {
        SwipeableIconKeyButton(
            icon = rememberVectorPainter(icon),
            onClick = onClick,
            backgroundColor = enter?.background ?: backgroundColor,
            iconColor = enter?.foreground ?: textColor,
            modifier = modifier.semantics { contentDescription = text },
            swipeText = topAction.keyCapHint,
            swipeBottomText = bottomAction.keyCapHint,
            swipeUpLabel = topAction.keyCapHint?.let { "上滑$it" },
            swipeDownLabel = bottomAction.keyCapHint?.let { "下滑$it" },
            onSwipeUp = topAction.letterActionId?.let { id -> letterSwipeExecutor?.let { exec -> { exec(id) } } },
            onSwipeDown = bottomAction.letterActionId?.let { id -> letterSwipeExecutor?.let { exec -> { exec(id) } } },
            onLongClick = onLongClick,
            onPress = onPress,
            onRelease = onRelease,
            followSymbolSwipeDirection = true,
            repeatOnLongPress = false,
            actionDistanceDpOverride = inputPrefs.symbolSwipeDp.coerceAtLeast(32f),
            gapLight = GapLightKind.SWEEP,
            shadowEnabled = shadowEnabled,
            shadowElevation = shadowElevation,
            shadowShapeRadius = shadowShapeRadius,
            styleKeyIdOverride = "enter",
        )
        return
    }
    IconKeyButton(icon = rememberVectorPainter(icon), onClick = onClick,
        backgroundColor = enter?.background ?: backgroundColor, iconColor = enter?.foreground ?: textColor, modifier = modifier,
        onPress = onPress, onRelease = onRelease, contentDescription = text,
        shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
        shadowShapeRadius = shadowShapeRadius,
        // 键缝动效：删除往里收；其余都是回车（发送、搜索、完成……），点一下整排往上扫。
        gapLight = if (isDelete) GapLightKind.PULL else GapLightKind.SWEEP,
        onLongClick = onLongClick,
        styleKeyIdOverride = if (isDelete) "delete" else "enter")
}

/**
 * 「回车发送」开着、键面写着发送时，长按回车换行（#169：短按发送，长按换行）。
 * 只看键面：键面写发送就是 [com.kingzcheung.xime.service.EnterKeyAction.label] 判定了回车会发送；
 * 其他时候返回 null，长按回车和以前一样算点一下。
 */
internal fun enterLongPressNewline(enterKeyText: String, newline: (() -> Unit)?): (() -> Unit)? =
    newline?.takeIf { enterKeyText == "发送" }

/**
 * 回车键现在按下去实际做什么，就写什么（用户 11-14：按住 Ctrl 回车一直没提示）。
 * Ctrl 键面亮着（按住 !@# 满时限或拖出）时是 Ctrl+回车，发送；手指按着 Shift 时是 Shift+回车，换行；
 * 其余照输入框的动作名。自动大写、单次大写、大写锁定不算按着 Shift，回车不变。
 */
internal fun heldEnterText(
    base: String,
    ctrl: Boolean,
    shiftHeld: Boolean = false,
    ctrlLabel: String? = "发送",
): String = when {
    ctrl && !ctrlLabel.isNullOrBlank() -> ctrlLabel
    shiftHeld -> "换行"
    else -> base
}

/** 回车键（和删除键）按输入框动作名取图标；主键盘、数字、符号和编辑面板共用。 */
internal fun actionKeyIcon(text: String) = when (text) {
    "删除" -> Icons.AutoMirrored.Filled.Backspace
    "搜索" -> Icons.Default.Search
    "发送" -> Icons.AutoMirrored.Filled.Send
    "下一步", "下一个" -> Icons.Default.NavigateNext
    "确定", "完成", "前往" -> Icons.Default.Check
    else -> Icons.AutoMirrored.Filled.KeyboardReturn
}
