package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.clipboard.ClipboardItem
import com.kingzcheung.xime.keyboard.KeyboardPage
import com.kingzcheung.xime.keyboard.MainType
import com.kingzcheung.xime.keyboard.OverlayRoute
import com.kingzcheung.xime.keyboard.ToolbarAction
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.keyboard.ToolbarButtonItem
import com.kingzcheung.xime.ui.menubar.ClipboardBoardView
import com.kingzcheung.xime.ui.theme.LocalKeyboardPalette
import com.kingzcheung.xime.ui.theme.PureBlackTheme
import com.kingzcheung.xime.ui.theme.resolveKeyboardPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w400dp-h800dp-xxhdpi")
class ClipboardPanelExpandGestureTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test fun naturalDiagonalThumbArcOnToolbarExpandsPanel() {
        var expandedFlag = false
        var panelRef: ClipboardPanelExpansion? = null
        val clipboardPage = KeyboardPage.Overlay(OverlayRoute.Clipboard(0), emptyList(), KeyboardPage.Main(MainType.FULL))
        rule.setContent {
            val panel = rememberClipboardPanelExpansion(
                enabled = true,
                sessionId = 1L,
                bounds = ClipboardPanelBounds(280, 640),
                expanded = expandedFlag,
                onExpandedChange = { expandedFlag = it },
            )
            panelRef = panel
            val palette = resolveKeyboardPalette(PureBlackTheme.ID, false)
            val effectiveH = panel?.settledOrExpandedHeight ?: 280
            val actions = remember {
                listOf(
                    ToolbarAction(ToolbarButtonItem.Builtin(ToolbarButton.CLIPBOARD), active = true, onClick = {}, onToolbarLongClick = {}),
                    ToolbarAction(ToolbarButtonItem.Builtin(ToolbarButton.EMOJI), onClick = {}),
                    ToolbarAction(ToolbarButtonItem.Builtin(ToolbarButton.SYMBOL), onClick = {}),
                    ToolbarAction(ToolbarButtonItem.Builtin(ToolbarButton.SETTINGS), onClick = {}),
                )
            }
            val zeroAbove = remember { mutableIntStateOf(0) }
            CompositionLocalProvider(
                LocalClipboardPanelExpansion provides panel,
                LocalKeyboardPalette provides palette,
            ) {
                MaterialTheme(colorScheme = lightColorScheme()) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxWidth().height(effectiveH.dp).align(Alignment.BottomCenter)) {
                            FloatingKeyboardContainer(
                                isFloatingMode = false,
                                scaleFactor = 1f,
                                offsetX = 0,
                                offsetY = 0,
                                contentHeightDp = effectiveH,
                                backgroundColor = Color.White,
                                dragIndicatorColor = Color.Gray,
                                onDrag = { _, _ -> },
                                onDragEnd = {},
                            ) {
                                Box(Modifier.fillMaxSize()) {
                                    Column(Modifier.fillMaxSize()) {
                                        ScaledCandidateBar(1.05f) {
                                            CandidateBar(
                                                state = CandidateBarState.Idle,
                                                page = clipboardPage,
                                                toolbarActions = actions,
                                                visuals = CandidateBarVisuals(
                                                    backgroundColor = Color.White,
                                                    textColor = Color.Black,
                                                    dividerColor = Color.LightGray,
                                                    accentColor = Color.Blue,
                                                    selectedTextColor = Color.White,
                                                    isDarkTheme = false,
                                                ),
                                                callbacks = CandidateBarCallbacks(
                                                    onCandidateSelect = {},
                                                    onBack = {},
                                                    onLogoClick = {},
                                                    onHideKeyboard = {},
                                                ),
                                                modifier = Modifier.clipboardPanelExpandGesture().testTag("real-bar"),
                                            )
                                        }
                                    }
                                    KeyboardPanelReveal(
                                        visible = true,
                                        modifier = Modifier.fillMaxSize().belowCandidateBar(zeroAbove, candidateBarHeightDp(1.05f).dp),
                                        revealState = rememberKeyboardPanelRevealState(true, instant = true),
                                    ) {
                                        ClipboardBoardView(
                                            textItems = listOf(ClipboardItem(1, "hello", timestamp = 100)),
                                            images = emptyList(),
                                            initialImages = false,
                                            expanded = expandedFlag,
                                            pins = emptySet(),
                                            photoAccess = false,
                                            failure = null,
                                            onBack = {}, onQuickSend = {}, onSelectText = {}, onSelectImage = {},
                                            onSplit = { _, _ -> }, onAddQuick = {}, onPinsChange = {}, onRemove = {},
                                            onPhotoAccess = {}, onPick = {}, onSystemPaste = {}, onShare = { _, _ -> },
                                            onPullRemote = null,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        assertEquals(280f, panelRef!!.height, 0.1f)

        // 自然拇指弧线：前期横向略偏（30px），随后竖直上拉 240px；应顺利激活展开而非被提前中止。
        rule.onAllNodesWithTag("toolbar-slot")[1].performTouchInput {
            down(center)
            var x = centerX
            var y = centerY
            repeat(15) {
                x += 2f
                y -= 1.8f
                moveTo(Offset(x, y), delayMillis = 8L)
            }
            repeat(80) {
                y -= 3f
                moveTo(Offset(x, y), delayMillis = 8L)
            }
            up()
        }
        rule.waitForIdle()
        assertTrue("Expected natural diagonal thumb drag to expand panel, actual=${panelRef!!.height}", panelRef!!.height > 340f)
    }

    @Test fun visualDropDpDoesNotJumpBeforeHostContainerResizes() {
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        val panel = ClipboardPanelExpansion(ClipboardPanelBounds(280, 640), scope) {}
        panel.measuredHostHeightDp = 280f
        panel.beginDrag(600f)
        panel.dragTo(590f)
        assertEquals(640, panel.settledOrExpandedHeight)
        // Android 容器尚未完成 requestLayout 时，visualDropDp 必须保持 0，不能把工具栏推到屏外。
        assertEquals(0f, panel.visualDropDp, 0.01f)
        // 下一帧容器布局到 640dp 后，visualDropDp 精确补足差额 640 - 290 = 350dp。
        panel.measuredHostHeightDp = 640f
        assertEquals(350f, panel.visualDropDp, 0.01f)
        panel.dispose()
    }
}
