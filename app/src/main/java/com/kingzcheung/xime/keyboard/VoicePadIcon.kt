package com.kingzcheung.xime.keyboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 语音小键盘工具栏图标：与悬浮窗图标（PictureInPictureAlt）完全一致的外框尺寸（1..23 x 3..21），
 * 去掉内部小框并居中放入简洁麦克风标志。
 */
internal val VoicePadIcon: ImageVector by lazy {
    ImageVector.Builder("VoicePad", 24.dp, 24.dp, 24f, 24f)
        // 外框与 Icons.Outlined.PictureInPictureAlt（M21,3H3..23,21，2dp 描边）完全对齐
        .path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.0f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(3.5f, 4.0f)
            lineTo(20.5f, 4.0f)
            quadTo(22.0f, 4.0f, 22.0f, 5.5f)
            lineTo(22.0f, 18.5f)
            quadTo(22.0f, 20.0f, 20.5f, 20.0f)
            lineTo(3.5f, 20.0f)
            quadTo(2.0f, 20.0f, 2.0f, 18.5f)
            lineTo(2.0f, 5.5f)
            quadTo(2.0f, 4.0f, 3.5f, 4.0f)
            close()
        }
        // 中央麦克风音头胶囊
        .path(fill = SolidColor(Color.Black)) {
            moveTo(12.0f, 7.0f)
            curveTo(12.9f, 7.0f, 13.6f, 7.72f, 13.6f, 8.6f)
            lineTo(13.6f, 11.4f)
            curveTo(13.6f, 12.28f, 12.9f, 13.0f, 12.0f, 13.0f)
            curveTo(11.1f, 13.0f, 10.4f, 12.28f, 10.4f, 11.4f)
            lineTo(10.4f, 8.6f)
            curveTo(10.4f, 7.72f, 11.1f, 7.0f, 12.0f, 7.0f)
            close()
        }
        // 麦克风 U 型支架与底座
        .path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.55f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(8.5f, 11.2f)
            curveTo(8.5f, 13.3f, 10.05f, 14.9f, 12.0f, 14.9f)
            curveTo(13.95f, 14.9f, 15.5f, 13.3f, 15.5f, 11.2f)
            moveTo(12.0f, 14.9f)
            lineTo(12.0f, 17.1f)
            moveTo(10.0f, 17.1f)
            lineTo(14.0f, 17.1f)
        }
        .build()
}

/**
 * 切换单钮球图标：沿用外圆环形态（类似 RadioButtonChecked 外圈），去掉内部实心圆并居中换成麦克风标志。
 */
internal val VoiceOrbSwitchIcon: ImageVector by lazy {
    ImageVector.Builder("VoiceOrbSwitch", 24.dp, 24.dp, 24f, 24f)
        // 外圆环收至 r=7.8 / 描边 1.75（外径约 17.35），与同排剪贴板、键盘图标的视觉边界均衡。
        .path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.75f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(12.0f, 4.2f)
            arcTo(7.8f, 7.8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 11.99f, 4.2f)
            close()
        }
        // 中央麦克风音头胶囊（按 0.85 比例同步微缩居中）
        .path(fill = SolidColor(Color.Black)) {
            moveTo(12.0f, 7.58f)
            curveTo(12.75f, 7.58f, 13.32f, 8.18f, 13.32f, 8.9f)
            lineTo(13.32f, 11.36f)
            curveTo(13.32f, 12.08f, 12.75f, 12.68f, 12.0f, 12.68f)
            curveTo(11.25f, 12.68f, 10.68f, 12.08f, 10.68f, 11.36f)
            lineTo(10.68f, 8.9f)
            curveTo(10.68f, 8.18f, 11.25f, 7.58f, 12.0f, 7.58f)
            close()
        }
        // 麦克风 U 型支架与底座
        .path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.35f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(9.20f, 11.15f)
            curveTo(9.20f, 12.85f, 10.45f, 14.17f, 12.0f, 14.17f)
            curveTo(13.55f, 14.17f, 14.80f, 12.85f, 14.80f, 11.15f)
            moveTo(12.0f, 14.17f)
            lineTo(12.0f, 16.08f)
            moveTo(10.38f, 16.08f)
            lineTo(13.62f, 16.08f)
        }
        .build()
}
