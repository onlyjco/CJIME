package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.ui.theme.KeyShapes
import com.kingzcheung.xime.ui.theme.keyDividerColor
import com.kingzcheung.xime.ui.theme.keyDividerFrame
import com.kingzcheung.xime.ui.theme.VisualStyles
import com.kingzcheung.xime.ui.theme.visualMaterial
import com.kingzcheung.xime.ui.theme.liquidGlassCap

import android.annotation.SuppressLint
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.twotone.EmojiEmotions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.DisplayMode
import com.kingzcheung.xime.settings.ButtonLayout
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.swipeHandlerFor
import com.kingzcheung.xime.keyboard.GestureAction

/** 半角 → 全角标点映射，中文模式下键帽显示用。提交仍走半角由 Rime 处理。 */
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.keyboard.KeyboardDimensions
import com.kingzcheung.xime.util.PermissionHelper
import com.kingzcheung.xime.util.CharInfo
import com.kingzcheung.xime.util.FileLogger
import com.kingzcheung.xime.util.SubcharHelper
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import com.kingzcheung.xime.viewmodel.ShiftMode
import com.kingzcheung.xime.keyboard.OverlayRoute
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.keyboardBackground

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.TextUnit



@Composable
fun KeyboardLayout(
    onKeyPress: (String) -> Unit,
    viewModel: KeyboardViewModel,
    callbacks: KeyboardCallbacks,
    uiState: KeyboardUiState,
    isAsciiMode: Boolean,
    modifier: Modifier = Modifier,
    /** 打字中的状态；只给 Shift 键读（Shift 键分词、「ing 放在 Shift 键上」），整块键盘不读它，免得每按一键整块重组。 */
    candidateState: androidx.compose.runtime.State<com.kingzcheung.xime.service.CandidateState>? = null,
) {
    // 配置或方案变化时，行列与间距一起更新。
    val cfgVer by KeysConfigHelper.configVersion.collectAsState()
    // Chinese layout schemas, and the arrangement English / Japanese romaji chose, share one component.
    val letterLayout = remember(cfgVer, isAsciiMode, uiState.currentSchemaId) {
        KeysConfigHelper.letterLayout(uiState.currentSchemaId, isAsciiMode)
    }
    val keyRows = remember(cfgVer, isAsciiMode, uiState.currentSchemaId, letterLayout) {
        letterLayout?.typingRows() ?: KeysConfigHelper.getKeyRows(uiState.currentSchemaId, isAsciiMode)
    }
    // Typewise honeycomb: a fourth letter row, short rows offset half a key, hexagonal letter caps.
    val honeycomb = letterLayout?.honeycomb == true
    val splitKeyboard = LocalKeyboardInputPreferences.current.splitKeyboardEnabled &&
        supportsSplitKeyboard(uiState.currentSchemaId, isAsciiMode)
    // 「邻键纠错」全拼、双拼共用（11-03 统一）：关了两边都不交键位表，引擎不纠。开着时双拼只在两个键拼不成任何音节时纠
    // （按偏成 wp 原来一个候选都没有，见 [letterNeighborsForEngine]）；「双拼邻键纠错」（默认关）再开才整串都纠。
    val doublePinyin = uiState.inputProfile.scheme == com.kingzcheung.xime.settings.InputScheme.DOUBLE_PINYIN
    val neighborCorrection = !isAsciiMode && LocalKeyboardInputPreferences.current.neighborCorrection
    val doublePinyinCorrection = LocalKeyboardInputPreferences.current.doublePinyinCorrection
    // 自建合并键布局（a、s 合一个键）：合并键上的字母也登记位置，邻键表才齐、才交给引擎（14 键用自己固定的表，不在这里）。
    val spreadMergedKeys = !isAsciiMode && letterLayout?.mergedGroups?.isNotEmpty() == true &&
        uiState.inputProfile.layout != com.kingzcheung.xime.settings.InputLayout.MERGED14
    val geometry = remember(cfgVer, keyRows, neighborCorrection, doublePinyin, doublePinyinCorrection, uiState.currentSchemaId, splitKeyboard, spreadMergedKeys) {
        LetterGeometry({ encoded ->
            callbacks.onLetterNeighbors?.invoke(uiState.currentSchemaId,
                com.kingzcheung.xime.keyboard.letterNeighborsForEngine(encoded, neighborCorrection, doublePinyin, doublePinyinCorrection))
        }, spreadMergedKeys)
    }
    DisposableEffect(geometry) {
        callbacks.onLetterNeighbors?.invoke(uiState.currentSchemaId, "")
        onDispose { }
    }
    // Shared physical frame and bottom-row spacing for 14/26 keys. The paired
    // alphabet keys still occupy their own five-column rows inside that frame.
    val fourteenKey = !isAsciiMode && uiState.inputProfile.layout == com.kingzcheung.xime.settings.InputLayout.MERGED14
    // Shift 键分词（默认关）：同样只管中文全拼、双拼；关着时 Shift 键原样不动。
    val shiftSplit = syllableSplitActive(LocalKeyboardInputPreferences.current.shiftSyllableSplit, isAsciiMode, uiState.inputProfile)
    // 英文和西、德、法、意语：打单词时 Shift 键写 '，点一下打撇号（what's）；没在打词时照旧是 Shift。
    val shiftApostrophe = apostropheSplitActive(LocalKeyboardInputPreferences.current.shiftSyllableSplit, isAsciiMode, uiState.inputProfile)
    val shiftComposingSplit: (() -> Boolean)? = if (shiftSplit && candidateState != null)
        remember(candidateState) { { shiftTapTypesSeparator(true, candidateState.value.isComposing) } }
        else if (shiftApostrophe && candidateState != null)
        remember(candidateState) { { typingWord(candidateState.value.pendingEnglishText) } } else null
    // 双拼键位提示（默认关）：支持 26 键、14 键与自定义合并键布局；合并键自动按四角排布声母、上下角标与合并韵母。
    val dpKeyHints = if (doublePinyin && !isAsciiMode &&
        LocalKeyboardInputPreferences.current.doublePinyinKeyHints) remember(uiState.currentSchemaId, cfgVer) {
        com.kingzcheung.xime.settings.DoublePinyinSchemes.find(uiState.currentSchemaId)?.let { scheme ->
            // 自带键盘的双拼（乱序十七）键帽已经写着声母（Zh、HP），提示只写韵母，不在角上再写一遍 zh。
            doublePinyinKeyHints(scheme).let { hints -> if (scheme.ownLayout == null) hints else hints.mapValues { it.value.copy(initial = null) } }
        }
    } else null
    // 「ing 放在 Shift 键上」（默认关）：第二排不补分号键（KeysConfigHelper.setSemicolonOnShift，KeyboardView 交给它），
    // 微软双拼打了声母等韵母时，左下角的 Shift 键换成 ing（SemicolonShiftKey）。
    val semicolonOnShift = LocalKeyboardInputPreferences.current.doublePinyinSemicolonOnShift
    val schemeUsesSemicolon = remember(uiState.currentSchemaId, cfgVer) {
        com.kingzcheung.xime.settings.DoublePinyinSchemes.find(uiState.currentSchemaId)?.usesSemicolon == true
    }
    val ingOnShift = if (semicolonOnShift && schemeUsesSemicolon && doublePinyin && !isAsciiMode && !fourteenKey &&
        candidateState != null) remember(candidateState) {
        androidx.compose.runtime.derivedStateOf { awaitsDoublePinyinFinal(candidateState.value.inputText) }
    } else null
    // 双拼辅助码入口已统一移至候选栏右侧「辅」按钮（见 auxCodeChipShown），不再抢占 Shift 键，与 Shift 分词/大写共存。
    val auxOnShift: androidx.compose.runtime.State<Boolean>? = null
    // 注音（大千）：默认手机端采用 10 列直列（ㄦ 与退格在底排右侧）；开启「交错排列注音键盘」或全尺寸宽屏采用 11 列交错。
    val zhuyin = !isAsciiMode && uiState.inputProfile.layout.kind == com.kingzcheung.xime.settings.LayoutKind.ZHUYIN
    // 数字行（默认关）：字母上方一排，键和顺序在「按键符号 → 数字行」里改；注音不加（见 [numberRowShown]）。
    val numberRowPrefs = LocalKeyboardInputPreferences.current
    val numberKeys = remember(numberRowPrefs.numberRow, zhuyin, numberRowPrefs.sideSymbols) {
        if (numberRowShown(numberRowPrefs.numberRow, zhuyin)) numberRowPrefs.numberRowKeys() else emptyList()
    }
    val numberRowWeight = if (numberKeys.isEmpty()) 0f else NUMBER_ROW_HEIGHT_WEIGHT
    val metricContext = LocalContext.current
    val metricDisplay = LocalView.current.display
    val metricConfiguration = LocalConfiguration.current
    val pixelsPerDp = LocalDensity.current.density
    val physicalTargetCellDp = remember(metricContext, metricDisplay, metricConfiguration, pixelsPerDp) {
        keyboardPhysicalMetrics(metricContext, metricDisplay, pixelsPerDp)
            ?.dpFromMillimeters(CALIBRATED_QWERTY_PITCH_MM)
    }
    // 分体 = 正常 26 键 + 每行中线处同宽的一条缝：错位、键宽、按键功能都与正常键盘一致。
    val splitGap = LocalSplitKeyboardGap.current
    val splitGapSetting = LocalSplitGapPreview.current?.value ?: LocalKeyboardInputPreferences.current.let {
        if (metricConfiguration.screenWidthDp > metricConfiguration.screenHeightDp) it.splitGapLandscape else it.splitGapPortrait
    }
    BoxWithConstraints(modifier.then(if (splitKeyboard && splitGap != null)
        Modifier.onGloballyPositioned { splitGap.reportAreaTop(it.boundsInWindow().top) } else Modifier)) {
    val splitGutterDp = SplitKeyboardGeometry.gutterDp(uiState.isFloatingMode)
    val keyboardWidth = maxWidth
    val keyboardHeight = maxHeight
    val zhuyinStaggered = zhuyin && resolveZhuyinStaggered(
        LocalKeyboardInputPreferences.current.zhuyinStaggeredLayout,
        keyboardWidth.value,
    )
    val zhuyinStraight = zhuyin && !zhuyinStaggered
    val effectiveKeyRows = if (zhuyinStraight) zhuyinStraightRows(keyRows) else keyRows
    val splitGapFraction = if (splitKeyboard) SplitKeyboardGeometry.resolvedGap(
        splitGapSetting, maxWidth.value, splitGutterDp, physicalTargetCellDp) else 0f
    val splitGapDp = (splitGapFraction * maxWidth.value).dp
    // 「中文键盘字母显示大写」：键盘里读 uppercaseKeyLabels 的地方（26 键三种行、14 键左右滑提示）按当前语言取值，只用于显示，不保存。
    val keyLabelPrefs = LocalKeyboardInputPreferences.current.let {
        it.copy(uppercaseKeyLabels = letterLabelsUppercase(it, isAsciiMode, uiState.inputProfile))
    }
    val spacingColumns = letterKeyboardColumns(effectiveKeyRows, fourteenKey)
    val spacingPolicy = if (spacingColumns <= 7f) KeyVisualPolicy.FourteenKey else KeyVisualPolicy.Qwerty
    // 分体两半贴住左右边：不套用居中的键宽上限。
    CompositionLocalProvider(LocalKeyboardExplicitWidth provides (LocalKeyboardExplicitWidth.current || splitKeyboard),
        LocalDoublePinyinKeyHints provides dpKeyHints, LocalKeyboardInputPreferences provides keyLabelPrefs) {
    KeyboardKeySpacingScope(Modifier.fillMaxSize(),
        columns = spacingColumns,
        // 数字行和字母行共用键盘高度：多一排就按多出的份数算每排高度，键高与纵缝跟着变。
        rows = 4f + numberRowWeight,
        widthFraction = if (splitKeyboard) SplitKeyboardGeometry.keyWidthFraction(
            maxWidth.value, splitGapFraction, splitGutterDp) else 1f,
        policy = spacingPolicy,
        allowShrink = uiState.isFloatingMode,
        applyGutter = true,
        growthSpacing = KeysConfigHelper.getKeyboardKeyConfig().spacingFor("qwerty"),
        // 分体两半贴边、中缝按 8dp 外边距算（SplitKeyboardGeometry.gutterDp），加宽按键不改分体。
        widenKeys = LocalKeyboardInputPreferences.current.wideKeys && !splitKeyboard,
    ) { bodyModifier ->
    val splitCellDp = LocalKeyboardKeyVisualMetrics.current.cellWidthDp
    val letterRowGeometry = standardLetterRowGeometry(
        keyRows = effectiveKeyRows,
        cellWidthDp = splitCellDp,
        hasCustomLayout = letterLayout != null,
        isSplit = false,
    )
    // xime.custom.yaml keyboard.<section>.geometry：第二行缩进、删除键份数、Shift 开关和份数，写了哪项换哪项。
    // 方案换用应用内自定义布局时同样生效。
    val geometryOverride = remember(cfgVer, uiState.currentSchemaId, isAsciiMode) {
        KeysConfigHelper.letterGeometryOverride(uiState.currentSchemaId, isAsciiMode)
    }
    val overrideRowInset = geometryOverride?.middleRowInset?.let { cells ->
        (cells * firstRowCellDp(splitCellDp, letterKeyboardColumns(effectiveKeyRows, fourteenKey),
            effectiveKeyRows.firstOrNull().orEmpty(), weighted = fourteenKey || letterLayout != null)).dp
    }
    val standardRowInset = overrideRowInset ?: letterRowGeometry?.middleRowInsetDp?.dp
    val standardRowEndInset = overrideRowInset ?: letterRowGeometry?.middleRowEndInsetDp?.dp
    // geometry.shift_key：关掉时第三行不放 Shift（份数按 0 算），写了 weight 按它；默认照旧。
    val shiftKeyShown = geometryOverride?.shiftKeyEnabled != false
    val frameSideKeyWeight = letterRowGeometry?.outerKeyWeight ?: 1.4f
    val letterSideKeyWeight = if (!shiftKeyShown) 0f else geometryOverride?.shiftKeyWeight ?: frameSideKeyWeight
    val letterDeleteKeyWeight = geometryOverride?.deleteKeyWeight ?: letterRowGeometry?.deleteKeyWeight ?: 1.4f
    val letterBottomWeight = letterRowGeometry?.bottomLetterWeight ?: 7f
    val splitWeighted = letterLayout != null || fourteenKey
    val baseRow1 = effectiveKeyRows.getOrElse(1) { listOf("a", "s", "d", "f", "g", "h", "j", "k", "l") }
    val splitRow1InsetDp = standardRowInset
        ?: if ((if (splitWeighted) baseRow1.sumOf { it.length } else baseRow1.size) > 9) 0.dp else 16.dp
    // 14 键分体：跨中线的双字母键拆成两个单字母键，其余行与键不变。
    val pairedRows = if (splitKeyboard && fourteenKey && effectiveKeyRows.size >= 3) listOf(
        SplitKeyboardGeometry.splitStraddlingPairs(effectiveKeyRows[0], 0f),
        SplitKeyboardGeometry.splitStraddlingPairs(effectiveKeyRows[1], splitRow1InsetDp.value / splitCellDp.coerceAtLeast(1f)),
        SplitKeyboardGeometry.splitStraddlingPairs(effectiveKeyRows[2], letterSideKeyWeight),
    ) + effectiveKeyRows.drop(3) else effectiveKeyRows
    // 按住 !@# 当 Ctrl：俄、韩语键盘的字母键按位置发 26 键同一格的 Ctrl+字母（用户 11-17）。
    // 键区节点跨方案、中英切换保留：换新的 shiftSlideTargets 不等布局回调就知道键区在哪。
    val keyboardArea = remember { KeyboardArea() }
    val shiftSlideTargets = remember(uiState.currentSchemaId, isAsciiMode) {
        ShiftSlideTargets(ctrlLetterOf = KeysConfigHelper::ctrlLetter, area = keyboardArea)
    }
    val dragSpace = LocalKeyDragSpace.current
    val shiftMode by viewModel.shiftMode.collectAsStateWithLifecycle()
    // 14 键按住 Shift 拖动时，双字母键拆回单字母键，键帽显示手指实际停的那个字母；松开 Shift 恢复（用户 10-21）。
    // 按住符号键当 Ctrl 时同样拆开，每个字母各显示自己的快捷键（用户 10-24）；和键面一起等按满时限或拖出才拆，点一下开符号不闪（10-31）。
    // Shift 亮着（单次、锁定、按住）时也拆开：大写只能是一个确定的字母，点哪个出哪个，bn 不再只出 B（10-27）。
    // 按字母数定宽，拆开后每个字母的位置和宽度不变。
    // 自建布局的合并键（we、rt）按住 Ctrl 或 Shift 拖动时同样拆开，各显示自己的快捷键（用户 11-17）；大写不拆，点按照旧。
    // 分体时左右两半按合并键的格数切，拆开会挪动切点，先不拆。
    val customPairs = letterLayout != null && !honeycomb && !splitKeyboard && letterLayout.mergedGroups.isNotEmpty() &&
        (shiftSlideTargets.dragging || shiftSlideTargets.ctrlFaces)
    val renderRows = if (customPairs || fourteenKey && (shiftSlideTargets.dragging || shiftSlideTargets.ctrlFaces || shiftMode.isShifted)) pairedRows.mapIndexed { index, row ->
        if (index > 2) row else row.flatMap { key ->
            if (key.length == 2 && key.all { it.lowercaseChar() in 'a'..'z' }) listOf(key.take(1), key.drop(1)) else listOf(key)
        }
    } else pairedRows
    // 「合并键均匀排布」：自建字母排列和 14 键（默认关）；分体按 26 键中线拆左右，仍严格对齐。
    val evenMergedKeys = (letterLayout != null || fourteenKey) && !splitKeyboard &&
        LocalKeyboardInputPreferences.current.evenMergedKeys
    // 14 键拆开时每个字母各占原合并键的一半，拆开前后不跳位；没拆或没打开时为 null，按键自己的份数。
    val renderSpans: List<List<Float>>? = if (customPairs && letterLayout != null)
        pairedRows.take(3).map { row -> splitPairSpans(row, evenMergedKeys, letterLayout.widths) }
    else if (evenMergedKeys && fourteenKey && renderRows !== pairedRows)
        pairedRows.take(3).map { splitPairSpans(it, true) } else null
    val splitRow0 = renderRows.getOrElse(0) { listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p") }
    val splitRow1 = renderRows.getOrElse(1) { listOf("a", "s", "d", "f", "g", "h", "j", "k", "l") }
    val splitRow2 = renderRows.getOrElse(2) { listOf("z", "x", "c", "v", "b", "n", "m") }
    // 每行左半的键数；-1 表示不分体。
    val splitAt0 = if (splitKeyboard) SplitKeyboardGeometry.leftCount(splitRow0, 0f, splitWeighted,
        letterLayout?.rowWidths(splitRow0)) else -1
    val splitAt1 = if (splitKeyboard) SplitKeyboardGeometry.leftCount(splitRow1,
        splitRow1InsetDp.value / splitCellDp.coerceAtLeast(1f), splitWeighted,
        letterLayout?.rowWidths(splitRow1)) else -1
    val splitAt2 = if (splitKeyboard) SplitKeyboardGeometry.leftCount(splitRow2, letterSideKeyWeight, splitWeighted,
        letterLayout?.rowWidths(splitRow2)) else -1
    // 「分体右半边补充 G、V 键」只在 26 键分体时生效；14 键、注音、蜂窝和不分体的键盘不受影响。
    val splitRightG = splitKeyboard && !fourteenKey && !zhuyin && !honeycomb &&
        LocalKeyboardInputPreferences.current.splitRightG
    val isShifted = shiftMode.isShifted

    val context = LocalContext.current
    val kbColors = KeysConfigHelper.getKeyboardColors()
    val longToColor: (Long) -> Color = { if (it > 0xFFFFFF) Color(it) else Color(0xFF000000 or it) }
    val activePalette = com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current
    val keyboardBackgroundColor = activePalette?.background
        ?: KeyboardThemes.getKeyboardBackgroundColor(uiState.themeId, uiState.isDarkTheme)
    val themeScheme = KeyboardThemes.getRenderingScheme(uiState.themeId)
    val themeSpecialKeyColor = activePalette?.function
        ?: KeyboardThemes.getSpecialKeyColor(uiState.themeId, uiState.isDarkTheme)
    val keyBackgroundColor = activePalette?.key
        ?: KeyboardThemes.getKeyBgColorOverride(uiState.themeId, uiState.isDarkTheme)
        ?: if (uiState.isDarkTheme) longToColor(kbColors.keyBgColorDark) else longToColor(kbColors.keyBgColor)
    val keyTextColor = activePalette?.text
        ?: KeyboardThemes.getKeyTextColorOverride(uiState.themeId, uiState.isDarkTheme)
        ?: if (uiState.isDarkTheme) longToColor(kbColors.keyTextColorDark) else longToColor(kbColors.keyTextColor)
    val specialKeyBackgroundColor = activePalette?.function
        ?: com.kingzcheung.xime.ui.theme.resolvedSpecialKeyColor(
            themeScheme, uiState.isDarkTheme,
            (if (uiState.isDarkTheme) kbColors.specialKeyBgColorDark else kbColors.specialKeyBgColor)?.let(longToColor)
        )
    val specialKeyTextColor = activePalette?.functionText
        ?: if (uiState.isDarkTheme) Color.White
        else KeyboardThemes.getSpecialKeyTextColor(uiState.themeId, false)
    val enterKeyBackgroundColor = activePalette?.enter
        ?: KeyboardThemes.getEnterKeyColor(uiState.themeId, uiState.isDarkTheme)
    val bubbleBgColor = activePalette?.function
        ?: if (uiState.isDarkTheme) themeScheme.specialKeyDark
        else themeScheme.specialKeyLight
    val kbShadow = KeysConfigHelper.getKeyboardShadow()
    val kbKey = KeysConfigHelper.getKeyboardKeyConfig()
    val shadowEnabled = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
        .resolveKeyShadowEnabled(kbShadow.enabled)
    val shadowElevation = kbShadow.elevation.dp
    val shadowShapeRadius = kbShadow.shapeRadius.dp
    val schemaName = uiState.schemaName
    val enterKeyText = uiState.enterKeyText
    val isDarkTheme = uiState.isDarkTheme
    val isSttEnabled = uiState.isSttEnabled
    val isVoiceMode = uiState.isVoiceMode
    val isVoiceSticky = uiState.voiceSticky
    val onKeyPressDown = callbacks.onKeyPressDown
    val onKeyRelease = callbacks.onKeyRelease
    val onVoiceModeChange = callbacks.onVoiceModeChange
    val preserveEnglishCorners = isAsciiMode || uiState.inputProfile.language.typesLettersDirectly
    val onCommitText: ((String) -> Unit)? = if (preserveEnglishCorners) {
        callbacks.onCommitExactText ?: callbacks.onCommitText
    } else {
        callbacks.onCommitText
    }
    val onGestureAction: (GestureAction, String) -> Unit = { action, value ->
        when (action) {
            GestureAction.SWITCH_ROUTE -> {
                val overlayRoute = when (value) {
                    "emoji" -> OverlayRoute.Emoji
                    "symbol" -> OverlayRoute.Symbol
                    else -> null
                }
                overlayRoute?.let { viewModel.showOverlay(it) }
            }
            GestureAction.TOGGLE_ASCII -> {
                FileLogger.i("XimeKeyboard", "earth key toggle_ascii tapped, ui ascii=${uiState.isAsciiMode}")
                viewModel.resetShift()
                callbacks.onKeyPress("ime_switch", uiState.isAsciiMode)
            }
            GestureAction.DELETE -> {
                callbacks.onKeyPress("delete", false)
            }
            GestureAction.TOGGLE_SYMBOLS -> {
                callbacks.onKeyPress("mode_change", false)
            }
            GestureAction.TOGGLE_SHIFT -> {
                viewModel.toggleShift()
            }
            else -> callbacks.onGestureAction?.invoke(action, value) ?: Unit
        }
    }
    var swipeUpHintsEnabled by remember {
        mutableStateOf(
            SettingsPreferences.isSwipeUpHintsEnabled(
                context
            )
        )
    }
    var swipeDownHintsEnabled by remember {
        mutableStateOf(
            SettingsPreferences.isSwipeDownHintsEnabled(
                context
            )
        )
    }

    // 监听设置变化
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener =
            android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                when (key) {
                    SettingsPreferences.KEY_SWIPE_UP_HINTS_ENABLED ->
                        swipeUpHintsEnabled = SettingsPreferences.isSwipeUpHintsEnabled(context)

                    SettingsPreferences.KEY_SWIPE_DOWN_HINTS_ENABLED ->
                        swipeDownHintsEnabled = SettingsPreferences.isSwipeDownHintsEnabled(context)
                }
            }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    LaunchedEffect(Unit) {
        SubcharHelper.init(context)
    }

    val swipeBubble = rememberSwipeBubbleController()
    val keyboardBounds = remember { arrayOf(Rect.Zero) }
    var keyboardWidthPx by remember { mutableFloatStateOf(0f) }
    val liveKeyboardBounds = remember { LiveBounds() }
    val longPressMenuKeyboard: () -> Rect = remember(liveKeyboardBounds) { { liveKeyboardBounds.current(keyboardBounds[0], "keyboard") } }
    // 滑行：英文 26 键出整词（「滑行输入」）；中文全拼、双拼 26 键（含分体、自定义字母排列）出一个词的编码交给 Rime
    // （「中文滑行输入」，单独的开关，默认关）。整键盘滑动移动光标与其冲突时让位。
    // 角标照常按两个角标提示开关显示，滑行不改它（用户 10-31：不能改他的习惯）。
    val glidePrefs = LocalKeyboardInputPreferences.current
    val glideProfile = uiState.inputProfile
    // 导入的自定义编码方案在「滑行输入」里给它选了全拼或某套双拼时也滑行（#303）。
    val chineseGlideEncoding = if (isAsciiMode || !glidePrefs.chineseGlideTyping) null else
        com.kingzcheung.xime.glide.chineseGlideEncoding(glideProfile, uiState.currentSchemaId, glidePrefs.externalGlideEncodings)
    val chineseGlide = chineseGlideEncoding != null
    val glideEnabled = (isAsciiMode && glidePrefs.glideTyping && callbacks.onGlideWord != null || chineseGlide && callbacks.onGlideCode != null) &&
        glidePrefs.cursorGesture != CursorGestureMode.KEYBOARD && !(isVoiceMode && !isVoiceSticky)
    val glideTrail = remember { GlideTrail() }
    val glideScope = rememberCoroutineScope()
    val glideContext = LocalContext.current.applicationContext
    // 实时预览（「滑行时实时显示词」，默认关）：手指移动中每隔 [GLIDE_PREVIEW_INTERVAL_MS] 在后台按当前整条轨迹识别一次，
    // 写出现在抬手会出的词；同一时间只算一个，抬手时作废没算完的，不拖慢抬手后的识别。
    val glidePreviewOn = glideEnabled && glidePrefs.glidePreview
    val glidePreview = remember { GlidePreviewJob() }
    val currentHasCustomLetterWidth by rememberUpdatedState(
        com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current.hasCustomLetterWidth
    )
    val onGlideProgress: ((() -> Triple<FloatArray, FloatArray, LongArray>) -> Unit)? = if (!glidePreviewOn) null else progress@{ points ->
        val gesture = glideTrail.gesture
        if (glidePreview.gesture != gesture) {
            glidePreview.start(gesture)
            glidePreview.english = if (chineseGlide) null else runCatching { callbacks.glidePreviewer?.invoke() }.getOrNull()
            glidePreview.left = if (chineseGlide) runCatching { callbacks.t9LeftContext() }.getOrNull() else null
            glidePreview.customWidths = if (chineseGlide) currentHasCustomLetterWidth else false
        }
        glidePreview.points = points
        if (glidePreview.job?.isActive == true) { glidePreview.moved = true; return@progress }
        val chinese = chineseGlide
        val doublePinyin = if (chinese) chineseGlideEncoding?.doublePinyin else null
        val personalLearning = chinese && glidePrefs.personalChineseGlideLearning
        val glideSchemaKey = if (chinese) (doublePinyin?.id ?: "pinyin") else ""
        val english = glidePreview.english
        val left = glidePreview.left
        val shift = viewModel.shiftMode.value
        val case: (String) -> String = { word -> com.kingzcheung.xime.glide.glideCased(word, shift.isShifted,
            shift == com.kingzcheung.xime.viewmodel.ShiftMode.CAPS) }
        glidePreview.job = glideScope.launch {
            do {
                glidePreview.moved = false
                val keys = geometry.snapshot()
                val (xs, ys, ts) = glidePreview.points?.invoke() ?: break
                if (keys.size < 26 || xs.size < 2) break
                val keyUnit = com.kingzcheung.xime.glide.GlideLexicon.keyboard(keys).keyUnit
                var arcLen = 0f
                for (i in 1 until xs.size) arcLen += kotlin.math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
                if (glidePreview.lastDecodeArcLen > 0f && (arcLen - glidePreview.lastDecodeArcLen) < keyUnit * 0.28f) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { kotlinx.coroutines.delay(GLIDE_PREVIEW_INTERVAL_MS) }
                    continue
                }
                glidePreview.lastDecodeArcLen = arcLen
                val glideBucket = if (chinese) com.kingzcheung.xime.glide.PersonalGlideCalibration.bucketFor(keys, glidePreview.customWidths) else "p"
                val preview = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    runCatching {
                        val keyboard = com.kingzcheung.xime.glide.GlideLexicon.keyboard(keys)
                        if (chinese) {
                            com.kingzcheung.xime.glide.GlideLexicon.decodePreview(
                                glideContext,
                                keyboard,
                                doublePinyin,
                                xs,
                                ys,
                                left = left,
                                ts = ts.takeIf { it.size == xs.size },
                                schemaKey = glideSchemaKey,
                                bucket = glideBucket,
                                personalCalibration = personalLearning,
                            ).firstOrNull()?.word?.let { it to null }
                        } else {
                            val candidates = com.kingzcheung.xime.glide.GlideLexicon.decoder(glideContext, keyboard).decode(xs, ys)
                            if (candidates.isEmpty()) null else {
                                val shown = english?.invoke(candidates, case) ?: GlideEnglishPreview(case(candidates.first().word),
                                    candidates.map { case(it.word) })
                                null to shown
                            }
                        }
                    }.getOrNull()
                }
                // 抬手或已经开始下一笔：这次的结果不再显示。
                if (glideTrail.gesture != gesture || glideTrail.points.isEmpty()) break
                if (chinese) {
                    val code = preview?.first.orEmpty()
                    if (code.isNotEmpty()) {
                        if (code == glidePreview.lastSentCode) {
                            // 回到已展示编码时立刻清空 pendingCode，杜绝 A→B→A→B 被误判为连续两次 B。
                            glidePreview.pendingCode = ""
                        } else {
                            val arcSinceSent = arcLen - glidePreview.lastSentArcLen
                            val monotonic = glidePreview.lastSentCode.isEmpty() || code.startsWith(glidePreview.lastSentCode)
                            val confirmed = code == glidePreview.pendingCode || arcSinceSent >= keyUnit * 1.15f
                            if (monotonic || confirmed) {
                                glidePreview.lastSentCode = code
                                glidePreview.pendingCode = ""
                                glidePreview.lastSentArcLen = arcLen
                                callbacks.onGlidePreviewCode?.invoke(code, uiState.inputSessionId, gesture)
                            } else {
                                glidePreview.pendingCode = code
                            }
                        }
                    }
                } else preview?.second?.let { callbacks.onGlideEnglishPreview?.invoke(it, uiState.inputSessionId) }
                // 歇一会儿再看手指有没有动，限制识别频率（在后台计时，不占主线程）。
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { kotlinx.coroutines.delay(GLIDE_PREVIEW_INTERVAL_MS) }
            } while (glidePreview.moved)
        }
    }
    val onGlideTrace: (FloatArray, FloatArray) -> Unit = trace@{ xs, ys ->
        glidePreview.stop()
        val heldPreview = if (chineseGlide) callbacks.onGlidePreviewHold?.invoke() else callbacks.onEnglishGlidePreviewHold?.invoke()
        if (heldPreview == null) callbacks.onGlidePreviewEnd?.invoke()
        val keys = geometry.snapshot()
        if (keys.size < 26) {
            com.kingzcheung.xime.util.FileLogger.w("GlideDrop",
                com.kingzcheung.xime.glide.glideDropNote("keys_lt_26", keys, xs, ys, heldPreview != null))
            heldPreview?.let { callbacks.onGlidePreviewFinish?.invoke(it, false) }; return@trace
        }
        // 输入框归属在抬手时确定；识别完成前切换输入框则作废。
        val inputContext = runCatching { callbacks.captureInputContext() }.getOrNull() ?: run {
            com.kingzcheung.xime.util.FileLogger.w("GlideDrop",
                com.kingzcheung.xime.glide.glideDropNote("no_input_context", keys, xs, ys, heldPreview != null))
            heldPreview?.let { callbacks.onGlidePreviewFinish?.invoke(it, false) }; return@trace
        }
        val shift = viewModel.shiftMode.value
        // 中文：双拼按当前方案换码，全拼为空。
        val doublePinyin = chineseGlideEncoding?.doublePinyin
        val chinese = chineseGlide
        // 中文按前文选编码（组合为空时光标前已上屏的字，和九键组句同一个来源）；在主线程读，识别在后台。
        // 这一笔开过实时预览就用预览开头那份：这时光标前已经有预览写进去的组合文字。
        val left = if (!chinese) null else com.kingzcheung.xime.glide.ChineseGlideContext.leftAtRelease(
            glideTrail.gesture, glidePreview.gesture, glidePreview.left) { runCatching { callbacks.t9LeftContext() }.getOrNull() }
        val tsSnapshot = if (chinese) glideTrail.lastTraceTs else LongArray(0)
        val personalLearning = chinese && glidePrefs.personalChineseGlideLearning
        val glideSchemaKey = if (chinese) (doublePinyin?.id ?: "pinyin") else ""
        val customWidths = if (!chinese) false else if (glideTrail.gesture == glidePreview.gesture) glidePreview.customWidths else currentHasCustomLetterWidth
        val glideBucket = if (chinese) com.kingzcheung.xime.glide.PersonalGlideCalibration.bucketFor(keys, customWidths) else "p"
        glideScope.launch {
            var handedOff = false
            try {
            val baseKeyboard = com.kingzcheung.xime.glide.GlideLexicon.keyboard(keys)
            val candidates = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                // 词表读不出来时这一笔当没认出，不闪退（用户 11-12）。
                com.kingzcheung.xime.glide.GlideLexicon.decodeStroke(
                    glideContext,
                    baseKeyboard,
                    chinese,
                    doublePinyin,
                    xs,
                    ys,
                    left,
                    ts = tsSnapshot.takeIf { it.size == xs.size },
                    schemaKey = glideSchemaKey,
                    bucket = glideBucket,
                    personalCalibration = personalLearning,
                )
            }
            if (candidates.isEmpty()) {
                // 很短又认不出词：快打时手指一抖被当成了滑行，按点了起点那个键算，不吞这一下（用户 11-11）。
                val tapKey = com.kingzcheung.xime.glide.shortGlideTapKey(keys, xs, ys)?.toString()
                if (tapKey == null) com.kingzcheung.xime.util.FileLogger.w("GlideDrop",
                    com.kingzcheung.xime.glide.glideDropNote("no_candidates", keys, xs, ys, heldPreview != null))
                tapKey?.let { key ->
                    val value = com.kingzcheung.xime.rime.MergedLetterInput.tapValue(key,
                        KeysConfigHelper.getKeyCommitValue(key, isAsciiMode), false, shift.isShifted)
                    kotlinx.coroutines.withContext(inputContext) { onKeyPress(value) }
                }
                return@launch
            }
            viewModel.onCharacterTyped()
            if (chinese) {
                val dispatch = com.kingzcheung.xime.glide.ChineseGlideDispatch(
                    candidates = candidates,
                    keyboard = baseKeyboard,
                    xs = xs,
                    ys = ys,
                    ts = tsSnapshot,
                    bucket = glideBucket,
                    schemaKey = glideSchemaKey,
                    leftContext = left,
                    previewToken = heldPreview,
                    personalLearning = personalLearning,
                    fixedTwoKey = doublePinyin != null,
                )
                kotlinx.coroutines.withContext(inputContext) {
                    callbacks.onGlideCandidates?.invoke(dispatch)
                        ?: callbacks.onGlideCode?.invoke(
                            candidates.first().word,
                            com.kingzcheung.xime.glide.chineseGlideAlternatives(candidates),
                            heldPreview,
                        )
                }
                handedOff = true
                return@launch
            }
            val case: (String) -> String = { word -> com.kingzcheung.xime.glide.glideCased(word, shift.isShifted,
                shift == com.kingzcheung.xime.viewmodel.ShiftMode.CAPS) }
            kotlinx.coroutines.withContext(inputContext) { callbacks.onGlideWord?.invoke(candidates, case) }
            handedOff = heldPreview != null && callbacks.onGlideWord != null
            } finally {
                if (!handedOff) heldPreview?.let { callbacks.onGlidePreviewFinish?.invoke(it, false) }
            }
        }
    }
    // 提前读入词表，第一次滑行不必等待。
    LaunchedEffect(glideEnabled, chineseGlide) {
        if (glideEnabled) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                if (chineseGlide) com.kingzcheung.xime.glide.GlideLexicon.warmupChinese(glideContext)
                else {
                    com.kingzcheung.xime.glide.GlideLexicon.words(glideContext)
                    com.kingzcheung.xime.glide.GlideLexicon.bigrams(glideContext)
                }
            }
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



    // 键缝动效的光层（默认关，关着时是 null）；蜂窝布局没有横平竖直的键缝，不画。
    val gapLight = rememberKeyGapLight(allowed = !honeycomb)
    // 大小写的显示一变就扩开或收回一次；只看状态，按下、松开不会各触发一次。
    KeyGapLightCase(gapLight, isShifted)
    // 按住符号键当 Ctrl：键面换成快捷键时从符号键扩开，换回字母时收回；中英、语言切换时从语言键扩开（用户 11-14）。
    KeyGapLightMode(gapLight, shiftSlideTargets.ctrlFaces, on = shiftSlideTargets.ctrlFaces)
    KeyGapLightMode(gapLight, isAsciiMode to uiState.currentSchemaId)
    // 换了一块新键盘、收起符号页时，从刚才点的切换键扩开（用户 11-22，见 KeyGapLightHandoff）。
    KeyGapLightUncover(gapLight)

    val activeSection = if (!isAsciiMode) KeysConfigHelper.mergedSectionForSchema(uiState.currentSchemaId) else null
    val layoutGeometryScope = when {
        letterLayout != null -> com.kingzcheung.xime.settings.KeyCustomStyleConfig.SCOPE_CUSTOM
        fourteenKey -> com.kingzcheung.xime.settings.KeyCustomStyleConfig.SCOPE_FOURTEEN
        activeSection != null -> com.kingzcheung.xime.settings.KeyCustomStyleConfig.sectionScope(activeSection)
        else -> null
    }
    val customKeyStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
        .withGeometryScope(layoutGeometryScope)
    CompositionLocalProvider(
        com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig provides customKeyStyle,
        LocalKeyGapLight provides gapLight,
        LocalFourteenKeyLayout provides fourteenKey,
        LocalLetterGeometry provides geometry,
        LocalCustomLayout provides letterLayout,
        LocalEvenMergedKeys provides evenMergedKeys,
        LocalHoneycombKeys provides honeycomb,
        LocalCustomAccent provides KeyboardThemes.getPrimaryColor(uiState.themeId, uiState.isDarkTheme),
        LocalShiftSlideTargets provides shiftSlideTargets,
        LocalLongPressMenuKeyboard provides longPressMenuKeyboard,
        LocalLetterGlide provides glideEnabled,
        LocalKeyCornerRadius provides customKeyStyle.resolveCornerRadius(null, kbKey.cornerRadius.dp),
        LocalEnterKeyColors provides KeyboardKeyColors(enterKeyBackgroundColor, specialKeyTextColor),
        LocalFunctionKeyColors provides KeyboardKeyColors(specialKeyBackgroundColor, specialKeyTextColor),
        LocalKeyVisualPadding provides PaddingValues(
            horizontal = kbKey.spacingFor("qwerty").first?.dp ?: 2.dp,
            vertical = kbKey.spacingFor("qwerty").second?.dp ?: 2.dp,
        ),
        LocalKeyboardPunctuation provides if (preserveEnglishCorners) null else LocalKeyboardPunctuation.current,
    ) {
    Box(
        modifier = bodyModifier
            .onGloballyPositioned { coordinates ->
                keyboardBounds[0] = coordinates.boundsInRoot()
                val width = coordinates.size.width.toFloat()
                if (keyboardWidthPx != width) keyboardWidthPx = width
                liveKeyboardBounds.coordinates = coordinates
                shiftSlideTargets.track(coordinates, dragSpace)
            }
            // 轨迹原点与键位同用键盘卡片坐标（未旋转时与 boundsInRoot 相同），旋转的悬浮键盘滑行落在手指下的键。
            .glideTyping(
                glideEnabled,
                geometry,
                { shiftSlideTargets.keyboardBounds.topLeft },
                glideTrail,
                onGlideTrace,
                onGlideProgress,
                onEnd = { glidePreview.stop(); callbacks.onGlidePreviewEnd?.invoke() },
                onClaimed = if (chineseGlide && glidePrefs.chineseGlideAutoCommit && !uiState.isRadicalLookupMode) {
                    callbacks.onChineseGlideStart
                } else null,
            )

    ) {
        // 最先画 = 在所有键帽底下，只从键缝里露出来。
        KeyGapLightLayer(gapLight, Modifier.matchParentSize())
        KeyboardSwipeBubbleOverlay(swipeBubble, bubbleBgColor, keyTextColor, specialKeyTextColor, keyboardWidthPx)
        if (glideEnabled) GlideTrailOverlay(glideTrail,
            KeyboardThemes.getAccentColor(uiState.themeId, uiState.isDarkTheme),
            Modifier.matchParentSize().zIndex(1f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .padding(bottom = KeyboardGridBottomMargin)
                        .then(if (splitKeyboard) Modifier.testTag("split-keyboard") else Modifier),
            ) {
                // Hexagon caps reach a sixth of a row beyond their cell; keep that room above the
                // first row and below the last letter row (five equal rows share the height).
                val honeycombOverhang = if (honeycomb) (keyboardHeight - 8.dp) / 32 else 0.dp

                // 删除键：26 键在第三行末尾，注音在第四行末尾。同步支持按住 Ctrl 另指点按与滑到删除键松手。
                val deleteKey: @Composable (Modifier) -> Unit = { keyModifier ->
                    val deleteTargetId = remember { Any() }
                    var deleteBounds by remember { mutableStateOf(Rect.Zero) }
                    val deleteCtrlBinding = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveBinding(
                        "delete", LocalKeyboardInputPreferences.current.ctrlBindings
                    )
                    val deleteCtrlEnabled = deleteCtrlBinding != com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE
                    val deleteCtrlLabel = if (shiftSlideTargets.ctrlFaces && deleteCtrlEnabled) {
                        com.kingzcheung.xime.keyboard.CtrlShortcuts.faceLabel(deleteCtrlBinding)
                    } else null
                    DisposableEffect(shiftSlideTargets) { onDispose { shiftSlideTargets.remove(deleteTargetId) } }
                    androidx.compose.runtime.SideEffect {
                        if (deleteCtrlEnabled && deleteBounds != Rect.Zero) {
                            shiftSlideTargets.putBackspace(deleteTargetId, deleteBounds)
                        } else {
                            shiftSlideTargets.remove(deleteTargetId)
                        }
                    }
                    SwipeableIconKeyButton(
                        icon = rememberVectorPainter(Icons.AutoMirrored.Filled.Backspace),
                        onClick = { if (!(deleteCtrlEnabled && shiftSlideTargets.ctrlBackspace())) onKeyPress("delete") },
                        backgroundColor = specialKeyBackgroundColor,
                        iconColor = specialKeyTextColor,
                        modifier = keyModifier
                            .fillMaxHeight()
                            .onGloballyPositioned { deleteBounds = dragSpace.bounds(it) }
                            .testTag("qwerty-delete-key").semantics { contentDescription = "删除" },
                        swipeText = "清空",
                        onSwipe = { onKeyPress("clear_composition") },
                        onLongClick = { if (!(deleteCtrlEnabled && shiftSlideTargets.ctrlBackspace())) onKeyPress("delete") },
                        onPress = { onKeyPressDown?.invoke("delete") },
                        onRelease = { onKeyRelease?.invoke("delete") },
                        followSymbolSwipeDirection = true,
                        upFeedback = KeyFlickFeedback.DELETE,
                        swipeUpLabel = "上滑清空",
                        downFeedback = KeyFlickFeedback.UNDO,
                        swipeDownLabel = "下滑撤回",
                        onSwipeUp = { onKeyPress("clear_all") },
                        onSwipeDown = { onKeyPress("undo_clear") },
                        distanceDelete = true,
                        onSwipeStateChange = { state, bounds ->
                            processSwipeState(
                                state,
                                bounds
                            )
                        },
                        shadowEnabled = shadowEnabled,
                        shadowElevation = shadowElevation,
                        shadowShapeRadius = shadowShapeRadius,
                        ctrlFaceLabel = deleteCtrlLabel,
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(top = honeycombOverhang),
                    verticalArrangement = Arrangement.Top,
                ) {
                    // 数字行：点按原样上屏，和字母键上角标的数字同一条路；分体时左右各占一半，中缝与字母行对齐。
                    if (numberKeys.isNotEmpty()) {
                        val numberSplitAt = numberRowSplitAt(numberKeys.size, splitKeyboard)
                        Box(modifier = Modifier.weight(customKeyStyle.rowHeightWeight(com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW_NUM, numberRowWeight))) {
                            if (isVoiceMode && !isVoiceSticky) {
                                DummyKeyboardRow(
                                    keys = numberKeys,
                                    keySpans = numberRowSpans(numberKeys.size, numberSplitAt),
                                    weightedLetters = false,
                                    keyBackgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
                                    keyboardBackgroundColor = keyboardBackgroundColor,
                                    splitAt = numberSplitAt, splitGap = splitGapDp, splitRow = NUMBER_ROW_SPLIT_ROW,
                                )
                            } else {
                                NumberKeyRow(
                                    keys = numberKeys,
                                    splitAt = numberSplitAt,
                                    splitGap = splitGapDp,
                                    keyBackgroundColor = keyBackgroundColor,
                                    keyTextColor = keyTextColor,
                                    shadowEnabled = shadowEnabled,
                                    shadowElevation = shadowElevation,
                                    shadowShapeRadius = shadowShapeRadius,
                                    onInput = { text -> (onCommitText ?: onKeyPress)(text) },
                                    onKeyPressDown = onKeyPressDown,
                                    onKeyRelease = onKeyRelease,
                                    onSwipeStateChange = { state, bounds -> processSwipeState(state, bounds) },
                                )
                            }
                        }
                    }

                    // 第一行
                    if (isVoiceMode && !isVoiceSticky) {
                        Box(modifier = Modifier.weight(customKeyStyle.rowHeightWeight(com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW_0, 1f))) {
                            DummyKeyboardRow(
                                keys = renderRows.getOrNull(0).orEmpty(),
                                keySpans = renderSpans?.getOrNull(0),
                                weightedLetters = LocalCustomLayout.current != null || fourteenKey,
                                keyBackgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
                                keyboardBackgroundColor = keyboardBackgroundColor,
                                splitAt = splitAt0, splitGap = splitGapDp, splitRow = 0,
                            )
                        }
                    } else {
                        Box(modifier = Modifier.weight(customKeyStyle.rowHeightWeight(com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW_0, 1f))) {
                            val row0 = renderRows.getOrElse(0) { listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p") }
                            KeyboardRowWithConfig(
                                keys = row0,
                                glideTopRow = true,
                                keySpans = renderSpans?.getOrNull(0),
                                edgeInset = if (honeycomb) (splitCellDp / 2f).dp else 0.dp,
                                onKeyPress = onKeyPress,
                                config = KeyboardRowConfig(
                                    keyBackgroundColor = keyBackgroundColor,
                                    keyTextColor = keyTextColor,
                                    keyboardBackgroundColor = keyboardBackgroundColor,
                                    shadowEnabled = shadowEnabled,
                                    shadowElevation = shadowElevation,
                                    shadowShapeRadius = shadowShapeRadius,
                                ),
                                isShifted = isShifted,
                                isAsciiMode = isAsciiMode,
                                onSwipeStateChange = { state, bounds ->
                                    processSwipeState(
                                        state,
                                        bounds
                                    )
                                },
                                onKeyPressDown = onKeyPressDown,
                                onKeyRelease = onKeyRelease,
                                swipeDownHintsEnabled = swipeDownHintsEnabled,
                                swipeUpHintsEnabled = swipeUpHintsEnabled,
                                onCommitText = onCommitText,
                                onGestureAction = onGestureAction,
                                configVersion = cfgVer,
                                splitAt = splitAt0, splitGap = splitGapDp, splitRow = 0,
                            )
                        }
                    }

                    // 第二行
                    val row1Raw = renderRows.getOrElse(1) { listOf("a", "s", "d", "f", "g", "h", "j", "k", "l") }
                    val (rawRow1Start, rawRow1End) = fourteenHomeRowInsets(
                        fourteenKey,
                        evenMergedKeys,
                        when {
                            zhuyinStaggered -> splitCellDp / 2f
                            zhuyinStraight -> 0f
                            else -> (standardRowInset
                                ?: if ((if (LocalCustomLayout.current != null) row1Raw.sumOf { it.length } else row1Raw.size) > 9) 0.dp else 16.dp).value
                        },
                        when {
                            zhuyinStaggered -> splitCellDp / 2f
                            zhuyinStraight -> 0f
                            else -> (standardRowEndInset ?: standardRowInset
                                ?: if ((if (LocalCustomLayout.current != null) row1Raw.sumOf { it.length } else row1Raw.size) > 9) 0.dp else 16.dp).value
                        },
                    )
                    val splitSymmetricHome = splitRightG && !fourteenKey && !zhuyin && !honeycomb &&
                        !splitWeighted && splitAt1 == 5 && row1Raw.size == 9 &&
                        row1Raw.all { it.length == 1 } && row1Raw[4].equals("g", ignoreCase = true)
                    val row2GapEligible = (!splitKeyboard || splitSymmetricHome) && !zhuyin && !honeycomb &&
                        row1Raw.size >= 2 && (rawRow1Start > 0f || rawRow1End > 0f || splitSymmetricHome)
                    val row2LeftMode = if (row2GapEligible) {
                        val row1Base = pairedRows.getOrElse(1) { row1Raw }
                        val fallbackGlobal = isStandardNineKeyRow1(
                            row1 = row1Base,
                            customWidths = row1Base.associateWith { key ->
                                (letterLayout?.widths?.get(key) ?: 1f) * customKeyStyle.widthScaleFor(key.lowercase())
                            },
                        )
                        customKeyStyle.effectiveRow2LeftGapMode(fallbackGlobal)
                    } else com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW2_GAP_KEEP
                    val row2RightMode = if (row2GapEligible) {
                        val row1Base = pairedRows.getOrElse(1) { row1Raw }
                        val fallbackGlobal = isStandardNineKeyRow1(
                            row1 = row1Base,
                            customWidths = row1Base.associateWith { key ->
                                (letterLayout?.widths?.get(key) ?: 1f) * customKeyStyle.widthScaleFor(key.lowercase())
                            },
                        )
                        customKeyStyle.effectiveRow2RightGapMode(fallbackGlobal)
                    } else com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW2_GAP_KEEP
                    val row2GapLayout = resolveRow2GapLayout(
                        leftMode = if (splitSymmetricHome) com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW2_GAP_KEEP else row2LeftMode,
                        rightMode = if (splitSymmetricHome) com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW2_GAP_KEEP else row2RightMode,
                        rawStartInsetDp = rawRow1Start,
                        rawEndInsetDp = rawRow1End,
                        defaultExtendLastKeyToEdge = fourteenHomeRowLastKeyToEdge(fourteenKey, row1Raw, evenMergedKeys),
                    )
                    val splitLeftFillRow = splitSymmetricHome &&
                        row2LeftMode != com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW2_GAP_KEEP
                    val splitRightFillRow = splitSymmetricHome &&
                        row2RightMode != com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW2_GAP_KEEP
                    if (isVoiceMode && !isVoiceSticky) {
                        val voiceRow1Start = if (splitSymmetricHome || row2GapLayout.extendFirstKeyToEdge) 0.dp else row2GapLayout.startInsetDp.dp
                        val voiceRow1End = if (splitSymmetricHome || row2GapLayout.extendLastKeyToEdge) 0.dp else row2GapLayout.endInsetDp.dp
                        val voiceRow1Spans = if (!splitSymmetricHome && row2GapEligible &&
                            (row2GapLayout.extendFirstKeyToEdge || row2GapLayout.extendLastKeyToEdge)
                        ) {
                            val unitDp = splitCellDp.coerceAtLeast(1f)
                            (renderSpans?.getOrNull(1)
                                ?: row1Raw.map { letterLayout?.widths?.get(it) ?: letterKeySpan(it, splitWeighted, evenMergedKeys) })
                                .mapIndexed { idx, base ->
                                    base +
                                        (if (idx == 0 && row2GapLayout.extendFirstKeyToEdge) rawRow1Start / unitDp else 0f) +
                                        (if (idx == row1Raw.lastIndex && row2GapLayout.extendLastKeyToEdge) rawRow1End / unitDp else 0f)
                                }
                        } else renderSpans?.getOrNull(1)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = voiceRow1Start, end = voiceRow1End)
                        ) {
                            DummyKeyboardRow(
                                keys = row1Raw,
                                keySpans = voiceRow1Spans,
                                weightedLetters = LocalCustomLayout.current != null || fourteenKey,
                                keyBackgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
                                keyboardBackgroundColor = keyboardBackgroundColor,
                                splitAt = splitAt1, splitGap = splitGapDp, splitRow = 1,
                                splitRightG = splitRightG, endInset = standardRowEndInset ?: 16.dp,
                                splitLeftFillRow = splitLeftFillRow,
                                splitRightFillRow = splitRightFillRow,
                            )
                        }
                    } else {
                        Box(modifier = Modifier.weight(customKeyStyle.rowHeightWeight(com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW_1, 1f))) {
                            KeyboardRowWithConfig(
                                keys = row1Raw,
                                keySpans = renderSpans?.getOrNull(1),
                                onKeyPress = onKeyPress,
                                config = KeyboardRowConfig(
                                    keyBackgroundColor = keyBackgroundColor,
                                    keyTextColor = keyTextColor,
                                    keyboardBackgroundColor = keyboardBackgroundColor,
                                    shadowEnabled = shadowEnabled,
                                    shadowElevation = shadowElevation,
                                    shadowShapeRadius = shadowShapeRadius,
                                ),
                                isShifted = isShifted,
                                isAsciiMode = isAsciiMode,
                                edgeInset = if (splitSymmetricHome) 0.dp else row2GapLayout.startInsetDp.dp,
                                edgeEndInset = if (splitSymmetricHome) 0.dp else row2GapLayout.endInsetDp.dp,
                                extendFirstKeyToEdge = !splitSymmetricHome && row2GapLayout.extendFirstKeyToEdge,
                                extendLastKeyToEdge = !splitSymmetricHome && row2GapLayout.extendLastKeyToEdge,
                                onSwipeStateChange = { state, bounds ->
                                    processSwipeState(
                                        state,
                                        bounds
                                    )
                                },
                                onKeyPressDown = onKeyPressDown,
                                onKeyRelease = onKeyRelease,
                                swipeDownHintsEnabled = swipeDownHintsEnabled,
                                swipeUpHintsEnabled = swipeUpHintsEnabled,
                                onCommitText = onCommitText,
                                onGestureAction = onGestureAction,
                                configVersion = cfgVer,
                                splitAt = splitAt1, splitGap = splitGapDp, splitRow = 1,
                                splitRightG = splitRightG,
                                splitLeftFillRow = splitLeftFillRow,
                                splitRightFillRow = splitRightFillRow,
                            )
                        }
                    }

                    // 第三行
                    if (isVoiceMode && !isVoiceSticky) {
                        Box(modifier = Modifier.weight(1f)) {
                            DummyBottomRow(
                                keys = renderRows.getOrNull(2).orEmpty(),
                                keySpans = renderSpans?.getOrNull(2),
                                weightedLetters = LocalCustomLayout.current != null || fourteenKey,
                                keyBackgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
                                specialKeyBackgroundColor = specialKeyBackgroundColor.copy(alpha = 0.5f),
                                keyboardBackgroundColor = keyboardBackgroundColor,
                                sideKeyWeight = if (!shiftKeyShown) 0f else geometryOverride?.shiftKeyWeight
                                    ?: if (letterRowGeometry != null) letterSideKeyWeight else 1.2f,
                                endKeyWeight = geometryOverride?.deleteKeyWeight
                                    ?: if (letterRowGeometry != null) letterDeleteKeyWeight else 1.2f,
                                letterWeight = letterBottomWeight,
                                splitAt = splitAt2, splitGap = splitGapDp,
                                splitRightG = splitRightG,
                            )
                        }
                    } else if (zhuyin) {
                        // 注音第三行：交错模式缩进半键，直列模式 10 列满宽对齐；均无 Shift 和删除键。
                        Box(modifier = Modifier.weight(1f)) {
                            KeyboardRowWithConfig(
                                keys = renderRows.getOrNull(2).orEmpty(),
                                onKeyPress = onKeyPress,
                                config = KeyboardRowConfig(
                                    keyBackgroundColor = keyBackgroundColor,
                                    keyTextColor = keyTextColor,
                                    keyboardBackgroundColor = keyboardBackgroundColor,
                                    shadowEnabled = shadowEnabled,
                                    shadowElevation = shadowElevation,
                                    shadowShapeRadius = shadowShapeRadius,
                                ),
                                isShifted = false,
                                isAsciiMode = isAsciiMode,
                                edgeInset = if (zhuyinStaggered) (splitCellDp / 2f).dp else 0.dp,
                                onSwipeStateChange = { state, bounds -> processSwipeState(state, bounds) },
                                onKeyPressDown = onKeyPressDown,
                                onKeyRelease = onKeyRelease,
                                swipeDownHintsEnabled = swipeDownHintsEnabled,
                                swipeUpHintsEnabled = swipeUpHintsEnabled,
                                onCommitText = onCommitText,
                                onGestureAction = onGestureAction,
                                configVersion = cfgVer,
                            )
                        }
                    } else {
                        KeyboardThirdLetterRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(customKeyStyle.rowHeightWeight(com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW_2, 1f))
                                .fillMaxHeight(),
                            shiftKeyShown = shiftKeyShown,
                            honeycomb = honeycomb,
                            letterSideKeyWeight = letterSideKeyWeight,
                            customKeyStyle = customKeyStyle,
                            ingOnShift = ingOnShift,
                            auxOnShift = auxOnShift,
                            viewModel = viewModel,
                            shiftMode = shiftMode,
                            uiState = uiState,
                            candidateState = candidateState,
                            shiftComposingSplit = shiftComposingSplit,
                            shiftSplit = shiftSplit,
                            renderRows = renderRows,
                            renderSpans = renderSpans,
                            fourteenKey = fourteenKey,
                            splitAt2 = splitAt2,
                            splitGapDp = splitGapDp,
                            splitRightG = splitRightG,
                            frameSideKeyWeight = frameSideKeyWeight,
                            letterDeleteKeyWeight = letterDeleteKeyWeight,
                            letterBottomWeight = letterBottomWeight,
                            isAsciiMode = isAsciiMode,
                            isShifted = isShifted,
                            swipeUpHintsEnabled = swipeUpHintsEnabled,
                            swipeDownHintsEnabled = swipeDownHintsEnabled,
                            keyBackgroundColor = keyBackgroundColor,
                            keyTextColor = keyTextColor,
                            specialKeyBackgroundColor = specialKeyBackgroundColor,
                            specialKeyTextColor = specialKeyTextColor,
                            keyboardBackgroundColor = keyboardBackgroundColor,
                            shadowEnabled = shadowEnabled,
                            shadowElevation = shadowElevation,
                            shadowShapeRadius = shadowShapeRadius,
                            onKeyPress = onKeyPress,
                            onCommitText = onCommitText,
                            onGestureAction = onGestureAction,
                            onKeyPressDown = onKeyPressDown,
                            onKeyRelease = onKeyRelease,
                            onSwipeStateChange = { state, bounds -> processSwipeState(state, bounds) },
                            deleteKey = deleteKey,
                        )
                    }

                    // 蜂窝布局的第四行字母（zxcvbnm），与第二行同宽对齐。注音的第四行 10 键，删除键在末尾占一键半宽。
                    renderRows.getOrNull(3)?.let { row3 ->
                        Row(modifier = Modifier.weight(1f)) {
                            if (isVoiceMode && !isVoiceSticky) DummyKeyboardRow(
                                keys = row3, weightedLetters = true,
                                keyBackgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
                                keyboardBackgroundColor = keyboardBackgroundColor,
                            ) else KeyboardRowWithConfig(
                                modifier = Modifier.weight(row3.size.toFloat()),
                                keys = row3,
                                onKeyPress = onKeyPress,
                                config = KeyboardRowConfig(
                                    keyBackgroundColor = keyBackgroundColor,
                                    keyTextColor = keyTextColor,
                                    keyboardBackgroundColor = keyboardBackgroundColor,
                                    shadowEnabled = shadowEnabled,
                                    shadowElevation = shadowElevation,
                                    shadowShapeRadius = shadowShapeRadius,
                                ),
                                isShifted = isShifted,
                                isAsciiMode = isAsciiMode,
                                onSwipeStateChange = { state, bounds -> processSwipeState(state, bounds) },
                                onKeyPressDown = onKeyPressDown,
                                onKeyRelease = onKeyRelease,
                                swipeDownHintsEnabled = swipeDownHintsEnabled,
                                swipeUpHintsEnabled = swipeUpHintsEnabled,
                                onCommitText = onCommitText,
                                onGestureAction = onGestureAction,
                                configVersion = cfgVer,
                            )
                            // 交错注音的删除键在第四行末尾占一键半宽；直列注音的删除键挪到底排右侧，此处留满 10 键。
                            if (zhuyinStaggered && !(isVoiceMode && !isVoiceSticky)) deleteKey(Modifier.weight(ZHUYIN_DELETE_KEY_WEIGHT))
                        }
                        Spacer(Modifier.height(honeycombOverhang))
                    }

                    // 底排保留共用权重及逗号/地球等宽；宽屏实体字母错位不移动底排。
                    // 注音的底排同 26 键的比例（首行 11 键不是旧式布局）。
                    val bottomPrefs = LocalKeyboardInputPreferences.current
                    val bottom = letterKeyboardBottomRow(keyRows, fourteenKey || zhuyin)
                    val symbolHidden = customKeyStyle.isKeyHidden("symbol")
                    val numberHidden = customKeyStyle.isKeyHidden("number")
                    val languageHidden = customKeyStyle.isKeyHidden("language")
                    val modeSlots = buildList {
                        if (!symbolHidden) add(1)
                        if (!numberHidden) add(2)
                    }
                    // 空格左侧逗号、右侧句号；支持在可视化自定义中单独隐藏。
                    val commaOnLeft = bottomPrefs.qwertyCommaKey && !customKeyStyle.isKeyHidden("comma")
                    val periodOnRight = bottomPrefs.qwertyPeriodKey && !customKeyStyle.isKeyHidden("period")
                    val punctuationFull = LocalKeyboardPunctuation.current?.full ?: !isAsciiMode
                    val englishBottomPunct = isAsciiMode || uiState.inputProfile.language.typesLettersDirectly
                    val (leftPunctuation, rightPunctuation) = spacePunctuationKeys(commaOnLeft, periodOnRight,
                        punctuationFull, english = englishBottomPunct,
                        japanese = LocalKeyboardPunctuation.current?.japanese == true)
                    val resolvedBottom = resolveQwertyBottomRowWeights(
                        bottom = bottom,
                        symbolVisible = !symbolHidden,
                        numberVisible = !numberHidden,
                        commaVisible = commaOnLeft,
                        periodVisible = rightPunctuation != null,
                        languageVisible = !languageHidden,
                        symbolScale = customKeyStyle.widthScaleFor("symbol"),
                        numberScale = customKeyStyle.widthScaleFor("number"),
                        commaScale = customKeyStyle.widthScaleFor("comma"),
                        periodScale = customKeyStyle.widthScaleFor("period"),
                        languageScale = customKeyStyle.widthScaleFor("language"),
                        enterScale = customKeyStyle.widthScaleFor("enter"),
                        spaceScale = customKeyStyle.widthScaleFor("space"),
                    )
                    val symbolKeyWeight = resolvedBottom.symbol
                    val numberKeyWeight = resolvedBottom.number
                    val commaKeyWeight = resolvedBottom.comma
                    val periodKeyWeight = resolvedBottom.period
                    val languageKeyWeight = resolvedBottom.language
                    val enterKeyWeight = resolvedBottom.enter
                    val bottomSpaceWeight = resolvedBottom.space
                    // 键面写什么就上屏什么：只有与当前宽度一致的全角标点走普通按键；
                    // 半角模式下滑的全角标点、中文状态的半角标点都原样上屏，避免被宽度设置转回去。
                    val commitPunctuation: (String) -> Unit = { text ->
                        if ((isAsciiMode && text.all { it.code <= 0x7E }) || (punctuationFull && text.any { it.code > 0x7E })) onKeyPress(text)
                        else (callbacks.onCommitExactText ?: onCommitText ?: onKeyPress)(text)
                    }
                    // 注音键盘长按逗号出配置里的标点气泡；气泡里写什么就原样上屏什么。
                    val commaLongPress = zhuyinCommaLongPressItems(zhuyin, isAsciiMode, KeysConfigHelper.getKeyGesture("'", isAsciiMode))
                    @Composable
                    fun RowScope.PunctuationKey(
                        key: SpacePunctuationKey,
                        punctId: String,
                        tag: String,
                        longPress: List<String>? = null,
                        weightOverride: Float? = null,
                    ) {
                        val punctCfgVer by KeysConfigHelper.configVersion.collectAsState()
                        val japaneseBottomPunct = LocalKeyboardPunctuation.current?.japanese == true && !englishBottomPunct
                        val punctOverrides = remember(punctCfgVer, englishBottomPunct, japaneseBottomPunct) {
                            KeysConfigHelper.bottomPunctuationMap(englishBottomPunct, japaneseBottomPunct)
                        }
                        val customUp = punctOverrides["${com.kingzcheung.xime.settings.QwertySwipeSymbols.BOTTOM_PUNCT_UP}.$punctId"]
                        val customDown = punctOverrides["${com.kingzcheung.xime.settings.QwertySwipeSymbols.BOTTOM_PUNCT_DOWN}.$punctId"]
                        val tapAction = remember(punctOverrides, punctId, key.primary) {
                            com.kingzcheung.xime.settings.QwertySwipeSymbols.resolvedBottomPunctuationTapAction(
                                punctId, key.primary, punctOverrides,
                            )
                        }
                        val tapLabelOverride = remember(punctOverrides, punctId) {
                            com.kingzcheung.xime.settings.QwertySwipeSymbols.resolvedBottomPunctuationTapLabel(
                                punctId, punctOverrides,
                            )
                        }
                        val primaryText = remember(punctOverrides, punctId, key.primary) {
                            com.kingzcheung.xime.settings.QwertySwipeSymbols.resolvedBottomPunctuationDisplayLabel(
                                punctId, key.primary, punctOverrides,
                            )
                        }
                        val punctPrefs = LocalKeyboardInputPreferences.current
                        val punctInputActions = LocalKeyboardInputActions.current
                        val keyUpHints = customKeyStyle.resolveUpCornerVisible(punctId, swipeUpHintsEnabled)
                        val keyDownHints = customKeyStyle.resolveDownCornerVisible(punctId, swipeDownHintsEnabled)
                        val disableHiddenUp = punctPrefs.hideCornerDisablesSwipe && !keyUpHints
                        val disableHiddenDown = punctPrefs.hideCornerDisablesSwipe && !keyDownHints
                        val allowActionIcon = punctPrefs.shortcutActionShowIcons && tapLabelOverride.isNullOrBlank()
                        val (centerVectorIcon, centerBitmapIcon) = rememberShortcutActionIcons(tapAction, allowActionIcon)
                        val isTextTap = tapAction is com.kingzcheung.xime.settings.NumberRowAction.Text
                        val labelFontSize = if (isTextTap) {
                            androidx.compose.ui.unit.TextUnit.Unspecified
                        } else {
                            shortcutActionLabelFontSize(primaryText)
                        }
                        val upText = (customUp ?: key.alternate).ifEmpty { null }
                        val downText = customDown?.ifEmpty { null }
                        // 主副字符已按全角/半角写定并原样上屏；键面不能再转一次，否则角标与副字符的宽度相反。
                        CompositionLocalProvider(LocalKeyboardPunctuation provides null) {
                        SwipeableKeyButton(
                            layoutMode = KeysConfigHelper.getButtonLayout(isAsciiMode),
                            // 逗号/句号与全盘其他按键统一遵循上下滑方向设置（默认下拉出上角标、上滑出下角标）。
                            followSymbolSwipeDirection = true,
                            text = primaryText,
                            styleKeyIdOverride = punctId,
                            onClick = {
                                if (tapAction is com.kingzcheung.xime.settings.NumberRowAction.Text) commitPunctuation(tapAction.text)
                                else dispatchNumberRowAction(tapAction, commitPunctuation, punctInputActions)
                            },
                            backgroundColor = keyBackgroundColor,
                            textColor = keyTextColor,
                            fontSize = labelFontSize,
                            iconSizeDp = 18f,
                            centerVectorIcon = centerVectorIcon,
                            centerBitmapIcon = centerBitmapIcon,
                            modifier = Modifier.weight(
                                weightOverride ?: if (punctId == com.kingzcheung.xime.settings.QwertySwipeSymbols.COMMA_KEY) commaKeyWeight else periodKeyWeight
                            ).testTag(tag),
                            swipeText = upText?.takeIf { keyUpHints },
                            symbolInputText = upText.takeUnless { disableHiddenUp },
                            onSwipe = upText?.takeUnless { disableHiddenUp }?.let { text ->
                                { _ ->
                                    if (text == SYLLABLE_SEPARATOR) onKeyPress(SYLLABLE_SEPARATOR)
                                    else commitPunctuation(text)
                                }
                            },
                            swipeDownText = downText?.takeIf { keyDownHints },
                            symbolInputDownText = downText?.takeUnless { disableHiddenDown || it == SYLLABLE_SEPARATOR },
                            swipeDownKeyLabel = downText?.takeIf { keyDownHints },
                            onSwipeDown = downText?.takeUnless { disableHiddenDown }?.let { text ->
                                { _ ->
                                    if (text == SYLLABLE_SEPARATOR) onKeyPress(SYLLABLE_SEPARATOR)
                                    else commitPunctuation(text)
                                }
                            },
                            onSwipeStateChange = { state, bounds -> processSwipeState(state, bounds) },
                            onPress = { onKeyPressDown?.invoke(punctId) },
                            onRelease = { onKeyRelease?.invoke(punctId) },
                            onLongPressSelect = if (longPress == null) null else { label ->
                                (callbacks.onCommitExactText ?: onCommitText ?: onKeyPress)(label)
                            },
                            longPressItems = longPress,
                            longPressMenuFirst = longPress != null,
                            shadowEnabled = shadowEnabled,
                            shadowElevation = shadowElevation,
                            shadowShapeRadius = shadowShapeRadius,
                        )
                        }
                    }
                    // 第四行（控制行）
                    val languageOnLeft = LocalKeyboardInputPreferences.current.languageKeyOnLeft
                    @Composable
                    fun RowScope.EarthLanguageKey(
                        weightOverride: Float? = null,
                        forceVisible: Boolean = false,
                    ) {
                        if (languageHidden && !forceVisible) return
                        val resolvedLanguageWeight = weightOverride ?: languageKeyWeight
                        if (isVoiceMode && !isVoiceSticky) {
                            DummyKeyButton(
                                backgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
                                modifier = Modifier.weight(resolvedLanguageWeight.coerceAtLeast(0.1f))
                            )
                            return
                        }
                        val k4KeyGesture = KeysConfigHelper.getKeyGesture("earth", isAsciiMode)
                        val k4TapAction = k4KeyGesture?.tap?.action
                        // 无 tap 手势配置时回退地球键默认语义：地球图标 + 中英切换。
                        // 否则键面空白（label=""/icon=null）且点击发出空键值——空键值在
                        // 中文模式会触发 ImeKeyRouter lowercase()[0] 越界崩溃（2026-09-14 实证）。
                        val isEarthDefaultTap = k4KeyGesture?.tap == null
                        val k4TapValue = k4KeyGesture?.tap?.value?.takeIf { it.isNotEmpty() } ?: "ime_switch"
                        val k4TapLabel = k4KeyGesture?.tap?.label?.takeIf { it.isNotEmpty() } ?: "中"
                        val k4Icon: Painter? = k4KeyGesture?.tap?.icon?.takeIf { it.isNotEmpty() }?.let { iconName ->
                            val iv = when (iconName) {
                                "language", "globe" -> Icons.Default.Language
                                else -> null
                            }
                            iv?.let { rememberVectorPainter(it) }
                        } ?: if (isEarthDefaultTap) rememberVectorPainter(Icons.Default.Language) else null
                        val k4SwipeUpRaw = k4KeyGesture?.swipeUp
                        val k4SwipeUpLabel = if (isAsciiMode)
                            (k4SwipeUpRaw?.value?.takeIf { it.isNotEmpty() } ?: "")
                            else (k4SwipeUpRaw?.label?.takeIf { it.isNotEmpty() } ?: k4SwipeUpRaw?.value?.takeIf { it.isNotEmpty() } ?: "")
                        val k4SwipeUpValue = k4SwipeUpRaw?.value?.takeIf { it.isNotEmpty() }
                            ?: k4SwipeUpRaw?.label?.takeIf { it.isNotEmpty() }
                        val k4SwipeUpAction = k4SwipeUpRaw?.action
                        val k4SwipeDownRaw = k4KeyGesture?.swipeDown
                        val k4SwipeDownLabel = k4SwipeDownRaw?.label?.takeIf { it.isNotEmpty() }
                        val k4SwipeDownAction = k4SwipeDownRaw?.action
                        val k4SwipeDownValue = k4SwipeDownRaw?.value
                        val k4SwipeDownDisplay = k4SwipeDownRaw?.display ?: DisplayMode.BOTH
                        val k4SwipeDownBubbleText = if (k4SwipeDownDisplay != DisplayMode.KEY) k4SwipeDownLabel else null
                        val k4LongPressConfig = k4KeyGesture?.longPress
                        val k4LongPressDisplay = k4LongPressConfig?.display ?: "key"
                        val k4LongPressLabels = if (k4LongPressDisplay == "bubble") {
                            k4LongPressConfig?.values?.map { it.label }?.filter { it.isNotEmpty() }
                                ?.ifEmpty { null }
                        } else null
                        val k4LongPressGestureMap = if (k4LongPressDisplay == "bubble") {
                            k4LongPressConfig?.values?.associateBy { it.label }
                        } else null
                        val k4OnClick: () -> Unit = remember(k4TapAction, k4TapValue, onKeyPress, onGestureAction) {
                            {
                                if (k4TapAction != null && k4TapAction != GestureAction.COMMIT) {
                                    onGestureAction?.invoke(k4TapAction, k4TapValue)
                                } else {
                                    onKeyPress(k4TapValue)
                                }
                            }
                        }
                        val k4OnSwipe: ((String) -> Unit)? = if (k4SwipeUpValue != null && k4SwipeUpAction != GestureAction.NONE) {
                            remember(k4SwipeUpValue, onKeyPress) { { onKeyPress(k4SwipeUpValue) } }
                        } else null
                        val k4OnSwipeDown: ((String) -> Unit)? = if (k4SwipeDownAction != null && k4SwipeDownLabel != null) {
                            remember(k4SwipeDownAction, k4SwipeDownValue, k4SwipeDownLabel, onKeyPress, onGestureAction, onCommitText) {
                                val label = k4SwipeDownLabel
                                { _: String ->
                                    if (k4SwipeDownAction == GestureAction.COMMIT) {
                                        (onCommitText ?: onKeyPress)(k4SwipeDownValue?.ifEmpty { label } ?: label)
                                    } else {
                                        onGestureAction.invoke(k4SwipeDownAction, k4SwipeDownValue?.ifEmpty { label } ?: label)
                                    }
                                    Unit
                                }
                            }
                        } else null
                        val k4OnLongPressSelect: ((String) -> Unit)? = remember(k4LongPressGestureMap, onGestureAction, onCommitText, onKeyPress) {
                            { selectedLabel: String ->
                                val gesture = k4LongPressGestureMap?.get(selectedLabel)
                                if (gesture != null && gesture.action != GestureAction.COMMIT) {
                                    onGestureAction.invoke(gesture.action!!, gesture.value.ifEmpty { selectedLabel })
                                } else {
                                    commitLongPressChoice(selectedLabel, onCommitText, onKeyPress)
                                }
                                Unit
                            }
                        }
                        if ((k4TapAction == GestureAction.TOGGLE_ASCII && k4Icon != null || isEarthDefaultTap) && k4LongPressLabels == null) {
                            LanguageKeyButton(
                                icon = k4Icon ?: rememberVectorPainter(Icons.Default.Language),
                                onClick = k4OnClick,
                                backgroundColor = specialKeyBackgroundColor,
                                iconColor = specialKeyTextColor,
                                modifier = Modifier.weight(resolvedLanguageWeight),
                                onPress = { onKeyPressDown?.invoke(k4TapValue) },
                                onRelease = { onKeyRelease?.invoke(k4TapValue) },
                                swipeText = k4SwipeUpLabel.takeIf { it.isNotEmpty() },
                                swipeDownText = k4SwipeDownBubbleText,
                                swipeDownKeyLabel = if (k4SwipeDownDisplay != DisplayMode.BUBBLE) k4SwipeDownLabel else null,
                                onSwipe = k4OnSwipe,
                                onSwipeDown = k4OnSwipeDown,
                                onSwipeStateChange = { state, bounds -> processSwipeState(state, bounds) },
                                shadowEnabled = shadowEnabled,
                                shadowElevation = shadowElevation,
                                shadowShapeRadius = shadowShapeRadius,
                            )
                        } else {
                            LanguageKeyButton(
                                layoutMode = KeysConfigHelper.getButtonLayout(isAsciiMode),
                                text = k4TapLabel,
                                onClick = k4OnClick,
                                backgroundColor = specialKeyBackgroundColor,
                                textColor = specialKeyTextColor,
                                modifier = Modifier.weight(resolvedLanguageWeight),
                                icon = k4Icon,
                                swipeText = k4SwipeUpLabel.takeIf { it.isNotEmpty() },
                                swipeDownText = k4SwipeDownBubbleText,
                                swipeDownKeyLabel = if ((k4SwipeDownDisplay == DisplayMode.KEY || k4SwipeDownDisplay == DisplayMode.BOTH)) k4SwipeDownLabel else null,
                                onSwipe = k4OnSwipe,
                                onSwipeDown = k4OnSwipeDown,
                                onSwipeStateChange = { state, bounds ->
                                    processSwipeState(state, bounds)
                                },
                                onPress = { onKeyPressDown?.invoke(k4TapValue) },
                                onRelease = { onKeyRelease?.invoke(k4TapValue) },
                                onLongPressSelect = k4OnLongPressSelect,
                                longPressItems = k4LongPressLabels,
                                shadowEnabled = shadowEnabled,
                                shadowElevation = shadowElevation,
                                shadowShapeRadius = shadowShapeRadius,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(customKeyStyle.rowHeightWeight(com.kingzcheung.xime.settings.KeyCustomStyleConfig.ROW_BOTTOM, 1f)),
                    ) {
                        val effectiveEnterKeyWeight = if (zhuyinStraight) 1.35f else enterKeyWeight
                        val modeInputPrefs = LocalKeyboardInputPreferences.current
                        val modeInputActions = LocalKeyboardInputActions.current
                        val onModeCtrlShortcut: (Char) -> Unit = { targetChar ->
                            val keyId = when (targetChar) {
                                com.kingzcheung.xime.keyboard.CtrlShortcuts.SPACE -> "space"
                                com.kingzcheung.xime.keyboard.CtrlShortcuts.ENTER -> "enter"
                                com.kingzcheung.xime.keyboard.CtrlShortcuts.BACKSPACE -> "delete"
                                else -> targetChar.lowercaseChar().toString()
                            }
                            val binding = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveBinding(
                                keyId, modeInputPrefs.ctrlBindings, modeInputPrefs.t9CtrlShortcuts
                            )
                            when {
                                binding == com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE -> Unit
                                binding == com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_TOGGLE_ASCII ->
                                    onGestureAction(GestureAction.TOGGLE_ASCII, "")
                                binding.startsWith("ctrl:") ->
                                    onGestureAction(GestureAction.COMMAND, binding)
                                else -> modeInputActions.onLetterSwipeAction?.invoke(binding)
                            }
                        }
                        if (zhuyinStraight) {
                            ZhuyinStraightBottomKeys(
                                isVoiceMode = isVoiceMode,
                                isVoiceSticky = isVoiceSticky,
                                schemaName = schemaName,
                                isSttEnabled = isSttEnabled,
                                keyBackgroundColor = keyBackgroundColor,
                                keyTextColor = keyTextColor,
                                specialKeyBackgroundColor = specialKeyBackgroundColor,
                                specialKeyTextColor = specialKeyTextColor,
                                shadowEnabled = shadowEnabled,
                                shadowElevation = shadowElevation,
                                shadowShapeRadius = shadowShapeRadius,
                                swipeUpHintsEnabled = swipeUpHintsEnabled,
                                shiftSlideTargets = shiftSlideTargets,
                                onModeCtrlShortcut = onModeCtrlShortcut,
                                onKeyPress = onKeyPress,
                                onCommitText = onCommitText,
                                onKeyPressDown = onKeyPressDown,
                                onKeyRelease = onKeyRelease,
                                onVoiceModeChange = onVoiceModeChange,
                                onSwipeStateChange = { state, bounds -> processSwipeState(state, bounds) },
                                earthLanguageKey = { EarthLanguageKey(weightOverride = 1.0f, forceVisible = true) },
                                commaKey = {
                                    PunctuationKey(
                                        SpacePunctuationKey("，", "。"),
                                        com.kingzcheung.xime.settings.QwertySwipeSymbols.COMMA_KEY,
                                        "qwerty-punctuation-key",
                                        commaLongPress,
                                        weightOverride = 1.0f,
                                    )
                                },
                                deleteKey = deleteKey,
                            )
                        } else {
                        if (isVoiceMode && !isVoiceSticky) {
                            if (modeSlots.isNotEmpty()) DummyKeyButton(
                                backgroundColor = specialKeyBackgroundColor.copy(alpha = 0.5f),
                                modifier = Modifier.weight((symbolKeyWeight + numberKeyWeight).coerceAtLeast(0.5f))
                            )
                            if (languageOnLeft) EarthLanguageKey()
                            if (commaOnLeft) DummyKeyButton(
                                backgroundColor = specialKeyBackgroundColor.copy(alpha = 0.5f),
                                modifier = Modifier.weight(commaKeyWeight.coerceAtLeast(0.1f))
                            )
                        } else {
                            val mergedCtrlOnNumber = symbolHidden && !numberHidden
                            for (slot in modeSlots) {
                                KeyboardModeKey(
                                    slot = slot, onKeyPress = onKeyPress,
                                    backgroundColor = specialKeyBackgroundColor,
                                    textColor = specialKeyTextColor,
                                    modifier = Modifier.weight(if (slot == 2) numberKeyWeight else symbolKeyWeight),
                                    onKeyPressDown = onKeyPressDown,
                                    shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
                                    shadowShapeRadius = shadowShapeRadius,
                                    ctrlTargets = shiftSlideTargets,
                                    onCtrlShortcut = onModeCtrlShortcut,
                                    allowMergedCtrlDrag = mergedCtrlOnNumber,
                                )
                            }
                            if (languageOnLeft) EarthLanguageKey()

                            if (leftPunctuation != null) PunctuationKey(leftPunctuation, com.kingzcheung.xime.settings.QwertySwipeSymbols.COMMA_KEY, "qwerty-punctuation-key", commaLongPress)
                            else if (commaOnLeft) {
                            // 逗号 — 从配置读取 "'"
                            val k2KeyGesture = KeysConfigHelper.getKeyGesture("'", isAsciiMode)
                            val k2TapAction = k2KeyGesture?.tap?.action
                            val k2TapValue = k2KeyGesture?.tap?.value?.takeIf { it.isNotEmpty() }
                                ?: k2KeyGesture?.tap?.label?.takeIf { it.isNotEmpty() }
                                ?: if (isAsciiMode) "," else "，"
                            val k2TapLabel = k2KeyGesture?.tap?.label?.takeIf { it.isNotEmpty() } ?: k2TapValue
                            val k2SwipeUpRaw = k2KeyGesture?.swipeUp
                            val k2SwipeUpLabel = if (isAsciiMode)
                                (k2SwipeUpRaw?.value?.takeIf { it.isNotEmpty() } ?: "")
                                else (k2SwipeUpRaw?.label?.takeIf { it.isNotEmpty() } ?: k2SwipeUpRaw?.value?.takeIf { it.isNotEmpty() } ?: "")
                            val k2SwipeUpValue = k2SwipeUpRaw?.value?.takeIf { it.isNotEmpty() }
                                ?: k2SwipeUpRaw?.label?.takeIf { it.isNotEmpty() }
                            val k2SwipeUpDisplay = k2SwipeUpRaw?.display ?: DisplayMode.BOTH
                            val k2SwipeUpCommitValue = k2SwipeUpValue
                            val k2SwipeDownRaw = k2KeyGesture?.swipeDown
                            val k2SwipeDownLabel = k2SwipeDownRaw?.label?.takeIf { it.isNotEmpty() }
                            val k2SwipeDownAction = k2SwipeDownRaw?.action
                            val k2SwipeDownValue = k2SwipeDownRaw?.value
                            val k2SwipeDownDisplay = k2SwipeDownRaw?.display ?: DisplayMode.BOTH
                            val k2SwipeDownBubbleText = if (k2SwipeDownDisplay != DisplayMode.KEY) k2SwipeDownLabel else null
                            val k2LongPressConfig = k2KeyGesture?.longPress
                            val k2LongPressDisplay = k2LongPressConfig?.display ?: "key"
                            val k2LongPressLabels = if (k2LongPressDisplay == "bubble") {
                                k2LongPressConfig?.values?.map { it.label }?.filter { it.isNotEmpty() }
                                    ?.ifEmpty { null }
                            } else null
                            val k2LongPressGestureMap = if (k2LongPressDisplay == "bubble") {
                                k2LongPressConfig?.values?.associateBy { it.label }
                            } else null
                            val k2OnClick: () -> Unit = remember(k2TapAction, k2TapValue, onKeyPress, onGestureAction) {
                                {
                                    if (k2TapAction != null && k2TapAction != GestureAction.COMMIT) {
                                        onGestureAction?.invoke(k2TapAction, k2TapValue)
                                    } else {
                                        onKeyPress(k2TapValue)
                                    }
                                }
                            }
                            val k2OnSwipeDown: ((String) -> Unit)? = if (k2SwipeDownAction != null && k2SwipeDownLabel != null) {
                                remember(k2SwipeDownAction, k2SwipeDownValue, k2SwipeDownLabel, onKeyPress, onGestureAction, onCommitText) {
                                    val label = k2SwipeDownLabel
                                    { _: String ->
                                        if (k2SwipeDownAction == GestureAction.COMMIT) {
                                            (onCommitText ?: onKeyPress)(k2SwipeDownValue?.ifEmpty { label } ?: label)
                                        } else {
                                            onGestureAction?.invoke(k2SwipeDownAction, k2SwipeDownValue?.ifEmpty { label } ?: label)
                                        }
                                        Unit
                                    }
                                }
                            } else null
                            val k2OnLongPressSelect: ((String) -> Unit)? = remember(k2LongPressGestureMap, onGestureAction, onCommitText, onKeyPress) {
                                { selectedLabel: String ->
                                    val gesture = k2LongPressGestureMap?.get(selectedLabel)
                                    if (gesture != null && gesture.action != GestureAction.COMMIT) {
                                        onGestureAction?.invoke(gesture.action!!, gesture.value.ifEmpty { selectedLabel })
                                    } else {
                                        // 气泡里写的就是要上屏的写法（如全角时选半角 , .），不再随全角/半角转换。
                                        (callbacks.onCommitExactText ?: onCommitText ?: onKeyPress)(selectedLabel)
                                    }
                                    Unit
                                }
                            }
                            if (k2TapAction == GestureAction.TOGGLE_ASCII) {
                                LanguageKeyButton(
                                    icon = rememberVectorPainter(Icons.Default.Language),
                                    onClick = k2OnClick,
                                    backgroundColor = specialKeyBackgroundColor,
                                    iconColor = specialKeyTextColor,
                                    modifier = Modifier.weight(commaKeyWeight).testTag("qwerty-punctuation-key"),
                                    onPress = { onKeyPressDown?.invoke(k2TapValue) },
                                    onRelease = { onKeyRelease?.invoke(k2TapValue) },
                                    swipeText = k2SwipeUpLabel,
                                    swipeDownText = k2SwipeDownBubbleText,
                                    swipeDownKeyLabel = if (k2SwipeDownDisplay != DisplayMode.BUBBLE) k2SwipeDownLabel else null,
                                    onSwipe = if (k2SwipeUpCommitValue != null) { { onKeyPress(k2SwipeUpCommitValue) } } else null,
                                    onSwipeDown = k2OnSwipeDown,
                                    onSwipeStateChange = { state, bounds -> processSwipeState(state, bounds) },
                                    shadowEnabled = shadowEnabled,
                                    shadowElevation = shadowElevation,
                                    shadowShapeRadius = shadowShapeRadius,
                                )
                            } else {
                                SwipeableKeyButton(
                                    layoutMode = KeysConfigHelper.getButtonLayout(isAsciiMode),
                                    followSymbolSwipeDirection = true,
                                    text = k2TapLabel,
                                    onClick = k2OnClick,
                                    backgroundColor = keyBackgroundColor,
                                    textColor = keyTextColor,
                                    modifier = Modifier.weight(commaKeyWeight).testTag("qwerty-punctuation-key"),
                                    swipeText = k2SwipeUpLabel,
                                    symbolInputText = symbolInputValue(k2SwipeUpCommitValue, k2SwipeUpRaw?.action),
                                    swipeDownText = k2SwipeDownBubbleText,
                                    swipeDownKeyLabel = if ((k2SwipeDownDisplay == DisplayMode.KEY || k2SwipeDownDisplay == DisplayMode.BOTH)) k2SwipeDownLabel else null,
                                    onSwipe = if (k2SwipeUpCommitValue != null) { { onKeyPress(k2SwipeUpCommitValue) } } else null,
                                    onSwipeDown = k2OnSwipeDown,
                                    onSwipeStateChange = { state, bounds ->
                                        processSwipeState(state, bounds)
                                    },
                                    onPress = { onKeyPressDown?.invoke(k2TapValue) },
                                    onRelease = { onKeyRelease?.invoke(k2TapValue) },
                                    onLongPressSelect = k2OnLongPressSelect,
                                    longPressItems = k2LongPressLabels,
                                    shadowEnabled = shadowEnabled,
                                    shadowElevation = shadowElevation,
                                    shadowShapeRadius = shadowShapeRadius,
                                )
                            }
                            }
                        }

                        // 分体时空格在中线处分成左右两块，两块都是完整的空格键。
                        val leftFixedWeight = bottom.mode * modeSlots.size +
                            (if (!languageHidden && languageOnLeft) bottom.language else 0f) +
                            (if (commaOnLeft) bottom.punctuation else 0f)
                        val spaceParts = if (splitKeyboard) SplitKeyboardGeometry.spaceSplit(bottom, bottomSpaceWeight,
                            leftFixedWeight).toList()
                            else listOf(bottomSpaceWeight)
                        spaceParts.forEachIndexed { part, spaceWeight ->
                            if (part > 0) SplitGapSpacer(3, splitGapDp)
                            SpaceKey(
                                schemaName = if (part == 0) schemaName else "",
                                isAsciiMode = isAsciiMode && part == 0,
                                isSttEnabled = isSttEnabled,
                                isVoiceMode = isVoiceMode,
                                voiceSticky = isVoiceSticky,
                                keyBackgroundColor = keyBackgroundColor,
                                keyTextColor = keyTextColor,
                                shadowEnabled = shadowEnabled,
                                shadowElevation = shadowElevation,
                                shadowShapeRadius = shadowShapeRadius,
                                modifier = Modifier.weight(spaceWeight),
                                onKeyPress = onKeyPress,
                                onKeyPressDown = onKeyPressDown,
                                onKeyRelease = onKeyRelease,
                                onVoiceModeChange = onVoiceModeChange,
                            )
                        }

                        if (rightPunctuation != null) {
                            if (isVoiceMode && !isVoiceSticky) DummyKeyButton(
                                backgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
                                modifier = Modifier.weight(periodKeyWeight.coerceAtLeast(0.1f))
                            ) else PunctuationKey(rightPunctuation, com.kingzcheung.xime.settings.QwertySwipeSymbols.PERIOD_KEY, "qwerty-period-key")
                        }

                        // 中/英切换 + 回车（硬编码 + 配置驱动）
                        if (!languageOnLeft) EarthLanguageKey()
                        }
                        if (isVoiceMode && !isVoiceSticky) {
                            DummyKeyButton(
                                backgroundColor = specialKeyBackgroundColor.copy(alpha = 0.5f),
                                modifier = Modifier.weight(effectiveEnterKeyWeight)
                            )
                        } else {

                            // 回车 — 硬编码。按住 !@# 时另一根手指点回车、或从 !@# 拖到回车上松手：Ctrl+回车，发送（用户 11-03）。
                            // 按住 Shift 点回车、或从 Shift 拖到回车上松手：Shift+回车，换行（用户 11-04）。
                            // 只认手指按着的 Shift：自动大写、单次大写、大写锁定时的回车照常（不把句首回车变成换行）。
                            // 和字母键同一种登记：位置记成状态，每次重组都按当前位置登记到当前这块键盘的目标里，
                            // 不靠某一次布局回调（键盘重建、目标换了一份时回车不会漏登记）；id 每个回车键各一个，别的键盘撤销不到它。
                            val enterTargetId = remember { Any() }
                            var enterBounds by remember { mutableStateOf(Rect.Zero) }
                            val shiftEnter: () -> Unit = {
                                onGestureAction(GestureAction.COMMAND, com.kingzcheung.xime.keyboard.CtrlShortcuts.SHIFT_ENTER_COMMAND)
                            }
                            val enterCtrlBinding = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveBinding(
                                "enter", LocalKeyboardInputPreferences.current.ctrlBindings
                            )
                            val enterCtrlEnabled = enterCtrlBinding != com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE
                            val enterCtrlLabel = com.kingzcheung.xime.keyboard.CtrlShortcuts.faceLabel(enterCtrlBinding)
                            DisposableEffect(shiftSlideTargets) { onDispose { shiftSlideTargets.remove(enterTargetId) } }
                            androidx.compose.runtime.SideEffect {
                                if (enterBounds != Rect.Zero) {
                                    shiftSlideTargets.putEnter(enterTargetId, enterBounds, ctrlEnabled = enterCtrlEnabled, shiftEnter = shiftEnter)
                                }
                            }
                            // 仅在持续按住 Shift（>= 180ms）时才将回车图标切为换行提示，避免普通点按 Shift 时发送图标闪一下回车。
                            val isShiftHeld = shiftMode == ShiftMode.HELD
                            var shiftEnterHint by remember { mutableStateOf(false) }
                            LaunchedEffect(isShiftHeld) {
                                if (isShiftHeld) {
                                    kotlinx.coroutines.delay(180L)
                                    shiftEnterHint = true
                                } else {
                                    shiftEnterHint = false
                                }
                            }
                            ActionKeyButton(
                                text = heldEnterText(enterKeyText, shiftSlideTargets.ctrlFaces && enterCtrlEnabled, shiftEnterHint, enterCtrlLabel),
                                onClick = {
                                    if (!(enterCtrlEnabled && shiftSlideTargets.ctrlEnter())) {
                                        if (viewModel.shiftMode.value == ShiftMode.HELD) {
                                            // 算用过 Shift：松开 Shift 不再当点按切大小写。
                                            viewModel.onCharacterTyped()
                                            shiftEnter()
                                        } else onKeyPress("enter")
                                    }
                                },
                                backgroundColor = specialKeyBackgroundColor,
                                textColor = specialKeyTextColor,
                                modifier = Modifier.weight(effectiveEnterKeyWeight).testTag("qwerty-enter-key")
                                    .onGloballyPositioned { enterBounds = dragSpace.bounds(it) },
                                onPress = { onKeyPressDown?.invoke("enter") },
                                onRelease = { onKeyRelease?.invoke("enter") },
                                shadowEnabled = shadowEnabled,
                                shadowElevation = shadowElevation,
                                shadowShapeRadius = shadowShapeRadius,
                                // 「回车发送」时长按换行（#169）；按着 !@# 时照旧 Ctrl+回车。
                                onLongClick = enterLongPressNewline(enterKeyText) { if (!(enterCtrlEnabled && shiftSlideTargets.ctrlEnter())) shiftEnter() },
                            )
                        }
                    }
                }

            }

        ShiftSlideLine(shiftSlideTargets, { shiftSlideTargets.keyboardBounds.topLeft },
            KeyboardThemes.getAccentColor(uiState.themeId, uiState.isDarkTheme), Modifier.matchParentSize())

        // 语音模式中央麦克风图标
        if (isVoiceMode && !isVoiceSticky) {
            Box(
                modifier = Modifier.matchParentSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = "语音输入",
                    tint = keyTextColor.copy(alpha = 0.6f),
                    modifier = Modifier.size(64.dp)
                )
            }
        }
    }

    }
    }
    }
    }
}

