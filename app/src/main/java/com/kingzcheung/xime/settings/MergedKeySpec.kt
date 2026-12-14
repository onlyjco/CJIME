package com.kingzcheung.xime.settings

/**
 * 合并键（双字母键组 + 单字母键）的只读编码规格：
 * - 只表达按键到编码 token 的纯映射关系，不携带皮肤作用域、分体规则或渲染宽度等物理 UI 策略；
 * - 同一个编码指纹表示完全等价的按键字母映射（仅调换键位顺序不改指纹；拆分或重组任意一组则指纹变化）。
 */
data class MergedKeySpec(
    /** 有序的多字母键组（小写规范化，当前仅支持双字母，如 "qw"、"er"）。 */
    val groups: List<String>,
    /** 单字母键集合（小写，如 'l'、'm'、'v'）。 */
    val singleLetters: Set<Char>,
) {
    /** 多字母键组快速查表集合。 */
    val groupSet: Set<String> = groups.toSet()

    /** 是否实际包含多字母合并键（乱序十七等纯单字母布局为 false）。 */
    val hasMultiLetterKeys: Boolean get() = groups.isNotEmpty()

    /** 每个多字母键组的大写代表编码 token（如 "qw" -> 'Q'）。 */
    val groupRepTokens: Map<String, Char> = groups.associateWith { it.first().uppercaseChar() }

    /** 任意小写字母 -> 所属多字母键组（仅多字母组，单字母不在其中）。 */
    val letterToGroup: Map<Char, String> = buildMap {
        for (g in groups) {
            for (ch in g) put(ch, g)
        }
    }

    /** 任意小写字母 -> 大写歧义协议下点按发送的编码字符（多字母组发首字母大写，单字母发自身小写）。 */
    val letterToUpperTapToken: Map<Char, Char> = buildMap {
        for (g in groups) {
            val rep = g.first().uppercaseChar()
            for (ch in g) put(ch, rep)
        }
        for (ch in singleLetters) {
            if (ch !in this) put(ch, ch)
        }
    }

    /** 任意小写字母 -> 旧版小写协议下点按发送的编码字符（多字母组发首字母小写，单字母发自身小写）。 */
    val letterToLowerTapToken: Map<Char, Char> = buildMap {
        for (g in groups) {
            val rep = g.first().lowercaseChar()
            for (ch in g) put(ch, rep)
        }
        for (ch in singleLetters) {
            if (ch !in this) put(ch, ch)
        }
    }

    /** 全部 26 个英文字母是否都已被当前规格覆盖（用于英文词表与短语映射校验）。 */
    val coversAllLatinLetters: Boolean
        get() = ('a'..'z').all { it in letterToUpperTapToken }

    /** 大写歧义协议下的合法点按 token 字符表（如内置 14 键为 "QETUOADGJZCBlm"）。 */
    val upperTapAlphabet: String = buildString {
        groups.forEach { append(it.first().uppercaseChar()) }
        singleLetters.sorted().forEach { append(it) }
    }

    /** 旧版小写协议下的合法点按 token 字符表（如 17 键为 "qwryioasdfhjklzxvbm" 等）。 */
    val lowerTapAlphabet: String = buildString {
        groups.forEach { append(it.first().lowercaseChar()) }
        singleLetters.sorted().forEach { append(it) }
    }

    /** 仅由编码分组决定的稳定指纹（用于决定派生词表/英文副本能否共享，与物理排布位置无关）。 */
    val fingerprint: String = buildString {
        append(groups.sorted().joinToString(","))
        if (singleLetters.isNotEmpty()) {
            append("|")
            singleLetters.sorted().forEach(::append)
        }
    }

    /** 短稳定标识（内置 14 键固定为 "k14" 以保持旧词典名兼容，其余按分组指纹哈希）。 */
    val shortId: String
        get() {
            if (fingerprint == BUILTIN_14.fingerprint) return "k14"
            val hash = fingerprint.fold(0x811c9dc5u) { h, c -> (h xor c.code.toUInt()) * 0x01000193u }
            return "m_${hash.toString(16).padStart(8, '0')}"
        }

    /**
     * 把原始小写字母/数字编码串映射成当前合并键点按编码串；
     * 若出现无法映射的字符返回 null。
     */
    fun encodeTapTokens(
        raw: String,
        uppercaseAmbiguous: Boolean = true,
        allowDigits: Boolean = false,
    ): String? {
        if (raw.isEmpty()) return null
        val table = if (uppercaseAmbiguous) letterToUpperTapToken else letterToLowerTapToken
        val out = StringBuilder(raw.length)
        for (c in raw) {
            val lc = c.lowercaseChar()
            when {
                lc in 'a'..'z' -> {
                    val mapped = table[lc] ?: return null
                    out.append(mapped)
                }
                allowDigits && c in '0'..'9' -> out.append(c)
                else -> return null
            }
        }
        return out.toString()
    }

    /** 大写歧义协议下把键盘发来的按键转成 Rime 编码字符；非编码键返回 null。 */
    fun tapToUpperAmbiguousToken(key: String): String? = when {
        key in groupSet -> key.first().uppercase()
        key.length == 1 && (key[0].lowercaseChar() in 'a'..'z' || key == ";" || key == "'") -> key.lowercase()
        else -> null
    }

    /** 小写合并协议下把键盘发来的按键转成 Rime 编码字符；非编码键返回 null。 */
    fun tapToLowerMergedToken(key: String): String? = when {
        key in groupSet -> key.first().lowercase()
        key.length == 1 && (key[0].lowercaseChar() in 'a'..'z' || key == ";" || key == "'") -> key.lowercase()
        else -> null
    }

    /** 判断单个已输入字符属于哪个多字母键组（接受该组大写代表字母或组内任意小写字母）。 */
    fun groupForSingleChar(ch: Char): String? =
        groups.firstOrNull { ch == it.first().uppercaseChar() || ch in it }

    companion object {
        val EMPTY = MergedKeySpec(emptyList(), emptySet())

        val BUILTIN_14 = MergedKeySpec(
            groups = listOf("qw", "er", "ty", "ui", "op", "as", "df", "gh", "jk", "zx", "cv", "bn"),
            singleLetters = setOf('l', 'm'),
        )

        /** 内置 17 键默认分组兜底（未加载 xime.yaml 时仍能构造准确规格）。 */
        val BUILTIN_17 = MergedKeySpec(
            groups = listOf("we", "rt", "yu", "op", "sd", "fg", "jk", "xc", "bn"),
            singleLetters = setOf('q', 'i', 'a', 'h', 'l', 'z', 'v', 'm'),
        )

        /** 内置 18 键默认分组兜底（未加载 xime.yaml 时仍能构造准确规格）。 */
        val BUILTIN_18 = MergedKeySpec(
            groups = listOf("we", "rt", "io", "sd", "fg", "jk", "xc", "bn"),
            singleLetters = setOf('q', 'y', 'u', 'p', 'a', 'h', 'l', 'z', 'v', 'm'),
        )

        /** 从行格子列表（如 CustomKeyboardLayout.typingRows() 或 section rows）构造只读 MergedKeySpec。 */
        fun fromCells(cells: Iterable<String>): MergedKeySpec {
            val groups = ArrayList<String>()
            val singles = LinkedHashSet<Char>()
            for (raw in cells) {
                val cell = raw.trim().lowercase()
                if (cell.isEmpty() || !cell.all { it in 'a'..'z' }) continue
                if (cell.length == 2) {
                    if (cell !in groups) groups.add(cell)
                } else if (cell.length == 1) {
                    singles.add(cell[0])
                }
            }
            val inGroups = groups.flatMap { it.toList() }.toSet()
            singles.removeAll(inGroups)
            if (groups.isEmpty() && singles.isEmpty()) return EMPTY
            return MergedKeySpec(groups = groups, singleLetters = singles)
        }
    }
}

