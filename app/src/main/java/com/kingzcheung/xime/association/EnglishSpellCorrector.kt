package com.kingzcheung.xime.association

import com.kingzcheung.xime.glide.EnglishBigrams
import kotlin.math.ln
import kotlin.math.min

/**
 * 英文拼写纠错候选：
 * - [word]：已还原大小写与撇号缩写的展示文本（如 `hello`、`don't`、`in the`）
 * - [canonical]：小写规范词（用于去重与上下文比对）
 * - [editCost]：键位加权编辑代价（越小越接近用户输入）
 * - [totalScore]：空间编辑代价 + 词频/双词语言模型联合得分（越小越靠前）
 * - [rank]：词表排名（越小越常用；拆词取两侧最差排名）
 * - [isSplit]：是否为漏空格 / 误触空格附近键的拆词建议
 */
data class SpellCorrectionCandidate(
    val word: String,
    val canonical: String,
    val editCost: Float,
    val totalScore: Float,
    val rank: Int,
    val isSplit: Boolean = false,
)

/**
 * Gboard 风格轻量英文纠错引擎（纯离线、直接复用内存中的 [TrieNodeData] 前缀树与 [EnglishBigrams]）：
 * 1. **键位加权 Damerau-Levenshtein Trie 剪枝搜索**：
 *    - 物理邻键误触（`hellp -> hello`、`gppd -> good`）代价最低（`0.55`）
 *    - 相邻两字母打反（`teh -> the`、`wrold -> world`、`recieve -> receive`）代价次低（`0.65`）
 *    - 重叠字母漏打/多打（`helo -> hello`、`helllo -> hello`）代价较低（`0.75`）
 *    - 普通插入/删除（`beutiful -> beautiful`）代价 `1.00`，非邻键替换 `1.25`
 * 2. **漏空格 / 空格误触拆词**：
 *    - `inthe -> in the`、`goodmorning -> good morning`、`inbthe -> in the`
 * 3. **空间代价 + 词频 / 双词上下文联合排序**：
 *    - 有前词与 [EnglishBigrams] 时使用 `-ln P(word | prev)`，否则使用词表排名对数先验。
 */
internal object EnglishSpellCorrector {
    private const val COST_NEIGHBOR_SUB = 0.55f
    private const val COST_TRANSPOSITION = 0.65f
    private const val COST_DOUBLE_CHAR = 0.75f
    private const val COST_INSERT_DELETE = 1.00f
    private const val COST_NON_NEIGHBOR_SUB = 1.25f
    private const val COST_SPLIT_MISSING_SPACE = 0.82f
    private const val COST_SPLIT_SPACE_SLIP = 0.96f
    private const val COST_PREFIX_EXTRA_CHAR = 0.32f

    /** 空间编辑代价权重（换算为 nat 级别与语言模型相加）。 */
    private const val EDIT_WEIGHT = 4.8f
    private const val MAX_TYPED_LENGTH = 24
    private const val MAX_PREFIX_EXTRA_CHARS = 3
    private const val MAX_VISITED_NODES = 12_000

    /** 标准 QWERTY 邻键表，作为未测量真实键帽坐标时的默认兜底。 */
    private const val DEFAULT_QWERTY_NEIGHBORS =
        "a:qwsz;b:vghn;c:xdfv;d:serfcx;e:wsdr;f:drtgvc;g:ftyhbv;h:gyujnb;i:ujko;j:huikmn;" +
            "k:jiolm;l:kop;m:njk;n:bhjm;o:iklp;p:ol;q:wa;r:edft;s:awedxz;t:rfgy;u:yhji;" +
            "v:cfgb;w:qase;x:zsdc;y:tghu;z:asx"

    private const val SPACE_SLIP_KEYS = "cvbnm"

    private val defaultNeighborMasks: IntArray = parseNeighborMasks(DEFAULT_QWERTY_NEIGHBORS)

    @Volatile private var cachedEncodedNeighbors: String = ""
    @Volatile private var cachedNeighborMasks: IntArray = defaultNeighborMasks

