package com.kingzcheung.xime.rime

import org.junit.Assert.*
import org.junit.Test

class PinyinEditBufferTest {
    @Test fun limitsEditingToPhoneticChineseModes() {
        listOf("rime_ice", "t9_pinyin", "pinyin_14jian", "double_pinyin_flypy").forEach { assertTrue(PinyinEditBuffer.supports(it)) }
        listOf("japanese", "japanese_kana", "wubi86", "english").forEach { assertFalse(PinyinEditBuffer.supports(it)) }
    }
    @Test fun keepsRealBoundariesAndUmlautAsV() {
        assertEquals("nv'er", PinyinEditBuffer.normalized("Nü er"))
        assertEquals("ni'hao", PinyinEditBuffer.normalized("ni hao"))
    }
    @Test fun mergingAdjacentSeparatorsPreservesTheCaret() {
        assertEquals("a'b" to 2, PinyinEditBuffer.mergeSeparators("a''b", 2))
        assertEquals("a'b" to 2, PinyinEditBuffer.mergeSeparators("a'''b", 4))
        assertEquals("a'b" to 3, PinyinEditBuffer.mergeSeparators("a'''b", 5))
        assertEquals("a'b" to 0, PinyinEditBuffer.mergeSeparators("a'b", 0))
    }
    /** 11-09 平板：ni'hao 在 ni 后面连删两下，剩下的开头分隔符显示成「‘hao」，光标在它后面也删不掉。 */
    @Test fun leadingSeparatorsLeftByDeletingAreDropped() {
        assertEquals("hao" to 0, PinyinEditBuffer.dropLeadingSeparators("'hao", 0))
        assertEquals("hao" to 0, PinyinEditBuffer.dropLeadingSeparators("''hao", 1))
        assertEquals("hao" to 2, PinyinEditBuffer.dropLeadingSeparators("'hao", 3))
        assertEquals("" to 0, PinyinEditBuffer.dropLeadingSeparators("'", 1))
        // 中间和末尾的分隔符不动。
        assertEquals("n'hao" to 1, PinyinEditBuffer.dropLeadingSeparators("n'hao", 1))
        assertEquals("ni'" to 3, PinyinEditBuffer.dropLeadingSeparators("ni'", 3))
    }
    @Test fun trailingSeparatorsLeftByDeletingAreDropped() {
        assertEquals("ni" to 2, PinyinEditBuffer.dropTrailingSeparators("ni'", 3))
        assertEquals("ni" to 2, PinyinEditBuffer.dropTrailingSeparators("ni''", 3))
        assertEquals("ni" to 1, PinyinEditBuffer.dropTrailingSeparators("ni'", 1))
        assertEquals("" to 0, PinyinEditBuffer.dropTrailingSeparators("'", 1))
        assertEquals("n'hao" to 1, PinyinEditBuffer.dropTrailingSeparators("n'hao", 1))
    }
    @Test fun mapsCaretOnBothSidesOfASeparator() {
        assertEquals(2, mapCodeOffset("ni'hao", "ni'hao", 2))
        assertEquals(3, mapCodeOffset("ni'hao", "ni'hao", 3))
        assertEquals(2, mapCodeOffset("ni'hao", "nihao", 3))
        assertEquals(3, mapCodeOffset("ni''hao", "ni'hao", 4))
    }
    @Test fun engineBoundariesAreVisibleButDoNotChangeTheEditableCode() {
        val display = PinyinEditDisplay("xiugaishuru", "xiu'gai'shu'ru")
        assertEquals("xiu'gai'shu'ru", display.text)
        assertEquals(3, display.rawOffset(3))
        assertEquals(3, display.rawOffset(4))
        assertEquals(4, display.displayOffset(3))
        assertEquals(11, display.rawOffset(display.text.length))
        val explicit = PinyinEditDisplay("ni''hao", "ni'hao")
        assertEquals("ni''hao", explicit.text)
        assertEquals(4, explicit.rawOffset(4))
    }
    @Test fun incompatibleOrOldPreeditNeverRewritesRawKeys() {
        assertEquals("nih", PinyinEditDisplay("nih", "ni'hao").text)
        assertEquals("nihk", PinyinEditDisplay("nihk", "ni'hao").text)
        assertEquals("ni'426", PinyinEditBuffer.normalizedT9("ni 426"))
    }
    @Test fun nineKeyDigitsShowEngineReadingWithReversibleCaretOffsets() {
        val display = PinyinEditDisplay("ni'426", "ni'hao", true)
        assertEquals("ni'hao", display.text)
        for (i in 0..6) assertEquals(i, display.rawOffset(display.displayOffset(i)))
        assertEquals("ni'hen", PinyinEditDisplay("ni436", "ni'hen", true).text)
        // A stale reading cannot replace literal letters the user explicitly entered.
        assertEquals("ni'426", PinyinEditDisplay("ni'426", "mi'hao", true).text)
    }

