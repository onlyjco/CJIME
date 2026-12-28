package com.kingzcheung.xime.ocr

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Core
import org.opencv.imgproc.Imgproc
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Offline OCR lives in :ocr; its single worker never competes with the IME input queue. */
internal object DocumentOcrEngine {
    suspend fun recognize(context: Context, bitmap: Bitmap): String {
        currentCoroutineContext().ensureActive()
        return Session(context).use { it.recognize(bitmap) }
    }

    class Session(context: Context) : AutoCloseable {
        private val engine: DocumentOcrPipeline
        /** 映射在安装包上的模型跟会话同生命周期引用着，不让映射先被回收。 */
        private val source: OcrModelFiles.Source
        init {
            // OpenCV 和模型一样按需下载：没下载时与缺模型一样提示下载。
            if (!OcrEngine.available(context)) throw OcrModelMissingException()
            check(OcrEngine.load(context)) { "Cannot load OCR image processing" }
            Core.setNumThreads(1)
            // 默认按需下载；若打包时内置了未压缩模型则直接映射 assets（见 OcrModelFiles）。
            source = OcrModelFiles.prepare(context) ?: throw OcrModelMissingException()
            engine = when (val model = source) {
                is OcrModelFiles.Source.Packaged -> DocumentOcrPipeline(model.detection, model.recognition, model.characters)
                is OcrModelFiles.Source.Directory -> {
                    fun file(name: String): String = File(model.dir, name).absolutePath
                    DocumentOcrPipeline(
                        file(OcrModelFiles.DETECTION), file(OcrModelFiles.RECOGNITION), file(OcrModelFiles.CHARACTERS),
                    )
                }
            }
        }
        /** [table] lays the text out as a table in that format; null keeps plain text. */
        fun recognize(bitmap: Bitmap, table: OcrTableLayout.Format? = null): String {
            if (OcrFrameQuality.assess(bitmap) != OcrFrameQuality.Verdict.READY) return ""
            val rgba = Mat()
            val bgr = Mat()
            return try {
                Utils.bitmapToMat(bitmap, rgba)
                Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
                if (table != null) engine.recognizeTable(bgr, table)
                else DocumentOcrPipeline.assemble(engine.recognize(bgr))
            } finally { bgr.release(); rgba.release() }
        }
        override fun close() { engine.close() }
    }
}

internal fun saveOcrDraft(context: Context, text: String): com.kingzcheung.xime.clipboard.ClipboardDraftSaveResult {
    if (text.isBlank()) return com.kingzcheung.xime.clipboard.ClipboardDraftSaveResult.EMPTY_TEXT
    val manager = com.kingzcheung.xime.clipboard.ClipboardManager.getInstance(context)
    manager.copyToSystemClipboard(text)
    manager.addItem(text)
    return com.kingzcheung.xime.clipboard.ClipboardDraftSaveResult.SAVED
}
