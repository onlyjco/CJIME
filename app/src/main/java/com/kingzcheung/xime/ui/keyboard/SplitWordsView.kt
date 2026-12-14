package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.kingzcheung.xime.settings.ClipboardWordSegmenter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import kotlinx.coroutines.delay

private const val SPLIT_WORDS_HINT_PREFS = "clipboard_board"
private const val SPLIT_WORDS_HINT_COUNT_KEY = "split_words_hint_shown_count"
private const val SPLIT_WORDS_HINT_MAX_SHOWS = 3
private const val SPLIT_WORDS_HINT_DURATION_MS = 3500L

@Composable
fun SplitWordsView(
    text: String,
    backgroundColor: Color,
    viewModel: KeyboardViewModel,
    @Suppress("UNUSED_PARAMETER") onBack: () -> Unit,
    onNavigateToQuickSend: (() -> Unit)? = null,
    onConfirmText: (String) -> Unit,
    onConfirmClose: () -> Unit = onBack,
    bottomPaddingDp: Int = 0,
    hintPillBaseColor: Color = Color.Unspecified,
    modifier: Modifier = Modifier
) {
    val textColor = MaterialTheme.colorScheme.onSurface
    val accentColor = MaterialTheme.colorScheme.primary
    val chipBgColor = MaterialTheme.colorScheme.surfaceContainerLow
    val neutralPillBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val disabledPillBg = neutralPillBg.copy(alpha = 0.55f)
    val disabledActionColor = textColor.copy(alpha = 0.36f)
    val haptic = LocalHapticFeedback.current
    val hapticContext = LocalContext.current
    val initialChunks = remember(text) { ClipboardWordSegmenter.split(text) }
    val initialHasMultiChar = remember(initialChunks) { initialChunks.any { ClipboardWordSegmenter.isExpandableChunk(it) } }
    var splitParts by remember(text) { mutableStateOf(initialChunks) }
    val selectedIndices = remember(text) { mutableStateListOf<Int>() }
    val selectedText = selectedIndices.mapNotNull { splitParts.getOrNull(it) }.joinToString("")
    val selectedCount = selectedText.codePointCount(0, selectedText.length)
    val hasSelection = selectedText.isNotEmpty()
    val allSelected = splitParts.isNotEmpty() && selectedIndices.size == splitParts.size
    val hasExpandableChunks = remember(splitParts) { splitParts.any { ClipboardWordSegmenter.isExpandableChunk(it) } }
    var showSplitHint by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val prefs = hapticContext.getSharedPreferences(SPLIT_WORDS_HINT_PREFS, Context.MODE_PRIVATE)
        val shown = prefs.getInt(SPLIT_WORDS_HINT_COUNT_KEY, 0)
        if (shown < SPLIT_WORDS_HINT_MAX_SHOWS) {
            prefs.edit().putInt(SPLIT_WORDS_HINT_COUNT_KEY, shown + 1).apply()
            showSplitHint = true
        }
    }
    LaunchedEffect(showSplitHint) {
        if (showSplitHint) {
            delay(SPLIT_WORDS_HINT_DURATION_MS)
            showSplitHint = false
        }
    }
    LaunchedEffect(hasSelection) {
        if (hasSelection) showSplitHint = false
    }

    fun addSelected(index: Int) {
        val pos = selectedIndices.binarySearch(index)
        if (pos < 0) selectedIndices.add(-(pos + 1), index)
    }

    fun replacePartsAndSelection(nextParts: List<String>, nextSelected: List<Int>) {
        splitParts = nextParts
        selectedIndices.clear()
        selectedIndices.addAll(nextSelected)
    }

    BoxWithConstraints(modifier.fillMaxWidth().keyboardPanelBackground(backgroundColor)) {
    val compactActions = maxWidth < 370.dp
    val veryNarrow = maxWidth < 330.dp
    val panel = LocalClipboardPanelExpansion.current?.takeIf { it.canExpand }
    val expanded = panel != null && panel.contentHeight > panel.collapsedHeight
    val pillPaddingH = if (compactActions) 7.dp else 9.dp
    val pillGap = if (compactActions) 4.dp else 5.dp
    Column(Modifier.fillMaxSize()) {
        // 单排顶部功能区（整条支持上下拖动调高）：
        // 左「拆字/已选字数 + 展开箭头」+「全拆/按词、全选、重选」，右「固定、确定」。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clipboardPanelExpandGesture()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(pillGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(min = if (compactActions) 52.dp else 72.dp)
                        .then(
                            if (panel == null) Modifier.padding(horizontal = 2.dp) else Modifier
                                .clip(CircleShape)
                                .clickable(onClickLabel = if (expanded) "收起拆字面板" else "拉高拆字面板") {
                                    panel.setExpanded(!expanded)
                                }
                                .padding(horizontal = 3.dp, vertical = 2.dp)
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = when {
                            !hasSelection -> "拆字"
                            compactActions -> "${selectedCount}字"
                            else -> "已选${selectedCount}字"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (hasSelection) accentColor else textColor,
                        maxLines = 1,
                    )
                    if (panel != null) {
                        Icon(
                            if (expanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                            contentDescription = null,
                            tint = textColor.copy(alpha = 0.68f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                if (initialHasMultiChar) {
                    Box(
                        modifier = Modifier
                            .height(28.dp)
                            .clip(CircleShape)
                            .background(neutralPillBg)
                            .clickable {
                                showSplitHint = false
                                val (nextParts, nextSelected) = if (hasExpandableChunks) {
                                    ClipboardWordSegmenter.expandAllToCharacters(splitParts, selectedIndices.toList())
                                } else {
                                    ClipboardWordSegmenter.restoreChunks(splitParts, selectedIndices.toList(), initialChunks)
                                }
                                replacePartsAndSelection(nextParts, nextSelected)
                            }
                            .padding(horizontal = pillPaddingH),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (hasExpandableChunks) "全拆" else "按词",
                            color = textColor.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }

                val canSelectAll = splitParts.isNotEmpty() && !allSelected
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(CircleShape)
                        .background(if (canSelectAll) neutralPillBg else disabledPillBg)
                        .clickable(enabled = canSelectAll) {
                            showSplitHint = false
                            selectedIndices.clear()
                            selectedIndices.addAll(splitParts.indices)
                        }
                        .padding(horizontal = pillPaddingH),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "全选",
                        color = if (canSelectAll) textColor.copy(alpha = 0.85f) else disabledActionColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }

                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(CircleShape)
                        .background(if (hasSelection) neutralPillBg else disabledPillBg)
                        .clickable(enabled = hasSelection) {
                            selectedIndices.clear()
                        }
                        .padding(horizontal = pillPaddingH),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "重选",
                        color = if (hasSelection) textColor.copy(alpha = 0.85f) else disabledActionColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Row(
                horizontalArrangement = Arrangement.spacedBy(pillGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val primaryPillBg = if (hasSelection) accentColor else disabledPillBg
                val primaryPillFg = if (hasSelection) MaterialTheme.colorScheme.onPrimary else disabledActionColor
                Row(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(CircleShape)
                        .background(primaryPillBg)
                        .clickable(enabled = hasSelection) {
                            val chosen = selectedIndices.mapNotNull { splitParts.getOrNull(it) }.joinToString("")
                            if (chosen.isNotEmpty()) {
                                viewModel.addPinnedText(chosen)
                                onNavigateToQuickSend?.invoke()
                            }
                        }
                        .padding(horizontal = pillPaddingH),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.PushPin,
                        contentDescription = "固定",
                        tint = primaryPillFg,
                        modifier = Modifier.size(14.dp),
                    )
                    if (!veryNarrow) {
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = "固定",
                            color = primaryPillFg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(CircleShape)
                        .background(primaryPillBg)
                        .clickable(enabled = hasSelection) {
                            onConfirmText(selectedText)
                            onConfirmClose()
                        }
                        .padding(horizontal = if (compactActions) 9.dp else 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "确定",
                        color = primaryPillFg,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }

        // 内容区（白色卡片样式）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            var viewportBounds by remember { mutableStateOf(Rect.Zero) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .onGloballyPositioned { viewportBounds = it.boundsInRoot() }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(5.dp)
                ) {

                    // 一级词块 / 二级单字（支持点击 + 双向滑动连选 + 框选边缘自动滚屏 + 长按词块拆单字）
                    val chipBounds = remember(text) { mutableMapOf<Int, Rect>() }
                    val latestParts by rememberUpdatedState(splitParts)
                    LaunchedEffect(splitParts) {
                        chipBounds.keys.retainAll(splitParts.indices.toSet())
                    }
                    var containerRootPos by remember { mutableStateOf(Offset.Zero) }
                    var activeDrag by remember { mutableStateOf<ActiveSplitDrag?>(null) }
                    var activeDragPointerRoot by remember { mutableStateOf<Offset?>(null) }

                    fun findChipAtRoot(rootPos: Offset): Int? {
                        return chipBounds.entries.firstOrNull { (idx, bounds) ->
                            idx in latestParts.indices && bounds.contains(rootPos)
                        }?.key
                    }

                    fun findChipNearestRoot(rootPos: Offset): Int? {
                        findChipAtRoot(rootPos)?.let { return it }
                        var bestIdx: Int? = null
                        var bestDistSq = Float.POSITIVE_INFINITY
                        for ((idx, bounds) in chipBounds) {
                            if (idx !in latestParts.indices) continue
                            val cx = rootPos.x.coerceIn(bounds.left, bounds.right)
                            val cy = rootPos.y.coerceIn(bounds.top, bounds.bottom)
                            val dx = rootPos.x - cx
                            val dy = rootPos.y - cy
                            val dSq = dx * dx + dy * dy
                            if (dSq < bestDistSq) {
                                bestDistSq = dSq
                                bestIdx = idx
                            }
                        }
                        return bestIdx
                    }

                    fun findChipAt(pos: Offset): Int? = findChipAtRoot(pos + containerRootPos)

                    val scrollState = rememberScrollState()
                    val density = LocalDensity.current
                    val edgeZonePx = with(density) { 44.dp.toPx() }
                    val maxAutoScrollStepPx = with(density) { 14.dp.toPx() }

                    LaunchedEffect(activeDrag) {
                        val drag = activeDrag ?: return@LaunchedEffect
                        while (true) {
                            val ptr = activeDragPointerRoot
                            val vp = viewportBounds
                            if (ptr != null && vp.height > 0f && scrollState.maxValue > 0) {
                                val delta = splitEdgeAutoScrollDelta(ptr.y, vp.top, vp.bottom, edgeZonePx, maxAutoScrollStepPx)
                                if (delta != 0f) {
                                    val moved = scrollState.scrollBy(delta)
                                    if (moved != 0f) {
                                        withFrameNanos { }
                                        val clampedPtr = Offset(
                                            ptr.x.coerceIn(vp.left, vp.right),
                                            ptr.y.coerceIn(vp.top, vp.bottom),
                                        )
                                        findChipNearestRoot(clampedPtr)?.let { chipIndex ->
                                            val updated = computeSplitDragSelection(
                                                initialSelection = drag.initialSelection,
                                                firstChip = drag.firstChip,
                                                currentChip = chipIndex,
                                                removeMode = drag.removeMode,
                                            )
                                            if (selectedIndices.toList() != updated) {
                                                selectedIndices.clear()
                                                selectedIndices.addAll(updated)
                                            }
                                        }
                                        continue
                                    }
                                }
                            }
                            delay(16L)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .onGloballyPositioned { containerRootPos = it.positionInRoot() }
                            .pointerInput(text) {
                                // 点一下切换一个词；横着拖从按下的词连选到手指下的词（拖到上下边缘自动滚动）；
                                // 竖着拖滚动看内容；在多字词块上长按将其原地拆成单字。
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val firstChip = findChipAt(down.position)
                                    val initialSelection = selectedIndices.toSet()
                                    val isRemoveMode = firstChip != null && firstChip in initialSelection
                                    val canLongPressExpand = firstChip != null &&
                                        latestParts.getOrNull(firstChip)?.let { ClipboardWordSegmenter.isExpandableChunk(it) } == true
                                    var mode = SplitGesture.PENDING
                                    var lastEventTime = down.uptimeMillis
                                    try {
                                        while (true) {
                                            // Main 先于外层滚动：连选时先消费，滚动就不会接手。
                                            val event = if (mode == SplitGesture.PENDING && canLongPressExpand) {
                                                val remaining = viewConfiguration.longPressTimeoutMillis - (lastEventTime - down.uptimeMillis)
                                                if (remaining <= 0L) null else withTimeoutOrNull(remaining) {
                                                    awaitPointerEvent(PointerEventPass.Main)
                                                }
                                            } else {
                                                awaitPointerEvent(PointerEventPass.Main)
                                            }
                                            if (event == null) {
                                                // 长按超时：把当前词块原地拆成单字
                                                val target = firstChip
                                                if (target != null && target in latestParts.indices) {
                                                    val (nextParts, nextSelected) = ClipboardWordSegmenter.expandChunkAt(
                                                        latestParts, selectedIndices.toList(), target
                                                    )
                                                    if (nextParts != latestParts) {
                                                        haptic.performKeyboardHaptic(hapticContext, HapticFeedbackType.LongPress)
                                                        replacePartsAndSelection(nextParts, nextSelected)
                                                    }
                                                }
                                                mode = SplitGesture.EXPANDED
                                                continue
                                            }
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            lastEventTime = maxOf(lastEventTime, change.uptimeMillis)
                                            if (!change.pressed) {
                                                if (mode == SplitGesture.PENDING && firstChip != null && !change.isConsumed) {
                                                    if (isRemoveMode) selectedIndices.remove(firstChip) else addSelected(firstChip)
                                                } else if (mode == SplitGesture.EXPANDED) {
                                                    change.consume()
                                                }
                                                break
                                            }
                                            if (mode == SplitGesture.EXPANDED) {
                                                change.consume()
                                                continue
                                            }
                                            if (mode == SplitGesture.PENDING) {
                                                if (change.isConsumed) { mode = SplitGesture.SCROLL; continue }
                                                val moved = change.position - down.position
                                                if (moved.getDistance() <= viewConfiguration.touchSlop) continue
                                                mode = splitGestureMode(firstChip != null, moved.x, moved.y, scrollState.maxValue > 0)
                                                if (mode == SplitGesture.SELECT && firstChip != null) {
                                                    activeDrag = ActiveSplitDrag(initialSelection, firstChip, isRemoveMode)
                                                }
                                            }
                                            if (mode != SplitGesture.SELECT) continue
                                            change.consume()
                                            val rootPos = change.position + containerRootPos
                                            activeDragPointerRoot = rootPos
                                            val chipIndex = findChipAtRoot(rootPos) ?: continue
                                            val updated = computeSplitDragSelection(
                                                initialSelection = initialSelection,
                                                firstChip = firstChip!!,
                                                currentChip = chipIndex,
                                                removeMode = isRemoveMode,
                                            )
                                            if (selectedIndices.toList() != updated) {
                                                selectedIndices.clear()
                                                selectedIndices.addAll(updated)
                                            }
                                        }
                                    } finally {
                                        activeDrag = null
                                        activeDragPointerRoot = null
                                    }
                                }
                            }
                    ) {
                        val visualLines = remember(splitParts) { partitionSplitPartsByLine(splitParts) }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            visualLines.forEach { lineIndices ->
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    lineIndices.forEach { index ->
                                        val part = splitParts[index]
                                        val isSelected = index in selectedIndices
                                        val isNewline = isSplitNewlinePart(part)
                                        val isCompactToken = isNewline || part.isBlank() || part.codePointCount(0, part.length) <= 1
                                        Box(
                                            modifier = Modifier
                                                .onGloballyPositioned { chipBounds[index] = it.boundsInRoot() }
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(
                                                    when {
                                                        isSelected -> accentColor
                                                        isNewline -> neutralPillBg.copy(alpha = 0.72f)
                                                        else -> chipBgColor
                                                    },
                                                )
                                                .padding(
                                                    horizontal = if (isCompactToken) 5.dp else 7.dp,
                                                    vertical = 4.dp,
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = if (isNewline) "↵" else splitPartLabel(part),
                                                color = when {
                                                    isSelected -> MaterialTheme.colorScheme.onPrimary
                                                    isNewline -> textColor.copy(alpha = 0.62f)
                                                    else -> textColor
                                                },
                                                fontSize = if (isNewline) 13.sp else 14.5.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 底部留空
        Spacer(modifier = Modifier.height(bottomPaddingDp.dp))
    }
    if (showSplitHint) {
        val pillBase = if (hintPillBaseColor == Color.Unspecified) textColor else hintPillBaseColor
        val hintText = if (hasExpandableChunks) "横滑连选，长按词块拆单字" else "点按或横滑连选"
        Text(
            text = hintText,
            color = if (pillBase.luminance() > 0.5f) Color.Black else Color.White,
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 42.dp)
                .zIndex(20f)
                .shadow(4.dp, RoundedCornerShape(8.dp))
                .clip(RoundedCornerShape(8.dp))
                .background(pillBase.copy(alpha = 0.95f))
                .clickable { showSplitHint = false }
                .padding(horizontal = 10.dp, vertical = 5.dp)
                .testTag("split-words-hint-pill"),
        )
    }
}
}

private data class ActiveSplitDrag(
    val initialSelection: Set<Int>,
    val firstChip: Int,
    val removeMode: Boolean,
)

internal enum class SplitGesture { PENDING, SELECT, SCROLL, EXPANDED }

/**
 * 框选拖动到达可视区上下边缘时返回每帧滚动像素（向上为负，向下为正）；位于中间安全区返回 0。
 * 越贴近或超出边界滚动越快，上限为 [maxStepPx]。
 */
internal fun splitEdgeAutoScrollDelta(
    pointerY: Float,
    viewportTop: Float,
    viewportBottom: Float,
    edgeZonePx: Float,
    maxStepPx: Float,
): Float {
    if (edgeZonePx <= 0f || maxStepPx <= 0f || viewportBottom <= viewportTop) return 0f
    val zone = minOf(edgeZonePx, (viewportBottom - viewportTop) * 0.35f)
    if (zone <= 0f) return 0f
    return when {
        pointerY < viewportTop + zone -> {
            val ratio = ((viewportTop + zone - pointerY) / zone).coerceIn(0f, 1f)
            -maxStepPx * (0.25f + 0.75f * ratio)
        }
        pointerY > viewportBottom - zone -> {
            val ratio = ((pointerY - (viewportBottom - zone)) / zone).coerceIn(0f, 1f)
            maxStepPx * (0.25f + 0.75f * ratio)
        }
        else -> 0f
    }
}

/**
 * What a drag past the touch slop does: sideways from a word selects a run of words; up or down
 * scrolls the list and selects nothing, unless the list cannot scroll, where it still selects.
 */
internal fun splitGestureMode(onChip: Boolean, dx: Float, dy: Float, canScroll: Boolean): SplitGesture = when {
    !onChip -> SplitGesture.SCROLL
    canScroll && kotlin.math.abs(dy) >= kotlin.math.abs(dx) -> SplitGesture.SCROLL
    else -> SplitGesture.SELECT
}

/**
 * 基于按下瞬间的初始选区 [initialSelection]，按起点 [firstChip] 与当前悬停位置 [currentChip]
 * 重新计算整段受影响区间，使未抬手时的回滑能够立即撤销中间已划过字块的选中/取消状态。
 */
internal fun computeSplitDragSelection(
    initialSelection: Set<Int>,
    firstChip: Int,
    currentChip: Int,
    removeMode: Boolean,
): List<Int> {
    val from = minOf(firstChip, currentChip)
    val to = maxOf(firstChip, currentChip)
    val updated = if (removeMode) initialSelection - (from..to) else initialSelection + (from..to)
    return updated.sorted()
}

/** 判断词块是否为独立换行符，用于拆字界面按原始段落分行排布。 */
internal fun isSplitNewlinePart(part: String): Boolean =
    part == "\n" || part == "\r\n" || part == "\r"

/**
 * 将拆字词块下标按换行符分组为多行：每个换行词块保留在对应行末（仍可点选/连选），
 * 随后的词块另起一行排布，让多行剪贴板内容在拆字面板里保留原始分段结构。
 */
internal fun partitionSplitPartsByLine(parts: List<String>): List<List<Int>> {
    if (parts.isEmpty()) return emptyList()
    val lines = ArrayList<List<Int>>()
    var current = ArrayList<Int>()
    parts.forEachIndexed { index, part ->
        current.add(index)
        if (isSplitNewlinePart(part)) {
            lines.add(current)
            current = ArrayList()
        }
    }
    if (current.isNotEmpty()) {
        lines.add(current)
    }
    return lines
}

private val NO_BREAK_SPACE = Char(0x00A0)

/** 空白词块按原样占宽显示；普通空格换成不换行空格，避免被当作行尾空白而不计宽度。 */
internal fun splitPartLabel(part: String): String = when {
    !part.isBlank() -> part
    part.contains('\n') -> "换行"
    else -> part.replace(' ', NO_BREAK_SPACE).replace("\t", NO_BREAK_SPACE.toString().repeat(4))
}
