package com.kingzcheung.xime.settings

/**
 * English words of imported dictionaries (Ame, Team Spirit). The Chinese pack cannot take them: a pack only
 * holds codes its main dictionary already spells. So each keyboard gets its own small English table, typed
 * the way that keyboard's bundled English words are typed, beside the bundled ones:
 * 26 keys like melt_eng, 14 keys like k14_english, nine keys like t9_english.
 */
object CellDictionaryEnglish {
    enum class Kind(val dictionary: String, val translator: String, val options: String) {
        ALPHABETIC("user_cyime_cells_en26", "table_translator",
            "enable_sentence: false, enable_user_dict: false, initial_quality: 1.1, comment_format: [\"xform/.*//\"]"),
        MERGED("user_cyime_cells_en14", "t9_english_translator",
            "enable_completion: false, enable_sentence: false, enable_user_dict: false, initial_quality: -1, " +
                "comment_format: [], completion_limit: 3, completion_keys: \"QETUOADGJZCBlm\""),
        // Nine keys: quality above ordinary Chinese words; cyime_candidate_policy keeps it off the first place.
        T9("user_cyime_cells_en9", "t9_english_translator",
            "enable_completion: false, enable_sentence: false, enable_user_dict: false, initial_quality: 1.0, " +
                "comment_format: [], digit_suffixes: false, completion_limit: 3"),
    }

    const val NAMESPACE = "cyime_cells_en"
    private const val DIGITS = "22233344455566677778889999"
    private const val KEYS14 = "ABCDEDGGUJJlmBOOQEATUCQZTZ"

    /** 具体方案对应的英文词表目标：按编码协议与合并键分组指纹隔离，避免不同分组共享错误编码副本。 */
    data class Target(
        val kind: Kind,
        val dictionary: String,
        val translator: String,
        val options: String,
        val alphabet: String,
        val mergedSpec: MergedKeySpec? = null,
        val uppercaseAmbiguous: Boolean = true,
    )

    fun targetFor(kind: Kind): Target = Target(
        kind = kind,
        dictionary = kind.dictionary,
        translator = kind.translator,
        options = kind.options,
        alphabet = if (kind == Kind.MERGED) MergedKeySpec.BUILTIN_14.upperTapAlphabet else "zyxwvutsrqponmlkjihgfedcba9876543210",
        mergedSpec = if (kind == Kind.MERGED) MergedKeySpec.BUILTIN_14 else null,
        uppercaseAmbiguous = true,
    )

    fun target(profile: InputProfile, schemaId: String = (profile.engineProfile as? EngineProfile.Rime)?.schemaId.orEmpty()): Target? {
        if (profile.layout.kind == LayoutKind.ALPHABETIC) return targetFor(Kind.ALPHABETIC)
        if (profile.layout.kind == LayoutKind.T9) return targetFor(Kind.T9)
        if (profile.layout.kind != LayoutKind.MERGED) return null
        val cap = InputEncodingResolver.resolve(profile, schemaId)
        return when (cap.protocol) {
            InputEncodingProtocol.EXACT_LETTERS -> targetFor(Kind.ALPHABETIC)
            InputEncodingProtocol.UPPER_AMBIGUOUS -> {
                val spec = cap.mergedSpec
                if (!spec.coversAllLatinLetters) return null
                if (spec.fingerprint == MergedKeySpec.BUILTIN_14.fingerprint) return targetFor(Kind.MERGED)
                val alpha = spec.upperTapAlphabet
                Target(
                    kind = Kind.MERGED,
                    dictionary = "user_cyime_cells_en_${spec.shortId}",
                    translator = Kind.MERGED.translator,
                    options = "enable_completion: false, enable_sentence: false, enable_user_dict: false, initial_quality: -1, " +
                        "comment_format: [], completion_limit: 3, completion_keys: \"$alpha\"",
                    alphabet = alpha,
                    mergedSpec = spec,
                    uppercaseAmbiguous = true,
                )
            }
            InputEncodingProtocol.LEGACY_LOWER -> {
                val spec = cap.mergedSpec
                if (!spec.coversAllLatinLetters) return null
                val alpha = spec.lowerTapAlphabet
                Target(
                    kind = Kind.MERGED,
                    dictionary = "user_cyime_cells_en_${spec.shortId}_l",
                    translator = Kind.MERGED.translator,
                    options = "enable_completion: false, enable_sentence: false, enable_user_dict: false, initial_quality: -1, " +
                        "comment_format: [], completion_limit: 3, completion_keys: \"$alpha\"",
                    alphabet = alpha,
                    mergedSpec = spec,
                    uppercaseAmbiguous = false,
                )
            }
            InputEncodingProtocol.OPAQUE -> null
        }
    }

