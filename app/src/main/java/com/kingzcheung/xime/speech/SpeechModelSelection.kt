package com.kingzcheung.xime.speech

/** 流式预览与独立定稿模型同时存在时的结果决策策略（后续声学证据融合可在此处扩展）。 */
enum class SpeechDecisionPolicy {
    DIRECT,
    SECOND_PASS_GATE,
}

/**
 * 语音识别流水线选型：显式拆解为实时预览模型、最终定稿模型与二遍决策策略三个维度。
 * 既有存储值（`paraformer-sensevoice` 等）与新独立组合（`xasr-zh-en-punct-int8`、`paraformer-xasr`）无损兼容。
 */
internal object SpeechModelSelection {
    /** 实时预览模型（边说边出字）。 */
    enum class PreviewModel(val id: String?) {
        NONE(null),
        PARAFORMER(SpeechModelCatalog.PARAFORMER),
        ZIPFORMER(SpeechModelCatalog.ZIPFORMER),
    }

    /** 最终定稿模型；[PREVIEW_ONLY] 表示直接使用流式预览结果，不再二次解码。 */
    enum class FinalModel(val id: String) {
        PREVIEW_ONLY(""),
        SENSEVOICE(SpeechModelCatalog.SENSEVOICE),
        XASR(SpeechModelCatalog.XASR),
        FIRERED_ASR2(SpeechModelCatalog.FIRERED_ASR2),
    }

    typealias DecisionPolicy = SpeechDecisionPolicy

    val primaryIds = listOf(
        SpeechModelCatalog.PARAFORMER,
        SpeechModelCatalog.SENSEVOICE,
        SpeechModelCatalog.XASR,
        SpeechModelCatalog.FIRERED_ASR2,
        SpeechModelCatalog.ZIPFORMER,
    )

    /**
     * 语音页里能选的主模型。中文 Zipformer 2026-11-03 起不再提供（效果不如 SenseVoice / X-ASR，边说边出字已有 Paraformer）；
     * 正在用它的人，选择框里照旧显示它，直到换成别的。
     */
    fun offeredIds(currentPrimary: String): List<String> =
        primaryIds.filter { it != SpeechModelCatalog.ZIPFORMER || it == currentPrimary }

    fun supportsCorrection(mode: String) = primary(mode) in setOf(SpeechModelCatalog.PARAFORMER, SpeechModelCatalog.ZIPFORMER)

    fun primary(mode: String): String = when (mode) {
        SpeechModelCatalog.ZIPFORMER_TWO_PASS, SpeechModelCatalog.ZIPFORMER_XASR -> SpeechModelCatalog.ZIPFORMER
        SpeechModelCatalog.TWO_PASS, SpeechModelCatalog.PARAFORMER_XASR -> SpeechModelCatalog.PARAFORMER
        else -> mode
    }

    /**
     * Dolphin / TeleSpeech dialect correction (1.14.25, stored as "primary+model") was removed after
     * Henan dialect tests: SenseVoice was better on both videos. Such a choice falls back to SenseVoice.
     */
    val retiredCorrectors = setOf("dolphin-base-ctc-int8", "telespeech-ctc-int8")
    fun withoutRetiredCorrector(mode: String): String {
        val at = mode.lastIndexOf('+')
        return if (at > 0 && mode.substring(at + 1) in retiredCorrectors) withCorrection(mode.substring(0, at), true) else mode
    }

    fun hasXasrFinalizer(mode: String): Boolean =
        mode == SpeechModelCatalog.PARAFORMER_XASR || mode == SpeechModelCatalog.ZIPFORMER_XASR

    fun hasSenseVoiceCorrection(mode: String): Boolean =
        mode == SpeechModelCatalog.ZIPFORMER_TWO_PASS || mode == SpeechModelCatalog.TWO_PASS

    fun hasCorrection(mode: String): Boolean = hasSenseVoiceCorrection(mode) || hasXasrFinalizer(mode)

    /** 返回该组合实际依赖并需要下载/校验的模型目录 ID，不再把 X-ASR 绑死在 SenseVoice 上。 */
    fun requiredModelIds(mode: String): List<String> = when (mode) {
        SpeechModelCatalog.TWO_PASS -> listOf(SpeechModelCatalog.PARAFORMER, SpeechModelCatalog.SENSEVOICE)
        SpeechModelCatalog.ZIPFORMER_TWO_PASS -> listOf(SpeechModelCatalog.ZIPFORMER, SpeechModelCatalog.SENSEVOICE)
        SpeechModelCatalog.PARAFORMER_XASR -> listOf(SpeechModelCatalog.PARAFORMER, SpeechModelCatalog.XASR)
        SpeechModelCatalog.ZIPFORMER_XASR -> listOf(SpeechModelCatalog.ZIPFORMER, SpeechModelCatalog.XASR)
        else -> listOf(mode)
    }

