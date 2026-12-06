package com.kingzcheung.xime.ui.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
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
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.KeyCustomStyleStore
import com.kingzcheung.xime.settings.KeyEffectPreferences
import com.kingzcheung.xime.settings.KeySkinOverride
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

private enum class WorkshopTab(val key: String, val label: String) {
    SKIN("skin", "皮肤"),
    SIZE("size", "尺寸"),
    KEYS("keys", "按键"),
    CANDIDATE("candidate", "候选"),
}

private enum class WorkshopForm(val label: String) {
    QWERTY("26 键"),
    T9("9 键"),
    FOURTEEN("14 键"),
    CUSTOM("自定义布局"),
    NUMBER("数字键盘"),
    STROKE("笔画键盘"),
    HANDWRITING("手写与常用符号"),
}

private enum class WorkshopPreviewHighlight {
    PREEDIT,
    CANDIDATE,
    KEYS,
    BOTTOM_LIFT,
}

internal val LocalWorkshopNavigate = staticCompositionLocalOf<(String) -> Unit> { {} }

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
    SIDE_T9("九键左栏符号"),
    T9_GRID("九键数字键"),
}

/**
 * 「键盘工坊」所见即所得定制中心：
 * - 画布形态（左上角下拉：26/9/14/自定义/数字/笔画/手写）与编辑任务（底部 4 Tab：皮肤/尺寸/按键/候选）解耦；
 * - 仅保留静态可见、空间可指、即时可预览的视觉与键位映射项；时间、算法、声音与振动留在独立功能页并通过只读行一键跳转；
 * - 底部固定真机试打输入框，点击直接弹起真实 CJIME 键盘检验效果。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeyboardVisualStudioScreen(
    onBack: () -> Unit,
    onThemeChanged: () -> Unit = {},
    onNavigate: (String) -> Unit = {},
    initialTabKey: String? = null,
) {
    val context = LocalContext.current
    val inputSettings = rememberKeyboardInputPreferences()
    val customStyle = rememberKeyCustomStyleConfig()
    val hints = rememberSwipeHintsEnabled()
    val defaultTabIndex = remember(initialTabKey) {
        WorkshopTab.entries.indexOfFirst { it.key == initialTabKey }.takeIf { it >= 0 } ?: 0
    }
    var activeTab by rememberSaveable { mutableIntStateOf(defaultTabIndex) }
    var activeFormIdx by rememberSaveable { mutableIntStateOf(0) }
    var formMenuOpen by remember { mutableStateOf(false) }
    var previewExpanded by rememberSaveable { mutableStateOf(true) }
    var skinSubTab by rememberSaveable { mutableIntStateOf(0) }
    var sizeFocusBottomLift by rememberSaveable { mutableStateOf(false) }
    var candidateFocusPreedit by rememberSaveable { mutableStateOf(true) }
    var previewHighlight by remember { mutableStateOf(WorkshopPreviewHighlight.KEYS) }
    var trialText by rememberSaveable { mutableStateOf("") }
    var prefRev by remember { mutableIntStateOf(0) }
    val systemDark = isSystemInDarkTheme()
    val darkMode = remember(prefRev) { SettingsPreferences.getDarkMode(context) }
    val effectiveDark = when (darkMode) {
        0 -> false
        1 -> true
        else -> systemDark
    }
    val themeId = remember(prefRev) { SettingsPreferences.getKeyboardTheme(context) }
    val activeScheme = remember(themeId, prefRev) { KeyboardThemes.getThemeById(themeId) }

    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> prefRev++ }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val currentTab = WorkshopTab.entries.getOrElse(activeTab) { WorkshopTab.SKIN }
    val currentForm = WorkshopForm.entries.getOrElse(activeFormIdx) { WorkshopForm.QWERTY }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var confirmRestoreOpen by remember { mutableStateOf(false) }
    var glideCaptureOpen by remember { mutableStateOf(false) }
    var exportDialogOpen by remember { mutableStateOf(false) }
    var pendingExportOptions by remember { mutableStateOf(com.kingzcheung.xime.settings.SkinExportOptions()) }
    var importPreview by remember { mutableStateOf<com.kingzcheung.xime.settings.SkinImportPreview?>(null) }
    var skinIoBusy by remember { mutableStateOf(false) }
    val studioScope = rememberCoroutineScope()

    val exportZipLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        skinIoBusy = true
        studioScope.launch {
            val res = withContext(Dispatchers.IO) {
                com.kingzcheung.xime.settings.StudioSkinPackageManager.exportToUri(
                    context = context,
                    uri = uri,
                    style = customStyle,
                    options = pendingExportOptions,
                )
            }
            skinIoBusy = false
            res.onSuccess { stats ->
                val parts = buildList {
                    if (stats.imageCount > 0) add("${stats.imageCount} 张贴图")
                    if (stats.fontCount > 0) add("${stats.fontCount} 个字体")
                    if (stats.layoutCount > 0) add("${stats.layoutCount} 个自定义布局")
                }
                val detail = if (parts.isEmpty()) "" else "（含 ${parts.joinToString("，")}）"
                android.widget.Toast.makeText(
                    context,
                    "已导出配置包$detail",
                    android.widget.Toast.LENGTH_LONG,
                ).show()
            }.onFailure { err ->
                android.widget.Toast.makeText(context, err.message ?: "导出配置包失败", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    val importZipLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        skinIoBusy = true
        studioScope.launch {
            val res = withContext(Dispatchers.IO) {
                com.kingzcheung.xime.settings.StudioSkinPackageManager.inspectUri(context, uri)
            }
            skinIoBusy = false
            res.onSuccess { preview ->
                com.kingzcheung.xime.settings.StudioSkinPackageManager.discardPreview(importPreview)
                importPreview = preview
            }.onFailure { err ->
                android.widget.Toast.makeText(context, err.message ?: "解析配置包失败", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    fun launchImportSkinPicker() {
        importZipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
    }

    if (glideCaptureOpen) {
        StudioGlideCaptureDialog(onDismiss = { glideCaptureOpen = false })
    }

    if (exportDialogOpen) {
        val exportStats = remember(customStyle) {
            com.kingzcheung.xime.settings.StudioSkinPackageManager.computeExportStats(context, customStyle)
        }
        val savedCustomLayouts = remember(prefRev) {
            runCatching { com.kingzcheung.xime.settings.CustomKeyboardLayouts.load(context) }.getOrDefault(emptyList())
        }
        var skinName by remember { mutableStateOf("我的自定义配置") }
        var includeStyle by remember { mutableStateOf(true) }
        var includeAppearance by remember { mutableStateOf(true) }
        var includeGeometry by remember { mutableStateOf(true) }
        var includeFonts by remember { mutableStateOf(exportStats.fontCount > 0) }
        var includeCustomLayouts by remember { mutableStateOf(savedCustomLayouts.isNotEmpty()) }
        var selectedLayoutIds by remember(savedCustomLayouts) {
            mutableStateOf(savedCustomLayouts.map { it.id }.toSet())
        }
        val effectiveLayoutIds = if (includeCustomLayouts) selectedLayoutIds else emptySet()
        val hasAnySelection = includeStyle || includeAppearance || includeGeometry ||
            (includeFonts && exportStats.fontCount > 0) || effectiveLayoutIds.isNotEmpty()
        fun buildExportOptions() = com.kingzcheung.xime.settings.SkinExportOptions(
            skinName = skinName.trim().ifEmpty { "自定义配置包" },
            includeStyle = includeStyle,
            includeAppearance = includeAppearance,
            includeGeometry = includeGeometry,
            includeFonts = includeFonts && exportStats.fontCount > 0,
            customLayoutIds = effectiveLayoutIds,
            customGeometryOnly = !includeStyle && !includeAppearance && effectiveLayoutIds.isNotEmpty(),
        )
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { if (!skinIoBusy) exportDialogOpen = false },
            title = { Text("导出皮肤与布局配置包 (.zip)") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = skinName,
                        onValueChange = { skinName = it.take(36) },
                        label = { Text("配置包名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    StudioSwitchRow(
                        "包含配色、贴图与编码区样式",
                        "当前引用 ${exportStats.imageCount} 张贴图（${exportStats.formattedImageSize()}）；关闭可仅导出布局",
                        includeStyle,
                    ) { includeStyle = it }
                    StudioSwitchRow("附带基础主题、玻璃、字号与底部留白预设", "含底部留白高度与底栏左右快捷按钮配置", includeAppearance) {
                        includeAppearance = it
                    }
                    StudioSwitchRow("包含单键宽窄与行高几何", "含自定义布局独立功能键尺寸", includeGeometry) {
                        includeGeometry = it
                    }
                    if (exportStats.fontCount > 0) {
                        StudioSwitchRow(
                            "包含自定义字体（${exportStats.fontCount} 个，${exportStats.formattedFontSize()}）",
                            "中文字体通常较大，群内轻分享可关闭",
                            includeFonts,
                        ) { includeFonts = it }
                    }
                    if (savedCustomLayouts.isNotEmpty()) {
                        StudioSwitchRow(
                            "包含自定义布局（已选 ${effectiveLayoutIds.size}/${savedCustomLayouts.size}）",
                            "连同键位排列、键宽比例与自定义上下滑符号一起打包",
                            includeCustomLayouts,
                        ) { includeCustomLayouts = it }
                        if (includeCustomLayouts) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                savedCustomLayouts.forEach { layout ->
                                    val checked = layout.id in selectedLayoutIds
                                    FilterChip(
                                        selected = checked,
                                        onClick = {
                                            selectedLayoutIds = if (checked) selectedLayoutIds - layout.id
                                                else selectedLayoutIds + layout.id
                                        },
                                        label = { Text(layout.name) },
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            "当前没有自建布局；在「布局管理」新建后可在此一并勾选导出。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        enabled = !skinIoBusy && hasAnySelection,
                        onClick = {
                            val opts = buildExportOptions()
                            exportDialogOpen = false
                            skinIoBusy = true
                            studioScope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    com.kingzcheung.xime.settings.StudioSkinPackageManager.exportForShare(context, customStyle, opts)
                                }
                                skinIoBusy = false
                                res.onSuccess { (shareUri, _) ->
                                    val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "application/zip"
                                        putExtra(android.content.Intent.EXTRA_STREAM, shareUri)
                                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching {
                                        context.startActivity(android.content.Intent.createChooser(shareIntent, "分享自定义配置包"))
                                    }.onFailure {
                                        android.widget.Toast.makeText(context, "无法打开分享面板：${it.message}", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }.onFailure { err ->
                                    android.widget.Toast.makeText(context, err.message ?: "生成分享包失败", android.widget.Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                    ) { Text("直接分享") }
                    Button(
                        enabled = !skinIoBusy && hasAnySelection,
                        onClick = {
                            val opts = buildExportOptions()
                            pendingExportOptions = opts
                            exportDialogOpen = false
                            exportZipLauncher.launch(
                                com.kingzcheung.xime.settings.StudioSkinPackageManager.suggestedFileName(opts.skinName)
                            )
                        },
                    ) { Text("保存到文件") }
                }
            },
            dismissButton = {
                TextButton(enabled = !skinIoBusy, onClick = { exportDialogOpen = false }) { Text("取消") }
            },
        )
    }

    val activeImportPreview = importPreview
    if (activeImportPreview != null) {
        var applyStyle by remember(activeImportPreview) { mutableStateOf(activeImportPreview.hasStyle) }
        var applyAppearance by remember(activeImportPreview) { mutableStateOf(activeImportPreview.appearance != null) }
        var applyBottomLift by remember(activeImportPreview) { mutableStateOf(false) }
        var applyGeometry by remember(activeImportPreview) { mutableStateOf(activeImportPreview.hasGeometry) }
        var applyFonts by remember(activeImportPreview) { mutableStateOf(activeImportPreview.fontFiles.isNotEmpty()) }
        var applyCustomLayouts by remember(activeImportPreview) { mutableStateOf(activeImportPreview.hasCustomLayouts) }
        var selectedLayoutIndices by remember(activeImportPreview) {
            mutableStateOf(activeImportPreview.customLayouts.indices.toSet())
        }
        val effectiveImportLayoutIndices = if (applyCustomLayouts) selectedLayoutIndices else emptySet()
        val hasAnyImport = (applyStyle && activeImportPreview.hasStyle) ||
            (applyAppearance && activeImportPreview.appearance != null) ||
            (applyBottomLift && activeImportPreview.appearance?.hasBottomLiftSettings == true) ||
            (applyGeometry && activeImportPreview.hasGeometry) ||
            (applyFonts && activeImportPreview.fontFiles.isNotEmpty()) ||
            effectiveImportLayoutIndices.isNotEmpty()
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {
                if (!skinIoBusy) {
                    com.kingzcheung.xime.settings.StudioSkinPackageManager.discardPreview(activeImportPreview)
                    importPreview = null
                }
            },
            title = { Text("导入配置包「${activeImportPreview.skinName}」") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val summaryParts = buildList {
                        if (activeImportPreview.imageFiles.isNotEmpty()) add("${activeImportPreview.imageFiles.size} 张贴图")
                        if (activeImportPreview.fontFiles.isNotEmpty()) add("${activeImportPreview.fontFiles.size} 个字体")
                        if (activeImportPreview.appearance != null) add("基础主题与玻璃预设")
                        if (activeImportPreview.hasGeometry) add("按键尺寸与圆角")
                        if (activeImportPreview.hasCustomLayouts) add("${activeImportPreview.customLayouts.size} 个自定义布局")
                    }
                    Text(
                        "包内包含：${if (summaryParts.isEmpty()) "基础样式配置" else summaryParts.joinToString("，")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (activeImportPreview.hasStyle) {
                        StudioSwitchRow("套用配色、贴图与编码区样式", "关闭则保留你当前的主题配色与贴图", applyStyle) {
                            applyStyle = it
                        }
                    }
                    if (activeImportPreview.appearance != null) {
                        StudioSwitchRow("套用基础主题与玻璃/圆角预设", "关闭则保留你当前的基础主题与玻璃设置", applyAppearance) {
                            applyAppearance = it
                        }
                    }
                    if (activeImportPreview.appearance?.hasBottomLiftSettings == true) {
                        StudioSwitchRow("套用底部留白与底栏快捷按钮", "含底部留白高度、左右快捷按钮及光标滑动设置", applyBottomLift) {
                            applyBottomLift = it
                        }
                    }
                    if (activeImportPreview.hasGeometry) {
                        StudioSwitchRow("套用单键宽窄与行高几何", "关闭则保留你当前的键宽与行高", applyGeometry) {
                            applyGeometry = it
                        }
                    }
                    if (activeImportPreview.fontFiles.isNotEmpty()) {
                        StudioSwitchRow("导入并套用包内字体", "关闭则保留你当前的字体设置", applyFonts) {
                            applyFonts = it
                        }
                    }
                    if (activeImportPreview.hasCustomLayouts) {
                        StudioSwitchRow(
                            "导入自定义布局（已选 ${effectiveImportLayoutIndices.size}/${activeImportPreview.customLayouts.size}）",
                            "自动避开重名并生成对应方案，不会覆盖现有布局",
                            applyCustomLayouts,
                        ) { applyCustomLayouts = it }
                        if (applyCustomLayouts) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                activeImportPreview.customLayouts.forEachIndexed { idx, item ->
                                    val checked = idx in selectedLayoutIndices
                                    FilterChip(
                                        selected = checked,
                                        onClick = {
                                            selectedLayoutIndices = if (checked) selectedLayoutIndices - idx
                                                else selectedLayoutIndices + idx
                                        },
                                        label = { Text(item.layout.name) },
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        "提示：导入外观后随时可点顶部「一键还原」恢复；导入的自定义布局可在「布局管理」单独删除。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !skinIoBusy && hasAnyImport,
                    onClick = {
                        skinIoBusy = true
                        val opts = com.kingzcheung.xime.settings.SkinImportOptions(
                            applyStyle = applyStyle,
                            applyAppearance = applyAppearance,
                            applyBottomLift = applyBottomLift,
                            applyGeometry = applyGeometry,
                            applyFonts = applyFonts,
                            applyCustomLayouts = applyCustomLayouts && effectiveImportLayoutIndices.isNotEmpty(),
                            selectedLayoutIndices = effectiveImportLayoutIndices,
                        )
                        studioScope.launch {
                            val res = withContext(Dispatchers.IO) {
                                com.kingzcheung.xime.settings.StudioSkinPackageManager.applyImportedPackageDetailed(
                                    context = context,
                                    preview = activeImportPreview,
                                    options = opts,
                                )
                            }
                            skinIoBusy = false
                            importPreview = null
                            res.onSuccess { applied ->
                                prefRev++
                                onThemeChanged()
                                val layoutHint = if (applied.importedLayoutNames.isNotEmpty()) {
                                    "，已导入布局：${applied.importedLayoutNames.joinToString("、")}"
                                } else ""
                                android.widget.Toast.makeText(
                                    context,
                                    "已导入「${activeImportPreview.skinName}」$layoutHint",
                                    android.widget.Toast.LENGTH_LONG,
                                ).show()
                            }.onFailure { err ->
                                android.widget.Toast.makeText(context, err.message ?: "套用配置包失败", android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                ) { Text(if (skinIoBusy) "导入中…" else "确认导入") }
            },
            dismissButton = {
                TextButton(
                    enabled = !skinIoBusy,
                    onClick = {
                        com.kingzcheung.xime.settings.StudioSkinPackageManager.discardPreview(activeImportPreview)
                        importPreview = null
                    },
                ) { Text("取消") }
            },
        )
    }

    // 首次进入测试页自动静默备份当前主线设置，方便随时一键无损还原
    LaunchedEffect(context) {
        com.kingzcheung.xime.settings.StudioBaselineSnapshot.captureIfAbsent(context)
    }

    val hasTestChanges = remember(prefRev, customStyle) {
        com.kingzcheung.xime.settings.StudioBaselineSnapshot.hasAnyTestChange(context, customStyle)
    }

    fun executeOneTapRestore() {
        com.kingzcheung.xime.settings.StudioBaselineSnapshot.restoreAll(context)
        com.kingzcheung.xime.ui.keyboard.AppFonts.setStudioFontOverride(null, null, null, forceReload = true)
        com.kingzcheung.xime.settings.StudioSkinImageManager.clearMemoryCache()
        KeyboardThemes.reload(context)
        com.kingzcheung.xime.settings.StudioBaselineSnapshot.captureIfAbsent(context)
        prefRev++
        onThemeChanged()
        android.widget.Toast.makeText(context, "已一键还原全部测试改动，键盘已恢复原样", android.widget.Toast.LENGTH_SHORT).show()
    }

    if (confirmRestoreOpen) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmRestoreOpen = false },
            title = { Text("一键还原全部测试改动？") },
            text = {
                Text("将清空本测试页内的自定义调色、皮肤图片、字体、单键几何与单键皮肤，并把测试期间修改的键盘外观与按键开关恢复到进入测试页之前的原样（不会影响词库、方案与剪贴板）。")
            },
            confirmButton = {
                Button(onClick = {
                    confirmRestoreOpen = false
                    executeOneTapRestore()
                }) { Text("立即还原") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestoreOpen = false }) { Text("取消") }
            },
        )
    }

    CompositionLocalProvider(LocalWorkshopNavigate provides onNavigate) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("键盘工坊") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (hasTestChanges) {
                        TextButton(onClick = { confirmRestoreOpen = true }) {
                            Text("还原")
                        }
                    }
                    Box {
                        IconButton(onClick = { moreMenuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "更多选项")
                        }
                        DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (customStyle.enabled) "暂停工坊自定义（当前已启用）"
                                        else "启用工坊自定义（调色/贴图/字体/单键）",
                                    )
                                },
                                onClick = {
                                    moreMenuOpen = false
                                    KeyCustomStyleStore.save(context, customStyle.copy(enabled = !customStyle.enabled))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("导出皮肤与布局配置包 (.zip)") },
                                onClick = {
                                    moreMenuOpen = false
                                    exportDialogOpen = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("导入皮肤与布局配置包 (.zip)") },
                                onClick = {
                                    moreMenuOpen = false
                                    launchImportSkinPicker()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("自然快滑 20 句采集（滑行诊断）") },
                                onClick = {
                                    moreMenuOpen = false
                                    glideCaptureOpen = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("一键还原全部视觉改动") },
                                onClick = {
                                    moreMenuOpen = false
                                    confirmRestoreOpen = true
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        bottomBar = {
            WorkshopTrialBar(
                text = trialText,
                onTextChange = { trialText = it },
            )
        },
    ) { scaffoldPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding),
        ) {
            // 顶部预览工具条：左选键盘形态，右控制预览展开/收起
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box {
                    Surface(
                        modifier = Modifier.clickable { formMenuOpen = true },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = currentForm.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Icon(
                                Icons.Default.ArrowDropDown,
                                contentDescription = "切换键盘形态",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                    DropdownMenu(expanded = formMenuOpen, onDismissRequest = { formMenuOpen = false }) {
                        WorkshopForm.entries.forEachIndexed { idx, form ->
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            form.label,
                                            fontWeight = if (idx == activeFormIdx) FontWeight.SemiBold else FontWeight.Normal,
                                        )
                                        if (idx == activeFormIdx) {
                                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                },
                                onClick = {
                                    activeFormIdx = idx
                                    formMenuOpen = false
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (currentTab != WorkshopTab.KEYS) {
                    TextButton(
                        onClick = { previewExpanded = !previewExpanded },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    ) {
                        Text(
                            if (previewExpanded) "收起预览" else "展开预览",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            // 固定在 4 个 Tab 上方的纯净实时预览（不写假标注，点哪块区域自动切对应 Tab）
            if (currentTab != WorkshopTab.KEYS && previewExpanded) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    WorkshopCleanPreview(
                        scheme = activeScheme,
                        isDark = effectiveDark,
                        inputSettings = inputSettings,
                        customStyle = customStyle,
                        highlighted = previewHighlight,
                        onTapPreedit = {
                            previewHighlight = WorkshopPreviewHighlight.PREEDIT
                            candidateFocusPreedit = true
                            activeTab = WorkshopTab.CANDIDATE.ordinal
                        },
                        onTapCandidate = {
                            previewHighlight = WorkshopPreviewHighlight.CANDIDATE
                            candidateFocusPreedit = false
                            activeTab = WorkshopTab.CANDIDATE.ordinal
                        },
                        onTapKeys = {
                            previewHighlight = WorkshopPreviewHighlight.KEYS
                            activeTab = WorkshopTab.SKIN.ordinal
                        },
                        onTapBottomLift = {
                            previewHighlight = WorkshopPreviewHighlight.BOTTOM_LIFT
                            sizeFocusBottomLift = true
                            activeTab = WorkshopTab.SIZE.ordinal
                        },
                    )
                }
            }

            // 任务维度 4 Tab：皮肤 / 尺寸 / 按键 / 候选
            PrimaryTabRow(selectedTabIndex = activeTab) {
                WorkshopTab.entries.forEachIndexed { idx, tab ->
                    Tab(
                        selected = activeTab == idx,
                        onClick = {
                            activeTab = idx
                            previewHighlight = when (tab) {
                                WorkshopTab.SKIN -> WorkshopPreviewHighlight.KEYS
                                WorkshopTab.SIZE -> if (sizeFocusBottomLift) WorkshopPreviewHighlight.BOTTOM_LIFT else WorkshopPreviewHighlight.KEYS
                                WorkshopTab.KEYS -> WorkshopPreviewHighlight.KEYS
                                WorkshopTab.CANDIDATE -> if (candidateFocusPreedit) WorkshopPreviewHighlight.PREEDIT else WorkshopPreviewHighlight.CANDIDATE
                            }
                        },
                        text = { Text(tab.label, maxLines = 1) },
                    )
                }
            }

            // 下方独立滚动区：不遮挡上方预览与底部试打框
            val tick = prefRev
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .settingsVerticalScroll()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (currentTab) {
                    WorkshopTab.SKIN -> SkinWorkshopTab(
                        context = context,
                        tick = tick,
                        themeId = themeId,
                        darkMode = darkMode,
                        isDark = effectiveDark,
                        scheme = activeScheme,
                        inputSettings = inputSettings,
                        customStyle = customStyle,
                        selectedSubTab = skinSubTab,
                        onSelectSubTab = { skinSubTab = it },
                        onThemeChanged = onThemeChanged,
                        onExportSkin = { exportDialogOpen = true },
                        onImportSkin = ::launchImportSkinPicker,
                    )
                    WorkshopTab.SIZE -> SizeWorkshopTab(
                        context = context,
                        tick = tick,
                        inputSettings = inputSettings,
                        customStyle = customStyle,
                        scheme = activeScheme,
                        isDark = effectiveDark,
                        focusBottomLift = sizeFocusBottomLift,
                        onSelectSection = { isBottom ->
                            sizeFocusBottomLift = isBottom
                            previewHighlight = if (isBottom) WorkshopPreviewHighlight.BOTTOM_LIFT else WorkshopPreviewHighlight.KEYS
                        },
                    )
                    WorkshopTab.KEYS -> KeysWorkshopTab(
                        context = context,
                        tick = tick,
                        form = currentForm,
                        inputSettings = inputSettings,
                        customStyle = customStyle,
                        isDark = effectiveDark,
                        hintsUp = hints.up,
                        hintsDown = hints.down,
                        onSwitchForm = { target -> activeFormIdx = target.ordinal },
                    )
                    WorkshopTab.CANDIDATE -> CandidateWorkshopTab(
                        context = context,
                        tick = tick,
                        inputSettings = inputSettings,
                        scheme = activeScheme,
                        isDark = effectiveDark,
                        customStyle = customStyle,
                        focusPreedit = candidateFocusPreedit,
                        onSelectSection = { isPreedit ->
                            candidateFocusPreedit = isPreedit
                            previewHighlight = if (isPreedit) WorkshopPreviewHighlight.PREEDIT else WorkshopPreviewHighlight.CANDIDATE
                        },
                    )
                }
            }
        }
    }
    }
}

@Composable
internal fun WorkshopTrialBar(
    text: String,
    onTextChange: (String) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                placeholder = { Text("点这里真机试打，实时检验效果…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                trailingIcon = if (text.isNotEmpty()) {
                    {
                        IconButton(onClick = { onTextChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "清空试打内容", modifier = Modifier.size(18.dp))
                        }
                    }
                } else null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/* ========================================================================== */
