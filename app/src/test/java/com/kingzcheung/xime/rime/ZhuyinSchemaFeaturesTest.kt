package com.kingzcheung.xime.rime

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 设置 › 语言与方案 › 中文输出 里的时间日期、表情、符号名，注音也要出（用户反馈 11-12：注音打「开心」「时间」不出）。
 * 三张表按简体词查，必须排在转正体（simplifier@zh_tw）之前；14 键是同一套滤镜。
 */
class ZhuyinSchemaFeaturesTest {
    private fun filters(name: String): List<String> {
        val text = File("src/main/assets/rime_chinese/$name.schema.yaml").readText()
        val block = text.substringAfter("  filters:\n").lineSequence()
            .takeWhile { it.startsWith("    ") || it.trimStart().startsWith("#") }
        return block.map { it.trim() }.filter { it.startsWith("- ") }.map { it.removePrefix("- ") }.toList()
    }

    @Test fun zhuyinRunsTheChineseOutputFiltersBeforeTaiwanForms() {
        val zhuyin = filters("cyime_zhuyin")
        val k14 = filters("pinyin_14jian")
        val zhTw = zhuyin.indexOf("simplifier@zh_tw")
        assertTrue(zhTw >= 0)
        for (feature in listOf("cyime_datetime", "simplifier@emoji", "simplifier@cyime_symbols")) {
            assertTrue("14 键应有 $feature", feature in k14)
            val at = zhuyin.indexOf(feature)
            assertTrue("注音缺 $feature", at >= 0)
            assertTrue("$feature 要在 zh_tw 之前（表按简体词查）", at < zhTw)
        }
        val text = File("src/main/assets/rime_chinese/cyime_zhuyin.schema.yaml").readText()
        assertTrue(text.contains("\nemoji:\n  option_name: emoji\n  opencc_config: emoji.json\n"))
        assertTrue(text.contains("\ncyime_symbols:\n  option_name: cyime_symbol_names\n  opencc_config: cyime_symbols.json\n"))
        val eraseBareSingleIdx = text.indexOf("- erase/^[ZCSrzcsiuv]\$/")
        val deriveTone5Idx = text.indexOf("- derive/^([^0-9]+)\$/\${1}5/")
        val abbrevInitialIdx = text.indexOf("- abbrev/^([bpmfdtnlgkhjqxZCSrzcs]).+\$/\$1/")
        assertTrue("应在生成 1~5 声调后、abbrev 前移除无声调单键精确码，避免 ㄒㄧㄢˋ ㄗ 被「馅子」压死「现在」",
            deriveTone5Idx >= 0 && eraseBareSingleIdx > deriveTone5Idx && abbrevInitialIdx > eraseBareSingleIdx)
        assertTrue(text.contains("- abbrev/^([iuv]).+\$/\$1/"))
        assertTrue(text.contains("- abbrev/^([iuv]).+([0-9])\$/\$1\$2/"))

        val toneLua = File("src/main/assets/rime_chinese/lua/cyime_zhuyin_tone.lua").readText()
        assertTrue("声调滤镜应按候选跨度 _end 分段刷新", toneLua.contains("cand._end") && toneLua.contains("flush_later"))
        assertTrue("简体输出应覆盖一简多繁多音并集（含干/发/只/斗等）", toneLua.contains("SIMP_MULTI_TONES") && toneLua.contains("干"))
    }

    private data class AlgebraCode(val code: String, val abbreviated: Boolean = false)

