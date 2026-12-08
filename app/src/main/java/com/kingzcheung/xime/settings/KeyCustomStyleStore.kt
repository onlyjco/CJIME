package com.kingzcheung.xime.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * 视觉工坊全局全自由调色板覆盖（浅色 / 深色分开保存，每个色槽均携带完整 ARGB 透明度）。
 * 所有字段均为可选，null 表示继承当前主题默认色。
 */
data class StudioPaletteOverride(
    /** 键盘整体底色（支持半透明叠在背景图上）。 */
    val keyboardBgArgb: Int? = null,
    /** 底部留白 / 底部导航区背景色。 */
    val bottomBarBgArgb: Int? = null,
    /** 候选栏背景色。 */
    val candidateBarBgArgb: Int? = null,
    /** 拼音预编辑条 / 键盘内嵌输入框底色。 */
    val inputBoxBgArgb: Int? = null,
    /** 拼音预编辑条 / 键盘内嵌输入框文字色。 */
    val inputBoxTextArgb: Int? = null,
    /** 普通按键（字母/数字）底色。 */
    val keyBgArgb: Int? = null,
    /** 普通按键主字色。 */
    val keyTextArgb: Int? = null,
    /** 按键角标 / 上滑提示副字色。 */
    val keySubTextArgb: Int? = null,
    /** 功能键（Shift / 删除 / 符号 / 切换语言等）底色。 */
    val functionKeyBgArgb: Int? = null,
    /** 功能键文字与图标色。 */
    val functionKeyTextArgb: Int? = null,
    /** 回车 / 发送键底色。 */
    val enterKeyBgArgb: Int? = null,
    /** 候选次选词文字色。 */
    val candidateTextArgb: Int? = null,
    /** 候选首选词文字色。 */
    val candidateSelectedTextArgb: Int? = null,
    /** 强调色（光标、焦点高亮、选中态）。 */
    val accentArgb: Int? = null,
) {
    val isEmpty: Boolean
        get() = keyboardBgArgb == null &&
            bottomBarBgArgb == null &&
            candidateBarBgArgb == null &&
            inputBoxBgArgb == null &&
            inputBoxTextArgb == null &&
            keyBgArgb == null &&
            keyTextArgb == null &&
            keySubTextArgb == null &&
            functionKeyBgArgb == null &&
            functionKeyTextArgb == null &&
            enterKeyBgArgb == null &&
            candidateTextArgb == null &&
            candidateSelectedTextArgb == null &&
            accentArgb == null
}

/**
 * 视觉工坊全局文字排版与自定义字体覆盖（跨浅色 / 深色共用）。
 * 字体路径为相对于应用私有目录 `studio_fonts/` 的文件名（或绝对私有路径）。
 */
data class StudioTypographyConfig(
    /** 按键主字大小倍率（0.70f..1.50f）。 */
    val keyTextScale: Float? = null,
    /** 按键主字字重（100..900，步进 100）。 */
    val keyTextWeight: Int? = null,
    /** 按键角标 / 上滑副字大小倍率（0.70f..1.60f）。 */
    val keySubTextScale: Float? = null,
    /** 按键角标 / 上滑副字字重（100..900）。 */
    val keySubTextWeight: Int? = null,
    /** 候选词大小倍率（0.70f..1.50f）。 */
    val candidateTextScale: Float? = null,
    /** 候选词字重（100..900）。 */
    val candidateTextWeight: Int? = null,
    /** 拼音预编辑字号倍率（0.70f..1.60f）。 */
    val preeditTextScale: Float? = null,
    /** 拼音预编辑字重（100..900）。 */
    val preeditTextWeight: Int? = null,
    /** 候选注释字号倍率（0.70f..1.60f）。 */
    val commentTextScale: Float? = null,
    /** 导入的全局统一字体（存于 `studio_fonts/` 下，未单独指定的分区自动继承）。 */
    val globalFontFile: String? = null,
    /** 按键区独立字体（为空时继承 [globalFontFile]）。 */
    val keyFontFile: String? = null,
    /** 字根 / 键面角标独立字体（不自动继承全局字体，防止装饰字体覆盖形码字根）。 */
    val keyLabelFontFile: String? = null,
    /** 候选词独立字体（为空时继承 [globalFontFile]）。 */
    val candidateFontFile: String? = null,
    /** 注释独立字体（为空时继承 [globalFontFile]）。 */
    val commentFontFile: String? = null,
) {
    val isEmpty: Boolean
        get() = keyTextScale == null &&
            keyTextWeight == null &&
            keySubTextScale == null &&
            keySubTextWeight == null &&
            candidateTextScale == null &&
            candidateTextWeight == null &&
            preeditTextScale == null &&
            preeditTextWeight == null &&
            commentTextScale == null &&
            globalFontFile.isNullOrBlank() &&
            keyFontFile.isNullOrBlank() &&
            keyLabelFontFile.isNullOrBlank() &&
            candidateFontFile.isNullOrBlank() &&
            commentFontFile.isNullOrBlank()

    fun resolvedKeyFont(): String? = keyFontFile?.takeIf { it.isNotBlank() } ?: globalFontFile?.takeIf { it.isNotBlank() }
    fun resolvedKeyLabelFont(): String? = keyLabelFontFile?.takeIf { it.isNotBlank() }
    fun resolvedCandidateFont(): String? = candidateFontFile?.takeIf { it.isNotBlank() } ?: globalFontFile?.takeIf { it.isNotBlank() }
    fun resolvedCommentFont(): String? = commentFontFile?.takeIf { it.isNotBlank() } ?: globalFontFile?.takeIf { it.isNotBlank() }

    fun keyWeightOr(default: FontWeight): FontWeight =
        keyTextWeight?.coerceIn(100, 900)?.let { FontWeight(it) } ?: default

    fun keySubWeightOr(default: FontWeight): FontWeight =
        keySubTextWeight?.coerceIn(100, 900)?.let { FontWeight(it) } ?: default

    fun candidateWeightOr(default: FontWeight, isSelected: Boolean): FontWeight {
        val base = candidateTextWeight?.coerceIn(100, 900) ?: return default
        return FontWeight(if (isSelected) (base + 100).coerceAtMost(900) else base)
    }

    fun preeditWeightOr(default: FontWeight): FontWeight =
        preeditTextWeight?.coerceIn(100, 900)?.let { FontWeight(it) } ?: default

    companion object {
        val EMPTY = StudioTypographyConfig()
        const val MIN_TEXT_SCALE = 0.70f
        const val MAX_TEXT_SCALE = 1.50f
        const val MAX_SUB_TEXT_SCALE = 1.60f
        const val MIN_WEIGHT = 100
        const val MAX_WEIGHT = 900
    }
}

/**
 * 单个按键的几何与圆角覆盖（跨浅色/深色共用）。
 * 所有字段均为可选，null 表示继承全局/默认。
 */
data class KeyGeometryOverride(
    /** 行内宽度倍率（0.6f..2.0f），默认 1.0f；同排其他键按权重等比让出或补足。 */
    val widthScale: Float? = null,
    /** 单键视觉内缩调整（dp，-1.5f..8.0f）：负值更饱满，正值更小巧，不破坏触摸区与行对齐。 */
    val visualInsetDp: Float? = null,
    /** 单键圆角半径（dp，0f..24f）。 */
    val cornerRadiusDp: Float? = null,
    /** 26 键 / 14 键底排的符号、数字、回车键：与数字/符号键盘底部列宽保持对齐。 */
    val alignToPanelColumn: Boolean = false,
) {
    val isEmpty: Boolean get() = widthScale == null && visualInsetDp == null && cornerRadiusDp == null && !alignToPanelColumn
}

/**
 * 视觉工坊自定义图片皮肤配置（键盘背景图与按键贴图，文件存放在隔离目录 `filesDir/studio_skins/`）。
 */
data class StudioSkinImagesConfig(
    /** 浅色键盘背景图文件名。 */
    val keyboardBgLightFile: String? = null,
    /** 深色键盘背景图文件名；为空时自动复用浅色图。 */
    val keyboardBgDarkFile: String? = null,
    /** 浅色背景图遮罩强度（0f..0.9f，越大文字越清晰）。 */
    val keyboardBgVeilLight: Float = DEFAULT_VEIL_LIGHT,
    /** 深色背景图遮罩强度（0f..0.9f）。 */
    val keyboardBgVeilDark: Float = DEFAULT_VEIL_DARK,
    /** 全体普通按键（字母/数字）通用贴图。 */
    val letterKeyImageFile: String? = null,
    /** 全体功能键（Shift / 删除 / 符号 / 语言 / 标点）通用贴图。 */
    val functionKeyImageFile: String? = null,
    /** 空格键贴图。 */
    val spaceKeyImageFile: String? = null,
    /** 回车/发送键贴图。 */
    val enterKeyImageFile: String? = null,
    /** 按键贴图不透明度（0.1f..1f）。 */
    val keyImageAlpha: Float = 1.0f,
) {
    val isEmpty: Boolean
        get() = keyboardBgLightFile.isNullOrBlank() &&
            keyboardBgDarkFile.isNullOrBlank() &&
            letterKeyImageFile.isNullOrBlank() &&
            functionKeyImageFile.isNullOrBlank() &&
            spaceKeyImageFile.isNullOrBlank() &&
            enterKeyImageFile.isNullOrBlank()

    fun keyboardBgFileFor(isDark: Boolean): String? =
        if (isDark) keyboardBgDarkFile?.takeIf { it.isNotBlank() } ?: keyboardBgLightFile?.takeIf { it.isNotBlank() }
        else keyboardBgLightFile?.takeIf { it.isNotBlank() }

    fun keyboardBgVeilFor(isDark: Boolean): Float =
        (if (isDark) keyboardBgVeilDark else keyboardBgVeilLight).coerceIn(0f, MAX_VEIL)

    fun groupKeyImageFor(keyId: String?): String? {
        if (keyId == null) return null
        return when (keyId) {
            "space" -> spaceKeyImageFile?.takeIf { it.isNotBlank() } ?: letterKeyImageFile?.takeIf { it.isNotBlank() }
            "enter" -> enterKeyImageFile?.takeIf { it.isNotBlank() } ?: functionKeyImageFile?.takeIf { it.isNotBlank() }
            "shift", "delete", "symbol", "number", "language", "comma", "period", "reset" ->
                functionKeyImageFile?.takeIf { it.isNotBlank() }
            else -> letterKeyImageFile?.takeIf { it.isNotBlank() }
        }
    }

    companion object {
        val EMPTY = StudioSkinImagesConfig()
        const val DEFAULT_VEIL_LIGHT = 0.25f
        const val DEFAULT_VEIL_DARK = 0.40f
        const val MAX_VEIL = 0.90f
    }
}

