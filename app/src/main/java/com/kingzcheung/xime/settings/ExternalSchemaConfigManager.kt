package com.kingzcheung.xime.settings

import android.content.Context
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.rime.SchemaChangeApplier
import java.io.File

/**
 * 外部导入 Rime 方案的自动检测与可视化配置管理：
 * 1. 通用解析 `<schemaId>.schema.yaml` 的 `switches:`（自动过滤 CJIME 全局接管的冲突开关）；
 * 2. 自动检测万象生态（`wanxiang_algebra:`）的编码方案、直接/间接辅助模式与模糊音规则；
 * 3. 所有修改仅写入 `<schemaId>.custom.yaml` 的 `patch:` 节点，保留用户手写的其他补丁，绝不破坏原 `.schema.yaml`。
 */
object ExternalSchemaConfigManager {

    private val MANAGED_BY_CJIME_SWITCHES = setOf(
        "ascii_mode",
        "ascii_punct",
        "full_shape",
        "cyime_mixed_input",
    )

    private val SWITCH_FRIENDLY_TITLES = mapOf(
        "emoji" to "表情候选",
        "english_chinese" to "英译中提示",
        "chaifen_switch" to "拆字拆分提示",
        "charset_filter" to "字符集过滤",
        "super_tips" to "超级提示",
        "context_reorder" to "上下文调频",
        "abbrev" to "简码",
        "char_priority" to "字词优先顺序",
        "english" to "英文候选",
        "traditionalization" to "简繁转换",
        "search_single_char" to "辅码查单字",
        "zh_trad" to "繁简切换",
        "s2t" to "简繁转换",
        "simplification" to "简繁转换",
    )

    private val OPTION_GROUP_FRIENDLY_TITLES = listOf(
        setOf("raw_input", "tone_display", "full_pinyin") to "编码显示样式",
        setOf("comment_off", "fuzhu_hint", "tone_hint") to "候选注释提示",
        setOf("s2s", "s2t", "s2hk", "s2tw") to "简繁输出",
    )

    private val FUZZY_FRIENDLY_LABELS = mapOf(
        "模糊音_nl" to "n / l",
        "模糊音_ry" to "r / y",
        "模糊音_hf" to "h / f",
        "模糊音_rl" to "r / l",
        "模糊音_kg" to "k / g",
        "模糊音_en_eng" to "en / eng",
        "模糊音_in_ing" to "in / ing",
        "模糊音_c_ch" to "c / ch",
        "模糊音_z_zh" to "z / zh",
        "模糊音_s_sh" to "s / sh",
    )

    private val NON_SCHEME_ALGEBRA_KEYS = setOf(
        "直接辅助",
        "间接辅助",
        "26jian",
        "18jian",
        "14jian",
        "9jian",
    )

    data class ExternalSchemaSwitch(
        /** 在 `<id>.schema.yaml` `switches:` 中的真实 0-based 索引（用于 `switches/@N/reset` 补丁）。 */
        val index: Int,
        val name: String?,
        val options: List<String>,
        val states: List<String>,
        val title: String,
        val defaultReset: Int,
        val currentReset: Int,
    ) {
        val isMultiOption: Boolean get() = options.isNotEmpty()
        val stateCount: Int get() = if (isMultiOption) options.size else 2
        fun stateLabel(value: Int): String = states.getOrNull(value)?.takeIf { it.isNotBlank() }
            ?: if (isMultiOption) options.getOrNull(value).orEmpty() else if (value == 1) "开" else "关"
    }

    data class WanxiangFuzzyOption(
        val ruleName: String,
        val label: String,
    )

    data class WanxiangConfigModel(
        val profile: String,
        val availableSchemes: List<String>,
        val selectedScheme: String?,
        val supportsAuxMode: Boolean,
        val auxMode: String?,
        val availableFuzzyOptions: List<WanxiangFuzzyOption>,
        val enabledFuzzyRules: Set<String>,
        val layoutRule: String?,
        val extraAlgebraRules: List<String>,
        val hasCjimeMixedPatch: Boolean,
    )

