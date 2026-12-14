package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.settings.DoublePinyinScheme

/**
 * 双拼键位提示（设置 › 双拼方案，默认关）：双拼 26 键每个字母键上写出这个键代表的翘舌声母和韵母，
 * 内容与双拼方案页的键位图（DoublePinyinKeyMap）同源，都来自 [DoublePinyinScheme.keyLabels]。
 * 开着时所有字母键都不画上下角标（没有提示的 a、e 键和 Z X C V 的撤销、剪切、复制、粘贴也一样，见 [hidesCornerLabels]），
 * 滑动输入符号、ZXCV 快捷操作照常。打开「和角标一起显示」时角标不藏，和提示分层排开，见 [fitDoublePinyinWithCorners]。
 */
internal data class DoublePinyinKeyHint(
    /** zh/ch/sh，写在右上角（上角标的位置）。 */
    val initial: String?,
    /** 韵母，写在字母下面；和键字母一样的韵母（a 键的 a）不重复写，v 键的 ü 照写。 */
    val finals: List<String>,
)

/** 当前键盘的双拼键位提示（字母小写 → 提示）；只在开着开关的双拼 26 键提供，其余键盘为 null。 */
internal val LocalDoublePinyinKeyHints = staticCompositionLocalOf<Map<Char, DoublePinyinKeyHint>?> { null }

/** 韵母按键上的写法：v 写作 ü（lü、lüe），与常见双拼键位图、双拼方案页一致。 */
internal fun doublePinyinFinalLabel(final: String) = final.replace('v', 'ü')

internal fun doublePinyinKeyHints(scheme: DoublePinyinScheme): Map<Char, DoublePinyinKeyHint> =
    scheme.keyLabels().mapNotNull { (key, labels) ->
        val finals = labels.second.map(::doublePinyinFinalLabel).filter { it != key.toString() }
        if (labels.first == null && finals.isEmpty()) null else key to DoublePinyinKeyHint(labels.first, finals)
    }.toMap()

/** 这个键的提示：支持单字母（含微软双拼分号）以及 14 键 / 自定义合并键（两字母合并显示声母与韵母），大小写都认。 */
internal fun Map<Char, DoublePinyinKeyHint>.forKey(key: String): DoublePinyinKeyHint? {
    val lower = key.lowercase()
    if (lower.isEmpty() || lower.length > 2) return null
    if (lower.length == 1) return get(lower[0])
    val hints = lower.mapNotNull(::get)
    if (hints.isEmpty()) return null
    val initial = hints.mapNotNull { it.initial }.distinct().joinToString("/").ifEmpty { null }
    val finals = hints.flatMap { it.finals }.distinct()
    return if (initial == null && finals.isEmpty()) null else DoublePinyinKeyHint(initial, finals)
}

/**
 * 开着键位提示时这个键不画默认角标（分层排开时由 DoublePinyinCornerFace 统一排布）：
 * 所有单字母与合并字母键（及微软双拼的分号键）统一走这一套逻辑，保持键面一致。
 */
internal fun Map<Char, DoublePinyinKeyHint>.hidesCornerLabels(key: String): Boolean {
    val lower = key.lowercase()
    if (lower.isEmpty() || lower.length > 2) return false
    return lower.all { it in 'a'..'z' || it in this }
}

/** 字母下面的韵母排成几行、多大字号；[heightDp] 是这几行连同底边距占的高度。 */
internal data class DoublePinyinFinalsLayout(val lines: List<String>, val fontSp: Float, val heightDp: Float)

private const val CHAR_WIDTH_EM = 0.58f
private const val LINE_HEIGHT_EM = 1.15f
private const val BOTTOM_PADDING_DP = 2f
private const val MIN_FONT_SP = 6f
private const val THIN_SPACE = "\u2009"
private const val COMPACT_SINGLE_LINE_MAX_CHARS = 10

/**
 * 韵母先排一行（iang uang 之间空一格）；一行要缩到原字号 85% 以下才放得下时分两行（iang / uang）。
 * 宽度按每字约 0.58em 估算（三层角标排法按 [cornerTextEm] 估算），字号不超过角标字号 [baseSp]，也不小于 6sp。
 */
