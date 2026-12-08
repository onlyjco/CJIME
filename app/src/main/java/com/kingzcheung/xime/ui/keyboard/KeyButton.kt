package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.ui.theme.KeyShapes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.kingzcheung.xime.settings.ButtonLayout
import com.kingzcheung.xime.util.CharInfo
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment

/** 按键视觉缩进（padding），用于消除 spacedBy 死区。
 *  pointerInput 在 padding 之前，触摸区=全尺寸；
 *  shadow/clip/background 在 padding 之后，视觉区=缩进后。
 *  所有布局默认同一比例；自定义 spacing_x/y 可显式覆盖。 */
val LocalKeyVisualPadding = staticCompositionLocalOf {
    PaddingValues(2.dp)
}

/** 按键圆角半径，由各布局在根层通过 CompositionLocalProvider 提供。
 *  独立于 shadow.shape_radius，为统一配置化而设。 */
val LocalKeyCornerRadius = staticCompositionLocalOf { 8.dp }

/** 按键内容随按键实际高度放大；手机尺寸下保持原字号。 */
internal fun adaptiveKeyContentScale(
    keyHeightDp: Float,
    referenceHeightDp: Float = 56f,
): Float {
    if (!keyHeightDp.isFinite() || keyHeightDp <= 0f) return 1f
    return (keyHeightDp / referenceHeightDp).coerceIn(1f, 1.5f)
}

/** 滑动提示在大按键上比主字符增长稍快，避免视觉上仍然偏小。 */
internal fun adaptiveHintScale(contentScale: Float): Float =
    (1f + (contentScale - 1f) * 1.5f).coerceIn(1f, 1.7f)

/** 气泡跟随提示放大，但略微收敛，避免在平板上显得过重。 */
internal fun adaptiveBubbleScale(contentScale: Float): Float =
    adaptiveHintScale(contentScale).coerceAtMost(1.5f)

/** 主字符放大时同步拉开上下提示，手机尺寸下保持原来的 14dp 间距。 */
internal fun adaptiveHintOffsetDp(contentScale: Float): Float =
    (14f + (contentScale - 1f) * 25f).coerceIn(14f, 24f)

data class SwipeState(
    val isSwiping: Boolean = false,
    val swipeText: String? = null,
    val isSwipeDown: Boolean = false,
    val charInfos: List<CharInfo> = emptyList(),
    val isPressed: Boolean = false,
    val pressedText: String? = null,
    val isDanger: Boolean = false,
    // 长按弹出选择
    val isLongPress: Boolean = false,
    val longPressItems: List<String> = emptyList(),
    val selectedLongPressIndex: Int = 0,
    val longPressDefaultIndex: Int = -1,
    val longPressDrawableIds: List<Int> = emptyList(),
    val keyFlick: KeyFlickPreview? = null,
)

private val shadowColorCache = HashMap<Color, Color>()

internal fun crispShadowColor(backgroundColor: Color): Color {
    if (backgroundColor.alpha <= 0.01f) return Color.Transparent
    return shadowColorCache.getOrPut(backgroundColor) {
        val r = backgroundColor.red
        val g = backgroundColor.green
        val b = backgroundColor.blue
        val alpha = backgroundColor.alpha
        val maxChroma = maxOf(r, g, b) - minOf(r, g, b)
        val luminance = 0.299f * r + 0.587f * g + 0.114f * b
        if (maxChroma > 0.05f) {
            Color(r * 0.95f, g * 0.95f, b * 0.95f, alpha)
        } else if (luminance > 0.5f) {
            Color.Black.copy(alpha = 0.10f * alpha)
        } else {
            Color.White.copy(alpha = 0.12f * alpha)
        }
    }
}

@Composable
fun KeyButton(
    text: String,
    onClick: () -> Unit,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    swipeText: String? = null,
    swipeDownText: String? = null,
    onSwipe: ((String) -> Unit)? = null,
    onSwipeDown: ((String) -> Unit)? = null,
    onSwipeStateChange: ((SwipeState) -> Unit)? = null,
    fontSize: androidx.compose.ui.unit.TextUnit? = null,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    /** 长按回调（含震动反馈），点按仍走 [onClick] */
    onLongClick: (() -> Unit)? = null,
    /** 右上角角标文字（如 T9 数字键的数字浮标） */
    badgeText: String? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    /** 手势由外层接管时（符号键按住当 Ctrl），按下的样子由外层给。 */
    externalPressed: Boolean = false,
    styleKeyIdOverride: String? = null,
) {
    var ownPressed by remember { mutableStateOf(false) }
    val isPressed = ownPressed || externalPressed
    val release = keyReleaseOrShared(onRelease, onPress != null)
    var flickPreview by remember { mutableStateOf<KeyFlickPreview?>(null) }
    val density = LocalDensity.current
    val view = LocalView.current
    val keyFontFamily = AppFonts.keyFontFamily
    val keyLabelFontFamily = AppFonts.keyLabelFontFamily
    // 组合时只读这个值；rememberUpdatedState 每次都写进新对象，组合时读它会自己让自己失效、一直重组。
    val keyActions = KeyGestureActions(
        text = text,
        onTap = onClick,
        onPress = { ownPressed = true; onPress?.invoke() },
        onRelease = { ownPressed = false; release?.invoke() },
        onPreview = { flickPreview = it.keyFlick; onSwipeStateChange?.invoke(it) },
        inlineVerticalPreview = true,
        upText = swipeText,
        downText = swipeDownText,
        onUp = onSwipe,
        onDown = onSwipeDown,
        onLongPress = onLongClick,
        onLongPressFeedback = { view.performKeyboardHaptic(android.view.HapticFeedbackConstants.LONG_PRESS) },
    )
    val currentActions by rememberUpdatedState(keyActions)

    val frostedGlass = LocalKeyboardInputPreferences.current.frostedGlass
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val styleKeyId = if (customStyle.isActive) com.kingzcheung.xime.settings.KeyCustomStyleStore.inferStyleKeyId(
        explicitId = styleKeyIdOverride, text = text) else null
    val customSkin = customStyle.resolveSkinColors(styleKeyId, customStyleDark, backgroundColor, textColor)
    val keySkinImageFile = customStyle.resolveKeyImageFile(styleKeyId, customStyleDark)
    val keySkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(keySkinImageFile)
    val keySkinImageAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, customStyleDark)
    val effectiveTextColor = customSkin?.second ?: textColor
    val effectiveBgBase = customSkin?.first ?: backgroundColor
    val keyCornerRadius = if (KeyShapes.current.isSeamless) 0.dp else customStyle.resolveCornerRadius(styleKeyId, LocalKeyCornerRadius.current)
    val keyClipShape = remember(keyCornerRadius) { RoundedCornerShape(keyCornerRadius) }
    val keyPadding = customStyle.resolveVisualPadding(styleKeyId, scaledKeyVisualPadding())
    val shadowModifier = remember(shadowEnabled, shadowElevation, keyCornerRadius, KeyShapes.current, density, effectiveBgBase, frostedGlass.enabled) {
        if (shadowEnabled && !frostedGlass.enabled && !KeyShapes.current.isSeamless && effectiveBgBase.alpha > 0.01f) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { keyCornerRadius.toPx() }
            val color = crispShadowColor(effectiveBgBase)
            Modifier.drawBehind {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(0f, offsetPx),
                    size = size,
                    cornerRadius = CornerRadius(cornerPx)
                )
            }
        } else Modifier
    }
    
    // 辅助函数：生成更深的颜色（混合黑色）
    fun darkenColor(color: Color, factor: Float = 0.15f): Color {
        return Color(
            red = (color.red * (1 - factor)).coerceIn(0f, 1f),
            green = (color.green * (1 - factor)).coerceIn(0f, 1f),
            blue = (color.blue * (1 - factor)).coerceIn(0f, 1f),
            alpha = color.alpha
        )
    }
    val keyBgFill = if (customSkin != null) {
        customSkinStateFill(effectiveBgBase, effectiveTextColor, isPressed = isPressed, isHighlighted = isHighlighted, darkenFactor = 0.2f)
    } else frostedKeyColor(
        backgroundColor, textColor, frostedGlass,
        legacyStateColor = if (isPressed) darkenColor(backgroundColor, 0.2f)
        else if (isHighlighted) backgroundColor.copy(alpha = 0.8f)
        else backgroundColor,
        pressed = isPressed, highlighted = isHighlighted,
        opacityScale = glassFunctionKeyScale(backgroundColor),
        functionDepth = glassFunctionKeyDepth(backgroundColor),
    )
    val applyCapMaterial = keySkinImage != null || effectiveBgBase.alpha > 0.01f
    
        BoxWithConstraints(
            modifier = modifier
                .fillMaxHeight()
                .fillMaxWidth()
                .pointerInput(Unit) { detectExclusiveKeyGestures { currentActions } }
            .padding(keyPadding)
            .keyGlow(Modifier.then(shadowModifier)
            .clip(keyClipShape)
            .background(keyBgFill)
            .then(if (keySkinImage != null) {
                Modifier.drawBehind {
                    val srcW = keySkinImage.width.toFloat().coerceAtLeast(1f)
                    val srcH = keySkinImage.height.toFloat().coerceAtLeast(1f)
                    val fillScale = maxOf(size.width / srcW, size.height / srcH)
                    val drawW = (srcW * fillScale).toInt().coerceAtLeast(1)
                    val drawH = (srcH * fillScale).toInt().coerceAtLeast(1)
                    val dx = ((size.width - drawW) / 2f).toInt()
                    val dy = ((size.height - drawH) / 2f).toInt()
                    drawImage(
                        image = keySkinImage,
                        dstOffset = androidx.compose.ui.unit.IntOffset(dx, dy),
                        dstSize = androidx.compose.ui.unit.IntSize(drawW, drawH),
                        alpha = (keySkinImageAlpha * (if (isPressed) 0.78f else 1f)).coerceIn(0f, 1f),
                    )
                }
            } else Modifier).keyHeldHighlight(isPressed),
                applyMaterial = applyCapMaterial,
                // 键缝动效的长按进度：这个键有长按动作才画。
                gapLightHoldMillis = keyActions.longPressDelayMillis(
                    androidx.compose.ui.platform.LocalViewConfiguration.current.longPressTimeoutMillis)),
        contentAlignment = Alignment.Center
    ) {
        val studioTypo = customStyle.activeTypography()
        val cornerOpacity = LocalKeyboardInputPreferences.current.cornerHintOpacity
        val studioSubColor = customStyle.paletteFor(com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current).keySubTextArgb?.let {
            val c = Color(it)
            c.copy(alpha = (c.alpha * cornerOpacity).coerceIn(0f, 1f))
        }
        val contentScale = keyContentScale(maxWidth.value, maxHeight.value)
        val hintScale = adaptiveHintScale(contentScale)
        val hintSize = 10f * hintScale * (studioTypo.keySubTextScale ?: 1f)
        val hintOffset = KeyboardKeyMetrics.hintOffsetDp(maxHeight.value, hintSize, density.fontScale, contentScale).dp
        val labelSize = keyLabelSizeSp(text,
            fontSize?.takeUnless { it == androidx.compose.ui.unit.TextUnit.Unspecified }?.value
                ?: KeyboardKeyMetrics.LabelSize.value,
            maxWidth.value, maxHeight.value, density.fontScale,
            LocalKeyboardInputPreferences.current.keyTextScale) * (studioTypo.keyTextScale ?: 1f)
        val keyHeight = maxHeight
        Box(Modifier.fillMaxSize().graphicsLayer {
            alpha = 1f - (flickPreview?.progress ?: 0f)
        }, contentAlignment = Alignment.Center) {
            Text(
                text = punctuationKeyLabel(text),
                modifier = Modifier.fillMaxWidth().offset(y = if (!swipeText.isNullOrEmpty() && keyHeight >= 40.dp) 2.dp else 0.dp),
                color = effectiveTextColor,
                fontSize = labelSize.sp,
                lineHeight = (labelSize * 1.2f).sp,
                fontWeight = studioTypo.keyWeightOr(if (text.length > 2) FontWeight.Medium else FontWeight.Normal),
                textAlign = TextAlign.Center,
                maxLines = 1,
                fontFamily = keyFontFamily
            )

            if (flickPreview?.fromTop != true && !swipeText.isNullOrEmpty() && swipeText != badgeText) {
                val displayText = if (swipeText.length <= 4) swipeText else swipeText.take(4)
                Text(
                    text = punctuationKeyLabel(displayText),
                    color = studioSubColor ?: keyHintColor(effectiveTextColor, frostedGlass, 0.5f, cornerOpacity),
                    fontSize = hintSize.sp,
                    lineHeight = (hintSize * 1.2f).sp,
                    fontWeight = studioTypo.keySubWeightOr(FontWeight.Normal),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 5.dp),
                    fontFamily = keyLabelFontFamily
                )
            }

            if (badgeText != null && !(flickPreview?.fromTop == true && flickPreview?.text == badgeText)) {
                Text(
                    text = badgeText,
                    color = studioSubColor ?: keyHintColor(effectiveTextColor, frostedGlass, 0.5f, cornerOpacity),
                    fontSize = (10f * hintScale * (studioTypo.keySubTextScale ?: 1f)).sp,
                    lineHeight = (12f * hintScale * (studioTypo.keySubTextScale ?: 1f)).sp,
                    fontWeight = studioTypo.keySubWeightOr(FontWeight.Normal),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 6.dp),
                    fontFamily = keyLabelFontFamily
                )
            }
        }
        flickPreview?.let { KeyFlickLabel(it, effectiveTextColor, maxWidth.value, maxHeight.value, hintSize, labelSize) }
    }
}

