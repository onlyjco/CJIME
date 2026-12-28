package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.settings.StudioSkinPackageManager
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences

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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.kingzcheung.xime.ui.keyboard.drawStudioAnimatedSkin
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.settings.FrostedGlassConfig
import com.kingzcheung.xime.ui.theme.KeyboardColorScheme
import com.kingzcheung.xime.ui.theme.keyboardBackground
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
    CANDIDATE_BAR_BG("候选与强调色", "候选栏底色"),
    CANDIDATE_TEXT("候选与强调色", "候选普通词"),
    CANDIDATE_SELECTED("候选与强调色", "候选首选词"),
    TOOLBAR_ICON("候选与强调色", "工具栏图标色"),
    CLIPBOARD_CAPSULE_BG("候选与强调色", "剪贴板胶囊底色"),
    CLIPBOARD_CAPSULE_TEXT("候选与强调色", "剪贴板胶囊文字"),
    ACCENT("候选与强调色", "强调与光标色"),
    KEY_BG("按键与功能键", "普通按键底"),
    KEY_TEXT("按键与功能键", "按键主字色"),
    KEY_SUB_TEXT("按键与功能键", "角标/副字色"),
    FUNCTION_BG("按键与功能键", "功能键底色"),
    FUNCTION_TEXT("按键与功能键", "功能键字/图标"),
    ENTER_BG("按键与功能键", "回车/发送键底"),
}

internal fun StudioPaletteOverride.valueOf(slot: PaletteColorSlot): Int? = when (slot) {
    PaletteColorSlot.KEYBOARD_BG -> keyboardBgArgb
    PaletteColorSlot.BOTTOM_BAR_BG -> bottomBarBgArgb
    PaletteColorSlot.CANDIDATE_BAR_BG -> candidateBarBgArgb
    PaletteColorSlot.CANDIDATE_TEXT -> candidateTextArgb
    PaletteColorSlot.CANDIDATE_SELECTED -> candidateSelectedTextArgb
    PaletteColorSlot.TOOLBAR_ICON -> toolbarIconArgb
    PaletteColorSlot.CLIPBOARD_CAPSULE_BG -> clipboardCapsuleBgArgb
    PaletteColorSlot.CLIPBOARD_CAPSULE_TEXT -> clipboardCapsuleTextArgb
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
    PaletteColorSlot.CANDIDATE_TEXT -> copy(candidateTextArgb = argb)
    PaletteColorSlot.CANDIDATE_SELECTED -> copy(candidateSelectedTextArgb = argb)
    PaletteColorSlot.TOOLBAR_ICON -> copy(toolbarIconArgb = argb)
    PaletteColorSlot.CLIPBOARD_CAPSULE_BG -> copy(clipboardCapsuleBgArgb = argb)
    PaletteColorSlot.CLIPBOARD_CAPSULE_TEXT -> copy(clipboardCapsuleTextArgb = argb)
    PaletteColorSlot.ACCENT -> copy(accentArgb = argb)
    PaletteColorSlot.KEY_BG -> copy(keyBgArgb = argb)
    PaletteColorSlot.KEY_TEXT -> copy(keyTextArgb = argb)
    PaletteColorSlot.KEY_SUB_TEXT -> copy(keySubTextArgb = argb)
    PaletteColorSlot.FUNCTION_BG -> copy(functionKeyBgArgb = argb)
    PaletteColorSlot.FUNCTION_TEXT -> copy(functionKeyTextArgb = argb)
    PaletteColorSlot.ENTER_BG -> copy(enterKeyBgArgb = argb)
}

