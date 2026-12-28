package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.service.preeditSelectionRange
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.magnifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange

import com.kingzcheung.xime.ui.theme.VisualStyles
import com.kingzcheung.xime.ui.theme.visualMaterial
import com.kingzcheung.xime.ui.theme.drawUnderTopFeather
import com.kingzcheung.xime.ui.theme.keyboardBackground
import com.kingzcheung.xime.ui.theme.keyboardBackgroundAboveCard
import com.kingzcheung.xime.ui.theme.liquidGlassEdge
import com.kingzcheung.xime.ui.theme.withSharedBackdropMotion

import com.kingzcheung.xime.service.PredictionManager
import android.annotation.SuppressLint
import android.content.SharedPreferences
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.role
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.draw.rotate
import androidx.compose.animation.core.tween
import com.kingzcheung.xime.ui.theme.cySwapFadeIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.outlined.HighlightOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.core.VectorConverter
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.layout.boundsInRoot
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.FirstBaseline
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.ui.semantics.onLongClick as semanticsOnLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.keyboard.MainType
import com.kingzcheung.xime.keyboard.KeyboardPage
import com.kingzcheung.xime.keyboard.OverlayRoute
import com.kingzcheung.xime.keyboard.PanelType
import com.kingzcheung.xime.keyboard.ToolbarAction
import com.kingzcheung.xime.settings.CandidateCommentMode
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.speech.RecognitionState

@Immutable
data class CandidateBarVisuals(
    val backgroundColor: Color,
    val textColor: Color,
    val dividerColor: Color,
    val accentColor: Color = Color(0xFF1A73E8),
    val selectedTextColor: Color = Color(0xFF1A73E8),
    val isDarkTheme: Boolean = false,
    val preeditBackgroundColor: Color = Color.Unspecified,
    val opaqueComments: Boolean = false,
    val textShadow: androidx.compose.ui.graphics.Shadow? = null,
    val glassControlBackground: Color? = null,
    val preserveTextColor: Boolean = false,
    val preserveSelectedTextColor: Boolean = false,
    /** 长句替代候选差异字高亮优先色（默认取主题强调色，同色时自动回落高对比高亮色）。 */
    val diffHighlightColor: Color = Color.Unspecified,
    /** 工具栏功能图标独立颜色；Unspecified 时跟随 [textColor]（候选普通词色）。 */
    val toolbarIconColor: Color = Color.Unspecified,
    /** 剪贴板胶囊底色；Unspecified 时跟随 [preeditBackgroundColor] / surfaceContainer。 */
    val clipboardCapsuleBgColor: Color = Color.Unspecified,
    /** 剪贴板胶囊文字色；Unspecified 时跟随 [textColor]，并与胶囊底色做低对比度兜底。 */
    val clipboardCapsuleTextColor: Color = Color.Unspecified,
)

private val NoSentenceSelection: androidx.compose.runtime.State<com.kingzcheung.xime.service.SentenceEditSession?> =
    androidx.compose.runtime.mutableStateOf(null)
/** 交的是 State：只有读 `.value` 的拼音条随拖选重绘。 */
internal val LocalSentenceSelection =
    androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.State<com.kingzcheung.xime.service.SentenceEditSession?>> { NoSentenceSelection }

/** 展开页音节选择 / 局部修改态在编码区绘制选定框所需的轻量状态（只让读 `.value` 的编码区重绘）。 */
internal data class PreeditSyllableHighlight(
    val sentenceOwner: com.kingzcheung.xime.service.SentenceEditSession? = null,
    val syllableTokenIndex: Int? = null,
    val sentenceSubToken: Pair<Int, Boolean>? = null,
)
private val NoPreeditSyllableHighlight: androidx.compose.runtime.State<PreeditSyllableHighlight?> =
    androidx.compose.runtime.mutableStateOf(null)
internal val LocalPreeditSyllableHighlight =
    androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.State<PreeditSyllableHighlight?>> { NoPreeditSyllableHighlight }

/** Highlight the replacement in the first sentence while its local editor is open. */
internal data class SentenceCandidateHighlight(val sentence: String, val start: Int, val end: Int)
internal val LocalSentenceCandidateHighlight = androidx.compose.runtime.staticCompositionLocalOf<SentenceCandidateHighlight?> { null }
/** 编码显示在键盘上方气泡或候选上方拼音行时的顶边窗口 Y 坐标；null 表示编码在输入框中，无需上移放大镜。 */
internal val LocalSentenceMagnifierAvoidTop = androidx.compose.runtime.compositionLocalOf<Float?> { null }

internal fun sentenceMagnifierCenter(
    sourceCenter: Offset,
    textTopInWindow: Float,
    avoidTopInWindow: Float?,
    magnifierHalfHeightPx: Float,
    clearancePx: Float,
    minimumTopPaddingPx: Float,
): Offset {
    if (sourceCenter == Offset.Unspecified || avoidTopInWindow == null || textTopInWindow.isNaN()) {
        return Offset.Unspecified
    }
    val targetWindowY = maxOf(
        avoidTopInWindow - magnifierHalfHeightPx - clearancePx,
        minimumTopPaddingPx + magnifierHalfHeightPx,
    )
    return Offset(sourceCenter.x, targetWindowY - textTopInWindow)
}

internal const val CANDIDATE_LONG_PRESS_TIMEOUT_MS = 1000L

/**
 * 长句替代候选（index > 0）与首选长度相同、至少 4 字（含至少 3 个汉字）且仅有 1..2 个字符不同时，
 * 返回差异字符在 [text] 中的索引，便于用主题强调色标出改字位置、免去整句扫读。
 */
internal fun alternativeSentenceDiffIndices(text: String, primary: String?): List<Int> {
    if (primary.isNullOrEmpty() || text.length < 4 || text.length != primary.length || text == primary) {
        return emptyList()
    }
    var hanCount = 0
    val diffs = ArrayList<Int>(2)
    for (i in text.indices) {
        val ch = text[i]
        if (ch in '\u4E00'..'\u9FFF' || ch in '\u3400'..'\u4DBF') hanCount++
        if (ch != primary[i]) {
            diffs.add(i)
            if (diffs.size > 2) return emptyList()
        }
    }
    return if (hanCount >= 3 && diffs.isNotEmpty()) diffs else emptyList()
}

/**
 * 候选替代长句差异字颜色：优先使用主题/自定义强调色；若与普通候选字色过于接近（如黑白/透明玻璃主题下两者同为 #E0E0E0 或 #454545），
 * 自动切换到高辨识度高亮色（深色柔亮蓝 / 浅色清澈蓝；若普通字本身接近蓝色则切暖琥珀色），避免“差异高亮与原字同色隐身”。
 */
internal fun resolveCandidateDiffColor(
    preferredAccent: Color,
    baseTextColor: Color,
    isDarkTheme: Boolean,
): Color {
    fun rgbDistanceSq(a: Color, b: Color): Float {
        val dr = a.red - b.red
        val dg = a.green - b.green
        val db = a.blue - b.blue
        return dr * dr + dg * dg + db * db
    }
    val minDistSq = 0.24f * 0.24f
    if (preferredAccent != Color.Unspecified && preferredAccent.alpha >= 0.35f &&
        rgbDistanceSq(preferredAccent, baseTextColor) >= minDistSq
    ) {
        return preferredAccent
    }
    val primaryFallback = if (isDarkTheme) Color(0xFF70B5FF) else Color(0xFF1967D2)
    if (rgbDistanceSq(primaryFallback, baseTextColor) >= minDistSq) return primaryFallback
    return if (isDarkTheme) Color(0xFFFFB74D) else Color(0xFFD96B00)
}

internal fun sentenceCandidateText(text: String, index: Int, drag: IntRange?,
                                   active: SentenceCandidateHighlight?, color: Color,
                                   isDarkTheme: Boolean = false,
                                   diffIndices: List<Int> = emptyList(),
                                   correctionDiffIndices: List<Int> = emptyList(),
                                   diffColor: Color = color): AnnotatedString =
    androidx.compose.ui.text.buildAnnotatedString {
        append(text)
        if (index > 0 && diffIndices.isNotEmpty()) {
            val diffStyle = androidx.compose.ui.text.SpanStyle(
                color = diffColor,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            )
            diffIndices.forEach { pos ->
                if (pos in text.indices) addStyle(diffStyle, pos, pos + 1)
            }
        }
        if (correctionDiffIndices.isNotEmpty()) {
            val redStyle = androidx.compose.ui.text.SpanStyle(color = CorrectionRed)
            correctionDiffIndices.forEach { pos ->
                if (pos in text.indices) addStyle(redStyle, pos, pos + 1)
            }
        }
        val selected = drag ?: active?.takeIf { index == 0 && text.endsWith(it.sentence) }
            ?.let { item ->
                val prefix = text.length - item.sentence.length
                (prefix + item.start) until (prefix + item.end)
            }
        selected?.takeIf { !it.isEmpty() && it.first >= 0 && it.last < text.length }?.let {
            addStyle(androidx.compose.ui.text.SpanStyle(background = candidateSentenceSelectionFill(color, isDarkTheme)), it.first, it.last + 1)
        }
    }

data class CandidateBarCallbacks(
    val onCandidateSelect: (Int) -> Unit,
    val onVisibleCandidatesChanged: ((List<String>) -> Unit)? = null,
    val onVisibleAssociationsChanged: ((List<String>) -> Unit)? = null,
    val onLogoClick: (() -> Unit)? = null,
    val onBack: (() -> Unit)? = null,
    val onHideKeyboard: (() -> Unit)? = null,
    val onShowMoreCandidates: (() -> Unit)? = null,
    val onClearAssociation: (() -> Unit)? = null,
    val onInputTextClick: (() -> Unit)? = null,
    val onAssociationSelect: ((Int) -> Unit)? = null,
    val onFavoriteMatchSelect: ((com.kingzcheung.xime.clipboard.FavoriteTriggerMatch) -> Unit)? = null,
    val onDismissClipboardPreview: (() -> Unit)? = null,
    val onOpenClipboard: (() -> Unit)? = null,
    val onClipboardImageSelect: ((com.kingzcheung.xime.clipboard.ClipboardImage) -> Unit)? = null,
    val onExpandClipboardImages: (() -> Unit)? = null,
    val onCancelInput: (() -> Unit)? = null,
    // 长按候选：抛事件给宿主（键盘视图内弹确认覆盖层，不弹独立窗口——
    // 焦点型弹窗会抢焦点导致 IME 被系统收起）。
    val onCandidateLongPress: ((Int) -> Unit)? = null,
    /** A long press followed by a drag selects a range within the first sentence. */
    val onSentenceSelection: ((Int, Int) -> Unit)? = null,
    val onSentenceSelectionChange: ((Int, Int) -> Unit)? = null,
    val onSentenceSelectionEnd: (() -> Unit)? = null,
    /** 手指开始左右滑打字候选。 */
    val onCandidateStripScrolled: (() -> Unit)? = null,
    /** 打字候选滑到最后几个了。 */
    val onCandidateStripNearEnd: (() -> Unit)? = null,
    val onSaveQuickActions: (() -> Unit)? = null,
    val onEditQuickActions: (() -> Unit)? = null,
    val onToggleAuxCode: (() -> Unit)? = null,
)

