package com.kingzcheung.xime.ui.keyboard

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal val LocalClipboardPanelExpansion = compositionLocalOf<ClipboardPanelExpansion?> { null }

internal class ClipboardPanelExpansion(
    private val bounds: ClipboardPanelBounds,
    private val scope: CoroutineScope,
    initiallyExpanded: Boolean = false,
    private val onExpandedChange: (Boolean) -> Unit,
) {
    private val initialHeight = if (initiallyExpanded) bounds.expanded else bounds.collapsed
    val collapsedHeight: Int get() = bounds.collapsed
    val canExpand: Boolean get() = bounds.expanded > bounds.collapsed
    var height by mutableFloatStateOf(initialHeight.toFloat())
        private set
    // Only settle changes resize fixed cards; intermediate drag heights resize via viewport offset.
    var contentHeight by mutableIntStateOf(initialHeight)
        private set
    // 拖动或动画期间预撑到最高避免逐帧改 IME 窗口；松手定格后收束到真实停留高度 contentHeight。
    val settledOrExpandedHeight: Int
        get() = if (isInMotion) bounds.expanded else contentHeight
    /**
     * 宿主容器当前实际已完成布局的可用卡片高度（dp）。
     * 在 Android View 异步 `requestLayout()` 生效前保持旧高度，避免首帧提前下移把工具栏推出屏外并污染屏幕坐标与速度估计。
     */
    var measuredHostHeightDp by mutableFloatStateOf(Float.POSITIVE_INFINITY)
        internal set
    /** 当前帧实际应向下偏移的隐藏高度（dp），始终与已生效的容器高度对齐。 */
    val visualDropDp: Float
        get() = (minOf(settledOrExpandedHeight.toFloat(), measuredHostHeightDp) - height).coerceAtLeast(0f)
    var isInMotion by mutableStateOf(false)
        private set
    private var motionGeneration = 0L
    private var targetHeightDp = initialHeight
    private var expandedTarget = initiallyExpanded && bounds.expanded > bounds.collapsed
    private var animation: Job? = null
    private var drag: ClipboardPanelDrag? = null

    fun beginDrag(screenY: Float) {
        motionGeneration++
        animation?.cancel()
        isInMotion = true
        drag = ClipboardPanelDrag(bounds, height, screenY)
    }

    fun dragTo(screenY: Float) {
        drag?.let { height = it.heightAt(screenY) }
    }

    fun finishDrag(cancelled: Boolean = false, velocityY: Float = 0f) {
        if (drag == null) return
        drag = null
        val settledDp = if (cancelled) targetHeightDp
            else bounds.settleHeight(height, velocityY).roundToInt().coerceIn(bounds.collapsed, bounds.expanded)
        val expanded = settledDp > bounds.collapsed
        animateToHeight(settledDp)
        onExpandedChange(expanded)
    }

    fun setExpanded(expanded: Boolean) {
        animateTo(expanded)
        onExpandedChange(expanded)
    }

    /** 响应外部布尔状态同步（如点击工具栏展开/收起）；若已处于同侧自由停留高度则不强行改写。 */
    fun syncExpanded(expanded: Boolean) {
        if (drag != null || expandedTarget == expanded) return
        animateTo(expanded)
    }

    fun animateTo(expanded: Boolean) {
        val targetDp = if (expanded) bounds.expanded else bounds.collapsed
        animateToHeight(targetDp)
    }

    private fun animateToHeight(targetDp: Int) {
        val clampedDp = targetDp.coerceIn(bounds.collapsed, bounds.expanded)
        if (drag != null || (targetHeightDp == clampedDp && animation?.isActive == true)) return
        targetHeightDp = clampedDp
        expandedTarget = clampedDp > bounds.collapsed
        val generation = ++motionGeneration
        animation?.cancel()
        contentHeight = clampedDp
        val target = clampedDp.toFloat()
        if (abs(height - target) < 0.5f) {
            height = target
            isInMotion = false
            return
        }
        val expanding = target > height
        isInMotion = true
        animation = scope.launch {
            try {
                animate(height, target, animationSpec = keyboardPanelMotion(expanding)) { value, _ -> height = bounds.clamp(value) }
            } finally {
                // An interrupted animation must not unfreeze a new drag or settling animation.
                if (generation == motionGeneration && drag == null) isInMotion = false
            }
        }
    }

    fun dispose() {
        motionGeneration++
        drag = null
        animation?.cancel()
        isInMotion = false
    }
}

