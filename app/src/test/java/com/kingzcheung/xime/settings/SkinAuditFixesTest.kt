package com.kingzcheung.xime.settings

import com.kingzcheung.xime.ui.settings.SettingsRoutes
import com.kingzcheung.xime.ui.settings.SettingsZone
import com.kingzcheung.xime.ui.settings.searchSettings
import com.kingzcheung.xime.ui.theme.VisualStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class SkinAuditFixesTest {
    @Test fun textOnlySingleKeySkinDoesNotCountAsExplicitBgOverride() {
        val textOnly = KeyCustomStyleConfig(
            enabled = true,
            lightSkins = mapOf("a" to KeySkinOverride(textColorArgb = 0xFFFF0000.toInt())),
        )
        assertFalse(textOnly.hasExplicitBgOverride("a", isDark = false))

        val withBg = KeyCustomStyleConfig(
            enabled = true,
            lightSkins = mapOf("a" to KeySkinOverride(bgColorArgb = 0xFF112233.toInt())),
        )
        assertTrue(withBg.hasExplicitBgOverride("a", isDark = false))

        val transparent = KeyCustomStyleConfig(enabled = true, transparentKeys = true)
        assertTrue(transparent.hasExplicitBgOverride("a", isDark = false))
    }

    @Test fun atomicReplaceFileReplacesTargetCleanlyAndLeavesNoTempFile() {
        val dir = createTempDirectory("cjime_atomic_slot").toFile()
        try {
            val target = File(dir, "slot_1.zip").apply { writeText("old-content") }
            val tmp = File(dir, "slot_1.zip.tmp").apply { writeText("new-content-verified") }
            StudioSkinPackageManager.atomicReplaceFile(tmp, target)
            assertEquals("new-content-verified", target.readText())
            assertFalse(tmp.exists())
            assertFalse(File(dir, "slot_1.zip.bak").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun offeredVisualStylesExcludeLegacyGlassAndFrost() {
        val ids = VisualStyle.offered.map { it.id }
        assertTrue("original" in ids)
        assertTrue("neon" in ids)
        assertFalse("facet" in ids)
        assertFalse("glass" in ids)
        assertFalse("frost" in ids)
        // 旧配置使用已下线的 facet 时安全回落到默认样式
        assertEquals(VisualStyle.ORIGINAL, VisualStyle.fromId("facet"))
    }

    @Test fun searchFindsHiddenSymbolKeyAndShiftRoutesCorrectly() {
        val symResults = searchSettings("隐藏符号键")
        assertTrue(symResults.any { it.anchor == "隐藏「!@# 符号」键" })

        val shiftSplit = searchSettings("Shift 键分词").first()
        assertEquals(SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "function"), shiftSplit.target)

        val shiftCaps = searchSettings("点一下 Shift 锁定大写").first()
        assertEquals(SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "function"), shiftCaps.target)

        val overlayResults = searchSettings("整图覆盖按键皮肤")
        assertTrue(overlayResults.any { it.anchor == "整图覆盖按键皮肤" })

        assertTrue(searchSettings("卸载皮肤").any { it.anchor == "本地皮肤保存位" })
        assertTrue(searchSettings("还原默认外观").any { it.anchor == "本地皮肤保存位" })
    }

    @Test fun resetSkinAppearanceFieldsClearsLookAndPreservesHabits() {
        val full = KeyCustomStyleConfig(
            enabled = true,
            globalCornerRadiusDp = 12f,
            rowHeightWeights = mapOf(KeyCustomStyleConfig.ROW_0 to 1.2f),
            geometry = mapOf("a" to KeyGeometryOverride(widthScale = 1.1f)),
            lightSkins = mapOf("a" to KeySkinOverride(bgColorArgb = 0xFF112233.toInt())),
            darkSkins = mapOf("a" to KeySkinOverride(bgColorArgb = 0xFF445566.toInt())),
            lightPalette = StudioPaletteOverride(keyboardBgArgb = 0xFFFFFFFF.toInt()),
            darkPalette = StudioPaletteOverride(keyboardBgArgb = 0xFF000000.toInt()),
            typography = StudioTypographyConfig(globalFontFile = "custom.ttf"),
            skinImages = StudioSkinImagesConfig(unifiedKeyOverlayEnabled = true),
            stickers = listOf(StudioStickerItem(id = "s1", imageFile = "st.png")),
            transparentKeys = true,
            keyShadowEnabled = false,
            shareLightDarkSkin = true,
            sharedSkinBaseDark = true,
            dockedPreedit = StudioPreeditStyleConfig(fontFile = "p.ttf"),
            floatingPreedit = StudioPreeditStyleConfig(fontFile = "fp.ttf"),
            hiddenKeys = setOf("comma"),
            customSpaceLabel = "空格自定义",
            customEnglishSpaceLabel = "EN",
            showSpaceIcon = false,
            customDeleteLabel = "删",
            showDeleteIcon = false,
            customSymbolLabel = "符",
            customNumberLabel = "数",
            upCornerAlign = "center",
            downCornerAlign = "end",
            upCornerVisibility = mapOf("q" to false, "t9:2" to true),
            downCornerVisibility = mapOf("comma" to false),
            row2LeftGapMode = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW,
            row2RightGapMode = KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR,
            scopedRow2Gaps = mapOf(KeyCustomStyleConfig.SCOPE_FOURTEEN to Row2GapOverride(left = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW)),
            geometryScope = KeyCustomStyleConfig.SCOPE_NUMBER,
        )
        val resetWithHabits = StudioSkinPackageManager.resetSkinAppearanceFields(full)
        assertTrue(resetWithHabits.enabled)
        assertEquals(null, resetWithHabits.globalCornerRadiusDp)
        assertTrue(resetWithHabits.lightSkins.isEmpty() && resetWithHabits.darkSkins.isEmpty())
        assertEquals(StudioPaletteOverride(), resetWithHabits.lightPalette)
        assertEquals(StudioPaletteOverride(), resetWithHabits.darkPalette)
        assertEquals(StudioTypographyConfig.EMPTY, resetWithHabits.typography)
        assertEquals(StudioSkinImagesConfig.EMPTY, resetWithHabits.skinImages)
        assertTrue(resetWithHabits.stickers.isEmpty())
        assertFalse(resetWithHabits.transparentKeys)
        assertEquals(null, resetWithHabits.keyShadowEnabled)
        assertFalse(resetWithHabits.shareLightDarkSkin)
        assertFalse(resetWithHabits.sharedSkinBaseDark)
        assertEquals(StudioPreeditStyleConfig.EMPTY, resetWithHabits.dockedPreedit)
        assertEquals(StudioPreeditStyleConfig.EMPTY, resetWithHabits.floatingPreedit)
        assertEquals(null, resetWithHabits.geometryScope)
        assertEquals(full.rowHeightWeights, resetWithHabits.rowHeightWeights)
        assertEquals(full.geometry, resetWithHabits.geometry)
        assertEquals(full.hiddenKeys, resetWithHabits.hiddenKeys)
        assertEquals(full.customSpaceLabel, resetWithHabits.customSpaceLabel)
        assertEquals(full.customEnglishSpaceLabel, resetWithHabits.customEnglishSpaceLabel)
        assertEquals(full.showSpaceIcon, resetWithHabits.showSpaceIcon)
        assertEquals(full.customDeleteLabel, resetWithHabits.customDeleteLabel)
        assertEquals(full.showDeleteIcon, resetWithHabits.showDeleteIcon)
        assertEquals(full.customSymbolLabel, resetWithHabits.customSymbolLabel)
        assertEquals(full.customNumberLabel, resetWithHabits.customNumberLabel)
        assertEquals(full.upCornerAlign, resetWithHabits.upCornerAlign)
        assertEquals(full.downCornerAlign, resetWithHabits.downCornerAlign)
        assertEquals(full.upCornerVisibility, resetWithHabits.upCornerVisibility)
        assertEquals(full.downCornerVisibility, resetWithHabits.downCornerVisibility)
        assertEquals(full.row2LeftGapMode, resetWithHabits.row2LeftGapMode)
        assertEquals(full.row2RightGapMode, resetWithHabits.row2RightGapMode)
        assertEquals(full.scopedRow2Gaps, resetWithHabits.scopedRow2Gaps)

        val lookOnly = KeyCustomStyleConfig(
            enabled = true,
            lightSkins = mapOf("a" to KeySkinOverride(bgColorArgb = 0xFF112233.toInt())),
            transparentKeys = true,
            keyShadowEnabled = false,
        )
        val resetEmpty = StudioSkinPackageManager.resetSkinAppearanceFields(lookOnly)
        assertFalse(resetEmpty.enabled)
        assertFalse(resetEmpty.hasAnyOverride)
    }

    @Test fun mergeRow2GapSettingsPreservesOtherScopesOnIncrementalGeometryImport() {
        val current = KeyCustomStyleConfig(
            enabled = true,
            row2LeftGapMode = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW,
            scopedRow2Gaps = mapOf(
                KeyCustomStyleConfig.SCOPE_FOURTEEN to Row2GapOverride(left = KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR),
                KeyCustomStyleConfig.SCOPE_CUSTOM to Row2GapOverride(right = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW),
            ),
        )
        val incomingCustomOnly = KeyCustomStyleConfig(
            enabled = true,
            scopedRow2Gaps = mapOf(
                KeyCustomStyleConfig.SCOPE_CUSTOM to Row2GapOverride(left = KeyCustomStyleConfig.ROW2_GAP_KEEP),
            ),
        )
        val (left, right, scoped) = StudioSkinPackageManager.mergeRow2GapSettings(
            current = current,
            incoming = incomingCustomOnly,
            replaceAll = false,
        )
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW, left)
        assertEquals(null, right)
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR, scoped[KeyCustomStyleConfig.SCOPE_FOURTEEN]?.left)
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_KEEP, scoped[KeyCustomStyleConfig.SCOPE_CUSTOM]?.left)
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW, scoped[KeyCustomStyleConfig.SCOPE_CUSTOM]?.right)
    }

    @Test fun skinPackageAppearanceRoundTripsSlidesAndPreservesLegacyNull() {
        val withSlides = SkinPackageAppearance(
            customBgLightFile = "main.jpg",
            customBgSlideFiles = listOf("s1.jpg", "s2.jpg"),
            customBgSlidePlacements = mapOf("s1.jpg" to "fit_height,1.2,0.3,0.4"),
        )
        val parsedWithSlides = SkinPackageAppearance.fromJson(withSlides.toJson())!!
        assertEquals(listOf("s1.jpg", "s2.jpg"), parsedWithSlides.customBgSlideFiles)
        assertEquals(mapOf("s1.jpg" to "fit_height,1.2,0.3,0.4"), parsedWithSlides.customBgSlidePlacements)

        val emptySlides = SkinPackageAppearance(
            customBgLightFile = "main.jpg",
            customBgSlideFiles = emptyList(),
        )
        val parsedEmpty = SkinPackageAppearance.fromJson(emptySlides.toJson())!!
        assertEquals(emptyList<String>(), parsedEmpty.customBgSlideFiles)
        assertEquals(null, parsedEmpty.customBgSlidePlacements)

        val legacy = SkinPackageAppearance.fromJson(org.json.JSONObject("""{"customBgLightFile":"main.jpg"}"""))!!
        assertEquals(null, legacy.customBgSlideFiles)
        assertEquals(null, legacy.customBgSlidePlacements)
    }
}
