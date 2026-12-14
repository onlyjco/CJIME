package com.kingzcheung.xime.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp

/** Material shading uses the surface it is applied to, not an unrelated host page palette. */
@Immutable
internal data class MaterialPalette(val surface: Color, val accent: Color)
internal val LocalMaterialPalette = staticCompositionLocalOf<MaterialPalette?> { null }

/**
 * Draw only the selected surface treatment; theme colors and hit bounds stay unchanged.
 * [bottomRadius] differs from [radius] only for a bar that sits at the top of a card (the keyboard toolbar).
 */
internal fun Modifier.materialSurface(style: VisualStyle, radius: Dp, level: MaterialLevel, bottomRadius: Dp = radius): Modifier {
    if (style == VisualStyle.ORIGINAL) return this
    return composed {
        val colors = MaterialTheme.colorScheme
        val palette = LocalMaterialPalette.current ?: MaterialPalette(colors.surface, colors.primary)
        val dark = palette.surface.luminance() < .5f
        val recipe = MaterialRecipes.resolve(style, level)
        val shadow = lerp(palette.accent, Color.Black, if (dark) .75f else .30f)
        val edge = palette.accent
        drawWithCache {
            val inset = .5f * density
            val bounds = Rect(inset, inset, size.width - inset, size.height - inset)
            val corner = CornerRadius(radius.toPx().coerceAtMost(size.minDimension / 2).coerceAtLeast(0f))
            val bottom = CornerRadius(bottomRadius.toPx().coerceAtMost(size.minDimension / 2).coerceAtLeast(0f))
            val path = Path().apply { addRoundRect(RoundRect(bounds, corner, corner, bottom, bottom)) }
            val depth = Brush.verticalGradient(
                listOf(Color.Transparent, shadow.copy(alpha = recipe.depth)),
                size.height * .60f, size.height.coerceAtLeast(1f),
            )
            onDrawWithContent {
                if (bounds.width > 0 && bounds.height > 0) clipPath(path) {
                    if (recipe.shade > 0f) drawPath(path, Color.Black.copy(alpha = recipe.shade * if (dark) 1f else .35f))
                    if (recipe.tint > 0f) drawPath(path, palette.accent.copy(alpha = recipe.tint * if (dark) 1f else .7f))
                    if (recipe.depth > 0f) drawRect(depth, topLeft = Offset(0f, size.height * .60f), size = Size(size.width, size.height * .40f))
                    if (recipe.glow > 0f) drawPath(path, palette.accent.copy(alpha = recipe.glow), style = Stroke(3f * density))
                    if (recipe.border > 0f) drawPath(path, edge.copy(alpha = recipe.border), style = Stroke(density))
                }
                drawContent()
            }
        }
    }
}

/** The selected theme already supplies the environment; materials do not replace it. */
fun Modifier.visualEnvironment(style: VisualStyle): Modifier = this
