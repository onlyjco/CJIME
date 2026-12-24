package com.kingzcheung.xime.ui.keyboard

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.magnifier
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.kingzcheung.xime.rime.PinyinEditSession
import com.kingzcheung.xime.rime.PinyinEditDisplay

/**
 * 点拼音时手指落点对到哪个光标位置：离某个音节分界（隔音符两边、开头、末尾）不到 [slopPx] 就落在那个分界上，
 * 否则照字落点。看得到的间距不变，只是分界两边的可点范围放宽。
 * [isSeparator] 是这段字里的分隔符（编辑条里是隔音符，屏上拼音还有空格、零宽空格）。
 */
internal fun snapPreeditTap(layout: TextLayoutResult, position: Offset, slopPx: Float,
    isSeparator: (Char) -> Boolean): Int {
    val text = layout.layoutInput.text.text
    val maxY = (layout.size.height - 1).coerceAtLeast(0).toFloat()
    val clamped = Offset(position.x, position.y.coerceIn(0f, maxY))
    val exact = layout.getOffsetForPosition(clamped)
    if (text.isEmpty()) return exact
    val line = layout.getLineForVerticalPosition(clamped.y)
    val start = layout.getLineStart(line)
    val end = layout.getLineEnd(line)
    var best = exact
    var bestDistance = Float.MAX_VALUE
    for (offset in start..end) {
        val boundary = offset == 0 || offset == text.length ||
            isSeparator(text[offset - 1]) || isSeparator(text[offset])
        if (!boundary) continue
        val distance = kotlin.math.abs(layout.getHorizontalPosition(offset, true) - clamped.x)
        if (distance < bestDistance) { bestDistance = distance; best = offset }
    }
    return if (bestDistance <= slopPx) best else exact
}

/** 编辑条里音节分界两边各放宽多少（约半个指尖）。 */
internal val PreeditTapSlop = 10.dp

/** 屏上拼音（气泡、小签、整行）里的分隔符。 */
internal fun isShownPreeditSeparator(c: Char): Boolean = c == ' ' || c == '\'' || c == '\u200B'

/**
 * 记下点屏上拼音时手指落在哪个字母后面，打开编辑时光标放在那里。
 * 外层可点的块用 [record]，里面的字用 [textModifier]；点开时 [lettersBefore] 给出落点前面有几个字母，算不出来是 null（光标照旧）。
 */
internal class PreeditTapPoint {
    private var box: androidx.compose.ui.layout.LayoutCoordinates? = null
    private var textCoordinates: androidx.compose.ui.layout.LayoutCoordinates? = null
    private var textLayout: TextLayoutResult? = null
    private var down: Offset? = null

    /** 外层可点的块：记下它的坐标和手指按下的位置（不吃掉点按，点开照旧由它的 clickable 管）。 */
    fun record(): Modifier = Modifier
        .onGloballyPositioned { box = it }
        .pointerInput(this) {
            awaitEachGesture { down = awaitFirstDown(requireUnconsumed = false).position }
        }

    /** 里面那段字：记下它的坐标；排版结果交给 [layout]。 */
    fun textModifier(): Modifier = Modifier.onGloballyPositioned { textCoordinates = it }

    fun layout(result: TextLayoutResult) { textLayout = result }

    fun lettersBefore(slopPx: Float): Int? {
        val point = down ?: return null
        val outer = box?.takeIf { it.isAttached } ?: return null
        val inner = textCoordinates?.takeIf { it.isAttached } ?: return null
        val result = textLayout ?: return null
        val offset = snapPreeditTap(result, inner.localPositionOf(outer, point), slopPx, ::isShownPreeditSeparator)
        return com.kingzcheung.xime.rime.preeditLettersBefore(result.layoutInput.text.text, offset)
    }
}