@Composable
fun CandidateBar(
    state: CandidateBarState,
    page: KeyboardPage = KeyboardPage.Main(com.kingzcheung.xime.keyboard.MainType.FULL),
    candidatePageExpanded: Boolean = false,
    strokeFilterLabel: String = "",
    toolbarActions: List<ToolbarAction> = emptyList(),
    visuals: CandidateBarVisuals,
    callbacks: CandidateBarCallbacks,
    inlineSuggestions: List<*> = listOf<Any>(),
    @SuppressLint("ModifierParameter") modifier: Modifier = Modifier,
    isFloatingMode: Boolean = false,
    isRadicalLookupMode: Boolean = false,
    isVoiceSticky: Boolean = false,
    voiceAmplitude: Float = 0f,
    voiceAmplitudeProvider: (() -> Float)? = null,
    voiceSpectrum: FloatArray = FloatArray(16),
    voiceRecognitionState: RecognitionState = RecognitionState.IDLE,
    voiceModelLoading: Boolean = false,
    voicePluginName: String = "",
    /** 点拼音打开编辑；参数是点在第几个字母后面（算不出来是 null，光标照旧）。 */
    onEditPreedit: ((Int?) -> Unit)? = null,
    showPreeditPreview: Boolean = true,
    showNumberLabels: Boolean = false,
    /** 浮在应用上的拼音编辑条：复用拼音气泡同一外壳、模糊窗口与样式，不拆窗、不闪白、不跳尺寸。 */
    floatingPreeditEditor: (@Composable (PreeditEditorHostStyle) -> Unit)? = null,
    commentsAreGlosses: Boolean = false,
    glidePreviewText: String = "",
    isGlidePreview: Boolean = false,
    /** 当前编码中来自滑行输入的字符区间（仅滑行片段在编码下显示横线，点按片段不显示）。 */
    glideUnderlineRanges: List<IntRange> = emptyList(),
    /** 中文实时滑行预览开始前的已有编码（用于只给本次新增的滑行片段加下划线）。 */
    glideBaselinePreedit: String = "",
    directEnglishInput: Boolean = false,
    auxCodeShown: Boolean = false,
    auxCodeOpen: Boolean = false,
) {
    val glass = LocalKeyboardInputPreferences.current.frostedGlass
    val glassEnabled = glass.enabled
    val themeSurface = com.kingzcheung.xime.ui.theme.LocalMaterialPalette.current?.surface
        ?: visuals.preeditBackgroundColor.takeUnless { it == Color.Unspecified || it.alpha == 0f }
        ?: if (visuals.isDarkTheme) Color(0xFF202020) else Color(0xFFF2F2F2)
    val themeKey = com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current?.key ?: themeSurface
    val shadowRadius = with(LocalDensity.current) { 1.dp.toPx() }
    // 候选栏/工具栏这一条跟按键一样厚：浅色玻璃默认底色 20%、按键 80%，栏里原来只有 20% 底色，
    // 后面是深色应用时整条透出应用的深底，深字只能靠白光晕撑着（GitHub #40/#55，平板 11-01 复现）。
    // 按键比底色厚时给这一条补一层同样的底色，补到按键的厚度；深色玻璃（底色比按键厚）和不透明主题都不变。
    val glassNormalized = glass.normalized()
    val panelOpacity = com.kingzcheung.xime.ui.theme.LocalSharedKeyboardBackdrop.current?.opacity
        ?: glassNormalized.backgroundOpacity
    // 浅色页亲手调过背景不透明度时，工具栏跟着键盘底色走，不再单独补厚（用户反馈 11-03）。
    val stripBoost = if (glassEnabled && !glass.lightPanelCustom) glassStripBoostAlpha(panelOpacity, glassNormalized.keyOpacity) else 0f
    val stripGlass = if (stripBoost > 0f)
        glass.copy(backgroundOpacity = maxOf(panelOpacity, glassNormalized.keyOpacity)) else glass
    val hasCustomBackgroundImage = com.kingzcheung.xime.ui.theme.LocalSharedKeyboardBackdrop.current?.image != null ||
        com.kingzcheung.xime.ui.theme.LocalKeyboardGif.current != null
    val textSurface = remember(
        stripGlass, themeSurface, themeKey, shadowRadius,
        visuals.textColor, visuals.selectedTextColor, visuals.accentColor,
        visuals.preserveTextColor, visuals.preserveSelectedTextColor,
        hasCustomBackgroundImage,
    ) {
        if (glassEnabled) resolveFrostedTextSurface(
            themeSurface, visuals.textColor, visuals.selectedTextColor, visuals.accentColor,
            stripGlass, themeKey, shadowRadius,
            preserveTextColor = visuals.preserveTextColor,
            preserveSelectedTextColor = visuals.preserveSelectedTextColor,
            allowTextHalo = stripGlass.textHaloEnabled && !hasCustomBackgroundImage,
        ) else null
    }
    val protectedVisuals = visuals.withTextSurface(textSurface)
    val configuration = LocalConfiguration.current
    val isLandscape = !isFloatingMode && configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val horizontalPadding = 8.dp
    val context = LocalContext.current

    // Toolbar and keys share the selected keyboard palette, including in previews.
    val iconButtonContainer = protectedVisuals.glassControlBackground ?: androidx.compose.ui.graphics.lerp(
        protectedVisuals.backgroundColor,
        protectedVisuals.accentColor,
        0.15f
    )
    val iconButtonTint = protectedVisuals.toolbarIconColor.takeIf { it != Color.Unspecified } ?: protectedVisuals.textColor
    // 候选栏两端的返回、展开按钮平时垫一层淡底，不画边框（用户 10-20）。从中间工具按钮按下时的底推出来，
    // 只取一半左右的浓度，处在候选栏底和中间按钮之间：玻璃时是同一种键帽玻璃（半透明，跟键帽一致），
    // 非玻璃时是同一种白/灰叠色，所以黑白主题也只是比底色稍亮或稍暗一点，不会冒出一块别的颜色。
    val edgeStrength = LocalEdgeButtonStrength.current
    val edgeButtonFill = protectedVisuals.glassControlBackground?.let { it.copy(alpha = it.alpha * edgeStrength) }
        ?: if (protectedVisuals.isDarkTheme) Color.White.copy(alpha = 0.25f * edgeStrength)
        else Color(0xFFE0E0E0).copy(alpha = edgeStrength)
    val preferences = remember(context) { SettingsPreferences.getPrefsPublic(context) }
    var showCancelButton by remember(preferences) {
        mutableStateOf(SettingsPreferences.shouldShowCandidateCancelButton(context))
    }
    var associationCancelCross by remember(preferences) {
        mutableStateOf(SettingsPreferences.isAssociationCancelCross(context))
    }
    var associationExpandAsCancel by remember(preferences) {
        mutableStateOf(SettingsPreferences.isAssociationExpandAsCancel(context))
    }
    var pressHighlight by remember(preferences) {
        mutableStateOf(preferences.getBoolean(SettingsPreferences.KEY_CANDIDATE_PRESS_HIGHLIGHT, false))
    }
    val edgePressedFill = if (pressHighlight) protectedVisuals.textColor.copy(alpha = 0.34f) else Color.Transparent
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == SettingsPreferences.KEY_SHOW_CANDIDATE_CANCEL_BUTTON || key == null) {
                showCancelButton = SettingsPreferences.shouldShowCandidateCancelButton(context)
            }
            if (key == SettingsPreferences.KEY_ASSOCIATION_CANCEL_CROSS || key == null) {
                associationCancelCross = SettingsPreferences.isAssociationCancelCross(context)
            }
            if (key == SettingsPreferences.KEY_ASSOCIATION_EXPAND_AS_CANCEL || key == null) {
                associationExpandAsCancel = SettingsPreferences.isAssociationExpandAsCancel(context)
            }
            if (key == SettingsPreferences.KEY_CANDIDATE_PRESS_HIGHLIGHT || key == null) {
                pressHighlight = preferences.getBoolean(SettingsPreferences.KEY_CANDIDATE_PRESS_HIGHLIGHT, false)
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val showCompositionCancel = (showCancelButton || strokeFilterLabel.isNotEmpty()) && state !is CandidateBarState.Idle && callbacks.onCancelInput != null
    // 候选栏两端最多两个按钮（用户 11-03）：左边取消，最右展开候选，位置固定。左边打字和联想都是「<」，
    // 设置「联想关闭键用叉号」打开后联想时才是 ⊗（用户 11-03：两种状态图标不一样）；
    // 收起键盘只在空闲（没有候选）时有。手写候选也是纯联想态，但那里的取消是撤销当前字，仍用「<」。
    val closesAssociation = state is CandidateBarState.AssociationOnly &&
        !(page is KeyboardPage.Main && page.type == MainType.HANDWRITING)
    // 手写候选的注释是读音，单字也放得下：「自动」在手写里照样显示，只有「隐藏」才不显示
    // （用户 10-31：手机竖屏「自动」把手写读音藏掉了，忘了读音的字正要靠它）。
    // 拼字输入模式始终显示带声调读音注释。
    val commentsAllowed = rememberCandidateCommentsAllowed().let {
        when {
            isRadicalLookupMode || (state is CandidateBarState.ChineseCandidates && state.preeditText.contains("〔拆字〕")) -> CandidateCommentMode.SHOW
            it == CandidateCommentMode.AUTO && page is KeyboardPage.Main && page.type == MainType.HANDWRITING -> CandidateCommentMode.SHOW
            else -> it
        }
    }
    // 终端里编码一律显示在候选栏（见 TerminalEditor）。
    val studioConfig = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val studioTypo = studioConfig.activeTypography()
    val candidateTextSize = rememberCandidateTextSize() * (studioTypo.candidateTextScale ?: 1f)
    val candidateItemPadding = rememberCandidateItemPadding(candidateTextSize.sp)
    val candidateFontFamily = AppFonts.candidateFontFamily
    val commentFontFamily = AppFonts.commentFontFamily

    val density = LocalDensity.current
    val fontFamilyResolver = androidx.compose.ui.platform.LocalFontFamilyResolver.current
    val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
    // 上提到 CandidateBar，避免空闲与中文候选切换时每词清空重建宽度缓存。
    val candidateWidths = remember(density, fontFamilyResolver, layoutDirection) {
        candidateTextWidths(density, fontFamilyResolver, layoutDirection)
    }
    val textMeasurer = rememberTextMeasurer()
    val itemPaddingPx = with(density) { 8.dp.toPx() }
    val spacingPx = with(density) { 4.dp.toPx() }

    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val rowPaddingPx = with(density) { 16.dp.toPx() }
    val rightSidePx = with(density) {
        val moreBtn = if (callbacks.onShowMoreCandidates != null) 38.dp.toPx() else 0f
        val clearBtn = if (callbacks.onClearAssociation != null) 38.dp.toPx() else 0f
        val hideBtn = if (callbacks.onHideKeyboard != null) 28.dp.toPx() else 0f
        rowPaddingPx + maxOf(moreBtn, clearBtn) + hideBtn + 8.dp.toPx()
    }

    // 候选行滚动状态：需在 state 分支前声明——ChineseCandidates 的 hasAnyMore
    // 叠加 canScrollForward 判断（见分支内注释）
    val candidateListState = rememberLazyListState()

    val displayCandidates: List<String>
    val displayAssociation: List<String>
    val displayComments: List<String>
    val hasAnyMore: Boolean
    val showInputTextRow: Boolean
    val showLeftIcon: Boolean

    when (val s = state) {
        is CandidateBarState.Idle -> {
            displayCandidates = emptyList()
            displayAssociation = emptyList()
            displayComments = emptyList()
            hasAnyMore = false
            showLeftIcon = true
        }
        is CandidateBarState.ChineseCandidates -> {
            // 候选栏只排放得下的几个，其余可左右滑动查看；展开列表接到候选栏时也全部可滑到（只排可见的几个）。
            displayCandidates = s.candidates
            displayComments = s.comments

            hasAnyMore = s.hasMore || s.candidates.size > 1
            showLeftIcon = false
            displayAssociation = s.associationCandidates.take(PredictionManager.MAX_ASSOCIATION_COUNT)
        }
        is CandidateBarState.AssociationOnly -> {
            displayCandidates = emptyList()
            // 展开时和打字候选一样：栏里能放几个放几个，展开页从放不下的那个接着排（用户 11-03：只显示一个「除」）。
            displayAssociation = s.candidates.take(maxOf(PredictionManager.MAX_ASSOCIATION_COUNT, s.highlightIndex + 1))
            hasAnyMore = s.hasMore
            showLeftIcon = false
            displayComments = s.comments
        }
        is CandidateBarState.EnglishCandidates -> {
            displayCandidates = s.candidates.take(20)
            displayComments = s.comments
            displayAssociation = emptyList()
            hasAnyMore = false
            showLeftIcon = false
        }
        is CandidateBarState.ClipboardDisplay -> {
            displayCandidates = s.candidates.take(20)
            displayComments = emptyList()
            displayAssociation = emptyList()
            hasAnyMore = false
            showLeftIcon = true
        }
        is CandidateBarState.Calculator -> {
            displayCandidates = s.candidates.take(20)
            displayComments = s.comments
            displayAssociation = emptyList()
            hasAnyMore = false
            showLeftIcon = false
        }
    }
    showInputTextRow = when (page) {
        is KeyboardPage.Overlay -> page.route !is OverlayRoute.Clipboard
        else -> true
    }

    val associationHighlight = (state as? CandidateBarState.AssociationOnly)?.highlightIndex
        ?.takeIf { it in displayAssociation.indices }
    // 换了一组候选回到最前；「下一项」移动联想高亮时，高亮已完整露出就不滚，移出栏外才滚到刚好露出，
    // 和打字候选同一规矩（用户 10-30：原来每按一下都把高亮滚到最左，像在翻页，看着永远是第一个）。
    // 纯联想态栏里只有联想词，联想序号就是 LazyRow 的序号。
    val associationSpacingPx = with(density) { 4.dp.roundToPx() }
    val favoriteMatches = (state as? CandidateBarState.AssociationOnly)?.favoriteMatches.orEmpty()
    LaunchedEffect(displayCandidates, displayAssociation, associationHighlight, favoriteMatches) {
        if (associationHighlight == null) candidateListState.scrollToItem(0)
        else candidateListState.revealItem(associationHighlight, associationSpacingPx)
    }

    // Keep this animation outside the conditional button branches so changing pages
    // does not discard the previous angle and jump directly to the destination.
    val expansionRotation by animateFloatAsState(
        targetValue = if (candidatePageExpanded) -180f else 0f,
        animationSpec = tween(200, easing = FastOutSlowInEasing), label = "candidateExpansion",
    )
    val existingPreedit = (state as? CandidateBarState.ChineseCandidates)?.let {
        it.preeditText.ifEmpty { it.inputText }
    }.orEmpty()
    val preeditText = if (glidePreviewText.isEmpty()) existingPreedit else
        listOf(existingPreedit, glidePreviewText).filter { it.isNotBlank() }.joinToString(" ")
    val previewPrefs = LocalKeyboardInputPreferences.current
    // 编码只显示在选中的一处：显示在输入框时不再另浮气泡；关闭编码预览后若开启「展开候选时显示编码」，仅展开候选时显示。
    val showPreedit = showPreeditPreview && showInputTextRow && preeditText.isNotEmpty() &&
        previewPrefs.showsPreeditInCandidateBar(candidatePageExpanded)
    // 分体时工具栏和候选栏也分到中缝两侧；剪贴板预览与自动填充建议仍是整条。
    // 编码预览浮在栏上方，不受中缝裁剪影响。
    val splitGap = LocalSplitKeyboardGap.current
    val splitGapX = splitGap?.gapX()?.takeIf {
        state !is CandidateBarState.ClipboardDisplay && inlineSuggestions.isEmpty()
    }
    var barOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var barTopInWindow by remember { mutableStateOf<Float?>(null) }
    var barWidthPx by remember { mutableStateOf(0) }
    var preeditBubbleTopInWindow by remember { mutableStateOf<Float?>(null) }
    // 根布局坐标：Shift 拖线和候选位置都用这个坐标系。
    val dragSpace = LocalKeyDragSpace.current
    var barDragOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    SideEffect { splitGap?.reportBarTop(if (splitGapX != null) barTopInWindow else null) }
    DisposableEffect(splitGap) { onDispose { splitGap?.reportBarTop(null) } }

    // 候选栏内极简小行（PREEDIT_STYLE_LINE）：44dp 候选栏高度不变，顶部留出一条极简小字显示编码与纠错读音。
    val topLineHeight = (44.dp - maxOf(candidateItemHeight(candidateTextSize.sp), TOP_LINE_MIN_ROW)).coerceAtMost(TOP_LINE_MAX)
    val topLineFits = topLineHeight >= TOP_LINE_MIN
    val topLineMode = showPreeditPreview && previewPrefs.usesPreeditOnTopLine(candidatePageExpanded) && topLineFits && showInputTextRow && floatingPreeditEditor == null &&
        (state is CandidateBarState.ChineseCandidates || state is CandidateBarState.AssociationOnly)
    val candidateRowHeight = if (topLineMode) 44.dp - topLineHeight else 44.dp
    val cardTopCorner = LocalKeyboardCardTopCorner.current
    val toolbarDragSession = LocalFloatingKeyboardDrag.current
    val floatingLiveShift = LocalFloatingKeyboardLiveShift.current
    val toolbarInlineEditor = LocalInlineQuickActionEditor.current
    var toolbarScrollable by remember { mutableStateOf(false) }
    SideEffect {
        if (state !is CandidateBarState.Idle || inlineSuggestions.isNotEmpty() || splitGapX != null) {
            toolbarScrollable = false
        }
    }
    val toolbarHaloKey = remember(page, state, candidatePageExpanded, toolbarActions) {
        var bits = 0L
        for (i in toolbarActions.indices) {
            if (i < 63 && toolbarActions[i].active) bits = bits or (1L shl i)
        }
        Triple(page, state, bits xor (if (candidatePageExpanded) Long.MIN_VALUE else 0L))
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (state is CandidateBarState.ClipboardDisplay) Modifier.heightIn(min = 44.dp)
                else Modifier.height(44.dp))
            .floatingToolbarDrag(
                session = toolbarDragSession,
                enabled = state is CandidateBarState.Idle &&
                    LocalClipboardPanelExpansion.current == null &&
                    toolbarInlineEditor?.dragging == null && !toolbarScrollable,
            )
            .onGloballyPositioned {
                // 拖动中悬浮卡片仅在 layout 阶段位移；减去当前 shift 得到静止基准原点，
                // 供编码框在 layout 阶段叠加实时 shift 逐帧跟随。
                barOrigin = it.positionInWindow() - (floatingLiveShift?.invoke() ?: Offset.Zero)
                barTopInWindow = barOrigin.y
                barWidthPx = it.size.width
                barDragOrigin = dragSpace.point(it)
            }
            .shiftDragOverlay({ barDragOrigin }, protectedVisuals.accentColor, protectedVisuals.isDarkTheme)
            .clipSplitGapColumn(splitGapX, splitGap) { barOrigin }
            .background(if (glassEnabled && protectedVisuals.backgroundColor == Color.Transparent) Color.Transparent else protectedVisuals.backgroundColor)
            .then(if (stripBoost > 0f) Modifier.glassStripBoost(stripBoost) else Modifier)
            // Glass rails inherit the keyboard background; only individual controls get a material.
            // 描边的上两角跟键盘卡片同一圆角，否则直角描边在卡片圆角处被切掉（用户 10-31）。
            .then(if (glassEnabled) Modifier else Modifier.visualMaterial(VisualStyles.current, cardTopCorner,
                level = if (state is CandidateBarState.Idle) com.kingzcheung.xime.ui.theme.MaterialLevel.FLOATING
                    else com.kingzcheung.xime.ui.theme.MaterialLevel.BASE, bottomRadius = 0.dp))
            .padding(horizontal = horizontalPadding)
            // 玻璃太薄时字和图标垫反色光晕，宿主是黑是白都看得清（用户 10-31 黑色背景截图）。
            .glassTextHalo(textSurface?.halo, invalidationKey = toolbarHaloKey),
        verticalArrangement = if (topLineMode) Arrangement.Top else Arrangement.Center,
    ) {
        val activeGlideRanges = remember(preeditText, existingPreedit, glidePreviewText, isGlidePreview, glideUnderlineRanges, glideBaselinePreedit) {
            resolvePreeditGlideRanges(preeditText, existingPreedit, glidePreviewText, isGlidePreview, glideUnderlineRanges, glideBaselinePreedit)
        }
        val highlighted = (state as? CandidateBarState.ChineseCandidates)?.let { it.candidates.getOrNull(it.highlightIndex) }
        val corrected = highlighted?.let { LocalPreeditLineCorrections.current[it] }.orEmpty()
        val dockedPreeditMode = previewPrefs.usesPreeditDocked(candidatePageExpanded) ||
            (previewPrefs.usesPreeditOnTopLine(candidatePageExpanded) && !topLineMode)
        val floatingEditorActive = floatingPreeditEditor != null
        val preeditBubbleShown = (showPreedit && !topLineMode) || floatingEditorActive
        val preeditBubbleSurface = visuals.preeditBackgroundColor
            .takeUnless { it == Color.Unspecified || it.alpha == 0f } ?: themeSurface
        val dockedSkin = LocalDockedPreeditSkin.current
        val dockedSurfaceFallback = dockedSkin.candidateBarBgColor.takeIf { it.alpha > 0.01f }
            ?: dockedSkin.keyboardBgColor.takeUnless { it == Color.Unspecified }
            ?: themeSurface
        val preeditBand = LocalDockedPreeditBand.current
        if (preeditBand != null) {
            val bandModel = if (!preeditBubbleShown) null else DockedPreeditBandModel(
                text = preeditText,
                visuals = protectedVisuals,
                onEdit = onEditPreedit,
                bubbleColor = floatingPreeditColor(preeditBubbleSurface, visuals.preeditBackgroundColor),
                underlineRanges = activeGlideRanges,
                floatingEditor = if (floatingEditorActive) floatingPreeditEditor else null,
                docked = dockedPreeditMode,
                dockedSurfaceFallback = dockedSurfaceFallback,
                correctedText = corrected,
                correctionFullScheme = LocalCorrectionFullScheme.current,
                sentenceSelectionState = LocalSentenceSelection.current,
                syllableHighlightState = LocalPreeditSyllableHighlight.current,
                candidateBarScale = LocalCandidateBarScale.current,
                barLeftPx = barOrigin.x.roundToInt(),
                barTopPx = barOrigin.y.roundToInt(),
                barWidthPx = barWidthPx,
                stripBoost = stripBoost,
                liveShiftPx = floatingLiveShift ?: { Offset.Zero },
            )
            SideEffect {
                preeditBand.model.value = bandModel
                if (bandModel == null) preeditBand.updateTouchBounds(null)
            }
            DisposableEffect(preeditBand) {
                onDispose { preeditBand.clear() }
            }
            DisposableEffect(Unit) {
                onDispose { preeditBubbleTopInWindow = null }
            }
        } else {
            PreeditBubbleHost(preeditBubbleShown) { hidden ->
                PreeditPreview(
                    text = preeditText,
                    visuals = protectedVisuals,
                    onEdit = onEditPreedit,
                    bubbleColor = floatingPreeditColor(preeditBubbleSurface, visuals.preeditBackgroundColor),
                    hidden = hidden,
                    underlineRanges = activeGlideRanges,
                    floatingEditor = if (floatingEditorActive) floatingPreeditEditor else null,
                    onBubbleTopInWindow = { top -> preeditBubbleTopInWindow = top },
                    docked = dockedPreeditMode,
                    dockedSurfaceFallback = dockedSurfaceFallback,
                    correctedText = corrected,
                    barLeftPx = barOrigin.x.roundToInt(),
                    barTopPx = barOrigin.y.roundToInt(),
                    barWidthPx = barWidthPx,
                    stripBoost = stripBoost,
                )
            }
        }
        val avoidTopInWindow = when {
            preeditBubbleShown -> (preeditBand?.bubbleTopInWindow?.value ?: preeditBubbleTopInWindow)
                ?: barTopInWindow?.minus(with(LocalDensity.current) { 46.dp.toPx() })
            showPreedit && topLineMode -> barTopInWindow
            else -> null
        }
        if (topLineMode) {
            val inlineDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
            val inlineCfg = studioConfig.activeDockedPreedit()
            val lineColor = inlineCfg.textArgbFor(inlineDark)?.let(::Color)
                ?: protectedVisuals.textColor.copy(alpha = 0.75f)
            val lineScale = inlineCfg.textScale ?: studioTypo.preeditTextScale ?: 1f
            val lineSize = with(LocalDensity.current) { minOf((topLineHeight * 0.8f).toSp().value, 11f * LocalCandidateSizeFactor.current * lineScale) }.sp
            val lineTap = remember { PreeditTapPoint() }
            val lineSlop = with(LocalDensity.current) { PreeditTapSlop.toPx() }
            val topLineAlign = when (inlineCfg.normalizedAlign()) {
                com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_CENTER -> Alignment.BottomCenter
                com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_RIGHT -> Alignment.BottomEnd
                else -> Alignment.BottomStart
            }
            val lineShownText = remember(preeditText) { com.kingzcheung.xime.rime.pinyinPreviewText(preeditText) }
            Box(Modifier.fillMaxWidth().height(topLineHeight)
                .then(if (showPreedit && onEditPreedit != null) lineTap.record().clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "编辑拼音",
                    onClick = { onEditPreedit(lineTap.lettersBefore(lineSlop)) },
                ) else Modifier)
                .padding(horizontal = 4.dp).testTag("preedit-line"), contentAlignment = topLineAlign) {
                if (showPreedit) {
                    var lineLayout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
                    val lineSelHighlight = LocalPreeditSyllableHighlight.current.value
                    val lineSelRange = preeditSelectionRange(
                        text = lineShownText,
                        owner = LocalSentenceSelection.current.value ?: lineSelHighlight?.sentenceOwner,
                        syllableTokenIndex = lineSelHighlight?.syllableTokenIndex,
                        sentenceSubToken = lineSelHighlight?.sentenceSubToken,
                    )
                    val lineSelFill = candidateSentenceSelectionFill(protectedVisuals.accentColor, protectedVisuals.isDarkTheme)
                    Text(
                        if (corrected.isNotEmpty()) applyUnderlineRanges(
                            preeditErrorAnnotatedString(lineShownText, corrected, LocalCorrectionFullScheme.current),
                            activeGlideRanges,
                        ) else applyUnderlineRanges(AnnotatedString(lineShownText), activeGlideRanges),
                        color = lineColor, fontSize = lineSize, lineHeight = lineSize, maxLines = 1,
                        overflow = TextOverflow.StartEllipsis, softWrap = false,
                        onTextLayout = { lineLayout = it; lineTap.layout(it) },
                        modifier = lineTap.textModifier()
                            .drawSentenceSelectionBehind({ lineLayout }, lineSelRange, lineSelFill)
                            .testTag(if (corrected.isNotEmpty()) "preedit-line-correction" else "preedit-line-text"))
                }
            }
        }

        val rowDensity = LocalDensity.current
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    when {
                        topLineMode -> Modifier.height(candidateRowHeight)
                        state !is CandidateBarState.ClipboardDisplay -> Modifier.fillMaxHeight()
                        else -> Modifier
                    },
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
        // 用 BoxWithConstraints 同步拿到当前宽度，消除悬浮切回全键盘、进入键盘调节时首帧 width=0dp 导致的左侧图标左右抖动。
        val toolbarRowWidth = maxWidth
        // 空闲工具栏：左侧菜单/返回、中间各工具与右侧编辑/保存/收起全行严格等宽均分（分体时扣除中缝），
        // 消除手机端首尾间距比中间窄一截的视觉不齐。
        // 联想态不放收起键盘按钮，最右只有展开按钮（用户 11-02）。
        val idleEditor = LocalInlineQuickActionEditor.current
        val hasIdleTrailing = (idleEditor?.active == true && callbacks.onSaveQuickActions != null) ||
            (page is KeyboardPage.Overlay && page.route is OverlayRoute.Menu && callbacks.onEditQuickActions != null) ||
            callbacks.onHideKeyboard != null
        val idleEqualToolbar = state is CandidateBarState.Idle && inlineSuggestions.isEmpty() && toolbarRowWidth > 0.dp
        val idleToolbarCell = if (idleEqualToolbar) {
            val gap = splitGapX?.let { (l, r) -> with(rowDensity) { (r - l).toDp() } } ?: 0.dp
            val fixed = (if (hasIdleTrailing) 1 else 0) + (if (showLeftIcon) 1 else 0)
            // 两端固定按钮始终保持 40.dp（仅在极窄悬浮小窗放不下时收窄至 36.dp），不再随中间图标数量或宽度漂移。
            ((toolbarRowWidth - gap) / (toolbarActions.size + fixed).coerceAtLeast(1)).coerceIn(36.dp, 40.dp)
        } else null
        // 打字时两端「<」「^」用和空闲工具栏同样宽的格子：宽屏下同样变成胶囊（用户 10-20）。
        val edgeStyle = LocalEdgeButtonStyle.current
        val edgeSlot = if (edgeStyle == EdgeButtonStyle.CIRCLE || toolbarRowWidth <= 0.dp) null else {
            val gap = splitGapX?.let { (l, r) -> with(rowDensity) { (r - l).toDp() } } ?: 0.dp
            val baseSlot = maxOf((toolbarRowWidth - 8.dp - gap) / (toolbarActions.size + 2).coerceAtLeast(1), 36.dp)
            // 手机（含横屏）和平板竖屏都保持正圆；候选栏宽过 940dp 才开始拉长，到 1400dp（平板横屏）
            // 拉到最宽 52dp（用户 10-21：原来手机上就开始拉，太早）。悬浮小窗格子窄时照旧缩小的圆。
            val stretch = ((toolbarRowWidth - EDGE_STRETCH_START) / (EDGE_STRETCH_FULL - EDGE_STRETCH_START)).coerceIn(0f, 1f)
            if (baseSlot < 44.dp) baseSlot else 44.dp + 20.dp * stretch
        }
        // 同心：胶囊圆角 = 键盘卡片圆角 - 胶囊离栏边的距离（上下各 6dp），和卡片四角同心。
        val edgeCorner = if (edgeStyle == EdgeButtonStyle.CONCENTRIC) FloatingKeyboardCardCorner - 6.dp else null
        // 同步实际渲染字色、强调色与可用宽度给自动填充建议请求（对齐上游 origin/main），
        // 避免皮肤/毛玻璃/深浅底反色时标题与底色撞色或宽度估算过窄。
        val autofillTextArgb = protectedVisuals.textColor.takeIf { it.isSpecified }?.toArgb() ?: 0
        val autofillAccentArgb = protectedVisuals.accentColor.takeIf { it.isSpecified }?.toArgb() ?: 0
        val autofillRoomPx = with(rowDensity) {
            (toolbarRowWidth - (edgeSlot ?: 40.dp) * 2 - 16.dp).roundToPx()
        }
        SideEffect {
            com.kingzcheung.xime.service.InlineSuggestionViews.textColorArgb = autofillTextArgb
            com.kingzcheung.xime.service.InlineSuggestionViews.accentColorArgb = autofillAccentArgb
            if (autofillRoomPx > 0) com.kingzcheung.xime.service.InlineSuggestionViews.chipMaxWidthPx = autofillRoomPx
        }
        if (state is CandidateBarState.ClipboardDisplay) {
            ClipboardPreviewBar(state.candidates, protectedVisuals, callbacks, iconButtonContainer, state.image,
                extractedCount = state.extractedCount, dualItems = state.dualItems,
                edgeSlot = edgeSlot, edgeCorner = edgeCorner)
            return@BoxWithConstraints
        }
        val toolbarSlot = idleToolbarCell
        androidx.compose.runtime.CompositionLocalProvider(
            LocalCandidateRowHeight provides candidateRowHeight,
            LocalCandidateItemTouchHeight provides candidateRowHeight,
            LocalSentenceMagnifierAvoidTop provides avoidTopInWindow,
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    when {
                        topLineMode -> Modifier.height(candidateRowHeight)
                        state !is CandidateBarState.ClipboardDisplay -> Modifier.fillMaxHeight()
                        else -> Modifier
                    },
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showCompositionCancel && strokeFilterLabel.isNotEmpty()) {
                val formattedStroke = when {
                    strokeFilterLabel.length <= 2 -> strokeFilterLabel
                    strokeFilterLabel.length <= 4 -> strokeFilterLabel.chunked(2).joinToString("\n")
                    strokeFilterLabel.length <= 6 -> strokeFilterLabel.chunked(3).joinToString("\n")
                    else -> ("…" + strokeFilterLabel.takeLast(5)).chunked(3).joinToString("\n")
                }
                val strokeFontSize = when {
                    strokeFilterLabel.length <= 1 -> 14.sp
                    strokeFilterLabel.length == 2 -> 11.sp
                    strokeFilterLabel.length <= 4 -> 9.5.sp
                    else -> 9.sp
                }
                val strokeLineHeight = if (strokeFilterLabel.length <= 2) strokeFontSize else (strokeFontSize.value + 1f).sp
                KeyboardToolbarButton({ callbacks.onCancelInput?.invoke() }, edgePressedFill,
                    slotWidth = edgeSlot,
                    restingFill = protectedVisuals.accentColor.copy(alpha = 0.14f),
                    cornerRadius = edgeCorner, continuousPill = true,
                    pressedFill = protectedVisuals.accentColor.copy(alpha = 0.24f)) {
                    Text(
                        formattedStroke,
                        color = protectedVisuals.accentColor,
                        fontSize = strokeFontSize,
                        lineHeight = strokeLineHeight,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = 2,
                        softWrap = false,
                        style = androidx.compose.ui.text.TextStyle(
                            platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(4.dp).fillMaxHeight().candidateGapTaps())
            } else if (showCompositionCancel && closesAssociation && associationCancelCross) {
                KeyboardToolbarButton({ callbacks.onCancelInput?.invoke() }, edgePressedFill,
                    modifier = Modifier.testTag("association-cancel-cross"), restingFill = edgeButtonFill,
                    slotWidth = edgeSlot, cornerRadius = edgeCorner, continuousPill = true,
                    pressedFill = edgePressedFill) {
                    Icon(Icons.Outlined.HighlightOff, contentDescription = "关闭联想",
                        tint = iconButtonTint, modifier = Modifier.size(22.dp * LocalCandidateSizeFactor.current))
                }
                // 这 4dp 铺满栏高、自己接点按，免得点在第一个候选左边被这个键放大的触摸范围接走（#274）。
                Spacer(Modifier.width(4.dp).fillMaxHeight().candidateGapTaps())
            } else if (showCompositionCancel) {
                KeyboardBackButton({ callbacks.onCancelInput?.invoke() }, edgePressedFill, iconButtonTint,
                    label = if (closesAssociation) "关闭联想" else "取消输入",
                    modifier = if (closesAssociation) Modifier.testTag("association-cancel") else Modifier,
                    restingFill = edgeButtonFill, slotWidth = edgeSlot, cornerRadius = edgeCorner, continuousPill = true,
                    pressedFill = edgePressedFill)
                // 同上：点在「<」和第一个候选之间算点候选，不算取消输入（#274）。
                Spacer(Modifier.width(4.dp).fillMaxHeight().candidateGapTaps())
            }
            if (showLeftIcon) {
                when (state) {
                    is CandidateBarState.Idle -> {
                        val panelHasToolbarBack = page is KeyboardPage.Overlay &&
                            (page.route is OverlayRoute.Menu || page.route is OverlayRoute.SchemaList || page.route is OverlayRoute.Edit ||
                                page.route is OverlayRoute.SkinPicker ||
                                page.route is OverlayRoute.Emoji || page.route is OverlayRoute.Clipboard ||
                                page.route is OverlayRoute.SplitWords || page.route is OverlayRoute.ToolPanel ||
                                page.route is OverlayRoute.Ocr)
                        val showToolbarBack = (page is KeyboardPage.Main && page.type == MainType.HANDWRITING || panelHasToolbarBack) && callbacks.onBack != null
                        val showToolbarBackState = rememberUpdatedState(showToolbarBack)
                        KeyboardToolbarButton(
                            onClick = { if (showToolbarBackState.value) callbacks.onBack?.invoke() else callbacks.onLogoClick?.invoke() },
                            background = iconButtonContainer,
                            modifier = Modifier.testTag("toolbar-leading"),
                            slotWidth = toolbarSlot,
                        ) {
                            if (showToolbarBack) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "返回",
                                    tint = iconButtonTint,
                                    modifier = Modifier.size(24.dp),
                                )
                            } else {
                                val hasSettingsAlert = LocalToolbarSettingsBadge.current
                                CjToolbarBrandIcon(
                                    highlighted = hasSettingsAlert,
                                    tint = iconButtonTint,
                                    modifier = Modifier
                                        .size(22.dp * LocalCandidateSizeFactor.current)
                                        .semantics { contentDescription = if (hasSettingsAlert) "展开菜单（有新动态）" else "展开菜单" },
                                )
                            }
                        }
                        if (!idleEqualToolbar) Spacer(modifier = Modifier.width(4.dp))
                    }
                    is CandidateBarState.ClipboardDisplay -> {
                        Row(
                            modifier = Modifier.padding(end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "剪切板",
                                tint = protectedVisuals.accentColor,
                                modifier = Modifier.size(16.dp * LocalCandidateSizeFactor.current)
                            )
                        }
                    }
                    else -> {}
                }
            }

            if (inlineSuggestions.isNotEmpty()) {
                LazyRow(
                    // 占满配额：内容少时建议靠左、右侧留白到收起按钮（收起按钮
                    // 因此固定最右）；内容超出配额时占满并可横向滑动查看后续建议；
                    // clipToBounds：滑动时滑出边界的建议裁剪掉，避免与左侧 logo 重叠
                    modifier = Modifier
                        .weight(1f)
                        .clipToBounds(),
                    overscrollEffect = null,
                ) {
                    itemsIndexed(inlineSuggestions, key = { index, _ -> index }) { _, suggestion ->
                        Box(modifier = Modifier.fillMaxHeight()) {
                            InlineSuggestionView(
                                suggestion = suggestion,
                                modifier = Modifier.fillMaxHeight(),
                                maxWidthPx = autofillRoomPx.coerceAtLeast(0),
                            )
                            // 每条尾部 1dp 分隔线：条目之间为间隔，最后一条的尾线
                            // 同时充当与候选词区的分界（与旧平铺布局视觉一致）
                            InlineSuggestionDivider(
                                modifier = Modifier.align(Alignment.CenterEnd),
                                color = protectedVisuals.dividerColor,
                            )
                        }
                    }
                }
            }

            if (state is CandidateBarState.ChineseCandidates ||
                (splitGapX != null && state !is CandidateBarState.Idle) ||
                (candidatePageExpanded && state is CandidateBarState.AssociationOnly && (state.hasMore || strokeFilterLabel.isNotEmpty()))) {
                val previewAssociations = isGlidePreview && state is CandidateBarState.AssociationOnly
                val stripCallbacks = if (isGlidePreview) callbacks.copy(
                    onVisibleCandidatesChanged = null,
                    onVisibleAssociationsChanged = null,
                    onCandidateSelect = if (previewAssociations) { index -> callbacks.onAssociationSelect?.invoke(index); Unit }
                        else callbacks.onCandidateSelect,
                ) else callbacks
                FixedCandidateStrip(
                    candidates = if (previewAssociations) displayAssociation else displayCandidates,
                    associations = if (previewAssociations) emptyList() else displayAssociation,
                    comments = displayComments,
                    visuals = protectedVisuals, callbacks = stripCallbacks,
                    fontSize = candidateTextSize.sp,
                    // 铺满栏高：候选上下的留白、候选之间的空隙点下去也算点最近的候选（#274）。
                    modifier = Modifier.weight(1f).fillMaxHeight().candidateGapTaps(),
                    commentMode = commentsAllowed,
                    commentsAreGlosses = commentsAreGlosses && state is CandidateBarState.ChineseCandidates,
                    highlightIndex = when (state) {
                        is CandidateBarState.ChineseCandidates -> state.highlightIndex
                        is CandidateBarState.AssociationOnly -> state.highlightIndex
                        else -> -1
                    },
                    showNumberLabels = showNumberLabels,
                    gapWindowX = splitGapX,
                    scrollable = state is CandidateBarState.ChineseCandidates && !isGlidePreview && !candidatePageExpanded,
                    onUserScroll = callbacks.onCandidateStripScrolled,
                    onNearEnd = callbacks.onCandidateStripNearEnd,
                    scrollKey = (state as? CandidateBarState.ChineseCandidates)?.let { it.inputText to it.candidates.firstOrNull() },
                    itemPadding = candidateItemPadding,
                    cachedTextWidths = candidateWidths,
                )
            } else if (state !is CandidateBarState.Idle) BoxWithConstraints(Modifier.weight(1f)) {
                val showComments = candidateCommentsVisible(maxWidth.value, density.fontScale,
                    candidateTextSize.toFloat(), commentsAllowed)
                val showDividers = candidateDividersShown(4.dp, candidateItemPadding)
                val itemDividerColor = candidateDividerColor(protectedVisuals.textColor)
                LazyRow(
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                    state = candidateListState,
                    flingBehavior = rememberCandidateFlingBehavior(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    overscrollEffect = null,
                ) {
                    itemsIndexed(displayCandidates, key = { index, _ -> index }) { index, candidate ->
                        CandidateItem(
                            text = com.kingzcheung.xime.settings.PhraseLineBreaks.shown(candidate),
                            index = index,
                            onClick = { callbacks.onCandidateSelect(index) },
                            onLongClick = if (callbacks.onCandidateLongPress != null) {
                                { callbacks.onCandidateLongPress(index) }
                            } else null,
                            textColor = protectedVisuals.textColor,
                            comment = if (showComments) {
                                when (val s = state) {
                                    is CandidateBarState.ChineseCandidates -> s.comments.getOrElse(index) { "" }
                                    is CandidateBarState.EnglishCandidates -> s.comments.getOrElse(index) { "" }
                                    else -> ""
                                }
                            } else "",
                            isSelected = index == 0,
                            accentColor = protectedVisuals.accentColor,
                            selectedTextColor = protectedVisuals.selectedTextColor,
                            isDarkTheme = protectedVisuals.isDarkTheme,
                            opaqueComment = protectedVisuals.opaqueComments,
                            textShadow = protectedVisuals.textShadow,
                            fontSize = candidateTextSize.sp,
                            candidateFontFamily = candidateFontFamily,
                            commentFontFamily = commentFontFamily,
                            learned = state is CandidateBarState.ChineseCandidates && candidate in LocalLearnedCandidates.current,
                            correction = if (showComments && state is CandidateBarState.ChineseCandidates) LocalCorrectedCandidates.current[candidate].orEmpty() else "",
                            modifier = if (showDividers && index > 0) Modifier.candidateLeadingDivider(itemDividerColor,
                                4.dp, candidateTextSize.sp) else Modifier,
                            horizontalPadding = candidateItemPadding,
                        )
                    }

                    // 仅当左侧存在打字候选时才需要分隔线；纯联想态（无打字候选）下
                    // 该竖线会孤悬列表最左缘，属多余元素。
                    // 注意：分隔线在条件内，联想词 items 必须在条件外——纯联想态
                    // displayCandidates 为空，若一并包进条件会导致联想词整个不渲染。
                    if (displayCandidates.isNotEmpty() && displayAssociation.isNotEmpty()) {
                        item(key = "divider") {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(20.dp)
                                    .background(protectedVisuals.dividerColor.copy(alpha = 0.5f))
                                    .padding(horizontal = 4.dp)
                            )
                        }
                    }

                    if (favoriteMatches.isNotEmpty()) {
                        itemsIndexed(favoriteMatches, key = { _, m -> "fav-${m.id}-${m.matchedToken}" }) { _, match ->
                            FavoriteTriggerCapsule(
                                match = match,
                                visuals = protectedVisuals,
                                fontSize = (candidateTextSize - 1f).coerceIn(12f, 15f).sp,
                                onClick = { callbacks.onFavoriteMatchSelect?.invoke(match) },
                            )
                        }
                    }

                    itemsIndexed(displayAssociation, key = { index, _ -> "assoc-$index" }) { index, candidate ->
                        val assocState = state as? CandidateBarState.AssociationOnly
                        val shownText = candidateNumberedText(candidate, index, showNumberLabels && assocState != null)
                        val prefixOffset = shownText.length - candidate.length
                        val enCorrectionDiffs = LocalEnglishCorrectionDiffs.current[candidate].orEmpty()
                            .map { it + prefixOffset }
                        CandidateItem(
                            text = shownText,
                            index = -1,
                            onClick = { callbacks.onAssociationSelect?.invoke(index) },
                            onLongClick = if (assocState != null) {
                                callbacks.onCandidateLongPress?.let { action -> { action(index) } }
                            } else null,
                            textColor = protectedVisuals.textColor,
                            comment = if (showComments) displayComments.getOrElse(index) { "" } else "",
                            isSelected = assocState?.highlightIndex == index,
                            accentColor = protectedVisuals.accentColor,
                            selectedTextColor = protectedVisuals.selectedTextColor,
                            isDarkTheme = protectedVisuals.isDarkTheme,
                            opaqueComment = protectedVisuals.opaqueComments,
                            textShadow = protectedVisuals.textShadow,
                            fontSize = candidateTextSize.sp,
                            candidateFontFamily = candidateFontFamily,
                            commentFontFamily = commentFontFamily,
                            modifier = Modifier.testTag("bar-association:$index").then(
                                if (showDividers && index > 0) Modifier.candidateLeadingDivider(itemDividerColor,
                                    4.dp, candidateTextSize.sp) else Modifier),
                            horizontalPadding = candidateItemPadding,
                            correctionDiffIndices = enCorrectionDiffs,
                            accessibilityStateDescription = if (
                                assocState?.autoCorrectHighlightWord != null &&
                                assocState.highlightIndex == index
                            ) "按空格替换为 $candidate" else null,
                        )
                    }
                }
            }

            if (state !is CandidateBarState.Idle) Spacer(modifier = Modifier.width(8.dp))

            when {
                state is CandidateBarState.Idle -> {
                    // 显示内联建议时隐藏工具栏按钮区，把宽度让给建议；logo 与
                    // 收起按钮保留，退格回到 idle 时的状态感知不变
                    if (inlineSuggestions.isEmpty() && splitGapX != null) {
                        // 分体：图标按两侧宽度比例分到中缝左右，各自整格可点。
                        val editor = LocalInlineQuickActionEditor.current
                        val amplitudeReader: () -> Float = voiceAmplitudeProvider ?: { voiceAmplitude }
                        SplitGapRow(splitGapX, Modifier.weight(1f).fillMaxHeight().onGloballyPositioned {
                            editor?.toolbarArea = it.boundsInRoot()
                        }, left = { leftWidth, rightWidth ->
                            ToolbarHalf(toolbarActions, protectedVisuals, iconButtonTint, voiceAmplitude, voiceRecognitionState,
                                leftWidth, rightWidth, rightSide = false, slotWidth = toolbarSlot, amplitudeProvider = amplitudeReader,
                                voiceModelLoading = voiceModelLoading)
                        }, right = { leftWidth, rightWidth ->
                            ToolbarHalf(toolbarActions, protectedVisuals, iconButtonTint, voiceAmplitude, voiceRecognitionState,
                                leftWidth, rightWidth, rightSide = true, slotWidth = toolbarSlot, amplitudeProvider = amplitudeReader,
                                voiceModelLoading = voiceModelLoading)
                        })
                    } else if (inlineSuggestions.isEmpty()) {
                        val editor = LocalInlineQuickActionEditor.current
                        val amplitudeReader: () -> Float = voiceAmplitudeProvider ?: { voiceAmplitude }
                        ReorderableToolbar(toolbarActions,
                            modifier = Modifier.weight(1f).onGloballyPositioned {
                                editor?.toolbarArea = it.boundsInRoot()
                            },
                            slotWidth = toolbarSlot,
                            onScrollableChange = { toolbarScrollable = it }) { action ->
                            ToolbarActionButton(action, protectedVisuals, iconButtonTint, voiceAmplitude, voiceRecognitionState,
                                allowLongClick = !toolbarScrollable,
                                modifier = Modifier.fillMaxWidth(),
                                amplitudeProvider = amplitudeReader,
                                voiceModelLoading = voiceModelLoading)
                        }
                    }

                    val editor = LocalInlineQuickActionEditor.current
                    if (editor?.active == true && callbacks.onSaveQuickActions != null) {
                        if (!idleEqualToolbar) Spacer(modifier = Modifier.width(4.dp))
                        KeyboardToolbarButton(callbacks.onSaveQuickActions, iconButtonContainer,
                            modifier = Modifier.testTag("toolbar-save").onGloballyPositioned {
                                editor.saveBounds = it.boundsInRoot()
                            }, slotWidth = toolbarSlot) {
                            Icon(Icons.Default.Check, contentDescription = "保存排列", tint = iconButtonTint,
                                modifier = Modifier.size(24.dp))
                        }
                    } else if (page is KeyboardPage.Overlay && page.route is OverlayRoute.Menu &&
                        callbacks.onEditQuickActions != null) {
                        if (!idleEqualToolbar) Spacer(modifier = Modifier.width(4.dp))
                        KeyboardToolbarButton(callbacks.onEditQuickActions, iconButtonContainer,
                            modifier = Modifier.testTag("toolbar-edit").onGloballyPositioned {
                                editor?.editBounds = it.boundsInRoot()
                            }, slotWidth = toolbarSlot) {
                            Icon(Icons.Default.Edit, contentDescription = "编辑排列", tint = iconButtonTint,
                                modifier = Modifier.size(22.dp))
                        }
                    } else if (callbacks.onHideKeyboard != null) {
                        if (!idleEqualToolbar) Spacer(modifier = Modifier.width(4.dp))
                        HideKeyboardButton(callbacks.onHideKeyboard, iconButtonContainer, isVoiceSticky,
                            iconButtonTint, toolbarSlot)
                    }
                }
                !candidatePageExpanded && (displayAssociation.isNotEmpty() || favoriteMatches.isNotEmpty()) && callbacks.onClearAssociation != null && callbacks.onCancelInput == null &&
                    !(associationExpandAsCancel && closesAssociation && !isGlidePreview && strokeFilterLabel.isEmpty()) -> {
                    val clearInteractionSource = remember { MutableInteractionSource() }
                    val isClearPressed by clearInteractionSource.collectIsPressedAsState()

                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(protectedVisuals.dividerColor).padding(end = 1.dp)
                    )
                    Box(
                        modifier = Modifier
                            .width(30.dp)
                            .height(24.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (isClearPressed) (if (protectedVisuals.isDarkTheme) Color.White.copy(alpha = 0.15f) else Color.Black.copy(
                                    alpha = 0.1f
                                ))
                                else Color.Transparent
                            )
                            .clickable(
                                interactionSource = clearInteractionSource,
                                indication = null,
                                onClick = { callbacks.onClearAssociation() }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "清空",
                            color = if (isClearPressed) protectedVisuals.textColor.copy(alpha = 0.6f) else protectedVisuals.textColor,
                            fontSize = 11.sp
                        )
                    }
                }
            }
            // 候选栏右侧「辅」按钮（双拼辅助码与 Shift 共存，各布局含 17/18 键自定义布局统一由此进入）
            val trailingCancelsAssociation = associationExpandAsCancel && closesAssociation &&
                !candidatePageExpanded && !isGlidePreview && strokeFilterLabel.isEmpty() &&
                callbacks.onClearAssociation != null
            val showTrailingExpansion = state !is CandidateBarState.Idle &&
                (trailingCancelsAssociation || candidatePageExpanded || hasAnyMore || isGlidePreview)
            if (auxCodeShown && state !is CandidateBarState.Idle && callbacks.onToggleAuxCode != null) {
                AuxCodeBarChip(
                    opened = auxCodeOpen,
                    onClick = callbacks.onToggleAuxCode,
                    accentColor = protectedVisuals.accentColor,
                    textColor = protectedVisuals.textColor,
                    restingFill = edgeButtonFill,
                    cornerRadius = edgeCorner,
                    hasTrailingButton = showTrailingExpansion,
                )
            }
            // 打字时候选栏只放候选：亮着的开关（悬浮、繁体、全角等）只在空闲工具栏里显示，
            // 不再挤到候选右边（11-03：悬浮键盘里一直多一个蓝色悬浮按钮，候选只剩一个）。
            if (showTrailingExpansion) {
                if (trailingCancelsAssociation) {
                    KeyboardToolbarButton({ callbacks.onClearAssociation?.invoke() }, edgePressedFill,
                        modifier = Modifier.testTag("association-expand-cancel"), restingFill = edgeButtonFill,
                        slotWidth = edgeSlot, cornerRadius = edgeCorner, continuousPill = true,
                        pressedFill = edgePressedFill) {
                        Icon(Icons.Outlined.HighlightOff, contentDescription = "取消联想",
                            tint = iconButtonTint, modifier = Modifier.size(22.dp * LocalCandidateSizeFactor.current))
                    }
                } else {
                    val action = if (candidatePageExpanded) callbacks.onBack else callbacks.onShowMoreCandidates
                    action?.let {
                        if (isGlidePreview && !candidatePageExpanded && !hasAnyMore) {
                            Spacer(Modifier.width(edgeSlot ?: 40.dp))
                        } else {
                            CandidateExpansionButton(it, edgePressedFill, protectedVisuals.accentColor,
                                expanded = candidatePageExpanded, rotation = expansionRotation, restingFill = edgeButtonFill,
                                slotWidth = edgeSlot, cornerRadius = edgeCorner, continuousPill = true,
                                pressedFill = edgePressedFill)
                        }
                    }
                }
            }
        }
        }
        }
    }
}

