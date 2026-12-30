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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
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
    /** 外层接管手势时关掉内层手势监听，避免双层抢事件。 */
    ownGestureEnabled: Boolean = true,
    styleKeyIdOverride: String? = null,
    /** 居中显示的矢量图标（例如数字行绑定的按键功能 / 工具栏功能）。 */
    centerVectorIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    /** 居中显示的位图图标（例如数字行绑定的启动应用图标 / 插件图标，保留原色）。 */
    centerBitmapIcon: androidx.compose.ui.graphics.ImageBitmap? = null,
    allowUpBinding: Boolean = true,
    allowDownBinding: Boolean = true,
) {
    var ownPressed by remember { mutableStateOf(false) }
    val underlayCovered = LocalKeyboardUnderlayCovered.current
    LaunchedEffect(underlayCovered) {
        if (underlayCovered) {
            ownPressed = false
        }
    }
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
    val keySkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(
        keySkinImageFile,
        com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY,
        crop = customStyle.resolveKeyImageCrop(styleKeyId, customStyleDark),
        targetAspect = com.kingzcheung.xime.settings.StudioSkinImageManager.defaultKeySkinAspect(styleKeyId),
    )
    val keySkinImageAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, customStyleDark)
    val unifiedOverlayImage = rememberUnifiedKeyOverlayImage(customStyle, customStyleDark, styleKeyId)
    val unifiedOverlayAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val layeredSingleKeyBg = customStyle.resolveUnifiedLayeredSingleKeyBg(styleKeyId, customStyleDark, backgroundColor)
    val effectiveTextColor = customSkin?.second ?: textColor
    val effectiveBgBase = customSkin?.first ?: backgroundColor
    val keyCornerRadius = if (KeyShapes.current.isSeamless) 0.dp else customStyle.resolveCornerRadius(styleKeyId, LocalKeyCornerRadius.current)
    val keyClipShape = remember(keyCornerRadius) { com.kingzcheung.xime.ui.theme.keyCapShape(keyCornerRadius) }
    val keyPadding = customStyle.resolveVisualPadding(styleKeyId, scaledKeyVisualPadding())
    val shadowModifier = remember(shadowEnabled, shadowElevation, keyCornerRadius, KeyShapes.current, density, effectiveBgBase, frostedGlass.enabled) {
        if (shadowEnabled && !frostedGlass.enabled && !KeyShapes.current.isSeamless && effectiveBgBase.alpha > 0.01f) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(keyCornerRadius).toPx() }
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
    val hasCustomBg = customSkin != null && customStyle.hasExplicitBgOverride(styleKeyId, customStyleDark)
    val keyBgFill = if (hasCustomBg) {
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
    val applyCapMaterial = unifiedOverlayImage != null || keySkinImage != null || effectiveBgBase.alpha > 0.01f
    
        LaunchedEffect(underlayCovered) {
            if (underlayCovered) flickPreview = null
        }
        BoxWithConstraints(
            modifier = modifier
                .fillMaxHeight()
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    onClick { currentActions.onTap(); true }
                    currentActions.onLongPress?.let { longPress ->
                        onLongClick { longPress(); true }
                    }
                }
                .pointerInput(underlayCovered, ownGestureEnabled) {
                    if (!underlayCovered && ownGestureEnabled) detectExclusiveKeyGestures { currentActions }
                }
            .padding(keyPadding)
            .keyGlow(Modifier.then(shadowModifier)
            .clip(keyClipShape)
            .background(keyBgFill)
            .drawKeyCapSkinImage(
                unifiedOverlayImage = unifiedOverlayImage,
                unifiedOverlayAlpha = unifiedOverlayAlpha,
                singleKeyImage = keySkinImage,
                singleKeyAlpha = keySkinImageAlpha,
                isPressed = isPressed,
                singleKeyBgOverlay = layeredSingleKeyBg,
                singleKeyCrop = customStyle.resolveKeyImageCrop(styleKeyId, customStyleDark),
            ).keyHeldHighlight(isPressed),
                applyMaterial = applyCapMaterial,
                // 键缝动效的长按进度：这个键有长按动作才画。
                gapLightHoldMillis = keyActions.longPressDelayMillis(
                    androidx.compose.ui.platform.LocalViewConfiguration.current.longPressTimeoutMillis),
                cornerRadiusOverride = keyCornerRadius,
                gapLightPadding = keyPadding),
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
            LocalKeyboardInputPreferences.current.keyTextScale * (studioTypo.keyTextScale ?: 1f))
        val keyColorFont = AppFonts.keyFontIsColor
        val keyColorFontPreserve = keyColorFont && !studioTypo.overrideColorFont
        val keyColorFontMonochrome = keyColorFont && studioTypo.overrideColorFont
        val keyDrawColor = when {
            keyColorFontPreserve -> textColor
            keyColorFontMonochrome -> effectiveTextColor.copy(alpha = 1f)
            else -> effectiveTextColor
        }
        val labelColorFontMonochrome = AppFonts.keyLabelFontIsColor && studioTypo.overrideColorFont
        val keyWidth = maxWidth
        val keyHeight = maxHeight
        Box(Modifier.fillMaxSize().graphicsLayer {
            alpha = 1f - (flickPreview?.progress ?: 0f)
        }, contentAlignment = Alignment.Center) {
            Text(
                text = punctuationKeyLabel(text),
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = if (!swipeText.isNullOrEmpty() && keyHeight >= 40.dp) 2.dp else 0.dp)
                    .colorFontTint(effectiveTextColor, keyColorFontMonochrome),
                color = keyDrawColor,
                fontSize = labelSize.sp,
                lineHeight = (labelSize * 1.2f).sp,
                fontWeight = studioTypo.keyWeightOr(if (text.length > 2) FontWeight.Medium else FontWeight.Normal),
                textAlign = TextAlign.Center,
                maxLines = 1,
                fontFamily = keyFontFamily
            )

            if (flickPreview?.fromTop != true && !swipeText.isNullOrEmpty() && swipeText != badgeText) {
                val displayText = if (swipeText.length <= 4) swipeText else swipeText.take(4)
                val upColor = studioSubColor ?: keyHintColor(effectiveTextColor, frostedGlass, 0.5f, cornerOpacity)
                Text(
                    text = punctuationKeyLabel(displayText),
                    color = if (labelColorFontMonochrome) upColor.copy(alpha = 1f) else upColor,
                    fontSize = hintSize.sp,
                    lineHeight = (hintSize * 1.2f).sp,
                    fontWeight = studioTypo.keySubWeightOr(FontWeight.Normal),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = if (keyHeight < 48.dp) 1.5.dp else 2.dp, end = if (keyWidth < 46.dp) 2.5.dp else 4.dp)
                        .colorFontTint(upColor, labelColorFontMonochrome),
                    fontFamily = keyLabelFontFamily
                )
            }

            // 「上方角标提示」关闭时不绘制九键 1～9 的数字角标，上滑输入数字照常保留（#830）。
            if (badgeText != null && LocalKeyboardInputPreferences.current.swipeUpHints &&
                !(flickPreview?.fromTop == true && flickPreview?.text == badgeText)) {
                val badgeColor = studioSubColor ?: keyHintColor(effectiveTextColor, frostedGlass, 0.5f, cornerOpacity)
                Text(
                    text = badgeText,
                    color = if (labelColorFontMonochrome) badgeColor.copy(alpha = 1f) else badgeColor,
                    fontSize = (10f * hintScale * (studioTypo.keySubTextScale ?: 1f)).sp,
                    lineHeight = (12f * hintScale * (studioTypo.keySubTextScale ?: 1f)).sp,
                    fontWeight = studioTypo.keySubWeightOr(FontWeight.Normal),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 6.dp)
                        .colorFontTint(badgeColor, labelColorFontMonochrome),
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
    /** 直接长按回调（不弹菜单，例如数字行自定义长按功能；仅在 [longPressItems] 为空时生效）。 */
    onDirectLongPress: (() -> Unit)? = null,
    /** 直接长按气泡显示的文字。 */
    directLongPressLabel: String? = null,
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
    /** 居中显示的矢量图标（例如数字行绑定的按键功能 / 工具栏功能）。 */
    centerVectorIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    /** 居中显示的位图图标（例如数字行绑定的启动应用图标 / 插件图标，保留原色）。 */
    centerBitmapIcon: androidx.compose.ui.graphics.ImageBitmap? = null,
    allowUpBinding: Boolean = true,
    allowDownBinding: Boolean = true,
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
    val inputActions = LocalKeyboardInputActions.current
    val activeStyleConfig = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val activeStyleScope = activeStyleConfig.geometryScope
    val bindings = if (inputActions.englishLetters) inputPreferences.englishLetterSwipes else inputPreferences.chineseSwipesFor(activeStyleScope)
    val (gestureActions, effectiveActions) = buildSwipeableKeyGestureActions(
        text = text,
        tapOrCtrl = tapOrCtrl,
        onPressAction = { isPressed = true; discRevealed = false; onPress?.invoke() },
        onReleaseAction = { isPressed = false; release?.invoke() },
        onPreviewAction = { flickPreview = keyPreview(it); longPressShown = it.isLongPress; forwardPreview(it) },
        onLongPressFeedback = { view.performKeyboardHaptic(android.view.HapticFeedbackConstants.LONG_PRESS) },
        flick = flick,
        onFlickLetter = onFlickLetter,
        onFlickLongPress = onFlickLongPress,
        flickThresholdDp = flickThresholdDp,
        flickLongPressLabel = flickLongPressLabel,
        flickLongPressNow = flickLongPressNow,
        swipeDownText = swipeDownText,
        swipeUpKeyLabel = swipeUpKeyLabel,
        swipeDownKeyLabel = swipeDownKeyLabel,
        upHint = upHint,
        downHint = downHint,
        keyOnSwipe = keyOnSwipe,
        keyOnSwipeDown = keyOnSwipeDown,
        cornerShown = cornerShown,
        cornerSymbols = cornerSymbols,
        upSymbol = upSymbol,
        downSymbol = downSymbol,
        symbolInputText = symbolInputText,
        symbolInputDownText = symbolInputDownText,
        symbolInputMode = symbolInputMode,
        glideTopRow = glideTopRow,
        letterGlideOwnsDrag = letterGlideOwnsDrag,
        followSymbolSwipeDirection = followSymbolSwipeDirection,
        longPressMenuFirst = longPressMenuFirst,
        longPressItems = longPressItems,
        longPressDefaultIndex = longPressDefaultIndex,
        longPressDrawableIds = longPressDrawableIds,
        longPressMenuCells = longPressMenuCells,
        onLongPressSelect = onLongPressSelect,
        onDirectLongPress = onDirectLongPress,
        directLongPressLabel = directLongPressLabel,
        longPressTimeoutMillis = longPressTimeoutMillis,
        letters = letters,
        letterGroup = letterGroup,
        letterSwipeLayout = letterSwipeLayout,
        onLetterSelection = onLetterSelection,
        onSwipeLeft = onSwipeLeft,
        swipeLeftText = swipeLeftText,
        onSwipeRight = onSwipeRight,
        swipeRightText = swipeRightText,
        keyWidthPx = keyWidthPx,
        inputPreferences = inputPreferences,
        bindings = bindings,
        onLetterSwipeAction = inputActions.onLetterSwipeAction,
        allowUpBinding = allowUpBinding,
        allowDownBinding = allowDownBinding,
    )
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
                val snap = letterGeometry.snapshot()
                val bucket = com.kingzcheung.xime.glide.PersonalGlideCalibration.bucketFor(
                    snap,
                    customWidths = activeStyleConfig.hasCustomLetterWidth,
                )
                val tapOffsets = com.kingzcheung.xime.keyboard.PersonalTapCalibration.snapshotOffsets(bucket)
                com.kingzcheung.xime.keyboard.TapSpatialModel.computeSample(
                    tapSpatialLetter, pt.x, pt.y, snap,
                    personalOffsets = tapOffsets,
                    bucket = bucket,
                )
            } else null
        },
        onPressWithSample = { sample ->
            com.kingzcheung.xime.keyboard.TapSpatialBridge.withPendingSample(
                sample as? com.kingzcheung.xime.keyboard.TapKeySample,
            ) { effectiveActions.onPress() }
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
            com.kingzcheung.xime.ui.keyboard.KeyPressOrder.clearWhenNextOldest()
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
            com.kingzcheung.xime.ui.keyboard.KeyPressOrder.clearWhenNextOldest()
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
        LocalKeyboardInputPreferences.current.let { it.swipeUpHints || it.swipeDownHints }

    val frostedGlass = LocalKeyboardInputPreferences.current.frostedGlass
    val capVisuals = rememberSwipeKeyCapVisuals(
        customStyle = customStyle,
        styleKeyId = styleKeyId,
        customSkin = customSkin,
        letterGroup = letterGroup,
        text = text,
        backgroundColor = backgroundColor,
        textColor = textColor,
        resolvedBackground = resolvedBackground,
        resolvedText = resolvedText,
        pressedLook = pressedLook,
        isHighlighted = isHighlighted,
        shadowEnabled = shadowEnabled,
        shadowElevation = shadowElevation,
        frostedGlass = frostedGlass,
        density = density,
        edgeContentPadding = edgeContentPadding,
    )
    val keyLabelFontFamily = AppFonts.keyLabelFontFamily
    val keyFontFamily = AppFonts.keyFontFamily
    val underlayCovered = LocalKeyboardUnderlayCovered.current
    LaunchedEffect(underlayCovered) {
        if (underlayCovered) {
            isPressed = false
            flickPreview = null
            longPressShown = false
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick { currentActions.onTap(); true }
                currentActions.onLongPress?.let { longPress ->
                    onLongClick { longPress(); true }
                }
            }
            // 留白区放在手势与动效之前：A/L 两侧留白不误触输入，且点按键帽时触摸区与发光/按压动效完全一致。
            .padding(capVisuals.effectiveEdgePadding)
            .onGloballyPositioned { coordinates -> outerCoordinates[0] = coordinates }
            .then(if (shiftLetters?.length == 2) Modifier.pointerInput(underlayCovered) {
                if (underlayCovered) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    ctrlTapFraction[0] = if (size.width > 0) down.position.x / size.width else 0.5f
                }
            } else Modifier)
            .pointerInput(reserveDragForGlide, letterGlideOwnsDrag, underlayCovered) {
                if (underlayCovered) return@pointerInput
                // 滑行没接管的拖动抬手仍算点按（用户 11-10：快打一句吞一半的键）。
                detectExclusiveKeyGestures(reserveDragForGlide, letterGlide = letterGlideOwnsDrag) { currentActions }
            }
            .onGloballyPositioned { coordinates ->
                val rootBounds = coordinates.boundsInRoot()
                buttonBounds[0] = rootBounds
                val width = coordinates.size.width.toFloat()
                if (keyWidthPx != width) keyWidthPx = width
                liveBounds.coordinates = coordinates
                if (shiftTargets != null) dragBounds = if (dragSpace.card == null) rootBounds else dragSpace.bounds(coordinates)
                slideOrigin[0] = dragBounds.left
                slideOrigin[1] = dragBounds.top
                // 滑行的键位与轨迹同在键盘卡片坐标里：悬浮键盘旋转后 boundsInRoot 是斜放键的外接框，滑行会落到别的键。
                letterGeometry?.place(text, if (dragSpace.card == null) rootBounds else dragSpace.bounds(coordinates), letterGroup)
            }
            .padding(capVisuals.swipeVisualPadding)
            .then(if (capVisuals.hexagonal) Modifier.honeycombCap() else Modifier)
            .keyGlow(Modifier.then(capVisuals.shadowModifier)
            .clip(capVisuals.keyClipShape)
            .background(capVisuals.swipeBgFill)
            .drawKeyCapSkinImage(
                unifiedOverlayImage = capVisuals.swipeUnifiedOverlayImage,
                unifiedOverlayAlpha = capVisuals.swipeUnifiedOverlayAlpha,
                singleKeyImage = capVisuals.swipeKeySkinImage,
                singleKeyAlpha = capVisuals.swipeKeySkinImageAlpha,
                isPressed = pressedLook,
                singleKeyBgOverlay = capVisuals.swipeLayeredSingleKeyBg,
                singleKeyCrop = capVisuals.singleKeyCrop,
            ).keyHeldHighlight(pressedLook),
                applyMaterial = capVisuals.applySwipeMaterial,
                // 键缝动效的长按进度：按这个键实际生效的那套手势算（角标长按、长按菜单、九键数字），没有长按就不画。
                gapLightHoldMillis = effectiveActions.longPressDelayMillis(
                    androidx.compose.ui.platform.LocalViewConfiguration.current.longPressTimeoutMillis),
                slideLit = slideGlow,
                cornerRadiusOverride = capVisuals.keyCornerRadius,
                gapLightPadding = capVisuals.swipeVisualPadding)
            .then(if (capVisuals.hexagonal) Modifier.honeycombLabelArea() else Modifier),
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
        val badgeClearanceDp = if (badgeText != null && text.length >= 2) 12f else 0f
        val labelSize = keyLabelSizeSp(text,
            if (fontSize != androidx.compose.ui.unit.TextUnit.Unspecified) fontSize.value else defaultFontSize,
            (maxWidth.value - badgeClearanceDp).coerceAtLeast(14f), maxHeight.value, density.fontScale,
            LocalKeyboardInputPreferences.current.keyTextScale * (studioTypo.keyTextScale ?: 1f))
        val hintScale = adaptiveHintScale(contentScale)
        val effectiveSwipeFontSize = resolvedSwipeHintFontSp(
            baseSp = swipeFontSize.value,
            contentScale = contentScale,
            mainLabelSp = labelSize,
            keyHeightDp = maxHeight.value,
            fontScale = density.fontScale,
            customSubScale = studioTypo.keySubTextScale,
        ).sp
        // 实际键帽太小时只留主字符，灰色上下滑提示不再挤在键面上。
        val hintsVisible = showKeyHints(maxWidth.value, maxHeight.value, LocalDpPerMillimeter.current)
        val compactIconSize = keyIconSizeDp(maxWidth.value, maxHeight.value, 16f).dp
        val mainIconSize = keyIconSizeDp(maxWidth.value, maxHeight.value, iconSizeDp).dp
        val keyWidth = maxWidth
        val keyHeight = maxHeight
        // 快捷键键面画在里层 Box 里，那里拿不到 BoxWithConstraints 的 maxWidth，先取出来。
        val keyWidthDp = maxWidth.value
        // 全局「快捷功能显示为图标」开关：统一在此解析，紧凑键帽、标准键帽与双拼同显三条路径共享同一结果。
        val (resolvedUpCornerIcon, resolvedDownCornerIcon) = if (!inputPreferences.shortcutActionShowIcons) {
            null to null
        } else when {
            letterGroup != null && letterGroup.length in 1..2 -> {
                val (upActId, downActId) = com.kingzcheung.xime.settings.LetterSwipeBindings.cornerActionIds(
                    bindings, letterGroup, inputPreferences.reverseSymbolSwipe,
                )
                ShortcutActionIcons.keyActionIcon(upActId) to ShortcutActionIcons.keyActionIcon(downActId)
            }
            badgeText != null && badgeText in com.kingzcheung.xime.settings.LetterSwipeBindings.t9Digits -> {
                null to ShortcutActionIcons.keyActionIcon(inputPreferences.t9Swipes["$badgeText.lower"])
            }
            else -> null to null
        }
        val cornerIconSize = cornerActionIconSizeDp(effectiveSwipeFontSize.value).dp
        val cornerMonoColorFont = AppFonts.keyLabelFontIsColor && studioTypo.overrideColorFont
        // 和角标一起显示时键面实际写的上下角标（截短规则同下面单独画角标时）。
        val dpUpCorner = upCornerLabel?.takeIf { it.isNotEmpty() && it != badgeText }
            ?.let { punctuationKeyLabel(if (it.length <= 4) it else it.take(4)) }
        val dpDownCorner = downCornerLabel?.takeIf { it.isNotEmpty() }
            ?.let { punctuationKeyLabel(if (it.length <= 4) it else it.take(4)) }
        // 图标宽度约 1em（比「粘贴/剪切」两字更省宽度），测量排版时按单方块占位，避免窄键误判放不下。
        val dpUpMeasure = if (dpUpCorner != null && resolvedUpCornerIcon != null) "口" else dpUpCorner
        val dpDownMeasure = if (dpDownCorner != null && resolvedDownCornerIcon != null) "口" else dpDownCorner
        // 合并键布局（14 键、自建合并布局、乱序十七等 section）同一排同时存在单字母键和双字母键，
        // 统一按 2 字母占位预算排布，防止悬浮变窄时单字母键和双字母键的上下角标字号分裂（如 ( 与 )、《 与 》大小不一）。
        val isMergedLetterLayout = pairedLetterKeys ||
            activeStyleScope == com.kingzcheung.xime.settings.KeyCustomStyleConfig.SCOPE_FOURTEEN ||
            activeStyleScope == com.kingzcheung.xime.settings.KeyCustomStyleConfig.SCOPE_CUSTOM ||
            activeStyleScope?.startsWith("section:") == true
        val dpLabelChars = if (isMergedLetterLayout) 2 else text.length.coerceAtLeast(1)
        // 放不下（键太小）时为 null：这个键退回只画键位提示、不画角标，不让两者重叠。
        val dpCornerLayout = if (dpWithCorners && hintsVisible) fitDoublePinyinWithCorners(
            doublePinyinHint?.initial, doublePinyinHint?.finals.orEmpty(), dpUpMeasure, dpDownMeasure,
            maxWidth.value, maxHeight.value, effectiveSwipeFontSize.value, labelSize, density.fontScale,
            labelChars = dpLabelChars,
            respectHintSize = studioTypo.keySubTextScale != null) else null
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
                            KeyCornerSlot(
                                text = punctuationKeyLabel(displayText),
                                icon = resolvedUpCornerIcon,
                                color = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.6f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                                fontSize = effectiveSwipeFontSize,
                                lineHeight = 1.sp,
                                fontWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
                                fontFamily = keyLabelFontFamily,
                                textAlign = TextAlign.End,
                                opticalAlign = Alignment.End,
                                monoColorFont = cornerMonoColorFont,
                                iconSize = cornerIconSize,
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
                                KeyCornerSlot(
                                    text = punctuationKeyLabel(displayText),
                                    icon = resolvedDownCornerIcon,
                                    color = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.7f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                                    fontSize = adjustedFontSize,
                                    lineHeight = adjustedFontSize,
                                    fontWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
                                    fontFamily = keyLabelFontFamily,
                                    textAlign = TextAlign.Start,
                                    opticalAlign = Alignment.Start,
                                    maxLines = 3,
                                    monoColorFont = cornerMonoColorFont,
                                    iconSize = cornerIconSize,
                                )
                            }
                        }
                    }
                }
            } else {
                if (centerBitmapIcon != null) {
                    androidx.compose.foundation.Image(
                        bitmap = centerBitmapIcon,
                        contentDescription = text,
                        modifier = Modifier
                            .size(mainIconSize)
                            .clip(RoundedCornerShape(4.dp))
                    )
                } else if (centerVectorIcon != null) {
                    Icon(
                        imageVector = centerVectorIcon,
                        contentDescription = text,
                        tint = resolvedText,
                        modifier = Modifier.size(mainIconSize)
                    )
                } else if (icon != null) {
                    Icon(
                        painter = icon,
                        contentDescription = text,
                        tint = resolvedText,
                        modifier = Modifier.size(mainIconSize)
                    )
                } else {
                    val keyColorFont = AppFonts.keyFontIsColor
                    val keyColorFontPreserve = keyColorFont && !studioTypo.overrideColorFont
                    val keyColorFontMonochrome = keyColorFont && studioTypo.overrideColorFont
                    val labelColorFontMonochrome = AppFonts.keyLabelFontIsColor && studioTypo.overrideColorFont
                    val mainLabel = customLayoutLabel(
                        customLayout, punctuationKeyLabel(text), glassLabelSurface ?: resolvedBackground,
                        customAccent, if (keyColorFontPreserve) textColor else resolvedText,
                        letterColors = if (keyColorFontPreserve) null else mergedLetterColors,
                        overrideVowelTint = hasDirectTextOverride || keyColorFontPreserve,
                    )
                    // 笔画键 一丨丿丶乛 按同一线宽自己画，不随手机字体变细、粗细不一（见 [keycapStrokeLabel]）。
                    val strokeLabel = keycapStrokeLabel(mainLabel)
                    val baseMainOffsetYDp = when {
                        dpCornerLayout != null -> dpCornerLayout.letterOffsetDp
                        dpHidesCorners && hintsVisible -> doublePinyinUniformLetterOffsetDp(effectiveSwipeFontSize.value, density.fontScale)
                        hintsVisible && !upCornerLabel.isNullOrEmpty() && downCornerLabel.isNullOrEmpty() && keyHeight >= 40.dp -> 2f
                        else -> 0f
                    }
                    val isLetterMainKey = badgeText == null && (letterGroup ?: text).let { g ->
                        g.isNotEmpty() && g.length <= 3 && g.all(com.kingzcheung.xime.settings.LetterLanguage::isKeyLetter)
                    }
                    val userMainOffsetYDp = if (isLetterMainKey) (studioTypo.keyTextOffsetYDp ?: 0f) else 0f
                    val mainTextModifier = Modifier.fillMaxWidth().offset(y = (baseMainOffsetYDp + userMainOffsetYDp).dp)
                        // 和角标一起显示：字母框固定为 1.2 倍字号高、居中、超出裁掉，备用字体（全角分号等）不会伸进上下层。
                        .then(if (dpCornerLayout != null) Modifier
                            .height((dpCornerLayout.letterSp * 1.2f * density.fontScale).dp)
                            .clipToBounds().wrapContentHeight(unbounded = true) else Modifier)
                    val mainFontSize = (dpCornerLayout?.letterSp ?: labelSize).sp
                    val mainLineHeight = ((dpCornerLayout?.letterSp ?: labelSize) * 1.2f).sp
                    val mainWeight = studioTypo.keyWeightOr(if (text.length > 2) FontWeight.Medium else FontWeight.Normal)
                    if (keyColorFontMonochrome && strokeLabel == null && mergedLetterColors != null && mainLabel.text.length == 2) {
                        val leftTint = mergedLetterColors.first ?: resolvedText
                        val rightTint = mergedLetterColors.second ?: resolvedText
                        Row(
                            modifier = mainTextModifier,
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = mainLabel.text[0].toString(),
                                modifier = Modifier.colorFontTint(leftTint, true),
                                color = leftTint.copy(alpha = 1f),
                                fontSize = mainFontSize,
                                lineHeight = mainLineHeight,
                                fontWeight = mainWeight,
                                maxLines = 1,
                                fontFamily = keyFontFamily,
                            )
                            Text(
                                text = mainLabel.text[1].toString(),
                                modifier = Modifier.colorFontTint(rightTint, true),
                                color = rightTint.copy(alpha = 1f),
                                fontSize = mainFontSize,
                                lineHeight = mainLineHeight,
                                fontWeight = mainWeight,
                                maxLines = 1,
                                fontFamily = keyFontFamily,
                            )
                        }
                    } else {
                        val drawTextColor = when {
                            keyColorFontPreserve -> textColor
                            keyColorFontMonochrome -> resolvedText.copy(alpha = 1f)
                            else -> resolvedText
                        }
                        Text(
                            text = strokeLabel ?: mainLabel,
                            inlineContent = if (strokeLabel != null) keycapStrokeInlineContent(mainLabel.text, resolvedText) else emptyMap(),
                            modifier = mainTextModifier.colorFontTint(resolvedText, keyColorFontMonochrome && strokeLabel == null),
                            color = drawTextColor,
                            fontSize = mainFontSize,
                            lineHeight = mainLineHeight,
                            fontWeight = mainWeight,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            fontFamily = keyFontFamily
                        )
                    }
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
                    val cornerPadH = if (keyWidthDp < 46f) 2.5.dp else 4.dp
                    val cornerPadV = if (keyHeight < 48.dp) 1.5.dp else 2.dp
                    val upPadMod = when (upAlign) {
                        Alignment.TopStart -> Modifier.padding(top = cornerPadV, start = cornerPadH)
                        Alignment.TopCenter -> Modifier.padding(top = cornerPadV)
                        else -> Modifier.padding(top = cornerPadV, end = cornerPadH)
                    }
                    val upColor = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.6f, LocalKeyboardInputPreferences.current.cornerHintOpacity)
                    val upOpticalAlign = when (upAlign) {
                        Alignment.TopStart -> Alignment.Start
                        Alignment.TopCenter -> Alignment.CenterHorizontally
                        else -> Alignment.End
                    }
                    KeyCornerSlot(
                        text = punctuationKeyLabel(displayText),
                        icon = resolvedUpCornerIcon,
                        color = upColor,
                        fontSize = effectiveSwipeFontSize,
                        lineHeight = (effectiveSwipeFontSize.value * 1.2f).sp,
                        fontWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
                        fontFamily = keyLabelFontFamily,
                        modifier = Modifier.align(upAlign).then(upPadMod),
                        opticalAlign = upOpticalAlign,
                        monoColorFont = cornerMonoColorFont,
                        iconSize = cornerIconSize,
                    )
                }

                if (hintsVisible && !dpHidesCorners && flickPreview?.fromTop != false && !downCornerLabel.isNullOrEmpty()) {
                    val displayText = if (downCornerLabel.length <= 4) downCornerLabel else downCornerLabel.take(4)
                    val downAlign = when (customStyle.downCornerAlign) {
                        com.kingzcheung.xime.settings.KeyCustomStyleConfig.CORNER_ALIGN_CENTER -> Alignment.BottomCenter
                        com.kingzcheung.xime.settings.KeyCustomStyleConfig.CORNER_ALIGN_END -> Alignment.BottomEnd
                        else -> Alignment.BottomStart
                    }
                    val cornerPadH = if (keyWidthDp < 46f) 2.5.dp else 4.dp
                    val cornerPadV = if (keyHeight < 48.dp) 1.5.dp else 2.dp
                    val downPadMod = when (downAlign) {
                        Alignment.BottomCenter -> Modifier.padding(bottom = cornerPadV)
                        Alignment.BottomEnd -> Modifier.padding(bottom = cornerPadV, end = cornerPadH)
                        else -> Modifier.padding(bottom = cornerPadV, start = cornerPadH)
                    }
                    val downColor = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.5f, LocalKeyboardInputPreferences.current.cornerHintOpacity)
                    val downOpticalAlign = when (downAlign) {
                        Alignment.BottomCenter -> Alignment.CenterHorizontally
                        Alignment.BottomEnd -> Alignment.End
                        else -> Alignment.Start
                    }
                    KeyCornerSlot(
                        text = punctuationKeyLabel(displayText),
                        icon = resolvedDownCornerIcon,
                        color = downColor,
                        fontSize = effectiveSwipeFontSize,
                        lineHeight = (effectiveSwipeFontSize.value * 1.2f).sp,
                        fontWeight = studioTypo.keySubWeightOr(FontWeight.Normal),
                        fontFamily = keyLabelFontFamily,
                        modifier = Modifier.align(downAlign).then(downPadMod),
                        opticalAlign = downOpticalAlign,
                        monoColorFont = cornerMonoColorFont,
                        iconSize = cornerIconSize,
                    )
                }

                // 「上方角标提示」关闭时不绘制九键 1～9 的数字角标，上滑输入数字照常保留（#830）。
            if (badgeText != null && LocalKeyboardInputPreferences.current.swipeUpHints &&
                !(flickPreview?.fromTop == true && flickPreview?.text == badgeText)) {
                    val badgeColor = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.5f, LocalKeyboardInputPreferences.current.cornerHintOpacity)
                    Text(
                        text = badgeText,
                        color = if (cornerMonoColorFont) badgeColor.copy(alpha = 1f) else badgeColor,
                        fontSize = (10f * hintScale * (studioTypo.keySubTextScale ?: 1f)).sp,
                        fontWeight = studioTypo.keySubWeightOr(FontWeight.Normal),
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        lineHeight = 1.sp,
                        fontFamily = keyLabelFontFamily,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 6.dp)
                            .colorFontTint(badgeColor, cornerMonoColorFont)
                    )
                }
            }
            if (dpCornerLayout != null) DoublePinyinCornerFace(doublePinyinHint, dpCornerLayout,
                upCorner = dpUpCorner?.takeIf { flickPreview?.fromTop != true },
                downCorner = dpDownCorner?.takeIf { flickPreview?.fromTop != false },
                initialColor = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.7f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                finalsColor = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.6f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                upColor = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.6f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                downColor = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.5f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                fontFamily = keyLabelFontFamily,
                upCornerIcon = resolvedUpCornerIcon?.takeIf { flickPreview?.fromTop != true },
                downCornerIcon = resolvedDownCornerIcon?.takeIf { flickPreview?.fromTop != false },
                monoColorFont = cornerMonoColorFont,
                initialWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
                finalsWeight = studioTypo.keySubWeightOr(FontWeight.Normal),
                upWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
                downWeight = studioTypo.keySubWeightOr(FontWeight.Normal))
            if (dpHint != null) DoublePinyinKeyHintFace(dpHint, dpFinals, effectiveSwipeFontSize,
                initialColor = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.7f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                finalsColor = studioSubColor ?: keyHintColor(resolvedText, frostedGlass, 0.6f, LocalKeyboardInputPreferences.current.cornerHintOpacity),
                fontFamily = keyLabelFontFamily,
                initialWeight = studioTypo.keySubWeightOr(FontWeight.Medium),
                finalsWeight = studioTypo.keySubWeightOr(FontWeight.Normal))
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

