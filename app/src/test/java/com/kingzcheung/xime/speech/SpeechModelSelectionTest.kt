package com.kingzcheung.xime.speech

import com.kingzcheung.xime.speech.SpeechModelSelection.Finish
import org.junit.Assert.*
import org.junit.Test

class SpeechModelSelectionTest {
    private val bases = SpeechModelSelection.primaryIds
    private val modes = bases + listOf(
        SpeechModelCatalog.TWO_PASS,
        SpeechModelCatalog.ZIPFORMER_TWO_PASS,
        SpeechModelCatalog.PARAFORMER_XASR,
        SpeechModelCatalog.ZIPFORMER_XASR,
    )

    @Test fun everyPrimaryCanBeSelectedFromEveryStoredMode() {
        modes.forEach { from -> bases.forEach { to ->
            val result = SpeechModelSelection.selectPrimary(from, to)
            assertEquals(to, SpeechModelSelection.primary(result))
            assertEquals(to in listOf(SpeechModelCatalog.PARAFORMER, SpeechModelCatalog.ZIPFORMER) && SpeechModelSelection.hasCorrection(from),
                SpeechModelSelection.hasCorrection(result))
        } }
    }

    @Test fun correctionNeverChangesPrimaryOrPairsSenseVoiceWithItself() {
        modes.forEach { mode -> listOf(false, true).forEach { enabled ->
            val result = SpeechModelSelection.withCorrection(mode, enabled)
            assertEquals(SpeechModelSelection.primary(mode), SpeechModelSelection.primary(result))
            assertEquals(enabled && SpeechModelSelection.primary(mode) in listOf(SpeechModelCatalog.PARAFORMER, SpeechModelCatalog.ZIPFORMER), SpeechModelSelection.hasCorrection(result))
        } }
    }

    @Test fun storedPairsRemainCompatible() {
        assertEquals(SpeechModelCatalog.ZIPFORMER_TWO_PASS, SpeechModelSelection.withCorrection(SpeechModelCatalog.ZIPFORMER, true))
        assertEquals(SpeechModelCatalog.TWO_PASS, SpeechModelSelection.withCorrection(SpeechModelCatalog.PARAFORMER, true))
        assertEquals(SpeechModelCatalog.SENSEVOICE, SpeechModelSelection.withCorrection(SpeechModelCatalog.SENSEVOICE, true))
    }

    @Test(expected = IllegalArgumentException::class) fun pairCannotBeSelectedAsPrimary() {
        SpeechModelSelection.selectPrimary(SpeechModelCatalog.ZIPFORMER, SpeechModelCatalog.TWO_PASS)
    }

    @Test fun removedDialectCorrectionFallsBackToSenseVoice() {
        assertEquals(SpeechModelCatalog.TWO_PASS, SpeechModelSelection.withoutRetiredCorrector("${SpeechModelCatalog.PARAFORMER}+dolphin-base-ctc-int8"))
        assertEquals(SpeechModelCatalog.ZIPFORMER_TWO_PASS, SpeechModelSelection.withoutRetiredCorrector("${SpeechModelCatalog.ZIPFORMER}+telespeech-ctc-int8"))
        modes.forEach { assertEquals(it, SpeechModelSelection.withoutRetiredCorrector(it)) }
    }

