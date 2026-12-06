package com.kingzcheung.xime.glide

import com.kingzcheung.xime.keyboard.LetterKeyRect
import com.kingzcheung.xime.settings.DoublePinyinScheme
import com.kingzcheung.xime.speech.WordNgram
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * P0-3 生产链路逐层离线诊断与 P0-2 快滑防多认键回归验证：
 * - 固定复现 GPT 审计报告中的数值探针（zi->zhi、si->shi、首道 zi->zh'ji、ad/asd 双向保护、同键重复、慢滑保护）；
 * - 逐层记录目标码是否依次到达：Lattice 连通 -> syllablesFrom -> 联合束 -> DTW/几何 Top-10 -> Rime 预演池；
 * - 若通过 -Dglide.samples.path=... 指定脱敏 .jsonl.gz / personal_glide_samples.tsv，可对真实样本跑同一套逐层诊断。
 */
class GlideFastSwipeDiagnosticTest {
    private val unit = 60f
    private val height = 60f // 标准 1:1 键宽交错布局，与审计复算坐标系一致
    private val keys: Map<Char, LetterKeyRect> = buildMap {
        listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f).forEachIndexed { row, (letters, inset) ->
            letters.forEachIndexed { index, char ->
                put(char, LetterKeyRect((inset + index) * unit, row * height, unit, height))
            }
        }
    }
    private val keyboard = GlideLexicon.keyboard(keys)
    private val entries: List<List<String>> by lazy {
        File("src/main/assets/glide_pinyin.txt").readLines().filter { it.isNotBlank() }.map { it.split(' ') }
    }
    private val wordsText: List<String> by lazy {
        val f = File("src/main/assets/glide_pinyin_words.txt")
        if (f.isFile) f.readLines().filter { it.isNotBlank() } else emptyList()
    }
    private val shoudao = DoublePinyinScheme.SHOUDAO
    private val flypy = DoublePinyinScheme.FLYPY

    /** 生成二次贝塞尔曲线轨迹，按给定平均速度（键宽/秒）赋予真实单调时间戳。 */
    private fun bezierStroke(
        startKey: Char,
        endKey: Char,
        ctrlOffsetXKw: Float,
        ctrlOffsetYKw: Float,
        speedKwPerSec: Float,
        points: Int = 65,
    ): Triple<FloatArray, FloatArray, LongArray> {
        val a = keyboard.centers.getValue(startKey)
        val b = keyboard.centers.getValue(endKey)
        val cx = (a.first + b.first) / 2f + ctrlOffsetXKw * unit
        val cy = (a.second + b.second) / 2f + ctrlOffsetYKw * unit
        val xs = FloatArray(points)
        val ys = FloatArray(points)
        val ts = LongArray(points)
        var cumKw = 0f
        for (i in 0 until points) {
            val t = i.toFloat() / (points - 1)
            val u = 1f - t
            xs[i] = u * u * a.first + 2f * u * t * cx + t * t * b.first
            ys[i] = u * u * a.second + 2f * u * t * cy + t * t * b.second
            if (i > 0) {
                cumKw += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]) / unit
                ts[i] = ((cumKw / speedKwPerSec) * 1000f).toLong().coerceAtLeast(ts[i - 1] + 1L)
            }
        }
        return Triple(xs, ys, ts)
    }

    /** 构造逐段带自然圆弧弯曲（高速连写常见弧线）的连续句轨迹。 */
    private fun curvedSentenceStroke(
        code: String,
        speedKwPerSec: Float,
        bowFactor: Float,
        seed: Int,
        pauseIndices: Set<Int> = emptySet(),
    ): Triple<FloatArray, FloatArray, LongArray> {
        val rng = Random(seed)
        val collapsed = GlideDecoder.collapseRepeats(code)
        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        val ts = ArrayList<Long>()
        var clockMs = 0L
        for (seg in 0 until collapsed.length - 1) {
            val a = keyboard.centers.getValue(collapsed[seg])
            val b = keyboard.centers.getValue(collapsed[seg + 1])
            val dx = b.first - a.first
            val dy = b.second - a.second
            val distPx = hypot(dx, dy).coerceAtLeast(1f)
            val distKw = distPx / unit
            // 对跨距 >= 2 键宽的段加轻微垂直弧弯，模拟高速手腕圆弧。
            val bowPx = if (distKw >= 2.0f) {
                val sign = if (seg % 2 == 0) 1f else -1f
                (bowFactor * min(distKw * 0.085f, 0.44f)) * unit * sign
            } else 0f
            val nx = -dy / distPx
            val ny = dx / distPx
            val cx = (a.first + b.first) * 0.5f + nx * bowPx
            val cy = (a.second + b.second) * 0.5f + ny * bowPx
            val steps = max(6, (distKw * 5f).toInt())
            for (s in 0 until steps) {
                val t = s.toFloat() / steps
                val u = 1f - t
                val x = u * u * a.first + 2f * u * t * cx + t * t * b.first + (rng.nextFloat() - 0.5f) * 2.5f
                val y = u * u * a.second + 2f * u * t * cy + t * t * b.second + (rng.nextFloat() - 0.5f) * 2.5f
                if (xs.isNotEmpty()) {
                    val stepKw = hypot(x - xs.last(), y - ys.last()) / unit
                    val baseDt = (stepKw / speedKwPerSec * 1000f).toLong().coerceAtLeast(1L)
                    val extraPause = if (s == 0 && seg in pauseIndices) 75L else 0L
                    clockMs += baseDt + extraPause
                }
                xs += x
                ys += y
                ts += clockMs
            }
        }
        val last = keyboard.centers.getValue(collapsed.last())
        if (xs.isNotEmpty()) {
            val stepKw = hypot(last.first - xs.last(), last.second - ys.last()) / unit
            clockMs += (stepKw / speedKwPerSec * 1000f).toLong().coerceAtLeast(1L)
        }
        xs += last.first
        ys += last.second
        ts += clockMs
        return Triple(xs.toFloatArray(), ys.toFloatArray(), ts.toLongArray())
    }

    /** 最小编辑对齐：返回 (插入键数, 删除键数, 替换键数)。 */
    private fun editOps(target: String, predicted: String): Triple<Int, Int, Int> {
        val m = target.length
        val n = predicted.length
        val dp = Array(m + 1) { IntArray(n + 1) }
        val ins = Array(m + 1) { IntArray(n + 1) }
        val del = Array(m + 1) { IntArray(n + 1) }
        val sub = Array(m + 1) { IntArray(n + 1) }
        for (i in 1..m) {
            dp[i][0] = i; del[i][0] = i
        }
        for (j in 1..n) {
            dp[0][j] = j; ins[0][j] = j
        }
        for (i in 1..m) {
            for (j in 1..n) {
                val costSub = dp[i - 1][j - 1] + if (target[i - 1] == predicted[j - 1]) 0 else 1
                val costDel = dp[i - 1][j] + 1
                val costIns = dp[i][j - 1] + 1
                when {
                    costSub <= costDel && costSub <= costIns -> {
                        dp[i][j] = costSub
                        ins[i][j] = ins[i - 1][j - 1]
                        del[i][j] = del[i - 1][j - 1]
                        sub[i][j] = sub[i - 1][j - 1] + if (target[i - 1] == predicted[j - 1]) 0 else 1
                    }
                    costIns <= costDel -> {
                        dp[i][j] = costIns
                        ins[i][j] = ins[i][j - 1] + 1
                        del[i][j] = del[i][j - 1]
                        sub[i][j] = sub[i][j - 1]
                    }
                    else -> {
                        dp[i][j] = costDel
                        ins[i][j] = ins[i - 1][j]
                        del[i][j] = del[i - 1][j] + 1
                        sub[i][j] = sub[i - 1][j]
                    }
                }
            }
        }
        return Triple(ins[m][n], del[m][n], sub[m][n])
    }

    data class StageReport(
        val target: String,
        val top1: String,
        val hasLattice: Boolean,
        val inClassicTop24: Boolean,
        val inJointBeamTop24: Boolean,
        val inGeomTop10: Boolean,
        val inPreviewPool8: Boolean,
        val inTop3: Boolean,
        val isTop1: Boolean,
        val latencyMs: Double,
    )

    private fun diagnoseStroke(
        decoder: GlideDecoder,
        syllableGlide: SyllableGlide,
        wordTrie: ChineseWordTrie?,
        lm: com.kingzcheung.xime.speech.WordLanguageModel?,
        targetCode: String,
        xs: FloatArray,
        ys: FloatArray,
        ts: LongArray,
    ): StageReport {
        val t0 = System.nanoTime()
        val ctx = syllableGlide.buildLatticeContext(xs, ys, ts)
        val classic = if (ctx != null) syllableGlide.decodeScoredFromContext(ctx, limit = 24) else emptyList()
        val beam = if (ctx != null && wordTrie != null) {
            val budget = when {
                ctx.n >= 220 -> 95L
                ctx.n >= 100 -> 45L
                else -> 28L
            }
            ChineseLatticeBeam.decodeFromContext(ctx, wordTrie, lm, leftContext = null, limit = 24, budgetMs = budget)
        } else emptyList()
        val geom = decoder.decodeWithJointLm(xs, ys, limit = 10, ts = ts, wordTrie = wordTrie, lm = lm, leftContext = null, isPreview = false)
        val pool = ChineseSentenceGlideScorer.buildPreviewPool(geom)
        val ms = (System.nanoTime() - t0) / 1_000_000.0
        val top1 = geom.firstOrNull()?.word.orEmpty()
        return StageReport(
            target = targetCode,
            top1 = top1,
            hasLattice = ctx != null,
            inClassicTop24 = classic.any { it.code == targetCode },
            inJointBeamTop24 = beam.any { it.code == targetCode },
            inGeomTop10 = geom.any { it.word == targetCode },
            inPreviewPool8 = pool.any { it.word == targetCode },
            inTop3 = geom.take(3).any { it.word == targetCode },
            isTop1 = top1 == targetCode,
            latencyMs = ms,
        )
    }

    @Test
    fun diagnosticReportOnFastArcProbesAndLongSentences() {
        val lmFile = File("D:/CyIME-Data/models/t9_ngram.lm")
        val lm = if (lmFile.isFile) runCatching { WordNgram.open(lmFile) }.getOrNull() else null

        // 1. GPT 审计精确复算探针：
        //    (a) 高速圆弧 z -> i，弧顶紧擦 h 键（旧公式下 zhi 便宜 1.612，P0-2 后快滑必须压回 zi，慢滑不退化）；
        //    (b) 高速圆弧 s -> i，弧顶紧擦 h 键；
        //    (c) 同排 a -> s -> d 双向保护（高速不停顿跳过 s，减速停顿或慢滑保留 s）；
        //    (d) 双拼同键重复（小鹤 chi=ii）豁免过境罚分。
        val fullSyls = glideSyllables(entries, null)
        val fullGlide = SyllableGlide(keyboard, fullSyls)

        val zc = keyboard.centers.getValue('z')
        val hc = keyboard.centers.getValue('h')
        val ic = keyboard.centers.getValue('i')
        // 二次贝塞尔中点 M(0.5) = 0.25*A + 0.5*C + 0.25*B；取 C = 2*H_near - 0.5*(A+B) 使曲线从 h 附近平滑掠过（偏移约 0.45 键宽）
        val ziMidX = (zc.first + ic.first) * 0.5f
        val ziMidY = (zc.second + ic.second) * 0.5f
        val ziTargetX = ziMidX + (hc.first - ziMidX) * 0.85f
        val ziTargetY = ziMidY + (hc.second - ziMidY) * 0.85f
        val ziCtrlDx = (2f * ziTargetX - ziMidX - ziMidX) / unit
        val ziCtrlDy = (2f * ziTargetY - ziMidY - ziMidY) / unit

        val (ziFx, ziFy, ziFt) = bezierStroke('z', 'i', ziCtrlDx, ziCtrlDy, speedKwPerSec = 20f, points = 101)
        val (ziSx, ziSy, ziSt) = bezierStroke('z', 'i', ziCtrlDx, ziCtrlDy, speedKwPerSec = 6f, points = 101)
        val ziFast = fullGlide.decodeScored(ziFx, ziFy, ziFt, limit = 6)
        val ziSlow = fullGlide.decodeScored(ziSx, ziSy, ziSt, limit = 6)
        println("PROBE zi_arc_near_h FAST(20kw/s): ${ziFast.take(4).map { "${it.code}:${"%.3f".format(it.cost)}" }}")
        println("PROBE zi_arc_near_h SLOW(6kw/s):  ${ziSlow.take(4).map { "${it.code}:${"%.3f".format(it.cost)}" }}")

        val sc = keyboard.centers.getValue('s')
        val siMidX = (sc.first + ic.first) * 0.5f
        val siMidY = (sc.second + ic.second) * 0.5f
        val siTargetX = siMidX + (hc.first - siMidX) * 0.80f
        val siTargetY = siMidY + (hc.second - siMidY) * 0.80f
        val siCtrlDx = (2f * siTargetX - siMidX - siMidX) / unit
        val siCtrlDy = (2f * siTargetY - siMidY - siMidY) / unit
        val (siFx, siFy, siFt) = bezierStroke('s', 'i', siCtrlDx, siCtrlDy, speedKwPerSec = 20f, points = 101)
        val siFast = fullGlide.decodeScored(siFx, siFy, siFt, limit = 6)
        println("PROBE si_arc_near_h FAST(20kw/s): ${siFast.take(4).map { "${it.code}:${"%.3f".format(it.cost)}" }}")

        // 明确在 h 拐弯（尖角）：必须依然识别出 zhi，绝不能误跳过真正目标键 h！
        val (zhiSharpX, zhiSharpY, zhiSharpT) = curvedSentenceStroke("zhi", speedKwPerSec = 20f, bowFactor = 0f, seed = 1)
        val zhiSharp = fullGlide.decodeScored(zhiSharpX, zhiSharpY, zhiSharpT, limit = 4)
        println("PROBE zhi_sharp_corner FAST(20kw/s): ${zhiSharp.take(4).map { "${it.code}:${"%.3f".format(it.cost)}" }}")

        // 同排 a -> s -> d 双向保护：高速直穿倾向跳过 s；在 s 减速停顿则拉低 as/sd 成本
        val rowVocab = listOf("ad", "as", "sd")
        val rowGlide = SyllableGlide(keyboard, rowVocab)
        val (adFastX, adFastY, adFastT) = bezierStroke('a', 'd', 0f, 0f, speedKwPerSec = 20f, points = 25)
        val adFastRes = rowGlide.decodeScored(adFastX, adFastY, adFastT, limit = 4)
        val adPausedT = LongArray(adFastT.size)
        var pClock = 0L
        for (i in 1 until adFastT.size) {
            pClock += if (i in 10..14) 85L else 8L
            adPausedT[i] = pClock
        }
        val adPausedRes = rowGlide.decodeScored(adFastX, adFastY, adPausedT, limit = 4)
        println("PROBE row_ad FAST(20kw/s):  ${adFastRes.map { "${it.code}:${"%.3f".format(it.cost)}" }}")
        println("PROBE row_ad PAUSED_AT_S:   ${adPausedRes.map { "${it.code}:${"%.3f".format(it.cost)}" }}")
        val fastAssd = adFastRes.firstOrNull { it.code == "assd" }?.cost ?: Float.POSITIVE_INFINITY
        val pausedAssd = adPausedRes.firstOrNull { it.code == "assd" }?.cost ?: Float.POSITIVE_INFINITY
        assertTrue("Fast straight a->d must keep ad Top-1 ($adFastRes)", adFastRes.firstOrNull()?.code == "ad")
        assertTrue("Pause at s must make assd cheaper than fast pass-through ($pausedAssd vs $fastAssd)", pausedAssd < fastAssd)

        // 双拼同键重复（小鹤 chi=ii, fan=fj）：高速连划不应被过境罚分误杀
        val flypySyls = glideSyllables(entries, flypy)
        val flypyGlide = SyllableGlide(keyboard, flypySyls)
        val (chifanX, chifanY, chifanT) = curvedSentenceStroke("iifj", speedKwPerSec = 18f, bowFactor = 0.5f, seed = 42, pauseIndices = setOf(0))
        val chifanRes = flypyGlide.decodeScored(chifanX, chifanY, chifanT, limit = 6)
        println("PROBE flypy_repeat iifj FAST: ${chifanRes.take(4).map { "${it.code}:${"%.3f".format(it.cost)}" }}")
        assertTrue("Same-key double pinyin iifj must stay in Top-3 ($chifanRes)", chifanRes.take(3).any { it.code == "iifj" })

        // 2. 首道双拼短词 + 6-12 字长句快滑/慢滑逐层诊断
        val sdWords = pinyinCodes(entries, shoudao)
        val sdSyls = glideSyllables(entries, shoudao)
        val sdDecoder = GlideDecoder(keyboard, sdWords, syllables = sdSyls)
        val sdGlide = SyllableGlide(keyboard, sdSyls)
        val sdTrie = ChineseWordTrie.build(entries, wordsText, shoudao, sdGlide.syllableList, sdGlide.syllableToId)

        val sentences = listOf(
            "wo men jin tian wan shang yi qi chi fan",
            "ni ming tian you shi jian chu lai kan dian ying ma",
            "zhe ge wen ti wo men xu yao ren zhen tao lun yi xia",
            "gang cai zai gong si mang wan le xian zai zhun bei hui jia",
            "ru guo ni you kong de hua ke yi gei wo da ge dian hua",
            "wo jue de zhe ci de xiao guo bi zhi qian hao hen duo",
            "ni hao",
            "wo men",
            "jin tian",
            "ming tian",
            "peng you",
            "gong zuo",
        )

        for ((label, speed, bow) in listOf(
            Triple("FAST_CURVED(20kw/s)", 20f, 1.0f),
            Triple("SLOW_CLEAN(7kw/s)", 7f, 0.35f),
        )) {
            var totalTargetKeys = 0
            var totalIns = 0
            var totalDel = 0
            var top1Hits = 0
            var top3Hits = 0
            var pool8Hits = 0
            var beamHits = 0
            var classicHits = 0
            val latencies = ArrayList<Double>()
            for ((idx, phrase) in sentences.withIndex()) {
                val target = phrase.split(' ').joinToString("") { shoudao.code(it) ?: error(it) }
                val (xs, ys, ts) = curvedSentenceStroke(target, speedKwPerSec = speed, bowFactor = bow, seed = 100 + idx)
                val rep = diagnoseStroke(sdDecoder, sdGlide, sdTrie, lm, target, xs, ys, ts)
                val (ins, del, _) = editOps(target, rep.top1)
                totalTargetKeys += target.length
                totalIns += ins
                totalDel += del
                if (rep.isTop1) top1Hits++
                if (rep.inTop3) top3Hits++
                if (rep.inPreviewPool8) pool8Hits++
                if (rep.inJointBeamTop24) beamHits++
                if (rep.inClassicTop24) classicHits++
                latencies += rep.latencyMs
            }
            latencies.sort()
            val p95 = latencies[((latencies.size - 1) * 0.95).toInt()]
            println(
                "SHOUDAO $label (n=${sentences.size}, lm=${lm != null}): " +
                    "Top1=$top1Hits Top3=$top3Hits Pool8=$pool8Hits Beam=$beamHits Classic=$classicHits " +
                    "InsRate=${"%.1f".format(100.0 * totalIns / totalTargetKeys)}% " +
                    "DelRate=${"%.1f".format(100.0 * totalDel / totalTargetKeys)}% " +
                    "P95=${"%.1f".format(p95)}ms"
            )
        }

        // 基本健康断言：尖角 zhi 永远不能被误跳过
        assertTrue("Sharp-corner zhi must stay Top-1, got $zhiSharp", zhiSharp.firstOrNull()?.code == "zhi")
    }

    private enum class DropStage {
        TOP1_HIT,
        IN_POOL8_NOT_TOP1,
        IN_GEOM10_NOT_POOL8,
        DEAD_AT_DTW_FILTER,
        DEAD_AT_BEAM_PRUNE,
        DEAD_AT_GRAPH_STRAIGHT,
        DEAD_AT_GRAPH_MISSING_KEY,
        DEAD_AT_ENDPOINT,
    }

    private data class ExportedSample(
        val schema: String,
        val goodCode: String,
        val badCode: String,
        val source: String,
        val xs: FloatArray,
        val ys: FloatArray,
        val ts: LongArray,
    )

    private fun extractJsonString(line: String, key: String): String {
        val marker = "\"$key\":"
        val start = line.indexOf(marker)
        if (start < 0) return ""
        val q1 = line.indexOf('"', start + marker.length)
        if (q1 < 0) return ""
        val q2 = line.indexOf('"', q1 + 1)
        return if (q2 > q1) line.substring(q1 + 1, q2) else ""
    }

    private fun extractFloatArray(line: String, key: String): FloatArray {
        val marker = "\"$key\":["
        val start = line.indexOf(marker)
        if (start < 0) return FloatArray(0)
        val end = line.indexOf(']', start + marker.length)
        if (end < 0) return FloatArray(0)
        val body = line.substring(start + marker.length, end).trim()
        if (body.isEmpty()) return FloatArray(0)
        val parts = body.split(',')
        return FloatArray(parts.size) { parts[it].trim().toFloat() }
    }

    private fun extractLongArray(line: String, key: String): LongArray {
        val marker = "\"$key\":["
        val start = line.indexOf(marker)
        if (start < 0) return LongArray(0)
        val end = line.indexOf(']', start + marker.length)
        if (end < 0) return LongArray(0)
        val body = line.substring(start + marker.length, end).trim()
        if (body.isEmpty()) return LongArray(0)
        val parts = body.split(',')
        return LongArray(parts.size) { parts[it].trim().toLong() }
    }

    private fun loadExportedSamples(file: File): List<ExportedSample> {
        val stream = if (file.name.endsWith(".gz")) {
            java.util.zip.GZIPInputStream(file.inputStream())
        } else {
            file.inputStream()
        }
        val out = ArrayList<ExportedSample>()
        stream.bufferedReader(Charsets.UTF_8).useLines { seq ->
            for (line in seq) {
                if (line.isBlank()) continue
                val schema = extractJsonString(line, "schema")
                val goodCode = extractJsonString(line, "good_code")
                val badCode = extractJsonString(line, "bad_code")
                val source = extractJsonString(line, "source")
                val xs = extractFloatArray(line, "xs")
                val ys = extractFloatArray(line, "ys")
                val ts = extractLongArray(line, "ts")
                if (goodCode.isNotEmpty() && xs.size >= 2 && xs.size == ys.size) {
                    val safeTs = if (ts.size == xs.size) ts else LongArray(xs.size) { it * 12L }
                    out.add(ExportedSample(schema, goodCode, badCode, source, xs, ys, safeTs))
                }
            }
        }
        return out
    }

    private fun keyboardWithRowAspect(rowAspect: Float): GlideKeyboard {
        val h = unit * rowAspect
        val map = buildMap {
            listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f).forEachIndexed { row, (letters, inset) ->
                letters.forEachIndexed { index, char ->
                    put(char, LetterKeyRect((inset + index) * unit, row * h, unit, h))
                }
            }
        }
        return GlideLexicon.keyboard(map)
    }

    private fun estimateRowAspect(samples: List<ExportedSample>): Float {
        val row0 = ArrayList<Float>()
        val row2 = ArrayList<Float>()
        val r0Set = "qwertyuiop".toSet()
        val r2Set = "zxcvbnm".toSet()
        for (s in samples) {
            val c0 = s.goodCode.firstOrNull()
            val c1 = s.goodCode.lastOrNull()
            if (c0 in r0Set) row0.add(s.ys.first()) else if (c0 in r2Set) row2.add(s.ys.first())
            if (c1 in r0Set) row0.add(s.ys.last()) else if (c1 in r2Set) row2.add(s.ys.last())
        }
        if (row0.size < 5 || row2.size < 5) return 1.46f
        row0.sort()
        row2.sort()
        val aspect = (row2[row2.size / 2] - row0[row0.size / 2]) / 2f
        return aspect.coerceIn(0.95f, 1.80f)
    }

    /**
     * 模拟真实快速滑行时的「切角/抄近道 + 首尾拇指落点漂移」轨迹：
     * - 对每个中间目标键，按 cornerPull (0..0.85) 向前后键连线中点回拉，产生真实圆角抄近道；
     * - 首尾按 endpointDriftKw 加入受控随机偏移；
     * - 沿整条折线做二次 B 样条平滑采样并赋予与真实速度匹配的时间戳。
     */
    private fun cornerCutStroke(
        kb: GlideKeyboard,
        code: String,
        speedKwPerSec: Float,
        cornerPull: Float,
        endpointDriftKw: Float,
        seed: Int,
    ): Triple<FloatArray, FloatArray, LongArray> {
        val rng = Random(seed)
        val collapsed = GlideDecoder.collapseRepeats(code)
        val u = kb.keyUnit
        val pts = ArrayList<Pair<Float, Float>>(collapsed.length)
        for (idx in collapsed.indices) {
            val c = kb.centers.getValue(collapsed[idx])
            var x = c.first
            var y = c.second
            if (idx == 0 || idx == collapsed.lastIndex) {
                val angle = rng.nextFloat() * (Math.PI * 2.0).toFloat()
                val r = endpointDriftKw * (0.4f + 0.6f * rng.nextFloat()) * u
                x += kotlin.math.cos(angle) * r
                y += kotlin.math.sin(angle) * r
            } else {
                val prev = kb.centers.getValue(collapsed[idx - 1])
                val next = kb.centers.getValue(collapsed[idx + 1])
                val midX = (prev.first + next.first) * 0.5f
                val midY = (prev.second + next.second) * 0.5f
                // 按拐角剧烈程度自动放大抄近道比例，再叠加轻度抖动
                val pull = (cornerPull * (0.75f + 0.45f * rng.nextFloat())).coerceIn(0f, 0.82f)
                x = x + (midX - x) * pull + (rng.nextFloat() - 0.5f) * 0.16f * u
                y = y + (midY - y) * pull + (rng.nextFloat() - 0.5f) * 0.16f * u
            }
            pts.add(x to y)
        }
        if (pts.size < 2) {
            val p = pts.first()
            return Triple(floatArrayOf(p.first, p.first + 1f), floatArrayOf(p.second, p.second), longArrayOf(0L, 40L))
        }
        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        val ts = ArrayList<Long>()
        var clockMs = 0L
        fun appendPoint(px: Float, py: Float) {
            if (xs.isNotEmpty()) {
                val dKw = hypot(px - xs.last(), py - ys.last()) / u
                if (dKw < 0.02f) return
                val dt = ((dKw / speedKwPerSec) * 1000f).toLong().coerceAtLeast(1L)
                clockMs += dt
            }
            xs.add(px)
            ys.add(py)
            ts.add(clockMs)
        }
        appendPoint(pts.first().first, pts.first().second)
        for (i in 1 until pts.size - 1) {
            val p0 = if (i == 1) pts[0] else ((pts[i - 1].first + pts[i].first) * 0.5f to (pts[i - 1].second + pts[i].second) * 0.5f)
            val p1 = pts[i]
            val p2 = if (i == pts.size - 2) pts.last() else ((pts[i].first + pts[i + 1].first) * 0.5f to (pts[i].second + pts[i + 1].second) * 0.5f)
            val spanKw = (hypot(p1.first - p0.first, p1.second - p0.second) + hypot(p2.first - p1.first, p2.second - p1.second)) / u
            val steps = max(6, (spanKw * 5f).toInt())
            for (s in 1..steps) {
                val t = s.toFloat() / steps
                val inv = 1f - t
                val bx = inv * inv * p0.first + 2f * inv * t * p1.first + t * t * p2.first
                val by = inv * inv * p0.second + 2f * inv * t * p1.second + t * t * p2.second
                appendPoint(bx, by)
            }
        }
        if (pts.size == 2) {
            val p0 = pts[0]
            val p1 = pts[1]
            val steps = max(8, (hypot(p1.first - p0.first, p1.second - p0.second) / u * 6f).toInt())
            for (s in 1..steps) {
                val t = s.toFloat() / steps
                appendPoint(p0.first + (p1.first - p0.first) * t, p0.second + (p1.second - p0.second) * t)
            }
        }
        appendPoint(pts.last().first, pts.last().second)
        return Triple(xs.toFloatArray(), ys.toFloatArray(), ts.toLongArray())
    }

    private fun classifyDropStage(
        rep: StageReport,
        reach: SyllableGlide.TargetReachabilityReport,
        isFixedTwoKey: Boolean,
    ): DropStage {
        if (rep.isTop1) return DropStage.TOP1_HIT
        if (rep.inPreviewPool8) return DropStage.IN_POOL8_NOT_TOP1
        if (rep.inGeomTop10) return DropStage.IN_GEOM10_NOT_POOL8
        if (rep.inJointBeamTop24 || rep.inClassicTop24) return DropStage.DEAD_AT_DTW_FILTER
        val reachableNow = if (isFixedTwoKey) reach.reachableRelaxedEdge else reach.reachableStrict
        if (reach.startDist > SyllableGlide.HIT_RADIUS || reach.endDist > SyllableGlide.HIT_RADIUS) {
            return DropStage.DEAD_AT_ENDPOINT
        }
        if (reach.missingKeyCount > 0) return DropStage.DEAD_AT_GRAPH_MISSING_KEY
        if (!reachableNow) return DropStage.DEAD_AT_GRAPH_STRAIGHT
        return DropStage.DEAD_AT_BEAM_PRUNE
    }

    @Test
    fun diagnoseRealExportedSamplesAndCornerCuttingBenchmarks() {
        val lmFile = File("D:/CyIME-Data/models/t9_ngram.lm")
        val lm = if (lmFile.isFile) runCatching { WordNgram.open(lmFile) }.getOrNull() else null
        println("=== LAYER-BY-LAYER GLIDE DROP-OFF DIAGNOSTIC (lm=${lm != null}) ===")

        // ---------- PART 1: 283 真实导出样本逐层诊断 ----------
        val defaultSamplesPath =
            "C:\\Users\\JC\\.gemini\\antigravity\\brain\\ddcd1d87-7626-4a03-8abb-f068fe372de2\\scratch\\cjime-glide-sanitized-20261204-001550.jsonl.gz"
        val samplesPath = System.getProperty("glide.samples.path") ?: defaultSamplesPath
        val samplesFile = File(samplesPath)
        if (samplesFile.isFile) {
            val allSamples = loadExportedSamples(samplesFile)
            val rowAspect = estimateRowAspect(allSamples)
            val phoneKb = keyboardWithRowAspect(rowAspect)
            val minX = phoneKb.centers.values.minOf { it.first }
            val minY = phoneKb.centers.values.minOf { it.second }
            val u = phoneKb.keyUnit

            val sdWords = pinyinCodes(entries, shoudao)
            val sdSyls = glideSyllables(entries, shoudao)
            val sdDecoder = GlideDecoder(phoneKb, sdWords, syllables = sdSyls)
            val sdGlide = SyllableGlide(phoneKb, sdSyls)
            val sdTrie = ChineseWordTrie.build(entries, wordsText, shoudao, sdGlide.syllableList, sdGlide.syllableToId)

            val fpWords = pinyinCodes(entries, null)
            val fpSyls = glideSyllables(entries, null)
            val fpDecoder = GlideDecoder(phoneKb, fpWords, syllables = fpSyls)
            val fpGlide = SyllableGlide(phoneKb, fpSyls)
            val fpTrie = ChineseWordTrie.build(entries, wordsText, null, fpGlide.syllableList, fpGlide.syllableToId)

            data class EvalRow(
                val sample: ExportedSample,
                val rep: StageReport,
                val reach: SyllableGlide.TargetReachabilityReport,
                val stage: DropStage,
            )

            val rows = ArrayList<EvalRow>(allSamples.size)
            for (s in allSamples) {
                val isShoudao = s.schema.contains("shoudao")
                val dec = if (isShoudao) sdDecoder else fpDecoder
                val sg = if (isShoudao) sdGlide else fpGlide
                val trie = if (isShoudao) sdTrie else fpTrie
                val px = FloatArray(s.xs.size) { minX + s.xs[it] * u }
                val py = FloatArray(s.ys.size) { minY + s.ys[it] * u }
                val rep = diagnoseStroke(dec, sg, trie, lm, s.goodCode, px, py, s.ts)
                val reach = sg.diagnoseTargetReachability(px, py, s.ts, s.goodCode)
                val stage = classifyDropStage(rep, reach, isFixedTwoKey = isShoudao)
                rows.add(EvalRow(s, rep, reach, stage))
            }

            fun printFunnel(title: String, subset: List<EvalRow>) {
                if (subset.isEmpty()) return
                val counts = DropStage.entries.associateWith { st -> subset.count { it.stage == st } }
                val n = subset.size
                val rescuedByRelaxedAll = subset.count {
                    it.stage in setOf(DropStage.DEAD_AT_ENDPOINT, DropStage.DEAD_AT_GRAPH_MISSING_KEY, DropStage.DEAD_AT_GRAPH_STRAIGHT) &&
                        it.reach.reachableRelaxedAll
                }
                val avgStart = subset.map { it.reach.startDist }.average()
                val avgEnd = subset.map { it.reach.endDist }.average()
                val avgWorstKey = subset.map { it.reach.maxKeyMinDist }.average()
                val p95Ms = subset.map { it.rep.latencyMs }.sorted()[((n - 1) * 0.95).toInt()]
                val top1 = subset.count { it.rep.isTop1 }
                val top3 = subset.count { it.rep.inTop3 }
                val pool8 = subset.count { it.rep.inPreviewPool8 }
                val beam = subset.count { it.rep.inJointBeamTop24 }
                val classic = subset.count { it.rep.inClassicTop24 }
                println(
                    "REAL [$title] n=$n | Top1=$top1(${"%.1f".format(100.0 * top1 / n)}%) " +
                        "Top3=$top3(${"%.1f".format(100.0 * top3 / n)}%) Pool8=$pool8 Beam24=$beam Classic24=$classic P95=${"%.1f".format(p95Ms)}ms"
                )
                println(
                    "  DROP_STAGES: TOP1=${counts[DropStage.TOP1_HIT]} " +
                        "IN_POOL8=${counts[DropStage.IN_POOL8_NOT_TOP1]} " +
                        "IN_GEOM10=${counts[DropStage.IN_GEOM10_NOT_POOL8]} " +
                        "DTW_KILL=${counts[DropStage.DEAD_AT_DTW_FILTER]} " +
                        "BEAM_PRUNE=${counts[DropStage.DEAD_AT_BEAM_PRUNE]} " +
                        "STRAIGHT_KILL=${counts[DropStage.DEAD_AT_GRAPH_STRAIGHT]} " +
                        "MISS_KEY=${counts[DropStage.DEAD_AT_GRAPH_MISSING_KEY]} " +
                        "ENDPOINT_KILL=${counts[DropStage.DEAD_AT_ENDPOINT]} " +
                        "(relax1.35/0.75 rescues=$rescuedByRelaxedAll, avgStart=${"%.2f".format(avgStart)}, avgEnd=${"%.2f".format(avgEnd)}, avgWorstKey=${"%.2f".format(avgWorstKey)})"
                )
            }

            println("\n--- REAL SAMPLES (file=${samplesFile.name}, n=${rows.size}, estimatedRowAspect=${"%.2f".format(rowAspect)}) ---")
            printFunnel("ALL_283", rows)
            printFunnel("REAL_ERRORS_ONLY(source!=confirm)", rows.filter { it.sample.source != "confirm" })
            printFunnel("LEN_1_2(<=4keys)", rows.filter { it.sample.goodCode.length <= 4 })
            printFunnel("LEN_3_4(5-8keys)", rows.filter { it.sample.goodCode.length in 5..8 })
            printFunnel("LEN_5_6(9-12keys)", rows.filter { it.sample.goodCode.length in 9..12 })
            printFunnel("LEN_7+(>=13keys)", rows.filter { it.sample.goodCode.length >= 13 })

            println("\n--- SAMPLE REAL MISSES (up to 20, longest first) ---")
            rows.filter { !it.rep.isTop1 }
                .sortedByDescending { it.sample.goodCode.length }
                .take(20)
                .forEach { r ->
                    println(
                        "  [${r.stage}] len=${r.sample.goodCode.length} src=${r.sample.source} " +
                            "good=${r.sample.goodCode} bad=${r.sample.badCode.ifEmpty { "-" }} pred=${r.rep.top1} " +
                            "startD=${"%.2f".format(r.reach.startDist)} endD=${"%.2f".format(r.reach.endDist)} " +
                            "maxKeyD=${"%.2f".format(r.reach.maxKeyMinDist)}(${r.reach.worstKey}) " +
                            "strict=${r.reach.reachableStrict} relaxEdge=${r.reach.reachableRelaxedEdge} relaxAll=${r.reach.reachableRelaxedAll} " +
                            "beam=${r.rep.inJointBeamTop24} classic=${r.rep.inClassicTop24} geom10=${r.rep.inGeomTop10}"
                    )
                }
        } else {
            println("REAL SAMPLES SKIPPED (not found: $samplesPath)")
        }

        // ---------- PART 2: 快滑切角 + 端点漂移基准（首道 / 小鹤 / 26键全拼） ----------
        val benchKb = keyboardWithRowAspect(1.46f)
        val benchPhrases = listOf(
            "wo men jin tian wan shang yi qi chi fan",
            "ni ming tian you shi jian chu lai kan dian ying ma",
            "zhe ge wen ti wo men xu yao ren zhen tao lun yi xia",
            "gang cai zai gong si mang wan le xian zai zhun bei hui jia",
            "ru guo ni you kong de hua ke yi gei wo da ge dian hua",
            "wo jue de zhe ci de xiao guo bi zhi qian hao hen duo",
            "jin tian tian qi zhen bu cuo wo men qu gong yuan san bu ba",
            "qing wen zhe ge di fang zen me zou ke yi gao su wo ma",
            "wo gang gang shou dao ni de xiao xi ma shang gei ni hui fu",
            "da jia zhou mo you shen me an pai yi qi chu qu wan ba",
            "ni hao",
            "wo men",
            "jin tian",
            "ming tian",
            "peng you",
            "gong zuo",
            "xie xie",
            "mei guan xi",
            "bu hao yi si",
            "zhen de hen hao",
        )

        data class SchemaSuite(val name: String, val scheme: DoublePinyinScheme?)
        val suites = listOf(
            SchemaSuite("SHOUDAO", shoudao),
            SchemaSuite("FLYPY", flypy),
            SchemaSuite("FULL_PINYIN", null),
        )
        val tiers = listOf(
            Triple("MODERATE_FAST(pull=0.35,drift=0.30,18kw/s)", 0.35f, 0.30f to 18f),
            Triple("GBOARD_FAST(pull=0.55,drift=0.50,24kw/s)", 0.55f, 0.50f to 24f),
            Triple("SLOPPY_STRESS(pull=0.72,drift=0.85,28kw/s)", 0.72f, 0.85f to 28f),
        )

        println("\n--- SYNTHETIC CORNER-CUTTING BENCHMARKS (portrait aspect=1.46, n=${benchPhrases.size}: 10 long + 10 short/med) ---")
        for (suite in suites) {
            val words = pinyinCodes(entries, suite.scheme)
            val syls = glideSyllables(entries, suite.scheme)
            val dec = GlideDecoder(benchKb, words, syllables = syls)
            val sg = SyllableGlide(benchKb, syls)
            val trie = ChineseWordTrie.build(entries, wordsText, suite.scheme, sg.syllableList, sg.syllableToId)
            val isDp = suite.scheme != null

            for ((tierName, pull, driftAndSpeed) in tiers) {
                val (drift, speed) = driftAndSpeed
                val counts = DropStage.entries.associateWith { 0 }.toMutableMap()
                var top1 = 0
                var top3 = 0
                var pool8 = 0
                var beam = 0
                var relaxRescues = 0
                val lats = ArrayList<Double>()
                for ((idx, phrase) in benchPhrases.withIndex()) {
                    val target = if (suite.scheme == null) {
                        phrase.replace(" ", "")
                    } else {
                        phrase.split(' ').joinToString("") { suite.scheme.code(it) ?: error(it) }
                    }
                    val (xs, ys, ts) = cornerCutStroke(benchKb, target, speedKwPerSec = speed, cornerPull = pull, endpointDriftKw = drift, seed = 500 + idx)
                    val rep = diagnoseStroke(dec, sg, trie, lm, target, xs, ys, ts)
                    val reach = sg.diagnoseTargetReachability(xs, ys, ts, target)
                    val stage = classifyDropStage(rep, reach, isFixedTwoKey = isDp)
                    counts[stage] = counts.getValue(stage) + 1
                    if (rep.isTop1) top1++
                    if (rep.inTop3) top3++
                    if (rep.inPreviewPool8) pool8++
                    if (rep.inJointBeamTop24) beam++
                    if (stage in setOf(DropStage.DEAD_AT_ENDPOINT, DropStage.DEAD_AT_GRAPH_MISSING_KEY, DropStage.DEAD_AT_GRAPH_STRAIGHT) && reach.reachableRelaxedAll) {
                        relaxRescues++
                    }
                    lats += rep.latencyMs
                }
                lats.sort()
                val p95 = lats[((lats.size - 1) * 0.95).toInt()]
                println(
                    "SYNTH [${suite.name}] $tierName | Top1=$top1/${benchPhrases.size} Top3=$top3 Pool8=$pool8 Beam24=$beam P95=${"%.1f".format(p95)}ms"
                )
                println(
                    "  STAGES: TOP1=${counts[DropStage.TOP1_HIT]} IN_POOL8=${counts[DropStage.IN_POOL8_NOT_TOP1]} " +
                        "DTW_KILL=${counts[DropStage.DEAD_AT_DTW_FILTER]} BEAM_PRUNE=${counts[DropStage.DEAD_AT_BEAM_PRUNE]} " +
                        "STRAIGHT_KILL=${counts[DropStage.DEAD_AT_GRAPH_STRAIGHT]} MISS_KEY=${counts[DropStage.DEAD_AT_GRAPH_MISSING_KEY]} " +
                        "ENDPOINT_KILL=${counts[DropStage.DEAD_AT_ENDPOINT]} (relax1.35/0.75 rescues=$relaxRescues)"
                )
            }
        }
        assertTrue(true)
    }

    private fun parseKeysObject(line: String): Map<Char, LetterKeyRect> {
        val marker = "\"keys\":{"
        val start = line.indexOf(marker)
        if (start < 0) return emptyMap()
        val end = line.indexOf("}", start + marker.length)
        if (end < 0) return emptyMap()
        val body = line.substring(start + marker.length, end)
        val out = LinkedHashMap<Char, LetterKeyRect>()
        val regex = Regex("\"([a-z])\":\\[([^\\]]+)\\]")
        for (m in regex.findAll(body)) {
            val ch = m.groupValues[1][0]
            val nums = m.groupValues[2].split(',').map { it.trim().toFloat() }
            if (nums.size == 4) {
                out[ch] = LetterKeyRect(nums[0], nums[1], nums[2], nums[3])
            }
        }
        return out
    }

    @Test
    fun diagnoseFastNaturalCaptureV3() {
        val path = System.getProperty("glide.fast.path")
            ?: "C:\\Users\\JC\\.gemini\\antigravity\\brain\\ddcd1d87-7626-4a03-8abb-f068fe372de2\\scratch\\cjime-glide-fast-capture-20261204-010131.jsonl.gz"
        val file = File(path)
        assertTrue("Fast capture file must exist: $path", file.isFile)
        val lmFile = File("D:/CyIME-Data/models/t9_ngram.lm")
        val lm = if (lmFile.isFile) runCatching { WordNgram.open(lmFile) }.getOrNull() else null

        val lines = java.util.zip.GZIPInputStream(file.inputStream())
            .bufferedReader(Charsets.UTF_8).readLines().filter { it.isNotBlank() }

        println("=== FAST NATURAL CAPTURE V3 DIAGNOSTIC (n=${lines.size}, lm=${lm != null}) ===")
        var top1Count = 0
        var top3Count = 0
        var pool8Count = 0
        var beam18Hit = 0
        var beamUnlimHit = 0
        var classicHit = 0
        var strictReach = 0
        var relaxEdgeReach = 0
        var relaxAllReach = 0
        var beam18Empty = 0

        for ((idx, line) in lines.withIndex()) {
            val schema = extractJsonString(line, "schema")
            val promptText = extractJsonString(line, "prompt_text")
            val targetCode = extractJsonString(line, "target_code")
            val xs = extractFloatArray(line, "xs")
            val ys = extractFloatArray(line, "ys")
            val ts = extractLongArray(line, "ts")
            val keyMap = parseKeysObject(line)
            val kb = GlideLexicon.keyboard(keyMap)
            val scheme = when {
                schema.contains("shoudao") -> shoudao
                schema.contains("flypy") -> flypy
                else -> null
            }
            val words = pinyinCodes(entries, scheme)
            val syls = glideSyllables(entries, scheme)
            val dec = GlideDecoder(kb, words, syllables = syls)
            val sg = SyllableGlide(kb, syls)
            val trie = ChineseWordTrie.build(entries, wordsText, scheme, sg.syllableList, sg.syllableToId)

            val tLat0 = System.nanoTime()
            val ctx = sg.buildLatticeContext(xs, ys, ts)
            val latMs = (System.nanoTime() - tLat0) / 1_000_000.0

            val tB18 = System.nanoTime()
            val prodBudget = when {
                ctx == null -> 28L
                ctx.n >= 220 -> 95L
                ctx.n >= 100 -> 45L
                else -> 28L
            }
            val beam18 = if (ctx != null) ChineseLatticeBeam.decodeFromContext(ctx, trie, lm, null, limit = 24, budgetMs = prodBudget) else emptyList()
            val b18Ms = (System.nanoTime() - tB18) / 1_000_000.0

            val tBU = System.nanoTime()
            val beamUnlim = if (ctx != null) ChineseLatticeBeam.decodeFromContext(ctx, trie, lm, null, limit = 24, budgetMs = 800L) else emptyList()
            val bUMs = (System.nanoTime() - tBU) / 1_000_000.0

            val classic = if (ctx != null) sg.decodeScoredFromContext(ctx, limit = 24) else emptyList()
            val geom = dec.decodeWithJointLm(xs, ys, limit = 10, ts = ts, wordTrie = trie, lm = lm, leftContext = null, isPreview = false)
            val pool = ChineseSentenceGlideScorer.buildPreviewPool(geom)
            val reach = sg.diagnoseTargetReachability(xs, ys, ts, targetCode)

            val rep = StageReport(
                target = targetCode,
                top1 = geom.firstOrNull()?.word.orEmpty(),
                hasLattice = ctx != null,
                inClassicTop24 = classic.any { it.code == targetCode },
                inJointBeamTop24 = beam18.any { it.code == targetCode },
                inGeomTop10 = geom.any { it.word == targetCode },
                inPreviewPool8 = pool.any { it.word == targetCode },
                inTop3 = geom.take(3).any { it.word == targetCode },
                isTop1 = geom.firstOrNull()?.word == targetCode,
                latencyMs = latMs + b18Ms,
            )
            val stage = classifyDropStage(rep, reach, isFixedTwoKey = scheme != null)
            val (ins, del, sub) = editOps(targetCode, rep.top1)
            val inBeamUnlim = beamUnlim.any { it.code == targetCode }
            val stepKw = ctx?.step ?: -1f

            if (rep.isTop1) top1Count++
            if (rep.inTop3) top3Count++
            if (rep.inPreviewPool8) pool8Count++
            if (rep.inJointBeamTop24) beam18Hit++
            if (inBeamUnlim) beamUnlimHit++
            if (rep.inClassicTop24) classicHit++
            if (reach.reachableStrict) strictReach++
            if (reach.reachableRelaxedEdge) relaxEdgeReach++
            if (reach.reachableRelaxedAll) relaxAllReach++
            if (beam18.isEmpty()) beam18Empty++

            println(
                "FAST #${"%02d".format(idx + 1)} [$stage] ${promptText} (${targetCode.length}k) " +
                    "frames=${reach.frameCount} step=${"%.2f".format(stepKw)} latMs=${"%.1f".format(latMs)} " +
                    "b18=${beam18.size}(${"%.1f".format(b18Ms)}ms,hit=${rep.inJointBeamTop24}) " +
                    "bUnlim=${beamUnlim.size}(${"%.1f".format(bUMs)}ms,hit=$inBeamUnlim) " +
                    "classicHit=${rep.inClassicTop24} geom10=${rep.inGeomTop10} " +
                    "strict=${reach.reachableStrict} relaxE=${reach.reachableRelaxedEdge} relaxA=${reach.reachableRelaxedAll} " +
                    "maxKeyD=${"%.2f".format(reach.maxKeyMinDist)}(${reach.worstKey}) " +
                    "err(i=$ins,d=$del,s=$sub) | target=$targetCode pred=${rep.top1} bUnlimTop1=${beamUnlim.firstOrNull()?.code ?: "-"}"
            )
        }
        println(
            "FAST SUMMARY n=${lines.size}: Top1=$top1Count Top3=$top3Count Pool8=$pool8Count " +
                "Beam18Hit=$beam18Hit(empty=$beam18Empty) BeamUnlimHit=$beamUnlimHit Classic24Hit=$classicHit " +
                "ReachStrict=$strictReach ReachRelaxEdge=$relaxEdgeReach ReachRelaxAll=$relaxAllReach"
        )
        assertTrue(true)
    }
}
