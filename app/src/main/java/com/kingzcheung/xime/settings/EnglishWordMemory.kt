package com.kingzcheung.xime.settings

import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * 个人英文词记忆（中文 26 键手打回车、`cyime_english` 方案以及英文直输模式的生词观察/转正共用）：
 * - [FILE_NAME] (`cyime_en_memory.txt`)：常驻个人英文词库，保留原样大小写，参与英文点按补全与滑行解码。
 * - 纯内存观察池（最多 [MAX_OBSERVED] 条，不落盘）：首次手打生词暂存内存防误触；
 *   再次手打或点选补全上屏即转正写入 [FILE_NAME]，重启进程自动清空，不再产生额外磁盘文件。
 * - [DEMOTED_FILE_NAME] (`cyime_en_demoted.txt`)：长按降权的内置英文词。
 */
object EnglishWordMemory {
    const val FILE_NAME = "cyime_en_memory.txt"
    const val FREQ_FILE_NAME = "cyime_en_memory_freq.txt"

    /**
     * Dictionary English words the user long-press deleted in Chinese 26 keys (2026-11-13: 删不掉的英文首选). They
     * have no learning record to forget, so lua/cyime_en_memory.lua puts them behind the first four candidates
     * instead; picking one again, or typing it with Enter, takes it off this list. Lowercase, one per line.
     */
    const val DEMOTED_FILE_NAME = "cyime_en_demoted.txt"
    private const val MAX_WORDS = 2000
    private const val MAX_OBSERVED = 500
    private val WORD = Regex("[A-Za-z]{2,40}")
    /** What the file holds: a word, or a word with the digits typed right after it (Abc123, 2026-11-25). */
    private val STORED = Regex("[A-Za-z]{2,40}[0-9]{0,12}")
    /** A word with digits right before the caret: letters not glued to more letters or digits in front. */
    private val WORD_DIGITS = Regex("(?<![A-Za-z0-9])([A-Za-z]{2,40})([0-9]{1,12})$")

    enum class RecordOutcome { IGNORED, OBSERVED, PROMOTED, REFRESHED }

    enum class RenameResult { SAVED, UNCHANGED, INVALID, NOT_FOUND }

    private data class FileStamp(val exists: Boolean, val length: Long, val modified: Long)
    private data class FreqEntry(val display: String, val count: Int)

    private val revisionCounter = AtomicLong(0L)
    private var cachedDirPath: String? = null
    private var memoryStamp: FileStamp? = null
    private var demotedStamp: FileStamp? = null
    private var freqStamp: FileStamp? = null
    private val memoryWords = ArrayList<String>()
    private val observedWords = ArrayList<String>()
    private val demotedWords = HashSet<String>()
    private val freqEntries = LinkedHashMap<String, FreqEntry>()
    private var memoryDirty = false
    private var freqDirty = false

    fun revision(): Long = revisionCounter.get()

    /** A word with a capital, or of four letters and more; raw lowercase ab/abc is mostly a jianpin slip. */
    internal fun isLearnable(text: String): Boolean =
        WORD.matches(text) && (text.any { it.isUpperCase() } || text.length >= 4)

    /** 候选栏长按允许进入「点击修改」的英文词：含内置词库短小写词（如 api -> API）以及带数字后缀的英文词。 */
    fun isEditableCandidate(text: String): Boolean = STORED.matches(text)

    /** 英文直输模式长按可降权/遗忘的纯英文词（不含带空格的拆词建议或标点）。 */
    fun isDemotable(text: String): Boolean = WORD.matches(text)

    /** 英文直输模式可进入观察池的词：含大写（AI/UI/Gemini）或 3 个字母及以上。 */
    internal fun isObservable(text: String): Boolean =
        WORD.matches(text) && (text.any { it.isUpperCase() } || text.length >= 3)

    private fun stampOf(file: File): FileStamp =
        if (file.isFile) FileStamp(true, file.length(), file.lastModified()) else FileStamp(false, 0L, 0L)

    private fun dirKey(rimeDir: File): String =
        runCatching { rimeDir.canonicalPath }.getOrElse { rimeDir.absolutePath }

