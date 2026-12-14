package com.kingzcheung.xime.association

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

data class TrieNodeData(
    val children: ByteArray = ByteArray(0),
    val childIndices: IntArray = IntArray(0),
    val word: String? = null,
    val frequency: Int = 0,
    /** 保留原始大小写的展示文本（如 ChatGPT / iPhone / HDMI）；为 null 时等同于小写 [word]。 */
    val displayWord: String? = null,
)

class TrieAssociationEngine {
    private var nodes: Array<TrieNodeData>? = null
    private var singleLetterTopCache: Array<List<AssociationCandidate>?> = arrayOfNulls(26)
    @Volatile private var isInitialized = false

    companion object {
        private const val TAG = "TrieAssociationEngine"
        private const val RIME_ENGLISH_DICT = "rime_ice/cyime_english.dict.yaml"
        private const val FALLBACK_TEXT_FILE = "english.txt"
        private const val CACHE_FILE_NAME = "cyime_en_trie_v3.bin"
        private const val CACHE_MAGIC = 0x54524933 // "TRI3"
        private const val CACHE_VERSION = 3
        private const val SINGLE_LETTER_CACHE_LIMIT = 24
        private var instance: TrieAssociationEngine? = null

        fun getInstance(): TrieAssociationEngine {
            if (instance == null) {
                instance = TrieAssociationEngine()
            }
            return instance!!
        }

        /** 解析 Rime 英文词表或纯词表，按权重降序去重并生成 rank（1 起，越小越常用）。 */
        internal fun parseRimeEnglishDict(lines: Sequence<String>): List<Pair<String, String>> {
            data class Entry(val lower: String, val display: String, val weight: Int, val order: Int)
            val best = LinkedHashMap<String, Entry>(24_000)
            var inBody = false
            var order = 0
            for (raw in lines) {
                val line = raw.trim()
                if (!inBody) {
                    if (line == "...") inBody = true
                    continue
                }
                if (line.isEmpty() || line.startsWith("#")) continue
                val tab1 = line.indexOf('\t')
                if (tab1 <= 0) continue
                val display = line.substring(0, tab1).trim()
                if (display.isEmpty() || !display.all { it in 'a'..'z' || it in 'A'..'Z' }) continue
                val tab2 = line.indexOf('\t', tab1 + 1)
                val code = (if (tab2 > 0) line.substring(tab1 + 1, tab2) else line.substring(tab1 + 1)).trim()
                val lower = display.lowercase(Locale.ROOT)
                if (code != lower) continue
                val weight = if (tab2 > 0) line.substring(tab2 + 1).trim().toIntOrNull() ?: 1 else 1
                val existing = best[lower]
                if (existing == null || weight > existing.weight) {
                    best[lower] = Entry(lower, display, weight, order++)
                }
            }
            return best.values
                .sortedWith(compareByDescending<Entry> { it.weight }.thenBy { it.order })
                .map { it.lower to it.display }
        }
    }

    suspend fun initialize(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (isInitialized) {
            return@withContext true
        }

        try {
            val startTime = System.currentTimeMillis()
            val cacheStamp = com.kingzcheung.xime.BuildConfig.VERSION_CODE.toLong()
            val cacheFile = context.cacheDir?.let { File(it, CACHE_FILE_NAME) }
            var loadedSource = "cache"
            val loadedFromCache = cacheFile != null && loadCacheTrie(cacheFile, cacheStamp)
            if (!loadedFromCache) {
                val (source, entries) = readDictionaryEntries(context)
                loadedSource = source
                buildTrieFromEntries(entries)
                if (cacheFile != null) runCatching { writeCacheTrie(cacheFile, cacheStamp) }
            }
            buildSingleLetterCache()
            isInitialized = true
            val elapsed = System.currentTimeMillis() - startTime
            Log.i(
                TAG,
                "Trie engine initialized in $elapsed ms (${nodes?.size ?: 0} nodes, source=$loadedSource, cache=$loadedFromCache)",
            )
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize trie engine", e)
            false
        }
    }

    private fun readDictionaryEntries(context: Context): Pair<String, List<Pair<String, String>>> {
        val parsed = runCatching {
            context.assets.open(RIME_ENGLISH_DICT).bufferedReader().useLines { parseRimeEnglishDict(it) }
        }.getOrDefault(emptyList())
        if (parsed.isNotEmpty()) return RIME_ENGLISH_DICT to parsed

        val seen = HashSet<String>(12_000)
        val result = ArrayList<Pair<String, String>>(12_000)
        context.assets.open(FALLBACK_TEXT_FILE).bufferedReader().useLines { lines ->
            for (raw in lines) {
                val word = raw.trim().lowercase(Locale.ROOT)
                if (word.isNotEmpty() && word.all { it in 'a'..'z' } && seen.add(word)) {
                    result.add(word to word)
                }
            }
        }
        return FALLBACK_TEXT_FILE to result
    }

