package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.ui.theme.KeyShapes
import com.kingzcheung.xime.ui.theme.VisualStyles
import com.kingzcheung.xime.ui.theme.visualMaterial

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.rime.RimeCandidate
import com.kingzcheung.xime.service.ExpandedCandidatePager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 候选展开页条目：候选文本 + 拼音注释 + 跨页全局索引。
 */
data class CandidateEntry(
    val text: String,
    val comment: String = "",
    val globalIndex: Int = -1,
)

/**
 * 候选展开页数据。
 *
 * @param candidates 按引擎顺序排列的候选，实际换行由中间区域的测量宽度决定
 * @param keyBackgroundColor 左右两栏按键底色（键盘按键色）；[Color.Unspecified] 时
 *                          用 textColor 半透明兜底，保证单独预览时也不失形。
 */
data class CandidatePageState(
    val candidates: List<CandidateEntry> = emptyList(),
    val engineRevision: Long = 0L,
    val associationCandidates: List<String> = emptyList(),
    val strokeInputActive: Boolean = false,
    val onStroke: ((Char) -> Unit)? = null,
    val onStrokeDrawing: ((Boolean) -> Unit)? = null,
    val onStrokeInk: ((androidx.compose.ui.geometry.Offset?) -> Unit)? = null,
    val backgroundColor: Color,
    val textColor: Color,
    val keyBackgroundColor: Color = Color.Unspecified,
    /** 左右侧栏按键文字与图标颜色（与中间候选区 [textColor] 分离，避免深底白字皮肤下出现白底白字）。 */
    val keyTextColor: Color = Color.Unspecified,
    val bottomPaddingDp: Int = 0,
    /** "只看单字"过滤开启中（左栏底部切换按钮的选中态） */
    val singleCharFilter: Boolean = false,
    /** null uses the usual shortcuts. An empty list reserves the rail for choices without inserting punctuation. */
    val railSymbols: List<String>? = null,
    /** 左栏音节拼音候选（九键输入/选择态复刻，与键盘左栏同源）；非空时优先于 railSymbols */
    val railPinyinOptions: List<String> = emptyList(),
    /** 和 [railPinyinOptions] 一一对应：相近读音（下划线、浅色，用户 11-13 起不再加 ≈）。 */
    val railPinyinNear: List<Boolean> = emptyList(),
    val choosingMergedLetter: Boolean = false,
    /** 拼音候选项选中索引（九键 SELECTION 态），-1 无选中 */
    val railSelectedPinyinIndex: Int = -1,
    /** 已锁定的上一音节（如 "bi"）；当左栏已推进到下一音节时在顶部显式展示，点击可直接退回。 */
    val railLockedPinyin: String? = null,
    /** 拼音选中胶囊强调色（对齐九键 CandidateItem）；Unspecified 时用 textColor 兜底 */
    val railAccentColor: Color = Color.Unspecified,
    val enterKeyText: String = "回车",
    val matchT9Geometry: Boolean = false,
    val qwertyGeometry: CandidateQwertyGeometry? = null,
    val floating: Boolean = false,
    /** 拼字输入模式强制显示每个候选字的带声调拼音注释。 */
    val forceShowComments: Boolean = false,
    /** 展开页仍在异步等待全量候选（首帧 candidates 为空，用于稳定翻页键状态，避免首帧闪白）。 */
    val candidatesLoading: Boolean = false,
    /** 加载中首帧的翻页预期：已知存在多页候选时先按可翻页态渲染，避免翻页键由置灰跳变激活。 */
    val expectScrollForward: Boolean = false,
    /** 与数字键盘同源的间距节名（默认 "number"，九键为 "t9"），确保右侧回车及整列按键上下边缘对齐数字键盘。 */
    val spacingSection: String = "number",
    val shadowEnabled: Boolean = false,
    val shadowElevation: Dp = 1.dp,
    val shadowShapeRadius: Dp = 8.dp,
)

/**
 * 候选展开页回调。
 *
 * @param onCandidateSelect 页内点选（携带跨页全局索引，KeyboardView 直接路由引擎）
 * @param onToggleSingleCharFilter 左栏底部"候选/单字"切换
 * @param onCommitText 左栏快捷符号上屏
 * @param onDelete     右栏退格键
 * @param onEnter      右栏回车键
 */
data class CandidatePageCallbacks(
    val onCandidateSelect: (CandidateEntry) -> Unit,
    val onAssociationSelect: ((Int) -> Unit)? = null,
    val onAssociationLongPress: ((Int) -> Unit)? = null,
    val onToggleSingleCharFilter: (() -> Unit)? = null,
    /** 长按候选删除自造词 */
    val onCandidateLongPress: ((CandidateEntry) -> Unit)? = null,
    /** 左栏拼音候选点选（九键音节切换，index 对应 railPinyinOptions） */
    val onRailPinyinSelect: ((Int) -> Unit)? = null,
    /** 点击左栏顶部的已锁音节标签，撤回上一音节锁定。 */
    val onRailPinyinUndo: (() -> Unit)? = null,
    val onCommitText: ((String) -> Unit)? = null,
    val onDelete: (() -> Unit)? = null,
    val onClearStrokeFilter: (() -> Unit)? = null,
    val onClear: (() -> Unit)? = null,
    val onEnter: (() -> Unit)? = null,
    val onKeyPressDown: ((String) -> Unit)? = null,
    val onKeyRelease: ((String) -> Unit)? = null,
    val onClearComposition: (() -> Unit)? = null,
    val onUndoClear: (() -> Unit)? = null,
)

internal data class CandidatePageVisibleRow(
    val index: Int,
    val offset: Int,
    val size: Int,
)

internal sealed interface CandidatePageScrollTarget {
    data class ToItem(val index: Int) : CandidatePageScrollTarget
    data class ByPixels(val deltaPx: Float) : CandidatePageScrollTarget
}

/**
 * 展开页按行对齐翻页目标：
 * - 下一页：把底部被裁成半截的第一行完整滚到下一页顶部，避免两页都只看到半行；
 *   底边已完整对齐时从下一行顶起；单条超长句高于整屏时按 85% 视口推进防止卡死。
 * - 上一页：按当前完整可见行数整行回退并顶边对齐，顶部已有半行时将该行完整留进上一页。
 */