    fun kind(layout: LayoutKind): Kind? = when (layout) {
        LayoutKind.ALPHABETIC -> Kind.ALPHABETIC
        LayoutKind.MERGED -> Kind.MERGED
        LayoutKind.T9 -> Kind.T9
        else -> null
    }

    /** What is typed for a word on 26 keys: its letters and digits, lowercase. */
    fun letters(text: String): String = text.lowercase(java.util.Locale.ROOT).filter { it in 'a'..'z' || it in '0'..'9' }

    /** The code on [kind]'s keys, or null when that keyboard cannot type it (digits on 14 keys). */
    fun code(kind: Kind, text: String): String? = code(targetFor(kind), text)

    /** The code on [target]'s actual key mapping, or null when that keyboard cannot type it. */
    fun code(target: Target, text: String): String? {
        val typed = letters(text).takeIf { it.length >= 2 } ?: return null
        return when (target.kind) {
            Kind.ALPHABETIC -> typed
            Kind.MERGED -> {
                val spec = target.mergedSpec ?: MergedKeySpec.BUILTIN_14
                if (typed.all { it in 'a'..'z' }) spec.encodeTapTokens(typed, uppercaseAmbiguous = target.uppercaseAmbiguous, allowDigits = false)
                else null
            }
            Kind.T9 -> typed.map { if (it in 'a'..'z') DIGITS[it - 'a'] else it }.joinToString("")
        }
    }

    fun dictionary(kind: Kind, words: Collection<String>): String = dictionary(targetFor(kind), words)

    fun dictionary(target: Target, words: Collection<String>): String = buildString {
        append("# English words of imported dictionaries; managed by CyIME\n---\nname: ${target.dictionary}\n")
        append("version: \"1\"\nsort: by_weight\n...\n")
        words.distinct().forEach { word -> code(target, word)?.let { append(word).append('\t').append(it).append("\t100\n") } }
    }

    /** Compilation-only schema, like cyime_k14_english: Rime builds a table's prism through a schema. */
    fun schema(kind: Kind): String = schema(targetFor(kind))

    fun schema(target: Target): String = """
        |# Internal compilation dependency of imported English words; not an input mode. Managed by CyIME.
        |schema:
        |  schema_id: ${target.dictionary}
        |  name: 导入词库英文依赖
        |  version: "1"
        |engine:
        |  processors: [speller, selector, express_editor]
        |  segmentors: [abc_segmentor]
        |  translators: [table_translator]
        |speller:
        |  alphabet: "${target.alphabet}"
        |  algebra: []
        |translator:
        |  dictionary: ${target.dictionary}
        |  enable_completion: false
        |  enable_sentence: false
        |""".trimMargin()

    /**
     * Patch lines adding the table to a schema (inside CellDictionaryRime's marked block); null when the
     * schema's own patch already uses every key a line could take. A YAML map cannot hold the same key twice,
     * so a list another patch already appends to with `/+` (CyIME's own custom-phrase translator does) gets
     * this table through `/@next` instead.
     */
    fun patchLines(kind: Kind, taken: (String) -> Boolean = { false }): List<String>? =
        patchLines(targetFor(kind), taken)

    fun patchLines(target: Target, taken: (String) -> Boolean = { false }): List<String>? {
        fun append(list: String, item: String) = when {
            !taken("$list/+") -> "\"$list/+\": [\"$item\"]"
            !taken("$list/@next") -> "\"$list/@next\": \"$item\""
            !taken("$list/@after last") -> "\"$list/@after last\": \"$item\""
            else -> null
        }
        val translator = "${target.translator}@$NAMESPACE"
        val lines = listOf(
            append("schema/dependencies", target.dictionary),
            // Rime elects among translations pairwise in list order, so on nine keys the table must sit before
            // the bundled English (t9_english, last); appended after it, its words came only after every Chinese one.
            if (target.kind == Kind.T9) "\"engine/translators/@before last\": \"$translator\"".takeUnless { taken("engine/translators/@before last") }
            else append("engine/translators", translator),
            "$NAMESPACE: {dictionary: ${target.dictionary}, ${target.options}}".takeUnless { taken(NAMESPACE) },
        )
        return if (null in lines) null else lines.filterNotNull()
    }

    fun isDependency(schemaId: String): Boolean =
        Kind.entries.any { it.dictionary == schemaId } || schemaId.startsWith("user_cyime_cells_en_")
}