    private fun buildTrieFromEntries(entries: List<Pair<String, String>>) {
        val tempChildren = ArrayList<ByteArray>(entries.size * 2)
        val tempIndices = ArrayList<IntArray>(entries.size * 2)
        val tempWords = ArrayList<String?>(entries.size * 2)
        val tempDisplays = ArrayList<String?>(entries.size * 2)
        val tempFreqs = ArrayList<Int>(entries.size * 2)

        tempChildren.add(ByteArray(0))
        tempIndices.add(IntArray(0))
        tempWords.add(null)
        tempDisplays.add(null)
        tempFreqs.add(0)

        fun getOrCreateChild(parentIdx: Int, char: Char): Int {
            val pChildren = tempChildren[parentIdx]
            val pIndices = tempIndices[parentIdx]
            val charByte = char.code.toByte()

            for (i in pChildren.indices) {
                if (pChildren[i] == charByte) return pIndices[i]
            }

            val newIdx = tempChildren.size
            tempChildren.add(ByteArray(0))
            tempIndices.add(IntArray(0))
            tempWords.add(null)
            tempDisplays.add(null)
            tempFreqs.add(0)

            val newChildren = ByteArray(pChildren.size + 1)
            val newIndices = IntArray(pIndices.size + 1)
            pChildren.copyInto(newChildren)
            pIndices.copyInto(newIndices)
            newChildren[pChildren.size] = charByte
            newIndices[pIndices.size] = newIdx

            tempChildren[parentIdx] = newChildren
            tempIndices[parentIdx] = newIndices
            return newIdx
        }

        entries.forEachIndexed { idx, (lower, display) ->
            var current = 0
            for (char in lower) {
                current = getOrCreateChild(current, char)
            }
            if (tempWords[current] == null) {
                tempWords[current] = lower
                tempDisplays[current] = if (display != lower) display else null
                tempFreqs[current] = idx + 1
            }
        }

        nodes = Array(tempChildren.size) { i ->
            TrieNodeData(tempChildren[i], tempIndices[i], tempWords[i], tempFreqs[i], tempDisplays[i])
        }
    }

    private fun loadCacheTrie(cacheFile: File, expectedSourceSize: Long): Boolean {
        if (expectedSourceSize <= 0L || !cacheFile.isFile) return false
        return runCatching {
            val bytes = cacheFile.readBytes()
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            if (buffer.int != CACHE_MAGIC) return false
            if (buffer.get().toInt() != CACHE_VERSION) return false
            if (buffer.long != expectedSourceSize) return false
            val nodeCount = buffer.int
            if (nodeCount <= 0) return false
            val loaded = Array(nodeCount) {
                val childCount = buffer.get().toInt() and 0xFF
                val children = ByteArray(childCount)
                val childIndices = IntArray(childCount)
                for (j in 0 until childCount) {
                    children[j] = buffer.get()
                    childIndices[j] = buffer.int
                }
                val flags = buffer.get().toInt() and 0xFF
                var word: String? = null
                var displayWord: String? = null
                var freq = 0
                if ((flags and 1) != 0) {
                    val wordLen = buffer.get().toInt() and 0xFF
                    val wordBytes = ByteArray(wordLen)
                    buffer.get(wordBytes)
                    word = String(wordBytes, Charsets.UTF_8)
                    if ((flags and 2) != 0) {
                        val dispLen = buffer.get().toInt() and 0xFF
                        val dispBytes = ByteArray(dispLen)
                        buffer.get(dispBytes)
                        displayWord = String(dispBytes, Charsets.UTF_8)
                    }
                    freq = buffer.int
                }
                TrieNodeData(children, childIndices, word, freq, displayWord)
            }
            nodes = loaded
            true
        }.getOrDefault(false)
    }

    private fun writeCacheTrie(cacheFile: File, sourceSize: Long) {
        val currentNodes = nodes ?: return
        if (sourceSize <= 0L) return
        val tmp = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
        DataOutputStream(BufferedOutputStream(tmp.outputStream(), 32 * 1024)).use { out ->
            fun writeIntLE(v: Int) {
                out.write(v and 0xFF)
                out.write((v ushr 8) and 0xFF)
                out.write((v ushr 16) and 0xFF)
                out.write((v ushr 24) and 0xFF)
            }
            fun writeLongLE(v: Long) {
                writeIntLE(v.toInt())
                writeIntLE((v ushr 32).toInt())
            }
            writeIntLE(CACHE_MAGIC)
            out.write(CACHE_VERSION)
            writeLongLE(sourceSize)
            writeIntLE(currentNodes.size)
            for (node in currentNodes) {
                out.write(node.children.size)
                for (j in node.children.indices) {
                    out.write(node.children[j].toInt() and 0xFF)
                    writeIntLE(node.childIndices[j])
                }
                val w = node.word
                if (w != null) {
                    val d = node.displayWord
                    out.write(if (d != null) 3 else 1)
                    val wBytes = w.toByteArray(Charsets.UTF_8)
                    out.write(wBytes.size)
                    out.write(wBytes)
                    if (d != null) {
                        val dBytes = d.toByteArray(Charsets.UTF_8)
                        out.write(dBytes.size)
                        out.write(dBytes)
                    }
                    writeIntLE(node.frequency)
                } else {
                    out.write(0)
                }
            }
        }
        if (!tmp.renameTo(cacheFile)) {
            cacheFile.delete()
            tmp.renameTo(cacheFile)
        }
    }

