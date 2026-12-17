package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.service.HardwareCursorAnchor
import kotlin.math.roundToInt

internal data class HardwareCandidatePosition(val x: Int, val y: Int)

/** Host-local rectangle, kept independent of Android for positioning tests. */
internal data class HardwareCandidateExclusion(val left: Int, val top: Int, val right: Int, val bottom: Int)

/**
 * 物理键盘候选卡纯光标定位（不做浮条避让，候选图层直接覆盖在浮条之上）：
 * - 优先放在光标正下方；下方放不下时翻到光标正上方；
 * - 若上下极限都被正在输入的那一行（[caretLine]）挡住，优先取不压输入行的位置；
 * - 横向始终紧贴光标并夹进视口，绝不被浮条顶偏。
 */
internal fun hardwareCandidatePosition(
    viewWidth: Int,
    viewHeight: Int,
    cardWidth: Int,
    cardHeight: Int,
    anchor: HardwareCursorAnchor?,
    hostScreenX: Int,
    hostScreenY: Int,
    marginPx: Int,
    gapPx: Int,
    caretLine: HardwareCandidateExclusion? = null,
): HardwareCandidatePosition {
    val width = viewWidth.coerceAtLeast(0)
    val height = viewHeight.coerceAtLeast(0)
    val measuredWidth = cardWidth.coerceAtLeast(0)
    val measuredHeight = cardHeight.coerceAtLeast(0)
    fun availableRange(extent: Int, cardExtent: Int): IntRange {
        val end = (extent - cardExtent).coerceAtLeast(0)
        // Small windows may not have room for both normal margins.
        val margin = marginPx.coerceAtLeast(0).coerceAtMost(end / 2)
        return margin..(end - margin)
    }
    val xRange = availableRange(width, measuredWidth)
    val yRange = availableRange(height, measuredHeight)
    val gap = gapPx.coerceAtLeast(0)

    fun overlapWithCaret(position: HardwareCandidatePosition): Long {
        val line = caretLine ?: return 0L
        if (line.left >= line.right || line.top >= line.bottom || measuredWidth == 0 || measuredHeight == 0) return 0L
        val g = (gap / 2).toLong()
        val left = line.left.toLong() - g
        val top = line.top.toLong() - g
        val right = line.right.toLong() + g
        val bottom = line.bottom.toLong() + g
        val overlapW = (minOf(position.x.toLong() + measuredWidth, right) - maxOf(position.x.toLong(), left)).coerceAtLeast(0)
        val overlapH = (minOf(position.y.toLong() + measuredHeight, bottom) - maxOf(position.y.toLong(), top)).coerceAtLeast(0)
        return overlapW * overlapH
    }

    fun avoidCaretLine(preferred: HardwareCandidatePosition): HardwareCandidatePosition {
        val line = caretLine ?: return preferred
        if (overlapWithCaret(preferred) == 0L) return preferred
        val cGap = (gap / 2).toLong()
        val above = HardwareCandidatePosition(
            preferred.x,
            (line.top.toLong() - cGap - measuredHeight).coerceIn(yRange.first.toLong(), yRange.last.toLong()).toInt(),
        )
        val below = HardwareCandidatePosition(
            preferred.x,
            (line.bottom.toLong() + cGap).coerceIn(yRange.first.toLong(), yRange.last.toLong()).toInt(),
        )
        return listOf(preferred, below, above).minWith(
            compareBy<HardwareCandidatePosition> { overlapWithCaret(it) }
                .thenBy { kotlin.math.abs(it.y - preferred.y) },
        )
    }

    val fallback = HardwareCandidatePosition((width - measuredWidth).coerceAtLeast(0) / 2, yRange.last)
    if (anchor == null || !anchor.left.isFinite() || !anchor.top.isFinite() ||
        !anchor.right.isFinite() || !anchor.bottom.isFinite() ||
        anchor.left > anchor.right || anchor.top > anchor.bottom
    ) return avoidCaretLine(fallback)

    val left = anchor.left.toDouble() - hostScreenX
    val right = anchor.right.toDouble() - hostScreenX
    val top = anchor.top.toDouble() - hostScreenY
    val bottom = anchor.bottom.toDouble() - hostScreenY
    // 仅在光标纵向完全跑出可视区、或横向严重越界（超出一整屏）时回退到底部；
    // 单行输入框滚到最右端时 caret 短暂略大于 width 时直接夹进 xRange，不再突然掉回屏幕最底。
    if (bottom < 0.0 || top > height || right < -width * 0.5 || left > width * 1.5) return avoidCaretLine(fallback)

    val clampedX = left.coerceIn(xRange.first.toDouble(), xRange.last.toDouble()).roundToInt()
    val belowRaw = (bottom + gap).roundToInt()
    val aboveRaw = (top - measuredHeight - gap).roundToInt()
    val preferredY = when {
        belowRaw <= yRange.last -> belowRaw
        aboveRaw >= yRange.first -> aboveRaw
        else -> {
            // 上下都放不下整张高卡（例如大候选展开）时，选可用垂直空间更大的一侧。
            val roomBelow = (yRange.last + measuredHeight - bottom).coerceAtLeast(0.0)
            val roomAbove = (top - yRange.first).coerceAtLeast(0.0)
            if (roomBelow >= roomAbove) belowRaw else aboveRaw
        }
    }
    return avoidCaretLine(
        HardwareCandidatePosition(
            clampedX,
            preferredY.coerceIn(yRange.first, yRange.last),
        ),
    )
}
