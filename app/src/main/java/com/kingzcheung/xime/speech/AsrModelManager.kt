package com.kingzcheung.xime.speech

import android.content.Context
import com.kingzcheung.xime.model.ModelCategory
import com.kingzcheung.xime.model.ModelManager
import com.kingzcheung.xime.model.ModelStorage
import com.kingzcheung.xime.settings.InputLanguage
import java.io.File

/**
 * ASR 模型管理与选择。
 *
 * 使用官方 sherpa-onnx；保留原市场 Zipformer，补充 ASRInput 模型和双模型选择。
 * 模型清单与描述来自「扩展商店」远程索引（[ModelManager]，category=asr），
 * 新语音模型也有本地固定索引；索引离线时保留 Zipformer 兼容入口。
 */
class AsrModelManager(private val context: Context) {

    companion object {
        /** 内置默认 ASR 模型（远程索引加载前/失败时的兜底）。 */
        val DEFAULT_MODEL = AsrModelInfo(
            id = "zipformer-zh-int8",
            name = "Zipformer · 中文",
            description = "Zipformer 架构，适合实时语音识别，int8 量化",
            language = "zh",
            size = "132.63MB",
            downloadUrl = "https://www.modelscope.cn/models/bikeand/asr/resolve/master/sherpa-onnx-streaming-zipformer-zh-int8-2025-06-30.tar.bz2",
            modelType = "transducer",
            files = listOf("encoder.int8.onnx", "decoder.onnx", "joiner.int8.onnx", "tokens.txt"),
            encoderFile = "encoder.int8.onnx",
            decoderFile = "decoder.onnx",
            joinerFile = "joiner.int8.onnx"
        )

        /** 把索引里的 ModelInfo 转换为 ASR 专用模型信息。 */
        private fun toAsrModelInfo(info: com.kingzcheung.xime.model.ModelInfo): AsrModelInfo {
            val version = info.resolvedVersion()
            val fileNames = info.files.map { it.name }
            return AsrModelInfo(
                id = info.id,
                name = SpeechModelSelection.displayName(info.id) ?: info.name,
                description = info.description,
                language = when (info.id) {
                    SpeechModelCatalog.SENSEVOICE -> "auto"
                    SpeechModelCatalog.PARAFORMER, SpeechModelCatalog.FIRERED_ASR2 -> "zh-en"
                    else -> "zh"
                },
                size = version?.size ?: info.size,
                downloadUrl = info.archiveUrl ?: "",
                modelType = when (info.id) {
                    SpeechModelCatalog.PARAFORMER -> "paraformer"
                    SpeechModelCatalog.SENSEVOICE -> "sensevoice"
                    SpeechModelCatalog.XASR -> "xasr_transducer"
                    SpeechModelCatalog.FIRERED_ASR2 -> "firered_ctc"
                    else -> "transducer"
                },
                files = fileNames,
                encoderFile = if (info.id == SpeechModelCatalog.XASR) "encoder-epoch-99-avg-1.int8.onnx" else "encoder.int8.onnx",
                decoderFile = when (info.id) {
                    SpeechModelCatalog.PARAFORMER -> "decoder.int8.onnx"
                    SpeechModelCatalog.XASR -> "decoder-epoch-99-avg-1.onnx"
                    else -> "decoder.onnx"
                },
                joinerFile = if (info.id == SpeechModelCatalog.XASR) "joiner-epoch-99-avg-1.int8.onnx" else "joiner.int8.onnx"
            )
        }
    }

    data class AsrModelInfo(
        val id: String,
        val name: String,
        val description: String = "",
        val language: String,
        val size: String,
        val downloadUrl: String,
        val modelType: String = "transducer",
        val files: List<String>,
        val encoderFile: String = "",
        val decoderFile: String = "",
        val joinerFile: String = ""
    )

    /** ASR 分类的模型清单（索引优先，索引未加载时用内置默认）。 */
    fun getAsrModels(): List<AsrModelInfo> {
        val fromIndex = ModelManager.getModelsByCategory(ModelCategory.ASR)
            .map { toAsrModelInfo(it) }
        // The speech catalog is for recognizers only; a speaker (voiceprint) entry must never become a fake ASR model.
        return (fromIndex + SpeechModelCatalog.models.filter { it.category == ModelCategory.ASR }.map(::toAsrModelInfo) + DEFAULT_MODEL)
            .distinctBy { it.id }.sortedBy { SpeechModelSelection.primaryIds.indexOf(it.id).let { order -> if (order < 0) Int.MAX_VALUE else order } }
    }