    private fun ensureLoaded(rimeDir: File) {
        val key = dirKey(rimeDir)
        val memFile = File(rimeDir, FILE_NAME)
        val demFile = File(rimeDir, DEMOTED_FILE_NAME)
        val freqFile = File(rimeDir, FREQ_FILE_NAME)
        val curMemStamp = stampOf(memFile)
        val curDemStamp = stampOf(demFile)
        val curFreqStamp = stampOf(freqFile)
        if (cachedDirPath != key) {
            cachedDirPath = key
            memoryWords.clear()
            observedWords.clear()
            demotedWords.clear()
            freqEntries.clear()
            if (memFile.isFile) {
                runCatching { memoryWords.addAll(compactByLowercase(memFile.readLines(), MAX_WORDS)) }
            }
            if (demFile.isFile) {
                runCatching {
                    demFile.forEachLine { line ->
                        val w = line.trim().lowercase()
                        if (w.isNotEmpty()) demotedWords.add(w)
                    }
                }
            }
            freqEntries.putAll(readFreqEntries(freqFile))
            memoryStamp = curMemStamp
            demotedStamp = curDemStamp
            freqStamp = curFreqStamp
            memoryDirty = false
            freqDirty = false
            return
        }
        if (!memoryDirty && memoryStamp != curMemStamp) {
            val prevLower = memoryWords.mapTo(HashSet()) { it.lowercase() }
            memoryWords.clear()
            if (memFile.isFile) {
                runCatching { memoryWords.addAll(compactByLowercase(memFile.readLines(), MAX_WORDS)) }
            }
            val nextLower = memoryWords.mapTo(HashSet()) { it.lowercase() }
            if (nextLower.isEmpty()) {
                observedWords.clear()
            }
            val removedKeys = prevLower - nextLower
            if (removedKeys.isNotEmpty()) {
                observedWords.removeAll { it.lowercase() in removedKeys }
                var freqChanged = false
                removedKeys.forEach { k ->
                    if (freqEntries.remove(k) != null) freqChanged = true
                }
                if (freqChanged) {
                    persistNow(rimeDir, memory = false, freq = true)
                }
            }
            memoryStamp = curMemStamp
        }
        if (demotedStamp != curDemStamp) {
            demotedWords.clear()
            if (demFile.isFile) {
                runCatching {
                    demFile.forEachLine { line ->
                        val w = line.trim().lowercase()
                        if (w.isNotEmpty()) demotedWords.add(w)
                    }
                }
            }
            demotedStamp = curDemStamp
        }
        if (!freqDirty && freqStamp != curFreqStamp) {
            freqEntries.clear()
            freqEntries.putAll(readFreqEntries(freqFile))
            freqStamp = curFreqStamp
        }
    }

    private fun preferCasing(incoming: String, existing: String): String =
        if (incoming.none(Char::isUpperCase) && existing.any(Char::isUpperCase)) existing else incoming

    /** 兼容旧路径：中文 26 键 / 英文单词方案按回车提交生词直接记入常驻库。 */
    @Synchronized
    fun remember(rimeDir: File, text: String) {
        // 删过（排到后面）的词再回车打出来就回到原位。放在最前：下面「和上一个一样就不重复记」会提前返回，
        // 以前那时不会撤销「排到后面」（2026-11-26 appointment 删了以后回车打几遍也回不来）。
        undemote(rimeDir, text)
        // A word, or a word with digits after it (Abc123 + Enter, 11-25).
        if (!STORED.matches(text)) return
        val baseWord = text.trimEnd { it in '0'..'9' }
        if (!isLearnable(baseWord)) {
            // 3 字母纯小写英文词（如 sku、api、sdk）：首次回车先进入观察池（防单次简拼误按回车污染候选），
            // 第 2 次回车再打同一个词自动转正进常驻库并记频；若常驻库已有对应大小写词则保留其大小写并刷新顺位。
            if (baseWord.length == 3 && WORD.matches(baseWord) && text == baseWord) {
                ensureLoaded(rimeDir)
                val memIdx = memoryWords.indexOfFirst { it.equals(text, ignoreCase = true) }
                if (memIdx >= 0) {
                    val existing = memoryWords[memIdx]
                    val chosen = preferCasing(text, existing)
                    if (memIdx != memoryWords.lastIndex || chosen != existing) {
                        memoryWords.removeAt(memIdx)
                        memoryWords.add(chosen)
                        persistNow(rimeDir, memory = true)
                        revisionCounter.incrementAndGet()
                    }
                    bumpFrequency(rimeDir, chosen)
                    return
                }
                val obsIdx = observedWords.indexOfFirst { it.equals(text, ignoreCase = true) }
                if (obsIdx >= 0) {
                    observedWords.removeAt(obsIdx)
                    memoryWords.add(text)
                    while (memoryWords.size > MAX_WORDS) memoryWords.removeAt(0)
                    persistNow(rimeDir, memory = true)
                    revisionCounter.incrementAndGet()
                    bumpFrequency(rimeDir, text)
                } else {
                    observedWords.add(text)
                    while (observedWords.size > MAX_OBSERVED) observedWords.removeAt(0)
                }
            }
            return
        }
        ensureLoaded(rimeDir)
        val idx = memoryWords.indexOfFirst { it.equals(text, ignoreCase = true) }
        val sameTail = memoryWords.lastOrNull() == text
        observedWords.removeAll { it.equals(text, ignoreCase = true) }
        if (!sameTail) {
            if (idx >= 0) memoryWords.removeAt(idx)
            memoryWords.add(text)
            while (memoryWords.size > MAX_WORDS) memoryWords.removeAt(0)
            val memFile = File(rimeDir, FILE_NAME)
            runCatching {
                write(memFile, memoryWords)
                memoryStamp = stampOf(memFile)
                memoryDirty = false
            }
            revisionCounter.incrementAndGet()
        }
        bumpFrequency(rimeDir, text)
    }