private data class SwipeKeyCapVisuals(
    val hexagonal: Boolean,
    val keyCornerRadius: Dp,
    val keyClipShape: androidx.compose.ui.graphics.Shape,
    val shadowModifier: Modifier,
    val swipeKeySkinImage: androidx.compose.ui.graphics.ImageBitmap?,
    val swipeKeySkinImageAlpha: Float,
    val swipeUnifiedOverlayImage: androidx.compose.ui.graphics.ImageBitmap?,
    val swipeUnifiedOverlayAlpha: Float,
    val swipeLayeredSingleKeyBg: Color?,
    val swipeBgFill: Color,
    val applySwipeMaterial: Boolean,
    val effectiveEdgePadding: PaddingValues,
    val swipeVisualPadding: PaddingValues,
    val singleKeyCrop: com.kingzcheung.xime.settings.StudioImageCropTransform?,
)

@Composable
private fun rememberSwipeKeyCapVisuals(
    customStyle: com.kingzcheung.xime.settings.KeyCustomStyleConfig,
    styleKeyId: String?,
    customSkin: Pair<Color, Color>?,
    letterGroup: String?,
    text: String,
    backgroundColor: Color,
    textColor: Color,
    resolvedBackground: Color,
    resolvedText: Color,
    pressedLook: Boolean,
    isHighlighted: Boolean,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    frostedGlass: com.kingzcheung.xime.settings.FrostedGlassConfig,
    density: androidx.compose.ui.unit.Density,
    edgeContentPadding: PaddingValues,
): SwipeKeyCapVisuals {
    val hexagonal = LocalHoneycombKeys.current && (letterGroup ?: text).let { it.length == 1 && it[0].lowercaseChar() in 'a'..'z' }
    val keyCornerRadius = if (KeyShapes.current.isSeamless) 0.dp else customStyle.resolveCornerRadius(styleKeyId, LocalKeyCornerRadius.current)
    val keyClipShape = remember(keyCornerRadius, hexagonal) { if (hexagonal) HexagonShape else com.kingzcheung.xime.ui.theme.keyCapShape(keyCornerRadius) }
    val shadowModifier = remember(shadowEnabled, shadowElevation, keyCornerRadius, KeyShapes.current, density, resolvedBackground, frostedGlass.enabled, hexagonal) {
        if (shadowEnabled && !frostedGlass.enabled && !hexagonal && !KeyShapes.current.isSeamless && resolvedBackground.alpha > 0.01f) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(keyCornerRadius).toPx() }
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
    val swipeCustomDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val swipeKeySkinImageFile = customStyle.resolveKeyImageFile(styleKeyId, swipeCustomDark)
    val swipeKeySkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(
        swipeKeySkinImageFile,
        com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY,
        crop = customStyle.resolveKeyImageCrop(styleKeyId, swipeCustomDark),
        targetAspect = com.kingzcheung.xime.settings.StudioSkinImageManager.defaultKeySkinAspect(styleKeyId),
    )
    val swipeKeySkinImageAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, swipeCustomDark)
    val swipeUnifiedOverlayImage = rememberUnifiedKeyOverlayImage(customStyle, swipeCustomDark, styleKeyId)
    val swipeUnifiedOverlayAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val swipeLayeredSingleKeyBg = customStyle.resolveUnifiedLayeredSingleKeyBg(styleKeyId, swipeCustomDark, backgroundColor)
    val swipeHasCustomBg = customSkin != null && customStyle.hasExplicitBgOverride(styleKeyId, swipeCustomDark)
    val swipeBgFill = if (swipeHasCustomBg) {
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
    val applySwipeMaterial = swipeUnifiedOverlayImage != null || swipeKeySkinImage != null || resolvedBackground.alpha > 0.01f
    // 无间距模式（无框/分割框）只由 scaledKeyVisualPadding 清零键帽间距，保留 A/L 行两侧留白。
    val effectiveEdgePadding = edgeContentPadding
    val swipeVisualPadding = customStyle.resolveVisualPadding(styleKeyId, scaledKeyVisualPadding())
    return SwipeKeyCapVisuals(
        hexagonal = hexagonal,
        keyCornerRadius = keyCornerRadius,
        keyClipShape = keyClipShape,
        shadowModifier = shadowModifier,
        swipeKeySkinImage = swipeKeySkinImage,
        swipeKeySkinImageAlpha = swipeKeySkinImageAlpha,
        swipeUnifiedOverlayImage = swipeUnifiedOverlayImage,
        swipeUnifiedOverlayAlpha = swipeUnifiedOverlayAlpha,
        swipeLayeredSingleKeyBg = swipeLayeredSingleKeyBg,
        swipeBgFill = swipeBgFill,
        applySwipeMaterial = applySwipeMaterial,
        effectiveEdgePadding = effectiveEdgePadding,
        swipeVisualPadding = swipeVisualPadding,
        singleKeyCrop = customStyle.resolveKeyImageCrop(styleKeyId, swipeCustomDark),
    )
}

