package com.kingzcheung.xime.settings

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RimeExportSafetyTest {

    @Test
    fun configOnlyExcludesAllPersonalUserDbAndLearningFiles() {
        val blocked = listOf(
            "rime_ice.userdb/CURRENT",
            "rime_ice.userdb/MANIFEST-000001",
            "rime_ice.userdb/000002.ldb",
            "rime_ice.userdb/LOCK",
            "rime_ice.userdb/LOG",
            "t9_digit.userdb/000003.log",
            "custom_phrase.txt",
            "custom_phrase_extra.txt",
            "rime_ice.userdb.txt",
            "cyime_zh_word_freq.txt",
            "cyime_zh_demoted.txt",
            "cyime_pins.txt",
            "cylm_learned.tsv",
            "user_my_words.dict.yaml",
            "azookey/memory/learning.dat",
            "azookey/dictionary/main.bin",
            "build/rime_ice.prism.bin",
        )
        blocked.forEach { path ->
            assertFalse("CONFIG_ONLY must exclude $path", RimeExportManager.shouldInclude(path, ExportMode.CONFIG_ONLY))
        }
    }

    @Test
    fun configOnlyIncludesConfigsSchemasAndResources() {
        val allowed = listOf(
            "default.custom.yaml",
            "xime.custom.yaml",
            "rime_ice.schema.yaml",
            "custom_pinyin_1.schema.yaml",
            "opencc/t2s.json",
            "opencc/TSCharacters.ocd2",
            "themes/bg.jpg",
            "fonts/custom.ttf",
            "lua/my_filter.lua",
            "rime.lua",
        )
        allowed.forEach { path ->
            assertTrue("CONFIG_ONLY must include $path", RimeExportManager.shouldInclude(path, ExportMode.CONFIG_ONLY))
        }
    }

    @Test
    fun fullBackupIncludesUserDbDataButNeverLockOrLog() {
        assertTrue(RimeExportManager.shouldInclude("rime_ice.userdb/CURRENT", ExportMode.FULL_BACKUP))
        assertTrue(RimeExportManager.shouldInclude("rime_ice.userdb/000002.ldb", ExportMode.FULL_BACKUP))
        assertTrue(RimeExportManager.shouldInclude("custom_phrase.txt", ExportMode.FULL_BACKUP))
        assertFalse(RimeExportManager.shouldInclude("rime_ice.userdb/LOCK", ExportMode.FULL_BACKUP))
        assertFalse(RimeExportManager.shouldInclude("rime_ice.userdb/LOG", ExportMode.FULL_BACKUP))
        assertFalse(RimeExportManager.shouldInclude("rime_ice.userdb/LOG.old", ExportMode.FULL_BACKUP))
    }

    @Test
    fun stripDeviceStateRemovesTransientAndScreenScopedKeysOnly() {
        val input = JSONObject()
            .put("keyboard_height_dp", JSONObject().put("t", "i").put("v", 260))
            .put("stt_pill_resume", JSONObject().put("t", "b").put("v", true))
            .put("stt_music_muted_by_voice", JSONObject().put("t", "b").put("v", true))
            .put("stt_music_volume_before_voice", JSONObject().put("t", "i").put("v", 8))
            .put("stt_pill_resume_persisted_armed", JSONObject().put("t", "b").put("v", true))
            .put("incognito_initialized_install", JSONObject().put("t", "b").put("v", true))
            .put("keyboard_bottom_diagnostic", JSONObject().put("t", "s").put("v", "diag"))
            .put("keyboard_bottom_lowering_limit_dp", JSONObject().put("t", "i").put("v", 12))
            .put("orientation_screen_primary", JSONObject().put("t", "i").put("v", 411))
            .put("fixed_geometry_screen", JSONObject().put("t", "i").put("v", 411))
            .put("keyboard_height_screen_landscape", JSONObject().put("t", "i").put("v", 880))
            .toString()

        val stripped = JSONObject(BackupManager.stripDeviceState(input))
        assertTrue(stripped.has("keyboard_height_dp"))
        assertTrue(stripped.has("stt_pill_resume"))
        listOf(
            "stt_music_muted_by_voice",
            "stt_music_volume_before_voice",
            "stt_pill_resume_persisted_armed",
            "incognito_initialized_install",
            "keyboard_bottom_diagnostic",
            "keyboard_bottom_lowering_limit_dp",
            "orientation_screen_primary",
            "fixed_geometry_screen",
            "keyboard_height_screen_landscape",
        ).forEach { key ->
            assertFalse("Device/transient key $key should be stripped", stripped.has(key))
        }
    }
}