@Composable
internal fun rememberClipboardPanelExpansion(
    enabled: Boolean,
    sessionId: Long,
    bounds: ClipboardPanelBounds,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
): ClipboardPanelExpansion? {
    val scope = rememberCoroutineScope()
    val latestChange by rememberUpdatedState(onExpandedChange)
    val panel = remember(enabled, sessionId, bounds) {
        if (enabled) ClipboardPanelExpansion(bounds, scope, initiallyExpanded = expanded) { latestChange(it) } else null
    }
    DisposableEffect(panel) { onDispose { panel?.dispose() } }
    LaunchedEffect(panel, expanded) {
        if (panel == null) {
            if (expanded) latestChange(false)
        } else panel.syncExpanded(expanded)
    }
    return panel
}

/**
 * Header dragging uses screen coordinates even while the IME window changes height.
 * Observe Initial without consuming until vertical intent is confirmed, so toolbar button taps,
 * long-press menus, and horizontal scrolling keep ownership, while vertical drags cannot be
 * stolen mid-flight by inner horizontalScroll containers.
 */
internal fun Modifier.clipboardPanelExpandGesture(): Modifier = composed {
    val currentPanel by rememberUpdatedState(LocalClipboardPanelExpansion.current)
    val currentBarScale by rememberUpdatedState(LocalCandidateBarScale.current.takeIf { it > 0f } ?: 1f)
    val currentFloatingScale by rememberUpdatedState(LocalFloatingContentScale.current.takeIf { it > 0f } ?: 1f)
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // 保持 Modifier 节点链在切进/切出剪贴板时结构不变，避免 CandidateBar 及左侧三点/返回按钮在多窗口切换时重建闪动。
    onGloballyPositioned { coordinates[0] = it }.pointerInput(Unit) {
        fun screenDensity(): Float = (density / (currentBarScale * currentFloatingScale)).coerceAtLeast(0.1f)
        fun screenPoint(local: Offset): Offset? = coordinates[0]
            ?.takeIf { it.isAttached }?.positionOnScreen()?.let { (it + local) / screenDensity() }
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val panel = currentPanel ?: return@awaitEachGesture
            val start = screenPoint(down.position) ?: return@awaitEachGesture
            // Keep the samples before touch slop too: a short flick may have only
            // one move left after activation, which is insufficient for velocity fitting.
            val velocity = VelocityTracker().apply { addPosition(down.uptimeMillis, start) }
            var dragging = false
            var finished = false
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.any { it.id != down.id && it.pressed }) break
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed || ToolbarPressMenuGate.open) break
                    val point = screenPoint(change.position) ?: break
                    velocity.addPosition(change.uptimeMillis, point)
                    if (!dragging && change.pressed) {
                        val delta = point - start
                        val slop = viewConfiguration.touchSlop / screenDensity()
                        val absX = abs(delta.x)
                        val absY = abs(delta.y)
                        // 明显横向滑动时让位给横向滚动条；自然拇指微斜上拉/下拉照常触发面板高度拖动。
                        if (absX > slop * 1.5f && absX > absY * 1.6f) break
                        if (absY > slop && absY >= absX * 0.75f) {
                            panel.beginDrag(start.y)
                            dragging = true
                        }
                    }
                    if (dragging) {
                        panel.dragTo(point.y)
                        change.consume()
                    }
                    if (!change.pressed) { finished = true; break }
                    if (!dragging) {
                        val finalChange = awaitPointerEvent(PointerEventPass.Final)
                            .changes.firstOrNull { it.id == down.id }
                        if (finalChange == null) break
                        if (finalChange.isConsumed) {
                            val delta = point - start
                            if (abs(delta.x) > abs(delta.y)) break
                        }
                    }
                }
            } finally {
                if (dragging) panel.finishDrag(cancelled = !finished, velocityY = velocity.calculateVelocity().y)
            }
        }
    }
}


