package com.kingzcheung.xime.speech

import org.junit.Assert.assertEquals
import org.junit.Test

/** 二次校正把关：第二遍改的汉字要过词组模型，过不了的地方留第一遍的字，标点照第二遍。 */
class SecondPassGateTest {
    /** Small word model: listed words and pairs; any other pair costs the word's own probability minus 2. */
    private class FakeModel(private val unigrams: Map<String, Double>, private val pairs: Map<Pair<String, String>, Double>) : WordLanguageModel {
        private val words = unigrams.keys.toList()
        override fun id(text: String) = words.indexOf(text)
        override fun unigram(id: Int) = if (id < 0) -18.0 else unigrams.getValue(words[id])
        override fun bigram(history: Int, word: Int): Double {
            if (word < 0) return -18.0
            if (history < 0) return unigram(word)
            return pairs[words[history] to words[word]] ?: (unigram(word) - 2)
        }
        override fun trigram(history2: Int, history: Int, word: Int) = bigram(history, word)
    }

    private val model = FakeModel(
        mapOf("帮我" to -8.0, "帮" to -9.0, "我" to -6.0, "拿" to -9.0, "那" to -8.0, "个" to -6.0, "那个" to -7.0, "快递" to -9.0,
            "浅绿" to -12.0, "浅" to -11.0, "绿" to -10.0, "米灰" to -13.0, "这些" to -7.0, "开会" to -9.0, "点" to -7.0,
            "今天" to -8.0, "天气" to -9.0, "不错" to -8.0, "很" to -6.0),
        mapOf(("帮我" to "拿") to -2.0, ("拿" to "个") to -1.0, ("个" to "快递") to -2.0, ("今天" to "天气") to -2.0,
            ("天气" to "很") to -2.0, ("很" to "不错") to -1.0))
    private val gate = SecondPassGate(model)

    @Test fun `a second-pass word the model never saw goes back to the first pass, punctuation stays`() {
        assertEquals("试了一下，浅绿米灰这些。", gate.merge("试了一下浅绿米灰这些", "试了一下，嵌绿米灰这些。"))
    }

    @Test fun `a correction the model prefers is taken`() {
        assertEquals("帮我拿个快递。", gate.merge("帮我那个快递", "帮我拿个快递。"))
    }

    @Test fun `a second pass that the model scores clearly worse is put back`() {
        assertEquals("帮我拿个快递吧。", gate.merge("帮我拿个快递吧", "帮我那个快递吧。"))
    }

    @Test fun `digits and English from the second pass are always taken`() {
        assertEquals("3点开会。", gate.merge("三点开会", "3点开会。"))
        assertEquals("打开 WiFi。", gate.merge("打开 why fi", "打开 WiFi。"))
    }

    @Test fun `identical text, an empty first pass or an empty second pass is the second pass`() {
        assertEquals("今天天气很不错。", gate.merge("今天天气很不错", "今天天气很不错。"))
        assertEquals("今天天气很不错。", gate.merge("", "今天天气很不错。"))
        assertEquals("", gate.merge("今天天气很不错", ""))
    }

    @Test fun `added or dropped characters follow the second pass`() {
        assertEquals("今天天很不错。", gate.merge("今天天气很不错", "今天天很不错。"))
        assertEquals("今天天气嵌很不错。", gate.merge("今天天气很不错", "今天天气嵌很不错。"))
    }

    @Test fun `only the rejected place goes back, other changes in the same sentence stay`() {
        assertEquals("3点帮我拿个快递吧。", gate.merge("三点帮我拿个快递吧", "3点帮我那个快递吧。"))
    }

    @Test fun `regions are aligned on letters and digits only`() {
        val regions = diffRegions("abcd".map { it.toString() }, "abxd".map { it.toString() })
        assertEquals(listOf(Region(2, 3, 2, 3)), regions)
        assertEquals(emptyList<Region>(), diffRegions(listOf("a"), listOf("a")))
        assertEquals(listOf(Region(0, 0, 0, 1)), diffRegions(emptyList(), listOf("a")))
    }

    @Test fun `dropped negation in second pass is protected while punctuation stays`() {
        val negModel = FakeModel(
            mapOf("不" to -6.0, "要" to -6.0, "不要" to -6.0, "删" to -8.0, "没" to -6.0, "有" to -6.0, "没有" to -6.0, "收到" to -7.0),
            mapOf(("不要" to "删") to -2.0, ("要" to "删") to -2.5, ("没有" to "收到") to -2.0, ("有" to "收到") to -2.5),
        )
        val negGate = SecondPassGate(negModel)
        assertEquals("不要删。", negGate.merge("不要删", "要删。"))
        assertEquals("没有收到。", negGate.merge("没有收到", "有收到。"))
    }