    /**
     * 英文直输手打结束一个词（空格/回车/标点）：
     * - 内置词库已有的词记录使用频次与近用顺位（不写入自定义词表，但补全时优先靠前，保留手动大写如 Meta）；
     * - 已经在常驻库中则更新近用顺位与频次；
     * - 在观察池中见过的词直接转正进入常驻库并刷新版本；
     * - 首次见到的生词写入观察池（不阻塞写盘，待后台 flush 或转正时持久化）。
     */
    @Synchronized
    fun recordTypedWord(rimeDir: File, text: String, builtinKnown: Boolean = false): RecordOutcome {
        if (!isObservable(text)) return RecordOutcome.IGNORED
        ensureLoaded(rimeDir)
        val hasInternalUpper = text.drop(1).any(Char::isUpperCase)
        if (builtinKnown && !hasInternalUpper) {
            undemote(rimeDir, text)
            bumpFrequency(rimeDir, text, persistImmediately = false)
            return RecordOutcome.REFRESHED
        }

        val memIdx = memoryWords.indexOfFirst { it.equals(text, ignoreCase = true) }
        if (memIdx >= 0) {
            val existing = memoryWords[memIdx]
            val chosen = preferCasing(text, existing)
            if (memIdx != memoryWords.lastIndex || chosen != existing) {
                memoryWords.removeAt(memIdx)
                memoryWords.add(chosen)
                memoryDirty = true
                if (chosen != existing) revisionCounter.incrementAndGet()
            }
            undemote(rimeDir, chosen)
            bumpFrequency(rimeDir, chosen, persistImmediately = false)
            return RecordOutcome.REFRESHED
        }

        val obsIdx = observedWords.indexOfFirst { it.equals(text, ignoreCase = true) }
        if (obsIdx >= 0) {
            val existing = observedWords.removeAt(obsIdx)
            val chosen = preferCasing(text, existing)
            memoryWords.add(chosen)
            while (memoryWords.size > MAX_WORDS) memoryWords.removeAt(0)
            persistNow(rimeDir, memory = true)
            undemote(rimeDir, chosen)
            revisionCounter.incrementAndGet()
            return RecordOutcome.PROMOTED
        }

        observedWords.add(text)
        while (observedWords.size > MAX_OBSERVED) observedWords.removeAt(0)
        return RecordOutcome.OBSERVED
    }

    /**
     * 用户主动在候选栏点选英文补全候选：
     * - 若该词还在观察池里，或是不在内置词库的新词，立刻转正进常驻库（滑行随之可用）。
     */
    @Synchronized
    fun recordPickedWord(rimeDir: File, text: String, builtinKnown: Boolean = false): RecordOutcome {
        if (!isObservable(text)) return RecordOutcome.IGNORED
        ensureLoaded(rimeDir)

        val memIdx = memoryWords.indexOfFirst { it.equals(text, ignoreCase = true) }
        if (memIdx >= 0) {
            val existing = memoryWords[memIdx]
            val chosen = preferCasing(text, existing)
            if (memIdx != memoryWords.lastIndex || chosen != existing) {
                memoryWords.removeAt(memIdx)
                memoryWords.add(chosen)
                memoryDirty = true
                if (chosen != existing) revisionCounter.incrementAndGet()
            }
            undemote(rimeDir, chosen)
            bumpFrequency(rimeDir, chosen)
            return RecordOutcome.REFRESHED
        }

        val obsIdx = observedWords.indexOfFirst { it.equals(text, ignoreCase = true) }
        if (obsIdx >= 0) {
            val existing = observedWords.removeAt(obsIdx)
            val chosen = preferCasing(text, existing)
            memoryWords.add(chosen)
            while (memoryWords.size > MAX_WORDS) memoryWords.removeAt(0)
            persistNow(rimeDir, memory = true)
            undemote(rimeDir, chosen)
            bumpFrequency(rimeDir, chosen)
            revisionCounter.incrementAndGet()
            return RecordOutcome.PROMOTED
        }

        val hasInternalUpper = text.drop(1).any(Char::isUpperCase)
        if (!builtinKnown || hasInternalUpper) {
            memoryWords.add(text)
            while (memoryWords.size > MAX_WORDS) memoryWords.removeAt(0)
            persistNow(rimeDir, memory = true)
            undemote(rimeDir, text)
            bumpFrequency(rimeDir, text)
            revisionCounter.incrementAndGet()
            return RecordOutcome.PROMOTED
        }
        undemote(rimeDir, text)
        bumpFrequency(rimeDir, text)
        return RecordOutcome.REFRESHED
    }