internal fun computeCandidatePageScrollTarget(
    direction: Int,
    visibleRows: List<CandidatePageVisibleRow>,
    totalItemCount: Int,
    viewportTopPx: Int,
    viewportBottomPx: Int,
): CandidatePageScrollTarget? {
    if (direction == 0 || visibleRows.isEmpty() || viewportBottomPx <= viewportTopPx) return null
    val contentHeight = (viewportBottomPx - viewportTopPx).coerceAtLeast(1)
    val tolerancePx = 2
    if (direction > 0) {
        val firstClipped = visibleRows.firstOrNull { it.offset + it.size > viewportBottomPx + tolerancePx }
        if (firstClipped != null) {
            return if (firstClipped.offset > viewportTopPx + tolerancePx) {
                CandidatePageScrollTarget.ToItem(firstClipped.index)
            } else {
                CandidatePageScrollTarget.ByPixels(contentHeight * 0.85f)
            }
        }
        val nextIndex = visibleRows.last().index + 1
        return if (nextIndex < totalItemCount) {
            CandidatePageScrollTarget.ToItem(nextIndex)
        } else {
            CandidatePageScrollTarget.ByPixels(contentHeight.toFloat())
        }
    }

    val first = visibleRows.first()
    if (first.offset < viewportTopPx - tolerancePx && first.size > contentHeight) {
        val hiddenTop = viewportTopPx - first.offset
        return if (hiddenTop > contentHeight * 0.85f) {
            CandidatePageScrollTarget.ByPixels(-contentHeight * 0.85f)
        } else {
            CandidatePageScrollTarget.ToItem(first.index)
        }
    }
    if (first.index == 0) return CandidatePageScrollTarget.ToItem(0)
    val fullRows = visibleRows.count {
        it.offset >= viewportTopPx - tolerancePx && it.offset + it.size <= viewportBottomPx + tolerancePx
    }
    val topClipped = first.offset < viewportTopPx - tolerancePx
    val step = if (topClipped) (fullRows - 1).coerceAtLeast(1) else fullRows.coerceAtLeast(1)
    return CandidatePageScrollTarget.ToItem((first.index - step).coerceAtLeast(0))
}

/** 独占整行且估算宽度超出单行容量的超长折行候选，需要横分隔线明确条目边界。 */
internal fun isWrappedLongCandidateRow(
    row: List<CandidateEntry>,
    showComments: Boolean,
    rowWidthUnits: Float,
): Boolean {
    if (row.size != 1) return false
    val entry = row[0]
    val units = ExpandedCandidatePager.estimateItemUnits(
        RimeCandidate(entry.text, if (showComments) entry.comment else "")
    )
    return units > rowWidthUnits
}

/** One horizontal gesture clears the filter once and never deletes underlying input. */
internal fun strokeFilterDeleteDrag(clear: () -> Unit): DeleteDragSession {
    var cleared = false
    return DeleteDragSession(move = { distance ->
        if (!cleared && distance != 0) { cleared = true; clear() }
    }, finish = {})
}

/**
 * 展开候选页左右侧栏宽度：
 * - 分体键盘沿用主键盘分体侧键宽度；
 * - 九键恢复对齐自身 NineGridFrame 16.67%（1/6）侧栏（宽屏/平板设上限 64dp，窄浮窗设下限 44dp），展开时不跳宽；
 * - 26/14/自定义等非分体布局收窄至紧凑侧栏（左 14% 限 46..56dp、右 15.5% 限 50..62dp），
 *   把更多水平空间让给中间候选流，竖屏单字列数从 4 列提升至 5~6 列。
 */
internal fun expandedCandidateRailWidths(
    maxWidth: Dp,
    t9: Boolean,
    qwerty: CandidateQwertyGeometry?,
    alignWithNumberGrid: Boolean,
    fallbackLeft: Dp,
    fallbackRight: Dp,
): Pair<Dp, Dp> {
    if (qwerty?.split == true) {
        val left = maxWidth * qwerty.modeFraction
        val right = maxOf(
            maxWidth * qwerty.enterFraction,
            qwerty.deleteWidth(maxWidth.value).dp + qwerty.deleteEndInsetDp.dp,
        )
        return left to right
    }
    if (t9) {
        val t9Rail = (maxWidth * (NineGridFrame.SIDE / (NineGridFrame.SIDE + NineGridFrame.MAIN + NineGridFrame.ACTION))).coerceIn(44.dp, 64.dp)
        return t9Rail to t9Rail
    }
    if (alignWithNumberGrid || qwerty != null) {
        val left = (maxWidth * 0.14f).coerceIn(46.dp, 56.dp)
        val right = (maxWidth * 0.155f).coerceIn(50.dp, 62.dp)
        return left to right
    }
    return fallbackLeft to fallbackRight
}

/** 左栏快捷符号（对齐主流输入法候选展开页的符号栏）。 */
private val QUICK_SYMBOLS = listOf("？", "！", "……", "~")

/** 性能打点开关 */
private const val debugPerfLogging = true

/**
 * 候选展开页主体（三栏）——渲染在真实候选栏正下方（候选栏的在位展开态，非 Overlay 页）：
 * ┌────────┬────────────────────────────┬───────┐
 * │ ？     │  词 词词 词 词词词（流式换行）│ │ 退格  │
 * │ ！     │  词 词 词 词（附拼音注释）  │ │ 上一页│
 * │ ……     │  （行分组惰性渲染只画可见行，│ │ 下一页│
 * │ ~      │    超出视口即上下滑动）     │ │ 回车  │
 * │ 候选/单字│                          │ │       │
 * └────────┴────────────────────────────┴───────┘
 * 左栏样式对齐数字键盘左栏：上部快捷符号键、底部"候选/单字"切换。
 * 数据源为跨页全量候选，不做本地分页；收起按钮在上方候选栏右侧；
 * 编码删空时由宿主自动收起本页；翻页键 = 视口滚动一屏（上下到头自动置灰），
 * [pageScrollEvents] 供硬件键盘 DPAD 上/下联动同样的滚动。
 */
@Composable
fun CandidatePage(
    state: CandidatePageState,
    callbacks: CandidatePageCallbacks,
    modifier: Modifier = Modifier,
    pageScrollEvents: Flow<Int>? = null,
    onHapticFeedback: (() -> Unit)? = null,
) {
    val qwerty = state.qwertyGeometry
    val split = qwerty?.split == true
    val spacing = com.kingzcheung.xime.settings.KeysConfigHelper.getKeyboardKeyConfig()
        .spacingFor(state.spacingSection)
    val numberScopedCustomStyle = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current
        .withGeometryScope(com.kingzcheung.xime.settings.KeyCustomStyleConfig.SCOPE_NUMBER)
    // 与数字键盘 / 符号键盘 / 表情键盘共用同一套 Qwerty 10 列间距策略与 SCOPE_NUMBER 几何作用域，
    // 保证展开页右侧退格、翻页、回车键的上下边缘、宽度、圆角和图标尺度与数字键盘严格对齐。
    Column(modifier.fillMaxSize().keyboardPanelBackground(state.backgroundColor)) {
        KeyboardKeySpacingScope(
            Modifier.weight(1f).fillMaxWidth(),
            columns = if (split) qwerty!!.columns else 10f,
            widthFraction = if (split) qwerty!!.widthFraction else 1f,
            policy = KeyVisualPolicy.Qwerty,
            allowShrink = state.floating,
            applyGutter = true,
            growthSpacing = spacing,
            widenKeys = LocalKeyboardInputPreferences.current.wideKeys && !split,
        ) { body ->
            CompositionLocalProvider(
                com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig provides numberScopedCustomStyle,
                LocalKeyVisualPadding provides PaddingValues(
                    horizontal = spacing.first?.dp ?: 2.dp,
                    vertical = spacing.second?.dp ?: 2.dp,
                ),
            ) {
                // 底色已由外层这一列画过（或开玻璃时沿用键盘底色），里面不再叠一层：
                // 叠两层时玻璃中间厚、上面候选栏和两侧薄，像单独一条模糊条（用户 11-03）。
                CandidatePageContent(
                    state.copy(bottomPaddingDp = 0),
                    callbacks,
                    body.padding(
                        start = if (split) qwerty!!.innerInsetDp.dp else 0.dp,
                        end = if (split) qwerty!!.innerInsetDp.dp else 0.dp,
                        bottom = KeyboardGridBottomMargin,
                    ),
                    pageScrollEvents,
                    onHapticFeedback,
                    paintBackground = false,
                    alignWithNumberGrid = true,
                )
            }
        }
        Spacer(Modifier.height(state.bottomPaddingDp.dp))
    }
}