    fun isModelReady(): Boolean = try { selection().ready } catch (_: Exception) { false }

    data class Selection(
        val mode: String,
        val first: AsrModelInfo?, val firstDir: File?, val secondDir: File?,
        val recognitionLanguage: String = "auto",
        /** 整句定稿用的 X-ASR 目录；为 null 时整句定稿用 SenseVoice。 */
        val finalizerDir: File? = null,
        /** 第二阶段或离线主模型的目录 ID，供引擎按模型本身初始化而非猜测 mode 字符串。 */
        val secondModelId: String? = null,
        /** 第二阶段或离线主模型必需文件列表（X-ASR 不是 model.int8.onnx）。 */
        val secondFiles: List<String> = listOf("model.int8.onnx", "tokens.txt"),
        /** 二遍结果决策策略；中文流式 + 独立定稿模型默认走 SecondPassGate 保护。 */
        val decisionPolicy: SpeechDecisionPolicy =
            if (first != null && secondDir != null && recognitionLanguage == "zh")
                SpeechDecisionPolicy.SECOND_PASS_GATE
            else SpeechDecisionPolicy.DIRECT,
    ) {
        val ready: Boolean get() = (first == null || firstDir != null && first.files.isNotEmpty() && first.files.all { File(firstDir, it).let { f -> f.isFile && f.length() > 0 } }) &&
            (secondDir == null || secondFiles.isNotEmpty() && secondFiles.all { File(secondDir, it).let { f -> f.isFile && f.length() > 0 } })
        val key: String get() = listOfNotNull(firstDir, secondDir, finalizerDir).joinToString(prefix = "$mode:$recognitionLanguage:") { dir ->
            dir.absolutePath + ":" + dir.listFiles().orEmpty().filter { it.isFile }.sortedBy { it.name }
                .joinToString { "${it.name}:${it.length()}:${it.lastModified()}" }
        }
    }

    fun selection(mode: String = getSelectedModelId(), language: InputLanguage? = null): Selection {
        if (language != null) require(SpeechLanguages.supports(mode, language)) {
            "所选模型不支持${language.displayName}语音"
        }
        // SenseVoice's automatic language detection turns short, phone-quality Mandarin into Japanese
        // (2026-10-18: up to 23% of 0.5 s telephone-band clips with "auto", none with "zh"). Chinese and
        // an unspecified language always lock to "zh"; Cantonese/Japanese/Korean lock to their own codes.
        val languageId = when (language) {
            InputLanguage.ENGLISH -> "auto"
            InputLanguage.CANTONESE -> "yue"
            InputLanguage.JAPANESE -> "ja"
            InputLanguage.KOREAN -> "ko"
            else -> "zh"
        }
        fun dir(id: String): File {
            ModelStorage.migrateLegacyForModel(context, id)
            return ModelStorage.getModelDir(context, id)
        }
        val models = getAsrModels()
        fun filesOf(id: String): List<String> =
            models.firstOrNull { it.id == id }?.files?.takeIf { it.isNotEmpty() } ?: listOf("model.int8.onnx", "tokens.txt")
        val firstId = when (mode) {
            SpeechModelCatalog.TWO_PASS, SpeechModelCatalog.PARAFORMER_XASR -> SpeechModelCatalog.PARAFORMER
            SpeechModelCatalog.ZIPFORMER_TWO_PASS, SpeechModelCatalog.ZIPFORMER_XASR -> SpeechModelCatalog.ZIPFORMER
            else -> null
        }
        if (firstId != null) {
            val secondId = if (SpeechModelSelection.hasXasrFinalizer(mode)) SpeechModelCatalog.XASR else SpeechModelCatalog.SENSEVOICE
            val secondDir = dir(secondId)
            return Selection(
                mode = mode,
                first = models.first { it.id == firstId },
                firstDir = dir(firstId),
                secondDir = secondDir,
                recognitionLanguage = languageId,
                finalizerDir = secondDir.takeIf { secondId == SpeechModelCatalog.XASR },
                secondModelId = secondId,
                secondFiles = filesOf(secondId),
                decisionPolicy = if (languageId == "zh") SpeechDecisionPolicy.SECOND_PASS_GATE
                else SpeechDecisionPolicy.DIRECT,
            )
        }
        val info = models.firstOrNull { it.id == mode } ?: error("不支持的语音模型：$mode")
        return when (info.modelType) {
            "xasr_transducer" -> {
                val xasrDir = dir(mode)
                Selection(
                    mode = mode,
                    first = null,
                    firstDir = null,
                    secondDir = xasrDir,
                    recognitionLanguage = languageId,
                    finalizerDir = xasrDir,
                    secondModelId = mode,
                    secondFiles = info.files.ifEmpty { filesOf(mode) },
                    decisionPolicy = SpeechDecisionPolicy.DIRECT,
                )
            }
            "sensevoice", "firered_ctc" -> Selection(
                mode = mode,
                first = null,
                firstDir = null,
                secondDir = dir(mode),
                recognitionLanguage = languageId,
                secondModelId = mode,
                secondFiles = info.files.ifEmpty { filesOf(mode) },
                decisionPolicy = SpeechDecisionPolicy.DIRECT,
            )
            else -> Selection(
                mode = mode,
                first = info,
                firstDir = dir(mode),
                secondDir = null,
                recognitionLanguage = languageId,
                decisionPolicy = SpeechDecisionPolicy.DIRECT,
            )
        }
    }

