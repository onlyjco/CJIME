package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.service.originalRemainingStart
import com.kingzcheung.xime.service.shownCode
import com.kingzcheung.xime.service.hasActiveEnglishAutoCorrection
import com.kingzcheung.xime.service.isSingleCharacter
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Rect

import androidx.compose.ui.draw.drawWithContent
import com.kingzcheung.xime.util.InputLatencyTrace

import androidx.compose.ui.platform.testTag

import android.content.res.Configuration
import com.kingzcheung.xime.clipboard.ClipboardDraftSaveResult
import com.kingzcheung.xime.clipboard.submitClipboardDraft
import com.kingzcheung.xime.service.QuickSendFormEditTextHolder
import kotlinx.coroutines.launch
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import com.kingzcheung.xime.service.displaySelection
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kingzcheung.xime.handwriting.HandwritingCandidate
import com.kingzcheung.xime.handwriting.renderStrokes
import com.kingzcheung.xime.keyboard.textMainType
import com.kingzcheung.xime.keyboard.underlyingPage
import com.kingzcheung.xime.keyboard.KeyboardPage
import com.kingzcheung.xime.keyboard.MainType
import com.kingzcheung.xime.keyboard.OverlayRoute
import com.kingzcheung.xime.keyboard.PanelType
import com.kingzcheung.xime.rime.RimeProcessResult
import com.kingzcheung.xime.keyboard.ToolbarAction
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.keyboard.ToolbarButtonItem
import com.kingzcheung.xime.keyboard.QuickActionLayout
import com.kingzcheung.xime.keyboard.resolveToolbarButtonItem
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.service.CandidateState
import com.kingzcheung.xime.service.highlightedCandidateIndex
import com.kingzcheung.xime.service.shownPreedit
import com.kingzcheung.xime.service.focusedT9AssociationIndex
import com.kingzcheung.xime.service.usesT9CandidateNavigation
import com.kingzcheung.xime.service.englishDisplayAssociations
import com.kingzcheung.xime.service.showsTypedEnglishWord
import com.kingzcheung.xime.service.ExpandedCandidatePager
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.gloss.CandidateGlossary
import com.kingzcheung.xime.ui.menubar.ClipboardView
import com.kingzcheung.xime.ui.menubar.SchemaListView
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.keyboardBackground
import com.kingzcheung.xime.util.FileLogger
import com.kingzcheung.xime.util.PermissionHelper
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

val LocalStretchFactor = compositionLocalOf { 1f }
val LocalSuppressCursorMove = compositionLocalOf { mutableStateOf(false) }
internal val LocalDeleteDrag = staticCompositionLocalOf<(() -> DeleteDragSession)?> { null }
/** 删除键按住连删开始时调；松手后这次删掉的字能下滑撤回。 */
internal val LocalDeleteHold = staticCompositionLocalOf<(() -> DeleteHoldSession)?> { null }

/** How long startup may take before the loading panel shows "正在加载词库" and its progress bar. */
internal const val DEPLOY_NOTICE_DELAY_MS = 600L

/**
 * 首选上拖选改局部（PR #363）：与按键编码协议（[InputEncodingResolver]）严格同源——
 * 只要方案支持可编辑拼音且编码协议支持局部改词键位映射（26 键、内置 14 键、自建合并/单字母布局、17/18 键），
 * 入口放行与按键转换走同一份只读能力描述，杜绝“放行后吞键”。
 */
internal fun usesSentenceDragEdit(profile: com.kingzcheung.xime.settings.InputProfile): Boolean =
    (profile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN ||
        profile.scheme == com.kingzcheung.xime.settings.InputScheme.PINYIN ||
        profile.capabilities.editablePinyin) &&
        com.kingzcheung.xime.settings.InputEncodingResolver.resolve(profile).supportsSentenceDragEditKeys

internal fun sentenceShownCode(
    owner: com.kingzcheung.xime.service.SentenceEditSession,
    code: String,
    confirmedCode: String,
    profile: com.kingzcheung.xime.settings.InputProfile,
    ascii: Boolean,
    context: android.content.Context,
): String {
    if (ascii || !com.kingzcheung.xime.settings.InputEncodingResolver.resolve(profile).hasMultiLetterKeys) return code
    val doublePinyin = profile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN
    return owner.shownCode(
        code,
        confirmedCode,
        mergedKeys = true,
        keysOf = if (doublePinyin) ({ reading -> com.kingzcheung.xime.rime.doublePinyinReading(reading, owner.schema) }) else ({ reading -> reading }),
        fullPinyin = doublePinyin && !com.kingzcheung.xime.settings.SpellingPatches.doublePinyinRawPreedit(context),
    )
}

/**
 * 候选栏模式（贴边一体 / 悬浮 / 极简小行）下局部修改的展示编码：
 * 与宿主输入框预览（ImeSentenceEditor.preview）对齐——未改码时保留整句带 `'` 分隔符的原读音，
 * 改码时仅替换选定区间，确保分隔符不丢且 `displaySelection` 能对齐绘制连续选定框。
 */
internal fun sentencePreviewPreedit(
    owner: com.kingzcheung.xime.service.SentenceEditSession,
    basePreedit: String,
    replacementDisplay: String,
    unchanged: Boolean,
): String {
    if (basePreedit.isEmpty()) return replacementDisplay
    val range = owner.displaySelection(basePreedit) ?: return replacementDisplay
    return if (unchanged) basePreedit
    else basePreedit.substring(0, range.first) + replacementDisplay + basePreedit.substring(range.last + 1)
}

/**
 * 拖选改局部时按下的键接到编码后面的样子；不是编码键时为 null。
 * 统一委托给 [InputEncodingCapability.sentenceEditKey]，兼容内置 14 键、自建合并键（we → W）、17/18 键与 26 键。
 */
internal fun sentenceEditKey(
    key: String,
    capability: com.kingzcheung.xime.settings.InputEncodingCapability,
    asciiMode: Boolean = false,
): String? = capability.sentenceEditKey(key, asciiMode)

/** 兼容旧双参数调用（内置 14 键与 26 键单测）。 */
internal fun sentenceEditKey(key: String, merged14: Boolean): String? = when {
    com.kingzcheung.xime.rime.MergedLetterInput.isGroup(key, merged14) -> key.first().uppercase()
    key.length == 1 && (key[0].lowercaseChar() in 'a'..'z' || key == ";" || key == "'") -> key.lowercase()
    else -> null
}

/** Keep choices for the unconfirmed suffix when an earlier candidate is selected. */
internal fun remainingSentenceSyllables(
    selected: List<com.kingzcheung.xime.rime.PinyinSyllableOption>, consumed: Int,
): List<com.kingzcheung.xime.rime.PinyinSyllableOption> = selected
    .filter { it.start >= consumed }
    .map { it.copy(start = it.start - consumed, end = it.end - consumed) }

/** Keep left-rail syllable row positions stable while switching selection on the same (input, start) slot. */
internal fun stabilizeOptionOrder(
    previous: List<com.kingzcheung.xime.rime.PinyinSyllableOption>,
    next: List<com.kingzcheung.xime.rime.PinyinSyllableOption>,
): List<com.kingzcheung.xime.rime.PinyinSyllableOption> {
    if (previous.isEmpty() || next.isEmpty()) return next
    if (previous.first().start != next.first().start) return next
    val nextByKey = LinkedHashMap<Triple<Int, Int, Int>, com.kingzcheung.xime.rime.PinyinSyllableOption>(next.size)
    for (item in next) nextByKey[Triple(item.syllableId, item.start, item.end)] = item
    val ordered = ArrayList<com.kingzcheung.xime.rime.PinyinSyllableOption>(next.size)
    for (old in previous) {
        val key = Triple(old.syllableId, old.start, old.end)
        nextByKey.remove(key)?.let(ordered::add)
    }
    ordered.addAll(nextByKey.values)
    return ordered
}

internal fun stabilizeSyllableOrder(
    previous: com.kingzcheung.xime.rime.PinyinSyllableChoices?,
    next: com.kingzcheung.xime.rime.PinyinSyllableChoices?,
): com.kingzcheung.xime.rime.PinyinSyllableChoices? {
    if (previous == null || next == null) return next
    if (previous.letterGroup != null || next.letterGroup != null) return next
    if (previous.inputSessionId != next.inputSessionId ||
        previous.schemaId != next.schemaId ||
        previous.inputText != next.inputText ||
        previous.protectedLength != next.protectedLength ||
        previous.protectedText != next.protectedText
    ) return next
    val stabilized = stabilizeOptionOrder(previous.options, next.options)
    return if (stabilized == next.options) next else next.copy(options = stabilized)
}

@Composable
fun KeyboardView(
    viewModel: KeyboardViewModel,
    state: KeyboardUiState,
    callbacks: KeyboardCallbacks,
    modifier: Modifier = Modifier,
    inlineSuggestions: List<*> = listOf<Any>(),
    resizeOverlay: (@Composable () -> Unit)? = null,
    onCardPositioned: (left: Int, top: Int, right: Int, bottom: Int) -> Unit = { _: Int, _: Int, _: Int, _: Int -> },
    /** 悬浮卡片外四角角标把手的热区（窗口坐标），宿主并进触摸区；角标没亮时为空表。 */
    onCornerHandlesPositioned: (List<android.graphics.Rect>) -> Unit = {},
    onFloatingDragStateChange: (Boolean) -> Unit = {},
    candidateState: State<CandidateState> = remember { mutableStateOf(CandidateState()) },
    predictionTransition: kotlinx.coroutines.flow.StateFlow<Boolean>? = null,
    glideCandidatePreview: State<String> = remember { mutableStateOf("") },
    glideRimePreview: State<RimeProcessResult?> = remember { mutableStateOf(null) },
    glideEnglishPreview: State<GlideEnglishPreview?> = remember { mutableStateOf(null) },
    voiceAmplitudeState: State<Float> = remember { mutableFloatStateOf(0f) },
    voiceSpectrumState: State<FloatArray> = remember { mutableStateOf(FloatArray(16)) },
    /**
     * 非按键交互（符号/表情面板、菜单栏、候选栏按钮等）的振动钩子。
     * 按键本身的反馈走 onKeyPressDown 回调（服务层 FeedbackManager），
     * 此处只覆盖没有经过按键回调链路的点击交互，宿主按按键振动同款语义实现。
     */
    onHapticFeedback: (() -> Unit)? = null,
    /** 固定键盘底边的系统留白，与 Service 正常显示分支完全相同。 */
    fixedBottomInsetDp: Int = 0,
    fixedHeightRange: IntRange? = null,
    inputSessionManagedByHost: Boolean = false,
    /** Index in the displayed candidate source, including the expanded page's optional filter. */
    hardwareCandidateHighlight: Int? = null,
    /** Number shortcuts are useful only while a physical keyboard is connected. */
    hardwareKeyboardConnected: Boolean = false,
    /** Exact fixed-mode destination supplied by the service; absent means docking is unavailable. */
    dockTarget: KeyboardDockTarget? = null,
    inSettingsPreview: Boolean = false,
    windowShown: Boolean = true,
    previewLetterLayout: Boolean = false,
    // Older hosts can discard the separate window touch region when the lock moves into the footer.
    onFloatingLockPositioned: ((android.graphics.Rect?) -> Unit)? = null,
    /** 为上边沿超界贴纸在卡片顶部预留的透明高度（dp）。 */
    topOverhangDp: Int = 0,
    /** 与外层系统抬高区共用的底部留白移光标滑轨状态；非空表示底部有系统留白区，空格正下方 8dp 间隙也同步无缝衔接。 */
    sharedBottomLiftSliderState: BottomLiftSliderState? = null,
    /** 系统底部留白高度（dp，仅用于判断系统高度下是否需要激活空格下方 8dp 无缝衔接带）。 */
    systemBottomInsetDp: Int = 0,
) {
    if (onFloatingLockPositioned != null) {
        LaunchedEffect(onFloatingLockPositioned) { onFloatingLockPositioned(null) }
    }
    // 状态栏按钮走一次完整按键反馈，声音和振动均由用户设置控制。
    val toolbarFeedback = { callbacks.onKeyPressDown?.invoke("toolbar"); Unit }
    // Docking defaults also depend on reloaded gaps when the visible size stays unchanged.
    KeysConfigHelper.configVersion.collectAsStateWithLifecycle().value
    val pageKeyboardState by viewModel.keyboardState.collectAsStateWithLifecycle()
    // The host publishes language and scheme together. Navigation can still carry the previous
    // letter keyboard for a frame after a switch. Use the host for both key routing and rendering.
    val hostLetterLayout = inputSessionManagedByHost && state.currentSchemaId.isNotEmpty() &&
        (pageKeyboardState == KeyboardLayoutState.English || pageKeyboardState == KeyboardLayoutState.Chinese)
    val keyboardState = if (previewLetterLayout || hostLetterLayout) initialKeyboardLayoutState(state.isAsciiMode, state.currentSchemaId) else pageKeyboardState
    val pickedKaomoji = remember(state.inputSessionId) { ArrayDeque<String>() }
    val sessionPage = viewModel.pageState.value
    val page = if (previewLetterLayout) KeyboardPage.Main(MainType.FULL) else sessionPage
    val underlyingPage = page.underlyingPage()
    val overlayVisibility = remember { MutableTransitionState(false) }
    overlayVisibility.targetState = page is KeyboardPage.Overlay
    val overlayVisible = page is KeyboardPage.Overlay
    val activeOverlay = page as? KeyboardPage.Overlay
    val textLayout by viewModel.lastMainLayout.collectAsStateWithLifecycle()
    val candidatePageExpanded by viewModel.candidatePageExpanded.collectAsStateWithLifecycle()
    var candidatePageOpening by remember { mutableIntStateOf(0) }
    val candidateStripExtended by viewModel.candidateStripExtended.collectAsStateWithLifecycle()
    // 所有功能栏覆盖层（菜单、剪贴板、表情、编辑、方案、符号等）与候选展开页均直接切换，去掉向下揭幕展开动画。
    val overlayReveal = rememberKeyboardPanelRevealState(page is KeyboardPage.Overlay, overlayVisibility,
        instant = true)
    val candidateReveal = rememberKeyboardPanelRevealState(candidatePageExpanded, instant = true)
    val singleCharFilter by viewModel.singleCharFilter.collectAsStateWithLifecycle()

    // 候选展开页自动收起：编码删空（无候选也无联想）时不留空页。
    // 展开态是候选栏的在位扩展（非 Overlay），删除实时更新页内候选，删空即回到键盘。
    CollapseEmptyCandidatePage(candidatePageExpanded, candidateState, callbacks.isDeleteDragging) {
        viewModel.setCandidatePageExpanded(false)
    }
    val viewState by viewModel.viewState.collectAsStateWithLifecycle()
    val isLandscape = if (state.isFloatingMode) false
        else LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    SideEffect {
        val isHandwriting = underlyingPage is KeyboardPage.Main && underlyingPage.type == MainType.HANDWRITING
        val active = isHandwriting || (
            (keyboardState is KeyboardLayoutState.Chinese || keyboardState is KeyboardLayoutState.Stroke || keyboardState is KeyboardLayoutState.T9Pinyin)
            && underlyingPage is KeyboardPage.Main && underlyingPage.type == MainType.FULL
        )
        if (!previewLetterLayout) callbacks.onKeyboardModeChange?.invoke(active)
    }

    val t9Controller = remember(viewModel) {
        viewModel.bindT9Controller(callbacks)
    }
    val nineFuzzyReadings = rememberNineKeyFuzzyReadings(state.currentSchemaId, state.inputProfile)
    SideEffect {
        viewModel.bindT9Controller(callbacks)
        t9Controller.fuzzyReadings = nineFuzzyReadings
    }

    LaunchedEffect(inputSessionManagedByHost, state.inputSessionId, state.t9ResetSignal) {
        // The service synchronizes before accepting input. A delayed effect from an old
        // composition must not roll that editor boundary back to an obsolete session.
        if (!inputSessionManagedByHost) viewModel.synchronizeInputSession(
            state.inputSessionId, state.t9ResetSignal, state.isAsciiMode, state.currentSchemaId
        )
    }

    LaunchedEffect(state.isAsciiMode, state.currentSchemaId, previewLetterLayout) {
        if (previewLetterLayout) return@LaunchedEffect
        FileLogger.i("XimeKeyboard", "AsciiModeChanged: isAsciiMode=${state.isAsciiMode}, schemaId=${state.currentSchemaId}, kb=$keyboardState, vs=$viewState, page=$page")
        viewModel.dispatch(
            KeyboardDispatchAction.AsciiModeChanged(state.isAsciiMode, state.currentSchemaId)
        )
    }

    // 键盘 ascii 同步点（attach/detach）：键盘上下文切换时，
    // 先保存离开键盘的记忆，再按进入键盘的记忆同步引擎。
    var lastAsciiContext by remember { mutableStateOf<AsciiKeyboardContext?>(null) }
    LaunchedEffect(viewState, inSettingsPreview) {
        val prevContext = lastAsciiContext
        val curContext = viewState.asciiContext()
        lastAsciiContext = curContext
        if (inSettingsPreview || prevContext == null || prevContext == curContext) return@LaunchedEffect
        viewModel.asciiStateMachine.saveMemory(prevContext, state.isAsciiMode)
        val target = viewModel.asciiStateMachine.targetFor(curContext, state.isAsciiMode)
        if (target != null) {
            FileLogger.i("XimeKeyboard", "ascii sync: ${prevContext.name}(${state.isAsciiMode}) -> ${curContext.name}($target)")
            callbacks.onKeyPress("ime_switch", false)
        }
    }

    LaunchedEffect(keyboardState) {
        FileLogger.i("XimeKeyboard", "keyboardState switched: $keyboardState, vs=$viewState, page=$page, ascii=${state.isAsciiMode}")
    }

    val customKeyStyle = com.kingzcheung.xime.settings.rememberKeyCustomStyleConfig()
    val kbShadow = KeysConfigHelper.getKeyboardShadow().let { raw ->
        raw.copy(enabled = customKeyStyle.resolveKeyShadowEnabled(raw.enabled))
    }
    val kbKey = KeysConfigHelper.getKeyboardKeyConfig()
    val keysCfgVersion by KeysConfigHelper.configVersion.collectAsState()
    LaunchedEffect(state.currentSchemaId, keysCfgVersion, customKeyStyle.isActive, customKeyStyle.typography) {
        val typo = customKeyStyle.activeTypography()
        val binding = if (state.currentSchemaId.isNotEmpty()) {
            KeysConfigHelper.getSchemaFontBinding(state.currentSchemaId)
        } else null
        AppFonts.syncEffectiveFontsAsync(
            schemaId = state.currentSchemaId,
            binding = binding,
            keyFontFile = typo.resolvedKeyFont(),
            candidateFontFile = typo.resolvedCandidateFont(),
            commentFontFile = typo.resolvedCommentFont(),
            keyLabelFontFile = typo.resolvedKeyLabelFont(),
        )
    }

    val clipboardTab = (page as? KeyboardPage.Overlay)?.let {
        (it.route as? OverlayRoute.Clipboard)?.tab
    } ?: 0
    val footerDp = LocalConfiguration.current.floatingFooterHeightDp
    val screenW = LocalConfiguration.current.screenWidthDp
    val screenH = LocalConfiguration.current.screenHeightDp
    val wideFloating = !isT9Schema(state.currentSchemaId) &&
        state.inputProfile.layout.kind != com.kingzcheung.xime.settings.LayoutKind.KANA_KEYPAD &&
        keyboardState !is KeyboardLayoutState.Stroke
    val keyboardContext = androidx.compose.ui.platform.LocalContext.current
    val portraitHeight = SettingsPreferences.getKeyboardHeightDp(androidx.compose.ui.platform.LocalContext.current, false)
    // Service resolves normal geometry before sizing the IME window; expanded panels keep that width.
    val cardWidthDp = state.keyboardWidthDp.takeIf { it > 0 } ?: resolvedFloatingWidth(
        screenWidth = screenW,
        screenHeight = screenH,
        height = LocalClipboardPanelExpansion.current?.collapsedHeight ?: state.keyboardHeightDp,
        portraitHeight = portraitHeight,
        wide = wideFloating,
        overrideWidth = if (state.resizePreviewWidthDp > 0) state.resizePreviewWidthDp else state.floatingWidthDp,
    )
    val floatScaleFactor = if (state.isFloatingMode) cardWidthDp.toFloat() / screenW.toFloat() else 0.85f
    // 调节态不再读取 window 坐标，也不再依赖 onGloballyPositioned 回灌。
    // 预览矩形直接使用 KeyboardView 根容器的本地坐标；真实卡片、边框、命中共用这一份 Rect。
    val resizeActive = resizeOverlay != null
    val opacityEditingState = remember(resizeActive) { mutableStateOf(false) }
    val resizeControlDensity = LocalDensity.current
    val storedInputPreferences = rememberKeyboardInputPreferences(state.isDarkTheme)
    // 屏幕太窄（手机竖屏）时分体自动用完整键盘：整个键盘（字母区、中缝、调节框）都按不分体排；
    // 转到够宽的方向再分开。存着的「分体键盘」不改。
    val splitFitsScreen = SplitKeyboardGeometry.fitsScreen(LocalConfiguration.current.screenWidthDp)
    val internalInputActive = state.showQuickSendForm || state.toolPanelInputFocused || state.clipboardSearchVisible
    val inputPreferences = remember(storedInputPreferences, splitFitsScreen, state.isVoiceMode, internalInputActive, state.clipboardSearchVisible) {
        resolveKeyboardInputPreferences(
            stored = storedInputPreferences,
            splitFitsScreen = splitFitsScreen,
            isVoiceMode = state.isVoiceMode,
            internalInputActive = internalInputActive,
            clipboardSearchVisible = state.clipboardSearchVisible,
        )
    }
    // 「ing 放在 Shift 键上」决定 26 键第二排补不补分号键；只由输入法自己的键盘交给 KeysConfigHelper（设置页的预览不改它）。
    LaunchedEffect(inputPreferences.doublePinyinSemicolonOnShift) {
        com.kingzcheung.xime.settings.KeysConfigHelper.setSemicolonOnShift(inputPreferences.doublePinyinSemicolonOnShift)
    }
    // 分体中缝：服务提供同一份测量，触摸区与玻璃模糊也据此避开中缝。
    val splitKeyboardGap = LocalSplitKeyboardGap.current ?: remember { SplitKeyboardGap() }
    val splitGapPreview = remember(resizeActive) { mutableStateOf<Float?>(null) }
    // 面板或展开候选盖住字母键盘时，不能在它们上面挖出中缝。
    // 两半靠中缝的角和卡片外侧四角同一圆角：悬浮四角圆，固定看「顶部圆角」「底部圆角」（GitHub #78）。
    val splitCornerPx = with(LocalDensity.current) { FloatingKeyboardCardCorner.toPx() }
    val splitRoundedTop = false
    val splitRoundedBottom = rememberRoundedKeyboardBottom()
    SideEffect {
        splitKeyboardGap.updateExposed(!(candidatePageExpanded || overlayVisible))
        splitKeyboardGap.updateFilled(inputPreferences.fillBlankAreas)
        splitKeyboardGap.updateCorners(splitCornerPx, state.isFloatingMode || splitRoundedTop,
            state.isFloatingMode || splitRoundedBottom)
    }
    val keyboardLayerOpacity = state.keyboardOpacity
    val previewModifier = if (resizeOverlay != null && !state.isFloatingMode) Modifier.graphicsLayer {
        alpha = keyboardLayerOpacity
        compositingStrategy = CompositingStrategy.Offscreen
    } else Modifier
    // 动态背景：背景图换到最底下单独一层（KeyboardBackgroundMotionLayer），每帧只动这一层；面板或展开候选盖住键盘时钟停。
    val backgroundMotion = com.kingzcheung.xime.ui.theme.LocalKeyboardBackgroundMotion.current
        ?.takeIf { !state.handwritingExpanded }
    val backgroundImageSlot = remember(backgroundMotion != null) {
        if (backgroundMotion != null) com.kingzcheung.xime.ui.theme.BackgroundImageSlot() else null
    }
    if (backgroundMotion != null) SideEffect { backgroundMotion.covered = candidatePageExpanded || overlayVisible }
    // Compose background and keys into the same layer before applying opacity.
    // 动态背景开着：键盘本体单独一层。背景每动一帧，导航条、玻璃键这些按动态背景画的地方要重画，
    // 每次都会让整个界面的根重新录一遍；不在这层里时整块键盘（每个键的底、阴影）都跟着重录（11-23 平板：每帧主线程约 10 ms）。
    // 单独一层后根只录一句「画这一层」，这层本身不动就不重录。不改样子：没有透明度、不离屏。
    val motionIsolation = if (backgroundMotion != null) Modifier.graphicsLayer() else Modifier
    val contentModifier = if (state.handwritingExpanded) previewModifier else motionIsolation.then(previewModifier)
    val visuals = rememberKeyboardVisualBundle(
        state = state,
        customKeyStyle = customKeyStyle,
        inputPreferences = inputPreferences,
        splitKeyboardGap = splitKeyboardGap,
        backgroundImageSlot = backgroundImageSlot,
    )
    // GIF 遮挡保守门控：仅在非毛玻璃、非分体/悬浮、底栏不露底且覆盖面板完全不透明时暂停播放。
    val gifCoverReporter = com.kingzcheung.xime.ui.theme.LocalGifBackdropCoverReporter.current
    if (gifCoverReporter != null) {
        val gifFullyCovered = (candidatePageExpanded || overlayVisible) &&
            !inputPreferences.frostedGlass.enabled &&
            state.keyboardOpacity >= 0.99f &&
            !inputPreferences.splitKeyboardEnabled &&
            !state.isFloatingMode &&
            !state.handwritingExpanded &&
            state.keyboardBottomPaddingDp <= 0f &&
            visuals.keyboardBgColor.alpha >= 0.99f
        SideEffect { gifCoverReporter(gifFullyCovered) }
    }
    // 全屏手写时表情、编辑(方向)等面板回到平时键盘的大小（11-05），不再铺满整个屏幕。
    val handwritingOverlaySlot = handwritingPanelSlot(state.handwritingExpanded, state.handwritingNormalHeightDp,
        state.handwritingControlsWidthDp, state.handwritingControlsOffsetX, state.keyboardWidthDp, state.keyboardHeightDp)
    val floatingBottomClearance = remember(state.isFloatingMode) { mutableFloatStateOf(0f) }
    // 上拉变悬浮后接着跟手：换模式时这一层不变，由它接着读手指。
    val undockFollow = remember { KeyboardUndockFollow() }
    // 键缝动效的语音音量条：只交给光层一个取音量的函数，音量在光层里读，变了不重组键盘。没在听时是 0。
    val gapLightListening = androidx.compose.runtime.rememberUpdatedState(
        state.voiceRecognitionState == com.kingzcheung.xime.speech.RecognitionState.LISTENING)
    val gapLightVoice: () -> Float = remember(voiceAmplitudeState) {
        { if (gapLightListening.value) microphoneLevel(voiceAmplitudeState.value) else 0f }
    }
    val inlineMotionScope = rememberCoroutineScope()
    val inlineEditor = remember(state.inputSessionId) { InlineQuickActionEditor(inlineMotionScope) }
    val menuOverlayOpen = (page as? KeyboardPage.Overlay)?.route is OverlayRoute.Menu
    val hintPrefs = remember(keyboardContext) { SettingsPreferences.getPrefsPublic(keyboardContext) }
    val hints = rememberKeyboardHintOverlayState(
        inputSessionId = state.inputSessionId,
        page = page,
        menuOverlayOpen = menuOverlayOpen,
        inlineEditor = inlineEditor,
        hintPrefs = hintPrefs,
        keyboardContext = keyboardContext,
    )
    val rememberedMainAscii by viewModel.asciiStateMachine.mainAsciiModeFlow.collectAsStateWithLifecycle()
    val punctuationFull = !state.isAsciiMode && !state.inputProfile.language.typesLettersDirectly && (state.schemaSwitches.firstOrNull { it.name == "full_shape" }?.currentIndex?.let { it == 1 }
        ?: SettingsPreferences.punctuationFullWidth(androidx.compose.ui.platform.LocalContext.current, true))
    // 打开了「跟随全角半角」的字母键角标按它换写法（KeysConfigHelper.getKeyGesture）；在画键之前更新。
    com.kingzcheung.xime.settings.KeysConfigHelper.cornerFullWidth = punctuationFull
    // 按住空格说话滑到右上角锁定：空格和键区右上角浮出的锁按钮共用这一份状态（SpaceVoiceLock）。
    val spaceVoiceLock = remember { SpaceVoiceLockState() }
    var measuredCardHeightPx by remember { mutableFloatStateOf(0f) }
    val fallbackCardHeightPx = with(LocalDensity.current) { state.keyboardHeightDp.dp.toPx() }
    val toolbarActionInvoker = remember { arrayOfNulls<(String) -> Unit>(1) }
    val launchAppContext = LocalContext.current
    CompositionLocalProvider(
        com.kingzcheung.xime.ui.theme.LocalKeyboardPalette provides visuals.palette,
        LocalDockedPreeditSkin provides DockedPreeditSkin(
            themeBackground = visuals.themeScheme.keyboardBackground,
            keyboardBgColor = visuals.keyboardBgColor,
            candidateBarBgColor = visuals.candidateBarBgColor,
            isDark = state.isDarkTheme,
            frostedGlass = visuals.effectiveBgFrosted,
            customKeyboardBg = visuals.customPalette.keyboardBgArgb != null,
            keyboardHeightPx = if (measuredCardHeightPx > 0f) measuredCardHeightPx else fallbackCardHeightPx,
        ),
        androidx.compose.foundation.LocalIndication provides NoKeyboardIndication,
        LocalVoiceContinuous provides (state.spaceVoiceContinuousOverride ?: hints.voiceContinuous),
        LocalToolbarDarkMode provides state.darkMode,
        LocalInlineQuickActionEditor provides inlineEditor,
        LocalSystemImePickerOpener provides { anchor -> hints.systemImePickerAnchor = anchor },
        LocalToolbarClipboardLongPressAnchor provides { anchor ->
            if (hints.toolbarClipboardAnchor != anchor) hints.toolbarClipboardAnchor = anchor
        },
        LocalSpaceVoiceLock provides spaceVoiceLock,
        LocalKeyGapLightVoice provides gapLightVoice,
        LocalKeyboardUndockFollow provides undockFollow,
        LocalKeyboardResizeOpacityEditing provides opacityEditingState.takeIf { resizeActive },
        LocalSplitKeyboardGap provides splitKeyboardGap,
        LocalDpPerMillimeter provides rememberDpPerMillimeter(),
        LocalSplitGapPreview provides splitGapPreview.takeIf { resizeActive },
        LocalFloatingBottomClearance provides if (state.isFloatingMode) floatingBottomClearance else null,
        com.kingzcheung.xime.ui.theme.LocalMaterialPalette provides
            com.kingzcheung.xime.ui.theme.MaterialPalette(visuals.keyboardBgColor, visuals.accentColor),
        LocalKeyboardExplicitWidth provides (state.keyboardWidthDp > 0 || (!state.isFloatingMode && (state.fixedWidthDp > 0 || resizeActive))),
        LocalModeSlotWeight provides if (
            page.textMainType() != MainType.HANDWRITING &&
            (textLayout is KeyboardLayoutState.Chinese || textLayout is KeyboardLayoutState.English) &&
            (state.isAsciiMode || state.inputProfile.layout.kind != com.kingzcheung.xime.settings.LayoutKind.KANA_KEYPAD) &&
            !(inputPreferences.splitKeyboardEnabled && supportsSplitKeyboard(state.currentSchemaId, state.isAsciiMode))
        ) 0.5f else 0.8f,
        LocalKeyCornerRadius provides customKeyStyle.resolveCornerRadius(null, kbKey.cornerRadius.dp),
        com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig provides customKeyStyle,
        com.kingzcheung.xime.settings.LocalKeyCustomStyleDark provides customKeyStyle.effectiveSkinDark(state.isDarkTheme),
        // 汉字按当前输入语言的写法画（见 inputTextLocaleTag）：注音按台湾字形（#371：大陆字形把 ㄧ 画成竖线），
        // 简体按大陆字形。系统字体没有那种字形时不变。
        androidx.compose.material3.LocalTextStyle provides androidx.compose.material3.LocalTextStyle.current.let { base ->
            inputTextLocaleTag(state.inputProfile.language, state.inputProfile.scheme, inputPreferences.traditionalOutput)
                ?.let { base.copy(localeList = remember(it) { androidx.compose.ui.text.intl.LocaleList(it) }) } ?: base
        },
        LocalTextModeLabel provides run {
            val inSymbolPanel = viewState.asciiContext() == AsciiKeyboardContext.SYMBOL_PANEL
            val returnToEnglish = if (inSymbolPanel) {
                rememberedMainAscii ?: (textLayout is KeyboardLayoutState.English)
            } else {
                state.isAsciiMode || state.currentSchemaId == com.kingzcheung.xime.settings.InputModes.ENGLISH
            }
            // 读取当前方案本身所属语言（不带临时 asciiMode 覆盖），避免数字/符号面板或未标注导入方案（如首道双拼）左下角错显「英文」。
            val schemaEntry = state.schemas.firstOrNull { it.schemaId == state.currentSchemaId }
            val baseLanguage = schemaEntry?.language
                ?: com.kingzcheung.xime.settings.InputProfiles.describe(state.currentSchemaId).language
            when {
                page.textMainType() == MainType.HANDWRITING -> when (baseLanguage) {
                    com.kingzcheung.xime.settings.InputLanguage.CANTONESE -> "粤语"
                    com.kingzcheung.xime.settings.InputLanguage.JAPANESE -> "日语"
                    com.kingzcheung.xime.settings.InputLanguage.ENGLISH -> "ABC"
                    else -> "中文"
                }
                returnToEnglish -> "ABC"
                state.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.KANA_KEYPAD -> "あいう"
                baseLanguage == com.kingzcheung.xime.settings.InputLanguage.CANTONESE -> "粤语"
                baseLanguage == com.kingzcheung.xime.settings.InputLanguage.JAPANESE -> "日语"
                baseLanguage == com.kingzcheung.xime.settings.InputLanguage.ENGLISH -> "ABC"
                else -> "中文"
            }
        },
        LocalKeyboardPunctuation provides if (state.isCalculatorMode) null else KeyboardPunctuation(
            full = punctuationFull,
            japanese = !state.isAsciiMode && state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.JAPANESE,
            chinese = !state.isAsciiMode && state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE),
        LocalKeyboardInputPreferences provides inputPreferences,
        LocalDeleteDrag provides callbacks.startDeleteDrag.takeUnless {
            page.textMainType() == MainType.HANDWRITING || !inputPreferences.swipeDistanceDelete },
        LocalDeleteHold provides callbacks.startDeleteHold,
        LocalEnterKeyColors provides KeyboardKeyColors(visuals.enterKeyBgColor, visuals.specialKeyTextColor),
        LocalFunctionKeyColors provides KeyboardKeyColors(visuals.specialKeyBgColor, visuals.specialKeyTextColor),
        LocalKeyboardInputActions provides KeyboardInputActions(
            englishLetters = state.isAsciiMode,
            voiceModelLoading = state.voiceModelLoading,
            onLetterSwipeAction = { action ->
                when {
                    action.startsWith("text:") -> callbacks.onCommitText?.invoke(action.removePrefix("text:"))
                    action == "clipboard" -> {
                        val current = (page as? KeyboardPage.Overlay)?.route
                        if (current is OverlayRoute.Clipboard && !current.favorites) viewModel.leaveClipboard()
                        else viewModel.showOverlay(OverlayRoute.Clipboard(0))
                    }
                    action == "favorites" -> {
                        val current = (page as? KeyboardPage.Overlay)?.route
                        if (current is OverlayRoute.Clipboard && current.favorites) viewModel.leaveClipboard()
                        else viewModel.showOverlay(OverlayRoute.Clipboard(tab = 0, favorites = true))
                    }
                    action == "newline" -> {
                        (callbacks.onCommitExactText ?: callbacks.onCommitText)?.invoke("\n")
                    }
                    action == "clear_all" -> callbacks.onKeyPress("clear_all", false)
                    action == "undo_clear" -> callbacks.onKeyPress("undo_clear", false)
                    action == "hide_keyboard" -> {
                        callbacks.onHideKeyboard?.invoke()
                        viewModel.resetKeyboard(state.isAsciiMode, state.currentSchemaId)
                    }
                    action == "expand_candidates" -> {
                        val cs = candidateState.value
                        if (candidatePageExpanded) {
                            viewModel.setCandidatePageExpanded(false)
                        } else if (cs.candidates.isNotEmpty() || cs.associationCandidates.isNotEmpty()) {
                            callbacks.onExitPreeditEditor?.invoke()
                            viewModel.setCandidatePageExpanded(true)
                            if (cs.candidates.isNotEmpty()) callbacks.onRequestExpandedCandidates?.invoke()
                        }
                    }
                    action == "clear_candidates" -> {
                        viewModel.setCandidatePageExpanded(false)
                        callbacks.onDismissPreeditEditor?.invoke()
                        callbacks.onKeyPress("clear_candidates_and_associations", false)
                    }
                    action == "delete" -> callbacks.onKeyPress("delete", false)
                    else -> callbacks.onToolbarEditingAction?.invoke(action)
                }
            },
            onCursorMove = callbacks.onCursorMove,
            onCursorMoveVertical = callbacks.onCursorMoveVertical,
            // 进入移光标时键盘不压淡、不盖字（用户 11-15：遮罩把键缝动效挡住了）；提示写在空格自己上面（SpaceKeyButton）。
            onCursorModeChange = { if (it) callbacks.onPreeditCursorMove?.invoke("preedit_cursor:0") },
            onVoiceModeChange = callbacks.onVoiceModeChange,
            onVoiceToggle = callbacks.onVoiceStickyToggle,
            onVoiceHoldStart = callbacks.onVoiceHoldStart,
            onVoiceHoldEnd = callbacks.onVoiceHoldEnd,
            onVoiceHoldCancel = callbacks.onVoiceHoldCancel,
            onVoiceNormalLock = {
                callbacks.onVoiceNormalLock?.invoke()
            },
            onVoiceContinuousLock = {
                callbacks.onVoiceContinuousLock?.invoke()
            },
            isSttEnabled = state.isSttEnabled,
            schemas = com.kingzcheung.xime.settings.InputModes.available(state.schemas),
            currentInputModeId = com.kingzcheung.xime.settings.InputModes.selectedId(state.currentSchemaId, state.isAsciiMode),
            fieldNativeModeId = state.currentSchemaId.takeIf { state.isAddressField },
            onSwitchSchema = callbacks.onSwitchSchema,
            onCommitText = callbacks.onCommitText,
            onCommitExactText = callbacks.onCommitExactText,
            isVoiceMode = state.isVoiceMode,
            voiceSticky = state.voiceSticky,
            hasActiveComposition = {
                val cs = candidateState.value
                cs.isComposing || cs.inputText.isNotEmpty() || cs.pendingEnglishText.isNotEmpty()
            },
            onToolbarAction = { id -> toolbarActionInvoker[0]?.invoke(id) },
            onLaunchApp = { pkg, label ->
                com.kingzcheung.xime.settings.NumberRowBindings.launchCustomApp(launchAppContext, pkg, label)
            },
        ),
    ) {
    // 调节态的坐标宿主。Service 在“悬浮 + 调节”时把这一层扩成整个可用 IME 区域；
    // 因而这里的 (0,0) 就是卡片与调节框共同使用的唯一坐标原点。
    BoxWithConstraints(modifier = Modifier.undockFollowTracker(undockFollow).then(modifier).fillMaxSize()) {
        val hostWidthPx = with(resizeControlDensity) { maxWidth.toPx() }
        val hostHeightPx = with(resizeControlDensity) { maxHeight.toPx() }
        val dragBarPx = with(resizeControlDensity) { footerDp.dp.toPx() }

        val hostLandscape = screenW > screenH
        val hostHeightDp = maxHeight.value.roundToInt().coerceAtLeast(1)
        val fixedRange = fixedHeightRange ?: keyboardHeightBounds(screenH, hostLandscape)
        val minBottomPx = state.floatingMinOffsetY.coerceAtLeast(0) * resizeControlDensity.density
        val normalFloatingRect = floatingCardRect(
            hostWidthPx = hostWidthPx,
            hostHeightPx = hostHeightPx,
            widthPx = (state.keyboardWidthDp.takeIf { it > 0 }?.toFloat()
                ?: (maxWidth.value * floatScaleFactor)) * resizeControlDensity.density,
            totalHeightPx = state.keyboardHeightDp * resizeControlDensity.density + dragBarPx,
            horizontalOffsetPx = state.floatingOffsetX * resizeControlDensity.density,
            bottomOffsetPx = state.floatingOffsetY * resizeControlDensity.density,
            minBottomInsetPx = minBottomPx,
        )
        // 转着的悬浮键盘按旋转规则摆的位置可能超出直角限位；调节从它真实所在的位置开始。
        val rotatedFloatingRect = if (state.isFloatingMode) floatingRotatedCardRect(hostWidthPx, hostHeightPx,
            normalFloatingRect.width, normalFloatingRect.height, state.floatingOffsetX.toFloat(),
            state.floatingOffsetY.toFloat(), state.floatingMinOffsetY.coerceAtLeast(0).toFloat(),
            state.floatingRotation, resizeControlDensity.density, footerDp) else null
        val seedFixedWidthDp = state.keyboardWidthDp.takeIf { it > 0 }
            ?: resolvedFixedKeyboardWidth(maxWidth.value.roundToInt(), state.fixedWidthDp)
        val seedFixedWidthPx = if (maxWidth.value - seedFixedWidthDp < 1f) hostWidthPx
            else seedFixedWidthDp * resizeControlDensity.density
        val seedPreviewRect = if (state.isFloatingMode) rotatedFloatingRect ?: normalFloatingRect else fixedKeyboardRect(
            hostWidthPx, hostHeightPx,
            state.keyboardHeightDp * resizeControlDensity.density,
            state.keyboardBottomPaddingDp.coerceAtLeast(0) * resizeControlDensity.density,
            fixedBottomInsetDp.coerceAtLeast(0) * resizeControlDensity.density,
            widthPx = seedFixedWidthPx,
            horizontalOffsetPx = state.fixedOffsetX * resizeControlDensity.density,
            density = resizeControlDensity.density,
        )
        // 调节里关掉分体时退回的非分体位置：分体期间服务不改存着的宽度和水平位置（见 onGeometryChange），
        // 所以一进调节就是分体的也能退回原来的窄键盘。悬浮没存过宽度时为 null，保持原样。
        val nonSplitPreviewRect = if (state.isFloatingMode)
            (state.resizePreviewWidthDp.takeIf { it > 0 } ?: state.floatingWidthDp.takeIf { it > 0 })?.let { widthDp ->
                floatingCardRect(
                    hostWidthPx = hostWidthPx,
                    hostHeightPx = hostHeightPx,
                    widthPx = widthDp * resizeControlDensity.density,
                    totalHeightPx = state.keyboardHeightDp * resizeControlDensity.density + dragBarPx,
                    horizontalOffsetPx = state.floatingOffsetX * resizeControlDensity.density,
                    bottomOffsetPx = state.floatingOffsetY * resizeControlDensity.density,
                    minBottomInsetPx = minBottomPx,
                )
            }
        else fixedKeyboardRect(
            hostWidthPx, hostHeightPx,
            state.keyboardHeightDp * resizeControlDensity.density,
            state.keyboardBottomPaddingDp.coerceAtLeast(0) * resizeControlDensity.density,
            fixedBottomInsetDp.coerceAtLeast(0) * resizeControlDensity.density,
            widthPx = resolvedFixedKeyboardWidth(maxWidth.value.roundToInt(), state.fixedWidthDp) * resizeControlDensity.density,
            horizontalOffsetPx = state.fixedOffsetX * resizeControlDensity.density,
            density = resizeControlDensity.density,
        )
        // 只在进入调节、切模式或视口变化时创建事务。主题/透明度/偏好监听不能重置它；
        // 悬浮调节不依赖固定底栏 inset / bottomPadding，避免横屏游戏系统栏闪现重置正在拖动的矩形。
        val sessionKey = listOf(
            resizeActive,
            state.isFloatingMode,
            maxWidth,
            maxHeight,
            if (state.isFloatingMode) 0 else fixedBottomInsetDp,
            if (state.isFloatingMode) 0 else state.keyboardBottomPaddingDp,
        )
        val initialPreviewRect = remember(sessionKey) { seedPreviewRect }
        // 固定键盘刚进调节且全屏容器尚未扩窗完成前，继续保持原菜单栏遮挡底层按键；
        // 全屏高度就绪的同一帧同步隐藏菜单栏并呈现调节层（遮罩/边框/确认框），彻底消除裸键盘闪动与确认框慢半拍。
        val resizeViewportReady = !resizeActive || state.isFloatingMode ||
            hostHeightPx > seedPreviewRect.height + 16f * resizeControlDensity.density
        val renderPage = if (resizeActive && resizeViewportReady && page is KeyboardPage.Overlay) page.behind else page
        val effectiveOverlayVisible = renderPage is KeyboardPage.Overlay
        val effectiveActiveOverlay = renderPage as? KeyboardPage.Overlay
        LaunchedEffect(resizeActive, resizeViewportReady) {
            if (resizeActive && resizeViewportReady && viewModel.page.value is KeyboardPage.Overlay) {
                viewModel.closeOverlay()
            }
        }
        val initialPadding = remember(sessionKey) { state.keyboardBottomPaddingDp }
        val resizePreviewRect = remember(sessionKey) { mutableStateOf(initialPreviewRect) }
        val liveResizePreviewRect = remember(sessionKey) { mutableStateOf(initialPreviewRect) }
        val resizeDraggingState = remember(sessionKey) { mutableStateOf(false) }
        val previewPaddingDp = remember(sessionKey) { mutableIntStateOf(initialPadding) }
        // 调节界面里转动的角度：只在本次调节里改，确认才写回，取消即丢。
        val resizeRotation = remember(sessionKey) { mutableFloatStateOf(if (state.isFloatingMode) state.floatingRotation else 0f) }
        val renderedBottomPaddingDp = if (resizeActive && !state.isFloatingMode)
            previewPaddingDp.intValue else state.keyboardBottomPaddingDp
        // 调节键盘时底部留白在被拖动改高度，不当移光标区。
        val bottomLiftCursorOn = inputPreferences.bottomLiftCursor && !resizeActive && !state.isFloatingMode
        val bottomLiftSliderState = sharedBottomLiftSliderState ?: remember { BottomLiftSliderState() }
        val bottomLiftIconColor = visuals.keyTextColor.copy(alpha = 0.78f)
        val bottomLiftActionsEnabled = !resizeActive && !previewLetterLayout
        val bottomLiftClearHandwriting = remember { arrayOfNulls<() -> Unit>(1) }
        val dispatchBottomLiftLanguageSwitch: (() -> Unit) -> Unit = { beforeSwitch ->
            val down = callbacks.onKeyPressDown
            if (down != null) down("ime_switch") else onHapticFeedback?.invoke()
            beforeSwitch()
            callbacks.onKeyPress("ime_switch", false)
        }
        val performLanguageSwitch: () -> Unit = {
            if (underlyingPage is KeyboardPage.Main && underlyingPage.type == MainType.HANDWRITING) {
                bottomLiftClearHandwriting[0]?.invoke()
            } else {
                callbacks.onCommitTypedBeforeModeChange?.invoke()
            }
            callbacks.onKeyPress("ime_switch", false)
        }
        val bottomLiftSwitchLanguage: () -> Unit = {
            dispatchBottomLiftLanguageSwitch {
                if (underlyingPage is KeyboardPage.Main && underlyingPage.type == MainType.HANDWRITING) {
                    bottomLiftClearHandwriting[0]?.invoke()
                } else {
                    callbacks.onCommitTypedBeforeModeChange?.invoke()
                }
            }
        }
        val openFavoritesOverlay: () -> Unit = {
            val current = (page as? KeyboardPage.Overlay)?.route
            if (current is OverlayRoute.Clipboard && current.favorites) viewModel.leaveClipboard()
            else viewModel.showOverlay(OverlayRoute.Clipboard(tab = 0, favorites = true))
        }
        val bottomLiftOpenClipboard: () -> Unit = {
            onHapticFeedback?.invoke()
            viewModel.toggleOverlay(OverlayRoute.Clipboard(0))
        }
        val bottomLiftOpenFavorites: () -> Unit = {
            onHapticFeedback?.invoke()
            openFavoritesOverlay()
        }
        // 工具栏剪贴板图标可长按进入常用语时，全局仅提醒一次，显示 3 秒。
        LaunchedEffect(page is KeyboardPage.Main, hints.toolbarClipboardAnchor != Rect.Zero, inlineEditor.active, resizeActive) {
            val eligible = page is KeyboardPage.Main && !inlineEditor.active && !resizeActive &&
                hints.toolbarClipboardAnchor != Rect.Zero
            if (!eligible) {
                hints.showToolbarClipboardHint = false
                return@LaunchedEffect
            }
            if (hintPrefs.getBoolean("hint_toolbar_clipboard_long_press_shown", false)) return@LaunchedEffect
            hintPrefs.edit().putBoolean("hint_toolbar_clipboard_long_press_shown", true).apply()
            hints.showToolbarClipboardHint = true
            try {
                kotlinx.coroutines.delay(3000L)
            } finally {
                hints.showToolbarClipboardHint = false
            }
        }
        // 留白快捷按钮每次打开或切换新功能后，首次进入主键盘且留白按钮可见时，对具备长按功能的按钮弹出 3 秒提醒。
        LaunchedEffect(
            page is KeyboardPage.Main,
            inputPreferences.bottomLiftActions,
            inputPreferences.bottomLiftLeftAction,
            inputPreferences.bottomLiftRightAction,
            inputPreferences.languageKeyImePicker,
            renderedBottomPaddingDp >= BOTTOM_LIFT_ACTION_BUTTON_MIN_HEIGHT_DP,
            hints.bottomLiftLeftBounds != Rect.Zero,
            hints.bottomLiftRightBounds != Rect.Zero,
            resizeActive,
            state.isFloatingMode,
            state.inputSessionId,
        ) {
            val onMainKeyboard = page is KeyboardPage.Main && !resizeActive && !state.isFloatingMode
            val buttonsVisible = inputPreferences.bottomLiftActions &&
                renderedBottomPaddingDp >= BOTTOM_LIFT_ACTION_BUTTON_MIN_HEIGHT_DP &&
                hints.bottomLiftLeftBounds != Rect.Zero && hints.bottomLiftRightBounds != Rect.Zero
            if (!onMainKeyboard || !buttonsVisible) {
                hints.bottomLiftLeftHint = null
                hints.bottomLiftRightHint = null
                return@LaunchedEffect
            }
            val enableGen = hintPrefs.getInt(KeyboardInputPreferences.BOTTOM_LIFT_ACTIONS_ENABLE_GEN_KEY, 1)
            val seenEnableGen = hintPrefs.getInt("bottom_lift_actions_hint_seen_gen", 0)
            val leftGen = hintPrefs.getInt(KeyboardInputPreferences.BOTTOM_LIFT_LEFT_HINT_GEN_KEY, 0)
            val seenLeftGen = hintPrefs.getInt("bottom_lift_left_hint_seen_gen", 0)
            val rightGen = hintPrefs.getInt(KeyboardInputPreferences.BOTTOM_LIFT_RIGHT_HINT_GEN_KEY, 0)
            val seenRightGen = hintPrefs.getInt("bottom_lift_right_hint_seen_gen", 0)
            val triggerBoth = enableGen > seenEnableGen
            val triggerLeft = triggerBoth || leftGen > seenLeftGen
            val triggerRight = triggerBoth || rightGen > seenRightGen
            if (!triggerLeft && !triggerRight) return@LaunchedEffect
            val leftText = if (triggerLeft) {
                inputPreferences.bottomLiftLeftAction.longPressHint(inputPreferences.languageKeyImePicker)
            } else null
            val rightText = if (triggerRight) {
                inputPreferences.bottomLiftRightAction.longPressHint(inputPreferences.languageKeyImePicker)
            } else null
            hintPrefs.edit()
                .putInt("bottom_lift_actions_hint_seen_gen", enableGen)
                .putInt("bottom_lift_left_hint_seen_gen", leftGen)
                .putInt("bottom_lift_right_hint_seen_gen", rightGen)
                .apply()
            if (leftText != null || rightText != null) {
                hints.bottomLiftLeftHint = leftText
                hints.bottomLiftRightHint = rightText
                try {
                    kotlinx.coroutines.delay(3000L)
                } finally {
                    hints.bottomLiftLeftHint = null
                    hints.bottomLiftRightHint = null
                }
            }
        }
        // 语言键长按动作（工具栏中英切换键与底部留白语言按钮共用，行为与键盘底排语言键一致）：
        // 开启「长按语言键切系统输入法」时弹系统输入法选择器，关闭时切换输入方式面板。
        val openLanguageLongPress: (Rect) -> Unit = { anchorBounds ->
            if (inputPreferences.languageKeyImePicker) {
                if (anchorBounds != Rect.Zero) {
                    hints.systemImePickerAnchor = anchorBounds
                } else {
                    val switched = callbacks.onSwitchKeyboard
                    if (switched != null) {
                        switched.invoke()
                    } else {
                        val imm = keyboardContext.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                            as? android.view.inputmethod.InputMethodManager
                        @Suppress("DEPRECATION")
                        imm?.showInputMethodPicker()
                    }
                }
            } else {
                viewModel.toggleOverlay(OverlayRoute.SchemaList)
            }
        }
        val toggleVoiceInput: () -> Unit = {
            if (PermissionHelper.hasRecordAudioPermission(keyboardContext)) {
                if (!state.isVoiceMode) {
                    if (viewModel.keyboardState.value is KeyboardLayoutState.T9Pinyin) callbacks.onT9SwitchAway?.invoke()
                    else callbacks.onCommitCandidateBeforeModeChange?.invoke()
                }
                callbacks.onVoiceStickyToggle?.invoke()
            } else {
                android.widget.Toast.makeText(keyboardContext, "需要麦克风权限才能使用语音输入", android.widget.Toast.LENGTH_SHORT).show()
                PermissionHelper.requestRecordAudioPermission(keyboardContext)
            }
        }
        val toggleContinuousVoiceInput: () -> Unit = {
            val next = !hints.voiceContinuous
            SettingsPreferences.setSttPillResume(keyboardContext, next)
            hints.voiceContinuous = next
            if (!state.isVoiceMode) {
                toggleVoiceInput()
            }
        }
        val resetDarkModeToSystem: () -> Unit = {
            SettingsPreferences.setDarkMode(keyboardContext, 2)
            android.widget.Toast.makeText(keyboardContext, "深浅色：已恢复跟随系统", android.widget.Toast.LENGTH_SHORT).show()
        }
        val bottomLiftOpenSchemaList: (Rect) -> Unit = { anchorBounds ->
            onHapticFeedback?.invoke()
            openLanguageLongPress(anchorBounds)
        }
        val bottomLiftToggleVoice: () -> Unit = {
            onHapticFeedback?.invoke()
            toggleVoiceInput()
        }
        val bottomLiftToggleContinuousVoice: () -> Unit = {
            onHapticFeedback?.invoke()
            toggleContinuousVoiceInput()
        }
        val bottomLiftHideKeyboard: () -> Unit = {
            onHapticFeedback?.invoke()
            callbacks.onHideKeyboard?.invoke()
        }

        if (state.isFloatingVoicePad) {
            FloatingVoicePad(
                isVoiceMode = state.isVoiceMode,
                windowShown = windowShown,
                awakeSessionId = state.inputSessionId,
                voiceContinuousSession = state.voiceContinuousSession,
                voiceRecognitionState = state.voiceRecognitionState,
                voiceModelLoading = state.voiceModelLoading,
                voiceAmplitudeProvider = { voiceAmplitudeState.value },
                voiceNotice = state.voiceNotice,
                enterKeyText = state.enterKeyText,
                isDarkTheme = state.isDarkTheme,
                keyboardBackground = visuals.themeScheme.keyboardBackground,
                cardBgColor = visuals.keyboardBgColor,
                keyBgColor = visuals.keyBgColor,
                specialKeyBgColor = visuals.specialKeyBgColor,
                enterKeyBgColor = visuals.enterKeyBgColor,
                keyTextColor = visuals.keyTextColor,
                specialKeyTextColor = visuals.specialKeyTextColor,
                accentColor = visuals.accentColor,
                minBottomDp = state.floatingMinOffsetY,
                onKeyPress = { key -> callbacks.onKeyPress(key, false) },
                onKeyPressDown = { key -> callbacks.onKeyPressDown?.invoke(key) },
                onKeyPressRelease = { key -> callbacks.onKeyRelease?.invoke(key) },
                onVoiceSend = {
                    callbacks.onToolbarEditingAction?.invoke("send")
                        ?: callbacks.onKeyPress("enter", false)
                },
                onNewline = {
                    callbacks.onToolbarEditingAction?.invoke("newline")
                        ?: callbacks.onCommitText?.invoke("\n")
                },
                onCommitText = { text -> callbacks.onCommitText?.invoke(text) },
                onVoiceStickyToggle = { callbacks.onVoiceStickyToggle?.invoke() },
                onVoiceHoldStart = { callbacks.onVoiceHoldStart?.invoke() },
                onVoiceHoldEnd = { autoSend ->
                    callbacks.onVoiceHoldEndAutoSend?.invoke(autoSend)
                        ?: callbacks.onVoiceHoldEnd?.invoke()
                },
                onVoiceHoldCancel = { callbacks.onVoiceHoldCancel?.invoke() },
                onVoiceContinuousToggle = {
                    callbacks.onFloatingVoicePadContinuousToggle?.invoke()
                        ?: callbacks.onVoiceStickyToggle?.invoke()
                },
                onExitToKeyboard = { callbacks.onFloatingVoicePadChange?.invoke(false) },
                onHideKeyboard = { callbacks.onHideKeyboard?.invoke() },
                onOpenVoiceSettings = {
                    val entry = com.kingzcheung.xime.ui.settings.menuSettingsEntry(
                        ToolbarButtonItem.Builtin(ToolbarButton.VOICE_PAD),
                    )
                    if (entry != null) {
                        com.kingzcheung.xime.ui.settings.SettingsSearchFocus.open(entry)
                        callbacks.onSettingsPage?.invoke(entry.target)
                    } else {
                        callbacks.onSettingsPage?.invoke(com.kingzcheung.xime.ui.settings.SettingsRoutes.SpeechToText)
                    }
                },
                onTouchRegionsChanged = { rects ->
                    callbacks.onFloatingVoicePadTouchRegionsChanged?.invoke(rects)
                },
            )
        } else {
    FloatingKeyboardContainer(
        isFloatingMode = state.isFloatingMode,
        opacity = keyboardLayerOpacity,
        scaleFactor = floatScaleFactor,
        // KeyButton already fits text to the actual key bounds; do not shrink it again against the tablet screen.
        fontScaleFactor = 1f,
        offsetX = state.floatingOffsetX,
        offsetY = state.floatingOffsetY,
        minOffsetY = state.floatingMinOffsetY,
        availableHeightDp = state.floatingScreenHeightDp,
        // A floating card holds the search results and bar above its keys; without them in its height
        // the results squeezed the keys.
        contentHeightDp = state.keyboardHeightDp + clipboardSearchExtraHeight(
            state.isFloatingMode && state.clipboardSearchVisible, state.clipboardSearchResultsHeight,
            state.clipboardSearchInline),
        temporaryExtraHeightDp = clipboardSearchExtraHeight(
            state.isFloatingMode && state.clipboardSearchVisible, state.clipboardSearchResultsHeight,
            state.clipboardSearchInline),
        bottomContentPaddingDp = renderedBottomPaddingDp,
        bottomKeyClearance = floatingBottomClearance,
        fixedWidthDp = state.fixedWidthDp,
        fixedOffsetX = state.fixedOffsetX,
        resolvedWidthDp = state.keyboardWidthDp,
        dockTarget = dockTarget,
        backgroundColor = visuals.keyboardBgColor,
        dragIndicatorColor = visuals.floatingDragIndicatorColor,
        onDrag = { dx, dy -> callbacks.onFloatingKeyboardDrag?.invoke(dx, dy) },
        onDragEnd = { callbacks.onFloatingKeyboardDragEnd?.invoke() },
        onDragStateChange = onFloatingDragStateChange,
        onDock = { callbacks.onFloatingModeChange?.invoke(false) },
        // 固定键盘顶边的把手：往上拉变悬浮，和工具栏「悬浮」同一个切换。平板都有；手机上卡片比屏幕窄时也有
        // （横屏收窄居中、两边露出应用，看着就像悬浮，用户往上拽就该真的变悬浮，GitHub #155 等好几人当成悬浮）。
        onUndock = callbacks.onFloatingModeChange?.takeIf {
            val configuration = LocalConfiguration.current
            val cardWidthDp = state.keyboardWidthDp.takeIf { w -> w > 0 }
                ?: resolvedFixedKeyboardWidth(configuration.screenWidthDp, state.fixedWidthDp)
            !state.isFloatingMode && !resizeActive && !state.isHandwritingMode &&
                LocalClipboardPanelExpansion.current == null &&
                (configuration.smallestScreenWidthDp >= 600 || cardWidthDp < configuration.screenWidthDp - 1)
        }?.let { change -> { change(true) } },
        rotationDegrees = state.floatingRotation,
        previewRotationState = if (resizeActive && state.isFloatingMode) resizeRotation else null,
        previewRectState = if (resizeActive && resizeViewportReady) resizePreviewRect else null,
        livePreviewRectState = if (resizeActive && resizeViewportReady) liveResizePreviewRect else null,
        externalDragging = resizeActive && resizeDraggingState.value,
        onCardPositioned = { l, t, r, b ->
            val h = (b - t).toFloat()
            if (h > 0f && measuredCardHeightPx != h) measuredCardHeightPx = h
            onCardPositioned(l, t, r, b)
        },
        // 普通悬浮：亮着的四角角标拖动即调大小，点一下打开调节界面。剪贴板搜索临时撑高卡片时不调。
        onCornerResize = callbacks.onFloatingKeyboardResize?.takeIf {
            state.isFloatingMode && !resizeActive && !state.clipboardSearchVisible && !state.handwritingExpanded
        }?.let { save -> { g: ResizeGeometry -> save(g.widthDp, g.heightDp, g.horizontalOffsetDp, g.bottomOffsetDp) } },
        cornerResizeAspect = KeyboardAspectLimits.forLayout(state.inputProfile.layout.kind),
        cornerResizeHeightOnly = inputPreferences.splitKeyboardEnabled &&
            supportsSplitKeyboard(state.currentSchemaId, state.isAsciiMode),
        onCornerTap = callbacks.onKeyboardResize,
        onCornerHandlesPositioned = onCornerHandlesPositioned,
        sidesFilled = inputPreferences.fillBlankAreas && !state.handwritingExpanded,
        topOverhangDp = if (state.handwritingExpanded || resizeActive || inSettingsPreview) 0 else topOverhangDp,
        behindOverhangOverlay = if (!state.handwritingExpanded && !resizeActive && !inSettingsPreview &&
            !candidatePageExpanded && !overlayVisible && page is KeyboardPage.Main &&
            customKeyStyle.activeStickers().any { it.behindKeys && it.allowTopOverhang }
        ) {
            { cardW, cardH, overhangPx ->
                StudioStickerLayer(
                    stickers = customKeyStyle.activeStickers().filter { it.behindKeys && it.allowTopOverhang },
                    cardWidthPx = cardW,
                    cardHeightPx = cardH,
                    topOverhangPx = overhangPx,
                    clipTopBandOnly = true,
                )
            }
        } else null,
        frontOverhangOverlay = if (!state.handwritingExpanded && !resizeActive && !inSettingsPreview &&
            !candidatePageExpanded && !overlayVisible && page is KeyboardPage.Main &&
            customKeyStyle.activeStickers().any { !it.behindKeys && it.allowTopOverhang }
        ) {
            { cardW, cardH, overhangPx ->
                StudioStickerLayer(
                    stickers = customKeyStyle.activeStickers().filter { !it.behindKeys && it.allowTopOverhang },
                    cardWidthPx = cardW,
                    cardHeightPx = cardH,
                    topOverhangPx = overhangPx,
                    clipTopBandOnly = false,
                )
            }
        } else null,
    ) {
        // 候选栏随键盘半速放大：按卡片实际尺寸算，调节尺寸时跟着预览走；剪贴板上拉和搜索时卡片临时变高，不跟。
        // 必须用剪贴板收起基准高作为 remember key，否则开始拖动时 state.keyboardHeightDp 跳到最大展开高度
        // 会导致 ScaledCandidateBar 重写 LocalDensity，既让工具栏缩放挤压，又触发 pointerInput 重置弹回。
        val barScaleFrozen = LocalClipboardPanelExpansion.current != null || state.clipboardSearchVisible
        val stableBarHeightDp = LocalClipboardPanelExpansion.current?.collapsedHeight ?: state.keyboardHeightDp
        val candidateBarScaleState = remember(state.isFloatingMode, state.keyboardWidthDp, stableBarHeightDp, resizeActive) {
            mutableFloatStateOf(candidateBarScale(
                (if (state.isFloatingMode) cardWidthDp else state.keyboardWidthDp.takeIf { it > 0 }
                    ?: state.fixedWidthDp.takeIf { it > 0 } ?: screenW).toFloat(),
                stableBarHeightDp.toFloat()))
        }
        // 候选栏上面那一截的高度（翻译栏、工具面板、剪贴板搜索、拼音编辑条）；菜单等面板据此让开工具栏，见 belowCandidateBar。
        val aboveCandidateBarPx = remember { mutableIntStateOf(0) }
        val zeroAboveCandidateBarPx = remember { mutableIntStateOf(0) }
        val hasPanelAboveCandidateBar = (state.showQuickSendForm && state.quickSendEditingEnglishWord == null) ||
            (state.toolPanelVisible && state.toolPanelDisplay != "PASSIVE") ||
            state.clipboardSearchVisible
        val candidateStrokeInk = remember { androidx.compose.runtime.mutableStateListOf<com.kingzcheung.xime.handwriting.StrokePoint>() }
        var candidateStrokeRoot by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        val candidateStrokeInkColor = com.kingzcheung.xime.handwriting.rememberHandwritingInk(visuals.keyboardBgColor)
        fun updateCandidateStrokeInk(point: androidx.compose.ui.geometry.Offset?) {
            if (point == null) candidateStrokeInk.clear()
            else (point - candidateStrokeRoot).let { candidateStrokeInk.add(com.kingzcheung.xime.handwriting.StrokePoint(it.x, it.y)) }
        }
        val backgroundBleed = LocalFloatingBackgroundBleed.current?.takeIf { state.isFloatingMode }
        val bleedPx = if (visuals.contentPaint != null) backgroundBleed?.px ?: 0 else 0
        SideEffect { backgroundBleed?.consumed = visuals.contentPaint != null }
        Box(modifier = Modifier.fillMaxSize().then(contentModifier)
            .then(if (visuals.contentPaint == null) Modifier else Modifier.bleedBottomOut(bleedPx).then(visuals.contentPaint).bleedBottomIn(bleedPx))
            .inlineQuickActionGestures(inlineEditor)
            .onGloballyPositioned {
                hints.overlayRootCoordinates = it
                candidateStrokeRoot = it.localToRoot(androidx.compose.ui.geometry.Offset.Zero)
            }
            .drawWithContent {
                drawContent()
                renderStrokes(emptyList(), candidateStrokeInk, candidateStrokeInkColor, transparentPaper = true)
            }.onSizeChanged { size ->
            if (!barScaleFrozen && size.width > 0 && size.height > 0) {
                candidateBarScaleState.floatValue = candidateBarScale(size.width / resizeControlDensity.density,
                    size.height / resizeControlDensity.density - renderedBottomPaddingDp)
            }
        }) {
        if (backgroundMotion != null && backgroundImageSlot != null) {
            KeyboardBackgroundMotionLayer(backgroundImageSlot, backgroundMotion, splitKeyboardGap,
                glass = inputPreferences.frostedGlass.enabled, bleedPx = bleedPx)
        }
        val showStickersHere = !state.handwritingExpanded && !resizeActive && !inSettingsPreview &&
            !candidatePageExpanded && !overlayVisible && page is KeyboardPage.Main
        val stickerBottomInsetPx = with(LocalDensity.current) { renderedBottomPaddingDp.coerceAtLeast(0).dp.toPx() }
        val activeStickers = if (showStickersHere) customKeyStyle.activeStickers() else emptyList()
        val behindStickers = activeStickers.filter { it.behindKeys }
        if (behindStickers.isNotEmpty()) {
            StudioStickerLayer(stickers = behindStickers, bottomInsetPx = stickerBottomInsetPx)
        }
        // 长按候选删除自造词：确认覆盖层状态（键盘视图内渲染，不弹独立
        // 窗口——焦点型弹窗会抢焦点导致 IME 被系统收起）
        // 长按删除待确认项：词文本 + 确认后执行（候选栏/展开页共用同一确认覆盖层）
        // 换输入框、关掉再打开键盘或候选变化后，未确认的删除自动取消，避免回来后误点。
        var deletePending by remember(state.inputSessionId) { mutableStateOf<DeletePendingWord?>(null) }
        // 候选变化就取消待确认的删除。用观察代替把候选状态当 remember 的 key：在这一层读候选状态，
        // 每按一个键都会让整块键盘重组（1.12.36 实测每键约 30 帧）。
        LaunchedEffect(state.inputSessionId) {
            snapshotFlow { Triple(candidateState.value.engineRevision, candidateState.value.inputText, candidateState.value.pendingEnglishText) }
                .drop(1).collect { deletePending = null }
        }
        var preeditEditSession by remember(state.inputSessionId, state.currentSchemaId, state.isAsciiMode) {
            mutableStateOf<com.kingzcheung.xime.rime.PinyinEditSession?>(null)
        }
        val strokeTable = rememberCandidateStrokeTable()
        var strokeCode by remember { mutableStateOf("") }
        var strokeWindow by remember { mutableStateOf(false) }
        var strokeDrawing by remember { mutableStateOf(false) }
        var strokeDragActive by remember { mutableStateOf(false) }
        var strokeDeleteTouchLocked by remember { mutableStateOf(false) }
        var strokeRevision by remember { mutableIntStateOf(0) }
        fun clearCandidateStroke() { strokeCode = ""; strokeWindow = false }
        fun popCandidateStroke(): Boolean {
            if (strokeDeleteTouchLocked) return true
            if (strokeCode.isEmpty()) return false
            strokeCode = strokeCode.dropLast(1)
            if (strokeCode.isEmpty()) {
                strokeWindow = false
                strokeDeleteTouchLocked = true
            }
            return true
        }
        fun addCandidateStroke(code: Char) {
            if (strokeTable == null) return
            strokeCode += code
            if (!inputPreferences.expandedGridStrokeFilter) strokeWindow = true
            strokeRevision++
        }
        LaunchedEffect(strokeRevision, strokeDrawing, inputPreferences.expandedGridStrokeFilter) {
            if (inputPreferences.expandedGridStrokeFilter) {
                strokeWindow = false
            } else if (strokeWindow && !strokeDrawing) {
                kotlinx.coroutines.delay(1000)
                strokeWindow = false
            }
        }
        var wasCandidateExpanded by remember { mutableStateOf(candidatePageExpanded) }
        LaunchedEffect(candidatePageExpanded) {
            if (wasCandidateExpanded && !candidatePageExpanded) strokeWindow = false
            wasCandidateExpanded = candidatePageExpanded
        }
        LaunchedEffect(state.inputSessionId, state.currentSchemaId) {
            strokeCode = ""; strokeWindow = false
        }
        LaunchedEffect(state.inputSessionId) {
            snapshotFlow { candidateState.value.inputText to candidateState.value.associationCandidates }
                .drop(1).collect { if (!strokeDragActive) { strokeCode = ""; strokeWindow = false } }
        }
        var sentenceEdit by remember(state.inputSessionId, state.currentSchemaId, state.isAsciiMode) {
            mutableStateOf<com.kingzcheung.xime.service.SentenceEditSession?>(null)
        }
        // 拖选范围只给拼音条读：把 State 本身交下去，拖动每换一个字只重绘拼音条，不重绘整块键盘（1.15.100 放大镜卡）。
        val sentenceDragOwnerState = remember { mutableStateOf<com.kingzcheung.xime.service.SentenceEditSession?>(null) }
        val preeditSyllableHighlightState = remember { mutableStateOf<PreeditSyllableHighlight?>(null) }
        var sentenceDragOwner by sentenceDragOwnerState
        var sentenceDragRange by remember { mutableStateOf<Pair<Int, Int>?>(null) }
        var sentenceDragRequest by remember { mutableIntStateOf(0) }
        var sentenceDragLoading by remember { mutableStateOf(false) }
        fun showSentenceDrag(owner: com.kingzcheung.xime.service.SentenceEditSession) {
            val range = sentenceDragRange ?: return
            val current = candidateState.value
            if (current.engineRevision != owner.snapshot.revision || current.candidates.firstOrNull() != owner.snapshot.sentence ||
                range.first < 0 || range.first >= range.second || range.second >= owner.snapshot.boundaries.size) return
            val next = owner.copy(start = range.first, end = range.second)
            sentenceDragOwner = next
            callbacks.onSentenceDragPreview?.invoke(next)
        }
        fun updateSentenceDrag(start: Int, end: Int, revision: Long) {
            sentenceDragRange = start to end
            val owner = sentenceDragOwner
            if (owner != null) { showSentenceDrag(owner); return }
            if (sentenceDragLoading) return
            sentenceDragLoading = true
            val request = ++sentenceDragRequest
            callbacks.onOpenSentenceEdit?.invoke(start, end, revision) { result ->
                if (request == sentenceDragRequest) {
                    sentenceDragLoading = false
                    if (result != null && sentenceDragRange != null) showSentenceDrag(result)
                }
            } ?: run { sentenceDragLoading = false }
        }
        fun endSentenceDrag() {
            sentenceDragRequest++
            sentenceDragLoading = false
            sentenceDragRange = null
            sentenceDragOwner = null
            callbacks.onSentenceDragPreview?.invoke(null)
        }
        var sentenceCode by remember { mutableStateOf("") }
        var sentenceCodeGlideFlags by remember { mutableStateOf<List<Boolean>>(emptyList()) }
        var sentenceConfirmedGlideFlags by remember { mutableStateOf<List<List<Boolean>>>(emptyList()) }
        var sentenceCodeGlideSpans by remember { mutableStateOf<List<SentenceGlideSpan>>(emptyList()) }
        var sentenceConfirmedGlideSpans by remember { mutableStateOf<List<List<SentenceGlideSpan>>>(emptyList()) }
        var sentenceAutoSeps by remember { mutableStateOf<Set<Int>>(emptySet()) }
        var sentenceConfirmedAutoSeps by remember { mutableStateOf<List<Set<Int>>>(emptyList()) }
        var sentenceWord by remember { mutableStateOf("") }
        var sentenceWordCode by remember { mutableStateOf("") }
        var sentencePendingConfirmCommit by remember { mutableStateOf<Boolean?>(null) }
        var triggerPendingSentenceConfirm: ((Boolean) -> Unit)? = null
        var sentenceConfirmed by remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>()) }
        /** 与 sentenceConfirmed 一一对应：记录选词时被 trimStart('\'') 吃掉的段间分隔符，按删除回退时完整还原，防止编码与音节偏移错位。 */
        var sentenceConfirmedSeparators by remember { mutableStateOf<List<String>>(emptyList()) }
        LaunchedEffect(sentenceEdit, sentenceCode) { clearCandidateStroke() }
        var sentenceWords by remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>()) }
        var sentenceWordsCode by remember { mutableStateOf<String?>(null) }
        var sentenceWordsSelection by remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.PinyinSyllableOption>()) }
        var sentenceOptions by remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.PinyinSyllableOption>()) }
        var sentenceSelected by remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.PinyinSyllableOption>()) }
        var sentenceChoicesCode by remember { mutableStateOf("") }
        var sentenceReplaceOnType by remember { mutableStateOf(false) }
        var sentenceJustSelected by remember { mutableStateOf(false) }
        var sentenceRequest by remember { mutableIntStateOf(0) }
        var sentenceApplying by remember { mutableStateOf(false) }
        fun sentenceReplacement(owner: com.kingzcheung.xime.service.SentenceEditSession): String =
            if (sentenceConfirmed.isNotEmpty()) sentenceConfirmed.joinToString("") { it.text } + sentenceWord
            else if (sentenceCode.isEmpty()) "" else sentenceWord.ifEmpty {
                if (sentenceCode == owner.originalCode) owner.originalWord else ""
            }
        val sentenceContext = LocalContext.current
        fun refreshSentenceWords(owner: com.kingzcheung.xime.service.SentenceEditSession) {
            val code = sentenceCode
            if (sentenceChoicesCode != code) {
                sentenceChoicesCode = code
                sentenceSelected = emptyList()
            }
            val selected = sentenceSelected
            val request = ++sentenceRequest
            callbacks.onSentenceCandidates?.invoke(owner, code, selected, sentenceConfirmed.joinToString("") { it.code }) { result ->
                if (sentenceEdit === owner && request == sentenceRequest) {
                    sentenceWords = result.words
                    sentenceWordsCode = code
                    sentenceWordsSelection = selected
                    sentenceOptions = if (sentenceChoicesCode == code) stabilizeOptionOrder(sentenceOptions, result.options) else result.options
                    if (code != owner.originalCode || selected.isNotEmpty()) {
                        val preferred = result.words.firstOrNull { it.code == code } ?: result.words.firstOrNull()
                        sentenceWord = preferred?.text.orEmpty()
                        sentenceWordCode = preferred?.code.orEmpty()
                    } else if (sentenceWordCode.isEmpty()) {
                        // 删掉编码再重新输入回原编码时，恢复原词与原码，防止回车/确认失效。
                        sentenceWord = owner.originalWord
                        sentenceWordCode = owner.originalCode
                    }
                    val pendingCommit = sentencePendingConfirmCommit
                    if (pendingCommit != null) {
                        sentencePendingConfirmCommit = null
                        triggerPendingSentenceConfirm?.invoke(pendingCommit)
                    }
                }
            }
        }
        fun sentenceFlagsToRanges(flags: List<Boolean>, text: String): List<IntRange> {
            if (text.isEmpty() || flags.isEmpty()) return emptyList()
            val len = minOf(flags.size, text.length)
            val underlined = BooleanArray(len) { i -> flags[i] }
            // 两个滑行字母之间的隔音符并入同一段下划线，避免单个词内断线。
            for (i in 1 until len - 1) {
                if (!text[i].isLetterOrDigit() && underlined[i - 1] && underlined[i + 1]) {
                    underlined[i] = true
                }
            }
            val ranges = ArrayList<IntRange>()
            var start = -1
            for (i in underlined.indices) {
                if (underlined[i] && start < 0) start = i
                else if (!underlined[i] && start >= 0) {
                    ranges.add(start until i)
                    start = -1
                }
            }
            if (start >= 0) ranges.add(start until len)
            return ranges
        }
        fun originalSentenceGlideFlags(
            owner: com.kingzcheung.xime.service.SentenceEditSession,
            baseDisplay: String,
            baseRanges: List<IntRange>,
        ): List<Boolean> {
            val code = owner.originalCode
            if (code.isEmpty() || baseRanges.isEmpty() || baseDisplay.isEmpty()) return List(code.length) { false }
            val sel = owner.displaySelection(baseDisplay) ?: return List(code.length) { false }
            val selText = baseDisplay.substring(sel.first, sel.last + 1)
            val letterUnderlined = ArrayList<Boolean>()
            for (i in sel.first..sel.last) {
                val ch = baseDisplay[i]
                if (ch.isLetterOrDigit()) {
                    letterUnderlined.add(baseRanges.any { i in it })
                }
            }
            if (letterUnderlined.isEmpty()) return List(code.length) { false }
            var li = 0
            return List(code.length) { idx ->
                val ch = code[idx]
                if (ch.isLetterOrDigit()) {
                    val u = if (li < letterUnderlined.size) letterUnderlined[li] else letterUnderlined.last()
                    li++
                    u
                } else false
            }
        }
        fun closeSentenceEdit(restorePreview: Boolean = true) {
            clearCandidateStroke()
            sentenceEdit?.let { callbacks.onEndSentencePreview?.invoke(it, restorePreview) }
            sentenceEdit = null
            callbacks.onSentenceHorizontalDelete = null
            sentenceWords = emptyList()
            sentenceWordsCode = null
            sentenceWordsSelection = emptyList()
            sentenceConfirmed = emptyList()
            sentenceConfirmedSeparators = emptyList()
            sentenceCodeGlideFlags = emptyList()
            sentenceConfirmedGlideFlags = emptyList()
            sentenceCodeGlideSpans = emptyList()
            sentenceConfirmedGlideSpans = emptyList()
            sentenceAutoSeps = emptySet()
            sentenceConfirmedAutoSeps = emptyList()
            sentencePendingConfirmCommit = null
            sentenceOptions = emptyList()
            sentenceSelected = emptyList()
            sentenceChoicesCode = ""
            sentenceJustSelected = false
            sentenceRequest++
            sentenceApplying = false
        }
        fun previewSentenceCode(owner: com.kingzcheung.xime.service.SentenceEditSession) {
            val combinedCode = sentenceConfirmed.joinToString("") { it.code } + sentenceCode
            val combinedFlags = sentenceConfirmedGlideFlags.flatten() + sentenceCodeGlideFlags
            callbacks.onSentencePreview?.invoke(owner, combinedCode, sentenceFlagsToRanges(combinedFlags, combinedCode))
        }
        fun finishSentenceEdit(commit: Boolean, segments: List<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>) {
            val owner = sentenceEdit ?: return
            if (sentenceApplying) return
            val code = segments.joinToString("") { it.code }
            val word = segments.joinToString("") { it.text }
            if (code == owner.originalCode && word == owner.originalWord) {
                closeSentenceEdit()
                viewModel.setCandidatePageExpanded(false)
                if (commit) callbacks.onCandidateSelect(0)
                return
            }
            sentenceApplying = true
            callbacks.onApplySentenceEdit?.invoke(owner, segments, commit) { success ->
                if (sentenceEdit === owner) {
                    sentenceApplying = false
                    if (success) { closeSentenceEdit(restorePreview = false); viewModel.setCandidatePageExpanded(false) }
                    else android.widget.Toast.makeText(sentenceContext, "选词状态已变化，请重试", android.widget.Toast.LENGTH_SHORT).show()
                }
            } ?: run { sentenceApplying = false }
        }
        fun selectSentenceCandidate(candidate: com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate, commit: Boolean = false) {
            val owner = sentenceEdit ?: return
            if (sentenceApplying || candidate.code.isEmpty() || !sentenceCode.startsWith(candidate.code)) return
            clearCandidateStroke()
            val segments = sentenceConfirmed + candidate
            val rawRest = sentenceCode.drop(candidate.code.length)
            val remaining = rawRest.trimStart('\'')
            val strippedSep = rawRest.take(rawRest.length - remaining.length)
            if (remaining.isEmpty()) {
                finishSentenceEdit(commit, segments)
            } else {
                val previousWord = sentenceWord
                val originalSuffix = owner.originalRemainingStart(remaining, segments.joinToString("") { it.code })
                    ?.let { owner.snapshot.sentence.substring(it, owner.end) }.orEmpty()
                val consumed = sentenceCode.length - remaining.length
                val takenFlags = sentenceCodeGlideFlags.take(candidate.code.length).let {
                    if (it.size == candidate.code.length) it else it + List(candidate.code.length - it.size) { false }
                }
                val remFlags = sentenceCodeGlideFlags.drop(consumed).take(remaining.length).let {
                    if (it.size == remaining.length) it else it + List(remaining.length - it.size) { false }
                }
                val takenSpans = sentenceCodeGlideSpans.filter { it.end <= candidate.code.length }
                val remSpans = sentenceCodeGlideSpans.filter { it.removeStart >= consumed }
                    .map { SentenceGlideSpan(it.removeStart - consumed, it.end - consumed) }
                val takenAutoSeps = sentenceAutoSeps.filterTo(HashSet()) { it < candidate.code.length }
                val remAutoSeps = sentenceAutoSeps.mapNotNullTo(HashSet()) { if (it >= consumed) it - consumed else null }
                sentenceSelected = remainingSentenceSyllables(sentenceSelected, consumed)
                sentenceChoicesCode = remaining
                sentenceConfirmed = segments
                sentenceConfirmedSeparators = sentenceConfirmedSeparators + strippedSep
                sentenceConfirmedGlideFlags = sentenceConfirmedGlideFlags + listOf(takenFlags)
                sentenceCodeGlideFlags = remFlags
                sentenceConfirmedGlideSpans = sentenceConfirmedGlideSpans + listOf(takenSpans)
                sentenceCodeGlideSpans = remSpans
                sentenceConfirmedAutoSeps = sentenceConfirmedAutoSeps + listOf(takenAutoSeps)
                sentenceAutoSeps = remAutoSeps
                sentenceJustSelected = true
                sentenceCode = remaining
                sentenceWord = if (previousWord.startsWith(candidate.text)) previousWord.drop(candidate.text.length) else originalSuffix
                sentenceWordCode = ""
                sentencePendingConfirmCommit = null
                sentenceReplaceOnType = false
                previewSentenceCode(owner)
                refreshSentenceWords(owner)
            }
        }
        fun applySentenceEdit(commit: Boolean) {
            val owner = sentenceEdit ?: return
            if (sentenceApplying) return
            if (sentenceCode.isEmpty()) {
                sentencePendingConfirmCommit = null
                finishSentenceEdit(commit, sentenceConfirmed)
            } else {
                val queryReady = sentenceWordsCode == sentenceCode && sentenceWordsSelection == sentenceSelected
                if (!queryReady) {
                    // 异步查词尚未返回当前编码的结果：挂起一次确认意图，回包后只消费一次，不吞键也不混用旧词。
                    sentencePendingConfirmCommit = commit
                    return
                }
                sentencePendingConfirmCommit = null
                val (word, wordCode) = if (sentenceWord.isNotEmpty() && sentenceWordCode.isNotEmpty()) {
                    sentenceWord to sentenceWordCode
                } else if (sentenceConfirmed.isEmpty() && sentenceCode == owner.originalCode && sentenceSelected.isEmpty()) {
                    owner.originalWord to owner.originalCode
                } else {
                    "" to ""
                }
                if (word.isNotEmpty() && wordCode.isNotEmpty()) {
                    selectSentenceCandidate(
                        sentenceWords.firstOrNull { it.text == word && it.code == wordCode }
                            ?: com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate(word, wordCode), commit)
                }
            }
        }
        triggerPendingSentenceConfirm = ::applySentenceEdit
        var preeditRequest by remember(state.inputSessionId, state.currentSchemaId) { mutableIntStateOf(0) }
        var preeditFrame by remember { mutableStateOf<com.kingzcheung.xime.rime.PinyinEditSession?>(null) }
        var preeditOpening by remember(state.inputSessionId, state.currentSchemaId, state.isAsciiMode) { mutableStateOf(false) }
        val pendingPreeditMoves = remember(state.inputSessionId, state.currentSchemaId, state.isAsciiMode) { mutableListOf<String>() }
        fun editPreedit(key: String? = null, caret: Int? = null, text: String? = null) {
            val owner = preeditEditSession ?: return
            callbacks.onLivePreeditEdit?.invoke(owner, key, caret, text) { next ->
                if (owner.isActive() && preeditEditSession === owner) {
                    preeditFrame = next
                    if (next == null || next.text.isEmpty()) { preeditEditSession = null; preeditFrame = null; preeditRequest++ }
                }
            }
        }
        fun closePreeditEditor() {
            // Queued keystrokes must finish before a following commit/candidate event.
            // Ownership checks still reject work after a host or schema change.
            preeditEditSession = null
            callbacks.onPreeditKeyInput = null
            callbacks.onDismissPreeditEditor = null
            callbacks.onExitPreeditEditor = null
            preeditFrame = null
            preeditOpening = false
            pendingPreeditMoves.clear()
            preeditRequest++
        }
        // 点 ×、返回键主动退出编辑条：先把光标归回编码末尾再关闭，防止光标滞留在编码中间。
        fun exitPreeditEditor() {
            if (preeditEditSession != null) editPreedit(key = "preedit_cursor:end")
            closePreeditEditor()
        }
        fun openPreeditEditor(initialLetters: Int? = null) {
            val open = callbacks.onOpenPreeditEditor ?: return
            if (preeditOpening) return
            preeditOpening = true
            val request = ++preeditRequest
            open(initialLetters) { session ->
                if (request == preeditRequest) {
                    preeditOpening = false
                    preeditEditSession = session
                    preeditFrame = session
                    val moves = pendingPreeditMoves.toList()
                    pendingPreeditMoves.clear()
                    if (session != null) {
                        viewModel.setCandidatePageExpanded(false)
                        moves.forEach { editPreedit(key = it) }
                    }
                }
            }
        }
        fun commitFirstStrokeCandidate(clearOnNoMatch: Boolean = false): Boolean {
            val table = strokeTable ?: return false
            if (strokeCode.isEmpty()) return false
            val cs = candidateState.value

            if (sentenceEdit != null) {
                clearCandidateStroke()
                applySentenceEdit(true)
                return true
            }

            val expandedDataMode = (candidatePageExpanded || candidateStripExtended) && cs.expandedCandidatesLoaded
            if (expandedDataMode && !cs.showsCalculator) {
                val isSingleChar = viewModel.singleCharFilter.value
                val matched = cs.expandedCandidates.withIndex().firstOrNull { (_, c) ->
                    (!isSingleChar || c.text.isSingleCharacter()) && table.matches(c.text, strokeCode)
                }
                if (matched != null) {
                    clearCandidateStroke()
                    closePreeditEditor()
                    if (candidatePageExpanded) viewModel.setCandidatePageExpanded(false)
                    (callbacks.onGlobalCandidateSelectWithoutFeedback ?: callbacks.onGlobalCandidateSelect)?.invoke(matched.index)
                        ?: (callbacks.onCandidateSelectWithoutFeedback ?: callbacks.onCandidateSelect).invoke(matched.index)
                    return true
                }
            } else if (cs.candidates.isNotEmpty()) {
                val matchedIndex = cs.candidates.indices.firstOrNull { i ->
                    table.matches(cs.candidates[i], strokeCode)
                }
                if (matchedIndex != null) {
                    clearCandidateStroke()
                    closePreeditEditor()
                    if (candidatePageExpanded) viewModel.setCandidatePageExpanded(false)
                    (callbacks.onCandidateSelectWithoutFeedback ?: callbacks.onCandidateSelect).invoke(matchedIndex)
                    return true
                }
            } else if (cs.associationCandidates.isNotEmpty()) {
                val matchedAssocIndex = cs.associationCandidates.indices.firstOrNull { i ->
                    table.matches(cs.associationCandidates[i], strokeCode)
                }
                if (matchedAssocIndex != null) {
                    clearCandidateStroke()
                    closePreeditEditor()
                    if (candidatePageExpanded) viewModel.setCandidatePageExpanded(false)
                    callbacks.onAssociationSelect?.invoke(matchedAssocIndex)
                    return true
                }
            }
            if (clearOnNoMatch) {
                clearCandidateStroke()
                return false
            }
            // 笔画筛选激活但当前无候选匹配：吞掉空格，防止意外上屏筛选前的默认第 0 候选
            return true
        }
        SideEffect {
            callbacks.onSentenceHorizontalDelete = if (sentenceEdit != null) ({
                if (sentenceEdit != null) callbacks.onPreeditKeyInput?.invoke("clear_composition")
            }) else null
            callbacks.onCommitFirstStrokeCandidateForSymbol =
                if (strokeCode.isNotEmpty() && strokeTable != null && !state.isAsciiMode && sentenceEdit == null) {
                    { commitFirstStrokeCandidate(clearOnNoMatch = true) }
                } else null
            callbacks.onPreeditCursorMove = { key ->
                when {
                    state.quickSendFormFocused || state.toolPanelInputFocused -> false
                    sentenceEdit != null -> false
                    preeditEditSession != null -> { editPreedit(key = key); true }
                    !state.isAsciiMode && state.inputProfile.capabilities.editablePinyin &&
                        callbacks.onOpenPreeditEditor != null &&
                        (preeditOpening || candidateState.value.isComposing || candidateState.value.inputText.isNotEmpty()) -> {
                        // Opening is asynchronous. Retain every step, and never leak it to
                        // the host even if this composition cannot currently be edited.
                        pendingPreeditMoves.add(key)
                        openPreeditEditor()
                        true
                    }
                    else -> false
                }
            }
            callbacks.onDismissPreeditEditor = when {
                sentenceEdit != null -> ({ closeSentenceEdit(); viewModel.setCandidatePageExpanded(false) })
                preeditEditSession != null || preeditOpening -> ({ closePreeditEditor() })
                else -> null
            }
            callbacks.onExitPreeditEditor = when {
                sentenceEdit != null -> ({ closeSentenceEdit(); viewModel.setCandidatePageExpanded(false) })
                preeditEditSession != null || preeditOpening -> ({ exitPreeditEditor() })
                else -> null
            }
            callbacks.onSentenceGlideCode = if (sentenceEdit != null) ({ glidedCode ->
                val owner = sentenceEdit
                val clean = glidedCode.lowercase().filter { it in 'a'..'z' || it == '\'' }
                if (owner == null || sentenceApplying || clean.isEmpty()) false
                else {
                    val base = if (sentenceReplaceOnType) "" else sentenceCode
                    val baseFlags = if (sentenceReplaceOnType) emptyList() else sentenceCodeGlideFlags
                    val baseSpans = if (sentenceReplaceOnType) emptyList() else sentenceCodeGlideSpans
                    val baseAutoSeps = if (sentenceReplaceOnType) emptySet() else sentenceAutoSeps
                    val sep = if (base.isNotEmpty() && !base.endsWith('\'') && !clean.startsWith('\'')) "'" else ""
                    val sepFlags = if (sep.isNotEmpty()) listOf(false) else emptyList()
                    val isDoublePinyin = state.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN
                    val entries = runCatching { com.kingzcheung.xime.glide.GlideLexicon.pinyin(sentenceContext) }.getOrDefault(emptyList())
                    val pieces = splitSentenceGlideSyllables(clean, isDoublePinyin, entries)
                    val addedSpans = ArrayList<SentenceGlideSpan>(pieces.size)
                    var cursor = base.length + sep.length
                    pieces.forEachIndexed { idx, piece ->
                        val removeStart = if (idx == 0) base.length else cursor
                        cursor += piece.length
                        addedSpans.add(SentenceGlideSpan(removeStart, cursor))
                    }
                    sentenceCode = base + sep + clean
                    sentenceCodeGlideFlags = baseFlags + sepFlags + List(clean.length) { i -> clean[i] != '\'' }
                    sentenceCodeGlideSpans = baseSpans + addedSpans
                    sentenceAutoSeps = if (sep.isNotEmpty()) baseAutoSeps + base.length else baseAutoSeps
                    sentenceJustSelected = false
                    sentenceReplaceOnType = false
                    sentenceWordCode = ""
                    sentencePendingConfirmCommit = null
                    previewSentenceCode(owner)
                    refreshSentenceWords(owner)
                    true
                }
            }) else null
            callbacks.onPreeditKeyInput = if (sentenceEdit != null) ({ key ->
                val owner = sentenceEdit
                val typed = sentenceEditKey(
                    key = key,
                    capability = com.kingzcheung.xime.settings.InputEncodingResolver.resolve(
                        state.inputProfile,
                        state.currentSchemaId,
                    ),
                    asciiMode = state.isAsciiMode,
                )
                when {
                    owner == null -> false
                    sentenceApplying -> true
                    key == "space" || key == "enter" -> { applySentenceEdit(false); true }
                    key == "clear_all" || key == "clear_composition" -> {
                        val atSentenceEnd = owner.end == owner.snapshot.sentence.length
                        if (!viewModel.candidatePageExpanded.value && sentenceCode.isEmpty() && sentenceConfirmed.isEmpty()) {
                            if (atSentenceEnd) {
                                applySentenceEdit(false)
                            } else {
                                // 局部内容已删空且展开页已收起：用剩余原始编码重建未选词输入态后清空，
                                // 既不误清宿主正文，下滑撤回也能恢复局部删除后的未选词编码。
                                sentenceApplying = true
                                callbacks.onPrepareEmptySentenceClear?.invoke(owner) { applied ->
                                    if (sentenceEdit === owner) {
                                        if (applied) {
                                            closeSentenceEdit(restorePreview = false)
                                            callbacks.onPreeditKeyInput = null
                                            callbacks.onKeyPress("clear_composition_undoable", false)
                                        } else sentenceApplying = false
                                    }
                                } ?: run { sentenceApplying = false }
                            }
                        } else {
                            sentenceCode = ""
                            sentenceWord = ""
                            sentenceWordCode = ""
                            sentenceConfirmed = emptyList()
            sentenceConfirmedSeparators = emptyList()
                            sentenceCodeGlideFlags = emptyList()
                            sentenceConfirmedGlideFlags = emptyList()
                            sentenceCodeGlideSpans = emptyList()
                            sentenceConfirmedGlideSpans = emptyList()
                            sentenceAutoSeps = emptySet()
                            sentenceConfirmedAutoSeps = emptyList()
                            sentencePendingConfirmCommit = null
                            sentenceReplaceOnType = false
                            sentenceJustSelected = false
                            if (atSentenceEnd) {
                                if (!callbacks.isDeleteDragging()) viewModel.setCandidatePageExpanded(false)
                                applySentenceEdit(false)
                            } else {
                                previewSentenceCode(owner)
                                refreshSentenceWords(owner)
                                if (!callbacks.isDeleteDragging()) viewModel.setCandidatePageExpanded(false)
                            }
                        }
                        true
                    }
                    key == "delete" -> {
                        if ((sentenceJustSelected || sentenceCode.isEmpty()) && sentenceConfirmed.isNotEmpty()) {
                            val previous = sentenceConfirmed.last()
                            val prevSep = sentenceConfirmedSeparators.lastOrNull().orEmpty()
                            val restoredPrefix = previous.code + prevSep
                            val prefixLength = restoredPrefix.length
                            sentenceSelected = previous.selected + sentenceSelected.map {
                                it.copy(start = it.start + prefixLength, end = it.end + prefixLength)
                            }
                            val prevFlags = sentenceConfirmedGlideFlags.lastOrNull() ?: List(previous.code.length) { false }
                            val prevSepFlags = List(prevSep.length) { false }
                            val prevSpans = sentenceConfirmedGlideSpans.lastOrNull().orEmpty()
                            val prevAutoSeps = sentenceConfirmedAutoSeps.lastOrNull().orEmpty()
                            sentenceCode = restoredPrefix + sentenceCode
                            sentenceChoicesCode = sentenceCode
                            sentenceConfirmed = sentenceConfirmed.dropLast(1)
                            sentenceConfirmedSeparators = sentenceConfirmedSeparators.dropLast(1)
                            sentenceConfirmedGlideFlags = sentenceConfirmedGlideFlags.dropLast(1)
                            sentenceCodeGlideFlags = prevFlags + prevSepFlags + sentenceCodeGlideFlags
                            sentenceConfirmedGlideSpans = sentenceConfirmedGlideSpans.dropLast(1)
                            sentenceCodeGlideSpans = prevSpans + sentenceCodeGlideSpans.map {
                                SentenceGlideSpan(it.removeStart + prefixLength, it.end + prefixLength)
                            }
                            sentenceConfirmedAutoSeps = sentenceConfirmedAutoSeps.dropLast(1)
                            sentenceAutoSeps = prevAutoSeps + sentenceAutoSeps.map { it + prefixLength }
                            sentenceWord = previous.text + sentenceWord
                        } else {
                            // 对齐普通输入的「逐字（按音节）删除中文滑行」开关：开启时遇到滑行音节按整音节删，
                            // 滑行后又点按字母时先逐字母删，删回到滑行末尾自动衔接按音节删。
                            val deleteGlideBySyllable = com.kingzcheung.xime.settings.SettingsPreferences
                                .getPrefsPublic(sentenceContext)
                                .getBoolean(KeyboardInputPreferences.DELETE_CHINESE_GLIDE_CHARACTER_KEY, false)
                            val lastSpan = sentenceCodeGlideSpans.lastOrNull()
                            if (sentenceReplaceOnType) {
                                sentenceCode = ""
                                sentenceCodeGlideFlags = emptyList()
                                sentenceCodeGlideSpans = emptyList()
                                sentenceAutoSeps = emptySet()
                                sentenceWord = ""
                            } else if (deleteGlideBySyllable && lastSpan != null && lastSpan.end == sentenceCode.length) {
                                val cut = lastSpan.removeStart.coerceIn(0, sentenceCode.length)
                                val trimmed = sentenceCode.substring(0, cut)
                                val next = if (trimmed.endsWith('\'') && (trimmed.length - 1) in sentenceAutoSeps) trimmed.dropLast(1) else trimmed
                                sentenceCode = next
                                sentenceCodeGlideFlags = sentenceCodeGlideFlags.take(next.length)
                                sentenceCodeGlideSpans = sentenceCodeGlideSpans.dropLast(1).filter { it.end <= next.length }
                                sentenceAutoSeps = sentenceAutoSeps.filterTo(HashSet()) { it < next.length }
                                if (sentenceCode.isEmpty()) sentenceWord = ""
                            } else {
                                val trimmed = sentenceCode.dropLast(1)
                                // 仅连带删除滑行自动补的分词符，保留用户手动键入的显式 `'`。
                                sentenceCode = if (trimmed.endsWith('\'') && (trimmed.length - 1) in sentenceAutoSeps) trimmed.dropLast(1) else trimmed
                                sentenceCodeGlideFlags = sentenceCodeGlideFlags.take(sentenceCode.length)
                                sentenceCodeGlideSpans = sentenceCodeGlideSpans.filter { it.end <= sentenceCode.length }
                                sentenceAutoSeps = sentenceAutoSeps.filterTo(HashSet()) { it < sentenceCode.length }
                                if (sentenceCode.isEmpty()) sentenceWord = ""
                            }
                        }
                        sentenceJustSelected = false
                        sentenceReplaceOnType = false
                        sentenceWordCode = ""
                        sentencePendingConfirmCommit = null
                        if (sentenceCode.isEmpty() && sentenceConfirmed.isEmpty() && owner.end == owner.snapshot.sentence.length) {
                            // 框选到句尾且删空时直接落地删除并退出局部修改，避免滞留空态导致后续退格/标点/滑行异常。
                            viewModel.setCandidatePageExpanded(false)
                            applySentenceEdit(false)
                        } else {
                            previewSentenceCode(owner)
                            refreshSentenceWords(owner)
                            if (sentenceCode.isEmpty()) viewModel.setCandidatePageExpanded(false)
                        }
                        true
                    }
                    typed != null -> {
                        val baseFlags = if (sentenceReplaceOnType) emptyList() else sentenceCodeGlideFlags
                        if (sentenceReplaceOnType) {
                            sentenceCodeGlideSpans = emptyList()
                            sentenceAutoSeps = emptySet()
                        }
                        sentenceCode = (if (sentenceReplaceOnType) "" else sentenceCode) + typed
                        sentenceCodeGlideFlags = baseFlags + List(typed.length) { false }
                        sentenceJustSelected = false
                        sentenceReplaceOnType = false
                        sentenceWordCode = ""
                        sentencePendingConfirmCommit = null
                        previewSentenceCode(owner)
                        refreshSentenceWords(owner)
                        true
                    }
                    else -> true
                }
            }) else if (preeditEditSession != null) ({ key ->
                val t9 = preeditEditSession?.isT9 == true
                if (key.startsWith("preedit_cursor:")) {
                    editPreedit(key = key); true
                } else if (key == "delete" || key == "'" || key.length == 1 &&
                    (key[0].lowercaseChar() in 'a'..'z' || t9 && key[0] in '1'..'9') ||
                    callbacks.isExternalPreeditKey?.invoke(key) == true ||
                    // 14 键与自建合并键（qw）：挪过光标后接着点，插在光标处（11-13：原来关掉编辑，插到哪、显示什么都乱）。
                    com.kingzcheung.xime.rime.MergedLetterInput.isGroup(
                        key,
                        !state.isAsciiMode,
                        com.kingzcheung.xime.rime.MergedLetterInput.activeGroupsFor(state.inputProfile.layout, state.currentSchemaId),
                    )) {
                    editPreedit(key = key); true
                } else { closePreeditEditor(); false }
            }) else if (strokeCode.isNotEmpty() && strokeTable != null) ({ key ->
                when (key) {
                    "space", " " -> { commitFirstStrokeCandidate(); true }
                    "delete" -> popCandidateStroke()
                    "clear_all", "clear_composition" -> {
                        clearCandidateStroke()
                        strokeDeleteTouchLocked = true
                        true
                    }
                    else -> false
                }
            }) else null
            callbacks.onSyncCompositionEditHost?.invoke(
                com.kingzcheung.xime.service.CompositionEditHost.Registration(
                    sessionId = state.inputSessionId,
                    onPreeditKeyInput = callbacks.onPreeditKeyInput,
                    onPreeditCursorMove = callbacks.onPreeditCursorMove,
                    onDismissPreeditEditor = callbacks.onDismissPreeditEditor,
                    onExitPreeditEditor = callbacks.onExitPreeditEditor,
                    onSentenceGlideCode = callbacks.onSentenceGlideCode,
                    onSentenceHorizontalDelete = callbacks.onSentenceHorizontalDelete,
                    onCommitFirstStrokeCandidateForSymbol = callbacks.onCommitFirstStrokeCandidateForSymbol,
                )
            )
        }
        DisposableEffect(callbacks) {
            onDispose {
                callbacks.onSyncCompositionEditHost?.invoke(null)
                callbacks.onDismissPreeditEditor = null
                callbacks.onExitPreeditEditor = null
                callbacks.onPreeditKeyInput = null
                callbacks.onSentenceGlideCode = null
                callbacks.onSentenceHorizontalDelete = null
                callbacks.onCommitFirstStrokeCandidateForSymbol = null
                callbacks.onPreeditCursorMove = null
                preeditRequest++
                pendingPreeditMoves.clear()
                preeditEditSession?.invalidate()
                endSentenceDrag()
                closeSentenceEdit()
            }
        }
        val preeditEditorAllowed = inputPreferences.showCodeInCandidateBar || inputPreferences.showExpandedCandidatePreedit
        LaunchedEffect(underlyingPage, resizeOverlay != null, preeditEditorAllowed) { closePreeditEditor() }
        val closePreeditOnEmpty by rememberUpdatedState { closePreeditEditor() }
        LaunchedEffect(Unit) {
            snapshotFlow { candidateState.value.isComposing || candidateState.value.inputText.isNotEmpty() }
                .collect { composing -> if (!composing) closePreeditOnEmpty() }
        }
        LaunchedEffect(state.inputSessionId) {
            snapshotFlow { candidateState.value.engineRevision }.collect { revision ->
                val owner = sentenceEdit
                if (owner != null && !sentenceApplying && revision != owner.snapshot.revision) closeSentenceEdit()
            }
        }
        LaunchedEffect(state.inputSessionId) {
            snapshotFlow { callbacks.isDeleteDragging() }.collect { dragging ->
                if (!dragging && sentenceEdit != null && sentenceCode.isEmpty()) viewModel.setCandidatePageExpanded(false)
            }
        }

        // 工具栏与菜单共用一组入口：动作、开/关状态和按键反馈相同，放在哪一处都一样。
        val quickContext = LocalContext.current
        val quickToggles = rememberQuickToggleStates()
        // 开无痕前先确认：菜单里一碰就开，之后复制的内容不再进剪贴板，用户不知道为什么。关掉不用确认。
        var incognitoConfirm by remember(state.inputSessionId) { mutableStateOf(false) }
        // 中文全拼、双拼 26 键：菜单里的「滑行输入」开关的是「中文滑行输入」（其他中文键盘不滑行，不出现）。
        val chineseGlideMenu = !state.isAsciiMode &&
            com.kingzcheung.xime.glide.chineseGlideSupported(state.inputProfile, state.currentSchemaId,
                inputPreferences.externalGlideEncodings)
        // 外部 26 键方案未配置滑行编码时仍保留入口，点击提示并跳转「第三方方案滑行编码」，避免按钮凭空消失。
        val externalAlphabeticNeedsGlideEncoding = !state.isAsciiMode &&
            state.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.EXTERNAL &&
            state.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.ALPHABETIC &&
            !chineseGlideMenu
        // 九键：菜单里的「滑行输入」开关「九键滑行」（用户 11-09：开了以后键盘上找不到地方关）。
        val nineGlideMenu = state.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.T9
        val builtinTraditionalApplies = !state.isAsciiMode && !state.isHandwritingMode &&
            state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE &&
            state.inputProfile.scheme in setOf(com.kingzcheung.xime.settings.InputScheme.PINYIN,
                com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN, com.kingzcheung.xime.settings.InputScheme.WUBI,
                com.kingzcheung.xime.settings.InputScheme.WUBI_PINYIN, com.kingzcheung.xime.settings.InputScheme.STROKE,
                com.kingzcheung.xime.settings.InputScheme.CANGJIE, com.kingzcheung.xime.settings.InputScheme.ZHUYIN)
        val externalTraditionalSwitch = if (!state.isAsciiMode && !state.isHandwritingMode && !builtinTraditionalApplies) {
            findExternalTraditionalSwitch(state.schemaSwitches)
        } else null
        val traditionalUsesGlobalPref = builtinTraditionalApplies || externalTraditionalSwitch?.name == "traditionalization"
        val traditionalSwitchApplies = traditionalUsesGlobalPref || externalTraditionalSwitch != null
        fun quickAction(id: String): ToolbarAction? {
            val item = resolveToolbarButtonItem(id, state.toolbarPluginButtons) ?: return null
            val widthSwitch = if (state.isAsciiMode) null else state.schemaSwitches.firstOrNull { it.name == "full_shape" }
            val onClick: () -> Unit = when (item) {
                is ToolbarButtonItem.Builtin -> when (item.button) {
                    ToolbarButton.EMOJI -> ({ viewModel.toggleOverlay(OverlayRoute.Emoji) })
                    ToolbarButton.CLIPBOARD -> ({ viewModel.toggleOverlay(OverlayRoute.Clipboard(0)) })
                    ToolbarButton.OCR -> ({ viewModel.toggleOverlay(OverlayRoute.Ocr) })
                    ToolbarButton.SCHEMA -> ({ viewModel.toggleOverlay(OverlayRoute.SchemaList) })
                    ToolbarButton.SYMBOL -> ({ viewModel.toggleOverlay(OverlayRoute.Symbol) })
                    ToolbarButton.FLOAT -> ({ callbacks.onKeyboardResize?.invoke() })
                    ToolbarButton.HANDWRITING_LOOKUP -> ({
                        if (!state.isHandwritingMode && !viewModel.hasTemporaryHandwriting) {
                            if (keyboardState is KeyboardLayoutState.T9Pinyin) callbacks.onT9SwitchAway?.invoke()
                            else if (candidateState.value.let { it.isComposing || it.candidates.isNotEmpty() || it.pendingEnglishText.isNotEmpty() }) {
                                callbacks.onCommitCandidateBeforeModeChange?.invoke()
                            }
                        }
                        callbacks.onHandwritingToggle?.invoke()
                    })
                    ToolbarButton.RADICAL_LOOKUP -> ({
                        if (!state.isRadicalLookupMode) {
                            if (keyboardState is KeyboardLayoutState.T9Pinyin) callbacks.onT9SwitchAway?.invoke()
                            else if (candidateState.value.let { it.isComposing || it.candidates.isNotEmpty() || it.pendingEnglishText.isNotEmpty() }) {
                                callbacks.onCommitCandidateBeforeModeChange?.invoke()
                            }
                        }
                        callbacks.onRadicalLookupToggle?.invoke()
                    })
                    ToolbarButton.EDIT -> ({ viewModel.toggleOverlay(OverlayRoute.Edit) })
                    ToolbarButton.SETTINGS -> ({ callbacks.onSettings?.invoke() })
                    // 字幕是独立全屏页面，键盘随之收起，麦克风交给字幕页。没装「字幕」插件就不出现（排列页也不列）。
                    ToolbarButton.CAPTION -> if (com.kingzcheung.xime.ui.caption.CaptionPlugin.isActive(quickContext))
                        ({ viewModel.closeOverlay(); com.kingzcheung.xime.ui.caption.CaptionActivity.open(quickContext) }) else return null
                    // 布局手势开关只在适用的布局出现；编辑与菜单用同一规则（[quickAction] 为 null 即不列出）。
                    ToolbarButton.GLIDE, ToolbarButton.T9_FLICK, ToolbarButton.FOURTEEN_SWIPE,
                    ToolbarButton.FLICK_DISC -> {
                        val hasMultiLetterKeys = com.kingzcheung.xime.settings.InputEncodingResolver
                            .resolve(state.inputProfile, state.currentSchemaId).hasMultiLetterKeys
                        if (item.button.appliesTo(state.inputProfile.layout.kind, hasMultiLetterKeys, inputPreferences) &&
                            // 滑行开关：英文 26 键开关英文滑行，中文全拼、双拼 26 键开关中文滑行，九键开关九键滑行；
                            // 外部 26 键未选编码时保留入口并引导前往「第三方方案滑行编码」；被「键盘滑动」占用时不出现。
                            (item.button != ToolbarButton.GLIDE ||
                                ((nineGlideMenu || state.isAsciiMode || chineseGlideMenu || externalAlphabeticNeedsGlideEncoding) &&
                                    inputPreferences.cursorGesture != CursorGestureMode.KEYBOARD)))
                            ({
                                if (item.button == ToolbarButton.GLIDE && externalAlphabeticNeedsGlideEncoding) {
                                    android.widget.Toast.makeText(
                                        quickContext,
                                        "请先在「第三方方案滑行编码」中为当前方案选择对应的全拼或双拼规则",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                    callbacks.onSettingsPage?.invoke(com.kingzcheung.xime.ui.settings.SettingsRoutes.ExternalGlide)
                                } else {
                                    item.button.flipGesture(quickContext, inputPreferences, chineseGlideMenu, nineGlideMenu)
                                }
                            }) else return null
                    }
                    ToolbarButton.SOUND -> ({
                        val turningOn = !(quickToggles.sound || quickToggles.vibration)
                        SettingsPreferences.setSoundAndVibrationEnabled(quickContext, turningOn)
                        // 从关闭切到开启时，前序 toolbarFeedback() 因当时仍为关闭被跳过，开启后补触发一次声音与震动反馈。
                        if (turningOn) toolbarFeedback()
                    })
                    ToolbarButton.FLOATING -> ({
                        viewModel.closeOverlay()
                        callbacks.onFloatingModeChange?.invoke(!state.isFloatingMode)
                    })
                    ToolbarButton.VOICE_PAD -> ({
                        viewModel.closeOverlay()
                        callbacks.onFloatingVoicePadChange?.invoke(!state.isFloatingVoicePad)
                    })
                    ToolbarButton.GLASS -> ({
                        val glass = com.kingzcheung.xime.settings.FrostedGlassPreferences.read(quickContext)
                        com.kingzcheung.xime.settings.FrostedGlassPreferences.save(quickContext, glass.copy(enabled = !glass.enabled))
                    })
                    ToolbarButton.DARK_MODE -> ({
                        SettingsPreferences.setDarkMode(quickContext, if (state.isDarkTheme) 0 else 1)
                    })
                    ToolbarButton.SKIN -> ({ viewModel.toggleOverlay(OverlayRoute.SkinPicker) })
                    ToolbarButton.LANGUAGE -> ({
                        viewModel.closeOverlay()
                        performLanguageSwitch()
                    })
                    ToolbarButton.INCOGNITO -> ({
                        if (quickToggles.incognito) SettingsPreferences.setIncognito(quickContext, false)
                        else if (SettingsPreferences.shouldSkipIncognitoConfirm(quickContext)) SettingsPreferences.setIncognito(quickContext, true)
                        else incognitoConfirm = true
                    })
                    // 英文状态标点固定半角，入口不出现，避免“点了看不到变化，实际却改了状态”。
                    ToolbarButton.FULL_SHAPE -> widthSwitch?.let { sw -> { callbacks.onToggleSchemaSwitch?.invoke(sw) } } ?: return null
                    // 拼音、双拼、仓颉、注音及带简繁开关的外部导入方案共用简繁入口。
                    ToolbarButton.TRADITIONAL -> if (traditionalUsesGlobalPref) ({
                        KeyboardInputPreferences.update(quickContext) { copy(traditionalOutput = !traditionalOutput) }
                    }) else externalTraditionalSwitch?.let { sw -> { callbacks.onToggleSchemaSwitch?.invoke(sw) } } ?: return null
                    ToolbarButton.VOICE -> ({ toggleVoiceInput() })
                }
                is ToolbarButtonItem.Plugin -> ({
                    if (item.action == "open_panel") {
                        // 这个插件的面板开着时再点一次是关上（翻译栏原来点了又重新打开一遍，只能点叉关）。
                        if (toolPanelOpenFor(state.toolPanelVisible, state.toolPanelPluginId, item.pluginId))
                            callbacks.onToolPanelClose?.invoke()
                        else callbacks.onOpenToolPanel?.invoke(item.pluginId)
                    }
                })
            }
            val settingsEntry = com.kingzcheung.xime.ui.settings.menuSettingsEntry(item, state.inputProfile.layout.kind)
            val openSettings: (() -> Unit)? = settingsEntry?.let { entry -> {
                toolbarFeedback()
                com.kingzcheung.xime.ui.settings.SettingsSearchFocus.open(entry)
                callbacks.onSettingsPage?.invoke(entry.target)
            } }
            // 插件按钮（翻译）：工具栏上长按弹出插件给的列表，滑到一项松手就选
            val pressMenu = (item as? ToolbarButtonItem.Plugin)?.takeIf { it.action == "open_panel" }?.let { plugin ->
                val load = callbacks.onToolPanelQuickOptions ?: return@let null
                val choose = callbacks.onToolPanelQuickSelect ?: return@let null
                com.kingzcheung.xime.keyboard.ToolbarPressMenu(load = { load(plugin.pluginId) },
                    onChoose = { key, option -> toolbarFeedback(); choose(plugin.pluginId, key, option) })
            }
            val toolbarLongClick: (() -> Unit)? = when ((item as? ToolbarButtonItem.Builtin)?.button) {
                ToolbarButton.CLIPBOARD -> ({
                    toolbarFeedback()
                    openFavoritesOverlay()
                })
                ToolbarButton.DARK_MODE -> ({
                    toolbarFeedback()
                    resetDarkModeToSystem()
                })
                ToolbarButton.VOICE -> ({
                    toolbarFeedback()
                    toggleContinuousVoiceInput()
                })
                else -> null
            }
            val toolbarLongClickWithBounds: ((Rect) -> Unit)? = when ((item as? ToolbarButtonItem.Builtin)?.button) {
                ToolbarButton.LANGUAGE -> ({ anchor ->
                    toolbarFeedback()
                    openLanguageLongPress(anchor)
                })
                else -> null
            }
            return ToolbarAction(
                item = item,
                onLongClick = openSettings,
                pressMenu = pressMenu,
                onToolbarLongClick = toolbarLongClick,
                onToolbarLongClickWithBounds = toolbarLongClickWithBounds,
                active = if (item is ToolbarButtonItem.Plugin)
                item.action == "open_panel" && toolPanelOpenFor(state.toolPanelVisible, state.toolPanelPluginId, item.pluginId)
                else item is ToolbarButtonItem.Builtin && when (item.button) {
                ToolbarButton.EDIT -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Edit
                ToolbarButton.SKIN -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.SkinPicker
                ToolbarButton.EMOJI -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Emoji
                ToolbarButton.CLIPBOARD -> (page as? KeyboardPage.Overlay)?.route is OverlayRoute.Clipboard
                ToolbarButton.OCR -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Ocr
                ToolbarButton.SYMBOL -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Symbol
                ToolbarButton.SCHEMA -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.SchemaList
                ToolbarButton.LANGUAGE -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.SchemaList ||
                    hints.systemImePickerAnchor != null
                // 表情、剪贴板等面板盖住手写板时只亮面板那个按钮（#185）
                ToolbarButton.HANDWRITING_LOOKUP -> handwritingToolbarActive(page,
                    state.isHandwritingMode || viewModel.hasTemporaryHandwriting)
                ToolbarButton.RADICAL_LOOKUP -> state.isRadicalLookupMode
                ToolbarButton.VOICE -> state.isVoiceMode || state.voiceSticky
                ToolbarButton.SOUND -> quickToggles.sound || quickToggles.vibration
                ToolbarButton.FLOATING -> state.isFloatingMode
                ToolbarButton.VOICE_PAD -> state.isFloatingVoicePad
                ToolbarButton.GLASS -> inputPreferences.frostedGlass.enabled
                ToolbarButton.DARK_MODE -> state.isDarkTheme
                ToolbarButton.INCOGNITO -> quickToggles.incognito
                in ToolbarButton.LAYOUT_GESTURES ->
                    if (item.button == ToolbarButton.GLIDE && externalAlphabeticNeedsGlideEncoding) false
                    else item.button.gestureOn(inputPreferences, chineseGlideMenu, nineGlideMenu)
                ToolbarButton.FULL_SHAPE -> widthSwitch?.let { it.states.getOrNull(it.currentIndex) == "全角" } == true
                ToolbarButton.TRADITIONAL -> if (traditionalUsesGlobalPref) inputPreferences.traditionalOutput
                    else externalTraditionalSwitch?.let(::isExternalTraditionalSwitchActive) == true
                else -> false
            }) {
                toolbarFeedback()
                onClick()
            }
        }
        toolbarActionInvoker[0] = { id -> quickAction(id)?.onClick?.invoke() }
        // 无痕只在它自己的位置（工具栏或菜单）显示开启状态，不额外插入图标。
        // 悬浮态临时补入底部留白按钮（左最左、右最右，重复项保留工具栏原位）；进入拖拽编辑时始终使用持久化列表，避免误存。
        val rawToolbarButtons = if (inlineEditor.active) inlineEditor.toolbar else state.toolbarButtons
        val displayToolbarButtons = if (inlineEditor.active) rawToolbarButtons else mergeBottomLiftToolbarButtons(
            toolbarButtons = rawToolbarButtons,
            isFloatingMode = state.isFloatingMode,
            bottomLiftActionsEnabled = inputPreferences.bottomLiftActions,
            bottomPaddingDp = state.savedBottomLiftPaddingDp,
            leftAction = inputPreferences.bottomLiftLeftAction,
            rightAction = inputPreferences.bottomLiftRightAction,
        )
        val toolbarQuickActions = displayToolbarButtons.mapNotNull(::quickAction)
        val menuQuickActions = (if (inlineEditor.active) inlineEditor.menu else state.menuButtons).mapNotNull(::quickAction)
        val unusedQuickActions = if (inlineEditor.active) inlineEditor.unused.mapNotNull(::quickAction) else emptyList()
        val startInlineEditing: (() -> Unit)? = callbacks.onUpdateQuickActions?.let { {
            toolbarFeedback()
            if (menuOverlayOpen && hints.showSaveHintForCurrentMenuOpen) {
                hints.showSaveHintForCurrentMenuOpen = false
                hints.showInlineSaveHint = true
            }
            inlineEditor.start(QuickActionLayout(state.toolbarButtons, state.menuButtons),
                state.toolbarButtons.mapNotNull { quickAction(it)?.item?.id }, menuQuickActions.map { it.item.id },
                (ToolbarButton.CUSTOMIZABLE.map { it.id } + state.toolbarPluginButtons.map { it.id })
                    .distinct().filter { quickAction(it) != null })
        } }
        // 面板高度包含工具栏/候选栏；底部留白常驻在所有覆盖层之外，点开剪贴板或展开任务栏也不消失。
        // Service 以整张卡片顶部上报避让区域，不能只上报按键区。
        Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (inSettingsPreview) Modifier.clearAndSetSemantics {} else Modifier)
        ) {
            var handwritingCandidates by remember(state.inputSessionId, state.inputProfile.language) { mutableStateOf<List<String>>(emptyList()) }
            var handwritingClearSignal by remember(state.inputSessionId, state.inputProfile.language) { mutableIntStateOf(0) }
            val handwritingWordsContext = LocalContext.current.applicationContext
            val handwritingCallbacks by rememberUpdatedState(callbacks)
            val handwritingPending = remember(state.inputSessionId, state.inputProfile.language) {
                val chinese = state.inputProfile.language == InputLanguage.CHINESE
                HandwritingCandidateQueue(
                    isWord = com.kingzcheung.xime.handwriting.HandwritingWords::contains,
                    // 中文手写过一遍词组模型并看前文（同中文滑行用的那份模型和前文，见 HandwritingSentenceRank）
                    sentenceRank = { left ->
                        if (!chinese) null
                        else com.kingzcheung.xime.glide.ChineseGlideContext.model(handwritingWordsContext.filesDir)
                            ?.let { com.kingzcheung.xime.handwriting.HandwritingSentenceRank(it, left) }
                    },
                    leftContext = { handwritingCallbacks.t9LeftContext() },
                )
            }
            LaunchedEffect(Unit) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.kingzcheung.xime.handwriting.HandwritingWords.load(handwritingWordsContext)
                }
            }
            fun refreshHandwritingCandidates() {
                handwritingCandidates = handwritingPending.candidates
            }
            fun clearHandwriting() {
                handwritingPending.clear()
                handwritingCandidates = emptyList()
                handwritingClearSignal++
            }
            SideEffect { bottomLiftClearHandwriting[0] = ::clearHandwriting }
            val handwritingContext = LocalContext.current
            fun selectHandwriting(index: Int) {
                callbacks.onKeyPressDown?.invoke("standard")
                handwritingPending.select(index)?.let {
                    callbacks.onCommitText?.invoke(it)
                    // 假名 / 字母边用边学：选中的字记成这次笔迹的新模板（英文新词前补的空格不算）
                    com.kingzcheung.xime.handwriting.HandwritingTemplates.learnSelection(handwritingContext, it.trim())
                    clearHandwriting()
                }
            }
            fun confirmHandwriting() {
                handwritingPending.confirmAll().takeIf { it.isNotEmpty() }?.let {
                    callbacks.onCommitText?.invoke(it)
                    // 空格确认的首选和点选一样学（只有整段是一个字时才学，无痕时不学）
                    com.kingzcheung.xime.handwriting.HandwritingTemplates.learnSelection(handwritingContext, it.trim())
                }
                clearHandwriting()
            }
            DisposableEffect(handwritingPending) {
                viewModel.confirmPendingHandwriting = { if (handwritingPending.size > 0) confirmHandwriting() }
                onDispose { viewModel.confirmPendingHandwriting = null }
            }

            // 数据源（展开与否即切换点）：展开态下候选栏与展开页同吃全量列表
            // （expandedCandidates，展开时服务层重新拉取）；非展开态候选栏保持
            // 引擎当前页（"每页候选词数"）
            val isHandwritingPage = underlyingPage is KeyboardPage.Main && underlyingPage.type == MainType.HANDWRITING
            // Panel/input-session changes discard unconfirmed ink, never alter host text.
            LaunchedEffect(isHandwritingPage, state.inputSessionId, state.inputProfile.language) {
                clearHandwriting()
            }
            val showHandwritingCandidates = isHandwritingPage && handwritingCandidates.isNotEmpty()
            // 中文手写候选的注释是读音（带声调），忘了读音的字写出来对一下；释义模式下也显示读音。
            val handwritingChinese = isHandwritingPage && state.inputProfile.language == InputLanguage.CHINESE
            val wubiHints = handwritingChinese && inputPreferences.handwritingWubiHints &&
                state.inputProfile.scheme in setOf(com.kingzcheung.xime.settings.InputScheme.WUBI,
                    com.kingzcheung.xime.settings.InputScheme.WUBI_PINYIN)
            LaunchedEffect(handwritingChinese, wubiHints) {
                if (handwritingChinese && !wubiHints) com.kingzcheung.xime.handwriting.HanziPinyin.load(handwritingContext)
            }
            val hanziPinyinRevision = com.kingzcheung.xime.handwriting.HanziPinyin.revision
            val handwritingComments = if (wubiHints) androidx.compose.runtime.key(state.currentSchemaId, handwritingCandidates) {
                androidx.compose.runtime.produceState<List<String>>(emptyList()) {
                    if (handwritingCandidates.isNotEmpty()) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.kingzcheung.xime.rime.RimeEngine.getInstance().currentSchemeCodes(state.currentSchemaId, handwritingCandidates)
                    }
                }.value
            } else remember(handwritingCandidates, handwritingChinese, hanziPinyinRevision) {
                if (handwritingChinese) com.kingzcheung.xime.handwriting.HanziPinyin.comments(handwritingCandidates) else emptyList()
            }

            if (state.showQuickSendForm && state.quickSendEditingEnglishWord == null) {
                val formContext = LocalContext.current
                val formScope = rememberCoroutineScope()
                val favoriteStore = remember(formContext) { com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.getInstance(formContext) }
                val latestState by rememberUpdatedState(state)
                var savingGeneration by remember { mutableStateOf<Long?>(null) }
                val draftGeneration = state.quickSendDraftGeneration
                val draftKind = state.quickSendDraftKind
                val formTitle = remember(draftKind, state.quickSendEditingItemId) {
                    when (draftKind) {
                        com.kingzcheung.xime.service.QuickSendDraftKind.FAVORITE_ADD -> "新增常用语"
                        com.kingzcheung.xime.service.QuickSendDraftKind.FAVORITE_EDIT -> "编辑常用语"
                        com.kingzcheung.xime.service.QuickSendDraftKind.CLIPBOARD_EDIT -> "编辑剪贴板"
                        com.kingzcheung.xime.service.QuickSendDraftKind.OCR_REVIEW -> "识别结果"
                        com.kingzcheung.xime.service.QuickSendDraftKind.CLIPBOARD_ADD,
                        com.kingzcheung.xime.service.QuickSendDraftKind.ENGLISH_WORD ->
                            if (state.quickSendEditingItemId != null) "编辑剪贴板" else "新增固定"
                    }
                }
                val isFavoriteDraft = draftKind == com.kingzcheung.xime.service.QuickSendDraftKind.FAVORITE_ADD ||
                    draftKind == com.kingzcheung.xime.service.QuickSendDraftKind.FAVORITE_EDIT
                val submitDraft: (String, String, String) -> Unit = { text, code, phraseTitle ->
                    if (savingGeneration != draftGeneration) {
                        val capturedId = state.quickSendEditingItemId
                        val capturedKind = draftKind
                        val capturedReturnToFavorites = state.quickSendReturnToFavorites
                        savingGeneration = draftGeneration
                        formScope.launch {
                            val result = when (capturedKind) {
                                com.kingzcheung.xime.service.QuickSendDraftKind.FAVORITE_ADD -> submitClipboardDraft(
                                    text = text,
                                    code = code,
                                    editingItemId = null,
                                    add = { newText, newCode -> favoriteStore.addTextDraft(newText, newCode, phraseTitle) },
                                    update = { _, _, _ -> ClipboardDraftSaveResult.FAILED },
                                )
                                com.kingzcheung.xime.service.QuickSendDraftKind.FAVORITE_EDIT -> submitClipboardDraft(
                                    text = text,
                                    code = code,
                                    editingItemId = capturedId,
                                    add = { _, _ -> ClipboardDraftSaveResult.FAILED },
                                    update = { id, newText, newCode -> favoriteStore.updateTextDraft(id, newText, newCode, phraseTitle) },
                                )
                                com.kingzcheung.xime.service.QuickSendDraftKind.OCR_REVIEW ->
                                    com.kingzcheung.xime.ocr.saveOcrDraft(formContext, text)
                                com.kingzcheung.xime.service.QuickSendDraftKind.CLIPBOARD_ADD,
                                com.kingzcheung.xime.service.QuickSendDraftKind.CLIPBOARD_EDIT,
                                com.kingzcheung.xime.service.QuickSendDraftKind.ENGLISH_WORD -> submitClipboardDraft(
                                    text = text,
                                    code = code,
                                    editingItemId = capturedId,
                                    add = { newText, newCode -> viewModel.savePinnedTextDraft(newText, newCode) },
                                    update = { id, newText, newCode -> viewModel.saveEditedClipboardDraft(id, newText, newCode) },
                                )
                            }
                            if (savingGeneration == draftGeneration) savingGeneration = null
                            val now = latestState
                            if (!now.showQuickSendForm || now.quickSendDraftGeneration != draftGeneration) return@launch
                            if (result == ClipboardDraftSaveResult.SAVED) {
                                // 若慢 IO 期间编辑器正文被追加了新内容，不静默关窗丢稿，留给用户再点一次保存。
                                val liveText = QuickSendFormEditTextHolder.editText?.text?.toString()
                                if (liveText != null && liveText != text) {
                                    QuickSendFormEditTextHolder.editText?.apply {
                                        error = "保存期间内容已变动，请再次点击保存"
                                        requestFocus()
                                    }
                                    return@launch
                                }
                                if (capturedKind == com.kingzcheung.xime.service.QuickSendDraftKind.FAVORITE_ADD && !capturedReturnToFavorites) {
                                    android.widget.Toast.makeText(formContext, "已添加到常用语", android.widget.Toast.LENGTH_SHORT).show()
                                } else if (capturedKind == com.kingzcheung.xime.service.QuickSendDraftKind.OCR_REVIEW) {
                                    android.widget.Toast.makeText(formContext, "已复制到剪贴板", android.widget.Toast.LENGTH_SHORT).show()
                                }
                                callbacks.onHideQuickSendForm?.invoke()
                            } else {
                                QuickSendFormEditTextHolder.editText?.apply {
                                    error = result.errorMessage
                                    requestFocus()
                                }
                            }
                        }
                    }
                }
                QuickSendFormArea(
                    title = formTitle,
                    backgroundColor = Color.Transparent,
                    textColor = visuals.neutralInputTextColor,
                    accentColor = visuals.candidateAccentColor,
                    isFocused = state.quickSendFormFocused,
                    initialText = state.quickSendEditingItemText,
                    initialCode = state.quickSendEditingItemCode,
                    showTitle = isFavoriteDraft,
                    initialTitle = state.quickSendEditingItemTitle,
                    onTitleFocusChange = { focused: Boolean ->
                        callbacks.onQuickSendTitleFocusChange?.invoke(focused)
                    },
                    onSaveWithTitle = submitDraft,
                    cardBgColor = visuals.neutralInputBgColor,
                    editingItemId = state.quickSendEditingItemId,
                    draftKey = draftGeneration,
                    saving = savingGeneration == draftGeneration,
                    onClose = { text: String, code: String -> submitDraft(text, code, state.quickSendEditingItemTitle) },
                    onCancel = {
                        savingGeneration = null
                        callbacks.onHideQuickSendForm?.invoke()
                    },
                    onFocusChange = { focused: Boolean ->
                        callbacks.onQuickSendFormFocusChange?.invoke(focused)
                    },
                    onCodeFocusChange = { focused: Boolean ->
                        callbacks.onQuickSendCodeFocusChange?.invoke(focused)
                    },
                    onRetake = if (draftKind == com.kingzcheung.xime.service.QuickSendDraftKind.OCR_REVIEW) ({
                        savingGeneration = null
                        callbacks.onRetakeOcr?.invoke()
                    }) else null,
                )
            }

            // ACTIVE 输入面板在候选栏上方（需要 EditText 输入，保留候选栏可见）；
            // PASSIVE 纯展示面板走 Overlay 全屏（KeyboardView 底部 Overlay 分支渲染 InfoPanel）
            if (state.toolPanelVisible && state.toolPanelDisplay == "LIVE") {
                // 翻译栏：一行，圆钮和提示由插件给（第一个按钮、第一段文字）
                val nodes = state.toolPanelUiNodes.orEmpty()
                // 插件给了语言选择就画「源 ⇄ 目标」，标成 fallback 的圆钮（给旧版本用的换语言钮）和箭头不当圆钮
                val selects = nodes.filter { it.type == com.kingzcheung.xime.plugin.core.config.UiNodeType.SELECT && !it.key.isNullOrBlank() }
                val swap = nodes.firstOrNull { it.type == com.kingzcheung.xime.plugin.core.config.UiNodeType.BUTTON && it.style == "swap" }
                val chip = nodes.firstOrNull { it.type == com.kingzcheung.xime.plugin.core.config.UiNodeType.BUTTON &&
                    it.style != "swap" && (selects.isEmpty() || it.style != "fallback") }
                val hintNode = nodes.firstOrNull { it.type == com.kingzcheung.xime.plugin.core.config.UiNodeType.TEXT }
                ToolPanelBar(
                    chipLabel = chip?.label,
                    hint = hintNode?.value ?: state.toolPanelTitle,
                    isFocused = state.toolPanelInputFocused,
                    isLoading = state.toolPanelLoading,
                    textColor = visuals.neutralInputTextColor,
                    accentColor = visuals.candidateAccentColor,
                    cardBgColor = visuals.neutralInputBgColor,
                    onChipClick = { chip?.key?.let { callbacks.onToolPanelAction?.invoke(it) } },
                    onClose = { callbacks.onToolPanelClose?.invoke() },
                    onFocusChange = { focused -> callbacks.onToolPanelFocusChange?.invoke(focused) },
                    onTextChange = { text -> callbacks.onToolPanelTextChange?.invoke(text) },
                    selects = selects.take(2),
                    showSwap = swap?.key != null && selects.size >= 2,
                    onSelect = { key, option ->
                        callbacks.onToolPanelAction?.invoke(com.kingzcheung.xime.service.toolPanelSelectAction(key, option))
                    },
                    onSwap = { swap?.key?.let { callbacks.onToolPanelAction?.invoke(it) } },
                )
            } else if (state.toolPanelVisible && state.toolPanelDisplay != "PASSIVE") {
                if (state.toolPanelItems.isNotEmpty() && !state.toolPanelLoading) {
                    androidx.compose.foundation.lazy.LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(
                            count = state.toolPanelItems.size,
                            key = { idx -> state.toolPanelItems[idx].id.ifEmpty { "${idx}_${state.toolPanelItems[idx].text}" } },
                        ) { idx ->
                            val item = state.toolPanelItems[idx]
                            androidx.compose.material3.Surface(
                                onClick = { callbacks.onToolPanelItemClick?.invoke(item) },
                                shape = RoundedCornerShape(10.dp),
                                color = visuals.neutralInputBgColor,
                                border = androidx.compose.foundation.BorderStroke(
                                    0.8.dp,
                                    visuals.candidateAccentColor.copy(alpha = 0.55f),
                                ),
                            ) {
                                Text(
                                    text = item.text,
                                    color = visuals.neutralInputTextColor,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
                ToolPanel(
                    title = state.toolPanelTitle,
                    isFocused = state.toolPanelInputFocused,
                    isLoading = state.toolPanelLoading,
                    initialText = state.toolPanelPrefillText,
                    backgroundColor = Color.Transparent,
                    textColor = visuals.neutralInputTextColor,
                    accentColor = visuals.candidateAccentColor,
                    cardBgColor = visuals.neutralInputBgColor,
                    onClose = { callbacks.onToolPanelClose?.invoke() },
                    onFocusChange = { focused -> callbacks.onToolPanelFocusChange?.invoke(focused) },
                    // 手机横屏：一行的面板（高度和窗口用同一个数，见 toolPanelExtraHeight）。
                    heightDp = if (state.toolPanelCompact) TOOL_PANEL_COMPACT_HEIGHT else TOOL_PANEL_HEIGHT,
                    statusText = if (state.toolPanelCompact) "" else null,
                    singleLine = state.toolPanelCompact,
                    inline = state.toolPanelCompact,
                )
            }

            // 剪贴板搜索：键盘尺寸和位置不变。搜索框就是工具面板（同一组件、同一位置）；
            // 上面是剪贴板，用剪贴板上拉展开的高度和动画打开，只显示搜索结果。
            if (state.clipboardSearchVisible) {
                val clipboardContext = androidx.compose.ui.platform.LocalContext.current
                val clipboard = remember(clipboardContext) {
                    com.kingzcheung.xime.clipboard.ClipboardManager.getInstance(clipboardContext) }
                ClipboardSearchResults(clipboard, candidateState, isT9Schema(state.currentSchemaId), state.inputProfile,
                    state.clipboardItems, callbacks, viewModel::removeClipboardItems,
                    Modifier.fillMaxWidth().height(state.clipboardSearchResultsHeight.dp),
                    showControls = !state.clipboardSearchInline,
                    onHapticFeedback = onHapticFeedback)
                val isFavoriteSearch = remember(clipboardContext, state.clipboardSearchVisible) {
                    com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.getInstance(clipboardContext).isSearchInFavorites()
                }
                ClipboardSearchBar(
                    hint = if (isFavoriteSearch) "搜索常用语（文字或拼音首字母）" else "搜索剪贴板（文字或拼音首字母）",
                    isFocused = true,
                    candidateState = candidateState,
                    glideRimePreview = glideRimePreview,
                    glideEnglishPreview = glideEnglishPreview,
                    inputProfile = state.inputProfile,
                    currentSchemaId = state.currentSchemaId,
                    isAsciiMode = state.isAsciiMode,
                    textColor = visuals.neutralInputTextColor,
                    accentColor = visuals.candidateAccentColor,
                    cardBgColor = visuals.neutralInputBgColor,
                    onClose = { callbacks.onClipboardSearchClose?.invoke() },
                    onFocusChange = { focused -> callbacks.onToolPanelFocusChange?.invoke(focused) },
                    onTextChange = { clipboard.boardQuery.value = it },
                )
            }

            val editFrame = preeditFrame.takeIf { preeditEditorAllowed && preeditEditSession != null }
            val drawFloatingPreeditEditor: (@Composable (PreeditEditorHostStyle) -> Unit)? =
                if (editFrame == null) null else ({ hostStyle ->
                    PreeditEditorContent(editFrame, visuals.neutralInputBgColor, hostStyle.textColor, visuals.candidateAccentColor,
                        onClose = { exitPreeditEditor() },
                        onCaret = { editPreedit(caret = it) },
                        onReplace = { editPreedit(text = it) },
                        preedit = candidateState.value.preeditText,
                        textSize = hostStyle.fontSize,
                        textLineHeight = hostStyle.lineHeight,
                        textStyleOverride = hostStyle.textStyle,
                        maxLines = hostStyle.maxLines,
                        externalSurface = true,
                        closeButtonSize = hostStyle.closeButtonSize,
                        closeIconSize = hostStyle.closeIconSize,
                        correctedText = hostStyle.correctedText,
                        correctionFullScheme = hostStyle.correctionFullScheme,
                        barScale = hostStyle.barScale)
                })

            // 候选栏与展开页共用：展开页从同一版本中实际显示的候选之后接着排。
            var visibleBarAssociations by remember(singleCharFilter, strokeCode) { mutableStateOf(emptyList<String>()) }
            var visibleBarCandidates by remember(singleCharFilter, strokeCode) { mutableStateOf(emptyList<String>()) }
            var visibleBarCandidateRevision by remember(singleCharFilter, strokeCode) { mutableLongStateOf(Long.MIN_VALUE) }
            var visibleBarUsesExpanded by remember(singleCharFilter, strokeCode) { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                snapshotFlow { candidateState.value.inputText }.drop(1).collect {
                    visibleBarAssociations = emptyList()
                }
            }
            // 上屏后换了一组联想：栏里上一组放下了几个不再作数，展开页按新的一组重新接。
            LaunchedEffect(Unit) {
                snapshotFlow { candidateState.value.associationCandidates }.drop(1).collect {
                    visibleBarAssociations = emptyList()
                }
            }
            // 候选状态只在候选栏自己的组合范围里读：每次按键只重组候选栏，不再连带整块键盘
            // （Box/Column 是内联的，在外层读候选状态会让整个键盘一起重组）。
            val renderCandidateBar: @Composable (KeyboardPage) -> Unit = { barPage ->
            // 收起的候选栏滑到后面接上展开列表时，数据源同展开态（不打开展开页）。
            val expandedDataMode = (candidatePageExpanded || candidateStripExtended) &&
                candidateState.value.expandedCandidatesLoaded

            val cs = candidateState.value
            val strokeActive = strokeCode.isNotEmpty() && strokeTable != null
            val sentenceWordIndices = sentenceWords.indices.filter {
                !strokeActive || strokeTable!!.matches(sentenceWords[it].text, strokeCode)
            }
            val associationIndices = cs.associationCandidates.indices.filter {
                !strokeActive || strokeTable!!.matches(cs.associationCandidates[it], strokeCode)
            }
            val visibleAssociations = associationIndices.map { cs.associationCandidates[it] }
            val liveGlide = glideRimePreview.value
            val englishGlide = glideEnglishPreview.value
            androidx.compose.runtime.SideEffect { com.kingzcheung.xime.service.KeyLatencyProbe.composed() }
            // 展开态候选栏数据源：全量列表（筛选态取单字子列表，仍是同源关系）。
            // 每项携带全量原索引：筛选态过滤掉词组后位置索引 ≠ 全局索引，
            // 点选/长按必须经 first 换算回全局索引，与展开页 globalIndices 同口径
            val railExpanded = remember(expandedDataMode, cs.expandedCandidates, singleCharFilter, strokeActive, strokeCode, strokeTable) {
                if (expandedDataMode) {
                    if (singleCharFilter) {
                        cs.expandedCandidates.withIndex()
                            .mapNotNull { (i, c) -> if (c.text.isSingleCharacter() && (!strokeActive || strokeTable!!.matches(c.text, strokeCode))) i to c else null }
                    } else if (!strokeActive) {
                        cs.expandedCandidates.mapIndexed { i, c -> i to c }
                    } else {
                        cs.expandedCandidates.withIndex().filter { strokeTable!!.matches(it.value.text, strokeCode) }.map { it.index to it.value }
                    }
                } else {
                    emptyList()
                }
            }
            val barIndices = if (!expandedDataMode || cs.showsCalculator) {
                cs.candidates.indices.filter { !strokeActive || strokeTable!!.matches(cs.candidates[it], strokeCode) }
            } else emptyList()
            // 释义/辅助码模式只换显示用注释；点选仍按索引回到原候选数据（九键靠其中的拼音定位）。
            val glossRevision = CandidateGlossary.revision * 31 + com.kingzcheung.xime.rime.AuxCodeComments.revision
            val glossChinese = CandidateGlossary.shouldUseChineseGloss(
                isAsciiMode = state.isAsciiMode,
                isRadicalLookupMode = state.isRadicalLookupMode,
                profile = state.inputProfile,
                preeditText = cs.preeditText,
            )
            // 按住 Shift（屏幕键、物理键或九键长按“下一项”）时有英文的候选中英对调，此时点选上屏英文。
            val shiftModeNow by viewModel.shiftMode.collectAsStateWithLifecycle()
            val glossSwap = glossChinese &&
                CandidateGlossary.swapHeld(shiftModeNow == com.kingzcheung.xime.viewmodel.ShiftMode.HELD)
            val candidateBarState = remember(
                cs.candidates, cs.candidateComments, cs.inputText, cs.preeditText, cs.isComposing,
                cs.associationCandidates, cs.favoriteMatches, cs.pendingEnglishText, cs.englishAutoCorrectionWord, cs.englishPins, cs.englishFirstCompletionPending, cs.isShowingRecentClipboard, cs.hasNextPage,
                cs.calculatorCandidates, handwritingCandidates, handwritingComments, showHandwritingCandidates,
                railExpanded, expandedDataMode, isHandwritingPage, cs.smsVerificationCode, cs.clipboardImage, cs.clipboardExtractedCount, cs.clipboardDualItems,
                cs.candidateFocus, cs.engineRevision, cs.candidateActions, state.inputProfile,
                hardwareCandidateHighlight, glossRevision, glossChinese, glossSwap,
                liveGlide, englishGlide, sentenceEdit, sentenceCode, sentenceWord, sentenceWords, sentenceConfirmed,
                strokeActive, strokeCode, visibleAssociations, sentenceWordIndices,
            ) {
                if (sentenceEdit != null) {
                    val owner = sentenceEdit!!
                    val editedSentence = owner.sentence(sentenceReplacement(owner))
                    val sentenceCandidates = buildList {
                        if (editedSentence.isNotEmpty()) add(editedSentence)
                        sentenceWordIndices.forEach { add(sentenceWords[it].text) }
                    }
                    if (sentenceCandidates.isEmpty()) {
                        CandidateBarState.Idle
                    } else {
                        val confirmedRawCode = sentenceConfirmed.joinToString("") { it.code }
                        val replacementShown = sentenceShownCode(
                            owner,
                            sentenceCode,
                            confirmedRawCode,
                            state.inputProfile,
                            state.isAsciiMode,
                            keyboardContext,
                        )
                        val baseShownPreedit = cs.shownPreedit(state.inputProfile)
                        CandidateBarState.ChineseCandidates(
                            candidates = sentenceCandidates,
                            comments = emptyList(),
                            inputText = sentenceCode,
                            preeditText = sentencePreviewPreedit(
                                owner = owner,
                                basePreedit = baseShownPreedit,
                                replacementDisplay = replacementShown,
                                unchanged = sentenceConfirmed.isEmpty() && sentenceCode == owner.originalCode,
                            ),
                            hasMore = sentenceWordIndices.isNotEmpty(),
                        )
                    }
                } else if (showHandwritingCandidates) {
                    CandidateBarState.AssociationOnly(
                        candidates = handwritingCandidates,
                        comments = handwritingComments,
                        highlightIndex = 0,
                    )
                } else if (isHandwritingPage) {
                    // 还没写字时出刚到的短信验证码（下面交给候选栏前只留验证码，见 smsCodeOnly）。
                    if (cs.isShowingRecentClipboard && (cs.candidates.isNotEmpty() || cs.clipboardImage != null))
                        CandidateBarState.ClipboardDisplay(
                            candidates = cs.candidates,
                            smsVerificationCode = cs.smsVerificationCode,
                            image = cs.clipboardImage,
                            extractedCount = cs.clipboardExtractedCount.coerceIn(0, cs.candidates.size),
                            dualItems = cs.clipboardDualItems,
                        )
                    else CandidateBarState.Idle
                } else if (englishGlide != null) {
                    CandidateBarState.AssociationOnly(candidates = englishGlide.candidates, highlightIndex = 0)
                } else if (liveGlide != null) {
                    val texts = liveGlide.candidates.map { it.text }
                    val comments = liveGlide.candidates.map { it.comment }
                    val (shownTexts, shownComments) = when {
                        glossSwap -> CandidateGlossary.swapped(texts, comments)
                        glossChinese && CandidateGlossary.isLoaded -> texts to CandidateGlossary.annotate(texts, comments)
                        glossChinese && com.kingzcheung.xime.rime.AuxCodeComments.isActive -> texts to com.kingzcheung.xime.rime.AuxCodeComments.annotate(texts, comments)
                        else -> texts to comments
                    }
                    CandidateBarState.ChineseCandidates(
                        candidates = shownTexts, comments = shownComments,
                        inputText = liveGlide.inputText, preeditText = liveGlide.preeditText,
                        hasMore = liveGlide.hasNextPage,
                    )
                } else if (cs.englishFirstCompletionPending && cs.pendingEnglishText.isNotEmpty() &&
                    (state.isAsciiMode || state.inputProfile.typesLettersDirectly)) {
                    CandidateBarState.Idle
                } else {
                    // 计算器结果只看候选状态自己带的标记（GitHub #289），不受展开页数据影响。
                    val calculator = cs.showsCalculator
                    val expandedBar = expandedDataMode && !calculator
                    val barTexts = if (expandedBar) railExpanded.map { it.second.text }
                        else if (strokeActive) barIndices.map { cs.candidates[it] }
                        else cs.candidates
                    val barComments = if (expandedBar) railExpanded.map { it.second.comment }
                        else if (strokeActive) barIndices.map { cs.candidateComments.getOrElse(it) { "" } }
                        else cs.candidateComments
                    val (shownTexts, shownComments) = when {
                        glossSwap -> CandidateGlossary.swapped(barTexts, barComments)
                        glossChinese && CandidateGlossary.isLoaded -> barTexts to CandidateGlossary.annotate(barTexts, barComments)
                        glossChinese && com.kingzcheung.xime.rime.AuxCodeComments.isActive -> barTexts to com.kingzcheung.xime.rime.AuxCodeComments.annotate(barTexts, barComments)
                        else -> barTexts to barComments
                    }
                    if (strokeActive && !cs.isComposing && cs.associationCandidates.isNotEmpty() && visibleAssociations.isEmpty())
                        CandidateBarState.AssociationOnly(candidates = emptyList())
                    else CandidateBarState.from(
                        candidates = shownTexts,
                        candidateComments = shownComments,
                        inputText = cs.inputText,
                        preeditText = cs.shownPreedit(state.inputProfile),
                        isComposing = cs.isComposing,
                        associationCandidates = cs.englishDisplayAssociations(visibleAssociations),
                        isShowingRecentClipboard = cs.isShowingRecentClipboard,
                        hasNextPage = cs.hasNextPage,
                        isCalculatorActive = calculator,
                        smsVerificationCode = cs.smsVerificationCode,
                        clipboardImage = cs.clipboardImage,
                        clipboardExtractedCount = cs.clipboardExtractedCount,
                        clipboardDualItems = cs.clipboardDualItems,
                        highlightIndex = if (expandedDataMode || !cs.usesT9CandidateNavigation(state.inputProfile)) 0
                            else cs.highlightedCandidateIndex,
                        hardwareHighlightIndex = hardwareCandidateHighlight,
                        associationHighlightIndex = cs.focusedT9AssociationIndex
                            ?: if (cs.hasActiveEnglishAutoCorrection || cs.glidedWord.isNotEmpty()) 0 else null,
                        autoCorrectHighlightWord = if (cs.hasActiveEnglishAutoCorrection) cs.englishAutoCorrectionWord else null,
                        expandAssociations = cs.pendingEnglishText.isEmpty(),
                        favoriteMatches = cs.favoriteMatches,
                    )
                }
            }

            val predictionPending = predictionTransition?.collectAsStateWithLifecycle()?.value == true || cs.englishNextWordsPending
            val barHoldCache = remember(state.inputSessionId) { CandidateBarHoldCache() }
            val holdEnglishUpdate = cs.englishCompletionUpdating && barHoldCache.previousBar is CandidateBarState.AssociationOnly
            val correctionVisible = rememberCorrectionMarksVisible()
            val englishCorrectionDiffs = remember(correctionVisible, cs.pendingEnglishText, cs.englishCorrectionWords) {
                if (!correctionVisible || cs.pendingEnglishText.isEmpty() || cs.englishCorrectionWords.isEmpty()) {
                    emptyMap()
                } else {
                    cs.englishCorrectionWords.associateWith { word ->
                        com.kingzcheung.xime.association.EnglishSpellCorrector.correctionDiffIndices(cs.pendingEnglishText, word)
                    }.filterValues { it.isNotEmpty() }
                }
            }
            SideEffect {
                if (!holdEnglishUpdate) {
                    if (candidateBarState is CandidateBarState.ChineseCandidates || candidateBarState is CandidateBarState.AssociationOnly) {
                        barHoldCache.previousBar = candidateBarState
                        barHoldCache.previousEnglishDiffs = if (candidateBarState is CandidateBarState.AssociationOnly) englishCorrectionDiffs else emptyMap()
                    } else if (candidateBarState is CandidateBarState.Idle && !predictionPending) {
                        barHoldCache.previousBar = null
                        barHoldCache.previousEnglishDiffs = emptyMap()
                    }
                }
            }
            val holdingBar = (predictionPending && candidateBarState is CandidateBarState.Idle && barHoldCache.previousBar != null) || holdEnglishUpdate
            val doublePinyinKeysShown = rememberDoublePinyinKeysShown()
            val correctionScheme = remember(state.currentSchemaId) {
                com.kingzcheung.xime.settings.DoublePinyinSchemes.find(state.currentSchemaId)
            }
            // 候选上方那行拼音不管「显示纠错标记」开没开都显示首选的纠正读音；候选旁边的只在开着时显示。
            val allCorrectionMarks = remember(cs.correctedCandidates, correctionScheme, doublePinyinKeysShown) {
                when {
                    correctionScheme == null || !doublePinyinKeysShown -> cs.correctedCandidates
                    else -> cs.correctedCandidates.mapValues { (_, marks) ->
                        com.kingzcheung.xime.rime.CorrectionMarks.doublePinyin(marks, correctionScheme)
                    }
                }
            }
            val compactCorrectionMarks = remember(allCorrectionMarks, cs.compactCorrectionCandidates) {
                if (cs.compactCorrectionCandidates.isEmpty()) allCorrectionMarks
                else allCorrectionMarks.mapValues { (text, marks) ->
                    if (text in cs.compactCorrectionCandidates) {
                        com.kingzcheung.xime.rime.CorrectionMarks.compactChangedOnly(marks)
                    } else marks
                }
            }
            val correctionMarks = if (correctionVisible && !com.kingzcheung.xime.rime.AuxCodeComments.prefersOverCorrection) compactCorrectionMarks else emptyMap()
            // 「显示自造词角标」关着时不画小铅笔，候选宽度也按没角标算；学习照常。
            val learnedMarkVisible = rememberLearnedMarkVisible()
            androidx.compose.runtime.CompositionLocalProvider(
                LocalLearnedCandidates provides if (learnedMarkVisible) cs.learnedCandidates else emptySet(),
                LocalCorrectedCandidates provides correctionMarks,
                LocalEnglishCorrectionDiffs provides if (holdEnglishUpdate) barHoldCache.previousEnglishDiffs else englishCorrectionDiffs,
                LocalPreeditLineCorrections provides allCorrectionMarks,
                LocalSentenceSelection provides sentenceDragOwnerState,
                LocalPreeditSyllableHighlight provides preeditSyllableHighlightState,
                LocalSentenceCandidateHighlight provides (sentenceEdit?.let { owner ->
                    val replacement = sentenceReplacement(owner)
                    SentenceCandidateHighlight(owner.sentence(replacement), owner.start, owner.start + replacement.length)
                } ?: sentenceDragOwner?.let { drag ->
                    SentenceCandidateHighlight(drag.snapshot.sentence, drag.start, drag.end)
                }),
                LocalCorrectionFullScheme provides correctionScheme.takeIf { !doublePinyinKeysShown }) {
            ScaledCandidateBar(candidateBarScaleState.floatValue) {
            val editingEnglish = state.quickSendEditingEnglishWord?.takeIf { state.showQuickSendForm }
            if (editingEnglish != null) {
                val editContext = LocalContext.current
                EnglishMemoryInlineEditBar(
                    originalWord = editingEnglish,
                    initialText = state.quickSendEditingItemText,
                    textColor = visuals.candidateTextColor,
                    accentColor = visuals.candidateAccentColor,
                    inputBgColor = visuals.neutralInputBgColor,
                    onSave = { newText ->
                        when (callbacks.onSaveEnglishMemoryWord?.invoke(editingEnglish, newText)) {
                            com.kingzcheung.xime.settings.EnglishWordMemory.RenameResult.SAVED -> {
                                android.widget.Toast.makeText(editContext, "已更新「${newText.trim()}」", android.widget.Toast.LENGTH_SHORT).show()
                                callbacks.onHideQuickSendForm?.invoke()
                            }
                            com.kingzcheung.xime.settings.EnglishWordMemory.RenameResult.UNCHANGED -> {
                                callbacks.onHideQuickSendForm?.invoke()
                            }
                            com.kingzcheung.xime.settings.EnglishWordMemory.RenameResult.INVALID -> {
                                android.widget.Toast.makeText(editContext, "请输入 2~40 位英文字母（4位以下需含大写，可附带数字）", android.widget.Toast.LENGTH_SHORT).show()
                                QuickSendFormEditTextHolder.editText?.requestFocus()
                            }
                            else -> {
                                android.widget.Toast.makeText(editContext, "未找到该记忆词", android.widget.Toast.LENGTH_SHORT).show()
                                callbacks.onHideQuickSendForm?.invoke()
                            }
                        }
                    },
                    onCancel = { callbacks.onHideQuickSendForm?.invoke() },
                    onFocusChange = { focused -> callbacks.onQuickSendFormFocusChange?.invoke(focused) },
                )
            } else {
            CandidateBar(
                // 写字时手指、手掌、字顶上的点碰到候选栏不算选字（见 HandwritingTouchGuard）
                modifier = Modifier.handwritingCandidateGuard(isHandwritingPage).candidateStrokeGesture(
                    inputPreferences.expandedBarStrokeFilter && candidatePageExpanded && !state.isAsciiMode &&
                        !showHandwritingCandidates && strokeTable != null,
                    ::addCandidateStroke,
                    { strokeDrawing = it },
                    ::updateCandidateStrokeInk,
                )
                    .then(if (holdingBar) Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                .changes.forEach { it.consume() }
                        }
                    }
                } else Modifier)
                    .clipboardPanelExpandGesture().drawWithContent {
                    drawContent()
                    InputLatencyTrace.finish(candidateState.value.traceEventId, "draw-submitted")
                },
                state = if (barPage is KeyboardPage.Overlay || candidateBarState is CandidateBarState.ClipboardDisplay &&
                    viewModel.hasTemporaryHandwriting)
                    CandidateBarState.Idle
                    // 手写页、语音常驻时不出刚复制的内容，但刚到的短信验证码照样出。
                    else if (candidateBarState is CandidateBarState.ClipboardDisplay && (state.voiceSticky || state.isHandwritingMode))
                        CandidateBarState.smsCodeOnly(candidateBarState)
                    else if (holdingBar) barHoldCache.previousBar!! else candidateBarState,
                glidePreviewText = glideCandidatePreview.value,
                isGlidePreview = liveGlide != null || englishGlide != null,
                glideUnderlineRanges = if (sentenceEdit != null) sentenceFlagsToRanges(sentenceCodeGlideFlags, sentenceCode) else cs.glideUnderlineRanges,
                glideBaselinePreedit = if (liveGlide != null) cs.shownPreedit(state.inputProfile) else "",
                directEnglishInput = state.isAsciiMode || state.inputProfile.typesLettersDirectly,
                auxCodeShown = inputPreferences.doublePinyinAuxCode &&
                    (state.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN ||
                        state.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.PINYIN) &&
                    state.inputProfile.layout.kind != com.kingzcheung.xime.settings.LayoutKind.T9 &&
                    !state.isAsciiMode &&
                    cs.isComposing &&
                    sentenceEdit == null &&
                    auxCodeChipShown(
                        auxEnabled = true,
                        doublePinyin = true,
                        isAsciiMode = false,
                        isComposing = true,
                        inputText = cs.inputText,
                        auxActiveInEngine = runCatching {
                            com.kingzcheung.xime.rime.RimeEngine.isInitialized() &&
                                com.kingzcheung.xime.rime.RimeEngine.getInstance().auxCodeActive(state.currentSchemaId)
                        }.getOrDefault(false),
                    ),
                auxCodeOpen = auxCodeChipOpened(cs.inputText),
                page = barPage,
                candidatePageExpanded = candidatePageExpanded,
                strokeFilterLabel = if (strokeActive) candidateStrokeLabel(strokeCode) else "",
                commentsAreGlosses = glossChinese && CandidateGlossary.isLoaded,
                // 展开屏幕键盘时与普通触控键盘保持完全一致，不显示 1234 编号（同时保留首候选拖选局部改词能力）。
                showNumberLabels = false,
                isFloatingMode = state.isFloatingMode,
                isRadicalLookupMode = state.isRadicalLookupMode,
                isVoiceSticky = state.voiceSticky,
                voiceAmplitudeProvider = { voiceAmplitudeState.value },
                voiceRecognitionState = state.voiceRecognitionState,
                voiceModelLoading = state.voiceModelLoading,
                voicePluginName = state.voicePluginName,
                toolbarActions = toolbarQuickActions,
                visuals = CandidateBarVisuals(
                    backgroundColor = visuals.candidateBarBgColor,
                    textColor = visuals.candidateTextColor,
                    dividerColor = visuals.dividerColor,
                    accentColor = visuals.candidateAccentColor,
                    selectedTextColor = visuals.candidateSelectedTextColor,
                    isDarkTheme = state.isDarkTheme,
                    preeditBackgroundColor = visuals.neutralInputBgColor,
                    preserveTextColor = visuals.customPalette.candidateTextArgb != null,
                    preserveSelectedTextColor = visuals.customPalette.candidateSelectedTextArgb != null,
                    diffHighlightColor = visuals.accentColor,
                    toolbarIconColor = visuals.toolbarIconColor,
                    clipboardCapsuleBgColor = visuals.clipboardCapsuleBgColor,
                    clipboardCapsuleTextColor = visuals.clipboardCapsuleTextColor,
                ),
                callbacks = CandidateBarCallbacks(
                    onToggleAuxCode = callbacks.undo.onToggleAuxCode?.let { toggle ->
                        { onHapticFeedback?.invoke(); toggle() }
                    },
                    onVisibleCandidatesChanged = {
                        visibleBarCandidates = it
                        visibleBarCandidateRevision = cs.engineRevision
                        visibleBarUsesExpanded = expandedDataMode
                    },
                    onVisibleAssociationsChanged = { visibleBarAssociations = it },
                    onCancelInput = {
                        if (strokeActive) { clearCandidateStroke(); return@CandidateBarCallbacks }
                        if (sentenceEdit != null) {
                            closeSentenceEdit()
                            viewModel.setCandidatePageExpanded(false)
                            return@CandidateBarCallbacks
                        }
                        closePreeditEditor()
                        toolbarFeedback()
                        viewModel.setCandidatePageExpanded(false)
                        if (showHandwritingCandidates) {
                            clearHandwriting()
                        } else if (candidateBarState is CandidateBarState.AssociationOnly &&
                            cs.pendingEnglishText.isEmpty() && callbacks.onClearAssociation != null) {
                            callbacks.onClearAssociation.invoke()
                        } else {
                            callbacks.onKeyPress("clear_composition", false)
                        }
                    },
                    onDismissClipboardPreview = {
                        toolbarFeedback()
                        callbacks.onDismissClipboardPreview?.invoke()
                    },
                    onOpenClipboard = {
                        toolbarFeedback()
                        callbacks.onDismissClipboardPreview?.invoke()
                        viewModel.showOverlay(OverlayRoute.Clipboard(0))
                    },
                    onClipboardImageSelect = callbacks.onClipboardImageSelect?.let { select ->
                        { image ->
                            callbacks.onClipboardRecordCommitted?.invoke()
                            select(image)
                        }
                    },
                    onExpandClipboardImages = callbacks.onExpandClipboardImages,
                    onCandidateSelect = select@{ index ->
                        if (sentenceEdit != null) {
                            if (index == 0) applySentenceEdit(true)
                            else if (sentenceWordsCode == sentenceCode && sentenceWordsSelection == sentenceSelected)
                                sentenceWordIndices.getOrNull(index - 1)?.let { sentenceWords.getOrNull(it) }?.let { selectSentenceCandidate(it) }
                            return@select
                        }
                        if (liveGlide != null || englishGlide != null) return@select
                        if (!showHandwritingCandidates && !callbacks.isCandidateSnapshotCurrent(cs)) return@select
                        closePreeditEditor()
                        if (showHandwritingCandidates && index in handwritingCandidates.indices) {
                            selectHandwriting(index)
                        } else if (expandedDataMode && !cs.showsCalculator) {
                            // 展开态候选栏数据源=全量列表（筛选态为其单字子列表）：
                            // 位置索引经 railExpanded 换算全局索引再走全局链路
                            val globalIndex = railExpanded.getOrNull(index)?.first
                            if (globalIndex != null) {
                                callbacks.onGlobalCandidateSelect?.let { clearCandidateStroke(); it(globalIndex) }
                            }
                        } else if (strokeActive) {
                            val pageIndex = barIndices.getOrNull(index) ?: return@select
                            clearCandidateStroke()
                            callbacks.onCandidateSelect(pageIndex)
                        } else {
                            clearCandidateStroke()
                            callbacks.onCandidateSelect(index)
                        }
                    },
                    onCandidateStripScrolled = {
                        if (sentenceEdit != null) return@CandidateBarCallbacks
                        // 展开着滑候选栏：收起展开页，候选栏接着用展开列表滑下去，同一个候选不出现两次。
                        if (candidatePageExpanded) {
                            viewModel.setCandidateStripExtended(true)
                            viewModel.setCandidatePageExpanded(false)
                        }
                    },
                    onCandidateStripNearEnd = {
                        // 只在引擎第一页、没有键盘焦点时接：展开列表从第一个候选排起，位置才对得上。
                        if (!candidatePageExpanded && !showHandwritingCandidates && cs.hasNextPage &&
                            !cs.hasPrevPage && cs.candidateFocus == null) callbacks.onExtendCandidateStrip?.invoke()
                    },
                    onCandidateLongPress = { index ->
                        if (sentenceEdit != null) return@CandidateBarCallbacks
                        // 手写候选：读手写列表（不是引擎列表），长按＝忘掉这个字从手写里学到的笔迹
                        val handwritingWord = if (showHandwritingCandidates) handwritingCandidates.getOrNull(index) else null
                        val railEntry = if (expandedDataMode && !showHandwritingCandidates) railExpanded.getOrNull(index) else null
                        val word = railEntry?.second?.text
                            ?: cs.candidates.getOrNull(index)
                        val assocWord = if (!showHandwritingCandidates && word.isNullOrEmpty()) {
                            val assocIndex = if (cs.candidates.isEmpty()) index else index - cs.candidates.size
                            cs.englishDisplayAssociations(visibleAssociations).getOrNull(assocIndex)
                        } else null
                        if (showHandwritingCandidates) {
                            if (!handwritingWord.isNullOrEmpty()) {
                                onHapticFeedback?.invoke()
                                deletePending = DeletePendingWord(handwritingWord,
                                    "忘掉「$handwritingWord」从手写里学到的笔迹？内置的写法和训练样本照常能认。") {
                                    com.kingzcheung.xime.handwriting.HandwritingTemplates.forget(handwritingContext, handwritingWord)
                                }
                            }
                        } else if (!word.isNullOrEmpty()) {
                            onHapticFeedback?.invoke()
                            val editWord = callbacks.onEditEnglishMemoryWord
                                ?.takeIf { callbacks.canEditEnglishWord?.invoke(word) == true }
                            deletePending = DeletePendingWord(
                                word,
                                pin = pinChoice(callbacks, cs, word),
                                onEdit = editWord?.let { edit -> { edit(word) } },
                            ) {
                                if (!callbacks.isCandidateSnapshotCurrent(cs)) return@DeletePendingWord
                                if (railEntry != null) {
                                    callbacks.onGlobalCandidateDelete?.invoke(railEntry.first)
                                } else {
                                    callbacks.onCandidateDelete?.invoke(index)
                                }
                            }
                        } else if (!assocWord.isNullOrEmpty() && callbacks.canForgetAssociation?.invoke(assocWord) == true) {
                            onHapticFeedback?.invoke()
                            val editWord = callbacks.onEditEnglishMemoryWord
                                ?.takeIf { callbacks.canEditEnglishWord?.invoke(assocWord) == true }
                            val assocPin = englishPinChoice(callbacks, cs, assocWord)
                            deletePending = DeletePendingWord(
                                assocWord,
                                if (assocPin != null) null else "不再作为英文补全或纠错候选推荐",
                                pin = assocPin,
                                onEdit = editWord?.let { edit -> { edit(assocWord) } },
                                usePinCardStyle = true,
                            ) {
                                if (!callbacks.isCandidateSnapshotCurrent(cs)) return@DeletePendingWord
                                callbacks.onAssociationDelete?.invoke(assocWord)
                            }
                        }
                    },
                    onSentenceSelectionChange = if (inputPreferences.sentencePartialEditEnabled) {
                        { start, end -> updateSentenceDrag(start, end, cs.engineRevision) }
                    } else null,
                    onSentenceSelectionEnd = if (inputPreferences.sentencePartialEditEnabled) ::endSentenceDrag else null,
                    onSentenceSelection = if (inputPreferences.sentencePartialEditEnabled &&
                        sentenceEdit == null && !showHandwritingCandidates && !glossSwap &&
                        !state.isAsciiMode && usesSentenceDragEdit(state.inputProfile) &&
                        !expandedDataMode && (cs.candidates.firstOrNull()?.length ?: 0) >= 2) { start, end ->
                        val cachedOwner = sentenceDragOwner?.takeIf { it.start == start && it.end == end && it.snapshot.revision == cs.engineRevision }
                        val openSelection: (com.kingzcheung.xime.service.SentenceEditSession?) -> Unit = { owner ->
                            if (owner != null && callbacks.isCandidateSnapshotCurrent(cs)) {
                                // 先预取局部候选再一次性切入 sentenceEdit 与展开页，避免松手瞬间候选栏先闪空再填字。
                                val request = ++sentenceRequest
                                val applyOpened: (com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidates) -> Unit = { result ->
                                    if (request == sentenceRequest && callbacks.isCandidateSnapshotCurrent(cs)) {
                                        closePreeditEditor()
                                        sentenceEdit = owner
                                        sentenceCode = owner.originalCode
                                        sentenceWord = owner.originalWord
                                        sentenceWordCode = owner.originalCode
                                        sentenceConfirmed = emptyList()
            sentenceConfirmedSeparators = emptyList()
                                        sentenceConfirmedGlideFlags = emptyList()
                                        sentenceConfirmedGlideSpans = emptyList()
                                        val initGlideFlags = originalSentenceGlideFlags(owner, cs.shownPreedit(state.inputProfile), cs.glideUnderlineRanges)
                                        sentenceCodeGlideFlags = initGlideFlags
                                        val baseOffset = owner.snapshot.boundaries[owner.start]
                                        val initSpans = ArrayList<SentenceGlideSpan>()
                                        for (idx in owner.start until owner.end) {
                                            val s = (owner.snapshot.boundaries[idx] - baseOffset).coerceIn(0, owner.originalCode.length)
                                            val e = (owner.snapshot.boundaries[idx + 1] - baseOffset).coerceIn(s, owner.originalCode.length)
                                            if (e > s && (s until e).any { i -> initGlideFlags.getOrElse(i) { false } }) {
                                                initSpans.add(SentenceGlideSpan(s, e))
                                            }
                                        }
                                        sentenceCodeGlideSpans = initSpans
                                        sentenceSelected = emptyList()
                                        sentenceChoicesCode = owner.originalCode
                                        sentenceWords = result.words
                                        sentenceWordsCode = owner.originalCode
                                        sentenceWordsSelection = emptyList()
                                        sentenceOptions = result.options
                                        sentenceReplaceOnType = true
                                        sentenceJustSelected = false
                                        callbacks.onSentencePreview?.invoke(owner, owner.originalCode, sentenceFlagsToRanges(initGlideFlags, owner.originalCode))
                                        endSentenceDrag()
                                        viewModel.setCandidatePageExpanded(true)
                                    } else {
                                        endSentenceDrag()
                                    }
                                }
                                val lookup = callbacks.onSentenceCandidates
                                if (lookup != null) lookup.invoke(owner, owner.originalCode, emptyList(), "", applyOpened)
                                else applyOpened(com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidates(emptyList(), emptyList()))
                            } else {
                                endSentenceDrag()
                                if (callbacks.isCandidateSnapshotCurrent(cs)) {
                                    android.widget.Toast.makeText(quickContext, "这句话暂时无法按字对应编码", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        if (cachedOwner != null) openSelection(cachedOwner)
                        else callbacks.onOpenSentenceEdit?.invoke(start, end, cs.engineRevision, openSelection)
                    } else null,
                    onClearAssociation = {
                        toolbarFeedback()
                        if (showHandwritingCandidates) {
                            clearHandwriting()
                        } else {
                            callbacks.onClearAssociation?.invoke()
                        }
                    },
                    onLogoClick = {
                        toolbarFeedback()
                        viewModel.showOverlay(OverlayRoute.Menu)
                    },
                    onBack = {
                        toolbarFeedback()
                        if (inlineEditor.active) inlineEditor.cancel()
                        if (page is KeyboardPage.Overlay) {
                            if (page.route is OverlayRoute.SplitWords) viewModel.popOverlay()
                            else viewModel.closeOverlay()
                        } else if (isHandwritingPage) {
                            callbacks.onHandwritingToggle?.invoke()
                        } else if (showHandwritingCandidates) {
                            clearHandwriting()
                        } else if (page is KeyboardPage.Panel) {
                            viewModel.exitPanel()
                        } else {
                            viewModel.setCandidatePageExpanded(false)
                        }
                    },
                    onHideKeyboard = {
                        toolbarFeedback()
                        callbacks.onHideKeyboard?.invoke()
                        viewModel.resetKeyboard(state.isAsciiMode, state.currentSchemaId)
                    },
                    onSaveQuickActions = {
                        toolbarFeedback()
                        callbacks.onUpdateQuickActions?.invoke(inlineEditor.finish())
                    },
                    onEditQuickActions = startInlineEditing,
                    onShowMoreCandidates = {
                        toolbarFeedback()
                        exitPreeditEditor()
                        candidatePageOpening++
                        viewModel.setCandidatePageExpanded(true)
                        // 拉取跨页全量候选（展开页数据源，含首次展开）
                        if (sentenceEdit == null && candidateBarState !is CandidateBarState.AssociationOnly) callbacks.onRequestExpandedCandidates?.invoke()
                    },
                    onInputTextClick = {
                        if (candidateState.value.inputText.isNotEmpty()) {
                            callbacks.onClipboardSelect?.invoke(candidateState.value.inputText)
                        }
                    },
                    onAssociationSelect = select@{ index ->
                        if (englishGlide != null || liveGlide != null) return@select
                        if (showHandwritingCandidates && index in handwritingCandidates.indices) {
                            selectHandwriting(index)
                        } else {
                            val sourceIndex = if (strokeActive) associationIndices.getOrNull(index) ?: return@select else index
                            callbacks.onAssociationSelect?.let { clearCandidateStroke(); it(sourceIndex) }
                            // 展开着点栏里的联想和点展开页里的一样：上屏后收起。
                            if (candidatePageExpanded) viewModel.setCandidatePageExpanded(false)
                        }
                    },
                    onFavoriteMatchSelect = callbacks.onFavoriteMatchSelect,
                ),
                inlineSuggestions = if (barPage is KeyboardPage.Overlay) emptyList<Any>() else inlineSuggestions,
                showPreeditPreview = preeditEditSession == null,
                floatingPreeditEditor = drawFloatingPreeditEditor,
                onEditPreedit = if (liveGlide == null && englishGlide == null && glideCandidatePreview.value.isEmpty() && !state.isAsciiMode && !isHandwritingPage &&
                    !state.isRadicalLookupMode &&
                    com.kingzcheung.xime.rime.PinyinEditBuffer.supports(state.currentSchemaId) &&
                    callbacks.onOpenPreeditEditor != null) ({ letters: Int? ->
                    // 点在拼音哪里，打开会话时就在同一条队列任务里直接定位到该光标，不先画旧光标。
                    openPreeditEditor(letters)
                }) else null,
            )
            }
            }
            }
            }
            // 量候选栏的顶边：不占地方的标记，位置就是上面各栏加起来的高度。
            Spacer(Modifier.onPlaced { aboveCandidateBarPx.intValue = it.positionInParent().y.roundToInt() })
            // Opening a tool must not insert a row and shrink the underlying handwriting canvas.
            if (!state.handwritingExpanded || candidatePageExpanded) renderCandidateBar(renderPage)

            val renderExpandedCandidates: @Composable () -> Unit = {
                val cs = candidateState.value
                // 候选展开页：候选栏的在位展开态（顶部即真实候选栏，实时跟随编码/删除变化）。
                // 数据源为服务层的跨页全量候选（expandedCandidates），行分组惰性渲染
                // （LazyColumn 只画可见行），可上下滑动 + 翻页键滚动一屏，不驱动 rime 翻页。
                val allExpanded = candidateState.value.expandedCandidates
                val strokeActive = strokeCode.isNotEmpty() && strokeTable != null
                val associationIndices = cs.associationCandidates.indices.filter {
                    !strokeActive || strokeTable!!.matches(cs.associationCandidates[it], strokeCode)
                }
                val visibleAssociations = associationIndices.map { cs.associationCandidates[it] }
                // 左栏符号复刻当前键盘左栏：九键/笔画各自的可自定义 side_symbols
                // （configVersion 参与重组，保证设置改动后刷新）；其余布局用默认快捷符号
                val configVersion by KeysConfigHelper.configVersion.collectAsStateWithLifecycle()
                val railFullWidth = LocalKeyboardPunctuation.current?.full ?: true
                val customRailSymbols = remember(configVersion, keyboardState, railFullWidth) {
                    when (keyboardState) {
                        is KeyboardLayoutState.T9Pinyin -> SideSymbolTarget.T9.defaults(railFullWidth)
                        is KeyboardLayoutState.Stroke -> SideSymbolTarget.STROKE.defaults(railFullWidth)
                        else -> null
                    }
                }
                val isT9Layout = keyboardState is KeyboardLayoutState.T9Pinyin
                val syllableRevision = candidateState.value.engineRevision
                val canChooseSyllable = sentenceEdit == null && !isT9Layout && !state.isAsciiMode &&
                    state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE &&
                    state.inputProfile.capabilities.editablePinyin && candidateState.value.isComposing
                val activeEncoding = com.kingzcheung.xime.settings.InputEncodingResolver
                    .resolve(state.inputProfile, state.currentSchemaId)
                val encodingCacheKey = activeEncoding.cacheKey
                var syllableChoices by remember(state.inputSessionId, state.currentSchemaId, encodingCacheKey) {
                    mutableStateOf<com.kingzcheung.xime.rime.PinyinSyllableChoices?>(null)
                }
                var syllableRequest by remember { mutableIntStateOf(0) }
                LaunchedEffect(canChooseSyllable, syllableRevision, state.inputSessionId, state.currentSchemaId, encodingCacheKey) {
                    val request = ++syllableRequest
                    if (!canChooseSyllable) syllableChoices = null
                    else callbacks.onRequestPinyinSyllables?.invoke(syllableRevision) { choices ->
                        if (request == syllableRequest && candidateState.value.engineRevision == syllableRevision &&
                            (choices != null || !candidateState.value.isComposing)) {
                            syllableChoices = stabilizeSyllableOrder(syllableChoices, choices)
                        }
                    }
                    try { kotlinx.coroutines.awaitCancellation() }
                    finally { if (request == syllableRequest) syllableRequest++ }
                }
                val railPinyinOptions =
                    if (isT9Layout) t9Controller.firstOptions.map { it.pinyin }
                    else syllableChoices?.labels.orEmpty()
                val railPinyinNear = if (isT9Layout) t9Controller.firstOptions.map { it.near } else emptyList()
                val railSelectedPinyinIndex =
                    if (isT9Layout && t9Controller.leftPanelState ==
                        T9InputController.LeftPanelState.SELECTION
                    ) t9Controller.firstOptions.indexOf(t9Controller.selectedOption)
                    else if (!isT9Layout) syllableChoices?.selectedIndex ?: -1 else -1
                // 仅过滤并保留引擎索引；换行在候选区测得实际可用宽度后进行。
                val glossExpanded = CandidateGlossary.shouldUseChineseGloss(
                    isAsciiMode = state.isAsciiMode,
                    isRadicalLookupMode = state.isRadicalLookupMode,
                    profile = state.inputProfile,
                    preeditText = cs.preeditText,
                )
                val expandedGlossRevision = CandidateGlossary.revision * 31 + com.kingzcheung.xime.rime.AuxCodeComments.revision
                val currentEntries = remember(allExpanded, singleCharFilter, visibleBarCandidates, glossExpanded, expandedGlossRevision, strokeCode, strokeTable, strokeActive) {
                    ExpandedCandidatePager.filterIndices(allExpanded, singleCharFilter).filter { gi ->
                        !strokeActive || strokeTable!!.matches(allExpanded[gi].text, strokeCode)
                    }.map { gi ->
                        val comment = allExpanded[gi].comment
                        val displayComment = when {
                            glossExpanded && CandidateGlossary.isLoaded -> CandidateGlossary.annotate(allExpanded[gi].text, comment)
                            glossExpanded && com.kingzcheung.xime.rime.AuxCodeComments.isActive -> com.kingzcheung.xime.rime.AuxCodeComments.annotate(allExpanded[gi].text, comment)
                            else -> comment
                        }
                        CandidateEntry(allExpanded[gi].text, displayComment, gi)
                    }.let { entries ->
                        // Exclude only the exact rendered prefix; preserve native selection indices.
                        remainingCandidates(entries, visibleBarCandidates)
                    }
                }
                var lastExpandedFrame by remember(candidatePageOpening, state.inputSessionId, singleCharFilter, strokeCode) {
                    mutableStateOf(0L to emptyList<CandidateEntry>())
                }
                val expandedReady = cs.expandedCandidatesLoaded && visibleBarUsesExpanded &&
                    visibleBarCandidateRevision == cs.engineRevision
                SideEffect {
                    if (expandedReady) lastExpandedFrame = cs.engineRevision to currentEntries
                }
                // Keep the previous frame until both sides have measured the new revision.
                val expandedEntries = if (!expandedReady && cs.candidates.isNotEmpty()) lastExpandedFrame.second else currentEntries
                val displayedExpandedRevision = if (!expandedReady && cs.candidates.isNotEmpty()) lastExpandedFrame.first else cs.engineRevision
                val candidateQwerty = remember(configVersion, keyboardState, state.inputProfile,
                    inputPreferences.splitKeyboardEnabled, underlyingPage) {
                    val ascii = keyboardState is KeyboardLayoutState.English
                    val usesQwerty = underlyingPage == KeyboardPage.Main(MainType.FULL) &&
                        (ascii || keyboardState is KeyboardLayoutState.Chinese &&
                            state.inputProfile.layout.kind in setOf(
                                com.kingzcheung.xime.settings.LayoutKind.ALPHABETIC,
                                com.kingzcheung.xime.settings.LayoutKind.MERGED))
                    if (!usesQwerty) null else {
                        val custom = KeysConfigHelper.letterLayout(state.currentSchemaId, ascii)
                        candidateQwertyGeometry(custom?.typingRows() ?: KeysConfigHelper.getKeyRows(state.currentSchemaId, ascii),
                            fourteenKey = !ascii && state.inputProfile.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14,
                            custom = custom != null,
                            split = inputPreferences.splitKeyboardEnabled && supportsSplitKeyboard(state.currentSchemaId, ascii))
                    }
                }
                val barAssociationCount = visibleBarAssociations.size
                val candidatesLoading = sentenceEdit == null && !expandedReady && cs.candidates.isNotEmpty()
                val expectScrollForward = when {
                    sentenceEdit != null -> sentenceWords.size - visibleBarCandidates.drop(1).size > 16
                    cs.expandedCandidatesLoaded -> currentEntries.size > 16 || (visibleAssociations.size - barAssociationCount) > 16
                    else -> (!strokeActive && !singleCharFilter && cs.hasNextPage) ||
                        (cs.candidates.size - visibleBarCandidates.size) > 16 ||
                        (visibleAssociations.size - barAssociationCount) > 16
                }
                val hideExpandedPreedit = !inputPreferences.showPreeditPreview &&
                    !inputPreferences.showPreeditOnExpandedCandidates
                val computedSyllableHighlight = when {
                    sentenceEdit != null -> PreeditSyllableHighlight(
                        sentenceOwner = sentenceEdit!!.takeIf { sentenceConfirmed.isEmpty() && sentenceCode == it.originalCode },
                        sentenceSubToken = if (sentenceConfirmed.isEmpty() && sentenceCode == sentenceEdit!!.originalCode &&
                            sentenceOptions.isNotEmpty() && sentenceWordsCode == sentenceCode && sentenceSelected.isNotEmpty()
                        ) {
                            sentenceSelected.size to true
                        } else null,
                    )
                    hideExpandedPreedit -> null
                    isT9Layout && t9Controller.selectionHistory.isNotEmpty() ->
                        PreeditSyllableHighlight(
                            syllableTokenIndex = t9Controller.selectionHistory.size - 1,
                        )
                    isT9Layout -> null
                    else -> com.kingzcheung.xime.rime.pinyinSyllableHighlightToken(syllableChoices)?.let {
                        PreeditSyllableHighlight(syllableTokenIndex = it)
                    }
                }
                SideEffect {
                    if (preeditSyllableHighlightState.value != computedSyllableHighlight) {
                        preeditSyllableHighlightState.value = computedSyllableHighlight
                    }
                    val owner = sentenceEdit
                    if (owner != null) {
                        callbacks.onInputBoxSyllableHighlightChanged?.invoke(null)
                        callbacks.onSentenceHighlightSubToken?.invoke(owner, computedSyllableHighlight?.sentenceSubToken)
                    } else {
                        callbacks.onInputBoxSyllableHighlightChanged?.invoke(computedSyllableHighlight?.syllableTokenIndex)
                    }
                }
                DisposableEffect(Unit) {
                    onDispose {
                        preeditSyllableHighlightState.value = null
                        callbacks.onInputBoxSyllableHighlightChanged?.invoke(null)
                    }
                }
                CandidatePage(
                    state = CandidatePageState(
                        candidates = sentenceEdit?.let {
                            val entries = sentenceWords.mapIndexedNotNull { index, word ->
                                if (!strokeActive || strokeTable!!.matches(word.text, strokeCode)) CandidateEntry(word.text, globalIndex = index) else null
                            }
                            remainingCandidates(entries, visibleBarCandidates.drop(1))
                        } ?: expandedEntries,
                        engineRevision = displayedExpandedRevision,
                        associationCandidates = if (sentenceEdit != null) emptyList() else visibleAssociations.drop(barAssociationCount),
                        candidatesLoading = candidatesLoading,
                        expectScrollForward = expectScrollForward,
                        strokeInputActive = (inputPreferences.expandedGridStrokeFilter || strokeWindow) &&
                            !state.isAsciiMode && !showHandwritingCandidates && strokeTable != null,
                        onStroke = ::addCandidateStroke,
                        onStrokeDrawing = { strokeDrawing = it },
                        onStrokeInk = ::updateCandidateStrokeInk,
                        backgroundColor = visuals.keyboardBgColor,
                        textColor = visuals.candidateTextColor,
                        keyBackgroundColor = visuals.keyBgColor,
                        keyTextColor = visuals.keyTextColor,
                        bottomPaddingDp = 0,
                        singleCharFilter = singleCharFilter,
                        railSymbols = if (sentenceEdit != null || canChooseSyllable && activeEncoding.hasMultiLetterKeys) emptyList() else customRailSymbols?.takeIf { it.isNotEmpty() },
                        railPinyinOptions = if (sentenceEdit != null) sentenceOptions.map { it.pinyin } else railPinyinOptions,
                        railPinyinNear = railPinyinNear,
                        choosingMergedLetter = syllableChoices?.letterGroup != null,
                        railSelectedPinyinIndex = if (sentenceEdit != null) sentenceOptions.indexOfFirst { it.selected } else railSelectedPinyinIndex,
                        railLockedPinyin = if (sentenceEdit != null) sentenceSelected.lastOrNull()?.pinyin
                            else if (!hideExpandedPreedit) null
                            else if (!isT9Layout) syllableChoices?.lastChosenPinyin
                            else t9Controller.selectedOption?.pinyin?.takeIf {
                                t9Controller.leftPanelState == T9InputController.LeftPanelState.SELECTION
                            },
                        railAccentColor = visuals.accentColor,
                        enterKeyText = if (sentenceEdit?.let { owner ->
                                sentenceConfirmed.isEmpty() &&
                                    sentenceCode == owner.originalCode &&
                                    (sentenceWord.isEmpty() || sentenceWord == owner.originalWord)
                            } == true) "取消" else "回车",
                        matchT9Geometry = isT9Layout,
                        qwertyGeometry = candidateQwerty,
                        floating = state.isFloatingMode,
                        forceShowComments = state.isRadicalLookupMode,
                        spacingSection = numberKeyboardSpacingSection(state.inputProfile, state.isAsciiMode),
                        shadowEnabled = kbShadow.enabled,
                        shadowElevation = kbShadow.elevation.dp,
                        shadowShapeRadius = kbShadow.shapeRadius.dp,
                    ),
                    callbacks = CandidatePageCallbacks(
                        onCandidateSelect = { entry ->
                            if (sentenceEdit != null) {
                                if (sentenceWordsCode == sentenceCode && sentenceWordsSelection == sentenceSelected) sentenceWords.getOrNull(entry.globalIndex)?.let {
                                    selectSentenceCandidate(it)
                                }
                                return@CandidatePageCallbacks
                            }
                            if (!expandedReady || !candidateState.value.expandedCandidatesLoaded) return@CandidatePageCallbacks
                            if (!callbacks.isCandidateSnapshotCurrent(cs)) return@CandidatePageCallbacks
                            // entry.globalIndex 即跨页全局索引（引擎侧 select_candidate）
                            callbacks.onGlobalCandidateSelect?.let { clearCandidateStroke(); it(entry.globalIndex) }
                        },
                        onCandidateLongPress = { entry ->
                            if (sentenceEdit != null) return@CandidatePageCallbacks
                            if (!expandedReady || !candidateState.value.expandedCandidatesLoaded) return@CandidatePageCallbacks
                            // 长按删除自造词：与候选栏共用确认弹窗
                            val word = cs.expandedCandidates
                                .getOrNull(entry.globalIndex)?.text
                            if (!word.isNullOrEmpty()) {
                                onHapticFeedback?.invoke()
                                val editWord = callbacks.onEditEnglishMemoryWord
                                    ?.takeIf { callbacks.canEditEnglishWord?.invoke(word) == true }
                                deletePending = DeletePendingWord(
                                    word,
                                    pin = pinChoice(callbacks, cs, word),
                                    onEdit = editWord?.let { edit -> { edit(word) } },
                                ) {
                                    if (!callbacks.isCandidateSnapshotCurrent(cs)) return@DeletePendingWord
                                    callbacks.onGlobalCandidateDelete?.invoke(entry.globalIndex)
                                }
                            }
                        },
                        onToggleSingleCharFilter = {
                            onHapticFeedback?.invoke()
                            viewModel.toggleSingleCharFilter()
                            if (viewModel.singleCharFilter.value) callbacks.onSingleCharFilterOn?.invoke()
                        }.takeIf { sentenceEdit == null && (cs.isComposing || cs.candidates.isNotEmpty()) },
                        onAssociationSelect = select@{ index ->
                            val sourceIndex = associationIndices.getOrNull(index + barAssociationCount) ?: return@select
                            val word = cs.associationCandidates.getOrNull(sourceIndex) ?: return@select
                            val current = candidateState.value
                            if (cs.pendingEnglishText != current.pendingEnglishText ||
                                current.associationCandidates.getOrNull(sourceIndex) != word) return@select
                            callbacks.onAssociationSelect?.let { clearCandidateStroke(); it(sourceIndex) }
                            viewModel.setCandidatePageExpanded(false)
                        },
                        onAssociationLongPress = longPress@{ index ->
                            if (sentenceEdit != null) return@longPress
                            val sourceIndex = associationIndices.getOrNull(index + barAssociationCount) ?: return@longPress
                            val assocWord = cs.associationCandidates.getOrNull(sourceIndex) ?: return@longPress
                            if (callbacks.canForgetAssociation?.invoke(assocWord) == true) {
                                onHapticFeedback?.invoke()
                                val editWord = callbacks.onEditEnglishMemoryWord
                                    ?.takeIf { callbacks.canEditEnglishWord?.invoke(assocWord) == true }
                                val assocPin = englishPinChoice(callbacks, cs, assocWord)
                                deletePending = DeletePendingWord(
                                    assocWord,
                                    if (assocPin != null) null else "不再作为英文补全或纠错候选推荐",
                                    pin = assocPin,
                                    onEdit = editWord?.let { edit -> { edit(assocWord) } },
                                    usePinCardStyle = true,
                                ) {
                                    if (!callbacks.isCandidateSnapshotCurrent(cs)) return@DeletePendingWord
                                    callbacks.onAssociationDelete?.invoke(assocWord)
                                }
                            }
                        },
                        onRailPinyinSelect = { index ->
                            if (sentenceEdit != null) {
                                val owner = sentenceEdit
                                val option = sentenceOptions.getOrNull(index).takeIf { sentenceWordsCode == sentenceCode }
                                if (owner != null && option != null) {
                                    clearCandidateStroke()
                                    sentenceSelected = sentenceSelected.takeWhile { it.end <= option.start } + option
                                    refreshSentenceWords(owner)
                                }
                            } else if (isT9Layout) {
                                // 与九键键盘左栏同语义：切换音节选项，引擎重组后
                                // 服务层重拉全量候选，展开页内容随之刷新
                                t9Controller.firstOptions.getOrNull(index)?.let {
                                    t9Controller.onChoiceSelected(it)
                                }
                            } else {
                                val snapshot = syllableChoices
                                if (snapshot != null && snapshot.inputText == candidateState.value.inputText) {
                                    val undo = callbacks.onUndoPinyinSyllable
                                    val applyChoices: (com.kingzcheung.xime.rime.PinyinSyllableChoices?) -> Unit = { updated ->
                                        if (updated != null &&
                                            updated.inputSessionId == state.inputSessionId &&
                                            updated.schemaId == state.currentSchemaId &&
                                            updated.inputText == candidateState.value.inputText) {
                                            syllableChoices = stabilizeSyllableOrder(syllableChoices, updated)
                                        }
                                    }
                                    if (index == snapshot.selectedIndex && snapshot.chosen > 0 && undo != null) {
                                        undo(snapshot, {}, applyChoices)
                                    } else {
                                        callbacks.onSelectPinyinSyllable?.invoke(snapshot, index, applyChoices)
                                    }
                                }
                            }
                        },
                        onRailPinyinUndo = {
                            if (sentenceEdit != null) {
                                val owner = sentenceEdit
                                if (owner != null && sentenceSelected.isNotEmpty()) {
                                    clearCandidateStroke()
                                    sentenceSelected = sentenceSelected.dropLast(1)
                                    refreshSentenceWords(owner)
                                }
                            } else if (isT9Layout) {
                                if (t9Controller.leftPanelState == T9InputController.LeftPanelState.SELECTION) {
                                    t9Controller.onDeleted {}
                                }
                            } else {
                                val snapshot = syllableChoices
                                val undo = callbacks.onUndoPinyinSyllable
                                if (snapshot != null && snapshot.chosen > 0 && undo != null &&
                                    snapshot.inputText == candidateState.value.inputText) {
                                    val applyChoices: (com.kingzcheung.xime.rime.PinyinSyllableChoices?) -> Unit = { updated ->
                                        if (updated != null &&
                                            updated.inputSessionId == state.inputSessionId &&
                                            updated.schemaId == state.currentSchemaId &&
                                            updated.inputText == candidateState.value.inputText) {
                                            syllableChoices = stabilizeSyllableOrder(syllableChoices, updated)
                                        }
                                    }
                                    if (snapshot.selectedIndex >= 0 && snapshot.chosen >= 2) {
                                        // 最后音节已高亮时顶部显示的是「‹ 上一个音节」：点击它回退到上一个音节。
                                        undo(snapshot, {}) { mid ->
                                            if (mid != null && mid.chosen > 0 && mid.inputText == candidateState.value.inputText) {
                                                undo(mid, { applyChoices(mid) }, applyChoices)
                                            } else {
                                                applyChoices(mid)
                                            }
                                        }
                                    } else {
                                        undo(snapshot, {}, applyChoices)
                                    }
                                }
                            }
                        },
                        onCommitText = { text ->
                            if (customRailSymbols != null) {
                                // 九键/笔画左栏符号：与键盘本体左栏同路径（onKeyPress，
                                // 由 rime punctuator 决定顶屏/上屏行为）
                                callbacks.onKeyPress(text, false)
                            } else {
                                callbacks.onCommitText?.invoke(text)
                            }
                        },
                        onDelete = {
                            if (strokeCode.isNotEmpty()) {
                                strokeCode = strokeCode.dropLast(1)
                                if (strokeCode.isEmpty()) strokeWindow = false
                            } else if (isT9Layout) {
                                // 与九键键盘本体退格键（T9KeyboardLayout.handleDelete）
                                // 完全同路径：T9 撤销模型（删未分配数字/撤销左栏选择/
                                // 撤销上屏），buffer→rime 经 FlushRimeInput 同步；
                                // 引擎不消费时才转服务层普通删除。此前直接走
                                // onKeyPress("delete") 缺 flush，T9 buffer 已回退但
                                // rime composition 不刷新，表现为连按多次才删掉
                                t9Controller.onDeleted { result ->
                                    when (result) {
                                        T9InputController.DeleteResult.UNDO_COMMIT ->
                                            t9Controller.clearRimeAndResend()
                                        T9InputController.DeleteResult.NOT_CONSUMED ->
                                            callbacks.onKeyPress("delete", false)
                                        else -> {}
                                    }
                                }
                            } else {
                                // 与九键左栏同一规则：选过拼音时，删除键先撤销最后选的那个拼音，没有可撤销的才删字。
                                val snapshot = syllableChoices
                                val undo = callbacks.onUndoPinyinSyllable
                                if (snapshot != null && snapshot.chosen > 0 && undo != null &&
                                    snapshot.inputText == candidateState.value.inputText) {
                                    undo(snapshot, { callbacks.onKeyPress("delete", false) }) { updated ->
                                        if (updated != null &&
                                            updated.inputSessionId == state.inputSessionId &&
                                            updated.schemaId == state.currentSchemaId &&
                                            updated.inputText == candidateState.value.inputText) {
                                            syllableChoices = stabilizeSyllableOrder(syllableChoices, updated)
                                        }
                                    }
                                } else {
                                    callbacks.onKeyPress("delete", false)
                                }
                            }
                        },
                        onClearStrokeFilter = if (strokeCode.isNotEmpty()) ::clearCandidateStroke else null,
                        onClear = { callbacks.onKeyPress("clear_all", false) },
                        onEnter = {
                            callbacks.onKeyPress("enter", false)
                        },
                        onKeyPressDown = callbacks.onKeyPressDown,
                        onKeyRelease = callbacks.onKeyRelease,
                        onClearComposition = { callbacks.onKeyPress("clear_composition", false) },
                        onUndoClear = { callbacks.onKeyPress("undo_clear", false) },
                    ),
                    pageScrollEvents = viewModel.expandedPageScrollEvents,
                    onHapticFeedback = onHapticFeedback,
                    modifier = visuals.panelMaterial.fillMaxSize()
                )
            }
            val spaceStrokeController = remember(candidatePageExpanded, state.isAsciiMode, showHandwritingCandidates, strokeTable, state.inputSessionId, state.currentSchemaId, inputPreferences.spaceStrokeFilter) {
                SpaceStrokeController(
                    canTrigger = {
                        inputPreferences.spaceStrokeFilter &&
                            !candidatePageExpanded && !state.isAsciiMode && !showHandwritingCandidates && strokeTable != null &&
                            candidateState.value.let { cs ->
                                cs.isComposing || cs.candidates.isNotEmpty() || cs.associationCandidates.isNotEmpty()
                            }
                    },
                    onDrawingChanged = { strokeDrawing = it },
                    onInkPoint = ::updateCandidateStrokeInk,
                    onStrokeTriggered = { ch ->
                        addCandidateStroke(ch)
                        if (!candidatePageExpanded && sentenceEdit == null && candidateState.value.candidates.isNotEmpty()) {
                            callbacks.onExtendCandidateStrip?.invoke()
                        }
                    },
                )
            }
            val parentDeleteDrag = LocalDeleteDrag.current
            val underlayDeleteDrag: (() -> DeleteDragSession)? = remember(parentDeleteDrag, state.inputSessionId, state.currentSchemaId) {
                parentDeleteDrag?.let { upstreamFactory ->
                    {
                        val initialStrokes = strokeCode
                        if (initialStrokes.isEmpty() && !strokeDeleteTouchLocked) {
                            upstreamFactory()
                        } else {
                            // 只要起手时存在笔画（或本轮删除已锁定），整次滑动只能删/清笔画，抬手并重新按下前绝不删编码。
                            strokeDragActive = true
                            var forwardDir = false
                            DeleteDragSession(
                                move = { signed ->
                                    if (signed < 0) forwardDir = true
                                    if (!forwardDir && initialStrokes.isNotEmpty()) {
                                        val count = kotlin.math.abs(signed)
                                        val nextStrokes = initialStrokes.dropLast(count.coerceAtMost(initialStrokes.length))
                                        strokeCode = nextStrokes
                                        strokeWindow = nextStrokes.isNotEmpty()
                                    }
                                },
                                finish = {
                                    strokeDragActive = false
                                    strokeDeleteTouchLocked = false
                                },
                            )
                        }
                    }
                }
            }
            val unifiedKeyOverlayHost = remember { UnifiedKeyOverlayHost() }
            androidx.compose.runtime.CompositionLocalProvider(
                LocalSpaceStrokeController provides spaceStrokeController,
                LocalStrokeFilterBackspace provides ::popCandidateStroke,
                LocalStrokeDeleteRelease provides { strokeDeleteTouchLocked = false },
                LocalDeleteDrag provides underlayDeleteDrag,
                LocalUnifiedKeyOverlayHost provides unifiedKeyOverlayHost,
            ) {
            val clipboardPanel = LocalClipboardPanelExpansion.current
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .registerUnifiedKeyOverlayHost(unifiedKeyOverlayHost)
                    .drawWithContent {
                        val dropPx = clipboardPanel?.let {
                            it.visualDropDp * density
                        } ?: 0f
                        if (dropPx > 0.5f) {
                            clipRect(bottom = (size.height - dropPx).coerceAtLeast(0f)) {
                                this@drawWithContent.drawContent()
                            }
                        } else {
                            drawContent()
                        }
                    }
                    .testTag("keyboard-underlay")
            ) {
            val stableUnderlayState = if (clipboardPanel != null) {
                val normal = state.copy(keyboardHeightDp = clipboardPanel.collapsedHeight)
                remember(normal) { normal }
            } else state
            // 换布局（26/14/9、全键/手写/语音）或进出数字、常用符号页时新键盘快速淡入；不吞连点。
            // 中英切换不算换布局：直接换字，不淡入（深色主题下淡入看起来像黑了一下）。
            // 符号页收起（直接换页，没有揭幕）回到键盘时，键盘也同样淡入。
            val symbolPageShown = (page as? KeyboardPage.Overlay)?.route is OverlayRoute.Symbol
            val underlayCovered = (candidatePageExpanded || effectiveOverlayVisible) && !state.handwritingExpanded
            // 用独立父 Layout 在覆盖面板打开时跳过子节点 place，使底层按键 LayoutNode.isPlaced=false 彻底摘离渲染树，
            // 同时保持组合与测量状态不断开，关闭面板零重建开销；主键盘/手写/数字页之间直接切换不做淡入，避免首帧残影。
            PlaceOnlyWhen(placed = !underlayCovered, modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalKeyboardUnderlayCovered provides underlayCovered) {
            Column(Modifier.clipboardUnderlaySize(clipboardPanel, state.keyboardHeightDp).fillMaxSize()
                // 展开候选页和覆盖面板与按键同格（全屏手写除外）：所有主题（含纯色不透明主题）铺满时首帧即整层不画底层按键，避免首次冷打开 Lazy/Pager 面板时透出一帧残影。
                .excludeRevealedKeyboardPanels(candidatePageExpanded || effectiveOverlayVisible, candidateReveal, overlayReveal,
                    covering = (if (candidatePageExpanded) candidateReveal else if (effectiveOverlayVisible) overlayReveal else null)
                        .takeIf { !state.handwritingExpanded }).then(
                if (candidatePageExpanded || effectiveOverlayVisible) Modifier.clearAndSetSemantics {} else Modifier
            // 全屏手写开着工具面板时书写区仍露在面板上方，照旧不动它。
            ).blockCoveredKeyboardTouches(underlayCovered)) {
            val isMainKeyboard = underlyingPage is KeyboardPage.Main
            if (isMainKeyboard) {
                val mainType = (underlyingPage as KeyboardPage.Main).type
                when (mainType) {
                    MainType.FULL -> {
                        val suppressCursorMove = remember { mutableStateOf(false) }
                        val strokeKeyAreaEnabled = inputPreferences.keyboardStrokeFilter &&
                            !(keyboardState is KeyboardLayoutState.T9Pinyin && ToolbarButton.GLIDE.gestureOn(inputPreferences, chinese = true, nine = true)) &&
                            !(keyboardState is KeyboardLayoutState.Chinese && ToolbarButton.GLIDE.gestureOn(inputPreferences, chinese = true, nine = false)) &&
                            keyboardState !is KeyboardLayoutState.Stroke &&
                            keyboardState !is KeyboardLayoutState.English
                        val strokeKeyAreaCanTrigger: () -> Boolean = {
                            !candidatePageExpanded && !state.isAsciiMode && !showHandwritingCandidates &&
                                strokeTable != null && sentenceEdit == null &&
                                (strokeCode.isNotEmpty() || candidateState.value.let { cs ->
                                    !cs.isShowingRecentClipboard && (cs.isComposing || cs.candidates.isNotEmpty())
                                })
                        }
                        val cursorMod = keyboardSwipeCursor(
                            onCursorMove = callbacks.onCursorMove,
                            inputPreferences = inputPreferences,
                            suppressCursorMove = suppressCursorMove,
                            canTrigger = { !(strokeKeyAreaEnabled && strokeKeyAreaCanTrigger()) },
                        )
                        val keyAreaStrokeMod = Modifier.keyboardAreaStrokeGesture(
                            enabled = strokeKeyAreaEnabled,
                            isT9 = keyboardState is KeyboardLayoutState.T9Pinyin,
                            canTrigger = strokeKeyAreaCanTrigger,
                            deferDownwardSwipe = {
                                (inputPreferences.cornerSymbolInput && inputPreferences.symbolInputMode == SymbolInputMode.SWIPE_UP) ||
                                    inputPreferences.chineseLetterSwipes.isNotEmpty() ||
                                    inputPreferences.scopedChineseLetterSwipes.isNotEmpty()
                            },
                            downwardActivationDp = maxOf(inputPreferences.symbolSwipeDp * 1.55f, 80f),
                            onStroke = { ch ->
                                addCandidateStroke(ch)
                                if (!candidatePageExpanded && sentenceEdit == null && candidateState.value.candidates.isNotEmpty()) {
                                    callbacks.onExtendCandidateStrip?.invoke()
                                }
                            },
                            onDrawing = { strokeDrawing = it },
                            onInk = ::updateCandidateStrokeInk,
                        )

                        val fullScreenOnKeyPress: (String) -> Unit = { key ->
                            when (key) {
                                "shift" -> viewModel.toggleShift()
                                "shift_single" -> viewModel.singleTapShift()
                                "shift_caps" -> viewModel.doubleTapShift()
                                // 拼音留在候选栏，点符号时连同字母原样上屏（和九键一致）。
                                "symbol", "mode_change", "mode_change_symbol" -> viewModel.showOverlay(OverlayRoute.Symbol)
                                "number", "mode_change_number" -> viewModel.enterPanel(PanelType.NUMBER)
                                // Keep legacy configuration commands compatible; default keys use the direct symbol route.
                                "mode_change_common_symbol" -> {
                                    callbacks.onCommitTypedBeforeModeChange?.invoke()
                                    viewModel.enterPanel(PanelType.COMMON_SYMBOL)
                                }
                                "emoji" -> viewModel.showOverlay(OverlayRoute.Emoji)
                                else -> {
                                    // 连续触摸可能早于下一次重组，提交时读取真实 Shift 状态；显式选出的小写（长按或大写锁定时从 Shift 滑出）不再转大写。
                                    val shift = viewModel.shiftMode.value
                                    if (com.kingzcheung.xime.service.ExplicitLowercase.peek(key)) {
                                        callbacks.onKeyPress(key, false)
                                    } else {
                                        callbacks.onKeyPress(shift.applyToKey(key), shift.isShifted)
                                    }
                                    viewModel.onCharacterTyped()
                                }
                            }
                        }
                        val numberOnKeyPress: (String) -> Unit = { key ->
                            when (key) {
                                "abc" -> viewModel.returnToTextKeyboard()
                                "symbol" -> {
                                    viewModel.showOverlay(OverlayRoute.Symbol)
                                }
                                "emoji" -> {
                                    viewModel.showOverlay(OverlayRoute.Emoji)
                                }
                                else -> callbacks.onKeyPress(key, false)
                            }
                        }
                        val symbolOnKeyPress: (String) -> Unit = { key ->
                            when (key) {
                                "abc" -> viewModel.returnToTextKeyboard()
                                "?123" -> viewModel.enterPanel(PanelType.NUMBER)
                                else -> callbacks.onKeyPress(key, false)
                            }
                        }
                        val commonSymbolOnKeyPress: (String) -> Unit = { key ->
                            when (key) {
                                "abc" -> viewModel.returnToTextKeyboard()
                                "number" -> {
                                    viewModel.enterPanel(PanelType.NUMBER)
                                }
                                "symbol" -> {
                                    viewModel.showOverlay(OverlayRoute.Symbol)
                                }
                                "emoji" -> {
                                    viewModel.showOverlay(OverlayRoute.Emoji)
                                }
                                else -> callbacks.onKeyPress(key, false)
                            }
                        }
                        val strokeOnKeyPress: (String) -> Unit = { key ->
                            when (key) {
                                "abc" -> viewModel.setKeyboardState(keyboardState.transition(
                                    KeyboardLayoutAction.SwitchToFull, state.isAsciiMode
                                ))
                                "number" -> viewModel.enterPanel(PanelType.NUMBER)
                                "symbol" -> viewModel.showOverlay(OverlayRoute.Symbol)
                                "emoji" -> viewModel.showOverlay(OverlayRoute.Emoji)
                                else -> callbacks.onKeyPress(key, false)
                            }
                        }
                        val t9OnKeyPress: (String) -> Unit = { key ->
                            when (key) {
                                "abc" -> viewModel.setKeyboardState(
                                    initialKeyboardLayoutState(state.isAsciiMode, state.currentSchemaId)
                                )
                                "number" -> viewModel.enterPanel(PanelType.NUMBER)
                                "symbol" -> viewModel.showOverlay(OverlayRoute.Symbol)
                                "emoji" -> viewModel.showOverlay(OverlayRoute.Emoji)
                                "ime_switch" -> {
                                    callbacks.onCommitTypedBeforeModeChange?.invoke()
                                    callbacks.onKeyPress(key, false)
                                }
                                else -> callbacks.onKeyPress(key, false)
                            }
                        }
                        val currentOnKeyPress = when (keyboardState) {
                            is KeyboardLayoutState.Chinese,
                            is KeyboardLayoutState.English -> fullScreenOnKeyPress
                            is KeyboardLayoutState.Number -> numberOnKeyPress
                            is KeyboardLayoutState.CommonSymbol -> commonSymbolOnKeyPress
                            is KeyboardLayoutState.Stroke -> strokeOnKeyPress
                            is KeyboardLayoutState.T9Pinyin -> t9OnKeyPress
                            is KeyboardLayoutState.Symbol -> symbolOnKeyPress
                        }
                        val handleKeyboardKeyPress: (String) -> Unit = { key ->
                            when {
                                key == "delete" && popCandidateStroke() -> Unit
                                (key == "clear_composition" || key == "clear_all") && strokeCode.isNotEmpty() -> {
                                    clearCandidateStroke()
                                    strokeDeleteTouchLocked = true
                                }
                                (key == "clear_composition" || key == "clear_all") && strokeDeleteTouchLocked -> Unit
                                (key == "space" || key == " ") && strokeCode.isNotEmpty() && strokeTable != null -> {
                                    commitFirstStrokeCandidate()
                                }
                                else -> currentOnKeyPress(key)
                            }
                        }
                        CompositionLocalProvider(
                            LocalSuppressCursorMove provides suppressCursorMove,
                            // 符号页收起时主键盘从「返回」那个位置扩开（键缝动效的切换扩散，用户 11-22）。
                            LocalKeyboardCoveredBySymbols provides symbolPageShown,
                        ) {
                            KeyboardLayoutScreen(
                                keyboardState = keyboardState,
                                uiState = stableUnderlayState,
                                candidateState = candidateState,
                                viewModel = viewModel,
                                callbacks = if (previewLetterLayout) remember { KeyboardCallbacks(onKeyPress = { _, _ -> }, onCandidateSelect = {}) }
                                    else callbacks,
                                onKeyPress = handleKeyboardKeyPress,
                                modifier = Modifier.weight(1f).then(keyAreaStrokeMod).then(cursorMod),
                                t9Controller = t9Controller,
                            )
                        }
                    }

                    MainType.HANDWRITING -> {
                        HandwritingKeyboardLayout(
                            floating = state.isFloatingMode,
                            language = state.inputProfile.language,
                            onUnsupportedExit = { viewModel.showOverlay(OverlayRoute.SchemaList) },
                            unsupportedExitLabel = "选择输入方案",
                            expanded = state.handwritingExpanded,
                            expandedControlsWidthDp = state.handwritingControlsWidthDp,
                            expandedControlsOffsetX = state.handwritingControlsOffsetX,
                            expandedCandidateBar = { renderCandidateBar(underlyingPage) },
                            panelBackgroundColor = visuals.keyboardBgColor,
                            sessionKey = state.inputSessionId,
                            bottomPaddingDp = 0,
                            onKeyPress = { key ->
                                when (key) {
                                    "expand" -> callbacks.onHandwritingExpand?.invoke(true)
                                    "collapse" -> callbacks.onHandwritingExpand?.invoke(false)
                                    "delete" -> {
                                        if (handwritingPending.size > 0) {
                                            handwritingPending.deleteLast()
                                            refreshHandwritingCandidates()
                                        } else callbacks.onKeyPress("delete", false)
                                    }
                                    "clear_all", "clear_composition" -> {
                                        if (handwritingPending.size > 0) clearHandwriting()
                                        else callbacks.onKeyPress(key, false)
                                    }
                                    // 板上没笔迹时的删除键撤回：放回上次清空的文字；还有没选的手写候选时不动，免得插到候选前面。
                                    "undo_clear" -> if (handwritingPending.size == 0) callbacks.onKeyPress("undo_clear", false)
                                    "symbol" -> { clearHandwriting(); viewModel.showOverlay(OverlayRoute.Symbol) }
                                    "number" -> { clearHandwriting(); viewModel.enterPanel(PanelType.NUMBER) }
                                    "ime_switch" -> {
                                        // 与其他键盘同一个语言键：按设置在语言间来回切（以前写死切到英文，切过去就回不来）
                                        clearHandwriting()
                                        callbacks.onKeyPress("ime_switch", false)
                                    }
                                    // 有候选时空格只确认候选，不再多打一个空格；没有候选才打空格。
                                    // 英文的空格本来就是词与词的分隔：确认候选后照样打一个空格（否则整句英文一个空格都没有）
                                    "space" -> if (handwritingPending.size > 0) {
                                        confirmHandwriting()
                                        if (state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.ENGLISH) callbacks.onCommitText?.invoke(" ")
                                    } else callbacks.onCommitText?.invoke(" ")
                                    "enter" -> { confirmHandwriting(); callbacks.onKeyPress("enter", false) }
                                    else -> { confirmHandwriting(); callbacks.onCommitText?.invoke(key) }
                                }
                            },
                            onNewCharacter = { handwritingPending.newInk() },
                            pendingTail = { handwritingPending.tail() },
                            onRecognition = { segments ->
                                if (segments.any { it.replacesPending }) handwritingPending.clear()
                                handwritingPending.append(segments)
                                refreshHandwritingCandidates()
                            },
                            // 边写边识别：每写完一笔候选栏就换成当前笔迹的结果，点它直接上屏并清掉笔迹
                            onPreview = { segments ->
                                handwritingPending.preview(segments)
                                refreshHandwritingCandidates()
                            },
                            onButtonFeedback = { key ->
                                callbacks.onKeyPressDown?.invoke(key)
                            },
                            clearSignal = handwritingClearSignal,
                            keyBackgroundColor = visuals.keyBgColor,
                            keyTextColor = visuals.keyTextColor,
                            specialKeyBackgroundColor = visuals.specialKeyBgColor,
                            specialKeyTextColor = visuals.specialKeyTextColor,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    MainType.STROKE -> {
                        // Stroke is handled via keyboardState within FULL for now
                    }

                    MainType.VOICE -> {
                        VoiceMainKeyboardSection(
                            state = state,
                            keyBgColor = visuals.keyBgColor,
                            keyTextColor = visuals.keyTextColor,
                            specialKeyBgColor = visuals.specialKeyBgColor,
                            keyboardBgColor = visuals.keyboardBgColor,
                            voiceAmplitudeState = voiceAmplitudeState,
                            voiceSpectrumState = voiceSpectrumState,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            val isPanelKeyboard = underlyingPage is KeyboardPage.Panel
            if (isPanelKeyboard) {
                val panelType = (underlyingPage as KeyboardPage.Panel).type
                val japaneseNumberPage = !state.isAsciiMode &&
                    state.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.KANA_KEYPAD
                val numberUseT9Policy = numberKeyboardUsesT9Policy(state.inputProfile, state.isAsciiMode)
                val numberSpacingSection = numberKeyboardSpacingSection(
                    state.inputProfile,
                    state.isAsciiMode,
                    hasNumberSpacingOverride = "number" in kbKey.spacingOverrides,
                )
                val numberSpacing = kbKey.spacingFor(numberSpacingSection)
                val panelSuppressCursorMove = remember { mutableStateOf(false) }
                val panelCursorMod = keyboardSwipeCursor(callbacks.onCursorMove, inputPreferences, panelSuppressCursorMove)
                CompositionLocalProvider(LocalSuppressCursorMove provides panelSuppressCursorMove,
                    LocalKeyReleaseFeedback provides callbacks.onKeyRelease) {
                when (panelType) {
                    PanelType.NUMBER -> NumberKeyboardLayout(
                        onKeyPress = { key ->
                            when (key) {
                                "abc" -> viewModel.exitPanel()
                                "symbol" -> {
                                    viewModel.showOverlay(OverlayRoute.Symbol)
                                }
                                "emoji" -> {
                                    viewModel.showOverlay(OverlayRoute.Emoji)
                                }
                                else -> callbacks.onKeyPress(key, false)
                            }
                        },
                        keyBackgroundColor = visuals.keyBgColor,
                        keyTextColor = visuals.keyTextColor,
                        specialKeyBackgroundColor = visuals.specialKeyBgColor,
                        bubbleBackgroundColor = visuals.themeSpecialKeyColor,
                        keyboardBackgroundColor = visuals.keyboardBgColor,
                        shadowEnabled = kbShadow.enabled,
                        shadowElevation = kbShadow.elevation.dp,
                        shadowShapeRadius = kbShadow.shapeRadius.dp,
                        keyCornerRadius = kbKey.cornerRadius.dp,
                        keySpacingX = numberSpacing.first?.dp,
                        keySpacingY = numberSpacing.second?.dp,
                        enterKeyText = state.enterKeyText,
                        onKeyPressDown = callbacks.onKeyPressDown,
                        isFloatingMode = state.isFloatingMode,
                        specialKeyTextColor = visuals.specialKeyTextColor,
                        isJapaneseKana = japaneseNumberPage,
                        useT9VisualPolicy = numberUseT9Policy,
                        modifier = Modifier.weight(1f).fillMaxWidth().then(panelCursorMod)
                    )

                    PanelType.COMMON_SYMBOL -> CommonSymbolKeyboardLayout(
                        onKeyPress = { key ->
                            when (key) {
                                "abc" -> {
                                    viewModel.exitPanel()
                                }
                                "number" -> {
                                    viewModel.enterPanel(PanelType.NUMBER)
                                }
                                "symbol" -> {
                                    viewModel.showOverlay(OverlayRoute.Symbol)
                                }
                                "emoji" -> {
                                    viewModel.showOverlay(OverlayRoute.Emoji)
                                }
                                else -> callbacks.onKeyPress(key, false)
                            }
                        },
                        isAsciiMode = state.isAsciiMode,
                        enterKeyText = state.enterKeyText,
                        initialAsciiMode = viewModel.asciiStateMachine.targetFor(
                            AsciiKeyboardContext.SYMBOL_PANEL, state.isAsciiMode
                        ) ?: state.isAsciiMode,
                        keyBackgroundColor = visuals.keyBgColor,
                        keyTextColor = visuals.keyTextColor,
                        specialKeyBackgroundColor = visuals.specialKeyBgColor,
                        bubbleBackgroundColor = visuals.themeSpecialKeyColor,
                        keyboardBackgroundColor = visuals.keyboardBgColor,
                        shadowEnabled = kbShadow.enabled,
                        shadowElevation = kbShadow.elevation.dp,
                        shadowShapeRadius = kbShadow.shapeRadius.dp,
                        keyCornerRadius = kbKey.cornerRadius.dp,
                        keySpacingX = kbKey.spacingFor("symbol").first?.dp,
                        keySpacingY = kbKey.spacingFor("symbol").second?.dp,
                        onKeyPressDown = callbacks.onKeyPressDown,
                        isFloatingMode = state.isFloatingMode,
                        specialKeyTextColor = visuals.specialKeyTextColor,
                        modifier = Modifier.weight(1f).fillMaxWidth().then(panelCursorMod)
                    )

                }
                }
            }
            } // Full candidate panel reveals over the complete keyboard body.
            } // CompositionLocalProvider(LocalKeyboardUnderlayCovered)
            } // PlaceOnlyWhen
            PlaceOnlyWhen(placed = !(effectiveOverlayVisible && !state.handwritingExpanded), modifier = Modifier.matchParentSize()) {
            KeyboardPanelReveal(
                candidatePageExpanded,
                Modifier.fillMaxSize()
                    .excludeRevealedKeyboardPanels(effectiveOverlayVisible, overlayReveal,
                        covering = overlayReveal.takeIf { effectiveOverlayVisible && !state.handwritingExpanded })
                    .then(if (effectiveOverlayVisible) Modifier.clearAndSetSemantics {} else Modifier),
                revealState = candidateReveal,
            ) {
                CompositionLocalProvider(LocalKeyCornerRadius provides customKeyStyle.resolveCornerRadius(null, kbKey.cornerRadius.dp),
                    LocalCandidateBarScale provides candidateBarScaleState.floatValue) {
                    // The closing curtain retains its content. A quick reopen must start a new list.
                    key(candidatePageOpening, state.inputSessionId) {
                        renderExpandedCandidates()
                    }
                }
            }
            }
            // Expanded handwriting has its own bottom candidate bar. Tool navigation floats
            // above its canvas, so opening and closing a tool leave its geometry unchanged.
            if (state.handwritingExpanded && !candidatePageExpanded && effectiveOverlayVisible) {
                effectiveActiveOverlay?.let { toolbarPage ->
                    // 面板的工具栏放在平时键盘的顶边（面板回到平时大小，上面留着全屏手写区）。
                    val toolbarSlot = handwritingOverlaySlot
                    Box((if (toolbarSlot == null) Modifier.align(Alignment.TopCenter).fillMaxWidth()
                        else Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = (toolbarSlot.heightDp - candidateBarHeightDp(candidateBarScaleState.floatValue)).coerceAtLeast(0f).dp)
                            .absoluteOffset(x = toolbarSlot.offsetXDp.dp).width(toolbarSlot.widthDp.dp))
                        .keyboardPanelBackground(visuals.keyboardBgColor)
                        .then(if (!overlayVisibility.targetState) Modifier.clearAndSetSemantics {} else Modifier)) {
                        renderCandidateBar(toolbarPage)
                        if (!overlayVisibility.targetState) {
                            Box(Modifier.matchParentSize().clickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null,
                            ) {})
                        }
                    }
                }
            }
            // 按住空格说话时浮出的三段弧形指挥带（SpaceVoiceLock）：最上面一层，不接触摸、不占布局。
            SpaceVoiceLockLayer(
                state = spaceVoiceLock,
                accent = visuals.accentColor,
                surface = visuals.keyBgColor,
                modifier = Modifier.matchParentSize().zIndex(30f),
                keyboardBg = visuals.keyboardBgColor,
                voiceAmplitudeProvider = { microphoneLevel(voiceAmplitudeState.value) },
                voiceNotice = state.voiceNotice,
                voiceModelLoading = state.voiceModelLoading,
            )
            }
            }

            val configuration = LocalConfiguration.current
            val isLandscapeBottom = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        }

        KeyboardStatusOverlays(
            voiceNotice = state.voiceNotice,
            voiceModelLoading = state.voiceModelLoading,
            suppressVoiceNotice = spaceVoiceLock?.holding == true,
            onDismissVoiceNotice = callbacks.onDismissVoiceNotice,
            forgetUndoMessage = state.forgetUndoMessage,
            onUndoForget = callbacks.onUndoForget,
            onDismissForgetUndo = callbacks.onDismissForgetUndo,
            schemePreparing = state.schemePreparing,
            rejectedCommitText = state.rejectedCommitText,
            isDeploying = state.isDeploying,
            deploymentMessage = state.deploymentMessage,
            keyboardBgColor = visuals.keyboardBgColor,
            keyTextColor = visuals.keyTextColor,
            onRetryRejectedCommit = callbacks.onRetryRejectedCommit,
            onCancelRejectedCommit = callbacks.onCancelRejectedCommit,
            onSwitchKeyboard = callbacks.onSwitchKeyboard,
            onHideKeyboard = callbacks.onHideKeyboard,
            modifier = Modifier.matchParentSize(),
        )

        // 长按候选忘掉学习记录：键盘视图内确认覆盖层（同窗口不夺焦点，
        // 避免焦点型弹窗导致 IME 被系统收起）；确认后按来源分发——
        // 候选栏走当前页索引，展开页走全局索引。
        deletePending?.let { pending ->
            ForgetLearningConfirm(pending.word, pending.message, Modifier.matchParentSize(),
                onCancel = { onHapticFeedback?.invoke(); deletePending = null },
                onConfirm = { onHapticFeedback?.invoke(); deletePending = null; pending.onConfirm() },
                pinned = pending.pin?.pinned,
                onPin = { onHapticFeedback?.invoke(); deletePending = null; pending.pin?.apply?.invoke() },
                pinnedPlace = pending.pin?.pinnedPlace ?: 0,
                placeHere = pending.pin?.placeHere ?: 0,
                onPinHere = { onHapticFeedback?.invoke(); deletePending = null; pending.pin?.applyHere?.invoke() },
                onEdit = pending.onEdit?.let { edit -> { onHapticFeedback?.invoke(); deletePending = null; edit() } },
                usePinCardStyle = pending.usePinCardStyle)
        }

        // A route change replaces only the panel content, never restarts the reveal host.
        if (!(state.clipboardSearchVisible && !effectiveOverlayVisible)) {
            val overlayClipboardPanel = LocalClipboardPanelExpansion.current
            Box(
                Modifier
                    .matchParentSize()
                    .drawWithContent {
                        val dropPx = overlayClipboardPanel?.let {
                            it.visualDropDp * density
                        } ?: 0f
                        if (dropPx > 0.5f) {
                            clipRect(bottom = (size.height - dropPx).coerceAtLeast(0f)) {
                                this@drawWithContent.drawContent()
                            }
                        } else {
                            drawContent()
                        }
                    }
            ) {
                KeyboardOverlayPanels(
                    state = state,
                    callbacks = callbacks,
                    viewModel = viewModel,
                    keyboardContext = keyboardContext,
                    effectiveOverlayVisible = effectiveOverlayVisible,
                    effectiveActiveOverlay = effectiveActiveOverlay,
                    overlayVisibility = overlayVisibility,
                    overlayReveal = overlayReveal,
                    handwritingOverlaySlot = handwritingOverlaySlot,
                    hasPanelAboveCandidateBar = hasPanelAboveCandidateBar,
                    aboveCandidateBarPx = aboveCandidateBarPx,
                    zeroAboveCandidateBarPx = zeroAboveCandidateBarPx,
                    candidateBarScale = candidateBarScaleState.floatValue,
                    panelMaterial = visuals.panelMaterial,
                    keyboardBgColor = visuals.keyboardBgColor,
                    keyBgColor = visuals.keyBgColor,
                    keyTextColor = visuals.keyTextColor,
                    accentColor = visuals.accentColor,
                    specialKeyBgColor = visuals.specialKeyBgColor,
                    specialKeyTextColor = visuals.specialKeyTextColor,
                    themeSpecialKeyColor = visuals.themeSpecialKeyColor,
                    kbKeyCornerRadiusDp = kbKey.cornerRadius.dp,
                    kbShadowEnabled = kbShadow.enabled,
                    kbShadowElevationDp = kbShadow.elevation.dp,
                    kbShadowShapeRadiusDp = kbShadow.shapeRadius.dp,
                    menuQuickActions = menuQuickActions,
                    unusedQuickActions = unusedQuickActions,
                    pickedKaomoji = pickedKaomoji,
                    toolbarFeedback = toolbarFeedback,
                    onHapticFeedback = onHapticFeedback,
                )
            }
        }
        // 空格正下方 8dp 底缘间隙无缝并入底部留白移光标区（仅在底部存在留白或系统抬高区、且非覆盖层/手写态激活）
        val topGapButtonsVisible = inputPreferences.bottomLiftActions &&
            renderedBottomPaddingDp >= BOTTOM_LIFT_ACTION_BUTTON_MIN_HEIGHT_DP
        val topGapHandwriting = underlyingPage is KeyboardPage.Main && underlyingPage.type == MainType.HANDWRITING
        if (bottomLiftCursorOn && !effectiveOverlayVisible && !topGapHandwriting &&
            (renderedBottomPaddingDp > 0 || systemBottomInsetDp > 0)
        ) {
            BottomLiftTopGapTouchStrip(
                cursorEnabled = true,
                cursorLongPressSelectEnabled = inputPreferences.bottomLiftCursorLongPressSelect,
                showActionButtons = topGapButtonsVisible,
                sliderState = bottomLiftSliderState,
                onCursorMove = callbacks.onCursorMove,
                onLongPressSelectTriggered = callbacks.onBottomLiftDragSelectHaptic,
            )
        }
        }
        val bottomLiftClipboardPanel = LocalClipboardPanelExpansion.current
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(2f)
                .offset {
                    val dropPx = bottomLiftClipboardPanel?.let {
                        it.visualDropDp * density
                    } ?: 0f
                    IntOffset(0, -dropPx.roundToInt())
                },
        ) {
            KeyboardBottomLiftSection(
                page = page,
                isVoiceMode = state.isVoiceMode,
                voiceSticky = state.voiceSticky,
                isAsciiMode = state.isAsciiMode,
                systemImePickerAnchor = hints.systemImePickerAnchor,
                renderedBottomPaddingDp = renderedBottomPaddingDp,
                bottomLiftCursorOn = bottomLiftCursorOn,
                inputPreferences = inputPreferences,
                bottomLiftIconColor = bottomLiftIconColor,
                accentColor = visuals.accentColor,
                bottomLiftActionsEnabled = bottomLiftActionsEnabled,
                quickAction = ::quickAction,
                onCursorMove = callbacks.onCursorMove,
                onLongPressSelectTriggered = callbacks.onBottomLiftDragSelectHaptic,
                onSwitchLanguage = bottomLiftSwitchLanguage,
                onOpenSchemaList = bottomLiftOpenSchemaList,
                onOpenClipboard = bottomLiftOpenClipboard,
                onOpenFavorites = bottomLiftOpenFavorites,
                onToggleVoice = bottomLiftToggleVoice,
                onToggleContinuousVoice = bottomLiftToggleContinuousVoice,
                onHideKeyboard = bottomLiftHideKeyboard,
                onToolbarFeedback = toolbarFeedback,
                onResetDarkMode = {
                    toolbarFeedback()
                    resetDarkModeToSystem()
                },
                onLeftButtonBounds = { bounds -> if (hints.bottomLiftLeftBounds != bounds) hints.bottomLiftLeftBounds = bounds },
                onRightButtonBounds = { bounds -> if (hints.bottomLiftRightBounds != bounds) hints.bottomLiftRightBounds = bounds },
                sliderState = bottomLiftSliderState,
            )
        }
        }
        KeyboardPostPanelOverlays(
            inlineEditor = inlineEditor,
            allQuickActions = toolbarQuickActions + menuQuickActions,
            showInlineSaveHint = hints.showInlineSaveHint,
            showInlineEditHint = hints.showInlineEditHint,
            showToolbarClipboardHint = hints.showToolbarClipboardHint,
            toolbarClipboardAnchor = hints.toolbarClipboardAnchor,
            bottomLiftLeftHint = hints.bottomLiftLeftHint,
            bottomLiftLeftBounds = hints.bottomLiftLeftBounds,
            bottomLiftRightHint = hints.bottomLiftRightHint,
            bottomLiftRightBounds = hints.bottomLiftRightBounds,
            overlayRootCoordinates = hints.overlayRootCoordinates,
            systemImePickerAnchor = hints.systemImePickerAnchor,
            onDismissImePicker = { hints.systemImePickerAnchor = null },
            onSelectSystemIme = { imeId ->
                hints.systemImePickerAnchor = null
                callbacks.onSwitchSystemIme?.invoke(imeId)
            },
            onOpenSystemImeSettings = {
                hints.systemImePickerAnchor = null
                callbacks.onOpenSystemImeSettings?.invoke()
            },
            incognitoConfirm = incognitoConfirm,
            onDismissIncognitoConfirm = { incognitoConfirm = false },
            quickContext = quickContext,
            showStickersHere = showStickersHere,
            topOverhangDp = topOverhangDp,
            activeStickers = activeStickers,
            stickerBottomInsetPx = stickerBottomInsetPx,
            keyBgColor = visuals.keyBgColor,
            keyTextColor = visuals.keyTextColor,
            accentColor = visuals.accentColor,
            onHapticFeedback = onHapticFeedback,
        )
    }
    } // FloatingKeyboardContainer: resize overlay must stay outside the floating card.
        }
    // 主窗口编码区/编辑条必须留在 FloatingKeyboardContainer 外层，否则会被卡片 .clip() 裁掉顶部透明带内容。
    DockedPreeditBandOverlay(modifier = Modifier.fillMaxSize().zIndex(25f))
    if (resizeViewportReady) resizeOverlay?.let { controls ->
        KeyboardResizeHostSection(
            state = state,
            inputPreferences = inputPreferences,
            sessionKey = sessionKey,
            splitGapPreview = splitGapPreview,
            resizePreviewRect = resizePreviewRect,
            liveResizePreviewRect = liveResizePreviewRect,
            initialPreviewRect = initialPreviewRect,
            nonSplitPreviewRect = nonSplitPreviewRect,
            previewPaddingDp = previewPaddingDp,
            fixedRange = fixedRange,
            fixedBottomInsetDp = fixedBottomInsetDp,
            hostWidthPx = hostWidthPx,
            hostHeightPx = hostHeightPx,
            minBottomPx = minBottomPx,
            initialPadding = initialPadding,
            floatingBottomClearance = floatingBottomClearance,
            resizeControlDensity = resizeControlDensity,
            resizeRotation = resizeRotation,
            resizeDraggingState = resizeDraggingState,
            controls = controls,
        )
    }
}
}
}

private fun resolveKeyboardInputPreferences(
    stored: KeyboardInputPreferences,
    splitFitsScreen: Boolean,
    isVoiceMode: Boolean,
    internalInputActive: Boolean,
    clipboardSearchVisible: Boolean,
    terminalEditorActive: Boolean = com.kingzcheung.xime.service.TerminalEditor.active,
): KeyboardInputPreferences {
    var prefs = if (stored.splitKeyboardEnabled && !splitFitsScreen)
        stored.copy(splitKeyboardEnabled = false) else stored
    // 剪贴板搜索：编码直接内嵌显示在搜索输入框内，候选栏不再重复显示编码行。
    // 语音听写或其他内部输入框（编辑剪贴板/常用语、工具面板）仍复用候选栏编码区。
    if (clipboardSearchVisible) {
        prefs = prefs.copy(inputTextLocation = SettingsPreferences.INPUT_TEXT_INPUT_BOX)
    } else if ((isVoiceMode || internalInputActive) &&
        prefs.inputTextLocation == SettingsPreferences.INPUT_TEXT_INPUT_BOX) {
        prefs = prefs.copy(inputTextLocation = SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR)
    } else if (terminalEditorActive && prefs.inputTextLocation == SettingsPreferences.INPUT_TEXT_INPUT_BOX) {
        // 用户选的是「显示在输入框里」但在终端/串流宿主被迫兜底到候选栏时，统一采用贴边一体样式；
        // 原本就选了「候选栏 + 悬浮编码区」的用户保持原样式不变。
        prefs = prefs.copy(
            inputTextLocation = SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR,
            preeditStyle = SettingsPreferences.PREEDIT_STYLE_DOCKED,
        )
    }
    if (internalInputActive && !clipboardSearchVisible &&
        (prefs.preeditStyle == SettingsPreferences.PREEDIT_STYLE_BUBBLE ||
            prefs.preeditStyle == SettingsPreferences.PREEDIT_STYLE_DOCKED)) {
        prefs = prefs.copy(preeditStyle = SettingsPreferences.PREEDIT_STYLE_LINE)
    }
    return prefs
}

private class KeyboardVisualBundle(
    val customPalette: com.kingzcheung.xime.settings.StudioPaletteOverride,
    val palette: com.kingzcheung.xime.ui.theme.KeyboardPalette,
    val neutralUiPalette: com.kingzcheung.xime.ui.theme.KeyboardPalette,
    val themeScheme: com.kingzcheung.xime.ui.theme.KeyboardColorScheme,
    val keyboardBgColor: Color,
    val keyBgColor: Color,
    val keyTextColor: Color,
    val accentColor: Color,
    val themeSpecialKeyColor: Color,
    val floatingDragIndicatorColor: Color,
    val specialKeyBgColor: Color,
    val specialKeyTextColor: Color,
    val enterKeyBgColor: Color,
    val candidateBarBgColor: Color,
    val candidateTextColor: Color,
    val candidateSelectedTextColor: Color,
    val candidateAccentColor: Color,
    val toolbarIconColor: Color,
    val clipboardCapsuleBgColor: Color,
    val clipboardCapsuleTextColor: Color,
    val neutralInputBgColor: Color,
    val neutralInputTextColor: Color,
    val dividerColor: Color,
    val effectiveBgFrosted: com.kingzcheung.xime.settings.FrostedGlassConfig,
    val contentPaint: Modifier?,
    val panelMaterial: Modifier,
    val panelsSeeKeyboardBackground: Boolean,
)

@Composable
private fun rememberKeyboardVisualBundle(
    state: KeyboardUiState,
    customKeyStyle: com.kingzcheung.xime.settings.KeyCustomStyleConfig,
    inputPreferences: KeyboardInputPreferences,
    splitKeyboardGap: SplitKeyboardGap,
    backgroundImageSlot: com.kingzcheung.xime.ui.theme.BackgroundImageSlot?,
): KeyboardVisualBundle {
    val customPalette = customKeyStyle.paletteFor(state.isDarkTheme)
    val basePalette = com.kingzcheung.xime.ui.theme.resolveKeyboardPalette(state.themeId, state.isDarkTheme)
    val keyboardBgColor = customPalette.keyboardBgArgb?.let(::Color) ?: basePalette.background
    val keyBgColor = customPalette.keyBgArgb?.let(::Color) ?: basePalette.key
    val keyTextColor = customPalette.keyTextArgb?.let(::Color) ?: basePalette.text
    val accentColor = customPalette.accentArgb?.let(::Color) ?: basePalette.accent
    val themeScheme = KeyboardThemes.getRenderingScheme(state.themeId)
    val themeSpecialKeyColor = KeyboardThemes.getSpecialKeyColor(state.themeId, state.isDarkTheme)
    val floatingDragIndicatorColor = remember(themeScheme, state.isDarkTheme, keyboardBgColor, keyTextColor) {
        val bg = themeScheme.keyboardBackground
        val hexes = if (bg != null && bg.type == "gradient") (if (state.isDarkTheme) bg.colorsDark ?: bg.colors else bg.colors) else null
        val base = if (!hexes.isNullOrEmpty()) {
            val colors = hexes.map { Color(0xFF000000 or it) }
            Color(
                colors.map { it.red }.average().toFloat(),
                colors.map { it.green }.average().toFloat(),
                colors.map { it.blue }.average().toFloat(),
            )
        } else keyboardBgColor.copy(alpha = 1f)
        lerp(base, keyTextColor.copy(alpha = 1f), 0.5f)
    }
    val specialKeyBgColor = customPalette.functionKeyBgArgb?.let(::Color) ?: basePalette.function
    val specialKeyTextColor = customPalette.functionKeyTextArgb?.let(::Color) ?: basePalette.functionText
    val enterKeyBgColor = customPalette.enterKeyBgArgb?.let(::Color) ?: basePalette.enter
    val neutralUiPalette = com.kingzcheung.xime.ui.theme.resolveNeutralCandidateInputPalette(state.isDarkTheme)
    val candidateBarBgColor = customPalette.candidateBarBgArgb?.let(::Color) ?: Color.Transparent
    val candidateTextColor = customPalette.candidateTextArgb?.let(::Color) ?: neutralUiPalette.candidateText
    val candidateSelectedTextColor = customPalette.candidateSelectedTextArgb?.let(::Color) ?: neutralUiPalette.selectedText
    val candidateAccentColor = customPalette.accentArgb?.let(::Color) ?: neutralUiPalette.accent
    val toolbarIconColor = customPalette.toolbarIconArgb?.let(::Color) ?: Color.Unspecified
    val clipboardCapsuleBgColor = customPalette.clipboardCapsuleBgArgb?.let(::Color) ?: Color.Unspecified
    val clipboardCapsuleTextColor = customPalette.clipboardCapsuleTextArgb?.let(::Color) ?: Color.Unspecified
    val neutralInputBgColor = neutralUiPalette.key
    val neutralInputTextColor = neutralUiPalette.text
    val bottomBarBgColor = customPalette.bottomBarBgArgb?.let(::Color)
    val palette = if (customPalette.isEmpty) basePalette else basePalette.copy(
        background = keyboardBgColor,
        key = keyBgColor,
        text = keyTextColor,
        accent = accentColor,
        function = specialKeyBgColor,
        functionText = specialKeyTextColor,
        enter = enterKeyBgColor,
        candidateText = candidateTextColor,
        selectedText = candidateSelectedTextColor,
        surface = customPalette.keyboardBgArgb?.let(::Color) ?: basePalette.surface,
    )
    val dividerColor = if (state.isDarkTheme) Color(0xFF3C4043) else Color(0xFFDADCE0)
    val effectiveBgFrosted = if (customPalette.keyboardBgArgb != null && inputPreferences.frostedGlass.enabled && keyboardBgColor.alpha < 0.99f) {
        inputPreferences.frostedGlass.copy(backgroundOpacity = keyboardBgColor.alpha, lightPanelCustom = true)
    } else inputPreferences.frostedGlass
    val visualsClipboardExpansion = LocalClipboardPanelExpansion.current
    val contentPaint = if (state.handwritingExpanded) null else Modifier
        .keyboardBackground(
            themeScheme.keyboardBackground, state.isDarkTheme, keyboardBgColor,
            frostedGlass = effectiveBgFrosted, imageSlot = backgroundImageSlot,
        )
        .then(if (customPalette.keyboardBgArgb != null && !inputPreferences.frostedGlass.enabled && themeScheme.keyboardBackground?.type != "image") {
            Modifier.background(keyboardBgColor)
        } else Modifier)
        .then(if (bottomBarBgColor != null && state.keyboardBottomPaddingDp > 0 && !state.isFloatingMode) {
            Modifier.drawBehind {
                val dropPx = visualsClipboardExpansion?.let {
                    it.visualDropDp * density
                } ?: 0f
                val visibleH = (size.height - dropPx).coerceAtLeast(0f)
                val stripH = (state.keyboardBottomPaddingDp * density).coerceAtMost(visibleH)
                if (stripH > 0f) {
                    drawRect(
                        color = bottomBarBgColor,
                        topLeft = androidx.compose.ui.geometry.Offset(0f, visibleH - stripH),
                        size = androidx.compose.ui.geometry.Size(size.width, stripH),
                    )
                }
            }
        } else Modifier)
        .splitGapCutout(splitKeyboardGap)
    val panelMaterial = Modifier.inheritKeyboardBackground(!state.handwritingExpanded)
    val panelsSeeKeyboardBackground = panelSeesKeyboardBackground(inputPreferences.frostedGlass.enabled, themeScheme.keyboardBackground)
    return KeyboardVisualBundle(
        customPalette = customPalette,
        palette = palette,
        neutralUiPalette = neutralUiPalette,
        themeScheme = themeScheme,
        keyboardBgColor = keyboardBgColor,
        keyBgColor = keyBgColor,
        keyTextColor = keyTextColor,
        accentColor = accentColor,
        themeSpecialKeyColor = themeSpecialKeyColor,
        floatingDragIndicatorColor = floatingDragIndicatorColor,
        specialKeyBgColor = specialKeyBgColor,
        specialKeyTextColor = specialKeyTextColor,
        enterKeyBgColor = enterKeyBgColor,
        candidateBarBgColor = candidateBarBgColor,
        candidateTextColor = candidateTextColor,
        candidateSelectedTextColor = candidateSelectedTextColor,
        candidateAccentColor = candidateAccentColor,
        toolbarIconColor = toolbarIconColor,
        clipboardCapsuleBgColor = clipboardCapsuleBgColor,
        clipboardCapsuleTextColor = clipboardCapsuleTextColor,
        neutralInputBgColor = neutralInputBgColor,
        neutralInputTextColor = neutralInputTextColor,
        dividerColor = dividerColor,
        effectiveBgFrosted = effectiveBgFrosted,
        contentPaint = contentPaint,
        panelMaterial = panelMaterial,
        panelsSeeKeyboardBackground = panelsSeeKeyboardBackground,
    )
}

private class KeyboardHintOverlayState(
    initialVoiceContinuous: Boolean,
    initialEditHintShownTotal: Int,
) {
    var voiceContinuous by mutableStateOf(initialVoiceContinuous)
    var editHintShownTotal by mutableIntStateOf(initialEditHintShownTotal)
    var showSaveHintForCurrentMenuOpen by mutableStateOf(false)
    var showInlineSaveHint by mutableStateOf(false)
    var showInlineEditHint by mutableStateOf(false)
    var systemImePickerAnchor by mutableStateOf<Rect?>(null)
    var toolbarClipboardAnchor by mutableStateOf(Rect.Zero)
    var bottomLiftLeftBounds by mutableStateOf(Rect.Zero)
    var bottomLiftRightBounds by mutableStateOf(Rect.Zero)
    var overlayRootCoordinates by mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null)
    var showToolbarClipboardHint by mutableStateOf(false)
    var bottomLiftLeftHint by mutableStateOf<String?>(null)
    var bottomLiftRightHint by mutableStateOf<String?>(null)
}

@Composable
private fun rememberKeyboardHintOverlayState(
    inputSessionId: Long,
    page: KeyboardPage,
    menuOverlayOpen: Boolean,
    inlineEditor: InlineQuickActionEditor,
    hintPrefs: android.content.SharedPreferences,
    keyboardContext: android.content.Context,
): KeyboardHintOverlayState {
    val state = remember(hintPrefs) {
        KeyboardHintOverlayState(
            initialVoiceContinuous = SettingsPreferences.isSttPillResume(keyboardContext),
            initialEditHintShownTotal = hintPrefs.getInt("inline_quick_action_edit_hint_count", 0),
        )
    }
    DisposableEffect(hintPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == SettingsPreferences.KEY_STT_PILL_RESUME) {
                state.voiceContinuous = SettingsPreferences.isSttPillResume(keyboardContext)
            }
        }
        hintPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { hintPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LaunchedEffect(inputSessionId) {
        state.showInlineSaveHint = false
        state.showInlineEditHint = false
        state.showSaveHintForCurrentMenuOpen = false
        state.systemImePickerAnchor = null
    }
    LaunchedEffect(state.showInlineSaveHint) {
        if (state.showInlineSaveHint) {
            kotlinx.coroutines.delay(1000L)
            state.showInlineSaveHint = false
        }
    }
    LaunchedEffect(inlineEditor.active) {
        if (!inlineEditor.active) state.showInlineSaveHint = false
    }
    LaunchedEffect(menuOverlayOpen) {
        if (!menuOverlayOpen) {
            state.showInlineEditHint = false
            state.showSaveHintForCurrentMenuOpen = false
            return@LaunchedEffect
        }
        if (!inlineEditor.active && state.editHintShownTotal < 3) {
            val nextCount = state.editHintShownTotal + 1
            state.editHintShownTotal = nextCount
            hintPrefs.edit().putInt("inline_quick_action_edit_hint_count", nextCount).apply()
            state.showSaveHintForCurrentMenuOpen = true
            state.showInlineEditHint = true
            kotlinx.coroutines.delay(1000L)
            state.showInlineEditHint = false
        } else {
            state.showInlineEditHint = false
            state.showSaveHintForCurrentMenuOpen = false
        }
    }
    LaunchedEffect(page) {
        state.systemImePickerAnchor = null
        if ((page as? KeyboardPage.Overlay)?.route != OverlayRoute.Menu && inlineEditor.active) inlineEditor.cancel()
    }
    return state
}

@Composable
private fun VoiceMainKeyboardSection(
    state: KeyboardUiState,
    keyBgColor: Color,
    keyTextColor: Color,
    specialKeyBgColor: Color,
    keyboardBgColor: Color,
    voiceAmplitudeState: State<Float>,
    voiceSpectrumState: State<FloatArray>,
    modifier: Modifier = Modifier,
) {
    DisposableEffect(Unit) {
        com.kingzcheung.xime.speech.SpeechRecognitionManager.acquireSpectrumConsumer()
        onDispose { com.kingzcheung.xime.speech.SpeechRecognitionManager.releaseSpectrumConsumer() }
    }
    VoiceKeyboardLayout(
        keyBackgroundColor = keyBgColor,
        keyTextColor = keyTextColor,
        specialKeyBackgroundColor = specialKeyBgColor,
        keyboardBackgroundColor = keyboardBgColor,
        modifier = modifier,
        isDarkTheme = state.isDarkTheme,
        themeId = state.themeId,
        bottomActive = state.voiceBottomActive,
        leftActive = state.voiceLeftActive,
        rightActive = state.voiceRightActive,
        pluginName = state.voicePluginName,
        recognitionState = state.voiceRecognitionState,
        voiceModelLoading = state.voiceModelLoading,
        recognizedText = state.voiceRecognizedText,
        amplitude = voiceAmplitudeState.value,
        spectrum = voiceSpectrumState.value,
    )
}

@Composable
internal fun androidx.compose.foundation.layout.BoxScope.KeyboardTopFloatingNoticePopup(
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val gapPx = with(density) { 8.dp.roundToPx() }
    val marginPx = with(density) { 8.dp.roundToPx() }
    val position = remember(gapPx, marginPx) {
        object : androidx.compose.ui.window.PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: androidx.compose.ui.unit.IntRect,
                windowSize: androidx.compose.ui.unit.IntSize,
                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                popupContentSize: androidx.compose.ui.unit.IntSize,
            ): IntOffset {
                val x = (anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2)
                    .coerceIn(marginPx, (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx))
                val y = (anchorBounds.top - popupContentSize.height - gapPx).coerceAtLeast(marginPx)
                return IntOffset(x, y)
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(0.dp).align(Alignment.TopCenter).zIndex(21f)) {
        androidx.compose.ui.window.Popup(
            popupPositionProvider = position,
            properties = androidx.compose.ui.window.PopupProperties(
                focusable = false,
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                clippingEnabled = false,
            ),
        ) {
            PreeditWindowAlpha(hidden = false)
            content()
        }
    }
}

/** 顶部悬浮提示胶囊水平滑动超过该阈值即收起，不足则平滑弹回原位。 */
private const val TOP_NOTICE_SWIPE_DISMISS_DP = 48

@Composable
private fun KeyboardTopNoticePill(
    message: String,
    keyTextColor: Color,
    keyboardBgColor: Color,
    tag: String,
    actionLabel: String? = null,
    actionTag: String? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    leadingLoading: Boolean = false,
) {
    val pillShape = RoundedCornerShape(12.dp)
    val swipeScope = rememberCoroutineScope()
    val dismissOnSwipe by rememberUpdatedState(onDismiss)
    val dismissAtPx = with(LocalDensity.current) { TOP_NOTICE_SWIPE_DISMISS_DP.dp.toPx() }
    var swipeOffsetPx by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(message) { settleJob?.cancel(); swipeOffsetPx = 0f }
    Row(
        Modifier
            .widthIn(max = 360.dp)
            .graphicsLayer { translationX = swipeOffsetPx }
            .background(keyboardBgColor.copy(alpha = 0.68f), pillShape)
            .border(0.5.dp, keyTextColor.copy(alpha = 0.14f), pillShape)
            .then(
                if (onDismiss == null) Modifier else Modifier.pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { settleJob?.cancel() },
                        onDragCancel = {
                            settleJob = swipeScope.launch {
                                animate(swipeOffsetPx, 0f, animationSpec = com.kingzcheung.xime.ui.theme.CyMotion.move()) { value, _ ->
                                    swipeOffsetPx = value
                                }
                            }
                        },
                        onDragEnd = {
                            if (kotlin.math.abs(swipeOffsetPx) >= dismissAtPx) {
                                dismissOnSwipe?.invoke()
                            } else {
                                settleJob = swipeScope.launch {
                                    animate(swipeOffsetPx, 0f, animationSpec = com.kingzcheung.xime.ui.theme.CyMotion.move()) { value, _ ->
                                        swipeOffsetPx = value
                                    }
                                }
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            swipeOffsetPx += dragAmount
                        },
                    )
                },
            )
            .padding(
                start = 12.dp,
                end = if (actionLabel != null && onAction != null) 0.dp else 12.dp,
                top = if (actionLabel != null && onAction != null) 0.dp else 8.dp,
                bottom = if (actionLabel != null && onAction != null) 0.dp else 8.dp,
            )
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingLoading) {
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                color = keyTextColor,
                strokeWidth = 2.dp,
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(message, color = keyTextColor, fontSize = 13.sp, maxLines = 2, modifier = Modifier.weight(1f, fill = false))
        if (actionLabel != null && onAction != null) {
            androidx.compose.material3.TextButton(
                onClick = onAction,
                modifier = if (actionTag != null) Modifier.testTag(actionTag) else Modifier,
            ) {
                Text(actionLabel, color = keyTextColor, fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun androidx.compose.foundation.layout.BoxScope.KeyboardForgetUndoLayer(
    message: String,
    keyTextColor: Color,
    keyboardBgColor: Color,
    onUndo: (() -> Unit)?,
    onDismiss: (() -> Unit)? = null,
) {
    KeyboardTopFloatingNoticePopup {
        KeyboardTopNoticePill(
            message = message,
            keyTextColor = keyTextColor,
            keyboardBgColor = keyboardBgColor,
            tag = "forget-undo",
            actionLabel = if (onUndo != null) "撤销" else null,
            actionTag = "forget-undo-action",
            onAction = onUndo,
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun KeyboardStatusOverlays(
    voiceNotice: String?,
    voiceModelLoading: Boolean = false,
    suppressVoiceNotice: Boolean = false,
    onDismissVoiceNotice: (() -> Unit)?,
    forgetUndoMessage: String?,
    onUndoForget: (() -> Unit)?,
    onDismissForgetUndo: (() -> Unit)?,
    schemePreparing: String?,
    rejectedCommitText: String?,
    isDeploying: Boolean,
    deploymentMessage: String,
    keyboardBgColor: Color,
    keyTextColor: Color,
    onRetryRejectedCommit: (() -> Unit)?,
    onCancelRejectedCommit: (() -> Unit)?,
    onSwitchKeyboard: (() -> Unit)?,
    onHideKeyboard: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        var showModelLoading by remember { mutableStateOf(false) }
        LaunchedEffect(voiceModelLoading) {
            if (voiceModelLoading) {
                kotlinx.coroutines.delay(com.kingzcheung.xime.speech.VOICE_MODEL_LOADING_DEBOUNCE_MS)
                showModelLoading = true
            } else {
                showModelLoading = false
            }
        }
        val effectiveVoiceNotice = voiceNotice.takeUnless { suppressVoiceNotice }
        val effectiveModelLoading = showModelLoading && !suppressVoiceNotice
        if (effectiveVoiceNotice != null || forgetUndoMessage != null || effectiveModelLoading) {
            KeyboardTopFloatingNoticePopup {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (effectiveModelLoading) {
                        KeyboardTopNoticePill(
                            message = com.kingzcheung.xime.speech.VOICE_MODEL_LOADING_NOTICE,
                            keyTextColor = keyTextColor,
                            keyboardBgColor = keyboardBgColor,
                            tag = "voice-model-loading",
                            leadingLoading = true,
                        )
                    }
                    effectiveVoiceNotice?.let { notice ->
                        KeyboardTopNoticePill(
                            message = notice,
                            keyTextColor = keyTextColor,
                            keyboardBgColor = keyboardBgColor,
                            tag = "voice-notice",
                            onDismiss = onDismissVoiceNotice,
                        )
                    }
                    forgetUndoMessage?.let { message ->
                        KeyboardTopNoticePill(
                            message = message,
                            keyTextColor = keyTextColor,
                            keyboardBgColor = keyboardBgColor,
                            tag = "forget-undo",
                            actionLabel = if (onUndoForget != null) "撤销" else null,
                            actionTag = "forget-undo-action",
                            onAction = onUndoForget,
                            onDismiss = onDismissForgetUndo,
                        )
                    }
                }
            }
        }

        schemePreparing?.let { name ->
            Box(Modifier.matchParentSize().zIndex(21f), contentAlignment = Alignment.TopCenter) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(8.dp)
                        .background(keyboardBgColor.copy(alpha = 0.95f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("scheme-preparing"),
                ) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(14.dp), color = keyTextColor, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("正在准备「$name」，好了自动换上", color = keyTextColor, fontSize = 13.sp, maxLines = 1)
                }
            }
        }

        rejectedCommitText?.let { rejected ->
            Box(Modifier.matchParentSize().zIndex(20f)) {
                RejectedCommitOverlay(
                    rejected, keyboardBgColor, keyTextColor,
                    { onRetryRejectedCommit?.invoke() }, { onCancelRejectedCommit?.invoke() },
                )
            }
        }

        var deployNoticeVisible by remember { mutableStateOf(false) }
        LaunchedEffect(isDeploying) {
            deployNoticeVisible = false
            if (isDeploying) {
                kotlinx.coroutines.delay(DEPLOY_NOTICE_DELAY_MS)
                deployNoticeVisible = true
            }
        }
        if (isDeploying) {
            val isError = deploymentMessage.contains("超时") || deploymentMessage.contains("失败")
            val autoRetrying = deploymentMessage.contains("自动重试") || deploymentMessage.contains("自动校验修复")
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .background(keyboardBgColor.copy(alpha = 0.97f))
                    .testTag("deploy-overlay")
                    .clickable {},
                contentAlignment = Alignment.Center,
            ) {
                if (deployNoticeVisible || isError) Column(
                    modifier = Modifier.padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "正在加载词库",
                        color = keyTextColor,
                        style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                    )
                    if (!isError) {
                        Spacer(modifier = Modifier.height(10.dp))
                        androidx.compose.material3.LinearProgressIndicator(
                            modifier = Modifier.width(180.dp).testTag("deploy-progress"),
                            color = keyTextColor,
                            trackColor = keyTextColor.copy(alpha = 0.18f),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    Text(
                        text = deploymentMessage.ifEmpty { "正在初始化..." },
                        color = keyTextColor.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    )
                    if (isError) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (autoRetrying) "正在自动处理，未就绪前无法输入" else "自动恢复未成功，可点下方「重新启动输入法」或先切换其他输入法",
                            color = keyTextColor.copy(alpha = 0.65f),
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                    } else {
                        Text(
                            text = "首次使用或更新后需要一点时间，完成后自动恢复键盘；期间的按键不会补输入",
                            color = keyTextColor.copy(alpha = 0.7f),
                            textAlign = TextAlign.Center,
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (isError && !autoRetrying) {
                            TextButton(
                                onClick = { android.os.Process.killProcess(android.os.Process.myPid()) },
                                modifier = Modifier.testTag("deploy-restart"),
                            ) {
                                Text("重新启动输入法", color = keyTextColor)
                            }
                        }
                        TextButton(onClick = { onSwitchKeyboard?.invoke() }) {
                            Text("切换输入法", color = keyTextColor)
                        }
                        TextButton(onClick = { onHideKeyboard?.invoke() }) {
                            Text("收起", color = keyTextColor)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.KeyboardOverlayPanels(
    state: KeyboardUiState,
    callbacks: KeyboardCallbacks,
    viewModel: KeyboardViewModel,
    keyboardContext: android.content.Context,
    effectiveOverlayVisible: Boolean,
    effectiveActiveOverlay: KeyboardPage?,
    overlayVisibility: androidx.compose.animation.core.MutableTransitionState<Boolean>,
    overlayReveal: KeyboardPanelRevealState,
    handwritingOverlaySlot: HandwritingPanelSlot?,
    hasPanelAboveCandidateBar: Boolean,
    aboveCandidateBarPx: androidx.compose.runtime.MutableIntState,
    zeroAboveCandidateBarPx: androidx.compose.runtime.MutableIntState,
    candidateBarScale: Float,
    panelMaterial: Modifier,
    keyboardBgColor: Color,
    keyBgColor: Color,
    keyTextColor: Color,
    accentColor: Color,
    specialKeyBgColor: Color,
    specialKeyTextColor: Color,
    themeSpecialKeyColor: Color,
    kbKeyCornerRadiusDp: androidx.compose.ui.unit.Dp,
    kbShadowEnabled: Boolean,
    kbShadowElevationDp: androidx.compose.ui.unit.Dp,
    kbShadowShapeRadiusDp: androidx.compose.ui.unit.Dp,
    menuQuickActions: List<ToolbarAction>,
    unusedQuickActions: List<ToolbarAction>,
    pickedKaomoji: ArrayDeque<String>,
    toolbarFeedback: () -> Unit,
    onHapticFeedback: (() -> Unit)?,
) {
    KeyboardPanelReveal(
        visible = effectiveOverlayVisible,
        modifier = (handwritingOverlaySlot?.let { slot ->
            Modifier.align(Alignment.BottomCenter).absoluteOffset(x = slot.offsetXDp.dp).width(slot.widthDp.dp)
                .height((slot.heightDp - candidateBarHeightDp(candidateBarScale)).coerceAtLeast(0f).dp)
        } ?: Modifier.fillMaxSize().belowCandidateBar(
            if (hasPanelAboveCandidateBar) aboveCandidateBarPx else zeroAboveCandidateBarPx,
            candidateBarHeightDp(candidateBarScale).dp,
        )).testTag("keyboard-overlay"),
        visibility = overlayVisibility,
        revealState = overlayReveal,
    ) {
        Box(Modifier.fillMaxSize()) {
            when (val p = effectiveActiveOverlay) {
                is KeyboardPage.Overlay -> when (p.route) {
                    is OverlayRoute.Menu -> MenuBar(
                        state = MenuBarState(
                            isVisible = true,
                            isDarkTheme = state.isDarkTheme,
                            darkMode = state.darkMode,
                            backgroundColor = keyboardBgColor,
                            keyBgColor = keyBgColor,
                            keyTextColor = keyTextColor,
                            isFloatingMode = state.isFloatingMode,
                            schemaSwitches = state.schemaSwitches,
                            isAsciiMode = state.isAsciiMode,
                        ),
                        actions = menuQuickActions,
                        hiddenActions = unusedQuickActions,
                        modifier = panelMaterial.fillMaxWidth().fillMaxHeight(),
                    )
                    is OverlayRoute.SchemaList -> SchemaListView(
                        availableSchemas = state.schemas,
                        schemas = com.kingzcheung.xime.settings.InputModes.inCurrentLanguage(
                            state.schemas,
                            com.kingzcheung.xime.settings.InputModes.selectedId(state.currentSchemaId, state.isAsciiMode),
                        ),
                        currentSchemaId = com.kingzcheung.xime.settings.InputModes.selectedId(state.currentSchemaId, state.isAsciiMode),
                        backgroundColor = keyboardBgColor,
                        accentColor = accentColor,
                        keyTextColor = keyTextColor,
                        keyBgColor = keyBgColor,
                        onSelectSchema = { schemaId ->
                            callbacks.onSwitchSchema?.invoke(schemaId)
                            viewModel.closeOverlay()
                        },
                        onSelectLayout = { schemaId ->
                            (callbacks.onSwitchSchemaForLayout ?: callbacks.onSwitchSchema)?.invoke(schemaId)
                            viewModel.closeOverlay()
                        },
                        modifier = panelMaterial.fillMaxSize(),
                    )
                    is OverlayRoute.SkinPicker -> com.kingzcheung.xime.ui.menubar.SkinPickerView(
                        backgroundColor = keyboardBgColor,
                        accentColor = accentColor,
                        keyTextColor = keyTextColor,
                        keyBgColor = keyBgColor,
                        onApplied = { viewModel.closeOverlay() },
                        onOpenSettings = {
                            viewModel.closeOverlay()
                            val entry = com.kingzcheung.xime.ui.settings.SettingsSearchIndex
                                .firstOrNull { it.title == "本地皮肤保存位" }
                            if (entry != null) {
                                com.kingzcheung.xime.ui.settings.SettingsSearchFocus.open(entry)
                                callbacks.onSettingsPage?.invoke(entry.target)
                            } else {
                                callbacks.onSettings?.invoke()
                            }
                        },
                        onHapticFeedback = onHapticFeedback,
                        modifier = panelMaterial.fillMaxSize(),
                    )
                    is OverlayRoute.Clipboard -> {
                        val steadyCollapsedBoardHeightDp = ((LocalClipboardPanelExpansion.current?.collapsedHeight ?: state.keyboardHeightDp)
                            .toFloat() - candidateBarHeightDp(candidateBarScale)).coerceAtLeast(1f)
                        CompositionLocalProvider(
                            com.kingzcheung.xime.ui.menubar.LocalClipboardCollapsedBoardHeightDp provides steadyCollapsedBoardHeightDp,
                        ) {
                            ClipboardView(
                                clipboardItems = state.clipboardItems,
                                quickSendItems = state.quickSendItems,
                                selectedTab = p.route.tab,
                                backgroundColor = keyboardBgColor,
                                keyTextColor = keyTextColor,
                                keyBgColor = keyBgColor,
                                viewModel = viewModel,
                                onSelectItem = { text ->
                                    callbacks.onClipboardRecordCommitted?.invoke()
                                    callbacks.onClipboardSelect?.invoke(text)
                                    if (com.kingzcheung.xime.ui.menubar.clipboardClosesAfterPaste(keyboardContext)) viewModel.leaveClipboard()
                                },
                                onSplitWords = { text, _ -> viewModel.pushOverlay(OverlayRoute.SplitWords(text)) },
                                onBack = { viewModel.leaveClipboard() },
                                onClipboardTabChange = { viewModel.replaceOverlayRoute(OverlayRoute.Clipboard(it, favorites = p.route.favorites)) },
                                bottomPaddingDp = 0,
                                modifier = panelMaterial.fillMaxWidth().fillMaxHeight(),
                                onQuickSendAddClick = {
                                    viewModel.closeOverlay()
                                    callbacks.onShowQuickSendForm?.invoke()
                                },
                                onQuickSendEditItem = { id, text, code ->
                                    viewModel.closeOverlay()
                                    callbacks.onQuickSendEditItem?.invoke(id, text, code)
                                },
                                onFavoriteAddClick = { returnToFavorites ->
                                    viewModel.closeOverlay()
                                    callbacks.onShowFavoriteAddForm?.invoke(returnToFavorites)
                                },
                                onFavoriteEditItem = { id, text, code, title ->
                                    viewModel.closeOverlay()
                                    callbacks.onEditFavoriteTextItem?.invoke(id, text, code, title)
                                },
                                onFavoritesModeChange = { fav ->
                                    viewModel.replaceOverlayRoute(OverlayRoute.Clipboard(p.route.tab, favorites = fav))
                                },
                                onPullRemote = callbacks.onClipboardPullRemote,
                                pullRemoteAvailable = state.clipboardSyncEnabled,
                                onImageSelect = { image ->
                                    callbacks.onClipboardRecordCommitted?.invoke()
                                    callbacks.onClipboardImageSelect?.invoke(image)
                                },
                                onImageShare = callbacks.onClipboardImageShare,
                                onSystemImagePaste = callbacks.onClipboardImageSystemPaste,
                                imagesExpanded = state.clipboardImagesExpanded,
                                onExpandImages = callbacks.onExpandClipboardImages,
                                onCollapseImages = callbacks.onCollapseClipboardImages,
                                onOpenSearch = callbacks.onClipboardSearchOpen,
                                onRecognizeDocument = { viewModel.showOverlay(OverlayRoute.Ocr) },
                                onTranslateText = callbacks.onClipboardTranslate?.takeIf { callbacks.clipboardTranslateAvailable() },
                                initialFavorites = p.route.favorites,
                                onHapticFeedback = onHapticFeedback,
                            )
                        }
                    }
                    is OverlayRoute.Edit -> {
                        val editAction: (String) -> Unit = { action ->
                            if (action != "select_reset") callbacks.onKeyPressDown?.invoke(action)
                            when (action) {
                                "delete" -> callbacks.onKeyPress("delete", false)
                                "enter" -> callbacks.onKeyPress("enter", false)
                                else -> callbacks.onToolbarEditingAction?.invoke(action)
                            }
                        }
                        EditKeyboardLayout(
                            onAction = editAction,
                            showBackKey = false,
                            onBack = { toolbarFeedback(); viewModel.closeOverlay() },
                            backgroundColor = keyboardBgColor,
                            textColor = keyTextColor,
                            accentColor = accentColor,
                            keyBgColor = keyBgColor,
                            bottomPaddingDp = 0,
                            keyCornerRadius = kbKeyCornerRadiusDp,
                            shadowEnabled = kbShadowEnabled,
                            shadowElevation = kbShadowElevationDp,
                            shadowShapeRadius = kbShadowShapeRadiusDp,
                            modifier = panelMaterial.fillMaxWidth().fillMaxHeight(),
                            enterKeyText = state.enterKeyText,
                        )
                    }
                    is OverlayRoute.Emoji -> CompositionLocalProvider(LocalKeyReleaseFeedback provides callbacks.onKeyRelease) {
                        EmojiKeyboardLayout(
                            onDeleteFace = callbacks.onDeleteKaomoji,
                            pickedKaomoji = pickedKaomoji,
                            onEmojiSelect = { emoji ->
                                if (emoji == "delete" || emoji == "clear_composition" || emoji == "clear_all" ||
                                    emoji == "undo_clear" || emoji == "enter") {
                                    callbacks.onKeyPress(emoji, false)
                                } else {
                                    onHapticFeedback?.invoke()
                                    (callbacks.onCommitExactText ?: callbacks.onCommitText)?.invoke(emoji)
                                }
                            },
                            onImageEmojiSelect = callbacks.onCommitImage,
                            onBack = { viewModel.closeOverlay() },
                            backgroundColor = keyboardBgColor,
                            textColor = keyTextColor,
                            accentColor = accentColor,
                            keyBgColor = keyBgColor,
                            specialKeyBackgroundColor = specialKeyBgColor,
                            specialKeyTextColor = specialKeyTextColor,
                            bubbleBackgroundColor = themeSpecialKeyColor,
                            enterKeyText = state.enterKeyText,
                            shadowEnabled = kbShadowEnabled,
                            shadowElevation = kbShadowElevationDp,
                            shadowShapeRadius = kbShadowShapeRadiusDp,
                            keyCornerRadius = kbKeyCornerRadiusDp,
                            isFloatingMode = state.isFloatingMode,
                            onKeyPressDown = callbacks.onKeyPressDown,
                            bottomPaddingDp = 0,
                            modifier = panelMaterial.fillMaxWidth().fillMaxHeight(),
                            onHapticFeedback = onHapticFeedback,
                        )
                    }
                    is OverlayRoute.Symbol -> {
                        val symbolOverlayHost = remember { UnifiedKeyOverlayHost() }
                        val symbolUseT9Policy = numberKeyboardUsesT9Policy(state.inputProfile, state.isAsciiMode)
                        val symbolSpacingSection = numberKeyboardSpacingSection(
                            state.inputProfile,
                            state.isAsciiMode,
                            hasNumberSpacingOverride = "number" in com.kingzcheung.xime.settings.KeysConfigHelper.getKeyboardKeyConfig().spacingOverrides,
                        )
                        CompositionLocalProvider(
                            LocalKeyReleaseFeedback provides callbacks.onKeyRelease,
                            LocalUnifiedKeyOverlayHost provides symbolOverlayHost,
                        ) {
                            SymbolKeyboardLayout(
                                onKeyPressDown = callbacks.onKeyPressDown,
                                isFloatingMode = state.isFloatingMode,
                                onSelectExact = { symbol ->
                                    (callbacks.onCommitExactText ?: callbacks.onCommitText)?.invoke(symbol)
                                },
                                onSelect = { symbol ->
                                    if (symbol == "delete" || symbol == "clear_composition" || symbol == "clear_all" ||
                                        symbol == "undo_clear" || symbol == "space" || symbol == "enter") {
                                        callbacks.onKeyPress(symbol, false)
                                    } else {
                                        callbacks.onCommitText?.invoke(symbol)
                                    }
                                },
                                onBack = { viewModel.returnToTextKeyboard() },
                                onNumber = { viewModel.enterPanel(PanelType.NUMBER) },
                                shadowEnabled = kbShadowEnabled,
                                shadowElevation = kbShadowElevationDp,
                                shadowShapeRadius = kbShadowShapeRadiusDp,
                                keyCornerRadius = kbKeyCornerRadiusDp,
                                spacingSection = symbolSpacingSection,
                                useT9VisualPolicy = symbolUseT9Policy,
                                specialKeyBackgroundColor = specialKeyBgColor,
                                specialKeyTextColor = specialKeyTextColor,
                                bubbleBackgroundColor = themeSpecialKeyColor,
                                enterKeyText = state.enterKeyText,
                                backgroundColor = keyboardBgColor,
                                textColor = keyTextColor,
                                accentColor = accentColor,
                                keyBgColor = keyBgColor,
                                bottomPaddingDp = 0,
                                modifier = panelMaterial
                                    .fillMaxWidth()
                                    .fillMaxHeight()
                                    .registerUnifiedKeyOverlayHost(symbolOverlayHost),
                                onHapticFeedback = onHapticFeedback,
                            )
                        }
                    }
                    is OverlayRoute.SplitWords -> SplitWordsView(
                        text = p.route.text,
                        backgroundColor = keyboardBgColor,
                        viewModel = viewModel,
                        onBack = { viewModel.popOverlay() },
                        onNavigateToQuickSend = { viewModel.showOverlay(OverlayRoute.Clipboard(1)) },
                        onConfirmText = { text -> callbacks.onCommitText?.invoke(text) },
                        onConfirmClose = {
                            if (com.kingzcheung.xime.ui.menubar.clipboardClosesAfterPaste(keyboardContext)) viewModel.leaveClipboard()
                            else viewModel.popOverlay()
                        },
                        bottomPaddingDp = 0,
                        hintPillBaseColor = keyTextColor,
                        modifier = panelMaterial.fillMaxWidth().fillMaxHeight(),
                    )
                    is OverlayRoute.ToolPanel -> InfoPanel(
                        title = state.toolPanelTitle,
                        nodes = state.toolPanelUiNodes ?: emptyList(),
                        items = state.toolPanelItems,
                        isLoading = state.toolPanelLoading,
                        backgroundColor = keyboardBgColor,
                        textColor = keyTextColor,
                        accentColor = accentColor,
                        itemBgColor = keyBgColor,
                        bottomPaddingDp = 0,
                        onClose = { callbacks.onToolPanelClose?.invoke() },
                        onAction = { actionId -> callbacks.onToolPanelAction?.invoke(actionId) },
                        onItemClick = { item -> callbacks.onToolPanelItemClick?.invoke(item) },
                        modifier = panelMaterial.fillMaxWidth().fillMaxHeight(),
                    )
                    is OverlayRoute.Ocr -> com.kingzcheung.xime.ocr.OcrCameraPanel(
                        active = effectiveOverlayVisible && p.route == OverlayRoute.Ocr,
                        background = keyboardBgColor,
                        textColor = keyTextColor,
                        accent = accentColor,
                        onClose = {
                            viewModel.closeOverlay()
                            com.kingzcheung.xime.ocr.DocumentOcrActivity.finishHost()
                        },
                        onConfirmed = {
                            callbacks.onReviewOcrText?.invoke(it)
                        },
                        modifier = panelMaterial.fillMaxSize(),
                    )
                }
                else -> {}
            }
        }
    }
}

@Composable
private fun KeyboardBottomLiftSection(
    page: KeyboardPage,
    isVoiceMode: Boolean,
    voiceSticky: Boolean,
    isAsciiMode: Boolean,
    systemImePickerAnchor: Rect?,
    renderedBottomPaddingDp: Int,
    bottomLiftCursorOn: Boolean,
    inputPreferences: KeyboardInputPreferences,
    bottomLiftIconColor: Color,
    accentColor: Color,
    bottomLiftActionsEnabled: Boolean,
    quickAction: (String) -> ToolbarAction?,
    onCursorMove: ((Int) -> Unit)?,
    onLongPressSelectTriggered: (() -> Unit)?,
    onSwitchLanguage: () -> Unit,
    onOpenSchemaList: (Rect) -> Unit,
    onOpenClipboard: () -> Unit,
    onOpenFavorites: () -> Unit,
    onToggleVoice: () -> Unit,
    onToggleContinuousVoice: () -> Unit,
    onHideKeyboard: () -> Unit,
    onToolbarFeedback: () -> Unit,
    onResetDarkMode: () -> Unit,
    onLeftButtonBounds: (Rect) -> Unit,
    onRightButtonBounds: (Rect) -> Unit,
    sliderState: BottomLiftSliderState,
) {
    fun isBottomLiftActionActive(action: BottomLiftAction): Boolean = when (action) {
        BottomLiftAction.CLIPBOARD -> (page as? KeyboardPage.Overlay)?.route is OverlayRoute.Clipboard
        BottomLiftAction.VOICE -> isVoiceMode || voiceSticky
        BottomLiftAction.LANGUAGE -> (page as? KeyboardPage.Overlay)?.route is OverlayRoute.SchemaList ||
            systemImePickerAnchor != null
        BottomLiftAction.HIDE_KEYBOARD -> false
        else -> action.toolbarButton?.let { btn -> quickAction(btn.id)?.active } == true
    }
    BottomLiftSpacer(
        heightDp = renderedBottomPaddingDp,
        cursorEnabled = bottomLiftCursorOn,
        cursorLongPressSelectEnabled = inputPreferences.bottomLiftCursorLongPressSelect,
        onCursorMove = onCursorMove,
        onLongPressSelectTriggered = onLongPressSelectTriggered,
        isAsciiMode = isAsciiMode,
        iconColor = bottomLiftIconColor,
        accentColor = accentColor,
        showActionButtons = inputPreferences.bottomLiftActions,
        actionsEnabled = bottomLiftActionsEnabled,
        leftAction = inputPreferences.bottomLiftLeftAction,
        rightAction = inputPreferences.bottomLiftRightAction,
        leftActive = isBottomLiftActionActive(inputPreferences.bottomLiftLeftAction),
        rightActive = isBottomLiftActionActive(inputPreferences.bottomLiftRightAction),
        onSwitchLanguage = onSwitchLanguage,
        onOpenSchemaList = onOpenSchemaList,
        onOpenClipboard = onOpenClipboard,
        onOpenFavorites = onOpenFavorites,
        onToggleVoice = onToggleVoice,
        onToggleContinuousVoice = onToggleContinuousVoice,
        onHideKeyboard = onHideKeyboard,
        onToolbarAction = { btn ->
            onToolbarFeedback()
            quickAction(btn.id)?.onClick?.invoke()
        },
        onResetDarkMode = onResetDarkMode,
        onLeftButtonBounds = onLeftButtonBounds,
        onRightButtonBounds = onRightButtonBounds,
        sliderState = sliderState,
    )
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.KeyboardPostPanelOverlays(
    inlineEditor: InlineQuickActionEditor,
    allQuickActions: List<ToolbarAction>,
    showInlineSaveHint: Boolean,
    showInlineEditHint: Boolean,
    showToolbarClipboardHint: Boolean,
    toolbarClipboardAnchor: Rect,
    bottomLiftLeftHint: String?,
    bottomLiftLeftBounds: Rect,
    bottomLiftRightHint: String?,
    bottomLiftRightBounds: Rect,
    overlayRootCoordinates: androidx.compose.ui.layout.LayoutCoordinates?,
    systemImePickerAnchor: Rect?,
    onDismissImePicker: () -> Unit,
    onSelectSystemIme: (String) -> Unit,
    onOpenSystemImeSettings: () -> Unit,
    incognitoConfirm: Boolean,
    onDismissIncognitoConfirm: () -> Unit,
    quickContext: android.content.Context,
    showStickersHere: Boolean,
    topOverhangDp: Int,
    activeStickers: List<com.kingzcheung.xime.settings.StudioStickerItem>,
    stickerBottomInsetPx: Float,
    keyBgColor: Color,
    keyTextColor: Color,
    accentColor: Color,
    onHapticFeedback: (() -> Unit)?,
) {
    InlineQuickActionOverlay(
        inlineEditor, allQuickActions, showInlineSaveHint,
        keyBgColor, keyTextColor, accentColor, showEditHint = showInlineEditHint,
    )
    val activeHintPills = buildList {
        if (showToolbarClipboardHint && toolbarClipboardAnchor != Rect.Zero) {
            add(AnchoredHintBubble("长按进入常用语", toolbarClipboardAnchor, above = false, tag = "hint-toolbar-clipboard-long-press"))
        }
        bottomLiftLeftHint?.let { text ->
            if (bottomLiftLeftBounds != Rect.Zero) {
                add(AnchoredHintBubble(text, bottomLiftLeftBounds, above = true, tag = "hint-bottom-lift-left-long-press"))
            }
        }
        bottomLiftRightHint?.let { text ->
            if (bottomLiftRightBounds != Rect.Zero) {
                add(AnchoredHintBubble(text, bottomLiftRightBounds, above = true, tag = "hint-bottom-lift-right-long-press"))
            }
        }
    }
    if (activeHintPills.isNotEmpty()) {
        AnchoredHintPillsOverlay(activeHintPills, overlayRootCoordinates, keyTextColor)
    }
    SystemImePickerOverlay(
        anchorInRoot = systemImePickerAnchor,
        rootCoordinates = overlayRootCoordinates,
        accentColor = accentColor,
        onDismiss = onDismissImePicker,
        onSelectIme = onSelectSystemIme,
        onOpenSystemSettings = onOpenSystemImeSettings,
    )
    if (incognitoConfirm) {
        var incognitoDontAskAgain by remember { mutableStateOf(false) }
        KeyboardConfirmCard(
            title = "开启无痕模式？",
            message = "开启后打字不学新词、不调选词顺序，新复制的内容不会记进剪贴板；已有的剪贴板记录照常能用。再点一次「无痕」就关闭。",
            confirmLabel = "开启",
            destructive = false,
            tag = "incognito-confirm",
            modifier = Modifier.matchParentSize(),
            checkboxLabel = "下次不再提示",
            checked = incognitoDontAskAgain,
            onCheckedChange = { incognitoDontAskAgain = it },
            onCancel = { onHapticFeedback?.invoke(); onDismissIncognitoConfirm() },
            onConfirm = {
                onHapticFeedback?.invoke()
                if (incognitoDontAskAgain) {
                    SettingsPreferences.setSkipIncognitoConfirm(quickContext, true)
                }
                onDismissIncognitoConfirm()
                SettingsPreferences.setIncognito(quickContext, true)
            },
        )
    }
    val useExternalFrontOverhang = showStickersHere && topOverhangDp > 0
    val frontInCardStickers = if (showStickersHere) {
        if (useExternalFrontOverhang) activeStickers.filter { !it.behindKeys && !it.allowTopOverhang }
        else activeStickers.filter { !it.behindKeys }
    } else emptyList()
    if (frontInCardStickers.isNotEmpty()) {
        StudioStickerLayer(stickers = frontInCardStickers, bottomInsetPx = stickerBottomInsetPx)
    }
}

@Composable
private fun KeyboardResizeHostSection(
    state: KeyboardUiState,
    inputPreferences: KeyboardInputPreferences,
    sessionKey: Any,
    splitGapPreview: androidx.compose.runtime.MutableState<Float?>,
    resizePreviewRect: androidx.compose.runtime.MutableState<ResizeRect>,
    liveResizePreviewRect: androidx.compose.runtime.MutableState<ResizeRect>,
    initialPreviewRect: ResizeRect,
    nonSplitPreviewRect: ResizeRect?,
    previewPaddingDp: androidx.compose.runtime.MutableIntState,
    fixedRange: IntRange,
    fixedBottomInsetDp: Int,
    hostWidthPx: Float,
    hostHeightPx: Float,
    minBottomPx: Float,
    initialPadding: Int,
    floatingBottomClearance: State<Float>,
    resizeControlDensity: androidx.compose.ui.unit.Density,
    resizeRotation: androidx.compose.runtime.MutableFloatState,
    resizeDraggingState: androidx.compose.runtime.MutableState<Boolean>,
    controls: @Composable () -> Unit,
) {
    // 调节框按分体画（外侧贴边、拖中缝）：26/14 键和固定中文九键都是；比例上下限和正方形吸附仍只给 26/14 键算。
    val splitActive = inputPreferences.splitKeyboardEnabled &&
        splitsFullWidth(state.currentSchemaId, state.isAsciiMode, state.isFloatingMode)
    val letterSplit = splitActive && supportsSplitKeyboard(state.currentSchemaId, state.isAsciiMode)
    val splitLandscape = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    val splitContext = LocalContext.current
    val splitPitchDp = rememberCalibratedKeyPitchDp()
    val splitGapSetting = splitGapPreview.value
        ?: if (splitLandscape) inputPreferences.splitGapLandscape else inputPreferences.splitGapPortrait
    val resizePreviewWidthPx by remember(sessionKey) { derivedStateOf { resizePreviewRect.value.width } }
    val splitGapFraction = SplitKeyboardGeometry.resolvedGap(
        splitGapSetting,
        resizePreviewWidthPx / resizeControlDensity.density,
        SplitKeyboardGeometry.gutterDp(state.isFloatingMode),
        splitPitchDp,
    )
    KeyboardResizeControlsHost(
        previewRect = resizePreviewRect,
        liveRectState = liveResizePreviewRect,
        initialRect = initialPreviewRect,
        previewPaddingDp = previewPaddingDp,
        fixedHeightRange = fixedRange,
        fixedBottomInsetDp = fixedBottomInsetDp,
        bounds = if (state.isFloatingMode) floatingViewportBounds(hostWidthPx, hostHeightPx, minBottomPx)
            else ResizeRect(
                0f, 0f, hostWidthPx,
                (hostHeightPx - fixedBottomInsetDp * resizeControlDensity.density).coerceAtLeast(1f),
            ),
        initialBottomPaddingDp = initialPadding,
        bottomKeyClearance = floatingBottomClearance,
        density = resizeControlDensity,
        aspectLimits = KeyboardAspectLimits.forLayout(state.inputProfile.layout.kind, letterSplit, splitGapFraction),
        squareSnap = KeyboardSquareSnap.forLayout(
            state.inputProfile.layout.kind, letterSplit, splitGapFraction,
            inputPreferences.wideKeys,
            numberRow = numberRowShown(
                inputPreferences.numberRow,
                zhuyin = state.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.ZHUYIN,
            ),
        ),
        splitGapFraction = splitGapSetting,
        splitPitchDp = splitPitchDp,
        onSplitGapChange = { splitGapPreview.value = it },
        onSplitGapCommit = {
            splitGapPreview.value?.let { SettingsPreferences.setSplitGapFraction(splitContext, splitLandscape, it) }
        },
        rotation = if (state.isFloatingMode) resizeRotation else null,
        nonSplitRect = nonSplitPreviewRect,
        onDragActiveChange = { resizeDraggingState.value = it },
        controls = controls,
    )
}

@Composable
private fun PlaceOnlyWhen(
    placed: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    androidx.compose.ui.layout.Layout(content = content, modifier = modifier) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints) }
        val width = placeables.maxOfOrNull { it.width } ?: constraints.minWidth
        val height = placeables.maxOfOrNull { it.height } ?: constraints.minHeight
        layout(width, height) {
            if (placed) placeables.forEach { it.place(0, 0) }
        }
    }
}

@Composable
private fun KeyboardResizeControlsHost(
    previewRect: androidx.compose.runtime.MutableState<ResizeRect>,
    liveRectState: androidx.compose.runtime.MutableState<ResizeRect>?,
    initialRect: ResizeRect,
    previewPaddingDp: androidx.compose.runtime.MutableIntState,
    fixedHeightRange: IntRange,
    fixedBottomInsetDp: Int,
    bounds: ResizeRect,
    initialBottomPaddingDp: Int,
    bottomKeyClearance: State<Float>,
    density: androidx.compose.ui.unit.Density,
    aspectLimits: KeyboardAspectLimits,
    squareSnap: KeyboardSquareSnap?,
    splitGapFraction: Float?,
    splitPitchDp: Float?,
    onSplitGapChange: (Float) -> Unit,
    onSplitGapCommit: () -> Unit,
    rotation: androidx.compose.runtime.MutableFloatState?,
    nonSplitRect: ResizeRect?,
    onDragActiveChange: (Boolean) -> Unit,
    controls: @Composable () -> Unit,
) {
    val currentBottomPadding = previewPaddingDp.intValue
    val currentBottomClearance = bottomKeyClearance.value
    val session = remember(
        previewRect, liveRectState, initialRect, bounds, fixedHeightRange, fixedBottomInsetDp,
        currentBottomPadding, currentBottomClearance, initialBottomPaddingDp,
        aspectLimits, squareSnap, splitGapFraction, splitPitchDp,
        onSplitGapChange, onSplitGapCommit, rotation, nonSplitRect, onDragActiveChange,
    ) {
        KeyboardResizePreviewState(
            rectState = previewRect,
            liveRectState = liveRectState,
            initialRect = initialRect,
            onRectChange = {
                previewRect.value = it
                liveRectState?.value = it
            },
            bounds = bounds,
            fixedHeightRange = fixedHeightRange,
            fixedBottomInsetDp = fixedBottomInsetDp,
            bottomPaddingDp = currentBottomPadding,
            floatingBottomClearanceDp = currentBottomClearance,
            initialBottomPaddingDp = initialBottomPaddingDp,
            onBottomPaddingChange = { previewPaddingDp.intValue = it },
            onDragActiveChange = onDragActiveChange,
            aspectLimits = aspectLimits,
            squareSnap = squareSnap,
            splitGapFraction = splitGapFraction,
            splitPitchDp = splitPitchDp,
            onSplitGapChange = onSplitGapChange,
            onSplitGapCommit = onSplitGapCommit,
            rotation = rotation,
            nonSplitRect = nonSplitRect,
        )
    }
    CompositionLocalProvider(
        LocalDensity provides density,
        LocalKeyboardResizePreviewState provides session,
    ) {
        Box(Modifier.fillMaxSize()) { controls() }
    }
}

/**
 * 长按候选的卡片：忘掉学习记录；引擎候选还能固定（[pinned] 非空：false 显示「固定」，true 显示「取消固定」）。
 * 没固定、现在排第 2 位以后（[placeHere] ≥ 2）时多一个「固定在第 N 位」：锁在现在的位置，别的词照常学习；
 * 这时原来的「固定」写成「固定第一」。已固定时 [pinnedPlace] 说明固定在哪（0 排第一）。
 */
@Composable
internal fun ForgetLearningConfirm(word: String, message: String?, modifier: Modifier,
    onCancel: () -> Unit, onConfirm: () -> Unit, pinned: Boolean? = null, onPin: () -> Unit = {},
    pinnedPlace: Int = 0, placeHere: Int = 0, onPinHere: () -> Unit = {},
    onEdit: (() -> Unit)? = null, usePinCardStyle: Boolean = false) {
    if (pinned == null && !usePinCardStyle) {
        KeyboardConfirmCard(
            title = if (onEdit != null) "「$word」" else "忘掉学习",
            message = message ?: "忘掉「$word」的学习记录？词库里本来有的词会回到原来的位置，自己打出来的新词会消失。",
            confirmLabel = "忘掉",
            destructive = true,
            tag = "forget-learning-confirm",
            modifier = modifier, onCancel = onCancel, onConfirm = onConfirm,
            headerActionLabel = if (onEdit != null) "点击修改" else null,
            onHeaderAction = onEdit)
        return
    }
    if (pinned == null) {
        val actions = listOf(
            PinCardAction("忘记", "forget-learning-confirm-forget", PinCardIcon.Forget, destructive = true, onClick = onConfirm),
        )
        CandidatePinCard(word, message, actions, modifier, onCancel, onEdit = onEdit)
        return
    }
    // 用户 11-16：说明太长、按钮名不合适。改成图标加短名「固定首位」「固定当前位置(N)」「取消固定」「忘记」，
    // 一行排开都看得见；说明只在已固定时留一行「已固定在第 N 位」。
    val here = !pinned && placeHere >= 2
    val actions = buildList {
        if (pinned) add(PinCardAction("取消固定", "forget-learning-confirm-extra", PinCardIcon.Unpin, onClick = onPin))
        else {
            add(PinCardAction("固定首位", "forget-learning-confirm-extra", PinCardIcon.Pin, onClick = onPin))
            if (here) add(PinCardAction("固定当前位置($placeHere)", "forget-learning-confirm-extra2",
                PinCardIcon.PinAt(placeHere), onClick = onPinHere))
        }
        add(PinCardAction("忘记", "forget-learning-confirm-forget", PinCardIcon.Forget, destructive = true, onClick = onConfirm))
    }
    CandidatePinCard(word, message ?: if (pinned && pinnedPlace >= 1) "已固定在第 $pinnedPlace 位" else null,
        actions, modifier, onCancel, onEdit = onEdit)
}

private sealed interface PinCardIcon {
    data object Pin : PinCardIcon
    data class PinAt(val place: Int) : PinCardIcon
    data object Unpin : PinCardIcon
    data object Forget : PinCardIcon
}

private class PinCardAction(val label: String, val tag: String, val icon: PinCardIcon,
    val destructive: Boolean = false, val onClick: () -> Unit)

/** 候选栏原地单行编辑英文记忆词：不另弹悬浮窗，直接占候选栏位置，下方按键保持完整可用。 */
@Composable
private fun EnglishMemoryInlineEditBar(
    originalWord: String,
    initialText: String,
    textColor: Color,
    accentColor: Color,
    inputBgColor: Color,
    onSave: (String) -> Unit,
    onCancel: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
) {
    val currentOnSave by rememberUpdatedState(onSave)
    val currentOnFocusChange by rememberUpdatedState(onFocusChange)
    val save: () -> Unit = {
        val text = QuickSendFormEditTextHolder.editText?.text?.toString().orEmpty()
        currentOnSave(text)
    }
    val currentSave by rememberUpdatedState(save)
    DisposableEffect(originalWord) {
        val submit: () -> Unit = { currentSave() }
        QuickSendFormEditTextHolder.onSubmit = submit
        onDispose {
            if (QuickSendFormEditTextHolder.onSubmit === submit) {
                QuickSendFormEditTextHolder.onSubmit = null
            }
        }
    }
    val pillBg = if (inputBgColor == Color.Unspecified || inputBgColor.alpha == 0f) {
        textColor.copy(alpha = 0.08f)
    } else {
        inputBgColor.copy(alpha = 0.78f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(CANDIDATE_BAR_BASE_HEIGHT_DP.dp)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("english-memory-inline-editor"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(10.dp))
                .background(pillBg)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            key(originalWord) {
                AndroidView(
                    factory = { context ->
                        PopupSelectableEditText(context).apply {
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                            showSoftInputOnFocus = false
                            isSingleLine = true
                            maxLines = 1
                            textSize = 15f
                            hint = "修改英文词"
                            gravity = android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START
                            setPadding(0, 0, 0, 0)
                            setText(initialText)
                            setSelection(initialText.length)
                            imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION or
                                android.view.inputmethod.EditorInfo.IME_ACTION_NONE
                            onFocusChangeListener = android.view.View.OnFocusChangeListener { _, hasFocus ->
                                currentOnFocusChange(hasFocus)
                            }
                            setOnClickListener { currentOnFocusChange(true) }
                            QuickSendFormEditTextHolder.editText = this
                            post { requestFocus() }
                        }
                    },
                    update = { editText ->
                        editText.setTextColor(textColor.toArgb())
                        editText.setHintTextColor(textColor.copy(alpha = 0.45f).toArgb())
                        editText.handleColor = accentColor.toArgb()
                        editText.highlightColor = accentColor.copy(alpha = 0.28f).toArgb()
                    },
                    onReset = null,
                    onRelease = { editText ->
                        if (QuickSendFormEditTextHolder.editText === editText) {
                            QuickSendFormEditTextHolder.editText = null
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(accentColor.copy(alpha = 0.16f))
                .clickable(onClick = save)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("english-memory-inline-save"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "保存",
                color = accentColor,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        }
        androidx.compose.material3.IconButton(
            onClick = onCancel,
            modifier = Modifier.size(32.dp).testTag("english-memory-inline-cancel"),
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "取消",
                tint = textColor.copy(alpha = 0.75f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 长按引擎候选的卡片：标题、最多一行说明、一行等宽的图标按钮；右上角 × 和点卡片外面都是取消。 */
@Composable
private fun CandidatePinCard(word: String, note: String?, actions: List<PinCardAction>, modifier: Modifier,
    onCancel: () -> Unit, onEdit: (() -> Unit)? = null) {
    val cardColors = keyboardCardColors()
    val tag = "forget-learning-confirm"
    Box(
        modifier = modifier
            .background(cardColors.scrim)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onCancel)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.widthIn(max = 360.dp),
            colors = CardDefaults.cardColors(containerColor = cardColors.card)
        ) {
            Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .then(
                                if (onEdit != null) Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onEdit)
                                    .padding(vertical = 4.dp)
                                    .testTag("forget-learning-confirm-edit")
                                else Modifier
                            ),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text(
                            "「$word」",
                            style = MaterialTheme.typography.titleMedium,
                            color = cardColors.text,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                        )
                        if (onEdit != null) {
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "点击修改",
                                style = MaterialTheme.typography.labelSmall,
                                color = cardColors.text.copy(alpha = 0.5f),
                                maxLines = 1,
                                modifier = Modifier.alignByBaseline(),
                            )
                        }
                    }
                    androidx.compose.material3.IconButton(onClick = onCancel) {
                        Icon(Icons.Default.Close, contentDescription = "取消", tint = cardColors.text.copy(alpha = .7f))
                    }
                }
                if (note != null) {
                    Column(Modifier.padding(end = 8.dp).weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        Text(note, style = MaterialTheme.typography.bodyMedium, color = cardColors.text.copy(alpha = .7f),
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Spacer(Modifier.height(8.dp))
                    }
                }
                Row(Modifier.padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    actions.forEach { action ->
                        val tint = if (action.destructive) MaterialTheme.colorScheme.error else cardColors.text
                        Column(
                            Modifier.weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(cardColors.text.copy(alpha = .08f))
                                .clickable(onClick = action.onClick)
                                .padding(horizontal = 4.dp, vertical = 8.dp)
                                .testTag(action.tag),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            PinCardIconView(action.icon, tint)
                            Spacer(Modifier.height(4.dp))
                            Text(action.label, style = MaterialTheme.typography.labelMedium, color = tint,
                                textAlign = TextAlign.Center, maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinCardIconView(icon: PinCardIcon, tint: Color) {
    val size = Modifier.size(22.dp)
    when (icon) {
        PinCardIcon.Pin -> Icon(Icons.Default.PushPin, null, size, tint)
        PinCardIcon.Forget -> Icon(Icons.Default.DeleteOutline, null, size, tint)
        // 取消固定：图钉上画一道斜杠。
        PinCardIcon.Unpin -> Icon(Icons.Outlined.PushPin, null, size.drawWithContent {
            drawContent()
            drawLine(tint, androidx.compose.ui.geometry.Offset(2.dp.toPx(), 2.dp.toPx()),
                androidx.compose.ui.geometry.Offset(this.size.width - 2.dp.toPx(), this.size.height - 2.dp.toPx()),
                strokeWidth = 2.dp.toPx())
        }, tint)
        // 固定到当前位置：图钉右下角带位置数字。
        is PinCardIcon.PinAt -> Box(size) {
            Icon(Icons.Default.PushPin, null, Modifier.size(18.dp).align(Alignment.TopStart), tint)
            Text("${icon.place}", color = tint, fontSize = 10.sp, lineHeight = 10.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, modifier = Modifier.align(Alignment.BottomEnd))
        }
    }
}

/**
 * 键盘内的确认卡（忘掉学习、开启无痕）。和剪贴板删除确认同一套卡片颜色：按键色卡片、主题字色，
 * 不用 Material 底（深色 iOS 上曾是白卡）。点卡片外面等于取消。
 */
@Composable
internal fun KeyboardConfirmCard(title: String, message: String, confirmLabel: String, destructive: Boolean,
    tag: String, modifier: Modifier, onCancel: () -> Unit, onConfirm: () -> Unit,
    extraLabel: String? = null, onExtra: () -> Unit = {},
    /** 第二个附加按钮（长按候选的「固定在第 N 位」）；按钮多了一行放不下就换行。 */
    extra2Label: String? = null, onExtra2: () -> Unit = {},
    checkboxLabel: String? = null, checked: Boolean = false, onCheckedChange: ((Boolean) -> Unit)? = null,
    headerActionLabel: String? = null, onHeaderAction: (() -> Unit)? = null) {
    val cardColors = keyboardCardColors()
    Box(
        modifier = modifier
            .background(cardColors.scrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCancel
            )
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.widthIn(max = 300.dp),
            colors = CardDefaults.cardColors(containerColor = cardColors.card)
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (headerActionLabel != null && onHeaderAction != null) Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onHeaderAction)
                                .padding(vertical = 2.dp)
                                .testTag("forget-learning-confirm-edit")
                            else Modifier
                        ),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = cardColors.text,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                    )
                    if (headerActionLabel != null && onHeaderAction != null) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = headerActionLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = cardColors.text.copy(alpha = 0.5f),
                            maxLines = 1,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cardColors.text.copy(alpha = .7f)
                )
                }
                Spacer(Modifier.height(12.dp))
                if (checkboxLabel != null && onCheckedChange != null && extraLabel == null && extra2Label == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onCheckedChange(!checked) }
                                )
                                .testTag("$tag-checkbox"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                                modifier = Modifier.size(18.dp),
                                colors = androidx.compose.material3.CheckboxDefaults.colors(
                                    uncheckedColor = cardColors.text.copy(alpha = 0.6f),
                                ),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = checkboxLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = cardColors.text.copy(alpha = 0.85f),
                                maxLines = 1,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onCancel, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                                Text("取消", color = cardColors.text.copy(alpha = .7f))
                            }
                            TextButton(onClick = onConfirm, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                                Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else cardColors.text)
                            }
                        }
                    }
                } else {
                    ConfirmCardButtons {
                        TextButton(onClick = onCancel) {
                            Text("取消", color = cardColors.text.copy(alpha = .7f))
                        }
                        if (extraLabel != null) {
                            Spacer(Modifier.width(4.dp))
                            TextButton(onClick = onExtra, modifier = Modifier.testTag("$tag-extra")) {
                                Text(extraLabel, color = cardColors.text)
                            }
                        }
                        if (extra2Label != null) {
                            Spacer(Modifier.width(4.dp))
                            TextButton(onClick = onExtra2, modifier = Modifier.testTag("$tag-extra2")) {
                                Text(extra2Label, color = cardColors.text)
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                        TextButton(onClick = onConfirm) {
                            Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else cardColors.text)
                        }
                    }
                }
            }
        }
    }
}

/** 长按删除待确认项：词文本 + 用户确认后执行的删除动作（候选栏/展开页共用）。 */
private data class DeletePendingWord(
    val word: String,
    /** 弹窗说明；为空时用词库学习的说明。 */
    val message: String? = null,
    /** 引擎候选的固定按钮；null＝不显示（手写候选、没在组词）。 */
    val pin: PinChoice? = null,
    /** 个人记忆英文词的编辑入口；null＝不可编辑。 */
    val onEdit: (() -> Unit)? = null,
    /** 与中文候选一致的 CandidatePinCard 风格（右上角 × + 底部圆角按钮）。 */
    val usePinCardStyle: Boolean = false,
    val onConfirm: () -> Unit,
)

/** 卡片底部的按钮，一行放不下（多了「固定在第 N 位」）就换行。 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ConfirmCardButtons(content: @Composable () -> Unit) {
    // 和原来的 Row 一样按内容宽，放得下时位置不变；放不下才换行。
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.End,
        verticalArrangement = Arrangement.Center,
    ) { content() }
}

/** 固定在第几位最多到这里（三页九个），和 candidate_pins.h 的 kMaxPlace 一致。 */
private const val MAX_PIN_PLACE = 27

/**
 * 长按卡片的固定按钮：现在是否已固定（[pinnedPlace] 固定在第几位，0 排第一），按下后切换；
 * [placeHere] ≥ 2 时还能「固定在第 N 位」（[applyHere]）。
 */
private class PinChoice(val pinned: Boolean, val pinnedPlace: Int = 0, val placeHere: Int = 0,
    val applyHere: (() -> Unit)? = null, val apply: () -> Unit)

private fun englishPinChoice(callbacks: KeyboardCallbacks, cs: com.kingzcheung.xime.service.CandidateState, word: String): PinChoice? {
    val onPin = callbacks.onEnglishAssociationPin ?: return null
    if (cs.pendingEnglishText.isEmpty()) return null
    val places = callbacks.englishAssociationPinPlaces(word) ?: return null
    val pinnedIdx = places.getOrElse(0) { -1 }
    val pinned = pinnedIdx >= 0
    val menuPlace = places.getOrNull(1) ?: 0
    val canPinHere = !pinned && menuPlace in 2..MAX_PIN_PLACE
    return PinChoice(
        pinned = pinned,
        pinnedPlace = pinnedIdx.coerceAtLeast(0),
        placeHere = if (canPinHere) menuPlace else 0,
        applyHere = if (canPinHere) ({ onPin(word, menuPlace) }) else null,
    ) {
        onPin(word, if (pinned) null else 1)
    }
}

/** 引擎候选长按时查一次固定状态；拿不到（没在组词、引擎正忙）就不显示固定按钮。 */
private fun pinChoice(callbacks: KeyboardCallbacks, cs: com.kingzcheung.xime.service.CandidateState, word: String): PinChoice? {
    val onPin = callbacks.onCandidatePin ?: return null
    if (!cs.isComposing) return null
    val places = callbacks.candidatePinPlaces(word)
    val pinned = if (places != null) places.getOrElse(0) { -1 } >= 0 else callbacks.candidatePinState(word) ?: return null
    val menuPlace = places?.getOrNull(1) ?: 0
    val onPinAt = callbacks.onCandidatePinAt?.takeIf { !pinned && menuPlace in 2..MAX_PIN_PLACE }
    return PinChoice(pinned, pinnedPlace = places?.getOrNull(0)?.coerceAtLeast(0) ?: 0,
        placeHere = if (onPinAt != null) menuPlace else 0,
        applyHere = onPinAt?.let { at -> { if (callbacks.isCandidateSnapshotCurrent(cs)) at(word, menuPlace) } }) {
        if (callbacks.isCandidateSnapshotCurrent(cs)) onPin(word, !pinned)
    }
}

/**
 * The clipboard above the search field, showing what the field matches as it is typed: committed
 * text, plus the word still being composed (its pinyin initials; on the 9-key keypad, its keys).
 * The composition is read here, so each key recomposes only this board, not the whole keyboard.
 */
@Composable
private fun ClipboardSearchResults(
    clipboard: com.kingzcheung.xime.clipboard.ClipboardManager,
    candidateState: State<CandidateState>,
    t9: Boolean,
    profile: com.kingzcheung.xime.settings.InputProfile,
    items: List<com.kingzcheung.xime.clipboard.ClipboardItem>,
    callbacks: KeyboardCallbacks,
    onRemoveText: (List<Long>) -> Unit,
    modifier: Modifier,
    showControls: Boolean = true,
    onHapticFeedback: (() -> Unit)? = null,
) {
    val field by clipboard.boardQuery.collectAsStateWithLifecycle()
    // 仅按已上屏文字搜索，避免组合态（尤其是双拼/形码/外部方案）用未上屏编码乱筛导致列表跳动或不准。
    val query = remember(field) { com.kingzcheung.xime.clipboard.ClipboardLiveQuery(field) }
    Box(modifier.clipToBounds()) {
    com.kingzcheung.xime.ui.menubar.ConnectedClipboardBoard(
        items, initialImages = false, expanded = false,
        onBack = {}, onQuickSend = {},
        onSelectText = { text -> callbacks.onClipboardSearchSelect?.invoke(text) },
        onRemoveText = onRemoveText, onAddQuick = {}, onSplit = { text, _ ->
            callbacks.onClipboardSearchSplit?.invoke(text)
        },
        onImageSelect = { image -> callbacks.onClipboardSearchImageSelect?.invoke(image) },
        onImageShare = { _, _ -> }, onSystemPaste = {}, onPullRemote = null,
        keepQueryOnDispose = true, liveQuery = query, showControls = showControls,
        onHapticFeedback = onHapticFeedback,
        modifier = Modifier.fillMaxSize(),
    )
    }
}

/**
 * 「键盘滑动」移光标：在键盘上横着滑过 60dp 后按格移动光标。字母键盘（含九键、笔画）和数字页、常用符号页共用这一套；
 * 以前只有字母键盘接了，切到数字页、常用符号页就滑不动（用户反馈 10-31「左右快捷横移在部分界面不可用」）。
 * [suppressCursorMove] 由页面里的语言键、退格左滑等置位，这一下手势不再当成移光标。
 */
@Composable
private fun keyboardSwipeCursor(
    onCursorMove: ((Int) -> Unit)?,
    inputPreferences: KeyboardInputPreferences,
    suppressCursorMove: androidx.compose.runtime.MutableState<Boolean>,
    canTrigger: () -> Boolean = { true },
): Modifier {
    val currentOnCursorMove = rememberUpdatedState(onCursorMove)
    val currentCanTrigger = rememberUpdatedState(canTrigger)
    val cursorUnitPx = rememberCursorUnitPx()
    val cursorRootView = LocalView.current.rootView
    if (onCursorMove == null || inputPreferences.cursorGesture != CursorGestureMode.KEYBOARD) return Modifier
    return Modifier.pointerInput(inputPreferences.cursorStepDp, inputPreferences.cursorSwipeLines, cursorUnitPx) {
        val fallbackStepPx = inputPreferences.cursorStepDp * cursorUnitPx
        val activationThresholdPx = 60.dp.toPx()
        awaitEachGesture {
            suppressCursorMove.value = false
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!currentCanTrigger.value()) return@awaitEachGesture
            var isCursorGesture = false
            val cursorSteps = CursorStepAccumulator(fallbackStepPx)
            var lastX = down.position.x

            do {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                val dx = change.position.x - down.position.x
                val dy = change.position.y - down.position.y

                if (!change.pressed) {
                    if (isCursorGesture) {
                        event.changes.forEach { it.consume() }
                        SpaceAfterCursorGuard.mark(change.uptimeMillis)
                    }
                    break
                }
                if (suppressCursorMove.value || change.isConsumed || (!isCursorGesture && !currentCanTrigger.value())) break
                if (abs(dx) > abs(dy) * 4f) {

                    if (!isCursorGesture && abs(dx) > activationThresholdPx) {
                        isCursorGesture = true
                        lastX = change.position.x
                        CursorLineMetrics.request()
                    }

                    if (isCursorGesture) {
                        event.changes.forEach { it.consume() }
                        cursorSteps.stepPx = lineCursorStepPx(cursorRootView.width / 2f,
                            inputPreferences.cursorSwipeLines, CursorLineMetrics.charsPerLine, fallbackStepPx, cursorUnitPx)
                        val steps = cursorSteps.move(change.position.x - lastX)
                        lastX = change.position.x
                        if (steps != 0) currentOnCursorMove.value?.invoke(steps)
                    }
                }
            } while (true)
        }
    }
}

/** 工具栏上这个插件的按钮对应的面板正开着：再点是关，按钮亮着。 */
internal fun toolPanelOpenFor(visible: Boolean, openPluginId: String, pluginId: String): Boolean =
    visible && openPluginId == pluginId

/** 局部修改中一段滑行音节在 sentenceCode 里的起止范围（removeStart 含该笔首个音节前自动补的隔音符）。 */
private data class SentenceGlideSpan(val removeStart: Int, val end: Int)

/** 将局部修改中滑行输入的编码按音节拆分，与普通输入 ChineseGlideDeleteHistory 的逐音节删除对齐。 */
private fun splitSentenceGlideSyllables(
    code: String,
    isDoublePinyin: Boolean,
    entries: List<List<String>>,
): List<String> {
    if (code.isEmpty()) return emptyList()
    com.kingzcheung.xime.glide.chineseCodeSyllables(
        raw = code,
        doublePinyin = isDoublePinyin,
        readings = emptyList(),
        entries = entries,
        allowIncomplete = true,
    )?.takeIf { it.isNotEmpty() && it.joinToString("") == code }?.let { return it }
    if (isDoublePinyin) {
        val out = ArrayList<String>()
        var i = 0
        while (i < code.length) {
            val start = i
            while (i < code.length && code[i] == '\'') i++
            val end = (i + 2).coerceAtMost(code.length)
            if (end > start) out += code.substring(start, end)
            i = end
        }
        return out
    }
    val syllables = com.kingzcheung.xime.settings.DoublePinyinScheme.SYLLABLES
    val out = ArrayList<String>()
    var i = 0
    while (i < code.length) {
        val start = i
        while (i < code.length && code[i] == '\'') i++
        if (i >= code.length) {
            if (out.isNotEmpty()) out[out.lastIndex] += code.substring(start)
            else out += code.substring(start)
            break
        }
        var matchedLen = 0
        for (len in minOf(6, code.length - i) downTo 1) {
            if (code.substring(i, i + len) in syllables) {
                matchedLen = len
                break
            }
        }
        val step = if (matchedLen > 0) matchedLen else 1
        out += code.substring(start, i + step)
        i += step
    }
    return out
}

private class CandidateBarHoldCache {
    var previousBar: CandidateBarState? = null
    var previousEnglishDiffs: Map<String, List<Int>> = emptyMap()
}
