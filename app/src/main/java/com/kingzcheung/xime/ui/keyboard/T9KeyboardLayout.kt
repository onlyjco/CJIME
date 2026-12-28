package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.ui.theme.KeyShapes
import com.kingzcheung.xime.ui.theme.keyDividerColor
import com.kingzcheung.xime.ui.theme.keyDividerFrame
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.kingzcheung.xime.keyboard.GestureAction
import com.kingzcheung.xime.settings.DisplayMode
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.swipeHandlerFor
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.service.CandidateState
import com.kingzcheung.xime.service.usesT9CandidateNavigation
import com.kingzcheung.xime.service.highlightedT9Syllable
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.util.PermissionHelper
import com.kingzcheung.xime.util.SubcharHelper
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 拼音九键（T9）键盘布局。
 *
 * 布局说明：
 * - 左侧候选区：占用右侧第 1/4/7 三个数字键的垂直高度，显示当前音节候选拼音。
 * - 右侧主键区：
 *   第1行：分词(1) | ABC(2) | DEF(3) | 退格
 *   第2行：GHI(4) | JKL(5) | MNO(6) | 重输
 *   第3行：PQRS(7) | TUV(8) | WXYZ(9) | 0
 *   第4行：符 | 123 | 空格(显示方案名) | 中/En(地球图标) | 发送
 * - 按住左下角 !@# 当 Ctrl（同 26 键，用户 11-03）：1 关闭 2 刷新 3 重做 4 全选 5 剪切 6 查找 7 撤销 8 复制 9 粘贴，
 *   回车 = Ctrl+回车（发送）。数字键对应的字母见 [com.kingzcheung.xime.keyboard.CtrlShortcuts.t9Letter]。
 */
@Composable
fun T9KeyboardLayout(
    onKeyPress: (String) -> Unit,
    callbacks: KeyboardCallbacks,
    uiState: KeyboardUiState,
    t9Controller: T9InputController,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    specialKeyBackgroundColor: Color,
    bubbleBackgroundColor: Color = keyBackgroundColor,
    accentColor: Color = Color(0xFF1A73E8),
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
    candidateState: State<CandidateState> = remember { mutableStateOf(CandidateState()) },
    onGestureAction: ((GestureAction, String) -> Unit)? = null,
) {
    KeyboardKeySpacingScope(modifier, columns = NineGridFrame.UNIT_COLUMNS,
        policy = KeyVisualPolicy.T9, allowShrink = isFloatingMode, applyGutter = true,
        growthSpacing = keySpacingX?.value to keySpacingY?.value) { bodyModifier ->
    val controller = t9Controller
    val configuration = LocalConfiguration.current
    val isLandscape = !isFloatingMode && configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    val strokeBackspace by rememberUpdatedState(LocalStrokeFilterBackspace.current)
    fun handleDelete() {
        t9Delete(controller, callbacks, onKeyPress, strokeBackspace)
    }

    T9KeyboardSwipeOverlay(
        modifier = bodyModifier,
        keyboardBackgroundColor = keyboardBackgroundColor,
        keyCornerRadius = keyCornerRadius,
        keyTextColor = keyTextColor,
        isLandscape = isLandscape,
        isFloatingMode = isFloatingMode,
        onKeyPress = onKeyPress,
        callbacks = callbacks,
        uiState = uiState,
        controller = controller,
        keyBackgroundColor = keyBackgroundColor,
        specialKeyBackgroundColor = specialKeyBackgroundColor,
        bubbleBackgroundColor = bubbleBackgroundColor,
        accentColor = accentColor,
        shadowEnabled = shadowEnabled,
        shadowElevation = shadowElevation,
        shadowShapeRadius = shadowShapeRadius,
        onKeyPressDown = onKeyPressDown,
        onDelete = ::handleDelete,
        specialKeyTextColor = specialKeyTextColor,
        candidateState = candidateState,
        keySpacingX = keySpacingX,
        keySpacingY = keySpacingY,
        onGestureAction = onGestureAction,
    )
    }
}


/**
 * 九键统一删除逻辑（含句子/编码拦截、笔画筛选退格及后台队列删码）。
 * 分体九键时数字半边的删除键也走这里，打着拼音时删的是拼音。
 */
internal fun t9Delete(
    controller: T9InputController,
    callbacks: KeyboardCallbacks,
    onKeyPress: (String) -> Unit,
    strokeBackspace: (() -> Boolean)? = null,
) {
    if (callbacks.onPreeditKeyInput?.invoke("delete") == true) return
    if (strokeBackspace?.invoke() == true) return
    controller.onDeleted { result ->
        when (result) {
            T9InputController.DeleteResult.UNDO_COMMIT -> controller.clearRimeAndResend()
            T9InputController.DeleteResult.NOT_CONSUMED -> onKeyPress("delete")
            T9InputController.DeleteResult.DELETED, T9InputController.DeleteResult.UNDO_CHOICE -> Unit
        }
    }
}

// ─── 滑动气泡覆盖层（隔离 swipeState 作用域，避免全键盘重组） ────────

@Composable
private fun T9KeyboardSwipeOverlay(
    modifier: Modifier,
    keyboardBackgroundColor: Color,
    keyCornerRadius: Dp,
    keyTextColor: Color,
    isLandscape: Boolean,
    isFloatingMode: Boolean,
    onKeyPress: (String) -> Unit,
    callbacks: KeyboardCallbacks,
    uiState: KeyboardUiState,
    controller: T9InputController,
    keyBackgroundColor: Color,
    specialKeyBackgroundColor: Color,
    bubbleBackgroundColor: Color = keyBackgroundColor,
    accentColor: Color,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    shadowShapeRadius: Dp,
    onKeyPressDown: ((String) -> Unit)?,
    onDelete: () -> Unit,
    specialKeyTextColor: Color = Color.White,
    candidateState: State<CandidateState> = remember { mutableStateOf(CandidateState()) },
    keySpacingX: Dp? = null,
    keySpacingY: Dp? = null,
    onGestureAction: ((GestureAction, String) -> Unit)? = null,
) {
    val swipeBubble = rememberSwipeBubbleController()
    val keyboardBounds = remember { arrayOf(Rect.Zero) }
    var keyboardWidthPx by remember { mutableFloatStateOf(0f) }
    val liveKeyboardBounds = remember { LiveBounds() }
    val longPressMenuKeyboard: () -> Rect = remember(liveKeyboardBounds) { { liveKeyboardBounds.current(keyboardBounds[0], "keyboard") } }
    val dragSpace = LocalKeyDragSpace.current
    var dragArea by remember { mutableStateOf(Rect.Zero) }
    val input = LocalKeyboardInputPreferences.current
    val glide = input.t9GlideTyping &&
        InputGestureLocks.lockFor(input, InputGestureLock.Option.T9_GLIDE_TYPING, true) == null
    val glideKeys = remember(glide, controller, uiState.inputProfile) { if (glide) mutableMapOf<Char, Rect>() else null }
    val trail = remember(glideKeys, controller) { GlideTrail() }
    val glideScope = rememberCoroutineScope()
    val glideContext = LocalContext.current.applicationContext
    // 全拼、双拼九键按词表比对整条线（别的用户 11-03：路过的键都算进去，正确率低）；其他九键方案只取起点、拐弯和终点。
    val glideProfile = uiState.inputProfile
    val glideDoublePinyin = if (glideProfile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN)
        com.kingzcheung.xime.settings.DoublePinyinSchemes.find(uiState.currentSchemaId) else null
    val glideDictionary = glideProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE &&
        (glideProfile.scheme == com.kingzcheung.xime.settings.InputScheme.PINYIN || glideDoublePinyin != null)
    // 提前读入词表，第一次滑行少等一点。
    androidx.compose.runtime.LaunchedEffect(glide, glideDictionary) {
        if (glide && glideDictionary) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { com.kingzcheung.xime.glide.GlideLexicon.pinyin(glideContext) }
        }
    }

    fun processSwipeState(state: SwipeState, bounds: Rect) {
        // 按键和键盘都按这一刻的位置算，见 [LiveBounds]。
        val origin = liveKeyboardBounds.current(keyboardBounds[0], "keyboard")
        val newState = if (state.isSwipeDown && state.swipeText != null) {
            state.copy(charInfos = SubcharHelper.parseSwipeDownText(state.swipeText))
        } else {
            state
        }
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

    val isDarkTheme = keyTextColor == Color(0xFFE8EAED)
    // 按住 !@# 当 Ctrl：数字键和回车登记成目标，和 26 键同一套（用户 11-03）。九键没有 Shift，只有 Ctrl 用它。
    // 键区节点跨布局切换保留：换新的 ctrlTargets 不等布局回调就认得出拖到哪个键（见 KeyboardArea）。
    val ctrlArea = remember { KeyboardArea() }
    val ctrlTargets = remember(controller, uiState.inputProfile) { ShiftSlideTargets(area = ctrlArea) }


    // 键缝动效的光层（默认关，关着时是 null）。
    val gapLight = rememberKeyGapLight()
    // 按住 !@# 当 Ctrl、中英或语言切换：和 26 键一样从按的那个键扩开（用户 11-14）。
    KeyGapLightMode(gapLight, ctrlTargets.ctrlFaces, on = ctrlTargets.ctrlFaces)
    KeyGapLightMode(gapLight, uiState.isAsciiMode to uiState.inputProfile)
    KeyGapLightUncover(gapLight)

    val t9ScopedCustomStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
        .withGeometryScope(com.kingzcheung.xime.settings.KeyCustomStyleConfig.SCOPE_T9)
    CompositionLocalProvider(
        com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig provides t9ScopedCustomStyle,
        LocalKeyCornerRadius provides keyCornerRadius, LocalLongPressMenuKeyboard provides longPressMenuKeyboard,
        LocalT9GlideKeys provides glideKeys,
        LocalKeyGapLight provides gapLight) {
    Box(
        modifier = modifier
            // 键位与轨迹原点同用键盘卡片坐标：旋转的悬浮键盘滑行落在手指下的键（未旋转时与 boundsInRoot 相同）。
            .t9GlideTyping(glideKeys, trail, { dragArea.topLeft }, callbacks.inputAdmissionTicket) { xs, ys ->
                val keys = glideKeys?.mapValues { (_, rect) ->
                    com.kingzcheung.xime.keyboard.LetterKeyRect(rect.left, rect.top, rect.width, rect.height)
                } ?: return@t9GlideTyping
                if (keys.isEmpty()) return@t9GlideTyping
                // 输入框归属在抬手时确定；识别完成前换了输入框则作废（与 26 键滑行相同）。
                val inputContext = runCatching { callbacks.captureInputContext() }.getOrNull() ?: return@t9GlideTyping
                val dictionary = glideDictionary
                val doublePinyin = glideDoublePinyin
                // 这一笔之前组合里已有的数字，同一条线按它挑（他 11-23：先打 hua 再划 xing 永远出 zhong）。在主线程读。
                val before = runCatching { callbacks.t9GlideComposition() }.getOrNull().orEmpty()
                glideScope.launch {
                    // 很短又认不出：快打时手指一抖被当成了滑行，按点了起点那个键算，不吞这一下（用户 11-11）。
                    val glide = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        runCatching {
                            com.kingzcheung.xime.glide.GlideLexicon.t9Glide(glideContext, keys, xs, ys, dictionary, doublePinyin,
                                before = before)
                        }.getOrNull()
                    }
                    val digits = glide?.digits.orEmpty()
                        .ifEmpty { com.kingzcheung.xime.glide.shortGlideTapKey(keys, xs, ys)?.toString().orEmpty() }
                    if (digits.isEmpty()) return@launch
                    kotlinx.coroutines.withContext(inputContext) {
                        // 同一笔的其他词（#214）：先登记，打入后整个组合（前面已有的 + 这一笔）出现时候选栏在首选之后给出。
                        callbacks.onT9GlideAlternatives?.invoke(before + digits,
                            glide?.alternatives.orEmpty().takeIf { glide?.digits == digits }.orEmpty())
                        var typedIntoEngine = true
                        for (digit in digits) {
                            val key = digit.toString()
                            if (callbacks.onPreeditKeyInput?.invoke(key) == true) typedIntoEngine = false
                            else controller.onDigitPressed(key)
                        }
                        // 同一笔的其他读音进左栏（#582）；改的是编码中间时不给。
                        if (typedIntoEngine && glide != null && glide.digits == digits) {
                            controller.offerGlideLine(digits, glide.codes, doublePinyin)
                        }
                    }
                }
            }
            .onGloballyPositioned { coordinates ->
                keyboardBounds[0] = coordinates.boundsInRoot()
                val width = coordinates.size.width.toFloat()
                if (keyboardWidthPx != width) keyboardWidthPx = width
                liveKeyboardBounds.coordinates = coordinates
                dragArea = dragSpace.bounds(coordinates)
            }
            .padding(bottom = if (isFloatingMode || isLandscape) 0.dp else 0.dp)) {
        // 最先画 = 在所有键帽底下，只从键缝里露出来。
        KeyGapLightLayer(gapLight, Modifier.matchParentSize())
        KeyboardSwipeBubbleOverlay(swipeBubble, bubbleBackgroundColor, keyTextColor, specialKeyTextColor, keyboardWidthPx)
        if (isLandscape) {
            // 横屏：去除原左侧候选大面板（候选已在顶部候选栏展示），
            // 九键布局撑满键盘区域（与全键盘横屏同款 50dp 边距）
            CompositionLocalProvider(
                LocalShiftSlideTargets provides ctrlTargets,
                LocalKeyVisualPadding provides PaddingValues(
                    horizontal = keySpacingX ?: 2.dp,
                    vertical = keySpacingY ?: 2.dp,
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = KeyboardGridBottomMargin),
                ) {
                    T9KeyboardContent(
                        onKeyPress = onKeyPress,
                        callbacks = callbacks,
                        uiState = uiState,
                        controller = controller,
                        keyBackgroundColor = keyBackgroundColor,
                        keyTextColor = keyTextColor,
                        specialKeyBackgroundColor = specialKeyBackgroundColor,
                        accentColor = accentColor,
                        shadowEnabled = shadowEnabled,
                        shadowElevation = shadowElevation,
                        shadowShapeRadius = shadowShapeRadius,
                        onKeyPressDown = onKeyPressDown,
                        onSwipeStateChange = ::processSwipeState,
                        onDelete = onDelete,
                        compactMode = true,
                        candidateState = candidateState,
                        onGestureAction = onGestureAction,
                        dragArea = { dragArea },
                        ctrlTargets = ctrlTargets,
                    )
                }
            }
        } else {
            CompositionLocalProvider(
                LocalShiftSlideTargets provides ctrlTargets,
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
                    T9KeyboardContent(
                        onKeyPress = onKeyPress,
                        callbacks = callbacks,
                        uiState = uiState,
                        controller = controller,
                        keyBackgroundColor = keyBackgroundColor,
                        keyTextColor = keyTextColor,
                        specialKeyBackgroundColor = specialKeyBackgroundColor,
                        accentColor = accentColor,
                        shadowEnabled = shadowEnabled,
                        shadowElevation = shadowElevation,
                        shadowShapeRadius = shadowShapeRadius,
                        onKeyPressDown = onKeyPressDown,
                        onSwipeStateChange = ::processSwipeState,
                        onDelete = onDelete,
                        compactMode = false,
                        candidateState = candidateState,
                        onGestureAction = onGestureAction,
                        dragArea = { dragArea },
                        ctrlTargets = ctrlTargets,
                    )
                }
            }
        }
        CandidateDragLine(CandidateDropTargets.shared, { dragArea.topLeft },
            KeyboardThemes.getAccentColor(uiState.themeId, uiState.isDarkTheme), Modifier.matchParentSize())
        ShiftSlideLine(ctrlTargets, { dragArea.topLeft },
            KeyboardThemes.getAccentColor(uiState.themeId, uiState.isDarkTheme), Modifier.matchParentSize())
        if (glide) GlideTrailOverlay(trail, accentColor, Modifier.matchParentSize())
    }
    }
}

