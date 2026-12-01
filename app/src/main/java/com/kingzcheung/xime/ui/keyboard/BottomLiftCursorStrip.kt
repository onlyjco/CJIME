package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kingzcheung.xime.keyboard.ToolbarButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

internal const val BOTTOM_LIFT_ACTION_BUTTON_MIN_HEIGHT_DP = 28
private const val BOTTOM_LIFT_CLIPBOARD_LONG_PRESS_MS = 220L
private const val BOTTOM_LIFT_ACTION_LONG_PRESS_MS = 260L
internal const val BOTTOM_LIFT_DRAG_SELECT_HOLD_MS = 1000L
private const val BOTTOM_LIFT_SIDE_PADDING_DP = 15f
private const val BOTTOM_LIFT_BUTTON_WIDTH_DP = 54f

internal fun BottomLiftAction.longPressHint(languageKeyImePicker: Boolean): String? = when (this) {
    BottomLiftAction.LANGUAGE -> if (languageKeyImePicker) "长按切换系统输入法" else "长按切换语言列表"
    BottomLiftAction.CLIPBOARD -> "长按进入常用语"
    BottomLiftAction.VOICE -> "长按切换连续语音"
    BottomLiftAction.HIDE_KEYBOARD -> null
}

private data class ResolvedBottomLiftSlot(
    val icon: ImageVector,
    val contentDescription: String,
    val testTag: String,
    val longPressTimeoutMillis: Long?,
    val onLongClick: ((Rect) -> Unit)?,
    val onClick: () -> Unit,
)

/**
 * 固定键盘的底部留白（「调节键盘」里往上拖出来的那一条）。
 * - 高度达到 [BOTTOM_LIFT_ACTION_BUTTON_MIN_HEIGHT_DP]（28dp）时，左右对称显示可自定义功能的轻按钮，
 *   直接沿用键盘底色、不加额外背景色块。
 * - 打开「底部留白滑动移动光标」后，在这一条上左右滑动移动光标，按住 Shift 滑是扩选（同长按空格）；
 *   开启「长按 1 秒进入拖选」时，在左右按钮之间的空白区静止按住满 1 秒震动提醒后左右滑即可拖选。
 */
