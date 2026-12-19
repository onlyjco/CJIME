package com.kingzcheung.xime.speech

import com.kingzcheung.xime.settings.InputLanguage
import java.io.ByteArrayOutputStream

/**
 * 线程安全的有界 PCM 录音兜底缓存（用于在线语音 / 插件语音失败时交给本地模型补识别）。
 * 上限默认为 [OnlineSpeechApi.MAX_FALLBACK_AUDIO_BYTES]，避免长段连续听写无限涨堆。
 */
internal class BoundedPcmFallbackBuffer(
    private val maxBytes: Int = OnlineSpeechApi.MAX_FALLBACK_AUDIO_BYTES,
) {
    private val lock = Any()
    private val out = ByteArrayOutputStream()
    private var truncated = false

    fun reset() = synchronized(lock) {
        out.reset()
        truncated = false
    }

    fun append(chunk: ByteArray) {
        if (chunk.isEmpty()) return
        synchronized(lock) {
            if (truncated) return
            val remaining = maxBytes - out.size()
            if (remaining >= chunk.size) {
                out.write(chunk)
            } else {
                if (remaining > 0) out.write(chunk, 0, remaining)
                truncated = true
            }
        }
    }

    fun takeAndReset(): ByteArray = synchronized(lock) {
        out.toByteArray().also {
            out.reset()
            truncated = false
        }
    }
}

internal sealed interface LocalFallbackResult {
    data class Recognized(val text: String, val keepsPunctuation: Boolean = false) : LocalFallbackResult
    data object SilentEmpty : LocalFallbackResult
    data object Unavailable : LocalFallbackResult
}

/**
 * 把一段 16kHz 16-bit mono PCM 交给本地离线模型补识别。
 * 采用零装箱 `ByteArray.copyOfRange` 分片（3200 字节 / 100 ms），避免 `ByteArray.asList().chunked()` 产生千万级装箱对象。
 */
internal fun runLocalSpeechFallback(
    pcm: ByteArray,
    language: InputLanguage,
    localFallback: () -> AsrBackend?,
    chunkBytes: Int = 3200,
    onStarted: (timeoutMs: Long) -> Unit = {},
): LocalFallbackResult {
    if (pcm.isEmpty()) return LocalFallbackResult.SilentEmpty
    val meaningfulSpeech = hasMeaningfulSpeechAudio(pcm)
    val local = runCatching { localFallback() }.getOrNull() ?: return LocalFallbackResult.Unavailable
    return try {
        val recognizedBuilder = StringBuilder()
        local.setCallbacks(
            onResult = { recognizedBuilder.append(it) },
            onPartialResult = null,
            onStateChange = {},
            onError = {},
        )
        onStarted(local.finishTimeoutMs.coerceAtLeast(8_000L) + 2_000L)
        if (!local.initialize(language) || !local.start(language)) return LocalFallbackResult.Unavailable
        onStarted(local.finishTimeoutMs.coerceAtLeast(8_000L) + 500L)
        val step = chunkBytes.coerceAtLeast(2)
        var offset = 0
        while (offset < pcm.size) {
            val end = minOf(offset + step, pcm.size)
            local.processAudioChunk(pcm.copyOfRange(offset, end))
            offset = end
        }
        local.stop()
        val recognized = recognizedBuilder.toString().trim()
        val keepsPunctuation = local.resultKeepsPunctuation
        when {
            recognized.isNotEmpty() -> LocalFallbackResult.Recognized(recognized, keepsPunctuation)
            meaningfulSpeech -> LocalFallbackResult.Unavailable
            else -> LocalFallbackResult.SilentEmpty
        }
    } catch (_: Exception) {
        if (meaningfulSpeech) LocalFallbackResult.Unavailable else LocalFallbackResult.SilentEmpty
    } finally {
        runCatching { local.release() }
    }
}