    /** One rule for the :asr service and the settings page: which model writes the final Chinese text. */
    @Test fun chineseFinalizerMatchesWhatTheServiceRuns() {
        val c = SpeechModelCatalog
        fun final(mode: String, whole: Boolean, xasr: Boolean, chinese: Boolean = true) =
            SpeechModelSelection.pipeline(mode, chinese, whole, xasr).finalizer
        assertEquals(c.XASR, final(c.TWO_PASS, whole = true, xasr = true))
        assertEquals(c.XASR, final(c.ZIPFORMER_TWO_PASS, whole = true, xasr = true))
        assertEquals(c.SENSEVOICE, final(c.TWO_PASS, whole = false, xasr = true))
        assertEquals(c.SENSEVOICE, final(c.TWO_PASS, whole = true, xasr = false))
        // SenseVoice alone (public default): X-ASR, once downloaded, decodes Chinese whenever 整句定稿 is on.
        assertEquals(c.XASR, final(c.SENSEVOICE, whole = true, xasr = true))
        assertEquals(c.SENSEVOICE, final(c.SENSEVOICE, whole = false, xasr = true))
        assertEquals(c.SENSEVOICE, final(c.SENSEVOICE, whole = true, xasr = false))
        assertEquals(c.SENSEVOICE, final(c.SENSEVOICE, whole = true, xasr = true, chinese = false))
        assertEquals(c.PARAFORMER, final(c.PARAFORMER, whole = true, xasr = true))
        // English corrects with SenseVoice; X-ASR is Chinese only.
        assertEquals(c.SENSEVOICE, final(c.TWO_PASS, whole = true, xasr = true, chinese = false))
    }

    @Test fun wholeSentenceAppliesOnlyWhereTheSessionUsesIt() {
        val c = SpeechModelCatalog
        listOf(c.TWO_PASS, c.ZIPFORMER_TWO_PASS, c.SENSEVOICE).forEach {
            assertTrue(it, SpeechModelSelection.wholeSentenceApplies(it, chinese = true))
            assertFalse(it, SpeechModelSelection.wholeSentenceApplies(it, chinese = false))
        }
        listOf(c.PARAFORMER, c.ZIPFORMER).forEach {
            assertFalse(it, SpeechModelSelection.wholeSentenceApplies(it, chinese = true))
        }
        assertFalse(SpeechModelSelection.pipeline(c.TWO_PASS, chinese = true, wholeSentenceOn = false, xasrReady = true).wholeSentence)
        assertEquals(c.PARAFORMER, SpeechModelSelection.pipeline(c.TWO_PASS, true, true, false).preview)
        assertNull(SpeechModelSelection.pipeline(c.SENSEVOICE, true, true, false).preview)
    }

    /** 「说完后」单选的三项各对应一种原有存储组合，选了再读回来是同一项，且与 :asr 实际定稿一致。 */
    @Test fun finishChoiceRoundTripsThroughStoredValues() {
        val c = SpeechModelCatalog
        fun roundTrip(mode: String, chinese: Boolean, whole: Boolean, pick: SpeechModelSelection.Finish): SpeechModelSelection.Finish {
            val (stored, wholeAfter) = SpeechModelSelection.applyFinish(mode, chinese, pick)
            return SpeechModelSelection.finish(stored, chinese, wholeAfter ?: whole)
        }
        for (mode in listOf(c.PARAFORMER, c.TWO_PASS, c.ZIPFORMER_TWO_PASS, c.SENSEVOICE)) for (whole in listOf(true, false)) {
            SpeechModelSelection.finishOptions(mode, chinese = true).forEach { pick ->
                assertEquals("$mode whole=$whole", pick, roundTrip(mode, true, whole, pick))
            }
        }
        // 用户当前的组合：Paraformer + SenseVoice + 整句开 → 整句定稿 (X-ASR 已下载时由它定稿)。
        assertEquals(Finish.WHOLE, SpeechModelSelection.finish(c.TWO_PASS, chinese = true, wholeSentenceOn = true))
        assertEquals(Finish.SENSEVOICE, SpeechModelSelection.finish(c.TWO_PASS, chinese = true, wholeSentenceOn = false))
        assertEquals(Finish.NONE, SpeechModelSelection.finish(c.PARAFORMER, chinese = true, wholeSentenceOn = true))
        // 英文：整句开关不影响；只用 SenseVoice 时没得选。
        assertEquals(Finish.SENSEVOICE, SpeechModelSelection.finish(c.TWO_PASS, chinese = false, wholeSentenceOn = true))
        assertEquals(listOf(Finish.NONE, Finish.SENSEVOICE), SpeechModelSelection.finishOptions(c.TWO_PASS, chinese = false))
        assertEquals(listOf(Finish.NONE), SpeechModelSelection.finishOptions(c.SENSEVOICE, chinese = false))
        assertEquals(listOf(Finish.NONE, Finish.WHOLE), SpeechModelSelection.finishOptions(c.SENSEVOICE, chinese = true))
        // 英文的选择从不改整句开关（它只管中文）。
        assertNull(SpeechModelSelection.applyFinish(c.TWO_PASS, chinese = false, finish = Finish.NONE).second)
        assertNull(SpeechModelSelection.applyFinish(c.PARAFORMER, chinese = false, finish = Finish.SENSEVOICE).second)
        // 流式中文选「不校正」不动整句开关（没有校正时它本来不生效）。
        assertNull(SpeechModelSelection.applyFinish(c.TWO_PASS, chinese = true, finish = Finish.NONE).second)
        // 各项与 :asr 的定稿模型一致。
        val (whole, on) = SpeechModelSelection.applyFinish(c.PARAFORMER, chinese = true, finish = Finish.WHOLE)
        assertEquals(c.XASR, SpeechModelSelection.pipeline(whole, true, on!!, xasrReady = true).finalizer)
        val (sense, off) = SpeechModelSelection.applyFinish(c.TWO_PASS, chinese = true, finish = Finish.SENSEVOICE)
        assertEquals(c.SENSEVOICE, SpeechModelSelection.pipeline(sense, true, off!!, xasrReady = true).finalizer)
    }

