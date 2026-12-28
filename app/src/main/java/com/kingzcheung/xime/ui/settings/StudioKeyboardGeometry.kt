package com.kingzcheung.xime.ui.settings

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import com.kingzcheung.xime.settings.KeyCustomStyleConfig
import com.kingzcheung.xime.settings.KeyboardHeightProfiles
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.StudioSkinImageBucket
import com.kingzcheung.xime.ui.keyboard.KeyVisualPolicy
import com.kingzcheung.xime.ui.keyboard.KeyboardGridBottomMargin
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.NUMBER_ROW_HEIGHT_WEIGHT
import com.kingzcheung.xime.ui.keyboard.NineGridFrame
import com.kingzcheung.xime.ui.keyboard.QwertyBottomRowWeights
import com.kingzcheung.xime.ui.keyboard.candidateBarHeightDp
import com.kingzcheung.xime.ui.keyboard.candidateBarScale
import com.kingzcheung.xime.ui.keyboard.fourteenHomeRowLastKeyToEdge
import com.kingzcheung.xime.ui.keyboard.isStandardNineKeyRow1
import com.kingzcheung.xime.ui.keyboard.keyboardGridMetrics
import com.kingzcheung.xime.ui.keyboard.letterKeySpan
import com.kingzcheung.xime.ui.keyboard.nominalQwertySpaceWeight
import com.kingzcheung.xime.ui.keyboard.numberKeyboardWeights
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.resolveNineGridBottomRowWeights
import com.kingzcheung.xime.ui.keyboard.resolveQwertyBottomRowWeights
import com.kingzcheung.xime.ui.keyboard.resolveRow2GapLayout
import com.kingzcheung.xime.ui.theme.KeyShapes
import kotlin.math.roundToInt

/**
 * 皮肤工坊与真实键盘共享的 4 排按键区几何尺寸（扣除候选栏高度与外边距，单一数据源）。
 * 统一供给：按键页交互预览行高、底行权重、单键贴图裁剪比例、整图按键覆盖裁剪比例。
 */
internal data class StudioKeyBodyMetrics(
    val screenWidthDp: Float,
    val totalHeightDp: Float,
    val bodyHeightDp: Float,
    val innerWidthDp: Float,
    val innerHeightDp: Float,
    val gutterXDp: Float,
    val gapXDp: Float,
    val gapYDp: Float,
) {
    /** 整图按键皮肤覆盖在 4 排按键主体（不含候选栏）上的真实宽高比。 */
    fun unifiedOverlayAspectRatio(): Float =
        (innerWidthDp / innerHeightDp.coerceAtLeast(1f)).coerceIn(1.1f, 2.8f)

    /** 真实键盘 4 排单行键帽高度（dp，已按行高权重分配并扣除行间距）。 */
    fun rowCapHeightsDp(customStyle: KeyCustomStyleConfig): List<Float> {
        val weights = listOf(
            customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_0, 1f).coerceAtLeast(0.4f),
            customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_1, 1f).coerceAtLeast(0.4f),
            customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_2, 1f).coerceAtLeast(0.4f),
            customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_BOTTOM, 1f).coerceAtLeast(0.4f),
        )
        val totalW = weights.sum().coerceAtLeast(0.1f)
        return weights.map { w ->
            (innerHeightDp * (w / totalW) - gapYDp).coerceAtLeast(24f)
        }
    }

    /** 预览卡片内 4 排等比缩放后的行高（dp 整数），使预览 4 排纵横比与真键盘保持一致。 */
    fun previewRowHeightsIntDp(
        customStyle: KeyCustomStyleConfig,
        previewWidthDp: Float = (screenWidthDp - 56f).coerceAtLeast(220f),
    ): List<Int> {
        val scale = (previewWidthDp / innerWidthDp.coerceAtLeast(1f)).coerceIn(0.65f, 1.0f)
        return rowCapHeightsDp(customStyle).map { h ->
            (h * scale).roundToInt().coerceIn(42, 80)
        }
    }
}

/** 与真键盘 KeyboardLayout 完全一致的底排按键可见性与归一化权重。 */
internal data class StudioBottomRowWeights(
    val symbol: Float,
    val number: Float,
    val comma: Float,
    val space: Float,
    val period: Float,
    val language: Float,
    val enter: Float,
    val symbolVisible: Boolean,
    val numberVisible: Boolean,
    val commaVisible: Boolean,
    val periodVisible: Boolean,
    val languageVisible: Boolean,
) {
    val totalWeight: Float
        get() = (symbol + number + comma + space + period + language + enter).coerceAtLeast(0.01f)

    /** 查询底排某按键占整行宽度的真实比例；若该键当前已隐藏则返回 null。 */
    fun widthFractionOf(keyId: String): Float? {
        val w = when (keyId) {
            "symbol" -> if (symbolVisible) symbol else 0f
            "number" -> if (numberVisible) number else 0f
            "comma" -> if (commaVisible) comma else 0f
            "space" -> space
            "period" -> if (periodVisible) period else 0f
            "language" -> if (languageVisible) language else 0f
            "enter" -> enter
            else -> return null
        }
        return if (w > 0f) w / totalWeight else null
    }
}