// ─── 九键键盘三列主体（竖屏整宽 / 横屏右栏复用） ──────────────────────

@SuppressLint("SuspiciousIndentation")
@Composable
private fun T9KeyboardContent(
    onKeyPress: (String) -> Unit,
    callbacks: KeyboardCallbacks,
    uiState: KeyboardUiState,
    controller: T9InputController,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    specialKeyBackgroundColor: Color,
    accentColor: Color,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    shadowShapeRadius: Dp,
    onKeyPressDown: ((String) -> Unit)?,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)?,
    onDelete: () -> Unit,
    compactMode: Boolean = false,
    candidateState: State<CandidateState> = remember { mutableStateOf(CandidateState()) },
    onGestureAction: ((GestureAction, String) -> Unit)? = null,
    /** 键盘区在根布局里的位置：0 键拖动超过它宽或高的一半（设置里可调）才算拖动选词。 */
    dragArea: () -> Rect = { Rect.Zero },
    /** 按住 !@# 当 Ctrl 的目标（数字键、回车）。 */
    ctrlTargets: ShiftSlideTargets,
) {
    val t9DigitFontSize = if (compactMode) 13.sp else 16.sp
    val specialKeyTextColor = com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current?.functionText
        ?: if (uiState.isDarkTheme) Color.White
        else KeyboardThemes.getSpecialKeyTextColor(uiState.themeId, false)

    // 数字键滑动手势（keyboard.t9.keys，热重载经 configVersion 感知）：
    // 上滑默认直接上屏数字（T9 模式 onKeyPress(数字) 会进拼音数字码组合，须走 onCommitText），
    // 下滑默认绑定快捷编辑动作。提示开关只控制提示显示；组件内上滑触发只看回调绑定，
    // 提示关闭/横屏紧凑时手势仍可用。上滑键面提示尊重 display: bubble（仅气泡不印键面）。
    val configVersion by KeysConfigHelper.configVersion.collectAsState()
    val swipeHints = rememberSwipeHintsEnabled()
    val hintsActive = !compactMode
    val commitDirect: (String) -> Unit =
        { text -> callbacks.onCommitText?.invoke(text) ?: onKeyPress(text) }
    // 按住 !@# 或 123 当 Ctrl：统一按各按键的 Ctrl 绑定表派发（支持九键 1-9、空格、回车、删除）。
    val t9InputPrefs = LocalKeyboardInputPreferences.current
    val t9InputActions = LocalKeyboardInputActions.current
    val onCtrlShortcut: ((Char) -> Unit)? = onGestureAction?.let { action ->
        { targetChar: Char ->
            val keyId = when {
                targetChar == com.kingzcheung.xime.keyboard.CtrlShortcuts.SPACE -> "space"
                targetChar == com.kingzcheung.xime.keyboard.CtrlShortcuts.ENTER -> "enter"
                targetChar == com.kingzcheung.xime.keyboard.CtrlShortcuts.BACKSPACE -> "delete"
                targetChar in '1'..'9' -> "t9_$targetChar"
                else -> targetChar.lowercaseChar().toString()
            }
            val binding = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveBinding(
                keyId, t9InputPrefs.ctrlBindings, t9InputPrefs.t9CtrlShortcuts
            )
            when {
                binding == com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE -> Unit
                binding == com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_TOGGLE_ASCII ->
                    action(GestureAction.TOGGLE_ASCII, "")
                binding.startsWith("ctrl:") ->
                    action(GestureAction.COMMAND, binding)
                else -> t9InputActions.onLetterSwipeAction?.invoke(binding)
            }
        }
    }

    val t9CustomKeyStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val t9HideCornerDisablesSwipe = t9InputPrefs.hideCornerDisablesSwipe
    fun configSwipesFor(id: String): T9KeySwipes {
        // 读一次版本号：手势配置热重载时本层重组。以前靠每次按键顺带重组才更新。
        if (configVersion < 0) return T9KeySwipes()
        val gesture = KeysConfigHelper.getT9KeyGesture(id) ?: return T9KeySwipes()
        val upHint = gesture.swipeUp?.let { it.label.ifEmpty { it.value } }
        val downHint = gesture.swipeDown?.let { it.label.ifEmpty { it.value } }
        val keyUpHints = t9CustomKeyStyle.resolveUpCornerVisible(id, swipeHints.up)
        val keyDownHints = t9CustomKeyStyle.resolveDownCornerVisible(id, swipeHints.down)
        // display 三态：key=仅键面提示（无气泡）、bubble=仅滑动气泡、both=键面+气泡。
        // 内置数字上滑默认 both：滑动显示预览，松手输入数字。
        // SwipeableKeyButton 键面提示取 swipeUpKeyLabel ?: swipeText（null 回退气泡文本），
        // bubble 模式传空串显式压制键面显示。手势回调独立于提示与 display。
        val swipeUpKeyLabel = when {
            !keyUpHints || !hintsActive -> ""
            gesture.swipeUp?.display == DisplayMode.BUBBLE -> ""
            else -> upHint
        }
        val disableHiddenUp = t9HideCornerDisablesSwipe && !keyUpHints
        val disableHiddenDown = t9HideCornerDisablesSwipe && !keyDownHints
        return T9KeySwipes(
            symbolInputText = if (disableHiddenUp) null else gesture.swipeUp?.let { symbolInputValue(it.value.ifEmpty { it.label }, it.action) },
            symbolInputDownText = if (disableHiddenDown) null else gesture.swipeDown?.let { symbolInputValue(it.value.ifEmpty { it.label }, it.action) },
            onSwipeUp = if (disableHiddenUp) null else swipeHandlerFor(gesture.swipeUp, commitDirect, onGestureAction),
            onSwipeDown = if (disableHiddenDown) null else swipeHandlerFor(gesture.swipeDown, commitDirect, onGestureAction),
            swipeUpText = if (keyUpHints &&
                gesture.swipeUp?.display != DisplayMode.KEY) upHint else null,
            swipeDownText = if (keyDownHints &&
                gesture.swipeDown?.display != DisplayMode.KEY) downHint else null,
            swipeUpKeyLabel = swipeUpKeyLabel,
            swipeDownKeyLabel = if (keyDownHints && hintsActive &&
                gesture.swipeDown?.display != DisplayMode.BUBBLE) downHint else null,
        )
    }

    // 设置 › 九键手势 里给数字键设的动作（#297），盖过 xime.yaml 里下方角标那一滑。
    val t9SwipeBindings = t9InputPrefs.t9Swipes
    val t9SwipeAction = t9InputActions.onLetterSwipeAction
    val swipesFor: (String) -> T9KeySwipes = { id ->
        val keyDownHints = t9CustomKeyStyle.resolveDownCornerVisible(id, swipeHints.down)
        configSwipesFor(id).withLowerAction(
            action = t9SwipeBindings["$id.lower"],
            showKeyLabel = keyDownHints && hintsActive,
            execute = t9SwipeAction,
            allowSwipe = !(t9HideCornerDisablesSwipe && !keyDownHints),
        )
    }

    // 九键字母跟「键帽字母大小写」走，和 26/14 键同一条规则（用户 11-05：选小写九键仍是 ABC）。只改显示。
    val upperLetters = letterLabelsUppercase(t9InputPrefs, uiState.isAsciiMode, uiState.inputProfile)
    val dragSpace = LocalKeyDragSpace.current
    val t9SymbolHidden = t9CustomKeyStyle.isKeyHidden("symbol")
    val t9NumberHidden = t9CustomKeyStyle.isKeyHidden("number")
    val t9NumberInLeftRail = t9SymbolHidden && !t9NumberHidden && !t9InputPrefs.nineGridExtendSideRailWhenSymbolHidden

    Row(
        modifier = Modifier
            .fillMaxSize()
            // 按住 !@# 拖出这块键区松手不发快捷键。
            .onGloballyPositioned { ctrlTargets.track(it, dragSpace) },
        horizontalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        T9LeftRailColumn(
            modifier = Modifier
                .fillMaxHeight()
                .weight(NineGridFrame.SIDE).testTag("t9-left-rail"),
            onKeyPress = onKeyPress,
            callbacks = callbacks,
            uiState = uiState,
            controller = controller,
            keyBackgroundColor = keyBackgroundColor,
            keyTextColor = keyTextColor,
            specialKeyBackgroundColor = specialKeyBackgroundColor,
            specialKeyTextColor = specialKeyTextColor,
            accentColor = accentColor,
            shadowEnabled = shadowEnabled,
            shadowElevation = shadowElevation,
            shadowShapeRadius = shadowShapeRadius,
            onKeyPressDown = onKeyPressDown,
            candidateState = candidateState,
            commitDirect = commitDirect,
            symbolHidden = t9SymbolHidden,
            numberInLeftRail = t9NumberInLeftRail,
            ctrlTargets = ctrlTargets,
            onCtrlShortcut = onCtrlShortcut,
        )
        T9DigitGridColumn(
            modifier = Modifier
                .fillMaxHeight()
                .weight(NineGridFrame.MAIN),
            onKeyPress = onKeyPress,
            callbacks = callbacks,
            uiState = uiState,
            controller = controller,
            keyBackgroundColor = keyBackgroundColor,
            keyTextColor = keyTextColor,
            specialKeyBackgroundColor = specialKeyBackgroundColor,
            specialKeyTextColor = specialKeyTextColor,
            shadowEnabled = shadowEnabled,
            shadowElevation = shadowElevation,
            shadowShapeRadius = shadowShapeRadius,
            onKeyPressDown = onKeyPressDown,
            onSwipeStateChange = onSwipeStateChange,
            swipesFor = swipesFor,
            upperLetters = upperLetters,
            commitDirect = commitDirect,
            digitFontSize = t9DigitFontSize,
            symbolHidden = t9SymbolHidden,
            numberHidden = t9NumberHidden,
            numberInLeftRail = t9NumberInLeftRail,
            ctrlTargets = ctrlTargets,
            onCtrlShortcut = onCtrlShortcut,
        )
        T9ActionRailColumn(
            modifier = Modifier
                .fillMaxHeight()
                .weight(NineGridFrame.ACTION).testTag("t9-right-rail"),
            onKeyPress = onKeyPress,
            callbacks = callbacks,
            uiState = uiState,
            controller = controller,
            keyBackgroundColor = keyBackgroundColor,
            keyTextColor = keyTextColor,
            specialKeyBackgroundColor = specialKeyBackgroundColor,
            specialKeyTextColor = specialKeyTextColor,
            shadowEnabled = shadowEnabled,
            shadowElevation = shadowElevation,
            shadowShapeRadius = shadowShapeRadius,
            onKeyPressDown = onKeyPressDown,
            onSwipeStateChange = onSwipeStateChange,
            onDelete = onDelete,
            compactMode = compactMode,
            candidateState = candidateState,
            onGestureAction = onGestureAction,
            dragArea = dragArea,
            ctrlTargets = ctrlTargets,
            swipesFor = swipesFor,
            commitDirect = commitDirect,
            hintsActive = hintsActive,
            swipeUpHintEnabled = swipeHints.up,
        )
    }
}

