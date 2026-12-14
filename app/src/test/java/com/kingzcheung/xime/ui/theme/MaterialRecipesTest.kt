package com.kingzcheung.xime.ui.theme

import org.junit.Assert.*
import org.junit.Test

class MaterialRecipesTest {
    @Test fun ordinaryKeysAvoidGlowAndKeepTheOriginalUntouched() {
        VisualStyle.entries.forEach { style ->
            listOf(MaterialLevel.BASE, MaterialLevel.RAISED).forEach { level ->
                val p = MaterialRecipes.resolve(style, level)
                assertEquals(0f, p.glow, 0f)
            }
        }
        val original = MaterialRecipes.resolve(VisualStyle.ORIGINAL, MaterialLevel.BASE)
        assertEquals(0f, original.shade + original.tint + original.border +
            original.depth + original.glow, 0f)
    }

    @Test fun neonProvidesBorderAndFloatingGlow() {
        val neon = MaterialRecipes.resolve(VisualStyle.NEON, MaterialLevel.BASE)
        assertTrue(neon.border > 0f)
        assertTrue(neon.shade > 0f)
        assertEquals(0f, neon.glow, 0f)
        assertTrue(MaterialRecipes.resolve(VisualStyle.NEON, MaterialLevel.FLOATING).glow > 0f)
    }
}
