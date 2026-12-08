package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.kingzcheung.xime.settings.StudioStickerItem
import com.kingzcheung.xime.settings.rememberStudioSkinImage
import kotlin.math.roundToInt

/**
 * 贴纸渲染计算结果（用于绘制与编辑器点击/选框精确对齐）。
 */
internal data class ResolvedStickerBounds(
    val centerX: Float,
    val centerY: Float,
    val widthPx: Float,
    val heightPx: Float,
)

internal fun resolveStickerBounds(
    sticker: StudioStickerItem,
    bitmapWidth: Int,
    bitmapHeight: Int,
    cardWidthPx: Float,
    cardHeightPx: Float,
    topOverhangPx: Float,
): ResolvedStickerBounds {
    val aspect = (bitmapWidth.toFloat() / bitmapHeight.toFloat().coerceAtLeast(1f)).coerceIn(0.15f, 6f)
    val drawW = (cardWidthPx * sticker.widthFraction).coerceAtLeast(12f)
    val drawH = (drawW / aspect).coerceAtLeast(12f)
    val cx = cardWidthPx * sticker.xFraction
    val cy = topOverhangPx + cardHeightPx * sticker.yFraction
    return ResolvedStickerBounds(cx, cy, drawW, drawH)
}

internal fun DrawScope.drawStudioSticker(
    sticker: StudioStickerItem,
    bitmap: ImageBitmap,
    cardWidthPx: Float,
    cardHeightPx: Float,
    topOverhangPx: Float,
): ResolvedStickerBounds {
    val b = resolveStickerBounds(sticker, bitmap.width, bitmap.height, cardWidthPx, cardHeightPx, topOverhangPx)
    withTransform({
        translate(left = b.centerX, top = b.centerY)
        if (sticker.rotationDeg != 0f) {
            rotate(degrees = sticker.rotationDeg, pivot = Offset.Zero)
        }
        if (sticker.flipX) {
            scale(scaleX = -1f, scaleY = 1f, pivot = Offset.Zero)
        }
    }) {
        drawImage(
            image = bitmap,
            dstOffset = IntOffset((-b.widthPx / 2f).roundToInt(), (-b.heightPx / 2f).roundToInt()),
            dstSize = IntSize(b.widthPx.roundToInt().coerceAtLeast(1), b.heightPx.roundToInt().coerceAtLeast(1)),
            alpha = sticker.alpha.coerceIn(0.05f, 1f),
        )
    }
    return b
}

/**
 * 纯视觉装饰贴纸层：无任何触摸拦截（完全穿透），按列表顺序绘制。
 *
 * - [topOverhangPx] > 0 时，坐标系原点下移 [topOverhangPx] 作为键盘卡片顶边，允许贴纸向上超出最多 48dp。
 * - [clipTopBandOnly] = true 时，只绘制 `[0, topOverhangPx]` 的超界带（用于「键盘后 + 超界」层，
 *   卡片内部分由卡片内部背层绘制，避免半透明玻璃/背景时重复叠绘）。
 */
@Composable
internal fun StudioStickerLayer(
    stickers: List<StudioStickerItem>,
    cardWidthPx: Float = 0f,
    cardHeightPx: Float = 0f,
    topOverhangPx: Float = 0f,
    bottomInsetPx: Float = 0f,
    clipTopBandOnly: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (stickers.isEmpty()) return
    val bitmaps = stickers.map { it to rememberStudioSkinImage(it.imageFile) }
    Canvas(modifier = modifier.fillMaxSize().clipToBounds()) {
        val cw = if (cardWidthPx > 1f) cardWidthPx else size.width
        val ch = if (cardHeightPx > 1f) cardHeightPx else (size.height - topOverhangPx - bottomInsetPx).coerceAtLeast(1f)
        if (cw <= 1f || ch <= 1f) return@Canvas
        if (clipTopBandOnly) {
            if (topOverhangPx <= 0.5f) return@Canvas
            clipRect(left = 0f, top = 0f, right = size.width, bottom = topOverhangPx) {
                for ((sticker, bmp) in bitmaps) {
                    if (bmp != null) {
                        drawStudioSticker(sticker, bmp, cw, ch, topOverhangPx)
                    }
                }
            }
        } else {
            for ((sticker, bmp) in bitmaps) {
                if (bmp != null) {
                    drawStudioSticker(sticker, bmp, cw, ch, topOverhangPx)
                }
            }
        }
    }
}
