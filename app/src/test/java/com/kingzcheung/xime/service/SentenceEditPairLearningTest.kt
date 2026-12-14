package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.math.ln

class SentenceEditPairLearningTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun bilateralContext_threeCommitsAcrossTwoSessions_promotesMatchingAndNeverAffectsDifferentRightContext() {
        val store = SentenceEditPairLearning.Store()
        val rimeDir = tempFolder.newFolder("rime")
        val t0 = 1_700_000_000_000L

        // Session 1: edit 我们[在]试试 -> 我们[再]试试 and commit twice
        for (i in 0 until 2) {
            store.onSentenceEditApplied(
                sessionId = 101L,
                schemaGroup = SentenceEditPairLearning.SCHEMA_DP,
                leftCommittedCtx = "",
                sentenceBefore = "我们在试试",
                start = 2,
                end = 3,
                originalWord = "在",
                chosenWord = "再",
                sentenceAfter = "我们再试试",
            )
            assertEquals(1, store.onCommitted(rimeDir, 101L, "我们再试试", incognito = false, nowMs = t0 + i * 1000L))
        }

        // Session 2: 3rd commit in a distinct session
        store.onSentenceEditApplied(
            sessionId = 202L,
            schemaGroup = SentenceEditPairLearning.SCHEMA_DP,
            leftCommittedCtx = "",
            sentenceBefore = "我们在试试",
            start = 2,
            end = 3,
            originalWord = "在",
            chosenWord = "再",
            sentenceAfter = "我们再试试",
        )
        assertEquals(1, store.onCommitted(rimeDir, 202L, "我们再试试", incognito = false, nowMs = t0 + 60_000L))

        val records = store.loadRecords(rimeDir)
        assertEquals(1, records.size)
        val rec = records.single()
        assertEquals("我们", rec.leftCtx)
        assertEquals("试试", rec.rightCtx)

        // Matching bilateral context: 我们[再 vs 在]试试 -> full bias ln((1+3)/(1+0)) = ln(4) ≈ 1.386, sessions = 2
        val matchBias = SentenceEditPairLearning.evaluatePairBias(
            records = records,
            schemaGroup = SentenceEditPairLearning.SCHEMA_DP,
            queryLeft = "我们",
            queryRight = "试试",
            candidateWord = "再",
            baselineWord = "在",
            nowMs = t0 + 60_000L,
        )
        assertTrue(matchBias.bothSidesMatched)
        assertEquals(2, matchBias.chosenSessions)
        assertEquals(3.0, matchBias.chosenScore, 1e-3)
        assertEquals(ln(4.0), matchBias.bias, 1e-3)

        // HARD REGRESSION: 我们在这里 has a different right context ("这里" != "试试") -> MUST NOT fire (bias == 0.0)!
        val mismatchBias = SentenceEditPairLearning.evaluatePairBias(
            records = records,
            schemaGroup = SentenceEditPairLearning.SCHEMA_DP,
            queryLeft = "我们",
            queryRight = "这里",
            candidateWord = "再",
            baselineWord = "在",
            nowMs = t0 + 60_000L,
        )
        assertEquals(0.0, mismatchBias.bias, 1e-9)
        assertEquals(0.0, mismatchBias.chosenScore, 1e-9)
        assertFalse(mismatchBias.bothSidesMatched)

