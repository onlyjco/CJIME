package com.kingzcheung.xime.ui.settings

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kingzcheung.xime.settings.StudioSkinImagesConfig
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal enum class SkinCropTarget(
    val title: String,
    val aspectRatio: Float,
    val outputWidth: Int,
    val outputHeight: Int,
    val prefix: String,
    val preserveAlpha: Boolean,
    val isKeyboardBg: Boolean,
    val sampleLabel: String = "",
) {
    KEYBOARD_BG_LIGHT("裁剪浅色键盘背景", 1.5f, 1080, 720, "kb_light", false, true),
    KEYBOARD_BG_DARK("裁剪深色键盘背景", 1.5f, 1080, 720, "kb_dark", false, true),
    LETTER_KEY("裁剪普通按键贴图", 0.85f, 240, 280, "key_letter", true, false, "A"),
    FUNCTION_KEY("裁剪功能键贴图", 1.15f, 280, 240, "key_fn", true, false, "⇧"),
    SPACE_KEY("裁剪空格键贴图", 3.5f, 560, 160, "key_space", true, false, "空格"),
    ENTER_KEY("裁剪回车键贴图", 1.35f, 320, 240, "key_enter", true, false, "↵"),
    SINGLE_KEY("裁剪单键独立贴图", 0.9f, 240, 266, "key_single", true, false, "键"),
}

/**
 * 内置简易皮肤图片裁剪与适配编辑器：
 * - 支持双指捏合缩放 / 单指拖动微调位置，也提供精确滑块（缩放、左右、上下）；
 * - 键盘背景模式叠加 26 键骨架参考线 + 实时遮罩预览；
 * - 按键贴图模式显示棋盘格（看清透明区域）+ 键帽圆角与示例字样。
 */