/* 纯净所见即所得顶部预览（去掉外置胶囊与假说明文字，点哪里跳哪里）              */
/* ========================================================================== */

@Composable
private fun WorkshopCleanPreview(
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    highlighted: WorkshopPreviewHighlight,
    onTapPreedit: () -> Unit,
    onTapCandidate: () -> Unit,
    onTapKeys: () -> Unit,
    onTapBottomLift: () -> Unit,
) {
    LaunchedEffect(customStyle.isActive, customStyle.typography) {
        val t = customStyle.activeTypography()
        com.kingzcheung.xime.ui.keyboard.AppFonts.setStudioFontOverride(
            keyFontFile = t.resolvedKeyFont(),
            candidateFontFile = t.resolvedCandidateFont(),
            commentFontFile = t.resolvedCommentFont(),
        )
    }
    val customPalette = customStyle.paletteFor(isDark)
    val typo = customStyle.activeTypography()
    val kbBg = customPalette.keyboardBgArgb?.let(::Color) ?: if (isDark) scheme.keyboardBgDark else scheme.keyboardBgLight
    val keyBg = customPalette.keyBgArgb?.let(::Color) ?: if (isDark) scheme.keyBgDark else scheme.keyBgLight
    val specialBg = customPalette.functionKeyBgArgb?.let(::Color) ?: if (isDark) scheme.specialKeyDark else scheme.specialKeyLight
    val enterBg = customPalette.enterKeyBgArgb?.let(::Color) ?: (if (isDark) scheme.enterKeyDark else scheme.enterKeyLight) ?: specialBg
    val keyText = customPalette.keyTextArgb?.let(::Color) ?: if (isDark) scheme.keyTextColorDark else scheme.keyTextColorLight
    val specialText = customPalette.functionKeyTextArgb?.let(::Color) ?: (if (isDark) scheme.specialKeyTextColorDark else scheme.specialKeyTextColorLight) ?: keyText
    val candBg = customPalette.candidateBarBgArgb?.let(::Color) ?: if (isDark) scheme.candidateBarBgDark else scheme.candidateBarBgLight
    val preeditBg = customPalette.inputBoxBgArgb?.let(::Color) ?: candBg
    val preeditText = customPalette.inputBoxTextArgb?.let(::Color) ?: keyText
    val candText = customPalette.candidateTextArgb?.let(::Color) ?: if (isDark) scheme.candidateTextColorDark else scheme.candidateTextColorLight
    val candSelectedText = customPalette.candidateSelectedTextArgb?.let(::Color) ?: customPalette.accentArgb?.let(::Color)
        ?: if (isDark) scheme.accentDark else scheme.accentLight
    val bottomBg = customPalette.bottomBarBgArgb?.let(::Color) ?: specialBg.copy(alpha = 0.45f)
    val keyCorner = customStyle.resolveCornerRadius(null, 6.dp).coerceAtMost(14.dp)
    val keyFont = com.kingzcheung.xime.ui.keyboard.AppFonts.keyFontFamily
    val candFont = com.kingzcheung.xime.ui.keyboard.AppFonts.candidateFontFamily
    val keyWeight = typo.keyWeightOr(FontWeight.Normal)
    val candWeight = typo.candidateWeightOr(FontWeight.Normal, isSelected = false)
    val candSelectedWeight = typo.candidateWeightOr(FontWeight.SemiBold, isSelected = true)
    val preeditWeight = typo.preeditWeightOr(FontWeight.Normal)
    val activeSkins = customStyle.activeSkinImages()
    val previewBgImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(activeSkins.keyboardBgFileFor(isDark))
    val previewBgVeil = activeSkins.keyboardBgVeilFor(isDark)
    val previewLetterImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(activeSkins.letterKeyImageFile)
    val previewFnImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(activeSkins.functionKeyImageFile)
    val previewSpaceImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(activeSkins.spaceKeyImageFile ?: activeSkins.letterKeyImageFile)
    val previewEnterImg = com.kingzcheung.xime.settings.rememberStudioSkinImage(activeSkins.enterKeyImageFile ?: activeSkins.functionKeyImageFile)
    val previewKeyImgAlpha = activeSkins.keyImageAlpha

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (inputSettings.showPreeditPreview && inputSettings.inputTextLocation == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR) {
            Surface(
                modifier = Modifier.clickable(onClick = onTapPreedit),
                shape = RoundedCornerShape(8.dp),
                color = preeditBg,
                border = if (highlighted == WorkshopPreviewHighlight.PREEDIT) BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                    else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            ) {
                Text(
                    text = "ming'tian",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = candFont,
                        fontWeight = preeditWeight,
                    ),
                    color = preeditText,
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = kbBg,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (previewBgImg != null) {
                    androidx.compose.foundation.Image(
                        bitmap = previewBgImg,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                    if (previewBgVeil > 0.001f) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background((if (isDark) Color.Black else Color.White).copy(alpha = previewBgVeil)),
                        )
                    }
                }
                Column(
                    modifier = Modifier.padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // 候选栏（点击切到「候选」Tab）
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onTapCandidate),
                        shape = RoundedCornerShape(8.dp),
                        color = candBg,
                        border = if (highlighted == WorkshopPreviewHighlight.CANDIDATE) BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                            else null,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("明天", color = candSelectedText, fontWeight = candSelectedWeight, fontFamily = candFont, style = MaterialTheme.typography.bodyMedium)
                            Text("明天下午", color = candText, fontWeight = candWeight, fontFamily = candFont, style = MaterialTheme.typography.bodyMedium)
                            Text("明天见", color = candText, fontWeight = candWeight, fontFamily = candFont, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.weight(1f))
                            Icon(
                                Icons.Default.ArrowDropDown,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = candText.copy(alpha = 0.6f),
                            )
                        }
                    }

                    // 主键区（真实键帽渲染，点击切到「皮肤」Tab）
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onTapKeys),
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Transparent,
                        border = if (highlighted == WorkshopPreviewHighlight.KEYS) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                    ) {
                        Column(
                            modifier = Modifier.padding(2.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            listOf(
                                listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"),
                                listOf("A", "S", "D", "F", "G", "H", "J", "K", "L"),
                            ).forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    if (row.size == 9) Spacer(Modifier.weight(0.5f))
                                    row.forEach { ch ->
                                        val singleImgFile = customStyle.resolveKeyImageFile(ch.lowercase(), isDark)
                                        val capImg = if (singleImgFile == activeSkins.letterKeyImageFile) previewLetterImg
                                            else com.kingzcheung.xime.settings.rememberStudioSkinImage(singleImgFile)
                                        val capAlpha = customStyle.resolveKeyImageAlpha(ch.lowercase(), isDark)
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(28.dp)
                                                .clip(RoundedCornerShape(keyCorner))
                                                .background(if (customStyle.isTransparentKeysActive) Color.Transparent else keyBg),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (capImg != null) {
                                                androidx.compose.foundation.Image(
                                                    bitmap = capImg,
                                                    contentDescription = null,
                                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                    alpha = capAlpha,
                                                    modifier = Modifier.matchParentSize(),
                                                )
                                            }
                                            val label = if (inputSettings.uppercaseKeyLabels) ch else ch.lowercase()
                                            Text(
                                                label,
                                                color = keyText,
                                                fontSize = (12f * (typo.keyTextScale ?: 1f)).coerceIn(9f, 16f).sp,
                                                fontWeight = keyWeight,
                                                fontFamily = keyFont,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                    if (row.size == 9) Spacer(Modifier.weight(0.5f))
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                val spaceLabel = customStyle.customSpaceLabel?.takeIf { it.isNotBlank() }
                                    ?: if (customStyle.showSpaceIcon) "␣" else " "
                                listOf(
                                    Triple("!@#", 1.1f, Triple("symbol", specialBg to specialText, previewFnImg)),
                                    Triple("123", 1.1f, Triple("number", specialBg to specialText, previewFnImg)),
                                    Triple(spaceLabel, 4.2f, Triple("space", keyBg to keyText, previewSpaceImg)),
                                    Triple("。", 1.0f, Triple("period", specialBg to specialText, previewFnImg)),
                                    Triple("↵", 1.4f, Triple("enter", enterBg to specialText, previewEnterImg)),
                                ).forEach { (label, w, meta) ->
                                    val (kid, colors, fallbackImg) = meta
                                    val singleFile = customStyle.resolveKeyImageFile(kid, isDark)
                                    val capImg = when (singleFile) {
                                        null -> null
                                        activeSkins.functionKeyImageFile -> previewFnImg
                                        activeSkins.spaceKeyImageFile -> previewSpaceImg
                                        activeSkins.enterKeyImageFile -> previewEnterImg
                                        activeSkins.letterKeyImageFile -> previewLetterImg
                                        else -> com.kingzcheung.xime.settings.rememberStudioSkinImage(singleFile)
                                    } ?: fallbackImg
                                    val capAlpha = if (singleFile != null) customStyle.resolveKeyImageAlpha(kid, isDark) else previewKeyImgAlpha
                                    Box(
                                        modifier = Modifier
                                            .weight(w)
                                            .height(28.dp)
                                            .clip(RoundedCornerShape(keyCorner))
                                            .background(if (customStyle.isTransparentKeysActive) Color.Transparent else colors.first),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (capImg != null) {
                                            androidx.compose.foundation.Image(
                                                bitmap = capImg,
                                                contentDescription = null,
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                alpha = capAlpha,
                                                modifier = Modifier.matchParentSize(),
                                            )
                                        }
                                        Text(
                                            label,
                                            color = colors.second,
                                            fontSize = 11.sp,
                                            fontWeight = keyWeight,
                                            fontFamily = keyFont,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 底部留白条（点击切到「尺寸」Tab 的底部留白设置）
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onTapBottomLift),
                        shape = RoundedCornerShape(6.dp),
                        color = bottomBg,
                        border = if (highlighted == WorkshopPreviewHighlight.BOTTOM_LIFT) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                            else null,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (inputSettings.bottomLiftActions) inputSettings.bottomLiftLeftAction.label else " ",
                                color = keyText.copy(alpha = 0.78f),
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                if (inputSettings.bottomLiftActions) inputSettings.bottomLiftRightAction.label else " ",
                                color = keyText.copy(alpha = 0.78f),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

/* ========================================================================== */
/* 4 个任务 Tab：皮肤 / 尺寸 / 按键 / 候选                                      */
/* ========================================================================== */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkinWorkshopTab(
    context: Context,
    tick: Int,
    themeId: String,
    darkMode: Int,
    isDark: Boolean,
    scheme: KeyboardColorScheme,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    selectedSubTab: Int,
    onSelectSubTab: (Int) -> Unit,
    onThemeChanged: () -> Unit,
    onExportSkin: () -> Unit,
    onImportSkin: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            0 to "主题与材质",
            1 to "贴图与配置包",
            2 to "自由调色",
            3 to "文字与字体",
            4 to "动效与光效",
        ).forEach { (idx, label) ->
            FilterChip(
                selected = selectedSubTab == idx,
                onClick = { onSelectSubTab(idx) },
                label = { Text(label, maxLines = 1) },
            )
        }
    }

    when (selectedSubTab) {
        1 -> StudioPanelCard(title = "背景图、键帽贴图与配置包", scope = "支持主题皮肤与自定义布局一体化导出/导入") {
            StudioSkinImagesPanel(
                context = context,
                isDark = isDark,
                customStyle = customStyle,
                onExportSkin = onExportSkin,
                onImportSkin = onImportSkin,
            )
        }
        2 -> StudioPanelCard(title = "全自由调色板", scope = "逐区域实时调节背景、键帽、候选与强调色") {
            StudioFullColorPalettePanel(
                context = context,
                scheme = scheme,
                isDark = isDark,
                customStyle = customStyle,
            )
        }
        3 -> StudioPanelCard(title = "文字、字号与自定义字体", scope = "键帽、候选与编码区字体独立配置") {
            StudioTypographyAndFontPanel(
                context = context,
                customStyle = customStyle,
            )
        }
        4 -> StudioPanelCard(title = "按键视觉动效与键缝光效", scope = "所见即所得视觉特效；声音与振动已独立至功能页") {
            VisualEffectsOnlyPanel(context = context, tick = tick, inputSettings = inputSettings)
        }
        else -> StudioPanelCard(title = "主题、材质、键帽与字号", scope = "全局外观预设") {
            SkinAndKeyLookPanel(
                context = context,
                tick = tick,
                themeId = themeId,
                darkMode = darkMode,
                isDark = isDark,
                scheme = scheme,
                inputSettings = inputSettings,
                customStyle = customStyle,
                onThemeChanged = onThemeChanged,
                onExportSkin = onExportSkin,
                onImportSkin = onImportSkin,
                directThemeContent = true,
            )
        }
    }
}

@Composable
private fun SizeWorkshopTab(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    focusBottomLift: Boolean,
    onSelectSection: (Boolean) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = !focusBottomLift,
            onClick = { onSelectSection(false) },
            label = { Text("整盘尺寸与边框") },
        )
        FilterChip(
            selected = focusBottomLift,
            onClick = { onSelectSection(true) },
            label = { Text("底部留白与快捷按钮") },
        )
    }
    if (!focusBottomLift) {
        StudioPanelCard(title = "整盘尺寸与边框", scope = "高度、行高比例、宽按键、数字行与分体设置") {
            FrameAndSizePanel(context, tick, inputSettings, customStyle)
        }
    } else {
        StudioPanelCard(title = "底部留白与底栏快捷按钮", scope = "底部抬高高度、左右快捷按钮与光标滑动") {
            BottomLiftSettingsPanel(context, tick, inputSettings, scheme, isDark, customStyle)
        }
    }
}

@Composable
private fun KeysWorkshopTab(
    context: Context,
    tick: Int,
    form: WorkshopForm,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    hintsUp: Boolean,
    hintsDown: Boolean,
    onSwitchForm: (WorkshopForm) -> Unit,
) {
    val navigate = LocalWorkshopNavigate.current
    when (form) {
        WorkshopForm.QWERTY -> QwertyStudioTab(
            context = context,
            tick = tick,
            inputSettings = inputSettings,
            customStyle = customStyle,
            isDark = isDark,
            hintsUp = hintsUp,
            hintsDown = hintsDown,
            onOpenCustomLayout = { onSwitchForm(WorkshopForm.CUSTOM) },
        )
        WorkshopForm.T9 -> T9StudioTab(
            context = context,
            tick = tick,
            inputSettings = inputSettings,
            isDark = isDark,
        )
        WorkshopForm.FOURTEEN -> FourteenStudioTab(
            context = context,
            tick = tick,
            inputSettings = inputSettings,
            isDark = isDark,
        )
        WorkshopForm.CUSTOM -> CustomLayoutStudioTab(
            context = context,
            tick = tick,
            inputSettings = inputSettings,
            isDark = isDark,
        )
        WorkshopForm.NUMBER -> NumberKeyboardStudioSection(
            context = context,
            tick = tick,
            inputSettings = inputSettings,
            isDark = isDark,
        )
        WorkshopForm.STROKE -> StrokeKeyboardStudioSection(
            context = context,
            tick = tick,
            inputSettings = inputSettings,
            isDark = isDark,
        )
        WorkshopForm.HANDWRITING -> {
            StudioPanelCard(title = "手写侧栏与常用符号栏", scope = "侧栏可视符号编辑") {
                StudioJumpLinkRow(
                    title = "手写识别参数（停顿 ${"%.1f".format(inputSettings.handwritingPauseSeconds)} 秒）",
                    subtitle = "边写边识别、停顿秒数与公式标记已归入「手写」独立功能页",
                    onClick = { navigate(SettingsRoutes.Handwriting) },
                )
            }
            SideSymbolEditor(SideSymbolTarget.HANDWRITING)
            SideSymbolEditor(SideSymbolTarget.COMMON)
        }
    }
}

@Composable
private fun CandidateWorkshopTab(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
    focusPreedit: Boolean,
    onSelectSection: (Boolean) -> Unit,
) {
    val navigate = LocalWorkshopNavigate.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = focusPreedit,
            onClick = { onSelectSection(true) },
            label = { Text("拼音显示区") },
        )
        FilterChip(
            selected = !focusPreedit,
            onClick = { onSelectSection(false) },
            label = { Text("候选栏与工具栏") },
        )
    }
    if (focusPreedit) {
        StudioPanelCard(title = "拼音显示区", scope = "编码位置、悬浮/贴边形态、展开候选显示编码") {
            PreeditSettingsPanel(context, tick, inputSettings, scheme, isDark, customStyle)
        }
    } else {
        StudioPanelCard(title = "候选栏与工具栏", scope = "候选字号、每页个数、注释与纠错标记显示") {
            CandidateSettingsPanel(context, tick, scheme, isDark, customStyle)
        }
    }
    StudioJumpLinkRow(
        title = "智能联想、纠错与词频学习",
        subtitle = "联想开关、锁词序与自学习算法设置在独立功能页管理",
        onClick = { navigate(SettingsRoutes.SmartPrediction) },
    )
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

    Text("拼音显示位置", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = location == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR,
            onClick = { SettingsPreferences.setInputTextLocation(context, SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR) },
            label = { Text("显示在候选栏") },
        )
        FilterChip(
            selected = location == SettingsPreferences.INPUT_TEXT_INPUT_BOX,
            onClick = { SettingsPreferences.setInputTextLocation(context, SettingsPreferences.INPUT_TEXT_INPUT_BOX) },
            label = { Text("显示在输入框") },
        )
    }

    if (location == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR) {
        Text("编码显示形态", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                SettingsPreferences.PREEDIT_STYLE_DOCKED to "贴边一体（候选上方）",
                SettingsPreferences.PREEDIT_STYLE_BUBBLE to "悬浮编码区",
                SettingsPreferences.PREEDIT_STYLE_LINE to "候选栏内极简小行",
            ).forEach { (id, label) ->
                FilterChip(
                    selected = style == id,
                    onClick = { SettingsPreferences.setPreeditStyle(context, id) },
                    label = { Text(label) },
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
            ) { SettingsPreferences.setPreeditBubbleOpacity(context, (it * 20f).roundToInt() / 20f) }
        }

        if (style == SettingsPreferences.PREEDIT_STYLE_LINE) {
            Text(
                text = "候选栏内极简小行直接沿用候选栏背景与全局预编辑字体配色，可在「皮肤与按键外观」中统一调整。",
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
    } else {
        Text(
            text = "编码直接嵌入当前应用的输入框内显示，样式由目标应用输入框决定。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    val commentMode = remember(tick) { SettingsPreferences.candidateCommentMode(context) }
    val commentContent = remember(tick) { SettingsPreferences.candidateCommentContent(context) }
    val correctionMarks = remember(tick) { SettingsPreferences.showCorrectionMarks(context) }
    val learnedMark = remember(tick) { SettingsPreferences.showLearnedMark(context) }

    StudioSliderRow(
        title = "候选字大小",
        valueLabel = "$textSize sp",
        value = textSize.toFloat().coerceIn(14f, 24f),
        valueRange = 14f..24f,
        steps = 9,
    ) { SettingsPreferences.setCandidateTextSize(context, it.roundToInt()) }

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
    StudioSwitchRow("候选栏左侧取消按钮", "打字时在左端显示一键取消按钮", cancelBtn) {
        SettingsPreferences.setShowCandidateCancelButton(context, it)
    }
    if (cancelBtn) {
        StudioSwitchRow("联想关闭键用叉号", "联想词的关闭按钮显示为 ⊗", assocCross) {
            SettingsPreferences.setAssociationCancelCross(context, it)
        }
    }
    StudioSwitchRow("纠错候选显示改正拼音", "在纠错词旁标出改正后的读音", correctionMarks) {
        SettingsPreferences.setShowCorrectionMarks(context, it)
    }
    StudioSwitchRow("显示自造词角标", "已学词条右上角显示小标记", learnedMark) {
        SettingsPreferences.setShowLearnedMark(context, it)
    }

    Text("候选注释", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            CandidateCommentMode.AUTO to "自动",
            CandidateCommentMode.SHOW to "始终显示",
            CandidateCommentMode.HIDE to "隐藏",
        ).forEach { (m, label) ->
            FilterChip(
                selected = commentMode == m,
                onClick = { SettingsPreferences.setCandidateCommentMode(context, m) },
                label = { Text(label) },
            )
        }
    }
    if (commentMode != CandidateCommentMode.HIDE) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = commentContent == CandidateCommentContent.PINYIN,
                onClick = {
                    SettingsPreferences.setCandidateCommentContent(context, CandidateCommentContent.PINYIN)
                    com.kingzcheung.xime.gloss.CandidateGlossary.prepare(context)
                },
                label = { Text("显示读音") },
            )
            FilterChip(
                selected = commentContent == CandidateCommentContent.GLOSS,
                onClick = {
                    SettingsPreferences.setCandidateCommentContent(context, CandidateCommentContent.GLOSS)
                    com.kingzcheung.xime.gloss.CandidateGlossary.prepare(context)
                },
                label = { Text("显示中英释义") },
            )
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
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                0 to "皮肤与图片",
                1 to "自由调色（滑块）",
                2 to "文字与字体",
                3 to "主题与材质",
            ).forEach { (idx, label) ->
                FilterChip(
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

    Text("深浅色模式", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(2 to "跟随系统", 0 to "浅色", 1 to "深色").forEach { (mode, label) ->
            FilterChip(
                selected = darkMode == mode,
                onClick = {
                    SettingsPreferences.setDarkMode(context, mode)
                    onThemeChanged()
                },
                label = { Text(label) },
            )
        }
    }

    Text("配色主题", style = MaterialTheme.typography.labelLarge)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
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
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                    else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(swatchBg)
                            .border(1.5.dp, swatchAccent, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(12.dp), tint = swatchAccent)
                        }
                    }
                    Text(t.name, style = MaterialTheme.typography.labelMedium, maxLines = 1)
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
    KeyShapePicker(keyShape) { shape ->
        SettingsPreferences.setKeyShape(context, shape)
        KeyShapes.current = shape
        KeyboardThemes.reload(context)
        onThemeChanged()
    }

    StudioSwitchRow(
        title = "无按键边框（透明键帽）",
        subtitle = "全键底色与框线设为全透明，仍可对任意单键单独设色或贴图，关闭即恢复原配色",
        checked = customStyle.transparentKeys,
    ) { enabled ->
        KeyCustomStyleStore.save(context, customStyle.withTransparentKeys(enabled))
        onThemeChanged()
    }

    val globalCorner = customStyle.globalCornerRadiusDp
    StudioSliderRow(
        title = "全局按键圆角弧度（连续滑块）",
        valueLabel = if (globalCorner == null) "跟随预设形状" else "${globalCorner.roundToInt()} dp",
        value = (globalCorner ?: 8f).coerceIn(KeyCustomStyleConfig.MIN_CORNER_DP, KeyCustomStyleConfig.MAX_CORNER_DP),
        valueRange = KeyCustomStyleConfig.MIN_CORNER_DP..KeyCustomStyleConfig.MAX_CORNER_DP,
        steps = 23,
    ) { v ->
        KeyCustomStyleStore.save(context, customStyle.withGlobalCorner(v))
    }
    if (globalCorner != null) {
        TextButton(onClick = { KeyCustomStyleStore.save(context, customStyle.withGlobalCorner(null)) }) {
            Text("恢复全局圆角跟随预设")
        }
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

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    val pct = (inputSettings.keyTextScale * 100f / 5f).roundToInt() * 5
    StudioSliderRow(
        title = "按键字号",
        valueLabel = "$pct%",
        value = pct.toFloat().coerceIn(80f, 160f),
        valueRange = 80f..160f,
        steps = 15,
    ) {
        val snapped = (it / 5f).roundToInt() * 5 / 100f
        inputSettings.copy(keyTextScale = snapped).save(context)
    }

    val emojiPct = (inputSettings.emojiSizeScale * 100f / 5f).roundToInt() * 5
    StudioSliderRow(
        title = "Emoji 显示大小",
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

    Text("键帽字母大小写（只改显示）", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = !inputSettings.uppercaseKeyLabels && !inputSettings.chineseUppercaseKeyLabels,
            onClick = { inputSettings.copy(uppercaseKeyLabels = false, chineseUppercaseKeyLabels = false).save(context) },
            label = { Text("默认（跟随 Shift）") },
        )
        FilterChip(
            selected = inputSettings.uppercaseKeyLabels,
            onClick = { inputSettings.copy(uppercaseKeyLabels = true, chineseUppercaseKeyLabels = false).save(context) },
            label = { Text("一律大写") },
        )
        FilterChip(
            selected = !inputSettings.uppercaseKeyLabels && inputSettings.chineseUppercaseKeyLabels,
            onClick = { inputSettings.copy(uppercaseKeyLabels = false, chineseUppercaseKeyLabels = true).save(context) },
            label = { Text("仅中文大写") },
        )
    }

    StudioSwitchRow("点按弹出气泡", "按键时在上方弹出放大气泡（全局共用）", inputSettings.showPressBubble) {
        SettingsPreferences.setShowPressBubble(context, it)
    }
    StudioSwitchRow("隐藏功能键提示字", "空格不写方案名，删除键不写「清空」", inputSettings.hideFunctionKeyHints) {
        inputSettings.copy(hideFunctionKeyHints = it).save(context)
    }
    StudioSliderRow(
        title = "角标不透明度",
        valueLabel = "${(inputSettings.cornerHintOpacity * 100).roundToInt()}%",
        value = inputSettings.cornerHintOpacity,
        valueRange = 0.1f..1.0f,
        steps = 17,
    ) { inputSettings.copy(cornerHintOpacity = (it * 20f).roundToInt() / 20f).save(context) }

    Text("上角标水平位置", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            KeyCustomStyleConfig.CORNER_ALIGN_START to "靠左",
            KeyCustomStyleConfig.CORNER_ALIGN_CENTER to "居中",
            KeyCustomStyleConfig.CORNER_ALIGN_END to "靠右（默认）",
        ).forEach { (align, label) ->
            val selected = (customStyle.upCornerAlign ?: KeyCustomStyleConfig.CORNER_ALIGN_END) == align
            FilterChip(
                selected = selected,
                onClick = { KeyCustomStyleStore.save(context, customStyle.withCornerAlign(up = align)) },
                label = { Text(label) },
            )
        }
    }

    Text("下角标水平位置", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            KeyCustomStyleConfig.CORNER_ALIGN_START to "靠左（默认）",
            KeyCustomStyleConfig.CORNER_ALIGN_CENTER to "居中",
            KeyCustomStyleConfig.CORNER_ALIGN_END to "靠右",
        ).forEach { (align, label) ->
            val selected = (customStyle.downCornerAlign ?: KeyCustomStyleConfig.CORNER_ALIGN_START) == align
            FilterChip(
                selected = selected,
                onClick = { KeyCustomStyleStore.save(context, customStyle.withCornerAlign(down = align)) },
                label = { Text(label) },
            )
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
            steps = 13,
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

    StudioSwitchRow("悬浮键盘模式", "卡片式悬浮显示，可自由拖动", floating) {
        SettingsPreferences.setFloatingMode(context, it, isLandscape = false)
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
        StudioSwitchRow("分体右半边补充 G 键", "右半中排多放一个 G 键", inputSettings.splitRightG) {
            SettingsPreferences.setSplitRightGEnabled(context, it)
        }
        StudioSwitchRow("填满分体中缝与两侧空白", "用键盘底色填满镂空区域", inputSettings.fillBlankAreas) {
            inputSettings.copy(fillBlankAreas = it).save(context)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VisualEffectsOnlyPanel(context: Context, tick: Int, inputSettings: KeyboardInputPreferences) {
    val navigate = LocalWorkshopNavigate.current
    val prefs = remember(context) { SettingsPreferences.getPrefsPublic(context) }
    val soundOn = remember(tick) { SettingsPreferences.isSoundEnabled(context) }
    val soundVol = remember(tick) { SettingsPreferences.getSoundVolume(context) }
    val hapticMode = remember(tick) { SettingsPreferences.getHapticMode(context) }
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
    StudioSwitchRow("点按弹出气泡", "点按字母或数字键时在上方弹出放大预览气泡", inputSettings.showPressBubble) {
        SettingsPreferences.setShowPressBubble(context, it)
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

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    val soundSummary = if (soundOn) "按键音 $soundVol%" else "按键音已关"
    val hapticSummary = when (hapticMode) {
        "enabled" -> "自定义振动"
        "disabled" -> "振动已关"
        else -> "跟随系统振动"
    }
    StudioJumpLinkRow(
        title = "声音与振动（音效包 / 音量 / 马达）",
        subtitle = "当前：$soundSummary / $hapticSummary",
        onClick = { navigate(SettingsRoutes.KeyEffect) },
    )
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
    val adjustDp = remember(tick) { SettingsPreferences.getKeyboardBottomAdjustmentDp(context) }
    val padDp = remember(tick) { SettingsPreferences.getKeyboardBottomPaddingDp(context) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("底部抬升位置校准", style = MaterialTheme.typography.bodyMedium)
            Text(
                "当前微调 ${adjustDp} dp，额外留白 ${padDp} dp",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(onClick = { SettingsPreferences.setKeyboardBottomAdjustmentDp(context, (adjustDp - 2).coerceAtLeast(-24)) }) {
            Text("调低")
        }
        OutlinedButton(onClick = { SettingsPreferences.setKeyboardBottomAdjustmentDp(context, (adjustDp + 2).coerceAtMost(48)) }) {
            Text("抬高")
        }
    }
    if (adjustDp != 0 || padDp != 0) {
        TextButton(onClick = {
            SettingsPreferences.setKeyboardBottomAdjustmentDp(context, 0)
            SettingsPreferences.setKeyboardBottomPaddingDp(context, 0)
        }) { Text("恢复默认（自动、留白 0）") }
    }

    StudioSwitchRow("底部留白快捷按钮", "留白足够高时在左右两侧显示快捷按钮", inputSettings.bottomLiftActions) {
        inputSettings.copy(bottomLiftActions = it).save(context)
    }
    if (inputSettings.bottomLiftActions) {
        Text("左侧快捷按钮功能", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BottomLiftAction.entries.forEach { act ->
                FilterChip(
                    selected = inputSettings.bottomLiftLeftAction == act,
                    onClick = { inputSettings.copy(bottomLiftLeftAction = act).save(context) },
                    label = { Text(act.label) },
                )
            }
        }
        Text("右侧快捷按钮功能", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BottomLiftAction.entries.forEach { act ->
                FilterChip(
                    selected = inputSettings.bottomLiftRightAction == act,
                    onClick = { inputSettings.copy(bottomLiftRightAction = act).save(context) },
                    label = { Text(act.label) },
                )
            }
        }
        StudioSwitchRow(
            "合并符号数字并隐藏切换键",
            "底排合并为 123 并居中延长空格",
            inputSettings.bottomLiftCompactBottomRow,
        ) { inputSettings.copy(bottomLiftCompactBottomRow = it).save(context) }
    }

    StudioSwitchRow("底部留白滑动移动光标", "在底部留白区左右滑移光标", inputSettings.bottomLiftCursor) {
        inputSettings.copy(bottomLiftCursor = it).save(context)
    }
    if (inputSettings.bottomLiftCursor) {
        StudioSwitchRow("留白长按 1 秒进入拖选", "按住空白区进入选中文字模式", inputSettings.bottomLiftCursorLongPressSelect) {
            inputSettings.copy(bottomLiftCursorLongPressSelect = it).save(context)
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

    LaunchedEffect(english, variant) {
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
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FilterChip(selected = !english, onClick = { english = false }, label = { Text("中文 26 键") })
        FilterChip(selected = english, onClick = { english = true }, label = { Text("英文 26 键") })
        FilterChip(
            selected = inputSettings.numberRow,
            onClick = { SettingsPreferences.setNumberRowEnabled(context, !inputSettings.numberRow) },
            label = { Text("数字行") },
        )
        FilterChip(
            selected = hintsUp,
            onClick = { SettingsPreferences.setSwipeUpHintsEnabled(context, !hintsUp) },
            label = { Text("上角标") },
        )
        FilterChip(
            selected = hintsDown,
            onClick = { SettingsPreferences.setSwipeDownHintsEnabled(context, !hintsDown) },
            label = { Text("下角标") },
        )
        FilterChip(
            selected = inputSettings.splitKeyboardEnabled,
            onClick = { SettingsPreferences.setSplitKeyboardEnabled(context, !inputSettings.splitKeyboardEnabled) },
            label = { Text("分体") },
        )
        FilterChip(
            selected = inputSettings.wideKeys,
            onClick = { SettingsPreferences.setWideKeysEnabled(context, !inputSettings.wideKeys) },
            label = { Text("加宽") },
        )
    }

    Text(
        "当前符号变体：${if (english) "英文" else "中文"} 26 键（${variant.label}）。点字母键可改角标与滑动动作，点 !@# 可设 Ctrl 快捷键，点其他功能键可改行为与外观。",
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
                if (rowIdx == 1) Spacer(Modifier.weight(0.5f))
                if (rowIdx == 2) {
                    StudioKeyCap(
                        label = "⇧",
                        weight = 1.4f * customStyle.widthScaleFor("shift"),
                        selected = activeFn == KeyFunctionTarget.SHIFT,
                        special = true,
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
                                Text(
                                    boundUp ?: values["up.$key"].orEmpty(),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    modifier = Modifier.alpha(if (variant.showsUp) 1f else 0.38f),
                                    textDecoration = TextDecoration.Underline.takeIf { boundUp == null && "up.$key" in follows },
                                    color = if (boundUp != null) (studioSubColor ?: MaterialTheme.colorScheme.primary) else cornerPreviewColor,
                                )
                                Text(key.uppercase(), style = MaterialTheme.typography.titleSmall, color = capText)
                                Text(
                                    boundDown ?: values["down.$key"].orEmpty(),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    modifier = Modifier.alpha(if (variant.showsDown) 1f else 0.38f),
                                    textDecoration = TextDecoration.Underline.takeIf { boundDown == null && "down.$key" in follows },
                                    color = if (boundDown != null) (studioSubColor ?: MaterialTheme.colorScheme.primary) else cornerPreviewColor,
                                )
                            }
                        }
                    }
                }
                if (rowIdx == 1) Spacer(Modifier.weight(0.5f))
                if (rowIdx == 2) {
                    StudioKeyCap(
                        label = "⌫",
                        weight = 1.4f * customStyle.widthScaleFor("delete"),
                        selected = activeFn == KeyFunctionTarget.DELETE,
                        special = true,
                        customStyle = customStyle,
                        styleKeyId = "delete",
                        isDark = isDark,
                    ) { paintOrSelect("delete") { selectedLetter = null; selectedFn = KeyFunctionTarget.DELETE.name } }
                }
            }
        }

        // 26 键底排功能键
        val commaOn = inputSettings.qwertyCommaKey
        val periodOn = inputSettings.qwertyPeriodKey
        val (defComma, defPeriod) = spacePunctuationKeys(commaOn, periodOn, fullWidth = true, english = english)
        val bottomWeights = if (inputSettings.compactBottomRow) QwertyBottomRowWeights.Compact else QwertyBottomRowWeights.Standard
        val punctCount = (if (defComma != null) 1 else 0) + (if (defPeriod != null) 1 else 0)
        val spaceWeight = bottomWeights.space + bottomWeights.punctuation * (1 - punctCount)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (!inputSettings.compactBottomRow) {
                StudioKeyCap(
                    label = "!@#",
                    weight = bottomWeights.mode * customStyle.widthScaleFor("symbol"),
                    selected = activeFn == KeyFunctionTarget.SYMBOL,
                    special = true,
                    customStyle = customStyle,
                    styleKeyId = "symbol",
                    isDark = isDark,
                    hidden = customStyle.isKeyHidden("symbol"),
                ) {
                    paintOrSelect("symbol") { selectedLetter = null; selectedFn = KeyFunctionTarget.SYMBOL.name }
                }
            }
            StudioKeyCap(
                label = "123",
                weight = bottomWeights.mode * customStyle.widthScaleFor("number"),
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
                    weight = bottomWeights.punctuation * customStyle.widthScaleFor("comma"),
                    selected = activeFn == KeyFunctionTarget.COMMA,
                    special = false,
                    customStyle = customStyle,
                    styleKeyId = "comma",
                    isDark = isDark,
                    hidden = customStyle.isKeyHidden("comma"),
                ) {
                    paintOrSelect("comma") { selectedLetter = null; selectedFn = KeyFunctionTarget.COMMA.name }
                }
            }
            StudioKeyCap(
                label = customStyle.customSpaceLabel?.takeIf { it.isNotBlank() } ?: if (english) "English" else "空格",
                weight = spaceWeight * customStyle.widthScaleFor("space"),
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
                    weight = bottomWeights.punctuation * customStyle.widthScaleFor("period"),
                    selected = activeFn == KeyFunctionTarget.PERIOD,
                    special = false,
                    customStyle = customStyle,
                    styleKeyId = "period",
                    isDark = isDark,
                    hidden = customStyle.isKeyHidden("period"),
                ) {
                    paintOrSelect("period") { selectedLetter = null; selectedFn = KeyFunctionTarget.PERIOD.name }
                }
            }
            if (bottomWeights.language > 0f) {
                StudioKeyCap(
                    label = "🌐",
                    weight = bottomWeights.language * customStyle.widthScaleFor("language"),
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
                weight = bottomWeights.enter * customStyle.widthScaleFor("enter"),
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                    FilterChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸与圆角") })
                    FilterChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                }
            }
            if (activeStyleKeyId != null && keySubTab == 1) {
                PerKeyGeometryPanel(context, activeStyleKeyId, activeFnTitle, customStyle)
            } else if (activeStyleKeyId != null && keySubTab == 2) {
                PerKeySkinPanel(context, activeStyleKeyId, activeFnTitle, customStyle, isDark, skinBrush) { skinBrush = it }
            } else when (activeFn) {
                KeyFunctionTarget.SHIFT -> ShiftKeyPanel(context, inputSettings)
                KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings)
                KeyFunctionTarget.SYMBOL -> SymbolKeyPanel(context, inputSettings, "symbol", customStyle)
                KeyFunctionTarget.NUMBER -> SymbolKeyPanel(context, inputSettings, "number", customStyle)
                KeyFunctionTarget.LANGUAGE -> LanguageKeyPanel(context, inputSettings, customStyle)
                KeyFunctionTarget.SPACE -> SpaceKeyPanel(context, inputSettings, customStyle, isDark)
                KeyFunctionTarget.ENTER -> EnterKeyPanel(context, tick)
                KeyFunctionTarget.NUMBER_ROW -> {
                    StudioSwitchRow("数字行与字母一样高", "键盘总高度不变", inputSettings.numberRowFullHeight) {
                        SettingsPreferences.setNumberRowFullHeight(context, it)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    SideSymbolEditor(SideSymbolTarget.NUMBER_ROW)
                }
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
                        if (isComma) "显示底排逗号键" else "显示底排句号键",
                        "隐藏后空格键会自动加宽",
                        if (isComma) commaEnabled else periodEnabled,
                    ) {
                        if (isComma) inputSettings.copy(qwertyCommaKey = it).save(context)
                        else inputSettings.copy(qwertyPeriodKey = it).save(context)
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
            scope = "${if (english) "英文" else "中文"} 26 键 - ${variant.label}",
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("角标与动作") })
                FilterChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸与圆角") })
                FilterChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
            }
            if (keySubTab == 1) {
                PerKeyGeometryPanel(context, key, "按键「${key.uppercase()}」", customStyle)
            } else if (keySubTab == 2) {
                PerKeySkinPanel(context, key, "按键「${key.uppercase()}」", customStyle, isDark, skinBrush) { skinBrush = it }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = upText,
                        onValueChange = { upText = it },
                        label = { Text("上方角标") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = downText,
                        onValueChange = { downText = it },
                        label = { Text("下方角标") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (!english) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = upFollow,
                            onClick = { persistLetter(values, swipes, followOverrides + (upKey to !upFollow), "已切换全半角跟随") },
                            label = { Text("上方跟随全半角") },
                        )
                        FilterChip(
                            selected = downFollow,
                            onClick = { persistLetter(values, swipes, followOverrides + (downKey to !downFollow), "已切换全半角跟随") },
                            label = { Text("下方跟随全半角") },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = {
                        persistLetter(values + (upKey to upText) + (downKey to downText), notice = "已保存 ${key.uppercase()} 键")
                    }) { Text("保存此键") }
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

    // 26 键专属子选项
    StudioPanelCard(title = "26 键通用手势与提示", scope = "26 键形态子选项") {
        val zxcvDir = LetterSwipeBindings.directions.getValue(LetterSwipeBindings.upperDirection(reverseSwipe))
        val zxcvOn = LetterSwipeBindings.hasEditPreset(swipes, reverseSwipe)
        StudioSwitchRow(
            title = "Z X C V 快捷编辑预设",
            subtitle = "开启后在「${if (english) "英文" else "中文"} 26 键」上${zxcvDir} Z 撤销、X 剪切、C 复制、V 粘贴（对应上方角标方向，关闭可一键撤回）",
            checked = zxcvOn,
        ) { enabled ->
            val next = if (enabled) {
                LetterSwipeBindings.withEditPreset(swipes, reverseSwipe)
            } else {
                LetterSwipeBindings.withoutEditPreset(swipes, reverseSwipe)
            }
            persistLetter(
                values,
                next,
                followOverrides,
                notice = if (enabled) "已开启 Z X C V 快捷编辑预设" else "已关闭 Z X C V 快捷编辑预设",
            )
        }
        StudioSwitchRow("启用角标符号输入", "关闭后只保留提示，不触发角标输入", inputSettings.cornerSymbolInput) {
            inputSettings.copy(cornerSymbolInput = it).save(context)
        }
        if (inputSettings.cornerSymbolInput) {
            Text("角标输入方式", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = inputSettings.symbolInputMode == SymbolInputMode.SWIPE_UP,
                    onClick = { inputSettings.copy(symbolInputMode = SymbolInputMode.SWIPE_UP).save(context) },
                    label = { Text("上下滑输入") },
                )
                FilterChip(
                    selected = inputSettings.symbolInputMode == SymbolInputMode.LONG_PRESS,
                    onClick = { inputSettings.copy(symbolInputMode = SymbolInputMode.LONG_PRESS).save(context) },
                    label = { Text("长按输入") },
                )
            }
            if (inputSettings.symbolInputMode == SymbolInputMode.SWIPE_UP) {
                StudioSwitchRow("反转上下滑方向", "互换上滑和下滑对应的角标", inputSettings.reverseSymbolSwipe) {
                    inputSettings.copy(reverseSymbolSwipe = it).save(context)
                }
            }
        }
        StudioSwitchRow("双拼键位提示", "在字母键上显示当前双拼方案韵母", inputSettings.doublePinyinKeyHints) {
            inputSettings.copy(doublePinyinKeyHints = it).save(context)
        }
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
) {
    val upperDir = LetterSwipeBindings.upperDirection(reverseSwipe)
    val lowerDir = LetterSwipeBindings.lowerDirection(reverseSwipe)
    val defaultDir = if (upperDir in allowedDirections) upperDir else allowedDirections.first()
    var selectedDir by rememberSaveable(allowedDirections) { mutableStateOf(defaultDir) }
    if (selectedDir !in allowedDirections) selectedDir = defaultDir
    val slot = "$letter.$selectedDir"
    val binding = swipes[slot].orEmpty()
    val isCustomText = binding.startsWith("text:")
    var wantCustomText by remember(letter, selectedDir) { mutableStateOf(isCustomText) }
    var customTextDraft by remember(letter, selectedDir, binding) {
        mutableStateOf(if (isCustomText) binding.removePrefix("text:") else "")
    }
    val showCustomText = isCustomText || wantCustomText

    val boundSummary = allowedDirections.mapNotNull { dir ->
        val b = swipes["$letter.$dir"] ?: return@mapNotNull null
        val dirName = LetterSwipeBindings.directions[dir] ?: dir
        val label = LetterSwipeBindings.actions[b] ?: "文字「${b.removePrefix("text:")}」"
        "$dirName $label"
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("此键滑动功能动作", style = MaterialTheme.typography.labelLarge)
        Text(
            if (allowedDirections.size == 2) {
                "为「${letter.uppercase()}」键上下滑绑定编辑动作或常用短语（左右滑保留给选字母）；绑定后优先执行这里的动作，未绑定则沿用角标符号。"
            } else {
                "为「${letter.uppercase()}」键四个滑动方向绑定编辑动作或常用短语；绑定后优先执行这里的动作，未绑定则沿用角标符号或默认行为。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (boundSummary.isNotEmpty()) {
            Text(
                "已绑定：${boundSummary.joinToString(" / ")}",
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
                FilterChip(
                    selected = selectedDir == dir,
                    onClick = { selectedDir = dir },
                    label = { Text(if (tag != null) "$dirTitle: $tag" else dirTitle) },
                )
            }
        }
        val dirHint = when (selectedDir) {
            upperDir -> "当前方向：${LetterSwipeBindings.directions.getValue(selectedDir)}（对应上方角标方向）"
            lowerDir -> "当前方向：${LetterSwipeBindings.directions.getValue(selectedDir)}（对应下方角标方向）"
            else -> "当前方向：${LetterSwipeBindings.directions.getValue(selectedDir)}"
        }
        Text(dirHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FilterChip(
                selected = binding.isEmpty() && !wantCustomText,
                onClick = {
                    wantCustomText = false
                    onUpdateSwipe(slot, "")
                },
                label = { Text("沿用原动作") },
            )
            LetterSwipeBindings.actions.forEach { (id, title) ->
                FilterChip(
                    selected = binding == id && !wantCustomText,
                    onClick = {
                        wantCustomText = false
                        onUpdateSwipe(slot, id)
                    },
                    label = { Text(title) },
                )
            }
            FilterChip(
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

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FilterChip(
            selected = inputSettings.t9MergeZeroIntoEnter,
            onClick = { inputSettings.copy(t9MergeZeroIntoEnter = !inputSettings.t9MergeZeroIntoEnter).save(context) },
            label = { Text("去 0 键加高回车") },
        )
        FilterChip(
            selected = inputSettings.t9FlickLetters,
            onClick = { inputSettings.copy(t9FlickLetters = !inputSettings.t9FlickLetters).save(context) },
            label = { Text("九键拂动选字母") },
        )
        FilterChip(
            selected = inputSettings.flickDirectionDisc,
            onClick = { inputSettings.copy(flickDirectionDisc = !inputSettings.flickDirectionDisc).save(context) },
            label = { Text("拂动方向圆盘") },
        )
        FilterChip(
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
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        // 左侧符号栏
        val sideSel = active == KeyFunctionTarget.SIDE_T9
        Surface(
            modifier = Modifier
                .weight(1.1f)
                .height(180.dp)
                .clickable { selectedFn = KeyFunctionTarget.SIDE_T9.name; selectedT9StyleId = null },
            shape = RoundedCornerShape(8.dp),
            color = if (sideSel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            border = if (sideSel) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.padding(vertical = 4.dp),
            ) {
                listOf("，", "。", "？", "！").forEach { s -> Text(s, style = MaterialTheme.typography.labelLarge) }
            }
        }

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
        KeyFunctionTarget.T9_GRID -> selectedT9Digit
        KeyFunctionTarget.DELETE -> "delete"
        KeyFunctionTarget.SPACE -> "space"
        KeyFunctionTarget.ENTER -> "enter"
        KeyFunctionTarget.SYMBOL -> "symbol"
        KeyFunctionTarget.NUMBER -> "number"
        KeyFunctionTarget.LANGUAGE -> "language"
        else -> null
    }
    val activeStyleLabel = when (activeStyleId) {
        "reset" -> "重输键"
        "0" -> "0 / 下一项键"
        in LetterSwipeBindings.t9Digits -> "数字键「$activeStyleId」"
        else -> active.title
    }

    StudioPanelCard(title = activeStyleLabel, scope = "9 键形态与单键外观") {
        if (activeStyleId != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = t9SubTab == 0, onClick = { t9SubTab = 0 }, label = { Text("按键功能") })
                FilterChip(selected = t9SubTab == 1, onClick = { t9SubTab = 1 }, label = { Text("尺寸与圆角") })
                FilterChip(selected = t9SubTab == 2, onClick = { t9SubTab = 2 }, label = { Text("单键皮肤") })
            }
        }
        if (activeStyleId != null && t9SubTab == 1) {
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
                        FilterChip(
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
                StudioSliderRow(
                    title = "「下一项」拖选候选距离",
                    valueLabel = "${inputSettings.candidateDragPercent.roundToInt()}%",
                    value = inputSettings.candidateDragPercent.coerceIn(20f, 80f),
                    valueRange = 20f..80f,
                    steps = 5,
                ) { inputSettings.copy(candidateDragPercent = (it / 10f).roundToInt() * 10f).save(context) }
                StudioSliderRow(
                    title = "长按符号触发时长",
                    valueLabel = "${"%.2f".format(inputSettings.symbolLongPressSeconds)} 秒",
                    value = inputSettings.symbolLongPressSeconds.coerceIn(0.1f, 1f),
                    valueRange = 0.1f..1f,
                    steps = 17,
                ) { inputSettings.copy(symbolLongPressSeconds = (it * 20f).roundToInt() / 20f).save(context) }
                StudioSwitchRow("点按弹出气泡（全局共用）", "同步影响所有键盘形态", inputSettings.showPressBubble) {
                    SettingsPreferences.setShowPressBubble(context, it)
                }
            }
            KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings)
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

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(
            selected = inputSettings.numberRow,
            onClick = { SettingsPreferences.setNumberRowEnabled(context, !inputSettings.numberRow) },
            label = { Text("数字行") },
        )
        FilterChip(
            selected = inputSettings.doublePinyinKeyHints,
            onClick = { inputSettings.copy(doublePinyinKeyHints = !inputSettings.doublePinyinKeyHints).save(context) },
            label = { Text("双拼键位提示") },
        )
        FilterChip(
            selected = inputSettings.evenMergedKeys,
            onClick = { SettingsPreferences.setEvenMergedKeysEnabled(context, !inputSettings.evenMergedKeys) },
            label = { Text("合键均匀排布") },
        )
        FilterChip(
            selected = inputSettings.fourteenLetterSwipe,
            onClick = { inputSettings.copy(fourteenLetterSwipe = !inputSettings.fourteenLetterSwipe).save(context) },
            label = { Text("双字母左右滑") },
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

        // 14 键底排功能键（与实际键盘一致）
        val commaOn = inputSettings.qwertyCommaKey
        val periodOn = inputSettings.qwertyPeriodKey
        val (defComma, defPeriod) = spacePunctuationKeys(commaOn, periodOn, fullWidth = true, english = false)
        val bottomWeights = if (inputSettings.compactBottomRow) QwertyBottomRowWeights.Compact else QwertyBottomRowWeights.Standard
        val punctCount = (if (defComma != null) 1 else 0) + (if (defPeriod != null) 1 else 0)
        val spaceWeight = bottomWeights.space + bottomWeights.punctuation * (1 - punctCount)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (!inputSettings.compactBottomRow) {
                StudioKeyCap(
                    label = "!@#",
                    weight = bottomWeights.mode * customStyle.widthScaleFor("symbol"),
                    selected = activeFn == KeyFunctionTarget.SYMBOL,
                    special = true,
                    customStyle = customStyle,
                    styleKeyId = "symbol",
                    isDark = isDark,
                    hidden = customStyle.isKeyHidden("symbol"),
                ) { paintOrSelect14("symbol") { selectedKey = null; selectedFn = KeyFunctionTarget.SYMBOL.name; statusMsg = "" } }
            }
            StudioKeyCap(
                label = "123",
                weight = bottomWeights.mode * customStyle.widthScaleFor("number"),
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
                    weight = bottomWeights.punctuation * customStyle.widthScaleFor("comma"),
                    selected = activeFn == KeyFunctionTarget.COMMA,
                    special = false,
                    customStyle = customStyle,
                    styleKeyId = "comma",
                    isDark = isDark,
                    hidden = customStyle.isKeyHidden("comma"),
                ) { paintOrSelect14("comma") { selectedKey = null; selectedFn = KeyFunctionTarget.COMMA.name; statusMsg = "" } }
            }
            StudioKeyCap(
                label = customStyle.customSpaceLabel?.takeIf { it.isNotBlank() } ?: "空格",
                weight = spaceWeight * customStyle.widthScaleFor("space"),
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
                    weight = bottomWeights.punctuation * customStyle.widthScaleFor("period"),
                    selected = activeFn == KeyFunctionTarget.PERIOD,
                    special = false,
                    customStyle = customStyle,
                    styleKeyId = "period",
                    isDark = isDark,
                    hidden = customStyle.isKeyHidden("period"),
                ) { paintOrSelect14("period") { selectedKey = null; selectedFn = KeyFunctionTarget.PERIOD.name; statusMsg = "" } }
            }
            if (bottomWeights.language > 0f) {
                StudioKeyCap(
                    label = "🌐",
                    weight = bottomWeights.language * customStyle.widthScaleFor("language"),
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
                weight = bottomWeights.enter * customStyle.widthScaleFor("enter"),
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                    FilterChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸与圆角") })
                    FilterChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
                }
            }
            if (activeStyleKeyId != null && keySubTab == 1) {
                PerKeyGeometryPanel(context, activeStyleKeyId, activeFnTitle14, customStyle)
            } else if (activeStyleKeyId != null && keySubTab == 2) {
                PerKeySkinPanel(context, activeStyleKeyId, activeFnTitle14, customStyle, isDark, skinBrush) { skinBrush = it }
            } else when (activeFn) {
                KeyFunctionTarget.SHIFT -> ShiftKeyPanel(context, inputSettings)
                KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings)
                KeyFunctionTarget.SYMBOL -> SymbolKeyPanel(context, inputSettings, "symbol", customStyle)
                KeyFunctionTarget.NUMBER -> SymbolKeyPanel(context, inputSettings, "number", customStyle)
                KeyFunctionTarget.LANGUAGE -> LanguageKeyPanel(context, inputSettings, customStyle)
                KeyFunctionTarget.SPACE -> SpaceKeyPanel(context, inputSettings, customStyle, isDark)
                KeyFunctionTarget.ENTER -> EnterKeyPanel(context, tick)
                KeyFunctionTarget.NUMBER_ROW -> {
                    StudioSwitchRow("数字行与字母一样高", "键盘总高度不变", inputSettings.numberRowFullHeight) {
                        SettingsPreferences.setNumberRowFullHeight(context, it)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    SideSymbolEditor(SideSymbolTarget.NUMBER_ROW)
                }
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
                        if (isComma) "显示底排逗号键" else "显示底排句号键",
                        "隐藏后空格键会自动加宽",
                        if (isComma) commaEnabled else periodEnabled,
                    ) {
                        if (isComma) inputSettings.copy(qwertyCommaKey = it).save(context)
                        else inputSettings.copy(qwertyPeriodKey = it).save(context)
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = keySubTab == 0, onClick = { keySubTab = 0 }, label = { Text("上下符号与动作") })
                FilterChip(selected = keySubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸与圆角") })
                FilterChip(selected = keySubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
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

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        layouts.forEach { item ->
            FilterChip(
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

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(
            selected = inputSettings.numberRow,
            onClick = { SettingsPreferences.setNumberRowEnabled(context, !inputSettings.numberRow) },
            label = { Text("数字行") },
        )
        FilterChip(
            selected = inputSettings.doublePinyinKeyHints,
            onClick = { inputSettings.copy(doublePinyinKeyHints = !inputSettings.doublePinyinKeyHints).save(context) },
            label = { Text("双拼键位提示") },
        )
        FilterChip(
            selected = inputSettings.evenMergedKeys,
            onClick = { SettingsPreferences.setEvenMergedKeysEnabled(context, !inputSettings.evenMergedKeys) },
            label = { Text("合键均匀排布") },
        )
        FilterChip(
            selected = inputSettings.fourteenLetterSwipe,
            onClick = { inputSettings.copy(fourteenLetterSwipe = !inputSettings.fourteenLetterSwipe).save(context) },
            label = { Text("双字母左右滑") },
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

        // 底排功能键（与 26 键 / 14 键完全对齐，支持单键隐藏与皮肤）
        val commaOn = inputSettings.qwertyCommaKey
        val periodOn = inputSettings.qwertyPeriodKey
        val (defComma, defPeriod) = spacePunctuationKeys(commaOn, periodOn, fullWidth = true, english = false)
        val bottomWeights = if (inputSettings.compactBottomRow) QwertyBottomRowWeights.Compact else QwertyBottomRowWeights.Standard
        val punctCount = (if (defComma != null) 1 else 0) + (if (defPeriod != null) 1 else 0)
        val spaceWeight = bottomWeights.space + bottomWeights.punctuation * (1 - punctCount)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (!inputSettings.compactBottomRow) {
                StudioKeyCap(
                    label = "!@#",
                    weight = bottomWeights.mode * customStyle.widthScaleFor("symbol"),
                    selected = activeFn == KeyFunctionTarget.SYMBOL,
                    special = true,
                    customStyle = customStyle,
                    styleKeyId = "symbol",
                    isDark = isDark,
                    hidden = customStyle.isKeyHidden("symbol"),
                ) { paintOrSelectCustom("symbol") { selectedKey = null; selectedFn = KeyFunctionTarget.SYMBOL.name; swapSourceKey = null; msg = "" } }
            }
            StudioKeyCap(
                label = "123",
                weight = bottomWeights.mode * customStyle.widthScaleFor("number"),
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
                    weight = bottomWeights.punctuation * customStyle.widthScaleFor("comma"),
                    selected = activeFn == KeyFunctionTarget.COMMA,
                    special = false,
                    customStyle = customStyle,
                    styleKeyId = "comma",
                    isDark = isDark,
                    hidden = customStyle.isKeyHidden("comma"),
                ) { paintOrSelectCustom("comma") { selectedKey = null; selectedFn = KeyFunctionTarget.COMMA.name; swapSourceKey = null; msg = "" } }
            }
            StudioKeyCap(
                label = customStyle.customSpaceLabel?.takeIf { it.isNotBlank() } ?: "空格",
                weight = spaceWeight * customStyle.widthScaleFor("space"),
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
                    weight = bottomWeights.punctuation * customStyle.widthScaleFor("period"),
                    selected = activeFn == KeyFunctionTarget.PERIOD,
                    special = false,
                    customStyle = customStyle,
                    styleKeyId = "period",
                    isDark = isDark,
                    hidden = customStyle.isKeyHidden("period"),
                ) { paintOrSelectCustom("period") { selectedKey = null; selectedFn = KeyFunctionTarget.PERIOD.name; swapSourceKey = null; msg = "" } }
            }
            if (bottomWeights.language > 0f) {
                StudioKeyCap(
                    label = "🌐",
                    weight = bottomWeights.language * customStyle.widthScaleFor("language"),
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
                weight = bottomWeights.enter * customStyle.widthScaleFor("enter"),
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = fnSubTab == 0, onClick = { fnSubTab = 0 }, label = { Text("按键功能") })
                    FilterChip(selected = fnSubTab == 1, onClick = { fnSubTab = 1 }, label = { Text("尺寸与圆角") })
                    FilterChip(selected = fnSubTab == 2, onClick = { fnSubTab = 2 }, label = { Text("单键皮肤") })
                }
            }
            if (activeFnStyleId != null && fnSubTab == 1) {
                PerKeyGeometryPanel(context, activeFnStyleId, activeFnTitleCustom, customStyle)
            } else if (activeFnStyleId != null && fnSubTab == 2) {
                PerKeySkinPanel(context, activeFnStyleId, activeFnTitleCustom, customStyle, isDark, skinBrush) { skinBrush = it }
            } else when (activeFn) {
                KeyFunctionTarget.SHIFT -> ShiftKeyPanel(context, inputSettings)
                KeyFunctionTarget.DELETE -> DeleteKeyPanel(context, tick, inputSettings)
                KeyFunctionTarget.SYMBOL -> SymbolKeyPanel(context, inputSettings, "symbol", customStyle)
                KeyFunctionTarget.NUMBER -> SymbolKeyPanel(context, inputSettings, "number", customStyle)
                KeyFunctionTarget.LANGUAGE -> LanguageKeyPanel(context, inputSettings, customStyle)
                KeyFunctionTarget.SPACE -> SpaceKeyPanel(context, inputSettings, customStyle, isDark)
                KeyFunctionTarget.ENTER -> EnterKeyPanel(context, tick)
                KeyFunctionTarget.NUMBER_ROW -> {
                    StudioSwitchRow("数字行与字母一样高", "键盘总高度不变", inputSettings.numberRowFullHeight) {
                        SettingsPreferences.setNumberRowFullHeight(context, it)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    SideSymbolEditor(SideSymbolTarget.NUMBER_ROW)
                }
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = editTab == 0, onClick = { editTab = 0 }, label = { Text("排布与键宽") })
                FilterChip(selected = editTab == 1, onClick = { editTab = 1 }, label = { Text("符号与滑动动作") })
                FilterChip(selected = editTab == 2, onClick = { editTab = 2 }, label = { Text("尺寸与圆角") })
                FilterChip(selected = editTab == 3, onClick = { editTab = 3 }, label = { Text("单键皮肤") })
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

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(
            selected = inputSettings.numberKeyboardSwapSymbolReturn,
            onClick = { inputSettings.copy(numberKeyboardSwapSymbolReturn = !inputSettings.numberKeyboardSwapSymbolReturn).save(context) },
            label = { Text("左下角互换「返回」与「!@#」") },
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
        Surface(
            modifier = Modifier
                .weight(1f)
                .height(178.dp)
                .clickable { selectedTarget = "side_number" },
            shape = RoundedCornerShape(8.dp),
            color = if (sideSel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            border = if (sideSel) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.padding(vertical = 4.dp),
            ) {
                SideSymbolTarget.NUMBER.resolve(inputSettings.symbolsFor(SideSymbolTarget.NUMBER)).take(4).forEach { s ->
                    Text(s, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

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
        StudioPanelCard(title = "数字侧栏符号", scope = "数字键盘形态") {
            SideSymbolEditor(SideSymbolTarget.NUMBER)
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasFunctionTab) {
                    FilterChip(selected = effectiveSubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                }
                FilterChip(selected = effectiveSubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸与圆角") })
                FilterChip(selected = effectiveSubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
            }
            when (effectiveSubTab) {
                1 -> PerKeyGeometryPanel(context, selectedTarget, targetTitle, customStyle)
                2 -> PerKeySkinPanel(context, selectedTarget, targetTitle, customStyle, isDark, skinBrush) { skinBrush = it }
                else -> when (selectedTarget) {
                    "delete" -> DeleteKeyPanel(context, tick, inputSettings)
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

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(
            selected = inputSettings.strokeMergeZeroIntoEnter,
            onClick = { inputSettings.copy(strokeMergeZeroIntoEnter = !inputSettings.strokeMergeZeroIntoEnter).save(context) },
            label = { Text("去掉 0 键并加高回车") },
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
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(178.dp)
                    .clickable { selectedTarget = "side" },
                shape = RoundedCornerShape(customStyle.resolveCornerRadius(null, 8.dp)),
                color = if (selectedTarget == "side") MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                border = if (selectedTarget == "side") BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) {
                    Text("，", style = MaterialTheme.typography.titleSmall)
                    Text("。", style = MaterialTheme.typography.titleSmall)
                    Text("？", style = MaterialTheme.typography.titleSmall)
                    Text("！", style = MaterialTheme.typography.titleSmall)
                    Text("侧栏", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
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
        SideSymbolEditor(SideSymbolTarget.STROKE)
    } else {
        val hasFunctionTab = selectedTarget in setOf("delete", "symbol", "number", "space", "language", "enter", "0")
        val effectiveSubTab = if (!hasFunctionTab && keySubTab == 0) 2 else keySubTab
        StudioPanelCard(
            title = targetTitle,
            scope = if (hasFunctionTab) "笔画键盘功能与单键外观" else "笔画单键尺寸圆角与皮肤",
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasFunctionTab) {
                    FilterChip(selected = effectiveSubTab == 0, onClick = { keySubTab = 0 }, label = { Text("按键功能") })
                }
                FilterChip(selected = effectiveSubTab == 1, onClick = { keySubTab = 1 }, label = { Text("尺寸与圆角") })
                FilterChip(selected = effectiveSubTab == 2, onClick = { keySubTab = 2 }, label = { Text("单键皮肤") })
            }
            when (effectiveSubTab) {
                1 -> PerKeyGeometryPanel(context, selectedTarget, targetTitle, customStyle)
                2 -> PerKeySkinPanel(context, selectedTarget, targetTitle, customStyle, isDark, skinBrush) { skinBrush = it }
                else -> when (selectedTarget) {
                    "delete" -> DeleteKeyPanel(context, tick, inputSettings)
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
) {
    val subtitle = if (keyId == "symbol") {
        "隐藏后由空格键补宽，且长按/拖动 123 会自动接管 Ctrl 快捷键与符号入口；点预览键可随时恢复"
    } else {
        "隐藏后由空格键自动补宽；仍可在上方预览中点击恢复显示"
    }
    StudioSwitchRow(
        title = "隐藏「$label」键",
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
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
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

    var spaceLabelDraft by remember(customStyle.customSpaceLabel) {
        mutableStateOf(customStyle.customSpaceLabel.orEmpty())
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = spaceLabelDraft,
            onValueChange = { spaceLabelDraft = it.take(16) },
            label = { Text("自定义空格文字（留空跟随方案名）") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Button(onClick = {
            KeyCustomStyleStore.save(context, customStyle.withSpaceStyle(label = spaceLabelDraft))
        }) { Text("保存") }
    }
    if (!customStyle.customSpaceLabel.isNullOrBlank()) {
        TextButton(onClick = {
            spaceLabelDraft = ""
            KeyCustomStyleStore.save(context, customStyle.withSpaceStyle(label = ""))
        }) { Text("恢复默认方案名") }
    }

    val currentSpaceAlpha = customStyle.spaceLabelAlpha ?: 1.0f
    StudioSliderRow(
        title = "空格文字不透明度",
        valueLabel = "${(currentSpaceAlpha * 100f).roundToInt()}%",
        value = currentSpaceAlpha.coerceIn(0.1f, 1.0f),
        valueRange = 0.1f..1.0f,
        steps = 17,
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
    StudioJumpLinkRow(
        title = "空格键长按与手势行为",
        subtitle = "当前：$holdSummary；前往「按键与手势」调整",
        onClick = { navigate("${SettingsRoutes.LayoutDisplay}?page=gestures") },
    )
}

@Composable
private fun DeleteKeyPanel(context: Context, tick: Int, inputSettings: KeyboardInputPreferences) {
    val navigate = LocalWorkshopNavigate.current
    val skipAssoc = remember(tick) { SettingsPreferences.isDeleteSkipsAssociation(context) }
    val summary = buildList {
        if (inputSettings.swipeDistanceDelete) add("横滑连删已开")
        if (skipAssoc) add("退格直接删字")
        add("清空距离 ${inputSettings.clearSwipePercent.roundToInt()}%")
    }.joinToString(" / ")
    StudioJumpLinkRow(
        title = "删除键滑动与联想行为",
        subtitle = "当前：$summary；前往「按键与手势」调整",
        onClick = { navigate("${SettingsRoutes.LayoutDisplay}?page=gestures") },
    )
}

@Composable
private fun ShiftKeyPanel(context: Context, inputSettings: KeyboardInputPreferences) {
    val navigate = LocalWorkshopNavigate.current
    val summary = buildList {
        if (inputSettings.shiftTapLocks) add("点按锁定大写")
        if (inputSettings.shiftSyllableSplit) add("充当分词键")
        if (inputSettings.doublePinyinSemicolonOnShift) add("双拼分号放 Shift")
    }.joinToString(" / ").ifEmpty { "默认大小写切换" }
    StudioJumpLinkRow(
        title = "Shift 锁定与分词行为",
        subtitle = "当前：$summary；前往「按键与手势」调整",
        onClick = { navigate("${SettingsRoutes.LayoutDisplay}?page=gestures") },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SymbolKeyPanel(
    context: Context,
    inputSettings: KeyboardInputPreferences,
    keyId: String,
    customStyle: KeyCustomStyleConfig,
) {
    HideKeySwitchRow(
        context = context,
        keyId = keyId,
        label = if (keyId == "symbol") "!@# 符号" else "123 数字",
        customStyle = customStyle,
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    StudioSwitchRow(
        title = "符号键按住当 Ctrl 快捷键",
        subtitle = "按住 !@# 不松并滑到或另指点按其他键，即可触发复制、粘贴、全选、撤销、发送等快捷键；关闭后只用于打开符号面板",
        checked = inputSettings.symbolKeyCtrlEnabled,
    ) { inputSettings.copy(symbolKeyCtrlEnabled = it).save(context) }

    if (inputSettings.symbolKeyCtrlEnabled) {
        StudioSliderRow(
            title = "按住多久后显示 Ctrl 键面",
            valueLabel = "${"%.1f".format(inputSettings.symbolKeyHoldSeconds)} 秒",
            value = inputSettings.symbolKeyHoldSeconds.coerceIn(0.1f, 2.0f),
            valueRange = 0.1f..2.0f,
            steps = 18,
        ) { inputSettings.copy(symbolKeyHoldSeconds = (it * 10f).roundToInt() / 10f).save(context) }
        Text(
            text = "未满此时长松手会照常打开符号面板；按满此时长或手指滑出符号键，键面即切换为 Ctrl 快捷键。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        var showCtrlMapping by rememberSaveable { mutableStateOf(false) }
        var selectedT9Digit by rememberSaveable { mutableStateOf("1") }
        val digitChar = selectedT9Digit.singleOrNull() ?: '1'
        val overrides = inputSettings.t9CtrlShortcuts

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
                        .clickable { showCtrlMapping = !showCtrlMapping },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Ctrl 快捷键说明与九键自定义映射",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            if (overrides.isEmpty()) "26 键按字母直发；九键 1-9 可点开自定义"
                            else "26 键按字母直发；九键已自定义 ${overrides.size} 个快捷键",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        if (showCtrlMapping) "收起" else "展开",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                if (showCtrlMapping) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Text("26 键常用组合（按住 !@# 再滑到或另指点对应键）", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "A 全选 / C 复制 / X 剪切 / V 粘贴 / Z 撤销 / Y 重做 / F 查找 / S 保存 / W 关闭 / R 刷新；回车发 Ctrl+回车（发送），删除发 Ctrl+删除（按词删除）；其余字母也可直接发送 Ctrl+字母。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("九键 1-9 快捷键映射（点数字键改绑）", style = MaterialTheme.typography.labelLarge)
                        if (overrides.isNotEmpty()) {
                            TextButton(onClick = { inputSettings.copy(t9CtrlShortcuts = emptyMap()).save(context) }) {
                                Text("恢复默认")
                            }
                        }
                    }

                    val t9Rows = listOf(listOf('1', '2', '3'), listOf('4', '5', '6'), listOf('7', '8', '9'))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        t9Rows.forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                row.forEach { d ->
                                    val letter = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveT9Letter(d, overrides) ?: 'a'
                                    val label = com.kingzcheung.xime.keyboard.CtrlShortcuts.label(letter) ?: letter.uppercase()
                                    val isSel = digitChar == d
                                    val isCustom = d in overrides
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { selectedT9Digit = d.toString() },
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSel) MaterialTheme.colorScheme.secondaryContainer
                                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = if (isSel) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                            else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Text(
                                                "$d 键",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isCustom) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                "$label (${letter.uppercase()})",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (isCustom || isSel) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val currentLetter = com.kingzcheung.xime.keyboard.CtrlShortcuts.resolveT9Letter(digitChar, overrides) ?: 'a'
                    val defaultLetter = com.kingzcheung.xime.keyboard.CtrlShortcuts.defaultT9Letters[digitChar] ?: 'a'
                    Text(
                        "为九键「$digitChar」选择功能（默认 ${com.kingzcheung.xime.keyboard.CtrlShortcuts.label(defaultLetter) ?: defaultLetter.uppercase()} Ctrl+${defaultLetter.uppercase()}）：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        com.kingzcheung.xime.keyboard.CtrlShortcuts.commonShortcuts.forEach { (ch, name) ->
                            FilterChip(
                                selected = currentLetter == ch,
                                onClick = {
                                    val next = overrides.toMutableMap()
                                    if (ch == defaultLetter) next.remove(digitChar) else next[digitChar] = ch
                                    inputSettings.copy(t9CtrlShortcuts = next).save(context)
                                },
                                label = { Text("$name ${ch.uppercase()}") },
                            )
                        }
                    }
                }
            }
        }
    }

    if (inputSettings.bottomLiftActions) {
        StudioSwitchRow(
            "合并符号数字并隐藏切换键",
            "底排合并为 123 并居中延长空格（长按 123 打开符号面板）",
            inputSettings.bottomLiftCompactBottomRow,
        ) { inputSettings.copy(bottomLiftCompactBottomRow = it).save(context) }
    } else {
        Text(
            text = "如需合并符号与数字键并延长空格，请先在「尺寸 -> 底部留白与快捷按钮」中开启快捷按钮。",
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
    HideKeySwitchRow(context, "language", "🌐 语言切换", customStyle)
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    StudioJumpLinkRow(
        title = "长按语言键行为与触发时长",
        subtitle = "当前：长按 ${"%.2f".format(inputSettings.languageMenuHoldSeconds)} 秒${if (inputSettings.languageKeyImePicker) "切系统输入法" else "开语言列表"}；前往「按键与手势」调整",
        onClick = { navigate("${SettingsRoutes.LayoutDisplay}?page=gestures") },
    )
}

@Composable
private fun EnterKeyPanel(context: Context, tick: Int) {
    val navigate = LocalWorkshopNavigate.current
    val enterSends = remember(tick) { SettingsPreferences.isEnterSendsEnabled(context) }
    StudioJumpLinkRow(
        title = "回车键发送与换行行为",
        subtitle = if (enterSends) "当前：点按直接发送，长按换行；前往「按键与手势」调整" else "当前：默认换行；前往「按键与手势」调整",
        onClick = { navigate("${SettingsRoutes.LayoutDisplay}?page=gestures") },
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
    FilterChip(selected = selected, onClick = onClick, label = { Text(label, maxLines = 1) })
}

@Composable
internal fun StudioPanelCard(
    title: String,
    scope: String,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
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
internal fun StudioSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, colors = settingsSwitchColors())
    }
}

@Composable
internal fun StudioSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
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
                    Text(
                        label,
                        modifier = Modifier.padding(horizontal = 2.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = customSkin?.second ?: Color.Unspecified,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (hidden) {
                        Text(
                            "已隐藏",
                            style = MaterialTheme.typography.labelSmall,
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

@Composable
private fun PerKeyGeometryPanel(
    context: Context,
    keyId: String,
    label: String,
    customStyle: KeyCustomStyleConfig,
) {
    if (customStyle.hasAnyOverride && !customStyle.enabled) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("单键自定义当前已暂停", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { KeyCustomStyleStore.save(context, customStyle.copy(enabled = true)) }) { Text("立即恢复") }
        }
    }
    val geo = customStyle.rawGeometryFor(keyId)
    val widthScale = geo?.widthScale ?: 1.0f
    val insetDp = geo?.visualInsetDp ?: 0f
    val cornerDp = geo?.cornerRadiusDp

    StudioSliderRow(
        title = "宽窄比例（同排其他键自动让宽）",
        valueLabel = "${"%.1f".format(widthScale)}x",
        value = widthScale.coerceIn(KeyCustomStyleConfig.MIN_WIDTH_SCALE, KeyCustomStyleConfig.MAX_WIDTH_SCALE),
        valueRange = KeyCustomStyleConfig.MIN_WIDTH_SCALE..KeyCustomStyleConfig.MAX_WIDTH_SCALE,
        steps = 13,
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

    if (geo != null && !geo.isEmpty) {
        TextButton(onClick = {
            KeyCustomStyleStore.save(context, customStyle.clearGeometry(keyId))
        }) { Text("恢复「$label」默认尺寸与圆角") }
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
    if (customStyle.hasAnyOverride && !customStyle.enabled) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("单键自定义当前已暂停", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { KeyCustomStyleStore.save(context, customStyle.copy(enabled = true)) }) { Text("立即恢复") }
        }
    }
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

    val isMergedPair = keyId.length == 2 && keyId.all { it in 'a'..'z' || it == ';' }
    val leftLetterId = if (isMergedPair) keyId[0].toString() else null
    val rightLetterId = if (isMergedPair) keyId[1].toString() else null
    val leftLetterText = leftLetterId?.let { customStyle.skinsFor(isDark)[it]?.textColorArgb }
    val rightLetterText = rightLetterId?.let { customStyle.skinsFor(isDark)[it]?.textColorArgb }
    val hasAnyTextOverride = currentText != null || leftLetterText != null || rightLetterText != null

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = skinColorTarget == 0,
            onClick = { skinColorTarget = 0 },
            label = { Text("按键背景色" + if (currentBg != null || skin?.bgAlpha != null) " *" else "") },
        )
        FilterChip(
            selected = skinColorTarget == 1,
            onClick = { skinColorTarget = 1 },
            label = { Text("按键文字色" + if (hasAnyTextOverride) " *" else "") },
        )
        FilterChip(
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mergedTextPart == 0,
                    onClick = { mergedTextPart = 0 },
                    label = { Text("整键同色" + if (currentText != null) " *" else "") },
                )
                FilterChip(
                    selected = mergedTextPart == 1,
                    onClick = { mergedTextPart = 1 },
                    label = { Text("左字母 $leftChar" + if (leftLetterText != null) " *" else "") },
                )
                FilterChip(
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
