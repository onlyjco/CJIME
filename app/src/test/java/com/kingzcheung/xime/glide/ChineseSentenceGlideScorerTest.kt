package com.kingzcheung.xime.glide

import com.kingzcheung.xime.speech.WordLanguageModel
import org.junit.Assert.assertEquals
import org.junit.Test

class ChineseSentenceGlideScorerTest {

    private class FakeWordLm(
        private val words: Map<String, Int>,
        private val unigrams: Map<Int, Double>,
        private val bigrams: Map<Pair<Int, Int>, Double> = emptyMap(),
        private val trigrams: Map<Triple<Int, Int, Int>, Double> = emptyMap(),
    ) : WordLanguageModel {
        override fun id(word: String): Int = words[word] ?: -1

        override fun unigram(id: Int): Double = unigrams[id] ?: -14.0

        override fun bigram(h1: Int, w: Int): Double = bigrams[h1 to w] ?: unigram(w)

        override fun trigram(h2: Int, h1: Int, w: Int): Double =
            trigrams[Triple(h2, h1, w)] ?: bigram(h1, w)
    }

    @Test
    fun rerankPromotesFluentSentenceAndDeduplicatesAlternatives() {
        val lm = FakeWordLm(
            words = mapOf(
                "我们" to 1,
                "今天" to 2,
                "去看" to 3,
                "电影" to 4,
                "卧" to 5,
                "门" to 6,
                "金" to 7,
                "添" to 8,
            ),
            unigrams = mapOf(
                1 to -4.2, 2 to -4.5, 3 to -5.1, 4 to -4.8,
                5 to -9.5, 6 to -9.2, 7 to -9.4, 8 to -9.8,
            ),
            trigrams = mapOf(
                Triple(-1, 1, 2) to -1.2,
                Triple(1, 2, 3) to -1.1,
                Triple(2, 3, 4) to -1.0,
            ),
        )

        val candidates = listOf(
            GlideCandidate(word = "wmjbtkdm", cost = 1.10f, listed = false),
            GlideCandidate(word = "wmjbtxwqkdmy", cost = 1.28f, listed = false),
            GlideCandidate(word = "wmjbtxwqqkdmy", cost = 1.35f, listed = false),
            GlideCandidate(word = "wo", cost = 1.90f, listed = true),
        )

        val previews = mapOf(
            "wmjbtkdm" to ChineseSentenceGlideScorer.SentencePreview("卧门金添"),
            "wmjbtxwqkdmy" to ChineseSentenceGlideScorer.SentencePreview("我们今天去看电影"),
            "wmjbtxwqqkdmy" to ChineseSentenceGlideScorer.SentencePreview("我们今天去看电影"),
            "wo" to ChineseSentenceGlideScorer.SentencePreview("我"),
        )

        val result = ChineseSentenceGlideScorer.rerank(
            candidates = candidates,
            leftContext = null,
            lm = lm,
        ) { code -> previews[code] }

        assertEquals("wmjbtxwqkdmy", result.winnerCode)
        assertEquals("我们今天去看电影", result.winnerText)
        // 第二条与胜出编码映射为相同汉字整句的 wmjbtxwqqkdmy 应被去重过滤，避免候选栏出现重复句。
        assertEquals(listOf("wmjbtkdm", "wo"), result.alternativeCodes)
    }

    @Test
    fun rerankPenalizesUnresolvedAsciiOutputs() {
        val lm = FakeWordLm(
            words = mapOf("你好" to 1, "世界" to 2),
            unigrams = mapOf(1 to -4.0, 2 to -4.2),
            trigrams = mapOf(Triple(-1, 1, 2) to -1.5),
        )
        val candidates = listOf(
            GlideCandidate("nhvj", cost = 0.80f, listed = false),
            GlideCandidate("nhuj", cost = 1.05f, listed = false),
        )
        val result = ChineseSentenceGlideScorer.rerank(candidates, null, lm) { code ->
            when (code) {
                "nhvj" -> ChineseSentenceGlideScorer.SentencePreview("nhvj")
                "nhuj" -> ChineseSentenceGlideScorer.SentencePreview("你好世界")
                else -> null
            }
        }
        assertEquals("nhuj", result.winnerCode)
        assertEquals("你好世界", result.winnerText)
    }