@Composable
internal fun StudioSkinEditorDialog(
    target: SkinCropTarget,
    sourceBitmap: Bitmap,
    isDarkPreview: Boolean,
    initialVeil: Float = if (isDarkPreview) StudioSkinImagesConfig.DEFAULT_VEIL_DARK else StudioSkinImagesConfig.DEFAULT_VEIL_LIGHT,
    saving: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (scale: Float, panXFraction: Float, panYFraction: Float, veil: Float) -> Unit,
) {
    val previewImage = remember(sourceBitmap) { sourceBitmap.asImageBitmap() }
    var scale by remember { mutableFloatStateOf(1.0f) }
    var panX by remember { mutableFloatStateOf(0f) } // -1..1
    var panY by remember { mutableFloatStateOf(0f) } // -1..1
    var veil by remember { mutableFloatStateOf(initialVeil.coerceIn(0f, StudioSkinImagesConfig.MAX_VEIL)) }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .wrapContentHeight(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(target.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "可直接在图上拖动或双指缩放，导出 ${target.outputWidth}x${target.outputHeight} 适配文件",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        enabled = !saving,
                        onClick = {
                            scale = 1.0f
                            panX = 0f
                            panY = 0f
                        },
                    ) { Text("居中复位") }
                }

                // 实时裁剪视口
                val previewBoxModifier = if (target.isKeyboardBg) {
                    Modifier.fillMaxWidth().aspectRatio(target.aspectRatio)
                } else {
                    Modifier
                        .height(170.dp)
                        .aspectRatio(target.aspectRatio)
                        .align(Alignment.CenterHorizontally)
                }

                Box(
                    modifier = previewBoxModifier
                        .clip(RoundedCornerShape(if (target.isKeyboardBg) 14.dp else 18.dp))
                        .pointerInput(sourceBitmap) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 3f)
                                scale = nextScale
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val srcW = sourceBitmap.width.toFloat().coerceAtLeast(1f)
                                val srcH = sourceBitmap.height.toFloat().coerceAtLeast(1f)
                                val baseScale = max(w / srcW, h / srcH)
                                val drawW = srcW * baseScale * nextScale
                                val drawH = srcH * baseScale * nextScale
                                val extraX = (drawW - w) / 2f
                                val extraY = (drawH - h) / 2f
                                if (extraX > 1f) panX = (panX + pan.x / extraX).coerceIn(-1f, 1f)
                                if (extraY > 1f) panY = (panY + pan.y / extraY).coerceIn(-1f, 1f)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // 透明贴图棋盘格底
                        if (!target.isKeyboardBg) {
                            val cell = 10.dp.toPx()
                            val cols = (size.width / cell).toInt() + 1
                            val rows = (size.height / cell).toInt() + 1
                            for (r in 0 until rows) {
                                for (c in 0 until cols) {
                                    drawRect(
                                        color = if ((r + c) % 2 == 0) Color(0xFFE5E7EB) else Color(0xFFFFFFFF),
                                        topLeft = Offset(c * cell, r * cell),
                                        size = Size(cell, cell),
                                    )
                                }
                            }
                        }
                        val srcW = previewImage.width.toFloat().coerceAtLeast(1f)
                        val srcH = previewImage.height.toFloat().coerceAtLeast(1f)
                        val baseScale = max(size.width / srcW, size.height / srcH)
                        val finalScale = baseScale * scale.coerceIn(1f, 3f)
                        val drawW = srcW * finalScale
                        val drawH = srcH * finalScale
                        val extraX = ((drawW - size.width) / 2f).coerceAtLeast(0f)
                        val extraY = ((drawH - size.height) / 2f).coerceAtLeast(0f)
                        val dx = (size.width - drawW) / 2f + panX.coerceIn(-1f, 1f) * extraX
                        val dy = (size.height - drawH) / 2f + panY.coerceIn(-1f, 1f) * extraY

                        drawImage(
                            image = previewImage,
                            dstOffset = IntOffset(dx.roundToInt(), dy.roundToInt()),
                            dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
                        )

                        if (target.isKeyboardBg) {
                            // 叠加遮罩预览
                            val veilColor = if (isDarkPreview) Color.Black else Color.White
                            if (veil > 0.001f) {
                                drawRect(color = veilColor.copy(alpha = veil))
                            }
                            // 叠加 26 键骨架轮廓参考线，便于对齐构图主体
                            val outline = (if (isDarkPreview) Color.White else Color.Black).copy(alpha = 0.28f)
                            val keyFill = (if (isDarkPreview) Color.White else Color.Black).copy(alpha = 0.08f)
                            val pad = 6.dp.toPx()
                            val barH = size.height * 0.14f
                            drawRoundRect(
                                color = keyFill,
                                topLeft = Offset(pad, pad),
                                size = Size(size.width - pad * 2, barH),
                                cornerRadius = CornerRadius(6.dp.toPx()),
                            )
                            val rowsTop = pad + barH + 6.dp.toPx()
                            val rowAreaH = (size.height - rowsTop - pad).coerceAtLeast(1f)
                            val rowCounts = listOf(10, 9, 9, 5)
                            val rowH = (rowAreaH - 4.dp.toPx() * 3) / 4f
                            rowCounts.forEachIndexed { rIdx, count ->
                                val y = rowsTop + rIdx * (rowH + 4.dp.toPx())
                                val indent = if (rIdx == 1) size.width * 0.045f else 0f
                                val rowW = size.width - pad * 2 - indent * 2
                                val gap = 3.dp.toPx()
                                val keyW = (rowW - gap * (count - 1)) / count
                                for (k in 0 until count) {
                                    val x = pad + indent + k * (keyW + gap)
                                    drawRoundRect(
                                        color = keyFill,
                                        topLeft = Offset(x, y),
                                        size = Size(keyW, rowH),
                                        cornerRadius = CornerRadius(5.dp.toPx()),
                                    )
                                    drawRoundRect(
                                        color = outline,
                                        topLeft = Offset(x, y),
                                        size = Size(keyW, rowH),
                                        cornerRadius = CornerRadius(5.dp.toPx()),
                                        style = Stroke(width = 0.8.dp.toPx()),
                                    )
                                }
                            }
                        } else {
                            drawRoundRect(
                                color = Color(0x883B82F6),
                                topLeft = Offset.Zero,
                                size = size,
                                cornerRadius = CornerRadius(18.dp.toPx()),
                                style = Stroke(width = 2.dp.toPx()),
                            )
                        }
                    }

                    if (!target.isKeyboardBg && target.sampleLabel.isNotEmpty()) {
                        Text(
                            text = target.sampleLabel,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDarkPreview) Color.White.copy(alpha = 0.9f) else Color(0xFF1F1F1F).copy(alpha = 0.9f),
                        )
                    }
                }

                // 精确滑块区
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("缩放倍率", style = MaterialTheme.typography.labelMedium)
                        Text("${String.format("%.2f", scale)}x", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(value = scale, onValueChange = { scale = it }, valueRange = 1f..3f)

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("左右位置", style = MaterialTheme.typography.labelMedium)
                        Text("${(panX * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                    }
                    Slider(value = panX, onValueChange = { panX = it }, valueRange = -1f..1f)

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("上下位置", style = MaterialTheme.typography.labelMedium)
                        Text("${(panY * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                    }
                    Slider(value = panY, onValueChange = { panY = it }, valueRange = -1f..1f)

                    if (target.isKeyboardBg) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("遮罩强度（越高按键文字越清楚）", style = MaterialTheme.typography.labelMedium)
                            Text("${(veil * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(value = veil, onValueChange = { veil = it }, valueRange = 0f..StudioSkinImagesConfig.MAX_VEIL)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(enabled = !saving, onClick = onDismiss) { Text("取消") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = !saving,
                        onClick = { onConfirm(scale, panX, panY, veil) },
                    ) {
                        Text(if (saving) "处理中…" else "裁剪并应用")
                    }
                }
            }
        }
    }
}