@Composable
private fun KeyboardThirdLetterRow(
    modifier: Modifier,
    shiftKeyShown: Boolean,
    honeycomb: Boolean,
    letterSideKeyWeight: Float,
    customKeyStyle: com.kingzcheung.xime.settings.KeyCustomStyleConfig,
    ingOnShift: androidx.compose.runtime.State<Boolean>?,
    auxOnShift: androidx.compose.runtime.State<Boolean>?,
    viewModel: KeyboardViewModel,
    shiftMode: com.kingzcheung.xime.viewmodel.ShiftMode,
    uiState: KeyboardUiState,
    candidateState: androidx.compose.runtime.State<com.kingzcheung.xime.service.CandidateState>?,
    shiftComposingSplit: (() -> Boolean)?,
    shiftSplit: Boolean,
    renderRows: List<List<String>>,
    renderSpans: List<List<Float>>?,
    fourteenKey: Boolean,
    splitAt2: Int,
    splitGapDp: Dp,
    splitRightG: Boolean = false,
    frameSideKeyWeight: Float,
    letterDeleteKeyWeight: Float,
    letterBottomWeight: Float,
    isAsciiMode: Boolean,
    isShifted: Boolean,
    swipeUpHintsEnabled: Boolean,
    swipeDownHintsEnabled: Boolean,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    specialKeyBackgroundColor: Color,
    specialKeyTextColor: Color,
    keyboardBackgroundColor: Color,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    shadowShapeRadius: Dp,
    onKeyPress: (String) -> Unit,
    onCommitText: ((String) -> Unit)?,
    onGestureAction: ((GestureAction, String) -> Unit)?,
    onKeyPressDown: ((String) -> Unit)?,
    onKeyRelease: ((String) -> Unit)?,
    onSwipeStateChange: (SwipeState, Rect) -> Unit,
    deleteKey: @Composable (Modifier) -> Unit,
) {
    val bottomKeysRaw = renderRows.getOrElse(2) { listOf("z", "x", "c", "v", "b", "n", "m") }
    val bottomLayout = LocalCustomLayout.current
    val bottomEvenMerged = LocalEvenMergedKeys.current
    val bottomWeighted = bottomLayout != null || fourteenKey
    val mirrorBottom = SplitKeyboardGeometry.bottomRowWithRightV(bottomKeysRaw, splitAt2, splitRightG && !bottomWeighted)
    val isSymmetricV = mirrorBottom.mirrorIndex >= 0
    val bottomKeys = mirrorBottom.keys
    val rawShiftW = if (isSymmetricV) SplitKeyboardGeometry.SYMMETRIC_SIDE_KEY_WEIGHT else letterSideKeyWeight
    val rawDeleteW = if (isSymmetricV) SplitKeyboardGeometry.SYMMETRIC_SIDE_KEY_WEIGHT else letterDeleteKeyWeight
    val effectiveShiftW = (rawShiftW * customKeyStyle.widthScaleFor("shift"))
        .let { if (isSymmetricV) it.coerceIn(0f, 2.5f) else it }.coerceAtLeast(0.001f)
    val effectiveDeleteW = (rawDeleteW * customKeyStyle.widthScaleFor("delete"))
        .let { if (isSymmetricV) it.coerceIn(0.5f, 2.5f) else it }.coerceAtLeast(0.001f)
    val leftShiftW = if (shiftKeyShown) effectiveShiftW else 0f
    val letterGeometry = LocalLetterGeometry.current
    Row(modifier = modifier) {
        if (shiftKeyShown) CompositionLocalProvider(LocalHoneycombEdge provides if (honeycomb) HoneycombEdge.START else null) {
            val shiftSlot = Modifier.weight(effectiveShiftW)
            SemicolonShiftKey(
                ingActive = ingOnShift,
                auxActive = auxOnShift,
                onKeyPress = onKeyPress,
                onKeyPressDown = onKeyPressDown,
                backgroundColor = specialKeyBackgroundColor,
                textColor = specialKeyTextColor,
                modifier = shiftSlot,
                shadowEnabled = shadowEnabled,
                shadowElevation = shadowElevation,
                shadowShapeRadius = shadowShapeRadius,
            ) {
                ShiftCapsKeyButton(
                    viewModel = viewModel,
                    shiftMode = shiftMode,
                    onKeyPress = onKeyPress,
                    onKeyPressDown = onKeyPressDown,
                    backgroundColor = specialKeyBackgroundColor,
                    iconColor = specialKeyTextColor,
                    accentColor = KeyboardThemes.getAccentColor(uiState.themeId, uiState.isDarkTheme),
                    panelColor = keyboardBackgroundColor,
                    modifier = shiftSlot.fillMaxHeight(),
                    shadowEnabled = shadowEnabled,
                    shadowElevation = shadowElevation,
                    shadowShapeRadius = shadowShapeRadius,
                    composingSplit = shiftComposingSplit,
                    composingSplitLabel = if (shiftSplit) "分词" else SYLLABLE_SEPARATOR,
                    splitRedundant = if (shiftSplit && candidateState != null) {
                        { candidateState.value.inputText.endsWith(SYLLABLE_SEPARATOR) }
                    } else null,
                )
            }
        }

        fun bottomWeight(key: String): Float =
            if (!bottomWeighted) 1f
            else bottomLayout?.widths?.get(key) ?: letterKeySpan(key, true, bottomEvenMerged)
        val fourteenMExtra = if (fourteenKey && splitAt2 < 0 && bottomKeys.lastOrNull()?.length == 1)
            fourteenMBorrowedWeight(frameSideKeyWeight, letterDeleteKeyWeight) else 0f
        val bottomSegments = if (splitAt2 < 0) listOf(bottomKeys)
            else listOf(bottomKeys.take(splitAt2), bottomKeys.drop(splitAt2))
        bottomSegments.forEachIndexed { segment, segmentKeys ->
            if (segment > 0) SplitGapSpacer(2, splitGapDp)
            val segmentWeight = when {
                isSymmetricV && segment == 0 -> (SplitKeyboardGeometry.MIDLINE_UNITS - leftShiftW).coerceAtLeast(0.5f)
                isSymmetricV -> (SplitKeyboardGeometry.MIDLINE_UNITS - effectiveDeleteW).coerceAtLeast(0.5f)
                splitAt2 < 0 -> (letterBottomWeight + fourteenMExtra).coerceAtLeast(0.001f)
                else -> segmentKeys.sumOf { bottomWeight(it).toDouble() }.toFloat().coerceAtLeast(0.001f)
            }
            Row(
                modifier = Modifier
                    .weight(segmentWeight)
                    .fillMaxHeight(),
            ) {
                segmentKeys.forEachIndexed { localIdx, key ->
                    val globalIdx = if (segment == 0) localIdx else splitAt2 + localIdx
                    val isMirrorV = globalIdx == mirrorBottom.mirrorIndex
                    val keyUpHints = customKeyStyle.resolveUpCornerVisible(key, swipeUpHintsEnabled)
                    val keyDownHints = customKeyStyle.resolveDownCornerVisible(key, swipeDownHintsEnabled)
                    val (boundUpLabel, boundDownLabel) = letterSwipeCornerLabels(key)
                    val rawSwipeUpLabel = boundUpLabel ?: KeysConfigHelper.getSwipeUpLabel(key, isAsciiMode)
                    val swipeUpText = if (keyUpHints) rawSwipeUpLabel else null
                    val swipeUpAction = KeysConfigHelper.getSwipeUpAction(key, isAsciiMode)
                    val swipeUpDisplay = if (boundUpLabel != null) DisplayMode.BOTH else KeysConfigHelper.getSwipeUpDisplay(key, isAsciiMode)
                    val swipeUpKeyLabel = if (swipeUpDisplay != DisplayMode.BUBBLE && keyUpHints) swipeUpText else ""
                    val swipeUpCommitValue = KeysConfigHelper.getSwipeUpCommitValue(key, isAsciiMode)
                    val swipeDownRaw = KeysConfigHelper.getKeyGesture(key, isAsciiMode)?.swipeDown
                    val swipeDownLabel = swipeDownRaw?.label?.takeIf { it.isNotEmpty() }
                    val swipeDownAction = swipeDownRaw?.action
                    val swipeDownValue = swipeDownRaw?.value
                    val swipeDownDisplay = swipeDownRaw?.display ?: DisplayMode.BOTH
                    val swipeDownBubbleText = if (swipeDownDisplay != DisplayMode.KEY && keyDownHints) swipeDownLabel else null
                    val inputActions = LocalKeyboardInputActions.current
                    val inputPrefs = LocalKeyboardInputPreferences.current
                    val longPressMenu = resolveLetterKeyLongPressMenu(
                        key = key,
                        isAsciiMode = isAsciiMode,
                        isShifted = isShifted,
                        letterLongPressMenuEnabled = inputPrefs.letterLongPressMenu,
                        letterBindings = if (inputActions.englishLetters) inputPrefs.englishLetterSwipes else inputPrefs.chineseSwipesFor(customKeyStyle.geometryScope),
                        onLetterSwipeAction = inputActions.onLetterSwipeAction,
                        swipeUpLabel = swipeUpText ?: rawSwipeUpLabel,
                        swipeUpAction = swipeUpAction,
                        swipeUpCommitValue = swipeUpCommitValue,
                        swipeDownLabel = swipeDownLabel,
                        swipeDownAction = swipeDownAction,
                        swipeDownValue = swipeDownValue,
                        onCommitText = onCommitText,
                        onKeyPress = onKeyPress,
                        onGestureAction = onGestureAction,
                        letterLongPressDefault = inputPrefs.letterLongPressDefault,
                        hideVowelAccents = inputPrefs.letterLongPressHideVowelAccents,
                        reverseSymbolSwipe = inputPrefs.reverseSymbolSwipe,
                    )
                    val longPressLabels = longPressMenu?.items

                    val rawCommitValue = KeysConfigHelper.getKeyCommitValue(key, isAsciiMode)
                    val activeMergedGroups = if (LocalFourteenKeyLayout.current) com.kingzcheung.xime.rime.MergedLetterInput.groups
                        else LocalCustomLayout.current?.mergedGroups.orEmpty()
                    val commitValue = com.kingzcheung.xime.rime.MergedLetterInput.tapValue(
                        key, rawCommitValue, !isAsciiMode && activeMergedGroups.isNotEmpty(), isShifted, activeMergedGroups
                    )
                    val displayText = KeysConfigHelper.getKeyDisplayLabel(
                        key, isAsciiMode, isShifted || inputPrefs.uppercaseKeyLabels
                    ).let { semicolonKeyLabel(key, isAsciiMode, it) }

                    val onClick = remember(key, commitValue, onKeyPress) { { onKeyPress(commitValue) } }
                    val onPress: (() -> Unit)? = remember(key, onKeyPressDown) { { onKeyPressDown?.invoke(key); Unit } }
                    val onRelease: (() -> Unit)? = remember(key, onKeyRelease) { { onKeyRelease?.invoke(key); Unit } }
                    val disableHiddenUpCorner = inputPrefs.hideCornerDisablesSwipe && !keyUpHints
                    val disableHiddenDownCorner = inputPrefs.hideCornerDisablesSwipe && !keyDownHints
                    val onSwipeDown = if (!disableHiddenDownCorner && swipeDownAction != null && swipeDownAction != GestureAction.NONE && swipeDownLabel != null) {
                        remember(key, onKeyPress, onGestureAction, onCommitText, swipeDownAction, swipeDownValue, swipeDownLabel) {
                            val label = swipeDownLabel
                            { _: String ->
                                if (swipeDownAction == GestureAction.COMMIT) {
                                    (onCommitText ?: onKeyPress)(swipeDownValue?.ifEmpty { label } ?: label)
                                } else {
                                    onGestureAction?.invoke(swipeDownAction, swipeDownValue?.ifEmpty { label } ?: label)
                                }
                                Unit
                            }
                        }
                    } else null
                    val onLongPressSelect = longPressMenu?.onSelect

                    // 补上的 V 不登记字母位置：滑行与邻键纠错仍只认左半那个 V。
                    CompositionLocalProvider(LocalLetterGeometry provides if (isMirrorV) null else letterGeometry) {
                    SwipeableKeyButton(
                        layoutMode = KeysConfigHelper.getButtonLayout(isAsciiMode),
                        followSymbolSwipeDirection = true,
                        text = displayText,
                        letterGroup = if (isShifted) key.uppercase() else key,
                        onLetterSelection = onKeyPress,
                        onClick = onClick,
                        backgroundColor = keyBackgroundColor,
                        textColor = keyTextColor,
                        modifier = Modifier.weight(((if (bottomWeighted) (renderSpans?.getOrNull(2)?.getOrNull(bottomKeysRaw.indexOf(key))
                            ?: bottomWeight(key)) +
                            (if (globalIdx == bottomKeys.lastIndex) fourteenMExtra else 0f) else 1f) * customKeyStyle.widthScaleFor(key.lowercase())).coerceAtLeast(0.001f))
                            .testTag(if (isMirrorV) "qwerty-key-right:$key" else "qwerty-key:$key"),
                        swipeText = swipeUpText,
                        symbolInputText = if (disableHiddenUpCorner) null else symbolInputValue(swipeUpCommitValue, swipeUpAction)
                            .takeUnless { longPressLabels != null && KeysConfigHelper.longPressLetters(isAsciiMode).isNotEmpty() },
                        symbolInputDownText = if (disableHiddenDownCorner) null else symbolInputValue(swipeDownLabel, swipeDownAction),
                        allowUpBinding = !disableHiddenUpCorner,
                        allowDownBinding = !disableHiddenDownCorner,
                        swipeDownText = swipeDownBubbleText,
                        swipeUpKeyLabel = swipeUpKeyLabel,
                        swipeDownKeyLabel = boundDownLabel?.takeIf { keyDownHints }
                            ?: if ((swipeDownDisplay == DisplayMode.KEY || swipeDownDisplay == DisplayMode.BOTH) && keyDownHints) swipeDownLabel else null,
                        onSwipe = if (!disableHiddenUpCorner && swipeUpCommitValue != null && swipeUpAction != GestureAction.NONE) {
                            {
                                if (swipeUpAction == null || swipeUpAction == GestureAction.COMMIT) {
                                    (onCommitText ?: onKeyPress)(swipeUpCommitValue)
                                } else {
                                    onGestureAction?.invoke(swipeUpAction, swipeUpCommitValue)
                                }
                                Unit
                            }
                        } else null,
                        onSwipeDown = onSwipeDown,
                        onSwipeStateChange = onSwipeStateChange,
                        onPress = onPress,
                        onRelease = onRelease,
                        onLongPressSelect = onLongPressSelect,
                        longPressItems = longPressLabels,
                        longPressDefaultIndex = longPressMenu?.defaultIndex ?: -1,
                        shadowEnabled = shadowEnabled,
                        shadowElevation = shadowElevation,
                        shadowShapeRadius = shadowShapeRadius,
                    )
                    }
                }
            }
        }

        CompositionLocalProvider(LocalHoneycombEdge provides if (honeycomb) HoneycombEdge.END else null) {
            val deleteWeight = if (isSymmetricV) effectiveDeleteW
                else ((letterDeleteKeyWeight - fourteenMExtra) * customKeyStyle.widthScaleFor("delete")).coerceAtLeast(0.001f)
            deleteKey(Modifier.weight(deleteWeight))
        }
    }
}

