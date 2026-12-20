package com.kingzcheung.xime.speech

import android.content.Context
import android.content.res.AssetManager
import java.io.File
import java.text.Normalizer

/**
 * 二次校正把关：第二遍（SenseVoice / X-ASR）只在不破坏首遍个人专名/有效英文词/数字/否定词，
 * 且改动的汉字通过词组模型检查时替换第一遍（流式预览）。
 *
 * 两遍文字按字（ASCII 英文按词）对齐，逐处看第二遍改了什么：
 * - 首遍已命中个人专名或有效英文词时，拦截第二遍将其消成中文谐音、截短缺字母或粘连成生造词；已知词典升级（如 why fi → WiFi）放行。
 * - 拦截版本号/数字串截断与否定词无理由删空。
 * - 同样字数、只改汉字的地方，在左右各 [CONTEXT] 个字的上下文里用九键词组模型（词三元）打分；词组模型未安装时跳过打分，英文与专名保护仍生效。
 */
internal class SecondPassGate(
    private val model: WordLanguageModel?,
    private val knownTerms: Set<String> = emptySet(),
    private val enWords: Set<String> = emptySet(),
) {
    /** 第二遍文字，被否决的改动换回第一遍的字。 */
    fun merge(first: String, second: String): String {
        if (first.isBlank() || second.isBlank()) return second
        val f = units(first); val s = units(second)
        val changes = diffRegions(f.keys, s.keys)
        if (changes.isEmpty()) return second
        val keepFirst = changes.filter { r -> !acceptSecond(f, s, r) }
        if (keepFirst.isEmpty()) return second
        val out = StringBuilder(); var pos = 0
        for (r in keepFirst) {
            val (a0, a1) = if (r.s1 > r.s0) s.start[r.s0] to s.end[r.s1 - 1]
                else deletionInsertIndex(first, second, f, s, r).let { it to it }
            out.append(second, pos, a0)
            if (r.f1 > r.f0) {
                val replacement = replacementWithPreservedMarks(first, second, f, s, r)
                if (out.isNotEmpty() && replacement.isNotEmpty() && isAsciiAlpha(out.last()) && isAsciiAlpha(replacement.first())) {
                    out.append(' ')
                }
                out.append(replacement)
                if (replacement.isNotEmpty() && a1 < second.length && isAsciiAlpha(replacement.last()) && isAsciiAlpha(second[a1])) {
                    out.append(' ')
                }
            }
            pos = a1
        }
        out.append(second, pos, second.length)
        return out.toString()
    }

    private fun acceptSecond(f: Units, s: Units, r: Region): Boolean {
        val firstSpan = f.keys.subList(r.f0, r.f1); val secondSpan = s.keys.subList(r.s0, r.s1)
        // 1. 已知个人专名保护：首遍已精确命中个人词库/纠错词（如 CJIME、Rime、首道双拼），
        //    而二遍将其截断或改错成未知词（如 CJIM、手到双拼），直接保留首遍。
        if (knownTerms.isNotEmpty() && protectsKnownTerm(f.keys, s.keys, r)) return false

        // 2. 首遍英文词与术语保护：防止第二遍将英文词消成中文谐音、截短缺字母或粘连成生造词。
        if ((firstSpan + secondSpan).any(::isLatinWord)) {
            if (!acceptEnglishSpan(firstSpan, secondSpan, s.raw.subList(r.s0, r.s1))) return false
        }

        // 3. 数字截断与等价格式区分：
        //    - 「三 <-> 3」「十五 <-> 15」等值规范化直接放行；
        //    - 在数字/版本号串中丢掉数字位或尾段（如 1.15.100 -> 1.15、1.16 -> 1.6、2026 -> 206、v16 -> v1）则保护首遍。
        val firstNum = parseSimpleNumber(firstSpan)
        val secondNum = parseSimpleNumber(secondSpan)
        if (firstNum != null && secondNum != null && firstNum == secondNum) return true
        if (secondSpan.isEmpty() && firstSpan.isNotEmpty() &&
            firstSpan.any(::isAsciiDigit) && firstSpan.all(::isNumericUnit) &&
            (hasAdjacentDigit(s.keys, r.s0, r.s1) || hasInternalDecimalSegment(firstSpan))) {
            return false
        }

        // 4. 否定词丢失保护：首遍删除区间包含「不/没/别/不要/没有」等否定词时直接保留首遍。
        //    （此前按总分或字均分对比词组模型容易因句长差异吞掉否定或造成阈值失配，需待语音回放集标定后再放开。）
        val firstJoined = firstSpan.joinToString("")
        if (secondSpan.isEmpty() && firstSpan.isNotEmpty() &&
            NEGATION_DROPS.any { it in firstJoined }) {
            return false
        }

        // 其余数字（SenseVoice 的数字转写）、英文（已通过上面保护）：没有可比的中文词，信第二遍。
        if ((firstSpan + secondSpan).any { !isHan(it) }) return true
        // 增字、漏字：字数听第二遍的（离线模型数字数比流式准；只比同样字数的写法）。
        if (firstSpan.size != secondSpan.size) return true
        val lm = model ?: return true
        val left = s.keys.subList(maxOf(0, r.s0 - CONTEXT), r.s0).filter(::isHan).joinToString("")
        val right = s.keys.subList(r.s1, minOf(s.keys.size, r.s1 + CONTEXT)).filter(::isHan).joinToString("")
        val a = score(lm, left + secondSpan.joinToString("") + right)
        val b = score(lm, left + firstSpan.joinToString("") + right)
        // 两个不同的纯中文数字词互换（如 十五 -> 五十）时要求二遍高出明显余量才改。
        val margin = if (firstNum != null && secondNum != null && firstNum != secondNum) -NUMBER_FLIP_MARGIN else MARGIN
        return a.unseen <= b.unseen && a.logp >= b.logp - margin
    }

    private fun acceptEnglishSpan(
        firstSpan: List<String>,
        secondSpan: List<String>,
        secondRaw: List<String>,
    ): Boolean {
        val fw = dedupAdjacent(firstSpan.filter(::isLatinWord))
        if (fw.isEmpty()) return true
        val sw = dedupAdjacent(secondSpan.filter(::isLatinWord))
        val fwSig = fw.filter { it.length >= 3 }
        if (fwSig.isEmpty()) return true

        val l1 = fw.sumOf { it.length }
        val l2 = sw.sumOf { it.length }
        val fwKnown = fwSig.filter { it in enWords }
        val swKnown = sw.filter { it in enWords }

        // 1. 首遍有可信英文词，第二遍把它抹成纯汉字或删空（如 tony → 托尼、logo → 勒工）
        if (sw.isEmpty()) {
            return !(fwKnown.isNotEmpty() || fw.any { it.length >= 4 })
        }

        // 2. 第二遍全部落在已知英文词表内：放行合法词表修正（why fi → WiFi / tiving → Computer），只拦整词缺失与前缀截断
        val allSwKnown = enWords.isNotEmpty() && sw.all { it in enWords }
        if (allSwKnown) {
            if (fw.size == 1 && sw.size == 1 && fw[0] != sw[0] && l1 >= 5 && l2 * 2 <= l1 &&
                (fw[0].startsWith(sw[0]) || fw[0] in enWords)
            ) return false
            if (fwKnown.size >= 2 && sw.size < fw.size && l2 * 4 < l1 * 3 && fwKnown.all { it.length >= 4 }) {
                return false
            }
            return true
        }

        // 3. 多词英文粘连成一个生造单 token（Gemini Claude → Germanymanclo / senior to support → snitosup）
        if (fw.size >= 2 && sw.size == 1 && (fwSig.size >= 2 || l1 >= 7)) return false

        // 4. 第二遍含未知 token 时：禁止把已知英文词改短或改残（codex → Cex / codeex / normal → nmal / enjoy → enjo）
        val properCamelUpgrade = secondRaw.any(::isTrueCamelName) && l2 > l1
        if (fwKnown.isNotEmpty()) {
            if (l2 < l1) return false
            if (swKnown.size < fwKnown.size && !properCamelUpgrade) return false
        } else if (l2 * 4 < l1 * 3 && l1 >= 5 && !properCamelUpgrade) {
            return false
        }
        return true
    }

    private fun protectsKnownTerm(f: List<String>, s: List<String>, r: Region): Boolean {
        if (r.f1 <= r.f0) return false
        // 情况 A：ASCII 字母数字连续词（例如首遍 CJIME、二遍 CJIM）。
        if (f.subList(r.f0, r.f1).any(::isAsciiAlnumUnit)) {
            var fs = r.f0; while (fs > 0 && isAsciiAlnumUnit(f[fs - 1])) fs--
            var fe = r.f1; while (fe < f.size && isAsciiAlnumUnit(f[fe])) fe++
            val fToken = f.subList(fs, fe).joinToString("")
            if (fToken in knownTerms) {
                var ss = r.s0; while (ss > 0 && isAsciiAlnumUnit(s[ss - 1])) ss--
                var se = r.s1; while (se < s.size && isAsciiAlnumUnit(s[se])) se++
                val sToken = s.subList(ss, se).joinToString("")
                if (sToken != fToken && sToken !in knownTerms) return true
            }
        }
        // 情况 B：中文专名（2..6 字，覆盖改动区间，如 首道双拼 -> 手到双拼）。
        if (f.subList(r.f0, r.f1).all(::isHan)) {
            val minStart = maxOf(0, r.f1 - 6)
            val maxEnd = minOf(f.size, r.f0 + 6)
            for (start in minStart..r.f0) {
                for (end in maxOf(r.f1, start + 2)..minOf(maxEnd, start + 6)) {
                    val term = f.subList(start, end).joinToString("")
                    if (term in knownTerms) {
                        val sStart = (r.s0 - (r.f0 - start)).coerceIn(0, s.size)
                        val sEnd = (r.s1 + (end - r.f1)).coerceIn(sStart, s.size)
                        val sTerm = s.subList(sStart, sEnd).joinToString("")
                        if (sTerm != term && sTerm !in knownTerms) return true
                    }
                }
            }
        }
        return false
    }

    internal class Score(val logp: Double, val unseen: Int)

    /** 最好分词下的对数概率（词三元，按前两个词为状态的束搜索）和其中没见过的字数。 */
    internal fun score(text: String): Score = score(checkNotNull(model) { "未加载词组模型" }, text)

    private fun score(lm: WordLanguageModel, text: String): Score {
        val n = text.length
        if (n == 0) return Score(0.0, 0)
        val ids = HashMap<String, Int>()
        fun id(w: String) = ids.getOrPut(w) { lm.id(w) }
        // state = (word before last, last word); START marks the beginning of the window.
        val states = Array(n + 1) { HashMap<Long, DoubleArray>() }
        states[0][pack(START, START)] = doubleArrayOf(0.0, 0.0)
        for (i in 0 until n) {
            val here = states[i]
            if (here.isEmpty()) continue
            val best = here.entries.sortedByDescending { it.value[0] }.take(BEAM)
            for (len in 1..minOf(MAX_WORD, n - i)) {
                val w = id(text.substring(i, i + len))
                if (w < 0 && len > 1) continue
                for ((key, v) in best) {
                    val h2 = (key ushr 32).toInt(); val h1 = key.toInt()
                    val lp = when {
                        h1 == START -> lm.unigram(w)
                        h2 == START -> lm.bigram(h1, w)
                        else -> lm.trigram(h2, h1, w)
                    } + if (w < 0) UNSEEN_PENALTY else 0.0
                    val next = pack(h1, w)
                    val total = v[0] + lp
                    val old = states[i + len][next]
                    if (old == null || total > old[0]) states[i + len][next] = doubleArrayOf(total, v[1] + if (w < 0) 1 else 0)
                }
            }
        }
        val end = states[n].values.maxByOrNull { it[0] } ?: return Score(-1e9, n)
        return Score(end[0], end[1].toInt())
    }

    private fun pack(h2: Int, h1: Int) = (h2.toLong() shl 32) or (h1.toLong() and 0xffffffffL)

    companion object {
        /** 上下文字数和分数余量：2026-11-05 评论句带噪合成语音测评选定。 */
        const val CONTEXT = 4
        const val MARGIN = 0.0
        private const val NUMBER_FLIP_MARGIN = 0.8
        private const val BEAM = 4
        private const val MAX_WORD = 6
        private const val UNSEEN_PENALTY = -4.0
        private const val START = -2
        private val NEGATION_DROPS = setOf("不", "没", "别", "未", "勿", "不要", "没有", "不能", "不是", "不会", "不行")
        private val EN_ASSET_WORD_REGEX = Regex("[A-Za-z]+")

        @Volatile private var cached: Pair<String, SecondPassGate>? = null
        @Volatile private var cachedEnWords: Set<String>? = null

        internal fun loadAssetEnWords(assets: AssetManager): Set<String> {
            cachedEnWords?.let { return it }
            val out = HashSet<String>(16384)
            runCatching {
                assets.open("english.txt").bufferedReader().useLines { lines ->
                    for (line in lines) {
                        val trimmed = line.trim()
                        if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                        val word = trimmed.substringBefore('\t').substringBefore(' ').trim().lowercase()
                        if (word.isNotEmpty() && word.all(::isAsciiAlpha)) out.add(word)
                    }
                }
            }
            runCatching {
                val files = assets.list("cell_dictionaries") ?: emptyArray()
                for (name in files) {
                    if (!name.endsWith(".en.txt")) continue
                    assets.open("cell_dictionaries/$name").bufferedReader().useLines { lines ->
                        for (line in lines) {
                            for (m in EN_ASSET_WORD_REGEX.findAll(line)) {
                                out.add(m.value.lowercase())
                            }
                        }
                    }
                }
            }
            return out.also { cachedEnWords = it }
        }

        private fun loadKnownTerms(filesDir: File, options: AsrSessionOptions): Pair<String, Set<String>> {
            if (options.privateSession) return "private" to emptySet()
            val rimeDir = File(filesDir, "rime")
            val rules = options.correctionRules
            val sig = OnlineSpeechApi.personalHotwordSourceSignature(rimeDir, rules, privateSession = false)
            val built = OnlineSpeechApi.collectPersonalHotwords(
                rimeUserDir = rimeDir,
                voiceCorrectionRules = rules,
                maxCount = XasrHotwords.MAX_HOTWORDS * 2,
            )
            val explicit = com.kingzcheung.xime.service.VoiceCorrections.extractHotwords(rules)
            return sig to (explicit + built).map { it.lowercase(java.util.Locale.US) }.toSet()
        }

        /** rime/t9_ngram.lm（九键词组模型，完整或精简版）；没装或读不了时为 null（兼容性入口）。 */
        fun forFiles(filesDir: File, context: Context? = null): SecondPassGate? {
            val file = File(filesDir, "rime/t9_ngram.lm")
            if (!file.isFile) return null
            val enWords = context?.let { loadAssetEnWords(it.assets) } ?: emptySet()
            val (termSig, knownTerms) = loadKnownTerms(filesDir, AsrSessionOptions.PRIVATE_DEFAULT)
            val key = "${file.absolutePath}:${file.length()}:${file.lastModified()}|$termSig|en=${enWords.size}"
            cached?.let { if (it.first == key) return it.second }
            return runCatching { SecondPassGate(WordNgram.open(file), knownTerms, enWords) }.getOrNull()?.also { cached = key to it }
        }

        /** 始终返回把关器：即使未安装九键词组模型，仍保留首遍个人专名、英文词、数字与否定词保护。 */
        internal fun forContext(context: Context, options: AsrSessionOptions = AsrSessionOptions.PRIVATE_DEFAULT): SecondPassGate {
            val filesDir = context.filesDir
            val enWords = loadAssetEnWords(context.assets)
            val (termSig, knownTerms) = loadKnownTerms(filesDir, options)
            val file = File(filesDir, "rime/t9_ngram.lm")
            if (!file.isFile) return SecondPassGate(null, knownTerms, enWords)
            val key = "${file.absolutePath}:${file.length()}:${file.lastModified()}|$termSig|en=${enWords.size}"
            cached?.let { if (it.first == key) return it.second }
            val lm = runCatching { WordNgram.open(file) }.getOrNull()
            return SecondPassGate(lm, knownTerms, enWords).also {
                if (lm != null) cached = key to it
            }
        }
    }
}

