package com.kingzcheung.xime.service

import com.kingzcheung.xime.handwriting.HanziPinyin
import com.kingzcheung.xime.settings.SpellingPatches

/**
 * 「语音纠错与专属词」(默认关)：语音结果上屏前替换一次，同时向热词与二遍门控提供最高优先级词表。
 *
 * 支持两种写法（每行一条）：
 * - 双列精准替换：`错词=正词`（支持半角 `=` 与全角 `＝`，不做空格裁剪，空格原样当作前后内容识别）；
 * - 单列专属词：`正词`（2 字及以上且不含 `=`/`＝`，英文短语可含空格）：自动作为最高优先级热词；
 *   纯汉字词在识别后按无声调拼音做同音强兜底替换（可选跟随输入法模糊音）；
 *   含英文字母的词在识别后按整词不区分大小写自动规整为你写的大小写。
 *
 * 匹配规则：
 * - 单次从左往右扫描，同位置先精确替换（显式双列优先于单列大小写规整），再同音专属词，均按最长优先；
 *   换上去的字不再参与匹配，绝不连锁套娃。
 * - 英文错词/专属词只在整词处替换，不分大小写（cat 不动 category）；中文按原样匹配，同音专属词不跨标点或空格。
 */
internal class VoiceCorrections private constructor(
    /** 两字以上的精确替换按前两个字分桶(长的在前)，单字另放；几百条同字开头的也只比同一桶。 */
    private val byPrefix: Map<Int, List<Pair<String, String>>>,
    private val single: Map<Char, Pair<String, String>>,
    /** 双列精准替换条数（不含单列英文自动保大小写）。 */
    val size: Int,
    /** 单列专属词（保持用户输入顺序，去重后写优先）。 */
    val customTerms: List<String>,
) {

    /** 单列中文专属词（>= 2 个汉字，可参与识别后同音强纠）。 */
    private val cjkPhoneticTerms: List<String> = customTerms.filter { it.length in 2..MAX_PHONETIC_TERM_LEN && it.all(::isHan) }

    val hasPhoneticTerms: Boolean get() = cjkPhoneticTerms.isNotEmpty()

    /** 总生效条数（精准替换 + 单列专属词）。 */
    val totalCount: Int get() = size + customTerms.size

    @Volatile private var phoneticCache: PhoneticCacheEntry? = null

    fun apply(
        text: String,
        pinyinTable: HanziPinyin.Table? = null,
        fuzzy: Set<SpellingPatches.Fuzzy> = emptySet(),
    ): String {
        if (text.isEmpty()) return text
        val phonetic = if (cjkPhoneticTerms.isNotEmpty() && pinyinTable != null) {
            phoneticIndexFor(pinyinTable, fuzzy)
        } else null
        if (byPrefix.isEmpty() && single.isEmpty() && (phonetic == null || phonetic.byFirstSyllable.isEmpty())) return text

        var out: StringBuilder? = null
        var copied = 0
        var i = 0
        while (i < text.length) {
            val first = text[i].lowercaseChar()
            val exactHit = (if (i + 1 < text.length) byPrefix[key(first, text[i + 1])]?.firstOrNull { (wrong, _) -> matchesAt(text, i, wrong) } else null)
                ?: single[first]?.takeIf { matchesAt(text, i, it.first) }
            if (exactHit != null) {
                val len = exactHit.first.length
                val replacement = exactHit.second
                if (len != replacement.length || !text.regionMatches(i, replacement, 0, len, ignoreCase = false)) {
                    val sb = out ?: StringBuilder(text.length + 8).also { out = it }
                    sb.append(text, copied, i).append(replacement)
                    copied = i + len
                }
                i += len
                continue
            }
            if (phonetic != null && isHan(text[i])) {
                val phoneticHit = phonetic.matchAt(text, i)
                if (phoneticHit != null) {
                    if (!text.regionMatches(i, phoneticHit, 0, phoneticHit.length)) {
                        val sb = out ?: StringBuilder(text.length + 8).also { out = it }
                        sb.append(text, copied, i).append(phoneticHit)
                        copied = i + phoneticHit.length
                    }
                    i += phoneticHit.length
                    continue
                }
            }
            i++
        }
        return out?.append(text, copied, text.length)?.toString() ?: text
    }

    private fun phoneticIndexFor(table: HanziPinyin.Table, fuzzy: Set<SpellingPatches.Fuzzy>): PhoneticIndex {
        val cached = phoneticCache
        if (cached != null && cached.table === table && cached.fuzzy == fuzzy) return cached.index
        val index = buildPhoneticIndex(cjkPhoneticTerms, table, fuzzy)
        phoneticCache = PhoneticCacheEntry(table, fuzzy, index)
        return index
    }

    private fun matchesAt(text: String, at: Int, wrong: String): Boolean {
        if (!text.regionMatches(at, wrong, 0, wrong.length, ignoreCase = wrong.any(::isLatin))) return false
        val end = at + wrong.length
        if (isLatin(wrong.first()) && at > 0 && isLatin(text[at - 1])) return false
        if (isLatin(wrong.last()) && end < text.length && isLatin(text[end])) return false
        return true
    }

    private class PhoneticCacheEntry(
        val table: HanziPinyin.Table,
        val fuzzy: Set<SpellingPatches.Fuzzy>,
        val index: PhoneticIndex,
    )

    private class PhoneticTerm(
        val word: String,
        val charReadings: List<Set<String>>,
    )

    private class PhoneticIndex(
        private val table: HanziPinyin.Table,
        private val fuzzy: Set<SpellingPatches.Fuzzy>,
        val byFirstSyllable: Map<String, List<PhoneticTerm>>,
    ) {
        fun matchAt(text: String, at: Int): String? {
            val firstReadings = readingsOf(text[at], table, fuzzy)
            if (firstReadings.isEmpty()) return null
            var best: String? = null
            var bestLen = 0
            for (syl in firstReadings) {
                val bucket = byFirstSyllable[syl] ?: continue
                for (term in bucket) {
                    val len = term.word.length
                    // bucket 按词长降序、后写优先排好；短于已命中长度直接跳过。
                    if (len < bestLen) break
                    if (at + len > text.length) continue
                    if (matchesTerm(text, at, term)) {
                        if (len > bestLen) {
                            best = term.word
                            bestLen = len
                        }
                        break
                    }
                }
            }
            return best
        }

        private fun matchesTerm(text: String, at: Int, term: PhoneticTerm): Boolean {
            for (k in 1 until term.word.length) {
                val ch = text[at + k]
                if (!isHan(ch)) return false
                val targetSet = term.charReadings[k]
                val observed = readingsOf(ch, table, fuzzy)
                if (observed.none { it in targetSet }) return false
            }
            return true
        }
    }

    companion object {
        private const val MAX_PHONETIC_TERM_LEN = 12
        private fun isLatinLetter(c: Char) = c in 'a'..'z' || c in 'A'..'Z'
        private fun isLatin(c: Char) = c.code < 128 && c.isLetterOrDigit()
        private fun isHan(c: Char) = c in '\u3400'..'\u4DBF' || c in '\u4E00'..'\u9FFF'
        private fun key(a: Char, b: Char) = (a.lowercaseChar().code shl 16) or b.lowercaseChar().code
        private val separators = listOf("=", "＝")

        /** One line -> (错词, 正词), or null for a blank, single-column custom term, unsplittable or no-op line.
         * 严格按半角 `=` 或全角 `＝` 切分，保留两侧空格作为前后匹配与替换内容。 */
        internal fun parseLine(line: String): Pair<String, String>? {
            val raw = line.trimEnd('\r')
            if (raw.isBlank()) return null
            val sep = separators.mapNotNull { s -> raw.indexOf(s).takeIf { it > 0 }?.let { it to s.length } }.minByOrNull { it.first }
                ?: return null
            val wrong = raw.substring(0, sep.first)
            val right = raw.substring(sep.first + sep.second)
            return if (wrong.isEmpty() || right.isEmpty() || wrong == right) null else wrong to right
        }

        /**
         * 单列专属词行：不含显式分隔符（`=` / `＝`），且长度 >= 2（避免单字同音误伤）。
         * 支持带空格的英文短语与中英混排，示例：`赛博棚客`、`CJIME`、`Visual Studio`、`MacBook Pro`。
         */
        internal fun parseCustomTerm(line: String): String? {
            val trimmed = line.trim()
            if (trimmed.length < 2) return null
            if (separators.any { it in trimmed }) return null
            return trimmed
        }

        /** 提取词表中所有高优先级热词候选（单列专属词 + 双列正词），保持用户顺序并去重。 */
        internal fun extractHotwords(rules: String): List<String> {
            if (rules.isBlank()) return emptyList()
            val ordered = LinkedHashMap<String, String>()
            rules.lineSequence().forEach { line ->
                val pair = parseLine(line)
                if (pair != null) {
                    val key = "p:${pair.first}"
                    ordered.remove(key)
                    pair.second.trim().takeIf { it.isNotEmpty() }?.let { ordered[key] = it }
                } else {
                    parseCustomTerm(line)?.let { term ->
                        val key = "c:$term"
                        ordered.remove(key)
                        ordered[key] = term
                    }
                }
            }
            return LinkedHashSet(ordered.values).toList()
        }

        fun parse(rules: String): VoiceCorrections {
            // 同一个错词或专属词写了两次，后写的算数。
            val pairs = LinkedHashMap<String, String>()
            val customs = LinkedHashSet<String>()
            rules.lineSequence().forEach { line ->
                val pair = parseLine(line)
                if (pair != null) {
                    pairs.remove(pair.first)
                    pairs[pair.first] = pair.second
                } else {
                    val term = parseCustomTerm(line)
                    if (term != null) {
                        customs.remove(term)
                        customs.add(term)
                    }
                }
            }
            val explicitCount = pairs.size
            // 含英文字母的单列专属词（如 CJIME、GitHub、Visual Studio）：自动加入整词不区分大小写规整，
            // 显式双列规则优先级更高（后加入不覆盖已有同 key 的双列规则）。
            val explicitLowerKeys = pairs.keys.mapTo(HashSet()) { it.lowercase() }
            val allExact = LinkedHashMap<String, String>(pairs.size + customs.size)
            // 先放单列大小写规整（后写优先），再放显式双列规则（同长度同错词时双列优先）。
            val autoCasingByLower = LinkedHashMap<String, String>()
            for (term in customs) {
                if (term.any(::isLatinLetter)) {
                    val low = term.lowercase()
                    if (low !in explicitLowerKeys) {
                        autoCasingByLower.remove(low)
                        autoCasingByLower[low] = term
                    }
                }
            }
            for ((_, term) in autoCasingByLower) {
                allExact[term] = term
            }
            for ((wrong, right) in pairs) {
                allExact.remove(wrong)
                allExact[wrong] = right
            }
            val (longer, short) = allExact.entries.map { it.key to it.value }.partition { it.first.length > 1 }
            // 同前缀按长度降序，同长度后加入的优先（显式双列规则在后，因此压过单列大小写规整）。
            val byPrefix = longer.asReversed()
                .groupBy { key(it.first[0], it.first[1]) }
                .mapValues { (_, list) -> list.sortedByDescending { it.first.length } }
            return VoiceCorrections(
                byPrefix = byPrefix,
                single = short.associateBy { it.first[0].lowercaseChar() },
                size = explicitCount,
                customTerms = customs.toList(),
            )
        }

        private val EMPTY = VoiceCorrections(emptyMap(), emptyMap(), 0, emptyList())
        @Volatile private var cache: Pair<String, VoiceCorrections> = "" to EMPTY

        /** Parsed once per list text; every partial result reuses it. */
        fun of(rules: String): VoiceCorrections {
            val current = cache
            if (current.first == rules) return current.second
            return parse(rules).also { cache = rules to it }
        }

        private fun buildPhoneticIndex(
            terms: List<String>,
            table: HanziPinyin.Table,
            fuzzy: Set<SpellingPatches.Fuzzy>,
        ): PhoneticIndex {
            // 倒序遍历使后写的同长同音词排在前面（后写优先），再按词长降序稳定排序。
            val compiled = ArrayList<PhoneticTerm>(terms.size)
            for (idx in terms.lastIndex downTo 0) {
                val word = terms[idx]
                val readings = ArrayList<Set<String>>(word.length)
                var valid = true
                for (ch in word) {
                    val r = readingsOf(ch, table, fuzzy)
                    if (r.isEmpty()) {
                        valid = false
                        break
                    }
                    readings += r
                }
                if (valid) compiled += PhoneticTerm(word, readings)
            }
            val buckets = HashMap<String, MutableList<PhoneticTerm>>()
            for (term in compiled) {
                for (firstSyl in term.charReadings[0]) {
                    buckets.getOrPut(firstSyl) { ArrayList() }.add(term)
                }
            }
            val sorted = buckets.mapValues { (_, list) -> list.sortedByDescending { it.word.length } }
            return PhoneticIndex(table, fuzzy, sorted)
        }

        internal fun stripTone(reading: String): String = buildString(reading.length) {
            for (ch in reading) {
                val mapped = when (ch.lowercaseChar()) {
                    'ā', 'á', 'ǎ', 'à' -> 'a'
                    'ē', 'é', 'ě', 'è' -> 'e'
                    'ī', 'í', 'ǐ', 'ì' -> 'i'
                    'ō', 'ó', 'ǒ', 'ò' -> 'o'
                    'ū', 'ú', 'ǔ', 'ù' -> 'u'
                    'ǖ', 'ǘ', 'ǚ', 'ǜ', 'ü' -> 'v'
                    'ń', 'ň', 'ǹ' -> 'n'
                    'ḿ' -> 'm'
                    else -> ch.lowercaseChar()
                }
                if (mapped in 'a'..'z') append(mapped)
            }
        }

        internal fun canonicalSyllable(syllable: String, fuzzy: Set<SpellingPatches.Fuzzy>): String {
            if (fuzzy.isEmpty() || syllable.isEmpty()) return syllable
            var s = syllable
            if (SpellingPatches.Fuzzy.Z in fuzzy && s.startsWith("zh")) s = "z" + s.substring(2)
            if (SpellingPatches.Fuzzy.C in fuzzy && s.startsWith("ch")) s = "c" + s.substring(2)
            if (SpellingPatches.Fuzzy.S in fuzzy && s.startsWith("sh")) s = "s" + s.substring(2)
            if (SpellingPatches.Fuzzy.RL in fuzzy && s.startsWith("r")) s = "l" + s.substring(1)
            if (SpellingPatches.Fuzzy.NL in fuzzy && s.startsWith("l")) s = "n" + s.substring(1)
            if (SpellingPatches.Fuzzy.FH in fuzzy && s.startsWith("f")) s = "h" + s.substring(1)
            if (SpellingPatches.Fuzzy.IAN in fuzzy && s.endsWith("iang")) s = s.dropLast(1)
            if (SpellingPatches.Fuzzy.UAN in fuzzy && s.endsWith("uang")) s = s.dropLast(1)
            if (SpellingPatches.Fuzzy.AN in fuzzy && s.endsWith("ang") &&
                !(s.endsWith("iang") || s.endsWith("uang"))) s = s.dropLast(1)
            if (SpellingPatches.Fuzzy.EN in fuzzy && s.endsWith("eng")) s = s.dropLast(1)
            if (SpellingPatches.Fuzzy.IN in fuzzy && s.endsWith("ing")) s = s.dropLast(1)
            if (SpellingPatches.Fuzzy.UV in fuzzy && (s == "lv" || s == "nv")) s = s[0] + "u"
            return s
        }

        private fun readingsOf(ch: Char, table: HanziPinyin.Table, fuzzy: Set<SpellingPatches.Fuzzy>): Set<String> {
            val raw = table.lookup(ch.code) ?: return emptySet()
            val out = LinkedHashSet<String>(2)
            var start = 0
            while (start <= raw.length) {
                val slash = raw.indexOf('/', start)
                val end = if (slash >= 0) slash else raw.length
                if (end > start) {
                    val clean = stripTone(raw.substring(start, end))
                    if (clean.isNotEmpty()) out.add(canonicalSyllable(clean, fuzzy))
                }
                if (slash < 0) break
                start = slash + 1
            }
            return out
        }
    }
}