@Composable
fun SwipeableKeyButton(
    text: String,
    onClick: () -> Unit,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    layoutMode: ButtonLayout = ButtonLayout.STANDARD,
    icon: Painter? = null,
    /** 主图标基准尺寸，随键帽缩放；细小的图标（如箭头）可调大。 */
    iconSizeDp: Float = KeyboardKeyMetrics.FunctionIconSize.value,
    swipeText: String? = null,
    swipeDownText: String? = null,
    /** 下滑文本显示在按键上（气泡为空，用于 display:key） */
    swipeDownKeyLabel: String? = null,
    /** 上滑文本显示在按键上（气泡则为空，用于 display:bubble） */
    swipeUpKeyLabel: String? = null,
    /** All corner-symbol keys use the same preference; dedicated icon actions are separate. */
    followSymbolSwipeDirection: Boolean = true,
    /** 角标固定上滑且长按也输入（「底排标点固定上滑」）；不跟全局「长按输入/滑动输入」走。 */
    keepSymbolSwipeOnLongPress: Boolean = false,
    /** 长按先出 [longPressItems] 的菜单，不让「长按输入角标」顶掉（注音逗号键的标点菜单）；角标照旧能滑出来。 */
    longPressMenuFirst: Boolean = false,
    /** Literal upper-hint input, independent of whether its visual hint is enabled. */
    symbolInputText: String? = null,
    /** 下角标直接上屏的那个符号（不受「下方角标提示」开关影响）；26 键滑行时放进长按弹出的两格，见 [withGlideCornerMenu]。 */
    symbolInputDownText: String? = null,
    /** Topmost alphabetic row can use an unclaimed upward flick for its digit. */
    glideTopRow: Boolean = false,
    onSwipe: ((String) -> Unit)? = null,
    onSwipeDown: ((String) -> Unit)? = null,
    onSwipeLeft: (() -> Unit)? = null,
    swipeLeftText: String? = null,
    /** 左滑预览用的图标（有主图标的键用，如 0 键「上一项」左箭头）；null 时显示 [swipeLeftText]。 */
    swipeLeftIcon: Painter? = null,
    /** 右滑动作（与左滑成对，如 0 键右滑「下一项」）；14 键字母对的右半字母优先。 */
    onSwipeRight: (() -> Unit)? = null,
    swipeRightText: String? = null,
    swipeRightIcon: Painter? = null,
    letterGroup: String? = null,
    onLetterSelection: ((String) -> Unit)? = null,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    onLongPressSelect: ((String) -> Unit)? = null,
    longPressItems: List<String>? = null,
    longPressDefaultIndex: Int = -1,
    longPressDrawableIds: List<Int>? = null,
    /** 拂动选字母：依次为左、上、右、下（缺的方向保留原手势），长按执行 [onFlickLongPress]。 */
    flickLetters: List<String>? = null,
    onFlickLetter: ((String) -> Unit)? = null,
    onFlickLongPress: (() -> Unit)? = null,
    flickThresholdDp: Float = 24f,
    /** Long-press delay for [longPressItems]; null keeps the default menu delay. */
    longPressTimeoutMillis: Long? = null,
    /** Transparent row-edge space belongs to this key's gestures, but not its keycap. */
    edgeContentPadding: PaddingValues = PaddingValues(0.dp),
    /** 右上角角标文字（如 T9 数字键的数字浮标） */
    badgeText: String? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    swipeFontSize: androidx.compose.ui.unit.TextUnit = 10.sp,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    /**
     * 九键数字键按住 !@# 当 Ctrl 时代表的字母（用户 11-03，见 [com.kingzcheung.xime.keyboard.CtrlShortcuts.t9Letter]）：
     * 拖到这个键上或另一根手指点它发 Ctrl+这个字母，键面换成这个字母的用途。null 时按键自己的字母（26/14 键）。
     */
    ctrlShortcutLetter: Char? = null,
    styleKeyIdOverride: String? = null,
) {
    val customLayout = LocalCustomLayout.current
    val letterGeometry = LocalLetterGeometry.current
    val dragSpace = LocalKeyDragSpace.current
    val outerCoordinates = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val customAccent = LocalCustomAccent.current
    // 玻璃下键帽是按主题文字方向重新提亮/压暗的半透明材质，不是这里算出的底色；
    // 强调色文字要按玻璃键面（与普通文字同一方向的表面）取对比，否则会算成黑字压黑键。
    val glassLabelSurface = if (LocalKeyboardInputPreferences.current.frostedGlass.enabled)
        customLayoutGlassSurface(textColor) else null
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val styleKeyId = if (customStyle.isActive) com.kingzcheung.xime.settings.KeyCustomStyleStore.inferStyleKeyId(
        explicitId = styleKeyIdOverride, letterGroup = letterGroup, text = text) else null
    val resolvedColors = customLayoutKeyColors(customLayout, text, backgroundColor, textColor, customAccent, glassLabelSurface)
    val customSkin = customStyle.resolveSkinColors(styleKeyId, customStyleDark, resolvedColors.first, resolvedColors.second)
    val mergedLetterColors = customStyle.resolveMergedLetterColors(styleKeyId, customStyleDark)
    val hasDirectTextOverride = customStyle.directSkinFor(styleKeyId, customStyleDark)?.textColorArgb != null ||
        customStyle.paletteFor(customStyleDark).keyTextArgb != null ||
        (customSkin != null && mergedLetterColors == null)
    val resolvedBackground = customSkin?.first ?: resolvedColors.first
    val resolvedText = customSkin?.second ?: resolvedColors.second
    // 九键滑行占了 2～9 键的滑动，上滑出数字、角标都滑不出来：这些键的角标改为长按输入，和 26 键滑行一样
    // （用户 11-11「开着滑行长按失效…只有九键不会跳转」：以前照存的「滑动输入」，长按什么都不出）。
    val t9GlideOwnsDrag = LocalT9GlideKeys.current != null && badgeText?.singleOrNull()?.let { it in '2'..'9' } == true
    val symbolInputMode = if (t9GlideOwnsDrag) SymbolInputMode.LONG_PRESS else LocalKeyboardInputPreferences.current.symbolInputMode
    val inputPreferences = LocalKeyboardInputPreferences.current
    val letterSwipeLayout = letterSwipeAvailable(LocalFourteenKeyLayout.current,
        customLayout?.mergedGroups?.isNotEmpty() == true)
    val letters = fourteenKeyLetters(letterGroup, letterSwipeLayout &&
        inputPreferences.fourteenLetterSwipe && onLetterSelection != null)
    var isPressed by remember { mutableStateOf(false) }
    val release = keyReleaseOrShared(onRelease, onPress != null)
    var flickPreview by remember { mutableStateOf<KeyFlickPreview?>(null) }
    var longPressShown by remember { mutableStateOf(false) }
    // 方向圆盘只在手指拂出去或按住一会儿后出现；快速点按不弹（用户 11-03：只点不拂时轮盘让打字发卡）。
    var discRevealed by remember { mutableStateOf(false) }
    val buttonBounds = remember { arrayOf(Rect.Zero) }
    var keyWidthPx by remember { mutableFloatStateOf(0f) }
    // 浮标按这一刻按键的位置画，见 [LiveBounds]。
    val liveBounds = remember { LiveBounds() }

    val view = LocalView.current
    val density = LocalDensity.current
    val flick = flickLetters?.takeIf { onFlickLetter != null && it.isNotEmpty() }
    // Keys whose flick directions are fixed letters (nine-key flick mode, fourteen-key pairs)
    // show the kana direction disc while held. Labels come from the live gesture mapping.
    // 14 键里落单的字母键（l、m，分体或 Shift 拖动时拆开的单字母）和双字母键用同一个方向盘，
    // 不再一个出方向盘、一个键面渐变（用户 10-21）。
    val fourteenSingle = LocalFourteenKeyLayout.current && inputPreferences.fourteenLetterSwipe &&
        text.length == 1 && text[0].lowercaseChar() in 'a'..'z'
    val discKey = inputPreferences.flickDirectionDisc && (flick != null || letters != null || fourteenSingle)
    fun keyPreview(state: SwipeState): KeyFlickPreview? {
        if (discKey && state.movedOffPress()) discRevealed = true
        return discFlickPreview(state.keyFlick, discKey)
    }
    // 按键浮标和方向盘是同一个东西（用户 11-09）：按下先出按键浮标，方向盘一出来就把浮标收掉，
    // 不两个叠着；长按到点换成角标气泡。
    fun forwardPreview(state: SwipeState) {
        val discOwnsPress = discRevealed && state.isPressed && !state.isLongPress && state.keyFlick == null
        onSwipeStateChange?.invoke(if (discOwnsPress) SwipeState() else state, liveBounds.current(buttonBounds[0], "key $text"))
    }
    // In flick mode the held key's own value (the digit) is a one-item long-press popup: it shows
    // what will be entered and commits only on release, like every other long-press choice.
    // 「长按输入」（关闭角标滑动）时和其他布局的角标一样：按满设定时长立刻输入，气泡显示它，松手消失（用户 11-08）。
    val flickLongPressLabel = (badgeText ?: swipeText ?: text).takeIf { onFlickLongPress != null }
    val flickLongPressNow = flickLongPressLabel != null && symbolInputMode == SymbolInputMode.LONG_PRESS
    fun flickAt(index: Int): String? = flick?.getOrNull(index)
    fun flickAction(index: Int): (() -> Unit)? = flickAt(index)?.let { letter -> { onFlickLetter?.invoke(letter); Unit } }
    // 按住符号键当 Ctrl 时，另一根手指点字母发 Ctrl+字母，不打字（用户 10-24）。
    val ctrlTargets = LocalShiftSlideTargets.current
    // 14 键快捷键键面出来前双字母键还没拆开：按点在左半还是右半决定是哪个字母，和拆开后的位置一样（用户 10-31）。
    val ctrlTapFraction = remember { floatArrayOf(0.5f) }
    // 自建布局里的合并键（we、rt）和 14 键一样：按住 Ctrl 时按字母拆开，各出各的快捷键（用户 11-17）。
    val pairedLetterKeys = LocalFourteenKeyLayout.current || customLayout?.mergedGroups?.isNotEmpty() == true
    val tapOrCtrl: () -> Unit = {
        val letters = letterGroup ?: text
        val pick = ctrlShortcutLetter?.toString()
            ?: if (pairedLetterKeys && letters.length == 2 && ctrlTargets?.ctrl == true)
            letters[if (ctrlTapFraction[0] < 0.5f) 0 else 1].toString() else letters
        if (ctrlTargets?.ctrlTap(pick) != true) onClick()
    }
    val letterGlideOwnsDrag = LocalLetterGlide.current && letterGroup?.singleOrNull()?.lowercaseChar()?.let { it in 'a'..'z' } == true
    val reserveDragForGlide = (letterGlideOwnsDrag && symbolInputMode == SymbolInputMode.LONG_PRESS) || t9GlideOwnsDrag
    // 九键滑行接管拖动的数字键往下滑打不出下角标：左下角不画（用户 11-11）。26 键字母滑行改成长按弹出上下两个角标
    // （[withGlideCornerMenu]），下角标打得到，照旧画（用户 11-11「关闭数字行滑行打不出 !@#」）。
    // 「上下滑输入符号」关着时（用户 11-14：关了提示还能滑出符号，要能真关）：直接上屏的角标不接上下滑、也不接长按。
    // 用户给字母设的上下滑动作（撤销、复制这类）和功能键的滑动不是角标，照旧。
    val cornerSymbols = inputPreferences.cornerSymbolInput
    val upSymbol = symbolInputText?.takeIf { it.isNotBlank() }
    val downSymbol = symbolInputDownText?.takeIf { it.isNotBlank() }
    // 上下滑角标关闭但长按菜单仍开着时，键帽角标仍需保留显示（用于提示长按菜单里的上下角标）。
    val cornerReachableByLongPress = !cornerSymbols && !longPressItems.isNullOrEmpty() && inputPreferences.letterLongPressMenu
    val boundCorners = if (cornerSymbols || letterGroup == null || letterGroup.length !in 1..2) null to null
        else letterSwipeCornerLabels(letterGroup.lowercase())
    val upCornerOff = !cornerSymbols && !cornerReachableByLongPress && upSymbol != null && boundCorners.first == null
    val downCornerOff = !cornerSymbols && !cornerReachableByLongPress && downSymbol != null && boundCorners.second == null
    val upCornerLabel = (swipeUpKeyLabel ?: swipeText).takeUnless { upCornerOff }
    val downCornerLabel = swipeDownKeyLabel.takeUnless { reserveDragForGlide && !letterGlideOwnsDrag || downCornerOff }
    val keyOnSwipe = onSwipe.takeUnless { !cornerSymbols && upSymbol != null }
    val keyOnSwipeDown = onSwipeDown.takeUnless { !cornerSymbols && downSymbol != null }
    // 角标提示关着时键上不画角标，滑动时改用气泡显示要输入的符号（用户 11-14：长按有气泡，上下滑没有）。
    val upHint = swipeText?.takeIf { it.isNotEmpty() } ?: upSymbol?.takeIf { keyOnSwipe != null }
    val downHint = swipeDownText?.takeIf { it.isNotEmpty() } ?: downSymbol?.takeIf { keyOnSwipeDown != null }
    val cornerShown = !upCornerLabel.isNullOrEmpty() || !downCornerLabel.isNullOrEmpty()
    // 滑到哪个键按哪个键（用户 11-14，像三星键盘）：滑行和「上下滑输入符号」都关着、整个键盘滑动移光标也关着时才有。
    val slideTaps = !cornerSymbols && !reserveDragForGlide && !LocalLetterGlide.current && LocalT9GlideKeys.current == null &&
        inputPreferences.cursorGesture != CursorGestureMode.KEYBOARD && ctrlTargets != null
    // 这个键在键盘坐标里的左上角（和 Shift 拖动用的 dragBounds 同一坐标），手指在键里的位置加上它就是键盘坐标。
    val slideOrigin = remember { floatArrayOf(0f, 0f) }
    val menuKeyboard = LocalLongPressMenuKeyboard.current
    // 长按选项条在本键坐标里的位置，和气泡按同样的键、键盘位置算（见 processSwipeState 换成键盘坐标那一步）。
    val longPressMenuCells: (Int, Boolean) -> LongPressMenuCells = { count, iconMenu ->
        val key = liveBounds.current(buttonBounds[0], "key $text")
        val keyboard = menuKeyboard?.invoke()
        val keyLeft = if (keyboard != null) key.left - keyboard.left else 0f
        val cells = KeyboardKeyMetrics.longPressMenuCells(keyLeft, key.width, count, iconMenu,
            keyboard?.width, with(density) { KeyboardKeyMetrics.LongPressMenuMargin.toPx() }, longPressDefaultIndex)
        cells.copy(left = cells.left - keyLeft)
    }
    val gestureActions = if (flick != null) KeyGestureActions(
        // 拂动：方向固定对应字母，不随角标方向反转；数字等改为长按。
        text = text,
        onTap = tapOrCtrl,
        onPress = { isPressed = true; discRevealed = false; onPress?.invoke() },
        onRelease = { isPressed = false; release?.invoke() },
        onPreview = { flickPreview = keyPreview(it); longPressShown = it.isLongPress; forwardPreview(it) },
        inlineVerticalPreview = true,
        inlineHorizontalPreview = true,
        leftText = flickAt(0), onLeft = flickAction(0),
        upText = flickAt(1), onUp = flickAction(1)?.let { action -> { _: String -> action() } },
        rightText = flickAt(2), onRight = flickAction(2),
        downText = flickAt(3) ?: swipeDownText,
        downPreviewText = flickAt(3) ?: swipeDownKeyLabel?.takeIf { it.isNotEmpty() } ?: swipeDownText,
        onDown = flickAction(3)?.let { action -> { _: String -> action() } } ?: keyOnSwipeDown,
        horizontalThresholdDp = flickThresholdDp,
        verticalThresholdDp = flickThresholdDp,
        reserveHorizontalSwipe = true,
        freeDirection = true,
        keyWidth = keyWidthPx,
        longPressItems = if (flickLongPressNow) emptyList() else listOfNotNull(flickLongPressLabel),
        onLongPressSelect = if (flickLongPressNow) null else { _ -> onFlickLongPress?.invoke() },
        onLongPress = if (flickLongPressNow) { { onFlickLongPress?.invoke() } } else null,
        longPressBubbleText = flickLongPressLabel?.takeIf { flickLongPressNow },
        longPressTimeoutMillis = if (flickLongPressNow) inputPreferences.symbolLongPressMs else 300L,
        onLongPressFeedback = { view.performKeyboardHaptic(android.view.HapticFeedbackConstants.LONG_PRESS) },
    ) else KeyGestureActions(
        text = text,
        onTap = tapOrCtrl,
        onPress = { isPressed = true; discRevealed = false; onPress?.invoke() },
        onRelease = { isPressed = false; release?.invoke() },
        // 长按到点后（角标已输入或弹出菜单）方向盘收起，和拂动键一样只留长按气泡。
        onPreview = { flickPreview = keyPreview(it); longPressShown = it.isLongPress; forwardPreview(it) },
        // 键上画着角标时在键内渐变预览；角标符号都没画出来时弹气泡（和长按一样）。
        inlineVerticalPreview = cornerShown || (upSymbol == null && downSymbol == null),
        upText = upHint,
        downText = downHint,
        upPreviewText = swipeUpKeyLabel?.takeIf { it.isNotEmpty() } ?: upHint,
        downPreviewText = swipeDownKeyLabel?.takeIf { it.isNotEmpty() } ?: downHint,
        onUp = keyOnSwipe,
        onDown = keyOnSwipeDown,
        longPressItems = longPressItems.orEmpty(),
        longPressDefaultIndex = longPressDefaultIndex,
        onLeft = letters?.let { { onLetterSelection?.invoke(it.first); Unit } } ?: onSwipeLeft,
        // 「字母键显示大写」只改显示：方向提示跟键帽一样大写，送出的仍是 letters 原样。
        leftText = letters?.first?.let { if (inputPreferences.uppercaseKeyLabels) it.uppercase() else it } ?: swipeLeftText,
        onRight = letters?.let { { onLetterSelection?.invoke(it.second); Unit } } ?: onSwipeRight,
        rightText = letters?.second?.let { if (inputPreferences.uppercaseKeyLabels) it.uppercase() else it } ?: swipeRightText,
        horizontalThresholdDp = if (letters != null) normalizeLetterSwipeDistance(inputPreferences.fourteenLetterSwipeDp) else 50f,
        // 上下滑输入符号要滑多远（#426，默认 50dp 和原来一样）；拂动键（上面那支）照旧用拂动距离。
        verticalThresholdDp = normalizeSymbolSwipeDistance(inputPreferences.symbolSwipeDp),
        reserveHorizontalSwipe = letters != null,
        // With the four-way disc shown, 14-key pairs re-aim freely like kana and nine-key flicks;
        // the in-key mode keeps the 26-key axis lock.
        freeDirection = letters != null && inputPreferences.flickDirectionDisc,
        // 横滑动作（如九键 0 键左滑「上一项」）和上下滑一样在键内渐变，不再弹旧的滑动浮窗（用户 10-24）。
        inlineHorizontalPreview = true,
        longPressDrawableIds = longPressDrawableIds.orEmpty(),
        keyWidth = keyWidthPx,
        longPressMenuCells = longPressMenuCells,
        onLongPressSelect = onLongPressSelect,
        longPressTimeoutMillis = longPressTimeoutMillis ?: inputPreferences.symbolLongPressMs.takeIf { !longPressItems.isNullOrEmpty() },
        onLongPressFeedback = { view.performKeyboardHaptic(android.view.HapticFeedbackConstants.LONG_PRESS) },
    ).let { actions ->
        // 只要已有长按菜单（如字母键长按气泡、注音逗号标点菜单），一律保持松手确认的悬浮菜单，不再被旧长按立刻上屏覆盖。
        if (!longPressItems.isNullOrEmpty()) actions
        else if (!cornerSymbols) actions
        else if (longPressMenuFirst && !longPressItems.isNullOrEmpty()) actions
        // 26 键滑行开着时字母键若未开字母菜单且处于旧长按模式：长按弹出上下两个角标，挪过去松手选。
        else if (letterGlideOwnsDrag && symbolInputMode == SymbolInputMode.LONG_PRESS)
            actions.withGlideCornerMenu(symbolInputText, symbolInputDownText,
                inputPreferences.symbolLongPressMs, topRowDigitSwipe = glideTopRow && symbolInputText?.singleOrNull()?.isDigit() == true)
        // 底排标点固定上滑（空格两侧标点、数字键盘点键）：仅角标上下滑开着时生效。
        else actions.withSymbolInput(if (keepSymbolSwipeOnLongPress) SymbolInputMode.LONG_PRESS else symbolInputMode,
            symbolInputText, keepSymbolSwipeOnLongPress, inputPreferences.symbolLongPressMs)
    }.let {
        if (followSymbolSwipeDirection) it.withSymbolSwipeDirection(inputPreferences.reverseSymbolSwipe) else it
    }
    val inputActions = LocalKeyboardInputActions.current
    val bindings = if (inputActions.englishLetters) inputPreferences.englishLetterSwipes else inputPreferences.chineseLetterSwipes
    val effectiveActions = if (bindings.isEmpty() || flick != null ||
        letterGroup == null || letterGroup.length !in 1..2 || inputActions.onLetterSwipeAction == null) gestureActions
    else {
        val lowerGroup = letterGroup.lowercase()
        // 14 键与自定义合键布局的左右滑保留给选字母，只套用上下滑自定义动作。
        val activeBindings = if (letterSwipeLayout || lowerGroup.length == 2) {
            bindings.filterKeys { it == "$lowerGroup.up" || it == "$lowerGroup.down" }
        } else bindings
        if (activeBindings.isEmpty()) gestureActions
        else gestureActions.withLetterSwipes(lowerGroup, activeBindings, inputActions.onLetterSwipeAction)
    }
    // 26 键单字母触屏点按：按下瞬间用与 pointerInput 同一外框节点把落点换算到键盘卡片坐标，
    // 按 LetterGeometry 快照计算邻键空间代价（分体右侧镜像 G 已禁用 letterGeometry，自动跳过）。
    val tapSpatialLetter = (letterGroup ?: text).singleOrNull()?.lowercaseChar()
        ?.takeIf { it in 'a'..'z' && !pairedLetterKeys && flick == null && letterGeometry != null }
    val spatialActions = if (tapSpatialLetter != null && letterGeometry != null) effectiveActions.copy(
        onDownSample = { downPos ->
            val outer = outerCoordinates[0]
            val card = dragSpace.card
            if (outer != null && outer.isAttached && (card == null || card.isAttached)) {
                val pt = dragSpace.point(outer, downPos)
                com.kingzcheung.xime.keyboard.TapSpatialModel.computeSample(
                    tapSpatialLetter, pt.x, pt.y, letterGeometry.snapshot(),
                )
            } else null
        },
        onTapWithSample = { sample ->
            com.kingzcheung.xime.keyboard.TapSpatialBridge.withPendingSample(
                sample as? com.kingzcheung.xime.keyboard.TapKeySample,
            ) { effectiveActions.onTap() }
        },
    ) else effectiveActions
    val currentActions by rememberUpdatedState(spatialActions.let { actions ->
        // 没有任何方向手势的键：滑出去以后交给键盘找手指下的键，松手按那个键。
        if (!slideTaps || ctrlTargets == null || actions.onUp != null || actions.onDown != null || actions.onLeft != null ||
            actions.onRight != null || actions.freeDirection || actions.blockUpSwipe || actions.blockDownSwipe) actions
        else actions.copy(
            slideOver = { p -> ctrlTargets.slideOver(Offset(slideOrigin[0] + p.x, slideOrigin[1] + p.y)) },
            slideRelease = { ctrlTargets.slideRelease() },
            slideCancel = { ctrlTargets.slideCancel() },
        )
    })

    // 同一组文字只建一次：手指移动时圆盘不因标签“换了个对象”而整个重画。
    val discLabels = if (flick == null && letters == null && !fourteenSingle) null else effectiveActions.let { actions ->
        val left = actions.leftText
        val up = actions.upPreviewText ?: actions.upText
        val right = actions.rightText
        val down = actions.downPreviewText ?: actions.downText
        remember(text, left, up, right, down) {
            buildMap {
                put(KanaFlickDirection.TAP, text)
                left?.let { put(KanaFlickDirection.LEFT, it) }
                up?.let { put(KanaFlickDirection.UP, it) }
                right?.let { put(KanaFlickDirection.RIGHT, it) }
                down?.let { put(KanaFlickDirection.DOWN, it) }
            }.filterValues { it.isNotEmpty() }
        }
    }
    val discDirection = flickPreview?.takeIf { it.progress >= 1f }?.let { preview ->
        when (preview.origin) {
            KeyFlickOrigin.LEFT -> KanaFlickDirection.LEFT
            KeyFlickOrigin.RIGHT -> KanaFlickDirection.RIGHT
            KeyFlickOrigin.TOP, KeyFlickOrigin.TOP_END ->
                if (discLabels?.get(KanaFlickDirection.DOWN) == preview.text &&
                    discLabels[KanaFlickDirection.UP] != preview.text) KanaFlickDirection.DOWN else KanaFlickDirection.UP
            KeyFlickOrigin.BOTTOM, KeyFlickOrigin.BOTTOM_START ->
                if (discLabels?.get(KanaFlickDirection.UP) == preview.text &&
                    discLabels[KanaFlickDirection.DOWN] != preview.text) KanaFlickDirection.UP else KanaFlickDirection.DOWN
        }
    } ?: KanaFlickDirection.TAP
    // 「长按输入」时按住就是要长按出角标：方向盘不再按住 180 毫秒就弹，免得按下去先冒出方向盘再换成角标气泡；
    // 拂出去时照样出方向盘（用户 11-09：按下时不出气泡，到点输入时才出，松手消失）。
    val holdCommitsSymbol = gestureActions.longPressBubbleText != null
    if (discKey && !holdCommitsSymbol) LaunchedEffect(isPressed) {
        if (isPressed) {
            delay(FLICK_DISC_HOLD_MS)
            discRevealed = true
            if (!longPressShown) onSwipeStateChange?.invoke(SwipeState(), liveBounds.current(buttonBounds[0], "key $text"))
        }
    }
    val showDisc = inputPreferences.flickDirectionDisc && isPressed && discRevealed && !longPressShown &&
        discLabels != null && discLabels.size > 1
    val flickFade = rememberKeyFlickFade(flickPreview)

    val shiftTargets = LocalShiftSlideTargets.current
    var dragBounds by remember { mutableStateOf(Rect.Zero) }
    val shiftToken = remember { Any() }
    val maxShiftLetters = if (pairedLetterKeys) 2 else 1
    // 俄、韩、西、德语键盘上的 й ㅂ ñ ä 也是字母键：Shift 拖过去打大写、按住 !@# 当 Ctrl（用户 11-17）。
    val shiftLetters = (letterGroup ?: text).takeIf { group ->
        group.length in 1..maxShiftLetters && group.all(com.kingzcheung.xime.settings.LetterLanguage::isKeyLetter)
    }
    val currentLetterSelection by rememberUpdatedState(onLetterSelection)
    androidx.compose.runtime.DisposableEffect(shiftTargets, shiftToken) {
        onDispose { shiftTargets?.remove(shiftToken) }
    }
    androidx.compose.runtime.SideEffect {
        if (ctrlShortcutLetter != null) shiftTargets?.putCtrl(shiftToken, ctrlShortcutLetter, dragBounds)
        else if (shiftLetters != null) shiftTargets?.put(shiftToken, shiftLetters, dragBounds) { uppercase ->
            currentActions.onPress()
            try { currentLetterSelection?.invoke(uppercase) ?: currentActions.onTap() }
            finally { currentActions.onRelease() }
        } else shiftTargets?.remove(shiftToken)
    }
    val shiftHovered = (shiftLetters != null || ctrlShortcutLetter != null) && shiftTargets?.hovered?.bounds?.center?.let(dragBounds::contains) == true
    // 滑到哪个键按哪个键：每个键都登记位置和点按；手指滑到的键画按下，按下的那个键滑走以后不再画按下。
    val slideToken = remember { Any() }
    androidx.compose.runtime.DisposableEffect(shiftTargets, slideToken) {
        onDispose { shiftTargets?.removeSlideTap(slideToken) }
    }
    androidx.compose.runtime.SideEffect {
        if (slideTaps && dragBounds != Rect.Zero) shiftTargets?.putSlideTap(slideToken, dragBounds) {
            currentActions.onPress()
            try { currentActions.onTap() } finally { currentActions.onRelease() }
        } else shiftTargets?.removeSlideTap(slideToken)
    }
    val slideHovered = shiftTargets?.slideHovered === slideToken
    val pressedLook = (isPressed && !(shiftTargets?.sliding == true && !slideHovered)) || shiftHovered || slideHovered
    // 炫光跟着手指走（用户 11-16）：滑到的键亮，起手的键滑走就淡出；其余键不参与（null），不因开始滑动而重组动画。
    val slideGlow = when {
        slideHovered -> true
        isPressed && shiftTargets?.sliding == true -> false
        else -> null
    }
    // 按住符号键当 Ctrl：单字母键换成快捷键键面（用户 10-24）；按满时限才换，渐变出来，松手立刻换回（用户 10-31）。
    // 九键数字键换成它代表的字母的用途，左上角写数字（用户 11-03）。
    // 俄、韩语键盘按位置换成 26 键的字母（ЙЦУКЕН 的 с 是 Ctrl+C）；ñ、х 这类没有对应字母的键不换键面。
    val ctrlRawChar = (ctrlShortcutLetter ?: shiftLetters?.singleOrNull()?.let { shiftTargets?.ctrlLetter(it) })
        ?.takeIf { shiftTargets?.ctrlFaces == true }
    val ctrlBindingKeyId = ctrlRawChar?.let { ch ->
        if (ctrlShortcutLetter != null && ch in '1'..'9') "t9_$ch" else ch.lowercaseChar().toString()
    }
    val resolvedCtrlBinding = ctrlBindingKeyId?.let { keyId ->
        com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveBinding(
            keyId, inputPreferences.ctrlBindings, inputPreferences.t9CtrlShortcuts
        )
    }
    val ctrlLetter = ctrlRawChar?.takeIf { resolvedCtrlBinding != com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE }
    val ctrlActionLabel = resolvedCtrlBinding?.let { com.kingzcheung.xime.keyboard.CtrlShortcuts.faceLabel(it) }
    // 从 0 起渐变：14 键这时才拆成单字母键，新键也要渐变出来，不能一出现就是快捷键键面。
    val ctrlFade = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(ctrlLetter != null) {
        if (ctrlLetter != null) ctrlFade.animateTo(1f, androidx.compose.animation.core.tween(CTRL_FACE_FADE_MS))
        else ctrlFade.snapTo(0f)
    }
    // 双拼键位提示：这个键代表的翘舌声母和韵母（只在开着开关的双拼 26 键有）。开着时所有字母键都不画上下角标
    // （没有提示的 a、e 也一样），滑动照常。
    val doublePinyinHints = LocalDoublePinyinKeyHints.current
    val doublePinyinHint = doublePinyinHints?.forKey(letterGroup ?: text)
    val dpHidesCorners = doublePinyinHints?.hidesCornerLabels(letterGroup ?: text) == true
    // 开着上方或下方角标提示时，角标不藏，和键位提示分层排开，由 DoublePinyinCornerFace 一起画（用户 11-01 去掉了
    // 「和角标一起显示」开关；以前打开过它的照旧分层）。紧凑键面不支持，照旧藏角标。
    val dpWithCorners = dpHidesCorners && layoutMode != ButtonLayout.COMPACT &&
        LocalKeyboardInputPreferences.current.let { it.doublePinyinKeyHintsWithCorners || it.swipeUpHints || it.swipeDownHints }

    val frostedGlass = LocalKeyboardInputPreferences.current.frostedGlass
    val hexagonal = LocalHoneycombKeys.current && (letterGroup ?: text).let { it.length == 1 && it[0].lowercaseChar() in 'a'..'z' }
    val keyCornerRadius = if (KeyShapes.current.isSeamless) 0.dp else customStyle.resolveCornerRadius(styleKeyId, LocalKeyCornerRadius.current)
    val keyClipShape = remember(keyCornerRadius, hexagonal) { if (hexagonal) HexagonShape else RoundedCornerShape(keyCornerRadius) }
    val shadowModifier = remember(shadowEnabled, shadowElevation, keyCornerRadius, KeyShapes.current, density, resolvedBackground, frostedGlass.enabled, hexagonal) {
        if (shadowEnabled && !frostedGlass.enabled && !hexagonal && !KeyShapes.current.isSeamless && resolvedBackground.alpha > 0.01f) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { keyCornerRadius.toPx() }
            val color = crispShadowColor(resolvedBackground)
            Modifier.drawBehind {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(0f, offsetPx),
                    size = size,
                    cornerRadius = CornerRadius(cornerPx)
                )
            }
        } else Modifier
    }
    val swipeKeySkinImageFile = customStyle.resolveKeyImageFile(styleKeyId, com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current)
    val swipeKeySkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(swipeKeySkinImageFile)
    val swipeKeySkinImageAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current)
    val swipeBgFill = if (customSkin != null) {
        customSkinStateFill(resolvedBackground, resolvedText, isPressed = pressedLook, isHighlighted = isHighlighted, useAlphaFade = true)
    } else frostedKeyColor(
        resolvedBackground, if (frostedGlass.enabled) textColor else resolvedText, frostedGlass,
        legacyStateColor = if (pressedLook) resolvedBackground.copy(alpha = 0.7f)
        else if (isHighlighted) resolvedBackground.copy(alpha = 0.8f)
        else resolvedBackground,
        pressed = pressedLook, highlighted = isHighlighted,
        opacityScale = glassFunctionKeyScale(resolvedBackground),
        functionDepth = glassFunctionKeyDepth(resolvedBackground),
    )
    val applySwipeMaterial = swipeKeySkinImage != null || resolvedBackground.alpha > 0.01f
    val keyLabelFontFamily = AppFonts.keyLabelFontFamily
    val keyFontFamily = AppFonts.keyFontFamily
    val effectiveEdgePadding = if (KeyShapes.current.isSeamless) PaddingValues(0.dp) else edgeContentPadding
    val swipeVisualPadding = customStyle.resolveVisualPadding(styleKeyId, scaledKeyVisualPadding())

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .onGloballyPositioned { coordinates -> outerCoordinates[0] = coordinates }
            .then(if (shiftLetters?.length == 2) Modifier.pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    ctrlTapFraction[0] = if (size.width > 0) down.position.x / size.width else 0.5f
                }
            } else Modifier)
            .pointerInput(reserveDragForGlide, letterGlideOwnsDrag) {
                // 滑行没接管的拖动抬手仍算点按（用户 11-10：快打一句吞一半的键）。
                detectExclusiveKeyGestures(reserveDragForGlide, letterGlide = letterGlideOwnsDrag) { currentActions }
            }
            .padding(effectiveEdgePadding)
            .onGloballyPositioned { coordinates ->
                val rootBounds = coordinates.boundsInRoot()
                buttonBounds[0] = rootBounds
                val width = coordinates.size.width.toFloat()
                if (keyWidthPx != width) keyWidthPx = width
                liveBounds.coordinates = coordinates
                if (shiftTargets != null) dragBounds = if (dragSpace.card == null) rootBounds else dragSpace.bounds(coordinates)
                // 手势里的坐标从加 edgeContentPadding 之前的外框量起：减掉左、上边距才是键盘坐标的原点。
                slideOrigin[0] = dragBounds.left - with(density) { effectiveEdgePadding.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr).toPx() }
                slideOrigin[1] = dragBounds.top - with(density) { effectiveEdgePadding.calculateTopPadding().toPx() }
                // 滑行的键位与轨迹同在键盘卡片坐标里：悬浮键盘旋转后 boundsInRoot 是斜放键的外接框，滑行会落到别的键。
                letterGeometry?.place(text, if (dragSpace.card == null) rootBounds else dragSpace.bounds(coordinates), letterGroup)
            }
            .padding(swipeVisualPadding)
            .then(if (hexagonal) Modifier.honeycombCap() else Modifier)
            .keyGlow(Modifier.then(shadowModifier)
            .clip(keyClipShape)
            .background(swipeBgFill)
            .then(if (swipeKeySkinImage != null) {
                Modifier.drawBehind {
                    val srcW = swipeKeySkinImage.width.toFloat().coerceAtLeast(1f)
                    val srcH = swipeKeySkinImage.height.toFloat().coerceAtLeast(1f)
                    val fillScale = maxOf(size.width / srcW, size.height / srcH)
                    val drawW = (srcW * fillScale).toInt().coerceAtLeast(1)
                    val drawH = (srcH * fillScale).toInt().coerceAtLeast(1)
                    val dx = ((size.width - drawW) / 2f).toInt()
                    val dy = ((size.height - drawH) / 2f).toInt()
                    drawImage(
                        image = swipeKeySkinImage,
                        dstOffset = androidx.compose.ui.unit.IntOffset(dx, dy),
                        dstSize = androidx.compose.ui.unit.IntSize(drawW, drawH),
                        alpha = (swipeKeySkinImageAlpha * (if (pressedLook) 0.78f else 1f)).coerceIn(0f, 1f),
                    )
                }
            } else Modifier).keyHeldHighlight(pressedLook),
                applyMaterial = applySwipeMaterial,
                // 键缝动效的长按进度：按这个键实际生效的那套手势算（角标长按、长按菜单、九键数字），没有长按就不画。
                gapLightHoldMillis = effectiveActions.longPressDelayMillis(
                    androidx.compose.ui.platform.LocalViewConfiguration.current.longPressTimeoutMillis),
                slideLit = slideGlow,
                cornerRadiusOverride = keyCornerRadius)
            .then(if (hexagonal) Modifier.honeycombLabelArea() else Modifier),
        contentAlignment = if (layoutMode == ButtonLayout.COMPACT) Alignment.TopStart else Alignment.Center
    ) {
        val studioTypo = customStyle.activeTypography()
        val cornerOpacity = LocalKeyboardInputPreferences.current.cornerHintOpacity
        val studioSubColor = customStyle.paletteFor(com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current).keySubTextArgb?.let {
            val c = Color(it)
            c.copy(alpha = (c.alpha * cornerOpacity).coerceIn(0f, 1f))
        }
        val contentScale = keyContentScale(maxWidth.value, maxHeight.value)
        val defaultFontSize = KeyboardKeyMetrics.LabelSize.value
        val labelSize = keyLabelSizeSp(text,
            if (fontSize != androidx.compose.ui.unit.TextUnit.Unspecified) fontSize.value else defaultFontSize,
            maxWidth.value, maxHeight.value, density.fontScale,
            LocalKeyboardInputPreferences.current.keyTextScale) * (studioTypo.keyTextScale ?: 1f)
        val hintScale = adaptiveHintScale(contentScale)
        val effectiveSwipeFontSize = (swipeHintFontSp(swipeFontSize.value, contentScale) * (studioTypo.keySubTextScale ?: 1f)).sp
        // 实际键帽太小时只留主字符，灰色上下滑提示不再挤在键面上。
        val hintsVisible = showKeyHints(maxWidth.value, maxHeight.value, LocalDpPerMillimeter.current)
        val compactIconSize = keyIconSizeDp(maxWidth.value, maxHeight.value, 16f).dp
        val mainIconSize = keyIconSizeDp(maxWidth.value, maxHeight.value, iconSizeDp).dp
        val keyHeight = maxHeight
        // 快捷键键面画在里层 Box 里，那里拿不到 BoxWithConstraints 的 maxWidth，先取出来。
        val keyWidthDp = maxWidth.value
        // 和角标一起显示时键面实际写的上下角标（截短规则同下面单独画角标时）。
        val dpUpCorner = upCornerLabel?.takeIf { it.isNotEmpty() && it != badgeText }
            ?.let { punctuationKeyLabel(if (it.length <= 4) it else it.take(4)) }
        val dpDownCorner = downCornerLabel?.takeIf { it.isNotEmpty() }
            ?.let { punctuationKeyLabel(if (it.length <= 4) it else it.take(4)) }
        // 放不下（键太小）时为 null：这个键退回只画键位提示、不画角标，不让两者重叠。
        val dpCornerLayout = if (dpWithCorners && hintsVisible) fitDoublePinyinWithCorners(
            doublePinyinHint?.initial, doublePinyinHint?.finals.orEmpty(), dpUpCorner, dpDownCorner,
            maxWidth.value, maxHeight.value, effectiveSwipeFontSize.value, labelSize, density.fontScale) else null
        val dpHint = doublePinyinHint?.takeIf { hintsVisible && dpCornerLayout == null }
        val dpFinals = dpHint?.let { fitDoublePinyinFinals(it.finals, maxWidth.value - 6f, maxHeight.value * 0.42f,
            effectiveSwipeFontSize.value, density.fontScale) }
        Box(Modifier.fillMaxSize().graphicsLayer {
            alpha = (1f - if (ctrlLetter != null) ctrlFade.value else 0f) * (if (showDisc) 1f else 1f - flickFade.strongest)
        }, contentAlignment = if (layoutMode == ButtonLayout.COMPACT) Alignment.TopStart else Alignment.Center) {
            if (layoutMode == ButtonLayout.COMPACT) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (icon != null) {
                        Icon(
                            painter = icon,
                            contentDescription = text,
                            tint = resolvedText,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(top = 2.dp, start = 4.dp)
                                .size(compactIconSize)
                        )
                    } else {
                        Text(
                            text = customLayoutLabel(
                                customLayout, punctuationKeyLabel(text), glassLabelSurface ?: resolvedBackground,
                                customAccent, resolvedText,
                                letterColors = mergedLetterColors,
                                overrideVowelTint = hasDirectTextOverride,
                            ),
                            color = resolvedText,
                            fontSize = labelSize.sp,
                            fontWeight = studioTypo.keyWeightOr(if (text.length > 2) FontWeight.Medium else FontWeight.Normal),
                            textAlign = TextAlign.Start,
                            maxLines = 1,
                            lineHeight = (labelSize * 1.2f).sp,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(top = 2.dp, start = 4.dp),
                            fontFamily = keyFontFamily
                        )
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .fillMaxHeight()
                            .padding(start = 4.dp, top = 4.dp, end = 4.dp, bottom = 2.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        val swipeUpHint = upCornerLabel
                        if (hintsVisible && !dpHidesCorners && flickPreview?.fromTop != true && !swipeUpHint.isNullOrEmpty()) {
                            val displayText = if (swipeUpHint.length <= 2) swipeUpHint else swipeUpHint.take(2)
                            Text(
                                text = punctuationKeyLabel(displayText),
                                color = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.6f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                                fontSize = effectiveSwipeFontSize,
                                fontWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                lineHeight = 1.sp
                            )
                        }

                        val swipeDownHint = downCornerLabel
                        if (hintsVisible && !dpHidesCorners && flickPreview?.fromTop != false && !swipeDownHint.isNullOrEmpty()) {
                            val hasChinese = swipeDownHint.any { it in '\u4e00'..'\u9fff' || it in '\u3400'..'\u4dbf' || it in '\uf900'..'\ufaff' }
                            val adjustedFontSize = if (hasChinese && effectiveSwipeFontSize > 6.sp) (effectiveSwipeFontSize.value * 0.85f).sp else effectiveSwipeFontSize
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.BottomStart
                            ) {
                                val displayText = if (swipeDownHint.length <= 12) swipeDownHint else swipeDownHint.take(12)
                                Text(
                                    text = punctuationKeyLabel(displayText),
                                    color = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.7f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                                    fontSize = adjustedFontSize,
                                    fontWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
                                    textAlign = TextAlign.Start,
                                    maxLines = 3,
                                    lineHeight = adjustedFontSize,
                                    fontFamily = keyLabelFontFamily
                                )
                            }
                        }
                    }
                }
            } else {
                if (icon != null) {
                    Icon(
                        painter = icon,
                        contentDescription = text,
                        tint = resolvedText,
                        modifier = Modifier.size(mainIconSize)
                    )
                } else {
                    val mainLabel = customLayoutLabel(
                        customLayout, punctuationKeyLabel(text), glassLabelSurface ?: resolvedBackground,
                        customAccent, resolvedText,
                        letterColors = mergedLetterColors,
                        overrideVowelTint = hasDirectTextOverride,
                    )
                    // 笔画键 一丨丿丶乛 按同一线宽自己画，不随手机字体变细、粗细不一（见 [keycapStrokeLabel]）。
                    val strokeLabel = keycapStrokeLabel(mainLabel)
                    Text(
                        text = strokeLabel ?: mainLabel,
                        inlineContent = if (strokeLabel != null) keycapStrokeInlineContent(mainLabel.text, resolvedText) else emptyMap(),
                        // 双拼键位提示的韵母在字母下面：同一排所有字母键统一上移，保证有无注音、单双行韵母的字母齐平。
                        modifier = Modifier.fillMaxWidth().offset(y = if (dpCornerLayout != null) dpCornerLayout.letterOffsetDp.dp
                            else if (dpHidesCorners && hintsVisible) doublePinyinUniformLetterOffsetDp(effectiveSwipeFontSize.value, density.fontScale).dp
                            else if (hintsVisible && !upCornerLabel.isNullOrEmpty() && keyHeight >= 40.dp) 2.dp else 0.dp)
                            // 和角标一起显示：字母框固定为 1.2 倍字号高、居中、超出裁掉，备用字体（全角分号等）不会伸进上下层。
                            .then(if (dpCornerLayout != null) Modifier
                                .height((dpCornerLayout.letterSp * 1.2f * density.fontScale).dp)
                                .clipToBounds().wrapContentHeight(unbounded = true) else Modifier),
                        color = resolvedText,
                        fontSize = (dpCornerLayout?.letterSp ?: labelSize).sp,
                        lineHeight = ((dpCornerLayout?.letterSp ?: labelSize) * 1.2f).sp,
                        fontWeight = studioTypo.keyWeightOr(if (text.length > 2) FontWeight.Medium else FontWeight.Normal),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        fontFamily = keyFontFamily
                    )
                }

                // 上滑提示与角标文字相同（如九键/笔画上滑输入键面数字）时不再重复渲染提示，
                // 角标已表达该信息；swipeText 状态保持非空，上滑触发与气泡不受影响。
                if (hintsVisible && !dpHidesCorners && flickPreview?.fromTop != true && !upCornerLabel.isNullOrEmpty() && upCornerLabel != badgeText) {
                    val keyLabel = upCornerLabel
                    val displayText = if (keyLabel.length <= 4) keyLabel else keyLabel.take(4)
                    val upAlign = when (customStyle.upCornerAlign) {
                        com.kingzcheung.xime.settings.KeyCustomStyleConfig.CORNER_ALIGN_START -> Alignment.TopStart
                        com.kingzcheung.xime.settings.KeyCustomStyleConfig.CORNER_ALIGN_CENTER -> Alignment.TopCenter
                        else -> Alignment.TopEnd
                    }
                    val upPadMod = when (upAlign) {
                        Alignment.TopStart -> Modifier.padding(top = 2.dp, start = 5.dp)
                        Alignment.TopCenter -> Modifier.padding(top = 2.dp)
                        else -> Modifier.padding(top = 2.dp, end = 5.dp)
                    }
                    Text(
                        text = punctuationKeyLabel(displayText),
                        color = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.6f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                        fontSize = effectiveSwipeFontSize,
                        lineHeight = (effectiveSwipeFontSize.value * 1.2f).sp,
                        fontWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.align(upAlign).then(upPadMod),
                        fontFamily = keyLabelFontFamily
                    )
                }

                if (hintsVisible && !dpHidesCorners && flickPreview?.fromTop != false && !downCornerLabel.isNullOrEmpty()) {
                    val displayText = if (downCornerLabel.length <= 4) downCornerLabel else downCornerLabel.take(4)
                    val downAlign = when (customStyle.downCornerAlign) {
                        com.kingzcheung.xime.settings.KeyCustomStyleConfig.CORNER_ALIGN_CENTER -> Alignment.BottomCenter
                        com.kingzcheung.xime.settings.KeyCustomStyleConfig.CORNER_ALIGN_END -> Alignment.BottomEnd
                        else -> Alignment.BottomStart
                    }
                    val downPadMod = when (downAlign) {
                        Alignment.BottomCenter -> Modifier.padding(bottom = 2.dp)
                        Alignment.BottomEnd -> Modifier.padding(bottom = 2.dp, end = 5.dp)
                        else -> Modifier.padding(bottom = 2.dp, start = 5.dp)
                    }
                    Text(
                        text = punctuationKeyLabel(displayText),
                        color = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.5f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                        fontSize = effectiveSwipeFontSize,
                        lineHeight = (effectiveSwipeFontSize.value * 1.2f).sp,
                        fontWeight = studioTypo.keySubWeightOr(FontWeight.Normal),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.align(downAlign).then(downPadMod),
                        fontFamily = keyLabelFontFamily
                    )
                }

                if (badgeText != null && !(flickPreview?.fromTop == true && flickPreview?.text == badgeText)) {
                    Text(
                        text = badgeText,
                        color = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.5f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                        fontSize = (10f * hintScale).sp,
                        fontWeight = studioTypo.keySubWeightOr(FontWeight.Normal),
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        lineHeight = 1.sp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 6.dp)
                    )
                }
            }
            if (dpCornerLayout != null) DoublePinyinCornerFace(doublePinyinHint, dpCornerLayout,
                upCorner = dpUpCorner?.takeIf { flickPreview?.fromTop != true },
                downCorner = dpDownCorner?.takeIf { flickPreview?.fromTop != false },
                initialColor = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.7f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                finalsColor = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.6f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                upColor = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.6f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                downColor = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.5f, LocalKeyboardInputPreferences.current.cornerHintOpacity), fontFamily = keyLabelFontFamily)
            if (dpHint != null) DoublePinyinKeyHintFace(dpHint, dpFinals, effectiveSwipeFontSize,
                initialColor = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.7f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                finalsColor = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.6f, LocalKeyboardInputPreferences.current.cornerHintOpacity), fontFamily = keyLabelFontFamily)
        }
        if (ctrlLetter != null) Box(Modifier.matchParentSize().graphicsLayer { alpha = ctrlFade.value }) {
            CtrlShortcutFace(
                letter = ctrlLetter,
                textColor = resolvedText,
                frostedGlass = frostedGlass,
                labelSp = labelSize,
                hintSize = effectiveSwipeFontSize,
                hintsVisible = hintsVisible,
                keyWidthDp = keyWidthDp,
                fontFamily = keyFontFamily,
                cornerLabel = badgeText?.takeIf { ctrlShortcutLetter != null } ?: ctrlLetter.uppercase(),
                actionOverride = ctrlActionLabel,
                useOverride = true,
            )
        }
        else if (showDisc && discLabels != null) {
            KanaDirectionIndicator(discDirection, MaterialTheme.colorScheme.primary.copy(alpha = .6f))
            DirectionDiscPreview(discLabels, discDirection, resolvedBackground, resolvedText, contentScale)
        } else KeyFlickLabels(flickFade, resolvedText, maxWidth.value, maxHeight.value, effectiveSwipeFontSize.value, labelSize,
            icons = buildMap {
                swipeLeftIcon?.let { put(KeyFlickOrigin.LEFT, it) }
                swipeRightIcon?.let { put(KeyFlickOrigin.RIGHT, it) }
            }, iconSizeDp = mainIconSize.value)
    }
}