@Composable
private fun T9LeftRailColumn(
    modifier: Modifier,
    onKeyPress: (String) -> Unit,
    callbacks: KeyboardCallbacks,
    uiState: KeyboardUiState,
    controller: T9InputController,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    specialKeyBackgroundColor: Color,
    specialKeyTextColor: Color,
    accentColor: Color,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    shadowShapeRadius: Dp,
    onKeyPressDown: ((String) -> Unit)?,
    candidateState: State<CandidateState>,
    commitDirect: (String) -> Unit,
    symbolHidden: Boolean,
    numberInLeftRail: Boolean,
    ctrlTargets: ShiftSlideTargets,
    onCtrlShortcut: ((Char) -> Unit)?,
) {
    val density = LocalDensity.current
    val frostedGlass = LocalKeyboardInputPreferences.current.frostedGlass
    val railCustomStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val railCustomStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val railSkin = railCustomStyle.resolveSideRailSkin("side_t9", railCustomStyleDark, keyBackgroundColor, keyTextColor)
    val railSkinBg = railSkin?.first
    val railTextColor = railSkin?.second ?: keyTextColor
    val railSkinImageFile = railCustomStyle.resolveKeyImageFile("side_t9", railCustomStyleDark)
    val railSkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(railSkinImageFile)
    val railSkinImageAlpha = railCustomStyle.resolveKeyImageAlpha("side_t9", railCustomStyleDark)
    val railUnifiedOverlayImage = rememberUnifiedKeyOverlayImage(railCustomStyle, railCustomStyleDark, "side_t9")
    val railUnifiedOverlayAlpha = railCustomStyle.resolveUnifiedKeyOverlayAlpha()
    val railLayeredSingleKeyBg = railCustomStyle.resolveUnifiedLayeredSingleKeyBg("side_t9", railCustomStyleDark, keyBackgroundColor)
    val railCorner = if (KeyShapes.current.isSeamless) 0.dp else railCustomStyle.resolveCornerRadius("side_t9", LocalKeyCornerRadius.current)
    val effectiveRailShadowBase = railSkinBg ?: keyBackgroundColor
    val candidateShadowModifier = remember(shadowEnabled, shadowElevation, railCorner, KeyShapes.current, density, effectiveRailShadowBase, frostedGlass.enabled) {
        if (shadowEnabled && !frostedGlass.enabled && !KeyShapes.current.isSeamless && effectiveRailShadowBase.alpha > 0.01f) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(railCorner).toPx() }
            val color = crispShadowColor(effectiveRailShadowBase)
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

    // ── 第1列：左侧候选区（拼音候选项） ──
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        val railBorderless = railUnifiedOverlayImage == null && railSkinImage == null && railSkinBg != null && railSkinBg.alpha < 0.05f
        val showLeftNumber = numberInLeftRail && !LocalT9SplitHalf.current
        val hasBottomModeKey = !symbolHidden || showLeftNumber
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxHeight()
                .weight(if (hasBottomModeKey) NineGridFrame.SIDE_PANEL_ROWS else 1f)
                .padding(scaledKeyVisualPadding())
                // 键缝动效：左边这块面板不是键，按它不画；登记位置是为了线能绕着它走、半透明时光不从它底下透出来。
                .then(keyGapLightSource(GapLightKind.NONE))
                .then(if (railBorderless) Modifier else candidateShadowModifier)
                .clip(com.kingzcheung.xime.ui.theme.keyCapShape(railCorner))
                .background(railSkinBg ?: frostedKeyColor(keyBackgroundColor, keyTextColor, frostedGlass))
                .drawKeyCapSkinImage(
                    unifiedOverlayImage = railUnifiedOverlayImage,
                    unifiedOverlayAlpha = railUnifiedOverlayAlpha,
                    singleKeyImage = railSkinImage,
                    singleKeyAlpha = railSkinImageAlpha,
                    singleKeyBgOverlay = railLayeredSingleKeyBg,
                    singleKeyCrop = railCustomStyle.resolveKeyImageCrop("side_t9", railCustomStyleDark),
                )
                .then(if (!railBorderless && KeyShapes.current.hasDividerFrame) Modifier.keyDividerFrame(keyDividerColor(railTextColor)) else Modifier)
        ) {
            val showCandidates = controller.leftPanelState != T9InputController.LeftPanelState.IDLE
            // 左栏只关心高亮候选的第一个音节：只读这一项，候选换了但音节没变（多数按键）时左栏不跟着重组。
            val highlightedSyllable by remember(candidateState, uiState.inputProfile) {
                androidx.compose.runtime.derivedStateOf { candidateState.value.highlightedT9Syllable(uiState.inputProfile) }
            }
            val currentFirstOptions = controller.firstOptions
            // 空闲态符号列表来自 xime.yaml keyboard.t9.side_symbols（可自定义，>4 滚动）
            val configVersion by KeysConfigHelper.configVersion.collectAsState()
            val customSymbols = LocalKeyboardInputPreferences.current.symbolsFor(SideSymbolTarget.T9)
            val fullWidth = LocalKeyboardPunctuation.current?.full ?: true
            val t9SideSymbols = customSymbols
                ?: remember(configVersion, fullWidth) { SideSymbolTarget.T9.defaults(fullWidth) }
            val displayItems: List<String> = if (showCandidates) {
                // 相近读音不再加 ≈，改下划线和浅色（T9CandidateItem.approximate，用户 11-13）。
                currentFirstOptions.map { it.pinyin }
            } else {
                t9SideSymbols
            }
            // One four-slot scale for letters and syllables, independent of option count.
            val metrics = t9CandidateMetrics(maxWidth.value, maxHeight.value,
                LocalDensity.current.fontScale, rememberCandidateTextSize().toFloat(),
                keyContentScale(maxWidth.value, maxHeight.value / 4f))
            val sampleMeasurer = rememberTextMeasurer()
            val sampleWidth = remember(metrics.fontSizeSp, density.fontScale, AppFonts.candidateFontFamily) {
                sampleMeasurer.measure(
                    "shuang",
                    TextStyle(fontSize = metrics.fontSizeSp.sp, fontFamily = AppFonts.candidateFontFamily),
                    maxLines = 1,
                    softWrap = false,
                ).size.width.coerceAtLeast(1)
            }
            val availableTextWidth = with(density) { (maxWidth - 8.dp).toPx() }.coerceAtLeast(1f)
            val candidateFontSize = metrics.fontSizeSp * minOf(1f, availableTextWidth / sampleWidth)
            val pinyinFontSize = if (showCandidates) rememberUniformRailFontSize(
                displayItems, metrics.pinyinFontSizeSp.sp, maxWidth - 12.dp
            ) else metrics.pinyinFontSizeSp.sp
            // 超出四格时右缘显示滚动条；空闲的符号列末尾放「编辑」，点开这一栏的符号设置。
            val railState = androidx.compose.foundation.lazy.rememberLazyListState()
            // 符号列滑下去后开始打字，拼音列要从第一个起；读音换了（选完一段到下一段、又按了键）也回到第一个
            // （用户 11-19：拉到底选了第一段，第二段的拼音还停在下面）。已在顶部时跳过无意义的 scrollToItem(0)。
            androidx.compose.runtime.LaunchedEffect(showCandidates, displayItems) {
                if (railState.firstVisibleItemIndex != 0 || railState.firstVisibleItemScrollOffset != 0) {
                    railState.scrollToItem(0)
                }
            }
            val railRowHeightDp = t9SideRailRowHeightDp(
                panelHeightDp = maxHeight.value,
                showCandidates = showCandidates,
                itemCount = displayItems.size,
                baseRowHeightDp = metrics.rowHeightDp,
            )
            LazyColumn(
                state = railState,
                modifier = Modifier.fillMaxSize().testTag("t9-pinyin-options")
                    .railScrollIndicator(railState, railTextColor.copy(alpha = 0.35f)),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                itemsIndexed(displayItems) { index, item ->
                    val option = currentFirstOptions.getOrNull(index).takeIf { showCandidates }
                    // 「下一项」换了高亮时，左栏标出高亮候选的第一个音节（用户 10-27：和候选栏、编码一致）。
                    val explicitSelection = controller.leftPanelState == T9InputController.LeftPanelState.SELECTION &&
                        controller.isSelectedOptionInCurrentCandidates()
                    val isSelected = option != null && if (explicitSelection) controller.selectedOption == option
                        else option.pinyin == highlightedSyllable
                    T9CandidateItem(
                        text = item,
                        preserveWidth = !showCandidates && customSymbols != null,
                        onClick = {
                            if (option != null) {
                                callbacks.onDismissPreeditEditor?.invoke()
                                controller.onChoiceSelected(option)
                            } else if (customSymbols != null) {
                                (callbacks.onCommitExactText ?: callbacks.onCommitText ?: onKeyPress)(item)
                            } else commitDirect(item)
                        },
                        onPress = { onKeyPressDown?.invoke("side_t9") },
                        textColor = railTextColor,
                        backgroundColor = railSkinBg ?: keyBackgroundColor,
                        accentColor = accentColor,
                        // 读音整列共用同一个字号（按最宽标准音节缩放），超长异常项单独在本格缩宽，不拖垮整列。
                        fontSize = if (option != null) pinyinFontSize else candidateFontSize.sp,
                        isSelected = isSelected,
                        usePillHighlight = false,
                        approximate = option?.near == true,
                        fitWidth = option != null,
                        modifier = Modifier.fillMaxWidth().height(railRowHeightDp.dp)
                            .testTag("t9-pinyin-option:$index")
                    )
                }
                if (!showCandidates) item(key = "edit") {
                    SideRailEditItem(SideSymbolTarget.T9, railTextColor, railSkinBg ?: keyBackgroundColor,
                        iconSize = (candidateFontSize * 1.1f).dp, onPress = { onKeyPressDown?.invoke("side_t9") },
                        modifier = Modifier.fillMaxWidth().height(metrics.rowHeightDp.dp).testTag("t9-side-symbols-edit"))
                }
            }
        }

        if (!symbolHidden) {
            KeyboardModeKey(
                slot = 1, onKeyPress = onKeyPress,
                backgroundColor = specialKeyBackgroundColor, textColor = specialKeyTextColor,
                modifier = Modifier.fillMaxWidth().weight(1f), onKeyPressDown = onKeyPressDown,
                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                ctrlTargets = ctrlTargets, onCtrlShortcut = onCtrlShortcut,
            )
        } else if (showLeftNumber) {
            KeyboardModeKey(
                slot = 2, onKeyPress = onKeyPress,
                backgroundColor = specialKeyBackgroundColor, textColor = specialKeyTextColor,
                modifier = Modifier.fillMaxWidth().weight(1f), onKeyPressDown = onKeyPressDown,
                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                ctrlTargets = ctrlTargets, onCtrlShortcut = onCtrlShortcut,
                allowMergedCtrlDrag = true,
            )
        }
    }
}