        // Schema isolation: full pinyin MUST NOT read double pinyin records
        val otherSchemaBias = SentenceEditPairLearning.evaluatePairBias(
            records = records,
            schemaGroup = SentenceEditPairLearning.SCHEMA_FULL,
            queryLeft = "我们",
            queryRight = "试试",
            candidateWord = "再",
            baselineWord = "在",
            nowMs = t0 + 60_000L,
        )
        assertEquals(0.0, otherSchemaBias.bias, 1e-9)
    }

    @Test
    fun editRevertedBeforeCommit_hasZeroNetBiasAndWritesNoRecord() {
        val store = SentenceEditPairLearning.Store()
        val rimeDir = tempFolder.newFolder("rime_revert")
        var associationCalls = 0

        // 有 -> 又
        store.onSentenceEditApplied(
            sessionId = 301L,
            schemaGroup = SentenceEditPairLearning.SCHEMA_DP,
            leftCommittedCtx = "",
            sentenceBefore = "是不是有进一步提升了",
            start = 3,
            end = 4,
            originalWord = "有",
            chosenWord = "又",
            sentenceAfter = "是不是又进一步提升了",
        )
        assertEquals(1, store.pendingCount(301L))

        // 又 -> 有 (revert back before commit)
        store.onSentenceEditApplied(
            sessionId = 301L,
            schemaGroup = SentenceEditPairLearning.SCHEMA_DP,
            leftCommittedCtx = "",
            sentenceBefore = "是不是又进一步提升了",
            start = 3,
            end = 4,
            originalWord = "又",
            chosenWord = "有",
            sentenceAfter = "是不是有进一步提升了",
        )
        assertEquals(0, store.pendingCount(301L))

        val saved = store.onCommitted(rimeDir, 301L, "是不是有进一步提升了", incognito = false) {
            associationCalls++
        }
        assertEquals(0, saved)
        assertEquals(0, associationCalls)
        assertTrue(store.loadRecords(rimeDir).isEmpty())
    }

    @Test
    fun editCancelledOrIncognito_persistsNothing() {
        val store = SentenceEditPairLearning.Store()
        val rimeDir = tempFolder.newFolder("rime_cancel")
        var associationCalls = 0

        // 1. Cancelled via discardSession (backspace-to-empty / clear / switch editor)
        store.onSentenceEditApplied(
            sessionId = 401L,
            schemaGroup = SentenceEditPairLearning.SCHEMA_FULL,
            leftCommittedCtx = "",
            sentenceBefore = "我们在试试",
            start = 2,
            end = 3,
            originalWord = "在",
            chosenWord = "再",
            sentenceAfter = "我们再试试",
        )
        store.discardSession(401L)
        assertEquals(0, store.onCommitted(rimeDir, 401L, "我们再试试", incognito = false) { associationCalls++ })
        assertEquals(0, associationCalls)
        assertTrue(store.loadRecords(rimeDir).isEmpty())

        // 2. Incognito commit writes nothing
        store.onSentenceEditApplied(
            sessionId = 402L,
            schemaGroup = SentenceEditPairLearning.SCHEMA_FULL,
            leftCommittedCtx = "",
            sentenceBefore = "我们在试试",
            start = 2,
            end = 3,
            originalWord = "在",
            chosenWord = "再",
            sentenceAfter = "我们再试试",
        )
        assertEquals(0, store.onCommitted(rimeDir, 402L, "我们再试试", incognito = true) { associationCalls++ })
        assertEquals(0, associationCalls)
        assertTrue(store.loadRecords(rimeDir).isEmpty())
    }

    @Test
    fun chainedEditAndSingleSideCapAndHalfLifeDecay() {
        val store = SentenceEditPairLearning.Store()
        val rimeDir = tempFolder.newFolder("rime_decay")
        val t0 = 1_700_000_000_000L

        // A -> B -> C collapses into net edit A -> C at end of sentence (left-only context)
        store.onSentenceEditApplied(
            sessionId = 501L,
            schemaGroup = SentenceEditPairLearning.SCHEMA_DP,
            leftCommittedCtx = "",
            sentenceBefore = "今天打",
            start = 2,
            end = 3,
            originalWord = "打",
            chosenWord = "大",
            sentenceAfter = "今天大",
        )
        store.onSentenceEditApplied(
            sessionId = 501L,
            schemaGroup = SentenceEditPairLearning.SCHEMA_DP,
            leftCommittedCtx = "",
            sentenceBefore = "今天大",
            start = 2,
            end = 3,
            originalWord = "大",
            chosenWord = "答",
            sentenceAfter = "今天答",
        )
        assertEquals(1, store.onCommitted(rimeDir, 501L, "今天答", incognito = false, nowMs = t0))

        val records = store.loadRecords(rimeDir)
        assertEquals(1, records.size)
        assertEquals("今天", records[0].leftCtx)
        assertEquals("", records[0].rightCtx)

        // Single-side match is capped at 0.6 (even though ln(2) ≈ 0.693)
        val singleNow = SentenceEditPairLearning.evaluatePairBias(
            records = records,
            schemaGroup = SentenceEditPairLearning.SCHEMA_DP,
            queryLeft = "今天",
            queryRight = "",
            candidateWord = "答",
            baselineWord = "打",
            nowMs = t0,
        )
        assertFalse(singleNow.bothSidesMatched)
        assertEquals(0.6, singleNow.bias, 1e-6)

        // After 45 days (one half-life), score halves from 1.0 -> 0.5, ln(1.5) ≈ 0.4055
        val after45Days = t0 + (45L * 86_400_000L)
        val decayed = SentenceEditPairLearning.evaluatePairBias(
            records = records,
            schemaGroup = SentenceEditPairLearning.SCHEMA_DP,
            queryLeft = "今天",
            queryRight = "",
            candidateWord = "答",
            baselineWord = "打",
            nowMs = after45Days,
        )
        assertEquals(0.5, decayed.chosenScore, 1e-3)
        assertEquals(ln(1.5), decayed.bias, 1e-3)
    }

    @Test
    fun forgetWordRemovesMatchingContextPairsFromDisk() {
        val store = SentenceEditPairLearning.Store()
        val rimeDir = tempFolder.newFolder("rime_forget")
        store.onSentenceEditApplied(
            sessionId = 601L,
            schemaGroup = SentenceEditPairLearning.SCHEMA_DP,
            leftCommittedCtx = "",
            sentenceBefore = "我们要去张山家",
            start = 4,
            end = 6,
            originalWord = "张山",
            chosenWord = "张三",
            sentenceAfter = "我们要去张三家",
        )
        assertEquals(1, store.onCommitted(rimeDir, 601L, "我们要去张三家", incognito = false))
        assertEquals(1, store.loadRecords(rimeDir).size)

        assertEquals(true, store.forgetWord(rimeDir, "张三"))
        assertTrue(store.loadRecords(rimeDir).isEmpty())
        assertFalse(store.forgetWord(rimeDir, "张三"))
    }

    @Test
    fun confirmedSentenceEditAutoCommitsOnlyOnMatchingRevisionChineseEncodingKey() {
        val state = ConfirmedSentenceEditState(
            sessionId = 701L,
            schemaId = "double_pinyin_shoudao",
            revision = 42L,
            inputCode = "dakl",
        )

        // Matching Chinese encoding key (letter / Shift+letter / merged key) auto-commits first
        assertTrue(
            shouldAutoCommitConfirmedSentenceEdit(
                confirmed = state,
                sessionId = 701L,
                schemaId = "double_pinyin_shoudao",
                currentRevision = 42L,
                isChinese = true,
                isEncodingKey = true,
            )
        )

        // Non-encoding keys (backspace, space, punctuation) must NOT auto-commit through this hook
        assertFalse(
            shouldAutoCommitConfirmedSentenceEdit(
                confirmed = state,
                sessionId = 701L,
                schemaId = "double_pinyin_shoudao",
                currentRevision = 42L,
                isChinese = true,
                isEncodingKey = false,
            )
        )

        // ASCII mode must NOT auto-commit
        assertFalse(
            shouldAutoCommitConfirmedSentenceEdit(
                confirmed = state,
                sessionId = 701L,
                schemaId = "double_pinyin_shoudao",
                currentRevision = 42L,
                isChinese = false,
                isEncodingKey = true,
            )
        )

        // After backspace / candidate select / clear, engine revision advances -> stale, no auto-commit
        assertFalse(
            shouldAutoCommitConfirmedSentenceEdit(
                confirmed = state,
                sessionId = 701L,
                schemaId = "double_pinyin_shoudao",
                currentRevision = 43L,
                isChinese = true,
                isEncodingKey = true,
            )
        )

        // Switching input field or schema invalidates the confirmed lock
        assertFalse(
            shouldAutoCommitConfirmedSentenceEdit(
                confirmed = state,
                sessionId = 702L,
                schemaId = "double_pinyin_shoudao",
                currentRevision = 42L,
                isChinese = true,
                isEncodingKey = true,
            )
        )
        assertFalse(
            shouldAutoCommitConfirmedSentenceEdit(
                confirmed = state,
                sessionId = 701L,
                schemaId = "rime_ice",
                currentRevision = 42L,
                isChinese = true,
                isEncodingKey = true,
            )
        )
        assertFalse(
            shouldAutoCommitConfirmedSentenceEdit(
                confirmed = null,
                sessionId = 701L,
                schemaId = "double_pinyin_shoudao",
                currentRevision = 42L,
                isChinese = true,
                isEncodingKey = true,
            )
        )
    }

    @Test
    fun planAResolvesContinueInCompositionWhenPreeditVisibleAndAutoCommitWhenPreeditHidden() {
        val state = ConfirmedSentenceEditState(
            sessionId = 701L,
            schemaId = "double_pinyin_shoudao",
            revision = 42L,
            inputCode = "dakl",
        )

        // 有编码显示：不提前上屏，原地推进新段续写并吃前文上下文联想
        assertEquals(
            ConfirmedSentenceEditAction.CONTINUE_IN_COMPOSITION,
            resolveConfirmedSentenceEditAction(
                confirmed = state,
                hasConfirmedInComposition = true,
                sessionId = 701L,
                schemaId = "double_pinyin_shoudao",
                currentRevision = 42L,
                isChinese = true,
                isEncodingKey = true,
                preeditHidden = false,
            )
        )

        // 退格删光新拼音回到已确认段后，confirmed 已清空但 hasConfirmedInComposition 仍为 true -> 再次续打仍推进新段
        assertEquals(
            ConfirmedSentenceEditAction.CONTINUE_IN_COMPOSITION,
            resolveConfirmedSentenceEditAction(
                confirmed = null,
                hasConfirmedInComposition = true,
                sessionId = 701L,
                schemaId = "double_pinyin_shoudao",
                currentRevision = 45L,
                isChinese = true,
                isEncodingKey = true,
                preeditHidden = false,
            )
        )

        // 关闭编码显示：仍自动先上屏，防止盲打时看不到已确认前缀
        assertEquals(
            ConfirmedSentenceEditAction.COMMIT_BEFORE_INPUT,
            resolveConfirmedSentenceEditAction(
                confirmed = state,
                hasConfirmedInComposition = true,
                sessionId = 701L,
                schemaId = "double_pinyin_shoudao",
                currentRevision = 42L,
                isChinese = true,
                isEncodingKey = true,
                preeditHidden = true,
            )
        )

        // 普通打字（未做过局部修改）且非中文或非编码键 -> NONE
        assertEquals(
            ConfirmedSentenceEditAction.NONE,
            resolveConfirmedSentenceEditAction(
                confirmed = null,
                hasConfirmedInComposition = false,
                sessionId = 701L,
                schemaId = "double_pinyin_shoudao",
                currentRevision = 42L,
                isChinese = true,
                isEncodingKey = true,
                preeditHidden = false,
            )
        )
        assertEquals(
            ConfirmedSentenceEditAction.NONE,
            resolveConfirmedSentenceEditAction(
                confirmed = state,
                hasConfirmedInComposition = true,
                sessionId = 701L,
                schemaId = "double_pinyin_shoudao",
                currentRevision = 42L,
                isChinese = false,
                isEncodingKey = true,
                preeditHidden = false,
            )
        )
    }
}
