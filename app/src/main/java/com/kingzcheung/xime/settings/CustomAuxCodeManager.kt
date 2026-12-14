package com.kingzcheung.xime.settings

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** 用户导入的自定义双拼辅助码条目元数据。 */
data class CustomAuxCodeEntry(
    val id: String,
    val title: String,
    val schemaId: String,
    val entryCount: Int,
    val skippedCount: Int = 0,
    val example: String = "",
)

/** 辅助码文本解析结果（已完成合法性过滤与去重）。 */
data class ParsedAuxCodeTable(
    val entries: List<Pair<String, String>>,
    val skippedCount: Int,
    val example: String,
)

/**
 * 自定义双拼辅助码管理器：
 * - 支持导入主流社区格式：`字<Tab>码`、`字=码`、`字<空格>码` 以及 Rime `.dict.yaml`；
 * - 自动剔除非法编码字符（如 `*`、私用区乱码）与重复条目，并写入 Rime 依赖词表与方案文件；
 * - 生成的方案 ID 统一以 [SpellingPatches.AUX_SCHEMA_PREFIX] 开头，不出现在普通方案列表里，
 *   并在选中时自动纳入双拼方案的 `schema/dependencies` 与 `lua_filter@*search@...`。
 */
object CustomAuxCodeManager {
    const val PREF_KEY = "custom_aux_codes_v1"
    const val CUSTOM_ID_PREFIX = "custom_"
    private const val MAX_IMPORT_BYTES = 8L * 1024L * 1024L

    private val SAMPLE_PREFERRED_CHARS = listOf("好", "我", "的", "中", "人", "是", "在")

    fun list(context: Context): List<CustomAuxCodeEntry> {
        val raw = SettingsPreferences.getPrefsPublic(context).getString(PREF_KEY, null).orEmpty()
        return decodeList(raw)
    }

    fun find(context: Context, id: String?): CustomAuxCodeEntry? {
        if (id.isNullOrBlank()) return null
        return list(context).firstOrNull { it.id == id }
    }

