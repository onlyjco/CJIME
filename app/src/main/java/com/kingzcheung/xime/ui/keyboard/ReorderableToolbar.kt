package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.keyboard.ToolbarAction
import kotlinx.coroutines.delay

/** 顶部工具栏按钮排布：支持均分/溢出横滑，并在菜单编辑模式拖拽时自动边缘滚屏。 */
@Composable
internal fun ReorderableToolbar(
    actions: List<ToolbarAction>,
    modifier: Modifier = Modifier,
    slotWidth: Dp? = null,
    onScrollableChange: ((Boolean) -> Unit)? = null,
    content: @Composable (ToolbarAction) -> Unit,
) {
    var rowBounds by remember { mutableStateOf(Rect.Zero) }
    val scroll = rememberScrollState()
    val edge = with(LocalDensity.current) { 24.dp.toPx() }
    val inlineEditor = LocalInlineQuickActionEditor.current

    LaunchedEffect(inlineEditor?.dragging) {
        while (inlineEditor?.dragging != null) {
            val point = inlineEditor.pointer
            val delta = if (point.y !in rowBounds.top..rowBounds.bottom) 0f else when {
                point.x < rowBounds.left + edge -> -8f
                point.x > rowBounds.right - edge -> 8f
                else -> 0f
            }
            if (delta != 0f && scroll.scrollBy(delta) != 0f) {
                withFrameNanos { }
                inlineEditor.refreshHover()
            }
            delay(30)
        }
    }

    BoxWithConstraints(
        modifier
            .testTag("toolbar-order-row")
            .onGloballyPositioned { rowBounds = it.boundsInRoot() },
    ) {
        // 传入 slotWidth（空闲工具栏固定 36~40dp）时，中间每个图标与两端按钮同宽并用 SpaceEvenly 排布，
        // 使「左→中1、中i→中i+1、中N→右」的间距严格相等；放不下时按最小格宽横向滚动。
        // 不满时不用 horizontalScroll，避免 dp→px 取整多出 1~2px 造成微幅横滑。
        val count = actions.size.coerceAtLeast(1)
        val density = LocalDensity.current
        val minSlotPx = with(density) { 36.dp.roundToPx() }
        val needsScroll = count * minSlotPx > constraints.maxWidth
        val fixedSlotWidth = slotWidth?.takeIf {
            !needsScroll && count * with(density) { it.roundToPx() } <= constraints.maxWidth
        }
        SideEffect { onScrollableChange?.invoke(needsScroll) }
        Row(
            if (needsScroll) Modifier.horizontalScroll(scroll, enabled = inlineEditor?.dragging == null).widthIn(min = maxWidth)
            else Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            actions.forEach { action ->
                key(action.item.id) {
                    val itemModifier = when {
                        needsScroll -> Modifier.width(36.dp)
                        fixedSlotWidth != null -> Modifier.width(fixedSlotWidth)
                        else -> Modifier.weight(1f)
                    }
                    Box(
                        itemModifier.testTag("toolbar-slot"),
                        contentAlignment = Alignment.Center,
                    ) {
                        content(action)
                    }
                }
            }
        }
    }
}
