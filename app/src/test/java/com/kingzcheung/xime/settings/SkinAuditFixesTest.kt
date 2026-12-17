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
    }
}
