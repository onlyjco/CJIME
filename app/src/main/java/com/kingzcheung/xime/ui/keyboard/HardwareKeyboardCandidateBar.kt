package com.kingzcheung.xime.ui.keyboard

import android.graphics.Rect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import com.kingzcheung.xime.settings.SettingsPreferences
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlin.math.ceil
import kotlin.math.floor
import com.kingzcheung.xime.service.HardwareCursorAnchor

private const val MAX_VISIBLE_CANDIDATES = com.kingzcheung.xime.service.HARDWARE_PAGE_SIZE
internal val HardwareCandidateCornerRadius = 8.dp

@Composable
fun HardwareKeyboardCandidateBar(
    inputText: String,
    preeditText: String,
    candidates: List<String>,
    hasNextPage: Boolean,
    hasPrevPage: Boolean,
    cursorAnchor: HardwareCursorAnchor?,
    highlightIndex: Int,
    cardBackgroundColor: Color,
    candidateTextColor: Color,
    activeColor: Color,
    selectedTextColor: Color = activeColor,
    onCandidateSelect: ((Int) -> Unit)? = null,
    onBoundsChanged: (Rect?) -> Unit = {},
    avoidBoundsInWindow: Rect? = null,
    preeditBackgroundColor: Color = cardBackgroundColor,
    comments: List<String> = emptyList(),
    onPrevious: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    surface: (@Composable () -> Modifier)? = null,
    bottomDocked: Boolean = false,
    onPreeditBoundsChanged: (Rect?) -> Unit = {},
    showNumberLabels: Boolean = true,
    showPreedit: Boolean = true,
    frostedGlass: com.kingzcheung.xime.settings.FrostedGlassConfig = com.kingzcheung.xime.settings.FrostedGlassConfig(),
    /** 「自动避开输入区域」开启时传入光标位置：浮卡盖住这一行就上下挪开。与 [cursorAnchor] 跟随无关。 */
    avoidCaret: HardwareCursorAnchor? = null,
    commentsAreGlosses: Boolean = false,
    /** 候选行画了哪些、完整显示了几个（翻页按这个数走）。 */
    onShown: ((List<String>, Int) -> Unit)? = null,
    /** 当前是否处于同一轮连续输入中（中文组词或英文直输单词）；用于稳定浮窗宽度和位置避免逐键跳动。 */
    inputActive: Boolean = inputText.isNotEmpty() || preeditText.isNotEmpty(),
    /** 输入框会话编号：切换输入框时重置初始光标锁定及跨帧位置记忆。 */
    inputSessionId: Long = 0L,
    /** 展开候选面板时使用的完整页候选（避免长句单行 fitCount==1 切片后丢失展开按钮或面板只剩 1 词）。 */
    gridCandidates: List<String> = candidates,
    isDarkTheme: Boolean = false,
    /** 物理键盘按下翻页键时递增，直接展开候选栏方便选择。 */
    expandToken: Int = 0,
    /** 物理键盘语音会话是否处于激活状态：开启时随光标（或居中）显示「正在聆听」胶囊，与候选框冲突时叠在其上方。 */
    voiceActive: Boolean = false,
    voiceAmplitudeProvider: () -> Float = { 0f },
    voiceRecognitionState: com.kingzcheung.xime.speech.RecognitionState = com.kingzcheung.xime.speech.RecognitionState.IDLE,
    voiceModelLoading: Boolean = false,
    onVoiceToggle: (() -> Unit)? = null,
    onVoicePillBoundsChanged: (Rect?) -> Unit = {},
    onExpandedChanged: (Boolean) -> Unit = {},
) {
    val reportBounds by rememberUpdatedState(onBoundsChanged)
    val reportPreeditBounds by rememberUpdatedState(onPreeditBoundsChanged)
    val reportVoicePillBounds by rememberUpdatedState(onVoicePillBoundsChanged)
    val reportExpanded by rememberUpdatedState(onExpandedChanged)
    val displayText = if (showPreedit) preeditText.ifEmpty { inputText } else ""
    // 中文组词中若引擎无候选（如极少数无解乱码），视觉上兜底展示原编码，避免候选栏凭空蒸发。
    val fallbackRawCandidate = !bottomDocked && candidates.isEmpty() && inputText.isNotEmpty()
    val shownCandidates = if (fallbackRawCandidate) listOf(inputText) else candidates
    val shownComments = if (fallbackRawCandidate) emptyList() else comments
    val effectiveShowNumbers = if (fallbackRawCandidate) false else showNumberLabels
    val hasContent = shownCandidates.isNotEmpty() || displayText.isNotEmpty()

    val density = LocalDensity.current
    val context = LocalContext.current
    val fontSize = rememberCandidateTextSize().sp
    val measurer = rememberTextMeasurer()
    val themeKey = com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current?.key ?: cardBackgroundColor
    val shadowRadius = with(density) { 1.dp.toPx() }
    val textSurface = remember(frostedGlass, cardBackgroundColor, themeKey, shadowRadius, candidateTextColor, selectedTextColor, activeColor) {
        if (frostedGlass.enabled) resolveFrostedTextSurface(cardBackgroundColor, candidateTextColor, selectedTextColor, activeColor, frostedGlass, themeKey, shadowRadius) else null
    }
    val visuals = CandidateBarVisuals(
        cardBackgroundColor, candidateTextColor, Color.Transparent,
        activeColor, selectedTextColor, isDarkTheme = isDarkTheme,
        preeditBackgroundColor = preeditBackgroundColor,
    ).withTextSurface(textSurface)
    val showCandidates = !bottomDocked && shownCandidates.isNotEmpty()
    // 直接按 inputSessionId + inputActive 同步复位展开态，避免空格上屏进联想首帧残留一帧旧展开态造成闪烁。
    var expanded by remember(inputSessionId, inputActive) { mutableStateOf(false) }
    LaunchedEffect(expanded, showCandidates, fallbackRawCandidate) {
        reportExpanded(expanded && showCandidates && !fallbackRawCandidate)
    }
    LaunchedEffect(showCandidates) { if (!showCandidates) reportBounds(null) }
    LaunchedEffect(displayText) { if (displayText.isEmpty()) reportPreeditBounds(null) }
    LaunchedEffect(voiceActive) { if (!voiceActive) reportVoicePillBounds(null) }
    DisposableEffect(Unit) {
        onDispose { reportBounds(null); reportPreeditBounds(null); reportVoicePillBounds(null); reportExpanded(false) }
    }
    val voiceLevel by animateFloatAsState(
        targetValue = if (voiceActive && voiceRecognitionState == com.kingzcheung.xime.speech.RecognitionState.LISTENING) {
            microphoneLevel(voiceAmplitudeProvider())
        } else 0f,
        animationSpec = tween(100),
        label = "hardware-candidate-voice-level",
    )
    var voiceHasListened by remember { mutableStateOf(false) }
    LaunchedEffect(voiceActive, voiceRecognitionState) {
        if (!voiceActive) {
            voiceHasListened = false
        } else if (voiceRecognitionState == com.kingzcheung.xime.speech.RecognitionState.LISTENING) {
            voiceHasListened = true
        }
    }
    var showModelLoading by remember { mutableStateOf(false) }
    LaunchedEffect(voiceActive, voiceModelLoading) {
        if (voiceActive && voiceModelLoading) {
            kotlinx.coroutines.delay(com.kingzcheung.xime.speech.VOICE_MODEL_LOADING_DEBOUNCE_MS)
            showModelLoading = true
        } else {
            showModelLoading = false
        }
    }
    var showVoiceStarting by remember { mutableStateOf(false) }
    LaunchedEffect(voiceActive, voiceHasListened, voiceRecognitionState) {
        if (voiceActive && !voiceHasListened && voiceRecognitionState != com.kingzcheung.xime.speech.RecognitionState.LISTENING) {
            kotlinx.coroutines.delay(320L)
            showVoiceStarting = true
        } else {
            showVoiceStarting = false
        }
    }

    // 同一轮输入内锁定起始光标横坐标，避免每敲一字浮窗跟着横跳。
    var startAnchor by remember(inputSessionId, inputActive) { mutableStateOf<HardwareCursorAnchor?>(null) }
    // 跟随光标态下允许临时拖动候选窗避让遮挡，切换输入/上屏进联想时同步复位，杜绝首帧残留旧偏移闪一下。
    var userDragOffset by remember(inputSessionId, inputActive) { mutableStateOf(Offset.Zero) }
    LaunchedEffect(inputSessionId, inputActive, cursorAnchor == null) {
        if (inputActive && startAnchor == null) {
            startAnchor = cursorAnchor
        }
    }
    LaunchedEffect(bottomDocked) {
        if (bottomDocked) userDragOffset = Offset.Zero
    }
    val steadyAnchor = if (inputActive) hardwareSteadyAnchor(cursorAnchor, startAnchor) else cursorAnchor
    val touchSlop = LocalViewConfiguration.current.touchSlop

    val view = LocalView.current
    val viewLoc = remember { IntArray(2) }
    // 宿主始终常驻测量原点：避免空闲卸载后首字第一帧 hostPositionInRoot==null 闪到底部右下角。
    var hostPositionInRoot by remember { mutableStateOf<IntOffset?>(null) }
    var hostPositionInWindow by remember { mutableStateOf<IntOffset?>(null) }
    val commentsAllowed = rememberCandidateCommentsAllowed()

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().testTag("hardware-candidate-host").onGloballyPositioned { coordinates ->
            val position = coordinates.positionInRoot()
            hostPositionInRoot = IntOffset(position.x.roundToInt(), position.y.roundToInt())
            val windowPosition = coordinates.positionInWindow()
            hostPositionInWindow = IntOffset(windowPosition.x.roundToInt(), windowPosition.y.roundToInt())
        }
    ) {
        if (!hasContent && !voiceActive) {
            LaunchedEffect(Unit) { reportBounds(null); reportPreeditBounds(null); reportVoicePillBounds(null) }
            return@BoxWithConstraints
        }
        val marginPx = with(density) { 8.dp.roundToPx() }
        val gapPx = with(density) { 8.dp.roundToPx() }
        val minGapPx = with(density) { 2.dp.roundToPx() }
        val maxCardWidth = (maxWidth - 16.dp).coerceIn(1.dp, 560.dp)
        val maxCardHeight = (maxHeight - 16.dp).coerceAtLeast(1.dp)
        view.getLocationOnScreen(viewLoc)
        val origin = (hostPositionInRoot ?: IntOffset.Zero) + IntOffset(viewLoc[0], viewLoc[1])
        val followsCaret = hostPositionInRoot != null && !bottomDocked
        val commentsShown = candidateCommentsVisible(maxCardWidth.value, density.fontScale, fontSize.value, commentsAllowed)
        val stripTypo = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current.activeTypography()
        val commentStyle = TextStyle(fontSize = (fontSize.value * 11f / 19f).sp, fontFamily = AppFonts.commentFontFamily)
        val candidateWindow = shownCandidates.take(MAX_VISIBLE_CANDIDATES)
        val expandedGridWords = (if (fallbackRawCandidate) shownCandidates else gridCandidates.ifEmpty { shownCandidates })
            .take(30)
        val itemTextWidthsPx = candidateWindow.mapIndexed { index, text ->
            val comment = if (commentsShown) shownComments.getOrNull(index).orEmpty() else ""
            val weight = stripTypo.candidateWeightOr(
                if (index == highlightIndex) androidx.compose.ui.text.font.FontWeight.Medium
                else androidx.compose.ui.text.font.FontWeight.Normal,
                index == highlightIndex,
            )
            measurer.measure(
                AnnotatedString(candidateNumberedText(text, index, effectiveShowNumbers)),
                candidatePrimaryTextStyle(fontSize, AppFonts.candidateFontFamily, index == highlightIndex, weight),
                softWrap = false,
            ).size.width +
                if (comment.isEmpty()) 0 else measurer.measure(AnnotatedString(comment), commentStyle, softWrap = false).size.width +
                    with(density) { 3.dp.roundToPx() }
        }
        val tentativeExpandButton = !fallbackRawCandidate &&
            (expandedGridWords.size > 1 || candidateWindow.size > 1 || hasNextPage || hasPrevPage)
        val buttons = if (tentativeExpandButton) 1 else 0
        val maxCardWidthPx = with(density) { maxCardWidth.roundToPx() }
        val minCardWidthPx = with(density) { minOf(64.dp, maxCardWidth).roundToPx() }
        val rowFit = fitHardwareCandidateRow(
            itemTextWidthsPx = itemTextWidthsPx,
            maxCardWidthPx = maxCardWidthPx,
            minCardWidthPx = minCardWidthPx,
            itemHorizontalPaddingPx = with(density) { 10.dp.roundToPx() },
            itemSpacingPx = with(density) { 8.dp.roundToPx() },
            chromeWidthPx = with(density) { (40 * buttons + 12 + 4).dp.roundToPx() },
        )
        val rowCandidates = candidateWindow.take(rowFit.fitCount)
        val rowComments = shownComments.take(rowFit.fitCount)
        val extraExpandedWords = if (expandedGridWords.size > rowCandidates.size) {
            expandedGridWords.drop(rowCandidates.size)
        } else emptyList()
        val showExpandButton = !fallbackRawCandidate && (extraExpandedWords.isNotEmpty() || hasNextPage || hasPrevPage)
        LaunchedEffect(expandToken, showExpandButton) {
            if (expandToken > 0 && showExpandButton) expanded = true
        }
        val rowHasNextPage = hasNextPage || rowFit.fitCount < candidateWindow.size
        val tightWidth = with(density) { rowFit.tightWidthPx.toDp() }.coerceIn(minOf(64.dp, maxCardWidth), maxCardWidth)
        // 尽量沿用收起态宽度让第一行 0 位移；仅当收起态过窄时才适度放宽下方展开空间。
        val contentWidth = if (expanded && extraExpandedWords.isNotEmpty() && tightWidth < 260.dp) {
            minOf(320.dp, maxCardWidth)
        } else tightWidth
        val reportShownNow by rememberUpdatedState(onShown)
        LaunchedEffect(candidateWindow, rowFit.fitCount, fallbackRawCandidate, bottomDocked) {
            if (!bottomDocked && !fallbackRawCandidate && rowFit.fitCount > 0 && rowFit.fitCount < candidateWindow.size) {
                reportShownNow?.invoke(candidateWindow, rowFit.fitCount)
            }
        }
        val caretLine = avoidCaret?.takeIf { hostPositionInRoot != null && it.top.isFinite() && it.bottom.isFinite() }
            ?.let { HardwareCandidateExclusion(0, (it.top - origin.y).roundToInt(), constraints.maxWidth, (it.bottom - origin.y).roundToInt()) }
        val dockBounds = if (bottomDocked) hostPositionInWindow?.let { originInWindow ->
            avoidBoundsInWindow?.let { IntOffset(it.left - originInWindow.x, it.top - originInWindow.y) }
        } else null
        val liveLine = cursorAnchor
            ?.takeIf { followsCaret }
            ?.inHost(origin.x.toFloat(), origin.y.toFloat())
            ?.copy(left = 0, right = constraints.maxWidth)
            ?.takeIf { it.bottom > it.top }
        val placementHolder = remember(
            inputSessionId, inputActive, expanded, bottomDocked, showPreedit,
            constraints.maxWidth, constraints.maxHeight, origin, density,
        ) { arrayOfNulls<HardwarePlacementMemory>(1) }
        val placedOrigin = remember { arrayOf(IntOffset.Zero) }
        val awaitingInitialLayout = !bottomDocked && hostPositionInRoot == null
        val rowMinHeight = hardwareCandidateRowHeight()

        // 单帧同步测量+定位：直接用本帧实测的 placeable 宽高落位，彻底消除双帧 cardSize 滞后导致的展开闪跳与出格；
        // 语音状态胶囊与候选框在同一 Layout 遍内协同排布：跟光标走、冲突时直接叠在候选框正上方、关跟随时居中显示。
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                if (hasContent) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = maxCardWidth)
                            .heightIn(max = maxCardHeight)
                            .then(
                                if (bottomDocked) Modifier else Modifier.pointerInput(Unit) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                        val downHost = Offset(placedOrigin[0].x.toFloat(), placedOrigin[0].y.toFloat()) + down.position
                                        val startDragOffset = userDragOffset
                                        var dragging = false
                                        while (true) {
                                            val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                                .firstOrNull { it.id == down.id } ?: break
                                            val curHost = Offset(placedOrigin[0].x.toFloat(), placedOrigin[0].y.toFloat()) + change.position
                                            val total = curHost - downHost
                                            if (!dragging && !change.isConsumed && total.getDistance() > touchSlop) {
                                                dragging = true
                                            }
                                            if (dragging) {
                                                userDragOffset = startDragOffset + total
                                                change.consume()
                                            }
                                            if (!change.pressed) break
                                        }
                                    }
                                },
                            )
                            .graphicsLayer { alpha = if (awaitingInitialLayout) 0f else 1f },
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (displayText.isNotEmpty()) {
                            val shape = RoundedCornerShape(4.dp)
                            Box(Modifier.widthIn(min = minOf(24.dp, maxCardWidth), max = maxCardWidth)
                                .clip(shape)
                                .then(surface?.invoke() ?: Modifier.background(preeditBackgroundColor))
                                .testTag("hardware-preedit-card")
                                .onGloballyPositioned { reportPreeditBounds(it.boundsInWindow().toAndroidBounds()) }
                                .glassTextHalo(textSurface?.halo)) {
                                PreeditLabel(displayText, visuals.copy(preeditBackgroundColor = Color.Transparent),
                                    followTextTail = true)
                            }
                        }
                        if (showCandidates) {
                            val shape = RoundedCornerShape(HardwareCandidateCornerRadius)
                            val expandedMaxHeight = (maxCardHeight - 56.dp).coerceAtLeast(120.dp)
                            Box(Modifier.width(contentWidth).clip(shape)
                                .then(surface?.invoke() ?: Modifier.background(cardBackgroundColor))
                                .testTag("hardware-candidate-card")
                                .onGloballyPositioned { reportBounds(it.boundsInWindow().toAndroidBounds()) }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .glassTextHalo(textSurface?.halo)) {
                                // 第一行始终原位不动，展开时直接在第一行下方流式长出其余候选，真正做到同一窗口向下展开。
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().heightIn(min = rowMinHeight),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier.weight(1f).clipToBounds(),
                                            contentAlignment = Alignment.CenterStart,
                                        ) {
                                            val topRowHighlight = when {
                                                fallbackRawCandidate -> 0
                                                highlightIndex in rowCandidates.indices -> highlightIndex
                                                else -> -1
                                            }
                                            HardwareCandidateRow(
                                                rowCandidates, rowComments,
                                                topRowHighlight,
                                                if (fallbackRawCandidate) false else hasPrevPage,
                                                if (fallbackRawCandidate) false else rowHasNextPage,
                                                visuals,
                                                onCandidateSelect.takeUnless { fallbackRawCandidate },
                                                onPrevious.takeUnless { fallbackRawCandidate },
                                                onNext.takeUnless { fallbackRawCandidate },
                                                effectiveShowNumbers, commentsAreGlosses,
                                                onShown = null,
                                            )
                                        }
                                        if (showExpandButton) {
                                            KeyboardToolbarButton(
                                                onClick = {
                                                    val next = !expanded
                                                    expanded = next
                                                    reportExpanded(next && showCandidates && !fallbackRawCandidate)
                                                },
                                                background = Color.Transparent,
                                                modifier = Modifier.testTag(
                                                    if (expanded) "hardware-candidate-collapse" else "hardware-candidate-expand",
                                                ),
                                            ) {
                                                Icon(
                                                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                    contentDescription = if (expanded) "收起候选" else "展开候选",
                                                    tint = visuals.textColor,
                                                )
                                            }
                                        }
                                    }
                                    if (expanded && extraExpandedWords.isNotEmpty()) {
                                        HardwareCandidateGrid(
                                            candidates = extraExpandedWords,
                                            startIndex = rowCandidates.size,
                                            highlightIndex = highlightIndex,
                                            visuals = visuals,
                                            showNumberLabels = effectiveShowNumbers,
                                            maxHeight = expandedMaxHeight,
                                            onCandidateSelect = onCandidateSelect.takeUnless { fallbackRawCandidate },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (voiceActive) {
                    val pillShape = RoundedCornerShape(999.dp)
                    val voiceFinishing = voiceHasListened &&
                        voiceRecognitionState == com.kingzcheung.xime.speech.RecognitionState.PROCESSING
                    val voiceStarting = !voiceHasListened && showVoiceStarting
                    Row(
                        Modifier
                            .height(34.dp)
                            .widthIn(max = maxCardWidth)
                            .graphicsLayer { alpha = if (cursorAnchor != null && hostPositionInRoot == null) 0f else 1f }
                            .onGloballyPositioned { reportVoicePillBounds(it.boundsInWindow().toAndroidBounds()) }
                            .shadow(6.dp, pillShape, clip = false)
                            .clip(pillShape)
                            .then(surface?.invoke() ?: Modifier.background(cardBackgroundColor))
                            .border(1.dp, visuals.accentColor.copy(alpha = 0.45f), pillShape)
                            .clickable { onVoiceToggle?.invoke() }
                            .padding(horizontal = 12.dp)
                            .testTag("hardware-voice-status-pill"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HardwareVoiceLevelBars(
                            level = voiceLevel,
                            color = visuals.accentColor,
                            processing = voiceFinishing || voiceStarting || showModelLoading,
                        )
                        Text(
                            text = when {
                                voiceFinishing -> "正在识别..."
                                showModelLoading -> com.kingzcheung.xime.speech.VOICE_MODEL_LOADING_NOTICE
                                voiceStarting -> com.kingzcheung.xime.speech.VOICE_MODEL_LOADING_SHORT
                                else -> "正在聆听，点此结束"
                            },
                            color = visuals.textColor,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
        ) { measurables, layoutConstraints ->
            val childConstraints = layoutConstraints.copy(minWidth = 0, minHeight = 0)
            var idx = 0
            val cardPlaceable = if (hasContent) measurables[idx++].measure(childConstraints) else null
            val voicePlaceable = if (voiceActive) measurables[idx].measure(childConstraints) else null

            var cardX = 0
            var cardY = 0
            var hasCardRect = false
            if (cardPlaceable != null) {
                val measuredW = cardPlaceable.width
                val measuredH = cardPlaceable.height
                val placement = hardwareCandidatePosition(
                    layoutConstraints.maxWidth, layoutConstraints.maxHeight,
                    measuredW, measuredH,
                    steadyAnchor.takeIf { followsCaret }, origin.x, origin.y,
                    marginPx, gapPx,
                    caretLine = caretLine,
                )
                val preferred = if (dockBounds != null) {
                    HardwareCandidatePosition(
                        dockBounds.x.coerceIn(marginPx, maxOf(marginPx, layoutConstraints.maxWidth - measuredW - marginPx)),
                        (dockBounds.y - measuredH - marginPx).coerceAtLeast(marginPx),
                    )
                } else placement
                val nextMemory = if (
                    inputActive && !bottomDocked && !expanded && liveLine != null && measuredW > 0 && measuredH > 0
                ) {
                    steadyHardwarePlacement(
                        preferred = preferred,
                        previous = placementHolder[0],
                        line = liveLine,
                        viewWidth = layoutConstraints.maxWidth,
                        viewHeight = layoutConstraints.maxHeight,
                        cardWidth = measuredW,
                        cardHeight = measuredH,
                        marginPx = marginPx,
                        minGapPx = minGapPx,
                    )
                } else null
                placementHolder[0] = nextMemory
                val base = nextMemory?.position ?: preferred
                val maxX = (layoutConstraints.maxWidth - measuredW - marginPx).coerceAtLeast(marginPx)
                val maxY = (layoutConstraints.maxHeight - measuredH - marginPx).coerceAtLeast(marginPx)
                cardX = (base.x + userDragOffset.x.roundToInt()).coerceIn(minOf(marginPx, maxX), maxX)
                cardY = (base.y + userDragOffset.y.roundToInt()).coerceIn(minOf(marginPx, maxY), maxY)
                placedOrigin[0] = IntOffset(cardX, cardY)
                hasCardRect = measuredW > 0 && measuredH > 0
            }

            var pillX = 0
            var pillY = 0
            if (voicePlaceable != null) {
                val pw = voicePlaceable.width
                val ph = voicePlaceable.height
                val maxPillX = (layoutConstraints.maxWidth - pw - marginPx).coerceAtLeast(marginPx)
                val minPillX = minOf(marginPx, maxPillX)
                val maxPillY = (layoutConstraints.maxHeight - ph - marginPx).coerceAtLeast(marginPx)
                val minPillY = minOf(marginPx, maxPillY)
                val centeredX = ((layoutConstraints.maxWidth - pw) / 2).coerceIn(minPillX, maxPillX)
                if (hasCardRect && cardPlaceable != null) {
                    // 与候选框同时存在时直接叠在候选框正上方 8dp 处；顶部不够则翻到候选框下方。
                    pillX = if (cursorAnchor != null) {
                        (cardX + (cardPlaceable.width - pw) / 2).coerceIn(minPillX, maxPillX)
                    } else centeredX
                    val aboveCard = cardY - ph - gapPx
                    pillY = if (aboveCard >= marginPx) aboveCard
                    else (cardY + cardPlaceable.height + gapPx).coerceIn(minPillY, maxPillY)
                } else if (cursorAnchor != null && hostPositionInRoot != null) {
                    // 开启「跟随光标」且无候选浮窗时跟随光标定位；底部停靠候选栏存在时避免与其重叠。
                    val caretPlacement = hardwareCandidatePosition(
                        layoutConstraints.maxWidth, layoutConstraints.maxHeight,
                        pw, ph,
                        cursorAnchor, origin.x, origin.y,
                        marginPx, gapPx,
                        caretLine = caretLine,
                    )
                    pillX = caretPlacement.x.coerceIn(minPillX, maxPillX)
                    val rawY = caretPlacement.y.coerceIn(minPillY, maxPillY)
                    pillY = if (dockBounds != null && rawY + ph + gapPx > dockBounds.y) {
                        (dockBounds.y - ph - gapPx).coerceIn(minPillY, maxPillY)
                    } else rawY
                } else {
                    // 关闭「跟随光标」（或无有效光标）时居中显示在候选框/底栏上方。
                    pillX = centeredX
                    pillY = if (dockBounds != null) {
                        (dockBounds.y - ph - gapPx).coerceIn(minPillY, maxPillY)
                    } else {
                        (layoutConstraints.maxHeight - ph - marginPx).coerceIn(minPillY, maxPillY)
                    }
                }
            }

            layout(layoutConstraints.maxWidth, layoutConstraints.maxHeight) {
                cardPlaceable?.place(cardX, cardY)
                voicePlaceable?.place(pillX, pillY)
            }
        }
    }
}

/** 第一行下方的同窗口展开区：完全复用收起态的字号、基线、选中底框、5dp 圆角与紧凑内距。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HardwareCandidateGrid(
    candidates: List<String>,
    startIndex: Int,
    highlightIndex: Int,
    visuals: CandidateBarVisuals,
    showNumberLabels: Boolean,
    maxHeight: androidx.compose.ui.unit.Dp,
    onCandidateSelect: ((Int) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val protectedVisuals = visuals.withTextSurface(LocalFrostedTextSurface.current)
    val fontSize = rememberCandidateTextSize().sp
    val itemHeight = candidateItemHeight(fontSize)
    val highlightFill = candidateHighlightFill(protectedVisuals.accentColor, protectedVisuals.isDarkTheme)
    val typo = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current.activeTypography()
    FlowRow(
        modifier = modifier
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
            .padding(top = 2.dp, bottom = 4.dp)
            .testTag("hardware-candidate-grid"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        candidates.forEachIndexed { offset, word ->
            val index = startIndex + offset
            val selected = index == highlightIndex
            val weight = typo.candidateWeightOr(
                if (selected) androidx.compose.ui.text.font.FontWeight.Medium
                else androidx.compose.ui.text.font.FontWeight.Normal,
                selected,
            )
            val labelText = if (showNumberLabels && index < MAX_VISIBLE_CANDIDATES) {
                candidateNumberedText(word, index, true)
            } else word
            Box(
                modifier = Modifier
                    .heightIn(min = itemHeight)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (selected) highlightFill else Color.Transparent)
                    .clickable { onCandidateSelect?.invoke(index) }
                    .padding(horizontal = CANDIDATE_ITEM_PADDING, vertical = 2.dp)
                    .testTag("hardware-grid-candidate:$index"),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = labelText,
                    modifier = Modifier.candidateBaseline(fontSize),
                    color = if (selected) protectedVisuals.selectedTextColor else protectedVisuals.textColor,
                    fontSize = fontSize,
                    fontWeight = weight,
                    fontFamily = AppFonts.candidateFontFamily,
                    style = candidatePrimaryTextStyle(fontSize, AppFonts.candidateFontFamily, selected, weight)
                        .copy(shadow = protectedVisuals.textShadow)
                        .withInputTextLocale(),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun androidx.compose.ui.geometry.Rect.toAndroidBounds() = Rect(
    floor(left).toInt(), floor(top).toInt(), ceil(right).toInt(), ceil(bottom).toInt())

/** The exact same single-row renderer is used beside the caret and inside the dock. */
@Composable
internal fun hardwareCandidateRowHeight(): androidx.compose.ui.unit.Dp =
    (candidateItemHeight(SettingsPreferences.getCandidateTextSize(LocalContext.current).sp) + 8.dp)
        .coerceAtLeast(48.dp)

@Composable
internal fun HardwareCandidateRow(
    candidates: List<String>, comments: List<String>, highlightIndex: Int,
    hasPrevPage: Boolean, hasNextPage: Boolean, visuals: CandidateBarVisuals,
    onCandidateSelect: ((Int) -> Unit)?, onPrevious: (() -> Unit)?, onNext: (() -> Unit)?,
    showNumberLabels: Boolean = true,
    commentsAreGlosses: Boolean = false,
    /** 画了哪些候选、其中前几个完整显示（窄工具条放不下 10 个时翻页按它走）。 */
    onShown: ((List<String>, Int) -> Unit)? = null,
) {
    val protectedVisuals = visuals.withTextSurface(LocalFrostedTextSurface.current)
    val context = LocalContext.current
    val shownWords = candidates.take(MAX_VISIBLE_CANDIDATES)
    val reportShown by rememberUpdatedState(onShown)
    val widthSettled by rememberUpdatedState(LocalHardwareToolbarWidthSettled.current)
    Row(verticalAlignment = Alignment.CenterVertically) {
        FixedCandidateStrip(shownWords, comments = comments,
            visuals = protectedVisuals,
            // 只在这一行从第一个排起、且容器宽度动画已停稳时报（避免合并过渡期中间宽度污染步长）。
            callbacks = CandidateBarCallbacks(onCandidateSelect = { onCandidateSelect?.invoke(it) },
                onVisibleCandidatesChanged = { visible ->
                    if (widthSettled && visible.isNotEmpty()) reportShown?.invoke(shownWords, visible.size)
                }),
            fontSize = SettingsPreferences.getCandidateTextSize(context).sp,
            highlightIndex = highlightIndex, showNumberLabels = showNumberLabels, itemSpacing = 8.dp,
            commentsAreGlosses = commentsAreGlosses, glossEdgeCounts = true,
            modifier = Modifier.weight(1f).padding(vertical = 4.dp))
    }
}