@Composable
fun KeyboardRow(
    keys: List<String>,
    onKeyPress: (String) -> Unit,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    isShifted: Boolean,
    modifier: Modifier = Modifier,
    swipeKeys: List<String>? = null,
    swipeDownKeys: List<String>? = null,
    onSwipeKey: ((String) -> Unit)? = null,
    onSwipeDownKey: ((String) -> Unit)? = null,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    onKeyPressDown: ((String) -> Unit)? = null,
    onKeyRelease: ((String) -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
    ) {
        keys.forEachIndexed { index, key ->
            val swipeText = swipeKeys?.getOrNull(index)
            val swipeDownText = swipeDownKeys?.getOrNull(index)
            val rowOnClick = remember(key, onKeyPress) { { onKeyPress(key) } }
            val rowOnPress: (() -> Unit)? = remember(key, onKeyPressDown) { { onKeyPressDown?.invoke(key); Unit } }
            val rowOnRelease: (() -> Unit)? = remember(key, onKeyRelease) { { onKeyRelease?.invoke(key); Unit } }
            SwipeableKeyButton(
                text = if (isShifted) key.uppercase() else key,
                onClick = rowOnClick,
                backgroundColor = keyBackgroundColor,
                textColor = keyTextColor,
                modifier = Modifier.weight(1f),
                swipeText = swipeText,
                swipeDownText = swipeDownText,
                onSwipe = onSwipeKey,
                onSwipeDown = onSwipeDownKey,
                onSwipeStateChange = onSwipeStateChange,
                onPress = rowOnPress,
                onRelease = rowOnRelease
            )
        }
    }
}

