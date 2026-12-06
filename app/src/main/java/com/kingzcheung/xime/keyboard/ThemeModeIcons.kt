package com.kingzcheung.xime.keyboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 深浅色「自动（跟随系统）」图标：透明底外圆环 + 留缝内层左半实心圆（右半镂空），
 * 24x24 视框与 1.9 描边，20dp 工具栏和 26dp 菜单卡片下均清晰锐利。
 */
internal val ThemeAutoIcon: ImageVector by lazy {
    ImageVector.Builder("ThemeAuto", 24.dp, 24.dp, 24f, 24f)
        // 外圆环：圆心 (12, 12)，半径 9.0
        .path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(21.0f, 12.0f)
            arcTo(9.0f, 9.0f, 0f, isMoreThanHalf = true, isPositiveArc = false, x1 = 3.0f, y1 = 12.0f)
            arcTo(9.0f, 9.0f, 0f, isMoreThanHalf = true, isPositiveArc = false, x1 = 21.0f, y1 = 12.0f)
            close()
        }
        // 内层左半实心半圆：圆心 (12, 12)，半径 6.2（与外环留出同心间距）
        .path(
            fill = SolidColor(Color.Black),
            stroke = null,
        ) {
            moveTo(12.0f, 5.8f)
            arcTo(6.2f, 6.2f, 0f, isMoreThanHalf = false, isPositiveArc = false, x1 = 12.0f, y1 = 18.2f)
            close()
        }
        .build()
}
