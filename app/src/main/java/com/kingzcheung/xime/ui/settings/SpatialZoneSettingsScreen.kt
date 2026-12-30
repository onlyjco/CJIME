package com.kingzcheung.xime.ui.settings

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import com.kingzcheung.xime.ui.keyboard.LocalUnifiedKeyOverlayHost
import com.kingzcheung.xime.ui.keyboard.UnifiedKeyOverlayHost
import com.kingzcheung.xime.ui.keyboard.drawKeyCapSkinImage
import com.kingzcheung.xime.ui.keyboard.registerUnifiedKeyOverlayHost
import com.kingzcheung.xime.settings.FrostedGlassConfig
import com.kingzcheung.xime.ui.theme.keyboardBackground
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material.icons.twotone.TouchApp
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
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.CustomKeyboardLayouts
import com.kingzcheung.xime.settings.InputProfiles
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.KeyCustomStyleStore
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.LayoutKind
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.SkinExportOptions
import com.kingzcheung.xime.settings.SkinImportOptions
import com.kingzcheung.xime.settings.SkinImportPreview
import com.kingzcheung.xime.settings.StudioSkinImageManager
import com.kingzcheung.xime.settings.StudioSkinPackageManager
import com.kingzcheung.xime.settings.LocalKeyCustomStyleConfig
import com.kingzcheung.xime.settings.LocalKeyCustomStyleDark
import com.kingzcheung.xime.settings.rememberKeyCustomStyleConfig
import com.kingzcheung.xime.settings.rememberStudioSkinImage
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.ui.keyboard.CursorGestureMode
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.NUMBER_ROW_HEIGHT_WEIGHT
import com.kingzcheung.xime.ui.keyboard.ShiftKeyIcons
import com.kingzcheung.xime.ui.keyboard.SideSymbolTarget
import com.kingzcheung.xime.ui.keyboard.SpaceHoldAction
import com.kingzcheung.xime.ui.keyboard.SymbolInputMode
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.rememberSwipeHintsEnabled
import com.kingzcheung.xime.ui.theme.KeyboardColorScheme
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.LocalMaterialPalette
import com.kingzcheung.xime.ui.theme.MaterialPalette
import com.kingzcheung.xime.ui.theme.VisualStyle
import com.kingzcheung.xime.ui.theme.keyCapShape
import com.kingzcheung.xime.ui.theme.keyDividerColor
import com.kingzcheung.xime.ui.theme.keyDividerFrame
import com.kingzcheung.xime.ui.theme.visualEnvironment
import com.kingzcheung.xime.ui.theme.visualMaterial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 空间直觉设置的四大视觉显示块：
 * 用户打开设置首页直接看到实时键盘预览，点哪块区域进入哪块区域的专属二级页。
 */
internal enum class SettingsZone(val key: String, val title: String) {
    PREEDIT("preedit", "编码显示区"),
    CANDIDATE("candidate", "候选栏与工具栏"),
    KEYBOARD("keyboard", "主键盘按键区"),
    BOTTOM_LIFT("bottom_lift", "底部留白与快捷栏");

    companion object {
        fun fromKey(key: String?): SettingsZone = entries.firstOrNull { it.key == key } ?: KEYBOARD
    }
}

internal enum class KeyboardFormChip(val label: String) {
    QWERTY("26键"),
    T9("9键"),
    FOURTEEN("14键"),
    CUSTOM("自定义布局"),
    NUMBER("数字"),
    STROKE("笔画"),
    SYMBOL("符号"),
    HANDWRITING("手写"),
}

private fun detectActiveExtraSection(context: Context): String? {
    val schemaId = SettingsPreferences.getCurrentSchema(context)
    if (CustomKeyboardLayouts.isCustom(schemaId)) return null
    val sec = KeysConfigHelper.mergedSectionForSchema(schemaId) ?: return null
    if (sec == com.kingzcheung.xime.settings.InputLayout.MERGED14.id || sec in com.kingzcheung.xime.settings.LetterLayouts.sectionLayoutIds) {
        return null
    }
    return sec
}

internal fun detectActiveFormChip(context: Context): KeyboardFormChip {
    val schemaId = SettingsPreferences.getCurrentSchema(context)
    if (CustomKeyboardLayouts.isCustom(schemaId)) return KeyboardFormChip.CUSTOM
    val profile = InputProfiles.current(schemaId)
    return when (profile.layout.kind) {
        LayoutKind.T9 -> KeyboardFormChip.T9
        LayoutKind.MERGED -> KeyboardFormChip.FOURTEEN
        LayoutKind.STROKE_KEYPAD -> KeyboardFormChip.STROKE
        LayoutKind.NUMBER -> KeyboardFormChip.NUMBER
        LayoutKind.HANDWRITING -> KeyboardFormChip.HANDWRITING
        else -> KeyboardFormChip.QWERTY
    }
}

/* ========================================================================== */
/* 首页交互式键盘总览画布：四个真实分区显示块，点击直达对应二级页                 */
/* ========================================================================== */

