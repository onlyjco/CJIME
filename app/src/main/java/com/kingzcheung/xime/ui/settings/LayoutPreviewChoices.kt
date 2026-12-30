package com.kingzcheung.xime.ui.settings

import android.graphics.Paint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import com.kingzcheung.xime.ui.common.wheelScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.kingzcheung.xime.settings.*
import com.kingzcheung.xime.ui.keyboard.japaneseKanaKeys
import com.kingzcheung.xime.ui.keyboard.letterKeyboardFrame
import com.kingzcheung.xime.ui.keyboard.letterKeySpan
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import com.kingzcheung.xime.ui.theme.liquidGlassEdge
import kotlin.math.roundToInt

/** 布局、方案两行卡片的横向位置。 */
internal class ChoiceRowScroll(val list: LazyListState)

/**
 * 纯函数：判断选中卡片是否需要横向滚动（避免全都在视口内时点第 2 张卡片仍跳动左对齐）。
 * 返回：
 * - `null`：已完整可见或视口未测量，不滚动；
 * - 正数：向右滚 `delta` 像素使其右边缘刚对齐视口；
 * - `Int.MIN_VALUE`：需 `scrollToItem(selectedIndex)`。
 */
internal fun choiceRowScrollPlan(
    selectedIndex: Int,
    viewportStart: Int,
    viewportEnd: Int,
    visibleItemOffset: Int?,
    visibleItemSize: Int?,
): Int? {
    if (selectedIndex < 0 || viewportEnd <= viewportStart) return null
    if (visibleItemOffset != null && visibleItemSize != null) {
        if (visibleItemOffset >= viewportStart && visibleItemOffset + visibleItemSize <= viewportEnd) return null
        if (visibleItemOffset < viewportStart) return Int.MIN_VALUE
        return visibleItemOffset + visibleItemSize - viewportEnd
    }
    return Int.MIN_VALUE
}

@Composable
internal fun rememberChoiceRowScroll(selectedIndex: Int, items: Any?): ChoiceRowScroll {
    // 只有选中项靠后（>= 3）时才从该位置起步，避免 2~3 张一屏放得下却把第 0 张顶出左边界。
    val list = rememberLazyListState(initialFirstVisibleItemIndex = if (selectedIndex >= 3) selectedIndex else 0)
    val scroll = remember(list) { ChoiceRowScroll(list) }
    LaunchedEffect(selectedIndex, items) {
        if (selectedIndex < 0) return@LaunchedEffect
        val info = list.layoutInfo
        if (info.visibleItemsInfo.isEmpty()) return@LaunchedEffect
        val target = info.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
        when (val plan = choiceRowScrollPlan(selectedIndex, info.viewportStartOffset, info.viewportEndOffset, target?.offset, target?.size)) {
            null -> Unit
            Int.MIN_VALUE -> list.scrollToItem(selectedIndex)
            else -> list.scrollBy(plan.toFloat())
        }
    }
    return scroll
}

internal val ChoiceRowSpacing = 6.dp

