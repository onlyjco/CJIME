package com.kingzcheung.xime.ui.keyboard

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.QwertySwipeSymbols
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 逗号键自定义下滑分词符 '：在中文全拼、14 键、双拼下均正常送出分词键 '。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w800dp-h1280dp-xhdpi")
class CommaSplitSwipeTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val keys = mutableListOf<String>()

    private fun show(schema: String, prefs: KeyboardInputPreferences = KeyboardInputPreferences()) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        QwertySwipeSymbols.saveBottomPunctuation(app, english = false, mapOf("down.${QwertySwipeSymbols.COMMA_KEY}" to "'"))
        KeysConfigHelper.loadConfig(app)
        KeysConfigHelper.setActiveKeyboardSchema(schema)
        com.kingzcheung.xime.ui.theme.KeyboardThemes.initFromConfig(app)
        AppFonts.initialize(app)
        val vm = KeyboardViewModel(app)
        val onKeyPress: (String) -> Unit = { keys += it }
        rule.setContent {
            CompositionLocalProvider(LocalKeyboardExplicitWidth provides true, LocalKeyboardInputPreferences provides prefs) {
                MaterialTheme {
                    Box(Modifier.requiredSize(800.dp, 320.dp)) {
                        KeyboardLayout(onKeyPress, vm, KeyboardCallbacks(onKeyPress = { _, _ -> }, onCandidateSelect = {},
                            onCommitText = { keys += "commit:$it" }),
                            KeyboardUiState(currentSchemaId = schema), false, Modifier.requiredSize(800.dp, 320.dp))
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun swipeDownOnComma(down: Boolean = true) {
        val c = rule.onNode(androidx.compose.ui.test.hasTestTag("qwerty-punctuation-key"), true)
            .fetchSemanticsNode().boundsInRoot.center
        val to = Offset(c.x, c.y + (if (down) 70f else -70f) * rule.density.density)
        rule.onRoot().performTouchInput {
            down(c)
            for (step in 1..10) moveTo(c + (to - c) * (step / 10f))
            up()
        }
        rule.waitForIdle()
    }

    @Test fun fullPinyinCustomCommaDownSplit() {
        show("rime_ice")
        swipeDownOnComma()
        assertEquals(listOf("'"), keys)
    }

    @Test fun fullPinyinLongPressCornersCustomCommaDownSplit() {
        show("rime_ice", KeyboardInputPreferences(symbolInputMode = SymbolInputMode.LONG_PRESS))
        swipeDownOnComma()
        assertEquals(listOf("'"), keys)
    }

    @Test fun doublePinyinCustomCommaDownSplit() {
        show("double_pinyin_flypy")
        swipeDownOnComma()
        assertEquals(listOf("'"), keys)
    }

    @Test fun fourteenKeyCustomCommaDownSplit() {
        show("pinyin_14jian")
        swipeDownOnComma()
        assertEquals(listOf("'"), keys)
    }
}