/** 方案当前生效的编码协议类型（与物理布局分类、皮肤作用域解耦）。 */
enum class InputEncodingProtocol {
    /** 26 键或单字母合并布局（如乱序 17）：每个按键发送精确小写字母。 */
    EXACT_LETTERS,
    /** 合并键大写歧义协议（内置 14 键、自建合并键及其双拼版本）：合并键发大写代表字母，侧滑/点选单字母发小写。 */
    UPPER_AMBIGUOUS,
    /** 旧版/17/18 键小写合并协议：合并键点按发首字母小写。 */
    LEGACY_LOWER,
    /** 九键、笔画、注音、缺失定义或未知导入方案等不适用上述字母协议的方案。 */
    OPAQUE,
}

/**
 * 方案/布局的只读编码能力描述（业务层唯一真源）。
 */
data class InputEncodingCapability(
    val schemaId: String,
    val layout: InputLayout,
    val protocol: InputEncodingProtocol,
    val mergedSpec: MergedKeySpec,
) {
    /** 是否实际含多字母合并键（控制双字母侧滑、方向盘、单键选字等）。 */
    val hasMultiLetterKeys: Boolean get() = mergedSpec.hasMultiLetterKeys

    /** 是否属于已知合并键协议（大写歧义或小写合并）。 */
    val isMergedKeyProtocol: Boolean
        get() = hasMultiLetterKeys &&
            (protocol == InputEncodingProtocol.UPPER_AMBIGUOUS || protocol == InputEncodingProtocol.LEGACY_LOWER)

    /** 局部改词中的按键映射是否已定义且可用（放行条件与事件处理必须同源，杜绝吞键）。 */
    val supportsSentenceDragEditKeys: Boolean
        get() = protocol == InputEncodingProtocol.EXACT_LETTERS ||
            protocol == InputEncodingProtocol.UPPER_AMBIGUOUS ||
            protocol == InputEncodingProtocol.LEGACY_LOWER

    /** 局部改词中把键盘按键转成追加到编码的文本；不支持或非编码键返回 null。 */
    fun sentenceEditKey(key: String, asciiMode: Boolean): String? {
        if (asciiMode) {
            return if (key.length == 1 && (key[0].lowercaseChar() in 'a'..'z' || key == ";" || key == "'")) key.lowercase() else null
        }
        return when (protocol) {
            InputEncodingProtocol.UPPER_AMBIGUOUS -> mergedSpec.tapToUpperAmbiguousToken(key)
            InputEncodingProtocol.EXACT_LETTERS ->
                if (key.length == 1 && (key[0].lowercaseChar() in 'a'..'z' || key == ";" || key == "'")) key.lowercase() else null
            InputEncodingProtocol.LEGACY_LOWER -> mergedSpec.tapToLowerMergedToken(key)
            InputEncodingProtocol.OPAQUE -> null
        }
    }

    /** 是否支持停顿纠错/整句补算的字符集校验（按当前协议真实 token 集校验，不再写死内置 14 键白名单）。 */
    fun matchesPauseTapInput(input: String, allowSeparator: Boolean): Boolean = when (protocol) {
        InputEncodingProtocol.UPPER_AMBIGUOUS ->
            mergedSpec.upperTapAlphabet.isNotEmpty() && input.all { it in mergedSpec.upperTapAlphabet }
        InputEncodingProtocol.EXACT_LETTERS ->
            if (allowSeparator) input.all { it in 'a'..'z' || it == '\'' } && input.count { it in 'a'..'z' } >= 4
            else input.all { it in 'a'..'z' }
        InputEncodingProtocol.LEGACY_LOWER, InputEncodingProtocol.OPAQUE -> false
    }

    /** 供音节条/缓存使用的编码规格指纹（区分不同键组布局）。 */
    val cacheKey: String get() = "${protocol.name}:${mergedSpec.fingerprint}"
}

