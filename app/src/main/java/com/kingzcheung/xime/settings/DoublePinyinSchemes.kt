package com.kingzcheung.xime.settings

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 首道、自然码等内置键位表和用户自定义的双拼方案（键位表 custom-double-pinyin.json 是唯一来源）。
 * Rime 方案（26 键、九键、14 键）和中英混输词表每次初始化时由已部署的小鹤双拼方案重新生成；不删除词库和学习记录。
 */
object DoublePinyinSchemes {
    private const val TAG = "DoublePinyinSchemes"
    const val FILE = "custom-double-pinyin.json"
    private const val BASE = "double_pinyin_flypy"

    fun isGenerated(id: String) = isT9(id) || isK14(id) || isBuiltin(id) && id != BASE || isCustom(id) || isOnLayout(id)
    fun isCustom(id: String) = id.startsWith(DoublePinyinScheme.CUSTOM_PREFIX) &&
        !id.endsWith(DoublePinyinScheme.T9_SUFFIX) && !id.endsWith(DoublePinyinScheme.K14_SUFFIX) &&
        DoublePinyinScheme.splitLayoutVariant(id) == null
    private fun isBuiltin(id: String) = DoublePinyinScheme.ALL_BUILTINS.any { it.id == id }
    /** 双拼方案的九键版本（每个内置和自定义方案各一个，默认不启用）。 */
    fun isT9(id: String) = id.endsWith(DoublePinyinScheme.T9_SUFFIX) && id.removeSuffix(DoublePinyinScheme.T9_SUFFIX).let {
        isBuiltin(it) || isCustom(it)
    }
    /**
     * 双拼方案的 14 键版本（小鹤的随应用内置，其余由键位表生成）：和 14 键小鹤双拼一样是组合配置，
     * 这个双拼方案和中文14键都启用时自动提供，在 14 键上切换时保持当前双拼方案。
     */
    fun isK14(id: String) = id.endsWith(DoublePinyinScheme.K14_SUFFIX) && id.removeSuffix(DoublePinyinScheme.K14_SUFFIX).let {
        isBuiltin(it) || isCustom(it)
    }

    /**
     * 双拼方案在自建合并键布局（如自己排的 20 键）上的版本，和 14 键版本一样是组合配置：
     * 这个双拼方案和那个布局都启用时自动提供，在那个布局上切换时保持当前双拼方案。
     * 内置、自建双拼和写明双拼的导入方案（#160）都有；导入方案的版本要登记过（[noteImportedLayoutVariants]）才算。
     */
    fun isOnLayout(id: String) = DoublePinyinScheme.splitLayoutVariant(id)?.first?.let { isBuiltin(it) || isCustom(it) } == true ||
        id in importedOnLayout

    /** 导入方案在合并键布局上的版本（#160）：发现方案时、生成时登记，按键路径上只查这个集合，不读文件。 */
    @Volatile private var importedOnLayout: Set<String> = emptySet()

    /** 发现方案时调用：名字是「方案_布局」、写明双拼或全拼、原方案不是内置或自建双拼的，就是导入方案的布局版本。 */
    internal fun noteImportedLayoutVariants(entries: List<SchemaMeta>) {
        importedOnLayout = entries.filter { entry ->
            (entry.scheme == InputScheme.DOUBLE_PINYIN || entry.scheme == InputScheme.PINYIN) &&
                DoublePinyinScheme.splitLayoutVariant(entry.schemaId)?.first?.let { !isBuiltin(it) && !isCustom(it) } == true
        }.map { it.schemaId }.toSet()
    }
    /** 布局版本所在的自建布局 id；不是布局版本时为 null。 */
    fun layoutOf(id: String): String? = DoublePinyinScheme.splitLayoutVariant(id)?.takeIf { isOnLayout(id) }?.second
    /** 九键、14 键、布局版本对应的 26 键双拼方案 id；其他 id 原样返回。 */
    fun baseId(id: String): String = when {
        isT9(id) -> id.removeSuffix(DoublePinyinScheme.T9_SUFFIX)
        isK14(id) -> id.removeSuffix(DoublePinyinScheme.K14_SUFFIX)
        isOnLayout(id) -> DoublePinyinScheme.splitLayoutVariant(id)!!.first
        else -> id
    }