@Composable
internal fun BottomLiftSpacer(
    heightDp: Int,
    cursorEnabled: Boolean,
    cursorLongPressSelectEnabled: Boolean = true,
    onCursorMove: ((Int) -> Unit)?,
    onLongPressSelectTriggered: (() -> Unit)? = null,
    isAsciiMode: Boolean = false,
    iconColor: Color = Color.Unspecified,
    accentColor: Color = Color.Unspecified,
    showActionButtons: Boolean = true,
    actionsEnabled: Boolean = true,
    leftAction: BottomLiftAction = BottomLiftAction.LANGUAGE,
    rightAction: BottomLiftAction = BottomLiftAction.CLIPBOARD,
    leftActive: Boolean = false,
    rightActive: Boolean = false,
    onSwitchLanguage: (() -> Unit)? = null,
    onOpenSchemaList: ((Rect) -> Unit)? = null,
    onOpenClipboard: (() -> Unit)? = null,
    onOpenFavorites: (() -> Unit)? = null,
    onToggleVoice: (() -> Unit)? = null,
    onToggleContinuousVoice: (() -> Unit)? = null,
    onHideKeyboard: (() -> Unit)? = null,
    onLeftButtonBounds: ((Rect) -> Unit)? = null,
    onRightButtonBounds: ((Rect) -> Unit)? = null,
) {
    if (heightDp <= 0) {
        DisposableEffect(Unit) {
            onLeftButtonBounds?.invoke(Rect.Zero)
            onRightButtonBounds?.invoke(Rect.Zero)
            onDispose {}
        }
        return
    }
    fun resolveSlot(action: BottomLiftAction, sideTag: String): ResolvedBottomLiftSlot? = when (action) {
        BottomLiftAction.LANGUAGE -> onSwitchLanguage?.let { click ->
            ResolvedBottomLiftSlot(
                icon = Icons.Default.Language,
                contentDescription = if (isAsciiMode) "切换为中文" else "切换中英文",
                testTag = if (sideTag == "left") "bottom-lift-language-switch" else "bottom-lift-right-language-switch",
                longPressTimeoutMillis = BOTTOM_LIFT_ACTION_LONG_PRESS_MS,
                onLongClick = onOpenSchemaList,
                onClick = click,
            )
        }
        BottomLiftAction.CLIPBOARD -> onOpenClipboard?.let { click ->
            ResolvedBottomLiftSlot(
                icon = ToolbarButton.CLIPBOARD.icon,
                contentDescription = "打开剪贴板",
                testTag = if (sideTag == "right") "bottom-lift-clipboard" else "bottom-lift-left-clipboard",
                longPressTimeoutMillis = BOTTOM_LIFT_CLIPBOARD_LONG_PRESS_MS,
                onLongClick = onOpenFavorites?.let { fav -> { _: Rect -> fav() } },
                onClick = click,
            )
        }
        BottomLiftAction.VOICE -> onToggleVoice?.let { click ->
            ResolvedBottomLiftSlot(
                icon = ToolbarButton.VOICE.icon,
                contentDescription = "语音输入",
                testTag = "bottom-lift-$sideTag-voice",
                longPressTimeoutMillis = BOTTOM_LIFT_ACTION_LONG_PRESS_MS,
                onLongClick = onToggleContinuousVoice?.let { cont -> { _: Rect -> cont() } },
                onClick = click,
            )
        }
        BottomLiftAction.HIDE_KEYBOARD -> onHideKeyboard?.let { click ->
            ResolvedBottomLiftSlot(
                icon = Icons.Default.KeyboardHide,
                contentDescription = "收起键盘",
                testTag = "bottom-lift-$sideTag-hide",
                longPressTimeoutMillis = null,
                onLongClick = null,
                onClick = click,
            )
        }
    }

    val leftSlot = resolveSlot(leftAction, "left")
    val rightSlot = resolveSlot(rightAction, "right")
    val showButtons = showActionButtons &&
        heightDp >= BOTTOM_LIFT_ACTION_BUTTON_MIN_HEIGHT_DP &&
        leftSlot != null &&
        rightSlot != null
    val base = Modifier.fillMaxWidth().height(heightDp.dp)
    val excludedSideDp = if (showButtons) (BOTTOM_LIFT_SIDE_PADDING_DP + BOTTOM_LIFT_BUTTON_WIDTH_DP).dp else 0.dp
    val cursorModifier = rememberBottomLiftCursorModifier(
        cursorEnabled = cursorEnabled,
        longPressSelectEnabled = cursorLongPressSelectEnabled,
        excludedSideDp = excludedSideDp,
        onCursorMove = onCursorMove,
        onLongPressSelectTriggered = onLongPressSelectTriggered,
    )

    if (!showButtons) {
        DisposableEffect(Unit) {
            onLeftButtonBounds?.invoke(Rect.Zero)
            onRightButtonBounds?.invoke(Rect.Zero)
            onDispose {}
        }
        Spacer(base.then(cursorModifier))
        return
    }

    val resolvedIconColor = if (iconColor.isSpecified) iconColor else LocalContentColor.current.copy(alpha = 0.78f)
    val resolvedAccentColor = if (accentColor.isSpecified) accentColor
        else androidx.compose.material3.MaterialTheme.colorScheme.primary
    val iconSize = minOf(24f, heightDp * 0.72f).dp
    // 按键区底缘还有约 10dp（KeyboardGridBottomMargin + 键帽下内边距）留白，下侧补同等视觉偏置使图标在底键与底边之间垂直居中。
    val visualCenterBottomPadding = minOf(KeyboardGridBottomMargin.value + 2f, (heightDp - iconSize.value - 4f).coerceAtLeast(0f)).dp

    Box(base.then(cursorModifier)) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = BOTTOM_LIFT_SIDE_PADDING_DP.dp, end = BOTTOM_LIFT_SIDE_PADDING_DP.dp, bottom = visualCenterBottomPadding),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            var leftBounds by remember { mutableStateOf(Rect.Zero) }
            var rightBounds by remember { mutableStateOf(Rect.Zero) }
            BottomLiftActionIcon(
                icon = leftSlot.icon,
                contentDescription = leftSlot.contentDescription,
                tint = resolvedIconColor,
                accentColor = resolvedAccentColor,
                active = leftActive,
                iconSize = iconSize,
                enabled = actionsEnabled,
                testTag = leftSlot.testTag,
                longPressTimeoutMillis = leftSlot.longPressTimeoutMillis,
                onLongClick = leftSlot.onLongClick?.let { handler -> { handler(leftBounds) } },
                onClick = leftSlot.onClick,
                onBoundsChanged = { bounds ->
                    leftBounds = bounds
                    onLeftButtonBounds?.invoke(bounds)
                },
            )
            BottomLiftActionIcon(
                icon = rightSlot.icon,
                contentDescription = rightSlot.contentDescription,
                tint = resolvedIconColor,
                accentColor = resolvedAccentColor,
                active = rightActive,
                iconSize = iconSize,
                enabled = actionsEnabled,
                testTag = rightSlot.testTag,
                longPressTimeoutMillis = rightSlot.longPressTimeoutMillis,
                onLongClick = rightSlot.onLongClick?.let { handler -> { handler(rightBounds) } },
                onClick = rightSlot.onClick,
                onBoundsChanged = { bounds ->
                    rightBounds = bounds
                    onRightButtonBounds?.invoke(bounds)
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BottomLiftActionIcon(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    accentColor: Color,
    active: Boolean,
    iconSize: Dp,
    enabled: Boolean,
    testTag: String,
    longPressTimeoutMillis: Long? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    onBoundsChanged: ((Rect) -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val rippleSize = (iconSize.value + 12f).dp
    val latestOnClick by rememberUpdatedState(onClick)
    val latestOnLongClick by rememberUpdatedState(onLongClick)
    val touchModifier = if (longPressTimeoutMillis != null && onLongClick != null) {
        Modifier.pointerInput(enabled, longPressTimeoutMillis) {
            if (!enabled) return@pointerInput
            coroutineScope {
                val gestureScope = this
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position
                    val press = PressInteraction.Press(downPos)
                    interactionSource.tryEmit(press)
                    var longTriggered = false
                    val alreadyElapsed = (android.os.SystemClock.uptimeMillis() - down.uptimeMillis).coerceAtLeast(0L)
                    val remainingDelay = (longPressTimeoutMillis - alreadyElapsed).coerceIn(40L, longPressTimeoutMillis)
                    val longPressJob = gestureScope.launch {
                        delay(remainingDelay)
                        longTriggered = true
                        interactionSource.tryEmit(PressInteraction.Release(press))
                        latestOnLongClick?.invoke()
                    }
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (longTriggered) {
                                change.consume()
                                if (!change.pressed) break
                                continue
                            }
                            if (!change.pressed) {
                                longPressJob.cancel()
                                if (!change.isConsumed) {
                                    interactionSource.tryEmit(PressInteraction.Release(press))
                                    latestOnClick()
                                } else {
                                    interactionSource.tryEmit(PressInteraction.Cancel(press))
                                }
                                break
                            }
                            val moved = hypot(change.position.x - downPos.x, change.position.y - downPos.y)
                            if (change.isConsumed || moved > slop) {
                                longPressJob.cancel()
                                interactionSource.tryEmit(PressInteraction.Cancel(press))
                                break
                            }
                        }
                    } finally {
                        longPressJob.cancel()
                    }
                }
            }
        }
    } else {
        Modifier.combinedClickable(
            enabled = enabled,
            role = Role.Button,
            interactionSource = interactionSource,
            indication = null,
            hapticFeedbackEnabled = false,
            onLongClick = onLongClick,
            onClick = onClick,
        )
    }
    Box(
        modifier = Modifier
            .testTag(testTag)
            .width(BOTTOM_LIFT_BUTTON_WIDTH_DP.dp)
            .fillMaxHeight()
            .onGloballyPositioned { coords -> onBoundsChanged?.invoke(coords.boundsInRoot()) }
            .then(touchModifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(rippleSize)
                .clip(CircleShape)
                .then(if (active) Modifier.background(accentColor.copy(alpha = 0.20f)) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (active) accentColor else tint,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
private fun rememberBottomLiftCursorModifier(
    cursorEnabled: Boolean,
    longPressSelectEnabled: Boolean,
    excludedSideDp: Dp,
    onCursorMove: ((Int) -> Unit)?,
    onLongPressSelectTriggered: (() -> Unit)?,
): Modifier {
    if (!cursorEnabled || onCursorMove == null) return Modifier
    val prefs = LocalKeyboardInputPreferences.current
    val currentMove by rememberUpdatedState(onCursorMove)
    val currentLongPressEnabled by rememberUpdatedState(longPressSelectEnabled)
    val currentLongPressTriggered by rememberUpdatedState(onLongPressSelectTriggered)
    val cursorUnitPx = rememberCursorUnitPx()
    val rootView = LocalView.current.rootView
    return Modifier.testTag("bottom-lift-cursor").pointerInput(
        prefs.cursorStepDp, prefs.cursorSwipeLines, cursorUnitPx, excludedSideDp
    ) {
        val fallbackStepPx = prefs.cursorStepDp * cursorUnitPx
        val excludedSidePx = excludedSideDp.toPx()
        coroutineScope {
            val gestureScope = this
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val slop = viewConfiguration.touchSlop
                var active = false
                var holdSelecting = false
                val steps = CursorStepAccumulator(fallbackStepPx)
                var lastX = down.position.x
                val inCenterBlankZone = excludedSidePx <= 0f ||
                    (down.position.x > excludedSidePx && down.position.x < size.width - excludedSidePx)
                val holdJob: Job? = if (currentLongPressEnabled && inCenterBlankZone) {
                    gestureScope.launch {
                        delay(BOTTOM_LIFT_DRAG_SELECT_HOLD_MS)
                        if (!active) {
                            active = true
                            holdSelecting = true
                            lastX = down.position.x
                            SpaceCursorShift.begin(holdSelect = true)
                            CursorLineMetrics.request()
                            currentLongPressTriggered?.invoke()
                        }
                    }
                } else null
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            holdJob?.cancel()
                            if (active) {
                                change.consume()
                                SpaceAfterCursorGuard.mark(change.uptimeMillis)
                            }
                            break
                        }
                        val dx = change.position.x - down.position.x
                        val dy = change.position.y - down.position.y
                        if (!active) {
                            if (change.isConsumed) {
                                holdJob?.cancel()
                                break
                            }
                            // 先竖着走的不是移光标（比如从这里往上划），放手不管。
                            if (abs(dy) > slop && abs(dy) > abs(dx)) {
                                holdJob?.cancel()
                                break
                            }
                            if (abs(dx) <= slop) continue
                            holdJob?.cancel()
                            active = true
                            lastX = change.position.x
                            SpaceCursorShift.begin(holdSelect = false)
                            CursorLineMetrics.request()
                        }
                        change.consume()
                        steps.stepPx = lineCursorStepPx(rootView.width / 2f, prefs.cursorSwipeLines,
                            CursorLineMetrics.charsPerLine, fallbackStepPx, cursorUnitPx)
                        val n = steps.move(change.position.x - lastX)
                        lastX = change.position.x
                        if (n != 0) {
                            currentMove(n)
                            SpaceAfterCursorGuard.mark(change.uptimeMillis)
                        }
                    }
                } finally {
                    holdJob?.cancel()
                    if (active) SpaceCursorShift.end()
                }
            }
        }
    }
}

