package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * 宽容点击：语义同 Modifier.clickable，但点击判定改为「抬起时真实窗口坐标位移仍在
 * 容差内且父滚动容器未产生实质滚动即触发」，不因轻点抖动而丢点击，也不会在拖动滚动列表时误触。
 *
 * 背景：候选栏（LazyRow）、展开候选页（LazyColumn）、表情页、符号页外层都有滚动/翻页容器。
 * 拖动列表时条目自身会随手指同步移动，若仅用局部坐标 `it.position` 计算位移，局部偏移会被锁在
 * touchSlop 以内，导致松手误上屏或慢速拖动误弹长按菜单。这里换算为窗口绝对坐标并叠加条目自身
 * 窗口原点偏移判定：只要真实拖动超容差或父容器滚动超过阈值，立即取消长按与点击资格。
 */
fun Modifier.tolerantClick(
    enabled: Boolean = true,
    showRipple: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    longPressTimeoutMillis: Long? = null,
    /** 仅在父层需要在 Initial 阶段主动抢占手势的调用方（如剪贴板工具栏上拉展开）开启，避免误吞候选词轻点。 */
    cancelOnConsumed: Boolean = false,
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
    var layoutCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val indicationModifier = if (resolvedIndication != null) {
        Modifier.indication(source, resolvedIndication)
    } else {
        Modifier
    }

    indicationModifier
        .onGloballyPositioned { layoutCoords = it }
        .semantics {
            if (!currentEnabled) {
                disabled()
            } else {
                onClick { currentOnClick(); true }
                if (onLongClick != null) {
                    onLongClick { currentOnLongClick?.invoke(); true }
                }
            }
        }
        .then(
            Modifier.pointerInput(currentEnabled, onLongClick != null, longPressTimeoutMillis, cancelOnConsumed) {
                if (!currentEnabled) return@pointerInput
                val slopPx = maxOf(2f * viewConfiguration.touchSlop, 12.dp.toPx())
                // 与手指容差对齐：避开候选词异步刷宽或气泡收起带来的 4..10dp 布局抖动误杀正常轻点。
                val containerScrollCancelPx = slopPx
                val longPressTimeoutMs = longPressTimeoutMillis ?: viewConfiguration.longPressTimeoutMillis
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val attachedDownCoords = layoutCoords?.takeIf { it.isAttached }
                    val downWindowOrigin = attachedDownCoords?.positionInWindow()
                    val downWindowPos = attachedDownCoords?.localToWindow(down.position) ?: down.position
                    val press = PressInteraction.Press(down.position)
                    source.tryEmit(press)
                    currentOnPress?.invoke()
                    var maxDisplacement = 0f
                    var containerScrolled = false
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
                        val currentCoords = layoutCoords?.takeIf { it.isAttached }
                        val currentWindowOrigin = currentCoords?.positionInWindow()
                        if (downWindowOrigin != null && currentWindowOrigin != null) {
                            val originShift = (currentWindowOrigin - downWindowOrigin).getDistance()
                            if (originShift > containerScrollCancelPx) {
                                containerScrolled = true
                            }
                        }
                        if (event == null) {
                            // 超时前再核对一次父容器是否已发生滚动，防止慢速滚动停顿瞬间误弹长按弹窗
                            if (containerScrolled || maxDisplacement > slopPx) {
                                awaitingLongPress = false
                                source.tryEmit(PressInteraction.Cancel(press))
                                continue
                            }
                            longPressFired = true
                            awaitingLongPress = false
                            currentOnLongClick?.invoke()
                            source.tryEmit(PressInteraction.Cancel(press))
                            continue
                        }
                        val tracked = event.changes.firstOrNull { it.id == down.id }
                        val activeChange = tracked ?: event.changes.firstOrNull { it.pressed } ?: event.changes.firstOrNull()
                        if (cancelOnConsumed && activeChange?.isConsumed == true) {
                            // 父层在 Initial 阶段主动接管了该手势（如剪贴板工具栏上拉展开），取消本次点击与长按。
                            source.tryEmit(PressInteraction.Cancel(press))
                            break
                        }
                        activeChange?.uptimeMillis?.let { lastEventTime = maxOf(lastEventTime, it) }
                        val pressedChange = tracked?.takeIf { it.pressed } ?: event.changes.firstOrNull { it.pressed }
                        val upChange = tracked?.takeIf { it.changedToUp() } ?: event.changes.firstOrNull { it.changedToUp() }
                        val targetChange = pressedChange ?: upChange
                        val displacement = if (targetChange != null) {
                            val currentWindowPos: Offset = if (downWindowOrigin != null && currentCoords != null) {
                                currentCoords.localToWindow(targetChange.position)
                            } else {
                                targetChange.position
                            }
                            val windowDist = (currentWindowPos - downWindowPos).getDistance()
                            val localDist = (targetChange.position - down.position).getDistance()
                            maxOf(windowDist, localDist)
                        } else 0f
                        if (displacement > maxDisplacement) maxDisplacement = displacement
                        if (pressedChange == null) {
                            if (upChange != null && !longPressFired && !containerScrolled && maxDisplacement <= slopPx) {
                                upChange.consume()
                                currentOnClick()
                                source.tryEmit(PressInteraction.Release(press))
                            } else {
                                source.tryEmit(PressInteraction.Cancel(press))
                            }
                            break
                        }
                        if (awaitingLongPress && (containerScrolled || maxDisplacement > slopPx)) {
                            // 位移超容差或父滚动容器已开始滚动：取消长按资格，仅保留抬起收尾
                            awaitingLongPress = false
                            source.tryEmit(PressInteraction.Cancel(press))
                        }
                    }
                }
            }
        )
}