private fun buildSwipeableKeyGestureActions(
    text: String,
    tapOrCtrl: () -> Unit,
    onPressAction: () -> Unit,
    onReleaseAction: () -> Unit,
    onPreviewAction: (SwipeState) -> Unit,
    onLongPressFeedback: () -> Unit,
    flick: List<String>?,
    onFlickLetter: ((String) -> Unit)?,
    onFlickLongPress: (() -> Unit)?,
    flickThresholdDp: Float,
    flickLongPressLabel: String?,
    flickLongPressNow: Boolean,
    swipeDownText: String?,
    swipeUpKeyLabel: String?,
    swipeDownKeyLabel: String?,
    upHint: String?,
    downHint: String?,
    keyOnSwipe: ((String) -> Unit)?,
    keyOnSwipeDown: ((String) -> Unit)?,
    cornerShown: Boolean,
    cornerSymbols: Boolean,
    upSymbol: String?,
    downSymbol: String?,
    symbolInputText: String?,
    symbolInputDownText: String?,
    symbolInputMode: SymbolInputMode,
    glideTopRow: Boolean,
    letterGlideOwnsDrag: Boolean,
    followSymbolSwipeDirection: Boolean,
    longPressMenuFirst: Boolean,
    longPressItems: List<String>?,
    longPressDefaultIndex: Int,
    longPressDrawableIds: List<Int>?,
    longPressMenuCells: (Int, Boolean) -> LongPressMenuCells,
    onLongPressSelect: ((String) -> Unit)?,
    onDirectLongPress: (() -> Unit)?,
    directLongPressLabel: String?,
    longPressTimeoutMillis: Long?,
    letters: Pair<String, String>?,
    letterGroup: String?,
    letterSwipeLayout: Boolean,
    onLetterSelection: ((String) -> Unit)?,
    onSwipeLeft: (() -> Unit)?,
    swipeLeftText: String?,
    onSwipeRight: (() -> Unit)?,
    swipeRightText: String?,
    keyWidthPx: Float,
    inputPreferences: KeyboardInputPreferences,
    bindings: Map<String, String>,
    onLetterSwipeAction: ((String) -> Unit)?,
    allowUpBinding: Boolean = true,
    allowDownBinding: Boolean = true,
): Pair<KeyGestureActions, KeyGestureActions> {
    fun flickAt(index: Int): String? = flick?.getOrNull(index)
    fun flickAction(index: Int): (() -> Unit)? = flickAt(index)?.let { letter -> { onFlickLetter?.invoke(letter); Unit } }
    val hasDirectLongPress = onDirectLongPress != null && longPressItems.isNullOrEmpty()
    val gestureActions = if (flick != null) KeyGestureActions(
        text = text,
        onTap = tapOrCtrl,
        onPress = onPressAction,
        onRelease = onReleaseAction,
        onPreview = onPreviewAction,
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
        longPressTimeoutMillis = inputPreferences.symbolLongPressMs,
        onLongPressFeedback = onLongPressFeedback,
    ) else KeyGestureActions(
        text = text,
        onTap = tapOrCtrl,
        onPress = onPressAction,
        onRelease = onReleaseAction,
        onPreview = onPreviewAction,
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
        leftText = letters?.first?.let { if (inputPreferences.uppercaseKeyLabels) it.uppercase() else it } ?: swipeLeftText,
        onRight = letters?.let { { onLetterSelection?.invoke(it.second); Unit } } ?: onSwipeRight,
        rightText = letters?.second?.let { if (inputPreferences.uppercaseKeyLabels) it.uppercase() else it } ?: swipeRightText,
        horizontalThresholdDp = if (letters != null) normalizeLetterSwipeDistance(inputPreferences.fourteenLetterSwipeDp) else 50f,
        verticalThresholdDp = normalizeSymbolSwipeDistance(inputPreferences.symbolSwipeDp),
        reserveHorizontalSwipe = letters != null,
        freeDirection = letters != null && inputPreferences.flickDirectionDisc,
        inlineHorizontalPreview = true,
        longPressDrawableIds = longPressDrawableIds.orEmpty(),
        keyWidth = keyWidthPx,
        longPressMenuCells = longPressMenuCells,
        onLongPressSelect = onLongPressSelect,
        onLongPress = onDirectLongPress.takeIf { hasDirectLongPress },
        longPressBubbleText = directLongPressLabel?.takeIf { hasDirectLongPress && it.isNotEmpty() },
        longPressTimeoutMillis = longPressTimeoutMillis ?: inputPreferences.symbolLongPressMs.takeIf { !longPressItems.isNullOrEmpty() || hasDirectLongPress },
        onLongPressFeedback = onLongPressFeedback,
    ).let { actions ->
        if (!longPressItems.isNullOrEmpty() || hasDirectLongPress) actions
        else if (!cornerSymbols) actions
        else if (longPressMenuFirst && !longPressItems.isNullOrEmpty()) actions
        else if (letterGlideOwnsDrag && symbolInputMode == SymbolInputMode.LONG_PRESS)
            actions.withGlideCornerMenu(symbolInputText, symbolInputDownText,
                inputPreferences.symbolLongPressMs, topRowDigitSwipe = glideTopRow && symbolInputText?.singleOrNull()?.isDigit() == true)
        else actions.withSymbolInput(symbolInputMode, symbolInputText, false, inputPreferences.symbolLongPressMs)
    }.let {
        if (followSymbolSwipeDirection) it.withSymbolSwipeDirection(inputPreferences.reverseSymbolSwipe) else it
    }
    val effectiveActions = if (bindings.isEmpty() || flick != null ||
        letterGroup == null || letterGroup.length !in 1..2 || onLetterSwipeAction == null) gestureActions
    else {
        val lowerGroup = letterGroup.lowercase()
        val activeBindings = bindings.filterKeys { key ->
            val isHorizontal = key == "$lowerGroup.left" || key == "$lowerGroup.right"
            when {
                // 用户显式绑定的字母上下滑快捷动作（撤销、复制等）不是角标符号，关闭「上下滑输入符号」后仍应生效；
                // 但若开启「隐藏角标时同步关闭对应滑动触发」且该方向角标已隐藏，则与九键一致停用。
                key == "$lowerGroup.up" -> allowUpBinding
                key == "$lowerGroup.down" -> allowDownBinding
                isHorizontal -> !(letterSwipeLayout || lowerGroup.length == 2)
                else -> false
            }
        }
        if (activeBindings.isEmpty()) gestureActions
        else gestureActions.withLetterSwipes(lowerGroup, activeBindings, onLetterSwipeAction)
    }
    return gestureActions to effectiveActions
}

