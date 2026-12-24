package com.kingzcheung.xime.settings

import com.kingzcheung.xime.service.EnglishAutoCorrect
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupIntegrityAuditTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    @Test
    fun personalRejectedPairsAreIsolatedFromBaseSettingsExportAndRestore() {
        val raw = JSONObject().apply {
            put("ascii_mode", JSONObject().put("t", "b").put("v", false))
            put(
                EnglishAutoCorrect.REJECTED_PAIRS_PREF_KEY,
                JSONObject().put("t", "s").put("v", "teh\tthe\t2\ts1"),
            )
        }.toString()

        val withoutPersonal = JSONObject(BackupManager.stripDeviceState(raw, includePersonalKeys = false))
        assertFalse(withoutPersonal.has(EnglishAutoCorrect.REJECTED_PAIRS_PREF_KEY))
        assertTrue(withoutPersonal.has("ascii_mode"))

        val withPersonal = JSONObject(BackupManager.stripDeviceState(raw, includePersonalKeys = true))
        assertTrue(withPersonal.has(EnglishAutoCorrect.REJECTED_PAIRS_PREF_KEY))

        val restoredWithoutPersonal = JSONObject(
            BackupManager.prepareSettingsForRestore(
                incomingJson = raw,
                currentJson = null,
                includePersonalKeys = false,
                includeAppearanceMedia = true,
            ),
        )
        assertFalse(restoredWithoutPersonal.has(EnglishAutoCorrect.REJECTED_PAIRS_PREF_KEY))
    }

    @Test
    fun clipboardFavoritesAndImagesClassifyUnderClipboardAndTempFilesExcluded() {
        assertEquals(
            BackupManager.BackupCategory.CLIPBOARD,
            BackupManager.categoryOfArchiveEntry("${BackupManager.META_PREFIX}prefs/clipboard_favorites.json"),
        )
        assertEquals(
            BackupManager.BackupCategory.CLIPBOARD,
            BackupManager.categoryOfArchiveEntry("${BackupManager.META_PREFIX}files/clipboard_favorites/img_1.webp"),
        )
        val boardKeys = BackupManager.PARTIAL_PREFS["clipboard_board"].orEmpty()
        assertTrue("favorites_last_tab" in boardKeys)
        assertTrue("split_links_in_candidate_bar" in boardKeys)
        assertTrue("split_words_hint_shown_count" in boardKeys)

        val filesDir = tempDir.newFolder("temp-filter")
        val savedDir = File(filesDir, "studio_saved_skins").apply { mkdirs() }
        File(savedDir, "slot_a.zip").writeBytes(ByteArray(32))
        File(savedDir, "slot_a.zip.tmp").writeBytes(ByteArray(32))
        File(savedDir, "slot_a.zip.bak").writeBytes(ByteArray(32))
        val favDir = File(filesDir, "clipboard_favorites").apply { mkdirs() }
        File(favDir, "fav_1.webp").writeBytes(ByteArray(32))

        val withoutClip = BackupManager.localBackupFiles(
            filesDir,
            BackupManager.BackupOptions(includeSettings = true, includeAppearanceMedia = true, includeClipboard = false),
        ).map { it.first }
        assertTrue(withoutClip.any { it.endsWith("slot_a.zip") })
        assertFalse(withoutClip.any { it.endsWith(".tmp") || it.endsWith(".bak") })
        assertFalse(withoutClip.any { it.contains("clipboard_favorites/") })

        val withClip = BackupManager.localBackupFiles(
            filesDir,
            BackupManager.BackupOptions(includeSettings = true, includeAppearanceMedia = false, includeClipboard = true),
        ).map { it.first }
        assertTrue(withClip.any { it.endsWith("clipboard_favorites/fav_1.webp") })
    }

    @Test
    fun restoreSettingsWithoutMediaPreservesLocalMediaReferencesAndMergesStyle() {
        val currentStyle = KeyCustomStyleConfig(
            enabled = true,
            globalCornerRadiusDp = 6f,
            typography = StudioTypographyConfig(keyFontFile = "local_font.ttf"),
            skinImages = StudioSkinImagesConfig(unifiedKeyOverlayEnabled = true, unifiedKeyOverlayLightFile = "local_overlay.webp"),
            stickers = listOf(StudioStickerItem(id = "s1", imageFile = "local_sticker.webp")),
            lightSkins = mapOf("a" to KeySkinOverride(bgColorArgb = 0xFF111111.toInt(), imageFile = "local_a.webp")),
        )
        val incomingStyle = KeyCustomStyleConfig(
            enabled = true,
            globalCornerRadiusDp = 14f,
            typography = StudioTypographyConfig(keyFontFile = "remote_font.ttf", keyTextScale = 1.2f),
            skinImages = StudioSkinImagesConfig(unifiedKeyOverlayEnabled = true, unifiedKeyOverlayLightFile = "remote_overlay.webp"),
            stickers = listOf(StudioStickerItem(id = "s2", imageFile = "remote_sticker.webp")),
            lightSkins = mapOf("a" to KeySkinOverride(bgColorArgb = 0xFF222222.toInt(), imageFile = "remote_a.webp")),
        )

        val currentPrefs = JSONObject().apply {
            put(KeyCustomStyleStore.PREF_KEY, JSONObject().put("t", "s").put("v", KeyCustomStyleStore.encode(currentStyle)))
            put("custom_key_sound_packs_v2", JSONObject().put("t", "s").put("v", """{"activeId":"local"}"""))
            put("studio_active_saved_skin_slot_id", JSONObject().put("t", "s").put("v", "slot_local"))
        }.toString()
        val incomingPrefs = JSONObject().apply {
            put(KeyCustomStyleStore.PREF_KEY, JSONObject().put("t", "s").put("v", KeyCustomStyleStore.encode(incomingStyle)))
            put("custom_key_sound_packs_v2", JSONObject().put("t", "s").put("v", """{"activeId":"remote"}"""))
            put("studio_active_saved_skin_slot_id", JSONObject().put("t", "s").put("v", "slot_remote"))
            put("keyboard_theme", JSONObject().put("t", "s").put("v", "custom_image"))
        }.toString()

        val prepared = JSONObject(
            BackupManager.prepareSettingsForRestore(
                incomingJson = incomingPrefs,
                currentJson = currentPrefs,
                includePersonalKeys = false,
                includeAppearanceMedia = false,
            ),
        )
        assertFalse(prepared.has("custom_key_sound_packs_v2"))
        assertFalse(prepared.has("studio_active_saved_skin_slot_id"))
        assertFalse(prepared.has("keyboard_theme"))

        val mergedStyle = KeyCustomStyleStore.decode(prepared.getJSONObject(KeyCustomStyleStore.PREF_KEY).getString("v"))
        assertEquals(14f, mergedStyle.globalCornerRadiusDp)
        assertEquals(1.2f, mergedStyle.typography.keyTextScale)
        assertEquals("local_font.ttf", mergedStyle.typography.keyFontFile)
        assertEquals("local_overlay.webp", mergedStyle.skinImages.unifiedKeyOverlayLightFile)
        assertEquals("local_sticker.webp", mergedStyle.stickers.single().imageFile)
        assertEquals(0xFF222222.toInt(), mergedStyle.lightSkins["a"]?.bgColorArgb)
        assertEquals("local_a.webp", mergedStyle.lightSkins["a"]?.imageFile)
    }

    @Test
    fun inspectArchiveFailsFastOnCorruptZipAndBudgetEnforcesLimits() {
        val corrupt = tempDir.newFile("corrupt.zip")
        corrupt.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x01, 0x02))
        try {
            BackupManager.inspectArchive(corrupt)
            fail("Expected corrupt ZIP to throw")
        } catch (_: Throwable) {
            // expected
        }

        val budget = BackupManager.ArchiveBudget(maxEntries = 2, maxTotalBytes = 100L)
        budget.nextEntry()
        assertEquals(60L, budget.drain(ByteArrayInputStream(ByteArray(60)), maxEntryBytes = 80L))
        budget.nextEntry()
        try {
            budget.drain(ByteArrayInputStream(ByteArray(50)), maxEntryBytes = 80L)
            fail("Expected cumulative uncompressed budget overflow")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun skinPackageDisambiguatesSameNameFontsAndRejectsCorruptJsonOrTraversalBg() {
        val fontDirA = tempDir.newFolder("fontsA")
        val fontDirB = tempDir.newFolder("fontsB")
        val fA = File(fontDirA, "same.ttf").apply { writeBytes(ByteArray(256) { 1 }) }
        val fB = File(fontDirB, "same.ttf").apply { writeBytes(ByteArray(256) { 2 }) }

        val style = KeyCustomStyleConfig(
            enabled = true,
            typography = StudioTypographyConfig(keyFontFile = "a", candidateFontFile = "b"),
        )
        val bos = ByteArrayOutputStream()
        StudioSkinPackageManager.writePackageZip(
            output = bos,
            style = style,
            appearance = null,
            options = SkinExportOptions(
                skinName = "font-collision",
                includeStyle = true,
                includeAppearance = false,
                includeGeometry = false,
                includeFonts = true,
            ),
            resolveSkinFile = { null },
            resolveFontFile = { if (it == "a") fA else if (it == "b") fB else null },
        )
        val stage = tempDir.newFolder("stage-ok")
        val preview = StudioSkinPackageManager.inspectPackageZip(
            input = ByteArrayInputStream(bos.toByteArray()),
            stagingDir = stage,
            verifyImage = { true },
            verifyFont = { true },
        )
        assertEquals(2, preview.fontFiles.size)
        assertNotEquals(preview.style.typography.keyFontFile, preview.style.typography.candidateFontFile)

        // Corrupt style.json must fail strictly instead of decoding to EMPTY
        val badZip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zos ->
                zos.putNextEntry(ZipEntry("style.json"))
                zos.write("{not valid json".toByteArray())
                zos.closeEntry()
            }
        }.toByteArray()
        try {
            StudioSkinPackageManager.inspectPackageZip(
                input = ByteArrayInputStream(badZip),
                stagingDir = tempDir.newFolder("stage-bad-style"),
                verifyImage = { true },
                verifyFont = { true },
            )
            fail("Expected corrupt style.json to fail")
        } catch (_: IllegalArgumentException) {
            // expected
        }

        // Path traversal inside appearance.json customBgLightFile must fail
        val evilBgZip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zos ->
                zos.putNextEntry(ZipEntry("style.json"))
                zos.write("""{"enabled":true}""".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("appearance.json"))
                zos.write("""{"customBgLightFile":"../evil.png"}""".toByteArray())
                zos.closeEntry()
            }
        }.toByteArray()
        try {
            StudioSkinPackageManager.inspectPackageZip(
                input = ByteArrayInputStream(evilBgZip),
                stagingDir = tempDir.newFolder("stage-evil-bg"),
                verifyImage = { true },
                verifyFont = { true },
            )
            fail("Expected traversal customBgLightFile to fail")
        } catch (_: IllegalArgumentException) {
            // expected
        }

        // Path traversal inside appearance.json customBgSlideFiles / customBgSlidePlacements must fail
        val evilSlideZip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zos ->
                zos.putNextEntry(ZipEntry("style.json"))
                zos.write("""{"enabled":true}""".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("appearance.json"))
                zos.write("""{"customBgSlideFiles":["../evil.png"]}""".toByteArray())
                zos.closeEntry()
            }
        }.toByteArray()
        try {
            StudioSkinPackageManager.inspectPackageZip(
                input = ByteArrayInputStream(evilSlideZip),
                stagingDir = tempDir.newFolder("stage-evil-slide"),
                verifyImage = { true },
                verifyFont = { true },
            )
            fail("Expected traversal customBgSlideFiles to fail")
        } catch (_: IllegalArgumentException) {
            // expected
        }

        val evilSlidePlacementZip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zos ->
                zos.putNextEntry(ZipEntry("style.json"))
                zos.write("""{"enabled":true}""".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("appearance.json"))
                zos.write("""{"customBgSlidePlacements":{"../evil.png":"cover"}}""".toByteArray())
                zos.closeEntry()
            }
        }.toByteArray()
        try {
            StudioSkinPackageManager.inspectPackageZip(
                input = ByteArrayInputStream(evilSlidePlacementZip),
                stagingDir = tempDir.newFolder("stage-evil-slide-placement"),
                verifyImage = { true },
                verifyFont = { true },
            )
            fail("Expected traversal customBgSlidePlacements to fail")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun soundManagerRejectsPathTraversalAndEnforcesExportImportBudget() {
        assertNull(CustomKeySoundManager.sanitizeAudioLeafName("../secret.wav"))
        assertNull(CustomKeySoundManager.sanitizeAudioLeafName("sub/a.wav"))
        assertNull(CustomKeySoundManager.sanitizeAudioLeafName(".hidden.wav"))
        assertEquals("click.wav", CustomKeySoundManager.sanitizeAudioLeafName("click.wav"))

        // Exceeding MAX_PACK_ENTRIES must throw cleanly
        val hugeZip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zos ->
                for (i in 0..CustomKeySoundManager.MAX_PACK_ENTRIES) {
                    zos.putNextEntry(ZipEntry("audio/k_$i.wav"))
                    zos.write(byteArrayOf(1, 2, 3, 4))
                    zos.closeEntry()
                }
            }
        }.toByteArray()
        try {
            CustomKeySoundManager.readZipPackageContents(hugeZip)
            fail("Expected entry count overflow to fail")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun legacyTempJunkFilesAreDrainedAndMediaOrPersonalOnlyRestoresSelectiveSettingsKeys() {
        assertTrue(BackupManager.isRimePersonalFile(EnglishWordMemory.FILE_NAME))
        assertTrue("custom_key_sound_packs_v2" in BackupManager.APPEARANCE_MEDIA_REF_KEYS)

        // 旧备份包残留 files/studio_skins/.tmp_abc.png 不得导致整包恢复失败
        val filesDir = tempDir.newFolder("legacy-junk-restore")
        val settingsJson = """{"keyboard_theme":{"t":"s","v":"custom_image"},"custom_theme_image_src":{"t":"s","v":"bg.jpg"},"custom_key_sound_packs_v2":{"t":"s","v":"[{\"id\":\"p1\"}]"},"english_auto_correct_rejected_pairs":{"t":"s","v":"teh=the"},"sound_enabled":{"t":"b","v":false}}"""
        val zipBytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zos ->
                zos.putNextEntry(ZipEntry(BackupManager.META_PREFIX + "settings.json"))
                zos.write(settingsJson.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry(BackupManager.META_PREFIX + "files/studio_skins/.tmp_leftover.png"))
                zos.write(byteArrayOf(1, 2, 3, 4))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry(BackupManager.META_PREFIX + "files/studio_skins/real.png"))
                zos.write(byteArrayOf(5, 6, 7, 8))
                zos.closeEntry()
            }
        }.toByteArray()

        val restoredPrefs = linkedMapOf<String, ByteArray>()
        val store = object : BackupPreferenceStore {
            override fun validate(json: ByteArray) {}
            override fun snapshot(name: String): ByteArray = "{}".toByteArray()
            override fun restore(name: String, json: ByteArray, replace: Boolean) {
                restoredPrefs[name] = json
            }
        }
        val mediaOnly = BackupManager.BackupOptions(
            includeSettings = false,
            includeAppearanceMedia = true,
            includeCellDictionaries = false,
            includePersonal = false,
            includeClipboard = false,
        )
        val res = BackupRestoreTransaction.restore(filesDir, store, zipBytes, mediaOnly)
        assertTrue("Legacy temp junk should be skipped, err=${res.exceptionOrNull()}", res.isSuccess)
        assertTrue(File(filesDir, "studio_skins/real.png").isFile)
        assertFalse(File(filesDir, "studio_skins/.tmp_leftover.png").exists())
        assertTrue("Media-only restore must still stage settings.json for media ref keys", "kime_settings" in restoredPrefs)

        val mediaPrepared = BackupManager.prepareSettingsForRestore(
            incomingJson = settingsJson,
            currentJson = """{"sound_enabled":{"t":"b","v":true}}""",
            includePersonalKeys = false,
            includeAppearanceMedia = true,
            includeSettings = false,
        )
        val mediaObj = org.json.JSONObject(mediaPrepared)
        assertTrue(mediaObj.has("custom_key_sound_packs_v2"))
        assertTrue(mediaObj.has("custom_theme_image_src"))
        assertTrue(mediaObj.has("keyboard_theme"))
        assertFalse("Media-only must not overwrite unrelated base settings", mediaObj.has("sound_enabled"))
        assertFalse("Media-only must not import personal rejected pairs", mediaObj.has("english_auto_correct_rejected_pairs"))

        val personalPrepared = BackupManager.prepareSettingsForRestore(
            incomingJson = settingsJson,
            currentJson = """{"sound_enabled":{"t":"b","v":true}}""",
            includePersonalKeys = true,
            includeAppearanceMedia = false,
            includeSettings = false,
        )
        val personalObj = org.json.JSONObject(personalPrepared)
        assertTrue(personalObj.has("english_auto_correct_rejected_pairs"))
        assertFalse(personalObj.has("sound_enabled"))
        assertFalse(personalObj.has("custom_key_sound_packs_v2"))
    }
}
