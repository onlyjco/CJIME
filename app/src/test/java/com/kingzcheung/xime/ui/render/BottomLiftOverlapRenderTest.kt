package com.kingzcheung.xime.ui.render

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.service.CandidateState
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.ui.keyboard.BottomLiftSliderState
import com.kingzcheung.xime.ui.keyboard.BottomLiftSystemInsetCursorStrip
import com.kingzcheung.xime.ui.keyboard.BottomLiftTopGapTouchStrip
import com.kingzcheung.xime.ui.keyboard.KeyboardCallbacks
import com.kingzcheung.xime.ui.keyboard.KeyboardGridBottomMargin
import com.kingzcheung.xime.ui.keyboard.KeyboardView
import com.kingzcheung.xime.ui.keyboard.shouldShowSystemInsetCursorStrip
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.whenever
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "sw360dp-w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BottomLiftOverlapRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun systemInsetCursorStripStaysBelowKeyboardAndNeverBlocksCandidates() {
        val app = rule.activity.application
        KeysConfigHelper.loadConfig(app)
        KeyboardThemes.initFromConfig(app)
        AppFonts.initialize(app)
        val viewModel = spy(KeyboardViewModel(app))
        val selected = mutableListOf<Int>()
        val callbacks = KeyboardCallbacks(
            onKeyPress = { _, _ -> },
            onCandidateSelect = { selected.add(it) },
            onCursorMove = {},
        )
        val t9 = mock<T9InputController> {
            on { leftPanelState } doReturn T9InputController.LeftPanelState.IDLE
            on { firstOptions } doReturn emptyList()
        }
        doReturn(t9).whenever(viewModel).bindT9Controller(callbacks)
        val candidates = mutableStateOf(
            CandidateState(
                inputText = "ntm",
                candidates = listOf("南天门", "你听吗"),
                isComposing = true,
            ),
        )
        val navBarDp = 48.dp
        val kbHeightDp = 244.dp
        val sliderState = BottomLiftSliderState()

        rule.setContent {
            Box(Modifier.size(360.dp, kbHeightDp + navBarDp).testTag("backdrop-host")) {
                KeyboardView(
                    viewModel = viewModel,
                    state = KeyboardUiState(keyboardHeightDp = 244, currentSchemaId = "rime_ice"),
                    callbacks = callbacks,
                    candidateState = candidates,
                    inputSessionManagedByHost = true,
                    systemBottomInsetDp = 48,
                    sharedBottomLiftSliderState = sliderState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = -navBarDp)
                        .size(360.dp, kbHeightDp)
                        .testTag("keyboard-host"),
                )
                BottomLiftSystemInsetCursorStrip(
                    heightDp = navBarDp,
                    cursorEnabled = true,
                    cursorLongPressSelectEnabled = true,
                    showSliderOverlay = true,
                    sliderState = sliderState,
                    iconColor = Color.Unspecified,
                    accentColor = Color.Unspecified,
                    onCursorMove = callbacks.onCursorMove,
                    onLongPressSelectTriggered = {},
                )
            }
        }

        val viewportBounds = rule.onNodeWithTag("backdrop-host").fetchSemanticsNode().boundsInRoot
        val keyboardBounds = rule.onNodeWithTag("keyboard-host").fetchSemanticsNode().boundsInRoot
        val stripBounds = rule.onNodeWithTag("bottom-lift-cursor", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val candidateNode = rule.onNodeWithText("南天门", useUnmergedTree = true)
        val candidateBounds = candidateNode.fetchSemanticsNode().boundsInRoot

        assertTrue("留白手势条顶边(${stripBounds.top})不得覆盖键盘底边(${keyboardBounds.bottom})", stripBounds.top >= keyboardBounds.bottom - 0.5f)
        assertTrue("留白手势条顶边(${stripBounds.top})必须远离候选栏(${candidateBounds.bottom})", stripBounds.top >= candidateBounds.bottom)
        assertEquals("留白手势条必须贴紧容器底边", viewportBounds.bottom, stripBounds.bottom, 0.5f)
        assertEquals("留白手势条高度应等于导航栏高度", 48f, stripBounds.height, 0.5f)

        candidateNode.performClick()
        rule.runOnIdle {
            assertEquals("候选词点击不得被留白手势条拦截", listOf(0), selected)
        }
    }

    @Test
    fun topGapTouchStripLocksToBottomEdgeOfBox() {
        val sliderState = BottomLiftSliderState()
        rule.setContent {
            Box(Modifier.size(360.dp, 244.dp).testTag("kb-box")) {
                BottomLiftTopGapTouchStrip(
                    cursorEnabled = true,
                    cursorLongPressSelectEnabled = true,
                    showActionButtons = false,
                    sliderState = sliderState,
                    onCursorMove = {},
                    onLongPressSelectTriggered = {},
                )
            }
        }
        val boxBounds = rule.onNodeWithTag("kb-box").fetchSemanticsNode().boundsInRoot
        val stripBounds = rule.onNodeWithTag("bottom-lift-cursor", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(boxBounds.bottom, stripBounds.bottom, 0.5f)
        assertEquals(KeyboardGridBottomMargin.value, stripBounds.height, 0.5f)
    }

    @Test
    fun disabledCursorOmitsStripNode() {
        val sliderState = BottomLiftSliderState()
        rule.setContent {
            Box(Modifier.size(360.dp, 292.dp)) {
                BottomLiftSystemInsetCursorStrip(
                    heightDp = 48.dp,
                    cursorEnabled = false,
                    cursorLongPressSelectEnabled = true,
                    showSliderOverlay = true,
                    sliderState = sliderState,
                    iconColor = Color.Unspecified,
                    accentColor = Color.Unspecified,
                    onCursorMove = {},
                    onLongPressSelectTriggered = {},
                )
            }
        }
        rule.onAllNodesWithTag("bottom-lift-cursor", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun systemInsetCursorStripGuardRejectsAllExcludedStates() {
        assertTrue(
            shouldShowSystemInsetCursorStrip(
                bottomLiftCursor = true,
                navBarHeightDp = 24f,
                isFloatingMode = false,
                activeFloatingVoicePad = false,
                isCompact = false,
                voiceCollapsed = false,
                settingsPreviewEditor = false,
                showKeyboardResize = false,
                handwritingExpanded = false,
            ),
        )
        assertFalse(shouldShowSystemInsetCursorStrip(false, 24f, false, false, false, false, false, false, false))
        assertFalse(shouldShowSystemInsetCursorStrip(true, 0f, false, false, false, false, false, false, false))
        assertFalse(shouldShowSystemInsetCursorStrip(true, 24f, true, false, false, false, false, false, false))
        assertFalse(shouldShowSystemInsetCursorStrip(true, 24f, false, true, false, false, false, false, false))
        assertFalse(shouldShowSystemInsetCursorStrip(true, 24f, false, false, true, false, false, false, false))
        assertFalse(shouldShowSystemInsetCursorStrip(true, 24f, false, false, false, true, false, false, false))
        assertFalse(shouldShowSystemInsetCursorStrip(true, 24f, false, false, false, false, true, false, false))
        assertFalse(shouldShowSystemInsetCursorStrip(true, 24f, false, false, false, false, false, true, false))
        assertFalse(shouldShowSystemInsetCursorStrip(true, 24f, false, false, false, false, false, false, true))
    }

    @Test
    fun sliderTrackInsetMatchesActionButtonsState() {
        assertEquals(16.dp, com.kingzcheung.xime.ui.keyboard.bottomLiftSliderTrackInsetDp(showActionButtons = false))
        assertEquals(81.dp, com.kingzcheung.xime.ui.keyboard.bottomLiftSliderTrackInsetDp(showActionButtons = true))
    }
}
