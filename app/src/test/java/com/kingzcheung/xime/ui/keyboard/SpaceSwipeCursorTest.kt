package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class)
class SpaceSwipeCursorTest {
    @get:Rule val rule = createComposeRule()

    private var clicks = 0
    private var voiceStarts = 0
    private var cursorMoves = mutableListOf<Int>()
    private var cursorModes = mutableListOf<Boolean>()
    private var strokeDrawings = mutableListOf<Boolean>()

    @Before fun reset() {
        SpaceAfterCursorGuard.resetForTest()
        clicks = 0
        voiceStarts = 0
        cursorMoves.clear()
        cursorModes.clear()
        strokeDrawings.clear()
    }

    private fun mount(
        spaceSwipeCursor: Boolean,
        spaceHold: SpaceHoldAction = SpaceHoldAction.VOICE_TOGGLE,
        canStroke: Boolean = false,
    ) {
        val strokeController = if (canStroke) {
            SpaceStrokeController(
                canTrigger = { true },
                onDrawingChanged = { strokeDrawings.add(it) },
                onInkPoint = {},
                onStrokeTriggered = {},
            )
        } else null
        rule.setContent {
            CompositionLocalProvider(
                LocalKeyboardInputPreferences provides KeyboardInputPreferences(
                    spaceHold = spaceHold,
                    cursorGesture = CursorGestureMode.NONE,
                    spaceSwipeCursor = spaceSwipeCursor,
                    cursorStepDp = 10f,
                    cursorHoldSeconds = 0.2f,
                ),
                LocalKeyboardInputActions provides KeyboardInputActions(
                    onCursorMove = { cursorMoves.add(it) },
                    onCursorModeChange = { cursorModes.add(it) },
                    onVoiceHoldStart = { voiceStarts++ },
                    onVoiceToggle = { voiceStarts++ },
                ),
                LocalSpaceStrokeController provides strokeController,
            ) {
                Box(Modifier.size(240.dp, 64.dp)) {
                    SpaceKeyButton(
                        onClick = { clicks++ },
                        backgroundColor = Color.White,
                        textColor = Color.Black,
                        modifier = Modifier.testTag("space"),
                    )
                }
            }
        }
    }

    private fun px(dp: Float): Float = with(rule.density) { dp.dp.toPx() }

    private fun cursorHintVisible(): Boolean =
        rule.onAllNodesWithTag("space-cursor-hint", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun defaultIsOffAndKeyIsWatched() {
        assertFalse(KeyboardInputPreferences().spaceSwipeCursor)
        assertTrue(KeyboardInputPreferences.SPACE_SWIPE_CURSOR_KEY in KeyboardInputPreferences.watchedKeys)
    }

    @Test fun quickHorizontalSwipeMovesCursorWithoutTriggeringVoiceOrSpace() {
        mount(spaceSwipeCursor = true, spaceHold = SpaceHoldAction.VOICE_TOGGLE)
        rule.mainClock.autoAdvance = false
        val dx = px(24f)
        rule.onNodeWithTag("space").performTouchInput {
            down(center)
            moveBy(Offset(dx / 2f, 0f), delayMillis = 20L)
            moveBy(Offset(dx / 2f, 0f), delayMillis = 20L)
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue(
            "expected space-cursor-hint during horizontal swipe (moves=$cursorMoves modes=$cursorModes)\n${rule.onRoot(useUnmergedTree = true).printToString()}",
            cursorHintVisible(),
        )
        assertTrue("expected immediate cursor move on crossing slop (moves=$cursorMoves)", cursorMoves.sum() > 0)
        assertEquals(0, voiceStarts)

        rule.onNodeWithTag("space").performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals("swipe cursor release must not emit space", 0, clicks)
        assertEquals(0, voiceStarts)
        assertTrue(cursorModes.contains(true))
        assertEquals(false, cursorModes.last())
    }

    @Test fun disabledQuickHorizontalSwipeDoesNotMoveCursor() {
        mount(spaceSwipeCursor = false, spaceHold = SpaceHoldAction.VOICE_TOGGLE)
        rule.mainClock.autoAdvance = false
        val dx = px(28f)
        rule.onNodeWithTag("space").performTouchInput {
            down(center)
            moveBy(Offset(dx, 0f), delayMillis = 40L)
        }
        rule.mainClock.advanceTimeBy(50L)
        rule.mainClock.advanceTimeByFrame()
        assertFalse(cursorHintVisible())
        assertTrue(cursorMoves.isEmpty())
        rule.onNodeWithTag("space").performTouchInput { up() }
    }

    @Test fun strokeFilterTakesPriorityWhenCandidatesAllowStroke() {
        mount(spaceSwipeCursor = true, canStroke = true)
        rule.mainClock.autoAdvance = false
        val dx = px(40f)
        rule.onNodeWithTag("space").performTouchInput {
            down(center)
            moveBy(Offset(dx / 2f, 0f), delayMillis = 20L)
            moveBy(Offset(dx / 2f, 0f), delayMillis = 20L)
        }
        rule.mainClock.advanceTimeBy(50L)
        rule.mainClock.advanceTimeByFrame()
        assertFalse("stroke filter must preempt swipe cursor", cursorHintVisible())
        assertTrue(cursorMoves.isEmpty())
        assertTrue("expected stroke drawing to start (drawings=$strokeDrawings)", strokeDrawings.contains(true))
        rule.onNodeWithTag("space").performTouchInput { up() }
    }

    @Test fun smallJitterStillInputsSpaceAndVerticalSwipeDoesNotMoveCursor() {
        mount(spaceSwipeCursor = true)
        val jitter = px(8f)
        rule.onNodeWithTag("space").performTouchInput {
            down(center)
            moveBy(Offset(jitter, 0f), delayMillis = 20L)
            up()
        }
        rule.waitForIdle()
        assertEquals(1, clicks)
        assertTrue(cursorMoves.isEmpty())

        SpaceAfterCursorGuard.resetForTest()
        clicks = 0
        rule.mainClock.autoAdvance = false
        val diagX = px(18f)
        val diagY = px(-24f)
        rule.onNodeWithTag("space").performTouchInput {
            down(center)
            moveBy(Offset(diagX, diagY), delayMillis = 40L)
        }
        rule.mainClock.advanceTimeBy(50L)
        assertFalse("vertical-dominant drag must not trigger horizontal cursor swipe", cursorHintVisible())
        assertTrue(cursorMoves.isEmpty())
        rule.onNodeWithTag("space").performTouchInput { up() }
    }
}