    @Volatile private var cached: List<DoublePinyinScheme> = emptyList()

    /** 方案卡片的示例编码用；自定义方案在读过一次键位表后可查到。 */
    fun find(id: String): DoublePinyinScheme? = if (isT9(id)) find(id.removeSuffix(DoublePinyinScheme.T9_SUFFIX))
        else if (isK14(id)) find(id.removeSuffix(DoublePinyinScheme.K14_SUFFIX))
        else if (isOnLayout(id)) find(baseId(id))
        else DoublePinyinScheme.ALL_BUILTINS.firstOrNull { it.id == id } ?: cached.firstOrNull { it.id == id }

    /**
     * 解析当前方案对应的双拼键位表：
     * - 内置 / 自建双拼直接命中 [find]；
     * - 外部导入的双拼辅助码方案（如万象/首道辅助码等）自动读取其 schema/custom YAML 特征与方案名，
     *   匹配到对应内置或自建双拼键位表，使拼字输入等功能无需退回全拼。
     */
    fun resolveForSchema(context: Context, schemaId: String, schemaName: String = ""): DoublePinyinScheme? {
        if (schemaId.isBlank()) return null
        find(schemaId)?.let { return it }
        val customSchemes = runCatching { load(context) }.getOrDefault(cached)
        find(schemaId)?.let { return it }
        val base = baseId(schemaId)
        val rimeDir = File(context.filesDir, "rime")
        val yamlText = listOf("$base.schema.yaml", "$base.custom.yaml")
            .map { File(rimeDir, it) }
            .filter { it.isFile && it.length() in 1..512_000L }
            .joinToString("\n") { runCatching { it.readText() }.getOrDefault("") }
        return inferExternalDoublePinyin(
            schemaId = base,
            schemaName = schemaName,
            yamlText = yamlText,
            candidates = DoublePinyinScheme.BUILTINS + customSchemes,
        )
    }

    private val externalInitialRule = Regex("(?i)(?:xform|derive)/\\^?(zh|ch|sh)(?:\\([^/]*\\))?/([a-z;])(?:/|\\$)")
    private val externalFinalRule = Regex("(?i)(?:xform|derive)/(?:[^/]*[^a-z/])?(iang|iong|ing|ang|eng|ong|uan|iao)(?:\\$|[^a-z/][^/]*)?/(?:\\$\\d)?([a-z;])/")

