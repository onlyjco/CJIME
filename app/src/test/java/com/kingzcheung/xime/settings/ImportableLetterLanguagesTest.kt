package com.kingzcheung.xime.settings

import com.kingzcheung.xime.service.WORD_APOSTROPHE
import com.kingzcheung.xime.service.WORD_HYPHEN
import com.kingzcheung.xime.service.markJoinsWord
import com.kingzcheung.xime.ui.settings.languageRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportableLetterLanguagesTest {
    @Test
    fun allEightMinorityLanguagesAreImportableAndNotRetired() {
        assertEquals(8, LetterLanguage.entries.size)
        for (lang in LetterLanguage.entries) {
            assertFalse("${lang.schemaId} must not be retired", lang.schemaId in CyimeInputDefaults.retiredForeignSchemas)
            val profile = InputProfiles.builtin(lang.schemaId)
            assertEquals(lang.language, profile.language)
            assertEquals(InputScheme.DIRECT, profile.scheme)
            assertTrue(lang.language.typesLettersDirectly)
            assertTrue(lang.language in InputLanguage.supported)
        }
        assertTrue(InputLanguage.CANTONESE in InputLanguage.supported)
        assertEquals(listOf(LetterLayouts.AZERTY_FRENCH), LetterLayouts.sectionChoices(InputLanguage.FRENCH))
    }

    @Test
    fun languageRowsHideUnimportedMinorityLanguagesAndRevealImportedOnes() {
        val baseEnabled = setOf(InputLanguage.CHINESE, InputLanguage.ENGLISH)
        val withoutImported = languageRows(listOf("zh", "en"), baseEnabled, installedSchemas = setOf("rime_ice"))
        assertEquals(listOf("zh", "en", "yue"), withoutImported)

        val withSpanishAndKorean = languageRows(
            listOf("zh", "en", "es"),
            baseEnabled + InputLanguage.SPANISH,
            installedSchemas = setOf("rime_ice", "spanish", "korean"),
        )
        assertEquals(listOf("zh", "en", "es", "yue", "ko"), withSpanishAndKorean)

        val withJapanese = languageRows(
            listOf("zh", "en"),
            baseEnabled,
            installedSchemas = setOf("rime_ice", JapaneseSchemas.ROMAJI_ID),
        )
        assertEquals(listOf("zh", "en", "yue", "ja"), withJapanese)
    }

    @Test
    fun japaneseRomajiSchemaIsImportableAndNotRetired() {
        assertFalse(JapaneseSchemas.ROMAJI_ID in CyimeInputDefaults.retiredForeignSchemas)
        val profile = InputProfiles.builtin(JapaneseSchemas.ROMAJI_ID)
        assertEquals(InputLanguage.JAPANESE, profile.language)
        assertEquals(InputScheme.ROMAJI, profile.scheme)
        assertTrue(profile.capabilities.japaneseConversion)
        assertTrue(profile.capabilities.kanaCase)
    }

    @Test
    fun keyCaseAndWordJoinMarksMatchMinorityLanguages() {
        assertEquals("ㄲ", keyLabelWithCase("ㄱ", isShifted = true))
        assertEquals("Ñ", keyLabelWithCase("ñ", isShifted = true))
        assertEquals("ß", keyLabelWithCase("ß", isShifted = true))
        assertEquals("Й", keyLabelWithCase("й", isShifted = true))

        assertTrue(markJoinsWord(WORD_APOSTROPHE, InputLanguage.FRENCH, "l"))
        assertFalse(markJoinsWord(WORD_APOSTROPHE, InputLanguage.RUSSIAN, "еще"))
        assertTrue(markJoinsWord(WORD_HYPHEN, InputLanguage.MALAY, "kanak"))
        assertFalse(markJoinsWord(WORD_HYPHEN, InputLanguage.ENGLISH, "well"))
    }
}