internal fun fitDoublePinyinFinals(finals: List<String>, widthDp: Float, heightDp: Float, baseSp: Float,
                                   fontScale: Float, charWidthEm: Float = CHAR_WIDTH_EM,
                                   preferSingleLine: Boolean = false): DoublePinyinFinalsLayout? {
    if (finals.isEmpty() || widthDp <= 0f || heightDp <= 0f) return null
    val useCornerMeasure = charWidthEm == CORNER_LATIN_EM
    fun lineEm(line: String): Float = if (useCornerMeasure) cornerTextEm(line) else line.length * charWidthEm
    fun size(lines: List<String>): Float {
        val longestEm = lines.maxOf { lineEm(it) }.coerceAtLeast(charWidthEm)
        val byWidth = widthDp / (longestEm * fontScale)
        val byHeight = (heightDp - BOTTOM_PADDING_DP) / (lines.size * LINE_HEIGHT_EM * fontScale)
        return minOf(baseSp, byWidth, byHeight)
    }
    val normalOne = listOf(finals.joinToString(" "))
    val normalOneSize = size(normalOne)
    // 3 组以上中短韵母（如乱序十七 x 键 o ü uan uai）在较窄的悬浮键帽上，普通空格单行略超宽时先改用窄空格保单行对齐。
    val compactOne = if (useCornerMeasure && finals.size >= 3 && finals.sumOf { it.length } <= COMPACT_SINGLE_LINE_MAX_CHARS) {
        listOf(finals.joinToString(THIN_SPACE))
    } else null
    val one = if (compactOne != null && normalOneSize < MIN_FONT_SP && size(compactOne) >= MIN_FONT_SP) compactOne else normalOne
    val oneSize = size(one)
    val lines = if (finals.size == 1 || oneSize >= baseSp * 0.85f || (preferSingleLine && oneSize >= MIN_FONT_SP)) one else {
        val half = (finals.size + 1) / 2
        val two = listOf(finals.take(half).joinToString(" "), finals.drop(half).joinToString(" "))
        if (size(two) > oneSize) two else one
    }
    // 两种排法都要缩到 6sp 以下时按未截断的字号比，选真正更放得下的那种（窄键上的 iang uang 排两行）。
    val font = size(lines).coerceAtLeast(MIN_FONT_SP)
    return DoublePinyinFinalsLayout(lines, font, lines.size * font * LINE_HEIGHT_EM * fontScale + BOTTOM_PADDING_DP)
}

/**
 * 「和角标一起显示」（双拼方案页，默认关）时一个键的排法。键面分三层，各层互不重叠：
 * - 上层：左边 zh/ch/sh，右边上角标；
 * - 中层：字母，居中；
 * - 下层：左边下角标，韵母在右边（没有下角标时居中）。
 * 三层的高度只看键帽大小和字号，一排键的字母一样大、一样高；放不下的字缩小，不小于 6sp（字母不小于 [MIN_LETTER_SP]）。
 * [letterOffsetDp] 是字母中心相对键中心的竖直偏移。
 */
internal data class DoublePinyinCornerLayout(
    val topSp: Float,
    val topBandDp: Float,
    val letterSp: Float,
    val letterOffsetDp: Float,
    val finals: DoublePinyinFinalsLayout?,
    val finalsAtEnd: Boolean,
    val downSp: Float,
    val bottomBandDp: Float,
    val topClearanceBorrowed: Boolean = false,
)

/** 上下层左右两边离键边的距离，比单独画角标时（5dp）收一点，小键上给中间多留地方。 */
internal const val CORNER_SIDE_PADDING_DP = 3f
/** 上下层两段文字之间至少空开的宽度。 */
private const val CORNER_GAP_DP = 3f
/** 三层估宽用的字宽：拉丁字母按 0.62em（比韵母单独排时更保守），数字 0.6em，汉字和全角符号 1em。 */
private const val CORNER_LATIN_EM = 0.62f
internal const val MIN_LETTER_SP = 9f
/** 退回纯双拼注音（不画角标）时所有字母键共用的垂直偏移：按单行韵母高度上移，保证有无韵母、单双行韵母的字母齐平。 */
internal fun doublePinyinUniformLetterOffsetDp(hintSp: Float, fontScale: Float): Float =
    -((hintSp * LINE_HEIGHT_EM * fontScale.coerceAtLeast(0.1f)) + BOTTOM_PADDING_DP) / 2f
