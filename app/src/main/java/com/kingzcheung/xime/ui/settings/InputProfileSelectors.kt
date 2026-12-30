package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import com.kingzcheung.xime.ui.common.wheelScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextAlign
import com.kingzcheung.xime.settings.*
import com.kingzcheung.xime.ui.theme.liquidGlassEdge
import kotlin.math.roundToInt

/** Shared by language settings and IME; selection only changes real installed combinations. */
@Composable
internal fun InputProfileSelectors(
    entries: List<SchemaInfo>, selected: SchemaInfo,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onManage: (() -> Unit)? = null,
    onSwitchLayout: ((SchemaInfo, String) -> Unit)? = null,
    disabledEntries: List<SchemaInfo> = emptyList(),
    enableInlineManagement: Boolean = false,
    onEnableDisabled: ((SchemaInfo, Boolean) -> Unit)? = null,
    onDisableSchema: ((SchemaInfo) -> Unit)? = null,
    onRemoveBlocked: ((String) -> Unit)? = null,
    onSelect: (SchemaInfo) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val profile = selected.profile
    val langKey = profile.language.id
    var layoutEditMode by rememberSaveable(langKey) { mutableStateOf(false) }
    var schemeEditMode by rememberSaveable(langKey) { mutableStateOf(false) }
    var layoutsDisabledExpanded by rememberSaveable(langKey) { mutableStateOf(false) }
    var schemesDisabledExpanded by rememberSaveable(langKey) { mutableStateOf(false) }

    val inlineEnabled = enableInlineManagement && onEnableDisabled != null
    val combinedEntries = if (disabledEntries.isEmpty()) entries else (entries + disabledEntries).distinctBy { it.schemaId }
    val installedIds = remember(combinedEntries) { combinedEntries.mapTo(HashSet()) { it.schemaId } }
    val enabledNonEnglishCount = remember(entries, installedIds) {
        entries.count { it.schemaId != InputModes.ENGLISH && CyimeInputDefaults.hasIndependentToggle(it.schemaId, installedIds) }
    }

    val enabledSchemes = InputProfileSelection.schemesForLayout(entries, profile.language, profile.layout.id)
    val enabledSchemeIds = enabledSchemes.mapTo(HashSet()) { it.schemaId }
    val allDisabledSchemes = if (inlineEnabled && disabledEntries.isNotEmpty()) {
        InputProfileSelection.schemesForLayout(disabledEntries, profile.language, profile.layout.id, combinedEntries)
            .filter { it.schemaId !in enabledSchemeIds }
    } else emptyList()
    val showDisabledSchemes = inlineEnabled && (schemesDisabledExpanded || schemeEditMode)
    val schemes = if (showDisabledSchemes) enabledSchemes + allDisabledSchemes else enabledSchemes
    val disabledSchemeIds = allDisabledSchemes.mapTo(HashSet()) { it.schemaId }
    val removableSchemeIds = if (schemeEditMode && onDisableSchema != null && enabledNonEnglishCount > 1) {
        enabledSchemes.filter {
            it.schemaId != selected.schemaId &&
                it.schemaId != InputModes.ENGLISH &&
                CyimeInputDefaults.hasIndependentToggle(it.schemaId, installedIds)
        }.mapTo(HashSet()) { it.schemaId }
    } else emptySet()

    val otherLabels = InputProfileSelection.otherLayoutSchemeLabels(entries, profile.language, profile.layout.id)
    val enabledLayouts = InputProfileSelection.languageLayouts(entries, selected)
    val enabledLayoutIds = enabledLayouts.mapTo(HashSet()) { it.id }
    val disabledLayoutGroup = if (inlineEnabled && disabledEntries.isNotEmpty()) {
        disabledEntries.filter { it.profile.language == profile.language && it.profile.mode == InputMode.KEYBOARD }
    } else emptyList()
    val allDisabledLayouts = if (disabledLayoutGroup.isNotEmpty()) {
        InputProfileSelection.layoutRow(disabledLayoutGroup, combinedEntries).filter { it.id !in enabledLayoutIds }
    } else emptyList()
    val showDisabledLayouts = inlineEnabled && (layoutsDisabledExpanded || layoutEditMode)
    val layouts = if (showDisabledLayouts) enabledLayouts + allDisabledLayouts else enabledLayouts
    val disabledLayoutIds = allDisabledLayouts.mapTo(HashSet()) { it.id }
    // 每个已启用非当前布局，仅当其原生独立开关条目恰为 1 个时允许在编辑态直接点 × 关闭，避免误删多个双拼方案。
    val layoutRootById = remember(entries, profile.language, installedIds) {
        val group = entries.filter {
            it.profile.language == profile.language &&
                it.profile.mode == InputMode.KEYBOARD &&
                it.schemaId != InputModes.ENGLISH &&
                CyimeInputDefaults.hasIndependentToggle(it.schemaId, installedIds)
        }
        group.groupBy { it.baseProfile.layout.id }
            .mapValues { (_, list) -> list.singleOrNull() }
    }
    val removableLayoutIds = if (layoutEditMode && onDisableSchema != null && enabledNonEnglishCount > 1) {
        enabledLayouts.filter { it.id != profile.layout.id && layoutRootById[it.id] != null }
            .mapTo(HashSet()) { it.id }
    } else emptySet()

    val rememberedByLayout = remember(context, selected.schemaId, enabledLayouts) {
        InputModes.layoutProfiles(context, profile.language, enabledLayouts.map { it.id })
    }
    val switches = enabledLayouts.associate {
        it.id to InputProfileSelection.switchLayout(entries, selected, it.id, entries, rememberedByLayout)
    }
    Column(modifier.fillMaxWidth().testTag("profile-settings-selectors")) {
        LayoutPreviewChoices(
            layouts = layouts,
            language = profile.language,
            selectedId = profile.layout.id,
            tag = "layout-choice:${profile.language.id}",
            containerColor = containerColor,
            contentColor = contentColor,
            accentColor = accentColor,
            // 设置页已经用「未启用」卡片明确区分启停，已启用的布局不再因为不含当前方案而变灰。
            unavailableIds = if (inlineEnabled) emptySet()
            else switches.filterValues { it != null && !it.keepsScheme && !it.fromMemory }.keys,
            disabledIds = disabledLayoutIds,
            editMode = layoutEditMode,
            onToggleEditMode = if (inlineEnabled) ({
                val next = !layoutEditMode
                layoutEditMode = next
                if (!next) layoutsDisabledExpanded = false
            }) else null,
            removableIds = removableLayoutIds,
            onRemove = if (inlineEnabled && onDisableSchema != null) ({ id ->
                layoutRootById[id]?.let(onDisableSchema)
            }) else null,
            onRemoveBlocked = if (inlineEnabled) ({ id ->
                val layoutName = enabledLayouts.firstOrNull { it.id == id }?.displayName ?: id
                onRemoveBlocked?.invoke("「$layoutName」包含多个已启用方案，请切换到该布局后在方案行逐个关闭")
            }) else null,
            hiddenDisabledCount = if (!layoutEditMode) allDisabledLayouts.size else 0,
            disabledExpanded = layoutsDisabledExpanded,
            onToggleDisabledExpanded = if (inlineEnabled && !layoutEditMode && allDisabledLayouts.isNotEmpty()) ({
                layoutsDisabledExpanded = !layoutsDisabledExpanded
            }) else null,
        ) { id ->
            if (id in disabledLayoutIds) {
                disabledLayoutGroup.firstOrNull { InputProfileSelection.offers(it, id, combinedEntries) }
                    ?.let { onEnableDisabled?.invoke(it, layoutEditMode) }
                return@LayoutPreviewChoices
            }
            // 与键盘里的选择面板一致：优先恢复该布局上次显式选过的方案；无记忆时尽量保持当前方案，既无记忆也无当前方案才回退并提示。
            switches[id]?.let { switch ->
                if (!switch.keepsScheme && !switch.fromMemory) layouts.firstOrNull { it.id == id }?.let { layout ->
                    com.kingzcheung.xime.ui.i18n.UiToast.makeText(context, InputProfileSelection.switchHint(layout, selected, switch.entry),
                        android.widget.Toast.LENGTH_LONG).show()
                }
                LetterLayouts.selectFor(context, switch.entry, id)
                if (onSwitchLayout != null) onSwitchLayout(switch.entry, id) else onSelect(switch.entry)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = contentColor.copy(alpha = .15f))
        ProfileChoiceRow(
            title = "方案",
            tag = "scheme-choice:${profile.language.id}",
            choices = schemes.map { it.schemaId to it.schemeLabel },
            selectedId = selected.schemaId,
            previews = schemes.associate {
                it.schemaId to if (it.schemaId in disabledSchemeIds) "未启用" else InputProfiles.schemePreview(it.profile)
            },
            containerColor = containerColor,
            contentColor = contentColor,
            accentColor = accentColor,
            disabledIds = disabledSchemeIds,
            editMode = schemeEditMode,
            onToggleEditMode = if (inlineEnabled) ({
                val next = !schemeEditMode
                schemeEditMode = next
                if (!next) schemesDisabledExpanded = false
            }) else null,
            removableIds = removableSchemeIds,
            onRemove = if (inlineEnabled && onDisableSchema != null) ({ id ->
                enabledSchemes.firstOrNull { it.schemaId == id }?.let(onDisableSchema)
            }) else null,
            onRemoveBlocked = if (inlineEnabled) ({ id ->
                val target = enabledSchemes.firstOrNull { it.schemaId == id }
                val message = when {
                    target == null -> null
                    target.schemaId == InputModes.ENGLISH -> "内置英文模式始终启用"
                    !CyimeInputDefaults.hasIndependentToggle(target.schemaId, installedIds) ->
                        "「${target.schemeLabel}」随主方案联动，请切回 26键 关闭主方案，或关闭 14键 布局"
                    else -> "至少保留一个已启用方案"
                }
                if (message != null) onRemoveBlocked?.invoke(message)
            }) else null,
            hiddenDisabledCount = if (!schemeEditMode) allDisabledSchemes.size else 0,
            disabledExpanded = schemesDisabledExpanded,
            onToggleDisabledExpanded = if (inlineEnabled && !schemeEditMode && allDisabledSchemes.isNotEmpty()) ({
                schemesDisabledExpanded = !schemesDisabledExpanded
            }) else null,
            onManage = onManage,
        ) { id ->
            if (id in disabledSchemeIds) {
                allDisabledSchemes.firstOrNull { it.schemaId == id }?.let { onEnableDisabled?.invoke(it, schemeEditMode) }
                return@ProfileChoiceRow
            }
            schemes.firstOrNull { it.schemaId == id }?.let(onSelect)
        }
        if (otherLabels.isNotEmpty() && !schemeEditMode) {
            val preview = otherLabels.take(4).joinToString("、") + if (otherLabels.size > 4) "等" else ""
            Text(
                "其他布局还含：$preview（先切上方布局即可选择）",
                style = MaterialTheme.typography.bodySmall,
                color = contentColor.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = 6.dp).testTag("scheme-other-layouts-hint:${profile.language.id}"),
            )
        }
    }
}

