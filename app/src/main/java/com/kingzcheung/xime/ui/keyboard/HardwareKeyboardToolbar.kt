package com.kingzcheung.xime.ui.keyboard

import android.graphics.Rect
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.service.HardwareCursorAnchor
import com.kingzcheung.xime.speech.RecognitionState
import com.kingzcheung.xime.ui.i18n.Text
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal val LocalHardwareToolbarScale = androidx.compose.runtime.staticCompositionLocalOf { 1f }
/** 浮条宽度动画或拖动未停稳前为 false，禁止向分页步长上报过渡期窄宽度，避免合并/分离切换时候选被截短。 */
internal val LocalHardwareToolbarWidthSettled = androidx.compose.runtime.staticCompositionLocalOf { true }

private const val HARDWARE_SIDE_SNAP_PX = 2f

private enum class HardwareToolbarPopover { NONE, CLIPBOARD, EMOJI }

/** The full-screen host has no input handler: only this capsule (and any open in-host popover) enters the IME touchable region. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun HardwareKeyboardToolbar(
    onShowKeyboard: () -> Unit,
    onEmoji: () -> Unit,
    onClipboard: () -> Unit,
    /** 进入 CJ输入法 设置页；浮条上可保留该入口。 */
    onSettings: (() -> Unit)? = null,
    onSwitchLanguage: () -> Unit,
    backgroundColor: Color,
    contentColor: Color,
    onBoundsChanged: (Rect?) -> Unit,
    position: HardwareToolbarPosition,
    onPositionChange: (HardwareToolbarPosition) -> Unit,
    cursorAnchor: HardwareCursorAnchor? = null,
    editorBounds: HardwareCursorAnchor? = null,
    avoidEditor: Boolean = true,
    dockAtEdge: Boolean = true,
    languageActions: KeyboardInputActions = KeyboardInputActions(),
    surface: (@Composable () -> Modifier)? = null,
    bottomDocked: Boolean = false,
    bottomCandidateContent: (@Composable () -> Unit)? = null,
    /** 候选是正在打的字（不是上屏后的联想）：这时表情、剪贴板、语音收进「更多」，位置让给候选。 */
    composing: Boolean = false,
    /** 候选换了（又打了字）就收起「更多」和浮层，回到候选。 */
    candidatesRevision: Long = 0L,
    languageLabel: String = "中",
    frostedGlass: com.kingzcheung.xime.settings.FrostedGlassConfig = com.kingzcheung.xime.settings.FrostedGlassConfig(),
    selectedTextColor: Color = contentColor,
    accentColor: Color = contentColor,
    onVoice: (() -> Unit)? = null,
    voiceActive: Boolean = false,
    voiceAmplitudeProvider: () -> Float = { 0f },
    voiceRecognitionState: RecognitionState = RecognitionState.IDLE,
    /** 收起时要隐藏的按钮 id（keyboard/language/emoji/clipboard/voice/settings）；展开时一律全部显示。 */
    autoCollapse: Set<String> = emptySet(),
    /** 闲置 3 秒自动半透明。 */
    idleFade: Boolean = true,
    /** 整体缩放：80%–150%，100% 为默认舒适大小（34dp）。 */
    scale: Float = 1f,
    /** 每次切换输入框或关闭浮层时递增；用来重置闲置淡出与已打开的同窗口浮层。 */
    showToken: Int = 0,
    /** 点击输入框或移动光标时递增；仅唤醒闲置半透明，不打断已打开的浮层。 */
    wakeToken: Int = 0,
    /** 同窗口浮层复用完整剪贴板/常用语面板（由服务注入，含图片发送与标签记忆）。 */
    clipboardPopoverContent: (@Composable (onClose: () -> Unit) -> Unit)? = null,
    /** 同窗口浮层复用完整表情/颜文字面板（由服务注入，走精确上屏回调，不污染剪贴板）。 */
    emojiPopoverContent: (@Composable (onClose: () -> Unit) -> Unit)? = null,
    /** 同窗口浮层矩形边界回传，用于并入 onComputeInsets 的 touchableRegion（绝不抢宿主焦点）。 */
    onPopoverBoundsChanged: (Rect?) -> Unit = {},
    /** 词库加载等状态提示：显示在候选区位置，加载完成后传 null。 */
    statusText: String? = null,
    /** 实体键盘 Caps Lock 状态：开启时在语言键角上显示 ⇪。 */
    capsLock: Boolean = false,
    /** 「锁定浮窗位置」：不能拖动，按钮照常能点。 */
    positionLocked: Boolean = false,
    /** 有未读月报或新版本更新时在设置齿轮右上角显示红点。 */
    showSettingsBadge: Boolean = false,
) {
    val safeScale = scale.coerceIn(0.8f, 1.5f)
    val context = LocalContext.current
    val themeKey = com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current?.key ?: backgroundColor
    val shadowRadius = with(LocalDensity.current) { 1.dp.toPx() }
    val textSurface = remember(frostedGlass, backgroundColor, themeKey, shadowRadius, contentColor, selectedTextColor, accentColor) {
        if (frostedGlass.enabled) resolveFrostedTextSurface(backgroundColor, contentColor, selectedTextColor, accentColor, frostedGlass, themeKey, shadowRadius) else null
    }
    val protectedContentColor = textSurface?.text ?: contentColor
    val currentBoundsCallback by rememberUpdatedState(onBoundsChanged)
    val currentPopoverBoundsCallback by rememberUpdatedState(onPopoverBoundsChanged)
    val currentPositionCallback by rememberUpdatedState(onPositionChange)
    val currentPosition by rememberUpdatedState(position)
    DisposableEffect(Unit) {
        onDispose {
            currentBoundsCallback(null)
            currentPopoverBoundsCallback(null)
        }
    }

    var hostScreenOrigin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { hostScreenOrigin = it.positionOnScreen() },
        contentAlignment = AbsoluteAlignment.TopLeft) {
        val viewportWidth = maxWidth
        val viewportHeight = maxHeight
        val density = LocalDensity.current
        // Keep normal margins when possible; do not shrink a recovery key merely for margins.
        val usableWidth = if (maxWidth >= 104.dp) maxWidth - 16.dp else maxWidth
        val mode = hardwareToolbarMode(usableWidth.value)
        val vertical = hardwareToolbarIsVertical(maxWidth.value, maxHeight.value, position, dockAtEdge)
        val buttonSize = minOf(34.dp * safeScale, usableWidth)
        val essentialStacked = mode == HardwareToolbarMode.KEYBOARD_ONLY && usableWidth < buttonSize * 2
        val padding = if (mode == HardwareToolbarMode.KEYBOARD_ONLY && usableWidth < 104.dp) 0.dp else 2.dp * safeScale

        // 默认收起；展开后 3 秒无操作自动缩回。浮层打开期间暂停自动收起，避免浏览剪贴板/表情时突然收拢。
        var expanded by remember { mutableStateOf(false) }
        var activePopover by remember { mutableStateOf(HardwareToolbarPopover.NONE) }
        var interaction by remember { mutableStateOf(0) }
        LaunchedEffect(showToken) { activePopover = HardwareToolbarPopover.NONE }
        LaunchedEffect(composing, candidatesRevision) {
            if (composing) activePopover = HardwareToolbarPopover.NONE
        }
        LaunchedEffect(voiceActive) {
            if (voiceActive) activePopover = HardwareToolbarPopover.NONE
        }
        LaunchedEffect(expanded, interaction, activePopover) {
            if (expanded && activePopover == HardwareToolbarPopover.NONE) {
                kotlinx.coroutines.delay(3000)
                expanded = false
            }
        }
        val showCandidateStrip = hardwareToolbarCanShowCandidates(maxWidth.value, maxHeight.value, position, dockAtEdge) && bottomDocked
        val candidateRowHeight = hardwareCandidateRowHeight()
        val hasCandidates = bottomCandidateContent != null
        val compactStrip = showCandidateStrip &&
            ((composing && hasCandidates) || hardwareCandidateStripIsCompact(minOf(720.dp, usableWidth).value))
        val hasCollapsedButtons = "keyboard" in autoCollapse ||
            "language" in autoCollapse ||
            ("settings" in autoCollapse && onSettings != null) ||
            "emoji" in autoCollapse ||
            "clipboard" in autoCollapse ||
            ("voice" in autoCollapse && onVoice != null)
        // 所有可用按钮都已设为常显（且非窄底栏收拢态）时不再展示 ⋯ 展开键，避免空点展开与浪费槽位。
        val showExpandToggle = hasCollapsedButtons || compactStrip
        LaunchedEffect(showExpandToggle) {
            if (!showExpandToggle) expanded = false
        }
        val showKeyboardButton = expanded || "keyboard" !in autoCollapse
        val showLanguageButton = expanded || "language" !in autoCollapse
        val showSettingsButton = (expanded || "settings" !in autoCollapse) && onSettings != null
        val showEmojiButton = expanded || "emoji" !in autoCollapse
        val showClipboardButton = expanded || "clipboard" !in autoCollapse
        val showVoiceButton = (expanded || "voice" !in autoCollapse) && onVoice != null
        val optionalVisible = listOf(showEmojiButton, showClipboardButton, showVoiceButton).count { it }
        val mainCount = listOf(showKeyboardButton, showSettingsButton, showLanguageButton).count { it }
        val expandSlot = if (showExpandToggle) 1 else 0
        val topRowCount = if (mode == HardwareToolbarMode.COMPACT) mainCount + expandSlot else mainCount + optionalVisible + expandSlot
        val fullButtonCount = (mainCount + optionalVisible + expandSlot).coerceAtLeast(1)
        val horizontalWidth = when (mode) {
            HardwareToolbarMode.FULL -> padding * 2 + buttonSize * fullButtonCount
            HardwareToolbarMode.COMPACT -> maxOf(
                padding * 2 + buttonSize * topRowCount,
                padding * 2 + buttonSize * optionalVisible,
            )
            HardwareToolbarMode.KEYBOARD_ONLY -> if (essentialStacked) buttonSize else buttonSize * 2 + padding * 2
        }
        LaunchedEffect(compactStrip, hasCandidates, candidatesRevision, activePopover) {
            if (compactStrip && hasCandidates && activePopover == HardwareToolbarPopover.NONE) expanded = false
        }
        val targetWidth = if (showCandidateStrip) minOf(720.dp, usableWidth)
            else if (vertical) 38.dp * safeScale
            else minOf(horizontalWidth, maxWidth)
        val toolbarWidth by animateDpAsState(targetWidth, tween(220), label = "hardware-dock-width")
        val verticalLength = padding * 2 + buttonSize * fullButtonCount
        val expectedHeight = if (vertical) verticalLength
            else if (essentialStacked) buttonSize * 2 + padding * 2
            else if (showCandidateStrip) candidateRowHeight + padding * 2
            else buttonSize + padding * 2 + if (mode == HardwareToolbarMode.COMPACT && optionalVisible > 0) 36.dp * safeScale else 0.dp
        val renderedWidthPx = with(density) { toolbarWidth.roundToPx() }
        var measuredSize by remember(maxWidth, maxHeight, density) {
            mutableStateOf(with(density) { IntSize(toolbarWidth.roundToPx(), minOf(expectedHeight, maxHeight).roundToPx()) })
        }
        val geometry = with(density) {
            val reservedHeight = maxOf(measuredSize.height, expectedHeight.roundToPx()).coerceAtMost(maxHeight.roundToPx())
            hardwareToolbarGeometry(maxWidth.roundToPx(), maxHeight.roundToPx(), renderedWidthPx, reservedHeight, 8.dp.roundToPx())
        }
        val currentGeometry by rememberUpdatedState(geometry)
        var dragging by remember { mutableStateOf<HardwareToolbarOffset?>(null) }
        var idle by remember { mutableStateOf(false) }
        val popoverOpen = activePopover != HardwareToolbarPopover.NONE
        LaunchedEffect(interaction, dragging, showToken, wakeToken, idleFade, expanded, popoverOpen, voiceActive, hasCandidates) {
            idle = false
            if (idleFade && dragging == null && !expanded && !popoverOpen && !voiceActive && !hasCandidates) {
                kotlinx.coroutines.delay(3000)
                idle = true
            }
        }
        val fadeAlpha by animateFloatAsState(
            targetValue = if (idle && idleFade && dragging == null && !popoverOpen && !voiceActive && !hasCandidates) 0.45f else 1f,
            animationSpec = tween(300),
            label = "hardware-toolbar-fade",
        )
        // 复用悬浮语音键盘的单层呼吸音量光圈与启动防抖：
        // 启动录音前 30~120ms 引擎会短暂处于 PROCESSING，延迟 320ms 再显示“准备中...”，
        // 避免刚开麦时先闪一下“正在识别...”再跳回“正在聆听”。
        val voiceHaloAlpha by animateFloatAsState(
            targetValue = if (voiceActive) 1f else 0f,
            animationSpec = tween(160),
            label = "hardware-toolbar-mic-halo-alpha",
        )
        val voiceLevel by animateFloatAsState(
            targetValue = if (voiceActive && voiceRecognitionState == RecognitionState.LISTENING) {
                microphoneLevel(voiceAmplitudeProvider())
            } else 0f,
            animationSpec = tween(100),
            label = "hardware-toolbar-mic-level",
        )
        val shape = RoundedCornerShape(HardwareCandidateCornerRadius)
        val languageMenuActive = LocalSuppressCursorMove.current
        val touchSlop = LocalViewConfiguration.current.touchSlop
        val gap = with(density) { 12.dp.roundToPx() }
        val editor = editorBounds?.takeIf {
            (it.right - it.left) * (it.bottom - it.top) < constraints.maxWidth.toFloat() * constraints.maxHeight * 0.6f
        } ?: cursorAnchor?.let { HardwareCursorAnchor(it.left - gap * 3, it.top, it.right + gap * 3, it.bottom) }
        val exclusion = editor?.let { HardwareCandidateExclusion(
            (it.left - hostScreenOrigin.x).roundToInt(), (it.top - hostScreenOrigin.y).roundToInt(),
            (it.right - hostScreenOrigin.x).roundToInt(), (it.bottom - hostScreenOrigin.y).roundToInt()) }
        val resting = if (avoidEditor && !bottomDocked) avoidHardwareEditor(geometry, geometry.offset(position),
            renderedWidthPx, measuredSize.height, exclusion, gap) else geometry.offset(position)
        var settled by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { kotlinx.coroutines.delay(400); settled = true }
        val animatedOffset by animateOffsetAsState(
            targetValue = (dragging ?: resting).let { Offset(it.x, it.y) },
            animationSpec = if (dragging != null || !settled) snap() else tween(220),
            label = "hardware-dock-position",
        )
        val displayedOffset = dragging?.let { geometry.constrain(it.x, it.y) }
            ?: geometry.constrain(animatedOffset.x, animatedOffset.y)
        val currentResting by rememberUpdatedState(displayedOffset)
        HighRefreshWhile(dragging != null)
        val currentDock by rememberUpdatedState(dockAtEdge)
        val currentLocked by rememberUpdatedState(positionLocked)

        // 拖动中松手会停靠到哪：仅在即将切入新的停靠形态时画预览框。
        val dockPreview = dragging?.takeIf { dockAtEdge && !positionLocked }?.let { drag ->
            val target = geometry.positionAt(drag.x, drag.y, position, snapX = true, sideSnapPx = HARDWARE_SIDE_SNAP_PX)
            val targetBottom = target.isBottomDocked(true) && maxWidth >= 336.dp
            val targetVertical = hardwareToolbarIsVertical(maxWidth.value, maxHeight.value, target, true)
            val alreadySameDock = (targetBottom && bottomDocked) ||
                (targetVertical && vertical && target.xFraction == position.xFraction)
            if (alreadySameDock) return@let null
            with(density) {
                val margin = 8.dp.roundToPx()
                when {
                    targetBottom -> {
                        val w = minOf(720.dp, usableWidth).roundToPx()
                        val h = (candidateRowHeight + padding * 2).roundToPx()
                        val x = (constraints.maxWidth - w) / 2
                        val y = constraints.maxHeight - h - margin
                        IntOffset(x, y) to IntSize(w, h)
                    }
                    targetVertical -> {
                        val w = (38.dp * safeScale).roundToPx()
                        val h = verticalLength.roundToPx().coerceAtMost(constraints.maxHeight)
                        val x = if (target.xFraction == 0f) margin else constraints.maxWidth - w - margin
                        val travel = (constraints.maxHeight - h).coerceAtLeast(0)
                        val m = margin.coerceAtMost(travel / 2)
                        IntOffset(x, (m + (travel - 2 * m) * target.yFraction).roundToInt()) to IntSize(w, h)
                    }
                    else -> null
                }
            }
        }
        dockPreview?.let { (at, size) ->
            Box(Modifier.absoluteOffset { at }
                .size(with(density) { size.width.toDp() }, with(density) { size.height.toDp() })
                .clip(shape).background(accentColor.copy(alpha = 0.12f))
                .border(2.dp, accentColor.copy(alpha = 0.8f), shape)
                .testTag("hardware-toolbar-dock-preview"))
        }

        // 同窗口浮层（剪贴板/常用语、表情）不再用抢焦 Popup，直接画在宿主层并上报 touchableRegion。
        // 语音状态胶囊已迁至 HardwareKeyboardCandidateBar 与候选框同宿主定位（跟随光标/冲突上叠/居中）。
        LaunchedEffect(popoverOpen) {
            if (!popoverOpen) currentPopoverBoundsCallback(null)
        }
        val hasPopoverContent = when (activePopover) {
            HardwareToolbarPopover.CLIPBOARD -> clipboardPopoverContent != null
            HardwareToolbarPopover.EMOJI -> emojiPopoverContent != null
            HardwareToolbarPopover.NONE -> false
        }
        if (popoverOpen && hasPopoverContent && dragging == null) {
            val panelW = when (activePopover) {
                HardwareToolbarPopover.CLIPBOARD -> minOf(332.dp, (viewportWidth - 16.dp).coerceAtLeast(240.dp))
                HardwareToolbarPopover.EMOJI -> minOf(336.dp, (viewportWidth - 16.dp).coerceAtLeast(240.dp))
                HardwareToolbarPopover.NONE -> 0.dp
            }
            val panelMaxH = when (activePopover) {
                HardwareToolbarPopover.CLIPBOARD -> minOf(316.dp, (viewportHeight - 32.dp).coerceAtLeast(180.dp))
                HardwareToolbarPopover.EMOJI -> minOf(296.dp, (viewportHeight - 32.dp).coerceAtLeast(180.dp))
                HardwareToolbarPopover.NONE -> 0.dp
            }
            val panelWPx = with(density) { panelW.roundToPx() }
            val panelHPx = with(density) { panelMaxH.roundToPx() }
            val marginPx = with(density) { 8.dp.roundToPx() }
            val popGapPx = with(density) { 8.dp.roundToPx() }
            val toolbarLeft = displayedOffset.x.roundToInt()
            val toolbarTop = displayedOffset.y.roundToInt()
            val toolbarW = measuredSize.width.coerceAtLeast(renderedWidthPx)
            val toolbarH = measuredSize.height.coerceAtLeast(with(density) { expectedHeight.roundToPx() })
            val popX = if (vertical) {
                if (toolbarLeft + toolbarW / 2 < constraints.maxWidth / 2) {
                    (toolbarLeft + toolbarW + popGapPx).coerceIn(marginPx, (constraints.maxWidth - panelWPx - marginPx).coerceAtLeast(marginPx))
                } else {
                    (toolbarLeft - panelWPx - popGapPx).coerceIn(marginPx, (constraints.maxWidth - panelWPx - marginPx).coerceAtLeast(marginPx))
                }
            } else {
                (toolbarLeft + toolbarW / 2 - panelWPx / 2)
                    .coerceIn(marginPx, (constraints.maxWidth - panelWPx - marginPx).coerceAtLeast(marginPx))
            }
            val popY = if (vertical) {
                (toolbarTop + toolbarH / 2 - panelHPx / 2)
                    .coerceIn(marginPx, (constraints.maxHeight - panelHPx - marginPx).coerceAtLeast(marginPx))
            } else {
                val above = toolbarTop - panelHPx - popGapPx
                if (above >= marginPx) above
                else (toolbarTop + toolbarH + popGapPx).coerceIn(marginPx, (constraints.maxHeight - panelHPx - marginPx).coerceAtLeast(marginPx))
            }
            val popupShape = RoundedCornerShape(15.dp)
            val closePopover: () -> Unit = {
                interaction++
                activePopover = HardwareToolbarPopover.NONE
            }
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Ltr,
                LocalFrostedTextSurface provides textSurface,
            ) {
                Box(
                    Modifier
                        .absoluteOffset { IntOffset(popX, popY) }
                        .width(panelW)
                        .height(panelMaxH)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                interaction++
                            }
                        }
                        .onGloballyPositioned { coords ->
                            val b = coords.boundsInWindow()
                            currentPopoverBoundsCallback(Rect(floor(b.left).toInt(), floor(b.top).toInt(), ceil(b.right).toInt(), ceil(b.bottom).toInt()))
                        }
                        .shadow(8.dp, popupShape, clip = false)
                        .clip(popupShape)
                        .then(surface?.invoke() ?: Modifier.background(backgroundColor))
                        .border(1.dp, protectedContentColor.copy(alpha = 0.16f), popupShape)
                        .testTag(if (activePopover == HardwareToolbarPopover.CLIPBOARD) "hardware-clipboard-popup" else "hardware-emoji-popup"),
                ) {
                    when (activePopover) {
                        HardwareToolbarPopover.CLIPBOARD -> clipboardPopoverContent?.invoke(closePopover)
                        HardwareToolbarPopover.EMOJI -> emojiPopoverContent?.invoke(closePopover)
                        HardwareToolbarPopover.NONE -> Unit
                    }
                }
            }
        }

        var gestureOrigin by remember { mutableStateOf<HardwareToolbarOffset?>(null) }
        var lastLockedHintMs by remember { mutableStateOf(0L) }
        Box(Modifier.absoluteOffset {
            val origin = gestureOrigin ?: displayedOffset
            IntOffset(origin.x.roundToInt(), origin.y.roundToInt())
        }.width(toolbarWidth).height(maxOf(expectedHeight, with(density) { measuredSize.height.toDp() }).coerceAtMost(viewportHeight))
            .testTag("hardware-toolbar-drag")
            .semantics {
                contentDescription = "移动输入工具条"
                if (!positionLocked) customActions = listOf(
                    CustomAccessibilityAction("靠左") { currentPositionCallback(currentPosition.copy(xFraction = 0f, yFraction = 0.5f)); true },
                    CustomAccessibilityAction("居中") { currentPositionCallback(currentPosition.copy(xFraction = 0.5f)); true },
                    CustomAccessibilityAction("靠右") { currentPositionCallback(currentPosition.copy(xFraction = 1f, yFraction = 0.5f)); true },
                    CustomAccessibilityAction("停靠底部") { currentPositionCallback(HardwareToolbarPosition()); true },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    interaction++
                    if (currentLocked) {
                        var hinted = false
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                            if (!hinted && !languageMenuActive.value && (change.position - down.position).getDistance() > touchSlop * 2f) {
                                hinted = true
                                val now = android.os.SystemClock.uptimeMillis()
                                if (now - lastLockedHintMs > 2500L) {
                                    lastLockedHintMs = now
                                    android.widget.Toast.makeText(context, "浮窗位置已锁定，可在物理键盘设置中解锁", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                            if (!change.pressed) break
                        }
                        return@awaitEachGesture
                    }
                    val origin = currentResting
                    gestureOrigin = origin
                    var moved = false
                    try {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                            val distance = change.position - down.position
                            if (!languageMenuActive.value && !change.isConsumed && (moved || distance.getDistance() > touchSlop)) {
                                moved = true
                                activePopover = HardwareToolbarPopover.NONE
                                dragging = currentGeometry.constrain(origin.x + distance.x, origin.y + distance.y)
                                change.consume()
                            }
                            if (!change.pressed) {
                                if (moved) currentPositionCallback(currentGeometry.positionAt(
                                    origin.x + distance.x, origin.y + distance.y, currentPosition,
                                    snapX = currentDock, sideSnapPx = HARDWARE_SIDE_SNAP_PX))
                                break
                            }
                        }
                    } finally { dragging = null; gestureOrigin = null }
                }
            }) {
            val toolbarWidthSettled = dragging == null && kotlin.math.abs(toolbarWidth.value - targetWidth.value) < 1f
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Ltr,
                LocalFrostedTextSurface provides textSurface,
                LocalHardwareToolbarScale provides safeScale,
                LocalHardwareToolbarWidthSettled provides toolbarWidthSettled,
            ) {
                Column(
                    Modifier.absoluteOffset {
                        val origin = gestureOrigin ?: displayedOffset
                        val offset = displayedOffset
                        IntOffset((offset.x - origin.x).roundToInt(), (offset.y - origin.y).roundToInt())
                    }
                        .width(toolbarWidth).heightIn(max = viewportHeight)
                        .onSizeChanged { measuredSize = it }
                        .alpha(fadeAlpha)
                        .then(if (showCandidateStrip) Modifier else Modifier.animateContentSize(tween(220)))
                        .onGloballyPositioned { coordinates ->
                            val bounds = coordinates.boundsInWindow()
                            currentBoundsCallback(Rect(floor(bounds.left).toInt(), floor(bounds.top).toInt(), ceil(bounds.right).toInt(), ceil(bounds.bottom).toInt()))
                        }
                        .clip(shape).then(surface?.invoke() ?: Modifier.background(backgroundColor))
                        .testTag("hardware-keyboard-toolbar").padding(padding)
                        .glassTextHalo(textSurface?.halo),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val optionalActions: @Composable () -> Unit = {
                        if (showEmojiButton) HardwareToolbarAction(
                            Icons.Default.EmojiEmotions, "表情", "hardware-toolbar-emoji", protectedContentColor,
                            active = activePopover == HardwareToolbarPopover.EMOJI,
                            onClick = {
                                interaction++
                                if (emojiPopoverContent != null) {
                                    activePopover = if (activePopover == HardwareToolbarPopover.EMOJI) HardwareToolbarPopover.NONE else HardwareToolbarPopover.EMOJI
                                } else onEmoji()
                            },
                        )
                        if (showClipboardButton) HardwareToolbarAction(
                            Icons.Default.ContentPaste, "剪贴板", "hardware-toolbar-clipboard", protectedContentColor,
                            active = activePopover == HardwareToolbarPopover.CLIPBOARD,
                            onClick = {
                                interaction++
                                if (clipboardPopoverContent != null) {
                                    activePopover = if (activePopover == HardwareToolbarPopover.CLIPBOARD) HardwareToolbarPopover.NONE else HardwareToolbarPopover.CLIPBOARD
                                } else onClipboard()
                            },
                        )
                        if (showVoiceButton) {
                            val voice = onVoice
                            if (voice != null) {
                                HardwareToolbarAction(
                                    Icons.Default.Mic,
                                    "语音输入",
                                    "hardware-toolbar-voice",
                                    if (voiceActive) accentColor else protectedContentColor,
                                    active = voiceActive,
                                    showActiveCircle = false,
                                    haloModifier = Modifier.drawBehind {
                                        if (voiceHaloAlpha > 0.01f) {
                                            val haloRadius = (8.dp.toPx() + 6.5.dp.toPx() * voiceLevel) * safeScale
                                            drawCircle(
                                                color = accentColor.copy(alpha = ((0.18f + 0.34f * voiceLevel) * voiceHaloAlpha).coerceIn(0f, 1f)),
                                                radius = haloRadius,
                                            )
                                        }
                                    },
                                    onClick = { interaction++; activePopover = HardwareToolbarPopover.NONE; voice() },
                                )
                            }
                        }
                    }
                    val settingsAction: @Composable () -> Unit = {
                        if (showSettingsButton) {
                            val settings = onSettings
                            if (settings != null) {
                                HardwareToolbarAction(
                                    icon = Icons.Default.Settings,
                                    description = if (showSettingsBadge) "设置（有新动态）" else "设置",
                                    tag = "hardware-toolbar-settings",
                                    contentColor = protectedContentColor,
                                    showBadgeDot = showSettingsBadge,
                                    onClick = { interaction++; activePopover = HardwareToolbarPopover.NONE; expanded = false; settings() },
                                )
                            }
                        }
                    }
                    val expandToggle: @Composable () -> Unit = {
                        if (showExpandToggle) {
                            HardwareToolbarAction(
                                if (expanded) Icons.Default.Close else Icons.Default.MoreHoriz,
                                if (expanded) "收起更多" else "更多",
                                "hardware-toolbar-expand", protectedContentColor, size = buttonSize,
                                iconSize = if (expanded) 15.dp * safeScale else null,
                                active = expanded, onClick = { interaction++; expanded = !expanded })
                        }
                    }
                    val actions: @Composable () -> Unit = {
                        if (showKeyboardButton) HardwareToolbarAction(Icons.Default.Keyboard, "展开屏幕键盘", "hardware-toolbar-keyboard", protectedContentColor, buttonSize,
                            onClick = { interaction++; activePopover = HardwareToolbarPopover.NONE; onShowKeyboard() })
                        settingsAction()
                        if (mode == HardwareToolbarMode.FULL && optionalVisible > 0) optionalActions()
                        if (showLanguageButton) HardwareToolbarLanguageKey(protectedContentColor, languageActions, languageLabel,
                            { interaction++; onSwitchLanguage() }, buttonSize, capsLock, accentColor)
                        // 「更多」固定在最下面/最右侧，展开后仍留在原位。
                        expandToggle()
                    }
                    if (showCandidateStrip) {
                        Row(Modifier.width((toolbarWidth - padding * 2).coerceAtLeast(0.dp)).height(candidateRowHeight),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (compactStrip && expanded && optionalVisible > 0) Row(Modifier.weight(1f).testTag("hardware-toolbar-more-actions"),
                                horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                                optionalActions()
                            } else Box(Modifier.weight(1f).testTag("hardware-docked-candidates")) {
                                if (statusText != null) HardwareToolbarStatus(statusText, protectedContentColor)
                                else if (bottomDocked) bottomCandidateContent?.invoke()
                            }
                            if (showKeyboardButton) HardwareToolbarAction(Icons.Default.Keyboard, "展开屏幕键盘", "hardware-toolbar-keyboard", protectedContentColor,
                                onClick = { interaction++; activePopover = HardwareToolbarPopover.NONE; onShowKeyboard() })
                            settingsAction()
                            if (!compactStrip && optionalVisible > 0) optionalActions()
                            if (showLanguageButton) HardwareToolbarLanguageKey(protectedContentColor, languageActions, languageLabel,
                                { interaction++; onSwitchLanguage() }, capsLock = capsLock, capsColor = accentColor)
                            expandToggle()
                        }
                    } else if (vertical || essentialStacked) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) { actions() }
                    } else {
                        Row(Modifier.width((toolbarWidth - padding * 2).coerceAtLeast(0.dp)),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            if (statusText != null) Box(Modifier.weight(1f)) { HardwareToolbarStatus(statusText, protectedContentColor) }
                            actions()
                        }
                    }
                    if (!showCandidateStrip && !vertical && mode == HardwareToolbarMode.COMPACT && optionalVisible > 0) {
                        Row(
                            Modifier.width((toolbarWidth - padding * 2).coerceAtLeast(0.dp)).height(36.dp * safeScale),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            optionalActions()
                        }
                    }
                }
            }
        }
    }
}