    /** X-ASR for 整句定稿, when fully downloaded; when it applies is [SpeechModelSelection.xasrFinalizes]. */
    fun wholeSentenceFinalizer(selection: Selection): Selection {
        if (selection.secondModelId == SpeechModelCatalog.XASR && selection.finalizerDir != null) return selection
        if (!SpeechModelSelection.xasrFinalizes(selection.mode, selection.recognitionLanguage == "zh", wholeSentenceOn = true)) return selection
        return if (isXasrReady()) selection.copy(finalizerDir = ModelStorage.getModelDir(context, SpeechModelCatalog.XASR)) else selection
    }

    /** Every X-ASR file is on disk; the settings page shows the same check the :asr service uses. */
    fun isXasrReady(): Boolean {
        val info = getAsrModels().firstOrNull { it.id == SpeechModelCatalog.XASR } ?: return false
        val dir = ModelStorage.getModelDir(context, SpeechModelCatalog.XASR)
        return info.files.isNotEmpty() && info.files.all { File(dir, it).let { f -> f.isFile && f.length() > 0 } }
    }

    /** 统一检查会话所需模型是否完整（旧 SenseVoice 组合已切到 X-ASR 整句定稿时不再强制要求 SenseVoice）。 */
    fun isReadyForSession(selection: Selection): Boolean {
        val firstReady = selection.first == null || (selection.firstDir != null &&
            selection.first.files.isNotEmpty() &&
            selection.first.files.all { File(selection.firstDir, it).let { f -> f.isFile && f.length() > 0 } })
        return if (selection.finalizerDir != null && selection.secondModelId != SpeechModelCatalog.XASR) {
            firstReady && isXasrReady()
        } else {
            selection.ready
        }
    }

    /** Called on the speech worker: model file checks/migration never enter the key path. */
    fun selectionForLanguage(language: InputLanguage): Selection {
        val mode = getSelectedModelId(language)
        val chosen = selection(mode, language)
        val wholeSentence = SpeechModelSelection.pipeline(
            mode = chosen.mode,
            chinese = chosen.recognitionLanguage == "zh",
            wholeSentenceOn = com.kingzcheung.xime.settings.SettingsPreferences.isSttWholeSentence(context),
            xasrReady = isXasrReady(),
        ).wholeSentence
        val resolved = if (wholeSentence) wholeSentenceFinalizer(chosen) else chosen
        check(isReadyForSession(resolved)) { "所选${language.displayName}语音模型尚未完整下载，请在模型管理中下载" }
        return chosen
    }

    private val preferences get() = context.getSharedPreferences("asr_model", Context.MODE_PRIVATE)