    @Test fun editorKeepsItsEditableSeparatorsWhenEngineCaretChangesSegmentation() {
        assertEquals("ni'hao", PinyinEditDisplay("ni'hao", "ni h ao", includeAutomaticBoundaries = false).text)
        assertEquals("nihao", PinyinEditDisplay("nihao", "ni hao", includeAutomaticBoundaries = false).text)
        assertEquals("你ni'hao", pinyinPreviewText("你ni hao"))
        assertEquals("xiu'gai'shu'ru", pinyinPreviewText("xiu gai shu ru"))
        assertEquals("ni'hao", editablePreeditText("ni hao", "double_pinyin_flypy", false))
        assertEquals("ni hao", editablePreeditText("ni hao", "double_pinyin_flypy", true))
        assertEquals("ni hao", editablePreeditText("ni hao", "english", false))
    }

    @Test fun nineKeyCaretInsideTheReadingMapsToTheKeysBeforeIt() {
        // xu'yao|jia'ge: candidates must cover the five keys of xu yao, not the whole code.
        val text = "xu'yao'jia'ge"
        assertEquals(5, codeKeysBefore(text, 6))
        assertEquals(5, codeKeysBefore(text, 7))
        assertEquals(5, offsetAfterCodeKeys("9892654243", 5))
        // Manual delimiters in the code are skipped both ways; the caret stays before them.
        assertEquals(5, offsetAfterCodeKeys("98926'54243", 5))
        assertEquals(6, offsetAfterCodeKeys(text, codeKeysBefore("98926'54243", 5)))
        assertEquals(0, offsetAfterCodeKeys("9892654243", codeKeysBefore(text, 0)))
        assertEquals(10, offsetAfterCodeKeys("9892654243", codeKeysBefore(text, text.length)))
        assertEquals(text.length, offsetAfterCodeKeys(text, 99))
    }

    @Test fun keysLeftAfterAPartialChoiceKeepTheReadingTheUserSaw() {
        // xu'ya|o'jia'ge: 需 takes xu, the rest still reads yao jia ge; 呀 then leaves o jia ge.
        assertEquals("yao jia ge", dropReadingKeys("xu yao jia ge", 2))
        assertEquals("ao jia ge", dropReadingKeys("xu yao jia ge", 3))
        assertEquals("o jia ge", dropReadingKeys("yao jia ge", 2))
        assertEquals("", dropReadingKeys("xu yao", 5))
    }

    @Test fun doublePinyinTapInTheInputBoxMovesTheEditCaretToThoseKeys() {
        // 11-08: 小鹤双拼, tapping after shuang and deleting removed the last key instead.
        val session = PinyinEditSession(1, "double_pinyin_flypy", "ulpb", "", "", "ulpb", 4, false)
        assertEquals(2, session.editOffset("shuang pin", 6))
        assertEquals(2, session.editOffset("shuang'pin", 7))
        assertEquals(4, session.editOffset("shuang'pin", 10))
        assertEquals(6, session.copy(caret = 2).inlineOffset("shuang'pin"))
        val confirmed = PinyinEditSession(1, "double_pinyin_flypy", "nihcul", "nihc", "你好", "ul", 2, false)
        assertEquals(0, confirmed.editOffset("你好shuang", 2))
        assertEquals(2, confirmed.editOffset("你好shuang", 8))
        // Full pinyin keeps its own one-to-one path; unrelated text is still rejected.
        assertNull(PinyinEditSession(1, "rime_ice", "ulpb", "", "", "ulpb", 4, false).editOffset("shuang'pin", 6))
        assertNull(session.editOffset("ni'hao", 2))
    }

    /** 点屏上拼音打开编辑：按「点在第几个字母后面」对位置，带声调、空格、隔音符、汉字前缀都不影响。 */
    @Test fun shownPreeditLettersMapBackToTheCode() {
        assertEquals(5, preeditLettersBefore("wǒ'men shi", 7))
        assertEquals(0, preeditLettersBefore("我们 shi", 3))
        assertEquals("跳过前面选好的汉字", 3, offsetAfterPreeditLetters("我们 shi hao", 0))
        assertEquals(6, offsetAfterPreeditLetters("我们 shi hao", 3))
        assertEquals(10, offsetAfterPreeditLetters("wo men shi", 99))
        assertFalse(isPreeditLetter('|'))
        assertFalse(isPreeditLetter('\u200B'))
        assertTrue(isPreeditLetter(';'))
        assertTrue(isPreeditLetter('7'))
    }