    /**
     * 点按英文前缀补全：默认仅返回已转正的常驻个人词（[includeObserved] 为 false），
     * 避免单次手滑拼错进入观察池后立刻污染候选推荐或阻断拼写纠错；均按最近使用优先。
     */
    @Synchronized
    fun completions(rimeDir: File, prefix: String, limit: Int, includeObserved: Boolean = false): List<String> {
        if (prefix.isEmpty() || limit <= 0) return emptyList()
        ensureLoaded(rimeDir)
        if (memoryWords.isEmpty() && (!includeObserved || observedWords.isEmpty())) return emptyList()
        val seen = HashSet<String>()
        val result = ArrayList<String>(limit)
        fun collectFrom(source: List<String>) {
            for (i in source.lastIndex downTo 0) {
                val word = source[i]
                if (!word.startsWith(prefix, ignoreCase = true)) continue
                val formatted = formatCompletionCase(word, prefix)
                if (seen.add(formatted.lowercase())) {
                    result.add(formatted)
                    if (result.size >= limit) return
                }
            }
        }
        collectFrom(memoryWords)
        if (includeObserved && result.size < limit) collectFrom(observedWords)
        return result
    }

    /**
     * 最近/高频使用过的英文词补全（涵盖内置词库已打过的词，如 Meta、meeting）：
     * 按最近使用优先，自动跳过已降权词，保留记录的大小写（如手动打过的 Meta）。
     */
    @Synchronized
    fun frequentCompletions(
        rimeDir: File,
        prefix: String,
        limit: Int,
        isBuiltinWord: ((String) -> Boolean)? = null,
    ): List<String> {
        if (prefix.isEmpty() || limit <= 0) return emptyList()
        ensureLoaded(rimeDir)
        if (freqEntries.isEmpty()) return emptyList()
        val memoryLower = if (isBuiltinWord != null) memoryWords.mapTo(HashSet()) { it.lowercase() } else null
        val entries = ArrayList<Map.Entry<String, FreqEntry>>(freqEntries.entries)
        val seen = HashSet<String>()
        val result = ArrayList<String>(limit)
        for (i in entries.lastIndex downTo 0) {
            val (key, entry) = entries[i]
            if (entry.count <= 0 || key in demotedWords) continue
            if (!entry.display.startsWith(prefix, ignoreCase = true)) continue
            // 仅放行内置词库已有词或仍留在 cyime_en_memory.txt 中的自造词，防止外部删词后借频次文件复活。
            if (isBuiltinWord != null && memoryLower != null && key !in memoryLower && !isBuiltinWord(entry.display)) {
                continue
            }
            val formatted = formatCompletionCase(entry.display, prefix)
            if (seen.add(formatted.lowercase())) {
                result.add(formatted)
                if (result.size >= limit) break
            }
        }
        return result
    }

    /** 清理内存观察池中的指定错词（例如该词已被空格/标点自动纠错替换，绝不应留在观察池中）。 */
    @Synchronized
    fun discardObserved(rimeDir: File, text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        ensureLoaded(rimeDir)
        return observedWords.removeAll { it.equals(clean, ignoreCase = true) }
    }

    /** 返回全部已转正的个人英文词快照（最近使用在前），供 App「词库 -> 英文词库」页面安全浏览与管理。 */
    @Synchronized
    fun allWords(rimeDir: File): List<String> {
        ensureLoaded(rimeDir)
        return memoryWords.asReversed().toList()
    }

    /** 在词库管理页手动添加英文自造词（允许 2~40 位字母及可选数字后缀，直接进入常驻库）。 */
    @Synchronized
    fun addWord(rimeDir: File, rawText: String): RenameResult {
        val clean = rawText.trim()
        if (!STORED.matches(clean)) return RenameResult.INVALID
        val lettersOnly = clean.trimEnd { it in '0'..'9' }
        val valid = lettersOnly.any(Char::isUpperCase) || lettersOnly.length >= 3 || clean.length > lettersOnly.length
        if (!valid) return RenameResult.INVALID
        ensureLoaded(rimeDir)
        val existingIdx = memoryWords.indexOfFirst { it.equals(clean, ignoreCase = true) }
        if (existingIdx >= 0 && memoryWords[existingIdx] == clean) return RenameResult.UNCHANGED
        if (existingIdx >= 0) memoryWords.removeAt(existingIdx)
        memoryWords.add(clean)
        while (memoryWords.size > MAX_WORDS) memoryWords.removeAt(0)
        observedWords.removeAll { it.equals(clean, ignoreCase = true) }
        persistNow(rimeDir, memory = true)
        undemote(rimeDir, clean)
        revisionCounter.incrementAndGet()
        return RenameResult.SAVED
    }

