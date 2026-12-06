package com.kingzcheung.xime.ui.keyboard

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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
private const val BOTTOM_LIFT_SLIDER_TOUCH_GUARD_MS = 65L
private const val BOTTOM_LIFT_SLIDER_FADE_IN_MS = 160
private const val BOTTOM_LIFT_SLIDER_FADE_OUT_MS = 160
private const val BOTTOM_LIFT_EDGE_ZONE_DP = 28f
private const val BOTTOM_LIFT_EDGE_INITIAL_DELAY_MS = 180L
private const val BOTTOM_LIFT_EDGE_INTERVAL_MS = 95L
private const val BOTTOM_LIFT_EDGE_FAST_INTERVAL_MS = 55L

private enum class BottomLiftSliderPhase { HIDDEN, TOUCHING, ACTIVE }

@Stable
private class BottomLiftSliderState {
    var phase by mutableStateOf(BottomLiftSliderPhase.HIDDEN)
    var fraction by mutableFloatStateOf(0.5f)
    var anchorFraction by mutableStateOf<Float?>(null)
    var holdSelecting by mutableStateOf(false)
    /** -1 = 贴左边缘持续向左, 1 = 贴右边缘持续向右, 0 = 普通滑动 */
    var edgeDir by mutableIntStateOf(0)
    var edgePulseTick by mutableIntStateOf(0)

    fun reset() {
        phase = BottomLiftSliderPhase.HIDDEN
        anchorFraction = null
        holdSelecting = false
        edgeDir = 0
    }
}