/** 连续语音开关是否开启，供工具栏语音图标与菜单语音卡片同步展示「连续」状态。 */
internal val LocalVoiceContinuous = androidx.compose.runtime.staticCompositionLocalOf { false }

/** 收起键盘。 */
@Composable
private fun HideKeyboardButton(
    onHide: () -> Unit,
    background: Color,
    @Suppress("UNUSED_PARAMETER") isVoiceSticky: Boolean,
    tint: Color,
    slotWidth: androidx.compose.ui.unit.Dp?,
) {
    KeyboardToolbarButton(onHide, background, modifier = Modifier.testTag("toolbar-hide"), slotWidth = slotWidth) {
        Icon(Icons.Default.KeyboardArrowDown,
            contentDescription = "收起键盘",
            tint = tint, modifier = Modifier.size(24.dp * LocalCandidateSizeFactor.current))
    }
}

/**
 * 工具栏一格里的胶囊：随格宽向两边拉长（参照 Gboard 大屏），窄格退为圆。
 * 中间按钮的按下/开启底色、菜单与收起按钮的底色、拖动排序的外框共用这一尺寸。
 */
internal fun toolbarPillSize(slot: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.DpSize {
    // 高 32dp，在 44dp 的栏里上下各留 6dp；窄格（悬浮小窗）缩成圆，左右至少留 4dp，不压面板边框。
    val width = (slot - 12.dp).coerceIn(28.dp, 112.dp)
    return if (width > 40.dp) androidx.compose.ui.unit.DpSize(width, 32.dp)
        else androidx.compose.ui.unit.DpSize(minOf(width, 32.dp), minOf(width, 32.dp))
}

/** 通知根层键盘：工具栏剪贴板图标当前具备长按直达常用语能力时的坐标（用于首次 3 秒提醒气泡）。 */
internal val LocalToolbarClipboardLongPressAnchor = androidx.compose.runtime.staticCompositionLocalOf<((androidx.compose.ui.geometry.Rect) -> Unit)?> { null }

@Composable
internal fun ToolbarActionButton(
    action: ToolbarAction, visuals: CandidateBarVisuals, tint: Color,
    amplitude: Float, voiceState: RecognitionState,
    source: MutableInteractionSource = remember { MutableInteractionSource() },
    allowLongClick: Boolean = true,
    modifier: Modifier = Modifier,
    amplitudeProvider: (() -> Float)? = null,
    voiceModelLoading: Boolean = false,
) {
    val inlineEditor = LocalInlineQuickActionEditor.current
    val voiceActive = action.active && action.item.id == "voice"
    // 外圈（胶囊底色）固定，内圈只跟随实时音量；非听写状态不读取 amplitudeProvider，避免高频音量刷新重组整个候选栏。
    val voiceLevel by animateFloatAsState(
        if (voiceActive && voiceState == RecognitionState.LISTENING) microphoneLevel(amplitudeProvider?.invoke() ?: amplitude) else 0f,
        animationSpec = tween(100), label = "microphoneLevel")
    // 去掉按下亮底与 300ms 渐隐，仅保留开启态（面板打开 / 语音激活）的底色指示。
    val iconStateToggle = (action.item as? com.kingzcheung.xime.keyboard.ToolbarButtonItem.Builtin)?.button in
        com.kingzcheung.xime.keyboard.ToolbarButton.ICON_STATE_TOGGLES
    val showActiveFill = action.active && !iconStateToggle && !voiceActive
    val glassActiveFill = visuals.glassControlBackground?.takeIf { showActiveFill }?.let { fill ->
        val surface = fill.copy(alpha = 1f)
        if (textContrast(visuals.accentColor, surface) >= 3f) visuals.accentColor.copy(alpha = 1f) else tint.copy(alpha = 1f)
    }
    val iconTint = when {
        glassActiveFill != null -> if (glassActiveFill.luminance() > 0.5f) Color.Black else Color.White
        showActiveFill || voiceActive -> visuals.accentColor
        else -> tint
    }
    // 大屏参照 Gboard：整格都可点，按下/开启的底色是随格宽向两边拉长的胶囊；窄格仍是圆形。
    val listening = voiceActive && voiceState == RecognitionState.LISTENING
    // 液态玻璃：胶囊露出来时（开启常亮，按下随底色淡出）加按键同款细亮边；听写音量光圈不加。
    val liquidEdge = com.kingzcheung.xime.ui.theme.LiquidGlass.surfacesOn() && !voiceActive
    val pressMenu = action.pressMenu
    val pressMenuState = remember { ToolbarPressMenuState() }
    val pressMenuScope = rememberCoroutineScope()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val hapticContext = androidx.compose.ui.platform.LocalContext.current
    val currentPressMenu by rememberUpdatedState(pressMenu)
    val currentClick by rememberUpdatedState(action.onClick)
    val toolbarLongClick = action.onToolbarLongClick?.takeIf { allowLongClick }
    val toolbarLongClickWithBounds = action.onToolbarLongClickWithBounds?.takeIf { allowLongClick }
    val hasToolbarLongClick = toolbarLongClick != null || toolbarLongClickWithBounds != null
    val currentToolbarLongClick by rememberUpdatedState(toolbarLongClick)
    val currentToolbarLongClickWithBounds by rememberUpdatedState(toolbarLongClickWithBounds)
    var buttonBoundsInRoot by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val isDraggingSelf = inlineEditor?.dragging == action.item.id
    val isClipboardLongPressable = (action.item as? com.kingzcheung.xime.keyboard.ToolbarButtonItem.Builtin)?.button == com.kingzcheung.xime.keyboard.ToolbarButton.CLIPBOARD &&
        hasToolbarLongClick
    val reportClipboardAnchor = LocalToolbarClipboardLongPressAnchor.current
    if (reportClipboardAnchor != null && (action.item as? com.kingzcheung.xime.keyboard.ToolbarButtonItem.Builtin)?.button == com.kingzcheung.xime.keyboard.ToolbarButton.CLIPBOARD) {
        DisposableEffect(isClipboardLongPressable) {
            if (!isClipboardLongPressable) reportClipboardAnchor(androidx.compose.ui.geometry.Rect.Zero)
            onDispose { reportClipboardAnchor(androidx.compose.ui.geometry.Rect.Zero) }
        }
    }
    BoxWithConstraints(
        modifier.widthIn(min = 36.dp).height(40.dp).inlineQuickActionTarget(action.item.id)
            .then(if ((reportClipboardAnchor != null && isClipboardLongPressable) || toolbarLongClickWithBounds != null) {
                Modifier.onGloballyPositioned { coords ->
                    val bounds = coords.boundsInRoot()
                    buttonBoundsInRoot = bounds
                    if (reportClipboardAnchor != null && isClipboardLongPressable) {
                        reportClipboardAnchor(bounds)
                    }
                }
            } else Modifier)
            .then(if (isDraggingSelf) Modifier.graphicsLayer { alpha = 0f } else Modifier)
            // 语音激活全程统一画音量光圈（未进入 LISTENING 时 voiceLevel=0，避免先画 32dp 胶囊底再缩回 28dp 光圈造成瞬间放大缩小）。
            .then(if (voiceActive) Modifier.microphoneLevelHalo({ voiceLevel }, visuals.accentColor) else Modifier)
            .semantics {
                selected = action.active
                if (voiceActive) stateDescription = when {
                    voiceModelLoading -> com.kingzcheung.xime.speech.VOICE_MODEL_LOADING_NOTICE
                    voiceState == RecognitionState.PROCESSING -> "正在转录"
                    else -> "正在聆听，点击结束"
                }
            }
            .then(when {
                inlineEditor?.active == true -> Modifier
                pressMenu != null -> Modifier.toolbarPressMenu({ currentPressMenu }, pressMenuState, source, pressMenuScope,
                    onLongPress = { haptic.performKeyboardHaptic(hapticContext, androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress) },
                    onClick = { currentClick() })
                hasToolbarLongClick -> Modifier.tolerantClick(
                    showRipple = false,
                    interactionSource = source,
                    longPressTimeoutMillis = 260L,
                    cancelOnConsumed = true,
                    onLongClick = {
                        currentToolbarLongClickWithBounds?.invoke(buttonBoundsInRoot)
                            ?: currentToolbarLongClick?.invoke()
                    },
                    onClick = { currentClick() },
                )
                else -> Modifier.clickable(interactionSource = source, indication = null, onClick = action.onClick)
            }),
        contentAlignment = Alignment.Center,
    ) {
    if (pressMenu != null) ToolbarPressMenuPopup(pressMenuState)
    val pillFill = if (voiceActive) Color.Transparent else glassActiveFill ?: visuals.glassControlBackground?.let { fill ->
        if (showActiveFill) androidx.compose.ui.graphics.lerp(fill, visuals.accentColor, 0.18f).copy(alpha = fill.alpha)
        else Color.Transparent
    } ?: if (showActiveFill) visuals.accentColor.copy(alpha = 0.28f)
        else Color.Transparent
    val showContinuousTag = action.item.id == "voice" && LocalVoiceContinuous.current
    val pillSize = if (voiceActive) androidx.compose.ui.unit.DpSize(36.dp, 36.dp)
        else toolbarPillSize(maxWidth).let { base ->
            if (showContinuousTag) androidx.compose.ui.unit.DpSize(maxOf(base.width, 32.dp), maxOf(base.height, 36.dp))
            else base
        }
    Box(
        Modifier.inlineQuickActionMotion(action.item.id).testTag("toolbar-visual:${action.item.id}")
            .size(pillSize)
            .then(if (pillFill.alpha > 0f) Modifier.background(pillFill, CircleShape) else Modifier)
            .then(if (liquidEdge && showActiveFill) Modifier.liquidGlassEdge(CAPSULE_RADIUS) { 1f }
                else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (showContinuousTag) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                ToolbarButtonIcon(action.item, tint = iconTint, modifier = Modifier.size(18.dp * LocalCandidateSizeFactor.current),
                    active = action.active, inToolbar = true)
                Text(
                    "连续",
                    color = iconTint,
                    fontSize = 8.sp,
                    lineHeight = 9.sp,
                    maxLines = 1,
                    softWrap = false,
                    style = androidx.compose.ui.text.TextStyle(
                        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                    ),
                )
            }
        } else {
            ToolbarButtonIcon(action.item, tint = iconTint, modifier = Modifier.size(22.dp * LocalCandidateSizeFactor.current),
                active = action.active, inToolbar = true)
        }
    }
    }
}

/** 胶囊的圆角：比任何胶囊的半高都大，细亮边按半高画成全圆头。 */
private val CAPSULE_RADIUS = 999.dp

/** 麦克风峰值（0~1 线性）转成 0~1 的显示音量：-50 dB 以下当静音，-15 dB 以上算满，小声说话也能明显撑开。 */
internal fun microphoneLevel(peak: Float): Float {
    if (peak <= 0f) return 0f
    val db = 20f * kotlin.math.log10(peak.coerceAtMost(1f))
    return ((db + 50f) / 35f).coerceIn(0f, 1f)
}

/**
 * 麦克风音量光圈：以控件中心画正圆，静音 30dp（比 22dp 图标大一圈），满音量 42dp。
 * 展开键盘的工具栏和收起后的悬浮条共用，外观一致。
 */
internal fun Modifier.microphoneLevelHalo(level: () -> Float, color: Color): Modifier = drawBehind {
    val value = level()
    drawCircle(color.copy(alpha = 0.18f + 0.30f * value), radius = (28.dp.toPx() + 14.dp.toPx() * value) / 2f)
}

@Composable
private fun FavoriteTriggerCapsule(
    match: com.kingzcheung.xime.clipboard.FavoriteTriggerMatch,
    visuals: CandidateBarVisuals,
    fontSize: androidx.compose.ui.unit.TextUnit,
    onClick: () -> Unit,
) {
    val preview = remember(match.text) {
        match.text.replace(Regex("[\\r\\n]+"), " ").trim()
    }
    val capsuleColor = visuals.preeditBackgroundColor.takeIf { it != Color.Unspecified }
        ?: MaterialTheme.colorScheme.surfaceContainer
    val liquidEdge = com.kingzcheung.xime.ui.theme.LiquidGlass.surfacesOn()
    Row(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .widthIn(max = 188.dp)
            .clip(CircleShape)
            .background(capsuleColor)
            .then(
                if (liquidEdge) Modifier.liquidGlassEdge(CAPSULE_RADIUS)
                else Modifier.border(1.dp, visuals.accentColor.copy(alpha = 0.45f), CircleShape),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag("favorite-trigger-capsule"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = match.label,
            color = visuals.accentColor,
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 72.dp),
        )
        Text(
            text = preview,
            color = visuals.textColor,
            fontSize = fontSize,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ClipboardPreviewBar(
    candidates: List<String>,
    visuals: CandidateBarVisuals,
    callbacks: CandidateBarCallbacks,
    iconButtonContainer: Color,
    image: com.kingzcheung.xime.clipboard.ClipboardImage? = null,
    /** [candidates] 开头这几项放在左侧胶囊（链接拆分为提取项数，连续双胶囊为 1），其余放在右侧胶囊。 */
    extractedCount: Int = 0,
    /** 是否为 12 秒连续复制的两条独立记录（左新右旧），两边均用正文色并按 50/50 均分溢出上限。 */
    dualItems: Boolean = false,
    edgeSlot: androidx.compose.ui.unit.Dp? = null,
    edgeCorner: androidx.compose.ui.unit.Dp? = null,
) {
    val previews = remember(candidates) { candidates.map { it.replace(Regex("[\\r\\n]+"), " ") } }
    // 有图片时照旧只有图片那一个胶囊。
    val splitAt = if (image != null) 0 else extractedCount.coerceIn(0, previews.size)
    val extracted = previews.subList(0, splitAt)
    val originals = previews.subList(splitAt, previews.size)
    val textMeasurer = rememberTextMeasurer()
    val textStyle = LocalTextStyle.current.merge(TextStyle(fontSize = 15.sp))
    val density = LocalDensity.current
    val tallestPreviewPx = previews.maxOfOrNull {
        textMeasurer.measure(it.take(80), style = textStyle, maxLines = 1, softWrap = false).size.height
    } ?: 0
    val verticalTextPadding = with(density) { ((44.dp - tallestPreviewPx.toDp()) / 2).coerceIn(0.dp, 7.dp) }
    val toolbarIconTint = visuals.toolbarIconColor.takeIf { it != Color.Unspecified } ?: visuals.textColor
    val capsuleColor = visuals.clipboardCapsuleBgColor.takeIf { it != Color.Unspecified }
        ?: visuals.preeditBackgroundColor.takeIf { it != Color.Unspecified }
        ?: MaterialTheme.colorScheme.surfaceContainer
    val capsuleTextColor = ensureClipboardCapsuleTextColor(
        textColor = visuals.clipboardCapsuleTextColor.takeIf { it != Color.Unspecified } ?: visuals.textColor,
        capsuleBg = capsuleColor,
    )
    val capsuleAccentColor = ensureClipboardCapsuleTextColor(visuals.accentColor, capsuleColor)
    val liquidEdge = com.kingzcheung.xime.ui.theme.LiquidGlass.surfacesOn()
    val capsuleModifier = Modifier.heightIn(min = 36.dp)
        .clip(CircleShape)
        .background(capsuleColor)
        // 液态玻璃：强调色描边换成按键同款细亮边。
        .then(if (liquidEdge) Modifier.liquidGlassEdge(CAPSULE_RADIUS)
            else Modifier.border(1.dp, visuals.accentColor.copy(alpha = 0.45f), CircleShape))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        KeyboardBackButton({ callbacks.onDismissClipboardPreview?.invoke() },
            iconButtonContainer, toolbarIconTint, label = "返回工具栏",
            slotWidth = edgeSlot, cornerRadius = edgeCorner, continuousPill = true)
        BoxWithConstraints(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            val itemGapPx = with(density) { 16.dp.roundToPx() }
            /** 一串预览排成一行要多宽；超过 [limitPx] 或有很长的一项就按 [limitPx] 算（反正要横滑）。 */
            fun rowTextWidth(items: List<String>, limitPx: Int): Int {
                var width = 0
                for ((index, preview) in items.withIndex()) {
                    if (width >= limitPx || preview.length > 80) return limitPx
                    val itemWidth = textMeasurer.measure(preview, style = textStyle,
                        maxLines = 1, softWrap = false).size.width
                    width = (width + itemWidth + if (index == 0) 0 else itemGapPx).coerceAtMost(limitPx)
                }
                return width
            }
            // Reserve space for capsule horizontal padding; short previews wrap their text tightly.
            val chromeWidth = 24.dp
            val availablePx = with(density) { maxWidth.roundToPx() }
            val capsuleGapPx = if (extracted.isEmpty()) 0 else with(density) { CLIPBOARD_CAPSULE_GAP.roundToPx() }
            val chromePx = with(density) { chromeWidth.roundToPx() }
            val originalWantPx = chromePx + if (image != null) with(density) { 64.dp.roundToPx() }
                .coerceAtMost((availablePx - chromePx).coerceAtLeast(0)) else rowTextWidth(originals, availablePx)
            val extractedWantPx = if (extracted.isEmpty()) 0 else chromePx + rowTextWidth(extracted, availablePx)
            val (extractedWidthPx, originalWidthPx) = clipboardCapsuleWidths(
                availablePx, capsuleGapPx, extractedWantPx, originalWantPx,
                leftMaxFraction = if (dualItems) 0.5f else 0.4f,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(CLIPBOARD_CAPSULE_GAP), verticalAlignment = Alignment.CenterVertically) {
                if (extracted.isNotEmpty()) {
                    // 左侧胶囊：链接拆分时放提取出的链接/长数字（强调色），连续双胶囊时放较新一条（正文色）。
                    LazyRow(
                        capsuleModifier.width(with(density) { extractedWidthPx.toDp() })
                            .testTag("clipboard-extracted-pill").padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        overscrollEffect = null,
                    ) {
                        itemsIndexed(extracted, key = { index, preview -> "$index:$preview" }) { index, preview ->
                            Text(preview, color = if (dualItems) capsuleTextColor else capsuleAccentColor, fontSize = 15.sp, maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.testTag("clipboard-preview-text:$index")
                                    .clickable { callbacks.onCandidateSelect(index) }
                                    .padding(vertical = verticalTextPadding, horizontal = if (index == 0) 0.dp else 8.dp))
                        }
                    }
                }
                Row(
                    capsuleModifier.width(with(density) { originalWidthPx.toDp() }).testTag("clipboard-preview-pill")
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (image != null) {
                        ClipboardImagePreview(image,
                            modifier = Modifier.weight(1f),
                            onPaste = { callbacks.onClipboardImageSelect?.invoke(image) })
                    } else LazyRow(Modifier.weight(1f).testTag("clipboard-preview-scroll"),
                        overscrollEffect = null) {
                        itemsIndexed(originals, key = { index, preview -> "$index:$preview" }) { index, preview ->
                            // 预览可横向滚动全部内容；换行仅在显示时折成空格，粘贴仍使用原文。
                            val candidateIndex = splitAt + index
                            Text(preview, color = capsuleTextColor, fontSize = 15.sp, maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.testTag("clipboard-preview-text:$candidateIndex")
                                    .clickable { callbacks.onCandidateSelect(candidateIndex) }
                                    .padding(vertical = verticalTextPadding, horizontal = if (index == 0) 0.dp else 8.dp))
                        }
                    }
                }
            }
        }
        if (callbacks.onHideKeyboard != null) {
            KeyboardToolbarButton(callbacks.onHideKeyboard, iconButtonContainer,
                modifier = Modifier.testTag("toolbar-hide"), slotWidth = edgeSlot, cornerRadius = edgeCorner, continuousPill = true) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "收起键盘",
                    tint = toolbarIconTint, modifier = Modifier.size(24.dp * LocalCandidateSizeFactor.current))
            }
        } else {
            Spacer(Modifier.size(edgeSlot ?: 40.dp))
        }
    }
}

/** 剪贴板胶囊低对比度兜底：防止用户把文字与胶囊底色都设成接近纯白或纯黑时内容不可见。 */
internal fun ensureClipboardCapsuleTextColor(textColor: Color, capsuleBg: Color): Color {
    if (capsuleBg == Color.Unspecified || capsuleBg.alpha < 0.05f) return textColor
    val bgOpaque = capsuleBg.copy(alpha = 1f)
    if (textContrast(textColor.copy(alpha = 1f), bgOpaque) >= 2.5f) return textColor
    val dark = Color(0xFF1C1C1E)
    val light = Color(0xFFF5F5F7)
    return if (textContrast(dark, bgOpaque) >= textContrast(light, bgOpaque)) dark else light
}