/** 计算与真键盘 KeyboardLayout 一致的 4 排按键主体几何参数（纯函数，可直接单测）。 */
internal fun resolveStudioKeyBodyMetrics(
    screenWidthDp: Float,
    totalHeightDp: Float,
    wideKeys: Boolean,
    seamless: Boolean,
    growthSpacing: Pair<Float?, Float?>? = null,
    numberKeyboardT9: Boolean = false,
): StudioKeyBodyMetrics {
    val safeW = screenWidthDp.coerceAtLeast(300f)
    val safeTotalH = totalHeightDp.coerceAtLeast(160f)
    val barScale = candidateBarScale(safeW, safeTotalH)
    val bodyHeightDp = (safeTotalH - candidateBarHeightDp(barScale)).coerceAtLeast(160f)
    // 数字键盘实盘已切回 T9 间距与列宽（NumberKeyboardLayout），皮肤工坊裁切必须用同一套策略。
    val policyKind = if (numberKeyboardT9) KeyVisualPolicy.T9 else KeyVisualPolicy.Qwerty
    val basePolicy = if (wideKeys) policyKind.widened() else policyKind
    val effectivePolicy = if (seamless) basePolicy.copy(minGutter = 0f) else basePolicy
    val insetFloor = when {
        seamless -> 0f
        wideKeys -> minOf(8f, KeyVisualPolicy.WideKeysGutter)
        else -> 8f
    }
    val panelMetrics = keyboardGridMetrics(
        policy = effectivePolicy,
        availableWidthDp = safeW,
        availableHeightDp = bodyHeightDp,
        columns = if (numberKeyboardT9) NineGridFrame.UNIT_COLUMNS else 10f,
        rows = 4f,
        verticalInsetDp = if (seamless) 0f else 8f,
        allowShrink = false,
        horizontalInsetDp = insetFloor,
        applyGutter = true,
        widthFraction = 1f,
        growthSpacing = if (seamless) (0f to 0f) else growthSpacing,
    )
    val topSpace = if (seamless) 0f else panelMetrics.topSpaceDp
    val bottomSpace = if (seamless) 0f else panelMetrics.bottomSpaceDp
    val innerWidthDp = (safeW - 2f * panelMetrics.gutterX).coerceAtLeast(1f)
    val innerHeightDp = (bodyHeightDp - topSpace - bottomSpace - KeyboardGridBottomMargin.value).coerceAtLeast(1f)
    val gapXDp = ((panelMetrics.insetX ?: 0f) * 2f).coerceAtLeast(0f)
    val gapYDp = ((panelMetrics.insetY ?: 0f) * 2f).coerceAtLeast(0f)
    return StudioKeyBodyMetrics(
        screenWidthDp = safeW,
        totalHeightDp = safeTotalH,
        bodyHeightDp = bodyHeightDp,
        innerWidthDp = innerWidthDp,
        innerHeightDp = innerHeightDp,
        gutterXDp = panelMetrics.gutterX,
        gapXDp = gapXDp,
        gapYDp = gapYDp,
    )
}

/**
 * 计算与真键盘 KeyboardLayout 完全一致的底排权重：
 * 隐藏的符号/数字/逗号/句号/语言键不再占宽，其剩余宽度如实分配给空格键。
 */
internal data class WidthRulerPreset(val label: String, val unitWidth: Float)

internal data class StudioWidthRuler(
    val baseUnitWidth: Float,
    val minUnitWidth: Float,
    val maxUnitWidth: Float,
    val presets: List<WidthRulerPreset>,
    val unitDescription: String,
) {
    fun toUnitWidth(widthScale: Float): Float = (baseUnitWidth * widthScale).coerceIn(minUnitWidth, maxUnitWidth)

    fun toWidthScale(unitWidth: Float): Float =
        (unitWidth / baseUnitWidth).coerceIn(KeyCustomStyleConfig.MIN_WIDTH_SCALE, KeyCustomStyleConfig.MAX_WIDTH_SCALE)

    /** 某预设在当前键 0.01 widthScale 量化步长下实际落点的单位宽度。 */
    fun snappedUnitWidth(preset: WidthRulerPreset): Float {
        val snappedScale = (toWidthScale(preset.unitWidth) * 100f).roundToInt() / 100f
        return toUnitWidth(snappedScale)
    }

    /** 判定当前键宽是否恰好落在某预设对应的 0.01 量化档位上，避免小数取整导致邻档误亮或点击后不亮。 */
    fun isAtPreset(unitWidth: Float, preset: WidthRulerPreset): Boolean =
        kotlin.math.abs(unitWidth - snappedUnitWidth(preset)) < 0.001f
}

/**
 * 统一单键「宽窄比例」滑杆标尺（底层仍存相对 widthScale，零迁移无损兼容旧配置）：
 * - 26 键 / 14 键 / 自定义布局：1.00 = 1 个字母键宽（10% 行宽）；
 * - 九键 / 数字 / 笔画：1.00 = 侧栏宽（1/6）；
 * - 合并双字母键、数字行等基准不固定的按键返回 null，保留相对倍率滑杆。
 */
