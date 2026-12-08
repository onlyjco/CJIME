package com.kingzcheung.xime.ui.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.CandidateCommentContent
import com.kingzcheung.xime.settings.CandidateCommentMode
import com.kingzcheung.xime.settings.CornerVariant
import com.kingzcheung.xime.settings.CustomKeyboardLayout
import com.kingzcheung.xime.settings.CustomKeyboardLayouts
import com.kingzcheung.xime.settings.CustomLayoutSymbols
import com.kingzcheung.xime.settings.FourteenKeySymbols
import com.kingzcheung.xime.settings.FrostedGlassPreferences
import com.kingzcheung.xime.settings.ImportedSchemaLayoutSupport
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.KeyCustomStyleStore
import com.kingzcheung.xime.settings.KeyEffectPreferences
import com.kingzcheung.xime.settings.KeySkinOverride
import com.kingzcheung.xime.ui.theme.KeyShape
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.LetterSwipeBindings
import com.kingzcheung.xime.settings.QwertySwipeSymbols
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.rememberKeyCustomStyleConfig
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.BottomLiftAction
import com.kingzcheung.xime.ui.keyboard.CursorGestureMode
import com.kingzcheung.xime.ui.keyboard.FormulaDelimiter
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.QwertyBottomRowWeights
import com.kingzcheung.xime.ui.keyboard.SYLLABLE_SEPARATOR
import com.kingzcheung.xime.ui.keyboard.SideSymbolTarget
import com.kingzcheung.xime.ui.keyboard.SpaceHoldAction
import com.kingzcheung.xime.ui.keyboard.SymbolInputMode
import com.kingzcheung.xime.ui.keyboard.letterKeySpan
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.rememberSwipeHintsEnabled
import com.kingzcheung.xime.ui.keyboard.spacePunctuationKeys
import com.kingzcheung.xime.ui.keyboard.syllableSplitOnPunctuation
import com.kingzcheung.xime.ui.theme.KeyShapes
import com.kingzcheung.xime.ui.theme.KeyboardColorScheme
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.VisualStyles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal val LocalWorkshopNavigate = staticCompositionLocalOf<(String) -> Unit> { {} }
internal val LocalZoneSwitchTab = staticCompositionLocalOf<((String, String?) -> Unit)?> { null }