private fun isAsciiAlpha(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'
private fun isAsciiDigit(unit: String): Boolean = unit.length == 1 && unit[0] in '0'..'9'
private fun isAsciiAlnumUnit(unit: String): Boolean =
    unit.isNotEmpty() && unit.all { it in 'a'..'z' || it in '0'..'9' }
private fun isLatinWord(unit: String): Boolean = unit.isNotEmpty() && unit.all { it in 'a'..'z' }
private fun isTrueCamelName(tok: String): Boolean =
    tok.length >= 4 && tok[0] in 'A'..'Z' && tok.any { it in 'a'..'z' } && tok.drop(1).any { it in 'A'..'Z' }

private fun dedupAdjacent(list: List<String>): List<String> {
    if (list.size <= 1) return list
    val out = ArrayList<String>(list.size)
    for (item in list) if (out.isEmpty() || out.last() != item) out.add(item)
    return out
}

private fun isNumericUnit(unit: String): Boolean = isAsciiDigit(unit) || unit == "."

private fun hasAdjacentDigit(units: List<String>, s0: Int, s1: Int): Boolean =
    (s0 > 0 && isNumericUnit(units[s0 - 1])) || (s1 < units.size && isNumericUnit(units[s1]))

private fun hasInternalDecimalSegment(units: List<String>): Boolean =
    "." in units && units.count(::isAsciiDigit) >= 2

/** 将阿拉伯整数或简单中文数字（如 三、十五、五十、两百）归一为整数，便于区分「等价格式化」与「改值」。 */
internal fun parseSimpleNumber(units: List<String>): Long? {
    if (units.isEmpty() || units.size > 8) return null
    val raw = units.joinToString("")
    if (raw.all { it in '0'..'9' }) return raw.toLongOrNull()
    val digitMap = mapOf(
        '零' to 0L, '〇' to 0L, '一' to 1L, '二' to 2L, '两' to 2L,
        '三' to 3L, '四' to 4L, '五' to 5L, '六' to 6L, '七' to 7L, '八' to 8L, '九' to 9L,
    )
    val multMap = mapOf('十' to 10L, '百' to 100L, '千' to 1000L, '万' to 10000L)
    if (raw.any { it !in digitMap && it !in multMap }) return null
    var total = 0L
    var section = 0L
    var current = 0L
    var hasCurrent = false
    for (ch in raw) {
        val d = digitMap[ch]
        if (d != null) {
            current = d
            hasCurrent = true
        } else {
            val m = multMap[ch] ?: return null
            if (m == 10000L) {
                section = (section + if (hasCurrent) current else 0L).coerceAtLeast(1L)
                total += section * m
                section = 0L
                current = 0L
                hasCurrent = false
            } else {
                val factor = if (hasCurrent) current else 1L
                section += factor * m
                current = 0L
                hasCurrent = false
            }
        }
    }
    return total + section + if (hasCurrent) current else 0L
}

/** Letters/digits of [text] (NFKC, lower case; ASCII English words kept atomic) with their [start, end) slice in [text]. */
private class Units(val keys: List<String>, val start: IntArray, val end: IntArray, val raw: List<String>)

private fun units(text: String): Units {
    val keys = ArrayList<String>(text.length)
    val start = ArrayList<Int>(text.length)
    val end = ArrayList<Int>(text.length)
    val raw = ArrayList<String>(text.length)
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        val width = Character.charCount(cp)
        val k = Normalizer.normalize(String(Character.toChars(cp)), Normalizer.Form.NFKC).lowercase()
        val isDecimalPoint = k == "." && i > 0 && i + 1 < text.length &&
            text[i - 1] in '0'..'9' && text[i + 1] in '0'..'9'
        if (k.isNotEmpty() && (Character.isLetterOrDigit(k.codePointAt(0)) || isDecimalPoint)) {
            if (k.length == 1 && k[0] in 'a'..'z') {
                var j = i + width
                while (j < text.length) {
                    val ncp = text.codePointAt(j)
                    val nw = Character.charCount(ncp)
                    val nk = Normalizer.normalize(String(Character.toChars(ncp)), Normalizer.Form.NFKC).lowercase()
                    if (nk.length == 1 && nk[0] in 'a'..'z') j += nw else break
                }
                val rawTok = text.substring(i, j)
                keys.add(Normalizer.normalize(rawTok, Normalizer.Form.NFKC).lowercase())
                start.add(i); end.add(j); raw.add(rawTok)
                i = j
                continue
            } else {
                keys.add(k); start.add(i); end.add(i + width); raw.add(text.substring(i, i + width))
            }
        }
        i += width
    }
    return Units(keys, start.toIntArray(), end.toIntArray(), raw)
}