    /** 将 [com.kingzcheung.xime.keyboard.encodeLetterNeighbors] 编码解析为 26 位邻键位掩码。 */
    fun parseNeighborMasks(encoded: String): IntArray {
        val masks = IntArray(26)
        if (encoded.isBlank()) return masks
        for (entry in encoded.split(';')) {
            if (entry.length < 3 || entry[1] != ':') continue
            // 跳过合并键的大写协议码邻接项，26 键英文拼写纠错只读取小写字母键邻接。
            val key = entry[0]
            if (key !in 'a'..'z') continue
            var mask = 0
            for (i in 2 until entry.length) {
                val neighbor = entry[i]
                if (neighbor in 'a'..'z' && neighbor != key) {
                    mask = mask or (1 shl (neighbor - 'a'))
                }
            }
            masks[key - 'a'] = mask
        }
        return masks
    }

    private fun resolveNeighborMasks(encoded: String?): IntArray {
        val raw = encoded?.trim().orEmpty()
        if (raw.isEmpty()) return defaultNeighborMasks
        if (raw == cachedEncodedNeighbors) return cachedNeighborMasks
        val parsed = parseNeighborMasks(raw)
        if (parsed.all { it == 0 }) return defaultNeighborMasks
        cachedEncodedNeighbors = raw
        cachedNeighborMasks = parsed
        return parsed
    }

    private fun isNeighbor(masks: IntArray, a: Char, b: Char): Boolean {
        if (a !in 'a'..'z' || b !in 'a'..'z') return false
        return (masks[a - 'a'] and (1 shl (b - 'a'))) != 0
    }

    /** 根据输入词长度给出最大允许编辑预算，短词收紧防误纠、长词适度放宽。 */
    internal fun maxEditBudget(length: Int): Float = when {
        length <= 1 -> 0f
        length == 2 -> 0.70f
        length <= 4 -> 1.35f
        length <= 7 -> 1.85f
        else -> 2.10f
    }

