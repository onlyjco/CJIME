package com.kingzcheung.xime.service

import android.app.Application
import android.content.SharedPreferences
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.settings.CustomAuxCodeManager
import com.kingzcheung.xime.settings.InputScheme
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.SpellingPatches
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CandidateOptionsCacheTest {

    private class FakeCandidateOptionsBackend(
        override var isInitialized: Boolean = true,
        var sessionGen: Long = 1L,
        var schemaId: String = "rime_ice",
    ) : CandidateOptionsBackend {
        override var learnAsSimplified: Boolean = false
        val options = LinkedHashMap<String, Boolean>()
        val userConfig = LinkedHashMap<String, Boolean>()
        var getOptionCalls = 0
        var setOptionCalls = 0
        var syncAuxCalls = 0
        var syncAuxReturn = false
        var onBeforeSyncAux: (() -> Unit)? = null

        override fun currentSessionGeneration(): Long = sessionGen
        override fun getCurrentSchema(): String = schemaId

        override fun getOption(name: String): Boolean {
            getOptionCalls++
            return options[name] ?: false
        }

        override fun setOption(name: String, value: Boolean) {
            setOptionCalls++
            options[name] = value
        }

        override fun getUserConfigBool(key: String): Boolean = userConfig[key] ?: false

        override fun setUserConfigBool(key: String, value: Boolean) {
            userConfig[key] = value
        }

        override fun syncDirectAuxTable(): Boolean {
            onBeforeSyncAux?.invoke()
            syncAuxCalls++
            return syncAuxReturn
        }

        fun effectiveOption(name: String): Boolean = options[name] ?: false

        fun resetCounters() {
            getOptionCalls = 0
            setOptionCalls = 0
            syncAuxCalls = 0
        }
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var uiState: MutableState<InputUIState>
    private lateinit var controller: ImeSessionController

    @Before fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        prefs = SettingsPreferences.getPrefsPublic(app)
        prefs.edit().clear().commit()
        uiState = mutableStateOf(InputUIState(currentSchemaId = "rime_ice"))
        val service = mock<XimeInputMethodService>()
        whenever(service.getSharedPreferences(any(), any())).thenReturn(prefs)
        doReturn(uiState).whenever(service).uiState
        controller = ImeSessionController(service)
    }

    @Test fun uninitializedEngineDoesNotPopulateCacheAndAppliesOnceReady() {
        val backend = FakeCandidateOptionsBackend(isInitialized = false)
        assertFalse(controller.applyCandidateOptions(InputScheme.PINYIN, persist = false, backend = backend))
        assertEquals(0, backend.getOptionCalls)
        assertEquals(0, backend.syncAuxCalls)

        backend.isInitialized = true
        assertTrue(controller.applyCandidateOptions(InputScheme.PINYIN, persist = false, backend = backend))
        assertEquals(true, backend.options["cyime_mixed_input"])
        assertEquals(true, backend.options["cyime_symbol_names"])
        assertEquals(1, backend.syncAuxCalls)
    }

    @Test fun sameSessionAndSchemaShortCircuitsUntilMarkedDirtyIncludingTypoCorrections() {
        val backend = FakeCandidateOptionsBackend()
        assertTrue(controller.applyCandidateOptions(InputScheme.PINYIN, persist = false, backend = backend))
        assertFalse(backend.effectiveOption("_cyime_digit_tap_off"))
        assertFalse(backend.effectiveOption("_cyime_digit_swap_off"))
        assertFalse(backend.effectiveOption("_cyime_digit_omission_off"))
        assertFalse(backend.effectiveOption("_cyime_pause_omission_off"))
        assertFalse(backend.effectiveOption("_cyime_pause_extra_off"))
        assertFalse(backend.effectiveOption("_cyime_pause_swap_off"))
        assertFalse(backend.effectiveOption("_cyime_merged_neighbor_off"))

        // Repeated key-path call with unchanged key tuple must hit cache without touching engine options.
        backend.resetCounters()
        assertFalse(controller.applyCandidateOptions(InputScheme.PINYIN, persist = false, backend = backend))
        assertEquals(0, backend.getOptionCalls)
        assertEquals(0, backend.setOptionCalls)
        assertEquals(0, backend.syncAuxCalls)

        // Modifying neighbor_correction without markCandidateOptionsDirty stays gated by cache;
        // calling markCandidateOptionsDirty invalidates cache and propagates all dependent flags.
        prefs.edit().putBoolean("neighbor_correction", false).commit()
        assertFalse(controller.applyCandidateOptions(InputScheme.PINYIN, persist = false, backend = backend))
        assertEquals(0, backend.setOptionCalls)

        controller.markCandidateOptionsDirty()
        assertTrue(controller.applyCandidateOptions(InputScheme.PINYIN, persist = false, backend = backend))
        assertEquals(true, backend.options["_cyime_digit_tap_off"])
        assertEquals(true, backend.options["_cyime_digit_swap_off"])
        assertEquals(true, backend.options["_cyime_pause_extra_off"])
        assertEquals(true, backend.options["_cyime_pause_swap_off"])
        assertEquals(true, backend.options["_cyime_merged_neighbor_off"])
        // Omission does not depend on neighbor_correction and remains enabled (off == false).
        assertFalse(backend.effectiveOption("_cyime_digit_omission_off"))
        assertFalse(backend.effectiveOption("_cyime_pause_omission_off"))

        // Re-enabling neighbor_correction while disabling transposition & omission updates each corresponding option.
        prefs.edit()
            .putBoolean("neighbor_correction", true)
            .putBoolean(SpellingPatches.Typo.TRANSPOSITION.key, false)
            .putBoolean(SpellingPatches.Typo.OMISSION.key, false)
            .commit()
        controller.markCandidateOptionsDirty()
        assertTrue(controller.applyCandidateOptions(InputScheme.PINYIN, persist = false, backend = backend))
        assertEquals(false, backend.options["_cyime_digit_tap_off"])
        assertEquals(true, backend.options["_cyime_digit_swap_off"])
        assertEquals(true, backend.options["_cyime_pause_swap_off"])
        assertEquals(false, backend.options["_cyime_pause_extra_off"])
        assertEquals(true, backend.options["_cyime_digit_omission_off"])
        assertEquals(true, backend.options["_cyime_pause_omission_off"])
    }

    @Test fun cacheInvalidatesOnSessionGenerationSchemeOrSchemaChangeAndUpdatesTraditionalRules() {
        prefs.edit().putBoolean(KeyboardInputPreferences.TRADITIONAL_OUTPUT_KEY, false).commit()
        val backend = FakeCandidateOptionsBackend(sessionGen = 10L, schemaId = "rime_ice")
        assertTrue(controller.applyCandidateOptions(InputScheme.PINYIN, persist = false, backend = backend))
        assertFalse(backend.learnAsSimplified)

        // 1. Session generation bump invalidates cache without explicit dirty mark.
        backend.resetCounters()
        backend.sessionGen = 11L
        controller.applyCandidateOptions(InputScheme.PINYIN, persist = false, backend = backend)
        assertEquals(1, backend.syncAuxCalls)

        // 2. Switching to Cangjie / Zhuyin invalidates cache and writes scheme-specific simplification flags.
        backend.schemaId = "cangjie5"
        assertTrue(controller.applyCandidateOptions(InputScheme.CANGJIE, persist = false, backend = backend))
        assertEquals(true, backend.options["simplification"])
        assertFalse(backend.learnAsSimplified)

        backend.schemaId = "cyime_zhuyin"
        assertTrue(controller.applyCandidateOptions(InputScheme.ZHUYIN, persist = false, backend = backend))
        assertEquals(true, backend.options["zh_tw"])
        assertEquals(true, backend.options["zhuyin_simplified"])

        // 3. Enabling traditional output sets learnAsSimplified only for simplified-lexicon Chinese schemes.
        prefs.edit().putBoolean(KeyboardInputPreferences.TRADITIONAL_OUTPUT_KEY, true).commit()
        controller.markCandidateOptionsDirty()
        backend.schemaId = "double_pinyin_flypy"
        assertTrue(controller.applyCandidateOptions(InputScheme.DOUBLE_PINYIN, persist = false, backend = backend))
        assertTrue(backend.learnAsSimplified)

        // English language profile never sets learnAsSimplified even if traditionalOutput pref is true.
        uiState.value = uiState.value.copy(currentSchemaId = "melt_eng")
        backend.schemaId = "melt_eng"
        controller.applyCandidateOptions(InputScheme.PINYIN, persist = false, backend = backend)
        assertFalse(backend.learnAsSimplified)
    }

    @Test fun persistBypassesShortCircuitAndConcurrentDirtyMarkDuringApplyIsNotLost() {
        val backend = FakeCandidateOptionsBackend()
        prefs.edit()
            .putBoolean(KeyboardInputPreferences.TRADITIONAL_OUTPUT_KEY, true)
            .putBoolean(KeyboardInputPreferences.CANDIDATE_EMOJI_KEY, true)
            .commit()
        assertTrue(controller.applyCandidateOptions(InputScheme.PINYIN, persist = false, backend = backend))
        assertTrue(backend.userConfig.isEmpty())

        // persist = true bypasses cache even when options already match, syncing only SETTING_SWITCHES to user.yaml
        // and resetting cyime_cylm_alternative to false if it was previously true in the engine.
        backend.options["cyime_cylm_alternative"] = true
        assertTrue(controller.applyCandidateOptions(InputScheme.PINYIN, persist = true, backend = backend))
        assertEquals(
            mapOf("var/option/traditionalization" to true, "var/option/emoji" to true),
            backend.userConfig,
        )
        assertEquals(false, backend.options["cyime_cylm_alternative"])

        // Simulate concurrent preference mutation + markCandidateOptionsDirty() midway through applyCandidateOptions.
        var injectedConcurrentChange = false
        backend.onBeforeSyncAux = {
            if (!injectedConcurrentChange) {
                injectedConcurrentChange = true
                prefs.edit().putBoolean(KeyboardInputPreferences.GREEK_LETTERS_KEY, true).commit()
                controller.markCandidateOptionsDirty()
            }
        }
        controller.markCandidateOptionsDirty()
        controller.applyCandidateOptions(InputScheme.PINYIN, persist = false, backend = backend)
        backend.onBeforeSyncAux = null

        // Because the completed run recorded the pre-mutation version snapshot, the next call must NOT short-circuit.
        assertFalse(backend.effectiveOption("cyime_greek_letters"))
        assertTrue(controller.applyCandidateOptions(InputScheme.PINYIN, persist = false, backend = backend))
        assertEquals(true, backend.options["cyime_greek_letters"])
    }

    @Test fun candidateOptionPrefKeysCoverAllWatchedSettingsAndServiceListenerUsesThem() {
        val expectedKeys = setOf(
            KeyboardInputPreferences.TRADITIONAL_OUTPUT_KEY,
            KeyboardInputPreferences.CANDIDATE_EMOJI_KEY,
            KeyboardInputPreferences.CANDIDATE_ALL_EMOJI_KEY,
            KeyboardInputPreferences.DATETIME_CANDIDATES_KEY,
            KeyboardInputPreferences.SYMBOL_NAMES_KEY,
            KeyboardInputPreferences.GREEK_LETTERS_KEY,
            KeyboardInputPreferences.CYLM_LONG_ALTERNATIVE_KEY,
            KeyboardInputPreferences.RARE_CHARACTERS_KEY,
            KeyboardInputPreferences.JAPANESE_KANJI_KEY,
            KeyboardInputPreferences.KOREAN_HANJA_KEY,
            KeyboardInputPreferences.CANTONESE_CHARACTERS_KEY,
            KeyboardInputPreferences.MIXED_INPUT_KEY,
            KeyboardInputPreferences.CHINESE_ENGLISH_CANDIDATES_KEY,
            KeyboardInputPreferences.DOUBLE_PINYIN_DIRECT_AUX_KEY,
            KeyboardInputPreferences.FULL_PINYIN_DIRECT_AUX_KEY,
            SpellingPatches.AUX_CODE_KEY,
            CustomAuxCodeManager.PREF_KEY,
            "neighbor_correction",
            SpellingPatches.Typo.TRANSPOSITION.key,
            SpellingPatches.Typo.EXTRA.key,
            SpellingPatches.Typo.OMISSION.key,
        )
        assertEquals(expectedKeys, CANDIDATE_OPTION_PREF_KEYS)

        val serviceSource = File("src/main/java/com/kingzcheung/xime/service/XimeInputMethodService.kt").readText()
        val listenerBlock = serviceSource.substring(
            serviceSource.indexOf("private fun registerSharedPrefsListener()"),
            serviceSource.indexOf("private fun ", serviceSource.indexOf("private fun registerSharedPrefsListener()") + 1),
        )
        assertTrue(listenerBlock.contains("in CANDIDATE_OPTION_PREF_KEYS ->"))
        assertTrue(listenerBlock.contains("sessionController.markCandidateOptionsDirty()"))
        assertTrue(listenerBlock.contains("sessionController.syncSchemaSwitchesInCommand()"))
    }

    @Test fun cylmAlternativeFalseIsSentWithoutPersist() {
        val backend = FakeCandidateOptionsBackend()
        backend.options["cyime_cylm_alternative"] = true
        prefs.edit().putBoolean(KeyboardInputPreferences.CYLM_LONG_ALTERNATIVE_KEY, false).commit()
        controller.markCandidateOptionsDirty()
        assertTrue(controller.applyCandidateOptions(InputScheme.PINYIN, persist = false, backend = backend))
        assertEquals(false, backend.options["cyime_cylm_alternative"])
    }
}
