package com.kingzcheung.xime.ui.keyboard

/**
 * 九键、笔画、数字键盘共用的骨架：左栏 | 主键区 | 右栏。
 * 键盘本身和「按键符号」编辑页的布局示意都从这里取宽高比例，改了这里两边一起变，编辑页画出的位置和键盘对得上。
 */
internal object NineGridFrame {
    /** 左栏、主键区、右栏的宽度比（总权重 6，左右各占 1/6 ≈ 16.67%，与 6 列符号键盘严丝合缝）。 */
    const val SIDE = 1f
    const val MAIN = 4f
    const val ACTION = 1f
    /** 等效单位列数：总宽 6 份中主键区占 4 份放 3 列，6 * 3 / 4 = 4.5。 */
    const val UNIT_COLUMNS = 6f * 3f / 4f
    /** 九键、笔画左栏：上面三排高是符号面板，最下一排是 !@# 键。 */
    const val SIDE_PANEL_ROWS = 3f
    /** 九键、笔画最下一排：123 | 空格 | 语言（合计 = MAIN = 4f）。 */
    const val BOTTOM_MODE = 1f
    const val BOTTOM_SPACE = 2f
    const val BOTTOM_LANGUAGE = 1f
    /** 左栏符号面板一屏放几格，多出的上下滑。 */
    const val SIDE_VISIBLE_SLOTS = 4
}

/** 弹性行解算结果：固定槽按比例保持原宽（空间不足时等比缩减），差值优先由弹性槽吸收。 */
internal data class ElasticRowSolution(
    val elastic: Float,
    val otherScale: Float,
)

internal fun solveElasticRow(
    total: Float,
    otherSum: Float,
    minElastic: Float,
    elasticScale: Float = 1f,
    nominalElastic: Float = (total - otherSum).coerceAtLeast(minElastic.coerceIn(0.5f, total)),
): ElasticRowSolution {
    val safeMin = minElastic.coerceIn(0.5f, total)
    val baseElastic: Float
    val otherScale: Float
    if (total - otherSum >= safeMin || otherSum <= 1e-4f) {
        baseElastic = (total - otherSum).coerceAtLeast(safeMin)
        otherScale = 1f
    } else {
        baseElastic = safeMin
        otherScale = (total - safeMin).coerceAtLeast(0.05f) / otherSum
    }
    // 未显式调节弹性键（elasticScale == 1f）时完全保持自动吸收；
    // 用户显式拖动弹性键滑杆时按默认标尺格宽缩放，避免被其余键挤到 minElastic 后缩放手感跟着缩水。
    val elastic = if (kotlin.math.abs(elasticScale - 1f) <= 0.005f) {
        baseElastic
    } else {
        (nominalElastic.coerceAtLeast(safeMin) * elasticScale).coerceAtLeast(0.5f)
    }
    return ElasticRowSolution(elastic = elastic, otherScale = otherScale)
}

internal data class NineGridBottomWeights(
    val number: Float,
    val language: Float,
    val space: Float,
)

/** 九键 / 笔画底排权重（守恒 NineGridFrame.MAIN = 4f）：123 与语言键增减优先由空格吸收。 */
internal fun resolveNineGridBottomRowWeights(
    showNumber: Boolean,
    showLanguage: Boolean,
    numberScale: Float,
    languageScale: Float,
    spaceScale: Float = 1f,
    modeBase: Float = NineGridFrame.BOTTOM_MODE,
    languageBase: Float = NineGridFrame.BOTTOM_LANGUAGE,
    total: Float = NineGridFrame.MAIN,
): NineGridBottomWeights {
    val defaultOther = (if (showNumber) modeBase else 0f) + (if (showLanguage) languageBase else 0f)
    val nominalSpace = (total - defaultOther).coerceAtLeast(1f)
    val rawNumber = if (showNumber) modeBase * numberScale else 0f
    val rawLanguage = if (showLanguage) languageBase * languageScale else 0f
    val sol = solveElasticRow(
        total = total,
        otherSum = rawNumber + rawLanguage,
        minElastic = 1f,
        elasticScale = spaceScale,
        nominalElastic = nominalSpace,
    )
    return NineGridBottomWeights(
        number = rawNumber * sol.otherScale,
        language = rawLanguage * sol.otherScale,
        space = sol.elastic,
    )
}

