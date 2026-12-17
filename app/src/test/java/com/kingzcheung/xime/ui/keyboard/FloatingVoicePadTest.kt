package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.settings.FloatingVoiceBarEnterAction
import com.kingzcheung.xime.settings.FloatingVoiceBarEnterTrigger
import com.kingzcheung.xime.settings.FloatingVoiceOrbAction
import com.kingzcheung.xime.settings.FloatingVoiceOrbDirection
import com.kingzcheung.xime.settings.FloatingVoicePadConfig
import com.kingzcheung.xime.settings.FloatingVoicePadPosition
import com.kingzcheung.xime.settings.FloatingVoicePadStyle
import com.kingzcheung.xime.settings.VoicePadSlotSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingVoicePadTest {

    @Test
    fun defaultConfigMatchesUserSpec() {
        val cfg = FloatingVoicePadConfig()
        assertEquals(FloatingVoicePadStyle.BAR, cfg.style)
        assertFalse(cfg.releaseAutoSend)
        assertEquals(FloatingVoiceOrbAction.DELETE, cfg.effectiveAction(FloatingVoiceOrbDirection.LEFT))
        assertEquals(FloatingVoiceOrbAction.CLEAR_ALL, cfg.effectiveAction(FloatingVoiceOrbDirection.UP))
        assertEquals(FloatingVoiceOrbAction.LOCK_TOUCH, cfg.effectiveAction(FloatingVoiceOrbDirection.DOWN))
        assertEquals(FloatingVoiceOrbAction.EXPAND_BAR, cfg.effectiveAction(FloatingVoiceOrbDirection.RIGHT))
        assertEquals(setOf(FloatingVoiceOrbDirection.DOWN), cfg.lockTouchDirections())
    }

    @Test
    fun directionSwitchesAndCustomBindingsWorkIndependently() {
        var cfg = FloatingVoicePadConfig()
        cfg = cfg.withDirectionEnabled(FloatingVoiceOrbDirection.UP, false)
        assertEquals(FloatingVoiceOrbAction.NONE, cfg.effectiveAction(FloatingVoiceOrbDirection.UP))
        assertEquals(FloatingVoiceOrbAction.CLEAR_ALL, cfg.rawAction(FloatingVoiceOrbDirection.UP))

        cfg = cfg.withDirectionAction(FloatingVoiceOrbDirection.RIGHT, FloatingVoiceOrbAction.SEND)
        assertEquals(FloatingVoiceOrbAction.SEND, cfg.effectiveAction(FloatingVoiceOrbDirection.RIGHT))

        cfg = cfg.withDirectionAction(FloatingVoiceOrbDirection.UP, FloatingVoiceOrbAction.LOCK_TOUCH)
        assertEquals(setOf(FloatingVoiceOrbDirection.UP, FloatingVoiceOrbDirection.DOWN), cfg.lockTouchDirections())

        val reset = cfg.resetDefaultSwipes()
        assertEquals(FloatingVoiceOrbAction.DELETE, reset.effectiveAction(FloatingVoiceOrbDirection.LEFT))
        assertEquals(FloatingVoiceOrbAction.CLEAR_ALL, reset.effectiveAction(FloatingVoiceOrbDirection.UP))
        assertEquals(FloatingVoiceOrbAction.LOCK_TOUCH, reset.effectiveAction(FloatingVoiceOrbDirection.DOWN))
        assertEquals(FloatingVoiceOrbAction.EXPAND_BAR, reset.effectiveAction(FloatingVoiceOrbDirection.RIGHT))
    }

    @Test
    fun resolveAndFractionRoundTripStayClampedInsideSafeViewport() {
        val pos = FloatingVoicePadPosition(xFraction = 0.75f, yFraction = 0.60f)
        val px = resolveVoicePadOffset(
            hostWidthPx = 1080f,
            hostHeightPx = 2400f,
            contentWidthPx = 600f,
            contentHeightPx = 260f,
            position = pos,
            edgeMarginPx = 24f,
            safeTopPx = 90f,
            safeBottomPx = 120f,
        )
        assertTrue(px.x >= 24f && px.x + 600f <= 1080f - 24f)
        assertTrue(px.y >= 114f && px.y + 260f <= 2400f - 144f)

        val roundTrip = voicePadFractionFromOffset(
            x = px.x,
            y = px.y,
            hostWidthPx = 1080f,
            hostHeightPx = 2400f,
            contentWidthPx = 600f,
            contentHeightPx = 260f,
            edgeMarginPx = 24f,
            safeTopPx = 90f,
            safeBottomPx = 120f,
        )
        assertEquals(pos.xFraction, roundTrip.xFraction, 0.001f)
        assertEquals(pos.yFraction, roundTrip.yFraction, 0.001f)

        val clamped = clampVoicePadOffset(
            x = Float.NaN,
            y = 99999f,
            hostWidthPx = 1080f,
            hostHeightPx = 2400f,
            contentWidthPx = 600f,
            contentHeightPx = 260f,
            edgeMarginPx = 24f,
            safeTopPx = 90f,
            safeBottomPx = 120f,
        )
        assertEquals(24f, clamped.x, 0.01f)
        assertEquals(2400f - 260f - 120f - 24f, clamped.y, 0.01f)
    }

    @Test
    fun classifyFourWaySwipeAndCancelRadiusAndDistanceDelete() {
        assertNull(classifyVoiceOrbSwipe(10f, 10f, thresholdPx = 40f))
        assertEquals(FloatingVoiceOrbDirection.LEFT, classifyVoiceOrbSwipe(-55f, 12f, thresholdPx = 40f))
        assertEquals(FloatingVoiceOrbDirection.RIGHT, classifyVoiceOrbSwipe(55f, -18f, thresholdPx = 40f))
        assertEquals(FloatingVoiceOrbDirection.UP, classifyVoiceOrbSwipe(10f, -60f, thresholdPx = 40f))
        assertEquals(FloatingVoiceOrbDirection.DOWN, classifyVoiceOrbSwipe(-8f, 60f, thresholdPx = 40f))

        assertFalse(isVoicePadCancelArmed(30f, 30f, cancelRadiusPx = 100f))
        assertTrue(isVoicePadCancelArmed(80f, 80f, cancelRadiusPx = 100f))
        assertEquals(0.5f, voicePadCancelPull(50f, 0f, cancelRadiusPx = 100f), 0.001f)
        assertEquals(1f, voicePadCancelPull(200f, 0f, cancelRadiusPx = 100f), 0.001f)

        assertEquals(0, voiceOrbDistanceDeleteSteps(20f, triggerPx = 40f, stepPx = 30f))
        assertEquals(1, voiceOrbDistanceDeleteSteps(40f, triggerPx = 40f, stepPx = 30f))
        assertEquals(1, voiceOrbDistanceDeleteSteps(69f, triggerPx = 40f, stepPx = 30f))
        assertEquals(2, voiceOrbDistanceDeleteSteps(70f, triggerPx = 40f, stepPx = 30f))
        assertEquals(4, voiceOrbDistanceDeleteSteps(130f, triggerPx = 40f, stepPx = 30f))
    }

    @Test
    fun holdSwipeSendCancelAndReleaseAutoSendAreMutuallyExclusive() {
        val base = FloatingVoicePadConfig()
        val (autoOn, n1) = base.withReleaseAutoSend(true)
        assertTrue(autoOn.releaseAutoSend)
        assertFalse(autoOn.holdSwipeSendCancel)
        assertNull(n1)

        val (swipeOn, n2) = autoOn.withHoldSwipeSendCancel(true)
        assertTrue(swipeOn.holdSwipeSendCancel)
        assertFalse(swipeOn.releaseAutoSend)
        assertTrue(n2 != null && n2.contains("互斥"))

        val (autoBack, n3) = swipeOn.withReleaseAutoSend(true)
        assertTrue(autoBack.releaseAutoSend)
        assertFalse(autoBack.holdSwipeSendCancel)
        assertTrue(n3 != null && n3.contains("互斥"))
    }

    @Test
    fun classifyHoldSwipeSupportsNormalAndReversedDirections() {
        assertEquals(VoiceHoldSwipeOutcome.NONE, classifyVoiceHoldSwipe(0f, -20f, 36f, reverse = false))
        assertEquals(VoiceHoldSwipeOutcome.NONE, classifyVoiceHoldSwipe(80f, -40f, 36f, reverse = false))
        assertEquals(VoiceHoldSwipeOutcome.SEND, classifyVoiceHoldSwipe(5f, -45f, 36f, reverse = false))
        assertEquals(VoiceHoldSwipeOutcome.CANCEL, classifyVoiceHoldSwipe(-5f, 45f, 36f, reverse = false))
        assertEquals(VoiceHoldSwipeOutcome.CANCEL, classifyVoiceHoldSwipe(5f, -45f, 36f, reverse = true))
        assertEquals(VoiceHoldSwipeOutcome.SEND, classifyVoiceHoldSwipe(-5f, 45f, 36f, reverse = true))
    }

    @Test
    fun flickDiscMenuItemHidesWhenPrerequisiteGestureIsOff() {
        val t9Off = KeyboardInputPreferences(t9FlickLetters = false, fourteenLetterSwipe = false)
        val t9On = KeyboardInputPreferences(t9FlickLetters = true, fourteenLetterSwipe = true)
        assertFalse(com.kingzcheung.xime.keyboard.ToolbarButton.FLICK_DISC.appliesTo(com.kingzcheung.xime.settings.LayoutKind.T9, false, t9Off))
        assertTrue(com.kingzcheung.xime.keyboard.ToolbarButton.FLICK_DISC.appliesTo(com.kingzcheung.xime.settings.LayoutKind.T9, false, t9On))
        assertFalse(com.kingzcheung.xime.keyboard.ToolbarButton.FLICK_DISC.appliesTo(com.kingzcheung.xime.settings.LayoutKind.MERGED, true, t9Off))
        assertTrue(com.kingzcheung.xime.keyboard.ToolbarButton.FLICK_DISC.appliesTo(com.kingzcheung.xime.settings.LayoutKind.MERGED, true, t9On))
        assertTrue(com.kingzcheung.xime.keyboard.ToolbarButton.FLICK_DISC.appliesTo(com.kingzcheung.xime.settings.LayoutKind.KANA_KEYPAD, false, t9Off))
        assertFalse(com.kingzcheung.xime.keyboard.ToolbarButton.FLICK_DISC.appliesTo(com.kingzcheung.xime.settings.LayoutKind.ALPHABETIC, false, t9On))
    }

    @Test
    fun independentBarAndOrbSkinStateTracksFilesAndClearsCleanly() {
        val base = FloatingVoicePadConfig()
        assertFalse(base.hasCustomBarSkin)
        assertFalse(base.hasCustomOrbSkin)
        assertTrue(base.referencedSkinFiles().isEmpty())
        assertTrue(VoicePadSlotSkin().isEmpty)

        val customized = base.copy(
            barCardSkin = VoicePadSlotSkin(bgArgb = 0xFF112233.toInt(), imageFile = "voice_bar_bg_1.png", imageAlpha = 0.8f),
            barDeleteSkin = VoicePadSlotSkin(fgArgb = 0xFFFF0000.toInt()),
            barMicSkin = VoicePadSlotSkin(imageFile = "voice_bar_key_mic.gif"),
            barSendSkin = VoicePadSlotSkin(bgArgb = 0xFF00AAFF.toInt(), imageFile = "voice_bar_key_send.png"),
            barCornerRadiusDp = 18f,
            barKeyCornerRadiusDp = 12f,
            orbSkinImageFile = "voice_orb_1.gif",
        )
        assertTrue(customized.hasCustomBarSkin)
        assertTrue(customized.hasCustomOrbSkin)
        assertEquals(
            setOf("voice_orb_1.gif", "voice_bar_bg_1.png", "voice_bar_key_mic.gif", "voice_bar_key_send.png"),
            customized.referencedSkinFiles(),
        )

        val barCleared = customized.clearBarSkin()
        assertFalse(barCleared.hasCustomBarSkin)
        assertTrue(barCleared.hasCustomOrbSkin)
        assertNull(barCleared.barCornerRadiusDp)
        assertNull(barCleared.barKeyCornerRadiusDp)
        assertEquals(setOf("voice_orb_1.gif"), barCleared.referencedSkinFiles())
    }

    @Test
    fun orbMaxSizeDoubledAndHandleFlipsAtBottomEdgeWithHysteresis() {
        assertEquals(192f, FloatingVoicePadConfig.MAX_ORB_SIZE_DP, 0.001f)

        val hostH = 2400f
        val safeTop = 90f
        val safeBottom = 120f
        val edge = 24f
        val orbH = 192f
        val handleH = 90f
        val hysteresis = 24f
        val bottomEdgeY = hostH - safeBottom - edge - orbH // bottomSpace = 0

        // 贴下边沿时松手翻到上方
        assertTrue(
            resolveVoiceOrbHandleAbove(
                orbTopPx = bottomEdgeY,
                orbHeightPx = orbH,
                hostHeightPx = hostH,
                safeTopPx = safeTop,
                safeBottomPx = safeBottom,
                edgeMarginPx = edge,
                handleHeightPx = handleH,
                hysteresisPx = hysteresis,
                currentlyAbove = false,
            ),
        )
        // 拉高 100px（90 <= 100 < 114，处于滞回带内）保持上方不抖动
        assertTrue(
            resolveVoiceOrbHandleAbove(
                orbTopPx = bottomEdgeY - 100f,
                orbHeightPx = orbH,
                hostHeightPx = hostH,
                safeTopPx = safeTop,
                safeBottomPx = safeBottom,
                edgeMarginPx = edge,
                handleHeightPx = handleH,
                hysteresisPx = hysteresis,
                currentlyAbove = true,
            ),
        )
        // 拉高超过 handleH + hysteresis（120 >= 114）松手归位到底部
        assertFalse(
            resolveVoiceOrbHandleAbove(
                orbTopPx = bottomEdgeY - 120f,
                orbHeightPx = orbH,
                hostHeightPx = hostH,
                safeTopPx = safeTop,
                safeBottomPx = safeBottom,
                edgeMarginPx = edge,
                handleHeightPx = handleH,
                hysteresisPx = hysteresis,
                currentlyAbove = true,
            ),
        )
        // 顶部空间不足时不得翻到屏幕外
        assertFalse(
            resolveVoiceOrbHandleAbove(
                orbTopPx = safeTop + edge,
                orbHeightPx = orbH,
                hostHeightPx = safeTop + safeBottom + edge * 2f + orbH,
                safeTopPx = safeTop,
                safeBottomPx = safeBottom,
                edgeMarginPx = edge,
                handleHeightPx = handleH,
                hysteresisPx = hysteresis,
                currentlyAbove = false,
            ),
        )
    }

    @Test
    fun `voice bar and orb reach true bottom edge with zero bottom margin and flip handle above`() {
        val hostW = 1080f
        val hostH = 2400f
        val barW = 720f
        val barH = 300f
        val safeTop = 100f
        val edge = 24f
        val handleH = 90f

        val docked = clampVoicePadOffset(
            x = 180f,
            y = hostH + 500f,
            hostWidthPx = hostW,
            hostHeightPx = hostH,
            contentWidthPx = barW,
            contentHeightPx = barH,
            edgeMarginPx = edge,
            safeTopPx = safeTop,
            safeBottomPx = 0f,
            bottomEdgeMarginPx = 0f,
        )
        assertEquals(hostH - barH, docked.y, 0.01f)
        assertTrue(
            resolveVoiceOrbHandleAbove(
                orbTopPx = docked.y,
                orbHeightPx = barH,
                hostHeightPx = hostH,
                safeTopPx = safeTop,
                safeBottomPx = 0f,
                edgeMarginPx = edge,
                handleHeightPx = handleH,
                hysteresisPx = 24f,
                currentlyAbove = false,
                bottomEdgeMarginPx = 0f,
            ),
        )
    }

    @Test
    fun orbOutlineAndIdleDimOptionsDefaultOffAndExposeExpectedIdleOpacity() {
        val cfg = FloatingVoicePadConfig()
        assertFalse(cfg.orbHideOutline)
        assertFalse(cfg.orbIdleDim)
        assertEquals(0.20f, FloatingVoicePadConfig.ORB_IDLE_DIM_OPACITY, 0.001f)
    }

    @Test
    fun barEnterCustomizationAndOrbCustomTextWorkAndResetCleanly() {
        assertEquals("撤回", FloatingVoiceOrbAction.UNDO_CLEAR.label)
        assertEquals("发送", FloatingVoiceOrbAction.SEND.label)
        assertEquals("回车", FloatingVoiceOrbAction.ENTER.label)
        assertEquals("回车", FloatingVoiceBarEnterAction.ENTER.label)
        assertEquals("发送", FloatingVoiceBarEnterAction.FORCE_SEND.label)
        // 旧版保存的 "send" 在语音条右侧键中平滑映射为 ENTER，保持原普通回车语义不破坏老配置
        assertEquals(
            FloatingVoiceBarEnterAction.ENTER,
            FloatingVoiceBarEnterAction.fromId("send", FloatingVoiceBarEnterAction.NONE),
        )
        assertEquals(
            FloatingVoiceBarEnterAction.FORCE_SEND,
            FloatingVoiceBarEnterAction.fromId("force_send", FloatingVoiceBarEnterAction.NONE),
        )
        assertFalse(FloatingVoiceBarEnterAction.NONE in FloatingVoiceBarEnterAction.TAP_OPTIONS)
        assertTrue(FloatingVoiceBarEnterAction.NONE in FloatingVoiceBarEnterAction.SWIPE_OPTIONS)
        assertTrue(FloatingVoiceBarEnterAction.ENTER in FloatingVoiceBarEnterAction.TAP_OPTIONS)
        assertTrue(FloatingVoiceBarEnterAction.FORCE_SEND in FloatingVoiceBarEnterAction.TAP_OPTIONS)
        assertTrue(FloatingVoiceBarEnterAction.SPACE in FloatingVoiceBarEnterAction.TAP_OPTIONS)
        assertTrue(FloatingVoiceBarEnterAction.SPACE in FloatingVoiceBarEnterAction.SWIPE_OPTIONS)
        assertEquals("空格", FloatingVoicePadConfig.formatCustomTextPreview(" "))
        assertEquals("空格×3", FloatingVoicePadConfig.formatCustomTextPreview("   "))
        assertEquals("未设内容", FloatingVoicePadConfig.formatCustomTextPreview(""))
        assertEquals("空", FloatingVoicePadConfig.formatCustomTextMicroHint(" "))
        assertEquals("字", FloatingVoicePadConfig.formatCustomTextMicroHint(""))

        var cfg = FloatingVoicePadConfig()
        assertEquals(FloatingVoiceBarEnterAction.ENTER, cfg.barEnterAction(FloatingVoiceBarEnterTrigger.TAP))
        assertEquals(FloatingVoiceBarEnterAction.NONE, cfg.barEnterAction(FloatingVoiceBarEnterTrigger.SWIPE_UP))
        assertEquals(FloatingVoiceBarEnterAction.NONE, cfg.barEnterAction(FloatingVoiceBarEnterTrigger.SWIPE_DOWN))

        cfg = cfg
            .withBarEnterAction(FloatingVoiceBarEnterTrigger.TAP, FloatingVoiceBarEnterAction.NEWLINE)
            .withBarEnterAction(FloatingVoiceBarEnterTrigger.SWIPE_UP, FloatingVoiceBarEnterAction.FORCE_SEND)
            .withBarEnterAction(FloatingVoiceBarEnterTrigger.SWIPE_DOWN, FloatingVoiceBarEnterAction.CUSTOM_TEXT)
            .withBarEnterCustomText(FloatingVoiceBarEnterTrigger.SWIPE_DOWN, "收到！")
            .withDirectionAction(FloatingVoiceOrbDirection.LEFT, FloatingVoiceOrbAction.ENTER)
            .withDirectionAction(FloatingVoiceOrbDirection.RIGHT, FloatingVoiceOrbAction.CUSTOM_TEXT)
            .withDirectionCustomText(FloatingVoiceOrbDirection.RIGHT, "马上来")

        assertEquals(FloatingVoiceBarEnterAction.NEWLINE, cfg.barEnterAction(FloatingVoiceBarEnterTrigger.TAP))
        assertEquals(FloatingVoiceBarEnterAction.FORCE_SEND, cfg.barEnterAction(FloatingVoiceBarEnterTrigger.SWIPE_UP))
        assertEquals(FloatingVoiceBarEnterAction.CUSTOM_TEXT, cfg.barEnterAction(FloatingVoiceBarEnterTrigger.SWIPE_DOWN))
        assertEquals("收到！", cfg.barEnterCustomText(FloatingVoiceBarEnterTrigger.SWIPE_DOWN))
        assertEquals(FloatingVoiceOrbAction.ENTER, cfg.effectiveAction(FloatingVoiceOrbDirection.LEFT))
        assertEquals(FloatingVoiceOrbAction.CUSTOM_TEXT, cfg.effectiveAction(FloatingVoiceOrbDirection.RIGHT))
        assertEquals("马上来", cfg.customText(FloatingVoiceOrbDirection.RIGHT))

        val resetBar = cfg.resetBarEnterDefaults()
        assertEquals(FloatingVoiceBarEnterAction.ENTER, resetBar.barEnterAction(FloatingVoiceBarEnterTrigger.TAP))
        assertEquals(FloatingVoiceBarEnterAction.NONE, resetBar.barEnterAction(FloatingVoiceBarEnterTrigger.SWIPE_UP))
        assertEquals(FloatingVoiceBarEnterAction.NONE, resetBar.barEnterAction(FloatingVoiceBarEnterTrigger.SWIPE_DOWN))
        assertEquals("", resetBar.barEnterCustomText(FloatingVoiceBarEnterTrigger.SWIPE_DOWN))
    }

    @Test
    fun voiceBarDeleteStylePreservesCustomBgAlphaAndIgnoresMainUnifiedOverlay() {
        val mainStyle = com.kingzcheung.xime.settings.KeyCustomStyleConfig(
            enabled = true,
            skinImages = com.kingzcheung.xime.settings.StudioSkinImagesConfig(
                unifiedKeyOverlayEnabled = true,
                unifiedKeyOverlayLightFile = "unified.png",
                unifiedKeyOverlayAllowSingleKey = false,
            ),
        ).withSkin("delete", isDark = false) {
            it.copy(
                bgColorArgb = 0xFF334455.toInt(),
                bgAlpha = 1.0f,
                imageFile = "main_del.png",
            )
        }

        // 1. 语音条删除键设为 30% 半透明红：必须清掉主键盘残留 bgAlpha=1.0、屏蔽整图覆盖且不被主键盘贴图遮挡
        val semiRed = 0x4DFF0000
        val resolvedSemi = resolveVoiceBarDeleteStyle(
            customStyle = mainStyle,
            isDark = false,
            delCustom = VoicePadSlotSkin(bgArgb = semiRed),
            barKeyCornerRadiusDp = null,
            opacity = 1.0f,
        )
        assertFalse(resolvedSemi.shouldDrawUnifiedOverlayForKey("delete", isDark = false))
        assertNull(resolvedSemi.resolveKeyImageFile("delete", isDark = false))
        assertTrue(resolvedSemi.hasExplicitBgOverride("delete", isDark = false, isFunctionKey = true))
        val semiColors = resolvedSemi.resolveSkinColors(
            "delete", isDark = false,
            baseBg = androidx.compose.ui.graphics.Color.Gray,
            baseText = androidx.compose.ui.graphics.Color.White,
            isFunctionKey = true,
        )!!
        assertEquals(0x4D / 255f, semiColors.first.alpha, 0.01f)

        // 2. 设为 0% 全透明底色且语音窗半透明：依然保持全透明
        val resolvedTransparent = resolveVoiceBarDeleteStyle(
            customStyle = mainStyle,
            isDark = false,
            delCustom = VoicePadSlotSkin(bgArgb = 0x00000000),
            barKeyCornerRadiusDp = null,
            opacity = 0.8f,
        )
        val transColors = resolvedTransparent.resolveSkinColors(
            "delete", isDark = false,
            baseBg = androidx.compose.ui.graphics.Color.Gray,
            baseText = androidx.compose.ui.graphics.Color.White,
            isFunctionKey = true,
        )!!
        assertEquals(0f, transColors.first.alpha, 0.005f)

        // 3. 50% 透明底色叠乘 50% 语音窗整体透明度 -> 约 25%
        val resolvedScaled = resolveVoiceBarDeleteStyle(
            customStyle = mainStyle,
            isDark = false,
            delCustom = VoicePadSlotSkin(bgArgb = 0x80FF0000.toInt()),
            barKeyCornerRadiusDp = 12f,
            opacity = 0.5f,
        )
        val scaledColors = resolvedScaled.resolveSkinColors(
            "delete", isDark = false,
            baseBg = androidx.compose.ui.graphics.Color.Gray,
            baseText = androidx.compose.ui.graphics.Color.White,
            isFunctionKey = true,
        )!!
        assertEquals(0.25f, scaledColors.first.alpha, 0.02f)
    }

    @Test
    fun barEnterOptionsIncludeContinuousVoiceLockAndRoundTrip() {
        assertTrue(FloatingVoiceBarEnterAction.LOCK_VOICE in FloatingVoiceBarEnterAction.TAP_OPTIONS)
        assertTrue(FloatingVoiceBarEnterAction.LOCK_VOICE in FloatingVoiceBarEnterAction.SWIPE_OPTIONS)
        assertEquals(
            FloatingVoiceBarEnterAction.LOCK_VOICE,
            FloatingVoiceBarEnterAction.fromId("lock_voice", FloatingVoiceBarEnterAction.ENTER),
        )
        val updated = FloatingVoicePadConfig()
            .withBarEnterAction(FloatingVoiceBarEnterTrigger.SWIPE_UP, FloatingVoiceBarEnterAction.LOCK_VOICE)
            .withBarEnterAction(FloatingVoiceBarEnterTrigger.TAP, FloatingVoiceBarEnterAction.LOCK_VOICE)
        assertEquals(FloatingVoiceBarEnterAction.LOCK_VOICE, updated.barEnterUpAction)
        assertEquals(FloatingVoiceBarEnterAction.LOCK_VOICE, updated.barEnterTapAction)
    }
}