@Composable
fun IconKeyButton(
    icon: Painter,
    onClick: () -> Unit,
    backgroundColor: Color,
    iconColor: Color,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    iconSize: androidx.compose.ui.unit.Dp = KeyboardKeyMetrics.FunctionIconSize,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    contentDescription: String? = null,
    /** 键缝动效里这个键画什么（回车：点一下整排往上扫；删除：往里收）。 */
    gapLight: GapLightKind = GapLightKind.PRESS,
    /** 长按做的事；为空时长按松手照旧算点一下（和以前一样）。 */
    onLongClick: (() -> Unit)? = null,
    styleKeyIdOverride: String? = null,
) {
    var isPressed by remember { mutableStateOf(false) }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnPress by rememberUpdatedState(onPress)
    val currentOnRelease by rememberUpdatedState(keyReleaseOrShared(onRelease, onPress != null))
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val hasLongClick = onLongClick != null
    // 键缝动效：这个键点了一下并且生效时告诉光层（回车整排往上扫）。
    val gapLightTrigger = remember { KeyGapLightTrigger() }
    val density = LocalDensity.current

    val frostedGlass = LocalKeyboardInputPreferences.current.frostedGlass
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val styleKeyId = if (customStyle.isActive) com.kingzcheung.xime.settings.KeyCustomStyleStore.inferStyleKeyId(
        explicitId = styleKeyIdOverride, contentDescription = contentDescription) else null
    val customSkin = customStyle.resolveSkinColors(styleKeyId, customStyleDark, backgroundColor, iconColor, isFunctionKey = true)
    val iconSkinImageFile = customStyle.resolveKeyImageFile(styleKeyId, customStyleDark)
    val iconSkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(iconSkinImageFile)
    val iconSkinImageAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, customStyleDark)
    val effectiveIconBg = customSkin?.first ?: backgroundColor
    val effectiveIconTint = customSkin?.second ?: iconColor
    val keyCornerRadius = if (KeyShapes.current.isSeamless) 0.dp else customStyle.resolveCornerRadius(styleKeyId, LocalKeyCornerRadius.current)
    val keyClipShape = remember(keyCornerRadius) { RoundedCornerShape(keyCornerRadius) }
    val iconPadding = customStyle.resolveVisualPadding(styleKeyId, scaledKeyVisualPadding())
    val shadowModifier = remember(shadowEnabled, shadowElevation, keyCornerRadius, KeyShapes.current, density, effectiveIconBg, frostedGlass.enabled) {
        if (shadowEnabled && !frostedGlass.enabled && !KeyShapes.current.isSeamless && effectiveIconBg.alpha > 0.01f) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { keyCornerRadius.toPx() }
            val color = crispShadowColor(effectiveIconBg)
            Modifier.drawBehind {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(0f, offsetPx),
                    size = size,
                    cornerRadius = CornerRadius(cornerPx)
                )
            }
        } else Modifier
    }
    
    // 辅助函数：生成更深的颜色（混合黑色）
    fun darkenColor(color: Color, factor: Float = 0.15f): Color {
        return Color(
            red = (color.red * (1 - factor)).coerceIn(0f, 1f),
            green = (color.green * (1 - factor)).coerceIn(0f, 1f),
            blue = (color.blue * (1 - factor)).coerceIn(0f, 1f),
            alpha = color.alpha
        )
    }
    val iconBgFill = if (customSkin != null) {
        customSkinStateFill(effectiveIconBg, effectiveIconTint, isPressed = isPressed, isHighlighted = isHighlighted, darkenFactor = 0.12f)
    } else frostedKeyColor(
        backgroundColor, iconColor, frostedGlass,
        legacyStateColor = if (isPressed) darkenColor(backgroundColor, 0.1f)
        else if (isHighlighted) darkenColor(backgroundColor, 0.2f)
        else backgroundColor,
        pressed = isPressed, highlighted = isHighlighted,
        opacityScale = glassFunctionKeyScale(backgroundColor),
        functionDepth = glassFunctionKeyDepth(backgroundColor),
    )
    
    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .pointerInput(hasLongClick) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        currentOnPress?.invoke()
                        tryAwaitRelease()
                        isPressed = false
                        currentOnRelease?.invoke()
                    },
                    onLongPress = if (hasLongClick) ({ currentOnLongClick?.invoke() }) else null,
                    onTap = {
                        // 比这个键早按下、还没抬的键先出字（按着最后一个字母就点了回车），见 KeyPressOrder。
                        KeyPressOrder.settleAll()
                        gapLightTrigger.tap()
                        currentOnClick()
                    }
                )
            }
            .padding(iconPadding)
            .keyGlow(Modifier.then(shadowModifier)
            .clip(keyClipShape)
            .background(iconBgFill)
            .then(if (iconSkinImage != null) {
                Modifier.drawBehind {
                    val srcW = iconSkinImage.width.toFloat().coerceAtLeast(1f)
                    val srcH = iconSkinImage.height.toFloat().coerceAtLeast(1f)
                    val fillScale = maxOf(size.width / srcW, size.height / srcH)
                    val drawW = (srcW * fillScale).toInt().coerceAtLeast(1)
                    val drawH = (srcH * fillScale).toInt().coerceAtLeast(1)
                    val dx = ((size.width - drawW) / 2f).toInt()
                    val dy = ((size.height - drawH) / 2f).toInt()
                    drawImage(
                        image = iconSkinImage,
                        dstOffset = androidx.compose.ui.unit.IntOffset(dx, dy),
                        dstSize = androidx.compose.ui.unit.IntSize(drawW, drawH),
                        alpha = (iconSkinImageAlpha * (if (isPressed) 0.78f else 1f)).coerceIn(0f, 1f),
                    )
                }
            } else Modifier),
                materialLevel = com.kingzcheung.xime.ui.theme.MaterialLevel.RAISED,
                applyMaterial = iconSkinImage != null || effectiveIconBg.alpha > 0.01f,
                gapLight = gapLight,
                gapLightTrigger = gapLightTrigger),
        contentAlignment = Alignment.Center
    ) {
        val isDeleteStyle = styleKeyId == "delete"
        val showIcon = !isDeleteStyle || customStyle.showDeleteIcon
        val deleteAlpha = if (isDeleteStyle) (customStyle.deleteLabelAlpha ?: 1f).coerceIn(0f, 1f) else 1f
        val deleteCustomLabel = if (isDeleteStyle) customStyle.customDeleteLabel?.takeIf { it.isNotBlank() } else null
        if (showIcon) {
            Icon(
                painter = icon,
                contentDescription = contentDescription,
                tint = effectiveIconTint,
                modifier = Modifier.size(keyIconSizeDp(maxWidth.value, maxHeight.value, iconSize.value).dp)
            )
        } else if (deleteCustomLabel != null && deleteAlpha > 0.001f) {
            val fgColor = effectiveIconTint.copy(alpha = (effectiveIconTint.alpha * deleteAlpha).coerceIn(0f, 1f))
            val inputPrefs = LocalKeyboardInputPreferences.current
            val studioTypo = customStyle.activeTypography()
            val labelSp = minOf(
                keyLabelSizeSp(
                    deleteCustomLabel,
                    14f,
                    this@BoxWithConstraints.maxWidth.value,
                    this@BoxWithConstraints.maxHeight.value,
                    density.fontScale,
                    inputPrefs.keyTextScale,
                ),
                this@BoxWithConstraints.maxHeight.value / (density.fontScale * 1.4f),
            ).coerceAtLeast(1f) * (studioTypo.keyTextScale ?: 1f)
            Text(
                text = deleteCustomLabel,
                color = fgColor,
                fontSize = labelSp.sp,
                lineHeight = (labelSp * 1.2f).sp,
                fontWeight = studioTypo.keyWeightOr(FontWeight.Medium),
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                fontFamily = AppFonts.keyFontFamily,
                modifier = Modifier.semantics {
                    if (contentDescription != null) this.contentDescription = contentDescription
                },
            )
        } else if (contentDescription != null) {
            Box(Modifier.semantics { this.contentDescription = contentDescription })
        }

        // 右上角小圆点指示 — 仅在 isHighlighted 时显示
        if (isHighlighted) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(iconColor)
            )
        }
    }
}

