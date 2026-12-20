package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.settings.SettingsPreferences

/**
 * 分体九键画的那两半：数字那半去掉「返回」、九键那半去掉「123」，旁边的 0、空格补上宽度。
 * 其他地方均为 false，键盘保持原样。
 */
internal val LocalT9SplitHalf = androidx.compose.runtime.staticCompositionLocalOf { false }

/** 中缝对调按钮的直径（dp）。 */
private const val T9_SPLIT_SWAP_BUTTON_DP = 40f

/**
 * 宽屏贴边九键分体两半的位置（dp）：两半等宽各贴左右边，中缝宽 [gapFraction] * [width]。
 * 因 `NumberKeyboardLayout` / `T9KeyboardLayout` 内部的 `KeyboardKeySpacingScope` 已自带左右 gutter，
 * 默认传 `gutter = 0f` 可与 26 键分体保持同样的外侧留边。
 */
internal data class T9SplitPlacement(val half: Float, val leftX: Float, val rightX: Float, val middle: Float) {
    companion object {
        fun edges(width: Float, gutter: Float, gapFraction: Float): T9SplitPlacement {
            if (!width.isFinite() || width <= 0f) return T9SplitPlacement(0f, 0f, 0f, 0f)
            val safeGap = if (gapFraction.isFinite()) gapFraction.coerceIn(0f, 1f) else 0f
            val safeGutter = if (gutter.isFinite()) gutter.coerceAtLeast(0f) else 0f
            val half = ((width - 2f * safeGutter - width * safeGap) / 2f).coerceAtLeast(0f)
            return T9SplitPlacement(half, safeGutter, width - safeGutter - half, width / 2f)
        }
    }
}

/**
 * 宽屏（≥ 600dp）固定中文九键分体：数字键盘和九宫格字母各占一边、等宽贴边。
 * 默认左半数字、右半字母；中缝正中的对调按钮点一下换边并记住（[SettingsPreferences.isT9SplitNumbersRight]）。
 * 不依赖折叠屏折痕检测，也不引入外侧边拖拉（`splitOuter`），避免误判平板产生去不掉的两边留白。
 *
 * 没开分体（屏幕窄时 KeyboardView 已把它当关着）、悬浮时直接整块画九键（[t9]）。
 */
@Composable
internal fun T9SplitKeyboard(
    enabled: Boolean,
    modifier: Modifier,
    controller: T9InputController,
    callbacks: KeyboardCallbacks,
    onKeyPress: (String) -> Unit,
    swapButtonColor: Color,
    swapIconColor: Color,
    numbers: @Composable (Modifier, (String) -> Unit) -> Unit,
    t9: @Composable (Modifier) -> Unit,
) {
    if (!enabled) {
        t9(modifier)
        return
    }
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    // 中缝宽度复用 26 键分体同一个设置（横竖屏分开存；调节界面拖动时先用预览值）。
    val savedGap = LocalSplitGapPreview.current?.value ?: LocalKeyboardInputPreferences.current.let {
        if (configuration.screenWidthDp > configuration.screenHeightDp) it.splitGapLandscape else it.splitGapPortrait
    }
    val pitchDp = rememberCalibratedKeyPitchDp()
    val strokeBackspace by rememberUpdatedState(LocalStrokeFilterBackspace.current)
    var numbersRight by remember { mutableStateOf(SettingsPreferences.isT9SplitNumbersRight(context)) }
    val spaceVoiceLock = LocalSpaceVoiceLock.current
    DisposableEffect(spaceVoiceLock) {
        onDispose { spaceVoiceLock?.anchorHost = Rect.Zero }
    }
    BoxWithConstraints(modifier) {
        val width = maxWidth.value
        val gapFraction = SplitKeyboardGeometry.resolvedGap(
            savedGap, width, SplitKeyboardGeometry.gutterDp(false), pitchDp,
        )
        // 两半布局内部 KeyboardKeySpacingScope 已自带 8dp gutter，这里不再重复叠加外侧留边。
        val placement = T9SplitPlacement.edges(width, gutter = 0f, gapFraction = gapFraction)
        val numberKeyPress: (String) -> Unit = { key ->
            when {
                key == "delete" -> t9Delete(controller, callbacks, onKeyPress, strokeBackspace)
                isT9SplitCommandKey(key) -> onKeyPress(key)
                else -> callbacks.onCommitText?.invoke(key) ?: onKeyPress(key)
            }
        }
        val numbersX = if (numbersRight) placement.rightX else placement.leftX
        val lettersX = if (numbersRight) placement.leftX else placement.rightX
        CompositionLocalProvider(LocalT9SplitHalf provides true) {
            numbers(Modifier.offset(x = numbersX.dp).width(placement.half.dp).fillMaxHeight(), numberKeyPress)
            t9(
                Modifier
                    .offset(x = lettersX.dp)
                    .width(placement.half.dp)
                    .fillMaxHeight()
                    .onGloballyPositioned { spaceVoiceLock?.anchorHost = it.boundsInRoot() },
            )
        }
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = (placement.middle - T9_SPLIT_SWAP_BUTTON_DP / 2f).dp)
                .size(T9_SPLIT_SWAP_BUTTON_DP.dp)
                .clip(CircleShape)
                .background(swapButtonColor)
                .testTag("t9-split-swap")
                .clickable {
                    numbersRight = !numbersRight
                    SettingsPreferences.setT9SplitNumbersRight(context, numbersRight)
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.SwapHoriz, contentDescription = "左右对调", tint = swapIconColor)
        }
    }
}

/**
 * 数字键盘发出的命令键（空格、回车、清空/撤回滑动、切换面板）：照九键原来的处理。
 * 其余（数字、@、点、冒号、左栏符号，含用户自定义多字符号）直接上屏；删除另走 [t9Delete]。
 */
private val T9_SPLIT_NUMBER_COMMANDS = setOf("space", "enter", "clear_composition", "clear_all", "undo_clear", "symbol", "abc", "number")

internal fun isT9SplitCommandKey(key: String): Boolean = key in T9_SPLIT_NUMBER_COMMANDS
