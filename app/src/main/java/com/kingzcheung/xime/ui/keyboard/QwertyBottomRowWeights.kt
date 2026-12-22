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
 * 统一解析 26 键 / 14 键 / 自定义布局底排实际权重（基准总权重守恒为 [bottom].total = 10.0）：
 * - 非空格键按各自 widthScale 保持绝对占比，不因同排某个键加宽而互相挤窄，也能与上排 Shift/字母对齐；
 * - 隐藏键腾出的份额以及非空格键增减的差值，全部优先由空格吸收（不低于 [minSpaceWeight]）；
 * - 仅当空格已压到 [minSpaceWeight] 仍放不下时，才对非空格键等比缩减，保证总和仍为 [bottom].total；
 * - 用户显式调整空格自身倍率（[spaceScale] != 1f）时，在其余键解算后再乘 [spaceScale]。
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
    val rawSymbol = if (symbolVisible) bottom.mode * symbolScale else 0f
    val rawNumber = if (numberVisible) bottom.mode * numberScale else 0f
    val rawComma = if (commaVisible) bottom.punctuation * commaScale else 0f
    val rawPeriod = if (periodVisible) bottom.punctuation * periodScale else 0f
    val rawLanguage = if (languageVisible) bottom.language * languageScale else 0f
    val rawEnter = bottom.enter * enterScale

    val otherSum = rawSymbol + rawNumber + rawComma + rawPeriod + rawLanguage + rawEnter
    val total = bottom.total
    val safeMinSpace = minSpaceWeight.coerceIn(0.5f, total)
    val baseSpace: Float
    val scaleOther: Float
    if (total - otherSum >= safeMinSpace || otherSum <= 1e-4f) {
        baseSpace = (total - otherSum).coerceAtLeast(safeMinSpace)
        scaleOther = 1f
    } else {
        baseSpace = safeMinSpace
        scaleOther = (total - safeMinSpace).coerceAtLeast(0.05f) / otherSum
    }

    return ResolvedQwertyBottomWeights(
        symbol = rawSymbol * scaleOther,
        number = rawNumber * scaleOther,
        comma = rawComma * scaleOther,
        space = baseSpace * spaceScale,
        period = rawPeriod * scaleOther,
        language = rawLanguage * scaleOther,
        enter = rawEnter * scaleOther,
    )
}