    @Test fun chineseZipformerIsOfferedOnlyToItsCurrentUsers() {
        val c = SpeechModelCatalog
        assertFalse(c.ZIPFORMER in SpeechModelSelection.offeredIds(c.SENSEVOICE))
        assertTrue(c.ZIPFORMER in SpeechModelSelection.offeredIds(c.ZIPFORMER))
        assertTrue(listOf(c.PARAFORMER, c.SENSEVOICE, c.FIRERED_ASR2).all { it in SpeechModelSelection.offeredIds(c.SENSEVOICE) })
    }

    @Test fun fireRedAsr2SupportsChineseCantoneseEnglishAsStandaloneOfflineModel() {
        val c = SpeechModelCatalog
        assertTrue(SpeechLanguages.supports(c.FIRERED_ASR2, com.kingzcheung.xime.settings.InputLanguage.CHINESE))
        assertTrue(SpeechLanguages.supports(c.FIRERED_ASR2, com.kingzcheung.xime.settings.InputLanguage.CANTONESE))
        assertTrue(SpeechLanguages.supports(c.FIRERED_ASR2, com.kingzcheung.xime.settings.InputLanguage.ENGLISH))
        assertFalse(SpeechLanguages.supports(c.FIRERED_ASR2, com.kingzcheung.xime.settings.InputLanguage.JAPANESE))
        assertFalse(SpeechLanguages.supports(c.FIRERED_ASR2, com.kingzcheung.xime.settings.InputLanguage.KOREAN))
        assertEquals(c.FIRERED_ASR2, SpeechModelSelection.withCorrection(c.FIRERED_ASR2, true))
        assertFalse(SpeechModelSelection.wholeSentenceApplies(c.FIRERED_ASR2, chinese = true))
        assertEquals(listOf(Finish.NONE), SpeechModelSelection.finishOptions(c.FIRERED_ASR2, chinese = true))
        assertEquals(c.FIRERED_ASR2, SpeechModelSelection.pipeline(c.FIRERED_ASR2, chinese = true, wholeSentenceOn = true, xasrReady = true).finalizer)
        assertEquals("今天吃火锅", cleanSenseVoiceText("<sichuan><zh>今天吃火锅<sil>"))
        val info = c.models.first { it.id == c.FIRERED_ASR2 }
        assertTrue(info.files.size == 2 && info.files.all { it.sha256.length == 64 && it.sizeBytes > 0L })
    }

