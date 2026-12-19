package com.kingzcheung.xime.speech

import com.kingzcheung.xime.model.*

/** Pinned official exports, independently available even if the original market is offline. */
object SpeechModelCatalog {
    const val ZIPFORMER = "zipformer-zh-int8"
    const val ZIPFORMER_TWO_PASS = "zipformer-sensevoice"
    const val PARAFORMER = "paraformer-zh-en-int8"
    const val SENSEVOICE = "sensevoice-multilingual-int8"
    const val FIRERED_ASR2 = "firered-asr2-ctc-zh-en-int8"
    const val TWO_PASS = "paraformer-sensevoice"
    /** 流式 Paraformer 预览 + X-ASR 离线定稿（独立于 SenseVoice，无需下载 SenseVoice）。 */
    const val PARAFORMER_XASR = "paraformer-xasr"
    /** 兼容历史 Zipformer 流式预览 + X-ASR 离线定稿。 */
    const val ZIPFORMER_XASR = "zipformer-xasr"
    /** 离线定稿模型：X-ASR 中英 Zipformer（自带标点）；可独立使用，也可接在流式预览后定稿。 */
    const val XASR = "xasr-zh-en-punct-int8"
    /** CyIME 自己 Release 里的原样转存（哈希与原站一致）：HuggingFace 和它的国内镜像都下不来时用。 */
    private const val RELEASE = "https://github.com/Cyletix/CyIME/releases/download/models/"
    val models = listOf(
        // Paraformer、SenseVoice 国内原来只有 hf-mirror 一条线路，两百多 MB 常常很慢：加 CyIME 魔搭仓库的同名副本
        // （和 Release `models` 逐字节相同，下载后仍按哈希校验；魔搭上还没有时 404，自动换下一条）。
        ModelInfo("paraformer-zh-en-int8", "Paraformer · 中英", "中英识别，边说边出字。", ModelCategory.ASR,
            versions = listOf(ModelVersion(version = "8e40c43232a1", size = "226.2 MB", files = listOf(
                ModelFile("decoder.int8.onnx", "https://huggingface.co/csukuangfj/sherpa-onnx-streaming-paraformer-bilingual-zh-en/resolve/8e40c43232a1c5c66c82111efc5820d3accca11b/decoder.int8.onnx", "f3cca9f77bb9d93c8fcbfb63ae617b6b1ee96818df3aa3b151c40658fe38594f", 71664561L,
                    mirrors = listOf(RELEASE + "paraformer-zh-en-int8-8e40c43232a1-decoder.int8.onnx", DownloadMirrors.CYIME_MODELSCOPE + "paraformer-zh-en-int8-8e40c43232a1-decoder.int8.onnx")),
                ModelFile("encoder.int8.onnx", "https://huggingface.co/csukuangfj/sherpa-onnx-streaming-paraformer-bilingual-zh-en/resolve/8e40c43232a1c5c66c82111efc5820d3accca11b/encoder.int8.onnx", "81a70226a8934e6ed92aa1d4fc486b428b5398e2f2619ed4897b7294cab90e9a", 165462184L,
                    mirrors = listOf(RELEASE + "paraformer-zh-en-int8-8e40c43232a1-encoder.int8.onnx", DownloadMirrors.CYIME_MODELSCOPE + "paraformer-zh-en-int8-8e40c43232a1-encoder.int8.onnx")),
                ModelFile("tokens.txt", "https://huggingface.co/csukuangfj/sherpa-onnx-streaming-paraformer-bilingual-zh-en/resolve/8e40c43232a1c5c66c82111efc5820d3accca11b/tokens.txt", "59aba8873a2ed1e122c25fee421e25f283b63290efbde85c1f01a853d83cb6e6", 75756L,
                    mirrors = listOf(RELEASE + "paraformer-zh-en-int8-8e40c43232a1-tokens.txt", DownloadMirrors.CYIME_MODELSCOPE + "paraformer-zh-en-int8-8e40c43232a1-tokens.txt"))
            )))),
        // 2026-10-30 回放：公开口语 CER 6.1 %（SenseVoice 整句 7.2 %），平板外放实测与豆包同为 5.6 %；只用于中文整句定稿。
        ModelInfo(XASR, "X-ASR 中英整句定稿", "推荐中文用户下载：离线自带标点，说完自动整句定稿，准确率接近在线豆包。", ModelCategory.ASR,
            versions = listOf(ModelVersion(version = "2026-06-03", size = "136.4MB",
                archiveUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-x-asr-zipformer-transducer-zh-en-punct-int8-2026-06-03.tar.bz2", sha256 = "5d02c36d7b44e886b7c8f0d8e051f8713acab96c264bb6ef9e718be39a6a2224",
                archiveMirrors = listOf(DownloadMirrors.CYIME_MODELSCOPE + "sherpa-onnx-x-asr-zipformer-transducer-zh-en-punct-int8-2026-06-03.tar.bz2"),
                files = listOf(
                    ModelFile("encoder-epoch-99-avg-1.int8.onnx", "", "", 0L),
                    ModelFile("decoder-epoch-99-avg-1.onnx", "", "", 0L),
                    ModelFile("joiner-epoch-99-avg-1.int8.onnx", "", "", 0L),
                    ModelFile("tokens.txt", "", "", 0L),
                )))),
        ModelInfo(FIRERED_ASR2, "FireRedASR2 方言增强", "支持普通话、英文及 20 多种中文方言，停顿后出字；约 740 MB，建议大内存设备按需下载。", ModelCategory.ASR,
            versions = listOf(ModelVersion(version = "423be1acfdc5", size = "740.0 MB", files = listOf(
                ModelFile("model.int8.onnx", "https://huggingface.co/csukuangfj2/sherpa-onnx-fire-red-asr2-ctc-zh_en-int8-2026-02-25/resolve/423be1acfdc5d8aaa5a485fb6263fe4ea8570b06/model.int8.onnx", "ca3dbabd82170110cc0b343c2890866d449984bc9cd92b9a18371ff80a81bb99", 775861420L),
                ModelFile("tokens.txt", "https://huggingface.co/csukuangfj2/sherpa-onnx-fire-red-asr2-ctc-zh_en-int8-2026-02-25/resolve/423be1acfdc5d8aaa5a485fb6263fe4ea8570b06/tokens.txt", "1bc613de2112d257e61a349c3e72d1b1a9cf19c33d3ca954197ad2171e5ea07b", 79172L),
            )))),
        ModelInfo("sensevoice-multilingual-int8", "SenseVoice · 多语言", "支持中英日粤韩，停顿后出字；可独立识别，也可为流式模型二次校正。", ModelCategory.ASR,
            versions = listOf(ModelVersion(version = "2365baeacb50", size = "228.5 MB", files = listOf(
                ModelFile("model.int8.onnx", "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/2365baeacb507f821a0c8120fcee3d484dba7a07/model.int8.onnx", "c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51", 239233841L,
                    mirrors = listOf(RELEASE + "sensevoice-multilingual-int8-2365baeacb50-model.int8.onnx", DownloadMirrors.CYIME_MODELSCOPE + "sensevoice-multilingual-int8-2365baeacb50-model.int8.onnx")),
                ModelFile("tokens.txt", "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/2365baeacb507f821a0c8120fcee3d484dba7a07/tokens.txt", "f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc", 315894L,
                    mirrors = listOf(RELEASE + "sensevoice-multilingual-int8-2365baeacb50-tokens.txt", DownloadMirrors.CYIME_MODELSCOPE + "sensevoice-multilingual-int8-2365baeacb50-tokens.txt"))
            )))),
    )
}
