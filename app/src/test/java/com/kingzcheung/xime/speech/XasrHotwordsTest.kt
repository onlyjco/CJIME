package com.kingzcheung.xime.speech

import org.junit.Assert.assertEquals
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
    }
}
