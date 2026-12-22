package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** 所有键盘共用键帽内容尺度：跟随实际键帽，不能用屏幕尺寸放大悬浮键盘。 */
internal object KeyboardKeyMetrics {
    val FunctionIconSize = 20.dp
    val LabelSize = 18.sp

    fun longPressMenuWidthPx(keyWidth: Float, cells: Int, keyboardWidth: Float, margin: Float): Float =
        (cells.coerceAtLeast(1) * keyWidth.coerceAtLeast(1f))
            .coerceAtMost((keyboardWidth - 2f * margin).coerceAtLeast(1f))

    /** 长按选项条离屏幕边留的空。 */
    val LongPressMenuMargin = 4.dp

    /**
     * 长按选项条的左边和每格宽（和 [keyLeft] 同一坐标）。画气泡（[measureSwipeBubble]）和手指选哪一格
     * （[longPressMenuIndex]）都用它，选中的就是手指上方画着的那一格。
     * 文字项至少按三格宽排，图标项一项一格；条以按键为中心，碰到键盘边就往里挪。
     * [keyboardWidth] 不知道时（null）不往里挪。
     */
    fun longPressMenuCells(keyLeft: Float, keyWidth: Float, count: Int, iconMenu: Boolean,
        keyboardWidth: Float?, margin: Float, defaultIndex: Int = -1): LongPressMenuCells {
        val n = count.coerceAtLeast(1)
        val cellMin = if (iconMenu) n else maxOf(n, 3)
        val bodyWidth = longPressMenuWidthPx(keyWidth, cellMin, keyboardWidth ?: Float.MAX_VALUE, margin)
        val cellWidth = bodyWidth / n
        val anchored = if (defaultIndex in 0 until n) {
            keyLeft + keyWidth / 2f - (defaultIndex + 0.5f) * cellWidth
        } else {
            keyLeft + keyWidth / 2f - bodyWidth / 2f
        }
        val left = if (keyboardWidth == null) anchored
            else anchored.coerceIn(margin, maxOf(margin, keyboardWidth - bodyWidth - margin))
        return LongPressMenuCells(left, bodyWidth, cellWidth)
    }

    /** 手指在 [x]（和 [cells] 同一坐标）时落在第几格。 */
    fun longPressMenuIndex(x: Float, cells: LongPressMenuCells, count: Int): Int {
        if (count <= 1 || cells.cellWidth <= 0f) return 0
        return kotlin.math.floor((x - cells.left) / cells.cellWidth).toInt().coerceIn(0, count - 1)
    }

    /**
     * 带默认项（如九键长按中间数字、26 键居中大写）的滑动选择映射：
     * 手指停在按下点 [anchorX] 时仍选默认项；向左右滑动时，把手指到菜单边缘的剩余距离线性映射到
     * 默认项中心到菜单边缘的距离，确保边缘键（如九键 3/6/9、4/7）在屏幕内就能顺滑够到最外侧符号；
     * 居中键上两边距离相等，仍保持 1:1 格宽手感。
     */
    fun longPressAnchoredSelectionX(
        fingerX: Float,
        anchorX: Float,
        cells: LongPressMenuCells,
        defaultIndex: Int,
    ): Float {
        val defaultCenterX = cells.left + (defaultIndex + 0.5f) * cells.cellWidth
        val dx = fingerX - anchorX
        if (dx == 0f || cells.width <= 0f) return defaultCenterX
        val menuLeft = cells.left
        val menuRight = cells.left + cells.width
        return if (dx > 0f) {
            val menuSpan = (menuRight - defaultCenterX).coerceAtLeast(0f)
            val fingerSpan = menuRight - anchorX
            if (fingerSpan <= 0f) menuRight else defaultCenterX + dx * (menuSpan / fingerSpan)
        } else {
            val menuSpan = (defaultCenterX - menuLeft).coerceAtLeast(0f)
            val fingerSpan = anchorX - menuLeft
            if (fingerSpan <= 0f) menuLeft else defaultCenterX + dx * (menuSpan / fingerSpan)
        }
    }

