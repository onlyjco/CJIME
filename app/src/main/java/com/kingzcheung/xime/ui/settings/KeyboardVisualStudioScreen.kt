package com.kingzcheung.xime.ui.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.kingzcheung.xime.ui.keyboard.LocalUnifiedKeyOverlayHost
import com.kingzcheung.xime.ui.keyboard.UnifiedKeyOverlayHost
import com.kingzcheung.xime.ui.keyboard.drawKeyCapSkinImage
import com.kingzcheung.xime.ui.keyboard.registerUnifiedKeyOverlayHost
import com.kingzcheung.xime.ui.keyboard.rememberUnifiedKeyOverlayImage
import com.kingzcheung.xime.settings.FrostedGlassConfig
import com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig
import com.kingzcheung.xime.settings.LocalKeyCustomStyleDark
import com.kingzcheung.xime.ui.theme.keyboardBackground
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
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
import androidx.compose.ui.unit.LayoutDirection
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
import com.kingzcheung.xime.ui.theme.keyCapShape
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
import com.kingzcheung.xime.ui.keyboard.NineGridFrame
import com.kingzcheung.xime.ui.keyboard.QwertyBottomRowWeights
import com.kingzcheung.xime.ui.keyboard.resolveNineGridBottomRowWeights
import com.kingzcheung.xime.ui.keyboard.resolveNumberBottomRowWeights
import com.kingzcheung.xime.ui.keyboard.resolveSymbolBottomRowWeights
import com.kingzcheung.xime.ui.keyboard.SYLLABLE_SEPARATOR
import com.kingzcheung.xime.ui.keyboard.SideSymbolTarget
import com.kingzcheung.xime.ui.keyboard.SpaceHoldAction
import com.kingzcheung.xime.ui.keyboard.SymbolInputMode
import com.kingzcheung.xime.ui.keyboard.fourteenHomeRowLastKeyToEdge
import com.kingzcheung.xime.ui.keyboard.isStandardNineKeyRow1
import com.kingzcheung.xime.ui.keyboard.letterKeySpan
import com.kingzcheung.xime.ui.keyboard.letterKeyboardFrame
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.rememberSwipeHintsEnabled
import com.kingzcheung.xime.ui.keyboard.spacePunctuationKeys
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
internal fun PreeditDisplayLocationPanel(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
) {
    val showPreview = inputSettings.showPreeditPreview
    val showOnExpanded = inputSettings.showPreeditOnExpandedCandidates
    val location = inputSettings.inputTextLocation
    val style = inputSettings.preeditStyle

    Text(
        "编码显示位置",
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier
            .settingsSearchAnchor("编码显示", bleed = 6.dp, bleedVertical = 4.dp)
            .settingsSearchAnchor("显示编码预览", bleed = 6.dp, bleedVertical = 4.dp),
    )
    ScrollableRowWithHint {
        SettingsChoiceChip(
            selected = showPreview && location == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR,
            onClick = {
                SettingsPreferences.setShowPreeditPreview(context, true)
                SettingsPreferences.setInputTextLocation(context, SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR)
            },
            label = { Text("显示在候选栏", maxLines = 1) },
        )
        SettingsChoiceChip(
            selected = showPreview && location == SettingsPreferences.INPUT_TEXT_INPUT_BOX,
            onClick = {
                SettingsPreferences.setShowPreeditPreview(context, true)
                SettingsPreferences.setInputTextLocation(context, SettingsPreferences.INPUT_TEXT_INPUT_BOX)
            },
            label = { Text("显示在输入框", maxLines = 1) },
        )
        SettingsChoiceChip(
            selected = !showPreview && showOnExpanded,
            onClick = {
                SettingsPreferences.setShowPreeditPreview(context, false)
                SettingsPreferences.setShowPreeditOnExpandedCandidates(context, true)
            },
            label = { Text("仅展开候选时显示", maxLines = 1) },
            modifier = Modifier.settingsSearchAnchor("展开候选时显示编码", bleed = 4.dp, bleedVertical = 2.dp),
        )
        SettingsChoiceChip(
            selected = !showPreview && !showOnExpanded,
            onClick = {
                SettingsPreferences.setShowPreeditPreview(context, false)
                SettingsPreferences.setShowPreeditOnExpandedCandidates(context, false)
            },
            label = { Text("关闭", maxLines = 1) },
        )
    }

    if (!showPreview) {
        Text(
            text = if (showOnExpanded) {
                "打字时输入框与候选栏均隐藏编码，展开更多候选时显示编码并支持点按修改读音。"
            } else {
                "已关闭编码预览，打字时输入框与候选栏均仅显示候选词。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else if (location == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR) {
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
    onEditDarkChange: ((Boolean) -> Unit)? = null,
) {
    val style = inputSettings.preeditStyle
    if (style == SettingsPreferences.PREEDIT_STYLE_LINE) {
        StudioPreeditInlineLinePanel(
            context = context,
            scheme = scheme,
            isDark = isDark,
            customStyle = customStyle,
            onEditDarkChange = onEditDarkChange,
        )
    } else {
        StudioPreeditCustomizationPanel(
            context = context,
            activePreeditMode = style,
            scheme = scheme,
            isDark = isDark,
            customStyle = customStyle,
            defaultFloatingOpacity = inputSettings.preeditBubbleOpacity,
            onEditDarkChange = onEditDarkChange,
        )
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
    val assocExpandCancel = remember(tick) { SettingsPreferences.isAssociationExpandAsCancel(context) }
    val commentMode = remember(tick) { SettingsPreferences.candidateCommentMode(context) }
    val commentContent = remember(tick) { SettingsPreferences.candidateCommentContent(context) }
    val diffHighlight = remember(tick) { SettingsPreferences.showCandidateDiffHighlight(context) }
    val showCorrectionMarks = remember(tick) { SettingsPreferences.showCorrectionMarks(context) }
    val pressPrefs = remember(context) { SettingsPreferences.getPrefsPublic(context) }
    var pressHighlight by remember(tick) {
        mutableStateOf(pressPrefs.getBoolean(SettingsPreferences.KEY_CANDIDATE_PRESS_HIGHLIGHT, false))
    }

    val typo = customStyle.typography
    val candWeight = typo.candidateTextWeight
    val commentScale = typo.commentTextScale ?: 1f

    if (textSize != 18 || pageSize != SettingsPreferences.DEFAULT_PAGE_SIZE || candWeight != null || typo.commentTextScale != null || typo.candidateTextScale != null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = {
                SettingsPreferences.setCandidateTextSize(context, 18)
                SettingsPreferences.setPageSize(context, SettingsPreferences.DEFAULT_PAGE_SIZE)
                if (candWeight != null || typo.commentTextScale != null || typo.candidateTextScale != null) {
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
        value = textSize.toFloat().coerceIn(14f, 26f),
        valueRange = 14f..26f,
        steps = 11,
        onReset = if (textSize != 18) ({ SettingsPreferences.setCandidateTextSize(context, 18) }) else null,
    ) { SettingsPreferences.setCandidateTextSize(context, it.roundToInt()) }

    StudioSliderRow(
        title = "候选词字重",
        valueLabel = if (candWeight == null) "默认（400）" else "$candWeight",
        value = (candWeight ?: 400).toFloat().coerceIn(100f, 900f),
        valueRange = 100f..900f,
        steps = 7,
        onReset = if (candWeight != null) ({
            KeyCustomStyleStore.save(context, customStyle.withTypography { it.copy(candidateTextWeight = null) })
        }) else null,
    ) { v ->
        val snapped = ((v / 100f).roundToInt() * 100).coerceIn(100, 900)
        KeyCustomStyleStore.save(
            context,
            customStyle.withTypography { it.copy(candidateTextWeight = snapped.takeUnless { w -> w == 400 }) },
        )
    }

    StudioSliderRow(
        title = "横向候选初始词数",
        valueLabel = "$pageSize 个",
        value = pageSize.toFloat().coerceIn(5f, 30f),
        valueRange = 5f..30f,
        steps = 24,
        searchAliases = listOf("每页候选词数"),
        onReset = if (pageSize != SettingsPreferences.DEFAULT_PAGE_SIZE) ({
            SettingsPreferences.setPageSize(context, SettingsPreferences.DEFAULT_PAGE_SIZE)
        }) else null,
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
    StudioSwitchRow("联想时展开键改为取消联想", "处于联想状态时，右上角展开按钮改为关闭联想", assocExpandCancel) {
        SettingsPreferences.setAssociationExpandAsCancel(context, it)
    }
    StudioSwitchRow("候选差异字高亮", "长句替代候选需与首选等长且仅差 1 到 2 字时高亮标出差异字，方便快速扫读", diffHighlight) {
        SettingsPreferences.setShowCandidateDiffHighlight(context, it)
    }
    StudioSwitchRow(
        "显示纠错标记",
        "仅控制纠错候选旁的改正读音（改动字母标红），不影响编码行内标红",
        showCorrectionMarks,
    ) {
        SettingsPreferences.setShowCorrectionMarks(context, it)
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
                    com.kingzcheung.xime.rime.AuxCodeComments.prepare(context)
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
                    com.kingzcheung.xime.rime.AuxCodeComments.prepare(context)
                },
                label = { Text("显示中英释义", maxLines = 1) },
            )
            SettingsChoiceChip(
                selected = commentContent == CandidateCommentContent.AUX_CODE,
                onClick = {
                    if (commentMode == CandidateCommentMode.AUTO) {
                        SettingsPreferences.setCandidateCommentMode(context, CandidateCommentMode.SHOW)
                    }
                    SettingsPreferences.setCandidateCommentContent(context, CandidateCommentContent.AUX_CODE)
                    com.kingzcheung.xime.gloss.CandidateGlossary.prepare(context)
                    com.kingzcheung.xime.rime.AuxCodeComments.prepare(context)
                },
                label = { Text("显示辅助码", maxLines = 1) },
            )
        }
        if (commentContent == CandidateCommentContent.GLOSS) {
            GlossDictionaryStatus(glossDownloadRequest)
        } else if (commentContent == CandidateCommentContent.AUX_CODE &&
            com.kingzcheung.xime.settings.SpellingPatches.selectedAuxCode(context) == null
        ) {
            Text(
                text = "当前未选择辅助码表，将保留方案原注释；可在「语言与方案 › 双拼方案 › 辅助码」选择内置码表或导入外部 .txt 码表。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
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
            onReset = if (typo.commentTextScale != null) ({
                KeyCustomStyleStore.save(context, customStyle.withTypography { it.copy(commentTextScale = null) })
            }) else null,
        ) { v ->
            KeyCustomStyleStore.save(context, customStyle.withTypography { it.copy(commentTextScale = v) })
        }
        Text(
            text = when (commentContent) {
                CandidateCommentContent.GLOSS ->
                    "拼音显示英文释义（英文候选显示中文），手写与拆字自动显示读音，笔画保持原样。"
                CandidateCommentContent.AUX_CODE ->
                    "仅对 1～3 字纯汉字词显示所选辅助码（支持内置与导入码表，优先于纠错提示）；4 字以上长句不标，未选码表时保留方案原注释。"
                CandidateCommentContent.PINYIN ->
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
            PaletteColorSlot.TOOLBAR_ICON,
            PaletteColorSlot.CLIPBOARD_CAPSULE_BG,
            PaletteColorSlot.CLIPBOARD_CAPSULE_TEXT,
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
) {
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

    StudioSwitchRow(
        title = "深浅色共用一套自定义皮肤",
        subtitle = if (customStyle.shareLightDarkSkin) {
            "已开启：深浅模式共用当前这套调色、单键皮肤、整图覆盖与背景图（基础配色仍随上方模式切换）"
        } else {
            "开启后浅色与深色模式共用当前这套调色、单键皮肤、整图覆盖与背景图；关闭则深浅分开保存"
        },
        checked = customStyle.shareLightDarkSkin,
    ) { shared ->
        KeyCustomStyleStore.save(context, customStyle.withShareLightDarkSkin(shared, isDark))
        KeyboardThemes.reload(context)
        onThemeChanged()
    }

    Text("配色主题", style = MaterialTheme.typography.labelLarge, modifier = Modifier.settingsSearchAnchor("配色方案", bleed = 6.dp, bleedVertical = 4.dp))
    if (!customStyle.rawPaletteFor(isDark).isEmpty) {
        Text(
            "当前${if (isDark) "深色" else "浅色"}模式已启用自由调色覆盖，切换内置配色不会清除个人调色（可在下方「自由调色」中调整或清空）。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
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
                            .then(
                                if (t.keyboardBackground?.type == "gradient") {
                                    Modifier.keyboardBackground(
                                        t.keyboardBackground,
                                        isDark,
                                        swatchBg,
                                        frostedGlass = FrostedGlassConfig(enabled = false),
                                    )
                                } else Modifier.background(swatchBg),
                            )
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
    if (keyShape == KeyShape.BORDERLESS || keyShape == KeyShape.DIVIDER_GRID) {
        Text(
            "提示：当前按键形状为「${keyShape.title}」，视觉样式与液态玻璃仅在独立键帽形态下生效。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
        26 -> "胶囊"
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
            10 to "圆角矩形 8dp",
            14 to "大圆角 12dp",
            26 to "胶囊",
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

    val rawShadowEnabled = remember(tick) {
        com.kingzcheung.xime.settings.KeysConfigHelper.getKeyboardShadow().enabled
    }
    val effectiveShadowEnabled = customStyle.resolveKeyShadowEnabled(rawShadowEnabled)
    StudioSwitchRow(
        title = "按键阴影",
        subtitle = "在按键底部绘制 1dp 阴影；无框、分割框或玻璃效果下自动关闭",
        checked = effectiveShadowEnabled,
        searchAliases = listOf("阴影", "去除阴影", "去掉阴影", "投影", "扁平", "边界颜色"),
    ) { enabled ->
        val override = if (enabled == rawShadowEnabled) null else enabled
        KeyCustomStyleStore.save(context, customStyle.withKeyShadowEnabled(override))
        onThemeChanged()
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    var showGlassFineTune by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(SettingsSearchFocus.request, glassConfig.enabled) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        if (glassConfig.enabled && "透明度与模糊" in keys) {
            showGlassFineTune = true
        }
    }
    StudioSwitchRow("玻璃效果", "开启磨砂通透与窗口模糊特效（默认尊重自定义透明皮肤）", glassConfig.enabled) { enabled ->
        FrostedGlassPreferences.saveProfiles(context, glassProfiles.withEnabled(enabled))
        if (!enabled) {
            SettingsPreferences.setGlassLiquid(context, false)
            showGlassFineTune = false
        }
        onThemeChanged()
    }
    if (glassConfig.enabled) {
        StudioSwitchRow("液态玻璃", "按键边缘亮边，按住时变亮（开启后由液态玻璃接管键帽材质，不与视觉样式叠加）", liquid) { enabled ->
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
        StudioSwitchRow(
            "候选与图标防遮挡光晕",
            "纯透明玻璃下为候选词与图标垫柔光托底；使用自定义背景图时自动关闭",
            glassConfig.textHaloEnabled,
        ) { enabled ->
            FrostedGlassPreferences.saveProfiles(context, glassProfiles.withTextHaloEnabled(enabled))
            onThemeChanged()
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
    val isLandscapeNow = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val heightDp = remember(tick) { SettingsPreferences.getKeyboardHeightDp(context, isLandscape = false) }
    val floating = remember(tick, isLandscapeNow) { SettingsPreferences.isFloatingMode(context, isLandscape = isLandscapeNow) }
    val roundedBottom = remember(tick) { SettingsPreferences.roundedKeyboardBottom(context) }

    StudioSliderRow(
        title = "竖屏固定键盘高度",
        valueLabel = if (heightDp <= 0) "自动默认" else "$heightDp dp",
        value = (if (heightDp <= 0) 260 else heightDp).toFloat().coerceIn(180f, 380f),
        valueRange = 180f..380f,
        steps = 39,
        onReset = if (heightDp > 0) ({ SettingsPreferences.setKeyboardHeightDp(context, 0, isLandscape = false) }) else null,
    ) { SettingsPreferences.setKeyboardHeightDp(context, (it / 5f).roundToInt() * 5, isLandscape = false) }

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
            onReset = if (rowId in customStyle.rowHeightWeights && kotlin.math.abs(cur - 1f) > 0.005f) ({
                KeyCustomStyleStore.save(context, customStyle.withRowHeight(rowId, 1f))
            }) else null,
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
    StudioSwitchRow("悬浮键盘模式", "卡片式悬浮显示，可自由拖动（按当前横竖屏独立记忆）", floating) {
        SettingsPreferences.setFloatingMode(context, it, isLandscape = isLandscapeNow)
    }
    StudioSwitchRow(
        "锁定悬浮键盘位置和大小",
        "锁定后不能移动或缩放，长按底部横条可解锁",
        floatingLocked,
    ) {
        SettingsPreferences.setFloatingGeometryLocked(context, it)
    }
    StudioSwitchRow("底部圆角与透明导航栏", "底部圆角并使系统导航栏透明", roundedBottom) {
        SettingsPreferences.setRoundedKeyboardBottom(context, it)
    }
    StudioSwitchRow("加宽按键", "缩小左右边距和横向键缝，键帽更宽", inputSettings.wideKeys) {
        SettingsPreferences.setWideKeysEnabled(context, it)
    }
    StudioSwitchRow("分体键盘", "26/14 键左右分栏，固定中文九键拆分为数字与九宫格两半（屏宽 ≥ 600dp）", inputSettings.splitKeyboardEnabled) {
        SettingsPreferences.setSplitKeyboardEnabled(context, it)
    }
    if (inputSettings.splitKeyboardEnabled) {
        StudioSwitchRow(
            "分体右半边补充 G、V 键",
            "右半中排与底排补齐 G、V 键，三排左右对称对齐",
            inputSettings.splitRightG,
            searchAliases = listOf("右半边也放 G 键", "分体右半边补充 G 键", "右半边补充 V 键"),
        ) {
            SettingsPreferences.setSplitRightGEnabled(context, it)
        }
    }
    StudioSwitchRow("填满键盘中缝与两侧空白", "用键盘底色填满分体中缝及窄键盘两侧镂空区域", inputSettings.fillBlankAreas, searchAliases = listOf("填满分体中缝与两侧空白", "填满留空处")) {
        SettingsPreferences.setKeyboardBlankFilled(context, it)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VisualEffectsOnlyPanel(context: Context, tick: Int, inputSettings: KeyboardInputPreferences) {
    val prefs = remember(context) { SettingsPreferences.getPrefsPublic(context) }
    val glowOn = remember(tick) { KeyEffectPreferences.glowEnabled(prefs) }
    val animOn = remember(tick) { KeyEffectPreferences.animationEnabled(prefs) }
    val gapLight = remember(tick) { com.kingzcheung.xime.settings.KeyGapLightPreferences.read(prefs) }
    val keyShape = remember(tick) { SettingsPreferences.getKeyShape(context) }
    val systemAnimatorDisabled = remember(tick) {
        runCatching {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) <= 0f
        }.getOrDefault(false)
    }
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
        if (keyShape.isSeamless) {
            Text(
                "提示：当前按键形状为「${keyShape.title}」，键帽之间无可见缝隙，键缝动效不会显示。切回独立键帽形态即可生效。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (systemAnimatorDisabled) {
            Text(
                "提示：系统已关闭「动画程序时长缩放」或开启了「移除动画」，键缝动效会自动停用。恢复系统动画后即可显示。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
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
    val lowest = minOf(-40, adjustDp.coerceAtLeast(-80))
    val highest = 80
    val value = adjustDp.coerceIn(lowest, highest)
    var sliderDp by remember(value) { mutableStateOf(value.toFloat()) }
    val displayDp = ((sliderDp / 2f).roundToInt() * 2).coerceIn(lowest, highest)
    val headerLabel = when {
        displayDp == 0 -> "底部留白：0 dp（贴底）"
        displayDp > 0 -> "底部留白：+$displayDp dp"
        else -> "向下微调：$displayDp dp"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .settingsSearchAnchor("底部位置", bleed = 6.dp, bleedVertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("底部位置", style = MaterialTheme.typography.titleSmall)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SettingsPreferences.KeyboardBottomPosition.entries.forEach { option ->
                val selected = bottomPosition == option
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)) else null,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .testTag("bottom-position:${option.name}")
                        .semantics { contentDescription = option.label }
                        .clickable { SettingsPreferences.setKeyboardBottomPosition(context, option) },
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Text(
            text = bottomPosition.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .settingsSearchAnchor("底部留白校准", bleed = 6.dp, bleedVertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(headerLabel, style = MaterialTheme.typography.titleSmall)
            TextButton(
                onClick = {
                    sliderDp = 0f
                    SettingsPreferences.resetKeyboardBottomCalibration(context)
                },
                enabled = bottomPosition != SettingsPreferences.KeyboardBottomPosition.AUTO || adjustDp != 0,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) { Text("重置") }
        }
        Text(
            "抬高键盘方便大拇指打字；若底部空隙偏大可往负值微调",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val totalSpan = (highest - lowest).coerceAtLeast(2)
        Slider(
            value = sliderDp.coerceIn(lowest.toFloat(), highest.toFloat()),
            onValueChange = { raw ->
                val snapped = ((raw / 2f).roundToInt() * 2).coerceIn(lowest, highest)
                sliderDp = snapped.toFloat()
                if (snapped != value) {
                    SettingsPreferences.setKeyboardBottomAdjustmentDp(context, snapped)
                }
            },
            valueRange = lowest.toFloat()..highest.toFloat(),
            steps = (totalSpan / 2 - 1).coerceAtLeast(0),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("bottom-calibration-slider"),
        )
        val ticks = buildList {
            add(Triple(lowest, "$lowest", null as String?))
            add(Triple(0, "0 贴底", null))
            if (systemHeightDp in 12..(highest - 14)) {
                add(Triple(systemHeightDp, "系统($systemHeightDp)", "bottom-calibration-system-height"))
            }
            add(Triple(highest, "+$highest", null))
        }
        BottomSliderTickAxis(
            ticks = ticks,
            minDp = lowest,
            maxDp = highest,
            currentDp = displayDp,
            onSelectDp = { target ->
                sliderDp = target.toFloat()
                SettingsPreferences.setKeyboardBottomAdjustmentDp(context, target)
            },
        )
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    StudioSwitchRow(
        "底部留白快捷按钮",
        "留白足够高时在左右两侧显示快捷按钮（支持工具栏常用功能）",
        inputSettings.bottomLiftActions,
    ) {
        KeyboardInputPreferences.update(context) { copy(bottomLiftActions = it) }
    }
    if (inputSettings.bottomLiftActions && displayDp < 24) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "当前留白不足，抬高到 24 dp 以上才会显示左右按钮",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        sliderDp = 28f
                        SettingsPreferences.setKeyboardBottomAdjustmentDp(context, 28)
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) { Text("设为 28 dp") }
            }
        }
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
                    onClick = { KeyboardInputPreferences.update(context) { copy(bottomLiftLeftAction = act) } },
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
                    onClick = { KeyboardInputPreferences.update(context) { copy(bottomLiftRightAction = act) } },
                    leadingIcon = { Icon(actIcon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(act.label, maxLines = 1) },
                )
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Text(
        "底部留白区自定义背景色（滑块）",
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.settingsSearchAnchor("底部留白区自定义背景色", bleed = 6.dp, bleedVertical = 4.dp),
    )
    StudioFullColorPalettePanel(
        context = context,
        scheme = scheme,
        isDark = isDark,
        customStyle = customStyle,
        slots = listOf(PaletteColorSlot.BOTTOM_BAR_BG, PaletteColorSlot.KEYBOARD_BG),
        initialSlot = PaletteColorSlot.BOTTOM_BAR_BG,
    )
}

@Composable
private fun BottomSliderTickAxis(
    ticks: List<Triple<Int, String, String?>>,
    minDp: Int,
    maxDp: Int,
    currentDp: Int,
    onSelectDp: (Int) -> Unit,
) {
    val span = (maxDp - minDp).coerceAtLeast(1).toFloat()
    val thumbInset = 10.dp
    androidx.compose.ui.layout.Layout(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 0.dp, bottom = 2.dp),
        content = {
            ticks.forEach { (dpValue, label, tag) ->
                val active = currentDp == dpValue
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .then(if (tag != null) Modifier.testTag(tag) else Modifier)
                        .clickable { onSelectDp(dpValue) }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(1.5.dp)
                            .height(5.dp)
                            .background(
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                            ),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val width = constraints.maxWidth
        val height = placeables.maxOfOrNull { it.height } ?: 0
        val insetPx = thumbInset.roundToPx()
        val trackWidth = (width - insetPx * 2).coerceAtLeast(1)
        layout(width, height) {
            placeables.forEachIndexed { idx, placeable ->
                val dpValue = ticks[idx].first
                val fraction = ((dpValue - minDp) / span).coerceIn(0f, 1f)
                val centerX = insetPx + (trackWidth * fraction).roundToInt()
                val x = when {
                    idx == 0 -> 0
                    idx == placeables.lastIndex -> (width - placeable.width).coerceAtLeast(0)
                    else -> (centerX - placeable.width / 2).coerceIn(0, (width - placeable.width).coerceAtLeast(0))
                }
                placeable.placeRelative(x, 0)
            }
        }
    }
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
    // 26 键页始终运行在无作用域（null）模式，避免任何外部传入带作用域配置导致隐藏/皮肤串写。
    val customStyle = customStyle.withGeometryScope(null)
    val scope = rememberCoroutineScope()
    var english by rememberSaveable { mutableStateOf(false) }
    val variant = CornerVariant.of(inputSettings.numberRow, hintsUp, hintsDown)
    var selectedLetter by rememberSaveable { mutableStateOf<String?>("a") }
    var selectedFn by rememberSaveable { mutableStateOf<String?>(null) }
    /** 0 = 符号/功能, 1 = 尺寸与圆角, 2 = 单键皮肤, 3 = 单键音效 */
    var keySubTab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        when {
            "隐藏「!@# 符号」键" in keys || "按住此键当 Ctrl 快捷键" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.SYMBOL.name; keySubTab = 0
            }
            "隐藏「123 数字」键" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.NUMBER.name; keySubTab = 0
            }
            "隐藏「语言键」" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.LANGUAGE.name; keySubTab = 0
            }
            "空格左侧逗号键" in keys || "隐藏「，」逗号键" in keys || "空格两侧的标点" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.COMMA.name; keySubTab = 0
            }
            "空格右侧句号键" in keys || "隐藏「。」句号键" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.PERIOD.name; keySubTab = 0
            }
            "第二排两侧留白" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.ROW2_LEFT_GAP.name; keySubTab = 0
            }
            "显示空格小符号 (␣)" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.SPACE.name; keySubTab = 2
            }
            "显示删除图标 (⌫)" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.DELETE.name; keySubTab = 2
            }
            "自定义符号键文字" in keys || "自定义符号/数字键文字" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.SYMBOL.name; keySubTab = 2
            }
            "自定义数字键文字" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.NUMBER.name; keySubTab = 2
            }
            "删除键上下滑动作" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.DELETE.name; keySubTab = 0
            }
            "回车键上下滑动作" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.ENTER.name; keySubTab = 0
            }
            "符号键松手打开符号的时限" in keys -> {
                selectedLetter = null; selectedFn = KeyFunctionTarget.SYMBOL.name; keySubTab = 0
            }
            "单键宽窄与内缩圆角" in keys -> {
                keySubTab = 1
            }
            "单键皮肤" in keys -> {
                keySubTab = 2
            }
            "单键音效" in keys -> {
                keySubTab = 3
            }
        }
    }
    var syncRev by remember { mutableIntStateOf(0) }
    var values by remember(english, variant, syncRev) {
        mutableStateOf(KeysConfigHelper.qwertySymbolEditorValues(context, english, variant))
    }
    var originalOverrides by remember(english, variant, syncRev) {
        mutableStateOf(QwertySwipeSymbols.load(context, english, variant))
    }
    var originalValues by remember(english, variant, syncRev) {
        mutableStateOf(values)
    }
    var swipes by remember(english, variant, syncRev) {
        mutableStateOf(LetterSwipeBindings.load(context, english))
    }
    var followOverrides by remember(english, variant, syncRev) {
        mutableStateOf(QwertySwipeSymbols.loadFollows(context, english, variant))
    }
    var bottomPunctOverrides by remember(english, variant, syncRev) {
        mutableStateOf(QwertySwipeSymbols.loadBottomPunctuation(context, english))
    }
    var statusMsg by remember { mutableStateOf("") }
    var englishFollowZh by remember(tick, syncRev) {
        mutableStateOf(QwertySwipeSymbols.isEnglishFollowChinese(context))
    }
    var showSyncDialog by remember { mutableStateOf(false) }
    val persistMutex = remember { Mutex() }
    val latestEnglish by rememberUpdatedState(english)
    val latestVariant by rememberUpdatedState(variant)
    val latestScopeSyncRev by rememberUpdatedState(syncRev)

    fun persistLetter(
        nextValues: Map<String, String>,
        nextSwipes: Map<String, String> = swipes,
        nextFollows: Map<String, Boolean> = followOverrides,
        notice: String = "已保存",
        removedOverrideKeys: Set<String> = emptySet(),
    ) {
        // 相对「本次点击前的界面值 values」计算增量补丁，确保慢 IO 下 A->B->A 连续保存也能按序写回 A。
        val targetEnglish = english
        val targetVariant = variant
        val targetSyncRev = syncRev
        val prevValues = values
        val addedOrUpdated = nextValues.filter { (k, v) -> prevValues[k] != v }
        val targetSwipes = nextSwipes.toMap()
        val targetFollows = nextFollows.toMap()
        values = nextValues
        swipes = targetSwipes
        followOverrides = targetFollows
        scope.launch {
            val savedSnapshot = runCatching {
                persistMutex.withLock {
                    withContext(Dispatchers.IO) {
                        val latestPersisted = QwertySwipeSymbols.load(context, targetEnglish, targetVariant)
                        val merged = (latestPersisted - removedOverrideKeys) + addedOrUpdated
                        QwertySwipeSymbols.save(context, targetEnglish, merged, targetSwipes, targetVariant, targetFollows)
                        merged
                    }
                }
            }
            val sameScope = latestEnglish == targetEnglish &&
                latestVariant == targetVariant &&
                latestScopeSyncRev == targetSyncRev
            savedSnapshot.onSuccess { merged ->
                if (sameScope) {
                    originalOverrides = merged
                    originalValues = nextValues
                    statusMsg = notice
                }
            }.onFailure { err ->
                if (sameScope) {
                    statusMsg = "保存失败（已保留未保存内容，请重试）：${err.message}"
                }
            }
        }
    }

    // 语言切换 + 结构并行开关条
    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(selected = !english, onClick = { english = false }, label = { Text("中文 26 键") })
        SettingsChoiceChip(selected = english, onClick = { english = true }, label = { Text("英文 26 键") })
        SettingsChoiceChip(
            selected = inputSettings.numberRow,
            onClick = { SettingsPreferences.setNumberRowEnabled(context, !inputSettings.numberRow) },
            label = { Text("数字行") },
            modifier = Modifier.settingsSearchAnchor("数字行", bleed = 4.dp, bleedVertical = 4.dp),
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
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKey(targetStyleId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, customStyle.geometryScope, targetStyleId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetStyleId, aBrush, forcePaint)
        }
    }
    fun paintOrSelect(targetStyleId: String, onSelect: () -> Unit) {
        if (skinBrush != null || soundBrush != null) applyBrushKey(targetStyleId, null) else onSelect()
    }

    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }
    var selectedNumRowIndex by rememberSaveable { mutableIntStateOf(0) }
    var selectedNumRowId by rememberSaveable { mutableStateOf("numrow_1") }
    var selectedNumRowLabel by rememberSaveable { mutableStateOf("1") }

    // 26 键完整交互示意图
    val qwertyUnifiedHost = remember { UnifiedKeyOverlayHost() }
    val qwertyUnifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark)
    val qwertyUnifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val qwertyBodyMetrics = rememberStudioKeyBodyMetrics(context, inputSettings)
    val qwertyRowHeights = remember(qwertyBodyMetrics, customStyle) {
        qwertyBodyMetrics.previewRowHeightsIntDp(customStyle)
    }
    val qwertyBottomWeights = remember(qwertyBodyMetrics, customStyle, inputSettings) {
        resolveStudioBottomRowWeights(
            bodyMetrics = qwertyBodyMetrics,
            bottomWeights = QwertyBottomRowWeights.Standard,
            customStyle = customStyle,
            inputSettings = inputSettings,
        )
    }
    StudioBrushKeyboardHost(qwertyUnifiedHost, customStyle, isDark, skinBrush, soundBrush, { id, paint -> applyBrushKey(id, paint) }) {
    Column(
        modifier = Modifier.registerUnifiedKeyOverlayHost(qwertyUnifiedHost),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (inputSettings.numberRow) {
            StudioNumberRowPreview(
                keys = inputSettings.numberRowKeys(),
                slotConfigs = inputSettings.numberRowSlotConfigs,
                selectedIndex = if (activeFn == KeyFunctionTarget.NUMBER_ROW) selectedNumRowIndex else null,
                cornerHintOpacity = inputSettings.cornerHintOpacity,
                shortcutActionShowIcons = inputSettings.shortcutActionShowIcons,
                customStyle = customStyle,
                isDark = isDark,
                onKeyClick = { idx, styleId, label ->
                    paintOrSelect(styleId) {
                        selectedLetter = null
                        selectedFn = KeyFunctionTarget.NUMBER_ROW.name
                        selectedNumRowIndex = idx
                        selectedNumRowId = styleId
                        selectedNumRowLabel = label
                    }
                },
                onAddClick = {
                    val addedIdx = com.kingzcheung.xime.settings.NumberRowBindings.addSlot(context)
                    val (updatedKeys, updatedConfigs) = com.kingzcheung.xime.settings.NumberRowBindings.loadSlots(context)
                    val raw = updatedKeys.getOrNull(addedIdx).orEmpty()
                    val cfg = updatedConfigs.getOrNull(addedIdx) ?: com.kingzcheung.xime.settings.NumberRowSlotConfig()
                    val styleId = KeyCustomStyleConfig.numberRowKeyId(addedIdx, raw)
                    val label = com.kingzcheung.xime.settings.NumberRowBindings.resolvedTapDisplayLabel(raw, cfg)
                    selectedLetter = null
                    selectedFn = KeyFunctionTarget.NUMBER_ROW.name
                    selectedNumRowIndex = addedIdx
                    selectedNumRowId = styleId
                    selectedNumRowLabel = label
                },
            )
        }

        val rows = QwertySwipeSymbols.rows.map { r -> r.map(Char::toString) }
        val defaultKeyBg = studioPreviewKeyBg(customStyle, isDark, special = false, styleKeyId = null, fallback = MaterialTheme.colorScheme.surfaceVariant)
        val defaultKeyText = studioPreviewKeyText(customStyle, isDark, special = false, fallback = MaterialTheme.colorScheme.onSurfaceVariant)
        val defaultSpecialBg = studioPreviewKeyBg(customStyle, isDark, special = true, styleKeyId = null, fallback = MaterialTheme.colorScheme.surfaceContainerHighest)

        rows.forEachIndexed { rowIdx, row ->
            val rowH = qwertyRowHeights.getOrElse(rowIdx) { 50 }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (rowIdx == 1) {
                    Row2GapEdgeChip(
                        mode = customStyle.effectiveRow2LeftGapMode(),
                        isLeft = true,
                        edgeKeyLabel = "A",
                        selected = activeFn == KeyFunctionTarget.ROW2_LEFT_GAP,
                        weight = 0.5f,
                        heightDp = rowH,
                    ) {
                        selectedLetter = null
                        selectedFn = KeyFunctionTarget.ROW2_LEFT_GAP.name
                        statusMsg = ""
                    }
                }
                if (rowIdx == 2) {
                    StudioKeyCap(
                        label = "⇧",
                        weight = 1.5f * customStyle.widthScaleFor("shift"),
                        selected = activeFn == KeyFunctionTarget.SHIFT,
                        special = true,
                        heightDp = rowH,
                        customStyle = customStyle,
                        styleKeyId = "shift",
                        isDark = isDark,
                    ) { paintOrSelect("shift") { selectedLetter = null; selectedFn = KeyFunctionTarget.SHIFT.name } }
                }
                row.forEach { key ->
                    val (boundUp, boundDown) = LetterSwipeBindings.cornerLabels(swipes, key, reverseSwipe)
                    val (boundUpActId, boundDownActId) = LetterSwipeBindings.cornerActionIds(swipes, key, reverseSwipe)
                    val boundUpIcon = if (inputSettings.shortcutActionShowIcons) com.kingzcheung.xime.ui.keyboard.ShortcutActionIcons.keyActionIcon(boundUpActId) else null
                    val boundDownIcon = if (inputSettings.shortcutActionShowIcons) com.kingzcheung.xime.ui.keyboard.ShortcutActionIcons.keyActionIcon(boundDownActId) else null
                    val isSel = selectedLetter == key && activeFn == null
                    val keyRadius = customStyle.resolveCornerRadius(key, 8.dp)
                    val customSkin = customStyle.resolveSkinColors(key, isDark, defaultKeyBg, defaultKeyText)
                    val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(key, isDark), studioKeyImageBucket(key))
                    val keyImgAlpha = customStyle.resolveKeyImageAlpha(key, isDark)
                    val capBg = when {
                        customSkin != null -> customSkin.first
                        isSel -> MaterialTheme.colorScheme.secondaryContainer
                        else -> defaultKeyBg
                    }
                    val capText = customSkin?.second ?: defaultKeyText
                    val studioSubColor = customStyle.paletteFor(isDark).keySubTextArgb?.let {
                        val c = Color(it)
                        c.copy(alpha = (c.alpha * inputSettings.cornerHintOpacity).coerceIn(0f, 1f))
                    }
                    val cornerPreviewColor = studioSubColor ?: capText
                    val extraInset = (customStyle.geometryFor(key)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
                    val isPaintedKey = isBrushPaintedKey(key)
                    Box(
                        modifier = Modifier
                            .weight(1f * customStyle.widthScaleFor(key))
                            .height(rowH.dp)
                            .padding(extraInset)
                            .registerBrushKey(key),
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowH.dp)
                                .clickable {
                                    paintOrSelect(key) { selectedLetter = key; selectedFn = null; statusMsg = "" }
                                },
                            shape = keyCapShape(keyRadius),
                            color = capBg,
                            border = when {
                                isPaintedKey -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                                isSel -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                else -> null
                            },
                        ) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .drawKeyCapSkinImage(
                                        unifiedOverlayImage = customStyle.previewUnifiedOverlayForKey(isDark, key, qwertyUnifiedImg),
                                        unifiedOverlayAlpha = qwertyUnifiedAlpha,
                                        singleKeyImage = keyImg,
                                        singleKeyAlpha = keyImgAlpha,
                                        singleKeyBgOverlay = customStyle.resolveUnifiedLayeredSingleKeyBg(key, isDark, defaultKeyBg),
                                        unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, key),
                                        singleKeyCrop = customStyle.resolveKeyImageCrop(key, isDark),
                                    )
                            ) {
                                StudioPreviewLetterKeyContent(
                                    label = key.uppercase(),
                                    labelColor = capText,
                                    customStyle = customStyle,
                                    showUp = customStyle.resolveUpCornerVisible(key, hintsUp),
                                    upText = boundUp ?: values["up.$key"].orEmpty(),
                                    upIcon = boundUpIcon,
                                    upTint = if (boundUp != null) (studioSubColor ?: MaterialTheme.colorScheme.primary) else cornerPreviewColor,
                                    upUnderline = boundUp == null && "up.$key" in follows,
                                    showDown = customStyle.resolveDownCornerVisible(key, hintsDown),
                                    downText = boundDown ?: values["down.$key"].orEmpty(),
                                    downIcon = boundDownIcon,
                                    downTint = if (boundDown != null) (studioSubColor ?: MaterialTheme.colorScheme.primary) else cornerPreviewColor,
                                    downUnderline = boundDown == null && "down.$key" in follows,
                                )
                            }
                        }
                    }
                }
                if (rowIdx == 1) {
                    Row2GapEdgeChip(
                        mode = customStyle.effectiveRow2RightGapMode(),
                        isLeft = false,
                        edgeKeyLabel = "L",
                        selected = activeFn == KeyFunctionTarget.ROW2_RIGHT_GAP,
                        weight = 0.5f,
                        heightDp = rowH,
                    ) {
                        selectedLetter = null
                        selectedFn = KeyFunctionTarget.ROW2_RIGHT_GAP.name
                        statusMsg = ""
                    }
                }
                if (rowIdx == 2) {
                    StudioKeyCap(
                        label = "⌫",
                        weight = 1.5f * customStyle.widthScaleFor("delete"),
                        selected = activeFn == KeyFunctionTarget.DELETE,
                        special = true,
                        heightDp = rowH,
                        customStyle = customStyle,
                        styleKeyId = "delete",
                        isDark = isDark,
                    ) { paintOrSelect("delete") { selectedLetter = null; selectedFn = KeyFunctionTarget.DELETE.name } }
                }
            }
        }

        StudioPreviewBottomRow(
            bottom = qwertyBottomWeights,
            rowHeightDp = qwertyRowHeights[3],
            spacingDp = 3,
            activeFn = activeFn,
            customStyle = customStyle,
            inputSettings = inputSettings,
            isDark = isDark,
            english = english,
            bottomPunctOverrides = bottomPunctOverrides,
            showUpHints = hintsUp,
            showDownHints = hintsDown,
            onSelectFn = { keyId, target ->
                paintOrSelect(keyId) { selectedLetter = null; selectedFn = target.name }
            },
        )
    }
    }
    StudioHiddenBottomKeysBar(
        bottom = qwertyBottomWeights,
        activeFn = activeFn,
        customStyle = customStyle,
        english = english,
        bottomPunctOverrides = bottomPunctOverrides,
        onSelectFn = { keyId, target ->
            paintOrSelect(keyId) { selectedLetter = null; selectedFn = target.name }
        },
    )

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
            headerActions = if (activeFn == KeyFunctionTarget.NUMBER_ROW) ({
                NumberRowHeaderActions(
                    context = context,
                    slotIndex = selectedNumRowIndex,
                    inputSettings = inputSettings,
                    onSelectionChange = { newIdx, newStyleId, newLabel ->
                        selectedNumRowIndex = newIdx
                        selectedNumRowId = newStyleId
                        selectedNumRowLabel = newLabel
                    },
                )
            }) else null,
        ) {
            if (activeStyleKeyId != null) {
                ScrollableRowWithHint {
                    SettingsChoiceChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                    SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                    SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                    SettingsChoiceChip(selected = keySubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
                }
            }
            if (activeStyleKeyId != null && keySubTab == 1) {
                PerKeyGeometryPanel(context, activeStyleKeyId, activeFnTitle, customStyle)
            } else if (activeStyleKeyId != null && keySubTab == 2) {
                PerKeySkinPanel(
                    context = context,
                    keyId = activeStyleKeyId,
                    label = activeFnTitle,
                    customStyle = customStyle,
                    isDark = isDark,
                    activeBrush = skinBrush,
                    englishMode = english,
                    hideFunctionKeyHints = inputSettings.hideFunctionKeyHints,
                ) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
            } else if (activeStyleKeyId != null && keySubTab == 3) {
                PerKeySoundPanel(context, activeStyleKeyId, activeFnTitle, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
            } else when (activeFn) {
                KeyFunctionTarget.SHIFT -> ShiftKeyPanel(context, inputSettings)
                KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings)
                KeyFunctionTarget.SYMBOL -> SymbolKeyPanel(context, inputSettings, "symbol", customStyle)
                KeyFunctionTarget.NUMBER -> SymbolKeyPanel(context, inputSettings, "number", customStyle)
                KeyFunctionTarget.LANGUAGE -> LanguageKeyPanel(context, inputSettings, customStyle)
                KeyFunctionTarget.SPACE -> SpaceKeyPanel(context, inputSettings)
                KeyFunctionTarget.ENTER -> EnterKeyPanel(context, tick)
                KeyFunctionTarget.NUMBER_ROW -> {
                    NumberRowSingleKeyPanel(
                        context = context,
                        slotIndex = selectedNumRowIndex,
                        inputSettings = inputSettings,
                        onSelectionChange = { newIdx, newStyleId, newLabel ->
                            selectedNumRowIndex = newIdx
                            selectedNumRowId = newStyleId
                            selectedNumRowLabel = newLabel
                        },
                    )
                }
                KeyFunctionTarget.ROW2_LEFT_GAP -> Row2EdgeGapPanel(context, isLeft = true, customStyle = customStyle)
                KeyFunctionTarget.ROW2_RIGHT_GAP -> Row2EdgeGapPanel(context, isLeft = false, customStyle = customStyle)
                KeyFunctionTarget.COMMA, KeyFunctionTarget.PERIOD -> {
                    val isComma = activeFn == KeyFunctionTarget.COMMA
                    BottomPunctuationKeyEditorPanel(
                        context = context,
                        isComma = isComma,
                        defaultScope = if (english) QwertySwipeSymbols.BottomPunctuationScope.EN else QwertySwipeSymbols.BottomPunctuationScope.ZH,
                        inputSettings = inputSettings,
                        customStyle = customStyle,
                        persistMutex = persistMutex,
                        onActiveScopeUpdated = { updated ->
                            bottomPunctOverrides = updated
                        },
                        onStatusMessage = { statusMsg = it },
                    )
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
                SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = keySubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
            }
            if (keySubTab == 1) {
                PerKeyGeometryPanel(context, key, "按键「${key.uppercase()}」", customStyle)
            } else if (keySubTab == 2) {
                PerKeySkinPanel(context, key, "按键「${key.uppercase()}」", customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
            } else if (keySubTab == 3) {
                PerKeySoundPanel(context, key, "按键「${key.uppercase()}」", soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
            } else {
                val keyHintsUp = customStyle.resolveUpCornerVisible(key, hintsUp)
                val keyHintsDown = customStyle.resolveDownCornerVisible(key, hintsDown)
                PerKeyCornerVisibilitySection(
                    context = context,
                    keyId = key,
                    customStyle = customStyle,
                    globalUp = hintsUp,
                    globalDown = hintsDown,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                var showHiddenCorners by rememberSaveable { mutableStateOf(false) }
                val hasHiddenCorner = !keyHintsUp || !keyHintsDown
                val canEditHidden = hasHiddenCorner && !inputSettings.hideCornerDisablesSwipe
                val showUpEditor = keyHintsUp || (canEditHidden && showHiddenCorners)
                val showDownEditor = keyHintsDown || (canEditHidden && showHiddenCorners)

                if (showUpEditor || showDownEditor) {
                    key("qwerty-corner-$key-$english-$variant") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (showUpEditor) {
                                OutlinedTextField(
                                    value = upText,
                                    onValueChange = { upText = it },
                                    label = {
                                        Text(
                                            if (keyHintsUp) "上方角标" else "上方角标（已隐藏，可盲滑）",
                                            fontSize = if (keyHintsUp) androidx.compose.ui.unit.TextUnit.Unspecified else 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (showDownEditor) {
                                OutlinedTextField(
                                    value = downText,
                                    onValueChange = { downText = it },
                                    label = {
                                        Text(
                                            if (keyHintsDown) "下方角标" else "下方角标（已隐藏，可盲滑）",
                                            fontSize = if (keyHintsDown) androidx.compose.ui.unit.TextUnit.Unspecified else 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (showUpEditor xor showDownEditor) {
                                Spacer(Modifier.weight(1f))
                            }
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
                    if (!english && rightNeighbor != null) {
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
                runCatching {
                    persistMutex.withLock {
                        withContext(Dispatchers.IO) { QwertySwipeSymbols.setEnglishFollowChinese(context, enabled) }
                    }
                }.onSuccess {
                    syncRev++
                    statusMsg = if (enabled) "已开启：英文 26 键实时跟随中文角标（自动转半角）" else "已关闭实时跟随，英文 26 键独立维护"
                }.onFailure { err ->
                    statusMsg = "保存失败：${err.message}"
                }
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
        ShortcutActionShowIconsSwitchRow(context, inputSettings, includeSearchAnchor = true)
    }

    if (showSyncDialog) {
        AlertDialog(
            onDismissRequest = { showSyncDialog = false },
            title = { Text("同步中文角标到英文") },
            text = {
                Text("将中文 26 键 52 个上下角标、滑动动作与底排标点复制到英文 26 键，请选择同步方式：")
            },
            confirmButton = {
                Button(onClick = {
                    val targetVariant = variant
                    showSyncDialog = false
                    scope.launch {
                        runCatching {
                            persistMutex.withLock {
                                withContext(Dispatchers.IO) {
                                    QwertySwipeSymbols.syncChineseToEnglish(context, targetVariant, convertToHalfWidth = true)
                                }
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
                        val targetVariant = variant
                        showSyncDialog = false
                        scope.launch {
                            runCatching {
                                persistMutex.withLock {
                                    withContext(Dispatchers.IO) {
                                        QwertySwipeSymbols.syncChineseToEnglish(context, targetVariant, convertToHalfWidth = false)
                                    }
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
        if (ctrlKeyId != null && ctrlExplicit.isNotEmpty() && ctrlExplicit != com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE) {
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            allowedDirections.forEach { dir ->
                val dirTitle = LetterSwipeBindings.directions.getValue(dir)
                val hasCustom = !swipes["$letter.$dir"].isNullOrEmpty()
                val selected = selectedDir == dir
                Surface(
                    onClick = { selectedDir = dir },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        width = if (selected) 1.2.dp else 0.8.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (hasCustom) "$dirTitle*" else dirTitle,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (ctrlKeyId != null) {
                val ctrlEffective = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveBinding(
                    ctrlKeyId,
                    inputSettings.ctrlBindings,
                    inputSettings.t9CtrlShortcuts,
                )
                val hasActiveCustomCtrl = ctrlExplicit.isNotEmpty() &&
                    ctrlEffective != com.kingzcheung.xime.keyboard.CtrlShortcuts.ACTION_NONE
                val selected = selectedDir == "ctrl"
                Surface(
                    onClick = { selectedDir = "ctrl" },
                    modifier = Modifier.weight(1.25f),
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        width = if (selected) 1.2.dp else 0.8.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (hasActiveCustomCtrl) "Ctrl触发*" else "Ctrl触发",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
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
                        label = {
                            Text(
                                "滑动直接输入的文字",
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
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
    val activeExtraLetter = com.kingzcheung.xime.keyboard.CtrlShortcuts.extraLetterActions.firstOrNull { (ch, _) ->
        resolved == "ctrl:$ch"
    }
    var wantCustomText by remember(keyId) { mutableStateOf(isCustomText) }
    var customTextDraft by remember(keyId, resolved) {
        mutableStateOf(if (isCustomText) resolved.removePrefix("text:") else "")
    }
    var showStandardLetters by rememberSaveable(keyId) { mutableStateOf(false) }
    val showCustomText = isCustomText || wantCustomText

    fun saveBinding(action: String?) {
        val normalized = action?.let { com.kingzcheung.xime.keyboard.CtrlShortcuts.canonicalBinding(it) }
        val next = inputSettings.ctrlBindings.toMutableMap()
        if (normalized.isNullOrEmpty() || normalized == defaultBinding) next.remove(keyId) else next[keyId] = normalized
        val nextLegacyT9 = if (keyId.startsWith("t9_") && keyId.length == 4) {
            inputSettings.t9CtrlShortcuts - keyId[3]
        } else inputSettings.t9CtrlShortcuts
        KeyboardInputPreferences.update(context) { copy(ctrlBindings = next, t9CtrlShortcuts = nextLegacyT9) }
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
                selected = !showStandardLetters && activeExtraLetter != null && !wantCustomText,
                onClick = { showStandardLetters = !showStandardLetters },
                label = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(if (showStandardLetters) "收起其他 Ctrl+字母" else "展开其他 Ctrl+字母")
                        Icon(
                            imageVector = if (showStandardLetters) {
                                Icons.Default.KeyboardArrowUp
                            } else {
                                Icons.Default.KeyboardArrowDown
                            },
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                },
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
                    label = {
                        Text(
                            "Ctrl 触发时直接输入的文字",
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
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
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        when {
            "隐藏「!@# 符号」键" in keys -> {
                selectedFn = KeyFunctionTarget.SYMBOL.name; selectedT9StyleId = "symbol"; t9SubTab = 0
            }
            "隐藏符号键时左栏向下延伸" in keys -> {
                selectedFn = KeyFunctionTarget.SIDE_T9.name; selectedT9StyleId = null; t9SubTab = 0
            }
            "隐藏「123 数字」键" in keys -> {
                selectedFn = KeyFunctionTarget.NUMBER.name; selectedT9StyleId = "number"; t9SubTab = 0
            }
            "隐藏「语言键」" in keys -> {
                selectedFn = KeyFunctionTarget.LANGUAGE.name; selectedT9StyleId = "language"; t9SubTab = 0
            }
            "单键音效" in keys -> {
                if (selectedT9StyleId == null && selectedFn == KeyFunctionTarget.SIDE_T9.name) {
                    selectedT9StyleId = "t9_$selectedT9Digit"
                }
                t9SubTab = 3
            }
            "拖到候选选词的距离" in keys || "滑动触发距离" in keys -> {
                selectedFn = KeyFunctionTarget.T9_GRID.name
                selectedT9StyleId = null
                t9SubTab = 0
            }
        }
    }
    var t9Swipes by remember(tick) { mutableStateOf(LetterSwipeBindings.loadT9(context)) }
    val active = KeyFunctionTarget.entries.firstOrNull { it.name == selectedFn } ?: KeyFunctionTarget.SIDE_T9

    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKeyT9(targetStyleId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, t9CustomStyle.geometryScope, targetStyleId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetStyleId, aBrush, forcePaint)
        }
    }
    fun paintOrSelectT9(targetStyleId: String, onSelect: () -> Unit) {
        if (skinBrush != null || soundBrush != null) applyBrushKeyT9(targetStyleId, null) else onSelect()
    }

    val t9FlickEffective = inputSettings.t9FlickLetters &&
        com.kingzcheung.xime.ui.keyboard.InputGestureLocks.lockFor(
            inputSettings,
            com.kingzcheung.xime.ui.keyboard.InputGestureLock.Option.T9_FLICK_LETTERS,
            true,
        ) == null
    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(
            selected = inputSettings.t9MergeZeroIntoEnter,
            onClick = { KeyboardInputPreferences.update(context) { copy(t9MergeZeroIntoEnter = !t9MergeZeroIntoEnter) } },
            label = { Text("去 0 键加高回车") },
            modifier = Modifier.settingsSearchAnchor("去掉 0 键，回车加高", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = t9FlickEffective,
            onClick = {
                var notice: String? = null
                KeyboardInputPreferences.update(context) {
                    val active = t9FlickLetters && com.kingzcheung.xime.ui.keyboard.InputGestureLocks.lockFor(
                        this,
                        com.kingzcheung.xime.ui.keyboard.InputGestureLock.Option.T9_FLICK_LETTERS,
                        true,
                    ) == null
                    val res = com.kingzcheung.xime.ui.keyboard.InputGestureConflicts.setT9FlickLetters(this, !active)
                    notice = res.conflictNotice
                    res.settings
                }
                notice?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() }
            },
            label = { Text("九键拂动选字母") },
            modifier = Modifier.settingsSearchAnchor("拂动选字母", bleed = 4.dp, bleedVertical = 4.dp),
        )
        if (t9FlickEffective) {
            SettingsChoiceChip(
                selected = inputSettings.flickDirectionDisc,
                onClick = { KeyboardInputPreferences.update(context) { copy(flickDirectionDisc = !flickDirectionDisc) } },
                label = { Text("拂动方向圆盘") },
                modifier = Modifier.settingsSearchAnchor("拂动时显示方向圆盘", bleed = 4.dp, bleedVertical = 4.dp),
            )
        }
        SettingsChoiceChip(
            selected = inputSettings.t9GlideTyping,
            onClick = {
                var notice: String? = null
                KeyboardInputPreferences.update(context) {
                    val res = com.kingzcheung.xime.ui.keyboard.InputGestureConflicts.setT9GlideTyping(this, !t9GlideTyping)
                    notice = res.conflictNotice
                    res.settings
                }
                notice?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() }
            },
            label = { Text("九键滑行") },
        )
    }

    Text(
        "点左栏改侧栏符号，点中间 1-9 或任意功能键可编辑滑动动作、尺寸圆角与单键皮肤（支持格式刷复制）。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }

    // 九键交互示意图（与真实 T9KeyboardLayout 共用 NineGridFrame 权重与合并回车骨架）
    val t9UnifiedHost = remember { UnifiedKeyOverlayHost() }
    val t9UnifiedImg = rememberUnifiedKeyOverlayImage(t9CustomStyle, isDark)
    val t9UnifiedAlpha = t9CustomStyle.resolveUnifiedKeyOverlayAlpha()
    val t9SymbolHidden = t9CustomStyle.isKeyHidden("symbol")
    val t9NumberHidden = t9CustomStyle.isKeyHidden("number")
    val t9Plan = remember(
        inputSettings.t9MergeZeroIntoEnter,
        inputSettings.nineGridExtendSideRailWhenSymbolHidden,
        t9SymbolHidden,
        t9NumberHidden,
    ) {
        resolveNineGridPreviewPlan(
            mergeZeroIntoEnter = inputSettings.t9MergeZeroIntoEnter,
            symbolHidden = t9SymbolHidden,
            enterLabel = "↵",
            numberHidden = t9NumberHidden,
            extendSideRailWhenSymbolHidden = inputSettings.nineGridExtendSideRailWhenSymbolHidden,
        )
    }
    val t9RowH = 54
    val t9Gap = 4
    StudioBrushKeyboardHost(t9UnifiedHost, t9CustomStyle, isDark, skinBrush, soundBrush, { id, paint -> applyBrushKeyT9(id, paint) }) {
    Row(
        Modifier
            .fillMaxWidth()
            .registerUnifiedKeyOverlayHost(t9UnifiedHost)
            .settingsSearchAnchor("九键滑动动作", bleed = 4.dp, bleedVertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(t9Gap.dp),
    ) {
        // 第 1 列：左侧符号栏 + 底排 !@#（或未开启向下延伸时移入的 123）
        Column(Modifier.weight(t9Plan.sideWeight), verticalArrangement = Arrangement.spacedBy(t9Gap.dp)) {
            val sideSel = active == KeyFunctionTarget.SIDE_T9
            StudioSideBarPreview(
                symbols = SideSymbolTarget.T9.resolve(inputSettings.symbolsFor(SideSymbolTarget.T9)).take(if (t9Plan.sidePanelRowSpan == 3) 4 else 5),
                selected = sideSel,
                heightDp = t9Plan.heightForSpan(t9RowH, t9Gap, t9Plan.sidePanelRowSpan),
                customStyle = t9CustomStyle,
                styleKeyId = "side_t9",
                isDark = isDark,
                modifier = Modifier.fillMaxWidth(),
            ) { paintOrSelectT9("side_t9") { selectedFn = KeyFunctionTarget.SIDE_T9.name; selectedT9StyleId = null } }
            if (t9Plan.showSymbolKey) {
                StudioBoxKeyCap(
                    label = t9CustomStyle.resolvedSymbolLabel(),
                    selected = active == KeyFunctionTarget.SYMBOL,
                    special = true,
                    heightDp = t9RowH,
                    customStyle = t9CustomStyle,
                    styleKeyId = "symbol",
                    isDark = isDark,
                ) {
                    paintOrSelectT9("symbol") { selectedFn = KeyFunctionTarget.SYMBOL.name; selectedT9StyleId = "symbol" }
                }
            } else if (t9Plan.showLeftNumberKey) {
                StudioBoxKeyCap(
                    label = t9CustomStyle.resolvedNumberLabel(),
                    selected = active == KeyFunctionTarget.NUMBER,
                    special = true,
                    heightDp = t9RowH,
                    customStyle = t9CustomStyle,
                    styleKeyId = "number",
                    isDark = isDark,
                ) {
                    paintOrSelectT9("number") { selectedFn = KeyFunctionTarget.NUMBER.name; selectedT9StyleId = "number" }
                }
            }
        }

        // 第 2 列：中间 3x3 数字键 + 底排 123 / 语言 / 空格（与真键盘 NineGridFrame.MAIN 一致）
        Column(Modifier.weight(t9Plan.mainWeight), verticalArrangement = Arrangement.spacedBy(t9Gap.dp)) {
            listOf(
                listOf("1" to "1 分词", "2" to "2 ABC", "3" to "3 DEF"),
                listOf("4" to "4 GHI", "5" to "5 JKL", "6" to "6 MNO"),
                listOf("7" to "7 PQRS", "8" to "8 TUV", "9" to "9 WXYZ"),
            ).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(t9Gap.dp)) {
                    row.forEach { (digit, label) ->
                        val gridSel = active == KeyFunctionTarget.T9_GRID && selectedT9StyleId == digit
                        val boundAction = t9Swipes["$digit.lower"]?.let { LetterSwipeBindings.actions[it] }
                        val defBg = studioPreviewKeyBg(
                            t9CustomStyle, isDark, special = false, styleKeyId = digit,
                            fallback = if (gridSel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        )
                        val defText = studioPreviewKeyText(t9CustomStyle, isDark, special = false, fallback = MaterialTheme.colorScheme.onSurface)
                        val customSkin = t9CustomStyle.resolveSkinColors(digit, isDark, defBg, defText)
                        val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(t9CustomStyle.resolveKeyImageFile(digit, isDark), studioKeyImageBucket(digit))
                        val keyImgAlpha = t9CustomStyle.resolveKeyImageAlpha(digit, isDark)
                        val radius = t9CustomStyle.resolveCornerRadius(digit, 8.dp)
                        val extraInset = (t9CustomStyle.geometryFor(digit)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
                        val isPaintedT9 = isBrushPaintedKey(digit)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(t9RowH.dp)
                                .padding(extraInset)
                                .registerBrushKey(digit),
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
                                shape = keyCapShape(radius),
                                color = customSkin?.first ?: defBg,
                                border = when {
                                    isPaintedT9 -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                                    gridSel -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                    else -> null
                                },
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .drawKeyCapSkinImage(
                                            unifiedOverlayImage = t9CustomStyle.previewUnifiedOverlayForKey(isDark, digit, t9UnifiedImg),
                                            unifiedOverlayAlpha = t9UnifiedAlpha,
                                            singleKeyImage = keyImg,
                                            singleKeyAlpha = keyImgAlpha,
                                            singleKeyBgOverlay = t9CustomStyle.resolveUnifiedLayeredSingleKeyBg(digit, isDark, defBg),
                                            unifiedOverlayCrop = t9CustomStyle.resolveUnifiedKeyOverlayCrop(isDark, digit),
                                            singleKeyCrop = t9CustomStyle.resolveKeyImageCrop(digit, isDark),
                                        )
                                ) {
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
                                            color = customSkin?.second ?: defText,
                                            maxLines = 1,
                                        )
                                        if (boundAction != null && t9CustomStyle.resolveDownCornerVisible(digit, inputSettings.swipeDownHints)) {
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
            val t9LangHidden = t9CustomStyle.isKeyHidden("language")
            val t9BottomW = resolveNineGridBottomRowWeights(
                showNumber = t9Plan.showBottomNumberKey,
                showLanguage = !t9LangHidden,
                numberScale = t9CustomStyle.widthScaleFor("number"),
                languageScale = t9CustomStyle.widthScaleFor("language"),
                spaceScale = t9CustomStyle.widthScaleFor("space"),
                modeBase = t9Plan.bottomModeWeight,
                languageBase = t9Plan.bottomLanguageWeight,
                total = t9Plan.bottomModeWeight + t9Plan.bottomSpaceWeight + t9Plan.bottomLanguageWeight,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(t9Gap.dp)) {
                if (t9Plan.showBottomNumberKey) {
                    StudioKeyCap(
                        t9CustomStyle.resolvedNumberLabel(),
                        t9BottomW.number,
                        active == KeyFunctionTarget.NUMBER,
                        special = true,
                        heightDp = t9RowH,
                        customStyle = t9CustomStyle,
                        styleKeyId = "number",
                        isDark = isDark,
                    ) {
                        paintOrSelectT9("number") { selectedFn = KeyFunctionTarget.NUMBER.name; selectedT9StyleId = "number" }
                    }
                }
                if (!t9LangHidden && inputSettings.languageKeyOnLeft) {
                    StudioKeyCap(
                        "🌐",
                        t9BottomW.language,
                        active == KeyFunctionTarget.LANGUAGE,
                        special = true,
                        heightDp = t9RowH,
                        customStyle = t9CustomStyle,
                        styleKeyId = "language",
                        isDark = isDark,
                    ) {
                        paintOrSelectT9("language") { selectedFn = KeyFunctionTarget.LANGUAGE.name; selectedT9StyleId = "language" }
                    }
                }
                StudioKeyCap(
                    t9CustomStyle.customSpaceLabel?.takeIf { it.isNotEmpty() } ?: "空格",
                    t9BottomW.space,
                    active == KeyFunctionTarget.SPACE,
                    special = false,
                    heightDp = t9RowH,
                    customStyle = t9CustomStyle,
                    styleKeyId = "space",
                    isDark = isDark,
                ) {
                    paintOrSelectT9("space") { selectedFn = KeyFunctionTarget.SPACE.name; selectedT9StyleId = "space" }
                }
                if (!t9LangHidden && !inputSettings.languageKeyOnLeft) {
                    StudioKeyCap(
                        "🌐",
                        t9BottomW.language,
                        active == KeyFunctionTarget.LANGUAGE,
                        special = true,
                        heightDp = t9RowH,
                        customStyle = t9CustomStyle,
                        styleKeyId = "language",
                        isDark = isDark,
                    ) {
                        paintOrSelectT9("language") { selectedFn = KeyFunctionTarget.LANGUAGE.name; selectedT9StyleId = "language" }
                    }
                }
            }
        }

        // 第 3 列：右侧功能列（合并 0 时单一双高回车，不再在底排重复绘制回车）
        Column(Modifier.weight(t9Plan.actionWeight), verticalArrangement = Arrangement.spacedBy(t9Gap.dp)) {
            t9Plan.rightSlots.forEach { slot ->
                val isSelected = when (slot.keyId) {
                    "delete" -> active == KeyFunctionTarget.DELETE
                    "enter" -> active == KeyFunctionTarget.ENTER && selectedT9StyleId == "enter"
                    else -> active == KeyFunctionTarget.T9_GRID && selectedT9StyleId == slot.keyId
                }
                StudioBoxKeyCap(
                    label = slot.label,
                    selected = isSelected,
                    special = slot.special,
                    heightDp = t9Plan.heightForSpan(t9RowH, t9Gap, slot.rowSpan),
                    customStyle = t9CustomStyle,
                    styleKeyId = slot.keyId,
                    isDark = isDark,
                ) {
                    paintOrSelectT9(slot.keyId) {
                        selectedT9StyleId = slot.keyId
                        selectedFn = when (slot.keyId) {
                            "delete" -> KeyFunctionTarget.DELETE.name
                            "enter" -> KeyFunctionTarget.ENTER.name
                            else -> KeyFunctionTarget.T9_GRID.name
                        }
                    }
                }
            }
        }
    }
    }

    val t9HiddenKeys = listOf(
        "symbol" to t9CustomStyle.resolvedSymbolLabel(),
        "number" to t9CustomStyle.resolvedNumberLabel(),
        "language" to "语言",
    )
        .filter { (id, _) -> t9CustomStyle.isKeyHidden(id) }
    if (t9HiddenKeys.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("已隐藏键：", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            t9HiddenKeys.forEach { (id, label) ->
                val targetFn = when (id) {
                    "symbol" -> KeyFunctionTarget.SYMBOL
                    "number" -> KeyFunctionTarget.NUMBER
                    else -> KeyFunctionTarget.LANGUAGE
                }
                SettingsChoiceChip(
                    selected = active == targetFn,
                    onClick = { paintOrSelectT9(id) { selectedFn = targetFn.name; selectedT9StyleId = id } },
                    label = { Text(label) },
                )
            }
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

    StudioPanelCard(title = activeStyleLabel, scope = if (isT9SideRail) "左侧符号栏内容、皮肤与音效" else "9 键形态与单键外观") {
        if (activeStyleId != null) {
            ScrollableRowWithHint {
                SettingsChoiceChip(
                    selected = t9SubTab == 0 || (isT9SideRail && t9SubTab == 1),
                    onClick = { t9SubTab = 0 },
                    label = { Text("按键功能") },
                )
                if (!isT9SideRail) {
                    SettingsChoiceChip(selected = t9SubTab == 1, onClick = { t9SubTab = 1 }, label = { Text("尺寸圆角") })
                }
                SettingsChoiceChip(
                    selected = t9SubTab == 2,
                    onClick = { t9SubTab = 2 },
                    label = { Text(if (isT9SideRail) "侧栏皮肤" else "单键皮肤") },
                )
                SettingsChoiceChip(selected = t9SubTab == 3, onClick = { t9SubTab = 3 }, label = { Text("单键音效") })
            }
        }
        if (activeStyleId != null && !isT9SideRail && t9SubTab == 1) {
            val numberInFixedRail = activeStyleId == "number" && t9Plan.showLeftNumberKey
            val t9AllowWidth = activeStyleId !in LetterSwipeBindings.t9Digits &&
                activeStyleId !in setOf("delete", "reset", "0", "symbol", "enter") &&
                !numberInFixedRail
            PerKeyGeometryPanel(
                context = context,
                keyId = activeStyleId,
                label = activeStyleLabel,
                customStyle = t9CustomStyle,
                allowWidth = t9AllowWidth,
                widthDisabledHint = if (numberInFixedRail) {
                    "当前 123 键已移入固定宽度的九键左侧栏，不支持单独调宽；可继续调节内缩与圆角，或在左侧符号栏开启「隐藏符号键时左栏向下延伸」让 123 回到可调宽的底排。"
                } else {
                    "九键主九宫格与右侧功能列为固定等宽结构，不支持单键宽窄调节；可继续调节内缩与圆角。"
                },
            )
        } else if (activeStyleId != null && t9SubTab == 2) {
            PerKeySkinPanel(context, activeStyleId, activeStyleLabel, t9CustomStyle, isDark, skinBrush) {
                skinBrush = it
                if (it != null) soundBrush = null
            }
        } else if (activeStyleId != null && t9SubTab == 3) {
            PerKeySoundPanel(context, activeStyleId, activeStyleLabel, soundBrush) {
                soundBrush = it
                if (it != null) skinBrush = null
            }
        } else when (active) {
            KeyFunctionTarget.SIDE_T9 -> {
                StudioSwitchRow(
                    title = "隐藏符号键时左栏向下延伸",
                    subtitle = "仅在隐藏「!@# 符号」键后生效（九键与笔画共用）；开启后 123 留在底排保持空格居中，关闭则将 123 移入左栏",
                    checked = inputSettings.nineGridExtendSideRailWhenSymbolHidden,
                ) { enabled ->
                    KeyboardInputPreferences.update(context) {
                        copy(nineGridExtendSideRailWhenSymbolHidden = enabled)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                SideSymbolEditor(SideSymbolTarget.T9)
            }
            KeyFunctionTarget.T9_GRID -> {
                val isActionSlot = activeStyleId == "reset" || activeStyleId == "0"
                if (isActionSlot) {
                    Text(
                        text = if (activeStyleId == "reset") {
                            "「重输」为右侧固定功能键（点击清空当前输入态），不支持自定义 1-9 上下滑手势；可切换到上方「尺寸圆角」「单键皮肤」「单键音效」单独调整外观。"
                        } else {
                            "「0 / 下一项」为右侧固定功能键（空闲输 0，输入或联想时切下一项候选），不支持自定义 1-9 上下滑手势；可切换到上方「尺寸圆角」「单键皮肤」「单键音效」单独调整外观。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (activeStyleId == "0") {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        StudioSliderRow(
                            title = "「下一项」拖选候选距离",
                            valueLabel = "${inputSettings.candidateDragPercent.roundToInt()}%",
                            value = inputSettings.candidateDragPercent.coerceIn(20f, 80f),
                            valueRange = 20f..80f,
                            steps = 5,
                            searchAliases = listOf("拖到候选选词的距离"),
                            onReset = if (kotlin.math.abs(inputSettings.candidateDragPercent - 50f) > 0.5f) ({
                                KeyboardInputPreferences.update(context) { copy(candidateDragPercent = 50f) }
                            }) else null,
                        ) { KeyboardInputPreferences.update(context) { copy(candidateDragPercent = (it / 10f).roundToInt() * 10f) } }
                    }
                } else {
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
                    PerKeyCornerVisibilitySection(
                        context = context,
                        keyId = selectedT9Digit,
                        customStyle = t9CustomStyle,
                        globalUp = inputSettings.swipeUpHints,
                        globalDown = inputSettings.swipeDownHints,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    KeyCtrlActionPicker(
                        keyId = "t9_$selectedT9Digit",
                        keyTitle = "九键数字「$selectedT9Digit」",
                        inputSettings = inputSettings,
                        context = context,
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ShortcutActionShowIconsSwitchRow(context, inputSettings)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    StudioSliderRow(
                        title = "「下一项」拖选候选距离",
                        valueLabel = "${inputSettings.candidateDragPercent.roundToInt()}%",
                        value = inputSettings.candidateDragPercent.coerceIn(20f, 80f),
                        valueRange = 20f..80f,
                        steps = 5,
                        searchAliases = listOf("拖到候选选词的距离"),
                        onReset = if (kotlin.math.abs(inputSettings.candidateDragPercent - 50f) > 0.5f) ({
                            KeyboardInputPreferences.update(context) { copy(candidateDragPercent = 50f) }
                        }) else null,
                    ) { KeyboardInputPreferences.update(context) { copy(candidateDragPercent = (it / 10f).roundToInt() * 10f) } }
                    if (inputSettings.t9FlickLetters) {
                        StudioSliderRow(
                            title = "滑动触发距离",
                            valueLabel = "${inputSettings.fourteenLetterSwipeDp.roundToInt()} dp",
                            value = inputSettings.fourteenLetterSwipeDp.coerceIn(12f, 72f),
                            valueRange = 12f..72f,
                            steps = 29,
                            onReset = if (kotlin.math.abs(inputSettings.fourteenLetterSwipeDp - 24f) > 0.5f) ({
                                KeyboardInputPreferences.update(context) { copy(fourteenLetterSwipeDp = 24f) }
                            }) else null,
                        ) { KeyboardInputPreferences.update(context) { copy(fourteenLetterSwipeDp = (it / 2f).roundToInt() * 2f) } }
                    }
                    StudioSliderRow(
                        title = "长按符号触发时长",
                        valueLabel = "${"%.2f".format(inputSettings.symbolLongPressSeconds)} 秒",
                        value = inputSettings.symbolLongPressSeconds.coerceIn(0.1f, 1f),
                        valueRange = 0.1f..1f,
                        steps = 17,
                        onReset = if (kotlin.math.abs(inputSettings.symbolLongPressSeconds - 0.5f) > 0.02f) ({
                            KeyboardInputPreferences.update(context) { copy(symbolLongPressSeconds = 0.5f) }
                        }) else null,
                    ) { KeyboardInputPreferences.update(context) { copy(symbolLongPressSeconds = (it * 20f).roundToInt() / 20f) } }
                }
            }
            KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings)
            KeyFunctionTarget.SPACE -> SpaceKeyPanel(context, inputSettings)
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
    var values by remember(tick) {
        val defaults = buildMap {
            FourteenKeySymbols.up.forEach { (k, v) -> put("up.$k", v) }
            FourteenKeySymbols.down.forEach { (k, v) -> put("down.$k", v) }
        }
        mutableStateOf(defaults + FourteenKeySymbols.load(context))
    }
    var swipes by remember(tick) {
        mutableStateOf(LetterSwipeBindings.load(context, english = false, scope = KeyCustomStyleConfig.SCOPE_FOURTEEN))
    }
    var bottomPunctOverrides by remember(tick) {
        mutableStateOf(QwertySwipeSymbols.loadBottomPunctuation(context, english = false))
    }
    var selectedKey by rememberSaveable { mutableStateOf<String?>("qw") }
    var selectedFn by rememberSaveable { mutableStateOf<String?>(null) }
    var keySubTab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        when {
            "第二排两侧留白" in keys -> {
                selectedKey = null
                selectedFn = KeyFunctionTarget.ROW2_LEFT_GAP.name
                keySubTab = 0
            }
            "单键音效" in keys -> {
                keySubTab = 3
            }
        }
    }
    var statusMsg by remember { mutableStateOf("") }
    val reverseSwipe = inputSettings.reverseSymbolSwipe

    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(
            selected = inputSettings.numberRow,
            onClick = { SettingsPreferences.setNumberRowEnabled(context, !inputSettings.numberRow) },
            label = { Text("数字行") },
            modifier = Modifier.settingsSearchAnchor("数字行", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = inputSettings.evenMergedKeys,
            onClick = { SettingsPreferences.setEvenMergedKeysEnabled(context, !inputSettings.evenMergedKeys) },
            label = { Text("合键均匀排布") },
            modifier = Modifier.settingsSearchAnchor("合并键均匀排布", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = inputSettings.fourteenLetterSwipe,
            onClick = { KeyboardInputPreferences.update(context) { copy(fourteenLetterSwipe = !inputSettings.fourteenLetterSwipe) } },
            label = { Text("双字母左右滑") },
            modifier = Modifier.settingsSearchAnchor("左右滑动选字母", bleed = 4.dp, bleedVertical = 4.dp),
        )
        if (inputSettings.fourteenLetterSwipe) {
            SettingsChoiceChip(
                selected = inputSettings.flickDirectionDisc,
                onClick = { KeyboardInputPreferences.update(context) { copy(flickDirectionDisc = !flickDirectionDisc) } },
                label = { Text("拂动方向圆盘") },
                modifier = Modifier.settingsSearchAnchor("拂动时显示方向圆盘", bleed = 4.dp, bleedVertical = 4.dp),
            )
        }
    }

    Text(
        "点任意合并键或功能键即可修改角标符号、上下滑功能动作、隐藏按键、尺寸圆角与单键皮肤。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    val activeFn = KeyFunctionTarget.entries.firstOrNull { it.name == selectedFn }
    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKey14(targetStyleId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, customStyle.geometryScope, targetStyleId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetStyleId, aBrush, forcePaint)
        }
    }
    fun paintOrSelect14(targetStyleId: String, onSelect: () -> Unit) {
        if (skinBrush != null || soundBrush != null) applyBrushKey14(targetStyleId, null) else onSelect()
    }

    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }
    var selectedNumRowIndex14 by rememberSaveable { mutableIntStateOf(0) }
    var selectedNumRowId14 by rememberSaveable { mutableStateOf("numrow_1") }
    var selectedNumRowLabel14 by rememberSaveable { mutableStateOf("1") }

    val k14UnifiedHost = remember { UnifiedKeyOverlayHost() }
    val k14UnifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark)
    val k14UnifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val k14BodyMetrics = rememberStudioKeyBodyMetrics(context, inputSettings)
    val k14RowHeights = remember(k14BodyMetrics, customStyle) {
        k14BodyMetrics.previewRowHeightsIntDp(customStyle)
    }
    val k14BottomWeights = remember(k14BodyMetrics, customStyle, inputSettings) {
        resolveStudioBottomRowWeights(
            bodyMetrics = k14BodyMetrics,
            bottomWeights = QwertyBottomRowWeights.Standard,
            customStyle = customStyle,
            inputSettings = inputSettings,
        )
    }
    StudioBrushKeyboardHost(k14UnifiedHost, customStyle, isDark, skinBrush, soundBrush, { id, paint -> applyBrushKey14(id, paint) }) {
    Column(
        modifier = Modifier.registerUnifiedKeyOverlayHost(k14UnifiedHost),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (inputSettings.numberRow) {
            StudioNumberRowPreview(
                keys = inputSettings.numberRowKeys(),
                slotConfigs = inputSettings.numberRowSlotConfigs,
                selectedIndex = if (activeFn == KeyFunctionTarget.NUMBER_ROW) selectedNumRowIndex14 else null,
                cornerHintOpacity = inputSettings.cornerHintOpacity,
                shortcutActionShowIcons = inputSettings.shortcutActionShowIcons,
                customStyle = customStyle,
                isDark = isDark,
                onKeyClick = { idx, styleId, label ->
                    paintOrSelect14(styleId) {
                        selectedKey = null
                        selectedFn = KeyFunctionTarget.NUMBER_ROW.name
                        selectedNumRowIndex14 = idx
                        selectedNumRowId14 = styleId
                        selectedNumRowLabel14 = label
                        statusMsg = ""
                    }
                },
                onAddClick = {
                    val addedIdx = com.kingzcheung.xime.settings.NumberRowBindings.addSlot(context)
                    val (updatedKeys, updatedConfigs) = com.kingzcheung.xime.settings.NumberRowBindings.loadSlots(context)
                    val raw = updatedKeys.getOrNull(addedIdx).orEmpty()
                    val cfg = updatedConfigs.getOrNull(addedIdx) ?: com.kingzcheung.xime.settings.NumberRowSlotConfig()
                    val styleId = KeyCustomStyleConfig.numberRowKeyId(addedIdx, raw)
                    val label = com.kingzcheung.xime.settings.NumberRowBindings.resolvedTapDisplayLabel(raw, cfg)
                    selectedKey = null
                    selectedFn = KeyFunctionTarget.NUMBER_ROW.name
                    selectedNumRowIndex14 = addedIdx
                    selectedNumRowId14 = styleId
                    selectedNumRowLabel14 = label
                    statusMsg = ""
                },
            )
        }

        @Composable
        fun RowScope.K14PreviewKeyCap(key: String, keyWeight: Float, rowHeightDp: Int) {
            val isSel = activeFn == null && selectedKey == key
            val defaultBg = studioPreviewKeyBg(
                customStyle, isDark, special = false, styleKeyId = key,
                fallback = if (isSel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            )
            val defaultText = studioPreviewKeyText(customStyle, isDark, special = false, fallback = MaterialTheme.colorScheme.onSurface)
            val customSkin = customStyle.resolveSkinColors(key, isDark, defaultBg, defaultText)
            val mergedLetterColors = customStyle.resolveMergedLetterColors(key, isDark)
            val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(key, isDark), studioKeyImageBucket(key))
            val keyImgAlpha = customStyle.resolveKeyImageAlpha(key, isDark)
            val radius = customStyle.resolveCornerRadius(key, 8.dp)
            val extraInset = (customStyle.geometryFor(key)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
            val isPainted14 = isBrushPaintedKey(key)
            Box(
                modifier = Modifier
                    .weight(keyWeight.coerceAtLeast(0.45f))
                    .height(rowHeightDp.dp)
                    .padding(extraInset)
                    .registerBrushKey(key),
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(rowHeightDp.dp)
                        .clickable { paintOrSelect14(key) { selectedFn = null; selectedKey = key; statusMsg = "" } },
                    shape = keyCapShape(radius),
                    color = customSkin?.first ?: defaultBg,
                    border = when {
                        isPainted14 -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                        isSel -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        else -> null
                    },
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(rowHeightDp.dp)
                            .drawKeyCapSkinImage(
                                unifiedOverlayImage = customStyle.previewUnifiedOverlayForKey(isDark, key, k14UnifiedImg),
                                unifiedOverlayAlpha = k14UnifiedAlpha,
                                singleKeyImage = keyImg,
                                singleKeyAlpha = keyImgAlpha,
                                singleKeyBgOverlay = customStyle.resolveUnifiedLayeredSingleKeyBg(key, isDark, defaultBg),
                                unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, key),
                                singleKeyCrop = customStyle.resolveKeyImageCrop(key, isDark),
                            )
                    ) {
                        val (boundUp, boundDown) = LetterSwipeBindings.cornerLabels(swipes, key, reverseSwipe)
                        val (boundUpAct14, boundDownAct14) = LetterSwipeBindings.cornerActionIds(swipes, key, reverseSwipe)
                        val boundUpIcon14 = if (inputSettings.shortcutActionShowIcons) com.kingzcheung.xime.ui.keyboard.ShortcutActionIcons.keyActionIcon(boundUpAct14) else null
                        val boundDownIcon14 = if (inputSettings.shortcutActionShowIcons) com.kingzcheung.xime.ui.keyboard.ShortcutActionIcons.keyActionIcon(boundDownAct14) else null
                        val studioSubColor14 = customStyle.paletteFor(isDark).keySubTextArgb?.let {
                            val c = Color(it)
                            c.copy(alpha = (c.alpha * inputSettings.cornerHintOpacity).coerceIn(0f, 1f))
                        }
                        val cornerColor14 = studioSubColor14
                            ?: (customSkin?.second ?: defaultText).copy(alpha = 0.72f)
                        StudioPreviewLetterKeyContent(
                            label = key.uppercase(),
                            labelColor = customSkin?.second ?: defaultText,
                            mergedLetterColors = mergedLetterColors,
                            customStyle = customStyle,
                            showUp = customStyle.resolveUpCornerVisible(key, inputSettings.swipeUpHints),
                            upText = boundUp ?: values["up.$key"].orEmpty(),
                            upIcon = boundUpIcon14,
                            upTint = if (boundUp != null) (studioSubColor14 ?: MaterialTheme.colorScheme.primary) else cornerColor14,
                            showDown = customStyle.resolveDownCornerVisible(key, inputSettings.swipeDownHints),
                            downText = boundDown ?: values["down.$key"].orEmpty(),
                            downIcon = boundDownIcon14,
                            downTint = if (boundDown != null) (studioSubColor14 ?: MaterialTheme.colorScheme.primary) else cornerColor14,
                        )
                    }
                }
            }
        }

        // 与真机 KeyboardLayout + LetterKeyboardFrame 对齐：
        // 第 1 行 10 格铺满；第 2 行 9 字母左右各半格占位（可独立切换保留留白 / 延伸邻键 / 整排均分，默认保留 14 键 L 延伸规则）；
        // 第 3 行 Shift(1.5) + 字母区(7.0) + 删除(1.5)。
        FourteenKeySymbols.rows.forEachIndexed { rowIdx, row ->
            val rowH = k14RowHeights.getOrElse(rowIdx) { 50 }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                when (rowIdx) {
                    1 -> {
                        val extendRightDefault = fourteenHomeRowLastKeyToEdge(true, row, inputSettings.evenMergedKeys)
                        Row2GapEdgeChip(
                            mode = customStyle.effectiveRow2LeftGapMode(fallbackToGlobal = false),
                            isLeft = true,
                            edgeKeyLabel = row.first().uppercase(),
                            selected = activeFn == KeyFunctionTarget.ROW2_LEFT_GAP,
                            weight = 0.5f,
                            heightDp = rowH,
                        ) {
                            selectedKey = null
                            selectedFn = KeyFunctionTarget.ROW2_LEFT_GAP.name
                            statusMsg = ""
                        }
                        val rawSpans = row.map { k ->
                            (letterKeySpan(k, true, inputSettings.evenMergedKeys) * customStyle.widthScaleFor(k)).coerceAtLeast(0.45f)
                        }
                        val rawSum = rawSpans.sum().coerceAtLeast(0.01f)
                        val baseTarget = 9f
                        Row(Modifier.weight(baseTarget), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            row.forEachIndexed { idx, key ->
                                K14PreviewKeyCap(key, rawSpans[idx] / rawSum * baseTarget, rowH)
                            }
                        }
                        Row2GapEdgeChip(
                            mode = customStyle.effectiveRow2RightGapMode(fallbackToGlobal = false),
                            isLeft = false,
                            edgeKeyLabel = row.last().uppercase(),
                            selected = activeFn == KeyFunctionTarget.ROW2_RIGHT_GAP,
                            weight = 0.5f,
                            heightDp = rowH,
                            keepLabel = if (extendRightDefault) "贴\n边" else "留\n白",
                        ) {
                            selectedKey = null
                            selectedFn = KeyFunctionTarget.ROW2_RIGHT_GAP.name
                            statusMsg = ""
                        }
                    }
                    2 -> {
                        StudioKeyCap(
                            label = "⇧",
                            weight = 1.5f * customStyle.widthScaleFor("shift"),
                            selected = activeFn == KeyFunctionTarget.SHIFT,
                            special = true,
                            heightDp = rowH,
                            customStyle = customStyle,
                            styleKeyId = "shift",
                            isDark = isDark,
                        ) { paintOrSelect14("shift") { selectedKey = null; selectedFn = KeyFunctionTarget.SHIFT.name; statusMsg = "" } }
                        Row(Modifier.weight(7f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            row.forEach { key ->
                                val baseSpan = letterKeySpan(key, true, inputSettings.evenMergedKeys)
                                K14PreviewKeyCap(key, baseSpan * customStyle.widthScaleFor(key), rowH)
                            }
                        }
                        StudioKeyCap(
                            label = "⌫",
                            weight = 1.5f * customStyle.widthScaleFor("delete"),
                            selected = activeFn == KeyFunctionTarget.DELETE,
                            special = true,
                            heightDp = rowH,
                            customStyle = customStyle,
                            styleKeyId = "delete",
                            isDark = isDark,
                        ) { paintOrSelect14("delete") { selectedKey = null; selectedFn = KeyFunctionTarget.DELETE.name; statusMsg = "" } }
                    }
                    else -> {
                        row.forEach { key ->
                            val baseSpan = letterKeySpan(key, true, inputSettings.evenMergedKeys)
                            K14PreviewKeyCap(key, baseSpan * customStyle.widthScaleFor(key), rowH)
                        }
                    }
                }
            }
        }

        StudioPreviewBottomRow(
            bottom = k14BottomWeights,
            rowHeightDp = k14RowHeights[3],
            spacingDp = 3,
            activeFn = activeFn,
            customStyle = customStyle,
            inputSettings = inputSettings,
            isDark = isDark,
            english = false,
            bottomPunctOverrides = bottomPunctOverrides,
            showUpHints = true,
            showDownHints = true,
            onSelectFn = { keyId, target ->
                paintOrSelect14(keyId) { selectedKey = null; selectedFn = target.name; statusMsg = "" }
            },
        )
    }
    }
    StudioHiddenBottomKeysBar(
        bottom = k14BottomWeights,
        activeFn = activeFn,
        customStyle = customStyle,
        english = false,
        bottomPunctOverrides = bottomPunctOverrides,
        onSelectFn = { keyId, target ->
            paintOrSelect14(keyId) { selectedKey = null; selectedFn = target.name; statusMsg = "" }
        },
    )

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
    val activeFnTitle14 = when (activeFn) {
        KeyFunctionTarget.NUMBER_ROW -> "数字行「$selectedNumRowLabel14」"
        KeyFunctionTarget.ROW2_LEFT_GAP -> "第二排左侧留白 (AS 键左)"
        KeyFunctionTarget.ROW2_RIGHT_GAP -> "第二排右侧留白 (L 键右)"
        else -> activeFn?.title.orEmpty()
    }

    if (activeFn != null) {
        StudioPanelCard(
            title = activeFnTitle14,
            scope = "14 键功能键行为与单键外观",
            headerActions = if (activeFn == KeyFunctionTarget.NUMBER_ROW) ({
                NumberRowHeaderActions(
                    context = context,
                    slotIndex = selectedNumRowIndex14,
                    inputSettings = inputSettings,
                    onSelectionChange = { newIdx, newStyleId, newLabel ->
                        selectedNumRowIndex14 = newIdx
                        selectedNumRowId14 = newStyleId
                        selectedNumRowLabel14 = newLabel
                    },
                )
            }) else null,
        ) {
            if (activeStyleKeyId != null) {
                ScrollableRowWithHint {
                    SettingsChoiceChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                    SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                    SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                    SettingsChoiceChip(selected = keySubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
                }
            }
            if (activeStyleKeyId != null && keySubTab == 1) {
                PerKeyGeometryPanel(context, activeStyleKeyId, activeFnTitle14, customStyle)
            } else if (activeStyleKeyId != null && keySubTab == 2) {
                PerKeySkinPanel(context, activeStyleKeyId, activeFnTitle14, customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
            } else if (activeStyleKeyId != null && keySubTab == 3) {
                PerKeySoundPanel(context, activeStyleKeyId, activeFnTitle14, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
            } else when (activeFn) {
                KeyFunctionTarget.SHIFT -> ShiftKeyPanel(context, inputSettings)
                KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings)
                KeyFunctionTarget.SYMBOL -> SymbolKeyPanel(context, inputSettings, "symbol", customStyle)
                KeyFunctionTarget.NUMBER -> SymbolKeyPanel(context, inputSettings, "number", customStyle)
                KeyFunctionTarget.LANGUAGE -> LanguageKeyPanel(context, inputSettings, customStyle)
                KeyFunctionTarget.SPACE -> SpaceKeyPanel(context, inputSettings)
                KeyFunctionTarget.ENTER -> EnterKeyPanel(context, tick)
                KeyFunctionTarget.NUMBER_ROW -> {
                    NumberRowSingleKeyPanel(
                        context = context,
                        slotIndex = selectedNumRowIndex14,
                        inputSettings = inputSettings,
                        onSelectionChange = { newIdx, newStyleId, newLabel ->
                            selectedNumRowIndex14 = newIdx
                            selectedNumRowId14 = newStyleId
                            selectedNumRowLabel14 = newLabel
                        },
                    )
                }
                KeyFunctionTarget.ROW2_LEFT_GAP -> Row2EdgeGapPanel(
                    context = context,
                    isLeft = true,
                    customStyle = customStyle,
                    leftKeyLabel = "AS",
                    rightKeyLabel = "L",
                    fallbackToGlobal = false,
                    scopeHint = "仅对内置 14 键第二排生效，与 26 键独立保存；选择「整排均分填满」并同步到另一侧后，再将 L 键宽调至 2.0x 即可对齐第一排。上方预览中的占位格保持常驻，方便随时切换。",
                )
                KeyFunctionTarget.ROW2_RIGHT_GAP -> Row2EdgeGapPanel(
                    context = context,
                    isLeft = false,
                    customStyle = customStyle,
                    leftKeyLabel = "AS",
                    rightKeyLabel = "L",
                    fallbackToGlobal = false,
                    scopeHint = "仅对内置 14 键第二排生效，与 26 键独立保存；选择「整排均分填满」并同步到另一侧后，再将 L 键宽调至 2.0x 即可对齐第一排。上方预览中的占位格保持常驻，方便随时切换。",
                    defaultKeepDesc = if (!inputSettings.evenMergedKeys) "关闭「合键均匀排布」时，L 键默认向右延伸贴齐 OP 边缘" else null,
                )
                KeyFunctionTarget.COMMA, KeyFunctionTarget.PERIOD -> {
                    val isComma = activeFn == KeyFunctionTarget.COMMA
                    val punctPersistMutex = remember { Mutex() }
                    BottomPunctuationKeyEditorPanel(
                        context = context,
                        isComma = isComma,
                        defaultScope = QwertySwipeSymbols.BottomPunctuationScope.ZH,
                        inputSettings = inputSettings,
                        customStyle = customStyle,
                        persistMutex = punctPersistMutex,
                        onActiveScopeUpdated = { updated ->
                            bottomPunctOverrides = updated
                        },
                        onStatusMessage = { statusMsg = it },
                    )
                    if (statusMsg.isNotBlank()) {
                        Text(statusMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                else -> Unit
            }
        }
    } else if (selectedKey != null) {
        val key = selectedKey!!
        var upText by remember(key, values) { mutableStateOf(values["up.$key"].orEmpty()) }
        var downText by remember(key, values) { mutableStateOf(values["down.$key"].orEmpty()) }

        StudioPanelCard(title = "14 键「${key.uppercase()}」", scope = "角标符号、上下滑动作、尺寸圆角、单键皮肤与单键音效") {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = keySubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
            }
            when (keySubTab) {
                1 -> PerKeyGeometryPanel(context, key, "14 键「${key.uppercase()}」", customStyle)
                2 -> PerKeySkinPanel(
                    context = context,
                    keyId = key,
                    label = "14 键「${key.uppercase()}」",
                    customStyle = customStyle,
                    isDark = isDark,
                    activeBrush = skinBrush,
                    bulkLetterKeyIds = FourteenKeySymbols.keys,
                ) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                3 -> PerKeySoundPanel(context, key, "14 键「${key.uppercase()}」", soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
                else -> {
                    PerKeyCornerVisibilitySection(
                        context = context,
                        keyId = key,
                        customStyle = customStyle,
                        globalUp = inputSettings.swipeUpHints,
                        globalDown = inputSettings.swipeDownHints,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    key("fourteen-key-$key") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = upText, onValueChange = { upText = it }, label = { Text("上方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = downText, onValueChange = { downText = it }, label = { Text("下方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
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
                            LetterSwipeBindings.save(context, english = false, bindings = nextSwipes, scope = KeyCustomStyleConfig.SCOPE_FOURTEEN)
                            statusMsg = "已更新 ${key.uppercase()} 键上下滑动作"
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ShortcutActionShowIconsSwitchRow(context, inputSettings)
                }
            }
        }
    }
}

/* ========================================================================== */
/* Tab 4b: 方案自带 / 导入扩展布局（如乱序17键、17键、18键，独立作用域隔离）      */
/* ========================================================================== */

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SectionLayoutStudioTab(
    context: Context,
    layout: KeysConfigHelper.ExtraSectionLayout,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
) {
    val scope = rememberCoroutineScope()
    val sectionScope = remember(layout.section) { KeyCustomStyleConfig.sectionScope(layout.section) }
    val customStyle = rememberKeyCustomStyleConfig().withGeometryScope(sectionScope)
    val sectionKeys = remember(layout.section, layout.rows) {
        com.kingzcheung.xime.settings.SectionLayoutSymbols.keys(layout.rows)
    }
    var values by remember(layout.section, tick) {
        mutableStateOf(KeysConfigHelper.sectionSymbolEditorValues(context, layout.section))
    }
    var swipes by remember(layout.section, tick) {
        mutableStateOf(LetterSwipeBindings.load(context, english = false, scope = sectionScope))
    }
    var bottomPunctOverrides by remember(tick) {
        mutableStateOf(QwertySwipeSymbols.loadBottomPunctuation(context, english = false))
    }
    var selectedKey by rememberSaveable(layout.section) { mutableStateOf<String?>(sectionKeys.firstOrNull()) }
    var selectedFn by rememberSaveable(layout.section) { mutableStateOf<String?>(null) }
    var keySubTab by rememberSaveable(layout.section) { mutableIntStateOf(0) }
    var statusMsg by remember(layout.section) { mutableStateOf("") }
    val reverseSwipe = inputSettings.reverseSymbolSwipe

    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKeySec(targetStyleId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, customStyle.geometryScope, targetStyleId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetStyleId, aBrush, forcePaint)
        }
    }
    fun paintOrSelectSec(targetStyleId: String, onSelect: () -> Unit) {
        if (skinBrush != null || soundBrush != null) applyBrushKeySec(targetStyleId, null) else onSelect()
    }

    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(
            selected = inputSettings.numberRow,
            onClick = { SettingsPreferences.setNumberRowEnabled(context, !inputSettings.numberRow) },
            label = { Text("数字行") },
            modifier = Modifier.settingsSearchAnchor("数字行", bleed = 4.dp, bleedVertical = 4.dp),
        )
    }

    val secGeometry = remember(layout.section, tick) { KeysConfigHelper.sectionGeometry(layout.section) }
    val secShowShift = secGeometry?.shiftKeyEnabled != false
    val secShiftWeight = secGeometry?.shiftKeyWeight ?: 1.4f
    val secDeleteWeight = secGeometry?.deleteKeyWeight ?: 1.4f
    val secBodyMetrics = rememberStudioKeyBodyMetrics(context, inputSettings)
    val secRowHeights = remember(secBodyMetrics, customStyle) {
        secBodyMetrics.previewRowHeightsIntDp(customStyle)
    }

    val activeFn = selectedFn?.let { name -> KeyFunctionTarget.entries.firstOrNull { it.name == name } }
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
        else -> if (activeFn == null) selectedKey else null
    }
    val secUnifiedHost = remember { UnifiedKeyOverlayHost() }
    val unifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark)
    val unifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val secBottomWeights = remember(secBodyMetrics, customStyle, inputSettings) {
        resolveStudioBottomRowWeights(
            bodyMetrics = secBodyMetrics,
            bottomWeights = QwertyBottomRowWeights.Standard,
            customStyle = customStyle,
            inputSettings = inputSettings,
        )
    }

    StudioPanelCard(
        title = "${layout.displayName}交互预览",
        scope = "独立作用域（不与 26 键串色或串滑动动作），点任意键编辑",
    ) {
        skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
        soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }
        StudioBrushKeyboardHost(secUnifiedHost, customStyle, isDark, skinBrush, soundBrush, { id, paint -> applyBrushKeySec(id, paint) }) {
        Column(
            modifier = Modifier.registerUnifiedKeyOverlayHost(secUnifiedHost),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            layout.rows.forEachIndexed { rowIdx, row ->
                val isLastRow = rowIdx == layout.rows.lastIndex && layout.rows.size >= 3
                val rowH = secRowHeights.getOrElse(rowIdx) { 50 }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (isLastRow && secShowShift) {
                        StudioKeyCap(
                            label = "⇧",
                            weight = secShiftWeight * customStyle.widthScaleFor("shift"),
                            selected = activeFn == KeyFunctionTarget.SHIFT,
                            special = true,
                            heightDp = rowH,
                            customStyle = customStyle,
                            styleKeyId = "shift",
                            isDark = isDark,
                        ) { paintOrSelectSec("shift") { selectedKey = null; selectedFn = KeyFunctionTarget.SHIFT.name; statusMsg = "" } }
                    }
                    row.forEach { rawKey ->
                        val key = rawKey.lowercase()
                        val isSel = activeFn == null && selectedKey == key
                        // 与实盘 KeyboardLayout 对齐：section 布局按等宽 1f × 单键宽度倍率排布。
                        val keyWeight = 1f * customStyle.widthScaleFor(key)
                        val defaultBg = studioPreviewKeyBg(
                            customStyle, isDark, special = false, styleKeyId = key,
                            fallback = if (isSel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        )
                        val defaultText = studioPreviewKeyText(customStyle, isDark, special = false, fallback = MaterialTheme.colorScheme.onSurface)
                        val customSkin = customStyle.resolveSkinColors(key, isDark, defaultBg, defaultText)
                        val mergedLetterColors = customStyle.resolveMergedLetterColors(key, isDark)
                        val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(key, isDark), studioKeyImageBucket(key))
                        val keyImgAlpha = customStyle.resolveKeyImageAlpha(key, isDark)
                        val radius = customStyle.resolveCornerRadius(key, 8.dp)
                        val extraInset = (customStyle.geometryFor(key)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
                        val isPaintedSec = isBrushPaintedKey(key)
                        Box(
                            modifier = Modifier
                                .weight(keyWeight.coerceAtLeast(0.45f))
                                .height(rowH.dp)
                                .padding(extraInset)
                                .registerBrushKey(key),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(rowH.dp)
                                    .clickable { paintOrSelectSec(key) { selectedFn = null; selectedKey = key; statusMsg = "" } },
                                shape = keyCapShape(radius),
                                color = customSkin?.first ?: defaultBg,
                                border = when {
                                    isPaintedSec -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                                    isSel -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                    else -> null
                                },
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(rowH.dp)
                                        .drawKeyCapSkinImage(
                                            unifiedOverlayImage = customStyle.previewUnifiedOverlayForKey(isDark, key, unifiedImg),
                                            unifiedOverlayAlpha = unifiedAlpha,
                                            singleKeyImage = keyImg,
                                            singleKeyAlpha = keyImgAlpha,
                                            singleKeyBgOverlay = customStyle.resolveUnifiedLayeredSingleKeyBg(key, isDark, defaultBg),
                                            unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, key),
                                            singleKeyCrop = customStyle.resolveKeyImageCrop(key, isDark),
                                        )
                                ) {
                                    val (boundUp, boundDown) = LetterSwipeBindings.cornerLabels(swipes, key, reverseSwipe)
                                    val (boundUpAct, boundDownAct) = LetterSwipeBindings.cornerActionIds(swipes, key, reverseSwipe)
                                    val boundUpIcon = if (inputSettings.shortcutActionShowIcons) com.kingzcheung.xime.ui.keyboard.ShortcutActionIcons.keyActionIcon(boundUpAct) else null
                                    val boundDownIcon = if (inputSettings.shortcutActionShowIcons) com.kingzcheung.xime.ui.keyboard.ShortcutActionIcons.keyActionIcon(boundDownAct) else null
                                    val studioSubColor = customStyle.paletteFor(isDark).keySubTextArgb?.let {
                                        val c = Color(it)
                                        c.copy(alpha = (c.alpha * inputSettings.cornerHintOpacity).coerceIn(0f, 1f))
                                    }
                                    val cornerColor = studioSubColor
                                        ?: (customSkin?.second ?: defaultText).copy(alpha = 0.72f)
                                    StudioPreviewLetterKeyContent(
                                        label = KeysConfigHelper.sectionKeyDisplayLabel(layout.section, key),
                                        labelColor = customSkin?.second ?: defaultText,
                                        mergedLetterColors = mergedLetterColors,
                                        customStyle = customStyle,
                                        showUp = customStyle.resolveUpCornerVisible(key, inputSettings.swipeUpHints),
                                        upText = boundUp ?: values["up.$key"].orEmpty(),
                                        upIcon = boundUpIcon,
                                        upTint = if (boundUp != null) (studioSubColor ?: MaterialTheme.colorScheme.primary) else cornerColor,
                                        showDown = customStyle.resolveDownCornerVisible(key, inputSettings.swipeDownHints),
                                        downText = boundDown ?: values["down.$key"].orEmpty(),
                                        downIcon = boundDownIcon,
                                        downTint = if (boundDown != null) (studioSubColor ?: MaterialTheme.colorScheme.primary) else cornerColor,
                                    )
                                }
                            }
                        }
                    }
                    if (isLastRow) {
                        StudioKeyCap(
                            label = "⌫",
                            weight = secDeleteWeight * customStyle.widthScaleFor("delete"),
                            selected = activeFn == KeyFunctionTarget.DELETE,
                            special = true,
                            heightDp = rowH,
                            customStyle = customStyle,
                            styleKeyId = "delete",
                            isDark = isDark,
                        ) { paintOrSelectSec("delete") { selectedKey = null; selectedFn = KeyFunctionTarget.DELETE.name; statusMsg = "" } }
                    }
                }
            }
            StudioPreviewBottomRow(
                bottom = secBottomWeights,
                rowHeightDp = secRowHeights[3],
                spacingDp = 4,
                activeFn = activeFn,
                customStyle = customStyle,
                inputSettings = inputSettings,
                isDark = isDark,
                english = false,
                bottomPunctOverrides = bottomPunctOverrides,
                showUpHints = false,
                showDownHints = false,
                onSelectFn = { keyId, target ->
                    paintOrSelectSec(keyId) { selectedKey = null; selectedFn = target.name; statusMsg = "" }
                },
            )
        }
        }
        StudioHiddenBottomKeysBar(
            bottom = secBottomWeights,
            activeFn = activeFn,
            customStyle = customStyle,
            english = false,
            bottomPunctOverrides = bottomPunctOverrides,
            onSelectFn = { keyId, target ->
                paintOrSelectSec(keyId) { selectedKey = null; selectedFn = target.name; statusMsg = "" }
            },
        )
    }

    if (activeFn != null && activeStyleKeyId != null) {
        StudioPanelCard(title = activeFn.title, scope = "${layout.displayName}功能键行为与单键外观") {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = keySubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
            }
            when (keySubTab) {
                1 -> PerKeyGeometryPanel(context, activeStyleKeyId, activeFn.title, customStyle)
                2 -> PerKeySkinPanel(
                    context = context,
                    keyId = activeStyleKeyId,
                    label = activeFn.title,
                    customStyle = customStyle,
                    isDark = isDark,
                    activeBrush = skinBrush,
                    hideFunctionKeyHints = inputSettings.hideFunctionKeyHints,
                    bulkLetterKeyIds = sectionKeys,
                ) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                3 -> PerKeySoundPanel(context, activeStyleKeyId, activeFn.title, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
                else -> when (activeFn) {
                    KeyFunctionTarget.SHIFT -> StudioSwitchRow("Shift 键分词", "打拼音时点按 Shift 插入分词符「'」", inputSettings.shiftSyllableSplit) { enabled ->
                        var applied: com.kingzcheung.xime.ui.keyboard.GestureToggleResult? = null
                        KeyboardInputPreferences.update(context) {
                            val res = com.kingzcheung.xime.ui.keyboard.InputGestureConflicts.setShiftSyllableSplit(this, enabled)
                            applied = res
                            res.settings
                        }
                        val result = applied ?: return@StudioSwitchRow
                        if (result.clearAuxCode) {
                            val appCtx = context.applicationContext
                            com.kingzcheung.xime.settings.SpellingPatches.setAuxCode(appCtx, null)
                            scope.launch(Dispatchers.IO) { runCatching { com.kingzcheung.xime.settings.SpellingPatches.apply(appCtx) } }
                        }
                        result.conflictNotice?.let { notice ->
                            android.widget.Toast.makeText(context, notice, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    KeyFunctionTarget.DELETE -> {
                        StudioSwitchRow("编码时清空全部", "未开启时仅清空当前拼音编码", inputSettings.clearAllWhileComposing) {
                            KeyboardInputPreferences.update(context) { copy(clearAllWhileComposing = it) }
                        }
                        StudioSwitchRow("仅清空光标前内容", "开启后清空只删光标之前，保留光标后正文", inputSettings.clearBeforeCursorOnly) {
                            KeyboardInputPreferences.update(context) { copy(clearBeforeCursorOnly = it) }
                        }
                    }
                    KeyFunctionTarget.SYMBOL, KeyFunctionTarget.NUMBER -> {
                        val isSym = activeFn == KeyFunctionTarget.SYMBOL
                        StudioSwitchRow(
                            title = if (isSym) "按住 !@# 作为 Ctrl 快捷键" else "按住 123 作为 Ctrl 快捷键",
                            subtitle = "按住后滑向或另一手指点按字母键执行复制/粘贴/撤销等快捷动作",
                            checked = if (isSym) inputSettings.symbolKeyCtrlEnabled else inputSettings.numberKeyCtrlEnabled,
                        ) { enabled ->
                            if (isSym) KeyboardInputPreferences.update(context) { copy(symbolKeyCtrlEnabled = enabled) }
                            else KeyboardInputPreferences.update(context) { copy(numberKeyCtrlEnabled = enabled) }
                        }
                    }
                    KeyFunctionTarget.COMMA, KeyFunctionTarget.PERIOD -> {
                        val isComma = activeFn == KeyFunctionTarget.COMMA
                        StudioSwitchRow(
                            if (isComma) "隐藏「，」逗号键" else "隐藏「。」句号键",
                            "隐藏后由空格键自动补宽；可在上方「已隐藏底排键」中点击恢复显示",
                            if (isComma) !inputSettings.qwertyCommaKey else !inputSettings.qwertyPeriodKey,
                        ) { hidden ->
                            if (isComma) KeyboardInputPreferences.update(context) { copy(qwertyCommaKey = !hidden) }
                            else KeyboardInputPreferences.update(context) { copy(qwertyPeriodKey = !hidden) }
                        }
                    }
                    else -> Text(
                        "可切换到上方「尺寸圆角」「单键皮肤」或「单键音效」自定义此功能键。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    } else if (selectedKey != null) {
        val key = selectedKey!!
        var upText by remember(layout.section, key, values) { mutableStateOf(values["up.$key"].orEmpty()) }
        var downText by remember(layout.section, key, values) { mutableStateOf(values["down.$key"].orEmpty()) }
        StudioPanelCard(title = "${layout.displayName}「${key.uppercase()}」", scope = "独立角标符号、上下滑动作、尺寸圆角、单键皮肤与音效") {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                SettingsChoiceChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = keySubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
            }
            when (keySubTab) {
                1 -> PerKeyGeometryPanel(context, key, "${layout.displayName}「${key.uppercase()}」", customStyle)
                2 -> PerKeySkinPanel(
                    context = context,
                    keyId = key,
                    label = "${layout.displayName}「${key.uppercase()}」",
                    customStyle = customStyle,
                    isDark = isDark,
                    activeBrush = skinBrush,
                    bulkLetterKeyIds = sectionKeys,
                ) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                3 -> PerKeySoundPanel(context, key, "${layout.displayName}「${key.uppercase()}」", soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
                else -> {
                    PerKeyCornerVisibilitySection(
                        context = context,
                        keyId = key,
                        customStyle = customStyle,
                        globalUp = inputSettings.swipeUpHints,
                        globalDown = inputSettings.swipeDownHints,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    key("section-${layout.section}-$key") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = upText, onValueChange = { upText = it }, label = { Text("上方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = downText, onValueChange = { downText = it }, label = { Text("下方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            val existing = com.kingzcheung.xime.settings.SectionLayoutSymbols.load(context, layout.section, layout.rows)
                            val nextOverrides = existing + ("up.$key" to upText) + ("down.$key" to downText)
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    com.kingzcheung.xime.settings.SectionLayoutSymbols.save(context, layout.section, layout.rows, nextOverrides)
                                }
                                values = KeysConfigHelper.sectionSymbolEditorValues(context, layout.section)
                                statusMsg = "已保存"
                            }
                        }) { Text("保存此键") }
                        TextButton(onClick = {
                            val existing = com.kingzcheung.xime.settings.SectionLayoutSymbols.load(context, layout.section, layout.rows)
                            val nextOverrides = existing - setOf("up.$key", "down.$key")
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    com.kingzcheung.xime.settings.SectionLayoutSymbols.save(context, layout.section, layout.rows, nextOverrides)
                                }
                                values = KeysConfigHelper.sectionSymbolEditorValues(context, layout.section)
                                statusMsg = "已恢复默认符号"
                            }
                        }) { Text("恢复默认") }
                        if (statusMsg.isNotBlank()) Text(statusMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    QwertyLetterSwipeActionSection(
                        letter = key,
                        swipes = swipes,
                        reverseSwipe = reverseSwipe,
                        allowedDirections = if (key.length == 2) listOf("up", "down") else listOf("up", "down", "left", "right"),
                        onUpdateSwipe = { slot, actionId ->
                            val nextSwipes = if (actionId.isEmpty()) swipes - slot else swipes + (slot to actionId)
                            swipes = nextSwipes
                            LetterSwipeBindings.save(context, english = false, bindings = nextSwipes, scope = sectionScope)
                            statusMsg = "已更新 ${key.uppercase()} 键滑动动作"
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ShortcutActionShowIconsSwitchRow(context, inputSettings)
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
    var layouts by remember { mutableStateOf(CustomKeyboardLayouts.load(context)) }
    var activeId by rememberSaveable { mutableStateOf(layouts.firstOrNull()?.id) }
    var draft by remember { mutableStateOf(layouts.firstOrNull { it.id == activeId } ?: layouts.firstOrNull()) }
    // 0: 排布与键宽 1: 符号与滑动动作 2: 尺寸与圆角 3: 单键皮肤
    var editTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedFn by rememberSaveable { mutableStateOf<String?>(null) }
    var fnSubTab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        when {
            "第二排两侧留白" in keys -> {
                selectedKey = null
                selectedFn = KeyFunctionTarget.ROW2_LEFT_GAP.name
                fnSubTab = 0
            }
            "单键音效" in keys -> {
                if (selectedFn != null) {
                    fnSubTab = 3
                } else {
                    if (selectedKey == null) {
                        selectedKey = draft?.rows?.firstOrNull()?.firstOrNull()
                    }
                    editTab = 4
                }
            }
        }
    }
    var swapSourceKey by rememberSaveable { mutableStateOf<String?>(null) }
    var symbolValues by remember(activeId, editTab) {
        val layout = draft
        mutableStateOf(
            if (layout != null && CustomLayoutSymbols.hasEditableSymbols(layout)) CustomLayoutSymbols.load(context, layout)
            else emptyMap()
        )
    }
    var swipes by remember(tick) {
        mutableStateOf(LetterSwipeBindings.load(context, english = false, scope = KeyCustomStyleConfig.SCOPE_CUSTOM))
    }
    var bottomPunctOverrides by remember(tick) {
        mutableStateOf(QwertySwipeSymbols.loadBottomPunctuation(context, english = false))
    }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    val reverseSwipe = inputSettings.reverseSymbolSwipe

    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKeyCustom(targetStyleId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, customStyle.geometryScope, targetStyleId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetStyleId, aBrush, forcePaint)
        }
    }
    fun paintOrSelectCustom(targetStyleId: String, onSelect: () -> Unit) {
        if (skinBrush != null || soundBrush != null) applyBrushKeyCustom(targetStyleId, null) else onSelect()
    }

    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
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

    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(
            selected = inputSettings.numberRow,
            onClick = { SettingsPreferences.setNumberRowEnabled(context, !inputSettings.numberRow) },
            label = { Text("数字行") },
            modifier = Modifier.settingsSearchAnchor("数字行", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = inputSettings.evenMergedKeys,
            onClick = { SettingsPreferences.setEvenMergedKeysEnabled(context, !inputSettings.evenMergedKeys) },
            label = { Text("合键均匀排布") },
            modifier = Modifier.settingsSearchAnchor("合并键均匀排布", bleed = 4.dp, bleedVertical = 4.dp),
        )
        SettingsChoiceChip(
            selected = inputSettings.fourteenLetterSwipe,
            onClick = { KeyboardInputPreferences.update(context) { copy(fourteenLetterSwipe = !inputSettings.fourteenLetterSwipe) } },
            label = { Text("双字母左右滑") },
            modifier = Modifier.settingsSearchAnchor("左右滑动选字母", bleed = 4.dp, bleedVertical = 4.dp),
        )
        if (inputSettings.fourteenLetterSwipe) {
            SettingsChoiceChip(
                selected = inputSettings.flickDirectionDisc,
                onClick = { KeyboardInputPreferences.update(context) { copy(flickDirectionDisc = !flickDirectionDisc) } },
                label = { Text("拂动方向圆盘") },
                modifier = Modifier.settingsSearchAnchor("拂动时显示方向圆盘", bleed = 4.dp, bleedVertical = 4.dp),
            )
        }
    }

    val activeFn = KeyFunctionTarget.entries.firstOrNull { it.name == selectedFn }
    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }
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
    var selectedNumRowIndexCustom by rememberSaveable { mutableIntStateOf(0) }
    var selectedNumRowIdCustom by rememberSaveable { mutableStateOf("numrow_1") }
    var selectedNumRowLabelCustom by rememberSaveable { mutableStateOf("1") }

    val customUnifiedHost = remember { UnifiedKeyOverlayHost() }
    val customUnifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark)
    val customUnifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val customBodyMetrics = rememberStudioKeyBodyMetrics(context, inputSettings)
    val customRowHeights = remember(customBodyMetrics, customStyle) {
        customBodyMetrics.previewRowHeightsIntDp(customStyle)
    }
    val customBottomWeights = remember(customBodyMetrics, customStyle, inputSettings) {
        resolveStudioBottomRowWeights(
            bodyMetrics = customBodyMetrics,
            bottomWeights = QwertyBottomRowWeights.Standard,
            customStyle = customStyle,
            inputSettings = inputSettings,
        )
    }
    StudioBrushKeyboardHost(customUnifiedHost, customStyle, isDark, skinBrush, soundBrush, { id, paint -> applyBrushKeyCustom(id, paint) }) {
    Column(
        modifier = Modifier.registerUnifiedKeyOverlayHost(customUnifiedHost),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (inputSettings.numberRow) {
            StudioNumberRowPreview(
                keys = inputSettings.numberRowKeys(),
                slotConfigs = inputSettings.numberRowSlotConfigs,
                selectedIndex = if (activeFn == KeyFunctionTarget.NUMBER_ROW) selectedNumRowIndexCustom else null,
                cornerHintOpacity = inputSettings.cornerHintOpacity,
                shortcutActionShowIcons = inputSettings.shortcutActionShowIcons,
                customStyle = customStyle,
                isDark = isDark,
                onKeyClick = { idx, styleId, label ->
                    paintOrSelectCustom(styleId) {
                        selectedKey = null
                        selectedFn = KeyFunctionTarget.NUMBER_ROW.name
                        selectedNumRowIndexCustom = idx
                        selectedNumRowIdCustom = styleId
                        selectedNumRowLabelCustom = label
                        swapSourceKey = null
                        msg = ""
                    }
                },
                onAddClick = {
                    val addedIdx = com.kingzcheung.xime.settings.NumberRowBindings.addSlot(context)
                    val (updatedKeys, updatedConfigs) = com.kingzcheung.xime.settings.NumberRowBindings.loadSlots(context)
                    val raw = updatedKeys.getOrNull(addedIdx).orEmpty()
                    val cfg = updatedConfigs.getOrNull(addedIdx) ?: com.kingzcheung.xime.settings.NumberRowSlotConfig()
                    val styleId = KeyCustomStyleConfig.numberRowKeyId(addedIdx, raw)
                    val label = com.kingzcheung.xime.settings.NumberRowBindings.resolvedTapDisplayLabel(raw, cfg)
                    selectedKey = null
                    selectedFn = KeyFunctionTarget.NUMBER_ROW.name
                    selectedNumRowIndexCustom = addedIdx
                    selectedNumRowIdCustom = styleId
                    selectedNumRowLabelCustom = label
                    swapSourceKey = null
                    msg = ""
                },
            )
        }

        val customFrame = letterKeyboardFrame(current.rows.map { r -> r.filter { it != CustomKeyboardLayout.EMPTY_SLOT } })

        @Composable
        fun RowScope.CustomPreviewKeyCap(key: String, keyWeight: Float, rowHeightDp: Int) {
            val isSel = activeFn == null && selectedKey == key
            val isSwapSrc = swapSourceKey == key
            val defaultBg = studioPreviewKeyBg(
                customStyle, isDark, special = false, styleKeyId = key,
                fallback = if (isSel || isSwapSrc) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            )
            val defaultText = studioPreviewKeyText(customStyle, isDark, special = false, fallback = MaterialTheme.colorScheme.onSurface)
            val customSkin = customStyle.resolveSkinColors(key, isDark, defaultBg, defaultText)
            val mergedLetterColors = customStyle.resolveMergedLetterColors(key, isDark)
            val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(key, isDark), studioKeyImageBucket(key))
            val keyImgAlpha = customStyle.resolveKeyImageAlpha(key, isDark)
            val radius = customStyle.resolveCornerRadius(key, 8.dp)
            val extraInset = (customStyle.geometryFor(key)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
            val (boundUp, boundDown) = LetterSwipeBindings.cornerLabels(swipes, key, reverseSwipe)
            val (boundUpActCustom, boundDownActCustom) = LetterSwipeBindings.cornerActionIds(swipes, key, reverseSwipe)
            val boundUpIconCustom = if (inputSettings.shortcutActionShowIcons) com.kingzcheung.xime.ui.keyboard.ShortcutActionIcons.keyActionIcon(boundUpActCustom) else null
            val boundDownIconCustom = if (inputSettings.shortcutActionShowIcons) com.kingzcheung.xime.ui.keyboard.ShortcutActionIcons.keyActionIcon(boundDownActCustom) else null
            val isPaintedCustom = isBrushPaintedKey(key)
            Box(
                modifier = Modifier
                    .weight(keyWeight.coerceAtLeast(0.45f))
                    .height(rowHeightDp.dp)
                    .padding(extraInset)
                    .registerBrushKey(key),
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
                    shape = keyCapShape(radius),
                    color = customSkin?.first ?: defaultBg,
                    border = when {
                        isPaintedCustom -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                        isSwapSrc -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                        isSel -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        else -> null
                    },
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .drawKeyCapSkinImage(
                                unifiedOverlayImage = customStyle.previewUnifiedOverlayForKey(isDark, key, customUnifiedImg),
                                unifiedOverlayAlpha = customUnifiedAlpha,
                                singleKeyImage = keyImg,
                                singleKeyAlpha = keyImgAlpha,
                                singleKeyBgOverlay = customStyle.resolveUnifiedLayeredSingleKeyBg(key, isDark, defaultBg),
                                unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, key),
                                singleKeyCrop = customStyle.resolveKeyImageCrop(key, isDark),
                            )
                    ) {
                        val studioSubColorCustom = customStyle.paletteFor(isDark).keySubTextArgb?.let {
                            val c = Color(it)
                            c.copy(alpha = (c.alpha * inputSettings.cornerHintOpacity).coerceIn(0f, 1f))
                        }
                        val cornerColorCustom = studioSubColorCustom
                            ?: (customSkin?.second ?: defaultText).copy(alpha = 0.72f)
                        val showDownSymbol = editTab == 1 || boundDown != null
                        StudioPreviewLetterKeyContent(
                            label = key.uppercase(),
                            labelColor = customSkin?.second ?: defaultText,
                            mergedLetterColors = mergedLetterColors,
                            customStyle = customStyle,
                            showUp = (editTab == 1 || boundUp != null) && customStyle.resolveUpCornerVisible(key, inputSettings.swipeUpHints),
                            upText = boundUp ?: symbolValues["up.$key"].orEmpty(),
                            upIcon = boundUpIconCustom,
                            upTint = if (boundUp != null) (studioSubColorCustom ?: MaterialTheme.colorScheme.primary) else cornerColorCustom,
                            showDown = if (showDownSymbol) customStyle.resolveDownCornerVisible(key, inputSettings.swipeDownHints) else true,
                            downText = if (showDownSymbol) (boundDown ?: symbolValues["down.$key"].orEmpty()) else "${"%.1f".format(current.widthOf(key))}",
                            downIcon = if (showDownSymbol) boundDownIconCustom else null,
                            downTint = if (showDownSymbol) {
                                if (boundDown != null) (studioSubColorCustom ?: MaterialTheme.colorScheme.primary) else cornerColorCustom
                            } else {
                                customSkin?.second?.copy(alpha = 0.72f) ?: MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            downCenterOverride = !showDownSymbol,
                        )
                    }
                }
            }
        }

        current.rows.forEachIndexed { rowIdx, row ->
            val visibleKeys = row.filter { it != CustomKeyboardLayout.EMPTY_SLOT }
            val rowH = customRowHeights.getOrElse(rowIdx) { 50 }
            fun previewBaseWidth(key: String): Float =
                current.widths[key] ?: letterKeySpan(key, true, inputSettings.evenMergedKeys)
            val units = visibleKeys.sumOf { current.widthOf(it).toDouble() }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (rowIdx == 2) {
                    // 与实盘 KeyboardLayout 对齐：标准字母帧用 (10 - rowUnits[2]) / 2，非标准帧用 1.4f。
                    val sideWeight = if (customFrame != null) ((10f - customFrame.rowUnits[2]) * 0.5f).coerceAtLeast(1.0f) else 1.4f
                    val middleWeight = customFrame?.rowUnits?.get(2)?.toFloat()
                        ?: visibleKeys.sumOf { (previewBaseWidth(it) * customStyle.widthScaleFor(it)).toDouble() }.toFloat().coerceAtLeast(1f)
                    StudioKeyCap(
                        label = "⇧",
                        weight = sideWeight * customStyle.widthScaleFor("shift"),
                        selected = activeFn == KeyFunctionTarget.SHIFT,
                        special = true,
                        heightDp = rowH,
                        customStyle = customStyle,
                        styleKeyId = "shift",
                        isDark = isDark,
                    ) { paintOrSelectCustom("shift") { selectedKey = null; selectedFn = KeyFunctionTarget.SHIFT.name; swapSourceKey = null; msg = "" } }
                    Row(Modifier.weight(middleWeight), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        visibleKeys.forEach { key ->
                            CustomPreviewKeyCap(key, previewBaseWidth(key) * customStyle.widthScaleFor(key), rowH)
                        }
                    }
                    StudioKeyCap(
                        label = "⌫",
                        weight = sideWeight * customStyle.widthScaleFor("delete"),
                        selected = activeFn == KeyFunctionTarget.DELETE,
                        special = true,
                        heightDp = rowH,
                        customStyle = customStyle,
                        styleKeyId = "delete",
                        isDark = isDark,
                    ) { paintOrSelectCustom("delete") { selectedKey = null; selectedFn = KeyFunctionTarget.DELETE.name; swapSourceKey = null; msg = "" } }
                } else {
                    // 第二排有留白时（非蜂窝、非 10 键满宽），两侧占位格常驻便于直接切换留白模式，与实盘对齐。
                    val halfGap = if (rowIdx == 1 && customFrame != null) {
                        ((10f - customFrame.rowUnits[1]) * 0.5f).coerceAtLeast(0f)
                    } else if (units < rowUnitsMax - 1e-3) {
                        ((rowUnitsMax - units) / 2.0).toFloat()
                    } else 0f
                    val showRow2GapChips = rowIdx == 1 && !current.honeycomb && halfGap > 0f && visibleKeys.size >= 2
                    val row2FallbackGlobal = isStandardNineKeyRow1(
                        visibleKeys,
                        customWidths = visibleKeys.associateWith { key ->
                            (current.widths[key] ?: 1f) * customStyle.widthScaleFor(key.lowercase())
                        },
                    )
                    if (showRow2GapChips) {
                        Row2GapEdgeChip(
                            mode = customStyle.effectiveRow2LeftGapMode(row2FallbackGlobal),
                            isLeft = true,
                            edgeKeyLabel = visibleKeys.first().uppercase(),
                            selected = activeFn == KeyFunctionTarget.ROW2_LEFT_GAP,
                            weight = halfGap,
                            heightDp = rowH,
                        ) {
                            selectedKey = null
                            selectedFn = KeyFunctionTarget.ROW2_LEFT_GAP.name
                            swapSourceKey = null
                            msg = ""
                        }
                    } else if (halfGap > 0f) {
                        Spacer(Modifier.weight(halfGap))
                    }
                    val rawSpans = visibleKeys.map { (previewBaseWidth(it) * customStyle.widthScaleFor(it)).coerceAtLeast(0.45f) }
                    val rawSum = rawSpans.sum().coerceAtLeast(0.01f)
                    val targetRowTotal = if (rowIdx == 1 && customFrame != null) {
                        (10f - halfGap * 2f).coerceAtLeast(1f)
                    } else {
                        (rowUnitsMax.toFloat() - halfGap * 2f).coerceAtLeast(1f)
                    }
                    Row(Modifier.weight(targetRowTotal), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        visibleKeys.forEachIndexed { idx, key ->
                            val w = rawSpans[idx] / rawSum * targetRowTotal
                            CustomPreviewKeyCap(key, w, rowH)
                        }
                    }
                    if (showRow2GapChips) {
                        Row2GapEdgeChip(
                            mode = customStyle.effectiveRow2RightGapMode(row2FallbackGlobal),
                            isLeft = false,
                            edgeKeyLabel = visibleKeys.last().uppercase(),
                            selected = activeFn == KeyFunctionTarget.ROW2_RIGHT_GAP,
                            weight = halfGap,
                            heightDp = rowH,
                        ) {
                            selectedKey = null
                            selectedFn = KeyFunctionTarget.ROW2_RIGHT_GAP.name
                            swapSourceKey = null
                            msg = ""
                        }
                    } else if (halfGap > 0f) {
                        Spacer(Modifier.weight(halfGap))
                    }
                }
            }
        }

        StudioPreviewBottomRow(
            bottom = customBottomWeights,
            rowHeightDp = customRowHeights[3],
            spacingDp = 3,
            activeFn = activeFn,
            customStyle = customStyle,
            inputSettings = inputSettings,
            isDark = isDark,
            english = false,
            bottomPunctOverrides = bottomPunctOverrides,
            showUpHints = true,
            showDownHints = true,
            onSelectFn = { keyId, target ->
                paintOrSelectCustom(keyId) { selectedKey = null; selectedFn = target.name; swapSourceKey = null; msg = "" }
            },
        )
    }
    }
    StudioHiddenBottomKeysBar(
        bottom = customBottomWeights,
        activeFn = activeFn,
        customStyle = customStyle,
        english = false,
        bottomPunctOverrides = bottomPunctOverrides,
        onSelectFn = { keyId, target ->
            paintOrSelectCustom(keyId) { selectedKey = null; selectedFn = target.name; swapSourceKey = null; msg = "" }
        },
    )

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
    val customRow1Keys = current.rows.getOrNull(1)?.filter { it != CustomKeyboardLayout.EMPTY_SLOT }.orEmpty()
    val customLeftKeyLabel = customRow1Keys.firstOrNull()?.uppercase() ?: "首键"
    val customRightKeyLabel = customRow1Keys.lastOrNull()?.uppercase() ?: "尾键"
    val customRow2FallbackGlobal = isStandardNineKeyRow1(
        customRow1Keys,
        customWidths = customRow1Keys.associateWith { key ->
            (current.widths[key] ?: 1f) * customStyle.widthScaleFor(key.lowercase())
        },
    )
    val activeFnTitleCustom = when (activeFn) {
        KeyFunctionTarget.NUMBER_ROW -> "数字行「$selectedNumRowLabelCustom」"
        KeyFunctionTarget.ROW2_LEFT_GAP -> "第二排左侧留白 ($customLeftKeyLabel 键左)"
        KeyFunctionTarget.ROW2_RIGHT_GAP -> "第二排右侧留白 ($customRightKeyLabel 键右)"
        else -> activeFn?.title.orEmpty()
    }

    if (activeFn != null) {
        StudioPanelCard(
            title = activeFnTitleCustom,
            scope = "自定义布局功能键行为、隐藏与单键外观",
            headerActions = if (activeFn == KeyFunctionTarget.NUMBER_ROW) ({
                NumberRowHeaderActions(
                    context = context,
                    slotIndex = selectedNumRowIndexCustom,
                    inputSettings = inputSettings,
                    onSelectionChange = { newIdx, newStyleId, newLabel ->
                        selectedNumRowIndexCustom = newIdx
                        selectedNumRowIdCustom = newStyleId
                        selectedNumRowLabelCustom = newLabel
                    },
                )
            }) else null,
        ) {
            if (activeFnStyleId != null) {
                ScrollableRowWithHint {
                    SettingsChoiceChip(selected = fnSubTab == 0, onClick = { fnSubTab = 0 }, label = { Text("按键功能") })
                    SettingsChoiceChip(selected = fnSubTab == 1, onClick = { fnSubTab = 1 }, label = { Text("尺寸圆角") })
                    SettingsChoiceChip(selected = fnSubTab == 2, onClick = { fnSubTab = 2 }, label = { Text("单键皮肤") })
                    SettingsChoiceChip(selected = fnSubTab == 3, onClick = { fnSubTab = 3 }, label = { Text("单键音效") })
                }
            }
            if (activeFnStyleId != null && fnSubTab == 1) {
                PerKeyGeometryPanel(context, activeFnStyleId, activeFnTitleCustom, customStyle)
            } else if (activeFnStyleId != null && fnSubTab == 2) {
                PerKeySkinPanel(context, activeFnStyleId, activeFnTitleCustom, customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
            } else if (activeFnStyleId != null && fnSubTab == 3) {
                PerKeySoundPanel(context, activeFnStyleId, activeFnTitleCustom, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
            } else when (activeFn) {
                KeyFunctionTarget.SHIFT -> ShiftKeyPanel(context, inputSettings)
                KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings)
                KeyFunctionTarget.SYMBOL -> SymbolKeyPanel(context, inputSettings, "symbol", customStyle)
                KeyFunctionTarget.NUMBER -> SymbolKeyPanel(context, inputSettings, "number", customStyle)
                KeyFunctionTarget.LANGUAGE -> LanguageKeyPanel(context, inputSettings, customStyle)
                KeyFunctionTarget.SPACE -> SpaceKeyPanel(context, inputSettings)
                KeyFunctionTarget.ENTER -> EnterKeyPanel(context, tick)
                KeyFunctionTarget.NUMBER_ROW -> {
                    NumberRowSingleKeyPanel(
                        context = context,
                        slotIndex = selectedNumRowIndexCustom,
                        inputSettings = inputSettings,
                        onSelectionChange = { newIdx, newStyleId, newLabel ->
                            selectedNumRowIndexCustom = newIdx
                            selectedNumRowIdCustom = newStyleId
                            selectedNumRowLabelCustom = newLabel
                        },
                    )
                }
                KeyFunctionTarget.ROW2_LEFT_GAP, KeyFunctionTarget.ROW2_RIGHT_GAP -> Row2EdgeGapPanel(
                    context = context,
                    isLeft = activeFn == KeyFunctionTarget.ROW2_LEFT_GAP,
                    customStyle = customStyle,
                    leftKeyLabel = customLeftKeyLabel,
                    rightKeyLabel = customRightKeyLabel,
                    fallbackToGlobal = customRow2FallbackGlobal,
                    scopeHint = if (customRow2FallbackGlobal) {
                        "自定义布局独立保存；当前第二排为 9 个单字母且未改宽，未单独修改时沿用 26 键设置。上方预览中的占位格保持常驻，方便随时切换。"
                    } else {
                        "自定义布局独立保存，与 26 键互不影响；选择「整排均分填满」并同步到另一侧后，再调整首尾或单键宽度即可自然对齐。上方预览中的占位格保持常驻，方便随时切换。"
                    },
                )
                KeyFunctionTarget.COMMA, KeyFunctionTarget.PERIOD -> {
                    val isComma = activeFn == KeyFunctionTarget.COMMA
                    val keyId = if (isComma) "comma" else "period"
                    val punctPersistMutex = remember { Mutex() }
                    BottomPunctuationKeyEditorPanel(
                        context = context,
                        isComma = isComma,
                        defaultScope = QwertySwipeSymbols.BottomPunctuationScope.ZH,
                        inputSettings = inputSettings,
                        customStyle = customStyle,
                        persistMutex = punctPersistMutex,
                        onActiveScopeUpdated = { updated ->
                            bottomPunctOverrides = updated
                        },
                        onStatusMessage = { msg = it },
                        hideControl = {
                            HideKeySwitchRow(context, keyId, if (isComma) "底排逗号" else "底排句号", customStyle)
                        },
                    )
                    if (msg.isNotBlank()) {
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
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
                SettingsChoiceChip(selected = editTab == 2, onClick = { editTab = 2 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = editTab == 3, onClick = { editTab = 3 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = editTab == 4, onClick = { editTab = 4 }, label = { Text("单键音效") })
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
                            onReset = if (kotlin.math.abs(current.widthOf(sel) - sel.length.toFloat()) > 0.05f) ({
                                draft = current.withWidth(sel, sel.length.toFloat())
                            }) else null,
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
                    val isSavedLayout = layouts.any { it.id == current.id }
                    var confirmDeleteLayout by remember(current.id) { mutableStateOf(false) }
                    if (confirmDeleteLayout) {
                        AlertDialog(
                            onDismissRequest = { confirmDeleteLayout = false },
                            title = { Text("删除自定义布局") },
                            text = { Text("确定删除「${current.name}」吗？删除后该布局的排布与按键配置将一并移除。") },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        confirmDeleteLayout = false
                                        busy = true
                                        msg = "正在删除布局..."
                                        scope.launch {
                                            runCatching {
                                                withContext(Dispatchers.IO) {
                                                    CustomKeyboardLayouts.delete(context, current.id)
                                                    CustomKeyboardLayouts.load(context)
                                                }
                                            }.onSuccess { reloaded ->
                                                layouts = reloaded
                                                val next = reloaded.firstOrNull()
                                                activeId = next?.id
                                                draft = next
                                                selectedKey = null
                                                selectedFn = null
                                                swapSourceKey = null
                                                msg = "已删除布局"
                                            }.onFailure { msg = "删除失败：${it.message}" }
                                            busy = false
                                        }
                                    },
                                ) { Text("删除", color = MaterialTheme.colorScheme.error) }
                            },
                            dismissButton = {
                                TextButton(onClick = { confirmDeleteLayout = false }) { Text("取消") }
                            },
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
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
                        if (isSavedLayout) {
                            OutlinedButton(
                                enabled = !busy,
                                onClick = { confirmDeleteLayout = true },
                                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                modifier = Modifier.testTag("custom-layout-delete"),
                            ) { Text("删除布局") }
                        } else {
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    val fallback = layouts.firstOrNull()
                                    activeId = fallback?.id
                                    draft = fallback
                                    selectedKey = null
                                    selectedFn = null
                                    swapSourceKey = null
                                    msg = "已放弃草稿"
                                },
                            ) { Text("放弃草稿", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                    if (msg.isNotBlank()) Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                1 -> {
                    if (sel != null) {
                        PerKeyCornerVisibilitySection(
                            context = context,
                            keyId = sel,
                            customStyle = customStyle,
                            globalUp = inputSettings.swipeUpHints,
                            globalDown = inputSettings.swipeDownHints,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        if (CustomLayoutSymbols.canEditSymbol(current, sel)) {
                            var upText by remember(sel, symbolValues) { mutableStateOf(symbolValues["up.$sel"].orEmpty()) }
                            var downText by remember(sel, symbolValues) { mutableStateOf(symbolValues["down.$sel"].orEmpty()) }
                            key("custom-symbol-$sel") {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = upText, onValueChange = { upText = it }, label = { Text("上方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = downText, onValueChange = { downText = it }, label = { Text("下方符号") }, singleLine = true, modifier = Modifier.weight(1f))
                                }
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
                        if (sel.all { it in 'a'..'z' } || (sel == ";" && current.hasSemicolon())) {
                            val dirs = if (sel.length == 2 || current.mergedGroups.isNotEmpty() || sel == ";") {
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
                                    LetterSwipeBindings.save(context, english = false, bindings = nextSwipes, scope = KeyCustomStyleConfig.SCOPE_CUSTOM)
                                    msg = "已更新 ${sel.uppercase()} 键滑动动作"
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            ShortcutActionShowIconsSwitchRow(context, inputSettings)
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
                3 -> {
                    if (sel != null) {
                        PerKeySkinPanel(
                            context = context,
                            keyId = sel,
                            label = "按键「${sel.uppercase()}」",
                            customStyle = customStyle,
                            isDark = isDark,
                            activeBrush = skinBrush,
                            bulkLetterKeyIds = CustomLayoutSymbols.keys(current),
                        ) {
                            skinBrush = it
                            if (it != null) soundBrush = null
                        }
                    } else {
                        Text("先点上方示意图中的任意按键，即可编辑独立背景色、文字色、贴图与格式刷。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                else -> {
                    if (sel != null) {
                        PerKeySoundPanel(context, sel, "按键「${sel.uppercase()}」", soundBrush) {
                            soundBrush = it
                            if (it != null) skinBrush = null
                        }
                    } else {
                        Text("先点上方示意图中的任意按键，即可设置此键的独立音频与音效格式刷。",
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
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        if ("单键音效" in keys) {
            keySubTab = 2
        }
    }
    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        when {
            keys.any { it in setOf("数字键盘返回键与 123 同位", "数字键盘互换符号与返回键", "左下角互换「返回」与「!@#」") } -> {
                selectedTarget = "back"
                keySubTab = 0
            }
            "单键音效" in keys -> {
                if (selectedTarget == "side_number") selectedTarget = "num_5"
                keySubTab = 3
            }
        }
    }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKeyNumber(targetStyleId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, customStyle.geometryScope, targetStyleId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetStyleId, aBrush, forcePaint)
        }
    }
    fun paintOrSelectNumber(targetStyleId: String, onSelect: () -> Unit) {
        if (skinBrush != null || soundBrush != null) applyBrushKeyNumber(targetStyleId, null) else onSelect()
    }

    var autoNumberKeyboard by remember(tick) {
        mutableStateOf(SettingsPreferences.isAutoNumberKeyboardEnabled(context))
    }
    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(
            selected = autoNumberKeyboard,
            onClick = {
                autoNumberKeyboard = !autoNumberKeyboard
                SettingsPreferences.setAutoNumberKeyboardEnabled(context, autoNumberKeyboard)
            },
            label = { Text("数字框自动数字键盘") },
            modifier = Modifier.settingsSearchAnchor("数字框自动数字键盘", bleed = 4.dp, bleedVertical = 4.dp),
        )
    }

    Column(
        modifier = Modifier.settingsSearchAnchor("数字键盘空格位置", bleed = 4.dp, bleedVertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("空格位置", style = MaterialTheme.typography.labelLarge)
        ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
            com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.entries.forEach { pos ->
                SettingsChoiceChip(
                    selected = inputSettings.numberKeyboardSpacePosition == pos,
                    onClick = {
                        KeyboardInputPreferences.update(context) { copy(numberKeyboardSpacePosition = pos) }
                    },
                    label = { Text(pos.label) },
                )
            }
        }
    }

    Text(
        "点左栏改算术符号，点任意数字键或功能键可调节尺寸圆角、单键皮肤与单键音效（均支持格式刷复制）。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }

    // 与实盘 NumberKeyboardLayout 共用权重与互换逻辑，预览与实盘比例严格一致。
    val numRowH = 52
    val numRailH = numRowH * 3 + 4 * 2
    val numWeights = com.kingzcheung.xime.ui.keyboard.numberKeyboardWeights()
    val spacePosition = inputSettings.numberKeyboardSpacePosition
    val swapSpaceDot = spacePosition == com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.DOT
    val swapSpaceReturn = spacePosition == com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RETURN
    val numberUnifiedHost = remember { UnifiedKeyOverlayHost() }
    StudioBrushKeyboardHost(numberUnifiedHost, customStyle, isDark, skinBrush, soundBrush, { id, paint -> applyBrushKeyNumber(id, paint) }) {
    Column(
        modifier = Modifier.fillMaxWidth().registerUnifiedKeyOverlayHost(numberUnifiedHost),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val sideSel = selectedTarget == "side_number"
        StudioSideBarPreview(
            symbols = SideSymbolTarget.NUMBER.resolve(inputSettings.symbolsFor(SideSymbolTarget.NUMBER)).take(4),
            selected = sideSel,
            heightDp = numRailH,
            customStyle = customStyle,
            styleKeyId = "side_number",
            isDark = isDark,
            modifier = Modifier.weight(numWeights.side),
        ) { paintOrSelectNumber("side_number") { selectedTarget = "side_number" } }

        Column(Modifier.weight(numWeights.main), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9")).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { d ->
                        StudioKeyCap(
                            label = d,
                            weight = 1f * customStyle.widthScaleFor(d),
                            selected = selectedTarget == d,
                            special = false,
                            heightDp = numRowH,
                            customStyle = customStyle,
                            styleKeyId = d,
                            isDark = isDark,
                        ) { paintOrSelectNumber(d) { selectedTarget = d } }
                    }
                }
            }
        }

        Column(Modifier.weight(numWeights.action), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioBoxKeyCap("⌫", selectedTarget == "delete", special = true, heightDp = numRowH, customStyle = customStyle, styleKeyId = "delete", isDark = isDark) {
                paintOrSelectNumber("delete") { selectedTarget = "delete" }
            }
            when (spacePosition) {
                com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.DOT -> {
                    val numberCornerAlign = when (customStyle.upCornerAlign) {
                        KeyCustomStyleConfig.CORNER_ALIGN_START -> Alignment.TopStart
                        KeyCustomStyleConfig.CORNER_ALIGN_CENTER -> Alignment.TopCenter
                        else -> Alignment.TopEnd
                    }
                    val numberDotUpVisible = customStyle.resolveUpCornerVisible("period", SettingsPreferences.isSwipeUpHintsEnabled(context))
                    StudioBoxKeyCap(
                        ".",
                        selectedTarget == "period",
                        special = false,
                        heightDp = numRowH,
                        customStyle = customStyle,
                        styleKeyId = "period",
                        isDark = isDark,
                        upHint = com.kingzcheung.xime.ui.keyboard.NUMBER_DOT_ALTERNATE.takeIf { numberDotUpVisible },
                        upHintAlign = numberCornerAlign,
                        cornerHintOpacity = inputSettings.cornerHintOpacity,
                    ) { paintOrSelectNumber("period") { selectedTarget = "period" } }
                }
                com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RETURN -> {
                    StudioBoxKeyCap(
                        "返回",
                        selectedTarget == "back",
                        special = true,
                        heightDp = numRowH,
                        customStyle = customStyle,
                        styleKeyId = "back",
                        isDark = isDark,
                    ) { paintOrSelectNumber("back") { selectedTarget = "back" } }
                }
                com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RIGHT -> {
                    StudioBoxKeyCap(
                        customStyle.customSpaceLabel?.takeIf { it.isNotEmpty() } ?: "空格",
                        selectedTarget == "space",
                        special = false,
                        heightDp = numRowH,
                        customStyle = customStyle,
                        styleKeyId = "space",
                        isDark = isDark,
                    ) { paintOrSelectNumber("space") { selectedTarget = "space" } }
                }
            }
            StudioBoxKeyCap("@", selectedTarget == "at", special = false, heightDp = numRowH, customStyle = customStyle, styleKeyId = "at", isDark = isDark) {
                paintOrSelectNumber("at") { selectedTarget = "at" }
            }
        }
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val spaceLabel = customStyle.customSpaceLabel?.takeIf { it.isNotEmpty() } ?: "空格"
        val returnSlot = if (swapSpaceReturn) "space" to spaceLabel else "back" to "返回"
        val leftPair = if (inputSettings.numberKeyboardSwapSymbolReturn) {
            listOf("symbol" to customStyle.resolvedSymbolLabel(), returnSlot)
        } else {
            listOf(returnSlot, "symbol" to customStyle.resolvedSymbolLabel())
        }
        val numBottomW = resolveNumberBottomRowWeights(
            baseMode1 = numWeights.bottomMode1,
            baseMode2 = numWeights.bottomMode2,
            baseZero = numWeights.zero,
            baseFourth = numWeights.fourthBottom,
            baseEnter = numWeights.enter,
            mode1Scale = customStyle.widthScaleFor(leftPair[0].first),
            mode2Scale = customStyle.widthScaleFor(leftPair[1].first),
            zeroScale = customStyle.widthScaleFor("0"),
            fourthScale = customStyle.widthScaleFor(if (swapSpaceDot) "space" else "period"),
            enterScale = customStyle.widthScaleFor("enter"),
        )
        leftPair.forEachIndexed { idx, (id, label) ->
            val modeWeight = if (idx == 0) numBottomW.mode1 else numBottomW.mode2
            StudioKeyCap(
                label = label,
                weight = modeWeight,
                selected = selectedTarget == id,
                special = id != "space",
                heightDp = numRowH,
                customStyle = customStyle,
                styleKeyId = id,
                isDark = isDark,
            ) { paintOrSelectNumber(id) { selectedTarget = id } }
        }
        StudioKeyCap(
            label = "0",
            weight = numBottomW.zero,
            selected = selectedTarget == "0",
            special = false,
            heightDp = numRowH,
            customStyle = customStyle,
            styleKeyId = "0",
            isDark = isDark,
        ) { paintOrSelectNumber("0") { selectedTarget = "0" } }
        if (swapSpaceDot) {
            StudioKeyCap(
                label = customStyle.customSpaceLabel?.takeIf { it.isNotEmpty() } ?: "空格",
                weight = numBottomW.fourth,
                selected = selectedTarget == "space",
                special = false,
                heightDp = numRowH,
                customStyle = customStyle,
                styleKeyId = "space",
                isDark = isDark,
            ) { paintOrSelectNumber("space") { selectedTarget = "space" } }
        } else {
            val numberCornerAlign = when (customStyle.upCornerAlign) {
                KeyCustomStyleConfig.CORNER_ALIGN_START -> Alignment.TopStart
                KeyCustomStyleConfig.CORNER_ALIGN_CENTER -> Alignment.TopCenter
                else -> Alignment.TopEnd
            }
            val numberDotUpVisible = customStyle.resolveUpCornerVisible("period", SettingsPreferences.isSwipeUpHintsEnabled(context))
            StudioKeyCap(
                label = ".",
                weight = numBottomW.fourth,
                selected = selectedTarget == "period",
                special = false,
                heightDp = numRowH,
                customStyle = customStyle,
                styleKeyId = "period",
                isDark = isDark,
                upHint = com.kingzcheung.xime.ui.keyboard.NUMBER_DOT_ALTERNATE.takeIf { numberDotUpVisible },
                upHintAlign = numberCornerAlign,
                cornerHintOpacity = inputSettings.cornerHintOpacity,
            ) { paintOrSelectNumber("period") { selectedTarget = "period" } }
        }
        StudioKeyCap(
            label = "↵",
            weight = numBottomW.enter,
            selected = selectedTarget == "enter",
            special = true,
            heightDp = numRowH,
            customStyle = customStyle,
            styleKeyId = "enter",
            isDark = isDark,
        ) { paintOrSelectNumber("enter") { selectedTarget = "enter" } }
    }
    }
    }

    if (selectedTarget == "side_number") {
        var sideSubTab by rememberSaveable { mutableIntStateOf(0) }
        StudioPanelCard(title = "数字左侧符号栏", scope = "编辑符号内容、侧栏皮肤与音效", searchKeys = listOf("数字键盘左栏符号")) {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = sideSubTab == 0, onClick = { sideSubTab = 0 }, label = { Text("符号编辑") })
                SettingsChoiceChip(selected = sideSubTab == 1, onClick = { sideSubTab = 1 }, label = { Text("侧栏皮肤") })
                SettingsChoiceChip(selected = sideSubTab == 2, onClick = { sideSubTab = 2 }, label = { Text("单键音效") })
            }
            when (sideSubTab) {
                1 -> PerKeySkinPanel(context, "side_number", "数字左侧符号栏", customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                2 -> PerKeySoundPanel(context, "side_number", "数字左侧符号栏", soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
                else -> SideSymbolEditor(SideSymbolTarget.NUMBER)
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
            scope = if (hasFunctionTab) "数字键盘功能与单键外观" else "数字单键尺寸圆角、皮肤与音效",
        ) {
            ScrollableRowWithHint {
                if (hasFunctionTab) {
                    SettingsChoiceChip(selected = effectiveSubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                }
                SettingsChoiceChip(selected = effectiveSubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = effectiveSubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = effectiveSubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
            }
            when (effectiveSubTab) {
                1 -> PerKeyGeometryPanel(
                    context = context,
                    keyId = selectedTarget,
                    label = targetTitle,
                    customStyle = customStyle,
                    allowWidth = selectedTarget !in when (spacePosition) {
                        com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.DOT -> setOf("delete", "period", "at")
                        com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RETURN -> setOf("delete", "back", "at")
                        com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RIGHT -> setOf("delete", "space", "at")
                    },
                    widthDisabledHint = "数字键盘右侧功能列宽度由整列决定，不支持单键宽窄调节；可继续调节内缩与圆角。",
                )
                2 -> PerKeySkinPanel(context, selectedTarget, targetTitle, customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                3 -> PerKeySoundPanel(context, selectedTarget, targetTitle, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
                else -> when (selectedTarget) {
                    "delete" -> DeleteKeyPanel(context, tick, inputSettings)
                    "space" -> SpaceKeyPanel(context, inputSettings)
                    "enter" -> EnterKeyPanel(context, tick)
                    "back", "symbol" -> {
                        StudioSwitchRow(
                            title = "数字键盘返回键与 123 同位",
                            subtitle = "开启后数字键盘左下角依次为「!@#」「返回」，与主键盘「!@#」「123」位置一一对应",
                            checked = inputSettings.numberKeyboardSwapSymbolReturn,
                            searchAliases = listOf("数字键盘互换符号与返回键", "左下角互换「返回」与「!@#」"),
                        ) { KeyboardInputPreferences.update(context) { copy(numberKeyboardSwapSymbolReturn = it) } }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SymbolKeyboardStudioSection(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
) {
    val customStyle = rememberKeyCustomStyleConfig().withGeometryScope(KeyCustomStyleConfig.SCOPE_SYMBOL)
    var selectedTarget by rememberSaveable { mutableStateOf("back") }
    var keySubTab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        if ("单键音效" in keys) {
            keySubTab = 2
        }
    }
    var skinBrush by remember { mutableStateOf<KeySkinBrush?>(null) }
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKeySymbol(targetStyleId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, customStyle.geometryScope, targetStyleId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetStyleId, aBrush, forcePaint)
        }
    }
    fun paintOrSelectSymbol(targetStyleId: String, onSelect: () -> Unit) {
        if (skinBrush != null || soundBrush != null) applyBrushKeySymbol(targetStyleId, null) else onSelect()
    }

    Text(
        "符号键盘按键与底栏：点任意按键或分类栏可独立调节宽度、内缩、圆角、单键皮肤与单键音效（支持格式刷复制），点符号格可编辑常用符号与外观。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }

    val previewSymbols = remember(inputSettings) {
        SideSymbolTarget.COMMON.resolve(inputSettings.symbolsFor(SideSymbolTarget.COMMON)).take(15)
    }
    val symBottomW = resolveSymbolBottomRowWeights(
        baseBack = 1f,
        baseNumber = 1f,
        baseStrip = 3f,
        baseEnter = 1f,
        backScale = customStyle.widthScaleFor("back"),
        numberScale = customStyle.widthScaleFor("number"),
        stripScale = customStyle.widthScaleFor("_symbol_category"),
        enterScale = 1f,
    )

    val symbolUnifiedHost = remember { UnifiedKeyOverlayHost() }
    StudioBrushKeyboardHost(symbolUnifiedHost, customStyle, isDark, skinBrush, soundBrush, { id, paint -> applyBrushKeySymbol(id, paint) }) {
    val gap = 4.dp
    // 用同一套 6 等列公式 colW = (maxWidth - 5 * gap) / 6 精确计算四行宽度，消除嵌套间距导致的竖缝错位。
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().registerUnifiedKeyOverlayHost(symbolUnifiedHost),
    ) {
        val colW = ((maxWidth - gap * 5) / 6f).coerceAtLeast(24.dp)
        val leftRowW = colW * 5 + gap * 4
        val leftUsableW = (leftRowW - gap * 2).coerceAtLeast(1.dp)
        val leftTotal = (symBottomW.back + symBottomW.number + symBottomW.strip).coerceAtLeast(0.01f)
        val backW: androidx.compose.ui.unit.Dp
        val numW: androidx.compose.ui.unit.Dp
        val stripW: androidx.compose.ui.unit.Dp
        if (kotlin.math.abs(leftTotal - 5f) < 0.001f) {
            backW = colW * symBottomW.back
            numW = colW * symBottomW.number
            stripW = (leftRowW - gap * 2 - backW - numW).coerceAtLeast(colW)
        } else {
            backW = leftUsableW * (symBottomW.back / leftTotal)
            numW = leftUsableW * (symBottomW.number / leftTotal)
            stripW = (leftUsableW - backW - numW).coerceAtLeast(colW)
        }
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
            listOf(0..4, 5..9, 10..14).forEachIndexed { rowIdx, range ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    range.forEach { idx ->
                        val sym = previewSymbols.getOrElse(idx) { "#" }
                        Box(Modifier.width(colW)) {
                            StudioBoxKeyCap(
                                label = sym,
                                selected = selectedTarget == "_symbol_cell",
                                special = false,
                                heightDp = 46,
                                customStyle = customStyle,
                                styleKeyId = "_symbol_cell",
                                isDark = isDark,
                            ) { paintOrSelectSymbol("_symbol_cell") { selectedTarget = "_symbol_cell" } }
                        }
                    }
                    Box(Modifier.width(colW)) {
                        when (rowIdx) {
                            0 -> StudioBoxKeyCap("⌫", selectedTarget == "delete", special = true, heightDp = 46, customStyle = customStyle, styleKeyId = "delete", isDark = isDark) {
                                paintOrSelectSymbol("delete") { selectedTarget = "delete" }
                            }
                            1 -> StudioBoxKeyCap(
                                customStyle.customSpaceLabel?.takeIf { it.isNotEmpty() } ?: "空格",
                                selectedTarget == "space",
                                special = false,
                                heightDp = 46,
                                customStyle = customStyle,
                                styleKeyId = "space",
                                isDark = isDark,
                            ) { paintOrSelectSymbol("space") { selectedTarget = "space" } }
                            else -> StudioBoxKeyCap("锁定", selectedTarget == "symbol_lock", special = false, heightDp = 46, customStyle = customStyle, styleKeyId = "symbol_lock", isDark = isDark) {
                                paintOrSelectSymbol("symbol_lock") { selectedTarget = "symbol_lock" }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                Box(Modifier.width(backW)) {
                    StudioBoxKeyCap(
                        label = "中文",
                        selected = selectedTarget == "back",
                        special = true,
                        heightDp = 46,
                        customStyle = customStyle,
                        styleKeyId = "back",
                        isDark = isDark,
                    ) { paintOrSelectSymbol("back") { selectedTarget = "back" } }
                }
                Box(Modifier.width(numW)) {
                    StudioBoxKeyCap(
                        label = customStyle.resolvedNumberLabel(),
                        selected = selectedTarget == "number",
                        special = true,
                        heightDp = 46,
                        customStyle = customStyle,
                        styleKeyId = "number",
                        isDark = isDark,
                    ) { paintOrSelectSymbol("number") { selectedTarget = "number" } }
                }
                Box(Modifier.width(stripW)) {
                    StudioBoxKeyCap(
                        label = "最近 常用 中 英",
                        selected = selectedTarget == "_symbol_category",
                        special = true,
                        heightDp = 46,
                        customStyle = customStyle,
                        styleKeyId = "_symbol_category",
                        isDark = isDark,
                    ) { paintOrSelectSymbol("_symbol_category") { selectedTarget = "_symbol_category" } }
                }
                Box(Modifier.width(colW)) {
                    StudioBoxKeyCap(
                        label = "↵",
                        selected = selectedTarget == "enter",
                        special = true,
                        heightDp = 46,
                        customStyle = customStyle,
                        styleKeyId = "enter",
                        isDark = isDark,
                    ) { paintOrSelectSymbol("enter") { selectedTarget = "enter" } }
                }
            }
        }
    }
    }

    val targetTitle = when (selectedTarget) {
        "_symbol_cell" -> "符号格"
        "_symbol_category" -> "符号分类栏"
        "back" -> "返回键盘键（中文）"
        "number" -> "123 数字键"
        "delete" -> "删除键"
        "space" -> "空格键"
        "symbol_lock" -> "符号面板锁定键"
        "enter" -> "回车键"
        else -> "符号键盘按键"
    }
    if (selectedTarget == "_symbol_cell") {
        var cellSubTab by rememberSaveable { mutableIntStateOf(0) }
        LaunchedEffect(SettingsSearchFocus.request) {
            val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
            if ("单键音效" in keys) {
                cellSubTab = 3
            }
        }
        StudioPanelCard(title = "符号格与常用符号", scope = "编辑常用符号内容、圆角内缩、单键皮肤与单键音效", searchKeys = listOf("符号键盘底栏", "符号键盘尺寸")) {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = cellSubTab == 0, onClick = { cellSubTab = 0 }, label = { Text("常用符号") })
                SettingsChoiceChip(selected = cellSubTab == 1, onClick = { cellSubTab = 1 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = cellSubTab == 2, onClick = { cellSubTab = 2 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = cellSubTab == 3, onClick = { cellSubTab = 3 }, label = { Text("单键音效") })
            }
            when (cellSubTab) {
                1 -> PerKeyGeometryPanel(
                    context = context,
                    keyId = "_symbol_cell",
                    label = targetTitle,
                    customStyle = customStyle,
                    allowWidth = false,
                    widthDisabledHint = "符号格由网格列数统一排布，不支持单格宽窄调节；可继续调节内缩与圆角。",
                )
                2 -> PerKeySkinPanel(context, "_symbol_cell", targetTitle, customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                3 -> PerKeySoundPanel(context, "_symbol_cell", targetTitle, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
                else -> SideSymbolEditor(SideSymbolTarget.COMMON)
            }
        }
    } else {
        val effectiveSubTab = keySubTab.coerceIn(0, 2)
        StudioPanelCard(
            title = targetTitle,
            scope = "符号键盘独立宽度、内缩圆角、单键皮肤与单键音效",
            searchKeys = listOf("符号键盘底栏", "符号键盘尺寸", "符号分类栏"),
        ) {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = effectiveSubTab == 0, onClick = { keySubTab = 0 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = effectiveSubTab == 1, onClick = { keySubTab = 1 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = effectiveSubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键音效") })
            }
            when (effectiveSubTab) {
                0 -> {
                    val symAllowWidth = selectedTarget !in setOf("delete", "space", "symbol_lock", "enter")
                    PerKeyGeometryPanel(
                        context = context,
                        keyId = selectedTarget,
                        label = targetTitle,
                        customStyle = customStyle,
                        allowWidth = symAllowWidth,
                        widthDisabledHint = "符号键盘右侧功能列与右下回车固定占 1/6 列宽以保证上下竖缝对齐，可继续调节内缩与圆角。",
                    )
                }
                1 -> PerKeySkinPanel(context, selectedTarget, targetTitle, customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                else -> PerKeySoundPanel(context, selectedTarget, targetTitle, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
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
    LaunchedEffect(SettingsSearchFocus.request) {
        val keys = SettingsSearchFocus.request?.keys ?: return@LaunchedEffect
        if ("单键音效" in keys) {
            if (selectedTarget == "side") selectedTarget = "stroke_h"
            keySubTab = 3
        }
    }

    val strokeGrid = remember {
        listOf(
            listOf(Triple("一", "1", "stroke_h"), Triple("丨", "2", "stroke_s"), Triple("丿", "3", "stroke_p")),
            listOf(Triple("丶", "4", "stroke_n"), Triple("乛", "5", "stroke_z"), Triple("*", "6", "stroke_star")),
            listOf(Triple("分词", "7", "stroke_split"), Triple("，", "8", "comma"), Triple("。", "9", "period")),
        )
    }

    val strokeScope = rememberCoroutineScope()
    var strokeGlyphPreedit by remember(tick) { mutableStateOf(com.kingzcheung.xime.settings.SpellingPatches.strokeGlyphPreedit(context)) }
    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(
            selected = inputSettings.strokeMergeZeroIntoEnter,
            onClick = { KeyboardInputPreferences.update(context) { copy(strokeMergeZeroIntoEnter = !inputSettings.strokeMergeZeroIntoEnter) } },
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
    var soundBrush by remember { mutableStateOf<KeySoundBrush?>(null) }
    LaunchedEffect(isDark) {
        if (skinBrush != null && skinBrush?.isDark != isDark) skinBrush = null
    }
    fun applyBrushKeyStroke(targetId: String, forcePaint: Boolean? = null) {
        val sBrush = skinBrush
        val aBrush = soundBrush
        when {
            sBrush != null -> skinBrush = applyOrToggleSkinBrush(context, customStyle.geometryScope, targetId, sBrush, forcePaint)
            aBrush != null -> soundBrush = applyOrToggleSoundBrush(context, targetId, aBrush, forcePaint)
        }
    }
    fun paintOrSelectStroke(targetId: String) {
        if (skinBrush != null || soundBrush != null) applyBrushKeyStroke(targetId, null) else selectedTarget = targetId
    }
    skinBrush?.let { FormatPainterBanner(it) { skinBrush = null } }
    soundBrush?.let { SoundFormatPainterBanner(it) { soundBrush = null } }

    // 笔画键盘交互示意图（与真实 StrokeKeyboardLayout 共用 NineGridFrame 权重与合并回车骨架）
    val strokeUnifiedHost = remember { UnifiedKeyOverlayHost() }
    val strokeUnifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark)
    val strokeUnifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val strokeSymbolHidden = customStyle.isKeyHidden("symbol")
    val strokeNumberHidden = customStyle.isKeyHidden("number")
    val strokePlan = remember(
        inputSettings.strokeMergeZeroIntoEnter,
        inputSettings.nineGridExtendSideRailWhenSymbolHidden,
        strokeSymbolHidden,
        strokeNumberHidden,
    ) {
        resolveNineGridPreviewPlan(
            mergeZeroIntoEnter = inputSettings.strokeMergeZeroIntoEnter,
            symbolHidden = strokeSymbolHidden,
            enterLabel = "确定",
            numberHidden = strokeNumberHidden,
            extendSideRailWhenSymbolHidden = inputSettings.nineGridExtendSideRailWhenSymbolHidden,
        )
    }
    val strokeRowH = 54
    val strokeGap = 4
    StudioBrushKeyboardHost(strokeUnifiedHost, customStyle, isDark, skinBrush, soundBrush, { id, paint -> applyBrushKeyStroke(id, paint) }) {
    Row(
        Modifier.fillMaxWidth().registerUnifiedKeyOverlayHost(strokeUnifiedHost),
        horizontalArrangement = Arrangement.spacedBy(strokeGap.dp),
    ) {
        // 左侧符号栏 + !@#（或未开启向下延伸时移入的 123）
        Column(Modifier.weight(strokePlan.sideWeight), verticalArrangement = Arrangement.spacedBy(strokeGap.dp)) {
            StudioSideBarPreview(
                symbols = SideSymbolTarget.STROKE.resolve(inputSettings.symbolsFor(SideSymbolTarget.STROKE)).take(if (strokePlan.sidePanelRowSpan == 3) 4 else 5),
                selected = selectedTarget == "side",
                heightDp = strokePlan.heightForSpan(strokeRowH, strokeGap, strokePlan.sidePanelRowSpan),
                customStyle = customStyle,
                styleKeyId = "side_stroke",
                isDark = isDark,
                footerLabel = "侧栏",
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (skinBrush != null || soundBrush != null) {
                    applyBrushKeyStroke("side_stroke", null)
                } else {
                    selectedTarget = "side"
                }
            }
            if (strokePlan.showSymbolKey) {
                StudioBoxKeyCap(
                    label = customStyle.resolvedSymbolLabel(),
                    selected = selectedTarget == "symbol",
                    special = true,
                    heightDp = strokeRowH,
                    customStyle = customStyle,
                    styleKeyId = "symbol",
                    isDark = isDark,
                ) { paintOrSelectStroke("symbol") }
            } else if (strokePlan.showLeftNumberKey) {
                StudioBoxKeyCap(
                    label = customStyle.resolvedNumberLabel(),
                    selected = selectedTarget == "number",
                    special = true,
                    heightDp = strokeRowH,
                    customStyle = customStyle,
                    styleKeyId = "number",
                    isDark = isDark,
                ) { paintOrSelectStroke("number") }
            }
        }

        // 中间 3x3 笔画键 + 底排 123 / 空格 / 语言（NineGridFrame.MAIN）
        Column(Modifier.weight(strokePlan.mainWeight), verticalArrangement = Arrangement.spacedBy(strokeGap.dp)) {
            strokeGrid.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(strokeGap.dp)) {
                    row.forEach { (label, digit, id) ->
                        val isSel = selectedTarget == id
                        val defaultBg = studioPreviewKeyBg(
                            customStyle, isDark, special = false, styleKeyId = id,
                            fallback = if (isSel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        )
                        val defaultText = studioPreviewKeyText(customStyle, isDark, special = false, fallback = MaterialTheme.colorScheme.onSurface)
                        val customSkin = customStyle.resolveSkinColors(id, isDark, defaultBg, defaultText)
                        val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(id, isDark), studioKeyImageBucket(id))
                        val keyImgAlpha = customStyle.resolveKeyImageAlpha(id, isDark)
                        val radius = customStyle.resolveCornerRadius(id, 8.dp)
                        val extraInset = (customStyle.geometryFor(id)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
                        val resolvedStrokeUnified = customStyle.previewUnifiedOverlayForKey(isDark, id, strokeUnifiedImg)
                        val isPaintedStroke = isBrushPaintedKey(id)
                        Box(
                            modifier = Modifier
                                .weight(customStyle.widthScaleFor(id).coerceAtLeast(0.45f))
                                .height(strokeRowH.dp)
                                .padding(extraInset)
                                .registerBrushKey(id),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(strokeRowH.dp)
                                    .clickable { paintOrSelectStroke(id) },
                                shape = keyCapShape(radius),
                                color = if (keyImg != null || resolvedStrokeUnified != null) Color.Transparent else (customSkin?.first ?: defaultBg),
                                border = when {
                                    isPaintedStroke -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                                    isSel -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                    else -> null
                                },
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(strokeRowH.dp)
                                        .drawKeyCapSkinImage(
                                            unifiedOverlayImage = resolvedStrokeUnified,
                                            unifiedOverlayAlpha = strokeUnifiedAlpha,
                                            singleKeyImage = keyImg,
                                            singleKeyAlpha = keyImgAlpha,
                                            singleKeyBgOverlay = customStyle.resolveUnifiedLayeredSingleKeyBg(id, isDark, defaultBg),
                                            unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, id),
                                            singleKeyCrop = customStyle.resolveKeyImageCrop(id, isDark),
                                        )
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(vertical = 2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        Text(
                                            digit,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = (customSkin?.second ?: defaultText).copy(alpha = 0.65f),
                                            maxLines = 1,
                                        )
                                        Text(
                                            label,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = customSkin?.second ?: defaultText,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val strokeLangHidden = customStyle.isKeyHidden("language")
            val strokeBottomW = resolveNineGridBottomRowWeights(
                showNumber = strokePlan.showBottomNumberKey,
                showLanguage = !strokeLangHidden,
                numberScale = customStyle.widthScaleFor("number"),
                languageScale = customStyle.widthScaleFor("language"),
                spaceScale = customStyle.widthScaleFor("space"),
                modeBase = strokePlan.bottomModeWeight,
                languageBase = strokePlan.bottomLanguageWeight,
                total = strokePlan.bottomModeWeight + strokePlan.bottomSpaceWeight + strokePlan.bottomLanguageWeight,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(strokeGap.dp)) {
                if (strokePlan.showBottomNumberKey) {
                    StudioKeyCap(
                        label = customStyle.resolvedNumberLabel(),
                        weight = strokeBottomW.number,
                        selected = selectedTarget == "number",
                        special = true,
                        heightDp = strokeRowH,
                        customStyle = customStyle,
                        styleKeyId = "number",
                        isDark = isDark,
                    ) { paintOrSelectStroke("number") }
                }
                if (!strokeLangHidden && inputSettings.languageKeyOnLeft) {
                    StudioKeyCap(
                        label = "🌐",
                        weight = strokeBottomW.language,
                        selected = selectedTarget == "language",
                        special = true,
                        heightDp = strokeRowH,
                        customStyle = customStyle,
                        styleKeyId = "language",
                        isDark = isDark,
                    ) { paintOrSelectStroke("language") }
                }
                StudioKeyCap(
                    label = "空格",
                    weight = strokeBottomW.space,
                    selected = selectedTarget == "space",
                    special = false,
                    heightDp = strokeRowH,
                    customStyle = customStyle,
                    styleKeyId = "space",
                    isDark = isDark,
                ) { paintOrSelectStroke("space") }
                if (!strokeLangHidden && !inputSettings.languageKeyOnLeft) {
                    StudioKeyCap(
                        label = "🌐",
                        weight = strokeBottomW.language,
                        selected = selectedTarget == "language",
                        special = true,
                        heightDp = strokeRowH,
                        customStyle = customStyle,
                        styleKeyId = "language",
                        isDark = isDark,
                    ) { paintOrSelectStroke("language") }
                }
            }
        }

        // 右侧功能列：退格 / 重输 / 0(或加高回车) / 确定（NineGridFrame.ACTION）
        Column(Modifier.weight(strokePlan.actionWeight), verticalArrangement = Arrangement.spacedBy(strokeGap.dp)) {
            strokePlan.rightSlots.forEach { slot ->
                StudioBoxKeyCap(
                    label = slot.label,
                    selected = selectedTarget == slot.keyId,
                    special = slot.special,
                    heightDp = strokePlan.heightForSpan(strokeRowH, strokeGap, slot.rowSpan),
                    customStyle = customStyle,
                    styleKeyId = slot.keyId,
                    isDark = isDark,
                ) { paintOrSelectStroke(slot.keyId) }
            }
        }
    }
    }

    val strokeHiddenKeys = listOf(
        "symbol" to customStyle.resolvedSymbolLabel(),
        "number" to customStyle.resolvedNumberLabel(),
        "language" to "语言",
    )
        .filter { (id, _) -> customStyle.isKeyHidden(id) }
    if (strokeHiddenKeys.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("已隐藏键：", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            strokeHiddenKeys.forEach { (id, label) ->
                SettingsChoiceChip(
                    selected = selectedTarget == id,
                    onClick = { paintOrSelectStroke(id) },
                    label = { Text(label) },
                )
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
        "language" -> "语言键"
        "enter" -> "确定 / 回车键"
        else -> "笔画按键"
    }

    if (selectedTarget == "side") {
        var strokeSideSubTab by rememberSaveable { mutableIntStateOf(0) }
        StudioPanelCard(title = "笔画左侧符号栏", scope = "编辑符号内容、侧栏皮肤与音效") {
            ScrollableRowWithHint {
                SettingsChoiceChip(selected = strokeSideSubTab == 0, onClick = { strokeSideSubTab = 0 }, label = { Text("符号编辑") })
                SettingsChoiceChip(selected = strokeSideSubTab == 1, onClick = { strokeSideSubTab = 1 }, label = { Text("侧栏皮肤") })
                SettingsChoiceChip(selected = strokeSideSubTab == 2, onClick = { strokeSideSubTab = 2 }, label = { Text("单键音效") })
            }
            when (strokeSideSubTab) {
                1 -> PerKeySkinPanel(context, "side_stroke", "笔画左侧符号栏", customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                2 -> PerKeySoundPanel(context, "side_stroke", "笔画左侧符号栏", soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
                else -> {
                    StudioSwitchRow(
                        title = "隐藏符号键时左栏向下延伸",
                        subtitle = "仅在隐藏「!@# 符号」键后生效（九键与笔画共用）；开启后 123 留在底排保持空格居中，关闭则将 123 移入左栏",
                        checked = inputSettings.nineGridExtendSideRailWhenSymbolHidden,
                    ) { enabled ->
                        KeyboardInputPreferences.update(context) {
                            copy(nineGridExtendSideRailWhenSymbolHidden = enabled)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    SideSymbolEditor(SideSymbolTarget.STROKE)
                }
            }
        }
    } else {
        val hasFunctionTab = selectedTarget in setOf("delete", "symbol", "number", "space", "language", "enter", "0")
        val effectiveSubTab = if (!hasFunctionTab && keySubTab == 0) 2 else keySubTab
        StudioPanelCard(
            title = targetTitle,
            scope = if (hasFunctionTab) "笔画键盘功能与单键外观" else "笔画单键尺寸圆角、皮肤与音效",
        ) {
            ScrollableRowWithHint {
                if (hasFunctionTab) {
                    SettingsChoiceChip(selected = effectiveSubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                }
                SettingsChoiceChip(selected = effectiveSubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸圆角") })
                SettingsChoiceChip(selected = effectiveSubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                SettingsChoiceChip(selected = effectiveSubTab == 3, onClick = { keySubTab = 3 }, label = { Text("单键音效") })
            }
            when (effectiveSubTab) {
                1 -> {
                    val numberInFixedRail = selectedTarget == "number" && strokePlan.showLeftNumberKey
                    val strokeAllowWidth = selectedTarget in setOf("language", "space") ||
                        (selectedTarget == "number" && !numberInFixedRail) ||
                        selectedTarget.startsWith("stroke_")
                    PerKeyGeometryPanel(
                        context = context,
                        keyId = selectedTarget,
                        label = targetTitle,
                        customStyle = customStyle,
                        allowWidth = strokeAllowWidth,
                        widthDisabledHint = if (numberInFixedRail) {
                            "当前 123 键已移入固定宽度的笔画左侧栏，不支持单独调宽；可继续调节内缩与圆角，或在左侧符号栏开启「隐藏符号键时左栏向下延伸」让 123 回到可调宽的底排。"
                        } else {
                            "笔画键盘左右功能列为固定列宽结构，不支持单键宽窄调节；可继续调节内缩与圆角。"
                        },
                    )
                }
                2 -> PerKeySkinPanel(context, selectedTarget, targetTitle, customStyle, isDark, skinBrush) {
                    skinBrush = it
                    if (it != null) soundBrush = null
                }
                3 -> PerKeySoundPanel(context, selectedTarget, targetTitle, soundBrush) {
                    soundBrush = it
                    if (it != null) skinBrush = null
                }
                else -> when (selectedTarget) {
                    "delete" -> DeleteKeyPanel(context, tick, inputSettings)
                    "symbol" -> SymbolKeyPanel(context, inputSettings, "symbol", customStyle)
                    "number" -> SymbolKeyPanel(context, inputSettings, "number", customStyle)
                    "space" -> SpaceKeyPanel(context, inputSettings)
                    "language" -> LanguageKeyPanel(context, inputSettings, customStyle)
                    "enter" -> {
                        StudioSwitchRow(
                            "去掉 0 键并加高回车",
                            "回车占两格，0 改为回车上下滑输入",
                            inputSettings.strokeMergeZeroIntoEnter,
                        ) { KeyboardInputPreferences.update(context) { copy(strokeMergeZeroIntoEnter = it) } }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        EnterKeyPanel(context, tick)
                    }
                    "0" -> {
                        StudioSwitchRow(
                            "去掉 0 键并加高回车",
                            "回车占两格，0 改为回车上下滑输入",
                            inputSettings.strokeMergeZeroIntoEnter,
                        ) { KeyboardInputPreferences.update(context) { copy(strokeMergeZeroIntoEnter = it) } }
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
) {
    val isNineGrid = customStyle.geometryScope == KeyCustomStyleConfig.SCOPE_T9 ||
        customStyle.geometryScope == KeyCustomStyleConfig.SCOPE_STROKE
    val subtitle = when {
        keyId == "symbol" && isNineGrid ->
            "仅对当前布局生效；隐藏后由左侧符号栏拉满整列；若 123 键保持显示，长按 123 不拖动仍可打开符号面板；点预览键可随时恢复"
        keyId == "symbol" ->
            "隐藏后由空格键补宽；若 123 键保持显示，长按 123 不拖动仍可打开符号面板；点预览键可随时恢复"
        isNineGrid ->
            "仅对当前布局生效；隐藏后由空格键自动补宽；仍可在上方预览中点击恢复显示"
        else ->
            "隐藏后由空格键自动补宽；仍可在上方预览中点击恢复显示"
    }
    StudioSwitchRow(
        title = if (label.endsWith("键")) "隐藏「$label」" else "隐藏「$label」键",
        subtitle = subtitle,
        checked = customStyle.isKeyHidden(keyId),
    ) { hidden ->
        KeyCustomStyleStore.save(context, customStyle.withKeyHidden(keyId, hidden))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpaceKeyPanel(
    context: Context,
    inputSettings: KeyboardInputPreferences,
) {
    val navigate = LocalWorkshopNavigate.current
    val active = inputSettings.effectiveSpaceHold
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeleteKeyPanel(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
) {
    val navigate = LocalWorkshopNavigate.current
    val switchTab = LocalZoneSwitchTab.current
    val skipAssoc = remember(tick) { SettingsPreferences.isDeleteSkipsAssociation(context) }
    val topAction = inputSettings.effectiveDeleteSwipeTop
    val bottomAction = inputSettings.effectiveDeleteSwipeBottom
    val topGestureLabel = if (inputSettings.reverseSymbolSwipe) "上滑触发" else "下拉触发"
    val bottomGestureLabel = if (inputSettings.reverseSymbolSwipe) "下滑触发" else "上滑触发"
    val isDefaultSwipe = topAction == com.kingzcheung.xime.ui.keyboard.DeleteSwipeAction.CLEAR &&
        bottomAction == com.kingzcheung.xime.ui.keyboard.DeleteSwipeAction.UNDO

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .settingsSearchAnchor("删除键上下滑动作", bleed = 6.dp, bleedVertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("删除键上下滑动作", style = MaterialTheme.typography.labelLarge)
            if (!isDefaultSwipe) {
                TextButton(
                    onClick = {
                        KeyboardInputPreferences.update(context) {
                            copy(
                                reverseDeleteSwipe = false,
                                deleteSwipeTop = com.kingzcheung.xime.ui.keyboard.DeleteSwipeAction.CLEAR,
                                deleteSwipeBottom = com.kingzcheung.xime.ui.keyboard.DeleteSwipeAction.UNDO,
                            )
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) { Text("恢复默认") }
            }
        }
        Text(
            text = "与字母角标共用「反转上下滑方向」规则；全盘各布局删除键统一生效。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("上方动作（$topGestureLabel）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            com.kingzcheung.xime.ui.keyboard.DeleteSwipeAction.entries.forEach { action ->
                SettingsChoiceChip(
                    selected = topAction == action,
                    onClick = {
                        KeyboardInputPreferences.update(context) {
                            copy(
                                reverseDeleteSwipe = false,
                                deleteSwipeTop = action,
                                deleteSwipeBottom = effectiveDeleteSwipeBottom,
                            )
                        }
                    },
                    label = { Text(action.label) },
                )
            }
        }
        Text("下方动作（$bottomGestureLabel）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            com.kingzcheung.xime.ui.keyboard.DeleteSwipeAction.entries.forEach { action ->
                SettingsChoiceChip(
                    selected = bottomAction == action,
                    onClick = {
                        KeyboardInputPreferences.update(context) {
                            copy(
                                reverseDeleteSwipe = false,
                                deleteSwipeTop = effectiveDeleteSwipeTop,
                                deleteSwipeBottom = action,
                            )
                        }
                    },
                    label = { Text(action.label) },
                )
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    val summary = buildList {
        if (inputSettings.swipeDistanceDelete) add("横滑连删已开")
        if (skipAssoc) add("退格直接删字")
        add("清空距离 ${inputSettings.clearSwipePercent.roundToInt()}%")
    }.joinToString(" / ")
    StudioJumpLinkRow(
        title = "删除键其他行为",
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

@Composable
private fun RowScope.Row2GapEdgeChip(
    mode: String,
    isLeft: Boolean,
    edgeKeyLabel: String,
    selected: Boolean,
    weight: Float,
    heightDp: Int,
    keepLabel: String = "留\n白",
    onClick: () -> Unit,
) {
    val label = when (mode) {
        KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR -> if (isLeft) "←\n$edgeKeyLabel" else "$edgeKeyLabel\n→"
        KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW -> "整\n排"
        else -> keepLabel
    }
    val highlighted = selected || mode != KeyCustomStyleConfig.ROW2_GAP_KEEP
    Surface(
        modifier = Modifier
            .weight(weight.coerceAtLeast(0.25f))
            .height(heightDp.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            mode != KeyCustomStyleConfig.ROW2_GAP_KEEP -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
        },
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f),
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = if (edgeKeyLabel.length > 1 && mode == KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR) 8.5.sp else 10.sp,
                    lineHeight = 12.sp,
                ),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                color = if (highlighted) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                maxLines = 2,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Row2EdgeGapPanel(
    context: Context,
    isLeft: Boolean,
    customStyle: KeyCustomStyleConfig,
    leftKeyLabel: String = "A",
    rightKeyLabel: String = "L",
    fallbackToGlobal: Boolean = true,
    scopeHint: String = "带分号 10 键排布自动忽略；分体 26 键开启「分体右半边补充 G、V 键」时，「保留留白」会略微收窄第二排以对齐 T/Y，「延伸 A/L」与「整排均分」均按 5 键填满。上方预览中的占位格保持常驻，方便随时切换。",
    defaultKeepDesc: String? = null,
) {
    val current = if (isLeft) customStyle.effectiveRow2LeftGapMode(fallbackToGlobal) else customStyle.effectiveRow2RightGapMode(fallbackToGlobal)
    val sideName = if (isLeft) "左侧" else "右侧"
    val neighborKey = if (isLeft) leftKeyLabel else rightKeyLabel
    val otherName = if (isLeft) "右侧" else "左侧"
    val options = listOf(
        Triple(KeyCustomStyleConfig.ROW2_GAP_KEEP, "保留留白", defaultKeepDesc ?: "保持第二排$sideName 的默认留白"),
        Triple(KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR, "延伸 $neighborKey 键填满", "关闭$sideName 留白，仅拉宽 $neighborKey 键填满空白，其余字母位置不变"),
        Triple(KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW, "整排均分填满", "关闭$sideName 留白，由第二排全部按键按各自宽度比例拉宽填满该区域"),
    )
    Text(
        text = scopeHint,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.settingsSearchAnchor("第二排两侧留白", bleed = 6.dp, bleedVertical = 4.dp),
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
                        customStyle.withRow2GapMode(left = mode, fallbackToGlobal = fallbackToGlobal)
                    } else {
                        customStyle.withRow2GapMode(right = mode, fallbackToGlobal = fallbackToGlobal)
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
    val otherCurrent = if (isLeft) customStyle.effectiveRow2RightGapMode(fallbackToGlobal) else customStyle.effectiveRow2LeftGapMode(fallbackToGlobal)
    if (otherCurrent != current) {
        OutlinedButton(
            onClick = {
                KeyCustomStyleStore.save(
                    context,
                    customStyle.withRow2GapMode(left = current, right = current, fallbackToGlobal = fallbackToGlobal),
                )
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
        KeyboardInputPreferences.update(context) {
            if (isSymbolKey) copy(symbolKeyCtrlEnabled = enabled)
            else copy(numberKeyCtrlEnabled = enabled)
        }
    }

    if (ctrlEnabled) {
        StudioSliderRow(
            title = "按住多久后显示 Ctrl 键面",
            valueLabel = "${"%.1f".format(inputSettings.symbolKeyHoldSeconds)} 秒",
            value = inputSettings.symbolKeyHoldSeconds.coerceIn(0.1f, 2.0f),
            valueRange = 0.1f..2.0f,
            steps = 18,
            searchAliases = listOf("符号键松手打开符号的时限"),
            onReset = if (kotlin.math.abs(inputSettings.symbolKeyHoldSeconds - 1f) > 0.02f) ({
                KeyboardInputPreferences.update(context) { copy(symbolKeyHoldSeconds = 1f) }
            }) else null,
        ) { KeyboardInputPreferences.update(context) { copy(symbolKeyHoldSeconds = (it * 10f).roundToInt() / 10f) } }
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

    if (!isSymbolKey) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        StudioSwitchRow(
            title = "数字键盘返回键与 123 同位",
            subtitle = "开启后切入数字键盘时左下角依次为「!@#」「返回」，再点同位即可切回主键盘",
            checked = inputSettings.numberKeyboardSwapSymbolReturn,
        ) { KeyboardInputPreferences.update(context) { copy(numberKeyboardSwapSymbolReturn = it) } }
    }

    if (customStyle.isKeyHidden("symbol")) {
        Text(
            text = if (isSymbolKey) {
                "九键/笔画隐藏 !@# 后，可在左侧符号栏设置「隐藏符号键时左栏向下延伸」；长按 123 不拖动仍可打开符号面板。"
            } else {
                "当前已隐藏 !@# 符号键：长按 123 不拖动可打开符号面板。九键/笔画如需调整 123 占位，请点选左侧符号栏。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun LanguageKeyPositionRow(
    context: Context,
    inputSettings: KeyboardInputPreferences,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .settingsSearchAnchor("语言键位置"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("语言键位置", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsChoiceChip(
                selected = !inputSettings.languageKeyOnLeft,
                onClick = { KeyboardInputPreferences.update(context) { copy(languageKeyOnLeft = false) } },
                label = { Text("回车左侧", maxLines = 1) },
            )
            SettingsChoiceChip(
                selected = inputSettings.languageKeyOnLeft,
                onClick = { KeyboardInputPreferences.update(context) { copy(languageKeyOnLeft = true) } },
                label = { Text("空格左侧", maxLines = 1) },
            )
        }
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
    HideKeySwitchRow(context, "language", "语言键", customStyle)
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    LanguageKeyPositionRow(context, inputSettings)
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
    val topEnterAction = inputSettings.enterSwipeTop
    val bottomEnterAction = inputSettings.enterSwipeBottom
    val isDefaultEnterSwipe = topEnterAction == com.kingzcheung.xime.ui.keyboard.EnterSwipeAction.NONE &&
        bottomEnterAction == com.kingzcheung.xime.ui.keyboard.EnterSwipeAction.NONE
    val enterTopGestureLabel = if (inputSettings.reverseSymbolSwipe) "上滑触发" else "下滑触发"
    val enterBottomGestureLabel = if (inputSettings.reverseSymbolSwipe) "下滑触发" else "上滑触发"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .settingsSearchAnchor("回车键上下滑动作", bleed = 6.dp, bleedVertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("回车键上下滑动作", style = MaterialTheme.typography.labelLarge)
            if (!isDefaultEnterSwipe) {
                TextButton(
                    onClick = {
                        KeyboardInputPreferences.update(context) {
                            copy(
                                enterSwipeTop = com.kingzcheung.xime.ui.keyboard.EnterSwipeAction.NONE,
                                enterSwipeBottom = com.kingzcheung.xime.ui.keyboard.EnterSwipeAction.NONE,
                            )
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) { Text("恢复默认") }
            }
        }
        Text(
            text = "与字母角标共用「反转上下滑方向」规则；九键/笔画去 0 键加高回车在上方为「不触发」时仍保留滑出 0。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("上方动作（$enterTopGestureLabel）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            com.kingzcheung.xime.ui.keyboard.EnterSwipeAction.entries.forEach { action ->
                SettingsChoiceChip(
                    selected = topEnterAction == action,
                    onClick = {
                        KeyboardInputPreferences.update(context) {
                            copy(enterSwipeTop = action)
                        }
                    },
                    label = { Text(action.label) },
                )
            }
        }
        Text("下方动作（$enterBottomGestureLabel）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            com.kingzcheung.xime.ui.keyboard.EnterSwipeAction.entries.forEach { action ->
                SettingsChoiceChip(
                    selected = bottomEnterAction == action,
                    onClick = {
                        KeyboardInputPreferences.update(context) {
                            copy(enterSwipeBottom = action)
                        }
                    },
                    label = { Text(action.label) },
                )
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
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
internal fun StudioPanelCard(
    title: String,
    scope: String,
    searchKeys: List<String> = emptyList(),
    headerActions: (@Composable RowScope.() -> Unit)? = null,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(scope, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                if (headerActions != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, content = headerActions)
                }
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
    val defaultBg = studioPreviewKeyBg(
        customStyle, isDark, special = false, styleKeyId = styleKeyId,
        fallback = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
    )
    val defaultText = studioPreviewKeyText(customStyle, isDark, special = false, fallback = MaterialTheme.colorScheme.onSurface)
    val customSkin = customStyle.resolveSkinColors(styleKeyId, isDark, defaultBg, defaultText)
    val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(styleKeyId, isDark), studioKeyImageBucket(styleKeyId))
    val keyImgAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, isDark)
    val unifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark, styleKeyId)
    val unifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val layeredBg = customStyle.resolveUnifiedLayeredSingleKeyBg(styleKeyId, isDark, defaultBg)
    val radius = customStyle.resolveCornerRadius(styleKeyId, 8.dp)
    val resolvedBg = customSkin?.first ?: defaultBg
    val resolvedText = customSkin?.second ?: defaultText
    Surface(
        modifier = modifier
            .height(heightDp.dp)
            .clickable(onClick = onClick),
        shape = keyCapShape(radius),
        color = resolvedBg,
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .drawKeyCapSkinImage(
                    unifiedOverlayImage = unifiedImg,
                    unifiedOverlayAlpha = unifiedAlpha,
                    singleKeyImage = keyImg,
                    singleKeyAlpha = keyImgAlpha,
                    singleKeyBgOverlay = layeredBg,
                    unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, styleKeyId),
                    singleKeyCrop = customStyle.resolveKeyImageCrop(styleKeyId, isDark),
                )
        ) {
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
internal fun ShortcutActionShowIconsSwitchRow(
    context: Context,
    inputSettings: KeyboardInputPreferences,
    includeSearchAnchor: Boolean = false,
) {
    StudioSwitchRow(
        title = "快捷功能显示为图标",
        subtitle = "全局生效：开启后按键角标与数字行绑定的复制、粘贴、工具栏等快捷功能显示图标，关闭则显示文字（启动应用始终显示应用图标）",
        checked = inputSettings.shortcutActionShowIcons,
        searchAliases = if (includeSearchAnchor) listOf("角标图标", "数字行图标", "快捷功能图标", "图标与文字") else emptyList(),
    ) { enabled ->
        KeyboardInputPreferences.update(context) { copy(shortcutActionShowIcons = enabled) }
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
    subtitleJumps: List<String> = emptyList(),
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
                if (subtitleJumps.isNotEmpty()) {
                    Text(
                        text = settingsJumpText(subtitle, subtitleJumps, MaterialTheme.colorScheme.primary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled, colors = settingsSwitchColors())
    }
}

@Composable
internal fun ResetDefaultCapsuleButton(
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val container = if (enabled) primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    val content = if (enabled) primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    val borderColor = if (enabled) primary.copy(alpha = 0.38f) else MaterialTheme.colorScheme.outlineVariant
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = container,
        border = BorderStroke(0.8.dp, borderColor),
        modifier = Modifier.heightIn(min = 28.dp),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "恢复默认",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = content,
                maxLines = 1,
            )
        }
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
    onReset: (() -> Unit)? = null,
    onValueChange: (Float) -> Unit,
) {
    val anchorMod = (listOf(title) + searchAliases).distinct().fold(Modifier.fillMaxWidth()) { acc, key ->
        acc.settingsSearchAnchor(key, bleed = 6.dp, bleedVertical = 4.dp)
    }
    Column(anchorMod.alpha(if (enabled) 1f else 0.45f)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (onReset != null) {
                    ResetDefaultCapsuleButton(enabled = enabled, onClick = onReset)
                }
                Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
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
    hidden: Boolean = false,
    upHint: String? = null,
    upHintAlign: Alignment = Alignment.TopEnd,
    cornerHintOpacity: Float = 1f,
    onClick: () -> Unit,
) {
    val defaultBg = studioPreviewKeyBg(
        customStyle = customStyle,
        isDark = isDark,
        special = special,
        styleKeyId = styleKeyId,
        fallback = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            special -> MaterialTheme.colorScheme.surfaceContainerHighest
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
    )
    val defaultText = studioPreviewKeyText(customStyle, isDark, special = special, fallback = MaterialTheme.colorScheme.onSurface)
    val customSkin = customStyle.resolveSkinColors(styleKeyId, isDark, defaultBg, defaultText, isFunctionKey = special)
    val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(customStyle.resolveKeyImageFile(styleKeyId, isDark), studioKeyImageBucket(styleKeyId))
    val keyImgAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, isDark)
    val unifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark, styleKeyId)
    val unifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val layeredBg = customStyle.resolveUnifiedLayeredSingleKeyBg(styleKeyId, isDark, defaultBg)
    val radius = customStyle.resolveCornerRadius(styleKeyId, 8.dp)
    val extraInset = (customStyle.geometryFor(styleKeyId)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
    val isBrushPainted = isBrushPaintedKey(styleKeyId)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .padding(extraInset)
            .alpha(if (hidden) 0.45f else 1f)
            .registerBrushKey(styleKeyId),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .clickable(onClick = onClick),
            shape = keyCapShape(radius),
            color = if (unifiedImg != null) Color.Transparent else (customSkin?.first ?: defaultBg),
            border = when {
                isBrushPainted -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                selected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                hidden -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                else -> null
            },
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heightDp.dp)
                    .drawKeyCapSkinImage(
                        unifiedOverlayImage = unifiedImg,
                        unifiedOverlayAlpha = unifiedAlpha,
                        singleKeyImage = keyImg,
                        singleKeyAlpha = keyImgAlpha,
                        singleKeyBgOverlay = layeredBg,
                        unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, styleKeyId),
                        singleKeyCrop = customStyle.resolveKeyImageCrop(styleKeyId, isDark),
                    ),
            ) {
                if (hidden) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            label,
                            modifier = Modifier.padding(horizontal = 2.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = customSkin?.second ?: defaultText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "隐藏",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                } else if (!upHint.isNullOrEmpty()) {
                    val studioSubColor = customStyle.paletteFor(isDark).keySubTextArgb?.let {
                        val c = Color(it)
                        c.copy(alpha = (c.alpha * cornerHintOpacity).coerceIn(0f, 1f))
                    }
                    val cornerColor = studioSubColor
                        ?: (customSkin?.second ?: defaultText).copy(alpha = (0.60f * cornerHintOpacity).coerceIn(0f, 1f))
                    val cornerPad = when (upHintAlign) {
                        Alignment.TopStart -> Modifier.padding(top = 2.dp, start = 4.dp)
                        Alignment.TopCenter -> Modifier.padding(top = 2.dp)
                        else -> Modifier.padding(top = 2.dp, end = 4.dp)
                    }
                    Box(Modifier.fillMaxSize()) {
                        Text(
                            label,
                            modifier = Modifier.align(Alignment.Center).padding(horizontal = 2.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = customSkin?.second ?: defaultText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            upHint,
                            modifier = Modifier.align(upHintAlign).then(cornerPad),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            lineHeight = 11.sp,
                            color = cornerColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                        )
                    }
                } else {
                    Text(
                        label,
                        modifier = Modifier.padding(horizontal = 2.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = customSkin?.second ?: defaultText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioNumberRowPreview(
    keys: List<String>,
    slotConfigs: List<com.kingzcheung.xime.settings.NumberRowSlotConfig>,
    selectedIndex: Int?,
    cornerHintOpacity: Float,
    shortcutActionShowIcons: Boolean,
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    onKeyClick: (index: Int, styleId: String, label: String) -> Unit,
    onAddClick: () -> Unit,
) {
    val aligned = com.kingzcheung.xime.settings.NumberRowBindings.alignConfigs(keys.size, slotConfigs)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        keys.forEachIndexed { idx, slotText ->
            val cfg = aligned[idx]
            val styleId = KeyCustomStyleConfig.numberRowKeyId(idx, slotText)
            val tapAction = com.kingzcheung.xime.settings.NumberRowBindings.resolvedTapAction(slotText, cfg)
            val displayLabel = com.kingzcheung.xime.settings.NumberRowBindings.resolvedTapDisplayLabel(slotText, cfg)
            val allowIcon = shortcutActionShowIcons && cfg.tapLabel.isNullOrBlank()
            val (centerVectorIcon, centerBitmapIcon) = com.kingzcheung.xime.ui.keyboard.rememberShortcutActionIcons(tapAction, allowIcon)
            val upHint = com.kingzcheung.xime.settings.NumberRowBindings.resolvedUpSymbol(idx, cfg)
                .takeIf { cfg.showCornerHints && it.isNotEmpty() }
            val downHint = com.kingzcheung.xime.settings.NumberRowBindings.resolvedDownSymbol(cfg)
                .takeIf { cfg.showCornerHints && it.isNotEmpty() }
            StudioKeyCap(
                label = displayLabel,
                weight = 1f * customStyle.widthScaleFor(styleId),
                selected = selectedIndex == idx,
                special = false,
                heightDp = 38,
                customStyle = customStyle,
                styleKeyId = styleId,
                isDark = isDark,
                upHint = upHint,
                downHint = downHint,
                cornerHintOpacity = cornerHintOpacity,
                centerVectorIcon = centerVectorIcon,
                centerBitmapIcon = centerBitmapIcon,
            ) { onKeyClick(idx, styleId, displayLabel) }
        }
        Surface(
            modifier = Modifier
                .weight(0.75f)
                .height(38.dp)
                .clickable(onClick = onAddClick),
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = "新增数字行按键",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun studioPreviewKeyBg(
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    special: Boolean,
    styleKeyId: String?,
    fallback: Color,
): Color {
    val p = customStyle.paletteFor(isDark)
    val argb = when {
        styleKeyId == "enter" -> p.enterKeyBgArgb ?: p.functionKeyBgArgb
        special -> p.functionKeyBgArgb
        else -> p.keyBgArgb
    }
    return argb?.let(::Color) ?: fallback
}

private fun studioPreviewKeyText(
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    special: Boolean,
    fallback: Color,
): Color {
    val p = customStyle.paletteFor(isDark)
    val argb = if (special) p.functionKeyTextArgb else p.keyTextArgb
    return argb?.let(::Color) ?: fallback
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
    upHint: String? = null,
    downHint: String? = null,
    upHintAlign: Alignment? = null,
    cornerHintOpacity: Float = 1f,
    centerVectorIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    centerBitmapIcon: androidx.compose.ui.graphics.ImageBitmap? = null,
    onClick: () -> Unit,
) {
    val defaultBg = studioPreviewKeyBg(
        customStyle = customStyle,
        isDark = isDark,
        special = special,
        styleKeyId = styleKeyId,
        fallback = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            special -> MaterialTheme.colorScheme.surfaceContainerHighest
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
    )
    val defaultText = studioPreviewKeyText(customStyle, isDark, special = special, fallback = MaterialTheme.colorScheme.onSurface)
    val customSkin = customStyle.resolveSkinColors(styleKeyId, isDark, defaultBg, defaultText, isFunctionKey = special)
    val keyImgFile = customStyle.resolveKeyImageFile(styleKeyId, isDark)
    val keyImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(keyImgFile, studioKeyImageBucket(styleKeyId))
    val keyImgAlpha = customStyle.resolveKeyImageAlpha(styleKeyId, isDark)
    val unifiedImg = rememberUnifiedKeyOverlayImage(customStyle, isDark, styleKeyId)
    val unifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val layeredBg = customStyle.resolveUnifiedLayeredSingleKeyBg(styleKeyId, isDark, defaultBg)
    val radius = customStyle.resolveCornerRadius(styleKeyId, 8.dp)
    val extraInset = (customStyle.geometryFor(styleKeyId)?.visualInsetDp ?: 0f).coerceIn(0f, 6f).dp
    val showHints = !hidden && (!upHint.isNullOrEmpty() || !downHint.isNullOrEmpty())
    val isBrushPainted = isBrushPaintedKey(styleKeyId)
    Box(
        modifier = Modifier
            .weight(weight.coerceAtLeast(0.05f))
            .height(heightDp.dp)
            .padding(extraInset)
            .alpha(if (hidden) 0.45f else 1f)
            .registerBrushKey(styleKeyId),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .clickable(onClick = onClick),
            shape = keyCapShape(radius),
            color = customSkin?.first ?: defaultBg,
            border = when {
                isBrushPainted -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                selected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                hidden -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                else -> null
            },
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heightDp.dp)
                    .drawKeyCapSkinImage(
                        unifiedOverlayImage = unifiedImg,
                        unifiedOverlayAlpha = unifiedAlpha,
                        singleKeyImage = keyImg,
                        singleKeyAlpha = keyImgAlpha,
                        singleKeyBgOverlay = layeredBg,
                        unifiedOverlayCrop = customStyle.resolveUnifiedKeyOverlayCrop(isDark, styleKeyId),
                        singleKeyCrop = customStyle.resolveKeyImageCrop(styleKeyId, isDark),
                    ),
            ) {
                if (showHints && upHintAlign != null && downHint.isNullOrEmpty() && centerBitmapIcon == null && centerVectorIcon == null) {
                    val studioSubColor = customStyle.paletteFor(isDark).keySubTextArgb?.let {
                        val c = Color(it)
                        c.copy(alpha = (c.alpha * cornerHintOpacity).coerceIn(0f, 1f))
                    }
                    val cornerColor = studioSubColor
                        ?: (customSkin?.second ?: defaultText).copy(alpha = (0.60f * cornerHintOpacity).coerceIn(0f, 1f))
                    val cornerPad = when (upHintAlign) {
                        Alignment.TopStart -> Modifier.padding(top = 2.dp, start = 4.dp)
                        Alignment.TopCenter -> Modifier.padding(top = 2.dp)
                        else -> Modifier.padding(top = 2.dp, end = 4.dp)
                    }
                    Box(Modifier.fillMaxSize()) {
                        Text(
                            label,
                            modifier = Modifier.align(Alignment.Center).padding(horizontal = 2.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = customSkin?.second ?: defaultText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            upHint.orEmpty(),
                            modifier = Modifier.align(upHintAlign).then(cornerPad),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            lineHeight = 11.sp,
                            color = cornerColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                        )
                    }
                } else if (showHints) {
                    val studioSubColor = customStyle.paletteFor(isDark).keySubTextArgb?.let {
                        val c = Color(it)
                        c.copy(alpha = (c.alpha * cornerHintOpacity).coerceIn(0f, 1f))
                    }
                    val cornerColor = studioSubColor
                        ?: (customSkin?.second ?: defaultText).copy(alpha = (0.72f * cornerHintOpacity).coerceIn(0f, 1f))
                    Column(
                        modifier = Modifier.fillMaxSize().padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        Text(
                            upHint.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            lineHeight = 11.sp,
                            color = cornerColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                        )
                        if (centerBitmapIcon != null) {
                            Image(
                                bitmap = centerBitmapIcon,
                                contentDescription = label,
                                modifier = Modifier.size(16.dp).clip(RoundedCornerShape(3.dp)),
                            )
                        } else if (centerVectorIcon != null) {
                            Icon(
                                imageVector = centerVectorIcon,
                                contentDescription = label,
                                tint = customSkin?.second ?: defaultText,
                                modifier = Modifier.size(15.dp),
                            )
                        } else {
                            Text(
                                label,
                                modifier = Modifier.padding(horizontal = 2.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = customSkin?.second ?: defaultText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            downHint.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            lineHeight = 11.sp,
                            color = cornerColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                        )
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        if (centerBitmapIcon != null) {
                            Image(
                                bitmap = centerBitmapIcon,
                                contentDescription = label,
                                modifier = Modifier.size(if (hidden) 15.dp else 18.dp).clip(RoundedCornerShape(4.dp)),
                            )
                        } else if (centerVectorIcon != null) {
                            Icon(
                                imageVector = centerVectorIcon,
                                contentDescription = label,
                                tint = customSkin?.second ?: defaultText,
                                modifier = Modifier.size(if (hidden) 15.dp else 17.dp),
                            )
                        } else if (styleKeyId == "language" || label == "🌐") {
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
                                color = customSkin?.second ?: defaultText,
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
}

/* ========================================================================== */
/* 单键尺寸/圆角 & 单键皮肤（带透明度滑块）子面板                              */
/* ========================================================================== */

/** 26 键 / 14 键 / 乱序 17 键 / 自定义布局共用的底排真实比例预览：仅渲染当前可见键，权重与真键盘 100% 一致。 */
@Composable
private fun StudioPreviewBottomRow(
    bottom: StudioBottomRowWeights,
    rowHeightDp: Int,
    spacingDp: Int,
    activeFn: KeyFunctionTarget?,
    customStyle: KeyCustomStyleConfig,
    inputSettings: KeyboardInputPreferences,
    isDark: Boolean,
    english: Boolean,
    bottomPunctOverrides: Map<String, String>,
    showUpHints: Boolean,
    showDownHints: Boolean,
    onSelectFn: (keyId: String, target: KeyFunctionTarget) -> Unit,
) {
    val (defComma, defPeriod) = remember(english) {
        spacePunctuationKeys(true, true, fullWidth = true, english = english)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacingDp.dp)) {
        if (bottom.symbolVisible && bottom.symbol > 0f) {
            StudioKeyCap(
                label = customStyle.resolvedSymbolLabel(),
                weight = bottom.symbol,
                selected = activeFn == KeyFunctionTarget.SYMBOL,
                special = true,
                heightDp = rowHeightDp,
                customStyle = customStyle,
                styleKeyId = "symbol",
                isDark = isDark,
            ) { onSelectFn("symbol", KeyFunctionTarget.SYMBOL) }
        }
        if (bottom.numberVisible && bottom.number > 0f) {
            StudioKeyCap(
                label = customStyle.resolvedNumberLabel(),
                weight = bottom.number,
                selected = activeFn == KeyFunctionTarget.NUMBER,
                special = true,
                heightDp = rowHeightDp,
                customStyle = customStyle,
                styleKeyId = "number",
                isDark = isDark,
            ) { onSelectFn("number", KeyFunctionTarget.NUMBER) }
        }
        if (inputSettings.languageKeyOnLeft && bottom.languageVisible && bottom.language > 0f) {
            StudioKeyCap(
                label = "🌐",
                weight = bottom.language,
                selected = activeFn == KeyFunctionTarget.LANGUAGE,
                special = true,
                heightDp = rowHeightDp,
                customStyle = customStyle,
                styleKeyId = "language",
                isDark = isDark,
            ) { onSelectFn("language", KeyFunctionTarget.LANGUAGE) }
        }
        if (bottom.commaVisible && bottom.comma > 0f && defComma != null) {
            val commaId = QwertySwipeSymbols.COMMA_KEY
            val commaAction = QwertySwipeSymbols.resolvedBottomPunctuationTapAction(commaId, defComma.primary, bottomPunctOverrides)
            val commaLabelOverride = QwertySwipeSymbols.resolvedBottomPunctuationTapLabel(commaId, bottomPunctOverrides)
            val tapLabel = QwertySwipeSymbols.resolvedBottomPunctuationDisplayLabel(commaId, defComma.primary, bottomPunctOverrides)
            val commaAllowIcon = inputSettings.shortcutActionShowIcons && commaLabelOverride.isNullOrBlank()
            val (commaVectorIcon, commaBitmapIcon) = com.kingzcheung.xime.ui.keyboard.rememberShortcutActionIcons(commaAction, commaAllowIcon)
            val commaUpHint = (bottomPunctOverrides["up.$commaId"] ?: defComma.alternate)
                .takeIf { customStyle.resolveUpCornerVisible(commaId, showUpHints) && it.isNotEmpty() }
            val commaDownHint = bottomPunctOverrides["down.$commaId"].orEmpty()
                .takeIf { customStyle.resolveDownCornerVisible(commaId, showDownHints) && it.isNotEmpty() }
            StudioKeyCap(
                label = tapLabel,
                weight = bottom.comma,
                selected = activeFn == KeyFunctionTarget.COMMA,
                special = false,
                heightDp = rowHeightDp,
                customStyle = customStyle,
                styleKeyId = "comma",
                isDark = isDark,
                upHint = commaUpHint,
                downHint = commaDownHint,
                cornerHintOpacity = inputSettings.cornerHintOpacity,
                centerVectorIcon = commaVectorIcon,
                centerBitmapIcon = commaBitmapIcon,
            ) { onSelectFn("comma", KeyFunctionTarget.COMMA) }
        }
        StudioKeyCap(
            label = if (english) {
                customStyle.customEnglishSpaceLabel?.takeIf { it.isNotEmpty() } ?: "English"
            } else {
                customStyle.customSpaceLabel?.takeIf { it.isNotEmpty() } ?: "空格"
            },
            weight = bottom.space,
            selected = activeFn == KeyFunctionTarget.SPACE,
            special = false,
            heightDp = rowHeightDp,
            customStyle = customStyle,
            styleKeyId = "space",
            isDark = isDark,
        ) { onSelectFn("space", KeyFunctionTarget.SPACE) }
        if (bottom.periodVisible && bottom.period > 0f && defPeriod != null) {
            val periodId = QwertySwipeSymbols.PERIOD_KEY
            val periodAction = QwertySwipeSymbols.resolvedBottomPunctuationTapAction(periodId, defPeriod.primary, bottomPunctOverrides)
            val periodLabelOverride = QwertySwipeSymbols.resolvedBottomPunctuationTapLabel(periodId, bottomPunctOverrides)
            val tapLabel = QwertySwipeSymbols.resolvedBottomPunctuationDisplayLabel(periodId, defPeriod.primary, bottomPunctOverrides)
            val periodAllowIcon = inputSettings.shortcutActionShowIcons && periodLabelOverride.isNullOrBlank()
            val (periodVectorIcon, periodBitmapIcon) = com.kingzcheung.xime.ui.keyboard.rememberShortcutActionIcons(periodAction, periodAllowIcon)
            val periodUpHint = (bottomPunctOverrides["up.$periodId"] ?: defPeriod.alternate)
                .takeIf { customStyle.resolveUpCornerVisible(periodId, showUpHints) && it.isNotEmpty() }
            val periodDownHint = bottomPunctOverrides["down.$periodId"].orEmpty()
                .takeIf { customStyle.resolveDownCornerVisible(periodId, showDownHints) && it.isNotEmpty() }
            StudioKeyCap(
                label = tapLabel,
                weight = bottom.period,
                selected = activeFn == KeyFunctionTarget.PERIOD,
                special = false,
                heightDp = rowHeightDp,
                customStyle = customStyle,
                styleKeyId = "period",
                isDark = isDark,
                upHint = periodUpHint,
                downHint = periodDownHint,
                cornerHintOpacity = inputSettings.cornerHintOpacity,
                centerVectorIcon = periodVectorIcon,
                centerBitmapIcon = periodBitmapIcon,
            ) { onSelectFn("period", KeyFunctionTarget.PERIOD) }
        }
        if (!inputSettings.languageKeyOnLeft && bottom.languageVisible && bottom.language > 0f) {
            StudioKeyCap(
                label = "🌐",
                weight = bottom.language,
                selected = activeFn == KeyFunctionTarget.LANGUAGE,
                special = true,
                heightDp = rowHeightDp,
                customStyle = customStyle,
                styleKeyId = "language",
                isDark = isDark,
            ) { onSelectFn("language", KeyFunctionTarget.LANGUAGE) }
        }
        StudioKeyCap(
            label = "↵",
            weight = bottom.enter,
            selected = activeFn == KeyFunctionTarget.ENTER,
            special = true,
            heightDp = rowHeightDp,
            customStyle = customStyle,
            styleKeyId = "enter",
            isDark = isDark,
        ) { onSelectFn("enter", KeyFunctionTarget.ENTER) }
    }
}

/** 皮肤工坊统一字母键帽内容（与真键盘一致采用 Box 叠放角标，避免紧凑行高下三行 Column 纵向裁切）。 */
@Composable
private fun StudioPreviewLetterKeyContent(
    label: String,
    labelColor: Color,
    customStyle: KeyCustomStyleConfig,
    showUp: Boolean,
    upText: String,
    upIcon: androidx.compose.ui.graphics.vector.ImageVector?,
    upTint: Color,
    showDown: Boolean,
    downText: String,
    downIcon: androidx.compose.ui.graphics.vector.ImageVector?,
    downTint: Color,
    mergedLetterColors: Pair<Color?, Color?>? = null,
    upUnderline: Boolean = false,
    downUnderline: Boolean = false,
    downCenterOverride: Boolean = false,
) {
    val upAlign = when (customStyle.upCornerAlign) {
        KeyCustomStyleConfig.CORNER_ALIGN_START -> Alignment.TopStart
        KeyCustomStyleConfig.CORNER_ALIGN_CENTER -> Alignment.TopCenter
        else -> Alignment.TopEnd
    }
    val downAlign = if (downCenterOverride) {
        Alignment.BottomCenter
    } else when (customStyle.downCornerAlign) {
        KeyCustomStyleConfig.CORNER_ALIGN_END -> Alignment.BottomEnd
        KeyCustomStyleConfig.CORNER_ALIGN_CENTER -> Alignment.BottomCenter
        else -> Alignment.BottomStart
    }
    val cornerStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = 8.5.sp,
        lineHeight = 9.5.sp,
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
    )
    val mainStyle = MaterialTheme.typography.titleSmall.copy(
        fontSize = 14.sp,
        lineHeight = 16.sp,
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 2.5.dp, vertical = 1.5.dp),
    ) {
        if (showUp && (upIcon != null || upText.isNotEmpty())) {
            Box(modifier = Modifier.align(upAlign)) {
                if (upIcon != null) {
                    Icon(
                        imageVector = upIcon,
                        contentDescription = upText,
                        tint = upTint,
                        modifier = Modifier.size(10.dp),
                    )
                } else {
                    Text(
                        text = upText,
                        style = cornerStyle,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = TextDecoration.Underline.takeIf { upUnderline },
                        color = upTint,
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = (customStyle.activeTypography().keyTextOffsetYDp ?: 0f).dp),
        ) {
            if (label.length == 2 && mergedLetterColors != null) {
                Text(
                    text = androidx.compose.ui.text.buildAnnotatedString {
                        val c0 = mergedLetterColors.first
                        val c1 = mergedLetterColors.second
                        if (c0 != null) pushStyle(androidx.compose.ui.text.SpanStyle(color = c0))
                        append(label[0])
                        if (c0 != null) pop()
                        if (c1 != null) pushStyle(androidx.compose.ui.text.SpanStyle(color = c1))
                        append(label[1])
                        if (c1 != null) pop()
                    },
                    style = mainStyle,
                    color = labelColor,
                    maxLines = 1,
                    softWrap = false,
                )
            } else {
                Text(
                    text = label,
                    style = mainStyle,
                    color = labelColor,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        if (showDown && (downIcon != null || downText.isNotEmpty())) {
            Box(modifier = Modifier.align(downAlign)) {
                if (downIcon != null) {
                    Icon(
                        imageVector = downIcon,
                        contentDescription = downText,
                        tint = downTint,
                        modifier = Modifier.size(10.dp),
                    )
                } else {
                    Text(
                        text = downText,
                        style = cornerStyle,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = TextDecoration.Underline.takeIf { downUnderline },
                        color = downTint,
                    )
                }
            }
        }
    }
}

/** 预览键盘外侧的已隐藏底排按键紧凑恢复条（不占用 4 排按键高度，确保整图覆盖与底排比例完全保真）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudioHiddenBottomKeysBar(
    bottom: StudioBottomRowWeights,
    activeFn: KeyFunctionTarget?,
    customStyle: KeyCustomStyleConfig,
    english: Boolean,
    bottomPunctOverrides: Map<String, String>,
    onSelectFn: (keyId: String, target: KeyFunctionTarget) -> Unit,
) {
    val (defComma, defPeriod) = remember(english) {
        spacePunctuationKeys(true, true, fullWidth = true, english = english)
    }
    val hiddenEntries = buildList {
        if (!bottom.symbolVisible) add(Triple("symbol", KeyFunctionTarget.SYMBOL, customStyle.resolvedSymbolLabel()))
        if (!bottom.numberVisible) add(Triple("number", KeyFunctionTarget.NUMBER, customStyle.resolvedNumberLabel()))
        if (!bottom.commaVisible && defComma != null) {
            val label = QwertySwipeSymbols.resolvedBottomPunctuationDisplayLabel(
                QwertySwipeSymbols.COMMA_KEY, defComma.primary, bottomPunctOverrides,
            )
            add(Triple("comma", KeyFunctionTarget.COMMA, label))
        }
        if (!bottom.periodVisible && defPeriod != null) {
            val label = QwertySwipeSymbols.resolvedBottomPunctuationDisplayLabel(
                QwertySwipeSymbols.PERIOD_KEY, defPeriod.primary, bottomPunctOverrides,
            )
            add(Triple("period", KeyFunctionTarget.PERIOD, label))
        }
        if (!bottom.languageVisible) add(Triple("language", KeyFunctionTarget.LANGUAGE, "🌐"))
    }
    if (hiddenEntries.isEmpty()) return
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "已隐藏底排键：",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterVertically),
        )
        hiddenEntries.forEach { (keyId, target, label) ->
            SettingsChoiceChip(
                selected = activeFn == target,
                onClick = { onSelectFn(keyId, target) },
                label = {
                    if (keyId == "language") {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = "切换语言",
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Text(label, maxLines = 1)
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PerKeyGeometryPanel(
    context: Context,
    keyId: String,
    label: String,
    customStyle: KeyCustomStyleConfig,
    allowWidth: Boolean = true,
    widthDisabledHint: String? = null,
) {
    val geo = customStyle.rawGeometryFor(keyId)
    val widthScale = geo?.widthScale ?: customStyle.widthScaleFor(keyId)
    val insetDp = geo?.visualInsetDp ?: 0f
    val cornerDp = geo?.cornerRadiusDp

    if (allowWidth) {
        val inputPrefsNow = remember(context) { KeyboardInputPreferences.read(context) }
        val ruler = remember(keyId, customStyle, inputPrefsNow) {
            resolveStudioWidthRuler(
                keyId = keyId,
                scope = customStyle.geometryScope,
                numberKeyboardSpacePosition = inputPrefsNow.numberKeyboardSpacePosition,
                customStyle = customStyle,
                inputSettings = inputPrefsNow,
            )
        }
        if (ruler != null) {
            val isElasticSpace = keyId == "space" &&
                customStyle.geometryScope != KeyCustomStyleConfig.SCOPE_NUMBER &&
                customStyle.geometryScope != KeyCustomStyleConfig.SCOPE_SYMBOL
            val actualAutoSpace = remember(isElasticSpace, customStyle, inputPrefsNow) {
                if (!isElasticSpace) null
                else when (customStyle.geometryScope) {
                    KeyCustomStyleConfig.SCOPE_T9, KeyCustomStyleConfig.SCOPE_STROKE -> {
                        val symbolHidden = customStyle.isKeyHidden("symbol")
                        val showBottomNumber = !customStyle.isKeyHidden("number") &&
                            (!symbolHidden || inputPrefsNow.nineGridExtendSideRailWhenSymbolHidden)
                        com.kingzcheung.xime.ui.keyboard.resolveNineGridBottomRowWeights(
                            showNumber = showBottomNumber,
                            showLanguage = !customStyle.isKeyHidden("language"),
                            numberScale = customStyle.widthScaleFor("number"),
                            languageScale = customStyle.widthScaleFor("language"),
                            spaceScale = 1f,
                        ).space
                    }
                    else -> com.kingzcheung.xime.ui.keyboard.resolveQwertyBottomRowWeights(
                        bottom = QwertyBottomRowWeights.Standard,
                        symbolVisible = !customStyle.isKeyHidden("symbol"),
                        numberVisible = !customStyle.isKeyHidden("number"),
                        commaVisible = inputPrefsNow.qwertyCommaKey && !customStyle.isKeyHidden("comma"),
                        periodVisible = inputPrefsNow.qwertyPeriodKey && !customStyle.isKeyHidden("period"),
                        languageVisible = !customStyle.isKeyHidden("language"),
                        symbolScale = customStyle.widthScaleFor("symbol"),
                        numberScale = customStyle.widthScaleFor("number"),
                        commaScale = customStyle.widthScaleFor("comma"),
                        periodScale = customStyle.widthScaleFor("period"),
                        languageScale = customStyle.widthScaleFor("language"),
                        enterScale = customStyle.widthScaleFor("enter"),
                        spaceScale = 1f,
                    ).space
                }
            }
            val unitWidth = ruler.toUnitWidth(widthScale)
            val isDefault = geo?.widthScale == null || kotlin.math.abs(widthScale - 1f) < 0.005f
            val shownWidth = if (isDefault && actualAutoSpace != null) actualAutoSpace else unitWidth
            val sliderValue = shownWidth.coerceIn(ruler.minUnitWidth, ruler.maxUnitWidth)
            val widthValueLabel = when {
                isDefault && actualAutoSpace != null && kotlin.math.abs(actualAutoSpace - ruler.baseUnitWidth) >= 0.005f ->
                    "${"%.2f".format(actualAutoSpace)}（自动）"
                isDefault -> "${"%.2f".format(shownWidth)}（默认）"
                else -> "%.2f".format(shownWidth)
            }
            val widthSubtitle = if (isElasticSpace) {
                "默认 ${"%.2f".format(ruler.baseUnitWidth)}，未单独调整时自动吸收同排键宽增减"
            } else {
                "当前键默认 ${"%.2f".format(ruler.baseUnitWidth)}，优先由弹性键吸收增减"
            }
            val anchorMod = listOf("宽窄比例（同排其他键自动让宽）", "单键宽窄与内缩圆角").fold(Modifier.fillMaxWidth()) { acc, key ->
                acc.settingsSearchAnchor(key, bleed = 6.dp, bleedVertical = 4.dp)
            }
            val span = (ruler.maxUnitWidth - ruler.minUnitWidth).coerceAtLeast(0.01f)
            val tickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            val trackColors = SliderDefaults.colors()
            Column(anchorMod, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("宽窄比例（${ruler.unitDescription}）", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            widthSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!isDefault) {
                            ResetDefaultCapsuleButton {
                                KeyCustomStyleStore.save(context, customStyle.withGeometry(keyId) { it.copy(widthScale = null) })
                            }
                        }
                        Text(
                            widthValueLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Slider(
                    value = sliderValue,
                    onValueChange = { u ->
                        KeyCustomStyleStore.save(context, customStyle.withGeometry(keyId) { it.copy(widthScale = ruler.toWidthScale(u)) })
                    },
                    valueRange = ruler.minUnitWidth..ruler.maxUnitWidth,
                    track = { sliderState ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .drawWithContent {
                                    drawContent()
                                    val rtl = layoutDirection == LayoutDirection.Rtl
                                    val tickW = 2.dp.toPx()
                                    val tickH = 7.dp.toPx()
                                    val topY = size.height + 2.dp.toPx()
                                    ruler.presets.forEach { preset ->
                                        if (!ruler.isAtPreset(shownWidth, preset)) {
                                            val rawFrac = ((ruler.snappedUnitWidth(preset) - ruler.minUnitWidth) / span).coerceIn(0f, 1f)
                                            val frac = if (rtl) 1f - rawFrac else rawFrac
                                            drawRoundRect(
                                                color = tickColor,
                                                topLeft = Offset(size.width * frac - tickW / 2f, topY),
                                                size = Size(tickW, tickH),
                                                cornerRadius = CornerRadius(1.dp.toPx()),
                                            )
                                        }
                                    }
                                },
                        ) {
                            SliderDefaults.Track(
                                sliderState = sliderState,
                                colors = trackColors,
                                drawStopIndicator = null,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (ruler.presets.isNotEmpty()) {
                    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
                        ruler.presets.forEach { preset ->
                            val selected = ruler.isAtPreset(shownWidth, preset)
                            SettingsChoiceChip(
                                selected = selected,
                                onClick = {
                                    KeyCustomStyleStore.save(
                                        context,
                                        customStyle.withGeometry(keyId) { it.copy(widthScale = ruler.toWidthScale(preset.unitWidth)) },
                                    )
                                },
                                label = { Text("${preset.label} ${"%.2f".format(preset.unitWidth)}") },
                            )
                        }
                    }
                }
            }
        } else {
            val isDefaultScale = geo?.widthScale == null || kotlin.math.abs(widthScale - 1f) < 0.005f
            StudioSliderRow(
                title = "宽窄比例（同排其他键自动让宽）",
                valueLabel = if (isDefaultScale) "1.00x（默认）" else "${"%.2f".format(widthScale)}x",
                value = widthScale.coerceIn(KeyCustomStyleConfig.MIN_WIDTH_SCALE, KeyCustomStyleConfig.MAX_WIDTH_SCALE),
                valueRange = KeyCustomStyleConfig.MIN_WIDTH_SCALE..KeyCustomStyleConfig.MAX_WIDTH_SCALE,
                steps = 0,
                searchAliases = listOf("单键宽窄与内缩圆角"),
                onReset = if (!isDefaultScale) {
                    { KeyCustomStyleStore.save(context, customStyle.withGeometry(keyId) { it.copy(widthScale = null) }) }
                } else null,
            ) { v ->
                KeyCustomStyleStore.save(context, customStyle.withGeometry(keyId) { it.copy(widthScale = v) })
            }
        }
    } else if (!widthDisabledHint.isNullOrBlank()) {
        Text(
            widthDisabledHint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
        onReset = if (kotlin.math.abs(insetDp) > 0.05f) ({
            KeyCustomStyleStore.save(context, customStyle.withGeometry(keyId) { it.copy(visualInsetDp = null) })
        }) else null,
    ) { v ->
        KeyCustomStyleStore.save(context, customStyle.withGeometry(keyId) { it.copy(visualInsetDp = v) })
    }

    StudioSliderRow(
        title = "单键圆角弧度",
        valueLabel = when {
            cornerDp == null -> "跟随全局"
            cornerDp >= KeyCustomStyleConfig.MAX_CORNER_DP -> "胶囊"
            else -> "${cornerDp.roundToInt()} dp"
        },
        value = (cornerDp ?: customStyle.globalCornerRadiusDp ?: 8f).coerceIn(
            KeyCustomStyleConfig.MIN_CORNER_DP,
            KeyCustomStyleConfig.MAX_CORNER_DP,
        ),
        valueRange = KeyCustomStyleConfig.MIN_CORNER_DP..KeyCustomStyleConfig.MAX_CORNER_DP,
        steps = 23,
        onReset = if (cornerDp != null) ({
            KeyCustomStyleStore.save(context, customStyle.withGeometry(keyId) { it.copy(cornerRadiusDp = null) })
        }) else null,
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

/** 由「按键」设置区注入，允许单键皮肤页内直接切换浅色/深色预览与编辑状态。 */
internal val LocalStudioKeysDarkSetter = staticCompositionLocalOf<((Boolean) -> Unit)?> { null }

/** 预览键盘格式刷划选坐标表（与拆词划选同一套根坐标命中机制）。 */
private class BrushKeyBoundsRegistry {
    val bounds = mutableMapOf<String, Rect>()

    fun findKeyAtRoot(rootPos: Offset): String? =
        bounds.entries.firstOrNull { (_, r) -> r.contains(rootPos) }?.key
}

private val LocalBrushKeyRegistry = staticCompositionLocalOf<BrushKeyBoundsRegistry?> { null }
private val LocalBrushPaintedKeys = staticCompositionLocalOf<Set<String>> { emptySet() }

@Composable
private fun Modifier.registerBrushKey(keyId: String?): Modifier {
    val registry = LocalBrushKeyRegistry.current
    if (registry == null || keyId.isNullOrBlank()) return this
    DisposableEffect(registry, keyId) {
        onDispose { registry.bounds.remove(keyId) }
    }
    return this.onGloballyPositioned { coords ->
        registry.bounds[keyId] = coords.boundsInRoot()
    }
}

@Composable
private fun isBrushPaintedKey(keyId: String?): Boolean {
    if (keyId.isNullOrBlank()) return false
    val painted = LocalBrushPaintedKeys.current
    if (keyId in painted) return true
    val norm = com.kingzcheung.xime.settings.CustomKeySoundManager.normalizeSoundKeyId(keyId)
    return norm in painted
}

/**
 * 预览键盘格式刷划选容器：
 * - 非格式刷状态零开销透传；
 * - 开启格式刷后支持手指按住划选多个按键（对齐拆词选定交互：起手在未刷键上则一路刷上，起手在已刷键上则一路取消恢复）；
 * - 普通短按仍交由按键自身的 clickable 触发点按切换（刷上 / 再次点击取消）。
 */
@Composable
private fun BrushDragSelectBox(
    active: Boolean,
    paintedKeys: Set<String>,
    onApplyKey: (keyId: String, paint: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val registry = remember { BrushKeyBoundsRegistry() }
    var containerRoot by remember { mutableStateOf(Offset.Zero) }
    val latestPainted by rememberUpdatedState(paintedKeys)
    val latestApply by rememberUpdatedState(onApplyKey)

    CompositionLocalProvider(
        LocalBrushKeyRegistry provides registry,
        LocalBrushPaintedKeys provides paintedKeys,
    ) {
        Box(
            modifier = modifier
                .onGloballyPositioned { containerRoot = it.positionInRoot() }
                .then(
                    if (active) {
                        Modifier.pointerInput(Unit) {
                            var dragPaintMode: Boolean? = null
                            val visitedInDrag = linkedSetOf<String>()
                            fun handleRootPos(rootPos: Offset) {
                                val hit = registry.findKeyAtRoot(rootPos) ?: return
                                if (hit in visitedInDrag) return
                                val mode = dragPaintMode ?: run {
                                    val norm = com.kingzcheung.xime.settings.CustomKeySoundManager.normalizeSoundKeyId(hit)
                                    val already = hit in latestPainted || norm in latestPainted
                                    (!already).also { dragPaintMode = it }
                                }
                                visitedInDrag.add(hit)
                                latestApply(hit, mode)
                            }
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    dragPaintMode = null
                                    visitedInDrag.clear()
                                    handleRootPos(startOffset + containerRoot)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    handleRootPos(change.position + containerRoot)
                                },
                                onDragEnd = {
                                    dragPaintMode = null
                                    visitedInDrag.clear()
                                },
                                onDragCancel = {
                                    dragPaintMode = null
                                    visitedInDrag.clear()
                                },
                            )
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            content()
        }
    }
}

@Composable
private fun StudioBrushKeyboardHost(
    unifiedHost: UnifiedKeyOverlayHost,
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    skinBrush: KeySkinBrush?,
    soundBrush: KeySoundBrush?,
    onApplyKey: (keyId: String, paint: Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    val active = skinBrush != null || soundBrush != null
    val paintedKeys = remember(skinBrush, soundBrush) {
        when {
            skinBrush != null -> skinBrush.paintedOriginals.keys
            soundBrush != null -> soundBrush.paintedOriginals.keys
            else -> emptySet()
        }
    }
    CompositionLocalProvider(
        LocalUnifiedKeyOverlayHost provides unifiedHost,
        LocalKeyCustomStyleConfig provides customStyle,
        LocalKeyCustomStyleDark provides customStyle.effectiveSkinDark(isDark),
    ) {
        BrushDragSelectBox(
            active = active,
            paintedKeys = paintedKeys,
            onApplyKey = onApplyKey,
            content = content,
        )
    }
}

private data class KeySkinBrush(
    val sourceKeyId: String,
    val sourceLabel: String,
    val skin: com.kingzcheung.xime.settings.KeySkinOverride,
    val isDark: Boolean,
    val textOnly: Boolean = false,
    /** 本次格式刷会话中已刷按键 -> 刷之前的原始皮肤（用于二次点击或滑选取消时精准恢复）。 */
    val paintedOriginals: Map<String, com.kingzcheung.xime.settings.KeySkinOverride?> = emptyMap(),
) {
    val paintedCount: Int get() = paintedOriginals.size
}

private data class KeySoundBrush(
    val sourceKeyId: String,
    val sourceLabel: String,
    val entry: com.kingzcheung.xime.settings.CustomKeySoundEntry,
    /** 本次格式刷会话中已刷按键 -> 刷之前的原始音效（null 表示原本无单键音效）。 */
    val paintedOriginals: Map<String, com.kingzcheung.xime.settings.CustomKeySoundEntry?> = emptyMap(),
) {
    val paintedCount: Int get() = paintedOriginals.size
}

private fun foregroundColorLabelForKey(keyId: String): String = when (keyId) {
    "enter", "shift", "emoji", "symbol_lock" -> "按键图标色"
    "delete", "space", "language" -> "图标/文字色"
    else -> "按键文字色"
}

/**
 * 将皮肤格式刷应用或取消到 [targetStyleId]：
 * - [forcePaint] = null 表示点击切换（未刷则刷上，已刷则还原刷前原样式并取消选中）；
 * - [forcePaint] = true / false 供划选连刷或划选取消使用；
 * - 始终从 [KeyCustomStyleStore.load] 读取最新内存快照，避免快速滑过多个按键时丢写。
 */
private fun applyOrToggleSkinBrush(
    context: Context,
    geometryScope: String?,
    targetStyleId: String,
    brush: KeySkinBrush,
    forcePaint: Boolean? = null,
): KeySkinBrush {
    if (targetStyleId == brush.sourceKeyId) return brush
    val alreadyPainted = targetStyleId in brush.paintedOriginals
    val shouldPaint = forcePaint ?: !alreadyPainted
    if (shouldPaint == alreadyPainted) return brush

    val latest = KeyCustomStyleStore.load(context).withGeometryScope(geometryScope)
    return if (shouldPaint) {
        val original = latest.rawSkinFor(targetStyleId, brush.isDark)
        val next = if (brush.textOnly) {
            latest.withSkin(targetStyleId, brush.isDark) { cur ->
                cur.copy(textColorArgb = brush.skin.textColorArgb)
            }
        } else {
            latest.applySkinToKeys(listOf(targetStyleId), brush.isDark, brush.skin)
        }
        KeyCustomStyleStore.save(context, next)
        brush.copy(paintedOriginals = brush.paintedOriginals + (targetStyleId to original))
    } else {
        val original = brush.paintedOriginals[targetStyleId]
        val next = if (brush.textOnly) {
            latest.withSkin(targetStyleId, brush.isDark) { cur ->
                cur.copy(textColorArgb = original?.textColorArgb)
            }
        } else {
            latest.applySkinToKeys(listOf(targetStyleId), brush.isDark, original)
        }
        KeyCustomStyleStore.save(context, next)
        brush.copy(paintedOriginals = brush.paintedOriginals - targetStyleId)
    }
}

/** 将音效格式刷应用或取消到 [targetStyleId]（点击二次取消，划选批量刷上/取消）。 */
private fun applyOrToggleSoundBrush(
    context: Context,
    targetStyleId: String,
    brush: KeySoundBrush,
    forcePaint: Boolean? = null,
): KeySoundBrush {
    val normTarget = com.kingzcheung.xime.settings.CustomKeySoundManager.normalizeSoundKeyId(targetStyleId)
    if (normTarget.isBlank() || normTarget == brush.sourceKeyId) return brush
    val alreadyPainted = normTarget in brush.paintedOriginals
    val shouldPaint = forcePaint ?: !alreadyPainted
    if (shouldPaint == alreadyPainted) return brush

    return if (shouldPaint) {
        val original = com.kingzcheung.xime.settings.CustomKeySoundManager.listKeySounds(context)[normTarget]
        val assigned = com.kingzcheung.xime.settings.CustomKeySoundManager.assignExistingAudioToKeys(
            context,
            listOf(normTarget),
            brush.entry,
        )
        if (assigned > 0) {
            brush.copy(paintedOriginals = brush.paintedOriginals + (normTarget to original))
        } else {
            brush
        }
    } else {
        val original = brush.paintedOriginals[normTarget]
        if (original != null) {
            com.kingzcheung.xime.settings.CustomKeySoundManager.assignExistingAudioToKeys(
                context,
                listOf(normTarget),
                original,
            )
        } else {
            com.kingzcheung.xime.settings.CustomKeySoundManager.clearKeySound(context, normTarget)
        }
        brush.copy(paintedOriginals = brush.paintedOriginals - normTarget)
    }
}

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
                    if (brush.textOnly) "皮肤格式刷已开启（仅文字/图标色）：来自${brush.sourceLabel}"
                    else "皮肤格式刷已开启：来自${brush.sourceLabel}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    if (brush.textOnly) "点按或滑动连刷文字/图标色，再点已刷按键可取消（已刷 ${brush.paintedCount} 键）"
                    else "点按或滑动连刷多个按键，再点已刷按键可取消（已刷 ${brush.paintedCount} 键）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                )
            }
            TextButton(onClick = onExit) { Text("退出") }
        }
    }
}

@Composable
private fun SoundFormatPainterBanner(
    brush: KeySoundBrush,
    onExit: () -> Unit,
) {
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
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    "音效格式刷已开启：来自${brush.sourceLabel}（${brush.entry.displayName}）",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "点按或滑动连刷多个按键，再点已刷按键可取消（已刷 ${brush.paintedCount} 键）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                )
            }
            TextButton(onClick = onExit) { Text("退出") }
        }
    }
}

@Composable
private fun CustomKeyLabelField(
    fieldKey: String,
    label: String,
    placeholder: String,
    resetText: String,
    currentValue: String?,
    maxLength: Int,
    searchAnchor: String,
    onSave: (String) -> Unit,
) {
    var draft by remember(fieldKey, currentValue) { mutableStateOf(currentValue.orEmpty()) }
    key(fieldKey) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .settingsSearchAnchor(searchAnchor, bleed = 6.dp, bleedVertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(maxLength) },
                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                placeholder = { Text(placeholder, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = { onSave(draft) }) { Text("保存") }
        }
    }
    if (!currentValue.isNullOrEmpty()) {
        TextButton(onClick = {
            draft = ""
            onSave("")
        }) { Text(resetText) }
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
    englishMode: Boolean = false,
    hideFunctionKeyHints: Boolean = false,
    bulkLetterKeyIds: Collection<String> = KeyCustomStyleConfig.ALL_LETTER_IDS,
    onToggleBrush: ((KeySkinBrush?) -> Unit)? = null,
) {
    val skin = customStyle.rawSkinFor(keyId, isDark)
    val currentBg = skin?.bgColorArgb
    val currentAlpha = skin?.bgAlpha ?: 1.0f
    val currentImageAlpha = skin?.imageAlpha ?: customStyle.skinImages.keyImageAlpha
    val currentText = skin?.textColorArgb
    val currentImage = skin?.imageFile
    val currentImageCrop = skin?.imageCrop
    val unifiedOverlayActive = customStyle.isUnifiedKeyOverlayActive(isDark)
    val unifiedOverlayAllowSingle = unifiedOverlayActive && customStyle.skinImages.unifiedKeyOverlayAllowSingleKey
    val unifiedOverlayPaused = customStyle.isUnifiedOverlayPausedForSingleKey(isDark)
    val unifiedOverlaySwitchPending = customStyle.isUnifiedKeyOverlayEnabled && !unifiedOverlayActive
    val fgLabel = foregroundColorLabelForKey(keyId)
    var skinColorTarget by rememberSaveable { mutableIntStateOf(0) } // 0: 按键背景 1: 文字/图标色 2: 单键贴图
    val effectiveColorTarget = if (unifiedOverlayPaused) 1 else skinColorTarget
    val scope = rememberCoroutineScope()
    var editingBmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var editingAnimatedUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var editingExistingFileName by remember { mutableStateOf<String?>(null) }
    var editingExistingIsAnimated by remember { mutableStateOf(false) }
    var editingInitialCrop by remember { mutableStateOf<com.kingzcheung.xime.settings.StudioImageCropTransform?>(null) }
    var savingImg by remember { mutableStateOf(false) }

    fun closeSingleKeyEditor() {
        editingBmp?.recycle()
        editingBmp = null
        editingAnimatedUri = null
        editingExistingFileName = null
        editingExistingIsAnimated = false
        editingInitialCrop = null
    }

    val singleKeyImagePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val isAnimated = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.kingzcheung.xime.settings.StudioSkinImageManager.detectAnimatedUri(context, uri) != null
            }
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.kingzcheung.xime.settings.StudioSkinImageManager.decodePreviewBitmap(context, uri)
            }
            res.onSuccess { bmp ->
                editingBmp?.recycle()
                editingBmp = bmp
                editingAnimatedUri = if (isAnimated) uri else null
                editingExistingFileName = null
                editingExistingIsAnimated = false
                editingInitialCrop = null
            }.onFailure { err ->
                android.widget.Toast.makeText(context, err.message ?: "读取图片失败", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    fun launchAdjustSingleKey(
        fileName: String,
        initial: com.kingzcheung.xime.settings.StudioImageCropTransform?,
    ) {
        scope.launch {
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val file = com.kingzcheung.xime.settings.StudioSkinImageManager.resolveFile(context, fileName)
                    ?: return@withContext Result.failure<Pair<android.graphics.Bitmap, Boolean>>(IllegalStateException("贴图文件不存在"))
                val isAnim = com.kingzcheung.xime.settings.StudioSkinImageManager.detectAnimatedFile(file) != null
                com.kingzcheung.xime.settings.StudioSkinImageManager.decodePreviewBitmap(file).map { it to isAnim }
            }
            res.onSuccess { (bmp, isAnim) ->
                editingBmp?.recycle()
                editingBmp = bmp
                editingAnimatedUri = null
                editingExistingFileName = fileName
                editingExistingIsAnimated = isAnim
                editingInitialCrop = initial
            }.onFailure { err ->
                android.widget.Toast.makeText(context, err.message ?: "读取贴图失败", android.widget.Toast.LENGTH_LONG).show()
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
        val skinInputSettings = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
        val keyBodyMetrics = rememberStudioKeyBodyMetrics(
            context = context,
            inputSettings = skinInputSettings,
            numberKeyboardT9 = customStyle.geometryScope == com.kingzcheung.xime.settings.KeyCustomStyleConfig.SCOPE_NUMBER,
        )
        val singleKeyAspectOverride = remember(keyId, keyBodyMetrics, customStyle, skinInputSettings) {
            val bottomRow = resolveStudioBottomRowWeights(
                bodyMetrics = keyBodyMetrics,
                bottomWeights = QwertyBottomRowWeights.Standard,
                customStyle = customStyle,
                inputSettings = skinInputSettings,
            )
            resolveStudioSingleKeyAspectRatio(
                keyId = keyId,
                bodyMetrics = keyBodyMetrics,
                bottomRow = bottomRow,
                customStyle = customStyle,
                numberKeyboardSpacePosition = skinInputSettings.numberKeyboardSpacePosition,
                numberRowKeyCount = skinInputSettings.numberRowKeys().size,
            )
        }
        val isAnim = editingAnimatedUri != null || editingExistingIsAnimated
        val animFile = remember(editingExistingFileName, editingExistingIsAnimated) {
            if (editingExistingIsAnimated) {
                editingExistingFileName?.let { com.kingzcheung.xime.settings.StudioSkinImageManager.resolveFile(context, it) }
            } else null
        }
        StudioSkinEditorDialog(
            target = cropTarget,
            sourceBitmap = activeBmp,
            isDarkPreview = isDark,
            saving = savingImg,
            isAnimated = isAnim,
            isReAdjust = editingExistingFileName != null,
            initialCrop = editingInitialCrop,
            animatedPreviewUri = editingAnimatedUri,
            animatedPreviewFile = animFile,
            aspectRatioOverride = singleKeyAspectOverride,
            onDismiss = { closeSingleKeyEditor() },
            onConfirm = { scale, panX, panY, _ ->
                val crop = com.kingzcheung.xime.settings.StudioImageCropTransform(scale, panX, panY).normalized()
                val reAdjustFile = editingExistingFileName
                val animUri = editingAnimatedUri
                if (reAdjustFile != null) {
                    KeyCustomStyleStore.save(
                        context,
                        customStyle.withSkin(keyId, isDark) { it.copy(imageCrop = crop) },
                    )
                    android.widget.Toast.makeText(context, "已更新「$label」取景位置", android.widget.Toast.LENGTH_SHORT).show()
                    closeSingleKeyEditor()
                    return@StudioSkinEditorDialog
                }
                savingImg = true
                scope.launch {
                    val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val isWideKey = keyId == "space" || keyId == "enter"
                        val bucket = if (isWideKey) {
                            com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY_WIDE
                        } else {
                            com.kingzcheung.xime.settings.StudioSkinImageBucket.KEY
                        }
                        if (animUri != null) {
                            com.kingzcheung.xime.settings.StudioSkinImageManager.importAnimatedImage(
                                context = context,
                                uri = animUri,
                                prefix = "key_${keyId}",
                                maxBytes = com.kingzcheung.xime.settings.StudioSkinImageManager.MAX_KEY_ANIMATED_BYTES,
                                bucket = bucket,
                            )
                        } else {
                            com.kingzcheung.xime.settings.StudioSkinImageManager.saveUncroppedStaticImage(
                                context = context,
                                source = activeBmp,
                                maxSide = if (isWideKey) 960 else 720,
                                prefix = "key_${keyId}",
                                preserveTransparency = true,
                                bucket = bucket,
                            )
                        }
                    }
                    savingImg = false
                    saved.onSuccess { fileName ->
                        val next = customStyle.withSkin(keyId, isDark) {
                            it.copy(imageFile = fileName, imageCrop = crop)
                        }
                        KeyCustomStyleStore.save(context, next)
                        if (currentImage != null && currentImage != fileName) {
                            com.kingzcheung.xime.settings.StudioSkinPackageManager.deleteSkinImageIfUnused(context, next, currentImage)
                        }
                        val msg = if (animUri != null) "已设置「$label」动态贴图" else "已设置「$label」独立贴图"
                        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                        closeSingleKeyEditor()
                    }.onFailure { err ->
                        android.widget.Toast.makeText(context, err.message ?: "保存贴图失败", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            },
        )
    }

    val setKeysDark = LocalStudioKeysDarkSetter.current
    if (!customStyle.shareLightDarkSkin && setKeysDark != null) {
        ScrollableRowWithHint {
            SettingsChoiceChip(
                selected = !isDark,
                onClick = { setKeysDark(false) },
                label = { Text("浅色皮肤") },
            )
            SettingsChoiceChip(
                selected = isDark,
                onClick = { setKeysDark(true) },
                label = { Text("深色皮肤") },
            )
        }
    }
    Text(
        if (customStyle.shareLightDarkSkin) {
            "当前编辑：「$label」独立皮肤（已开启全局「深浅色共用一套自定义皮肤」，此处修改对浅色与深色同时生效）"
        } else {
            "当前编辑：${if (isDark) "深色模式" else "浅色模式"}下的「$label」独立皮肤（未设置时跟随全局调色，设置后仅覆盖当前按键，浅深色分开保存）"
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.settingsSearchAnchor("单键皮肤", bleed = 6.dp, bleedVertical = 4.dp),
    )

    if (keyId == "space") {
        val currentSpaceLabel = if (englishMode) customStyle.customEnglishSpaceLabel else customStyle.customSpaceLabel
        var spaceLabelDraft by remember(englishMode, currentSpaceLabel) {
            mutableStateOf(currentSpaceLabel.orEmpty())
        }
        StudioSwitchRow(
            title = "显示空格小符号 (␣)",
            subtitle = "关闭后隐藏空格键上的横槽小符号；颜色与不透明度请在下方「图标/文字色」中调节",
            checked = customStyle.showSpaceIcon,
        ) { show ->
            KeyCustomStyleStore.save(context, customStyle.withSpaceStyle(showIcon = show))
        }
        key("space-label-$englishMode") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = spaceLabelDraft,
                    onValueChange = { spaceLabelDraft = it.take(48) },
                    label = {
                        Text(
                            if (englishMode) "自定义英文空格文字" else "自定义中文空格文字",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    placeholder = {
                        Text(
                            if (englishMode) "留空显示英文，输空格留空"
                            else "留空跟方案名，输空格留空",
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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
        }
        if (!currentSpaceLabel.isNullOrEmpty()) {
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
        if (hideFunctionKeyHints && currentSpaceLabel.isNullOrEmpty()) {
            Text(
                if (englishMode) "提示：当前已开启「功能键仅显示图标」，空格默认文字会被隐藏（仅切语言时短暂闪显）；可填写上方自定义文字或关闭该开关。"
                else "提示：当前已开启「功能键仅显示图标」，空格默认方案名会被隐藏（仅切语言时短暂闪显）；可填写上方自定义文字或关闭该开关。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    } else if (keyId == "delete") {
        var deleteLabelDraft by remember(customStyle.customDeleteLabel) {
            mutableStateOf(customStyle.customDeleteLabel.orEmpty())
        }
        StudioSwitchRow(
            title = "显示删除图标 (⌫)",
            subtitle = "关闭后隐藏删除键上的退格图标；颜色与不透明度请在下方「图标/文字色」中调节",
            checked = customStyle.showDeleteIcon,
        ) { show ->
            KeyCustomStyleStore.save(context, customStyle.withDeleteStyle(showIcon = show))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = deleteLabelDraft,
                onValueChange = { deleteLabelDraft = it.take(24) },
                label = {
                    Text(
                        "自定义删除键文字",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                placeholder = {
                    Text(
                        "留空显示「清空」，输空格留空",
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = {
                KeyCustomStyleStore.save(context, customStyle.withDeleteStyle(label = deleteLabelDraft))
            }) { Text("保存") }
        }
        if (!customStyle.customDeleteLabel.isNullOrEmpty()) {
            TextButton(onClick = {
                deleteLabelDraft = ""
                KeyCustomStyleStore.save(context, customStyle.withDeleteStyle(label = ""))
            }) { Text("恢复默认「清空」") }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    } else if (keyId == "symbol") {
        CustomKeyLabelField(
            fieldKey = "symbol-label",
            label = "自定义符号键文字",
            placeholder = "留空显示「!@#」，输空格留空",
            resetText = "恢复默认「!@#」",
            currentValue = customStyle.customSymbolLabel,
            maxLength = 12,
            searchAnchor = "自定义符号键文字",
            onSave = { value -> KeyCustomStyleStore.save(context, customStyle.withSymbolLabel(value)) },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    } else if (keyId == "number") {
        CustomKeyLabelField(
            fieldKey = "number-label",
            label = "自定义数字键文字",
            placeholder = "留空显示「123」，输空格留空",
            resetText = "恢复默认「123」",
            currentValue = customStyle.customNumberLabel,
            maxLength = 12,
            searchAnchor = "自定义数字键文字",
            onSave = { value -> KeyCustomStyleStore.save(context, customStyle.withNumberLabel(value)) },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }

    if (unifiedOverlayPaused) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "已开启「整图覆盖按键皮肤」",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    "单键背景色与单键贴图已暂时隐藏并暂停生效（原有设置会保留，关闭后即恢复）；可点击下方「允许单键叠加」在整图上单独定制个别按键。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            KeyCustomStyleStore.save(
                                context,
                                customStyle.withSkinImages { it.copy(unifiedKeyOverlayAllowSingleKey = true) },
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("允许单键叠加", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            KeyCustomStyleStore.save(
                                context,
                                customStyle.withSkinImages { it.copy(unifiedKeyOverlayEnabled = false) },
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("关闭整图覆盖", fontSize = 12.sp)
                    }
                }
            }
        }
    } else if (unifiedOverlayAllowSingle) {
        val hideUnified = skin?.hideUnifiedOverlay == true
        StudioSwitchRow(
            title = "此键隐藏全局整图",
            subtitle = "开启后仅显示此键自身背景色/单键贴图或透出底层背景；关闭时单键样式叠画在全局整图之上",
            checked = hideUnified,
        ) { hide ->
            KeyCustomStyleStore.save(context, customStyle.withSkin(keyId, isDark) { it.copy(hideUnifiedOverlay = hide) })
        }
    } else if (unifiedOverlaySwitchPending) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Text(
                "已开启「整图覆盖按键皮肤」，但当前${if (isDark) "深色" else "浅色"}模式尚未配置覆盖图，单键皮肤目前仍正常生效。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
    }

    val isMergedPair = keyId != "at" && keyId.length == 2 && keyId.all { it in 'a'..'z' || it == ';' }
    val leftLetterId = if (isMergedPair) keyId[0].toString() else null
    val rightLetterId = if (isMergedPair) keyId[1].toString() else null
    val leftLetterText = leftLetterId?.let { customStyle.rawSkinFor(it, isDark)?.textColorArgb }
    val rightLetterText = rightLetterId?.let { customStyle.rawSkinFor(it, isDark)?.textColorArgb }
    val hasAnyTextOverride = currentText != null || leftLetterText != null || rightLetterText != null

    if (!unifiedOverlayPaused) {
        ScrollableRowWithHint {
            SettingsChoiceChip(
                selected = effectiveColorTarget == 0,
                onClick = { skinColorTarget = 0 },
                label = { Text("按键背景色" + if (currentBg != null || skin?.bgAlpha != null) " *" else "") },
            )
            SettingsChoiceChip(
                selected = effectiveColorTarget == 1,
                onClick = { skinColorTarget = 1 },
                label = { Text(fgLabel + if (hasAnyTextOverride) " *" else "") },
            )
            SettingsChoiceChip(
                selected = effectiveColorTarget == 2,
                onClick = { skinColorTarget = 2 },
                label = { Text("单键贴图" + if (currentImage != null) " *" else "") },
            )
        }
    }

    if (effectiveColorTarget == 2) {
        val singleKeyAnimated = com.kingzcheung.xime.settings.rememberIsAnimatedSkinFile(currentImage)
        SkinImageSlotRow(
            title = "「$label」独立图片贴图",
            subtitle = when {
                currentImage == null -> "未设置（点击选图）"
                singleKeyAnimated -> "已设置动态贴图（可随时调位置）"
                else -> "已设置单键贴图（可随时调位置）"
            },
            fileName = currentImage,
            onAdjustCrop = if (currentImage != null) {
                { launchAdjustSingleKey(currentImage, currentImageCrop) }
            } else null,
            onImport = {
                singleKeyImagePicker.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                    )
                )
            },
            onClear = {
                val oldFile = currentImage
                val next = customStyle.withSkin(keyId, isDark) { it.copy(imageFile = null, imageCrop = null) }
                KeyCustomStyleStore.save(context, next)
                com.kingzcheung.xime.settings.StudioSkinPackageManager.deleteSkinImageIfUnused(context, next, oldFile)
            },
        )
        StudioSliderRow(
            title = "单键贴图不透明度",
            valueLabel = "${(currentImageAlpha * 100f).roundToInt()}%",
            value = currentImageAlpha.coerceIn(0.1f, 1f),
            valueRange = 0.1f..1f,
            steps = 17,
            onReset = if (kotlin.math.abs(currentImageAlpha - 1f) > 0.01f) ({
                KeyCustomStyleStore.save(context, customStyle.withSkin(keyId, isDark) { it.copy(imageAlpha = null) })
            }) else null,
        ) { v ->
            KeyCustomStyleStore.save(context, customStyle.withSkin(keyId, isDark) { it.copy(imageAlpha = v) })
        }
    } else if (effectiveColorTarget == 0) {
        val activeThemeId = SettingsPreferences.getKeyboardTheme(context)
        val activeScheme = remember(activeThemeId) { KeyboardThemes.getThemeById(activeThemeId) }
        val combinedBgArgb = currentBg?.let { rgb ->
            val a = (currentAlpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
            (a shl 24) or (rgb and 0x00FFFFFF)
        }
        val inheritedBg = customStyle.inheritedBgArgb(keyId, isDark)
        val defaultBgArgb = inheritedBg ?: themeFallbackArgbForKey(activeScheme, keyId, isDark, isText = false)
        val bgFallbackLabel = if (inheritedBg != null) {
            "当前继承外观配色（${formatArgbHex(inheritedBg, true)}）"
        } else {
            "当前跟随主题默认"
        }
        key(keyId, isDark) {
            StudioHsvaColorPicker(
                title = "「$label」背景色与不透明度",
                currentArgb = combinedBgArgb,
                fallbackArgb = defaultBgArgb,
                includeAlpha = true,
                fallbackLabel = bgFallbackLabel,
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
        val activeThemeId = SettingsPreferences.getKeyboardTheme(context)
        val activeScheme = remember(activeThemeId) { KeyboardThemes.getThemeById(activeThemeId) }
        val inheritedText = customStyle.inheritedTextArgb(keyId, isDark)
        val defaultTextArgb = inheritedText ?: themeFallbackArgbForKey(activeScheme, keyId, isDark, isText = true)
        val textFallbackLabel = if (inheritedText != null) {
            "当前继承外观配色（${formatArgbHex(inheritedText, true)}）"
        } else {
            "当前跟随主题默认"
        }
        if (com.kingzcheung.xime.ui.keyboard.AppFonts.keyFontIsColor && !customStyle.activeTypography().overrideColorFont) {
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
                        "当前按键字体为彩色字体，默认保留字体原色；如需用单键自定义颜色强行染色，请开启「彩色字体颜色覆盖」。",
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
        if (isMergedPair && leftLetterId != null && rightLetterId != null) {
            var mergedTextPart by rememberSaveable(keyId) {
                mutableIntStateOf(if (currentText == null && (leftLetterText != null || rightLetterText != null)) 1 else 0)
            }
            val leftChar = keyId[0].uppercaseChar()
            val rightChar = keyId[1].uppercaseChar()
            Text(
                "合并键支持字母双色与透明度：分别设置「$leftChar」与「$rightChar」的颜色即可左右异色（设置左右单色时自动清除整键单色覆盖）",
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
                1 -> "左字母「$leftChar」文字色与不透明度"
                2 -> "右字母「$rightChar」文字色与不透明度"
                else -> "「$label」整键$fgLabel（支持透明度，恢复默认即启用左右双色/高对比）"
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
                    includeAlpha = true,
                    fallbackLabel = textFallbackLabel,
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
                    title = "「$label」$fgLabel（支持透明度，恢复默认即自动高对比）",
                    currentArgb = currentText,
                    fallbackArgb = defaultTextArgb,
                    includeAlpha = true,
                    fallbackLabel = textFallbackLabel,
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

    // 格式刷与恢复此键统一放在色码调节下方
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    val brushEnabled = if (unifiedOverlayPaused) currentText != null else (skin != null && !skin.isEmpty)

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (onToggleBrush != null) {
            val isBrushingThis = activeBrush != null && activeBrush.sourceKeyId == keyId && activeBrush.isDark == isDark
            if (isBrushingThis) {
                Button(onClick = { onToggleBrush(null) }) {
                    Text("退出格式刷（已刷 ${activeBrush!!.paintedCount} 键）")
                }
            } else {
                Button(
                    enabled = brushEnabled,
                    onClick = {
                        if (unifiedOverlayPaused && currentText != null) {
                            onToggleBrush(
                                KeySkinBrush(
                                    sourceKeyId = keyId,
                                    sourceLabel = label,
                                    skin = com.kingzcheung.xime.settings.KeySkinOverride(textColorArgb = currentText),
                                    isDark = isDark,
                                    textOnly = true,
                                ),
                            )
                        } else if (!unifiedOverlayPaused && skin != null && !skin.isEmpty) {
                            onToggleBrush(KeySkinBrush(keyId, label, skin, isDark, textOnly = false))
                        }
                    },
                ) {
                    Text(if (unifiedOverlayPaused) "格式刷（点选/滑选复制文字色）" else "格式刷（点选/滑选复制）")
                }
            }
        }
        val canResetKeySkin = brushEnabled || (isMergedPair && (leftLetterText != null || rightLetterText != null))
        if (canResetKeySkin) {
            TextButton(onClick = {
                if (unifiedOverlayPaused) {
                    var next = customStyle.withSkin(keyId, isDark) { it.copy(textColorArgb = null) }
                    if (leftLetterId != null) next = next.withSkin(leftLetterId, isDark) { it.copy(textColorArgb = null) }
                    if (rightLetterId != null) next = next.withSkin(rightLetterId, isDark) { it.copy(textColorArgb = null) }
                    KeyCustomStyleStore.save(context, next)
                } else {
                    var next = customStyle.applySkinToKeys(listOf(keyId), isDark, null)
                    if (leftLetterId != null) next = next.withSkin(leftLetterId, isDark) { it.copy(textColorArgb = null) }
                    if (rightLetterId != null) next = next.withSkin(rightLetterId, isDark) { it.copy(textColorArgb = null) }
                    KeyCustomStyleStore.save(context, next)
                }
            }) { Text(if (unifiedOverlayPaused) "恢复此键$fgLabel" else "恢复此键皮肤") }
        }
    }

    val allCurrentSkins = customStyle.skinsFor(isDark)
    var confirmClearAllSkins by remember { mutableStateOf(false) }
    if (confirmClearAllSkins) {
        AlertDialog(
            onDismissRequest = { confirmClearAllSkins = false },
            title = {
                Text(
                    if (customStyle.shareLightDarkSkin) "清空全部共用单键皮肤？"
                    else "清空当前${if (isDark) "深色" else "浅色"}全部单键皮肤？",
                )
            },
            text = { Text("将清除全部单键自定义颜色、透明度与单键贴图，恢复为全局主题样式。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearAllSkins = false
                    KeyCustomStyleStore.save(context, customStyle.clearAllSkins(isDark))
                }) { Text("清空全部") }
            },
            dismissButton = { TextButton(onClick = { confirmClearAllSkins = false }) { Text("取消") } },
        )
    }
    if (allCurrentSkins.isNotEmpty() && !unifiedOverlayPaused) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = { confirmClearAllSkins = true }) {
                Text(
                    if (customStyle.shareLightDarkSkin) "清空全部单键皮肤（${allCurrentSkins.size} 键）"
                    else "清空全部${if (isDark) "深色" else "浅色"}单键皮肤（${allCurrentSkins.size} 键）",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

private fun ensureCustomSoundStyleEnabled(context: Context): Boolean {
    val prefs = SettingsPreferences.getPrefsPublic(context)
    val key = com.kingzcheung.xime.service.FeedbackManager.KEY_SOUND_STYLE
    val current = com.kingzcheung.xime.service.FeedbackManager.resolveKeySoundStyle(prefs.getString(key, null), hardware = false)
    if (current == com.kingzcheung.xime.settings.CustomKeySoundManager.STYLE_CUSTOM) return false
    prefs.edit().putString(key, com.kingzcheung.xime.settings.CustomKeySoundManager.STYLE_CUSTOM).apply()
    return true
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PerKeySoundPanel(
    context: Context,
    keyId: String,
    label: String,
    activeBrush: KeySoundBrush? = null,
    onToggleBrush: ((KeySoundBrush?) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val normKeyId = remember(keyId) { com.kingzcheung.xime.settings.CustomKeySoundManager.normalizeSoundKeyId(keyId) }
    var soundRev by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, k ->
            if (k == com.kingzcheung.xime.settings.CustomKeySoundManager.KEY_CUSTOM_SOUND_REVISION ||
                k == com.kingzcheung.xime.service.FeedbackManager.KEY_SOUND_STYLE
            ) {
                soundRev++
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val activePack = remember(soundRev) { com.kingzcheung.xime.settings.CustomKeySoundManager.activePack(context) }
    val allKeySounds = activePack?.keySounds.orEmpty()
    val legacySlotEntry = remember(soundRev, normKeyId) {
        com.kingzcheung.xime.settings.CustomKeySoundSlot.fromKey(normKeyId)
            ?.takeIf { it != com.kingzcheung.xime.settings.CustomKeySoundSlot.STANDARD }
            ?.let { slot -> activePack?.slots?.get(slot) }
            ?.let { info ->
                com.kingzcheung.xime.settings.CustomKeySoundEntry(
                    fileName = info.fileName,
                    displayName = info.displayName,
                    sizeBytes = info.sizeBytes,
                    durationMs = info.durationMs,
                )
            }
    }
    val currentEntry = allKeySounds[normKeyId] ?: legacySlotEntry
    val isCustomStyleActive = remember(soundRev) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        com.kingzcheung.xime.service.FeedbackManager.resolveKeySoundStyle(
            prefs.getString(com.kingzcheung.xime.service.FeedbackManager.KEY_SOUND_STYLE, null),
            hardware = false,
        ) == com.kingzcheung.xime.settings.CustomKeySoundManager.STYLE_CUSTOM
    }
    val uniquePackAudios = remember(soundRev) {
        com.kingzcheung.xime.settings.CustomKeySoundManager.listUniqueAudioEntriesInActivePack(context)
    }
    var busy by remember { mutableStateOf(false) }

    val audioPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch(Dispatchers.IO) {
            val res = runCatching {
                com.kingzcheung.xime.settings.CustomKeySoundManager.importKeySoundFromUri(context, normKeyId, uri)
            }
            withContext(Dispatchers.Main) {
                busy = false
                res.onSuccess { entry ->
                    val switched = ensureCustomSoundStyleEnabled(context)
                    soundRev++
                    val suffix = if (switched) "（已自动切换至自定义音效）" else ""
                    android.widget.Toast.makeText(context, "已为「$label」设置单键音效：${entry.displayName}$suffix", android.widget.Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    android.widget.Toast.makeText(context, err.message ?: "导入单键音效失败", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Text(
        text = buildString {
            append("当前编辑「$label」独立按键音")
            if (activePack != null) append("（所属方案：${activePack.name}）")
            append("。单键音效仅在全局音色为「自定义音效」时生效，切回内置音色时自动暂停；未设置的按键沿用默认通用按键音。")
            if (normKeyId == "enter") append("剪贴板点击上屏也会同步使用此处设置的回车音效。")
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.settingsSearchAnchor("单键音效", bleed = 6.dp, bleedVertical = 4.dp),
    )
    if (!isCustomStyleActive) {
        Text(
            text = "当前全局音色为内置音色，单键音效暂未启用；导入或选择音频时将自动切至「自定义音效」。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (currentEntry != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = currentEntry?.displayName ?: "未单独设置（跟随全局按键音色）",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (currentEntry != null) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (currentEntry != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (currentEntry != null) {
                    val kb = ((currentEntry.sizeBytes + 1023L) / 1024L).coerceAtLeast(1L)
                    val dur = currentEntry.durationMs?.let { " / ${it}ms" }.orEmpty()
                    Text(
                        text = "${kb}KB$dur",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "支持 WAV / OGG / MP3 / M4A，单文件 ≤ 1 MB，时长 ≤ 3 秒",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (currentEntry != null) {
                    TextButton(
                        enabled = !busy,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        onClick = {
                            previewCustomSoundFile(
                                context,
                                com.kingzcheung.xime.settings.CustomKeySoundManager.resolveAudioFile(context, currentEntry.fileName),
                            )
                        },
                    ) { Text("试听", fontSize = 12.sp) }
                }
                OutlinedButton(
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    onClick = {
                        audioPicker.launch(com.kingzcheung.xime.settings.CustomKeySoundManager.SUPPORTED_MIME_TYPES)
                    },
                ) { Text(if (currentEntry != null) "更换音频" else "导入音频", fontSize = 12.sp) }
            }
        }
    }

    if (uniquePackAudios.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "快速复用当前方案已有音频（零额外内存）",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                uniquePackAudios.forEach { audio ->
                    val isSelected = currentEntry?.fileName == audio.fileName
                    SettingsChoiceChip(
                        selected = isSelected,
                        onClick = {
                            com.kingzcheung.xime.settings.CustomKeySoundManager.assignExistingAudioToKeys(
                                context,
                                listOf(normKeyId),
                                audio,
                            )
                            ensureCustomSoundStyleEnabled(context)
                            soundRev++
                            previewCustomSoundFile(
                                context,
                                com.kingzcheung.xime.settings.CustomKeySoundManager.resolveAudioFile(context, audio.fileName),
                            )
                        },
                        label = {
                            Text(
                                audio.displayName.substringBeforeLast('.').take(16),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (onToggleBrush != null) {
            val isBrushingThis = activeBrush != null && activeBrush.sourceKeyId == normKeyId
            if (isBrushingThis) {
                Button(onClick = { onToggleBrush(null) }) {
                    Text("退出音效格式刷（已刷 ${activeBrush!!.paintedCount} 键）")
                }
            } else {
                Button(
                    enabled = currentEntry != null,
                    onClick = {
                        if (currentEntry != null) {
                            ensureCustomSoundStyleEnabled(context)
                            onToggleBrush(KeySoundBrush(normKeyId, label, currentEntry))
                        }
                    },
                ) { Text("格式刷（点选/滑选复制音效）") }
            }
        }
        if (currentEntry != null) {
            TextButton(
                enabled = !busy,
                onClick = {
                    com.kingzcheung.xime.settings.CustomKeySoundManager.clearKeySound(context, normKeyId)
                    soundRev++
                },
            ) { Text("清除此键音效") }
        }
    }

    var confirmClearAllSounds by remember { mutableStateOf(false) }
    if (confirmClearAllSounds) {
        AlertDialog(
            onDismissRequest = { confirmClearAllSounds = false },
            title = { Text("清空当前方案全部单键音效？") },
            text = { Text("将清除所有单键独立音效设置，保留方案本身与默认通用按键音。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearAllSounds = false
                    com.kingzcheung.xime.settings.CustomKeySoundManager.clearAllKeySounds(context)
                    onToggleBrush?.invoke(null)
                    soundRev++
                }) { Text("清空全部") }
            },
            dismissButton = { TextButton(onClick = { confirmClearAllSounds = false }) { Text("取消") } },
        )
    }
    if (allKeySounds.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = { confirmClearAllSounds = true }) {
                Text("清空全部单键音效（${allKeySounds.size} 键）", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun PerKeyCornerVisibilitySection(
    context: Context,
    keyId: String,
    customStyle: KeyCustomStyleConfig,
    globalUp: Boolean,
    globalDown: Boolean,
) {
    val upOverride = customStyle.rawUpCornerVisibility(keyId)
    val downOverride = customStyle.rawDownCornerVisibility(keyId)
    val options = listOf(null to "跟随全局", true to "显示", false to "隐藏")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "上方角标显示（当前全局：${if (globalUp) "显示" else "隐藏"}）",
            style = MaterialTheme.typography.labelLarge,
        )
        ScrollableRowWithHint {
            options.forEach { (value, label) ->
                SettingsChoiceChip(
                    selected = upOverride == value,
                    onClick = {
                        KeyCustomStyleStore.save(context, customStyle.withCornerVisibility(keyId, up = value))
                    },
                    label = { Text(label, maxLines = 1) },
                )
            }
        }
        Text(
            "下方角标显示（当前全局：${if (globalDown) "显示" else "隐藏"}）",
            style = MaterialTheme.typography.labelLarge,
        )
        ScrollableRowWithHint {
            options.forEach { (value, label) ->
                SettingsChoiceChip(
                    selected = downOverride == value,
                    onClick = {
                        KeyCustomStyleStore.save(context, customStyle.withCornerVisibility(keyId, down = value))
                    },
                    label = { Text(label, maxLines = 1) },
                )
            }
        }
    }
}

@Composable
private fun BottomPunctuationKeyEditorPanel(
    context: Context,
    isComma: Boolean,
    defaultScope: QwertySwipeSymbols.BottomPunctuationScope,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    persistMutex: Mutex,
    onActiveScopeUpdated: (Map<String, String>) -> Unit,
    onStatusMessage: (String) -> Unit,
    hideControl: (@Composable () -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val id = if (isComma) QwertySwipeSymbols.COMMA_KEY else QwertySwipeSymbols.PERIOD_KEY
    val pluginToolbarOptions = rememberPluginToolbarOptions(context)
    var punctScope by remember(defaultScope) { mutableStateOf(defaultScope) }
    var overrides by remember(id, punctScope) {
        mutableStateOf(QwertySwipeSymbols.loadBottomPunctuation(context, punctScope))
    }
    var draftOverrides by remember(id, punctScope, overrides) {
        mutableStateOf(overrides)
    }
    var draftResetTick by remember(id, punctScope, overrides) { mutableIntStateOf(0) }
    var showAppPicker by remember { mutableStateOf(false) }

    LaunchedEffect(id, punctScope) {
        overrides = withContext(Dispatchers.IO) {
            QwertySwipeSymbols.loadBottomPunctuation(context, punctScope)
        }
    }

    val commaEnabled = inputSettings.qwertyCommaKey
    val periodEnabled = inputSettings.qwertyPeriodKey
    val isEnglishScope = punctScope == QwertySwipeSymbols.BottomPunctuationScope.EN
    val isJapaneseScope = punctScope == QwertySwipeSymbols.BottomPunctuationScope.JA
    val (dC, dP) = spacePunctuationKeys(
        comma = commaEnabled,
        period = periodEnabled,
        fullWidth = !isEnglishScope,
        english = isEnglishScope,
        japanese = isJapaneseScope,
    )
    val defKey = if (isComma) dC else dP
    val defTap = defKey?.primary.orEmpty()
    val defUp = defKey?.alternate.orEmpty()
    val defDown = ""
    val tapText = draftOverrides["${QwertySwipeSymbols.BOTTOM_PUNCT_TAP}.$id"].orEmpty()
    val upText = draftOverrides["${QwertySwipeSymbols.BOTTOM_PUNCT_UP}.$id"] ?: defUp
    val downText = draftOverrides["${QwertySwipeSymbols.BOTTOM_PUNCT_DOWN}.$id"] ?: defDown
    val rawAction = com.kingzcheung.xime.settings.NumberRowBindings.parseAction(
        draftOverrides["${QwertySwipeSymbols.BOTTOM_PUNCT_TAP_ACTION}.$id"],
    )
    val currentTapAction = if (rawAction != com.kingzcheung.xime.settings.NumberRowAction.None) {
        rawAction
    } else {
        com.kingzcheung.xime.settings.NumberRowAction.Text(tapText)
    }
    val customLabelInput = draftOverrides["${QwertySwipeSymbols.BOTTOM_PUNCT_TAP_LABEL}.$id"].orEmpty()

    if (hideControl != null) {
        hideControl()
    } else {
        StudioSwitchRow(
            if (isComma) "隐藏「，」逗号键" else "隐藏「。」句号键",
            "隐藏后由空格键自动补宽；仍可在上方预览中点击恢复显示",
            if (isComma) !commaEnabled else !periodEnabled,
            searchAliases = if (isComma) listOf("空格两侧的标点", "空格左侧逗号键") else listOf("空格右侧句号键"),
        ) { hidden ->
            if (isComma) KeyboardInputPreferences.update(context) { copy(qwertyCommaKey = !hidden) }
            else KeyboardInputPreferences.update(context) { copy(qwertyPeriodKey = !hidden) }
        }
    }

    ScrollableRowWithHint {
        QwertySwipeSymbols.BottomPunctuationScope.entries.forEach { target ->
            SettingsChoiceChip(
                selected = punctScope == target,
                onClick = { punctScope = target },
                label = { Text("${target.label}标点") },
            )
        }
    }

    key("qwerty-punct-$id-${punctScope.prefTag}-$draftResetTick") {
        NumberRowActionSection(
            title = "${punctScope.label}点按功能",
            subtitle = "可输入字符，或绑定快捷功能、工具栏功能（含插件）与启动应用；点下方「保存此键」生效",
            allowNone = false,
            slotKey = "bottom-punct-$id-${punctScope.prefTag}-$draftResetTick",
            currentAction = currentTapAction,
            defaultText = defTap,
            pluginToolbarOptions = pluginToolbarOptions,
            onActionChange = { action ->
                val normalized = if (action is com.kingzcheung.xime.settings.NumberRowAction.Text && action.text == defTap) {
                    com.kingzcheung.xime.settings.NumberRowAction.Text("")
                } else {
                    action
                }
                draftOverrides = QwertySwipeSymbols.withBottomPunctuationTapAction(draftOverrides, id, normalized)
            },
            onPickApp = { showAppPicker = true },
            onClearText = {
                draftOverrides = QwertySwipeSymbols.withBottomPunctuationTapAction(
                    draftOverrides, id, com.kingzcheung.xime.settings.NumberRowAction.Text(""),
                )
            },
        )
        if (currentTapAction is com.kingzcheung.xime.settings.NumberRowAction.Text && tapText.isEmpty()) {
            Text(
                "留空将使用默认「$defTap」",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (currentTapAction is com.kingzcheung.xime.settings.NumberRowAction.KeyAction ||
            currentTapAction is com.kingzcheung.xime.settings.NumberRowAction.ToolbarAction
        ) {
            val autoLabel = com.kingzcheung.xime.settings.NumberRowBindings.compactKeycapLabel(currentTapAction, defTap, null)
            OutlinedTextField(
                value = customLabelInput,
                onValueChange = { raw ->
                    val trimmed = raw.take(16)
                    val labelKey = "${QwertySwipeSymbols.BOTTOM_PUNCT_TAP_LABEL}.$id"
                    draftOverrides = if (trimmed.isBlank()) draftOverrides - labelKey else draftOverrides + (labelKey to trimmed)
                },
                label = {
                    val hint = if (inputSettings.shortcutActionShowIcons) {
                        "自定义键面文字（留空显示图标，填字则显示文字）"
                    } else {
                        "自定义键面文字（选填，留空显示「$autoLabel」）"
                    }
                    Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            ShortcutActionShowIconsSwitchRow(context, inputSettings)
        }
        HorizontalDivider()
        PerKeyCornerVisibilitySection(
            context = context,
            keyId = id,
            customStyle = customStyle,
            globalUp = inputSettings.swipeUpHints,
            globalDown = inputSettings.swipeDownHints,
        )
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = upText,
                onValueChange = { value ->
                    val upKey = "${QwertySwipeSymbols.BOTTOM_PUNCT_UP}.$id"
                    draftOverrides = if (value == defUp) draftOverrides - upKey else draftOverrides + (upKey to value)
                },
                label = { Text("上方滑动") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = downText,
                onValueChange = { value ->
                    val downKey = "${QwertySwipeSymbols.BOTTOM_PUNCT_DOWN}.$id"
                    draftOverrides = if (value == defDown) draftOverrides - downKey else draftOverrides + (downKey to value)
                },
                label = { Text("下方滑动") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            val targetScope = punctScope
            val next = draftOverrides.toMutableMap()
            val tapKey = "${QwertySwipeSymbols.BOTTOM_PUNCT_TAP}.$id"
            val upKey = "${QwertySwipeSymbols.BOTTOM_PUNCT_UP}.$id"
            val downKey = "${QwertySwipeSymbols.BOTTOM_PUNCT_DOWN}.$id"
            if (next[tapKey].isNullOrEmpty() || next[tapKey] == defTap) next.remove(tapKey)
            if (next[upKey] == defUp) next.remove(upKey)
            if (next[downKey] == defDown) next.remove(downKey)
            val frozenNext = next.toMap()
            overrides = frozenNext
            draftOverrides = frozenNext
            if (targetScope == defaultScope) onActiveScopeUpdated(frozenNext)
            scope.launch {
                val res = runCatching {
                    persistMutex.withLock {
                        withContext(Dispatchers.IO) {
                            QwertySwipeSymbols.saveBottomPunctuation(context, targetScope, frozenNext)
                        }
                    }
                }
                onStatusMessage(
                    res.fold(
                        onSuccess = { "${targetScope.label}底排标点已保存" },
                        onFailure = { "保存失败（已保留未保存内容，请重试）：${it.message}" },
                    )
                )
            }
        }) { Text("保存此键") }
        TextButton(onClick = {
            val targetScope = punctScope
            val frozenNext = overrides - QwertySwipeSymbols.bottomPunctuationKeyIds(id)
            overrides = frozenNext
            draftOverrides = frozenNext
            draftResetTick++
            if (targetScope == defaultScope) onActiveScopeUpdated(frozenNext)
            scope.launch {
                val res = runCatching {
                    persistMutex.withLock {
                        withContext(Dispatchers.IO) {
                            QwertySwipeSymbols.saveBottomPunctuation(context, targetScope, frozenNext)
                        }
                    }
                }
                onStatusMessage(
                    res.fold(
                        onSuccess = { "已恢复${targetScope.label}默认" },
                        onFailure = { "保存失败（已保留未保存内容，请重试）：${it.message}" },
                    )
                )
            }
        }) { Text("恢复默认") }
    }

    if (showAppPicker) {
        LaunchableAppPickerDialog(
            context = context,
            onDismiss = { showAppPicker = false },
            onSelect = { app ->
                val action = com.kingzcheung.xime.settings.NumberRowAction.LaunchApp(app.packageName, app.label)
                draftOverrides = QwertySwipeSymbols.withBottomPunctuationTapAction(draftOverrides, id, action)
                showAppPicker = false
            },
        )
    }
}