internal fun BottomLiftAction.longPressHint(languageKeyImePicker: Boolean): String? = when (this) {
    BottomLiftAction.LANGUAGE -> if (languageKeyImePicker) "长按切换系统输入法" else "长按切换语言列表"
    BottomLiftAction.CLIPBOARD -> "长按进入常用语"
    BottomLiftAction.VOICE -> "长按切换连续语音"
    else -> null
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
    onToolbarAction: ((ToolbarButton) -> Unit)? = null,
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
        else -> {
            val btn = action.toolbarButton
            if (btn != null && onToolbarAction != null) {
                ResolvedBottomLiftSlot(
                    icon = btn.icon,
                    contentDescription = action.label,
                    testTag = "bottom-lift-$sideTag-${action.id}",
                    longPressTimeoutMillis = null,
                    onLongClick = null,
                    onClick = { onToolbarAction(btn) },
                )
            } else null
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
    val sliderTrackInsetDp = if (showButtons) (BOTTOM_LIFT_SIDE_PADDING_DP + BOTTOM_LIFT_BUTTON_WIDTH_DP + 12f).dp else 16.dp
    val sliderState = remember { BottomLiftSliderState() }
    val resolvedIconColor = if (iconColor.isSpecified) iconColor else LocalContentColor.current.copy(alpha = 0.78f)
    val resolvedAccentColor = if (accentColor.isSpecified) accentColor
        else androidx.compose.material3.MaterialTheme.colorScheme.primary
    val cursorModifier = rememberBottomLiftCursorModifier(
        cursorEnabled = cursorEnabled,
        longPressSelectEnabled = cursorLongPressSelectEnabled,
        excludedSideDp = excludedSideDp,
        trackInsetDp = sliderTrackInsetDp,
        sliderState = sliderState,
        onCursorMove = onCursorMove,
        onLongPressSelectTriggered = onLongPressSelectTriggered,
    )

    if (!showButtons) {
        DisposableEffect(Unit) {
            onLeftButtonBounds?.invoke(Rect.Zero)
            onRightButtonBounds?.invoke(Rect.Zero)
            onDispose {}
        }
        Box(base.then(cursorModifier)) {
            if (cursorEnabled && onCursorMove != null) {
                BottomLiftCursorSliderOverlay(
                    state = sliderState,
                    trackInsetDp = sliderTrackInsetDp,
                    bottomPadding = 0.dp,
                    iconColor = resolvedIconColor,
                    accentColor = resolvedAccentColor,
                )
            }
        }
        return
    }

    val iconSize = minOf(24f, heightDp * 0.72f).dp
    // 按键区底缘还有约 10dp（KeyboardGridBottomMargin + 键帽下内边距）留白，下侧补同等视觉偏置使图标在底键与底边之间垂直居中。
    val visualCenterBottomPadding = minOf(KeyboardGridBottomMargin.value + 2f, (heightDp - iconSize.value - 4f).coerceAtLeast(0f)).dp

    Box(base.then(cursorModifier)) {
        if (cursorEnabled && onCursorMove != null) {
            BottomLiftCursorSliderOverlay(
                state = sliderState,
                trackInsetDp = sliderTrackInsetDp,
                bottomPadding = visualCenterBottomPadding,
                iconColor = resolvedIconColor,
                accentColor = resolvedAccentColor,
            )
        }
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
private fun BottomLiftCursorSliderOverlay(
    state: BottomLiftSliderState,
    trackInsetDp: Dp,
    bottomPadding: Dp,
    iconColor: Color,
    accentColor: Color,
) {
    val alphaAnim = remember { Animatable(0f) }
    LaunchedEffect(state.phase) {
        when (state.phase) {
            BottomLiftSliderPhase.ACTIVE -> {
                // 触发移动/拖选态立即全显示，零延迟跟手。
                alphaAnim.snapTo(1f)
            }
            BottomLiftSliderPhase.TOUCHING -> {
                delay(BOTTOM_LIFT_SLIDER_TOUCH_GUARD_MS)
                alphaAnim.animateTo(0.68f, tween(BOTTOM_LIFT_SLIDER_FADE_IN_MS))
            }
            BottomLiftSliderPhase.HIDDEN -> {
                alphaAnim.animateTo(0f, tween(BOTTOM_LIFT_SLIDER_FADE_OUT_MS))
            }
        }
    }
    val pulseAnim = remember { Animatable(0f) }
    LaunchedEffect(state.edgeDir, state.edgePulseTick) {
        if (state.edgeDir == 0) {
            pulseAnim.snapTo(0f)
        } else {
            pulseAnim.snapTo(1f)
            pulseAnim.animateTo(0.35f, tween(140))
        }
    }
    val currentAlpha = alphaAnim.value
    if (currentAlpha <= 0.005f) return

    val fraction = state.fraction.coerceIn(0f, 1f)
    val anchor = state.anchorFraction?.coerceIn(0f, 1f)
    val selecting = state.holdSelecting
    val edgeDir = state.edgeDir
    val pulse = pulseAnim.value

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = trackInsetDp, end = trackInsetDp, bottom = bottomPadding)
            .graphicsLayer { alpha = currentAlpha }
            .testTag("bottom-lift-cursor-slider"),
    ) {
        val w = size.width
        if (w <= 4f) return@Canvas
        val cy = size.height / 2f
        val trackH = 3.5.dp.toPx()
        val thumbW = (if (selecting) 26.dp else 22.dp).toPx()
        val thumbH = (if (selecting) 9.5.dp else 8.dp).toPx()
        val halfThumb = thumbW / 2f
        val minCenter = halfThumb.coerceAtMost(w / 2f)
        val maxCenter = (w - halfThumb).coerceAtLeast(minCenter)
        val thumbCx = minCenter + (maxCenter - minCenter) * fraction

        // 细胶囊底轨
        drawRoundRect(
            color = iconColor.copy(alpha = 0.18f),
            topLeft = Offset(0f, cy - trackH / 2f),
            size = Size(w, trackH),
            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
        )

        // 长按 1 秒拖选模式：高亮「起点锚点 -> 当前滑块」选区段
        if (selecting && anchor != null) {
            val anchorCx = minCenter + (maxCenter - minCenter) * anchor
            val segStart = minOf(anchorCx, thumbCx)
            val segEnd = maxOf(anchorCx, thumbCx)
            val segH = 4.5.dp.toPx()
            if (segEnd - segStart > 1f) {
                drawRoundRect(
                    color = accentColor.copy(alpha = 0.48f),
                    topLeft = Offset(segStart, cy - segH / 2f),
                    size = Size(segEnd - segStart, segH),
                    cornerRadius = CornerRadius(segH / 2f, segH / 2f),
                )
            }
        }

        // 触边持续移动 / 拖选外圈微光
        if (selecting || edgeDir != 0) {
            val haloExpand = (if (edgeDir != 0) 3.5.dp + 2.dp * pulse else 3.dp).toPx()
            val haloAlpha = if (edgeDir != 0) 0.18f + 0.18f * pulse else 0.22f
            drawRoundRect(
                color = accentColor.copy(alpha = haloAlpha),
                topLeft = Offset(thumbCx - halfThumb - haloExpand, cy - thumbH / 2f - haloExpand),
                size = Size(thumbW + haloExpand * 2f, thumbH + haloExpand * 2f),
                cornerRadius = CornerRadius((thumbH + haloExpand * 2f) / 2f, (thumbH + haloExpand * 2f) / 2f),
            )
        }

        // 滑块胶囊本体
        drawRoundRect(
            color = accentColor,
            topLeft = Offset(thumbCx - halfThumb, cy - thumbH / 2f),
            size = Size(thumbW, thumbH),
            cornerRadius = CornerRadius(thumbH / 2f, thumbH / 2f),
        )

        // 触边持续移动方向微标（« / »）
        if (edgeDir != 0) {
            val chevronH = 3.2.dp.toPx()
            val chevronW = 2.6.dp.toPx()
            val strokeW = 1.5.dp.toPx()
            val cueAlpha = 0.55f + 0.45f * pulse
            val cueColor = accentColor.copy(alpha = cueAlpha)
            val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun drawChevron(tipX: Float, dir: Int) {
                val tailX = tipX - dir * chevronW
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(tailX, cy - chevronH)
                    lineTo(tipX, cy)
                    lineTo(tailX, cy + chevronH)
                }
                drawPath(path = path, color = cueColor, style = stroke)
            }
            if (edgeDir < 0) {
                val baseX = (thumbCx - halfThumb - 5.dp.toPx()).coerceAtLeast(3.dp.toPx())
                drawChevron(baseX, -1)
                drawChevron(baseX - 4.dp.toPx(), -1)
            } else {
                val baseX = (thumbCx + halfThumb + 5.dp.toPx()).coerceAtMost(w - 3.dp.toPx())
                drawChevron(baseX, 1)
                drawChevron(baseX + 4.dp.toPx(), 1)
            }
        }
    }
}