/** 语音状态胶囊内的 3 根实时拾频音量条。 */
@Composable
internal fun HardwareVoiceLevelBars(level: Float, color: Color, processing: Boolean) {
    val factors = if (processing) listOf(0.45f, 0.75f, 0.45f) else listOf(
        (0.28f + level * 0.72f).coerceIn(0.25f, 1f),
        (0.42f + level * 0.58f).coerceIn(0.35f, 1f),
        (0.24f + level * 0.68f).coerceIn(0.22f, 1f),
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(16.dp),
    ) {
        factors.forEach { f ->
            val h by animateDpAsState((14f * f).dp, tween(90), label = "voice-bar")
            Box(Modifier.width(3.dp).height(h).clip(RoundedCornerShape(999.dp)).background(color))
        }
    }
}

/** Like Gboard's pill: a plain icon in a compact touch target; the circle shows only while pressed or on. */
@Composable
internal fun HardwareToolbarAction(
    icon: ImageVector,
    description: String,
    tag: String,
    contentColor: Color,
    size: Dp? = null,
    iconSize: Dp? = null,
    active: Boolean = false,
    showActiveCircle: Boolean = true,
    haloModifier: Modifier = Modifier,
    showBadgeDot: Boolean = false,
    onClick: () -> Unit,
) {
    val scale = LocalHardwareToolbarScale.current
    val actualSize = size ?: (34.dp * scale)
    val resolvedIconSize = iconSize ?: (19.dp * scale)
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(
        Modifier.size(actualSize).clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description; selected = active }.testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(minOf(26.dp * scale, actualSize)).then(haloModifier).clip(CircleShape)
            .background(contentColor.copy(alpha = if (active && showActiveCircle) .14f else if (pressed) .12f else 0f)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = contentColor, modifier = Modifier.size(minOf(resolvedIconSize, actualSize)))
        }
        if (showBadgeDot) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp * scale, end = 4.dp * scale)
                    .size(5.5.dp * scale)
                    .clip(CircleShape)
                    .background(CjBrandAlertRed),
            )
        }
    }
}