private val CLIPBOARD_CAPSULE_GAP = 8.dp

/**
 * 剪贴板两个胶囊各占多宽（像素）：放得下就各按内容宽；放不下时提取胶囊最多拿 40%（原文短就多给它一些），
 * 剩下的给原文胶囊，两边内容多出来的都靠左右拖着看。没有提取项时提取胶囊为 0，原文胶囊和以前一样。
 */
internal fun clipboardCapsuleWidths(
    availablePx: Int,
    gapPx: Int,
    extractedWantPx: Int,
    originalWantPx: Int,
    leftMaxFraction: Float = 0.4f,
): Pair<Int, Int> {
    if (extractedWantPx <= 0) return 0 to originalWantPx.coerceIn(0, availablePx.coerceAtLeast(0))
    val room = (availablePx - gapPx).coerceAtLeast(0)
    if (extractedWantPx + originalWantPx <= room) return extractedWantPx to originalWantPx
    val extractedCap = maxOf((room * leftMaxFraction).toInt(), room - originalWantPx)
    val extracted = extractedWantPx.coerceAtMost(extractedCap)
    return extracted to (room - extracted).coerceAtMost(originalWantPx)
}

/** Use the exact same explicit primary style for rendering and width measurement. */
internal fun candidatePrimaryTextStyle(
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    isSelected: Boolean,
    fontWeight: FontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
) = TextStyle(
    fontSize = fontSize,
    fontFamily = fontFamily,
    fontWeight = fontWeight,
    lineHeight = (fontSize.value * 1.35f).sp,
    platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
)

/** 长候选缩到两行时：同一字体，行距收紧，量宽和绘制共用。 */
internal fun candidateTwoLineTextStyle(primary: TextStyle, fontSize: androidx.compose.ui.unit.TextUnit) =
    primary.copy(fontSize = fontSize, lineHeight = (fontSize.value * CANDIDATE_TWO_LINE_SPACING).sp)

/** 当前候选中用户以前打过的词（按文字），由键盘根部提供。 */
internal val LocalLearnedCandidates = androidx.compose.runtime.compositionLocalOf<Set<String>> { emptySet() }
internal val LocalCorrectedCandidates = androidx.compose.runtime.compositionLocalOf<Map<String, String>> { emptyMap() }
/** 英文直输拼写纠错候选词 → 被改动字符下标，供候选栏红字标出纠错字母。 */
internal val LocalEnglishCorrectionDiffs = androidx.compose.runtime.compositionLocalOf<Map<String, List<Int>>> { emptyMap() }
internal val LocalCorrectionFullScheme = androidx.compose.runtime.compositionLocalOf<com.kingzcheung.xime.settings.DoublePinyinScheme?> { null }
/** 候选上方那行拼音用的纠错读音：不受「显示纠错标记」影响，由键盘根部提供。 */
internal val LocalPreeditLineCorrections = androidx.compose.runtime.compositionLocalOf<Map<String, String>> { emptyMap() }

/** 贴边一体编码区默认继承的键盘主体皮肤（纯色 / 渐变 / 主题图 / 工坊皮肤底图 / 毛玻璃），避免回退发黑。 */
internal data class DockedPreeditSkin(
    val themeBackground: com.kingzcheung.xime.settings.BackgroundConfig? = null,
    val keyboardBgColor: Color = Color.Unspecified,
    val candidateBarBgColor: Color = Color.Transparent,
    val isDark: Boolean = false,
    val frostedGlass: com.kingzcheung.xime.settings.FrostedGlassConfig = com.kingzcheung.xime.settings.FrostedGlassConfig(),
    val customKeyboardBg: Boolean = false,
    val keyboardHeightPx: Float = 0f,
)

internal val LocalDockedPreeditSkin = androidx.compose.runtime.compositionLocalOf { DockedPreeditSkin() }
/** 候选行的高度：拼音放在上方一行时比 44dp 矮，两行长候选按它收字号。 */
internal val LocalCandidateRowHeight = androidx.compose.runtime.staticCompositionLocalOf { 44.dp }
/** 候选词点击热区高度：在候选栏内撑满整栏高度消除上下死区，外部场景（如硬件键盘）为 null 保持原高度。 */
internal val LocalCandidateItemTouchHeight = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.ui.unit.Dp?> { null }
/** 候选上方拼音行：最高 12dp，低于 9dp 放不下就退回候选栏左侧；候选行至少留 32dp（两端按钮的高度）。 */
private val TOP_LINE_MAX = 12.dp
private val TOP_LINE_MIN = 9.dp
private val TOP_LINE_MIN_ROW = 32.dp

private val CorrectionRed = Color(0xFFE53935)

/** 纠错候选的拼音只显示改正后的读音（所打字母已在输入框里），改动的字母标红：补上的、换成的、对调的；多打的不再显示。 */
internal fun correctionAnnotatedString(marks: String, plain: Color,
    fullScheme: com.kingzcheung.xime.settings.DoublePinyinScheme? = null): androidx.compose.ui.text.AnnotatedString =
    androidx.compose.ui.text.buildAnnotatedString {
        val keep = androidx.compose.ui.text.SpanStyle(color = plain)
        val changed = androidx.compose.ui.text.SpanStyle(color = CorrectionRed)
        val parsed = if (fullScheme == null) com.kingzcheung.xime.rime.CorrectionMarks.parse(marks)
            else com.kingzcheung.xime.rime.CorrectionMarks.doublePinyinFull(marks, fullScheme)
        for (mark in parsed) when (mark) {
            is com.kingzcheung.xime.rime.CorrectionMark.Keep -> withStyle(keep) { append(mark.letter) }
            is com.kingzcheung.xime.rime.CorrectionMark.Extra -> Unit
            is com.kingzcheung.xime.rime.CorrectionMark.Missing -> withStyle(changed) { append(mark.letter) }
            is com.kingzcheung.xime.rime.CorrectionMark.Replace -> withStyle(changed) { append(mark.correct) }
            is com.kingzcheung.xime.rime.CorrectionMark.Swap -> withStyle(changed) { append(mark.correct) }
            com.kingzcheung.xime.rime.CorrectionMark.Gap -> withStyle(keep) { append(' ') }
        }
    }

/** 编码区纠错原地标红（方案 A）：保留实际显示文本与 `'` 分词符，只把打错/漏打声韵段标红。 */
internal fun preeditErrorAnnotatedString(
    displayText: String,
    marks: String,
    fullScheme: com.kingzcheung.xime.settings.DoublePinyinScheme? = null,
    doublePinyinRawKeys: Boolean = false,
): AnnotatedString {
    val ranges = com.kingzcheung.xime.rime.CorrectionMarks.inputBoxErrorRanges(
        displayText = displayText,
        marks = marks,
        doublePinyinScheme = fullScheme,
        doublePinyinRawKeys = doublePinyinRawKeys,
    )
    if (ranges.isEmpty()) return AnnotatedString(displayText)
    return androidx.compose.ui.text.buildAnnotatedString {
        append(displayText)
        val style = androidx.compose.ui.text.SpanStyle(color = CorrectionRed)
        for (range in ranges) {
            val start = range.first.coerceIn(0, displayText.length)
            val end = (range.last + 1).coerceIn(start, displayText.length)
            if (end > start) addStyle(style, start, end)
        }
    }
}

/** 宿主 IME 窗口内绘制编码区 / 编辑条的状态容器，避免独立 Popup 窗口冷开动画与多行缩放弹跳。 */
internal class DockedPreeditBandModel(
    val text: String,
    val visuals: CandidateBarVisuals,
    val onEdit: ((Int?) -> Unit)?,
    val bubbleColor: Color,
    val underlineRanges: List<IntRange>,
    val floatingEditor: (@Composable (PreeditEditorHostStyle) -> Unit)?,
    val docked: Boolean,
    val dockedSurfaceFallback: Color,
    val correctedText: String,
    val correctionFullScheme: com.kingzcheung.xime.settings.DoublePinyinScheme?,
    val sentenceSelectionState: androidx.compose.runtime.State<com.kingzcheung.xime.service.SentenceEditSession?>,
    val syllableHighlightState: androidx.compose.runtime.State<PreeditSyllableHighlight?> = NoPreeditSyllableHighlight,
    val candidateBarScale: Float,
    val barLeftPx: Int,
    val barTopPx: Int,
    val barWidthPx: Int,
    val stripBoost: Float,
    val liveShiftPx: () -> Offset = { Offset.Zero },
)

internal class DockedPreeditBandState {
    val model = mutableStateOf<DockedPreeditBandModel?>(null)
    val bubbleTopInWindow = mutableStateOf<Float?>(null)
    val dragExtraTopDp = mutableIntStateOf(0)
    @Volatile var touchBounds: android.graphics.Rect? = null
        private set
    var onTouchBoundsChanged: (() -> Unit)? = null

    fun updateTouchBounds(rect: android.graphics.Rect?) {
        val prev = touchBounds
        if (prev == rect) return
        touchBounds = rect?.let { android.graphics.Rect(it) }
        onTouchBoundsChanged?.invoke()
    }

    fun clear() {
        model.value = null
        bubbleTopInWindow.value = null
        if (dragExtraTopDp.intValue != 0) dragExtraTopDp.intValue = 0
        updateTouchBounds(null)
    }
}

internal val LocalDockedPreeditBand = androidx.compose.runtime.compositionLocalOf<DockedPreeditBandState?> { null }

/** 计算固定停靠键盘在主窗口顶部需要预留的透明编码带高度（dp），保持 1↔3 行与编辑态切换不改窗口高度。 */
internal fun requiredPreeditTopBandDp(
    showCodeInCandidateBar: Boolean,
    showExpandedCandidatePreedit: Boolean,
    preeditStyle: String,
    candidateTextSizeSp: Float,
    customStyle: com.kingzcheung.xime.settings.StudioPreeditStyleConfig,
    customTypoScale: Float?,
    floatingOffsetYDp: Float,
    candidateBarScale: Float,
    extraDragTopDp: Int = 0,
): Int {
    if (!showCodeInCandidateBar && !showExpandedCandidatePreedit) return 0
    val scale = customStyle.textScale ?: customTypoScale ?: 1f
    val barScale = candidateBarScale.coerceAtLeast(1f)
    val base = if (preeditStyle == com.kingzcheung.xime.settings.SettingsPreferences.PREEDIT_STYLE_BUBBLE) {
        val fontSp = 18f * candidateSizeFactor(candidateTextSizeSp.roundToInt()) * scale
        kotlin.math.ceil((fontSp * 1.35f * PREEDIT_BUBBLE_MAX_LINES + 24f) * barScale).toInt().coerceAtLeast(96)
    } else {
        val lineH = maxOf(customStyle.heightDp ?: 28f, 14f * scale * 1.35f + 12f)
        kotlin.math.ceil(lineH * barScale).toInt().coerceAtLeast(44)
    }
    val offsetExtra = if (preeditStyle == com.kingzcheung.xime.settings.SettingsPreferences.PREEDIT_STYLE_BUBBLE) {
        maxOf((-floatingOffsetYDp).coerceAtLeast(0f).let { kotlin.math.ceil(it).toInt() }, extraDragTopDp.coerceAtLeast(0))
    } else 0
    return base + offsetExtra
}

private fun resolvePreeditBgColor(
    customPreedit: com.kingzcheung.xime.settings.StudioPreeditStyleConfig,
    studioDark: Boolean,
    docked: Boolean,
    dockedSurfaceFallback: Color,
    bubbleColor: Color,
    glass: com.kingzcheung.xime.settings.FrostedGlassConfig,
): Color {
    val customArgb = customPreedit.bgArgbFor(studioDark)
    val base = when {
        customArgb != null -> Color(customArgb)
        docked -> if (glass.enabled) dockedSurfaceFallback.copy(alpha = glass.backgroundOpacity.coerceIn(0.25f, 1f))
            else dockedSurfaceFallback
        else -> bubbleColor
    }
    val explicitAlpha = customPreedit.bgAlpha
    return when {
        explicitAlpha != null -> base.copy(alpha = explicitAlpha.coerceIn(0f, 1f))
        !docked && customArgb != null && ((customArgb ushr 24) and 0xFF) == 0xFF -> base.copy(alpha = bubbleColor.alpha)
        else -> base
    }
}

private fun computePreeditPlacement(
    docked: Boolean,
    dockedAlign: String,
    fullLeft: Int,
    fullTop: Int,
    fullWidth: Int,
    windowWidth: Int,
    windowHeight: Int,
    contentW: Int,
    contentH: Int,
    margin: Int,
    gap: Int,
    offsetXPx: Int,
    offsetYPx: Int,
): IntOffset {
    val fullRight = fullLeft + fullWidth
    val rawX = if (docked) {
        when (dockedAlign) {
            com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_CENTER -> fullLeft + (fullWidth - contentW) / 2
            com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_RIGHT -> fullRight - contentW
            else -> fullLeft
        }
    } else {
        when (dockedAlign) {
            com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_CENTER -> fullLeft + (fullWidth - contentW) / 2 + offsetXPx
            com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_RIGHT -> fullRight - margin - contentW + offsetXPx
            else -> fullLeft + offsetXPx
        }
    }
    val rawY = if (docked) fullTop - contentH else fullTop - contentH - gap + offsetYPx
    val minX = if (docked) fullLeft else margin
    val maxX = if (docked) (fullRight - contentW).coerceAtLeast(minX) else (windowWidth - contentW - margin).coerceAtLeast(margin)
    return IntOffset(
        rawX.coerceIn(minX, maxX),
        rawY.coerceIn(0, (windowHeight - contentH).coerceAtLeast(0)),
    )
}

@Composable
private fun rememberFloatingPreeditOffsetState(
    context: android.content.Context,
    isLandscape: Boolean,
): Pair<Boolean, androidx.compose.runtime.MutableState<Offset>> {
    var floatingLocked by remember(context) {
        mutableStateOf(com.kingzcheung.xime.settings.SettingsPreferences.preeditFloatingLocked(context))
    }
    val floatingOffsetState = remember(context, isLandscape) {
        val (x, y) = com.kingzcheung.xime.settings.SettingsPreferences.preeditFloatingOffset(context, isLandscape)
        mutableStateOf(Offset(x, y))
    }
    DisposableEffect(context, isLandscape) {
        val prefs = com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context)
        val xKey = if (isLandscape) com.kingzcheung.xime.settings.SettingsPreferences.KEY_PREEDIT_FLOATING_OFFSET_X_LANDSCAPE
            else com.kingzcheung.xime.settings.SettingsPreferences.KEY_PREEDIT_FLOATING_OFFSET_X_PORTRAIT
        val yKey = if (isLandscape) com.kingzcheung.xime.settings.SettingsPreferences.KEY_PREEDIT_FLOATING_OFFSET_Y_LANDSCAPE
            else com.kingzcheung.xime.settings.SettingsPreferences.KEY_PREEDIT_FLOATING_OFFSET_Y_PORTRAIT
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                null, com.kingzcheung.xime.settings.SettingsPreferences.KEY_PREEDIT_FLOATING_LOCKED ->
                    floatingLocked = com.kingzcheung.xime.settings.SettingsPreferences.preeditFloatingLocked(context)
                xKey, yKey -> {
                    val (x, y) = com.kingzcheung.xime.settings.SettingsPreferences.preeditFloatingOffset(context, isLandscape)
                    floatingOffsetState.value = Offset(x, y)
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return floatingLocked to floatingOffsetState
}

/**
 * IME 主窗口内的编码条/编辑条覆盖层：
 * - 贴边一体、悬浮编码区、极简小行编辑条都在同一窗口顶部透明带内完成排版与触摸上报（onComputeInsets），
 *   1↔2↔3 行伸缩与点开/关闭编辑零新窗口、零弹跳、零系统入场动画，且放大镜不会被小弹窗裁切。
 */
@Composable
internal fun DockedPreeditBandOverlay(
    modifier: Modifier = Modifier,
) {
    val band = LocalDockedPreeditBand.current ?: return
    val model = band.model.value
    val bubbleBounds = remember { mutableStateOf<IntRect?>(null) }
    val dockedOffsetXInCard = remember { mutableStateOf(0f) }
    val context = LocalContext.current
    val baseDensity = LocalDensity.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val (floatingLocked, floatingOffsetState) = rememberFloatingPreeditOffsetState(context, isLandscape)
    var isDraggingFloating by remember { mutableStateOf(false) }
    val hostView = LocalView.current

    if (model == null || model.barWidthPx <= 0) {
        SideEffect {
            if (bubbleBounds.value != null) bubbleBounds.value = null
            if (band.bubbleTopInWindow.value != null) band.bubbleTopInWindow.value = null
            if (band.dragExtraTopDp.intValue != 0) band.dragExtraTopDp.intValue = 0
            band.updateTouchBounds(null)
        }
        return
    }

    val studioStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val studioDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val customPreedit = if (model.docked) studioStyle.activeDockedPreedit() else studioStyle.activeFloatingPreedit()
    val glass = LocalKeyboardInputPreferences.current.frostedGlass.normalized()
    val dockedSkin = LocalDockedPreeditSkin.current
    val resolvedBgColor = remember(customPreedit, studioDark, model.docked, model.dockedSurfaceFallback, model.bubbleColor, glass) {
        resolvePreeditBgColor(customPreedit, studioDark, model.docked, model.dockedSurfaceFallback, model.bubbleColor, glass)
    }
    val hasCustomDockedBg = model.docked && (customPreedit.bgArgbFor(studioDark) != null || customPreedit.bgImageFileFor(studioDark) != null)
    val effectiveCornerDp = if (model.docked) 0.dp else (customPreedit.cornerRadiusDp ?: 8f).dp
    val customBgImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(customPreedit.bgImageFileFor(studioDark))
    val needsBlurBehind = floatingPreeditBlurBehind(glass) && customBgImage == null &&
        (if (model.docked && !hasCustomDockedBg) dockedSkin.frostedGlass.enabled else resolvedBgColor.alpha < 0.98f)
    val scaledDensity = remember(baseDensity, model.candidateBarScale) {
        androidx.compose.ui.unit.Density(baseDensity.density * model.candidateBarScale, baseDensity.fontScale)
    }
    if (needsBlurBehind) {
        val insetPx = if (model.docked) 0 else with(scaledDensity) { 4.dp.roundToPx() }
        PreeditBubbleBlur(
            bubbleBounds.value?.let { IntRect(it.left, it.top + insetPx, it.right, it.bottom - insetPx) },
            glass.blurRadiusDp,
            with(scaledDensity) { effectiveCornerDp.toPx() },
            hidden = bubbleBounds.value == null,
        )
    }
    val rotation = LocalFloatingKeyboardRotation.current
    val rotated = isFloatingRotated(rotation)
    val dockedAlign = customPreedit.normalizedAlign()
    val marginPx = with(scaledDensity) { if (model.docked) 0 else 4.dp.roundToPx() }
    val gapPx = with(scaledDensity) { if (model.docked) 0 else 2.dp.roundToPx() }
    val offsetXPx = with(baseDensity) { if (model.docked) 0 else floatingOffsetState.value.x.dp.roundToPx() }
    val offsetYPx = with(baseDensity) { if (model.docked) 0 else floatingOffsetState.value.y.dp.roundToPx() }
    val rootWidthPx = hostView.rootView.width.takeIf { it > 0 } ?: (configuration.screenWidthDp * baseDensity.density).roundToInt()
    val rootHeightPx = hostView.rootView.height.takeIf { it > 0 } ?: (configuration.screenHeightDp * baseDensity.density).roundToInt()
    val fullLeft = model.barLeftPx
    val fullWidth = model.barWidthPx
    val fullTop = model.barTopPx
    val maxWidthPx = if (model.docked) fullWidth else (rootWidthPx - 2 * marginPx).coerceAtLeast(1)
    val maxWidthDp = with(scaledDensity) { maxWidthPx.toDp() }
    val dragModifier = if (!model.docked && !floatingLocked && model.floatingEditor == null) {
        Modifier.pointerInput(isLandscape, baseDensity, floatingLocked) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val pointerId = down.id
                val startPos = down.position
                val slop = viewConfiguration.touchSlop
                var releasedEarly = false
                var movedTooEarly = false
                val endedBeforeHold = withTimeoutOrNull(1000L) {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            releasedEarly = true
                            break
                        }
                        if ((change.position - startPos).getDistance() > slop) {
                            movedTooEarly = true
                            break
                        }
                    }
                    true
                }
                if (endedBeforeHold == null && !releasedEarly && !movedTooEarly) {
                    isDraggingFloating = true
                    triggerFloatingPreeditDragHaptic(context, hostView)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            val delta = change.positionChange()
                            if (delta != Offset.Zero) {
                                change.consume()
                                val dxDp = delta.x / baseDensity.density
                                val dyDp = delta.y / baseDensity.density
                                val maxMoveX = configuration.screenWidthDp.toFloat()
                                val maxMoveY = configuration.screenHeightDp.toFloat()
                                val next = Offset(
                                    (floatingOffsetState.value.x + dxDp).coerceIn(-maxMoveX, maxMoveX),
                                    (floatingOffsetState.value.y + dyDp).coerceIn(-maxMoveY, maxMoveY * 0.5f),
                                )
                                floatingOffsetState.value = next
                                band.dragExtraTopDp.intValue = kotlin.math.ceil((-next.y).coerceAtLeast(0f)).toInt()
                            }
                        }
                    } finally {
                        isDraggingFloating = false
                        val cur = floatingOffsetState.value
                        band.dragExtraTopDp.intValue = 0
                        com.kingzcheung.xime.settings.SettingsPreferences.setPreeditFloatingOffset(context, cur.x, cur.y, isLandscape)
                    }
                }
            }
        }
    } else Modifier
    val dragHighlight = if (isDraggingFloating && model.floatingEditor == null) {
        Modifier.border(1.5.dp, model.visuals.accentColor, RoundedCornerShape(effectiveCornerDp))
    } else Modifier

    androidx.compose.runtime.CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalCandidateBarScale provides model.candidateBarScale,
        LocalCorrectionFullScheme provides model.correctionFullScheme,
        LocalSentenceSelection provides model.sentenceSelectionState,
        LocalPreeditSyllableHighlight provides model.syllableHighlightState,
    ) {
        androidx.compose.ui.layout.Layout(
            modifier = modifier,
            content = {
                PreeditLabel(
                    text = model.text,
                    visuals = model.visuals,
                    onEdit = model.onEdit.takeUnless { isDraggingFloating || model.floatingEditor != null },
                    modifier = Modifier.widthIn(max = maxWidthDp).then(dragModifier),
                    solidBackground = resolvedBgColor,
                    maxLines = if (model.docked) 1 else PREEDIT_BUBBLE_MAX_LINES,
                    underlineRanges = model.underlineRanges,
                    customStyle = customPreedit,
                    docked = model.docked,
                    correctedText = model.correctedText,
                    dockedCardWidthPx = fullWidth.toFloat(),
                    dockedOffsetXInCardPx = dockedOffsetXInCard.value,
                    dockedStripBoost = if (model.docked) model.stripBoost else 0f,
                    outerVerticalPadding = if (model.docked) 0.dp else 4.dp,
                    surfaceOverlayModifier = dragHighlight,
                    editor = model.floatingEditor,
                )
            },
        ) { measurables, constraints ->
            val child = measurables.firstOrNull()
            if (child == null) return@Layout layout(constraints.maxWidth, constraints.maxHeight) {}
            val placeable = child.measure(androidx.compose.ui.unit.Constraints(maxWidth = maxWidthPx))
            layout(constraints.maxWidth, constraints.maxHeight) {
                // 直接读取 PlacementScope.coordinates 的实时窗口原点，避免首次打字因 overlayOrigin 尚未回调而在左上角闪一帧。
                val liveCoords = coordinates?.takeIf { it.isAttached } ?: return@layout
                val originPos = liveCoords.positionInWindow()
                val liveOrigin = IntOffset(originPos.x.roundToInt(), originPos.y.roundToInt())
                val liveRootW = liveCoords.size.width.takeIf { it > 0 } ?: rootWidthPx
                val liveShift = model.liveShiftPx()
                val liveFullLeft = fullLeft + liveShift.x.roundToInt()
                val liveFullTop = fullTop + liveShift.y.roundToInt()
                val winOffset = if (rotated) {
                    val baseLocalX = when (dockedAlign) {
                        com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_CENTER -> fullWidth / 2f
                        com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_RIGHT ->
                            (fullWidth - (if (model.docked) 0f else marginPx.toFloat()) - placeable.width / 2f).coerceAtLeast(placeable.width / 2f)
                        else -> placeable.width / 2f
                    }
                    val baseLocalY = -(placeable.height / 2f + if (model.docked) 0f else gapPx.toFloat())
                    val (cx, cy) = rotatePoint(
                        baseLocalX + if (model.docked) 0f else offsetXPx.toFloat(),
                        baseLocalY + if (model.docked) 0f else offsetYPx.toFloat(),
                        0f, 0f, rotation,
                    )
                    IntOffset((liveFullLeft + cx - placeable.width / 2f).roundToInt(), (liveFullTop + cy - placeable.height / 2f).roundToInt())
                } else {
                    computePreeditPlacement(
                        docked = model.docked,
                        dockedAlign = dockedAlign,
                        fullLeft = liveFullLeft,
                        fullTop = liveFullTop,
                        fullWidth = fullWidth,
                        windowWidth = liveRootW,
                        windowHeight = rootHeightPx,
                        contentW = placeable.width,
                        contentH = placeable.height,
                        margin = marginPx,
                        gap = gapPx,
                        offsetXPx = offsetXPx,
                        offsetYPx = offsetYPx,
                    )
                }
                if (model.docked) {
                    val relX = (winOffset.x - liveFullLeft).toFloat()
                    if (dockedOffsetXInCard.value != relX) dockedOffsetXInCard.value = relX
                }
                val bounds = IntRect(winOffset, IntSize(placeable.width, placeable.height))
                if (bubbleBounds.value != bounds) bubbleBounds.value = bounds
                val topF = winOffset.y.toFloat()
                if (band.bubbleTopInWindow.value != topF) band.bubbleTopInWindow.value = topF
                val touchRect = if (rotated) {
                    val cos = kotlin.math.abs(kotlin.math.cos(Math.toRadians(rotation.toDouble()))).toFloat()
                    val sin = kotlin.math.abs(kotlin.math.sin(Math.toRadians(rotation.toDouble()))).toFloat()
                    val rw = kotlin.math.ceil(placeable.width * cos + placeable.height * sin).toInt()
                    val rh = kotlin.math.ceil(placeable.width * sin + placeable.height * cos).toInt()
                    val cx = winOffset.x + placeable.width / 2
                    val cy = winOffset.y + placeable.height / 2
                    android.graphics.Rect(cx - rw / 2, cy - rh / 2, cx + rw / 2, cy + rh / 2)
                } else {
                    android.graphics.Rect(winOffset.x, winOffset.y, winOffset.x + placeable.width, winOffset.y + placeable.height)
                }
                band.updateTouchBounds(touchRect)
                placeable.placeWithLayer(winOffset.x - liveOrigin.x, winOffset.y - liveOrigin.y) {
                    if (rotated) rotationZ = rotation
                }
            }
        }
    }
}

