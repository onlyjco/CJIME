package com.kingzcheung.xime.settings

import java.text.BreakIterator
import java.util.Locale

object ClipboardWordSegmenter {
    private const val MAX_PHRASE_HAN = 12
    private const val MAX_PHRASE_CODEPOINTS = 16

    private val SPECIAL_TOKEN_REGEX = Regex(
        """https?://[^\s\u3000\u3002\uff0c\uff01\uff1f\uff1b\uff1a\u3001\u201c\u201d\u2018\u2019\u3010\u3011\uff08\uff09<>()\[\]"']+""" +
            """|(?:www\.|b23\.tv/|bili2233\.cn/)[^\s\u3000\u3002\uff0c\uff01\uff1f\uff1b\uff1a\u3001\u201c\u201d\u2018\u2019\u3010\u3011\uff08\uff09<>()\[\]"']+""" +
            """|[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""" +
            """|\d{4}[-/.]\d{1,2}[-/.]\d{1,2}""" +
            """|\d{1,2}:\d{2}(?::\d{2})?""" +
            """|[\u00a5\uffe5$\u20ac\u00a3]\d+(?:[.,]\d+)*""" +
            """|\u3010[^\u3010\u3011\r\n]{1,12}\u3011""" +
            """|\u300a[^\u300a\u300b\r\n]{1,16}\u300b""" +
            """|\r\n|\n|\r|[ \t]+""" +
            """|[A-Za-z0-9]+(?:[._-][A-Za-z0-9]+)*""" +
            """|[\u2026\u2014!?~.\uff01\uff1f\uff5e]{2,}"""
    )

    private val CLAUSE_PUNCT_REGEX = Regex(
        """[\u3002\uff0c\uff01\uff1f\uff1b\uff1a\u3001,;!?|\uff5c\uff0f\u2026\u2014\u2013\u201c\u201d\u2018\u2019"'()\uff08\uff09\[\]\u3010\u3011\u300a\u300b\u300c\u300d\u300e\u300f<>]+"""
    )

    // 地址中可出现的连续字符：汉字、数字、英文字母与 # / -，不含标点与空白。
    private val ADDRESS_BODY_STOP = " \t\r\n\u3000\u3002\uff0c\uff01\uff1f\uff1b\uff1a\u3001,;!?|\uff5c\uff0f\u2026\u2014\u2013\u201c\u201d\u2018\u2019\"'()\uff08\uff09[]\u3010\u3011\u300a\u300b\u300c\u300d\u300e\u300f<>"
    private val ADDRESS_SEGMENT_REGEX = Regex(
        """(?:[\u4e00-\u9fff]{1,6}(?:省|自治区|自治州|市|地区|盟|新区|开发区|区|县|旗|镇|乡|街道|大道|大街|南路|北路|东路|西路|中路|环路|路|街|巷|弄|胡同|道|村|社区|园区|园|段|广场|大厦|大楼|公寓|花园|小区|苑|府|城)|[A-Za-z0-9#\-\u4e00-\u9fff]{1,8}(?:号楼|号院|号|栋|幢|座|单元|期|楼|层|室|房|户|铺))"""
    )
    private val ADDRESS_LEAD_PREFIXES = listOf(
        "收货地址是", "收货地址为", "收货地址", "联系地址是", "联系地址", "寄送到", "请送到",
        "地址是", "地址为", "地址", "送到", "寄到", "发到", "位于", "我在", "住在", "到", "在",
    )
    private val ADDRESS_TAIL_MARKER = Regex("""(?:省|自治区|自治州|市|新区|开发区|区|县|镇|街道|大道|大街|路|街|巷|弄|胡同|道|号楼|号院|号|栋|幢|座|单元|楼|层|室)""")
    private val ADDRESS_ADMIN_MARKER = Regex("""(?:省|自治区|自治州|市|新区|开发区|区|县|镇|乡|街道|大道|大街|路|街|巷|弄|胡同|道)""")
    private val ADDRESS_DOOR_MARKER = Regex("""(?:号楼|号院|号|栋|幢|座|单元|楼|层|室|房|户|铺)""")
    private val DATE_OR_TIME_REGEX = Regex("""\d{4}[-/.]\d{1,2}[-/.]\d{1,2}|\d{1,2}:\d{2}(?::\d{2})?""")
    private val LONG_DIGITS_REGEX = Regex("""\d{7,}""")

    /**
     * 一级拆词（参考最新上游短语优先思路）：
     * - 优先整块保留网址、邮箱、日期时间、金额、短标签（如【快递名】）、长英文/数字串、连续标点与换行；
     * - 识别并整块保留连续中文地址（省/市/区/路/号/栋/单元/室等），避免地址被拆散；
     * - 其余中文按标点分句后，12 个汉字以内的短语直接整块保留，不再先经 ICU 切碎；
     * - 超过 12 字的长句再交由 ICU 分词并对连续孤立单字做 2-4 字轻量聚合，保证 0 磁盘 IO、无损还原原文。
     */
    fun split(text: String): List<String> = splitChunks(text)

