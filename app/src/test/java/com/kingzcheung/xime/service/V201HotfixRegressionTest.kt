package com.kingzcheung.xime.service

import androidx.compose.ui.graphics.Color
import com.kingzcheung.xime.plugin.core.api.AsrPluginBackend
import com.kingzcheung.xime.plugin.core.api.AsrPluginListener
import com.kingzcheung.xime.plugin.core.api.AsrPluginState
import com.kingzcheung.xime.plugin.core.model.PluginCapabilities
import com.kingzcheung.xime.keyboard.GestureAction
import com.kingzcheung.xime.settings.FrostedGlassConfig
import com.kingzcheung.xime.settings.GestureDef
import com.kingzcheung.xime.settings.KeyGestureConfig
import com.kingzcheung.xime.settings.XimeIndexParser
import com.kingzcheung.xime.settings.XimeIndexSource
import com.kingzcheung.xime.settings.ZhuyinSwipeSymbols
import com.kingzcheung.xime.speech.AsrBackend
import com.kingzcheung.xime.speech.PluginAsrBackendAdapter
import com.kingzcheung.xime.speech.RecognitionState
import com.kingzcheung.xime.ui.keyboard.resolveFrostedTextSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V201HotfixRegressionTest {

    @Test
    fun zhuyinSwipeSymbolsSupportsOverrideClearAndDefaultFallback() {
        val defaultCfg = KeyGestureConfig(
            swipeUp = GestureDef(label = "1", value = "1", action = GestureAction.COMMIT),
        )
        // 未覆盖时保留预设
        val unchanged = ZhuyinSwipeSymbols.apply("ㄅ", defaultCfg, emptyMap())
        assertEquals("1", unchanged?.swipeUp?.value)
        assertNull(unchanged?.swipeDown)

        // 覆盖上滑和下滑
        val customized = ZhuyinSwipeSymbols.apply("ㄅ", defaultCfg, mapOf("up.ㄅ" to "!", "down.ㄅ" to "@"))
        assertEquals("!", customized?.swipeUp?.value)
        assertEquals("@", customized?.swipeDown?.value)

        // 显式清空覆盖应生成 NONE，不回落默认值
        val cleared = ZhuyinSwipeSymbols.apply("ㄅ", defaultCfg, mapOf("up.ㄅ" to ""))
        assertEquals(GestureAction.NONE, cleared?.swipeUp?.action)
    }

    @Test
    fun pluginCompatibilityAndUnsupportedTranscribeFilter() {
        assertTrue("com.cyletix.cyime.plugin.transcribe" in XimeIndexSource.RETIRED_PLUGIN_IDS)
        assertFalse(XimeIndexParser.isCompatible("1.15.105", ">=1.16.12"))
        assertTrue(XimeIndexParser.isCompatible("V2.0", ">=1.16.12"))
        assertFalse(XimeIndexParser.isCompatible("V1.15.105", ">=1.16.12"))
    }

    @Test
    fun frostedTextHaloDisabledWhenUserTurnsOffOrCustomBackgroundActive() {
        val thinGlass = FrostedGlassConfig.defaults(isDark = false, enabled = true)
        val enabledSurface = resolveFrostedTextSurface(
            background = Color(0xFFE8E8EA),
            text = Color(0xFF0000CC),
            selectedText = Color(0xFF0000CC),
            accent = Color(0xFF0000CC),
            config = thinGlass,
            keyBackground = Color.White,
            softBackingAvailable = true,
        )
        assertNotNull(enabledSurface.halo)

        val disabledByConfig = resolveFrostedTextSurface(
            background = Color(0xFFE8E8EA),
            text = Color(0xFF0000CC),
            selectedText = Color(0xFF0000CC),
            accent = Color(0xFF0000CC),
            config = thinGlass.copy(textHaloEnabled = false),
            keyBackground = Color.White,
            softBackingAvailable = true,
        )
        assertNull(disabledByConfig.halo)
        assertNull(disabledByConfig.shadow)

        val disabledByWallpaper = resolveFrostedTextSurface(
            background = Color(0xFFE8E8EA),
            text = Color(0xFF0000CC),
            selectedText = Color(0xFF0000CC),
            accent = Color(0xFF0000CC),
            config = thinGlass,
            keyBackground = Color.White,
            softBackingAvailable = true,
            allowTextHalo = false,
        )
        assertNull(disabledByWallpaper.halo)
        assertNull(disabledByWallpaper.shadow)
    }

    @Test
    fun streamingPluginMidSessionDnsFailureFallsBackToLocalOnStop() {
        var pluginListener: AsrPluginListener? = null
        val failingDoubao = object : AsrPluginBackend {
            override val isRunning: Boolean = false
            override fun setListener(listener: AsrPluginListener) { pluginListener = listener }
            override fun initialize(): Boolean = true
            override fun start(): Boolean {
                // 模拟断网时流式插件刚启动即异步 DNS 失败
                pluginListener?.onError("Unable to resolve host \"frontier-audio-ime-ws.doubao.com\"")
                pluginListener?.onStateChanged(AsrPluginState.ERROR)
                return true
            }
            override fun processAudioChunk(pcmData: ByteArray) {}
            override fun stop() {}
            override fun cancel() {}
            override fun release() {}
        }
        val fakeLocal = object : AsrBackend {
            override val name = "本地离线"
            private var onRes: ((String) -> Unit)? = null
            override fun setCallbacks(
                onResult: (String) -> Unit,
                onPartialResult: ((String) -> Unit)?,
                onStateChange: (RecognitionState) -> Unit,
                onError: (String) -> Unit,
            ) { onRes = onResult }
            override fun initialize(): Boolean = true
            override fun start(): Boolean = true
            override fun processAudioChunk(buffer: ByteArray) {}
            override fun stop() { onRes?.invoke("离线兜底成功") }
            override fun cancel() {}
            override fun release() {}
            override fun isAvailable(): Boolean = true
        }

        val errors = mutableListOf<String>()
        val results = mutableListOf<String>()
        val notices = mutableListOf<String>()
        val adapter = PluginAsrBackendAdapter(
            pluginName = "豆包语音",
            pluginBackend = failingDoubao,
            capabilities = PluginCapabilities.SpeechCapabilities(),
            localFallback = { fakeLocal },
            hasLocalFallback = { true },
            onNotice = { notices += it },
        )
        adapter.setCallbacks(
            onResult = { results += it },
            onPartialResult = null,
            onStateChange = {},
            onError = { errors += it },
        )

        assertTrue(adapter.start())
        // 断网报错期间不应提前抛错中断录音
        assertTrue(errors.isEmpty())
        adapter.processAudioChunk(ByteArray(3200) { 12 })
        adapter.stop()

        assertTrue(errors.isEmpty())
        assertEquals(listOf("离线兜底成功"), results)
        assertTrue(notices.any { "已改用本地模型" in it })
    }

    @Test
    fun zhuyinPreeditNeverLeaksRawAsciiCodesAndEnablesNeuralRerank() {
        // 已由 Rime 转换好的注音与分隔空格原样保留（分隔空格不得变成第一声 ˉ）
        assertEquals("ㄋㄧˇ ㄏㄠˇ", ZhuyinKeys.formatPreedit("ㄋㄧˇ ㄏㄠˇ"))
        // 纯未转换大千 ASCII 键码与第一声空格全部转为注音符号
        assertEquals("ㄋㄧˇㄏㄠˇ", ZhuyinKeys.formatPreedit("su3cl3"))
        assertEquals("ㄓㄨㄥˉ ㄋㄧˇ", ZhuyinKeys.formatPreedit("5j/ 'su3"))
        // 半段已转换 + 半段因长句截断裸露的尾段字母：已转段分隔空格不变，未转尾段转注音
        assertEquals("你好 ㄋㄧˇㄏㄠˇ", ZhuyinKeys.formatPreedit("你好 su3cl3"))
        assertEquals("ㄋㄧˇ ㄏㄠˇ", ZhuyinKeys.formatPreedit("ㄋㄧˇ cl3"))
        assertEquals("ㄅㄆˉ", ZhuyinKeys.formatPreedit("1q "))
        // editablePreeditText 仅在非 ASCII 态兜底注音，英文态不动
        assertEquals("ㄋㄧˇㄏㄠˇ", com.kingzcheung.xime.rime.editablePreeditText("su3cl3", "cyime_zhuyin", isAscii = false))
        assertEquals("su3cl3", com.kingzcheung.xime.rime.editablePreeditText("su3cl3", "cyime_zhuyin", isAscii = true))
        // 停顿整句重排输入校验
        assertTrue(ZhuyinKeys.isPauseRefinableInput("5j/ su3cl3"))
        assertFalse(ZhuyinKeys.isPauseRefinableInput("ABC"))
        // cyime_zhuyin.schema.yaml 已接入 t9_rerank 树注意力长句重排
        val schema = java.io.File("src/main/assets/rime_chinese/cyime_zhuyin.schema.yaml").readText()
        assertTrue(schema.contains("  sentence_model: t9_rerank\n"))
        assertTrue(schema.contains("  model_sentences_on_pause: true\n"))
    }
}
