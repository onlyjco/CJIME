package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.ui.theme.KeyShapes
import com.kingzcheung.xime.ui.theme.keyDividerColor
import com.kingzcheung.xime.ui.theme.keyDividerFrame
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.keyboard.KeyboardInputPage
import com.kingzcheung.xime.util.SubcharHelper
import com.kingzcheung.xime.settings.InputProfile
import com.kingzcheung.xime.settings.LayoutKind

/** 数字/符号面板跟随当前主键盘的间距分区：九键/笔画/日语九键保持自身分区，其余跟随 26 键（除非 YAML 显式覆盖 number）。 */
internal fun numberKeyboardSpacingSection(
    profile: InputProfile,
    ascii: Boolean,
    hasNumberSpacingOverride: Boolean = false,
): String = when {
    !ascii && profile.layout.kind == LayoutKind.KANA_KEYPAD -> "japanese_kana"
    !ascii && profile.layout.kind == LayoutKind.T9 -> "t9"
    !ascii && profile.layout.kind == LayoutKind.STROKE_KEYPAD -> "stroke"
    hasNumberSpacingOverride -> "number"
    else -> "qwerty"
}

/** 数字/符号面板是否沿用九键视觉策略（false 时跟随 26 键 Qwerty 紧凑缝与 10 列基准）。 */
internal fun numberKeyboardUsesT9Policy(profile: InputProfile, ascii: Boolean): Boolean =
    !ascii && profile.layout.kind in setOf(LayoutKind.KANA_KEYPAD, LayoutKind.T9, LayoutKind.STROKE_KEYPAD)

