package com.kingzcheung.xime.ui.keyboard

internal data class QwertyBottomRowWeights(
    val mode: Float, val punctuation: Float, val space: Float, val language: Float, val enter: Float,
    val modeCount: Int = 2,
) {
    val total: Float get() = mode * modeCount + punctuation + space + language + enter
    companion object {
        // 总权重10：逗号、地球各占1个字母键；符号/数字入口各加宽20%。
        val Standard = QwertyBottomRowWeights(1.2f, 1f, 3.9f, 1f, 1.7f)
        val Legacy = QwertyBottomRowWeights(0.7f, 0.6f, 3f, 0.8f, 1.2f)
    }
}

internal data class ResolvedQwertyBottomWeights(
    val symbol: Float,
    val number: Float,
    val comma: Float,
    val space: Float,
    val period: Float,
    val language: Float,
    val enter: Float,
)

/**
 * 当前可见底排键均为默认宽窄时，空格对应的真实默认权重（如 26/14 键全键可见为 2.90，而非未扣双标点的 3.90）。
 */
internal fun nominalQwertySpaceWeight(
    bottom: QwertyBottomRowWeights,
    symbolVisible: Boolean,
    numberVisible: Boolean,
    commaVisible: Boolean,
    periodVisible: Boolean,
    languageVisible: Boolean,
    minSpaceWeight: Float = 1f,
): Float {
    val defaultOtherSum =
        (if (symbolVisible) bottom.mode else 0f) +
            (if (numberVisible) bottom.mode else 0f) +
            (if (commaVisible) bottom.punctuation else 0f) +
            (if (periodVisible) bottom.punctuation else 0f) +
            (if (languageVisible) bottom.language else 0f) +
            bottom.enter
    return (bottom.total - defaultOtherSum).coerceAtLeast(minSpaceWeight)
}

/**
 * 统一解析 26 键 / 14 键 / 自定义布局底排实际权重（基准总权重守恒为 [bottom].total = 10.0）：
 * - 非空格键按各自 widthScale 保持绝对占比，不因同排某个键加宽而互相挤窄，也能与上排 Shift/字母对齐；
 * - 隐藏键腾出的份额以及非空格键增减的差值，全部优先由空格吸收（不低于 [minSpaceWeight]）；
 * - 仅当空格已压到 [minSpaceWeight] 仍放不下时，才对非空格键等比缩减，保证总和仍为 [bottom].total；
 * - 用户显式调整空格自身倍率（[spaceScale] != 1f）时，按 [nominalQwertySpaceWeight] * [spaceScale] 解算。
 */
internal fun resolveQwertyBottomRowWeights(
    bottom: QwertyBottomRowWeights,
    symbolVisible: Boolean,
    numberVisible: Boolean,
    commaVisible: Boolean,
    periodVisible: Boolean,
    languageVisible: Boolean,
    symbolScale: Float,
    numberScale: Float,
    commaScale: Float,
    periodScale: Float,
    languageScale: Float,
    enterScale: Float,
    spaceScale: Float = 1f,
    minSpaceWeight: Float = 1f,
): ResolvedQwertyBottomWeights {
    val nominalSpace = nominalQwertySpaceWeight(
        bottom = bottom,
        symbolVisible = symbolVisible,
        numberVisible = numberVisible,
        commaVisible = commaVisible,
        periodVisible = periodVisible,
        languageVisible = languageVisible,
        minSpaceWeight = minSpaceWeight,
    )
    val rawSymbol = if (symbolVisible) bottom.mode * symbolScale else 0f
    val rawNumber = if (numberVisible) bottom.mode * numberScale else 0f
    val rawComma = if (commaVisible) bottom.punctuation * commaScale else 0f
    val rawPeriod = if (periodVisible) bottom.punctuation * periodScale else 0f
    val rawLanguage = if (languageVisible) bottom.language * languageScale else 0f
    val rawEnter = bottom.enter * enterScale

    val otherSum = rawSymbol + rawNumber + rawComma + rawPeriod + rawLanguage + rawEnter
    val sol = solveElasticRow(
        total = bottom.total,
        otherSum = otherSum,
        minElastic = minSpaceWeight,
        elasticScale = spaceScale,
        nominalElastic = nominalSpace,
    )

    return ResolvedQwertyBottomWeights(
        symbol = rawSymbol * sol.otherScale,
        number = rawNumber * sol.otherScale,
        comma = rawComma * sol.otherScale,
        space = sol.elastic,
        period = rawPeriod * sol.otherScale,
        language = rawLanguage * sol.otherScale,
        enter = rawEnter * sol.otherScale,
    )
}