    fun splitChunks(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        var cursor = 0
        for (match in SPECIAL_TOKEN_REGEX.findAll(text)) {
            if (match.range.first > cursor) {
                appendTextWithAddresses(text.substring(cursor, match.range.first), out)
            }
            out.add(match.value)
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            appendTextWithAddresses(text.substring(cursor), out)
        }
        return mergeInlineAddressesAcrossTokens(out)
    }

    /**
     * 当地址中含数字门牌（如 `建国路88号`）时，前面的 `SPECIAL_TOKEN_REGEX` 会先切出 `88`，
     * 这里在 token 序列上把紧邻的中文地址片段与数字/楼栋号合并回一整块（保持无损与线性时间）。
     */
    private fun mergeInlineAddressesAcrossTokens(tokens: List<String>): List<String> {
        if (tokens.size < 2) return tokens
        val out = ArrayList<String>(tokens.size)
        var i = 0
        while (i < tokens.size) {
            val merged = tryMergeAddressAt(tokens, i)
            if (merged != null) {
                val (parts, nextIndex) = merged
                out.addAll(parts)
                i = nextIndex
            } else {
                out.add(tokens[i])
                i++
            }
        }
        return out
    }

    private fun isAddressJoinableToken(token: String): Boolean {
        if (token.isEmpty()) return false
        if (token.any { it in ADDRESS_BODY_STOP }) return false
        if (token.startsWith("http://") || token.startsWith("https://") || token.startsWith("www.") || token.contains("@")) {
            return false
        }
        if (DATE_OR_TIME_REGEX.matches(token) || LONG_DIGITS_REGEX.matches(token)) {
            return false
        }
        return token.codePoints().allMatch { cp ->
            val script = Character.UnicodeScript.of(cp)
            script == Character.UnicodeScript.HAN || cp in '0'.code..'9'.code ||
                cp in 'A'.code..'Z'.code || cp in 'a'.code..'z'.code || cp == '#'.code || cp == '-'.code
        }
    }

    private fun tryMergeAddressAt(tokens: List<String>, start: Int): Pair<List<String>, Int>? {
        if (!isAddressJoinableToken(tokens[start])) return null
        var end = start
        val sb = StringBuilder()
        while (end < tokens.size && isAddressJoinableToken(tokens[end]) && sb.length < 80) {
            sb.append(tokens[end])
            end++
        }
        if (end - start < 2) return null
        val span = sb.toString()
        val match = findAddressRange(span) ?: return null
        val emitted = ArrayList<String>(3)
        if (match.first > 0) {
            appendNaturalWords(span.substring(0, match.first), emitted)
        }
        emitted.add(span.substring(match.first, match.last + 1))
        if (match.last + 1 < span.length) {
            appendNaturalWords(span.substring(match.last + 1), emitted)
        }
        return emitted to end
    }

    private fun appendTextWithAddresses(slice: String, out: MutableList<String>) {
        if (slice.isEmpty()) return
        val addrRange = if (slice.length >= 6) findAddressRange(slice) else null
        if (addrRange == null) {
            appendNaturalWords(slice, out)
            return
        }
        if (addrRange.first > 0) {
            appendNaturalWords(slice.substring(0, addrRange.first), out)
        }
        out.add(slice.substring(addrRange.first, addrRange.last + 1))
        if (addrRange.last + 1 < slice.length) {
            appendTextWithAddresses(slice.substring(addrRange.last + 1), out)
        }
    }

    /** 在无空白/无标点连续文本中寻找首个中文地址区间（至少 2 个地址结构段或含数字门牌），线性扫描且剥离句首动词。 */
    private fun findAddressRange(text: String): IntRange? {
        val matches = ADDRESS_SEGMENT_REGEX.findAll(text).toList()
        if (matches.isEmpty()) return null
        var i = 0
        while (i < matches.size) {
            var segEnd = i
            while (segEnd + 1 < matches.size && matches[segEnd + 1].range.first == matches[segEnd].range.last + 1) {
                segEnd++
            }
            val count = segEnd - i + 1
            var rawStart = matches[i].range.first
            val rawEnd = matches[segEnd].range.last
            if (rawStart < rawEnd && rawEnd - rawStart + 1 <= 64) {
                var candidate = text.substring(rawStart, rawEnd + 1)
                var trimLead = 0
                for (prefix in ADDRESS_LEAD_PREFIXES) {
                    if (candidate.startsWith(prefix) && candidate.length > prefix.length + 3) {
                        val rest = candidate.substring(prefix.length)
                        if (ADDRESS_SEGMENT_REGEX.containsMatchIn(rest)) {
                            trimLead = prefix.length
                            candidate = rest
                            break
                        }
                    }
                }
                val start = rawStart + trimLead
                val hasAdmin = ADDRESS_ADMIN_MARKER.containsMatchIn(candidate)
                val hasDigitDoor = candidate.any { it in '0'..'9' } &&
                    ADDRESS_DOOR_MARKER.containsMatchIn(candidate)
                val hasTail = ADDRESS_TAIL_MARKER.containsMatchIn(candidate)
                if ((count >= 2 && hasAdmin && hasTail) || (hasAdmin && hasDigitDoor)) {
                    return start..rawEnd
                }
            }
            i = segEnd + 1
        }
        return null
    }

