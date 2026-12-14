package com.kingzcheung.xime.ui.keyboard

import kotlin.math.roundToInt

/**
 * 普通悬浮态的四角调大小：拖完悬浮键盘、点一下底部拖动条或切成悬浮后，卡片外四角亮出弧形角标；
 * 亮着时按住角标拖动就直接改键盘大小（对角不动），和调节界面拖四角用同一套尺寸上下限与高宽比保护，
 * 松手按调节界面确认时的方式保存。坐标都是悬浮宿主的本地像素。
 */

/** 角标把手露在卡片外的距离：盖住画在卡片外 [PositionHighlightGap] 处的弧形角标，再多留一点给手指。 */
internal const val FLOATING_CORNER_HANDLE_OUTSIDE_DP = 24f

/** 角标把手伸进卡片的距离：只压住角上一小块，角标亮着的那一下不去挡工具栏两头的按钮。 */
internal const val FLOATING_CORNER_HANDLE_INSIDE_DP = 12f

/** 卡片贴近屏幕边缘导致把手外露区被裁切时，向卡片内侧额外补偿的最大距离（dp）。 */
internal const val FLOATING_CORNER_HANDLE_EDGE_EXTRA_INSIDE_DP = 20f

internal val FLOATING_CORNER_HANDLES = listOf(
    ResizeHandle.TOP_LEFT, ResizeHandle.TOP_RIGHT, ResizeHandle.BOTTOM_LEFT, ResizeHandle.BOTTOM_RIGHT,
)

/**
 * [handle] 角的把手热区：默认卡片外 [outsidePx]、卡片内 [insidePx]；
 * 当传入宿主宽高且该角贴近屏幕边缘导致外露热区被裁切时，自动把被裁掉的热区向卡片内侧补齐
 * （上限 [maxExtraInsidePx]，且不超过卡片尺寸的三分之一），确保拉满屏宽后依然抓得住。
 */
internal fun ResizeRect.cornerHandleRect(
    handle: ResizeHandle,
    outsidePx: Float,
    insidePx: Float,
    hostWidthPx: Float = Float.POSITIVE_INFINITY,
    hostHeightPx: Float = Float.POSITIVE_INFINITY,
    maxExtraInsidePx: Float = outsidePx,
): ResizeRect? {
    val x = when (handle) {
        ResizeHandle.TOP_LEFT, ResizeHandle.BOTTOM_LEFT -> left
        ResizeHandle.TOP_RIGHT, ResizeHandle.BOTTOM_RIGHT -> right
        else -> return null
    }
    val y = if (handle == ResizeHandle.TOP_LEFT || handle == ResizeHandle.TOP_RIGHT) top else bottom
    // 往卡片里面的方向：左边、上边往右往下，右边、下边往左往上。
    val inwardX = if (x == left) 1f else -1f
    val inwardY = if (y == top) 1f else -1f
    val availOutX = if (hostWidthPx.isFinite()) {
        (if (x == left) left else hostWidthPx - right).coerceIn(0f, outsidePx)
    } else outsidePx
    val availOutY = if (hostHeightPx.isFinite()) {
        (if (y == top) top else hostHeightPx - bottom).coerceIn(0f, outsidePx)
    } else outsidePx
    val extraInX = (outsidePx - availOutX).coerceIn(0f, maxExtraInsidePx)
    val extraInY = (outsidePx - availOutY).coerceIn(0f, maxExtraInsidePx)
    val effInX = (insidePx + extraInX).coerceAtMost((width / 3f).coerceAtLeast(insidePx))
    val effInY = (insidePx + extraInY).coerceAtMost((height / 3f).coerceAtLeast(insidePx))
    val rawX1 = x - inwardX * availOutX
    val rawX2 = x + inwardX * effInX
    val rawY1 = y - inwardY * availOutY
    val rawY2 = y + inwardY * effInY
    val minX = minOf(rawX1, rawX2).let { if (hostWidthPx.isFinite()) it.coerceIn(0f, hostWidthPx) else it }
    val maxX = maxOf(rawX1, rawX2).let { if (hostWidthPx.isFinite()) it.coerceIn(0f, hostWidthPx) else it }
    val minY = minOf(rawY1, rawY2).let { if (hostHeightPx.isFinite()) it.coerceIn(0f, hostHeightPx) else it }
    val maxY = maxOf(rawY1, rawY2).let { if (hostHeightPx.isFinite()) it.coerceIn(0f, hostHeightPx) else it }
    return ResizeRect(minX, minY, maxX, maxY)
}

