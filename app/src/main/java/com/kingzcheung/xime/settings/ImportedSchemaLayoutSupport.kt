package com.kingzcheung.xime.settings

import android.content.Context
import java.io.File

/**
 * 导入输入方案接通「自定义布局」的安全体检与按需关联管理。
 *
 * - 无合并键自定义布局（仅换字母位/调单键宽）：不修改 Rime 方案，零风险，所有 26 键导入方案均可直接用。
 * - 含合并键自定义布局（双字母合键）：必须通过静态安全体检（不占大写字母、具标准 speller/algebra、非形码/辅助码复合方案），
 *   高风险方案一律拦截，防止破坏大写英文混输、辅助码或多子方案联动。
 */
object ImportedSchemaLayoutSupport {
    const val PREF_KEY = "imported_merged_layout_encodings"
    const val MODE_NONE = ""
    const val MODE_DOUBLE_PINYIN = "double_pinyin"
    const val MODE_PINYIN = "pinyin"

    data class AuditResult(
        val schemaId: String,
        val name: String,
        val safeForMerged: Boolean,
        val blockReason: String? = null,
        val declaredDoublePinyin: Boolean = false,
        val usesSemicolon: Boolean = false,
    )

    private val KNOWN_RISKY_PREFIXES = listOf(
        "wanxiang", "wubi", "cangjie", "stroke", "sb", "huma", "tiger", "xupro", "flypy",
    )

    /** 静态体检一份导入方案是否允许接入「含合并键自定义布局」。纯函数，支持 JVM 单测。 */
    fun audit(schemaId: String, schemaText: String, customYamlText: String? = null): AuditResult {
        val body = schemaText.trimStart('\uFEFF')
        val block = SchemaManager.extractSchemaBlock(body)
        val entry = block?.let {
            runCatching { SchemaManager.yaml.decodeFromString(SchemaYaml.serializer(), it).schema }.getOrNull()
        }
        val name = entry?.name?.takeIf { it.isNotBlank() } ?: schemaId

        if (body.startsWith(DoublePinyinScheme.GENERATED_MARK)) {
            return AuditResult(schemaId, name, safeForMerged = false, blockReason = "系统生成的派生方案，不重复派生")
        }
        if (entry != null && entry.schemaId.isNotBlank() && entry.schemaId != schemaId) {
            return AuditResult(schemaId, name, safeForMerged = false, blockReason = "方案 ID 与文件名不一致")
        }
        val lang = entry?.language?.trim()?.lowercase()
        if (lang != null && !lang.startsWith("zh")) {
            return AuditResult(schemaId, name, safeForMerged = false, blockReason = "非中文方案，暂不支持合并键布局")
        }
        val declaredDp = entry?.inputScheme?.trim() == InputScheme.DOUBLE_PINYIN.id

        val spellerSection = Regex("(?ms)^speller:\\r?\\n.*?(?=^[a-zA-Z_][a-zA-Z_0-9]*:|\\z)").find(body)?.value
        val combinedText = if (customYamlText.isNullOrBlank()) body else "$body\n$customYamlText"
        val lowerId = schemaId.lowercase()

        // 1. 已知形码 / 顶功 / 多子方案复合包（如万象 Pro）直接拦截
        if (!declaredDp && KNOWN_RISKY_PREFIXES.any { lowerId == it || lowerId.startsWith("${it}_") }) {
            return AuditResult(
                schemaId, name, safeForMerged = false,
                blockReason = "该方案含辅助码、大写混输或形码/顶功规则，暂不支持合并键（仍可用无合并键布局）",
            )
        }

        // 2. 必须有 speller 与 algebra，排除纯码表/形码方案
        val hasAlgebra = (spellerSection?.contains("algebra:") == true) ||
            combinedText.contains("speller/algebra")
        if (spellerSection == null || !hasAlgebra) {
            return AuditResult(
                schemaId, name, safeForMerged = false,
                blockReason = "方案缺少拼写运算规则（多为形码/码表方案），暂不支持合并键（仍可用无合并键布局）",
            )
        }

        // 3. alphabet 占用大写 A-Z：与合并键大写歧义代表码直接冲突
        val alphabetLine = Regex("(?m)^\\s+alphabet:\\s*(.+)$").find(spellerSection)?.groupValues?.get(1).orEmpty()
        val hasUppercaseAlphabet = alphabetLine.any { it in 'A'..'Z' }
        if (hasUppercaseAlphabet) {
            return AuditResult(
                schemaId, name, safeForMerged = false,
                blockReason = "方案字母表已占用大写字母（如英文混输/辅助码），与合并键冲突（仍可用无合并键布局）",
            )
        }

        // 4. 辅助码规则检测（直接辅助/间接辅助）
        if (combinedText.contains("wanxiang_algebra:") || combinedText.contains("直接辅助") || combinedText.contains("间接辅助")) {
            return AuditResult(
                schemaId, name, safeForMerged = false,
                blockReason = "方案含辅助码或多子方案联动，暂不支持合并键（仍可用无合并键布局）",
            )
        }

        val usesSemicolon = alphabetLine.contains(';')
        return AuditResult(
            schemaId = schemaId,
            name = name,
            safeForMerged = true,
            blockReason = null,
            declaredDoublePinyin = declaredDp,
            usesSemicolon = usesSemicolon,
        )
    }

