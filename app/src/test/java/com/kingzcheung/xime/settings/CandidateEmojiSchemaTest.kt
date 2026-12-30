package com.kingzcheung.xime.settings

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 「候选里显示表情」（默认关）：26 键雾凇方案自带表情过滤，九键、14 键方案补上同一个过滤和开关（GitHub #2）。 */
class CandidateEmojiSchemaTest {
    private val chinese = File("src/main/assets/rime_chinese")

    @Test fun nineAndFourteenKeySchemasCarryTheEmojiFilterOffByDefault() {
        for (name in listOf("t9_pinyin", "pinyin_14jian", "double_pinyin_flypy_14jian")) {
            val text = File(chinese, "$name.schema.yaml").readText()
            assertTrue(name, text.contains("  - name: emoji\n    reset: 0\n"))
            // 表情排在繁体转换前面，开着繁体输出时词仍会转成正体，表情原样保留（与雾凇 26 键同序）。
            val emoji = text.indexOf("    - simplifier@emoji\n")
            assertTrue(name, emoji >= 0 && emoji < text.indexOf("    - simplifier@traditionalize\n"))
            assertTrue(name, text.contains("\nemoji:\n  option_name: emoji\n  opencc_config: emoji.json\n"))
        }
    }

    @Test fun rimeIceKeepsItsEmojiFilterAndTable() {
        val root = File("build/generated/chinese-assets/rime_ice")
        assertTrue(File(root, "rime_ice.schema.yaml").readText().contains("    - simplifier@emoji"))
        assertTrue(File(root, "opencc/emoji.json").isFile)
        assertTrue(File(root, "opencc/emoji.txt").isFile)
        assertTrue(File(root, "opencc/others.txt").isFile)
    }

    /** #496：表情开关只出表情。others.txt（月份英文、偏旁、数学符号）不再挂在表情上，表情表里也没有货币和 © ® ™。 */
    @Test fun emojiFilterGivesOnlyEmoji() {
        val root = File("build/generated/chinese-assets/rime_ice/opencc")
        val config = File(root, "emoji.json").readText()
        assertTrue(config.contains("emoji.txt") && !config.contains("others.txt"))
        val rows = File(root, "emoji.txt").readLines().filter { '\t' in it }.associate { row ->
            row.substringBefore('\t') to row.substringAfter('\t').split(' ').drop(1)
        }
        assertTrue(rows.getValue("开心").isNotEmpty())
        assertTrue("人民币" !in rows && "版权符号" !in rows)
        assertTrue(rows.values.flatten().none { it in setOf("¥", "$", "€", "£", "©", "®", "™") })
    }

    @Test fun candidateEmojiAreCommonOnes() {
        val root = File("build/generated/chinese-assets/rime_ice/opencc")
        val config = File(root, "emoji.json").readText()
        assertTrue(config.contains("\"file\": \"cyime_emoji.txt\"") && !config.contains("\"file\": \"emoji.txt\""))
        val rows = File(root, "cyime_emoji.txt").readLines().filter { '\t' in it }.associate { row ->
            row.substringBefore('\t') to row.substringAfter('\t').split(' ').drop(1)
        }
        assertTrue("悬浮" !in rows)
        // 国旗与旧频率表未收录的 2018 年后常用新表情已放行。
        assertTrue(rows.getValue("新加坡").contains("🇸🇬"))
        assertTrue(rows.getValue("日本").contains("🇯🇵"))
        assertTrue(rows.getValue("香港").contains("🇭🇰"))
        assertTrue(rows.getValue("奶茶").contains("🧋"))
        assertTrue(rows.getValue("红包").contains("🧧"))
        assertTrue(rows.getValue("开心").contains("😄") && rows.getValue("点赞").contains("👍"))
        assertTrue(rows.getValue("捂脸").isNotEmpty())
        assertTrue(File(root, "emoji.txt").readLines().any { it.startsWith("悬浮\t") })
        val allConfig = File(root, "cyime_emoji_all.json").readText()
        assertTrue(allConfig.contains("\"file\": \"emoji.txt\"") && !allConfig.contains("others.txt"))
        val ice = File("build/generated/chinese-assets/rime_ice")
        for (name in listOf("rime_ice", "double_pinyin_flypy")) {
            val text = File(ice, "$name.schema.yaml").readText().replace("\r\n", "\n")
            val allIdx = text.indexOf("    - simplifier@cyime_emoji_all\n")
            val commonIdx = text.indexOf("    - simplifier@emoji")
            assertTrue(name, allIdx >= 0 && allIdx < commonIdx)
            assertTrue(name, text.contains("\ncyime_emoji_all:\n  option_name: cyime_emoji_all\n  opencc_config: cyime_emoji_all.json\n"))
        }
        for (name in listOf("t9_pinyin", "pinyin_14jian", "double_pinyin_flypy_14jian", "cyime_zhuyin",
            "wubi86", "wubi86_pinyin", "wubi86_trad", "wubi86_trad_pinyin", "wubi98")) {
            val text = File(chinese, "$name.schema.yaml").readText().replace("\r\n", "\n")
            val allIdx = text.indexOf("    - simplifier@cyime_emoji_all\n")
            val commonIdx = text.indexOf("    - simplifier@emoji\n")
            assertTrue(name, allIdx >= 0 && allIdx < commonIdx)
            assertTrue(name, text.contains("\ncyime_emoji_all:\n  option_name: cyime_emoji_all\n  opencc_config: cyime_emoji_all.json\n"))
        }
        // 中文常用方框汉字（6 个精简白名单）放行进入候选表情表，不污染「有/无/月/指/得」。
        assertTrue(rows.getValue("可").contains("🉑") && rows.getValue("可以").contains("🉑"))
        assertTrue(rows.getValue("禁止").contains("🈲"))
        assertTrue(rows.getValue("合格").contains("🈴"))
        assertTrue(rows.getValue("空位").contains("🈳"))
        assertTrue(rows.getValue("满座").contains("🈵"))
        assertTrue(rows.getValue("秘密").any { it.replace("\uFE0F", "") == "㊙" })
        assertTrue(rows["有"].orEmpty().none { it.replace("\uFE0F", "") == "🈶" })
        assertTrue(rows["无"].orEmpty().none { it.replace("\uFE0F", "") == "🈚" })
        assertTrue(rows["月"].orEmpty().none { it.replace("\uFE0F", "") == "🈷" })
    }
}