internal fun fallbackArgbForSlot(slot: PaletteColorSlot, scheme: KeyboardColorScheme, isDark: Boolean): Int {
    val neutralUiPalette = com.kingzcheung.xime.ui.theme.resolveNeutralCandidateInputPalette(isDark)
    val c = when (slot) {
        PaletteColorSlot.KEYBOARD_BG -> if (isDark) scheme.keyboardBgDark else scheme.keyboardBgLight
        PaletteColorSlot.BOTTOM_BAR_BG -> if (isDark) scheme.keyboardBgDark else scheme.keyboardBgLight
        PaletteColorSlot.CANDIDATE_BAR_BG -> if (isDark) scheme.candidateBarBgDark else scheme.candidateBarBgLight
        PaletteColorSlot.CANDIDATE_TEXT -> neutralUiPalette.candidateText
        PaletteColorSlot.CANDIDATE_SELECTED -> neutralUiPalette.selectedText
        PaletteColorSlot.TOOLBAR_ICON -> neutralUiPalette.candidateText
        PaletteColorSlot.CLIPBOARD_CAPSULE_BG -> neutralUiPalette.key
        PaletteColorSlot.CLIPBOARD_CAPSULE_TEXT -> neutralUiPalette.candidateText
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

private val STUDIO_SPECIAL_THEME_KEYS = setOf(
    "shift", "delete", "symbol", "number", "language", "back", "reset",
    "expand", "lock", "more", "symbol_lock",
)

/**
 * 解析单键在当前真实主题下默认使用的背景色或文字色，供单键取色器在「跟随主题默认」时
 * 准确展示当前主题原色取值并作为微调起点（替代写死的纯白/纯黑）。
 */
internal fun themeFallbackArgbForKey(
    scheme: KeyboardColorScheme,
    keyId: String,
    isDark: Boolean,
    isText: Boolean,
): Int {
    val slot = when {
        keyId == "enter" -> if (isText) PaletteColorSlot.FUNCTION_TEXT else PaletteColorSlot.ENTER_BG
        keyId in STUDIO_SPECIAL_THEME_KEYS -> if (isText) PaletteColorSlot.FUNCTION_TEXT else PaletteColorSlot.FUNCTION_BG
        else -> if (isText) PaletteColorSlot.KEY_TEXT else PaletteColorSlot.KEY_BG
    }
    return fallbackArgbForSlot(slot, scheme, isDark)
}

/**
 * 全自由 HSVA 滑块调色板面板：浅/深两套分开编辑，覆盖键盘、底栏、候选、强调色与全部按键类别。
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
    val functionSkinIds = KeyCustomStyleConfig.ALL_FUNCTION_IDS.toSet() +
        KeyCustomStyleConfig.EXTRA_FUNCTION_IDS +
        KeyCustomStyleConfig.GROUP_FUNCTION_SKIN_ID
    fun matchesActiveSlot(storageKey: String): Boolean {
        val bare = storageKey.substringAfterLast(':')
        return when (activeSlot) {
            PaletteColorSlot.KEY_BG, PaletteColorSlot.KEY_TEXT -> bare !in functionSkinIds
            PaletteColorSlot.FUNCTION_BG, PaletteColorSlot.FUNCTION_TEXT -> bare in functionSkinIds
            PaletteColorSlot.ENTER_BG -> bare == "enter"
            else -> false
        }
    }
    val maskedSkinKeys = if (isBgSlot && !customStyle.isUnifiedKeyOverlayActive(editDark)) {
        currentSkins.filter { (k, s) -> matchesActiveSlot(k) && (s.bgColorArgb != null || s.bgAlpha != null) }.keys
    } else if (isTextSlot) {
        currentSkins.filter { (k, s) -> matchesActiveSlot(k) && s.textColorArgb != null }.keys
    } else emptySet()
    val maskedByUnifiedOverlay = isBgSlot && customStyle.isUnifiedKeyOverlayActive(editDark)
    val maskedByTransparent = isBgSlot && customStyle.transparentKeys
    if (maskedSkinKeys.isNotEmpty() || maskedByUnifiedOverlay || maskedByTransparent) {
        val reasons = buildList {
            if (maskedByUnifiedOverlay) add("整图覆盖按键皮肤")
            if (maskedByTransparent) add("透明键帽")
            if (maskedSkinKeys.isNotEmpty()) {
                val visibleCount = maskedSkinKeys.count { !it.substringAfterLast(':').startsWith("_group_") }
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
                    if (maskedByUnifiedOverlay) {
                        OutlinedButton(
                            onClick = {
                                KeyCustomStyleStore.save(
                                    context,
                                    customStyle.withSkinImages { it.copy(unifiedKeyOverlayEnabled = false) },
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) { Text("关闭整图覆盖", fontSize = 12.sp) }
                    }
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

    // 彩色字体默认保留字体原色时，若用户正在调对应文字色槽，弹出清晰提示并提供一键切换入口。
    val activeSlotColorFontPreserve = !customStyle.activeTypography().overrideColorFont && when (activeSlot) {
        PaletteColorSlot.KEY_TEXT, PaletteColorSlot.FUNCTION_TEXT -> AppFonts.keyFontIsColor
        PaletteColorSlot.KEY_SUB_TEXT -> AppFonts.keyLabelFontIsColor
        PaletteColorSlot.CANDIDATE_TEXT, PaletteColorSlot.CANDIDATE_SELECTED -> AppFonts.candidateFontIsColor
        else -> false
    }
    if (activeSlotColorFontPreserve) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "当前使用彩色字体，默认保留字体原色；如需用此处自定义的${activeSlot.label}强行染色，请开启「自定义颜色覆盖」。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                OutlinedButton(
                    onClick = {
                        KeyCustomStyleStore.save(
                            context,
                            customStyle.withTypography { it.copy(overrideColorFont = true) },
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) { Text("开启彩色字体颜色覆盖", fontSize = 12.sp) }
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

    val activeSlotFile = when (fontTargetSlot) {
        "key" -> typo.keyFontFile
        "keyLabel" -> typo.keyLabelFontFile
        "candidate" -> typo.candidateFontFile
        "comment" -> typo.commentFontFile
        else -> typo.globalFontFile
    }
    val hasAnyFontAssigned = typo.globalFontFile != null ||
        typo.keyFontFile != null ||
        typo.keyLabelFontFile != null ||
        typo.candidateFontFile != null ||
        typo.commentFontFile != null

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (importedFonts.isNotEmpty() || hasAnyFontAssigned) {
                Text(
                    "字体应用部位（仅影响下方字体分配）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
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
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            }
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 28.dp),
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
                    StudioCompactResetButton("恢复默认") {
                        applyTypography { cur ->
                            when (fontTargetSlot) {
                                "key" -> cur.copy(keyFontFile = null)
                                "keyLabel" -> cur.copy(keyLabelFontFile = null)
                                "candidate" -> cur.copy(candidateFontFile = null)
                                "comment" -> cur.copy(commentFontFile = null)
                                else -> cur.copy(globalFontFile = null)
                            }
                        }
                    }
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    if (font.isRimeFont) "${font.displayName} [Rime 方案]" else font.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (font.isColorFont) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.tertiaryContainer,
                                    ) {
                                        Text(
                                            "彩色字体",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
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
                                    // 先保存清除全部角色引用（含嵌入/悬浮预编辑字体），再删除字体文件，避免悬空引用。
                                    val next = customStyle
                                        .withTypography { cur ->
                                            cur.copy(
                                                globalFontFile = cur.globalFontFile?.takeUnless { it == font.fileName },
                                                keyFontFile = cur.keyFontFile?.takeUnless { it == font.fileName },
                                                keyLabelFontFile = cur.keyLabelFontFile?.takeUnless { it == font.fileName },
                                                candidateFontFile = cur.candidateFontFile?.takeUnless { it == font.fileName },
                                                commentFontFile = cur.commentFontFile?.takeUnless { it == font.fileName },
                                            )
                                        }
                                        .withDockedPreedit { cur ->
                                            cur.copy(fontFile = cur.fontFile?.takeUnless { it == font.fileName })
                                        }
                                        .withFloatingPreedit { cur ->
                                            cur.copy(fontFile = cur.fontFile?.takeUnless { it == font.fileName })
                                        }
                                    KeyCustomStyleStore.save(context, next)
                                    val active = next.activeTypography()
                                    AppFonts.setStudioFontOverride(
                                        keyFontFile = active.resolvedKeyFont(),
                                        candidateFontFile = active.resolvedCandidateFont(),
                                        commentFontFile = active.resolvedCommentFont(),
                                        keyLabelFontFile = active.resolvedKeyLabelFont(),
                                    )
                                    StudioFontManager.deleteFont(context, font.fileName)
                                    fontListTick++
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

    val hasAssignedColorFont = remember(typo, fontListTick, AppFonts.keyFontIsColor, AppFonts.keyLabelFontIsColor, AppFonts.candidateFontIsColor, AppFonts.commentFontIsColor) {
        AppFonts.keyFontIsColor ||
            AppFonts.keyLabelFontIsColor ||
            AppFonts.candidateFontIsColor ||
            AppFonts.commentFontIsColor ||
            listOf(typo.globalFontFile, typo.keyFontFile, typo.keyLabelFontFile, typo.candidateFontFile, typo.commentFontFile)
                .any { StudioFontManager.isColorFont(context, it) }
    }
    if (hasAssignedColorFont || typo.overrideColorFont) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "彩色字体配色模式",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.settingsSearchAnchor("彩色字体配色模式", bleed = 6.dp, bleedVertical = 4.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsChoiceChip(
                        selected = !typo.overrideColorFont,
                        onClick = { applyTypography { it.copy(overrideColorFont = false) } },
                        label = "保留字体原色",
                    )
                    SettingsChoiceChip(
                        selected = typo.overrideColorFont,
                        onClick = { applyTypography { it.copy(overrideColorFont = true) } },
                        label = "用自定义色覆盖",
                    )
                }
                Text(
                    if (!typo.overrideColorFont) {
                        "默认模式：完整保留彩色字体的自带配色，不叠加自定义按键文字色或元音标红，避免字色被弄脏或半变色。"
                    } else {
                        "单色覆盖模式：将彩色字形统一按全局调色与单键皮肤的文字颜色（含透明度）重新染色。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    // ── 2. 各处文字大小与粗细滑块 ──
    val defaultKeyTypoGroup = remember(context) {
        val schemaId = SettingsPreferences.getCurrentSchema(context)
        val layoutKind = com.kingzcheung.xime.settings.InputProfiles.current(schemaId, false).layout.kind
        if (layoutKind == com.kingzcheung.xime.settings.LayoutKind.T9 ||
            layoutKind == com.kingzcheung.xime.settings.LayoutKind.STROKE_KEYPAD
        ) "nine" else "letter"
    }
    var keyTypoGroup by rememberSaveable { mutableStateOf(defaultKeyTypoGroup) }
    val letterKeyCustomized = typo.keyTextScale != null || typo.keyTextWeight != null ||
        typo.keyTextOffsetYDp != null || typo.keySubTextScale != null || typo.keySubTextWeight != null
    val nineKeyCustomized = typo.t9KeyTextScale != null || typo.t9KeyTextWeight != null ||
        typo.t9KeySubTextScale != null || typo.t9KeySubTextWeight != null

    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("各处文字大小与粗细", style = MaterialTheme.typography.labelLarge)
        if (!typo.isEmpty) {
            StudioCompactResetButton("全部恢复默认") {
                val next = customStyle.resetTypography()
                KeyCustomStyleStore.save(context, next)
                AppFonts.setStudioFontOverride(null, null, null)
            }
        }
    }
    Text(
        "说明：系统字体与可变字体支持 100–900 多档粗细；普通静态 .ttf 导入字体通常在 600 以上触发加粗。字母键盘与九键/笔画分别调节互不影响。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsChoiceChip(
            selected = keyTypoGroup == "letter",
            onClick = { keyTypoGroup = "letter" },
            label = "字母键盘" + if (letterKeyCustomized) "（已调）" else "",
        )
        SettingsChoiceChip(
            selected = keyTypoGroup == "nine",
            onClick = { keyTypoGroup = "nine" },
            label = "九键 / 笔画" + if (nineKeyCustomized) "（已调）" else "",
        )
    }

    val editingNine = keyTypoGroup == "nine"
    Column(modifier = Modifier.fillMaxWidth().settingsSearchAnchor("按键字号", bleed = 6.dp, bleedVertical = 4.dp)) {
        TypographyScaleAndWeightBlock(
            title = if (editingNine) "九键 / 笔画主字" else "字母键盘主字",
            scale = if (editingNine) typo.t9KeyTextScale else typo.keyTextScale,
            maxScale = StudioTypographyConfig.MAX_TEXT_SCALE,
            weight = if (editingNine) typo.t9KeyTextWeight else typo.keyTextWeight,
            offsetYDp = if (editingNine) null else typo.keyTextOffsetYDp,
            onScaleChange = { v ->
                applyTypography { if (editingNine) it.copy(t9KeyTextScale = v) else it.copy(keyTextScale = v) }
            },
            onWeightChange = { w ->
                applyTypography { if (editingNine) it.copy(t9KeyTextWeight = w) else it.copy(keyTextWeight = w) }
            },
            onOffsetYChange = if (editingNine) null else { v ->
                applyTypography { it.copy(keyTextOffsetYDp = v) }
            },
            onReset = {
                applyTypography {
                    if (editingNine) it.copy(t9KeyTextScale = null, t9KeyTextWeight = null)
                    else it.copy(keyTextScale = null, keyTextWeight = null, keyTextOffsetYDp = null)
                }
            },
        )
    }

    TypographyScaleAndWeightBlock(
        title = if (editingNine) "九键 / 笔画角标" else "字母键盘角标 / 上滑副字",
        scale = if (editingNine) typo.t9KeySubTextScale else typo.keySubTextScale,
        maxScale = StudioTypographyConfig.MAX_SUB_TEXT_SCALE,
        weight = if (editingNine) typo.t9KeySubTextWeight else typo.keySubTextWeight,
        onScaleChange = { v ->
            applyTypography { if (editingNine) it.copy(t9KeySubTextScale = v) else it.copy(keySubTextScale = v) }
        },
        onWeightChange = { w ->
            applyTypography { if (editingNine) it.copy(t9KeySubTextWeight = w) else it.copy(keySubTextWeight = w) }
        },
        onReset = {
            applyTypography {
                if (editingNine) it.copy(t9KeySubTextScale = null, t9KeySubTextWeight = null)
                else it.copy(keySubTextScale = null, keySubTextWeight = null)
            }
        },
    )

    if (inputSettings != null) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        val emojiPct = (inputSettings.emojiSizeScale * 100f / 5f).roundToInt() * 5
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 28.dp)
                .settingsSearchAnchor("Emoji 显示大小", bleed = 6.dp, bleedVertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Emoji 显示大小", style = MaterialTheme.typography.labelLarge)
            if (emojiPct != 100) {
                StudioCompactResetButton("恢复默认") {
                    KeyboardInputPreferences.update(context) { copy(emojiSizeScale = 1.0f) }
                }
            }
        }
        StudioSliderRow(
            title = "缩放倍率",
            valueLabel = "$emojiPct%",
            value = emojiPct.toFloat().coerceIn(75f, 220f),
            valueRange = 75f..220f,
            steps = 28,
            onReset = if (emojiPct != 100) ({
                KeyboardInputPreferences.update(context) { copy(emojiSizeScale = 1.0f) }
            }) else null,
        ) {
            val snapped = (it / 5f).roundToInt() * 5 / 100f
            KeyboardInputPreferences.update(context) { copy(emojiSizeScale = snapped) }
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
                onClick = { KeyboardInputPreferences.update(context) { copy(uppercaseKeyLabels = false, chineseUppercaseKeyLabels = false) } },
                label = { Text("默认（跟随 Shift）", maxLines = 1) },
            )
            SettingsChoiceChip(
                selected = inputSettings.uppercaseKeyLabels,
                onClick = { KeyboardInputPreferences.update(context) { copy(uppercaseKeyLabels = true, chineseUppercaseKeyLabels = false) } },
                label = { Text("一律大写", maxLines = 1) },
            )
            SettingsChoiceChip(
                selected = !inputSettings.uppercaseKeyLabels && inputSettings.chineseUppercaseKeyLabels,
                onClick = { KeyboardInputPreferences.update(context) { copy(uppercaseKeyLabels = false, chineseUppercaseKeyLabels = true) } },
                label = { Text("仅中文大写", maxLines = 1) },
            )
        }

        StudioSwitchRow(
            "功能键仅显示图标",
            "隐藏删除「清空」等提示字，空格平时只留图标，切语言时短暂闪显",
            inputSettings.hideFunctionKeyHints,
            searchAliases = listOf("隐藏功能键提示字", "功能键不显示提示字"),
        ) {
            KeyboardInputPreferences.update(context) { copy(hideFunctionKeyHints = it) }
        }
        val cornerChanged = kotlin.math.abs(inputSettings.cornerHintOpacity - 1f) > 0.03f ||
            customStyle.upCornerAlign != null || customStyle.downCornerAlign != null
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 28.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("角标样式与位置", style = MaterialTheme.typography.labelLarge)
            if (cornerChanged) {
                StudioCompactResetButton("恢复默认") {
                    KeyboardInputPreferences.update(context) { copy(cornerHintOpacity = 1f) }
                    KeyCustomStyleStore.save(context, customStyle.copy(upCornerAlign = null, downCornerAlign = null))
                }
            }
        }
        StudioSwitchRow(
            "上方角标提示",
            if (inputSettings.hideCornerDisablesSwipe) "已开启「隐藏角标时停用滑动」，关闭后将同步停用上角标滑动触发"
            else "在键面显示右上角标；关闭后仅隐藏显示，仍可盲滑或长按输入",
            inputSettings.swipeUpHints,
            searchAliases = listOf("上角标", "隐藏上角标"),
        ) {
            com.kingzcheung.xime.settings.SettingsPreferences.setSwipeUpHintsEnabled(context, it)
        }
        StudioSwitchRow(
            "下方角标提示",
            if (inputSettings.hideCornerDisablesSwipe) "已开启「隐藏角标时停用滑动」，关闭后将同步停用下角标滑动触发"
            else "在键面显示左下角标；关闭后仅隐藏显示，仍可盲滑或长按输入",
            inputSettings.swipeDownHints,
            searchAliases = listOf("下角标", "隐藏下角标"),
        ) {
            com.kingzcheung.xime.settings.SettingsPreferences.setSwipeDownHintsEnabled(context, it)
        }
        StudioSwitchRow(
            title = "隐藏角标时同步关闭对应滑动触发",
            subtitle = "关闭时仅隐藏键面显示，仍可上下盲滑输入；开启后隐藏哪一侧角标，该侧的角标滑动输入也一并停用",
            checked = inputSettings.hideCornerDisablesSwipe,
        ) { enabled ->
            KeyboardInputPreferences.update(context) { copy(hideCornerDisablesSwipe = enabled) }
        }
        StudioSliderRow(
            title = "角标不透明度",
            valueLabel = "${(inputSettings.cornerHintOpacity * 100).roundToInt()}%",
            value = inputSettings.cornerHintOpacity,
            valueRange = 0.1f..1.0f,
            steps = 17,
            onReset = if (kotlin.math.abs(inputSettings.cornerHintOpacity - 1f) > 0.01f) ({
                KeyboardInputPreferences.update(context) { copy(cornerHintOpacity = 1f) }
            }) else null,
        ) { KeyboardInputPreferences.update(context) { copy(cornerHintOpacity = (it * 20f).roundToInt() / 20f) } }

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

/** 紧凑型标题行重置按钮：不触发 Material 3 TextButton 的 48dp 最小占位高度，防止显隐时画面上下跳动。 */
@Composable
private fun StudioCompactResetButton(
    text: String,
    fontSize: androidx.compose.ui.unit.TextUnit = 12.sp,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.primary,
        fontSize = fontSize,
        lineHeight = (fontSize.value + 4f).sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
private fun TypographyScaleAndWeightBlock(
    title: String,
    scale: Float?,
    maxScale: Float,
    weight: Int?,
    offsetYDp: Float? = null,
    onScaleChange: (Float) -> Unit,
    onWeightChange: (Int?) -> Unit,
    onOffsetYChange: ((Float) -> Unit)? = null,
    onReset: () -> Unit,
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
                modifier = Modifier.fillMaxWidth().heightIn(min = 26.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                if (scale != null || weight != null || (onOffsetYChange != null && offsetYDp != null)) {
                    ResetDefaultCapsuleButton(onClick = onReset)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("字号缩放", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (scale != null) {
                        ResetDefaultCapsuleButton { onScaleChange(1f) }
                    }
                    Text(
                        if (scale == null) "默认（100%）" else "${(shownScale * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Slider(
                value = shownScale.coerceIn(StudioTypographyConfig.MIN_TEXT_SCALE, maxScale),
                onValueChange = onScaleChange,
                valueRange = StudioTypographyConfig.MIN_TEXT_SCALE..maxScale,
                steps = (((maxScale - StudioTypographyConfig.MIN_TEXT_SCALE) / 0.05f).roundToInt() - 1).coerceAtLeast(1),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("文字粗细", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (weight != null) {
                        ResetDefaultCapsuleButton { onWeightChange(400) }
                    }
                    Text(weightLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            Slider(
                value = shownWeight.toFloat().coerceIn(100f, 900f),
                onValueChange = { v -> onWeightChange(((v / 100f).roundToInt() * 100).coerceIn(100, 900)) },
                valueRange = 100f..900f,
                steps = 7,
            )
            if (onOffsetYChange != null) {
                val shownOffsetY = offsetYDp ?: 0f
                val offsetLabel = when {
                    offsetYDp == null || offsetYDp == 0f -> "默认（0 dp）"
                    offsetYDp < 0f -> "上移 ${String.format(java.util.Locale.US, "%.1f", -offsetYDp)} dp"
                    else -> "下移 ${String.format(java.util.Locale.US, "%.1f", offsetYDp)} dp"
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("主字上下偏移", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (offsetYDp != null && kotlin.math.abs(offsetYDp) > 0.05f) {
                            ResetDefaultCapsuleButton { onOffsetYChange(0f) }
                        }
                        Text(offsetLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Slider(
                    value = shownOffsetY.coerceIn(StudioTypographyConfig.MIN_OFFSET_Y_DP, StudioTypographyConfig.MAX_OFFSET_Y_DP),
                    onValueChange = onOffsetYChange,
                    valueRange = StudioTypographyConfig.MIN_OFFSET_Y_DP..StudioTypographyConfig.MAX_OFFSET_Y_DP,
                    steps = (((StudioTypographyConfig.MAX_OFFSET_Y_DP - StudioTypographyConfig.MIN_OFFSET_Y_DP) / 0.5f).roundToInt() - 1).coerceAtLeast(1),
                )
            }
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
    var editingAnimatedUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var editingExistingFileName by remember { mutableStateOf<String?>(null) }
    var editingExistingIsAnimated by remember { mutableStateOf(false) }
    var editingInitialCrop by remember { mutableStateOf<com.kingzcheung.xime.settings.StudioImageCropTransform?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun closeOverlayEditor() {
        editingTarget = null
        editingBitmap?.recycle()
        editingBitmap = null
        editingAnimatedUri = null
        editingExistingFileName = null
        editingExistingIsAnimated = false
        editingInitialCrop = null
    }

    fun applyOverlayFile(
        target: SkinCropTarget,
        fileName: String,
        crop: com.kingzcheung.xime.settings.StudioImageCropTransform?,
        toastText: String,
    ) {
        val oldFile = when (target) {
            SkinCropTarget.UNIFIED_KEY_OVERLAY_LIGHT -> skins.unifiedKeyOverlayLightFile
            SkinCropTarget.UNIFIED_KEY_OVERLAY_DARK -> skins.unifiedKeyOverlayDarkFile
            else -> null
        }
        val next = customStyle.withSkinImages { cur ->
            when (target) {
                SkinCropTarget.UNIFIED_KEY_OVERLAY_LIGHT -> cur.copy(
                    unifiedKeyOverlayEnabled = true,
                    unifiedKeyOverlayLightFile = fileName,
                    unifiedKeyOverlayLightCrop = crop,
                )
                SkinCropTarget.UNIFIED_KEY_OVERLAY_DARK -> cur.copy(
                    unifiedKeyOverlayEnabled = true,
                    unifiedKeyOverlayDarkEnabled = true,
                    unifiedKeyOverlayDarkFile = fileName,
                    unifiedKeyOverlayDarkCrop = crop,
                )
                else -> cur
            }
        }
        KeyCustomStyleStore.save(context, next)
        if (oldFile != null && oldFile != fileName) {
            StudioSkinPackageManager.deleteSkinImageIfUnused(context, next, oldFile)
        }
        Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val target = pendingTargetName?.let { name -> SkinCropTarget.entries.firstOrNull { it.name == name } }
        pendingTargetName = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val isAnimated = withContext(Dispatchers.IO) {
                StudioSkinImageManager.detectAnimatedUri(context, uri) != null
            }
            val decoded = withContext(Dispatchers.IO) { StudioSkinImageManager.decodePreviewBitmap(context, uri) }
            decoded.onSuccess { bmp ->
                editingBitmap?.recycle()
                editingBitmap = bmp
                editingTarget = target
                editingAnimatedUri = if (isAnimated) uri else null
                editingExistingFileName = null
                editingExistingIsAnimated = false
                editingInitialCrop = null
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "读取图片失败", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun launchCropFor(target: SkinCropTarget) {
        pendingTargetName = target.name
        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    fun launchAdjustOverlay(
        target: SkinCropTarget,
        fileName: String,
        currentCrop: com.kingzcheung.xime.settings.StudioImageCropTransform?,
    ) {
        scope.launch {
            val decoded = withContext(Dispatchers.IO) {
                val file = StudioSkinImageManager.resolveFile(context, fileName)
                    ?: return@withContext Result.failure<Pair<android.graphics.Bitmap, Boolean>>(IllegalStateException("贴图文件不存在"))
                val isAnim = StudioSkinImageManager.detectAnimatedFile(file) != null
                StudioSkinImageManager.decodePreviewBitmap(file).map { it to isAnim }
            }
            decoded.onSuccess { (bmp, isAnim) ->
                editingBitmap?.recycle()
                editingBitmap = bmp
                editingTarget = target
                editingAnimatedUri = null
                editingExistingFileName = fileName
                editingExistingIsAnimated = isAnim
                editingInitialCrop = currentCrop
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "读取贴图失败", Toast.LENGTH_LONG).show()
            }
        }
    }

    val activeTarget = editingTarget
    val activeBitmap = editingBitmap
    if (activeTarget != null && activeBitmap != null) {
        val isDarkTarget = activeTarget == SkinCropTarget.UNIFIED_KEY_OVERLAY_DARK ||
            (activeTarget != SkinCropTarget.UNIFIED_KEY_OVERLAY_LIGHT && isDark)
        val isAnim = editingAnimatedUri != null || editingExistingIsAnimated
        val animFile = remember(editingExistingFileName, editingExistingIsAnimated) {
            if (editingExistingIsAnimated) {
                editingExistingFileName?.let { StudioSkinImageManager.resolveFile(context, it) }
            } else null
        }
        val keyBodyMetrics = rememberStudioKeyBodyMetrics(context)
        val overlayAspectOverride = if (activeTarget.isKeyboardBg) {
            keyBodyMetrics.unifiedOverlayAspectRatio()
        } else {
            null
        }
        val (outW, outH) = remember(activeTarget, overlayAspectOverride) {
            resolveCropOutputSize(activeTarget, overlayAspectOverride)
        }
        StudioSkinEditorDialog(
            target = activeTarget,
            sourceBitmap = activeBitmap,
            isDarkPreview = isDarkTarget,
            saving = saving,
            isAnimated = isAnim,
            isReAdjust = editingExistingFileName != null,
            initialCrop = editingInitialCrop,
            animatedPreviewUri = editingAnimatedUri,
            animatedPreviewFile = animFile,
            aspectRatioOverride = overlayAspectOverride,
            onDismiss = { closeOverlayEditor() },
            onConfirm = { scale, panX, panY, _ ->
                val crop = com.kingzcheung.xime.settings.StudioImageCropTransform(scale, panX, panY).normalized()
                val reAdjustFile = editingExistingFileName
                val animUri = editingAnimatedUri
                if (reAdjustFile != null) {
                    val next = customStyle.withSkinImages { cur ->
                        when (activeTarget) {
                            SkinCropTarget.UNIFIED_KEY_OVERLAY_LIGHT -> cur.copy(unifiedKeyOverlayLightCrop = crop)
                            SkinCropTarget.UNIFIED_KEY_OVERLAY_DARK -> cur.copy(unifiedKeyOverlayDarkCrop = crop)
                            else -> cur
                        }
                    }
                    KeyCustomStyleStore.save(context, next)
                    Toast.makeText(context, "已更新整图取景位置", Toast.LENGTH_SHORT).show()
                    closeOverlayEditor()
                    return@StudioSkinEditorDialog
                }
                saving = true
                val isOverlayTarget = activeTarget == SkinCropTarget.UNIFIED_KEY_OVERLAY_LIGHT ||
                    activeTarget == SkinCropTarget.UNIFIED_KEY_OVERLAY_DARK
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        if (animUri != null) {
                            val maxBytes = when (activeTarget) {
                                SkinCropTarget.UNIFIED_KEY_OVERLAY_LIGHT,
                                SkinCropTarget.UNIFIED_KEY_OVERLAY_DARK,
                                -> StudioSkinImageManager.MAX_OVERLAY_ANIMATED_BYTES
                                else -> StudioSkinImageManager.MAX_KEY_ANIMATED_BYTES
                            }
                            StudioSkinImageManager.importAnimatedImage(
                                context = context,
                                uri = animUri,
                                prefix = activeTarget.prefix,
                                maxBytes = maxBytes,
                                bucket = com.kingzcheung.xime.settings.StudioSkinImageBucket.BACKGROUND,
                            )
                        } else if (isOverlayTarget) {
                            StudioSkinImageManager.saveUncroppedStaticImage(
                                context = context,
                                source = activeBitmap,
                                maxSide = 1280,
                                prefix = activeTarget.prefix,
                                preserveTransparency = activeTarget.preserveAlpha,
                                bucket = com.kingzcheung.xime.settings.StudioSkinImageBucket.BACKGROUND,
                            )
                        } else {
                            StudioSkinImageManager.renderAndSaveCropped(
                                context = context,
                                source = activeBitmap,
                                targetWidth = outW,
                                targetHeight = outH,
                                scale = scale,
                                panXFraction = panX,
                                panYFraction = panY,
                                prefix = activeTarget.prefix,
                                preserveTransparency = activeTarget.preserveAlpha,
                            )
                        }
                    }
                    saving = false
                    saved.onSuccess { fileName ->
                        if (animUri != null) {
                            applyOverlayFile(activeTarget, fileName, crop, "已导入并应用动态整图按键皮肤")
                        } else if (isOverlayTarget) {
                            applyOverlayFile(activeTarget, fileName, crop, "已应用整图按键皮肤（可随时调位置）")
                        } else {
                            applyOverlayFile(activeTarget, fileName, null, "已裁剪并应用图片皮肤")
                        }
                        closeOverlayEditor()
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

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (skins.unifiedKeyOverlayEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        KeyCustomStyleStore.save(
                            context,
                            customStyle.withSkinImages { it.copy(unifiedKeyOverlayEnabled = !it.unifiedKeyOverlayEnabled) },
                        )
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                        .settingsSearchAnchor("整图覆盖按键皮肤", bleed = 6.dp, bleedVertical = 4.dp),
                ) {
                    Text(
                        "整图覆盖按键皮肤",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        "用一张完整图片铺满全部按键表面，任意调整按键宽高或行高都不会拉伸错位",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = skins.unifiedKeyOverlayEnabled,
                    onCheckedChange = { enabled ->
                        KeyCustomStyleStore.save(
                            context,
                            customStyle.withSkinImages { it.copy(unifiedKeyOverlayEnabled = enabled) },
                        )
                    },
                )
            }

            if (skins.unifiedKeyOverlayEnabled) {
                Text(
                    if (skins.unifiedKeyOverlayAllowSingleKey) {
                        "当前已开启「允许单键皮肤叠加/覆盖」：个别按键的单键背景色与贴图会叠加显示在全局整图之上（可在单键皮肤中单独隐藏某键整图）。"
                    } else {
                        "开启后将暂时暂停各按键的独立底色与单键贴图（数据保留，关闭即恢复），单键文字色、图标色与宽窄圆角继续生效；如需叠加上个别按键的自定义，可打开下方开关。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            KeyCustomStyleStore.save(
                                context,
                                customStyle.withSkinImages { it.copy(unifiedKeyOverlayAllowSingleKey = !it.unifiedKeyOverlayAllowSingleKey) },
                            )
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            "允许单键皮肤叠加/覆盖",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            "保留原有单键设置不丢失；开启后不透明单键底色/贴图覆盖整图，半透明或透明 PNG 叠在整图之上",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = skins.unifiedKeyOverlayAllowSingleKey,
                        onCheckedChange = { allow ->
                            KeyCustomStyleStore.save(
                                context,
                                customStyle.withSkinImages { it.copy(unifiedKeyOverlayAllowSingleKey = allow) },
                            )
                        },
                    )
                }

                if (skins.unifiedKeyOverlayAllowSingleKey) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "整图与单键图层顺序",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SettingsChoiceChip(
                                selected = !skins.unifiedKeyOverlayOnTop,
                                onClick = {
                                    KeyCustomStyleStore.save(
                                        context,
                                        customStyle.withSkinImages { it.copy(unifiedKeyOverlayOnTop = false) },
                                    )
                                },
                                label = { Text("整图在单键下方（默认）") },
                            )
                            SettingsChoiceChip(
                                selected = skins.unifiedKeyOverlayOnTop,
                                onClick = {
                                    KeyCustomStyleStore.save(
                                        context,
                                        customStyle.withSkinImages { it.copy(unifiedKeyOverlayOnTop = true) },
                                    )
                                },
                                label = { Text("整图在单键上方") },
                            )
                        }
                        Text(
                            if (skins.unifiedKeyOverlayOnTop) {
                                "当前：整图盖在单键贴图之上，适合用透明 PNG 整图做前景装饰。"
                            } else {
                                "当前：单键贴图盖在整图之上，适合整图作为全局背景底图。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                val lightOverlayFile = skins.unifiedKeyOverlayLightFile
                val lightOverlayAnimated = com.kingzcheung.xime.settings.rememberIsAnimatedSkinFile(lightOverlayFile)
                SkinImageSlotRow(
                    title = if (skins.unifiedKeyOverlayDarkEnabled) "浅色整图按键皮肤" else "整图按键皮肤（浅/深共用）",
                    subtitle = when {
                        lightOverlayFile == null -> "未设置（点击选图）"
                        lightOverlayAnimated -> "已应用动态整图（可随时调位置）"
                        else -> "已应用整图覆盖（可随时调位置）"
                    },
                    fileName = lightOverlayFile,
                    onAdjustCrop = if (lightOverlayFile != null) {
                        {
                            launchAdjustOverlay(
                                SkinCropTarget.UNIFIED_KEY_OVERLAY_LIGHT,
                                lightOverlayFile,
                                skins.unifiedKeyOverlayLightCrop,
                            )
                        }
                    } else null,
                    onImport = { launchCropFor(SkinCropTarget.UNIFIED_KEY_OVERLAY_LIGHT) },
                    onClear = {
                        val oldFile = skins.unifiedKeyOverlayLightFile
                        val next = customStyle.withSkinImages {
                            it.copy(unifiedKeyOverlayLightFile = null, unifiedKeyOverlayLightCrop = null)
                        }
                        KeyCustomStyleStore.save(context, next)
                        if (oldFile != null && oldFile !in com.kingzcheung.xime.settings.StudioSkinPackageManager.referencedSkinImageNames(next)) {
                            StudioSkinImageManager.deleteFile(context, oldFile)
                        }
                    },
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            KeyCustomStyleStore.save(
                                context,
                                customStyle.withSkinImages { it.copy(unifiedKeyOverlayDarkEnabled = !it.unifiedKeyOverlayDarkEnabled) },
                            )
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            "深色模式单独使用另一张图",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            if (skins.unifiedKeyOverlayDarkEnabled) "深色模式下将使用下方单独指定的图片" else "关闭时浅色与深色模式共用同一张整图",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = skins.unifiedKeyOverlayDarkEnabled,
                        onCheckedChange = { enabled ->
                            KeyCustomStyleStore.save(
                                context,
                                customStyle.withSkinImages { it.copy(unifiedKeyOverlayDarkEnabled = enabled) },
                            )
                        },
                    )
                }

                if (skins.unifiedKeyOverlayDarkEnabled) {
                    val darkOverlayFile = skins.unifiedKeyOverlayDarkFile
                    val darkOverlayAnimated = com.kingzcheung.xime.settings.rememberIsAnimatedSkinFile(darkOverlayFile)
                    SkinImageSlotRow(
                        title = "深色专用整图按键皮肤",
                        subtitle = when {
                            darkOverlayFile == null -> "未设置（点击选图，留空则临时沿用主图）"
                            darkOverlayAnimated -> "已应用深色动态整图（可随时调位置）"
                            else -> "已设置深色专用整图（可随时调位置）"
                        },
                        fileName = darkOverlayFile,
                        canClear = darkOverlayFile != null,
                        onAdjustCrop = if (darkOverlayFile != null) {
                            {
                                launchAdjustOverlay(
                                    SkinCropTarget.UNIFIED_KEY_OVERLAY_DARK,
                                    darkOverlayFile,
                                    skins.unifiedKeyOverlayDarkCrop,
                                )
                            }
                        } else null,
                        onImport = { launchCropFor(SkinCropTarget.UNIFIED_KEY_OVERLAY_DARK) },
                        onClear = {
                            val oldFile = skins.unifiedKeyOverlayDarkFile
                            val next = customStyle.withSkinImages {
                                it.copy(unifiedKeyOverlayDarkFile = null, unifiedKeyOverlayDarkCrop = null)
                            }
                            KeyCustomStyleStore.save(context, next)
                            if (oldFile != null && oldFile !in com.kingzcheung.xime.settings.StudioSkinPackageManager.referencedSkinImageNames(next)) {
                                StudioSkinImageManager.deleteFile(context, oldFile)
                            }
                        },
                    )
                }

                if (skins.unifiedKeyOverlayLightFile != null || (skins.unifiedKeyOverlayDarkEnabled && skins.unifiedKeyOverlayDarkFile != null)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("整图按键不透明度", style = MaterialTheme.typography.bodySmall)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (kotlin.math.abs(skins.unifiedKeyOverlayAlpha - 1.0f) > 0.01f) {
                                    ResetDefaultCapsuleButton {
                                        KeyCustomStyleStore.save(context, customStyle.withSkinImages { it.copy(unifiedKeyOverlayAlpha = 1.0f) })
                                    }
                                }
                                Text(
                                    "${(skins.unifiedKeyOverlayAlpha * 100f).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Slider(
                            value = skins.unifiedKeyOverlayAlpha,
                            onValueChange = { v ->
                                KeyCustomStyleStore.save(context, customStyle.withSkinImages { it.copy(unifiedKeyOverlayAlpha = v) })
                            },
                            valueRange = 0.1f..1.0f,
                            steps = 17,
                        )
                    }
                }
            } else {
                Text(
                    "如需给单个按键换独立贴图或底色，请直接在上方预览图点选按键并切到「单键皮肤」。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    val hasAnySkinImageOrVeil = skins.unifiedKeyOverlayEnabled ||
        skins.unifiedKeyOverlayDarkEnabled ||
        skins.unifiedKeyOverlayLightFile != null || skins.unifiedKeyOverlayDarkFile != null ||
        kotlin.math.abs(skins.unifiedKeyOverlayAlpha - 1f) > 0.02f ||
        kotlin.math.abs(skins.keyImageAlpha - 1f) > 0.02f
    var confirmClearAllImages by remember { mutableStateOf(false) }
    if (confirmClearAllImages) {
        AlertDialog(
            onDismissRequest = { confirmClearAllImages = false },
            title = { Text("清空整图覆盖按键皮肤？") },
            text = { Text("将移除整图覆盖按键皮肤并恢复默认不透明度（不会影响单键贴图与键盘背景图）。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearAllImages = false
                    val candidatesToRemove = listOfNotNull(
                        skins.unifiedKeyOverlayLightFile,
                        skins.unifiedKeyOverlayDarkFile,
                    ).distinct()
                    val next = customStyle.withSkinImages { StudioSkinImagesConfig.EMPTY }
                    KeyCustomStyleStore.save(context, next)
                    val stillReferenced = com.kingzcheung.xime.settings.StudioSkinPackageManager.referencedSkinImageNames(next)
                    candidatesToRemove.filterNot { it in stillReferenced }.forEach {
                        StudioSkinImageManager.deleteFile(context, it)
                    }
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
            Text("清空整图覆盖按键皮肤")
        }
    }
}

@Composable
internal fun SkinImageSlotRow(
    title: String,
    subtitle: String,
    fileName: String?,
    canClear: Boolean = fileName != null,
    onAdjustCrop: (() -> Unit)? = null,
    onImport: () -> Unit,
    onClear: () -> Unit,
) {
    val thumb = rememberStudioSkinImage(fileName)
    val showAdjust = canClear && onAdjustCrop != null
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (canClear) {
                    IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = "清除图片", modifier = Modifier.size(18.dp))
                    }
                }
                if (canClear && onAdjustCrop != null) {
                    OutlinedButton(
                        onClick = onAdjustCrop,
                        modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 32.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("调位置", fontSize = 11.5.sp, maxLines = 1)
                    }
                }
                OutlinedButton(
                    onClick = onImport,
                    modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 32.dp),
                    contentPadding = PaddingValues(horizontal = if (showAdjust) 8.dp else 10.dp, vertical = 2.dp),
                ) {
                    Text(if (canClear) "换图" else "选图", fontSize = if (showAdjust) 11.5.sp else 12.sp, maxLines = 1)
                }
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
internal data class ResolvedPreeditPreviewStyle(
    val preeditStyle: String,
    val isFloating: Boolean,
    val isDocked: Boolean,
    val isInlineLine: Boolean,
    val bgColor: Color,
    val textColor: Color,
    val defaultBgColor: Color,
    val defaultTextColor: Color,
    val kbBgColor: Color,
    val candBgColor: Color,
    val candTextColor: Color,
    val candSelectedTextColor: Color,
    val heightDp: Dp,
    val horizontalPaddingDp: Dp,
    val cornerRadiusDp: Dp,
    val borderWidthDp: Dp,
    val borderColor: Color,
    val align: String,
    val textScale: Float,
    val fontWeight: FontWeight,
    val fontFile: String?,
    val bgImageFile: String?,
    val bgImageCrop: com.kingzcheung.xime.settings.StudioImageCropTransform?,
    val bgImageAlpha: Float,
    val inheritKeyboardBgImage: Boolean,
    val inheritKeyboardBg: Boolean,
) {
    val shape: Shape
        get() = if (isFloating) RoundedCornerShape(cornerRadiusDp) else RectangleShape

    val horizontalAlignment: Alignment.Horizontal
        get() = when (align) {
            com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_CENTER -> Alignment.CenterHorizontally
            com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_RIGHT -> Alignment.End
            else -> Alignment.Start
        }
}

internal fun resolvePreeditPreviewStyle(
    preeditStyle: String,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
    defaultFloatingOpacity: Float = SettingsPreferences.DEFAULT_PREEDIT_BUBBLE_OPACITY,
): ResolvedPreeditPreviewStyle {
    val isFloating = preeditStyle == SettingsPreferences.PREEDIT_STYLE_BUBBLE
    val isInlineLine = preeditStyle == SettingsPreferences.PREEDIT_STYLE_LINE
    val isDocked = !isFloating && !isInlineLine
    val cfg = if (isFloating) customStyle.floatingPreedit else customStyle.dockedPreedit
    val p = customStyle.paletteFor(isDark)

    val kbBgColor = p.keyboardBgArgb?.let(::Color)
        ?: if (isDark) scheme.keyboardBgDark else scheme.keyboardBgLight
    val candBgColor = p.candidateBarBgArgb?.let(::Color)
        ?: if (isDark) scheme.candidateBarBgDark else scheme.candidateBarBgLight
    val defaultTextColor = p.keyTextArgb?.let(::Color)
        ?: if (isDark) scheme.keyTextColorDark else scheme.keyTextColorLight
    val neutralUiPalette = com.kingzcheung.xime.ui.theme.resolveNeutralCandidateInputPalette(isDark)
    val candTextColor = p.candidateTextArgb?.let(::Color) ?: neutralUiPalette.candidateText
    val candSelectedTextColor = p.candidateSelectedTextArgb?.let(::Color) ?: neutralUiPalette.selectedText

    val candBarHasOverride = p.candidateBarBgArgb != null
    val kbBgHasOverride = p.keyboardBgArgb != null
    val schemeSurfaceColor = com.kingzcheung.xime.ui.theme.resolveKeyboardPalette(scheme.id, isDark).surface
    val defaultBgColor = when {
        isFloating -> if (isDark) Color(0xFF2D2F31) else Color(0xFFFAFAFA)
        candBarHasOverride -> candBgColor
        kbBgHasOverride -> kbBgColor
        scheme.keyboardBackground != null -> schemeSurfaceColor
        candBgColor.alpha > 0.01f -> candBgColor
        else -> kbBgColor
    }
    val bgBase = cfg.bgArgbFor(isDark)?.let(::Color) ?: defaultBgColor
    val bgAlpha = (cfg.bgAlpha ?: if (isFloating) defaultFloatingOpacity else 1f).coerceIn(0f, 1f)
    val bgColor = if (isInlineLine) Color.Transparent else bgBase.copy(alpha = bgAlpha)
    val textColor = cfg.textArgbFor(isDark)?.let(::Color)
        ?: if (isInlineLine) defaultTextColor.copy(alpha = 0.75f) else defaultTextColor

    val bgImageFile = if (isInlineLine) null else cfg.bgImageFileFor(isDark)
    val inheritKeyboardBg = isDocked && bgImageFile == null && cfg.bgArgbFor(isDark) == null && !candBarHasOverride && !kbBgHasOverride
    return ResolvedPreeditPreviewStyle(
        preeditStyle = preeditStyle,
        isFloating = isFloating,
        isDocked = isDocked,
        isInlineLine = isInlineLine,
        bgColor = bgColor,
        textColor = textColor,
        defaultBgColor = defaultBgColor,
        defaultTextColor = defaultTextColor,
        kbBgColor = kbBgColor,
        candBgColor = candBgColor,
        candTextColor = candTextColor,
        candSelectedTextColor = candSelectedTextColor,
        heightDp = (cfg.heightDp ?: if (isFloating) 34f else 28f).dp,
        horizontalPaddingDp = (cfg.horizontalPaddingDp ?: if (isFloating) 10f else 12f).dp,
        cornerRadiusDp = if (isFloating) (cfg.cornerRadiusDp ?: 8f).dp else 0.dp,
        borderWidthDp = if (isInlineLine) 0.dp else (cfg.borderWidthDp ?: 0f).dp,
        borderColor = cfg.borderArgbFor(isDark)?.let(::Color) ?: defaultTextColor.copy(alpha = 0.25f),
        align = cfg.normalizedAlign(),
        textScale = cfg.textScale ?: 1f,
        fontWeight = if (isInlineLine) FontWeight.Normal else cfg.resolvedWeight(FontWeight.Normal),
        fontFile = if (isInlineLine) null else cfg.fontFile,
        bgImageFile = bgImageFile,
        bgImageCrop = if (isInlineLine) null else cfg.bgImageCropFor(isDark),
        bgImageAlpha = (cfg.bgImageAlpha ?: 1f).coerceIn(0.1f, 1f),
        inheritKeyboardBgImage = inheritKeyboardBg,
        inheritKeyboardBg = inheritKeyboardBg,
    )
}

internal fun Modifier.preeditPreviewBorder(
    borderWidth: Dp,
    borderColor: Color,
    shape: Shape,
    docked: Boolean,
): Modifier {
    if (borderWidth <= 0.dp) return this
    return if (docked) {
        drawBehind {
            val stroke = borderWidth.toPx()
            val path = Path().apply {
                moveTo(stroke / 2f, size.height)
                lineTo(stroke / 2f, stroke / 2f)
                lineTo(size.width - stroke / 2f, stroke / 2f)
                lineTo(size.width - stroke / 2f, size.height)
            }
            drawPath(path, borderColor, style = Stroke(width = stroke))
        }
    } else {
        border(borderWidth, borderColor, shape)
    }
}

@Composable
internal fun PreeditLivePreviewCard(
    context: Context,
    preeditStyle: String,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
    defaultFloatingOpacity: Float = SettingsPreferences.DEFAULT_PREEDIT_BUBBLE_OPACITY,
    samplePreeditText: String = "da'kl'Bvj",
    sampleCandidates: List<String> = listOf("打开B站", "打开", "大开"),
    compact: Boolean = false,
) {
    val style = resolvePreeditPreviewStyle(
        preeditStyle = preeditStyle,
        scheme = scheme,
        isDark = isDark,
        customStyle = customStyle,
        defaultFloatingOpacity = defaultFloatingOpacity,
    )
    val preeditCustomImg = rememberStudioSkinImage(style.bgImageFile)
    val preeditCustomAnimated = com.kingzcheung.xime.ui.keyboard.rememberStudioAnimatedSkin(preeditCustomImg)
    val customBgFile = remember(context, isDark) {
        com.kingzcheung.xime.ui.theme.CustomImageTheme.activeDisplayFile(context, isDark)
    }
    val customBgImg = rememberUnifiedBgFileBitmap(customBgFile)
    val customBgVeil = remember(context, isDark) {
        com.kingzcheung.xime.ui.theme.CustomImageTheme.activeDisplayVeil(context, isDark)
    }
    val previewImg = preeditCustomImg ?: if (style.inheritKeyboardBgImage) customBgImg else null
    val previewFont = com.kingzcheung.xime.ui.keyboard.rememberStudioPreeditFontFamily(style.fontFile)
    val candFont = AppFonts.candidateFontFamily
    val typo = customStyle.activeTypography()

    val candBarUsesSchemeBg = customStyle.paletteFor(isDark).let { p ->
        p.candidateBarBgArgb == null && p.keyboardBgArgb == null && customBgImg == null && scheme.keyboardBackground != null
    }
    val candBarUsesCustomImg = customStyle.paletteFor(isDark).let { p ->
        p.candidateBarBgArgb == null && p.keyboardBgArgb == null && customBgImg != null
    }
    val candRowBgModifier = when {
        candBarUsesSchemeBg -> Modifier.keyboardBackground(
            scheme.keyboardBackground,
            isDark,
            style.defaultBgColor,
            frostedGlass = FrostedGlassConfig(enabled = false),
        )
        candBarUsesCustomImg -> Modifier.background(style.kbBgColor)
        else -> Modifier.background(style.candBgColor)
    }
    val dockedBgAlpha = (customStyle.dockedPreedit.bgAlpha ?: 1f).coerceIn(0f, 1f)
    val dockedBgModifier = when {
        style.inheritKeyboardBg && preeditCustomImg == null && candBarUsesSchemeBg -> Modifier
        style.inheritKeyboardBg && preeditCustomImg == null && candBarUsesCustomImg -> Modifier.background(style.kbBgColor)
        else -> Modifier.background(style.bgColor)
    }
    val dockedUsesSchemeBgLayer = style.inheritKeyboardBg && preeditCustomImg == null && candBarUsesSchemeBg
    val inlineLineHeight = 12.dp
    val inlineCandHeight = 32.dp
    val inlineFontSp = minOf((inlineLineHeight.value * 0.8f), 11f * style.textScale).sp

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isDark) Color(0xFF141619) else Color(0xFFECEFF4),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (style.isInlineLine) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .then(candRowBgModifier),
            ) {
                if (candBarUsesCustomImg && customBgImg != null) {
                    androidx.compose.foundation.Image(
                        bitmap = customBgImg,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                    if (customBgVeil > 0.001f) {
                        Box(Modifier.matchParentSize().background((if (isDark) Color.Black else Color.White).copy(alpha = customBgVeil)))
                    }
                }
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(inlineLineHeight)
                            .padding(horizontal = 10.dp),
                        contentAlignment = when (style.align) {
                            com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_CENTER -> Alignment.BottomCenter
                            com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_RIGHT -> Alignment.BottomEnd
                            else -> Alignment.BottomStart
                        },
                    ) {
                        Text(
                            text = samplePreeditText,
                            color = style.textColor,
                            fontSize = inlineFontSp,
                            lineHeight = inlineFontSp,
                            fontFamily = candFont,
                            maxLines = 1,
                            style = androidx.compose.ui.text.TextStyle(
                                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(inlineCandHeight)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        sampleCandidates.forEachIndexed { idx, cand ->
                            Text(
                                text = cand,
                                color = if (idx == 0) style.candSelectedTextColor else style.candTextColor,
                                fontSize = 14.sp,
                                fontFamily = candFont,
                                fontWeight = typo.candidateWeightOr(
                                    if (idx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                    isSelected = idx == 0,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (compact) 8.dp else 14.dp, bottom = 0.dp),
                horizontalAlignment = style.horizontalAlignment,
            ) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = if (style.isFloating) 12.dp else 0.dp)
                        .heightIn(min = style.heightDp)
                        .clip(style.shape)
                        .then(dockedBgModifier)
                        .preeditPreviewBorder(
                            borderWidth = style.borderWidthDp,
                            borderColor = style.borderColor,
                            shape = style.shape,
                            docked = style.isDocked,
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (dockedUsesSchemeBgLayer) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .graphicsLayer { alpha = dockedBgAlpha }
                                .keyboardBackground(
                                    scheme.keyboardBackground,
                                    isDark,
                                    style.defaultBgColor,
                                    frostedGlass = FrostedGlassConfig(enabled = false),
                                ),
                        )
                    }
                    if (previewImg != null) {
                        val imgAlpha = if (preeditCustomImg != null) style.bgImageAlpha else (customStyle.dockedPreedit.bgAlpha ?: 1f).coerceIn(0f, 1f)
                        if (preeditCustomImg != null && (preeditCustomAnimated != null || style.bgImageCrop != null)) {
                            val cropTransform = style.bgImageCrop ?: com.kingzcheung.xime.settings.StudioImageCropTransform.DEFAULT
                            androidx.compose.foundation.Canvas(modifier = Modifier.matchParentSize()) {
                                val srcW = (preeditCustomAnimated?.width ?: preeditCustomImg.width).toFloat().coerceAtLeast(1f)
                                val srcH = (preeditCustomAnimated?.height ?: preeditCustomImg.height).toFloat().coerceAtLeast(1f)
                                val b = cropTransform.computeDrawBounds(srcW, srcH, size.width, size.height)
                                val dstOffset = androidx.compose.ui.unit.IntOffset(b.left.roundToInt(), b.top.roundToInt())
                                val dstSize = androidx.compose.ui.unit.IntSize(
                                    b.width.roundToInt().coerceAtLeast(1),
                                    b.height.roundToInt().coerceAtLeast(1),
                                )
                                if (preeditCustomAnimated != null) {
                                    drawStudioAnimatedSkin(preeditCustomAnimated, dstOffset, dstSize, imgAlpha)
                                } else {
                                    drawImage(
                                        image = preeditCustomImg,
                                        dstOffset = dstOffset,
                                        dstSize = dstSize,
                                        alpha = imgAlpha,
                                    )
                                }
                            }
                        } else {
                            androidx.compose.foundation.Image(
                                bitmap = previewImg,
                                contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                alpha = imgAlpha,
                                modifier = Modifier.matchParentSize(),
                            )
                            if (preeditCustomImg == null && customBgVeil > 0.001f) {
                                Box(Modifier.matchParentSize().background((if (isDark) Color.Black else Color.White).copy(alpha = customBgVeil * imgAlpha)))
                            }
                        }
                    }
                    Text(
                        text = samplePreeditText,
                        color = style.textColor,
                        fontSize = ((if (style.isDocked) 14f else 15f) * style.textScale).sp,
                        fontWeight = style.fontWeight,
                        fontFamily = previewFont,
                        modifier = Modifier.padding(horizontal = style.horizontalPaddingDp, vertical = 4.dp),
                        maxLines = 1,
                    )
                }
                if (style.isFloating) Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .then(candRowBgModifier),
                ) {
                    if (candBarUsesCustomImg && customBgImg != null) {
                        androidx.compose.foundation.Image(
                            bitmap = customBgImg,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.matchParentSize(),
                        )
                        if (customBgVeil > 0.001f) {
                            Box(Modifier.matchParentSize().background((if (isDark) Color.Black else Color.White).copy(alpha = customBgVeil)))
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        sampleCandidates.forEachIndexed { idx, cand ->
                            Text(
                                text = cand,
                                color = if (idx == 0) style.candSelectedTextColor else style.candTextColor,
                                fontSize = 14.sp,
                                fontFamily = candFont,
                                fontWeight = typo.candidateWeightOr(
                                    if (idx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                    isSelected = idx == 0,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudioPreeditCustomizationPanel(
    context: Context,
    activePreeditMode: String,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
    defaultFloatingOpacity: Float = SettingsPreferences.DEFAULT_PREEDIT_BUBBLE_OPACITY,
    onEditDarkChange: ((Boolean) -> Unit)? = null,
) {
    val editingDocked = activePreeditMode != SettingsPreferences.PREEDIT_STYLE_BUBBLE
    var editDark by rememberSaveable(isDark) { mutableStateOf(isDark) }
    LaunchedEffect(editDark) { onEditDarkChange?.invoke(editDark) }
    var colorSlotName by rememberSaveable { mutableStateOf(PreeditColorSlot.BG.name) }
    val activeColorSlot = PreeditColorSlot.entries.firstOrNull { it.name == colorSlotName } ?: PreeditColorSlot.BG

    val currentCfg = if (editingDocked) customStyle.dockedPreedit else customStyle.floatingPreedit
    fun updateCfg(transform: (com.kingzcheung.xime.settings.StudioPreeditStyleConfig) -> com.kingzcheung.xime.settings.StudioPreeditStyleConfig) {
        val next = if (editingDocked) customStyle.withDockedPreedit(transform) else customStyle.withFloatingPreedit(transform)
        KeyCustomStyleStore.save(context, next)
    }

    val scope = rememberCoroutineScope()
    var pendingBgDark by rememberSaveable { mutableStateOf(false) }
    var editingPreeditDark by remember { mutableStateOf<Boolean?>(null) }
    var editingPreeditBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var editingPreeditAnimatedUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var editingPreeditAnimatedFileName by remember { mutableStateOf<String?>(null) }
    var editingPreeditInitialCrop by remember { mutableStateOf<com.kingzcheung.xime.settings.StudioImageCropTransform?>(null) }
    var savingPreeditBg by remember { mutableStateOf(false) }

    fun closePreeditBgEditor() {
        editingPreeditDark = null
        editingPreeditBitmap?.recycle()
        editingPreeditBitmap = null
        editingPreeditAnimatedUri = null
        editingPreeditAnimatedFileName = null
        editingPreeditInitialCrop = null
    }

    fun applyPreeditBgFile(
        forDark: Boolean,
        saved: String,
        crop: com.kingzcheung.xime.settings.StudioImageCropTransform?,
        toastText: String,
    ) {
        val oldFile = if (forDark) currentCfg.bgImageDarkFile else currentCfg.bgImageLightFile
        val next = if (editingDocked) {
            customStyle.withDockedPreedit { cur ->
                if (forDark) cur.copy(bgImageDarkEnabled = true, bgImageDarkFile = saved, bgImageDarkCrop = crop)
                else cur.copy(bgImageLightFile = saved, bgImageLightCrop = crop)
            }
        } else {
            customStyle.withFloatingPreedit { cur ->
                if (forDark) cur.copy(bgImageDarkEnabled = true, bgImageDarkFile = saved, bgImageDarkCrop = crop)
                else cur.copy(bgImageLightFile = saved, bgImageLightCrop = crop)
            }
        }
        KeyCustomStyleStore.save(context, next)
        if (oldFile != null && oldFile != saved &&
            oldFile !in com.kingzcheung.xime.settings.StudioSkinPackageManager.referencedSkinImageNames(next)
        ) {
            StudioSkinImageManager.deleteFile(context, oldFile)
        }
        Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
    }

    val bgPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val forDark = pendingBgDark
        scope.launch {
            val isAnimated = withContext(Dispatchers.IO) {
                StudioSkinImageManager.detectAnimatedUri(context, uri) != null
            }
            val decoded = withContext(Dispatchers.IO) {
                StudioSkinImageManager.decodePreviewBitmap(context, uri, maxSide = 1440)
            }
            decoded.onSuccess { bmp ->
                editingPreeditBitmap?.recycle()
                editingPreeditBitmap = bmp
                editingPreeditDark = forDark
                editingPreeditAnimatedUri = if (isAnimated) uri else null
                editingPreeditAnimatedFileName = null
                editingPreeditInitialCrop = null
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "读取背景图失败", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun launchAdjustPreeditBg(
        forDark: Boolean,
        fileName: String,
        currentCrop: com.kingzcheung.xime.settings.StudioImageCropTransform?,
    ) {
        scope.launch {
            val decoded = withContext(Dispatchers.IO) {
                val file = StudioSkinImageManager.resolveFile(context, fileName)
                    ?: return@withContext Result.failure<android.graphics.Bitmap>(IllegalStateException("动图文件不存在"))
                StudioSkinImageManager.decodePreviewBitmap(file)
            }
            decoded.onSuccess { bmp ->
                editingPreeditBitmap?.recycle()
                editingPreeditBitmap = bmp
                editingPreeditDark = forDark
                editingPreeditAnimatedUri = null
                editingPreeditAnimatedFileName = fileName
                editingPreeditInitialCrop = currentCrop
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "读取动图失败", Toast.LENGTH_LONG).show()
            }
        }
    }

    val activePreeditDark = editingPreeditDark
    val activePreeditBmp = editingPreeditBitmap
    if (activePreeditDark != null && activePreeditBmp != null) {
        val target = if (editingDocked) SkinCropTarget.PREEDIT_BG_DOCKED else SkinCropTarget.PREEDIT_BG_FLOATING
        val isAnim = editingPreeditAnimatedUri != null || editingPreeditAnimatedFileName != null
        val animFile = remember(editingPreeditAnimatedFileName) {
            editingPreeditAnimatedFileName?.let { StudioSkinImageManager.resolveFile(context, it) }
        }
        StudioSkinEditorDialog(
            target = target,
            sourceBitmap = activePreeditBmp,
            isDarkPreview = activePreeditDark,
            saving = savingPreeditBg,
            isAnimated = isAnim,
            isReAdjust = editingPreeditAnimatedFileName != null,
            initialCrop = editingPreeditInitialCrop,
            animatedPreviewUri = editingPreeditAnimatedUri,
            animatedPreviewFile = animFile,
            onDismiss = { closePreeditBgEditor() },
            onConfirm = { scale, panX, panY, _ ->
                val crop = com.kingzcheung.xime.settings.StudioImageCropTransform(scale, panX, panY).normalized()
                val reAdjustFile = editingPreeditAnimatedFileName
                val animUri = editingPreeditAnimatedUri
                if (reAdjustFile != null) {
                    updateCfg { cur ->
                        if (activePreeditDark) cur.copy(bgImageDarkCrop = crop) else cur.copy(bgImageLightCrop = crop)
                    }
                    Toast.makeText(context, "已更新动图取景位置", Toast.LENGTH_SHORT).show()
                    closePreeditBgEditor()
                    return@StudioSkinEditorDialog
                }
                savingPreeditBg = true
                scope.launch {
                    val savedResult = withContext(Dispatchers.IO) {
                        if (animUri != null) {
                            StudioSkinImageManager.importAnimatedImage(
                                context = context,
                                uri = animUri,
                                prefix = target.prefix,
                                maxBytes = StudioSkinImageManager.MAX_KEY_ANIMATED_BYTES,
                                bucket = com.kingzcheung.xime.settings.StudioSkinImageBucket.BACKGROUND,
                            )
                        } else {
                            StudioSkinImageManager.renderAndSaveCropped(
                                context = context,
                                source = activePreeditBmp,
                                targetWidth = target.outputWidth,
                                targetHeight = target.outputHeight,
                                scale = scale,
                                panXFraction = panX,
                                panYFraction = panY,
                                prefix = target.prefix,
                                preserveTransparency = target.preserveAlpha,
                            )
                        }
                    }
                    savingPreeditBg = false
                    savedResult.onSuccess { fileName ->
                        if (animUri != null) {
                            applyPreeditBgFile(activePreeditDark, fileName, crop, "已导入并应用动态背景图")
                        } else {
                            applyPreeditBgFile(activePreeditDark, fileName, null, "已裁剪并应用背景图")
                        }
                        closePreeditBgEditor()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "保存背景图失败", Toast.LENGTH_LONG).show()
                    }
                }
            },
        )
    }

    val fonts = remember { StudioFontManager.listFonts(context) }

    // 锁定编辑当前生效形态，避免“编辑A但实际启用B”的错位困惑
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (editingDocked) "当前形态：贴边一体（候选上方）" else "当前形态：悬浮编码区",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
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

    // 实时预览卡片（与顶部预览共用同一套解析与渲染逻辑）
    val resolvedPreview = resolvePreeditPreviewStyle(
        preeditStyle = activePreeditMode,
        scheme = scheme,
        isDark = editDark,
        customStyle = customStyle,
        defaultFloatingOpacity = defaultFloatingOpacity,
    )
    val defaultBgColor = resolvedPreview.defaultBgColor
    val defaultTextColor = resolvedPreview.defaultTextColor

    PreeditLivePreviewCard(
        context = context,
        preeditStyle = activePreeditMode,
        scheme = scheme,
        isDark = editDark,
        customStyle = customStyle,
        defaultFloatingOpacity = defaultFloatingOpacity,
    )

    // 尺寸、圆角与对齐
    val heightVal = currentCfg.heightDp ?: if (editingDocked) 28f else 34f
    StudioSliderRow(
        title = "编码区高度",
        valueLabel = "${heightVal.roundToInt()} dp",
        value = heightVal.coerceIn(com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_HEIGHT_DP, com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_HEIGHT_DP),
        valueRange = com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_HEIGHT_DP..com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_HEIGHT_DP,
        steps = 43,
        onReset = if (currentCfg.heightDp != null) ({ updateCfg { it.copy(heightDp = null) } }) else null,
    ) { v -> updateCfg { it.copy(heightDp = v) } }

    val padVal = currentCfg.horizontalPaddingDp ?: if (editingDocked) 12f else 10f
    StudioSliderRow(
        title = "左右内边距",
        valueLabel = "${padVal.roundToInt()} dp",
        value = padVal.coerceIn(com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_H_PADDING_DP, com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_H_PADDING_DP),
        valueRange = com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_H_PADDING_DP..com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_H_PADDING_DP,
        steps = 23,
        onReset = if (currentCfg.horizontalPaddingDp != null) ({ updateCfg { it.copy(horizontalPaddingDp = null) } }) else null,
    ) { v -> updateCfg { it.copy(horizontalPaddingDp = v) } }

    if (!editingDocked) {
        val cornerVal = currentCfg.cornerRadiusDp ?: 8f
        StudioSliderRow(
            title = "四周圆角",
            valueLabel = "${cornerVal.roundToInt()} dp",
            value = cornerVal.coerceIn(com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_CORNER_DP, com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_CORNER_DP),
            valueRange = com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_CORNER_DP..com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_CORNER_DP,
            steps = 23,
            onReset = if (currentCfg.cornerRadiusDp != null) ({ updateCfg { it.copy(cornerRadiusDp = null) } }) else null,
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
                onClick = {
                    if (!editingDocked) {
                        SettingsPreferences.resetPreeditFloatingOffsetX(context)
                    }
                    updateCfg { it.copy(align = id) }
                },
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
        onReset = if (currentCfg.textScale != null) ({ updateCfg { it.copy(textScale = null) } }) else null,
    ) { v -> updateCfg { it.copy(textScale = v) } }

    val weightVal = currentCfg.textWeight ?: 400
    StudioSliderRow(
        title = "编码字重",
        valueLabel = "$weightVal",
        value = weightVal.toFloat().coerceIn(100f, 900f),
        valueRange = 100f..900f,
        steps = 7,
        onReset = if (currentCfg.textWeight != null) ({ updateCfg { it.copy(textWeight = null) } }) else null,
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

    val bgAlphaVal = currentCfg.bgAlpha ?: if (editingDocked) 1f else defaultFloatingOpacity
    StudioSliderRow(
        title = "背景不透明度",
        valueLabel = "${(bgAlphaVal * 100f).roundToInt()}%",
        value = bgAlphaVal.coerceIn(0f, 1f),
        valueRange = 0f..1f,
        steps = 19,
        searchAliases = listOf("拼音气泡不透明度"),
        onReset = if (currentCfg.bgAlpha != null) ({ updateCfg { it.copy(bgAlpha = null) } }) else null,
    ) { v -> updateCfg { it.copy(bgAlpha = v) } }

    val borderWVal = currentCfg.borderWidthDp ?: 0f
    StudioSliderRow(
        title = "边框粗细",
        valueLabel = if (borderWVal <= 0f) "无边框" else String.format(Locale.US, "%.1f dp", borderWVal),
        value = borderWVal.coerceIn(0f, com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_BORDER_DP),
        valueRange = 0f..com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_BORDER_DP,
        steps = 5,
        onReset = if (currentCfg.borderWidthDp != null) ({ updateCfg { it.copy(borderWidthDp = null) } }) else null,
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

    val bgAlphaByte = (bgAlphaVal.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
    val pickerCurrent = when (effectiveColorSlot) {
        PreeditColorSlot.TEXT -> currentCfg.textArgbFor(editDark)
        PreeditColorSlot.BG -> currentCfg.bgArgbFor(editDark)?.let { (it and 0x00FFFFFF) or (bgAlphaByte shl 24) }
        PreeditColorSlot.BORDER -> currentCfg.borderArgbFor(editDark)
    }
    val pickerFallback = when (effectiveColorSlot) {
        PreeditColorSlot.TEXT -> defaultTextColor.toArgb()
        PreeditColorSlot.BG -> (defaultBgColor.toArgb() and 0x00FFFFFF) or (bgAlphaByte shl 24)
        PreeditColorSlot.BORDER -> defaultTextColor.copy(alpha = 0.25f).toArgb()
    }
    StudioHsvaColorPicker(
        title = "${if (editingDocked) "贴边一体" else "悬浮窗口"} / ${if (editDark) "深色" else "浅色"} / ${effectiveColorSlot.label}",
        currentArgb = pickerCurrent,
        fallbackArgb = pickerFallback,
        includeAlpha = true,
        onColorChange = { argb ->
            updateCfg { cur ->
                when (effectiveColorSlot) {
                    PreeditColorSlot.TEXT -> if (editDark) cur.copy(darkTextArgb = argb) else cur.copy(lightTextArgb = argb)
                    PreeditColorSlot.BG -> {
                        val pickedAlpha = (((argb ushr 24) and 0xFF) / 255f).coerceIn(0f, 1f)
                        if (editDark) cur.copy(darkBgArgb = argb, bgAlpha = pickedAlpha)
                        else cur.copy(lightBgArgb = argb, bgAlpha = pickedAlpha)
                    }
                    PreeditColorSlot.BORDER -> if (editDark) cur.copy(darkBorderArgb = argb) else cur.copy(lightBorderArgb = argb)
                }
            }
        },
        onReset = {
            updateCfg { cur ->
                when (effectiveColorSlot) {
                    PreeditColorSlot.TEXT -> if (editDark) cur.copy(darkTextArgb = null) else cur.copy(lightTextArgb = null)
                    PreeditColorSlot.BG -> if (editDark) cur.copy(darkBgArgb = null, bgAlpha = null) else cur.copy(lightBgArgb = null, bgAlpha = null)
                    PreeditColorSlot.BORDER -> if (editDark) cur.copy(darkBorderArgb = null) else cur.copy(lightBorderArgb = null)
                }
            }
        },
    )

    // 自定义背景图（默认浅/深共用单主图 + 可选深色单独换图开关）
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Text("编码区背景图片", style = MaterialTheme.typography.labelLarge)
    val preeditLightFile = currentCfg.bgImageLightFile
    val preeditLightAnimated = com.kingzcheung.xime.settings.rememberIsAnimatedSkinFile(preeditLightFile)
    SkinImageSlotRow(
        title = if (currentCfg.bgImageDarkEnabled) "浅色编码区背景图" else "编码区背景图（浅/深共用）",
        subtitle = when {
            preeditLightFile == null -> "未设置"
            preeditLightAnimated -> "已设置动态背景图（可随时调位置）"
            else -> "已设置（铺满编码区）"
        },
        fileName = preeditLightFile,
        onAdjustCrop = if (preeditLightAnimated && preeditLightFile != null) {
            { launchAdjustPreeditBg(false, preeditLightFile, currentCfg.bgImageLightCrop) }
        } else null,
        onImport = {
            pendingBgDark = false
            bgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onClear = {
            val oldFile = currentCfg.bgImageLightFile
            val next = if (editingDocked) {
                customStyle.withDockedPreedit { it.copy(bgImageLightFile = null, bgImageLightCrop = null) }
            } else {
                customStyle.withFloatingPreedit { it.copy(bgImageLightFile = null, bgImageLightCrop = null) }
            }
            KeyCustomStyleStore.save(context, next)
            if (oldFile != null && oldFile !in com.kingzcheung.xime.settings.StudioSkinPackageManager.referencedSkinImageNames(next)) {
                StudioSkinImageManager.deleteFile(context, oldFile)
            }
        },
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                updateCfg { it.copy(bgImageDarkEnabled = !it.bgImageDarkEnabled) }
            }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                "深色模式单独使用另一张图",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                if (currentCfg.bgImageDarkEnabled) "深色模式下将使用下方单独指定的图片" else "关闭时浅色与深色模式共用同一张图片",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = currentCfg.bgImageDarkEnabled,
            onCheckedChange = { enabled -> updateCfg { it.copy(bgImageDarkEnabled = enabled) } },
        )
    }
    if (currentCfg.bgImageDarkEnabled) {
        val preeditDarkFile = currentCfg.bgImageDarkFile
        val preeditDarkAnimated = com.kingzcheung.xime.settings.rememberIsAnimatedSkinFile(preeditDarkFile)
        SkinImageSlotRow(
            title = "深色专用编码区背景图",
            subtitle = when {
                preeditDarkFile == null -> "未设置（点击选图，留空则临时沿用主图）"
                preeditDarkAnimated -> "已设置深色动态背景图（可随时调位置）"
                else -> "已设置深色专用背景图"
            },
            fileName = preeditDarkFile,
            canClear = preeditDarkFile != null,
            onAdjustCrop = if (preeditDarkAnimated && preeditDarkFile != null) {
                { launchAdjustPreeditBg(true, preeditDarkFile, currentCfg.bgImageDarkCrop) }
            } else null,
            onImport = {
                pendingBgDark = true
                bgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onClear = {
                val oldFile = currentCfg.bgImageDarkFile
                val next = if (editingDocked) {
                    customStyle.withDockedPreedit { it.copy(bgImageDarkFile = null, bgImageDarkCrop = null) }
                } else {
                    customStyle.withFloatingPreedit { it.copy(bgImageDarkFile = null, bgImageDarkCrop = null) }
                }
                KeyCustomStyleStore.save(context, next)
                if (oldFile != null && oldFile !in com.kingzcheung.xime.settings.StudioSkinPackageManager.referencedSkinImageNames(next)) {
                    StudioSkinImageManager.deleteFile(context, oldFile)
                }
            },
        )
    }
    if (currentCfg.bgImageLightFile != null || (currentCfg.bgImageDarkEnabled && currentCfg.bgImageDarkFile != null)) {
        val imgAlpha = currentCfg.bgImageAlpha ?: 1f
        StudioSliderRow(
            title = "背景图不透明度",
            valueLabel = "${(imgAlpha * 100f).roundToInt()}%",
            value = imgAlpha.coerceIn(0.1f, 1f),
            valueRange = 0.1f..1f,
            steps = 17,
            onReset = if (currentCfg.bgImageAlpha != null && kotlin.math.abs(imgAlpha - 1f) > 0.01f) ({
                updateCfg { it.copy(bgImageAlpha = null) }
            }) else null,
        ) { v -> updateCfg { it.copy(bgImageAlpha = v) } }
    }
}

/**
 * 「候选栏内极简小行」专属精简外观设置：仅展示对齐方式、字号倍率与文字颜色，所见即所得。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudioPreeditInlineLinePanel(
    context: Context,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
    onEditDarkChange: ((Boolean) -> Unit)? = null,
) {
    var editDark by rememberSaveable(isDark) { mutableStateOf(isDark) }
    LaunchedEffect(editDark) { onEditDarkChange?.invoke(editDark) }
    val currentCfg = customStyle.dockedPreedit
    fun updateCfg(transform: (com.kingzcheung.xime.settings.StudioPreeditStyleConfig) -> com.kingzcheung.xime.settings.StudioPreeditStyleConfig) {
        KeyCustomStyleStore.save(context, customStyle.withDockedPreedit(transform))
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "当前形态：候选栏内极简小行",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        if (currentCfg.align != null || currentCfg.textScale != null || currentCfg.lightTextArgb != null || currentCfg.darkTextArgb != null) {
            TextButton(
                onClick = {
                    updateCfg { it.copy(align = null, textScale = null, lightTextArgb = null, darkTextArgb = null) }
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text("恢复默认", fontSize = 12.sp)
            }
        }
    }

    Text("小行对齐方式", style = MaterialTheme.typography.labelLarge)
    ScrollableRowWithHint {
        listOf(
            com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_LEFT to "靠左",
            com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_CENTER to "居中",
            com.kingzcheung.xime.settings.StudioPreeditStyleConfig.ALIGN_RIGHT to "靠右",
        ).forEach { (id, label) ->
            SettingsChoiceChip(
                selected = currentCfg.normalizedAlign() == id,
                onClick = { updateCfg { it.copy(align = id) } },
                label = { Text(label, maxLines = 1) },
            )
        }
    }

    val scaleVal = currentCfg.textScale ?: 1f
    StudioSliderRow(
        title = "编码字号倍率",
        valueLabel = "${(scaleVal * 100f).roundToInt()}%",
        value = scaleVal.coerceIn(com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_TEXT_SCALE, com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_TEXT_SCALE),
        valueRange = com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MIN_TEXT_SCALE..com.kingzcheung.xime.settings.StudioPreeditStyleConfig.MAX_TEXT_SCALE,
        steps = 17,
    ) { v -> updateCfg { it.copy(textScale = v) } }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        SettingsChoiceChip(selected = !editDark, onClick = { editDark = false }, label = { Text("浅色配色") })
        SettingsChoiceChip(selected = editDark, onClick = { editDark = true }, label = { Text("深色配色") })
    }
    val defaultTextArgb = Color(fallbackArgbForSlot(PaletteColorSlot.KEY_TEXT, scheme, editDark)).copy(alpha = 0.75f).toArgb()
    StudioHsvaColorPicker(
        title = "极简小行 / ${if (editDark) "深色" else "浅色"} / 文字颜色",
        currentArgb = currentCfg.textArgbFor(editDark),
        fallbackArgb = defaultTextArgb,
        includeAlpha = true,
        onColorChange = { argb ->
            updateCfg { cur -> if (editDark) cur.copy(darkTextArgb = argb) else cur.copy(lightTextArgb = argb) }
        },
        onReset = {
            updateCfg { cur -> if (editDark) cur.copy(darkTextArgb = null) else cur.copy(lightTextArgb = null) }
        },
    )
}

@Composable
private fun StudioCustomImageVeilSlider(dark: Boolean, onChanged: () -> Unit) {
    val context = LocalContext.current
    val title = if (dark) "深色遮罩" else "浅色遮罩"
    var veil by remember { mutableStateOf(com.kingzcheung.xime.ui.theme.CustomImageTheme.veil(context, dark)) }
    Column(
        modifier = Modifier
            .settingsSearchAnchor(title)
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (dark) "深色" else "浅色",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (kotlin.math.abs(veil - com.kingzcheung.xime.ui.theme.CustomImageTheme.DEFAULT_VEIL) > 0.01f) {
                ResetDefaultCapsuleButton {
                    val def = com.kingzcheung.xime.ui.theme.CustomImageTheme.DEFAULT_VEIL
                    veil = def
                    com.kingzcheung.xime.ui.theme.CustomImageTheme.setVeil(context, dark, def)
                    com.kingzcheung.xime.ui.theme.KeyboardThemes.reload(context)
                    onChanged()
                }
            }
            Text(
                "${kotlin.math.round(veil * 100).toInt()}%",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.End,
                modifier = Modifier.width(44.dp),
            )
        }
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
                .fillMaxWidth()
                .semantics { contentDescription = title }
                .testTag(if (dark) "custom-image-veil-dark" else "custom-image-veil-light"),
        )
    }
}

/**
 * 恢复原版「用自己的图片 + 多图轮播 + 浅/深色遮罩 + 动态背景（放大/缩小/平移/组合 + 慢/中/快速度 + 选区裁切）」。
 */
@Composable
internal fun rememberUnifiedBgFileBitmap(file: java.io.File?): androidx.compose.ui.graphics.ImageBitmap? {
    val path = file?.absolutePath
    val stamp = file?.lastModified() ?: 0L
    var bitmap by remember(path, stamp) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(path, stamp) {
        if (path == null) {
            bitmap = null
            return@LaunchedEffect
        }
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(path, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 720) sample *= 2
                android.graphics.BitmapFactory.decodeFile(
                    path,
                    android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
                )?.asImageBitmap()
            }.getOrNull()
        }
    }
    return bitmap
}

@Composable
private fun StudioCustomBackgroundAndMotionCard(
    context: Context,
    onThemeChanged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var themeTick by remember { mutableIntStateOf(0) }
    var hasImage by remember { mutableStateOf(com.kingzcheung.xime.ui.theme.CustomImageTheme.hasImage(context)) }
    var darkSeparateEnabled by remember { mutableStateOf(com.kingzcheung.xime.ui.theme.CustomImageTheme.isDarkSeparateEnabled(context)) }
    var darkSrc by remember { mutableStateOf(com.kingzcheung.xime.ui.theme.CustomImageTheme.darkImageSource(context)) }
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
        hasImage = com.kingzcheung.xime.ui.theme.CustomImageTheme.hasImage(context)
        darkSeparateEnabled = com.kingzcheung.xime.ui.theme.CustomImageTheme.isDarkSeparateEnabled(context)
        darkSrc = com.kingzcheung.xime.ui.theme.CustomImageTheme.darkImageSource(context)
        themeTick++
        onThemeChanged()
    }

    val darkBgPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val src = com.kingzcheung.xime.ui.theme.CustomImageTheme.importDarkImage(context, uri)
                    com.kingzcheung.xime.ui.theme.CustomImageTheme.commitDark(context, src)
                    src
                }
            }
            saved.onSuccess {
                com.kingzcheung.xime.ui.theme.KeyboardThemes.reload(context)
                notifyThemeUpdated()
                Toast.makeText(context, "已应用深色专用背景图", Toast.LENGTH_SHORT).show()
            }.onFailure {
                com.kingzcheung.xime.util.FileLogger.e("Appearance", "Custom dark background failed", it)
                com.kingzcheung.xime.ui.i18n.UiToast.makeText(context, "这张图片读不出来，换一张试试", Toast.LENGTH_LONG).show()
            }
        }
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
                "键盘背景图片",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
            val main = if (hasImage) com.kingzcheung.xime.ui.theme.CustomImageTheme.imageSource(context) else null
            if (main == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .settingsSearchAnchor("用自己的图片", bleed = 6.dp, bleedVertical = 4.dp)
                        .clickable { pickOne() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("选择键盘背景图", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            "支持静态图片、GIF 动图、深色独立图与多图轮播，原生适配毛玻璃与液态玻璃",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = { pickOne() },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) { Text("选图", fontSize = 12.sp) }
                }
            } else {
                val toggleCustomBg: (Boolean) -> Unit = { on ->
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
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .settingsSearchAnchor("用自己的图片", bleed = 6.dp, bleedVertical = 4.dp)
                        .clickable { toggleCustomBg(!imageOn) }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("启用自定义背景图", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            if (imageOn) "浅/深色默认共用主图，换配色时保留背景图" else "关闭时使用主题底色",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = imageOn, onCheckedChange = toggleCustomBg)
                }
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
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val next = !darkSeparateEnabled
                                    com.kingzcheung.xime.ui.theme.CustomImageTheme.setDarkSeparateEnabled(context, next)
                                    com.kingzcheung.xime.ui.theme.KeyboardThemes.reload(context)
                                    notifyThemeUpdated()
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("深色模式单独使用另一张图", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    if (darkSeparateEnabled) "深色模式下将优先使用下方单独指定的背景图" else "关闭时浅色与深色模式共用主背景图",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = darkSeparateEnabled,
                                onCheckedChange = { on ->
                                    com.kingzcheung.xime.ui.theme.CustomImageTheme.setDarkSeparateEnabled(context, on)
                                    com.kingzcheung.xime.ui.theme.KeyboardThemes.reload(context)
                                    notifyThemeUpdated()
                                },
                            )
                        }
                        if (darkSeparateEnabled) {
                            val darkFile = remember(darkSrc, themeTick) {
                                com.kingzcheung.xime.ui.theme.CustomImageTheme.resolveFile(context, darkSrc)
                            }
                            val darkThumb = rememberUnifiedBgFileBitmap(darkFile)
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
                                        modifier = Modifier.size(44.dp).padding(1.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (darkThumb != null) {
                                            androidx.compose.foundation.Image(
                                                bitmap = darkThumb,
                                                contentDescription = "深色专用背景图",
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
                                            )
                                        } else {
                                            ColorSwatchPreview(color = Color.Transparent, modifier = Modifier.fillMaxSize())
                                        }
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text("深色专用背景图", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        Text(
                                            if (darkSrc != null) "已设置深色专用图片" else "未设置（点击选图，留空则临时沿用主图）",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (darkSrc != null) {
                                        IconButton(
                                            onClick = {
                                                scope.launch(Dispatchers.IO) {
                                                    com.kingzcheung.xime.ui.theme.CustomImageTheme.clearDarkImage(context)
                                                    withContext(Dispatchers.Main) {
                                                        com.kingzcheung.xime.ui.theme.KeyboardThemes.reload(context)
                                                        notifyThemeUpdated()
                                                    }
                                                }
                                            },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = "清除深色背景图", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { darkBgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    ) {
                                        Text(if (darkSrc != null) "换图" else "选图", fontSize = 12.sp)
                                    }
                                }
                            }
                        }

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