@Composable
private fun RowScope.ZhuyinStraightBottomKeys(
    isVoiceMode: Boolean,
    isVoiceSticky: Boolean,
    schemaName: String,
    isSttEnabled: Boolean,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    specialKeyBackgroundColor: Color,
    specialKeyTextColor: Color,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    shadowShapeRadius: Dp,
    swipeUpHintsEnabled: Boolean,
    shiftSlideTargets: ShiftSlideTargets,
    onModeCtrlShortcut: (Char) -> Unit,
    onKeyPress: (String) -> Unit,
    onCommitText: ((String) -> Unit)?,
    onKeyPressDown: ((String) -> Unit)?,
    onKeyRelease: ((String) -> Unit)?,
    onVoiceModeChange: ((Boolean) -> Unit)?,
    onSwipeStateChange: (SwipeState, Rect) -> Unit,
    earthLanguageKey: @Composable () -> Unit,
    commaKey: @Composable () -> Unit,
    deleteKey: @Composable (Modifier) -> Unit,
) {
    // 10 列直列注音专属 7 键底排（总权重 10.0）：?123 | ，/。 | 语言 | 空格 | ㄦ | 退格 | 回车。
    // 独立成函数避免抬高主 KeyboardLayout lambda 的寄存器数。
    if (isVoiceMode && !isVoiceSticky) {
        DummyKeyButton(
            backgroundColor = specialKeyBackgroundColor.copy(alpha = 0.5f),
            modifier = Modifier.weight(1.35f)
        )
        DummyKeyButton(
            backgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
            modifier = Modifier.weight(1.0f)
        )
        earthLanguageKey()
    } else {
        KeyboardModeKey(
            slot = 1, onKeyPress = onKeyPress,
            backgroundColor = specialKeyBackgroundColor,
            textColor = specialKeyTextColor,
            modifier = Modifier.weight(1.35f),
            onKeyPressDown = onKeyPressDown,
            shadowEnabled = shadowEnabled, shadowElevation = shadowElevation,
            shadowShapeRadius = shadowShapeRadius,
            ctrlTargets = shiftSlideTargets,
            onCtrlShortcut = onModeCtrlShortcut,
            allowMergedCtrlDrag = false,
        )
        commaKey()
        earthLanguageKey()
    }
    SpaceKey(
        schemaName = schemaName,
        isAsciiMode = false,
        isSttEnabled = isSttEnabled,
        isVoiceMode = isVoiceMode,
        voiceSticky = isVoiceSticky,
        keyBackgroundColor = keyBackgroundColor,
        keyTextColor = keyTextColor,
        shadowEnabled = shadowEnabled,
        shadowElevation = shadowElevation,
        shadowShapeRadius = shadowShapeRadius,
        modifier = Modifier.weight(3.15f),
        onKeyPress = onKeyPress,
        onKeyPressDown = onKeyPressDown,
        onKeyRelease = onKeyRelease,
        onVoiceModeChange = onVoiceModeChange,
    )
    if (isVoiceMode && !isVoiceSticky) {
        DummyKeyButton(
            backgroundColor = keyBackgroundColor.copy(alpha = 0.5f),
            modifier = Modifier.weight(1.0f)
        )
        DummyKeyButton(
            backgroundColor = specialKeyBackgroundColor.copy(alpha = 0.5f),
            modifier = Modifier.weight(1.15f)
        )
    } else {
        val erGesture = KeysConfigHelper.getKeyGesture("ㄦ", false)
        val erUpRaw = erGesture?.swipeUp?.takeUnless { it.action == GestureAction.NONE }
            ?.let { it.value.ifEmpty { it.label } }?.takeIf { it.isNotEmpty() }
        val erDownRaw = erGesture?.swipeDown?.takeUnless { it.action == GestureAction.NONE }
            ?.let { it.value.ifEmpty { it.label } }?.takeIf { it.isNotEmpty() }
        val inputPrefs = LocalKeyboardInputPreferences.current
        val erCustomStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
        val erUpHints = erCustomStyle.resolveUpCornerVisible("ㄦ", swipeUpHintsEnabled)
        val erDownHints = erCustomStyle.resolveDownCornerVisible("ㄦ", inputPrefs.swipeDownHints)
        val disableUp = inputPrefs.hideCornerDisablesSwipe && !erUpHints
        val disableDown = inputPrefs.hideCornerDisablesSwipe && !erDownHints
        SwipeableKeyButton(
            layoutMode = KeysConfigHelper.getButtonLayout(false),
            followSymbolSwipeDirection = true,
            text = "ㄦ",
            styleKeyIdOverride = "ㄦ",
            onClick = { onKeyPress("ㄦ") },
            backgroundColor = keyBackgroundColor,
            textColor = keyTextColor,
            modifier = Modifier.weight(1.0f).testTag("zhuyin-er-key"),
            swipeText = erUpRaw?.takeIf { erUpHints },
            swipeUpKeyLabel = erUpRaw?.takeIf { erUpHints } ?: "",
            symbolInputText = if (disableUp) null else erUpRaw,
            onSwipe = if (!disableUp && erUpRaw != null) { { (onCommitText ?: onKeyPress)(erUpRaw) } } else null,
            swipeDownText = erDownRaw?.takeIf { erDownHints },
            swipeDownKeyLabel = erDownRaw?.takeIf { erDownHints },
            symbolInputDownText = if (disableDown) null else erDownRaw,
            onSwipeDown = if (!disableDown && erDownRaw != null) { { _: String -> (onCommitText ?: onKeyPress)(erDownRaw) } } else null,
            onSwipeStateChange = onSwipeStateChange,
            onPress = { onKeyPressDown?.invoke("ㄦ") },
            onRelease = { onKeyRelease?.invoke("ㄦ") },
            shadowEnabled = shadowEnabled,
            shadowElevation = shadowElevation,
            shadowShapeRadius = shadowShapeRadius,
        )
        deleteKey(Modifier.weight(1.15f))
    }
}