    /**
     * 在给定 [nodes] 前缀树上为 [typed] 生成按综合代价排序的纠错候选。
     *
     * @param nodes [TrieAssociationEngine] 的前缀树节点数组
     * @param typed 用户当前输入的英文词（保留原始大小写）
     * @param limit 最多返回条数
     * @param neighborMapEncoded 当前键盘测量的邻键编码（可为空，为空时使用默认 QWERTY）
     * @param previousWord 光标前一个英文词（可为空，有值且提供 [bigrams] 时参与上下文重排）
     * @param bigrams 可选英文双词语言模型
     * @param displayFormatter 可选缩写展示转换（如 `dont -> don't`、`im -> I'm`）
     */
    fun correct(
        nodes: Array<TrieNodeData>,
        typed: String,
        limit: Int = 5,
        neighborMapEncoded: String? = null,
        previousWord: String? = null,
        bigrams: EnglishBigrams? = null,
        displayFormatter: ((String) -> String)? = null,
    ): List<SpellCorrectionCandidate> {
        if (nodes.isEmpty() || limit <= 0 || typed.length < 2 || typed.length > MAX_TYPED_LENGTH) {
            return emptyList()
        }
        val lower = typed.lowercase()
        if (!lower.all { it in 'a'..'z' }) return emptyList()

        val maxBudget = maxEditBudget(lower.length)
        if (maxBudget <= 0f) return emptyList()

        val masks = resolveNeighborMasks(neighborMapEncoded)
        val prevKey = previousWord?.lowercase()?.replace("'", "")?.replace("\u2019", "")
            ?.takeIf { it.isNotEmpty() && it.all { c -> c in 'a'..'z' } }
        val typedInDict = lookupWordRank(nodes, lower) > 0

        val bestByCanonical = HashMap<String, SpellCorrectionCandidate>(32)

        fun recordCandidate(
            canonical: String,
            editCost: Float,
            rank: Int,
            isSplit: Boolean = false,
            lmOverride: Float? = null,
            displayOverride: String? = null,
        ) {
            if (canonical == lower) return
            val lmCost = lmOverride ?: scoreLanguageModel(canonical, rank, prevKey, bigrams)
            val total = editCost * EDIT_WEIGHT + lmCost
            val existing = bestByCanonical[canonical]
            if (existing != null && existing.totalScore <= total) return
            val formatted = if (!isSplit && displayFormatter != null) displayFormatter(canonical) else canonical
            val displayBase = if (formatted == canonical && displayOverride != null) displayOverride else formatted
            val cased = preserveCase(displayBase, typed)
            bestByCanonical[canonical] = SpellCorrectionCandidate(
                word = cased,
                canonical = canonical,
                editCost = editCost,
                totalScore = total,
                rank = rank,
                isSplit = isSplit,
            )
        }

        // 1. 键位加权 Damerau-Levenshtein Trie 剪枝遍历
        val m = lower.length
        val maxDepth = min(m + 2, MAX_TYPED_LENGTH)
        val rowPool = Array(maxDepth + 2) { FloatArray(m + 1) }
        val pathChars = CharArray(maxDepth + 2)
        for (i in 0..m) {
            rowPool[0][i] = i * COST_INSERT_DELETE
        }
        var visited = 0

        fun dfs(nodeIdx: Int, depth: Int) {
            if (visited >= MAX_VISITED_NODES) return
            visited++
            val node = nodes[nodeIdx]
            val currRow = rowPool[depth]

            // 完整词命中
            val word = node.word
            if (word != null && depth > 0) {
                val endCost = currRow[m]
                if (endCost in 0.001f..maxBudget) {
                    // 长度为 2 的词如果原词本身已在词典里，不做编辑替换以免干扰合法短词
                    if (!(m == 2 && typedInDict)) {
                        recordCandidate(word, endCost, node.frequency.coerceAtLeast(1), displayOverride = node.displayWord)
                    }
                }
            }

            // 前缀纠错补全：已消费完用户输入且代价 <= 1.05（含单次邻键/换位/漏多字），顺着子树最多延展 3 个字母（如 beutif -> beautiful）
            if (m >= 4 && depth >= m - 1 && currRow[m] in 0.001f..1.05f) {
                collectShortSuffixCompletions(
                    nodes = nodes,
                    startIdx = nodeIdx,
                    baseCost = currRow[m],
                    maxExtra = MAX_PREFIX_EXTRA_CHARS,
                    maxBudget = maxBudget,
                    onWord = { w, display, cost, rank -> recordCandidate(w, cost, rank, displayOverride = display) },
                )
            }

            if (depth >= maxDepth) return

            val prevRow = rowPool[depth]
            val prevPrevRow = if (depth >= 1) rowPool[depth - 1] else null
            val nextRow = rowPool[depth + 1]
            val prevWordChar = if (depth >= 1) pathChars[depth - 1] else '\u0000'

            val children = node.children
            val childIndices = node.childIndices
            for (cIdx in children.indices) {
                val ch = (children[cIdx].toInt() and 0xFF).toChar()
                if (ch !in 'a'..'z') continue
                pathChars[depth] = ch

                // Deletion from word (extra char in candidate compared to empty prefix)
                val firstDelCost = if (depth >= 1 && ch == prevWordChar) COST_DOUBLE_CHAR else COST_INSERT_DELETE
                nextRow[0] = prevRow[0] + firstDelCost
                var rowMin = nextRow[0]

                for (i in 1..m) {
                    val tc = lower[i - 1]
                    val subCost = when {
                        tc == ch -> 0f
                        isNeighbor(masks, tc, ch) -> COST_NEIGHBOR_SUB
                        else -> COST_NON_NEIGHBOR_SUB
                    }
                    // Substitution / match
                    var best = prevRow[i - 1] + subCost

                    // Deletion from typed (user typed an extra char, e.g. helllo -> hello)
                    val extraTypedCost = if (i >= 2 && tc == lower[i - 2]) COST_DOUBLE_CHAR else COST_INSERT_DELETE
                    val delTyped = nextRow[i - 1] + extraTypedCost
                    if (delTyped < best) best = delTyped

                    // Insertion into typed (user missed a char, e.g. helo -> hello)
                    val missCharCost = if (depth >= 1 && ch == prevWordChar) COST_DOUBLE_CHAR else COST_INSERT_DELETE
                    val insChar = prevRow[i] + missCharCost
                    if (insChar < best) best = insChar

                    // Adjacent transposition (e.g. teh -> the, recieve -> receive)
                    if (prevPrevRow != null && i >= 2 && tc == prevWordChar && lower[i - 2] == ch && tc != ch) {
                        val trans = prevPrevRow[i - 2] + COST_TRANSPOSITION
                        if (trans < best) best = trans
                    }

                    nextRow[i] = best
                    if (best < rowMin) rowMin = best
                }

                if (rowMin <= maxBudget) {
                    dfs(childIndices[cIdx], depth + 1)
                }
            }
        }

        dfs(0, 0)

        // 2. 漏空格 / 空格误触拆词（仅当原词不在词典中且长度 >= 4）
        if (!typedInDict && m in 4..20) {
            findWordSplits(
                nodes = nodes,
                lower = lower,
                prevKey = prevKey,
                bigrams = bigrams,
                displayFormatter = displayFormatter,
                onSplit = { canonical, display, editCost, rank, lmCost ->
                    val existing = bestByCanonical[canonical]
                    val total = editCost * EDIT_WEIGHT + lmCost
                    if (existing == null || total < existing.totalScore) {
                        bestByCanonical[canonical] = SpellCorrectionCandidate(
                            word = preserveCase(display, typed),
                            canonical = canonical,
                            editCost = editCost,
                            totalScore = total,
                            rank = rank,
                            isSplit = true,
                        )
                    }
                },
            )
        }

        return bestByCanonical.values
            .sortedWith(compareBy<SpellCorrectionCandidate> { it.totalScore }.thenBy { it.editCost }.thenBy { it.rank })
            .take(limit)
    }

