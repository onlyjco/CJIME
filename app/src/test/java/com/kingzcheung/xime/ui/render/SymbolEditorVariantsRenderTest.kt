package com.kingzcheung.xime.ui.render

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.CornerVariant
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.QwertySwipeSymbols
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.settings.QwertySymbolEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 「按键符号」26 键页（用户 11-15）：页上三个开关切到哪种情形就编辑哪一套。设了 CYIME_RENDER_OUT 时另存截图。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w420dp-h1400dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SymbolEditorVariantsRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun shot(name: String) {
        val out = System.getenv("CYIME_RENDER_OUT") ?: return
        val bounds = rule.onNodeWithTag("settings-root").fetchSemanticsNode().boundsInRoot
        val root = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        rule.runOnIdle { root.draw(android.graphics.Canvas(bitmap)) }
        val crop = Bitmap.createBitmap(bitmap, bounds.left.toInt(), bounds.top.toInt(),
            bounds.width.toInt().coerceAtMost(bitmap.width - bounds.left.toInt()),
            bounds.height.toInt().coerceAtMost(bitmap.height - bounds.top.toInt()))
        File(out).mkdirs()
        File(out, "$name.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
        crop.recycle(); bitmap.recycle()
    }

    private fun waitForLabel(text: String) = rule.waitUntil(10_000) {
        rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() &&
            rule.onAllNodesWithTag("symbol-row-input").fetchSemanticsNodes().isNotEmpty() &&
            runCatching { rule.onNodeWithTag("symbol-row-input").assertIsEnabled() }.isSuccess
    }

    @Test fun switchesPickTheLayoutAndEditsStayInIt() {
        val app = rule.activity
        SettingsPreferences.getPrefsPublic(app).edit().clear().commit()
        KeysConfigHelper.loadConfig(app)
        rule.setContent {
            MaterialTheme {
                Surface(Modifier.requiredSize(400.dp, 1300.dp).testTag("settings-root")) { QwertySymbolEditor(onBack = {}) }
            }
        }
        waitForLabel("上下角标都显示")
        shot("symbol-editor-both")

        // 打开数字行：角标继续共用同一套，不切换或丢弃用户自定义角标。
        rule.onNodeWithTag("symbol-switch-number-row").performScrollTo().performClick()
        rule.waitUntil(10_000) { SettingsPreferences.isNumberRowEnabled(app) }
        assertTrue(SettingsPreferences.isNumberRowEnabled(app))
        waitForLabel("上下角标都显示")
        shot("symbol-editor-number-row-both")

        // 关掉下方角标：仍共用同一套符号表，仅更新显示说明并隐藏下角标。
        rule.onNodeWithTag("symbol-switch-down").performScrollTo().performClick()
        waitForLabel("仅显示上角标")
        shot("symbol-editor-number-row-up")

        // 只切了开关，没有往存储里写入多余覆盖。
        for (variant in CornerVariant.entries) assertEquals(emptyMap<String, String>(), QwertySwipeSymbols.load(app, false, variant))
    }
}
