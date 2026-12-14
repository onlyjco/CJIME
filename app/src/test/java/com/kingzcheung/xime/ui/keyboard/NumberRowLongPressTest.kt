package com.kingzcheung.xime.ui.keyboard

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.NumberRowAction
import com.kingzcheung.xime.settings.NumberRowBindings
import com.kingzcheung.xime.settings.NumberRowSlotConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 数字行自定义点按 / 长按动作与独立角标显示开关测试：
 * - 移除旧版分数长按菜单，未设长按动作时不弹分数、不误输入。
 * - 支持点按与长按自定义文本、按键功能、工具栏功能、启动应用。
 * - 默认角标不绘制，单键开启 showCornerHints 后才在键面显示该键角标。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w800dp-h800dp-mdpi")
class NumberRowLongPressTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val typed = mutableListOf<String>()
    private val keyActions = mutableListOf<String>()
    private val toolbarActions = mutableListOf<String>()
    private val launchedApps = mutableListOf<Pair<String, String>>()
    private val menus = mutableListOf<List<String>>()

    private fun show(slotConfigs: List<NumberRowSlotConfig> = emptyList()) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        AppFonts.initialize(app)
        KeysConfigHelper.loadConfig(app)
        com.kingzcheung.xime.ui.theme.KeyboardThemes.initFromConfig(app)
        rule.setContent {
            CompositionLocalProvider(
                LocalKeyboardInputPreferences provides KeyboardInputPreferences(
                    numberRow = true,
                    numberRowSlotConfigs = slotConfigs,
                ),
                LocalKeyboardInputActions provides KeyboardInputActions(
                    onLetterSwipeAction = { keyActions += it },
                    onToolbarAction = { toolbarActions += it },
                    onLaunchApp = { pkg, label -> launchedApps += pkg to label },
                ),
            ) {
                MaterialTheme {
                    Box(Modifier.requiredSize(360.dp, 60.dp)) {
                        NumberKeyRow(
                            keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "@"),
                            splitAt = -1, splitGap = 0.dp,
                            keyBackgroundColor = Color.White, keyTextColor = Color.Black,
                            shadowEnabled = false, shadowElevation = 0.dp, shadowShapeRadius = 0.dp,
                            onInput = { typed += it },
                            onKeyPressDown = null, onKeyRelease = null,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            onSwipeStateChange = { state, _ -> if (state.isLongPress && state.longPressItems.isNotEmpty()) menus += state.longPressItems },
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun `number row draws no corner symbols by default and shows only enabled slot corners`() {
        show(
            listOf(
                NumberRowSlotConfig(showCornerHints = false),
                NumberRowSlotConfig(upSymbol = "~", downSymbol = "_", showCornerHints = true),
            ),
        )
        assertEquals(0, rule.onAllNodesWithText("!", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(1, rule.onAllNodesWithText("~", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(1, rule.onAllNodesWithText("_", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun `unconfigured long press does not pop fractions and tap enters digit`() {
        show()
        rule.onNodeWithTag("number-row-key:2", useUnmergedTree = true).performTouchInput { longClick(durationMillis = 900L) }
        rule.waitForIdle()
        assertTrue("不应再弹出旧分数菜单：$menus", menus.isEmpty())
        assertEquals(listOf("3"), typed)
        typed.clear()

        rule.onNodeWithTag("number-row-key:2", useUnmergedTree = true).performTouchInput { down(center); advanceEventTime(60L); up() }
        rule.waitForIdle()
        assertEquals(listOf("3"), typed)
    }

    @Test fun `custom tap and long press execute key toolbar and launch app actions`() {
        val configs = listOf(
            NumberRowSlotConfig(
                tapAction = NumberRowBindings.encodeAction(NumberRowAction.KeyAction("paste")),
                longPressAction = NumberRowBindings.encodeAction(NumberRowAction.ToolbarAction("clipboard", "剪贴板")),
            ),
            NumberRowSlotConfig(
                tapAction = NumberRowBindings.encodeAction(NumberRowAction.LaunchApp("com.example.chat", "聊天")),
                longPressAction = NumberRowBindings.encodeAction(NumberRowAction.Text("你好")),
            ),
        )
        show(configs)

        rule.onNodeWithTag("number-row-key:0", useUnmergedTree = true).performTouchInput { down(center); advanceEventTime(60L); up() }
        rule.waitForIdle()
        assertEquals(listOf("paste"), keyActions)

        rule.onNodeWithTag("number-row-key:0", useUnmergedTree = true).performTouchInput { longClick(durationMillis = 900L) }
        rule.waitForIdle()
        assertEquals(listOf("clipboard"), toolbarActions)

        rule.onNodeWithTag("number-row-key:1", useUnmergedTree = true).performTouchInput { down(center); advanceEventTime(60L); up() }
        rule.waitForIdle()
        assertEquals(listOf("com.example.chat" to "聊天"), launchedApps)

        rule.onNodeWithTag("number-row-key:1", useUnmergedTree = true).performTouchInput { longClick(durationMillis = 900L) }
        rule.waitForIdle()
        assertEquals(listOf("你好"), typed)
    }

    @Test fun `shortcut action icon mapping covers all key and toolbar actions`() {
        for (actionId in com.kingzcheung.xime.settings.LetterSwipeBindings.actions.keys) {
            assertTrue(
                "按键快捷动作 $actionId 应有对应图标",
                ShortcutActionIcons.keyActionIcon(actionId) != null,
            )
        }
        for (button in com.kingzcheung.xime.keyboard.ToolbarButton.CUSTOMIZABLE) {
            assertTrue(
                "工具栏功能 ${button.id} 应有对应图标",
                ShortcutActionIcons.toolbarActionIcon(button.id) != null,
            )
        }
    }
}