    /** 判断某候选是否达到「空格自动纠正」的高置信度门槛（宁缺毋滥）。 */
    fun isConfidentAutoCorrection(
        typed: String,
        candidates: List<SpellCorrectionCandidate>,
    ): SpellCorrectionCandidate? {
        if (candidates.isEmpty()) return null
        val best = candidates[0]
        val second = candidates.getOrNull(1)
        // 非全大写输入（含纯小写 fss 与句首自动大写 Fss）不自动纠正为 3 字母及以下全大写缩写（如 RSS、FAQ、PDF），
        // 避免打字中途候选首位突然跳成全大写，仍保留在普通候选里供点选。
        val typedAllCaps = typed.length > 1 && typed.all(Char::isUpperCase)
        if (!typedAllCaps && best.word.length <= 3 && best.word.all(Char::isUpperCase)) {
            return null
        }
        // 自动纠正只接受清晰、低代价的单步笔误或高把握拆词，不做激进的多处改写
        if (typed.length <= 2) {
            // 2 字母词只自动纠正极高频的明确换位（如 ht/ot/si/ni -> to/is/in），避免误伤缩写
            if (best.editCost > COST_TRANSPOSITION + 0.01f || best.rank > 120) return null
        } else {
            val allowSingleNonNeighbor = typed.length >= 7 &&
                !best.isSplit &&
                best.editCost <= COST_NON_NEIGHBOR_SUB + 0.05f &&
                best.rank <= 2_000 &&
                (second == null || (second.totalScore - best.totalScore) >= 1.5f)
            if (best.editCost > 1.05f && !allowSingleNonNeighbor) return null
            if (best.rank > 12_000) return null
        }
        // 如果第一名是拆词，要求两侧都很常见
        if (best.isSplit && best.rank > 3_500) return null
        // 避免两个几乎同等可能的冷门词之间瞎猜；只要第一名领先足够或本身是高频常用词即可通过
        if (second != null && best.rank > 1_500 && (second.totalScore - best.totalScore) < 0.8f) {
            return null
        }
        return best
    }