internal fun resolveStudioWidthRuler(
    keyId: String,
    scope: String?,
    customStyle: KeyCustomStyleConfig? = null,
    inputSettings: KeyboardInputPreferences? = null,
    numberKeyboardSpacePosition: com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition =
        com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RIGHT,
): StudioWidthRuler? {
    val isNineGrid = scope in setOf(
        KeyCustomStyleConfig.SCOPE_NUMBER,
        KeyCustomStyleConfig.SCOPE_T9,
        KeyCustomStyleConfig.SCOPE_STROKE,
        KeyCustomStyleConfig.SCOPE_SYMBOL,
    )
    if (isNineGrid) {
        val digitUnit = NineGridFrame.MAIN / 3f
        val nineGridDefaultSpace = if (scope == KeyCustomStyleConfig.SCOPE_T9 || scope == KeyCustomStyleConfig.SCOPE_STROKE) {
            val symbolHidden = customStyle?.isKeyHidden("symbol") == true
            val showBottomNumber = customStyle?.isKeyHidden("number") != true &&
                (!symbolHidden || inputSettings?.nineGridExtendSideRailWhenSymbolHidden == true)
            val showLanguage = customStyle?.isKeyHidden("language") != true
            val other = (if (showBottomNumber) NineGridFrame.BOTTOM_MODE else 0f) +
                (if (showLanguage) NineGridFrame.BOTTOM_LANGUAGE else 0f)
            (NineGridFrame.MAIN - other).coerceAtLeast(1f)
        } else {
            NineGridFrame.BOTTOM_SPACE
        }
        val base = when {
            scope == KeyCustomStyleConfig.SCOPE_SYMBOL && keyId == "_symbol_category" -> 3f
            scope == KeyCustomStyleConfig.SCOPE_SYMBOL && keyId in setOf("delete", "space", "symbol_lock", "back", "number", "enter") ->
                NineGridFrame.SIDE
            scope == KeyCustomStyleConfig.SCOPE_NUMBER && keyId == "space" -> when (numberKeyboardSpacePosition) {
                com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RIGHT -> NineGridFrame.ACTION
                com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.DOT -> digitUnit
                com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RETURN -> digitUnit
            }
            scope == KeyCustomStyleConfig.SCOPE_NUMBER && keyId == "period" ->
                if (numberKeyboardSpacePosition == com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.DOT) NineGridFrame.ACTION else digitUnit
            scope == KeyCustomStyleConfig.SCOPE_NUMBER && keyId == "back" ->
                if (numberKeyboardSpacePosition == com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RETURN) NineGridFrame.ACTION else NineGridFrame.SIDE
            scope == KeyCustomStyleConfig.SCOPE_NUMBER && (keyId == "0" || (keyId.length == 1 && keyId[0] in '1'..'9')) ->
                digitUnit
            keyId == "space" -> nineGridDefaultSpace
            keyId in setOf("side_number", "side_t9", "side_stroke", "delete", "at", "symbol", "number", "back", "enter", "language", "reset") ->
                NineGridFrame.SIDE
            else -> return null
        }
        val minU = base * KeyCustomStyleConfig.MIN_WIDTH_SCALE
        val maxU = base * KeyCustomStyleConfig.MAX_WIDTH_SCALE
        val candidates = if (keyId == "space" && (scope == KeyCustomStyleConfig.SCOPE_T9 || scope == KeyCustomStyleConfig.SCOPE_STROKE)) {
            listOf(WidthRulerPreset("默认", base))
        } else {
            buildList {
                add(WidthRulerPreset("侧栏", NineGridFrame.SIDE))
                add(WidthRulerPreset("数字格", digitUnit))
                add(WidthRulerPreset("空格", NineGridFrame.BOTTOM_SPACE))
                if (scope == KeyCustomStyleConfig.SCOPE_SYMBOL) {
                    add(WidthRulerPreset("分类栏", 3f))
                }
            }.filter { it.unitWidth in (minU - 0.005f)..(maxU + 0.005f) }
        }
        return StudioWidthRuler(base, minU, maxU, candidates, "1.00 = 侧栏宽（1/6）")
    }

    if (scope !in setOf(null, KeyCustomStyleConfig.SCOPE_FOURTEEN, KeyCustomStyleConfig.SCOPE_CUSTOM)) return null
    val bottom = QwertyBottomRowWeights.Standard
    val nominalSpace = nominalQwertySpaceWeight(
        bottom = bottom,
        symbolVisible = customStyle?.isKeyHidden("symbol") != true,
        numberVisible = customStyle?.isKeyHidden("number") != true,
        commaVisible = (inputSettings?.qwertyCommaKey ?: true) && customStyle?.isKeyHidden("comma") != true,
        periodVisible = (inputSettings?.qwertyPeriodKey ?: true) && customStyle?.isKeyHidden("period") != true,
        languageVisible = customStyle?.isKeyHidden("language") != true,
    )
    val base = when {
        keyId == "shift" || keyId == "delete" -> 1.5f
        keyId == "symbol" || keyId == "number" -> bottom.mode
        keyId == "comma" || keyId == "period" -> bottom.punctuation
        keyId == "language" -> bottom.language
        keyId == "enter" -> bottom.enter
        keyId == "space" -> nominalSpace
        keyId.length == 1 && keyId[0].isLetter() -> 1.0f
        else -> return null
    }
    val minU = base * KeyCustomStyleConfig.MIN_WIDTH_SCALE
    val maxU = base * KeyCustomStyleConfig.MAX_WIDTH_SCALE
    val candidates = when (keyId) {
        "space" -> listOf(WidthRulerPreset("默认", nominalSpace))
        // enter 自身即 1.70，省略相距仅 0.03 的「侧栏 1.67」刻度以免两条细线粘连。
        "enter" -> listOf(
            WidthRulerPreset("字母", 1.0f),
            WidthRulerPreset("!@#", bottom.mode),
            WidthRulerPreset("Shift/删", 1.5f),
            WidthRulerPreset("回车", bottom.enter),
        ).filter { it.unitWidth in (minU - 0.005f)..(maxU + 0.005f) }
        else -> listOf(
            WidthRulerPreset("字母", 1.0f),
            WidthRulerPreset("!@#", bottom.mode),
            WidthRulerPreset("Shift/删", 1.5f),
            WidthRulerPreset("侧栏", 10f / 6f),
            WidthRulerPreset("回车", bottom.enter),
        ).filter { it.unitWidth in (minU - 0.005f)..(maxU + 0.005f) }
    }
    return StudioWidthRuler(base, minU, maxU, candidates, "1.00 = 1 个字母键宽")
}

internal fun resolveStudioBottomRowWeights(
    bodyMetrics: StudioKeyBodyMetrics,
    bottomWeights: QwertyBottomRowWeights,
    customStyle: KeyCustomStyleConfig,
    inputSettings: KeyboardInputPreferences,
): StudioBottomRowWeights {
    val symbolVisible = !customStyle.isKeyHidden("symbol")
    val numberVisible = !customStyle.isKeyHidden("number")
    val languageVisible = bottomWeights.language > 0f && !customStyle.isKeyHidden("language")
    val commaVisible = inputSettings.qwertyCommaKey && !customStyle.isKeyHidden("comma")
    val periodVisible = inputSettings.qwertyPeriodKey && !customStyle.isKeyHidden("period")

    val resolved = resolveQwertyBottomRowWeights(
        bottom = bottomWeights,
        symbolVisible = symbolVisible,
        numberVisible = numberVisible,
        commaVisible = commaVisible,
        periodVisible = periodVisible,
        languageVisible = languageVisible,
        symbolScale = customStyle.widthScaleFor("symbol"),
        numberScale = customStyle.widthScaleFor("number"),
        commaScale = customStyle.widthScaleFor("comma"),
        periodScale = customStyle.widthScaleFor("period"),
        languageScale = customStyle.widthScaleFor("language"),
        enterScale = customStyle.widthScaleFor("enter"),
        spaceScale = customStyle.widthScaleFor("space"),
    )
    return StudioBottomRowWeights(
        symbol = resolved.symbol,
        number = resolved.number,
        comma = resolved.comma,
        space = resolved.space,
        period = resolved.period,
        language = resolved.language,
        enter = resolved.enter,
        symbolVisible = symbolVisible,
        numberVisible = numberVisible,
        commaVisible = commaVisible,
        periodVisible = periodVisible,
        languageVisible = languageVisible,
    )
}

