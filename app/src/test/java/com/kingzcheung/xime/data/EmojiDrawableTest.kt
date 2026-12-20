package com.kingzcheung.xime.data

import org.junit.Assert.assertEquals
import org.junit.Test

class EmojiDrawableTest {
    @Test fun emojiTheSystemFontCannotDrawIsLeftOut() {
        // #387: 系统字体没有新版 emoji 时，面板里不放空白方块。
        val categories = listOf(EmojiCategory("笑脸", "😀", emojis = listOf("😀", "🫠", "😂")))
        val shown = EmojiData.drawable(categories) { it != "🫠" }
        assertEquals(listOf("😀", "😂"), shown.single().emojis)
        assertEquals("笑脸", shown.single().name)
    }

    @Test fun defaultEmojiPresentationSymbolsDoNotCarryRedundantFe0f() {
        val all = EmojiData.categories.flatMap { it.emojis }.toSet()
        val expectedPlain = listOf(
            "🉑", "🈲", "🈴", "🈳", "🈵", "🉐", "🈹", "🈚", "🈯", "🈶", "🈸", "🈺", "🈁",
            "✅", "❌", "❎", "✋", "✊", "⛔", "🆒", "🆗", "⭐", "⚪", "⚫", "⬛", "⬜",
        )
        for (emoji in expectedPlain) {
            assertEquals("expected plain $emoji in EmojiData", true, emoji in all)
            assertEquals("unexpected FE0F variant for $emoji", false, "$emoji\uFE0F" in all)
        }
    }
}