internal fun isFullwidthCornerPunctuation(c: Char): Boolean =
    c in '\u3000'..'\u303F' || c in '\uFF01'..'\uFF60' || c in '\u2018'..'\u201F'

/**
 * 单字符全角标点的光学水平对齐补偿（像素）：
 * 中文字体里的全角标点（如 `！`、`；`、`、`、`【`、`】`）常在一整格内明显偏左或偏右，
 * 导致靠右/靠左对齐时与其他半角角标位置对不上，甚至撞到小写 `q` 的竖笔。
 * 仅在留白不对称超过 18% 字宽时按对齐边把墨迹归位，只影响显示形态，不改变上屏字符。
 */
internal fun cornerOpticalHorizontalShiftPx(
    advancePx: Float,
    inkLeftPx: Float,
    inkRightPx: Float,
    align: Alignment.Horizontal,
): Float {
    if (advancePx <= 0f || inkRightPx <= inkLeftPx) return 0f
    val leftBlank = inkLeftPx.coerceAtLeast(0f)
    val rightBlank = (advancePx - inkRightPx).coerceAtLeast(0f)
    val imbalance = rightBlank - leftBlank
    if (kotlin.math.abs(imbalance) <= advancePx * 0.18f) return 0f
    return when (align) {
        Alignment.End -> if (imbalance > 0f) imbalance else 0f
        Alignment.Start -> if (imbalance < 0f) imbalance else 0f
        else -> imbalance * 0.5f
    }
}