    @Test fun `digit truncation is protected while equivalent Chinese-to-Arabic ITN is accepted`() {
        assertEquals("15点开会。", gate.merge("十五点开会", "15点开会。"))
        assertEquals("123个。", gate.merge("一百二十三个", "123个。"))
        assertEquals("版本1.16。", gate.merge("版本1.16", "版本1.6。"))
        assertEquals("2026年。", gate.merge("2026年", "206年。"))
    }

    @Test fun `known personal terms in first pass are protected against second-pass truncation or homophone drift`() {
        val termModel = FakeModel(
            mapOf("切" to -7.0, "到" to -6.0, "首" to -8.0, "道" to -8.0, "手" to -7.0, "双拼" to -9.0, "这" to -6.0, "是" to -5.0),
            emptyMap(),
        )
        val termGate = SecondPassGate(termModel, knownTerms = setOf("cjime", "首道双拼"))
        assertEquals("这是CJIME。", termGate.merge("这是CJIME", "这是CJIM。"))
        assertEquals("切到首道双拼。", termGate.merge("切到首道双拼", "切到手到双拼。"))
    }

    @Test fun `valid English terms in first pass are protected against homophone drift truncation and gluing`() {
        val enGate = SecondPassGate(null, enWords = setOf("github", "codex", "wifi", "normal", "enjoy", "tony"))
        assertEquals("打开GitHub。", enGate.merge("打开 GitHub", "打开给它。"))
        assertEquals("用 codex 写代码。", enGate.merge("用 codex 写代码", "用 Cex 写代码。"))
        assertEquals("Gemini Claude 都好用。", enGate.merge("Gemini Claude 都好用", "Germanymanclo 都好用。"))
        assertEquals("打开 WiFi。", enGate.merge("打开 why fi", "打开 WiFi。"))
    }

    @Test fun `rejected multi-character span keeps internal punctuation from second pass`() {
        val termGate = SecondPassGate(null, knownTerms = setOf("首道双拼"))
        assertEquals("切到首道，双拼。", termGate.merge("切到首道双拼", "切到手打，霜品。"))
        val enGate = SecondPassGate(null, enWords = setOf("github", "codex"))
        assertEquals("用GitHub，codex。", enGate.merge("用 GitHub codex", "用给它，代码。"))
        assertEquals("don't stop", enGate.merge("don't stop", "别，停下"))
        assertEquals("用GitHub，codex。", enGate.merge("用 GitHub codex", "用给，它、代码。"))
    }

    @Test fun `dropping a complete version tail segment or negation with adverb is rejected`() {
        val g = SecondPassGate(null)
        assertEquals("版本1.15.100。", g.merge("版本1.15.100", "版本1.15。"))
        assertEquals("版本1.15.100。", g.merge("版本1.15.100", "版本1.15.10。"))
        assertEquals("请不要立即发送。", g.merge("请不要立即发送", "请发送。"))
        assertEquals("我不会？", g.merge("我不会", "我？"))
        assertEquals("版本1.15.100.", g.merge("版本1.15.100", "版本1.15."))
        assertEquals("版本", g.merge("版本。", "版本"))

        // 词组模型已加载（含词库未覆盖与完整覆盖两种场景）时，连带删除与同句组合场景同样不能被吞掉或错位
        assertEquals("版本1.15.100。", gate.merge("版本1.15.100", "版本1.15。"))
        assertEquals("请不要立即发送。", gate.merge("请不要立即发送", "请发送。"))
        assertEquals("我不会？", gate.merge("我不会", "我？"))

        val fullLmGate = SecondPassGate(
            FakeModel(
                mapOf(
                    "请" to -6.0, "不要" to -6.0, "立即" to -7.0, "发送" to -7.0,
                    "升级" to -7.0, "到" to -6.0, "版本" to -7.0, "我" to -6.0, "不会" to -6.0,
                ),
                mapOf(
                    ("请" to "发送") to -2.0, ("请" to "升级") to -2.0,
                    ("请" to "不要") to -2.0, ("不要" to "立即") to -2.5,
                    ("立即" to "发送") to -2.0, ("立即" to "升级") to -2.0,
                    ("升级" to "到") to -1.5, ("到" to "版本") to -2.0,
                ),
            ),
        )
        assertEquals("请不要立即发送。", fullLmGate.merge("请不要立即发送", "请发送。"))
        assertEquals("我不会？", fullLmGate.merge("我不会", "我？"))
        assertEquals(
            "请不要立即升级到版本1.15.100。",
            fullLmGate.merge("请不要立即升级到版本1.15.100", "请升级到版本1.15。"),
        )
        assertEquals(
            "版本1.15.100，请不要立即发送。",
            fullLmGate.merge("版本1.15.100请不要立即发送", "版本1.15，请发送。"),
        )
        assertEquals("我不发送。", fullLmGate.merge("我不发送", "我发送。"))
        assertEquals("版本1.15，2026年", fullLmGate.merge("版本1.15 2026年", "版本1.15，年"))
    }
}