    internal fun inferExternalDoublePinyin(
        schemaId: String,
        schemaName: String,
        yamlText: String,
        candidates: List<DoublePinyinScheme> = DoublePinyinScheme.BUILTINS,
    ): DoublePinyinScheme? {
        val eligible = candidates.filter { it.ownLayout == null }
        if (eligible.isEmpty()) return null

        // 1. 优先按 YAML 里的 speller/algebra 声韵映射特征打分（最准确，零误判）
        if (yamlText.isNotBlank()) {
            val foundInitials = HashMap<String, Char>()
            externalInitialRule.findAll(yamlText).forEach { m ->
                val ini = m.groupValues[1].lowercase()
                val key = m.groupValues[2].lowercase().singleOrNull() ?: return@forEach
                foundInitials.putIfAbsent(ini, key)
            }
            val foundFinals = HashMap<String, Char>()
            externalFinalRule.findAll(yamlText).forEach { m ->
                val fin = m.groupValues[1].lowercase()
                val key = m.groupValues[2].lowercase().singleOrNull() ?: return@forEach
                foundFinals.putIfAbsent(fin, key)
            }
            if (foundInitials.size >= 2 || foundFinals.size >= 3) {
                var best: DoublePinyinScheme? = null
                var bestScore = 0
                var secondScore = 0
                for (scheme in eligible) {
                    var score = 0
                    for ((ini, key) in foundInitials) {
                        if (scheme.initials[ini] == key) score += 3 else score -= 2
                    }
                    for ((fin, key) in foundFinals) {
                        if (scheme.finals[fin] == key) score += 2 else score -= 1
                    }
                    if (score > bestScore) {
                        secondScore = bestScore
                        bestScore = score
                        best = scheme
                    } else if (score > secondScore) {
                        secondScore = score
                    }
                }
                if (best != null && bestScore >= 6 && bestScore > secondScore) {
                    return best
                }
            }
        }

        // 2. 其次按 schemaId / 方案显示名 / YAML 显式引用关键词匹配
        val probe = buildString {
            append(schemaId.lowercase())
            append(' ')
            append(schemaName.lowercase())
            if (yamlText.isNotBlank()) {
                // 只扫头部/引用行，避免描述里的无关举例干扰
                yamlText.lineSequence()
                    .filter { line ->
                        val t = line.trimStart()
                        t.startsWith("schema_id:") || t.startsWith("name:") || t.startsWith("prism:") ||
                            t.startsWith("__include:") || t.startsWith("double_pinyin")
                    }
                    .take(24)
                    .forEach { append(' '); append(it.lowercase()) }
            }
        }
        eligible.firstOrNull { custom ->
            isCustom(custom.id) && (custom.id.lowercase() in probe || (custom.name.length >= 2 && custom.name.lowercase() in probe))
        }?.let { return it }

        val byId = eligible.associateBy { it.id }
        return when {
            "shoudao" in probe || "首道" in probe -> byId[DoublePinyinScheme.SHOUDAO_ID]
            "flypy" in probe || "xiaohe" in probe || "小鹤" in probe -> byId["double_pinyin_flypy"]
            "ziranma" in probe || "zrm" in probe || "自然码" in probe -> byId[DoublePinyinScheme.ZIRANMA_ID]
            "mspy" in probe || "microsoft" in probe || "微软" in probe -> byId[DoublePinyinScheme.MICROSOFT_ID]
            "znabc" in probe || "double_pinyin_abc" in probe || "智能abc" in probe -> byId[DoublePinyinScheme.ZNABC_ID]
            "jiajia" in probe || "pyjj" in probe || "加加" in probe -> byId[DoublePinyinScheme.JIAJIA_ID]
            else -> null
        }
    }

    @Synchronized fun load(context: Context): List<DoublePinyinScheme> {
        val file = File(context.filesDir, FILE)
        if (!file.isFile) return emptyList<DoublePinyinScheme>().also { cached = it }
        val array = JSONArray(file.readText())
        return (0 until array.length()).map { decode(array.getJSONObject(it)) }
            .filter { it.valid() && isCustom(it.id) }.distinctBy { it.id }.also { cached = it }
    }

    /** 内置方案（小鹤、首道、自然码等，乱序十七排在内置最后）在前，可以复制成自己的方案（自带键盘的乱序十七除外）。 */
    fun all(context: Context): List<DoublePinyinScheme> = DoublePinyinScheme.ALL_BUILTINS + load(context)

    private fun decode(o: JSONObject): DoublePinyinScheme {
        fun keys(name: String) = o.getJSONObject(name).let { map -> map.keys().asSequence().associateWith { map.getString(it) } }
        return DoublePinyinScheme(o.getString("id"), o.getString("name"),
            keys("initials").mapValues { it.value.single() }, keys("finals").mapValues { it.value.single() }, keys("zero"))
    }

    private fun encode(scheme: DoublePinyinScheme) = JSONObject().put("id", scheme.id).put("name", scheme.name)
        .put("initials", JSONObject(scheme.initials.mapValues { it.value.toString() }))
        .put("finals", JSONObject(scheme.finals.mapValues { it.value.toString() }))
        .put("zero", JSONObject(scheme.zero))

    private fun persist(context: Context, schemes: List<DoublePinyinScheme>) =
        writeAtomically(File(context.filesDir, FILE), JSONArray(schemes.map(::encode)).toString())

