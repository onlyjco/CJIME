package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.service.HardwareCursorAnchor

internal data class HardwareRowFit(
    val fitCount: Int,
    val tightWidthPx: Int,
)

/**
 * 物理键盘独立候选浮窗首帧同步排布：按每条候选实测文字宽逐项累加，一次算出在 [maxCardWidthPx] 内
 * 能完整放下的条数 [HardwareRowFit.fitCount] 以及刚好包住这些条目的紧凑卡片宽 [HardwareRowFit.tightWidthPx]。
 * 避免第一帧按全部 10 条撑满 560dp、第二帧才被截断回缩导致的每键闪宽。
 */
internal fun fitHardwareCandidateRow(
    itemTextWidthsPx: List<Int>,
    maxCardWidthPx: Int,
    minCardWidthPx: Int,
    itemHorizontalPaddingPx: Int,
    itemSpacingPx: Int,
    chromeWidthPx: Int,
): HardwareRowFit {
    val maxW = maxCardWidthPx.coerceAtLeast(1)
    val minW = minCardWidthPx.coerceIn(1, maxW)
    if (itemTextWidthsPx.isEmpty()) return HardwareRowFit(0, minW)
    var used = chromeWidthPx.coerceAtLeast(0)
    var fit = 0
    for (i in itemTextWidthsPx.indices) {
        val itemW = itemTextWidthsPx[i].coerceAtLeast(0) + itemHorizontalPaddingPx.coerceAtLeast(0)
        val add = if (fit == 0) itemW else itemSpacingPx.coerceAtLeast(0) + itemW
        if (fit > 0 && used + add > maxW) break
        used += add
        fit++
    }
    return HardwareRowFit(
        fitCount = fit.coerceAtLeast(1),
        tightWidthPx = used.coerceIn(minW, maxW),
    )
}

internal fun HardwareCandidateExclusion.overlaps(other: HardwareCandidateExclusion?): Boolean =
    other != null && left < other.right && other.left < right && top < other.bottom && other.top < bottom &&
        right > left && bottom > top

/** 屏幕坐标的光标/输入框换成宿主内坐标。 */
internal fun HardwareCursorAnchor.inHost(originX: Float, originY: Float): HardwareCandidateExclusion? {
    if (!left.isFinite() || !top.isFinite() || !right.isFinite() || !bottom.isFinite()) return null
    return HardwareCandidateExclusion(
        kotlin.math.floor(left - originX).toInt(),
        kotlin.math.floor(top - originY).toInt(),
        kotlin.math.ceil(right - originX).toInt(),
        kotlin.math.ceil(bottom - originY).toInt(),
    )
}

/**
 * 一次输入里候选卡的横向位置定在开始打字时的光标处，纵向跟着光标换行走（换行了还得躲开新的一行）。
 * 若打字途中单行框滚动导致 [live] 瞬态报空，保留 [start] 避免候选卡突然掉回屏幕底部。
 */
internal fun hardwareSteadyAnchor(live: HardwareCursorAnchor?, start: HardwareCursorAnchor?): HardwareCursorAnchor? =
    when {
        live == null -> start
        start == null -> live
        else -> HardwareCursorAnchor(start.left, live.top, start.right, live.bottom)
    }

internal data class HardwarePlacementMemory(
    val position: HardwareCandidatePosition,
    val line: HardwareCandidateExclusion,
)

/**
 * 同一轮输入（中文组词或英文直输单词）内的候选卡跨帧位置稳定层：
 * 光标仍在同一行且旧位置满足视口边距、不压输入行时沿用旧位，滤除 1~2px 光标或字宽微扰。
 */
internal fun steadyHardwarePlacement(
    preferred: HardwareCandidatePosition,
    previous: HardwarePlacementMemory?,
    line: HardwareCandidateExclusion,
    viewWidth: Int,
    viewHeight: Int,
    cardWidth: Int,
    cardHeight: Int,
    marginPx: Int,
    minGapPx: Int,
): HardwarePlacementMemory {
    val next = HardwarePlacementMemory(preferred, line)
    val old = previous ?: return next
    val oldHeight = old.line.bottom - old.line.top
    val newHeight = line.bottom - line.top
    if (oldHeight <= 0 || newHeight <= 0) return next

    val centerDelta = kotlin.math.abs((line.top + line.bottom) - (old.line.top + old.line.bottom))
    if (centerDelta >= minOf(oldHeight, newHeight)) return next

    val p = old.position
    val oldAboveCaret = p.y + cardHeight <= line.top
    val preferredBelowCaret = preferred.y >= line.bottom
    if (oldAboveCaret && preferredBelowCaret) return next
    if (p.x != preferred.x && kotlin.math.abs(p.x - preferred.x) > minGapPx.coerceAtLeast(4)) return next

    fun fits(at: Int, size: Int, extent: Int): Boolean {
        if (size <= 0 || size > extent) return false
        val margin = marginPx.coerceIn(0, (extent - size) / 2)
        return at >= margin && at <= extent - size - margin
    }
    if (!fits(p.x, cardWidth, viewWidth) || !fits(p.y, cardHeight, viewHeight)) return next

    val g = minGapPx.coerceAtLeast(0)
    val padded = HardwareCandidateExclusion(
        p.x - g,
        p.y - g,
        p.x + cardWidth + g,
        p.y + cardHeight + g,
    )
    if (padded.overlaps(line)) return next
    return old
}
