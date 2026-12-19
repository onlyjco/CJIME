package com.kingzcheung.xime.speech

import com.kingzcheung.xime.plugin.core.api.AsrPluginBackend
import com.kingzcheung.xime.plugin.core.api.AsrPluginListener
import com.kingzcheung.xime.plugin.core.model.PluginCapabilities
import com.kingzcheung.xime.settings.InputLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 语音插件适配：整段上传的插件失败时这段录音改用本地模型；只有插件自己的结果保留标点；语言交给声明了 any 的插件。 */
class PluginAsrBackendAdapterTest {

    private class FakePlugin(val error: String? = null, val text: String = "你好。") : AsrPluginBackend {
        var callback: AsrPluginListener? = null
        var startedWith: String? = null
        val received = ArrayList<Byte>()
        override val isRunning: Boolean = false
        override fun setListener(listener: AsrPluginListener) { callback = listener }
        override fun initialize(): Boolean = true
        override fun start(): Boolean { startedWith = ""; return true }
        override fun start(languageId: String): Boolean { startedWith = languageId; return true }
        override fun processAudioChunk(pcm: ByteArray) { received += pcm.toList() }
        override fun stop() { if (error != null) callback?.onError(error) else callback?.onFinal(text) }
        override fun cancel() {}
        override fun release() {}
    }

    private class FakeLocal(
        val text: String = "本地结果",
        override val resultKeepsPunctuation: Boolean = false,
        override var finishTimeoutMs: Long = 8000L,
    ) : AsrBackend {
        override val name = "本地"
        var bytes = 0
        private var onResult: ((String) -> Unit)? = null
        override fun setCallbacks(onResult: (String) -> Unit, onPartialResult: ((String) -> Unit)?,
                                  onStateChange: (RecognitionState) -> Unit, onError: (String) -> Unit) { this.onResult = onResult }
        override fun initialize(): Boolean = true
        override fun start(): Boolean = true
        override fun start(language: InputLanguage): Boolean = true
        override fun processAudioChunk(buffer: ByteArray) { bytes += buffer.size }
        override fun stop() { onResult?.invoke(text) }
        override fun cancel() {}
        override fun release() {}
        override fun isAvailable(): Boolean = true
    }

    private val batch = PluginCapabilities.SpeechCapabilities(inputMode = "batch", supportsPartialResults = false,
        keepsPunctuation = true, anyLanguage = true)

    private class Sink {
        val results = ArrayList<String>()
        val errors = ArrayList<String>()
        val states = ArrayList<RecognitionState>()
        val notices = ArrayList<String>()
        fun bind(backend: AsrBackend) = backend.setCallbacks(onResult = { results += it }, onPartialResult = null,
            onStateChange = { states += it }, onError = { errors += it })
    }

    @Test
    fun `插件结果保留标点，收尾等 30 秒`() {
        val sink = Sink()
        val adapter = PluginAsrBackendAdapter("在线语音", FakePlugin(), batch, onNotice = { sink.notices += it })
        sink.bind(adapter)
        assertTrue(adapter.start(InputLanguage.ENGLISH))
        adapter.processAudioChunk(ByteArray(320))
        adapter.stop()
        assertEquals(listOf("你好。"), sink.results)
        assertTrue(adapter.resultKeepsPunctuation)
        assertEquals(30_000L, adapter.finishTimeoutMs)
        assertTrue(sink.notices.isEmpty())
    }

    @Test
    fun `整段上传失败时这段录音改用本地模型并提示`() {
        val sink = Sink()
        val local = FakeLocal()
        val adapter = PluginAsrBackendAdapter("在线语音", FakePlugin(error = "密钥不对或没有权限（401）"), batch,
            localFallback = { local }, onNotice = { sink.notices += it })
        sink.bind(adapter)
        adapter.start(InputLanguage.CHINESE)
        adapter.processAudioChunk(ByteArray(6400))
        adapter.stop()
        assertEquals(listOf("本地结果"), sink.results)
        assertEquals(6400, local.bytes)
        assertFalse("本地补识别的那段没有服务端标点", adapter.resultKeepsPunctuation)
        assertTrue(sink.errors.isEmpty())
        assertTrue(sink.notices.single().contains("401"))
    }

