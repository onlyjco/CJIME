package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

/** 拆词页：竖着拖是滚动，不选词（用户 10-30）；横着拖连选；滚不动时竖着拖也连选。 */
class SplitGestureModeTest {
    @Test fun verticalDragScrollsAndSelectsNothing() {
        assertEquals(SplitGesture.SCROLL, splitGestureMode(onChip = true, dx = 4f, dy = 40f, canScroll = true))
        assertEquals(SplitGesture.SCROLL, splitGestureMode(onChip = true, dx = 3f, dy = -40f, canScroll = true))
        assertEquals(SplitGesture.SCROLL, splitGestureMode(onChip = true, dx = 20f, dy = 20f, canScroll = true))
    }

    @Test fun sidewaysDragFromAWordSelectsARun() {
        assertEquals(SplitGesture.SELECT, splitGestureMode(onChip = true, dx = 40f, dy = 6f, canScroll = true))
        assertEquals(SplitGesture.SELECT, splitGestureMode(onChip = true, dx = -40f, dy = 30f, canScroll = true))
    }

    @Test fun aListThatCannotScrollStillSelectsUpAndDown() {
        assertEquals(SplitGesture.SELECT, splitGestureMode(onChip = true, dx = 0f, dy = 40f, canScroll = false))
    }

    @Test fun aDragStartedBetweenWordsOnlyScrolls() {
        assertEquals(SplitGesture.SCROLL, splitGestureMode(onChip = false, dx = 40f, dy = 0f, canScroll = true))
    }

    @Test fun draggingBackInAddModeCancelsRetractedChipsAndPreservesInitialSelection() {
        val initial = setOf(0, 5)
        assertEquals(
            listOf(0, 1, 2, 3, 5),
            computeSplitDragSelection(initial, firstChip = 1, currentChip = 3, removeMode = false),
        )
        assertEquals(
            listOf(0, 1, 2, 5),
            computeSplitDragSelection(initial, firstChip = 1, currentChip = 2, removeMode = false),
        )
        assertEquals(
            listOf(0, 1, 5),
            computeSplitDragSelection(initial, firstChip = 1, currentChip = 0, removeMode = false),
        )
    }

    @Test fun draggingBackInRemoveModeRestoresRetractedChips() {
        val initial = setOf(0, 1, 2, 3, 4)
        assertEquals(
            listOf(0, 4),
            computeSplitDragSelection(initial, firstChip = 1, currentChip = 3, removeMode = true),
        )
        assertEquals(
            listOf(0, 3, 4),
            computeSplitDragSelection(initial, firstChip = 1, currentChip = 2, removeMode = true),
        )
        assertEquals(
            listOf(0, 2, 3, 4),
            computeSplitDragSelection(initial, firstChip = 1, currentChip = 1, removeMode = true),
        )
    }

    @Test fun edgeAutoScrollActivatesOnlyNearViewportTopAndBottom() {
        val top = 100f
        val bottom = 400f
        val zone = 44f
        val maxStep = 14f
        assertEquals(0f, splitEdgeAutoScrollDelta(250f, top, bottom, zone, maxStep), 0.001f)
        assertEquals(0f, splitEdgeAutoScrollDelta(144f, top, bottom, zone, maxStep), 0.001f)
        assertEquals(0f, splitEdgeAutoScrollDelta(356f, top, bottom, zone, maxStep), 0.001f)

        val nearTop = splitEdgeAutoScrollDelta(122f, top, bottom, zone, maxStep)
        val atTop = splitEdgeAutoScrollDelta(100f, top, bottom, zone, maxStep)
        val beyondTop = splitEdgeAutoScrollDelta(50f, top, bottom, zone, maxStep)
        assert(nearTop < 0f && atTop < nearTop)
        assertEquals(-maxStep, atTop, 0.001f)
        assertEquals(-maxStep, beyondTop, 0.001f)

        val nearBottom = splitEdgeAutoScrollDelta(378f, top, bottom, zone, maxStep)
        val atBottom = splitEdgeAutoScrollDelta(400f, top, bottom, zone, maxStep)
        val beyondBottom = splitEdgeAutoScrollDelta(460f, top, bottom, zone, maxStep)
        assert(nearBottom > 0f && atBottom > nearBottom)
        assertEquals(maxStep, atBottom, 0.001f)
        assertEquals(maxStep, beyondBottom, 0.001f)
    }
}
