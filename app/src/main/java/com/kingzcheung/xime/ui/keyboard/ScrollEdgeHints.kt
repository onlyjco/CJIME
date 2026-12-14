package com.kingzcheung.xime.ui.keyboard

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val SCROLL_HINT_FADE_IN_MS = 90
private const val SCROLL_HINT_HOLD_AFTER_RELEASE_MS = 380L
private const val SCROLL_HINT_FADE_OUT_MS = 280

@Stable
internal class ScrollHintTouchState {
    var isPressed by mutableStateOf(false)
        internal set
    var touchTick by mutableIntStateOf(0)
        internal set
}

@Composable
internal fun rememberScrollHintTouchState(): ScrollHintTouchState =
    remember { ScrollHintTouchState() }

/**
 * 以 PointerEventPass.Initial 监听可滚动区域的按压状态且绝不消费事件，
 * 不干扰点击、长按、滑动与翻页，驱动贴边短滑杆「触摸短暂显现、离手平滑渐隐」。
 */
internal fun Modifier.observeScrollHintTouch(state: ScrollHintTouchState): Modifier =
    pointerInput(state) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val anyPressed = event.changes.any { it.pressed }
                if (anyPressed && !state.isPressed) {
                    state.touchTick++
                }
                state.isPressed = anyPressed
            }
        }
    }

private data class ScrollThumbMetrics(
    val fraction: Float,
    val thumbRatio: Float,
)

private fun computeListThumb(state: LazyListState): ScrollThumbMetrics {
    val info = state.layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo
    if (total <= 0 || visible.isEmpty()) return ScrollThumbMetrics(0f, 0.35f)
    val viewportSize = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1)
    val avgItemSize = visible.sumOf { it.size }.toFloat() / visible.size.coerceAtLeast(1)
    if (avgItemSize <= 0.5f) return ScrollThumbMetrics(0f, 0.35f)
    val estimatedTotalPx = avgItemSize * total
    val maxScrollPx = (estimatedTotalPx - viewportSize).coerceAtLeast(1f)
    val scrolledPx = (state.firstVisibleItemIndex * avgItemSize + state.firstVisibleItemScrollOffset)
        .coerceIn(0f, maxScrollPx)
    val fraction = when {
        !state.canScrollBackward -> 0f
        !state.canScrollForward -> 1f
        else -> (scrolledPx / maxScrollPx).coerceIn(0f, 1f)
    }
    val thumbRatio = (viewportSize / estimatedTotalPx.coerceAtLeast(viewportSize.toFloat())).coerceIn(0.18f, 0.72f)
    return ScrollThumbMetrics(fraction, thumbRatio)
}

private fun computeGridThumb(state: LazyGridState): ScrollThumbMetrics {
    val info = state.layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo
    if (total <= 0 || visible.isEmpty()) return ScrollThumbMetrics(0f, 0.35f)
    val viewportSize = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1)
    val rowIndices = visible.map { it.row }.distinct()
    val cols = (visible.size.toFloat() / rowIndices.size.coerceAtLeast(1)).coerceAtLeast(1f)
    val totalRows = kotlin.math.ceil(total / cols.toDouble()).toFloat().coerceAtLeast(1f)
    val avgRowHeight = visible.sumOf { it.size.height }.toFloat() / visible.size.coerceAtLeast(1)
    if (avgRowHeight <= 0.5f) return ScrollThumbMetrics(0f, 0.35f)
    val estimatedTotalPx = avgRowHeight * totalRows
    val maxScrollPx = (estimatedTotalPx - viewportSize).coerceAtLeast(1f)
    val firstRow = visible.firstOrNull()?.row ?: (state.firstVisibleItemIndex / cols.toInt().coerceAtLeast(1))
    val scrolledPx = (firstRow * avgRowHeight + state.firstVisibleItemScrollOffset).coerceIn(0f, maxScrollPx)
    val fraction = when {
        !state.canScrollBackward -> 0f
        !state.canScrollForward -> 1f
        else -> (scrolledPx / maxScrollPx).coerceIn(0f, 1f)
    }
    val thumbRatio = (viewportSize / estimatedTotalPx.coerceAtLeast(viewportSize.toFloat())).coerceIn(0.18f, 0.72f)
    return ScrollThumbMetrics(fraction, thumbRatio)
}

