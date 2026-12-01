package com.kingzcheung.xime.radical

import android.content.Context
import android.graphics.Paint
import android.util.Log
import com.kingzcheung.xime.settings.DoublePinyinScheme
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Arrays
import java.util.concurrent.ConcurrentHashMap

/** 拼字输入单条候选（含带声调拼音注释与全拼部件拆分）。 */
data class RadicalCandidate(
    val text: String,
    val comment: String,
    val fullDottedCode: String = "",
)

/**
 * 内存版「拼字输入」查字引擎：
 * - 直接读取内置 `rime_ice/radical_pinyin.dict.yaml`（部件拆字表）与 `handwriting/hanzi_pinyin.tsv`（带声调读音）；
 * - 支持全拼部件（如 `nvzi` → 好、`huohuo` → 炎）与任意双拼方案（如首道双拼 `hoho` → 炎、`hohoho` → 焱）；
 * - 候选输出前按 `Paint.hasGlyph` 过滤当前手机字体无法渲染的框框字（tofu □）并缓存结果。
 */
object RadicalLookupEngine {
    private const val TAG = "RadicalLookupEngine"
    private const val RADICAL_DICT_ASSET = "rime_ice/radical_pinyin.dict.yaml"
    private const val HANZI_PINYIN_ASSET = "handwriting/hanzi_pinyin.tsv"
    private const val MAX_READINGS_SHOWN = 2
    private const val PREFIX_SCAN_KEY_LIMIT = 400

    private data class RawEntry(
        val text: String,
        val dottedCode: String,
        val weight: Int,
    )

    private data class IndexedEntry(
        val text: String,
        val dottedCode: String,
        val fullDottedCode: String,
        val weight: Int,
    )

    private class CodeIndex(
        val exact: HashMap<String, ArrayList<IndexedEntry>>,
        val sortedKeys: Array<String>,
    )

    private class CachedSchemeIndex(
        val scheme: DoublePinyinScheme,
        val index: CodeIndex,
    )

    private class CachedReverseMap(
        val scheme: DoublePinyinScheme,
        val map: Map<String, String>,
    )

    private val loadLock = Any()
    @Volatile private var rawEntries: List<RawEntry>? = null
    @Volatile private var pinyinMap: Map<String, String> = emptyMap()
    @Volatile private var fullIndex: CodeIndex? = null
    private val schemeIndexes = ConcurrentHashMap<String, CachedSchemeIndex>()
    private val schemeReverseMaps = ConcurrentHashMap<String, CachedReverseMap>()

    private val glyphLock = Any()
    private val glyphPaint: Paint? by lazy { runCatching { Paint() }.getOrNull() }
    private val glyphCache = ConcurrentHashMap<String, Boolean>()

    /** 在后台预热词典（可选）；多次调用无开销。 */
    fun preload(context: Context, scheme: DoublePinyinScheme? = null) {
        ensureLoaded(context.applicationContext)
        if (scheme != null) {
            getOrBuildSchemeIndex(scheme)
        }
    }

    /** 清空按方案缓存的双拼索引（用户编辑自定义双拼键位后调用）。 */
    fun invalidateSchemeCache(schemeId: String? = null) {
        if (schemeId == null) {
            schemeIndexes.clear()
            schemeReverseMaps.clear()
        } else {
            schemeIndexes.remove(schemeId)
            schemeReverseMaps.remove(schemeId)
        }
    }