/**
 * 集中解析当前方案/布局的只读编码能力：
 * 业务消费者统一走这里，不再各自写 `layout == MERGED14` 与 `CustomKeyboardLayouts.forSchema(...)` 分叉。
 */
object InputEncodingResolver {
    fun resolve(
        profile: InputProfile,
        schemaId: String = (profile.engineProfile as? EngineProfile.Rime)?.schemaId.orEmpty(),
    ): InputEncodingCapability = resolve(profile.layout, schemaId)

    fun resolve(schemaId: String): InputEncodingCapability {
        val profile = if (KeysConfigHelper.hasLoadedLayoutBindings) InputProfiles.current(schemaId)
        else InputProfiles.describe(schemaId)
        return resolve(profile.layout, schemaId)
    }

    fun resolve(layout: InputLayout, schemaId: String): InputEncodingCapability {
        // 先核查用户自建布局（custom_pinyin_*）：未加载时 InputProfiles.describe 会兜底为 QWERTY，
        // 必须在此拦截为 OPAQUE，绝不能把缺失定义的自建合并布局误当普通 26 键。
        val custom = CustomKeyboardLayouts.forSchema(schemaId) ?: CustomKeyboardLayouts.find(layout.id)
        if (custom != null) {
            if (!custom.valid()) {
                return InputEncodingCapability(schemaId, layout, InputEncodingProtocol.OPAQUE, MergedKeySpec.EMPTY)
            }
            val spec = MergedKeySpec.fromCells(custom.typingRows().flatten())
            val protocol = if (spec.hasMultiLetterKeys) InputEncodingProtocol.UPPER_AMBIGUOUS else InputEncodingProtocol.EXACT_LETTERS
            return InputEncodingCapability(schemaId, layout, protocol, spec)
        }
        val isMissingSavedCustom = (schemaId.startsWith("custom_pinyin_") || layout.id.startsWith("custom_pinyin_")) &&
            schemaId !in BuiltinLetterLayouts.ids && layout.id !in BuiltinLetterLayouts.ids
        if (isMissingSavedCustom) {
            return InputEncodingCapability(schemaId, layout, InputEncodingProtocol.OPAQUE, MergedKeySpec.EMPTY)
        }

        if (layout.kind == LayoutKind.ALPHABETIC) {
            return InputEncodingCapability(schemaId, layout, InputEncodingProtocol.EXACT_LETTERS, MergedKeySpec.EMPTY)
        }
        if (layout.kind != LayoutKind.MERGED) {
            return InputEncodingCapability(schemaId, layout, InputEncodingProtocol.OPAQUE, MergedKeySpec.EMPTY)
        }
        if (layout == InputLayout.MERGED14) {
            return InputEncodingCapability(schemaId, layout, InputEncodingProtocol.UPPER_AMBIGUOUS, MergedKeySpec.BUILTIN_14)
        }

        // 配置段式布局（如乱序 17、内置 17/18 键、导入布局的自定义 section）。
        if (KeysConfigHelper.isSingleLetterSection(layout.id)) {
            val spec = KeysConfigHelper.mergedSectionSpec(layout.id)
            return InputEncodingCapability(schemaId, layout, InputEncodingProtocol.EXACT_LETTERS, spec)
        }
        if (layout.id == "qwerty_17") {
            val loaded = KeysConfigHelper.mergedSectionSpec(layout.id).takeIf { it.hasMultiLetterKeys } ?: MergedKeySpec.BUILTIN_17
            return InputEncodingCapability(schemaId, layout, InputEncodingProtocol.LEGACY_LOWER, loaded)
        }
        if (layout.id == "qwerty_18") {
            val loaded = KeysConfigHelper.mergedSectionSpec(layout.id).takeIf { it.hasMultiLetterKeys } ?: MergedKeySpec.BUILTIN_18
            return InputEncodingCapability(schemaId, layout, InputEncodingProtocol.LEGACY_LOWER, loaded)
        }
        val sectionSpec = KeysConfigHelper.mergedSectionSpec(layout.id)
        if (sectionSpec.hasMultiLetterKeys && KeysConfigHelper.sectionTapsLowercaseLetters(layout.id)) {
            return InputEncodingCapability(schemaId, layout, InputEncodingProtocol.LEGACY_LOWER, sectionSpec)
        }
        return InputEncodingCapability(schemaId, layout, InputEncodingProtocol.OPAQUE, MergedKeySpec.EMPTY)
    }

    /** 快捷获取当前方案/布局的只读多字母键组规格（非合并键方案返回 EMPTY）。 */
    fun mergedSpecFor(layout: InputLayout, schemaId: String): MergedKeySpec =
        resolve(layout, schemaId).mergedSpec
}