private fun triggerFloatingPreeditDragHaptic(context: android.content.Context, view: android.view.View?) {
    if (!isKeyboardHapticAllowed(context)) return
    if (view != null && view.performKeyboardHaptic(android.view.HapticFeedbackConstants.LONG_PRESS)) return
    runCatching {
        val vibrator = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            (context.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as? android.os.Vibrator
        }
        if (vibrator != null && vibrator.hasVibrator()) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                vibrator.vibrate(android.os.VibrationEffect.createOneShot(35L, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(35L)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CandidateItem(
    text: String,
    index: Int,
    onClick: () -> Unit,
    textColor: Color,
    comment: String = "",
    isSelected: Boolean = false,
    accentColor: Color = Color(0xFF1A73E8),
    selectedTextColor: Color = Color(0xFF1A73E8),
    isDarkTheme: Boolean = false,
    @SuppressLint("ModifierParameter") modifier: Modifier = Modifier,
    fontSize: androidx.compose.ui.unit.TextUnit = 19.sp,
    candidateFontFamily: androidx.compose.ui.text.font.FontFamily = androidx.compose.ui.text.font.FontFamily.Default,
    commentFontFamily: androidx.compose.ui.text.font.FontFamily = androidx.compose.ui.text.font.FontFamily.Default,
    onLongClick: (() -> Unit)? = null,
    onSentenceSelection: ((Int, Int) -> Unit)? = null,
    onSentenceSelectionChange: ((Int, Int) -> Unit)? = null,
    onSentenceSelectionEnd: (() -> Unit)? = null,
    opaqueComment: Boolean = false,
    textShadow: androidx.compose.ui.graphics.Shadow? = null,
    /** 用户以前打过的词：文字右上角画一个小编辑图标。 */
    learned: Boolean = false,
    /** 纠错来的候选：引擎给的逐音节纠正，代替拼音注释标出怎么改的。 */
    correction: String = "",
    /**
     * 候选栏统一画选中底色时（滑动、Shift 拖动指着别的候选），这里先不画，保证只亮一个；null 表示这里一直自己画。
     * 延迟到绘制期读取，避免整条底色就位时触发整排候选额外重组。
     */
    selectionFill: (() -> Boolean)? = null,
    /** 候选栏还没滑动时藏起来的候选：不能点，也不接 Shift 拖动。 */
    interactive: Boolean = true,
    /** 左右留白（含在点按范围和选中底色里），见 [rememberCandidateItemPadding]。 */
    horizontalPadding: androidx.compose.ui.unit.Dp = CANDIDATE_ITEM_PADDING,
    /** 比整条还宽的长候选缩小后的字号／两行，见 [CandidateFit]；平常为空。 */
    fit: CandidateFit? = null,
    /** 与首选仅差 1..2 字的同长度长句替代候选里，差异字符在 [text] 中的下标。 */
    diffIndices: List<Int> = emptyList(),
    /** 差异字高亮优先色；未指定时回退 [accentColor]，与普通字色过近时自动提升对比度。 */
    diffHighlightColor: Color = Color.Unspecified,
    /** 英文拼写纠错候选里被改动（替换/补漏/对调）的字母下标，复用中文同款红字标出。 */
    correctionDiffIndices: List<Int> = emptyList(),
    accessibilityStateDescription: String? = null,
    /** 视觉高亮胶囊自身的位置回调（独立于整高点击热区，确保滑动高亮底块保持紧凑字高）。 */
    onHighlightBounds: ((androidx.compose.ui.layout.LayoutCoordinates) -> Unit)? = null,
) {
    // 登记位置给 Shift 拖动：从 Shift 拖到这里松手，按住 Shift 选它（释义模式上屏英文）。
    val dropId = remember { Any() }
    val dragSpace = LocalKeyDragSpace.current
    val currentClick by rememberUpdatedState(onClick)
    val currentLongClick by rememberUpdatedState(onLongClick)
    val currentSentenceSelection by rememberUpdatedState(onSentenceSelection)
    val currentSentenceSelectionChange by rememberUpdatedState(onSentenceSelectionChange)
    val currentSentenceSelectionEnd by rememberUpdatedState(onSentenceSelectionEnd)
    var textLayout by remember(text) { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    var dragSelection by remember(text) { mutableStateOf<IntRange?>(null) }
    var magnifierPosition by remember(text) { mutableStateOf(androidx.compose.ui.geometry.Offset.Unspecified) }
    DisposableEffect(dropId) { onDispose { CandidateDropTargets.shared.remove(dropId) } }
    if (!interactive) SideEffect { CandidateDropTargets.shared.remove(dropId) }
    val sentenceHighlight = LocalSentenceCandidateHighlight.current
    val hasSentenceSelection = dragSelection != null || (index == 0 && sentenceHighlight != null)
    val pressInteractionSource = remember { MutableInteractionSource() }
    val isPressed by pressInteractionSource.collectIsPressedAsState()
    val visualHeight = if (fit?.twoLines == true) {
        maxOf(candidateItemHeight(fontSize), candidateTwoLineHeight(LocalCandidateRowHeight.current))
    } else {
        candidateItemHeight(fontSize)
    }
    val touchHeight = maxOf(visualHeight, LocalCandidateItemTouchHeight.current ?: visualHeight)
    Box(
        modifier = modifier
            .then(if (interactive) Modifier.onGloballyPositioned {
                CandidateDropTargets.shared.put(dropId, dragSpace.bounds(it)) { currentClick() } } else Modifier)
            .height(touchHeight)
            .semantics {
                selected = isSelected
                if (!accessibilityStateDescription.isNullOrEmpty()) {
                    stateDescription = accessibilityStateDescription
                }
                if (interactive) {
                    semanticsOnClick { currentClick(); true }
                    if (onSentenceSelection == null && currentLongClick != null) {
                        semanticsOnLongClick { currentLongClick?.invoke(); true }
                    }
                }
            }
            .then(if (interactive) Modifier.tolerantClick(
                showRipple = false,
                interactionSource = pressInteractionSource,
                longPressTimeoutMillis = CANDIDATE_LONG_PRESS_TIMEOUT_MS,
                onLongClick = if (onSentenceSelection == null) onLongClick else null,
                onClick = onClick,
            ) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
    Row(
        modifier = Modifier
            .height(visualHeight)
            .then(if (onHighlightBounds != null) Modifier.onGloballyPositioned(onHighlightBounds) else Modifier)
            .clip(RoundedCornerShape(5.dp))
            .drawBehind {
                val fill = when {
                    isSelected && (selectionFill == null || selectionFill()) -> candidateHighlightFill(accentColor, isDarkTheme)
                    isPressed && !hasSentenceSelection -> candidatePressFill(accentColor, isDarkTheme)
                    else -> Color.Transparent
                }
                if (fill != Color.Transparent) drawRect(fill)
            }
            .padding(horizontal = horizontalPadding, vertical = CANDIDATE_ITEM_VERTICAL_PADDING),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val textSize = fit?.fontSize ?: fontSize
        val twoLineWidth = fit?.takeIf { it.twoLines }?.textWidth
        val avoidTopInWindow = LocalSentenceMagnifierAvoidTop.current
        val barScale = LocalCandidateBarScale.current
        var textTopInWindow by remember { mutableStateOf(Float.NaN) }
        val primaryStyle = candidatePrimaryTextStyle(textSize, candidateFontFamily, isSelected).let {
            if (twoLineWidth != null) candidateTwoLineTextStyle(it, textSize) else it
        }.copy(shadow = textShadow).withInputTextLocale()
        val itemTypo = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current.activeTypography()
        val candColorFont = AppFonts.candidateFontIsColor
        val candPreserve = candColorFont && !itemTypo.overrideColorFont
        val candMonochrome = candColorFont && itemTypo.overrideColorFont
        val targetCandColor = if (isSelected) selectedTextColor else textColor
        val drawCandColor = when {
            candPreserve -> textColor
            candMonochrome -> targetCandColor.copy(alpha = 1f)
            else -> targetCandColor
        }
        val resolvedDiffColor = if (index > 0 && diffIndices.isNotEmpty()) {
            resolveCandidateDiffColor(
                preferredAccent = if (diffHighlightColor != Color.Unspecified) diffHighlightColor else accentColor,
                baseTextColor = drawCandColor,
                isDarkTheme = isDarkTheme,
            )
        } else accentColor
        Text(
            text = sentenceCandidateText(text, index, dragSelection, sentenceHighlight, accentColor, isDarkTheme, diffIndices, correctionDiffIndices, resolvedDiffColor),
            // 两行时高度不受候选行限制：差一两个像素也画出第二行，不把它挤成「…」。
            modifier = (if (twoLineWidth != null) Modifier.width(with(LocalDensity.current) { twoLineWidth.toDp() })
                .wrapContentHeight(unbounded = true)
                else Modifier.candidateBaseline(textSize)).then(if (interactive && onSentenceSelection != null && text.isNotEmpty()) Modifier
                .onGloballyPositioned { textTopInWindow = it.positionInWindow().y }
                .magnifier(
                    sourceCenter = { magnifierPosition },
                    magnifierCenter = {
                        sentenceMagnifierCenter(
                            sourceCenter = magnifierPosition,
                            textTopInWindow = textTopInWindow,
                            avoidTopInWindow = avoidTopInWindow,
                            magnifierHalfHeightPx = 28.dp.toPx() / barScale,
                            clearancePx = 6.dp.toPx() / barScale,
                            minimumTopPaddingPx = 8.dp.toPx() / barScale,
                        )
                    },
                )
                .pointerInput(text) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                    val layout = textLayout ?: return@awaitEachGesture
                    fun characterAt(position: androidx.compose.ui.geometry.Offset): Int {
                        val offset = layout.getOffsetForPosition(position).coerceIn(0, text.lastIndex)
                        return if (offset > 0 && layout.getBoundingBox(offset - 1).contains(position)) offset - 1 else offset
                    }
                    val first = characterAt(down.position)
                    var last = first
                    var dragged = false
                    var longPressTriggered = false
                    val dragThresholdMs = viewConfiguration.longPressTimeoutMillis
                    var elapsedFromDownMs = dragThresholdMs
                    val popupTimeoutMs = maxOf(CANDIDATE_LONG_PRESS_TIMEOUT_MS, dragThresholdMs)
                    dragSelection = first..first
                    currentSentenceSelectionChange?.invoke(first, first + 1)
                    magnifierPosition = held.position
                    var released = false
                    try {
                        while (true) {
                            val event = if (!dragged && !longPressTriggered && currentLongClick != null) {
                                val remaining = (popupTimeoutMs - elapsedFromDownMs).coerceAtLeast(0L)
                                if (remaining == 0L) null else withTimeoutOrNull(remaining) { awaitPointerEvent() }
                            } else {
                                awaitPointerEvent()
                            }
                            if (event == null) {
                                longPressTriggered = true
                                dragSelection = null
                                currentSentenceSelectionEnd?.invoke()
                                magnifierPosition = androidx.compose.ui.geometry.Offset.Unspecified
                                currentLongClick?.invoke()
                                continue
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            elapsedFromDownMs = maxOf(elapsedFromDownMs, change.uptimeMillis - down.uptimeMillis)
                            if (!longPressTriggered && (change.position - down.position).getDistance() >= viewConfiguration.touchSlop) {
                                dragged = true
                            }
                            if (dragged) {
                                val next = characterAt(change.position)
                                if (next != last) {
                                    last = next
                                    dragSelection = minOf(first, last)..maxOf(first, last)
                                    currentSentenceSelectionChange?.invoke(minOf(first, last), maxOf(first, last) + 1)
                                }
                                magnifierPosition = change.position
                            }
                            change.consume()
                            if (!change.pressed) {
                                released = true
                                break
                            }
                        }
                    } finally {
                        dragSelection = null
                        if (!released || longPressTriggered) currentSentenceSelectionEnd?.invoke()
                        magnifierPosition = androidx.compose.ui.geometry.Offset.Unspecified
                    }
                    if (released && !longPressTriggered) {
                        val open = currentSentenceSelection
                        if (open != null) open.invoke(minOf(first, last), maxOf(first, last) + 1)
                        else currentSentenceSelectionEnd?.invoke()
                    }
                }
            } else Modifier).colorFontTint(targetCandColor, candMonochrome),
            onTextLayout = { textLayout = it },
            color = drawCandColor,
            fontSize = textSize,
            fontWeight = itemTypo
                .candidateWeightOr(if (isSelected) FontWeight.Medium else FontWeight.Normal, isSelected),
            maxLines = if (twoLineWidth != null) 2 else 1,
            fontFamily = candidateFontFamily,
            style = primaryStyle.copy(
                fontWeight = itemTypo
                    .candidateWeightOr(if (isSelected) FontWeight.Medium else FontWeight.Normal, isSelected),
            ),
            overflow = TextOverflow.Ellipsis,
        )
        val followed = fit?.hideSecondary != true && (correction.isNotEmpty() || comment.isNotEmpty())
        if (learned) {
            // 不占宽度：画在字的右上角外面、候选自己的留白里，候选之间的距离和没有角标时一样（用户 11-19：编辑按钮太宽）。
            // 11-25 他：小铅笔缩到字高 0.3 看不出是铅笔，像一道斜线，难看；改成一个实心小圆点（同 Windows）。
            androidx.compose.foundation.layout.Box(
                modifier = Modifier.align(Alignment.Top)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        // 角标比右边留白宽时往左挪进字的右上角一点，不超出候选（候选外面会被裁掉）。
                        val shift = minOf(0, with(this) { horizontalPadding.roundToPx() } - placeable.width)
                        // 再往上抬到候选顶边（用掉上面 2dp 留白），落在字形上方的空里，不压字的右上角（用户 11-23：0.4 倍挡住了字）。
                        val lift = with(this) { CANDIDATE_ITEM_VERTICAL_PADDING.roundToPx() }
                        layout(0, placeable.height) { placeable.place(shift, -lift) }
                    }
                    .size(with(LocalDensity.current) { learnedMarkSize(fontSize).toDp() })
                    .padding(with(LocalDensity.current) { (learnedMarkSize(fontSize) * 0.2f).toDp() })
                    .background(accentColor, androidx.compose.foundation.shape.CircleShape)
                    .testTag("candidate-learned:$index"),
            )
        }
        if (followed) {
            // 后面跟着注释时让出角标那一点，免得压到注释。
            Spacer(modifier = Modifier.width(if (learned) learnedCommentGap(fontSize) else 3.dp))
            val commentColor = if (isSelected) selectedTextColor.copy(alpha = if (opaqueComment) 1f else 0.6f) else textColor.copy(alpha = if (opaqueComment) 1f else 0.5f)
            val commentMono = AppFonts.commentFontIsColor && itemTypo.overrideColorFont
            Text(
                text = if (correction.isNotEmpty()) correctionAnnotatedString(correction, commentColor, LocalCorrectionFullScheme.current)
                    else androidx.compose.ui.text.AnnotatedString(comment),
                modifier = Modifier.candidateBaseline(fontSize).colorFontTint(commentColor, commentMono),
                color = if (commentMono) commentColor.copy(alpha = 1f) else commentColor,
                fontSize = (fontSize.value * 11f / 19f * (itemTypo.commentTextScale ?: 1f)).sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                fontFamily = commentFontFamily,
                style = LocalTextStyle.current.copy(shadow = textShadow),
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    }
}

/**
 * 「打过的词」小圆点所在方块的边长（点的直径是它的 0.6）（字高的 0.3：四分之一看不清，0.4 挡住字的右上角，用户 11-23）。
 * 图标不占宽度，只在后面有注释时让出 [learnedCommentGap]。
 */
internal fun learnedMarkSize(fontSize: androidx.compose.ui.unit.TextUnit): androidx.compose.ui.unit.TextUnit =
    (fontSize.value * LEARNED_MARK_RATIO).sp

/** 有角标的候选后面跟注释时，字和注释之间的空：角标宽再留 1dp。画和量候选宽度共用。 */
internal fun learnedCommentGap(fontSize: androidx.compose.ui.unit.TextUnit): androidx.compose.ui.unit.Dp =
    maxOf(3.dp, fontSize.value.dp * LEARNED_MARK_RATIO + 1.dp)

private const val LEARNED_MARK_RATIO = 0.3f

/** 候选上下的留白；角标抬进上面这段留白里。 */
private val CANDIDATE_ITEM_VERTICAL_PADDING = 2.dp

/** 候选后面那段小字：有纠错显示纠错，否则显示注释（和 [CandidateItem] 一致）。 */
internal fun candidateSecondaryText(comment: String, correction: String,
    fullScheme: com.kingzcheung.xime.settings.DoublePinyinScheme? = null): AnnotatedString =
    if (correction.isNotEmpty()) correctionAnnotatedString(correction, Color.Unspecified, fullScheme) else AnnotatedString(comment)

/** 候选两侧的默认留白。 */
internal val CANDIDATE_ITEM_PADDING = 4.dp

/** 两个候选之间的空白（间隔加两边留白）到这么宽才画分隔竖线：默认约 12dp 不画，「候选词间距加宽」约 23dp 画。 */
internal val CANDIDATE_DIVIDER_MIN_GAP = 18.dp

/** 候选之间空得开时，像 Gboard 那样中间画一条浅色竖线；挤的时候不画（用户 11-09）。 */
internal fun candidateDividersShown(itemSpacing: androidx.compose.ui.unit.Dp, itemPadding: androidx.compose.ui.unit.Dp): Boolean =
    itemSpacing + itemPadding * 2 >= CANDIDATE_DIVIDER_MIN_GAP

/** 分隔竖线的颜色：候选文字色压到很淡，随主题；和展开页格子之间的竖线同一个颜色。 */
internal fun candidateDividerColor(textColor: Color): Color = textColor.copy(alpha = 0.12f)

/**
 * 在这个候选左边那段 [spacing] 宽的间隔正中画竖线，约一个字高，上下居中。
 * 画在候选自己的位置之外，不占宽度、不挡点按，候选怎么排都不变。按整像素画，细线不发虚。
 */
internal fun Modifier.candidateLeadingDivider(color: Color, spacing: androidx.compose.ui.unit.Dp,
    fontSize: androidx.compose.ui.unit.TextUnit): Modifier = drawBehind {
    val width = 1.dp.toPx().roundToInt().coerceAtLeast(1)
    val left = (-spacing.toPx() / 2f - width / 2f).roundToInt().toFloat()
    val height = minOf(fontSize.toPx(), size.height).roundToInt().toFloat()
    val top = ((size.height - height) / 2f).roundToInt().toFloat()
    drawRect(color, androidx.compose.ui.geometry.Offset(left, top),
        androidx.compose.ui.geometry.Size(width.toFloat(), height))
}

/** 「候选词间距加宽」时每侧留白：按字号加大，两个候选之间（含 4dp 间隔）约空出 1.2 个字。 */
internal fun wideCandidateItemPadding(fontSize: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
    CANDIDATE_ITEM_PADDING + fontSize * 0.3f

/** 候选两侧留白，随设置「候选词间距加宽」实时变化（默认关，B站反馈 10-31）。 */
@Composable
internal fun rememberCandidateItemPadding(fontSize: androidx.compose.ui.unit.TextUnit): androidx.compose.ui.unit.Dp {
    val context = LocalContext.current
    val preferences = remember(context) { SettingsPreferences.getPrefsPublic(context) }
    var wide by remember(preferences) { mutableStateOf(SettingsPreferences.isWideCandidateSpacing(context)) }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == SettingsPreferences.KEY_WIDE_CANDIDATE_SPACING)
                wide = SettingsPreferences.isWideCandidateSpacing(context)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val fontDp = with(LocalDensity.current) { fontSize.toDp() }
    return if (wide) wideCandidateItemPadding(fontDp) else CANDIDATE_ITEM_PADDING
}

/** Reserve the same text height before asynchronous candidates arrive. */
@Composable
internal fun candidateItemHeight(fontSize: androidx.compose.ui.unit.TextUnit): androidx.compose.ui.unit.Dp =
    with(LocalDensity.current) { (fontSize.value * 1.35f).sp.toDp() } + 4.dp

/** 候选词和联想词共用：向下展开，向上返回键盘。 */
@Composable
private fun AuxCodeBarChip(
    opened: Boolean,
    onClick: () -> Unit,
    accentColor: Color,
    textColor: Color,
    restingFill: Color,
    cornerRadius: androidx.compose.ui.unit.Dp?,
    hasTrailingButton: Boolean = true,
) {
    val scale = LocalCandidateSizeFactor.current
    val source = remember { MutableInteractionSource() }
    val fill = if (opened) accentColor.copy(alpha = 0.22f) else restingFill
    val shape = cornerRadius?.let { RoundedCornerShape(it) } ?: RoundedCornerShape(14.dp)
    val pillBg = if (fill.alpha > 0f) Modifier.background(fill, shape) else Modifier
    Box(
        modifier = Modifier
            .width(if (hasTrailingButton) 30.dp else 34.dp)
            .height(40.dp)
            .testTag(if (opened) "candidate-aux-code-open" else "candidate-aux-code")
            .semantics {
                role = androidx.compose.ui.semantics.Role.Button
                contentDescription = if (opened) "收起辅助码" else "辅助码"
            }
            .clickable(source, indication = null, onClick = onClick),
        contentAlignment = if (hasTrailingButton) Alignment.CenterEnd else Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(26.dp)
                .height(28.dp)
                .then(pillBg),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "辅",
                color = if (opened) accentColor else textColor,
                fontSize = (13.5f * scale).sp,
                fontWeight = if (opened) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CandidateExpansionButton(
    onClick: () -> Unit,
    background: Color,
    foreground: Color,
    expanded: Boolean,
    rotation: Float,
    restingFill: Color = Color.Transparent,
    slotWidth: androidx.compose.ui.unit.Dp? = null,
    cornerRadius: androidx.compose.ui.unit.Dp? = null,
    continuousPill: Boolean = false,
    pressedFill: Color = Color.Transparent,
) {
    KeyboardToolbarButton(onClick, background, restingFill = restingFill, slotWidth = slotWidth, cornerRadius = cornerRadius,
        continuousPill = continuousPill, pressedFill = pressedFill,
        modifier = Modifier.testTag("candidate-expansion").semantics { stateDescription = if (expanded) "已展开" else "已收起" }) {
        Icon(Icons.Default.KeyboardArrowDown,
            contentDescription = if (expanded) "返回键盘" else "展开候选词",
            tint = foreground, modifier = Modifier.size(24.dp * LocalCandidateSizeFactor.current).rotate(rotation))
    }
}

/**
 * 候选栏这一条在键盘玻璃底色上再补多少同样的底色，才和按键一样厚：
 * 1 − (1 − 底色)(1 − 补) = 按键 ⇒ 补 = 1 − (1 − 按键)/(1 − 底色)。底色不比按键薄（深色玻璃、「我的图片」）时不补。
 */
internal fun glassStripBoostAlpha(panelOpacity: Float, keyOpacity: Float): Float {
    val panel = panelOpacity.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: return 0f
    val key = keyOpacity.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: return 0f
    if (key <= panel || panel >= 1f) return 0f
    return (1f - (1f - key) / (1f - panel)).coerceIn(0f, 1f)
}

/**
 * 给候选栏这一条补底色：画的是键盘同一张玻璃底图（同一窗口坐标），只是再叠 [alpha]，
 * 所以纯色、渐变、图片主题都还是原来的样子，只是不再透出后面的应用。「柔化顶部边缘」照样渐隐。
 */
@Composable
private fun Modifier.glassStripBoost(alpha: Float): Modifier {
    val shared = com.kingzcheung.xime.ui.theme.LocalSharedKeyboardBackdrop.current
    val root = LocalView.current.rootView
    val backdrop = shared?.takeIf { it.windowRoot === root }
    val feather = com.kingzcheung.xime.ui.theme.LocalGlassTopFeather.current?.takeIf { it.windowRoot === root }
    val fallback = backdrop?.fallback ?: com.kingzcheung.xime.ui.theme.LocalMaterialPalette.current?.surface
    val themeBg = com.kingzcheung.xime.ui.theme.KeyboardThemes.getRenderingScheme(
        SettingsPreferences.getKeyboardTheme(LocalContext.current)
    ).keyboardBackground
    val layeredTheme = themeBg?.type == "gradient" || themeBg?.type == "image"
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val surfaceKey = remember { Any() }
    if (backdrop != null) DisposableEffect(backdrop.reportSurfaceTop, surfaceKey) {
        onDispose { backdrop.reportSurfaceTop(surfaceKey, null) }
    }
    if (fallback == null) return this
    return onGloballyPositioned {
        origin = it.positionInWindow()
        backdrop?.reportSurfaceTop?.invoke(surfaceKey, origin.y)
    }.then(com.kingzcheung.xime.ui.theme.motionRedrawIsolation(backdrop?.motion)).drawBehind {
        drawUnderTopFeather(feather?.top?.value?.minus(origin.y), feather?.heightPx ?: 0f) {
            val image = backdrop?.image?.takeIf { backdrop.frame.size.width > 0 && backdrop.frame.size.height > 0 }
            if (image == null) {
                // 渐变/图片皮肤在无共享底图时（悬浮或过渡帧）绝不用纯灰 fallback 糊住工具栏，避免顶部与键区皮肤断层。
                if (!layeredTheme) drawRect(fallback.copy(alpha = 1f), alpha = alpha)
            } else {
                val rawOffset = backdrop.frame.offsetIn(origin)
                val offset = if (rawOffset.y > 0f) androidx.compose.ui.geometry.Offset(rawOffset.x, 0f) else rawOffset
                val drawSize = if (rawOffset.y > 0f) androidx.compose.ui.unit.IntSize(
                    backdrop.frame.size.width,
                    (backdrop.frame.size.height + rawOffset.y.roundToInt()).coerceAtLeast(size.height.roundToInt()),
                ) else backdrop.frame.size
                if (!layeredTheme) {
                    clipRect(offset.x, offset.y, offset.x + drawSize.width,
                        offset.y + drawSize.height, androidx.compose.ui.graphics.ClipOp.Difference) {
                        drawRect(fallback.copy(alpha = 1f), alpha = alpha)
                    }
                }
                clipRect {
                    // 动态背景：和键盘本体同一个样子动。
                    withSharedBackdropMotion(backdrop, offset) {
                        translate(offset.x, offset.y) {
                            drawImage(image, dstSize = drawSize, alpha = alpha,
                                filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
                        }
                    }
                }
            }
        }
    }
}

private val studioPreeditFontCache = android.util.LruCache<String, androidx.compose.ui.text.font.FontFamily>(4)

@Composable
internal fun rememberStudioPreeditFontFamily(fileName: String?): androidx.compose.ui.text.font.FontFamily? {
    val context = LocalContext.current
    val clean = fileName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return remember(context, clean) {
        synchronized(studioPreeditFontCache) { studioPreeditFontCache.get(clean) } ?: runCatching {
            val file = com.kingzcheung.xime.settings.StudioFontManager.resolveFile(context, clean) ?: return@runCatching null
            val tf = android.graphics.Typeface.createFromFile(file) ?: return@runCatching null
            androidx.compose.ui.text.font.FontFamily(tf).also { ff ->
                synchronized(studioPreeditFontCache) { studioPreeditFontCache.put(clean, ff) }
            }
        }.getOrNull()
    }
}

/** 非聚焦窗口提供真实触控区域，点击编码不会抢走宿主编辑框焦点。支持贴边一体自适应和悬浮自由拖动/锁定两种模式。 */
@Composable
private fun PreeditPreview(text: String, visuals: CandidateBarVisuals, onEdit: ((Int?) -> Unit)?, bubbleColor: Color,
    /** 编码刚清空、窗口还没拆：气泡画成全透明，不能点，模糊也同时调成全透明（见 [PreeditBubbleHost]）。 */
    hidden: Boolean = false,
    underlineRanges: List<IntRange> = emptyList(),
    floatingEditor: (@Composable (PreeditEditorHostStyle) -> Unit)? = null,
    onBubbleTopInWindow: (Float?) -> Unit = {},
    docked: Boolean = false,
    dockedSurfaceFallback: Color = bubbleColor,
    correctedText: String = "",
    barLeftPx: Int = 0,
    barTopPx: Int = 0,
    barWidthPx: Int = 0,
    stripBoost: Float = 0f) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    // 放大后的候选栏里 dp 变大了，按屏宽限宽要换回同样的像素宽度。
    val screenWidth = (configuration.screenWidthDp / LocalCandidateBarScale.current).dp
    val margin = with(density) { if (docked) 0 else 4.dp.roundToPx() }
    val gap = with(density) { if (docked) 0 else 2.dp.roundToPx() }
    val rotation = LocalFloatingKeyboardRotation.current
    val studioStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val studioDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val customPreedit = if (docked) studioStyle.activeDockedPreedit() else studioStyle.activeFloatingPreedit()
    val glass = LocalKeyboardInputPreferences.current.frostedGlass.normalized()
    val resolvedBgColor = remember(customPreedit, studioDark, docked, dockedSurfaceFallback, bubbleColor, glass) {
        resolvePreeditBgColor(customPreedit, studioDark, docked, dockedSurfaceFallback, bubbleColor, glass)
    }
    // 悬浮模式的位置偏移与锁定状态（独立监听，拖动不触发整盘重组；旋转分支同样消费对齐与偏移）。
    val (floatingLocked, floatingOffsetState) = rememberFloatingPreeditOffsetState(context, isLandscape)
    var floatingOffsetDp by floatingOffsetState

    val dockedAlign = customPreedit.normalizedAlign()
    val liveOffsetX = if (docked) 0f else floatingOffsetDp.x
    val liveOffsetY = if (docked) 0f else floatingOffsetDp.y
    val offsetXPx = with(density) { liveOffsetX.dp.roundToPx() }
    val offsetYPx = with(density) { liveOffsetY.dp.roundToPx() }

    if (isFloatingRotated(rotation)) {
        RotatedPreeditPreview(
            text = text,
            visuals = visuals,
            onEdit = onEdit.takeUnless { hidden },
            rotation = rotation,
            gap = gap,
            screenWidth = screenWidth,
            bubbleColor = resolvedBgColor,
            labelModifier = if (hidden) HiddenPreeditBubble else Modifier,
            hidden = hidden,
            underlineRanges = underlineRanges,
            customStyle = customPreedit,
            docked = docked,
            correctedText = correctedText,
            dockedCardWidthPx = barWidthPx.toFloat(),
            dockedStripBoost = if (docked) stripBoost else 0f,
            align = dockedAlign,
            marginPx = margin,
            offsetXPx = offsetXPx,
            offsetYPx = offsetYPx,
            floatingEditor = if (hidden) null else floatingEditor,
            onBubbleTopInWindow = onBubbleTopInWindow,
        )
        return
    }

    val bubbleBounds = remember { mutableStateOf<IntRect?>(null) }
    val root = androidx.compose.ui.platform.LocalView.current.rootView
    val rootWidthPx = { root.width.takeIf { it > 0 } }
    val currentOnBubbleTop by rememberUpdatedState(onBubbleTopInWindow)
    DisposableEffect(Unit) { onDispose { currentOnBubbleTop(null) } }

    val lastAnchorWidthPx = remember { mutableStateOf<Int?>(null) }
    val dockedOffsetXInCard = remember { mutableStateOf(0f) }
    var measuredContentWidthPx by remember { mutableIntStateOf(0) }

    val liveShift = LocalFloatingKeyboardLiveShift.current
    val positionProvider = remember(
        docked, dockedAlign, margin, gap, offsetXPx, offsetYPx, barLeftPx, barTopPx, barWidthPx, measuredContentWidthPx, liveShift
    ) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
                layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val shift = liveShift?.invoke() ?: Offset.Zero
                val width = minOf(windowSize.width, rootWidthPx() ?: windowSize.width)
                val fullLeft = (if (barWidthPx > 0) barLeftPx else anchorBounds.left) + shift.x.roundToInt()
                val fullWidth = if (barWidthPx > 0) barWidthPx else anchorBounds.width
                val fullTop = (if (docked && barWidthPx > 0) barTopPx else anchorBounds.top) + shift.y.roundToInt()
                val contentW = if (popupContentSize.width > 0) popupContentSize.width else measuredContentWidthPx
                lastAnchorWidthPx.value = fullWidth
                val offset = computePreeditPlacement(
                    docked = docked,
                    dockedAlign = dockedAlign,
                    fullLeft = fullLeft,
                    fullTop = fullTop,
                    fullWidth = fullWidth,
                    windowWidth = width,
                    windowHeight = windowSize.height,
                    contentW = contentW,
                    contentH = popupContentSize.height,
                    margin = margin,
                    gap = gap,
                    offsetXPx = offsetXPx,
                    offsetYPx = offsetYPx,
                )
                if (docked) {
                    val relX = (offset.x - fullLeft).toFloat()
                    if (dockedOffsetXInCard.value != relX) dockedOffsetXInCard.value = relX
                }
                val bounds = IntRect(offset, IntSize(contentW, popupContentSize.height))
                if (bubbleBounds.value != bounds) bubbleBounds.value = bounds
                currentOnBubbleTop(offset.y.toFloat())
                return offset
            }
        }
    }

    val dockedSkin = LocalDockedPreeditSkin.current
    val hasCustomDockedBg = docked && (customPreedit.bgArgbFor(studioDark) != null || customPreedit.bgImageFileFor(studioDark) != null)
    val effectiveCornerDp = if (docked) 0.dp else (customPreedit.cornerRadiusDp ?: 8f).dp
    val customBgImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(customPreedit.bgImageFileFor(studioDark))
    val needsBlurBehind = floatingPreeditBlurBehind(glass) && customBgImage == null &&
        (if (docked && !hasCustomDockedBg) dockedSkin.frostedGlass.enabled else resolvedBgColor.alpha < 0.98f)
    if (needsBlurBehind) {
        val insetPx = if (docked) 0 else with(density) { 4.dp.roundToPx() }
        PreeditBubbleBlur(
            bubbleBounds.value?.let { IntRect(it.left, it.top + insetPx, it.right, it.bottom - insetPx) },
            glass.blurRadiusDp,
            with(density) { effectiveCornerDp.toPx() },
            hidden,
        )
    }

    val hostView = androidx.compose.ui.platform.LocalView.current
    var isDraggingFloating by remember { mutableStateOf(false) }
    val dragModifier = if (!docked && !floatingLocked && !hidden && floatingEditor == null) {
        Modifier.pointerInput(isLandscape, density, floatingLocked) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val pointerId = down.id
                val startPos = down.position
                val slop = viewConfiguration.touchSlop
                var releasedEarly = false
                var movedTooEarly = false
                val endedBeforeHold = withTimeoutOrNull(1000L) {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            releasedEarly = true
                            break
                        }
                        if ((change.position - startPos).getDistance() > slop) {
                            movedTooEarly = true
                            break
                        }
                    }
                    true
                }
                if (endedBeforeHold == null && !releasedEarly && !movedTooEarly) {
                    isDraggingFloating = true
                    triggerFloatingPreeditDragHaptic(context, hostView)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            val delta = change.positionChange()
                            if (delta != Offset.Zero) {
                                change.consume()
                                val dxDp = delta.x / density.density
                                val dyDp = delta.y / density.density
                                val maxMoveX = configuration.screenWidthDp.toFloat()
                                val maxMoveY = configuration.screenHeightDp.toFloat()
                                floatingOffsetDp = Offset(
                                    (floatingOffsetDp.x + dxDp).coerceIn(-maxMoveX, maxMoveX),
                                    (floatingOffsetDp.y + dyDp).coerceIn(-maxMoveY, maxMoveY * 0.5f),
                                )
                            }
                        }
                    } finally {
                        isDraggingFloating = false
                        val cur = floatingOffsetDp
                        com.kingzcheung.xime.settings.SettingsPreferences.setPreeditFloatingOffset(context, cur.x, cur.y, isLandscape)
                    }
                }
            }
        }
    } else Modifier

    Popup(popupPositionProvider = positionProvider, properties = preeditPopupProperties(hidden)) {
        PreeditWindowAlpha(hidden)
        val popupDensity = LocalDensity.current
        val maxWidth = if (docked) {
            lastAnchorWidthPx.value?.takeIf { it > 0 }?.let { px -> with(popupDensity) { px.toDp() } }
                ?: rootWidthPx()?.let { px -> with(popupDensity) { px.toDp() } }
                ?: screenWidth
        } else {
            rootWidthPx()?.let { px -> with(popupDensity) { (px - 2 * margin).coerceAtLeast(0).toDp() } }
                ?: (screenWidth - 16.dp)
        }
        val activeEditor = floatingEditor.takeUnless { hidden }
        val dragHighlight = if (isDraggingFloating && activeEditor == null) {
            Modifier.border(1.5.dp, visuals.accentColor, RoundedCornerShape(effectiveCornerDp))
        } else Modifier
        val trackWidthMod = Modifier.onSizeChanged {
            if (measuredContentWidthPx != it.width) measuredContentWidthPx = it.width
        }
        val outerModifier = if (docked) {
            Modifier.widthIn(max = maxWidth).then(trackWidthMod).then(if (hidden) HiddenPreeditBubble else Modifier)
        } else {
            Modifier.widthIn(max = maxWidth).then(trackWidthMod)
                .then(dragModifier)
                .then(if (hidden) HiddenPreeditBubble else Modifier)
        }
        PreeditLabel(
            text = text,
            visuals = visuals,
            onEdit = onEdit.takeUnless { hidden || isDraggingFloating || activeEditor != null },
            modifier = outerModifier,
            solidBackground = resolvedBgColor,
            maxLines = if (docked) 1 else PREEDIT_BUBBLE_MAX_LINES,
            underlineRanges = underlineRanges,
            customStyle = customPreedit,
            docked = docked,
            correctedText = correctedText,
            dockedCardWidthPx = (if (barWidthPx > 0) barWidthPx else lastAnchorWidthPx.value ?: 0).toFloat(),
            dockedOffsetXInCardPx = dockedOffsetXInCard.value,
            dockedStripBoost = if (docked) stripBoost else 0f,
            outerVerticalPadding = if (docked) 0.dp else 4.dp,
            surfaceOverlayModifier = dragHighlight,
            editor = activeEditor,
        )
    }
}