@Composable
private fun DummyKeyboardRow(
    keys: List<String>,
    weightedLetters: Boolean,
    /** 每个键的份数（14 键拆开时，见 [splitPairSpans]）；null 按 [letterKeySpan]。 */
    keySpans: List<Float>? = null,
    keyBackgroundColor: Color,
    keyboardBackgroundColor: Color = Color.Transparent,
    modifier: Modifier = Modifier,
    splitAt: Int = -1,
    splitGap: Dp = 0.dp,
    splitRow: Int = 0,
    /** 分体中排右半补 G（同 [KeyboardRowWithConfig]）；对称模式下两半各占 5 格，中缝与第一排一致。 */
    splitRightG: Boolean = false,
    endInset: Dp = 0.dp,
    splitLeftFillRow: Boolean = false,
    splitRightFillRow: Boolean = false,
) {
    val customLayout = LocalCustomLayout.current
    val evenMerged = LocalEvenMergedKeys.current
    fun spanOf(key: String): Float =
        customLayout?.widths?.get(key) ?: letterKeySpan(key, weightedLetters, evenMerged)
    if (!splitRightG) {
        Row(
            modifier = modifier
                .fillMaxWidth(),
        ) {
            keys.forEachIndexed { index, key ->
                if (index == splitAt) SplitGapSpacer(splitRow, splitGap)
                DummyKeyButton(
                    backgroundColor = keyBackgroundColor,
                    modifier = Modifier.weight(keySpans?.getOrNull(index) ?: spanOf(key))
                )
            }
            if (splitAt == keys.size) SplitGapSpacer(splitRow, splitGap)
        }
        return
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gap = if (splitAt in 0..keys.size) splitGap.coerceAtMost(maxWidth) else 0.dp
        val unitWidth = (maxWidth - endInset - gap) / keys.size.coerceAtLeast(1)
        val homeRow = SplitKeyboardGeometry.homeRowWithRightG(keys, splitAt, !weightedLetters,
            gap.value, endInset.value, unitWidth.value)
        if (homeRow.mirrorIndex >= 0) {
            val metrics = SplitKeyboardGeometry.symmetricHomeRowMetrics(
                maxWidthDp = maxWidth.value,
                gapDp = homeRow.gap,
                leftFill = splitLeftFillRow,
                rightFill = splitRightFillRow,
            )
            Row(Modifier.fillMaxWidth()) {
                Row(Modifier.weight(SplitKeyboardGeometry.MIDLINE_UNITS).fillMaxHeight()) {
                    for (index in 0 until splitAt) {
                        val startPad = if (index == 0) metrics.leftInsetDp else 0f
                        DummyKeyButton(
                            backgroundColor = keyBackgroundColor,
                            modifier = Modifier
                                .weight((metrics.leftKeyUnitDp + startPad).coerceAtLeast(0.5f))
                                .padding(start = startPad.dp),
                        )
                    }
                }
                SplitGapSpacer(splitRow, homeRow.gap.dp)
                Row(Modifier.weight(SplitKeyboardGeometry.MIDLINE_UNITS).fillMaxHeight()) {
                    for (index in splitAt until homeRow.keys.size) {
                        val endPad = if (index == homeRow.keys.lastIndex) metrics.rightInsetDp else 0f
                        DummyKeyButton(
                            backgroundColor = keyBackgroundColor,
                            modifier = Modifier
                                .weight((metrics.rightKeyUnitDp + endPad).coerceAtLeast(0.5f))
                                .padding(end = endPad.dp),
                        )
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(end = homeRow.endInset.dp)) {
                homeRow.keys.forEachIndexed { index, key ->
                    if (index == splitAt) SplitGapSpacer(splitRow, homeRow.gap.dp)
                    DummyKeyButton(
                        backgroundColor = keyBackgroundColor,
                        modifier = Modifier.weight(spanOf(key))
                    )
                }
                if (splitAt == homeRow.keys.size) SplitGapSpacer(splitRow, homeRow.gap.dp)
            }
        }
    }
}

@Composable
private fun DummyBottomRow(
    keys: List<String>,
    weightedLetters: Boolean,
    /** 每个键的份数（14 键拆开时）；null 按 [letterKeySpan]。 */
    keySpans: List<Float>? = null,
    keyBackgroundColor: Color,
    specialKeyBackgroundColor: Color,
    keyboardBackgroundColor: Color = Color.Transparent,
    sideKeyWeight: Float = 1.2f,
    endKeyWeight: Float = sideKeyWeight,
    letterWeight: Float = 7f,
    splitAt: Int = -1,
    splitGap: Dp = 0.dp,
    splitRightG: Boolean = false,
) {
    val customLayout = LocalCustomLayout.current
    val evenMerged = LocalEvenMergedKeys.current
    val mirrorBottom = SplitKeyboardGeometry.bottomRowWithRightV(keys, splitAt, splitRightG && !weightedLetters)
    val isSymmetricV = mirrorBottom.mirrorIndex >= 0
    val rowKeys = mirrorBottom.keys
    val actualSideWeight = if (isSymmetricV && sideKeyWeight > 0f) SplitKeyboardGeometry.SYMMETRIC_SIDE_KEY_WEIGHT else sideKeyWeight
    val actualEndWeight = if (isSymmetricV) SplitKeyboardGeometry.SYMMETRIC_SIDE_KEY_WEIGHT else endKeyWeight
    fun spanOf(key: String): Float =
        customLayout?.widths?.get(key) ?: letterKeySpan(key, weightedLetters, evenMerged)
    Row(
        modifier = Modifier
            .fillMaxWidth(),
    ) {
        // geometry.shift_key 关掉时没有 Shift（份数 0），占位行也不画。
        if (actualSideWeight > 0f) DummyKeyButton(
            backgroundColor = specialKeyBackgroundColor,
            modifier = Modifier.weight(actualSideWeight)
        )
        val segments = if (splitAt < 0) listOf(rowKeys) else listOf(rowKeys.take(splitAt), rowKeys.drop(splitAt))
        segments.forEachIndexed { segment, segmentKeys ->
            if (segment > 0) SplitGapSpacer(2, splitGap)
            val segWeight = when {
                isSymmetricV && segment == 0 -> (SplitKeyboardGeometry.MIDLINE_UNITS - actualSideWeight).coerceAtLeast(0.5f)
                isSymmetricV -> (SplitKeyboardGeometry.MIDLINE_UNITS - actualEndWeight).coerceAtLeast(0.5f)
                splitAt < 0 -> letterWeight
                else -> segmentKeys.sumOf { spanOf(it).toDouble() }.toFloat().coerceAtLeast(0.001f)
            }
            Row(
                modifier = Modifier
                    .weight(segWeight)
                    .fillMaxHeight(),
            ) {
                segmentKeys.forEach { key ->
                    DummyKeyButton(
                        backgroundColor = keyBackgroundColor,
                        modifier = Modifier.weight(if (isSymmetricV) 1f else keySpans?.getOrNull(keys.indexOf(key)) ?: spanOf(key))
                    )
                }
            }
        }
        DummyKeyButton(
            backgroundColor = specialKeyBackgroundColor,
            modifier = Modifier.weight(actualEndWeight)
        )
    }
}

@Composable
private fun DummyKeyButton(
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(com.kingzcheung.xime.ui.theme.keyCapShape(LocalKeyCornerRadius.current))
            .background(frostedKeyColor(backgroundColor, Color.White,
                LocalKeyboardInputPreferences.current.frostedGlass, opacityScale = 0.5f))
    )
}

@Composable
fun KeyboardRowWithConfig(
    keys: List<String>,
    /** 每个键的份数，与 [keys] 一一对应（14 键拆开时，见 [splitPairSpans]）；null 按 [letterKeySpan]。 */
    keySpans: List<Float>? = null,
    onKeyPress: (String) -> Unit,
    config: KeyboardRowConfig,
    isShifted: Boolean,
    isAsciiMode: Boolean = false,
    @SuppressLint("ModifierParameter") modifier: Modifier = Modifier,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    onKeyPressDown: ((String) -> Unit)? = null,
    onKeyRelease: ((String) -> Unit)? = null,
    swipeDownHintsEnabled: Boolean = true,
    swipeUpHintsEnabled: Boolean = true,
    onCommitText: ((String) -> Unit)? = null,
    onGestureAction: ((GestureAction, String) -> Unit)? = null,
    configVersion: Int = 0,
    edgeInset: Dp = 0.dp,
    edgeStartInset: Dp = edgeInset,
    edgeEndInset: Dp = edgeInset,
    /** 第一个键画到行首（标准 26 键第二排左侧延伸 A 键填满留白）。 */
    extendFirstKeyToEdge: Boolean = false,
    /** 最后一个键画到行尾（14 键的 l 与 p 右边对齐，或标准 26 键第二排右侧延伸 L 键填满留白）。 */
    extendLastKeyToEdge: Boolean = false,
    /** 分体：在第 [splitAt] 个键之前插入宽 [splitGap] 的中缝；-1 不分体。 */
    splitAt: Int = -1,
    splitGap: Dp = 0.dp,
    splitRow: Int = 0,
    /** 分体中排右半开头再放一个 G（设置「分体右半边补充 G、V 键」），见 [SplitKeyboardGeometry.homeRowWithRightG]。 */
    splitRightG: Boolean = false,
    splitLeftFillRow: Boolean = false,
    splitRightFillRow: Boolean = false,
    glideTopRow: Boolean = false,
) {
    val customLayout = LocalCustomLayout.current
    // 14 键合并键与自定义布局一样按字母数占位，和 26 键同一网格对齐。
    val weighted = customLayout != null || LocalFourteenKeyLayout.current
    // 「合并键均匀排布」打开时合并键少占、单字母键多占，整行宽度不变（见 [letterKeySpan]）；
    // 自建布局单独调过宽度的键优先按调过的格数。
    val evenMerged = LocalEvenMergedKeys.current
    val customKeyStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val baseSpans = keySpans?.takeIf { it.size == keys.size }
        ?: keys.map { customLayout?.widths?.get(it) ?: letterKeySpan(it, weighted, evenMerged) }
    val spans = if (!customKeyStyle.isActive) baseSpans
        else keys.mapIndexed { idx, k -> baseSpans[idx] * customKeyStyle.widthScaleFor(k.lowercase()) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
    val totalWeight = spans.sum().coerceAtLeast(1f)
    val startInset = edgeStartInset.coerceAtMost(maxWidth / 4)
    val endInset = edgeEndInset.coerceAtMost(maxWidth / 4)
    val gap = if (splitAt in 0..keys.size) splitGap.coerceAtMost(maxWidth) else 0.dp
    val unitWidth = (maxWidth - startInset - endInset - gap) / totalWeight
    // 没打开或不适用时原样返回：键、缝宽、行尾留白都不变。
    val homeRow = SplitKeyboardGeometry.homeRowWithRightG(keys, splitAt, splitRightG && !weighted,
        gap.value, endInset.value, unitWidth.value)
    val rowKeys = homeRow.keys
    val rowGap = homeRow.gap.dp
    val rowEndInset = homeRow.endInset.dp
    val isSymmetricHome = homeRow.mirrorIndex >= 0
    val rowSpans = if (isSymmetricHome) {
        val gSpan = spans.getOrNull(4) ?: 1f
        spans.take(homeRow.mirrorIndex) + gSpan + spans.drop(homeRow.mirrorIndex)
    } else spans
    val symMetrics = if (isSymmetricHome) {
        SplitKeyboardGeometry.symmetricHomeRowMetrics(
            maxWidthDp = maxWidth.value,
            gapDp = homeRow.gap,
            leftFill = splitLeftFillRow,
            rightFill = splitRightFillRow,
            leftSpanSum = rowSpans.take(splitAt).sum().coerceAtLeast(1f),
            rightSpanSum = rowSpans.drop(splitAt).sum().coerceAtLeast(1f),
        )
    } else null
    val letterGeometry = LocalLetterGeometry.current
    @Composable
    fun RowScope.renderHomeKey(index: Int, key: String) {
        val keyUpHints = customKeyStyle.resolveUpCornerVisible(key, swipeUpHintsEnabled)
        val keyDownHints = customKeyStyle.resolveDownCornerVisible(key, swipeDownHintsEnabled)
        // 「按键符号」给这个键设的上下滑动作（如 Z X C V 预设）：角标写动作名，动作由 SwipeableKeyButton 套用。
        val (boundUpLabel, boundDownLabel) = letterSwipeCornerLabels(key)
        val rawSwipeUpLabel = boundUpLabel ?: KeysConfigHelper.getSwipeUpLabel(key, isAsciiMode)
        val swipeUpText = if (keyUpHints) rawSwipeUpLabel else null
        val swipeUpAction = KeysConfigHelper.getSwipeUpAction(key, isAsciiMode)
        val swipeUpDisplay = if (boundUpLabel != null) DisplayMode.BOTH else KeysConfigHelper.getSwipeUpDisplay(key, isAsciiMode)
        val swipeUpKeyLabel =
            if (swipeUpDisplay != DisplayMode.BUBBLE && keyUpHints) swipeUpText else ""
        val swipeUpCommitValue = KeysConfigHelper.getSwipeUpCommitValue(key, isAsciiMode)
        val swipeDownRaw = KeysConfigHelper.getKeyGesture(key, isAsciiMode)?.swipeDown
        val swipeDownLabel = swipeDownRaw?.label?.takeIf { it.isNotEmpty() }
        val swipeDownAction = swipeDownRaw?.action
        val swipeDownValue = swipeDownRaw?.value
        val swipeDownDisplay = swipeDownRaw?.display ?: DisplayMode.BOTH
        val swipeDownBubbleText =
            if (swipeDownDisplay != DisplayMode.KEY && keyDownHints) swipeDownLabel else null

        // 长按选项
        val inputActions = LocalKeyboardInputActions.current
        val inputPrefs = LocalKeyboardInputPreferences.current
        val longPressMenu = resolveLetterKeyLongPressMenu(
            key = key,
            isAsciiMode = isAsciiMode,
            isShifted = isShifted,
            letterLongPressMenuEnabled = inputPrefs.letterLongPressMenu,
            letterBindings = if (inputActions.englishLetters) inputPrefs.englishLetterSwipes else inputPrefs.chineseSwipesFor(customKeyStyle.geometryScope),
            onLetterSwipeAction = inputActions.onLetterSwipeAction,
            swipeUpLabel = swipeUpText ?: rawSwipeUpLabel,
            swipeUpAction = swipeUpAction,
            swipeUpCommitValue = swipeUpCommitValue,
            swipeDownLabel = swipeDownLabel,
            swipeDownAction = swipeDownAction,
            swipeDownValue = swipeDownValue,
            onCommitText = onCommitText,
            onKeyPress = onKeyPress,
            onGestureAction = onGestureAction,
            letterLongPressDefault = inputPrefs.letterLongPressDefault,
            hideVowelAccents = inputPrefs.letterLongPressHideVowelAccents,
            reverseSymbolSwipe = inputPrefs.reverseSymbolSwipe,
        )
        val longPressLabels = longPressMenu?.items

        // 键帽显示文本
        val rawCommitValue = KeysConfigHelper.getKeyCommitValue(key, isAsciiMode)
        val activeMergedGroups = if (LocalFourteenKeyLayout.current) com.kingzcheung.xime.rime.MergedLetterInput.groups
            else customLayout?.mergedGroups.orEmpty()
        val commitValue = com.kingzcheung.xime.rime.MergedLetterInput.tapValue(
            key, rawCommitValue, !isAsciiMode && activeMergedGroups.isNotEmpty(), isShifted, activeMergedGroups)
        val displayText = KeysConfigHelper.getKeyDisplayLabel(key, isAsciiMode,
            isShifted || inputPrefs.uppercaseKeyLabels).let { semicolonKeyLabel(key, isAsciiMode, it) }

        val onClick = remember(key, commitValue, onKeyPress) { { onKeyPress(commitValue) } }
        val onPress: (() -> Unit)? = remember(key, onKeyPressDown) { { onKeyPressDown?.invoke(key); Unit } }
        val onRelease: (() -> Unit)? = remember(key, onKeyRelease) { { onKeyRelease?.invoke(key); Unit } }
        val disableHiddenUpCorner = inputPrefs.hideCornerDisablesSwipe && !keyUpHints
        val disableHiddenDownCorner = inputPrefs.hideCornerDisablesSwipe && !keyDownHints
        val onSwipeDown: ((String) -> Unit)? = if (!disableHiddenDownCorner && swipeDownAction != null && swipeDownAction != GestureAction.NONE && swipeDownLabel != null) {
            remember(key, onKeyPress, onGestureAction, onCommitText, swipeDownAction, swipeDownValue, swipeDownLabel) {
                val label = swipeDownLabel
                { _: String ->
                    if (swipeDownAction == GestureAction.COMMIT) {
                        (onCommitText ?: onKeyPress)(swipeDownValue?.ifEmpty { label } ?: label)
                    } else {
                        onGestureAction?.invoke(
                            swipeDownAction,
                            swipeDownValue?.ifEmpty { label } ?: label)
                    }
                    Unit
                }
            }
        } else null
        val onLongPressSelect = longPressMenu?.onSelect

        // 补上的 G 不登记字母位置：滑行与邻键纠错仍只认左半那个 G。
        CompositionLocalProvider(LocalLetterGeometry provides if (index == homeRow.mirrorIndex) null else letterGeometry) {
        SwipeableKeyButton(
            layoutMode = KeysConfigHelper.getButtonLayout(isAsciiMode),
            followSymbolSwipeDirection = true,
            text = displayText,
            letterGroup = if (isShifted) key.uppercase() else key,
            onLetterSelection = onKeyPress,
            onClick = onClick,
            backgroundColor = config.keyBackgroundColor,
            textColor = config.keyTextColor,
            modifier = Modifier.weight(
                if (symMetrics != null) {
                    val keyUnitDp = if (index < splitAt) symMetrics.leftKeyUnitDp else symMetrics.rightKeyUnitDp
                    val span = rowSpans.getOrNull(index) ?: 1f
                    (keyUnitDp * span +
                        (if (index == 0) symMetrics.leftInsetDp else 0f) +
                        (if (index == rowKeys.lastIndex) symMetrics.rightInsetDp else 0f)).coerceAtLeast(1f)
                } else {
                    (unitWidth * (rowSpans.getOrNull(index) ?: letterKeySpan(key, weighted, evenMerged)) +
                        (if (index == 0) startInset else 0.dp) + (if (index == rowKeys.lastIndex) rowEndInset else 0.dp)).value.coerceAtLeast(1f)
                }
            )
                .testTag(if (index == homeRow.mirrorIndex) "qwerty-key-right:$key" else "qwerty-key:$key"),
            edgeContentPadding = if (symMetrics != null) PaddingValues(
                start = if (index == 0) symMetrics.leftInsetDp.dp else 0.dp,
                end = if (index == rowKeys.lastIndex) symMetrics.rightInsetDp.dp else 0.dp,
            ) else PaddingValues(
                start = if (index == 0 && !extendFirstKeyToEdge) startInset else 0.dp,
                end = if (index == rowKeys.lastIndex && !extendLastKeyToEdge) rowEndInset else 0.dp,
            ),
            swipeText = swipeUpText,
            symbolInputText = if (disableHiddenUpCorner) null else symbolInputValue(swipeUpCommitValue, swipeUpAction)
                .takeUnless { longPressLabels != null && KeysConfigHelper.longPressLetters(isAsciiMode).isNotEmpty() },
            symbolInputDownText = if (disableHiddenDownCorner) null else symbolInputValue(swipeDownLabel, swipeDownAction),
            allowUpBinding = !disableHiddenUpCorner,
            allowDownBinding = !disableHiddenDownCorner,
            glideTopRow = glideTopRow,
            swipeDownText = swipeDownBubbleText,
            swipeUpKeyLabel = swipeUpKeyLabel,
            swipeDownKeyLabel = boundDownLabel?.takeIf { keyDownHints }
                ?: if ((swipeDownDisplay == DisplayMode.KEY || swipeDownDisplay == DisplayMode.BOTH) && keyDownHints) swipeDownLabel else null,
            onSwipe = if (!disableHiddenUpCorner && swipeUpCommitValue != null && swipeUpAction != GestureAction.NONE) { {
                if (swipeUpAction == null || swipeUpAction == GestureAction.COMMIT) {
                    (onCommitText ?: onKeyPress)(swipeUpCommitValue)
                } else {
                    onGestureAction?.invoke(swipeUpAction, swipeUpCommitValue)
                }
                Unit
            } } else null,
            onSwipeDown = onSwipeDown,
            onSwipeStateChange = onSwipeStateChange,
            onPress = onPress,
            onRelease = onRelease,
            onLongPressSelect = onLongPressSelect,
            longPressItems = longPressLabels,
            longPressDefaultIndex = longPressMenu?.defaultIndex ?: -1,
            fontSize = config.fontSize,
            swipeFontSize = config.swipeFontSize,
            shadowEnabled = config.shadowEnabled,
            shadowElevation = config.shadowElevation,
            shadowShapeRadius = config.shadowShapeRadius,
        )
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (symMetrics != null && splitAt in 1 until rowKeys.size) {
            Row(Modifier.weight(SplitKeyboardGeometry.MIDLINE_UNITS).fillMaxHeight()) {
                for (index in 0 until splitAt) renderHomeKey(index, rowKeys[index])
            }
            SplitGapSpacer(splitRow, rowGap)
            Row(Modifier.weight(SplitKeyboardGeometry.MIDLINE_UNITS).fillMaxHeight()) {
                for (index in splitAt until rowKeys.size) renderHomeKey(index, rowKeys[index])
            }
        } else {
            rowKeys.forEachIndexed { index, key ->
                if (index == splitAt) SplitGapSpacer(splitRow, rowGap)
                renderHomeKey(index, key)
            }
            if (splitAt == rowKeys.size) SplitGapSpacer(splitRow, rowGap)
        }
    }
    }
}

@Composable
internal fun ShiftCapsKeyButton(
    viewModel: KeyboardViewModel,
    shiftMode: ShiftMode,
    onKeyPress: (String) -> Unit,
    onKeyPressDown: ((String) -> Unit)?,
    backgroundColor: Color,
    iconColor: Color,
    accentColor: Color,
    panelColor: Color,
    modifier: Modifier = Modifier,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    /** Shift 键分词（默认关）：返回 true 时点按是分词 '，键面写 [composingSplitLabel]；null 为普通 Shift。 */
    composingSplit: (() -> Boolean)? = null,
    /** 中文打拼音时写「分词」；英文等打单词时写 '（打的就是撇号）。 */
    composingSplitLabel: String = "分词",
    /** 返回 true 时点「分词」不再送 '（拼音末尾已经是分词符，#464）。 */
    splitRedundant: (() -> Boolean)? = null,
) {
    var isPressed by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val targets = LocalShiftSlideTargets.current
    val dragSpace = LocalKeyDragSpace.current
    // 在这里读「是否在打拼音」，变化时只重组 Shift 键。
    val splitLabel = composingSplit?.invoke() == true
    val currentSplit by rememberUpdatedState(composingSplit)
    val currentSplitRedundant by rememberUpdatedState(splitRedundant)
    val suppressCursorMove = LocalSuppressCursorMove.current
    val currentPress by rememberUpdatedState(onKeyPressDown)
    // 松手给「按键抬起震动」，和字母键一样（用户 11-23）。
    val currentRelease by rememberUpdatedState(keyReleaseOrShared(null, onKeyPressDown != null))
    val currentKey by rememberUpdatedState(onKeyPress)
    val currentGapLight by rememberUpdatedState(LocalKeyGapLight.current)
    // 「点一下 Shift 锁定大写」（默认关）：开着时点按直接锁定/解锁，见 [shiftTapAction]。
    val currentTapLocks by rememberUpdatedState(LocalKeyboardInputPreferences.current.shiftTapLocks)
    var bounds by remember { mutableStateOf(Rect.Zero) }

    val frostedGlass = LocalKeyboardInputPreferences.current.frostedGlass
    val customStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
    val customStyleDark = com.kingzcheung.xime.settings.LocalKeyCustomStyleDark.current
    val customSkin = customStyle.resolveSkinColors("shift", customStyleDark, backgroundColor, iconColor)
    val shiftSkinImageFile = customStyle.resolveKeyImageFile("shift", customStyleDark)
    val shiftSkinImage = com.kingzcheung.xime.settings.rememberStudioSkinImage(
        shiftSkinImageFile,
        com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY,
        crop = customStyle.resolveKeyImageCrop("shift", customStyleDark),
        targetAspect = com.kingzcheung.xime.settings.StudioSkinImageManager.defaultKeySkinAspect("shift"),
    )
    val shiftSkinImageAlpha = customStyle.resolveKeyImageAlpha("shift", customStyleDark)
    val shiftUnifiedOverlayImage = rememberUnifiedKeyOverlayImage(customStyle, customStyleDark, "shift")
    val shiftUnifiedOverlayAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val shiftLayeredSingleKeyBg = customStyle.resolveUnifiedLayeredSingleKeyBg("shift", customStyleDark, backgroundColor)
    val keyCornerRadius = if (KeyShapes.current.isSeamless) 0.dp else customStyle.resolveCornerRadius("shift", LocalKeyCornerRadius.current)
    val shiftPadding = customStyle.resolveVisualPadding("shift", scaledKeyVisualPadding())
    val honeycombEdge = LocalHoneycombEdge.current
    val keyClipShape = remember(keyCornerRadius, honeycombEdge) {
        honeycombEdge?.let(::HalfHexagonShape) ?: com.kingzcheung.xime.ui.theme.keyCapShape(keyCornerRadius)
    }

    fun darkenColor(color: Color, factor: Float = 0.15f): Color {
        return Color(
            red = (color.red * (1 - factor)).coerceIn(0f, 1f),
            green = (color.green * (1 - factor)).coerceIn(0f, 1f),
            blue = (color.blue * (1 - factor)).coerceIn(0f, 1f),
            alpha = color.alpha)
    }

    val baseColors = shiftKeyColors(backgroundColor, iconColor, accentColor, panelColor,
        frostedGlass, shiftMode, isPressed,
        legacyStateColor = if (isPressed) darkenColor(backgroundColor, 0.1f)
        else if (shiftMode == ShiftMode.CAPS) darkenColor(backgroundColor, 0.2f)
        else if (shiftMode == ShiftMode.SINGLE) darkenColor(backgroundColor, 0.1f)
        else backgroundColor,
        opacityScale = glassFunctionKeyScale(backgroundColor),
        functionDepth = glassFunctionKeyDepth(backgroundColor))
    val colors = if (customSkin != null) {
        val bg = customSkinStateFill(
            base = customSkin.first,
            ink = customSkin.second,
            isPressed = isPressed,
            darkenFactor = 0.12f,
        )
        val fg = if (customSkin.first.alpha < 0.05f && (shiftMode == ShiftMode.SINGLE || shiftMode == ShiftMode.CAPS) &&
            customStyle.skinFor("shift", customStyleDark)?.textColorArgb == null) {
            accentColor
        } else customSkin.second
        baseColors.copy(background = bg, foreground = fg)
    } else baseColors
    val shiftCapVisible = shiftUnifiedOverlayImage != null || shiftSkinImage != null || (customSkin?.first ?: colors.background).alpha > 0.01f
    val shadowModifier = remember(shadowEnabled, shadowElevation, keyCornerRadius, KeyShapes.current, density, colors.background, frostedGlass.enabled, shiftCapVisible, shiftSkinImage, shiftUnifiedOverlayImage) {
        if (shadowEnabled && !frostedGlass.enabled && !KeyShapes.current.isSeamless && shiftCapVisible && shiftSkinImage == null && shiftUnifiedOverlayImage == null) {
            val offsetPx = with(density) { shadowElevation.toPx() }
            val cornerPx = with(density) { com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(keyCornerRadius).toPx() }
            val color = crispShadowColor(colors.background)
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
    // 液态玻璃：和字母键（keyGlow）同一条件，开着时 Shift 键帽也画玻璃亮边，不再只画视觉样式（11-19 用户「Shift 键还是没有液态玻璃」）。
    // 以前 Shift 不经过 keyGlow，只改过底色，玻璃边从来没画上。蜂窝布局照旧不画；键面完全透明（透明度为 0）时不额外画玻璃框。
    val liquidCap = shiftCapVisible && frostedGlass.enabled && honeycombEdge == null && !LocalHoneycombKeys.current &&
        com.kingzcheung.xime.ui.theme.LiquidGlass.enabled(androidx.compose.ui.platform.LocalContext.current)

    Box(
        modifier = modifier
            .fillMaxHeight()
            .testTag("shift-key")
            .onGloballyPositioned { bounds = Rect(dragSpace.point(it), it.size.toSize()) }
            .pointerInput(viewModel, targets) {
                var lastTap = Long.MIN_VALUE
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    isPressed = true
                    suppressCursorMove.value = true
                    currentPress?.invoke("shift")
                    // Typing consumed the previous one-shot Shift; it cannot start a double tap.
                    if (viewModel.shiftMode.value != ShiftMode.SINGLE) lastTap = Long.MIN_VALUE
                    // 键面已是「分词」（打拼音中）：这一按只管分词，不按住 Shift、不拖出大写，键盘不闪大写，
                    // 也不会按住打出大写字母把拼音打断（#464）。
                    val splitTap = currentSplit?.invoke() == true
                    val startedCapsLock = viewModel.shiftMode.value == ShiftMode.CAPS
                    // 按住 Shift 之前按下、还没抬的字母先按原样出（见 KeyPressOrder），不被这次 Shift 变成大写。
                    if (!splitTap) KeyPressOrder.settleAll()
                    if (!splitTap) {
                        targets?.setLowercaseSlide(startedCapsLock)
                        viewModel.beginShiftHold()
                    }
                    var released = false
                    var dragged = false
                    var upTime = down.uptimeMillis
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break
                            val pointer = bounds.topLeft + change.position
                            dragged = dragged || !bounds.contains(pointer) ||
                                (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                            val target = if (dragged && !splitTap) targets?.move(bounds, pointer) else null
                            change.consume()
                            if (!change.pressed) {
                                released = true
                                upTime = change.uptimeMillis
                                // 这个键松手要生效了（分词、长音、切大小写）：比它早按下、还没抬的字母先出。
                                KeyPressOrder.settleAll()
                                // 键缝动效：从 Shift 拖到字母上松手，大写收到那个字母上（换成按键区里的位置）。
                                if (dragged && target != null && targets != null && targets.keyboardBounds.contains(target.bounds.center)) {
                                    currentGapLight?.aim(target.bounds.center - targets.keyboardBounds.topLeft)
                                }
                                if (dragged) target?.commit?.invoke()
                                break
                            }
                        }
                    } finally {
                        val used = viewModel.endShiftHold()
                        targets?.finish()
                        isPressed = false
                        suppressCursorMove.value = false
                        currentRelease?.invoke()
                        if (splitTap) {
                            // 只有短按插入分词；长按、拖走无效果；末尾已经是分词符就不再连着加。
                            if (released && !dragged && upTime - down.uptimeMillis < 350L &&
                                currentSplitRedundant?.invoke() != true) currentKey(SYLLABLE_SEPARATOR)
                            lastTap = Long.MIN_VALUE
                        } else if (released && !dragged && !used && upTime - down.uptimeMillis < 350L) {
                            // 打拼音时点按插入分词；不算进双击，连点两下不会锁成大写。
                            if (currentSplit?.invoke() == true) {
                                currentKey(SYLLABLE_SEPARATOR)
                                lastTap = Long.MIN_VALUE
                            } else {
                                val doubleTap = lastTap != Long.MIN_VALUE && down.uptimeMillis - lastTap in 0..viewConfiguration.doubleTapTimeoutMillis
                                val action = shiftTapAction(currentTapLocks, doubleTap)
                                currentKey(action)
                                lastTap = if (action == "shift_single") upTime else Long.MIN_VALUE
                            }
                        } else lastTap = Long.MIN_VALUE
                    }
                }
            }
            .padding(shiftPadding)
            // 键缝动效：Shift 自己按下不画线，只登记位置，大写出现时从它扩开。
            .then(keyGapLightSource(GapLightKind.NONE, caseAnchor = true, visualPadding = shiftPadding))
            .then(run {
                val capFill = Modifier.background(colors.background).drawKeyCapSkinImage(
                    unifiedOverlayImage = shiftUnifiedOverlayImage,
                    unifiedOverlayAlpha = shiftUnifiedOverlayAlpha,
                    singleKeyImage = shiftSkinImage,
                    singleKeyAlpha = shiftSkinImageAlpha,
                    isPressed = isPressed,
                    singleKeyBgOverlay = shiftLayeredSingleKeyBg,
                    singleKeyCrop = customStyle.resolveKeyImageCrop("shift", customStyleDark),
                )
                when {
                    KeyShapes.current.isBorderless || !shiftCapVisible ->
                        (if (honeycombEdge != null) Modifier.honeycombCap() else Modifier)
                            .clip(keyClipShape).then(capFill)
                    KeyShapes.current.hasDividerFrame ->
                        (if (honeycombEdge != null) Modifier.honeycombCap() else Modifier)
                            .clip(keyClipShape).then(capFill)
                            .keyDividerFrame(keyDividerColor(com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current?.text ?: colors.foreground))
                    liquidCap -> Modifier.liquidGlassCap(shadowModifier.clip(keyClipShape).then(capFill), com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(keyCornerRadius))
                    else -> (if (honeycombEdge != null) Modifier.honeycombCap() else shadowModifier)
                        .clip(keyClipShape)
                        .then(capFill).visualMaterial(VisualStyles.current, com.kingzcheung.xime.ui.theme.keyCapEffectiveRadius(keyCornerRadius), com.kingzcheung.xime.ui.theme.MaterialLevel.RAISED)
                }
            }),
        contentAlignment = Alignment.Center
    ) {
        // 空心箭头＝小写，实心＝下一个字母大写，实心加底横线＝大写锁定。
        // Shift 键分词开着并且在打拼音：键面写「分词」，点了就是它（印什么出什么）。
        if (splitLabel) Text(composingSplitLabel, color = colors.foreground,
            fontSize = if (composingSplitLabel.length > 1) 14.sp else 20.sp, maxLines = 1,
            modifier = Modifier.testTag("shift-key-split"))
        else Icon(
            imageVector = ShiftKeyIcons.forMode(shiftMode),
            contentDescription = ShiftKeyIcons.description(shiftMode),
            tint = colors.foreground,
            modifier = Modifier.size(22.dp)
        )
    }
}

/** QWERTY 空格键 */
@Composable
private fun SpaceKey(
    schemaName: String,
    isAsciiMode: Boolean,
    isSttEnabled: Boolean,
    isVoiceMode: Boolean,
    voiceSticky: Boolean,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    shadowShapeRadius: Dp,
    modifier: Modifier = Modifier,
    onKeyPress: (String) -> Unit,
    onKeyPressDown: ((String) -> Unit)?,
    onKeyRelease: ((String) -> Unit)?,
    onVoiceModeChange: ((Boolean) -> Unit)?,
) {

    SpaceKeyButton(onClick = { onKeyPress("space") }, backgroundColor = keyBackgroundColor,
        textColor = keyTextColor, schemaName = if (isAsciiMode) "英文" else schemaName,
        modifier = modifier, onPress = { onKeyPressDown?.invoke("space") },
        onRelease = { onKeyRelease?.invoke("space") }, isVoiceMode = isVoiceMode,
        voiceSticky = voiceSticky, isSttEnabled = isSttEnabled, onVoiceModeChange = onVoiceModeChange,
        shadowEnabled = shadowEnabled, shadowElevation = shadowElevation, shadowShapeRadius = shadowShapeRadius,
        isEnglish = isAsciiMode)
}

/**
 * 长按菜单选中的小写字母当作点按：拼音组词中接到编码后面，不先上屏首选（h + 长按 g 不再变成「和g」）。
 * 其他字符（大写、变音字母、符号）照旧直接上屏。
 */
/**
 * 长按气泡里这个键盘自己的重音字母（è é ñ ä…）跟着 Shift 显示大写，和键帽一致（用户 11-09：Shift 后还显示 è é）。
 * 只改显示；ß 这类没有单个大写字母的照旧，标点、数字和别的语言的字母不动。
 */
internal data class LetterLongPressMenu(
    val items: List<String>,
    val defaultIndex: Int,
    val onSelect: (String) -> Unit,
)

private fun leftPinyinTones(letter: Char): List<String> = when (letter) {
    'u' -> listOf("ū", "ú", "ǔ", "ù")
    'i' -> listOf("ī", "í", "ǐ", "ì")
    'o' -> listOf("ō", "ó", "ǒ", "ò")
    else -> emptyList()
}

private fun rightPinyinTones(letter: Char): List<String> = when (letter) {
    'a' -> listOf("ā", "á", "ǎ", "à")
    'e' -> listOf("ē", "é", "ě", "è")
    'v' -> listOf("ǖ", "ǘ", "ǚ", "ǜ")
    else -> emptyList()
}

internal fun resolveLetterKeyLongPressMenu(
    key: String,
    isAsciiMode: Boolean,
    isShifted: Boolean,
    letterLongPressMenuEnabled: Boolean,
    letterBindings: Map<String, String>,
    onLetterSwipeAction: ((String) -> Unit)?,
    swipeUpLabel: String?,
    swipeUpAction: GestureAction?,
    swipeUpCommitValue: String?,
    swipeDownLabel: String?,
    swipeDownAction: GestureAction?,
    swipeDownValue: String?,
    onCommitText: ((String) -> Unit)?,
    onKeyPress: (String) -> Unit,
    onGestureAction: ((GestureAction, String) -> Unit)?,
    letterLongPressDefault: LetterLongPressDefault = LetterLongPressDefault.UPPERCASE,
    hideVowelAccents: Boolean = false,
    reverseSymbolSwipe: Boolean = false,
): LetterLongPressMenu? {
    val accentLetters = KeysConfigHelper.longPressLetters(isAsciiMode)
    if (!letterLongPressMenuAllowed(key, letterLongPressMenuEnabled || accentLetters.isNotEmpty())) return null
    val lowerKey = key.lowercase().takeIf { it.length in 1..2 && it.all { ch -> ch in 'a'..'z' } }
    if (lowerKey != null && accentLetters.isEmpty()) {
        val actions = LinkedHashMap<String, () -> Unit>()
        fun addCornerOption(label: String?, blocked: Set<String> = emptySet(), action: () -> Unit): String? {
            val clean = label?.takeIf { it.isNotEmpty() && it !in blocked && it !in actions } ?: return null
            actions[clean] = action
            return clean
        }
        val coreTwoLetter = if (lowerKey.length == 2) {
            val upper = lowerKey.map { it.uppercase() }
            val lower = lowerKey.map { it.lowercase() }
            if (isShifted) lower + upper else upper + lower
        } else {
            emptyList()
        }
        val blockedCornerLabels = coreTwoLetter.toSet()
        val upperDir = com.kingzcheung.xime.settings.LetterSwipeBindings.upperDirection(reverseSymbolSwipe)
        val lowerDir = com.kingzcheung.xime.settings.LetterSwipeBindings.lowerDirection(reverseSymbolSwipe)
        val boundUp = if (onLetterSwipeAction != null) letterBindings["$lowerKey.$upperDir"] else null
        val topLabel = if (boundUp != null) {
            addCornerOption(com.kingzcheung.xime.settings.LetterSwipeBindings.label(boundUp), blockedCornerLabels) {
                onLetterSwipeAction?.invoke(boundUp)
            }
        } else if (swipeUpAction != GestureAction.NONE && !swipeUpCommitValue.isNullOrEmpty()) {
            addCornerOption(swipeUpLabel ?: KeysConfigHelper.getSwipeUpLabel(key, isAsciiMode), blockedCornerLabels) {
                if (swipeUpAction == null || swipeUpAction == GestureAction.COMMIT) {
                    (onCommitText ?: onKeyPress)(swipeUpCommitValue)
                } else {
                    onGestureAction?.invoke(swipeUpAction, swipeUpCommitValue)
                }
            }
        } else null

        val boundDown = if (onLetterSwipeAction != null) letterBindings["$lowerKey.$lowerDir"] else null
        val bottomLabel = if (boundDown != null) {
            addCornerOption(com.kingzcheung.xime.settings.LetterSwipeBindings.label(boundDown), blockedCornerLabels) {
                onLetterSwipeAction?.invoke(boundDown)
            }
        } else if (swipeDownAction != GestureAction.NONE && !swipeDownLabel.isNullOrEmpty()) {
            val value = swipeDownValue?.ifEmpty { swipeDownLabel } ?: swipeDownLabel
            addCornerOption(swipeDownLabel, blockedCornerLabels) {
                if (swipeDownAction == null || swipeDownAction == GestureAction.COMMIT) {
                    (onCommitText ?: onKeyPress)(value)
                } else {
                    onGestureAction?.invoke(swipeDownAction, value)
                }
            }
        } else null

        if (lowerKey.length == 2) {
            // 14 键 / 自定义双字母合并键（qw）：复用上下角标选项，中间保留大小写四个单字母（Shift 态小写在前）。
            val core = coreTwoLetter
            core.forEach { letter ->
                actions[letter] = { commitLongPressChoice(letter, onCommitText, onKeyPress, accentLetters) }
            }
            val leftItems = listOfNotNull(bottomLabel)
            val rightItems = listOfNotNull(topLabel)
            val items = leftItems + core + rightItems
            val preferredLabel = when (letterLongPressDefault) {
                LetterLongPressDefault.UPPERCASE -> core.first()
                LetterLongPressDefault.TOP_CORNER -> topLabel ?: core.first()
                LetterLongPressDefault.BOTTOM_CORNER -> bottomLabel ?: core.first()
            }
            val defaultIdx = items.indexOf(preferredLabel).takeIf { it >= 0 } ?: leftItems.size
            return LetterLongPressMenu(
                items = items,
                defaultIndex = defaultIdx,
                onSelect = { selected -> actions[selected]?.invoke() },
            )
        }

        val lowerChar = lowerKey[0]
        val upper = lowerChar.uppercaseChar().toString()
        actions[upper] = { commitLongPressChoice(upper, onCommitText, onKeyPress) }
        val leftTones = if (hideVowelAccents) emptyList() else leftPinyinTones(lowerChar)
        val rightTones = if (hideVowelAccents) emptyList() else rightPinyinTones(lowerChar)
        (leftTones + rightTones).forEach { tone ->
            actions[tone] = { commitLongPressChoice(tone, onCommitText, onKeyPress) }
        }
        val leftItems = leftTones.reversed() + listOfNotNull(bottomLabel)
        val rightItems = listOfNotNull(topLabel) + rightTones
        val items = leftItems + upper + rightItems
        val preferredLabel = when (letterLongPressDefault) {
            LetterLongPressDefault.UPPERCASE -> upper
            LetterLongPressDefault.TOP_CORNER -> topLabel ?: upper
            LetterLongPressDefault.BOTTOM_CORNER -> bottomLabel ?: upper
        }
        val defaultIdx = items.indexOf(preferredLabel).takeIf { it >= 0 } ?: leftItems.size
        return LetterLongPressMenu(
            items = items,
            defaultIndex = defaultIdx,
            onSelect = { selected -> actions[selected]?.invoke() },
        )
    }

    val longPressConfig = KeysConfigHelper.getKeyGesture(key, isAsciiMode)?.longPress ?: return null
    if (longPressConfig.display != "bubble") return null
    val items = longPressConfig.values.map { longPressShownLabel(it.label, isShifted, accentLetters) }
        .filter { it.isNotEmpty() }.ifEmpty { return null }
    val gestureMap = longPressConfig.values.associateBy { longPressShownLabel(it.label, isShifted, accentLetters) }
    return LetterLongPressMenu(
        items = items,
        defaultIndex = -1,
        onSelect = { selectedLabel ->
            val gesture = gestureMap[selectedLabel]
            if (gesture != null && gesture.action != GestureAction.COMMIT) {
                onGestureAction?.invoke(gesture.action!!, gesture.value.ifEmpty { selectedLabel })
            } else {
                // 气泡里显示的是 Shift 后的大写（È），送出的仍是原字母（è），大小写照点按一样由 Shift 决定。
                commitLongPressChoice(gesture?.label ?: selectedLabel, onCommitText, onKeyPress, accentLetters)
            }
        },
    )
}

internal fun longPressShownLabel(label: String, isShifted: Boolean, accentLetters: String): String {
    if (!isShifted || label.length != 1 || label[0] !in accentLetters || label[0].isUpperCase()) return label
    return label.uppercase().takeIf { it.length == 1 && it[0] in accentLetters } ?: label
}

internal fun commitLongPressChoice(label: String, onCommitText: ((String) -> Unit)?, onKeyPress: (String) -> Unit,
    accentLetters: String = "") {
    // 西班牙、德、法、俄语键盘长按出的 á、ä、ё 也是字母：像点按一样接进正在打的词，补全才认得出整个词；
    // 韩语长按出的 ㄲ 同样交给组字。大写的照旧直接上屏。
    val letter = label.length == 1 && (label[0] in 'a'..'z' ||
        !label[0].isUpperCase() && label[0] in accentLetters)
    if (letter) {
        // 特意选了小写：句首也不自动大写（#465）。
        com.kingzcheung.xime.service.ExplicitLowercase.mark(label)
        onKeyPress(label)
    } else (onCommitText ?: onKeyPress)(label)
}

/**
 * 字母键长按的大小写（及带音调字母）气泡默认关：它会打断上下拖动输入角标（用户 10-20）。
 * 打开“长按弹出字母气泡”才恢复；非字母键（标点、地球键等）的长按不受影响。
 */
internal fun letterLongPressMenuAllowed(key: String, enabled: Boolean): Boolean =
    // 字母键是 1～2 个字母（26 键 q、14 键 qw）；earth 之类的功能键名不算。
    enabled || key.length !in 1..2 || !key.all { it in 'a'..'z' || it in 'A'..'Z' }

/** 注音第四行末尾删除键的宽度（按一个注音键算）。 */
internal const val ZHUYIN_DELETE_KEY_WEIGHT = 1.5f

/** 全尺寸宽屏注音强制采用列交错配置的最小键盘宽度（dp）。 */
internal const val ZHUYIN_FULL_SIZE_WIDTH_DP = 600f

/** 解析注音是否使用列交错排列：开启开关或处于全尺寸宽屏键盘时一律交错，其余默认 10 列直列。 */
internal fun resolveZhuyinStaggered(preferenceEnabled: Boolean, keyboardWidthDp: Float): Boolean =
    preferenceEnabled || keyboardWidthDp >= ZHUYIN_FULL_SIZE_WIDTH_DP

/** 10 列直列注音主键区：将首行末尾的「ㄦ」移至底排，保持 4 行每行 10 键等宽对齐。 */
internal fun zhuyinStraightRows(rows: List<List<String>>): List<List<String>> {
    if (rows.isEmpty()) return rows
    val first = rows[0].filterNot { it == "ㄦ" }
    if (first.size == rows[0].size) return rows
    return listOf(first) + rows.drop(1)
}
