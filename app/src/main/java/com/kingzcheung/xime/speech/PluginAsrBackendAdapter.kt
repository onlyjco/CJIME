package com.kingzcheung.xime.speech

import com.kingzcheung.xime.plugin.core.api.AsrPluginBackend
import com.kingzcheung.xime.plugin.core.api.AsrPluginListener
import com.kingzcheung.xime.plugin.core.api.AsrPluginState
import com.kingzcheung.xime.plugin.core.model.PluginCapabilities
import com.kingzcheung.xime.settings.InputLanguage
import java.io.ByteArrayOutputStream

/**
 * 语音插件 → 宿主语音后端。按插件的能力声明（manifest capabilities.speech）多做三件事：
 * - `languages: any`：录音语言（zh/en/ja）交给插件，不再只限中文；
 * - `keepsPunctuation: true`：插件给的最终结果自带标点（跟随「自动加标点」和逐项开关）；
 * - 收尾阶段（含 `batch` 整段上传与 `streaming` 流式收尾）插件报错或未返回结果时，把这段录音交给本地模型
 *   补识别，并用 [onNotice] 在键盘上说明；本地也不可用时才报错。
 */
class PluginAsrBackendAdapter(
    private val pluginName: String,
    private val pluginBackend: AsrPluginBackend,
    private val capabilities: PluginCapabilities.SpeechCapabilities = PluginCapabilities.SpeechCapabilities(),
    private val localFallback: () -> AsrBackend? = { null },
    private val onNotice: (String) -> Unit = {},
) : AsrBackend {

    override val name: String = pluginName

    override val finishTimeoutMs: Long
        get() = if (capabilities.isBatch) BATCH_FINISH_TIMEOUT_MS else super.finishTimeoutMs

    /** 只有插件自己的结果带标点；本地模型补识别的那段没有。 */
    @Volatile private var keepsPunctuation = false
    override val resultKeepsPunctuation: Boolean get() = keepsPunctuation

    private var resultCallback: ((String) -> Unit)? = null
    private var partialResultCallback: ((String) -> Unit)? = null
    private var stateCallback: ((RecognitionState) -> Unit)? = null
    private var errorCallback: ((String) -> Unit)? = null

    /** 当前这一句的录音缓存，供收尾失败（batch 与 streaming）时本地补识别。 */
    private val audio = ByteArrayOutputStream()
    private val fallbackLock = Any()
    private var language = InputLanguage.CHINESE
    @Volatile private var stopping = false
    @Volatile private var stopFailure: String? = null
    @Volatile private var finalDelivered = false
    @Volatile private var awaitingAsyncFinal = false
    @Volatile private var suppressNextErrorState = false

    private val listener = object : AsrPluginListener {
        override fun onFinal(text: String) {
            synchronized(fallbackLock) {
                finalDelivered = true
                awaitingAsyncFinal = false
                suppressNextErrorState = false
                resetAudioLocked()
            }
            keepsPunctuation = capabilities.keepsPunctuation
            resultCallback?.invoke(text)
        }

        override fun onPartial(text: String) {
            partialResultCallback?.invoke(text)
        }

        override fun onError(message: String) {
            val asyncFallbackPcm: ByteArray? = synchronized(fallbackLock) {
                if (stopping) {
                    stopFailure = message
                    suppressNextErrorState = true
                    return
                }
                if (awaitingAsyncFinal) {
                    awaitingAsyncFinal = false
                    suppressNextErrorState = true
                    takeAudioLocked()
                } else {
                    null
                }
            }
            if (asyncFallbackPcm != null) {
                fallbackOrReportError(message, asyncFallbackPcm)
                return
            }
            errorCallback?.invoke(message)
        }

        override fun onStateChanged(state: AsrPluginState) {
            if (state == AsrPluginState.ERROR) {
                val suppress = synchronized(fallbackLock) {
                    stopping || suppressNextErrorState.also { suppressNextErrorState = false }
                }
                if (suppress) return
            }
            stateCallback?.invoke(state.toRecognitionState())
        }
    }

    override fun setCallbacks(
        onResult: (String) -> Unit,
        onPartialResult: ((String) -> Unit)?,
        onStateChange: (RecognitionState) -> Unit,
        onError: (String) -> Unit
    ) {
        resultCallback = onResult
        partialResultCallback = onPartialResult
        stateCallback = onStateChange
        errorCallback = onError
        pluginBackend.setListener(listener)
    }

    override fun initialize(): Boolean = pluginBackend.initialize()

    override fun start(): Boolean {
        language = InputLanguage.CHINESE
        resetSessionState()
        return pluginBackend.start()
    }

    override fun start(language: InputLanguage): Boolean {
        if (!capabilities.anyLanguage) return super.start(language)
        this.language = language
        resetSessionState()
        return pluginBackend.start(language.id)
    }

    override fun processAudioChunk(buffer: ByteArray) {
        synchronized(fallbackLock) {
            val remaining = MAX_FALLBACK_AUDIO_BYTES - audio.size()
            if (remaining > 0) {
                audio.write(buffer, 0, minOf(buffer.size, remaining))
            }
        }
        pluginBackend.processAudioChunk(buffer)
    }

    override fun stop() {
        synchronized(fallbackLock) {
            stopFailure = null
            stopping = true
            awaitingAsyncFinal = false
        }
        try {
            pluginBackend.stop()
        } finally {
            synchronized(fallbackLock) { stopping = false }
        }
        val (failure, pcm) = synchronized(fallbackLock) {
            val fail = stopFailure
            stopFailure = null
            when {
                fail != null -> fail to takeAudioLocked()
                capabilities.isBatch || finalDelivered -> null to takeAudioLocked()
                else -> {
                    // 流式插件的 stop() 非阻塞返回，真正结果或断连错误会异步到达：保留本段音频等待收尾。
                    awaitingAsyncFinal = true
                    null to ByteArray(0)
                }
            }
        }
        if (failure == null) return
        fallbackOrReportError(failure, pcm)
    }

    private fun fallbackOrReportError(failure: String, pcm: ByteArray) {
        if (recognizeLocally(pcm)) {
            onNotice("$pluginName 没识别出来（$failure），这次已改用本地模型")
        } else {
            errorCallback?.invoke("$pluginName：$failure；本地模型也没能识别")
            stateCallback?.invoke(RecognitionState.ERROR)
        }
    }

    /** 把这段录音交给本地模型识别；本地也不可用时返回 false。 */
    private fun recognizeLocally(pcm: ByteArray): Boolean {
        if (pcm.isEmpty()) return false
        val local = runCatching { localFallback() }.getOrNull() ?: return false
        return try {
            var text: String? = null
            local.setCallbacks(onResult = { text = (text.orEmpty() + it) }, onPartialResult = null,
                onStateChange = {}, onError = {})
            if (!local.initialize(language) || !local.start(language)) return false
            pcm.asList().chunked(3200).forEach { local.processAudioChunk(it.toByteArray()) }
            local.stop()
            keepsPunctuation = false
            resultCallback?.invoke(text.orEmpty())
            stateCallback?.invoke(RecognitionState.IDLE)
            true
        } catch (_: Exception) {
            false
        } finally {
            runCatching { local.release() }
        }
    }

    override fun cancel() {
        resetSessionState()
        pluginBackend.cancel()
    }

    override fun release() {
        resetSessionState()
        pluginBackend.release()
    }

    override fun isAvailable(): Boolean = true

    private fun resetSessionState() {
        synchronized(fallbackLock) {
            stopFailure = null
            stopping = false
            finalDelivered = false
            awaitingAsyncFinal = false
            suppressNextErrorState = false
            resetAudioLocked()
        }
    }

    private fun resetAudioLocked() {
        audio.reset()
    }

    private fun takeAudioLocked(): ByteArray = audio.toByteArray().also { audio.reset() }

    private fun AsrPluginState.toRecognitionState(): RecognitionState = when (this) {
        AsrPluginState.IDLE -> RecognitionState.IDLE
        AsrPluginState.LISTENING -> RecognitionState.LISTENING
        AsrPluginState.PROCESSING -> RecognitionState.PROCESSING
        AsrPluginState.ERROR -> RecognitionState.ERROR
    }

    private companion object {
        const val BATCH_FINISH_TIMEOUT_MS = 30_000L
        /** 兜底录音缓冲上限（16 kHz / 16-bit / mono 约 60 秒），避免超长单句无限涨内存。 */
        const val MAX_FALLBACK_AUDIO_BYTES = 16000 * 2 * 60
    }
}