@Composable
private fun CandidatePageContent(
    state: CandidatePageState,
    callbacks: CandidatePageCallbacks,
    modifier: Modifier = Modifier,
    pageScrollEvents: Flow<Int>? = null,
    onHapticFeedback: (() -> Unit)? = null,
    paintBackground: Boolean = true,
    alignWithNumberGrid: Boolean = false,
) {
    val configuration = LocalConfiguration.current
    // 展开页候选字号与候选栏一起随键盘放大。
    val candidateTextSize = (rememberCandidateTextSize() * LocalCandidateBarScale.current).roundToInt()
    val isLandscape =
        configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val leftRailWidth = if (isLandscape) 48.dp else 40.dp
    val rightRailWidth = if (isLandscape) 40.dp else 46.dp
    val keyBg = if (state.keyBackgroundColor == Color.Unspecified)
        state.textColor.copy(alpha = 0.12f) else state.keyBackgroundColor
    val railKeyFg = if (state.keyTextColor == Color.Unspecified) state.textColor else state.keyTextColor
    val dividerColor = state.textColor.copy(alpha = 0.12f)
    val railSymbols = state.railSymbols ?: QUICK_SYMBOLS
    // 九键输入/选择态：左栏显示音节拼音候选（与键盘左栏同源同点击）；空闲态回落符号列表
    val railItems = state.railPinyinOptions.ifEmpty { railSymbols }
    val isPinyinRail = state.railPinyinOptions.isNotEmpty()
    // 中间候选区滚动；翻页 = 滚动一屏
    val listState = remember { LazyListState() }
    LaunchedEffect(state.engineRevision, state.singleCharFilter) {
        if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0)
            listState.scrollToItem(0)
    }
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    val scrollScope = rememberCoroutineScope()
    fun scrollPage(direction: Int) {
        val info = listState.layoutInfo
        val visibleRows = info.visibleItemsInfo.map {
            CandidatePageVisibleRow(index = it.index, offset = it.offset, size = it.size)
        }
        val viewportBottom = info.viewportEndOffset.takeIf { it > 0 } ?: viewportHeightPx
        val target = computeCandidatePageScrollTarget(
            direction = direction,
            visibleRows = visibleRows,
            totalItemCount = info.totalItemsCount,
            viewportTopPx = 0,
            viewportBottomPx = viewportBottom,
        ) ?: return
        scrollScope.launch {
            when (target) {
                is CandidatePageScrollTarget.ToItem -> listState.animateScrollToItem(target.index, 0)
                is CandidatePageScrollTarget.ByPixels -> listState.animateScrollBy(target.deltaPx)
            }
        }
    }
    // 硬件键盘 DPAD 上/下的翻页联动
    LaunchedEffect(pageScrollEvents, listState) {
        pageScrollEvents?.collect { direction -> scrollPage(direction) }
    }

    // 与候选栏同一规则：玻璃太薄时候选字垫反色光晕（有自定义背景图或用户关闭光晕时不画）。
    val glass = LocalKeyboardInputPreferences.current.frostedGlass
    val hasCustomBackgroundImage = com.kingzcheung.xime.ui.theme.LocalSharedKeyboardBackdrop.current?.image != null ||
        com.kingzcheung.xime.ui.theme.LocalKeyboardGif.current != null
    val halo = remember(glass, state.backgroundColor, state.textColor, hasCustomBackgroundImage) {
        if (glass.enabled && glass.textHaloEnabled && !hasCustomBackgroundImage) {
            glassTextHalo(listOf(state.textColor), state.backgroundColor.copy(alpha = 1f),
                glass.normalized().backgroundOpacity)
        } else null
    }
    val surface = modifier.fillMaxSize()
    Column((if (paintBackground) surface.keyboardPanelBackground(state.backgroundColor) else surface).glassTextHalo(halo)) {
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val t9 = state.matchT9Geometry
            val qwerty = state.qwertyGeometry
            val split = qwerty?.split == true
            val matchKeyboard = alignWithNumberGrid || t9 || qwerty != null
            val compactRail = matchKeyboard || isLandscape || maxHeight < 226.dp
            val (leftWidth, rightWidth) = expandedCandidateRailWidths(
                maxWidth = maxWidth,
                t9 = t9,
                qwerty = qwerty,
                alignWithNumberGrid = alignWithNumberGrid,
                fallbackLeft = leftRailWidth,
                fallbackRight = rightRailWidth,
            )
            val deleteWidth = if (split) qwerty!!.deleteWidth(maxWidth.value).dp else null
            val enterWidth = if (split) maxWidth * qwerty!!.enterFraction else null
            val density = LocalDensity.current
            val middleWidthDp = (maxWidth - leftWidth - rightWidth - if (matchKeyboard) 0.dp else 39.dp).coerceAtLeast(1.dp)
            val showComments = if (state.forceShowComments) true else candidateCommentsVisible(
                middleWidthDp.value, density.fontScale,
                candidateTextSize.toFloat(), rememberCandidateCommentsAllowed()
            )
            val rowWidthUnits = with(density) {
                ExpandedCandidatePager.rowWidthUnits(middleWidthDp.toPx(), this.density * fontScale * candidateTextSize / 18f)
            }
            val primaryCandidateText = state.candidates.firstOrNull()?.text
            val diffHighlightVisible = rememberCandidateDiffHighlightVisible()
            val rawDiffAccent = state.railAccentColor.takeIf { it != Color.Unspecified }
                ?: com.kingzcheung.xime.ui.theme.LocalKeyboardPalette.current?.accent
                ?: Color(0xFF1A73E8)
            val diffAccentColor = resolveCandidateDiffColor(
                preferredAccent = rawDiffAccent,
                baseTextColor = state.textColor,
                isDarkTheme = state.backgroundColor.luminance() < 0.5f,
            )
            val (candidateRows, wrappedLongRows) = remember(state.candidates, rowWidthUnits, showComments) {
                // Only layout measurements omit annotations; selection keeps the original entry.
                val all = state.candidates.map { RimeCandidate(it.text, if (showComments) it.comment else "") }
                val rows = ExpandedCandidatePager.flowRows(all.indices.toList(), all, rowWidthUnits)
                    .map { row -> row.map { state.candidates[it] } }
                val wrapped = rows.map { row -> isWrappedLongCandidateRow(row, showComments, rowWidthUnits) }
                rows to wrapped
            }
            val approxRowHeightDp = (candidateTextSize * density.fontScale * 1.25f + 16f).coerceAtLeast(32f)
            val estimatedAssocRows = if (state.associationCandidates.isEmpty()) 0
                else ((state.associationCandidates.size + 3) / 4).coerceAtLeast(1)
            val estimatedContentHeightDp = 12f + (candidateRows.size + estimatedAssocRows) * approxRowHeightDp +
                (if (candidateRows.isNotEmpty() && estimatedAssocRows > 0) 9f else 0f)
            val estimatedCanScrollForward = estimatedContentHeightDp > maxHeight.value + 1f
            val hasRenderedItems = candidateRows.isNotEmpty() || state.associationCandidates.isNotEmpty()
            val layoutMeasured = listState.layoutInfo.totalItemsCount > 0
            val canPageNext = when {
                state.candidatesLoading && !hasRenderedItems -> state.expectScrollForward
                layoutMeasured -> listState.canScrollForward
                hasRenderedItems -> estimatedCanScrollForward
                else -> false
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (matchKeyboard) 0.dp else 8.dp)
            ) {
                // ── 左栏：九键为音节拼音候选（输入/选择态）或 side_symbols（空闲态，
                // 连体键——首尾圆角、中间直角，对齐数字键盘左栏）+ 候选/单字切换（下）。
                // 条目 ≤4 均分填满；>4 最多显示 4 条、LazyColumn 滚动（对齐九键左栏）──
                if (matchKeyboard) {
                    SizedExpandedLeftRail(state, callbacks, railItems, keyBg, railKeyFg,
                        Modifier.width(leftWidth).fillMaxHeight().testTag("candidate-left-rail"))
                } else {
                Column(
                    modifier = Modifier.fillMaxHeight()
                        .width(leftRailWidth)
                        .testTag("candidate-left-rail")
                        .padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    var railListHeightPx by remember { mutableIntStateOf(0) }
                    val lockedChip = if (isPinyinRail && !state.choosingMergedLetter &&
                        !state.railLockedPinyin.isNullOrEmpty() &&
                        callbacks.onRailPinyinUndo != null) "‹ ${state.railLockedPinyin}" else null
                    val uniformPinyinSize = if (isPinyinRail) rememberUniformRailFontSize(
                        if (lockedChip != null) listOf(lockedChip) + railItems else railItems, 13.sp, leftRailWidth - 6.dp
                    ) else null
                    val totalRailItems = railItems.size + if (lockedChip != null) 1 else 0
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(3f)
                            .testTag("expanded-pinyin-options")
                            .onSizeChanged { railListHeightPx = it.height }
                    ) {
                        if (totalRailItems <= 4) {
                            if (lockedChip != null) {
                                CandidateRailSymbolKey(
                                    text = lockedChip,
                                    onClick = { callbacks.onRailPinyinUndo?.invoke() },
                                    onPress = { callbacks.onKeyPressDown?.invoke(lockedChip) },
                                    keyBg = keyBg,
                                    textColor = railKeyFg,
                                    modifier = Modifier.weight(1f),
                                    isFirst = true,
                                    isLast = railItems.isEmpty(),
                                    isSelected = true,
                                    accentColor = state.railAccentColor,
                                    isPinyin = true,
                                    uniformFontSize = uniformPinyinSize,
                                )
                                if (railItems.isNotEmpty()) {
                                    androidx.compose.material3.HorizontalDivider(color = railKeyFg.copy(alpha = 0.14f), thickness = 0.5.dp)
                                }
                            }
                            railItems.forEachIndexed { index, item ->
                                CandidateRailSymbolKey(
                                    text = item,
                                    onClick = {
                                        if (isPinyinRail) callbacks.onRailPinyinSelect?.invoke(index)
                                        else callbacks.onCommitText?.invoke(item)
                                    },
                                    onPress = { callbacks.onKeyPressDown?.invoke(if (isPinyinRail) item else "_symbol_cell") },
                                    keyBg = keyBg,
                                    textColor = railKeyFg,
                                    modifier = Modifier.weight(1f),
                                    isFirst = lockedChip == null && index == 0,
                                    isLast = index == railItems.lastIndex,
                                    isSelected = isPinyinRail && index == state.railSelectedPinyinIndex,
                                    usePillHighlight = false,
                                    accentColor = state.railAccentColor,
                                    isPinyin = isPinyinRail,
                                    approximate = isPinyinRail && state.railPinyinNear.getOrNull(index) == true,
                                    uniformFontSize = uniformPinyinSize,
                                )
                            }
                        } else {
                            // 每条高 = 列表区高/4（视口恰好显示 4 条），超出滚动查看
                            val itemHeightDp = with(LocalDensity.current) {
                                (railListHeightPx / 4).coerceAtLeast(1).toDp()
                            }
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                if (lockedChip != null) {
                                    item(key = "locked-pinyin-back") {
                                        Column {
                                            CandidateRailSymbolKey(
                                                text = lockedChip,
                                                onClick = { callbacks.onRailPinyinUndo?.invoke() },
                                                onPress = { callbacks.onKeyPressDown?.invoke(lockedChip) },
                                                keyBg = keyBg,
                                                textColor = railKeyFg,
                                                modifier = Modifier.height(itemHeightDp),
                                                isFirst = true,
                                                isLast = railItems.isEmpty(),
                                                isSelected = true,
                                                accentColor = state.railAccentColor,
                                                isPinyin = true,
                                                uniformFontSize = uniformPinyinSize,
                                            )
                                            if (railItems.isNotEmpty()) {
                                                androidx.compose.material3.HorizontalDivider(color = railKeyFg.copy(alpha = 0.14f), thickness = 0.5.dp)
                                            }
                                        }
                                    }
                                }
                                itemsIndexed(railItems) { index, item ->
                                    CandidateRailSymbolKey(
                                        text = item,
                                        onClick = {
                                            if (isPinyinRail) callbacks.onRailPinyinSelect?.invoke(index)
                                            else callbacks.onCommitText?.invoke(item)
                                        },
                                        onPress = { callbacks.onKeyPressDown?.invoke(if (isPinyinRail) item else "_symbol_cell") },
                                        keyBg = keyBg,
                                        textColor = railKeyFg,
                                        modifier = Modifier.height(itemHeightDp),
                                        isFirst = lockedChip == null && index == 0,
                                        isLast = index == railItems.lastIndex,
                                        isSelected = isPinyinRail && index == state.railSelectedPinyinIndex,
                                        usePillHighlight = false,
                                        accentColor = state.railAccentColor,
                                        isPinyin = isPinyinRail,
                                        approximate = isPinyinRail && state.railPinyinNear.getOrNull(index) == true,
                                        uniformFontSize = uniformPinyinSize,
                                    )
                                }
                            }
                        }
                    }
                    if (callbacks.onToggleSingleCharFilter == null) Spacer(Modifier.weight(1f)) else RailKey(
                        onClick = callbacks.onToggleSingleCharFilter,
                        keyBg = if (state.singleCharFilter) railKeyFg.copy(alpha = 0.28f) else (LocalFunctionKeyColors.current?.background ?: keyBg),
                        textColor = LocalFunctionKeyColors.current?.foreground ?: railKeyFg,
                        opacityScale = if (state.singleCharFilter) 0.28f else 1f,
                        modifier = Modifier.weight(1f).testTag("expanded-filter-key")
                    ) {
                        // 写的是点了以后去哪（用户 10-23）：平时「单字」，筛选中（高亮底色）「候选」回到全部
                        Text(
                            text = if (state.singleCharFilter) "候选" else "单字",
                            color = LocalFunctionKeyColors.current?.foreground ?: railKeyFg,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(1.dp)
                        .background(dividerColor)
                )
                Spacer(modifier = Modifier.width(8.dp))

                }
                // ── 中间：候选行分组列表（LazyColumn 只渲染可见行），联想词在末尾
                // 随内容一并滚动 ──
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize()
                            .candidateStrokeGesture(state.strokeInputActive, { state.onStroke?.invoke(it) },
                                { state.onStrokeDrawing?.invoke(it) }, { state.onStrokeInk?.invoke(it) })
                            .onSizeChanged { viewportHeightPx = it.height }
                            .testTag("expanded-candidates"),
                        state = listState,
                        userScrollEnabled = !state.strokeInputActive,
                        flingBehavior = rememberCandidateFlingBehavior(),
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        itemsIndexed(
                            candidateRows,
                            // Reflow changes row membership; do not reuse a cached row by its first word alone.
                            key = { _, row -> row.joinToString(",") { it.globalIndex.toString() } },
                            contentType = { _, _ -> "candidateRow" }
                        ) { rowIndex, row ->
                            val showTopDivider = rowIndex > 0 &&
                                (wrappedLongRows.getOrElse(rowIndex) { false } ||
                                    wrappedLongRows.getOrElse(rowIndex - 1) { false })
                            Column(Modifier.fillMaxWidth()) {
                                if (showTopDivider) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp)
                                            .height(1.dp)
                                            .background(dividerColor)
                                            .testTag("expanded-long-candidate-divider:$rowIndex")
                                    )
                                }
                                // 估算只负责惰性分组；最终按真实文字宽度分配空间，长短词不会等分挤压。
                                FlexRow(Modifier.fillMaxWidth(), horizontalSpacing = 6.dp, verticalSpacing = 0.dp) {
                                    row.forEachIndexed { colIndex, entry ->
                                        if (colIndex > 0) FlexRowDivider(dividerColor)
                                        val diffIndices = if (diffHighlightVisible && entry.globalIndex > 0) {
                                            alternativeSentenceDiffIndices(entry.text, primaryCandidateText)
                                        } else emptyList()
                                        CandidatePageItem(
                                            entry = entry,
                                            textSizeSp = candidateTextSize,
                                            showComment = showComments,
                                            onClick = { callbacks.onCandidateSelect(entry) },
                                            onLongClick = { callbacks.onCandidateLongPress?.invoke(entry) },
                                            textColor = state.textColor,
                                            diffIndices = diffIndices,
                                            diffAccentColor = diffAccentColor,
                                            modifier = Modifier.testTag("expanded-candidate:${entry.globalIndex}")
                                        )
                                    }
                                }
                            }
                        }

                        if (state.associationCandidates.isNotEmpty()) {
                            // 联想可能先于首批拼音候选到达。它是页脚，不能让列表跟着它移到末尾。
                            item(contentType = "associations") {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    // 分隔线只隔开上面的打字候选；纯联想（上屏后展开）时上面没东西，不画这条线。
                                    if (candidateRows.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(1.dp)
                                                .background(dividerColor)
                                                .testTag("expanded-association-divider")
                                        )
                                    }
                                    FlexRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalSpacing = 6.dp,
                                        verticalSpacing = 6.dp
                                    ) {
                                        state.associationCandidates.forEachIndexed { index, candidate ->
                                            if (index > 0) FlexRowDivider(dividerColor)
                                            androidx.compose.runtime.key(index, candidate) {
                                                CandidatePageItem(
                                                    entry = CandidateEntry(text = candidate),
                                                    textSizeSp = candidateTextSize,
                                                    onClick = { callbacks.onAssociationSelect?.invoke(index) },
                                                    onLongClick = callbacks.onAssociationLongPress?.let { action -> { action(index) } },
                                                    textColor = state.textColor
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                }

                Spacer(modifier = Modifier.width(if (matchKeyboard) 0.dp else 8.dp))

                // ── 右栏：退格 / 上一页 / 下一页 / 回车 ──
                // Typing layouts reuse their four row cells and visual spacing, including tall keyboards.
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(rightWidth)
                        .testTag("candidate-right-rail")
                        .padding(vertical = if (matchKeyboard) 0.dp else 6.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = if (matchKeyboard) Arrangement.spacedBy(0.dp) else if (compactRail) Arrangement.spacedBy(4.dp)
                        else Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
                ) {
                    val railKeyModifier = if (compactRail) Modifier.weight(1f) else Modifier.size(46.dp)
                    CompositionLocalProvider(
                        LocalKeyCornerRadius provides if (matchKeyboard) LocalKeyCornerRadius.current else KeyShapes.current.radius(14.dp),
                        LocalKeyVisualPadding provides if (matchKeyboard) LocalKeyVisualPadding.current else PaddingValues(0.dp),
                        LocalKeyboardKeyVisualMetrics provides if (matchKeyboard) LocalKeyboardKeyVisualMetrics.current else KeyVisualMetrics.Unspecified,
                        LocalKeyboardKeyContentScale provides if (matchKeyboard) LocalKeyboardKeyContentScale.current else 1f,
                    ) {
                        val parentDeleteDrag = LocalDeleteDrag.current
                        val clearStrokes = callbacks.onClearStrokeFilter
                        val deleteDrag = if (clearStrokes != null) ({ strokeFilterDeleteDrag(clearStrokes) }) else parentDeleteDrag
                        CompositionLocalProvider(LocalDeleteDrag provides deleteDrag) {
                        SwipeableIconKeyButton(
                            icon = rememberVectorPainter(Icons.AutoMirrored.Filled.Backspace),
                            onClick = { callbacks.onDelete?.invoke() },
                            onLongClick = callbacks.onDelete,
                            onPress = { callbacks.onKeyPressDown?.invoke("delete") },
                            onRelease = { callbacks.onKeyRelease?.invoke("delete") },
                            onSwipe = clearStrokes ?: callbacks.onClearComposition,
                            onSwipeUp = clearStrokes ?: callbacks.onClear,
                            onSwipeDown = clearStrokes ?: callbacks.onUndoClear,
                            distanceDelete = true,
                            followSymbolSwipeDirection = true,
                            upFeedback = KeyFlickFeedback.DELETE,
                            swipeUpLabel = if (clearStrokes != null) "清除笔画" else "清空",
                            downFeedback = if (clearStrokes != null) KeyFlickFeedback.DELETE else KeyFlickFeedback.UNDO,
                            swipeDownLabel = if (clearStrokes != null) "清除笔画" else "撤回",
                            backgroundColor = LocalFunctionKeyColors.current?.background ?: keyBg,
                            iconColor = LocalFunctionKeyColors.current?.foreground ?: railKeyFg,
                            modifier = railKeyModifier.then(if (deleteWidth != null) Modifier.width(deleteWidth)
                                .offset(x = -(qwerty?.deleteEndInsetDp ?: 0f).dp) else Modifier)
                                .semantics { contentDescription = "退格" }
                                .testTag("expanded-delete-key"),
                            shadowEnabled = state.shadowEnabled,
                            shadowElevation = state.shadowElevation,
                            shadowShapeRadius = state.shadowShapeRadius,
                            visualPadding = if (matchKeyboard) null else PaddingValues(0.dp),
                        )
                        }
                        CandidatePagingButton(
                            onClick = { onHapticFeedback?.invoke(); scrollPage(-1) },
                            enabled = listState.canScrollBackward,
                            previous = true, keyBg = keyBg, foreground = railKeyFg, matchKeyboard = matchKeyboard,
                            modifier = railKeyModifier.testTag("expanded-page-previous"),
                        )
                        CandidatePagingButton(
                            onClick = { onHapticFeedback?.invoke(); scrollPage(1) },
                            enabled = canPageNext,
                            previous = false, keyBg = keyBg, foreground = railKeyFg, matchKeyboard = matchKeyboard,
                            modifier = railKeyModifier.testTag("expanded-page-next"),
                        )
                        ActionKeyButton(
                            text = state.enterKeyText,
                            onClick = { callbacks.onEnter?.invoke() },
                            backgroundColor = keyBg,
                            textColor = railKeyFg,
                            modifier = railKeyModifier.then(if (enterWidth != null) Modifier.width(enterWidth) else Modifier)
                                .testTag("expanded-enter-key"),
                            onPress = { callbacks.onKeyPressDown?.invoke("enter") },
                            onRelease = { callbacks.onKeyRelease?.invoke("enter") },
                            shadowEnabled = state.shadowEnabled,
                            shadowElevation = state.shadowElevation,
                            shadowShapeRadius = state.shadowShapeRadius,
                        )
                    }
                }
            }

        }
        Spacer(Modifier.height(state.bottomPaddingDp.dp))
    }
}

