package com.kingzcheung.xime.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class XasrHotwordsTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun formatsChineseAndEnglishHotwordsAgainstTokensAndSkipsUnrepresentable() {
        val tokens = setOf("首", "道", "双", "拼", "额", "度", "\u2581C", "J", "I", "M", "E", "\u2581RI", "ME")

        assertEquals("首 道 双 拼", XasrHotwords.formatHotword("首道双拼", tokens))
        // Prefers longest valid subword token ("ME") over splitting into M + E.
        assertEquals("\u2581C J I ME", XasrHotwords.formatHotword("CJIME", tokens))
        assertEquals("\u2581RI ME", XasrHotwords.formatHotword("Rime", tokens))
        // Unrepresentable char/token is cleanly skipped instead of crashing sherpa-onnx.
        assertNull(XasrHotwords.formatHotword("未知词", tokens))
        assertNull(XasrHotwords.formatHotword("XYZ", tokens))
        // Single-token word is skipped to avoid aggressive single-token false triggers.
        assertNull(XasrHotwords.formatHotword("首", tokens))
    }

    @Test
    fun buildsHotwordsFileWithDeduplicationAndLimit() {
        val dir = tempFolder.newFolder("xasr")
        val cacheDir = tempFolder.newFolder("cache")
        val tokensFile = File(dir, "tokens.txt")
        tokensFile.writeText(
            """
            <blk> 0
            首 1
            道 2
            双 3
            拼 4
            额 5
            度 6
            ▁C 7
            J 8
            I 9
            M 10
            E 11
            """.trimIndent() + "\n",
            Charsets.UTF_8,
        )

        val file = XasrHotwords.buildHotwordsFile(
            cacheDir = cacheDir,
            tokensFile = tokensFile,
            candidates = listOf("首道双拼", "首道双拼", "CJIME", "无效词", "额度"),
            maxHotwords = 16,
        )
        assertNotNull(file)
        assertEquals(listOf("首 道 双 拼", "\u2581C J I M E", "额 度"), file!!.readLines(Charsets.UTF_8))

        // Empty valid list removes stale file and returns null.
        val empty = XasrHotwords.buildHotwordsFile(cacheDir, tokensFile, listOf("无效词"))
        assertNull(empty)
        assertEquals(false, file.exists())

        // Empty candidate list also removes any previously written plaintext file.
        val writtenAgain = XasrHotwords.buildHotwordsFile(cacheDir, tokensFile, listOf("首道双拼"))
        assertNotNull(writtenAgain)
        assertNull(XasrHotwords.buildHotwordsFile(cacheDir, tokensFile, emptyList()))
        assertEquals(false, writtenAgain!!.exists())

        // Over 32 valid candidates are capped to MAX_HOTWORDS (32).
        val manyTokens = File(dir, "many_tokens.txt")
        val chars = (0 until 40).map { ('甲'.code + it).toChar() }
        manyTokens.writeText(
            "<blk> 0\n" + chars.mapIndexed { idx, ch -> "$ch ${idx + 1}" }.joinToString("\n") + "\n",
            Charsets.UTF_8,
        )
        val candidates = (0 until 35).map { "${chars[it]}${chars[it + 1]}" }
        val capped = XasrHotwords.buildHotwordsFile(cacheDir, manyTokens, candidates)
        assertNotNull(capped)
        assertEquals(XasrHotwords.MAX_HOTWORDS, capped!!.readLines(Charsets.UTF_8).size)
    }

    @Test
    fun residentKeySeparatesPrivacyAndExplicitHotwordsOnly() {
        val priv = XasrHotwords.residentKey(privateSession = true, explicitHotwords = listOf("首道双拼"))
        val pubA = XasrHotwords.residentKey(privateSession = false, explicitHotwords = listOf("首道双拼"))
        val pubASame = XasrHotwords.residentKey(privateSession = false, explicitHotwords = listOf("首道双拼"))
        val pubB = XasrHotwords.residentKey(privateSession = false, explicitHotwords = listOf("CJIME"))
        assertEquals("private", priv)
        assertEquals(pubA, pubASame)
        assertNotEquals(priv, pubA)
        assertNotEquals(pubA, pubB)
    }
}
