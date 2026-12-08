package com.kingzcheung.xime.ui.settings

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.twotone.Image
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.ImportedStudioFont
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.KeyCustomStyleStore
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.StudioFontManager
import com.kingzcheung.xime.settings.StudioPaletteOverride
import com.kingzcheung.xime.settings.StudioSkinImageManager
import com.kingzcheung.xime.settings.StudioSkinImagesConfig
import com.kingzcheung.xime.settings.StudioTypographyConfig
import com.kingzcheung.xime.settings.rememberStudioSkinImage
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.ui.theme.KeyboardColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

internal enum class PaletteColorSlot(
    val group: String,
    val label: String,
    val includeAlpha: Boolean = true,
) {
    KEYBOARD_BG("键盘与底栏", "键盘底色"),
    BOTTOM_BAR_BG("键盘与底栏", "底部留白区"),
    CANDIDATE_BAR_BG("候选与输入框", "候选栏底色"),
    INPUT_BOX_BG("候选与输入框", "预编辑/输入框底"),
    INPUT_BOX_TEXT("候选与输入框", "预编辑/输入框字", includeAlpha = false),
    CANDIDATE_TEXT("候选与输入框", "候选普通词", includeAlpha = false),
    CANDIDATE_SELECTED("候选与输入框", "候选首选词", includeAlpha = false),
    ACCENT("候选与输入框", "强调与光标色", includeAlpha = false),
    KEY_BG("按键与功能键", "普通按键底"),
    KEY_TEXT("按键与功能键", "按键主字色", includeAlpha = false),
    KEY_SUB_TEXT("按键与功能键", "角标/副字色"),
    FUNCTION_BG("按键与功能键", "功能键底色"),
    FUNCTION_TEXT("按键与功能键", "功能键字/图标", includeAlpha = false),
    ENTER_BG("按键与功能键", "回车/发送键底"),
}

internal fun StudioPaletteOverride.valueOf(slot: PaletteColorSlot): Int? = when (slot) {
    PaletteColorSlot.KEYBOARD_BG -> keyboardBgArgb
    PaletteColorSlot.BOTTOM_BAR_BG -> bottomBarBgArgb
    PaletteColorSlot.CANDIDATE_BAR_BG -> candidateBarBgArgb
    PaletteColorSlot.INPUT_BOX_BG -> inputBoxBgArgb
    PaletteColorSlot.INPUT_BOX_TEXT -> inputBoxTextArgb
    PaletteColorSlot.CANDIDATE_TEXT -> candidateTextArgb
    PaletteColorSlot.CANDIDATE_SELECTED -> candidateSelectedTextArgb
    PaletteColorSlot.ACCENT -> accentArgb
    PaletteColorSlot.KEY_BG -> keyBgArgb
    PaletteColorSlot.KEY_TEXT -> keyTextArgb
    PaletteColorSlot.KEY_SUB_TEXT -> keySubTextArgb
    PaletteColorSlot.FUNCTION_BG -> functionKeyBgArgb
    PaletteColorSlot.FUNCTION_TEXT -> functionKeyTextArgb
    PaletteColorSlot.ENTER_BG -> enterKeyBgArgb
}

internal fun StudioPaletteOverride.withSlot(slot: PaletteColorSlot, argb: Int?): StudioPaletteOverride = when (slot) {
    PaletteColorSlot.KEYBOARD_BG -> copy(keyboardBgArgb = argb)
    PaletteColorSlot.BOTTOM_BAR_BG -> copy(bottomBarBgArgb = argb)
    PaletteColorSlot.CANDIDATE_BAR_BG -> copy(candidateBarBgArgb = argb)
    PaletteColorSlot.INPUT_BOX_BG -> copy(inputBoxBgArgb = argb)
    PaletteColorSlot.INPUT_BOX_TEXT -> copy(inputBoxTextArgb = argb)
    PaletteColorSlot.CANDIDATE_TEXT -> copy(candidateTextArgb = argb)
    PaletteColorSlot.CANDIDATE_SELECTED -> copy(candidateSelectedTextArgb = argb)
    PaletteColorSlot.ACCENT -> copy(accentArgb = argb)
    PaletteColorSlot.KEY_BG -> copy(keyBgArgb = argb)
    PaletteColorSlot.KEY_TEXT -> copy(keyTextArgb = argb)
    PaletteColorSlot.KEY_SUB_TEXT -> copy(keySubTextArgb = argb)
    PaletteColorSlot.FUNCTION_BG -> copy(functionKeyBgArgb = argb)
    PaletteColorSlot.FUNCTION_TEXT -> copy(functionKeyTextArgb = argb)
    PaletteColorSlot.ENTER_BG -> copy(enterKeyBgArgb = argb)
}

internal fun fallbackArgbForSlot(slot: PaletteColorSlot, scheme: KeyboardColorScheme, isDark: Boolean): Int {
    val c = when (slot) {
        PaletteColorSlot.KEYBOARD_BG -> if (isDark) scheme.keyboardBgDark else scheme.keyboardBgLight
        PaletteColorSlot.BOTTOM_BAR_BG -> if (isDark) scheme.keyboardBgDark else scheme.keyboardBgLight
        PaletteColorSlot.CANDIDATE_BAR_BG -> if (isDark) scheme.candidateBarBgDark else scheme.candidateBarBgLight
        PaletteColorSlot.INPUT_BOX_BG -> if (isDark) scheme.keyBgDark else scheme.keyBgLight
        PaletteColorSlot.INPUT_BOX_TEXT -> if (isDark) scheme.keyTextColorDark else scheme.keyTextColorLight
        PaletteColorSlot.CANDIDATE_TEXT -> if (isDark) scheme.candidateTextColorDark else scheme.candidateTextColorLight
        PaletteColorSlot.CANDIDATE_SELECTED -> if (isDark) scheme.candidateSelectedTextColorDark else scheme.candidateSelectedTextColorLight
        PaletteColorSlot.ACCENT -> if (isDark) scheme.accentDark else scheme.accentLight
        PaletteColorSlot.KEY_BG -> if (isDark) scheme.keyBgDark else scheme.keyBgLight
        PaletteColorSlot.KEY_TEXT -> if (isDark) scheme.keyTextColorDark else scheme.keyTextColorLight
        PaletteColorSlot.KEY_SUB_TEXT -> (if (isDark) scheme.keyTextColorDark else scheme.keyTextColorLight).copy(alpha = 0.6f)
        PaletteColorSlot.FUNCTION_BG -> if (isDark) scheme.specialKeyDark else scheme.specialKeyLight
        PaletteColorSlot.FUNCTION_TEXT -> (if (isDark) scheme.specialKeyTextColorDark else scheme.specialKeyTextColorLight)
            ?: if (isDark) scheme.keyTextColorDark else scheme.keyTextColorLight
        PaletteColorSlot.ENTER_BG -> (if (isDark) scheme.enterKeyDark else scheme.enterKeyLight)
            ?: if (isDark) scheme.specialKeyDark else scheme.specialKeyLight
    }
    return c.toArgb()
}