    private fun buildSingleLetterCache() {
        val trie = nodes ?: return
        val cache = arrayOfNulls<List<AssociationCandidate>>(26)
        val root = trie.firstOrNull() ?: return
        for (i in root.children.indices) {
            val ch = (root.children[i].toInt() and 0xFF).toChar()
            if (ch !in 'a'..'z') continue
            val collected = ArrayList<AssociationCandidate>(512)
            collectWords(root.childIndices[i], collected)
            cache[ch - 'a'] = collected.sortedBy { it.score }.take(SINGLE_LETTER_CACHE_LIMIT)
        }
        singleLetterTopCache = cache
    }

    suspend fun predict(prefix: String, topK: Int = 5): List<AssociationCandidate> = withContext(Dispatchers.Default) {
        predictSync(prefix, topK)
    }

    internal fun predictSync(prefix: String, topK: Int = 5): List<AssociationCandidate> {
        if (!isInitialized || prefix.isEmpty() || nodes == null) {
            return emptyList()
        }

        val normalizedPrefix = prefix.lowercase(Locale.ROOT)
        val ranked = if (normalizedPrefix.length == 1 && normalizedPrefix[0] in 'a'..'z' && topK <= SINGLE_LETTER_CACHE_LIMIT) {
            singleLetterTopCache[normalizedPrefix[0] - 'a']?.take(topK).orEmpty()
        } else {
            val startIdx = findNode(normalizedPrefix)
            if (startIdx < 0) return emptyList()
            val candidates = mutableListOf<AssociationCandidate>()
            collectWords(startIdx, candidates)
            candidates.sortedBy { it.score }.take(topK)
        }
        if (prefix == normalizedPrefix) return ranked
        val allCaps = prefix.length > 1 && prefix.all { it.isUpperCase() }
        val firstCap = prefix[0].isUpperCase()
        return ranked.map { candidate ->
            val formatted = when {
                allCaps -> candidate.text.uppercase(Locale.ROOT)
                candidate.text.any(Char::isUpperCase) -> candidate.text
                firstCap -> candidate.text.replaceFirstChar { it.uppercaseChar() }
                else -> prefix + candidate.text.substring(normalizedPrefix.length)
            }
            candidate.copy(text = formatted)
        }
    }

    private fun findNode(prefix: String): Int {
        var current = 0
        for (char in prefix) {
            val node = nodes!![current]
            val charByte = char.code.toByte()
            var found = -1
            for (i in node.children.indices) {
                if (node.children[i] == charByte) {
                    found = node.childIndices[i]
                    break
                }
            }
            if (found < 0) return -1
            current = found
        }
        return current
    }

    private fun collectWords(nodeIdx: Int, candidates: MutableList<AssociationCandidate>) {
        val node = nodes!![nodeIdx]

        val word = node.word
        if (word != null) {
            candidates.add(AssociationCandidate(node.displayWord ?: word, node.frequency.toFloat()))
        }

        for (childIdx in node.childIndices) {
            collectWords(childIdx, candidates)
        }
    }

    fun isInitialized(): Boolean = isInitialized

    fun containsWord(word: String): Boolean {
        val trie = nodes ?: return false
        if (!isInitialized || word.isEmpty()) return false
        val idx = findNode(word.lowercase(Locale.ROOT))
        return idx >= 0 && trie[idx].word != null
    }

    internal suspend fun spellCorrect(
        typed: String,
        topK: Int = 5,
        neighborMapEncoded: String? = null,
        previousWord: String? = null,
        bigrams: com.kingzcheung.xime.glide.EnglishBigrams? = null,
        displayFormatter: ((String) -> String)? = null,
    ): List<SpellCorrectionCandidate> = withContext(Dispatchers.Default) {
        spellCorrectSync(typed, topK, neighborMapEncoded, previousWord, bigrams, displayFormatter)
    }

    internal fun spellCorrectSync(
        typed: String,
        topK: Int = 5,
        neighborMapEncoded: String? = null,
        previousWord: String? = null,
        bigrams: com.kingzcheung.xime.glide.EnglishBigrams? = null,
        displayFormatter: ((String) -> String)? = null,
    ): List<SpellCorrectionCandidate> {
        val trie = nodes ?: return emptyList()
        if (!isInitialized || typed.isEmpty()) return emptyList()
        return EnglishSpellCorrector.correct(
            nodes = trie,
            typed = typed,
            limit = topK,
            neighborMapEncoded = neighborMapEncoded,
            previousWord = previousWord,
            bigrams = bigrams,
            displayFormatter = displayFormatter,
        )
    }

    fun release() {
        nodes = null
        singleLetterTopCache = arrayOfNulls(26)
        isInitialized = false
    }
}
