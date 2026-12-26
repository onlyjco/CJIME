package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.ui.theme.KeyShapes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** 全键盘、九键、笔画和分栏布局共用的空格交互。 */
@Composable
fun SpaceKeyButton(
    onClick: () -> Unit,
    backgroundColor: Color,
    textColor: Color,
    schemaName: String = "",
    modifier: Modifier = Modifier,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    isVoiceMode: Boolean = LocalKeyboardInputActions.current.isVoiceMode,
    voiceSticky: Boolean = LocalKeyboardInputActions.current.voiceSticky,
    isSttEnabled: Boolean = LocalKeyboardInputActions.current.isSttEnabled,
    onVoiceModeChange: ((Boolean) -> Unit)? = LocalKeyboardInputActions.current.onVoiceModeChange,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    fontSize: TextUnit = 14.sp,
    isEnglish: Boolean = schemaName == "英文" || schemaName.equals("English", ignoreCase = true),
) {
    val settings = LocalKeyboardInputPreferences.current
    val actions = LocalKeyboardInputActions.current
    val onMove by rememberUpdatedState(actions.onCursorMove)
    val onMoveVertical by rememberUpdatedState(actions.onCursorMoveVertical)
    val onCursorMode by rememberUpdatedState(actions.onCursorModeChange)
    val onVoiceToggle by rememberUpdatedState(actions.onVoiceToggle)
    val onVoiceHoldStart by rememberUpdatedState(actions.onVoiceHoldStart)
    val onVoiceHoldEnd by rememberUpdatedState(actions.onVoiceHoldEnd)
    val onVoiceHoldCancel by rememberUpdatedState(actions.onVoiceHoldCancel)
    val onVoiceNormalLock by rememberUpdatedState(actions.onVoiceNormalLock)
    val onVoiceContinuousLock by rememberUpdatedState(actions.onVoiceContinuousLock)
    val hasActiveComposition by rememberUpdatedState(actions.hasActiveComposition)
    val voiceOn by rememberUpdatedState(isVoiceMode)
    val holdAction = settings.effectiveSpaceHold
    val cursorUnitPx = rememberCursorUnitPx()
    // 滑到左右两把锁上锁定（SpaceVoiceLock）：键盘外没有提供时为 null，长按说话照旧、不能锁定。
    val voiceLock = LocalSpaceVoiceLock.current
    DisposableEffect(Unit) { onDispose {
        onCursorMode?.invoke(false)
        voiceLock?.holding = false
        voiceLock?.armed = false
        voiceLock?.side = 0
        voiceLock?.cancelShown = false
        voiceLock?.cancelArmed = false
    } }
    // 空格在 Compose 根里的左上角：手指位置换算到根坐标，和锁按钮比。只在手势里读，不触发重组。
    val spaceOrigin = remember { floatArrayOf(0f, 0f) }
    // 这个空格自己在根里的范围：开始按住说话时才交给锁（别的布局里也有空格，平时不去改共用的那一份）。
    var spaceBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val currentClick by rememberUpdatedState(onClick)
    val currentPress by rememberUpdatedState(onPress)
    val currentRelease by rememberUpdatedState(keyReleaseOrShared(onRelease, onPress != null))
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    var pressed by remember { mutableStateOf(false) }
    var cursorActive by remember { mutableStateOf(false) }
    // 键缝动效：空格真的输入了、移光标走了一格时告诉光层（关着时这些调用什么都不做）。
    val gapLightTrigger = remember { KeyGapLightTrigger() }
    // 按住空格说话且开了「上滑取消」：键面写「上滑取消」；手指上滑过线后变成删除色、写「松手取消」。
    var voiceHolding by remember { mutableStateOf(false) }
    var voiceCancelArmed by remember { mutableStateOf(false) }
    // 手指往上走了多少（0 = 还在空格上，1 = 到取消线）：删除色跟着一点点涨上来，看得出再往上就要取消了。
    var voiceCancelPull by remember { mutableFloatStateOf(0f) }
    // 这次长按开了语音：空格从按住处铺开一层强调色、写「正在听…」、麦克风随音量起伏（用户 11-20：长按后看不出进没进语音）。
    var voiceHoldStarted by remember { mutableStateOf(false) }
    var voiceHoldX by remember { mutableFloatStateOf(0f) }
    val frostedGlass = settings.frostedGlass
    // 上滑取消的提示只在麦克风真开着时显示（语音总开关关着时长按不会开麦）。
    val showVoiceCancel = voiceHolding && isVoiceMode
    // 已锁定、还在听：空闲时显示「点按结束」；若正在手打组词/有候选，则恢复普通空格外观且点按优先选词。
    val voiceLocked = voiceLock?.locked == true && isVoiceMode && !actions.hasActiveComposition()
    // 进入语音的样子同样只在麦克风真开着时出现：总开关关着、输入框不许语音时不假装在听。
    val showVoiceHold = (voiceHoldStarted || voiceLocked) && isVoiceMode
    var showModelLoading by remember { mutableStateOf(false) }
    LaunchedEffect(showVoiceHold, actions.voiceModelLoading) {
        if (showVoiceHold && actions.voiceModelLoading) {
            delay(com.kingzcheung.xime.speech.VOICE_MODEL_LOADING_DEBOUNCE_MS)
            showModelLoading = true
        } else {
            showModelLoading = false
        }
    }
    val visualPressed = pressed && !showVoiceHold
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val customSkin = customStyle.resolveSkinColors("space", customStyleDark, backgroundColor, textColor)
    val spaceCorner = if (KeyShapes.current.isSeamless) 0.dp else customStyle.resolveCornerRadius("space", LocalKeyCornerRadius.current)
    val spacePadding = customStyle.resolveVisualPadding("space", scaledKeyVisualPadding())
    val effectiveSpaceBase = customSkin?.first ?: backgroundColor
    val shadow = remember(shadowEnabled, shadowElevation, spaceCorner, KeyShapes.current, density, effectiveSpaceBase, frostedGlass.enabled) {
        if (shadowEnabled && !frostedGlass.enabled && !KeyShapes.current.isSeamless && effectiveSpaceBase.alpha > 0.01f) Modifier.drawBehind {
            drawRoundRect(crispShadowColor(effectiveSpaceBase), topLeft = Offset(0f, shadowElevation.toPx()),
                size = size, cornerRadius = CornerRadius(com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(spaceCorner).toPx()))
        } else Modifier
    }
    val spaceHasCustomBg = customSkin != null && customStyle.hasExplicitBgOverride("space", customStyleDark)
    val keyFill = if (spaceHasCustomBg) {
        customSkinStateFill(customSkin.first, customSkin.second, isPressed = visualPressed, useAlphaFade = true)
    } else frostedKeyColor(
        backgroundColor, textColor, frostedGlass,
        legacyStateColor = if (visualPressed) backgroundColor.copy(alpha = 0.7f) else backgroundColor,
        pressed = visualPressed,
    )
    // 锁按钮跟着麦克风真开着才浮出来（按住说话、但麦没开起来时不出锁）；只由开始这次说话的这个空格去写。
    // 开了上滑取消时中间的取消按钮一起浮出，过线时跟空格一起变红。
    SideEffect {
        if (voiceHoldStarted && voiceLock != null) {
            voiceLock.holding = isVoiceMode
            voiceLock.cancelShown = showVoiceCancel
            voiceLock.cancelArmed = showVoiceCancel && voiceCancelArmed
        }
    }
    // 手指在锁按钮上：松手就锁定。和锁按钮「到位」的样子同一个条件。
    val showVoiceLockArmed = voiceHoldStarted && voiceLock?.lockReady == true
    // 锁定后这句结束了（点麦克风停、发送后没接着听、离开输入框）：稍等一下再解除，发送后接着听时锁定的样子不闪掉。
    LaunchedEffect(isVoiceMode, voiceLock?.locked) {
        if (!isVoiceMode && voiceLock?.locked == true) {
            delay(SPACE_VOICE_LOCK_RELEASE_MS)
            if (!voiceOn) voiceLock?.locked = false
        }
    }
    val accentColor = com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current?.accent
        ?: androidx.compose.material3.MaterialTheme.colorScheme.primary
    // 用删除键上滑清空同一套删除色，任何主题、玻璃下都认得出：往上滑时先淡淡透出，过线 0.14 秒涨满；
    // 滑回来退掉，松手取消时随键面一起淡出。
    val cancelTarget = when {
        !showVoiceCancel -> 0f
        voiceCancelArmed -> 1f
        else -> VOICE_CANCEL_PREVIEW * voiceCancelPull
    }
    val cancelProgress by animateFloatAsState(cancelTarget, tween(when {
        !showVoiceCancel -> VOICE_HOLD_FADE_MS
        voiceCancelArmed -> VOICE_CANCEL_ARM_MS
        else -> VOICE_CANCEL_FOLLOW_MS
    }), label = "voiceCancel")
    val cancelColors = if (cancelProgress > 0f) keyFlickFeedbackColors(keyFill, textColor,
        accentColor, KeyFlickFeedback.DELETE, cancelProgress, frostedGlass.enabled) else null
    // 音量（0~1，没在听时 0）：只在绘制时读，音量变了只重画不重组。
    val voiceLevel = LocalKeyGapLightVoice.current
    // 换语言后空格先写语言名再淡成图标（用户 11-09，像 iOS）；只在平时不写语言名时出现。
    // 首帧通过 peekAlpha 同步拿到初始不透明度，且合并 observe 与动画协程，消除中英/布局切换前先闪空格标的问题。
    val displayName = schemaName.replace("拼音九键", "拼音")
    val languageFlash = SpaceLanguageFlash.current
    val initialFlashAlpha = SpaceLanguageFlash.peekAlpha(
        languageFlash,
        displayName,
        android.os.SystemClock.uptimeMillis(),
    )
    val flashAlpha = remember(languageFlash, displayName) { Animatable(initialFlashAlpha) }
    LaunchedEffect(languageFlash, displayName) {
        val now = android.os.SystemClock.uptimeMillis()
        SpaceLanguageFlash.observe(displayName, now)
        val activeFlash = SpaceLanguageFlash.current
        val start = SpaceLanguageFlash.alpha(activeFlash, displayName, now)
        flashAlpha.snapTo(start)
        if (start <= 0f || activeFlash == null) return@LaunchedEffect
        val holdLeft = activeFlash.startMs + SpaceLanguageFlash.HOLD_MS - now
        if (holdLeft > 0L) delay(holdLeft)
        val fadeLeft = activeFlash.startMs + SpaceLanguageFlash.HOLD_MS + SpaceLanguageFlash.FADE_MS -
            android.os.SystemClock.uptimeMillis()
        flashAlpha.animateTo(0f, tween(fadeLeft.coerceIn(1L, SpaceLanguageFlash.FADE_MS).toInt(), easing = LinearEasing))
    }
    val flashVisible by remember(flashAlpha) { derivedStateOf { flashAlpha.value > 0f } }
    val spaceCustomStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val spaceCustomDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val spaceImgFile = spaceCustomStyle.resolveKeyImageFile("space", spaceCustomDark)
    val spaceImgAspect = if (spaceBounds.height > 1f) {
        spaceBounds.width / spaceBounds.height
    } else {
        com.kingzcheung.xime.settings.StudioSkinImageManager.defaultKeySkinAspect("space")
    }
    val spaceImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(
        spaceImgFile,
        com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY_WIDE,
        crop = spaceCustomStyle.resolveKeyImageCrop("space", spaceCustomDark),
        targetAspect = spaceImgAspect,
    )
    val spaceImgAlpha = spaceCustomStyle.resolveKeyImageAlpha("space", spaceCustomDark)
    val spaceUnifiedOverlayImage = rememberUnifiedKeyOverlayImage(spaceCustomStyle, spaceCustomDark, "space")
    val spaceUnifiedOverlayAlpha = spaceCustomStyle.resolveUnifiedKeyOverlayAlpha()
    val spaceLayeredSingleKeyBg = spaceCustomStyle.resolveUnifiedLayeredSingleKeyBg("space", spaceCustomDark, backgroundColor)
    val spaceStroke by rememberUpdatedState(LocalSpaceStrokeController.current)
    val ctrlTargets = LocalShiftSlideTargets.current
    val dragSpace = LocalKeyDragSpace.current
    val spaceCtrlToken = remember { Any() }
    var spaceDragBounds by remember { mutableStateOf(Rect.Zero) }
    val spaceCtrlBinding = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveBinding("space", settings.ctrlBindings)
    val spaceCtrlEnabled by rememberUpdatedState(spaceCtrlBinding != com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE)
    val spaceCtrlFace = if (ctrlTargets?.ctrlFaces == true && spaceCtrlEnabled) {
        com.kingzcheung.xime.keyboard.CtrlShortcuts.faceLabel(spaceCtrlBinding)
    } else null
    DisposableEffect(ctrlTargets) { onDispose { ctrlTargets?.remove(spaceCtrlToken) } }
    SideEffect {
        if (spaceCtrlEnabled && spaceDragBounds != Rect.Zero) {
            ctrlTargets?.putSpace(spaceCtrlToken, spaceDragBounds)
        } else {
            ctrlTargets?.remove(spaceCtrlToken)
        }
    }
    var spaceCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    BoxWithConstraints(
        modifier.fillMaxSize().testTag("space-key")
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = if (voiceOn) "结束语音输入" else "空格"
                onClick { currentClick(); true }
                if (holdAction == SpaceHoldAction.VOICE_TOGGLE) {
                    onLongClick { onVoiceToggle?.invoke(); true }
                }
            }
            .onGloballyPositioned {
                spaceCoords = it
                it.positionInRoot().let { p -> spaceOrigin[0] = p.x; spaceOrigin[1] = p.y }
                spaceBounds = it.boundsInRoot()
                spaceDragBounds = if (dragSpace.card == null) spaceBounds else dragSpace.bounds(it)
            }
            .pointerInput(holdAction, settings.spaceSwipeCursor, settings.cursorStepDp, settings.cursorSwipeLines, cursorUnitPx, settings.spaceHoldDelayMs) {
                val step = settings.cursorStepDp * cursorUnitPx
                val tapTolerance = maxOf(viewConfiguration.touchSlop, 24.dp.toPx())
                val tapCancelTolerance = maxOf(tapTolerance * 2f, 48.dp.toPx())
                val swipeCursorSlop = maxOf(viewConfiguration.touchSlop, 16.dp.toPx())
                val strokeFallbackSpan = 36.dp.toPx()
                val verticalStrokeSlop = maxOf(viewConfiguration.touchSlop, 12.dp.toPx())
                val horizontalStrokeSlop = maxOf(viewConfiguration.touchSlop * 2f, 20.dp.toPx())
                val strokePoints = ArrayList<Offset>()
                fun appendStrokePoint(point: Offset) {
                    strokePoints.add(point)
                    spaceCoords?.takeIf { it.isAttached }?.localToRoot(point)?.let { rootPt ->
                        spaceStroke?.onInkPoint?.invoke(rootPt)
                    }
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    pressed = true
                    // 刚移完光标的这一下不输入空格，也就不该有按键音和振动（按住照常进入移动光标）。
                    val guarded = SpaceAfterCursorGuard.blocksSpace(down.uptimeMillis)
                    if (!guarded) currentPress?.invoke()
                    // 已锁定在听且当前无未上屏组词：这一下（点或按住都算）就是结束，松手结束并上屏，不输入空格、不再长按。
                    // 若正在手打组词/有候选，则走普通空格上屏候选，不断开连续语音锁定。
                    val endsLock = voiceLock?.locked == true && voiceOn && !hasActiveComposition()
                    var held = false
                    var movedBeforeHold = false
                    var cancelledByFarDrag = false
                    var drawingStroke = false
                    var maxStrokeOffsetX = 0f
                    var maxStrokeOffsetY = 0f
                    // 按住说话（用户 10-30：长按开了语音松手不停，和点麦克风是两回事）：这次长按开的语音，松手就结束并上屏。
                    var startedVoice = false
                    var voiceStartedAtEventMs = 0L
                    var voiceReleasedAtEventMs = 0L
                    var lastX = down.position.x
                    var lastY = down.position.y
                    val cursorSteps = CursorStepAccumulator(step)
                    // A line is a much larger edit than a character. Keep its threshold
                    // independent of fast horizontal settings; coalesced events never skip rows.
                    val verticalSteps = CursorStepAccumulator(maxOf(48f * cursorUnitPx, step * 5f))
                    val timer = scope.launch {
                        if (endsLock) return@launch
                        delay(settings.spaceHoldDelayMs)
                        held = true
                        // 空格长按激活语音统一交由 onVoiceHoldStart 触发 FeedbackManager 长按振动，避免绕过机型适配/自定义强度或重复振动。
                        if (holdAction != SpaceHoldAction.VOICE_TOGGLE || voiceOn || onVoiceHoldStart == null) {
                            view.performKeyboardHaptic(android.view.HapticFeedbackConstants.LONG_PRESS)
                        }
                        when (holdAction) {
                            SpaceHoldAction.CURSOR -> {
                                cursorActive = true
                                gapLightTrigger.cursorAt(lastX)
                                SpaceCursorShift.begin()
                                CursorLineMetrics.request()
                                onCursorMode?.invoke(true)
                            }
                            SpaceHoldAction.REPEAT -> while (true) { currentClick(); delay(70L) }
                            SpaceHoldAction.VOICE_TOGGLE -> {
                                // 工具栏麦克风已经在听时，长按只把它结束，松手不再动。
                                startedVoice = !voiceOn
                                if (startedVoice) {
                                    voiceStartedAtEventMs = down.uptimeMillis + settings.spaceHoldDelayMs
                                    (onVoiceHoldStart ?: onVoiceToggle)?.invoke()
                                } else onVoiceToggle?.invoke()
                                voiceHolding = startedVoice
                                if (startedVoice) { voiceHoldX = lastX; voiceHoldStarted = true; voiceLock?.space = spaceBounds }
                            }
                        }
                    }
                    // 和字母键排同一队（[KeyPressOrder]）：空格还按着、后按的键先抬手出字时，这一下还是点按就先输入空格
                    // （以前字母先进了正在打的拼音，空格后到），之后只等手指抬起。
                    var settled = false
                    var releasedNaturally = false
                    val press = KeyPressOrder.begin {
                        if (!settled && !endsLock && !guarded && !held && !movedBeforeHold && !cursorActive) {
                            settled = true
                            timer.cancel()
                            gapLightTrigger.tap()
                            if (!(spaceCtrlEnabled && ctrlTargets?.ctrlSpace() == true)) {
                                currentClick()
                            }
                        }
                    }
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (settled) {
                                change.consume()
                                if (!change.pressed) break
                                continue
                            }
                            if (change.isConsumed) break
                            if (held && holdAction == SpaceHoldAction.REPEAT &&
                                (change.position.x < 0f || change.position.x > size.width ||
                                    change.position.y < 0f || change.position.y > size.height)) break
                            val dx = change.position.x - lastX
                            lastX = change.position.x
                            val dy = change.position.y - lastY
                            lastY = change.position.y
                            // 滑到左右任一把浮起来的锁上（弧线以内）：松手锁定。那里不算上滑取消。
                            var lockArmed = false
                            var onCancelButton = false
                            if (startedVoice && voiceLock != null) {
                                val inRoot = Offset(spaceOrigin[0] + change.position.x, spaceOrigin[1] + change.position.y)
                                val side = voiceLock.zoneSide(inRoot)
                                lockArmed = spaceVoiceLockArmed(side != 0, released = !change.pressed,
                                    wasArmed = voiceLock.armed)
                                // 抬手那一下偏出去：还算刚才那一把。
                                voiceLock.side = if (side != 0) side else if (lockArmed) voiceLock.side else 0
                                onCancelButton = voiceLock.cancelButtonContains(inRoot)
                                if (lockArmed != voiceLock.armed) {
                                    voiceLock.armed = lockArmed
                                    if (lockArmed && voiceLock.holding) view.performKeyboardHaptic(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                }
                            }
                            // 上滑取消：手指高过空格顶边一个键高（或在中间的取消按钮上）才算，左右挪不管；滑回来就恢复松手上屏。
                            if (voiceHolding) {
                                voiceCancelPull = if (lockArmed) 0f else (-change.position.y / size.height).coerceIn(0f, 1f)
                                val armed = spaceVoiceCancelArmed(lockArmed, change.position.y, size.height.toFloat(), onCancelButton)
                                if (armed != voiceCancelArmed) {
                                    voiceCancelArmed = armed
                                    if (armed) view.performKeyboardHaptic(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                }
                            }
                            // 拇指点空格常带几毫米横移：在约 4 mm 内仍算一次点击（三星、Gboard 偏移 3.6 mm 仍上屏）；
                            // 有候选可做笔画筛选时，滑动超过 touchSlop 即停掉长按计时，达到纵向 8dp / 横向 16dp 即进入画笔模式，
                            // 避免较矮的空格条或稍微慢一点的起笔被点击容差或 0.2s 长按吞掉。
                            val canStroke = spaceStroke?.canTrigger?.invoke() == true
                            val offsetX = abs(change.position.x - down.position.x)
                            val offsetY = abs(change.position.y - down.position.y)
                            if (offsetX > maxStrokeOffsetX) maxStrokeOffsetX = offsetX
                            if (offsetY > maxStrokeOffsetY) maxStrokeOffsetY = offsetY
                            val canSwipeCursor = settings.spaceSwipeCursor && !endsLock && !canStroke && !voiceHolding && !drawingStroke
                            val horizontalCursorSwipe = canSwipeCursor && offsetX > swipeCursorSlop && offsetX >= offsetY * 1.4f
                            var enteredSwipeCursor = false
                            if (!held && (offsetX > tapCancelTolerance || offsetY > tapCancelTolerance || change.position.y < -size.height.toFloat())) {
                                cancelledByFarDrag = true
                            }
                            if (!held && canStroke && (offsetX > viewConfiguration.touchSlop || offsetY > viewConfiguration.touchSlop)) {
                                timer.cancel()
                            }
                            val movedEnough = if (canStroke) {
                                offsetY > verticalStrokeSlop || offsetX > horizontalStrokeSlop
                            } else {
                                offsetX > tapTolerance || offsetY > tapTolerance
                            }
                            if (!held && !movedBeforeHold && horizontalCursorSwipe) {
                                movedBeforeHold = true
                                enteredSwipeCursor = true
                                timer.cancel()
                                pressed = false
                                cursorActive = true
                                SpaceCursorShift.begin()
                                CursorLineMetrics.request()
                                onCursorMode?.invoke(true)
                                view.performKeyboardHaptic(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                gapLightTrigger.cursorAt(change.position.x)
                            } else if (!held && !movedBeforeHold && movedEnough) {
                                movedBeforeHold = true
                                timer.cancel()
                                // 候选栏未展开且存在候选词或组词态时，从空格滑动起笔触发笔画筛选。
                                if (canStroke) {
                                    drawingStroke = true
                                    pressed = false
                                    strokePoints.clear()
                                    spaceStroke?.onDrawingChanged?.invoke(true)
                                    spaceStroke?.onInkPoint?.invoke(null)
                                    appendStrokePoint(down.position)
                                    change.historical.forEach { appendStrokePoint(it.position) }
                                    appendStrokePoint(change.position)
                                }
                            } else if (drawingStroke) {
                                change.historical.forEach { appendStrokePoint(it.position) }
                                appendStrokePoint(change.position)
                            }
                            if (cursorActive) {
                                cursorSteps.stepPx = lineCursorStepPx(view.rootView.width / 2f, settings.cursorSwipeLines,
                                    CursorLineMetrics.charsPerLine, step, cursorUnitPx)
                                val moveDx = if (enteredSwipeCursor) change.position.x - down.position.x else dx
                                val steps = cursorSteps.move(moveDx)
                                gapLightTrigger.cursorAt(change.position.x)
                                if (steps != 0) gapLightTrigger.cursorStep()
                                if (steps != 0) onMove?.invoke(steps)
                                val rows = verticalSteps.move(dy).coerceIn(-1, 1)
                                if (rows != 0) onMoveVertical?.invoke(rows)
                                if (steps != 0 || rows != 0) SpaceAfterCursorGuard.mark(change.uptimeMillis)
                            }
                            change.consume()
                            if (!change.pressed) {
                                releasedNaturally = true
                                voiceReleasedAtEventMs = change.uptimeMillis
                                if (drawingStroke) {
                                    val ch = classifyCandidateStroke(strokePoints, density.density)
                                    spaceStroke?.onInkPoint?.invoke(null)
                                    spaceStroke?.onDrawingChanged?.invoke(false)
                                    drawingStroke = false
                                    strokePoints.clear()
                                    if (ch != null) {
                                        spaceStroke?.onStrokeTriggered?.invoke(ch)
                                    } else if (!guarded && !endsLock && !cancelledByFarDrag &&
                                        maxStrokeOffsetX <= strokeFallbackSpan && maxStrokeOffsetY <= strokeFallbackSpan &&
                                        (change.uptimeMillis - down.uptimeMillis) <= 280L) {
                                        // 笔画筛选开启时若拇指点空格轻微漂移误入画笔态、但未画出有效笔画，仍兜底当点按上屏候选，避免吞空格。
                                        KeyPressOrder.settleOlderThan(press)
                                        gapLightTrigger.tap()
                                        if (!(spaceCtrlEnabled && ctrlTargets?.ctrlSpace() == true)) {
                                            currentClick()
                                        }
                                    }
                                } else {
                                    // 比空格早按下、还没抬的键先出字（按着最后一个字母就点了空格）。
                                    KeyPressOrder.settleOlderThan(press)
                                    if (endsLock) {
                                        voiceLock?.locked = false
                                        onVoiceHoldEnd?.invoke()
                                    } else if (!held && !cursorActive && !cancelledByFarDrag && !guarded) {
                                        // 未进入长按模式时，拇指点空格后向发送/回车方向轻微带偏（未远离取消阈值）仍应正常上屏候选，避免有震动却吞空格。
                                        gapLightTrigger.tap()
                                        if (!(spaceCtrlEnabled && ctrlTargets?.ctrlSpace() == true)) {
                                            currentClick()
                                        }
                                    }
                                }
                                break
                            }
                        }
                    } finally {
                        if (drawingStroke) {
                            spaceStroke?.onInkPoint?.invoke(null)
                            spaceStroke?.onDrawingChanged?.invoke(false)
                            drawingStroke = false
                            strokePoints.clear()
                        }
                        KeyPressOrder.end(press)
                        if (cursorActive) {
                            SpaceAfterCursorGuard.mark(android.os.SystemClock.uptimeMillis())
                            SpaceCursorShift.end()
                        }
                        gapLightTrigger.cursorEnd()
                        timer.cancel()
                        if (startedVoice) {
                            val lockNow = releasedNaturally && voiceLock?.lockReady == true
                            val voiceHeldMs = if (voiceReleasedAtEventMs >= voiceStartedAtEventMs) {
                                voiceReleasedAtEventMs - voiceStartedAtEventMs
                            } else 0L
                            val releasedTooSoon = releasedNaturally && voiceHolding && !lockNow &&
                                voiceStartedAtEventMs > 0L && voiceHeldMs < SPACE_VOICE_MIN_HOLD_MS
                            // 松手时记一笔（只记状态，不记文字）：再有人说「动画到了松手没锁上」，日志里看得出卡在哪一项。
                            com.kingzcheung.xime.util.FileLogger.i("SpaceVoiceLock", "release natural=$releasedNaturally armed=${voiceLock?.armed} side=${voiceLock?.side} " +
                                "holding=${voiceLock?.holding} voiceOn=$voiceOn lock=$lockNow cancel=${voiceHolding && voiceCancelArmed} tooSoon=$releasedTooSoon heldMs=$voiceHeldMs")
                            when {
                                !releasedNaturally -> (onVoiceHoldCancel ?: onVoiceHoldEnd)?.invoke()
                                // 锁定：左锁普通锁定（绝不触发连续语音），右锁开启当次连续语音并锁定。
                                lockNow -> {
                                    val lockedContinuous = (voiceLock?.side ?: 0) > 0
                                    voiceLock?.locked = true
                                    if (lockedContinuous) onVoiceContinuousLock?.invoke()
                                    else onVoiceNormalLock?.invoke()
                                    view.performKeyboardHaptic(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                }
                                voiceHolding && voiceCancelArmed -> (onVoiceHoldCancel ?: onVoiceHoldEnd)?.invoke()
                                releasedTooSoon -> {
                                    android.widget.Toast.makeText(view.context, "按住时间太短，已取消语音", android.widget.Toast.LENGTH_SHORT).show()
                                    (onVoiceHoldCancel ?: onVoiceHoldEnd)?.invoke()
                                }
                                else -> onVoiceHoldEnd?.invoke()
                            }
                        }
                        voiceLock?.holding = false
                        voiceLock?.armed = false
                        voiceLock?.side = 0
                        voiceLock?.cancelShown = false
                        voiceLock?.cancelArmed = false
                        voiceHolding = false
                        voiceCancelArmed = false
                        voiceCancelPull = 0f
                        voiceHoldStarted = false
                        pressed = false
                        cursorActive = false
                        onCursorMode?.invoke(false)
                        if (!guarded) currentRelease?.invoke()
                    }
                }
            }
            .padding(spacePadding)
            .keyGlow(
                Modifier.then(shadow)
                    .clip(com.kingzcheung.xime.ui.theme.keyCapShape(spaceCorner))
                    .background(cancelColors?.background ?: keyFill)
                    .then(if (cancelColors == null) {
                        Modifier.drawKeyCapSkinImage(
                            unifiedOverlayImage = spaceUnifiedOverlayImage,
                            unifiedOverlayAlpha = spaceUnifiedOverlayAlpha,
                            singleKeyImage = spaceImg,
                            singleKeyAlpha = spaceImgAlpha,
                            isPressed = pressed,
                            singleKeyBgOverlay = spaceLayeredSingleKeyBg,
                            singleKeyCrop = spaceCustomStyle.resolveKeyImageCrop("space", spaceCustomDark),
                        )
                    } else Modifier),
                applyMaterial = spaceUnifiedOverlayImage != null || spaceImg != null || (cancelColors?.background ?: effectiveSpaceBase).alpha > 0.01f,
                // 键缝动效：空格真的输入了一下，一块光从空格往上走到顶边；按住移光标时色块跟着手指。
                gapLight = GapLightKind.RISE, gapLightTrigger = gapLightTrigger,
                gapLightPadding = spacePadding,
            ),
        contentAlignment = Alignment.Center
    ) {
        val activeSpaceStyle = customStyle.isActive
        val customLabel = if (activeSpaceStyle) {
            (if (isEnglish) customStyle.customEnglishSpaceLabel else customStyle.customSpaceLabel)?.takeIf { it.isNotEmpty() }
        } else null
        val customBlankLabel = customLabel != null && customLabel.isBlank()
        val effectiveLabelText = if (customBlankLabel) "" else (customLabel ?: displayName)
        val showSpaceIcon = if (activeSpaceStyle) customStyle.showSpaceIcon else true
        val iconSize = keyIconSizeDp(maxWidth.value, maxHeight.value)
        val labelHeight = if (showSpaceIcon) (maxHeight.value - iconSize).coerceAtLeast(1f) else maxHeight.value.coerceAtLeast(1f)
        val labelSize = minOf(keyLabelSizeSp(effectiveLabelText, 10f,
            maxWidth.value, maxHeight.value, density.fontScale, settings.keyTextScale),
            labelHeight / (density.fontScale * 1.35f)).coerceAtLeast(1f)
        // 闪示时语言名独占这块键，不用给图标让高度。
        val flashSize = minOf(keyLabelSizeSp(displayName, 12f,
            maxWidth.value, maxHeight.value, density.fontScale, settings.keyTextScale),
            maxHeight.value / (density.fontScale * 1.4f)).coerceAtLeast(1f)
        if (showVoiceHold) {
            val hintSize = (maxHeight.value * 0.32f / density.fontScale).coerceIn(9f, 16f)
            val color = cancelColors?.foreground ?: textColor
            // 不使用 graphicsLayer alpha 离屏层，避免麦克风外圈采样光晕在出现瞬间被 Row 边界裁切。
            Row(Modifier.semantics { contentDescription = "空格，正在语音输入" },
                verticalAlignment = Alignment.CenterVertically) {
                VoiceHoldMic(lerp(accentColor, color, cancelProgress), (hintSize * 1.3f).dp, voiceLevel)
                if (voiceLocked && !voiceHoldStarted) {
                    Spacer(Modifier.width(2.dp))
                    // 锁身重、锁梁细：按外框居中看着偏下，和锁按钮一样按视觉重心往上提一点。
                    Icon(Icons.Default.Lock, contentDescription = null, tint = color,
                        modifier = Modifier.size((hintSize * 0.95f).dp)
                            .offset(y = -(hintSize * 0.95f * SPACE_VOICE_LOCK_ICON_LIFT).dp).testTag("space-voice-lock-icon"))
                }
                if (this@BoxWithConstraints.maxWidth.value >= hintSize * density.fontScale * 4.6f + hintSize * 1.3f + 8f) {
                    Spacer(Modifier.width(4.dp))
                    Text(when {
                        voiceLocked && !voiceHoldStarted -> "点按结束"
                        showVoiceLockArmed && (voiceLock?.side ?: 0) > 0 -> "松手连续"
                        showVoiceLockArmed -> "松手锁定"
                        showVoiceCancel && voiceCancelArmed -> "松手取消"
                        showVoiceCancel -> "上滑取消"
                        showModelLoading -> com.kingzcheung.xime.speech.VOICE_MODEL_LOADING_SHORT
                        else -> "正在听…"
                    }, color = color,
                        fontSize = hintSize.sp, lineHeight = (hintSize * 1.2f).sp, maxLines = 1, softWrap = false,
                        fontFamily = AppFonts.keyFontFamily,
                        modifier = Modifier.testTag(if (showVoiceCancel) "space-voice-cancel-hint" else "space-voice-hold-hint"))
                }
            }
        } else if (cursorActive) {
            SpaceCursorHint(customSkin?.second ?: textColor, maxWidth.value, maxHeight.value, density.fontScale, !settings.hideFunctionKeyHints)
        } else if (spaceCtrlFace != null) {
            val ctrlSize = minOf(
                keyLabelSizeSp(spaceCtrlFace, 13f,
                    maxWidth.value, maxHeight.value, density.fontScale, settings.keyTextScale),
                maxHeight.value / (density.fontScale * 1.45f),
            ).coerceAtLeast(10f)
            Box(Modifier.semantics { contentDescription = "Ctrl 空格：$spaceCtrlFace" }, contentAlignment = Alignment.Center) {
                Text(
                    text = spaceCtrlFace,
                    color = customSkin?.second ?: textColor,
                    fontSize = ctrlSize.sp,
                    lineHeight = (ctrlSize * 1.2f).sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        } else {
            val effectiveIconColor = customSkin?.second ?: textColor
            val hideSpaceLabel = customBlankLabel
            val studioTypo = customStyle.activeTypography()
            val spaceColorFont = AppFonts.keyFontIsColor
            val spaceColorFontPreserve = spaceColorFont && !studioTypo.overrideColorFont
            val spaceColorFontMonochrome = spaceColorFont && studioTypo.overrideColorFont
            val spaceTextDrawColor = when {
                spaceColorFontPreserve -> textColor
                spaceColorFontMonochrome -> effectiveIconColor.copy(alpha = 1f)
                else -> effectiveIconColor
            }
            val showStationaryLabel = !hideSpaceLabel && if (customLabel != null) {
                true
            } else {
                !settings.hideFunctionKeyHints && SpaceLanguageFlash.isLanguageName(displayName) && (labelSize >= 6f || !showSpaceIcon)
            }
            if (showStationaryLabel) {
                if (showSpaceIcon) {
                    val scaledSpaceLabel = labelSize * (studioTypo.keyTextScale ?: 1f)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(effectiveLabelText, color = spaceTextDrawColor,
                            fontSize = scaledSpaceLabel.sp, lineHeight = (scaledSpaceLabel * 1.2f).sp, maxLines = 1, softWrap = false,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            fontWeight = studioTypo.keyWeightOr(androidx.compose.ui.text.font.FontWeight.Normal),
                            fontFamily = AppFonts.keyFontFamily,
                            modifier = Modifier.colorFontTint(effectiveIconColor, spaceColorFontMonochrome))
                        Icon(Icons.Default.SpaceBar, contentDescription = "空格", tint = effectiveIconColor,
                            modifier = Modifier.size(iconSize.dp))
                    }
                } else {
                    val soloLabelSize = minOf(
                        keyLabelSizeSp(effectiveLabelText, 12f,
                            maxWidth.value, maxHeight.value, density.fontScale, settings.keyTextScale),
                        maxHeight.value / (density.fontScale * 1.4f),
                    ).coerceAtLeast(1f) * (studioTypo.keyTextScale ?: 1f)
                    Box(Modifier.semantics { contentDescription = "空格" }, contentAlignment = Alignment.Center) {
                        Text(effectiveLabelText, color = spaceTextDrawColor,
                            fontSize = soloLabelSize.sp, lineHeight = (soloLabelSize * 1.2f).sp, maxLines = 1, softWrap = false,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            fontWeight = studioTypo.keyWeightOr(androidx.compose.ui.text.font.FontWeight.Normal),
                            fontFamily = AppFonts.keyFontFamily,
                            modifier = Modifier.colorFontTint(effectiveIconColor, spaceColorFontMonochrome))
                    }
                }
            } else Box(Modifier.semantics { contentDescription = "空格" }, contentAlignment = Alignment.Center) {
                // 键太矮时方案名会被压成看不清的小点，这时只留空格图标；用户关闭空格图标或输入空白自定义文字时不渲染文字。
                if (showSpaceIcon) {
                    Icon(Icons.Default.SpaceBar, contentDescription = "空格", tint = effectiveIconColor,
                        modifier = Modifier.size(iconSize.dp).graphicsLayer { alpha = if (hideSpaceLabel) 1f else 1f - flashAlpha.value })
                }
                if (flashVisible && !hideSpaceLabel) {
                    val scaledFlash = flashSize * (studioTypo.keyTextScale ?: 1f)
                    Text(displayName, color = spaceTextDrawColor,
                        fontSize = scaledFlash.sp, lineHeight = (scaledFlash * 1.2f).sp, maxLines = 1, softWrap = false,
                        fontWeight = studioTypo.keyWeightOr(androidx.compose.ui.text.font.FontWeight.Normal),
                        fontFamily = AppFonts.keyFontFamily,
                        modifier = Modifier
                            .testTag("space-language-flash")
                            .graphicsLayer { alpha = flashAlpha.value }
                            .colorFontTint(effectiveIconColor, spaceColorFontMonochrome))
                }
            }
        }
    }
}

/** 长按空格触发语音后不足此时长即松手，视为误触秒松静默取消，避免在线插件报空录音错误。 */
private const val SPACE_VOICE_MIN_HOLD_MS = 280L
private const val VOICE_HOLD_SPREAD_MS = 280
private const val VOICE_HOLD_FADE_MS = 150
/** 锁定的这句结束后多久解除锁定：发送后接着听（连续语音，0.5 秒后开麦）时锁定的样子接得上。 */
private const val SPACE_VOICE_LOCK_RELEASE_MS = 1500L
/** 还没到取消线时删除色最多涨到几成：看得出在往取消走，又和过线后的满色分得开。 */
private const val VOICE_CANCEL_PREVIEW = 0.4f
private const val VOICE_CANCEL_ARM_MS = 140
private const val VOICE_CANCEL_FOLLOW_MS = 60

/** 按住空格说话时键面上的麦克风：背后一圈随音量放大的光，看得出麦克风在收音。 */
@Composable
private fun VoiceHoldMic(color: Color, size: Dp, level: (() -> Float)?) {
    Box(Modifier.size(size).testTag("space-voice-hold-mic").drawBehind {
        val value = level?.invoke() ?: 0f
        drawCircle(color.copy(alpha = 0.18f + 0.30f * value), radius = this.size.minDimension * (0.55f + 0.35f * value))
    }, contentAlignment = Alignment.Center) {
        Icon(Icons.Default.Mic, contentDescription = null, tint = color, modifier = Modifier.fillMaxSize(0.8f))
    }
}

/**
 * 按住空格移光标时空格上的提示（用户 11-15：整块键盘不再压淡，中间也不再盖「光标调整」，那一层把键缝动效挡住了）。
 * 两头各一个箭头，中间写「移动光标」；箭头靠在键的两头，手指按在中间也看得见。
 * 键窄得放不下字、或开了「功能键不显示提示字」时只留箭头。
 */
@Composable
private fun SpaceCursorHint(color: Color, widthDp: Float, heightDp: Float, fontScale: Float, label: Boolean) {
    val textSize = (heightDp * 0.32f / fontScale).coerceIn(9f, 16f)
    val arrow = (heightDp * 0.5f).coerceIn(12f, 24f)
    // 四个字、两个箭头、中间留的空都放得下才写字。
    val showLabel = label && widthDp >= textSize * fontScale * 4.4f + arrow * 2f + 8f
    // 平时的空格图标不在了：读屏和测试仍按「空格」找到这个键。
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp).testTag("space-cursor-hint").semantics { contentDescription = "空格" },
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = color, modifier = Modifier.size(arrow.dp))
        if (showLabel) Text("移动光标", color = color, fontSize = textSize.sp, lineHeight = (textSize * 1.2f).sp,
            maxLines = 1, softWrap = false, fontFamily = AppFonts.keyFontFamily)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = color, modifier = Modifier.size(arrow.dp))
    }
}