/** Numeric keypad; slot one opens symbols, slot two returns to the original text mode. */
@Composable
fun NumberKeyboardLayout(
    onKeyPress: (String) -> Unit,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    specialKeyBackgroundColor: Color,
    bubbleBackgroundColor: Color = keyBackgroundColor,
    keyboardBackgroundColor: Color = Color.Transparent,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    keyCornerRadius: Dp = 8.dp,
    keySpacingX: Dp? = null,
    keySpacingY: Dp? = null,
    modifier: Modifier = Modifier,
    onKeyPressDown: ((String) -> Unit)? = null,
    isFloatingMode: Boolean = false,
    specialKeyTextColor: Color = Color.White,
    isJapaneseKana: Boolean = false,
    useT9VisualPolicy: Boolean = false,
    /** 回车键动作名（换行、发送、搜索等），与主键盘同一来源，决定回车键图标。 */
    enterKeyText: String = "确定",
) {
    if (isJapaneseKana) {
        CompositionLocalProvider(LocalKeyboardPunctuation provides LocalKeyboardPunctuation.current?.copy(numberPanel = true)) {
            JapaneseKanaKeyboardLayout(
                onKanaAction = { if (it is JapaneseKanaAction.Input) onKeyPress(it.romaji) },
                onKeyPress = onKeyPress,
                keyBackgroundColor = keyBackgroundColor,
                keyTextColor = keyTextColor,
                specialKeyBackgroundColor = specialKeyBackgroundColor,
                specialKeyTextColor = specialKeyTextColor,
                keyboardBackgroundColor = keyboardBackgroundColor,
                modifier = modifier,
                onKeyPressDown = onKeyPressDown,
                shadowEnabled = shadowEnabled,
                shadowElevation = shadowElevation,
                shadowShapeRadius = shadowShapeRadius,
                keyCornerRadius = keyCornerRadius,
                keySpacingX = keySpacingX,
                keySpacingY = keySpacingY,
                isFloatingMode = isFloatingMode,
                numberMode = true,
                enterKeyText = enterKeyText,
            )
        }
        return
    }
    // 键缝策略与列基准跟随当前主键盘（见 numberKeyboardUsesT9Policy），消除切页时键帽四周缩胀。
    KeyboardKeySpacingScope(modifier,
        columns = if (useT9VisualPolicy) NineGridFrame.UNIT_COLUMNS else 10f,
        policy = if (useT9VisualPolicy) KeyVisualPolicy.T9 else KeyVisualPolicy.Qwerty,
        allowShrink = isFloatingMode, applyGutter = true,
        growthSpacing = keySpacingX?.value to keySpacingY?.value) { bodyModifier ->

    val swipeBubble = rememberSwipeBubbleController()
    val keyboardBounds = remember { arrayOf(Rect.Zero) }
    var keyboardWidthPx by remember { mutableFloatStateOf(0f) }
    val liveKeyboardBounds = remember { LiveBounds() }
    val longPressMenuKeyboard: () -> Rect = remember(liveKeyboardBounds) { { liveKeyboardBounds.current(keyboardBounds[0], "keyboard") } }

    val isDarkTheme = keyTextColor == Color(0xFFE8EAED)


    fun processSwipeState(state: SwipeState, bounds: Rect) {
        // 按键和键盘都按这一刻的位置算，见 [LiveBounds]。
        val origin = liveKeyboardBounds.current(keyboardBounds[0], "keyboard")
        val newState = if (state.isSwipeDown && state.swipeText != null) {
            state.copy(charInfos = SubcharHelper.parseSwipeDownText(state.swipeText))
        } else state
        swipeBubble.update(
            newState,
            Rect(
                left = bounds.left - origin.left,
                top = bounds.top - origin.top,
                right = bounds.right - origin.left,
                bottom = bounds.bottom - origin.top
            )
        )
    }

    // 键缝动效的光层（默认关，关着时是 null）。
    val gapLight = rememberKeyGapLight()

    val numberScopedCustomStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
        .withGeometryScope(com.kingzcheung.xime.settings.KeyCustomStyleConfig.SCOPE_NUMBER)
    CompositionLocalProvider(
        com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig provides numberScopedCustomStyle,
        LocalKeyCornerRadius provides keyCornerRadius, LocalLongPressMenuKeyboard provides longPressMenuKeyboard,
        LocalKeyGapLight provides gapLight,
        LocalKeyboardPunctuation provides LocalKeyboardPunctuation.current?.copy(numberPanel = true)) {
    Box(
        modifier = bodyModifier
            .onGloballyPositioned { coordinates ->
                keyboardBounds[0] = coordinates.boundsInRoot()
                val width = coordinates.size.width.toFloat()
                if (keyboardWidthPx != width) keyboardWidthPx = width
                liveKeyboardBounds.coordinates = coordinates
            }
    ) {
        // 键缝动效的光层：最先画 = 在所有键帽底下，只从键缝里露出来。
        KeyGapLightLayer(gapLight, Modifier.matchParentSize())
        KeyboardSwipeBubbleOverlay(swipeBubble, bubbleBackgroundColor, keyTextColor, specialKeyTextColor, keyboardWidthPx)
        run {
            CompositionLocalProvider(
                LocalKeyVisualPadding provides PaddingValues(
                    horizontal = keySpacingX ?: 2.dp,
                    vertical = keySpacingY ?: 2.dp,
                )
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(bottom = KeyboardGridBottomMargin),
            ) {
                NumberRows(
                    onKeyPress = onKeyPress,
                    keyBackgroundColor = keyBackgroundColor,
                    keyTextColor = keyTextColor,
                    specialKeyBackgroundColor = specialKeyBackgroundColor,
                    shadowEnabled = shadowEnabled,
                    shadowElevation = shadowElevation,
                    shadowShapeRadius = shadowShapeRadius,
                    onKeyPressDown = onKeyPressDown,
                    specialKeyTextColor = specialKeyTextColor,
                    enterKeyText = enterKeyText,
                    onSwipeStateChange = ::processSwipeState
                )
            }
            }
        }

    }
    }
    }
}

