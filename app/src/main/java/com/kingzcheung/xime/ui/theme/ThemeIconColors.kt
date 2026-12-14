package com.kingzcheung.xime.ui.theme

/** 键盘主题到字幕桌面图标配色的映射。 */
object ThemeIconColors {
    val ids = listOf("lavender", "softblue", "sakura", "sunset", "aurora", "mint", "cream", "desert", "mono")

    fun forTheme(themeId: String): String = when (themeId) {
        SoftBlueTheme.ID -> "softblue"
        PureBlackTheme.ID, TransparentGlassTheme.ID -> "mono"
        "sakura_pink" -> "sakura"
        "sunset_gradient" -> "sunset"
        "aurora_gradient" -> "aurora"
        "mint_green" -> "mint"
        "cream_beige" -> "cream"
        "olivcelso_desert" -> "desert"
        CustomImageTheme.ID -> forTheme(CustomImageTheme.baseThemeId)
        else -> "lavender"
    }
}