    private fun writeAtomically(file: File, content: String) {
        file.parentFile?.mkdirs()
        val pending = File(file.parentFile, file.name + ".pending")
        try {
            pending.outputStream().use { stream -> stream.write(content.toByteArray()); stream.fd.sync() }
            java.nio.file.Files.move(pending.toPath(), file.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally { pending.delete() }
    }

    private fun writeIfChanged(file: File, text: String) {
        if (!file.isFile || file.readText() != text) writeAtomically(file, text)
    }

    /**
     * 写出一个方案的 Rime 配置（含九键、14 键版本）；内容没变时不写，避免触发重新部署。
     * 小鹤双拼的 26 键和 14 键随应用内置，只写九键版本。
     */
    private fun writeSchema(rimeDir: File, scheme: DoublePinyinScheme, layouts: List<CustomKeyboardLayout>) {
        val base = File(rimeDir, "$BASE.schema.yaml")
        check(base.isFile) { "请先完成小鹤双拼部署" }
        // 自带键盘的方案（乱序十七）只有它自己那一份：九键、14 键、自建布局的版本按 26 键双拼的键排，对它没有意义。
        if (scheme.ownLayout != null) {
            if (base.readText().contains(DoublePinyinScheme.pauseId(BASE)))
                writeIfChanged(File(rimeDir, "${DoublePinyinScheme.pauseId(scheme.id)}.schema.yaml"), scheme.pauseSchema())
            writeRadicalSchema(rimeDir, scheme, base.readText())
            writeIfChanged(File(rimeDir, "${scheme.id}.schema.yaml"), scheme.schema(base.readText()))
            val flypyTable = File(rimeDir, "en_dicts/cn_en_flypy.txt")
            if (flypyTable.isFile) writeIfChanged(File(rimeDir, "en_dicts/${DoublePinyinScheme.cnEnName(scheme.id)}.txt"),
                scheme.cnEnTable(flypyTable.readText()))
            writeCnEnDict(rimeDir, scheme)
            return
        }
        writeLayoutVariants(rimeDir, scheme, base.readText(), layouts)
        if (scheme.id != BASE) {
            // 停顿纠错索引先写：方案文件里把它列为依赖，部署时得已经在。小鹤方案还没带这项（旧安装包的文件）时不写。
            if (base.readText().contains(DoublePinyinScheme.pauseId(BASE)))
                writeIfChanged(File(rimeDir, "${DoublePinyinScheme.pauseId(scheme.id)}.schema.yaml"), scheme.pauseSchema())
            writeRadicalSchema(rimeDir, scheme, base.readText())
            writeIfChanged(File(rimeDir, "${scheme.id}.schema.yaml"), scheme.schema(base.readText()))
            val base14 = File(rimeDir, "${DoublePinyinScheme.k14Id(BASE)}.schema.yaml")
            // 14 键、九键没有分号键：ing 在分号上的方案（微软双拼）把分号并到 L 键（DoublePinyinScheme.k14Schema、t9Schema）。
            if (base14.isFile) writeIfChanged(File(rimeDir, "${DoublePinyinScheme.k14Id(scheme.id)}.schema.yaml"),
                scheme.k14Schema(base14.readText()))
            val flypyTable = File(rimeDir, "en_dicts/cn_en_flypy.txt")
            if (flypyTable.isFile) {
                val table = File(rimeDir, "en_dicts/${DoublePinyinScheme.cnEnName(scheme.id)}.txt")
                writeIfChanged(table, scheme.cnEnTable(flypyTable.readText()))
            }
            writeCnEnDict(rimeDir, scheme)
        }
        writeIfChanged(File(rimeDir, "${DoublePinyinScheme.t9Id(scheme.id)}.schema.yaml"), scheme.t9Schema())
    }

    /** uU 拆字索引同停顿纠错索引：方案文件把它列为依赖，先写；小鹤方案还没带这项时不写。 */
    private fun writeRadicalSchema(rimeDir: File, scheme: DoublePinyinScheme, base: String) {
        if (base.contains(DoublePinyinScheme.radicalId(BASE))) {
            writeIfChanged(File(rimeDir, "${DoublePinyinScheme.radicalId(scheme.id)}.schema.yaml"), scheme.radicalSchema())
        }
    }

    /**
     * 混合词表是带用户词典的编译词典（选过的记住）。本方案的一份按小鹤那份（打包时生成）换键位，
     * 连同它的编译依赖方案一起写；方案文件里的词典名和依赖由 DoublePinyinScheme.schema 换好。
     */
    private fun writeCnEnDict(rimeDir: File, scheme: DoublePinyinScheme) {
        val flypyDict = File(rimeDir, "${DoublePinyinScheme.FLYPY_CN_EN_DICT}.dict.yaml")
        if (!flypyDict.isFile) return
        val name = DoublePinyinScheme.cnEnDictName(scheme.id)
        writeIfChanged(File(rimeDir, "$name.dict.yaml"), scheme.cnEnDict(flypyDict.readText()))
        writeIfChanged(File(rimeDir, "$name.schema.yaml"), scheme.cnEnDictSchema())
    }

    /**
     * 每个有合并键的自建布局各写一个本方案的版本，不再有合并键或已删除的布局的旧版本删掉。
     * 合并键布局不一定有分号键：ing 在分号上的方案（微软双拼）和 14 键一样把分号并到 L 键（DoublePinyinScheme.layoutSchema）。
     */
    private fun writeLayoutVariants(rimeDir: File, scheme: DoublePinyinScheme, flypyBase: String, layouts: List<CustomKeyboardLayout>) {
        val wanted = layouts.filter { it.mergedGroups.isNotEmpty() }
        val base26 by lazy { if (scheme.id == BASE) flypyBase else scheme.schema(flypyBase) }
        for (layout in wanted) {
            val id = DoublePinyinScheme.layoutVariantId(scheme.id, layout.id)
            writeIfChanged(File(rimeDir, "$id.schema.yaml"), scheme.layoutSchema(base26, id, layout.name, layout.mergedGroups))
        }
        val keep = wanted.map { it.id }.toSet()
        layoutVariantFiles(rimeDir, scheme.id).filter { (_, layoutId) -> layoutId !in keep }.forEach { (file, _) -> file.delete() }
    }

    /** rime 目录里 [schemeId] 的各布局版本文件和它们的布局 id。 */
    private fun layoutVariantFiles(rimeDir: File, schemeId: String): List<Pair<File, String>> =
        rimeDir.listFiles().orEmpty().mapNotNull { file ->
            val id = file.name.removeSuffix(".schema.yaml").takeIf { file.name.endsWith(".schema.yaml") } ?: return@mapNotNull null
            DoublePinyinScheme.splitLayoutVariant(id)?.takeIf { it.first == schemeId }?.let { file to it.second }
        }

    /** 通过安全体检的导入方案（写明双拼，或用户手动关联的安全双拼/全拼）：生成合并键布局版本所需字段。 */
    internal class ImportedDoublePinyin(val id: String, val name: String, val semicolon: Boolean, val fullPinyin: Boolean = false)

    /**
     * 一份方案文本是不是写明双拼的导入方案：方案段 input_scheme 是 double_pinyin、语言是中文或没写。
     * CyIME 生成的文件不算。[id] 和文件里的 schema_id 不一致时也不算。
     */
    internal fun importedDoublePinyin(id: String, text: String): ImportedDoublePinyin? {
        val audit = ImportedSchemaLayoutSupport.audit(id, text)
        if (!audit.safeForMerged || !audit.declaredDoublePinyin) return null
        return ImportedDoublePinyin(id, audit.name, audit.usesSemicolon, fullPinyin = false)
    }

    /** rime 目录里允许生成合并键布局版本的导入方案（写明双拼的安全方案 + 用户手动关联的安全双拼/全拼方案）。 */
    private fun importedDoublePinyin(context: Context, rimeDir: File): List<ImportedDoublePinyin> {
        val userModes = ImportedSchemaLayoutSupport.loadModes(context)
        return rimeDir.listFiles { f -> f.isFile && f.name.endsWith(".schema.yaml") }.orEmpty().sortedBy { it.name }.mapNotNull { file ->
            val id = file.name.removeSuffix(".schema.yaml")
            if (DoublePinyinScheme.splitLayoutVariant(id) != null ||
                com.kingzcheung.xime.rime.RimeConfigHelper.isAppSchema(context, id)) return@mapNotNull null
            val text = runCatching { file.readText() }.getOrNull() ?: return@mapNotNull null
            val customText = File(rimeDir, "$id.custom.yaml").takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }
            val audit = ImportedSchemaLayoutSupport.audit(id, text, customText)
            if (!audit.safeForMerged) return@mapNotNull null
            val mode = userModes[id]
            when {
                mode == ImportedSchemaLayoutSupport.MODE_PINYIN ->
                    ImportedDoublePinyin(id, audit.name, audit.usesSemicolon, fullPinyin = true)
                mode == ImportedSchemaLayoutSupport.MODE_DOUBLE_PINYIN || audit.declaredDoublePinyin ->
                    ImportedDoublePinyin(id, audit.name, audit.usesSemicolon, fullPinyin = false)
                else -> null
            }
        }
    }

    /**
     * #160：通过安全体检的导入方案在每个有合并键的自建布局上各写一个版本（见 DoublePinyinScheme.importedLayoutSchema）。
     * 原方案删了或取消关联、布局删了或不再有合并键时，删掉旧版本；只删带 CyIME 生成标记的文件，词库和学习记录不动。
     */
    private fun writeImportedLayoutVariants(context: Context, rimeDir: File, layouts: List<CustomKeyboardLayout>) {
        val wanted = layouts.filter { it.mergedGroups.isNotEmpty() }
        val keep = mutableSetOf<String>()
        // 没有合并键布局时不用读各方案文件，只清旧版本。
        if (wanted.isNotEmpty()) for (schema in importedDoublePinyin(context, rimeDir)) for (layout in wanted) {
            val id = DoublePinyinScheme.layoutVariantId(schema.id, layout.id)
            try {
                writeIfChanged(File(rimeDir, "$id.schema.yaml"), DoublePinyinScheme.importedLayoutSchema(
                    schema.id, schema.name, id, layout.name, layout.mergedGroups, schema.semicolon, schema.fullPinyin))
                keep += id
            } catch (e: Exception) { Log.w(TAG, "Cannot generate $id", e) }
        }
        for (file in rimeDir.listFiles().orEmpty()) {
            val id = file.name.removeSuffix(".schema.yaml").takeIf { file.isFile && file.name.endsWith(".schema.yaml") } ?: continue
            val base = DoublePinyinScheme.splitLayoutVariant(id)?.first ?: continue
            if (isBuiltin(base) || isCustom(base) || id in keep) continue
            val generated = runCatching { file.bufferedReader().use { it.readLine() } }.getOrNull()
                ?.startsWith(DoublePinyinScheme.GENERATED_MARK) == true
            if (generated) file.delete()
        }
        importedOnLayout = keep
    }

    private fun mergedLayouts(context: Context) =
        runCatching { CustomKeyboardLayouts.load(context) }.getOrDefault(emptyList()).filter { it.mergedGroups.isNotEmpty() }

    /**
     * 旧版（1.15.94、1.15.95）每个双拼方案生成过一份「双拼纠错索引」（cyime_edit_*），现在换成了停顿纠错索引
     * （cyime_pause_*），旧文件没人删，被当成没写语言的导入方案列进「语言与方案」。只删名字对得上的那几份和它们的编译产物。
     */
    internal fun retireOldCorrectionIndexes(rimeDir: File) {
        val stale = rimeDir.listFiles { f -> f.name.startsWith(OLD_CORRECTION_PREFIX) && f.name.endsWith(".schema.yaml") }
            .orEmpty().filter { file ->
                runCatching { file.readText() }.getOrDefault("")
                    .contains("\n  name: $OLD_CORRECTION_NAME\n")
            }
        for (file in stale) {
            val id = file.name.removeSuffix(".schema.yaml")
            if (!file.delete()) { Log.w(TAG, "Cannot remove old ${file.name}"); continue }
            File(rimeDir, "build").listFiles { f -> f.name.startsWith("$id.") }.orEmpty().forEach { it.delete() }
        }
    }

    /**
     * 手动启用过的旧索引（手机 11-17：「已安装的方案」里列出、底部卡在「正在应用方案更改…」）：文件删掉后
     * 启用列表和当前方案里还留着它的 id，从中去掉。只去掉文件已不在的 cyime_edit_*。
     */
    internal fun staleOldIndexIds(ids: List<String>, rimeDir: File): Set<String> = ids.filter {
        it.startsWith(OLD_CORRECTION_PREFIX) && !File(rimeDir, "$it.schema.yaml").exists()
    }.toSet()

    private fun forgetOldCorrectionIndexes(context: Context, rimeDir: File) {
        val enabled = SchemaManager.readSavedEnabledSchemas(context) ?: return
        val stale = staleOldIndexIds(enabled, rimeDir)
        if (stale.isNotEmpty()) SchemaManager.setEnabledSchemas(context, enabled - stale)
        val current = SettingsPreferences.getCurrentSchema(context)
        if (staleOldIndexIds(listOf(current), rimeDir).isNotEmpty()) {
            val next = (enabled - stale).firstOrNull() ?: CyimeInputDefaults.recommended.first()
            SettingsPreferences.setCurrentSchema(context, next)
        }
    }

    private const val OLD_CORRECTION_PREFIX = "cyime_edit_"
    private const val OLD_CORRECTION_NAME = "双拼纠错索引"

    /** 初始化时调用：小鹤双拼方案随版本更新后，其他内置、自定义方案和各九键、14 键、布局版本跟着更新。 */
    @Synchronized fun install(context: Context, rimeDir: File) {
        retireOldCorrectionIndexes(rimeDir)
        runCatching { forgetOldCorrectionIndexes(context, rimeDir) }
            .onFailure { Log.w(TAG, "Cannot drop old correction indexes from the schema list", it) }
        if (!File(rimeDir, "$BASE.schema.yaml").isFile) return
        val layouts = mergedLayouts(context)
        for (scheme in DoublePinyinScheme.ALL_BUILTINS + runCatching { load(context) }.getOrDefault(emptyList())) {
            try { writeSchema(rimeDir, scheme, layouts) }
            catch (e: Exception) { Log.w(TAG, "Cannot generate ${scheme.id}", e) }
        }
        runCatching { writeImportedLayoutVariants(context, rimeDir, layouts) }
            .onFailure { Log.w(TAG, "Cannot generate layout variants of imported schemas", it) }
    }

    /**
     * 自建布局保存或删除后调用（在启用方案之前）：各双拼方案在合并键布局上的版本跟着改，
     * 布局不再有合并键或已删除时删掉旧版本；正在用被删掉的版本时换回这个双拼方案的 26 键。
     */
    fun syncLayouts(context: Context) {
        val rimeDir = SchemaManager.getRimeDir(context)
        synchronized(this) {
            if (!File(rimeDir, "$BASE.schema.yaml").isFile) return
            val base = File(rimeDir, "$BASE.schema.yaml").readText()
            val layouts = mergedLayouts(context)
            for (scheme in DoublePinyinScheme.BUILTINS + runCatching { load(context) }.getOrDefault(emptyList())) {
                try { writeLayoutVariants(rimeDir, scheme, base, layouts) }
                catch (e: Exception) { Log.w(TAG, "Cannot generate layout variants of ${scheme.id}", e) }
            }
            runCatching { writeImportedLayoutVariants(context, rimeDir, layouts) }
                .onFailure { Log.w(TAG, "Cannot generate layout variants of imported schemas", it) }
        }
        val current = SettingsPreferences.getCurrentSchema(context)
        if (isOnLayout(current) && !File(rimeDir, "$current.schema.yaml").isFile)
            SettingsPreferences.setCurrentSchema(context, baseId(current))
    }

    /** 在方案栏显示或隐藏一个双拼方案；内置的 26 键双拼默认显示（见 CyimeInputDefaults.withDoublePinyin），各九键版本默认不启用，在双拼方案页自己打开。 */
    fun setEnabled(context: Context, id: String, enabled: Boolean) {
        val current = SchemaManager.getEnabledSchemas(context)
        val updated = if (enabled) {
            val after = current.indexOf(if (isT9(id)) "t9_pinyin" else BASE)
            if (id in current) current else if (after < 0) current + id
            else current.take(after + 1) + id + current.drop(after + 1)
        } else current.filterNot { it == id }.ifEmpty { listOf("rime_ice") }
        if (updated == current) return
        // 新打开的双拼排在已打开的方案最后，不挤动用户原来的顺序（11-23）。
        if (enabled) InputModes.placeNewlyEnabledLast(context,
            SchemaManager.discoverSchemas(context).map { it.toSchemaInfo() }, current, listOf(id))
        // 隐藏方案时它的 14 键版本跟着隐藏，正在用 14 键版本也要换掉。
        if (!enabled && SettingsPreferences.getCurrentSchema(context).let { it == id || it == DoublePinyinScheme.k14Id(id) ||
                isOnLayout(it) && baseId(it) == id })
            SettingsPreferences.setCurrentSchema(context, updated.firstOrNull { InputProfiles.describe(it).language == InputLanguage.CHINESE } ?: updated.first())
        SchemaManager.setEnabledSchemas(context, updated)
        // 和「已安装的方案」的开关同一条路自动应用（11-15）：以前只通知输入法，键盘没开着就一直等着用户去点部署。
        com.kingzcheung.xime.rime.SchemaChangeApplier.request(context)
    }

    fun save(context: Context, scheme: DoublePinyinScheme) {
        require(scheme.valid() && isCustom(scheme.id)) { scheme.problems().firstOrNull() ?: "方案无效" }
        synchronized(this) {
            val old = load(context)
            require((DoublePinyinScheme.ALL_BUILTINS + old).none { it.id != scheme.id && it.name == scheme.name.trim() }) { "已有同名方案" }
            val updated = if (old.any { it.id == scheme.id }) old.map { if (it.id == scheme.id) scheme else it } else old + scheme
            val rimeDir = SchemaManager.getRimeDir(context)
            val schemaFile = File(rimeDir, "${scheme.id}.schema.yaml")
            val previous = schemaFile.takeIf { it.isFile }?.readText()
            try {
                writeSchema(rimeDir, scheme, mergedLayouts(context))
                persist(context, updated)
                cached = updated
            } catch (e: Exception) {
                if (previous == null) schemaFile.delete() else writeAtomically(schemaFile, previous)
                throw e
            }
        }
        SchemaManager.setEnabledSchemas(context, (SchemaManager.getEnabledSchemas(context) + scheme.id).distinct())
        com.kingzcheung.xime.radical.RadicalLookupEngine.invalidateSchemeCache(scheme.id)
        notifyChanged(context)
    }

    fun delete(context: Context, id: String) {
        require(isCustom(id))
        synchronized(this) {
            val old = load(context)
            require(old.any { it.id == id })
            persist(context, old.filterNot { it.id == id })
            cached = old.filterNot { it.id == id }
            val rimeDir = SchemaManager.getRimeDir(context)
            // 只删本方案的配置和混输词表；词库、用户词和学习记录都保留。
            File(rimeDir, "$id.schema.yaml").delete()
            File(rimeDir, "${DoublePinyinScheme.t9Id(id)}.schema.yaml").delete()
            File(rimeDir, "${DoublePinyinScheme.k14Id(id)}.schema.yaml").delete()
            File(rimeDir, "${DoublePinyinScheme.pauseId(id)}.schema.yaml").delete()
            File(rimeDir, "${DoublePinyinScheme.radicalId(id)}.schema.yaml").delete()
            File(rimeDir, "en_dicts/${DoublePinyinScheme.cnEnName(id)}.txt").delete()
            File(rimeDir, "${DoublePinyinScheme.cnEnDictName(id)}.dict.yaml").delete()
            File(rimeDir, "${DoublePinyinScheme.cnEnDictName(id)}.schema.yaml").delete()
            layoutVariantFiles(rimeDir, id).forEach { (file, _) -> file.delete() }
        }
        val ids = setOf(id, DoublePinyinScheme.t9Id(id), DoublePinyinScheme.k14Id(id))
        val fallback = if (File(SchemaManager.getRimeDir(context), "$BASE.schema.yaml").isFile) BASE else "rime_ice"
        fun removed(schemaId: String) = schemaId in ids || isOnLayout(schemaId) && baseId(schemaId) == id
        if (removed(SettingsPreferences.getCurrentSchema(context))) SettingsPreferences.setCurrentSchema(context, fallback)
        SchemaManager.setEnabledSchemas(context, SchemaManager.getEnabledSchemas(context).filterNot(::removed)
            .ifEmpty { listOf(fallback) })
        com.kingzcheung.xime.radical.RadicalLookupEngine.invalidateSchemeCache(id)
        notifyChanged(context)
    }

    /** 与自定义布局共用一次“应用方案更改”：输入法收到后重新部署。 */
    private fun notifyChanged(context: Context) {
        SettingsPreferences.getPrefsPublic(context).edit().putString(CustomKeyboardLayouts.STATUS, "等待应用双拼方案")
            .putLong(CustomKeyboardLayouts.REVISION, System.currentTimeMillis()).apply()
    }
}