private fun computeStaggeredGridThumb(state: LazyStaggeredGridState): ScrollThumbMetrics {
    val info = state.layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo
    if (total <= 0 || visible.isEmpty()) return ScrollThumbMetrics(0f, 0.35f)
    val viewportSize = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1)
    val lanes = (visible.maxOfOrNull { it.lane } ?: 0) + 1
    val totalRows = kotlin.math.ceil(total / lanes.toDouble()).toFloat().coerceAtLeast(1f)
    val avgHeight = visible.sumOf { it.size.height }.toFloat() / visible.size.coerceAtLeast(1)
    if (avgHeight <= 0.5f) return ScrollThumbMetrics(0f, 0.35f)
    val estimatedTotalPx = avgHeight * totalRows
    val maxScrollPx = (estimatedTotalPx - viewportSize).coerceAtLeast(1f)
    val firstRow = state.firstVisibleItemIndex.toFloat() / lanes.coerceAtLeast(1)
    val scrolledPx = (firstRow * avgHeight + state.firstVisibleItemScrollOffset).coerceIn(0f, maxScrollPx)
    val fraction = when {
        !state.canScrollBackward -> 0f
        !state.canScrollForward -> 1f
        else -> (scrolledPx / maxScrollPx).coerceIn(0f, 1f)
    }
    val thumbRatio = (viewportSize / estimatedTotalPx.coerceAtLeast(viewportSize.toFloat())).coerceIn(0.18f, 0.72f)
    return ScrollThumbMetrics(fraction, thumbRatio)
}

@Composable
private fun rememberTouchFadeScrollVisibility(
    pageKey: Any,
    scrollable: Boolean,
    scrolling: Boolean,
    touchState: ScrollHintTouchState?,
): Float {
    val visibility = remember(pageKey) { Animatable(0f) }
    val pressed = touchState?.isPressed == true
    val touchTick = touchState?.touchTick ?: 0
    val active = pressed || scrolling
    var lastHandledTick by remember(pageKey) { mutableIntStateOf(touchTick) }
    var hasShown by remember(pageKey) { mutableStateOf(false) }

    LaunchedEffect(pageKey, scrollable, active, touchTick) {
        if (!scrollable) {
            hasShown = false
            lastHandledTick = touchTick
            if (visibility.value > 0f) visibility.animateTo(0f, tween(160))
            return@LaunchedEffect
        }
        val tappedBriefly = touchTick != lastHandledTick
        if (active || tappedBriefly) {
            lastHandledTick = touchTick
            hasShown = true
            if (visibility.value < 1f) {
                visibility.animateTo(1f, tween(SCROLL_HINT_FADE_IN_MS))
            }
            if (!active) {
                delay(SCROLL_HINT_HOLD_AFTER_RELEASE_MS)
                visibility.animateTo(0f, tween(SCROLL_HINT_FADE_OUT_MS))
                hasShown = false
            }
        } else if (hasShown || visibility.value > 0f) {
            delay(SCROLL_HINT_HOLD_AFTER_RELEASE_MS)
            visibility.animateTo(0f, tween(SCROLL_HINT_FADE_OUT_MS))
            hasShown = false
        }
    }
    return visibility.value
}

/**
 * 贴边极细纵向短滑杆：
 * 静止时隐藏不占位；内容可滚动且手指触摸对应区域或滑动时短暂显现，离手停稳后平滑渐隐。
 */
