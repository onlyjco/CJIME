package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 「语音纠错」：用户列的错词上屏前换成正词，一次替换，不连锁。 */
class VoiceCorrectionsTest {
    private fun fix(rules: String, text: String) = VoiceCorrections.parse(rules).apply(text)

    @Test fun replacesListedWords() {
        val rules = "南崩=难绷\n塞伯朋克=赛博朋克"
        assertEquals("这也太难绷了，赛博朋克。", fix(rules, "这也太南崩了，塞伯朋克。"))
        assertEquals("难绷难绷", fix(rules, "南崩南崩"))
        assertEquals("没有错词", fix(rules, "没有错词"))
    }

    @Test fun separators() {
        // 严格按半角 = 与全角 ＝ 分隔，两侧空格原样当作前后内容识别，不自动裁剪。
        assertNull(VoiceCorrections.parseLine("  南崩   难绷 "))
        assertNull(VoiceCorrections.parseLine("Visual Studio"))
        assertEquals("Visual Studio", VoiceCorrections.parseCustomTerm("  Visual Studio  "))
        assertEquals("南崩" to "难绷", VoiceCorrections.parseLine("南崩=难绷"))
        assertEquals("南崩" to "难绷", VoiceCorrections.parseLine("南崩＝难绷"))
        assertEquals("南崩 " to " 难绷", VoiceCorrections.parseLine("南崩 = 难绷"))
        assertEquals("南崩" to " 难绷", VoiceCorrections.parseLine("南崩= 难绷"))
        assertEquals("南崩 " to "难绷", VoiceCorrections.parseLine("南崩 =难绷"))
        assertNull(VoiceCorrections.parseLine("南崩 → 难绷"))
        assertNull(VoiceCorrections.parseLine("南崩->难绷"))
        assertNull(VoiceCorrections.parseLine("南崩\t难绷"))
        assertEquals("cyber punk" to "Cyberpunk", VoiceCorrections.parseLine("cyber punk=Cyberpunk"))
        assertNull(VoiceCorrections.parseLine(""))
        assertNull(VoiceCorrections.parseLine("南崩"))
        assertNull(VoiceCorrections.parseLine("难绷=难绷"))
        assertEquals(2, VoiceCorrections.parse("南崩=难绷\n\n只有一个词\n塞伯朋克＝赛博朋克\n").size)
        // 带空格的前后内容按原样精确替换（如把 "A" 替换成带前导空格的 " B"）。
        assertEquals("测试 难绷", fix("南崩= 难绷", "测试南崩"))
        // 同错词后写优先：旧正词「南蹦」不得泄漏进热词候选。
        assertEquals(listOf("难绷"), VoiceCorrections.extractHotwords("南崩=南蹦\n南崩=难绷"))
    }

    @Test fun longestFirstAndNoChain() {
        assertEquals("赛博朋克", fix("塞伯=赛博\n塞伯朋克=赛博朋克", "塞伯朋克"))
        // 甲→乙、乙→丙：换上去的乙不再被换成丙。
        assertEquals("乙", fix("甲=乙\n乙=丙", "甲"))
        assertEquals("乙丙", fix("甲=乙\n乙=丙", "甲乙"))
        // 正词里含错词也不会越换越长。
        assertEquals("他们", fix("他=他们", "他"))
    }

    @Test fun laterLineWins() = assertEquals("难绷", fix("南崩=南蹦\n南崩=难绷", "南崩"))

    @Test fun englishWholeWordsIgnoringCase() {
        val rules = "cat=Kat\nwifi=Wi-Fi"
        assertEquals("Kat category Kat", fix(rules, "cat category Cat"))
        assertEquals("连上Wi-Fi了", fix(rules, "连上WiFi了"))
        assertEquals("wifis", fix(rules, "wifis"))
    }

    @Test fun singleColumnEnglishTermsPreserveExactCasingAndAllowSpaces() {
        val rules = "CJIME\nGitHub\nVisual Studio\nMacBook Pro"
        val parsed = VoiceCorrections.parse(rules)
        assertEquals(0, parsed.size)
        assertEquals(listOf("CJIME", "GitHub", "Visual Studio", "MacBook Pro"), parsed.customTerms)
        assertEquals(
            "我在 GitHub 用 Visual Studio 写 CJIME，githubs 不动。",
            parsed.apply("我在 github 用 visual studio 写 cjime，githubs 不动。"),
        )
        assertEquals(
            "新买的 MacBook Pro 很顺手",
            parsed.apply("新买的 macbook pro 很顺手"),
        )
        // 显式双列规则优先于单列自动大小写规整。
        assertEquals("我的GitHub", fix("GitHub\ngithub=我的GitHub", "github"))
    }

    // 中文没有词边界：错词出现在更长的词里也会换，词表要写得够长。
    @Test fun chineseMatchesInsideLongerText() = assertEquals("云难绷塌", fix("南崩=难绷", "云南崩塌"))

    @Test fun emptyListLeavesTextAlone() {
        assertEquals("南崩", fix("", "南崩"))
        assertEquals(0, VoiceCorrections.of("").size)
    }

    @Test fun cacheFollowsTheText() {
        assertEquals("难绷", VoiceCorrections.of("南崩=难绷").apply("南崩"))
        assertEquals("南蹦", VoiceCorrections.of("南崩=南蹦").apply("南崩"))
    }

    // 预览只说到一半时不动，说完整了再换，和定稿一致。
    @Test fun partialThenFinal() {
        val c = VoiceCorrections.parse("南崩=难绷")
        assertEquals("太南", c.apply("太南"))
        assertEquals("太难绷", c.apply("太南崩"))
    }

    @Test fun singleColumnCustomTermsAndHotwords() {
        val rules = "赛博棚客\n南崩=难绷\nCJIME\nVisual Studio\n单\n"
        val c = VoiceCorrections.parse(rules)
        assertEquals(1, c.size)
        assertEquals(listOf("赛博棚客", "CJIME", "Visual Studio"), c.customTerms)
        assertEquals(4, c.totalCount)
        assertEquals(listOf("赛博棚客", "难绷", "CJIME", "Visual Studio"), VoiceCorrections.extractHotwords(rules))
    }

    @Test fun phoneticCustomTermReplacementStrictAndFuzzy() {
        val table = com.kingzcheung.xime.handwriting.HanziPinyin.parse(sequenceOf(
            "赛\tsài",
            "塞\tsāi/sài/sè",
            "博\tbó",
            "伯\tbó/bǎi",
            "棚\tpéng",
            "朋\tpéng",
            "彭\tpéng",
            "盆\tpén",
            "客\tkè",
            "克\tkè",
            "真\tzhēn",
            "珍\tzhēn",
            "增\tzēng",
        ))
        val c = VoiceCorrections.parse("赛博棚客\n珍盆")
        // 严格同音：各种同音识别错误都被兜底成「赛博棚客」，且不跨标点。
        assertEquals("这是赛博棚客，塞伯，朋克不动。", c.apply("这是赛博朋克，塞伯，朋克不动。", table))
        assertEquals("赛博棚客", c.apply("塞伯彭克", table))
        // 默认严格同音时不把「盆(pen)」误匹配成「棚(peng)」，「增(zeng)」不匹配「珍(zhen)」。
        assertEquals("赛博盆克", c.apply("赛博盆克", table))
        // 开启对应模糊音（en/eng）后可兼容前后鼻音偏差。
        val fuzzyEn = setOf(com.kingzcheung.xime.settings.SpellingPatches.Fuzzy.EN)
        assertEquals("赛博棚客", c.apply("赛博盆克", table, fuzzyEn))
    }
}