@Composable
private fun T9DigitGridColumn(
    modifier: Modifier,
    onKeyPress: (String) -> Unit,
    callbacks: KeyboardCallbacks,
    uiState: KeyboardUiState,
    controller: T9InputController,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    specialKeyBackgroundColor: Color,
    specialKeyTextColor: Color,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    shadowShapeRadius: Dp,
    onKeyPressDown: ((String) -> Unit)?,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)?,
    swipesFor: (String) -> T9KeySwipes,
    upperLetters: Boolean,
    commitDirect: (String) -> Unit,
    digitFontSize: androidx.compose.ui.unit.TextUnit,
    symbolHidden: Boolean,
    numberHidden: Boolean,
    numberInLeftRail: Boolean,
    ctrlTargets: ShiftSlideTargets,
    onCtrlShortcut: ((Char) -> Unit)?,
) {
    val t9CustomKeyStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val showBottomNumber = !LocalT9SplitHalf.current && !numberHidden && !numberInLeftRail
    val t9LanguageHidden = t9CustomKeyStyle.isKeyHidden("language")

    // ── 第2列：数字键区 ──
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            NineKeyButton(
                swipes = swipesFor("1"),
                digit = "1", letters = "分词", flickDigitLongPress = true,
                ctrlShortcutLetter = '1',
                onSwipeStateChange = onSwipeStateChange,
                onClick = { if (callbacks.onPreeditKeyInput?.invoke("1") != true) controller.onDigitPressed("1") },
                backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                modifier = Modifier.weight(1f),
                onPress = { onKeyPressDown?.invoke("1") },
                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                fontSize = digitFontSize,
            )
            T9DigitKey(
                swipes = swipesFor("2"),
                digit = "2", letters = "ABC", longPressItems = listOf("A", "B", "C"), uppercaseLetters = upperLetters, onCommitDirect = commitDirect,
                onClick = { if (callbacks.onPreeditKeyInput?.invoke("2") != true) controller.onDigitPressed("2") },
                onLongPressSelect = { letter -> if (callbacks.onPreeditKeyInput?.invoke(letter) != true && !controller.onLetterFlicked(letter)) onKeyPress(letter) },
                onSwipeStateChange = onSwipeStateChange,
                backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                modifier = Modifier.weight(1f),
                onPress = { onKeyPressDown?.invoke("2") },
                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                fontSize = digitFontSize,
            )
            T9DigitKey(
                swipes = swipesFor("3"),
                digit = "3", letters = "DEF", longPressItems = listOf("D", "E", "F"), uppercaseLetters = upperLetters, onCommitDirect = commitDirect,
                onClick = { if (callbacks.onPreeditKeyInput?.invoke("3") != true) controller.onDigitPressed("3") },
                onLongPressSelect = { letter -> if (callbacks.onPreeditKeyInput?.invoke(letter) != true && !controller.onLetterFlicked(letter)) onKeyPress(letter) },
                onSwipeStateChange = onSwipeStateChange,
                backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                modifier = Modifier.weight(1f),
                onPress = { onKeyPressDown?.invoke("3") },
                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                fontSize = digitFontSize,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            T9DigitKey(
                swipes = swipesFor("4"),
                digit = "4", letters = "GHI", longPressItems = listOf("G", "H", "I"), uppercaseLetters = upperLetters, onCommitDirect = commitDirect,
                onClick = { if (callbacks.onPreeditKeyInput?.invoke("4") != true) controller.onDigitPressed("4") },
                onLongPressSelect = { letter -> if (callbacks.onPreeditKeyInput?.invoke(letter) != true && !controller.onLetterFlicked(letter)) onKeyPress(letter) },
                onSwipeStateChange = onSwipeStateChange,
                backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                modifier = Modifier.weight(1f),
                onPress = { onKeyPressDown?.invoke("4") },
                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                fontSize = digitFontSize,
            )
            T9DigitKey(
                swipes = swipesFor("5"),
                digit = "5", letters = "JKL", longPressItems = listOf("J", "K", "L"), uppercaseLetters = upperLetters, onCommitDirect = commitDirect,
                onClick = { if (callbacks.onPreeditKeyInput?.invoke("5") != true) controller.onDigitPressed("5") },
                onLongPressSelect = { letter -> if (callbacks.onPreeditKeyInput?.invoke(letter) != true && !controller.onLetterFlicked(letter)) onKeyPress(letter) },
                onSwipeStateChange = onSwipeStateChange,
                backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                modifier = Modifier.weight(1f),
                onPress = { onKeyPressDown?.invoke("5") },
                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                fontSize = digitFontSize,
            )
            T9DigitKey(
                swipes = swipesFor("6"),
                digit = "6", letters = "MNO", longPressItems = listOf("M", "N", "O"), uppercaseLetters = upperLetters, onCommitDirect = commitDirect,
                onClick = { if (callbacks.onPreeditKeyInput?.invoke("6") != true) controller.onDigitPressed("6") },
                onLongPressSelect = { letter -> if (callbacks.onPreeditKeyInput?.invoke(letter) != true && !controller.onLetterFlicked(letter)) onKeyPress(letter) },
                onSwipeStateChange = onSwipeStateChange,
                backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                modifier = Modifier.weight(1f),
                onPress = { onKeyPressDown?.invoke("6") },
                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                fontSize = digitFontSize,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            T9DigitKey(
                swipes = swipesFor("7"),
                digit = "7", letters = "PQRS", longPressItems = listOf("P", "Q", "R", "S"), uppercaseLetters = upperLetters, onCommitDirect = commitDirect,
                onClick = { if (callbacks.onPreeditKeyInput?.invoke("7") != true) controller.onDigitPressed("7") },
                onLongPressSelect = { letter -> if (callbacks.onPreeditKeyInput?.invoke(letter) != true && !controller.onLetterFlicked(letter)) onKeyPress(letter) },
                onSwipeStateChange = onSwipeStateChange,
                backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                modifier = Modifier.weight(1f),
                onPress = { onKeyPressDown?.invoke("7") },
                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                fontSize = digitFontSize,
            )
            T9DigitKey(
                swipes = swipesFor("8"),
                digit = "8", letters = "TUV", longPressItems = listOf("T", "U", "V"), uppercaseLetters = upperLetters, onCommitDirect = commitDirect,
                onClick = { if (callbacks.onPreeditKeyInput?.invoke("8") != true) controller.onDigitPressed("8") },
                onLongPressSelect = { letter -> if (callbacks.onPreeditKeyInput?.invoke(letter) != true && !controller.onLetterFlicked(letter)) onKeyPress(letter) },
                onSwipeStateChange = onSwipeStateChange,
                backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                modifier = Modifier.weight(1f),
                onPress = { onKeyPressDown?.invoke("8") },
                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                fontSize = digitFontSize,
            )
            T9DigitKey(
                swipes = swipesFor("9"),
                digit = "9", letters = "WXYZ", longPressItems = listOf("W", "X", "Y", "Z"), uppercaseLetters = upperLetters, onCommitDirect = commitDirect,
                onClick = { if (callbacks.onPreeditKeyInput?.invoke("9") != true) controller.onDigitPressed("9") },
                onLongPressSelect = { letter -> if (callbacks.onPreeditKeyInput?.invoke(letter) != true && !controller.onLetterFlicked(letter)) onKeyPress(letter) },
                onSwipeStateChange = onSwipeStateChange,
                backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                modifier = Modifier.weight(1f),
                onPress = { onKeyPressDown?.invoke("9") },
                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                fontSize = digitFontSize,
            )
        }
        Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val languageOnLeft = LocalKeyboardInputPreferences.current.languageKeyOnLeft
            val bottomW = resolveNineGridBottomRowWeights(
                showNumber = showBottomNumber,
                showLanguage = !t9LanguageHidden,
                numberScale = t9CustomKeyStyle.widthScaleFor("number"),
                languageScale = t9CustomKeyStyle.widthScaleFor("language"),
                spaceScale = t9CustomKeyStyle.widthScaleFor("space"),
            )
            @Composable
            fun T9LanguageKey() {
                if (!t9LanguageHidden) {
                    LanguageKeyButton(
                        icon = rememberVectorPainter(Icons.Default.Language),
                        onClick = { onKeyPress("ime_switch") },
                        backgroundColor = specialKeyBackgroundColor, iconColor = specialKeyTextColor,
                        modifier = Modifier.weight(bottomW.language),
                        onPress = { onKeyPressDown?.invoke("ime_switch") },
                        shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                    )
                }
            }
            if (showBottomNumber) {
                KeyboardModeKey(
                    slot = 2, onKeyPress = onKeyPress,
                    backgroundColor = specialKeyBackgroundColor, textColor = specialKeyTextColor,
                    modifier = Modifier.weight(bottomW.number), onKeyPressDown = onKeyPressDown,
                    shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
                    ctrlTargets = ctrlTargets, onCtrlShortcut = onCtrlShortcut,
                    allowMergedCtrlDrag = symbolHidden,
                )
            }
            if (languageOnLeft) T9LanguageKey()
            T9SpaceKey(
                schemaName = "拼音", isSttEnabled = uiState.isSttEnabled,
                voiceSticky = uiState.voiceSticky,
                onKeyPress = onKeyPress, onKeyPressDown = onKeyPressDown,
                onVoiceModeChange = callbacks.onVoiceModeChange,
                backgroundColor = keyBackgroundColor, textColor = keyTextColor,
                modifier = Modifier.weight(bottomW.space),
                shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
            )
            if (!languageOnLeft) T9LanguageKey()
        }
    }
}