/**
 * 候选条目：候选词与拼音注释拼进同一文本（注释用次级色 + 注释字体），
 * 与候选栏共用用户字号；比一整行还长的候选折成多行，全文都能看到（用户 10-23）。
 * 主候选与联想都按真实文字宽度流式排布，余量均分给条目。
 */
@Composable
private fun CandidatePageItem(
    entry: CandidateEntry,
    onClick: () -> Unit,
    textColor: Color,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    showComment: Boolean = false,
    textSizeSp: Int = 18,
    diffIndices: List<Int> = emptyList(),
    diffAccentColor: Color = Color(0xFF1A73E8),
) {
    val displayComment = if (showComment) entry.comment.replace("~", "") else ""
    val annotated = remember(entry.text, displayComment, textColor, textSizeSp, diffIndices, diffAccentColor) {
        buildAnnotatedString {
            val shown = com.kingzcheung.xime.settings.PhraseLineBreaks.shown(entry.text)
            withStyle(
                SpanStyle(
                    color = textColor,
                    fontSize = textSizeSp.sp,
                    fontFamily = AppFonts.candidateFontFamily
                )
            ) {
                append(shown)
            }
            if (diffIndices.isNotEmpty() && shown.length == entry.text.length) {
                val diffStyle = SpanStyle(
                    color = diffAccentColor,
                    fontWeight = FontWeight.Medium,
                )
                diffIndices.forEach { pos ->
                    if (pos in shown.indices) addStyle(diffStyle, pos, pos + 1)
                }
            }
            if (displayComment.isNotEmpty()) {
                withStyle(
                    SpanStyle(
                        color = textColor.copy(alpha = 0.5f),
                        fontSize = (textSizeSp * ExpandedCandidatePager.COMMENT_SIZE_RATIO).sp,
                        fontFamily = AppFonts.commentFontFamily
                    )
                ) {
                    append(" ")
                    append(displayComment)
                }
            }
        }
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (isPressed) textColor.copy(alpha = 0.12f) else Color.Transparent)
            .tolerantClick(
                showRipple = false,
                interactionSource = interactionSource,
                longPressTimeoutMillis = CANDIDATE_LONG_PRESS_TIMEOUT_MS,
                onLongClick = onLongClick,
                onClick = onClick
            )
            .padding(horizontal = 4.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        val pageTypo = com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig.current.activeTypography()
        val pageMono = AppFonts.candidateFontIsColor && pageTypo.overrideColorFont
        BasicText(
            text = annotated,
            modifier = Modifier.colorFontTint(textColor, pageMono),
            style = TextStyle(fontWeight = FontWeight.Normal, lineHeight = 25.sp,
                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)).withInputTextLocale(),
        )
    }
}