internal data class NumberBottomWeights(
    val mode1: Float,
    val mode2: Float,
    val zero: Float,
    val fourth: Float,
    val enter: Float,
)

/** 数字键盘底排权重（守恒 6f）：!@# / 返回 / . / 空格 / 回车增减优先由 0 键吸收。 */
internal fun resolveNumberBottomRowWeights(
    baseMode1: Float,
    baseMode2: Float,
    baseZero: Float,
    baseFourth: Float,
    baseEnter: Float,
    mode1Scale: Float,
    mode2Scale: Float,
    zeroScale: Float,
    fourthScale: Float,
    enterScale: Float,
    hasMode2: Boolean = true,
): NumberBottomWeights {
    val rawMode1 = baseMode1 * mode1Scale
    val rawMode2 = if (hasMode2) baseMode2 * mode2Scale else 0f
    val rawFourth = baseFourth * fourthScale
    val rawEnter = baseEnter * enterScale
    val total = baseMode1 + (if (hasMode2) baseMode2 else 0f) + baseZero + baseFourth + baseEnter
    val sol = solveElasticRow(total = total, otherSum = rawMode1 + rawMode2 + rawFourth + rawEnter, minElastic = 1f, elasticScale = zeroScale)
    return NumberBottomWeights(
        mode1 = rawMode1 * sol.otherScale,
        mode2 = rawMode2 * sol.otherScale,
        zero = sol.elastic,
        fourth = rawFourth * sol.otherScale,
        enter = rawEnter * sol.otherScale,
    )
}

internal data class SymbolBottomWeights(
    val back: Float,
    val number: Float,
    val strip: Float,
    val enter: Float,
)

/** 符号键盘底栏权重（守恒 leftGridBaseWeight + rightRailBaseWeight = 6f）：中文 / 123 / 回车增减优先由分类栏吸收。 */
internal fun resolveSymbolBottomRowWeights(
    baseBack: Float,
    baseNumber: Float,
    baseStrip: Float,
    baseEnter: Float,
    backScale: Float,
    numberScale: Float,
    stripScale: Float,
    enterScale: Float,
): SymbolBottomWeights {
    val rawBack = baseBack * backScale
    val rawNumber = baseNumber * numberScale
    val rawEnter = baseEnter * enterScale
    val total = baseBack + baseNumber + baseStrip + baseEnter
    val sol = solveElasticRow(total = total, otherSum = rawBack + rawNumber + rawEnter, minElastic = 1f, elasticScale = stripScale)
    return SymbolBottomWeights(
        back = rawBack * sol.otherScale,
        number = rawNumber * sol.otherScale,
        strip = sol.elastic,
        enter = rawEnter * sol.otherScale,
    )
}

/**
 * 手写键盘的骨架：画板 + 右侧一列（删除 + 手写侧栏三格），底下一排和 26 键底排同权重；
 * 全屏手写时右侧一列收起，底部多一排（手写展开栏六格 + 删除）。键盘和「按键符号 › 手写」的示意都从这里取。
 */
internal object HandwritingFrame {
    val bottom: QwertyBottomRowWeights get() = QwertyBottomRowWeights.Standard
    /** 底排占整块高度的比例；右侧一列每格和它一样高（删除 + 三格 = 画板高）。 */
    const val FOOTER_FRACTION = 0.2f
    /** 右侧一列、全屏时那一排的删除键宽：和回车一样宽，占整宽的比例。 */
    val sideKeyFraction: Float get() = bottom.enter / bottom.total

    /** 底排从左到右：!@#、123、全屏（全屏时是收起，占 26 键标点键的位置）、空格、语言、回车。 */
    fun bottomKeys(expanded: Boolean): List<Pair<String, Float>> = listOf(
        "symbol" to bottom.mode, "number" to bottom.mode,
        (if (expanded) "collapse" else "expand") to bottom.punctuation,
        "space" to bottom.space, "ime_switch" to bottom.language, "enter" to bottom.enter)
}