    @Test
    fun `本地也不可用时报错`() {
        val sink = Sink()
        val adapter = PluginAsrBackendAdapter("在线语音", FakePlugin(error = "连不上接口"), batch)
        sink.bind(adapter)
        adapter.start(InputLanguage.CHINESE)
        adapter.processAudioChunk(ByteArray(320))
        adapter.stop()
        assertTrue(sink.results.isEmpty())
        assertTrue(sink.errors.single().contains("连不上接口"))
        assertEquals(RecognitionState.ERROR, sink.states.last())
    }

    @Test
    fun `流式插件同步收尾失败改用本地兜底，未声明 languages any 仍只认中文`() {
        val sink = Sink()
        val local = FakeLocal()
        val plugin = FakePlugin(error = "还没连上豆包就结束了")
        val adapter = PluginAsrBackendAdapter("豆包语音", plugin, localFallback = { local },
            onNotice = { sink.notices += it })
        sink.bind(adapter)
        adapter.start(InputLanguage.CHINESE)
        assertEquals("", plugin.startedWith)
        adapter.processAudioChunk(ByteArray(320))
        adapter.stop()
        assertEquals(listOf("本地结果"), sink.results)
        assertEquals(320, local.bytes)
        assertTrue(sink.errors.isEmpty())
        assertTrue(sink.notices.single().contains("还没连上豆包就结束了"))
        assertFalse(adapter.resultKeepsPunctuation)
        assertTrue(runCatching { adapter.start(InputLanguage.ENGLISH) }.isFailure)
    }

    @Test
    fun `流式插件异步收尾断连时改用本地兜底并屏蔽后续 ERROR 状态`() {
        val sink = Sink()
        val local = FakeLocal(text = "本地补认结果")
        val streamingPlugin = object : AsrPluginBackend {
            var callback: AsrPluginListener? = null
            override val isRunning: Boolean = false
            override fun setListener(listener: AsrPluginListener) { callback = listener }
            override fun initialize(): Boolean = true
            override fun start(): Boolean = true
            override fun start(languageId: String): Boolean = true
            override fun processAudioChunk(pcm: ByteArray) {}
            override fun stop() { /* 非阻塞返回，等待异步回调 */ }
            override fun cancel() {}
            override fun release() {}
        }
        val streamingCaps = PluginCapabilities.SpeechCapabilities(
            inputMode = "streaming",
            supportsPartialResults = true,
            keepsPunctuation = true,
            anyLanguage = true,
        )
        val adapter = PluginAsrBackendAdapter(
            "豆包语音",
            streamingPlugin,
            streamingCaps,
            localFallback = { local },
            onNotice = { sink.notices += it },
        )
        sink.bind(adapter)
        assertTrue(adapter.start(InputLanguage.CHINESE))
        adapter.processAudioChunk(ByteArray(6400))
        adapter.stop()
        // 模拟豆包 WS 在收尾阶段被动断开：先 emitError 再 emitState(ERROR)
        streamingPlugin.callback?.onError("豆包没有返回识别结果")
        streamingPlugin.callback?.onStateChanged(com.kingzcheung.xime.plugin.core.api.AsrPluginState.ERROR)

        assertEquals(listOf("本地补认结果"), sink.results)
        assertEquals(6400, local.bytes)
        assertTrue(sink.errors.isEmpty())
        assertEquals(RecognitionState.IDLE, sink.states.last())
        assertFalse(adapter.resultKeepsPunctuation)
        assertTrue(sink.notices.single().contains("豆包没有返回识别结果"))
    }