    internal fun encodeList(items: List<CustomAuxCodeEntry>): String {
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("schemaId", item.schemaId)
                    put("entryCount", item.entryCount)
                    put("skippedCount", item.skippedCount)
                    put("example", item.example)
                },
            )
        }
        return arr.toString()
    }

    internal fun decodeList(raw: String?): List<CustomAuxCodeEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val title = obj.optString("title").trim()
                    val schemaId = obj.optString("schemaId").trim()
                    if (id.isEmpty() || title.isEmpty() || !schemaId.startsWith(SpellingPatches.AUX_SCHEMA_PREFIX)) continue
                    add(
                        CustomAuxCodeEntry(
                            id = id,
                            title = title,
                            schemaId = schemaId,
                            entryCount = obj.optInt("entryCount", 0).coerceAtLeast(0),
                            skippedCount = obj.optInt("skippedCount", 0).coerceAtLeast(0),
                            example = obj.optString("example").trim(),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveList(context: Context, items: List<CustomAuxCodeEntry>) {
        SettingsPreferences.getPrefsPublic(context).edit().putString(PREF_KEY, encodeList(items)).apply()
    }

    internal fun sanitizeTitle(rawName: String?): String {
        val stripped = rawName.orEmpty()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .removeSuffix(".dict.yaml")
            .removeSuffix(".schema.yaml")
            .removeSuffix(".yaml")
            .removeSuffix(".yml")
            .removeSuffix(".txt")
            .removeSuffix(".tsv")
            .trim()
            .replace(Regex("[\\r\\n\\t]+"), " ")
        return stripped.take(24).ifEmpty { "自定义辅助码" }
    }

    /**
     * 解析辅助码纯文本：
     * - 跳过空行、`#` 注释行与 Rime dict.yaml 的 `---` .. `...` 头部；
     * - 支持 `字\t码`、`字=码`、`字 码`（以及 `字\t码\t权重`），一行多码支持用空格/分号/逗号分隔；
     * - 仅接受纯 ASCII 小写字母（1..6 位）编码，过滤损坏字（`\uFFFD`）与私用区乱码。
     */
    internal fun parseAuxCodeText(rawText: String): Result<ParsedAuxCodeTable> = runCatching {
        val text = rawText.removePrefix("\uFEFF")
        val lines = text.lineSequence()
        var inYamlHeader = false
        var seenContent = false
        var skipped = 0
        val seenPairs = LinkedHashSet<Pair<String, String>>()
        val sampleMap = LinkedHashMap<String, String>()

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            if (!seenContent && trimmed == "---") {
                inYamlHeader = true
                continue
            }
            if (inYamlHeader) {
                if (trimmed == "...") {
                    inYamlHeader = false
                    seenContent = true
                }
                continue
            }
            seenContent = true

            val (charPart, codePart) = splitAuxLine(trimmed) ?: run {
                skipped++
                continue
            }
            if (!isValidAuxText(charPart)) {
                skipped++
                continue
            }
            val codeTokens = codePart
                .split(Regex("[\\s,;，；/]+"))
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
            if (codeTokens.isEmpty()) {
                skipped++
                continue
            }
            var lineValid = false
            for (code in codeTokens) {
                if (isValidAuxCode(code)) {
                    seenPairs.add(charPart to code)
                    sampleMap.putIfAbsent(charPart, code)
                    lineValid = true
                } else {
                    skipped++
                }
            }
            if (!lineValid && codeTokens.isEmpty()) {
                skipped++
            }
        }

        require(seenPairs.isNotEmpty()) {
            "未识别到有效的辅助码条目，请确认文件为「字<Tab>辅助码」或「字=辅助码」纯文本"
        }

        val samples = buildList {
            for (ch in SAMPLE_PREFERRED_CHARS) {
                val c = sampleMap[ch]
                if (c != null) add("“$ch”=$c")
                if (size >= 2) break
            }
            if (isEmpty()) {
                val first = seenPairs.first()
                add("“${first.first}”=${first.second}")
            }
        }
        val example = buildString {
            append("共 ${seenPairs.size} 条")
            if (samples.isNotEmpty()) {
                append("，如")
                append(samples.joinToString("、"))
            }
        }
        ParsedAuxCodeTable(
            entries = seenPairs.toList(),
            skippedCount = skipped,
            example = example,
        )
    }

    private fun splitAuxLine(line: String): Pair<String, String>? {
        val tabIdx = line.indexOf('\t')
        if (tabIdx > 0) {
            val left = line.substring(0, tabIdx).trim()
            val rest = line.substring(tabIdx + 1).trim()
            val codeCol = rest.substringBefore('\t').trim()
            return if (left.isNotEmpty() && codeCol.isNotEmpty()) left to codeCol else null
        }
        val eqIdx = line.indexOf('=')
        if (eqIdx > 0) {
            val left = line.substring(0, eqIdx).trim()
            val right = line.substring(eqIdx + 1).trim()
            return if (left.isNotEmpty() && right.isNotEmpty()) left to right else null
        }
        val spIdx = line.indexOf(' ')
        if (spIdx > 0) {
            val left = line.substring(0, spIdx).trim()
            val right = line.substring(spIdx + 1).trim()
            return if (left.isNotEmpty() && right.isNotEmpty()) left to right else null
        }
        return null
    }

    private fun isValidAuxText(text: String): Boolean {
        if (text.isEmpty()) return false
        val cpCount = text.codePointCount(0, text.length)
        if (cpCount !in 1..4) return false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (cp == 0xFFFD || cp <= 0x20 || cp in 0xE000..0xF8FF) return false
            i += Character.charCount(cp)
        }
        return true
    }

    private fun isValidAuxCode(code: String): Boolean {
        if (code.length !in 1..6) return false
        return code.all { it in 'a'..'z' }
    }

    internal fun renderDictYaml(schemaId: String, title: String, entries: List<Pair<String, String>>): String {
        val sb = StringBuilder(entries.size * 10 + 160)
        sb.append("# Rime dictionary\n")
        sb.append("# encoding: utf-8\n")
        sb.append("# Custom auxiliary code: ").append(title).append('\n')
        sb.append("---\n")
        sb.append("name: ").append(schemaId).append('\n')
        sb.append("version: \"1.0\"\n")
        sb.append("sort: original\n")
        sb.append("columns:\n")
        sb.append("  - text\n")
        sb.append("  - code\n")
        sb.append("...\n")
        for ((ch, code) in entries) {
            sb.append(ch).append('\t').append(code).append('\n')
        }
        return sb.toString()
    }

    internal fun renderSchemaYaml(schemaId: String, title: String): String {
        val safeTitle = title.replace("\"", "\\\"")
        return """
            # Rime schema
            # encoding: utf-8
            schema:
              schema_id: $schemaId
              name: "$safeTitle"
              version: "1.0"
              description: |
                用户导入的双拼辅助码码表，仅用于筛选候选。

            engine:
              processors:
                - speller
                - selector
                - navigator
                - express_editor
              segmentors:
                - abc_segmentor
              translators:
                - table_translator

            speller:
              alphabet: zyxwvutsrqponmlkjihgfedcba

            translator:
              dictionary: $schemaId
              enable_user_dict: false
              enable_sentence: false
              enable_completion: true
        """.trimIndent() + "\n"
    }

    fun importFromUri(
        context: Context,
        uri: Uri,
        rimeDir: File = SchemaManager.getRimeDir(context),
    ): Result<CustomAuxCodeEntry> = runCatching {
        val displayName = resolveDisplayName(context, uri)
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(32 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                require(total <= MAX_IMPORT_BYTES) { "文件过大（上限 8 MB），请选择纯文本辅助码表" }
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } ?: error("无法读取所选文件")
        importFromText(
            context = context,
            displayName = displayName,
            rawText = rawBytes.toString(Charsets.UTF_8),
            rimeDir = rimeDir,
        ).getOrThrow()
    }

    internal fun importFromText(
        context: Context,
        displayName: String?,
        rawText: String,
        rimeDir: File = SchemaManager.getRimeDir(context),
    ): Result<CustomAuxCodeEntry> = runCatching {
        val parsed = parseAuxCodeText(rawText).getOrThrow()
        val baseTitle = sanitizeTitle(displayName)
        val existing = list(context)
        val existingTitles = existing.mapTo(HashSet()) { it.title }
        var finalTitle = baseTitle
        var suffix = 2
        while (finalTitle in existingTitles) {
            finalTitle = "${baseTitle.take(20)} ($suffix)"
            suffix++
        }
        val token = UUID.randomUUID().toString().replace("-", "").take(8)
        val id = "$CUSTOM_ID_PREFIX$token"
        val schemaId = "${SpellingPatches.AUX_SCHEMA_PREFIX}$id"

        rimeDir.mkdirs()
        writeAtomically(File(rimeDir, "$schemaId.dict.yaml"), renderDictYaml(schemaId, finalTitle, parsed.entries))
        writeAtomically(File(rimeDir, "$schemaId.schema.yaml"), renderSchemaYaml(schemaId, finalTitle))

        val entry = CustomAuxCodeEntry(
            id = id,
            title = finalTitle,
            schemaId = schemaId,
            entryCount = parsed.entries.size,
            skippedCount = parsed.skippedCount,
            example = parsed.example,
        )
        saveList(context, existing + entry)
        entry
    }

    fun delete(
        context: Context,
        id: String,
        rimeDir: File = SchemaManager.getRimeDir(context),
    ): Boolean {
        val existing = list(context)
        val target = existing.firstOrNull { it.id == id } ?: return false
        File(rimeDir, "${target.schemaId}.dict.yaml").delete()
        File(rimeDir, "${target.schemaId}.schema.yaml").delete()
        val buildDir = File(rimeDir, "build")
        if (buildDir.isDirectory) {
            buildDir.listFiles().orEmpty()
                .filter { it.name.startsWith("${target.schemaId}.") }
                .forEach { it.delete() }
        }
        saveList(context, existing.filterNot { it.id == id })
        if (SpellingPatches.selectedAuxCodeId(context) == id) {
            SpellingPatches.setAuxCodeId(context, null)
        }
        return true
    }

    fun hasFiles(entry: CustomAuxCodeEntry, rimeDir: File): Boolean =
        File(rimeDir, "${entry.schemaId}.schema.yaml").isFile &&
            File(rimeDir, "${entry.schemaId}.dict.yaml").isFile

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
    }

    private fun writeAtomically(dest: File, content: String) {
        val temp = File(dest.parentFile, ".tmp_${dest.name}")
        try {
            temp.writeText(content, Charsets.UTF_8)
            if (dest.exists()) dest.delete()
            check(temp.renameTo(dest)) { "写入辅助码文件失败：${dest.name}" }
        } finally {
            if (temp.exists()) temp.delete()
        }
    }
}