/** 一次拖角的边界与尺寸上下限（像素，含底部拖动条），按下时算一次。 */
internal data class FloatingCornerResizeLimits(
    val bounds: ResizeRect,
    val minWidth: Float,
    val minHeight: Float,
    val maxWidth: Float,
    val maxHeight: Float,
    val dragBarPx: Float,
)

/**
 * 和调节界面拖悬浮四角同一套范围：宽高下限按屏幕短边算（[floatingResizeFloorWidthDp]、[floatingResizeFloorContentDp]），上限是屏宽；
 * 高度用悬浮调节高度范围。现在已经比下限小（之前吸附到方形按键点）时不强行撑大。
 */
internal fun floatingCornerResizeLimits(
    start: ResizeRect,
    hostWidthPx: Float,
    hostHeightPx: Float,
    bottomInsetPx: Float,
    screenWidthDp: Int,
    landscape: Boolean,
    density: Float,
    /** 屏幕短边（dp），决定拖小的下限；和调节界面同一个算法。 */
    screenShortSideDp: Int = minOf(screenWidthDp, (hostHeightPx / density.coerceAtLeast(0.1f)).roundToInt()),
): FloatingCornerResizeLimits {
    val d = density.coerceAtLeast(0.1f)
    val bounds = floatingViewportBounds(hostWidthPx, hostHeightPx, bottomInsetPx)
    val dragBarPx = floatingFooterHeightDp(screenShortSideDp) * d
    val availableWidthDp = (bounds.width / d).roundToInt()
    val availableHeightDp = (bounds.height / d).roundToInt()
    val widthRange = keyboardWidthBounds(screenWidthDp)
    val minWidthDp = floatingResizeFloorWidthDp(screenShortSideDp, availableWidthDp)
    val heightRange = floatingResizeHeightBounds((hostHeightPx / d).roundToInt(), landscape)
    val minContentDp = floatingResizeFloorContentDp(screenShortSideDp, availableHeightDp)
    return FloatingCornerResizeLimits(
        bounds = bounds,
        minWidth = (minWidthDp * d).coerceAtMost(start.width),
        minHeight = (minContentDp * d + dragBarPx).coerceAtMost(start.height),
        maxWidth = minOf(bounds.width, widthRange.last * d),
        maxHeight = heightRange.last * d + dragBarPx,
        dragBarPx = dragBarPx,
    )
}

/**
 * 拖角一步：[raw] 是只按上下限夹过的累计矩形（下一步接着在它上面加），返回值的第二项是显示出来的矩形，
 * 再按高宽比保护（贴近屏幕边时补回拖慢的距离，和调节界面一样）。分体键盘两半贴边，只改高度。
 */
internal fun floatingCornerResizeStep(
    start: ResizeRect,
    raw: ResizeRect,
    handle: ResizeHandle,
    dx: Float,
    dy: Float,
    limits: FloatingCornerResizeLimits,
    aspect: KeyboardAspectLimits?,
    heightOnly: Boolean,
    density: Float,
): Pair<ResizeRect, ResizeRect> {
    val next = raw.dragBy(
        handle = handle,
        dx = if (heightOnly) 0f else dx,
        dy = dy,
        bounds = limits.bounds,
        minWidth = limits.minWidth,
        minHeight = limits.minHeight,
        maxWidth = limits.maxWidth,
        maxHeight = limits.maxHeight,
    )
    val shown = if (aspect == null || heightOnly) next
        else start.resizeWithReachableWidth(next, handle, limits.bounds, aspect, density, limits.dragBarPx)
    return next to shown
}