@Composable
fun SwipeableIconKeyButton(
    icon: Painter,
    onClick: () -> Unit,
    backgroundColor: Color,
    iconColor: Color,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    iconSize: androidx.compose.ui.unit.Dp = KeyboardKeyMetrics.FunctionIconSize,
    swipeText: String? = null,
    onSwipe: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    // 上滑/下滑/左滑增强
    swipeUpLabel: String? = null,
    swipeDownLabel: String? = null,
    onSwipeUp: (() -> Unit)? = null,
    onSwipeDown: (() -> Unit)? = null,
    onSwipeLeft: (() -> Unit)? = null,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    visualPadding: PaddingValues? = null,
    upFeedback: KeyFlickFeedback = KeyFlickFeedback.NORMAL,
    downFeedback: KeyFlickFeedback = KeyFlickFeedback.NORMAL,
    followSymbolSwipeDirection: Boolean = false,
    distanceDelete: Boolean = false,
    /** 删除键：按住连删按「长按删除速度」。会左右滑动删除的键都是删除键；手写的删除键不接滑动，单独标。 */
    deleteKey: Boolean = distanceDelete,
    /** 键缝动效：删除键往里收，其余功能键按下亮；九键合并的大回车传 SWEEP，和普通回车一样。 */
    gapLight: GapLightKind = if (deleteKey) GapLightKind.PULL else GapLightKind.PRESS,
    styleKeyIdOverride: String? = null,
) {
    // Gesture coroutines survive recomposition; route to the current editor/input callbacks.
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnRelease by rememberUpdatedState(keyReleaseOrShared(onRelease, onPress != null))
    val currentOnPress by rememberUpdatedState(onPress)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val currentOnSwipe by rememberUpdatedState(onSwipe)
    val currentOnSwipeUp by rememberUpdatedState(onSwipeUp)
    val currentOnSwipeDown by rememberUpdatedState(onSwipeDown)
    val currentOnSwipeLeft by rememberUpdatedState(onSwipeLeft)
    val startDeleteDrag by rememberUpdatedState(LocalDeleteDrag.current.takeIf { distanceDelete })
    val repeatIntervalMs by rememberUpdatedState(if (deleteKey) LocalKeyboardInputPreferences.current.deleteRepeatSpeed.intervalMs else 30L)
    // 删除键的清空、撤回按「清空滑动距离」，其他功能键照旧 80dp。
    val actionDistanceDp by rememberUpdatedState(if (deleteKey) LocalKeyboardInputPreferences.current.clearSwipeDistanceDp else 80f)
    val currentOnSwipeStateChange by rememberUpdatedState(onSwipeStateChange)
    val currentSwipeText by rememberUpdatedState(swipeText)
    val currentSwipeUpLabel by rememberUpdatedState(swipeUpLabel)
    val currentSwipeDownLabel by rememberUpdatedState(swipeDownLabel)
    val strokeDeleteRelease by rememberUpdatedState(if (deleteKey) LocalStrokeDeleteRelease.current else null)
    // 删除键另有「删除键单独反向」，实际方向见 deleteSwipeReversed；其他键只跟「反转上下滑方向」。
    val swapVertical by rememberUpdatedState(followSymbolSwipeDirection &&
        !LocalKeyboardInputPreferences.current.let { if (deleteKey) it.deleteSwipeReversed else it.reverseSymbolSwipe })
    var isPressed by remember { mutableStateOf(false) }
    var flickPreview by remember { mutableStateOf<KeyFlickPreview?>(null) }
    val buttonBounds = remember { arrayOf(Rect.Zero) }
    val liveBounds = remember { LiveBounds() }
    val keyLabelFontFamily = AppFonts.keyLabelFontFamily
    val density = LocalDensity.current

    val frostedGlass = LocalKeyboardInputPreferences.current.frostedGlass
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val styleKeyId = if (customStyle.isActive) (styleKeyIdOverride ?: if (deleteKey) "delete" else null) else null
    val customSkin = customStyle.resolveSkinColors(styleKeyId, customStyleDark, backgroundColor, iconColor, isFunctionKey = true)
    val keySkinImageFile = customStyle.resolveKeyImageFile(styleKeyId, customStyleDark)
    val keySkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(keySkinImageFile)
    val keySkinImageAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, customStyleDark)
    val effectiveBgBase = customSkin?.first ?: backgroundColor
    val effectiveIconColor = customSkin?.second ?: iconColor
    val keyCornerRadius = if (KeyShapes.current.isSeamless) 0.dp else customStyle.resolveCornerRadius(styleKeyId, LocalKeyCornerRadius.current)
    val honeycombEdge = LocalHoneycombEdge.current
    val keyClipShape = remember(keyCornerRadius, honeycombEdge) {
        honeycombEdge?.let(::HalfHexagonShape) ?: RoundedCornerShape(keyCornerRadius)
    }
    val shadowModifier = remember(shadowEnabled, shadowElevation, keyCornerRadius, KeyShapes.current, density, effectiveBgBase, frostedGlass.enabled) {
        if (shadowEnabled && !frostedGlass.enabled && !KeyShapes.current.isSeamless && effectiveBgBase.alpha > 0.01f) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { keyCornerRadius.toPx() }
            val color = crispShadowColor(effectiveBgBase)
            Modifier.drawBehind {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(0f, offsetPx),
                    size = size,
                    cornerRadius = CornerRadius(cornerPx)
                )
            }
        } else Modifier
    }
    val effectivePadding = customStyle.resolveVisualPadding(styleKeyId, visualPadding ?: scaledKeyVisualPadding())
    
    fun darkenColor(color: Color, factor: Float = 0.15f): Color {
        return Color(
            red = (color.red * (1 - factor)).coerceIn(0f, 1f),
            green = (color.green * (1 - factor)).coerceIn(0f, 1f),
            blue = (color.blue * (1 - factor)).coerceIn(0f, 1f),
            alpha = color.alpha
        )
    }
    
    // 预览从原提示所在一侧移入（上方 = 原上滑动作），颜色按该动作取，与手指方向无关。
    val feedback = flickPreview?.let { if (it.fromTop) upFeedback else downFeedback }
        ?: KeyFlickFeedback.NORMAL
    val baseFill = if (customSkin != null) {
        customSkinStateFill(effectiveBgBase, effectiveIconColor, isPressed = isPressed, isHighlighted = isHighlighted, darkenFactor = 0.2f)
    } else frostedKeyColor(backgroundColor, iconColor, frostedGlass,
        legacyStateColor = if (isPressed) darkenColor(backgroundColor, .2f)
            else if (isHighlighted) backgroundColor.copy(alpha = .8f) else backgroundColor,
        pressed = isPressed, highlighted = isHighlighted,
        opacityScale = glassFunctionKeyScale(backgroundColor),
        functionDepth = glassFunctionKeyDepth(backgroundColor))
    val feedbackColors = keyFlickFeedbackColors(baseFill, effectiveIconColor,
        com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current?.accent ?: androidx.compose.material3.MaterialTheme.colorScheme.primary,
        feedback, flickPreview?.progress ?: 0f, frostedGlass.enabled)
    val applyRepeatMaterial = keySkinImage != null || effectiveBgBase.alpha > 0.01f || (flickPreview?.progress ?: 0f) > 0.01f

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .semantics { onClick { currentOnClick(); true } }
            .pointerInput(Unit) {
                detectRepeatingKeyGestures {
                    RepeatingKeyActions(
                        onTap = { currentOnClick() },
                        onPress = { isPressed = true; currentOnPress?.invoke() },
                        onRelease = { isPressed = false; strokeDeleteRelease?.invoke(); currentOnRelease?.invoke() },
                        onRepeat = currentOnLongClick?.let { { currentOnLongClick?.invoke(); Unit } },
                        onUp = (currentOnSwipeUp ?: currentOnSwipe)?.let {
                            { (currentOnSwipeUp ?: currentOnSwipe)?.invoke(); Unit }
                        },
                        onDown = currentOnSwipeDown?.let { { currentOnSwipeDown?.invoke(); Unit } },
                        onLeft = currentOnSwipeLeft?.let { { currentOnSwipeLeft?.invoke(); Unit } },
                        upLabel = currentSwipeUpLabel ?: currentSwipeText,
                        downLabel = currentSwipeDownLabel,
                        startDeleteDrag = startDeleteDrag,
                        repeatIntervalMs = repeatIntervalMs,
                        actionDistanceDp = actionDistanceDp,
                        onPreview = { state ->
                            flickPreview = state.keyFlick
                            currentOnSwipeStateChange?.invoke(state, liveBounds.current(buttonBounds[0], "function key"))
                        },
                    ).let { if (swapVertical) it.withSymbolSwipeDirection(reverse = false) else it }
                }
            }
            .onGloballyPositioned { coordinates ->
                buttonBounds[0] = coordinates.boundsInRoot()
                liveBounds.coordinates = coordinates
            }
            .padding(effectivePadding)
            .then(if (honeycombEdge != null) Modifier.honeycombCap() else Modifier)
            .keyGlow(Modifier.then(if (honeycombEdge != null) Modifier else shadowModifier)
            .clip(keyClipShape)
            .background(feedbackColors.background)
            .then(if (keySkinImage != null && feedback == KeyFlickFeedback.NORMAL) {
                Modifier.drawBehind {
                    val srcW = keySkinImage.width.toFloat().coerceAtLeast(1f)
                    val srcH = keySkinImage.height.toFloat().coerceAtLeast(1f)
                    val fillScale = maxOf(size.width / srcW, size.height / srcH)
                    val drawW = (srcW * fillScale).toInt().coerceAtLeast(1)
                    val drawH = (srcH * fillScale).toInt().coerceAtLeast(1)
                    val dx = ((size.width - drawW) / 2f).toInt()
                    val dy = ((size.height - drawH) / 2f).toInt()
                    drawImage(
                        image = keySkinImage,
                        dstOffset = androidx.compose.ui.unit.IntOffset(dx, dy),
                        dstSize = androidx.compose.ui.unit.IntSize(drawW, drawH),
                        alpha = (keySkinImageAlpha * (if (isPressed) 0.78f else 1f)).coerceIn(0f, 1f),
                    )
                }
            } else Modifier)
            .keyHeldHighlight(isPressed && feedback == KeyFlickFeedback.NORMAL), materialLevel = com.kingzcheung.xime.ui.theme.MaterialLevel.RAISED,
                applyMaterial = applyRepeatMaterial,
                glowVisibility = if (feedback == KeyFlickFeedback.NORMAL) 1f else 1f - (flickPreview?.progress ?: 0f),
                gapLight = gapLight)
            .then(if (honeycombEdge != null) Modifier.honeycombLabelArea(half = true) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        val contentScale = keyContentScale(maxWidth.value, maxHeight.value)
        val hintSize = 10f * adaptiveHintScale(contentScale)
        val renderedIconSize = keyIconSizeDp(maxWidth.value, maxHeight.value, iconSize.value).dp
        val hintOffset = KeyboardKeyMetrics.hintOffsetDp(maxHeight.value, hintSize, density.fontScale, contentScale).dp
        val hintFits = KeyboardKeyMetrics.hintClearsIcon(hintOffset.value, hintSize, density.fontScale, renderedIconSize.value)
        Box(Modifier.fillMaxSize().graphicsLayer {
            alpha = 1f - (flickPreview?.progress ?: 0f)
        }, contentAlignment = Alignment.Center) {
        val isDeleteStyle = styleKeyId == "delete"
        val showIcon = !isDeleteStyle || customStyle.showDeleteIcon
        val deleteAlpha = if (isDeleteStyle) (customStyle.deleteLabelAlpha ?: 1f).coerceIn(0f, 1f) else 1f
        val hideDeleteLabel = isDeleteStyle && deleteAlpha <= 0.001f
        val deleteCustomLabel = if (isDeleteStyle) customStyle.customDeleteLabel?.takeIf { it.isNotBlank() } else null
        if (showIcon) {
            Icon(
                painter = icon,
                contentDescription = null,
                tint = feedbackColors.foreground,
                modifier = Modifier.size(renderedIconSize)
            )
        } else if (!hideDeleteLabel) {
            // 关闭删除图标时，若有自定义文字或默认提示字则居中展示，不透明度由删除文字滑条控制。
            val soloText = deleteCustomLabel
                ?: swipeText?.takeIf { !LocalKeyboardInputPreferences.current.hideFunctionKeyHints }
            if (!soloText.isNullOrEmpty() && flickPreview?.text != swipeText) {
                val inputPrefs = LocalKeyboardInputPreferences.current
                val studioTypo = customStyle.activeTypography()
                val labelSp = minOf(
                    keyLabelSizeSp(
                        soloText,
                        14f,
                        this@BoxWithConstraints.maxWidth.value,
                        this@BoxWithConstraints.maxHeight.value,
                        density.fontScale,
                        inputPrefs.keyTextScale,
                    ),
                    this@BoxWithConstraints.maxHeight.value / (density.fontScale * 1.4f),
                ).coerceAtLeast(1f) * (studioTypo.keyTextScale ?: 1f)
                Text(
                    text = if (deleteCustomLabel != null) deleteCustomLabel else punctuationKeyLabel(soloText),
                    color = feedbackColors.foreground.copy(alpha = (feedbackColors.foreground.alpha * deleteAlpha).coerceIn(0f, 1f)),
                    fontSize = labelSp.sp,
                    lineHeight = (labelSp * 1.2f).sp,
                    fontWeight = studioTypo.keyWeightOr(FontWeight.Medium),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    fontFamily = AppFonts.keyFontFamily,
                )
            }
        }
        
        // Like a character key's corner hint: the hint itself becomes the moving label.
        // A half-hexagon edge key has no corner left for it, and a short key has no room above
        // the icon; the swipe still works.
        // 「功能键不显示提示字」只藏这行字，滑动和滑动时的预览照旧（GitHub #60）。
        // 删除键启用图标时，上方「清空」提示字支持自定义文字与不透明度（0% 直接隐藏不渲染）。
        val topHintText = if (isDeleteStyle) {
            if (!showIcon || hideDeleteLabel) null
            else deleteCustomLabel ?: swipeText?.takeIf { !LocalKeyboardInputPreferences.current.hideFunctionKeyHints }
        } else {
            swipeText?.takeIf { !LocalKeyboardInputPreferences.current.hideFunctionKeyHints }
        }
        if (!topHintText.isNullOrEmpty() && flickPreview?.text != swipeText && honeycombEdge == null && hintFits) {
            val iconCornerOpacity = LocalKeyboardInputPreferences.current.cornerHintOpacity
            val iconSubColor = customStyle.paletteFor(customStyleDark).keySubTextArgb?.let {
                val c = Color(it)
                c.copy(alpha = (c.alpha * iconCornerOpacity).coerceIn(0f, 1f))
            }
            val baseHintColor = iconSubColor ?: keyHintColor(effectiveIconColor, frostedGlass, 0.5f, iconCornerOpacity)
            val finalHintColor = if (isDeleteStyle && customStyle.deleteLabelAlpha != null) {
                baseHintColor.copy(alpha = (baseHintColor.alpha * deleteAlpha).coerceIn(0f, 1f))
            } else {
                baseHintColor
            }
            Text(
                text = if (isDeleteStyle && deleteCustomLabel != null) deleteCustomLabel else punctuationKeyLabel(topHintText),
                color = finalHintColor,
                fontSize = hintSize.sp,
                lineHeight = (hintSize * 1.2f).sp,
                fontWeight = customStyle.activeTypography().keySubWeightOr(FontWeight.Normal),
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.offset(y = -hintOffset),
                fontFamily = keyLabelFontFamily
            )
        }
        }
        flickPreview?.let {
            val labelSize = keyLabelSizeSp(it.text, KeyboardKeyMetrics.LabelSize.value,
                maxWidth.value, maxHeight.value, density.fontScale)
            KeyFlickLabel(it, feedbackColors.foreground, maxWidth.value, maxHeight.value, hintSize, labelSize)
        }
    }
}