/** 字母上下各和上层、下层空开的距离：三层正好排满时，按像素取整会让字母框和角标框叠 1px（10-31 出图测试）。 */
internal const val LETTER_CLEARANCE_DP = 1f
private const val TOP_PADDING_DP = 2f
/** 宽键主字母借用顶部中间空白时，与左上声母 / 右上角标之间保留的最小水平安全距离。 */
private const val TOP_LETTER_HORIZ_GAP_DP = 4f
/** 居中主字母的保守估宽（兼顾 W/M/G/H 等宽大写字母）。 */
private const val MAIN_LETTER_WIDTH_EM = 0.72f

internal fun cornerTextEm(text: String?): Float = text.orEmpty().sumOf { c ->
    when {
        c == '\u2009' -> 0.16
        c == ' ' -> 0.32
        c.code >= 0x2E80 -> 1.0
        c.isDigit() -> 0.6
        else -> CORNER_LATIN_EM.toDouble()
    }
}.toFloat()

/**
 * 算「和角标一起显示」的三层排法；这个键帽放不下（最小字号也会重叠）时返回 null，调用方退回只画键位提示、不画角标。
 * [upLabel]、[downLabel] 是键面上实际要写的角标（已截短），[hintSp] 是角标字号，[labelSp] 是字母原字号。
 */
internal fun fitDoublePinyinWithCorners(
    initial: String?, finals: List<String>, upLabel: String?, downLabel: String?,
    widthDp: Float, heightDp: Float, hintSp: Float, labelSp: Float, fontScale: Float,
    labelChars: Int = 1,
    respectHintSize: Boolean = false,
): DoublePinyinCornerLayout? {
    // 用户显式调过角标字号缩放（respectHintSize = true）时，优先按用户设定的 hintSp 排布，
    // 只要三层互不重叠即可直接返回，仅在物理空间确实放不下（返回 null）时再逐步缩小兜底；
    // 未显式调角标字号时，照旧适当收窄角标让出中层高度，尽量保住目标主字字号。
    var sp = hintSp
    var best: DoublePinyinCornerLayout? = null
    while (true) {
        val candidate = fitDoublePinyinWithCornersAt(
            initial, finals, upLabel, downLabel, widthDp, heightDp, sp, labelSp, fontScale, labelChars,
        )
        if (candidate != null) {
            if (respectHintSize) return candidate
            if (best == null || candidate.letterSp > best.letterSp + 0.01f) best = candidate
            if (candidate.letterSp >= labelSp - 0.01f) return candidate
        }
        if (sp - 0.5f < MIN_FONT_SP - 0.001f) return best
        sp -= 0.5f
    }
}