/** A view of the layout data, never a second keyboard or an engine session. */
@Composable
internal fun LayoutPreviewChoices(
    layouts: List<InputLayout>, language: InputLanguage, selectedId: String?, tag: String,
    containerColor: Color, contentColor: Color, accentColor: Color,
    modifier: Modifier = Modifier, itemTagPrefix: String = "$tag:option:",
    previewHeightLimit: Dp = 80.dp,
    rowHeight: Dp? = null,
    onManage: (() -> Unit)? = null,
    /** 没有当前方案的布局：标灰，仍可点（点了换方案，由调用方提示）。 */
    unavailableIds: Set<String> = emptySet(),
    /** 已安装但未启用的布局：半透明展示并标「未启用」或「+」，点按由调用方引导启用。 */
    disabledIds: Set<String> = emptySet(),
    /** 行头管理模式（仅设置页传入）：显示行头「布局 / 管理↔完成」，与方案行完全同构。 */
    editMode: Boolean = false,
    onToggleEditMode: (() -> Unit)? = null,
    /** 可在编辑态点击右上角 × 关闭的布局 ID。 */
    removableIds: Set<String> = emptySet(),
    onRemove: ((String) -> Unit)? = null,
    /** 折叠的未启用数量与原地展开/收起回调。 */
    hiddenDisabledCount: Int = 0,
    disabledExpanded: Boolean = false,
    onToggleDisabledExpanded: (() -> Unit)? = null,
    /** 编辑态下不可直接关闭但被点按时（如含多个启用方案的 26 键）回调提示。 */
    onRemoveBlocked: ((String) -> Unit)? = null,
    onSelect: (String) -> Unit,
) {
    val revision by KeysConfigHelper.configVersion.collectAsState()
    val inputPrefs = rememberKeyboardInputPreferences()
    val evenMergedKeys = inputPrefs.evenMergedKeys
    val zhuyinStaggeredLayout = inputPrefs.zhuyinStaggeredLayout
    val scroll = rememberChoiceRowScroll(layouts.indexOfFirst { it.id == selectedId }, layouts)
    val list = scroll.list
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val showHeaderBar = rowHeight == null && onToggleEditMode != null
    val hasTrailingAction = onManage != null
    Column(modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(if (showHeaderBar) 6.dp else 0.dp)) {
        if (showHeaderBar) {
            ChoiceSectionHeader(
                title = "布局",
                editMode = editMode,
                editTag = "$tag:edit",
                onToggleEditMode = onToggleEditMode,
                contentColor = contentColor,
                accentColor = accentColor,
                hiddenDisabledCount = hiddenDisabledCount,
                disabledExpanded = disabledExpanded,
                disabledToggleTag = "$tag:toggle-disabled",
                onToggleDisabledExpanded = onToggleDisabledExpanded,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!showHeaderBar) {
                Text(if (rowHeight != null) "布\n局" else "布局",
                    Modifier.then(if (rowHeight != null) Modifier.align(Alignment.CenterVertically) else Modifier.padding(top = 3.dp)),
                    color = contentColor.copy(alpha = .75f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium, maxLines = if (rowHeight != null) 2 else 1)
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                val (distributedWidth, managementWidth) = profileCardWidths(maxWidth, layouts.size, hasTrailingAction, fontScale)
                val fixedSlotWidth = ((maxWidth - ChoiceRowSpacing * 2) / 3).coerceAtLeast(minOf(82.dp * fontScale, maxWidth))
                // 设置页（showHeaderBar）固定按 3 槽计算宽高，避免只有 26 键时点「管理」展开后卡片突然收窄跳动。
                val width = when {
                    rowHeight == null && showHeaderBar -> fixedSlotWidth
                    rowHeight == null -> distributedWidth
                    else -> {
                        val labelHeight = with(LocalDensity.current) { MaterialTheme.typography.labelLarge.lineHeight.toDp() } + 4.dp
                        val preview = (rowHeight - labelHeight - 1.dp).coerceAtLeast(24.dp)
                        (((preview.value - 8f) * 2.15f + 8f).roundToInt().dp)
                            .coerceIn(minOf(112.dp * fontScale, maxWidth), maxWidth)
                    }
                }
                // In a short IME the scheme row must remain visible too. Shrink only
                // the miniature, never the name or the scheme's touch target.
                val labelHeight = with(LocalDensity.current) { MaterialTheme.typography.labelLarge.lineHeight.toDp() } + 4.dp
                val previewHeight = when {
                    rowHeight != null -> (rowHeight - labelHeight - 1.dp).coerceAtLeast(24.dp)
                    showHeaderBar -> (fixedSlotWidth * .42f).coerceIn(32.dp, previewHeightLimit.coerceAtLeast(32.dp))
                    else -> (distributedWidth * .42f).coerceIn(32.dp, previewHeightLimit.coerceAtLeast(32.dp))
                }
                val actionWidth = if (rowHeight == null) {
                    if (showHeaderBar) width else managementWidth
                } else {
                    minOf(managementWidth, (width * .72f).coerceAtLeast(minOf(92.dp * fontScale, maxWidth)))
                }
                LazyRow(
                    Modifier.fillMaxWidth().wheelScroll(list).testTag("$tag:list"),
                    state = list,
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ChoiceRowSpacing),
                ) {
                    items(layouts, key = { it.id }) { layout ->
                        val chosen = layout.id == selectedId
                        val isDisabled = layout.id in disabledIds
                        val canRemove = editMode && !isDisabled && layout.id in removableIds && onRemove != null
                        val badge = when {
                            isDisabled -> ChoiceCardBadge.ADD
                            canRemove -> ChoiceCardBadge.REMOVE
                            editMode && chosen -> ChoiceCardBadge.IN_USE
                            chosen -> ChoiceCardBadge.SELECTED
                            else -> ChoiceCardBadge.NONE
                        }
                        val cardClick: () -> Unit = when {
                            canRemove -> ({ onRemove.invoke(layout.id) })
                            editMode && !isDisabled && !chosen -> ({ onRemoveBlocked?.invoke(layout.id) })
                            editMode && chosen -> ({})
                            else -> ({ onSelect(layout.id) })
                        }
                        // Custom layouts are observable; do not cache their rows across an edit.
                        val rows = previewRows(layout, language, revision, zhuyinStaggeredLayout)
                        val custom = CustomKeyboardLayouts.find(layout.id)?.takeIf { it.widths.isNotEmpty() }
                        val widthOf = custom?.let { l -> { key: String -> l.widthOf(key) } }
                        PreviewChoiceCard(layout.displayName, chosen, width, previewHeight,
                            containerColor, contentColor, accentColor, "$itemTagPrefix${layout.id}", cardClick,
                            unavailable = layout.id in unavailableIds,
                            disabled = isDisabled,
                            badge = badge,
                            editMode = editMode) {
                                    if (rows.isEmpty()) Icon(Icons.Outlined.Keyboard, "${layout.displayName}布局", tint = contentColor)
                                    else MiniatureKeyboard(rows, layout.kind in setOf(LayoutKind.ALPHABETIC, LayoutKind.MERGED, LayoutKind.ZHUYIN),
                                        contentColor, Modifier.testTag("layout-preview:${layout.id}"), fillKeys = !containerColor.isNearBlack(),
                                        equalMergedKeys = layout.kind == LayoutKind.MERGED && CustomKeyboardLayouts.find(layout.id) == null,
                                        evenMergedKeys = evenMergedKeys && CustomKeyboardLayouts.find(layout.id) != null,
                                        widthOf = widthOf)
                        }
                    }
                    if (onManage != null) item(key = "layout-management") {
                        PreviewChoiceCard("布局管理", false, actionWidth, previewHeight, containerColor, contentColor,
                            accentColor, "profile-layout-management", onManage, isAction = true) {
                            Icon(Icons.Outlined.Settings, null, Modifier.size(24.dp), tint = contentColor)
                        }
                    }
                }
            }
        }
    }
}