    private fun appendNaturalWords(slice: String, out: MutableList<String>) {
        if (slice.isEmpty()) return
        var cursor = 0
        for (match in CLAUSE_PUNCT_REGEX.findAll(slice)) {
            if (match.range.first > cursor) {
                appendClause(slice.substring(cursor, match.range.first), out)
            }
            appendPunctuationRun(match.value, out)
            cursor = match.range.last + 1
        }
        if (cursor < slice.length) {
            appendClause(slice.substring(cursor), out)
        }
    }

    private fun appendPunctuationRun(punct: String, out: MutableList<String>) {
        val chars = splitCharacters(punct)
        if (chars.size > 1 && chars.distinct().size > 1) out.addAll(chars)
        else out.add(punct)
    }

    private fun appendClause(clause: String, out: MutableList<String>) {
        if (clause.isEmpty()) return
        // 先将独立 emoji 或非字母数字非汉字的符号切出，确保 emoji 保持独立块（如「你好😀」-> 「你好」「😀」）。
        val runs = splitClauseBySymbols(clause)
        for (run in runs) {
            if (run.isSymbol) {
                out.add(run.text)
                continue
            }
            val text = run.text
            val cpCount = text.codePointCount(0, text.length)
            val hanCount = countHanCodePoints(text)
            if (hanCount in 1..MAX_PHRASE_HAN && cpCount <= MAX_PHRASE_CODEPOINTS) {
                out.add(text)
            } else {
                appendIcuWords(text, out)
            }
        }
    }

    private data class ClauseRun(val text: String, val isSymbol: Boolean)

    private fun splitClauseBySymbols(clause: String): List<ClauseRun> {
        val runs = ArrayList<ClauseRun>()
        var i = 0
        var runStart = 0
        var inSymbol = false
        while (i < clause.length) {
            val cp = clause.codePointAt(i)
            val count = Character.charCount(cp)
            val isSym = !Character.isLetterOrDigit(cp) && Character.UnicodeScript.of(cp) != Character.UnicodeScript.HAN
            if (i == 0) {
                inSymbol = isSym
            } else if (isSym != inSymbol) {
                if (inSymbol) {
                    runs.addAll(splitCharacters(clause.substring(runStart, i)).map { ClauseRun(it, true) })
                } else {
                    runs.add(ClauseRun(clause.substring(runStart, i), false))
                }
                runStart = i
                inSymbol = isSym
            }
            i += count
        }
        if (runStart < clause.length) {
            if (inSymbol) {
                runs.addAll(splitCharacters(clause.substring(runStart)).map { ClauseRun(it, true) })
            } else {
                runs.add(ClauseRun(clause.substring(runStart), false))
            }
        }
        return runs
    }

