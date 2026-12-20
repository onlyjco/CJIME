package com.kingzcheung.xime.clipboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 「候选栏显示刚复制的内容」与 12 秒连续复制双胶囊（左新右旧）。 */
class ClipboardBarSuggestionTest {
    private val sms = ClipboardItem(text = "123456", timestamp = 1_000)
    private val copied = listOf(
        ClipboardItem(text = "刚复制的", timestamp = 2_000),
        ClipboardItem(text = "早就复制的", timestamp = 10),
        ClipboardItem(text = "贴过了", timestamp = 2_000, consumed = true),
        ClipboardItem(text = "123456", timestamp = 2_000),
    )

    @Test fun onShowsTheCodeThenFreshUnusedCopies() {
        assertEquals(listOf("123456", "刚复制的"), recentBarItems(sms, copied, cutoff = 500, includeCopied = true).map { it.text })
    }

    @Test fun offKeepsOnlyTheCode() {
        assertEquals(listOf("123456"), recentBarItems(sms, copied, cutoff = 500, includeCopied = false).map { it.text })
        assertEquals(emptyList<String>(), recentBarItems(null, copied, cutoff = 500, includeCopied = false).map { it.text })
    }

    @Test fun consecutiveCopiesWithin12sShowDualCapsulesNewestLeftOlderRight() {
        val items = listOf(
            ClipboardItem(text = "account_1", timestamp = 10_000L),
            ClipboardItem(text = "pass_2", timestamp = 18_000L),
        )
        val p = buildClipboardBarPresentation(items, splitEnabled = false)
        assertTrue(p.isDualItems)
        assertEquals(1, p.extractedCount)
        assertEquals(listOf("pass_2", "account_1"), p.shownTexts)
        assertEquals(listOf("pass_2", "account_1"), p.choices.map { it.commitText })
    }

    @Test fun copiesMoreThan12sApartShowOnlyNewestSingleCapsule() {
        val items = listOf(
            ClipboardItem(text = "old_item", timestamp = 1_000L),
            ClipboardItem(text = "new_item", timestamp = 13_001L),
        )
        val p = buildClipboardBarPresentation(items, splitEnabled = false)
        assertFalse(p.isDualItems)
        assertEquals(0, p.extractedCount)
        assertEquals(listOf("new_item"), p.shownTexts)
    }

    @Test fun threeCopiesWithin12sCapAtNewestTwoAndDeduplicate() {
        val items = listOf(
            ClipboardItem(text = "first", timestamp = 1_000L),
            ClipboardItem(text = "second", timestamp = 5_000L),
            ClipboardItem(text = "third", timestamp = 9_000L),
            ClipboardItem(text = "third", timestamp = 8_000L),
        )
        val p = buildClipboardBarPresentation(items, splitEnabled = false)
        assertTrue(p.isDualItems)
        assertEquals(1, p.extractedCount)
        assertEquals(listOf("third", "second"), p.shownTexts)
    }

    @Test fun splitConflictPrioritizesNewestSplitAndIgnoresOlderLinkWhenNewestIsNormal() {
        val linkItem = ClipboardItem(text = "看这个 https://example.com/a?utm_source=x", timestamp = 5_000L)
        val normalNewer = ClipboardItem(text = "普通文本", timestamp = 10_000L)
        // 旧项带链接、新项普通 -> 走普通连续双胶囊（左新右旧），不再拆分旧项
        val p1 = buildClipboardBarPresentation(listOf(linkItem, normalNewer), splitEnabled = true)
        assertTrue(p1.isDualItems)
        assertEquals(1, p1.extractedCount)
        assertEquals(listOf("普通文本", linkItem.text), p1.shownTexts)

        // 新项带链接、旧项普通 -> 仅拆分新项（左提取、右原文），绝不出第三枚胶囊
        val newerLink = ClipboardItem(text = "分享 https://example.com/b?utm_source=y", timestamp = 15_000L)
        val p2 = buildClipboardBarPresentation(listOf(normalNewer, newerLink), splitEnabled = true)
        assertFalse(p2.isDualItems)
        assertEquals(1, p2.extractedCount)
        assertEquals(listOf("https://example.com/b", newerLink.text), p2.shownTexts)
    }

    @Test fun smsAndCopySortUniformlyByTimestampAndMaskSensitive() {
        val smsItem = ClipboardItem(text = "654321", timestamp = 20_000L)
        val secretItem = ClipboardItem(text = "MySecretPwd!", timestamp = 25_000L, sensitive = true)
        val p = buildClipboardBarPresentation(listOf(smsItem, secretItem), splitEnabled = true)
        assertTrue(p.isDualItems)
        assertEquals(1, p.extractedCount)
        assertEquals(listOf(ClipboardLinkChoices.SENSITIVE_MASK, "654321"), p.shownTexts)
        assertEquals(listOf("MySecretPwd!", "654321"), p.choices.map { it.commitText })
    }

    @Test fun fiveConsecutiveCopiesSlideSmoothlyThroughWindowAsEachIsConsumed() {
        var items = (1..5).map { ClipboardItem(id = it.toLong(), text = "item_$it", timestamp = it * 1_000L) }
        val expected = listOf(
            listOf("item_5", "item_4"),
            listOf("item_4", "item_3"),
            listOf("item_3", "item_2"),
            listOf("item_2", "item_1"),
            listOf("item_1"),
            emptyList(),
        )
        for (index in expected.indices) {
            val pool = recentBarItems(sms = null, copied = items, cutoff = 0L, includeCopied = true)
            val presentation = buildClipboardBarPresentation(pool, splitEnabled = false)
            assertEquals("step $index", expected[index], presentation.shownTexts)
            assertEquals("step $index dual", expected[index].size == 2, presentation.isDualItems)
            val nextConsumed = presentation.choices.firstOrNull()?.sourceText ?: break
            items = items.map { if (it.text == nextConsumed) it.copy(consumed = true) else it }
        }
    }
}