/**
 * 计算单键独立贴图裁剪框的真实宽高比：
 * - 复用 [bodyMetrics] 扣除候选栏后的真实单排键高与列宽；
 * - 底排按键（symbol/number/comma/space/period/language/enter）直接读取 [bottomRow] 真实占比；
 * - 若当前正在编辑已隐藏的底排键，则按其恢复显示后的默认占比兜底。
 */
internal fun resolveStudioSingleKeyAspectRatio(
    keyId: String,
    bodyMetrics: StudioKeyBodyMetrics,
    bottomRow: StudioBottomRowWeights,
    customStyle: KeyCustomStyleConfig,
    bottomWeights: QwertyBottomRowWeights = QwertyBottomRowWeights.Standard,
    numberRowKeyCount: Int = 10,
    numberKeyboardSpacePosition: com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition =
        com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RIGHT,
): Float {
    val rowCapHeights = bodyMetrics.rowCapHeightsDp(customStyle)
    val scopeName = customStyle.geometryScope
    val isWideGrid = scopeName in setOf("t9", "number", "stroke") ||
        keyId.startsWith("t9_") || keyId.startsWith("stroke_") ||
        (keyId.length == 1 && keyId[0] in '0'..'9')
    val isMergedGrid = scopeName in setOf(KeyCustomStyleConfig.SCOPE_FOURTEEN, "luan17") ||
        (keyId.length == 2 && keyId.all { it.isLetter() })
    val isBottomKey = keyId in setOf("symbol", "number", "comma", "space", "period", "language", "enter")
    val numWeights = if (scopeName == "number") numberKeyboardWeights() else null
    val numTotal = numWeights?.let { (it.side + it.main + it.action).coerceAtLeast(0.01f) }

    val cellW = when {
        keyId.startsWith("numrow_") -> bodyMetrics.innerWidthDp / numberRowKeyCount.coerceAtLeast(1).toFloat()
        numWeights != null && numTotal != null && keyId == "0" ->
            bodyMetrics.innerWidthDp * (numWeights.zero / numTotal) * customStyle.widthScaleFor(keyId)
        numWeights != null && numTotal != null && keyId.length == 1 && keyId[0] in '1'..'9' ->
            bodyMetrics.innerWidthDp * ((numWeights.main / 3f) / numTotal) * customStyle.widthScaleFor(keyId)
        numWeights != null && numTotal != null && keyId == "period" -> {
            val w = if (numberKeyboardSpacePosition == com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.DOT) numWeights.action else numWeights.fourthBottom
            bodyMetrics.innerWidthDp * (w / numTotal) * customStyle.widthScaleFor(keyId)
        }
        numWeights != null && numTotal != null && keyId == "space" -> {
            val w = when (numberKeyboardSpacePosition) {
                com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RIGHT -> numWeights.action
                com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.DOT -> numWeights.fourthBottom
                com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RETURN -> numWeights.bottomMode2
            }
            bodyMetrics.innerWidthDp * (w / numTotal) * customStyle.widthScaleFor(keyId)
        }
        numWeights != null && numTotal != null && keyId == "back" -> {
            val w = if (numberKeyboardSpacePosition == com.kingzcheung.xime.ui.keyboard.NumberKeyboardSpacePosition.RETURN) numWeights.action else numWeights.side
            bodyMetrics.innerWidthDp * (w / numTotal) * customStyle.widthScaleFor(keyId)
        }
        numWeights != null && numTotal != null && keyId == "enter" ->
            bodyMetrics.innerWidthDp * (numWeights.enter / numTotal) * customStyle.widthScaleFor(keyId)
        isBottomKey && isWideGrid -> {
            val baseFrac = when (keyId) {
                "space" -> 0.40f
                "enter" -> 0.18f
                "language" -> 0.14f
                else -> 0.18f
            }
            bodyMetrics.innerWidthDp * baseFrac * customStyle.widthScaleFor(keyId)
        }
        isBottomKey -> {
            val frac = bottomRow.widthFractionOf(keyId) ?: run {
                val fallbackW = when (keyId) {
                    "symbol", "number" -> bottomWeights.mode
                    "comma", "period" -> bottomWeights.punctuation
                    "language" -> bottomWeights.language.coerceAtLeast(1f)
                    "enter" -> bottomWeights.enter
                    else -> bottomWeights.space
                } * customStyle.widthScaleFor(keyId)
                (fallbackW / bottomWeights.total).coerceIn(0.08f, 0.75f)
            }
            bodyMetrics.innerWidthDp * frac
        }
        keyId == "shift" || keyId == "delete" ->
            bodyMetrics.innerWidthDp * (if (isWideGrid) 0.18f else 0.15f) * customStyle.widthScaleFor(keyId)
        isWideGrid -> bodyMetrics.innerWidthDp * 0.22f * customStyle.widthScaleFor(keyId)
        isMergedGrid -> bodyMetrics.innerWidthDp * 0.20f * customStyle.widthScaleFor(keyId)
        else -> (bodyMetrics.innerWidthDp / 10f) * customStyle.widthScaleFor(keyId)
    }

    val rowIndex = when {
        keyId.startsWith("numrow_") -> -1
        isBottomKey -> 3
        keyId == "shift" || keyId == "delete" -> 2
        else -> 0
    }
    val capH = if (rowIndex < 0) {
        val numW = customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_NUM, NUMBER_ROW_HEIGHT_WEIGHT).coerceAtLeast(0.4f)
        val totalW = numW +
            customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_0, 1f).coerceAtLeast(0.4f) +
            customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_1, 1f).coerceAtLeast(0.4f) +
            customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_2, 1f).coerceAtLeast(0.4f) +
            customStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_BOTTOM, 1f).coerceAtLeast(0.4f)
        (bodyMetrics.innerHeightDp * (numW / totalW) - bodyMetrics.gapYDp).coerceAtLeast(24f)
    } else rowCapHeights[rowIndex]
    val insetDp = (customStyle.geometryFor(keyId)?.visualInsetDp ?: 0f).coerceIn(0f, 6f)
    val finalW = (cellW - bodyMetrics.gapXDp - insetDp * 2f).coerceAtLeast(16f)
    val finalH = (capH - insetDp * 2f).coerceAtLeast(16f)
    return (finalW / finalH).coerceIn(STUDIO_MIN_CROP_ASPECT, STUDIO_MAX_CROP_ASPECT)
}