private fun isHan(unit: String): Boolean = unit.length == 1 && unit[0] in '㐀'..'鿿'

/** Index of the first trailing sentence mark, so an insertion at the very end goes before 「。」. */
private fun trailingMarks(text: String): Int {
    var end = text.length
    while (end > 0 && (text[end - 1] in "，。？！、；：,.?!;: ")) end--
    return end
}

/**
 * 纯删除区间（r.s0 == r.s1）回填位置：句末插在尾标点前；句中若被删片段紧接前序数字（如版本尾段 .100）
 * 或首遍原本在被删片段后断句，则插在第二遍前序词末尾（标点/空格之前），避免拼出「版本1.15，.100」。
 */
private fun deletionInsertIndex(first: String, second: String, f: Units, s: Units, r: Region): Int {
    if (r.s0 >= s.start.size) return trailingMarks(second)
    if (r.s0 > 0 && r.f1 > r.f0) {
        val attachesToPrevNumber = isNumericUnit(s.keys[r.s0 - 1]) && isNumericUnit(f.keys[r.f0]) &&
            r.f0 > 0 && f.end[r.f0 - 1] == f.start[r.f0]
        val firstHasMarkBefore = r.f0 > 0 &&
            first.substring(f.end[r.f0 - 1], f.start[r.f0]).any { it in GATE_PRESERVED_MARKS }
        val firstHasMarkAfter = r.f1 < f.start.size &&
            first.substring(f.end[r.f1 - 1], f.start[r.f1]).any { it in GATE_PRESERVED_MARKS }
        if (attachesToPrevNumber || (firstHasMarkAfter && !firstHasMarkBefore)) {
            return s.end[r.s0 - 1]
        }
    }
    return s.start[r.s0]
}