    /**
     * 拼字编码展示，与普通打字编码显示逻辑保持一致：
     * - 双拼且「双拼编码显示全拼」开启（`rawDoublePinyinPreedit == false`）：按双拼键位展开成全拼并以 `'` 分隔（如首道 `hoho` → `huo'huo`）；
     * - 双拼且「双拼编码显示全拼」关闭（`rawDoublePinyinPreedit == true`）：保留双拼原码并按两键以 `'` 分隔（如 `ho'ho`）；
     * - 全拼：按首选候选的全拼部件边界以 `'` 分隔（如 `huo'huo`、`nv'zi`）。
     */
    fun formatPreedit(
        rawInput: String,
        scheme: DoublePinyinScheme?,
        rawDoublePinyinPreedit: Boolean = true,
        topFullDottedCode: String? = null,
    ): String {
        if (rawInput.isEmpty()) return rawInput
        if (scheme == null) {
            if ('\'' in rawInput || topFullDottedCode.isNullOrEmpty()) return rawInput
            val flatTop = topFullDottedCode.replace("'", "")
            if (!flatTop.startsWith(rawInput)) return rawInput
            val sb = StringBuilder(rawInput.length + 4)
            var matched = 0
            for (ch in topFullDottedCode) {
                if (ch == '\'') {
                    if (matched in 1 until rawInput.length) sb.append('\'')
                } else {
                    if (matched >= rawInput.length) break
                    sb.append(rawInput[matched++])
                }
            }
            return sb.toString()
        }

        // 双拼：按显式 `'` 切段，每段按两键一组切分
        val tokens = ArrayList<String>(rawInput.length / 2 + 2)
        val rawSegments = rawInput.split('\'')
        for (seg in rawSegments) {
            if (seg.isEmpty()) continue
            var i = 0
            while (i < seg.length) {
                val end = minOf(i + 2, seg.length)
                tokens.add(seg.substring(i, end))
                i = end
            }
        }
        if (tokens.isEmpty()) return rawInput
        if (rawDoublePinyinPreedit) {
            return tokens.joinToString("'")
        }

        val reverseMap = getOrBuildReverseMap(scheme)
        val topSyls = topFullDottedCode?.takeIf { it.isNotEmpty() }?.split('\'').orEmpty()
        val specialInitialByKey = HashMap<Char, String>(4).apply {
            for ((initial, key) in scheme.initials) put(key, initial)
        }
        val expanded = tokens.mapIndexed { idx, tok ->
            if (tok.length == 2) {
                val normalized = normalizeDoublePinyinUmlaut(tok, scheme)
                val topSyl = topSyls.getOrNull(idx)
                if (topSyl != null && scheme.code(topSyl) == normalized) {
                    topSyl
                } else {
                    reverseMap[normalized] ?: reverseMap[tok] ?: tok
                }
            } else {
                specialInitialByKey[tok[0]] ?: tok
            }
        }
        return expanded.joinToString("'")
    }

    private fun getOrBuildReverseMap(scheme: DoublePinyinScheme): Map<String, String> {
        schemeReverseMaps[scheme.id]?.takeIf { it.scheme == scheme }?.let { return it.map }
        return schemeReverseMaps.compute(scheme.id) { _, existing ->
            if (existing != null && existing.scheme == scheme) return@compute existing
            val map = LinkedHashMap<String, String>(512)
            for ((syl, code) in scheme.zero) {
                map.putIfAbsent(code, syl)
            }
            for (syl in DoublePinyinScheme.SYLLABLES) {
                if (syl in scheme.zero) continue
                scheme.code(syl)?.let { map.putIfAbsent(it, syl) }
            }
            CachedReverseMap(scheme, map)
        }!!.map
    }

