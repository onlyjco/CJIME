package com.kingzcheung.xime.association

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PersonalAssociationBoosterTest {
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("personal_assoc_test_").toFile()
        PersonalAssociationBooster.clear(tempDir)
    }

    @After
    fun tearDown() {
        PersonalAssociationBooster.clear(tempDir)
        tempDir.deleteRecursively()
    }

    @Test
    fun pickedAndIgnoredFeedbackReranksAndInjectsPersonalContinuations() {
        val candidates = mutableMapOf(
            "问题" to 0.40f,
            "安排" to 0.35f,
        )
        // 用户在“明天会议”后，忽略了默认第一的“问题”，专门点选了“安排”；随后又主动打出新搭档“议程”。
        PersonalAssociationBooster.recordSelection(
            tempDir,
            sessionId = 1L,
            contextText = "明天会议",
            pickedWord = "安排",
            shownWords = listOf("问题", "安排"),
        )
        PersonalAssociationBooster.onShownAndCommittedOther(
            tempDir,
            shownContext = "明天会议",
            shownWords = listOf("问题", "日程"),
            committedWord = "议程",
        )

        PersonalAssociationBooster.applyToCandidates(tempDir, "明天会议", candidates)
        assertTrue("安排 score (${candidates["安排"]}) should exceed 问题 (${candidates["问题"]})",
            candidates.getValue("安排") > candidates.getValue("问题"))
        assertTrue("Personal-only word '议程' should be injected into candidates", candidates.containsKey("议程"))
    }

    @Test
    fun sentenceEditCorrectionDemotesBadWordAndBoostsGoodWord() {
        PersonalAssociationBooster.onSentenceEditCorrection(
            dir = tempDir,
            leftContext = "",
            sentenceBefore = "你在干马啊",
            start = 2,
            end = 4,
            badWord = "干马",
            goodWord = "干嘛",
            sentenceAfter = "你在干嘛啊",
        )

        val candidates = mutableMapOf(
            "干马" to 0.55f,
            "干嘛" to 0.45f,
        )
        PersonalAssociationBooster.applyToCandidates(tempDir, "你在", candidates)
        assertTrue("Expected corrected '干嘛' (${candidates["干嘛"]}) > '干马' (${candidates["干马"]})",
            candidates.getValue("干嘛") > candidates.getValue("干马"))
    }

    @Test
    fun undoPickedAssociationPenalizesIt() {
        PersonalAssociationBooster.recordSelection(
            tempDir,
            sessionId = 9L,
            contextText = "收到",
            pickedWord = "回复",
            shownWords = listOf("回复", "谢谢"),
        )
        val beforeUndo = mutableMapOf("回复" to 0.50f, "谢谢" to 0.48f)
        PersonalAssociationBooster.applyToCandidates(tempDir, "收到", beforeUndo)
        assertTrue(beforeUndo.getValue("回复") > beforeUndo.getValue("谢谢"))

        PersonalAssociationBooster.noteAssociationUndone(tempDir, sessionId = 9L)
        val afterUndo = mutableMapOf("回复" to 0.50f, "谢谢" to 0.48f)
        PersonalAssociationBooster.applyToCandidates(tempDir, "收到", afterUndo)
        assertTrue(
            "Undoing picked association should drop '回复' (${afterUndo["回复"]}) below beforeUndo (${beforeUndo["回复"]})",
            afterUndo.getValue("回复") < beforeUndo.getValue("回复"),
        )
        assertEquals(true, PersonalAssociationBooster.stats(tempDir).penaltyCount >= 1)
    }

    @Test
    fun undoWithUnrelatedDeletedCharDoesNotPenalizePickedAssociation() {
        PersonalAssociationBooster.recordSelection(
            tempDir,
            sessionId = 11L,
            contextText = "收到",
            pickedWord = "回复",
            shownWords = listOf("回复", "谢谢"),
        )
        // 用户移到别处删了一个“好”字（与刚点的“回复”末尾不符），不应误罚“回复”。
        PersonalAssociationBooster.noteAssociationUndone(tempDir, sessionId = 11L, deletedChar = "好")
        assertEquals(0, PersonalAssociationBooster.stats(tempDir).penaltyCount)

        // 真正删除“复”字才触发撤销惩罚。
        PersonalAssociationBooster.noteAssociationUndone(tempDir, sessionId = 11L, deletedChar = "复")
        assertTrue(PersonalAssociationBooster.stats(tempDir).penaltyCount >= 1)
    }

    @Test
    fun mixedChineseEnglishInputDoesNotCreatePseudoConcatenatedWord() {
        PersonalAssociationBooster.onShownAndCommittedOther(
            tempDir,
            shownContext = "我想",
            shownWords = listOf("去看", "吃饭"),
            committedWord = "用AI写",
        )
        val candidates = mutableMapOf<String, Float>()
        PersonalAssociationBooster.applyToCandidates(tempDir, "我想", candidates)
        assertEquals("不应把“用AI写”拼成伪中文词“用写”", false, candidates.containsKey("用写"))
    }

    @Test
    fun staleBoostDecaysBeforeAddingNewEvidence() {
        // 写入一条 90 天前（2 个半衰期）积累的旧高分记录：score=20.0 -> 衰减后约 5.0
        val ninetyDaysAgo = System.currentTimeMillis() - 90L * 86_400_000L
        File(tempDir, "personal_assoc_boosts.tsv").writeText("测试\t旧词\t20.0\t10\t$ninetyDaysAgo\n", Charsets.UTF_8)
        // 触发从磁盘重新加载（换目录再切回或直接用新临时目录）
        val dir2 = Files.createTempDirectory("personal_assoc_decay_").toFile()
        try {
            File(dir2, "personal_assoc_boosts.tsv").writeText("测试\t旧词\t20.0\t10\t$ninetyDaysAgo\n", Charsets.UTF_8)
            PersonalAssociationBooster.recordContinuation(dir2, "测试", "旧词", weight = 1.0f)
            val lines = File(dir2, "personal_assoc_boosts.tsv").readLines(Charsets.UTF_8)
            val updatedScore = lines.first { it.startsWith("测试\t旧词\t") }.split('\t')[2].toFloat()
            // 旧实现直接 20.0 + 1.0 = 21.0；修复后应先 20.0 * 0.25 = 5.0 再 + 1.0 ≈ 6.0。
            assertTrue("Expected decayed score < 8.0f, was $updatedScore", updatedScore < 8.0f)
            assertTrue("Expected decayed score > 5.0f, was $updatedScore", updatedScore > 5.0f)
        } finally {
            PersonalAssociationBooster.clear(dir2)
            dir2.deleteRecursively()
        }
    }

    @Test
    fun forgetWordClearsBothBoostsAndPenalties() {
        PersonalAssociationBooster.recordSelection(
            tempDir, sessionId = 20L, contextText = "联系", pickedWord = "错名", shownWords = listOf("错名"),
        )
        PersonalAssociationBooster.noteAssociationUndone(tempDir, sessionId = 20L, deletedChar = "名")
        assertTrue(PersonalAssociationBooster.stats(tempDir).boostCount >= 1)
        assertTrue(PersonalAssociationBooster.stats(tempDir).penaltyCount >= 1)

        assertEquals(true, PersonalAssociationBooster.forgetWord(tempDir, "错名"))
        assertEquals(0, PersonalAssociationBooster.stats(tempDir).boostCount)
        assertEquals(0, PersonalAssociationBooster.stats(tempDir).penaltyCount)
    }

    @Test
    fun repeatedIgnoresDecayMaxedBoostSoStaleWinnerYields() {
        val now = System.currentTimeMillis()
        // 模拟旧数据里顶满上限的历史热词“个 → 号”（+40），加载后封顶并接受连续忽略反馈。
        File(tempDir, "personal_assoc_boosts.tsv").writeText("个\t号\t40.0\t28\t$now\n", Charsets.UTF_8)
        PersonalAssociationBooster.reload(tempDir)

        repeat(20) {
            PersonalAssociationBooster.onShownAndCommittedOther(
                dir = tempDir,
                shownContext = "个",
                shownWords = listOf("号", "人"),
                committedWord = "月",
            )
        }

        val candidates = mutableMapOf("号" to 0.50f, "月" to 0.50f)
        PersonalAssociationBooster.applyToCandidates(tempDir, "个", candidates)
        assertTrue(
            "Expected ignored stale winner '号' (${candidates["号"]}) to fall well below '月' (${candidates["月"]})",
            candidates.getValue("月") > candidates.getValue("号") + 0.25f,
        )
    }
}