/** 数字键盘五列权重配置：实盘与设置预览共用，确保两处比例完全一致。 */
internal data class NumberKeyboardWeights(
    val side: Float,
    val main: Float,
    val action: Float,
    val bottomMode1: Float,
    val bottomMode2: Float,
    val zero: Float,
    val fourthBottom: Float,
    val enter: Float,
)

/**
 * 数字键盘五列权重（固定五列对齐，唯一默认形态）：
 * 维持 1 : 4 : 1（总权重 6，左右各 1/6 ≈ 16.67%），底排五键严格按上方五列竖缝对齐（1 | 4/3 | 4/3 | 4/3 | 1）。
 */
internal fun numberKeyboardWeights(): NumberKeyboardWeights {
    val digitCol = NineGridFrame.MAIN / 3f
    return NumberKeyboardWeights(
        side = NineGridFrame.SIDE,
        main = NineGridFrame.MAIN,
        action = NineGridFrame.ACTION,
        bottomMode1 = NineGridFrame.SIDE,
        bottomMode2 = digitCol,
        zero = digitCol,
        fourthBottom = digitCol,
        enter = NineGridFrame.ACTION,
    )
}

@Composable
private fun NumberRows(
    onKeyPress: (String) -> Unit,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    specialKeyBackgroundColor: Color,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    onKeyPressDown: ((String) -> Unit)? = null,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    compactMode: Boolean = false,
    specialKeyTextColor: Color = Color.White,
    enterKeyText: String = "确定",
) {
    val inputPrefs = LocalKeyboardInputPreferences.current
    val weights = numberKeyboardWeights()
    val t9SplitHalf = LocalT9SplitHalf.current
    val rawSpacePosition = inputPrefs.numberKeyboardSpacePosition
    // 分体九键数字盘隐藏了「返回」键，此时若选了「与返回互换」则回退到右栏默认位，避免丢空格。
    val spacePosition = if (t9SplitHalf && rawSpacePosition == NumberKeyboardSpacePosition.RETURN) {
        NumberKeyboardSpacePosition.RIGHT
    } else {
        rawSpacePosition
    }
    val swapSpaceDot = spacePosition == NumberKeyboardSpacePosition.DOT
    val swapSpaceReturn = spacePosition == NumberKeyboardSpacePosition.RETURN
    // 左栏符号和数字键同一个字号（用户 11-18：符号和按键字号不一样）。
    val symFontSize = if (compactMode) 16.sp else KeyboardKeyMetrics.LabelSize
    val keyFontSize = if (compactMode) 16.sp else androidx.compose.ui.unit.TextUnit.Unspecified
    val ctrlFontSize = if (compactMode) 12.sp else androidx.compose.ui.unit.TextUnit.Unspecified
    // 左栏符号可在「按键符号 → 数字侧栏」改（用户 11-09）；没改过仍是 + - * /。四格一屏，多出的上下滑，末尾一格「编辑」。
    val symbols = SideSymbolTarget.NUMBER.resolve(inputPrefs.symbolsFor(SideSymbolTarget.NUMBER))
    val customKeyStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    Column(Modifier.fillMaxSize()) {
        // Numeric navigation uses the operator-column width, independent of the text row.
        Row(Modifier.fillMaxWidth().weight(3f)) {
            NumberSymbolRail(symbols = symbols, onKeyPress = onKeyPress, onKeyPressDown = onKeyPressDown,
                backgroundColor = keyBackgroundColor, textColor = keyTextColor, fontSize = symFontSize,
                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                modifier = Modifier.weight(weights.side).fillMaxHeight().testTag("number-operators")
                    .padding(scaledKeyVisualPadding())
                    // 键缝动效：左栏不是键，按它不画；登记位置是为了线能绕着它走。
                    .then(keyGapLightSource(GapLightKind.NONE)))
            Column(Modifier.weight(weights.main).fillMaxHeight()) {
                listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9")).forEach { row ->
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        row.forEach { key ->
                            KeyButton(text = key, onClick = { onKeyPress(key) },
                                backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                                onPress = { onKeyPressDown?.invoke(key) }, modifier = Modifier.weight(1f * customKeyStyle.widthScaleFor(key)),
                                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
                                shadowShapeRadius = shadowShapeRadius, fontSize = keyFontSize)
                        }
                    }
                }
            }
            Column(Modifier.weight(weights.action).fillMaxHeight().testTag("number-actions")) {
                SwipeableIconKeyButton(
                    icon = rememberVectorPainter(Icons.AutoMirrored.Filled.Backspace),
                    onClick = { onKeyPress("delete") }, backgroundColor = specialKeyBackgroundColor,
                    iconColor = specialKeyTextColor, modifier = Modifier.weight(1f).testTag("number-delete-key"),
                    swipeText = "清空", onSwipe = { onKeyPress("clear_composition") },
                    onLongClick = { onKeyPress("delete") }, onPress = { onKeyPressDown?.invoke("delete") },
                    followSymbolSwipeDirection = true,
                    upFeedback = KeyFlickFeedback.DELETE,
                    swipeUpLabel = "上滑清空", downFeedback = KeyFlickFeedback.UNDO, swipeDownLabel = "下滑撤回",
                    onSwipeUp = { onKeyPress("clear_all") }, onSwipeDown = { onKeyPress("undo_clear") },
                    distanceDelete = true,
                    onSwipeStateChange = onSwipeStateChange,
                    shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
                    shadowShapeRadius = shadowShapeRadius)
                when (spacePosition) {
                    NumberKeyboardSpacePosition.DOT -> {
                        SwipeableKeyButton(text = ".", onClick = { onKeyPress(".") },
                            backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                            modifier = Modifier.weight(1f).testTag("number-dot-key"), onPress = { onKeyPressDown?.invoke(".") },
                            swipeText = NUMBER_DOT_ALTERNATE, symbolInputText = NUMBER_DOT_ALTERNATE,
                            onSwipe = { onKeyPress(NUMBER_DOT_ALTERNATE) }, onSwipeStateChange = onSwipeStateChange,
                            followSymbolSwipeDirection = true,
                            shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
                            shadowShapeRadius = shadowShapeRadius, fontSize = keyFontSize)
                    }
                    NumberKeyboardSpacePosition.RETURN -> {
                        KeyboardModeKey(slot = 2, page = KeyboardInputPage.NUMBERS,
                            onKeyPress = onKeyPress, backgroundColor = specialKeyBackgroundColor,
                            textColor = specialKeyTextColor, modifier = Modifier.weight(1f).testTag("number-return-key"),
                            onKeyPressDown = onKeyPressDown, shadowEnabled = shadowEnabled,
                            shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
                    }
                    NumberKeyboardSpacePosition.RIGHT -> {
                        SpaceKeyButton(schemaName = "空格", onClick = { onKeyPress("space") },
                            backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                            modifier = Modifier.weight(1f), onPress = { onKeyPressDown?.invoke("space") },
                            shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
                            shadowShapeRadius = shadowShapeRadius, fontSize = ctrlFontSize)
                    }
                }
                // 表情在工具栏里已有入口；这里放邮箱、@人常用的 @，和小数点一样是直接上屏的字符键。
                KeyButton(text = "@", onClick = { onKeyPress("@") },
                    backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                    modifier = Modifier.weight(1f).testTag("number-at-key"), onPress = { onKeyPressDown?.invoke("@") },
                    shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
                    shadowShapeRadius = shadowShapeRadius, fontSize = keyFontSize)
            }
        }
        Row(Modifier.fillMaxWidth().weight(1f)) {
            // 分体九键只留「!@#」符号键（「返回」回九键没用，九键就在旁边那半），0 补上它的宽度。
            val modeSlots = when {
                t9SplitHalf -> listOf(1)
                inputPrefs.numberKeyboardSwapSymbolReturn -> listOf(1, 2)
                else -> listOf(2, 1)
            }
            val zeroWeight = if (t9SplitHalf) weights.zero + weights.bottomMode2 else weights.zero
            val mode1KeyId = if (modeSlots[0] == 1) "symbol" else if (swapSpaceReturn) "space" else "back"
            val mode2KeyId = modeSlots.getOrNull(1)?.let { if (it == 1) "symbol" else if (swapSpaceReturn) "space" else "back" }
            val resolvedBottom = resolveNumberBottomRowWeights(
                baseMode1 = weights.bottomMode1,
                baseMode2 = weights.bottomMode2,
                baseZero = zeroWeight,
                baseFourth = weights.fourthBottom,
                baseEnter = weights.enter,
                mode1Scale = customKeyStyle.widthScaleFor(mode1KeyId),
                mode2Scale = if (mode2KeyId != null) customKeyStyle.widthScaleFor(mode2KeyId) else 1f,
                zeroScale = customKeyStyle.widthScaleFor("0"),
                fourthScale = customKeyStyle.widthScaleFor(if (swapSpaceDot) "space" else "period"),
                enterScale = customKeyStyle.widthScaleFor("enter"),
                hasMode2 = modeSlots.size > 1,
            )
            modeSlots.forEachIndexed { idx, slot ->
                val modeWeight = if (idx == 0) resolvedBottom.mode1 else resolvedBottom.mode2
                if (slot == 2 && swapSpaceReturn) {
                    SpaceKeyButton(schemaName = "空格", onClick = { onKeyPress("space") },
                        backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                        modifier = Modifier.weight(modeWeight), onPress = { onKeyPressDown?.invoke("space") },
                        shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
                        shadowShapeRadius = shadowShapeRadius, fontSize = ctrlFontSize)
                } else {
                    KeyboardModeKey(slot = slot, page = KeyboardInputPage.NUMBERS,
                        onKeyPress = onKeyPress, backgroundColor = specialKeyBackgroundColor,
                        textColor = specialKeyTextColor, modifier = Modifier.weight(modeWeight),
                        onKeyPressDown = onKeyPressDown, shadowEnabled = shadowEnabled,
                        shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
                }
            }
            KeyButton(text = "0", onClick = { onKeyPress("0") },
                backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                modifier = Modifier.weight(resolvedBottom.zero).testTag("number-zero"), onPress = { onKeyPressDown?.invoke("0") },
                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
                shadowShapeRadius = shadowShapeRadius, fontSize = keyFontSize)
            if (swapSpaceDot) {
                SpaceKeyButton(schemaName = "空格", onClick = { onKeyPress("space") },
                    backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                    modifier = Modifier.weight(resolvedBottom.fourth), onPress = { onKeyPressDown?.invoke("space") },
                    shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
                    shadowShapeRadius = shadowShapeRadius, fontSize = ctrlFontSize)
            } else {
                // 点键上角标「:」（IP 后面接端口），统一跟随全盘「反转上下滑方向」规则。
                SwipeableKeyButton(text = ".", onClick = { onKeyPress(".") },
                    backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                    modifier = Modifier.weight(resolvedBottom.fourth).testTag("number-dot-key"), onPress = { onKeyPressDown?.invoke(".") },
                    swipeText = NUMBER_DOT_ALTERNATE, symbolInputText = NUMBER_DOT_ALTERNATE,
                    onSwipe = { onKeyPress(NUMBER_DOT_ALTERNATE) }, onSwipeStateChange = onSwipeStateChange,
                    followSymbolSwipeDirection = true,
                    shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
                    shadowShapeRadius = shadowShapeRadius, fontSize = keyFontSize)
            }
            ActionKeyButton(text = enterKeyText, onClick = { onKeyPress("enter") },
                backgroundColor = specialKeyBackgroundColor, textColor = specialKeyTextColor,
                modifier = Modifier.weight(resolvedBottom.enter), onPress = { onKeyPressDown?.invoke("enter") },
                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
                shadowShapeRadius = shadowShapeRadius, fontSize = ctrlFontSize)
        }
    }
}