internal enum class ChoiceCardBadge { NONE, SELECTED, DISABLED, ADD, REMOVE, IN_USE }

@Composable
internal fun ChoiceSectionHeader(
    title: String,
    editMode: Boolean,
    editTag: String,
    onToggleEditMode: () -> Unit,
    contentColor: Color,
    accentColor: Color,
    hiddenDisabledCount: Int = 0,
    disabledExpanded: Boolean = false,
    disabledToggleTag: String = "",
    onToggleDisabledExpanded: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor.copy(alpha = 0.85f),
            modifier = Modifier.weight(1f),
        )
        if (!editMode && onToggleDisabledExpanded != null && (hiddenDisabledCount > 0 || disabledExpanded)) {
            Surface(
                onClick = onToggleDisabledExpanded,
                shape = RoundedCornerShape(999.dp),
                color = if (disabledExpanded) accentColor.copy(alpha = 0.12f) else Color.Transparent,
                modifier = if (disabledToggleTag.isNotEmpty()) Modifier.testTag(disabledToggleTag) else Modifier,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        if (disabledExpanded) "收起未启用" else "未启用($hiddenDisabledCount)",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (disabledExpanded) accentColor else contentColor.copy(alpha = 0.72f),
                    )
                    Icon(
                        if (disabledExpanded) Icons.Default.ExpandLess else Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = if (disabledExpanded) accentColor else contentColor.copy(alpha = 0.72f),
                    )
                }
            }
        }
        Surface(
            onClick = onToggleEditMode,
            shape = RoundedCornerShape(999.dp),
            color = if (editMode) accentColor.copy(alpha = 0.14f) else Color.Transparent,
            modifier = Modifier.testTag(editTag),
        ) {
            Text(
                if (editMode) "完成" else "管理",
                style = MaterialTheme.typography.labelMedium,
                color = if (editMode) accentColor else contentColor.copy(alpha = 0.72f),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
internal fun ChoiceCornerBadge(
    badge: ChoiceCardBadge,
    containerColor: Color,
    contentColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    when (badge) {
        ChoiceCardBadge.NONE -> Unit
        ChoiceCardBadge.SELECTED -> Icon(
            Icons.Default.CheckCircle,
            "已选中",
            modifier.size(14.dp),
            tint = accentColor,
        )
        ChoiceCardBadge.DISABLED -> Surface(
            modifier = modifier,
            shape = RoundedCornerShape(6.dp),
            color = containerColor.copy(alpha = 0.92f),
            border = BorderStroke(0.5.dp, contentColor.copy(alpha = 0.25f)),
        ) {
            Text(
                "未启用",
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.85f),
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        ChoiceCardBadge.ADD -> Surface(
            modifier = modifier.size(18.dp),
            shape = RoundedCornerShape(999.dp),
            color = accentColor,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Add, "启用", Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
        ChoiceCardBadge.REMOVE -> Surface(
            modifier = modifier.size(18.dp),
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.error,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Close, "停用", Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onError)
            }
        }
        ChoiceCardBadge.IN_USE -> Surface(
            modifier = modifier,
            shape = RoundedCornerShape(6.dp),
            color = accentColor.copy(alpha = 0.16f),
        ) {
            Text(
                "使用中",
                style = MaterialTheme.typography.labelSmall,
                color = accentColor,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
internal fun PreviewChoiceCard(label: String, chosen: Boolean, width: Dp, previewHeight: Dp,
    containerColor: Color, contentColor: Color, accentColor: Color, tag: String,
    onSelect: () -> Unit, isAction: Boolean = false, unavailable: Boolean = false,
    disabled: Boolean = false,
    badge: ChoiceCardBadge = if (chosen) ChoiceCardBadge.SELECTED else if (disabled) ChoiceCardBadge.DISABLED else ChoiceCardBadge.NONE,
    editMode: Boolean = false,
    dashedOutline: Boolean = false,
    preview: @Composable BoxScope.() -> Unit) {
    // 同方案卡片：键盘里开着液态玻璃时，没选中的卡片用细亮边代替灰描边。
    val liquid = !chosen && !dashedOutline && com.kingzcheung.xime.ui.theme.LiquidGlass.surfacesOn()
    val cardModifier = when {
        disabled -> Modifier.alpha(if (editMode) .72f else .58f).semantics { stateDescription = "未启用，点按启用" }
        unavailable -> Modifier.alpha(.4f).semantics { stateDescription = "没有当前方案" }
        else -> Modifier
    }
    val borderStroke = when {
        liquid -> null
        chosen -> BorderStroke(1.5.dp, accentColor)
        badge == ChoiceCardBadge.REMOVE -> BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
        dashedOutline -> BorderStroke(1.dp, contentColor.copy(alpha = 0.24f))
        else -> BorderStroke(1.dp, contentColor.copy(alpha = idleBorderAlpha(containerColor)))
    }
    val fill = if (dashedOutline) containerColor.copy(alpha = 0.55f) else containerColor
    Surface(modifier = cardModifier,
        shape = RoundedCornerShape(14.dp), color = fill,
        border = borderStroke) {
        Column(Modifier.then(if (liquid) Modifier.liquidGlassEdge(14.dp) else Modifier).width(width).testTag(tag).then(
            if (isAction || disabled || editMode) Modifier.clickable(role = Role.Button, onClick = onSelect)
            else Modifier.selectable(chosen, role = Role.RadioButton, onClick = onSelect)
        )) {
            Box(Modifier.fillMaxWidth().height(previewHeight).padding(4.dp), contentAlignment = Alignment.Center) {
                preview()
                ChoiceCornerBadge(badge, containerColor, contentColor, accentColor, Modifier.align(Alignment.TopEnd))
            }
            HorizontalDivider(Modifier.testTag("$tag:divider"), color = contentColor.copy(alpha = .22f))
            Row(Modifier.fillMaxWidth()
                .background(if (chosen) chosenFill(containerColor, accentColor) else Color.Transparent)
                .padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(label, Modifier.weight(1f), color = contentColor,
                    style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun previewRows(
    layout: InputLayout,
    language: InputLanguage,
    @Suppress("UNUSED_PARAMETER") revision: Int,
    zhuyinStaggeredLayout: Boolean = false,
): List<List<String>> =
    when (layout.kind) {
        LayoutKind.T9 -> listOf(listOf("分词", "ABC", "DEF"), listOf("GHI", "JKL", "MNO"), listOf("PQRS", "TUV", "WXYZ"))
        LayoutKind.KANA_KEYPAD -> japaneseKanaKeys.take(9).map { it.center.label }.chunked(3)
        LayoutKind.STROKE_KEYPAD -> listOf(listOf("一", "丨", "丿"), listOf("丶", "乛", "*"), listOf("分词", "，", "。"))
        LayoutKind.NUMBER -> (1..9).map(Int::toString).chunked(3)
        LayoutKind.ZHUYIN -> {
            val raw = KeysConfigHelper.previewKeyRows(layout, language)
            if (zhuyinStaggeredLayout) raw else com.kingzcheung.xime.ui.keyboard.zhuyinStraightRows(raw)
        }
        else -> KeysConfigHelper.previewKeyRows(layout, language)
    }

@Composable
internal fun MiniatureKeyboard(rows: List<List<String>>, letterLayout: Boolean, contentColor: Color, modifier: Modifier,
    fillKeys: Boolean = true, equalMergedKeys: Boolean = false,
    /** 「合并键均匀排布」：行宽不变，行内按 [letterKeySpan] 分键宽，同键盘。 */
    evenMergedKeys: Boolean = false, widthOf: ((String) -> Float)? = null) {
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER } }
    val frame = if (letterLayout) letterKeyboardFrame(rows) else null
    val columns = rows.maxOfOrNull { it.sumOf { key -> if (letterLayout) key.length.coerceAtLeast(1) else 1 } } ?: 1
    // Stable keyboard-shaped reference, scaled uniformly into every phone/tablet card.
    val referenceWidth = columns * (if (letterLayout) 32f else 72f) + (columns - 1) * 4f
    val referenceHeight = rows.size * 48f + (rows.size - 1) * 4f
    val aspect = referenceWidth / referenceHeight
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    val height = minOf(maxHeight, maxWidth / aspect)
    Canvas(modifier.size(height * aspect, height).semantics {
        contentDescription = "按键排列：" + rows.joinToString(" / ") { it.joinToString(" ") }
    }) {
        val gap = size.width / referenceWidth * 4f
        val unit = (size.width - gap * (columns - 1)) / columns
        val geometry = frame?.geometry(unit + gap)
        val h = (size.height - gap * (rows.size - 1)) / rows.size
        rows.forEachIndexed { r, row ->
            // 单独调过宽度的键在缩略图里也按实际比例画；整排仍归一到原来的格数。
            val customSpans = if (letterLayout && widthOf != null) {
                val nominal = row.sumOf { it.length.coerceAtLeast(1) }.toFloat().coerceAtLeast(0.001f)
                val raw = row.map { widthOf(it).coerceAtLeast(0.05f) }
                val total = raw.sum().coerceAtLeast(0.001f)
                raw.map { it * nominal / total }
            } else null
            val units = customSpans?.sum() ?: row.sumOf { if (letterLayout) it.length.coerceAtLeast(1) else 1 }.toFloat()
            // Typing compacts an editor-only spare cell; the first row still fills the frame.
            val rowUnit = if (frame != null && r == 0) (size.width - gap * (units - 1)) / units else unit
            val rowWidth = units * rowUnit + (units - 1) * gap
            var x = (size.width - rowWidth) / 2
            if (geometry != null) {
                x = when (r) {
                    1 -> geometry.middleRowInsetDp
                    2 -> geometry.outerKeyWeight * (unit + gap)
                    else -> 0f
                }
            }
            val evenSpans = if (customSpans == null && evenMergedKeys && letterLayout) row.map { letterKeySpan(it, true, true) } else null
            row.forEachIndexed { index, key ->
                val span = customSpans?.get(index) ?: if (letterLayout) key.length.coerceAtLeast(1).toFloat() else 1f
                val w = when {
                    equalMergedKeys -> (rowWidth - gap * (row.size - 1)) / row.size
                    evenSpans != null -> (rowWidth - gap * (row.size - 1)) * evenSpans[index] / evenSpans.sum()
                    else -> rowUnit * span + gap * (span - 1)
                }
                val y = r * (h + gap)
                if (fillKeys) drawRoundRect(contentColor.copy(alpha = .10f), Offset(x, y), Size(w, h), CornerRadius(3.dp.toPx()))
                else drawRoundRect(contentColor.copy(alpha = .30f), Offset(x, y), Size(w, h), CornerRadius(3.dp.toPx()),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx() / 2))
                paint.color = contentColor.copy(alpha = .90f).toArgb()
                paint.textSize = minOf(h * .40f, w / ((if (equalMergedKeys) 2 else key.length) * .65f + .6f), 13.dp.toPx())
                drawContext.canvas.nativeCanvas.drawText(key, x + w / 2, y + h / 2 - (paint.ascent() + paint.descent()) / 2, paint)
                x += w + gap
            }
        }
    }
    }
}

/** 近黑底（黑白主题深色）不铺灰：卡片和缩略键盘只描边，选中靠亮描边和对勾。 */
internal fun Color.isNearBlack(): Boolean = alpha > .99f && maxOf(red, green, blue) < .14f

internal fun chosenFill(containerColor: Color, accentColor: Color): Color =
    if (containerColor.isNearBlack()) containerColor else accentColor.copy(alpha = .16f).compositeOver(containerColor)

/** 未选中卡片的边：近黑底上加亮到看得出（与键盘的细白边一致）。 */
internal fun idleBorderAlpha(containerColor: Color): Float = if (containerColor.isNearBlack()) .30f else .12f