/**
 * 拼音气泡是单独的 Popup 小窗口。窗口一拆，系统会拿它最后一帧放退出动画：先往下沉一小段，约半秒才没；
 * 开窗口又要等系统加窗口、建画面。编码清空时先把气泡画成全透明、不接触摸，窗口保留 [PREEDIT_WINDOW_KEEP_MS]
 * 供连续打字直接复用；真停下来才拆窗口，拆的时候已经是透明的，退出动画播的是空白。
 */
@Composable
internal fun PreeditBubbleHost(visible: Boolean, bubble: @Composable (hidden: Boolean) -> Unit) {
    var windowOpen by remember { mutableStateOf(false) }
    if (visible) {
        SideEffect { windowOpen = true }
    } else if (windowOpen) {
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(PREEDIT_WINDOW_KEEP_MS)
            windowOpen = false
        }
    }
    if (visible || windowOpen) bubble(!visible)
}

/** 编码清空后透明气泡窗口留多久等下一个词（打字间的停顿一般在这之内）。 */
internal const val PREEDIT_WINDOW_KEEP_MS = 5_000L

/**
 * 拼音气泡浮窗属性：不抢焦点、不限平台默认宽；藏起来（透明、留着窗口等下一个词）时也不接触摸，
 * 点到那块的手指照常落到应用上。改 flags 不换窗口，Compose 只更新窗口参数。
 */
private val PreeditPopupShown = PopupProperties(
    flags = android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        android.view.WindowManager.LayoutParams.FLAG_IGNORE_CHEEK_PRESSES,
    dismissOnBackPress = false,
    dismissOnClickOutside = false,
    usePlatformDefaultWidth = false,
)
private val PreeditPopupHidden = PopupProperties(
    flags = android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        android.view.WindowManager.LayoutParams.FLAG_IGNORE_CHEEK_PRESSES or
        android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
    dismissOnBackPress = false,
    dismissOnClickOutside = false,
    usePlatformDefaultWidth = false,
)
private val PreeditPopupShownUnclipped = PopupProperties(
    flags = android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        android.view.WindowManager.LayoutParams.FLAG_IGNORE_CHEEK_PRESSES or
        android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
    dismissOnBackPress = false,
    dismissOnClickOutside = false,
    usePlatformDefaultWidth = false,
)
private val PreeditPopupHiddenUnclipped = PopupProperties(
    flags = android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        android.view.WindowManager.LayoutParams.FLAG_IGNORE_CHEEK_PRESSES or
        android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
        android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
    dismissOnBackPress = false,
    dismissOnClickOutside = false,
    usePlatformDefaultWidth = false,
)

internal fun preeditPopupProperties(hidden: Boolean, clipped: Boolean = true): PopupProperties = when {
    clipped -> if (hidden) PreeditPopupHidden else PreeditPopupShown
    else -> if (hidden) PreeditPopupHiddenUnclipped else PreeditPopupShownUnclipped
}

/**
 * 隐藏复用的拼音气泡窗口必须将整窗 alpha 设为 0f，避免 Android 12+ / 三星将其判为不受信任的触摸遮挡而吞掉点击。
 */
@Composable
internal fun PreeditWindowAlpha(hidden: Boolean) {
    val root = LocalView.current.rootView
    SideEffect { applyPopupWindowAlpha(root, if (hidden) 0f else 1f) }
}

/** Compose Popup 根视图直接持有窗口的 LayoutParams，更新 alpha 并关闭系统默认弹窗动画。 */
internal fun applyPopupWindowAlpha(root: android.view.View, alpha: Float) {
    val params = root.layoutParams as? android.view.WindowManager.LayoutParams ?: return
    val needsAlpha = params.alpha != alpha
    val needsNoAnim = params.windowAnimations != 0
    if (!needsAlpha && !needsNoAnim) return
    params.alpha = alpha
    params.windowAnimations = 0
    if (!root.isAttachedToWindow) return
    runCatching {
        (root.context.getSystemService(android.content.Context.WINDOW_SERVICE) as android.view.WindowManager)
            .updateViewLayout(root, params)
    }
}

/** 透明且没有语义节点：测试和无障碍都当气泡已经没了。 */
private val HiddenPreeditBubble = Modifier.alpha(0f).clearAndSetSemantics {}

/** 半透明拼音底色上的字要不要垫光晕：实底或没有底色时不垫。 */
internal fun floatingPreeditHalo(text: Color, background: Color?): GlassTextHalo? =
    background?.takeIf { it.alpha < 1f }?.let { glassTextHalo(listOf(text), it.copy(alpha = 1f), it.alpha) }

/** 拼音气泡最多排几行；再长就在气泡里上下滚，始终露出光标所在的那行（没有光标时露出最后一行）。 */
private const val PREEDIT_BUBBLE_MAX_LINES = 3

/**
 * 拼音气泡的底色：按键颜色叠在键盘底色上、不透明，和键盘上的按键一个样（用户 10-31：原来是按键色再打六折，
 * 应用画面在气泡后面时拼音看不清；三星、Gboard 的气泡都是实底）。开着玻璃、气泡下面垫了实时模糊时最多 0.9。
 * [opacity] 是设置里的「拼音气泡不透明度」（默认 1，喜欢透的可以调低，用户 11-01）。
 */
internal fun preeditBubbleColor(surface: Color, key: Color, blurBehind: Boolean, opacity: Float = 1f): Color {
    val base = surface.copy(alpha = 1f)
    val solid = if (key == Color.Unspecified || key.alpha == 0f) base
        else key.compositeOver(base).copy(alpha = 1f)
    val alpha = opacity.coerceIn(0f, 1f).let { if (blurBehind) minOf(it, PREEDIT_BUBBLE_GLASS_ALPHA) else it }
    return solid.copy(alpha = alpha)
}

internal const val PREEDIT_BUBBLE_GLASS_ALPHA = 0.9f

/** 开着玻璃且模糊半径够大时，浮在应用上的拼音气泡、拼音编辑条下面都垫一块实时模糊。 */
internal fun floatingPreeditBlurBehind(glass: com.kingzcheung.xime.settings.FrostedGlassConfig): Boolean =
    glass.normalized().let { it.enabled && it.blurRadiusDp >= 1f }

/**
 * 浮在应用上面的拼音底色：键盘上方的拼音气泡和点开后的拼音编辑条用同一个颜色、同一个不透明度
 * （设置里的「拼音气泡不透明度」，默认 80%），点拼音编辑时不会从实底忽然变透（用户 11-16）。
 */
@Composable
internal fun floatingPreeditColor(surface: Color, key: Color): Color {
    val prefs = LocalKeyboardInputPreferences.current
    return preeditBubbleColor(surface, key, floatingPreeditBlurBehind(prefs.frostedGlass), prefs.preeditBubbleOpacity)
}

/**
 * 编码清空、气泡变透明的那几帧里模糊窗口的透明度。模糊也是单独的小窗口，原来这一刻就拆掉，
 * 系统拿它最后一帧放退出动画，模糊比拼音晚一拍才没（用户 11-08 转来的反馈）。现在同一帧调成全透明，
 * 跟气泡窗口一起拆，退出动画播的也是空白。
 */
internal fun preeditBubbleBlurAlpha(hidden: Boolean): Float = if (hidden) 0f else 1f

/** 拼音气泡下面的实时模糊：和键盘卡片的玻璃同一种子窗口，放在输入法窗口下面，只模糊气泡那一块应用画面。 */
@Composable
internal fun PreeditBubbleBlur(region: IntRect?, blurRadiusDp: Float, cornerRadiusPx: Float, hidden: Boolean = false) {
    val view = LocalView.current
    val context = LocalContext.current
    // 模糊半径按屏幕真实密度算，和键盘卡片那块一样；候选栏放大只放大气泡，不改模糊强度。
    val radiusPx = (blurRadiusDp * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
    val blur = remember(view) {
        com.kingzcheung.xime.service.ImeGlassBlurWindow(context, "preedit-bubble") { view.rootView }
    }
    DisposableEffect(blur) {
        blur.setVisible(true)
        onDispose { blur.dispose() }
    }
    SideEffect {
        val showBlur = !hidden && region != null
        blur.setOpacity(preeditBubbleBlurAlpha(hidden || region == null))
        blur.setVisible(showBlur)
        blur.configure(true, radiusPx, cornerRadiusPx)
        blur.setRegion(region?.let { android.graphics.Rect(it.left, it.top, it.right, it.bottom) })
    }
}

/**
 * 悬浮键盘转过时的拼音气泡：仍贴在候选栏左上方，但跟键盘一起倾斜。
 * Popup 的锚点是转过后的候选栏原点，气泡中心按同一角度转到窗口坐标；窗口取转后的外接框，里面再把气泡转过去。
 */
@Composable
private fun RotatedPreeditPreview(text: String, visuals: CandidateBarVisuals, onEdit: ((Int?) -> Unit)?,
    rotation: Float, gap: Int, screenWidth: androidx.compose.ui.unit.Dp, bubbleColor: Color,
    labelModifier: Modifier = Modifier,
    hidden: Boolean = false,
    underlineRanges: List<IntRange> = emptyList(),
    customStyle: com.kingzcheung.xime.settings.StudioPreeditStyleConfig = com.kingzcheung.xime.settings.StudioPreeditStyleConfig.EMPTY,
    docked: Boolean = false,
    correctedText: String = "",
    dockedCardWidthPx: Float = 0f,
    dockedStripBoost: Float = 0f,
    align: String = com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_LEFT,
    marginPx: Int = 0,
    offsetXPx: Int = 0,
    offsetYPx: Int = 0,
    floatingEditor: (@Composable (PreeditEditorHostStyle) -> Unit)? = null,
    onBubbleTopInWindow: (Float?) -> Unit = {}) {
    val labelSize = remember { IntArray(2) }
    val currentOnBubbleTop by rememberUpdatedState(onBubbleTopInWindow)
    DisposableEffect(Unit) { onDispose { currentOnBubbleTop(null) } }
    val positionProvider = remember(rotation, gap, docked, align, marginPx, offsetXPx, offsetYPx, dockedCardWidthPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
                layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val barW = if (dockedCardWidthPx > 0f) dockedCardWidthPx else anchorBounds.width.toFloat()
                val baseLocalX = when (align) {
                    com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_CENTER -> barW / 2f
                    com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_RIGHT ->
                        (barW - (if (docked) 0f else marginPx.toFloat()) - labelSize[0] / 2f).coerceAtLeast(labelSize[0] / 2f)
                    else -> labelSize[0] / 2f
                }
                val baseLocalY = -(labelSize[1] / 2f + if (docked) 0f else gap.toFloat())
                val localX = baseLocalX + if (docked) 0f else offsetXPx.toFloat()
                val localY = baseLocalY + if (docked) 0f else offsetYPx.toFloat()
                val (cx, cy) = rotatePoint(localX, localY, 0f, 0f, rotation)
                return IntOffset((anchorBounds.left + cx - popupContentSize.width / 2f).roundToInt(),
                    (anchorBounds.top + cy - popupContentSize.height / 2f).roundToInt()).also { offset ->
                    currentOnBubbleTop(offset.y.toFloat())
                }
            }
        }
    }
    Popup(popupPositionProvider = positionProvider, properties = preeditPopupProperties(hidden, clipped = false)) {
        PreeditWindowAlpha(hidden)
        Box(Modifier.layout { measurable, _ ->
            val placeable = measurable.measure(androidx.compose.ui.unit.Constraints())
            labelSize[0] = placeable.width
            labelSize[1] = placeable.height
            val c = kotlin.math.abs(kotlin.math.cos(Math.toRadians(rotation.toDouble()))).toFloat()
            val s = kotlin.math.abs(kotlin.math.sin(Math.toRadians(rotation.toDouble()))).toFloat()
            val boxWidth = kotlin.math.ceil(placeable.width * c + placeable.height * s).toInt().coerceAtLeast(1)
            val boxHeight = kotlin.math.ceil(placeable.width * s + placeable.height * c).toInt().coerceAtLeast(1)
            layout(boxWidth, boxHeight) {
                placeable.placeWithLayer((boxWidth - placeable.width) / 2, (boxHeight - placeable.height) / 2) {
                    rotationZ = rotation
                }
            }
        }) {
            val rotatedModifier = if (docked) {
                Modifier.widthIn(max = screenWidth).then(labelModifier)
            } else {
                Modifier.widthIn(max = screenWidth - 16.dp).then(labelModifier)
            }
            PreeditLabel(
                text = text,
                visuals = visuals,
                onEdit = onEdit.takeUnless { floatingEditor != null },
                modifier = rotatedModifier,
                solidBackground = bubbleColor,
                maxLines = if (docked) 1 else PREEDIT_BUBBLE_MAX_LINES,
                underlineRanges = underlineRanges,
                customStyle = customStyle,
                docked = docked,
                correctedText = correctedText,
                dockedCardWidthPx = dockedCardWidthPx,
                dockedStripBoost = dockedStripBoost,
                outerVerticalPadding = if (docked) 0.dp else 4.dp,
                editor = floatingEditor,
            )
        }
    }
}