@Composable
internal fun rememberStudioKeyBodyMetrics(
    context: Context,
    inputSettings: KeyboardInputPreferences = rememberKeyboardInputPreferences(),
    numberKeyboardT9: Boolean = false,
): StudioKeyBodyMetrics {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.toFloat().coerceAtLeast(300f)
    val seamless = KeyShapes.current.isSeamless
    return remember(context, screenWidthDp, inputSettings.wideKeys, seamless, numberKeyboardT9) {
        val totalHeightDp = KeyboardHeightProfiles.fixed(context, landscape = false).toFloat()
        val growthSpacing = if (seamless) (0f to 0f) else KeysConfigHelper.getKeyboardKeyConfig().spacingFor("number")
        resolveStudioKeyBodyMetrics(
            screenWidthDp = screenWidthDp,
            totalHeightDp = totalHeightDp,
            wideKeys = inputSettings.wideKeys,
            seamless = seamless,
            growthSpacing = growthSpacing,
            numberKeyboardT9 = numberKeyboardT9,
        )
    }
}


/**
 * 九键与笔画预览共用的骨架计划（直接引用真键盘 [NineGridFrame] 权重与合并回车规则，消除预览双回车与比例分叉）。
 */
internal data class NineGridRightSlot(
    val keyId: String,
    val label: String,
    val rowSpan: Int,
    val special: Boolean,
)

internal data class NineGridPreviewPlan(
    val sideWeight: Float = NineGridFrame.SIDE,
    val mainWeight: Float = NineGridFrame.MAIN,
    val actionWeight: Float = NineGridFrame.ACTION,
    val bottomModeWeight: Float = NineGridFrame.BOTTOM_MODE,
    val bottomSpaceWeight: Float = NineGridFrame.BOTTOM_SPACE,
    val bottomLanguageWeight: Float = NineGridFrame.BOTTOM_LANGUAGE,
    val sidePanelRowSpan: Int,
    val showSymbolKey: Boolean,
    val showLeftNumberKey: Boolean = false,
    val showBottomNumberKey: Boolean = true,
    val rightSlots: List<NineGridRightSlot>,
) {
    fun heightForSpan(rowHeightDp: Int, gapDp: Int, span: Int): Int =
        rowHeightDp * span + gapDp * (span - 1).coerceAtLeast(0)
}

internal fun resolveNineGridPreviewPlan(
    mergeZeroIntoEnter: Boolean,
    symbolHidden: Boolean,
    enterLabel: String,
    numberHidden: Boolean = false,
    extendSideRailWhenSymbolHidden: Boolean = true,
): NineGridPreviewPlan {
    val numberInLeftRail = symbolHidden && !numberHidden && !extendSideRailWhenSymbolHidden
    val hasBottomLeftModeKey = !symbolHidden || numberInLeftRail
    val rightSlots = if (mergeZeroIntoEnter) {
        listOf(
            NineGridRightSlot("delete", "⌫", rowSpan = 1, special = true),
            NineGridRightSlot("reset", "重输", rowSpan = 1, special = true),
            NineGridRightSlot("enter", enterLabel, rowSpan = 2, special = true),
        )
    } else {
        listOf(
            NineGridRightSlot("delete", "⌫", rowSpan = 1, special = true),
            NineGridRightSlot("reset", "重输", rowSpan = 1, special = true),
            NineGridRightSlot("0", "0", rowSpan = 1, special = false),
            NineGridRightSlot("enter", enterLabel, rowSpan = 1, special = true),
        )
    }
    return NineGridPreviewPlan(
        sidePanelRowSpan = if (hasBottomLeftModeKey) 3 else 4,
        showSymbolKey = !symbolHidden,
        showLeftNumberKey = numberInLeftRail,
        showBottomNumberKey = !numberHidden && !numberInLeftRail,
        rightSlots = rightSlots,
    )
}

/** 根据按键视觉角色选择静态/动态贴图解码预算，避免普通单键按整屏背景规格解码（16x 像素浪费）。 */
internal fun studioKeyImageBucket(keyId: String?): StudioSkinImageBucket = when (keyId) {
    "space", "enter", "side_t9", "side_stroke", "side_number" -> StudioSkinImageBucket.KEY_WIDE
    else -> StudioSkinImageBucket.KEY
}

/** 复用键盘级整图位图的同时遵守单键 `hideUnifiedOverlay` 隐藏规则。 */
internal fun KeyCustomStyleConfig.previewUnifiedOverlayForKey(
    isDark: Boolean,
    keyId: String?,
    sharedUnifiedImage: androidx.compose.ui.graphics.ImageBitmap?,
): androidx.compose.ui.graphics.ImageBitmap? =
    if (sharedUnifiedImage != null && resolveUnifiedKeyOverlayFile(isDark, keyId) != null) sharedUnifiedImage else null

/**
 * 归一化键盘按键轮廓单元（0..1 相对按键主体区域），统一供给：
 * 1) 整图按键皮肤裁剪弹窗（StudioSkinEditorDialog）的按键参考轮廓；
 * 2) 背景图编辑页预览（ThemeKeyboardPreview）的实时键盘排布。
 * 单一数据源确保预览轮廓与真实键盘的布局、数字行、第二排留白、隐藏底排键、合并回车完全一致。
 */
internal data class StudioOutlineCell(
    val keyId: String,
    val label: String,
    val xFraction: Float,
    val yFraction: Float,
    val widthFraction: Float,
    val heightFraction: Float,
    val isSpecial: Boolean = false,
    val isEnter: Boolean = false,
)

