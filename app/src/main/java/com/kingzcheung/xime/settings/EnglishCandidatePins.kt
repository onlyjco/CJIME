package com.kingzcheung.xime.settings

import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * 英文直接输入候选的按前缀固定表（`cyime_en_pins.txt`），与中文 [cyime_pins.txt] 保持同一心智：
 * - 每行 `prefix\tword\tplace`（`prefix` 小写精确匹配当前已打前缀，`place` 从 1 起：1 = 首位，2..9 = 第 N 位）；
 * - 手动固定优先级高于空格自动纠正，固定后不会被自动纠错顶掉；
 * - 随整机备份个人词库一并迁移。
 */
object EnglishCandidatePins {
    const val FILE_NAME = "cyime_en_pins.txt"
    const val MAX_PIN_PLACE = 9
    private const val MAX_ENTRIES = 1000

    data class PinEntry(val word: String, val place: Int)

    private data class FileStamp(val exists: Boolean, val length: Long, val modified: Long)

    private val revisionCounter = AtomicLong(0L)
    private var cachedDirPath: String? = null
    private var fileStamp: FileStamp? = null
    private val byPrefix = LinkedHashMap<String, MutableList<PinEntry>>()

    fun revision(): Long = revisionCounter.get()

    private fun stampOf(file: File): FileStamp =
        if (file.isFile) FileStamp(true, file.length(), file.lastModified()) else FileStamp(false, 0L, 0L)

    private fun dirKey(rimeDir: File): String =
        runCatching { rimeDir.canonicalPath }.getOrElse { rimeDir.absolutePath }

    private fun ensureLoaded(rimeDir: File) {
        val key = dirKey(rimeDir)
        val file = File(rimeDir, FILE_NAME)
        val stamp = stampOf(file)
        if (cachedDirPath == key && fileStamp == stamp) return
        cachedDirPath = key
        byPrefix.clear()
        if (file.isFile) {
            runCatching {
                file.forEachLine { line ->
                    val parts = line.split('\t')
                    if (parts.size < 3) return@forEachLine
                    val prefix = parts[0].trim().lowercase()
                    val word = parts[1].trim()
                    val place = parts[2].trim().toIntOrNull() ?: return@forEachLine
                    if (prefix.isEmpty() || word.isEmpty() || place !in 1..MAX_PIN_PLACE) return@forEachLine
                    val list = byPrefix.getOrPut(prefix) { ArrayList() }
                    list.removeAll { it.word == word || it.place == place }
                    list.add(PinEntry(word, place))
                    list.sortBy { it.place }
                }
            }
        }
        fileStamp = stamp
    }

    private fun persist(rimeDir: File) {
        val file = File(rimeDir, FILE_NAME)
        val lines = ArrayList<String>()
        byPrefix.forEach { (prefix, list) ->
            list.sortedBy { it.place }.forEach { entry ->
                lines.add("$prefix\t${entry.word}\t${entry.place}")
            }
        }
        val trimmed = if (lines.size > MAX_ENTRIES) lines.takeLast(MAX_ENTRIES) else lines
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(if (trimmed.isEmpty()) "" else trimmed.joinToString("\n") + "\n")
            if (!tmp.renameTo(file)) {
                file.writeText(if (trimmed.isEmpty()) "" else trimmed.joinToString("\n") + "\n")
                tmp.delete()
            }
            fileStamp = stampOf(file)
        }
        revisionCounter.incrementAndGet()
    }

    @Synchronized
    fun pinsFor(rimeDir: File, prefix: String): List<PinEntry> {
        val key = prefix.trim().lowercase()
        if (key.isEmpty()) return emptyList()
        ensureLoaded(rimeDir)
        return byPrefix[key]?.toList().orEmpty()
    }

    /** 返回全部英文固定项 `(prefix, word, place)`，供词库管理页浏览与取消固定。 */
    @Synchronized
    fun allPins(rimeDir: File): List<Triple<String, String, Int>> {
        ensureLoaded(rimeDir)
        val out = ArrayList<Triple<String, String, Int>>()
        byPrefix.forEach { (prefix, list) ->
            list.sortedBy { it.place }.forEach { entry ->
                out.add(Triple(prefix, entry.word, entry.place))
            }
        }
        return out
    }

    /** 返回 0-based 固定位置（0 = 首位）；未固定返回 -1。 */
    @Synchronized
    fun pinnedIndex(rimeDir: File, prefix: String, word: String): Int {
        val key = prefix.trim().lowercase()
        if (key.isEmpty() || word.isEmpty()) return -1
        ensureLoaded(rimeDir)
        val entry = byPrefix[key]?.firstOrNull { it.word == word } ?: return -1
        return entry.place - 1
    }

    /** 固定 [word] 到前缀 [prefix] 下的第 [place] 位（1-based，1 = 首位）。 */
    @Synchronized
    fun pin(rimeDir: File, prefix: String, word: String, place: Int): Boolean {
        val key = prefix.trim().lowercase()
        val cleanWord = word.trim()
        val slot = place.coerceIn(1, MAX_PIN_PLACE)
        if (key.isEmpty() || cleanWord.isEmpty()) return false
        ensureLoaded(rimeDir)
        val list = byPrefix.getOrPut(key) { ArrayList() }
        list.removeAll { it.word == cleanWord || it.place == slot }
        list.add(PinEntry(cleanWord, slot))
        list.sortBy { it.place }
        persist(rimeDir)
        return true
    }

    @Synchronized
    fun unpin(rimeDir: File, prefix: String, word: String): Boolean {
        val key = prefix.trim().lowercase()
        if (key.isEmpty() || word.isEmpty()) return false
        ensureLoaded(rimeDir)
        val list = byPrefix[key] ?: return false
        val removed = list.removeAll { it.word == word }
        if (list.isEmpty()) byPrefix.remove(key)
        if (removed) persist(rimeDir)
        return removed
    }

    /** 遗忘某个英文词时同步清理它的固定记录。 */
    @Synchronized
    fun unpinWordEverywhere(rimeDir: File, word: String): Boolean {
        if (word.isEmpty()) return false
        ensureLoaded(rimeDir)
        var changed = false
        val iter = byPrefix.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (entry.value.removeAll { it.word.equals(word, ignoreCase = true) }) {
                changed = true
                if (entry.value.isEmpty()) iter.remove()
            }
        }
        if (changed) persist(rimeDir)
        return changed
    }

    /** 将 [pins] 套用到候选展示列表：每个固定词落到其 1-based 目标槽位，原列表其余词按序顺延。 */
    fun applyPins(baseDisplayed: List<String>, pins: List<PinEntry>): List<String> {
        if (pins.isEmpty()) return baseDisplayed
        val sorted = pins.sortedBy { it.place }
        val pinnedWords = sorted.mapTo(HashSet()) { it.word }
        val remaining = baseDisplayed.filterNotTo(ArrayList(baseDisplayed.size + sorted.size)) { it in pinnedWords }
        for (entry in sorted) {
            val idx = (entry.place - 1).coerceIn(0, remaining.size)
            remaining.add(idx, entry.word)
        }
        return remaining
    }
}
