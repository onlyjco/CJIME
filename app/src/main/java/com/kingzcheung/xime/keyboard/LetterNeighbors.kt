package com.kingzcheung.xime.keyboard

import kotlin.math.hypot

/** Measured keycaps, not a QWERTY table: reordered layouts and split gaps matter. */
data class LetterKeyRect(val x: Float, val y: Float, val width: Float, val height: Float)

fun encodeLetterNeighbors(keys: Map<Char, LetterKeyRect>): String {
    if (keys.keys != ('a'..'z').toSet() || keys.values.any {
        !it.x.isFinite() || !it.y.isFinite() || !it.width.isFinite() || !it.height.isFinite() || it.width <= 0f || it.height <= 0f
    }) return ""
    return keys.toSortedMap().entries.joinToString(";") { (letter, a) ->
        val near = keys.entries.asSequence().filter { it.key != letter }.map { (other, b) ->
            val dx = ((b.x + b.width / 2) - (a.x + a.width / 2)) / ((a.width + b.width) / 2)
            val dy = ((b.y + b.height / 2) - (a.y + a.height / 2)) / ((a.height + b.height) / 2)
            other to hypot(dx, dy)
        }.filter { it.second in 0.01f..1.3f }.sortedWith(compareBy({ it.second }, { it.first })).take(6)
            .map { it.first }.joinToString("")
        "$letter:$near"
    }
}

/**
 * 生成合并键物理按键的编码邻接表：
 * - 既保留 `a..z` 小写邻接（供精确侧滑字母与英文拼写纠错使用），
 * - 又为多字母合并键（[mergedGroups]，如 `"qw"` 代表大写 `'Q'`）追加大写协议码邻接项
 *   （邻居按实际物理键的点按码写出：相邻合并键写大写代表码，相邻单字母键写小写字母；同键内字母不互为邻键），
 *   与 librime `NearSearchCorrector::RefreshNeighbors()` 的大小写敏感查询码域严格对齐。
 */
fun encodeMergedLetterNeighbors(
    keys: Map<Char, LetterKeyRect>,
    mergedGroups: Collection<String>,
): String {
    val lower = encodeLetterNeighbors(keys)
    if (lower.isEmpty()) return ""
    val validGroups = mergedGroups.map { it.lowercase() }
        .filter { it.length > 1 && it.all { c -> c in 'a'..'z' } }
        .distinct()
    if (validGroups.isEmpty()) return lower
    val tokenForLetter = HashMap<Char, Char>(26)
    val physicalRects = LinkedHashMap<Char, LetterKeyRect>()
    for (group in validGroups) {
        val rep = group.first().uppercaseChar()
        val rect = keys[group.first()] ?: continue
        physicalRects[rep] = rect
        for (ch in group) tokenForLetter[ch] = rep
    }
    for ((ch, rect) in keys) {
        if (ch !in tokenForLetter) {
            tokenForLetter[ch] = ch
            physicalRects[ch] = rect
        }
    }
    val upperEntries = physicalRects.entries
        .filter { it.key in 'A'..'Z' }
        .sortedBy { it.key }
        .joinToString(";") { (token, a) ->
            val near = physicalRects.entries.asSequence()
                .filter { it.key != token }
                .map { (other, b) ->
                    val dx = ((b.x + b.width / 2) - (a.x + a.width / 2)) / ((a.width + b.width) / 2)
                    val dy = ((b.y + b.height / 2) - (a.y + a.height / 2)) / ((a.height + b.height) / 2)
                    other to hypot(dx, dy)
                }
                .filter { it.second in 0.01f..1.3f }
                .sortedWith(compareBy({ it.second }, { it.first }))
                .take(6)
                .map { it.first }
                .joinToString("")
            "$token:$near"
        }
    return if (upperEntries.isEmpty()) lower else "$lower;$upperEntries"
}

/**
 * What the engine gets (Rime property cyime_neighbors): the layout with correction on, nothing with it off. With
 * [unreadableOnly] (双拼邻键纠错 off) the layout goes marked "~;", and librime's NearSearchCorrector then corrects only
 * where the typed letters start no spelling at all, so a slip into a pair that spells nothing still gives candidates
 * while every pair that reads stays as typed.
 */
fun letterNeighborsForEngine(encoded: String, correction: Boolean, unreadableOnly: Boolean): String = when {
    encoded.isEmpty() -> ""
    correction -> encoded
    unreadableOnly -> "~;$encoded"
    else -> ""
}

/**
 * 「邻键纠错」全拼、双拼共用（11-03）：关着时什么都不交。开着时全拼整串纠；双拼只纠拼不成字的两个键，
 * 「双拼邻键纠错」也开才整串纠。
 */
fun letterNeighborsForEngine(encoded: String, neighborCorrection: Boolean, doublePinyin: Boolean, doublePinyinCorrection: Boolean): String =
    letterNeighborsForEngine(encoded, correction = neighborCorrection && (!doublePinyin || doublePinyinCorrection),
        unreadableOnly = neighborCorrection && doublePinyin && !doublePinyinCorrection)

private val cachedStandardQwertyNeighbors: String by lazy {
    val rows = listOf(
        "qwertyuiop" to 0f,
        "asdfghjkl" to 0.25f,
        "zxcvbnm" to 0.75f,
    )
    val rects = LinkedHashMap<Char, LetterKeyRect>(26)
    rows.forEachIndexed { rowIdx, (letters, xOffset) ->
        letters.forEachIndexed { colIdx, ch ->
            rects[ch] = LetterKeyRect(x = xOffset + colIdx.toFloat(), y = rowIdx.toFloat(), width = 1f, height = 1f)
        }
    }
    encodeLetterNeighbors(rects)
}

/** 标准物理 QWERTY 键盘邻键表（与软键盘 26 键同一套编码格式），外接键盘未弹软键盘时也可直接用于中/英文邻键纠错。 */
fun standardQwertyLetterNeighbors(): String = cachedStandardQwertyNeighbors