@Composable
internal fun SpatialHomeKeyboardCanvas(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    onOpenZone: (SettingsZone) -> Unit,
) {
    val themeId = remember(tick) { SettingsPreferences.getKeyboardTheme(context) }
    val darkMode = remember(tick) { SettingsPreferences.getDarkMode(context) }
    val systemDark = isSystemInDarkTheme()
    val isDark = when (darkMode) {
        0 -> false
        1 -> true
        else -> systemDark
    }
    val scheme = remember(themeId, tick) { KeyboardThemes.getThemeById(themeId) }
    val activeForm = remember(tick) { detectActiveFormChip(context) }

    LaunchedEffect(customStyle.isActive, customStyle.typography) {
        val t = customStyle.activeTypography()
        AppFonts.setStudioFontOverride(
            keyFontFile = t.resolvedKeyFont(),
            candidateFontFile = t.resolvedCandidateFont(),
            commentFontFile = t.resolvedCommentFont(),
        )
    }

    val rawColors = resolveCanvasColors(scheme, isDark, customStyle, inputSettings)
    val homeCardBg = MaterialTheme.colorScheme.surfaceContainerLow
    val homeBarBg = MaterialTheme.colorScheme.surfaceContainer
    fun syncHomeBlack(c: Color, fallback: Color): Color =
        if (isDark && c.alpha > 0.5f && c.luminance() < 0.015f) fallback else c
    val colors = rawColors.copy(
        kbBg = syncHomeBlack(rawColors.kbBg, homeCardBg),
        candBg = syncHomeBlack(rawColors.candBg, homeBarBg),
        preeditBg = syncHomeBlack(rawColors.preeditBg, homeBarBg),
        bottomBg = syncHomeBlack(rawColors.bottomBg, homeBarBg),
    )
    val previewBgFile = remember(tick, isDark) {
        com.kingzcheung.xime.ui.theme.CustomImageTheme.activeDisplayFile(context, isDark)
    }
    val previewBgImg = rememberUnifiedBgFileBitmap(previewBgFile)
    val previewBgVeil = remember(tick, isDark) {
        com.kingzcheung.xime.ui.theme.CustomImageTheme.activeDisplayVeil(context, isDark)
    }
    val previewUnifiedImg = rememberStudioSkinImage(customStyle.resolveUnifiedKeyOverlayFile(isDark))
    val previewUnifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()
    val keyCorner = customStyle.resolveCornerRadius(null, 7.dp).coerceAtMost(14.dp)
    val typo = customStyle.activeTypography()
    val keyFont = AppFonts.keyFontFamily
    val candFont = AppFonts.candidateFontFamily
    val keyWeight = typo.keyWeightOr(FontWeight.Normal)

    val homeZoneBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
    val homeSampleTextStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = 11.sp,
        lineHeight = 13.sp,
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
    )

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // 1. 编码显示区热块（高度与文字规格统一对齐底栏留白标准）
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                Surface(
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .clickable { onOpenZone(SettingsZone.PREEDIT) },
                    shape = RoundedCornerShape(8.dp),
                    color = colors.preeditBg,
                    border = homeZoneBorder,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = when {
                                !inputSettings.showPreeditPreview -> "编码隐藏"
                                inputSettings.inputTextLocation == SettingsPreferences.INPUT_TEXT_INPUT_BOX -> "ming'tian（输入框）"
                                else -> "ming'tian"
                            },
                            style = homeSampleTextStyle.copy(
                                fontFamily = candFont,
                                fontWeight = typo.preeditWeightOr(FontWeight.Medium),
                            ),
                            color = colors.preeditText,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        ZoneMiniHintBadge("编码")
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.TwoTone.TouchApp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = "点对应部位设置",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        // 整块键盘画布容器（微缩键盘预览局部锁 1.0f，与实际键盘窗口一致，E-36）
        val homePalette = customStyle.paletteFor(isDark)
        val homeUsesSchemeBg = homePalette.keyboardBgArgb == null && previewBgImg == null && scheme.keyboardBackground != null
        val homeCandTransparent = homePalette.candidateBarBgArgb == null && (previewBgImg != null || homeUsesSchemeBg)
        CompositionLocalProvider(
            LocalDensity provides androidx.compose.ui.unit.Density(
                density = LocalDensity.current.density,
                fontScale = 1.0f,
            ),
        ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.kbBg,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)),
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (homeUsesSchemeBg) {
                            Modifier.keyboardBackground(
                                scheme.keyboardBackground,
                                isDark,
                                colors.kbBg,
                                frostedGlass = FrostedGlassConfig(enabled = false),
                            )
                        } else Modifier,
                    ),
            ) {
                if (previewBgImg != null) {
                    Image(
                        bitmap = previewBgImg,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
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
                    modifier = Modifier.padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // 2. 候选栏与工具栏热块（高度与文字规格统一对齐底栏留白标准，并确保浅/深底色下清晰可读）
                    fun contrastRatio(a: Color, b: Color): Float {
                        val l1 = maxOf(a.luminance(), b.luminance())
                        val l2 = minOf(a.luminance(), b.luminance())
                        return (l1 + 0.05f) / (l2 + 0.05f)
                    }
                    val homeCandSurfaceBg = when {
                        homeCandTransparent && previewBgImg != null -> Color.Transparent
                        homeCandTransparent && contrastRatio(colors.candSelectedText, colors.kbBg) >= 3.0f -> Color.Transparent
                        colors.candBg.alpha < 0.25f -> homeBarBg
                        else -> colors.candBg
                    }
                    val candContrastRef = if (homeCandSurfaceBg == Color.Transparent) {
                        if (previewBgImg != null && previewBgVeil > 0.001f) {
                            if (isDark) Color.Black else Color.White
                        } else {
                            colors.kbBg
                        }
                    } else {
                        homeCandSurfaceBg
                    }
                    val readableCandSelected = if (contrastRatio(colors.candSelectedText, candContrastRef) >= 3.0f) {
                        colors.candSelectedText
                    } else if (candContrastRef.luminance() > 0.45f) {
                        Color(0xFF1C1C1E)
                    } else {
                        Color(0xFFF5F5F7)
                    }
                    val readableCandNormal = if (contrastRatio(colors.candText, candContrastRef) >= 3.0f) {
                        colors.candText
                    } else if (candContrastRef.luminance() > 0.45f) {
                        Color(0xFF48484A)
                    } else {
                        Color(0xFFD0D0D4)
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 32.dp)
                            .clickable { onOpenZone(SettingsZone.CANDIDATE) },
                        shape = RoundedCornerShape(8.dp),
                        color = homeCandSurfaceBg,
                        border = homeZoneBorder,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "明天",
                                color = readableCandSelected,
                                fontWeight = typo.candidateWeightOr(FontWeight.SemiBold, isSelected = true),
                                fontFamily = candFont,
                                style = homeSampleTextStyle,
                                maxLines = 1,
                            )
                            Text(
                                "明天下午",
                                color = readableCandNormal,
                                fontWeight = typo.candidateWeightOr(FontWeight.Normal, isSelected = false),
                                fontFamily = candFont,
                                style = homeSampleTextStyle,
                                maxLines = 1,
                            )
                            Text(
                                "明天见",
                                color = readableCandNormal,
                                fontWeight = typo.candidateWeightOr(FontWeight.Normal, isSelected = false),
                                fontFamily = candFont,
                                style = homeSampleTextStyle,
                                maxLines = 1,
                            )
                            Spacer(Modifier.weight(1f))
                            ZoneMiniHintBadge("候选/工具栏")
                        }
                    }

                    // 3. 主键盘按键区热块（自动匹配当前键盘形态，锁定恒定高度防止切换无框/分割框抽动，并同步材质效果）
                    val homeKeyShape = remember(tick) { SettingsPreferences.getKeyShape(context) }
                    val homeVisualStyle = remember(tick) { SettingsPreferences.getVisualStyle(context) }
                    CompositionLocalProvider(LocalMaterialPalette provides MaterialPalette(colors.kbBg, colors.candSelectedText)) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenZone(SettingsZone.KEYBOARD) },
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Transparent,
                            border = homeZoneBorder,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .visualEnvironment(homeVisualStyle)
                                    .padding(4.dp),
                            ) {
                                val previewTypo = if (activeForm == KeyboardFormChip.T9 || activeForm == KeyboardFormChip.STROKE) {
                                    typo.forNineGrid()
                                } else typo
                                PreviewKeyRowsForForm(
                                    form = activeForm,
                                    colors = colors,
                                    inputSettings = inputSettings,
                                    customStyle = customStyle,
                                    keyShape = homeKeyShape,
                                    visualStyle = homeVisualStyle,
                                    isDark = isDark,
                                    keyCorner = keyCorner,
                                    keyWeight = previewTypo.keyWeightOr(FontWeight.Normal),
                                    keyFont = keyFont,
                                    keyTextScale = previewTypo.keyTextScale ?: 1f,
                                    unifiedOverlayImg = previewUnifiedImg,
                                    unifiedOverlayAlpha = previewUnifiedAlpha,
                                    tick = tick,
                                )
                                Box(Modifier.align(Alignment.Center)) {
                                    ZoneMiniHintBadge("主键盘设置")
                                }
                            }
                        }
                    }

                    // 4. 底部留白与快捷栏热块（标准基准：32dp 高度 + 11sp 文字 + 20dp 统一内嵌胶囊）
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 32.dp)
                            .clickable { onOpenZone(SettingsZone.BOTTOM_LIFT) },
                        shape = RoundedCornerShape(8.dp),
                        color = colors.bottomBg,
                        border = homeZoneBorder,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (inputSettings.bottomLiftActions) inputSettings.bottomLiftLeftAction.label else " ",
                                color = colors.keyText.copy(alpha = 0.8f),
                                style = homeSampleTextStyle,
                                maxLines = 1,
                            )
                            Spacer(Modifier.weight(1f))
                            ZoneMiniHintBadge("底栏留白")
                            Spacer(Modifier.weight(1f))
                            Text(
                                if (inputSettings.bottomLiftActions) inputSettings.bottomLiftRightAction.label else " ",
                                color = colors.keyText.copy(alpha = 0.8f),
                                style = homeSampleTextStyle,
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

@Composable
private fun ZoneMiniHintBadge(label: String) {
    Surface(
        modifier = Modifier.heightIn(min = 20.dp),
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 7.dp, end = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
                    platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                ),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                softWrap = false,
                maxLines = 1,
            )
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

/* ========================================================================== */
/* 四大区域专属二级页：顶部局部预览 + 区域专属横向一级大类标签 + 底部试打栏       */
/* ========================================================================== */

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SpatialZoneSettingsScreen(
    zone: SettingsZone,
    initialTabKey: String? = null,
    onBack: () -> Unit,
    onThemeChanged: () -> Unit = {},
    onNavigate: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val inputSettings = rememberKeyboardInputPreferences()
    val customStyle = rememberKeyCustomStyleConfig()
    val hints = rememberSwipeHintsEnabled()
    val studioScope = rememberCoroutineScope()
    var prefRev by remember { mutableIntStateOf(0) }
    val systemDark = isSystemInDarkTheme()
    val darkMode = remember(prefRev) { SettingsPreferences.getDarkMode(context) }
    val effectiveDark = when (darkMode) {
        0 -> false
        1 -> true
        else -> systemDark
    }
    val themeId = remember(prefRev) { SettingsPreferences.getKeyboardTheme(context) }
    val scheme = remember(themeId, prefRev) { KeyboardThemes.getThemeById(themeId) }

    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> prefRev++ }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val zoneTabs = remember(zone) {
        when (zone) {
            SettingsZone.PREEDIT -> listOf("display" to "显示")
            SettingsZone.CANDIDATE -> listOf("display" to "候选显示", "smart" to "联想与纠错", "toolbar" to "工具栏")
            SettingsZone.KEYBOARD -> listOf(
                "skin" to "外观",
                "keys" to "布局",
                "size" to "尺寸",
                "function" to "功能",
                "sound" to "音震光效",
            )
            SettingsZone.BOTTOM_LIFT -> listOf("lift" to "留白与快捷按钮", "gesture" to "留白手势")
        }
    }
    val primaryTabKey = initialTabKey?.substringBefore(':')
    val initialSubTabKey = initialTabKey?.substringAfter(':', "")?.ifEmpty { null }
    val defaultTabIdx = remember(zone, primaryTabKey) {
        zoneTabs.indexOfFirst { it.first == primaryTabKey }.takeIf { it >= 0 } ?: 0
    }
    var activeTabIdx by rememberSaveable(zone.key, initialTabKey) { mutableIntStateOf(defaultTabIdx) }
    var activeSubTabKey by rememberSaveable(zone.key, initialTabKey) { mutableStateOf(initialSubTabKey) }
    var previewExpanded by rememberSaveable(zone.key) { mutableStateOf(true) }
    var preeditPreviewDarkOverride by remember(effectiveDark) { mutableStateOf<Boolean?>(null) }
    var keysPreviewDarkOverride by remember(effectiveDark, customStyle.shareLightDarkSkin) { mutableStateOf<Boolean?>(null) }
    val contentScrollState = rememberScrollState()
    var jumpToken by remember { mutableIntStateOf(0) }
    LaunchedEffect(activeTabIdx) {
        if (SettingsSearchFocus.request == null && contentScrollState.value != 0) {
            contentScrollState.scrollTo(0)
        }
    }
    val resetScrollToTop: () -> Unit = {
        studioScope.launch {
            if (SettingsSearchFocus.request == null && contentScrollState.value != 0) {
                contentScrollState.scrollTo(0)
            }
        }
    }
    var exportDialogOpen by remember { mutableStateOf(false) }
    var pendingExportOptions by remember { mutableStateOf(SkinExportOptions()) }
    var importPreview by remember { mutableStateOf<SkinImportPreview?>(null) }
    var skinIoBusy by remember { mutableStateOf(false) }

    val exportZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        skinIoBusy = true
        studioScope.launch {
            val res = withContext(Dispatchers.IO) {
                StudioSkinPackageManager.exportToUri(context, uri, customStyle, pendingExportOptions)
            }
            skinIoBusy = false
            res.onSuccess { stats ->
                val parts = buildList {
                    if (stats.imageCount > 0) add("${stats.imageCount} 张贴图")
                    if (stats.fontCount > 0) add("${stats.fontCount} 个字体")
                    if (stats.layoutCount > 0) add("${stats.layoutCount} 个自定义布局")
                }
                val detail = if (parts.isEmpty()) "" else "（含 ${parts.joinToString("，")}）"
                android.widget.Toast.makeText(context, "已导出配置包$detail", android.widget.Toast.LENGTH_LONG).show()
            }.onFailure { err ->
                android.widget.Toast.makeText(context, err.message ?: "导出配置包失败", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    val importZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        skinIoBusy = true
        studioScope.launch {
            val res = withContext(Dispatchers.IO) { StudioSkinPackageManager.inspectUri(context, uri) }
            skinIoBusy = false
            res.onSuccess { preview ->
                StudioSkinPackageManager.discardPreview(importPreview)
                importPreview = preview
            }.onFailure { err ->
                android.widget.Toast.makeText(context, err.message ?: "解析配置包失败", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    fun launchImportPicker() {
        importZipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
    }

    if (exportDialogOpen) {
        ZonePackageExportDialog(
            context = context,
            customStyle = customStyle,
            prefRev = prefRev,
            busy = skinIoBusy,
            onDismiss = { exportDialogOpen = false },
            onShare = { opts ->
                exportDialogOpen = false
                skinIoBusy = true
                studioScope.launch {
                    val res = withContext(Dispatchers.IO) { StudioSkinPackageManager.exportForShare(context, customStyle, opts) }
                    skinIoBusy = false
                    res.onSuccess { (shareUri, _) ->
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/zip"
                            putExtra(Intent.EXTRA_STREAM, shareUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { context.startActivity(Intent.createChooser(intent, "分享自定义配置包")) }
                    }.onFailure { err ->
                        android.widget.Toast.makeText(context, err.message ?: "生成分享包失败", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            },
            onSaveFile = { opts ->
                pendingExportOptions = opts
                exportDialogOpen = false
                exportZipLauncher.launch(StudioSkinPackageManager.suggestedFileName(opts.skinName))
            },
        )
    }

    val activeImport = importPreview
    if (activeImport != null) {
        ZonePackageImportDialog(
            preview = activeImport,
            busy = skinIoBusy,
            onDismiss = {
                StudioSkinPackageManager.discardPreview(activeImport)
                importPreview = null
            },
            onConfirm = { opts ->
                skinIoBusy = true
                studioScope.launch {
                    val res = withContext(Dispatchers.IO) {
                        StudioSkinPackageManager.applyImportedPackageDetailed(context, activeImport, opts)
                    }
                    skinIoBusy = false
                    importPreview = null
                    res.onSuccess { applied ->
                        prefRev++
                        onThemeChanged()
                        val layoutHint = if (applied.importedLayoutNames.isNotEmpty()) {
                            "，已导入布局：${applied.importedLayoutNames.joinToString("、")}"
                        } else ""
                        val backupHint = if (applied.backupSlotName != null) "，已备份原皮肤" else ""
                        android.widget.Toast.makeText(context, "已导入「${activeImport.skinName}」$layoutHint$backupHint", android.widget.Toast.LENGTH_LONG).show()
                    }.onFailure { err ->
                        android.widget.Toast.makeText(context, err.message ?: "套用配置包失败", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            },
        )
    }

    val currentTabKey = zoneTabs.getOrNull(activeTabIdx)?.first ?: zoneTabs.first().first
    val hideTopPreview = zone == SettingsZone.KEYBOARD && currentTabKey == "keys"
    val previewExample = when (zone) {
        SettingsZone.CANDIDATE, SettingsZone.PREEDIT -> com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Example.Candidates
        else -> com.kingzcheung.xime.keyboard.KeyboardPanelLaunch.Example.Keyboard
    }

    val parentJump = LocalSettingsJump.current
    val zoneJump: (SettingsSearchEntry) -> Unit = { target ->
        val prefix = "zone/${zone.key}"
        if (target.target == prefix || target.target.startsWith("$prefix?")) {
            val tabSpec = target.target.substringAfter("tab=", "")
            val targetPrimary = tabSpec.substringBefore(':').ifEmpty { null }
            val targetSub = tabSpec.substringAfter(':', "").ifEmpty { null }
            val idx = targetPrimary?.let { key -> zoneTabs.indexOfFirst { it.first == key } } ?: -1
            if (idx >= 0) activeTabIdx = idx
            activeSubTabKey = targetSub
            jumpToken++
            SettingsSearchFocus.open(target)
        } else {
            parentJump?.invoke(target)
        }
    }

    CompositionLocalProvider(
        LocalWorkshopNavigate provides onNavigate,
        LocalSettingsJump provides zoneJump,
        LocalZoneSwitchTab provides { targetKey, highlightAnchor ->
            val idx = zoneTabs.indexOfFirst { it.first == targetKey }
            if (idx >= 0) {
                activeTabIdx = idx
                activeSubTabKey = null
                if (highlightAnchor != null) {
                    jumpToken++
                    SettingsSearchFocus.open(
                        SettingsSearchEntry(
                            title = highlightAnchor,
                            path = "",
                            target = SettingsRoutes.zone(zone.key, targetKey),
                            anchor = highlightAnchor,
                        ),
                    )
                } else {
                    resetScrollToTop()
                }
            }
        },
    ) {
        KeyboardSettingsScaffold(
            title = zone.title,
            onBack = onBack,
            preview = true,
            example = previewExample,
            actions = {
                if (!hideTopPreview) {
                    TextButton(onClick = { previewExpanded = !previewExpanded }) {
                        Text(if (previewExpanded) "收起预览" else "展开预览")
                    }
                }
            },
        ) { contentMod ->
            Column(modifier = contentMod) {
                // 区域专属局部预览（只画和当前区域相关的部分，省空间！）
                if (!hideTopPreview && previewExpanded) {
                    val topPreviewDark = when {
                        zone == SettingsZone.PREEDIT && currentTabKey == "display" ->
                            preeditPreviewDarkOverride ?: effectiveDark
                        zone == SettingsZone.KEYBOARD && currentTabKey == "keys" && !customStyle.shareLightDarkSkin ->
                            keysPreviewDarkOverride ?: effectiveDark
                        else -> effectiveDark
                    }
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        ZoneLocalPreviewStrip(
                            zone = zone,
                            context = context,
                            tick = prefRev,
                            scheme = scheme,
                            isDark = topPreviewDark,
                            inputSettings = inputSettings,
                            customStyle = customStyle,
                        )
                    }
                }

                // 区域专属横向一级大类标签（强调色文字 + 强调色指示条，与二级标签的柔和白边拉开层级）
                if (zoneTabs.size >= 5) {
                    PrimaryScrollableTabRow(
                        selectedTabIndex = activeTabIdx,
                        edgePadding = 12.dp,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.primary,
                        indicator = {
                            TabRowDefaults.PrimaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(activeTabIdx, matchContentSize = true),
                                color = MaterialTheme.colorScheme.primary,
                                height = 3.dp,
                            )
                        },
                    ) {
                        zoneTabs.forEachIndexed { idx, (_, label) ->
                            val selected = activeTabIdx == idx
                            Tab(
                                selected = selected,
                                onClick = {
                                    activeTabIdx = idx
                                    resetScrollToTop()
                                },
                                selectedContentColor = MaterialTheme.colorScheme.primary,
                                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                text = {
                                    Text(
                                        label,
                                        maxLines = 1,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    )
                                },
                            )
                        }
                    }
                } else {
                    PrimaryTabRow(
                        selectedTabIndex = activeTabIdx,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.primary,
                        indicator = {
                            TabRowDefaults.PrimaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(activeTabIdx, matchContentSize = true),
                                color = MaterialTheme.colorScheme.primary,
                                height = 3.dp,
                            )
                        },
                    ) {
                        zoneTabs.forEachIndexed { idx, (_, label) ->
                            val selected = activeTabIdx == idx
                            Tab(
                                selected = selected,
                                onClick = {
                                    activeTabIdx = idx
                                    resetScrollToTop()
                                },
                                selectedContentColor = MaterialTheme.colorScheme.primary,
                                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                text = {
                                    Text(
                                        label,
                                        maxLines = 1,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    )
                                },
                            )
                        }
                    }
                }

                // 下方主编辑区（settingsVerticalScroll 内部已含预览键盘底距，无需重复加 bottomInset）
                val tick = prefRev
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .settingsVerticalScroll(contentScrollState)
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (zone) {
                        SettingsZone.PREEDIT -> PreeditZoneBody(
                            context = context,
                            tick = tick,
                            inputSettings = inputSettings,
                            scheme = scheme,
                            isDark = effectiveDark,
                            customStyle = customStyle,
                            onEditDarkChange = { preeditPreviewDarkOverride = it },
                        )
                        SettingsZone.CANDIDATE -> CandidateZoneBody(
                            tabKey = currentTabKey,
                            context = context,
                            tick = tick,
                            inputSettings = inputSettings,
                            scheme = scheme,
                            isDark = effectiveDark,
                            customStyle = customStyle,
                            onNavigate = onNavigate,
                        )
                        SettingsZone.KEYBOARD -> KeyboardZoneBody(
                            tabKey = currentTabKey,
                            subTabKey = activeSubTabKey,
                            context = context,
                            tick = tick,
                            themeId = themeId,
                            darkMode = darkMode,
                            isDark = if (currentTabKey == "keys" && !customStyle.shareLightDarkSkin) {
                                keysPreviewDarkOverride ?: effectiveDark
                            } else {
                                effectiveDark
                            },
                            scheme = scheme,
                            inputSettings = inputSettings,
                            customStyle = customStyle,
                            hintsUp = hints.up,
                            hintsDown = hints.down,
                            onThemeChanged = onThemeChanged,
                            onEditKeysDarkChange = { keysPreviewDarkOverride = it },
                            onExportSkin = { exportDialogOpen = true },
                            onImportSkin = ::launchImportPicker,
                            onNavigate = onNavigate,
                            onOpenSingleKeySound = {
                                SettingsSearchFocus.open(
                                    SettingsSearchEntry(
                                        "单键音效",
                                        "",
                                        SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "keys"),
                                        anchor = "单键音效",
                                    ),
                                )
                                val keysIdx = zoneTabs.indexOfFirst { it.first == "keys" }
                                if (keysIdx >= 0) {
                                    activeTabIdx = keysIdx
                                }
                            },
                            onResetScroll = resetScrollToTop,
                            jumpToken = jumpToken,
                        )
                        SettingsZone.BOTTOM_LIFT -> BottomLiftZoneBody(
                            tabKey = currentTabKey,
                            context = context,
                            tick = tick,
                            inputSettings = inputSettings,
                            scheme = scheme,
                            isDark = effectiveDark,
                            customStyle = customStyle,
                        )
                    }
                }
            }
        }
    }
}

/* ========================================================================== */
/* 四大区域内容体                                                              */
/* ========================================================================== */

@Composable
private fun PreeditZoneBody(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
    onEditDarkChange: (Boolean) -> Unit = {},
) {
    StudioPanelCard(title = "编码位置与形态", scope = "控制编码是否显示、显示位置、形态切换及悬浮位置锁定", searchKeys = listOf("拼音显示")) {
        PreeditDisplayLocationPanel(
            context = context,
            tick = tick,
            inputSettings = inputSettings,
        )
    }
    if (inputSettings.showPreeditPreview && inputSettings.inputTextLocation == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR) {
        StudioPanelCard(title = "编码外观样式", scope = "随当前所选形态联动，自定义对齐、尺寸、字体、配色与背景图") {
            PreeditAppearancePanel(context, inputSettings, scheme, isDark, customStyle, onEditDarkChange)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CandidateZoneBody(
    tabKey: String,
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
    onNavigate: (String) -> Unit,
) {
    when (tabKey) {
        "display" -> {
            StudioPanelCard(title = "候选栏排布与显示", scope = "候选字号、每页个数、行距、注释与取消按钮", searchKeys = listOf("候选词")) {
                CandidateSettingsPanel(context, tick, scheme, isDark, customStyle)
            }
        }
        "smart" -> {
            val predictionOn = remember(tick) { SettingsPreferences.isSmartPredictionEnabled(context) }
            val deleteSkipAssoc = remember(tick) { SettingsPreferences.isDeleteSkipsAssociation(context) }
            val spaceCommitAssoc = remember(tick) { SettingsPreferences.isSpaceCommitAssociationEnabled(context) }
            val restoreAssoc = remember(tick) { SettingsPreferences.isRestorePreviousAssociationsEnabled(context) }
            val singleAssoc = remember(tick) { SettingsPreferences.isSingleAssociationMode(context) }
            val deleteRecovery = remember(tick) { SettingsPreferences.isDeleteRecovery(context) }
            StudioPanelCard(
                title = "智能联想",
                scope = "选词上屏后自动预测下一词，关闭时下方联想行为一并停用",
                searchKeys = listOf("智能联想", "联想行为"),
            ) {
                StudioSwitchRow(
                    "启用智能联想",
                    "选词上屏后在候选栏推荐后续衔接词；英文直接输入时补全单词",
                    predictionOn,
                    searchAliases = listOf("智能词组联想"),
                ) {
                    SettingsPreferences.setSmartPredictionEnabled(context, it)
                }
                if (predictionOn) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    StudioSwitchRow(
                        "有联想时退格直接删字",
                        "按退格直接删除前字，不先收起联想",
                        deleteSkipAssoc,
                        searchAliases = listOf("退格直接删字"),
                    ) {
                        SettingsPreferences.setDeleteSkipsAssociation(context, it)
                    }
                    StudioSwitchRow(
                        "空格上屏联想候选",
                        "候选栏显示联想词时，按空格上屏第一个联想词",
                        spaceCommitAssoc,
                    ) {
                        SettingsPreferences.setSpaceCommitAssociationEnabled(context, it)
                    }
                    StudioSwitchRow(
                        "删空字符后恢复联想",
                        "联想出现后继续输入，删空新输入的字符时恢复之前的联想",
                        restoreAssoc,
                    ) {
                        SettingsPreferences.setRestorePreviousAssociationsEnabled(context, it)
                    }
                    Text("联想方式", style = MaterialTheme.typography.labelLarge)
                    ScrollableRowWithHint {
                        SettingsChoiceChip(
                            selected = !singleAssoc,
                            onClick = { SettingsPreferences.setAssociationSingleMode(context, false) },
                            label = { Text("连续联想", maxLines = 1) },
                            modifier = Modifier.settingsSearchAnchor("连续联想", bleed = 4.dp, bleedVertical = 2.dp),
                        )
                        SettingsChoiceChip(
                            selected = singleAssoc,
                            onClick = { SettingsPreferences.setAssociationSingleMode(context, true) },
                            label = { Text("单次联想", maxLines = 1) },
                            modifier = Modifier.settingsSearchAnchor("单次联想", bleed = 4.dp, bleedVertical = 2.dp),
                        )
                    }
                }
            }
            StudioPanelCard(title = "候选纠错与编辑", scope = "独立生效，不依赖智能联想开关") {
                StudioSwitchRow(
                    "删字后给出同音字",
                    "删除刚上屏的字时在候选栏提供同音替换",
                    deleteRecovery,
                    searchAliases = listOf("删字后给同音字"),
                ) {
                    SettingsPreferences.setDeleteRecovery(context, it)
                }
                StudioSwitchRow(
                    "候选首词划选改错",
                    "打字还没上屏时，在候选栏第一个词或句上左右划选，可选中其中打错的字单独重打；如果横滑候选栏时容易误触，可以关闭",
                    inputSettings.sentencePartialEditEnabled,
                    searchAliases = listOf("首候选拖动局部修改", "长句首词划选改错"),
                ) {
                    KeyboardInputPreferences.update(context) { copy(sentencePartialEditEnabled = it) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                StudioJumpLinkRow(
                    title = "无痕、词频学习与短语候选",
                    subtitle = "管理无痕模式、锁定词序、个人学习数据与数字/英文出短语",
                    onClick = { onNavigate(SettingsRoutes.SmartPrediction) },
                )
            }
        }
        else -> {
            val activeIds = remember(tick) { SettingsPreferences.getToolbarButtons(context) }
            val activeSet = remember(activeIds) { activeIds.toSet() }
            val candidates = remember {
                com.kingzcheung.xime.keyboard.ToolbarButton.CUSTOMIZABLE
                    .filter { it != com.kingzcheung.xime.keyboard.ToolbarButton.CAPTION }
            }
            StudioPanelCard(title = "顶部工具栏快捷按钮", scope = "勾选显示在键盘顶部工具栏；未勾选的仍可在左上角菜单卡片中找到") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    candidates.forEach { btn ->
                        val selected = btn.id in activeSet
                        SettingsChoiceChip(
                            selected = selected,
                            onClick = {
                                val next = if (selected) {
                                    activeIds.filterNot { it == btn.id }
                                } else {
                                    activeIds + btn.id
                                }
                                if (next.isNotEmpty()) {
                                    SettingsPreferences.setToolbarButtons(context, next)
                                }
                            },
                            label = { Text(btn.label, style = MaterialTheme.typography.labelMedium) },
                            leadingIcon = {
                                Icon(
                                    imageVector = btn.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "点键盘左上角 […] 按钮打开菜单，再点右上角编辑图标可自由拖拽排序（工具栏与菜单之间互移）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            SettingsPreferences.setToolbarButtons(
                                context,
                                com.kingzcheung.xime.keyboard.ToolbarButton.DEFAULT_VISIBLE.map { it.id },
                            )
                        },
                    ) {
                        Text("恢复默认", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyboardZoneBody(
    tabKey: String,
    subTabKey: String?,
    context: Context,
    tick: Int,
    themeId: String,
    darkMode: Int,
    isDark: Boolean,
    scheme: KeyboardColorScheme,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    hintsUp: Boolean,
    hintsDown: Boolean,
    onThemeChanged: () -> Unit,
    onEditKeysDarkChange: (Boolean) -> Unit = {},
    onExportSkin: () -> Unit,
    onImportSkin: () -> Unit,
    onNavigate: (String) -> Unit,
    onOpenSingleKeySound: () -> Unit = {},
    onResetScroll: () -> Unit = {},
    jumpToken: Int = 0,
) {
    when (tabKey) {
        "function" -> KeyboardFunctionTabBody(
            context = context,
            tick = tick,
            inputSettings = inputSettings,
            initialSubKey = subTabKey,
            onNavigate = onNavigate,
            onResetScroll = onResetScroll,
            jumpToken = jumpToken,
        )
        "size" -> {
            StudioPanelCard(title = "整盘尺寸与边框", scope = "竖屏高度、各排高度比例、宽按键、悬浮锁定与分体设置", searchKeys = listOf("键盘尺寸与位置")) {
                FrameAndSizePanel(context, tick, inputSettings, customStyle)
            }
        }
        "skin" -> {
            val defaultSkinSub = when (subTabKey) {
                "color" -> 1
                "image" -> 2
                "font" -> 3
                "theme" -> 0
                else -> 0
            }
            var skinSub by rememberSaveable(subTabKey) { mutableIntStateOf(defaultSkinSub) }
            ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
                listOf(0 to "主题材质", 1 to "自由调色", 2 to "贴图配置", 3 to "字体显示").forEach { (idx, label) ->
                    SettingsChoiceChip(selected = skinSub == idx, onClick = { skinSub = idx; onResetScroll() }, label = label)
                }
            }
            when (skinSub) {
                1 -> StudioPanelCard(title = "全自由调色板", scope = "逐区域调节背景、键帽、候选与强调色") {
                    StudioFullColorPalettePanel(context, scheme, isDark, customStyle)
                }
                2 -> StudioPanelCard(title = "背景图、键帽贴图与配置包", scope = "支持主题皮肤保存位、可视化预览与自定义布局一键导出/导入", searchKeys = listOf("背景图片")) {
                    StudioSkinImagesPanel(context, isDark, customStyle, onExportSkin, onImportSkin, onAppliedSlot = onThemeChanged)
                }
                3 -> StudioPanelCard(title = "字体库、键帽文字与 Emoji 大小", scope = "自定义字体导入分配、键帽主副字、角标与 Emoji 大小", searchKeys = listOf("角标与气泡")) {
                    StudioTypographyAndFontPanel(context, customStyle, inputSettings)
                }
                else -> StudioPanelCard(title = "主题、材质与键帽形状", scope = "深浅色、配色、视觉样式、圆角与玻璃材质预设", searchKeys = listOf("主题与外观", "材质效果", "透明度与模糊")) {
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
                    )
                }
            }
        }
        "keys" -> {
            // 只在「按键」Tab 内部展示形态子标签，自动纳入已导入/方案自带扩展布局（如乱序17键）与已启用的注音角标
            val extraSections = remember(tick) { KeysConfigHelper.availableExtraSectionLayouts(context) }
            val zhuyinTabAvailable = remember(tick, subTabKey) {
                subTabKey == "zhuyin" ||
                    SettingsPreferences.getCurrentSchema(context) == "cyime_zhuyin" ||
                    "cyime_zhuyin" in com.kingzcheung.xime.settings.SchemaManager.getEnabledSchemas(context)
            }
            val defaultZhuyinSelected = remember(subTabKey, zhuyinTabAvailable) {
                subTabKey == "zhuyin" ||
                    (subTabKey == null && zhuyinTabAvailable && SettingsPreferences.getCurrentSchema(context) == "cyime_zhuyin")
            }
            val defaultExtraSection = remember(subTabKey, extraSections, defaultZhuyinSelected) {
                if (subTabKey != null || defaultZhuyinSelected) null
                else detectActiveExtraSection(context)?.takeIf { sec -> extraSections.any { it.section == sec } }
            }
            val defaultFormIdx = when (subTabKey) {
                "qwerty" -> KeyboardFormChip.QWERTY.ordinal
                "nine" -> KeyboardFormChip.T9.ordinal
                "14" -> KeyboardFormChip.FOURTEEN.ordinal
                "stroke" -> KeyboardFormChip.STROKE.ordinal
                "number" -> KeyboardFormChip.NUMBER.ordinal
                "symbol" -> KeyboardFormChip.SYMBOL.ordinal
                "handwriting" -> KeyboardFormChip.HANDWRITING.ordinal
                "custom" -> KeyboardFormChip.CUSTOM.ordinal
                else -> detectActiveFormChip(context).ordinal
            }
            var formIdx by rememberSaveable(subTabKey) { mutableIntStateOf(defaultFormIdx) }
            var selectedExtraSection by rememberSaveable(subTabKey, defaultExtraSection) {
                mutableStateOf(defaultExtraSection)
            }
            var zhuyinSelected by rememberSaveable(subTabKey, defaultZhuyinSelected) {
                mutableStateOf(defaultZhuyinSelected)
            }
            val activeExtra = if (zhuyinSelected) null else selectedExtraSection?.let { sec -> extraSections.firstOrNull { it.section == sec } }
            val currentForm = KeyboardFormChip.entries.getOrElse(formIdx) { KeyboardFormChip.QWERTY }
            ScrollableRowWithHint(
                fadeColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .settingsSearchAnchor("键盘布局", bleed = 4.dp, bleedVertical = 4.dp),
            ) {
                KeyboardFormChip.entries.forEachIndexed { idx, chip ->
                    val chipAnchor = when (chip) {
                        KeyboardFormChip.QWERTY -> "26 键"
                        KeyboardFormChip.T9 -> "九键"
                        KeyboardFormChip.FOURTEEN -> "14 键"
                        else -> chip.label
                    }
                    SettingsChoiceChip(
                        selected = !zhuyinSelected && activeExtra == null && formIdx == idx,
                        onClick = { zhuyinSelected = false; selectedExtraSection = null; formIdx = idx; onResetScroll() },
                        label = chip.label,
                        modifier = Modifier.settingsSearchAnchor(chipAnchor, bleed = 4.dp, bleedVertical = 4.dp),
                    )
                    if (chip == KeyboardFormChip.CUSTOM) {
                        extraSections.forEach { ext ->
                            SettingsChoiceChip(
                                selected = !zhuyinSelected && activeExtra?.section == ext.section,
                                onClick = { zhuyinSelected = false; selectedExtraSection = ext.section; onResetScroll() },
                                label = ext.displayName,
                            )
                        }
                        if (zhuyinTabAvailable) {
                            SettingsChoiceChip(
                                selected = zhuyinSelected,
                                onClick = { zhuyinSelected = true; selectedExtraSection = null; onResetScroll() },
                                label = "注音",
                                modifier = Modifier.settingsSearchAnchor("注音", bleed = 4.dp, bleedVertical = 4.dp),
                            )
                        }
                    }
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(
                LocalStudioKeysDarkSetter provides onEditKeysDarkChange,
            ) {
                if (zhuyinSelected) {
                    ZhuyinCornerStudioTab(
                        context = context,
                        tick = tick,
                        inputSettings = inputSettings,
                        isDark = isDark,
                    )
                } else if (activeExtra != null) {
                    SectionLayoutStudioTab(
                        context = context,
                        layout = activeExtra,
                        tick = tick,
                        inputSettings = inputSettings,
                        isDark = isDark,
                    )
                } else when (currentForm) {
                    KeyboardFormChip.QWERTY -> QwertyStudioTab(
                        context = context,
                        tick = tick,
                        inputSettings = inputSettings,
                        customStyle = customStyle,
                        isDark = isDark,
                        hintsUp = hintsUp,
                        hintsDown = hintsDown,
                        onOpenCustomLayout = { selectedExtraSection = null; formIdx = KeyboardFormChip.CUSTOM.ordinal },
                    )
                    KeyboardFormChip.T9 -> T9StudioTab(context, tick, inputSettings, isDark)
                    KeyboardFormChip.FOURTEEN -> FourteenStudioTab(context, tick, inputSettings, isDark)
                    KeyboardFormChip.CUSTOM -> CustomLayoutStudioTab(context, tick, inputSettings, isDark)
                    KeyboardFormChip.NUMBER -> NumberKeyboardStudioSection(context, tick, inputSettings, isDark)
                    KeyboardFormChip.STROKE -> StrokeKeyboardStudioSection(context, tick, inputSettings, isDark)
                    KeyboardFormChip.SYMBOL -> SymbolKeyboardStudioSection(context, tick, inputSettings, isDark)
                    KeyboardFormChip.HANDWRITING -> {
                        HandwritingSettingsBody(onOpenModels = { onNavigate(SettingsRoutes.ModelLocal) })
                        SideSymbolEditor(SideSymbolTarget.HANDWRITING)
                    }
                }
            }
        }
        else -> SoundHapticVisualTabBody(
            context = context,
            tick = tick,
            inputSettings = inputSettings,
            initialSubKey = subTabKey,
            onOpenSingleKeySound = onOpenSingleKeySound,
            onResetScroll = onResetScroll,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyboardFunctionTabBody(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    initialSubKey: String? = null,
    onNavigate: (String) -> Unit,
    onOpenSingleKeySound: () -> Unit = {},
    onResetScroll: () -> Unit = {},
    jumpToken: Int = 0,
) {
    val defaultFnSub = when (initialSubKey) {
        "glide" -> 1
        "qwerty" -> 2
        else -> 0
    }
    var fnSub by rememberSaveable(initialSubKey) { mutableIntStateOf(defaultFnSub) }
    LaunchedEffect(jumpToken, initialSubKey) {
        if (jumpToken > 0) fnSub = defaultFnSub
    }
    val fnScope = rememberCoroutineScope()
    fun applyGestureToggle(transform: (KeyboardInputPreferences) -> com.kingzcheung.xime.ui.keyboard.GestureToggleResult) {
        var result: com.kingzcheung.xime.ui.keyboard.GestureToggleResult? = null
        KeyboardInputPreferences.update(context) {
            val res = transform(this)
            result = res
            res.settings
        }
        val applied = result ?: return
        if (applied.clearAuxCode) {
            val appCtx = context.applicationContext
            com.kingzcheung.xime.settings.SpellingPatches.setAuxCode(appCtx, null)
            fnScope.launch(Dispatchers.IO) { runCatching { com.kingzcheung.xime.settings.SpellingPatches.apply(appCtx) } }
        }
        applied.conflictNotice?.let { notice ->
            android.widget.Toast.makeText(context, notice, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val safeFnSub = fnSub.coerceIn(0, 2)
    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        listOf(0 to "通用手势", 1 to "滑行输入", 2 to "26 键与双拼").forEach { (idx, label) ->
            SettingsChoiceChip(selected = safeFnSub == idx, onClick = { fnSub = idx; onResetScroll() }, label = label)
        }
    }

    when (safeFnSub) {
        0 -> {
            val enterSends = remember(tick) { SettingsPreferences.isEnterSendsEnabled(context) }
            val punctuationCandidate = remember(tick) { SettingsPreferences.isPunctuationCommitsCandidateEnabled(context) }
            val pairedSymbols = remember(tick) { SettingsPreferences.isPairedSymbolsEnabled(context) }
            val symbolReturn = remember(tick) { SettingsPreferences.isSymbolReturnAfterPickEnabled(context) }
            val activeSpace = inputSettings.effectiveSpaceHold
            val keyboardCursorOn = inputSettings.cursorGesture == CursorGestureMode.KEYBOARD
            StudioPanelCard(title = "空格与光标手势", scope = "长按空格、横滑空格、键盘横滑光标与空格笔画筛选", searchKeys = listOf("按键与手势", "光标与空格")) {
                Text("长按空格动作", style = MaterialTheme.typography.labelLarge, modifier = Modifier.settingsSearchAnchor("长按空格", bleed = 6.dp, bleedVertical = 4.dp))
                ScrollableRowWithHint {
                    SpaceHoldAction.entries.forEach { act ->
                        SettingsChoiceChip(
                            selected = activeSpace == act,
                            onClick = {
                                KeyboardInputPreferences.update(context) {
                                    if (act == SpaceHoldAction.CURSOR) {
                                        copy(spaceHold = SpaceHoldAction.CURSOR, cursorGesture = CursorGestureMode.SPACE)
                                    } else withSpaceHold(act)
                                }
                            },
                            label = { Text(act.label, maxLines = 1) },
                        )
                    }
                }
                StudioSwitchRow(
                    title = "键盘面板滑动光标",
                    subtitle = "在键盘按键区直接左右滑动移动光标；与「滑行输入」互斥；与「按键区笔画筛选」同开时，有中文候选优先筛选，无候选时移动光标；在九键按键上优先「拂动选字母」",
                    checked = keyboardCursorOn,
                    subtitleJumps = listOf("滑行输入", "按键区笔画筛选", "拂动选字母"),
                ) { enabled ->
                    applyGestureToggle { com.kingzcheung.xime.ui.keyboard.InputGestureConflicts.setKeyboardSwipeCursor(it, enabled) }
                }
                StudioSwitchRow(
                    title = "空格横滑移动光标",
                    subtitle = "无需长按，在空格键上直接左右滑动移动光标，可与长按说话或连续空格同时使用；与「空格键笔画筛选」同开时，有中文候选优先筛选，无候选时移动光标",
                    checked = inputSettings.spaceSwipeCursor,
                    subtitleJumps = listOf("空格键笔画筛选"),
                ) { enabled ->
                    KeyboardInputPreferences.update(context) { copy(spaceSwipeCursor = enabled) }
                }
                if (activeSpace != SpaceHoldAction.REPEAT) {
                    StudioSliderRow(
                        title = "长按空格触发时长",
                        valueLabel = "${"%.1f".format(inputSettings.cursorHoldSeconds)} 秒",
                        value = inputSettings.cursorHoldSeconds.coerceIn(0.1f, 1.0f),
                        valueRange = 0.1f..1.0f,
                        steps = 8,
                        searchAliases = listOf("长按空格多久开始"),
                        onReset = if (kotlin.math.abs(inputSettings.cursorHoldSeconds - 0.2f) > 0.02f) ({
                            KeyboardInputPreferences.update(context) { copy(cursorHoldSeconds = 0.2f) }
                        }) else null,
                    ) { KeyboardInputPreferences.update(context) { copy(cursorHoldSeconds = (it * 10f).roundToInt() / 10f) } }
                }
                StudioSliderRow(
                    title = "从中间滑到边缘走几行",
                    valueLabel = "${"%.2f".format(inputSettings.cursorSwipeLines).trimEnd('0').trimEnd('.')} 行",
                    value = inputSettings.cursorSwipeLines.coerceIn(0.5f, 3.0f),
                    valueRange = 0.5f..3.0f,
                    steps = 9,
                    onReset = if (kotlin.math.abs(inputSettings.cursorSwipeLines - 1f) > 0.05f) ({
                        KeyboardInputPreferences.update(context) { copy(cursorSwipeLines = 1f) }
                    }) else null,
                ) { KeyboardInputPreferences.update(context) { copy(cursorSwipeLines = (it * 4f).roundToInt() / 4f) } }
                StudioSliderRow(
                    title = "光标每移动一字所需距离",
                    valueLabel = "${inputSettings.cursorStepDp.roundToInt()} dp",
                    value = inputSettings.cursorStepDp.coerceIn(6f, 24f),
                    valueRange = 6f..24f,
                    steps = 17,
                    onReset = if (kotlin.math.abs(inputSettings.cursorStepDp - 10f) > 0.5f) ({
                        KeyboardInputPreferences.update(context) { copy(cursorStepDp = 10f) }
                    }) else null,
                ) { KeyboardInputPreferences.update(context) { copy(cursorStepDp = it.roundToInt().toFloat()) } }
                StudioSwitchRow("移动光标时振动", "光标每移一字震一下", inputSettings.cursorStepHaptic) {
                    KeyboardInputPreferences.update(context) { copy(cursorStepHaptic = it) }
                }
                StudioSwitchRow("移动光标时播放按键音", "光标每移一字响一下", inputSettings.cursorStepSound) {
                    KeyboardInputPreferences.update(context) { copy(cursorStepSound = it) }
                }
                StudioSwitchRow("空格键笔画筛选", "未展开候选时，从空格键滑动起笔按笔画筛选", inputSettings.spaceStrokeFilter) {
                    KeyboardInputPreferences.update(context) { copy(spaceStrokeFilter = it) }
                }
                StudioSwitchRow(
                    title = "按键区笔画筛选",
                    subtitle = "未展开候选时，在主键盘按键区直接画笔画筛选；与「中文滑行」、「九键滑行」互斥；与「键盘面板滑动光标」同开时有候选优先筛选",
                    checked = inputSettings.keyboardStrokeFilter,
                    subtitleJumps = listOf("中文滑行", "九键滑行", "键盘面板滑动光标"),
                ) { enabled ->
                    applyGestureToggle { com.kingzcheung.xime.ui.keyboard.InputGestureConflicts.setKeyboardStrokeFilter(it, enabled) }
                }
                StudioSwitchRow("展开时顶部候选栏笔画筛选", "展开候选页后，从顶部横向候选栏起笔划笔画筛选", inputSettings.expandedBarStrokeFilter) {
                    KeyboardInputPreferences.update(context) { copy(expandedBarStrokeFilter = it) }
                }
                StudioSwitchRow(
                    "展开候选区直接画笔画筛选",
                    "展开候选页后，直接在下方候选词区域画笔画筛选；开启后列表翻页请使用右侧翻页键",
                    inputSettings.expandedGridStrokeFilter,
                ) {
                    KeyboardInputPreferences.update(context) { copy(expandedGridStrokeFilter = it) }
                }
            }
            StudioPanelCard(title = "角标、长按与气泡", scope = "点按气泡、角标上下滑与长按菜单设置", searchKeys = listOf("屏幕边缘")) {
                StudioSwitchRow(
                    "点按弹出气泡",
                    "点按字母或数字键时在上方弹出放大预览气泡",
                    inputSettings.showPressBubble,
                ) {
                    SettingsPreferences.setShowPressBubble(context, it)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                StudioSwitchRow(
                    "启用角标上下滑输入",
                    "关闭后上下滑不触发角标输入，仍可通过下方长按气泡菜单选上下角标",
                    inputSettings.cornerSymbolInput,
                    searchAliases = listOf("启用角标符号输入", "按键角标的符号和数字", "上下滑输入符号"),
                ) {
                    KeyboardInputPreferences.update(context) { copy(cornerSymbolInput = it, symbolInputMode = SymbolInputMode.SWIPE_UP) }
                }
                StudioSwitchRow(
                    "反转上下滑方向",
                    "互换角标、删除键、回车键及字母快捷动作的上下滑方向",
                    inputSettings.reverseSymbolSwipe,
                ) {
                    KeyboardInputPreferences.update(context) { copy(reverseSymbolSwipe = it) }
                }
                StudioSliderRow(
                    title = "上下滑输入符号的距离",
                    valueLabel = "${inputSettings.symbolSwipeDp.roundToInt()} dp",
                    value = inputSettings.symbolSwipeDp.coerceIn(20f, 90f),
                    valueRange = 20f..90f,
                    steps = 34,
                    enabled = inputSettings.cornerSymbolInput,
                    onReset = if (kotlin.math.abs(inputSettings.symbolSwipeDp - 50f) > 0.5f) ({
                        KeyboardInputPreferences.update(context) { copy(symbolSwipeDp = 50f) }
                    }) else null,
                ) { KeyboardInputPreferences.update(context) { copy(symbolSwipeDp = ((it - 20f) / 2f).roundToInt() * 2f + 20f) } }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                StudioSwitchRow(
                    "长按字母键弹出气泡菜单",
                    "长按始终在上方弹出含上下角标与大写的悬浮菜单，松手输入默认首选、左右滑可切换",
                    inputSettings.letterLongPressMenu,
                    searchAliases = listOf("长按弹出字母气泡"),
                ) {
                    KeyboardInputPreferences.update(context) { copy(letterLongPressMenu = it, symbolInputMode = SymbolInputMode.SWIPE_UP) }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (inputSettings.letterLongPressMenu) 1f else 0.45f)
                        .settingsSearchAnchor("长按默认首选", bleed = 6.dp, bleedVertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("长按默认首选", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "决定长按菜单弹出时默认高亮哪一项，直接松手即输入",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ScrollableRowWithHint {
                        com.kingzcheung.xime.ui.keyboard.LetterLongPressDefault.entries.forEach { choice ->
                            SettingsChoiceChip(
                                selected = inputSettings.letterLongPressDefault == choice,
                                enabled = inputSettings.letterLongPressMenu,
                                onClick = {
                                    KeyboardInputPreferences.update(context) {
                                        copy(
                                            letterLongPressDefault = choice,
                                            symbolInputMode = SymbolInputMode.SWIPE_UP,
                                        )
                                    }
                                },
                                label = choice.label,
                            )
                        }
                    }
                }
                StudioSwitchRow(
                    "长按菜单隐藏元音变音字母",
                    "仅对单字母键（a e i o u v）生效，隐藏拼音声调后左右滑动必中上下角标",
                    inputSettings.letterLongPressHideVowelAccents,
                    enabled = inputSettings.letterLongPressMenu,
                ) {
                    KeyboardInputPreferences.update(context) { copy(letterLongPressHideVowelAccents = it) }
                }
                StudioSliderRow(
                    title = "长按触发时长",
                    valueLabel = "${"%.2f".format(inputSettings.symbolLongPressSeconds)} 秒",
                    value = inputSettings.symbolLongPressSeconds.coerceIn(0.1f, 1.0f),
                    valueRange = 0.1f..1.0f,
                    steps = 17,
                    onReset = if (kotlin.math.abs(inputSettings.symbolLongPressSeconds - 0.5f) > 0.02f) ({
                        KeyboardInputPreferences.update(context) { copy(symbolLongPressSeconds = 0.5f) }
                    }) else null,
                ) { KeyboardInputPreferences.update(context) { copy(symbolLongPressSeconds = (it * 20f).roundToInt() / 20f) } }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                StudioSwitchRow(
                    title = "按键区防边缘返回误触",
                    subtitle = "拦截屏幕左右边缘返回手势，避免点贴边字母时误返回",
                    checked = inputSettings.edgeGestureExclusion,
                    searchAliases = listOf("按键区挡住屏幕边缘手势"),
                ) { KeyboardInputPreferences.update(context) { copy(edgeGestureExclusion = it) } }
            }
            StudioPanelCard(title = "删除、回车、Shift 与语言键", scope = "各功能键滑动与点按行为", searchKeys = listOf("删除键", "时长与距离", "删除、回车、Shift 与语言键")) {
                StudioSwitchRow(
                    "删除键左右滑动连删",
                    "按住删除键左右滑批量删字",
                    inputSettings.swipeDistanceDelete,
                    searchAliases = listOf("左右滑动删除"),
                ) {
                    KeyboardInputPreferences.update(context) { copy(swipeDistanceDelete = it) }
                }
                StudioSliderRow(
                    title = "长按删除速度",
                    valueLabel = inputSettings.deleteRepeatSpeed.label,
                    value = inputSettings.deleteRepeatSpeed.ordinal.toFloat(),
                    valueRange = 0f..(com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.entries.lastIndex.toFloat()),
                    steps = (com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.entries.size - 2).coerceAtLeast(0),
                    onReset = if (inputSettings.deleteRepeatSpeed != com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.DEFAULT) ({
                        KeyboardInputPreferences.update(context) { copy(deleteRepeatSpeed = com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.DEFAULT) }
                    }) else null,
                ) { v ->
                    val next = com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.entries[v.roundToInt().coerceIn(0, com.kingzcheung.xime.keyboard.DeleteRepeatSpeed.entries.lastIndex)]
                    KeyboardInputPreferences.update(context) { copy(deleteRepeatSpeed = next) }
                }
                StudioSliderRow(
                    title = "删除键滑动清空触发距离",
                    valueLabel = "${inputSettings.clearSwipePercent.roundToInt()}%",
                    value = inputSettings.clearSwipePercent.coerceIn(70f, 120f),
                    valueRange = 70f..120f,
                    steps = 4,
                    searchAliases = listOf("清空滑动距离"),
                    onReset = if (kotlin.math.abs(inputSettings.clearSwipePercent - 100f) > 1f) ({
                        KeyboardInputPreferences.update(context) { copy(clearSwipePercent = 100f) }
                    }) else null,
                ) { KeyboardInputPreferences.update(context) { copy(clearSwipePercent = (it / 10f).roundToInt() * 10f) } }
                StudioSwitchRow("打字中清空整个输入框", "滑动清空时连同输入框已有文字一起清掉", inputSettings.clearAllWhileComposing) {
                    KeyboardInputPreferences.update(context) { copy(clearAllWhileComposing = it) }
                }
                StudioSwitchRow(
                    "只清空光标前内容",
                    "保留光标后面的文字",
                    inputSettings.clearBeforeCursorOnly,
                    searchAliases = listOf("只清空光标前的内容"),
                ) {
                    KeyboardInputPreferences.update(context) { copy(clearBeforeCursorOnly = it) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                StudioSwitchRow("标点上屏首选", "打字时点标点，先上屏首选再接标点", punctuationCandidate) {
                    SettingsPreferences.setPunctuationCommitsCandidateEnabled(context, it)
                }
                StudioSwitchRow("输入成对符号", "输入左括号、左引号时自动补上右半边", pairedSymbols) {
                    SettingsPreferences.setPairedSymbolsEnabled(context, it)
                }
                StudioSwitchRow("选完符号自动返回", "在符号页点一个符号后回到打字键盘", symbolReturn) {
                    SettingsPreferences.setSymbolReturnAfterPickEnabled(context, it)
                }
                StudioSwitchRow(
                    "回车直接发送消息",
                    "应用支持时点回车发送，长按换行",
                    enterSends,
                    searchAliases = listOf("回车发送"),
                ) {
                    SettingsPreferences.setEnterSendsEnabled(context, it)
                }
                StudioSwitchRow(
                    "点按 Shift 锁定大写",
                    "单点即持续大写，不必双击",
                    inputSettings.shiftTapLocks,
                    searchAliases = listOf("点一下 Shift 锁定大写"),
                ) {
                    KeyboardInputPreferences.update(context) { copy(shiftTapLocks = it) }
                }
                StudioSwitchRow(
                    "Shift 充当分词键",
                    "中文打字中按 Shift 插入分词符；与「微软双拼 ing 放 Shift 键」互斥",
                    inputSettings.shiftSyllableSplit,
                    searchAliases = listOf("Shift 键分词"),
                    subtitleJumps = listOf("微软双拼 ing 放 Shift 键"),
                ) { enabled ->
                    applyGestureToggle { com.kingzcheung.xime.ui.keyboard.InputGestureConflicts.setShiftSyllableSplit(it, enabled) }
                }
                LanguageKeyPositionRow(context, inputSettings)
                StudioSwitchRow(
                    "长按语言键切系统输入法",
                    "弹出系统输入法选择框而非语言列表",
                    inputSettings.languageKeyImePicker,
                    searchAliases = listOf("长按语言键切换输入法"),
                ) {
                    KeyboardInputPreferences.update(context) { copy(languageKeyImePicker = it) }
                }
                LanguageKeySwitchHost()
                StudioSliderRow(
                    title = "长按语言键触发时长",
                    valueLabel = "${"%.2f".format(inputSettings.languageMenuHoldSeconds)} 秒",
                    value = inputSettings.languageMenuHoldSeconds.coerceIn(0.05f, 1.0f),
                    valueRange = 0.05f..1.0f,
                    steps = 18,
                    searchAliases = listOf("长按语言键弹出列表"),
                    onReset = if (kotlin.math.abs(inputSettings.languageMenuHoldSeconds - 0.15f) > 0.02f) ({
                        KeyboardInputPreferences.update(context) { copy(languageMenuHoldSeconds = 0.15f) }
                    }) else null,
                ) { KeyboardInputPreferences.update(context) { copy(languageMenuHoldSeconds = (it * 20f).roundToInt() / 20f) } }
                val timingModified = kotlin.math.abs(inputSettings.cursorHoldSeconds - 0.2f) > 0.02f ||
                    kotlin.math.abs(inputSettings.cursorSwipeLines - 1f) > 0.05f ||
                    kotlin.math.abs(inputSettings.cursorStepDp - 10f) > 0.5f ||
                    kotlin.math.abs(inputSettings.symbolSwipeDp - 50f) > 0.5f ||
                    kotlin.math.abs(inputSettings.symbolLongPressSeconds - 0.5f) > 0.02f ||
                    kotlin.math.abs(inputSettings.clearSwipePercent - 100f) > 1f ||
                    kotlin.math.abs(inputSettings.languageMenuHoldSeconds - 0.15f) > 0.02f
                if (timingModified) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = {
                            KeyboardInputPreferences.update(context) {
                                copy(
                                    cursorHoldSeconds = 0.2f,
                                    cursorSwipeLines = 1f,
                                    cursorStepDp = 10f,
                                    symbolSwipeDp = 50f,
                                    symbolLongPressSeconds = 0.5f,
                                    clearSwipePercent = 100f,
                                    languageMenuHoldSeconds = 0.15f,
                                )
                            }
                        }) { Text("恢复默认时长与距离") }
                    }
                }
            }
        }
        1 -> {
            StudioPanelCard(title = "滑行输入开关与校准", scope = "英文、中文 26 键与九键连续滑行", searchKeys = listOf("滑行输入")) {
                StudioSwitchRow(
                    "中文 26 键滑行输入",
                    "在中文全拼/双拼 26 键上连续滑过字母组词；与「键盘面板滑动光标」、「按键区笔画筛选」互斥",
                    inputSettings.chineseGlideTyping,
                    searchAliases = listOf("中文滑行"),
                    subtitleJumps = listOf("键盘面板滑动光标", "按键区笔画筛选"),
                ) { enabled ->
                    applyGestureToggle { com.kingzcheung.xime.ui.keyboard.InputGestureConflicts.setChineseGlideTyping(it, enabled) }
                }
                StudioSwitchRow(
                    "英文 26 键滑行输入",
                    "在英文键盘上滑行输入单词；与「键盘面板滑动光标」互斥",
                    inputSettings.glideTyping,
                    searchAliases = listOf("英文滑行"),
                    subtitleJumps = listOf("键盘面板滑动光标"),
                ) { enabled ->
                    applyGestureToggle { com.kingzcheung.xime.ui.keyboard.InputGestureConflicts.setEnglishGlideTyping(it, enabled) }
                }
                StudioSwitchRow(
                    "九键滑行输入",
                    "在九键上连续滑过数字格组词；与「键盘面板滑动光标」、「按键区笔画筛选」、「拂动选字母」互斥",
                    inputSettings.t9GlideTyping,
                    searchAliases = listOf("九键滑行"),
                    subtitleJumps = listOf("键盘面板滑动光标", "按键区笔画筛选", "拂动选字母"),
                ) { enabled ->
                    applyGestureToggle { com.kingzcheung.xime.ui.keyboard.InputGestureConflicts.setT9GlideTyping(it, enabled) }
                }
                StudioSwitchRow(
                    "滑行实时预览",
                    "手指滑动过程中实时在候选栏预演词组",
                    inputSettings.glidePreview,
                    searchAliases = listOf("滑行时实时显示词"),
                ) {
                    KeyboardInputPreferences.update(context) { copy(glidePreview = it) }
                }
                StudioSwitchRow(
                    "个人中文滑行自学习",
                    "根据你的指法习惯自动微调中文滑行轨迹权重",
                    inputSettings.personalChineseGlideLearning,
                    searchAliases = listOf("个人整句滑行自递进校准"),
                ) {
                    KeyboardInputPreferences.update(context) { copy(personalChineseGlideLearning = it) }
                }
                StudioSwitchRow("逐字删除中文滑行", "按退格一次只删掉滑行输入的一个字", inputSettings.deleteChineseGlideCharacter) {
                    KeyboardInputPreferences.update(context) { copy(deleteChineseGlideCharacter = it) }
                }
                StudioSwitchRow(
                    title = "连滑自动上屏前词",
                    subtitle = if (inputSettings.chineseGlideTyping) {
                        "再滑新词时先把当前首选候选直接上屏；关闭时拼到当前拼音一起组句"
                    } else {
                        "需先开启「中文 26 键滑行输入」"
                    },
                    checked = inputSettings.chineseGlideAutoCommit,
                    enabled = inputSettings.chineseGlideTyping,
                    searchAliases = listOf("连续滑行上屏", "滑行自动上屏"),
                ) {
                    KeyboardInputPreferences.update(context) { copy(chineseGlideAutoCommit = it) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                StudioJumpLinkRow(
                    title = "第三方方案滑行编码",
                    subtitle = "配置外置 Rime 方案的滑行拼音映射规则",
                    onClick = { onNavigate(SettingsRoutes.ExternalGlide) },
                )
            }
        }
        else -> {
            StudioPanelCard(title = "26 键与双拼专属功能", scope = "双拼键位提示、微软双拼 Shift 复用与语言规则入口", searchKeys = listOf("26 键")) {
                val activeSchemaId = remember(tick) { SettingsPreferences.getCurrentSchema(context) }
                val activeDpScheme = remember(activeSchemaId) {
                    com.kingzcheung.xime.settings.DoublePinyinSchemes.find(activeSchemaId)
                }
                val isDoublePinyinActive = activeDpScheme != null
                if (isDoublePinyinActive) {
                    StudioSwitchRow("双拼键位提示", "在字母键上显示当前双拼方案的声韵母提示", inputSettings.doublePinyinKeyHints) {
                        KeyboardInputPreferences.update(context) { copy(doublePinyinKeyHints = it) }
                    }
                }
                if (activeDpScheme?.usesSemicolon == true) {
                    StudioSwitchRow(
                        "微软双拼 ing 放 Shift 键",
                        "无需独立分号键，声母后按 Shift 输入 ing；与「Shift 键分词」互斥",
                        inputSettings.doublePinyinSemicolonOnShift,
                        searchAliases = listOf("ing 放在 Shift 键上"),
                        subtitleJumps = listOf("Shift 键分词"),
                    ) { enabled ->
                        applyGestureToggle { com.kingzcheung.xime.ui.keyboard.InputGestureConflicts.setDoublePinyinSemicolonOnShift(it, enabled) }
                    }
                }
                if (isDoublePinyinActive) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
                StudioJumpLinkRow(
                    title = "更多中英文输入与纠错规则",
                    subtitle = "中英混输、邻键纠错、模糊音、英文自动空格与句首大写已统一收敛至语言与方案",
                    onClick = { onNavigate("languages") },
                )
            }
        }
    }
}

@Composable
private fun SoundHapticVisualTabBody(
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    initialSubKey: String? = null,
    onOpenSingleKeySound: () -> Unit = {},
    onResetScroll: () -> Unit = {},
) {
    val defaultSub = when (initialSubKey) {
        "haptic" -> 1
        "visual" -> 2
        else -> 0
    }
    var sub by rememberSaveable(initialSubKey) { mutableIntStateOf(defaultSub) }
    ScrollableRowWithHint(fadeColor = MaterialTheme.colorScheme.surface) {
        SettingsChoiceChip(selected = sub == 0, onClick = { sub = 0; onResetScroll() }, label = "按键音")
        SettingsChoiceChip(selected = sub == 1, onClick = { sub = 1; onResetScroll() }, label = "振动反馈")
        SettingsChoiceChip(selected = sub == 2, onClick = { sub = 2; onResetScroll() }, label = "动效与光效")
    }
    when (sub) {
        0 -> {
            val soundOn = remember(tick) { SettingsPreferences.isSoundEnabled(context) }
            val soundVol = remember(tick) { SettingsPreferences.getSoundVolume(context) }
            StudioPanelCard(title = "按键音效与自定义音效包", scope = "支持内置音效与多套自定义 WAV/OGG/MP3/M4A 方案管理", searchKeys = listOf("按键音效")) {
                StudioSwitchRow("启用按键音", "打字按键时播放提示音效", soundOn) {
                    SettingsPreferences.setSoundEnabled(context, it)
                }
                if (soundOn) {
                    StudioSliderRow(
                        title = "按键音量",
                        valueLabel = "$soundVol%",
                        value = soundVol.toFloat().coerceIn(0f, 100f),
                        valueRange = 0f..100f,
                        steps = 19,
                        searchAliases = listOf("音量大小"),
                        onReset = if (soundVol != 20) ({ SettingsPreferences.setSoundVolume(context, 20) }) else null,
                    ) { SettingsPreferences.setSoundVolume(context, it.roundToInt()) }
                    KeySoundStyleSetting(embedded = true, onOpenSingleKeySound = onOpenSingleKeySound)
                    KeySoundCapturableSetting(embedded = true)
                }
            }
        }
        1 -> {
            val hapticMode = remember(tick) { SettingsPreferences.getHapticMode(context) }
            val vibOnUp = remember(tick) { SettingsPreferences.isHapticOnKeyUp(context) }
            val pressDuration = remember(tick) { SettingsPreferences.getVibrationPressDuration(context) }
            val longPressDuration = remember(tick) { SettingsPreferences.getVibrationLongPressDuration(context) }
            val pressAmplitude = remember(tick) { SettingsPreferences.getVibrationPressAmplitude(context) }
            val longPressAmplitude = remember(tick) { SettingsPreferences.getVibrationLongPressAmplitude(context) }
            val (hasAmplitudeControl, hapticPrimitives) = remember(context) {
                runCatching {
                    val vibrator = if (com.kingzcheung.xime.platform.AndroidPlatform.vibratorManager) {
                        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager
                        vm.defaultVibrator
                    } else {
                        @Suppress("DEPRECATION")
                        context.getSystemService(Context.VIBRATOR_SERVICE) as android.os.Vibrator
                    }
                    val hasAmp = vibrator.hasAmplitudeControl()
                    val primitives = com.kingzcheung.xime.platform.AndroidPlatform.hapticQuery &&
                        vibrator.areAllPrimitivesSupported(
                            android.os.VibrationEffect.Composition.PRIMITIVE_CLICK,
                            android.os.VibrationEffect.Composition.PRIMITIVE_TICK,
                        )
                    hasAmp to primitives
                }.getOrDefault(false to false)
            }
            StudioPanelCard(title = "振动反馈", scope = "系统默认或自定义线性马达强度/时长", searchKeys = listOf("振动反馈", "触觉反馈模式")) {
                val hapticRowHeight = with(LocalDensity.current) {
                    HAPTIC_CARD_TEXT_HEIGHT.toDp() + MaterialTheme.typography.bodyMedium.lineHeight.toDp()
                } + 4.dp + 32.dp + 6.dp + 4.dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(maxOf(104.dp, hapticRowHeight)),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        "following_system" to "跟随系统",
                        "enabled" to "自定义启用",
                        "disabled" to "关闭",
                    ).forEach { (value, label) ->
                        IllustratedChoiceCard(
                            title = label,
                            selected = hapticMode == value,
                            onClick = { SettingsPreferences.setHapticMode(context, value) },
                            modifier = Modifier.weight(1f),
                            tag = "zone-haptic-mode:$value",
                        ) { HapticModeIllustration(value) }
                    }
                }
                if (hapticMode != "disabled") {
                    StudioSwitchRow("按键抬起振动", "手指松开按键时额外追加一次轻振动", vibOnUp) {
                        SettingsPreferences.setHapticOnKeyUp(context, it)
                    }
                }
                if (hapticMode == "enabled") {
                    if (!hapticPrimitives) {
                        StudioSliderRow(
                            title = "按键振动时长",
                            valueLabel = if (pressDuration == 0) "系统默认" else "$pressDuration ms",
                            value = pressDuration.toFloat().coerceIn(0f, 100f),
                            valueRange = 0f..100f,
                            steps = 19,
                            onReset = if (pressDuration != 0) ({ SettingsPreferences.setVibrationPressDuration(context, 0) }) else null,
                        ) { SettingsPreferences.setVibrationPressDuration(context, it.roundToInt()) }
                        StudioSliderRow(
                            title = "长按振动时长",
                            valueLabel = if (longPressDuration == 0) "系统默认" else "$longPressDuration ms",
                            value = longPressDuration.toFloat().coerceIn(0f, 100f),
                            valueRange = 0f..100f,
                            steps = 19,
                            onReset = if (longPressDuration != 0) ({ SettingsPreferences.setVibrationLongPressDuration(context, 0) }) else null,
                        ) { SettingsPreferences.setVibrationLongPressDuration(context, it.roundToInt()) }
                    }
                    if (hasAmplitudeControl || hapticPrimitives) {
                        StudioSliderRow(
                            title = "按键振动振幅",
                            valueLabel = if (pressAmplitude == 0) "系统默认" else "$pressAmplitude",
                            value = pressAmplitude.toFloat().coerceIn(0f, 255f),
                            valueRange = 0f..255f,
                            steps = 50,
                            onReset = if (pressAmplitude != 0) ({ SettingsPreferences.setVibrationPressAmplitude(context, 0) }) else null,
                        ) { SettingsPreferences.setVibrationPressAmplitude(context, it.roundToInt()) }
                        StudioSliderRow(
                            title = "长按振动振幅",
                            valueLabel = if (longPressAmplitude == 0) "系统默认" else "$longPressAmplitude",
                            value = longPressAmplitude.toFloat().coerceIn(0f, 255f),
                            valueRange = 0f..255f,
                            steps = 50,
                            onReset = if (longPressAmplitude != 0) ({ SettingsPreferences.setVibrationLongPressAmplitude(context, 0) }) else null,
                        ) { SettingsPreferences.setVibrationLongPressAmplitude(context, it.roundToInt()) }
                    }
                    if (pressDuration != 0 || longPressDuration != 0 || pressAmplitude != 0 || longPressAmplitude != 0) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = {
                                SettingsPreferences.setVibrationPressDuration(context, 0)
                                SettingsPreferences.setVibrationLongPressDuration(context, 0)
                                SettingsPreferences.setVibrationPressAmplitude(context, 0)
                                SettingsPreferences.setVibrationLongPressAmplitude(context, 0)
                            }) { Text("恢复系统默认振动") }
                        }
                    }
                }
            }
        }
        else -> {
            StudioPanelCard(title = "按键视觉动效与键缝光效", scope = "按压缩放、炫光、气泡与键缝光效") {
                VisualEffectsOnlyPanel(context = context, tick = tick, inputSettings = inputSettings)
            }
        }
    }
}

@Composable
private fun BottomLiftZoneBody(
    tabKey: String,
    context: Context,
    tick: Int,
    inputSettings: KeyboardInputPreferences,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
) {
    if (tabKey == "lift") {
        StudioPanelCard(title = "底部留白与左右快捷按钮", scope = "底部位置、抬高高度、左右按钮功能与留白配色") {
            BottomLiftSettingsPanel(context, tick, inputSettings, scheme, isDark, customStyle)
        }
    } else {
        StudioPanelCard(title = "底部留白手势", scope = "在键盘下方留白区域滑动控制光标与拖选") {
            StudioSwitchRow(
                title = "底部留白滑动移动光标",
                subtitle = "在固定键盘底部留白条上左右滑动精细移动光标",
                checked = inputSettings.bottomLiftCursor,
            ) { KeyboardInputPreferences.update(context) { copy(bottomLiftCursor = it) } }
            if (inputSettings.bottomLiftCursor) {
                StudioSwitchRow(
                    title = "留白长按 1 秒进入拖选模式",
                    subtitle = "在底部留白空白处长按满 1 秒后滑动选中文本",
                    checked = inputSettings.bottomLiftCursorLongPressSelect,
                    searchAliases = listOf("底部留白长按拖选"),
                ) { KeyboardInputPreferences.update(context) { copy(bottomLiftCursorLongPressSelect = it) } }
            }
        }
    }
}

/* ========================================================================== */
/* 区域局部实时预览条（只渲染当前区域，绝不浪费竖屏高度）                        */
/* ========================================================================== */

private data class CanvasPalette(
    val kbBg: Color,
    val keyBg: Color,
    val specialBg: Color,
    val enterBg: Color,
    val keyText: Color,
    val specialText: Color,
    val candBg: Color,
    val preeditBg: Color,
    val preeditText: Color,
    val candText: Color,
    val candSelectedText: Color,
    val bottomBg: Color,
)

private fun resolveCanvasColors(
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    customStyle: KeyCustomStyleConfig,
    inputSettings: KeyboardInputPreferences? = null,
): CanvasPalette {
    val p = customStyle.paletteFor(isDark)
    val kbBg = p.keyboardBgArgb?.let(::Color) ?: if (isDark) scheme.keyboardBgDark else scheme.keyboardBgLight
    val keyBg = p.keyBgArgb?.let(::Color) ?: if (isDark) scheme.keyBgDark else scheme.keyBgLight
    val specialBg = p.functionKeyBgArgb?.let(::Color) ?: if (isDark) scheme.specialKeyDark else scheme.specialKeyLight
    val enterBg = p.enterKeyBgArgb?.let(::Color) ?: (if (isDark) scheme.enterKeyDark else scheme.enterKeyLight) ?: specialBg
    val keyText = p.keyTextArgb?.let(::Color) ?: if (isDark) scheme.keyTextColorDark else scheme.keyTextColorLight
    val specialText = p.functionKeyTextArgb?.let(::Color) ?: (if (isDark) scheme.specialKeyTextColorDark else scheme.specialKeyTextColorLight) ?: keyText
    val candBg = p.candidateBarBgArgb?.let(::Color) ?: if (isDark) scheme.candidateBarBgDark else scheme.candidateBarBgLight
    val preeditStyle = inputSettings?.preeditStyle ?: SettingsPreferences.PREEDIT_STYLE_DOCKED
    val preeditPreview = resolvePreeditPreviewStyle(
        preeditStyle = preeditStyle,
        scheme = scheme,
        isDark = isDark,
        customStyle = customStyle,
        defaultFloatingOpacity = inputSettings?.preeditBubbleOpacity ?: SettingsPreferences.DEFAULT_PREEDIT_BUBBLE_OPACITY,
    )
    val preeditBg = if (preeditPreview.isInlineLine) candBg else preeditPreview.bgColor
    val preeditText = preeditPreview.textColor
    val neutralUiPalette = com.kingzcheung.xime.ui.theme.resolveNeutralCandidateInputPalette(isDark)
    val candText = p.candidateTextArgb?.let(::Color) ?: neutralUiPalette.candidateText
    val candSelectedText = p.candidateSelectedTextArgb?.let(::Color) ?: neutralUiPalette.selectedText
    val bottomBg = p.bottomBarBgArgb?.let(::Color) ?: specialBg.copy(alpha = 0.45f)
    return CanvasPalette(kbBg, keyBg, specialBg, enterBg, keyText, specialText, candBg, preeditBg, preeditText, candText, candSelectedText, bottomBg)
}

@Composable
private fun ZoneLocalPreviewStrip(
    zone: SettingsZone,
    context: Context,
    tick: Int,
    scheme: KeyboardColorScheme,
    isDark: Boolean,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
) {
    val colors = resolveCanvasColors(scheme, isDark, customStyle, inputSettings)
    val paletteOverride = customStyle.paletteFor(isDark)
    val typo = customStyle.activeTypography()
    val candFont = AppFonts.candidateFontFamily
    val keyFont = AppFonts.keyFontFamily
    val keyCorner = customStyle.resolveCornerRadius(null, 7.dp).coerceAtMost(14.dp)
    val previewBgFile = remember(tick, isDark) {
        com.kingzcheung.xime.ui.theme.CustomImageTheme.activeDisplayFile(context, isDark)
    }
    val previewBgImg = rememberUnifiedBgFileBitmap(previewBgFile)
    val previewBgVeil = remember(tick, isDark) {
        com.kingzcheung.xime.ui.theme.CustomImageTheme.activeDisplayVeil(context, isDark)
    }
    val useSchemeBg = paletteOverride.keyboardBgArgb == null && previewBgImg == null && scheme.keyboardBackground != null
    val schemeBgModifier = if (useSchemeBg) {
        Modifier.keyboardBackground(
            scheme.keyboardBackground,
            isDark,
            colors.kbBg,
            frostedGlass = FrostedGlassConfig(enabled = false),
        )
    } else Modifier
    val previewUnifiedImg = rememberStudioSkinImage(customStyle.resolveUnifiedKeyOverlayFile(isDark))
    val previewUnifiedAlpha = customStyle.resolveUnifiedKeyOverlayAlpha()

    when (zone) {
        SettingsZone.PREEDIT -> {
            if (inputSettings.showPreeditPreview && inputSettings.inputTextLocation == SettingsPreferences.INPUT_TEXT_CANDIDATE_BAR) {
                PreeditLivePreviewCard(
                    context = context,
                    preeditStyle = inputSettings.preeditStyle,
                    scheme = scheme,
                    isDark = isDark,
                    customStyle = customStyle,
                    defaultFloatingOpacity = inputSettings.preeditBubbleOpacity,
                    samplePreeditText = "ming'tian",
                    sampleCandidates = listOf("明天", "明天下午", "明天见"),
                    compact = true,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.preeditBg,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(
                            text = when {
                                !inputSettings.showPreeditPreview && inputSettings.showPreeditOnExpandedCandidates -> "平时隐藏 / 展开候选时显示：ming'tian"
                                !inputSettings.showPreeditPreview -> "编码预览已关闭"
                                else -> "ming'tian（在宿主输入框中显示）"
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = candFont,
                                fontWeight = typo.preeditWeightOr(FontWeight.Medium),
                            ),
                            color = colors.preeditText,
                        )
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = colors.candBg,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text("明天", color = colors.candSelectedText, fontFamily = candFont, fontWeight = FontWeight.SemiBold)
                            Text("明天下午", color = colors.candText, fontFamily = candFont)
                            Text("明天见", color = colors.candText, fontFamily = candFont)
                        }
                    }
                }
            }
        }
        SettingsZone.CANDIDATE -> {
            val candInheritsBg = paletteOverride.candidateBarBgArgb == null && (previewBgImg != null || useSchemeBg)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = if (candInheritsBg) colors.kbBg else colors.candBg,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (candInheritsBg) schemeBgModifier else Modifier),
                ) {
                    if (candInheritsBg && previewBgImg != null) {
                        Image(bitmap = previewBgImg, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                        if (previewBgVeil > 0.001f) {
                            Box(Modifier.matchParentSize().background((if (isDark) Color.Black else Color.White).copy(alpha = previewBgVeil)))
                        }
                    }
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("明天", color = colors.candSelectedText, fontWeight = typo.candidateWeightOr(FontWeight.SemiBold, true), fontFamily = candFont)
                        Text("明天下午", color = colors.candText, fontWeight = typo.candidateWeightOr(FontWeight.Normal, false), fontFamily = candFont)
                        Text("明天见", color = colors.candText, fontWeight = typo.candidateWeightOr(FontWeight.Normal, false), fontFamily = candFont)
                        Spacer(Modifier.weight(1f))
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.candText.copy(alpha = 0.65f))
                    }
                }
            }
        }
        SettingsZone.KEYBOARD -> {
            val activeForm = remember(tick) { detectActiveFormChip(context) }
            val previewKeyShape = remember(tick) { SettingsPreferences.getKeyShape(context) }
            val previewVisualStyle = remember(tick) { SettingsPreferences.getVisualStyle(context) }
            CompositionLocalProvider(LocalMaterialPalette provides MaterialPalette(colors.kbBg, colors.candSelectedText)) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.kbBg,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(modifier = Modifier.fillMaxWidth().then(schemeBgModifier).visualEnvironment(previewVisualStyle)) {
                        if (previewBgImg != null) {
                            Image(bitmap = previewBgImg, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                            if (previewBgVeil > 0.001f) {
                                Box(Modifier.matchParentSize().background((if (isDark) Color.Black else Color.White).copy(alpha = previewBgVeil)))
                            }
                        }
                        Box(Modifier.padding(6.dp)) {
                            val previewTypo = if (activeForm == KeyboardFormChip.T9 || activeForm == KeyboardFormChip.STROKE) {
                                typo.forNineGrid()
                            } else typo
                            PreviewKeyRowsForForm(
                                form = activeForm,
                                colors = colors,
                                inputSettings = inputSettings,
                                customStyle = customStyle,
                                keyShape = previewKeyShape,
                                visualStyle = previewVisualStyle,
                                isDark = isDark,
                                keyCorner = keyCorner,
                                keyWeight = previewTypo.keyWeightOr(FontWeight.Normal),
                                keyFont = keyFont,
                                keyTextScale = previewTypo.keyTextScale ?: 1f,
                                unifiedOverlayImg = previewUnifiedImg,
                                unifiedOverlayAlpha = previewUnifiedAlpha,
                                tick = tick,
                            )
                        }
                    }
                }
            }
        }
        SettingsZone.BOTTOM_LIFT -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = colors.kbBg,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
            ) {
                Box(modifier = Modifier.fillMaxWidth().then(schemeBgModifier)) {
                    if (previewBgImg != null) {
                        Image(bitmap = previewBgImg, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                        if (previewBgVeil > 0.001f) {
                            Box(Modifier.matchParentSize().background((if (isDark) Color.Black else Color.White).copy(alpha = previewBgVeil)))
                        }
                    }
                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PreviewRealBottomRow(
                            context = context,
                            form = remember(tick) { detectActiveFormChip(context) },
                            colors = colors,
                            inputSettings = inputSettings,
                            customStyle = customStyle,
                            isDark = isDark,
                            effectiveCorner = keyCorner,
                            effectiveGap = 4.dp,
                            keyWeight = typo.keyWeightOr(FontWeight.Normal),
                            keyFont = keyFont,
                            unifiedOverlayImg = previewUnifiedImg,
                            unifiedOverlayAlpha = previewUnifiedAlpha,
                            rowModifier = Modifier.fillMaxWidth().height(26.dp),
                            keySurfaceModifier = { Modifier },
                            isSeamless = remember(tick) { SettingsPreferences.getKeyShape(context).isSeamless },
                            extraSection = remember(tick) { detectActiveExtraSection(context) },
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            color = colors.bottomBg,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    if (inputSettings.bottomLiftActions) inputSettings.bottomLiftLeftAction.label else "（未启用左按钮）",
                                    color = colors.keyText.copy(alpha = 0.85f),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    if (inputSettings.bottomLiftActions) inputSettings.bottomLiftRightAction.label else "（未启用右按钮）",
                                    color = colors.keyText.copy(alpha = 0.85f),
                                    style = MaterialTheme.typography.labelSmall,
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
private fun PreviewLetterLabel(
    label: String,
    resolvedText: Color,
    mergedLetterColors: Pair<Color?, Color?>?,
    fontSize: androidx.compose.ui.unit.TextUnit,
    keyWeight: FontWeight,
    keyFont: androidx.compose.ui.text.font.FontFamily?,
    colorFontMonochrome: Boolean,
    modifier: Modifier = Modifier,
) {
    if (colorFontMonochrome && mergedLetterColors != null && label.length == 2) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label[0].toString(),
                color = mergedLetterColors.first ?: resolvedText,
                fontSize = fontSize,
                fontWeight = keyWeight,
                fontFamily = keyFont,
                maxLines = 1,
            )
            Text(
                label[1].toString(),
                color = mergedLetterColors.second ?: resolvedText,
                fontSize = fontSize,
                fontWeight = keyWeight,
                fontFamily = keyFont,
                maxLines = 1,
            )
        }
    } else {
        Text(
            label,
            color = resolvedText,
            fontSize = fontSize,
            fontWeight = keyWeight,
            fontFamily = keyFont,
            maxLines = 1,
            modifier = modifier,
        )
    }
}

@Composable
private fun PreviewKeyRowsForForm(
    form: KeyboardFormChip,
    colors: CanvasPalette,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    keyShape: com.kingzcheung.xime.ui.theme.KeyShape,
    visualStyle: VisualStyle,
    isDark: Boolean,
    keyCorner: androidx.compose.ui.unit.Dp,
    keyWeight: FontWeight,
    keyFont: androidx.compose.ui.text.font.FontFamily?,
    keyTextScale: Float,
    unifiedOverlayImg: androidx.compose.ui.graphics.ImageBitmap?,
    unifiedOverlayAlpha: Float,
    tick: Int = 0,
) {
    val context = LocalContext.current
    val extraSection = remember(context, tick, form) {
        if (form == KeyboardFormChip.QWERTY) detectActiveExtraSection(context) else null
    }
    val scopedStyle = remember(customStyle, form, extraSection) {
        customStyle.withGeometryScope(previewGeometryScopeForForm(form, extraSection))
    }
    val effectiveSkinDark = scopedStyle.effectiveSkinDark(isDark)
    val overlayHost = remember { com.kingzcheung.xime.ui.keyboard.UnifiedKeyOverlayHost() }
    val effectiveCorner = if (keyShape.isSeamless) 0.dp else keyCorner
    val effectiveGap = if (keyShape.isSeamless) 0.dp else 3.dp
    val dividerColor = keyDividerColor(colors.keyText)
    fun cornerFor(keyId: String?): androidx.compose.ui.unit.Dp =
        if (keyShape.isSeamless) 0.dp else scopedStyle.resolveCornerRadius(keyId, keyCorner).coerceAtMost(14.dp)
    val keyColorFontMonochrome = !AppFonts.keyFontIsColor || scopedStyle.activeTypography().overrideColorFont
    val showNumberRow = (form == KeyboardFormChip.QWERTY || form == KeyboardFormChip.FOURTEEN || form == KeyboardFormChip.CUSTOM) && inputSettings.numberRow
    val numberRowKeys = remember(showNumberRow, inputSettings) {
        if (showNumberRow) inputSettings.numberRowKeys().ifEmpty { listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0") }
        else emptyList()
    }
    val is26PreviewRows = form != KeyboardFormChip.T9 && form != KeyboardFormChip.FOURTEEN && form != KeyboardFormChip.STROKE
    val hintsUp = inputSettings.swipeUpHints
    val hintsDown = inputSettings.swipeDownHints
    val showQwertyCorners = is26PreviewRows && (hintsUp || hintsDown)
    val qwertySymbols = remember(context, tick, is26PreviewRows, inputSettings.numberRow, hintsUp, hintsDown) {
        if (is26PreviewRows) {
            val variant = com.kingzcheung.xime.settings.CornerVariant.of(inputSettings.numberRow, hintsUp, hintsDown)
            com.kingzcheung.xime.settings.KeysConfigHelper.qwertySymbolEditorValues(context, english = false, variant = variant)
        } else emptyMap()
    }
    val qwertyActionSwipes = remember(context, tick, is26PreviewRows) {
        if (is26PreviewRows) {
            com.kingzcheung.xime.settings.LetterSwipeBindings.load(context, english = false)
        } else emptyMap()
    }
    val row2PreviewLayout = remember(form, scopedStyle, inputSettings.evenMergedKeys) {
        when {
            form == KeyboardFormChip.FOURTEEN -> {
                val keys = listOf("AS", "DF", "GH", "JK", "L")
                val spans = keys.map { k ->
                    (com.kingzcheung.xime.ui.keyboard.letterKeySpan(k, true, inputSettings.evenMergedKeys) *
                        scopedStyle.widthScaleFor(k.lowercase())).coerceAtLeast(0.45f)
                }
                resolveRow2PreviewLayout(
                    keys = keys,
                    rawSpans = spans,
                    customStyle = scopedStyle,
                    scope = KeyCustomStyleConfig.SCOPE_FOURTEEN,
                    fallbackToGlobal = false,
                    defaultExtendLastKeyToEdge = com.kingzcheung.xime.ui.keyboard.fourteenHomeRowLastKeyToEdge(
                        true, keys, inputSettings.evenMergedKeys,
                    ),
                )
            }
            is26PreviewRows -> {
                val ids = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
                val spans = ids.map { scopedStyle.widthScaleFor(it).coerceAtLeast(0.45f) }
                val fallbackGlobal = com.kingzcheung.xime.ui.keyboard.isStandardNineKeyRow1(
                    row1 = ids,
                    customWidths = ids.associateWith { scopedStyle.widthScaleFor(it) },
                )
                resolveRow2PreviewLayout(
                    keys = ids,
                    rawSpans = spans,
                    customStyle = scopedStyle,
                    scope = scopedStyle.geometryScope,
                    fallbackToGlobal = fallbackGlobal,
                )
            }
            else -> null
        }
    }
    val upAlign = when (scopedStyle.upCornerAlign) {
        KeyCustomStyleConfig.CORNER_ALIGN_START -> Alignment.TopStart
        KeyCustomStyleConfig.CORNER_ALIGN_CENTER -> Alignment.TopCenter
        else -> Alignment.TopEnd
    }
    val downAlign = when (scopedStyle.downCornerAlign) {
        KeyCustomStyleConfig.CORNER_ALIGN_END -> Alignment.BottomEnd
        KeyCustomStyleConfig.CORNER_ALIGN_CENTER -> Alignment.BottomCenter
        else -> Alignment.BottomStart
    }
    val rows: List<List<String>> = when (form) {
        KeyboardFormChip.T9 -> listOf(
            listOf("分词", "ABC", "DEF"),
            listOf("GHI", "JKL", "MNO"),
            listOf("PQRS", "TUV", "WXYZ"),
        )
        KeyboardFormChip.FOURTEEN -> listOf(
            listOf("QW", "ER", "TY", "UI", "OP"),
            listOf("AS", "DF", "GH", "JK", "L"),
            listOf("ZX", "CV", "BN", "M"),
        )
        KeyboardFormChip.STROKE -> listOf(
            listOf("一", "丨", "丿"),
            listOf("丶", "乛", "*"),
            listOf("分词", "，", "。"),
        )
        else -> listOf(
            listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"),
            listOf("A", "S", "D", "F", "G", "H", "J", "K", "L"),
            listOf("Z", "X", "C", "V", "B", "N", "M"),
        )
    }
    val rowUnitDp = if (showQwertyCorners) 31.dp else 26.dp
    val totalRows = rows.size + 1
    // 锁死固定总高度：3 排主按键 + 1 排底栏（有数字行时叠加紧凑数字排）；无框/分割框行距归零时由每排 weight 按行高权重分配，绝不抽动。
    val fixedPreviewHeight = rowUnitDp * totalRows + 3.dp * (totalRows - 1) +
        if (showNumberRow) 21.dp + 3.dp else 0.dp
    val rowHeightKeys = listOf(
        KeyCustomStyleConfig.ROW_0,
        KeyCustomStyleConfig.ROW_1,
        KeyCustomStyleConfig.ROW_2,
    )
    fun keySurfaceModifier(corner: androidx.compose.ui.unit.Dp): Modifier = when {
        keyShape.isBorderless -> Modifier
        keyShape.hasDividerFrame -> Modifier.keyDividerFrame(dividerColor)
        else -> Modifier.visualMaterial(visualStyle, corner)
    }

    CompositionLocalProvider(
        LocalUnifiedKeyOverlayHost provides overlayHost,
        LocalKeyCustomStyleConfig provides scopedStyle,
        LocalKeyCustomStyleDark provides effectiveSkinDark,
    ) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(fixedPreviewHeight)
            .clip(RoundedCornerShape(if (keyShape.isSeamless) 8.dp else 0.dp))
            .registerUnifiedKeyOverlayHost(overlayHost),
        verticalArrangement = Arrangement.spacedBy(effectiveGap),
    ) {
        if (showNumberRow) {
            val numRowWeight = scopedStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_NUM, NUMBER_ROW_HEIGHT_WEIGHT).coerceAtLeast(0.4f)
            Row(
                modifier = Modifier.fillMaxWidth().weight(numRowWeight),
                horizontalArrangement = Arrangement.spacedBy(effectiveGap),
            ) {
                numberRowKeys.forEachIndexed { idx, raw ->
                    val styleId = KeyCustomStyleConfig.numberRowKeyId(idx, raw)
                    val perKeySkin = scopedStyle.resolveSkinColors(styleId, isDark, colors.keyBg, colors.keyText)
                    val perKeyCrop = scopedStyle.resolveKeyImageCrop(styleId, isDark)
                    val perKeyImg = rememberStudioSkinImage(
                        scopedStyle.resolveKeyImageFile(styleId, isDark),
                        studioKeyImageBucket(styleId),
                        crop = perKeyCrop,
                        targetAspect = StudioSkinImageManager.defaultKeySkinAspect(styleId),
                    )
                    val perKeyImgAlpha = scopedStyle.resolveKeyImageAlpha(styleId, isDark)
                    val resolvedBg = perKeySkin?.first ?: if (scopedStyle.isTransparentKeysActive) Color.Transparent else colors.keyBg
                    val resolvedText = perKeySkin?.second ?: colors.keyText
                    val keyRadius = cornerFor(styleId)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(keyCapShape(keyRadius))
                            .background(resolvedBg)
                            .drawKeyCapSkinImage(
                                unifiedOverlayImage = scopedStyle.previewUnifiedOverlayForKey(isDark, styleId, unifiedOverlayImg),
                                unifiedOverlayAlpha = unifiedOverlayAlpha,
                                singleKeyImage = perKeyImg,
                                singleKeyAlpha = perKeyImgAlpha,
                                singleKeyBgOverlay = scopedStyle.resolveUnifiedLayeredSingleKeyBg(styleId, isDark, colors.keyBg),
                                unifiedOverlayCrop = scopedStyle.resolveUnifiedKeyOverlayCrop(isDark, styleId),
                                singleKeyCrop = perKeyCrop,
                            )
                            .then(keySurfaceModifier(keyRadius)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            raw,
                            color = resolvedText,
                            fontSize = 9.5.sp,
                            fontWeight = keyWeight,
                            fontFamily = keyFont,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        rows.forEachIndexed { rowIdx, row ->
            val isRow2WithGap = (is26PreviewRows && rowIdx == 1 && row.size == 9) ||
                (form == KeyboardFormChip.FOURTEEN && rowIdx == 1 && row.size == 5)
            val isAlphabeticRow3 = (is26PreviewRows || form == KeyboardFormChip.FOURTEEN) && rowIdx == 2
            val rowWeight = scopedStyle.rowHeightWeight(rowHeightKeys.getOrElse(rowIdx) { KeyCustomStyleConfig.ROW_0 }, 1f).coerceAtLeast(0.4f)
            Row(modifier = Modifier.fillMaxWidth().weight(rowWeight), horizontalArrangement = Arrangement.spacedBy(effectiveGap)) {
                if (isRow2WithGap && row2PreviewLayout != null && row2PreviewLayout.leftSpacerWeight > 0f) {
                    Spacer(Modifier.weight(row2PreviewLayout.leftSpacerWeight))
                }
                if (isAlphabeticRow3) {
                    val shiftSkin = scopedStyle.resolveSkinColors("shift", isDark, colors.specialBg, colors.specialText, isFunctionKey = true)
                    val shiftCrop = scopedStyle.resolveKeyImageCrop("shift", isDark)
                    val shiftImg = rememberStudioSkinImage(
                        scopedStyle.resolveKeyImageFile("shift", isDark),
                        studioKeyImageBucket("shift"),
                        crop = shiftCrop,
                        targetAspect = StudioSkinImageManager.defaultKeySkinAspect("shift"),
                    )
                    val shiftImgAlpha = scopedStyle.resolveKeyImageAlpha("shift", isDark)
                    val shiftRadius = cornerFor("shift")
                    Box(
                        modifier = Modifier
                            .weight(1.5f * scopedStyle.widthScaleFor("shift"))
                            .fillMaxHeight()
                            .clip(keyCapShape(shiftRadius))
                            .background(shiftSkin?.first ?: if (scopedStyle.isTransparentKeysActive) Color.Transparent else colors.specialBg)
                            .drawKeyCapSkinImage(
                                unifiedOverlayImage = scopedStyle.previewUnifiedOverlayForKey(isDark, "shift", unifiedOverlayImg),
                                unifiedOverlayAlpha = unifiedOverlayAlpha,
                                singleKeyImage = shiftImg,
                                singleKeyAlpha = shiftImgAlpha,
                                singleKeyBgOverlay = scopedStyle.resolveUnifiedLayeredSingleKeyBg("shift", isDark, colors.specialBg),
                                unifiedOverlayCrop = scopedStyle.resolveUnifiedKeyOverlayCrop(isDark, "shift"),
                                singleKeyCrop = shiftCrop,
                            )
                            .then(keySurfaceModifier(shiftRadius)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ShiftKeyIcons.Off,
                            contentDescription = "Shift",
                            tint = shiftSkin?.second ?: colors.specialText,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                row.forEachIndexed { colIdx, ch ->
                    val keyId = when {
                        is26PreviewRows || form == KeyboardFormChip.FOURTEEN -> ch.lowercase()
                        form == KeyboardFormChip.T9 -> "${rowIdx * 3 + colIdx + 1}"
                        else -> null
                    }
                    val perKeySkin = keyId?.let { scopedStyle.resolveSkinColors(it, isDark, colors.keyBg, colors.keyText) }
                    val mergedLetterColors = keyId?.let { scopedStyle.resolveMergedLetterColors(it, isDark) }
                    val perKeyCrop = keyId?.let { scopedStyle.resolveKeyImageCrop(it, isDark) }
                    val perKeyImg = keyId?.let {
                        rememberStudioSkinImage(
                            scopedStyle.resolveKeyImageFile(it, isDark),
                            studioKeyImageBucket(it),
                            crop = perKeyCrop,
                            targetAspect = StudioSkinImageManager.defaultKeySkinAspect(it),
                        )
                    }
                    val perKeyImgAlpha = keyId?.let { scopedStyle.resolveKeyImageAlpha(it, isDark) } ?: 1f
                    val resolvedBg = perKeySkin?.first ?: if (scopedStyle.isTransparentKeysActive) Color.Transparent else colors.keyBg
                    val resolvedText = perKeySkin?.second ?: colors.keyText
                    val finalColWeight = when {
                        isRow2WithGap && row2PreviewLayout != null -> row2PreviewLayout.keyWeights[colIdx]
                        form == KeyboardFormChip.FOURTEEN && rowIdx == 2 ->
                            com.kingzcheung.xime.ui.keyboard.letterKeySpan(ch, true, inputSettings.evenMergedKeys) *
                                (keyId?.let { scopedStyle.widthScaleFor(it) } ?: 1f)
                        else -> keyId?.let { scopedStyle.widthScaleFor(it) } ?: 1f
                    }
                    val studioSubColor = scopedStyle.paletteFor(isDark).keySubTextArgb?.let {
                        val c = Color(it)
                        c.copy(alpha = (c.alpha * inputSettings.cornerHintOpacity).coerceIn(0f, 1f))
                    }
                    val keyRadius = cornerFor(keyId)
                    Box(
                        modifier = Modifier
                            .weight(finalColWeight)
                            .fillMaxHeight()
                            .clip(keyCapShape(keyRadius))
                            .background(resolvedBg)
                            .drawKeyCapSkinImage(
                                unifiedOverlayImage = scopedStyle.previewUnifiedOverlayForKey(isDark, keyId, unifiedOverlayImg),
                                unifiedOverlayAlpha = unifiedOverlayAlpha,
                                singleKeyImage = perKeyImg,
                                singleKeyAlpha = perKeyImgAlpha,
                                singleKeyBgOverlay = keyId?.let { scopedStyle.resolveUnifiedLayeredSingleKeyBg(it, isDark, colors.keyBg) },
                                unifiedOverlayCrop = scopedStyle.resolveUnifiedKeyOverlayCrop(isDark, keyId),
                                singleKeyCrop = perKeyCrop,
                            )
                            .then(keySurfaceModifier(keyRadius)),
                        contentAlignment = Alignment.Center,
                    ) {
                        val label = if (is26PreviewRows && !inputSettings.uppercaseKeyLabels) ch.lowercase() else ch
                        if (showQwertyCorners && keyId != null) {
                            val (upActionLabel, downActionLabel) = com.kingzcheung.xime.settings.LetterSwipeBindings.cornerLabels(
                                qwertyActionSwipes, keyId, inputSettings.reverseSymbolSwipe,
                            )
                            val upText = upActionLabel ?: qwertySymbols["up.$keyId"].orEmpty()
                            val downText = downActionLabel ?: qwertySymbols["down.$keyId"].orEmpty()
                            val (upActId, downActId) = com.kingzcheung.xime.settings.LetterSwipeBindings.cornerActionIds(
                                qwertyActionSwipes, keyId, inputSettings.reverseSymbolSwipe,
                            )
                            val upIcon = if (inputSettings.shortcutActionShowIcons) com.kingzcheung.xime.ui.keyboard.ShortcutActionIcons.keyActionIcon(upActId) else null
                            val downIcon = if (inputSettings.shortcutActionShowIcons) com.kingzcheung.xime.ui.keyboard.ShortcutActionIcons.keyActionIcon(downActId) else null
                            val upTint = studioSubColor ?: com.kingzcheung.xime.ui.keyboard.keyHintColor(
                                resolvedText, inputSettings.frostedGlass, 0.6f, inputSettings.cornerHintOpacity,
                            )
                            val downTint = studioSubColor ?: com.kingzcheung.xime.ui.keyboard.keyHintColor(
                                resolvedText, inputSettings.frostedGlass, 0.5f, inputSettings.cornerHintOpacity,
                            )
                            val hintStyle = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 6.5.sp,
                                lineHeight = 7.sp,
                                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                            )
                            Box(Modifier.fillMaxSize().padding(horizontal = 1.5.dp, vertical = 1.dp)) {
                                if (hintsUp && (upIcon != null || upText.isNotEmpty())) {
                                    Box(Modifier.align(upAlign)) {
                                        if (upIcon != null) {
                                            Icon(upIcon, contentDescription = null, tint = upTint, modifier = Modifier.size(7.dp))
                                        } else {
                                            Text(upText, style = hintStyle, color = upTint, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
                                        }
                                    }
                                }
                                PreviewLetterLabel(
                                    label = label,
                                    resolvedText = resolvedText,
                                    mergedLetterColors = mergedLetterColors,
                                    fontSize = (10.5f * keyTextScale).coerceIn(8.5f, 13.5f).sp,
                                    keyWeight = keyWeight,
                                    keyFont = keyFont,
                                    colorFontMonochrome = keyColorFontMonochrome,
                                    modifier = Modifier.align(Alignment.Center),
                                )
                                if (hintsDown && (downIcon != null || downText.isNotEmpty())) {
                                    Box(Modifier.align(downAlign)) {
                                        if (downIcon != null) {
                                            Icon(downIcon, contentDescription = null, tint = downTint, modifier = Modifier.size(7.dp))
                                        } else {
                                            Text(downText, style = hintStyle, color = downTint, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
                                        }
                                    }
                                }
                            }
                        } else {
                            PreviewLetterLabel(
                                label = label,
                                resolvedText = resolvedText,
                                mergedLetterColors = mergedLetterColors,
                                fontSize = (11.5f * keyTextScale).coerceIn(9f, 15f).sp,
                                keyWeight = keyWeight,
                                keyFont = keyFont,
                                colorFontMonochrome = keyColorFontMonochrome,
                            )
                        }
                    }
                }
                if (isAlphabeticRow3) {
                    val delSkin = scopedStyle.resolveSkinColors("delete", isDark, colors.specialBg, colors.specialText, isFunctionKey = true)
                    val delCrop = scopedStyle.resolveKeyImageCrop("delete", isDark)
                    val delImg = rememberStudioSkinImage(
                        scopedStyle.resolveKeyImageFile("delete", isDark),
                        studioKeyImageBucket("delete"),
                        crop = delCrop,
                        targetAspect = StudioSkinImageManager.defaultKeySkinAspect("delete"),
                    )
                    val delImgAlpha = scopedStyle.resolveKeyImageAlpha("delete", isDark)
                    val delFg = delSkin?.second ?: colors.specialText
                    val delRadius = cornerFor("delete")
                    Box(
                        modifier = Modifier
                            .weight(1.5f * scopedStyle.widthScaleFor("delete"))
                            .fillMaxHeight()
                            .clip(keyCapShape(delRadius))
                            .background(delSkin?.first ?: if (scopedStyle.isTransparentKeysActive) Color.Transparent else colors.specialBg)
                            .drawKeyCapSkinImage(
                                unifiedOverlayImage = scopedStyle.previewUnifiedOverlayForKey(isDark, "delete", unifiedOverlayImg),
                                unifiedOverlayAlpha = unifiedOverlayAlpha,
                                singleKeyImage = delImg,
                                singleKeyAlpha = delImgAlpha,
                                singleKeyBgOverlay = scopedStyle.resolveUnifiedLayeredSingleKeyBg("delete", isDark, colors.specialBg),
                                unifiedOverlayCrop = scopedStyle.resolveUnifiedKeyOverlayCrop(isDark, "delete"),
                                singleKeyCrop = delCrop,
                            )
                            .then(keySurfaceModifier(delRadius)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (scopedStyle.showDeleteIcon) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Backspace,
                                contentDescription = "删除",
                                tint = delFg,
                                modifier = Modifier.size(13.dp),
                            )
                        } else {
                            val delLabel = resolveDeletePreviewLabel(scopedStyle, inputSettings)
                            if (delLabel != null) {
                                Text(
                                    delLabel,
                                    color = delFg,
                                    fontSize = 10.sp,
                                    fontWeight = keyWeight,
                                    fontFamily = keyFont,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                if (isRow2WithGap && row2PreviewLayout != null && row2PreviewLayout.rightSpacerWeight > 0f) {
                    Spacer(Modifier.weight(row2PreviewLayout.rightSpacerWeight))
                }
            }
        }

        val bottomRowWeight = scopedStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_BOTTOM, 1f).coerceAtLeast(0.4f)
        PreviewRealBottomRow(
            context = context,
            form = form,
            colors = colors,
            inputSettings = inputSettings,
            customStyle = scopedStyle,
            isDark = isDark,
            effectiveCorner = effectiveCorner,
            effectiveGap = effectiveGap,
            keyWeight = keyWeight,
            keyFont = keyFont,
            unifiedOverlayImg = unifiedOverlayImg,
            unifiedOverlayAlpha = unifiedOverlayAlpha,
            rowModifier = Modifier.fillMaxWidth().weight(bottomRowWeight),
            keySurfaceModifier = { corner -> keySurfaceModifier(corner) },
            isSeamless = keyShape.isSeamless,
            extraSection = extraSection,
        )
    }
    }
}

private data class PreviewBottomKeyItem(
    val id: String,
    val label: String,
    val weight: Float,
    val bg: Color,
    val fg: Color,
    val isFunction: Boolean,
)

@Composable
private fun PreviewRealBottomRow(
    context: Context,
    form: KeyboardFormChip,
    colors: CanvasPalette,
    inputSettings: KeyboardInputPreferences,
    customStyle: KeyCustomStyleConfig,
    isDark: Boolean,
    effectiveCorner: androidx.compose.ui.unit.Dp,
    effectiveGap: androidx.compose.ui.unit.Dp,
    keyWeight: FontWeight,
    keyFont: androidx.compose.ui.text.font.FontFamily?,
    unifiedOverlayImg: androidx.compose.ui.graphics.ImageBitmap?,
    unifiedOverlayAlpha: Float,
    rowModifier: Modifier,
    keySurfaceModifier: (androidx.compose.ui.unit.Dp) -> Modifier,
    isSeamless: Boolean = false,
    extraSection: String? = null,
) {
    val scopedStyle = remember(customStyle, form, extraSection) {
        customStyle.withGeometryScope(previewGeometryScopeForForm(form, extraSection))
    }
    val effectiveSkinDark = scopedStyle.effectiveSkinDark(isDark)
    val isNineGridForm = form == KeyboardFormChip.T9 || form == KeyboardFormChip.STROKE
    val bottom = com.kingzcheung.xime.ui.keyboard.QwertyBottomRowWeights.Standard
    val symbolRawHidden = scopedStyle.isKeyHidden("symbol")
    // 九键/笔画主键盘底排没有逗号和句号（都在左侧符号栏）；隐藏符号键且关闭左栏延伸时 123 移入左栏。
    val symbolVisible = !isNineGridForm && !symbolRawHidden
    val numberVisible = !scopedStyle.isKeyHidden("number") &&
        (!isNineGridForm || !symbolRawHidden || inputSettings.nineGridExtendSideRailWhenSymbolHidden)
    val commaVisible = !isNineGridForm && inputSettings.qwertyCommaKey && !scopedStyle.isKeyHidden("comma")
    val periodVisible = !isNineGridForm && inputSettings.qwertyPeriodKey && !scopedStyle.isKeyHidden("period")
    val languageVisible = !scopedStyle.isKeyHidden("language")

    val spaceCustomLabel = scopedStyle.customSpaceLabel?.takeIf { it.isNotEmpty() }
    val showSpaceBarIcon = spaceCustomLabel == null && scopedStyle.showSpaceIcon
    val spaceLabel = spaceCustomLabel?.takeIf { it.isNotBlank() }.orEmpty()
    val spaceFg = colors.keyText
    val items = if (isNineGridForm) {
        val nineW = com.kingzcheung.xime.ui.keyboard.resolveNineGridBottomRowWeights(
            showNumber = numberVisible,
            showLanguage = languageVisible,
            numberScale = scopedStyle.widthScaleFor("number"),
            languageScale = scopedStyle.widthScaleFor("language"),
            spaceScale = scopedStyle.widthScaleFor("space"),
        )
        buildList {
            if (numberVisible) add(PreviewBottomKeyItem("number", scopedStyle.resolvedNumberLabel(), nineW.number, colors.specialBg, colors.specialText, true))
            if (languageVisible && inputSettings.languageKeyOnLeft) add(PreviewBottomKeyItem("language", "🌐", nineW.language, colors.specialBg, colors.specialText, true))
            add(PreviewBottomKeyItem("space", spaceLabel, nineW.space, colors.keyBg, spaceFg, false))
            if (languageVisible && !inputSettings.languageKeyOnLeft) add(PreviewBottomKeyItem("language", "🌐", nineW.language, colors.specialBg, colors.specialText, true))
        }
    } else {
        val resolved = com.kingzcheung.xime.ui.keyboard.resolveQwertyBottomRowWeights(
            bottom = bottom,
            symbolVisible = symbolVisible,
            numberVisible = numberVisible,
            commaVisible = commaVisible,
            periodVisible = periodVisible,
            languageVisible = languageVisible,
            symbolScale = scopedStyle.widthScaleFor("symbol"),
            numberScale = scopedStyle.widthScaleFor("number"),
            commaScale = scopedStyle.widthScaleFor("comma"),
            periodScale = scopedStyle.widthScaleFor("period"),
            languageScale = scopedStyle.widthScaleFor("language"),
            enterScale = scopedStyle.widthScaleFor("enter"),
            spaceScale = scopedStyle.widthScaleFor("space"),
        )
        buildList {
            if (symbolVisible) add(PreviewBottomKeyItem("symbol", scopedStyle.resolvedSymbolLabel(), resolved.symbol, colors.specialBg, colors.specialText, true))
            if (numberVisible) add(PreviewBottomKeyItem("number", scopedStyle.resolvedNumberLabel(), resolved.number, colors.specialBg, colors.specialText, true))
            if (languageVisible && inputSettings.languageKeyOnLeft) add(PreviewBottomKeyItem("language", "🌐", resolved.language, colors.specialBg, colors.specialText, true))
            if (commaVisible) add(PreviewBottomKeyItem("comma", "，", resolved.comma, colors.keyBg, colors.keyText, false))
            add(PreviewBottomKeyItem("space", spaceLabel, resolved.space, colors.keyBg, spaceFg, false))
            if (periodVisible) add(PreviewBottomKeyItem("period", "。", resolved.period, colors.keyBg, colors.keyText, false))
            if (languageVisible && !inputSettings.languageKeyOnLeft) add(PreviewBottomKeyItem("language", "🌐", resolved.language, colors.specialBg, colors.specialText, true))
            add(PreviewBottomKeyItem("enter", "↵", resolved.enter, colors.enterBg, colors.specialText, true))
        }
    }

    CompositionLocalProvider(
        LocalKeyCustomStyleConfig provides scopedStyle,
        LocalKeyCustomStyleDark provides effectiveSkinDark,
    ) {
    Row(modifier = rowModifier, horizontalArrangement = Arrangement.spacedBy(effectiveGap)) {
        items.forEach { item ->
            val resolvedSkin = scopedStyle.resolveSkinColors(item.id, isDark, item.bg, item.fg, isFunctionKey = item.isFunction)
            val singleCrop = scopedStyle.resolveKeyImageCrop(item.id, isDark)
            val singleImg = rememberStudioSkinImage(
                scopedStyle.resolveKeyImageFile(item.id, isDark),
                studioKeyImageBucket(item.id),
                crop = singleCrop,
                targetAspect = StudioSkinImageManager.defaultKeySkinAspect(item.id),
            )
            val singleImgAlpha = scopedStyle.resolveKeyImageAlpha(item.id, isDark)
            val effectiveBg = resolvedSkin?.first ?: if (scopedStyle.isTransparentKeysActive) Color.Transparent else item.bg
            val effectiveFg = resolvedSkin?.second ?: item.fg
            val itemCorner = if (isSeamless) 0.dp else scopedStyle.resolveCornerRadius(item.id, effectiveCorner).coerceAtMost(14.dp)
            Box(
                modifier = Modifier
                    .weight(item.weight.coerceAtLeast(0.05f))
                    .fillMaxHeight()
                    .clip(keyCapShape(itemCorner))
                    .background(effectiveBg)
                    .drawKeyCapSkinImage(
                        unifiedOverlayImage = scopedStyle.previewUnifiedOverlayForKey(isDark, item.id, unifiedOverlayImg),
                        unifiedOverlayAlpha = unifiedOverlayAlpha,
                        singleKeyImage = singleImg,
                        singleKeyAlpha = singleImgAlpha,
                        singleKeyBgOverlay = scopedStyle.resolveUnifiedLayeredSingleKeyBg(item.id, isDark, item.bg),
                        unifiedOverlayCrop = scopedStyle.resolveUnifiedKeyOverlayCrop(isDark, item.id),
                        singleKeyCrop = singleCrop,
                    )
                    .then(keySurfaceModifier(itemCorner)),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    item.id == "language" -> Icon(
                        imageVector = Icons.Default.Language,
                        contentDescription = "切换语言",
                        tint = effectiveFg,
                        modifier = Modifier.size(14.dp),
                    )
                    item.id == "space" && showSpaceBarIcon -> Icon(
                        imageVector = Icons.Default.SpaceBar,
                        contentDescription = "空格",
                        tint = effectiveFg,
                        modifier = Modifier.size(14.dp),
                    )
                    item.label.isNotEmpty() -> Text(
                        item.label,
                        color = effectiveFg,
                        fontSize = 10.5.sp,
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
}

/* ========================================================================== */
/* 可复用配置包导出/导入弹窗（支持皮肤 + 自定义布局自由勾选）                     */
/* ========================================================================== */

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ZonePackageExportDialog(
    context: Context,
    customStyle: KeyCustomStyleConfig,
    prefRev: Int,
    busy: Boolean,
    onDismiss: () -> Unit,
    onShare: (SkinExportOptions) -> Unit,
    onSaveFile: (SkinExportOptions) -> Unit,
) {
    val exportStats = remember(customStyle) { StudioSkinPackageManager.computeExportStats(context, customStyle) }
    val savedCustomLayouts = remember(prefRev) {
        runCatching { CustomKeyboardLayouts.load(context) }.getOrDefault(emptyList())
    }
    var skinName by remember { mutableStateOf("我的自定义配置") }
    var includeStyle by remember { mutableStateOf(true) }
    var includeAppearance by remember { mutableStateOf(true) }
    var includeGeometry by remember { mutableStateOf(true) }
    var includeFonts by remember { mutableStateOf(exportStats.fontCount > 0) }
    var includeKeySounds by remember { mutableStateOf(false) }
    var includeCustomLayouts by remember { mutableStateOf(savedCustomLayouts.isNotEmpty()) }
    var selectedLayoutIds by remember(savedCustomLayouts) { mutableStateOf(savedCustomLayouts.map { it.id }.toSet()) }
    val effectiveLayoutIds = if (includeCustomLayouts) selectedLayoutIds else emptySet()
    val hasAnySelection = includeStyle || includeAppearance || includeGeometry ||
        (includeFonts && exportStats.fontCount > 0) ||
        (includeKeySounds && exportStats.keySoundCount > 0) ||
        effectiveLayoutIds.isNotEmpty()
    fun buildOpts() = SkinExportOptions(
        skinName = skinName.trim().ifEmpty { "自定义配置包" },
        includeStyle = includeStyle,
        includeAppearance = includeAppearance,
        includeGeometry = includeGeometry,
        includeFonts = includeFonts && exportStats.fontCount > 0,
        includeKeySounds = includeKeySounds && exportStats.keySoundCount > 0,
        customLayoutIds = effectiveLayoutIds,
        customGeometryOnly = !includeStyle && !includeAppearance && effectiveLayoutIds.isNotEmpty(),
    )
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("导出皮肤与布局配置包 (.zip)") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = skinName,
                    onValueChange = { skinName = it.take(36) },
                    label = { Text("配置包名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                StudioSwitchRow("包含配色、贴图、编码区与悬浮语音皮肤", "当前引用 ${exportStats.imageCount} 张贴图（${exportStats.formattedImageSize()}）", includeStyle) { includeStyle = it }
                StudioSwitchRow("附带基础主题、玻璃、字号与留白预设", "含键盘背景图、底部留白与快捷按钮配置", includeAppearance) { includeAppearance = it }
                if (includeAppearance && (exportStats.skippedGifBackground || exportStats.skippedSlideCount > 0)) {
                    val skippedDesc = buildList {
                        if (exportStats.skippedGifBackground) add("GIF 动图背景")
                        if (exportStats.skippedSlideCount > 0) add("${exportStats.skippedSlideCount} 张轮播图片")
                    }.joinToString("与")
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    ) {
                        Text(
                            text = "提示：当前背景包含$skippedDesc。为控制分享包体积，超过 16 MB 的动图背景（含轮播图）不会打入压缩包；16 MB 以内的动图背景可正常导出。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
                StudioSwitchRow("包含单键宽窄与行高几何", "含自定义布局独立功能键尺寸", includeGeometry) { includeGeometry = it }
                if (exportStats.fontCount > 0) {
                    StudioSwitchRow("包含自定义字体（${exportStats.fontCount} 个，${exportStats.formattedFontSize()}）", "群内轻分享可关闭", includeFonts) { includeFonts = it }
                }
                if (exportStats.keySoundCount > 0) {
                    val packSuffix = exportStats.keySoundPackName?.let { "$it，" }.orEmpty()
                    StudioSwitchRow(
                        "包含自定义按键音效（${packSuffix}${exportStats.keySoundCount} 项，${exportStats.formattedKeySoundSize()}）",
                        "含默认按键音与单键自定义音效，群内轻分享可关闭",
                        includeKeySounds,
                    ) { includeKeySounds = it }
                }
                if (savedCustomLayouts.isNotEmpty()) {
                    StudioSwitchRow("包含自定义布局（已选 ${effectiveLayoutIds.size}/${savedCustomLayouts.size}）", "连同键位、键宽与自定义符号一起打包", includeCustomLayouts) { includeCustomLayouts = it }
                    if (includeCustomLayouts) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            savedCustomLayouts.forEach { layout ->
                                val checked = layout.id in selectedLayoutIds
                                SettingsChoiceChip(
                                    selected = checked,
                                    onClick = { selectedLayoutIds = if (checked) selectedLayoutIds - layout.id else selectedLayoutIds + layout.id },
                                    label = { Text(layout.name) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(enabled = !busy && hasAnySelection, onClick = { onShare(buildOpts()) }) { Text("直接分享") }
                Button(enabled = !busy && hasAnySelection, onClick = { onSaveFile(buildOpts()) }) { Text("保存到文件") }
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ZonePackageImportDialog(
    preview: SkinImportPreview,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (SkinImportOptions) -> Unit,
) {
    var applyStyle by remember(preview) { mutableStateOf(preview.hasStyle) }
    var applyAppearance by remember(preview) { mutableStateOf(preview.appearance != null) }
    var applyBottomLift by remember(preview) { mutableStateOf(false) }
    var applyGeometry by remember(preview) { mutableStateOf(preview.hasGeometry) }
    var applyFonts by remember(preview) {
        mutableStateOf(preview.fontFiles.isNotEmpty() || preview.hasTypography || preview.hasStyle || preview.appearance != null)
    }
    var applyKeySounds by remember(preview) { mutableStateOf(preview.hasKeySounds) }
    var applyCustomLayouts by remember(preview) { mutableStateOf(preview.hasCustomLayouts) }
    var selectedLayoutIndices by remember(preview) { mutableStateOf(preview.customLayouts.indices.toSet()) }
    var backupCurrent by remember(preview) { mutableStateOf(false) }
    val effectiveIndices = if (applyCustomLayouts) selectedLayoutIndices else emptySet()
    val willOverwriteLook = (applyStyle && preview.hasStyle) ||
        (applyAppearance && preview.appearance != null) ||
        (applyGeometry && preview.hasGeometry) ||
        (applyFonts && (preview.fontFiles.isNotEmpty() || preview.hasTypography || preview.hasStyle || preview.appearance != null))
    val hasSelection = (applyStyle && preview.hasStyle) ||
        (applyAppearance && preview.appearance != null) ||
        (applyBottomLift && preview.appearance?.hasBottomLiftSettings == true) ||
        (applyGeometry && preview.hasGeometry) ||
        (applyFonts && (preview.fontFiles.isNotEmpty() || preview.hasTypography)) ||
        (applyKeySounds && preview.hasKeySounds) ||
        effectiveIndices.isNotEmpty()
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("导入配置包「${preview.skinName}」") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (preview.hasStyle || preview.appearance != null) {
                    SkinPackageVisualPreviewCard(preview = preview)
                }
                if (preview.hasStyle) {
                    val styleSubtitle = if (preview.hasVoicePadSkin) {
                        "含悬浮语音条 / 单钮球独立皮肤；关闭则保留当前配色与贴图"
                    } else {
                        "关闭则保留当前配色与贴图"
                    }
                    StudioSwitchRow("套用配色、贴图、贴纸与编码区样式", styleSubtitle, applyStyle) { applyStyle = it }
                }
                if (preview.appearance != null) StudioSwitchRow("套用基础主题、视觉样式与玻璃/圆角预设", "关闭则保留当前主题与视觉样式", applyAppearance) { applyAppearance = it }
                if (preview.appearance?.hasBottomLiftSettings == true) StudioSwitchRow("套用底部留白与底栏快捷按钮", "含高度与左右快捷按钮", applyBottomLift) { applyBottomLift = it }
                if (preview.hasGeometry) StudioSwitchRow("套用单键宽窄与行高几何", "关闭则保留当前键宽", applyGeometry) { applyGeometry = it }
                if (preview.fontFiles.isNotEmpty()) {
                    StudioSwitchRow("导入并套用包内字体（${preview.fontFiles.size} 个）", "关闭则保留当前字体", applyFonts) { applyFonts = it }
                } else if (preview.hasTypography) {
                    StudioSwitchRow("套用包内字重与字体排版设置", "关闭则保留当前字体排版", applyFonts) { applyFonts = it }
                } else if (preview.hasStyle || preview.appearance != null) {
                    StudioSwitchRow("同步清除原皮肤字体（恢复默认）", "此皮肤包不含自定义字体，开启后不沿用上一套皮肤的字体", applyFonts) { applyFonts = it }
                }
                if (preview.hasKeySounds) {
                    val packLabel = preview.keySoundPackName?.let { "（$it）" }.orEmpty()
                    StudioSwitchRow(
                        "导入并启用包内按键音效$packLabel",
                        "保存为独立音效方案并立即启用，不覆盖现有方案",
                        applyKeySounds,
                    ) { applyKeySounds = it }
                }
                if (preview.hasCustomLayouts) {
                    StudioSwitchRow("导入自定义布局（已选 ${effectiveIndices.size}/${preview.customLayouts.size}）", "自动避开重名，不会覆盖现有布局", applyCustomLayouts) { applyCustomLayouts = it }
                    if (applyCustomLayouts) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            preview.customLayouts.forEachIndexed { idx, item ->
                                val checked = idx in selectedLayoutIndices
                                SettingsChoiceChip(
                                    selected = checked,
                                    onClick = { selectedLayoutIndices = if (checked) selectedLayoutIndices - idx else selectedLayoutIndices + idx },
                                    label = { Text(item.layout.name) },
                                )
                            }
                        }
                    }
                }
                if (willOverwriteLook) {
                    StudioSwitchRow(
                        "导入前备份当前皮肤到本地保存位",
                        "建议自调过皮肤时开启，避免覆盖后无法恢复",
                        backupCurrent,
                    ) { backupCurrent = it }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && hasSelection,
                onClick = {
                    onConfirm(
                        SkinImportOptions(
                            applyStyle = applyStyle,
                            applyAppearance = applyAppearance,
                            applyBottomLift = applyBottomLift,
                            applyGeometry = applyGeometry,
                            applyFonts = applyFonts,
                            applyKeySounds = applyKeySounds && preview.hasKeySounds,
                            applyCustomLayouts = applyCustomLayouts && effectiveIndices.isNotEmpty(),
                            selectedLayoutIndices = effectiveIndices,
                            backupCurrentBeforeApply = backupCurrent && willOverwriteLook,
                        ),
                    )
                },
            ) { Text(if (busy) "导入中…" else "确认导入") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") } },
    )
}
