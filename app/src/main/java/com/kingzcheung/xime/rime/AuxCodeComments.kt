package com.kingzcheung.xime.rime

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import com.kingzcheung.xime.settings.CandidateCommentContent
import com.kingzcheung.xime.settings.CandidateCommentMode
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.SpellingPatches
import com.kingzcheung.xime.util.FileLogger
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * 候选注释的「辅助码」模式：
 * - 支持所有内置辅助码（自然码、小鹤）与用户导入的外部 `.txt` 辅助码表（优先读 `rimeDir/$schema.dict.yaml`，不存在再退回内置 assets）；
 * - 仅对 1～3 字纯汉字词标注辅助码（单字列全码，2～3 字词每字取首码以空格拼接；含非汉字或 4 字以上长句不标）；
 * - 未选辅助码表时保留 Rime 方案原注释（例如外部方案自带的 `fuzhu_hint`）；
 * - 选中「辅助码」注释模式时，候选旁优先显示辅助码注释，不被拼音纠错覆盖（顶部编码预览仍正常标红）。
 */
internal object AuxCodeComments {
    private const val TAG = "AuxCodeComments"
    private const val MAX_WORD_CODEPOINTS = 3

    private val revisionState = mutableIntStateOf(0)
    @Volatile private var table: Map<String, List<String>>? = null
    @Volatile private var loadedKey: Pair<String, Long>? = null
    @Volatile private var activeMode = false
    private val loading = AtomicBoolean(false)

    /** 辅助码注释状态或码表变动时递增，驱动候选栏、展开页与实体键盘浮条重组。 */
    val revision: Int get() = revisionState.intValue

    /** 用户当前是否处于「候选注释内容 = 辅助码」模式（未隐藏）。 */
    val prefersOverCorrection: Boolean get() = activeMode

    /** 仅当「辅助码」模式开启且码表已加载时由本地形码表接管；未选码表时保留方案原注释。 */
    val isActive: Boolean get() = activeMode && table != null

    fun prepare(context: Context) {
        val wanted = SettingsPreferences.candidateCommentContent(context) == CandidateCommentContent.AUX_CODE &&
            SettingsPreferences.candidateCommentMode(context) != CandidateCommentMode.HIDE
        val rimeDir = SchemaManager.getRimeDir(context)
        val schema = if (wanted) SpellingPatches.selectedAuxCode(context, rimeDir)?.schemaId else null
        if (!wanted || schema == null) {
            if (activeMode != wanted || table != null || loadedKey != null) {
                table = null
                loadedKey = null
                activeMode = wanted
                revisionState.intValue++
            }
            return
        }
        val localDict = File(rimeDir, "$schema.dict.yaml")
        val stamp = if (localDict.isFile) localDict.lastModified() * 31L + localDict.length() else 0L
        val targetKey = schema to stamp
        if (activeMode != true) {
            activeMode = true
            revisionState.intValue++
        }
        if (loadedKey == targetKey && table != null) return
        if (!loading.compareAndSet(false, true)) return
        val app = context.applicationContext
        thread(name = "aux-code-comments", isDaemon = true) {
            try {
                val appRimeDir = SchemaManager.getRimeDir(app)
                val file = File(appRimeDir, "$schema.dict.yaml")
                val loaded = AuxCodeTables.readShapes(
                    open = { rel -> if (file.isFile) file.inputStream() else app.assets.open(rel) },
                    shapeSchema = schema,
                )
                val stillWanted = SettingsPreferences.candidateCommentContent(app) == CandidateCommentContent.AUX_CODE &&
                    SettingsPreferences.candidateCommentMode(app) != CandidateCommentMode.HIDE &&
                    SpellingPatches.selectedAuxCode(app, appRimeDir)?.schemaId == schema
                if (stillWanted) {
                    table = loaded
                    loadedKey = targetKey
                    activeMode = true
                } else {
                    table = null
                    loadedKey = null
                    activeMode = SettingsPreferences.candidateCommentContent(app) == CandidateCommentContent.AUX_CODE &&
                        SettingsPreferences.candidateCommentMode(app) != CandidateCommentMode.HIDE
                }
                revisionState.intValue++
            } catch (error: Exception) {
                FileLogger.w(TAG, "辅助码注释表加载失败：$schema - ${error.message}")
            } finally {
                loading.set(false)
            }
        }
    }

    fun annotate(texts: List<String>, comments: List<String>): List<String> =
        if (!activeMode) comments else annotate(table, texts, comments)

    fun annotate(text: String, comment: String): String =
        if (!activeMode) comment else annotate(table, listOf(text), listOf(comment)).first()

    internal fun annotate(shapes: Map<String, List<String>>?, texts: List<String>, comments: List<String>): List<String> {
        if (shapes == null) return comments
        return texts.mapIndexed { index, text ->
            val note = comments.getOrNull(index).orEmpty()
            if (note == "时间戳") note else hintFor(shapes, text).orEmpty()
        }
    }

    internal fun hintFor(shapes: Map<String, List<String>>, text: String): String? {
        if (text.isEmpty() || text.any { it.code < 0x80 }) return null
        val count = text.codePointCount(0, text.length)
        if (count == 1) return shapes[text]?.joinToString("/")?.takeIf { it.isNotEmpty() }
        if (count > MAX_WORD_CODEPOINTS) return null
        val parts = ArrayList<String>(count)
        var offset = 0
        while (offset < text.length) {
            val cp = text.codePointAt(offset)
            val len = Character.charCount(cp)
            val code = shapes[text.substring(offset, offset + len)]?.firstOrNull() ?: return null
            parts += code
            offset += len
        }
        return parts.joinToString(" ")
    }
}
