package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.BroadcastFrameClock
import com.kingzcheung.xime.keyboard.KeyboardPage
import com.kingzcheung.xime.keyboard.MainType
import com.kingzcheung.xime.keyboard.OverlayRoute
import com.kingzcheung.xime.keyboard.PanelType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ClipboardPanelExpansionTest {
    private val main = KeyboardPage.Main(MainType.FULL)
    private fun overlay(route: OverlayRoute) = KeyboardPage.Overlay(route, emptyList(), main)

    @Test fun clipboardTabsAndSplitWordsAcceptExpansion() {
        val routes = (0..2).map { OverlayRoute.Clipboard(it) } + listOf(OverlayRoute.SplitWords("文字"))
        for (route in routes) {
            val page = overlay(route)
            assertTrue(clipboardPanelCanExpand(page, false, false))
            assertFalse(clipboardPanelCanExpand(page, true, false))
            assertFalse(clipboardPanelCanExpand(page, false, true))
        }
        for (page in listOf(main, KeyboardPage.Main(MainType.HANDWRITING),
            KeyboardPage.Panel(PanelType.NUMBER, MainType.FULL), overlay(OverlayRoute.Menu),
            overlay(OverlayRoute.Emoji), overlay(OverlayRoute.Edit))) {
            assertFalse("$page", clipboardPanelCanExpand(page, false, false))
        }
    }

    @Test fun heightReservesBarsPaddingAndFloatingOffset() {
        assertEquals(ClipboardPanelBounds(280, 640), clipboardPanelBounds(280, 800, 0))
        assertEquals(ClipboardPanelBounds(280, 640), clipboardPanelBounds(280, 800, 80))
        assertEquals(ClipboardPanelBounds(280, 500), clipboardPanelBounds(280, 800, 300))
        assertEquals(ClipboardPanelBounds(270, 270), clipboardPanelBounds(280, 300, 30))
        for (screen in listOf(240, 360, 800, 1280)) for (normal in listOf(180, 280, 500)) {
            for (reserved in listOf(0, 24, 80, 160)) {
                val bounds = clipboardPanelBounds(normal, screen, reserved)
                assertTrue(bounds.collapsed in 1..bounds.expanded)
                assertTrue(bounds.expanded + reserved <= screen)
            }
        }
    }

    @Test fun tinyAndInvalidAvailableSpaceNeverCreatesReversedBounds() {
        assertEquals(ClipboardPanelBounds(1, 1), clipboardPanelBounds(0, 0, 10))
        assertEquals(ClipboardPanelBounds(100, 240), clipboardPanelBounds(100, 300, -20))
        assertFalse(ClipboardPanelBounds(270, 270).shouldExpand(270f))
    }

    @Test fun dragTracksDistanceBothWaysAndHasNoCoordinateFeedback() {
        val drag = ClipboardPanelDrag(ClipboardPanelBounds(200, 500), 200f, 700f)
        assertEquals(245f, drag.heightAt(655f), 0f)
        assertEquals(310f, drag.heightAt(590f), 0f)
        // Toolbar moving to a different local origin must not add another 110 dp.
        assertEquals(310f, drag.heightAt(590f), 0f)
        assertEquals(260f, drag.heightAt(640f), 0f)
        assertEquals(200f, drag.heightAt(700f), 0f)
    }

    @Test fun dragClampsWithoutLosingOriginAfterOverscroll() {
        val drag = ClipboardPanelDrag(ClipboardPanelBounds(200, 500), 350f, 700f)
        assertEquals(500f, drag.heightAt(0f), 0f)
        assertEquals(400f, drag.heightAt(650f), 0f)
        assertEquals(200f, drag.heightAt(1000f), 0f)
        assertEquals(300f, drag.heightAt(750f), 0f)
    }

    @Test fun dragSettlesAtReleasedHeightWithGentleEdgeSnapAndFlick() = runTest {
        val changes = mutableListOf<Boolean>()
        val panel = ClipboardPanelExpansion(ClipboardPanelBounds(200, 500), backgroundScope) { changes.add(it) }
        // 拖到中间高度：松手直接停在该高度，同时 settledOrExpandedHeight 收束到实际停留高度
        panel.beginDrag(700f)
        panel.dragTo(550f)
        assertEquals(350f, panel.height, 0f)
        assertTrue(panel.isInMotion)
        assertEquals(500, panel.settledOrExpandedHeight)
        panel.finishDrag()
        assertFalse(panel.isInMotion)
        assertEquals(350f, panel.height, 0f)
        assertEquals(350, panel.contentHeight)
        assertEquals(350, panel.settledOrExpandedHeight)
        // 外部布尔状态同步 expanded=true 时，不能把用户自由停留的 350dp 强行拉满到 500dp
        panel.syncExpanded(true)
        assertEquals(350, panel.contentHeight)
        // 贴近收起边界（<= 16dp）松手顺势收起
        panel.beginDrag(550f)
        panel.dragTo(690f)
        panel.finishDrag()
        assertEquals(200, panel.contentHeight)
        assertEquals(listOf(true, false), changes)
        panel.dispose()
    }

    @Test fun settleHeightKeepsMiddleSnapsEdgesAndHonorsFastFlick() {
        val bounds = ClipboardPanelBounds(200, 500)
        assertEquals(350f, bounds.settleHeight(350f), 0f)
        assertEquals(250f, bounds.settleHeight(250f), 0f)
        assertEquals(200f, bounds.settleHeight(216f), 0f)
        assertEquals(217f, bounds.settleHeight(217f), 0f)
        assertEquals(500f, bounds.settleHeight(484f), 0f)
        assertEquals(483f, bounds.settleHeight(483f), 0f)
        assertEquals(500f, bounds.settleHeight(230f, velocityY = -1000f), 0f)
        assertEquals(200f, bounds.settleHeight(460f, velocityY = 1000f), 0f)
        assertEquals(320f, bounds.settleHeight(320f, velocityY = Float.NaN), 0f)
    }

    @Test fun twentyPercentMovementSettlesBothWaysButSmallerSlowMovesReturn() {
        val bounds = ClipboardPanelBounds(200, 500)
        assertFalse(bounds.shouldExpand(259f, 200f, false))
        assertTrue(bounds.shouldExpand(260f, 200f, false))
        assertTrue(bounds.shouldExpand(441f, 500f, true))
        assertFalse(bounds.shouldExpand(440f, 500f, true))
        assertFalse(bounds.shouldExpand(210f, 200f, false, velocityY = -20f))
        assertTrue(bounds.shouldExpand(490f, 500f, true, velocityY = 20f))
    }

    @Test fun quickShortFlicksUseVelocityAndBacktrackingUsesTheFinalDirection() {
        val bounds = ClipboardPanelBounds(200, 500)
        assertTrue(bounds.shouldExpand(215f, 200f, false, velocityY = -600f))
        assertFalse(bounds.shouldExpand(485f, 500f, true, velocityY = 600f))
        assertFalse(bounds.shouldExpand(275f, 200f, false, velocityY = 600f))
        assertTrue(bounds.shouldExpand(425f, 500f, true, velocityY = -600f))
        assertFalse(bounds.shouldExpand(205f, 200f, false, velocityY = Float.NaN))
    }

    @Test fun cancelledQuickFlickDoesNotApplyItsVelocity() = runTest {
        val changes = mutableListOf<Boolean>()
        val panel = ClipboardPanelExpansion(ClipboardPanelBounds(200, 500), backgroundScope) { changes.add(it) }
        panel.beginDrag(700f)
        panel.dragTo(680f)
        panel.finishDrag(cancelled = true, velocityY = -2000f)
        assertEquals(listOf(false), changes)
        panel.dispose()
    }

    @Test fun cancelRestoresThePreviousTargetInsteadOfCommittingADrag() = runTest {
        val changes = mutableListOf<Boolean>()
        val panel = ClipboardPanelExpansion(ClipboardPanelBounds(200, 500), backgroundScope) { changes.add(it) }
        panel.beginDrag(700f)
        panel.dragTo(400f)
        panel.finishDrag(cancelled = true)
        assertEquals(listOf(false), changes)
        panel.animateTo(true)
        panel.beginDrag(700f)
        panel.dragTo(900f)
        panel.finishDrag(cancelled = true)
        assertEquals(listOf(false, true), changes)
        panel.dispose()
    }

    @Test fun expansionAnimationInterpolatesAndCanBeInterruptedByTheFinger() = runTest {
        val clock = BroadcastFrameClock()
        val scope = CoroutineScope(backgroundScope.coroutineContext + clock)
        val panel = ClipboardPanelExpansion(ClipboardPanelBounds(200, 500), scope) {}
        panel.animateTo(true)
        runCurrent()
        clock.sendFrame(0L)
        runCurrent()
        clock.sendFrame(100_000_000L)
        runCurrent()
        val middle = panel.height
        assertTrue("Animation must pass through intermediate heights: $middle", middle > 200f && middle < 500f)
        panel.beginDrag(700f)
        panel.dragTo(720f)
        assertEquals(middle - 20f, panel.height, .001f)
        clock.sendFrame(300_000_000L)
        runCurrent()
        assertEquals(middle - 20f, panel.height, .001f)
        panel.dispose()
    }

    @Test fun completedAnimationAndDisposalLeaveNoFurtherDragCallbacks() = runTest {
        val clock = BroadcastFrameClock()
        var changes = 0
        val panel = ClipboardPanelExpansion(ClipboardPanelBounds(200, 500),
            CoroutineScope(backgroundScope.coroutineContext + clock)) { changes++ }
        panel.animateTo(true)
        runCurrent(); clock.sendFrame(0L); runCurrent()
        clock.sendFrame(300_000_000L); runCurrent()
        assertEquals(500f, panel.height, .001f)
        panel.beginDrag(600f)
        panel.dispose()
        panel.finishDrag()
        assertEquals(0, changes)
    }
    @Test fun motionCoversDragAndSnapAndOldCancellationCannotUnfreezeANewGesture() = runTest {
        val clock = BroadcastFrameClock()
        val panel = ClipboardPanelExpansion(ClipboardPanelBounds(200, 500),
            CoroutineScope(backgroundScope.coroutineContext + clock)) {}
        assertFalse(panel.isInMotion)
        panel.beginDrag(700f)
        panel.dragTo(600f)
        assertTrue(panel.isInMotion)
        assertEquals("fixed-card sizes stay at the old endpoint while dragging", 200, panel.contentHeight)
        // 快速上甩触发平滑吸附动画到 500dp，动画结束前保持 isInMotion=true
        panel.finishDrag(velocityY = -1000f)
        assertTrue("release must not unfreeze the texture before settling", panel.isInMotion)
        assertEquals(500, panel.contentHeight)
        runCurrent(); clock.sendFrame(0L); runCurrent()
        clock.sendFrame(100_000_000L); runCurrent()
        panel.beginDrag(700f)
        panel.dragTo(720f)
        runCurrent() // let the cancelled old animation execute its finally block
        assertTrue(panel.isInMotion)
        panel.finishDrag(cancelled = true)
        assertEquals(500, panel.contentHeight)
        runCurrent(); clock.sendFrame(400_000_000L); runCurrent()
        clock.sendFrame(700_000_000L); runCurrent()
        assertFalse(panel.isInMotion)
        assertEquals(500f, panel.height, .001f)
        panel.beginDrag(700f)
        panel.dispose()
        runCurrent()
        assertFalse("closing/changing page cannot leave a frozen backdrop", panel.isInMotion)
    }

    @Test fun expectedCollapsedBoardHeightKeepsRailColumnsStableAcrossSearchCloseFrames() {
        val steadyHeight = 230f
        val boardWidth = 390f
        val expectedCols = symbolGridGeometry(boardWidth, steadyHeight * 0.75f).columns

        // Frame 1 with stale aboveCandidateBarPx (0dp) or shrinking search window (520dp) must keep steady railColumns
        for (transientMeasuredHeight in listOf(0f, 12f, 230f, 520f)) {
            val baseHeight = com.kingzcheung.xime.ui.menubar.resolveClipboardBaseBoardHeightDp(
                measuredHeightDp = transientMeasuredHeight,
                measuredCollapsedHeightDp = transientMeasuredHeight,
                expectedCollapsedBoardHeightDp = steadyHeight,
            )
            assertEquals(steadyHeight, baseHeight, 0.001f)
            assertEquals(expectedCols, symbolGridGeometry(boardWidth, baseHeight * 0.75f).columns)
        }

        // Without an expected height (e.g. standalone test host), preserve original fallback behavior
        assertEquals(
            230f,
            com.kingzcheung.xime.ui.menubar.resolveClipboardBaseBoardHeightDp(
                measuredHeightDp = 500f,
                measuredCollapsedHeightDp = 230f,
                expectedCollapsedBoardHeightDp = null,
            ),
            0.001f,
        )
    }

    @Test fun initiallyExpandedStartsAtExpandedHeightWithoutShrinkOrMotion() = runTest {
        val bounds = ClipboardPanelBounds(280, 640)
        val panel = ClipboardPanelExpansion(bounds, backgroundScope, initiallyExpanded = true) {}
        assertEquals(640f, panel.height, 0f)
        assertEquals(640, panel.contentHeight)
        assertEquals(640, panel.settledOrExpandedHeight)
        assertFalse(panel.isInMotion)
        panel.syncExpanded(true)
        assertEquals(640, panel.contentHeight)
        assertFalse(panel.isInMotion)
        panel.dispose()
    }

}