/**
 * 简化 flexbox 行布局：条目先按内容宽度贪心分行（放不下自动换行），再把每行
 * 剩余宽度均分给该行所有条目拉宽，保证每行两端饱满、行尾不留空白。
 * content 中的 [FlexRowDivider] 子项被摆放在其前条目与下一条目的间隙正中，
 * 行尾条目后的分隔线不绘制。
 */
@Composable
private fun FlexRow(
    modifier: Modifier = Modifier,
    horizontalSpacing: Dp = 0.dp,
    verticalSpacing: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        when {
            measurables.isEmpty() -> layout(0, 0) {}
            constraints.maxWidth == Constraints.Infinity -> {
                // 无界宽度兜底：条目按自然尺寸线性排列，不做分行拉伸，跳过分隔线
                val items = measurables.filter { it.layoutId != FLEX_ROW_DIVIDER_ID }
                val placeables = items.map { it.measure(constraints) }
                layout(placeables.sumOf { it.width }, placeables.maxOf { it.height }) {
                    var x = 0
                    placeables.forEach { p ->
                        p.placeRelative(x, 0)
                        x += p.width
                    }
                }
            }
            else -> {
                val hSpace = horizontalSpacing.roundToPx()
                val vSpace = verticalSpacing.roundToPx()
                val maxWidth = constraints.maxWidth
                val perfT0 = android.os.SystemClock.elapsedRealtime()

                // 解析子项：条目 + 条目间分隔线（分隔线归属其前条目）
                val itemMeasurables = mutableListOf<Measurable>()
                val dividerOf = HashMap<Int, Measurable>()
                measurables.forEach { m ->
                    if (m.layoutId == FLEX_ROW_DIVIDER_ID) {
                        if (itemMeasurables.isNotEmpty()) dividerOf[itemMeasurables.lastIndex] = m
                    } else {
                        itemMeasurables.add(m)
                    }
                }

                // 第一遍：条目按完整单行宽度贪心分行（同一 Measurable 只允许 measure
                // 一次，探尺寸必须走 intrinsic；须用 maxIntrinsicWidth —— min 对中文
                // 返回约一字宽，会导致分行过多、条目被压出省略号）
                val naturalWidths = itemMeasurables.map { it.maxIntrinsicWidth(Constraints.Infinity) }
                val rows = mutableListOf<MutableList<Int>>()
                var current = mutableListOf<Int>()
                var currentWidth = 0
                naturalWidths.forEachIndexed { index, w ->
                    val nextWidth = if (current.isEmpty()) w else currentWidth + hSpace + w
                    if (current.isNotEmpty() && nextWidth > maxWidth) {
                        rows.add(current)
                        current = mutableListOf()
                        currentWidth = 0
                    }
                    current.add(index)
                    currentWidth = if (current.size == 1) w else currentWidth + hSpace + w
                }
                if (current.isNotEmpty()) rows.add(current)

                // 第二遍：按行测量条目（行内剩余宽度均分拉宽，余数摊给前几项凑满整行）
                // 与行内条目间竖线（约 60% 行高，居中），每个子项仅 measure 一次
                val rowPlacements = mutableListOf<List<Triple<Placeable, Int, Int>>>()
                val rowHeights = mutableListOf<Int>()
                rows.forEach { row ->
                    val naturalSum = row.sumOf { naturalWidths[it] } + hSpace * (row.size - 1)
                    val extra = (maxWidth - naturalSum).coerceAtLeast(0)
                    val per = extra / row.size
                    val remainder = extra % row.size
                    val measured = row.mapIndexed { i, itemIdx ->
                        val w = (naturalWidths[itemIdx] + per + if (i < remainder) 1 else 0)
                            .coerceAtMost(maxWidth)
                        itemIdx to itemMeasurables[itemIdx].measure(
                            Constraints(
                                minWidth = w,
                                maxWidth = w,
                                minHeight = 0,
                                maxHeight = constraints.maxHeight
                            )
                        )
                    }
                    val rowHeight = measured.maxOf { it.second.height }
                    val entries = mutableListOf<Triple<Placeable, Int, Int>>()
                    var x = 0
                    measured.forEachIndexed { i, (itemIdx, p) ->
                        entries.add(Triple(p, x, (rowHeight - p.height) / 2))
                        x += p.width
                        // 行内非末尾条目之后摆放竖分隔线（行尾条目后的线不绘制）
                        if (i < measured.lastIndex) {
                            dividerOf[itemIdx]?.let { div ->
                                val divHeight = (rowHeight * 0.6f).toInt().coerceAtLeast(1)
                                val divPlaceable = div.measure(
                                    Constraints(minHeight = divHeight, maxHeight = divHeight)
                                )
                                entries.add(
                                    Triple(
                                        divPlaceable,
                                        x + (hSpace - divPlaceable.width) / 2,
                                        (rowHeight - divHeight) / 2
                                    )
                                )
                            }
                        }
                        x += hSpace
                    }
                    rowPlacements.add(entries)
                    rowHeights.add(rowHeight)
                }

                val totalHeight = rowHeights.sum() +
                    vSpace * (rowHeights.size - 1).coerceAtLeast(0)
                if (debugPerfLogging) {
                    val cost = android.os.SystemClock.elapsedRealtime() - perfT0
                    if (cost > 3) {
                        android.util.Log.d(
                            "CandidatePerf",
                            "FlexRow measure: items=${itemMeasurables.size} rows=${rows.size} cost=${cost}ms"
                        )
                    }
                }
                layout(maxWidth, totalHeight) {
                    var y = 0
                    rowPlacements.forEachIndexed { ri, entries ->
                        entries.forEach { (p, x, entryY) -> p.placeRelative(x, y + entryY) }
                        y += rowHeights[ri] + vSpace
                    }
                }
            }
        }
    }
}

