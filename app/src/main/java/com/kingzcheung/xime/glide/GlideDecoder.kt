package com.kingzcheung.xime.glide

import kotlin.math.sqrt
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * 英文滑行识别：把手指轨迹与词表中每个词“经过各字母键中心”的折线比较。
 *
 * 坐标统一除以键宽 [GlideKeyboard.keyUnit]，轨迹与模板都按弧长重采样到 [SAMPLES] 点，
 * 先用起点、终点距离筛掉绝大多数词，再对剩余词做带约束的 DTW；
 * 形状代价加上起止点偏差和词频先验（按 english.txt 的频率排名）排序。
 * 相邻重复字母合并（hello 与 helo 轨迹相同），同一轨迹的词按词频区分。
 * 源自 tools/glide_lab 的离线基线，只返回候选，不提交文字。
 */
class GlideKeyboard(val keyUnit: Float, val centers: Map<Char, Pair<Float, Float>>) {
    init {
        require(keyUnit.isFinite() && keyUnit > 0f)
    }

    /** 同一布局（键位置按 1/8 键宽量化）复用模板。 */
    val revision: Int = centers.entries.sortedBy { it.key }.fold(17) { hash, (key, point) ->
        31 * (31 * (31 * hash + key.code) + (point.first / keyUnit * 8f).toInt()) + (point.second / keyUnit * 8f).toInt()
    }
}

/**
 * [cost] 含词频先验，用来排序；[shape] 只算轨迹（形状与起止点），按上下文重排时与双词表相加。
 * [listed]：编码在滑行词表里（雾凇常用词）；按音节拼出来的词表外编码为假。
 */
data class GlideCandidate(
    val word: String,
    val cost: Float,
    val shape: Float = cost,
    val listed: Boolean = true,
    val longReserved: Boolean = false,
)

/**
 * 中文滑行首选之后给的备选编码：只要词表里的（11-16：「你吗斯里克」「你吗思路个」这种按音节拼出来、
 * 词库里没有的串，Rime 只能逐字凑句，不能当备选）。首选照旧交给 Rime，和点按打字一样。
 */
fun chineseGlideAlternatives(candidates: List<GlideCandidate>): List<String> =
    candidates.drop(1).filter { it.listed }.map { it.word }

/**
 * [maxEndpoint]：起点、终点离词的首末键中心最远多少（单位：键宽）；九键的键大、键少，收紧到不含上下相邻键，
 * 否则每次要比对的词多好几倍。
 */