    private fun formatCompletionCase(stored: String, typedPrefix: String): String = when {
        typedPrefix.length > 1 && typedPrefix.all(Char::isUpperCase) -> stored.uppercase()
        stored.any(Char::isUpperCase) -> stored
        typedPrefix.firstOrNull()?.isUpperCase() == true -> stored.replaceFirstChar(Char::uppercaseChar)
        else -> stored
    }

    /** 常驻个人英文词列表（最近使用在前，保留原始大小写）。 */
    @Synchronized
    fun promotedWords(rimeDir: File): List<String> {
        ensureLoaded(rimeDir)
        return memoryWords.asReversed().toList()
    }

    /** 词是否在常驻库或观察池中（供长按候选择机判断能否遗忘）。 */
    @Synchronized
    fun contains(rimeDir: File, word: String): Boolean {
        if (!STORED.matches(word)) return false
        ensureLoaded(rimeDir)
        return memoryWords.any { it.equals(word, ignoreCase = true) } ||
            observedWords.any { it.equals(word, ignoreCase = true) }
    }

    @Synchronized
    fun flush(rimeDir: File) {
        val key = dirKey(rimeDir)
        if (cachedDirPath != key) return
        persistNow(rimeDir, memory = memoryDirty, freq = freqDirty)
    }

    private fun persistNow(rimeDir: File, memory: Boolean, freq: Boolean = false) {
        if (memory) {
            val memFile = File(rimeDir, FILE_NAME)
            runCatching {
                write(memFile, memoryWords)
                memoryStamp = stampOf(memFile)
                memoryDirty = false
            }
        }
        if (freq) {
            val freqFile = File(rimeDir, FREQ_FILE_NAME)
            runCatching {
                writeFreqEntries(freqFile, freqEntries)
                freqStamp = stampOf(freqFile)
                freqDirty = false
            }
        }
    }

    /**
     * The word and the digits right before the caret (text before it: "见 Abc123" -> Abc, 123), when the word is one
     * worth remembering ([isLearnable]); null otherwise.
     */
    internal fun wordWithDigits(before: String): Pair<String, String>? {
        val match = WORD_DIGITS.find(before) ?: return null
        val word = match.groupValues[1]
        return if (isLearnable(word)) word to match.groupValues[2] else null
    }

    /**
     * Digits typed right after an English word (Abc, then 1 2 3 on the number row) are kept with it, so typing abc
     * offers Abc123. Each digit extends the newest line (Abc1 -> Abc12 -> Abc123) instead of adding another.
     */
    @Synchronized
    fun rememberWithDigits(rimeDir: File, word: String, digits: String) {
        if (!isLearnable(word) || digits.isEmpty() || digits.length > 12 || digits.any { it !in '0'..'9' }) return
        val token = word + digits
        ensureLoaded(rimeDir)
        val last = memoryWords.lastOrNull()
        if (last == token) return
        if (last != null && last.length > word.length && token.startsWith(last) && last.startsWith(word) &&
            last.drop(word.length).all { it in '0'..'9' }) {
            memoryWords[memoryWords.lastIndex] = token
        } else {
            val idx = memoryWords.indexOfFirst { it.equals(token, ignoreCase = true) }
            if (idx >= 0) memoryWords.removeAt(idx)
            memoryWords.add(token)
            while (memoryWords.size > MAX_WORDS) memoryWords.removeAt(0)
        }
        persistNow(rimeDir, memory = true)
        revisionCounter.incrementAndGet()
        undemote(rimeDir, token)
    }

    /**
     * Any keyboard, any mode (11-25 他：英文直出、九键、14 键里打的 Abc123 也要记住): called after one character that is not a
     * letter went into the document, [before] being the text before the caret with that character last. A digit extends
     * the word right before it (Abc1 -> Abc12, [rememberWithDigits]); a space or a mark ends the word before it, which is
     * remembered when it has digits or a capital after its first letter (iPhone, CyIME, GPT4). Plain words (hello, The)
     * are not: those are dictionary words or a capital at the start of a sentence.
     */
    @Synchronized
    fun rememberTyped(rimeDir: File, before: String) {
        val last = before.lastOrNull() ?: return
        if (last.isLetter()) return
        if (last in '0'..'9') {
            wordWithDigits(before)?.let { (word, digits) -> rememberWithDigits(rimeDir, word, digits) }
            return
        }
        val token = TYPED.find(before.dropLast(1))?.value ?: return
        val word = token.trimEnd { it in '0'..'9' }
        val shaped = token.length > word.length || word.drop(1).any { it.isUpperCase() }
        if (shaped && isLearnable(word) && token.length <= 52) remember(rimeDir, token)
    }