/** FlexRow 条目间竖分隔线的 layoutId 标记。 */
private const val FLEX_ROW_DIVIDER_ID = "flex_row_divider"

/**
 * FlexRow 条目间竖分隔线：宽度 1dp，高度由 FlexRow 按行高的 60% 指定；
 * 位于行尾条目之后时不会被绘制。调用处约定插在每个条目之前（首个条目前不插）。
 */
@Composable
private fun FlexRowDivider(color: Color) {
    Box(
        modifier = Modifier
            .layoutId(FLEX_ROW_DIVIDER_ID)
            .width(1.dp)
            .background(color)
    )
}

/**
 * 左栏连体符号键（样式对齐数字键盘 NumberSymbolKey）：同一列内首条目上圆角、
 * 末条目下圆角、中间直角——整列背景连成一体；按压背景加深（0.7 透明度）。
 * [isSelected] 时渲染选中胶囊（对齐九键 CandidateItem 的 accentColor 高亮），
 * [isPinyin] 用拼音字号（13sp，对齐九键左栏），否则符号字号 16sp。
 */
@Composable
private fun CandidateRailSymbolKey(
    text: String,
    onClick: () -> Unit,
    keyBg: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    onPress: (() -> Unit)? = null,
    isFirst: Boolean = false,
    isLast: Boolean = false,
    isSelected: Boolean = false,
    usePillHighlight: Boolean = true,
    accentColor: Color = Color.Unspecified,
    isPinyin: Boolean = false,
    approximate: Boolean = false,
    uniformFontSize: androidx.compose.ui.unit.TextUnit? = null,
) {
    val cornerRadius = LocalKeyCornerRadius.current
    val shape = RoundedCornerShape(
        topStart = if (isFirst) cornerRadius else 0.dp,
        topEnd = if (isFirst) cornerRadius else 0.dp,
        bottomStart = if (isLast) cornerRadius else 0.dp,
        bottomEnd = if (isLast) cornerRadius else 0.dp
    )
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pillColor = if (accentColor == Color.Unspecified) textColor else accentColor
    val pressedVisual = isPressed || (isSelected && !usePillHighlight)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick { onClick(); true }
            }
            .clip(shape)
            .background(frostedKeyColor(
                keyBg, textColor, LocalKeyboardInputPreferences.current.frostedGlass,
                legacyStateColor = if (pressedVisual) keyBg.copy(alpha = 0.7f) else keyBg,
                pressed = pressedVisual,
            ))
            .tolerantClick(
                showRipple = false,
                interactionSource = interactionSource,
                onPress = onPress,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        // 读音整列共用统一字号（按最宽项计算）；锁定返回项与普通选中项统一铺满整格宽，避免包字小胶囊随音节长短忽宽忽窄。
        val isLockedStyle = isSelected && usePillHighlight
        val isDarkBg = isDarkKeyBackground(keyBg, textColor)
        val cellFill = if (isLockedStyle) candidateHighlightFill(pillColor, isDarkBg) else Color.Transparent
        BoxWithConstraints(
            modifier = if (isLockedStyle) Modifier.fillMaxSize().background(cellFill) else Modifier,
            contentAlignment = Alignment.Center,
        ) {
            val meaning = if (approximate) Modifier.semantics { contentDescription = "相近读音 $text" } else Modifier
            val railWidth = maxWidth
            val targetSize = uniformFontSize ?: if (isPinyin) 13.sp else 16.sp
            val fitCap = if (isPinyin) railWidth - 6.dp else null
            val labelColor = when {
                isSelected -> pillColor
                approximate -> approximateRailColor(textColor)
                else -> textColor
            }
            FittedRailText(text, labelColor,
                targetSize, if (isSelected) FontWeight.Medium else FontWeight.Normal, approximate, fitCap, meaning)
        }
    }
}

