package com.kingzcheung.xime.settings

import java.text.BreakIterator
import java.util.Locale

object ClipboardWordSegmenter {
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

    /**
     * 一级拆词：优先保留网址、邮箱、日期时间、金额、短标签（如【快递名】）、英文/数字串、连续标点与换行完整；
     * 中文正文交由系统内置 ICU 中文分词，并对 ICU 回退产生的连续单字做轻量聚合（2-4 字短块），
     * 避免一次性拆得过散，同时保证 0 磁盘 IO、零延迟且无损还原原文。
     */
    fun split(text: String): List<String> = splitChunks(text)

    fun splitChunks(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        var cursor = 0
        for (match in SPECIAL_TOKEN_REGEX.findAll(text)) {
            if (match.range.first > cursor) {
                appendNaturalWords(text.substring(cursor, match.range.first), out)
            }
            out.add(match.value)
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            appendNaturalWords(text.substring(cursor), out)
        }
        return out
    }

    private fun appendNaturalWords(slice: String, out: MutableList<String>) {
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