@Composable
private fun rememberBottomLiftCursorModifier(
    cursorEnabled: Boolean,
    longPressSelectEnabled: Boolean,
    excludedSideDp: Dp,
    trackInsetDp: Dp,
    sliderState: BottomLiftSliderState,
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
        prefs.cursorStepDp, prefs.cursorSwipeLines, cursorUnitPx, excludedSideDp, trackInsetDp
    ) {
        val fallbackStepPx = prefs.cursorStepDp * cursorUnitPx
        val excludedSidePx = excludedSideDp.toPx()
        val trackInsetPx = trackInsetDp.toPx()
        val edgeZonePxRaw = BOTTOM_LIFT_EDGE_ZONE_DP.dp.toPx()
        coroutineScope {
            val gestureScope = this
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val slop = viewConfiguration.touchSlop
                val trackStartPx = trackInsetPx.coerceAtMost(size.width / 2f)
                val trackEndPx = (size.width - trackInsetPx).coerceAtLeast(trackStartPx + 1f)
                val trackSpanPx = (trackEndPx - trackStartPx).coerceAtLeast(1f)
                val edgeZonePx = minOf(edgeZonePxRaw, trackSpanPx * 0.28f)
                fun fractionFor(x: Float): Float = ((x - trackStartPx) / trackSpanPx).coerceIn(0f, 1f)

                var active = false
                var holdSelecting = false
                var movedLeft = false
                var movedRight = false
                var currentEdgeDir = 0
                var edgeRepeatJob: Job? = null
                fun updateEdgeRepeat(desiredDir: Int) {
                    if (desiredDir == currentEdgeDir) return
                    edgeRepeatJob?.cancel()
                    edgeRepeatJob = null
                    currentEdgeDir = desiredDir
                    sliderState.edgeDir = desiredDir
                    if (desiredDir != 0) {
                        edgeRepeatJob = gestureScope.launch {
                            delay(BOTTOM_LIFT_EDGE_INITIAL_DELAY_MS)
                            var stepCount = 0
                            while (true) {
                                currentMove(desiredDir)
                                SpaceAfterCursorGuard.mark(android.os.SystemClock.uptimeMillis())
                                sliderState.edgePulseTick++
                                stepCount++
                                delay(if (stepCount >= 8) BOTTOM_LIFT_EDGE_FAST_INTERVAL_MS else BOTTOM_LIFT_EDGE_INTERVAL_MS)
                            }
                        }
                    }
                }

                val steps = CursorStepAccumulator(fallbackStepPx)
                var lastX = down.position.x
                val inCenterBlankZone = excludedSidePx <= 0f ||
                    (down.position.x > excludedSidePx && down.position.x < size.width - excludedSidePx)
                if (inCenterBlankZone) {
                    sliderState.fraction = fractionFor(down.position.x)
                    sliderState.anchorFraction = null
                    sliderState.holdSelecting = false
                    sliderState.edgeDir = 0
                    sliderState.phase = BottomLiftSliderPhase.TOUCHING
                }
                val holdJob: Job? = if (currentLongPressEnabled && inCenterBlankZone) {
                    gestureScope.launch {
                        delay(BOTTOM_LIFT_DRAG_SELECT_HOLD_MS)
                        if (!active) {
                            active = true
                            holdSelecting = true
                            lastX = down.position.x
                            val startFrac = fractionFor(down.position.x)
                            sliderState.fraction = startFrac
                            sliderState.anchorFraction = startFrac
                            sliderState.holdSelecting = true
                            sliderState.phase = BottomLiftSliderPhase.ACTIVE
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
                            updateEdgeRepeat(0)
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
                            if (dx < 0f) movedLeft = true else if (dx > 0f) movedRight = true
                            sliderState.fraction = fractionFor(change.position.x)
                            sliderState.anchorFraction = null
                            sliderState.holdSelecting = false
                            sliderState.phase = BottomLiftSliderPhase.ACTIVE
                            SpaceCursorShift.begin(holdSelect = false)
                            CursorLineMetrics.request()
                        }
                        change.consume()
                        val deltaX = change.position.x - lastX
                        if (deltaX < -1f) movedLeft = true else if (deltaX > 1f) movedRight = true
                        sliderState.fraction = fractionFor(change.position.x)
                        steps.stepPx = lineCursorStepPx(rootView.width / 2f, prefs.cursorSwipeLines,
                            CursorLineMetrics.charsPerLine, fallbackStepPx, cursorUnitPx)
                        val n = steps.move(deltaX)
                        lastX = change.position.x
                        if (n != 0) {
                            currentMove(n)
                            SpaceAfterCursorGuard.mark(change.uptimeMillis)
                        }
                        val desiredEdge = when {
                            change.position.x <= trackStartPx + edgeZonePx && movedLeft -> -1
                            change.position.x >= trackEndPx - edgeZonePx && movedRight -> 1
                            else -> 0
                        }
                        updateEdgeRepeat(desiredEdge)
                    }
                } finally {
                    holdJob?.cancel()
                    updateEdgeRepeat(0)
                    sliderState.reset()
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
