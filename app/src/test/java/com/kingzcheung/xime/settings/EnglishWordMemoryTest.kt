package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EnglishWordMemoryTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private fun words(dir: File) = File(dir, EnglishWordMemory.FILE_NAME).readLines()

    @Test
    fun remembersWordsAsTyped() {
        val dir = tempDir.root
        EnglishWordMemory.remember(dir, "Obsidian")
        EnglishWordMemory.remember(dir, "Obsidian")
        EnglishWordMemory.remember(dir, "transformer")
        assertEquals(listOf("Obsidian", "transformer"), words(dir))
    }

    @Test
    fun skipsShortLowercaseAndNonLetters() {
        val dir = tempDir.root
        listOf("abc", "nh", "a", "hello world", "C++", "123", "zhong'guo").forEach { EnglishWordMemory.remember(dir, it) }
        EnglishWordMemory.remember(dir, "KFC")
        assertEquals(listOf("KFC"), words(dir))
    }

    @Test
    fun forgetRemovesEverySpelling() {
        val dir = tempDir.root
        listOf("Obsidian", "Notion", "OBSIDIAN").forEach { EnglishWordMemory.remember(dir, it) }
        assertTrue(EnglishWordMemory.forget(dir, "Obsidian"))
        assertEquals(listOf("Notion"), words(dir))
        assertFalse(EnglishWordMemory.forget(dir, "Obsidian"))
        assertFalse(EnglishWordMemory.forget(dir, "你好"))
    }

    @Test
    fun digitsTypedAfterAWordAreKeptWithIt() {
        val dir = tempDir.root
        EnglishWordMemory.remember(dir, "Abc")
        // Abc, then 1 2 3 on the number row: one line grows instead of three.
        listOf("见 Abc1", "见 Abc12", "见 Abc123").forEach { before ->
            val (word, digits) = EnglishWordMemory.wordWithDigits(before)!!
            EnglishWordMemory.rememberWithDigits(dir, word, digits)
        }
        assertEquals(listOf("Abc", "Abc123"), words(dir))
        // Another word with digits later is its own line; the same token again adds nothing.
        EnglishWordMemory.rememberWithDigits(dir, "Model", "3")
        EnglishWordMemory.rememberWithDigits(dir, "Model", "3")
        assertEquals(listOf("Abc", "Abc123", "Model3"), words(dir))
        assertEquals(listOf("Abc", "Abc123", "Model3"), EnglishWordMemory.compact(words(dir)))
        assertTrue(EnglishWordMemory.forget(dir, "abc123"))
        assertEquals(listOf("Abc", "Model3"), words(dir))
    }

    @Test
    fun wordsTypedStraightIntoTheDocumentAreKept() {
        val dir = tempDir.root
        // English letters typed straight in (no Rime), then digits and a space: Abc123 is one line.
        listOf("hi Abc1", "hi Abc12", "hi Abc123", "hi Abc123 ").forEach { EnglishWordMemory.rememberTyped(dir, it) }
        assertEquals(listOf("Abc123"), words(dir))
        // A capital inside, or digits: kept at a space or mark. A plain word or a sentence-initial capital: not.
        listOf("I like iPhone,", "see GPT4.", "The ", "hello ", "我 CyIME ", "ab1 ").forEach { EnglishWordMemory.rememberTyped(dir, it) }
        assertEquals(listOf("Abc123", "iPhone", "GPT4", "CyIME"), words(dir))
        // Enter after Abc123 typed in Rime keeps the digits too.
        EnglishWordMemory.remember(dir, "Zed42")
        assertEquals("Zed42", words(dir).last())
    }

    @Test
    fun wordWithDigitsNeedsAWordWorthRemembering() {
        assertEquals("Abc" to "123", EnglishWordMemory.wordWithDigits("Abc123"))
        assertEquals("test" to "1", EnglishWordMemory.wordWithDigits("a test1"))
        // Short lowercase (a jianpin slip), digits only, letters glued to digits in front, Chinese: nothing.
        listOf("abc1", "123", "x2y34", "你好1", "Abc", "Abc 1").forEach {
            assertEquals(it, null, EnglishWordMemory.wordWithDigits(it))
        }
    }

    @Test
    fun compactKeepsLatestOrder() {
        assertEquals(listOf("Notion", "Obsidian"), EnglishWordMemory.compact(listOf("Obsidian", "Notion", "Obsidian", "x y")))
    }

    @Test
    fun demoteKeepsOneLowercaseLineAndPickingBringsItBack() {
        val dir = tempDir.root
        val file = File(dir, EnglishWordMemory.DEMOTED_FILE_NAME)
        assertTrue(EnglishWordMemory.demote(dir, "Nude"))
        assertTrue(EnglishWordMemory.demote(dir, "nude"))
        assertTrue(EnglishWordMemory.demote(dir, "same"))
        assertEquals(listOf("nude", "same"), file.readLines())
        assertFalse(EnglishWordMemory.demote(dir, "你好"))
        assertFalse(EnglishWordMemory.demote(dir, "B站"))
        // Typed again with Enter: remembered, and back in its dictionary place.
        EnglishWordMemory.remember(dir, "Nude")
        assertEquals(listOf("same"), file.readLines())
        EnglishWordMemory.undemote(dir, "SAME")
        assertEquals(emptyList<String>(), file.readLines())
    }

    @Test
    fun enterBringsBackADeletedWordEvenWhenItWasTheLastOneTyped() {
        // 11-26 appointment：回车打过、又被删到后面，再回车打（和上一个记住的词一样）以前回不来。
        val dir = tempDir.root
        val file = File(dir, EnglishWordMemory.DEMOTED_FILE_NAME)
        EnglishWordMemory.remember(dir, "appointment")
        assertTrue(EnglishWordMemory.demote(dir, "appointment"))
        EnglishWordMemory.remember(dir, "appointment")
        assertEquals(emptyList<String>(), file.readLines())
        assertEquals(listOf("appointment"), words(dir))
    }

    @Test
    fun backupIncludesTheWordFile() {
        assertTrue(BackupManager.isRimePersonalFile(EnglishWordMemory.FILE_NAME))
        assertTrue(BackupManager.isRimePersonalFile(EnglishWordMemory.FREQ_FILE_NAME))
        assertTrue(BackupManager.isRimePersonalFile(EnglishWordMemory.DEMOTED_FILE_NAME))
        assertTrue(BackupManager.isRimePersonalFile("cyime_zh_word_freq.txt"))
    }

    @Test
    fun frequencyCountsSelectionsAndResetsOnForgetOrDemote() {
        val dir = tempDir.root
        EnglishWordMemory.remember(dir, "Astra")
        EnglishWordMemory.remember(dir, "Astra")
        EnglishWordMemory.recordPickedWord(dir, "Astra")
        assertEquals(3, EnglishWordMemory.frequencyOf(dir, "astra"))
        assertTrue(EnglishWordMemory.forget(dir, "Astra"))
        assertEquals(0, EnglishWordMemory.frequencyOf(dir, "Astra"))

        EnglishWordMemory.remember(dir, "Docker")
        EnglishWordMemory.remember(dir, "Docker")
        assertEquals(2, EnglishWordMemory.frequencyOf(dir, "docker"))
        assertTrue(EnglishWordMemory.demote(dir, "Docker"))
        assertEquals(0, EnglishWordMemory.frequencyOf(dir, "docker"))
    }

    @Test
    fun renameUpdatesSpellingPreservesFrequencyAndValidates() {
        val dir = tempDir.root
        EnglishWordMemory.remember(dir, "astra")
        EnglishWordMemory.remember(dir, "astra")
        EnglishWordMemory.remember(dir, "astra")
        assertEquals(3, EnglishWordMemory.frequencyOf(dir, "astra"))

        // Case-only edit keeps position and frequency.
        assertEquals(EnglishWordMemory.RenameResult.SAVED, EnglishWordMemory.rename(dir, "astra", "Astra"))
        assertEquals(listOf("Astra"), words(dir))
        assertEquals(3, EnglishWordMemory.frequencyOf(dir, "Astra"))

        // Spelling edit transfers frequency to the new key and removes the old key.
        assertEquals(EnglishWordMemory.RenameResult.SAVED, EnglishWordMemory.rename(dir, "Astra", "Astra2"))
        assertEquals(listOf("Astra2"), words(dir))
        assertEquals(0, EnglishWordMemory.frequencyOf(dir, "astra"))
        assertEquals(3, EnglishWordMemory.frequencyOf(dir, "astra2"))

        // Unchanged & invalid inputs are rejected cleanly.
        assertEquals(EnglishWordMemory.RenameResult.UNCHANGED, EnglishWordMemory.rename(dir, "Astra2", "Astra2"))
        assertEquals(EnglishWordMemory.RenameResult.INVALID, EnglishWordMemory.rename(dir, "Astra2", "bad word"))
        assertEquals(EnglishWordMemory.RenameResult.INVALID, EnglishWordMemory.rename(dir, "Astra2", "ab"))
        assertEquals(EnglishWordMemory.RenameResult.NOT_FOUND, EnglishWordMemory.rename(dir, "NonExistent", "ValidWord"))
    }

    @Test
    fun exactCaseForgetPreservesPersonalCapitalizedWordAndFrequency() {
        val dir = tempDir.root
        EnglishWordMemory.remember(dir, "Gemini")
        EnglishWordMemory.remember(dir, "Gemini")
        assertEquals(2, EnglishWordMemory.frequencyOf(dir, "Gemini"))

        // Forgetting built-in lowercase `gemini` must NOT delete personal capitalized `Gemini` or its frequency.
        assertFalse(EnglishWordMemory.forget(dir, "gemini", exactCase = true))
        assertEquals(listOf("Gemini"), words(dir))
        assertEquals(2, EnglishWordMemory.frequencyOf(dir, "Gemini"))

        // Demoting built-in lowercase `gemini` also keeps personal `Gemini`'s frequency intact.
        assertTrue(EnglishWordMemory.demote(dir, "gemini"))
        assertEquals(listOf("Gemini"), words(dir))
        assertEquals(2, EnglishWordMemory.frequencyOf(dir, "Gemini"))

        // Exact-case forget of `Gemini` removes it and clears frequency.
        assertTrue(EnglishWordMemory.forget(dir, "Gemini", exactCase = true))
        assertEquals(emptyList<String>(), words(dir))
        assertEquals(0, EnglishWordMemory.frequencyOf(dir, "Gemini"))
    }

    @Test
    fun renameWithAllowCreateSavesBuiltinWordAndAutoDemotesLowercase() {
        val dir = tempDir.root
        val demotedFile = File(dir, EnglishWordMemory.DEMOTED_FILE_NAME)
        assertTrue(EnglishWordMemory.isEditableCandidate("api"))
        assertTrue(EnglishWordMemory.isEditableCandidate("gemini"))

        // Editing built-in lowercase `gemini` -> `Gemini` creates memory entry and auto-demotes lowercase `gemini`.
        assertEquals(EnglishWordMemory.RenameResult.SAVED, EnglishWordMemory.rename(dir, "gemini", "Gemini", allowCreate = true))
        assertEquals(listOf("Gemini"), words(dir))
        assertEquals(listOf("gemini"), demotedFile.readLines())

        // Editing built-in short lowercase `api` -> `API` succeeds and auto-demotes `api`, while unchanged returns UNCHANGED.
        assertEquals(EnglishWordMemory.RenameResult.SAVED, EnglishWordMemory.rename(dir, "api", "API", allowCreate = true))
        assertEquals(listOf("Gemini", "API"), words(dir))
        assertEquals(listOf("gemini", "api"), demotedFile.readLines())
        assertEquals(EnglishWordMemory.RenameResult.UNCHANGED, EnglishWordMemory.rename(dir, "sdk", "sdk", allowCreate = true))

        // Editing a remembered lowercase word to capitalized also auto-demotes its lowercase form while keeping frequency.
        EnglishWordMemory.remember(dir, "astra")
        EnglishWordMemory.remember(dir, "astra")
        assertEquals(2, EnglishWordMemory.frequencyOf(dir, "astra"))
        assertEquals(EnglishWordMemory.RenameResult.SAVED, EnglishWordMemory.rename(dir, "astra", "Astra", allowCreate = true))
        assertEquals(listOf("Gemini", "API", "Astra"), words(dir))
        assertEquals(2, EnglishWordMemory.frequencyOf(dir, "Astra"))
        assertEquals(listOf("gemini", "api", "astra"), demotedFile.readLines())
    }

    @Test
    fun doublePinyin26SchemasSupportEnglishMemoryWhileT9AndMergedDoNot() {
        assertTrue(com.kingzcheung.xime.service.supportsEnglishMemorySchema("rime_ice"))
        assertTrue(com.kingzcheung.xime.service.supportsEnglishMemorySchema("double_pinyin_shoudao"))
        assertTrue(com.kingzcheung.xime.service.supportsEnglishMemorySchema("double_pinyin_flypy"))
        assertTrue(com.kingzcheung.xime.service.supportsEnglishMemorySchema("double_pinyin_ziranma"))
        assertFalse(com.kingzcheung.xime.service.supportsEnglishMemorySchema("double_pinyin_shoudao_t9"))
        assertFalse(com.kingzcheung.xime.service.supportsEnglishMemorySchema("double_pinyin_flypy_14jian"))
        assertFalse(com.kingzcheung.xime.service.supportsEnglishMemorySchema("t9_pinyin"))
        assertFalse(com.kingzcheung.xime.service.supportsEnglishMemorySchema("pinyin_14jian"))
    }

    @Test
    fun t9And14KeySchemasMountEnglishMemoryRecallAndSupportForgetOrEdit() {
        for (id in listOf(
            "rime_ice",
            "double_pinyin_flypy",
            "t9_pinyin",
            "pinyin_14jian",
            "double_pinyin_flypy_14jian",
            "double_pinyin_shoudao_t9",
            "double_pinyin_ziranma_14jian",
        )) {
            assertTrue(id, com.kingzcheung.xime.service.supportsEnglishMemoryRecallSchema(id))
        }
        assertFalse(com.kingzcheung.xime.service.supportsEnglishMemoryRecallSchema("stroke"))
        assertFalse(com.kingzcheung.xime.service.supportsEnglishMemoryRecallSchema("cyime_zhuyin"))

        val filterLine = "    - lua_filter@*cyime_en_memory"
        for (path in listOf(
            "src/main/assets/rime_chinese/t9_pinyin.schema.yaml",
            "src/main/assets/rime_chinese/pinyin_14jian.schema.yaml",
            "src/main/assets/rime_chinese/double_pinyin_flypy_14jian.schema.yaml",
        )) {
            val schemaText = File(path).readText()
            assertTrue(path, schemaText.contains(filterLine))
        }
        val generatedT9 = DoublePinyinScheme.ZIRANMA.t9Schema()
        assertTrue("double pinyin t9 should mount cyime_en_memory", generatedT9.contains(filterLine))
        for (expected in listOf(
            "    - cyime_datetime\n",
            "    - simplifier@emoji\n",
            "    - simplifier@cyime_symbols\n",
            "    - lua_filter@*cyime_greek_letters\n",
            "    - simplifier@traditionalize\n",
            "    - simplifier@traditionalize_user\n",
            "  exact_quality: 1.01\n",
        )) {
            assertTrue("double pinyin t9 missing: $expected", generatedT9.contains(expected))
        }

        val luaText = File("data/cyime_en_memory.lua").readText()
        assertTrue(luaText.contains("T9_MAP"))
        assertTrue(luaText.contains("K14_MAP"))
        assertTrue(luaText.contains("cyime_english_candidates_off"))
        assertTrue(luaText.contains("check_demoted"))
    }

    @Test
    fun threeLetterLowercaseWordPromotesOnSecondEnterAndIgnoresTwoLetter() {
        val dir = tempDir.root
        val memFile = File(dir, EnglishWordMemory.FILE_NAME)

        // Two-letter lowercase words are still ignored to avoid jianpin slips.
        EnglishWordMemory.remember(dir, "ab")
        EnglishWordMemory.remember(dir, "ab")
        assertFalse(memFile.exists())

        // First Enter on 3-letter lowercase `sku` goes to memory-only observed pool (no disk file created).
        EnglishWordMemory.remember(dir, "sku")
        assertFalse(memFile.exists())

        // Second Enter on `sku` promotes it to permanent memory and records frequency.
        EnglishWordMemory.remember(dir, "sku")
        assertEquals(listOf("sku"), words(dir))
        assertEquals(1, EnglishWordMemory.frequencyOf(dir, "sku"))

        // Third Enter refreshes frequency.
        EnglishWordMemory.remember(dir, "sku")
        assertEquals(2, EnglishWordMemory.frequencyOf(dir, "sku"))
    }

    @Test
    fun observedTypoDoesNotPolluteCompletionsAndCanBeDiscarded() {
        val dir = tempDir.root
        // Single sighting goes to observed pool only, not surfaced in default completions.
        assertEquals(EnglishWordMemory.RecordOutcome.OBSERVED, EnglishWordMemory.recordTypedWord(dir, "hellp"))
        assertEquals(emptyList<String>(), EnglishWordMemory.completions(dir, "hel", 5))
        // Auto-correct cleanup removes it from observed pool so a future slip won't promote it.
        assertTrue(EnglishWordMemory.discardObserved(dir, "hellp"))
        assertEquals(EnglishWordMemory.RecordOutcome.OBSERVED, EnglishWordMemory.recordTypedWord(dir, "hellp"))
        // Genuine custom word confirmed a second time promotes into completions.
        assertEquals(EnglishWordMemory.RecordOutcome.OBSERVED, EnglishWordMemory.recordTypedWord(dir, "Kaelen"))
        assertEquals(emptyList<String>(), EnglishWordMemory.completions(dir, "kae", 5))
        assertEquals(EnglishWordMemory.RecordOutcome.PROMOTED, EnglishWordMemory.recordTypedWord(dir, "Kaelen"))
        assertEquals(listOf("Kaelen"), EnglishWordMemory.completions(dir, "kae", 5))
    }

    @Test
    fun builtinTypedAndPickedWordsTrackFrequencyWithoutPollutingCustomMemory() {
        val dir = tempDir.root
        val memFile = File(dir, EnglishWordMemory.FILE_NAME)
        val freqFile = File(dir, EnglishWordMemory.FREQ_FILE_NAME)

        assertEquals(
            EnglishWordMemory.RecordOutcome.REFRESHED,
            EnglishWordMemory.recordTypedWord(dir, "Meta", builtinKnown = true),
        )
        assertEquals(
            EnglishWordMemory.RecordOutcome.REFRESHED,
            EnglishWordMemory.recordPickedWord(dir, "meeting", builtinKnown = true),
        )
        // Built-in words must NOT pollute custom memory file, yet immediately surface in frequentCompletions.
        assertFalse(memFile.exists())
        assertEquals(listOf("meeting", "Meta"), EnglishWordMemory.frequentCompletions(dir, "me", 5))
        assertEquals(listOf("Meta"), EnglishWordMemory.frequentCompletions(dir, "met", 5))
        assertEquals(listOf("Meta"), EnglishWordMemory.frequentCompletions(dir, "meta", 5))
        assertEquals(1, EnglishWordMemory.frequencyOf(dir, "Meta"))

        // Flushing persists lazy typed built-in frequencies to disk.
        EnglishWordMemory.flush(dir)
        assertTrue(freqFile.isFile)
        assertTrue(freqFile.readText().contains("Meta\t1"))

        // Demoting a built-in word clears it from frequentCompletions immediately.
        assertTrue(EnglishWordMemory.demote(dir, "Meta"))
        assertEquals(listOf("meeting"), EnglishWordMemory.frequentCompletions(dir, "me", 5))
    }

    @Test
    fun allWordsReturnsImmutableSnapshotSafeAcrossDeleteAndExternalEditPrunesOrphans() {
        val dir = tempDir.root
        EnglishWordMemory.addWord(dir, "AlphaOne")
        EnglishWordMemory.addWord(dir, "BetaTwo")
        EnglishWordMemory.recordPickedWord(dir, "BetaTwo", builtinKnown = false)

        val snapshot = EnglishWordMemory.allWords(dir)
        assertEquals(listOf("BetaTwo", "AlphaOne"), snapshot)
        // Mutating underlying memoryWords via forget() must NOT mutate or crash the previously returned snapshot.
        assertTrue(EnglishWordMemory.forget(dir, "BetaTwo", exactCase = true))
        assertEquals(listOf("BetaTwo", "AlphaOne"), snapshot)
        assertEquals(listOf("AlphaOne"), EnglishWordMemory.allWords(dir))

        // Orphan non-builtin custom words left in frequency file are filtered out when isBuiltinWord is provided.
        EnglishWordMemory.setFrequency(dir, "GhostWord", 3)
        assertEquals(
            emptyList<String>(),
            EnglishWordMemory.frequentCompletions(dir, "gho", 5, isBuiltinWord = { false }),
        )
    }

    @Test
    fun forgetBatchRemovesMultipleWordsAndFrequenciesInOnePass() {
        val dir = tempDir.root
        EnglishWordMemory.addWord(dir, "AlphaOne")
        EnglishWordMemory.addWord(dir, "BetaTwo")
        EnglishWordMemory.addWord(dir, "GammaThree")
        EnglishWordMemory.setFrequency(dir, "AlphaOne", 4)
        EnglishWordMemory.setFrequency(dir, "BetaTwo", 2)
        EnglishWordMemory.setFrequency(dir, "GammaThree", 5)

        val removed = EnglishWordMemory.forgetBatch(dir, listOf("AlphaOne", "GammaThree", "MissingWord"), exactCase = true)
        assertEquals(2, removed)
        assertEquals(listOf("BetaTwo"), EnglishWordMemory.allWords(dir))
        assertEquals(0, EnglishWordMemory.frequencyOf(dir, "AlphaOne"))
        assertEquals(2, EnglishWordMemory.frequencyOf(dir, "BetaTwo"))
        assertEquals(0, EnglishWordMemory.frequencyOf(dir, "GammaThree"))
    }
}