    /**
     * 计算英文纠错候选相对原输入被改动（替换、补漏、对调、补空格/撇号）的字符下标列表，
     * 供候选栏复用中文同款红字标出纠错位置。纯前缀补全尾部不标红。
     */
    fun correctionDiffIndices(typed: String, candidate: String): List<Int> {
        if (typed.isEmpty() || candidate.isEmpty() || typed == candidate) return emptyList()
        if (typed.equals(candidate, ignoreCase = true)) {
            return candidate.indices.filter { candidate[it] != typed[it] }
        }
        val a = typed.lowercase()
        val b = candidate.lowercase()
        val m = a.length
        val n = b.length
        if (m > 32 || n > 36) return emptyList()

        // Damerau-Levenshtein DP，前缀尾部额外补全字母（超过 m 的匹配后缀）以极低代价吸收，不标红。
        val dp = Array(m + 1) { FloatArray(n + 1) }
        val op = Array(m + 1) { ByteArray(n + 1) } // 1=match, 2=sub, 3=delA, 4=insB, 5=swap
        for (i in 1..m) {
            dp[i][0] = i.toFloat()
            op[i][0] = 3
        }
        for (j in 1..n) {
            dp[0][j] = j.toFloat()
            op[0][j] = 4
        }
        for (i in 1..m) {
            for (j in 1..n) {
                val match = a[i - 1] == b[j - 1]
                var best = dp[i - 1][j - 1] + if (match) 0f else 1.0f
                var bestOp: Byte = if (match) 1 else 2

                val delCost = dp[i - 1][j] + 1.0f
                if (delCost < best) {
                    best = delCost
                    bestOp = 3
                }
                val insCost = dp[i][j - 1] + 1.0f
                val preferSecondDouble = j >= 2 && b[j - 1] == b[j - 2] && insCost == best
                if (insCost < best || preferSecondDouble) {
                    best = insCost
                    bestOp = 4
                }
                if (i >= 2 && j >= 2 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1] && a[i - 1] != a[i - 2]) {
                    val swapCost = dp[i - 2][j - 2] + 0.65f
                    if (swapCost < best) {
                        best = swapCost
                        bestOp = 5
                    }
                }
                dp[i][j] = best
                op[i][j] = bestOp
            }
        }

        // 若是前缀纠错延展（如 beutif -> beautiful），找最后一个与 typed 完整对齐的前缀终点，尾部补全不标红。
        var endJ = n
        if (n > m && !candidate.contains(' ')) {
            var bestPrefixJ = n
            var bestPrefixScore = dp[m][n]
            val minPrefixJ = maxOf(1, m - 1)
            for (j in minPrefixJ until n) {
                if (dp[m][j] + 0.1f < bestPrefixScore) {
                    bestPrefixScore = dp[m][j]
                    bestPrefixJ = j
                }
            }
            if (bestPrefixJ < n && bestPrefixScore <= 1.25f) {
                endJ = bestPrefixJ
            }
        }

