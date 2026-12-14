package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/**
 * 宽容点击：语义同 Modifier.clickable，但点击判定改为「抬起时累计位移仍在
 * 容差内即触发」，不因事件被父级滚动/翻页手势消费而静默取消。
 *
 * 背景：候选页、表情页、符号页的按钮外层是 Pager/滚动容器。系统手势判定下，
 * 按下后位移超过 touch slop 即被判为滚动/翻页，clickable 随之取消点击；
 * 部分 ROM 的 slop 更小、采样更敏感，轻点的小位移也会超限，表现为
 * 「点了没反应」。容差取 2 倍 touch slop 与 12dp 的较大者：轻点不再丢点击，
 * 真实滚动/翻页的位移远超容差，不受影响。
 *
 * 本手势不消费任何指针事件，父级 Pager/滚动的行为保持系统默认。
 * showRipple = false 时涟漪反馈交给调用方自绘（配合 interactionSource 的
 * Press/Release/Cancel 事件，语义与 clickable 一致）。
 *
 * [onLongClick] 非空时启用长按：按住超过系统长按超时且位移未超容差即触发
 * （触发一次后抬起不再 onClick，语义同 combinedClickable）。位移超容差则
 * 取消长按资格（视为滚动/滑动）。
 */
fun Modifier.tolerantClick(
    enabled: Boolean = true,
    showRipple: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    longPressTimeoutMillis: Long? = null,
    onLongClick: (() -> Unit)? = null,
    onPress: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val currentOnPress by rememberUpdatedState(onPress)
    val currentEnabled by rememberUpdatedState(enabled)
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val resolvedIndication = if (showRipple) LocalIndication.current.takeUnless { it === NoKeyboardIndication } else null

    val indicationModifier = if (resolvedIndication != null) {
        Modifier.indication(source, resolvedIndication)
    } else {
        Modifier
    }

    indicationModifier.then(
        Modifier.pointerInput(currentEnabled, onLongClick != null, longPressTimeoutMillis) {
            if (!currentEnabled) return@pointerInput
            val slopPx = maxOf(2f * viewConfiguration.touchSlop, 12.dp.toPx())
            val longPressTimeoutMs = longPressTimeoutMillis ?: viewConfiguration.longPressTimeoutMillis
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val press = PressInteraction.Press(down.position)
                source.tryEmit(press)
                currentOnPress?.invoke()
                var maxDisplacement = 0f
                var longPressFired = false
                var awaitingLongPress = onLongClick != null
                var lastEventTime = down.uptimeMillis
                while (true) {
                    val event = if (awaitingLongPress) {
                        // 长按计时窗口：无事件（按住不动）超时即触发长按
                        val remaining = longPressTimeoutMs - (lastEventTime - down.uptimeMillis)
                        if (remaining <= 0L) null else withTimeoutOrNull(remaining) {
                            awaitPointerEvent()
                        }
                    } else {
                        awaitPointerEvent()
                    }
                    if (event == null) {
                        // 长按超时触发
                        longPressFired = true
                        awaitingLongPress = false
                        currentOnLongClick?.invoke()
                        source.tryEmit(PressInteraction.Cancel(press))
                        continue
                    }
                    val tracked = event.changes.firstOrNull { it.id == down.id }
                    val activeChange = tracked ?: event.changes.firstOrNull { it.pressed } ?: event.changes.firstOrNull()
                    if (activeChange?.isConsumed == true) {
                        // 父层在 Initial 阶段主动接管了该手势（如剪贴板工具栏上拉展开），取消本次点击与长按。
                        source.tryEmit(PressInteraction.Cancel(press))
                        break
                    }
                    activeChange?.uptimeMillis?.let { lastEventTime = maxOf(lastEventTime, it) }
                    val pressedChange = tracked?.takeIf { it.pressed } ?: event.changes.firstOrNull { it.pressed }
                    val upChange = tracked?.takeIf { it.changedToUp() } ?: event.changes.firstOrNull { it.changedToUp() }
                    val displacement = (pressedChange ?: upChange)?.let { (it.position - down.position).getDistance() } ?: 0f
                    if (displacement > maxDisplacement) maxDisplacement = displacement
                    if (pressedChange == null) {
                        if (upChange != null && !longPressFired && maxDisplacement <= slopPx) {
                            upChange.consume()
                            currentOnClick()
                            source.tryEmit(PressInteraction.Release(press))
                        } else {
                            source.tryEmit(PressInteraction.Cancel(press))
                        }
                        break
                    }
                    if (awaitingLongPress && maxDisplacement > slopPx) {
                        // 位移超容差：取消长按资格（视为滑动），仅保留抬起判定
                        awaitingLongPress = false
                    }
                }
            }
        }
    )
}