private const val GATE_PRESERVED_MARKS = "，。？！、；：,.;:?!"
private const val GATE_MARK_STRENGTH = "、，；：。？！"

private fun gateMarkRank(c: Char): Int = when (c) {
    '、' -> 0
    '，', ',' -> 1
    '；', ';' -> 2
    '：', ':' -> 3
    '。', '.' -> 4
    '！', '!' -> 5
    '？', '?' -> 6
    else -> -1
}

private fun pickStrongerGateMark(existing: Char?, incoming: String): Char? {
    var best = existing
    for (c in incoming) {
        if (c in GATE_PRESERVED_MARKS && (best == null || gateMarkRank(c) > gateMarkRank(best))) {
            best = c
        }
    }
    return best
}

/**
 * 驳回第二遍改动并回退到第一遍切片时，保留原本夹在第二遍被替换区间内部的断句标点，
 * 避免无标点的流式预览把「去，买财」这类跨标点片段的逗号一并抹掉。
 * 仅允许插入纯空白间隔（不破坏英文 don't 等撇号词内字符），同一目标间隔按最强断句符去重合并。
 */
private fun replacementWithPreservedMarks(
    first: String,
    second: String,
    f: Units,
    s: Units,
    r: Region,
): String {
    val rawReplacement = first.substring(f.start[r.f0], f.end[r.f1 - 1])
    val fCount = r.f1 - r.f0
    val sCount = r.s1 - r.s0
    if (fCount < 2 || sCount < 2) return rawReplacement

    val marksByTargetGap = HashMap<Int, Char>()
    for (k in r.s0 until (r.s1 - 1)) {
        val gapStart = s.end[k]
        val gapEnd = s.start[k + 1]
        if (gapEnd <= gapStart) continue
        val marks = second.substring(gapStart, gapEnd).filter { it in GATE_PRESERVED_MARKS }
        if (marks.isEmpty()) continue
        val rel = k - r.s0 + 1
        val targetGap = if (fCount == sCount) rel else ((rel * fCount) / sCount).coerceIn(1, fCount - 1)
        pickStrongerGateMark(marksByTargetGap[targetGap], marks)?.let { marksByTargetGap[targetGap] = it }
    }
    if (marksByTargetGap.isEmpty()) return rawReplacement

    val base = f.start[r.f0]
    return buildString(rawReplacement.length + marksByTargetGap.size) {
        var pos = 0
        for (gap in 1 until fCount) {
            val mark = marksByTargetGap[gap] ?: continue
            val gapStart = (f.end[r.f0 + gap - 1] - base).coerceIn(pos, rawReplacement.length)
            val gapEnd = (f.start[r.f0 + gap] - base).coerceIn(gapStart, rawReplacement.length)
            val gapText = rawReplacement.substring(gapStart, gapEnd)
            // 仅在纯空白或紧邻间隔内插回标点，不覆盖英文缩写撇号等词内符号。
            if (gapText.any { it in GATE_PRESERVED_MARKS } || gapText.any { !it.isWhitespace() }) {
                append(rawReplacement, pos, gapEnd)
                pos = gapEnd
            } else {
                append(rawReplacement, pos, gapStart)
                append(mark)
                pos = if (mark in GATE_MARK_STRENGTH) gapEnd else gapStart
            }
        }
        append(rawReplacement, pos, rawReplacement.length)
    }
}