@Composable
private fun T9ActionRailColumn(
    modifier: Modifier,
    onKeyPress: (String) -> Unit,
    callbacks: KeyboardCallbacks,
    uiState: KeyboardUiState,
    controller: T9InputController,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    specialKeyBackgroundColor: Color,
    specialKeyTextColor: Color,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    shadowShapeRadius: Dp,
    onKeyPressDown: ((String) -> Unit)?,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)?,
    onDelete: () -> Unit,
    compactMode: Boolean,
    candidateState: State<CandidateState>,
    onGestureAction: ((GestureAction, String) -> Unit)?,
    dragArea: () -> Rect,
    ctrlTargets: ShiftSlideTargets,
    swipesFor: (String) -> T9KeySwipes,
    commitDirect: (String) -> Unit,
    hintsActive: Boolean,
    swipeUpHintEnabled: Boolean,
) {
    val t9InputPrefs = LocalKeyboardInputPreferences.current
    val dragSpace = LocalKeyDragSpace.current

    // ── 第3列：功能键（退格 / 重输 / 确定） ──
    Column(modifier = modifier) {
        // 按住 !@# / 123 点删除或滑到删除键松手：统一走 delete 的 Ctrl 绑定；仅当绑定为按词删除且打字中时回退普通删编码。
        val deleteTargetId = remember { Any() }
        var deleteBounds by remember { mutableStateOf(Rect.Zero) }
        val deleteCtrlBinding = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveBinding("delete", t9InputPrefs.ctrlBindings)
        val deleteCtrlEnabled = deleteCtrlBinding != com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE
        val deleteCtrlLabel = if (ctrlTargets.ctrlFaces && deleteCtrlEnabled) {
            com.kingzcheung.xime.keyboard.CtrlShortcuts.faceLabel(deleteCtrlBinding)
        } else null
        androidx.compose.runtime.DisposableEffect(ctrlTargets) { onDispose { ctrlTargets.remove(deleteTargetId) } }
        androidx.compose.runtime.SideEffect {
            if (deleteCtrlEnabled && deleteBounds != Rect.Zero) {
                ctrlTargets.putBackspace(deleteTargetId, deleteBounds)
            } else {
                ctrlTargets.remove(deleteTargetId)
            }
        }
        val ctrlDelete: () -> Unit = {
            val composing = candidateState.value.let { it.isComposing || it.inputText.isNotEmpty() || it.preeditText.isNotEmpty() }
            val fallbackComposingDelete = composing && deleteCtrlBinding == com.kingzcheung.xime.keyboard.CtrlShortcuts.BACKSPACE_COMMAND
            if (fallbackComposingDelete || !deleteCtrlEnabled || !ctrlTargets.ctrlBackspace()) onDelete()
        }
        SwipeableIconKeyButton(
            icon = rememberVectorPainter(Icons.AutoMirrored.Filled.Backspace),
            onClick = ctrlDelete,
            onLongClick = ctrlDelete,
            backgroundColor = specialKeyBackgroundColor,
            iconColor = specialKeyTextColor,
            modifier = Modifier
                .weight(1f)
                .onGloballyPositioned {
                    deleteBounds = dragSpace.bounds(it)
                    if (deleteCtrlEnabled && deleteBounds != Rect.Zero) {
                        ctrlTargets.putBackspace(deleteTargetId, deleteBounds)
                    }
                }
                .testTag("t9-delete-key")
                .semantics { contentDescription = "删除" },
            swipeText = if (compactMode) null else "清空",
            onSwipe = { onKeyPress("clear_composition") },
            onPress = { onKeyPressDown?.invoke("delete") },
            followSymbolSwipeDirection = true,
            upFeedback = KeyFlickFeedback.DELETE,
            swipeUpLabel = "上滑清空",
            downFeedback = KeyFlickFeedback.UNDO,
            swipeDownLabel = "下滑撤回",
            onSwipeUp = { onKeyPress("clear_all") },
            onSwipeDown = { onKeyPress("undo_clear") },
            distanceDelete = true,
            onSwipeStateChange = { state, bounds ->
                onSwipeStateChange?.invoke(state, bounds)
            },
            shadowEnabled = shadowEnabled,
            shadowElevation = shadowElevation,
            shadowShapeRadius = shadowShapeRadius,
            ctrlFaceLabel = deleteCtrlLabel,
        )
        ResetKey(
            onClick = {
                controller.clearAll()
                // 重输 = 只清输入态（预编辑/候选/左栏），不动已上屏文本（对标主流输入法 2026-08-11）：
                //   - 输入态点重输 -> 清除输入态内容
                //   - 空闲态点重输 -> 无反应（clear_composition 无可清内容）
                onKeyPress("clear_composition")
            },
            onPress = { onKeyPressDown?.invoke("clear") },
            backgroundColor = specialKeyBackgroundColor,
            textColor = specialKeyTextColor,
            modifier = Modifier.weight(1f),
            shadowEnabled = shadowEnabled,
            shadowElevation = shadowElevation,
            shadowShapeRadius = shadowShapeRadius,
            compactMode = compactMode,
        )
        // 只在「0 键是不是下一项」变化时重组九键整块，每按一个数字只重组候选栏和左栏。
        val nextCandidate by remember(candidateState, uiState.inputProfile) {
            androidx.compose.runtime.derivedStateOf { candidateState.value.usesT9CandidateNavigation(uiState.inputProfile) }
        }
        // 合并大回车没有「下一项」功能，只有正在组码打字时才禁用滑出 0；输入框已有文字触发联想时仍可正常滑出 0。
        val t9Composing by remember(candidateState) {
            androidx.compose.runtime.derivedStateOf { candidateState.value.let { it.isComposing && it.inputText.isNotEmpty() } }
        }
        // 长按“下一项”= 按住 Shift：按住期间候选中英对调，松手就恢复（用户 10-30：松手不恢复就再也变不回去）；
        // 长按那次松手不切下一项。
        var glossHoldUsed by remember { mutableStateOf(false) }
        // 「九键去掉 0 键」开着时没有 0 键（用户 11-15，默认关）：下一项、长按换中英、拖到候选都没有，0 在大回车上滑。
        val mergeZero = t9InputPrefs.t9MergeZeroIntoEnter
        androidx.compose.runtime.LaunchedEffect(nextCandidate, mergeZero) {
            if (!nextCandidate || mergeZero) com.kingzcheung.xime.gloss.CandidateGlossary.t9NextHeld.value = false
        }
        // 读 revision 让词典加载完成后重组到这里。
        val glossHoldEnabled = nextCandidate && com.kingzcheung.xime.gloss.CandidateGlossary.revision
            .let { com.kingzcheung.xime.gloss.CandidateGlossary.isLoaded }
        if (!mergeZero) NineKeyButton(
            digit = "", letters = if (nextCandidate) "下一项" else "0",
            icon = if (nextCandidate) rememberVectorPainter(Icons.AutoMirrored.Filled.KeyboardArrowRight) else null,
            // 箭头只占图标框中间一小块，按退格等功能图标的视觉高度放大（用户 10-24：太小看不清）。
            iconSizeDp = T9NextCandidateIconDp,
            onClick = {
                if (glossHoldUsed) glossHoldUsed = false
                else if (nextCandidate) {
                    callbacks.onDismissPreeditEditor?.invoke()
                    callbacks.onNextCandidate(candidateState.value)
                } else commitDirect("0")
            },
            backgroundColor = keyBackgroundColor, textColor = keyTextColor,
            // 拖出超过键盘一半宽或高（设置里可调）才算拖动选词（画出拖线），拖到候选上松手等于按住 Shift 选它（有英文上屏英文）；
            // 没拖那么远仍是本键的左滑「上一项」等手势（用户 10-25）。拖动选词和 26 键 Shift 拖动一样不看释义词典：
            // 注释是拼音时照样选中文候选（用户 10-31：九键拖不动了）；只有长按对调中英要等词典。
            modifier = Modifier.weight(1f).testTag("t9-zero-key").dragToCandidate(nextCandidate, dragArea,
                fraction = t9InputPrefs.candidateDragPercent / 100f).t9NextShiftHold(glossHoldEnabled,
                onDown = { glossHoldUsed = false }, onHeld = { glossHoldUsed = true }),
            onSwipeLeft = if (nextCandidate) ({
                callbacks.onDismissPreeditEditor?.invoke()
                callbacks.onPreviousCandidate(candidateState.value)
            }) else null,
            onSwipeRight = if (nextCandidate) ({
                callbacks.onDismissPreeditEditor?.invoke()
                callbacks.onNextCandidate(candidateState.value)
            }) else null,
            onPress = { onKeyPressDown?.invoke("0") },
            onSwipeStateChange = onSwipeStateChange, swipes = swipesFor("0"),
            shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
            shadowShapeRadius = shadowShapeRadius,
        )
        // 按住 !@# 点回车、或从 !@# 拖到回车上松手：Ctrl+回车，发送（同 26 键，用户 11-03）。
        // 位置一定下来就登记（这一列布局后不一定重组，只靠重组会漏登记，拖到回车上没反应）；
        // 目标换了一份时重组再按记下的位置登记一次。id 每个回车键各一个。
        val enterTargetId = remember { Any() }
        var enterBounds by remember { mutableStateOf(Rect.Zero) }
        val t9EnterCtrlBinding = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveBinding("enter", t9InputPrefs.ctrlBindings)
        val t9EnterCtrlEnabled = t9EnterCtrlBinding != com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE
        val t9EnterCtrlLabel = com.kingzcheung.xime.keyboard.CtrlShortcuts.faceLabel(t9EnterCtrlBinding)
        androidx.compose.runtime.DisposableEffect(ctrlTargets) { onDispose { ctrlTargets.remove(enterTargetId) } }
        androidx.compose.runtime.SideEffect {
            if (enterBounds != Rect.Zero) {
                ctrlTargets.putEnter(enterTargetId, enterBounds, ctrlEnabled = t9EnterCtrlEnabled)
            }
        }
        val enterText = heldEnterText(uiState.enterKeyText, ctrlTargets.ctrlFaces && t9EnterCtrlEnabled, ctrlLabel = t9EnterCtrlLabel)
        val onEnter = { if (!(t9EnterCtrlEnabled && ctrlTargets.ctrlEnter())) onKeyPress("enter") }
        val enterModifier = Modifier.weight(if (mergeZero) 2f else 1f).testTag("t9-enter-key")
            .onGloballyPositioned {
                enterBounds = dragSpace.bounds(it)
                ctrlTargets.putEnter(enterTargetId, enterBounds, ctrlEnabled = t9EnterCtrlEnabled)
            }
        if (mergeZero) T9MergedEnterKey(
            text = enterText, onClick = onEnter,
            // 没在组码打字时往角标方向滑打 0，方向和 1~9 的数字一样；联想词不拦截 0。
            // 关了「上下滑输入符号」就不接（同其他数字角标），0 只在数字键盘里有。
            onZero = if (!t9Composing && t9InputPrefs.cornerSymbolInput) ({ commitDirect("0") }) else null,
            // 打不出 0 时回车上也不画 0（用户 11-16：功能关了还显示角标）。
            showZeroHint = hintsActive && swipeUpHintEnabled && t9InputPrefs.cornerSymbolInput,
            backgroundColor = specialKeyBackgroundColor, textColor = specialKeyTextColor,
            modifier = enterModifier,
            onPress = { onKeyPressDown?.invoke("enter") },
            onSwipeStateChange = onSwipeStateChange,
            shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
        ) else ActionKeyButton(
            text = enterText,
            onClick = onEnter,
            backgroundColor = specialKeyBackgroundColor,
            textColor = specialKeyTextColor,
            modifier = enterModifier,
            onPress = { onKeyPressDown?.invoke("enter") },
            shadowEnabled = shadowEnabled,
            shadowElevation = shadowElevation,
            shadowShapeRadius = shadowShapeRadius,
            // 「回车发送」时长按换行（#169），和 26 键同一条 Shift+回车。
            onLongClick = enterLongPressNewline(uiState.enterKeyText, onGestureAction?.let { action ->
                { if (!(t9EnterCtrlEnabled && ctrlTargets.ctrlEnter())) action(GestureAction.COMMAND, com.kingzcheung.xime.keyboard.CtrlShortcuts.SHIFT_ENTER_COMMAND) }
            }),
        )
    }
}