private fun fitDoublePinyinWithCornersAt(
    initial: String?, finals: List<String>, upLabel: String?, downLabel: String?,
    widthDp: Float, heightDp: Float, hintSp: Float, labelSp: Float, fontScale: Float,
    labelChars: Int = 1,
): DoublePinyinCornerLayout? {
    val fs = fontScale.coerceAtLeast(0.1f)
    val inner = widthDp - 2 * CORNER_SIDE_PADDING_DP
    if (inner <= 0f || heightDp <= 0f) return null
    // 上层：声母 + 上角标并排，宽度不够时两个一起缩小。
    val topEm = cornerTextEm(initial) + cornerTextEm(upLabel)
    val topGap = if (!initial.isNullOrEmpty() && !upLabel.isNullOrEmpty()) CORNER_GAP_DP else 0f
    val topSp = if (topEm <= 0f) hintSp else minOf(hintSp, (inner - topGap) / (topEm * fs))
    if (topSp < MIN_FONT_SP) return null
    val topBand = TOP_PADDING_DP + hintSp * 1.2f * fs
    val leftOccupied = if (initial.isNullOrEmpty()) 0f
        else CORNER_SIDE_PADDING_DP + cornerTextEm(initial) * topSp * fs + TOP_LETTER_HORIZ_GAP_DP
    val rightOccupied = if (upLabel.isNullOrEmpty()) 0f
        else CORNER_SIDE_PADDING_DP + cornerTextEm(upLabel) * topSp * fs + TOP_LETTER_HORIZ_GAP_DP
    val maxTopOccupied = maxOf(leftOccupied, rightOccupied)
    val fullLetterHalfW = (labelChars.coerceAtLeast(1) * MAIN_LETTER_WIDTH_EM * labelSp * fs) / 2f
    val wideKeyCanBorrowTop = maxTopOccupied <= widthDp / 2f - fullLetterHalfW
    val downEmAtMin = cornerTextEm(downLabel)
    val oneLineWidth = inner - if (downEmAtMin > 0f) downEmAtMin * MIN_FONT_SP * fs + CORNER_GAP_DP else 0f
    val totalFinalChars = finals.sumOf { it.length }
    val compactSingleAllowed = finals.size >= 3 && totalFinalChars <= COMPACT_SINGLE_LINE_MAX_CHARS
    val oneLineEm = when {
        finals.isEmpty() -> 0f
        compactSingleAllowed -> cornerTextEm(finals.joinToString(THIN_SPACE))
        else -> cornerTextEm(finals.joinToString(" "))
    }
    // 宽键上的中短韵母（总字母 <= 10，如乱序十七 x 键）只要 >= 6sp 能单行放下就优先保单行，
    // 避免悬浮变窄时过早折行把主字顶歪；超长 14 键合并韵母（如 GH 共 13 字母）仍保持 75% 门槛优先两行清晰显示。
    val preferredLineThresholdSp = if (wideKeyCanBorrowTop && finals.size >= 2 && totalFinalChars > COMPACT_SINGLE_LINE_MAX_CHARS) {
        (hintSp * 0.75f).coerceAtLeast(MIN_FONT_SP)
    } else {
        MIN_FONT_SP
    }
    val initialMinLines = if (finals.isEmpty() || oneLineEm * preferredLineThresholdSp * fs <= oneLineWidth) 1 else 2
    val singleLineBottom = BOTTOM_PADDING_DP + maxOf(hintSp * LINE_HEIGHT_EM, if (downEmAtMin > 0f) hintSp * 1.2f else 0f) * fs
    val rowCenterOffset = (topBand - singleLineBottom) / 2f

    fun layoutForLines(minLines: Int): DoublePinyinCornerLayout? {
        val minBottom = BOTTOM_PADDING_DP + minLines * MIN_FONT_SP * LINE_HEIGHT_EM * fs
        val preferredBottom = if (minLines == 1) {
            singleLineBottom
        } else {
            val twoLineFull = BOTTOM_PADDING_DP + 2 * hintSp * LINE_HEIGHT_EM * fs
            val twoLineCap = if (wideKeyCanBorrowTop) {
                (heightDp - TOP_PADDING_DP - 2 * LETTER_CLEARANCE_DP - labelSp * 1.2f * fs)
                    .coerceAtLeast(heightDp * 0.34f)
            } else {
                heightDp * 0.34f
            }
            twoLineCap.coerceIn(minBottom, maxOf(minBottom, twoLineFull))
        }
        val bottomBand = preferredBottom.coerceAtLeast(minBottom)
        val standardMiddle = heightDp - topBand - bottomBand - 2 * LETTER_CLEARANCE_DP
        val standardLetterSp = minOf(labelSp, standardMiddle / (1.2f * fs))
        // 宽键（如 14 键 GH）居中主字母与左上声母/右上角标在水平方向互不干涉时，
        // 若严格三层堆叠会压小主字，允许向上借用顶部中间空白区（仅借用达到目标字号所需的最小高度），
        // 窄键（如 26 键）放不下水平间距则自动维持原三层防重叠逻辑。
        val effectiveTopBand = if (standardLetterSp < labelSp - 0.01f && maxTopOccupied < widthDp / 2f) {
            val neededTopBand = (heightDp - bottomBand - 2 * LETTER_CLEARANCE_DP - labelSp * 1.2f * fs)
                .coerceIn(TOP_PADDING_DP, topBand)
            val candidateMiddle = heightDp - neededTopBand - bottomBand - 2 * LETTER_CLEARANCE_DP
            val candidateLetterSp = minOf(labelSp, candidateMiddle / (1.2f * fs))
            val letterHalfW = (labelChars.coerceAtLeast(1) * MAIN_LETTER_WIDTH_EM * candidateLetterSp * fs) / 2f
            if (maxTopOccupied <= widthDp / 2f - letterHalfW) neededTopBand else topBand
        } else {
            topBand
        }
        val topClearanceBorrowed = effectiveTopBand < topBand - 0.01f
        val middle = heightDp - effectiveTopBand - bottomBand - 2 * LETTER_CLEARANCE_DP
        val letterSp = minOf(labelSp, middle / (1.2f * fs))
        if (letterSp < MIN_LETTER_SP) return null
        // 尽量贴近同排单行键的基线（rowCenterOffset），仅在两行韵母较高时按最小安全偏移微抬，不无故顶到键帽上沿。
        val letterH = letterSp * 1.2f * fs
        val minSafeOffset = effectiveTopBand + LETTER_CLEARANCE_DP - (heightDp - letterH) / 2f
        val maxSafeOffset = (heightDp - letterH) / 2f - bottomBand - LETTER_CLEARANCE_DP
        val letterOffsetDp = if (minSafeOffset <= maxSafeOffset) {
            rowCenterOffset.coerceIn(minSafeOffset, maxSafeOffset)
        } else {
            (effectiveTopBand - bottomBand) / 2f
        }
        // 下角标先按角标字号，韵母放不下时下角标一起缩，最小 6sp。
        val downEm = cornerTextEm(downLabel)
        val maxDownSp = minOf(hintSp, (bottomBand - BOTTOM_PADDING_DP) / (1.2f * fs))
        var downSp = maxDownSp
        while (true) {
            val downWidth = downEm * downSp * fs
            val finalsWidth = if (downEm > 0f) inner - downWidth - CORNER_GAP_DP else inner
            if (downEm > 0f && downSp < MIN_FONT_SP) return null
            val fit = if (finals.isEmpty()) null
                else fitDoublePinyinFinals(
                    finals, finalsWidth, bottomBand, hintSp, fs, CORNER_LATIN_EM,
                    preferSingleLine = minLines == 1,
                )
            val fits = if (fit == null) downWidth <= inner + 0.01f else finalsWidth > 0f &&
                fit.lines.all { cornerTextEm(it) * fit.fontSp * fs <= finalsWidth + 0.01f } &&
                fit.heightDp <= bottomBand + 0.01f
            if (fits) return DoublePinyinCornerLayout(topSp, topBand, letterSp, letterOffsetDp, fit,
                finalsAtEnd = downEm > 0f && fit != null, downSp = if (downEm > 0f) downSp else hintSp,
                bottomBandDp = bottomBand, topClearanceBorrowed = topClearanceBorrowed)
            if (downEm <= 0f) return null
            downSp -= 0.5f
        }
    }

    return layoutForLines(initialMinLines)
        ?: if (initialMinLines == 1 && finals.size >= 2) layoutForLines(2) else null
}