/** Shared by the screen keyboard preview and the hardware caret surface. */
@Composable
internal fun PreeditLabel(text: String, visuals: CandidateBarVisuals, onEdit: ((Int?) -> Unit)? = null,
    modifier: Modifier = Modifier, followTextTail: Boolean = false,
    /** 键盘上方的拼音气泡/贴边区：给了就用这个底色，字色按它调到看得清。 */
    solidBackground: Color? = null,
    /** 大于 1 时放不下就折行，最多这么多行，再多在里面上下滚。 */
    maxLines: Int = 1,
    underlineRanges: List<IntRange> = emptyList(),
    customStyle: com.kingzcheung.xime.settings.StudioPreeditStyleConfig = com.kingzcheung.xime.settings.StudioPreeditStyleConfig.EMPTY,
    docked: Boolean = false,
    correctedText: String = "",
    dockedCardWidthPx: Float = 0f,
    dockedOffsetXInCardPx: Float = 0f,
    dockedStripBoost: Float = 0f,
    /** 悬浮气泡外层上下留白：放在 clickable 之后，避免弹窗边缘出现吞触摸死区。 */
    outerVerticalPadding: androidx.compose.ui.unit.Dp = 0.dp,
    surfaceOverlayModifier: Modifier = Modifier,
    editor: (@Composable (PreeditEditorHostStyle) -> Unit)? = null) {
    val scrollState = rememberScrollState()
    // The input preview must expose newly typed syllables once it reaches the available width.
    // A manual scroll remains untouched until the text or viewport changes.
    LaunchedEffect(text, followTextTail, scrollState.maxValue, docked) {
        if ((followTextTail || docked) && scrollState.maxValue != Int.MAX_VALUE) {
            scrollState.scrollTo(scrollState.maxValue)
        }
    }
    val studioStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val studioTypo = studioStyle.activeTypography()
    val studioDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val dockedSkin = LocalDockedPreeditSkin.current
    val cornerRadius = if (docked) 0.dp else (customStyle.cornerRadiusDp ?: 8f).dp
    val shape = if (docked) androidx.compose.ui.graphics.RectangleShape else RoundedCornerShape(cornerRadius)
    val minHeight = (customStyle.heightDp ?: if (docked) 28f else PreeditStyle.SurfaceHeight.value).dp
    val hPadding = (customStyle.horizontalPaddingDp ?: if (docked) 12f else 10f).dp
    val bgImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.bgImageFileFor(studioDark))
    val inheritKeyboardSkin = docked && bgImage == null && customStyle.bgArgbFor(studioDark) == null
    val bgImageAlpha = (customStyle.bgImageAlpha ?: 1f).coerceIn(0.1f, 1f)
    val borderWidth = (customStyle.borderWidthDp ?: 0f).dp
    val borderColor = customStyle.borderArgbFor(studioDark)?.let(::Color)
        ?: visuals.textColor.copy(alpha = 0.22f)

    val background = if (visuals.preeditBackgroundColor != Color.Unspecified) visuals.preeditBackgroundColor
        else if (visuals.textColor.luminance() > 0.5f) Color(0xFF2D2F31) else Color(0xFFFAFAFA)
    val borderModifier = if (borderWidth > 0.dp) {
        if (docked) {
            Modifier.drawBehind {
                val stroke = borderWidth.toPx()
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(stroke / 2f, size.height)
                    lineTo(stroke / 2f, stroke / 2f)
                    lineTo(size.width - stroke / 2f, stroke / 2f)
                    lineTo(size.width - stroke / 2f, size.height)
                }
                drawPath(path, borderColor, style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke))
            }
        } else {
            Modifier.border(borderWidth, borderColor, shape)
        }
    } else Modifier

    val inheritedBgModifier = if (inheritKeyboardSkin) {
        val skinFallback = dockedSkin.keyboardBgColor.takeUnless { it == Color.Unspecified } ?: solidBackground ?: background
        val skinGlass = if (customStyle.bgAlpha != null && dockedSkin.frostedGlass.enabled) {
            dockedSkin.frostedGlass.copy(backgroundOpacity = customStyle.bgAlpha.coerceIn(0f, 1f), lightPanelCustom = true)
        } else dockedSkin.frostedGlass
        if (dockedSkin.candidateBarBgColor.alpha > 0.01f) {
            val cbColor = customStyle.bgAlpha?.let { dockedSkin.candidateBarBgColor.copy(alpha = it.coerceIn(0f, 1f)) }
                ?: dockedSkin.candidateBarBgColor
            Modifier.heightIn(min = minHeight).clip(shape).background(cbColor).then(borderModifier)
        } else {
            Modifier
                .heightIn(min = minHeight)
                .clip(shape)
                .keyboardBackgroundAboveCard(
                    background = dockedSkin.themeBackground,
                    isDark = dockedSkin.isDark,
                    fallbackColor = skinFallback,
                    cardWidthPx = dockedCardWidthPx,
                    cardHeightPx = dockedSkin.keyboardHeightPx,
                    tabOffsetXInCardPx = dockedOffsetXInCardPx,
                    frostedGlass = skinGlass,
                    alphaOverride = customStyle.bgAlpha,
                )
                .then(if (dockedStripBoost > 0f && customStyle.bgAlpha == null) Modifier.glassStripBoost(dockedStripBoost) else Modifier)
                .then(if (dockedSkin.customKeyboardBg && !dockedSkin.frostedGlass.enabled && dockedSkin.themeBackground?.type != "image") {
                    val c = customStyle.bgAlpha?.let { dockedSkin.keyboardBgColor.copy(alpha = it.coerceIn(0f, 1f)) }
                        ?: dockedSkin.keyboardBgColor
                    Modifier.background(c)
                } else Modifier)
                .then(borderModifier)
        }
    } else {
        solidBackground?.let {
            Modifier.heightIn(min = minHeight).clip(shape).background(it).then(borderModifier)
        } ?: Modifier.preeditSurface(background)
    }
    val surfaceBg = inheritedBgModifier
    val innerHorizontalPadding = if (solidBackground != null || inheritKeyboardSkin) Modifier.padding(horizontal = hPadding) else Modifier
    val textColor = when {
        inheritKeyboardSkin -> visuals.textColor
        solidBackground != null -> if (visuals.preserveTextColor) visuals.textColor.copy(alpha = 1f)
            else readableThemeText(visuals.textColor, solidBackground.copy(alpha = 1f))
        else -> visuals.textColor.copy(alpha = if (visuals.opaqueComments) 1f else 0.9f)
    }
    val tap = remember { PreeditTapPoint() }
    val slop = with(LocalDensity.current) { PreeditTapSlop.toPx() }
    val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
    val customFontFamily = rememberStudioPreeditFontFamily(customStyle.fontFile)

    Box(
        modifier
            .testTag(if (docked) "preedit-line" else "candidate-preedit")
            .then(if (onEdit != null && editor == null) tap.record().clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = "编辑拼音",
                onClick = { onEdit(tap.lettersBefore(slop)) },
            ) else Modifier)
            .then(if (outerVerticalPadding > 0.dp) Modifier.padding(vertical = outerVerticalPadding) else Modifier)
            .then(surfaceBg)
            .then(surfaceOverlayModifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (bgImage != null) {
            val bgAnimated = rememberStudioAnimatedSkin(bgImage)
            val bgCrop = customStyle.bgImageCropFor(studioDark)
            if (bgAnimated != null || bgCrop != null) {
                val cropTransform = bgCrop ?: com.kingzcheung.xime.settings.StudioImageCropTransform.DEFAULT
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .drawBehind {
                            val srcW = (bgAnimated?.width ?: bgImage.width).toFloat().coerceAtLeast(1f)
                            val srcH = (bgAnimated?.height ?: bgImage.height).toFloat().coerceAtLeast(1f)
                            val b = cropTransform.computeDrawBounds(srcW, srcH, size.width, size.height)
                            val dstOffset = androidx.compose.ui.unit.IntOffset(b.left.roundToInt(), b.top.roundToInt())
                            val dstSize = androidx.compose.ui.unit.IntSize(
                                b.width.roundToInt().coerceAtLeast(1),
                                b.height.roundToInt().coerceAtLeast(1),
                            )
                            if (bgAnimated != null) {
                                drawStudioAnimatedSkin(bgAnimated, dstOffset, dstSize, bgImageAlpha)
                            } else {
                                clipRect(left = 0f, top = 0f, right = size.width, bottom = size.height) {
                                    drawImage(
                                        image = bgImage,
                                        dstOffset = dstOffset,
                                        dstSize = dstSize,
                                        alpha = bgImageAlpha,
                                    )
                                }
                            }
                        },
                )
            } else {
                Image(
                    bitmap = bgImage,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = bgImageAlpha,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }
        BoxWithConstraints(
            modifier = innerHorizontalPadding,
            contentAlignment = Alignment.CenterStart,
        ) {
        val shownText = if (onEdit != null || editor != null) com.kingzcheung.xime.rime.pinyinPreviewText(text) else text
        val effectivePreeditColor = customStyle.textArgbFor(studioDark)?.let(::Color)
            ?: textColor
        val effectivePreeditWeight = customStyle.resolvedWeight(studioTypo.preeditWeightOr(FontWeight.Normal))
        val textStyle = LocalTextStyle.current.copy(
            shadow = if (solidBackground != null) null else visuals.textShadow,
            fontFamily = customFontFamily ?: AppFonts.candidateFontFamily,
            fontWeight = effectivePreeditWeight,
        )
        val baseFontSp = if (docked) 14f else PreeditStyle.FontSize.value
        val scale = customStyle.textScale ?: studioTypo.preeditTextScale ?: 1f
        val fontSize = (baseFontSp * scale).sp
        val lineHeight = fontSize * 1.35f
        if (editor != null) {
            editor(
                PreeditEditorHostStyle(
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                    textColor = effectivePreeditColor,
                    textStyle = textStyle,
                    maxLines = maxLines,
                    closeButtonSize = 24.dp,
                    closeIconSize = 16.dp,
                    correctedText = correctedText,
                    correctionFullScheme = LocalCorrectionFullScheme.current,
                    barScale = LocalCandidateBarScale.current,
                ),
            )
        } else {
        val rawCaret = shownText.indexOf(com.kingzcheung.xime.service.PREEDIT_CARET)
        val cleanShownText = if (rawCaret >= 0) shownText.removeRange(rawCaret, rawCaret + 1) else shownText
        val needsWrap = if (maxLines > 1 && cleanShownText.contains('\'') && constraints.hasBoundedWidth) {
            val singleLineWidth = remember(cleanShownText, fontSize, textStyle) {
                textMeasurer.measure(
                    text = cleanShownText,
                    style = textStyle.copy(fontSize = fontSize, lineHeight = lineHeight),
                    maxLines = 1,
                    softWrap = false,
                ).size.width
            }
            singleLineWidth > constraints.maxWidth
        } else false
        val cleanDisplayText = if (needsWrap) cleanShownText.replace("'", "'\u200B") else cleanShownText
        val caretOffset = rawCaret.takeIf { it >= 0 }?.let { offset ->
            if (!needsWrap) offset else offset + cleanShownText.take(offset).count { it == '\'' }
        }
        val caretVisibleState = remember { mutableStateOf(true) }
        LaunchedEffect(caretOffset) {
            caretVisibleState.value = true
            if (caretOffset == null) return@LaunchedEffect
            while (true) {
                kotlinx.coroutines.delay(530)
                caretVisibleState.value = !caretVisibleState.value
            }
        }
        val caretBaseColor = if (colorsClose(visuals.accentColor, effectivePreeditColor)) visuals.selectedTextColor else visuals.accentColor
        val annotated = if (correctedText.isNotEmpty()) {
            applyUnderlineRanges(
                preeditErrorAnnotatedString(cleanDisplayText, correctedText, LocalCorrectionFullScheme.current),
                underlineRanges,
            )
        } else {
            applyUnderlineRanges(AnnotatedString(cleanDisplayText), underlineRanges)
        }
        val selHighlight = LocalPreeditSyllableHighlight.current.value
        val selectionRange = preeditSelectionRange(
            text = cleanDisplayText,
            owner = LocalSentenceSelection.current.value ?: selHighlight?.sentenceOwner,
            syllableTokenIndex = selHighlight?.syllableTokenIndex,
            sentenceSubToken = selHighlight?.sentenceSubToken,
        )
        val selectionFill = candidateSentenceSelectionFill(visuals.accentColor, visuals.isDarkTheme)
        var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
        val drawSelectionAndCaret = Modifier
            .drawSentenceSelectionBehind({ layout?.takeIf { it.layoutInput.text.text == annotated.text } }, selectionRange, selectionFill)
            .then(if (caretOffset == null) Modifier else Modifier.drawBehind {
                if (!caretVisibleState.value) return@drawBehind
                layout?.takeIf { it.layoutInput.text.text == cleanDisplayText }
                    ?.getCursorRect(caretOffset.coerceIn(0, cleanDisplayText.length))
                    ?.let {
                        drawLine(caretBaseColor, androidx.compose.ui.geometry.Offset(it.left, it.top),
                            androidx.compose.ui.geometry.Offset(it.left, it.bottom), 2.dp.toPx())
                    }
            })
        if (maxLines <= 1) {
            Text(annotated, color = effectivePreeditColor, fontSize = fontSize, maxLines = 1,
                softWrap = false, style = textStyle, onTextLayout = { layout = it; tap.layout(it) },
                modifier = Modifier.horizontalScroll(scrollState).then(drawSelectionAndCaret).then(tap.textModifier())
                    .testTag(if (docked && correctedText.isNotEmpty()) "preedit-line-correction" else if (docked) "preedit-line-text" else "candidate-preedit-text"))
        } else {
            val density = LocalDensity.current
            val viewportPx = with(density) { (lineHeight * maxLines).roundToPx() }
            val lines = rememberScrollState()
            LaunchedEffect(cleanDisplayText, caretOffset, layout, lines.maxValue) {
                val result = layout ?: return@LaunchedEffect
                if (lines.maxValue == 0 || lines.maxValue == Int.MAX_VALUE) return@LaunchedEffect
                val target = if (caretOffset == null || caretOffset > result.layoutInput.text.length) lines.maxValue else {
                    val line = result.getLineForOffset(caretOffset.coerceAtMost(result.layoutInput.text.length))
                    val top = result.getLineTop(line).roundToInt()
                    val bottom = result.getLineBottom(line).roundToInt()
                    when {
                        top < lines.value -> top
                        bottom > lines.value + viewportPx -> bottom - viewportPx
                        else -> lines.value
                    }
                }
                lines.scrollTo(target.coerceIn(0, lines.maxValue))
            }
            Text(annotated, color = effectivePreeditColor, fontSize = fontSize, lineHeight = lineHeight,
                softWrap = true, style = textStyle, onTextLayout = { layout = it; tap.layout(it) },
                modifier = Modifier.padding(vertical = 4.dp)
                    .heightIn(max = with(density) { viewportPx.toDp() })
                    .verticalScroll(lines, enabled = lines.maxValue > 0).then(drawSelectionAndCaret).then(tap.textModifier()).testTag("candidate-preedit-text"))
        }
        }
        }
    }
}

/** 选中底色上一次对应的候选组和选中项；只是记录，不触发重组。 */
private class HighlightMove {
    var candidates: List<String>? = null
    var index = -1
    var animateNext = false
}

/** Layout history only; updating it after composition must not schedule another recomposition. */
private class CandidateStripViewport { var firstIndex: Int = 0 }

/** [completeCount] 个候选连同注释完整可读，展开页从它们之后接着排。
 * [tailPadding]：能滑的候选行末尾补的空白（像素），滑到最末时最后一屏也从一个完整的候选开始。 */
private class CandidateStripWindow(val split: CandidateWindowSplit, val completeCount: Int, val tailPadding: Int = 0,
    val glossBodyWidthAt: ((Int) -> Int?)? = null, val fits: Map<Int, CandidateFit> = emptyMap())

/**
 * 比整条候选栏还宽的长候选（多为整句）怎么放下：先缩小字号，最小到原字号的 3/4；还放不下就缩到两行。
 * 极长句连最小两行字号也放不下时，保底维持最小两行字号并在栏宽内加省略号截断，不弹回原字号单行溢出。
 * 放得下的候选不受影响。[textWidth] 只在两行时用于折行。
 */
class CandidateFit(val fontSize: androidx.compose.ui.unit.TextUnit, val twoLines: Boolean,
    val textWidth: Int, val totalWidth: Int,
    /** 带着拼音注释（或纠错）怎么缩都放不下：这个候选不画注释，字本身缩字或折两行露全。拼音在拼音栏里还看得到。 */
    val hideSecondary: Boolean = false,
    /** 极长句保底截断（末尾带省略号）：栏里未完整展示，展开页仍从该候选开始排以便看全。 */
    val ellipsized: Boolean = false)

/** 两行时的行高（字号的倍数）。 */
private const val CANDIDATE_TWO_LINE_SPACING = 1.12f

/** 长候选一行缩字的下限（原字号的倍数）。 */
private const val CANDIDATE_SHRINK_FLOOR = 0.75f

/** 长候选缩到两行时字号的下限（原字号的倍数）。 */
private const val CANDIDATE_TWO_LINE_FLOOR = 0.6f

/** 两行候选允许占用的高度：普通 44dp 留 4dp 上下空隙；极简拼音行 32dp 不再二次扣减。 */
internal fun candidateTwoLineHeight(rowHeight: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
    (rowHeight - 4.dp).coerceAtLeast(minOf(rowHeight, 32.dp))

/** 计算长候选两行缩放的字号区间 (maxSp, minSp)，按单次内边距扣减避免极简拼音行下限倒挂。 */
internal fun candidateTwoLineFontRange(
    fontSizeSp: Float,
    twoLineHeightDp: Float,
    fontScale: Float,
): Pair<Float, Float> {
    val safeScale = fontScale.coerceAtLeast(0.5f)
    val contentDp = (twoLineHeightDp - CANDIDATE_ITEM_VERTICAL_PADDING.value * 2f).coerceAtLeast(16f)
    val capSp = contentDp / (2f * CANDIDATE_TWO_LINE_SPACING * safeScale)
    val maxSp = kotlin.math.floor(minOf(fontSizeSp * CANDIDATE_SHRINK_FLOOR, capSp) * 2f) / 2f
    val minSp = (kotlin.math.floor(minOf(fontSizeSp * CANDIDATE_TWO_LINE_FLOOR, maxSp) * 2f) / 2f)
        .coerceAtLeast(9.5f)
    return maxOf(maxSp, minSp) to minSp
}

/** One measured row. Keyboard focus can move its window without changing candidate identities. */
@Composable
internal fun FixedCandidateStrip(
    candidates: List<String>, associations: List<String> = emptyList(), comments: List<String>, visuals: CandidateBarVisuals,
    callbacks: CandidateBarCallbacks, fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
    highlightIndex: Int = 0,
    showNumberLabels: Boolean = false,
    itemSpacing: androidx.compose.ui.unit.Dp = 4.dp,
    /** 分体中缝（窗口横坐标）；候选先排左侧，越过中缝接着排右侧。 */
    gapWindowX: Pair<Float, Float>? = null,
    /** 能左右滑动看后面的候选；右边放不下的候选照常显示、被栏边裁掉，滑过去看全。分体中缝时不滑。 */
    scrollable: Boolean = false,
    /** 手指开始滑候选栏（展开着的话收起展开页，免得同一个候选出现两次）。 */
    onUserScroll: (() -> Unit)? = null,
    /** 滑到最后几个候选了（接着加载展开列表）。 */
    onNearEnd: (() -> Unit)? = null,
    /** 换了这个值（新的编码）就回到最前面。 */
    scrollKey: Any? = null,
    /** 每个候选左右的留白，见 [rememberCandidateItemPadding]。 */
    itemPadding: androidx.compose.ui.unit.Dp = CANDIDATE_ITEM_PADDING,
    /** 候选栏已按页面定好的注释显示方式（手写里「自动」按显示）；不传就按设置。 */
    commentMode: CandidateCommentMode? = null,
    commentsAreGlosses: Boolean = false,
    /**
     * 最右一个候选字放得下、只有释义被栏边裁掉时也算「显示了」（实体键盘按这个数分组翻页）。
     * 不算的话每画一次少报一个，下一组少给一个，一路缩到只剩一个（用户 11-19：开「拼音显示英文」只剩一个候选）。
     */
    glossEdgeCounts: Boolean = false,
    cachedTextWidths: CandidateTextWidths? = null,
) {
    val measurer = rememberTextMeasurer()
    var stripOriginX by remember { mutableStateOf(Float.NaN) }
    val density = LocalDensity.current
    // 排窗口只要宽度：只算固有宽度、跨按键记着（见 CandidateTextWidths）；两行排版仍用 measurer。
    val fontFamilyResolver = androidx.compose.ui.platform.LocalFontFamilyResolver.current
    val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
    val localTextWidths = remember(density, fontFamilyResolver, layoutDirection) {
        if (cachedTextWidths != null) null else candidateTextWidths(density, fontFamilyResolver, layoutDirection)
    }
    val textWidths = cachedTextWidths ?: localTextWidths!!
    val inheritedTextStyle = LocalTextStyle.current
    val commentsAllowed = rememberCandidateCommentsAllowed().let { commentMode ?: it }
    // 选中底色由整条统一画，且坐标严格保存在条内局部坐标系（localBoundingBoxOf），
    // 彻底避免悬浮候选窗从贴底切到悬浮或拖动移位时，因 root 坐标与 stripOrigin 错帧导致选中框闪到第 2 个候选。
    val stripCoords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    var focusedBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    // 滑动时选中的候选滑出了候选栏：底色先不画，滑回来再画。
    var focusedOnScreen by remember { mutableStateOf(true) }
    fun updateFocusedFrom(child: androidx.compose.ui.layout.LayoutCoordinates) {
        val parent = stripCoords[0]
        if (parent != null && parent.isAttached && child.isAttached) {
            focusedBounds = parent.localBoundingBoxOf(child, clipBounds = false)
            focusedOnScreen = true
        }
    }
    val highlightBox = remember { androidx.compose.animation.core.Animatable(androidx.compose.ui.geometry.Rect.Zero,
        androidx.compose.ui.geometry.Rect.VectorConverter) }
    var highlightShown by remember { mutableStateOf(false) }
    // 只有同一组候选里换了选中项才滑；在组合时记下，等新位置量出来再决定滑还是直接落。
    val highlightMove = remember { HighlightMove() }
    if (highlightMove.candidates != candidates) highlightMove.animateNext = false
    else if (highlightMove.index != highlightIndex) highlightMove.animateNext = true
    highlightMove.candidates = candidates
    highlightMove.index = highlightIndex
    // 位置只在这里读，不让候选栏因为量位置而多重组一次。
    androidx.compose.runtime.LaunchedEffect(highlightBox) {
        androidx.compose.runtime.snapshotFlow { focusedBounds }.collectLatest { target ->
            if (target == null) return@collectLatest
            if (highlightShown && highlightMove.animateNext) {
                highlightMove.animateNext = false
                highlightBox.animateTo(target, androidx.compose.animation.core.tween(CANDIDATE_SLIDE_MS * 2,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing))
            } else { highlightBox.snapTo(target); highlightShown = true }
        }
    }
    val highlightFill = candidateHighlightFill(visuals.accentColor, visuals.isDarkTheme)
    val sentenceSelectionState = LocalSentenceSelection.current
    val sentenceCandidateHighlight = LocalSentenceCandidateHighlight.current
    var localSentenceDragging by remember(candidates) { mutableStateOf(false) }
    val stripCallbacks = remember(callbacks) {
        callbacks.copy(
            onSentenceSelectionChange = callbacks.onSentenceSelectionChange?.let { cb ->
                { start, end -> localSentenceDragging = true; cb(start, end) }
            },
            onSentenceSelectionEnd = callbacks.onSentenceSelectionEnd?.let { cb ->
                { localSentenceDragging = false; cb() }
            },
        )
    }
    val all = candidates + associations
    // 纯联想态（candidates 为空）未显式聚焦时 highlightIndex 为 -1，不强制落到第 0 个联想词，
    // 防止点击展开候选按钮时第 1 个联想词闪一下亮色底框并保持变亮。
    val focused = if (candidates.isNotEmpty()) {
        highlightIndex.takeIf { it in candidates.indices } ?: 0
    } else {
        highlightIndex.takeIf { it in all.indices } ?: -1
    }
    val highlightVisible = focused in all.indices && all[focused].isNotEmpty()
    // 候选栏里这条铺满栏高（见 candidateGapTaps），候选照旧上下居中。
    BoxWithConstraints(modifier.clipToBounds().testTag("candidate-fixed-strip")
        .onGloballyPositioned { stripCoords[0] = it; stripOriginX = it.positionInWindow().x }
        .drawBehind {
            val rect = if (highlightBox.isRunning || highlightMove.animateNext) {
                highlightBox.value
            } else {
                focusedBounds ?: highlightBox.value
            }
            val ready = highlightShown || focusedBounds != null
            if (ready && highlightVisible && focusedOnScreen &&
                CandidateDropTargets.shared.hoveredBounds == null &&
                rect.width > 0f)
                drawRoundRect(highlightFill, rect.topLeft, rect.size,
                    androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
        }, contentAlignment = Alignment.CenterStart) {
        // 中缝在本条内的位置（像素）；未测到位置前按整条排。
        val localGap = gapWindowX?.takeUnless { stripOriginX.isNaN() }?.let { (l, r) ->
            val left = (l - stripOriginX).coerceIn(0f, constraints.maxWidth.toFloat())
            val right = (r - stripOriginX).coerceIn(left, constraints.maxWidth.toFloat())
            if (right - left >= 1f && left > 0f) left.toInt() to right.toInt() else null
        }
        val commentsShown = candidateCommentsVisible(maxWidth.value, density.fontScale, fontSize.value, commentsAllowed)
        val shownComments = if (commentsShown) comments else emptyList()
        val viewport = remember(candidates, shownComments) { CandidateStripViewport() }
        // 小图标、纠错和画出来的一样算进宽度，否则放不下的最后一个候选也算「显示了」，「下一项」移到它时被栏边切掉。
        val learnedCandidates = LocalLearnedCandidates.current
        val correctedCandidates = shownCorrections(LocalCorrectedCandidates.current, commentsShown)
        val fullCorrectionScheme = LocalCorrectionFullScheme.current
        val diffHighlightVisible = rememberCandidateDiffHighlightVisible()
        val twoLineHeight = candidateTwoLineHeight(LocalCandidateRowHeight.current)
        val stripTypo = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current.activeTypography()
        val commentScale = stripTypo.commentTextScale ?: 1f
        val window = remember(twoLineHeight, viewport, all, candidates.size, shownComments, commentsAreGlosses, scrollable, focused, fontSize, density, measurer, textWidths, inheritedTextStyle, showNumberLabels, itemSpacing, itemPadding, constraints.maxWidth, AppFonts.candidateFontFamily, AppFonts.commentFontFamily, localGap, learnedCandidates, correctedCandidates, fullCorrectionScheme, diffHighlightVisible, stripTypo.candidateTextWeight, commentScale) {
            fun primaryWeightFor(index: Int): FontWeight =
                stripTypo.candidateWeightOr(if (index == focused) FontWeight.Medium else FontWeight.Normal, index == focused)
            // 与绘制侧 sentenceCandidateText 保持完全一致：差异高亮字符采用 Medium 字重，避免临界字宽下尾部截断。
            fun primaryAnnotatedFor(index: Int): AnnotatedString {
                val numbered = index < candidates.size
                val displayText = candidateNumberedText(all[index], index, showNumberLabels && numbered)
                val diffIndices = if (diffHighlightVisible && index > 0 && numbered) {
                    val prefixOffset = displayText.length - all[index].length
                    alternativeSentenceDiffIndices(all[index], candidates.firstOrNull()).map { it + prefixOffset }
                } else emptyList()
                if (diffIndices.isEmpty()) return AnnotatedString(displayText)
                val diffStyle = androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Medium)
                return androidx.compose.ui.text.buildAnnotatedString {
                    append(displayText)
                    diffIndices.forEach { pos -> if (pos in displayText.indices) addStyle(diffStyle, pos, pos + 1) }
                }
            }
            val bodyWidths = HashMap<Int, Int>()
            fun bodyWidth(index: Int): Int = bodyWidths.getOrPut(index) {
                val primary = textWidths.of(primaryAnnotatedFor(index),
                    candidatePrimaryTextStyle(fontSize, AppFonts.candidateFontFamily, index == focused, primaryWeightFor(index)))
                primary + with(density) { 2 * itemPadding.roundToPx() }
            }
            val fullWidths = HashMap<Int, Int>()
            fun widthAt(index: Int): Int = fullWidths.getOrPut(index) {
                val secondaryText = candidateSecondaryText(shownComments.getOrElse(index) { "" },
                    if (index < candidates.size) correctedCandidates[all[index]].orEmpty() else "", fullCorrectionScheme)
                val secondary = if (secondaryText.isEmpty()) 0 else textWidths.of(secondaryText,
                    inheritedTextStyle.merge(TextStyle(fontSize = (fontSize.value * 11f / 19f * commentScale).sp,
                        fontWeight = FontWeight.Normal, fontFamily = AppFonts.commentFontFamily))) + with(density) {
                        (if (index < candidates.size && all[index] in learnedCandidates) learnedCommentGap(fontSize) else 3.dp).roundToPx() }
                bodyWidth(index) + secondary
            }
            // 纠错标记和拼音仍要完整。只有释义可以越过本段右边界。
            val glossBodyWidthAt: ((Int) -> Int?)? = if (commentsAreGlosses && shownComments.isNotEmpty()) { index ->
                if (index !in candidates.indices || shownComments.getOrNull(index).isNullOrEmpty() || !correctedCandidates[all[index]].isNullOrEmpty()) null
                else bodyWidth(index)
            } else null
            fun fitIn(
                index: Int,
                text: AnnotatedString,
                primary: Int,
                others: Int,
                hideSecondary: Boolean,
                clampToTwoLines: Boolean,
            ): CandidateFit? {
                val room = constraints.maxWidth - others
                if (room <= 0) return null
                val weight = primaryWeightFor(index)
                // 一行：按比例缩，每级 0.5sp，不低于原字号 3/4。
                var size = kotlin.math.floor(fontSize.value * room / primary * 2f) / 2f
                while (size >= fontSize.value * CANDIDATE_SHRINK_FLOOR) {
                    val width = textWidths.of(text, candidatePrimaryTextStyle(size.sp, AppFonts.candidateFontFamily,
                        index == focused, weight))
                    if (width <= room) return CandidateFit(size.sp, twoLines = false, width, others + width, hideSecondary)
                    size -= 0.5f
                }
                // 两行：按实际可用净高定字号区间，避免极简拼音行下重复扣高度导致永远不进两行。
                val twoLineRoom = with(density) { (twoLineHeight - CANDIDATE_ITEM_VERTICAL_PADDING * 2).roundToPx() }
                val (twoLineMaxSp, twoLineMinSp) = candidateTwoLineFontRange(fontSize.value, twoLineHeight.value, density.fontScale)
                var twoSize = twoLineMaxSp
                while (twoSize >= twoLineMinSp) {
                    val wrapped = measurer.measure(text, candidateTwoLineTextStyle(candidatePrimaryTextStyle(twoSize.sp,
                        AppFonts.candidateFontFamily, index == focused, weight), twoSize.sp)
                            .let { st -> inheritedTextStyle.localeList?.let { st.copy(localeList = it) } ?: st }, maxLines = 2,
                        constraints = androidx.compose.ui.unit.Constraints(maxWidth = room))
                    if (!wrapped.hasVisualOverflow && wrapped.size.height <= twoLineRoom + 2)
                        return CandidateFit(twoSize.sp, twoLines = true, room, others + room, hideSecondary)
                    twoSize -= 0.5f
                }
                return if (clampToTwoLines) {
                    CandidateFit(twoLineMinSp.sp, twoLines = true, room, others + room, hideSecondary, ellipsized = true)
                } else null
            }
            fun measureFit(index: Int): CandidateFit? {
                val full = widthAt(index)
                if (full <= constraints.maxWidth) return null
                val text = primaryAnnotatedFor(index)
                val primary = textWidths.of(text, candidatePrimaryTextStyle(fontSize, AppFonts.candidateFontFamily,
                    index == focused, primaryWeightFor(index)))
                if (primary <= 0) return null
                val bare = bodyWidth(index)
                val hasSecondary = bare != full
                fitIn(index, text, primary, full - primary, hideSecondary = false, clampToTwoLines = !hasSecondary)?.let { return it }
                if (!hasSecondary) return null
                if (bare <= constraints.maxWidth) return CandidateFit(fontSize, twoLines = false, primary, bare, hideSecondary = true)
                return fitIn(index, text, primary, bare - primary, hideSecondary = true, clampToTwoLines = true)
            }
            // 比整条还宽的长候选先缩字、再缩到两行（用户 11-01：整句候选后半截看不到）。分体中缝时照旧。
            val fits = HashMap<Int, CandidateFit?>()
            fun fitAt(index: Int): CandidateFit? = when {
                localGap != null -> null
                index in fits -> fits[index]
                else -> measureFit(index).also { fits[index] = it }
            }
            fun shownWidth(index: Int): Int = fitAt(index)?.totalWidth ?: widthAt(index)
            // The transparent tap padding may cross the edge without clipping the label.
            val edgeWidthAt: ((Int) -> Int)? = if (scrollable && localGap == null) { index ->
                ((glossBodyWidthAt?.invoke(index) ?: shownWidth(index)) - with(density) { itemPadding.roundToPx() })
                    .coerceAtLeast(0)
            } else glossBodyWidthAt?.let { body -> { index: Int -> body(index) ?: shownWidth(index) } }
            val spacing = with(density) { itemSpacing.roundToPx() }
            val windowAnchor = focused.coerceAtLeast(0)
            val split = if (localGap != null) {
                splitCandidateWindow(all.size, windowAnchor, localGap.first, constraints.maxWidth - localGap.second,
                    spacing, viewport.firstIndex, edgeWidthAt, ::widthAt)
            } else {
                val range = candidateWindow(all.size, windowAnchor, constraints.maxWidth,
                    spacing, windowStart = viewport.firstIndex, edgeWidthAt = edgeWidthAt, widthAt = ::shownWidth)
                CandidateWindowSplit(range, Int.MAX_VALUE)
            }
            val canScroll = scrollable && localGap == null
            val completeCount = if (canScroll) 0 else {
                var available = localGap?.first ?: constraints.maxWidth
                var count = 0
                for (index in split.range) {
                    if (localGap != null && count == split.leftCount) available = constraints.maxWidth - localGap.second
                    val width = shownWidth(index)
                    if (width > available || fitAt(index)?.ellipsized == true) {
                        if (fitAt(index)?.ellipsized != true && glossEdgeCounts && localGap == null && (glossBodyWidthAt?.invoke(index) ?: Int.MAX_VALUE) <= available) count++
                        break
                    }
                    available -= width + spacing
                    count++
                }
                count
            }
            CandidateStripWindow(split, completeCount, if (canScroll)
                candidateTailPadding(all.size, constraints.maxWidth, spacing, ::shownWidth) else 0, glossBodyWidthAt,
                fits.mapNotNull { (index, fit) -> fit?.let { index to it } }.toMap())
        }
        val visibleIndices = window.split.range
        val splitLeftCount = window.split.leftCount
        androidx.compose.runtime.SideEffect {
            viewport.firstIndex = visibleIndices.first.takeUnless { visibleIndices.isEmpty() } ?: 0
            // Expanded pagination removes a prefix only. A shifted window must not hide earlier items.
            // 栏里放不全的长候选不算已显示：展开页从它开始排，能看到全文。
            if (!scrollable || localGap != null) {
                callbacks.onVisibleCandidatesChanged?.invoke(if (visibleIndices.first == 0)
                    candidates.take(window.completeCount) else emptyList())
                val completeEnd = visibleIndices.first + window.completeCount
                callbacks.onVisibleAssociationsChanged?.invoke(if (candidates.size >= visibleIndices.first && candidates.size < completeEnd)
                    associations.take(completeEnd - candidates.size)
                    else emptyList())
            }
        }
        // 分体：前半段排在中缝左边，后半段从中缝右边开始。
        val leftCount = splitLeftCount
        val segments = if (localGap == null) listOf(visibleIndices.toList() to 0)
            else listOf(visibleIndices.take(leftCount) to 0, visibleIndices.drop(leftCount) to localGap.second)
        // Shift 拖动指着候选时，选中底色改由候选栏画在手指指着的那个上，原来的先不画（延迟到绘制期读取）。
        val itemDrawsFill = remember { { CandidateDropTargets.shared.hoveredBounds == null && !highlightShown } }
        if (scrollable && localGap == null) {
            ScrollableCandidateRow(candidates, all, shownComments, visuals, stripCallbacks, fontSize, focused, showNumberLabels,
                itemSpacing, itemPadding, visibleIndices, window.tailPadding, window.glossBodyWidthAt, window.fits, scrollKey, onUserScroll, onNearEnd,
                corrections = correctedCandidates,
                diffHighlightVisible = diffHighlightVisible,
                selectionFill = itemDrawsFill,
                onFocusedBounds = { childCoords -> updateFocusedFrom(childCoords) },
                onFocusedGone = { focusedOnScreen = false })
            return@BoxWithConstraints
        }
        val showDividers = candidateDividersShown(itemSpacing, itemPadding)
        val itemDividerColor = candidateDividerColor(visuals.textColor)
        segments.forEach { (segmentIndices, offsetPx) ->
        val segmentPx = if (offsetPx == 0 && localGap != null) localGap.first else constraints.maxWidth - offsetPx
        Row(Modifier.offset { androidx.compose.ui.unit.IntOffset(offsetPx, 0) }
            .widthIn(max = with(density) { segmentPx.toDp() }).clipToBounds(),
            horizontalArrangement = Arrangement.spacedBy(itemSpacing), verticalAlignment = Alignment.CenterVertically) {
            segmentIndices.forEachIndexed { position, index ->
                // 联想按词定身份：按下后联想换了一组，手指松开不选中换上来的那个词（和展开页一样）。
                androidx.compose.runtime.key(index, if (index < candidates.size) "" else all[index]) {
                val displayText = candidateNumberedText(all[index], index, showNumberLabels && index < candidates.size)
                val prefixOffset = displayText.length - all[index].length
                val diffIndices = if (diffHighlightVisible && index > 0 && index < candidates.size) {
                    alternativeSentenceDiffIndices(all[index], candidates.firstOrNull()).map { it + prefixOffset }
                } else emptyList()
                val enCorrectionDiffs = if (index >= candidates.size) {
                    LocalEnglishCorrectionDiffs.current[all[index]].orEmpty().map { it + prefixOffset }
                } else emptyList()
                CandidateItem(displayText, index, {
                    if (index < candidates.size) callbacks.onCandidateSelect(index)
                    else callbacks.onAssociationSelect?.invoke(index - candidates.size)
                }, visuals.textColor,
                    comment = shownComments.getOrElse(index) { "" }, isSelected = index == focused,
                    accentColor = visuals.accentColor, selectedTextColor = visuals.selectedTextColor,
                    isDarkTheme = visuals.isDarkTheme,
                    opaqueComment = visuals.opaqueComments,
                    textShadow = visuals.textShadow,
                    fontSize = fontSize, candidateFontFamily = AppFonts.candidateFontFamily,
                    commentFontFamily = AppFonts.commentFontFamily,
                    modifier = Modifier.testTag("bar-candidate:$index")
                        // 分体时中缝两边各自从头排，中缝那里不画竖线。
                        .then(if (showDividers && position > 0) Modifier.candidateLeadingDivider(itemDividerColor,
                            itemSpacing, fontSize) else Modifier),
                    onHighlightBounds = if (index == focused) { { updateFocusedFrom(it) } } else null,
                    onLongClick = callbacks.onCandidateLongPress?.let { action -> { action(index) } },
                    onSentenceSelection = stripCallbacks.onSentenceSelection.takeIf { index == 0 && !showNumberLabels },
                    onSentenceSelectionChange = stripCallbacks.onSentenceSelectionChange.takeIf { index == 0 && !showNumberLabels },
                    onSentenceSelectionEnd = stripCallbacks.onSentenceSelectionEnd.takeIf { index == 0 && !showNumberLabels },
                    learned = index < candidates.size && all[index] in learnedCandidates,
                    correction = if (index < candidates.size) correctedCandidates[all[index]].orEmpty() else "",
                    selectionFill = itemDrawsFill, horizontalPadding = itemPadding, fit = window.fits[index],
                    diffIndices = diffIndices,
                    diffHighlightColor = visuals.diffHighlightColor,
                    correctionDiffIndices = enCorrectionDiffs)
                }
            }
        }
        }
    }
}

/**
 * 能左右滑的候选行：用实际排版判断文字是否放得下，[shown] 指定初始焦点窗口；
 * 可以一直滑到展开列表里的候选。长候选不截断，滑过去就能看完。
 * 右边放不下的候选照常显示，被栏边裁掉一截（用户 11-11：长候选后面的候选被藏起来，要拖一下才出来）；
 * 松手后对齐到候选开头，停下时左边被切掉一半的候选先藏起来（用户 10-31：滑动后左边的候选显示不全）；
 * 末尾补 [tailPaddingPx] 的空白，滑到最末时也能从一个完整的候选开始。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScrollableCandidateRow(
    candidates: List<String>, all: List<String>, comments: List<String>, visuals: CandidateBarVisuals,
    callbacks: CandidateBarCallbacks, fontSize: androidx.compose.ui.unit.TextUnit, focused: Int,
    showNumberLabels: Boolean, itemSpacing: androidx.compose.ui.unit.Dp, itemPadding: androidx.compose.ui.unit.Dp,
    shown: IntRange, tailPaddingPx: Int, glossBodyWidthAt: ((Int) -> Int?)?, fits: Map<Int, CandidateFit>, scrollKey: Any?,
    onUserScroll: (() -> Unit)?, onNearEnd: (() -> Unit)?,
    /** 已按注释显示与否过滤过的纠错标记（注释不显示时为空）。 */
    corrections: Map<String, String>,
    diffHighlightVisible: Boolean,
    selectionFill: () -> Boolean,
    onFocusedBounds: (androidx.compose.ui.layout.LayoutCoordinates) -> Unit,
    onFocusedGone: () -> Unit,
) {
    val start = shown.first.takeUnless { shown.isEmpty() } ?: 0
    val showDividers = candidateDividersShown(itemSpacing, itemPadding)
    val itemDividerColor = candidateDividerColor(visuals.textColor)
    // 复用同一个 LazyListState 避免每敲一码销毁重建整个 LazyRow 导致候选闪烁；
    // 仅当编码/焦点屏变化且当前不在起点位置时同步归位到 start。
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = start)
    // 保持单个稳定状态对象并在编码/起点切换时显式复位，避免两个长期 LaunchedEffect(listState) 继续读写旧一轮的 revealed。
    var revealed by remember(listState) { mutableStateOf(false) }
    LaunchedEffect(scrollKey, start) {
        revealed = false
        if (listState.firstVisibleItemIndex != start || listState.firstVisibleItemScrollOffset != 0) {
            listState.scrollToItem(start)
        }
    }
    val currentUserScroll by rememberUpdatedState(onUserScroll)
    val currentNearEnd by rememberUpdatedState(onNearEnd)
    val candidateCount by rememberUpdatedState(candidates.size)
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect {
            if (it is androidx.compose.foundation.interaction.DragInteraction.Start) {
                revealed = true
                currentUserScroll?.invoke()
            }
        }
    }
    LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow {
            revealed && (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) >= candidateCount - 4
        }.collect { if (it) currentNearEnd?.invoke() }
    }
    // 停稳后被左边栏边切掉一部分的候选（滑动、对齐途中为空，全部照常显示）。右边放不下的照常显示、被裁掉。
    // 比整条还宽的长候选不算，要能滑着看完。
    val labelPadding = with(LocalDensity.current) { itemPadding.roundToPx() }
    val cutAtEdge by remember(listState, labelPadding) {
        androidx.compose.runtime.derivedStateOf {
            if (listState.isScrollInProgress) emptySet<Int>() else {
                val info = listState.layoutInfo
                val viewport = info.viewportEndOffset - info.viewportStartOffset
                info.visibleItemsInfo.filter {
                    it.size <= viewport && candidateLabelCutAtStart(it.offset, labelPadding, info.viewportStartOffset)
                }.mapTo(HashSet()) { it.index }
            }
        }
    }
    // The expanded page skips only the actual readable prefix. Resting estimates include touch padding.
    // 不在组合期直接读 .value，避免每次排版测量完成后触发整行二次重组；由下方 snapshotFlow 异步上报变化。
    val readablePrefix = remember(listState, labelPadding, fits) {
        androidx.compose.runtime.derivedStateOf {
            val info = listState.layoutInfo
            val items = info.visibleItemsInfo
            if (listState.isScrollInProgress || items.firstOrNull()?.index != 0) 0 else {
                val clipped = items.indexOfFirst {
                    fits[it.index]?.ellipsized == true || !candidateLabelFits(it.offset, it.size, labelPadding,
                        info.viewportStartOffset, info.viewportEndOffset)
                }
                if (clipped < 0) items.size else clipped
            }
        }
    }
    val reportVisible = rememberUpdatedState {
        val layout = listState.layoutInfo
        if (all.isEmpty() || (layout.viewportEndOffset > layout.viewportStartOffset && layout.visibleItemsInfo.isNotEmpty())) {
            val readable = readablePrefix.value
            callbacks.onVisibleCandidatesChanged?.invoke(candidates.take(readable))
            callbacks.onVisibleAssociationsChanged?.invoke(if (readable > candidates.size)
                all.subList(candidates.size, readable.coerceAtMost(all.size)) else emptyList())
        }
    }
    SideEffect { reportVisible.value() }
    LaunchedEffect(readablePrefix) {
        androidx.compose.runtime.snapshotFlow {
            val layout = listState.layoutInfo
            readablePrefix.value to (layout.viewportEndOffset > layout.viewportStartOffset && layout.visibleItemsInfo.isNotEmpty())
        }.collect { reportVisible.value() }
    }
    // 露出长候选时不对齐，停在手指松开的地方，才能看到长候选中间的字。
    val longVisible by remember(listState) {
        androidx.compose.runtime.derivedStateOf {
            val info = listState.layoutInfo
            val viewport = info.viewportEndOffset - info.viewportStartOffset
            info.visibleItemsInfo.any { it.size > viewport }
        }
    }
    // 松手后很快停住，方便马上点中候选（用户 11-05：惯性太大）。
    val snapFling = rememberCandidateSnapFlingBehavior(listState,
        androidx.compose.foundation.gestures.snapping.SnapPosition.Start)
    val freeFling = rememberCandidateFlingBehavior()
    val tailPadding = with(LocalDensity.current) { tailPaddingPx.toDp() }
    // 候选栏不要边缘拉伸回弹（这个文件里的几条横滑行都一样）：回弹没收完时，列表把每次按下都当成接着滑，
    // 点候选选不上，按着时栏尾藏起来的半截候选还会露出来（用户录屏 11-05：有的手机回弹一直收不完，
    // 横滑一下才恢复）。
    LazyRow(Modifier.fillMaxWidth().testTag("candidate-scroll-row"), state = listState,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(end = tailPadding),
        flingBehavior = if (longVisible) freeFling else snapFling,
        overscrollEffect = null,
        horizontalArrangement = Arrangement.spacedBy(itemSpacing), verticalAlignment = Alignment.CenterVertically) {
        items(all.size) { index ->
            val hidden = index in cutAtEdge
            // 栏边藏起来的候选两边不画竖线，免得竖线孤零零挂在栏边。
            val divided = showDividers && index > 0 && !hidden && (index - 1) !in cutAtEdge
            val numbered = index < candidates.size
            if (index == focused) DisposableEffect(Unit) { onDispose { onFocusedGone() } }
            // 选中的候选停在栏边被藏起来：选中底色也先不画。
            if (index == focused && hidden) SideEffect { onFocusedGone() }
            val displayText = candidateNumberedText(all[index], index, showNumberLabels && numbered)
            val prefixOffset = displayText.length - all[index].length
            val diffIndices = if (diffHighlightVisible && index > 0 && numbered) {
                alternativeSentenceDiffIndices(all[index], candidates.firstOrNull()).map { it + prefixOffset }
            } else emptyList()
            val enCorrectionDiffs = if (!numbered) {
                LocalEnglishCorrectionDiffs.current[all[index]].orEmpty().map { it + prefixOffset }
            } else emptyList()
            CandidateItem(displayText, index, {
                if (numbered) callbacks.onCandidateSelect(index)
                else callbacks.onAssociationSelect?.invoke(index - candidates.size)
            }, visuals.textColor,
                comment = comments.getOrElse(index) { "" }, isSelected = index == focused,
                accentColor = visuals.accentColor, selectedTextColor = visuals.selectedTextColor,
                isDarkTheme = visuals.isDarkTheme,
                opaqueComment = visuals.opaqueComments,
                textShadow = visuals.textShadow,
                fontSize = fontSize, candidateFontFamily = AppFonts.candidateFontFamily,
                commentFontFamily = AppFonts.commentFontFamily,
                modifier = if (hidden) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier.testTag("bar-candidate:$index")
                    .then(if (divided) Modifier.candidateLeadingDivider(itemDividerColor, itemSpacing, fontSize) else Modifier),
                onHighlightBounds = if (!hidden && index == focused) { { onFocusedBounds(it) } } else null,
                onLongClick = callbacks.onCandidateLongPress?.let { action -> { action(index) } },
                onSentenceSelection = callbacks.onSentenceSelection.takeIf { index == 0 && !showNumberLabels },
                    onSentenceSelectionChange = callbacks.onSentenceSelectionChange.takeIf { index == 0 && !showNumberLabels },
                    onSentenceSelectionEnd = callbacks.onSentenceSelectionEnd.takeIf { index == 0 && !showNumberLabels },
                learned = numbered && all[index] in LocalLearnedCandidates.current,
                correction = if (numbered) corrections[all[index]].orEmpty() else "",
                selectionFill = selectionFill,
                interactive = !hidden, horizontalPadding = itemPadding, fit = fits[index],
                diffIndices = diffIndices,
                diffHighlightColor = visuals.diffHighlightColor,
                correctionDiffIndices = enCorrectionDiffs)
        }
    }
}