    data class WanxiangSelection(
        val scheme: String?,
        val auxMode: String?,
        val enabledFuzzyRules: Set<String>,
    )

    data class ExternalSchemaConfigModel(
        val schemaId: String,
        val displayName: String,
        val switches: List<ExternalSchemaSwitch>,
        val wanxiang: WanxiangConfigModel?,
        val hasCustomYaml: Boolean,
        val hasBundledCustomTemplate: Boolean,
    ) {
        val isConfigurable: Boolean get() = switches.isNotEmpty() || wanxiang != null
    }

    data class ExternalSchemaSummary(
        val schemaId: String,
        val displayName: String,
        val supportsAuxMode: Boolean,
        val auxMode: String?,
    )

    private val ALGEBRA_PATCH_KEYS = setOf(
        "speller/algebra",
        "speller/algebra/__patch",
        "speller/algebra/+",
        "algebra",
    )

    private val CUSTOM_ALGEBRA_PATCH_KEYS = setOf(
        "speller/algebra",
        "speller/algebra/__patch",
        "speller/algebra/+",
    )

    /** 将外部方案派生出的布局变体（如 `<id>_layout_xxx`）还原为实际承载配置的母方案 ID。 */
    fun resolveTargetSchemaId(schemaId: String): String =
        DoublePinyinScheme.splitLayoutVariant(schemaId)?.first ?: schemaId

    /** 判断指定方案（或其派生布局变体）是否为外部导入方案（非内置、非派生双拼、非自建布局）。 */
    fun isExternalSchema(context: Context, schemaId: String): Boolean {
        val targetId = resolveTargetSchemaId(schemaId)
        if (targetId.isBlank() || targetId == InputModes.ENGLISH) return false
        if (SchemaLanguageChoice.isAppProvided(context, targetId)) return false
        if (CustomKeyboardLayouts.isCustom(targetId)) return false
        val schemaFile = File(SchemaManager.getRimeDir(context), "$targetId.schema.yaml")
        if (!schemaFile.isFile) return false
        val head = runCatching { schemaFile.bufferedReader().use { it.readLine().orEmpty() } }.getOrDefault("")
        return !head.trimStart('\uFEFF').startsWith(DoublePinyinScheme.GENERATED_MARK)
    }

    /** 快捷判断某外部方案（或其派生布局变体）是否存在可自动呈现的配置项。 */
    fun isExternalConfigurable(context: Context, schemaId: String): Boolean {
        val targetId = resolveTargetSchemaId(schemaId)
        return isExternalSchema(context, targetId) && inspect(context, targetId)?.isConfigurable == true
    }

    /** 列出已安装（或指定集合中）全部存在可自动配置项的外部方案，按母方案 ID 去重。 */
    fun listConfigurableExternalSchemas(
        context: Context,
        candidateSchemaIds: Collection<String>? = null,
    ): List<ExternalSchemaSummary> {
        val rawIds = candidateSchemaIds ?: SchemaManager.getRimeDir(context)
            .listFiles { file -> file.isFile && file.name.endsWith(".schema.yaml") }
            ?.map { it.name.removeSuffix(".schema.yaml") }
            ?.sorted()
            .orEmpty()
        val seen = linkedSetOf<String>()
        val result = mutableListOf<ExternalSchemaSummary>()
        for (rawId in rawIds) {
            val targetId = resolveTargetSchemaId(rawId)
            if (!seen.add(targetId)) continue
            if (!isExternalSchema(context, targetId)) continue
            val model = inspect(context, targetId) ?: continue
            if (!model.isConfigurable) continue
            result.add(
                ExternalSchemaSummary(
                    schemaId = model.schemaId,
                    displayName = model.displayName,
                    supportsAuxMode = model.wanxiang?.supportsAuxMode == true,
                    auxMode = model.wanxiang?.auxMode,
                ),
            )
        }
        return result
    }

