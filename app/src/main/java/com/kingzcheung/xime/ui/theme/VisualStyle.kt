package com.kingzcheung.xime.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Material only. Theme owns brightness, colors and background. */
enum class VisualStyle(val id: String, val title: String, val dark: Boolean? = null) {
    ORIGINAL("original", "默认"),
    NEON("neon", "霓光描边");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: ORIGINAL

        /** 视觉样式可选项。 */
        val offered = entries.toList()

        fun forKeyboard(style: VisualStyle) = style
    }
}

object VisualStyles {
    var current by mutableStateOf(VisualStyle.ORIGINAL)
        internal set
}

fun Modifier.visualMaterial(style: VisualStyle, radius: Dp = 12.dp, level: MaterialLevel = MaterialLevel.BASE,
    bottomRadius: Dp = radius): Modifier =
    materialSurface(style, radius, level, bottomRadius)
