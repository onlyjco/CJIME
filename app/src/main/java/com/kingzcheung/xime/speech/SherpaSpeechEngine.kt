package com.kingzcheung.xime.speech

import android.content.Context
import com.k2fsa.sherpa.onnx.*
import java.io.File

/** 0.25 s; X-ASR fails below 1440 samples (see [SherpaSpeechEngine.createXasr]). */
private const val XASR_MIN_SAMPLES = 4000

/** Immutable per-session privacy and tuning snapshot sent from the IME process to :asr. */
internal data class AsrSessionOptions(
    val privateSession: Boolean,
    val correctionRules: String,
    val saveTuningAudio: Boolean,
    val wholeSentenceFinal: Boolean,
) {
    companion object {
        val PRIVATE_DEFAULT = AsrSessionOptions(
            privateSession = true,
            correctionRules = "",
            saveTuningAudio = false,
            wholeSentenceFinal = false,
        )
    }
}

/** Official sherpa-onnx 1.13.8, matching ASRInput. Each recognizer has one owning worker. */
internal class SherpaSpeechEngine(
    context: Context,
    val selection: AsrModelManager.Selection,
    private val options: AsrSessionOptions = AsrSessionOptions.PRIVATE_DEFAULT,
) : LocalSpeechEngine {
    private val appContext: Context = context.applicationContext ?: context
    private var online: OnlineRecognizer? = null
    private var offline: OfflineRecognizer? = null
    /** Japanese captions: SenseVoice in Japanese, used only for its punctuation (see projectPunctuation). */
    private var punctuator: OfflineRecognizer? = null
    /** 整句定稿的 X-ASR（只在 [AsrModelManager.Selection.finalizerDir] 存在时加载，代替 SenseVoice）。 */
    private var finalizer: OfflineRecognizer? = null
    /** 当前 [finalizer] 编译热词时的规则与无痕签名，变化时自动重建以生效新词表或关闭热词。 */
    private var finalizerHotwordSig: String? = null
    private var stream: OnlineStream? = null
    private var vad: Vad? = null
    private val paraformer get() = selection.first?.modelType == "paraformer"
    override val hasRefinement get() = selection.first != null && selection.secondDir != null
    override val isStreaming get() = online != null
    override val lockedChinese get() = selection.recognitionLanguage == "zh"
    // Quiet speech validated by VAD must not be vetoed by a recent louder phrase's RMS.
    override val useEnergyPause get() = !paraformer
    override val resetDetectorOnPause get() = paraformer
    init {
        try {
            val first = selection.first
            if (first != null) {
                val dir = selection.firstDir!!
                fun path(name: String) = requireFile(dir, name)
                fun model(encoder: String) = if (first.modelType == "paraformer") OnlineModelConfig(
                    paraformer = OnlineParaformerModelConfig(encoder, path(first.decoderFile)),
                    tokens = path("tokens.txt"), numThreads = 1,
                ) else OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(encoder, path(first.decoderFile), path(first.joinerFile)),
                    tokens = path("tokens.txt"), numThreads = 1,
                )
                val loadingAt = System.nanoTime()
                val original = path(first.encoderFile)
                // Zipformer: the pre-optimized copy (see OptimizedEncoder) loads in about 60 % of the time.
                val optimized = if (first.modelType == "transducer") OptimizedEncoder.path(context, dir, first.encoderFile) else null
                online = try {
                    OnlineRecognizer(config = OnlineRecognizerConfig(modelConfig = model(optimized?.absolutePath ?: original), enableEndpoint = false))
                } catch (error: Exception) {
                    if (optimized == null) throw error
                    OptimizedEncoder.reject(context, dir.name)
                    OnlineRecognizer(config = OnlineRecognizerConfig(modelConfig = model(original), enableEndpoint = false))
                }
                android.util.Log.i("CyIME-AsrTiming", "streaming ${first.id} loaded in ${(System.nanoTime() - loadingAt) / 1_000_000} ms " +
                    "optimized=${optimized != null && OptimizedEncoder.path(context, dir, first.encoderFile) != null}")
            }
            // With X-ASR finalizing whole sentences, SenseVoice loads only if something still asks for it.
            // Beside a streaming model it loads in the background (prepareRefinement), so the first words
            // do not wait for it: 2026-10-30, sherpa-onnx 1.13.8 on x86, SenseVoice int8 takes 1.2–2.2 s to load.
            if (selection.secondDir != null && selection.finalizerDir == null) {
                if (online == null) offline = createOfflinePrimary(selection.secondDir)
            } else if (selection.finalizerDir != null && online == null) {
                // SenseVoice alone with X-ASR downloaded: X-ASR decodes every Chinese sentence, so it loads now
                // (instead of SenseVoice) and the first pause does not wait for it.
                ensureFinalizer(selection.finalizerDir)
            }
            vad = Vad(context.assets, VadModelConfig(sileroVadModelConfig = SileroVadModelConfig(
                model = "speech/silero_vad.onnx", threshold = .6f, minSilenceDuration = .064f,
                minSpeechDuration = .15f, windowSize = 512, maxSpeechDuration = 30f)))
        } catch (error: Throwable) { close(); throw error }
    }

    /**
     * Every engine, keyboard and captions alike, gets the VAD-only quiet-speech gain (target 0.2,
     * at most 16x); recognizers still receive the original PCM. It used to apply only to Paraformer,
     * the default when it was added (2026-10-06); SenseVoice / X-ASR, the default since, got raw
     * frames, so quiet speech and whispers never opened a region and the whole sentence was lost.
     * 2026-11-02 replay (production segmenter, SenseVoice, 30 sentences): -50 dBFS speech 36.1→4.0 %
     * CER (10→0 empty), -55 dBFS whisper 93.0→14.7 % (27→1 empty); normal volume unchanged, and
     * floor / fan / hum / hiss / breath / click noise still produce no text.
     * Captions (2026-10-21, 1.14.77): a tablet at arm's length gave 0 speech frames raw vs 28–110 with the gain.
     */
    override fun detector(): SpeechDetector = object : SpeechDetector {
        private val level = SpeechDetectionLevel()
        override fun speech(frame: FloatArray): Boolean {
            val v = checkNotNull(vad)
            v.acceptWaveform(level.process(frame))
            val active = v.isSpeechDetected()
            while (!v.empty()) v.pop()
            return active
        }
        override fun reset() { vad?.reset(); level.reset() }
    }
    override fun accept(samples: FloatArray): String {
        val recognizer = online ?: return ""
        val s = stream ?: recognizer.createStream().also { stream = it }
        s.acceptWaveform(samples, 16000)
        while (recognizer.isReady(s)) recognizer.decode(s)
        return recognizer.getResult(s).text
    }
    override fun finishStream(): String {
        val recognizer = online ?: return ""
        val s = stream ?: return ""
        try {
            if (selection.first?.modelType == "paraformer") s.setOption("is_final", "1")
            else s.acceptWaveform(FloatArray(4800), 16000) // Zipformer right context / final short chunk
            s.inputFinished()
            while (recognizer.isReady(s)) recognizer.decode(s)
            return recognizer.getResult(s).text
        } finally { s.release(); stream = null }
    }
    override fun refine(samples: FloatArray): String {
        if (selection.secondModelId == SpeechModelCatalog.XASR) {
            val xasr = ensureFinalizer(checkNotNull(selection.finalizerDir ?: selection.secondDir))
            val s = xasr.createStream()
            try {
                s.acceptWaveform(if (samples.size < XASR_MIN_SAMPLES) samples.copyOf(XASR_MIN_SAMPLES) else samples, 16000)
                xasr.decode(s)
                val result = xasr.getResult(s)
                return cleanSenseVoiceText(result.text, result.lang, keepMarks = false)
            } finally { s.release() }
        }
        val recognizer = refiner()
        val s = recognizer.createStream()
        try {
            s.acceptWaveform(samples, 16000)
            recognizer.decode(s)
            val result = recognizer.getResult(s)
            return cleanSenseVoiceText(result.text, result.lang)
        } finally { s.release() }
    }
    override fun refinePunctuated(samples: FloatArray): String {
        val xasr = selection.finalizerDir?.let { dir -> ensureFinalizer(dir) }
        val recognizer = xasr ?: refiner()
        val s = recognizer.createStream()
        try {
            s.acceptWaveform(if (xasr != null && samples.size < XASR_MIN_SAMPLES) samples.copyOf(XASR_MIN_SAMPLES) else samples, 16000)
            recognizer.decode(s)
            val result = recognizer.getResult(s)
            return cleanSenseVoiceText(result.text, result.lang, keepMarks = true)
        } finally { s.release() }
    }
    override fun refineRich(samples: FloatArray): RichTranscript {
        val isXasr = selection.secondModelId == SpeechModelCatalog.XASR
        val recognizer = if (isXasr) ensureFinalizer(checkNotNull(selection.finalizerDir ?: selection.secondDir)) else refiner()
        val s = recognizer.createStream()
        try {
            s.acceptWaveform(if (isXasr && samples.size < XASR_MIN_SAMPLES) samples.copyOf(XASR_MIN_SAMPLES) else samples, 16000)
            recognizer.decode(s)
            val result = recognizer.getResult(s)
            return RichTranscript(result.text, result.lang, result.event, result.tokens, result.timestamps)
        } finally { s.release() }
    }
    /** Captions without a streaming model (English SenseVoice) re-read the sentence so far. */
    override val hasCaptionPreview get() = online == null && offline != null

    override fun preview(samples: FloatArray): String {
        val recognizer = checkNotNull(offline)
        val s = recognizer.createStream()
        return try {
            s.acceptWaveform(samples, 16000)
            recognizer.decode(s)
            val r = recognizer.getResult(s)
            cleanSenseVoiceText(r.text, r.lang)
        } finally { s.release() }
    }
    override fun reset() { stream?.release(); stream = null; vad?.reset() }
    private fun refiner(): OfflineRecognizer = offline ?: run {
        createOfflinePrimary(checkNotNull(selection.secondDir)).also { offline = it }
    }
    override val refinementLoaded: Boolean get() = online == null ||
        (if (selection.finalizerDir != null) finalizer != null && finalizerHotwordSig == currentHotwordSig()
        else selection.secondDir == null || offline != null)
    override fun prepareRefinement() {
        if (refinementLoaded) return
        val loadingAt = System.nanoTime()
        val xasr = selection.finalizerDir
        if (xasr != null) ensureFinalizer(xasr) else refiner()
        android.util.Log.i("CyIME-AsrTiming", "second pass ${if (xasr != null) "X-ASR" else "SenseVoice"} loaded in background in " +
            "${(System.nanoTime() - loadingAt) / 1_000_000} ms")
    }
    override fun releaseRefinement(): Boolean {
        if (selection.first == null || selection.secondDir == null) return false
        if (offline == null && finalizer == null) return false
        offline?.release(); offline = null
        finalizer?.release(); finalizer = null
        finalizerHotwordSig = null
        return true
    }

    private fun currentHotwordSig(): String = XasrHotwords.residentKey(
        privateSession = options.privateSession,
        explicitHotwords = com.kingzcheung.xime.service.VoiceCorrections.extractHotwords(options.correctionRules),
    )

    private fun ensureFinalizer(dir: File): OfflineRecognizer {
        val sig = currentHotwordSig()
        val existing = finalizer
        if (existing != null && finalizerHotwordSig == sig) return existing
        existing?.release()
        finalizer = null
        finalizerHotwordSig = null
        return createXasr(dir).also {
            finalizer = it
            finalizerHotwordSig = sig
        }
    }
    // The X-ASR int8 export aborts in its encoder (Reshape) on inputs of 40.2 s or more (2026-10-30 scan,
    // 25–48 s in 0.16 s steps; none below). Whole-sentence regions stop at 30 s and re-read blocks at 28 s.
    // It also fails (Conv input shape) below 1440 samples, so shorter input is padded with silence.
    private fun createXasr(dir: File): OfflineRecognizer {
        val xasrStartNs = System.nanoTime()
        var hotwordCount = 0
        val transducer = OfflineTransducerModelConfig(
            requireFile(dir, "encoder-epoch-99-avg-1.int8.onnx"),
            requireFile(dir, "decoder-epoch-99-avg-1.onnx"),
            requireFile(dir, "joiner-epoch-99-avg-1.int8.onnx"),
        )
        val tokensPath = requireFile(dir, "tokens.txt")
        val privateSession = options.privateSession
        if (privateSession) {
            runCatching { File(appContext.cacheDir, "xasr_hotwords.txt").delete() }
            runCatching { File(appContext.cacheDir, "xasr_hotwords.txt.tmp").delete() }
        }
        val hotwordsFile = if (privateSession) null else runCatching {
            val rules = options.correctionRules
            val userExplicit = com.kingzcheung.xime.service.VoiceCorrections.extractHotwords(rules)
            // 离线 X-ASR 按 tokens 校验后保留最多 MAX_HOTWORDS 条，不复用在线 16 词/72 token 截断预算。
            val autoPersonal = OnlineSpeechApi.collectPersonalHotwords(
                rimeUserDir = File(appContext.filesDir, "rime"),
                voiceCorrectionRules = rules,
                maxCount = XasrHotwords.MAX_HOTWORDS * 2,
            )
            val merged = LinkedHashSet<String>(userExplicit.size + autoPersonal.size).apply {
                addAll(userExplicit)
                addAll(autoPersonal)
            }.toList()
            XasrHotwords.buildHotwordsFile(appContext.cacheDir, File(dir, "tokens.txt"), merged)?.also { file ->
                hotwordCount = file.useLines(Charsets.UTF_8) { lines -> lines.count { it.isNotBlank() } }
            }
        }.getOrNull()
        val hotwordBuildMs = (System.nanoTime() - xasrStartNs) / 1_000_000

        if (hotwordsFile != null) {
            try {
                // sherpa-onnx C++ 校验要求带 hotwordsFile 时 modelingUnit 必须非空（否则直接 exit(-1) 杀进程）；
                // XasrHotwords 已按 tokens.txt 逐 token 切分校验，cjkchar 模式直接查表且不依赖 bpe.vocab。
                return OfflineRecognizer(
                    config = OfflineRecognizerConfig(
                        modelConfig = OfflineModelConfig(
                            transducer = transducer,
                            tokens = tokensPath,
                            numThreads = 2,
                            provider = "cpu",
                            modelingUnit = "cjkchar",
                        ),
                        decodingMethod = "modified_beam_search",
                        maxActivePaths = XasrHotwords.DEFAULT_BEAM_SIZE,
                        hotwordsFile = hotwordsFile.absolutePath,
                        hotwordsScore = XasrHotwords.DEFAULT_HOTWORDS_SCORE,
                    )
                ).also {
                    android.util.Log.i("CyIME-AsrTiming",
                        "X-ASR loaded in ${(System.nanoTime() - xasrStartNs) / 1_000_000} ms mode=beam+hotwords($hotwordCount) hotwordBuildMs=$hotwordBuildMs")
                }
            } catch (error: Throwable) {
                android.util.Log.w("CyIME-AsrTiming", "X-ASR beam+hotwords fallback to greedy_search: ${error.message}")
            } finally {
                // sherpa-onnx 在构造函数内同步读取热词表；建完即删，避免明文词表滞留缓存目录。
                runCatching { hotwordsFile.delete() }
                runCatching { File(appContext.cacheDir, "xasr_hotwords.txt.tmp").delete() }
            }
        }
        return OfflineRecognizer(
            config = OfflineRecognizerConfig(
                modelConfig = OfflineModelConfig(
                    transducer = transducer,
                    tokens = tokensPath,
                    numThreads = 2,
                    provider = "cpu",
                ),
                decodingMethod = "greedy_search",
            )
        ).also {
            android.util.Log.i("CyIME-AsrTiming",
                "X-ASR loaded in ${(System.nanoTime() - xasrStartNs) / 1_000_000} ms mode=greedy hotwordBuildMs=$hotwordBuildMs")
        }
    }
    private fun createOfflinePrimary(dir: File): OfflineRecognizer = when (selection.secondModelId ?: selection.mode) {
        SpeechModelCatalog.FIRERED_ASR2 -> createFireRedAsrCtc(dir)
        SpeechModelCatalog.XASR -> createXasr(dir)
        else -> createSenseVoice(dir)
    }

    private fun createFireRedAsrCtc(dir: File) = OfflineRecognizer(
        config = OfflineRecognizerConfig(
            modelConfig = OfflineModelConfig(
                fireRedAsrCtc = OfflineFireRedAsrCtcModelConfig(model = requireFile(dir, "model.int8.onnx")),
                tokens = requireFile(dir, "tokens.txt"),
                numThreads = 2,
                provider = "cpu",
            ),
            decodingMethod = "greedy_search",
        )
    )

    private fun createSenseVoice(dir: File) = OfflineRecognizer(config = OfflineRecognizerConfig(modelConfig = OfflineModelConfig(
        senseVoice = OfflineSenseVoiceModelConfig(
            model = requireFile(dir, "model.int8.onnx"), language = selection.recognitionLanguage, useInverseTextNormalization = true),
        // Runs only at a pause/stop, beside the one streaming thread; two threads shorten the final wait.
        tokens = requireFile(dir, "tokens.txt"), numThreads = 2,
    )))
    override fun close() { reset(); online?.release(); online = null; offline?.release(); offline = null; finalizer?.release(); finalizer = null; finalizerHotwordSig = null; punctuator?.release(); punctuator = null; vad?.release(); vad = null }
    private fun requireFile(dir: File, name: String): String = File(dir, name).also {
        require(it.isFile && it.length() > 0) { "语音模型文件缺失：$name" }
    }.absolutePath
}