/**
 * 「九键去掉 0 键」时占两格高的回车（用户 11-15）：点一下照旧是回车（含 Ctrl+回车），颜色、图标同普通回车；
 * [onZero] 不为空时往角标方向滑一下打 0，键上角标处写一个小「0」。
 */
@Composable
internal fun T9MergedEnterKey(
    text: String,
    onClick: () -> Unit,
    onZero: (() -> Unit)?,
    showZeroHint: Boolean,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    onPress: (() -> Unit)? = null,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
) {
    val enter = LocalEnterKeyColors.current
    val inputPrefs = LocalKeyboardInputPreferences.current
    val letterSwipeExecutor = LocalKeyboardInputActions.current.onLetterSwipeAction
    val customTop = inputPrefs.enterSwipeTop
    val customBottom = inputPrefs.enterSwipeBottom
    val useCustomTop = customTop != EnterSwipeAction.NONE
    SwipeableIconKeyButton(
        icon = rememberVectorPainter(actionKeyIcon(text)),
        onClick = onClick,
        backgroundColor = enter?.background ?: backgroundColor,
        iconColor = enter?.foreground ?: textColor,
        modifier = modifier.semantics { contentDescription = text },
        swipeText = if (useCustomTop) customTop.keyCapHint else if (onZero != null && showZeroHint) "0" else null,
        swipeBottomText = customBottom.keyCapHint,
        swipeUpLabel = if (useCustomTop) customTop.keyCapHint?.let { "上滑$it" } else if (onZero != null) "0" else null,
        swipeDownLabel = customBottom.keyCapHint?.let { "下滑$it" },
        onSwipeUp = if (useCustomTop) {
            customTop.letterActionId?.let { id -> letterSwipeExecutor?.let { exec -> { exec(id) } } }
        } else {
            onZero
        },
        onSwipeDown = customBottom.letterActionId?.let { id -> letterSwipeExecutor?.let { exec -> { exec(id) } } },
        onPress = onPress,
        onSwipeStateChange = onSwipeStateChange,
        followSymbolSwipeDirection = true,
        repeatOnLongPress = false,
        actionDistanceDpOverride = if (useCustomTop || customBottom != EnterSwipeAction.NONE) {
            inputPrefs.symbolSwipeDp.coerceAtLeast(32f)
        } else {
            null
        },
        gapLight = GapLightKind.SWEEP,
        shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
        styleKeyIdOverride = "enter",
        hideHintWithFunctionKeys = useCustomTop,
    )
}

// ─── 九键数字键（可长按） ──────────────────────────────────────────────

/** 九键数字键的滑动配置：回调 + 提示文本（均受 keyboard.t9.keys 配置与提示开关控制）。 */
internal data class T9KeySwipes(
    val symbolInputText: String? = null,
    /** 下滑直接上屏的符号：「上下滑输入符号」关着时这一滑不输入、键上不画（用户 11-16）。 */
    val symbolInputDownText: String? = null,
    val onSwipeUp: (() -> Unit)? = null,
    val onSwipeDown: (() -> Unit)? = null,
    /** 上滑滑动气泡文本（display: key 时不传） */
    val swipeUpText: String? = null,
    /** 下滑滑动气泡文本（display: key 时不传） */
    val swipeDownText: String? = null,
    /** 上滑键面提示（空串 = 显式不印键面，bubble 模式用；null = 不显示） */
    val swipeUpKeyLabel: String? = null,
    val swipeDownKeyLabel: String? = null,
)

/**
 * 用户给这个数字键下方角标那一滑设的动作（#297）：换掉配置里的下方角标，键面写动作名，滑动执行动作。
 * 没设或没有执行入口时原样返回。
 */
internal fun T9KeySwipes.withLowerAction(
    action: String?,
    showKeyLabel: Boolean,
    execute: ((String) -> Unit)?,
): T9KeySwipes = withLowerAction(action, showKeyLabel, allowSwipe = true, execute = execute)

internal fun T9KeySwipes.withLowerAction(
    action: String?,
    showKeyLabel: Boolean,
    allowSwipe: Boolean,
    execute: ((String) -> Unit)?,
): T9KeySwipes {
    if (action == null || execute == null) return this
    val label = com.kingzcheung.xime.settings.LetterSwipeBindings.label(action) ?: return this
    return copy(
        symbolInputDownText = null,
        onSwipeDown = if (allowSwipe) ({ execute(action) }) else null,
        swipeDownText = if (allowSwipe) label else null,
        swipeDownKeyLabel = if (showKeyLabel) label else null,
    )
}

/**
 * 九键数字键，复用 [SwipeableKeyButton] 的长按弹出逻辑。
 * - 主体显示字母（ABC），右上角叠加数字浮标。
 * - 点按走 [onClick]，长按走 [onLongPressSelect]，上/下滑走 [onSwipeUp]/[onSwipeDown]。
 */