/** 数字键盘点键的上角标：IP 地址后接端口用。 */
internal const val NUMBER_DOT_ALTERNATE = ":"

/**
 * 数字键盘左栏：整列一个键帽（圆角、阴影画在外框上，和九键左栏一样），一屏四格，
 * 多出的上下滑（右缘滚动条滑动时出现），末尾一格「编辑」打开「按键符号 → 数字侧栏」。
 */
@Composable
private fun NumberSymbolRail(
    symbols: List<String>,
    onKeyPress: (String) -> Unit,
    onKeyPressDown: ((String) -> Unit)?,
    backgroundColor: Color,
    textColor: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    shadowShapeRadius: Dp,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val frostedGlass = LocalKeyboardInputPreferences.current.frostedGlass
    val shapes = KeyShapes.current
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val railSkin = customStyle.resolveSideRailSkin("side_number", customStyleDark, backgroundColor, textColor)
    val railSkinBg = railSkin?.first
    val railTextColor = railSkin?.second ?: textColor
    val railSkinImageFile = customStyle.resolveKeyImageFile("side_number", customStyleDark)
    val railSkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(railSkinImageFile)
    val railSkinImageAlpha = customStyle.resolveKeyImageAlpha("side_number", customStyleDark)
    val railUnifiedOverlayImage = rememberUnifiedKeyOverlayImage(customStyle, customStyleDark, "side_number")
    val railUnifiedOverlayAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val railLayeredSingleKeyBg = customStyle.resolveUnifiedLayeredSingleKeyBg("side_number", customStyleDark, backgroundColor)
    val railCorner = if (shapes.isSeamless) 0.dp else customStyle.resolveCornerRadius("side_number", LocalKeyCornerRadius.current)
    val effectiveShadowBase = railSkinBg ?: backgroundColor
    val shadowModifier = remember(shadowEnabled, shadowElevation, railCorner, shapes, density, effectiveShadowBase, frostedGlass.enabled) {
        if (shadowEnabled && !frostedGlass.enabled && !shapes.isSeamless && effectiveShadowBase.alpha > 0.01f) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(railCorner).toPx() }
            val color = crispShadowColor(effectiveShadowBase)
            Modifier.drawBehind {
                drawRoundRect(color = color, topLeft = Offset(0f, offsetPx), size = size, cornerRadius = CornerRadius(cornerPx))
            }
        } else Modifier
    }
    val railBorderless = railUnifiedOverlayImage == null && railSkinImage == null && railSkinBg != null && railSkinBg.alpha < 0.05f
    val scrollHintTouch = rememberScrollHintTouchState()
    BoxWithConstraints(modifier
        .observeScrollHintTouch(scrollHintTouch)
        .then(if (railBorderless) Modifier else shadowModifier)
        .clip(com.kingzcheung.xime.ui.theme.keyCapShape(railCorner))
        .background(railSkinBg ?: frostedKeyColor(backgroundColor, textColor, frostedGlass))
        .drawKeyCapSkinImage(
            unifiedOverlayImage = railUnifiedOverlayImage,
            unifiedOverlayAlpha = railUnifiedOverlayAlpha,
            singleKeyImage = railSkinImage,
            singleKeyAlpha = railSkinImageAlpha,
            singleKeyBgOverlay = railLayeredSingleKeyBg,
            singleKeyCrop = customStyle.resolveKeyImageCrop("side_number", customStyleDark),
        )
        .then(if (!railBorderless && shapes.hasDividerFrame) Modifier.keyDividerFrame(keyDividerColor(railTextColor)) else Modifier)) {
        val rowHeight = maxHeight / NineGridFrame.SIDE_VISIBLE_SLOTS
        val railState = rememberLazyListState()
        LazyColumn(state = railState, modifier = Modifier.fillMaxSize().testTag("number-symbol-rail")) {
            itemsIndexed(symbols) { index, symbol ->
                NumberSymbolKey(text = symbol, onClick = { onKeyPress(symbol) },
                    onPress = { onKeyPressDown?.invoke("side_number") }, backgroundColor = railSkinBg ?: backgroundColor,
                    textColor = railTextColor, fontSize = fontSize,
                    modifier = Modifier.fillMaxWidth().height(rowHeight).testTag("number-symbol:$index"))
            }
            item(key = "edit") {
                SideRailEditItem(SideSymbolTarget.NUMBER, railTextColor, railSkinBg ?: backgroundColor,
                    iconSize = (fontSize.value * 1.1f).dp, onPress = { onKeyPressDown?.invoke("side_number") },
                    modifier = Modifier.fillMaxWidth().height(rowHeight).testTag("number-symbols-edit"))
            }
        }
        VerticalScrollEdgeHints(
            canScrollBackward = railState.canScrollBackward,
            canScrollForward = railState.canScrollForward,
            fadeColor = effectiveShadowBase,
            textColor = railTextColor,
            pageKey = symbols.size,
            layoutReady = railState.layoutInfo.totalItemsCount > 0,
            initialCanScrollBackward = railState.firstVisibleItemIndex > 0,
            initialCanScrollForward = symbols.size + 1 > NineGridFrame.SIDE_VISIBLE_SLOTS,
            listState = railState,
            touchState = scrollHintTouch,
        )
    }
}

