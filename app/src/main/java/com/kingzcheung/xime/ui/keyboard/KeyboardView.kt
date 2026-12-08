package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.service.originalRemainingStart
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
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.absoluteOffset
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

/** How long startup may take before the loading panel shows "正在加载词库" and its progress bar. */
internal const val DEPLOY_NOTICE_DELAY_MS = 600L

/**
 * 首选上拖选改局部（PR #363）：在 26 键、内置 14 键全拼/双拼以及无双字母合并键的自定义单字母键盘布局（如乱序十七）启用；
 * 自建双字母合并键布局与九键继续沿用原有入口约束。
 */
internal fun usesSentenceDragEdit(profile: com.kingzcheung.xime.settings.InputProfile): Boolean =
    (profile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN ||
        profile.scheme == com.kingzcheung.xime.settings.InputScheme.PINYIN ||
        profile.capabilities.editablePinyin) &&
        (profile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.ALPHABETIC ||
            profile.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14 ||
            (profile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.MERGED &&
                com.kingzcheung.xime.settings.KeysConfigHelper.isSingleLetterSection(profile.layout.id)))

/**
 * 拖选改局部时按下的键接到编码后面的样子；不是编码键时为 null。26 键是小写字母；内置 14 键的合并键（qw）
 * 换成大写代表字母（Q），同打字时送给引擎的一样，l、m 和点选的单个字母照旧小写。
 */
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
    previewLetterLayout: Boolean = false,
    // Older hosts can discard the separate window touch region when the lock moves into the footer.
    onFloatingLockPositioned: ((android.graphics.Rect?) -> Unit)? = null,
    /** 为上边沿超界贴纸在卡片顶部预留的透明高度（dp）。 */
    topOverhangDp: Int = 0,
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

    val kbShadow = KeysConfigHelper.getKeyboardShadow()
    val kbKey = KeysConfigHelper.getKeyboardKeyConfig()
    val customKeyStyle = com.kingzcheung.xime.settings.rememberKeyCustomStyleConfig()
    val customPalette = customKeyStyle.paletteFor(state.isDarkTheme)
    val keysCfgVersion by KeysConfigHelper.configVersion.collectAsState()
    LaunchedEffect(state.currentSchemaId, keysCfgVersion) {
        if (state.currentSchemaId.isNotEmpty()) {
            AppFonts.setActiveSchemaFonts(
                state.currentSchemaId,
                KeysConfigHelper.getSchemaFontBinding(state.currentSchemaId),
            )
        }
    }
    LaunchedEffect(customKeyStyle.isActive, customKeyStyle.typography) {
        val typo = customKeyStyle.activeTypography()
        AppFonts.setStudioFontOverride(
            keyFontFile = typo.resolvedKeyFont(),
            candidateFontFile = typo.resolvedCandidateFont(),
            commentFontFile = typo.resolvedCommentFont(),
            keyLabelFontFile = typo.resolvedKeyLabelFont(),
        )
    }
    val basePalette = com.kingzcheung.xime.ui.theme.resolveKeyboardPalette(state.themeId, state.isDarkTheme)
    val keyboardBgColor = customPalette.keyboardBgArgb?.let(::Color) ?: basePalette.background
    val keyBgColor = customPalette.keyBgArgb?.let(::Color) ?: basePalette.key
    val keyTextColor = customPalette.keyTextArgb?.let(::Color) ?: basePalette.text
    val accentColor = customPalette.accentArgb?.let(::Color) ?: basePalette.accent
    val themeScheme = KeyboardThemes.getRenderingScheme(state.themeId)
    val themeSpecialKeyColor = KeyboardThemes.getSpecialKeyColor(state.themeId, state.isDarkTheme)
    // 悬浮拖动条颜色：键盘背景（渐变取各色平均，纯色取本色）与按键文字色各半，始终不透明。
    val floatingDragIndicatorColor = remember(themeScheme, state.isDarkTheme, keyboardBgColor, keyTextColor) {
        val bg = themeScheme.keyboardBackground
        val hexes = if (bg != null && bg.type == "gradient") (if (state.isDarkTheme) bg.colorsDark ?: bg.colors else bg.colors) else null
        val base = if (!hexes.isNullOrEmpty()) {
            val colors = hexes.map { Color(0xFF000000 or it) }
            Color(colors.map { it.red }.average().toFloat(), colors.map { it.green }.average().toFloat(),
                colors.map { it.blue }.average().toFloat())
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
    val neutralInputBgColor = customPalette.inputBoxBgArgb?.let(::Color) ?: neutralUiPalette.key
    val neutralInputTextColor = customPalette.inputBoxTextArgb?.let(::Color) ?: neutralUiPalette.text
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
    val dividerColor = if (state.isDarkTheme) androidx.compose.ui.graphics.Color(0xFF3C4043) else androidx.compose.ui.graphics.Color(0xFFDADCE0)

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
    val inputPreferences = remember(storedInputPreferences, splitFitsScreen, state.isVoiceMode, internalInputActive) {
        var prefs = if (storedInputPreferences.splitKeyboardEnabled && !splitFitsScreen)
            storedInputPreferences.copy(splitKeyboardEnabled = false) else storedInputPreferences
        // 语音听写或内部输入框（编辑剪贴板/常用语、剪贴板搜索、工具面板）期间不往宿主输入框写组合编码，
        // 统一复用候选栏编码区显示拼音；内部表单紧贴候选栏上方时，若原样式为浮出气泡则降为候选上方小行防遮挡。
        if ((state.isVoiceMode || internalInputActive) &&
            prefs.inputTextLocation == SettingsPreferences.INPUT_TEXT_INPUT_BOX) {
            prefs = prefs.copy(inputTextLocation = SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR)
        }
        if (internalInputActive && prefs.preeditStyle == SettingsPreferences.PREEDIT_STYLE_BUBBLE) {
            prefs = prefs.copy(preeditStyle = SettingsPreferences.PREEDIT_STYLE_LINE)
        }
        prefs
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
    val splitRoundedTop = rememberRoundedKeyboardTop()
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
    // 背景单独一段：悬浮时在卡片里往下画到拖动条底（bleedBottomOut/In），整张卡片一张图。
    val studioSkinImages = customKeyStyle.activeSkinImages()
    val studioBgFile = studioSkinImages.keyboardBgFileFor(state.isDarkTheme)
    val studioBgImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(studioBgFile)
    val studioBgVeil = studioSkinImages.keyboardBgVeilFor(state.isDarkTheme)
    // 若用户在视觉定制调色板显式设定了键盘背景透明度，开启毛玻璃时尊重该透明度（只叠加窗口模糊，不强行改回默认底色不透明度）。
    val effectiveBgFrosted = if (customPalette.keyboardBgArgb != null && inputPreferences.frostedGlass.enabled && keyboardBgColor.alpha < 0.99f) {
        inputPreferences.frostedGlass.copy(backgroundOpacity = keyboardBgColor.alpha, lightPanelCustom = true)
    } else inputPreferences.frostedGlass
    val contentPaint = if (state.handwritingExpanded) null else Modifier
        .keyboardBackground(themeScheme.keyboardBackground, state.isDarkTheme, keyboardBgColor,
            frostedGlass = effectiveBgFrosted, imageSlot = backgroundImageSlot)
        .then(if (studioBgImage != null) {
            Modifier.drawBehind {
                val srcW = studioBgImage.width.toFloat().coerceAtLeast(1f)
                val srcH = studioBgImage.height.toFloat().coerceAtLeast(1f)
                val fillScale = maxOf(size.width / srcW, size.height / srcH)
                val drawW = (srcW * fillScale).toInt().coerceAtLeast(1)
                val drawH = (srcH * fillScale).toInt().coerceAtLeast(1)
                val dx = ((size.width - drawW) / 2f).toInt()
                val dy = ((size.height - drawH) / 2f).toInt()
                drawImage(
                    image = studioBgImage,
                    dstOffset = androidx.compose.ui.unit.IntOffset(dx, dy),
                    dstSize = androidx.compose.ui.unit.IntSize(drawW, drawH),
                )
                if (studioBgVeil > 0.001f) {
                    val veilBase = if (state.isDarkTheme) Color.Black else Color.White
                    drawRect(color = veilBase.copy(alpha = studioBgVeil))
                }
            }
        } else Modifier)
        .then(if (customPalette.keyboardBgArgb != null && (!inputPreferences.frostedGlass.enabled || studioBgImage != null)) {
            Modifier.background(keyboardBgColor)
        } else Modifier)
        .then(if (bottomBarBgColor != null && state.keyboardBottomPaddingDp > 0 && !state.isFloatingMode) {
            Modifier.drawBehind {
                val stripH = (state.keyboardBottomPaddingDp * density).coerceAtMost(size.height)
                if (stripH > 0f) {
                    drawRect(
                        color = bottomBarBgColor,
                        topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - stripH),
                        size = androidx.compose.ui.geometry.Size(size.width, stripH),
                    )
                }
            }
        } else Modifier)
        .splitGapCutout(splitKeyboardGap)
    val panelMaterial = Modifier.inheritKeyboardBackground(!state.handwritingExpanded)
    // 面板透出键盘本身的背景时（玻璃，或图片、渐变主题），面板下面的按键要挖掉；见 panelSeesKeyboardBackground。
    val panelsSeeKeyboardBackground = panelSeesKeyboardBackground(inputPreferences.frostedGlass.enabled,
        themeScheme.keyboardBackground)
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
    var voiceContinuous by remember(hintPrefs) {
        mutableStateOf(SettingsPreferences.isSttPillResume(keyboardContext))
    }
    DisposableEffect(hintPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == SettingsPreferences.KEY_STT_PILL_RESUME) {
                voiceContinuous = SettingsPreferences.isSttPillResume(keyboardContext)
            }
        }
        hintPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { hintPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var saveHintShownTotal by remember(hintPrefs) {
        mutableIntStateOf(hintPrefs.getInt("inline_quick_action_save_hint_count", 0))
    }
    var saveHintShownInMenu by remember(state.inputSessionId, menuOverlayOpen) { mutableStateOf(false) }
    var showInlineSaveHint by remember(state.inputSessionId) { mutableStateOf(false) }
    LaunchedEffect(showInlineSaveHint) {
        if (showInlineSaveHint) {
            kotlinx.coroutines.delay(1000L)
            showInlineSaveHint = false
        }
    }
    LaunchedEffect(inlineEditor.active) {
        if (!inlineEditor.active) showInlineSaveHint = false
    }
    var showInlineEditHint by remember(state.inputSessionId) { mutableStateOf(false) }
    LaunchedEffect(menuOverlayOpen) {
        showInlineEditHint = menuOverlayOpen && !inlineEditor.active && saveHintShownTotal < 5
        if (showInlineEditHint) {
            kotlinx.coroutines.delay(1000L)
            showInlineEditHint = false
        }
    }
    var systemImePickerAnchor by remember(state.inputSessionId) { mutableStateOf<Rect?>(null) }
    var toolbarClipboardAnchor by remember { mutableStateOf(Rect.Zero) }
    var bottomLiftLeftBounds by remember { mutableStateOf(Rect.Zero) }
    var bottomLiftRightBounds by remember { mutableStateOf(Rect.Zero) }
    var overlayRootCoordinates by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    var showToolbarClipboardHint by remember { mutableStateOf(false) }
    var bottomLiftLeftHint by remember { mutableStateOf<String?>(null) }
    var bottomLiftRightHint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(page) {
        systemImePickerAnchor = null
        if ((page as? KeyboardPage.Overlay)?.route != OverlayRoute.Menu && inlineEditor.active) inlineEditor.cancel()
    }
    val rememberedMainAscii by viewModel.asciiStateMachine.mainAsciiModeFlow.collectAsStateWithLifecycle()
    val punctuationFull = !state.isAsciiMode && !state.inputProfile.language.typesLettersDirectly && (state.schemaSwitches.firstOrNull { it.name == "full_shape" }?.currentIndex?.let { it == 1 }
        ?: SettingsPreferences.punctuationFullWidth(androidx.compose.ui.platform.LocalContext.current, true))
    // 打开了「跟随全角半角」的字母键角标按它换写法（KeysConfigHelper.getKeyGesture）；在画键之前更新。
    com.kingzcheung.xime.settings.KeysConfigHelper.cornerFullWidth = punctuationFull
    // 按住空格说话滑到右上角锁定：空格和键区右上角浮出的锁按钮共用这一份状态（SpaceVoiceLock）。
    val spaceVoiceLock = remember { SpaceVoiceLockState() }
    var measuredCardHeightPx by remember { mutableFloatStateOf(0f) }
    val fallbackCardHeightPx = with(LocalDensity.current) { state.keyboardHeightDp.dp.toPx() }
    CompositionLocalProvider(
        com.kingzcheung.xime.ui.theme.LocalKeyboardPalette provides palette,
        LocalDockedPreeditSkin provides DockedPreeditSkin(
            themeBackground = themeScheme.keyboardBackground,
            keyboardBgColor = keyboardBgColor,
            candidateBarBgColor = candidateBarBgColor,
            studioBgFile = studioBgFile,
            studioBgVeil = studioBgVeil,
            isDark = state.isDarkTheme,
            frostedGlass = effectiveBgFrosted,
            customKeyboardBg = customPalette.keyboardBgArgb != null,
            keyboardHeightPx = if (measuredCardHeightPx > 0f) measuredCardHeightPx else fallbackCardHeightPx,
        ),
        androidx.compose.foundation.LocalIndication provides NoKeyboardIndication,
        LocalVoiceContinuous provides (state.spaceVoiceContinuousOverride ?: voiceContinuous),
        LocalToolbarDarkMode provides state.darkMode,
        LocalInlineQuickActionEditor provides inlineEditor,
        LocalSystemImePickerOpener provides { anchor -> systemImePickerAnchor = anchor },
        LocalToolbarClipboardLongPressAnchor provides { anchor ->
            if (toolbarClipboardAnchor != anchor) toolbarClipboardAnchor = anchor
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
            com.kingzcheung.xime.ui.theme.MaterialPalette(keyboardBgColor, accentColor),
        LocalKeyboardExplicitWidth provides (state.keyboardWidthDp > 0 || (!state.isFloatingMode && (state.fixedWidthDp > 0 || resizeActive))),
        LocalModeSlotWeight provides if (
            page.textMainType() != MainType.HANDWRITING &&
            (textLayout is KeyboardLayoutState.Chinese || textLayout is KeyboardLayoutState.English) &&
            (state.isAsciiMode || state.inputProfile.layout.kind != com.kingzcheung.xime.settings.LayoutKind.KANA_KEYPAD) &&
            !(inputPreferences.splitKeyboardEnabled && supportsSplitKeyboard(state.currentSchemaId, state.isAsciiMode))
        ) 0.5f else 0.8f,
        LocalKeyCornerRadius provides customKeyStyle.resolveCornerRadius(null, kbKey.cornerRadius.dp),
        com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig provides customKeyStyle,
        com.kingzcheung.xime.settings.LocalKeyCustomStyleDark provides state.isDarkTheme,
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
            japanese = false,
            chinese = !state.isAsciiMode && state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE),
        LocalKeyboardInputPreferences provides inputPreferences,
        LocalDeleteDrag provides callbacks.startDeleteDrag.takeUnless {
            page.textMainType() == MainType.HANDWRITING || !inputPreferences.swipeDistanceDelete },
        LocalEnterKeyColors provides KeyboardKeyColors(enterKeyBgColor, specialKeyTextColor),
        LocalFunctionKeyColors provides KeyboardKeyColors(specialKeyBgColor, specialKeyTextColor),
        LocalKeyboardInputActions provides KeyboardInputActions(
            englishLetters = state.isAsciiMode,
            onLetterSwipeAction = { action ->
                when {
                    action.startsWith("text:") -> callbacks.onCommitText?.invoke(action.removePrefix("text:"))
                    action == "clipboard" -> viewModel.showOverlay(OverlayRoute.Clipboard(0))
                    action == "hide_keyboard" -> {
                        callbacks.onHideKeyboard?.invoke()
                        viewModel.resetKeyboard(state.isAsciiMode, state.currentSchemaId)
                    }
                    action == "expand_candidates" -> {
                        val cs = candidateState.value
                        if (candidatePageExpanded) {
                            viewModel.setCandidatePageExpanded(false)
                        } else if (cs.candidates.isNotEmpty() || cs.associationCandidates.isNotEmpty()) {
                            viewModel.setCandidatePageExpanded(true)
                            if (cs.candidates.isNotEmpty()) callbacks.onRequestExpandedCandidates?.invoke()
                        }
                    }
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
        // 只在进入调节、切模式或视口变化时创建事务。主题/透明度/偏好监听不能重置它。
        val sessionKey = listOf(resizeActive, state.isFloatingMode, maxWidth, maxHeight, fixedBottomInsetDp,
            state.keyboardBottomPaddingDp)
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
        val bottomLiftIconColor = keyTextColor.copy(alpha = 0.78f)
        val bottomLiftActionsEnabled = !resizeActive && !previewLetterLayout
        val bottomLiftClearHandwriting = remember { arrayOfNulls<() -> Unit>(1) }
        val dispatchBottomLiftLanguageSwitch: (() -> Unit) -> Unit = { beforeSwitch ->
            val down = callbacks.onKeyPressDown
            if (down != null) down("ime_switch") else onHapticFeedback?.invoke()
            beforeSwitch()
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
        val bottomLiftOpenClipboard: () -> Unit = {
            onHapticFeedback?.invoke()
            viewModel.toggleOverlay(OverlayRoute.Clipboard(0))
        }
        val bottomLiftOpenFavorites: () -> Unit = {
            onHapticFeedback?.invoke()
            val current = (page as? KeyboardPage.Overlay)?.route
            if (current is OverlayRoute.Clipboard && current.favorites) viewModel.leaveClipboard()
            else viewModel.showOverlay(OverlayRoute.Clipboard(tab = 0, favorites = true))
        }
        // 工具栏剪贴板图标可长按进入常用语时，全局仅提醒一次，显示 3 秒。
        LaunchedEffect(page is KeyboardPage.Main, toolbarClipboardAnchor != Rect.Zero, inlineEditor.active, resizeActive) {
            val eligible = page is KeyboardPage.Main && !inlineEditor.active && !resizeActive &&
                toolbarClipboardAnchor != Rect.Zero
            if (!eligible) {
                showToolbarClipboardHint = false
                return@LaunchedEffect
            }
            if (hintPrefs.getBoolean("hint_toolbar_clipboard_long_press_shown", false)) return@LaunchedEffect
            hintPrefs.edit().putBoolean("hint_toolbar_clipboard_long_press_shown", true).apply()
            showToolbarClipboardHint = true
            try {
                kotlinx.coroutines.delay(3000L)
            } finally {
                showToolbarClipboardHint = false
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
            bottomLiftLeftBounds != Rect.Zero,
            bottomLiftRightBounds != Rect.Zero,
            resizeActive,
            state.isFloatingMode,
            state.inputSessionId,
        ) {
            val onMainKeyboard = page is KeyboardPage.Main && !resizeActive && !state.isFloatingMode
            val buttonsVisible = inputPreferences.bottomLiftActions &&
                renderedBottomPaddingDp >= BOTTOM_LIFT_ACTION_BUTTON_MIN_HEIGHT_DP &&
                bottomLiftLeftBounds != Rect.Zero && bottomLiftRightBounds != Rect.Zero
            if (!onMainKeyboard || !buttonsVisible) {
                bottomLiftLeftHint = null
                bottomLiftRightHint = null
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
                bottomLiftLeftHint = leftText
                bottomLiftRightHint = rightText
                try {
                    kotlinx.coroutines.delay(3000L)
                } finally {
                    bottomLiftLeftHint = null
                    bottomLiftRightHint = null
                }
            }
        }
        val bottomLiftOpenSchemaList: (Rect) -> Unit = { anchorBounds ->
            onHapticFeedback?.invoke()
            if (inputPreferences.languageKeyImePicker) {
                if (anchorBounds != Rect.Zero) {
                    systemImePickerAnchor = anchorBounds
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
        val bottomLiftToggleVoice: () -> Unit = {
            onHapticFeedback?.invoke()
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
        val bottomLiftToggleContinuousVoice: () -> Unit = {
            onHapticFeedback?.invoke()
            val next = !voiceContinuous
            SettingsPreferences.setSttPillResume(keyboardContext, next)
            voiceContinuous = next
            if (!state.isVoiceMode) {
                if (PermissionHelper.hasRecordAudioPermission(keyboardContext)) {
                    if (viewModel.keyboardState.value is KeyboardLayoutState.T9Pinyin) callbacks.onT9SwitchAway?.invoke()
                    else callbacks.onCommitCandidateBeforeModeChange?.invoke()
                    callbacks.onVoiceStickyToggle?.invoke()
                } else {
                    android.widget.Toast.makeText(keyboardContext, "需要麦克风权限才能使用语音输入", android.widget.Toast.LENGTH_SHORT).show()
                    PermissionHelper.requestRecordAudioPermission(keyboardContext)
                }
            }
        }
        val bottomLiftHideKeyboard: () -> Unit = {
            onHapticFeedback?.invoke()
            callbacks.onHideKeyboard?.invoke()
        }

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
        backgroundColor = keyboardBgColor,
        dragIndicatorColor = floatingDragIndicatorColor,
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
                (configuration.smallestScreenWidthDp >= 600 || cardWidthDp < configuration.screenWidthDp - 1)
        }?.let { change -> { change(true) } },
        rotationDegrees = state.floatingRotation,
        previewRotationState = if (resizeActive && state.isFloatingMode) resizeRotation else null,
        previewRectState = if (resizeActive && resizeViewportReady) resizePreviewRect else null,
        livePreviewRectState = if (resizeActive && state.isFloatingMode) liveResizePreviewRect else null,
        externalDragging = resizeActive && state.isFloatingMode && resizeDraggingState.value,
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
        val barScaleFrozen = LocalClipboardPanelExpansion.current != null || state.clipboardSearchVisible
        val candidateBarScaleState = remember(state.isFloatingMode, state.keyboardWidthDp, state.keyboardHeightDp, resizeActive) {
            mutableFloatStateOf(candidateBarScale(
                (if (state.isFloatingMode) cardWidthDp else state.keyboardWidthDp.takeIf { it > 0 }
                    ?: state.fixedWidthDp.takeIf { it > 0 } ?: screenW).toFloat(),
                state.keyboardHeightDp.toFloat()))
        }
        // 候选栏上面那一截的高度（翻译栏、工具面板、剪贴板搜索、拼音编辑条）；菜单等面板据此让开工具栏，见 belowCandidateBar。
        val aboveCandidateBarPx = remember { mutableIntStateOf(0) }
        val zeroAboveCandidateBarPx = remember { mutableIntStateOf(0) }
        val hasPanelAboveCandidateBar = (state.showQuickSendForm && state.quickSendEditingEnglishWord == null) ||
            (state.toolPanelVisible && state.toolPanelDisplay != "PASSIVE") ||
            state.clipboardSearchVisible
        val candidateStrokeInk = remember { androidx.compose.runtime.mutableStateListOf<com.kingzcheung.xime.handwriting.StrokePoint>() }
        var candidateStrokeRoot by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        val candidateStrokeInkColor = com.kingzcheung.xime.handwriting.rememberHandwritingInk(keyboardBgColor)
        fun updateCandidateStrokeInk(point: androidx.compose.ui.geometry.Offset?) {
            if (point == null) candidateStrokeInk.clear()
            else (point - candidateStrokeRoot).let { candidateStrokeInk.add(com.kingzcheung.xime.handwriting.StrokePoint(it.x, it.y)) }
        }
        val backgroundBleed = LocalFloatingBackgroundBleed.current?.takeIf { state.isFloatingMode }
        val bleedPx = if (contentPaint != null) backgroundBleed?.px ?: 0 else 0
        SideEffect { backgroundBleed?.consumed = contentPaint != null }
        Box(modifier = Modifier.fillMaxSize().then(contentModifier)
            .then(if (contentPaint == null) Modifier else Modifier.bleedBottomOut(bleedPx).then(contentPaint).bleedBottomIn(bleedPx))
            .inlineQuickActionGestures(inlineEditor)
            .onGloballyPositioned {
                overlayRootCoordinates = it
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
            snapshotFlow { candidateState.value.engineRevision to candidateState.value.inputText }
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
            strokeWindow = true
            strokeRevision++
        }
        LaunchedEffect(strokeRevision, strokeDrawing) {
            if (strokeWindow && !strokeDrawing) { kotlinx.coroutines.delay(1000); strokeWindow = false }
        }
        var wasCandidateExpanded by remember { mutableStateOf(candidatePageExpanded) }
        LaunchedEffect(candidatePageExpanded) {
            if (wasCandidateExpanded && !candidatePageExpanded) { strokeCode = ""; strokeWindow = false }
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
        var sentenceWord by remember { mutableStateOf("") }
        var sentenceWordCode by remember { mutableStateOf("") }
        var sentenceConfirmed by remember { mutableStateOf(emptyList<com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate>()) }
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
                    sentenceOptions = result.options
                    if (code != owner.originalCode || selected.isNotEmpty()) {
                        val preferred = result.words.firstOrNull { it.code == code } ?: result.words.firstOrNull()
                        sentenceWord = preferred?.text.orEmpty()
                        sentenceWordCode = preferred?.code.orEmpty()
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
            sentenceCodeGlideFlags = emptyList()
            sentenceConfirmedGlideFlags = emptyList()
            sentenceCodeGlideSpans = emptyList()
            sentenceConfirmedGlideSpans = emptyList()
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
            val remaining = sentenceCode.drop(candidate.code.length).trimStart('\'')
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
                sentenceSelected = remainingSentenceSyllables(sentenceSelected, consumed)
                sentenceChoicesCode = remaining
                sentenceConfirmed = segments
                sentenceConfirmedGlideFlags = sentenceConfirmedGlideFlags + listOf(takenFlags)
                sentenceCodeGlideFlags = remFlags
                sentenceConfirmedGlideSpans = sentenceConfirmedGlideSpans + listOf(takenSpans)
                sentenceCodeGlideSpans = remSpans
                sentenceJustSelected = true
                sentenceCode = remaining
                sentenceWord = if (previousWord.startsWith(candidate.text)) previousWord.drop(candidate.text.length) else originalSuffix
                sentenceWordCode = ""
                sentenceReplaceOnType = false
                previewSentenceCode(owner)
                refreshSentenceWords(owner)
            }
        }
        fun applySentenceEdit(commit: Boolean) {
            if (sentenceApplying) return
            if (sentenceCode.isEmpty()) {
                finishSentenceEdit(commit, sentenceConfirmed)
            } else if (sentenceWord.isNotEmpty() && sentenceWordCode.isNotEmpty()) {
                selectSentenceCandidate(
                    sentenceWords.firstOrNull { it.text == sentenceWord && it.code == sentenceWordCode &&
                        sentenceWordsCode == sentenceCode && sentenceWordsSelection == sentenceSelected }
                        ?: com.kingzcheung.xime.rime.RimeEngine.SentenceEditCandidate(sentenceWord, sentenceWordCode), commit)
            }
        }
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
            preeditFrame = null
            preeditOpening = false
            pendingPreeditMoves.clear()
            preeditRequest++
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
            callbacks.onSentenceGlideCode = if (sentenceEdit != null) ({ glidedCode ->
                val owner = sentenceEdit
                val clean = glidedCode.lowercase().filter { it in 'a'..'z' || it == '\'' }
                if (owner == null || sentenceApplying || clean.isEmpty()) false
                else {
                    val base = if (sentenceReplaceOnType) "" else sentenceCode
                    val baseFlags = if (sentenceReplaceOnType) emptyList() else sentenceCodeGlideFlags
                    val baseSpans = if (sentenceReplaceOnType) emptyList() else sentenceCodeGlideSpans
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
                    sentenceJustSelected = false
                    sentenceReplaceOnType = false
                    sentenceWordCode = ""
                    previewSentenceCode(owner)
                    refreshSentenceWords(owner)
                    true
                }
            }) else null
            callbacks.onPreeditKeyInput = if (sentenceEdit != null) ({ key ->
                val owner = sentenceEdit
                val typed = sentenceEditKey(key,
                    state.inputProfile.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14 && !state.isAsciiMode)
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
                            sentenceCodeGlideFlags = emptyList()
                            sentenceConfirmedGlideFlags = emptyList()
                            sentenceCodeGlideSpans = emptyList()
                            sentenceConfirmedGlideSpans = emptyList()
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
                            val prefixLength = previous.code.length
                            sentenceSelected = previous.selected + sentenceSelected.map {
                                it.copy(start = it.start + prefixLength, end = it.end + prefixLength)
                            }
                            val prevFlags = sentenceConfirmedGlideFlags.lastOrNull() ?: List(previous.code.length) { false }
                            val prevSpans = sentenceConfirmedGlideSpans.lastOrNull().orEmpty()
                            sentenceCode = previous.code + sentenceCode
                            sentenceChoicesCode = sentenceCode
                            sentenceConfirmed = sentenceConfirmed.dropLast(1)
                            sentenceConfirmedGlideFlags = sentenceConfirmedGlideFlags.dropLast(1)
                            sentenceCodeGlideFlags = prevFlags + sentenceCodeGlideFlags
                            sentenceConfirmedGlideSpans = sentenceConfirmedGlideSpans.dropLast(1)
                            sentenceCodeGlideSpans = prevSpans + sentenceCodeGlideSpans.map {
                                SentenceGlideSpan(it.removeStart + prefixLength, it.end + prefixLength)
                            }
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
                                sentenceWord = ""
                            } else if (deleteGlideBySyllable && lastSpan != null && lastSpan.end == sentenceCode.length) {
                                val cut = lastSpan.removeStart.coerceIn(0, sentenceCode.length)
                                val next = sentenceCode.substring(0, cut).let { if (it.endsWith('\'')) it.dropLast(1) else it }
                                sentenceCode = next
                                sentenceCodeGlideFlags = sentenceCodeGlideFlags.take(next.length)
                                sentenceCodeGlideSpans = sentenceCodeGlideSpans.dropLast(1).filter { it.end <= next.length }
                                if (sentenceCode.isEmpty()) sentenceWord = ""
                            } else {
                                val next = sentenceCode.dropLast(1)
                                sentenceCode = if (next.endsWith('\'')) next.dropLast(1) else next
                                sentenceCodeGlideFlags = sentenceCodeGlideFlags.take(sentenceCode.length)
                                sentenceCodeGlideSpans = sentenceCodeGlideSpans.filter { it.end <= sentenceCode.length }
                                if (sentenceCode.isEmpty()) sentenceWord = ""
                            }
                        }
                        sentenceJustSelected = false
                        sentenceReplaceOnType = false
                        sentenceWordCode = ""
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
                        if (sentenceReplaceOnType) sentenceCodeGlideSpans = emptyList()
                        sentenceCode = (if (sentenceReplaceOnType) "" else sentenceCode) + typed
                        sentenceCodeGlideFlags = baseFlags + List(typed.length) { false }
                        sentenceJustSelected = false
                        sentenceReplaceOnType = false
                        sentenceWordCode = ""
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
        }
        DisposableEffect(callbacks) {
            onDispose {
                callbacks.onDismissPreeditEditor = null
                callbacks.onPreeditKeyInput = null
                callbacks.onSentenceGlideCode = null
                callbacks.onSentenceHorizontalDelete = null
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
        // 九键：菜单里的「滑行输入」开关「九键滑行」（用户 11-09：开了以后键盘上找不到地方关）。
        val nineGlideMenu = state.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.T9
        val traditionalSwitchApplies = !state.isAsciiMode && !state.isHandwritingMode &&
            state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE &&
            state.inputProfile.scheme in setOf(com.kingzcheung.xime.settings.InputScheme.PINYIN,
                com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN, com.kingzcheung.xime.settings.InputScheme.CANGJIE,
                com.kingzcheung.xime.settings.InputScheme.ZHUYIN)
        fun quickAction(id: String): ToolbarAction? {
            val item = resolveToolbarButtonItem(id, state.toolbarPluginButtons) ?: return null
            val widthSwitch = if (state.isAsciiMode) null else state.schemaSwitches.firstOrNull { it.name == "full_shape" }
            val onClick: () -> Unit = when (item) {
                is ToolbarButtonItem.Builtin -> when (item.button) {
                    ToolbarButton.EMOJI -> ({ viewModel.toggleOverlay(OverlayRoute.Emoji) })
                    ToolbarButton.CLIPBOARD -> ({ viewModel.toggleOverlay(OverlayRoute.Clipboard(0)) })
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
                    ToolbarButton.FLICK_DISC ->
                        if (item.button.appliesTo(state.inputProfile.layout.kind) &&
                            // 滑行开关：英文 26 键开关英文滑行，中文全拼、双拼 26 键开关中文滑行，九键开关九键滑行；
                            // 被「键盘滑动」占用时不出现。
                            (item.button != ToolbarButton.GLIDE ||
                                ((nineGlideMenu || state.isAsciiMode || chineseGlideMenu) && inputPreferences.cursorGesture != CursorGestureMode.KEYBOARD)))
                            ({ item.button.flipGesture(quickContext, inputPreferences, chineseGlideMenu, nineGlideMenu) }) else return null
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
                        callbacks.onKeyPress("language", false)
                    })
                    ToolbarButton.INCOGNITO -> ({
                        if (quickToggles.incognito) SettingsPreferences.setIncognito(quickContext, false)
                        else if (SettingsPreferences.shouldSkipIncognitoConfirm(quickContext)) SettingsPreferences.setIncognito(quickContext, true)
                        else incognitoConfirm = true
                    })
                    // 英文状态标点固定半角，入口不出现，避免“点了看不到变化，实际却改了状态”。
                    ToolbarButton.FULL_SHAPE -> widthSwitch?.let { sw -> { callbacks.onToggleSchemaSwitch?.invoke(sw) } } ?: return null
                    // 拼音、双拼、仓颉、注音共用一个简繁开关。
                    ToolbarButton.TRADITIONAL -> if (traditionalSwitchApplies) ({
                        inputPreferences.copy(traditionalOutput = !inputPreferences.traditionalOutput).save(quickContext)
                    }) else return null
                    ToolbarButton.VOICE -> ({
                        if (PermissionHelper.hasRecordAudioPermission(quickContext)) {
                            if (!state.isVoiceMode) {
                                if (keyboardState is KeyboardLayoutState.T9Pinyin) callbacks.onT9SwitchAway?.invoke()
                                else callbacks.onCommitCandidateBeforeModeChange?.invoke()
                            }
                            callbacks.onVoiceStickyToggle?.invoke()
                        } else {
                            android.widget.Toast.makeText(quickContext, "需要麦克风权限才能使用语音输入", android.widget.Toast.LENGTH_SHORT).show()
                            PermissionHelper.requestRecordAudioPermission(quickContext)
                        }
                    })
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
            val settingsEntry = com.kingzcheung.xime.ui.settings.menuSettingsEntry(item)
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
                ToolbarButton.CLIPBOARD -> bottomLiftOpenFavorites
                ToolbarButton.DARK_MODE -> ({
                    toolbarFeedback()
                    SettingsPreferences.setDarkMode(quickContext, 2)
                    android.widget.Toast.makeText(quickContext, "深浅色：已恢复跟随系统", android.widget.Toast.LENGTH_SHORT).show()
                })
                ToolbarButton.LANGUAGE -> ({
                    toolbarFeedback()
                    viewModel.showOverlay(OverlayRoute.SchemaList)
                })
                ToolbarButton.VOICE -> ({
                    toolbarFeedback()
                    val next = !voiceContinuous
                    SettingsPreferences.setSttPillResume(quickContext, next)
                    voiceContinuous = next
                    if (!state.isVoiceMode) {
                        if (PermissionHelper.hasRecordAudioPermission(quickContext)) {
                            if (keyboardState is KeyboardLayoutState.T9Pinyin) callbacks.onT9SwitchAway?.invoke()
                            else callbacks.onCommitCandidateBeforeModeChange?.invoke()
                            callbacks.onVoiceStickyToggle?.invoke()
                        } else {
                            android.widget.Toast.makeText(quickContext, "需要麦克风权限才能使用语音输入", android.widget.Toast.LENGTH_SHORT).show()
                            PermissionHelper.requestRecordAudioPermission(quickContext)
                        }
                    }
                })
                else -> null
            }
            return ToolbarAction(item, onLongClick = openSettings, pressMenu = pressMenu, onToolbarLongClick = toolbarLongClick, active = if (item is ToolbarButtonItem.Plugin)
                item.action == "open_panel" && toolPanelOpenFor(state.toolPanelVisible, state.toolPanelPluginId, item.pluginId)
                else item is ToolbarButtonItem.Builtin && when (item.button) {
                ToolbarButton.EDIT -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Edit
                ToolbarButton.SKIN -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.SkinPicker
                ToolbarButton.EMOJI -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Emoji
                ToolbarButton.CLIPBOARD -> (page as? KeyboardPage.Overlay)?.route is OverlayRoute.Clipboard
                ToolbarButton.SYMBOL -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.Symbol
                ToolbarButton.SCHEMA -> (page as? KeyboardPage.Overlay)?.route == OverlayRoute.SchemaList
                // 表情、剪贴板等面板盖住手写板时只亮面板那个按钮（#185）
                ToolbarButton.HANDWRITING_LOOKUP -> handwritingToolbarActive(page,
                    state.isHandwritingMode || viewModel.hasTemporaryHandwriting)
                ToolbarButton.RADICAL_LOOKUP -> state.isRadicalLookupMode
                ToolbarButton.VOICE -> state.voiceSticky
                ToolbarButton.SOUND -> quickToggles.sound || quickToggles.vibration
                ToolbarButton.FLOATING -> state.isFloatingMode
                ToolbarButton.GLASS -> inputPreferences.frostedGlass.enabled
                ToolbarButton.DARK_MODE -> state.isDarkTheme
                ToolbarButton.INCOGNITO -> quickToggles.incognito
                in ToolbarButton.LAYOUT_GESTURES -> item.button.gestureOn(inputPreferences, chineseGlideMenu, nineGlideMenu)
                ToolbarButton.FULL_SHAPE -> widthSwitch?.let { it.states.getOrNull(it.currentIndex) == "全角" } == true
                ToolbarButton.TRADITIONAL -> inputPreferences.traditionalOutput
                else -> false
            }) {
                toolbarFeedback()
                onClick()
            }
        }
        // 无痕只在它自己的位置（工具栏或菜单）显示开启状态，不额外插入图标。
        val toolbarQuickActions = (if (inlineEditor.active) inlineEditor.toolbar else state.toolbarButtons).mapNotNull(::quickAction)
        val menuQuickActions = (if (inlineEditor.active) inlineEditor.menu else state.menuButtons).mapNotNull(::quickAction)
        val unusedQuickActions = if (inlineEditor.active) inlineEditor.unused.mapNotNull(::quickAction) else emptyList()
        val startInlineEditing: (() -> Unit)? = callbacks.onUpdateQuickActions?.let { {
            toolbarFeedback()
            if (menuOverlayOpen && !saveHintShownInMenu && saveHintShownTotal < 5) {
                saveHintShownInMenu = true
                val nextCount = saveHintShownTotal + 1
                saveHintShownTotal = nextCount
                hintPrefs.edit().putInt("inline_quick_action_save_hint_count", nextCount).apply()
                showInlineSaveHint = true
            }
            inlineEditor.start(QuickActionLayout(state.toolbarButtons, state.menuButtons),
                toolbarQuickActions.map { it.item.id }, menuQuickActions.map { it.item.id },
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
            val handwritingPending = remember(state.inputSessionId, state.inputProfile.language) { HandwritingCandidateQueue() }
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
                val favoriteStore = remember(formContext) { com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.getInstance(formContext) }
                val pendingFavorite = remember(state.quickSendEditingItemId, state.quickSendEditingItemText, state.quickSendEditingItemCode) {
                    favoriteStore.peekPendingForm()
                }
                val formTitle = remember(state.quickSendEditingItemId, pendingFavorite) {
                    when {
                        pendingFavorite is com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.PendingForm.Add -> "新增常用语"
                        pendingFavorite is com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.PendingForm.EditText -> "编辑常用语"
                        state.quickSendEditingItemId != null -> "编辑剪贴板"
                        else -> "新增固定"
                    }
                }
                QuickSendFormArea(
                    title = formTitle,
                    backgroundColor = Color.Transparent,
                    textColor = neutralInputTextColor,
                    accentColor = candidateAccentColor,
                    isFocused = state.quickSendFormFocused,
                    initialText = state.quickSendEditingItemText,
                    initialCode = state.quickSendEditingItemCode,
                    cardBgColor = neutralInputBgColor,
                    editingItemId = state.quickSendEditingItemId,
                    onClose = { text: String, code: String ->
                        android.util.Log.d("QuickSendForm", "onClose: textLen=${text.length}, editingId=${state.quickSendEditingItemId}, showForm=${state.showQuickSendForm}")
                        val favForm = favoriteStore.consumePendingForm()
                        val result = when (favForm) {
                            is com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.PendingForm.Add -> submitClipboardDraft(
                                text, code, editingItemId = null,
                                add = { newText, newCode -> favoriteStore.addText(newText, newCode) },
                                update = { _, _, _ -> false },
                            )
                            is com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.PendingForm.EditText -> submitClipboardDraft(
                                text, code, editingItemId = favForm.id,
                                add = { _, _ -> },
                                update = { id, newText, newCode -> favoriteStore.updateText(id, newText, newCode) },
                            )
                            null -> submitClipboardDraft(
                                text, code, state.quickSendEditingItemId,
                                add = { newText, newCode -> viewModel.addPinnedText(newText, newCode, null) },
                                update = viewModel::updateClipboardItem,
                            )
                        }
                        if (result == ClipboardDraftSaveResult.ACCEPTED) {
                            if (favForm is com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.PendingForm.Add && !favForm.returnToFavorites) {
                                android.widget.Toast.makeText(formContext, "已添加到常用语", android.widget.Toast.LENGTH_SHORT).show()
                            }
                            callbacks.onHideQuickSendForm?.invoke()
                        } else {
                            // 验证未通过时恢复表单目标，避免二次提交误写入普通剪贴板。
                            when (favForm) {
                                is com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.PendingForm.Add -> favoriteStore.beginAdd(favForm.returnToFavorites)
                                is com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.PendingForm.EditText -> favoriteStore.beginEditText(favForm.id, favForm.returnToFavorites)
                                null -> Unit
                            }
                            QuickSendFormEditTextHolder.editText?.apply {
                                error = result.errorMessage
                                requestFocus()
                            }
                        }
                    },
                    onCancel = { favoriteStore.clearPendingForm(); callbacks.onHideQuickSendForm?.invoke() },
                    onFocusChange = { focused: Boolean ->
                        callbacks.onQuickSendFormFocusChange?.invoke(focused)
                    },
                    onCodeFocusChange = { focused: Boolean ->
                        callbacks.onQuickSendCodeFocusChange?.invoke(focused)
                    },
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
                    textColor = neutralInputTextColor,
                    accentColor = candidateAccentColor,
                    cardBgColor = neutralInputBgColor,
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
                ToolPanel(
                    title = state.toolPanelTitle,
                    isFocused = state.toolPanelInputFocused,
                    isLoading = state.toolPanelLoading,
                    initialText = state.toolPanelPrefillText,
                    backgroundColor = Color.Transparent,
                    textColor = neutralInputTextColor,
                    accentColor = candidateAccentColor,
                    cardBgColor = neutralInputBgColor,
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
                ToolPanel(
                    title = if (isFavoriteSearch) "搜索常用语" else "搜索剪贴板",
                    isFocused = true,
                    backgroundColor = Color.Transparent,
                    textColor = neutralInputTextColor,
                    accentColor = candidateAccentColor,
                    cardBgColor = neutralInputBgColor,
                    onClose = { callbacks.onClipboardSearchClose?.invoke() },
                    onFocusChange = { focused -> callbacks.onToolPanelFocusChange?.invoke(focused) },
                    heightDp = clipboardSearchPanelHeight(state.clipboardSearchInline),
                    hint = "文字或拼音首字母",
                    statusText = "",
                    singleLine = true,
                    onTextChange = { clipboard.boardQuery.value = it },
                    inline = state.clipboardSearchInline,
                )
            }

            val editFrame = preeditFrame.takeIf { preeditEditorAllowed && preeditEditSession != null }
            val drawPreeditEditor: (@Composable () -> Unit)? = if (editFrame == null) null else ({
                PreeditEditorBar(editFrame, neutralInputBgColor, candidateTextColor, candidateAccentColor,
                    onClose = { closePreeditEditor() },
                    onCaret = { editPreedit(caret = it) },
                    onReplace = { editPreedit(text = it) },
                    preedit = candidateState.value.preeditText, inline = true)
            })
            val drawFloatingPreeditEditor: (@Composable (androidx.compose.ui.unit.Dp, Color, androidx.compose.ui.graphics.Shadow?) -> Unit)? =
                if (editFrame == null) null else ({ editorWidth, floatingColor, textShadow ->
                    PreeditEditorContent(editFrame, neutralInputBgColor, candidateTextColor, candidateAccentColor,
                        onClose = { closePreeditEditor() },
                        onCaret = { editPreedit(caret = it) },
                        onReplace = { editPreedit(text = it) },
                        preedit = candidateState.value.preeditText,
                        floatingColor = floatingColor,
                        textShadow = textShadow,
                        modifier = Modifier.width(editorWidth))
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
            val railExpanded = if (expandedDataMode) {
                if (singleCharFilter) {
                    cs.expandedCandidates.withIndex()
                        .mapNotNull { (i, c) -> if (c.text.isSingleCharacter() && (!strokeActive || strokeTable!!.matches(c.text, strokeCode))) i to c else null }
                } else {
                    cs.expandedCandidates.withIndex().filter { !strokeActive || strokeTable!!.matches(it.value.text, strokeCode) }.map { it.index to it.value }
                }
            } else {
                emptyList()
            }
            val barIndices = if (!expandedDataMode || cs.showsCalculator) {
                cs.candidates.indices.filter { !strokeActive || strokeTable!!.matches(cs.candidates[it], strokeCode) }
            } else emptyList()
            // 释义模式只换显示用注释；点选仍按索引回到原候选数据（九键靠其中的拼音定位）。
            val glossRevision = CandidateGlossary.revision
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
                cs.associationCandidates, cs.pendingEnglishText, cs.englishFirstCompletionPending, cs.isShowingRecentClipboard, cs.hasNextPage,
                cs.calculatorCandidates, handwritingCandidates, handwritingComments, showHandwritingCandidates,
                railExpanded, expandedDataMode, isHandwritingPage, cs.smsVerificationCode, cs.clipboardImage, cs.clipboardExtractedCount,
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
                        CandidateBarState.ChineseCandidates(
                            candidates = sentenceCandidates,
                            comments = emptyList(), inputText = sentenceCode, preeditText = sentenceCode,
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
                    CandidateBarState.Idle
                } else if (englishGlide != null) {
                    CandidateBarState.AssociationOnly(candidates = englishGlide.candidates, highlightIndex = 0)
                } else if (liveGlide != null) {
                    val texts = liveGlide.candidates.map { it.text }
                    val comments = liveGlide.candidates.map { it.comment }
                    val (shownTexts, shownComments) = when {
                        glossSwap -> CandidateGlossary.swapped(texts, comments)
                        glossChinese -> texts to CandidateGlossary.annotate(texts, comments)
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
                        glossChinese -> barTexts to CandidateGlossary.annotate(barTexts, barComments)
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
                        associationCandidates = if (cs.showsTypedEnglishWord) {
                            listOf(cs.pendingEnglishText) + cs.associationCandidates
                        } else {
                            visibleAssociations
                        },
                        isShowingRecentClipboard = cs.isShowingRecentClipboard,
                        hasNextPage = cs.hasNextPage,
                        isCalculatorActive = calculator,
                        smsVerificationCode = cs.smsVerificationCode,
                        clipboardImage = cs.clipboardImage,
                        clipboardExtractedCount = cs.clipboardExtractedCount,
                        highlightIndex = if (expandedDataMode || !cs.usesT9CandidateNavigation(state.inputProfile)) 0
                            else cs.highlightedCandidateIndex,
                        hardwareHighlightIndex = hardwareCandidateHighlight,
                        associationHighlightIndex = cs.focusedT9AssociationIndex
                            ?: if (cs.pendingEnglishText.isNotEmpty() || cs.glidedWord.isNotEmpty()) 0 else null,
                        expandAssociations = cs.pendingEnglishText.isEmpty(),
                    )
                }
            }

            val predictionPending = predictionTransition?.collectAsStateWithLifecycle()?.value == true
            var previousBar by remember(state.inputSessionId) { mutableStateOf<CandidateBarState?>(null) }
            SideEffect {
                if (candidateBarState is CandidateBarState.ChineseCandidates || candidateBarState is CandidateBarState.AssociationOnly) {
                    previousBar = candidateBarState
                } else if (candidateBarState is CandidateBarState.Idle && !predictionPending) {
                    previousBar = null
                }
            }
            val holdingBar = predictionPending && candidateBarState is CandidateBarState.Idle && previousBar != null
            val correctionVisible = rememberCorrectionMarksVisible()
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
            val correctionMarks = if (correctionVisible) allCorrectionMarks else emptyMap()
            // 「显示自造词角标」关着时不画小铅笔，候选宽度也按没角标算；学习照常。
            val learnedMarkVisible = rememberLearnedMarkVisible()
            androidx.compose.runtime.CompositionLocalProvider(
                LocalLearnedCandidates provides if (learnedMarkVisible) cs.learnedCandidates else emptySet(),
                LocalCorrectedCandidates provides correctionMarks,
                LocalPreeditLineCorrections provides allCorrectionMarks,
                LocalSentenceSelection provides sentenceDragOwnerState,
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
                    textColor = candidateTextColor,
                    accentColor = candidateAccentColor,
                    inputBgColor = neutralInputBgColor,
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
                modifier = Modifier.candidateStrokeGesture(candidatePageExpanded && !state.isAsciiMode &&
                    !showHandwritingCandidates && strokeTable != null, ::addCandidateStroke,
                        { strokeDrawing = it }, ::updateCandidateStrokeInk)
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
                    (state.voiceSticky || state.isHandwritingMode || viewModel.hasTemporaryHandwriting))
                    CandidateBarState.Idle else if (holdingBar) previousBar!! else candidateBarState,
                glidePreviewText = glideCandidatePreview.value,
                isGlidePreview = liveGlide != null || englishGlide != null,
                glideUnderlineRanges = if (sentenceEdit != null) sentenceFlagsToRanges(sentenceCodeGlideFlags, sentenceCode) else cs.glideUnderlineRanges,
                glideBaselinePreedit = if (liveGlide != null) cs.shownPreedit(state.inputProfile) else "",
                directEnglishInput = state.isAsciiMode || state.inputProfile.typesLettersDirectly,
                page = barPage,
                candidatePageExpanded = candidatePageExpanded,
                strokeFilterLabel = if (strokeActive) candidateStrokeLabel(strokeCode) else "",
                commentsAreGlosses = glossChinese && CandidateGlossary.isLoaded,
                showNumberLabels = hardwareKeyboardConnected && !state.isAsciiMode && cs.pendingEnglishText.isEmpty() &&
                    !showHandwritingCandidates && !expandedDataMode,
                isFloatingMode = state.isFloatingMode,
                isRadicalLookupMode = state.isRadicalLookupMode,
                isVoiceSticky = state.voiceSticky,
                voiceAmplitude = voiceAmplitudeState.value,
                voiceSpectrum = voiceSpectrumState.value,
                voiceRecognitionState = state.voiceRecognitionState,
                voicePluginName = state.voicePluginName,
                toolbarActions = toolbarQuickActions,
                visuals = CandidateBarVisuals(
                    backgroundColor = candidateBarBgColor,
                    textColor = candidateTextColor,
                    dividerColor = dividerColor,
                    accentColor = candidateAccentColor,
                    selectedTextColor = candidateSelectedTextColor,
                    isDarkTheme = state.isDarkTheme,
                    preeditBackgroundColor = neutralInputBgColor,
                ),
                callbacks = CandidateBarCallbacks(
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
                    onClipboardImageSelect = callbacks.onClipboardImageSelect,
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
                        val assocWord = if (!showHandwritingCandidates && cs.candidates.isEmpty()) {
                            if (cs.pendingEnglishText.isNotEmpty() && cs.englishReplaceSupported) {
                                (listOf(cs.pendingEnglishText) + cs.associationCandidates).getOrNull(index)
                            } else {
                                visibleAssociations.getOrNull(index)
                            }
                        } else null
                        if (showHandwritingCandidates) {
                            if (!handwritingWord.isNullOrEmpty()) deletePending = DeletePendingWord(handwritingWord,
                                "忘掉「$handwritingWord」从手写里学到的笔迹？内置的写法和训练样本照常能认。") {
                                com.kingzcheung.xime.handwriting.HandwritingTemplates.forget(handwritingContext, handwritingWord)
                            }
                        } else if (!word.isNullOrEmpty()) {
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
                            deletePending = DeletePendingWord(
                                assocWord,
                                "忘掉「$assocWord」的个人英文记忆？内置词库和细胞词库的词照常保留。",
                                onEdit = callbacks.onEditEnglishMemoryWord?.let { edit -> { edit(assocWord) } },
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
                            viewModel.closeOverlay()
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
                ),
                inlineSuggestions = if (barPage is KeyboardPage.Overlay) emptyList<Any>() else inlineSuggestions,
                showPreeditPreview = preeditEditSession == null,
                inlinePreeditEditor = drawPreeditEditor,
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
                val customRailSymbols = remember(configVersion, keyboardState) {
                    when (keyboardState) {
                        is KeyboardLayoutState.T9Pinyin -> KeysConfigHelper.getT9SideSymbols()
                        is KeyboardLayoutState.Stroke -> KeysConfigHelper.getStrokeSideSymbols()
                        else -> null
                    }
                }
                val isT9Layout = keyboardState is KeyboardLayoutState.T9Pinyin
                val syllableRevision = candidateState.value.engineRevision
                val canChooseSyllable = sentenceEdit == null && !isT9Layout && !state.isAsciiMode &&
                    state.inputProfile.language == com.kingzcheung.xime.settings.InputLanguage.CHINESE &&
                    state.inputProfile.capabilities.editablePinyin && candidateState.value.isComposing
                val merged14 = state.inputProfile.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14
                var syllableChoices by remember(state.inputSessionId, state.currentSchemaId, merged14) {
                    mutableStateOf<com.kingzcheung.xime.rime.PinyinSyllableChoices?>(null)
                }
                var syllableRequest by remember { mutableIntStateOf(0) }
                LaunchedEffect(canChooseSyllable, syllableRevision, state.inputSessionId, state.currentSchemaId, merged14) {
                    val request = ++syllableRequest
                    if (!canChooseSyllable) syllableChoices = null
                    else callbacks.onRequestPinyinSyllables?.invoke(syllableRevision) { choices ->
                        if (request == syllableRequest && candidateState.value.engineRevision == syllableRevision &&
                            (choices != null || !candidateState.value.isComposing)) {
                            syllableChoices = choices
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
                val expandedGlossRevision = CandidateGlossary.revision
                val currentEntries = remember(allExpanded, singleCharFilter, visibleBarCandidates, glossExpanded, expandedGlossRevision, strokeCode, strokeTable, strokeActive) {
                    ExpandedCandidatePager.filterIndices(allExpanded, singleCharFilter).filter { gi ->
                        !strokeActive || strokeTable!!.matches(allExpanded[gi].text, strokeCode)
                    }.map { gi ->
                        val comment = allExpanded[gi].comment
                        CandidateEntry(allExpanded[gi].text,
                            if (glossExpanded) CandidateGlossary.annotate(allExpanded[gi].text, comment) else comment, gi)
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
                CompositionLocalProvider(
                    LocalFunctionKeyColors provides KeyboardKeyColors(neutralUiPalette.function, neutralUiPalette.functionText),
                    LocalEnterKeyColors provides KeyboardKeyColors(neutralUiPalette.enter, neutralUiPalette.functionText),
                ) {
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
                        strokeInputActive = strokeWindow && !state.isAsciiMode,
                        onStroke = ::addCandidateStroke,
                        onStrokeDrawing = { strokeDrawing = it },
                        onStrokeInk = ::updateCandidateStrokeInk,
                        backgroundColor = keyboardBgColor,
                        textColor = candidateTextColor,
                        keyBackgroundColor = neutralInputBgColor,
                        bottomPaddingDp = 0,
                        singleCharFilter = singleCharFilter,
                        railSymbols = if (sentenceEdit != null || canChooseSyllable && merged14) emptyList() else customRailSymbols?.takeIf { it.isNotEmpty() },
                        railPinyinOptions = if (sentenceEdit != null) sentenceOptions.map { it.pinyin } else railPinyinOptions,
                        railPinyinNear = railPinyinNear,
                        choosingMergedLetter = syllableChoices?.letterGroup != null,
                        railSelectedPinyinIndex = if (sentenceEdit != null) sentenceOptions.indexOfFirst { it.selected } else railSelectedPinyinIndex,
                        railLockedPinyin = if (sentenceEdit != null) sentenceSelected.lastOrNull()?.pinyin
                            else if (!isT9Layout) syllableChoices?.lastChosenPinyin else null,
                        railAccentColor = candidateAccentColor,
                        enterKeyText = "回车",
                        matchT9Geometry = isT9Layout,
                        qwertyGeometry = candidateQwerty,
                        floating = state.isFloatingMode,
                        forceShowComments = state.isRadicalLookupMode,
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
                                            syllableChoices = updated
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
                            } else if (!isT9Layout) {
                                val snapshot = syllableChoices
                                val undo = callbacks.onUndoPinyinSyllable
                                if (snapshot != null && snapshot.chosen > 0 && undo != null &&
                                    snapshot.inputText == candidateState.value.inputText) {
                                    val applyChoices: (com.kingzcheung.xime.rime.PinyinSyllableChoices?) -> Unit = { updated ->
                                        if (updated != null &&
                                            updated.inputSessionId == state.inputSessionId &&
                                            updated.schemaId == state.currentSchemaId &&
                                            updated.inputText == candidateState.value.inputText) {
                                            syllableChoices = updated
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
                                            syllableChoices = updated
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
                    modifier = panelMaterial.fillMaxSize()
                )
                }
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
            androidx.compose.runtime.CompositionLocalProvider(
                LocalSpaceStrokeController provides spaceStrokeController,
                LocalStrokeFilterBackspace provides ::popCandidateStroke,
                LocalStrokeDeleteRelease provides { strokeDeleteTouchLocked = false },
                LocalDeleteDrag provides underlayDeleteDrag,
            ) {
            Box(Modifier.weight(1f).fillMaxWidth().testTag("keyboard-underlay")) {
            val clipboardPanel = LocalClipboardPanelExpansion.current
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
                        val cursorMod = keyboardSwipeCursor(callbacks.onCursorMove, inputPreferences, suppressCursorMove)
                        val keyAreaStrokeMod = Modifier.keyboardAreaStrokeGesture(
                            enabled = inputPreferences.keyboardStrokeFilter &&
                                keyboardState !is KeyboardLayoutState.Stroke &&
                                keyboardState !is KeyboardLayoutState.English,
                            isT9 = keyboardState is KeyboardLayoutState.T9Pinyin,
                            canTrigger = {
                                !candidatePageExpanded && !state.isAsciiMode && !showHandwritingCandidates &&
                                    strokeTable != null && sentenceEdit == null &&
                                    (strokeCode.isNotEmpty() || candidateState.value.let { cs ->
                                        cs.isComposing || cs.candidates.isNotEmpty()
                                    })
                            },
                            deferDownwardSwipe = {
                                (inputPreferences.cornerSymbolInput && inputPreferences.symbolInputMode == SymbolInputMode.SWIPE_UP) ||
                                    inputPreferences.chineseLetterSwipes.isNotEmpty()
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
                                "number", "mode_change_number" -> {
                                    callbacks.onCommitTypedBeforeModeChange?.invoke()
                                    viewModel.enterPanel(PanelType.NUMBER)
                                }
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
                                "?123" -> {
                                    callbacks.onCommitTypedBeforeModeChange?.invoke()
                                    viewModel.enterPanel(PanelType.NUMBER)
                                    callbacks.onKeyPress("clear_composition", false)
                                }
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
                                "number" -> {
                                    callbacks.onCommitTypedBeforeModeChange?.invoke()
                                    viewModel.enterPanel(PanelType.NUMBER)
                                }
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
                            panelBackgroundColor = keyboardBgColor,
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
                            keyBackgroundColor = keyBgColor,
                            keyTextColor = keyTextColor,
                            specialKeyBackgroundColor = specialKeyBgColor,
                            specialKeyTextColor = specialKeyTextColor,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    MainType.STROKE -> {
                        // Stroke is handled via keyboardState within FULL for now
                    }

                    MainType.VOICE -> {
                        VoiceKeyboardLayout(
                            keyBackgroundColor = keyBgColor,
                            keyTextColor = keyTextColor,
                            specialKeyBackgroundColor = specialKeyBgColor,
                            keyboardBackgroundColor = keyboardBgColor,
                            modifier = Modifier.weight(1f),
                            isDarkTheme = state.isDarkTheme,
                            themeId = state.themeId,
                            bottomActive = state.voiceBottomActive,
                            leftActive = state.voiceLeftActive,
                            rightActive = state.voiceRightActive,
                            pluginName = state.voicePluginName,
                            recognitionState = state.voiceRecognitionState,
                            recognizedText = state.voiceRecognizedText,
                            amplitude = voiceAmplitudeState.value,
                            spectrum = voiceSpectrumState.value
                        )
                    }
                }
            }

            val isPanelKeyboard = underlyingPage is KeyboardPage.Panel
            if (isPanelKeyboard) {
                val panelType = (underlyingPage as KeyboardPage.Panel).type
                val japaneseNumberPage = !state.isAsciiMode &&
                    state.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.KANA_KEYPAD
                val numberSpacing = kbKey.spacingFor(numberKeyboardSpacingSection(state.inputProfile, state.isAsciiMode))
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
                        keyBackgroundColor = keyBgColor,
                        keyTextColor = keyTextColor,
                        specialKeyBackgroundColor = specialKeyBgColor,
                        bubbleBackgroundColor = themeSpecialKeyColor,
                        keyboardBackgroundColor = keyboardBgColor,
                        shadowEnabled = kbShadow.enabled,
                        shadowElevation = kbShadow.elevation.dp,
                        shadowShapeRadius = kbShadow.shapeRadius.dp,
                        keyCornerRadius = kbKey.cornerRadius.dp,
                        keySpacingX = numberSpacing.first?.dp,
                        keySpacingY = numberSpacing.second?.dp,
                        enterKeyText = state.enterKeyText,
                        onKeyPressDown = callbacks.onKeyPressDown,
                        isFloatingMode = state.isFloatingMode,
                        specialKeyTextColor = specialKeyTextColor,
                        isJapaneseKana = japaneseNumberPage,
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
                        keyBackgroundColor = keyBgColor,
                        keyTextColor = keyTextColor,
                        specialKeyBackgroundColor = specialKeyBgColor,
                        bubbleBackgroundColor = themeSpecialKeyColor,
                        keyboardBackgroundColor = keyboardBgColor,
                        shadowEnabled = kbShadow.enabled,
                        shadowElevation = kbShadow.elevation.dp,
                        shadowShapeRadius = kbShadow.shapeRadius.dp,
                        keyCornerRadius = kbKey.cornerRadius.dp,
                        keySpacingX = kbKey.spacingFor("symbol").first?.dp,
                        keySpacingY = kbKey.spacingFor("symbol").second?.dp,
                        onKeyPressDown = callbacks.onKeyPressDown,
                        isFloatingMode = state.isFloatingMode,
                        specialKeyTextColor = specialKeyTextColor,
                        modifier = Modifier.weight(1f).fillMaxWidth().then(panelCursorMod)
                    )

                }
                }
            }
            } // Full candidate panel reveals over the complete keyboard body.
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
                CompositionLocalProvider(LocalKeyCornerRadius provides kbKey.cornerRadius.dp,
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
                        .keyboardPanelBackground(keyboardBgColor)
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
            // 按住空格说话时键区右上角浮出的锁按钮（SpaceVoiceLock）：最上面一层，不接触摸、不占布局。
            SpaceVoiceLockLayer(spaceVoiceLock, accentColor, keyBgColor, Modifier.matchParentSize().zIndex(30f))
            }
            }

            val configuration = LocalConfiguration.current
            val isLandscapeBottom = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        }

        state.voiceNotice?.let { notice ->
            Box(Modifier.matchParentSize().then(Modifier.zIndex(21f)), contentAlignment = Alignment.TopCenter) {
                Text(notice, color = keyTextColor, fontSize = 13.sp, maxLines = 2,
                    modifier = Modifier.padding(8.dp).background(keyboardBgColor.copy(alpha = 0.95f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp).testTag("voice-notice"))
            }
        }

        // 点了还在部署的方案：只在键盘上方一行转圈说在准备，不盖住键盘；好了自动换上（用户 11-23）。
        state.schemePreparing?.let { name ->
            Box(Modifier.matchParentSize().then(Modifier.zIndex(21f)), contentAlignment = Alignment.TopCenter) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(8.dp).background(keyboardBgColor.copy(alpha = 0.95f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp).testTag("scheme-preparing")) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(14.dp), color = keyTextColor, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("正在准备「$name」，好了自动换上", color = keyTextColor, fontSize = 13.sp, maxLines = 1)
                }
            }
        }

        state.rejectedCommitText?.let { rejected ->
            Box(Modifier.matchParentSize().then(Modifier.zIndex(20f))) {
                RejectedCommitOverlay(rejected, keyboardBgColor, keyTextColor,
                    callbacks.onRetryRejectedCommit, callbacks.onCancelRejectedCommit)
            }
        }

        // A short startup (the IME service recreated, the engine still resident) must not flash
        // "正在加载词库" and a progress bar on every keyboard open. The plain panel still covers the
        // keys at once (input stays gated by InputReadiness); the words and bar follow only when
        // loading really takes a while, or right away for an error.
        var deployNoticeVisible by remember { mutableStateOf(false) }
        LaunchedEffect(state.isDeploying) {
            deployNoticeVisible = false
            if (state.isDeploying) {
                kotlinx.coroutines.delay(DEPLOY_NOTICE_DELAY_MS)
                deployNoticeVisible = true
            }
        }
        if (state.isDeploying) {
            val isError = state.deploymentMessage.contains("超时") || state.deploymentMessage.contains("失败")
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    // 不透明的键盘底色：玻璃下面板几乎透明，挡不住下面的按键和文字。
                    .background(keyboardBgColor.copy(alpha = 0.97f))
                    .testTag("deploy-overlay")
                    .clickable {},
                contentAlignment = Alignment.Center
            ) {
                if (deployNoticeVisible || isError) Column(
                    modifier = Modifier.padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "正在加载词库",
                        color = keyTextColor,
                        style = androidx.compose.material3.MaterialTheme.typography.titleMedium
                    )
                    if (!isError) {
                        Spacer(modifier = Modifier.height(10.dp))
                        androidx.compose.material3.LinearProgressIndicator(
                            modifier = Modifier.width(180.dp).testTag("deploy-progress"),
                            color = keyTextColor, trackColor = keyTextColor.copy(alpha = 0.18f))
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    Text(
                        text = state.deploymentMessage.ifEmpty { "正在初始化..." },
                        color = keyTextColor.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium
                    )
                    if (isError) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "正在自动处理，未就绪前无法输入",
                            color = keyTextColor.copy(alpha = 0.5f),
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center
                        )
                    } else {
                        Text(
                            text = "首次使用或更新后需要一点时间，完成后自动恢复键盘；期间的按键不会补输入",
                            color = keyTextColor.copy(alpha = 0.7f),
                            textAlign = TextAlign.Center,
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = { callbacks.onSwitchKeyboard?.invoke() }) {
                            Text("切换输入法", color = keyTextColor)
                        }
                        TextButton(onClick = { callbacks.onHideKeyboard?.invoke() }) {
                            Text("收起", color = keyTextColor)
                        }
                    }
                }
            }
        }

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
                onEdit = pending.onEdit?.let { edit -> { onHapticFeedback?.invoke(); deletePending = null; edit() } })
        }

        // A route change replaces only the panel content, never restarts the reveal host.
        if (!(state.clipboardSearchVisible && !effectiveOverlayVisible)) {
            KeyboardPanelReveal(
                visible = effectiveOverlayVisible,
                modifier = (handwritingOverlaySlot?.let { slot ->
                    Modifier.align(Alignment.BottomCenter).absoluteOffset(x = slot.offsetXDp.dp).width(slot.widthDp.dp)
                        .height((slot.heightDp - candidateBarHeightDp(candidateBarScaleState.floatValue)).coerceAtLeast(0f).dp)
                } ?: Modifier.fillMaxSize().belowCandidateBar(
                    if (hasPanelAboveCandidateBar) aboveCandidateBarPx else zeroAboveCandidateBarPx,
                    candidateBarHeightDp(candidateBarScaleState.floatValue).dp))
                    .testTag("keyboard-overlay"),
                visibility = overlayVisibility,
                revealState = overlayReveal,
            ) {
            // 所有覆盖面板（菜单、剪贴板、表情、符号、方案等）均直接切换，不做淡入动画，消除透出底层按键的短暂残留。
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
                        schemas = com.kingzcheung.xime.settings.InputModes.inCurrentLanguage(state.schemas,
                            com.kingzcheung.xime.settings.InputModes.selectedId(state.currentSchemaId, state.isAsciiMode)),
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
                        modifier = panelMaterial.fillMaxSize()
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
                            .toFloat() - candidateBarHeightDp(candidateBarScaleState.floatValue)).coerceAtLeast(1f)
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
                            // The board's "close after paste" switch (also in settings); off keeps it open.
                            if (com.kingzcheung.xime.ui.menubar.clipboardClosesAfterPaste(keyboardContext)) viewModel.leaveClipboard()
                        },
                        onSplitWords = { text, _ -> viewModel.pushOverlay(OverlayRoute.SplitWords(text)) },
                        onBack = { viewModel.leaveClipboard() },
                        onClipboardTabChange = { viewModel.replaceOverlayRoute(OverlayRoute.Clipboard(it)) },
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
                            keyCornerRadius = kbKey.cornerRadius.dp,
                            shadowEnabled = kbShadow.enabled,
                            shadowElevation = kbShadow.elevation.dp,
                            shadowShapeRadius = kbShadow.shapeRadius.dp,
                            modifier = panelMaterial.fillMaxWidth().fillMaxHeight(),
                            enterKeyText = state.enterKeyText,
                        )
                    }
                    is OverlayRoute.Emoji -> CompositionLocalProvider(LocalKeyReleaseFeedback provides callbacks.onKeyRelease) { EmojiKeyboardLayout(
                        onDeleteFace = callbacks.onDeleteKaomoji,
                        pickedKaomoji = pickedKaomoji,
                        onEmojiSelect = { emoji ->
                            if (emoji == "delete" || emoji == "clear_composition" || emoji == "clear_all" ||
                                emoji == "undo_clear" || emoji == "enter") {
                                callbacks.onKeyPress(emoji, false)
                            } else {
                                onHapticFeedback?.invoke()
                                // 颜文字和表情插件的成品文本须保留原字符，不受标点全半角影响。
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
                        shadowEnabled = kbShadow.enabled,
                        shadowElevation = kbShadow.elevation.dp,
                        shadowShapeRadius = kbShadow.shapeRadius.dp,
                        keyCornerRadius = kbKey.cornerRadius.dp,
                        isFloatingMode = state.isFloatingMode,
                        onKeyPressDown = callbacks.onKeyPressDown,
                        bottomPaddingDp = 0,
                        modifier = panelMaterial.fillMaxWidth().fillMaxHeight(),
                        onHapticFeedback = onHapticFeedback,
                    ) }
                    // 底栏「中文」「123」是 KeyButton，松手震动靠 LocalKeyReleaseFeedback（11-23 平板实测只震一下）；
                    // 符号格是点按（松手才出字、才震），不走这里，不会震两次。
                    is OverlayRoute.Symbol -> CompositionLocalProvider(LocalKeyReleaseFeedback provides callbacks.onKeyRelease) { SymbolKeyboardLayout(
                        onKeyPressDown = callbacks.onKeyPressDown,
                        isFloatingMode = state.isFloatingMode,
                        onSelectExact = { symbol ->
                            (callbacks.onCommitExactText ?: callbacks.onCommitText)?.invoke(symbol)
                        },
                        onSelect = { symbol ->
                            // 删除键的清空、撤回及空格/回车同数字与普通键盘。
                            if (symbol == "delete" || symbol == "clear_composition" || symbol == "clear_all" ||
                                symbol == "undo_clear" || symbol == "space" || symbol == "enter") {
                                callbacks.onKeyPress(symbol, false)
                            } else {
                                callbacks.onCommitText?.invoke(symbol)
                            }
                        },
                        onBack = { viewModel.returnToTextKeyboard() },
                        onNumber = {
                            callbacks.onCommitTypedBeforeModeChange?.invoke()
                            viewModel.enterPanel(PanelType.NUMBER)
                        },
                        shadowEnabled = kbShadow.enabled,
                        shadowElevation = kbShadow.elevation.dp,
                        shadowShapeRadius = kbShadow.shapeRadius.dp,
                        keyCornerRadius = kbKey.cornerRadius.dp,
                        specialKeyBackgroundColor = specialKeyBgColor,
                        specialKeyTextColor = specialKeyTextColor,
                        bubbleBackgroundColor = themeSpecialKeyColor,
                        enterKeyText = state.enterKeyText,
                        backgroundColor = keyboardBgColor,
                        textColor = keyTextColor,
                        accentColor = accentColor,
                        keyBgColor = keyBgColor,
                        bottomPaddingDp = 0,
                        modifier = panelMaterial.fillMaxWidth().fillMaxHeight(),
                        onHapticFeedback = onHapticFeedback,
                    ) }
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
                        modifier = panelMaterial.fillMaxWidth().fillMaxHeight()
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
                        modifier = panelMaterial.fillMaxWidth().fillMaxHeight()
                    )
                }
                else -> {}
            }
            }
        }
        }
        }
        fun isBottomLiftActionActive(action: BottomLiftAction): Boolean = when (action) {
            BottomLiftAction.CLIPBOARD -> (page as? KeyboardPage.Overlay)?.route is OverlayRoute.Clipboard
            BottomLiftAction.VOICE -> state.isVoiceMode || state.voiceSticky
            BottomLiftAction.LANGUAGE -> (page as? KeyboardPage.Overlay)?.route is OverlayRoute.SchemaList ||
                systemImePickerAnchor != null
            BottomLiftAction.HIDE_KEYBOARD -> false
            else -> action.toolbarButton?.let { btn ->
                quickAction(btn.id)?.active
            } == true
        }
        val bottomLiftToolbarAction: (com.kingzcheung.xime.keyboard.ToolbarButton) -> Unit = { btn ->
            quickAction(btn.id)?.onClick?.invoke()
        }
        BottomLiftSpacer(
            heightDp = renderedBottomPaddingDp,
            cursorEnabled = bottomLiftCursorOn,
            cursorLongPressSelectEnabled = inputPreferences.bottomLiftCursorLongPressSelect,
            onCursorMove = callbacks.onCursorMove,
            onLongPressSelectTriggered = callbacks.onBottomLiftDragSelectHaptic,
            isAsciiMode = state.isAsciiMode,
            iconColor = bottomLiftIconColor,
            accentColor = accentColor,
            showActionButtons = inputPreferences.bottomLiftActions,
            actionsEnabled = bottomLiftActionsEnabled,
            leftAction = inputPreferences.bottomLiftLeftAction,
            rightAction = inputPreferences.bottomLiftRightAction,
            leftActive = isBottomLiftActionActive(inputPreferences.bottomLiftLeftAction),
            rightActive = isBottomLiftActionActive(inputPreferences.bottomLiftRightAction),
            onSwitchLanguage = bottomLiftSwitchLanguage,
            onOpenSchemaList = bottomLiftOpenSchemaList,
            onOpenClipboard = bottomLiftOpenClipboard,
            onOpenFavorites = bottomLiftOpenFavorites,
            onToggleVoice = bottomLiftToggleVoice,
            onToggleContinuousVoice = bottomLiftToggleContinuousVoice,
            onHideKeyboard = bottomLiftHideKeyboard,
            onToolbarAction = bottomLiftToolbarAction,
            onLeftButtonBounds = { bounds -> if (bottomLiftLeftBounds != bounds) bottomLiftLeftBounds = bounds },
            onRightButtonBounds = { bounds -> if (bottomLiftRightBounds != bounds) bottomLiftRightBounds = bounds },
        )
        }
        InlineQuickActionOverlay(inlineEditor, toolbarQuickActions + menuQuickActions, showInlineSaveHint,
            keyBgColor, keyTextColor, accentColor, showEditHint = showInlineEditHint)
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
            onDismiss = { systemImePickerAnchor = null },
            onSelectIme = { imeId ->
                systemImePickerAnchor = null
                callbacks.onSwitchSystemIme?.invoke(imeId)
            },
            onOpenSystemSettings = {
                systemImePickerAnchor = null
                callbacks.onOpenSystemImeSettings?.invoke()
            },
        )
        // 画在面板之后：从菜单或打开着的面板上点「无痕」时，确认卡也在最上面。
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
                onCancel = { onHapticFeedback?.invoke(); incognitoConfirm = false },
                onConfirm = {
                    onHapticFeedback?.invoke()
                    if (incognitoDontAskAgain) {
                        SettingsPreferences.setSkipIncognitoConfirm(quickContext, true)
                    }
                    incognitoConfirm = false
                    SettingsPreferences.setIncognito(quickContext, true)
                })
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
    } // FloatingKeyboardContainer: resize overlay must stay outside the floating card.
    if (resizeViewportReady) resizeOverlay?.let { controls ->
        val splitActive = inputPreferences.splitKeyboardEnabled &&
            supportsSplitKeyboard(state.currentSchemaId, state.isAsciiMode)
        val splitLandscape = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
        val splitContext = LocalContext.current
        val splitPitchDp = rememberCalibratedKeyPitchDp()
        val splitGapSetting = splitGapPreview.value
            ?: if (splitLandscape) inputPreferences.splitGapLandscape else inputPreferences.splitGapPortrait
        // 只订阅预览矩形的宽度：纯移动时位置变、宽度不变，不让整个 KeyboardView 重算。
        val resizePreviewWidthPx by remember(sessionKey) { derivedStateOf { resizePreviewRect.value.width } }
        val splitGapFraction = SplitKeyboardGeometry.resolvedGap(splitGapSetting,
            resizePreviewWidthPx / resizeControlDensity.density,
            SplitKeyboardGeometry.gutterDp(state.isFloatingMode), splitPitchDp)
        KeyboardResizeControlsHost(
            previewRect = resizePreviewRect,
            liveRectState = if (state.isFloatingMode) liveResizePreviewRect else null,
            initialRect = initialPreviewRect,
            previewPaddingDp = previewPaddingDp,
            fixedHeightRange = fixedRange,
            fixedBottomInsetDp = fixedBottomInsetDp,
            bounds = if (state.isFloatingMode) floatingViewportBounds(hostWidthPx, hostHeightPx, minBottomPx)
                else ResizeRect(0f, 0f, hostWidthPx,
                    (hostHeightPx - fixedBottomInsetDp * resizeControlDensity.density).coerceAtLeast(1f)),
            initialBottomPaddingDp = initialPadding,
            bottomKeyClearance = floatingBottomClearance,
            density = resizeControlDensity,
            aspectLimits = KeyboardAspectLimits.forLayout(state.inputProfile.layout.kind, splitActive, splitGapFraction),
            squareSnap = KeyboardSquareSnap.forLayout(state.inputProfile.layout.kind, splitActive, splitGapFraction,
                inputPreferences.wideKeys, numberRow = inputPreferences.numberRow),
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
}
}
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
    onEdit: (() -> Unit)? = null) {
    if (pinned == null) {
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
    val composing = candidateState.value.let { if (it.isComposing) it.shownPreedit(profile) else "" }
    val query = remember(field, composing, t9) { com.kingzcheung.xime.clipboard.ClipboardLiveQuery(field, composing, t9) }
    Box(modifier.clipToBounds()) {
    com.kingzcheung.xime.ui.menubar.ConnectedClipboardBoard(
        items, initialImages = false, expanded = false,
        onBack = {}, onQuickSend = {},
        onSelectText = { text -> callbacks.onClipboardSearchSelect?.invoke(text) },
        onRemoveText = onRemoveText, onAddQuick = {}, onSplit = { _, _ -> },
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
private fun keyboardSwipeCursor(onCursorMove: ((Int) -> Unit)?, inputPreferences: KeyboardInputPreferences,
    suppressCursorMove: androidx.compose.runtime.MutableState<Boolean>): Modifier {
    val currentOnCursorMove = rememberUpdatedState(onCursorMove)
    val cursorUnitPx = rememberCursorUnitPx()
    val cursorRootView = LocalView.current.rootView
    if (onCursorMove == null || inputPreferences.cursorGesture != CursorGestureMode.KEYBOARD) return Modifier
    return Modifier.pointerInput(inputPreferences.cursorStepDp, inputPreferences.cursorSwipeLines, cursorUnitPx) {
        val fallbackStepPx = inputPreferences.cursorStepDp * cursorUnitPx
        val activationThresholdPx = 60.dp.toPx()
        awaitEachGesture {
            suppressCursorMove.value = false
            val down = awaitFirstDown(requireUnconsumed = false)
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
                if (suppressCursorMove.value || change.isConsumed) break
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
