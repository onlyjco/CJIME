package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupSelectiveOptionsTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    @Test
    fun selectiveExportExcludesLargeMediaAndCellsWhenUnchecked() {
        val filesDir = tempDir.root
        val rimeDir = File(filesDir, "rime").apply { mkdirs() }
        File(rimeDir, "default.custom.yaml").writeText("patch: {}")
        File(rimeDir, "themes").apply { mkdirs() }.let { File(it, "bg.png").writeBytes(ByteArray(4096)) }
        File(rimeDir, EnglishWordMemory.FILE_NAME).writeText("CyIME\n")
        File(rimeDir, EnglishCandidatePins.FILE_NAME).writeText("he\thello\t1\n")
        File(filesDir, "studio_fonts").apply { mkdirs() }.let { File(it, "custom.ttf").writeBytes(ByteArray(8192)) }
        File(filesDir, "studio_skins").apply { mkdirs() }.let { File(it, "skin.png").writeBytes(ByteArray(2048)) }
        File(filesDir, BackupManager.CELLS_DIR).apply { mkdirs() }.let { File(it, "cell_game.dict.yaml").writeBytes(ByteArray(1024)) }

        val sizes = BackupManager.estimateLocalSizes(filesDir)
        assertTrue(sizes.appearanceMediaBytes >= 4096L + 8192L + 2048L)
        assertEquals(1024L, sizes.cellDictionariesBytes)
        assertTrue(sizes.personalBytes > 0L)

        // Exclude media + cells + personal -> tiny settings-only list
        val slim = BackupManager.localBackupFiles(
            filesDir,
            BackupManager.BackupOptions(
                includeSettings = true,
                includeAppearanceMedia = false,
                includeCellDictionaries = false,
                includePersonal = false,
            ),
        ).map { it.first }
        assertTrue("default.custom.yaml" in slim)
        assertFalse(slim.any { it.contains("studio_fonts") || it.contains("studio_skins") || it.contains("themes/") })
        assertFalse(slim.any { it.contains("cells/") })
        assertFalse(slim.any { it.contains(EnglishWordMemory.FILE_NAME) || it.contains(EnglishCandidatePins.FILE_NAME) })

        // Include personal -> both English memory and pins are included
        val withPersonal = BackupManager.localBackupFiles(
            filesDir,
            BackupManager.BackupOptions(
                includeSettings = true,
                includeAppearanceMedia = false,
                includeCellDictionaries = false,
                includePersonal = true,
            ),
        ).map { it.first }
        assertTrue(EnglishWordMemory.FILE_NAME in withPersonal)
        assertTrue(EnglishCandidatePins.FILE_NAME in withPersonal)
    }

    @Test
    fun selectiveImportSkipsUncheckedCategories() {
        val archive = File(tempDir.root, "sample.zip")
        ZipOutputStream(archive.outputStream()).use { zos ->
            fun put(name: String, data: ByteArray) {
                zos.putNextEntry(ZipEntry(name)); zos.write(data); zos.closeEntry()
            }
            put(BackupManager.META_PREFIX + "settings.json", """{"foo":{"t":"s","v":"bar"}}""".toByteArray())
            put(BackupManager.META_PREFIX + "files/studio_fonts/big.ttf", ByteArray(2048) { 7 })
            put(BackupManager.META_PREFIX + "cells/cell_demo.dict.yaml", "demo".toByteArray())
            put(EnglishWordMemory.FILE_NAME, "CyIME\n".toByteArray())
        }
        val preview = BackupManager.inspectArchive(archive)
        assertTrue(preview.hasSettings)
        assertTrue(preview.hasAppearanceMedia)
        assertEquals(2048L, preview.appearanceMediaBytes)
        assertTrue(preview.hasCellDictionaries)
        assertTrue(preview.hasPersonal)
        assertFalse(preview.hasClipboard)

        val targetDir = tempDir.newFolder("restore-target")
        val restoredPrefs = mutableMapOf<String, ByteArray>()
        val store = object : BackupPreferenceStore {
            override fun validate(json: ByteArray) { BackupManager.parsePrefs(json) }
            override fun snapshot(name: String) = "{}".toByteArray()
            override fun restore(name: String, json: ByteArray, replace: Boolean) { restoredPrefs[name] = json }
        }
        val result = BackupRestoreTransaction.restore(
            filesDir = targetDir,
            preferences = store,
            archiveFile = archive,
            options = BackupManager.BackupOptions(
                includeSettings = true,
                includeAppearanceMedia = false,
                includeCellDictionaries = false,
                includePersonal = true,
            ),
        )
        assertTrue(result.isSuccess)
        assertTrue("kime_settings" in restoredPrefs)
        assertTrue(File(targetDir, "rime/${EnglishWordMemory.FILE_NAME}").isFile)
        assertFalse(File(targetDir, "studio_fonts/big.ttf").exists())
        assertFalse(File(targetDir, "${BackupManager.CELLS_DIR}/cell_demo.dict.yaml").exists())
    }

    @Test
    fun customAuxCodeFilesAndVoicePadPrefsAreBackedUpAndFiltered() {
        val filesDir = tempDir.newFolder("aux-and-voice")
        val rimeDir = File(filesDir, "rime").apply { mkdirs() }
        val auxSchema = "${SpellingPatches.AUX_SCHEMA_PREFIX}custom_abcd1234.schema.yaml"
        val auxDict = "${SpellingPatches.AUX_SCHEMA_PREFIX}custom_abcd1234.dict.yaml"
        File(rimeDir, auxSchema).writeText("schema: {}")
        File(rimeDir, auxDict).writeText("好\tnz\n")

        val backedUp = BackupManager.localBackupFiles(
            filesDir,
            BackupManager.BackupOptions(
                includeSettings = true,
                includeAppearanceMedia = false,
                includeCellDictionaries = false,
                includePersonal = false,
            ),
        ).map { it.first }
        assertTrue(auxSchema in backedUp)
        assertTrue(auxDict in backedUp)

        assertTrue(FloatingVoicePadPreferences.PREFS_NAME in BackupManager.SETTINGS_PREFS)
        assertEquals(
            BackupManager.BackupCategory.PERSONAL,
            BackupManager.categoryOfArchiveEntry("${BackupManager.META_PREFIX}prefs/recent_usage.json"),
        )

        val incomingVoiceJson = """
            {
              "floating_voice_pad_style": {"t":"s","v":"orb"},
              "floating_voice_orb_skin_image": {"t":"s","v":"orb_bg.webp"},
              "floating_voice_bar_card_img": {"t":"s","v":"bar_bg.webp"},
              "floating_voice_orb_hide_outline": {"t":"b","v":true}
            }
        """.trimIndent()
        val settingsOnly = BackupManager.prepareFloatingVoicePadPrefsForRestore(
            incomingJson = incomingVoiceJson,
            includeSettings = true,
            includeAppearanceMedia = false,
        )
        assertTrue("floating_voice_pad_style" in settingsOnly)
        assertTrue("floating_voice_orb_hide_outline" in settingsOnly)
        assertFalse("floating_voice_orb_skin_image" in settingsOnly)
        assertFalse("floating_voice_bar_card_img" in settingsOnly)

        val mediaOnly = BackupManager.prepareFloatingVoicePadPrefsForRestore(
            incomingJson = incomingVoiceJson,
            includeSettings = false,
            includeAppearanceMedia = true,
        )
        assertTrue("floating_voice_orb_skin_image" in mediaOnly)
        assertTrue("floating_voice_bar_card_img" in mediaOnly)
        assertFalse("floating_voice_pad_style" in mediaOnly)
    }

    @Test
    fun skinPackageRoundTripsVoicePadSkinAndImages() {
        val srcDir = tempDir.newFolder("voice-skin-src")
        val orbImg = File(srcDir, "orb_cat.png").apply { writeBytes(ByteArray(256) { 1 }) }
        val barImg = File(srcDir, "bar_bg.png").apply { writeBytes(ByteArray(256) { 2 }) }
        val voiceSkin = VoicePadSkinPackage(
            barCardSkin = VoicePadSlotSkin(
                bgArgb = 0xFF112233.toInt(),
                fgArgb = 0xFFFFFFFF.toInt(),
                imageFile = barImg.name,
                imageCrop = StudioImageCropTransform(1.2f, 0.1f, -0.1f),
                imageAlpha = 0.85f,
            ),
            barCornerRadiusDp = 18f,
            barKeyCornerRadiusDp = 12f,
            orbSkin = VoicePadSlotSkin(
                bgArgb = 0xFF223344.toInt(),
                imageFile = orbImg.name,
                imageAlpha = 0.9f,
            ),
            orbHideOutline = true,
        )
        val zipFile = File(tempDir.root, "voice-skin-pkg.zip")
        zipFile.outputStream().use { out ->
            val stats = StudioSkinPackageManager.writePackageZip(
                output = out,
                style = KeyCustomStyleConfig.EMPTY,
                appearance = null,
                options = SkinExportOptions(
                    skinName = "语音测试皮肤",
                    includeStyle = true,
                    includeAppearance = false,
                    includeGeometry = false,
                    includeFonts = false,
                ),
                resolveSkinFile = { name -> File(srcDir, name).takeIf { it.isFile } },
                resolveFontFile = { null },
                voicePadSkin = voiceSkin,
            )
            assertEquals(2, stats.imageCount)
        }
        val stageDir = tempDir.newFolder("voice-skin-stage")
        val preview = zipFile.inputStream().use { input ->
            StudioSkinPackageManager.inspectPackageZip(
                input = input,
                stagingDir = stageDir,
                verifyImage = { true },
                verifyFont = { true },
            )
        }
        assertTrue(preview.hasVoicePadSkin)
        assertTrue(preview.hasStyle)
        val parsed = preview.voicePadSkin!!
        assertEquals(0xFF112233.toInt(), parsed.barCardSkin.bgArgb)
        assertEquals(barImg.name, parsed.barCardSkin.imageFile)
        assertEquals(orbImg.name, parsed.orbSkin.imageFile)
        assertEquals(18f, parsed.barCornerRadiusDp)
        assertEquals(12f, parsed.barKeyCornerRadiusDp)
        assertEquals(true, parsed.orbHideOutline)
        assertTrue(barImg.name in preview.imageFiles)
        assertTrue(orbImg.name in preview.imageFiles)
    }
}
