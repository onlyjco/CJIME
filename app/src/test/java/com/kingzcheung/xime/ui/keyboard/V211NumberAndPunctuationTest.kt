package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.KeyCustomStyleStore
import com.kingzcheung.xime.settings.QwertySwipeSymbols
import com.kingzcheung.xime.ui.settings.themeFallbackArgbForKey
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V211NumberAndPunctuationTest {

    @Test
    fun alignedNumberKeyboardKeepsOriginalColumnWidthsAndAlignsBottomRow() {
        val aligned = numberKeyboardWeights(aligned = true)
        val digitCol = NineGridFrame.MAIN / 3f
        assertEquals(NineGridFrame.SIDE, aligned.side, 0.0001f)
        assertEquals(NineGridFrame.MAIN, aligned.main, 0.0001f)
        assertEquals(NineGridFrame.ACTION, aligned.action, 0.0001f)
        assertEquals(NineGridFrame.SIDE, aligned.bottomMode1, 0.0001f)
        assertEquals(digitCol, aligned.bottomMode2, 0.0001f)
        assertEquals(digitCol, aligned.zero, 0.0001f)
        assertEquals(digitCol, aligned.fourthBottom, 0.0001f)
        assertEquals(NineGridFrame.ACTION, aligned.enter, 0.0001f)
        val topSum = aligned.side + aligned.main + aligned.action
        val bottomSum = aligned.bottomMode1 + aligned.bottomMode2 + aligned.zero + aligned.fourthBottom + aligned.enter
        assertEquals(topSum, bottomSum, 0.0001f)

        val standard = numberKeyboardWeights(aligned = false)
        assertEquals(NineGridFrame.SIDE, standard.side, 0.0001f)
        assertEquals(NineGridFrame.MAIN, standard.main, 0.0001f)
        assertEquals(NineGridFrame.ACTION, standard.action, 0.0001f)
        assertEquals(NineGridFrame.BOTTOM_MODE, standard.bottomMode1, 0.0001f)
        assertEquals(NineGridFrame.BOTTOM_MODE, standard.bottomMode2, 0.0001f)
    }

    @Test
    fun numberKeyboardTogglesAreWatchedForLiveUpdates() {
        assertTrue(KeyboardInputPreferences.NUMBER_KEYBOARD_EQUAL_WIDTH_KEY in KeyboardInputPreferences.watchedKeys)
        assertTrue(KeyboardInputPreferences.NUMBER_KEYBOARD_SWAP_SPACE_DOT_KEY in KeyboardInputPreferences.watchedKeys)
    }

    @Test
    fun numberKeyboardFunctionKeySkinsIsolateFromQwertyWithGlobalFallback() {
        val white = Color(0xFFFFFFFF).toArgb()
        val gray = Color(0xFF9CA3AF).toArgb()
        val base = KeyCustomStyleConfig.EMPTY
            .withSkin("space", isDark = false) { it.copy(bgColorArgb = white) }

        val numUnedited = base.withGeometryScope(KeyCustomStyleConfig.SCOPE_NUMBER)
        assertNull("number space rawSkinFor should stay null before explicit override", numUnedited.rawSkinFor("space", isDark = false))
        assertEquals(white, numUnedited.skinFor("space", isDark = false)?.bgColorArgb)
        assertEquals(white, numUnedited.inheritedBgArgb("space", isDark = false))

        val withNumOverride = numUnedited.withSkin("space", isDark = false) { it.copy(bgColorArgb = gray) }
        assertEquals(gray, withNumOverride.skinFor("space", isDark = false)?.bgColorArgb)
        assertEquals(white, withNumOverride.withGeometryScope(null).skinFor("space", isDark = false)?.bgColorArgb)

        val clearedNum = withNumOverride.applySkinToKeys(listOf("space"), isDark = false, skin = null)
        assertNull(clearedNum.rawSkinFor("space", isDark = false))
        assertEquals(white, clearedNum.skinFor("space", isDark = false)?.bgColorArgb)
        assertEquals(white, clearedNum.withGeometryScope(null).skinFor("space", isDark = false)?.bgColorArgb)
    }

    @Test
    fun qwertySymbolHideDoesNotCollideWithT9Scope() {
        val t9Hidden = KeyCustomStyleConfig.EMPTY
            .withGeometryScope(KeyCustomStyleConfig.SCOPE_T9)
            .withKeyHidden("symbol", true)
        assertTrue(t9Hidden.isKeyHidden("symbol"))
        assertFalse("t9 hidden symbol must not leak to unscoped 26-key", t9Hidden.withGeometryScope(null).isKeyHidden("symbol"))

        val qwertyHidden = t9Hidden.withGeometryScope(null).withKeyHidden("symbol", true)
        assertTrue(qwertyHidden.isKeyHidden("symbol"))
        assertTrue("symbol" in qwertyHidden.hiddenKeys)
        assertTrue("t9:symbol" in qwertyHidden.hiddenKeys)
    }

    @Test
    fun singleKeyThemeFallbackMatchesActiveThemeSlots() {
        val scheme = KeyboardThemes.getThemeById("soft_blue")
        val regularBg = themeFallbackArgbForKey(scheme, "1", isDark = false, isText = false)
        val specialBg = themeFallbackArgbForKey(scheme, "delete", isDark = false, isText = false)
        val enterBg = themeFallbackArgbForKey(scheme, "enter", isDark = false, isText = false)
        val regularText = themeFallbackArgbForKey(scheme, "1", isDark = false, isText = true)

        assertEquals(scheme.keyBgLight.toArgb(), regularBg)
        assertEquals(scheme.specialKeyLight.toArgb(), specialBg)
        assertEquals((scheme.enterKeyLight ?: scheme.specialKeyLight).toArgb(), enterBg)
        assertEquals(scheme.keyTextColorLight.toArgb(), regularText)
        assertNotEquals("special key fallback should reflect theme rather than pure white", regularBg, specialBg)
    }

    @Test
    fun bottomPunctuationSupportsIndependentJapaneseScope() {
        val tags = QwertySwipeSymbols.BottomPunctuationScope.entries.map { it.prefTag }
        assertEquals(listOf("zh", "en", "ja"), tags)
        val (jaComma, jaPeriod) = spacePunctuationKeys(
            comma = true,
            period = true,
            fullWidth = true,
            english = false,
            japanese = true,
        )
        assertEquals("、", jaComma?.primary)
        assertEquals("。", jaPeriod?.primary)
    }

    @Test
    fun isStandardNineKeyRow1RejectsMergedKeysAndCustomWidths() {
        val standard = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
        assertTrue(isStandardNineKeyRow1(standard))
        assertTrue(isStandardNineKeyRow1(standard, customWidths = mapOf("a" to 1f)))
        assertFalse(isStandardNineKeyRow1(standard, customWidths = mapOf("a" to 1.2f)))
        assertFalse(isStandardNineKeyRow1(standard, spans = List(9) { if (it == 0) 1.2f else 1f }))
        assertFalse(isStandardNineKeyRow1(listOf("as", "df", "gh", "jk", "l")))
        assertFalse(isStandardNineKeyRow1(standard + ";"))
    }

    @Test
    fun resolveRow2GapLayoutHandlesKeepExtendStretchAndFourteenDefault() {
        val keepDefault = resolveRow2GapLayout(
            leftMode = KeyCustomStyleConfig.ROW2_GAP_KEEP,
            rightMode = KeyCustomStyleConfig.ROW2_GAP_KEEP,
            rawStartInsetDp = 16f,
            rawEndInsetDp = 16f,
            defaultExtendLastKeyToEdge = true,
        )
        assertEquals(16f, keepDefault.startInsetDp, 0.001f)
        assertEquals(16f, keepDefault.endInsetDp, 0.001f)
        assertFalse(keepDefault.extendFirstKeyToEdge)
        assertTrue(keepDefault.extendLastKeyToEdge)

        val stretched = resolveRow2GapLayout(
            leftMode = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW,
            rightMode = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW,
            rawStartInsetDp = 16f,
            rawEndInsetDp = 16f,
            defaultExtendLastKeyToEdge = true,
        )
        assertEquals(0f, stretched.startInsetDp, 0.001f)
        assertEquals(0f, stretched.endInsetDp, 0.001f)
        assertFalse(stretched.extendFirstKeyToEdge)
        assertFalse(stretched.extendLastKeyToEdge)

        val extended = resolveRow2GapLayout(
            leftMode = KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR,
            rightMode = KeyCustomStyleConfig.ROW2_GAP_KEEP,
            rawStartInsetDp = 16f,
            rawEndInsetDp = 16f,
            defaultExtendLastKeyToEdge = true,
        )
        assertEquals(16f, extended.startInsetDp, 0.001f)
        assertEquals(16f, extended.endInsetDp, 0.001f)
        assertTrue(extended.extendFirstKeyToEdge)
        assertTrue(extended.extendLastKeyToEdge)
    }

    @Test
    fun scopedRow2GapsIsolateFourteenAndCustomFromQwertyAndRoundTrip() {
        val globalCfg = KeyCustomStyleConfig.EMPTY.withRow2GapMode(
            left = KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR,
            right = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW,
        )

        // 14 键默认不受 26 键影响；单独修改 14 键也不污染 26 键
        val k14Default = globalCfg.withGeometryScope(KeyCustomStyleConfig.SCOPE_FOURTEEN)
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_KEEP, k14Default.effectiveRow2LeftGapMode())
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_KEEP, k14Default.effectiveRow2RightGapMode())
        val k14Updated = k14Default.withRow2GapMode(
            left = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW,
            right = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW,
        )
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW, k14Updated.effectiveRow2LeftGapMode())
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR, k14Updated.withGeometryScope(null).effectiveRow2LeftGapMode())

        // 自定义布局：合并键（fallbackToGlobal=false）默认保持 KEEP；9 单字母键（fallbackToGlobal=true）回退全局并支持显式覆盖为 KEEP
        val customMerged = k14Updated.withGeometryScope(KeyCustomStyleConfig.SCOPE_CUSTOM)
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_KEEP, customMerged.effectiveRow2LeftGapMode(fallbackToGlobal = false))
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR, customMerged.effectiveRow2LeftGapMode(fallbackToGlobal = true))

        val customOverrideKeep = customMerged.withRow2GapMode(
            left = KeyCustomStyleConfig.ROW2_GAP_KEEP,
            fallbackToGlobal = true,
        )
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_KEEP, customOverrideKeep.effectiveRow2LeftGapMode(fallbackToGlobal = true))
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW, customOverrideKeep.effectiveRow2RightGapMode(fallbackToGlobal = true))
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR, customOverrideKeep.withGeometryScope(null).effectiveRow2LeftGapMode())

        // JSON 编解码往返保留 scopedRow2Gaps（含显式 "keep" 覆盖）
        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(customOverrideKeep.withGeometryScope(null)))
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW, decoded.withGeometryScope(KeyCustomStyleConfig.SCOPE_FOURTEEN).effectiveRow2LeftGapMode())
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_KEEP, decoded.withGeometryScope(KeyCustomStyleConfig.SCOPE_CUSTOM).effectiveRow2LeftGapMode(fallbackToGlobal = true))
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR, decoded.effectiveRow2LeftGapMode())
    }

    @Test
    fun customSymbolAndNumberLabelsRoundTripAndFallback() {
        assertEquals("!@#", KeyCustomStyleConfig.EMPTY.resolvedSymbolLabel())
        assertEquals("123", KeyCustomStyleConfig.EMPTY.resolvedNumberLabel())

        val configured = KeyCustomStyleConfig.EMPTY
            .withSymbolLabel("符")
            .withNumberLabel("数")
        assertTrue(configured.isActive)
        assertEquals("符", configured.resolvedSymbolLabel())
        assertEquals("符", configured.resolvedSymbolLabel("符号"))
        assertEquals("数", configured.resolvedNumberLabel())

        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(configured))
        assertEquals("符", decoded.resolvedSymbolLabel())
        assertEquals("数", decoded.resolvedNumberLabel())

        val blankSpace = configured.withSymbolLabel(" ")
        assertEquals(" ", blankSpace.resolvedSymbolLabel())

        val cleared = blankSpace.withSymbolLabel("").withNumberLabel("")
        assertEquals("!@#", cleared.resolvedSymbolLabel())
        assertEquals("123", cleared.resolvedNumberLabel())
        assertFalse(cleared.hasAnyOverride)
    }

    @Test
    fun sectionScopesIgnoreGlobalRow2GapAndExplicitKeepPersistsWhenGlobalNull() {
        val globalStretch = KeyCustomStyleConfig.EMPTY.withRow2GapMode(
            left = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW,
            right = KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR,
        )
        val sec17 = globalStretch.withGeometryScope(KeyCustomStyleConfig.sectionScope("qwerty_17"))
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_KEEP, sec17.effectiveRow2LeftGapMode(fallbackToGlobal = false))
        assertEquals(KeyCustomStyleConfig.ROW2_GAP_KEEP, sec17.effectiveRow2RightGapMode(fallbackToGlobal = false))

        // 全局为 null 时，自定义 9 单字母布局显式选择 keep 仍应落盘，避免之后改全局时被误覆盖。
        val customKeep = KeyCustomStyleConfig.EMPTY
            .withGeometryScope(KeyCustomStyleConfig.SCOPE_CUSTOM)
            .withRow2GapMode(left = KeyCustomStyleConfig.ROW2_GAP_KEEP, fallbackToGlobal = true)
            .withGeometryScope(null)
            .withRow2GapMode(left = KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW)
        assertEquals(
            KeyCustomStyleConfig.ROW2_GAP_KEEP,
            customKeep.withGeometryScope(KeyCustomStyleConfig.SCOPE_CUSTOM).effectiveRow2LeftGapMode(fallbackToGlobal = true),
        )
    }

    @Test
    fun numberAtKeyIsNotTreatedAsMergedLettersAT() {
        val style = KeyCustomStyleConfig.EMPTY
            .withSkin("a", isDark = false) { it.copy(bgColorArgb = 0xFFFF0000.toInt()) }
            .withSkin("t", isDark = false) { it.copy(bgColorArgb = 0xFF00FF00.toInt()) }
            .withSkin("at", isDark = false) { it.copy(bgColorArgb = 0xFF0000FF.toInt()) }
            .withGeometryScope(KeyCustomStyleConfig.SCOPE_NUMBER)
        // 数字键盘 @ 应回退裸键 "at"（蓝），不得误判为合并键 "a"+"t"（红）。
        assertEquals(0xFF0000FF.toInt(), style.skinFor("at", isDark = false)?.bgColorArgb)
        assertEquals(null, style.resolveMergedLetterColors("at", isDark = false))
    }

    @Test
    fun labelTruncationPreservesCodePointsAndDecodeEnforcesLimit() {
        val exactTwelveWithEmoji = "12345678901" + "\uD83D\uDE00"
        val exactCfg = KeyCustomStyleConfig.EMPTY.withSymbolLabel(exactTwelveWithEmoji).withNumberLabel(exactTwelveWithEmoji)
        assertEquals(exactTwelveWithEmoji, exactCfg.customSymbolLabel)
        assertEquals(exactTwelveWithEmoji, exactCfg.customNumberLabel)

        val emojiOverflow = "123456789012" + "\uD83D\uDE00"
        val overflowCfg = KeyCustomStyleConfig.EMPTY.withSymbolLabel(emojiOverflow).withNumberLabel(emojiOverflow)
        assertEquals("123456789012", overflowCfg.customSymbolLabel)
        assertEquals("123456789012", overflowCfg.customNumberLabel)
        assertEquals(false, overflowCfg.customSymbolLabel?.lastOrNull()?.isHighSurrogate() == true)

        val decoded = KeyCustomStyleStore.decode(
            """{"enabled":true,"symbolLabel":"ABCDEFGHIJKLMN","numberLabel":"12345678901\uD83D\uDE00X"}""",
        )
        assertEquals("ABCDEFGHIJKL", decoded.customSymbolLabel)
        assertEquals(exactTwelveWithEmoji, decoded.customNumberLabel)
    }

    @Test
    fun standardNineKeyRowChecksSpanLengthAndAllowsSemicolonSingleKeys() {
        val row = "asdfghjkl".map(Char::toString)
        assertTrue(isStandardNineKeyRow1(row.dropLast(1) + ";"))
        assertFalse(isStandardNineKeyRow1(row, spans = emptyList()))
        assertFalse(isStandardNineKeyRow1(row, spans = List(8) { 1f }))
        assertTrue(isStandardNineKeyRow1(row, spans = List(9) { 1f }))
    }

    @Test
    fun keyTextOffsetYNormalizesRoundTripsAndClearsForNineGrid() {
        val shifted = KeyCustomStyleConfig.EMPTY.withTypography { it.copy(keyTextOffsetYDp = -4.26f) }
        assertEquals(-4.5f, shifted.typography.keyTextOffsetYDp)
        assertFalse(shifted.typography.isEmpty)
        assertEquals(-4.5f, shifted.activeTypography().keyTextOffsetYDp)
        assertNull(shifted.withGeometryScope(KeyCustomStyleConfig.SCOPE_T9).activeTypography().keyTextOffsetYDp)
        assertNull(shifted.withGeometryScope(KeyCustomStyleConfig.SCOPE_STROKE).activeTypography().keyTextOffsetYDp)

        val clampedHigh = KeyCustomStyleConfig.EMPTY.withTypography { it.copy(keyTextOffsetYDp = 25f) }
        assertEquals(12f, clampedHigh.typography.keyTextOffsetYDp)
        val clampedLow = KeyCustomStyleConfig.EMPTY.withTypography { it.copy(keyTextOffsetYDp = -25f) }
        assertEquals(-12f, clampedLow.typography.keyTextOffsetYDp)
        val snappedZero = KeyCustomStyleConfig.EMPTY.withTypography { it.copy(keyTextOffsetYDp = 0.2f) }
        assertNull(snappedZero.typography.keyTextOffsetYDp)
        assertTrue(snappedZero.typography.isEmpty)

        val decoded = KeyCustomStyleStore.decode(KeyCustomStyleStore.encode(shifted))
        assertEquals(-4.5f, decoded.typography.keyTextOffsetYDp)

        val decodedClamped = KeyCustomStyleStore.decode("""{"enabled":true,"typography":{"kOffY":18.4}}""")
        assertEquals(12f, decodedClamped.typography.keyTextOffsetYDp)
    }

    @Test
    fun bottomPunctuationCustomTapActionRoundTripsAndResetsCleanly() {
        val comma = QwertySwipeSymbols.COMMA_KEY
        val base = mapOf("up.$comma" to "。", "down.$comma" to "；", "tap.$comma" to "，")

        val withKey = QwertySwipeSymbols.withBottomPunctuationTapAction(
            base,
            comma,
            com.kingzcheung.xime.settings.NumberRowAction.KeyAction("paste"),
        ) + ("${QwertySwipeSymbols.BOTTOM_PUNCT_TAP_LABEL}.$comma" to "粘")
        assertTrue(QwertySwipeSymbols.hasBottomPunctuationActionOverride(comma, withKey))
        assertEquals(
            com.kingzcheung.xime.settings.NumberRowAction.KeyAction("paste"),
            QwertySwipeSymbols.resolvedBottomPunctuationTapAction(comma, "，", withKey),
        )
        assertEquals("粘", QwertySwipeSymbols.resolvedBottomPunctuationDisplayLabel(comma, "，", withKey))
        // 保持同一动作时保留自定义短标签。
        val sameKey = QwertySwipeSymbols.withBottomPunctuationTapAction(
            withKey,
            comma,
            com.kingzcheung.xime.settings.NumberRowAction.KeyAction("paste"),
        )
        assertEquals("粘", QwertySwipeSymbols.resolvedBottomPunctuationTapLabel(comma, sameKey))
        // 切换为另一动作时自动清理旧短标签。
        val switched = QwertySwipeSymbols.withBottomPunctuationTapAction(
            sameKey,
            comma,
            com.kingzcheung.xime.settings.NumberRowAction.KeyAction("clipboard"),
        )
        assertNull(QwertySwipeSymbols.resolvedBottomPunctuationTapLabel(comma, switched))
        assertEquals("展开/收起剪贴板", QwertySwipeSymbols.resolvedBottomPunctuationDisplayLabel(comma, "，", switched))
        // 启动应用始终清空自定义文字标签。
        val app = QwertySwipeSymbols.withBottomPunctuationTapAction(
            sameKey,
            comma,
            com.kingzcheung.xime.settings.NumberRowAction.LaunchApp("com.example.demo", "示例"),
        )
        assertNull(QwertySwipeSymbols.resolvedBottomPunctuationTapLabel(comma, app))
        assertEquals("示例", QwertySwipeSymbols.resolvedBottomPunctuationDisplayLabel(comma, "，", app))
        // 切回文本时清除动作与短标签。
        val backToText = QwertySwipeSymbols.withBottomPunctuationTapAction(
            app,
            comma,
            com.kingzcheung.xime.settings.NumberRowAction.Text("、"),
        )
        assertFalse(QwertySwipeSymbols.hasBottomPunctuationActionOverride(comma, backToText))
        assertEquals(
            com.kingzcheung.xime.settings.NumberRowAction.Text("、"),
            QwertySwipeSymbols.resolvedBottomPunctuationTapAction(comma, "，", backToText),
        )
        assertEquals("、", QwertySwipeSymbols.resolvedBottomPunctuationDisplayLabel(comma, "，", backToText))
        // 恢复默认会清掉全部 5 个字段。
        val cleared = backToText - QwertySwipeSymbols.bottomPunctuationKeyIds(comma)
        assertTrue(cleared.isEmpty())
    }
}