    /** A word, maybe with digits, right at the end: not glued to more letters or digits in front. */
    private val TYPED = Regex("(?<![A-Za-z0-9])[A-Za-z]{2,40}[0-9]{0,12}$")
    /** 已降权/遗忘的内置英文词集合（全小写，供英文直输过滤补全与纠错候选）。 */
    @Synchronized
    fun demotedSet(rimeDir: File): Set<String> {
        ensureLoaded(rimeDir)
        return if (demotedWords.isEmpty()) emptySet() else HashSet(demotedWords)
    }

    /** 是否处于当前进程的纯内存生词观察池（出现过一次的生词降低自动改写倾向，仅提示不自动替换）。 */
    @Synchronized
    fun isObserved(rimeDir: File, text: String): Boolean {
        if (text.isEmpty()) return false
        ensureLoaded(rimeDir)
        return observedWords.any { it.equals(text, ignoreCase = true) }
    }

    /** Long-press delete of a dictionary English word: it stays typable, behind the first four candidates. */
    @Synchronized
    fun demote(rimeDir: File, text: String): Boolean {
        if (!WORD.matches(text)) return false
        ensureLoaded(rimeDir)
        // 若个人记忆里存了不同大小写的同拼写词（如个人存了 Gemini，此时降权内置小写 gemini），保留个人词频次。
        if (memoryWords.none { it.equals(text, ignoreCase = true) && it != text }) {
            clearFrequency(rimeDir, text)
        }
        val file = File(rimeDir, DEMOTED_FILE_NAME)
        val word = text.lowercase()
        return runCatching {
            val lines = if (file.exists()) file.readLines().map { it.trim() } else emptyList()
            if (word !in lines) {
                if (lines.size >= MAX_WORDS) write(file, (lines + word).takeLast(MAX_WORDS)) else file.appendText("$word\n")
            }
            demotedWords.add(word)
            demotedStamp = stampOf(file)
            true
        }.getOrDefault(false)
    }

    /** Typing the word again with Enter brings it back to its dictionary place. */
    @Synchronized
    fun undemote(rimeDir: File, text: String) {
        val file = File(rimeDir, DEMOTED_FILE_NAME)
        if (!file.exists()) return
        runCatching {
            val lines = file.readLines().map { it.trim() }
            val kept = lines.filter { it.isNotEmpty() && !it.equals(text, ignoreCase = true) }
            if (kept.size != lines.size) {
                write(file, kept)
                demotedWords.remove(text.lowercase())
                demotedStamp = stampOf(file)
            }
        }
    }

    /**
     * Long-press delete forgets a remembered/observed English word; false when not found.
     * [exactCase] = true matches exact spelling so forgetting built-in lowercase `gemini`
     * will not wipe a personal capitalized `Gemini`.
     */
    @Synchronized
    fun forget(rimeDir: File, text: String, exactCase: Boolean = false): Boolean {
        if (!STORED.matches(text)) return false
        ensureLoaded(rimeDir)
        val matches: (String) -> Boolean = if (exactCase) { w -> w == text } else { w -> w.equals(text, ignoreCase = true) }
        val removedMem = memoryWords.removeAll(matches)
        val removedObs = observedWords.removeAll(matches)
        if (exactCase && !removedMem && !removedObs) return false
        val hasOtherCasing = memoryWords.any { it.equals(text, ignoreCase = true) } ||
            observedWords.any { it.equals(text, ignoreCase = true) }
        val removedFreq = if (hasOtherCasing) false else clearFrequency(rimeDir, text)
        if (!removedMem && !removedObs && !removedFreq) return false
        persistNow(rimeDir, memory = removedMem)
        if (removedMem) revisionCounter.incrementAndGet()
        return true
    }