/** 键面上的提示：翘舌声母在右上角，韵母在字母下面居中。颜色、字体同角标。 */
@Composable
internal fun DoublePinyinKeyHintFace(
    hint: DoublePinyinKeyHint,
    finals: DoublePinyinFinalsLayout?,
    initialSize: TextUnit,
    initialColor: Color,
    finalsColor: Color,
    fontFamily: FontFamily?,
    initialWeight: FontWeight = FontWeight.Medium,
    finalsWeight: FontWeight = FontWeight.Normal,
) {
    Box(Modifier.fillMaxSize()) {
        hint.initial?.let { initial ->
            Text(initial, color = initialColor, fontSize = initialSize, lineHeight = (initialSize.value * 1.2f).sp,
                fontWeight = initialWeight, maxLines = 1, softWrap = false, fontFamily = fontFamily,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 5.dp))
        }
        if (finals != null) Column(Modifier.align(Alignment.BottomCenter).padding(bottom = BOTTOM_PADDING_DP.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            finals.lines.forEach { line ->
                Text(line, color = finalsColor, fontSize = finals.fontSp.sp, lineHeight = (finals.fontSp * LINE_HEIGHT_EM).sp,
                    fontWeight = finalsWeight, textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
                    fontFamily = fontFamily)
            }
        }
    }
}

/**
 * 「和角标一起显示」的键面（字母由 KeyButton 按 [DoublePinyinCornerLayout.letterSp] 和偏移画在中层）：
 * 上层左边声母、右边上角标；下层左边下角标、韵母在右边（没有下角标时居中）。
 */