    private fun schemaSpellings(pinyin: String): Set<AlgebraCode> {
        val text = File("src/main/assets/rime_chinese/cyime_zhuyin.schema.yaml").readText().replace("\r\n", "\n")
        val rules = text.substringAfter("  algebra:\n")
            .substringBefore("\ntranslator:")
            .lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("- ") }
            .map { it.removePrefix("- ").trim('\'', '"') }
            .toList()
        var codes = setOf(AlgebraCode(pinyin))
        for (rule in rules) {
            if (rule.startsWith("xlit|")) {
                val fields = rule.split('|')
                val from = fields[1]
                val to = fields[2]
                assertTrue("xlit 长度不一致", from.length == to.length)
                codes = codes.map { item ->
                    item.copy(code = item.code.map { ch ->
                        val index = from.indexOf(ch)
                        if (index >= 0) to[index] else ch
                    }.joinToString(""))
                }.toSet()
                continue
            }
            val fields = rule.split('/')
            val operation = fields[0]
            val regex = Regex(fields[1])
            val replacement = fields.getOrElse(2) { "" }
            fun transform(value: String): String = regex.replace(value) { match ->
                var result = replacement
                for (i in match.groupValues.indices.reversed()) {
                    result = result.replace("\${$i}", match.groupValues[i]).replace("\$$i", match.groupValues[i])
                }
                result
            }
            val next = linkedSetOf<AlgebraCode>()
            for (item in codes) {
                val matched = regex.containsMatchIn(item.code)
                when (operation) {
                    "erase" -> if (!matched) next += item
                    "xform" -> next += if (matched) item.copy(code = transform(item.code)) else item
                    "derive", "abbrev" -> {
                        next += item
                        if (matched) next += AlgebraCode(transform(item.code), item.abbreviated || operation == "abbrev")
                    }
                    else -> error("未支持的拼写运算 $rule")
                }
            }
            codes = next
        }
        return codes
    }

    @Test fun bareSingleSyllablesAndTwentyConflictsFollowAlgebraContract() {
        val bare = mapOf(
            "zhi" to "5", "chi" to "t", "shi" to "g", "ri" to "b", "zi" to "y",
            "ci" to "h", "si" to "n", "yi" to "u", "wu" to "j", "yu" to "m",
        )
        val tones = listOf(" ", "6", "3", "4", "7")
        for ((pinyin, key) in bare) {
            val actual = schemaSpellings(pinyin)
            assertTrue("$pinyin 无声调精确码应移除", AlgebraCode(key, false) !in actual)
            assertTrue("$pinyin 裸单键简拼应保留", AlgebraCode(key, true) in actual)
            for (tone in tones) {
                assertTrue("$pinyin 带调精确码丢失: $key$tone", AlgebraCode(key + tone, false) in actual)
            }
        }
        for ((pinyin, key) in mapOf("a" to "8", "o" to "i", "e" to "k")) {
            assertTrue("$pinyin 精确码不应被移除", AlgebraCode(key, false) in schemaSpellings(pinyin))
        }
        data class Conflict(val word: String, val pinyin: String, val initial: String, val full: String)
        val conflicts = listOf(
            Conflict("这样", "zhe", "5", "5k"), Conflict("中国", "zhong", "5", "5j/"),
            Conflict("出来", "chu", "t", "tj"), Conflict("成功", "cheng", "t", "t/"),
            Conflict("什么", "shen", "g", "gp"), Conflict("生活", "sheng", "g", "g/"),
            Conflict("然后", "ran", "b", "b0"), Conflict("认为", "ren", "b", "bp"),
            Conflict("现在", "zai", "y", "y9"), Conflict("最近", "zui", "y", "yjo"),
            Conflict("才能", "cai", "h", "h9"), Conflict("从来", "cong", "h", "hj/"),
            Conflict("黑色", "se", "n", "nk"), Conflict("所以", "suo", "n", "nji"),
            Conflict("应该", "ying", "u", "u/"), Conflict("因为", "yin", "u", "up"),
            Conflict("我们", "wo", "j", "ji"), Conflict("问题", "wen", "j", "jp"),
            Conflict("原来", "yuan", "m", "m0"), Conflict("月亮", "yue", "m", "m,"),
        )
        for (c in conflicts) {
            val actual = schemaSpellings(c.pinyin)
            assertTrue("${c.word} 完整拼写丢失", AlgebraCode(c.full, false) in actual)
            assertTrue("${c.word} 单键简拼丢失", AlgebraCode(c.initial, true) in actual)
            for (tone in tones) {
                assertTrue("${c.word} 带调简拼丢失 tone=$tone", AlgebraCode(c.initial + tone, true) in actual)
                assertTrue("${c.word} 带调全拼丢失 tone=$tone", AlgebraCode(c.full + tone, false) in actual)
            }
        }
    }
}