    @Test
    fun rerankPreviewsLongReservedCandidateFromSlotNineBeforeEarlyStop() {
        val lm = FakeWordLm(
            words = mapOf(
                "我们" to 1, "今天" to 2, "晚上" to 3, "一起" to 4, "吃饭" to 5, "吧" to 6,
                "我" to 7, "门" to 8, "金" to 9, "天" to 10,
            ),
            unigrams = mapOf(
                1 to -3.8, 2 to -4.0, 3 to -4.2, 4 to -4.1, 5 to -4.3, 6 to -4.4,
                7 to -8.5, 8 to -9.0, 9 to -9.1, 10 to -8.8,
            ),
            trigrams = mapOf(
                Triple(-1, 1, 2) to -1.0,
                Triple(1, 2, 3) to -1.0,
                Triple(2, 3, 4) to -1.0,
                Triple(3, 4, 5) to -1.0,
                Triple(4, 5, 6) to -1.0,
            ),
        )
        // 前 8 项全部在 MAX_GEOMETRY_SPREAD=2.8 内，且第 1 项大幅领先第 2 项（足以触发 idx>=3 提前退出）；
        // 正确 6 字长句原排第 9 位并带有 longReserved=true，必须被排进前 3 位接受 Rime 预演并反超夺冠。
        val candidates = listOf(
            GlideCandidate("wmjb", cost = 1.05f, listed = true),
            GlideCandidate("wmjd", cost = 1.70f, listed = true),
            GlideCandidate("wmjk", cost = 1.72f, listed = true),
            GlideCandidate("wmjl", cost = 1.74f, listed = true),
            GlideCandidate("wmjm", cost = 1.76f, listed = true),
            GlideCandidate("wmjn", cost = 1.78f, listed = true),
            GlideCandidate("wmjp", cost = 1.80f, listed = true),
            GlideCandidate("wmjq", cost = 1.82f, listed = true),
            GlideCandidate("wmjbwuyqifba", cost = 1.45f, listed = false, longReserved = true),
            GlideCandidate("wmjbxxyqifba", cost = 1.85f, listed = false, longReserved = true),
        )
        val previewed = ArrayList<String>()
        val result = ChineseSentenceGlideScorer.rerank(
            candidates = candidates,
            leftContext = null,
            lm = lm,
            fixedTwoKey = true,
        ) { code ->
            previewed += code
            when (code) {
                "wmjbwuyqifba" -> ChineseSentenceGlideScorer.SentencePreview("我们今天晚上一起吃饭吧", inputText = code)
                "wmjbxxyqifba" -> ChineseSentenceGlideScorer.SentencePreview("我门金天", inputText = code)
                else -> ChineseSentenceGlideScorer.SentencePreview("我门", inputText = code)
            }
        }
        assertEquals("wmjbwuyqifba", result.winnerCode)
        assertEquals("我们今天晚上一起吃饭吧", result.winnerText)
        assertEquals(true, previewed.size <= ChineseSentenceGlideScorer.MAX_PREVIEW_CANDIDATES)
        assertEquals(true, "wmjbwuyqifba" in previewed.take(ChineseSentenceGlideScorer.MIN_PREVIEW_CANDIDATES))
    }

    @Test
    fun rerankPenalizesIncompleteSixteenKeyFixedTwoKeyOutput() {
        val lm = FakeWordLm(
            words = mapOf("我们今" to 1, "我们" to 2, "今天" to 3, "晚上" to 4, "吃饭" to 5),
            unigrams = mapOf(1 to -3.5, 2 to -4.0, 3 to -4.1, 4 to -4.2, 5 to -4.3),
            trigrams = mapOf(
                Triple(-1, 2, 3) to -1.2,
                Triple(2, 3, 4) to -1.2,
                Triple(3, 4, 5) to -1.2,
            ),
        )
        // 16 键双拼完整应覆盖 8 个音节；仅输出 3 个汉字的残缺候选即使 preedit 无空格也不能被当成完整项。
        val candidates = listOf(
            GlideCandidate("aaaaaaaaaaaaaaaa", cost = 1.00f, listed = false),
            GlideCandidate("wmjbwuyqifbaaabb", cost = 1.45f, listed = false),
        )
        val result = ChineseSentenceGlideScorer.rerank(
            candidates = candidates,
            leftContext = null,
            lm = lm,
            fixedTwoKey = true,
        ) { code ->
            when (code) {
                "aaaaaaaaaaaaaaaa" -> ChineseSentenceGlideScorer.SentencePreview("我们今", preeditText = "", inputText = code)
                "wmjbwuyqifbaaabb" -> ChineseSentenceGlideScorer.SentencePreview("我们今天晚上吃饭", preeditText = "", inputText = code)
                else -> null
            }
        }
        assertEquals("wmjbwuyqifbaaabb", result.winnerCode)
        assertEquals("我们今天晚上吃饭", result.winnerText)
    }
}
