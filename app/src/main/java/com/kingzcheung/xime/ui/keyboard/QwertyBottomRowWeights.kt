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

internal data class PanelAlignedBottomWeights(
    val symbol: Float,
    val number: Float,
    val comma: Float,
    val space: Float,
    val period: Float,
    val language: Float,
    val enter: Float,
)

/**
 * 与数字键盘底排对齐的 26 键 / 14 键底排权重：
 * - 直接复用 [numberKeyboardWeights]（1 | 4/3 | ... | 1，总权重 6）：左贴边与回车均为 1/6，第 2 键为 2/9；
 *   注：符号键盘为保持自身 6 等列上下对齐，其 123 键固定 1/6，与数字键盘 !@#（2/9）不同宽；
 * - [panelInnerWidthDp] 为数字面板减去外边距后的内容区宽度；
 * - [panelGutterDp] / [qwertyGutterDp] 用于两面板外边距不同（如 14 键或开启数字行）时仍按屏幕绝对边缘对齐；
 * - 返回的权重之和严格等于 1.0，避免因其余按键拥挤压缩对齐键导致漂移。
 */
internal fun resolveAlignedBottomRowWeights(
    bottom: QwertyBottomRowWeights,
    panelInnerWidthDp: Float,
    panelGutterDp: Float,
    qwertyInnerWidthDp: Float,
    qwertyGutterDp: Float,
    symbolVisible: Boolean,
    numberVisible: Boolean,
    commaVisible: Boolean,
    periodVisible: Boolean,
    languageVisible: Boolean,
    symbolAligned: Boolean,
    numberAligned: Boolean,
    enterAligned: Boolean,
    symbolScale: Float,
    numberScale: Float,
    commaScale: Float,
    periodScale: Float,
    languageScale: Float,
    enterScale: Float,
): PanelAlignedBottomWeights {
    val safePanelW = panelInnerWidthDp.coerceAtLeast(1f)
    val numWeights = numberKeyboardWeights()
    val panelTotal = (numWeights.side + numWeights.main + numWeights.action).coerceAtLeast(0.01f)
    val leftEdgeCellDp = safePanelW * (numWeights.bottomMode1 / panelTotal)
    val secondCellDp = safePanelW * (numWeights.bottomMode2 / panelTotal)
    val enterCellDp = safePanelW * (numWeights.enter / panelTotal)
    val safeQwertyInner = qwertyInnerWidthDp.coerceAtLeast(1f)

    // 两侧贴边键按屏幕绝对边缘对齐，第 2 个键按数字面板第 2 格宽度（2/9）对齐。
    val edgeAlignFrac = ((panelGutterDp + leftEdgeCellDp - qwertyGutterDp) / safeQwertyInner).coerceIn(0.08f, 0.35f)
    val cellAlignFrac = (secondCellDp / safeQwertyInner).coerceIn(0.08f, 0.35f)
    val enterAlignFrac = ((panelGutterDp + enterCellDp - qwertyGutterDp) / safeQwertyInner).coerceIn(0.08f, 0.35f)

    val symFrac = when {
        !symbolVisible -> 0f
        symbolAligned -> edgeAlignFrac
        else -> (bottom.mode * symbolScale) / bottom.total
    }
    val numFrac = when {
        !numberVisible -> 0f
        numberAligned -> if (!symbolVisible) edgeAlignFrac else cellAlignFrac
        else -> (bottom.mode * numberScale) / bottom.total
    }
    val entFrac = if (enterAligned) enterAlignFrac else (bottom.enter * enterScale) / bottom.total

    val alignedSum = (if (symbolVisible && symbolAligned) symFrac else 0f) +
        (if (numberVisible && numberAligned) numFrac else 0f) +
        (if (enterAligned) entFrac else 0f)

    val unalignedSym = if (symbolVisible && !symbolAligned) symFrac else 0f
    val unalignedNum = if (numberVisible && !numberAligned) numFrac else 0f
    val unalignedEnt = if (!enterAligned) entFrac else 0f
    val rawComma = if (commaVisible) (bottom.punctuation * commaScale) / bottom.total else 0f
    val rawPeriod = if (periodVisible) (bottom.punctuation * periodScale) / bottom.total else 0f
    val rawLang = if (languageVisible) (bottom.language * languageScale) / bottom.total else 0f
    val unalignedNonSpaceSum = unalignedSym + unalignedNum + rawComma + rawPeriod + rawLang + unalignedEnt

    val minSpaceFrac = 0.16f
    val remaining = (1f - alignedSum).coerceAtLeast(minSpaceFrac)
    val spaceFrac: Float
    val scaleOther: Float
    if (remaining - unalignedNonSpaceSum >= minSpaceFrac || unalignedNonSpaceSum <= 1e-4f) {
        spaceFrac = (remaining - unalignedNonSpaceSum).coerceAtLeast(minSpaceFrac)
        scaleOther = 1f
    } else {
        spaceFrac = minSpaceFrac
        scaleOther = ((remaining - minSpaceFrac).coerceAtLeast(0.05f)) / unalignedNonSpaceSum
    }

    return PanelAlignedBottomWeights(
        symbol = if (symbolVisible && symbolAligned) symFrac else unalignedSym * scaleOther,
        number = if (numberVisible && numberAligned) numFrac else unalignedNum * scaleOther,
        comma = rawComma * scaleOther,
        space = spaceFrac,
        period = rawPeriod * scaleOther,
        language = rawLang * scaleOther,
        enter = if (enterAligned) entFrac else unalignedEnt * scaleOther,
    )
}
