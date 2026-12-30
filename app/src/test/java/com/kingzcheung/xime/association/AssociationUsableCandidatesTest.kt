package com.kingzcheung.xime.association

import org.junit.Assert.assertEquals
import org.junit.Test

class AssociationUsableCandidatesTest {

    @Test
    fun `punctuation-only and single-letter predictions are dropped`() {
        val candidates = listOf("？\"", "。", "！！", "……", " ", "e", "呀", "好的。", "OK", "2", "😀")
            .map { AssociationCandidate(it, 1f) }
        assertEquals(listOf("呀", "好的。", "OK", "2", "😀"),
            AssociationManager.usableCandidates(candidates).map { it.text })
    }

    @Test
    fun `question mark is added conservatively only after sentence-final ma or ne`() {
        val base = listOf(AssociationCandidate("啊", 0.4f), AssociationCandidate("呀", 0.2f))
        assertEquals(
            listOf("？", "啊", "呀"),
            AssociationManager.withSentenceFinalQuestionMark("你知道吗", base).map { it.text },
        )
        assertEquals(
            listOf("啊", "？", "呀"),
            AssociationManager.withSentenceFinalQuestionMark("那你呢", base).map { it.text },
        )
        assertEquals(
            listOf("？"),
            AssociationManager.withSentenceFinalQuestionMark("呢", emptyList()).map { it.text },
        )
        // 去重，且其他疑问代词、非句尾或近音词不插问号。
        val withDup = listOf(AssociationCandidate("啊", 0.4f), AssociationCandidate("？", 0.9f))
        assertEquals(
            listOf("？", "啊"),
            AssociationManager.withSentenceFinalQuestionMark("吗", withDup).map { it.text },
        )
        for (ctx in listOf("谁", "哪", "什么", "多少", "几点", "怎么", "怎样", "干嘛", "吗？", "吗的")) {
            assertEquals(ctx, base, AssociationManager.withSentenceFinalQuestionMark(ctx, base))
        }
    }
}