    @Test
    fun `流式插件录音中途未到收尾阶段报错时直接上报错误`() {
        val sink = Sink()
        val local = FakeLocal()
        val streamingPlugin = FakePlugin()
        val adapter = PluginAsrBackendAdapter("豆包语音", streamingPlugin, localFallback = { local })
        sink.bind(adapter)
        adapter.start(InputLanguage.CHINESE)
        adapter.processAudioChunk(ByteArray(320))
        streamingPlugin.callback?.onError("豆包连接断了")
        assertEquals(listOf("豆包连接断了"), sink.errors)
        assertEquals(0, local.bytes)
    }

    @Test
    fun `插件报错且本地兜底也为空静音时静默结束不弹误报提示`() {
        val sink = Sink()
        val local = FakeLocal(text = "   ")
        val plugin = FakePlugin(error = "音频太短或未检测到语音")
        val adapter = PluginAsrBackendAdapter("豆包语音", plugin, localFallback = { local },
            onNotice = { sink.notices += it })
        sink.bind(adapter)
        adapter.start(InputLanguage.CHINESE)
        adapter.processAudioChunk(ByteArray(320))
        adapter.stop()
        assertTrue(sink.results.isEmpty())
        assertTrue(sink.errors.isEmpty())
        assertTrue(sink.notices.isEmpty())
        assertEquals(RecognitionState.IDLE, sink.states.last())
    }

    @Test
    fun `包含有效人声时插件报错且本地也未出字必须透传真实错误`() {
        val sink = Sink()
        val local = FakeLocal(text = "   ")
        val plugin = FakePlugin(error = "401 密钥无效")
        val adapter = PluginAsrBackendAdapter("豆包语音", plugin, localFallback = { local },
            onNotice = { sink.notices += it })
        sink.bind(adapter)
        adapter.start(InputLanguage.CHINESE)
        // 构造 400ms 16kHz 16-bit PCM 有效人声波形（振幅 4000）
        val voicedPcm = ByteArray(16_000 * 2 * 400 / 1000)
        var i = 0
        while (i + 1 < voicedPcm.size) {
            val sample = if ((i / 2) % 32 < 16) 4000 else -4000
            voicedPcm[i] = (sample and 0xFF).toByte()
            voicedPcm[i + 1] = ((sample shr 8) and 0xFF).toByte()
            i += 2
        }
        assertTrue(hasMeaningfulSpeechAudio(voicedPcm))
        assertFalse(hasMeaningfulSpeechAudio(ByteArray(voicedPcm.size)))
        adapter.processAudioChunk(voicedPcm)
        adapter.stop()
        assertTrue(sink.results.isEmpty())
        assertTrue(sink.errors.single().contains("401 密钥无效"))
        assertEquals(RecognitionState.ERROR, sink.states.last())
    }

    @Test
    fun `声明 languages any 的插件收到录音语言`() {
        val plugin = FakePlugin()
        val adapter = PluginAsrBackendAdapter("在线语音", plugin, batch)
        Sink().bind(adapter)
        adapter.start(InputLanguage.CANTONESE)
        assertEquals("yue", plugin.startedWith)
    }

    @Test
    fun `声明 languages any 与 keepsPunctuation 的流式插件支持多语种续录且预览保留标点`() {
        val streamingCaps = PluginCapabilities.SpeechCapabilities(
            inputMode = "streaming",
            supportsPartialResults = true,
            keepsPunctuation = true,
            anyLanguage = true,
        )
        val adapter = PluginAsrBackendAdapter("豆包语音", FakePlugin(), streamingCaps)
        assertTrue(adapter.canContinueIn(InputLanguage.CHINESE))
        assertTrue(adapter.canContinueIn(InputLanguage.ENGLISH))
        assertFalse(adapter.canContinueIn(InputLanguage.UNSPECIFIED))
        assertTrue(adapter.partialKeepsPunctuation)

        val defaultAdapter = PluginAsrBackendAdapter("旧插件", FakePlugin())
        assertFalse(defaultAdapter.canContinueIn(InputLanguage.CHINESE))
        assertFalse(defaultAdapter.canContinueIn(InputLanguage.ENGLISH))
        assertFalse(defaultAdapter.partialKeepsPunctuation)
    }