    @Test fun decoupledPipelineSupportsStandaloneXasrAndParaformerXasrWithoutSenseVoice() {
        val c = SpeechModelCatalog
        // X-ASR 独立与流式组合均不依赖 SenseVoice，且当前仅开放给中文。
        assertEquals(listOf(c.XASR), SpeechModelSelection.requiredModelIds(c.XASR))
        assertEquals(listOf(c.PARAFORMER, c.XASR), SpeechModelSelection.requiredModelIds(c.PARAFORMER_XASR))
        assertEquals(listOf(c.ZIPFORMER, c.XASR), SpeechModelSelection.requiredModelIds(c.ZIPFORMER_XASR))
        assertEquals(listOf(c.PARAFORMER, c.SENSEVOICE), SpeechModelSelection.requiredModelIds(c.TWO_PASS))
        listOf(c.XASR, c.PARAFORMER_XASR, c.ZIPFORMER_XASR).forEach { id ->
            assertTrue(id, SpeechLanguages.supports(id, com.kingzcheung.xime.settings.InputLanguage.CHINESE))
            assertFalse(id, SpeechLanguages.supports(id, com.kingzcheung.xime.settings.InputLanguage.ENGLISH))
            assertFalse(id, SpeechLanguages.supports(id, com.kingzcheung.xime.settings.InputLanguage.JAPANESE))
        }
        // 三维解耦字段验证。
        val pXasr = SpeechModelSelection.pipeline(c.PARAFORMER_XASR, chinese = true, wholeSentenceOn = true, xasrReady = true)
        assertEquals(SpeechModelSelection.PreviewModel.PARAFORMER, pXasr.previewModel)
        assertEquals(SpeechModelSelection.FinalModel.XASR, pXasr.finalModel)
        assertEquals(SpeechModelSelection.DecisionPolicy.SECOND_PASS_GATE, pXasr.decisionPolicy)
        assertTrue(pXasr.wholeSentence)

        val standaloneXasr = SpeechModelSelection.pipeline(c.XASR, chinese = true, wholeSentenceOn = true, xasrReady = true)
        assertEquals(SpeechModelSelection.PreviewModel.NONE, standaloneXasr.previewModel)
        assertEquals(SpeechModelSelection.FinalModel.XASR, standaloneXasr.finalModel)
        assertEquals(SpeechModelSelection.DecisionPolicy.DIRECT, standaloneXasr.decisionPolicy)
        assertTrue(standaloneXasr.wholeSentence)

        val paraformerOnly = SpeechModelSelection.pipeline(c.PARAFORMER, chinese = true, wholeSentenceOn = true, xasrReady = true)
        assertEquals(SpeechModelSelection.PreviewModel.PARAFORMER, paraformerOnly.previewModel)
        assertEquals(SpeechModelSelection.FinalModel.PREVIEW_ONLY, paraformerOnly.finalModel)
        assertEquals(SpeechModelSelection.DecisionPolicy.DIRECT, paraformerOnly.decisionPolicy)

        // xasrReady=true 时在中文流式下选整句定稿直接存储 paraformer-xasr，不强绑 SenseVoice。
        assertEquals(
            c.PARAFORMER_XASR to true,
            SpeechModelSelection.applyFinish(c.PARAFORMER, chinese = true, finish = Finish.WHOLE, xasrReady = true),
        )
        assertEquals(
            c.XASR to true,
            SpeechModelSelection.applyFinish(c.XASR, chinese = true, finish = Finish.WHOLE, xasrReady = false),
        )
        assertEquals(
            c.XASR to false,
            SpeechModelSelection.applyFinish(c.XASR, chinese = true, finish = Finish.NONE, xasrReady = true),
        )
        assertEquals(Finish.WHOLE, SpeechModelSelection.finish(c.PARAFORMER_XASR, chinese = true, wholeSentenceOn = true))
        assertEquals(Finish.WHOLE, SpeechModelSelection.finish(c.PARAFORMER_XASR, chinese = true, wholeSentenceOn = false))
        assertEquals(
            true,
            SpeechModelSelection.pipeline(c.PARAFORMER_XASR, chinese = true, wholeSentenceOn = false, xasrReady = true).wholeSentence,
        )
        assertEquals(c.TWO_PASS to false, SpeechModelSelection.applyFinish(c.PARAFORMER_XASR, chinese = true, finish = Finish.SENSEVOICE, xasrReady = true))
    }
}