@Composable
internal fun DoublePinyinCornerFace(
    hint: DoublePinyinKeyHint?,
    layout: DoublePinyinCornerLayout,
    upCorner: String?,
    downCorner: String?,
    initialColor: Color,
    finalsColor: Color,
    upColor: Color,
    downColor: Color,
    fontFamily: FontFamily?,
    upCornerIcon: ImageVector? = null,
    downCornerIcon: ImageVector? = null,
    monoColorFont: Boolean = false,
    initialWeight: FontWeight = FontWeight.Medium,
    finalsWeight: FontWeight = FontWeight.Normal,
    upWeight: FontWeight = FontWeight.Medium,
    downWeight: FontWeight = FontWeight.Normal,
) {
    val side = CORNER_SIDE_PADDING_DP.dp
    Box(Modifier.fillMaxSize()) {
        hint?.initial?.let { CornerSlot(it, null, layout.topSp, initialColor, initialWeight, fontFamily, monoColorFont,
            Alignment.Start, Modifier.align(Alignment.TopStart).padding(top = TOP_PADDING_DP.dp, start = side)) }
        upCorner?.let { CornerSlot(it, upCornerIcon, layout.topSp, upColor, upWeight, fontFamily, monoColorFont,
            Alignment.End, Modifier.align(Alignment.TopEnd).padding(top = TOP_PADDING_DP.dp, end = side)) }
        downCorner?.let { CornerSlot(it, downCornerIcon, layout.downSp, downColor, downWeight, fontFamily, monoColorFont,
            Alignment.Start, Modifier.align(Alignment.BottomStart).padding(bottom = BOTTOM_PADDING_DP.dp, start = side)) }
        val finals = layout.finals
        if (finals != null) Column(
            Modifier.align(if (layout.finalsAtEnd) Alignment.BottomEnd else Alignment.BottomCenter)
                .padding(bottom = BOTTOM_PADDING_DP.dp, end = if (layout.finalsAtEnd) side else 0.dp),
            horizontalAlignment = if (layout.finalsAtEnd) Alignment.End else Alignment.CenterHorizontally) {
            finals.lines.forEach { line ->
                Text(line, color = finalsColor, fontSize = finals.fontSp.sp, lineHeight = (finals.fontSp * LINE_HEIGHT_EM).sp,
                    fontWeight = finalsWeight, textAlign = if (layout.finalsAtEnd) TextAlign.End else TextAlign.Center,
                    maxLines = 1, softWrap = false, fontFamily = fontFamily)
            }
        }
    }
}

@Composable
private fun CornerSlot(
    text: String,
    icon: ImageVector?,
    size: Float,
    color: Color,
    weight: FontWeight,
    fontFamily: FontFamily?,
    monoColorFont: Boolean,
    opticalAlign: Alignment.Horizontal,
    modifier: Modifier,
) {
    // 角标框固定为 1.2 倍字号高、超出的裁掉，字居中：～、全角符号和汉字会落到行高更大的备用字体上，
    // 文字框比 1.2 倍高出不少（10-31 出图测试：9sp 的「～」框高 14dp），不固定就会伸进字母那一层。
    val fontScale = LocalDensity.current.fontScale
    val lineDp = (size * 1.2f * fontScale).dp
    val iconDp = (size * 1.15f * fontScale).coerceIn(8f, 15f).dp
    Box(modifier.height(lineDp).clipToBounds().testTag(DOUBLE_PINYIN_CORNER_TAG), contentAlignment = Alignment.Center) {
        KeyCornerSlot(
            text = text,
            icon = icon,
            color = color,
            fontSize = size.sp,
            lineHeight = (size * 1.2f).sp,
            fontWeight = weight,
            fontFamily = fontFamily,
            opticalAlign = opticalAlign,
            softWrap = false,
            monoColorFont = monoColorFont,
            iconSize = iconDp,
            textModifier = Modifier.wrapContentHeight(unbounded = true),
        )
    }
}

/** 「和角标一起显示」里角标框的测试标签（出图测试按框查重叠）。 */
internal const val DOUBLE_PINYIN_CORNER_TAG = "double-pinyin-corner"