internal data class Region(val f0: Int, val f1: Int, val s0: Int, val s1: Int)

/** Maximal differing spans between [a] (first pass) and [b] (second pass), from one Levenshtein alignment. */
internal fun diffRegions(a: List<String>, b: List<String>): List<Region> {
    val n = a.size; val m = b.size
    val d = Array(n + 1) { IntArray(m + 1) }
    for (i in 0..n) d[i][0] = i
    for (j in 0..m) d[0][j] = j
    for (i in 1..n) for (j in 1..m)
        d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
    val ops = CharArray(n + m); var k = 0
    var i = n; var j = m
    while (i > 0 || j > 0) {
        if (i > 0 && j > 0 && d[i][j] == d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1) {
            ops[k++] = if (a[i - 1] == b[j - 1]) '=' else 'S'; i--; j--
        } else if (i > 0 && d[i][j] == d[i - 1][j] + 1) { ops[k++] = 'D'; i-- }
        else { ops[k++] = 'I'; j-- }
    }
    val out = mutableListOf<Region>()
    var ai = 0; var bi = 0; var startA = -1; var startB = -1
    for (x in k - 1 downTo 0) {
        val op = ops[x]
        if (op == '=') {
            if (startA >= 0) { out += Region(startA, ai, startB, bi); startA = -1 }
            ai++; bi++; continue
        }
        if (startA < 0) { startA = ai; startB = bi }
        if (op == 'S' || op == 'D') ai++
        if (op == 'S' || op == 'I') bi++
    }
    if (startA >= 0) out += Region(startA, ai, startB, bi)
    return out
}
