package com.kingzcheung.xime.speech

enum class RecognitionState {
    IDLE,
    LISTENING,
    PROCESSING,
    ERROR
}

data class AudioConfig(
    val sampleRate: Int = 16000,
    val channels: Int = 1,
    val encoding: String = "pcm16"
)

data class SpeechResult(
    val text: String,
    val isFinal: Boolean,
    val confidence: Float = 1.0f
)

/** 冷加载本地语音模型超过该时长才显示提示，避免热启动（30~120ms）闪烁。 */
internal const val VOICE_MODEL_LOADING_DEBOUNCE_MS = 320L
internal const val VOICE_MODEL_LOADING_NOTICE = "正在加载语音模型，继续说即可…"
internal const val VOICE_MODEL_LOADING_BAR_HINT = "加载模型，继续说…"
internal const val VOICE_MODEL_LOADING_SHORT = "准备中…"