    fun contentScale(widthDp: Float, heightDp: Float): Float {
        // Compose 按像素分配等权行列，兄弟键可能相差不足 1dp；字号不能跟着逐键抖动。
        val scale = adaptiveKeyContentScale(minOf(widthDp, heightDp))
        return (scale * 8f).roundToInt() / 8f
    }

    /** 文本和图标使用相同放大倍率，额外限制长标签、大系统字号和矮键帽。 */
    fun labelSizeSp(text: String, baseSp: Float, widthDp: Float, heightDp: Float,
        fontScale: Float, textScale: Float = 1f, scaleOverride: Float? = null): Float {
        val scale = fontScale.coerceAtLeast(0.1f)
        // 单个非 CJK 字符（如 26 键单字母/数字）实际字宽明显小于全宽汉字，不再被 coerceAtLeast(1f) 当成全宽汉字卡死，
        // 避免同排宽键（如延伸的 A/L）比普通单字母键大一圈，也释放矮键盘上的主字缩放空间；多字与汉字保持原严格边界。
        val singleNarrow = text.length == 1 && text[0].code < 0x2E80
        val widthUnits = if (singleNarrow) 0.78f
            else text.sumOf { if (it.code < 0x2E80) 0.6 else 1.0 }.toFloat().coerceAtLeast(1f)
        val heightFactor = if (singleNarrow) 1.22f else 1.4f
        return minOf(baseSp * (scaleOverride ?: contentScale(widthDp, heightDp)) * textScale,
            (widthDp - 4f).coerceAtLeast(1f) / (widthUnits * scale * 1.08f),
            (heightDp - 2f).coerceAtLeast(1f) / (scale * heightFactor)).coerceAtLeast(1f)
    }

    fun iconSizeDp(widthDp: Float, heightDp: Float, baseDp: Float = FunctionIconSize.value, scaleOverride: Float? = null): Float =
        minOf(baseDp * (scaleOverride ?: contentScale(widthDp, heightDp)),
            (minOf(widthDp, heightDp) - 4f).coerceAtLeast(1f))

    fun hintOffsetDp(heightDp: Float, hintSizeSp: Float, fontScale: Float, contentScale: Float): Float =
        adaptiveHintOffsetDp(contentScale)
            // 矮键上提示贴顶只留 1dp（行高本身上方还有约 1dp 留白），给下面的图标多让 1dp。
            .coerceAtMost(((heightDp - hintSizeSp * fontScale * 1.2f) / 2f - 1f).coerceAtLeast(0f))

    /**
     * 图标键上方的提示文字（清空、重输）会不会压到图标：文字中心在键中心上方 [hintCenterAboveDp]。
     * Material 图标的字形约占图标框的 75%，汉字字形约等于字号；两者之间至少留 1dp，
     * 放不下（矮键、大字号）时只画图标。
     */
    fun hintClearsIcon(hintCenterAboveDp: Float, hintSizeSp: Float, fontScale: Float, iconDp: Float): Boolean =
        hintCenterAboveDp - hintSizeSp * fontScale / 2f >= iconDp * 0.375f + 1f

    data class IconKeyHintLayout(
        val hintSizeSp: Float,
        val iconSizeDp: Float,
        val hintOffsetDp: Float,
        val fits: Boolean,
    )

