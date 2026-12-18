package com.kingzcheung.xime.rime

import android.content.Context
import com.kingzcheung.xime.settings.SchemaManager
import java.io.File
import java.io.InputStream
import java.util.TreeMap

/**
 * 句中直接辅助码表生成器：把 Rime 辅助码词表（`字<Tab>形码`）翻成引擎 `cyime_aux_auto`
 * 所需的 `形码<Tab>字列表` 文本。
 *
 * - 支持内置码表（自然码、小鹤、首右 2.0、首右 Plus）和用户导入的自定义码表（[com.kingzcheung.xime.settings.CustomAuxCodeManager]）：
 *   优先读 `rimeDir/$shapeSchema.dict.yaml`，不存在再退回 `assets/rime_chinese/$shapeSchema.dict.yaml`。
 * - 14 键与自建合并键布局统一按 CJIME 规则：点按送大写代表字母、左右滑/长按送小写精确字母，
 *   码表同时索引精确小写与合并大写，并写 `#14\n` 标头通知引擎允许大写合并键。
 * - 全拼直接辅助写 `#qp\n` 标头，由引擎 `ScriptTranslator::WithFullPinyinAutoAux` 只认完整拼音 + 2 码形码。
 */
internal object AuxCodeTables {
    /** 内置 14 键合并键分组（与 `DoublePinyinScheme.K14_GROUPS` 保持一致）。 */
    val K14_GROUPS: List<String> = listOf(
        "qw", "er", "ty", "ui", "op", "as", "df", "gh", "jk", "zx", "cv", "bn",
    )

    fun directTable(
        context: Context,
        shapeSchema: String,
        groups: List<String> = emptyList(),
        fullPinyin: Boolean = false,
        rimeDir: File = SchemaManager.getRimeDir(context),
    ): ByteArray {
        val localDict = File(rimeDir, "$shapeSchema.dict.yaml")
        val open: (String) -> InputStream = { rel ->
            if (localDict.isFile) localDict.inputStream() else context.assets.open(rel)
        }
        return directTable(open, shapeSchema, groups, fullPinyin)
    }

    fun directTable(
        open: (String) -> InputStream,
        shapeSchema: String,
        groups: List<String> = emptyList(),
        fullPinyin: Boolean = false,
    ): ByteArray {
        val shapes = readShapes(open, shapeSchema)
        return autoTable(shapes, groups, fullPinyin).toByteArray(Charsets.UTF_8)
    }

    internal fun autoTable(
        shapes: Map<String, List<String>>,
        groups: List<String> = emptyList(),
        fullPinyin: Boolean = false,
    ): String {
        if (shapes.isEmpty()) return ""
        val mergedGroups = groups.filter { it.length > 1 }
        val hasMerged = !fullPinyin && mergedGroups.isNotEmpty()
        val keys = ('a'..'z').associateWith { letter ->
            val group = if (hasMerged) mergedGroups.firstOrNull { letter in it } else null
            if (group == null) letter.toString() else "$letter${group[0].uppercaseChar()}"
        }
        val byCode = TreeMap<String, StringBuilder>()
        for ((char, codes) in shapes) {
            val added = HashSet<String>(8)
            fun appendOnce(key: String) {
                if (added.add(key)) byCode.getOrPut(key) { StringBuilder() }.append(char)
            }
            for (code in codes) {
                if (code.isEmpty()) continue
                val firstChoices = keys[code[0]] ?: continue
                for (first in firstChoices) {
                    appendOnce(first.toString())
                    if (code.length >= 2) {
                        val secondChoices = keys[code[1]] ?: continue
                        for (second in secondChoices) appendOnce("$first$second")
                    }
                }
            }
        }
        return buildString {
            if (fullPinyin) append("#qp\n") else if (hasMerged) append("#14\n")
            for ((code, chars) in byCode) {
                append(code).append('\t').append(chars).append('\n')
            }
        }
    }

    internal fun readShapes(open: (String) -> InputStream, shapeSchema: String): Map<String, List<String>> {
        val shapes = HashMap<String, MutableList<String>>(16384)
        open("rime_chinese/$shapeSchema.dict.yaml").bufferedReader().useLines { lines ->
            lines.forEach { rawLine ->
                val line = rawLine.trimEnd('\r')
                val f = line.split('\t', limit = 3)
                if (f.size >= 2 && f[0].codePointCount(0, f[0].length) == 1 &&
                    f[1].isNotEmpty() && f[1].all { it in 'a'..'z' }
                ) {
                    shapes.getOrPut(f[0]) { ArrayList(1) }.add(f[1])
                }
            }
        }
        return shapes
    }
}
