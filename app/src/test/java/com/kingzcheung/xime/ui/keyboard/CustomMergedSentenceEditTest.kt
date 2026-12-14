package com.kingzcheung.xime.ui.keyboard

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.CustomKeyboardLayout
import com.kingzcheung.xime.settings.CustomKeyboardLayouts
import com.kingzcheung.xime.settings.DoublePinyinScheme
import com.kingzcheung.xime.settings.EngineProfile
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputLayout
import com.kingzcheung.xime.settings.InputProfile
import com.kingzcheung.xime.settings.InputProfiles
import com.kingzcheung.xime.settings.InputScheme
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.LayoutKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * 12-07 群友（自建均匀十八键 + 自然码）：长按候选不能局部修改，开关开着也没用。自建双字母合并键布局的键点按只送
 * 一个小写字母（we 送 w），和乱序十七一样能拖选改局部；改的时候按的键原样接到编码后面。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class CustomMergedSentenceEditTest {
    @Test fun customEighteenKeyLayoutGetsDragEditForPinyinAndDoublePinyin() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        val board = listOf("w", "r", "y", "o", "a", "d", "j", "c")
            .fold(CustomKeyboardLayout.fresh()) { layout, key -> layout.merge(key) }
        assertEquals(18, board.typingRows().flatten().size)
        val rows = board.rows.joinToString("/") { it.joinToString(",") }
        File(app.filesDir, "custom-keyboard-layouts.json")
            .writeText("""[{"id":"${board.id}","name":"均匀十八键","rows":"$rows"}]""")
        val layout = CustomKeyboardLayouts.load(app).single { it.id == board.id }
        val keys = InputProfiles.customLayout(layout)
        assertEquals(LayoutKind.MERGED, keys.kind)
        assertTrue(KeysConfigHelper.tapsSingleLetters(layout.id))

        val pinyin = InputProfile(InputLanguage.CHINESE, InputScheme.PINYIN, keys, EngineProfile.Rime(layout.id))
        assertTrue("自建十八键全拼", usesSentenceDragEdit(pinyin))
        val natural = DoublePinyinScheme.layoutVariantId("double_pinyin_ziranma", layout.id)
        val double = InputProfile(InputLanguage.CHINESE, InputScheme.DOUBLE_PINYIN, keys, EngineProfile.Rime(natural))
        assertTrue("自建十八键双拼", usesSentenceDragEdit(double))
        assertFalse("五笔不开", usesSentenceDragEdit(double.copy(scheme = InputScheme.WUBI)))

        // 自建合并键按统一大写歧义协议走完整键组回调：点按 we 发送 "we" -> 局部改词转为 "W"，精确滑选 "e" 保持 "e"，单字母 "q" 保持 "q"。
        val cap = com.kingzcheung.xime.settings.InputEncodingResolver.resolve(pinyin, layout.id)
        assertEquals("W", sentenceEditKey("we", cap))
        assertEquals("e", sentenceEditKey("e", cap))
        assertEquals("q", sentenceEditKey("q", cap))
        assertEquals("W", sentenceEditKey("we", com.kingzcheung.xime.settings.InputEncodingResolver.resolve(double, natural)))

        // 14 键走同一套协议；未加载的自建布局保守判 OPAQUE，绝不误放行局部改词。
        assertFalse(KeysConfigHelper.tapsSingleLetters("qwerty_14"))
        assertTrue(usesSentenceDragEdit(pinyin.copy(layout = InputLayout.MERGED14)))
        val missingId = "custom_pinyin_" + "0".repeat(32)
        assertFalse(KeysConfigHelper.tapsSingleLetters(missingId))
        val missingProfile = InputProfile(
            InputLanguage.CHINESE,
            InputScheme.PINYIN,
            InputLayout(missingId, "缺失布局", LayoutKind.MERGED),
            EngineProfile.Rime(missingId),
        )
        assertFalse(usesSentenceDragEdit(missingProfile))
    }
}
