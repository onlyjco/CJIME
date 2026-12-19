package com.kingzcheung.xime.speech

import android.content.Context
import android.content.SharedPreferences
import com.kingzcheung.xime.settings.InputLanguage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.*
import java.io.File

class SpeechLanguagesTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun eachLanguageKeepsItsOwnModelAndCorrectionWithoutOverwritingLegacyPreferences() {
        val context = mock<Context>()
        val prefs = mock<SharedPreferences>()
        val editor = mock<SharedPreferences.Editor>()
        val stored = mutableMapOf("selected_model" to SpeechModelCatalog.TWO_PASS)
        whenever(context.filesDir).thenReturn(files.root)
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)
        whenever(prefs.getString(any(), anyOrNull())).thenAnswer { stored[it.getArgument<String>(0)] ?: it.getArgument<String?>(1) }
        whenever(prefs.edit()).thenReturn(editor)
        whenever(editor.putString(any(), anyOrNull())).thenAnswer { stored[it.getArgument(0)] = it.getArgument(1); editor }
        val manager = AsrModelManager(context)
        manager.setModel(SpeechModelCatalog.ZIPFORMER_TWO_PASS, InputLanguage.CHINESE)
        manager.setModel(SpeechModelCatalog.PARAFORMER, InputLanguage.ENGLISH)
        manager.setModel(SpeechModelCatalog.SENSEVOICE, InputLanguage.CANTONESE)
        manager.setRefinementEnabled(false, InputLanguage.CHINESE)
        assertEquals(SpeechModelCatalog.ZIPFORMER, manager.getSelectedModelId(InputLanguage.CHINESE))
        assertEquals(SpeechModelCatalog.PARAFORMER, manager.getSelectedModelId(InputLanguage.ENGLISH))
        assertEquals(SpeechModelCatalog.SENSEVOICE, manager.getSelectedModelId(InputLanguage.CANTONESE))
        assertEquals(SpeechModelCatalog.TWO_PASS, manager.getSelectedModelId())
        assertThrows(IllegalArgumentException::class.java) { manager.setModel(SpeechModelCatalog.ZIPFORMER, InputLanguage.CANTONESE) }
        assertThrows(IllegalStateException::class.java) { manager.selectionForLanguage(InputLanguage.CANTONESE) }
        assertEquals(SpeechModelCatalog.SENSEVOICE, stored["selected_model_yue"])
    }

    @Test fun cantoneseWithNothingDownloadedPointsToSenseVoice() {
        val context = mock<Context>()
        val prefs = mock<SharedPreferences>()
        val stored = mutableMapOf("selected_model" to SpeechModelCatalog.TWO_PASS)
        whenever(context.filesDir).thenReturn(files.root)
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)
        whenever(prefs.getString(any(), anyOrNull())).thenAnswer { stored[it.getArgument<String>(0)] ?: it.getArgument<String?>(1) }
        val manager = AsrModelManager(context)
        assertEquals(SpeechModelCatalog.SENSEVOICE, manager.getSelectedModelId(InputLanguage.CANTONESE))
        // 只是没选时的指向，不写进设置；用户自己选的照旧保留。
        assertNull(stored["selected_model_yue"])
    }

    @Test fun primaryAndCorrectionMustBothSupportTheLanguage() {
        assertTrue(SpeechLanguages.supports(SpeechModelCatalog.ZIPFORMER_TWO_PASS, InputLanguage.CHINESE))
        assertFalse(SpeechLanguages.supports(SpeechModelCatalog.ZIPFORMER_TWO_PASS, InputLanguage.ENGLISH))
        assertFalse(SpeechLanguages.supports(SpeechModelCatalog.TWO_PASS, InputLanguage.CANTONESE))
        assertTrue(SpeechLanguages.supports(SpeechModelCatalog.TWO_PASS, InputLanguage.ENGLISH))
        InputLanguage.speech.forEach { assertTrue(SpeechLanguages.supports(SpeechModelCatalog.SENSEVOICE, it)) }
        InputLanguage.entries.forEach { assertFalse(SpeechLanguages.supports("unknown-model", it)) }
        SpeechModelSelection.primaryIds.forEach { assertFalse(SpeechLanguages.supports(it, InputLanguage.UNSPECIFIED)) }
    }

    @Test fun compatibleChoiceIsKeptAndItsMissingFilesAreNotSilentlyReplaced() {
        assertEquals(SpeechModelCatalog.TWO_PASS, SpeechLanguages.select(InputLanguage.ENGLISH, SpeechModelCatalog.TWO_PASS) { true })
        val checked = mutableListOf<String>()
        val error = assertThrows(IllegalStateException::class.java) {
            SpeechLanguages.select(InputLanguage.CHINESE, SpeechModelCatalog.ZIPFORMER) { checked += it; false }
        }
        assertEquals(listOf(SpeechModelCatalog.ZIPFORMER), checked)
        assertTrue(error.message!!.contains("尚未完整下载"))
    }

    @Test fun incompatibleLanguageSelectsAnInstalledRecognizerWithoutUsingAnUnsupportedFirstPass() {
        assertEquals(SpeechModelCatalog.SENSEVOICE,
            SpeechLanguages.select(InputLanguage.CANTONESE, SpeechModelCatalog.ZIPFORMER_TWO_PASS) { it == SpeechModelCatalog.SENSEVOICE })
        assertEquals(SpeechModelCatalog.PARAFORMER,
            SpeechLanguages.select(InputLanguage.ENGLISH, SpeechModelCatalog.ZIPFORMER) { it == SpeechModelCatalog.PARAFORMER })
        assertEquals(SpeechModelCatalog.SENSEVOICE,
            SpeechLanguages.select(InputLanguage.ENGLISH, SpeechModelCatalog.ZIPFORMER) { it == SpeechModelCatalog.SENSEVOICE })
        assertEquals(SpeechModelCatalog.SENSEVOICE,
            SpeechLanguages.select(InputLanguage.ENGLISH, SpeechModelCatalog.ZIPFORMER_TWO_PASS) { true })
    }

    @Test fun unknownLanguageAndMissingResourcesProduceSpecificErrors() {
        assertThrows(IllegalArgumentException::class.java) {
            SpeechLanguages.select(InputLanguage.UNSPECIFIED, SpeechModelCatalog.SENSEVOICE) { error("must not inspect resources") }
        }
        val error = assertThrows(IllegalStateException::class.java) {
            SpeechLanguages.select(InputLanguage.CANTONESE, SpeechModelCatalog.TWO_PASS) { false }
        }
        assertTrue(error.message!!.contains("粤语"))
        assertTrue(error.message!!.contains("SenseVoice"))
    }

    @Test fun xasrSelectionChecksXasrFilesWithoutRequiringSenseVoice() {
        val context = mock<Context>()
        val prefs = mock<SharedPreferences>()
        whenever(context.filesDir).thenReturn(files.root)
        whenever(context.getExternalFilesDir(anyOrNull())).thenReturn(null)
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)
        val manager = AsrModelManager(context)
        fun writeModelFiles(id: String) {
            val dir = com.kingzcheung.xime.model.ModelStorage.getModelDir(context, id).apply { mkdirs() }
            SpeechModelCatalog.models.first { it.id == id }.resolvedVersion()!!.files.forEach {
                File(dir, it.name).writeText("ok")
            }
        }
        writeModelFiles(SpeechModelCatalog.XASR)
        val xasrOnly = manager.selection(SpeechModelCatalog.XASR, InputLanguage.CHINESE)
        assertTrue("X-ASR 独立模型不应要求 SenseVoice", xasrOnly.ready)
        assertEquals(SpeechModelCatalog.XASR, xasrOnly.secondModelId)
        assertEquals(xasrOnly.secondDir, xasrOnly.finalizerDir)
        assertEquals(SpeechDecisionPolicy.DIRECT, xasrOnly.decisionPolicy)

        writeModelFiles(SpeechModelCatalog.PARAFORMER)
        val paired = manager.selection(SpeechModelCatalog.PARAFORMER_XASR, InputLanguage.CHINESE)
        assertTrue("Paraformer + X-ASR 不应要求 SenseVoice", paired.ready)
        assertEquals(SpeechModelCatalog.PARAFORMER, paired.first?.id)
        assertEquals(SpeechModelCatalog.XASR, paired.secondModelId)
        assertEquals(paired.secondDir, paired.finalizerDir)
        assertEquals(SpeechDecisionPolicy.SECOND_PASS_GATE, paired.decisionPolicy)

        File(paired.secondDir!!, "joiner-epoch-99-avg-1.int8.onnx").delete()
        assertFalse("缺失任一 X-ASR 文件应判定未就绪", manager.selection(SpeechModelCatalog.PARAFORMER_XASR, InputLanguage.CHINESE).ready)
    }

    @Test fun retiredOrUnsupportedStoredPerLanguageModelFallsBackToInstalledCompatibleModel() {
        val context = mock<Context>()
        val prefs = mock<SharedPreferences>()
        val stored = mutableMapOf(
            "selected_model" to SpeechModelCatalog.XASR,
            "selected_model_en" to "xasr-480ms-qwen3-0.6b",
        )
        whenever(context.filesDir).thenReturn(files.root)
        whenever(context.getExternalFilesDir(anyOrNull())).thenReturn(null)
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)
        whenever(prefs.getString(any(), anyOrNull())).thenAnswer { stored[it.getArgument<String>(0)] ?: it.getArgument<String?>(1) }
        val senseDir = com.kingzcheung.xime.model.ModelStorage.getModelDir(context, SpeechModelCatalog.SENSEVOICE).apply { mkdirs() }
        SpeechModelCatalog.models.first { it.id == SpeechModelCatalog.SENSEVOICE }.resolvedVersion()!!.files.forEach {
            File(senseDir, it.name).writeText("ok")
        }
        val manager = AsrModelManager(context)
        assertEquals(SpeechModelCatalog.SENSEVOICE, manager.getSelectedModelId(InputLanguage.ENGLISH))
        // 回退只发生在读取时，不擅自覆盖或删除磁盘模型。
        assertEquals("xasr-480ms-qwen3-0.6b", stored["selected_model_en"])
        assertTrue(File(senseDir, "model.int8.onnx").isFile)
    }

    @Test fun invalidStoredPerLanguageModelSkipsUnreadyLegacyGlobalAndFindsInstalledModel() {
        val context = mock<Context>()
        val prefs = mock<SharedPreferences>()
        val stored = mutableMapOf(
            "selected_model" to SpeechModelCatalog.PARAFORMER, // 支持英文但未下载
            "selected_model_en" to "xasr-480ms-qwen3-0.6b",
        )
        whenever(context.filesDir).thenReturn(files.root)
        whenever(context.getExternalFilesDir(anyOrNull())).thenReturn(null)
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)
        whenever(prefs.getString(any(), anyOrNull())).thenAnswer { stored[it.getArgument<String>(0)] ?: it.getArgument<String?>(1) }
        val senseDir = com.kingzcheung.xime.model.ModelStorage.getModelDir(context, SpeechModelCatalog.SENSEVOICE).apply { mkdirs() }
        SpeechModelCatalog.models.first { it.id == SpeechModelCatalog.SENSEVOICE }.resolvedVersion()!!.files.forEach {
            File(senseDir, it.name).writeText("ok")
        }
        val manager = AsrModelManager(context)
        assertEquals(SpeechModelCatalog.SENSEVOICE, manager.getSelectedModelId(InputLanguage.ENGLISH))

        // 中文仅安装 X-ASR 且旧全局模型 Paraformer 未下载时，也能恢复到 X-ASR。
        val zhStored = mutableMapOf(
            "selected_model" to SpeechModelCatalog.PARAFORMER,
            "selected_model_zh" to "xasr-480ms-qwen3-0.6b",
        )
        whenever(prefs.getString(any(), anyOrNull())).thenAnswer { zhStored[it.getArgument<String>(0)] ?: it.getArgument<String?>(1) }
        senseDir.deleteRecursively()
        val xasrDir = com.kingzcheung.xime.model.ModelStorage.getModelDir(context, SpeechModelCatalog.XASR).apply { mkdirs() }
        SpeechModelCatalog.models.first { it.id == SpeechModelCatalog.XASR }.resolvedVersion()!!.files.forEach {
            File(xasrDir, it.name).writeText("ok")
        }
        assertEquals(SpeechModelCatalog.XASR, manager.getSelectedModelId(InputLanguage.CHINESE))
    }

    @Test fun multilingualSelectionPreservesPreferencesAndUsesLanguageSpecificTag() {
        val context = mock<Context>()
        val prefs = mock<SharedPreferences>()
        whenever(context.filesDir).thenReturn(files.root)
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)
        whenever(prefs.getString(any(), anyOrNull())).thenAnswer {
            if (it.getArgument<String>(0) == "selected_model") SpeechModelCatalog.ZIPFORMER_TWO_PASS else it.getArgument<String?>(1)
        }
        val sense = File(files.root, "models/${SpeechModelCatalog.SENSEVOICE}").apply { mkdirs() }
        File(sense, "model.int8.onnx").writeBytes(byteArrayOf(1))
        File(sense, "tokens.txt").writeText("test fixture")
        val manager = AsrModelManager(context)
        val cantonese = manager.selectionForLanguage(InputLanguage.CANTONESE)
        val english = manager.selectionForLanguage(InputLanguage.ENGLISH)
        val japanese = manager.selectionForLanguage(InputLanguage.JAPANESE)
        val korean = manager.selectionForLanguage(InputLanguage.KOREAN)
        assertEquals(SpeechModelCatalog.SENSEVOICE, cantonese.mode)
        assertEquals(SpeechModelCatalog.SENSEVOICE, japanese.mode)
        assertEquals(SpeechModelCatalog.SENSEVOICE, korean.mode)
        assertNull(cantonese.first)
        assertNull(japanese.first)
        assertNull(korean.first)
        assertEquals("yue", cantonese.recognitionLanguage)
        assertEquals("auto", english.recognitionLanguage)
        assertEquals("ja", japanese.recognitionLanguage)
        assertEquals("ko", korean.recognitionLanguage)
        assertEquals(SpeechModelCatalog.ZIPFORMER_TWO_PASS, manager.getSelectedModelId())
        verify(prefs, never()).edit()
        File(sense, "tokens.txt").writeText("")
        assertThrows(IllegalStateException::class.java) { manager.selectionForLanguage(InputLanguage.CANTONESE) }
        assertThrows(IllegalStateException::class.java) { manager.selectionForLanguage(InputLanguage.JAPANESE) }
        assertThrows(IllegalStateException::class.java) { manager.selectionForLanguage(InputLanguage.KOREAN) }
    }

    @Test fun incompatibleExplicitSelectionIsRejectedBeforeFileAccess() {
        val context = mock<Context>()
        assertThrows(IllegalArgumentException::class.java) {
            AsrModelManager(context).selection(SpeechModelCatalog.ZIPFORMER_TWO_PASS, InputLanguage.CANTONESE)
        }
        verifyNoInteractions(context)
    }
}