/** 左栏里的一格：底色由整列画，这里只画按下态和字。 */
@Composable
private fun NumberSymbolKey(
    text: String,
    onClick: () -> Unit,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    onPress: (() -> Unit)? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = KeyboardKeyMetrics.LabelSize,
) {
    var isPressed by remember { mutableStateOf(false) }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnPress by rememberUpdatedState(onPress)
    // 和字母键一样松手也给「按键抬起震动」（用户 11-23：九键抬起震动无效）。
    val currentOnRelease by rememberUpdatedState(keyReleaseOrShared(null, onPress != null))
    val density = LocalDensity.current
    val frostedGlass = LocalKeyboardInputPreferences.current.frostedGlass
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val railSkinBg = customStyle.resolveSideRailSkin("side_number", customStyleDark, backgroundColor, textColor)?.first
    val railBorderless = railSkinBg != null && railSkinBg.alpha < 0.05f
    BoxWithConstraints(
        modifier = modifier
            .background(if (isPressed) {
                if (railBorderless) textColor.copy(alpha = 0.14f)
                else frostedKeyColor(backgroundColor, textColor, frostedGlass,
                    legacyStateColor = backgroundColor.copy(alpha = 0.7f), pressed = true)
            } else Color.Transparent)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick { currentOnClick(); true }
            }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    isPressed = true
                    currentOnPress?.invoke()
                    tryAwaitRelease()
                    isPressed = false
                    currentOnRelease?.invoke()
                }, onTap = { currentOnClick() })
            }, contentAlignment = Alignment.Center
    ) {
        val fittedSize = keyLabelSizeSp(text, fontSize.value, maxWidth.value, maxHeight.value - 4f, density.fontScale,
            LocalKeyboardInputPreferences.current.keyTextScale)
        val railTypo = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current.activeTypography()
        val railMono = AppFonts.keyFontIsColor && railTypo.overrideColorFont
        Text(
            text = punctuationKeyLabel(text),
            color = if (railMono) textColor.copy(alpha = 1f) else textColor,
            fontSize = fittedSize.sp,
            lineHeight = (fittedSize * 1.2f).sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            modifier = Modifier.padding(vertical = 2.dp).colorFontTint(textColor, railMono),
            fontFamily = AppFonts.keyFontFamily
        )
    }
}
