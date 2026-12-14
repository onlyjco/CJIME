package com.kingzcheung.xime.ui.theme

enum class MaterialLevel { BASE, RAISED, FLOATING }
data class SurfaceOptics(
    val shade: Float,
    val tint: Float,
    val border: Float,
    val depth: Float,
    val glow: Float,
)

internal object MaterialRecipes {
    fun resolve(style: VisualStyle, level: MaterialLevel): SurfaceOptics {
        val material = when (style) {
            VisualStyle.NEON -> SurfaceOptics(shade = 0.11f, tint = 0.025f, border = 0.36f, depth = 0.02f, glow = 0.07f)
            VisualStyle.ORIGINAL -> SurfaceOptics(0f, 0f, 0f, 0f, 0f)
        }
        val intensity = when (level) {
            MaterialLevel.BASE -> 1.0f
            MaterialLevel.RAISED -> 1.15f
            MaterialLevel.FLOATING -> 1.25f
        }
        return material.copy(
            shade = material.shade * intensity,
            tint = material.tint * intensity,
            border = material.border * intensity,
            depth = material.depth * intensity,
            glow = if (style == VisualStyle.NEON && level == MaterialLevel.FLOATING) material.glow * intensity else 0f
        )
    }
}