/**
 * 全自由 HSVA 滑块调色板面板：浅/深两套分开编辑，覆盖键盘、底栏、候选、预编辑/输入框与全部按键类别。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudioFullColorPalettePanel(
    context: Context,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
    slots: List<PaletteColorSlot> = PaletteColorSlot.entries,
    initialSlot: PaletteColorSlot = slots.first(),
) {
    var editDark by rememberSaveable(isDark) { mutableStateOf(isDark) }
    var selectedSlotName by rememberSaveable(initialSlot.name) { mutableStateOf(initialSlot.name) }
    val activeSlot = slots.firstOrNull { it.name == selectedSlotName } ?: slots.first()
    val palette = customStyle.rawPaletteFor(editDark)

    if (PaletteColorSlot.KEY_BG in slots) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                1.dp,
                if (customStyle.transparentKeys) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        KeyCustomStyleStore.save(context, customStyle.withTransparentKeys(!customStyle.transparentKeys))
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        "无按键边框（透明键帽）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        "一键将所有按键底色透明度归零并隐藏框线，单键自定义配色或贴图仍优先保留",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = customStyle.transparentKeys,
                    onCheckedChange = { enabled ->
                        KeyCustomStyleStore.save(context, customStyle.withTransparentKeys(enabled))
                    },
                )
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsChoiceChip(
            selected = !editDark,
            onClick = { editDark = false },
            label = { Text("浅色配色") },
        )
        SettingsChoiceChip(
            selected = editDark,
            onClick = { editDark = true },
            label = { Text("深色配色") },
        )
        Spacer(Modifier.weight(1f))
        if (!palette.isEmpty) {
            TextButton(
                onClick = { KeyCustomStyleStore.save(context, customStyle.resetPalette(editDark)) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text("清空${if (editDark) "深色" else "浅色"}调色", fontSize = 12.sp)
            }
        }
    }

    val grouped = remember(slots) { slots.groupBy { it.group } }
    grouped.forEach { (groupName, groupSlots) ->
        if (grouped.size > 1) {
            Text(groupName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ScrollableRowWithHint(horizontalSpacing = 8.dp) {
            groupSlots.forEach { slot ->
                val overridden = palette.valueOf(slot)
                val shownArgb = overridden ?: fallbackArgbForSlot(slot, scheme, editDark)
                val selected = slot == activeSlot
                Surface(
                    modifier = Modifier.clickable { selectedSlotName = slot.name },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ColorSwatchPreview(color = Color(shownArgb), modifier = Modifier.size(18.dp))
                        Text(
                            text = if (overridden != null) "${slot.label} *" else slot.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    // 若当前调的按键全局颜色被单键皮肤、透明键帽或按键贴图盖住，明确提示并提供一键清理入口，避免出现“调了键盘没变”的困惑。
    val currentSkins = customStyle.skinsFor(editDark)
    val isBgSlot = activeSlot == PaletteColorSlot.KEY_BG || activeSlot == PaletteColorSlot.FUNCTION_BG || activeSlot == PaletteColorSlot.ENTER_BG
    val isTextSlot = activeSlot == PaletteColorSlot.KEY_TEXT || activeSlot == PaletteColorSlot.FUNCTION_TEXT
    val affectedIds: Set<String> = when (activeSlot) {
        PaletteColorSlot.KEY_BG, PaletteColorSlot.KEY_TEXT ->
            KeyCustomStyleConfig.ALL_LETTER_IDS.toSet() + KeyCustomStyleConfig.GROUP_LETTER_SKIN_ID
        PaletteColorSlot.FUNCTION_BG, PaletteColorSlot.FUNCTION_TEXT ->
            KeyCustomStyleConfig.ALL_FUNCTION_IDS.toSet() + KeyCustomStyleConfig.GROUP_FUNCTION_SKIN_ID
        PaletteColorSlot.ENTER_BG -> setOf("enter")
        else -> emptySet()
    }
    val maskedSkinKeys = if (isBgSlot) {
        currentSkins.filter { (k, s) -> k in affectedIds && (s.bgColorArgb != null || s.bgAlpha != null) }.keys
    } else if (isTextSlot) {
        currentSkins.filter { (k, s) -> k in affectedIds && s.textColorArgb != null }.keys
    } else emptySet()
    val maskedByImage = isBgSlot && when (activeSlot) {
        PaletteColorSlot.KEY_BG -> customStyle.skinImages.letterKeyImageFile != null
        PaletteColorSlot.FUNCTION_BG -> customStyle.skinImages.functionKeyImageFile != null
        PaletteColorSlot.ENTER_BG -> customStyle.skinImages.enterKeyImageFile != null
        else -> false
    }
    val maskedByTransparent = isBgSlot && customStyle.transparentKeys
    if (maskedSkinKeys.isNotEmpty() || maskedByImage || maskedByTransparent) {
        val reasons = buildList {
            if (maskedByTransparent) add("透明键帽")
            if (maskedByImage) add("全局按键贴图")
            if (maskedSkinKeys.isNotEmpty()) {
                val visibleCount = maskedSkinKeys.count { !it.startsWith("_group_") }
                add(if (visibleCount > 0) "${visibleCount} 个单键独立皮肤" else "整组按键皮肤")
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "当前开启了「${reasons.joinToString("、")}」，其优先级高于全局${activeSlot.label}，主键盘对应按键会被覆盖而不变色。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (maskedByTransparent) {
                        OutlinedButton(
                            onClick = { KeyCustomStyleStore.save(context, customStyle.withTransparentKeys(false)) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) { Text("关闭透明键帽", fontSize = 12.sp) }
                    }
                    if (maskedSkinKeys.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                var next = customStyle
                                maskedSkinKeys.forEach { k ->
                                    next = next.withSkin(k, editDark) { cur ->
                                        if (isBgSlot) cur.copy(bgColorArgb = null, bgAlpha = null)
                                        else cur.copy(textColorArgb = null)
                                    }
                                }
                                KeyCustomStyleStore.save(context, next)
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) { Text(if (isBgSlot) "清除单键背景覆盖" else "清除单键文字色覆盖", fontSize = 12.sp) }
                    }
                }
            }
        }
    }

    StudioHsvaColorPicker(
        title = "${if (editDark) "深色" else "浅色"} / ${activeSlot.label}",
        currentArgb = palette.valueOf(activeSlot),
        fallbackArgb = fallbackArgbForSlot(activeSlot, scheme, editDark),
        includeAlpha = activeSlot.includeAlpha,
        onColorChange = { argb ->
            KeyCustomStyleStore.save(
                context,
                customStyle.withPalette(editDark) { it.withSlot(activeSlot, argb) },
            )
        },
        onReset = {
            KeyCustomStyleStore.save(
                context,
                customStyle.withPalette(editDark) { it.withSlot(activeSlot, null) },
            )
        },
    )
}

/**
 * 各处文字大小、粗细（100–900）及自定义字体导入与管理面板。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudioTypographyAndFontPanel(
    context: Context,
    customStyle: KeyCustomStyleConfig,
    inputSettings: com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences? = null,
) {
    val scope = rememberCoroutineScope()
    val typo = customStyle.typography
    var fontListTick by remember { mutableIntStateOf(0) }
    val importedFonts: List<ImportedStudioFont> = remember(fontListTick) {
        StudioFontManager.listFonts(context)
    }
    var fontTargetSlot by rememberSaveable { mutableStateOf("global") } // global / key / candidate / comment
    var importing by remember { mutableStateOf(false) }

    fun applyTypography(update: (StudioTypographyConfig) -> StudioTypographyConfig) {
        val next = customStyle.withTypography(update)
        KeyCustomStyleStore.save(context, next)
        val active = next.activeTypography()
        AppFonts.setStudioFontOverride(
            keyFontFile = active.resolvedKeyFont(),
            candidateFontFile = active.resolvedCandidateFont(),
            commentFontFile = active.resolvedCommentFont(),
            keyLabelFontFile = active.resolvedKeyLabelFont(),
        )
    }

    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { StudioFontManager.importFont(context, uri) }
            importing = false
            result.onSuccess { imported ->
                fontListTick++
                applyTypography { cur ->
                    when (fontTargetSlot) {
                        "key" -> cur.copy(keyFontFile = imported.fileName)
                        "keyLabel" -> cur.copy(keyLabelFontFile = imported.fileName)
                        "candidate" -> cur.copy(candidateFontFile = imported.fileName)
                        "comment" -> cur.copy(commentFontFile = imported.fileName)
                        else -> cur.copy(globalFontFile = imported.fileName)
                    }
                }
                Toast.makeText(context, "已导入并应用字体：${imported.displayName}", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "字体导入失败", Toast.LENGTH_LONG).show()
            }
        }
    }

    // ── 1. 自定义字体导入与槽位分配 ──
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            Text("自定义字体（.ttf / .otf）", style = MaterialTheme.typography.labelLarge)
            Text(
                "导入后可全键盘统一使用，也可分别指定给按键、候选词或注释",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Button(
            enabled = !importing,
            onClick = {
                fontPickerLauncher.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-otf", "application/octet-stream", "*/*"))
            },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (importing) "导入中…" else "导入字体", fontSize = 12.sp)
        }
    }

    ScrollableRowWithHint {
        listOf(
            "global" to ("全局统一" + (typo.globalFontFile?.let { "（已设）" } ?: "")),
            "key" to ("仅按键" + (typo.keyFontFile?.let { "（已设）" } ?: "")),
            "keyLabel" to ("字根 / 角标" + (typo.keyLabelFontFile?.let { "（已设）" } ?: "")),
            "candidate" to ("仅候选词" + (typo.candidateFontFile?.let { "（已设）" } ?: "")),
            "comment" to ("拆字 / 注释" + (typo.commentFontFile?.let { "（已设）" } ?: "")),
        ).forEach { (slot, label) ->
            SettingsChoiceChip(
                selected = fontTargetSlot == slot,
                onClick = { fontTargetSlot = slot },
                label = label,
            )
        }
    }

    val activeSlotFile = when (fontTargetSlot) {
        "key" -> typo.keyFontFile
        "keyLabel" -> typo.keyLabelFontFile
        "candidate" -> typo.candidateFontFile
        "comment" -> typo.commentFontFile
        else -> typo.globalFontFile
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (activeSlotFile == null) {
                        when (fontTargetSlot) {
                            "global" -> "当前使用：系统默认字体"
                            "keyLabel" -> "当前使用：方案自带字根字体 / 内置 ChaiPUA"
                            else -> "当前跟随全局 / 方案自带字体"
                        }
                    } else "当前字体：${activeSlotFile.removePrefix(StudioFontManager.RIME_FONT_PREFIX).substringBeforeLast('.')}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (activeSlotFile != null) {
                    TextButton(
                        onClick = {
                            applyTypography { cur ->
                                when (fontTargetSlot) {
                                    "key" -> cur.copy(keyFontFile = null)
                                    "keyLabel" -> cur.copy(keyLabelFontFile = null)
                                    "candidate" -> cur.copy(candidateFontFile = null)
                                    "comment" -> cur.copy(commentFontFile = null)
                                    else -> cur.copy(globalFontFile = null)
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) { Text("恢复默认", fontSize = 12.sp) }
                }
            }

            if (importedFonts.isEmpty()) {
                Text(
                    "尚未导入任何自定义字体，点右上角「导入字体」选择 .ttf 或 .otf 文件。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                importedFonts.forEach { font ->
                    val selected = activeSlotFile == font.fileName
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                applyTypography { cur ->
                                    when (fontTargetSlot) {
                                        "key" -> cur.copy(keyFontFile = font.fileName)
                                        "keyLabel" -> cur.copy(keyLabelFontFile = font.fileName)
                                        "candidate" -> cur.copy(candidateFontFile = font.fileName)
                                        "comment" -> cur.copy(commentFontFile = font.fileName)
                                        else -> cur.copy(globalFontFile = font.fileName)
                                    }
                                }
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (font.isRimeFont) "${font.displayName} [Rime 方案]" else font.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${font.fileName.removePrefix(StudioFontManager.RIME_FONT_PREFIX)} (${font.formattedSize})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!font.isRimeFont) {
                            IconButton(
                                onClick = {
                                    StudioFontManager.deleteFont(context, font.fileName)
                                    fontListTick++
                                    applyTypography { cur ->
                                        cur.copy(
                                            globalFontFile = cur.globalFontFile?.takeUnless { it == font.fileName },
                                            keyFontFile = cur.keyFontFile?.takeUnless { it == font.fileName },
                                            keyLabelFontFile = cur.keyLabelFontFile?.takeUnless { it == font.fileName },
                                            candidateFontFile = cur.candidateFontFile?.takeUnless { it == font.fileName },
                                            commentFontFile = cur.commentFontFile?.takeUnless { it == font.fileName },
                                        )
                                    }
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "删除字体", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    // ── 2. 各处文字大小与粗细滑块 ──
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("各处文字大小与粗细", style = MaterialTheme.typography.labelLarge)
        if (!typo.isEmpty) {
            TextButton(
                onClick = {
                    val next = customStyle.resetTypography()
                    KeyCustomStyleStore.save(context, next)
                    AppFonts.setStudioFontOverride(null, null, null)
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) { Text("全部恢复默认", fontSize = 12.sp) }
        }
    }
    Text(
        "说明：系统字体与可变字体支持 100–900 多档粗细；普通静态 .ttf 导入字体通常在 600 以上触发加粗。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Column(modifier = Modifier.fillMaxWidth().settingsSearchAnchor("按键字号", bleed = 6.dp, bleedVertical = 4.dp)) {
        TypographyScaleAndWeightBlock(
            title = "按键主字",
            scale = typo.keyTextScale,
            maxScale = StudioTypographyConfig.MAX_TEXT_SCALE,
            weight = typo.keyTextWeight,
            onScaleChange = { v -> applyTypography { it.copy(keyTextScale = v) } },
            onWeightChange = { w -> applyTypography { it.copy(keyTextWeight = w) } },
        )
    }

    TypographyScaleAndWeightBlock(
        title = "按键角标 / 上滑副字",
        scale = typo.keySubTextScale,
        maxScale = StudioTypographyConfig.MAX_SUB_TEXT_SCALE,
        weight = typo.keySubTextWeight,
        onScaleChange = { v -> applyTypography { it.copy(keySubTextScale = v) } },
        onWeightChange = { w -> applyTypography { it.copy(keySubTextWeight = w) } },
    )

    if (inputSettings != null) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        val emojiPct = (inputSettings.emojiSizeScale * 100f / 5f).roundToInt() * 5
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .settingsSearchAnchor("Emoji 显示大小", bleed = 6.dp, bleedVertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Emoji 显示大小", style = MaterialTheme.typography.labelLarge)
            if (emojiPct != 100) {
                TextButton(
                    onClick = { inputSettings.copy(emojiSizeScale = 1.0f).save(context) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) { Text("恢复默认", fontSize = 12.sp) }
            }
        }
        StudioSliderRow(
            title = "缩放倍率",
            valueLabel = "$emojiPct%",
            value = emojiPct.toFloat().coerceIn(75f, 220f),
            valueRange = 75f..220f,
            steps = 28,
        ) {
            val snapped = (it / 5f).roundToInt() * 5 / 100f
            inputSettings.copy(emojiSizeScale = snapped).save(context)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val previewSp = (20f * inputSettings.emojiSizeScale).coerceIn(14f, 44f).sp
            listOf("😀", "😂", "❤️", "👍", "✨").forEach { sample ->
                Text(sample, fontSize = previewSp)
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Text(
            "键帽字母大小写（只改显示）",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.settingsSearchAnchor("键帽字母大小写", bleed = 6.dp, bleedVertical = 4.dp),
        )
        ScrollableRowWithHint {
            SettingsChoiceChip(
                selected = !inputSettings.uppercaseKeyLabels && !inputSettings.chineseUppercaseKeyLabels,
                onClick = { inputSettings.copy(uppercaseKeyLabels = false, chineseUppercaseKeyLabels = false).save(context) },
                label = { Text("默认（跟随 Shift）", maxLines = 1) },
            )
            SettingsChoiceChip(
                selected = inputSettings.uppercaseKeyLabels,
                onClick = { inputSettings.copy(uppercaseKeyLabels = true, chineseUppercaseKeyLabels = false).save(context) },
                label = { Text("一律大写", maxLines = 1) },
            )
            SettingsChoiceChip(
                selected = !inputSettings.uppercaseKeyLabels && inputSettings.chineseUppercaseKeyLabels,
                onClick = { inputSettings.copy(uppercaseKeyLabels = false, chineseUppercaseKeyLabels = true).save(context) },
                label = { Text("仅中文大写", maxLines = 1) },
            )
        }

        StudioSwitchRow(
            "隐藏功能键提示字",
            "空格不写方案名，删除键不写「清空」",
            inputSettings.hideFunctionKeyHints,
            searchAliases = listOf("功能键不显示提示字"),
        ) {
            inputSettings.copy(hideFunctionKeyHints = it).save(context)
        }
        val cornerChanged = kotlin.math.abs(inputSettings.cornerHintOpacity - 0.55f) > 0.03f ||
            customStyle.upCornerAlign != null || customStyle.downCornerAlign != null
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("角标样式与位置", style = MaterialTheme.typography.labelLarge)
            if (cornerChanged) {
                TextButton(
                    onClick = {
                        inputSettings.copy(cornerHintOpacity = 0.55f).save(context)
                        KeyCustomStyleStore.save(context, customStyle.copy(upCornerAlign = null, downCornerAlign = null))
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) { Text("恢复默认", fontSize = 12.sp) }
            }
        }
        StudioSliderRow(
            title = "角标不透明度",
            valueLabel = "${(inputSettings.cornerHintOpacity * 100).roundToInt()}%",
            value = inputSettings.cornerHintOpacity,
            valueRange = 0.1f..1.0f,
            steps = 17,
        ) { inputSettings.copy(cornerHintOpacity = (it * 20f).roundToInt() / 20f).save(context) }

        Text("上角标水平位置", style = MaterialTheme.typography.labelLarge)
        ScrollableRowWithHint {
            listOf(
                KeyCustomStyleConfig.CORNER_ALIGN_START to "靠左",
                KeyCustomStyleConfig.CORNER_ALIGN_CENTER to "居中",
                KeyCustomStyleConfig.CORNER_ALIGN_END to "靠右（默认）",
            ).forEach { (align, label) ->
                val selected = (customStyle.upCornerAlign ?: KeyCustomStyleConfig.CORNER_ALIGN_END) == align
                SettingsChoiceChip(
                    selected = selected,
                    onClick = { KeyCustomStyleStore.save(context, customStyle.withCornerAlign(up = align)) },
                    label = { Text(label, maxLines = 1) },
                )
            }
        }

        Text("下角标水平位置", style = MaterialTheme.typography.labelLarge)
        ScrollableRowWithHint {
            listOf(
                KeyCustomStyleConfig.CORNER_ALIGN_START to "靠左（默认）",
                KeyCustomStyleConfig.CORNER_ALIGN_CENTER to "居中",
                KeyCustomStyleConfig.CORNER_ALIGN_END to "靠右",
            ).forEach { (align, label) ->
                val selected = (customStyle.downCornerAlign ?: KeyCustomStyleConfig.CORNER_ALIGN_START) == align
                SettingsChoiceChip(
                    selected = selected,
                    onClick = { KeyCustomStyleStore.save(context, customStyle.withCornerAlign(down = align)) },
                    label = { Text(label, maxLines = 1) },
                )
            }
        }
    }
}

@Composable
private fun TypographyScaleAndWeightBlock(
    title: String,
    scale: Float?,
    maxScale: Float,
    weight: Int?,
    onScaleChange: (Float) -> Unit,
    onWeightChange: (Int?) -> Unit,
) {
    val shownScale = scale ?: 1f
    val shownWeight = weight ?: 400
    val weightLabel = when (weight) {
        null -> "默认"
        100 -> "极细 (100)"
        200 -> "特细 (200)"
        300 -> "细体 (300)"
        400 -> "常规 (400)"
        500 -> "中等 (500)"
        600 -> "半粗 (600)"
        700 -> "粗体 (700)"
        800 -> "特粗 (800)"
        900 -> "黑体 (900)"
        else -> "$weight"
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                if (scale != null || weight != null) {
                    TextButton(
                        onClick = {
                            onScaleChange(1f)
                            onWeightChange(null)
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    ) { Text("默认", fontSize = 11.sp) }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("字号缩放", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (scale == null) "默认（100%）" else "${(shownScale * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = shownScale.coerceIn(StudioTypographyConfig.MIN_TEXT_SCALE, maxScale),
                onValueChange = onScaleChange,
                valueRange = StudioTypographyConfig.MIN_TEXT_SCALE..maxScale,
                steps = (((maxScale - StudioTypographyConfig.MIN_TEXT_SCALE) / 0.05f).roundToInt() - 1).coerceAtLeast(1),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("文字粗细", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(weightLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = shownWeight.toFloat().coerceIn(100f, 900f),
                onValueChange = { v -> onWeightChange(((v / 100f).roundToInt() * 100).coerceIn(100, 900)) },
                valueRange = 100f..900f,
                steps = 7,
            )
        }
    }
}

/**
 * 皮肤与按键图片导入面板（内置简易裁剪预览编辑器）：
 * - 支持分别导入浅色 / 深色键盘背景图并拖动/缩放裁剪、调遮罩；
 * - 支持导入普通键、功能键、空格键、回车键贴图（自动降采样存 WebP，支持 PNG 透明通道）。
 */
@Composable
internal fun StudioSkinImagesPanel(
    context: Context,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
    onExportSkin: (() -> Unit)? = null,
    onImportSkin: (() -> Unit)? = null,
    onAppliedSlot: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val skins = customStyle.skinImages
    var pendingTargetName by rememberSaveable { mutableStateOf<String?>(null) }
    var editingTarget by remember { mutableStateOf<SkinCropTarget?>(null) }
    var editingBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var saving by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val target = pendingTargetName?.let { name -> SkinCropTarget.entries.firstOrNull { it.name == name } }
        pendingTargetName = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val decoded = withContext(Dispatchers.IO) { StudioSkinImageManager.decodePreviewBitmap(context, uri) }
            decoded.onSuccess { bmp ->
                editingBitmap?.recycle()
                editingBitmap = bmp
                editingTarget = target
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "读取图片失败", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun launchCropFor(target: SkinCropTarget) {
        pendingTargetName = target.name
        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    val activeTarget = editingTarget
    val activeBitmap = editingBitmap
    if (activeTarget != null && activeBitmap != null) {
        val isDarkTarget = activeTarget == SkinCropTarget.KEYBOARD_BG_DARK || (activeTarget != SkinCropTarget.KEYBOARD_BG_LIGHT && isDark)
        StudioSkinEditorDialog(
            target = activeTarget,
            sourceBitmap = activeBitmap,
            isDarkPreview = isDarkTarget,
            initialVeil = if (activeTarget == SkinCropTarget.KEYBOARD_BG_DARK) skins.keyboardBgVeilDark else skins.keyboardBgVeilLight,
            saving = saving,
            onDismiss = {
                editingTarget = null
                editingBitmap?.recycle()
                editingBitmap = null
            },
            onConfirm = { scale, panX, panY, veil ->
                saving = true
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        StudioSkinImageManager.renderAndSaveCropped(
                            context = context,
                            source = activeBitmap,
                            targetWidth = activeTarget.outputWidth,
                            targetHeight = activeTarget.outputHeight,
                            scale = scale,
                            panXFraction = panX,
                            panYFraction = panY,
                            prefix = activeTarget.prefix,
                            preserveTransparency = activeTarget.preserveAlpha,
                        )
                    }
                    saving = false
                    saved.onSuccess { fileName ->
                        val oldFile = when (activeTarget) {
                            SkinCropTarget.KEYBOARD_BG_LIGHT -> skins.keyboardBgLightFile
                            SkinCropTarget.KEYBOARD_BG_DARK -> skins.keyboardBgDarkFile
                            SkinCropTarget.LETTER_KEY -> skins.letterKeyImageFile
                            SkinCropTarget.FUNCTION_KEY -> skins.functionKeyImageFile
                            SkinCropTarget.SPACE_KEY -> skins.spaceKeyImageFile
                            SkinCropTarget.ENTER_KEY -> skins.enterKeyImageFile
                            SkinCropTarget.SINGLE_KEY -> null
                        }
                        if (oldFile != null && oldFile != fileName) {
                            StudioSkinImageManager.deleteFile(context, oldFile)
                        }
                        val next = customStyle.withSkinImages { cur ->
                            when (activeTarget) {
                                SkinCropTarget.KEYBOARD_BG_LIGHT -> cur.copy(keyboardBgLightFile = fileName, keyboardBgVeilLight = veil)
                                SkinCropTarget.KEYBOARD_BG_DARK -> cur.copy(keyboardBgDarkFile = fileName, keyboardBgVeilDark = veil)
                                SkinCropTarget.LETTER_KEY -> cur.copy(letterKeyImageFile = fileName)
                                SkinCropTarget.FUNCTION_KEY -> cur.copy(functionKeyImageFile = fileName)
                                SkinCropTarget.SPACE_KEY -> cur.copy(spaceKeyImageFile = fileName)
                                SkinCropTarget.ENTER_KEY -> cur.copy(enterKeyImageFile = fileName)
                                SkinCropTarget.SINGLE_KEY -> cur
                            }
                        }
                        KeyCustomStyleStore.save(context, next)
                        Toast.makeText(context, "已裁剪并应用图片皮肤", Toast.LENGTH_SHORT).show()
                        editingTarget = null
                        editingBitmap?.recycle()
                        editingBitmap = null
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "保存皮肤图片失败", Toast.LENGTH_LONG).show()
                    }
                }
            },
        )
    }

    if (onExportSkin != null || onImportSkin != null) {
        SavedSkinSlotsCard(
            context = context,
            isDark = isDark,
            customStyle = customStyle,
            onExportSkin = onExportSkin,
            onImportSkin = onImportSkin,
            onAppliedSlot = onAppliedSlot,
        )
    }

    StudioCustomBackgroundAndMotionCard(
        context = context,
        onThemeChanged = onAppliedSlot,
    )

    StudioStickerEditorCard(
        context = context,
        customStyle = customStyle,
        isDark = isDark,
    )

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    Text("自定义键盘背景图（内置裁剪编辑器）", style = MaterialTheme.typography.labelLarge)
    Text(
        "选图后可直接拖动缩放并对照 26 键轮廓构图，自动裁剪并压缩为适配键盘的 WebP 文件。深色图留空时自动复用浅色图。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    SkinImageSlotRow(
        title = "浅色键盘背景图",
        subtitle = if (skins.keyboardBgLightFile != null) "已应用自定义图片" else "未设置（跟随主题/调色板）",
        fileName = skins.keyboardBgLightFile,
        onImport = { launchCropFor(SkinCropTarget.KEYBOARD_BG_LIGHT) },
        onClear = {
            StudioSkinImageManager.deleteFile(context, skins.keyboardBgLightFile)
            KeyCustomStyleStore.save(context, customStyle.withSkinImages { it.copy(keyboardBgLightFile = null) })
        },
    )

    SkinImageSlotRow(
        title = "深色键盘背景图",
        subtitle = when {
            skins.keyboardBgDarkFile != null -> "已应用深色专用图片"
            skins.keyboardBgLightFile != null -> "未单独设置（当前共用浅色图）"
            else -> "未设置"
        },
        fileName = skins.keyboardBgDarkFile ?: skins.keyboardBgLightFile,
        canClear = skins.keyboardBgDarkFile != null,
        onImport = { launchCropFor(SkinCropTarget.KEYBOARD_BG_DARK) },
        onClear = {
            StudioSkinImageManager.deleteFile(context, skins.keyboardBgDarkFile)
            KeyCustomStyleStore.save(context, customStyle.withSkinImages { it.copy(keyboardBgDarkFile = null) })
        },
    )

    if (skins.keyboardBgLightFile != null || skins.keyboardBgDarkFile != null) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (skins.keyboardBgLightFile != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("浅色背景遮罩（提亮护眼）", style = MaterialTheme.typography.bodySmall)
                    Text("${(skins.keyboardBgVeilLight * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = skins.keyboardBgVeilLight,
                    onValueChange = { v ->
                        KeyCustomStyleStore.save(context, customStyle.withSkinImages { it.copy(keyboardBgVeilLight = v) })
                    },
                    valueRange = 0f..StudioSkinImagesConfig.MAX_VEIL,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("深色背景遮罩（压暗清晰）", style = MaterialTheme.typography.bodySmall)
                Text("${(skins.keyboardBgVeilDark * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = skins.keyboardBgVeilDark,
                onValueChange = { v ->
                    KeyCustomStyleStore.save(context, customStyle.withSkinImages { it.copy(keyboardBgVeilDark = v) })
                },
                valueRange = 0f..StudioSkinImagesConfig.MAX_VEIL,
            )
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    Text("按键贴图皮肤导入（支持 PNG 透明通道）", style = MaterialTheme.typography.labelLarge)
    Text(
        "整组按键共享同一份轻量贴图缓存，不额外涨内存；单键独立贴图可在「26键 -> 单键皮肤」中单独导入。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    SkinImageSlotRow(
        title = "普通字母/数字键贴图",
        subtitle = if (skins.letterKeyImageFile != null) "已应用到全部普通按键" else "未设置",
        fileName = skins.letterKeyImageFile,
        onImport = { launchCropFor(SkinCropTarget.LETTER_KEY) },
        onClear = {
            StudioSkinImageManager.deleteFile(context, skins.letterKeyImageFile)
            KeyCustomStyleStore.save(context, customStyle.withSkinImages { it.copy(letterKeyImageFile = null) })
        },
    )
    SkinImageSlotRow(
        title = "功能键贴图（Shift / 删除 / 符号等）",
        subtitle = if (skins.functionKeyImageFile != null) "已应用到全部功能键" else "未设置",
        fileName = skins.functionKeyImageFile,
        onImport = { launchCropFor(SkinCropTarget.FUNCTION_KEY) },
        onClear = {
            StudioSkinImageManager.deleteFile(context, skins.functionKeyImageFile)
            KeyCustomStyleStore.save(context, customStyle.withSkinImages { it.copy(functionKeyImageFile = null) })
        },
    )
    SkinImageSlotRow(
        title = "空格键贴图",
        subtitle = if (skins.spaceKeyImageFile != null) "已应用宽幅空格贴图" else "未设置",
        fileName = skins.spaceKeyImageFile,
        onImport = { launchCropFor(SkinCropTarget.SPACE_KEY) },
        onClear = {
            StudioSkinImageManager.deleteFile(context, skins.spaceKeyImageFile)
            KeyCustomStyleStore.save(context, customStyle.withSkinImages { it.copy(spaceKeyImageFile = null) })
        },
    )
    SkinImageSlotRow(
        title = "回车 / 发送键贴图",
        subtitle = if (skins.enterKeyImageFile != null) "已应用回车键贴图" else "未设置",
        fileName = skins.enterKeyImageFile,
        onImport = { launchCropFor(SkinCropTarget.ENTER_KEY) },
        onClear = {
            StudioSkinImageManager.deleteFile(context, skins.enterKeyImageFile)
            KeyCustomStyleStore.save(context, customStyle.withSkinImages { it.copy(enterKeyImageFile = null) })
        },
    )

    if (skins.letterKeyImageFile != null || skins.functionKeyImageFile != null ||
        skins.spaceKeyImageFile != null || skins.enterKeyImageFile != null
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("按键贴图不透明度", style = MaterialTheme.typography.bodySmall)
                Text("${(skins.keyImageAlpha * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = skins.keyImageAlpha,
                onValueChange = { v ->
                    KeyCustomStyleStore.save(context, customStyle.withSkinImages { it.copy(keyImageAlpha = v) })
                },
                valueRange = 0.1f..1.0f,
                steps = 17,
            )
        }
    }

    val hasAnySkinImageOrVeil = skins.keyboardBgLightFile != null || skins.keyboardBgDarkFile != null ||
        skins.letterKeyImageFile != null || skins.functionKeyImageFile != null ||
        skins.spaceKeyImageFile != null || skins.enterKeyImageFile != null ||
        kotlin.math.abs(skins.keyboardBgVeilLight - StudioSkinImagesConfig.DEFAULT_VEIL_LIGHT) > 0.02f ||
        kotlin.math.abs(skins.keyboardBgVeilDark - StudioSkinImagesConfig.DEFAULT_VEIL_DARK) > 0.02f ||
        kotlin.math.abs(skins.keyImageAlpha - 1f) > 0.02f
    var confirmClearAllImages by remember { mutableStateOf(false) }
    if (confirmClearAllImages) {
        AlertDialog(
            onDismissRequest = { confirmClearAllImages = false },
            title = { Text("清空全部背景与键帽贴图？") },
            text = { Text("将移除所有自定义键盘背景图与批量按键贴图，并恢复默认遮罩和不透明度。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearAllImages = false
                    listOf(
                        skins.keyboardBgLightFile, skins.keyboardBgDarkFile,
                        skins.letterKeyImageFile, skins.functionKeyImageFile,
                        skins.spaceKeyImageFile, skins.enterKeyImageFile,
                    ).forEach { StudioSkinImageManager.deleteFile(context, it) }
                    KeyCustomStyleStore.save(context, customStyle.withSkinImages { StudioSkinImagesConfig.EMPTY })
                }) { Text("清空全部") }
            },
            dismissButton = { TextButton(onClick = { confirmClearAllImages = false }) { Text("取消") } },
        )
    }
    if (hasAnySkinImageOrVeil) {
        OutlinedButton(
            onClick = { confirmClearAllImages = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("清空全部贴图与遮罩")
        }
    }
}

@Composable
internal fun SkinImageSlotRow(
    title: String,
    subtitle: String,
    fileName: String?,
    canClear: Boolean = fileName != null,
    onImport: () -> Unit,
    onClear: () -> Unit,
) {
    val thumb = rememberStudioSkinImage(fileName)
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .padding(1.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (thumb != null) {
                    androidx.compose.foundation.Image(
                        bitmap = thumb,
                        contentDescription = title,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(8.dp)),
                    )
                } else {
                    ColorSwatchPreview(color = Color.Transparent, modifier = Modifier.fillMaxSize())
                }
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (canClear) {
                IconButton(onClick = onClear, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "清除图片", modifier = Modifier.size(18.dp))
                }
            }
            OutlinedButton(
                onClick = onImport,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(if (canClear) "换图" else "选图", fontSize = 12.sp)
            }
        }
    }
}

private enum class PreeditColorSlot(val label: String) {
    TEXT("文字颜色"),
    BG("背景颜色"),
    BORDER("边框颜色"),
}

/**
 * 视觉工坊「编码显示区」独立外观定制面板：
 * 贴边一体（候选上方）与悬浮窗口两套完全独立保存，支持实时预览、尺寸/圆角/对齐/字体/配色/边框/背景图及悬浮位置锁定。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudioPreeditCustomizationPanel(
    context: Context,
    activePreeditMode: String,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
) {
    var editingDocked by rememberSaveable(activePreeditMode) {
        mutableStateOf(activePreeditMode != SettingsPreferences.PREEDIT_STYLE_BUBBLE)
    }
    var editDark by rememberSaveable(isDark) { mutableStateOf(isDark) }
    var colorSlotName by rememberSaveable { mutableStateOf(PreeditColorSlot.BG.name) }
    val activeColorSlot = PreeditColorSlot.entries.firstOrNull { it.name == colorSlotName } ?: PreeditColorSlot.BG

    val currentCfg = if (editingDocked) customStyle.dockedPreedit else customStyle.floatingPreedit
    fun updateCfg(transform: (com.kingzcheung.xime.settings.StudioPreeditStyleConfig) -> com.kingzcheung.xime.settings.StudioPreeditStyleConfig) {
        val next = if (editingDocked) customStyle.withDockedPreedit(transform) else customStyle.withFloatingPreedit(transform)
        KeyCustomStyleStore.save(context, next)
    }

    val scope = rememberCoroutineScope()
    var pendingBgDark by rememberSaveable { mutableStateOf(false) }
    val bgPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val forDark = pendingBgDark
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                val decoded = StudioSkinImageManager.decodePreviewBitmap(context, uri, maxSide = 1080).getOrThrow()
                try {
                    StudioSkinImageManager.renderAndSaveCropped(
                        context = context,
                        source = decoded,
                        targetWidth = 720,
                        targetHeight = 160,
                        scale = 1f,
                        panXFraction = 0f,
                        panYFraction = 0f,
                        prefix = if (editingDocked) "preedit_dock" else "preedit_float",
                        preserveTransparency = true,
                    ).getOrThrow()
                } finally {
                    decoded.recycle()
                }
            }
            val oldFile = if (forDark) currentCfg.bgImageDarkFile else currentCfg.bgImageLightFile
            if (oldFile != null && oldFile != saved) {
                StudioSkinImageManager.deleteFile(context, oldFile)
            }
            updateCfg { cur ->
                if (forDark) cur.copy(bgImageDarkFile = saved) else cur.copy(bgImageLightFile = saved)
            }
        }
    }

    val fonts = remember { StudioFontManager.listFonts(context) }

    // 独立样式对象切换（贴边一体 vs 悬浮编码区）
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsChoiceChip(
            selected = editingDocked,
            onClick = { editingDocked = true },
            label = { Text("贴边一体外观") },
        )
        SettingsChoiceChip(
            selected = !editingDocked,
            onClick = { editingDocked = false },
            label = { Text("悬浮编码外观") },
        )
        Spacer(Modifier.weight(1f))
        if (!currentCfg.isEmpty) {
            TextButton(
                onClick = {
                    val next = if (editingDocked) customStyle.resetDockedPreedit() else customStyle.resetFloatingPreedit()
                    KeyCustomStyleStore.save(context, next)
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text("恢复默认", fontSize = 12.sp)
            }
        }
    }

    // 实时预览卡片
    val kbBgColor = Color(fallbackArgbForSlot(PaletteColorSlot.KEYBOARD_BG, scheme, editDark))
    val defaultBgColor = if (editingDocked) {
        kbBgColor
    } else {
        if (editDark) Color(0xFF2D2F31) else Color(0xFFFAFAFA)
    }
    val defaultTextColor = Color(fallbackArgbForSlot(PaletteColorSlot.KEY_TEXT, scheme, editDark))
    val previewBgBase = currentCfg.bgArgbFor(editDark)?.let(::Color) ?: defaultBgColor
    val previewBgAlpha = currentCfg.bgAlpha ?: if (editingDocked) 1f else 0.85f
    val previewBg = previewBgBase.copy(alpha = previewBgAlpha.coerceIn(0f, 1f))
    val previewText = currentCfg.textArgbFor(editDark)?.let(::Color) ?: defaultTextColor
    val previewHeight = (currentCfg.heightDp ?: if (editingDocked) 28f else 34f).dp
    val previewHPadding = (currentCfg.horizontalPaddingDp ?: if (editingDocked) 12f else 10f).dp
    val previewCorner = if (editingDocked) 0.dp else (currentCfg.cornerRadiusDp ?: 8f).dp
    val previewBorderW = (currentCfg.borderWidthDp ?: 0f).dp
    val previewBorderColor = currentCfg.borderArgbFor(editDark)?.let(::Color) ?: defaultTextColor.copy(alpha = 0.25f)
    val previewShape = if (editingDocked) androidx.compose.ui.graphics.RectangleShape else RoundedCornerShape(previewCorner)
    val previewAlign = when (currentCfg.normalizedAlign()) {
        com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_CENTER -> Alignment.CenterHorizontally
        com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_RIGHT -> Alignment.End
        else -> Alignment.Start
    }
    val previewImg = rememberStudioSkinImage(
        currentCfg.bgImageFileFor(editDark)
            ?: if (editingDocked && currentCfg.bgArgbFor(editDark) == null) customStyle.activeSkinImages().keyboardBgFileFor(editDark) else null
    )
    val previewFont = com.kingzcheung.xime.ui.keyboard.rememberStudioPreeditFontFamily(currentCfg.fontFile)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (editDark) Color(0xFF141619) else Color(0xFFECEFF4),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp, start = 12.dp, end = 12.dp, bottom = 0.dp),
            horizontalAlignment = if (editingDocked) previewAlign else Alignment.Start,
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = previewHeight)
                    .clip(previewShape)
                    .background(previewBg)
                    .then(
                        if (previewBorderW > 0.dp) Modifier.border(previewBorderW, previewBorderColor, previewShape)
                        else Modifier
                    ),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (previewImg != null) {
                    androidx.compose.foundation.Image(
                        bitmap = previewImg,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        alpha = (currentCfg.bgImageAlpha ?: 1f).coerceIn(0.1f, 1f),
                        modifier = Modifier.matchParentSize(),
                    )
                }
                Text(
                    text = "da'kl'Bvj",
                    color = previewText,
                    fontSize = ((if (editingDocked) 14f else 15f) * (currentCfg.textScale ?: 1f)).sp,
                    fontWeight = currentCfg.resolvedWeight(FontWeight.Normal),
                    fontFamily = previewFont,
                    modifier = Modifier.padding(horizontal = previewHPadding, vertical = 4.dp),
                )
            }
            if (!editingDocked) Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(kbBgColor)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("打开B站", color = defaultTextColor, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("打开", color = defaultTextColor.copy(alpha = 0.7f), fontSize = 14.sp)
                Text("大开", color = defaultTextColor.copy(alpha = 0.7f), fontSize = 14.sp)
            }
        }
    }

    // 尺寸、圆角与对齐
    val heightVal = currentCfg.heightDp ?: if (editingDocked) 28f else 34f
    StudioSliderRow(
        title = "编码区高度",
        valueLabel = "${heightVal.roundToInt()} dp",
        value = heightVal.coerceIn(com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_HEIGHT_DP, com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_HEIGHT_DP),
        valueRange = com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_HEIGHT_DP..com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_HEIGHT_DP,
        steps = 43,
    ) { v -> updateCfg { it.copy(heightDp = v) } }

    val padVal = currentCfg.horizontalPaddingDp ?: if (editingDocked) 12f else 10f
    StudioSliderRow(
        title = "左右内边距",
        valueLabel = "${padVal.roundToInt()} dp",
        value = padVal.coerceIn(com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_H_PADDING_DP, com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_H_PADDING_DP),
        valueRange = com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_H_PADDING_DP..com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_H_PADDING_DP,
        steps = 23,
    ) { v -> updateCfg { it.copy(horizontalPaddingDp = v) } }

    if (!editingDocked) {
        val cornerVal = currentCfg.cornerRadiusDp ?: 8f
        StudioSliderRow(
            title = "四周圆角",
            valueLabel = "${cornerVal.roundToInt()} dp",
            value = cornerVal.coerceIn(com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_CORNER_DP, com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_CORNER_DP),
            valueRange = com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_CORNER_DP..com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_CORNER_DP,
            steps = 23,
        ) { v -> updateCfg { it.copy(cornerRadiusDp = v) } }
    }

    Text(if (editingDocked) "贴边对齐方式" else "悬浮对齐与增长方向", style = MaterialTheme.typography.labelLarge)
    ScrollableRowWithHint {
        listOf(
            com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_LEFT to "靠左",
            com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_CENTER to "居中（对称扩展）",
            com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_RIGHT to "靠右",
        ).forEach { (id, label) ->
            SettingsChoiceChip(
                selected = currentCfg.normalizedAlign() == id,
                onClick = { updateCfg { it.copy(align = id) } },
                label = { Text(label, maxLines = 1) },
            )
        }
    }

    // 字体、字号与字重
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    val scaleVal = currentCfg.textScale ?: 1f
    StudioSliderRow(
        title = "编码字号倍率",
        valueLabel = "${(scaleVal * 100f).roundToInt()}%",
        value = scaleVal.coerceIn(com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_TEXT_SCALE, com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_TEXT_SCALE),
        valueRange = com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_TEXT_SCALE..com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_TEXT_SCALE,
        steps = 17,
    ) { v -> updateCfg { it.copy(textScale = v) } }

    val weightVal = currentCfg.textWeight ?: 400
    StudioSliderRow(
        title = "编码字重",
        valueLabel = "$weightVal",
        value = weightVal.toFloat().coerceIn(100f, 900f),
        valueRange = 100f..900f,
        steps = 7,
    ) { v -> updateCfg { it.copy(textWeight = ((v / 100f).roundToInt() * 100).coerceIn(100, 900)) } }

    Text("编码区独立字体", style = MaterialTheme.typography.labelLarge)
    ScrollableRowWithHint {
        SettingsChoiceChip(
            selected = currentCfg.fontFile.isNullOrBlank(),
            onClick = { updateCfg { it.copy(fontFile = null) } },
            label = { Text("跟随全局字体", maxLines = 1) },
        )
        fonts.forEach { font ->
            SettingsChoiceChip(
                selected = currentCfg.fontFile == font.fileName,
                onClick = { updateCfg { it.copy(fontFile = font.fileName) } },
                label = { Text(font.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }

    // 颜色、透明度与边框
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        SettingsChoiceChip(selected = !editDark, onClick = { editDark = false }, label = { Text("浅色配色") })
        SettingsChoiceChip(selected = editDark, onClick = { editDark = true }, label = { Text("深色配色") })
    }

    val bgAlphaVal = currentCfg.bgAlpha ?: if (editingDocked) 1f else 0.85f
    StudioSliderRow(
        title = "背景不透明度",
        valueLabel = "${(bgAlphaVal * 100f).roundToInt()}%",
        value = bgAlphaVal.coerceIn(0f, 1f),
        valueRange = 0f..1f,
        steps = 19,
    ) { v -> updateCfg { it.copy(bgAlpha = v) } }

    val borderWVal = currentCfg.borderWidthDp ?: 0f
    StudioSliderRow(
        title = "边框粗细",
        valueLabel = if (borderWVal <= 0f) "无边框" else String.format(Locale.US, "%.1f dp", borderWVal),
        value = borderWVal.coerceIn(0f, com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_BORDER_DP),
        valueRange = 0f..com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_BORDER_DP,
        steps = 5,
    ) { v -> updateCfg { it.copy(borderWidthDp = v) } }

    val visibleColorSlots = remember(borderWVal) {
        if (borderWVal > 0f) PreeditColorSlot.entries
        else listOf(PreeditColorSlot.TEXT, PreeditColorSlot.BG)
    }
    val effectiveColorSlot = if (activeColorSlot in visibleColorSlots) activeColorSlot else PreeditColorSlot.BG

    ScrollableRowWithHint {
        visibleColorSlots.forEach { slot ->
            val currentArgb = when (slot) {
                PreeditColorSlot.TEXT -> currentCfg.textArgbFor(editDark)
                PreeditColorSlot.BG -> currentCfg.bgArgbFor(editDark)
                PreeditColorSlot.BORDER -> currentCfg.borderArgbFor(editDark)
            }
            SettingsChoiceChip(
                selected = effectiveColorSlot == slot,
                onClick = { colorSlotName = slot.name },
                label = { Text(if (currentArgb != null) "${slot.label} *" else slot.label, maxLines = 1) },
            )
        }
    }

    val pickerCurrent = when (effectiveColorSlot) {
        PreeditColorSlot.TEXT -> currentCfg.textArgbFor(editDark)
        PreeditColorSlot.BG -> currentCfg.bgArgbFor(editDark)
        PreeditColorSlot.BORDER -> currentCfg.borderArgbFor(editDark)
    }
    val pickerFallback = when (effectiveColorSlot) {
        PreeditColorSlot.TEXT -> defaultTextColor.toArgb()
        PreeditColorSlot.BG -> defaultBgColor.toArgb()
        PreeditColorSlot.BORDER -> defaultTextColor.copy(alpha = 0.25f).toArgb()
    }
    StudioHsvaColorPicker(
        title = "${if (editingDocked) "贴边一体" else "悬浮窗口"} / ${if (editDark) "深色" else "浅色"} / ${effectiveColorSlot.label}",
        currentArgb = pickerCurrent,
        fallbackArgb = pickerFallback,
        includeAlpha = effectiveColorSlot != PreeditColorSlot.TEXT,
        onColorChange = { argb ->
            updateCfg { cur ->
                when (effectiveColorSlot) {
                    PreeditColorSlot.TEXT -> if (editDark) cur.copy(darkTextArgb = argb) else cur.copy(lightTextArgb = argb)
                    PreeditColorSlot.BG -> if (editDark) cur.copy(darkBgArgb = argb) else cur.copy(lightBgArgb = argb)
                    PreeditColorSlot.BORDER -> if (editDark) cur.copy(darkBorderArgb = argb) else cur.copy(lightBorderArgb = argb)
                }
            }
        },
        onReset = {
            updateCfg { cur ->
                when (effectiveColorSlot) {
                    PreeditColorSlot.TEXT -> if (editDark) cur.copy(darkTextArgb = null) else cur.copy(lightTextArgb = null)
                    PreeditColorSlot.BG -> if (editDark) cur.copy(darkBgArgb = null) else cur.copy(lightBgArgb = null)
                    PreeditColorSlot.BORDER -> if (editDark) cur.copy(darkBorderArgb = null) else cur.copy(lightBorderArgb = null)
                }
            }
        },
    )

    // 自定义背景图（浅色 / 深色分开）
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Text("编码区背景图片", style = MaterialTheme.typography.labelLarge)
    SkinImageSlotRow(
        title = "浅色背景图",
        subtitle = if (currentCfg.bgImageLightFile != null) "已设置（铺满编码区）" else "未设置",
        fileName = currentCfg.bgImageLightFile,
        onImport = {
            pendingBgDark = false
            bgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onClear = {
            currentCfg.bgImageLightFile?.let { StudioSkinImageManager.deleteFile(context, it) }
            updateCfg { it.copy(bgImageLightFile = null) }
        },
    )
    SkinImageSlotRow(
        title = "深色背景图",
        subtitle = if (currentCfg.bgImageDarkFile != null) "已设置" else "未设置（自动复用浅色图）",
        fileName = currentCfg.bgImageDarkFile,
        onImport = {
            pendingBgDark = true
            bgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onClear = {
            currentCfg.bgImageDarkFile?.let { StudioSkinImageManager.deleteFile(context, it) }
            updateCfg { it.copy(bgImageDarkFile = null) }
        },
    )
    if (currentCfg.bgImageLightFile != null || currentCfg.bgImageDarkFile != null) {
        val imgAlpha = currentCfg.bgImageAlpha ?: 1f
        StudioSliderRow(
            title = "背景图不透明度",
            valueLabel = "${(imgAlpha * 100f).roundToInt()}%",
            value = imgAlpha.coerceIn(0.1f, 1f),
            valueRange = 0.1f..1f,
            steps = 17,
        ) { v -> updateCfg { it.copy(bgImageAlpha = v) } }
    }
}

@Composable
private fun StudioCustomImageVeilSlider(dark: Boolean, onChanged: () -> Unit) {
    val context = LocalContext.current
    val title = if (dark) "深色遮罩" else "浅色遮罩"
    var veil by remember { mutableStateOf(com.kingzcheung.xime.ui.theme.CustomImageTheme.veil(context, dark)) }
    Row(
        modifier = Modifier
            .settingsSearchAnchor(title)
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (dark) "深色" else "浅色",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(40.dp),
        )
        Slider(
            value = veil,
            onValueChange = { veil = kotlin.math.round(it * 20f) / 20f },
            onValueChangeFinished = {
                com.kingzcheung.xime.ui.theme.CustomImageTheme.setVeil(context, dark, veil)
                com.kingzcheung.xime.ui.theme.KeyboardThemes.reload(context)
                onChanged()
            },
            valueRange = 0f..com.kingzcheung.xime.ui.theme.CustomImageTheme.MAX_VEIL,
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = title }
                .testTag(if (dark) "custom-image-veil-dark" else "custom-image-veil-light"),
        )
        Text(
            "${kotlin.math.round(veil * 100).toInt()}%",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp),
        )
    }
}

/**
 * 恢复原版「用自己的图片 + 多图轮播 + 浅/深色遮罩 + 动态背景（放大/缩小/平移/组合 + 慢/中/快速度 + 选区裁切）」。
 */
@Composable
private fun StudioCustomBackgroundAndMotionCard(
    context: Context,
    onThemeChanged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var themeTick by remember { mutableIntStateOf(0) }
    var hasImage by remember { mutableStateOf(com.kingzcheung.xime.ui.theme.CustomImageTheme.hasImage(context)) }
    var editing by remember { mutableStateOf<Pair<String, String>?>(null) }
    var editingSlide by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val currentThemeId = remember(themeTick) { SettingsPreferences.getKeyboardTheme(context) }
    val imageOn = currentThemeId == com.kingzcheung.xime.ui.theme.CustomImageTheme.ID
    val imageTheme = remember(currentThemeId, themeTick) {
        com.kingzcheung.xime.ui.theme.KeyboardThemes.getThemeById(currentThemeId).keyboardBackground?.type == "image"
    }
    val motion = com.kingzcheung.xime.ui.theme.rememberBackgroundMotionSettings()
    val slides = remember(motion.slides) {
        com.kingzcheung.xime.ui.theme.CustomImageTheme.slides(context, motion.slides)
    }

    fun notifyThemeUpdated() {
        themeTick++
        onThemeChanged()
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val base = com.kingzcheung.xime.ui.theme.CustomImageTheme.baseFor(context, currentThemeId)
        scope.launch {
            val imported = withContext(Dispatchers.IO) {
                runCatching { com.kingzcheung.xime.ui.theme.CustomImageTheme.importImage(context, uri) }
            }
            imported.onSuccess { editing = it to base }.onFailure {
                com.kingzcheung.xime.util.FileLogger.e("Appearance", "Custom background failed", it)
                com.kingzcheung.xime.ui.i18n.UiToast.makeText(context, "这张图片读不出来，换一张试试", Toast.LENGTH_LONG).show()
            }
        }
    }
    val slidePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(com.kingzcheung.xime.settings.BackgroundMotionPreferences.MAX_SLIDES),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                com.kingzcheung.xime.ui.theme.CustomImageTheme.addSlides(context, uris)
            }
            if (added < uris.size) {
                com.kingzcheung.xime.ui.i18n.UiToast.makeText(
                    context,
                    if (added == 0 && slides.size >= com.kingzcheung.xime.settings.BackgroundMotionPreferences.MAX_SLIDES) {
                        "最多 ${com.kingzcheung.xime.settings.BackgroundMotionPreferences.MAX_SLIDES + 1} 张"
                    } else {
                        "有 ${uris.size - added} 张没有加上"
                    },
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
    fun pickOne() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .settingsSearchAnchor("背景图片", bleed = 6.dp, bleedVertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                "背景图片与动态轮播",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
            val main = if (hasImage) com.kingzcheung.xime.ui.theme.CustomImageTheme.imageSource(context) else null
            if (main == null) {
                SettingsItem(
                    icon = Icons.TwoTone.Image,
                    title = "用自己的图片",
                    subtitle = "从相册选择照片或 GIF 动图做键盘背景，支持多图轮播与动态背景",
                    onClick = { pickOne() },
                    showArrow = true,
                )
            } else {
                SettingsToggleItem(
                    icon = Icons.TwoTone.Image,
                    title = "用自己的图片",
                    subtitle = if (imageOn) "换配色时保留背景图片" else "关着时用配色的底色",
                    checked = imageOn,
                    onCheckedChange = { on ->
                        if (on) {
                            com.kingzcheung.xime.ui.theme.KeyboardThemes.themes
                                .firstOrNull { it.id == currentThemeId }
                                ?.takeIf(com.kingzcheung.xime.ui.theme.CustomImageTheme::canUnderlay)
                                ?.let { com.kingzcheung.xime.ui.theme.CustomImageTheme.setBase(context, it.id) }
                            com.kingzcheung.xime.ui.theme.KeyboardThemes.reload(context)
                            SettingsPreferences.setKeyboardTheme(context, com.kingzcheung.xime.ui.theme.CustomImageTheme.ID)
                        } else {
                            val baseId = com.kingzcheung.xime.ui.theme.CustomImageTheme.baseFor(
                                context,
                                com.kingzcheung.xime.ui.theme.CustomImageTheme.ID,
                            )
                            SettingsPreferences.setKeyboardTheme(context, baseId)
                        }
                        notifyThemeUpdated()
                    },
                )
                BackgroundImageStrip(
                    main = main,
                    slides = slides,
                    imageOn = imageOn,
                    motionOn = motion.enabled,
                    onAdjust = {
                        editing = main to com.kingzcheung.xime.ui.theme.CustomImageTheme.baseFor(
                            context,
                            com.kingzcheung.xime.ui.theme.CustomImageTheme.ID,
                        )
                    },
                    onReplace = { pickOne() },
                    onRemoveMain = {
                        if (slides.isEmpty()) {
                            confirmDelete = true
                        } else {
                            scope.launch {
                                val promoted = withContext(Dispatchers.IO) {
                                    runCatching { com.kingzcheung.xime.ui.theme.CustomImageTheme.promoteNextSlide(context) }
                                }
                                promoted.onSuccess { moved ->
                                    if (!moved) {
                                        confirmDelete = true
                                        return@onSuccess
                                    }
                                    com.kingzcheung.xime.ui.theme.KeyboardThemes.reload(context)
                                    notifyThemeUpdated()
                                }.onFailure {
                                    com.kingzcheung.xime.util.FileLogger.e("Appearance", "Custom background promote failed", it)
                                    com.kingzcheung.xime.ui.i18n.UiToast.makeText(context, "没有删除成功，请重试", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    },
                    onAdd = { slidePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onRemoveSlide = { src ->
                        scope.launch(Dispatchers.IO) {
                            com.kingzcheung.xime.ui.theme.CustomImageTheme.removeSlide(context, src)
                        }
                    },
                    onAdjustSlide = { src -> editingSlide = src },
                    onApplySlideToOthers = { src ->
                        scope.launch(Dispatchers.IO) {
                            val placement = com.kingzcheung.xime.ui.theme.CustomImageTheme.slidePlacement(context, src)
                            runCatching {
                                slides.filter { it != src }.forEach {
                                    com.kingzcheung.xime.settings.BackgroundMotionPreferences.setSlidePlacement(context, it, placement)
                                }
                            }.onFailure { com.kingzcheung.xime.util.FileLogger.e("Appearance", "Slide placement save failed", it) }
                        }
                    },
                )
                if (imageOn) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Text("遮罩", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            "越高图片越淡、字越清楚",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        StudioCustomImageVeilSlider(dark = false, onChanged = ::notifyThemeUpdated)
                        StudioCustomImageVeilSlider(dark = true, onChanged = ::notifyThemeUpdated)
                    }
                }
            }
            if (imageTheme) {
                BackgroundMotionSettingsItems()
            }
        }
    }

    editing?.let { (src, base) ->
        val existing = src == com.kingzcheung.xime.ui.theme.CustomImageTheme.imageSource(context)
        CustomImageEditorSheet(
            src = src,
            baseThemeId = base,
            initial = if (existing) com.kingzcheung.xime.ui.theme.CustomImageTheme.placement(context)
            else com.kingzcheung.xime.ui.theme.ThemeImagePlacement.DEFAULT,
            onConfirm = { placement ->
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        runCatching { com.kingzcheung.xime.ui.theme.CustomImageTheme.commit(context, src, base, placement) }
                    }
                    saved.onSuccess {
                        com.kingzcheung.xime.ui.theme.KeyboardThemes.reload(context)
                        hasImage = true
                        editing = null
                        SettingsPreferences.setKeyboardTheme(context, com.kingzcheung.xime.ui.theme.CustomImageTheme.ID)
                        notifyThemeUpdated()
                    }.onFailure {
                        com.kingzcheung.xime.util.FileLogger.e("Appearance", "Custom background save failed", it)
                        com.kingzcheung.xime.ui.i18n.UiToast.makeText(context, "图片没有保存成功，请重试", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDismiss = {
                editing = null
                scope.launch(Dispatchers.IO) { com.kingzcheung.xime.ui.theme.CustomImageTheme.discard(context, src) }
            },
        )
    }

    editingSlide?.let { src ->
        CustomImageEditorSheet(
            src = src,
            baseThemeId = com.kingzcheung.xime.ui.theme.CustomImageTheme.baseFor(
                context,
                com.kingzcheung.xime.ui.theme.CustomImageTheme.ID,
            ),
            initial = remember(src) { com.kingzcheung.xime.ui.theme.CustomImageTheme.slidePlacement(context, src) },
            onConfirm = { placement ->
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        runCatching {
                            com.kingzcheung.xime.settings.BackgroundMotionPreferences.setSlidePlacement(context, src, placement)
                        }
                    }
                    saved.onSuccess { editingSlide = null }.onFailure {
                        com.kingzcheung.xime.util.FileLogger.e("Appearance", "Slide placement save failed", it)
                        com.kingzcheung.xime.ui.i18n.UiToast.makeText(context, "没有保存成功，请重试", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDismiss = { editingSlide = null },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除图片") },
            text = { Text("这是最后一张，删掉后就没有背景图片了。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        val deleted = withContext(Dispatchers.IO) {
                            runCatching { com.kingzcheung.xime.ui.theme.CustomImageTheme.delete(context) }
                        }
                        deleted.onSuccess { base ->
                            com.kingzcheung.xime.ui.theme.KeyboardThemes.reload(context)
                            hasImage = false
                            if (currentThemeId == com.kingzcheung.xime.ui.theme.CustomImageTheme.ID) {
                                SettingsPreferences.setKeyboardTheme(context, base)
                            }
                            notifyThemeUpdated()
                        }.onFailure {
                            com.kingzcheung.xime.util.FileLogger.e("Appearance", "Custom background delete failed", it)
                            com.kingzcheung.xime.ui.i18n.UiToast.makeText(context, "没有删除成功，请重试", Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}



