package com.kingzcheung.xime.settings

import android.content.Context
import java.io.File

/** Where a word is found and with which codes: built-in dictionary, an imported one, or the user's phrases. */
data class DictionaryHit(val source: String, val word: String, val codes: List<String>)

/** Looks a word up by streaming the dictionary files line by line; nothing is loaded whole into memory. */
object DictionaryLookup {
    fun find(context: Context, word: String): List<DictionaryHit> {
        val target = word.trim()
        if (target.isEmpty()) return emptyList()
        val rimeDir = SchemaManager.getRimeDir(context)
        val hits = mutableListOf<DictionaryHit>()
        builtInTables(rimeDir).forEach { file ->
            codes(file, target).takeIf { it.isNotEmpty() }?.let { hits += DictionaryHit("内置词库", target, it) }
        }
        if (target.any { it in 'A'..'Z' || it in 'a'..'z' }) {
            builtInEnglishMatch(context, rimeDir, target)?.let { (matchedWord, matchedCodes) ->
                hits += DictionaryHit("内置英文词库", matchedWord, matchedCodes)
            }
            EnglishWordMemory.allWords(rimeDir)
                .filter { it.equals(target, ignoreCase = true) }
                .distinct()
                .forEach { matched ->
                    hits += DictionaryHit("个人英文词库", matched, listOf(matched.lowercase(java.util.Locale.ROOT)))
                }
        }
        val store = CellDictionaryManager.store(context)
        val state = store.read()
        state.installed.forEach { entry ->
            val file = runCatching { store.dictionaryFile(entry.id) }.getOrNull() ?: return@forEach
            codes(file, target).takeIf { it.isNotEmpty() }?.let {
                hits += DictionaryHit("导入的词库「${entry.name}」" + if (entry.id in state.applied) "" else "（未开启）", target, it)
            }
        }
        PersonalDictManager.loadCustomPhrases(context, null).filter { PhraseLineBreaks.typed(it.word) == target }
            .takeIf { it.isNotEmpty() }?.let { phrases -> hits += DictionaryHit("我的短语", target, phrases.map { it.code }) }
        // Several built-in tables may hold the same word: one row with all its codes.
        return hits.groupBy { it.source to it.word }.map { (key, rows) ->
            DictionaryHit(key.first, key.second, rows.flatMap { it.codes }.distinct())
        }
    }

    /** 检索内置英文词库（优先 rime 目录部署表，其次内置 assets/rime_ice/cyime_english.dict.yaml 与 english.txt）。 */
    private fun builtInEnglishMatch(context: Context, rimeDir: File, target: String): Pair<String, List<String>>? {
        val deployed = File(rimeDir, "cyime_english.dict.yaml")
        if (deployed.isFile) {
            runCatching {
                deployed.bufferedReader(Charsets.UTF_8).use { scanEnglishDictLines(it.lineSequence(), target) }
            }.getOrNull()?.let { return it }
        }
        runCatching {
            context.assets.open("rime_ice/cyime_english.dict.yaml").bufferedReader(Charsets.UTF_8).use {
                scanEnglishDictLines(it.lineSequence(), target)
            }
        }.getOrNull()?.let { return it }
        return runCatching {
            context.assets.open("english.txt").bufferedReader(Charsets.UTF_8).use { reader ->
                val lower = target.lowercase(java.util.Locale.ROOT)
                reader.lineSequence().firstNotNullOfOrNull { raw ->
                    val token = raw.trim().substringBefore('\t').substringBefore(' ').trim()
                    if (token.equals(lower, ignoreCase = true)) token to listOf(lower) else null
                }
            }
        }.getOrNull()
    }

    private fun scanEnglishDictLines(lines: Sequence<String>, target: String): Pair<String, List<String>>? {
        var body = false
        var matchedWord: String? = null
        val matchedCodes = mutableListOf<String>()
        for (line in lines) {
            if (!body) {
                if (line.trim() == "...") body = true
                continue
            }
            if (line.isEmpty() || line.startsWith("#")) continue
            val tab1 = line.indexOf('\t')
            if (tab1 <= 0) continue
            val word = line.substring(0, tab1)
            if (word.equals(target, ignoreCase = true)) {
                if (matchedWord == null || word == target) matchedWord = word
                val tab2 = line.indexOf('\t', tab1 + 1)
                val code = (if (tab2 > 0) line.substring(tab1 + 1, tab2) else line.substring(tab1 + 1)).trim()
                if (code.isNotEmpty()) matchedCodes += code
            }
        }
        val w = matchedWord ?: return null
        val codes = matchedCodes.distinct().ifEmpty { listOf(w.lowercase(java.util.Locale.ROOT)) }
        return w to codes
    }

    /** rime_ice.dict.yaml and the tables it imports (cn_dicts/base …), as listed in its import_tables. */
    internal fun builtInTables(rimeDir: File, main: String = "rime_ice"): List<File> {
        val seen = LinkedHashSet<File>()
        fun visit(name: String) {
            val file = File(rimeDir, "$name.dict.yaml")
            if (!file.isFile || !seen.add(file)) return
            importTables(file).forEach(::visit)
        }
        visit(main)
        return seen.toList()
    }

    internal fun importTables(file: File): List<String> {
        val names = mutableListOf<String>()
        var inList = false
        file.useLines { lines ->
            for (line in lines) {
                if (line.trim() == "...") break
                if (line.startsWith("import_tables:")) { inList = true; continue }
                if (inList) {
                    val item = line.trim()
                    when {
                        item.startsWith("- ") -> names += item.removePrefix("- ").substringBefore('#').trim()
                        item.isEmpty() || item.startsWith("#") -> Unit
                        else -> inList = false
                    }
                }
            }
        }
        return names
    }

    /** The codes the word has in a .dict.yaml (text<TAB>code[<TAB>weight] after the `...` header end). */
    internal fun codes(file: File, word: String): List<String> {
        if (!file.isFile) return emptyList()
        val prefix = word + "\t"
        val out = mutableListOf<String>()
        var body = false
        file.useLines { lines ->
            for (line in lines) {
                if (!body) { if (line.trim() == "...") body = true; continue }
                if (line.startsWith(prefix)) line.split('\t').getOrNull(1)?.takeIf { it.isNotBlank() }?.let(out::add)
            }
        }
        return out.distinct()
    }
}