@Composable
internal fun T9DigitKey(
    digit: String,
    letters: String,
    longPressItems: List<String>,
    onClick: () -> Unit,
    onLongPressSelect: ((String) -> Unit)?,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)?,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    onPress: (() -> Unit)? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    fontSize: androidx.compose.ui.unit.TextUnit = 16.sp,
    swipes: T9KeySwipes = T9KeySwipes(),
    /** 键帽字母大写还是小写（[letterLabelsUppercase]）；长按、拂动送出的仍是 [longPressItems] 原值。 */
    uppercaseLetters: Boolean = true,
    /** 直接上屏（不进拼音）：长按弹出排里选数字、大写字母时用。 */
    onCommitDirect: ((String) -> Unit)? = null,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val shownItems = remember(longPressItems, uppercaseLetters) { t9LetterLabels(longPressItems, uppercaseLetters) }
    val itemValue = remember(longPressItems, shownItems) { { shown: String -> longPressItems.getOrNull(shownItems.indexOf(shown)) ?: shown } }
    val currentOnLongPressSelect by rememberUpdatedState(onLongPressSelect)
    // 长按弹出一排「J K L 5 j k l」（11-24 他给的参照图）：数字在中间、默认选中，松手上屏数字；
    // 大写直接上屏大写字母（同 26 键长按气泡）；小写只把这个字母加进拼音（编码条里是小写 k，出 k 开头的词）。
    val menuItems = remember(longPressItems, digit) { t9LongPressMenu(longPressItems, digit) }
    val lowerLetters = remember(longPressItems) { t9LongPressMenuLetters(longPressItems) }
    val currentOnCommitDirect by rememberUpdatedState(onCommitDirect)
    val pickMenuItem: (String) -> Unit = { shown ->
        val lowerIndex = lowerLetters.indexOf(shown)
        when {
            shown == digit -> currentOnCommitDirect?.invoke(digit)
            lowerIndex >= 0 -> currentOnLongPressSelect?.invoke(longPressItems[lowerIndex])
            else -> currentOnCommitDirect?.invoke(shown)
        }
    }
    val currentOnPress by rememberUpdatedState(onPress)
    val currentSwipes by rememberUpdatedState(swipes)
    val inputPreferences = LocalKeyboardInputPreferences.current
    // 九键拂动：左上右下依次为各字母，点按仍是九键输入，数字（原上滑动作）改为长按；受九键滑行/笔画筛选锁统一约束。
    val flick = inputPreferences.t9FlickLetters &&
        currentOnLongPressSelect != null &&
        InputGestureLocks.lockFor(inputPreferences, InputGestureLock.Option.T9_FLICK_LETTERS, true) == null
    val glideKeys = LocalT9GlideKeys.current
    val dragSpace = LocalKeyDragSpace.current

    SwipeableKeyButton(
        text = t9LetterLabel(letters, uppercaseLetters),
        onClick = { currentOnClick() },
        backgroundColor = backgroundColor,
        textColor = textColor,
        fontSize = fontSize,
        modifier = if (glideKeys == null) modifier else modifier.onGloballyPositioned {
            glideKeys[digit.single()] = dragSpace.bounds(it)
        },
        onPress = { currentOnPress?.invoke() },
        // 九键长按：拂动模式走拂动字母，滑行模式保留数字长按，普通九键跟随字母长按菜单设置（默认选中数字，松手即输入数字、左右滑选字母）。
        longPressItems = if (flick) shownItems else if (inputPreferences.letterLongPressMenu && glideKeys == null) menuItems else emptyList(),
        longPressDefaultIndex = if (flick || !inputPreferences.letterLongPressMenu || glideKeys != null) -1 else menuItems.indexOf(digit),
        onLongPressSelect = { item -> if (flick) currentOnLongPressSelect?.invoke(itemValue(item)) else pickMenuItem(item) },
        // Four-letter keys: P/S on the left/right, Q/R up/down (user layout, 2026-10-18); three letters go left/up/right.
        flickLetters = if (!flick) null else if (shownItems.size == 4)
            listOf(shownItems[0], shownItems[1], shownItems[3], shownItems[2]) else shownItems,
        onFlickLetter = { letter -> currentOnLongPressSelect?.invoke(itemValue(letter)) },
        onFlickLongPress = currentSwipes.onSwipeUp,
        flickThresholdDp = normalizeLetterSwipeDistance(inputPreferences.fourteenLetterSwipeDp),
        // 按下出按键浮标，和 26 键一样；方向盘出来时由按键自己把浮标收掉（用户 11-09）。
        onSwipeStateChange = onSwipeStateChange,
        badgeText = digit,
        swipeText = currentSwipes.swipeUpText,
        symbolInputText = currentSwipes.symbolInputText,
        symbolInputDownText = currentSwipes.symbolInputDownText,
        swipeDownText = currentSwipes.swipeDownText,
        swipeUpKeyLabel = currentSwipes.swipeUpKeyLabel,
        swipeDownKeyLabel = currentSwipes.swipeDownKeyLabel,
        onSwipe = currentSwipes.onSwipeUp?.let { handler -> { _: String -> handler() } },
        onSwipeDown = currentSwipes.onSwipeDown?.let { handler -> { _: String -> handler() } },
        shadowEnabled = shadowEnabled,
        shadowElevation = shadowElevation,
        shadowShapeRadius = shadowShapeRadius,
        ctrlShortcutLetter = digit.singleOrNull(),
        styleKeyIdOverride = digit.takeIf { it.isNotEmpty() },
    )
}

/** 九键键帽上的字母（ABC、PQRS…）按「键帽字母大小写」显示；"分词"等非字母原样。 */
internal fun t9LetterLabel(letters: String, uppercase: Boolean): String =
    if (letters.isEmpty() || !letters.all { it in 'a'..'z' || it in 'A'..'Z' }) letters
    else if (uppercase) letters.uppercase() else letters.lowercase()

internal fun t9LetterLabels(items: List<String>, uppercase: Boolean): List<String> = items.map { t9LetterLabel(it, uppercase) }

/** 九键长按气泡里的字母：一律小写，写的就是进拼音的那个字母；送出的仍是原值。 */
internal fun t9LongPressMenuLetters(items: List<String>): List<String> = t9LetterLabels(items, uppercase = false)

/** 九键长按弹出的一排：大写字母、数字、小写字母，如「J K L 5 j k l」（11-24 参照图）。 */
internal fun t9LongPressMenu(items: List<String>, digit: String): List<String> =
    t9LetterLabels(items, uppercase = true) + digit + t9LongPressMenuLetters(items)
// ─── 子组件 ───────────────────────────────────────────────────────────

@Composable
internal fun T9CandidateItem(
    text: String,
    onClick: () -> Unit,
    onPress: (() -> Unit)?,
    textColor: Color,
    backgroundColor: Color = Color.Transparent,
    accentColor: Color = Color(0xFF1A73E8),
    modifier: Modifier = Modifier,
    fontSize: androidx.compose.ui.unit.TextUnit = 13.sp,
    isSelected: Boolean = false,
    usePillHighlight: Boolean = true,
    preserveWidth: Boolean = false,
    /** 相近读音（模糊音、纠错）：下划线、颜色浅一些，不再在前面加 ≈（用户 11-13）。 */
    approximate: Boolean = false,
    /** 字太宽时缩到放得下（读音一律缩，保证完整显示）；符号列表不缩，照旧。 */
    fitWidth: Boolean = false,
) {
    var isPressed by remember { mutableStateOf(false) }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnPress by rememberUpdatedState(onPress)
    // 和字母键一样松手也给「按键抬起震动」（用户 11-23：九键抬起震动无效）。
    val currentOnRelease by rememberUpdatedState(keyReleaseOrShared(null, onPress != null))
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val railSkinBg = customStyle.resolveSideRailSkin("side_t9", customStyleDark, backgroundColor, textColor)?.first
    val railBorderless = railSkinBg != null && railSkinBg.alpha < 0.05f
    val showPressFill = isPressed || (isSelected && !usePillHighlight)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(if (showPressFill) {
                if (railBorderless) textColor.copy(alpha = 0.14f)
                else frostedKeyColor(
                    backgroundColor, textColor, LocalKeyboardInputPreferences.current.frostedGlass,
                    legacyStateColor = backgroundColor.copy(alpha = 0.7f), pressed = true,
                )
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
            },
        contentAlignment = Alignment.Center
    ) {
        val shown = if (preserveWidth) text else punctuationKeyLabel(text)
        val available = maxWidth - 6.dp
        val modifierWithMeaning = if (approximate) Modifier.semantics { contentDescription = "相近读音 $text" } else Modifier
        val isLockedStyle = isSelected && usePillHighlight
        val isDarkBg = isDarkKeyBackground(backgroundColor, textColor)
        val lockedFill = if (isLockedStyle) candidateHighlightFill(accentColor, isDarkBg) else Color.Transparent
        Box(
            modifier = if (isLockedStyle) Modifier.fillMaxSize().background(lockedFill) else Modifier,
            contentAlignment = Alignment.Center,
        ) {
            val labelColor = when {
                isSelected -> accentColor
                approximate -> approximateRailColor(textColor)
                else -> textColor
            }
            FittedRailText(shown, labelColor, fontSize,
                if (isSelected) FontWeight.Medium else FontWeight.Normal,
                approximate, if (fitWidth) available else null, modifierWithMeaning)
        }
    }
}

/** 相近读音的字色：同一字色淡一些，配下划线；选中时仍用强调色。 */
internal fun approximateRailColor(textColor: Color): Color = textColor.copy(alpha = textColor.alpha * 0.62f)

/**
 * 为整列音节/读音选择计算统一字号：以最宽常见 4 字母音节（如 "shao"）为上限测宽，
 * 避免 26 键窄左栏里因为列表混入 "shuang"/"zhuang" 等 5–6 字母音节把整列普通音节（如 shao/she/shi）
 * 一起压成极小字号；超宽的 5–6 字母音节由单格 [FittedRailText] 单独缩宽完整显示。
 */
@Composable
internal fun rememberUniformRailFontSize(
    items: List<String>,
    baseFontSize: androidx.compose.ui.unit.TextUnit,
    maxWidth: Dp,
): androidx.compose.ui.unit.TextUnit {
    if (items.isEmpty()) return baseFontSize
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val usable = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
    val style = TextStyle(fontSize = baseFontSize, fontFamily = AppFonts.candidateFontFamily, fontWeight = FontWeight.Medium)
    val effectiveWidest = remember(items, baseFontSize, density.fontScale, AppFonts.candidateFontFamily) {
        val cap = measurer.measure("shao", style = style, maxLines = 1, softWrap = false).size.width
        var widest = 0
        for (item in items) {
            val w = measurer.measure(item, style = style, maxLines = 1, softWrap = false).size.width
            if (w > widest) widest = w
            if (widest >= cap) {
                widest = cap
                break
            }
        }
        widest
    }
    val scale = minOf(1f, usable / effectiveWidest.coerceAtLeast(1)).coerceAtLeast(0.78f)
    return baseFontSize * scale
}

/**
 * 左栏一行字：给了 [maxWidth] 时按实际字体量宽，放不下就缩小字号直到整行放得下（长读音 zhuang 也完整显示，
 * 用户 11-13）；相近读音加下划线。
 */