/** 右栏实体按键：圆角方块、按压加深（enabled=false 时淡化）。等分栏高由调用方传 weight。 */
@Composable
private fun RailKey(
    onClick: () -> Unit,
    keyBg: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    opacityScale: Float = 1f,
    cornerRadius: Dp = 14.dp,
    visualPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (enabled) onClick { onClick(); true } else disabled()
            }
            .tolerantClick(
                enabled = enabled, showRipple = false,
                interactionSource = interactionSource, onClick = onClick,
            )
            .padding(visualPadding)
            .clip(RoundedCornerShape(KeyShapes.current.radius(cornerRadius)))
            .background(frostedKeyColor(
                keyBg, textColor, LocalKeyboardInputPreferences.current.frostedGlass,
                legacyStateColor = when {
                    !enabled -> keyBg.copy(alpha = 0.4f)
                    isPressed -> keyBg.copy(alpha = 0.7f)
                    else -> keyBg
                },
                pressed = isPressed,
                opacityScale = opacityScale * if (enabled) 1f else 0.4f,
            ))
            .visualMaterial(VisualStyles.current, cornerRadius),
        contentAlignment = Alignment.Center,
        content = content
    )
}

/** 原始上下翻页方块，底色沿用当前主题。 */
@Composable
private fun CandidatePagingButton(
    onClick: () -> Unit, enabled: Boolean, previous: Boolean, keyBg: Color, foreground: Color,
    modifier: Modifier,
    matchKeyboard: Boolean = false,
) {
    if (matchKeyboard) {
        BoxWithConstraints(modifier.semantics(mergeDescendants = true) { if (!enabled) disabled() }) {
            val padding = scaledKeyVisualPadding()
            val capHeight = (maxHeight - padding.calculateTopPadding() - padding.calculateBottomPadding()).coerceAtLeast(0.dp)
            val radius = LocalKeyCornerRadius.current
            val iconSize = keyIconSizeDp(maxWidth.value, capHeight.value, 20f).dp
            RailKey(onClick, keyBg, foreground, Modifier.fillMaxSize(), enabled,
                cornerRadius = radius, visualPadding = padding) {
                Icon(if (previous) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (previous) "上一页" else "下一页",
                    tint = foreground.copy(alpha = if (enabled) 1f else .3f),
                    modifier = Modifier.size(iconSize))
            }
        }
        return
    }
    RailKey(onClick, keyBg, foreground, modifier, enabled) {
        Icon(if (previous) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = if (previous) "上一页" else "下一页",
            tint = foreground.copy(alpha = if (enabled) 1f else .3f), modifier = Modifier.size(20.dp))
    }
}