    /**
     * 查询部件拼字候选。
     * @param rawInput 用户输入的部件编码（小写字母，可选 `'` 分隔，微软/搜狗双拼允许 `;`）
     * @param scheme 当前双拼方案；为 null 时按全拼部件匹配
     * @param limit 最多返回条数
     */
    fun lookup(
        context: Context,
        rawInput: String,
        scheme: DoublePinyinScheme?,
        limit: Int = 60,
    ): List<RadicalCandidate> {
        if (rawInput.isEmpty() || limit <= 0) return emptyList()
        ensureLoaded(context.applicationContext)
        val index = if (scheme != null) getOrBuildSchemeIndex(scheme) else (fullIndex ?: return emptyList())

        val allowSemi = scheme?.usesSemicolon == true
        val cleaned = buildString(rawInput.length) {
            for (ch in rawInput) {
                val c = ch.lowercaseChar()
                if (c in 'a'..'z' || c == '\'' || (allowSemi && c == ';')) append(c)
            }
        }
        val stripped = cleaned.replace("'", "")
        if (stripped.isEmpty()) return emptyList()

        val query = if (scheme != null) normalizeDoublePinyinUmlaut(stripped, scheme) else stripped
        val hasExplicitSep = '\'' in cleaned
        val explicitDotted = if (hasExplicitSep && scheme != null) {
            cleaned.split('\'').filter { it.isNotEmpty() }
                .joinToString("'") { normalizeDoublePinyinUmlaut(it, scheme) }
        } else cleaned

        val seen = HashSet<String>(limit * 2)
        val out = ArrayList<RadicalCandidate>(limit)
        val readings = pinyinMap

        fun tryAdd(entry: IndexedEntry): Boolean {
            if (entry.text in seen) return false
            if (!canRenderGlyph(entry.text)) return false
            seen.add(entry.text)
            out.add(RadicalCandidate(entry.text, readings[entry.text].orEmpty(), entry.fullDottedCode))
            return out.size >= limit
        }

        // 1. 精确匹配优先（带显式 ' 分隔时，边界完全吻合的排最前）
        val exactHits = index.exact[query]
        if (exactHits != null) {
            if (hasExplicitSep) {
                for (entry in exactHits) {
                    if (entry.dottedCode == explicitDotted && tryAdd(entry)) return out
                }
            }
            for (entry in exactHits) {
                if (tryAdd(entry)) return out
            }
        }

        // 2. 前缀补全：边输边看（如打 hoho 先出「炎」，后面紧跟「焱」「燚」）
        val keys = index.sortedKeys
        var pos = Arrays.binarySearch(keys, query)
        if (pos < 0) pos = -(pos + 1)
        val prefixCandidates = ArrayList<Pair<Int, IndexedEntry>>()
        var scannedKeys = 0
        while (pos < keys.size && scannedKeys < PREFIX_SCAN_KEY_LIMIT) {
            val k = keys[pos]
            if (!k.startsWith(query)) break
            if (k.length > query.length) {
                val entries = index.exact[k]
                if (entries != null) {
                    // 每个前缀键只取权重最高的若干条，避免单个长前缀塞满候选池
                    val takeCount = minOf(entries.size, 8)
                    for (j in 0 until takeCount) {
                        val e = entries[j]
                        if (e.text !in seen) {
                            prefixCandidates.add(k.length to e)
                        }
                    }
                }
            }
            scannedKeys++
            pos++
        }
        if (prefixCandidates.isNotEmpty()) {
            prefixCandidates.sortWith(
                compareByDescending<Pair<Int, IndexedEntry>> { it.second.text in readings }
                    .thenByDescending { it.second.text.length == 1 }
                    .thenByDescending { it.second.weight }
                    .thenBy { it.first }
            )
            for ((_, entry) in prefixCandidates) {
                if (tryAdd(entry)) return out
            }
        }
        return out
    }

    /** 双拼下把 jv/qv/xv/yv 归一到 ju/qu/xu/yu（仅当该方案 ü 与 u 不同键且不冲突时，同 DoublePinyinScheme.umlautInitials）。 */
    private fun normalizeDoublePinyinUmlaut(code: String, scheme: DoublePinyinScheme): String {
        val vKey = scheme.finals["v"] ?: return code
        val uKey = scheme.finals["u"] ?: return code
        if (vKey == uKey || code.length < 2) return code
        var changed = false
        val chars = code.toCharArray()
        var i = 0
        while (i + 1 < chars.size) {
            val c0 = chars[i]
            val c1 = chars[i + 1]
            if (c1 == vKey && (c0 == 'j' || c0 == 'q' || c0 == 'x' || c0 == 'y')) {
                val juCode = scheme.code("${c0}u")
                if (juCode != null && juCode.length == 2 && juCode[0] == c0 && juCode[1] == uKey) {
                    chars[i + 1] = uKey
                    changed = true
                }
            }
            i += 2
        }
        return if (changed) String(chars) else code
    }

    private fun canRenderGlyph(text: String): Boolean {
        glyphCache[text]?.let { return it }
        val paint = glyphPaint ?: return true
        val ok = synchronized(glyphLock) {
            runCatching { paint.hasGlyph(text) }.getOrDefault(true)
        }
        glyphCache[text] = ok
        return ok
    }

    private fun ensureLoaded(context: Context) {
        if (rawEntries != null && fullIndex != null) return
        synchronized(loadLock) {
            if (rawEntries != null && fullIndex != null) return
            val t0 = System.currentTimeMillis()
            val readings = loadPinyinMap(context)
            val entries = loadRadicalEntries(context)
            pinyinMap = readings
            rawEntries = entries
            fullIndex = buildIndex(entries) { it.dottedCode.replace("'", "") to it.dottedCode }
            Log.i(TAG, "Loaded ${entries.size} radical entries & ${readings.size} tone readings in ${System.currentTimeMillis() - t0}ms")
        }
    }