/**
 * 单个按键的独立皮肤覆盖（浅色 / 深色分开保存，切换暗黑模式不串色）。
 */
data class KeySkinOverride(
    /** 自定义背景色 ARGB（不含透明度覆写前的基色）。 */
    val bgColorArgb: Int? = null,
    /** 自定义文字/图标色 ARGB；为空且设置了背景色时自动按亮度反色。 */
    val textColorArgb: Int? = null,
    /** 背景不透明度（0f..1f）。 */
    val bgAlpha: Float? = null,
    /** 单键独立贴图文件名（存于 `studio_skins/`，优先级高于分组按键贴图）。 */
    val imageFile: String? = null,
    /** 单键独立贴图不透明度（0.1f..1f），与纯色背景透明度 [bgAlpha] 解耦，避免 0% 透明底压暗贴图。 */
    val imageAlpha: Float? = null,
) {
    val hasColorOverride: Boolean get() = bgColorArgb != null || textColorArgb != null || bgAlpha != null
    val isEmpty: Boolean get() = !hasColorOverride && imageFile.isNullOrBlank() && imageAlpha == null
}

/**
 * 单个编码显示区（贴边一体 / 悬浮窗口各自独立保存）的完整自定义外观配置。
 * 支持浅深色文字、背景、透明度、自定义背景图、边框、圆角、高度、水平内边距、对齐与独立字体/字号/字重。
 */
data class StudioPreeditStyleConfig(
    /** 最小高度（dp，20f..64f）；为空时走模式默认高度。 */
    val heightDp: Float? = null,
    /** 水平内边距（dp，4f..28f）；为空时走模式默认。 */
    val horizontalPaddingDp: Float? = null,
    /** 圆角半径（dp，0f..24f）；贴边模式作用顶两角（底边直角紧贴候选栏），悬浮模式作用四角。 */
    val cornerRadiusDp: Float? = null,
    /** 对齐方式（left / center / right）；贴边模式决定在候选栏上方的靠齐位置。 */
    val align: String? = null,
    /** 字号倍率（0.70f..1.60f）；为空时回退全局 preeditTextScale 或默认字号。 */
    val textScale: Float? = null,
    /** 字重（100..900，步进 100）；为空时回退全局 preeditTextWeight 或 Normal。 */
    val textWeight: Int? = null,
    /** 独立字体文件名（位于 StudioFontManager 字体目录）；为空时跟随候选/全局字体。 */
    val fontFile: String? = null,
    /** 浅色模式文字颜色 ARGB。 */
    val lightTextArgb: Int? = null,
    /** 深色模式文字颜色 ARGB。 */
    val darkTextArgb: Int? = null,
    /** 浅色模式背景颜色 ARGB。 */
    val lightBgArgb: Int? = null,
    /** 深色模式背景颜色 ARGB。 */
    val darkBgArgb: Int? = null,
    /** 背景不透明度（0f..1f）；为空时贴边跟键盘，悬浮按气泡不透明度。 */
    val bgAlpha: Float? = null,
    /** 浅色模式背景图文件名（位于 studio_skins/）。 */
    val bgImageLightFile: String? = null,
    /** 深色模式背景图文件名；为空时自动复用浅色图。 */
    val bgImageDarkFile: String? = null,
    /** 背景图不透明度（0.1f..1f）。 */
    val bgImageAlpha: Float? = null,
    /** 浅色模式边框颜色 ARGB。 */
    val lightBorderArgb: Int? = null,
    /** 深色模式边框颜色 ARGB。 */
    val darkBorderArgb: Int? = null,
    /** 边框宽度（dp，0f..3f）。 */
    val borderWidthDp: Float? = null,
) {
    val isEmpty: Boolean
        get() = heightDp == null &&
            horizontalPaddingDp == null &&
            cornerRadiusDp == null &&
            align.isNullOrBlank() &&
            textScale == null &&
            textWeight == null &&
            fontFile.isNullOrBlank() &&
            lightTextArgb == null &&
            darkTextArgb == null &&
            lightBgArgb == null &&
            darkBgArgb == null &&
            bgAlpha == null &&
            bgImageLightFile.isNullOrBlank() &&
            bgImageDarkFile.isNullOrBlank() &&
            bgImageAlpha == null &&
            lightBorderArgb == null &&
            darkBorderArgb == null &&
            borderWidthDp == null

    fun textArgbFor(isDark: Boolean): Int? = if (isDark) darkTextArgb else lightTextArgb
    fun bgArgbFor(isDark: Boolean): Int? = if (isDark) darkBgArgb else lightBgArgb
    fun borderArgbFor(isDark: Boolean): Int? = if (isDark) darkBorderArgb else lightBorderArgb

    fun bgImageFileFor(isDark: Boolean): String? =
        if (isDark) bgImageDarkFile?.takeIf { it.isNotBlank() } ?: bgImageLightFile?.takeIf { it.isNotBlank() }
        else bgImageLightFile?.takeIf { it.isNotBlank() }

    fun normalizedAlign(): String = when (align) {
        ALIGN_CENTER, ALIGN_RIGHT -> align
        else -> ALIGN_LEFT
    }

    fun resolvedWeight(fallback: FontWeight): FontWeight =
        textWeight?.coerceIn(MIN_WEIGHT, MAX_WEIGHT)?.let { FontWeight(it) } ?: fallback

    fun normalized(): StudioPreeditStyleConfig {
        fun cleanName(s: String?) = s?.trim()?.takeIf { it.isNotEmpty() }
        fun normStep(v: Float?, min: Float, max: Float, step: Float): Float? =
            v?.takeIf { it.isFinite() }?.let { (it.coerceIn(min, max) / step).roundToInt() * step }
        return StudioPreeditStyleConfig(
            heightDp = normStep(heightDp, MIN_HEIGHT_DP, MAX_HEIGHT_DP, 1f),
            horizontalPaddingDp = normStep(horizontalPaddingDp, MIN_H_PADDING_DP, MAX_H_PADDING_DP, 1f),
            cornerRadiusDp = normStep(cornerRadiusDp, MIN_CORNER_DP, MAX_CORNER_DP, 1f),
            align = align?.takeIf { it == ALIGN_LEFT || it == ALIGN_CENTER || it == ALIGN_RIGHT }?.takeUnless { it == ALIGN_LEFT },
            textScale = normStep(textScale, MIN_TEXT_SCALE, MAX_TEXT_SCALE, 0.05f)?.takeUnless { it == 1f },
            textWeight = textWeight?.coerceIn(MIN_WEIGHT, MAX_WEIGHT)?.let { ((it + 50) / 100) * 100 },
            fontFile = cleanName(fontFile),
            lightTextArgb = lightTextArgb,
            darkTextArgb = darkTextArgb,
            lightBgArgb = lightBgArgb,
            darkBgArgb = darkBgArgb,
            bgAlpha = normStep(bgAlpha, 0f, 1f, 0.05f),
            bgImageLightFile = cleanName(bgImageLightFile),
            bgImageDarkFile = cleanName(bgImageDarkFile),
            bgImageAlpha = normStep(bgImageAlpha, 0.1f, 1f, 0.05f),
            lightBorderArgb = lightBorderArgb,
            darkBorderArgb = darkBorderArgb,
            borderWidthDp = normStep(borderWidthDp, 0f, MAX_BORDER_DP, 0.5f)?.takeUnless { it <= 0f },
        )
    }

    companion object {
        val EMPTY = StudioPreeditStyleConfig()
        const val ALIGN_LEFT = "left"
        const val ALIGN_CENTER = "center"
        const val ALIGN_RIGHT = "right"
        const val MIN_HEIGHT_DP = 20f
        const val MAX_HEIGHT_DP = 64f
        const val MIN_H_PADDING_DP = 4f
        const val MAX_H_PADDING_DP = 28f
        const val MIN_CORNER_DP = 0f
        const val MAX_CORNER_DP = 24f
        const val MIN_TEXT_SCALE = 0.70f
        const val MAX_TEXT_SCALE = 1.60f
        const val MIN_WEIGHT = 100
        const val MAX_WEIGHT = 900
        const val MAX_BORDER_DP = 3f
    }
}

/**
 * 键盘装饰贴纸项：支持单张独立控制键盘前/后层级，以及上边沿超出候选栏/键盘顶边（最多 48dp）显示。
 */
data class StudioStickerItem(
    val id: String,
    val imageFile: String,
    /** 贴纸中心 X 相对键盘卡片宽度的比例（0.5 为居中）。 */
    val xFraction: Float = 0.84f,
    /** 贴纸中心 Y 相对键盘卡片高度的比例（0 为候选栏/键盘顶边，负值向上超出）。 */
    val yFraction: Float = 0.02f,
    /** 贴纸宽度相对键盘卡片宽度的比例（0.06..0.90）。 */
    val widthFraction: Float = 0.24f,
    /** 顺时针旋转角度（-180..180）。 */
    val rotationDeg: Float = 0f,
    /** 不透明度（0.1..1.0）。 */
    val alpha: Float = 1f,
    /** true=键盘后（背景之上、按键之下，不遮字）；false=键盘前（按键上方，触控完全穿透）。 */
    val behindKeys: Boolean = false,
    /** true=允许上边沿超出键盘/候选栏顶部（最多 48dp，不顶高宿主应用且触控穿透）。 */
    val allowTopOverhang: Boolean = true,
    /** 水平镜像翻转。 */
    val flipX: Boolean = false,
    /** 快捷显隐开关。 */
    val enabled: Boolean = true,
) {
    fun normalized(): StudioStickerItem = copy(
        xFraction = xFraction.coerceIn(MIN_X, MAX_X),
        yFraction = yFraction.coerceIn(MIN_Y, MAX_Y),
        widthFraction = widthFraction.coerceIn(MIN_WIDTH_FRACTION, MAX_WIDTH_FRACTION),
        rotationDeg = rotationDeg.coerceIn(-180f, 180f),
        alpha = alpha.coerceIn(MIN_ALPHA, 1f),
    )

    companion object {
        const val MAX_COUNT = 8
        const val MAX_TOP_OVERHANG_DP = 48
        const val MIN_X = -0.25f
        const val MAX_X = 1.25f
        const val MIN_Y = -0.45f
        const val MAX_Y = 1.15f
        const val MIN_WIDTH_FRACTION = 0.06f
        const val MAX_WIDTH_FRACTION = 0.90f
        const val MIN_ALPHA = 0.1f
    }
}