/** Same three-row list and bottom key cell as the underlying typing layout. */
@Composable
private fun SizedExpandedLeftRail(state: CandidatePageState, callbacks: CandidatePageCallbacks,
    items: List<String>, keyBg: Color, railKeyFg: Color, modifier: Modifier) {
    Column(modifier) {
        BoxWithConstraints(Modifier.weight(3f).fillMaxWidth().padding(scaledKeyVisualPadding())
            .clip(RoundedCornerShape(LocalKeyCornerRadius.current))
            .background(frostedKeyColor(keyBg, railKeyFg, LocalKeyboardInputPreferences.current.frostedGlass))) {
            val metrics = t9CandidateMetrics(maxWidth.value, maxHeight.value, LocalDensity.current.fontScale,
                rememberCandidateTextSize().toFloat(), keyContentScale(maxWidth.value, maxHeight.value / 4f))
            val sample = androidx.compose.ui.text.rememberTextMeasurer().measure(if (state.choosingMergedLetter) "W" else "shuang",
                TextStyle(fontSize = metrics.fontSizeSp.sp, fontFamily = AppFonts.candidateFontFamily),
                maxLines = 1, softWrap = false)
            val textWidth = with(LocalDensity.current) { (maxWidth - 8.dp).toPx() }.coerceAtLeast(1f)
            val font = (metrics.fontSizeSp * minOf(1f, textWidth / sample.size.width.coerceAtLeast(1))).sp
            val rowHeight = if (state.choosingMergedLetter && items.isNotEmpty()) maxHeight / items.size else metrics.rowHeightDp.dp
            // 读音整列共用统一字号（按常见 4 字母音节封顶，不因个别 6 字母音节拖小整列）。
            val pinyin = state.railPinyinOptions.isNotEmpty() && !state.choosingMergedLetter
            val lockedChip = if (pinyin && !state.railLockedPinyin.isNullOrEmpty() &&
                callbacks.onRailPinyinUndo != null) "‹ ${state.railLockedPinyin}" else null
            val pinyinFont = if (pinyin) rememberUniformRailFontSize(
                if (lockedChip != null) listOf(lockedChip) + items else items, metrics.pinyinFontSizeSp.sp, maxWidth - 6.dp
            ) else font
            LazyColumn(Modifier.fillMaxSize().testTag("expanded-pinyin-options")) {
                if (lockedChip != null) {
                    item(key = "locked-pinyin-back") {
                        Column {
                            T9CandidateItem(text = lockedChip, onClick = {
                                callbacks.onRailPinyinUndo?.invoke()
                            }, onPress = { callbacks.onKeyPressDown?.invoke(lockedChip) }, textColor = railKeyFg,
                                backgroundColor = keyBg, accentColor = state.railAccentColor,
                                fontSize = pinyinFont, isSelected = true, preserveWidth = true, fitWidth = true,
                                modifier = Modifier.fillMaxWidth().height(rowHeight))
                            if (items.isNotEmpty()) {
                                androidx.compose.material3.HorizontalDivider(color = railKeyFg.copy(alpha = 0.14f), thickness = 0.5.dp)
                            }
                        }
                    }
                }
                itemsIndexed(items) { index, item ->
                    T9CandidateItem(text = item, onClick = {
                        if (state.railPinyinOptions.isNotEmpty()) callbacks.onRailPinyinSelect?.invoke(index)
                        else callbacks.onCommitText?.invoke(item)
                    }, onPress = { callbacks.onKeyPressDown?.invoke(if (state.railPinyinOptions.isNotEmpty()) item else "_symbol_cell") }, textColor = railKeyFg,
                        backgroundColor = keyBg, accentColor = state.railAccentColor,
                        fontSize = if (pinyin) pinyinFont else font,
                        isSelected = index == state.railSelectedPinyinIndex,
                        usePillHighlight = false,
                        approximate = state.railPinyinNear.getOrNull(index) == true, fitWidth = pinyin,
                        modifier = Modifier.fillMaxWidth().height(rowHeight))
                }
            }
        }
        if (callbacks.onToggleSingleCharFilter == null) Spacer(Modifier.weight(1f)) else KeyButton(
            text = if (state.singleCharFilter) "候选" else "单字", onClick = callbacks.onToggleSingleCharFilter,
            backgroundColor = LocalFunctionKeyColors.current?.background ?: keyBg,
            textColor = LocalFunctionKeyColors.current?.foreground ?: railKeyFg,
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("expanded-filter-key"), shadowEnabled = false)
    }
}