    /** 显式指定 X-ASR 作为第二阶段定稿（无 SenseVoice 依赖）。 */
    fun withXasrFinalizer(mode: String): String = when (val model = primary(mode)) {
        SpeechModelCatalog.PARAFORMER -> SpeechModelCatalog.PARAFORMER_XASR
        SpeechModelCatalog.ZIPFORMER -> SpeechModelCatalog.ZIPFORMER_XASR
        SpeechModelCatalog.XASR -> SpeechModelCatalog.XASR
        else -> model
    }

    fun selectPrimary(current: String, model: String): String {
        require(model in primaryIds)
        return when {
            model == SpeechModelCatalog.PARAFORMER && hasXasrFinalizer(current) -> SpeechModelCatalog.PARAFORMER_XASR
            model == SpeechModelCatalog.ZIPFORMER && hasXasrFinalizer(current) -> SpeechModelCatalog.ZIPFORMER_XASR
            else -> withCorrection(model, hasCorrection(current))
        }
    }

    fun withCorrection(mode: String, enabled: Boolean): String = when (val model = primary(mode)) {
        SpeechModelCatalog.ZIPFORMER -> if (enabled) SpeechModelCatalog.ZIPFORMER_TWO_PASS else model
        SpeechModelCatalog.PARAFORMER -> if (enabled) SpeechModelCatalog.TWO_PASS else model
        // SenseVoice / X-ASR / FireRedASR2 are complete standalone offline models and never self-correct.
        SpeechModelCatalog.SENSEVOICE, SpeechModelCatalog.XASR, SpeechModelCatalog.FIRERED_ASR2 -> model
        else -> error("不支持的语音模型：$model")
    }

    /**
     * 整句定稿 really changes one language's dictation: Chinese only, with a streaming preview +
     * correction/finalizer, or standalone SenseVoice / X-ASR. Paraformer / Zipformer alone,
     * FireRedASR2, and other languages ignore the switch.
     */
    fun wholeSentenceApplies(mode: String, chinese: Boolean): Boolean =
        chinese && (hasCorrection(mode) || primary(mode) in setOf(SpeechModelCatalog.SENSEVOICE, SpeechModelCatalog.XASR))

    /**
     * X-ASR (when downloaded) writes the final Chinese text wherever 整句定稿 applies:
     * - explicitly paired (`paraformer-xasr` / `zipformer-xasr` / standalone `xasr-zh-en-punct-int8`);
     * - legacy `paraformer-sensevoice` / `sensevoice` with 整句定稿 on and X-ASR downloaded.
     */
    fun xasrFinalizes(mode: String, chinese: Boolean, wholeSentenceOn: Boolean): Boolean =
        wholeSentenceOn && wholeSentenceApplies(mode, chinese)

    /** What decodes one language's dictation; the :asr service and every line of the voice settings page use this. */
    data class Pipeline(
        /** Shows words while speaking (Paraformer / Zipformer); null = text appears at each pause. */
        val preview: String?,
        /** Writes the final text: [SpeechModelCatalog.XASR], SenseVoice, or the primary model itself. */
        val finalizer: String,
        val wholeSentence: Boolean,
        val previewModel: PreviewModel = when (preview) {
            SpeechModelCatalog.PARAFORMER -> PreviewModel.PARAFORMER
            SpeechModelCatalog.ZIPFORMER -> PreviewModel.ZIPFORMER
            else -> PreviewModel.NONE
        },
        val finalModel: FinalModel = when {
            preview != null && finalizer == preview -> FinalModel.PREVIEW_ONLY
            finalizer == SpeechModelCatalog.SENSEVOICE -> FinalModel.SENSEVOICE
            finalizer == SpeechModelCatalog.XASR -> FinalModel.XASR
            finalizer == SpeechModelCatalog.FIRERED_ASR2 -> FinalModel.FIRERED_ASR2
            else -> FinalModel.PREVIEW_ONLY
        },
        val decisionPolicy: DecisionPolicy = DecisionPolicy.DIRECT,
    )