/** 由外层 [PreeditLabel] 传给内嵌编辑态的几何、字形与纠错状态，保证进入/退出编辑不跳尺寸并保持标红。 */
data class PreeditEditorHostStyle(
    val fontSize: TextUnit,
    val lineHeight: TextUnit,
    val textColor: Color,
    val textStyle: androidx.compose.ui.text.TextStyle,
    val maxLines: Int,
    val closeButtonSize: Dp,
    val closeIconSize: Dp,
    val correctedText: String = "",
    val correctionFullScheme: com.kingzcheung.xime.settings.DoublePinyinScheme? = null,
    val barScale: Float = 1f,
)

/**
 * 拼音编辑条内容本体：浮在应用上时直接放进 IME 顶带或气泡容器内切换，不拆窗、不闪白、无展开动画、无涟漪；
 * 当 [externalSurface] 为 true 时由外层 [PreeditLabel] 统一承载底色、边框、圆角与留白，实现点开/关闭零视觉跳变。
 */
@Composable
internal fun PreeditEditorContent(
    session: PinyinEditSession,
    keyColor: Color,
    textColor: Color,
    accentColor: Color,
    onClose: () -> Unit,
    onCaret: (Int) -> Unit,
    onReplace: (String) -> Unit,
    preedit: String = session.text,
    floatingColor: Color? = null,
    textShadow: Shadow? = null,
    preserveTextColor: Boolean = false,
    textSize: TextUnit = PreeditStyle.FontSize,
    textLineHeight: TextUnit = textSize * 1.35f,
    textStyleOverride: androidx.compose.ui.text.TextStyle? = null,
    maxLines: Int = 1,
    externalSurface: Boolean = false,
    closeButtonSize: Dp = 32.dp,
    closeIconSize: Dp = 24.dp,
    correctedText: String = "",
    correctionFullScheme: com.kingzcheung.xime.settings.DoublePinyinScheme? = null,
    barScale: Float = 1f,
    modifier: Modifier = Modifier,
) {
    if (LocalOnBackPressedDispatcherOwner.current != null) BackHandler(onBack = onClose)
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val scroll = rememberScrollState()
    val verticalScroll = rememberScrollState()
    val density = LocalDensity.current
    val currentCaret by rememberUpdatedState(onCaret)
    // 保持与预览气泡一致的自动音节分隔符，避免点开编辑条时尾部编码间距变化导致位移。
    val display = remember(session.text, session.isT9, session.schemaId, session.protectedText, preedit) {
        val encoding = if (session.isT9) null else com.kingzcheung.xime.settings.InputEncodingResolver.resolve(session.schemaId)
        val isMerged14 = encoding?.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14
        val groups = encoding?.mergedSpec?.groups.orEmpty()
        val reading = if (session.isT9) preedit.removePrefix(session.protectedText).trim()
            else com.kingzcheung.xime.rime.doublePinyinEditReading(
                session.schemaId, session.text, preedit.removePrefix(session.protectedText).trim(), groups
            )
        PinyinEditDisplay(session.text, reading, session.isT9,
            includeAutomaticBoundaries = true, isMerged14 = isMerged14, groups = groups)
    }
    val rawCode = display.text.ifEmpty { " " }
    val isMultiLine = maxLines > 1
    // 多行编辑与 PreeditLabel 保持一致，在隔音符后插入零宽断行符，确保音节边界折行不跳字。
    val code = if (isMultiLine && rawCode.contains('\'')) rawCode.replace("'", "'\u200B") else rawCode
    val rawDisplayCaret = display.displayOffset(session.caret)
    val displayCaret = if (code === rawCode) rawDisplayCaret
        else rawDisplayCaret + rawCode.take(rawDisplayCaret.coerceIn(0, rawCode.length)).count { it == '\'' }
    val viewportPx = with(density) { (textLineHeight * maxLines).roundToPx() }
    LaunchedEffect(session.caret, code, layout, isMultiLine, verticalScroll.maxValue) {
        val result = layout?.takeIf { it.layoutInput.text.text == code } ?: return@LaunchedEffect
        val clampedCaret = displayCaret.coerceIn(0, code.length)
        if (isMultiLine) {
            if (verticalScroll.maxValue == 0 || verticalScroll.maxValue == Int.MAX_VALUE) return@LaunchedEffect
            val line = result.getLineForOffset(clampedCaret)
            val top = result.getLineTop(line).toInt()
            val bottom = result.getLineBottom(line).toInt()
            val target = when {
                top < verticalScroll.value -> top
                bottom > verticalScroll.value + viewportPx -> bottom - viewportPx
                else -> verticalScroll.value
            }
            verticalScroll.scrollTo(target.coerceIn(0, verticalScroll.maxValue))
        } else {
            result.getCursorRect(clampedCaret).let {
                if (it.left < scroll.value) scroll.scrollTo(it.left.toInt().coerceAtLeast(0))
                else if (it.right > scroll.value + scroll.viewportSize)
                    scroll.scrollTo((it.right - scroll.viewportSize + 16).toInt().coerceAtLeast(0))
            }
        }
    }
    val codeColor = when {
        externalSurface -> textColor
        floatingColor != null -> if (preserveTextColor) textColor.copy(alpha = 1f)
            else readableThemeText(textColor, floatingColor.copy(alpha = 1f))
        else -> textColor.copy(alpha = 0.9f)
    }
    val iconColor = if (floatingColor != null || externalSurface) codeColor else textColor
    val textStyle = textStyleOverride ?: LocalTextStyle.current.copy(shadow = if (floatingColor != null) null else textShadow)
    val lineHeight = textLineHeight
    val rowSurface = if (externalSurface || floatingColor == null) Modifier
        else Modifier.heightIn(min = PreeditStyle.SurfaceHeight).clip(RoundedCornerShape(4.dp))
            .background(floatingColor)
    var touchCoordinates by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    var textCoordinates by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    var closeCoordinates by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    var magnifierPosition by remember(code) { mutableStateOf(Offset.Unspecified) }
    val safeBarScale = barScale.coerceAtLeast(0.5f)
    val annotatedCode = remember(code, correctedText, correctionFullScheme) {
        if (correctedText.isEmpty()) AnnotatedString(code)
        // 编辑态显示的是双拼原码（doublePinyinEditReading 已还原），开启「双拼编码显示全拼」时须按原码对齐。
        else preeditErrorAnnotatedString(code, correctedText, correctionFullScheme, doublePinyinRawKeys = correctionFullScheme != null)
    }
    fun isPointInClose(point: Offset): Boolean {
        val outer = touchCoordinates?.takeIf { it.isAttached } ?: return false
        val close = closeCoordinates?.takeIf { it.isAttached } ?: return false
        val local = close.localPositionOf(outer, point)
        return local.x >= 0f && local.x <= close.size.width && local.y >= 0f && local.y <= close.size.height
    }
    fun mapPointToText(point: Offset, result: TextLayoutResult): Offset {
        val outer = touchCoordinates?.takeIf { it.isAttached }
        val inner = textCoordinates?.takeIf { it.isAttached }
        val raw = if (outer != null && inner != null) inner.localPositionOf(outer, point) else point
        val maxY = (result.size.height - 1).coerceAtLeast(0).toFloat()
        return Offset(raw.x, raw.y.coerceIn(0f, maxY))
    }
    val currentDisplay by rememberUpdatedState(display)
    val currentCode by rememberUpdatedState(code)
    val currentRawCode by rememberUpdatedState(rawCode)
    val currentLayout by rememberUpdatedState(layout)
    fun displayOffsetToRaw(offset: Int): Int {
        val c = currentCode
        val r = currentRawCode
        val d = currentDisplay
        return if (c === r) d.rawOffset(offset)
        else d.rawOffset(offset - c.take(offset.coerceIn(0, c.length)).count { it == '\u200B' })
    }
    val editPointerModifier = Modifier
        .onGloballyPositioned { touchCoordinates = it }
        .pointerInput(Unit) {
            // 统一单手势循环处理点按与拖动（禁掉子 Text 自带的滚动手势抢事件），避免水平拖动时被 horizontalScroll 吃掉导致光标拖不动。
            val slop = PreeditTapSlop.toPx()
            val dragSlop = viewConfiguration.touchSlop * 0.5f
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (isPointInClose(down.position)) return@awaitEachGesture
                val pointerId = down.id
                val startPos = down.position
                var dragged = false
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            if (!dragged) {
                                currentLayout?.let {
                                    currentCaret(displayOffsetToRaw(snapPreeditTap(it, mapPointToText(change.position, it), slop, ::isShownPreeditSeparator)))
                                }
                            }
                            change.consume()
                            break
                        }
                        if (!dragged && (change.position - startPos).getDistance() >= dragSlop) {
                            dragged = true
                        }
                        if (dragged) {
                            change.consume()
                            currentLayout?.let { result ->
                                val textPoint = mapPointToText(change.position, result)
                                magnifierPosition = textPoint
                                currentCaret(displayOffsetToRaw(result.getOffsetForPosition(textPoint)))
                            }
                        }
                    }
                } finally {
                    magnifierPosition = Offset.Unspecified
                }
            }
        }
    val outerModifier = when {
        externalSurface -> modifier.testTag("preedit-editor").then(editPointerModifier)
        floatingColor == null -> {
            modifier.height(44.dp).testTag("preedit-editor")
                .then(editPointerModifier)
                .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
        }
        else -> {
            // 外层保持 44dp 全高感应，视觉留白放在 pointerInput 之后，文字起点与基线不位移。
            modifier.heightIn(min = 44.dp).testTag("preedit-editor")
                .then(editPointerModifier)
                .padding(vertical = 6.dp)
        }
    }
    val textScrollModifier = if (isMultiLine) {
        Modifier.padding(vertical = 4.dp)
            .heightIn(max = with(density) { viewportPx.toDp() })
            .verticalScroll(verticalScroll, enabled = false)
    } else {
        Modifier.horizontalScroll(scroll, enabled = false)
            .padding(vertical = if (!externalSurface && floatingColor != null) 4.dp else 0.dp)
    }
    Row(outerModifier, verticalAlignment = Alignment.CenterVertically) {
        val innerRowModifier = if (externalSurface) Modifier.wrapContentWidth() else Modifier.weight(1f)
        Row(innerRowModifier.then(rowSurface), verticalAlignment = Alignment.CenterVertically) {
            val textBoxModifier = when {
                externalSurface -> Modifier.weight(1f, fill = false)
                floatingColor == null -> Modifier.weight(1f).preeditSurface(keyColor)
                else -> Modifier.weight(1f).heightIn(min = PreeditStyle.SurfaceHeight).padding(horizontal = 8.dp)
            }
            Box(textBoxModifier.testTag("preedit-editor-surface"),
                contentAlignment = Alignment.CenterStart) {
                Text(annotatedCode, color = codeColor, fontSize = textSize, lineHeight = lineHeight,
                    maxLines = if (isMultiLine) Int.MAX_VALUE else 1, softWrap = isMultiLine, style = textStyle,
                    onTextLayout = { layout = it }, modifier = (if (externalSurface) Modifier else Modifier.fillMaxWidth())
                        .then(textScrollModifier)
                        .onGloballyPositioned { textCoordinates = it }
                        .magnifier(
                            sourceCenter = { magnifierPosition },
                            magnifierCenter = {
                                if (magnifierPosition == Offset.Unspecified) Offset.Unspecified
                                else Offset(magnifierPosition.x, magnifierPosition.y - 38.dp.toPx() / safeBarScale)
                            },
                        )
                        .testTag("preedit-editor-code")
                        .semantics {
                            editableText = AnnotatedString(session.text)
                            textSelectionRange = TextRange(session.caret)
                            setSelection { start, end, _ ->
                                if (start != end) false else { currentCaret(start.coerceIn(0, session.text.length)); true }
                            }
                            setText { onReplace(it.text); true }
                        }
                        .drawBehind {
                            layout?.takeIf { it.layoutInput.text.text == code }?.getCursorRect(displayCaret.coerceIn(0, code.length))?.let {
                                drawLine(accentColor, Offset(it.left, it.top), Offset(it.left, it.bottom), 2.dp.toPx())
                            }
                        })
            }
            Box(Modifier.padding(start = 4.dp).size(closeButtonSize)
                .onGloballyPositioned { closeCoordinates = it }
                .clip(RoundedCornerShape(4.dp))
                .then(if (!externalSurface && floatingColor == null) Modifier.background(keyColor.copy(alpha = 0.62f)) else Modifier)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose,
                ).testTag("preedit-editor-close"), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Close, "关闭拼音编辑", tint = iconColor, modifier = Modifier.size(closeIconSize))
            }
        }
    }
}