private enum class KeyFunctionTarget(val title: String) {
    SHIFT("Shift 大小写键"),
    DELETE("删除键"),
    SYMBOL("符号键 (!@#)"),
    NUMBER("数字键 (123)"),
    LANGUAGE("语言 / 切换键"),
    SPACE("空格键"),
    ENTER("回车键"),
    COMMA("逗号标点键"),
    PERIOD("句号标点键"),
    NUMBER_ROW("数字行"),
    ROW2_LEFT_GAP("第二排左侧留白 (A 键左)"),
    ROW2_RIGHT_GAP("第二排右侧留白 (L 键右)"),
    SIDE_T9("九键左栏符号"),
    T9_GRID("九键数字键"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PreeditSettingsPanel(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
    includeAppearanceCustomization: Boolean = true,
) {
    val location = inputSettings.inputTextLocation
    val style = inputSettings.preeditStyle
    val opacity = inputSettings.preeditBubbleOpacity

    StudioSwitchRow(
        title = "显示编码预览",
        subtitle = "打字时显示拼音或编码",
        checked = inputSettings.showPreeditPreview,
    ) { SettingsPreferences.setShowPreeditPreview(context, it) }

    if (!inputSettings.showPreeditPreview) {
        StudioSwitchRow(
            title = "展开候选时显示编码",
            subtitle = "平时隐藏编码，展开更多候选时在左上角显示编码并支持点按修改读音",
            checked = inputSettings.showPreeditOnExpandedCandidates,
        ) { SettingsPreferences.setShowPreeditOnExpandedCandidates(context, it) }
        Text(
            text = if (inputSettings.showPreeditOnExpandedCandidates) {
                "打字时输入框与候选栏均隐藏编码，展开更多候选时显示编码。"
            } else {
                "已关闭编码预览，打字时输入框与候选栏均仅显示候选词。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }

    Text("拼音显示位置", style = MaterialTheme.typography.labelLarge, modifier = Modifier.settingsSearchAnchor("编码显示", bleed = 6.dp, bleedVertical = 4.dp))
    ScrollableRowWithHint {
        SettingsChoiceChip(
            selected = location == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR,
            onClick = { SettingsPreferences.setInputTextLocation(context, SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR) },
            label = { Text("显示在候选栏", maxLines = 1) },
        )
        SettingsChoiceChip(
            selected = location == SettingsPreferences.INPUT_TEXT_INPUT_BOX,
            onClick = { SettingsPreferences.setInputTextLocation(context, SettingsPreferences.INPUT_TEXT_INPUT_BOX) },
            label = { Text("显示在输入框", maxLines = 1) },
        )
    }

    if (location == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR) {
        Text("编码显示形态", style = MaterialTheme.typography.labelLarge, modifier = Modifier.settingsSearchAnchor("拼音位置", bleed = 6.dp, bleedVertical = 4.dp))
        ScrollableRowWithHint {
            listOf(
                SettingsPreferences.PREEDIT_STYLE_DOCKED to "贴边一体（候选上方）",
                SettingsPreferences.PREEDIT_STYLE_BUBBLE to "悬浮编码区",
                SettingsPreferences.PREEDIT_STYLE_LINE to "候选栏内极简小行",
            ).forEach { (id, label) ->
                SettingsChoiceChip(
                    selected = style == id,
                    onClick = { SettingsPreferences.setPreeditStyle(context, id) },
                    label = { Text(label, maxLines = 1) },
                )
            }
        }

        if (style == SettingsPreferences.PREEDIT_STYLE_BUBBLE) {
            var floatingLocked by remember(tick) { mutableStateOf(SettingsPreferences.preeditFloatingLocked(context)) }
            val portraitOffset = remember(tick) { SettingsPreferences.preeditFloatingOffset(context, isLandscape = false) }
            StudioSwitchRow(
                title = "锁定悬浮编码位置",
                subtitle = if (floatingLocked) "已锁定，防止误拖动" else "未锁定，长按悬浮编码区 1 秒（伴随震动提醒）后即可拖动位置",
                checked = floatingLocked,
            ) {
                floatingLocked = it
                SettingsPreferences.setPreeditFloatingLocked(context, it)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "竖屏位置偏移：X ${portraitOffset.first.roundToInt()} dp / Y ${portraitOffset.second.roundToInt()} dp",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { SettingsPreferences.resetPreeditFloatingOffset(context) }) {
                    Text("重置位置")
                }
            }
            StudioSliderRow(
                title = "悬浮默认不透明度",
                valueLabel = "${(opacity * 100).roundToInt()}%",
                value = opacity,
                valueRange = 0.2f..1.0f,
                steps = 15,
                searchAliases = listOf("拼音气泡不透明度"),
            ) { SettingsPreferences.setPreeditBubbleOpacity(context, (it * 20f).roundToInt() / 20f) }
        }

        if (includeAppearanceCustomization) {
            if (style == SettingsPreferences.PREEDIT_STYLE_LINE) {
                Text(
                    text = "候选栏内极简小行直接沿用候选栏背景与全局预编辑字体配色，可在「外观 -> 文字字体 / 自由调色」中统一调整。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text("编码显示区独立外观定制", style = MaterialTheme.typography.labelLarge)
                StudioPreeditCustomizationPanel(
                    context = context,
                    activePreeditMode = style,
                    scheme = scheme,
                    isDark = isDark,
                    customStyle = customStyle,
                )
            }
        }
    } else {
        Text(
            text = "编码直接嵌入当前应用的输入框内显示，样式由目标应用输入框决定。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun PreeditAppearancePanel(
    context: Context,
    inputSettings: KeyboardInputPreferences,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
) {
    val location = inputSettings.inputTextLocation
    val style = inputSettings.preeditStyle
    when {
        !inputSettings.showPreeditPreview -> {
            Text(
                text = "当前已关闭编码预览，开启后即可在这里定制贴边或悬浮编码区的外观样式。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        location != SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR -> {
            Text(
                text = "当前编码直接显示在宿主应用输入框中，外观由目标应用决定；切回「显示在候选栏」后可自定义样式。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        style == SettingsPreferences.PREEDIT_STYLE_LINE -> {
            Text(
                text = "候选栏内极简小行沿用候选栏背景与全局预编辑文字样式，可在「主键盘 -> 皮肤」中调整。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        else -> {
            StudioPreeditCustomizationPanel(
                context = context,
                activePreeditMode = style,
                scheme = scheme,
                isDark = isDark,
                customStyle = customStyle,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CandidateSettingsPanel(
    context: Context,
    tick: Int,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
) {
    val textSize = remember(tick) { SettingsPreferences.getCandidateTextSize(context) }
    val pageSize = remember(tick) { SettingsPreferences.getPageSize(context) }
    val wideSpacing = remember(tick) { SettingsPreferences.isWideCandidateSpacing(context) }
    val cancelBtn = remember(tick) { SettingsPreferences.shouldShowCandidateCancelButton(context) }
    val assocCross = remember(tick) { SettingsPreferences.isAssociationCancelCross(context) }
    val commentMode = remember(tick) { SettingsPreferences.candidateCommentMode(context) }
    val commentContent = remember(tick) { SettingsPreferences.candidateCommentContent(context) }
    val learnedMark = remember(tick) { SettingsPreferences.showLearnedMark(context) }
    val pressPrefs = remember(context) { SettingsPreferences.getPrefsPublic(context) }
    var pressHighlight by remember(tick) {
        mutableStateOf(pressPrefs.getBoolean(SettingsPreferences.KEY_CANDIDATE_PRESS_HIGHLIGHT, false))
    }

    val typo = customStyle.typography
    val candWeight = typo.candidateTextWeight
    val commentScale = typo.commentTextScale ?: 1f

    if (textSize != 18 || pageSize != 15 || candWeight != null || typo.commentTextScale != null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = {
                SettingsPreferences.setCandidateTextSize(context, 18)
                SettingsPreferences.setPageSize(context, 15)
                if (candWeight != null || typo.commentTextScale != null) {
                    KeyCustomStyleStore.save(
                        context,
                        customStyle.withTypography {
                            it.copy(candidateTextWeight = null, commentTextScale = null, candidateTextScale = null)
                        },
                    )
                }
            }) { Text("恢复默认字号与个数") }
        }
    }

    StudioSliderRow(
        title = "候选字大小",
        valueLabel = "$textSize sp",
        value = textSize.toFloat().coerceIn(14f, 24f),
        valueRange = 14f..24f,
        steps = 9,
    ) { SettingsPreferences.setCandidateTextSize(context, it.roundToInt()) }

    StudioSliderRow(
        title = "候选词字重",
        valueLabel = if (candWeight == null) "默认（400）" else "$candWeight",
        value = (candWeight ?: 400).toFloat().coerceIn(100f, 900f),
        valueRange = 100f..900f,
        steps = 7,
    ) { v ->
        val snapped = ((v / 100f).roundToInt() * 100).coerceIn(100, 900)
        KeyCustomStyleStore.save(
            context,
            customStyle.withTypography { it.copy(candidateTextWeight = snapped.takeUnless { w -> w == 400 }) },
        )
    }

    StudioSliderRow(
        title = "每页候选词数",
        valueLabel = "$pageSize 个",
        value = pageSize.toFloat().coerceIn(5f, 30f),
        valueRange = 5f..30f,
        steps = 24,
    ) { SettingsPreferences.setPageSize(context, it.roundToInt()) }

    StudioSwitchRow("候选词间距加宽", "候选之间留宽一些，用竖线隔开", wideSpacing) {
        SettingsPreferences.setWideCandidateSpacing(context, it)
    }
    StudioSwitchRow("候选栏左侧取消按钮", "打字时在左端显示一键取消按钮", cancelBtn, searchAliases = listOf("候选栏取消按钮")) {
        SettingsPreferences.setShowCandidateCancelButton(context, it)
    }
    if (cancelBtn) {
        StudioSwitchRow("联想关闭键用叉号", "联想词的关闭按钮显示为 ⊗", assocCross) {
            SettingsPreferences.setAssociationCancelCross(context, it)
        }
    }
    StudioSwitchRow("显示自造词角标", "已学词条右上角显示小标记", learnedMark) {
        SettingsPreferences.setShowLearnedMark(context, it)
    }
    StudioSwitchRow("候选栏按钮按压高亮", "按下候选栏按钮时显示高亮", pressHighlight) {
        pressHighlight = it
        pressPrefs.edit().putBoolean(SettingsPreferences.KEY_CANDIDATE_PRESS_HIGHLIGHT, it).apply()
    }

    Text("候选注释", style = MaterialTheme.typography.labelLarge, modifier = Modifier.settingsSearchAnchor("候选注释", bleed = 6.dp, bleedVertical = 4.dp))
    ScrollableRowWithHint {
        listOf(
            CandidateCommentMode.AUTO to "自动",
            CandidateCommentMode.SHOW to "始终显示",
            CandidateCommentMode.HIDE to "隐藏",
        ).forEach { (m, label) ->
            SettingsChoiceChip(
                selected = commentMode == m,
                onClick = { SettingsPreferences.setCandidateCommentMode(context, m) },
                label = { Text(label, maxLines = 1) },
            )
        }
    }
    if (commentMode != CandidateCommentMode.HIDE) {
        val wubiPrefs = remember(context) { SettingsPreferences.getPrefsPublic(context) }
        var wubiHints by remember(tick) {
            mutableStateOf(wubiPrefs.getBoolean(SettingsPreferences.KEY_HANDWRITING_WUBI_HINTS, false))
        }
        var glossDownloadRequest by remember { mutableIntStateOf(0) }
        StudioSwitchRow(
            "手写候选显示五笔编码",
            "用五笔方案时，手写候选显示五笔编码",
            wubiHints,
        ) {
            wubiHints = it
            wubiPrefs.edit().putBoolean(SettingsPreferences.KEY_HANDWRITING_WUBI_HINTS, it).apply()
        }
        ScrollableRowWithHint(modifier = Modifier.settingsSearchAnchor("候选注释内容", bleed = 6.dp, bleedVertical = 4.dp)) {
            SettingsChoiceChip(
                selected = commentContent == CandidateCommentContent.PINYIN,
                onClick = {
                    SettingsPreferences.setCandidateCommentContent(context, CandidateCommentContent.PINYIN)
                    com.kingzcheung.xime.gloss.CandidateGlossary.prepare(context)
                },
                label = { Text("显示读音", maxLines = 1) },
            )
            SettingsChoiceChip(
                selected = commentContent == CandidateCommentContent.GLOSS,
                onClick = {
                    if (commentContent != CandidateCommentContent.GLOSS) {
                        glossDownloadRequest++
                    }
                    if (commentMode == CandidateCommentMode.AUTO) {
                        SettingsPreferences.setCandidateCommentMode(context, CandidateCommentMode.SHOW)
                    }
                    SettingsPreferences.setCandidateCommentContent(context, CandidateCommentContent.GLOSS)
                    com.kingzcheung.xime.gloss.CandidateGlossary.prepare(context)
                },
                label = { Text("显示中英释义", maxLines = 1) },
            )
        }
        if (commentContent == CandidateCommentContent.GLOSS) {
            GlossDictionaryStatus(glossDownloadRequest)
        }
        StudioSliderRow(
            title = "候选注释大小",
            valueLabel = if (typo.commentTextScale == null) "默认（100%）" else "${(commentScale * 100f).roundToInt()}%",
            value = commentScale.coerceIn(
                com.kingzcheung.xime.settings.StudioTypographyConfig.MIN_TEXT_SCALE,
                com.kingzcheung.xime.settings.StudioTypographyConfig.MAX_SUB_TEXT_SCALE,
            ),
            valueRange = com.kingzcheung.xime.settings.StudioTypographyConfig.MIN_TEXT_SCALE..com.kingzcheung.xime.settings.StudioTypographyConfig.MAX_SUB_TEXT_SCALE,
            steps = 17,
        ) { v ->
            KeyCustomStyleStore.save(context, customStyle.withTypography { it.copy(commentTextScale = v) })
        }
        Text(
            text = if (commentContent == CandidateCommentContent.GLOSS) {
                "拼音显示英文释义（英文候选显示中文），手写与拆字自动显示读音，笔画保持原样。"
            } else {
                "拼音、手写与拆字均显示读音，笔画显示剩余笔画。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Text("候选栏自定义配色（滑块）", style = MaterialTheme.typography.labelLarge)
    StudioFullColorPalettePanel(
        context = context,
        scheme = scheme,
        isDark = isDark,
        customStyle = customStyle,
        slots = listOf(
            PaletteColorSlot.CANDIDATE_BAR_BG,
            PaletteColorSlot.CANDIDATE_SELECTED,
            PaletteColorSlot.CANDIDATE_TEXT,
            PaletteColorSlot.ACCENT,
        ),
        initialSlot = PaletteColorSlot.CANDIDATE_BAR_BG,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SkinAndKeyLookPanel(
    context: Context,
    tick: Int,
    themeId: String,
    darkMode: Int,
    isDark: Boolean,
    scheme: KeyboardColorScheme,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    onThemeChanged: () -> Unit,
    onExportSkin: () -> Unit,
    onImportSkin: () -> Unit,
    directThemeContent: Boolean = false,
) {
    if (!directThemeContent) {
        var skinSubTab by rememberSaveable { mutableIntStateOf(0) }
        ScrollableRowWithHint {
            listOf(
                0 to "皮肤与图片",
                1 to "自由调色（滑块）",
                2 to "文字与字体",
                3 to "主题与材质",
            ).forEach { (idx, label) ->
                SettingsChoiceChip(
                    selected = skinSubTab == idx,
                    onClick = { skinSubTab = idx },
                    label = { Text(label) },
                )
            }
        }

        if (skinSubTab == 0) {
            StudioSkinImagesPanel(
                context = context,
                isDark = isDark,
                customStyle = customStyle,
                onExportSkin = onExportSkin,
                onImportSkin = onImportSkin,
                onAppliedSlot = onThemeChanged,
            )
            return
        }
        if (skinSubTab == 1) {
            StudioFullColorPalettePanel(
                context = context,
                scheme = scheme,
                isDark = isDark,
                customStyle = customStyle,
            )
            return
        }
        if (skinSubTab == 2) {
            StudioTypographyAndFontPanel(
                context = context,
                customStyle = customStyle,
                inputSettings = inputSettings,
            )
            return
        }
    }
    val themes = KeyboardThemes.themes
    val glassProfiles = remember(tick) { FrostedGlassPreferences.readProfiles(context) }
    val glassConfig = glassProfiles.forAppearance(isDark)
    val liquid = remember(tick) { SettingsPreferences.glassLiquid(context) }
    val visualStyle = remember(tick) { SettingsPreferences.getVisualStyle(context) }
    val keyShape = remember(tick) { SettingsPreferences.getKeyShape(context) }

    Text("深浅色模式", style = MaterialTheme.typography.labelLarge, modifier = Modifier.settingsSearchAnchor("显示模式", bleed = 6.dp, bleedVertical = 4.dp))
    ScrollableRowWithHint {
        listOf(2 to "跟随系统", 0 to "浅色", 1 to "深色").forEach { (mode, label) ->
            SettingsChoiceChip(
                selected = darkMode == mode,
                onClick = {
                    SettingsPreferences.setDarkMode(context, mode)
                    onThemeChanged()
                },
                label = { Text(label, maxLines = 1) },
            )
        }
    }

    Text("配色主题", style = MaterialTheme.typography.labelLarge, modifier = Modifier.settingsSearchAnchor("配色方案", bleed = 6.dp, bleedVertical = 4.dp))
    ScrollableRowWithHint {
        themes.forEach { t ->
            val selected = t.id == themeId
            val swatchBg = if (isDark) t.keyboardBgDark else t.keyboardBgLight
            val swatchAccent = if (isDark) t.accentDark else t.accentLight
            Surface(
                modifier = Modifier.clickable {
                    SettingsPreferences.setKeyboardTheme(context, t.id)
                    KeyboardThemes.reload(context)
                    onThemeChanged()
                },
                shape = RoundedCornerShape(10.dp),
                color = if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
                border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.onSurface)
                    else BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(swatchBg)
                            .border(1.5.dp, swatchAccent, CircleShape),
                    )
                    Text(
                        t.name,
                        style = SettingsChipTextStyle,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    VisualStylePicker(visualStyle) { style ->
        SettingsPreferences.setVisualStyle(context, style)
        VisualStyles.current = style
        KeyboardThemes.reload(context)
        onThemeChanged()
    }
    // 合并按键形状与全局圆角为单一连续滑块：0=无框，1=分割框，2..26=独立键帽圆角 0..24dp（右上角只显示简洁值，下方放可点击快捷档位条）
    val globalCorner = customStyle.globalCornerRadiusDp
    val unifiedPos = when {
        keyShape == KeyShape.BORDERLESS -> 0
        keyShape == KeyShape.DIVIDER_GRID -> 1
        globalCorner != null -> 2 + globalCorner.roundToInt().coerceIn(0, 24)
        keyShape == KeyShape.SHARP -> 2
        keyShape == KeyShape.SQUARE -> 7
        keyShape == KeyShape.ROUNDER -> 14
        else -> 10
    }
    val shapeCornerValueLabel = when (unifiedPos) {
        0 -> "无框"
        1 -> "分割框"
        else -> "${unifiedPos - 2} dp"
    }
    val applyUnifiedPos: (Int) -> Unit = { rawPos ->
        val pos = rawPos.coerceIn(0, 26)
        when (pos) {
            0 -> {
                SettingsPreferences.setKeyShape(context, KeyShape.BORDERLESS)
                KeyShapes.current = KeyShape.BORDERLESS
                if (customStyle.globalCornerRadiusDp != null) {
                    KeyCustomStyleStore.save(context, customStyle.withGlobalCorner(null))
                }
                KeyboardThemes.reload(context)
                onThemeChanged()
            }
            1 -> {
                SettingsPreferences.setKeyShape(context, KeyShape.DIVIDER_GRID)
                KeyShapes.current = KeyShape.DIVIDER_GRID
                if (customStyle.globalCornerRadiusDp != null) {
                    KeyCustomStyleStore.save(context, customStyle.withGlobalCorner(null))
                }
                KeyboardThemes.reload(context)
                onThemeChanged()
            }
            else -> {
                val dpVal = (pos - 2).toFloat()
                if (keyShape != KeyShape.ROUNDED) {
                    SettingsPreferences.setKeyShape(context, KeyShape.ROUNDED)
                    KeyShapes.current = KeyShape.ROUNDED
                    KeyboardThemes.reload(context)
                    onThemeChanged()
                }
                KeyCustomStyleStore.save(context, customStyle.withGlobalCorner(dpVal))
            }
        }
    }
    val isShapeDefault = keyShape == KeyShape.ROUNDED && globalCorner == null
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .settingsSearchAnchor("按键形状", bleed = 6.dp, bleedVertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("按键形状与圆角", style = MaterialTheme.typography.labelLarge)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(shapeCornerValueLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                if (!isShapeDefault) {
                    TextButton(
                        onClick = {
                            SettingsPreferences.setKeyShape(context, KeyShape.ROUNDED)
                            KeyShapes.current = KeyShape.ROUNDED
                            KeyCustomStyleStore.save(context, customStyle.withGlobalCorner(null))
                            KeyboardThemes.reload(context)
                            onThemeChanged()
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    ) { Text("恢复默认", style = MaterialTheme.typography.labelSmall) }
                }
            }
        }
        Slider(
            value = unifiedPos.toFloat(),
            onValueChange = { raw -> applyUnifiedPos(raw.roundToInt()) },
            valueRange = 0f..26f,
            steps = 25,
        )
        val tierStops = listOf(
            0 to "无框",
            1 to "分割框",
            2 to "直角 0dp",
            7 to "方形 5dp",
            10 to "圆角 8dp",
            14 to "大圆角 12dp",
            26 to "胶囊 24dp",
        )
        ScrollableRowWithHint(horizontalSpacing = 6.dp) {
            tierStops.forEach { (targetPos, label) ->
                val activeTier = unifiedPos == targetPos
                SettingsChoiceChip(
                    selected = activeTier,
                    onClick = { applyUnifiedPos(targetPos) },
                    label = label,
                )
            }
        }
    }

    StudioSwitchRow(
        title = "无按键边框（透明键帽）",
        subtitle = "全键底色与框线设为全透明，仍可对任意单键单独设色或贴图，关闭即恢复原配色",
        checked = customStyle.transparentKeys,
    ) { enabled ->
        KeyCustomStyleStore.save(context, customStyle.withTransparentKeys(enabled))
        onThemeChanged()
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    var showGlassFineTune by rememberSaveable { mutableStateOf(false) }
    StudioSwitchRow("玻璃效果", "开启磨砂通透与窗口模糊特效（默认尊重自定义透明皮肤）", glassConfig.enabled) { enabled ->
        FrostedGlassPreferences.saveProfiles(context, glassProfiles.withEnabled(enabled))
        if (!enabled) {
            SettingsPreferences.setGlassLiquid(context, false)
            showGlassFineTune = false
        }
        onThemeChanged()
    }
    if (glassConfig.enabled) {
        StudioSwitchRow("液态玻璃", "按键边缘亮边，按住时变亮", liquid) { enabled ->
            SettingsPreferences.setGlassLiquid(context, enabled)
            onThemeChanged()
        }
        if (liquid) {
            val strength = remember(tick) { com.kingzcheung.xime.ui.theme.LiquidGlass.strength(context) }
            LiquidGlassStrengthChoice(strength) { level ->
                SettingsPreferences.setGlassLiquidStrength(context, level.id)
                onThemeChanged()
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { showGlassFineTune = !showGlassFineTune }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                if (showGlassFineTune) "收起玻璃参数微调" else "展开玻璃参数微调（模糊 / 不透明度）",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                if (showGlassFineTune) "收起" else "展开",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (showGlassFineTune) {
            FrostedThemeControls(
                config = glassConfig,
                isDark = isDark,
                compact = true,
                themeId = themeId,
            ) { next ->
                FrostedGlassPreferences.save(context, next, isDark)
                onThemeChanged()
            }
        }
    }
}

@Composable
internal fun FrameAndSizePanel(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
) {
    val heightDp = remember(tick) { SettingsPreferences.getKeyboardHeightDp(context, isLandscape = false) }
    val floating = remember(tick) { SettingsPreferences.isFloatingMode(context, isLandscape = false) }
    val roundedBottom = remember(tick) { SettingsPreferences.roundedKeyboardBottom(context) }

    StudioSliderRow(
        title = "竖屏固定键盘高度",
        valueLabel = if (heightDp <= 0) "自动默认" else "$heightDp dp",
        value = (if (heightDp <= 0) 260 else heightDp).toFloat().coerceIn(180f, 380f),
        valueRange = 180f..380f,
        steps = 39,
    ) { SettingsPreferences.setKeyboardHeightDp(context, (it / 5f).roundToInt() * 5, isLandscape = false) }
    if (heightDp > 0) {
        TextButton(onClick = { SettingsPreferences.setKeyboardHeightDp(context, 0, isLandscape = false) }) {
            Text("恢复竖屏默认高度")
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Text("各排高度比例（整行缩放，不破坏对齐）", style = MaterialTheme.typography.labelLarge)
    listOf(
        KeyCustomStyleConfig.ROW_NUM to "数字行高度",
        KeyCustomStyleConfig.ROW_0 to "第一排（Q–P）高度",
        KeyCustomStyleConfig.ROW_1 to "第二排（A–L）高度",
        KeyCustomStyleConfig.ROW_2 to "第三排（Shift–⌫）高度",
        KeyCustomStyleConfig.ROW_BOTTOM to "底排（空格/回车）高度",
    ).forEach { (rowId, label) ->
        val cur = customStyle.rowHeightWeights[rowId] ?: 1f
        StudioSliderRow(
            title = label,
            valueLabel = "${(cur * 100f).roundToInt()}%",
            value = cur.coerceIn(KeyCustomStyleConfig.MIN_ROW_HEIGHT_SCALE, KeyCustomStyleConfig.MAX_ROW_HEIGHT_SCALE),
            valueRange = KeyCustomStyleConfig.MIN_ROW_HEIGHT_SCALE..KeyCustomStyleConfig.MAX_ROW_HEIGHT_SCALE,
            steps = 18,
        ) { v ->
            KeyCustomStyleStore.save(context, customStyle.withRowHeight(rowId, v))
        }
    }
    if (customStyle.rowHeightWeights.isNotEmpty()) {
        TextButton(onClick = { KeyCustomStyleStore.save(context, customStyle.copy(rowHeightWeights = emptyMap())) }) {
            Text("恢复各排默认高度比例")
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    val floatingLocked = com.kingzcheung.xime.ui.keyboard.rememberFloatingGeometryLocked()
    var perOrientation by remember(tick) {
        mutableStateOf(com.kingzcheung.xime.settings.OrientationLayouts.isEnabled(context))
    }
    StudioSwitchRow("横竖屏分开记布局", "横屏、竖屏和折叠屏的两块屏各用各的布局", perOrientation) {
        perOrientation = it
        com.kingzcheung.xime.settings.OrientationLayouts.setEnabled(context, it)
    }
    StudioSwitchRow("悬浮键盘模式", "卡片式悬浮显示，可自由拖动", floating) {
        SettingsPreferences.setFloatingMode(context, it, isLandscape = false)
    }
    StudioSwitchRow(
        "锁定悬浮键盘位置和大小",
        "锁定后不能移动或缩放，长按底部横条可解锁",
        floatingLocked,
        searchAliases = listOf("键盘尺寸与位置"),
    ) {
        SettingsPreferences.setFloatingGeometryLocked(context, it)
    }
    StudioSwitchRow("底部圆角与透明导航栏", "底部圆角并使系统导航栏透明", roundedBottom) {
        SettingsPreferences.setRoundedKeyboardBottom(context, it)
    }
    StudioSwitchRow("加宽按键", "缩小左右边距和横向键缝，键帽更宽", inputSettings.wideKeys) {
        SettingsPreferences.setWideKeysEnabled(context, it)
    }
    StudioSwitchRow("分体键盘", "键盘左右分栏排布（适合大屏或双手）", inputSettings.splitKeyboardEnabled) {
        SettingsPreferences.setSplitKeyboardEnabled(context, it)
    }
    if (inputSettings.splitKeyboardEnabled) {
        StudioSwitchRow("分体右半边补充 G 键", "右半中排多放一个 G 键", inputSettings.splitRightG, searchAliases = listOf("右半边也放 G 键")) {
            SettingsPreferences.setSplitRightGEnabled(context, it)
        }
        StudioSwitchRow("填满分体中缝与两侧空白", "用键盘底色填满镂空区域", inputSettings.fillBlankAreas, searchAliases = listOf("填满留空处")) {
            inputSettings.copy(fillBlankAreas = it).save(context)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VisualEffectsOnlyPanel(context: Context, tick: Int, inputSettings: KeyboardInputPreferences) {
    val prefs = remember(context) { SettingsPreferences.getPrefsPublic(context) }
    val glowOn = remember(tick) { KeyEffectPreferences.glowEnabled(prefs) }
    val animOn = remember(tick) { KeyEffectPreferences.animationEnabled(prefs) }
    val gapLight = remember(tick) { com.kingzcheung.xime.settings.KeyGapLightPreferences.read(prefs) }
    var showGapLightDetails by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        StudioSwitchRow("按键动效", "点按时键帽轻缩放回弹", animOn) { KeyEffectPreferences.setAnimationEnabled(prefs, it) }
        PerformanceCostNote(com.kingzcheung.xime.settings.PerformanceCosts.Item.KEY_ANIMATION)
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        StudioSwitchRow("键内炫光", "点按时按键表面闪过半秒渐变光效", glowOn) { KeyEffectPreferences.setGlowEnabled(prefs, it) }
        PerformanceCostNote(com.kingzcheung.xime.settings.PerformanceCosts.Item.KEY_GLOW)
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        StudioSwitchRow("键缝动效", "打字、删除、上屏或说话时沿键帽缝隙扩散光效", gapLight.enabled) { enabled ->
            com.kingzcheung.xime.settings.KeyGapLightPreferences.setEnabled(prefs, enabled)
            if (enabled) showGapLightDetails = true
        }
        PerformanceCostNote(com.kingzcheung.xime.settings.PerformanceCosts.Item.KEY_GAP_LIGHT)
    }

    if (gapLight.enabled) {
        val enabledEventCount = listOf(
            gapLight.typing, gapLight.delete, gapLight.commit, gapLight.switch,
            gapLight.hold, gapLight.space, gapLight.voice,
        ).count { it }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showGapLightDetails = !showGapLightDetails },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("键缝动效细调", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                        Text(
                            "样式：${gapLight.style.title} / 亮度 ${(gapLight.brightness * 100).roundToInt()}% / 已开 $enabledEventCount 项场景",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        if (showGapLightDetails) "收起" else "展开",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (showGapLightDetails) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    KeyGapLightDetailSettings(gapLight) { next ->
                        com.kingzcheung.xime.settings.KeyGapLightPreferences.save(prefs, next)
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(4.dp))
    KeyEffectPreviewStrip(glowOn, animOn, gapLight)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BottomLiftSettingsPanel(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
) {
    val bottomPosition = remember(tick) { SettingsPreferences.keyboardBottomPosition(context) }
    val adjustDp = remember(tick) { SettingsPreferences.getKeyboardBottomAdjustmentDp(context) }
    val systemHeightDp = remember(tick) {
        SettingsPreferences.getKeyboardBottomSystemHeightDp(context)
            ?: SettingsPreferences.DEFAULT_SYSTEM_LIFT_HEIGHT_DP
    }
    val lowest = -80
    val value = adjustDp.coerceAtLeast(lowest)
    val reference = "「${bottomPosition.label}」的位置"
    val positionText = when {
        value == 0 -> "底部留白 0 dp"
        value > 0 -> "从${reference}抬高 ${value} dp"
        else -> "从${reference}调低 ${-value} dp"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .settingsSearchAnchor("底部位置", bleed = 6.dp, bleedVertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("底部位置", style = MaterialTheme.typography.titleSmall)
        SettingsPreferences.KeyboardBottomPosition.entries.forEach { option ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { SettingsPreferences.setKeyboardBottomPosition(context, option) }
                    .padding(vertical = 6.dp, horizontal = 4.dp)
                    .let { mod ->
                        mod.then(
                            Modifier.semantics {
                                contentDescription = option.label
                            },
                        )
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.material3.RadioButton(
                    selected = bottomPosition == option,
                    onClick = null,
                    modifier = Modifier.testTag("bottom-position:${option.name}"),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(option.label, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        option.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .settingsSearchAnchor("底部留白校准", bleed = 6.dp, bleedVertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(positionText, style = MaterialTheme.typography.titleSmall)
        Text(
            "底下空太多就调低，底排被挡住就抬高",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { SettingsPreferences.setKeyboardBottomAdjustmentDp(context, (value - 2).coerceAtLeast(lowest)) },
                enabled = value > lowest,
            ) { Text("调低") }
            OutlinedButton(
                onClick = { SettingsPreferences.setKeyboardBottomAdjustmentDp(context, (value + 2).coerceAtMost(80)) },
                enabled = value < 80,
            ) { Text("抬高") }
            OutlinedButton(
                onClick = { SettingsPreferences.setKeyboardBottomAdjustmentDp(context, systemHeightDp) },
                enabled = value != systemHeightDp,
                modifier = Modifier.testTag("bottom-calibration-system-height"),
            ) { Text("系统高度") }
        }
        TextButton(
            onClick = { SettingsPreferences.resetKeyboardBottomCalibration(context) },
            enabled = bottomPosition != SettingsPreferences.KeyboardBottomPosition.AUTO || adjustDp != 0,
        ) { Text("恢复默认（自动、留白 0）") }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    StudioSwitchRow(
        "底部留白快捷按钮",
        "留白足够高时在左右两侧显示快捷按钮（支持工具栏常用功能）",
        inputSettings.bottomLiftActions,
    ) {
        inputSettings.copy(bottomLiftActions = it).save(context)
    }
    if (inputSettings.bottomLiftActions) {
        Text(
            "左侧快捷按钮功能",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.settingsSearchAnchor("底部留白左侧按钮功能", bleed = 6.dp, bleedVertical = 4.dp),
        )
        ScrollableRowWithHint {
            BottomLiftAction.entries.forEach { act ->
                val actIcon = act.toolbarButton?.icon ?: Icons.Default.KeyboardHide
                SettingsChoiceChip(
                    selected = inputSettings.bottomLiftLeftAction == act,
                    onClick = { inputSettings.copy(bottomLiftLeftAction = act).save(context) },
                    leadingIcon = { Icon(actIcon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(act.label, maxLines = 1) },
                )
            }
        }
        Text(
            "右侧快捷按钮功能",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.settingsSearchAnchor("底部留白右侧按钮功能", bleed = 6.dp, bleedVertical = 4.dp),
        )
        ScrollableRowWithHint {
            BottomLiftAction.entries.forEach { act ->
                val actIcon = act.toolbarButton?.icon ?: Icons.Default.KeyboardHide
                SettingsChoiceChip(
                    selected = inputSettings.bottomLiftRightAction == act,
                    onClick = { inputSettings.copy(bottomLiftRightAction = act).save(context) },
                    leadingIcon = { Icon(actIcon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(act.label, maxLines = 1) },
                )
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Text("底部留白区自定义背景色（滑块）", style = MaterialTheme.typography.labelLarge)
    StudioFullColorPalettePanel(
        context = context,
        scheme = scheme,
        isDark = isDark,
        customStyle = customStyle,
        slots = listOf(PaletteColorSlot.BOTTOM_BAR_BG, PaletteColorSlot.KEYBOARD_BG),
        initialSlot = PaletteColorSlot.BOTTOM_BAR_BG,
    )
}

/* ========================================================================== */
/* Tab 2: 26键（中文 / 英文 + 结构开关条 + 点键编辑符号/功能）                 */
/* ========================================================================== */

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QwertyStudioTab(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    hintsUp: Boolean,
    hintsDown: Boolean,
    onOpenCustomLayout: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var english by rememberSaveable { mutableStateOf(false) }
    val variant = CornerVariant.of(inputSettings.numberRow, hintsUp, hintsDown)
    var selectedLetter by rememberSaveable { mutableStateOf<String?>("a") }
    var selectedFn by rememberSaveable { mutableStateOf<String?>(null) }
    /** 0 = 符号/功能, 1 = 尺寸与圆角, 2 = 单键皮肤 */
    var keySubTab by rememberSaveable { mutableIntStateOf(0) }
    var values by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var originalOverrides by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var originalValues by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var swipes by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var followOverrides by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var bottomPunctOverrides by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loaded by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf("") }
    var syncRev by remember { mutableIntStateOf(0) }
    var englishFollowZh by remember(tick, syncRev) {
        mutableStateOf(QwertySwipeSymbols.isEnglishFollowChinese(context))
    }
    var showSyncDialog by remember { mutableStateOf(false) }

    LaunchedEffect(english, variant, syncRev) {
        loaded = false
        swipes = LetterSwipeBindings.load(context, english)
        val loadedValues = withContext(Dispatchers.IO) {
            KeysConfigHelper.qwertySymbolEditorValues(context, english, variant)
        }
        originalOverrides = QwertySwipeSymbols.load(context, english, variant)
        originalValues = loadedValues
        values = loadedValues
        followOverrides = QwertySwipeSymbols.loadFollows(context, english, variant)
        bottomPunctOverrides = QwertySwipeSymbols.loadBottomPunctuation(context, english)
        loaded = true
    }

    fun persistLetter(
        nextValues: Map<String, String>,
        nextSwipes: Map<String, String> = swipes,
        nextFollows: Map<String, Boolean> = followOverrides,
        notice: String = "已保存",
    ) {
        val snapshot = originalOverrides + nextValues.filter { (k, v) -> originalValues[k] != v }
        values = nextValues
        swipes = nextSwipes
        followOverrides = nextFollows
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    QwertySwipeSymbols.save(context, english, snapshot, nextSwipes, variant, nextFollows)
                }
            }.onSuccess {
                originalOverrides = snapshot
                originalValues = nextValues
                statusMsg = notice
            }.onFailure { statusMsg = "保存失败：${it.message}" }
        }
    }

    // 语言切换 + 结构并行开关条
    ScrollableRowWithHint {
        SettingsChoiceChip(selected = !english, onClick = { english = false }, label = { Text("中文 26 键") })
        SettingsChoiceChip(selected = english, onClick = { english = true }, label = { Text("英文 26 键") })
        SettingsChoiceChip(
            selected = inputSettings.numberRow,
            onClick = { SettingsPreferences.setNumberRowEnabled(context, !inputSettings.numberRow) },
            label = { Text("数字行") },
        )
        SettingsChoiceChip(
            selected = hintsUp,
            onClick = { SettingsPreferences.setSwipeUpHintsEnabled(context, !hintsUp) },
            label = { Text("上角标") },
        )
        SettingsChoiceChip(
            selected = hintsDown,
            onClick = { SettingsPreferences.setSwipeDownHintsEnabled(context, !hintsDown) },
            label = { Text("下角标") },
        )
    }

    val cornerStateLabel = CornerVariant.displayLabel(inputSettings.numberRow, hintsUp, hintsDown)
    Text(
        "当前状态：${if (english) "英文" else "中文"} 26 键（$cornerStateLabel）。点字母键可改角标与快捷动作，点 !@# 或 123 可配 Ctrl 开关，点第二排两侧占位格可关闭留白。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    val follows = QwertySwipeSymbols.follows(english, variant, followOverrides)
    val reverseSwipe = inputSettings.reverseSymbolSwipe
    val activeFn = KeyFunctionTarget.entries.firstOrNull { it.name == selectedFn }
    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun paintOrSelect(targetStyleId: String, onSelect: () -> Unit) {
        val brush = skinBrush
        if (brush != null) {
            KeyCustomStyleStore.save(
                context,
                customStyle.applySkinToKeys(listOf(targetStyleId), brush.isDark, brush.skin),
            )
            skinBrush = brush.copy(paintedCount = brush.paintedCount + 1)
        } else {
            onSelect()
        }
    }

    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    var selectedNumRowId by rememberSaveable { mutableStateOf("numrow_1") }
    var selectedNumRowLabel by rememberSaveable { mutableStateOf("1") }

    // 26 键完整交互示意图
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (inputSettings.numberRow) {
            StudioNumberRowPreview(
                keys = inputSettings.numberRowKeys(),
                selectedId = if (activeFn == KeyFunctionTarget.NUMBER_ROW) selectedNumRowId else null,
                customStyle = customStyle,
                isDark = isDark,
                onKeyClick = { styleId, label ->
                    paintOrSelect(styleId) {
                        selectedLetter = null
                        selectedFn = KeyFunctionTarget.NUMBER_ROW.name
                        selectedNumRowId = styleId
                        selectedNumRowLabel = label
                    }
                },
            )
        }

        val rows = QwertySwipeSymbols.rows.map { r -> r.map(Char::toString) }
        val defaultKeyBg = MaterialTheme.colorScheme.surfaceVariant
        val defaultKeyText = MaterialTheme.colorScheme.onSurfaceVariant
        val defaultSpecialBg = MaterialTheme.colorScheme.surfaceContainerHighest

        rows.forEachIndexed { rowIdx, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (rowIdx == 1) {
                    val leftMode = customStyle.effectiveRow2LeftGapMode()
                    val leftSel = activeFn == KeyFunctionTarget.ROW2_LEFT_GAP
                    val leftLabel = when (leftMode) {
                        KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR -> "←\nA"
                        KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW -> "整\n排"
                        else -> "留\n白"
                    }
                    Surface(
                        modifier = Modifier
                            .weight(0.5f)
                            .height(58.dp)
                            .clickable {
                                selectedLetter = null
                                selectedFn = KeyFunctionTarget.ROW2_LEFT_GAP.name
                                statusMsg = ""
                            },
                        shape = RoundedCornerShape(8.dp),
                        color = when {
                            leftSel -> MaterialTheme.colorScheme.secondaryContainer
                            leftMode != KeyCustomStyleConfig.ROW2_GAP_KEEP -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                        },
                        border = BorderStroke(
                            width = if (leftSel) 2.dp else 1.dp,
                            color = if (leftSel) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f),
                        ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = leftLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                color = if (leftSel || leftMode != KeyCustomStyleConfig.ROW2_GAP_KEEP) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                                },
                                maxLines = 2,
                            )
                        }
                    }
                }
                if (rowIdx == 2) {
                    StudioKeyCap(
                        label = "⇧",
                        weight = 1.4f * customStyle.widthScaleFor("shift"),
                        selected = activeFn == KeyFunctionTarget.SHIFT,
                        special = true,
                        heightDp = 58,
                        customStyle = customStyle,
                        styleKeyId = "shift",
                        isDark = isDark,
                    ) { paintOrSelect("shift") { selectedLetter = null; selectedFn = KeyFunctionTarget.SHIFT.name } }
                }
                row.forEach { key ->
                    val (boundUp, boundDown) = LetterSwipeBindings.cornerLabels(swipes, key, reverseSwipe)
                    val isSel = selectedLetter == key && activeFn == null
                    val keyRadius = customStyle.resolveCornerRadius(key, 8.dp)
                    val customSkin = customStyle.resolveSkinColors(key, isDark, defaultKeyBg, defaultKeyText)
                    val capBg = when {
                        customSkin != null -> customSkin.first
                        isSel -> MaterialTheme.colorScheme.secondaryContainer
                        else -> defaultKeyBg
                    }
                    val capText = customSkin?.second ?: Color.Unspecified
                    val studioSubColor = customStyle.paletteFor(isDark).keySubTextArgb?.let {
                        val c = Color(it)
                        c.copy(alpha = (c.alpha * inputSettings.cornerHintOpacity).coerceIn(0f, 1f))
                    }
                    val cornerPreviewColor = studioSubColor ?: capText
                    val extraInset = (customStyle.geometryFor(key)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
                    Box(
                        modifier = Modifier
                            .weight(1f * customStyle.widthScaleFor(key))
                            .height(58.dp)
                            .padding(extraInset),
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(58.dp)
                                .clickable(enabled = loaded) {
                                    paintOrSelect(key) { selectedLetter = key; selectedFn = null; statusMsg = "" }
                                },
                            shape = RoundedCornerShape(keyRadius),
                            color = capBg,
                            border = if (isSel) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                if (hintsUp) {
                                    Text(
                                        boundUp ?: values["up.$key"].orEmpty(),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        textDecoration = TextDecoration.Underline.takeIf { boundUp == null && "up.$key" in follows },
                                        color = if (boundUp != null) (studioSubColor ?: MaterialTheme.colorScheme.primary) else cornerPreviewColor,
                                    )
                                }
                                Text(key.uppercase(), style = MaterialTheme.typography.titleSmall, color = capText)
                                if (hintsDown) {
                                    Text(
                                        boundDown ?: values["down.$key"].orEmpty(),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        textDecoration = TextDecoration.Underline.takeIf { boundDown == null && "down.$key" in follows },
                                        color = if (boundDown != null) (studioSubColor ?: MaterialTheme.colorScheme.primary) else cornerPreviewColor,
                                    )
                                }
                            }
                        }
                    }
                }
                if (rowIdx == 1) {
                    val rightMode = customStyle.effectiveRow2RightGapMode()
                    val rightSel = activeFn == KeyFunctionTarget.ROW2_RIGHT_GAP
                    val rightLabel = when (rightMode) {
                        KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR -> "L\n→"
                        KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW -> "整\n排"
                        else -> "留\n白"
                    }
                    Surface(
                        modifier = Modifier
                            .weight(0.5f)
                            .height(58.dp)
                            .clickable {
                                selectedLetter = null
                                selectedFn = KeyFunctionTarget.ROW2_RIGHT_GAP.name
                                statusMsg = ""
                            },
                        shape = RoundedCornerShape(8.dp),
                        color = when {
                            rightSel -> MaterialTheme.colorScheme.secondaryContainer
                            rightMode != KeyCustomStyleConfig.ROW2_GAP_KEEP -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                        },
                        border = BorderStroke(
                            width = if (rightSel) 2.dp else 1.dp,
                            color = if (rightSel) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f),
                        ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = rightLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                color = if (rightSel || rightMode != KeyCustomStyleConfig.ROW2_GAP_KEEP) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                                },
                                maxLines = 2,
                            )
                        }
                    }
                }
                if (rowIdx == 2) {
                    StudioKeyCap(
                        label = "⌫",
                        weight = 1.4f * customStyle.widthScaleFor("delete"),
                        selected = activeFn == KeyFunctionTarget.DELETE,
                        special = true,
                        heightDp = 58,
                        customStyle = customStyle,
                        styleKeyId = "delete",
                        isDark = isDark,
                    ) { paintOrSelect("delete") { selectedLetter = null; selectedFn = KeyFunctionTarget.DELETE.name } }
                }
            }
        }

        // 26 键底排功能键（逗号/句号关闭时仍在预览中灰显保留，方便随时点选恢复）
        val commaOn = inputSettings.qwertyCommaKey
        val periodOn = inputSettings.qwertyPeriodKey
        val (defComma, defPeriod) = spacePunctuationKeys(true, true, fullWidth = true, english = english)
        val bottomWeights = QwertyBottomRowWeights.Standard
        val previewBottom = rememberPreviewBottomRowWeights(
            context = context,
            bottomWeights = bottomWeights,
            customStyle = customStyle,
            hasComma = defComma != null,
            hasPeriod = defPeriod != null,
            inputSettings = inputSettings,
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            StudioKeyCap(
                label = "!@#",
                weight = previewBottom.symbol,
                selected = activeFn == KeyFunctionTarget.SYMBOL,
                special = true,
                customStyle = customStyle,
                styleKeyId = "symbol",
                isDark = isDark,
                hidden = customStyle.isKeyHidden("symbol"),
            ) {
                paintOrSelect("symbol") { selectedLetter = null; selectedFn = KeyFunctionTarget.SYMBOL.name }
            }
            StudioKeyCap(
                label = "123",
                weight = previewBottom.number,
                selected = activeFn == KeyFunctionTarget.NUMBER,
                special = true,
                customStyle = customStyle,
                styleKeyId = "number",
                isDark = isDark,
                hidden = customStyle.isKeyHidden("number"),
            ) {
                paintOrSelect("number") { selectedLetter = null; selectedFn = KeyFunctionTarget.NUMBER.name }
            }
            if (defComma != null) {
                val tapLabel = bottomPunctOverrides["tap.${QwertySwipeSymbols.COMMA_KEY}"]?.ifEmpty { null } ?: defComma.primary
                StudioKeyCap(
                    label = tapLabel,
                    weight = previewBottom.comma,
                    selected = activeFn == KeyFunctionTarget.COMMA,
                    special = false,
                    customStyle = customStyle,
                    styleKeyId = "comma",
                    isDark = isDark,
                    hidden = !commaOn || customStyle.isKeyHidden("comma"),
                ) {
                    paintOrSelect("comma") { selectedLetter = null; selectedFn = KeyFunctionTarget.COMMA.name }
                }
            }
            StudioKeyCap(
                label = if (english) {
                    customStyle.customEnglishSpaceLabel?.takeIf { it.isNotBlank() } ?: "English"
                } else {
                    customStyle.customSpaceLabel?.takeIf { it.isNotBlank() } ?: "空格"
                },
                weight = previewBottom.space,
                selected = activeFn == KeyFunctionTarget.SPACE,
                special = false,
                customStyle = customStyle,
                styleKeyId = "space",
                isDark = isDark,
            ) { paintOrSelect("space") { selectedLetter = null; selectedFn = KeyFunctionTarget.SPACE.name } }
            if (defPeriod != null) {
                val tapLabel = bottomPunctOverrides["tap.${QwertySwipeSymbols.PERIOD_KEY}"]?.ifEmpty { null } ?: defPeriod.primary
                StudioKeyCap(
                    label = tapLabel,
                    weight = previewBottom.period,
                    selected = activeFn == KeyFunctionTarget.PERIOD,
                    special = false,
                    customStyle = customStyle,
                    styleKeyId = "period",
                    isDark = isDark,
                    hidden = !periodOn || customStyle.isKeyHidden("period"),
                ) {
                    paintOrSelect("period") { selectedLetter = null; selectedFn = KeyFunctionTarget.PERIOD.name }
                }
            }
            if (bottomWeights.language > 0f) {
                StudioKeyCap(
                    label = "🌐",
                    weight = previewBottom.language,
                    selected = activeFn == KeyFunctionTarget.LANGUAGE,
                    special = true,
                    customStyle = customStyle,
                    styleKeyId = "language",
                    isDark = isDark,
                    hidden = customStyle.isKeyHidden("language"),
                ) {
                    paintOrSelect("language") { selectedLetter = null; selectedFn = KeyFunctionTarget.LANGUAGE.name }
                }
            }
            StudioKeyCap(
                label = "↵",
                weight = previewBottom.enter,
                selected = activeFn == KeyFunctionTarget.ENTER,
                special = true,
                customStyle = customStyle,
                styleKeyId = "enter",
                isDark = isDark,
            ) {
                paintOrSelect("enter") { selectedLetter = null; selectedFn = KeyFunctionTarget.ENTER.name }
            }
        }
    }

    // 下方原位属性卡片（点哪里显示哪里）
    val activeStyleKeyId: String? = when (activeFn) {
        KeyFunctionTarget.SHIFT -> "shift"
        KeyFunctionTarget.DELETE -> "delete"
        KeyFunctionTarget.SYMBOL -> "symbol"
        KeyFunctionTarget.NUMBER -> "number"
        KeyFunctionTarget.COMMA -> "comma"
        KeyFunctionTarget.SPACE -> "space"
        KeyFunctionTarget.PERIOD -> "period"
        KeyFunctionTarget.LANGUAGE -> "language"
        KeyFunctionTarget.ENTER -> "enter"
        KeyFunctionTarget.NUMBER_ROW -> selectedNumRowId
        else -> if (activeFn == null) selectedLetter else null
    }
    val activeFnTitle = if (activeFn == KeyFunctionTarget.NUMBER_ROW) "数字行「$selectedNumRowLabel」" else activeFn?.title.orEmpty()

    if (activeFn != null) {
        StudioPanelCard(
            title = activeFnTitle,
            scope = if (activeFn == KeyFunctionTarget.COMMA || activeFn == KeyFunctionTarget.PERIOD)
                "${if (english) "英文" else "中文"} 26 键底排标点" else "功能键行为与单键外观",
        ) {
            if (activeStyleKeyId != null) {
                ScrollableRowWithHint {
                    SettingsChoiceChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                    SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸与圆角") })
                    SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                }
            }
            if (activeStyleKeyId != null && keySubTab == 1) {
                PerKeyGeometryPanel(context, activeStyleKeyId, activeFnTitle, customStyle)
            } else if (activeStyleKeyId != null && keySubTab == 2) {
                PerKeySkinPanel(context, activeStyleKeyId, activeFnTitle, customStyle, isDark, skinBrush) { skinBrush = it }
            } else when (activeFn) {
                KeyFunctionTarget.SHIFT -> ShiftKeyPanel(context, inputSettings)
                KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings, customStyle)
                KeyFunctionTarget.SYMBOL -> SymbolKeyPanel(context, inputSettings, "symbol", customStyle)
                KeyFunctionTarget.NUMBER -> SymbolKeyPanel(context, inputSettings, "number", customStyle)
                KeyFunctionTarget.LANGUAGE -> LanguageKeyPanel(context, inputSettings, customStyle)
                KeyFunctionTarget.SPACE -> SpaceKeyPanel(context, inputSettings, customStyle, isDark, englishMode = english)
                KeyFunctionTarget.ENTER -> EnterKeyPanel(context, tick)
                KeyFunctionTarget.NUMBER_ROW -> {
                    SideSymbolEditor(SideSymbolTarget.NUMBER_ROW)
                }
                KeyFunctionTarget.ROW2_LEFT_GAP -> Row2EdgeGapPanel(context, isLeft = true, customStyle = customStyle)
                KeyFunctionTarget.ROW2_RIGHT_GAP -> Row2EdgeGapPanel(context, isLeft = false, customStyle = customStyle)
                KeyFunctionTarget.COMMA, KeyFunctionTarget.PERIOD -> {
                    val isComma = activeFn == KeyFunctionTarget.COMMA
                    val id = if (isComma) QwertySwipeSymbols.COMMA_KEY else QwertySwipeSymbols.PERIOD_KEY
                    val commaEnabled = inputSettings.qwertyCommaKey
                    val periodEnabled = inputSettings.qwertyPeriodKey
                    val (dC, dP) = spacePunctuationKeys(commaEnabled, periodEnabled, fullWidth = true, english = english)
                    val (leftSplit, rightSplit) = syllableSplitOnPunctuation(inputSettings.syllableSplitKey, dC, dP)
                    val defKey = if (isComma) dC else dP
                    val defTap = defKey?.primary.orEmpty()
                    val defUp = defKey?.alternate.orEmpty()
                    val defDown = if ((isComma && leftSplit) || (!isComma && rightSplit)) SYLLABLE_SEPARATOR else ""
                    var tapText by remember(id, english, bottomPunctOverrides) { mutableStateOf(bottomPunctOverrides["tap.$id"].orEmpty()) }
                    var upText by remember(id, english, bottomPunctOverrides) { mutableStateOf(bottomPunctOverrides["up.$id"] ?: defUp) }
                    var downText by remember(id, english, bottomPunctOverrides) { mutableStateOf(bottomPunctOverrides["down.$id"] ?: defDown) }

                    StudioSwitchRow(
                        if (isComma) "隐藏「，」逗号键" else "隐藏「。」句号键",
                        "隐藏后由空格键自动补宽；仍可在上方预览中点击恢复显示",
                        if (isComma) !commaEnabled else !periodEnabled,
                        searchAliases = if (isComma) listOf("空格两侧的标点", "空格左侧逗号键") else listOf("空格右侧句号键"),
                    ) { hidden ->
                        if (isComma) inputSettings.copy(qwertyCommaKey = !hidden).save(context)
                        else inputSettings.copy(qwertyPeriodKey = !hidden).save(context)
                    }
                    OutlinedTextField(
                        value = tapText,
                        onValueChange = { tapText = it },
                        label = { Text("点按字符（留空为默认「$defTap」）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = upText,
                            onValueChange = { upText = it },
                            label = { Text("上方滑动") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = downText,
                            onValueChange = { downText = it },
                            label = { Text("下方滑动") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val next = bottomPunctOverrides.toMutableMap()
                            if (tapText.isBlank()) next.remove("tap.$id") else next["tap.$id"] = tapText
                            if (upText == defUp) next.remove("up.$id") else next["up.$id"] = upText
                            if (downText == defDown) next.remove("down.$id") else next["down.$id"] = downText
                            bottomPunctOverrides = next
                            scope.launch {
                                withContext(Dispatchers.IO) { QwertySwipeSymbols.saveBottomPunctuation(context, english, next) }
                                statusMsg = "底排标点已保存"
                            }
                        }) { Text("保存此键") }
                        TextButton(onClick = {
                            val next = bottomPunctOverrides - setOf("tap.$id", "up.$id", "down.$id")
                            bottomPunctOverrides = next
                            scope.launch {
                                withContext(Dispatchers.IO) { QwertySwipeSymbols.saveBottomPunctuation(context, english, next) }
                                statusMsg = "已恢复默认"
                            }
                        }) { Text("恢复默认") }
                    }
                }
                else -> Unit
            }
        }
    } else if (selectedLetter != null) {
        val key = selectedLetter!!
        val upKey = "up.$key"
        val downKey = "down.$key"
        var upText by remember(key, english, variant, values) { mutableStateOf(values[upKey].orEmpty()) }
        var downText by remember(key, english, variant, values) { mutableStateOf(values[downKey].orEmpty()) }
        val upFollow = upKey in follows
        val downFollow = downKey in follows

        val rightNeighbor = key.singleOrNull()?.let { ch ->
            QwertySwipeSymbols.rows.firstOrNull { ch in it }?.let { r ->
                val idx = r.indexOf(ch)
                if (idx >= 0 && idx + 1 < r.length) r[idx + 1].toString() else null
            }
        }

        StudioPanelCard(
            title = "按键「${key.uppercase()}」",
            scope = "${if (english) "英文" else "中文"} 26 键 - $cornerStateLabel",
        ) {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸与圆角") })
                SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
            }
            if (keySubTab == 1) {
                PerKeyGeometryPanel(context, key, "按键「${key.uppercase()}」", customStyle)
            } else if (keySubTab == 2) {
                PerKeySkinPanel(context, key, "按键「${key.uppercase()}」", customStyle, isDark, skinBrush) { skinBrush = it }
            } else {
                var showHiddenCorners by rememberSaveable { mutableStateOf(false) }
                val hasHiddenCorner = !hintsUp || !hintsDown
                val canEditHidden = hasHiddenCorner && !inputSettings.hideCornerDisablesSwipe
                val showUpEditor = hintsUp || (canEditHidden && showHiddenCorners)
                val showDownEditor = hintsDown || (canEditHidden && showHiddenCorners)

                if (showUpEditor || showDownEditor) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (showUpEditor) {
                            OutlinedTextField(
                                value = upText,
                                onValueChange = { upText = it },
                                label = { Text(if (hintsUp) "上方角标" else "上方角标（已隐藏，可盲滑）") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (showDownEditor) {
                            OutlinedTextField(
                                value = downText,
                                onValueChange = { downText = it },
                                label = { Text(if (hintsDown) "下方角标" else "下方角标（已隐藏，可盲滑）") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (showUpEditor xor showDownEditor) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    if (!english) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (showUpEditor) {
                                SettingsChoiceChip(
                                    selected = upFollow,
                                    onClick = { persistLetter(values, swipes, followOverrides + (upKey to !upFollow), "已切换全半角跟随") },
                                    label = { Text("上方跟随全半角") },
                                )
                            }
                            if (showDownEditor) {
                                SettingsChoiceChip(
                                    selected = downFollow,
                                    onClick = { persistLetter(values, swipes, followOverrides + (downKey to !downFollow), "已切换全半角跟随") },
                                    label = { Text("下方跟随全半角") },
                                )
                            }
                        }
                    }
                }
                if (canEditHidden) {
                    TextButton(
                        onClick = { showHiddenCorners = !showHiddenCorners },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    ) {
                        Text(
                            if (showHiddenCorners) "收起已隐藏角标" else "编辑已隐藏的角标（仍可盲滑输入）",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (showUpEditor || showDownEditor) {
                        Button(onClick = {
                            persistLetter(values + (upKey to upText) + (downKey to downText), notice = "已保存 ${key.uppercase()} 键")
                        }) { Text("保存此键") }
                    }
                    if (rightNeighbor != null) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                val pairName = "${key.uppercase()}${rightNeighbor.uppercase()}"
                                val created = CustomKeyboardLayout.fresh()
                                    .copy(name = "26键合键($pairName)")
                                    .merge(key)
                                runCatching {
                                    withContext(Dispatchers.IO) { CustomKeyboardLayouts.save(context, created) }
                                }.onSuccess {
                                    statusMsg = "已派生个人合键布局并合并「$pairName」，前往「自定义布局」可继续合并"
                                    onOpenCustomLayout()
                                }.onFailure { statusMsg = "合并失败：${it.message}" }
                            }
                        }) { Text("与右侧 ${rightNeighbor.uppercase()} 合并") }
                    }
                }
                if (statusMsg.isNotBlank()) {
                    Text(statusMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                QwertyLetterSwipeActionSection(
                    letter = key,
                    swipes = swipes,
                    reverseSwipe = reverseSwipe,
                    onUpdateSwipe = { slot, actionId ->
                        val nextSwipes = if (actionId.isEmpty()) swipes - slot else swipes + (slot to actionId)
                        persistLetter(values, nextSwipes, followOverrides, notice = "已更新 ${key.uppercase()} 键滑动动作")
                    },
                )
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("中英文 26 键角标同步", style = MaterialTheme.typography.labelLarge)
        StudioSwitchRow(
            title = "英文跟随中文角标（自动转半角）",
            subtitle = "开启后英文 26 键实时复用中文角标并自动转为半角符号，无需两边分别维护",
            checked = englishFollowZh,
        ) { enabled ->
            englishFollowZh = enabled
            scope.launch {
                withContext(Dispatchers.IO) { QwertySwipeSymbols.setEnglishFollowChinese(context, enabled) }
                syncRev++
                statusMsg = if (enabled) "已开启：英文 26 键实时跟随中文角标（自动转半角）" else "已关闭实时跟随，英文 26 键独立维护"
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = { showSyncDialog = true }) {
                Text("一键同步中文角标到英文")
            }
        }
        StudioSwitchRow(
            title = "隐藏角标时同步关闭对应滑动触发",
            subtitle = "关闭时仅隐藏键面显示，仍可上下盲滑输入；开启后隐藏哪一侧角标，该侧的角标滑动输入也一并停用",
            checked = inputSettings.hideCornerDisablesSwipe,
        ) { enabled ->
            inputSettings.copy(hideCornerDisablesSwipe = enabled).save(context)
        }
    }

    if (showSyncDialog) {
        AlertDialog(
            onDismissRequest = { showSyncDialog = false },
            title = { Text("同步中文角标到英文") },
            text = {
                Text("将当前「${variant.label}」下的中文 26 键 52 个上下角标、滑动动作与底排标点复制到英文 26 键，请选择同步方式：")
            },
            confirmButton = {
                Button(onClick = {
                    showSyncDialog = false
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                QwertySwipeSymbols.syncChineseToEnglish(context, variant, convertToHalfWidth = true)
                            }
                        }.onSuccess {
                            syncRev++
                            statusMsg = "已将中文角标同步到英文（自动转半角）"
                        }.onFailure { statusMsg = "同步失败：${it.message}" }
                    }
                }) { Text("自动转半角（推荐）") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        showSyncDialog = false
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    QwertySwipeSymbols.syncChineseToEnglish(context, variant, convertToHalfWidth = false)
                                }
                            }.onSuccess {
                                syncRev++
                                statusMsg = "已将中文角标原样同步到英文"
                            }.onFailure { statusMsg = "同步失败：${it.message}" }
                        }
                    }) { Text("原样复制") }
                    TextButton(onClick = { showSyncDialog = false }) { Text("取消") }
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QwertyLetterSwipeActionSection(
    letter: String,
    swipes: Map<String, String>,
    reverseSwipe: Boolean,
    onUpdateSwipe: (slot: String, actionId: String) -> Unit,
    allowedDirections: List<String> = listOf("up", "down", "left", "right"),
    context: Context = LocalContext.current,
    inputSettings: KeyboardInputPreferences = rememberKeyboardInputPreferences(),
    enableCtrlTrigger: Boolean = true,
) {
    val upperDir = LetterSwipeBindings.upperDirection(reverseSwipe)
    val lowerDir = LetterSwipeBindings.lowerDirection(reverseSwipe)
    val ctrlKeyId = letter.takeIf { enableCtrlTrigger && it.length == 1 && it[0].lowercaseChar() in 'a'..'z' }?.lowercase()
    val triggerModes = if (ctrlKeyId != null) allowedDirections + "ctrl" else allowedDirections
    val defaultDir = if (upperDir in allowedDirections) upperDir else allowedDirections.first()
    var selectedDir by rememberSaveable(triggerModes) { mutableStateOf(defaultDir) }
    if (selectedDir !in triggerModes) selectedDir = defaultDir

    val isCtrlMode = selectedDir == "ctrl" && ctrlKeyId != null
    val slot = "$letter.$selectedDir"
    val swipeBinding = swipes[slot].orEmpty()
    val ctrlExplicit = if (ctrlKeyId != null) inputSettings.ctrlBindings[ctrlKeyId].orEmpty() else ""

    val isCustomText = swipeBinding.startsWith("text:")
    var wantCustomText by remember(letter, selectedDir) { mutableStateOf(isCustomText) }
    var customTextDraft by remember(letter, selectedDir, swipeBinding) {
        mutableStateOf(if (isCustomText) swipeBinding.removePrefix("text:") else "")
    }
    val showCustomText = isCustomText || wantCustomText

    val boundSummary = buildList {
        allowedDirections.forEach { dir ->
            val b = swipes["$letter.$dir"] ?: return@forEach
            val dirName = LetterSwipeBindings.directions[dir] ?: dir
            val label = LetterSwipeBindings.actions[b] ?: "文字「${b.removePrefix("text:")}」"
            add("$dirName $label")
        }
        if (ctrlKeyId != null && ctrlExplicit.isNotEmpty()) {
            add("Ctrl ${com.kingzcheung.xime.keyboard.CtrlShortcuts.bindingLabel(ctrlExplicit)}")
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("按键快捷动作", style = MaterialTheme.typography.labelLarge)
        Text(
            if (ctrlKeyId != null) {
                "为「${letter.uppercase()}」键配置各方向滑动动作及按住 Ctrl 时的触发功能；未设滑动动作时，上下滑默认输入角标，左右滑默认无动作。"
            } else {
                "为「${letter.uppercase()}」键上下滑绑定编辑动作或常用短语（左右滑保留给选字母）；未绑定时上下滑默认输入角标。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (boundSummary.isNotEmpty()) {
            Text(
                "已自定义：${boundSummary.joinToString(" / ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            allowedDirections.forEach { dir ->
                val dirTitle = LetterSwipeBindings.directions.getValue(dir)
                val b = swipes["$letter.$dir"]
                val tag = b?.let { LetterSwipeBindings.actions[it] ?: "文字" }
                SettingsChoiceChip(
                    selected = selectedDir == dir,
                    onClick = { selectedDir = dir },
                    label = { Text(if (tag != null) "$dirTitle: $tag" else dirTitle) },
                )
            }
            if (ctrlKeyId != null) {
                val ctrlTag = ctrlExplicit.takeIf { it.isNotEmpty() }?.let {
                    com.kingzcheung.xime.keyboard.CtrlShortcuts.faceLabel(it)
                        ?: if (it == com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE) "禁" else "自定义"
                }
                SettingsChoiceChip(
                    selected = selectedDir == "ctrl",
                    onClick = { selectedDir = "ctrl" },
                    label = { Text(if (ctrlTag != null) "Ctrl 触发: $ctrlTag" else "Ctrl 触发") },
                )
            }
        }

        if (isCtrlMode && ctrlKeyId != null) {
            KeyCtrlActionPicker(
                keyId = ctrlKeyId,
                keyTitle = "「${letter.uppercase()}」键",
                inputSettings = inputSettings,
                context = context,
                showHeader = false,
            )
        } else {
            val isCornerDir = selectedDir == upperDir || selectedDir == lowerDir
            val dirHint = when (selectedDir) {
                upperDir -> "当前触发：${LetterSwipeBindings.directions.getValue(selectedDir)}（对应上方角标方向）"
                lowerDir -> "当前触发：${LetterSwipeBindings.directions.getValue(selectedDir)}（对应下方角标方向）"
                else -> "当前触发：${LetterSwipeBindings.directions.getValue(selectedDir)}（默认无动作）"
            }
            Text(dirHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SettingsChoiceChip(
                    selected = swipeBinding.isEmpty() && !wantCustomText,
                    onClick = {
                        wantCustomText = false
                        onUpdateSwipe(slot, "")
                    },
                    label = { Text(if (isCornerDir) "默认（输入角标）" else "无动作") },
                )
                LetterSwipeBindings.actions.forEach { (id, title) ->
                    SettingsChoiceChip(
                        selected = swipeBinding == id && !wantCustomText,
                        onClick = {
                            wantCustomText = false
                            onUpdateSwipe(slot, id)
                        },
                        label = { Text(title) },
                    )
                }
                SettingsChoiceChip(
                    selected = showCustomText,
                    onClick = { wantCustomText = true },
                    label = { Text("输入自定义文字") },
                )
            }

            if (showCustomText) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = customTextDraft,
                        onValueChange = { customTextDraft = it },
                        label = { Text("滑动直接输入的文字") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        enabled = customTextDraft.isNotEmpty(),
                        onClick = { onUpdateSwipe(slot, "text:$customTextDraft") },
                    ) { Text("保存文字") }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyCtrlActionPicker(
    keyId: String,
    keyTitle: String,
    inputSettings: KeyboardInputPreferences,
    context: Context,
    showHeader: Boolean = true,
) {
    val defaultBinding = com.kingzcheung.xime.keyboard.CtrlShortcuts.defaultBindingFor(keyId)
    val explicit = inputSettings.ctrlBindings[keyId]
    val resolvedRaw = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveBinding(
        keyId, inputSettings.ctrlBindings, inputSettings.t9CtrlShortcuts
    )
    val resolved = com.kingzcheung.xime.keyboard.CtrlShortcuts.canonicalBinding(resolvedRaw)
    val isDefaultSelected = explicit == null && !(keyId.startsWith("t9_") && keyId.length == 4 && keyId[3] in inputSettings.t9CtrlShortcuts)
    val isDisabled = resolved == com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE
    val isCustomText = resolved.startsWith("text:")
    val isExtraLetterSelected = com.kingzcheung.xime.keyboard.CtrlShortcuts.extraLetterActions.any { (ch, _) -> resolved == "ctrl:$ch" }
    var wantCustomText by remember(keyId) { mutableStateOf(isCustomText) }
    var customTextDraft by remember(keyId, resolved) {
        mutableStateOf(if (isCustomText) resolved.removePrefix("text:") else "")
    }
    var showStandardLetters by rememberSaveable(keyId) { mutableStateOf(isExtraLetterSelected) }
    val showCustomText = isCustomText || wantCustomText

    fun saveBinding(action: String?) {
        val normalized = action?.let { com.kingzcheung.xime.keyboard.CtrlShortcuts.canonicalBinding(it) }
        val next = inputSettings.ctrlBindings.toMutableMap()
        if (normalized.isNullOrEmpty() || normalized == defaultBinding) next.remove(keyId) else next[keyId] = normalized
        val nextLegacyT9 = if (keyId.startsWith("t9_") && keyId.length == 4) {
            inputSettings.t9CtrlShortcuts - keyId[3]
        } else inputSettings.t9CtrlShortcuts
        inputSettings.copy(ctrlBindings = next, t9CtrlShortcuts = nextLegacyT9).save(context)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showHeader) {
            Text("按键快捷动作（Ctrl 触发）", style = MaterialTheme.typography.labelLarge)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "按住已开启 Ctrl 的 !@# 或 123 键并滑到或另指点按$keyTitle 时触发；当前：${com.kingzcheung.xime.keyboard.CtrlShortcuts.bindingLabel(resolved)}。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (!isDefaultSelected) {
                TextButton(
                    onClick = {
                        wantCustomText = false
                        saveBinding(null)
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) { Text("恢复默认") }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SettingsChoiceChip(
                selected = isDisabled && !wantCustomText,
                onClick = {
                    wantCustomText = false
                    saveBinding(com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE)
                },
                label = { Text("不触发") },
            )
            com.kingzcheung.xime.keyboard.CtrlShortcuts.quickActions.forEach { (id, title) ->
                SettingsChoiceChip(
                    selected = resolved == id && !wantCustomText,
                    onClick = {
                        wantCustomText = false
                        saveBinding(id)
                    },
                    label = { Text(title) },
                )
            }
            SettingsChoiceChip(
                selected = showCustomText,
                onClick = { wantCustomText = true },
                label = { Text("输入自定义文字") },
            )
            SettingsChoiceChip(
                selected = showStandardLetters || isExtraLetterSelected,
                onClick = { showStandardLetters = !showStandardLetters },
                label = { Text(if (showStandardLetters) "收起其他 Ctrl+字母" else "其他 Ctrl+字母") },
            )
        }
        if (showStandardLetters) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                com.kingzcheung.xime.keyboard.CtrlShortcuts.extraLetterActions.forEach { (ch, name) ->
                    val cmd = "ctrl:$ch"
                    SettingsChoiceChip(
                        selected = resolved == cmd && !wantCustomText,
                        onClick = {
                            wantCustomText = false
                            saveBinding(cmd)
                        },
                        label = { Text(if (name != null) "$name ${ch.uppercase()}" else "Ctrl+${ch.uppercase()}") },
                    )
                }
            }
        }
        if (showCustomText) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = customTextDraft,
                    onValueChange = { customTextDraft = it },
                    label = { Text("Ctrl 触发时直接输入的文字") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    enabled = customTextDraft.isNotEmpty(),
                    onClick = { saveBinding("text:$customTextDraft") },
                ) { Text("保存文字") }
            }
        }
    }
}

/* ========================================================================== */
/* Tab 3: 9键                                                                 */
/* ========================================================================== */

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun T9StudioTab(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
) {
    val t9CustomStyle = rememberKeyCustomStyleConfig().withGeometryScope(KeyCustomStyleConfig.SCOPE_T9)
    var selectedFn by rememberSaveable { mutableStateOf(KeyFunctionTarget.SIDE_T9.name) }
    var selectedT9Digit by rememberSaveable { mutableStateOf("2") }
    var selectedT9StyleId by rememberSaveable { mutableStateOf<String?>(null) }
    var t9SubTab by rememberSaveable { mutableIntStateOf(0) }
    var t9Swipes by remember(tick) { mutableStateOf(LetterSwipeBindings.loadT9(context)) }
    val active = KeyFunctionTarget.entries.firstOrNull { it.name == selectedFn } ?: KeyFunctionTarget.SIDE_T9

    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun paintOrSelectT9(targetStyleId: String, onSelect: () -> Unit) {
        val brush = skinBrush
        if (brush != null) {
            KeyCustomStyleStore.save(
                context,
                t9CustomStyle.applySkinToKeys(listOf(targetStyleId), brush.isDark, brush.skin),
            )
            skinBrush = brush.copy(paintedCount = brush.paintedCount + 1)
        } else {
            onSelect()
        }
    }

    ScrollableRowWithHint {
        SettingsChoiceChip(
            selected = inputSettings.t9MergeZeroIntoEnter,
            onClick = { inputSettings.copy(t9MergeZeroIntoEnter = !inputSettings.t9MergeZeroIntoEnter).save(context) },
            label = { Text("去 0 键加高回车") },
            modifier = Modifier.settingsSearchAnchor("去掉 0 键，回车加高", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = inputSettings.t9FlickLetters,
            onClick = { inputSettings.copy(t9FlickLetters = !inputSettings.t9FlickLetters).save(context) },
            label = { Text("九键拂动选字母") },
            modifier = Modifier.settingsSearchAnchor("拂动选字母", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = inputSettings.flickDirectionDisc,
            onClick = { inputSettings.copy(flickDirectionDisc = !inputSettings.flickDirectionDisc).save(context) },
            label = { Text("拂动方向圆盘") },
            modifier = Modifier.settingsSearchAnchor("拂动时显示方向圆盘", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = inputSettings.t9GlideTyping,
            onClick = { inputSettings.copy(t9GlideTyping = !inputSettings.t9GlideTyping).save(context) },
            label = { Text("九键滑行") },
        )
    }

    Text(
        "点左栏改侧栏符号，点中间 1-9 或任意功能键可编辑滑动动作、尺寸圆角与单键皮肤（支持格式刷复制）。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }

    // 九键交互示意图
    Row(
        Modifier.fillMaxWidth().settingsSearchAnchor("九键滑动动作", bleed = 4.dp, bleedVertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // 左侧符号栏
        val sideSel = active == KeyFunctionTarget.SIDE_T9
        StudioSideBarPreview(
            symbols = SideSymbolTarget.T9.resolve(inputSettings.symbolsFor(SideSymbolTarget.T9)).take(4),
            selected = sideSel,
            heightDp = 180,
            customStyle = t9CustomStyle,
            styleKeyId = "side_t9",
            isDark = isDark,
            modifier = Modifier.weight(1.1f),
        ) { paintOrSelectT9("side_t9") { selectedFn = KeyFunctionTarget.SIDE_T9.name; selectedT9StyleId = null } }

        // 中间 3x3 数字键
        Column(Modifier.weight(3.6f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(
                listOf("1" to "1 分词", "2" to "2 ABC", "3" to "3 DEF"),
                listOf("4" to "4 GHI", "5" to "5 JKL", "6" to "6 MNO"),
                listOf("7" to "7 PQRS", "8" to "8 TUV", "9" to "9 WXYZ"),
            ).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { (digit, label) ->
                        val gridSel = active == KeyFunctionTarget.T9_GRID && selectedT9StyleId == digit
                        val boundAction = t9Swipes["$digit.lower"]?.let { LetterSwipeBindings.actions[it] }
                        val defBg = if (gridSel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
                        val defText = MaterialTheme.colorScheme.onSurface
                        val customSkin = t9CustomStyle.resolveSkinColors(digit, isDark, defBg, defText)
                        val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(t9CustomStyle.resolveKeyImageFile(digit, isDark))
                        val keyImgAlpha = t9CustomStyle.resolveKeyImageAlpha(digit, isDark)
                        val radius = t9CustomStyle.resolveCornerRadius(digit, 8.dp)
                        val extraInset = (t9CustomStyle.geometryFor(digit)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
                        Box(
                            modifier = Modifier
                                .weight((1f * t9CustomStyle.widthScaleFor(digit)).coerceAtLeast(0.45f))
                                .height(57.dp)
                                .padding(extraInset),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable {
                                        paintOrSelectT9(digit) {
                                            selectedT9Digit = digit
                                            selectedT9StyleId = digit
                                            selectedFn = KeyFunctionTarget.T9_GRID.name
                                        }
                                    },
                                shape = RoundedCornerShape(radius),
                                color = customSkin?.first ?: defBg,
                                border = if (gridSel) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                            ) {
                                Box(Modifier.fillMaxSize()) {
                                    if (keyImg != null) {
                                        androidx.compose.foundation.Image(
                                            bitmap = keyImg,
                                            contentDescription = null,
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                            alpha = keyImgAlpha,
                                            modifier = Modifier.matchParentSize(),
                                        )
                                    }
                                    val t9SubColor = t9CustomStyle.paletteFor(isDark).keySubTextArgb?.let {
                                        val c = Color(it)
                                        c.copy(alpha = (c.alpha * inputSettings.cornerHintOpacity).coerceIn(0f, 1f))
                                    }
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(horizontal = 2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        Text(
                                            label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = customSkin?.second ?: Color.Unspecified,
                                            maxLines = 1,
                                        )
                                        if (boundAction != null) {
                                            Text(
                                                boundAction,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = t9SubColor ?: MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 右侧功能列
        Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioBoxKeyCap(
                "⌫",
                active == KeyFunctionTarget.DELETE,
                special = true,
                heightDp = 57,
                customStyle = t9CustomStyle,
                styleKeyId = "delete",
                isDark = isDark,
            ) {
                paintOrSelectT9("delete") { selectedFn = KeyFunctionTarget.DELETE.name; selectedT9StyleId = "delete" }
            }
            StudioBoxKeyCap(
                "重输",
                active == KeyFunctionTarget.T9_GRID && selectedT9StyleId == "reset",
                special = true,
                heightDp = 57,
                customStyle = t9CustomStyle,
                styleKeyId = "reset",
                isDark = isDark,
            ) {
                paintOrSelectT9("reset") { selectedFn = KeyFunctionTarget.T9_GRID.name; selectedT9StyleId = "reset" }
            }
            val rightBottomId = if (inputSettings.t9MergeZeroIntoEnter) "enter" else "0"
            StudioBoxKeyCap(
                if (inputSettings.t9MergeZeroIntoEnter) "↵" else "0",
                selectedT9StyleId == rightBottomId,
                special = true,
                heightDp = 57,
                customStyle = t9CustomStyle,
                styleKeyId = rightBottomId,
                isDark = isDark,
            ) {
                paintOrSelectT9(rightBottomId) {
                    selectedT9StyleId = rightBottomId
                    selectedFn = if (inputSettings.t9MergeZeroIntoEnter) KeyFunctionTarget.ENTER.name else KeyFunctionTarget.T9_GRID.name
                }
            }
        }
    }

    // 底排
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        StudioKeyCap("!@#", 1.1f * t9CustomStyle.widthScaleFor("symbol"), active == KeyFunctionTarget.SYMBOL, special = true, customStyle = t9CustomStyle, styleKeyId = "symbol", isDark = isDark) {
            paintOrSelectT9("symbol") { selectedFn = KeyFunctionTarget.SYMBOL.name; selectedT9StyleId = "symbol" }
        }
        StudioKeyCap("123", 1.1f * t9CustomStyle.widthScaleFor("number"), active == KeyFunctionTarget.NUMBER, special = true, customStyle = t9CustomStyle, styleKeyId = "number", isDark = isDark) {
            paintOrSelectT9("number") { selectedFn = KeyFunctionTarget.NUMBER.name; selectedT9StyleId = "number" }
        }
        StudioKeyCap(
            t9CustomStyle.customSpaceLabel?.takeIf { it.isNotBlank() } ?: "空格",
            2.4f * t9CustomStyle.widthScaleFor("space"),
            active == KeyFunctionTarget.SPACE,
            special = false,
            customStyle = t9CustomStyle,
            styleKeyId = "space",
            isDark = isDark,
        ) {
            paintOrSelectT9("space") { selectedFn = KeyFunctionTarget.SPACE.name; selectedT9StyleId = "space" }
        }
        StudioKeyCap("🌐", 1.0f * t9CustomStyle.widthScaleFor("language"), active == KeyFunctionTarget.LANGUAGE, special = true, customStyle = t9CustomStyle, styleKeyId = "language", isDark = isDark) {
            paintOrSelectT9("language") { selectedFn = KeyFunctionTarget.LANGUAGE.name; selectedT9StyleId = "language" }
        }
        StudioKeyCap("↵", 1.1f * t9CustomStyle.widthScaleFor("enter"), active == KeyFunctionTarget.ENTER && selectedT9StyleId == "enter", special = true, customStyle = t9CustomStyle, styleKeyId = "enter", isDark = isDark) {
            paintOrSelectT9("enter") { selectedFn = KeyFunctionTarget.ENTER.name; selectedT9StyleId = "enter" }
        }
    }

    val activeStyleId: String? = selectedT9StyleId ?: when (active) {
        KeyFunctionTarget.SIDE_T9 -> "side_t9"
        KeyFunctionTarget.T9_GRID -> selectedT9Digit
        KeyFunctionTarget.DELETE -> "delete"
        KeyFunctionTarget.SPACE -> "space"
        KeyFunctionTarget.ENTER -> "enter"
        KeyFunctionTarget.SYMBOL -> "symbol"
        KeyFunctionTarget.NUMBER -> "number"
        KeyFunctionTarget.LANGUAGE -> "language"
        else -> null
    }
    val isT9SideRail = active == KeyFunctionTarget.SIDE_T9
    val activeStyleLabel = when (activeStyleId) {
        "side_t9" -> "九键左侧符号栏"
        "reset" -> "重输键"
        "0" -> "0 / 下一项键"
        in LetterSwipeBindings.t9Digits -> "数字键「$activeStyleId」"
        else -> active.title
    }

    StudioPanelCard(title = activeStyleLabel, scope = if (isT9SideRail) "左侧符号栏内容与皮肤" else "9 键形态与单键外观") {
        if (activeStyleId != null) {
            ScrollableRowWithHint {
                SettingsChoiceChip(
                    selected = t9SubTab == 0 || (isT9SideRail && t9SubTab == 1),
                    onClick = { t9SubTab = 0 },
                    label = { Text("按键功能") },
                )
                if (!isT9SideRail) {
                    SettingsChoiceChip(selected = t9SubTab == 1, onClick = { t9SubTab = 1 }, label = { Text("尺寸与圆角") })
                }
                SettingsChoiceChip(
                    selected = t9SubTab == 2,
                    onClick = { t9SubTab = 2 },
                    label = { Text(if (isT9SideRail) "侧栏皮肤" else "单键皮肤") },
                )
            }
        }
        if (activeStyleId != null && !isT9SideRail && t9SubTab == 1) {
            PerKeyGeometryPanel(context, activeStyleId, activeStyleLabel, t9CustomStyle)
        } else if (activeStyleId != null && t9SubTab == 2) {
            PerKeySkinPanel(context, activeStyleId, activeStyleLabel, t9CustomStyle, isDark, skinBrush) { skinBrush = it }
        } else when (active) {
            KeyFunctionTarget.SIDE_T9 -> SideSymbolEditor(SideSymbolTarget.T9)
            KeyFunctionTarget.T9_GRID -> {
                val swipeDirName = LetterSwipeBindings.directions.getValue(
                    LetterSwipeBindings.lowerDirection(inputSettings.reverseSymbolSwipe)
                )
                val gestureTaken = inputSettings.t9FlickLetters || inputSettings.t9GlideTyping
                val slot = "$selectedT9Digit.lower"
                val currentAction = t9Swipes[slot].orEmpty()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("数字键「$selectedT9Digit」${swipeDirName}动作", style = MaterialTheme.typography.labelLarge)
                    if (t9Swipes.isNotEmpty()) {
                        TextButton(onClick = {
                            t9Swipes = emptyMap()
                            LetterSwipeBindings.saveT9(context, emptyMap())
                        }) { Text("清空全部") }
                    }
                }
                Text(
                    text = if (gestureTaken) {
                        "提示：当前已开启「九键拂动选字母」或「九键滑行」，${swipeDirName}手势可能被字母拂动或滑行优先占用。"
                    } else {
                        "在九键 1-9 上${swipeDirName}可触发选中的编辑功能；反方向滑动照常直接输入数字。点上方九键数字格可快速切换。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    (mapOf("" to "不设") + LetterSwipeBindings.actions).forEach { (id, title) ->
                        SettingsChoiceChip(
                            selected = currentAction == id,
                            onClick = {
                                val next = if (id.isEmpty()) t9Swipes - slot else t9Swipes + (slot to id)
                                t9Swipes = next
                                LetterSwipeBindings.saveT9(context, next)
                            },
                            label = { Text(title) },
                        )
                    }
                }
                val summary = LetterSwipeBindings.t9Digits.mapNotNull { d ->
                    t9Swipes["$d.lower"]?.let { LetterSwipeBindings.actions[it] }?.let { "$d $it" }
                }
                if (summary.isNotEmpty()) {
                    Text(
                        text = "当前已绑定（${swipeDirName}）：${summary.joinToString(" / ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                KeyCtrlActionPicker(
                    keyId = "t9_$selectedT9Digit",
                    keyTitle = "九键数字「$selectedT9Digit」",
                    inputSettings = inputSettings,
                    context = context,
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                StudioSliderRow(
                    title = "「下一项」拖选候选距离",
                    valueLabel = "${inputSettings.candidateDragPercent.roundToInt()}%",
                    value = inputSettings.candidateDragPercent.coerceIn(20f, 80f),
                    valueRange = 20f..80f,
                    steps = 5,
                    searchAliases = listOf("拖到候选选词的距离"),
                ) { inputSettings.copy(candidateDragPercent = (it / 10f).roundToInt() * 10f).save(context) }
                StudioSliderRow(
                    title = "滑动触发距离",
                    valueLabel = "${inputSettings.fourteenLetterSwipeDp.roundToInt()} dp",
                    value = inputSettings.fourteenLetterSwipeDp.coerceIn(12f, 72f),
                    valueRange = 12f..72f,
                    steps = 29,
                ) { inputSettings.copy(fourteenLetterSwipeDp = (it / 2f).roundToInt() * 2f).save(context) }
                StudioSliderRow(
                    title = "长按符号触发时长",
                    valueLabel = "${"%.2f".format(inputSettings.symbolLongPressSeconds)} 秒",
                    value = inputSettings.symbolLongPressSeconds.coerceIn(0.1f, 1f),
                    valueRange = 0.1f..1f,
                    steps = 17,
                ) { inputSettings.copy(symbolLongPressSeconds = (it * 20f).roundToInt() / 20f).save(context) }
            }
            KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings, t9CustomStyle)
            KeyFunctionTarget.SPACE -> SpaceKeyPanel(context, inputSettings, t9CustomStyle, isDark)
            KeyFunctionTarget.ENTER -> EnterKeyPanel(context, tick)
            KeyFunctionTarget.SYMBOL -> SymbolKeyPanel(context, inputSettings, "symbol", t9CustomStyle)
            KeyFunctionTarget.NUMBER -> SymbolKeyPanel(context, inputSettings, "number", t9CustomStyle)
            KeyFunctionTarget.LANGUAGE -> LanguageKeyPanel(context, inputSettings, t9CustomStyle)
            else -> Unit
        }
    }
}

/* ========================================================================== */
/* Tab 4: 14键（14 合并键 + 完整功能键 + 单键尺寸与皮肤）                       */
/* ========================================================================== */

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FourteenStudioTab(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
) {
    val scope = rememberCoroutineScope()
    val customStyle = rememberKeyCustomStyleConfig().withGeometryScope(KeyCustomStyleConfig.SCOPE_FOURTEEN)
    var values by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var swipes by remember(tick) { mutableStateOf(LetterSwipeBindings.load(context, english = false)) }
    var bottomPunctOverrides by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var selectedKey by rememberSaveable { mutableStateOf<String?>("qw") }
    var selectedFn by rememberSaveable { mutableStateOf<String?>(null) }
    var keySubTab by rememberSaveable { mutableIntStateOf(0) }
    var statusMsg by remember { mutableStateOf("") }
    val reverseSwipe = inputSettings.reverseSymbolSwipe

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            val defaults = buildMap {
                FourteenKeySymbols.up.forEach { (k, v) -> put("up.$k", v) }
                FourteenKeySymbols.down.forEach { (k, v) -> put("down.$k", v) }
            }
            defaults + FourteenKeySymbols.load(context)
        }
        values = loaded
        bottomPunctOverrides = withContext(Dispatchers.IO) {
            QwertySwipeSymbols.loadBottomPunctuation(context, english = false)
        }
    }

    ScrollableRowWithHint {
        SettingsChoiceChip(
            selected = inputSettings.numberRow,
            onClick = { SettingsPreferences.setNumberRowEnabled(context, !inputSettings.numberRow) },
            label = { Text("数字行") },
        )
        SettingsChoiceChip(
            selected = inputSettings.evenMergedKeys,
            onClick = { SettingsPreferences.setEvenMergedKeysEnabled(context, !inputSettings.evenMergedKeys) },
            label = { Text("合键均匀排布") },
            modifier = Modifier.settingsSearchAnchor("合并键均匀排布", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = inputSettings.fourteenLetterSwipe,
            onClick = { inputSettings.copy(fourteenLetterSwipe = !inputSettings.fourteenLetterSwipe).save(context) },
            label = { Text("双字母左右滑") },
            modifier = Modifier.settingsSearchAnchor("左右滑动选字母", bleed = 4.dp, bleedVertical = 4.dp),
        )
    }

    Text(
        "点任意合并键或功能键即可修改角标符号、上下滑功能动作、隐藏按键、尺寸圆角与单键皮肤。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    val activeFn = KeyFunctionTarget.entries.firstOrNull { it.name == selectedFn }
    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun paintOrSelect14(targetStyleId: String, onSelect: () -> Unit) {
        val brush = skinBrush
        if (brush != null) {
            KeyCustomStyleStore.save(
                context,
                customStyle.applySkinToKeys(listOf(targetStyleId), brush.isDark, brush.skin),
            )
            skinBrush = brush.copy(paintedCount = brush.paintedCount + 1)
        } else {
            onSelect()
        }
    }

    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    var selectedNumRowId14 by rememberSaveable { mutableStateOf("numrow_1") }
    var selectedNumRowLabel14 by rememberSaveable { mutableStateOf("1") }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (inputSettings.numberRow) {
            StudioNumberRowPreview(
                keys = inputSettings.numberRowKeys(),
                selectedId = if (activeFn == KeyFunctionTarget.NUMBER_ROW) selectedNumRowId14 else null,
                customStyle = customStyle,
                isDark = isDark,
                onKeyClick = { styleId, label ->
                    paintOrSelect14(styleId) {
                        selectedKey = null
                        selectedFn = KeyFunctionTarget.NUMBER_ROW.name
                        selectedNumRowId14 = styleId
                        selectedNumRowLabel14 = label
                        statusMsg = ""
                    }
                },
            )
        }

        FourteenKeySymbols.rows.forEachIndexed { rowIdx, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (rowIdx == 2) {
                    StudioKeyCap(
                        label = "⇧",
                        weight = 1.3f * customStyle.widthScaleFor("shift"),
                        selected = activeFn == KeyFunctionTarget.SHIFT,
                        special = true,
                        heightDp = 56,
                        customStyle = customStyle,
                        styleKeyId = "shift",
                        isDark = isDark,
                    ) { paintOrSelect14("shift") { selectedKey = null; selectedFn = KeyFunctionTarget.SHIFT.name; statusMsg = "" } }
                }
                row.forEach { key ->
                    val isSel = activeFn == null && selectedKey == key
                    val defaultBg = if (isSel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
                    val defaultText = MaterialTheme.colorScheme.onSurface
                    val customSkin = customStyle.resolveSkinColors(key, isDark, defaultBg, defaultText)
                    val mergedLetterColors = customStyle.resolveMergedLetterColors(key, isDark)
                    val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(key, isDark))
                    val keyImgAlpha = customStyle.resolveKeyImageAlpha(key, isDark)
                    val radius = customStyle.resolveCornerRadius(key, 8.dp)
                    val extraInset = (customStyle.geometryFor(key)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
                    val baseSpan = if (inputSettings.evenMergedKeys) 1f else key.length.toFloat()
                    Box(
                        modifier = Modifier
                            .weight((baseSpan * customStyle.widthScaleFor(key)).coerceAtLeast(0.45f))
                            .height(56.dp)
                            .padding(extraInset),
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .clickable { paintOrSelect14(key) { selectedFn = null; selectedKey = key; statusMsg = "" } },
                            shape = RoundedCornerShape(radius),
                            color = customSkin?.first ?: defaultBg,
                            border = if (isSel) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                        ) {
                            Box(Modifier.fillMaxWidth().height(56.dp)) {
                                if (keyImg != null) {
                                    androidx.compose.foundation.Image(
                                        bitmap = keyImg,
                                        contentDescription = null,
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                        alpha = keyImgAlpha,
                                        modifier = Modifier.matchParentSize(),
                                    )
                                }
                                val (boundUp, boundDown) = LetterSwipeBindings.cornerLabels(swipes, key, reverseSwipe)
                                val studioSubColor14 = customStyle.paletteFor(isDark).keySubTextArgb?.let {
                                    val c = Color(it)
                                    c.copy(alpha = (c.alpha * inputSettings.cornerHintOpacity).coerceIn(0f, 1f))
                                }
                                val cornerColor14 = studioSubColor14
                                    ?: customSkin?.second?.copy(alpha = 0.72f)
                                    ?: MaterialTheme.colorScheme.onSurfaceVariant
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(vertical = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.SpaceEvenly,
                                ) {
                                    Text(
                                        boundUp ?: values["up.$key"].orEmpty(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (boundUp != null) (studioSubColor14 ?: MaterialTheme.colorScheme.primary) else cornerColor14,
                                        maxLines = 1,
                                    )
                                    val baseLabelColor = customSkin?.second ?: Color.Unspecified
                                    val upperKey = key.uppercase()
                                    if (upperKey.length == 2 && mergedLetterColors != null) {
                                        Text(
                                            text = androidx.compose.ui.text.buildAnnotatedString {
                                                val c0 = mergedLetterColors.first
                                                val c1 = mergedLetterColors.second
                                                if (c0 != null) pushStyle(androidx.compose.ui.text.SpanStyle(color = c0))
                                                append(upperKey[0])
                                                if (c0 != null) pop()
                                                if (c1 != null) pushStyle(androidx.compose.ui.text.SpanStyle(color = c1))
                                                append(upperKey[1])
                                                if (c1 != null) pop()
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            color = baseLabelColor,
                                            maxLines = 1,
                                        )
                                    } else {
                                        Text(
                                            upperKey,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = baseLabelColor,
                                            maxLines = 1,
                                        )
                                    }
                                    Text(
                                        boundDown ?: values["down.$key"].orEmpty(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (boundDown != null) (studioSubColor14 ?: MaterialTheme.colorScheme.primary) else cornerColor14,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
                if (rowIdx == 2) {
                    StudioKeyCap(
                        label = "⌫",
                        weight = 1.3f * customStyle.widthScaleFor("delete"),
                        selected = activeFn == KeyFunctionTarget.DELETE,
                        special = true,
                        heightDp = 56,
                        customStyle = customStyle,
                        styleKeyId = "delete",
                        isDark = isDark,
                    ) { paintOrSelect14("delete") { selectedKey = null; selectedFn = KeyFunctionTarget.DELETE.name; statusMsg = "" } }
                }
            }
        }

        // 14 键底排功能键（逗号/句号关闭时仍在预览中灰显保留，方便随时点选恢复）
        val commaOn = inputSettings.qwertyCommaKey
        val periodOn = inputSettings.qwertyPeriodKey
        val (defComma, defPeriod) = spacePunctuationKeys(true, true, fullWidth = true, english = false)
        val bottomWeights = QwertyBottomRowWeights.Standard
        val previewBottom14 = rememberPreviewBottomRowWeights(
            context = context,
            bottomWeights = bottomWeights,
            customStyle = customStyle,
            hasComma = defComma != null,
            hasPeriod = defPeriod != null,
            inputSettings = inputSettings,
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            StudioKeyCap(
                label = "!@#",
                weight = previewBottom14.symbol,
                selected = activeFn == KeyFunctionTarget.SYMBOL,
                special = true,
                customStyle = customStyle,
                styleKeyId = "symbol",
                isDark = isDark,
                hidden = customStyle.isKeyHidden("symbol"),
            ) { paintOrSelect14("symbol") { selectedKey = null; selectedFn = KeyFunctionTarget.SYMBOL.name; statusMsg = "" } }
            StudioKeyCap(
                label = "123",
                weight = previewBottom14.number,
                selected = activeFn == KeyFunctionTarget.NUMBER,
                special = true,
                customStyle = customStyle,
                styleKeyId = "number",
                isDark = isDark,
                hidden = customStyle.isKeyHidden("number"),
            ) { paintOrSelect14("number") { selectedKey = null; selectedFn = KeyFunctionTarget.NUMBER.name; statusMsg = "" } }
            if (defComma != null) {
                val tapLabel = bottomPunctOverrides["tap.${QwertySwipeSymbols.COMMA_KEY}"]?.ifEmpty { null } ?: defComma.primary
                StudioKeyCap(
                    label = tapLabel,
                    weight = previewBottom14.comma,
                    selected = activeFn == KeyFunctionTarget.COMMA,
                    special = false,
                    customStyle = customStyle,
                    styleKeyId = "comma",
                    isDark = isDark,
                    hidden = !commaOn || customStyle.isKeyHidden("comma"),
                ) { paintOrSelect14("comma") { selectedKey = null; selectedFn = KeyFunctionTarget.COMMA.name; statusMsg = "" } }
            }
            StudioKeyCap(
                label = customStyle.customSpaceLabel?.takeIf { it.isNotBlank() } ?: "空格",
                weight = previewBottom14.space,
                selected = activeFn == KeyFunctionTarget.SPACE,
                special = false,
                customStyle = customStyle,
                styleKeyId = "space",
                isDark = isDark,
            ) { paintOrSelect14("space") { selectedKey = null; selectedFn = KeyFunctionTarget.SPACE.name; statusMsg = "" } }
            if (defPeriod != null) {
                val tapLabel = bottomPunctOverrides["tap.${QwertySwipeSymbols.PERIOD_KEY}"]?.ifEmpty { null } ?: defPeriod.primary
                StudioKeyCap(
                    label = tapLabel,
                    weight = previewBottom14.period,
                    selected = activeFn == KeyFunctionTarget.PERIOD,
                    special = false,
                    customStyle = customStyle,
                    styleKeyId = "period",
                    isDark = isDark,
                    hidden = !periodOn || customStyle.isKeyHidden("period"),
                ) { paintOrSelect14("period") { selectedKey = null; selectedFn = KeyFunctionTarget.PERIOD.name; statusMsg = "" } }
            }
            if (bottomWeights.language > 0f) {
                StudioKeyCap(
                    label = "🌐",
                    weight = previewBottom14.language,
                    selected = activeFn == KeyFunctionTarget.LANGUAGE,
                    special = true,
                    customStyle = customStyle,
                    styleKeyId = "language",
                    isDark = isDark,
                    hidden = customStyle.isKeyHidden("language"),
                ) { paintOrSelect14("language") { selectedKey = null; selectedFn = KeyFunctionTarget.LANGUAGE.name; statusMsg = "" } }
            }
            StudioKeyCap(
                label = "↵",
                weight = previewBottom14.enter,
                selected = activeFn == KeyFunctionTarget.ENTER,
                special = true,
                customStyle = customStyle,
                styleKeyId = "enter",
                isDark = isDark,
            ) { paintOrSelect14("enter") { selectedKey = null; selectedFn = KeyFunctionTarget.ENTER.name; statusMsg = "" } }
        }
    }

    val activeStyleKeyId: String? = when (activeFn) {
        KeyFunctionTarget.SHIFT -> "shift"
        KeyFunctionTarget.DELETE -> "delete"
        KeyFunctionTarget.SYMBOL -> "symbol"
        KeyFunctionTarget.NUMBER -> "number"
        KeyFunctionTarget.COMMA -> "comma"
        KeyFunctionTarget.SPACE -> "space"
        KeyFunctionTarget.PERIOD -> "period"
        KeyFunctionTarget.LANGUAGE -> "language"
        KeyFunctionTarget.ENTER -> "enter"
        KeyFunctionTarget.NUMBER_ROW -> selectedNumRowId14
        else -> if (activeFn == null) selectedKey else null
    }
    val activeFnTitle14 = if (activeFn == KeyFunctionTarget.NUMBER_ROW) "数字行「$selectedNumRowLabel14」" else activeFn?.title.orEmpty()

    if (activeFn != null) {
        StudioPanelCard(
            title = activeFnTitle14,
            scope = "14 键功能键行为与单键外观",
        ) {
            if (activeStyleKeyId != null) {
                ScrollableRowWithHint {
                    SettingsChoiceChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                    SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸与圆角") })
                    SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                }
            }
            if (activeStyleKeyId != null && keySubTab == 1) {
                PerKeyGeometryPanel(context, activeStyleKeyId, activeFnTitle14, customStyle)
            } else if (activeStyleKeyId != null && keySubTab == 2) {
                PerKeySkinPanel(context, activeStyleKeyId, activeFnTitle14, customStyle, isDark, skinBrush) { skinBrush = it }
            } else when (activeFn) {
                KeyFunctionTarget.SHIFT -> ShiftKeyPanel(context, inputSettings)
                KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings, customStyle)
                KeyFunctionTarget.SYMBOL -> SymbolKeyPanel(context, inputSettings, "symbol", customStyle)
                KeyFunctionTarget.NUMBER -> SymbolKeyPanel(context, inputSettings, "number", customStyle)
                KeyFunctionTarget.LANGUAGE -> LanguageKeyPanel(context, inputSettings, customStyle)
                KeyFunctionTarget.SPACE -> SpaceKeyPanel(context, inputSettings, customStyle, isDark)
                KeyFunctionTarget.ENTER -> EnterKeyPanel(context, tick)
                KeyFunctionTarget.NUMBER_ROW -> {
                    SideSymbolEditor(SideSymbolTarget.NUMBER_ROW)
                }
                KeyFunctionTarget.ROW2_LEFT_GAP -> Row2EdgeGapPanel(context, isLeft = true, customStyle = customStyle)
                KeyFunctionTarget.ROW2_RIGHT_GAP -> Row2EdgeGapPanel(context, isLeft = false, customStyle = customStyle)
                KeyFunctionTarget.COMMA, KeyFunctionTarget.PERIOD -> {
                    val isComma = activeFn == KeyFunctionTarget.COMMA
                    val id = if (isComma) QwertySwipeSymbols.COMMA_KEY else QwertySwipeSymbols.PERIOD_KEY
                    val commaEnabled = inputSettings.qwertyCommaKey
                    val periodEnabled = inputSettings.qwertyPeriodKey
                    val (dC, dP) = spacePunctuationKeys(commaEnabled, periodEnabled, fullWidth = true, english = false)
                    val (leftSplit, rightSplit) = syllableSplitOnPunctuation(inputSettings.syllableSplitKey, dC, dP)
                    val defKey = if (isComma) dC else dP
                    val defTap = defKey?.primary.orEmpty()
                    val defUp = defKey?.alternate.orEmpty()
                    val defDown = if ((isComma && leftSplit) || (!isComma && rightSplit)) SYLLABLE_SEPARATOR else ""
                    var tapText by remember(id, bottomPunctOverrides) { mutableStateOf(bottomPunctOverrides["tap.$id"].orEmpty()) }
                    var upText by remember(id, bottomPunctOverrides) { mutableStateOf(bottomPunctOverrides["up.$id"] ?: defUp) }
                    var downText by remember(id, bottomPunctOverrides) { mutableStateOf(bottomPunctOverrides["down.$id"] ?: defDown) }

                    StudioSwitchRow(
                        if (isComma) "隐藏「，」逗号键" else "隐藏「。」句号键",
                        "隐藏后由空格键自动补宽；仍可在上方预览中点击恢复显示",
                        if (isComma) !commaEnabled else !periodEnabled,
                        searchAliases = if (isComma) listOf("空格两侧的标点", "空格左侧逗号键") else listOf("空格右侧句号键"),
                    ) { hidden ->
                        if (isComma) inputSettings.copy(qwertyCommaKey = !hidden).save(context)
                        else inputSettings.copy(qwertyPeriodKey = !hidden).save(context)
                    }
                    OutlinedTextField(
                        value = tapText,
                        onValueChange = { tapText = it },
                        label = { Text("点按字符（留空为默认「$defTap」）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = upText, onValueChange = { upText = it }, label = { Text("上方滑动") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = downText, onValueChange = { downText = it }, label = { Text("下方滑动") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            val next = bottomPunctOverrides.toMutableMap()
                            if (tapText.isBlank()) next.remove("tap.$id") else next["tap.$id"] = tapText
                            if (upText == defUp) next.remove("up.$id") else next["up.$id"] = upText
                            if (downText == defDown) next.remove("down.$id") else next["down.$id"] = downText
                            bottomPunctOverrides = next
                            scope.launch {
                                withContext(Dispatchers.IO) { QwertySwipeSymbols.saveBottomPunctuation(context, false, next) }
                                statusMsg = "底排标点已保存"
                            }
                        }) { Text("保存此键") }
                        TextButton(onClick = {
                            val next = bottomPunctOverrides - setOf("tap.$id", "up.$id", "down.$id")
                            bottomPunctOverrides = next
                            scope.launch {
                                withContext(Dispatchers.IO) { QwertySwipeSymbols.saveBottomPunctuation(context, false, next) }
                                statusMsg = "已恢复默认"
                            }
                        }) { Text("恢复默认") }
                        if (statusMsg.isNotBlank()) Text(statusMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                else -> Unit
            }
        }
    } else if (selectedKey != null) {
        val key = selectedKey!!
        var upText by remember(key, values) { mutableStateOf(values["up.$key"].orEmpty()) }
        var downText by remember(key, values) { mutableStateOf(values["down.$key"].orEmpty()) }

        StudioPanelCard(title = "14 键「${key.uppercase()}」", scope = "角标符号、上下滑动作、尺寸圆角与单键皮肤") {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸与圆角") })
                SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
            }
            when (keySubTab) {
                1 -> PerKeyGeometryPanel(context, key, "14 键「${key.uppercase()}」", customStyle)
                2 -> PerKeySkinPanel(context, key, "14 键「${key.uppercase()}」", customStyle, isDark, skinBrush) { skinBrush = it }
                else -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = upText, onValueChange = { upText = it }, label = { Text("上方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = downText, onValueChange = { downText = it }, label = { Text("下方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            val next = values + ("up.$key" to upText) + ("down.$key" to downText)
                            values = next
                            scope.launch {
                                withContext(Dispatchers.IO) { FourteenKeySymbols.save(context, next) }
                                statusMsg = "已保存"
                            }
                        }) { Text("保存此键") }
                        if (statusMsg.isNotBlank()) Text(statusMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    QwertyLetterSwipeActionSection(
                        letter = key,
                        swipes = swipes,
                        reverseSwipe = reverseSwipe,
                        allowedDirections = listOf("up", "down"),
                        onUpdateSwipe = { slot, actionId ->
                            val nextSwipes = if (actionId.isEmpty()) swipes - slot else swipes + (slot to actionId)
                            swipes = nextSwipes
                            LetterSwipeBindings.save(context, english = false, bindings = nextSwipes)
                            statusMsg = "已更新 ${key.uppercase()} 键上下滑动作"
                        },
                    )
                }
            }
        }
    }
}

/* ========================================================================== */
/* Tab 5: 自定义布局（排布/合键/键宽 + 符号编辑合二为一）                      */
/* ========================================================================== */

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomLayoutStudioTab(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
) {
    val scope = rememberCoroutineScope()
    val customStyle = rememberKeyCustomStyleConfig().withGeometryScope(KeyCustomStyleConfig.SCOPE_CUSTOM)
    var layouts by remember { mutableStateOf<List<CustomKeyboardLayout>>(emptyList()) }
    var activeId by rememberSaveable { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<CustomKeyboardLayout?>(null) }
    // 0: 排布与键宽 1: 符号与滑动动作 2: 尺寸与圆角 3: 单键皮肤
    var editTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedFn by rememberSaveable { mutableStateOf<String?>(null) }
    var fnSubTab by rememberSaveable { mutableIntStateOf(0) }
    var swapSourceKey by rememberSaveable { mutableStateOf<String?>(null) }
    var symbolValues by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var swipes by remember(tick) { mutableStateOf(LetterSwipeBindings.load(context, english = false)) }
    var bottomPunctOverrides by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    val reverseSwipe = inputSettings.reverseSymbolSwipe

    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun paintOrSelectCustom(targetStyleId: String, onSelect: () -> Unit) {
        val brush = skinBrush
        if (brush != null) {
            KeyCustomStyleStore.save(
                context,
                customStyle.applySkinToKeys(listOf(targetStyleId), brush.isDark, brush.skin),
            )
            skinBrush = brush.copy(paintedCount = brush.paintedCount + 1)
        } else {
            onSelect()
        }
    }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) { CustomKeyboardLayouts.load(context) }
        layouts = loaded
        val initial = loaded.firstOrNull()
        activeId = initial?.id
        draft = initial
        bottomPunctOverrides = withContext(Dispatchers.IO) {
            QwertySwipeSymbols.loadBottomPunctuation(context, english = false)
        }
    }

    LaunchedEffect(activeId, editTab) {
        val layout = draft ?: return@LaunchedEffect
        if (CustomLayoutSymbols.editable(layout)) {
            symbolValues = withContext(Dispatchers.IO) { CustomLayoutSymbols.load(context, layout) }
        }
    }

    ScrollableRowWithHint {
        layouts.forEach { item ->
            SettingsChoiceChip(
                selected = activeId == item.id,
                onClick = { activeId = item.id; draft = item; selectedKey = null; selectedFn = null; swapSourceKey = null; msg = "" },
                label = { Text(item.name) },
            )
        }
        OutlinedButton(
            onClick = {
                val created = CustomKeyboardLayout.fresh().copy(name = "自定义 ${layouts.size + 1}")
                draft = created
                activeId = created.id
                selectedKey = null
                selectedFn = null
                swapSourceKey = null
                editTab = 0
                msg = "已新建草稿，调好后点「保存排布并生效」"
            },
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("新建布局")
        }
    }

    val current = draft
    if (current == null) {
        StudioPanelCard(title = "暂无自定义布局", scope = "点击上方「新建布局」即可开始排布、合键、换位与调肤") {
            Text(
                "支持单键合并右侧、拆回单键、点击互换键位、按 0.1 格调整键宽、配置合键符号与上下滑动作，以及完整的单键尺寸圆角与皮肤自定义。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    ScrollableRowWithHint {
        SettingsChoiceChip(
            selected = inputSettings.numberRow,
            onClick = { SettingsPreferences.setNumberRowEnabled(context, !inputSettings.numberRow) },
            label = { Text("数字行") },
        )
        SettingsChoiceChip(
            selected = inputSettings.evenMergedKeys,
            onClick = { SettingsPreferences.setEvenMergedKeysEnabled(context, !inputSettings.evenMergedKeys) },
            label = { Text("合键均匀排布") },
            modifier = Modifier.settingsSearchAnchor("合并键均匀排布", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = inputSettings.fourteenLetterSwipe,
            onClick = { inputSettings.copy(fourteenLetterSwipe = !inputSettings.fourteenLetterSwipe).save(context) },
            label = { Text("双字母左右滑") },
            modifier = Modifier.settingsSearchAnchor("左右滑动选字母", bleed = 4.dp, bleedVertical = 4.dp),
        )
    }

    val activeFn = KeyFunctionTarget.entries.firstOrNull { it.name == selectedFn }
    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    swapSourceKey?.let { src ->
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "换位模式：点另一个字母键与「${src.uppercase()}」互换位置（不同排需同宽）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                TextButton(onClick = { swapSourceKey = null }) { Text("取消") }
            }
        }
    }

    // 按真实宽度比例绘制完整自定义布局示意图（含数字行、Shift/删除、底排功能键）
    val rowUnitsMax = current.rows.maxOfOrNull { row ->
        row.filter { it != CustomKeyboardLayout.EMPTY_SLOT }.sumOf { current.widthOf(it).toDouble() }
    }?.coerceAtLeast(1.0) ?: 10.0
    var selectedNumRowIdCustom by rememberSaveable { mutableStateOf("numrow_1") }
    var selectedNumRowLabelCustom by rememberSaveable { mutableStateOf("1") }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (inputSettings.numberRow) {
            StudioNumberRowPreview(
                keys = inputSettings.numberRowKeys(),
                selectedId = if (activeFn == KeyFunctionTarget.NUMBER_ROW) selectedNumRowIdCustom else null,
                customStyle = customStyle,
                isDark = isDark,
                onKeyClick = { styleId, label ->
                    paintOrSelectCustom(styleId) {
                        selectedKey = null
                        selectedFn = KeyFunctionTarget.NUMBER_ROW.name
                        selectedNumRowIdCustom = styleId
                        selectedNumRowLabelCustom = label
                        swapSourceKey = null
                        msg = ""
                    }
                },
            )
        }

        current.rows.forEachIndexed { rowIdx, row ->
            val visibleKeys = row.filter { it != CustomKeyboardLayout.EMPTY_SLOT }
            val units = visibleKeys.sumOf { current.widthOf(it).toDouble() }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (rowIdx == 2) {
                    StudioKeyCap(
                        label = "⇧",
                        weight = 1.35f * customStyle.widthScaleFor("shift"),
                        selected = activeFn == KeyFunctionTarget.SHIFT,
                        special = true,
                        heightDp = 54,
                        customStyle = customStyle,
                        styleKeyId = "shift",
                        isDark = isDark,
                    ) { paintOrSelectCustom("shift") { selectedKey = null; selectedFn = KeyFunctionTarget.SHIFT.name; swapSourceKey = null; msg = "" } }
                } else if (units < rowUnitsMax - 1e-3) {
                    Spacer(Modifier.weight(((rowUnitsMax - units) / 2.0).toFloat()))
                }
                visibleKeys.forEach { key ->
                    val baseW = if (editTab == 1) letterKeySpan(key, true, inputSettings.evenMergedKeys)
                        else current.widthOf(key)
                    val isSel = activeFn == null && selectedKey == key
                    val isSwapSrc = swapSourceKey == key
                    val defaultBg = if (isSel || isSwapSrc) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
                    val defaultText = MaterialTheme.colorScheme.onSurface
                    val customSkin = customStyle.resolveSkinColors(key, isDark, defaultBg, defaultText)
                    val mergedLetterColors = customStyle.resolveMergedLetterColors(key, isDark)
                    val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(key, isDark))
                    val keyImgAlpha = customStyle.resolveKeyImageAlpha(key, isDark)
                    val radius = customStyle.resolveCornerRadius(key, 8.dp)
                    val extraInset = (customStyle.geometryFor(key)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
                    val (boundUp, boundDown) = LetterSwipeBindings.cornerLabels(swipes, key, reverseSwipe)
                    Box(
                        modifier = Modifier
                            .weight((baseW * customStyle.widthScaleFor(key)).coerceAtLeast(0.45f))
                            .height(54.dp)
                            .padding(extraInset),
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(enabled = !busy) {
                                    val src = swapSourceKey
                                    if (src != null) {
                                        if (src == key) {
                                            swapSourceKey = null
                                        } else {
                                            val swapped = current.swap(src, key)
                                            if (swapped == current) {
                                                msg = "跨行互换需要两个键字母数一致"
                                            } else {
                                                draft = swapped
                                                selectedKey = key
                                                msg = "已互换「${src.uppercase()}」与「${key.uppercase()}」（记得点保存排布）"
                                            }
                                            swapSourceKey = null
                                        }
                                    } else {
                                        paintOrSelectCustom(key) {
                                            selectedFn = null
                                            selectedKey = key
                                            msg = ""
                                        }
                                    }
                                },
                            shape = RoundedCornerShape(radius),
                            color = customSkin?.first ?: defaultBg,
                            border = when {
                                isSwapSrc -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                                isSel -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                else -> null
                            },
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                if (keyImg != null) {
                                    androidx.compose.foundation.Image(
                                        bitmap = keyImg,
                                        contentDescription = null,
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                        alpha = keyImgAlpha,
                                        modifier = Modifier.matchParentSize(),
                                    )
                                }
                                val studioSubColorCustom = customStyle.paletteFor(isDark).keySubTextArgb?.let {
                                    val c = Color(it)
                                    c.copy(alpha = (c.alpha * inputSettings.cornerHintOpacity).coerceIn(0f, 1f))
                                }
                                val cornerColorCustom = studioSubColorCustom
                                    ?: customSkin?.second?.copy(alpha = 0.72f)
                                    ?: MaterialTheme.colorScheme.onSurfaceVariant
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(vertical = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.SpaceEvenly,
                                ) {
                                    if (editTab == 1 || boundUp != null) {
                                        Text(
                                            boundUp ?: symbolValues["up.$key"].orEmpty(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (boundUp != null) (studioSubColorCustom ?: MaterialTheme.colorScheme.primary) else cornerColorCustom,
                                            maxLines = 1,
                                        )
                                    }
                                    val upperKey = key.uppercase()
                                    val baseLabelColor = customSkin?.second ?: Color.Unspecified
                                    if (upperKey.length == 2 && mergedLetterColors != null) {
                                        Text(
                                            text = androidx.compose.ui.text.buildAnnotatedString {
                                                val c0 = mergedLetterColors.first
                                                val c1 = mergedLetterColors.second
                                                if (c0 != null) pushStyle(androidx.compose.ui.text.SpanStyle(color = c0))
                                                append(upperKey[0])
                                                if (c0 != null) pop()
                                                if (c1 != null) pushStyle(androidx.compose.ui.text.SpanStyle(color = c1))
                                                append(upperKey[1])
                                                if (c1 != null) pop()
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            color = baseLabelColor,
                                            maxLines = 1,
                                        )
                                    } else {
                                        Text(upperKey, style = MaterialTheme.typography.titleSmall, color = baseLabelColor, maxLines = 1)
                                    }
                                    if (editTab == 1 || boundDown != null) {
                                        Text(
                                            boundDown ?: symbolValues["down.$key"].orEmpty(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (boundDown != null) (studioSubColorCustom ?: MaterialTheme.colorScheme.primary) else cornerColorCustom,
                                            maxLines = 1,
                                        )
                                    } else {
                                        Text(
                                            "${"%.1f".format(current.widthOf(key))}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = customSkin?.second?.copy(alpha = 0.72f) ?: MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (rowIdx == 2) {
                    StudioKeyCap(
                        label = "⌫",
                        weight = 1.35f * customStyle.widthScaleFor("delete"),
                        selected = activeFn == KeyFunctionTarget.DELETE,
                        special = true,
                        heightDp = 54,
                        customStyle = customStyle,
                        styleKeyId = "delete",
                        isDark = isDark,
                    ) { paintOrSelectCustom("delete") { selectedKey = null; selectedFn = KeyFunctionTarget.DELETE.name; swapSourceKey = null; msg = "" } }
                } else if (units < rowUnitsMax - 1e-3) {
                    Spacer(Modifier.weight(((rowUnitsMax - units) / 2.0).toFloat()))
                }
            }
        }

        // 底排功能键（逗号/句号关闭时仍在预览中灰显保留，方便随时点选恢复）
        val commaOn = inputSettings.qwertyCommaKey
        val periodOn = inputSettings.qwertyPeriodKey
        val (defComma, defPeriod) = spacePunctuationKeys(true, true, fullWidth = true, english = false)
        val bottomWeights = QwertyBottomRowWeights.Standard
        val previewBottomCustom = rememberPreviewBottomRowWeights(
            context = context,
            bottomWeights = bottomWeights,
            customStyle = customStyle,
            hasComma = defComma != null,
            hasPeriod = defPeriod != null,
            inputSettings = inputSettings,
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            StudioKeyCap(
                label = "!@#",
                weight = previewBottomCustom.symbol,
                selected = activeFn == KeyFunctionTarget.SYMBOL,
                special = true,
                customStyle = customStyle,
                styleKeyId = "symbol",
                isDark = isDark,
                hidden = customStyle.isKeyHidden("symbol"),
            ) { paintOrSelectCustom("symbol") { selectedKey = null; selectedFn = KeyFunctionTarget.SYMBOL.name; swapSourceKey = null; msg = "" } }
            StudioKeyCap(
                label = "123",
                weight = previewBottomCustom.number,
                selected = activeFn == KeyFunctionTarget.NUMBER,
                special = true,
                customStyle = customStyle,
                styleKeyId = "number",
                isDark = isDark,
                hidden = customStyle.isKeyHidden("number"),
            ) { paintOrSelectCustom("number") { selectedKey = null; selectedFn = KeyFunctionTarget.NUMBER.name; swapSourceKey = null; msg = "" } }
            if (defComma != null) {
                val tapLabel = bottomPunctOverrides["tap.${QwertySwipeSymbols.COMMA_KEY}"]?.ifEmpty { null } ?: defComma.primary
                StudioKeyCap(
                    label = tapLabel,
                    weight = previewBottomCustom.comma,
                    selected = activeFn == KeyFunctionTarget.COMMA,
                    special = false,
                    customStyle = customStyle,
                    styleKeyId = "comma",
                    isDark = isDark,
                    hidden = !commaOn || customStyle.isKeyHidden("comma"),
                ) { paintOrSelectCustom("comma") { selectedKey = null; selectedFn = KeyFunctionTarget.COMMA.name; swapSourceKey = null; msg = "" } }
            }
            StudioKeyCap(
                label = customStyle.customSpaceLabel?.takeIf { it.isNotBlank() } ?: "空格",
                weight = previewBottomCustom.space,
                selected = activeFn == KeyFunctionTarget.SPACE,
                special = false,
                customStyle = customStyle,
                styleKeyId = "space",
                isDark = isDark,
            ) { paintOrSelectCustom("space") { selectedKey = null; selectedFn = KeyFunctionTarget.SPACE.name; swapSourceKey = null; msg = "" } }
            if (defPeriod != null) {
                val tapLabel = bottomPunctOverrides["tap.${QwertySwipeSymbols.PERIOD_KEY}"]?.ifEmpty { null } ?: defPeriod.primary
                StudioKeyCap(
                    label = tapLabel,
                    weight = previewBottomCustom.period,
                    selected = activeFn == KeyFunctionTarget.PERIOD,
                    special = false,
                    customStyle = customStyle,
                    styleKeyId = "period",
                    isDark = isDark,
                    hidden = !periodOn || customStyle.isKeyHidden("period"),
                ) { paintOrSelectCustom("period") { selectedKey = null; selectedFn = KeyFunctionTarget.PERIOD.name; swapSourceKey = null; msg = "" } }
            }
            if (bottomWeights.language > 0f) {
                StudioKeyCap(
                    label = "🌐",
                    weight = previewBottomCustom.language,
                    selected = activeFn == KeyFunctionTarget.LANGUAGE,
                    special = true,
                    customStyle = customStyle,
                    styleKeyId = "language",
                    isDark = isDark,
                    hidden = customStyle.isKeyHidden("language"),
                ) { paintOrSelectCustom("language") { selectedKey = null; selectedFn = KeyFunctionTarget.LANGUAGE.name; swapSourceKey = null; msg = "" } }
            }
            StudioKeyCap(
                label = "↵",
                weight = previewBottomCustom.enter,
                selected = activeFn == KeyFunctionTarget.ENTER,
                special = true,
                customStyle = customStyle,
                styleKeyId = "enter",
                isDark = isDark,
            ) { paintOrSelectCustom("enter") { selectedKey = null; selectedFn = KeyFunctionTarget.ENTER.name; swapSourceKey = null; msg = "" } }
        }
    }

    val activeFnStyleId: String? = when (activeFn) {
        KeyFunctionTarget.SHIFT -> "shift"
        KeyFunctionTarget.DELETE -> "delete"
        KeyFunctionTarget.SYMBOL -> "symbol"
        KeyFunctionTarget.NUMBER -> "number"
        KeyFunctionTarget.COMMA -> "comma"
        KeyFunctionTarget.SPACE -> "space"
        KeyFunctionTarget.PERIOD -> "period"
        KeyFunctionTarget.LANGUAGE -> "language"
        KeyFunctionTarget.ENTER -> "enter"
        KeyFunctionTarget.NUMBER_ROW -> selectedNumRowIdCustom
        else -> null
    }
    val activeFnTitleCustom = if (activeFn == KeyFunctionTarget.NUMBER_ROW) "数字行「$selectedNumRowLabelCustom」" else activeFn?.title.orEmpty()

    if (activeFn != null) {
        StudioPanelCard(title = activeFnTitleCustom, scope = "自定义布局功能键行为、隐藏与单键外观") {
            if (activeFnStyleId != null) {
                ScrollableRowWithHint {
                    SettingsChoiceChip(selected = fnSubTab == 0, onClick = { fnSubTab = 0 }, label = { Text("按键功能") })
                    SettingsChoiceChip(selected = fnSubTab == 1, onClick = { fnSubTab = 1 }, label = { Text("尺寸与圆角") })
                    SettingsChoiceChip(selected = fnSubTab == 2, onClick = { fnSubTab = 2 }, label = { Text("单键皮肤") })
                }
            }
            if (activeFnStyleId != null && fnSubTab == 1) {
                PerKeyGeometryPanel(context, activeFnStyleId, activeFnTitleCustom, customStyle)
            } else if (activeFnStyleId != null && fnSubTab == 2) {
                PerKeySkinPanel(context, activeFnStyleId, activeFnTitleCustom, customStyle, isDark, skinBrush) { skinBrush = it }
            } else when (activeFn) {
                KeyFunctionTarget.SHIFT -> ShiftKeyPanel(context, inputSettings)
                KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings, customStyle)
                KeyFunctionTarget.SYMBOL -> SymbolKeyPanel(context, inputSettings, "symbol", customStyle)
                KeyFunctionTarget.NUMBER -> SymbolKeyPanel(context, inputSettings, "number", customStyle)
                KeyFunctionTarget.LANGUAGE -> LanguageKeyPanel(context, inputSettings, customStyle)
                KeyFunctionTarget.SPACE -> SpaceKeyPanel(context, inputSettings, customStyle, isDark)
                KeyFunctionTarget.ENTER -> EnterKeyPanel(context, tick)
                KeyFunctionTarget.NUMBER_ROW -> {
                    SideSymbolEditor(SideSymbolTarget.NUMBER_ROW)
                }
                KeyFunctionTarget.ROW2_LEFT_GAP -> Row2EdgeGapPanel(context, isLeft = true, customStyle = customStyle)
                KeyFunctionTarget.ROW2_RIGHT_GAP -> Row2EdgeGapPanel(context, isLeft = false, customStyle = customStyle)
                KeyFunctionTarget.COMMA, KeyFunctionTarget.PERIOD -> {
                    val isComma = activeFn == KeyFunctionTarget.COMMA
                    val id = if (isComma) QwertySwipeSymbols.COMMA_KEY else QwertySwipeSymbols.PERIOD_KEY
                    val keyId = if (isComma) "comma" else "period"
                    HideKeySwitchRow(context, keyId, if (isComma) "底排逗号" else "底排句号", customStyle)
                    val commaEnabled = inputSettings.qwertyCommaKey
                    val periodEnabled = inputSettings.qwertyPeriodKey
                    val (dC, dP) = spacePunctuationKeys(commaEnabled, periodEnabled, fullWidth = true, english = false)
                    val (leftSplit, rightSplit) = syllableSplitOnPunctuation(inputSettings.syllableSplitKey, dC, dP)
                    val defKey = if (isComma) dC else dP
                    val defTap = defKey?.primary.orEmpty()
                    val defUp = defKey?.alternate.orEmpty()
                    val defDown = if ((isComma && leftSplit) || (!isComma && rightSplit)) SYLLABLE_SEPARATOR else ""
                    var tapText by remember(id, bottomPunctOverrides) { mutableStateOf(bottomPunctOverrides["tap.$id"].orEmpty()) }
                    var upText by remember(id, bottomPunctOverrides) { mutableStateOf(bottomPunctOverrides["up.$id"] ?: defUp) }
                    var downText by remember(id, bottomPunctOverrides) { mutableStateOf(bottomPunctOverrides["down.$id"] ?: defDown) }
                    OutlinedTextField(
                        value = tapText,
                        onValueChange = { tapText = it },
                        label = { Text("点按字符（留空为默认「$defTap」）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = upText, onValueChange = { upText = it }, label = { Text("上方滑动") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = downText, onValueChange = { downText = it }, label = { Text("下方滑动") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            val next = bottomPunctOverrides.toMutableMap()
                            if (tapText.isBlank()) next.remove("tap.$id") else next["tap.$id"] = tapText
                            if (upText == defUp) next.remove("up.$id") else next["up.$id"] = upText
                            if (downText == defDown) next.remove("down.$id") else next["down.$id"] = downText
                            bottomPunctOverrides = next
                            scope.launch {
                                withContext(Dispatchers.IO) { QwertySwipeSymbols.saveBottomPunctuation(context, false, next) }
                                msg = "底排标点已保存"
                            }
                        }) { Text("保存此键") }
                        if (msg.isNotBlank()) Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                else -> Unit
            }
        }
    } else {
        val sel = selectedKey?.takeIf { k -> current.rows.any { k in it } }
        StudioPanelCard(
            title = if (sel != null) "自定义布局「${current.name}」- 按键「${sel.uppercase()}」" else "自定义布局「${current.name}」",
            scope = "排布键宽、符号滑动动作、单键尺寸圆角与单键皮肤",
        ) {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = editTab == 0, onClick = { editTab = 0 }, label = { Text("排布与键宽") })
                SettingsChoiceChip(selected = editTab == 1, onClick = { editTab = 1 }, label = { Text("符号与滑动动作") })
                SettingsChoiceChip(selected = editTab == 2, onClick = { editTab = 2 }, label = { Text("尺寸与圆角") })
                SettingsChoiceChip(selected = editTab == 3, onClick = { editTab = 3 }, label = { Text("单键皮肤") })
            }
            when (editTab) {
                0 -> {
                    if (sel != null) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                enabled = !busy,
                                onClick = { swapSourceKey = if (swapSourceKey == sel) null else sel },
                            ) { Text(if (swapSourceKey == sel) "取消换位" else "交换位置") }
                            OutlinedButton(
                                enabled = !busy && current.merge(sel) != current,
                                onClick = { draft = current.merge(sel); selectedKey = null; swapSourceKey = null },
                            ) { Text("合并右侧") }
                            OutlinedButton(
                                enabled = !busy && sel.length == 2,
                                onClick = { draft = current.split(sel); selectedKey = null; swapSourceKey = null },
                            ) { Text("拆回单键") }
                            TextButton(
                                enabled = !busy && current.widthOf(sel) != sel.length.toFloat(),
                                onClick = { draft = current.withWidth(sel, sel.length.toFloat()) },
                            ) { Text("恢复默认宽") }
                        }
                        StudioSliderRow(
                            title = "「${sel.uppercase()}」键宽",
                            valueLabel = "${"%.1f".format(current.widthOf(sel))} 格",
                            value = current.widthOf(sel).coerceIn(CustomKeyboardLayout.MIN_WIDTH, CustomKeyboardLayout.MAX_WIDTH),
                            valueRange = CustomKeyboardLayout.MIN_WIDTH..CustomKeyboardLayout.MAX_WIDTH,
                            steps = 24,
                        ) { draft = current.withWidth(sel, it) }
                    } else {
                        Text(
                            "先点上方示意图中的任意一个字母键，即可交换位置、合并右侧、拆分或按 0.1 格调宽；点功能键可编辑功能、隐藏或改皮肤。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StudioSwitchRow("独立分号键", "在中排末尾增加独立分号键", current.hasSemicolon()) {
                        draft = current.setSemicolonEnabled(it); selectedKey = null; swapSourceKey = null
                    }
                    StudioSwitchRow("强调元音 A E I O U", "元音键使用主题强调色", current.redVowels) {
                        draft = current.copy(redVowels = it)
                    }
                    StudioSwitchRow("强调改位字母", "移位后的字母高亮显示", current.redMoved) {
                        draft = current.copy(redMoved = it)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            enabled = !busy && current.valid(),
                            onClick = {
                                busy = true
                                msg = "正在保存布局..."
                                scope.launch {
                                    runCatching {
                                        withContext(Dispatchers.IO) {
                                            CustomKeyboardLayouts.save(context, current)
                                            CustomKeyboardLayouts.load(context)
                                        }
                                    }.onSuccess { reloaded ->
                                        layouts = reloaded
                                        draft = reloaded.firstOrNull { it.id == current.id } ?: current
                                        msg = "已保存并生效"
                                    }.onFailure { msg = "保存失败：${it.message}" }
                                    busy = false
                                }
                            },
                        ) { Text(if (busy) "保存中..." else "保存排布并生效") }
                        if (msg.isNotBlank()) Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                1 -> {
                    if (sel != null) {
                        if (CustomLayoutSymbols.editable(current)) {
                            var upText by remember(sel, symbolValues) { mutableStateOf(symbolValues["up.$sel"].orEmpty()) }
                            var downText by remember(sel, symbolValues) { mutableStateOf(symbolValues["down.$sel"].orEmpty()) }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = upText, onValueChange = { upText = it }, label = { Text("上方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = downText, onValueChange = { downText = it }, label = { Text("下方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Button(onClick = {
                                    val next = symbolValues + ("up.$sel" to upText) + ("down.$sel" to downText)
                                    symbolValues = next
                                    scope.launch {
                                        withContext(Dispatchers.IO) { CustomLayoutSymbols.save(context, current, next) }
                                        msg = "已保存 ${sel.uppercase()} 符号"
                                    }
                                }) { Text("保存符号") }
                                if (msg.isNotBlank()) Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                        if (sel.all { it in 'a'..'z' }) {
                            val dirs = if (sel.length == 2 || current.mergedGroups.isNotEmpty()) {
                                listOf("up", "down")
                            } else {
                                listOf("up", "down", "left", "right")
                            }
                            QwertyLetterSwipeActionSection(
                                letter = sel,
                                swipes = swipes,
                                reverseSwipe = reverseSwipe,
                                allowedDirections = dirs,
                                onUpdateSwipe = { slot, actionId ->
                                    val nextSwipes = if (actionId.isEmpty()) swipes - slot else swipes + (slot to actionId)
                                    swipes = nextSwipes
                                    LetterSwipeBindings.save(context, english = false, bindings = nextSwipes)
                                    msg = "已更新 ${sel.uppercase()} 键滑动动作"
                                },
                            )
                        }
                    } else {
                        Text("点上方示意图中的合并键或单字母键即可修改它的上下符号和滑动动作。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                2 -> {
                    if (sel != null) {
                        PerKeyGeometryPanel(context, sel, "按键「${sel.uppercase()}」", customStyle)
                    } else {
                        Text("先点上方示意图中的任意按键，即可调整它的宽窄比例、视觉内缩与圆角。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                else -> {
                    if (sel != null) {
                        PerKeySkinPanel(context, sel, "按键「${sel.uppercase()}」", customStyle, isDark, skinBrush) { skinBrush = it }
                    } else {
                        Text("先点上方示意图中的任意按键，即可编辑独立背景色、文字色、贴图与格式刷。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    ImportedSchemaCustomLayoutCard(context = context, hasMergedKeys = current.mergedGroups.isNotEmpty())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportedSchemaCustomLayoutCard(
    context: Context,
    hasMergedKeys: Boolean,
) {
    val scope = rememberCoroutineScope()
    var audits by remember { mutableStateOf<List<ImportedSchemaLayoutSupport.AuditResult>>(emptyList()) }
    var modes by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            ImportedSchemaLayoutSupport.scanExternalSchemas(context) to ImportedSchemaLayoutSupport.loadModes(context)
        }
        audits = loaded.first
        modes = loaded.second
    }

    StudioPanelCard(
        title = "关联导入的输入方案",
        scope = if (hasMergedKeys) "含合并键布局仅放行通过安全体检的方案，高风险方案自动拦截" else "无合并键布局零风险适配全部 26 键导入方案",
    ) {
        if (!hasMergedKeys) {
            Text(
                text = "当前布局不含合并键（仅改字母排列或单键宽窄），不会修改任何 Rime 方案文件；所有已启用的 26 键导入方案（含万象拼音、第三方双拼、五笔、形码等）均可直接在切换栏选用此布局。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@StudioPanelCard
        }

        if (audits.isEmpty()) {
            Text(
                text = "当前未检测到外部导入的 Rime 输入方案。导入标准双拼或全拼方案后，可在此按需启用合并键布局。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@StudioPanelCard
        }

        Text(
            text = "为避免破坏大写英文混输、直接辅助码、形码或顶功规则，系统已对每个导入方案做静态安全体检；仅通过体检的规范双拼/全拼方案可启用合并键布局。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        audits.forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${item.name} (${item.schemaId})",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (item.safeForMerged) "可接入" else "已拦截",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.safeForMerged) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
                if (!item.safeForMerged) {
                    Text(
                        text = item.blockReason ?: "含不兼容规则，暂不支持合并键布局（仍可用无合并键布局）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val activeMode = modes[item.schemaId] ?: if (item.declaredDoublePinyin) {
                        ImportedSchemaLayoutSupport.MODE_DOUBLE_PINYIN
                    } else ImportedSchemaLayoutSupport.MODE_NONE
                    val choices = listOf(
                        ImportedSchemaLayoutSupport.MODE_NONE to "不接入",
                        ImportedSchemaLayoutSupport.MODE_DOUBLE_PINYIN to "按双拼合键",
                        ImportedSchemaLayoutSupport.MODE_PINYIN to "按全拼合键",
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        choices.forEach { (mode, label) ->
                            SettingsChoiceChip(
                                selected = activeMode == mode,
                                enabled = !busy,
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            ImportedSchemaLayoutSupport.setMode(context, item.schemaId, mode)
                                        }
                                        modes = ImportedSchemaLayoutSupport.loadModes(context)
                                        notice = if (mode.isEmpty()) "已取消「${item.name}」的合并键接入" else "已为「${item.name}」更新合并键接入（$label）"
                                        busy = false
                                    }
                                },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }
        }

        if (notice.isNotBlank()) {
            Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/* ========================================================================== */
/* Tab 6: 数字 / 笔画 / 手写 / 常用符号                                        */
/* ========================================================================== */

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NumberKeyboardStudioSection(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
) {
    val customStyle = rememberKeyCustomStyleConfig().withGeometryScope(KeyCustomStyleConfig.SCOPE_NUMBER)
    var selectedTarget by rememberSaveable { mutableStateOf("side_number") }
    var keySubTab by rememberSaveable { mutableIntStateOf(0) }
    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun paintOrSelectNumber(targetStyleId: String, onSelect: () -> Unit) {
        val brush = skinBrush
        if (brush != null) {
            KeyCustomStyleStore.save(
                context,
                customStyle.applySkinToKeys(listOf(targetStyleId), brush.isDark, brush.skin),
            )
            skinBrush = brush.copy(paintedCount = brush.paintedCount + 1)
        } else {
            onSelect()
        }
    }

    var autoNumberKeyboard by remember(tick) {
        mutableStateOf(SettingsPreferences.isAutoNumberKeyboardEnabled(context))
    }
    ScrollableRowWithHint {
        SettingsChoiceChip(
            selected = autoNumberKeyboard,
            onClick = {
                autoNumberKeyboard = !autoNumberKeyboard
                SettingsPreferences.setAutoNumberKeyboardEnabled(context, autoNumberKeyboard)
            },
            label = { Text("数字框自动数字键盘") },
            modifier = Modifier.settingsSearchAnchor("数字框自动数字键盘", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = inputSettings.numberKeyboardSwapSymbolReturn,
            onClick = { inputSettings.copy(numberKeyboardSwapSymbolReturn = !inputSettings.numberKeyboardSwapSymbolReturn).save(context) },
            label = { Text("左下角互换「返回」与「!@#」") },
            modifier = Modifier.settingsSearchAnchor("数字键盘互换符号与返回键", bleed = 4.dp, bleedVertical = 4.dp),
        )
    }

    Text(
        "点左栏改算术符号，点任意数字键或功能键可调节尺寸圆角、单键皮肤（支持格式刷复制）与按键行为。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val sideSel = selectedTarget == "side_number"
        StudioSideBarPreview(
            symbols = SideSymbolTarget.NUMBER.resolve(inputSettings.symbolsFor(SideSymbolTarget.NUMBER)).take(4),
            selected = sideSel,
            heightDp = 178,
            customStyle = customStyle,
            styleKeyId = "side_number",
            isDark = isDark,
            modifier = Modifier.weight(1f),
        ) { paintOrSelectNumber("side_number") { selectedTarget = "side_number" } }

        Column(Modifier.weight(3f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9")).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { d ->
                        StudioKeyCap(
                            label = d,
                            weight = 1f * customStyle.widthScaleFor(d),
                            selected = selectedTarget == d,
                            special = false,
                            heightDp = 56,
                            customStyle = customStyle,
                            styleKeyId = d,
                            isDark = isDark,
                        ) { paintOrSelectNumber(d) { selectedTarget = d } }
                    }
                }
            }
        }

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioBoxKeyCap("⌫", selectedTarget == "delete", special = true, heightDp = 56, customStyle = customStyle, styleKeyId = "delete", isDark = isDark) {
                paintOrSelectNumber("delete") { selectedTarget = "delete" }
            }
            StudioBoxKeyCap(
                customStyle.customSpaceLabel?.takeIf { it.isNotBlank() } ?: "空格",
                selectedTarget == "space",
                special = false,
                heightDp = 56,
                customStyle = customStyle,
                styleKeyId = "space",
                isDark = isDark,
            ) { paintOrSelectNumber("space") { selectedTarget = "space" } }
            StudioBoxKeyCap("@", selectedTarget == "at", special = false, heightDp = 56, customStyle = customStyle, styleKeyId = "at", isDark = isDark) {
                paintOrSelectNumber("at") { selectedTarget = "at" }
            }
        }
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val leftPair = if (inputSettings.numberKeyboardSwapSymbolReturn) {
            listOf("symbol" to "!@#", "back" to "返回")
        } else {
            listOf("back" to "返回", "symbol" to "!@#")
        }
        leftPair.forEach { (id, label) ->
            StudioKeyCap(
                label = label,
                weight = 1f * customStyle.widthScaleFor(id),
                selected = selectedTarget == id,
                special = true,
                customStyle = customStyle,
                styleKeyId = id,
                isDark = isDark,
            ) { paintOrSelectNumber(id) { selectedTarget = id } }
        }
        StudioKeyCap(
            label = "0",
            weight = 1.3f * customStyle.widthScaleFor("0"),
            selected = selectedTarget == "0",
            special = false,
            customStyle = customStyle,
            styleKeyId = "0",
            isDark = isDark,
        ) { paintOrSelectNumber("0") { selectedTarget = "0" } }
        StudioKeyCap(
            label = ".",
            weight = 0.7f * customStyle.widthScaleFor("period"),
            selected = selectedTarget == "period",
            special = false,
            customStyle = customStyle,
            styleKeyId = "period",
            isDark = isDark,
        ) { paintOrSelectNumber("period") { selectedTarget = "period" } }
        StudioKeyCap(
            label = "↵",
            weight = 1f * customStyle.widthScaleFor("enter"),
            selected = selectedTarget == "enter",
            special = true,
            customStyle = customStyle,
            styleKeyId = "enter",
            isDark = isDark,
        ) { paintOrSelectNumber("enter") { selectedTarget = "enter" } }
    }

    if (selectedTarget == "side_number") {
        var sideSubTab by rememberSaveable { mutableIntStateOf(0) }
        StudioPanelCard(title = "数字左侧符号栏", scope = "编辑符号内容或自定义侧栏颜色与贴图", searchKeys = listOf("数字键盘左栏符号")) {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = sideSubTab == 0, onClick = { sideSubTab = 0 }, label = { Text("符号编辑") })
                SettingsChoiceChip(selected = sideSubTab == 1, onClick = { sideSubTab = 1 }, label = { Text("侧栏皮肤") })
            }
            if (sideSubTab == 1) {
                PerKeySkinPanel(context, "side_number", "数字左侧符号栏", customStyle, isDark, skinBrush) { skinBrush = it }
            } else {
                SideSymbolEditor(SideSymbolTarget.NUMBER)
            }
        }
    } else {
        val targetTitle = when (selectedTarget) {
            "delete" -> "删除键"
            "space" -> "空格键"
            "at" -> "@ 键"
            "back" -> "返回键"
            "symbol" -> "!@# 符号键"
            "period" -> "小数点键"
            "enter" -> "回车键"
            else -> "数字键「$selectedTarget」"
        }
        val hasFunctionTab = selectedTarget in setOf("delete", "space", "back", "symbol", "enter")
        val effectiveSubTab = if (!hasFunctionTab && keySubTab == 0) 2 else keySubTab
        StudioPanelCard(
            title = targetTitle,
            scope = if (hasFunctionTab) "数字键盘功能与单键外观" else "数字单键尺寸圆角与皮肤",
        ) {
            ScrollableRowWithHint {
                if (hasFunctionTab) {
                    SettingsChoiceChip(selected = effectiveSubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                }
                SettingsChoiceChip(selected = effectiveSubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸与圆角") })
                SettingsChoiceChip(selected = effectiveSubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
            }
            when (effectiveSubTab) {
                1 -> PerKeyGeometryPanel(context, selectedTarget, targetTitle, customStyle)
                2 -> PerKeySkinPanel(context, selectedTarget, targetTitle, customStyle, isDark, skinBrush) { skinBrush = it }
                else -> when (selectedTarget) {
                    "delete" -> DeleteKeyPanel(context, tick, inputSettings, customStyle)
                    "space" -> SpaceKeyPanel(context, inputSettings, customStyle, isDark)
                    "enter" -> EnterKeyPanel(context, tick)
                    "back", "symbol" -> {
                        StudioSwitchRow(
                            "左下角互换「返回」与「!@#」",
                            "调整数字键盘左下角两个功能键顺序",
                            inputSettings.numberKeyboardSwapSymbolReturn,
                        ) { inputSettings.copy(numberKeyboardSwapSymbolReturn = it).save(context) }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StrokeKeyboardStudioSection(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
) {
    val customStyle = rememberKeyCustomStyleConfig().withGeometryScope(KeyCustomStyleConfig.SCOPE_STROKE)
    // 选中的目标："side" | "stroke_h".."period" | "0" | "reset" | "delete" | "symbol" | "number" | "space" | "language" | "enter"
    var selectedTarget by rememberSaveable { mutableStateOf("stroke_h") }
    var keySubTab by rememberSaveable { mutableIntStateOf(0) }

    val strokeGrid = remember {
        listOf(
            listOf(Triple("一", "1", "stroke_h"), Triple("丨", "2", "stroke_s"), Triple("丿", "3", "stroke_p")),
            listOf(Triple("丶", "4", "stroke_n"), Triple("乛", "5", "stroke_z"), Triple("*", "6", "stroke_star")),
            listOf(Triple("分词", "7", "stroke_split"), Triple("，", "8", "comma"), Triple("。", "9", "period")),
        )
    }

    val strokeScope = rememberCoroutineScope()
    var strokeGlyphPreedit by remember(tick) { mutableStateOf(com.kingzcheung.xime.settings.SpellingPatches.strokeGlyphPreedit(context)) }
    ScrollableRowWithHint {
        SettingsChoiceChip(
            selected = inputSettings.strokeMergeZeroIntoEnter,
            onClick = { inputSettings.copy(strokeMergeZeroIntoEnter = !inputSettings.strokeMergeZeroIntoEnter).save(context) },
            label = { Text("去掉 0 键并加高回车") },
            modifier = Modifier.settingsSearchAnchor("笔画去掉 0 键，回车加高", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = strokeGlyphPreedit,
            onClick = {
                val next = !strokeGlyphPreedit
                strokeGlyphPreedit = next
                com.kingzcheung.xime.settings.SpellingPatches.setStrokeGlyphPreedit(context, next)
                strokeScope.launch(Dispatchers.IO) { runCatching { com.kingzcheung.xime.settings.SpellingPatches.apply(context) } }
            },
            label = { Text("笔画编码显示成 一丨丿丶乛") },
            modifier = Modifier.settingsSearchAnchor("笔画编码显示成 一丨丿丶乛", bleed = 4.dp, bleedVertical = 4.dp),
        )
    }

    Text(
        "点任意笔画键、左侧符号栏或功能键，直接调整尺寸圆角、单键皮肤与功能行为。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun paintOrSelectStroke(targetId: String) {
        val brush = skinBrush
        if (brush != null) {
            KeyCustomStyleStore.save(
                context,
                customStyle.applySkinToKeys(listOf(targetId), brush.isDark, brush.skin),
            )
            skinBrush = brush.copy(paintedCount = brush.paintedCount + 1)
        } else {
            selectedTarget = targetId
        }
    }
    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }

    // 笔画键盘交互示意图（与真实 StrokeKeyboardLayout 一致）
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        // 左侧符号栏 + !@#
        Column(Modifier.weight(1.05f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioSideBarPreview(
                symbols = SideSymbolTarget.STROKE.resolve(inputSettings.symbolsFor(SideSymbolTarget.STROKE)).take(4),
                selected = selectedTarget == "side",
                heightDp = 178,
                customStyle = customStyle,
                styleKeyId = "side_stroke",
                isDark = isDark,
                footerLabel = "侧栏",
                modifier = Modifier.fillMaxWidth(),
            ) {
                val brush = skinBrush
                if (brush != null) {
                    KeyCustomStyleStore.save(
                        context,
                        customStyle.applySkinToKeys(listOf("side_stroke"), brush.isDark, brush.skin),
                    )
                    skinBrush = brush.copy(paintedCount = brush.paintedCount + 1)
                } else {
                    selectedTarget = "side"
                }
            }
            StudioBoxKeyCap(
                label = "!@#",
                selected = selectedTarget == "symbol",
                special = true,
                heightDp = 52,
                customStyle = customStyle,
                styleKeyId = "symbol",
                isDark = isDark,
            ) { paintOrSelectStroke("symbol") }
        }

        // 中间 3x3 笔画键 + 底排 123 / 空格 / 语言
        Column(Modifier.weight(3.55f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            strokeGrid.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { (label, digit, id) ->
                        val isSel = selectedTarget == id
                        val defaultBg = if (isSel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
                        val defaultText = MaterialTheme.colorScheme.onSurface
                        val customSkin = customStyle.resolveSkinColors(id, isDark, defaultBg, defaultText)
                        val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(id, isDark))
                        val keyImgAlpha = customStyle.resolveKeyImageAlpha(id, isDark)
                        val radius = customStyle.resolveCornerRadius(id, 8.dp)
                        val extraInset = (customStyle.geometryFor(id)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
                        Box(
                            modifier = Modifier
                                .weight(customStyle.widthScaleFor(id).coerceAtLeast(0.45f))
                                .height(57.dp)
                                .padding(extraInset),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(57.dp)
                                    .clickable { paintOrSelectStroke(id) },
                                shape = RoundedCornerShape(radius),
                                color = if (keyImg != null) Color.Transparent else (customSkin?.first ?: defaultBg),
                                border = if (isSel) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                            ) {
                                Box(Modifier.fillMaxWidth().height(57.dp)) {
                                    if (keyImg != null) {
                                        androidx.compose.foundation.Image(
                                            bitmap = keyImg,
                                            contentDescription = null,
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                            alpha = keyImgAlpha,
                                            modifier = Modifier.matchParentSize(),
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(vertical = 2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        Text(
                                            digit,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = customSkin?.second?.copy(alpha = 0.65f) ?: MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                        Text(
                                            label,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = customSkin?.second ?: Color.Unspecified,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioKeyCap(
                    label = "123",
                    weight = 1.0f * customStyle.widthScaleFor("number"),
                    selected = selectedTarget == "number",
                    special = true,
                    heightDp = 52,
                    customStyle = customStyle,
                    styleKeyId = "number",
                    isDark = isDark,
                ) { paintOrSelectStroke("number") }
                StudioKeyCap(
                    label = "空格",
                    weight = 1.6f * customStyle.widthScaleFor("space"),
                    selected = selectedTarget == "space",
                    special = false,
                    heightDp = 52,
                    customStyle = customStyle,
                    styleKeyId = "space",
                    isDark = isDark,
                ) { paintOrSelectStroke("space") }
                StudioKeyCap(
                    label = "🌐",
                    weight = 0.95f * customStyle.widthScaleFor("language"),
                    selected = selectedTarget == "language",
                    special = true,
                    heightDp = 52,
                    customStyle = customStyle,
                    styleKeyId = "language",
                    isDark = isDark,
                ) { paintOrSelectStroke("language") }
            }
        }

        // 右侧功能列：退格 / 重输 / 0(或加高回车) / 确定
        Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioBoxKeyCap(
                label = "⌫",
                selected = selectedTarget == "delete",
                special = true,
                heightDp = 57,
                customStyle = customStyle,
                styleKeyId = "delete",
                isDark = isDark,
            ) { paintOrSelectStroke("delete") }
            StudioBoxKeyCap(
                label = "重输",
                selected = selectedTarget == "reset",
                special = true,
                heightDp = 57,
                customStyle = customStyle,
                styleKeyId = "reset",
                isDark = isDark,
            ) { paintOrSelectStroke("reset") }
            if (inputSettings.strokeMergeZeroIntoEnter) {
                StudioBoxKeyCap(
                    label = "确定",
                    selected = selectedTarget == "enter",
                    special = true,
                    heightDp = 113,
                    customStyle = customStyle,
                    styleKeyId = "enter",
                    isDark = isDark,
                ) { paintOrSelectStroke("enter") }
            } else {
                StudioBoxKeyCap(
                    label = "0",
                    selected = selectedTarget == "0",
                    special = false,
                    heightDp = 57,
                    customStyle = customStyle,
                    styleKeyId = "0",
                    isDark = isDark,
                ) { paintOrSelectStroke("0") }
                StudioBoxKeyCap(
                    label = "确定",
                    selected = selectedTarget == "enter",
                    special = true,
                    heightDp = 52,
                    customStyle = customStyle,
                    styleKeyId = "enter",
                    isDark = isDark,
                ) { paintOrSelectStroke("enter") }
            }
        }
    }

    val targetTitle = when (selectedTarget) {
        "side" -> "笔画左侧符号栏"
        "stroke_h" -> "笔画键「一」"
        "stroke_s" -> "笔画键「丨」"
        "stroke_p" -> "笔画键「丿」"
        "stroke_n" -> "笔画键「丶」"
        "stroke_z" -> "笔画键「乛」"
        "stroke_star" -> "通配键「*」"
        "stroke_split" -> "笔画「分词」键"
        "comma" -> "逗号键「，」"
        "period" -> "句号键「。」"
        "0" -> "0 / 下一项键"
        "reset" -> "重输键"
        "delete" -> "删除键"
        "symbol" -> "符号键 !@#"
        "number" -> "数字键 123"
        "space" -> "空格键"
        "language" -> "语言切换键"
        "enter" -> "确定 / 回车键"
        else -> "笔画按键"
    }

    if (selectedTarget == "side") {
        var strokeSideSubTab by rememberSaveable { mutableIntStateOf(0) }
        StudioPanelCard(title = "笔画左侧符号栏", scope = "编辑符号内容或自定义侧栏颜色与贴图") {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = strokeSideSubTab == 0, onClick = { strokeSideSubTab = 0 }, label = { Text("符号编辑") })
                SettingsChoiceChip(selected = strokeSideSubTab == 1, onClick = { strokeSideSubTab = 1 }, label = { Text("侧栏皮肤") })
            }
            if (strokeSideSubTab == 1) {
                PerKeySkinPanel(context, "side_stroke", "笔画左侧符号栏", customStyle, isDark, skinBrush) { skinBrush = it }
            } else {
                SideSymbolEditor(SideSymbolTarget.STROKE)
            }
        }
    } else {
        val hasFunctionTab = selectedTarget in setOf("delete", "symbol", "number", "space", "language", "enter", "0")
        val effectiveSubTab = if (!hasFunctionTab && keySubTab == 0) 2 else keySubTab
        StudioPanelCard(
            title = targetTitle,
            scope = if (hasFunctionTab) "笔画键盘功能与单键外观" else "笔画单键尺寸圆角与皮肤",
        ) {
            ScrollableRowWithHint {
                if (hasFunctionTab) {
                    SettingsChoiceChip(selected = effectiveSubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                }
                SettingsChoiceChip(selected = effectiveSubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸与圆角") })
                SettingsChoiceChip(selected = effectiveSubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
            }
            when (effectiveSubTab) {
                1 -> PerKeyGeometryPanel(context, selectedTarget, targetTitle, customStyle)
                2 -> PerKeySkinPanel(context, selectedTarget, targetTitle, customStyle, isDark, skinBrush) { skinBrush = it }
                else -> when (selectedTarget) {
                    "delete" -> DeleteKeyPanel(context, tick, inputSettings, customStyle)
                    "symbol" -> SymbolKeyPanel(context, inputSettings, "symbol", customStyle)
                    "number" -> SymbolKeyPanel(context, inputSettings, "number", customStyle)
                    "space" -> SpaceKeyPanel(context, inputSettings, customStyle, isDark)
                    "language" -> LanguageKeyPanel(context, inputSettings, customStyle)
                    "enter" -> {
                        StudioSwitchRow(
                            "去掉 0 键并加高回车",
                            "回车占两格，0 改为回车上滑",
                            inputSettings.strokeMergeZeroIntoEnter,
                        ) { inputSettings.copy(strokeMergeZeroIntoEnter = it).save(context) }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        EnterKeyPanel(context, tick)
                    }
                    "0" -> {
                        StudioSwitchRow(
                            "去掉 0 键并加高回车",
                            "回车占两格，0 改为回车上滑",
                            inputSettings.strokeMergeZeroIntoEnter,
                        ) { inputSettings.copy(strokeMergeZeroIntoEnter = it).save(context) }
                    }
                    else -> Unit
                }
            }
        }
    }
}

/* ========================================================================== */
/* 共享功能键专属属性面板                                                      */
/* ========================================================================== */

@Composable
private fun HideKeySwitchRow(
    context: Context,
    keyId: String,
    label: String,
    customStyle: KeyCustomStyleConfig,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val subtitle = if (keyId == "symbol") {
        "隐藏后由空格键补宽；若 123 键保持显示，长按 123 不拖动仍可打开符号面板；点预览键可随时恢复"
    } else {
        "隐藏后由空格键自动补宽；仍可在上方预览中点击恢复显示"
    }
    StudioSwitchRow(
        title = "隐藏「$label」键",
        subtitle = subtitle,
        checked = customStyle.isKeyHidden(keyId),
        leadingIcon = leadingIcon,
    ) { hidden ->
        KeyCustomStyleStore.save(context, customStyle.withKeyHidden(keyId, hidden))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpaceKeyPanel(
    context: Context,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    englishMode: Boolean = false,
) {
    val navigate = LocalWorkshopNavigate.current
    val active = inputSettings.effectiveSpaceHold

    Text("空格键文字与小符号样式", style = MaterialTheme.typography.labelLarge)
    StudioSwitchRow(
        title = "显示空格小符号 (␣)",
        subtitle = "关闭后隐藏空格键上的横槽小符号",
        checked = customStyle.showSpaceIcon,
    ) { show ->
        KeyCustomStyleStore.save(context, customStyle.withSpaceStyle(showIcon = show))
    }

    val currentCustomLabel = if (englishMode) customStyle.customEnglishSpaceLabel else customStyle.customSpaceLabel
    var spaceLabelDraft by remember(englishMode, currentCustomLabel) {
        mutableStateOf(currentCustomLabel.orEmpty())
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = spaceLabelDraft,
            onValueChange = { spaceLabelDraft = it.take(16) },
            label = {
                Text(
                    if (englishMode) "自定义英文空格文字（留空显示「英文」）"
                    else "自定义中文空格文字（留空跟随方案名）"
                )
            },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Button(onClick = {
            val updated = if (englishMode) {
                customStyle.withSpaceStyle(englishLabel = spaceLabelDraft)
            } else {
                customStyle.withSpaceStyle(label = spaceLabelDraft)
            }
            KeyCustomStyleStore.save(context, updated)
        }) { Text("保存") }
    }
    if (!currentCustomLabel.isNullOrBlank()) {
        TextButton(onClick = {
            spaceLabelDraft = ""
            val updated = if (englishMode) {
                customStyle.withSpaceStyle(englishLabel = "")
            } else {
                customStyle.withSpaceStyle(label = "")
            }
            KeyCustomStyleStore.save(context, updated)
        }) { Text(if (englishMode) "恢复英文默认文字" else "恢复中文默认方案名") }
    }

    if (inputSettings.hideFunctionKeyHints && currentCustomLabel.isNullOrBlank()) {
        Text(
            "提示：当前已开启「功能键不显示提示字」，空格默认方案名会被隐藏；可填写上方自定义文字或关闭该开关。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    val currentSpaceAlpha = customStyle.spaceLabelAlpha ?: 1.0f
    StudioSliderRow(
        title = "空格文字不透明度",
        valueLabel = if (currentSpaceAlpha <= 0.001f) "0%（隐藏）" else "${(currentSpaceAlpha * 100f).roundToInt()}%",
        value = currentSpaceAlpha.coerceIn(0f, 1.0f),
        valueRange = 0f..1.0f,
        steps = 19,
    ) { v ->
        val snapped = (v * 20f).roundToInt() / 20f
        KeyCustomStyleStore.save(context, customStyle.withSpaceStyle(alpha = snapped))
    }

    val defaultSpaceTextArgb = if (isDark) 0xFFF5F5F5.toInt() else 0xFF1F1F1F.toInt()
    StudioHsvaColorPicker(
        title = "空格文字颜色（恢复默认即跟随键面文字色）",
        currentArgb = customStyle.spaceLabelColorArgb,
        fallbackArgb = defaultSpaceTextArgb,
        includeAlpha = false,
        onColorChange = { argb ->
            KeyCustomStyleStore.save(context, customStyle.withSpaceStyle(colorArgb = argb))
        },
        onReset = {
            KeyCustomStyleStore.save(context, customStyle.withSpaceStyle(colorArgb = null))
        },
    )

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    val holdSummary = if (active == SpaceHoldAction.REPEAT) {
        "长按：${active.label}"
    } else {
        "长按：${active.label}（${"%.1f".format(inputSettings.cursorHoldSeconds)} 秒）"
    }
    val switchTab = LocalZoneSwitchTab.current
    StudioJumpLinkRow(
        title = "空格键长按与手势行为",
        subtitle = "当前：$holdSummary；前往本页「功能」标签调整",
        onClick = {
            if (switchTab != null) {
                switchTab("function", "长按空格")
            } else {
                SettingsSearchFocus.open(SettingsSearchEntry("长按空格", "", SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "function"), anchor = "长按空格"))
                navigate(SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "function"))
            }
        },
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    KeyCtrlActionPicker(
        keyId = "space",
        keyTitle = "空格键",
        inputSettings = inputSettings,
        context = context,
    )
}

@Composable
private fun DeleteKeyPanel(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
) {
    val navigate = LocalWorkshopNavigate.current
    val switchTab = LocalZoneSwitchTab.current
    val skipAssoc = remember(tick) { SettingsPreferences.isDeleteSkipsAssociation(context) }

    Text("删除键文字与图标样式", style = MaterialTheme.typography.labelLarge)
    StudioSwitchRow(
        title = "显示删除图标 (⌫)",
        subtitle = "关闭后隐藏删除键上的退格图标",
        checked = customStyle.showDeleteIcon,
    ) { show ->
        KeyCustomStyleStore.save(context, customStyle.withDeleteStyle(showIcon = show))
    }

    var deleteLabelDraft by remember(customStyle.customDeleteLabel) {
        mutableStateOf(customStyle.customDeleteLabel.orEmpty())
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = deleteLabelDraft,
            onValueChange = { deleteLabelDraft = it.take(12) },
            label = { Text("自定义删除键文字（留空显示默认「清空」）") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Button(onClick = {
            KeyCustomStyleStore.save(context, customStyle.withDeleteStyle(label = deleteLabelDraft))
        }) { Text("保存") }
    }
    if (!customStyle.customDeleteLabel.isNullOrBlank()) {
        TextButton(onClick = {
            deleteLabelDraft = ""
            KeyCustomStyleStore.save(context, customStyle.withDeleteStyle(label = ""))
        }) { Text("恢复默认「清空」") }
    }

    val currentDeleteAlpha = customStyle.deleteLabelAlpha ?: 1.0f
    StudioSliderRow(
        title = "删除键文字不透明度",
        valueLabel = if (currentDeleteAlpha <= 0.001f) "0%（隐藏）" else "${(currentDeleteAlpha * 100f).roundToInt()}%",
        value = currentDeleteAlpha.coerceIn(0f, 1.0f),
        valueRange = 0f..1.0f,
        steps = 19,
    ) { v ->
        val snapped = (v * 20f).roundToInt() / 20f
        KeyCustomStyleStore.save(context, customStyle.withDeleteStyle(alpha = snapped))
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    val summary = buildList {
        if (inputSettings.swipeDistanceDelete) add("横滑连删已开")
        if (skipAssoc) add("退格直接删字")
        add("清空距离 ${inputSettings.clearSwipePercent.roundToInt()}%")
    }.joinToString(" / ")
    StudioJumpLinkRow(
        title = "删除键滑动与清空行为",
        subtitle = "当前：$summary；前往本页「功能」标签调整",
        onClick = {
            if (switchTab != null) {
                switchTab("function", "删除键左右滑动连删")
            } else {
                SettingsSearchFocus.open(SettingsSearchEntry("删除键左右滑动连删", "", SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "function"), anchor = "删除键左右滑动连删"))
                navigate(SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "function"))
            }
        },
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    KeyCtrlActionPicker(
        keyId = "delete",
        keyTitle = "删除键",
        inputSettings = inputSettings,
        context = context,
    )
}

@Composable
private fun ShiftKeyPanel(context: Context, inputSettings: KeyboardInputPreferences) {
    val navigate = LocalWorkshopNavigate.current
    val switchTab = LocalZoneSwitchTab.current
    val summary = buildList {
        if (inputSettings.shiftTapLocks) add("点按锁定大写")
        if (inputSettings.shiftSyllableSplit) add("充当分词键")
        if (inputSettings.doublePinyinSemicolonOnShift) add("双拼分号放 Shift")
    }.joinToString(" / ").ifEmpty { "默认大小写切换" }
    StudioJumpLinkRow(
        title = "Shift 锁定与分词行为",
        subtitle = "当前：$summary；前往本页「功能」标签调整",
        onClick = {
            if (switchTab != null) {
                switchTab("function", "点按 Shift 锁定大写")
            } else {
                SettingsSearchFocus.open(SettingsSearchEntry("点按 Shift 锁定大写", "", SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "function"), anchor = "点按 Shift 锁定大写"))
                navigate(SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "function"))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Row2EdgeGapPanel(
    context: Context,
    isLeft: Boolean,
    customStyle: KeyCustomStyleConfig,
) {
    val current = if (isLeft) customStyle.effectiveRow2LeftGapMode() else customStyle.effectiveRow2RightGapMode()
    val sideName = if (isLeft) "左侧" else "右侧"
    val neighborKey = if (isLeft) "A" else "L"
    val otherName = if (isLeft) "右侧" else "左侧"
    val options = listOf(
        Triple(KeyCustomStyleConfig.ROW2_GAP_KEEP, "保留留白", "保持标准 26 键第二排$sideName 的默认留白"),
        Triple(KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR, "延伸 $neighborKey 键填满", "关闭$sideName 留白，仅拉宽 $neighborKey 键填满空白，其余字母位置不变"),
        Triple(KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW, "整排均分填满", "关闭$sideName 留白，由第二排全部字母键共同拉宽填满该区域"),
    )
    Text(
        text = "仅对标准 26 键第二排生效；分体键盘与带分号 10 键排布自动忽略。上方预览中的占位格保持常驻，方便随时切换。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { (mode, title, _) ->
            SettingsChoiceChip(
                selected = current == mode,
                onClick = {
                    val updated = if (isLeft) {
                        customStyle.withRow2GapMode(left = mode)
                    } else {
                        customStyle.withRow2GapMode(right = mode)
                    }
                    KeyCustomStyleStore.save(context, updated)
                },
                label = { Text(title) },
            )
        }
    }
    options.firstOrNull { it.first == current }?.let { (_, _, desc) ->
        Text(
            text = desc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    val otherCurrent = if (isLeft) customStyle.effectiveRow2RightGapMode() else customStyle.effectiveRow2LeftGapMode()
    if (otherCurrent != current) {
        OutlinedButton(
            onClick = {
                KeyCustomStyleStore.save(context, customStyle.withRow2GapMode(left = current, right = current))
            },
        ) {
            Text("同步到$otherName")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SymbolKeyPanel(
    context: Context,
    inputSettings: KeyboardInputPreferences,
    keyId: String,
    customStyle: KeyCustomStyleConfig,
) {
    val isSymbolKey = keyId == "symbol"
    val keyLabel = if (isSymbolKey) "!@# 符号" else "123 数字"
    val tapTarget = if (isSymbolKey) "符号面板" else "数字键盘"
    val ctrlEnabled = if (isSymbolKey) inputSettings.symbolKeyCtrlEnabled else inputSettings.numberKeyCtrlEnabled

    HideKeySwitchRow(
        context = context,
        keyId = keyId,
        label = keyLabel,
        customStyle = customStyle,
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    StudioSwitchRow(
        title = "按住此键当 Ctrl 快捷键",
        subtitle = "按住不松并滑到或另指点按其他键，触发对应 Ctrl 快捷动作；短按仍打开$tapTarget",
        checked = ctrlEnabled,
    ) { enabled ->
        val updated = if (isSymbolKey) {
            inputSettings.copy(symbolKeyCtrlEnabled = enabled)
        } else {
            inputSettings.copy(numberKeyCtrlEnabled = enabled)
        }
        updated.save(context)
    }

    if (ctrlEnabled) {
        StudioSliderRow(
            title = "按住多久后显示 Ctrl 键面",
            valueLabel = "${"%.1f".format(inputSettings.symbolKeyHoldSeconds)} 秒",
            value = inputSettings.symbolKeyHoldSeconds.coerceIn(0.1f, 2.0f),
            valueRange = 0.1f..2.0f,
            steps = 18,
            searchAliases = listOf("符号键松手打开符号的时限"),
        ) { inputSettings.copy(symbolKeyHoldSeconds = (it * 10f).roundToInt() / 10f).save(context) }
        Text(
            text = "未满此时长松手照常打开$tapTarget；按满此时长或手指滑出此键，键面切换为 Ctrl 快捷提示。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "各按键的 Ctrl 触发功能（如 Ctrl + 空格 切换中英文），请在上方预览中点选对应按键，于「按键快捷动作」中单独配置。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }

    if (!isSymbolKey && customStyle.isKeyHidden("symbol")) {
        Text(
            text = "当前已隐藏 !@# 符号键：长按 123 不拖动可打开符号面板。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LanguageKeyPanel(
    context: Context,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
) {
    val navigate = LocalWorkshopNavigate.current
    val switchTab = LocalZoneSwitchTab.current
    HideKeySwitchRow(context, "language", "语言切换", customStyle, leadingIcon = Icons.Default.Language)
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    StudioJumpLinkRow(
        title = "长按语言键行为与触发时长",
        subtitle = "当前：长按 ${"%.2f".format(inputSettings.languageMenuHoldSeconds)} 秒${if (inputSettings.languageKeyImePicker) "切系统输入法" else "开语言列表"}；前往本页「功能」标签调整",
        onClick = {
            if (switchTab != null) {
                switchTab("function", "长按语言键切系统输入法")
            } else {
                SettingsSearchFocus.open(SettingsSearchEntry("长按语言键切系统输入法", "", SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "function"), anchor = "长按语言键切系统输入法"))
                navigate(SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "function"))
            }
        },
    )
}

@Composable
private fun EnterKeyPanel(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences = rememberKeyboardInputPreferences(),
) {
    val navigate = LocalWorkshopNavigate.current
    val switchTab = LocalZoneSwitchTab.current
    val enterSends = remember(tick) { SettingsPreferences.isEnterSendsEnabled(context) }
    StudioJumpLinkRow(
        title = "回车键发送与换行行为",
        subtitle = if (enterSends) "当前：点按直接发送，长按换行；前往本页「功能」标签调整" else "当前：默认换行；前往本页「功能」标签调整",
        onClick = {
            if (switchTab != null) {
                switchTab("function", "回车直接发送消息")
            } else {
                SettingsSearchFocus.open(SettingsSearchEntry("回车直接发送消息", "", SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "function"), anchor = "回车直接发送消息"))
                navigate(SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "function"))
            }
        },
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    KeyCtrlActionPicker(
        keyId = "enter",
        keyTitle = "回车键",
        inputSettings = inputSettings,
        context = context,
    )
}

@Composable
internal fun StudioJumpLinkRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "前往设置",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/* ========================================================================== */
/* 轻量通用 UI 组件                                                            */
/* ========================================================================== */

@Composable
private fun StudioZoneChip(label: String, selected: Boolean, onClick: () -> Unit) {
    SettingsChoiceChip(selected = selected, onClick = onClick, label = { Text(label, maxLines = 1) })
}

@Composable
internal fun StudioPanelCard(
    title: String,
    scope: String,
    searchKeys: List<String> = emptyList(),
    content: @Composable () -> Unit,
) {
    val anchorModifier = searchKeys.fold(Modifier.fillMaxWidth()) { acc, key ->
        acc.settingsSearchAnchor(key, bleed = 4.dp, bleedVertical = 4.dp)
    }
    Surface(
        modifier = anchorModifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(scope, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            content()
        }
    }
}

@Composable
private fun StudioSideBarPreview(
    symbols: List<String>,
    selected: Boolean,
    heightDp: Int,
    customStyle: KeyCustomStyleConfig,
    styleKeyId: String,
    isDark: Boolean,
    footerLabel: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val defaultBg = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
    val defaultText = MaterialTheme.colorScheme.onSurface
    val customSkin = customStyle.resolveSkinColors(styleKeyId, isDark, defaultBg, defaultText)
    val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(styleKeyId, isDark))
    val keyImgAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, isDark)
    val radius = customStyle.resolveCornerRadius(styleKeyId, 8.dp)
    val resolvedBg = customSkin?.first ?: defaultBg
    val resolvedText = customSkin?.second ?: defaultText
    Surface(
        modifier = modifier
            .height(heightDp.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(radius),
        color = resolvedBg,
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Box(Modifier.fillMaxSize()) {
            if (keyImg != null) {
                Image(
                    bitmap = keyImg,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().alpha(keyImgAlpha),
                )
            }
            Column(
                modifier = Modifier.fillMaxSize().padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly,
            ) {
                symbols.forEach { s ->
                    Text(s, style = MaterialTheme.typography.labelLarge, color = resolvedText)
                }
                if (footerLabel != null) {
                    Text(
                        footerLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (customSkin != null) resolvedText.copy(alpha = 0.72f) else MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun StudioSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    searchAliases: List<String> = emptyList(),
    enabled: Boolean = true,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    val anchorMod = (listOf(title) + searchAliases).distinct().fold(Modifier.fillMaxWidth()) { acc, key ->
        acc.settingsSearchAnchor(key, bleed = 6.dp, bleedVertical = 4.dp)
    }
    Row(
        modifier = anchorMod
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled, colors = settingsSwitchColors())
    }
}

@Composable
internal fun StudioSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    searchAliases: List<String> = emptyList(),
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
) {
    val anchorMod = (listOf(title) + searchAliases).distinct().fold(Modifier.fillMaxWidth()) { acc, key ->
        acc.settingsSearchAnchor(key, bleed = 6.dp, bleedVertical = 4.dp)
    }
    Column(anchorMod.alpha(if (enabled) 1f else 0.45f)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun StudioBoxKeyCap(
    label: String,
    selected: Boolean,
    special: Boolean,
    heightDp: Int = 52,
    customStyle: KeyCustomStyleConfig = KeyCustomStyleConfig.EMPTY,
    styleKeyId: String? = null,
    isDark: Boolean = false,
    onClick: () -> Unit,
) {
    val defaultBg = when {
        selected -> MaterialTheme.colorScheme.secondaryContainer
        special -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val defaultText = MaterialTheme.colorScheme.onSurface
    val customSkin = customStyle.resolveSkinColors(styleKeyId, isDark, defaultBg, defaultText)
    val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(styleKeyId, isDark))
    val keyImgAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, isDark)
    val radius = customStyle.resolveCornerRadius(styleKeyId, 8.dp)
    val extraInset = (customStyle.geometryFor(styleKeyId)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .padding(extraInset),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .clickable(onClick = onClick),
            shape = RoundedCornerShape(radius),
            color = if (keyImg != null) Color.Transparent else (customSkin?.first ?: defaultBg),
            border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().height(heightDp.dp)) {
                if (keyImg != null) {
                    androidx.compose.foundation.Image(
                        bitmap = keyImg,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        alpha = keyImgAlpha,
                        modifier = Modifier.matchParentSize(),
                    )
                }
                Text(
                    label,
                    modifier = Modifier.padding(horizontal = 2.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = customSkin?.second ?: Color.Unspecified,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun StudioNumberRowPreview(
    keys: List<String>,
    selectedId: String?,
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    onKeyClick: (styleId: String, label: String) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        keys.forEachIndexed { idx, label ->
            val styleId = KeyCustomStyleConfig.numberRowKeyId(idx, label)
            StudioKeyCap(
                label = label,
                weight = 1f * customStyle.widthScaleFor(styleId),
                selected = selectedId == styleId,
                special = false,
                heightDp = 34,
                customStyle = customStyle,
                styleKeyId = styleId,
                isDark = isDark,
            ) { onKeyClick(styleId, label) }
        }
    }
}

@Composable
private fun RowScope.StudioKeyCap(
    label: String,
    weight: Float,
    selected: Boolean,
    special: Boolean,
    heightDp: Int = 52,
    customStyle: KeyCustomStyleConfig = KeyCustomStyleConfig.EMPTY,
    styleKeyId: String? = null,
    isDark: Boolean = false,
    hidden: Boolean = false,
    onClick: () -> Unit,
) {
    val defaultBg = when {
        selected -> MaterialTheme.colorScheme.secondaryContainer
        special -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val defaultText = MaterialTheme.colorScheme.onSurface
    val customSkin = customStyle.resolveSkinColors(styleKeyId, isDark, defaultBg, defaultText)
    val keyImgFile = customStyle.resolveKeyImageFile(styleKeyId, isDark)
    val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(keyImgFile)
    val keyImgAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, isDark)
    val radius = customStyle.resolveCornerRadius(styleKeyId, 8.dp)
    val extraInset = (customStyle.geometryFor(styleKeyId)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
    Box(
        modifier = Modifier
            .weight(weight.coerceAtLeast(0.3f))
            .height(heightDp.dp)
            .padding(extraInset)
            .alpha(if (hidden) 0.45f else 1f),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .clickable(onClick = onClick),
            shape = RoundedCornerShape(radius),
            color = customSkin?.first ?: defaultBg,
            border = when {
                selected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                hidden -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                else -> null
            },
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().height(heightDp.dp)) {
                if (keyImg != null) {
                    androidx.compose.foundation.Image(
                        bitmap = keyImg,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        alpha = keyImgAlpha,
                        modifier = Modifier.matchParentSize(),
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (styleKeyId == "language" || label == "🌐") {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = "切换语言",
                            tint = customSkin?.second ?: defaultText,
                            modifier = Modifier.size(if (hidden) 15.dp else 18.dp),
                        )
                    } else {
                        Text(
                            label,
                            modifier = Modifier.padding(horizontal = 2.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = customSkin?.second ?: Color.Unspecified,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (hidden) {
                        Text(
                            "隐藏",
                            fontSize = 9.sp,
                            lineHeight = 10.sp,
                            color = MaterialTheme.colorScheme.outline,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/* ========================================================================== */
/* 单键尺寸/圆角 & 单键皮肤（带透明度滑块）子面板                              */
/* ========================================================================== */

private data class PreviewBottomRowWeights(
    val symbol: Float,
    val number: Float,
    val comma: Float,
    val space: Float,
    val period: Float,
    val language: Float,
    val enter: Float,
)

@Composable
private fun rememberPreviewBottomRowWeights(
    context: Context,
    bottomWeights: QwertyBottomRowWeights,
    customStyle: KeyCustomStyleConfig,
    hasComma: Boolean,
    hasPeriod: Boolean,
    inputSettings: KeyboardInputPreferences,
): PreviewBottomRowWeights {
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val screenWidthDp = configuration.screenWidthDp.toFloat().coerceAtLeast(300f)
    val portraitHeightDp = remember(context) {
        SettingsPreferences.getKeyboardHeightDp(context, isLandscape = false).takeIf { it > 0 }?.toFloat() ?: 260f
    }
    return remember(bottomWeights, customStyle, hasComma, hasPeriod, inputSettings.splitKeyboardEnabled, inputSettings.wideKeys, screenWidthDp, portraitHeightDp) {
        val splitEnabled = inputSettings.splitKeyboardEnabled
        val symbolAligned = !splitEnabled && customStyle.isAlignedToPanelColumn("symbol")
        val numberAligned = !splitEnabled && customStyle.isAlignedToPanelColumn("number")
        val enterAligned = !splitEnabled && customStyle.isAlignedToPanelColumn("enter")
        val anyAligned = symbolAligned || numberAligned || enterAligned
        if (!anyAligned) {
            val defaultSpaceW = (bottomWeights.space - bottomWeights.punctuation).coerceAtLeast(1f) * customStyle.widthScaleFor("space")
            PreviewBottomRowWeights(
                symbol = bottomWeights.mode * customStyle.widthScaleFor("symbol"),
                number = bottomWeights.mode * customStyle.widthScaleFor("number"),
                comma = if (hasComma) bottomWeights.punctuation * customStyle.widthScaleFor("comma") else 0f,
                space = defaultSpaceW,
                period = if (hasPeriod) bottomWeights.punctuation * customStyle.widthScaleFor("period") else 0f,
                language = if (bottomWeights.language > 0f) bottomWeights.language * customStyle.widthScaleFor("language") else 0f,
                enter = bottomWeights.enter * customStyle.widthScaleFor("enter"),
            )
        } else {
            val seamless = com.kingzcheung.xime.ui.theme.KeyShapes.current.isSeamless
            val basePolicy = if (inputSettings.wideKeys) com.kingzcheung.xime.ui.keyboard.KeyVisualPolicy.Qwerty.widened()
            else com.kingzcheung.xime.ui.keyboard.KeyVisualPolicy.Qwerty
            val effectivePolicy = if (seamless) basePolicy.copy(minGutter = 0f) else basePolicy
            val insetFloor = when {
                seamless -> 0f
                inputSettings.wideKeys -> minOf(8f, com.kingzcheung.xime.ui.keyboard.KeyVisualPolicy.WideKeysGutter)
                else -> 8f
            }
            val panelMetrics = com.kingzcheung.xime.ui.keyboard.keyboardGridMetrics(
                policy = effectivePolicy,
                availableWidthDp = screenWidthDp,
                availableHeightDp = portraitHeightDp,
                columns = 10f,
                rows = 4f,
                verticalInsetDp = if (seamless) 0f else 8f,
                allowShrink = false,
                horizontalInsetDp = insetFloor,
                applyGutter = true,
                widthFraction = 1f,
                growthSpacing = if (seamless) (0f to 0f) else com.kingzcheung.xime.settings.KeysConfigHelper.getKeyboardKeyConfig().spacingFor("number"),
            )
            val topSpace = if (seamless) 0f else panelMetrics.topSpaceDp
            val bottomSpace = if (seamless) 0f else panelMetrics.bottomSpaceDp
            val panelInnerW = (screenWidthDp - 2f * panelMetrics.gutterX).coerceAtLeast(1f)
            val panelInnerH = (portraitHeightDp - topSpace - bottomSpace - com.kingzcheung.xime.ui.keyboard.KeyboardGridBottomMargin.value).coerceAtLeast(1f)
            val resolved = com.kingzcheung.xime.ui.keyboard.resolveAlignedBottomRowWeights(
                bottom = bottomWeights,
                panelInnerWidthDp = panelInnerW,
                panelInnerHeightDp = panelInnerH,
                panelGutterDp = panelMetrics.gutterX,
                qwertyInnerWidthDp = panelInnerW,
                qwertyGutterDp = panelMetrics.gutterX,
                symbolVisible = true,
                numberVisible = true,
                commaVisible = hasComma,
                periodVisible = hasPeriod,
                languageVisible = bottomWeights.language > 0f,
                symbolAligned = symbolAligned,
                numberAligned = numberAligned,
                enterAligned = enterAligned,
                symbolScale = customStyle.widthScaleFor("symbol"),
                numberScale = customStyle.widthScaleFor("number"),
                commaScale = customStyle.widthScaleFor("comma"),
                periodScale = customStyle.widthScaleFor("period"),
                languageScale = customStyle.widthScaleFor("language"),
                enterScale = customStyle.widthScaleFor("enter"),
            )
            PreviewBottomRowWeights(
                symbol = resolved.symbol,
                number = resolved.number,
                comma = resolved.comma,
                space = resolved.space,
                period = resolved.period,
                language = resolved.language,
                enter = resolved.enter,
            )
        }
    }
}

@Composable
private fun PerKeyGeometryPanel(
    context: Context,
    keyId: String,
    label: String,
    customStyle: KeyCustomStyleConfig,
) {
    val geo = customStyle.rawGeometryFor(keyId)
    val widthScale = geo?.widthScale ?: 1.0f
    val insetDp = geo?.visualInsetDp ?: 0f
    val cornerDp = geo?.cornerRadiusDp
    val canAlignToPanel = keyId in setOf("enter", "symbol", "number") &&
        customStyle.geometryScope in setOf(null, KeyCustomStyleConfig.SCOPE_FOURTEEN, KeyCustomStyleConfig.SCOPE_CUSTOM)
    val splitEnabled = remember(context) { KeyboardInputPreferences.read(context).splitKeyboardEnabled }
    val aligned = geo?.alignToPanelColumn == true

    if (canAlignToPanel) {
        val alignSubtitle = when {
            splitEnabled -> "分体键盘模式下暂不启用，保持分体对称比例"
            keyId == "number" && !customStyle.isKeyHidden("symbol") ->
                "与数字/符号键盘底部键位宽度对齐（开启后将同时对齐 !@#，由空格自动让宽）"
            else -> "与数字/符号键盘底部对应键位宽度对齐（由空格自动让宽）"
        }
        StudioSwitchRow(
            title = "切换键盘保持对齐",
            subtitle = alignSubtitle,
            checked = aligned,
            enabled = !splitEnabled,
        ) { enabled ->
            var next = customStyle.withGeometry(keyId) { it.copy(alignToPanelColumn = enabled) }
            if (enabled && keyId == "number" && !customStyle.isKeyHidden("symbol")) {
                next = next.withGeometry("symbol") { it.copy(alignToPanelColumn = true) }
            }
            KeyCustomStyleStore.save(context, next)
        }
    }

    val widthSliderEnabled = !(canAlignToPanel && aligned && !splitEnabled)
    StudioSliderRow(
        title = "宽窄比例（同排其他键自动让宽）",
        valueLabel = if (!widthSliderEnabled) "已对齐" else "${"%.1f".format(widthScale)}x",
        value = widthScale.coerceIn(KeyCustomStyleConfig.MIN_WIDTH_SCALE, KeyCustomStyleConfig.MAX_WIDTH_SCALE),
        valueRange = KeyCustomStyleConfig.MIN_WIDTH_SCALE..KeyCustomStyleConfig.MAX_WIDTH_SCALE,
        steps = 13,
        enabled = widthSliderEnabled,
    ) { v ->
        KeyCustomStyleStore.save(context, customStyle.withGeometry(keyId) { it.copy(widthScale = v) })
    }

    StudioSliderRow(
        title = "单键视觉大小（内缩，不破坏触摸区与行高）",
        valueLabel = when {
            insetDp < 0f -> "饱满 (${"%.1f".format(insetDp)} dp)"
            insetDp > 0f -> "小巧 (+${"%.1f".format(insetDp)} dp)"
            else -> "默认"
        },
        value = insetDp.coerceIn(KeyCustomStyleConfig.MIN_INSET_DP, KeyCustomStyleConfig.MAX_INSET_DP),
        valueRange = KeyCustomStyleConfig.MIN_INSET_DP..KeyCustomStyleConfig.MAX_INSET_DP,
        steps = 18,
    ) { v ->
        KeyCustomStyleStore.save(context, customStyle.withGeometry(keyId) { it.copy(visualInsetDp = v) })
    }

    StudioSliderRow(
        title = "单键圆角弧度",
        valueLabel = if (cornerDp == null) "跟随全局" else "${cornerDp.roundToInt()} dp",
        value = (cornerDp ?: customStyle.globalCornerRadiusDp ?: 8f).coerceIn(
            KeyCustomStyleConfig.MIN_CORNER_DP,
            KeyCustomStyleConfig.MAX_CORNER_DP,
        ),
        valueRange = KeyCustomStyleConfig.MIN_CORNER_DP..KeyCustomStyleConfig.MAX_CORNER_DP,
        steps = 23,
    ) { v ->
        KeyCustomStyleStore.save(context, customStyle.withGeometry(keyId) { it.copy(cornerRadiusDp = v) })
    }

    val scopePrefix = customStyle.geometryScope?.takeIf { it.isNotBlank() }?.let { "$it:" }
    val hasAnyScopeGeo = customStyle.geometry.keys.any { k ->
        if (scopePrefix == null) ':' !in k else k.startsWith(scopePrefix)
    }
    var confirmClearScopeGeo by remember { mutableStateOf(false) }
    if (confirmClearScopeGeo) {
        AlertDialog(
            onDismissRequest = { confirmClearScopeGeo = false },
            title = { Text("重置当前形态全部单键尺寸？") },
            text = { Text("将清除当前键盘形态下所有单键的宽窄、内缩与独立圆角，恢复默认排布。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearScopeGeo = false
                    val nextGeo = customStyle.geometry.filterKeys { k ->
                        if (scopePrefix == null) ':' in k else !k.startsWith(scopePrefix)
                    }
                    KeyCustomStyleStore.save(context, customStyle.copy(geometry = nextGeo))
                }) { Text("全部重置") }
            },
            dismissButton = { TextButton(onClick = { confirmClearScopeGeo = false }) { Text("取消") } },
        )
    }
    if ((geo != null && !geo.isEmpty) || hasAnyScopeGeo) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (geo != null && !geo.isEmpty) {
                TextButton(onClick = {
                    KeyCustomStyleStore.save(context, customStyle.clearGeometry(keyId))
                }) { Text("恢复此键默认") }
            } else Spacer(Modifier.width(1.dp))
            if (hasAnyScopeGeo) {
                TextButton(onClick = { confirmClearScopeGeo = true }) {
                    Text("重置全部单键尺寸")
                }
            }
        }
    }
}

private data class KeySkinBrush(
    val sourceKeyId: String,
    val sourceLabel: String,
    val skin: com.kingzcheung.xime.settings.KeySkinOverride,
    val isDark: Boolean,
    val paintedCount: Int = 0,
)

@Composable
private fun FormatPainterBanner(
    brush: KeySkinBrush,
    onExit: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    "格式刷已开启：来自${brush.sourceLabel}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    "点击下方预览键盘上的任意按键即可快速复制皮肤（已刷 ${brush.paintedCount} 键）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                )
            }
            TextButton(onClick = onExit) { Text("退出") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PerKeySkinPanel(
    context: Context,
    keyId: String,
    label: String,
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    activeBrush: KeySkinBrush? = null,
    onToggleBrush: ((KeySkinBrush?) -> Unit)? = null,
) {
    val skin = customStyle.skinsFor(isDark)[keyId]
    val currentBg = skin?.bgColorArgb
    val currentAlpha = skin?.bgAlpha ?: 1.0f
    val currentImageAlpha = skin?.imageAlpha ?: customStyle.skinImages.keyImageAlpha
    val currentText = skin?.textColorArgb
    val currentImage = skin?.imageFile
    var skinColorTarget by rememberSaveable { mutableIntStateOf(0) } // 0: 按键背景 1: 按键文字 2: 单键贴图
    val scope = rememberCoroutineScope()
    var editingBmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var savingImg by remember { mutableStateOf(false) }
    val singleKeyImagePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.kingzcheung.xime.settings.StudioSkinImageManager.decodePreviewBitmap(context, uri)
            }
            res.onSuccess { bmp ->
                editingBmp?.recycle()
                editingBmp = bmp
            }.onFailure { err ->
                android.widget.Toast.makeText(context, err.message ?: "读取图片失败", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    val activeBmp = editingBmp
    if (activeBmp != null) {
        val cropTarget = when (keyId) {
            "space" -> SkinCropTarget.SPACE_KEY
            "enter" -> SkinCropTarget.ENTER_KEY
            else -> SkinCropTarget.SINGLE_KEY
        }
        StudioSkinEditorDialog(
            target = cropTarget,
            sourceBitmap = activeBmp,
            isDarkPreview = isDark,
            saving = savingImg,
            onDismiss = {
                editingBmp?.recycle()
                editingBmp = null
            },
            onConfirm = { scale, panX, panY, _ ->
                savingImg = true
                scope.launch {
                    val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.kingzcheung.xime.settings.StudioSkinImageManager.renderAndSaveCropped(
                            context = context,
                            source = activeBmp,
                            targetWidth = cropTarget.outputWidth,
                            targetHeight = cropTarget.outputHeight,
                            scale = scale,
                            panXFraction = panX,
                            panYFraction = panY,
                            prefix = "key_${keyId}",
                            preserveTransparency = true,
                        )
                    }
                    savingImg = false
                    saved.onSuccess { fileName ->
                        if (currentImage != null && currentImage != fileName) {
                            com.kingzcheung.xime.settings.StudioSkinImageManager.deleteFile(context, currentImage)
                        }
                        KeyCustomStyleStore.save(
                            context,
                            customStyle.withSkin(keyId, isDark) { it.copy(imageFile = fileName) },
                        )
                        android.widget.Toast.makeText(context, "已设置「$label」独立贴图", android.widget.Toast.LENGTH_SHORT).show()
                        editingBmp?.recycle()
                        editingBmp = null
                    }.onFailure { err ->
                        android.widget.Toast.makeText(context, err.message ?: "保存贴图失败", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            },
        )
    }

    Text(
        "当前编辑：${if (isDark) "深色模式" else "浅色模式"}下的「$label」独立皮肤（浅深色分开保存，支持自由调色与单键贴图）",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    // 格式刷与恢复此键置顶，便于调完单个按键后直接点选复制，无需滚动到底部
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (onToggleBrush != null) {
            val isBrushingThis = activeBrush != null && activeBrush.sourceKeyId == keyId && activeBrush.isDark == isDark
            if (isBrushingThis) {
                Button(onClick = { onToggleBrush(null) }) {
                    Text("退出格式刷（已刷 ${activeBrush!!.paintedCount} 键）")
                }
            } else {
                Button(
                    enabled = skin != null && !skin.isEmpty,
                    onClick = {
                        if (skin != null && !skin.isEmpty) {
                            onToggleBrush(KeySkinBrush(keyId, label, skin, isDark))
                        }
                    },
                ) { Text("格式刷（点选复制）") }
            }
        }
        if (skin != null && !skin.isEmpty) {
            TextButton(onClick = {
                KeyCustomStyleStore.save(
                    context,
                    customStyle.applySkinToKeys(listOf(keyId), isDark, null),
                )
            }) { Text("恢复此键皮肤") }
        }
    }
    val allCurrentSkins = customStyle.skinsFor(isDark)
    var confirmClearAllSkins by remember { mutableStateOf(false) }
    if (confirmClearAllSkins) {
        AlertDialog(
            onDismissRequest = { confirmClearAllSkins = false },
            title = { Text("清空当前${if (isDark) "深色" else "浅色"}全部单键皮肤？") },
            text = { Text("将清除全部单键自定义颜色、透明度与单键贴图，恢复为全局主题样式。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearAllSkins = false
                    val next = if (isDark) customStyle.copy(darkSkins = emptyMap())
                    else customStyle.copy(lightSkins = emptyMap())
                    KeyCustomStyleStore.save(context, next)
                }) { Text("清空全部") }
            },
            dismissButton = { TextButton(onClick = { confirmClearAllSkins = false }) { Text("取消") } },
        )
    }
    if (allCurrentSkins.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = { confirmClearAllSkins = true }) {
                Text("清空全部${if (isDark) "深色" else "浅色"}单键皮肤（${allCurrentSkins.size} 键）", style = MaterialTheme.typography.labelSmall)
            }
        }
    }

    val isMergedPair = keyId.length == 2 && keyId.all { it in 'a'..'z' || it == ';' }
    val leftLetterId = if (isMergedPair) keyId[0].toString() else null
    val rightLetterId = if (isMergedPair) keyId[1].toString() else null
    val leftLetterText = leftLetterId?.let { customStyle.skinsFor(isDark)[it]?.textColorArgb }
    val rightLetterText = rightLetterId?.let { customStyle.skinsFor(isDark)[it]?.textColorArgb }
    val hasAnyTextOverride = currentText != null || leftLetterText != null || rightLetterText != null

    ScrollableRowWithHint {
        SettingsChoiceChip(
            selected = skinColorTarget == 0,
            onClick = { skinColorTarget = 0 },
            label = { Text("按键背景色" + if (currentBg != null || skin?.bgAlpha != null) " *" else "") },
        )
        SettingsChoiceChip(
            selected = skinColorTarget == 1,
            onClick = { skinColorTarget = 1 },
            label = { Text("按键文字色" + if (hasAnyTextOverride) " *" else "") },
        )
        SettingsChoiceChip(
            selected = skinColorTarget == 2,
            onClick = { skinColorTarget = 2 },
            label = { Text("单键贴图" + if (currentImage != null) " *" else "") },
        )
    }

    if (skinColorTarget == 2) {
        SkinImageSlotRow(
            title = "「$label」独立图片贴图",
            subtitle = if (currentImage != null) "已设置单键贴图（优先于全局按键贴图）" else "未设置（点击选图并裁剪）",
            fileName = currentImage,
            onImport = {
                singleKeyImagePicker.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                    )
                )
            },
            onClear = {
                com.kingzcheung.xime.settings.StudioSkinImageManager.deleteFile(context, currentImage)
                KeyCustomStyleStore.save(context, customStyle.withSkin(keyId, isDark) { it.copy(imageFile = null) })
            },
        )
        StudioSliderRow(
            title = "单键贴图不透明度",
            valueLabel = "${(currentImageAlpha * 100f).roundToInt()}%",
            value = currentImageAlpha.coerceIn(0.1f, 1f),
            valueRange = 0.1f..1f,
            steps = 17,
        ) { v ->
            KeyCustomStyleStore.save(context, customStyle.withSkin(keyId, isDark) { it.copy(imageAlpha = v) })
        }
    } else if (skinColorTarget == 0) {
        val combinedBgArgb = currentBg?.let { rgb ->
            val a = (currentAlpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
            (a shl 24) or (rgb and 0x00FFFFFF)
        }
        val defaultBgArgb = if (isDark) 0xFF2E323A.toInt() else 0xFFFFFFFF.toInt()
        key(keyId, isDark) {
            StudioHsvaColorPicker(
                title = "「$label」背景色与不透明度",
                currentArgb = combinedBgArgb,
                fallbackArgb = defaultBgArgb,
                includeAlpha = true,
                onColorChange = { argb ->
                    val a = ((argb ushr 24) and 0xFF) / 255f
                    val opaqueRgb = (0xFF shl 24) or (argb and 0x00FFFFFF)
                    KeyCustomStyleStore.save(
                        context,
                        customStyle.withSkin(keyId, isDark) { it.copy(bgColorArgb = opaqueRgb, bgAlpha = a) },
                    )
                },
                onReset = {
                    KeyCustomStyleStore.save(
                        context,
                        customStyle.withSkin(keyId, isDark) { it.copy(bgColorArgb = null, bgAlpha = null) },
                    )
                },
            )
        }
    } else {
        val defaultTextArgb = if (isDark) 0xFFF5F5F5.toInt() else 0xFF1F1F1F.toInt()
        if (isMergedPair && leftLetterId != null && rightLetterId != null) {
            var mergedTextPart by rememberSaveable(keyId) {
                mutableIntStateOf(if (currentText == null && (leftLetterText != null || rightLetterText != null)) 1 else 0)
            }
            val leftChar = keyId[0].uppercaseChar()
            val rightChar = keyId[1].uppercaseChar()
            Text(
                "合并键支持字母双色：分别设置「$leftChar」与「$rightChar」的颜色即可左右异色（设置左右单色时自动清除整键单色覆盖）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ScrollableRowWithHint {
                SettingsChoiceChip(
                    selected = mergedTextPart == 0,
                    onClick = { mergedTextPart = 0 },
                    label = { Text("整键同色" + if (currentText != null) " *" else "") },
                )
                SettingsChoiceChip(
                    selected = mergedTextPart == 1,
                    onClick = { mergedTextPart = 1 },
                    label = { Text("左字母 $leftChar" + if (leftLetterText != null) " *" else "") },
                )
                SettingsChoiceChip(
                    selected = mergedTextPart == 2,
                    onClick = { mergedTextPart = 2 },
                    label = { Text("右字母 $rightChar" + if (rightLetterText != null) " *" else "") },
                )
            }
            val targetId = when (mergedTextPart) {
                1 -> leftLetterId
                2 -> rightLetterId
                else -> keyId
            }
            val targetTitle = when (mergedTextPart) {
                1 -> "左字母「$leftChar」文字色"
                2 -> "右字母「$rightChar」文字色"
                else -> "「$label」整键文字色（恢复默认即启用左右双色/高对比）"
            }
            val targetArgb = when (mergedTextPart) {
                1 -> leftLetterText
                2 -> rightLetterText
                else -> currentText
            }
            key(keyId, targetId, isDark) {
                StudioHsvaColorPicker(
                    title = targetTitle,
                    currentArgb = targetArgb,
                    fallbackArgb = defaultTextArgb,
                    includeAlpha = false,
                    onColorChange = { argb ->
                        val updated = if (mergedTextPart == 0) {
                            customStyle.withSkin(keyId, isDark) { it.copy(textColorArgb = argb) }
                        } else {
                            customStyle
                                .withSkin(keyId, isDark) { it.copy(textColorArgb = null) }
                                .withSkin(targetId, isDark) { it.copy(textColorArgb = argb) }
                        }
                        KeyCustomStyleStore.save(context, updated)
                    },
                    onReset = {
                        KeyCustomStyleStore.save(
                            context,
                            customStyle.withSkin(targetId, isDark) { it.copy(textColorArgb = null) },
                        )
                    },
                )
            }
        } else {
            key(keyId, isDark) {
                StudioHsvaColorPicker(
                    title = "「$label」文字色（恢复默认即自动高对比）",
                    currentArgb = currentText,
                    fallbackArgb = defaultTextArgb,
                    includeAlpha = false,
                    onColorChange = { argb ->
                        KeyCustomStyleStore.save(
                            context,
                            customStyle.withSkin(keyId, isDark) { it.copy(textColorArgb = argb) },
                        )
                    },
                    onReset = {
                        KeyCustomStyleStore.save(
                            context,
                            customStyle.withSkin(keyId, isDark) { it.copy(textColorArgb = null) },
                        )
                    },
                )
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (keyId.startsWith("numrow_")) {
            val numberRowKeys = rememberKeyboardInputPreferences().numberRowKeys()
            val allNumRowIds = (KeyCustomStyleConfig.ALL_NUMBER_ROW_IDS +
                numberRowKeys.mapIndexed { idx, s -> KeyCustomStyleConfig.numberRowKeyId(idx, s) }).distinct()
            OutlinedButton(
                enabled = skin != null && !skin.isEmpty,
                onClick = {
                    KeyCustomStyleStore.save(
                        context,
                        customStyle.applySkinToKeys(allNumRowIds, isDark, skin),
                    )
                },
            ) { Text("套用到整排数字行") }
        }
        OutlinedButton(
            enabled = skin != null && !skin.isEmpty,
            onClick = {
                KeyCustomStyleStore.save(
                    context,
                    customStyle.applySkinToKeys(KeyCustomStyleConfig.ALL_LETTER_IDS, isDark, skin),
                )
            },
        ) { Text("套用到全部字母键") }
        OutlinedButton(
            enabled = skin != null && !skin.isEmpty,
            onClick = {
                KeyCustomStyleStore.save(
                    context,
                    customStyle.applySkinToKeys(KeyCustomStyleConfig.ALL_FUNCTION_IDS, isDark, skin),
                )
            },
        ) { Text("套用到全部功能键") }
    }
}