    /** 批量遗忘多个英文词条，一次性落盘内存表与词频表，避免循环写盘。 */
    @Synchronized
    fun forgetBatch(rimeDir: File, words: Collection<String>, exactCase: Boolean = true): Int {
        val valid = words.filter { STORED.matches(it) }
        if (valid.isEmpty()) return 0
        ensureLoaded(rimeDir)
        val exactSet = if (exactCase) valid.toHashSet() else emptySet()
        val lowerSet = valid.mapTo(HashSet()) { it.lowercase() }
        val matches: (String) -> Boolean = if (exactCase) { w -> w in exactSet } else { w -> w.lowercase() in lowerSet }
        val beforeMem = memoryWords.size
        val removedMem = memoryWords.removeAll(matches)
        val removedCount = beforeMem - memoryWords.size
        val removedObs = observedWords.removeAll(matches)
        if (exactCase && !removedMem && !removedObs) return 0
        val remainingLower = HashSet<String>(memoryWords.size + observedWords.size)
        memoryWords.forEach { remainingLower.add(it.lowercase()) }
        observedWords.forEach { remainingLower.add(it.lowercase()) }
        var removedFreq = false
        for (lower in lowerSet) {
            if (lower !in remainingLower && freqEntries.remove(lower) != null) {
                removedFreq = true
            }
        }
        if (!removedMem && !removedObs && !removedFreq) return 0
        persistNow(rimeDir, memory = removedMem, freq = removedFreq)
        if (removedMem) revisionCounter.incrementAndGet()
        return removedCount
    }

    private fun readFreqEntries(file: File): LinkedHashMap<String, FreqEntry> {
        val map = LinkedHashMap<String, FreqEntry>()
        if (!file.isFile) return map
        runCatching {
            file.forEachLine { line ->
                val tab = line.indexOf('\t')
                if (tab <= 0) return@forEachLine
                val display = line.substring(0, tab).trim()
                val key = display.lowercase()
                val count = line.substring(tab + 1).trim().toIntOrNull() ?: return@forEachLine
                if (STORED.matches(display) && count > 0) {
                    val prev = map.remove(key)
                    val chosenDisplay = if (prev != null) preferCasing(display, prev.display) else display
                    map[key] = FreqEntry(chosenDisplay, count.coerceAtMost(999))
                }
            }
        }
        return map
    }

    private fun writeFreqEntries(file: File, map: LinkedHashMap<String, FreqEntry>) {
        while (map.size > MAX_WORDS) {
            val iter = map.entries.iterator()
            if (iter.hasNext()) {
                iter.next()
                iter.remove()
            } else break
        }
        write(file, map.values.map { "${it.display}\t${it.count}" })
    }

    @Synchronized
    internal fun bumpFrequency(rimeDir: File, text: String, persistImmediately: Boolean = true) {
        if (!STORED.matches(text)) return
        ensureLoaded(rimeDir)
        val key = text.lowercase()
        val prev = freqEntries.remove(key)
        val nextCount = ((prev?.count ?: 0) + 1).coerceAtMost(999)
        val display = if (prev != null) preferCasing(text, prev.display) else text
        freqEntries[key] = FreqEntry(display, nextCount)
        while (freqEntries.size > MAX_WORDS) {
            val iter = freqEntries.entries.iterator()
            if (iter.hasNext()) {
                iter.next()
                iter.remove()
            } else break
        }
        if (persistImmediately) {
            persistNow(rimeDir, memory = false, freq = true)
        } else {
            freqDirty = true
        }
    }

    @Synchronized
    internal fun clearFrequency(rimeDir: File, text: String): Boolean {
        if (!STORED.matches(text)) return false
        ensureLoaded(rimeDir)
        if (freqEntries.remove(text.lowercase()) == null) return false
        persistNow(rimeDir, memory = false, freq = true)
        return true
    }

    @Synchronized
    internal fun setFrequency(rimeDir: File, text: String, count: Int) {
        if (!STORED.matches(text) || count <= 0) return
        ensureLoaded(rimeDir)
        val key = text.lowercase()
        val prev = freqEntries.remove(key)
        val display = if (prev != null) preferCasing(text, prev.display) else text
        freqEntries[key] = FreqEntry(display, count.coerceAtMost(999))
        persistNow(rimeDir, memory = false, freq = true)
    }

    @Synchronized
    internal fun frequencyOf(rimeDir: File, text: String): Int {
        if (!STORED.matches(text)) return 0
        ensureLoaded(rimeDir)
        return freqEntries[text.lowercase()]?.count ?: 0
    }