    /** 读取并解析指定外部方案的全部可配置模型（若传入布局变体 ID，自动解析其母方案）。 */
    fun inspect(context: Context, schemaId: String): ExternalSchemaConfigModel? {
        val targetId = resolveTargetSchemaId(schemaId)
        val rimeDir = SchemaManager.getRimeDir(context)
        val schemaFile = File(rimeDir, "$targetId.schema.yaml")
        if (!schemaFile.isFile) return null
        val schemaText = runCatching { schemaFile.readText() }.getOrNull() ?: return null
        val customFile = File(rimeDir, "$targetId.custom.yaml")
        val customText = customFile.takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }
        val bundledCustomFile = File(rimeDir, "custom/$targetId.custom.yaml")
        val bundledCustomText = bundledCustomFile.takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }
        val algebraFile = File(rimeDir, "wanxiang_algebra.yaml")
        val algebraText = algebraFile.takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }
        return parseSchemaConfig(
            schemaId = targetId,
            schemaText = schemaText,
            customText = customText,
            bundledCustomText = bundledCustomText,
            algebraText = algebraText,
        )
    }

    /** 纯函数解析器：供运行时与 JVM 单元测试共用。 */
    internal fun parseSchemaConfig(
        schemaId: String,
        schemaText: String,
        customText: String?,
        bundledCustomText: String? = null,
        algebraText: String? = null,
    ): ExternalSchemaConfigModel {
        val cleanSchema = schemaText.trimStart('\uFEFF')
        val displayName = SchemaManager.extractSchemaBlock(cleanSchema)?.let {
            runCatching { SchemaManager.yaml.decodeFromString(SchemaYaml.serializer(), it).schema.name }.getOrNull()
        }?.takeIf { it.isNotBlank() } ?: schemaId

        val switches = parseSwitches(cleanSchema, customText)
        val wanxiang = parseWanxiangConfig(
            schemaId = schemaId,
            schemaText = cleanSchema,
            customText = customText,
            bundledCustomText = bundledCustomText,
            algebraText = algebraText,
        )
        return ExternalSchemaConfigModel(
            schemaId = schemaId,
            displayName = displayName,
            switches = switches,
            wanxiang = wanxiang,
            hasCustomYaml = !customText.isNullOrBlank(),
            hasBundledCustomTemplate = !bundledCustomText.isNullOrBlank(),
        )
    }

    private class RawSwitchEntry(
        val index: Int,
        var name: String? = null,
        val options: MutableList<String> = mutableListOf(),
        val states: MutableList<String> = mutableListOf(),
        var reset: Int = 0,
    )

    internal fun parseSwitches(schemaText: String, customText: String?): List<ExternalSchemaSwitch> {
        val overrides = parseSwitchResetOverrides(customText)
        val lines = schemaText.lines()
        val startIdx = lines.indexOfFirst { it.trimEnd() == "switches:" || Regex("^switches:\\s*(#.*)?$").matches(it) }
        if (startIdx < 0) return emptyList()

        val entries = mutableListOf<RawSwitchEntry>()
        var current: RawSwitchEntry? = null
        var listField: String? = null // "options" | "states" when written as multi-line YAML list

        for (i in (startIdx + 1) until lines.size) {
            val rawLine = lines[i]
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            val indent = rawLine.indexOfFirst { !it.isWhitespace() }
            if (indent == 0) break // next top-level YAML key

            val stripped = stripInlineComment(rawLine)
            val body = stripped.trim()
            if (body.isEmpty()) continue

            if (indent <= 2 && body.startsWith("-")) {
                listField = null
                val entry = RawSwitchEntry(entries.size)
                entries.add(entry)
                current = entry
                val rest = body.removePrefix("-").trim()
                if (rest.isNotEmpty()) {
                    parseSwitchKeyValue(rest, entry)?.let { listField = it }
                }
                continue
            }

            val entry = current ?: continue
            if (body.startsWith("-") && listField != null) {
                val item = unquoteYamlScalar(body.removePrefix("-").trim())
                if (item.isNotEmpty()) {
                    if (listField == "options") entry.options.add(item)
                    else if (listField == "states") entry.states.add(item)
                }
            } else {
                listField = parseSwitchKeyValue(body, entry)
            }
        }

        return entries.mapNotNull { entry ->
            val name = entry.name?.takeIf { it.isNotBlank() }
            val opts = entry.options.filter { it.isNotBlank() }
            val states = entry.states
            if (name != null && name in MANAGED_BY_CJIME_SWITCHES) return@mapNotNull null
            if (opts.isNotEmpty() && opts.all { it in MANAGED_BY_CJIME_SWITCHES }) return@mapNotNull null
            if (states.isEmpty()) return@mapNotNull null
            if (name == null && opts.size < 2) return@mapNotNull null

            val maxVal = if (opts.isNotEmpty()) opts.lastIndex else 1
            val defaultReset = entry.reset.coerceIn(0, maxVal)
            val currentReset = (overrides[entry.index] ?: defaultReset).coerceIn(0, maxVal)
            val title = resolveSwitchTitle(name, opts, states)
            ExternalSchemaSwitch(
                index = entry.index,
                name = name,
                options = opts,
                states = states,
                title = title,
                defaultReset = defaultReset,
                currentReset = currentReset,
            )
        }
    }

    private fun parseSwitchKeyValue(text: String, entry: RawSwitchEntry): String? {
        val colon = text.indexOf(':')
        if (colon <= 0) return null
        val key = text.substring(0, colon).trim()
        val value = text.substring(colon + 1).trim()
        return when (key) {
            "name" -> {
                entry.name = unquoteYamlScalar(value)
                null
            }
            "reset" -> {
                value.toIntOrNull()?.let { entry.reset = it }
                null
            }
            "options" -> {
                if (value.isEmpty()) "options"
                else {
                    entry.options.clear()
                    entry.options.addAll(parseInlineYamlList(value))
                    null
                }
            }
            "states" -> {
                if (value.isEmpty()) "states"
                else {
                    entry.states.clear()
                    entry.states.addAll(parseInlineYamlList(value))
                    null
                }
            }
            else -> null
        }
    }

    private fun parseSwitchResetOverrides(customText: String?): Map<Int, Int> {
        if (customText.isNullOrBlank()) return emptyMap()
        val out = linkedMapOf<Int, Int>()
        val rx = Regex("^\\s*['\"]?switches/@(\\d+)/reset['\"]?\\s*:\\s*(\\d+)")
        customText.lineSequence().forEach { line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("#")) return@forEach
            val m = rx.find(stripInlineComment(line)) ?: return@forEach
            val idx = m.groupValues[1].toIntOrNull() ?: return@forEach
            val v = m.groupValues[2].toIntOrNull() ?: return@forEach
            out[idx] = v
        }
        return out
    }

    private fun resolveSwitchTitle(name: String?, options: List<String>, states: List<String>): String {
        if (name != null) {
            SWITCH_FRIENDLY_TITLES[name]?.let { return it }
        }
        if (options.isNotEmpty()) {
            val optSet = options.toSet()
            OPTION_GROUP_FRIENDLY_TITLES.firstOrNull { (keys, _) -> optSet.intersect(keys).size >= 2 }?.let { return it.second }
            return states.joinToString(" / ")
        }
        val onLabel = states.getOrNull(1).orEmpty().trim()
        val offLabel = states.getOrNull(0).orEmpty().trim()
        if (onLabel.endsWith("开") && offLabel.endsWith("关") && onLabel.dropLast(1) == offLabel.dropLast(1)) {
            val base = onLabel.dropLast(1)
            if (base.isNotEmpty()) return base
        }
        if (offLabel.isNotEmpty() && onLabel.isNotEmpty()) return "$offLabel / $onLabel"
        return name ?: states.firstOrNull().orEmpty()
    }

    internal fun parseWanxiangConfig(
        schemaId: String,
        schemaText: String,
        customText: String?,
        bundledCustomText: String?,
        algebraText: String?,
    ): WanxiangConfigModel? {
        val combined = listOfNotNull(schemaText, customText, bundledCustomText).joinToString("\n")
        if (!combined.contains("wanxiang_algebra:")) return null

        val customRules = extractWanxiangAlgebraPatchRules(customText)
        val schemaRules = extractWanxiangAlgebraPatchRules(schemaText)
        val bundledRules = extractWanxiangAlgebraPatchRules(bundledCustomText)
        val activeRules = when {
            customRules.isNotEmpty() -> customRules
            schemaRules.isNotEmpty() -> schemaRules
            else -> bundledRules
        }
        if (activeRules.isEmpty()) return null

        val profileRegex = Regex("^wanxiang_algebra:/(pro|base|lite)/([^/\\s#]+)$")
        val topRegex = Regex("^wanxiang_algebra:/([^/\\s#]+)$")

        val detectedProfile = activeRules.firstNotNullOfOrNull { profileRegex.find(it)?.groupValues?.get(1) }
            ?: bundledRules.firstNotNullOfOrNull { profileRegex.find(it)?.groupValues?.get(1) }
            ?: if (schemaId == "wanxiang_pro") "pro" else "base"

        val parsedAlgebra = parseWanxiangAlgebraFile(algebraText, detectedProfile)

        var selectedScheme: String? = null
        var auxMode: String? = null
        val enabledFuzzy = linkedSetOf<String>()
        var layoutRule: String? = null
        val extraRules = mutableListOf<String>()

        for (rule in activeRules) {
            val pm = profileRegex.find(rule)
            if (pm != null) {
                val item = pm.groupValues[2]
                when {
                    item == "直接辅助" || item == "间接辅助" -> auxMode = item
                    selectedScheme == null -> selectedScheme = item
                    else -> extraRules.add(rule)
                }
                continue
            }
            val tm = topRegex.find(rule)
            if (tm != null) {
                val item = tm.groupValues[1]
                when {
                    item.startsWith("模糊音_") -> enabledFuzzy.add(item)
                    item in setOf("26jian", "18jian", "14jian", "9jian") -> layoutRule = item
                    else -> extraRules.add(rule)
                }
                continue
            }
            extraRules.add(rule)
        }

        if (layoutRule == null) {
            layoutRule = bundledRules.firstNotNullOfOrNull { r ->
                topRegex.find(r)?.groupValues?.get(1)?.takeIf { it in setOf("26jian", "18jian", "14jian", "9jian") }
            }
        }

        val availableSchemes = parsedAlgebra.schemes.ifEmpty {
            listOfNotNull(selectedScheme)
        }
        val supportsAuxMode = detectedProfile == "pro" &&
            (parsedAlgebra.hasDirectAndIndirectAux || auxMode == "直接辅助" || auxMode == "间接辅助")
        val hasCjimeMixed = combined.contains("[CJIME混输]") || (algebraText?.contains("[CJIME混输]") == true)

        return WanxiangConfigModel(
            profile = detectedProfile,
            availableSchemes = availableSchemes,
            selectedScheme = selectedScheme,
            supportsAuxMode = supportsAuxMode,
            auxMode = auxMode,
            availableFuzzyOptions = parsedAlgebra.fuzzyOptions,
            enabledFuzzyRules = enabledFuzzy,
            layoutRule = layoutRule,
            extraAlgebraRules = extraRules,
            hasCjimeMixedPatch = hasCjimeMixed,
        )
    }

    private data class ParsedWanxiangAlgebra(
        val schemes: List<String>,
        val hasDirectAndIndirectAux: Boolean,
        val fuzzyOptions: List<WanxiangFuzzyOption>,
    )

    private fun parseWanxiangAlgebraFile(algebraText: String?, profile: String): ParsedWanxiangAlgebra {
        if (algebraText.isNullOrBlank()) {
            return ParsedWanxiangAlgebra(emptyList(), false, emptyList())
        }
        val schemes = linkedSetOf<String>()
        var hasDirect = false
        var hasIndirect = false
        val fuzzy = linkedMapOf<String, WanxiangFuzzyOption>()

        val lines = algebraText.lines()
        var currentTop: String? = null
        var profileChildIndent: String? = null
        val topKeyRx = Regex("^([^\\s#:][^:]*):\\s*(#.*)?$")
        val indentedKeyRx = Regex("^([ \\t]+)([^\\s#:][^:]*):\\s*(#.*)?$")

        for (rawLine in lines) {
            if (rawLine.isBlank() || rawLine.trimStart().startsWith("#")) continue
            val tm = topKeyRx.matchEntire(rawLine)
            if (tm != null) {
                val key = unquoteYamlScalar(tm.groupValues[1].trim())
                currentTop = key
                profileChildIndent = null
                if (key.startsWith("模糊音_")) {
                    val label = FUZZY_FRIENDLY_LABELS[key] ?: key.removePrefix("模糊音_").replace("_", " / ")
                    fuzzy[key] = WanxiangFuzzyOption(key, label)
                }
                continue
            }
            if (currentTop == profile) {
                val sm = indentedKeyRx.matchEntire(rawLine)
                if (sm != null) {
                    val indentStr = sm.groupValues[1]
                    if (profileChildIndent == null) profileChildIndent = indentStr
                    if (indentStr == profileChildIndent) {
                        val sub = unquoteYamlScalar(sm.groupValues[2].trim())
                        when (sub) {
                            "直接辅助" -> hasDirect = true
                            "间接辅助" -> hasIndirect = true
                            else -> if (sub !in NON_SCHEME_ALGEBRA_KEYS && !sub.startsWith("模糊音_") && !sub.endsWith("提权")) {
                                schemes.add(sub)
                            }
                        }
                    }
                }
            }
        }
        return ParsedWanxiangAlgebra(
            schemes = schemes.toList(),
            hasDirectAndIndirectAux = hasDirect && hasIndirect,
            fuzzyOptions = fuzzy.values.toList(),
        )
    }

    private fun extractWanxiangAlgebraPatchRules(yamlText: String?): List<String> {
        if (yamlText.isNullOrBlank()) return emptyList()
        val lines = yamlText.lines()
        val out = mutableListOf<String>()
        var inAlgebra = false
        var algebraIndent = -1
        for (raw in lines) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            val indent = raw.indexOfFirst { !it.isWhitespace() }
            if (inAlgebra && indent <= algebraIndent) {
                inAlgebra = false
            }
            if (!inAlgebra) {
                val keyPart = stripInlineComment(trimmed).trim()
                val colon = keyPart.indexOf(':')
                if (colon > 0) {
                    val key = unquoteYamlScalar(keyPart.substring(0, colon))
                    if (key in ALGEBRA_PATCH_KEYS) {
                        val valuePart = keyPart.substring(colon + 1).trim()
                        when {
                            valuePart.isEmpty() -> {
                                inAlgebra = true
                                algebraIndent = indent
                            }
                            valuePart.startsWith("[") -> {
                                parseInlineYamlList(valuePart)
                                    .filter { it.startsWith("wanxiang_algebra:") }
                                    .forEach { out.add(it) }
                            }
                            else -> {
                                val single = unquoteYamlScalar(valuePart)
                                if (single.startsWith("wanxiang_algebra:")) out.add(single)
                            }
                        }
                    }
                }
                continue
            }
            val cleaned = stripInlineComment(trimmed).trim()
            if (cleaned.startsWith("-")) {
                val item = unquoteYamlScalar(cleaned.removePrefix("-").trim())
                if (item.startsWith("wanxiang_algebra:")) {
                    out.add(item)
                }
            }
        }
        return out
    }

    /**
     * 纯函数：无损更新 `<schemaId>.custom.yaml` 文本。
     * 仅改动 `switches/@N/reset` 与（若启用万象修改）`speller/algebra:`，其余自定义 patch 与注释原样保留。
     */
    internal fun buildUpdatedCustomYaml(
        existingCustomText: String?,
        bundledCustomText: String?,
        model: ExternalSchemaConfigModel,
        switchResets: Map<Int, Int>,
        wanxiangSelection: WanxiangSelection?,
    ): String {
        val baseText = when {
            !existingCustomText.isNullOrBlank() -> existingCustomText
            wanxiangSelection != null && !bundledCustomText.isNullOrBlank() -> bundledCustomText
            else -> "patch:\n"
        }

        val lines = baseText.replace("\r\n", "\n").split("\n").toMutableList()
        while (lines.isNotEmpty() && lines.last().isEmpty()) lines.removeAt(lines.lastIndex)

        var patchIdx = lines.indexOfFirst { Regex("^patch:\\s*(#.*)?$").matches(it) }
        if (patchIdx < 0) {
            if (lines.isNotEmpty()) lines.add("")
            lines.add("patch:")
            patchIdx = lines.lastIndex
        }

        // 1. 更新或插入万象 speller/algebra/__patch
        val wx = model.wanxiang
        if (wx != null && wanxiangSelection != null) {
            val newBlock = buildList {
                add("  speller/algebra:")
                add("    __patch:")
                wanxiangSelection.enabledFuzzyRules.forEach { fuzzy ->
                    add("      - wanxiang_algebra:/$fuzzy")
                }
                val scheme = wanxiangSelection.scheme ?: wx.selectedScheme
                if (!scheme.isNullOrBlank()) {
                    add("      - wanxiang_algebra:/${wx.profile}/$scheme")
                }
                val aux = wanxiangSelection.auxMode ?: wx.auxMode
                if (wx.supportsAuxMode && !aux.isNullOrBlank()) {
                    add("      - wanxiang_algebra:/${wx.profile}/$aux")
                }
                wx.extraAlgebraRules.forEach { extra ->
                    add("      - $extra")
                }
                wx.layoutRule?.takeIf { it.isNotBlank() }?.let { layout ->
                    add("      - wanxiang_algebra:/$layout")
                }
            }

            var insertAt: Int? = null
            var scan = patchIdx + 1
            while (scan < lines.size) {
                val raw = lines[scan]
                val trimmed = raw.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    scan++
                    continue
                }
                val indent = raw.indexOfFirst { !it.isWhitespace() }
                if (indent == 0) break // 离开 patch: 块
                val keyPart = stripInlineComment(trimmed).trim()
                val colon = keyPart.indexOf(':')
                val key = if (colon > 0) unquoteYamlScalar(keyPart.substring(0, colon)) else null
                if (key in CUSTOM_ALGEBRA_PATCH_KEYS) {
                    var end = scan + 1
                    while (end < lines.size) {
                        val nextRaw = lines[end]
                        val nextTrimmed = nextRaw.trim()
                        if (nextTrimmed.isEmpty()) {
                            end++
                            continue
                        }
                        val nextIndent = nextRaw.indexOfFirst { !it.isWhitespace() }
                        if (nextIndent <= indent) break
                        end++
                    }
                    while (end > scan + 1 && lines[end - 1].isBlank()) end--
                    if (insertAt == null) insertAt = scan
                    lines.subList(scan, end).clear()
                    continue
                }
                scan++
            }
            lines.addAll(insertAt ?: (patchIdx + 1), newBlock)
        }

        // 2. 更新开关 reset 补丁（仅写偏离默认值的项；恢复默认的移除旧覆盖行）
        val switchByIdx = model.switches.associateBy { it.index }
        val managedSwitchIndices = switchByIdx.keys
        val switchPatchRx = Regex("^\\s*['\"]?switches/@(\\d+)/reset['\"]?\\s*:")

        val updatedLines = mutableListOf<String>()
        val writtenSwitchIndices = hashSetOf<Int>()
        for (line in lines) {
            val trimmed = line.trimStart()
            if (!trimmed.startsWith("#")) {
                val m = switchPatchRx.find(stripInlineComment(line))
                if (m != null) {
                    val idx = m.groupValues[1].toIntOrNull()
                    if (idx != null && idx in managedSwitchIndices) {
                        val sw = switchByIdx.getValue(idx)
                        val desired = switchResets[idx] ?: sw.currentReset
                        if (desired != sw.defaultReset && writtenSwitchIndices.add(idx)) {
                            updatedLines.add("  \"switches/@$idx/reset\": $desired")
                        }
                        continue
                    }
                }
            }
            updatedLines.add(line)
        }

        val toAppend = model.switches.mapNotNull { sw ->
            val desired = switchResets[sw.index] ?: sw.currentReset
            if (desired != sw.defaultReset && sw.index !in writtenSwitchIndices) {
                "  \"switches/@${sw.index}/reset\": $desired"
            } else null
        }
        if (toAppend.isNotEmpty()) {
            updatedLines.addAll(toAppend)
        }

        return updatedLines.joinToString("\n").trimEnd() + "\n"
    }

    /** 保存配置到 `<schemaId>.custom.yaml` 并自动应用（当前方案纯开关即时热生效 + 后台增量部署）。 */
    fun saveAndApply(
        context: Context,
        model: ExternalSchemaConfigModel,
        switchResets: Map<Int, Int>,
        wanxiangSelection: WanxiangSelection?,
    ): Result<Unit> = runCatching {
        val rimeDir = SchemaManager.getRimeDir(context)
        val customFile = File(rimeDir, "${model.schemaId}.custom.yaml")
        val existingText = customFile.takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }
        val bundledText = File(rimeDir, "custom/${model.schemaId}.custom.yaml")
            .takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }

        val nextContent = buildUpdatedCustomYaml(
            existingCustomText = existingText,
            bundledCustomText = bundledText,
            model = model,
            switchResets = switchResets,
            wanxiangSelection = wanxiangSelection,
        )
        val tmp = File(rimeDir, "${model.schemaId}.custom.yaml.tmp")
        tmp.writeText(nextContent, Charsets.UTF_8)
        if (!tmp.renameTo(customFile)) {
            customFile.writeText(nextContent, Charsets.UTF_8)
            tmp.delete()
        }

        // 若正在使用此方案，先把改动后的开关同步到运行中引擎，立即生效
        applyLiveSwitchesIfActive(context, model, switchResets)
        SchemaChangeApplier.request(context.applicationContext)
    }

    /** 移除 `<schemaId>.custom.yaml` 恢复原方案默认配置并触发增量部署。 */
    fun resetCustomYaml(context: Context, schemaId: String): Result<Unit> = runCatching {
        val targetId = resolveTargetSchemaId(schemaId)
        val customFile = File(SchemaManager.getRimeDir(context), "$targetId.custom.yaml")
        if (customFile.isFile) {
            check(customFile.delete()) { "无法删除 ${customFile.name}" }
        }
        SchemaChangeApplier.request(context.applicationContext)
    }

    private fun applyLiveSwitchesIfActive(
        context: Context,
        model: ExternalSchemaConfigModel,
        switchResets: Map<Int, Int>,
    ) {
        if (!RimeEngine.isInitialized()) return
        if (resolveTargetSchemaId(SettingsPreferences.getCurrentSchema(context)) != model.schemaId) return
        val engine = RimeEngine.getInstance()
        model.switches.forEach { sw ->
            val target = switchResets[sw.index] ?: return@forEach
            if (sw.isMultiOption) {
                sw.options.forEachIndexed { idx, opt ->
                    val enabled = idx == target
                    engine.setOption(opt, enabled)
                    if (opt != "ascii_mode") engine.setUserConfigBool("var/option/$opt", enabled)
                }
            } else if (sw.name != null) {
                val enabled = target == 1
                engine.setOption(sw.name, enabled)
                if (sw.name != "ascii_mode") engine.setUserConfigBool("var/option/${sw.name}", enabled)
            }
        }
    }

    private fun stripInlineComment(line: String): String {
        var inSingle = false
        var inDouble = false
        for (i in line.indices) {
            val c = line[i]
            when {
                c == '\'' && !inDouble -> inSingle = !inSingle
                c == '"' && !inSingle -> inDouble = !inDouble
                c == '#' && !inSingle && !inDouble -> return line.substring(0, i)
            }
        }
        return line
    }

    private fun unquoteYamlScalar(raw: String): String {
        val t = raw.trim()
        if (t.length >= 2 && ((t.startsWith("\"") && t.endsWith("\"")) || (t.startsWith("'") && t.endsWith("'")))) {
            return t.substring(1, t.length - 1)
        }
        return t
    }

    private fun parseInlineYamlList(raw: String): List<String> {
        val t = raw.trim()
        if (!t.startsWith("[") || !t.endsWith("]")) return emptyList()
        val inner = t.substring(1, t.length - 1)
        return inner.split(",").map { unquoteYamlScalar(it) }.filter { it.isNotEmpty() }
    }
}