    private fun countHanCodePoints(text: String): Int {
        var count = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN) count++
            i += Character.charCount(cp)
        }
        return count
    }

    private fun appendIcuWords(slice: String, out: MutableList<String>) {
        if (slice.isEmpty()) return
        val raw = ArrayList<String>()
        val iterator = BreakIterator.getWordInstance(Locale.CHINA)
        iterator.setText(slice)
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val token = slice.substring(start, end)
            if (token.isNotEmpty()) {
                val hasWordChar = token.codePoints().anyMatch { Character.isLetterOrDigit(it) }
                if (!hasWordChar && splitCharacters(token).size > 1) {
                    // 相同标点连写（如 …… / —— / ！！！）保持一整块，不同符号再分开
                    val chars = splitCharacters(token)
                    if (chars.distinct().size == 1) {
                        raw.add(token)
                    } else {
                        raw.addAll(chars)
                    }
                } else {
                    raw.add(token)
                }
            }
            start = end
            end = iterator.next()
        }
        coalesceSingleHanRuns(raw, out)
    }

    private fun isSingleHanChar(token: String): Boolean {
        if (token.isEmpty()) return false
        val cp = token.codePointAt(0)
        if (Character.charCount(cp) != token.length) return false
        return Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN
    }

    /** 将 ICU 拆散的连续 2 个及以上孤立单个汉字聚合为 2-4 字短块，减少过度碎片化（长按仍可原地拆单字）。 */
    private fun coalesceSingleHanRuns(tokens: List<String>, out: MutableList<String>) {
        var i = 0
        while (i < tokens.size) {
            if (!isSingleHanChar(tokens[i])) {
                out.add(tokens[i])
                i++
                continue
            }
            var end = i + 1
            while (end < tokens.size && isSingleHanChar(tokens[end])) {
                end++
            }
            val runLen = end - i
            if (runLen <= 1) {
                out.add(tokens[i])
            } else {
                var pos = i
                var rem = runLen
                while (rem > 0) {
                    val step = when {
                        rem <= 4 -> rem
                        rem == 5 -> 3
                        rem == 6 -> 3
                        else -> 4
                    }
                    val sb = StringBuilder(step * 2)
                    for (k in pos until pos + step) sb.append(tokens[k])
                    out.add(sb.toString())
                    pos += step
                    rem -= step
                }
            }
            i = end
        }
    }

    /** 将文本逐字拆分为独立字符单元（保留 `\r\n` 与 Unicode 代理对完整不拆裂）。 */
    fun splitCharacters(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<String>(text.length)
        var i = 0
        while (i < text.length) {
            if (text[i] == '\r' && i + 1 < text.length && text[i + 1] == '\n') {
                out.add("\r\n")
                i += 2
            } else {
                val count = Character.charCount(text.codePointAt(i))
                out.add(text.substring(i, i + count))
                i += count
            }
        }
        return out
    }

    /** 该词块是否还能继续二次拆成多个单字。 */
    fun isExpandableChunk(part: String): Boolean = splitCharacters(part).size > 1

    /**
     * 二级拆分：把 [parts] 中 [index] 处的词块原地拆成单字，并同步重映射 [selectedIndices]
     * （该词块原本已选中时，拆出的单字保持全选；其后选中下标顺延）。
     */
    fun expandChunkAt(
        parts: List<String>,
        selectedIndices: List<Int>,
        index: Int,
    ): Pair<List<String>, List<Int>> {
        if (index !in parts.indices) return parts to selectedIndices
        val chars = splitCharacters(parts[index])
        if (chars.size <= 1) return parts to selectedIndices
        val delta = chars.size - 1
        val nextParts = ArrayList<String>(parts.size + delta).apply {
            addAll(parts.subList(0, index))
            addAll(chars)
            addAll(parts.subList(index + 1, parts.size))
        }
        val nextSelected = ArrayList<Int>(selectedIndices.size + delta)
        for (sel in selectedIndices) {
            when {
                sel < index -> nextSelected.add(sel)
                sel == index -> for (offset in chars.indices) nextSelected.add(index + offset)
                else -> nextSelected.add(sel + delta)
            }
        }
        return nextParts to nextSelected.distinct().sorted()
    }

    /** 把当前列表全部拆成单字，同时保留所有已选中词块的选中状态。 */
    fun expandAllToCharacters(
        parts: List<String>,
        selectedIndices: List<Int>,
    ): Pair<List<String>, List<Int>> {
        val selectedSet = selectedIndices.toSet()
        val nextParts = ArrayList<String>()
        val nextSelected = ArrayList<Int>()
        parts.forEachIndexed { idx, part ->
            val start = nextParts.size
            val chars = splitCharacters(part)
            nextParts.addAll(chars)
            if (idx in selectedSet) {
                for (offset in chars.indices) nextSelected.add(start + offset)
            }
        }
        return nextParts to nextSelected
    }

    /** 恢复为一级词块列表，若某词块对应的所有单字均处于选中态则保留该词块选中。 */
    fun restoreChunks(
        currentParts: List<String>,
        selectedIndices: List<Int>,
        targetChunks: List<String>,
    ): Pair<List<String>, List<Int>> {
        val selectedCharRanges = BooleanArray(currentParts.sumOf { it.length })
        val selectedSet = selectedIndices.toSet()
        var pos = 0
        currentParts.forEachIndexed { idx, part ->
            if (idx in selectedSet) {
                for (k in pos until pos + part.length) selectedCharRanges[k] = true
            }
            pos += part.length
        }
        val nextSelected = ArrayList<Int>()
        var chunkPos = 0
        targetChunks.forEachIndexed { idx, chunk ->
            val end = chunkPos + chunk.length
            if (chunk.isNotEmpty() && end <= selectedCharRanges.size &&
                (chunkPos until end).all { selectedCharRanges[it] }
            ) {
                nextSelected.add(idx)
            }
            chunkPos = end
        }
        return targetChunks to nextSelected
    }
}