    fun pipeline(mode: String, chinese: Boolean, wholeSentenceOn: Boolean, xasrReady: Boolean): Pipeline {
        val primary = primary(mode)
        val previewModel = when (primary) {
            SpeechModelCatalog.PARAFORMER -> PreviewModel.PARAFORMER
            SpeechModelCatalog.ZIPFORMER -> PreviewModel.ZIPFORMER
            else -> PreviewModel.NONE
        }
        val finalizer = when {
            hasXasrFinalizer(mode) -> SpeechModelCatalog.XASR
            primary == SpeechModelCatalog.XASR -> SpeechModelCatalog.XASR
            xasrReady && xasrFinalizes(mode, chinese, wholeSentenceOn) -> SpeechModelCatalog.XASR
            !hasCorrection(mode) -> primary
            else -> SpeechModelCatalog.SENSEVOICE
        }
        val finalModel = when {
            previewModel != PreviewModel.NONE && finalizer == primary -> FinalModel.PREVIEW_ONLY
            finalizer == SpeechModelCatalog.SENSEVOICE -> FinalModel.SENSEVOICE
            finalizer == SpeechModelCatalog.XASR -> FinalModel.XASR
            finalizer == SpeechModelCatalog.FIRERED_ASR2 -> FinalModel.FIRERED_ASR2
            else -> FinalModel.PREVIEW_ONLY
        }
        val decisionPolicy = if (chinese && previewModel != PreviewModel.NONE && finalModel != FinalModel.PREVIEW_ONLY) {
            DecisionPolicy.SECOND_PASS_GATE
        } else {
            DecisionPolicy.DIRECT
        }
        return Pipeline(
            preview = previewModel.id,
            finalizer = finalizer,
            wholeSentence = (wholeSentenceOn && wholeSentenceApplies(mode, chinese)) ||
                (chinese && hasXasrFinalizer(mode)),
            previewModel = previewModel,
            finalModel = finalModel,
            decisionPolicy = decisionPolicy,
        )
    }

    /**
     * 「说完后」怎么定稿：语音页每种语言一组单选（2026-11-09 起代替「二次校正」两个开关 + 「整句定稿」开关）。
     * 每项只是已有存储值的一种组合，不新增偏好键、不破坏既有默认行为。
     */
    enum class Finish { NONE, SENSEVOICE, WHOLE }

    /** [mode] 能选的定稿方式；只剩 [Finish.NONE] 时（日语、只用 SenseVoice 的英文、FireRedASR2）页面不出单选。 */
    fun finishOptions(mode: String, chinese: Boolean): List<Finish> = buildList {
        add(Finish.NONE)
        if (supportsCorrection(mode)) add(Finish.SENSEVOICE)
        if (chinese && (supportsCorrection(mode) || primary(mode) in setOf(SpeechModelCatalog.SENSEVOICE, SpeechModelCatalog.XASR))) {
            add(Finish.WHOLE)
        }
    }

    /** 现在实际生效的定稿方式；与 [pipeline] 同一条规则。 */
    fun finish(mode: String, chinese: Boolean, wholeSentenceOn: Boolean): Finish = when {
        wholeSentenceOn && wholeSentenceApplies(mode, chinese) -> Finish.WHOLE
        hasXasrFinalizer(mode) && chinese -> Finish.WHOLE
        hasCorrection(mode) -> Finish.SENSEVOICE
        else -> Finish.NONE
    }

    /**
     * 选了 [finish] 后要存的值：新的模型组合，以及整句定稿开关（null = 不动；这个开关只影响中文）。
     * 当中文流式且 [xasrReady] = true 时，选 [Finish.WHOLE] 直接存独立 `paraformer-xasr` / `zipformer-xasr`，
     * 不再强制绑定或下载 SenseVoice。
     */
    fun applyFinish(mode: String, chinese: Boolean, finish: Finish, xasrReady: Boolean = false): Pair<String, Boolean?> = when (finish) {
        Finish.NONE -> withCorrection(mode, false) to
            (if (chinese && primary(mode) in setOf(SpeechModelCatalog.SENSEVOICE, SpeechModelCatalog.XASR)) false else null)
        Finish.SENSEVOICE -> withCorrection(mode, true) to (if (chinese) false else null)
        Finish.WHOLE -> when {
            chinese && supportsCorrection(mode) && (xasrReady || hasXasrFinalizer(mode)) ->
                withXasrFinalizer(mode) to true
            chinese && primary(mode) == SpeechModelCatalog.XASR -> SpeechModelCatalog.XASR to true
            else -> withCorrection(mode, true) to true
        }
    }

    fun displayName(model: String): String? = when (model) {
        SpeechModelCatalog.ZIPFORMER -> "Zipformer 中文"
        SpeechModelCatalog.PARAFORMER -> "Paraformer 中英"
        SpeechModelCatalog.SENSEVOICE -> "SenseVoice 多语言"
        SpeechModelCatalog.XASR -> "X-ASR 中英"
        SpeechModelCatalog.FIRERED_ASR2 -> "FireRedASR2 方言增强"
        else -> null
    }
}
