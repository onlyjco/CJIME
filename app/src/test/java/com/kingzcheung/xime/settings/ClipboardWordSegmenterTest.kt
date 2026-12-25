package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardWordSegmenterTest {
    @Test fun splitCharactersSplitsChineseEnglishAndDigitsCharacterByCharacter() {
        val text = "今天abc12"
        val tokens = ClipboardWordSegmenter.splitCharacters(text)
        assertEquals(listOf("今", "天", "a", "b", "c", "1", "2"), tokens)
        assertEquals(text, tokens.joinToString(""))
    }

    @Test fun splitCharactersPreservesSpacesNewlinesCrlfAndSurrogatePairs() {
        val text = "你好 \n\r\n😀𠀀！"
        val tokens = ClipboardWordSegmenter.splitCharacters(text)
        assertEquals(listOf("你", "好", " ", "\n", "\r\n", "😀", "𠀀", "！"), tokens)
        assertEquals(text, tokens.joinToString(""))
    }

    @Test fun splitChunksKeepsUrlsAlphanumericWordsAndRoundTripsLosslessly() {
        val text = "请看 https://example.com/a?b=1 和 BV1xx411c7mD，电话13800138000\r\n你好😀！"
        val chunks = ClipboardWordSegmenter.split(text)
        assertEquals(text, chunks.joinToString(""))
        assertTrue(chunks.contains("https://example.com/a?b=1"))
        assertTrue(chunks.contains("BV1xx411c7mD"))
        assertTrue(chunks.contains("13800138000"))
        assertTrue(chunks.contains("\r\n"))
        assertTrue(chunks.contains("😀"))
        assertTrue(chunks.contains("！"))
    }

    @Test fun expandChunkAtSplitsInPlaceAndRemapsSelection() {
        val parts = listOf("你好", "world", "！")
        assertTrue(ClipboardWordSegmenter.isExpandableChunk("你好"))
        assertFalse(ClipboardWordSegmenter.isExpandableChunk("\r\n"))
        assertFalse(ClipboardWordSegmenter.isExpandableChunk("😀"))

        // 选中了被拆开的词块以及后面的标点
        val (expanded, selected) = ClipboardWordSegmenter.expandChunkAt(parts, listOf(0, 2), 0)
        assertEquals(listOf("你", "好", "world", "！"), expanded)
        assertEquals(listOf(0, 1, 3), selected)

        // 展开一个未选中的词块，只顺延其后下标
        val (expanded2, selected2) = ClipboardWordSegmenter.expandChunkAt(parts, listOf(0, 2), 1)
        assertEquals(listOf("你好", "w", "o", "r", "l", "d", "！"), expanded2)
        assertEquals(listOf(0, 6), selected2)
    }

    @Test fun expandAllAndRestoreChunksPreservesWholeChunkSelections() {
        val initial = listOf("你好", "abc", "！")
        val (chars, charSelected) = ClipboardWordSegmenter.expandAllToCharacters(initial, listOf(0, 2))
        assertEquals(listOf("你", "好", "a", "b", "c", "！"), chars)
        assertEquals(listOf(0, 1, 5), charSelected)

        val (restored, restoredSelected) = ClipboardWordSegmenter.restoreChunks(chars, charSelected, initial)
        assertEquals(initial, restored)
        assertEquals(listOf(0, 2), restoredSelected)
    }

    @Test fun emptyInputReturnsEmptyList() {
        assertEquals(emptyList<String>(), ClipboardWordSegmenter.split(""))
        assertEquals(emptyList<String>(), ClipboardWordSegmenter.splitCharacters(""))
    }

    @Test fun keepsEmailsDatesTagsConsecutivePunctuationAndPartitionsByLine() {
        val text = "【顺丰速运】2026-12-13 14:30 联系 test@example.com……\n第二行内容"
        val chunks = ClipboardWordSegmenter.split(text)
        assertEquals(text, chunks.joinToString(""))
        assertTrue(chunks.contains("【顺丰速运】"))
        assertTrue(chunks.contains("2026-12-13"))
        assertTrue(chunks.contains("14:30"))
        assertTrue(chunks.contains("test@example.com"))
        assertTrue(chunks.contains("……"))
        assertTrue(chunks.contains("\n"))
        val lines = com.kingzcheung.xime.ui.keyboard.partitionSplitPartsByLine(chunks)
        assertEquals(2, lines.size)
        assertEquals("\n", chunks[lines[0].last()])
        assertEquals("第二行内容", lines[1].joinToString("") { chunks[it] })
    }

    @Test fun keepsChineseAddressesAndShortPhrasesIntact() {
        val simpleAddr = "北京市朝阳区建国路88号"
        assertEquals(listOf(simpleAddr), ClipboardWordSegmenter.split(simpleAddr))

        val longAddr = "广东省深圳市南山区科技园高新南一道9号A座1203室"
        assertEquals(listOf(longAddr), ClipboardWordSegmenter.split(longAddr))

        val inlineAddr = "请送到广东省深圳市南山区科技园高新南一道9号A座1203室谢谢"
        val inlineChunks = ClipboardWordSegmenter.split(inlineAddr)
        assertEquals(inlineAddr, inlineChunks.joinToString(""))
        assertTrue("inlineChunks=$inlineChunks", inlineChunks.contains(longAddr))

        val withPhone = "电话13800138000北京市朝阳区建国路88号"
        val phoneChunks = ClipboardWordSegmenter.split(withPhone)
        assertEquals(withPhone, phoneChunks.joinToString(""))
        assertTrue("phoneChunks=$phoneChunks", phoneChunks.contains("13800138000"))
        assertTrue("phoneChunks=$phoneChunks", phoneChunks.contains(simpleAddr))

        val shortPhrase = "今天天气真好我们出去玩"
        assertEquals(listOf(shortPhrase), ClipboardWordSegmenter.split(shortPhrase))

        val multiClause = "今天天气不错，我们下午三点去公园散步，顺便买点水果"
        val clauseChunks = ClipboardWordSegmenter.split(multiClause)
        assertEquals(listOf("今天天气不错", "，", "我们下午三点去公园散步", "，", "顺便买点水果"), clauseChunks)

        // 超过 12 字的无标点长句回退系统 BreakIterator（Android ICU 会进一步分词；桌面 JVM 无中文词典时仅验证无损还原）。
        val longSentence = "这是一段明显超过十二个汉字而且没有标点符号的连续中文正文用来验证回退分词仍然无损"
        val longChunks = ClipboardWordSegmenter.split(longSentence)
        assertEquals(longSentence, longChunks.joinToString(""))
        assertTrue(longChunks.isNotEmpty())
    }
}