/**
 * 独立隔离的单键样式与几何自定义配置。
 *
 * - 默认 [EMPTY]（`enabled = false` 且无任何覆盖），主线键盘渲染走 O(1) 空判断快路径，零开销、零行为变更。
 * - 不做单键跨行顶高，仅支持「整行高度比例」+「单键宽窄」+「单键视觉内缩」+「全局/单键圆角」+「单键皮肤与透明度」。
 */
data class KeyCustomStyleConfig(
    val enabled: Boolean = false,
    /** 全局连续圆角半径（dp，0f..24f）；为 null 时保持原 KeyShape / 主题配置。 */
    val globalCornerRadiusDp: Float? = null,
    /** 整行高度倍率（键名：num / row0 / row1 / row2 / bottom，范围 0.7f..1.4f）。 */
    val rowHeightWeights: Map<String, Float> = emptyMap(),
    /** 按稳定 keyId 保存的几何覆盖（宽度、视觉内缩、单键圆角）。 */
    val geometry: Map<String, KeyGeometryOverride> = emptyMap(),
    /** 浅色模式下的单键皮肤覆盖。 */
    val lightSkins: Map<String, KeySkinOverride> = emptyMap(),
    /** 深色模式下的单键皮肤覆盖。 */
    val darkSkins: Map<String, KeySkinOverride> = emptyMap(),
    /** 浅色模式下的全局全自由调色板覆盖。 */
    val lightPalette: StudioPaletteOverride = StudioPaletteOverride(),
    /** 深色模式下的全局全自由调色板覆盖。 */
    val darkPalette: StudioPaletteOverride = StudioPaletteOverride(),
    /** 全局文字大小、粗细与自定义字体覆盖。 */
    val typography: StudioTypographyConfig = StudioTypographyConfig.EMPTY,
    /** 键盘背景图与按键贴图皮肤配置。 */
    val skinImages: StudioSkinImagesConfig = StudioSkinImagesConfig.EMPTY,
    /** 键盘装饰贴纸列表（按列表顺序从底到顶绘制）。 */
    val stickers: List<StudioStickerItem> = emptyList(),
    /** 一键无按键边框（全键透明键帽）：所有按键底色与框线设为全透明，仍允许单键单独设色/贴图覆盖。 */
    val transparentKeys: Boolean = false,
    /** 贴边一体编码显示区独立外观配置。 */
    val dockedPreedit: StudioPreeditStyleConfig = StudioPreeditStyleConfig.EMPTY,
    /** 悬浮编码显示区独立外观配置。 */
    val floatingPreedit: StudioPreeditStyleConfig = StudioPreeditStyleConfig.EMPTY,
    /** 隐藏的底排可选功能键 ID（如 "symbol" / "number" / "language" / "comma" / "period"）。 */
    val hiddenKeys: Set<String> = emptySet(),
    /** 自定义中文空格键显示文字（非空时替代默认方案名）。 */
    val customSpaceLabel: String? = null,
    /** 自定义英文空格键显示文字（非空时替代默认「英文」，与中文独立控制）。 */
    val customEnglishSpaceLabel: String? = null,
    /** 自定义空格键文字颜色（ARGB，可覆盖默认文字色）。 */
    val spaceLabelColorArgb: Int? = null,
    /** 自定义空格键文字透明度（0.0..1.0，0 表示隐藏）。 */
    val spaceLabelAlpha: Float? = null,
    /** 是否显示空格键上的空格小符号图标（默认 true）。 */
    val showSpaceIcon: Boolean = true,
    /** 自定义删除键上方文字（非空时替代默认「清空」提示字）。 */
    val customDeleteLabel: String? = null,
    /** 删除键上方文字不透明度（0.0..1.0，0 表示隐藏；不影响删除图标）。 */
    val deleteLabelAlpha: Float? = null,
    /** 是否显示删除键上的退格图标（默认 true）。 */
    val showDeleteIcon: Boolean = true,
    /** 按键上方角标水平对齐："start" / "center" / "end"（null 默认靠右 end）。 */
    val upCornerAlign: String? = null,
    /** 按键下方角标水平对齐："start" / "center" / "end"（null 默认靠左 start）。 */
    val downCornerAlign: String? = null,
    /** 标准 26 键第二排左侧（A 键左）留白填充模式：null=保留留白，"neighbor"=延伸邻键填满，"stretch"=整排均分填满。 */
    val row2LeftGapMode: String? = null,
    /** 标准 26 键第二排右侧（L 键右）留白填充模式：null=保留留白，"neighbor"=延伸邻键填满，"stretch"=整排均分填满。 */
    val row2RightGapMode: String? = null,
    /** 运行时布局几何作用域（不落盘）：null=26 键默认，"custom"/"k14"/"t9"/"number"/"stroke" 各自隔离。 */
    val geometryScope: String? = null,
) {
    val hasAnyOverride: Boolean
        get() = globalCornerRadiusDp != null ||
            rowHeightWeights.isNotEmpty() ||
            geometry.isNotEmpty() ||
            lightSkins.isNotEmpty() ||
            darkSkins.isNotEmpty() ||
            !lightPalette.isEmpty ||
            !darkPalette.isEmpty ||
            !typography.isEmpty ||
            !skinImages.isEmpty ||
            stickers.isNotEmpty() ||
            transparentKeys ||
            !dockedPreedit.isEmpty ||
            !floatingPreedit.isEmpty ||
            hiddenKeys.isNotEmpty() ||
            !customSpaceLabel.isNullOrEmpty() ||
            !customEnglishSpaceLabel.isNullOrEmpty() ||
            spaceLabelColorArgb != null ||
            spaceLabelAlpha != null ||
            !showSpaceIcon ||
            !customDeleteLabel.isNullOrEmpty() ||
            deleteLabelAlpha != null ||
            !showDeleteIcon ||
            upCornerAlign != null ||
            downCornerAlign != null ||
            row2LeftGapMode != null ||
            row2RightGapMode != null

    /** 只有总开关开启且确实存在至少一项覆盖时才介入生产渲染。 */
    val isActive: Boolean get() = enabled && hasAnyOverride

    fun isKeyHidden(keyId: String): Boolean = isActive && keyId in hiddenKeys

    fun withKeyHidden(keyId: String, hidden: Boolean): KeyCustomStyleConfig {
        val next = if (hidden) hiddenKeys + keyId else hiddenKeys - keyId
        return copy(enabled = true, hiddenKeys = next)
    }

    fun withSpaceStyle(
        label: String? = customSpaceLabel,
        englishLabel: String? = customEnglishSpaceLabel,
        colorArgb: Int? = spaceLabelColorArgb,
        alpha: Float? = spaceLabelAlpha,
        showIcon: Boolean = showSpaceIcon,
    ): KeyCustomStyleConfig = copy(
        enabled = true,
        customSpaceLabel = label?.take(24)?.takeIf { it.isNotEmpty() },
        customEnglishSpaceLabel = englishLabel?.take(24)?.takeIf { it.isNotEmpty() },
        spaceLabelColorArgb = colorArgb,
        spaceLabelAlpha = alpha?.coerceIn(0f, 1f)?.takeIf { it < 0.999f },
        showSpaceIcon = showIcon,
    )

    fun withDeleteStyle(
        label: String? = customDeleteLabel,
        alpha: Float? = deleteLabelAlpha,
        showIcon: Boolean = showDeleteIcon,
    ): KeyCustomStyleConfig = copy(
        enabled = true,
        customDeleteLabel = label?.take(12)?.takeIf { it.isNotEmpty() },
        deleteLabelAlpha = alpha?.coerceIn(0f, 1f)?.takeIf { it < 0.999f },
        showDeleteIcon = showIcon,
    )

    fun withCornerAlign(
        up: String? = upCornerAlign,
        down: String? = downCornerAlign,
    ): KeyCustomStyleConfig {
        val normUp = up?.takeIf { it in setOf("start", "center", "end") && it != "end" }
        val normDown = down?.takeIf { it in setOf("start", "center", "end") && it != "start" }
        return copy(enabled = true, upCornerAlign = normUp, downCornerAlign = normDown)
    }

    fun effectiveRow2LeftGapMode(): String =
        if (isActive && (row2LeftGapMode == ROW2_GAP_EXTEND_NEIGHBOR || row2LeftGapMode == ROW2_GAP_STRETCH_ROW)) {
            row2LeftGapMode
        } else ROW2_GAP_KEEP

    fun effectiveRow2RightGapMode(): String =
        if (isActive && (row2RightGapMode == ROW2_GAP_EXTEND_NEIGHBOR || row2RightGapMode == ROW2_GAP_STRETCH_ROW)) {
            row2RightGapMode
        } else ROW2_GAP_KEEP

    fun withRow2GapMode(
        left: String? = row2LeftGapMode,
        right: String? = row2RightGapMode,
    ): KeyCustomStyleConfig {
        fun norm(v: String?): String? =
            v?.takeIf { it == ROW2_GAP_EXTEND_NEIGHBOR || it == ROW2_GAP_STRETCH_ROW }
        return copy(enabled = true, row2LeftGapMode = norm(left), row2RightGapMode = norm(right))
    }

    /** 贴边一体编码区当前生效的自定义配置。 */
    fun activeDockedPreedit(): StudioPreeditStyleConfig = if (isActive) dockedPreedit else StudioPreeditStyleConfig.EMPTY

    /** 悬浮编码区当前生效的自定义配置。 */
    fun activeFloatingPreedit(): StudioPreeditStyleConfig = if (isActive) floatingPreedit else StudioPreeditStyleConfig.EMPTY

    fun withDockedPreedit(update: (StudioPreeditStyleConfig) -> StudioPreeditStyleConfig): KeyCustomStyleConfig =
        copy(enabled = true, dockedPreedit = update(dockedPreedit).normalized())

    fun resetDockedPreedit(): KeyCustomStyleConfig = copy(dockedPreedit = StudioPreeditStyleConfig.EMPTY)

    fun withFloatingPreedit(update: (StudioPreeditStyleConfig) -> StudioPreeditStyleConfig): KeyCustomStyleConfig =
        copy(enabled = true, floatingPreedit = update(floatingPreedit).normalized())

    fun resetFloatingPreedit(): KeyCustomStyleConfig = copy(floatingPreedit = StudioPreeditStyleConfig.EMPTY)

    /** 全键透明键帽（无按键边框）是否生效。 */
    val isTransparentKeysActive: Boolean get() = isActive && transparentKeys

    fun withTransparentKeys(transparent: Boolean): KeyCustomStyleConfig =
        copy(enabled = if (transparent) true else enabled, transparentKeys = transparent)

    fun activeSkinImages(): StudioSkinImagesConfig = if (isActive) skinImages else StudioSkinImagesConfig.EMPTY

    /** 当前生效的可见装饰贴纸列表。 */
    fun activeStickers(): List<StudioStickerItem> =
        if (isActive) stickers.filter { it.enabled && it.imageFile.isNotBlank() } else emptyList()

    /** 存在允许上边沿超出的启用贴纸时，为键盘顶部预留透明超界区高度（dp，不计入宿主避让与触摸区）。 */
    fun requiredStickerTopOverhangDp(): Int =
        if (activeStickers().any { it.allowTopOverhang }) StudioStickerItem.MAX_TOP_OVERHANG_DP else 0

    fun withStickers(update: (List<StudioStickerItem>) -> List<StudioStickerItem>): KeyCustomStyleConfig =
        copy(
            enabled = true,
            stickers = update(stickers)
                .filter { it.imageFile.isNotBlank() }
                .take(StudioStickerItem.MAX_COUNT)
                .map { it.normalized() },
        )

    fun resolveKeyImageFile(keyId: String?, isDark: Boolean): String? {
        if (!isActive || keyId == null) return null
        val single = skinFor(keyId, isDark)?.imageFile?.takeIf { it.isNotBlank() }
        if (single != null) return single
        return skinImages.groupKeyImageFor(keyId)
    }

    fun resolveKeyImageAlpha(keyId: String?, isDark: Boolean): Float {
        if (!isActive) return 1f
        val singleAlpha = skinFor(keyId, isDark)?.imageAlpha
        return (singleAlpha ?: skinImages.keyImageAlpha).coerceIn(0.1f, 1f)
    }

    fun withSkinImages(update: (StudioSkinImagesConfig) -> StudioSkinImagesConfig): KeyCustomStyleConfig {
        val raw = update(skinImages)
        fun cleanName(s: String?) = s?.trim()?.takeIf { it.isNotEmpty() }
        val normalized = StudioSkinImagesConfig(
            keyboardBgLightFile = cleanName(raw.keyboardBgLightFile),
            keyboardBgDarkFile = cleanName(raw.keyboardBgDarkFile),
            keyboardBgVeilLight = raw.keyboardBgVeilLight.coerceIn(0f, StudioSkinImagesConfig.MAX_VEIL),
            keyboardBgVeilDark = raw.keyboardBgVeilDark.coerceIn(0f, StudioSkinImagesConfig.MAX_VEIL),
            letterKeyImageFile = cleanName(raw.letterKeyImageFile),
            functionKeyImageFile = cleanName(raw.functionKeyImageFile),
            spaceKeyImageFile = cleanName(raw.spaceKeyImageFile),
            enterKeyImageFile = cleanName(raw.enterKeyImageFile),
            keyImageAlpha = raw.keyImageAlpha.coerceIn(0.1f, 1f),
        )
        return copy(enabled = true, skinImages = normalized)
    }

    fun paletteFor(isDark: Boolean): StudioPaletteOverride =
        if (!isActive) StudioPaletteOverride() else if (isDark) darkPalette else lightPalette

    fun rawPaletteFor(isDark: Boolean): StudioPaletteOverride = if (isDark) darkPalette else lightPalette

    fun activeTypography(): StudioTypographyConfig = if (isActive) typography else StudioTypographyConfig.EMPTY

    fun withPalette(isDark: Boolean, update: (StudioPaletteOverride) -> StudioPaletteOverride): KeyCustomStyleConfig {
        val next = update(rawPaletteFor(isDark))
        return if (isDark) copy(enabled = true, darkPalette = next) else copy(enabled = true, lightPalette = next)
    }

    fun resetPalette(isDark: Boolean): KeyCustomStyleConfig =
        if (isDark) copy(darkPalette = StudioPaletteOverride()) else copy(lightPalette = StudioPaletteOverride())

    fun withTypography(update: (StudioTypographyConfig) -> StudioTypographyConfig): KeyCustomStyleConfig {
        val raw = update(typography)
        fun normScale(v: Float?, max: Float): Float? =
            v?.takeIf { it.isFinite() }?.let { (it.coerceIn(StudioTypographyConfig.MIN_TEXT_SCALE, max) * 20f).roundToInt() / 20f }
                ?.takeUnless { it == 1f }
        fun normWeight(v: Int?): Int? =
            v?.coerceIn(StudioTypographyConfig.MIN_WEIGHT, StudioTypographyConfig.MAX_WEIGHT)
                ?.let { ((it + 50) / 100) * 100 }
        val clean = StudioTypographyConfig(
            keyTextScale = normScale(raw.keyTextScale, StudioTypographyConfig.MAX_TEXT_SCALE),
            keyTextWeight = normWeight(raw.keyTextWeight),
            keySubTextScale = normScale(raw.keySubTextScale, StudioTypographyConfig.MAX_SUB_TEXT_SCALE),
            keySubTextWeight = normWeight(raw.keySubTextWeight),
            candidateTextScale = normScale(raw.candidateTextScale, StudioTypographyConfig.MAX_TEXT_SCALE),
            candidateTextWeight = normWeight(raw.candidateTextWeight),
            preeditTextScale = normScale(raw.preeditTextScale, StudioTypographyConfig.MAX_SUB_TEXT_SCALE),
            preeditTextWeight = normWeight(raw.preeditTextWeight),
            commentTextScale = normScale(raw.commentTextScale, StudioTypographyConfig.MAX_SUB_TEXT_SCALE),
            globalFontFile = raw.globalFontFile?.trim()?.takeIf { it.isNotEmpty() },
            keyFontFile = raw.keyFontFile?.trim()?.takeIf { it.isNotEmpty() },
            keyLabelFontFile = raw.keyLabelFontFile?.trim()?.takeIf { it.isNotEmpty() },
            candidateFontFile = raw.candidateFontFile?.trim()?.takeIf { it.isNotEmpty() },
            commentFontFile = raw.commentFontFile?.trim()?.takeIf { it.isNotEmpty() },
        )
        return copy(enabled = true, typography = clean)
    }

    fun resetTypography(): KeyCustomStyleConfig = copy(typography = StudioTypographyConfig.EMPTY)

    fun skinsFor(isDark: Boolean): Map<String, KeySkinOverride> = if (isDark) darkSkins else lightSkins

    private fun isMergedKeyId(keyId: String?): Boolean =
        keyId != null && keyId.length in 2..3 && keyId.all { it in 'a'..'z' || it == ';' }

    private fun mergedFallbackId(keyId: String?, contains: (String) -> Boolean): String? {
        if (keyId == null) return null
        if (contains(keyId)) return keyId
        if (isMergedKeyId(keyId)) {
            for (ch in keyId) {
                val single = ch.toString()
                if (contains(single)) return single
            }
        }
        return null
    }

    fun directSkinFor(keyId: String?, isDark: Boolean): KeySkinOverride? {
        if (!isActive || keyId == null) return null
        return skinsFor(isDark)[keyId]
    }

    fun skinFor(keyId: String?, isDark: Boolean): KeySkinOverride? {
        if (!isActive || keyId == null) return null
        val map = skinsFor(isDark)
        val resolved = mergedFallbackId(keyId) { it in map } ?: return null
        return map[resolved]
    }

    /**
     * 合并键（两字母，如 qw/er/as）左右字母各自的文字色覆盖：
     * - 若合并键自身（如 "er"）显式设置了文字色，则整键统一用该色，此处返回 null；
     * - 否则分别读取左字母与右字母的单键文字色，避免修改左字母时短路右字母或误染另一侧。
     */
    fun resolveMergedLetterColors(keyId: String?, isDark: Boolean): Pair<Color?, Color?>? {
        if (!isActive || keyId == null || keyId.length != 2 || !keyId.all { it in 'a'..'z' || it == ';' }) return null
        val map = skinsFor(isDark)
        if (map[keyId]?.textColorArgb != null) return null
        val left = map[keyId[0].toString()]?.textColorArgb?.let(::Color)
        val right = map[keyId[1].toString()]?.textColorArgb?.let(::Color)
        return if (left != null || right != null) left to right else null
    }

    fun withGeometryScope(scope: String?): KeyCustomStyleConfig =
        if (geometryScope == scope) this else copy(geometryScope = scope)

    fun scopedGeometryKey(keyId: String, scope: String? = geometryScope): String {
        val cleanScope = scope?.trim()?.takeIf { it.isNotEmpty() } ?: return keyId
        return if (keyId.contains(':')) keyId else "$cleanScope:$keyId"
    }

    /** 忽略 enabled 总开关直接读取当前作用域下存储的原始几何覆盖，供编辑面板滑块回显。 */
    fun rawGeometryFor(keyId: String?, scope: String? = geometryScope): KeyGeometryOverride? {
        if (keyId == null) return null
        val scoped = scopedGeometryKey(keyId, scope)
        geometry[scoped]?.let { return it }
        if (scope != null) return null
        val resolved = mergedFallbackId(keyId) { it in geometry } ?: return null
        return geometry[resolved]
    }

    fun geometryFor(keyId: String?, scope: String? = geometryScope): KeyGeometryOverride? {
        if (!isActive || keyId == null) return null
        return rawGeometryFor(keyId, scope)
    }

    fun resolveCornerRadius(keyId: String?, baseDp: Dp): Dp {
        if (!isActive) return baseDp
        val custom = geometryFor(keyId)?.cornerRadiusDp ?: globalCornerRadiusDp ?: return baseDp
        return custom.coerceIn(MIN_CORNER_DP, MAX_CORNER_DP).dp
    }

    fun resolveVisualPadding(keyId: String?, base: PaddingValues): PaddingValues {
        if (!isActive || keyId == null) return base
        val delta = geometryFor(keyId)?.visualInsetDp ?: return base
        val start = (base.calculateStartPadding(LayoutDirection.Ltr).value + delta).coerceIn(0f, 12f).dp
        val end = (base.calculateEndPadding(LayoutDirection.Ltr).value + delta).coerceIn(0f, 12f).dp
        val top = (base.calculateTopPadding().value + delta).coerceIn(0f, 12f).dp
        val bottom = (base.calculateBottomPadding().value + delta).coerceIn(0f, 12f).dp
        return PaddingValues(start = start, top = top, end = end, bottom = bottom)
    }

    fun widthScaleFor(keyId: String?, scope: String? = geometryScope): Float {
        if (!isActive || keyId == null) return 1f
        val scoped = scopedGeometryKey(keyId, scope)
        return (geometry[scoped]?.widthScale ?: 1f).coerceIn(MIN_WIDTH_SCALE, MAX_WIDTH_SCALE)
    }

    fun isAlignedToPanelColumn(keyId: String?, scope: String? = geometryScope): Boolean {
        if (!isActive || keyId == null) return false
        val scoped = scopedGeometryKey(keyId, scope)
        return geometry[scoped]?.alignToPanelColumn == true
    }

    /** 是否对任意字母键（单字母、分号或合并字母键，排除 shift/space/delete/enter/tab 等功能键）启用了非 1.0 的自定义宽度缩放。 */
    val hasCustomLetterWidth: Boolean
        get() = isActive && geometry.any { (id, g) ->
            g.widthScale != null && kotlin.math.abs(g.widthScale - 1f) > 0.01f &&
                id != "tab" &&
                id.length in 1..3 &&
                id.all { it in 'a'..'z' || it == ';' }
        }

    fun rowHeightWeight(rowId: String, baseWeight: Float = 1f): Float {
        if (!isActive) return baseWeight
        val mult = (rowHeightWeights[rowId] ?: 1f).coerceIn(MIN_ROW_HEIGHT_SCALE, MAX_ROW_HEIGHT_SCALE)
        return (baseWeight * mult).coerceAtLeast(0.4f)
    }

    fun groupSkinFor(isDark: Boolean, isFunctionKey: Boolean): KeySkinOverride? {
        if (!isActive) return null
        val map = skinsFor(isDark)
        val groupId = if (isFunctionKey) GROUP_FUNCTION_SKIN_ID else GROUP_LETTER_SKIN_ID
        map[groupId]?.takeIf { it.hasColorOverride }?.let { return it }
        // 兼容旧版仅通过「套用到全部字母键/功能键」逐键写入的配置：若整组共享同一配色/透明度，自动回退给自定义符号、数字、手写符号等键。
        val members = if (isFunctionKey) ALL_FUNCTION_IDS else ALL_LETTER_IDS
        val first = map[members.first()]?.takeIf { it.hasColorOverride } ?: return null
        val uniform = members.all { id ->
            val s = map[id]
            s != null &&
                s.bgColorArgb == first.bgColorArgb &&
                s.bgAlpha == first.bgAlpha &&
                s.textColorArgb == first.textColorArgb
        }
        return if (uniform) first.copy(imageFile = null, imageAlpha = null) else null
    }

    private fun applyColorOverride(skin: KeySkinOverride, baseBg: Color, baseText: Color): Pair<Color, Color> {
        val hasCustomBg = skin.bgColorArgb != null || skin.bgAlpha != null
        val rawBg = when {
            skin.bgColorArgb != null -> Color(skin.bgColorArgb)
            isTransparentKeysActive && !hasCustomBg -> Color.Transparent
            else -> baseBg
        }
        val alpha = skin.bgAlpha?.coerceIn(0f, 1f) ?: rawBg.alpha
        val finalBg = rawBg.copy(alpha = alpha)
        val finalText = when {
            skin.textColorArgb != null -> Color(skin.textColorArgb)
            skin.bgColorArgb != null && alpha >= 0.35f ->
                if (rawBg.luminance() > 0.52f) Color(0xFF1F1F1F) else Color(0xFFF5F5F5)
            else -> baseText
        }
        return finalBg to finalText
    }

    /**
     * 计算单键实际背景色与文字色；若只改了背景色未改文字色，按亮度自动给高对比文字色。
     * 返回 null 表示该键没有皮肤覆盖，直接沿用原主题/毛玻璃链路。
     */
    fun resolveSkinColors(
        keyId: String?,
        isDark: Boolean,
        baseBg: Color,
        baseText: Color,
        isFunctionKey: Boolean = false,
    ): Pair<Color, Color>? {
        val isMergedKey = isActive && isMergedKeyId(keyId)
        val skin = if (isMergedKey && keyId != null) {
            val map = skinsFor(isDark)
            val direct = map[keyId]
            // 合并键未单独设背景/透明度时，回退左右字母的背景与透明度；若只设了文字色也不丢弃继承的背景。
            val bgSrc = if (direct != null && (direct.bgColorArgb != null || direct.bgAlpha != null)) {
                direct
            } else {
                keyId.firstNotNullOfOrNull { ch ->
                    map[ch.toString()]?.takeIf { it.bgColorArgb != null || it.bgAlpha != null }
                }
            }
            val merged = KeySkinOverride(
                bgColorArgb = direct?.bgColorArgb ?: bgSrc?.bgColorArgb,
                textColorArgb = direct?.textColorArgb,
                bgAlpha = direct?.bgAlpha ?: bgSrc?.bgAlpha,
                imageFile = direct?.imageFile ?: bgSrc?.imageFile,
                imageAlpha = direct?.imageAlpha ?: bgSrc?.imageAlpha,
            )
            merged.takeIf { it.hasColorOverride }
        } else {
            skinFor(keyId, isDark)
        }
        if (skin != null && skin.hasColorOverride) {
            return applyColorOverride(skin, baseBg, baseText)
        }
        if (isTransparentKeysActive) {
            return Color.Transparent to baseText
        }
        if (!isActive) return null
        val fnKey = isFunctionKey || (keyId != null && (keyId in ALL_FUNCTION_IDS || keyId in EXTRA_FUNCTION_IDS))
        val uncataloguedKey = keyId == null || (keyId !in ALL_LETTER_IDS && keyId !in ALL_FUNCTION_IDS)
        if (uncataloguedKey) {
            groupSkinFor(isDark, fnKey)?.let { groupSkin ->
                return applyColorOverride(groupSkin, baseBg, baseText)
            }
        }
        // 全局调色板显式设定了半透明/全透明背景时，优先尊重该透明度，避免被毛玻璃默认按键不透明度强行盖回。
        val p = paletteFor(isDark)
        val paletteBgArgb = when {
            keyId == "enter" -> p.enterKeyBgArgb ?: p.functionKeyBgArgb
            fnKey -> p.functionKeyBgArgb
            else -> p.keyBgArgb
        } ?: return null
        val paletteBg = Color(paletteBgArgb)
        return if (paletteBg.alpha < 0.99f) paletteBg to baseText else null
    }

    /** 侧栏符号条（数字/九键/笔画左侧栏）实际背景色与文字色：支持独立单键皮肤、全键透明、批量按键底色及自动高对比反色。 */
    fun resolveSideRailSkin(sideKeyId: String?, isDark: Boolean, baseBg: Color, baseText: Color): Pair<Color, Color>? {
        if (!isActive) return null
        if (sideKeyId != null) {
            resolveSkinColors(sideKeyId, isDark, baseBg, baseText, isFunctionKey = false)?.let { return it }
        }
        if (isTransparentKeysActive) return Color.Transparent to baseText
        return resolveSkinColors(null, isDark, baseBg, baseText, isFunctionKey = false)
    }

    /** 侧栏符号条（数字/九键/笔画左侧栏）实际底色：保留兼容旧调用方。 */
    fun resolveSideRailBackground(isDark: Boolean, baseBg: Color, baseText: Color): Color? =
        resolveSideRailSkin(null, isDark, baseBg, baseText)?.first

    fun withGlobalCorner(dp: Float?): KeyCustomStyleConfig {
        val clean = dp?.coerceIn(MIN_CORNER_DP, MAX_CORNER_DP)?.roundToInt()?.toFloat()
        return copy(enabled = true, globalCornerRadiusDp = clean)
    }

    fun withRowHeight(rowId: String, scale: Float?): KeyCustomStyleConfig {
        val clean = scale?.let { (it.coerceIn(MIN_ROW_HEIGHT_SCALE, MAX_ROW_HEIGHT_SCALE) * 20f).roundToInt() / 20f }
        val next = if (clean == null || clean == 1f) rowHeightWeights - rowId else rowHeightWeights + (rowId to clean)
        return copy(enabled = true, rowHeightWeights = next)
    }

    fun withGeometry(
        keyId: String,
        scope: String? = geometryScope,
        update: (KeyGeometryOverride) -> KeyGeometryOverride,
    ): KeyCustomStyleConfig {
        val targetKey = scopedGeometryKey(keyId, scope)
        val prev = geometry[targetKey] ?: KeyGeometryOverride()
        val raw = update(prev)
        val normalized = KeyGeometryOverride(
            widthScale = raw.widthScale?.let { (it.coerceIn(MIN_WIDTH_SCALE, MAX_WIDTH_SCALE) * 10f).roundToInt() / 10f }
                ?.takeUnless { it == 1f },
            visualInsetDp = raw.visualInsetDp?.let { (it.coerceIn(MIN_INSET_DP, MAX_INSET_DP) * 2f).roundToInt() / 2f }
                ?.takeUnless { it == 0f },
            cornerRadiusDp = raw.cornerRadiusDp?.coerceIn(MIN_CORNER_DP, MAX_CORNER_DP)?.roundToInt()?.toFloat(),
            alignToPanelColumn = raw.alignToPanelColumn,
        )
        val next = if (normalized.isEmpty) geometry - targetKey else geometry + (targetKey to normalized)
        return copy(enabled = true, geometry = next)
    }

    fun clearGeometry(keyId: String, scope: String? = geometryScope): KeyCustomStyleConfig {
        val targetKey = scopedGeometryKey(keyId, scope)
        return copy(geometry = geometry - targetKey)
    }

    fun withSkin(keyId: String, isDark: Boolean, update: (KeySkinOverride) -> KeySkinOverride): KeyCustomStyleConfig {
        val currentMap = skinsFor(isDark)
        val prev = currentMap[keyId] ?: KeySkinOverride()
        val raw = update(prev)
        val normalized = KeySkinOverride(
            bgColorArgb = raw.bgColorArgb,
            textColorArgb = raw.textColorArgb,
            bgAlpha = raw.bgAlpha?.let { (it.coerceIn(0f, 1f) * 20f).roundToInt() / 20f },
            imageFile = raw.imageFile?.trim()?.takeIf { it.isNotEmpty() },
            imageAlpha = raw.imageAlpha?.let { (it.coerceIn(0.1f, 1f) * 20f).roundToInt() / 20f },
        )
        val nextMap = if (normalized.isEmpty) currentMap - keyId else currentMap + (keyId to normalized)
        return if (isDark) copy(enabled = true, darkSkins = nextMap) else copy(enabled = true, lightSkins = nextMap)
    }

    fun applySkinToKeys(keyIds: Collection<String>, isDark: Boolean, skin: KeySkinOverride?): KeyCustomStyleConfig {
        val nextMap = skinsFor(isDark).toMutableMap()
        val clear = skin == null || skin.isEmpty
        for (id in keyIds) {
            if (clear) nextMap.remove(id) else nextMap[id] = skin!!
        }
        val colorOnlyGroup = skin?.copy(imageFile = null, imageAlpha = null)?.takeIf { it.hasColorOverride }
        if (keyIds.containsAll(ALL_LETTER_IDS)) {
            if (clear || colorOnlyGroup == null) nextMap.remove(GROUP_LETTER_SKIN_ID)
            else nextMap[GROUP_LETTER_SKIN_ID] = colorOnlyGroup
            // 同步覆盖或清除已存在的合并键条目，避免「套用到全部字母键」跳过已编辑过的合并键。
            val existingMerged = nextMap.keys.filter { isMergedKeyId(it) }
            for (mergedId in existingMerged) {
                if (clear) nextMap.remove(mergedId) else nextMap[mergedId] = skin!!
            }
        }
        if (keyIds.containsAll(ALL_FUNCTION_IDS)) {
            if (clear || colorOnlyGroup == null) nextMap.remove(GROUP_FUNCTION_SKIN_ID)
            else nextMap[GROUP_FUNCTION_SKIN_ID] = colorOnlyGroup
        }
        return if (isDark) copy(enabled = true, darkSkins = nextMap) else copy(enabled = true, lightSkins = nextMap)
    }

    fun resetKey(keyId: String): KeyCustomStyleConfig = copy(
        geometry = geometry - scopedGeometryKey(keyId),
        lightSkins = lightSkins - keyId,
        darkSkins = darkSkins - keyId,
    )

    companion object {
        val EMPTY = KeyCustomStyleConfig()
        const val MIN_CORNER_DP = 0f
        const val MAX_CORNER_DP = 24f
        const val MIN_WIDTH_SCALE = 0.6f
        const val MAX_WIDTH_SCALE = 2.0f
        const val MIN_INSET_DP = -1.5f
        const val MAX_INSET_DP = 8.0f
        const val MIN_ROW_HEIGHT_SCALE = 0.7f
        const val MAX_ROW_HEIGHT_SCALE = 1.65f

        const val ROW_NUM = "num"
        const val ROW_0 = "row0"
        const val ROW_1 = "row1"
        const val ROW_2 = "row2"
        const val CORNER_ALIGN_START = "start"
        const val CORNER_ALIGN_CENTER = "center"
        const val CORNER_ALIGN_END = "end"
        const val ROW2_GAP_KEEP = "keep"
        const val ROW2_GAP_EXTEND_NEIGHBOR = "neighbor"
        const val ROW2_GAP_STRETCH_ROW = "stretch"
        const val ROW_BOTTOM = "bottom"

        val ALL_LETTER_IDS: List<String> = ('a'..'z').map { it.toString() }
        val ALL_NUMBER_ROW_IDS: List<String> = (1..9).map { "numrow_$it" } + "numrow_0"
        val ALL_FUNCTION_IDS: List<String> = listOf("shift", "delete", "symbol", "number", "comma", "space", "period", "language", "enter", "reset")
        val EXTRA_FUNCTION_IDS: Set<String> = setOf("back", "expand", "lock", "more")
        const val GROUP_LETTER_SKIN_ID = "_group_letter"
        const val GROUP_FUNCTION_SKIN_ID = "_group_function"
        const val SCOPE_CUSTOM = "custom"
        const val SCOPE_FOURTEEN = "k14"
        const val SCOPE_T9 = "t9"
        const val SCOPE_NUMBER = "number"
        const val SCOPE_STROKE = "stroke"
        val ALL_STROKE_IDS: List<String> = listOf("stroke_h", "stroke_s", "stroke_p", "stroke_n", "stroke_z", "stroke_star", "stroke_split", "comma", "period")

        /** 数字行单键稳定样式 ID（数字 0-9 用 `numrow_<digit>`，自定义符号槽位用 `numrow_slot_<index>`）。 */
        fun numberRowKeyId(index: Int, label: String): String {
            val trimmed = label.trim()
            return if (trimmed.length == 1 && trimmed[0] in '0'..'9') "numrow_$trimmed"
            else "numrow_slot_$index"
        }

        /** 精选单键皮肤调色板（兼容浅深两套）。 */
        val SKIN_SWATCHES: List<Pair<String, Int>> = listOf(
            "纯白" to Color(0xFFFFFFFF).toArgb(),
            "浅灰" to Color(0xFFE5E7EB).toArgb(),
            "深灰" to Color(0xFF374151).toArgb(),
            "炭黑" to Color(0xFF18181B).toArgb(),
            "晴空蓝" to Color(0xFF3B82F6).toArgb(),
            "薄荷绿" to Color(0xFF10B981).toArgb(),
            "樱花粉" to Color(0xFFF472B6).toArgb(),
            "薰衣草" to Color(0xFFA78BFA).toArgb(),
            "暖琥珀" to Color(0xFFF59E0B).toArgb(),
            "珊瑚橙" to Color(0xFFFB7185).toArgb(),
        )
    }
}