@Composable
internal fun BoxScope.VerticalScrollEdgeHints(
    canScrollBackward: Boolean,
    canScrollForward: Boolean,
    @Suppress("UNUSED_PARAMETER") fadeColor: Color,
    textColor: Color,
    pageKey: Any = Unit,
    layoutReady: Boolean = true,
    initialCanScrollBackward: Boolean = false,
    initialCanScrollForward: Boolean = false,
    listState: LazyListState? = null,
    gridState: LazyGridState? = null,
    staggeredGridState: LazyStaggeredGridState? = null,
    touchState: ScrollHintTouchState? = null,
) {
    val scrollable = if (layoutReady) (canScrollBackward || canScrollForward)
        else (initialCanScrollBackward || initialCanScrollForward)
    val scrolling = (listState?.isScrollInProgress == true) ||
        (gridState?.isScrollInProgress == true) ||
        (staggeredGridState?.isScrollInProgress == true)
    val visibility = rememberTouchFadeScrollVisibility(pageKey, scrollable, scrolling, touchState)
    val finalAlpha = visibility * 0.46f
    if (finalAlpha > 0.01f) {
        val metrics by remember(listState, gridState, staggeredGridState, canScrollBackward, canScrollForward) {
            derivedStateOf {
                when {
                    listState != null -> computeListThumb(listState)
                    gridState != null -> computeGridThumb(gridState)
                    staggeredGridState != null -> computeStaggeredGridThumb(staggeredGridState)
                    !canScrollBackward -> ScrollThumbMetrics(0f, 0.35f)
                    !canScrollForward -> ScrollThumbMetrics(1f, 0.35f)
                    else -> ScrollThumbMetrics(0.5f, 0.35f)
                }
            }
        }
        val thumbColor = textColor.copy(alpha = finalAlpha.coerceIn(0f, 1f))
        Canvas(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(top = 4.dp, bottom = 4.dp, end = 1.5.dp)
                .width(2.5.dp),
        ) {
            val trackH = size.height
            if (trackH <= 1f) return@Canvas
            val thumbH = 36.dp.toPx().coerceAtMost(trackH * 0.34f).coerceAtLeast(16.dp.toPx().coerceAtMost(trackH * 0.5f))
            val maxTop = (trackH - thumbH).coerceAtLeast(0f)
            val top = maxTop * metrics.fraction
            val radius = size.width / 2f
            drawRoundRect(
                color = thumbColor,
                topLeft = Offset(0f, top),
                size = Size(size.width, thumbH),
                cornerRadius = CornerRadius(radius, radius),
            )
        }
    }
}

/**
 * 贴边极细横向短滑杆：
 * 静止时隐藏；分类栏可横滑且手指触摸或滑动时短暂显现，离手停稳后平滑渐隐。
 */
@Composable
internal fun BoxScope.HorizontalScrollEdgeHints(
    canScrollBackward: Boolean,
    canScrollForward: Boolean,
    @Suppress("UNUSED_PARAMETER") fadeColor: Color,
    textColor: Color,
    pageKey: Any = Unit,
    layoutReady: Boolean = true,
    initialCanScrollBackward: Boolean = false,
    initialCanScrollForward: Boolean = false,
    listState: LazyListState? = null,
    touchState: ScrollHintTouchState? = null,
) {
    val scrollable = if (layoutReady) (canScrollBackward || canScrollForward)
        else (initialCanScrollBackward || initialCanScrollForward)
    val scrolling = listState?.isScrollInProgress == true
    val visibility = rememberTouchFadeScrollVisibility(pageKey, scrollable, scrolling, touchState)
    val finalAlpha = visibility * 0.44f
    if (finalAlpha > 0.01f) {
        val metrics by remember(listState, canScrollBackward, canScrollForward) {
            derivedStateOf {
                when {
                    listState != null -> computeListThumb(listState)
                    !canScrollBackward -> ScrollThumbMetrics(0f, 0.35f)
                    !canScrollForward -> ScrollThumbMetrics(1f, 0.35f)
                    else -> ScrollThumbMetrics(0.5f, 0.35f)
                }
            }
        }
        val thumbColor = textColor.copy(alpha = finalAlpha.coerceIn(0f, 1f))
        Canvas(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 6.dp, end = 6.dp, bottom = 1.dp)
                .height(1.75.dp),
        ) {
            val trackW = size.width
            if (trackW <= 1f) return@Canvas
            val thumbW = 28.dp.toPx().coerceAtMost(trackW * 0.24f).coerceAtLeast(16.dp.toPx().coerceAtMost(trackW * 0.4f))
            val maxLeft = (trackW - thumbW).coerceAtLeast(0f)
            val left = maxLeft * metrics.fraction
            val radius = size.height / 2f
            drawRoundRect(
                color = thumbColor,
                topLeft = Offset(left, 0f),
                size = Size(thumbW, size.height),
                cornerRadius = CornerRadius(radius, radius),
            )
        }
    }
}