/** Only a downward drag starting at the top of an expanded list may resize it.
 * Observe Initial without consuming until the direction is decided, so card taps,
 * long presses, horizontal categories and ordinary list scrolls retain ownership.
 */
internal fun Modifier.clipboardPanelCollapseGesture(enabled: Boolean, atTop: () -> Boolean): Modifier = composed {
    val panel = LocalClipboardPanelExpansion.current
    val currentEnabled by rememberUpdatedState(enabled)
    val currentAtTop by rememberUpdatedState(atTop)
    val currentFloatingScale by rememberUpdatedState(LocalFloatingContentScale.current.takeIf { it > 0f } ?: 1f)
    if (panel == null) this else {
        val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
        onGloballyPositioned { coordinates[0] = it }.pointerInput(panel) {
            fun screenDensity(): Float = (density / currentFloatingScale).coerceAtLeast(0.1f)
            fun screenPoint(local: Offset): Offset? = coordinates[0]?.takeIf { it.isAttached }
                ?.positionOnScreen()?.let { (it + local) / screenDensity() }
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (!currentEnabled || !currentAtTop() || panel.height <= panel.collapsedHeight) return@awaitEachGesture
                val start = screenPoint(down.position) ?: return@awaitEachGesture
                val velocity = VelocityTracker().apply { addPosition(down.uptimeMillis, start) }
                var dragging = false
                var finished = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.id != down.id && it.pressed }) break
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed || !currentEnabled) break
                        val point = screenPoint(change.position) ?: break
                        velocity.addPosition(change.uptimeMillis, point)
                        if (!dragging) {
                            // A shown long-press menu belongs to the card even if the finger later moves.
                            if (change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) break
                            val delta = point - start
                            val slop = viewConfiguration.touchSlop / screenDensity()
                            if (abs(delta.x) > slop || abs(delta.y) > slop) {
                                if (delta.y <= slop || delta.y <= abs(delta.x) * 1.1f || !currentAtTop()) break
                                panel.beginDrag(start.y)
                                dragging = true
                            }
                        }
                        if (dragging) {
                            panel.dragTo(point.y)
                            change.consume()
                        }
                        if (!change.pressed) { finished = true; break }
                        if (!dragging) {
                            val finalChange = awaitPointerEvent(PointerEventPass.Final)
                                .changes.firstOrNull { it.id == down.id }
                            if (finalChange == null || finalChange.isConsumed) break
                        }
                    }
                } finally {
                    if (dragging) panel.finishDrag(cancelled = !finished, velocityY = velocity.calculateVelocity().y)
                }
            }
        }
    }
}

/** Keep the covered keyboard at its normal measured size while the clipboard grows above it.
 * The slot still fills the panel, so overlays/candidate reveals retain their current bounds.
 */
internal fun Modifier.clipboardUnderlaySize(panel: ClipboardPanelExpansion?, totalHeightDp: Int): Modifier = composed {
    if (panel == null) this else {
        val density = LocalDensity.current
        val normalSlot = remember(panel, density.density) { intArrayOf(-1, -1) }
        layout { measurable, constraints ->
            if (normalSlot[0] != constraints.maxWidth) {
                normalSlot[0] = constraints.maxWidth
                val chrome = with(density) { totalHeightDp.dp.roundToPx() } - constraints.maxHeight
                normalSlot[1] = (with(density) { panel.collapsedHeight.dp.roundToPx() } - chrome).coerceAtLeast(0)
            }
            val height = normalSlot[1].coerceAtMost(constraints.maxHeight)
            val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.placeRelative(0, constraints.maxHeight - height)
            }
        }
    }
}