val LocalKeyCustomStyleConfig = staticCompositionLocalOf { KeyCustomStyleConfig.EMPTY }
val LocalKeyCustomStyleDark = staticCompositionLocalOf { false }

/**
 * 独立存储管理，写进单独的 SharedPreferences 键 `key_custom_styles_v1`，与主线所有旧偏好键完全隔离。
 */
object KeyCustomStyleStore {
    const val PREF_KEY = "key_custom_styles_v1"

    fun load(context: Context): KeyCustomStyleConfig =
        decode(SettingsPreferences.getPrefsPublic(context).getString(PREF_KEY, null))

    fun save(context: Context, config: KeyCustomStyleConfig) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        if (!config.hasAnyOverride && !config.enabled) {
            prefs.edit().remove(PREF_KEY).apply()
        } else {
            prefs.edit().putString(PREF_KEY, encode(config)).apply()
        }
    }

    fun resetAll(context: Context) {
        SettingsPreferences.getPrefsPublic(context).edit().remove(PREF_KEY).apply()
    }

    fun encode(config: KeyCustomStyleConfig): String {
        val root = JSONObject()
        root.put("enabled", config.enabled)
        if (config.transparentKeys) root.put("tKeys", true)
        if (config.hiddenKeys.isNotEmpty()) {
            val arr = org.json.JSONArray()
            config.hiddenKeys.sorted().forEach { arr.put(it) }
            root.put("hiddenKeys", arr)
        }
        config.customSpaceLabel?.takeIf { it.isNotEmpty() }?.let { root.put("spaceLabel", it) }
        config.customEnglishSpaceLabel?.takeIf { it.isNotEmpty() }?.let { root.put("englishSpaceLabel", it) }
        config.spaceLabelColorArgb?.let { root.put("spaceLabelFg", it) }
        config.spaceLabelAlpha?.let { root.put("spaceLabelAlpha", it.toDouble()) }
        if (!config.showSpaceIcon) root.put("showSpaceIcon", false)
        config.customDeleteLabel?.takeIf { it.isNotEmpty() }?.let { root.put("deleteLabel", it) }
        config.deleteLabelAlpha?.let { root.put("deleteLabelAlpha", it.toDouble()) }
        if (!config.showDeleteIcon) root.put("showDeleteIcon", false)
        config.upCornerAlign?.let { root.put("upCornerAlign", it) }
        config.downCornerAlign?.let { root.put("downCornerAlign", it) }
        config.row2LeftGapMode?.let { root.put("row2LeftGap", it) }
        config.row2RightGapMode?.let { root.put("row2RightGap", it) }
        config.globalCornerRadiusDp?.let { root.put("globalCorner", it.toDouble()) }
        if (config.rowHeightWeights.isNotEmpty()) {
            val rows = JSONObject()
            config.rowHeightWeights.forEach { (k, v) -> rows.put(k, v.toDouble()) }
            root.put("rowHeights", rows)
        }
        if (config.geometry.isNotEmpty()) {
            val geo = JSONObject()
            config.geometry.forEach { (k, g) ->
                if (!g.isEmpty) {
                    val obj = JSONObject()
                    g.widthScale?.let { obj.put("w", it.toDouble()) }
                    g.visualInsetDp?.let { obj.put("i", it.toDouble()) }
                    g.cornerRadiusDp?.let { obj.put("r", it.toDouble()) }
                    if (g.alignToPanelColumn) obj.put("alignPanel", true)
                    geo.put(k, obj)
                }
            }
            root.put("geometry", geo)
        }
        fun encodeSkins(map: Map<String, KeySkinOverride>): JSONObject {
            val out = JSONObject()
            map.forEach { (k, s) ->
                if (!s.isEmpty) {
                    val obj = JSONObject()
                    s.bgColorArgb?.let { obj.put("bg", it) }
                    s.textColorArgb?.let { obj.put("fg", it) }
                    s.bgAlpha?.let { obj.put("a", it.toDouble()) }
                    s.imageFile?.let { obj.put("img", it) }
                    s.imageAlpha?.let { obj.put("ia", it.toDouble()) }
                    out.put(k, obj)
                }
            }
            return out
        }
        if (config.lightSkins.isNotEmpty()) root.put("lightSkins", encodeSkins(config.lightSkins))
        if (config.darkSkins.isNotEmpty()) root.put("darkSkins", encodeSkins(config.darkSkins))
        fun encodePalette(p: StudioPaletteOverride): JSONObject {
            val out = JSONObject()
            p.keyboardBgArgb?.let { out.put("kbBg", it) }
            p.bottomBarBgArgb?.let { out.put("botBg", it) }
            p.candidateBarBgArgb?.let { out.put("candBg", it) }
            p.inputBoxBgArgb?.let { out.put("inBg", it) }
            p.inputBoxTextArgb?.let { out.put("inFg", it) }
            p.keyBgArgb?.let { out.put("keyBg", it) }
            p.keyTextArgb?.let { out.put("keyFg", it) }
            p.keySubTextArgb?.let { out.put("subFg", it) }
            p.functionKeyBgArgb?.let { out.put("fnBg", it) }
            p.functionKeyTextArgb?.let { out.put("fnFg", it) }
            p.enterKeyBgArgb?.let { out.put("entBg", it) }
            p.candidateTextArgb?.let { out.put("candFg", it) }
            p.candidateSelectedTextArgb?.let { out.put("selFg", it) }
            p.accentArgb?.let { out.put("acc", it) }
            return out
        }
        if (!config.lightPalette.isEmpty) root.put("lightPalette", encodePalette(config.lightPalette))
        if (!config.darkPalette.isEmpty) root.put("darkPalette", encodePalette(config.darkPalette))
        if (!config.typography.isEmpty) {
            val t = config.typography
            val out = JSONObject()
            t.keyTextScale?.let { out.put("kScale", it.toDouble()) }
            t.keyTextWeight?.let { out.put("kW", it) }
            t.keySubTextScale?.let { out.put("sScale", it.toDouble()) }
            t.keySubTextWeight?.let { out.put("sW", it) }
            t.candidateTextScale?.let { out.put("cScale", it.toDouble()) }
            t.candidateTextWeight?.let { out.put("cW", it) }
            t.preeditTextScale?.let { out.put("pScale", it.toDouble()) }
            t.preeditTextWeight?.let { out.put("pW", it) }
            t.commentTextScale?.let { out.put("mScale", it.toDouble()) }
            t.globalFontFile?.let { out.put("gFont", it) }
            t.keyFontFile?.let { out.put("kFont", it) }
            t.keyLabelFontFile?.let { out.put("lFont", it) }
            t.candidateFontFile?.let { out.put("cFont", it) }
            t.commentFontFile?.let { out.put("mFont", it) }
            root.put("typography", out)
        }
        if (!config.skinImages.isEmpty) {
            val s = config.skinImages
            val out = JSONObject()
            s.keyboardBgLightFile?.let { out.put("kbL", it) }
            s.keyboardBgDarkFile?.let { out.put("kbD", it) }
            out.put("veilL", s.keyboardBgVeilLight.toDouble())
            out.put("veilD", s.keyboardBgVeilDark.toDouble())
            s.letterKeyImageFile?.let { out.put("kLet", it) }
            s.functionKeyImageFile?.let { out.put("kFn", it) }
            s.spaceKeyImageFile?.let { out.put("kSp", it) }
            s.enterKeyImageFile?.let { out.put("kEnt", it) }
            out.put("kAlpha", s.keyImageAlpha.toDouble())
            root.put("skinImages", out)
        }
        fun encodePreedit(p: StudioPreeditStyleConfig): JSONObject = JSONObject().apply {
            p.heightDp?.let { put("h", it.toDouble()) }
            p.horizontalPaddingDp?.let { put("hp", it.toDouble()) }
            p.cornerRadiusDp?.let { put("r", it.toDouble()) }
            p.align?.let { put("al", it) }
            p.textScale?.let { put("ts", it.toDouble()) }
            p.textWeight?.let { put("tw", it) }
            p.fontFile?.let { put("ff", it) }
            p.lightTextArgb?.let { put("lt", it) }
            p.darkTextArgb?.let { put("dt", it) }
            p.lightBgArgb?.let { put("lb", it) }
            p.darkBgArgb?.let { put("db", it) }
            p.bgAlpha?.let { put("ba", it.toDouble()) }
            p.bgImageLightFile?.let { put("il", it) }
            p.bgImageDarkFile?.let { put("id", it) }
            p.bgImageAlpha?.let { put("ia", it.toDouble()) }
            p.lightBorderArgb?.let { put("lbd", it) }
            p.darkBorderArgb?.let { put("dbd", it) }
            p.borderWidthDp?.let { put("bw", it.toDouble()) }
        }
        if (!config.dockedPreedit.isEmpty) root.put("dockedPreedit", encodePreedit(config.dockedPreedit))
        if (!config.floatingPreedit.isEmpty) root.put("floatingPreedit", encodePreedit(config.floatingPreedit))
        if (config.stickers.isNotEmpty()) {
            val arr = org.json.JSONArray()
            config.stickers.take(StudioStickerItem.MAX_COUNT).forEach { st ->
                val cleanImg = st.imageFile.trim()
                if (cleanImg.isNotEmpty()) {
                    val item = st.normalized()
                    arr.put(JSONObject().apply {
                        put("id", item.id)
                        put("img", cleanImg)
                        put("x", item.xFraction.toDouble())
                        put("y", item.yFraction.toDouble())
                        put("w", item.widthFraction.toDouble())
                        if (item.rotationDeg != 0f) put("rot", item.rotationDeg.toDouble())
                        if (item.alpha < 0.999f) put("a", item.alpha.toDouble())
                        if (item.behindKeys) put("behind", true)
                        if (!item.allowTopOverhang) put("overhang", false)
                        if (item.flipX) put("flipX", true)
                        if (!item.enabled) put("en", false)
                    })
                }
            }
            if (arr.length() > 0) root.put("stickers", arr)
        }
        return root.toString()
    }

    fun decode(raw: String?): KeyCustomStyleConfig {
        if (raw.isNullOrBlank()) return KeyCustomStyleConfig.EMPTY
        return runCatching {
            val root = JSONObject(raw)
            val enabled = root.optBoolean("enabled", false)
            val transparentKeys = root.optBoolean("tKeys", false)
            val globalCorner = if (root.has("globalCorner")) root.optDouble("globalCorner").toFloat()
                .takeIf { it.isFinite() }?.coerceIn(KeyCustomStyleConfig.MIN_CORNER_DP, KeyCustomStyleConfig.MAX_CORNER_DP) else null
            val rowHeights = buildMap {
                root.optJSONObject("rowHeights")?.let { obj ->
                    val it = obj.keys()
                    while (it.hasNext()) {
                        val k = it.next()
                        val v = obj.optDouble(k, 1.0).toFloat()
                        if (v.isFinite()) put(k, v.coerceIn(KeyCustomStyleConfig.MIN_ROW_HEIGHT_SCALE, KeyCustomStyleConfig.MAX_ROW_HEIGHT_SCALE))
                    }
                }
            }
            val geometry = buildMap {
                root.optJSONObject("geometry")?.let { obj ->
                    val it = obj.keys()
                    while (it.hasNext()) {
                        val k = it.next()
                        val item = obj.optJSONObject(k) ?: continue
                        val g = KeyGeometryOverride(
                            widthScale = if (item.has("w")) item.optDouble("w").toFloat().takeIf { f -> f.isFinite() }
                                ?.coerceIn(KeyCustomStyleConfig.MIN_WIDTH_SCALE, KeyCustomStyleConfig.MAX_WIDTH_SCALE) else null,
                            visualInsetDp = if (item.has("i")) item.optDouble("i").toFloat().takeIf { f -> f.isFinite() }
                                ?.coerceIn(KeyCustomStyleConfig.MIN_INSET_DP, KeyCustomStyleConfig.MAX_INSET_DP) else null,
                            cornerRadiusDp = if (item.has("r")) item.optDouble("r").toFloat().takeIf { f -> f.isFinite() }
                                ?.coerceIn(KeyCustomStyleConfig.MIN_CORNER_DP, KeyCustomStyleConfig.MAX_CORNER_DP) else null,
                            alignToPanelColumn = item.optBoolean("alignPanel", false),
                        )
                        if (!g.isEmpty) put(k, g)
                    }
                }
            }
            fun decodeSkins(obj: JSONObject?): Map<String, KeySkinOverride> = buildMap {
                if (obj == null) return@buildMap
                val it = obj.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    val item = obj.optJSONObject(k) ?: continue
                    val s = KeySkinOverride(
                        bgColorArgb = if (item.has("bg")) item.optInt("bg") else null,
                        textColorArgb = if (item.has("fg")) item.optInt("fg") else null,
                        bgAlpha = if (item.has("a")) item.optDouble("a").toFloat().takeIf { f -> f.isFinite() }
                            ?.coerceIn(0f, 1f) else null,
                        imageFile = if (item.has("img")) item.optString("img").trim().takeIf { it.isNotEmpty() } else null,
                        imageAlpha = if (item.has("ia")) item.optDouble("ia").toFloat().takeIf { f -> f.isFinite() }
                            ?.coerceIn(0.1f, 1f) else null,
                    )
                    if (!s.isEmpty) put(k, s)
                }
            }
            fun decodePalette(obj: JSONObject?): StudioPaletteOverride {
                if (obj == null) return StudioPaletteOverride()
                fun optArgb(key: String) = if (obj.has(key)) obj.optInt(key) else null
                return StudioPaletteOverride(
                    keyboardBgArgb = optArgb("kbBg"),
                    bottomBarBgArgb = optArgb("botBg"),
                    candidateBarBgArgb = optArgb("candBg"),
                    inputBoxBgArgb = optArgb("inBg"),
                    inputBoxTextArgb = optArgb("inFg"),
                    keyBgArgb = optArgb("keyBg"),
                    keyTextArgb = optArgb("keyFg"),
                    keySubTextArgb = optArgb("subFg"),
                    functionKeyBgArgb = optArgb("fnBg"),
                    functionKeyTextArgb = optArgb("fnFg"),
                    enterKeyBgArgb = optArgb("entBg"),
                    candidateTextArgb = optArgb("candFg"),
                    candidateSelectedTextArgb = optArgb("selFg"),
                    accentArgb = optArgb("acc"),
                )
            }
            fun decodeTypography(obj: JSONObject?): StudioTypographyConfig {
                if (obj == null) return StudioTypographyConfig.EMPTY
                fun optScale(key: String, max: Float) =
                    if (obj.has(key)) obj.optDouble(key).toFloat().takeIf { it.isFinite() }
                        ?.coerceIn(StudioTypographyConfig.MIN_TEXT_SCALE, max) else null
                fun optWeight(key: String) =
                    if (obj.has(key)) obj.optInt(key).coerceIn(StudioTypographyConfig.MIN_WEIGHT, StudioTypographyConfig.MAX_WEIGHT) else null
                fun optStr(key: String) =
                    if (obj.has(key)) obj.optString(key).trim().takeIf { it.isNotEmpty() } else null
                return StudioTypographyConfig(
                    keyTextScale = optScale("kScale", StudioTypographyConfig.MAX_TEXT_SCALE),
                    keyTextWeight = optWeight("kW"),
                    keySubTextScale = optScale("sScale", StudioTypographyConfig.MAX_SUB_TEXT_SCALE),
                    keySubTextWeight = optWeight("sW"),
                    candidateTextScale = optScale("cScale", StudioTypographyConfig.MAX_TEXT_SCALE),
                    candidateTextWeight = optWeight("cW"),
                    preeditTextScale = optScale("pScale", StudioTypographyConfig.MAX_SUB_TEXT_SCALE),
                    preeditTextWeight = optWeight("pW"),
                    commentTextScale = optScale("mScale", StudioTypographyConfig.MAX_SUB_TEXT_SCALE),
                    globalFontFile = optStr("gFont"),
                    keyFontFile = optStr("kFont"),
                    keyLabelFontFile = optStr("lFont"),
                    candidateFontFile = optStr("cFont"),
                    commentFontFile = optStr("mFont"),
                )
            }
            fun decodeSkinImages(obj: JSONObject?): StudioSkinImagesConfig {
                if (obj == null) return StudioSkinImagesConfig.EMPTY
                fun optStr(k: String) = if (obj.has(k)) obj.optString(k).trim().takeIf { it.isNotEmpty() } else null
                return StudioSkinImagesConfig(
                    keyboardBgLightFile = optStr("kbL"),
                    keyboardBgDarkFile = optStr("kbD"),
                    keyboardBgVeilLight = obj.optDouble("veilL", StudioSkinImagesConfig.DEFAULT_VEIL_LIGHT.toDouble())
                        .toFloat().takeIf { it.isFinite() }?.coerceIn(0f, StudioSkinImagesConfig.MAX_VEIL)
                        ?: StudioSkinImagesConfig.DEFAULT_VEIL_LIGHT,
                    keyboardBgVeilDark = obj.optDouble("veilD", StudioSkinImagesConfig.DEFAULT_VEIL_DARK.toDouble())
                        .toFloat().takeIf { it.isFinite() }?.coerceIn(0f, StudioSkinImagesConfig.MAX_VEIL)
                        ?: StudioSkinImagesConfig.DEFAULT_VEIL_DARK,
                    letterKeyImageFile = optStr("kLet"),
                    functionKeyImageFile = optStr("kFn"),
                    spaceKeyImageFile = optStr("kSp"),
                    enterKeyImageFile = optStr("kEnt"),
                    keyImageAlpha = obj.optDouble("kAlpha", 1.0).toFloat().takeIf { it.isFinite() }
                        ?.coerceIn(0.1f, 1f) ?: 1f,
                )
            }
            fun decodePreedit(obj: JSONObject?): StudioPreeditStyleConfig {
                if (obj == null) return StudioPreeditStyleConfig.EMPTY
                fun optFloat(k: String) = if (obj.has(k)) obj.optDouble(k).toFloat().takeIf { it.isFinite() } else null
                fun optInt(k: String) = if (obj.has(k)) obj.optInt(k) else null
                fun optStr(k: String) = if (obj.has(k)) obj.optString(k).trim().takeIf { it.isNotEmpty() } else null
                return StudioPreeditStyleConfig(
                    heightDp = optFloat("h"),
                    horizontalPaddingDp = optFloat("hp"),
                    cornerRadiusDp = optFloat("r"),
                    align = optStr("al"),
                    textScale = optFloat("ts"),
                    textWeight = optInt("tw"),
                    fontFile = optStr("ff"),
                    lightTextArgb = optInt("lt"),
                    darkTextArgb = optInt("dt"),
                    lightBgArgb = optInt("lb"),
                    darkBgArgb = optInt("db"),
                    bgAlpha = optFloat("ba"),
                    bgImageLightFile = optStr("il"),
                    bgImageDarkFile = optStr("id"),
                    bgImageAlpha = optFloat("ia"),
                    lightBorderArgb = optInt("lbd"),
                    darkBorderArgb = optInt("dbd"),
                    borderWidthDp = optFloat("bw"),
                ).normalized()
            }
            val hiddenSet = buildSet {
                val arr = root.optJSONArray("hiddenKeys")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }
            }
            val customSpaceLabel = if (root.has("spaceLabel")) {
                root.optString("spaceLabel").take(24).takeIf { it.isNotEmpty() }
            } else null
            val customEnglishSpaceLabel = if (root.has("englishSpaceLabel")) {
                root.optString("englishSpaceLabel").take(24).takeIf { it.isNotEmpty() }
            } else null
            val spaceLabelColorArgb = if (root.has("spaceLabelFg")) root.optInt("spaceLabelFg") else null
            val spaceLabelAlpha = if (root.has("spaceLabelAlpha")) {
                root.optDouble("spaceLabelAlpha").toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f)
            } else null
            val showSpaceIcon = root.optBoolean("showSpaceIcon", true)
            val customDeleteLabel = if (root.has("deleteLabel")) {
                root.optString("deleteLabel").take(12).takeIf { it.isNotEmpty() }
            } else null
            val deleteLabelAlpha = if (root.has("deleteLabelAlpha")) {
                root.optDouble("deleteLabelAlpha").toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f)
            } else null
            val showDeleteIcon = root.optBoolean("showDeleteIcon", true)
            val upCornerAlign = if (root.has("upCornerAlign")) {
                root.optString("upCornerAlign").takeIf { it in setOf("start", "center", "end") && it != "end" }
            } else null
            val downCornerAlign = if (root.has("downCornerAlign")) {
                root.optString("downCornerAlign").takeIf { it in setOf("start", "center", "end") && it != "start" }
            } else null
            val row2LeftGapMode = if (root.has("row2LeftGap")) {
                root.optString("row2LeftGap").takeIf {
                    it == KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR || it == KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW
                }
            } else null
            val row2RightGapMode = if (root.has("row2RightGap")) {
                root.optString("row2RightGap").takeIf {
                    it == KeyCustomStyleConfig.ROW2_GAP_EXTEND_NEIGHBOR || it == KeyCustomStyleConfig.ROW2_GAP_STRETCH_ROW
                }
            } else null
            val stickers = buildList {
                val arr = root.optJSONArray("stickers")
                if (arr != null) {
                    for (i in 0 until arr.length().coerceAtMost(StudioStickerItem.MAX_COUNT)) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val img = obj.optString("img").trim().takeIf { it.isNotEmpty() } ?: continue
                        val id = obj.optString("id").trim().ifEmpty { "st_$i" }
                        val x = obj.optDouble("x", 0.84).toFloat().takeIf { it.isFinite() } ?: 0.84f
                        val y = obj.optDouble("y", 0.02).toFloat().takeIf { it.isFinite() } ?: 0.02f
                        val w = obj.optDouble("w", 0.24).toFloat().takeIf { it.isFinite() } ?: 0.24f
                        val rot = obj.optDouble("rot", 0.0).toFloat().takeIf { it.isFinite() } ?: 0f
                        val alpha = obj.optDouble("a", 1.0).toFloat().takeIf { it.isFinite() } ?: 1f
                        add(
                            StudioStickerItem(
                                id = id,
                                imageFile = img,
                                xFraction = x,
                                yFraction = y,
                                widthFraction = w,
                                rotationDeg = rot,
                                alpha = alpha,
                                behindKeys = obj.optBoolean("behind", false),
                                allowTopOverhang = obj.optBoolean("overhang", true),
                                flipX = obj.optBoolean("flipX", false),
                                enabled = obj.optBoolean("en", true),
                            ).normalized()
                        )
                    }
                }
            }
            KeyCustomStyleConfig(
                enabled = enabled,
                globalCornerRadiusDp = globalCorner,
                rowHeightWeights = rowHeights,
                geometry = geometry,
                lightSkins = decodeSkins(root.optJSONObject("lightSkins")),
                darkSkins = decodeSkins(root.optJSONObject("darkSkins")),
                lightPalette = decodePalette(root.optJSONObject("lightPalette")),
                darkPalette = decodePalette(root.optJSONObject("darkPalette")),
                typography = decodeTypography(root.optJSONObject("typography")),
                skinImages = decodeSkinImages(root.optJSONObject("skinImages")),
                stickers = stickers,
                transparentKeys = transparentKeys,
                dockedPreedit = decodePreedit(root.optJSONObject("dockedPreedit")),
                floatingPreedit = decodePreedit(root.optJSONObject("floatingPreedit")),
                hiddenKeys = hiddenSet,
                customSpaceLabel = customSpaceLabel,
                customEnglishSpaceLabel = customEnglishSpaceLabel,
                spaceLabelColorArgb = spaceLabelColorArgb,
                spaceLabelAlpha = spaceLabelAlpha,
                showSpaceIcon = showSpaceIcon,
                customDeleteLabel = customDeleteLabel,
                deleteLabelAlpha = deleteLabelAlpha,
                showDeleteIcon = showDeleteIcon,
                upCornerAlign = upCornerAlign,
                downCornerAlign = downCornerAlign,
                row2LeftGapMode = row2LeftGapMode,
                row2RightGapMode = row2RightGapMode,
            )
        }.getOrDefault(KeyCustomStyleConfig.EMPTY)
    }

    /** 根据按键标签或语义推算稳定 keyId，避免改坏生产组件调用签名。 */
    fun inferStyleKeyId(
        explicitId: String? = null,
        letterGroup: String? = null,
        text: String? = null,
        contentDescription: String? = null,
    ): String? {
        if (!explicitId.isNullOrBlank()) return explicitId
        val candidate = (letterGroup ?: text)?.trim()?.lowercase()
        if (!candidate.isNullOrEmpty() && (
                (candidate.length == 1 && candidate[0] in '0'..'9') ||
                (candidate.length in 1..3 && candidate.all { it in 'a'..'z' || it == ';' })
            )
        ) {
            return candidate
        }
        val tag = (contentDescription ?: text)?.trim() ?: return null
        return when (tag) {
            "删除", "⌫", "delete" -> "delete"
            "回车", "发送", "搜索", "完成", "确定", "前往", "下一步", "下一个", "换行", "↵" -> "enter"
            "!@#", "符号", "Ctrl" -> "symbol"
            "123", "数字" -> "number"
            ",", "，" -> "comma"
            ".", "。" -> "period"
            "@" -> "at"
            "中", "英", "中/英", "中英", "EN", "CN", "语言", "语言切换", "切换语言", "🌐" -> "language"
            "空格", "English", "拼音" -> "space"
            "Shift", "大写", "⇧" -> "shift"
            "重输" -> "reset"
            "下一项" -> "0"
            "一" -> "stroke_h"
            "丨" -> "stroke_s"
            "丿" -> "stroke_p"
            "丶" -> "stroke_n"
            "乛" -> "stroke_z"
            "*" -> "stroke_star"
            "分词" -> "stroke_split"
            "返回", "ABC" -> "back"
            "全屏手写", "收起全屏手写" -> "expand"
            "锁定", "取消锁定" -> "lock"
            "更多" -> "more"
            else -> null
        }
    }
}

@Composable
fun rememberKeyCustomStyleConfig(): KeyCustomStyleConfig {
    val context = LocalContext.current
    var config by remember(context) { mutableStateOf(KeyCustomStyleStore.load(context)) }
    DisposableEffect(context) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == KeyCustomStyleStore.PREF_KEY) {
                config = KeyCustomStyleStore.load(context)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return config
}