private data class OutlineRowItem(
    val keyId: String,
    val label: String,
    val weight: Float,
    val isSpecial: Boolean = false,
    val isEnter: Boolean = false,
    val isSpacer: Boolean = false,
)

internal data class Row2PreviewLayout(
    val leftSpacerWeight: Float,
    val keyWeights: List<Float>,
    val rightSpacerWeight: Float,
)

/**
 * 统一计算预览中第二排左右留白与按键权重（对齐实盘 KeyboardLayout 的作用域、回退规则与 14 键默认 L 贴边逻辑）。
 */
internal fun resolveRow2PreviewLayout(
    keys: List<String>,
    rawSpans: List<Float>,
    customStyle: KeyCustomStyleConfig,
    scope: String?,
    fallbackToGlobal: Boolean,
    defaultExtendLastKeyToEdge: Boolean = false,
    rawInsetWeight: Float = 0.5f,
): Row2PreviewLayout {
    val row2Style = customStyle.withGeometryScope(scope)
    val gap = resolveRow2GapLayout(
        leftMode = row2Style.effectiveRow2LeftGapMode(fallbackToGlobal),
        rightMode = row2Style.effectiveRow2RightGapMode(fallbackToGlobal),
        rawStartInsetDp = rawInsetWeight,
        rawEndInsetDp = rawInsetWeight,
        defaultExtendLastKeyToEdge = defaultExtendLastKeyToEdge,
    )
    val leftSpacer = if (gap.startInsetDp > 0f && !gap.extendFirstKeyToEdge) gap.startInsetDp else 0f
    val rightSpacer = if (gap.endInsetDp > 0f && !gap.extendLastKeyToEdge) gap.endInsetDp else 0f
    val innerTotal = (10f - leftSpacer - rightSpacer -
        (if (gap.extendFirstKeyToEdge) gap.startInsetDp else 0f) -
        (if (gap.extendLastKeyToEdge) gap.endInsetDp else 0f)).coerceAtLeast(1f)
    val rawSum = rawSpans.sum().coerceAtLeast(0.01f)
    val weights = keys.indices.map { idx ->
        val inner = rawSpans[idx] / rawSum * innerTotal
        inner +
            (if (idx == 0 && gap.extendFirstKeyToEdge) gap.startInsetDp else 0f) +
            (if (idx == keys.lastIndex && gap.extendLastKeyToEdge) gap.endInsetDp else 0f)
    }
    return Row2PreviewLayout(leftSpacer, weights, rightSpacer)
}

/**
 * 返回预览形态对应的单键皮肤/几何作用域（与 KeyboardLayout / T9KeyboardLayout / StrokeKeyboardLayout 一致）。
 */
internal fun previewGeometryScopeForForm(
    form: KeyboardFormChip,
    extraSection: String? = null,
): String? = when (form) {
    KeyboardFormChip.FOURTEEN -> KeyCustomStyleConfig.SCOPE_FOURTEEN
    KeyboardFormChip.CUSTOM -> KeyCustomStyleConfig.SCOPE_CUSTOM
    KeyboardFormChip.T9 -> KeyCustomStyleConfig.SCOPE_T9
    KeyboardFormChip.STROKE -> KeyCustomStyleConfig.SCOPE_STROKE
    else -> extraSection?.takeIf { it.isNotBlank() }?.let(KeyCustomStyleConfig::sectionScope)
}

/**
 * 对齐 SwipeableIconKeyButton 关闭删除图标时的显示规则：
 * 优先自定义文字（纯空格表示留空），其次上滑动作提示（受 hideFunctionKeyHints 控制）。
 */
internal fun resolveDeletePreviewLabel(
    customStyle: KeyCustomStyleConfig,
    inputSettings: KeyboardInputPreferences? = null,
): String? {
    val customLabel = customStyle.customDeleteLabel?.takeIf { it.isNotEmpty() }
    if (customLabel != null) return customLabel.takeIf { it.isNotBlank() }
    if (inputSettings == null || inputSettings.hideFunctionKeyHints) return null
    return inputSettings.effectiveDeleteSwipeTop.keyCapHint?.takeIf { it.isNotBlank() }
}