    private fun getOrBuildSchemeIndex(scheme: DoublePinyinScheme): CodeIndex {
        schemeIndexes[scheme.id]?.takeIf { it.scheme == scheme }?.let { return it.index }
        val entries = rawEntries ?: return CodeIndex(HashMap(), emptyArray())
        return schemeIndexes.compute(scheme.id) { _, existing ->
            if (existing != null && existing.scheme == scheme) return@compute existing
            val sylCache = HashMap<String, String>(512)
            fun encodeSyllable(syl: String): String = sylCache.getOrPut(syl) {
                scheme.code(syl) ?: syl
            }
            val built = buildIndex(entries) { raw ->
                val dotted = raw.dottedCode
                if ('\'' !in dotted) {
                    val c = encodeSyllable(dotted)
                    c to c
                } else {
                    val flat = StringBuilder(dotted.length)
                    val sep = StringBuilder(dotted.length)
                    var start = 0
                    while (start <= dotted.length) {
                        val end = dotted.indexOf('\'', start).let { if (it < 0) dotted.length else it }
                        if (end > start) {
                            val enc = encodeSyllable(dotted.substring(start, end))
                            if (sep.isNotEmpty()) sep.append('\'')
                            sep.append(enc)
                            flat.append(enc)
                        }
                        start = end + 1
                    }
                    flat.toString() to sep.toString()
                }
            }
            CachedSchemeIndex(scheme, built)
        }!!.index
    }

    private inline fun buildIndex(
        entries: List<RawEntry>,
        encode: (RawEntry) -> Pair<String, String>,
    ): CodeIndex {
        val readings = pinyinMap
        val exact = HashMap<String, ArrayList<IndexedEntry>>(entries.size / 2)
        for (raw in entries) {
            val (flat, dotted) = encode(raw)
            if (flat.isEmpty()) continue
            exact.getOrPut(flat) { ArrayList(2) }.add(IndexedEntry(raw.text, dotted, raw.dottedCode, raw.weight))
        }
        val entryOrder = compareByDescending<IndexedEntry> { it.weight }
            .thenByDescending { it.text in readings }
            .thenByDescending { it.text.length == 1 }
        for ((_, list) in exact) {
            if (list.size > 1) {
                list.sortWith(entryOrder)
            }
        }
        val keys = exact.keys.toTypedArray()
        Arrays.sort(keys)
        return CodeIndex(exact, keys)
    }

    private fun loadRadicalEntries(context: Context): List<RawEntry> {
        val out = ArrayList<RawEntry>(135_000)
        try {
            context.assets.open(RADICAL_DICT_ASSET).use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8), 32 * 1024).use { reader ->
                    var inBody = false
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (!inBody) {
                            if (line.trim() == "...") inBody = true
                            continue
                        }
                        if (line.isEmpty() || line[0] == '#') continue
                        val t1 = line.indexOf('\t')
                        if (t1 <= 0) continue
                        val text = line.substring(0, t1).trim()
                        if (text.isEmpty()) continue
                        val t2 = line.indexOf('\t', t1 + 1)
                        val code = (if (t2 < 0) line.substring(t1 + 1) else line.substring(t1 + 1, t2)).trim()
                        if (code.isEmpty()) continue
                        val weight = if (t2 >= 0) line.substring(t2 + 1).trim().toIntOrNull() ?: 0 else 0
                        out.add(RawEntry(text, code, weight))
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load $RADICAL_DICT_ASSET", e)
        }
        return out
    }

    private fun loadPinyinMap(context: Context): Map<String, String> {
        val map = HashMap<String, String>(32_000)
        try {
            context.assets.open(HANZI_PINYIN_ASSET).use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8), 16 * 1024).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        val tab = line.indexOf('\t')
                        if (tab <= 0) continue
                        val ch = line.substring(0, tab)
                        val raw = line.substring(tab + 1).trim()
                        if (raw.isEmpty()) continue
                        val formatted = formatReadings(raw)
                        if (formatted.isNotEmpty()) map[ch] = formatted
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load $HANZI_PINYIN_ASSET", e)
        }
        return map
    }

    private fun formatReadings(raw: String): String {
        val firstSlash = raw.indexOf('/')
        if (firstSlash < 0) return raw
        val secondSlash = raw.indexOf('/', firstSlash + 1)
        return if (secondSlash < 0) raw else raw.substring(0, secondSlash)
    }
}
