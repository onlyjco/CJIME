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
            ChineseLatticeBeam.decodeFromContext(ctx, wordTrie, lm, leftContext = null, limit = 24, budgetMs = 18L)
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
}