internal fun buildStudioKeyboardOutlineCells(
    form: KeyboardFormChip,
    customStyle: KeyCustomStyleConfig,
    inputSettings: KeyboardInputPreferences,
    bodyMetrics: StudioKeyBodyMetrics,
    showNumberRow: Boolean = inputSettings.numberRow,
    t9MergeZeroIntoEnter: Boolean = inputSettings.t9MergeZeroIntoEnter,
    strokeMergeZeroIntoEnter: Boolean = inputSettings.strokeMergeZeroIntoEnter,
): List<StudioOutlineCell> {
    val scopedStyle = customStyle.withGeometryScope(previewGeometryScopeForForm(form))
    val cells = mutableListOf<StudioOutlineCell>()
    val r0W = scopedStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_0, 1f).coerceAtLeast(0.4f)
    val r1W = scopedStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_1, 1f).coerceAtLeast(0.4f)
    val r2W = scopedStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_2, 1f).coerceAtLeast(0.4f)
    val r3W = scopedStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_BOTTOM, 1f).coerceAtLeast(0.4f)

    if (form == KeyboardFormChip.T9 || form == KeyboardFormChip.STROKE) {
        val isT9 = form == KeyboardFormChip.T9
        val mergeZero = if (isT9) t9MergeZeroIntoEnter else strokeMergeZeroIntoEnter
        val symbolHidden = scopedStyle.isKeyHidden("symbol")
        val numberHidden = scopedStyle.isKeyHidden("number")
        val languageHidden = scopedStyle.isKeyHidden("language")
        val plan = resolveNineGridPreviewPlan(
            mergeZeroIntoEnter = mergeZero,
            symbolHidden = symbolHidden,
            enterLabel = "↵",
            numberHidden = numberHidden,
            extendSideRailWhenSymbolHidden = inputSettings.nineGridExtendSideRailWhenSymbolHidden,
        )
        val totalColW = plan.sideWeight + plan.mainWeight + plan.actionWeight
        val sideWFrac = plan.sideWeight / totalColW
        val mainWFrac = plan.mainWeight / totalColW
        val actionWFrac = plan.actionWeight / totalColW
        val rowWeights = listOf(r0W, r1W, r2W, r3W)
        val totalRowW = rowWeights.sum().coerceAtLeast(0.1f)
        val rowTops = FloatArray(4)
        val rowHeights = FloatArray(4)
        var accY = 0f
        for (i in 0 until 4) {
            rowTops[i] = accY
            rowHeights[i] = rowWeights[i] / totalRowW
            accY += rowHeights[i]
        }
        // 左侧标点/符号侧栏：符号键隐藏时占满 4 排，否则占前 3 排 + 第 4 排符号键
        val sideSpanH = (0 until plan.sidePanelRowSpan).sumOf { rowHeights[it].toDouble() }.toFloat()
        cells += StudioOutlineCell(
            keyId = if (isT9) "side_t9" else "side_stroke",
            label = "符",
            xFraction = 0f,
            yFraction = rowTops[0],
            widthFraction = sideWFrac,
            heightFraction = sideSpanH,
            isSpecial = true,
        )
        if (plan.showSymbolKey) {
            cells += StudioOutlineCell(
                keyId = "symbol",
                label = scopedStyle.resolvedSymbolLabel(),
                xFraction = 0f,
                yFraction = rowTops[3],
                widthFraction = sideWFrac,
                heightFraction = rowHeights[3],
                isSpecial = true,
            )
        } else if (plan.showLeftNumberKey) {
            cells += StudioOutlineCell(
                keyId = "number",
                label = scopedStyle.resolvedNumberLabel(),
                xFraction = 0f,
                yFraction = rowTops[3],
                widthFraction = sideWFrac,
                heightFraction = rowHeights[3],
                isSpecial = true,
            )
        }
        // 中间 3x3 宫格
        val gridLabels = if (isT9) {
            listOf(
                listOf("分词", "ABC", "DEF"),
                listOf("GHI", "JKL", "MNO"),
                listOf("PQRS", "TUV", "WXYZ"),
            )
        } else {
            listOf(
                listOf("一", "丨", "丿"),
                listOf("丶", "乛", "*"),
                listOf("分词", "，", "。"),
            )
        }
        val cellW = mainWFrac / 3f
        for (r in 0 until 3) {
            for (c in 0 until 3) {
                cells += StudioOutlineCell(
                    keyId = "${if (isT9) "t9" else "stroke"}_${r * 3 + c + 1}",
                    label = gridLabels[r][c],
                    xFraction = sideWFrac + c * cellW,
                    yFraction = rowTops[r],
                    widthFraction = cellW,
                    heightFraction = rowHeights[r],
                )
            }
        }
        // 中间底排（123 / 空格 / 语言）：与真键盘共用弹性行解算（空格优先吸收增减量）
        val nineBottomW = resolveNineGridBottomRowWeights(
            showNumber = plan.showBottomNumberKey,
            showLanguage = !languageHidden,
            numberScale = scopedStyle.widthScaleFor("number"),
            languageScale = scopedStyle.widthScaleFor("language"),
            spaceScale = scopedStyle.widthScaleFor("space"),
            modeBase = plan.bottomModeWeight,
            languageBase = plan.bottomLanguageWeight,
            total = plan.bottomModeWeight + plan.bottomSpaceWeight + plan.bottomLanguageWeight,
        )
        val bottomItems = buildList {
            if (plan.showBottomNumberKey) add(OutlineRowItem("number", scopedStyle.resolvedNumberLabel(), nineBottomW.number, isSpecial = true))
            add(OutlineRowItem("space", "空格", nineBottomW.space))
            if (!languageHidden) add(OutlineRowItem("language", "🌐", nineBottomW.language, isSpecial = true))
        }
        val bottomSum = bottomItems.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(0.01f)
        var bx = sideWFrac
        bottomItems.forEach { item ->
            val w = mainWFrac * (item.weight / bottomSum)
            cells += StudioOutlineCell(
                keyId = item.keyId,
                label = item.label,
                xFraction = bx,
                yFraction = rowTops[3],
                widthFraction = w,
                heightFraction = rowHeights[3],
                isSpecial = item.isSpecial,
            )
            bx += w
        }
        // 右侧动作列（删除 / 重输 / 0 / 回车，合并 0 时回车跨 2 排）
        var rCursor = 0
        plan.rightSlots.forEach { slot ->
            val spanEnd = (rCursor + slot.rowSpan).coerceAtMost(4)
            val spanH = (rCursor until spanEnd).sumOf { rowHeights[it].toDouble() }.toFloat()
            cells += StudioOutlineCell(
                keyId = slot.keyId,
                label = slot.label,
                xFraction = sideWFrac + mainWFrac,
                yFraction = rowTops[rCursor.coerceAtMost(3)],
                widthFraction = actionWFrac,
                heightFraction = spanH,
                isSpecial = slot.special,
                isEnter = slot.keyId == "enter",
            )
            rCursor = spanEnd
        }
        return cells
    }

    val isFourteen = form == KeyboardFormChip.FOURTEEN
    val includeNumRow = showNumberRow
    val numRowKeys = if (includeNumRow) inputSettings.numberRowKeys().ifEmpty {
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
    } else emptyList()

    val rows = mutableListOf<Pair<Float, List<OutlineRowItem>>>()
    if (includeNumRow) {
        val numRowW = scopedStyle.rowHeightWeight(KeyCustomStyleConfig.ROW_NUM, NUMBER_ROW_HEIGHT_WEIGHT).coerceAtLeast(0.4f)
        rows += numRowW to numRowKeys.mapIndexed { idx, raw ->
            OutlineRowItem(KeyCustomStyleConfig.numberRowKeyId(idx, raw), raw, 1f)
        }
    }
    if (isFourteen) {
        val evenMerged = inputSettings.evenMergedKeys
        rows += r0W to listOf("QW", "ER", "TY", "UI", "OP").map { k ->
            OutlineRowItem(k.lowercase(), k, letterKeySpan(k, true, evenMerged) * scopedStyle.widthScaleFor(k.lowercase()))
        }
        val row2Keys = listOf("AS", "DF", "GH", "JK", "L")
        val row2Spans = row2Keys.map { k ->
            (letterKeySpan(k, true, evenMerged) * scopedStyle.widthScaleFor(k.lowercase())).coerceAtLeast(0.45f)
        }
        val row2Layout = resolveRow2PreviewLayout(
            keys = row2Keys,
            rawSpans = row2Spans,
            customStyle = scopedStyle,
            scope = KeyCustomStyleConfig.SCOPE_FOURTEEN,
            fallbackToGlobal = false,
            defaultExtendLastKeyToEdge = fourteenHomeRowLastKeyToEdge(true, row2Keys, evenMerged),
        )
        rows += r1W to buildList {
            if (row2Layout.leftSpacerWeight > 0f) add(OutlineRowItem("_gap_l", "", row2Layout.leftSpacerWeight, isSpacer = true))
            row2Keys.forEachIndexed { idx, k ->
                add(OutlineRowItem(k.lowercase(), k, row2Layout.keyWeights[idx]))
            }
            if (row2Layout.rightSpacerWeight > 0f) add(OutlineRowItem("_gap_r", "", row2Layout.rightSpacerWeight, isSpacer = true))
        }
        rows += r2W to buildList {
            add(OutlineRowItem("shift", "⇧", 1.5f * scopedStyle.widthScaleFor("shift"), isSpecial = true))
            listOf("ZX", "CV", "BN", "M").forEach { k ->
                add(OutlineRowItem(k.lowercase(), k, letterKeySpan(k, true, evenMerged) * scopedStyle.widthScaleFor(k.lowercase())))
            }
            add(OutlineRowItem("delete", "⌫", 1.5f * scopedStyle.widthScaleFor("delete"), isSpecial = true))
        }
    } else {
        rows += r0W to listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P").map { k ->
            val id = k.lowercase()
            OutlineRowItem(id, if (inputSettings.uppercaseKeyLabels) k else id, scopedStyle.widthScaleFor(id))
        }
        val row2Letters = listOf("A", "S", "D", "F", "G", "H", "J", "K", "L")
        val row2Ids = row2Letters.map { it.lowercase() }
        val row2Scope = scopedStyle.geometryScope
        val row2Spans = row2Ids.map { scopedStyle.widthScaleFor(it).coerceAtLeast(0.45f) }
        val fallbackGlobal = isStandardNineKeyRow1(
            row1 = row2Ids,
            customWidths = row2Ids.associateWith { scopedStyle.widthScaleFor(it) },
        )
        val row2Layout = resolveRow2PreviewLayout(
            keys = row2Ids,
            rawSpans = row2Spans,
            customStyle = scopedStyle,
            scope = row2Scope,
            fallbackToGlobal = fallbackGlobal,
        )
        rows += r1W to buildList {
            if (row2Layout.leftSpacerWeight > 0f) add(OutlineRowItem("_gap_l", "", row2Layout.leftSpacerWeight, isSpacer = true))
            row2Letters.forEachIndexed { idx, k ->
                val id = row2Ids[idx]
                add(OutlineRowItem(id, if (inputSettings.uppercaseKeyLabels) k else id, row2Layout.keyWeights[idx]))
            }
            if (row2Layout.rightSpacerWeight > 0f) add(OutlineRowItem("_gap_r", "", row2Layout.rightSpacerWeight, isSpacer = true))
        }
        rows += r2W to buildList {
            add(OutlineRowItem("shift", "⇧", 1.5f * scopedStyle.widthScaleFor("shift"), isSpecial = true))
            listOf("Z", "X", "C", "V", "B", "N", "M").forEach { k ->
                val id = k.lowercase()
                add(OutlineRowItem(id, if (inputSettings.uppercaseKeyLabels) k else id, scopedStyle.widthScaleFor(id)))
            }
            add(OutlineRowItem("delete", "⌫", 1.5f * scopedStyle.widthScaleFor("delete"), isSpecial = true))
        }
    }

    val bottom = resolveStudioBottomRowWeights(
        bodyMetrics = bodyMetrics,
        bottomWeights = QwertyBottomRowWeights.Standard,
        customStyle = scopedStyle,
        inputSettings = inputSettings,
    )
    rows += r3W to buildList {
        if (bottom.symbolVisible) add(OutlineRowItem("symbol", scopedStyle.resolvedSymbolLabel(), bottom.symbol, isSpecial = true))
        if (bottom.numberVisible) add(OutlineRowItem("number", scopedStyle.resolvedNumberLabel(), bottom.number, isSpecial = true))
        if (bottom.languageVisible && inputSettings.languageKeyOnLeft) {
            add(OutlineRowItem("language", "🌐", bottom.language, isSpecial = true))
        }
        if (bottom.commaVisible) add(OutlineRowItem("comma", "，", bottom.comma))
        add(OutlineRowItem("space", "空格", bottom.space))
        if (bottom.periodVisible) add(OutlineRowItem("period", "。", bottom.period))
        if (bottom.languageVisible && !inputSettings.languageKeyOnLeft) {
            add(OutlineRowItem("language", "🌐", bottom.language, isSpecial = true))
        }
        add(OutlineRowItem("enter", "↵", bottom.enter, isSpecial = true, isEnter = true))
    }

    val totalRowWeight = rows.sumOf { it.first.toDouble() }.toFloat().coerceAtLeast(0.1f)
    var curY = 0f
    rows.forEach { (rowW, items) ->
        val rowH = rowW / totalRowWeight
        val colSum = items.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(0.01f)
        var curX = 0f
        items.forEach { item ->
            val wFrac = item.weight / colSum
            if (!item.isSpacer) {
                cells += StudioOutlineCell(
                    keyId = item.keyId,
                    label = item.label,
                    xFraction = curX,
                    yFraction = curY,
                    widthFraction = wFrac,
                    heightFraction = rowH,
                    isSpecial = item.isSpecial,
                    isEnter = item.isEnter,
                )
            }
            curX += wFrac
        }
        curY += rowH
    }
    return cells
}