private fun measureCornerOpticalShiftPx(
    text: String,
    textSizePx: Float,
    align: Alignment.Horizontal,
): Float {
    if (text.length != 1 || textSizePx <= 0f || !isFullwidthCornerPunctuation(text[0])) return 0f
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textSize = textSizePx
        typeface = runCatching { AppFonts.keyLabelTypeface }.getOrDefault(android.graphics.Typeface.DEFAULT)
    }
    val advance = paint.measureText(text)
    if (advance <= 0f) return 0f
    val bounds = android.graphics.Rect()
    paint.getTextBounds(text, 0, 1, bounds)
    if (bounds.width() <= 0) return 0f
    return cornerOpticalHorizontalShiftPx(advance, bounds.left.toFloat(), bounds.right.toFloat(), align)
}

/** 统一按键角标内容槽位：开启图标模式且有图标时画矢量图标，否则按统一文字样式与单色染色规则渲染。 */
@Composable
internal fun KeyCornerSlot(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    lineHeight: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight,
    fontFamily: androidx.compose.ui.text.font.FontFamily?,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Center,
    opticalAlign: Alignment.Horizontal = Alignment.CenterHorizontally,
    maxLines: Int = 1,
    softWrap: Boolean = true,
    monoColorFont: Boolean = false,
    iconSize: Dp = (fontSize.value * 1.2f).coerceIn(10f, 16f).dp,
    textModifier: Modifier = Modifier,
) {
    if (icon != null) {
        Icon(
            imageVector = icon,
            contentDescription = text,
            tint = color,
            modifier = modifier.size(iconSize),
        )
    } else {
        val density = LocalDensity.current
        val textSizePx = with(density) { fontSize.toPx() }
        val opticalShiftPx = remember(text, textSizePx, fontFamily, opticalAlign) {
            measureCornerOpticalShiftPx(text, textSizePx, opticalAlign)
        }
        val opticalMod = if (opticalShiftPx != 0f) Modifier.graphicsLayer { translationX = opticalShiftPx } else Modifier
        Text(
            text = text,
            color = if (monoColorFont) color.copy(alpha = 1f) else color,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            textAlign = textAlign,
            maxLines = maxLines,
            softWrap = softWrap,
            fontFamily = fontFamily,
            modifier = modifier.then(textModifier).then(opticalMod).colorFontTint(color, monoColorFont),
        )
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
    /** 居中显示的矢量图标（例如数字行绑定的按键功能 / 工具栏功能）。 */
    centerVectorIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    /** 居中显示的位图图标（例如数字行绑定的启动应用图标 / 插件图标，保留原色）。 */
    centerBitmapIcon: androidx.compose.ui.graphics.ImageBitmap? = null,
    allowUpBinding: Boolean = true,
    allowDownBinding: Boolean = true,
) {
    var isPressed by remember { mutableStateOf(false) }
    val iconUnderlayCovered = LocalKeyboardUnderlayCovered.current
    LaunchedEffect(iconUnderlayCovered) {
        if (iconUnderlayCovered) isPressed = false
    }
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
    val iconSkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(
        iconSkinImageFile,
        com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY,
        crop = customStyle.resolveKeyImageCrop(styleKeyId, customStyleDark),
        targetAspect = com.kingzcheung.xime.settings.StudioSkinImageManager.defaultKeySkinAspect(styleKeyId),
    )
    val iconSkinImageAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, customStyleDark)
    val iconUnifiedOverlayImage = rememberUnifiedKeyOverlayImage(customStyle, customStyleDark, styleKeyId)
    val iconUnifiedOverlayAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val iconLayeredSingleKeyBg = customStyle.resolveUnifiedLayeredSingleKeyBg(styleKeyId, customStyleDark, backgroundColor)
    val effectiveIconBg = customSkin?.first ?: backgroundColor
    val effectiveIconTint = customSkin?.second ?: iconColor
    val keyCornerRadius = if (KeyShapes.current.isSeamless) 0.dp else customStyle.resolveCornerRadius(styleKeyId, LocalKeyCornerRadius.current)
    val keyClipShape = remember(keyCornerRadius) { com.kingzcheung.xime.ui.theme.keyCapShape(keyCornerRadius) }
    val iconPadding = customStyle.resolveVisualPadding(styleKeyId, scaledKeyVisualPadding())
    val shadowModifier = remember(shadowEnabled, shadowElevation, keyCornerRadius, KeyShapes.current, density, effectiveIconBg, frostedGlass.enabled) {
        if (shadowEnabled && !frostedGlass.enabled && !KeyShapes.current.isSeamless && effectiveIconBg.alpha > 0.01f) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(keyCornerRadius).toPx() }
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
    val iconHasCustomBg = customSkin != null && customStyle.hasExplicitBgOverride(styleKeyId, customStyleDark, isFunctionKey = true)
    val iconBgFill = if (iconHasCustomBg) {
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
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (!contentDescription.isNullOrBlank()) this.contentDescription = contentDescription
                onClick { currentOnClick(); true }
                if (hasLongClick) {
                    onLongClick { currentOnLongClick?.invoke(); true }
                }
            }
            .pointerInput(hasLongClick, iconUnderlayCovered) {
                if (iconUnderlayCovered) return@pointerInput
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
            .drawKeyCapSkinImage(
                unifiedOverlayImage = iconUnifiedOverlayImage,
                unifiedOverlayAlpha = iconUnifiedOverlayAlpha,
                singleKeyImage = iconSkinImage,
                singleKeyAlpha = iconSkinImageAlpha,
                isPressed = isPressed,
                singleKeyBgOverlay = iconLayeredSingleKeyBg,
                singleKeyCrop = customStyle.resolveKeyImageCrop(styleKeyId, customStyleDark),
            ),
                materialLevel = com.kingzcheung.xime.ui.theme.MaterialLevel.RAISED,
                applyMaterial = iconUnifiedOverlayImage != null || iconSkinImage != null || effectiveIconBg.alpha > 0.01f,
                gapLight = gapLight,
                gapLightTrigger = gapLightTrigger,
                cornerRadiusOverride = keyCornerRadius,
                gapLightPadding = iconPadding),
        contentAlignment = Alignment.Center
    ) {
        val isDeleteStyle = styleKeyId == "delete"
        val showIcon = !isDeleteStyle || customStyle.showDeleteIcon
        val deleteCustomLabel = if (isDeleteStyle) customStyle.customDeleteLabel?.takeIf { it.isNotBlank() } else null
        if (showIcon) {
            Icon(
                painter = icon,
                contentDescription = contentDescription,
                tint = effectiveIconTint,
                modifier = Modifier.size(keyIconSizeDp(maxWidth.value, maxHeight.value, iconSize.value).dp)
            )
        } else if (deleteCustomLabel != null) {
            val fgColor = effectiveIconTint
            val inputPrefs = LocalKeyboardInputPreferences.current
            val studioTypo = customStyle.activeTypography()
            val delMono = AppFonts.keyFontIsColor && studioTypo.overrideColorFont
            val delPreserve = AppFonts.keyFontIsColor && !studioTypo.overrideColorFont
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
                color = when {
                    delPreserve -> iconColor
                    delMono -> fgColor.copy(alpha = 1f)
                    else -> fgColor
                },
                fontSize = labelSp.sp,
                lineHeight = (labelSp * 1.2f).sp,
                fontWeight = studioTypo.keyWeightOr(FontWeight.Medium),
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                fontFamily = AppFonts.keyFontFamily,
                modifier = Modifier
                    .semantics {
                        if (contentDescription != null) this.contentDescription = contentDescription
                    }
                    .colorFontTint(fgColor, delMono),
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
    /** 居中显示的矢量图标（例如数字行绑定的按键功能 / 工具栏功能）。 */
    centerVectorIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    /** 居中显示的位图图标（例如数字行绑定的启动应用图标 / 插件图标，保留原色）。 */
    centerBitmapIcon: androidx.compose.ui.graphics.ImageBitmap? = null,
    /** 是否跟随「功能键仅显示图标」隐藏上方提示字；九键/笔画合并大回车的数字角标 `0` 传 false。 */
    hideHintWithFunctionKeys: Boolean = true,
    /** 非删除键的下方提示字（如回车键自定义下滑动作提示）。 */
    swipeBottomText: String? = null,
    /** 长按后是否持续连发；回车等单次长按功能传 false。 */
    repeatOnLongPress: Boolean = true,
    /** 上下滑生效距离覆盖；null 时删除键沿用清空距离，其余 80dp。 */
    actionDistanceDpOverride: Float? = null,
    /** 按住 Ctrl 亮起键面时居中展示的快捷动作短名（例如删除键显示「删词」或自定义动作名）。 */
    ctrlFaceLabel: String? = null,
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
    // 按住连删记撤回：所有布局的删除键（含手写、符号、数字面板）都是这个键，一处接上就全有。
    val startDeleteHold by rememberUpdatedState(LocalDeleteHold.current.takeIf { deleteKey })
    val repeatIntervalMs by rememberUpdatedState(if (deleteKey) LocalKeyboardInputPreferences.current.deleteRepeatSpeed.intervalMs else 30L)
    // 删除键的清空、撤回按「清空滑动距离」，显式覆盖优先，其他功能键照旧 80dp。
    val actionDistanceDp by rememberUpdatedState(actionDistanceDpOverride ?: if (deleteKey) LocalKeyboardInputPreferences.current.clearSwipeDistanceDp else 80f)
    val currentOnSwipeStateChange by rememberUpdatedState(onSwipeStateChange)
    val currentSwipeText by rememberUpdatedState(swipeText)
    val currentSwipeUpLabel by rememberUpdatedState(swipeUpLabel)
    val currentSwipeDownLabel by rememberUpdatedState(swipeDownLabel)
    val inputPrefsNow = LocalKeyboardInputPreferences.current
    val letterSwipeExecutor by rememberUpdatedState(LocalKeyboardInputActions.current.onLetterSwipeAction)
    val isSpecialClearSwipe = deleteKey && swipeText != null && swipeText != "清空"
    val useCustomDeleteSwipe = deleteKey && !isSpecialClearSwipe
    val deleteTopAction = inputPrefsNow.effectiveDeleteSwipeTop
    val deleteBottomAction = inputPrefsNow.effectiveDeleteSwipeBottom
    val currentUseCustomDeleteSwipe by rememberUpdatedState(useCustomDeleteSwipe)
    val currentDeleteTopAction by rememberUpdatedState(deleteTopAction)
    val currentDeleteBottomAction by rememberUpdatedState(deleteBottomAction)
    val strokeDeleteRelease by rememberUpdatedState(if (deleteKey) LocalStrokeDeleteRelease.current else null)
    // 删除键的上下槽位动作已直接配置为 deleteSwipeTop / deleteSwipeBottom，方向与其他按键统一跟「反转上下滑方向」走。
    val swapVertical by rememberUpdatedState(followSymbolSwipeDirection && !inputPrefsNow.reverseSymbolSwipe)
    var isPressed by remember { mutableStateOf(false) }
    val deleteUnderlayCovered = LocalKeyboardUnderlayCovered.current
    LaunchedEffect(deleteUnderlayCovered) {
        if (deleteUnderlayCovered) isPressed = false
    }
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
    val keySkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(
        keySkinImageFile,
        com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY,
        crop = customStyle.resolveKeyImageCrop(styleKeyId, customStyleDark),
        targetAspect = com.kingzcheung.xime.settings.StudioSkinImageManager.defaultKeySkinAspect(styleKeyId),
    )
    val keySkinImageAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, customStyleDark)
    val repeatUnifiedOverlayImage = rememberUnifiedKeyOverlayImage(customStyle, customStyleDark, styleKeyId)
    val repeatUnifiedOverlayAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val repeatLayeredSingleKeyBg = customStyle.resolveUnifiedLayeredSingleKeyBg(styleKeyId, customStyleDark, backgroundColor)
    val effectiveBgBase = customSkin?.first ?: backgroundColor
    val effectiveIconColor = customSkin?.second ?: iconColor
    val keyCornerRadius = if (KeyShapes.current.isSeamless) 0.dp else customStyle.resolveCornerRadius(styleKeyId, LocalKeyCornerRadius.current)
    val honeycombEdge = LocalHoneycombEdge.current
    val keyClipShape = remember(keyCornerRadius, honeycombEdge) {
        honeycombEdge?.let(::HalfHexagonShape) ?: com.kingzcheung.xime.ui.theme.keyCapShape(keyCornerRadius)
    }
    val shadowModifier = remember(shadowEnabled, shadowElevation, keyCornerRadius, KeyShapes.current, density, effectiveBgBase, frostedGlass.enabled) {
        if (shadowEnabled && !frostedGlass.enabled && !KeyShapes.current.isSeamless && effectiveBgBase.alpha > 0.01f) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(keyCornerRadius).toPx() }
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
    fun feedbackForDeleteAction(action: DeleteSwipeAction): KeyFlickFeedback = when (action) {
        DeleteSwipeAction.CLEAR -> KeyFlickFeedback.DELETE
        DeleteSwipeAction.UNDO -> KeyFlickFeedback.UNDO
        else -> KeyFlickFeedback.NORMAL
    }
    val resolvedUpFeedback = if (useCustomDeleteSwipe) feedbackForDeleteAction(deleteTopAction) else upFeedback
    val resolvedDownFeedback = if (useCustomDeleteSwipe) feedbackForDeleteAction(deleteBottomAction) else downFeedback
    val feedback = flickPreview?.let { if (it.fromTop) resolvedUpFeedback else resolvedDownFeedback }
        ?: KeyFlickFeedback.NORMAL
    val repeatHasCustomBg = customSkin != null && customStyle.hasExplicitBgOverride(styleKeyId, customStyleDark, isFunctionKey = true)
    val baseFill = if (repeatHasCustomBg) {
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
    val applyRepeatMaterial = repeatUnifiedOverlayImage != null || keySkinImage != null || effectiveBgBase.alpha > 0.01f || (flickPreview?.progress ?: 0f) > 0.01f

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .semantics { onClick { currentOnClick(); true } }
            .pointerInput(deleteUnderlayCovered) {
                if (deleteUnderlayCovered) return@pointerInput
                fun resolveDeleteAction(action: DeleteSwipeAction): (() -> Unit)? = when (action) {
                    DeleteSwipeAction.CLEAR -> currentOnSwipeUp ?: currentOnSwipe
                    DeleteSwipeAction.UNDO -> currentOnSwipeDown
                    DeleteSwipeAction.NONE -> null
                    else -> action.letterActionId?.let { id -> letterSwipeExecutor?.let { exec -> { exec(id) } } }
                }
                detectRepeatingKeyGestures {
                    val customDel = currentUseCustomDeleteSwipe
                    val resolvedUp = if (customDel) resolveDeleteAction(currentDeleteTopAction) else (currentOnSwipeUp ?: currentOnSwipe)
                    val resolvedDown = if (customDel) resolveDeleteAction(currentDeleteBottomAction) else currentOnSwipeDown
                    RepeatingKeyActions(
                        onTap = { currentOnClick() },
                        onPress = { isPressed = true; currentOnPress?.invoke() },
                        onRelease = { isPressed = false; strokeDeleteRelease?.invoke(); currentOnRelease?.invoke() },
                        onRepeat = currentOnLongClick?.let { { currentOnLongClick?.invoke(); Unit } },
                        onUp = resolvedUp?.let { fn -> { fn(); Unit } },
                        onDown = resolvedDown?.let { fn -> { fn(); Unit } },
                        onLeft = currentOnSwipeLeft?.let { { currentOnSwipeLeft?.invoke(); Unit } },
                        upLabel = if (customDel) currentDeleteTopAction.keyCapHint?.let { "上滑$it" } else (currentSwipeUpLabel ?: currentSwipeText),
                        downLabel = if (customDel) currentDeleteBottomAction.keyCapHint?.let { "下滑$it" } else currentSwipeDownLabel,
                        startDeleteDrag = startDeleteDrag,
                        startDeleteHold = startDeleteHold,
                        repeatIntervalMs = repeatIntervalMs,
                        actionDistanceDp = actionDistanceDp,
                        repeatOnLongPress = repeatOnLongPress,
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
            .then(if (feedback == KeyFlickFeedback.NORMAL) {
                Modifier.drawKeyCapSkinImage(
                    unifiedOverlayImage = repeatUnifiedOverlayImage,
                    unifiedOverlayAlpha = repeatUnifiedOverlayAlpha,
                    singleKeyImage = keySkinImage,
                    singleKeyAlpha = keySkinImageAlpha,
                    isPressed = isPressed,
                    singleKeyBgOverlay = repeatLayeredSingleKeyBg,
                    singleKeyCrop = customStyle.resolveKeyImageCrop(styleKeyId, customStyleDark),
                )
            } else Modifier)
            .keyHeldHighlight(isPressed && feedback == KeyFlickFeedback.NORMAL), materialLevel = com.kingzcheung.xime.ui.theme.MaterialLevel.RAISED,
                applyMaterial = applyRepeatMaterial,
                glowVisibility = if (feedback == KeyFlickFeedback.NORMAL) 1f else 1f - (flickPreview?.progress ?: 0f),
                gapLight = gapLight,
                cornerRadiusOverride = keyCornerRadius,
                gapLightPadding = effectivePadding)
            .then(if (honeycombEdge != null) Modifier.honeycombLabelArea(half = true) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        val contentScale = keyContentScale(maxWidth.value, maxHeight.value)
        val preferredHintSize = 10f * adaptiveHintScale(contentScale) * (customStyle.activeTypography().keySubTextScale ?: 1f)
        val preferredIconSize = keyIconSizeDp(maxWidth.value, maxHeight.value, iconSize.value)
        Box(Modifier.fillMaxSize().graphicsLayer {
            alpha = 1f - (flickPreview?.progress ?: 0f)
        }, contentAlignment = Alignment.Center) {
        val isDeleteStyle = styleKeyId == "delete"
        val isDeleteActionKey = deleteKey || isDeleteStyle
        val showIcon = !isDeleteStyle || customStyle.showDeleteIcon
        val deleteCustomLabel = if (isDeleteStyle) customStyle.customDeleteLabel?.takeIf { it.isNotEmpty() } else null
        val hideDeleteLabel = isDeleteStyle && deleteCustomLabel?.isBlank() == true
        val topDefaultHint = if (useCustomDeleteSwipe) deleteTopAction.keyCapHint else swipeText
        val bottomDefaultHint = if (useCustomDeleteSwipe) deleteBottomAction.keyCapHint else null
        val activeCtrlFace = ctrlFaceLabel?.takeIf { it.isNotBlank() }
        // 先算最终要显示的提示字，只有确实要画提示字时才触发自适应缩小，不改变纯图标键的默认尺寸。
        val topHintText = if (isDeleteActionKey) {
            if (!showIcon || hideDeleteLabel) null
            else deleteCustomLabel ?: topDefaultHint?.takeIf { !hideHintWithFunctionKeys || !inputPrefsNow.hideFunctionKeyHints }
        } else {
            swipeText?.takeIf { !hideHintWithFunctionKeys || !inputPrefsNow.hideFunctionKeyHints }
        }
        val bottomHintText = if (isDeleteActionKey) {
            if (showIcon && !hideDeleteLabel && !inputPrefsNow.hideFunctionKeyHints) bottomDefaultHint else null
        } else {
            swipeBottomText?.takeIf { !inputPrefsNow.hideFunctionKeyHints }
        }
        val hasVisibleHint = activeCtrlFace == null && honeycombEdge == null && showIcon &&
            (!topHintText.isNullOrEmpty() || !bottomHintText.isNullOrEmpty())
        val hintLayout = if (hasVisibleHint) {
            KeyboardKeyMetrics.fitIconKeyHints(
                heightDp = this@BoxWithConstraints.maxHeight.value,
                preferredHintSp = preferredHintSize,
                preferredIconDp = preferredIconSize,
                fontScale = density.fontScale,
                contentScale = contentScale,
            )
        } else {
            KeyboardKeyMetrics.IconKeyHintLayout(
                hintSizeSp = preferredHintSize,
                iconSizeDp = preferredIconSize,
                hintOffsetDp = KeyboardKeyMetrics.hintOffsetDp(this@BoxWithConstraints.maxHeight.value, preferredHintSize, density.fontScale, contentScale),
                fits = false,
            )
        }
        val hintSize = hintLayout.hintSizeSp
        val renderedIconSize = hintLayout.iconSizeDp.dp
        val hintOffset = hintLayout.hintOffsetDp.dp
        val hintFits = hintLayout.fits
        if (activeCtrlFace != null) {
            val ctrlSp = minOf(
                keyLabelSizeSp(
                    activeCtrlFace,
                    14f,
                    this@BoxWithConstraints.maxWidth.value,
                    this@BoxWithConstraints.maxHeight.value,
                    density.fontScale,
                    inputPrefsNow.keyTextScale,
                ),
                this@BoxWithConstraints.maxHeight.value / (density.fontScale * 1.4f),
            ).coerceAtLeast(1f)
            Text(
                text = activeCtrlFace,
                color = feedbackColors.foreground,
                fontSize = ctrlSp.sp,
                lineHeight = (ctrlSp * 1.2f).sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        } else if (showIcon) {
            Icon(
                painter = icon,
                contentDescription = null,
                tint = feedbackColors.foreground,
                modifier = Modifier.size(renderedIconSize)
            )
        } else if (!hideDeleteLabel) {
            // 关闭删除图标时，若有自定义文字或默认提示字则居中展示，颜色与不透明度统一由单键皮肤控制。
            val soloText = deleteCustomLabel
                ?: topDefaultHint?.takeIf { !inputPrefsNow.hideFunctionKeyHints }
            if (!soloText.isNullOrEmpty() && flickPreview?.text != soloText) {
                val inputPrefs = LocalKeyboardInputPreferences.current
                val studioTypo = customStyle.activeTypography()
                val delMono = AppFonts.keyFontIsColor && studioTypo.overrideColorFont
                val delPreserve = AppFonts.keyFontIsColor && !studioTypo.overrideColorFont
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
                    color = when {
                        delPreserve -> iconColor
                        delMono -> feedbackColors.foreground.copy(alpha = 1f)
                        else -> feedbackColors.foreground
                    },
                    fontSize = labelSp.sp,
                    lineHeight = (labelSp * 1.2f).sp,
                    fontWeight = studioTypo.keyWeightOr(FontWeight.Medium),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    fontFamily = AppFonts.keyFontFamily,
                    modifier = Modifier.colorFontTint(feedbackColors.foreground, delMono),
                )
            }
        }
        
        // Like a character key's corner hint: the hint itself becomes the moving label.
        // A half-hexagon edge key has no corner left for it, and a short key has no room above
        // the icon; the swipe still works.
        // 「功能键不显示提示字」只藏这行字，滑动和滑动时的预览照旧（GitHub #60）。
        // 删除键启用图标时，上方提示字支持自定义文字（输空格隐藏），下方同步显示下方滑动动作文字。
        if (hasVisibleHint && hintFits) {
            val iconCornerOpacity = inputPrefsNow.cornerHintOpacity
            val iconSubColor = customStyle.paletteFor(customStyleDark).keySubTextArgb?.let {
                val c = Color(it)
                c.copy(alpha = (c.alpha * iconCornerOpacity).coerceIn(0f, 1f))
            }
            val finalHintColor = iconSubColor ?: keyHintColor(effectiveIconColor, frostedGlass, 0.5f, iconCornerOpacity)
            val hintMono = AppFonts.keyLabelFontIsColor && customStyle.activeTypography().overrideColorFont
            val hintColor = if (hintMono) finalHintColor.copy(alpha = 1f) else finalHintColor
            val hintWeight = customStyle.activeTypography().keySubWeightOr(FontWeight.Normal)
            if (!topHintText.isNullOrEmpty() && flickPreview?.text != topHintText) {
                Text(
                    text = if (isDeleteStyle && deleteCustomLabel != null) deleteCustomLabel else punctuationKeyLabel(topHintText),
                    color = hintColor,
                    fontSize = hintSize.sp,
                    lineHeight = (hintSize * 1.2f).sp,
                    fontWeight = hintWeight,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.offset(y = -hintOffset).colorFontTint(finalHintColor, hintMono),
                    fontFamily = keyLabelFontFamily
                )
            }
            if (!bottomHintText.isNullOrEmpty() && flickPreview?.text != bottomHintText) {
                Text(
                    text = punctuationKeyLabel(bottomHintText),
                    color = hintColor,
                    fontSize = hintSize.sp,
                    lineHeight = (hintSize * 1.2f).sp,
                    fontWeight = hintWeight,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.offset(y = hintOffset).colorFontTint(finalHintColor, hintMono),
                    fontFamily = keyLabelFontFamily
                )
            }
        }
        }
        flickPreview?.let {
            val labelSize = keyLabelSizeSp(it.text, KeyboardKeyMetrics.LabelSize.value,
                maxWidth.value, maxHeight.value, density.fontScale)
            KeyFlickLabel(it, feedbackColors.foreground, maxWidth.value, maxHeight.value, preferredHintSize, labelSize)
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