        val indices = ArrayList<Int>(4)
        var i = m
        var j = endJ
        while (i > 0 || j > 0) {
            when (op[i][j].toInt()) {
                1 -> {
                    i--
                    j--
                }
                2 -> {
                    indices.add(j - 1)
                    i--
                    j--
                }
                3 -> {
                    i--
                }
                4 -> {
                    indices.add(j - 1)
                    j--
                }
                5 -> {
                    indices.add(j - 1)
                    indices.add(j - 2)
                    i -= 2
                    j -= 2
                }
                else -> break
            }
        }
        indices.sort()
        return indices
    }

    private fun collectShortSuffixCompletions(
        nodes: Array<TrieNodeData>,
        startIdx: Int,
        baseCost: Float,
        maxExtra: Int,
        maxBudget: Float,
        onWord: (String, String?, Float, Int) -> Unit,
    ) {
        var steps = 0
        fun walk(idx: Int, extra: Int) {
            if (extra > maxExtra || steps >= 64) return
            steps++
            val node = nodes[idx]
            if (extra > 0 && node.word != null) {
                val cost = baseCost + extra * COST_PREFIX_EXTRA_CHAR
                if (cost <= maxBudget) {
                    onWord(node.word, node.displayWord, cost, node.frequency.coerceAtLeast(1))
                }
            }
            if (extra == maxExtra) return
            for (childIdx in node.childIndices) {
                walk(childIdx, extra + 1)
            }
        }
        walk(startIdx, 0)
    }

    private fun findWordSplits(
        nodes: Array<TrieNodeData>,
        lower: String,
        prevKey: String?,
        bigrams: EnglishBigrams?,
        displayFormatter: ((String) -> String)?,
        onSplit: (canonical: String, display: String, editCost: Float, rank: Int, lmCost: Float) -> Unit,
    ) {
        fun isValidPart(part: String): Boolean =
            part.length >= 2 || part == "a" || part == "i"

        fun evaluatePair(left: String, right: String, editCost: Float) {
            if (!isValidPart(left) || !isValidPart(right)) return
            val leftRank = lookupWordRank(nodes, left)
            if (leftRank <= 0) return
            val rightRank = lookupWordRank(nodes, right)
            if (rightRank <= 0) return
            val worstRank = maxOf(leftRank, rightRank)
            // 拆词只考虑常用词组合，防止冷门词乱拼
            if (worstRank > 6_000) return

            val lmCost = if (bigrams != null) {
                val firstCost = bigrams.cost(prevKey, left)
                val secondCost = bigrams.cost(left, right)
                // 折算到单词级别尺度（取平均偏紧），让常见连词如 "in the" 胜出
                (firstCost * 0.45f + secondCost * 0.75f)
            } else {
                (ln(leftRank + 10.0) + ln(rightRank + 10.0)).toFloat() * 0.65f
            }

            val leftDisplay = formatSplitPart(left, displayFormatter)
            val rightDisplay = formatSplitPart(right, displayFormatter)
            val canonical = "$left $right"
            val display = "$leftDisplay $rightDisplay"
            onSplit(canonical, display, editCost, worstRank, lmCost)
        }

        // Case A: 漏空格（inthe -> in the, thankyou -> thank you）
        for (i in 1 until lower.length) {
            evaluatePair(lower.substring(0, i), lower.substring(i), COST_SPLIT_MISSING_SPACE)
        }

        // Case B: 把空格误按成 c/v/b/n/m（inbthe -> in the, goodvnight -> good night）
        if (lower.length >= 5) {
            for (i in 1 until lower.length - 1) {
                if (lower[i] in SPACE_SLIP_KEYS) {
                    evaluatePair(lower.substring(0, i), lower.substring(i + 1), COST_SPLIT_SPACE_SLIP)
                }
            }
        }
    }

    private fun formatSplitPart(word: String, displayFormatter: ((String) -> String)?): String {
        if (word == "i") return "I"
        return displayFormatter?.invoke(word) ?: word
    }

    private fun scoreLanguageModel(
        canonical: String,
        rank: Int,
        prevKey: String?,
        bigrams: EnglishBigrams?,
    ): Float {
        if (bigrams != null) {
            val bg = bigrams.cost(prevKey, canonical)
            // 如果词表有该词但不在 bigram 表中，回退到温和的排名先验，避免被极端惩罚
            if (bg < 24f) return bg
        }
        return ln(rank + 10.0).toFloat() * 1.15f
    }

    internal fun lookupWordRank(nodes: Array<TrieNodeData>, lower: String): Int {
        if (nodes.isEmpty() || lower.isEmpty()) return 0
        var current = 0
        for (ch in lower) {
            val node = nodes[current]
            val targetByte = ch.code.toByte()
            var next = -1
            for (i in node.children.indices) {
                if (node.children[i] == targetByte) {
                    next = node.childIndices[i]
                    break
                }
            }
            if (next < 0) return 0
            current = next
        }
        val hit = nodes[current]
        return if (hit.word != null) hit.frequency.coerceAtLeast(1) else 0
    }

    /** 保持用户输入的大小写风格（首字母大写 / 全大写 / 小写），同时尊重本身大写的 I、I'm。 */
    internal fun preserveCase(candidate: String, typed: String): String {
        if (candidate.isEmpty() || typed.isEmpty()) return candidate
        return when {
            typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() } -> candidate.uppercase()
            typed[0].isUpperCase() -> candidate.replaceFirstChar { it.uppercaseChar() }
            else -> candidate
        }
    }
}