/**
 * 自定义单键皮肤 / 全键透明键帽的按压与高亮底色：
 * 当键帽静止底色为全透明（alpha < 0.05）时，按下给出柔和半透明文字色轻高亮，保持无边框手感且有清晰点按反馈。
 */
internal fun customSkinStateFill(
    base: Color,
    ink: Color,
    isPressed: Boolean,
    isHighlighted: Boolean = false,
    darkenFactor: Float = 0.2f,
    useAlphaFade: Boolean = false,
): Color = when {
    base.alpha < 0.05f -> when {
        isPressed -> ink.copy(alpha = 0.14f)
        isHighlighted -> ink.copy(alpha = 0.09f)
        else -> base
    }
    isPressed -> if (useAlphaFade) {
        base.copy(alpha = (base.alpha * 0.72f).coerceIn(0f, 1f))
    } else {
        Color(
            red = (base.red * (1f - darkenFactor)).coerceIn(0f, 1f),
            green = (base.green * (1f - darkenFactor)).coerceIn(0f, 1f),
            blue = (base.blue * (1f - darkenFactor)).coerceIn(0f, 1f),
            alpha = base.alpha,
        )
    }
    isHighlighted -> base.copy(alpha = (base.alpha * 0.85f).coerceIn(0f, 1f))
    else -> base
}