    @Test fun restorePreeditTailSeparatorsPreservesSyllableBoundariesAfterCaret() {
        assertEquals("wo'men'dou'shi",
            restorePreeditTailSeparators("womendoushi", "womendoushi", 2, 0, "wo'men'dou'shi"))
        assertEquals("ni hao'ma",
            restorePreeditTailSeparators("ni haoma", "nihaoma", 5, 0, "ni'hao'ma"))
        assertEquals("wo men'dou'shi",
            restorePreeditTailSeparators("wo mendoushi", "womendoushi", 3, 0, "wo'men'dou'shi"))
        assertEquals("你好wo'men'dou'shi",
            restorePreeditTailSeparators("你好womendoushi", "nihaowomendoushi", 7, 5, "wo'men'dou'shi"))
        assertEquals("shuang'pb'vi",
            restorePreeditTailSeparators("shuangpbvi", "ulpbvi", 2, 0, "ul'pb'vi"))
        assertEquals("wo'men|'dou'shi", pinyinPreviewText("wo men| dou'shi"))
    }

    @Test fun externalSchemaKeepsAlphabetCharsAndMapsShownSyllablesToRawKeys() {
        val allowed = { c: Char -> c in '0'..'9' || c in setOf('/', ';', '`', '\\') }
        assertEquals("niRE7/a", PinyinEditBuffer.normalizedExternal("niRE7/a", keepCase = true, isAllowed = allowed))
        assertEquals("nire7/a", PinyinEditBuffer.normalizedExternal("niRE7/a", keepCase = false, isAllowed = allowed))
        assertEquals("ni'hd", PinyinEditBuffer.normalizedExternal("ni hd", keepCase = true, isAllowed = allowed))

        val shoudao = PinyinEditSession(1, "wanxiang_pro", "nihd", "", "", "nihd", 4, false)
        assertEquals(0, shoudao.approximateExternalEditOffset("nǐ'hǎo", 0))
        assertEquals(2, shoudao.approximateExternalEditOffset("nǐ'hǎo", 2))
        assertEquals(4, shoudao.approximateExternalEditOffset("nǐ'hǎo", 5))

        val segmented = PinyinEditSession(1, "wanxiang_pro", "nihd", "", "", "ni'hd", 5, false)
        assertEquals(2, segmented.approximateExternalEditOffset("nǐ'hǎo", 2))
        assertEquals(5, segmented.approximateExternalEditOffset("nǐ'hǎo", 5))
    }

    @Test fun mixedPreeditUsesUnifiedApostropheSeparatorsAndKeepsEnglishWordIntact() {
        val formatted = pinyinPreviewText("wo xx yd ve ge  feature  ni")
        assertEquals("wo'xx'yd've'ge'feature'ni", formatted)
        assertEquals("wo'xx'yd've'ge'feature'ni", pinyinPreviewText("wo xx yd ve ge feature ni"))
        // Must stay idempotent across repeated preview formatting passes (ImeSessionController + CandidateBar).
        assertEquals(formatted, pinyinPreviewText(formatted))

        assertEquals("wo'xiang'yao'zhe'ge'featu", pinyinPreviewText("wo xiang yao zhe ge  featu"))
        assertEquals("feature'ni'hao", pinyinPreviewText("feature  ni hao"))
        assertEquals("wo'de'Debug", pinyinPreviewText("wo de  Debug"))
        assertEquals("t;'feature", pinyinPreviewText("t;  feature"))

        // Caret mapping and edit offset remain 1-to-1 with raw letters across intact English boundaries.
        val session = PinyinEditSession(1, "double_pinyin_shoudao", "woxxydvegefeatureni", "", "", "woxxydvegefeatureni", 17, false)
        assertEquals("wo'xx'yd've'ge'feature'ni", PinyinEditBuffer.normalized(formatted))
        assertEquals(22, session.inlineOffset(formatted))
        assertEquals(10, session.editOffset(formatted, 14))
        assertEquals(17, session.editOffset(formatted, 22))
    }

    @Test
    fun resolveMergedPreeditPrefixDropsPrefixWhenPreeditIsPurePinyinAfterSentenceEdit() {
        // 局部改字确认后，C++ 返回纯拼音 preedit（不含中文前缀），此时不能把 confirmedText 拼回开头。
        val (confirmed, prefix) = resolveMergedPreeditPrefix(
            preedit = "wo'jin'dou'yin'le",
            confirmed = 12,
            prefix = "我进抖音了",
        )
        assertEquals(0, confirmed)
        assertEquals("", prefix)

        // 普通半句选字场景：preedit 以 confirmedText 开头，应保留前缀与已确认编码长度。
        val (partialConfirmed, partialPrefix) = resolveMergedPreeditPrefix(
            preedit = "我进dou'yin'le",
            confirmed = 5,
            prefix = "我进",
        )
        assertEquals(5, partialConfirmed)
        assertEquals("我进", partialPrefix)
    }
}