// Latin and CJK fallback fonts have different ascents. Anchor actual baselines,
// not just differently sized text boxes, to the same position in the candidate row.
internal fun Modifier.candidateBaseline(fontSize: androidx.compose.ui.unit.TextUnit): Modifier = layout { measurable, constraints ->
    val child = measurable.measure(constraints.copy(minHeight = 0))
    val height = (fontSize.toPx() * 1.35f).roundToInt().coerceIn(constraints.minHeight, constraints.maxHeight)
    val baseline = child[FirstBaseline]
    layout(child.width, height) {
        child.placeRelative(0, (fontSize.toPx() * 1.05f).roundToInt() - baseline)
    }
}

/** 分体工具栏的一侧：按两侧宽度比例分配图标；拖动排序后合回整条顺序保存。 */
@Composable
private fun ToolbarHalf(
    actions: List<ToolbarAction>, visuals: CandidateBarVisuals, tint: Color, amplitude: Float,
    voiceState: RecognitionState,
    leftWidth: androidx.compose.ui.unit.Dp, rightWidth: androidx.compose.ui.unit.Dp, rightSide: Boolean,
    slotWidth: androidx.compose.ui.unit.Dp? = null,
    amplitudeProvider: (() -> Float)? = null,
    voiceModelLoading: Boolean = false,
) {
    val total = (leftWidth.value + rightWidth.value).coerceAtLeast(1f)
    val leftCount = kotlin.math.round(actions.size * leftWidth.value / total).toInt().coerceIn(0, actions.size)
    val left = actions.take(leftCount)
    val right = actions.drop(leftCount)
    val mine = if (rightSide) right else left
    if (mine.isEmpty()) return
    ReorderableToolbar(mine, modifier = Modifier.fillMaxSize(), slotWidth = slotWidth) { action ->
        ToolbarActionButton(
            action, visuals, tint, amplitude, voiceState,
            modifier = Modifier.fillMaxWidth(),
            amplitudeProvider = amplitudeProvider,
            voiceModelLoading = voiceModelLoading,
        )
    }
}

/** 两端按钮平时的底相对中间按钮按下时的浓度；渲染对比测试里可以换值。 */
internal val LocalEdgeButtonStrength = androidx.compose.runtime.staticCompositionLocalOf { 0.45f }

/** 两端按钮的形状：圆（原样）、和空闲工具栏一样宽的胶囊、与键盘卡片同心的圆角胶囊。 */
internal enum class EdgeButtonStyle { CIRCLE, CAPSULE, CONCENTRIC }
internal val LocalEdgeButtonStyle = androidx.compose.runtime.staticCompositionLocalOf { EdgeButtonStyle.CAPSULE }

/** Shift 拖到候选时选中底色滑过去的时长；换选中候选时用它的两倍。 */
private const val CANDIDATE_SLIDE_MS = 120

/**
 * Shift 拖到候选上时（用户 10-21）：在候选栏里画出拖线的那一段（键盘那边只画到字母区为止），
 * 并把选中底色挪到手指指着的候选上（与平时选中候选同一样式，任何时候只亮一个）；换候选时底色滑过去（120ms）。
 * 只在绘制时读取拖动状态，不让候选栏重组。
 */
/**
 * 判定按键或侧栏单元格是否属于深色底：不透明或高不透明度（alpha >= 0.5f）直接按背景亮度判断；
 * 透明键帽或低不透明度玻璃键帽（alpha < 0.5f，如 Color.Transparent 的 luminance 恒为 0）改由文字亮度反推，
 * 避免浅色透明皮肤误套深色高亮底框。
 */
internal fun isDarkKeyBackground(keyBackground: Color, textColor: Color): Boolean =
    if (keyBackground.alpha < 0.5f) textColor.luminance() > 0.5f else keyBackground.luminance() < 0.5f

/** 候选栏选中底框色：浅色用强调色 20%，深色提亮为灰白色半透明以对齐浅色模式的明暗层次，并避开黑光晕触发阈值。 */
internal fun candidateHighlightFill(accent: Color, isDarkTheme: Boolean): Color =
    if (isDarkTheme) androidx.compose.ui.graphics.lerp(accent, Color.White, 0.45f).copy(alpha = 0.28f)
    else accent.copy(alpha = 0.2f)

/** 候选词按压/拖动触摸底框色：与第一候选同色系但更淡（深色灰白 14%、浅色强调色 12%），且避开黑光晕触发阈值。 */
internal fun candidatePressFill(accent: Color, isDarkTheme: Boolean): Color =
    if (isDarkTheme) androidx.compose.ui.graphics.lerp(accent, Color.White, 0.45f).copy(alpha = 0.14f)
    else accent.copy(alpha = 0.12f)

/** 候选词拖动选字 / 局部修改高亮底色：在保留首候选整体底框的基础上使用更清晰的强调色区分选中字。 */
internal fun candidateSentenceSelectionFill(accent: Color, isDarkTheme: Boolean): Color =
    if (isDarkTheme) accent.copy(alpha = 0.52f)
    else accent.copy(alpha = 0.42f)

@Composable
private fun Modifier.shiftDragOverlay(
    rootOrigin: () -> androidx.compose.ui.geometry.Offset,
    accent: Color,
    isDarkTheme: Boolean = false,
): Modifier {
    val drops = CandidateDropTargets.shared
    val hovered = drops.hoveredBounds
    // 底色和选中候选一样，不加边框；第一次指到候选时直接出现，之后换候选时滑过去。
    val box = remember { androidx.compose.animation.core.Animatable(androidx.compose.ui.geometry.Rect.Zero,
        androidx.compose.ui.geometry.Rect.VectorConverter) }
    var hadTarget by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(hovered) {
        if (hovered == null) { hadTarget = false; return@LaunchedEffect }
        if (!hadTarget) { box.snapTo(hovered); hadTarget = true }
        else box.animateTo(hovered, androidx.compose.animation.core.tween(CANDIDATE_SLIDE_MS))
    }
    val highlightFill = candidateHighlightFill(accent, isDarkTheme)
    return drawWithContent {
        drawContent()
        val origin = rootOrigin()
        val rect = box.value
        if (drops.hoveredBounds != null && rect.width > 0f) {
            drawRoundRect(highlightFill, rect.topLeft - origin, rect.size,
                androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
        }
        drops.dragLine?.let { (from, to) ->
            clipRect {
                drawLine(accent, from - origin, to - origin, strokeWidth = 6.dp.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
    }
}

/** 候选栏两端按钮从圆开始拉长成胶囊的候选栏宽度，和拉到最宽 52dp 的宽度。 */
private val EDGE_STRETCH_START = 940.dp
private val EDGE_STRETCH_FULL = 1400.dp

/**
 * 拼音里的编辑光标“|”用主题强调色加粗画，和拼音字母区分开（用户 10-21）。其余文字照旧。
 * 柔和蓝、黑白这类强调色和拼音几乎同色的主题，改用首选候选的选中字色；光标只是一道线，不垫底色（用户 10-21）。
 * [alpha] 是闪烁的当前亮度。
 */
internal fun resolvePreeditGlideRanges(
    preeditText: String,
    existingPreedit: String,
    glidePreviewText: String,
    isGlidePreview: Boolean,
    committedRanges: List<IntRange>,
    glideBaselinePreedit: String = "",
): List<IntRange> {
    if (preeditText.isEmpty()) return emptyList()
    val out = ArrayList<IntRange>(committedRanges.size + 1)
    for (r in committedRanges) {
        val s = r.first.coerceIn(0, preeditText.length)
        val e = (r.last + 1).coerceIn(s, preeditText.length)
        if (e > s) out.add(s until e)
    }
    if (glidePreviewText.isNotEmpty()) {
        val start = if (existingPreedit.isNotBlank()) (existingPreedit.length + 1).coerceAtMost(preeditText.length) else 0
        if (preeditText.length > start) out.add(start until preeditText.length)
    } else if (isGlidePreview) {
        val start = if (glideBaselinePreedit.isEmpty()) 0 else {
            var fi = 0
            var matchedAll = true
            for (ch in glideBaselinePreedit) {
                if (ch == ' ' || ch == '\'') continue
                while (fi < preeditText.length && (preeditText[fi] == ' ' || preeditText[fi] == '\'')) fi++
                if (fi < preeditText.length && preeditText[fi] == ch) {
                    fi++
                } else {
                    matchedAll = false
                    break
                }
            }
            var boundary = if (matchedAll) fi else glideBaselinePreedit.commonPrefixWith(preeditText).length
            while (boundary < preeditText.length && (preeditText[boundary] == ' ' || preeditText[boundary] == '\'')) boundary++
            boundary.coerceAtMost(preeditText.length)
        }
        if (preeditText.length > start) out.add(start until preeditText.length)
    }
    return out
}

internal fun applyUnderlineRanges(base: AnnotatedString, ranges: List<IntRange>): AnnotatedString {
    if (ranges.isEmpty() || base.isEmpty()) return base
    return androidx.compose.ui.text.buildAnnotatedString {
        append(base)
        for (r in ranges) {
            val s = r.first.coerceIn(0, base.length)
            val e = (r.last + 1).coerceIn(s, base.length)
            if (e > s) {
                addStyle(androidx.compose.ui.text.SpanStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline), s, e)
            }
        }
    }
}

/** 用 TextLayoutResult 在文字背后绘制局部修改选区底色，不切分 AnnotatedString 的 SpanStyle，彻底消除选区边界与尾音节的字距抖动。 */
internal fun Modifier.drawSentenceSelectionBehind(
    layout: () -> androidx.compose.ui.text.TextLayoutResult?,
    range: IntRange?,
    color: Color,
): Modifier = if (range == null) this else drawBehind {
    val result = layout() ?: return@drawBehind
    val len = result.layoutInput.text.length
    val s = range.first.coerceIn(0, len)
    val e = (range.last + 1).coerceIn(s, len)
    if (e > s) {
        drawPath(result.getPathForRange(s, e), color = color)
    }
}

/** 两个颜色肉眼几乎分不开（RGB 各分量差都很小）。 */
private fun colorsClose(a: Color, b: Color): Boolean =
    kotlin.math.abs(a.red - b.red) < 0.12f && kotlin.math.abs(a.green - b.green) < 0.12f &&
        kotlin.math.abs(a.blue - b.blue) < 0.12f

/** 列表里一项当前所占的横向范围（像素，相对视口）。 */
internal data class CandidateItemSpan(val index: Int, val start: Int, val end: Int)

/**
 * 让第 [index] 项完整露出还要滚多少像素：已完整露出是 0，往前露出是负数；紧挨在最后一个可见项后面、还没排出来时
 * 先滚到它露头（下一轮按量出的宽度补齐）；离得更远（如从最后一个绕回第一个）返回 null，直接跳到那一项。
 */
internal fun candidateRevealDelta(index: Int, visible: List<CandidateItemSpan>, viewportStart: Int, viewportEnd: Int,
    spacing: Int): Int? {
    visible.firstOrNull { it.index == index }?.let { item ->
        return when {
            item.start < viewportStart -> item.start - viewportStart
            item.end > viewportEnd -> minOf(item.end - viewportEnd, item.start - viewportStart)
            else -> 0
        }
    }
    val last = visible.lastOrNull() ?: return null
    return if (index == last.index + 1) maxOf(last.end - viewportEnd, 0) + spacing + 1 else null
}

private suspend fun androidx.compose.foundation.lazy.LazyListState.revealItem(index: Int, spacing: Int) {
    // 等这一帧排完再量：高亮换了的那一项字重会变，宽度以新排的为准。
    androidx.compose.runtime.withFrameNanos { }
    repeat(3) {
        val info = layoutInfo
        val spans = info.visibleItemsInfo.map { CandidateItemSpan(it.index, it.offset, it.offset + it.size) }
        when (val delta = candidateRevealDelta(index, spans, info.viewportStartOffset, info.viewportEndOffset, spacing)) {
            null -> { scrollToItem(index); return }
            0 -> return
            else -> scrollBy(delta.toFloat())
        }
    }
}

/** 悬浮模式下拖动任务栏（空闲工具栏）即可移动键盘，轻点图标、长按弹窗与长按重排均保持原样。 */
private fun Modifier.floatingToolbarDrag(
    session: FloatingKeyboardDragSession?,
    enabled: Boolean,
): Modifier = composed {
    if (session == null || !enabled) return@composed this
    val currentSession by rememberUpdatedState(session)
    pointerInput(session.geometryLocked) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.isConsumed) return@awaitEachGesture
            var dragging = false
            try {
                while (true) {
                    val initialEvent = awaitPointerEvent(PointerEventPass.Initial)
                    val initialChange = initialEvent.changes.firstOrNull { it.id == down.id } ?: break
                    if (initialChange.isConsumed || ToolbarPressMenuGate.open) {
                        if (dragging) {
                            dragging = false
                            currentSession.onCancel()
                        }
                        break
                    }
                    if (!initialChange.pressed) {
                        if (dragging) initialChange.consume()
                        break
                    }
                    if (dragging) {
                        val delta = initialChange.positionChange()
                        initialChange.consume()
                        if (delta != Offset.Zero) currentSession.onMove(delta)
                    } else if ((initialChange.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                        if (currentSession.geometryLocked) {
                            currentSession.onLockedDrag()
                            break
                        }
                        dragging = true
                        currentSession.onStart()
                        val delta = initialChange.position - down.position
                        initialChange.consume()
                        if (delta != Offset.Zero) currentSession.onMove(delta)
                    }
                }
                if (dragging) currentSession.onEnd()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                if (dragging) currentSession.onCancel()
                throw cancelled
            }
        }
    }
}
