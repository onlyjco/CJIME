package com.kingzcheung.xime.service

import org.junit.Assert.*
import org.junit.Test

class VoiceRecognitionHandlerTest {
    @Test fun `Chinese dictated commands do not rewrite another language`() {
        for (language in listOf(com.kingzcheung.xime.settings.InputLanguage.ENGLISH,
            com.kingzcheung.xime.settings.InputLanguage.UNSPECIFIED)) {
            assertEquals("句号 逗号 問題", normalizeVoiceText("句号，逗号。問題", language))
        }
    }
    @Test fun `normalization preserves english words and separates punctuation`() {
        assertEquals("Hello world How are you", normalizeVoiceText("Hello, world! How are you?"))
        assertEquals("你好 世界 こんにちは", normalizeVoiceText("你好，世界。こんにちは！"))
        assertEquals("test one two", normalizeVoiceText("  test\n one\t—two…  "))
        assertEquals("你好 世界", normalizeVoiceText("你好 世界"))
        assertEquals("", normalizeVoiceText(" ，。？！  "))
    }

    @Test fun `normalization is stable across partial final and timeout processing`() {
        listOf("你好吗", "Hello, world!", "こんにちは。", "第一句；第二句。", " ").forEach {
            val clean = normalizeVoiceText(it)
            assertEquals(clean, normalizeVoiceText(clean))
            assertFalse(clean.endsWith(" "))
            assertFalse(clean.endsWith("。"))
        }
    }

    @Test fun `numeric notation survives model cleanup`() {
        assertEquals("0.05 0.1 -0.05 1+2=3 5-2=3 3×4÷2=6 6/2 2*3 50% 1,234.56",
            normalizeVoiceText("0.05，0.1。-0.05；1+2=3！5-2=3。3×4÷2=6，6/2，2*3，50%，1,234.56。"))
        assertEquals("(0.05 + 2) / 3", normalizeVoiceText("(0.05 + 2) / 3。"))
        assertEquals("2 / -3 -(.05 + 1) 2*-0.05", normalizeVoiceText("2 / -3，-(.05 + 1)，2*-0.05。"))
    }

    @Test fun `spoken punctuation and newline commands become symbols with meta-talk protection`() {
        assertEquals("你好，世界。可以吗？真好！", normalizeVoiceText("你好，逗号 世界 句号 可以吗 问号 真好 叹号。"))
        assertEquals("第一项：苹果、香蕉；结束\n第二行",
            normalizeVoiceText("第一项 冒号 苹果 顿号 香蕉 分号 结束 换行 第二行"))
        assertEquals("第一段\n第二段", normalizeVoiceText("第一段 另起一行 第二段"))
        assertEquals("引号 括号 加减乘除", normalizeVoiceText("引号 括号 加减乘除。"))
        assertEquals("0.05。", normalizeVoiceText("0.05句号。"))
        assertEquals("！", normalizeVoiceText("感叹号"))
        // 谈论标点/换行本身时不误替换。
        assertEquals("把那个逗号删掉", normalizeVoiceText("把那个逗号删掉"))
        assertEquals("这里少个分号", normalizeVoiceText("这里少个分号"))
        assertEquals("开启自动换行", normalizeVoiceText("开启自动换行"))
        assertEquals("按一下换行键", normalizeVoiceText("按一下换行键"))
    }

    @Test fun `spelled-out single ASCII letters collapse without harming normal English`() {
        assertEquals("ABCD", collapseSpelledLetters("A B C D"))
        assertEquals("输入 CJ 输入法", collapseSpelledLetters("输入 C J 输入法"))
        assertEquals("USB 接口", collapseSpelledLetters("U S B 接口"))
        assertEquals("AI 模型", collapseSpelledLetters("A I 模型"))
        assertEquals("abc", collapseSpelledLetters("a b c"))
        assertEquals("xyz", collapseSpelledLetters("x   y z"))
        assertEquals("vs", collapseSpelledLetters("v s"))
        // 保护英文句子与单字母词、换行。
        assertEquals("I love you", collapseSpelledLetters("I love you"))
        assertEquals("Plan A", collapseSpelledLetters("Plan A"))
        assertEquals("A and B", collapseSpelledLetters("A and B"))
        assertEquals("is A a test", collapseSpelledLetters("is A a test"))
        assertEquals("a b", collapseSpelledLetters("a b"))
        assertEquals("A\nB", collapseSpelledLetters("A\nB"))
        assertEquals("don't AB", collapseSpelledLetters("don't A B"))
        assertEquals("A I'm fine", collapseSpelledLetters("A I'm fine"))
        assertEquals("USB3 AB", collapseSpelledLetters("USB3 A B"))
        assertEquals("ABCD", collapseSpelledLetters(collapseSpelledLetters("A B C D")))
    }
}