/** A non-focusable editing strip above the IME: no replacement keyboard or extra row of keys. */
@Composable
internal fun PreeditEditorBar(
    session: PinyinEditSession,
    keyColor: Color,
    textColor: Color,
    accentColor: Color,
    onClose: () -> Unit,
    onCaret: (Int) -> Unit,
    onReplace: (String) -> Unit,
    preedit: String = session.text,
    inline: Boolean = false,
) {
    val density = LocalDensity.current
    val gap = with(density) { 2.dp.roundToPx() }
    val floatingColor = if (inline) null else floatingPreeditColor(
        keyColor.takeUnless { it == Color.Unspecified || it.alpha == 0f }
            ?: com.kingzcheung.xime.ui.theme.LocalMaterialPalette.current?.surface ?: keyColor,
        keyColor)
    val editorBounds = remember { mutableStateOf<IntRect?>(null) }
    val position = remember(gap) { object : PopupPositionProvider {
        override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
            layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset = IntOffset(
            anchorBounds.left.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            (anchorBounds.top - popupContentSize.height - gap).coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
            .also { offset ->
                val bounds = IntRect(offset, popupContentSize)
                if (editorBounds.value != bounds) editorBounds.value = bounds
            }
    } }
    BoxWithConstraints(if (inline) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().height(0.dp)) {
        val width = maxWidth
        if (inline) {
            PreeditEditorContent(session, keyColor, textColor, accentColor, onClose, onCaret, onReplace,
                preedit = preedit, floatingColor = null, modifier = Modifier.width(width))
        } else {
            val glass = LocalKeyboardInputPreferences.current.frostedGlass.normalized()
            if (floatingPreeditBlurBehind(glass)) {
                val start = with(density) { 8.dp.roundToPx() }
                val end = with(density) { 4.dp.roundToPx() }
                val vertical = with(density) { 6.dp.roundToPx() }
                PreeditBubbleBlur(editorBounds.value?.let {
                    IntRect(it.left + start, it.top + vertical, it.right - end, it.bottom - vertical)
                }, glass.blurRadiusDp, with(density) { 4.dp.toPx() })
            }
            Popup(popupPositionProvider = position,
                properties = PopupProperties(focusable = false, dismissOnBackPress = false, dismissOnClickOutside = false)) {
                PreeditWindowAlpha(hidden = false)
                PreeditEditorContent(session, keyColor, textColor, accentColor, onClose, onCaret, onReplace,
                    preedit = preedit, floatingColor = floatingColor,
                    modifier = Modifier.width(width).padding(start = 8.dp, end = 4.dp))
            }
        }
    }
}

internal object PreeditStyle {
    /** 输入的拼音跟「候选字大小」一起放大缩小（用户 11-15：有人说拼音太小）；默认字号下仍是 18sp。 */
    val FontSize: androidx.compose.ui.unit.TextUnit
        @androidx.compose.runtime.Composable get() = (18f * candidateSizeFactor(rememberCandidateTextSize())).sp
    val SurfaceHeight = 32.dp
}

internal fun Modifier.preeditSurface(color: Color): Modifier = heightIn(min = PreeditStyle.SurfaceHeight)
    .clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = color.alpha * 0.62f)).padding(horizontal = 8.dp)