    /**
     * 编辑个人记忆英文词（改大小写、修正拼写或附带数字），[allowCreate] 为 true 时也允许编辑内置词库词
     * 并保存为个人记忆（例如内置小写 gemini -> Gemini、api -> API）：
     * - 校验通过后写入并挪到词表末尾（保证近用顺位与前缀补全优先），同时完整保留/合并原有选中频次；
     * - 仅允许合法的可学习英文词（含可选后缀数字），拒绝空串或含空格/符号的输入。
     */
    @Synchronized
    fun rename(rimeDir: File, oldWord: String, newWord: String, allowCreate: Boolean = false): RenameResult {
        val trimmed = newWord.trim()
        if (allowCreate && trimmed == oldWord && STORED.matches(trimmed)) {
            return RenameResult.UNCHANGED
        }
        if (!STORED.matches(trimmed) || !isLearnable(trimmed.trimEnd { it in '0'..'9' })) {
            return RenameResult.INVALID
        }
        ensureLoaded(rimeDir)
        val exactMemIdx = memoryWords.indexOfFirst { it == oldWord }
        val memIdx = if (exactMemIdx >= 0) exactMemIdx
            else if (!allowCreate) memoryWords.indexOfFirst { it.equals(oldWord, ignoreCase = true) }
            else -1
        val exactObsIdx = if (memIdx < 0) observedWords.indexOfFirst { it == oldWord } else -1
        val obsIdx = if (exactObsIdx >= 0) exactObsIdx
            else if (memIdx < 0 && !allowCreate) observedWords.indexOfFirst { it.equals(oldWord, ignoreCase = true) }
            else -1

        val demoteOriginalLowercase = allowCreate &&
            oldWord.none(Char::isUpperCase) &&
            trimmed.equals(oldWord, ignoreCase = true) &&
            trimmed.any(Char::isUpperCase)

        if (memIdx < 0 && obsIdx < 0) {
            if (!allowCreate) return RenameResult.NOT_FOUND
            if (trimmed == oldWord) return RenameResult.UNCHANGED
            val existingSameLower = memoryWords.firstOrNull { it.equals(trimmed, ignoreCase = true) }
            if (existingSameLower == trimmed && memoryWords.lastOrNull() == trimmed) {
                if (demoteOriginalLowercase) demote(rimeDir, oldWord)
                return RenameResult.SAVED
            }
            memoryWords.removeAll { it.equals(trimmed, ignoreCase = true) }
            observedWords.removeAll { it.equals(trimmed, ignoreCase = true) }
            memoryWords.add(trimmed)
            while (memoryWords.size > MAX_WORDS) memoryWords.removeAt(0)
            persistNow(rimeDir, memory = true)
            if (demoteOriginalLowercase) demote(rimeDir, oldWord)
            else if (trimmed.none(Char::isUpperCase)) undemote(rimeDir, trimmed)
            revisionCounter.incrementAndGet()
            return RenameResult.SAVED
        }

        val currentStored = if (memIdx >= 0) memoryWords[memIdx] else observedWords[obsIdx]
        if (currentStored == trimmed) return RenameResult.UNCHANGED

        val oldKey = currentStored.lowercase()
        val newKey = trimmed.lowercase()
        val oldFreq = frequencyOf(rimeDir, currentStored)

        memoryWords.removeAll { it.equals(currentStored, ignoreCase = true) || it.equals(trimmed, ignoreCase = true) }
        observedWords.removeAll { it.equals(oldWord, ignoreCase = true) || it.equals(trimmed, ignoreCase = true) }
        memoryWords.add(trimmed)
        while (memoryWords.size > MAX_WORDS) memoryWords.removeAt(0)
        persistNow(rimeDir, memory = true)

        if (oldKey != newKey) {
            val existingNewFreq = frequencyOf(rimeDir, trimmed)
            clearFrequency(rimeDir, currentStored)
            val mergedFreq = maxOf(oldFreq, existingNewFreq)
            if (mergedFreq > 0) setFrequency(rimeDir, trimmed, mergedFreq)
        }
        if (demoteOriginalLowercase) demote(rimeDir, oldWord)
        else if (trimmed.none(Char::isUpperCase)) undemote(rimeDir, trimmed)
        revisionCounter.incrementAndGet()
        return RenameResult.SAVED
    }

    private fun compactByLowercase(lines: List<String>, maxCount: Int): List<String> {
        val seenLower = HashSet<String>()
        val result = ArrayList<String>()
        for (i in lines.lastIndex downTo 0) {
            val word = lines[i].trim()
            if (!STORED.matches(word)) continue
            if (seenLower.add(word.lowercase())) {
                result.add(word)
                if (result.size >= maxCount) break
            }
        }
        result.reverse()
        return result
    }

    /** Latest spelling of each word last, at most [MAX_WORDS]. */
    internal fun compact(lines: List<String>): List<String> =
        lines.map { it.trim() }.filter { STORED.matches(it) }.asReversed().distinct().take(MAX_WORDS).asReversed()

    private fun write(file: File, words: List<String>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.${java.util.UUID.randomUUID()}.tmp")
        try {
            tmp.writeText(words.joinToString("") { "$it\n" })
            try {
                java.nio.file.Files.move(
                    tmp.toPath(),
                    file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: Exception) {
                java.nio.file.Files.move(
                    tmp.toPath(),
                    file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                )
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }
}
