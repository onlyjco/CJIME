package com.kingzcheung.xime.rime

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 14 键编码条：首选是英文词、混合词或没有读音的短语时不再显示大写原码（用户 11-13「1.15.68 修的十四键 bug 又回来了」）。
 * 1.15.69 起 14 键能打英文和混合词，1.15.82 起 B站 这类混合词按权重常排第一，它们的注释对不上合并键。
 */
class Merged14ReadingFallbackTest {
    @Test fun firstReadingThatCoversEveryKeyWins() {
        assertEquals("ni'hao", merged14PreeditFrom("BUGaO", "BUGaO", listOf("ni hao", "bu gao")))
    }

    @Test fun englishTopShowsItsOwnLetters() {
        // ok：o 在 op、k 在 jk；英文词没有拼音注释，用它自己的字母。
        assertEquals("ok", merged14PreeditFrom("OJ", "OJ", listOf("", "ok")))
    }

    @Test fun mixedOrUnreadTopFallsBackToTheNextReading() {
        // 首选 B站 的注释是空的，第二个 霸占 的读音 ba zhan 对得上每个键。
        assertEquals("ba'zhan", merged14PreeditFrom("BaZGaB", "BaZGaB", listOf("", "ba zhan")))
    }

    @Test fun nothingFitsLowercasesRawMergedTokens() {
        // 无候选匹配或非法拼音（如 av 后继续打字）走 Rime fallback 时，内部大写合并键协议码必须转小写显示。
        assertEquals("qe", merged14PreeditFrom("QE", "QE", listOf("", "zhong guo", "")))
        assertEquals("qe", merged14PreeditFrom("QE", "QE", emptyList()))
        assertEquals("a vgao", merged14PreeditFrom("avGAO", "a vGAO", listOf("a")))
        assertEquals("a cgao", merged14PreeditFrom("ACGAO", "a CGAO", listOf("a")))
    }

    @Test fun syllableTypedShortTakesTheReadingsBeginning() {
        // 11-29 平板 14 键 guangg：首选广告（guang gao）只按了 gao 的 g，编码条显示 guabg'g（bn 键显示成 b）。
        assertEquals("guang'g", merged14Preedit("GUABGG", "guabg g", "guang gao"))
        assertEquals("guang'ga", merged14Preedit("GUABGGA", "guabg ga", "guang gao"))
        assertEquals("guang'g", merged14PreeditFrom("GUABGG", "guabg g", listOf("guang gao", "guang")))
        // 中间的音节简拼：zhong 只按了 z。
        assertEquals("z'guo", merged14Preedit("ZGUO", "z guo", "zhong guo"))
        // 键不是读音开头、段数不同：照旧 Rime 的编码。
        assertEquals("guabg m", merged14Preedit("GUABGm", "guabg m", "guang gao"))
        assertEquals("guabgg", merged14Preedit("GUABGG", "guabgg", "guang gao"))
    }

    @Test fun neighborCorrectedOrFuzzySyllablePreservesOtherSyllableReadings() {
        // wohaodajiahao 删掉 h 后引擎输入 QOAODAJUAGAO，前段邻键纠错 O->U 读成 qiao，
        // 后续完全匹配的 da/jia/hao 必须保持真实读音，不能整句掉回左字母 qoao'da'jua'gao。
        assertEquals(
            "qoao'da'jia'hao",
            merged14PreeditFrom("QOAODAJUAGAO", "qoao da jua gao", listOf("qiao da jia hao")),
        )
        // 若后面有完全匹配的候选（如 wo ao da jia hao），仍优先整句匹配。
        assertEquals(
            "wo'ao'da'jia'hao",
            merged14PreeditFrom("QOAODAJUAGAO", "qoao da jua gao", listOf("qiao da jia hao", "wo ao da jia hao")),
        )
        // 模糊音导致某一段长度不等（如 zao vs zhao）：其余音节仍保留真实读音。
        assertEquals(
            "zao'da'jia'hao",
            merged14PreeditFrom("ZAODAJUAGAO", "zao da jua gao", listOf("zhao da jia hao")),
        )
        // 仅前缀候选匹配（整句注释为“纠错”等非拼音文本）：已匹配的前缀段替换为真实读音。
        assertEquals(
            "wo'hao'da'jua'gao",
            merged14PreeditFrom("QOGAODAJUAGAO", "qo gao da jua gao", listOf("纠错", "wo hao")),
        )
        // 邻键纠错导致前段段数不同但总键数一致（5 段 qo'ao'da'jua'gao 对 4 音节 qiao da jia hao）：后段仍保留真实读音。
        assertEquals(
            "qo'ao'da'jia'hao",
            merged14PreeditFrom("QOAODAJUAGAO", "qo ao da jua gao", listOf("qiao da jia hao")),
        )
    }

    @Test fun customFourteenWithStandaloneVHandlesJqxyVAndNeighborCorrectionWithoutUppercaseLeak() {
        // 用户自建“v 移到最右”十四键：zx, cb, nm, v（v 是单字母键发小写 v）。
        val customGroups = listOf("qw", "er", "ty", "ui", "op", "as", "df", "gh", "jk", "l", "zx", "cb", "nm", "v")
        // 1. 直接输入 jv/qv/xv/yv 对应词典读音 ju/qu/xu/yu：v 与 j/q/x/y 后的 u 等价，整句正确匹配小写显示。
        assertEquals(
            "ju'qiu'gao'su'wo'ba",
            merged14PreeditFrom(
                raw = "JvQUUGAOAUQOCA",
                preedit = "jv quu gao au qo ca",
                readings = listOf("ju qiu gao su wo ba"),
                groups = customGroups,
                strictLowercase = true,
            ),
        )
        assertEquals(
            "qu",
            merged14PreeditFrom("Qv", "qv", listOf("qu"), groups = customGroups, strictLowercase = true),
        )
        assertEquals(
            "xu",
            merged14PreeditFrom("Zv", "zv", listOf("xu"), groups = customGroups, strictLowercase = true),
        )
        assertEquals(
            "yu",
            merged14PreeditFrom("Tv", "tv", listOf("yu"), groups = customGroups, strictLowercase = true),
        )
        // 2. 首段 Jv 被邻键纠错成 lv（绿球告诉我吧）：partialMerged14Preedit 绝对不能因为首段 J!=l 而把整串退回大写 JvQUUGAUQBA。
        val corrected = merged14PreeditFrom(
            raw = "JvQUUGAOAUQOCA",
            preedit = "jv quu gao au qo ca",
            readings = listOf("lv qiu gao su wo ba"),
            groups = customGroups,
            strictLowercase = true,
        )
        assertEquals("jv'qiu'gao'su'wo'ba", corrected)
        // 3. 即使 PinyinEditDisplay 直接收到不匹配的原始大写输入，也必须对合并键大写协议字母做小写兜底。
        assertEquals(
            "jvquugauqca",
            PinyinEditDisplay(raw = "JvQUUGAUQCA", preedit = "mismatch", groups = customGroups).text,
        )
    }
}