@Composable
internal fun HardwareToolbarLanguageKey(
    color: Color, actions: KeyboardInputActions, label: String, onClick: () -> Unit, size: Dp? = null,
    capsLock: Boolean = false, capsColor: Color = color,
) {
    val scale = LocalHardwareToolbarScale.current
    val actualSize = size ?: (34.dp * scale)
    val labelSize = (actualSize.value * 0.40f).sp
    CompositionLocalProvider(LocalKeyboardInputActions provides actions) {
        Box(Modifier.size(actualSize).semantics(mergeDescendants = true) {
            contentDescription = "当前语言：$label${if (capsLock) "，大写锁定已开启" else ""}，点按切换，长按选择语言"
        }.testTag("hardware-toolbar-language")) {
            LanguageKeyButton(
                onClick = onClick,
                backgroundColor = Color.Transparent,
                textColor = color,
                languageLabel = label,
                fontSize = labelSize,
                shadowEnabled = false,
                shadowShapeRadius = 24.dp,
                circularToolbarPress = true,
                circularPressDiameter = minOf(26.dp * scale, actualSize),
            )
            if (capsLock) androidx.compose.material3.Text("⇪", Modifier.align(Alignment.TopEnd)
                .padding(top = 2.dp, end = 2.dp).testTag("hardware-toolbar-caps"),
                color = capsColor, fontSize = (actualSize.value * 0.32f).sp, lineHeight = (actualSize.value * 0.32f).sp)
        }
    }
}

/** 词库加载中：在实体键盘浮条上说明为什么暂时只能打英文。 */
@Composable
private fun HardwareToolbarStatus(text: String, color: Color) {
    Row(Modifier.padding(horizontal = 8.dp).testTag("hardware-toolbar-status"), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.CircularProgressIndicator(Modifier.size(14.dp), color = color, strokeWidth = 2.dp)
        Text(text, Modifier.padding(start = 8.dp), color = color, fontSize = 13.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

/** 候选长条在此宽度以下（手机竖屏）把表情、剪贴板、语音收进「更多」。 */
internal fun hardwareCandidateStripIsCompact(stripWidthDp: Float): Boolean = stripWidthDp < 560f