/** Two tight text lines, with management as the final item in the same row. */
internal fun profileCardWidths(available: Dp, count: Int, management: Boolean, fontScale: Float): Pair<Dp, Dp> {
    // One or two choices keep the size they would have among three, instead of filling the row.
    val slots = count.coerceAtLeast(3)
    val gaps = (slots + if (management) 1 else 0) - 1
    val normal = ((available - 6.dp * gaps.coerceAtLeast(0)) / (slots + if (management) .72f else 0f))
        .coerceAtLeast(minOf(112.dp * fontScale, available))
    return normal to (normal * .72f).coerceAtLeast(minOf(92.dp * fontScale, available))
}

@Composable
internal fun ProfileChoiceRow(
    title: String, tag: String, choices: List<Pair<String, String>>, selectedId: String?,
    modifier: Modifier = Modifier, itemTagPrefix: String = "$tag:option:",
    containerColor: Color, contentColor: Color, accentColor: Color,
    previews: Map<String, String> = emptyMap(), onManage: (() -> Unit)? = null,
    rowHeight: Dp? = null,
    disabledIds: Set<String> = emptySet(),
    editMode: Boolean = false,
    onToggleEditMode: (() -> Unit)? = null,
    removableIds: Set<String> = emptySet(),
    onRemove: ((String) -> Unit)? = null,
    onRemoveBlocked: ((String) -> Unit)? = null,
    hiddenDisabledCount: Int = 0,
    disabledExpanded: Boolean = false,
    onToggleDisabledExpanded: (() -> Unit)? = null,
    onSelect: (String) -> Unit,
) {
    val scroll = rememberChoiceRowScroll(choices.indexOfFirst { it.first == selectedId }, choices)
    val list = scroll.list
    val showHeaderBar = rowHeight == null && onToggleEditMode != null
    val hasTrailingAction = onManage != null || onToggleDisabledExpanded != null
    Column(modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(if (showHeaderBar) 6.dp else 0.dp)) {
        if (showHeaderBar) {
            ChoiceSectionHeader(
                title = title,
                editMode = editMode,
                editTag = "$tag:edit",
                onToggleEditMode = onToggleEditMode,
                contentColor = contentColor,
                accentColor = accentColor,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!showHeaderBar) {
                Text(if (rowHeight != null) title.toList().joinToString("\n") else title,
                    Modifier.then(if (rowHeight != null) Modifier.align(Alignment.CenterVertically) else Modifier.padding(top = 3.dp)),
                    color = contentColor.copy(alpha = .75f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium, maxLines = if (rowHeight != null) 2 else 1)
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                val widths = profileCardWidths(maxWidth, choices.size, hasTrailingAction, fontScale)
                val cardWidth = if (rowHeight != null) (widths.first.value * .75f).roundToInt().dp
                    .coerceAtLeast(minOf(112.dp * fontScale, maxWidth)) else null
                val managementWidth = if (rowHeight != null) (widths.second.value * .75f).roundToInt().dp
                    .coerceAtLeast(minOf(88.dp * fontScale, maxWidth)) else null
                LazyRow(Modifier.fillMaxWidth().wheelScroll(list).testTag("$tag:list"), state = list,
                    horizontalArrangement = Arrangement.spacedBy(ChoiceRowSpacing)) {
                    items(choices, key = { it.first }) { (id, label) ->
                        val chosen = id == selectedId
                        val isDisabled = id in disabledIds
                        val canRemove = editMode && !isDisabled && id in removableIds && onRemove != null
                        val badge = when {
                            editMode && isDisabled -> ChoiceCardBadge.ADD
                            canRemove -> ChoiceCardBadge.REMOVE
                            editMode && chosen -> ChoiceCardBadge.IN_USE
                            isDisabled -> ChoiceCardBadge.NONE
                            chosen -> ChoiceCardBadge.SELECTED
                            else -> ChoiceCardBadge.NONE
                        }
                        val cardClick: () -> Unit = when {
                            canRemove -> ({ onRemove.invoke(id) })
                            editMode && !isDisabled && !chosen -> ({ onRemoveBlocked?.invoke(id) })
                            editMode && chosen -> ({})
                            else -> ({ onSelect(id) })
                        }
                        SchemeTextCard(
                            label = label,
                            preview = previews[id].orEmpty(),
                            chosen = chosen,
                            tag = "$itemTagPrefix$id",
                            containerColor = containerColor,
                            contentColor = contentColor,
                            accentColor = accentColor,
                            disabled = isDisabled,
                            badge = badge,
                            editMode = editMode,
                            width = cardWidth,
                            height = rowHeight,
                            onClick = cardClick,
                        )
                    }
                    if (onToggleDisabledExpanded != null && (hiddenDisabledCount > 0 || disabledExpanded)) {
                        item(key = "scheme-disabled-toggle") {
                            val label = if (disabledExpanded) "收起" else "未启用($hiddenDisabledCount)"
                            SchemeTextCard(
                                label = label,
                                preview = "",
                                chosen = false,
                                tag = "$tag:toggle-disabled",
                                containerColor = containerColor,
                                contentColor = contentColor,
                                accentColor = accentColor,
                                isAction = true,
                                dashedOutline = true,
                                actionIcon = if (disabledExpanded) Icons.Default.ExpandLess else Icons.Default.Add,
                                width = null,
                                height = rowHeight,
                                onClick = onToggleDisabledExpanded,
                            )
                        }
                    }
                    if (onManage != null) item(key = "scheme-management") {
                        SchemeTextCard("方案管理", "", false, "profile-scheme-management",
                            containerColor, contentColor, accentColor, isAction = true,
                            width = managementWidth, height = rowHeight, onClick = onManage)
                    }
                }
            }
        }
    }
}

@Composable
private fun SchemeTextCard(label: String, preview: String, chosen: Boolean, tag: String,
    containerColor: Color, contentColor: Color, accentColor: Color, isAction: Boolean = false,
    disabled: Boolean = false,
    badge: ChoiceCardBadge = if (chosen) ChoiceCardBadge.SELECTED else ChoiceCardBadge.NONE,
    editMode: Boolean = false,
    dashedOutline: Boolean = false,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Outlined.Settings,
    width: Dp? = null, height: Dp? = null, onClick: () -> Unit) {
    // 键盘里的选择面板开着液态玻璃：没选中的卡片把灰描边换成按键同款细亮边；选中的强调色描边不变。
    val liquid = !chosen && !dashedOutline && com.kingzcheung.xime.ui.theme.LiquidGlass.surfacesOn()
    val borderStroke = when {
        liquid -> null
        chosen -> BorderStroke(1.5.dp, accentColor)
        badge == ChoiceCardBadge.REMOVE -> BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
        dashedOutline -> BorderStroke(1.dp, contentColor.copy(alpha = 0.24f))
        else -> BorderStroke(1.dp, contentColor.copy(alpha = idleBorderAlpha(containerColor)))
    }
    val fill = when {
        chosen -> chosenFill(containerColor, accentColor)
        dashedOutline -> containerColor.copy(alpha = 0.55f)
        else -> containerColor
    }
    Surface(
        modifier = if (disabled) Modifier.alpha(if (editMode) .72f else .58f).semantics { stateDescription = "未启用，点按启用" } else Modifier,
        shape = RoundedCornerShape(14.dp),
        border = borderStroke,
        color = fill) {
        val interactive = Modifier.then(if (liquid) Modifier.liquidGlassEdge(14.dp) else Modifier)
            .then(if (width != null) Modifier.width(width) else Modifier)
            .then(if (height != null) Modifier.height(height) else Modifier.heightIn(min = 62.dp))
            .testTag(tag)
            .then(if (isAction || disabled || editMode) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier.selectable(chosen, role = Role.RadioButton, onClick = onClick))
        if (height == null && !isAction) {
            // 设置页：角标独占顶行右侧槽位，预览编码与方案名严格居中在其下方，物理上避免任何重叠。
            Column(
                modifier = interactive.padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(18.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    ChoiceCornerBadge(badge, containerColor, contentColor, accentColor)
                }
                Text(
                    preview,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = .75f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        } else {
            Box(
                modifier = interactive.padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                val sidePad = if (!isAction && badge != ChoiceCardBadge.NONE) 14.dp else 6.dp
                Column(Modifier.padding(horizontal = sidePad), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (isAction) Icon(actionIcon, null, Modifier.size(16.dp), tint = contentColor.copy(alpha = .75f))
                    else Text(preview, style = MaterialTheme.typography.labelSmall, color = contentColor.copy(alpha = .75f),
                        textAlign = TextAlign.Center, maxLines = 1)
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = contentColor, textAlign = TextAlign.Center, maxLines = 1)
                }
                if (!isAction) {
                    ChoiceCornerBadge(badge, containerColor, contentColor, accentColor, Modifier.align(Alignment.TopEnd))
                }
            }
        }
    }
}