class GlideDecoder(
    private val keyboard: GlideKeyboard,
    words: List<String>,
    private val maxEndpoint: Float = MAX_ENDPOINT,
    /** 中文：另按音节逐键认一遍（[SyllableGlide]），词表里没有的连划（如「印度一」）也能出整串编码。 */
    syllables: List<String>? = null,
    syllableParams: SyllableGlideParams = SyllableGlideParams(),
    /** 轨迹至少多长（键宽）才认；九键另给（[T9Glide.MIN_PATH]）。 */
    private val minPath: Float = MIN_PATH_KEYS,
    /** 软端点上限：默认等于 [maxEndpoint]（保持硬截断，不改变中文/九键行为）；英文单独放宽并按超出量附加 [endpointExcessPenalty]。 */
    private val softStartEndpoint: Float = maxEndpoint,
    private val softEndEndpoint: Float = maxEndpoint,
    private val endpointExcessPenalty: Float = 0f,
) {
    private val syllableGlide = syllables?.let { SyllableGlide(keyboard, it, syllableParams) }
    /** [shape] 是合并相邻重复字母后的写法，形状相同的词只比一次。 */
    private class Template(val word: String, val shape: String, val prior: Float, val xs: FloatArray, val ys: FloatArray)

    /** 起止点够近的词：[endpoints] 是起止点偏差的代价，[least] 是加上词频和形状下界后，这个词代价至少多少。 */
    private class Reachable(val template: Template, val endpoints: Float, val least: Float)

    private val templates: List<Template>
    /** 各词首末键中心另存成连续数组：每一笔都要扫一遍全部词，绝大多数词在这一步就筛掉，不必去碰各词的模板。 */
    private val known: Set<String>
    private val startX: FloatArray
    private val startY: FloatArray
    private val endX: FloatArray
    private val endY: FloatArray
    val revision: Int get() = keyboard.revision

    init {
        val count = words.size.coerceAtLeast(1)
        val logMax = ln(count + 1.0).toFloat()
        templates = words.withIndex().mapNotNull { (rank, word) ->
            if (word.length !in 1..MAX_WORD || !word.all { keyboard.centers.containsKey(it) }) return@mapNotNull null
            val code = collapseRepeats(word)
            val px = FloatArray(code.length) { keyboard.centers.getValue(code[it]).first / keyboard.keyUnit }
            val py = FloatArray(code.length) { keyboard.centers.getValue(code[it]).second / keyboard.keyUnit }
            val (xs, ys) = resample(px, py)
            Template(word, code, ln(rank + 2.0).toFloat() / logMax, xs, ys)
        }
        known = templates.mapTo(HashSet()) { it.word }
        startX = FloatArray(templates.size) { templates[it].xs[0] }
        startY = FloatArray(templates.size) { templates[it].ys[0] }
        endX = FloatArray(templates.size) { templates[it].xs[SAMPLES - 1] }
        endY = FloatArray(templates.size) { templates[it].ys[SAMPLES - 1] }
    }

    val size: Int get() = templates.size
    internal fun syllableList(): List<String>? = syllableGlide?.syllableList
    internal fun syllableToId(): Map<String, Int>? = syllableGlide?.syllableToId

    /** [xs]/[ys] 为与键中心同一坐标系的轨迹点；轨迹过短或没有足够接近的词时返回空表。 */
    fun decode(xs: FloatArray, ys: FloatArray, limit: Int = 6, ts: LongArray? = null): List<GlideCandidate> =
        decodeWithJointLm(xs, ys, limit, ts)

    internal fun decodeWithJointLm(
        xs: FloatArray,
        ys: FloatArray,
        limit: Int = 6,
        ts: LongArray? = null,
        wordTrie: ChineseWordTrie? = null,
        lm: com.kingzcheung.xime.speech.WordLanguageModel? = null,
        leftContext: String? = null,
        isPreview: Boolean = false,
    ): List<GlideCandidate> {
        if (xs.size < 2 || xs.size != ys.size) return emptyList()
        val unit = keyboard.keyUnit
        val qx = FloatArray(xs.size) { xs[it] / unit }
        val qy = FloatArray(ys.size) { ys[it] / unit }
        if (pathLength(qx, qy) < minPath) return emptyList()
        val (sx, sy) = resample(qx, qy)
        val envelope = Envelope(sx, sy)
        val last = SAMPLES - 1
        // 先比平方（略放宽）筛掉远的词，留下的再照原样开方比较，结果与直接开方一样。
        val hardStart = max(maxEndpoint, softStartEndpoint)
        val hardEnd = max(maxEndpoint, softEndEndpoint)
        val startNear = hardStart * hardStart * 1.001f
        val endNear = hardEnd * hardEnd * 1.001f
        val reachable = ArrayList<Reachable>()
        for (index in templates.indices) {
            val ax = sx[0] - startX[index]; val ay = sy[0] - startY[index]
            if (ax * ax + ay * ay > startNear) continue
            val bx = sx[last] - endX[index]; val by = sy[last] - endY[index]
            if (bx * bx + by * by > endNear) continue
            val template = templates[index]
            val start = hypot(ax, ay)
            if (start > hardStart) continue
            val end = hypot(bx, by)
            if (end > hardEnd) continue
            // 下界（几十次加法）已超过形状上限的词，DTW 算完只会更大。
            val lower = envelope.lowerBound(template.xs, template.ys, start, end)
            if (lower > MAX_SHAPE + BOUND_SLACK) continue
            val excess = (start - maxEndpoint).coerceAtLeast(0f) + (end - maxEndpoint).coerceAtLeast(0f)
            val endpoints = (start + end) / 2f * ENDPOINT_WEIGHT + excess * endpointExcessPenalty
            reachable += Reachable(template, endpoints, endpoints + template.prior * PRIOR_WEIGHT + lower)
        }
        // 按“代价至少多少”从小到大算 DTW：前几名很快凑齐，后面的词下界一超过第 limit 名就全部不用算。
        // 形状相同的词起止点一样、只差词频，仍按词频先后算到，与逐个算的结果一样。
        reachable.sortBy { it.least }
        val results = ArrayList<GlideCandidate>()
        val shapes = HashMap<String, DtwScore>()
        // 已有 limit 个候选后，第 limit 好的代价；比它差的词不必算完。
        val kept = java.util.PriorityQueue<Float>(limit.coerceAtLeast(1), reverseOrder())
        for (item in reachable) {
            if (kept.size >= limit && item.least > kept.peek() + BOUND_SLACK) break
            val template = item.template
            val fixed = item.endpoints + template.prior * PRIOR_WEIGHT
            val bound = if (kept.size < limit) MAX_SHAPE else min(MAX_SHAPE, kept.peek() - fixed)
            val dtwScore = shapes.getOrPut(template.shape) { dtw(sx, sy, template.xs, template.ys, bound) }
            if (dtwScore.mean > MAX_SHAPE) continue
            val geometry = dtwScore.mean + peakDetourPenalty(dtwScore.peak) + item.endpoints
            val cost = geometry + template.prior * PRIOR_WEIGHT
            results += GlideCandidate(template.word, cost, geometry)
            if (kept.size < limit) kept += cost else if (cost < kept.peek()) { kept.poll(); kept += cost }
        }
        // 联合束与经典兜底共享同一份 LatticeContext，整笔最多构建一次反向 DP 表。
        val isFixedTwoKey = syllableGlide?.isFixedTwoKey == true
        val syllableBudget = if (isFixedTwoKey && !isPreview) max(limit * 2 + 4, 24) else max(limit * 2, 12)
        val latticeCtx = syllableGlide?.buildLatticeContext(xs, ys, ts)
        val jointBeam = if (latticeCtx != null && wordTrie != null) {
            val beamBudgetMs = when {
                isPreview -> 12L
                latticeCtx.n >= 220 -> 95L
                latticeCtx.n >= 100 -> 45L
                else -> 28L
            }
            ChineseLatticeBeam.decodeFromContext(
                ctx = latticeCtx,
                wordTrie = wordTrie,
                lm = lm,
                leftContext = leftContext,
                limit = syllableBudget,
                beamWidth = if (isPreview) ChineseLatticeBeam.PREVIEW_BEAM_WIDTH else ChineseLatticeBeam.RELEASE_BEAM_WIDTH,
                budgetMs = beamBudgetMs,
            )
        } else emptyList()
        val scoredSyllables = if (jointBeam.size >= syllableBudget || latticeCtx == null) {
            jointBeam
        } else {
            val fallback = syllableGlide.decodeScoredFromContext(latticeCtx, limit = syllableBudget)
            if (jointBeam.isEmpty()) fallback
            else {
                val seen = jointBeam.mapTo(HashSet(syllableBudget * 2)) { it.code }
                val basePenalty = (jointBeam.lastOrNull()?.cost ?: 0f) + 0.35f
                val minFb = fallback.firstOrNull()?.cost ?: 0f
                jointBeam + fallback.filter { seen.add(it.code) }.map {
                    ScoredCode(it.code, basePenalty + (it.cost - minFb))
                }.take(syllableBudget - jointBeam.size)
            }
        }
        val strokePathLen = pathLength(qx, qy)
        val leadShapeLen = scoredSyllables.firstOrNull()?.code?.let { collapseRepeats(it).length } ?: 0
        val hasLongTwoKey = isFixedTwoKey && scoredSyllables.any { it.code.length >= 12 }
        // 整笔统一采样尺度与词表外先验：双拼 4 字及以上（>=8 键）、3 字长跨度折返（>=6 键且 >=13 键宽）与全拼长句
        // 稳定进入 64/128 点高精度 DTW，避免尖锐折返峰被 32 点均值和未收录先验吞掉；短 1-2 字词保持 32 点与严格先验。
        val veryLongSentence = leadShapeLen > 20 || strokePathLen >= 42f
        val longSentence = !veryLongSentence && (
            leadShapeLen > 10 ||
                (isFixedTwoKey && leadShapeLen >= 8 && strokePathLen >= 9f) ||
                (isFixedTwoKey && leadShapeLen >= 6 && strokePathLen >= LONG_TWO_KEY_SPAN_KEYS) ||
                (hasLongTwoKey && strokePathLen >= 6.5f)
            )
        val sampleCount = when {
            veryLongSentence -> VERY_LONG_SAMPLES
            longSentence -> LONG_SAMPLES
            else -> SAMPLES
        }
        val (rx, ry) = if (sampleCount != SAMPLES) resampleTo(qx, qy, sampleCount) else (sx to sy)
        val maxShape = when {
            veryLongSentence -> VERY_LONG_MAX_SHAPE
            longSentence -> LONG_MAX_SHAPE
            else -> MAX_SHAPE
        }
        val unlistedPrior = if (sampleCount != SAMPLES) LONG_UNLISTED_PRIOR else UNLISTED_PRIOR
        val shapesN = if (sampleCount != SAMPLES) HashMap<String, DtwScore>() else shapes
        val bestSyllableCost = scoredSyllables.firstOrNull()?.cost ?: 0f
        var bestJointGeom = Float.POSITIVE_INFINITY
        var bestJointLm = Float.POSITIVE_INFINITY
        for (sc in scoredSyllables) {
            if (sc.fromJointBeam) {
                if (sc.geomCost < bestJointGeom) bestJointGeom = sc.geomCost
                if (sc.lmCost < bestJointLm) bestJointLm = sc.lmCost
            }
        }
        val resultIdxByWord = HashMap<String, Int>(results.size * 2)
        val shapeCounts = HashMap<String, Int>()
        for (i in results.indices) {
            val existing = results[i]
            resultIdxByWord[existing.word] = i
            val s = collapseRepeats(existing.word)
            shapeCounts[s] = (shapeCounts[s] ?: 0) + 1
        }
        var jointSameShapeReserved = 0
        val longTwoKeyCodes = HashSet<String>()
        scoredSyllables.forEachIndexed { rank, scored ->
            val code = scored.code
            if (code.length > MAX_SENTENCE_KEYS) return@forEachIndexed
            val spreadCost = if (scored.fromJointBeam && bestJointGeom.isFinite() && bestJointLm.isFinite()) {
                val geomSpread = ((scored.geomCost - bestJointGeom) * JOINT_GEOM_SPREAD_WEIGHT).coerceIn(0f, 0.85f)
                val lmWeight = when {
                    code.length >= 9 -> JOINT_LM_SPREAD_WEIGHT
                    code.length >= 5 -> 0.36f
                    else -> 0.28f
                }
                val lmCap = when {
                    code.length >= 9 -> 1.75f
                    code.length >= 5 -> 1.05f
                    else -> 0.75f
                }
                val lmSpread = ((scored.lmCost - bestJointLm) * lmWeight).coerceIn(0f, lmCap)
                geomSpread + lmSpread
            } else {
                ((scored.cost - bestSyllableCost) * SYLLABLE_SPREAD_WEIGHT).coerceIn(0f, 1.2f)
            }

            // 若同码已由模板路入池，合并联合束的语言证据而不是直接跳过，避免丢失 Trigram 扶正优势。
            val existingIdx = resultIdxByWord[code]
            if (existingIdx != null) {
                if (scored.fromJointBeam && bestJointLm.isFinite()) {
                    val prev = results[existingIdx]
                    val lmBonus = (0.18f - ((scored.lmCost - bestJointLm) * JOINT_LM_SPREAD_WEIGHT).coerceIn(0f, 0.36f))
                        .coerceIn(-0.18f, 0.18f)
                    results[existingIdx] = prev.copy(cost = prev.cost - lmBonus)
                }
                return@forEachIndexed
            }

            val shape = collapseRepeats(code)
            val isKnown = code in known
            val currentShapeCount = shapeCounts[shape] ?: 0
            // 无语言模型回退路径下，词表外同形编码仅保留 1 条（防止末键重复变体重复占槽）；
            // 联合束前 2 名允许突破一次模板路占满的同形配额，避免被单模板词挤出候选池。
            val maxSameShape = if (!isKnown && !scored.fromJointBeam) 1 else MAX_SAME_SHAPE_CANDIDATES
            val allowExtraJoint = scored.fromJointBeam && rank < 2 && jointSameShapeReserved < 2
            if (currentShapeCount >= maxSameShape && !allowExtraJoint) return@forEachIndexed

            val isLongTwoKey = isFixedTwoKey && code.length >= 12
            val px = FloatArray(shape.length) { keyboard.centers.getValue(shape[it]).first / unit }
            val py = FloatArray(shape.length) { keyboard.centers.getValue(shape[it]).second / unit }
            val (tx, ty) = resampleTo(px, py, sampleCount)
            val start = hypot(rx[0] - tx[0], ry[0] - ty[0])
            val end = hypot(rx[sampleCount - 1] - tx[sampleCount - 1], ry[sampleCount - 1] - ty[sampleCount - 1])
            val effMaxEndpoint = max(maxEndpoint, SYLLABLE_MAX_ENDPOINT)
            if (start > effMaxEndpoint || end > effMaxEndpoint) return@forEachIndexed
            val effMaxShape = if (scored.fromJointBeam) maxShape + JOINT_BEAM_SHAPE_GRACE else maxShape
            val dtwScore = if (sampleCount != SAMPLES) {
                shapesN.getOrPut(shape) { dtwN(rx, ry, tx, ty, sampleCount, effMaxShape) }
            } else {
                shapes.getOrPut(shape) { dtw(sx, sy, tx, ty) }
            }
            if (dtwScore.mean > effMaxShape) return@forEachIndexed
            val endpointExcess = (start - maxEndpoint).coerceAtLeast(0f) + (end - maxEndpoint).coerceAtLeast(0f)
            val geometry = dtwScore.mean + peakDetourPenalty(dtwScore.peak) +
                (start + end) / 2f * ENDPOINT_WEIGHT + endpointExcess * 0.45f
            val priorPenalty = if (isKnown) PRIOR_WEIGHT * 0.5f else unlistedPrior * PRIOR_WEIGHT
            resultIdxByWord[code] = results.size
            results += GlideCandidate(
                word = code,
                cost = geometry + priorPenalty + spreadCost + rank * SYLLABLE_TIE_COST,
                shape = geometry,
                listed = isKnown,
            )
            if (isLongTwoKey) longTwoKeyCodes.add(code)
            shapeCounts[shape] = currentShapeCount + 1
            if (currentShapeCount >= MAX_SAME_SHAPE_CANDIDATES) jointSameShapeReserved++
        }
        val sorted = results.sortedWith(compareBy<GlideCandidate> { it.cost }.thenBy { it.word })
        if (!isFixedTwoKey || limit < 6 || longTwoKeyCodes.isEmpty()) {
            return sorted.take(limit)
        }
        // 双拼长句（≥6 音节）在完整帧覆盖并过 DTW 门槛的前提下，于末尾最多预留 2 个竞争名额送入后级 Rime 重排，不抢占前 3 名。
        val top = sorted.take(limit).toMutableList()
        var reservedCount = 0
        if (sorted.size > limit) {
            val missingLongs = sorted.drop(limit).filter { it.word in longTwoKeyCodes }.take(LONG_RESERVE_SLOTS)
            var replaceAt = top.lastIndex
            for (longCand in missingLongs) {
                while (replaceAt >= 3 && top[replaceAt].word in longTwoKeyCodes) replaceAt--
                if (replaceAt < 3) break
                top[replaceAt] = longCand.copy(longReserved = true)
                reservedCount++
                replaceAt--
            }
        }
        // 原先已落在末尾区（如第 7–10 名）的双拼长句也打上 longReserved 标记，确保后级 Rime 8 次预演与提前退出不会把它们漏掉。
        if (reservedCount < LONG_RESERVE_SLOTS) {
            val reserveFloor = (ChineseSentenceGlideScorer.MAX_PREVIEW_CANDIDATES - LONG_RESERVE_SLOTS).coerceAtLeast(3)
            for (i in reserveFloor until top.size) {
                if (reservedCount >= LONG_RESERVE_SLOTS) break
                val c = top[i]
                if (!c.longReserved && c.word in longTwoKeyCodes) {
                    top[i] = c.copy(longReserved = true)
                    reservedCount++
                }
            }
        }
        return top
    }

    companion object {
        const val SAMPLES = 32
        const val LONG_SAMPLES = 64
        const val VERY_LONG_SAMPLES = 128
        const val MAX_WORD = 20
        const val MAX_SENTENCE_KEYS = 72
        const val MIN_PATH_KEYS = 0.75f
        const val MAX_ENDPOINT = 1.0f
        /** 英文滑行软端点（经 futo-org/swipe.futo.org test.jsonl 10k 样本验证）：收尾过冲明显多于起点，仅放宽英文而不影响中文/九键。 */
        const val ENGLISH_SOFT_START_ENDPOINT = 1.15f
        const val ENGLISH_SOFT_END_ENDPOINT = 1.35f
        const val ENGLISH_ENDPOINT_EXCESS_PENALTY = 0.45f
        /** 音节晶格幸存候选放宽至与软外圈一致的端点容差，超 1.0 部分附加额外代价而非直接截断。 */
        const val SYLLABLE_MAX_ENDPOINT = 1.35f
        const val MAX_SHAPE = 1.0f
        const val LONG_MAX_SHAPE = 1.35f
        const val VERY_LONG_MAX_SHAPE = 1.55f
        const val JOINT_BEAM_SHAPE_GRACE = 0.22f
        const val ENDPOINT_WEIGHT = 0.35f
        /** 下界与 DTW 求和顺序不同，浮点误差留一点余量，保证筛掉的词 DTW 算完也一定超过 bound。 */
        private const val BOUND_SLACK = 1e-4f
        /** 常用词与罕见词之间最多差这么多形状代价（单位：键宽）。 */
        const val PRIOR_WEIGHT = 0.2f
        /** 词表外、按音节认出的编码的词频先验（词表内 0～1）。 */
        const val UNLISTED_PRIOR = 1.5f
        /** 长句（>10 键）必然不在 3 万词表内，适度降低词表外先验惩罚避免被短词压制。 */
        /** 双拼 3 字（>=6 键）且总弧长达到该值（如 vegezl 约 17.7 键宽）时升级到 64 点采样与长句先验。 */
        const val LONG_TWO_KEY_SPAN_KEYS = 13f
        /** 局部对齐峰值偏离超过该阈值（键宽）时叠加温和惩罚，防止更短模板通过 DTW 均值吞掉明显折返段。 */
        const val PEAK_DETOUR_THRESHOLD = 0.85f
        const val PEAK_DETOUR_WEIGHT = 0.45f
        const val LONG_UNLISTED_PRIOR = 0.8f
        const val SYLLABLE_RANK_COST = 0.05f
        const val SYLLABLE_SPREAD_WEIGHT = 0.08f
        const val JOINT_GEOM_SPREAD_WEIGHT = 0.04f
        /** 保留联合束中 Trigram LM 的相对分差，避免强语言模型长句被理想折线 DTW 微小波动翻盘。 */
        const val JOINT_LM_SPREAD_WEIGHT = 0.50f
        const val SYLLABLE_TIE_COST = 0.005f
        const val MAX_SAME_SHAPE_CANDIDATES = 2
        private const val LONG_RESERVE_SLOTS = 2

        internal fun collapseRepeats(word: String): String = buildString {
            for (char in word) if (isEmpty() || last() != char) append(char)
        }

        private fun pathLength(xs: FloatArray, ys: FloatArray): Float {
            var length = 0f
            for (i in 1 until xs.size) length += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
            return length
        }

        /** 按弧长等距取样；停顿不增加样本。单点（单字母词）重复同一点。 */
        internal fun resample(xs: FloatArray, ys: FloatArray): Pair<FloatArray, FloatArray> = resampleTo(xs, ys, SAMPLES)

        /** 按弧长等距取 [count] 点。 */
        internal fun resampleTo(xs: FloatArray, ys: FloatArray, count: Int): Pair<FloatArray, FloatArray> {
            val outX = FloatArray(count)
            val outY = FloatArray(count)
            val cumulative = FloatArray(xs.size)
            for (i in 1 until xs.size) cumulative[i] = cumulative[i - 1] + hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
            val total = cumulative.last()
            if (total <= 0f) {
                outX.fill(xs[0]); outY.fill(ys[0])
                return outX to outY
            }
            var segment = 1
            for (sample in 0 until count) {
                val target = total * sample / (count - 1)
                while (segment < xs.lastIndex && cumulative[segment] < target) segment++
                val length = cumulative[segment] - cumulative[segment - 1]
                val fraction = if (length <= 0f) 0f else ((target - cumulative[segment - 1]) / length).coerceIn(0f, 1f)
                outX[sample] = xs[segment - 1] + fraction * (xs[segment] - xs[segment - 1])
                outY[sample] = ys[segment - 1] + fraction * (ys[segment] - ys[segment - 1])
            }
            return outX to outY
        }

        /** 两点距离；比 kotlin.math.hypot（走 Math.hypot，防溢出但慢很多）快，坐标都是几个键宽，不会溢出。 */
        private fun hypot(dx: Float, dy: Float): Float = sqrt(dx * dx + dy * dy)

        /** DTW 的带宽：第 i 个样本只与对方第 i±[BAND] 个样本对齐。 */
        private const val BAND = SAMPLES / 4

        /**
         * 轨迹每个样本附近（±[BAND]）的外接矩形。DTW 路径上模板的每个样本至少对齐一个带宽内的轨迹样本，
         * 所以“模板各样本到对应矩形的距离”之和不超过 DTW 代价，可作下界（LB_Keogh），每个词只算 [SAMPLES] 次距离。
         */
        private class Envelope(xs: FloatArray, ys: FloatArray) {
            private val minX = FloatArray(SAMPLES); private val maxX = FloatArray(SAMPLES)
            private val minY = FloatArray(SAMPLES); private val maxY = FloatArray(SAMPLES)

            init {
                for (j in 0 until SAMPLES) {
                    var x0 = Float.POSITIVE_INFINITY; var x1 = Float.NEGATIVE_INFINITY
                    var y0 = Float.POSITIVE_INFINITY; var y1 = Float.NEGATIVE_INFINITY
                    for (i in max(0, j - BAND)..min(SAMPLES - 1, j + BAND)) {
                        x0 = min(x0, xs[i]); x1 = max(x1, xs[i]); y0 = min(y0, ys[i]); y1 = max(y1, ys[i])
                    }
                    minX[j] = x0; maxX[j] = x1; minY[j] = y0; maxY[j] = y1
                }
            }

            /**
             * 与 [dtw] 同一单位（按样本数归一）。DTW 首尾固定，首样本、末样本的那一格必在路径上，
             * 直接用已算好的起点距离 [start]、终点距离 [end]。
             */
            fun lowerBound(bx: FloatArray, by: FloatArray, start: Float, end: Float): Float {
                var sum = start + end
                for (j in 1 until SAMPLES - 1) {
                    val dx = if (bx[j] < minX[j]) minX[j] - bx[j] else if (bx[j] > maxX[j]) bx[j] - maxX[j] else 0f
                    val dy = if (by[j] < minY[j]) minY[j] - by[j] else if (by[j] > maxY[j]) by[j] - maxY[j] else 0f
                    if (dx != 0f || dy != 0f) sum += hypot(dx, dy)
                }
                return sum / SAMPLES
            }
        }

        private class DtwScore(val mean: Float, val peak: Float)

        private fun peakDetourPenalty(peak: Float): Float =
            (peak - PEAK_DETOUR_THRESHOLD).coerceAtLeast(0f) * PEAK_DETOUR_WEIGHT

        /**
         * 首尾固定、带宽为四分之一的 DTW，按样本数归一，并同步记录最优路径上的单点最大偏离 [DtwScore.peak]。
         * 一整行都超过 [bound]（不超过 [MAX_SHAPE]）时提前结束、当作筛掉：累计代价逐行只增不减，
         * 最后的结果只会更大，这个词反正进不了前几名，排出的候选与算完一样。
         */
        private fun dtw(ax: FloatArray, ay: FloatArray, bx: FloatArray, by: FloatArray, bound: Float = MAX_SHAPE): DtwScore =
            dtwN(ax, ay, bx, by, SAMPLES, bound)

        private fun dtwN(ax: FloatArray, ay: FloatArray, bx: FloatArray, by: FloatArray, n: Int, bound: Float): DtwScore {
            val band = max(1, n / 4)
            var previous = FloatArray(n + 1) { Float.POSITIVE_INFINITY }
            var current = FloatArray(n + 1) { Float.POSITIVE_INFINITY }
            var prevPeak = FloatArray(n + 1)
            var curPeak = FloatArray(n + 1)
            previous[0] = 0f
            for (i in 1..n) {
                current.fill(Float.POSITIVE_INFINITY)
                curPeak.fill(0f)
                var rowMin = Float.POSITIVE_INFINITY
                for (j in max(1, i - band)..min(n, i + band)) {
                    val d = hypot(ax[i - 1] - bx[j - 1], ay[i - 1] - by[j - 1])
                    val diag = previous[j - 1]
                    val up = previous[j]
                    val left = current[j - 1]
                    val bestCost: Float
                    val bestPeak: Float
                    if (diag <= up && diag <= left) {
                        bestCost = diag; bestPeak = prevPeak[j - 1]
                    } else if (up <= left) {
                        bestCost = up; bestPeak = prevPeak[j]
                    } else {
                        bestCost = left; bestPeak = curPeak[j - 1]
                    }
                    val total = d + bestCost
                    current[j] = total
                    curPeak[j] = if (d > bestPeak) d else bestPeak
                    if (total < rowMin) rowMin = total
                }
                if (rowMin > bound * n) return DtwScore(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
                val swap = previous
                previous = current
                current = swap
                val swapPeak = prevPeak
                prevPeak = curPeak
                curPeak = swapPeak
            }
            return DtwScore(previous[n] / n, prevPeak[n])
        }
    }
}