    /**
     * 图标功能键（删除「清空/撤回」、回车「发送」等）提示字自适应排版：
     * 默认放得下时保持原值不变；放不下（如多排快捷栏压矮键高、放大角标字号或系统字号）时，
     * 依次放开贴边偏移、温和缩小提示字号、微收图标尺寸（底线 7sp / 16dp），始终守住与图标 1dp 间距；
     * 仅极端矮键连底线都压图标时才隐藏文字并恢复原图标尺寸。
     */
    fun fitIconKeyHints(
        heightDp: Float,
        preferredHintSp: Float,
        preferredIconDp: Float,
        fontScale: Float,
        contentScale: Float,
        minHintSp: Float = 7f,
        minIconDp: Float = 16f,
    ): IconKeyHintLayout {
        val fs = fontScale.coerceAtLeast(0.1f)
        val defaultOffset = hintOffsetDp(heightDp, preferredHintSp, fs, contentScale)
        if (hintClearsIcon(defaultOffset, preferredHintSp, fs, preferredIconDp)) {
            return IconKeyHintLayout(preferredHintSp, preferredIconDp, defaultOffset, fits = true)
        }
        fun maxEdgeOffset(hintSp: Float): Float = ((heightDp - hintSp * fs * 1.2f) / 2f - 1f).coerceAtLeast(0f)
        val expandedOffset = maxEdgeOffset(preferredHintSp)
        if (hintClearsIcon(expandedOffset, preferredHintSp, fs, preferredIconDp)) {
            return IconKeyHintLayout(preferredHintSp, preferredIconDp, expandedOffset, fits = true)
        }
        val hintFloor = minOf(preferredHintSp, minHintSp)
        val iconFloor = minOf(preferredIconDp, minIconDp)
        // 由 (h - 1.2*s*fs)/2 - 1 - 0.5*s*fs >= icon*0.375 + 1 解得 s 的上限；留 0.02sp 浮点余量。
        fun tryWithIcon(iconDp: Float): IconKeyHintLayout? {
            val available = (heightDp / 2f - 1f) - (iconDp * 0.375f + 1f)
            val candidateSp = (available / (1.1f * fs) - 0.02f).coerceAtMost(preferredHintSp)
            if (candidateSp < hintFloor) return null
            val offset = maxEdgeOffset(candidateSp)
            return if (hintClearsIcon(offset, candidateSp, fs, iconDp)) {
                IconKeyHintLayout(candidateSp, iconDp, offset, fits = true)
            } else null
        }
        tryWithIcon(preferredIconDp)?.let { return it }
        tryWithIcon(iconFloor)?.let { return it }
        return IconKeyHintLayout(preferredHintSp, preferredIconDp, defaultOffset, fits = false)
    }
}

/** Grid siblings share one scale; sub-pixel cell allocation must not change their font size. */
internal val LocalKeyboardKeyContentScale = staticCompositionLocalOf<Float?> { null }

@Composable
internal fun keyContentScale(widthDp: Float, heightDp: Float): Float =
    LocalKeyboardKeyContentScale.current ?: KeyboardKeyMetrics.contentScale(widthDp, heightDp)

@Composable
internal fun keyLabelSizeSp(text: String, baseSp: Float, widthDp: Float, heightDp: Float,
    fontScale: Float, textScale: Float = 1f): Float =
    KeyboardKeyMetrics.labelSizeSp(text, baseSp, widthDp, heightDp, fontScale, textScale,
        keyContentScale(widthDp, heightDp))

@Composable
internal fun keyIconSizeDp(widthDp: Float, heightDp: Float, baseDp: Float = KeyboardKeyMetrics.FunctionIconSize.value): Float =
    KeyboardKeyMetrics.iconSizeDp(widthDp, heightDp, baseDp, keyContentScale(widthDp, heightDp))

/** 长按选项条：[left] 起，共 [width] 宽，每格 [cellWidth]。 */
internal data class LongPressMenuCells(val left: Float, val width: Float, val cellWidth: Float)

/**
 * 键盘这一刻在窗口里的位置（和按键 boundsInRoot 同一坐标），给长按选项条算靠边往里挪了多少。
 * 每个键盘布局在根上提供；没提供时选项条按不靠边算。
 */
internal val LocalLongPressMenuKeyboard = staticCompositionLocalOf<(() -> Rect)?> { null }