    @Test
    fun `插件失败兜底到本地整句标点模型时保留标点标记`() {
        val sink = Sink()
        val local = FakeLocal(text = "你好，世界。", resultKeepsPunctuation = true)
        val plugin = FakePlugin(error = "网络断开")
        val adapter = PluginAsrBackendAdapter("豆包语音", plugin, batch, localFallback = { local },
            onNotice = { sink.notices += it })
        sink.bind(adapter)
        assertTrue(adapter.start(InputLanguage.CHINESE))
        adapter.processAudioChunk(ByteArray(3200))
        adapter.stop()

        assertEquals(listOf("你好，世界。"), sink.results)
        assertTrue(adapter.resultKeepsPunctuation)
    }

    @Test
    fun `流式插件异步兜底期间开启新会话时旧结果不得串入新会话`() {
        val enteredFallback = java.util.concurrent.CountDownLatch(1)
        val releaseFallback = java.util.concurrent.CountDownLatch(1)
        val sink1 = Sink()
        val sink2 = Sink()
        val local = FakeLocal(text = "旧会话补认。", resultKeepsPunctuation = true)
        val streamingCaps = PluginCapabilities.SpeechCapabilities(
            inputMode = "streaming",
            supportsPartialResults = true,
            keepsPunctuation = true,
            anyLanguage = true,
        )
        val streamingPlugin = object : AsrPluginBackend {
            var callback: AsrPluginListener? = null
            override val isRunning: Boolean = false
            override fun setListener(listener: AsrPluginListener) { callback = listener }
            override fun initialize(): Boolean = true
            override fun start(): Boolean = true
            override fun start(languageId: String): Boolean = true
            override fun processAudioChunk(pcm: ByteArray) {}
            override fun stop() { /* 非阻塞返回，等待异步回调 */ }
            override fun cancel() {}
            override fun release() {}
        }
        val adapter = PluginAsrBackendAdapter(
            "豆包语音",
            streamingPlugin,
            streamingCaps,
            localFallback = {
                enteredFallback.countDown()
                releaseFallback.await(3, java.util.concurrent.TimeUnit.SECONDS)
                local
            },
            onNotice = { sink1.notices += it },
        )
        sink1.bind(adapter)
        assertTrue(adapter.start(InputLanguage.CHINESE))
        adapter.processAudioChunk(ByteArray(3200))
        adapter.stop()

        val worker = Thread {
            streamingPlugin.callback?.onError("异步断连")
        }.apply { start() }
        assertTrue(enteredFallback.await(3, java.util.concurrent.TimeUnit.SECONDS))

        sink2.bind(adapter)
        assertTrue(adapter.start(InputLanguage.ENGLISH))
        releaseFallback.countDown()
        worker.join(3000)

        assertTrue(sink1.results.isEmpty())
        assertTrue(sink2.results.isEmpty())
        assertTrue(sink1.notices.isEmpty())
        assertFalse(adapter.resultKeepsPunctuation)
    }

    @Test fun `local fallback extends deadline budget for whole-sentence decoding`() {
        val budgets = ArrayList<Long>()
        val local = FakeLocal(text = "补认完成。", resultKeepsPunctuation = true, finishTimeoutMs = 33_000L)
        val adapter = PluginAsrBackendAdapter(
            "插件",
            FakePlugin(error = "网络超时"),
            batch,
            localFallback = { local },
            onFallbackStarted = { budgets += it },
        )
        val sink = Sink().also { it.bind(adapter) }
        assertTrue(adapter.start(InputLanguage.CHINESE))
        adapter.processAudioChunk(ByteArray(3200))
        adapter.stop()
        assertEquals(listOf("补认完成。"), sink.results)
        assertEquals(33_500L, budgets.last())
    }
}
