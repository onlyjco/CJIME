package com.kingzcheung.xime.speech

import com.kingzcheung.xime.plugin.core.api.AsrPluginBackend
import com.kingzcheung.xime.plugin.core.api.AsrPluginListener
import com.kingzcheung.xime.plugin.core.api.AsrPluginState
import com.kingzcheung.xime.plugin.core.model.PluginCapabilities
import com.kingzcheung.xime.settings.InputLanguage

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
    private val hasLocalFallback: () -> Boolean = { false },
    private val onNotice: (String) -> Unit = {},
    private val onFallbackStarted: (Long) -> Unit = {},
) : AsrBackend {

    override val name: String = pluginName

    override val finishTimeoutMs: Long
        get() = if (capabilities.isBatch) BATCH_FINISH_TIMEOUT_MS else super.finishTimeoutMs

    /** 只有插件自己的结果带标点；本地模型补识别的那段没有。 */
    @Volatile private var keepsPunctuation = false
    override val resultKeepsPunctuation: Boolean get() = keepsPunctuation
    override val partialKeepsPunctuation: Boolean get() = capabilities.keepsPunctuation

    private var resultCallback: ((String) -> Unit)? = null
    private var partialResultCallback: ((String) -> Unit)? = null
    private var stateCallback: ((RecognitionState) -> Unit)? = null
    private var errorCallback: ((String) -> Unit)? = null

    /** 当前这一句的录音缓存，供收尾失败（batch 与 streaming）时本地补识别。 */
    private val audio = BoundedPcmFallbackBuffer(MAX_FALLBACK_AUDIO_BYTES)
    private val fallbackLock = Any()
    private var language = InputLanguage.CHINESE
    @Volatile private var sessionActive = false
    @Volatile private var sessionGen = 0L
    @Volatile private var stopping = false
    @Volatile private var midSessionFailure: String? = null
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
            val asyncFallback: Triple<Long, InputLanguage, ByteArray>? = synchronized(fallbackLock) {
                if (stopping) {
                    stopFailure = message
                    suppressNextErrorState = true
                    return
                }
                if (awaitingAsyncFinal) {
                    awaitingAsyncFinal = false
                    suppressNextErrorState = true
                    Triple(sessionGen, language, takeAudioLocked())
                } else if (sessionActive && !finalDelivered && hasLocalFallback()) {
                    // 流式插件在录音中途断网/连不上（如豆包 DNS 失败）：不打断当前说话，
                    // 继续把录音留在本地缓存里，松手收尾时无缝交给本地离线模型补识别。
                    if (midSessionFailure == null) midSessionFailure = message
                    suppressNextErrorState = true
                    return
                } else {
                    null
                }
            }
            if (asyncFallback != null) {
                fallbackOrReportError(asyncFallback.first, asyncFallback.second, message, asyncFallback.third)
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
        synchronized(fallbackLock) { sessionActive = true }
        val started = pluginBackend.start()
        if (!started && hasLocalFallback()) {
            synchronized(fallbackLock) {
                if (midSessionFailure == null) midSessionFailure = "连接失败"
                suppressNextErrorState = true
            }
            return true
        }
        if (!started) synchronized(fallbackLock) { sessionActive = false }
        return started
    }

    override fun start(language: InputLanguage): Boolean {
        if (!capabilities.anyLanguage) return super.start(language)
        this.language = language
        resetSessionState()
        synchronized(fallbackLock) { sessionActive = true }
        val started = pluginBackend.start(language.id)
        if (!started && hasLocalFallback()) {
            synchronized(fallbackLock) {
                if (midSessionFailure == null) midSessionFailure = "连接失败"
                suppressNextErrorState = true
            }
            return true
        }
        if (!started) synchronized(fallbackLock) { sessionActive = false }
        return started
    }

    override fun canContinueIn(language: InputLanguage): Boolean =
        capabilities.anyLanguage && language != InputLanguage.UNSPECIFIED

    override fun processAudioChunk(buffer: ByteArray) {
        audio.append(buffer)
        if (midSessionFailure == null) {
            pluginBackend.processAudioChunk(buffer)
        }
    }

    override fun stop() {
        val alreadyFailed = synchronized(fallbackLock) {
            sessionActive = false
            stopFailure = null
            stopping = true
            awaitingAsyncFinal = false
            midSessionFailure != null
        }
        try {
            if (!alreadyFailed) {
                pluginBackend.stop()
            } else {
                runCatching { pluginBackend.cancel() }
            }
        } finally {
            synchronized(fallbackLock) { stopping = false }
        }
        val outcome = synchronized(fallbackLock) {
            val fail = stopFailure ?: midSessionFailure
            stopFailure = null
            midSessionFailure = null
            when {
                fail != null -> StopOutcome(sessionGen, language, fail, takeAudioLocked())
                capabilities.isBatch || finalDelivered -> StopOutcome(sessionGen, language, null, takeAudioLocked())
                else -> {
                    // 流式插件的 stop() 非阻塞返回，真正结果或断连错误会异步到达：保留本段音频等待收尾。
                    awaitingAsyncFinal = true
                    StopOutcome(sessionGen, language, null, ByteArray(0))
                }
            }
        }
        val failure = outcome.failure ?: return
        fallbackOrReportError(outcome.gen, outcome.language, failure, outcome.pcm)
    }

    private fun fallbackOrReportError(
        gen: Long,
        sessionLanguage: InputLanguage,
        failure: String,
        pcm: ByteArray,
    ) {
        val resultCb = resultCallback
        val stateCb = stateCallback
        val errorCb = errorCallback
        val fallback = runLocalSpeechFallback(pcm, sessionLanguage, localFallback) { budgetMs ->
            val active = synchronized(fallbackLock) { gen == sessionGen }
            if (active) onFallbackStarted(budgetMs)
        }
        synchronized(fallbackLock) {
            if (gen != sessionGen) return
        }
        when (fallback) {
            is LocalFallbackResult.Recognized -> {
                synchronized(fallbackLock) {
                    if (gen != sessionGen) return
                    keepsPunctuation = fallback.keepsPunctuation
                }
                resultCb?.invoke(fallback.text)
                stateCb?.invoke(RecognitionState.IDLE)
                onNotice("$pluginName 没识别出来（$failure），这次已改用本地模型")
            }
            LocalFallbackResult.SilentEmpty -> {
                // 本地模型也未检测到任何有效人声（如误触秒松静音）：静默结束，不再误报“已改用本地模型”。
                stateCb?.invoke(RecognitionState.IDLE)
            }
            LocalFallbackResult.Unavailable -> {
                errorCb?.invoke("$pluginName：$failure；本地模型也没能识别")
                stateCb?.invoke(RecognitionState.ERROR)
            }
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
            sessionGen++
            sessionActive = false
            stopFailure = null
            midSessionFailure = null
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

    private fun takeAudioLocked(): ByteArray = audio.takeAndReset()

    private fun AsrPluginState.toRecognitionState(): RecognitionState = when (this) {
        AsrPluginState.IDLE -> RecognitionState.IDLE
        AsrPluginState.LISTENING -> RecognitionState.LISTENING
        AsrPluginState.PROCESSING -> RecognitionState.PROCESSING
        AsrPluginState.ERROR -> RecognitionState.ERROR
    }

    private class StopOutcome(
        val gen: Long,
        val language: InputLanguage,
        val failure: String?,
        val pcm: ByteArray,
    )

    private companion object {
        const val BATCH_FINISH_TIMEOUT_MS = 30_000L
        /** 兜底录音缓冲上限（16 kHz / 16-bit / mono 约 120 秒），避免超长单句无限涨内存。 */
        const val MAX_FALLBACK_AUDIO_BYTES = 16000 * 2 * 120
    }
}