    /** Persist the complete selection as one value, also passed explicitly to the :asr process. */
    fun getSelectedModelId(): String {
        val initial = com.kingzcheung.xime.model.DeviceDefaults.voiceModel(context)
        return preferences.getString("selected_model", initial) ?: initial
    }

    /** Language choices are independent. Legacy global choices remain a read-only migration fallback. */
    fun getSelectedModelId(language: InputLanguage): String {
        require(language in InputLanguage.speech) {
            if (language == InputLanguage.UNSPECIFIED) "当前方案未标注语言，请在「已安装的方案」里给它选语言" else "暂时没有${language.displayName}语音识别"
        }
        var storedInvalid = false
        preferences.getString("selected_model_${language.id}", null)?.let { stored ->
            val mode = SpeechModelSelection.withoutRetiredCorrector(stored)
            if (mode != stored) {
                preferences.edit().putString("selected_model_${language.id}", mode).apply()
                SpeechModelSelection.retiredCorrectors.forEach { ModelStorage.getModelDir(context, it).deleteRecursively() }
            }
            // 已下线/已撤回或不再支持该语言的残留 ID 回退到下面兼容选择逻辑，避免界面空白与录音报错。
            if (SpeechLanguages.supports(mode, language)) return mode
            storedInvalid = true
        }
        val legacy = getSelectedModelId()
        if (SpeechLanguages.supports(legacy, language)) {
            val candidate = withDefaultCorrection(legacy, language)
            if (!storedInvalid || runCatching { selection(candidate, language).ready }.getOrDefault(false)) return candidate
        }
        val fallbackPreferred = if (storedInvalid) "" else legacy
        return runCatching { SpeechLanguages.select(language, fallbackPreferred) { selection(it, language).ready } }.getOrElse {
            when (language) {
                InputLanguage.CANTONESE, InputLanguage.JAPANESE, InputLanguage.KOREAN -> SpeechModelCatalog.SENSEVOICE
                InputLanguage.ENGLISH -> SpeechModelCatalog.PARAFORMER
                else -> com.kingzcheung.xime.model.DeviceDefaults.voiceModel(context)
            }
        }
    }

    /**
     * Unchosen Chinese/English default: Paraformer alone misrecognizes about one character in
     * five (2026-10-07 FLEURS, 18% CER); once SenseVoice is downloaded, correct each pause with it.
     * The 完整版 without Paraformer starts on SenseVoice alone; once Paraformer is downloaded it gets the
     * same streaming preview + SenseVoice. Any explicit per-language or legacy choice, including correction off, is kept.
     */
    private fun withDefaultCorrection(mode: String, language: InputLanguage): String =
        if ((mode == SpeechModelCatalog.PARAFORMER ||
                mode == SpeechModelCatalog.SENSEVOICE && SpeechLanguages.supports(SpeechModelCatalog.TWO_PASS, language)) &&
            !preferences.contains("selected_model") &&
            runCatching { selection(SpeechModelCatalog.TWO_PASS).ready }.getOrDefault(false)) SpeechModelCatalog.TWO_PASS
        else mode

    fun setModel(modelId: String, language: InputLanguage) {
        require(SpeechLanguages.supports(modelId, language)) { "所选模型不支持${language.displayName}语音" }
        preferences.edit().putString("selected_model_${language.id}", modelId).apply()
    }

    fun setFirstPassModel(modelId: String, language: InputLanguage) =
        setModel(SpeechModelSelection.selectPrimary(getSelectedModelId(language), modelId), language)

    fun setRefinementEnabled(enabled: Boolean, language: InputLanguage) =
        setModel(SpeechModelSelection.withCorrection(getSelectedModelId(language), enabled), language)

    fun getFirstPassModelId(): String = SpeechModelSelection.primary(getSelectedModelId())

    fun isRefinementEnabled(): Boolean = SpeechModelSelection.hasCorrection(getSelectedModelId())

    fun setFirstPassModel(modelId: String) {
        setModel(SpeechModelSelection.selectPrimary(getSelectedModelId(), modelId))
    }

    fun setRefinementEnabled(enabled: Boolean) {
        setModel(SpeechModelSelection.withCorrection(getSelectedModelId(), enabled))
    }

    fun setModel(modelId: String) {
        preferences.edit().putString("selected_model", modelId).apply()
    }
}