@Composable
internal fun FittedRailText(
    text: String,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight,
    approximate: Boolean,
    maxWidth: Dp?,
    modifier: Modifier = Modifier,
) {
    val style = TextStyle(fontSize = fontSize, fontFamily = AppFonts.candidateFontFamily, fontWeight = fontWeight)
    val fitted = if (maxWidth == null) fontSize else {
        val measured = rememberTextMeasurer().measure(text, style = style, maxLines = 1, softWrap = false).size.width
        val usable = with(LocalDensity.current) { maxWidth.toPx() }.coerceAtLeast(1f)
        fontSize * minOf(1f, usable / measured.coerceAtLeast(1))
    }
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = fitted,
        lineHeight = fitted * 1.2f,
        fontWeight = fontWeight,
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        fontFamily = AppFonts.candidateFontFamily,
        textDecoration = if (approximate) androidx.compose.ui.text.style.TextDecoration.Underline else null,
    )
}

/** 0 键「下一项」箭头的基准尺寸。 */
internal const val T9NextCandidateIconDp = 32f

/** 数字 1 分词键，与 [T9DigitKey] 统一使用 [SwipeableKeyButton] 保持角标位置一致 */
@Composable
internal fun NineKeyButton(
    digit: String,
    letters: String,
    onClick: () -> Unit,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    onPress: (() -> Unit)? = null,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    fontSize: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    swipes: T9KeySwipes = T9KeySwipes(),
    icon: androidx.compose.ui.graphics.painter.Painter? = null,
    iconSizeDp: Float = KeyboardKeyMetrics.FunctionIconSize.value,
    onSwipeLeft: (() -> Unit)? = null,
    onSwipeRight: (() -> Unit)? = null,
    /** 九键拂动模式下与 2~9 一致：长按弹出本键数字，松手输入。 */
    flickDigitLongPress: Boolean = false,
    /** 按住 !@# 当 Ctrl 时这个键代表的字母（1 键 = W 关闭）。 */
    ctrlShortcutLetter: Char? = null,
) {
    val prefs = LocalKeyboardInputPreferences.current
    val flickActive = prefs.t9FlickLetters &&
        InputGestureLocks.lockFor(prefs, InputGestureLock.Option.T9_FLICK_LETTERS, true) == null
    val digitLongPress = swipes.onSwipeUp.takeIf {
        flickDigitLongPress && digit.isNotEmpty() && flickActive
    }
    SwipeableKeyButton(
        text = letters,
        longPressItems = digitLongPress?.let { listOf(digit) },
        onLongPressSelect = digitLongPress?.let { handler -> { _: String -> handler() } },
        longPressTimeoutMillis = digitLongPress?.let { prefs.symbolLongPressMs },
        icon = icon,
        iconSizeDp = iconSizeDp,
        onSwipeLeft = onSwipeLeft,
        swipeLeftText = if (onSwipeLeft != null) "上一项" else null,
        // 有箭头图标时左滑预览也是箭头（左箭头 = 上一项），不出汉字（用户 10-25）。
        swipeLeftIcon = if (onSwipeLeft != null && icon != null)
            rememberVectorPainter(Icons.AutoMirrored.Filled.KeyboardArrowLeft) else null,
        // 左滑上一项、右滑下一项成对（用户 10-25）。
        onSwipeRight = onSwipeRight,
        swipeRightText = if (onSwipeRight != null) "下一项" else null,
        swipeRightIcon = if (onSwipeRight != null && icon != null)
            rememberVectorPainter(Icons.AutoMirrored.Filled.KeyboardArrowRight) else null,
        onClick = onClick,
        backgroundColor = backgroundColor,
        textColor = textColor,
        modifier = modifier,
        onPress = onPress,
        onSwipeStateChange = onSwipeStateChange,
        badgeText = digit,
        swipeText = swipes.swipeUpText,
        symbolInputText = swipes.symbolInputText,
        symbolInputDownText = swipes.symbolInputDownText,
        swipeDownText = swipes.swipeDownText,
        swipeUpKeyLabel = swipes.swipeUpKeyLabel,
        swipeDownKeyLabel = swipes.swipeDownKeyLabel,
        onSwipe = swipes.onSwipeUp?.let { handler -> { _: String -> handler() } },
        onSwipeDown = swipes.onSwipeDown?.let { handler -> { _: String -> handler() } },
        shadowEnabled = shadowEnabled,
        shadowElevation = shadowElevation,
        shadowShapeRadius = shadowShapeRadius,
        fontSize = fontSize,
        ctrlShortcutLetter = ctrlShortcutLetter,
        styleKeyIdOverride = digit.takeIf { it.isNotEmpty() },
    )
}

/**
 * 重输键刷新图标相对退格图标的放大倍数：Material 刷新字形高 16/24，退格字形高 18/24，
 * 按 18/16 放大后两个图标字形一样高（用户 11-03：两个图标不一样大）。
 */
internal const val ResetIconGlyphScale = 18f / 16f

/**
 * 重输键（九键、笔画共用）—— 文本在上、图标在下，尺寸规则与旁边的退格键（[SwipeableIconKeyButton]）一致：
 * 同一基准、同一缩放、同样大小的提示字；「功能键不显示提示字」开着时和退格的「清空」一起藏（用户 11-03）。
 */
@Composable
internal fun ResetKey(
    onClick: () -> Unit,
    onPress: (() -> Unit)?,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    compactMode: Boolean = false,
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
    val customSkin = customStyle.resolveSkinColors("reset", customStyleDark, backgroundColor, textColor)
    val resetSkinImageFile = customStyle.resolveKeyImageFile("reset", customStyleDark)
    val resetSkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(resetSkinImageFile)
    val resetSkinImageAlpha = customStyle.resolveKeyImageAlpha("reset", customStyleDark)
    val resetUnifiedOverlayImage = rememberUnifiedKeyOverlayImage(customStyle, customStyleDark, "reset")
    val resetUnifiedOverlayAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val resetLayeredSingleKeyBg = customStyle.resolveUnifiedLayeredSingleKeyBg("reset", customStyleDark, backgroundColor)
    val effectiveResetBg = customSkin?.first ?: backgroundColor
    val effectiveResetText = customSkin?.second ?: textColor
    val resetCornerRadius = if (KeyShapes.current.isSeamless) 0.dp else customStyle.resolveCornerRadius("reset", LocalKeyCornerRadius.current)
    val shape = com.kingzcheung.xime.ui.theme.keyCapShape(resetCornerRadius)
    val resetPadding = customStyle.resolveVisualPadding("reset", scaledKeyVisualPadding())
    val shadowModifier = remember(shadowEnabled, shadowElevation, resetCornerRadius, KeyShapes.current, density, effectiveResetBg, frostedGlass.enabled) {
        if (shadowEnabled && !frostedGlass.enabled && !KeyShapes.current.isSeamless && effectiveResetBg.alpha > 0.01f) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(resetCornerRadius).toPx() }
            val color = crispShadowColor(effectiveResetBg)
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
    val resetBgFill = if (customSkin != null) {
        customSkinStateFill(effectiveResetBg, effectiveResetText, isPressed = isPressed, useAlphaFade = true)
    } else frostedKeyColor(
        backgroundColor, textColor, frostedGlass,
        legacyStateColor = if (isPressed) backgroundColor.copy(alpha = 0.7f) else backgroundColor,
        pressed = isPressed,
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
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
            }
            .padding(resetPadding)
            .keyGlow(Modifier.then(shadowModifier)
            .clip(shape)
            .background(resetBgFill)
            .drawKeyCapSkinImage(
                unifiedOverlayImage = resetUnifiedOverlayImage,
                unifiedOverlayAlpha = resetUnifiedOverlayAlpha,
                singleKeyImage = resetSkinImage,
                singleKeyAlpha = resetSkinImageAlpha,
                isPressed = isPressed,
                singleKeyBgOverlay = resetLayeredSingleKeyBg,
                singleKeyCrop = customStyle.resolveKeyImageCrop("reset", customStyleDark),
            ), applyMaterial = resetUnifiedOverlayImage != null || resetSkinImage != null || effectiveResetBg.alpha > 0.01f,
                gapLightPadding = resetPadding), contentAlignment = Alignment.Center
    ) {
        val contentScale = keyContentScale(maxWidth.value, maxHeight.value)
        val resetTypo = customStyle.activeTypography()
        // 与退格键同一套：提示字 10 号、图标基准 FunctionIconSize（紧凑模式也不另缩小）。
        val hintSize = 10f * adaptiveHintScale(contentScale) * (resetTypo.keySubTextScale ?: 1f)
        val backspaceIconSize = keyIconSizeDp(maxWidth.value, maxHeight.value)
        val hintOffset = KeyboardKeyMetrics.hintOffsetDp(maxHeight.value, hintSize, density.fontScale, contentScale)
        Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = "重输",
            tint = effectiveResetText,
            modifier = Modifier.size((backspaceIconSize * ResetIconGlyphScale).dp)
        )

        // 键太矮放不下时只留图标，文字不能压在图标上。字形与退格同高，按退格的图标框判断，两键同时藏或同时显示。
        if (!compactMode && !LocalKeyboardInputPreferences.current.hideFunctionKeyHints &&
            KeyboardKeyMetrics.hintClearsIcon(hintOffset, hintSize, density.fontScale, backspaceIconSize)) {
            val resetCornerOpacity = LocalKeyboardInputPreferences.current.cornerHintOpacity
            val resetSubColor = customStyle.paletteFor(customStyleDark).keySubTextArgb?.let {
                val c = Color(it)
                c.copy(alpha = (c.alpha * resetCornerOpacity).coerceIn(0f, 1f))
            }
            Text(
                text = "重输",
                color = resetSubColor ?: keyHintColor(effectiveResetText, frostedGlass, 0.5f, resetCornerOpacity),
                fontSize = hintSize.sp,
                lineHeight = (hintSize * 1.2f).sp,
                fontWeight = resetTypo.keySubWeightOr(FontWeight.Normal),
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.offset(y = -hintOffset.dp),
                fontFamily = AppFonts.keyLabelFontFamily
            )
        }
    }
}

/** T9 空格键 */
@Composable
private fun T9SpaceKey(
    schemaName: String,
    isSttEnabled: Boolean,
    voiceSticky: Boolean = false,
    onKeyPress: (String) -> Unit,
    onKeyPressDown: ((String) -> Unit)?,
    onVoiceModeChange: ((Boolean) -> Unit)?,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
) {

    SpaceKeyButton(onClick = { onKeyPress("space") }, backgroundColor = backgroundColor,
        textColor = textColor, schemaName = schemaName, modifier = modifier,
        onPress = { onKeyPressDown?.invoke("space") }, voiceSticky = voiceSticky,
        isSttEnabled = isSttEnabled, onVoiceModeChange = onVoiceModeChange,
        shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius)
}