    fun parseModes(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = linkedMapOf<String, String>()
        raw.lineSequence().forEach { line ->
            val tab = line.indexOf('\t')
            if (tab > 0 && tab < line.length - 1) {
                val id = line.substring(0, tab).trim()
                val mode = line.substring(tab + 1).trim()
                if (id.isNotEmpty() && (mode == MODE_DOUBLE_PINYIN || mode == MODE_PINYIN)) {
                    out[id] = mode
                }
            }
        }
        return out
    }

    fun encodeModes(modes: Map<String, String>): String =
        modes.entries
            .filter { (id, mode) -> id.isNotBlank() && (mode == MODE_DOUBLE_PINYIN || mode == MODE_PINYIN) }
            .sortedBy { it.key }
            .joinToString("\n") { (id, mode) -> "$id\t$mode" }

    fun loadModes(context: Context): Map<String, String> =
        parseModes(SettingsPreferences.getPrefsPublic(context).getString(PREF_KEY, null))

    fun setMode(context: Context, schemaId: String, mode: String) {
        val current = loadModes(context).toMutableMap()
        if (mode == MODE_DOUBLE_PINYIN || mode == MODE_PINYIN) {
            current[schemaId] = mode
        } else {
            current.remove(schemaId)
        }
        SettingsPreferences.getPrefsPublic(context).edit()
            .putString(PREF_KEY, encodeModes(current))
            .apply()
        DoublePinyinSchemes.syncLayouts(context)
        com.kingzcheung.xime.rime.SchemaChangeApplier.request(context)
    }

    /** 扫描 rime 目录中全部用户导入的外部方案并输出安全体检清单。 */
    fun scanExternalSchemas(context: Context): List<AuditResult> {
        val rimeDir = SchemaManager.getRimeDir(context)
        return rimeDir.listFiles { f -> f.isFile && f.name.endsWith(".schema.yaml") }
            .orEmpty()
            .sortedBy { it.name }
            .mapNotNull { file ->
                val id = file.name.removeSuffix(".schema.yaml")
                if (DoublePinyinScheme.splitLayoutVariant(id) != null ||
                    SchemaLanguageChoice.isAppProvided(context, id) ||
                    CustomKeyboardLayouts.isCustom(id)
                ) return@mapNotNull null
                val text = runCatching { file.readText() }.getOrNull() ?: return@mapNotNull null
                if (text.trimStart('\uFEFF').startsWith(DoublePinyinScheme.GENERATED_MARK)) return@mapNotNull null
                val customFile = File(rimeDir, "$id.custom.yaml")
                val customText = customFile.takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }
                audit(id, text, customText)
            }
    }
}