internal data class AnchoredHintBubble(
    val text: String,
    val anchorInRoot: Rect,
    val above: Boolean,
    val tag: String,
)

/**
 * 与「点此编辑」同一视觉规范的轻量提醒胶囊，支持锚定在按钮上方或下方并自动钳制在键盘边界内。
 */
@Composable
internal fun BoxScope.AnchoredHintPillsOverlay(
    hints: List<AnchoredHintBubble>,
    rootCoordinates: LayoutCoordinates?,
    textColor: Color,
) {
    val validHints = hints.filter { it.text.isNotEmpty() && it.anchorInRoot != Rect.Zero }
    if (validHints.isEmpty()) return
    val rootBounds = rootCoordinates?.takeIf { it.isAttached }?.boundsInRoot() ?: return
    val density = LocalDensity.current
    val gapPx = with(density) { 4.dp.toPx() }
    val marginPx = with(density) { 6.dp.toPx() }
    val fgColor = if (textColor.luminance() > .5f) Color.Black else Color.White
    val bgColor = textColor.copy(alpha = .95f)

    Layout(
        modifier = Modifier.matchParentSize().zIndex(22f),
        content = {
            validHints.forEach { hint ->
                Text(
                    text = hint.text,
                    color = fgColor,
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier
                        .shadow(4.dp, RoundedCornerShape(8.dp))
                        .clip(RoundedCornerShape(8.dp))
                        .background(bgColor)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag(hint.tag),
                )
            }
        },
    ) { measurables, constraints ->
        val maxW = (constraints.maxWidth - (marginPx * 2f).roundToInt()).coerceAtLeast(1)
        val childConstraints = Constraints(maxWidth = maxW, maxHeight = constraints.maxHeight)
        val placeables = measurables.map { it.measure(childConstraints) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables.forEachIndexed { index, placeable ->
                val hint = validHints[index]
                val localLeft = hint.anchorInRoot.left - rootBounds.left
                val localRight = hint.anchorInRoot.right - rootBounds.left
                val localCenterX = (localLeft + localRight) / 2f
                val localTop = hint.anchorInRoot.top - rootBounds.top
                val localBottom = hint.anchorInRoot.bottom - rootBounds.top
                val minX = marginPx.roundToInt()
                val maxX = (constraints.maxWidth - placeable.width - marginPx.roundToInt()).coerceAtLeast(minX)
                val x = (localCenterX - placeable.width / 2f).roundToInt().coerceIn(minX, maxX)
                val rawY = if (hint.above) {
                    (localTop - placeable.height - gapPx).roundToInt()
                } else {
                    (localBottom + gapPx).roundToInt()
                }
                val y = rawY.coerceIn(minX, (constraints.maxHeight - placeable.height - minX).coerceAtLeast(minX))
                placeable.place(x, y)
            }
        }
    }
}
