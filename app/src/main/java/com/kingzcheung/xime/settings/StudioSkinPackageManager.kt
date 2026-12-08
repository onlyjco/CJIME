package com.kingzcheung.xime.settings

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.theme.KeyShape
import com.kingzcheung.xime.ui.theme.KeyShapes
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ExportedCustomLayout(
    val layout: CustomKeyboardLayout,
    val symbols: Map<String, String> = emptyMap(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("formatVersion", 3)
        put("name", layout.name)
        put("rows", layout.rows.joinToString("/") { it.joinToString(",") })
        put("redVowels", layout.redVowels)
        put("redMoved", layout.redMoved)
        if (layout.widths.isNotEmpty()) {
            put("widths", JSONObject().apply { layout.widths.forEach { (k, w) -> put(k, w.toDouble()) } })
        }
        if (symbols.isNotEmpty()) {
            put("symbols", JSONObject().apply { symbols.forEach { (k, v) -> put(k, v) } })
        }
    }

    companion object {
        fun fromJson(obj: JSONObject?): ExportedCustomLayout? {
            if (obj == null) return null
            val rawName = obj.optString("name").trim().take(32)
            if (rawName.isEmpty()) return null
            val rowsStr = obj.optString("rows").trim()
            if (rowsStr.isEmpty()) return null
            val rows = rowsStr.split('/').map { it.split(',') }
            val cells = rows.flatten()
            val widths = buildMap {
                val saved = obj.optJSONObject("widths")
                saved?.keys()?.forEach { key ->
                    val width = saved.optDouble(key).toFloat()
                    if (key in cells && width.isFinite() && width > 0f) {
                        put(key, width.coerceIn(CustomKeyboardLayout.MIN_WIDTH, CustomKeyboardLayout.MAX_WIDTH))
                    }
                }
            }
            val layout = CustomKeyboardLayout(
                id = CustomKeyboardLayout.fresh().id,
                name = rawName,
                rows = rows,
                redVowels = obj.optBoolean("redVowels", false),
                redMoved = obj.optBoolean("redMoved", true),
                widths = widths,
            )
            if (!layout.valid()) return null
            val symbols = buildMap {
                val saved = obj.optJSONObject("symbols")
                saved?.keys()?.forEach { key ->
                    if (key.startsWith("up.") || key.startsWith("down.")) {
                        put(key, saved.optString(key, ""))
                    }
                }
            }
            return ExportedCustomLayout(layout = layout, symbols = symbols)
        }
    }
}

data class SkinExportOptions(
    val skinName: String = "我的自定义皮肤",
    val includeStyle: Boolean = true,
    val includeAppearance: Boolean = true,
    val includeGeometry: Boolean = true,
    val includeFonts: Boolean = true,
    /** 要一并打包导出的自定义布局 ID 集合（为空则不打包自定义布局）。 */
    val customLayoutIds: Set<String> = emptySet(),
    /** 仅导出 custom:* 作用域下的几何（用于从布局页导出纯布局包时只带走自定义布局功能键尺寸）。 */
    val customGeometryOnly: Boolean = false,
) {
    val hasAnyContent: Boolean
        get() = includeStyle || includeAppearance || includeGeometry || includeFonts || customLayoutIds.isNotEmpty()
}

data class SkinExportStats(
    val imageCount: Int,
    val imageBytes: Long,
    val fontCount: Int,
    val fontBytes: Long,
    val layoutCount: Int = 0,
) {
    val totalBytes: Long get() = imageBytes + fontBytes
    fun formattedFontSize(): String = formatBytes(fontBytes)
    fun formattedImageSize(): String = formatBytes(imageBytes)
    companion object {
        internal fun formatBytes(bytes: Long): String = when {
            bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}

data class SkinPackageAppearance(
    val themeId: String? = null,
    val visualStyle: String? = null,
    val keyShape: String? = null,
    val frostedEnabled: Boolean? = null,
    val frostedLightBlur: Float? = null,
    val frostedLightBgOpacity: Float? = null,
    val frostedLightKeyOpacity: Float? = null,
    val frostedLightPanelCustom: Boolean? = null,
    val frostedDarkBlur: Float? = null,
    val frostedDarkBgOpacity: Float? = null,
    val frostedDarkKeyOpacity: Float? = null,
    val liquidGlass: Boolean? = null,
    val keyTextScale: Float? = null,
    val emojiSizeScale: Float? = null,
    val uppercaseKeyLabels: Boolean? = null,
    val chineseUppercaseKeyLabels: Boolean? = null,
    val preeditStyle: String? = null,
    val cornerHintOpacity: Float? = null,
    val bottomPosition: String? = null,
    val bottomAdjustmentDp: Int? = null,
    val bottomLiftActions: Boolean? = null,
    val bottomLiftLeftAction: String? = null,
    val bottomLiftRightAction: String? = null,
    val bottomLiftCursor: Boolean? = null,
    val bottomLiftCursorLongPressSelect: Boolean? = null,
) {
    val hasBottomLiftSettings: Boolean
        get() = bottomPosition != null || bottomAdjustmentDp != null ||
            bottomLiftActions != null || bottomLiftLeftAction != null || bottomLiftRightAction != null ||
            bottomLiftCursor != null || bottomLiftCursorLongPressSelect != null

    fun toJson(): JSONObject = JSONObject().apply {
        themeId?.let { put("themeId", it) }
        visualStyle?.let { put("visualStyle", it) }
        keyShape?.let { put("keyShape", it) }
        frostedEnabled?.let { put("frostedEnabled", it) }
        frostedLightBlur?.let { put("frostedLightBlur", it.toDouble()) }
        frostedLightBgOpacity?.let { put("frostedLightBgOpacity", it.toDouble()) }
        frostedLightKeyOpacity?.let { put("frostedLightKeyOpacity", it.toDouble()) }
        frostedLightPanelCustom?.let { put("frostedLightPanelCustom", it) }
        frostedDarkBlur?.let { put("frostedDarkBlur", it.toDouble()) }
        frostedDarkBgOpacity?.let { put("frostedDarkBgOpacity", it.toDouble()) }
        frostedDarkKeyOpacity?.let { put("frostedDarkKeyOpacity", it.toDouble()) }
        liquidGlass?.let { put("liquidGlass", it) }
        keyTextScale?.let { put("keyTextScale", it.toDouble()) }
        emojiSizeScale?.let { put("emojiSizeScale", it.toDouble()) }
        uppercaseKeyLabels?.let { put("uppercaseKeyLabels", it) }
        chineseUppercaseKeyLabels?.let { put("chineseUppercaseKeyLabels", it) }
        preeditStyle?.let { put("preeditStyle", it) }
        cornerHintOpacity?.let { put("cornerHintOpacity", it.toDouble()) }
        bottomPosition?.let { put("bottomPosition", it) }
        bottomAdjustmentDp?.let { put("bottomAdjustmentDp", it) }
        bottomLiftActions?.let { put("bottomLiftActions", it) }
        bottomLiftLeftAction?.let { put("bottomLiftLeftAction", it) }
        bottomLiftRightAction?.let { put("bottomLiftRightAction", it) }
        bottomLiftCursor?.let { put("bottomLiftCursor", it) }
        bottomLiftCursorLongPressSelect?.let { put("bottomLiftCursorLongPressSelect", it) }
    }

    companion object {
        fun fromJson(obj: JSONObject?): SkinPackageAppearance? {
            if (obj == null) return null
            fun optStr(k: String) = if (obj.has(k)) obj.optString(k).trim().takeIf { it.isNotEmpty() } else null
            fun optBool(k: String) = if (obj.has(k)) obj.optBoolean(k) else null
            fun optFloat(k: String) = if (obj.has(k)) obj.optDouble(k).toFloat().takeIf { it.isFinite() } else null
            fun optInt(k: String) = if (obj.has(k)) obj.optInt(k) else null
            return SkinPackageAppearance(
                themeId = optStr("themeId"),
                visualStyle = optStr("visualStyle"),
                keyShape = optStr("keyShape"),
                frostedEnabled = optBool("frostedEnabled"),
                frostedLightBlur = optFloat("frostedLightBlur"),
                frostedLightBgOpacity = optFloat("frostedLightBgOpacity"),
                frostedLightKeyOpacity = optFloat("frostedLightKeyOpacity"),
                frostedLightPanelCustom = optBool("frostedLightPanelCustom"),
                frostedDarkBlur = optFloat("frostedDarkBlur"),
                frostedDarkBgOpacity = optFloat("frostedDarkBgOpacity"),
                frostedDarkKeyOpacity = optFloat("frostedDarkKeyOpacity"),
                liquidGlass = optBool("liquidGlass"),
                keyTextScale = optFloat("keyTextScale"),
                emojiSizeScale = optFloat("emojiSizeScale"),
                uppercaseKeyLabels = optBool("uppercaseKeyLabels"),
                chineseUppercaseKeyLabels = optBool("chineseUppercaseKeyLabels"),
                preeditStyle = optStr("preeditStyle"),
                cornerHintOpacity = optFloat("cornerHintOpacity"),
                bottomPosition = optStr("bottomPosition"),
                bottomAdjustmentDp = optInt("bottomAdjustmentDp"),
                bottomLiftActions = optBool("bottomLiftActions"),
                bottomLiftLeftAction = optStr("bottomLiftLeftAction"),
                bottomLiftRightAction = optStr("bottomLiftRightAction"),
                bottomLiftCursor = optBool("bottomLiftCursor"),
                bottomLiftCursorLongPressSelect = optBool("bottomLiftCursorLongPressSelect"),
            )
        }

        fun captureCurrent(context: Context): SkinPackageAppearance {
            val profiles = FrostedGlassPreferences.readProfiles(context)
            val input = KeyboardInputPreferences.read(context)
            return SkinPackageAppearance(
                themeId = SettingsPreferences.getKeyboardTheme(context),
                visualStyle = SettingsPreferences.getVisualStyle(context).name,
                keyShape = SettingsPreferences.getKeyShape(context).name,
                frostedEnabled = profiles.light.enabled || profiles.dark.enabled,
                frostedLightBlur = profiles.light.blurRadiusDp,
                frostedLightBgOpacity = profiles.light.backgroundOpacity,
                frostedLightKeyOpacity = profiles.light.keyOpacity,
                frostedLightPanelCustom = profiles.light.lightPanelCustom,
                frostedDarkBlur = profiles.dark.blurRadiusDp,
                frostedDarkBgOpacity = profiles.dark.backgroundOpacity,
                frostedDarkKeyOpacity = profiles.dark.keyOpacity,
                liquidGlass = SettingsPreferences.glassLiquid(context),
                keyTextScale = input.keyTextScale,
                emojiSizeScale = input.emojiSizeScale,
                uppercaseKeyLabels = input.uppercaseKeyLabels,
                chineseUppercaseKeyLabels = input.chineseUppercaseKeyLabels,
                preeditStyle = SettingsPreferences.preeditStyle(context),
                cornerHintOpacity = input.cornerHintOpacity,
                bottomPosition = SettingsPreferences.keyboardBottomPosition(context).name,
                bottomAdjustmentDp = SettingsPreferences.getKeyboardBottomAdjustmentDp(context),
                bottomLiftActions = input.bottomLiftActions,
                bottomLiftLeftAction = input.bottomLiftLeftAction.id,
                bottomLiftRightAction = input.bottomLiftRightAction.id,
                bottomLiftCursor = input.bottomLiftCursor,
                bottomLiftCursorLongPressSelect = input.bottomLiftCursorLongPressSelect,
            )
        }
    }
}

data class SkinImportPreview(
    val stagingDir: File,
    val skinName: String,
    val formatVersion: Int,
    val createdAtMs: Long,
    val style: KeyCustomStyleConfig,
    val appearance: SkinPackageAppearance?,
    val imageFiles: List<String>,
    val fontFiles: List<String>,
    val customLayouts: List<ExportedCustomLayout> = emptyList(),
) {
    val hasGeometry: Boolean
        get() = style.globalCornerRadiusDp != null || style.rowHeightWeights.isNotEmpty() || style.geometry.isNotEmpty() ||
            style.row2LeftGapMode != null || style.row2RightGapMode != null ||
            style.upCornerAlign != null || style.downCornerAlign != null
    val hasPaletteOrSkins: Boolean
        get() = !style.lightPalette.isEmpty || !style.darkPalette.isEmpty ||
            style.lightSkins.isNotEmpty() || style.darkSkins.isNotEmpty() ||
            !style.skinImages.isEmpty || style.stickers.isNotEmpty() || style.transparentKeys ||
            !style.dockedPreedit.isEmpty || !style.floatingPreedit.isEmpty ||
            !style.customSpaceLabel.isNullOrEmpty() || !style.customEnglishSpaceLabel.isNullOrEmpty() || style.spaceLabelColorArgb != null ||
            style.spaceLabelAlpha != null || !style.showSpaceIcon ||
            !style.customDeleteLabel.isNullOrEmpty() || style.deleteLabelAlpha != null || !style.showDeleteIcon
    val hasTypography: Boolean
        get() = !style.typography.isEmpty
    val hasStyle: Boolean
        get() = hasPaletteOrSkins || hasTypography || imageFiles.isNotEmpty()
    val hasCustomLayouts: Boolean
        get() = customLayouts.isNotEmpty()
}

data class SkinImportOptions(
    val applyStyle: Boolean = true,
    val applyAppearance: Boolean = true,
    val applyBottomLift: Boolean = false,
    val applyGeometry: Boolean = true,
    val applyFonts: Boolean = true,
    val applyCustomLayouts: Boolean = true,
    /** 为 true 时保留本机空格/删除文字习惯（导入他人皮肤包）；为 false 时完整还原槽位自身设定。 */
    val preserveLocalKeyHabits: Boolean = true,
    /** 为 null 时导入包内全部自定义布局；非空时按索引勾选子集。 */
    val selectedLayoutIndices: Set<Int>? = null,
)

data class SkinApplyResult(
    val config: KeyCustomStyleConfig,
    val importedLayoutNames: List<String> = emptyList(),
)

/** 应用内本地保存的皮肤槽位元数据（对应 files/studio_saved_skins/slot_<id>.zip）。 */
data class SavedSkinSlot(
    val id: String,
    val name: String,
    val updatedAtMs: Long,
    val sizeBytes: Long,
    val imageCount: Int = 0,
    val fontCount: Int = 0,
    val themeId: String? = null,
    val lightBgArgb: Int? = null,
    val lightKeyBgArgb: Int? = null,
    val lightAccentArgb: Int? = null,
    val darkBgArgb: Int? = null,
    val darkKeyBgArgb: Int? = null,
    val darkAccentArgb: Int? = null,
) {
    fun toMetaJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("updatedAtMs", updatedAtMs)
        put("sizeBytes", sizeBytes)
        put("imageCount", imageCount)
        put("fontCount", fontCount)
        themeId?.let { put("themeId", it) }
        lightBgArgb?.let { put("lightBgArgb", it) }
        lightKeyBgArgb?.let { put("lightKeyBgArgb", it) }
        lightAccentArgb?.let { put("lightAccentArgb", it) }
        darkBgArgb?.let { put("darkBgArgb", it) }
        darkKeyBgArgb?.let { put("darkKeyBgArgb", it) }
        darkAccentArgb?.let { put("darkAccentArgb", it) }
    }

    companion object {
        fun fromMetaJson(obj: JSONObject?): SavedSkinSlot? {
            if (obj == null) return null
            val id = obj.optString("id").trim().takeIf { it.isNotEmpty() } ?: return null
            val name = obj.optString("name").trim().ifEmpty { "未命名皮肤" }
            fun optIntOrNull(k: String) = if (obj.has(k) && !obj.isNull(k)) obj.optInt(k) else null
            return SavedSkinSlot(
                id = id,
                name = name,
                updatedAtMs = obj.optLong("updatedAtMs", 0L),
                sizeBytes = obj.optLong("sizeBytes", 0L),
                imageCount = obj.optInt("imageCount", 0),
                fontCount = obj.optInt("fontCount", 0),
                themeId = if (obj.has("themeId") && !obj.isNull("themeId")) obj.optString("themeId").takeIf { it.isNotBlank() } else null,
                lightBgArgb = optIntOrNull("lightBgArgb"),
                lightKeyBgArgb = optIntOrNull("lightKeyBgArgb"),
                lightAccentArgb = optIntOrNull("lightAccentArgb"),
                darkBgArgb = optIntOrNull("darkBgArgb"),
                darkKeyBgArgb = optIntOrNull("darkKeyBgArgb"),
                darkAccentArgb = optIntOrNull("darkAccentArgb"),
            )
        }
    }
}

/**
 * 视觉工坊自定义皮肤包 (.zip) 导出与导入管理器。
 *
 * 包内结构：
 * - `manifest.json`：版本、名称、创建时间与清单元数据
 * - `style.json`：`KeyCustomStyleStore.encode` 序列化结果（仅保留导出勾选项）
 * - `appearance.json`：可选的配套基础主题、按键形状、玻璃效果与字号/大小写设置
 * - `skins/<file>`：仅打包实际被引用的按键/背景贴图
 * - `fonts/<file>`：可选打包实际被引用的自定义字体
 */
object StudioSkinPackageManager {
    const val FORMAT_VERSION = 1
    private const val ENTRY_MANIFEST = "manifest.json"
    private const val ENTRY_STYLE = "style.json"
    private const val ENTRY_APPEARANCE = "appearance.json"
    private const val ENTRY_CUSTOM_LAYOUTS = "custom_layouts.json"
    private const val DIR_SKINS = "skins/"
    private const val DIR_FONTS = "fonts/"

    private const val MAX_ENTRIES = 120
    private const val MAX_JSON_BYTES = 2L * 1024L * 1024L
    private const val MAX_SINGLE_IMAGE_BYTES = 8L * 1024L * 1024L
    private const val MAX_TOTAL_IMAGE_BYTES = 32L * 1024L * 1024L
    private const val MAX_SINGLE_FONT_BYTES = 64L * 1024L * 1024L
    private const val MAX_TOTAL_BYTES = 96L * 1024L * 1024L

    fun suggestedFileName(skinName: String): String {
        val safe = skinName.trim()
            .replace(Regex("[^\\p{L}\\p{N}_\\-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
            .ifEmpty { "custom" }
            .take(28)
        val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        return "cjime-skin-$safe-$stamp.zip"
    }

    /** 统计当前皮肤实际引用的贴图与字体体积，供导出弹窗显示。 */
    fun computeExportStats(context: Context, style: KeyCustomStyleConfig): SkinExportStats {
        val imgs = referencedSkinImageNames(style).mapNotNull { StudioSkinImageManager.resolveFile(context, it) }
        val fonts = referencedFontNames(style).mapNotNull { StudioFontManager.resolveFile(context, it) }
        return SkinExportStats(
            imageCount = imgs.size,
            imageBytes = imgs.sumOf { it.length() },
            fontCount = fonts.size,
            fontBytes = fonts.sumOf { it.length() },
        )
    }

    fun exportToUri(
        context: Context,
        uri: Uri,
        style: KeyCustomStyleConfig,
        options: SkinExportOptions,
    ): Result<SkinExportStats> = runCatching {
        require(options.hasAnyContent) { "请至少勾选一项要导出的内容" }
        val appearance = if (options.includeAppearance) SkinPackageAppearance.captureCurrent(context) else null
        val exportedLayouts = captureSelectedCustomLayouts(context, options.customLayoutIds)
        val out = context.contentResolver.openOutputStream(uri) ?: error("无法写入目标文件")
        out.use { stream ->
            writePackageZip(
                output = stream,
                style = style,
                appearance = appearance,
                options = options,
                resolveSkinFile = { StudioSkinImageManager.resolveFile(context, it) },
                resolveFontFile = { StudioFontManager.resolveFile(context, it) },
                customLayouts = exportedLayouts,
            )
        }
    }

    /** 导出到缓存目录并返回 FileProvider Uri，供系统一键分享到微信/QQ。 */
    fun exportForShare(
        context: Context,
        style: KeyCustomStyleConfig,
        options: SkinExportOptions,
    ): Result<Pair<Uri, SkinExportStats>> = runCatching {
        require(options.hasAnyContent) { "请至少勾选一项要导出的内容" }
        val shareDir = File(context.cacheDir, "stats_share").apply { mkdirs() }
        // 清理之前的临时皮肤包，避免缓存堆积
        shareDir.listFiles { f -> f.isFile && f.name.startsWith("cjime-skin-") && f.name.endsWith(".zip") }
            ?.forEach { it.delete() }
        val file = File(shareDir, suggestedFileName(options.skinName))
        val appearance = if (options.includeAppearance) SkinPackageAppearance.captureCurrent(context) else null
        val exportedLayouts = captureSelectedCustomLayouts(context, options.customLayoutIds)
        val stats = file.outputStream().use { stream ->
            writePackageZip(
                output = stream,
                style = style,
                appearance = appearance,
                options = options,
                resolveSkinFile = { StudioSkinImageManager.resolveFile(context, it) },
                resolveFontFile = { StudioFontManager.resolveFile(context, it) },
                customLayouts = exportedLayouts,
            )
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        uri to stats
    }

    private fun captureSelectedCustomLayouts(context: Context, ids: Set<String>): List<ExportedCustomLayout> {
        if (ids.isEmpty()) return emptyList()
        val all = runCatching { CustomKeyboardLayouts.load(context) }.getOrDefault(emptyList())
        return all.filter { it.id in ids }.map { layout ->
            val symbols = if (CustomLayoutSymbols.editable(layout)) {
                runCatching { CustomLayoutSymbols.load(context, layout) }.getOrDefault(emptyMap())
            } else {
                emptyMap()
            }
            ExportedCustomLayout(layout = layout, symbols = symbols)
        }
    }

    internal fun writePackageZip(
        output: OutputStream,
        style: KeyCustomStyleConfig,
        appearance: SkinPackageAppearance?,
        options: SkinExportOptions,
        resolveSkinFile: (String) -> File?,
        resolveFontFile: (String) -> File?,
        customLayouts: List<ExportedCustomLayout> = emptyList(),
    ): SkinExportStats {
        // 按导出勾选裁剪 style（不污染本地原配置）
        val skinRenameMap = linkedMapOf<String, String>()
        val skinFilesToPack = linkedMapOf<String, File>()
        if (options.includeStyle) {
            for (rawName in referencedSkinImageNames(style)) {
                val file = resolveSkinFile(rawName) ?: continue
                val safeName = sanitizeLeafName(file.name) ?: continue
                skinRenameMap[rawName] = safeName
                skinFilesToPack[safeName] = file
            }
        }

        val fontRenameMap = linkedMapOf<String, String>()
        val fontFilesToPack = linkedMapOf<String, File>()
        if (options.includeFonts) {
            for (rawName in referencedFontNames(style)) {
                val file = resolveFontFile(rawName) ?: continue
                val safeName = sanitizeLeafName(file.name) ?: continue
                fontRenameMap[rawName] = safeName
                fontFilesToPack[safeName] = file
            }
        }

        val exportedGeometry = when {
            !options.includeGeometry -> emptyMap()
            options.customGeometryOnly -> style.geometry.filterKeys { it.startsWith("${KeyCustomStyleConfig.SCOPE_CUSTOM}:") }
            else -> style.geometry
        }

        val baseStyle = if (options.includeStyle) style else KeyCustomStyleConfig.EMPTY
        val includeFullGeometry = options.includeGeometry && !options.customGeometryOnly
        val normalizedStyle = baseStyle.copy(
            enabled = options.includeStyle || options.includeGeometry || options.includeFonts,
            globalCornerRadiusDp = if (includeFullGeometry) style.globalCornerRadiusDp else null,
            rowHeightWeights = if (includeFullGeometry) style.rowHeightWeights else emptyMap(),
            row2LeftGapMode = if (includeFullGeometry) style.row2LeftGapMode else null,
            row2RightGapMode = if (includeFullGeometry) style.row2RightGapMode else null,
            upCornerAlign = if (includeFullGeometry) style.upCornerAlign else null,
            downCornerAlign = if (includeFullGeometry) style.downCornerAlign else null,
            geometry = exportedGeometry,
            typography = if (options.includeFonts) {
                remapTypographyFonts(style.typography) { fontRenameMap[it] }
            } else if (options.includeStyle) {
                style.typography.copy(
                    globalFontFile = null,
                    keyFontFile = null,
                    keyLabelFontFile = null,
                    candidateFontFile = null,
                    commentFontFile = null,
                )
            } else {
                StudioTypographyConfig.EMPTY
            },
            skinImages = if (options.includeStyle) remapSkinImages(style.skinImages) { skinRenameMap[it] } else StudioSkinImagesConfig.EMPTY,
            stickers = if (options.includeStyle) remapStickers(style.stickers) { skinRenameMap[it] } else emptyList(),
            lightSkins = if (options.includeStyle) remapKeySkins(style.lightSkins) { skinRenameMap[it] } else emptyMap(),
            darkSkins = if (options.includeStyle) remapKeySkins(style.darkSkins) { skinRenameMap[it] } else emptyMap(),
            dockedPreedit = if (options.includeStyle) remapPreedit(style.dockedPreedit, options.includeFonts, { skinRenameMap[it] }, { fontRenameMap[it] }) else StudioPreeditStyleConfig.EMPTY,
            floatingPreedit = if (options.includeStyle) remapPreedit(style.floatingPreedit, options.includeFonts, { skinRenameMap[it] }, { fontRenameMap[it] }) else StudioPreeditStyleConfig.EMPTY,
        )

        val imageBytes = skinFilesToPack.values.sumOf { it.length() }
        val fontBytes = fontFilesToPack.values.sumOf { it.length() }
        val manifest = JSONObject().apply {
            put("formatVersion", FORMAT_VERSION)
            put("skinName", options.skinName.trim().ifEmpty { "自定义配置包" }.take(40))
            put("createdAtMs", System.currentTimeMillis())
            put("imageCount", skinFilesToPack.size)
            put("fontCount", fontFilesToPack.size)
            put("layoutCount", customLayouts.size)
            put("hasStyle", options.includeStyle)
            put("hasAppearance", appearance != null)
            put("hasGeometry", options.includeGeometry)
        }

        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            writeJsonEntry(zip, ENTRY_MANIFEST, manifest.toString(2))
            writeJsonEntry(zip, ENTRY_STYLE, KeyCustomStyleStore.encode(normalizedStyle))
            if (appearance != null) {
                writeJsonEntry(zip, ENTRY_APPEARANCE, appearance.toJson().toString(2))
            }
            if (customLayouts.isNotEmpty()) {
                val arr = JSONArray()
                customLayouts.forEach { arr.put(it.toJson()) }
                writeJsonEntry(zip, ENTRY_CUSTOM_LAYOUTS, arr.toString(2))
            }
            for ((name, file) in skinFilesToPack) {
                writeFileEntry(zip, "$DIR_SKINS$name", file)
            }
            for ((name, file) in fontFilesToPack) {
                writeFileEntry(zip, "$DIR_FONTS$name", file)
            }
        }
        return SkinExportStats(
            imageCount = skinFilesToPack.size,
            imageBytes = imageBytes,
            fontCount = fontFilesToPack.size,
            fontBytes = fontBytes,
            layoutCount = customLayouts.size,
        )
    }

    /** 解包到临时目录并校验所有 JSON、贴图与字体，供导入二次确认弹窗预览。 */
    fun inspectUri(context: Context, uri: Uri): Result<SkinImportPreview> = runCatching {
        val stagingRoot = File(context.cacheDir, "studio_skin_import").apply { mkdirs() }
        // 清理遗留旧暂存目录
        stagingRoot.listFiles()?.filter { it.isDirectory && System.currentTimeMillis() - it.lastModified() > 30 * 60_000L }
            ?.forEach { it.deleteRecursively() }
        val staging = File(stagingRoot, "pkg_${System.nanoTime()}").apply { mkdirs() }
        try {
            val stream = context.contentResolver.openInputStream(uri) ?: error("无法读取所选皮肤包")
            stream.use { input ->
                inspectPackageZip(
                    input = input,
                    stagingDir = staging,
                    verifyImage = { f ->
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(f.absolutePath, opts)
                        opts.outWidth > 0 && opts.outHeight > 0
                    },
                    verifyFont = { f ->
                        runCatching { Typeface.createFromFile(f) != null }.getOrDefault(false)
                    },
                )
            }
        } catch (e: Throwable) {
            staging.deleteRecursively()
            throw e
        }
    }

    internal fun inspectPackageZip(
        input: InputStream,
        stagingDir: File,
        verifyImage: (File) -> Boolean,
        verifyFont: (File) -> Boolean,
    ): SkinImportPreview {
        val skinsStage = File(stagingDir, "skins").apply { mkdirs() }
        val fontsStage = File(stagingDir, "fonts").apply { mkdirs() }
        var manifestRaw: String? = null
        var styleRaw: String? = null
        var appearanceRaw: String? = null
        var customLayoutsRaw: String? = null
        val imageNames = mutableListOf<String>()
        val fontNames = mutableListOf<String>()
        var entryCount = 0
        var totalBytes = 0L
        var totalImageBytes = 0L

        ZipInputStream(BufferedInputStream(input)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount++
                require(entryCount <= MAX_ENTRIES) { "皮肤包内文件数量过多" }
                val name = entry.name.replace('\\', '/')
                if (entry.isDirectory || name.startsWith("__MACOSX/")) {
                    zip.closeEntry()
                    continue
                }
                require(!name.startsWith("/") && !name.contains("..")) { "皮肤包包含非法路径：$name" }
                when {
                    name == ENTRY_MANIFEST -> {
                        val bytes = readLimited(zip, MAX_JSON_BYTES, totalBytes)
                        totalBytes += bytes.size
                        manifestRaw = bytes.toString(Charsets.UTF_8)
                    }
                    name == ENTRY_STYLE -> {
                        val bytes = readLimited(zip, MAX_JSON_BYTES, totalBytes)
                        totalBytes += bytes.size
                        styleRaw = bytes.toString(Charsets.UTF_8)
                    }
                    name == ENTRY_APPEARANCE -> {
                        val bytes = readLimited(zip, MAX_JSON_BYTES, totalBytes)
                        totalBytes += bytes.size
                        appearanceRaw = bytes.toString(Charsets.UTF_8)
                    }
                    name == ENTRY_CUSTOM_LAYOUTS -> {
                        val bytes = readLimited(zip, MAX_JSON_BYTES, totalBytes)
                        totalBytes += bytes.size
                        customLayoutsRaw = bytes.toString(Charsets.UTF_8)
                    }
                    name.startsWith(DIR_SKINS) -> {
                        val leaf = sanitizeLeafName(name.removePrefix(DIR_SKINS))
                            ?: error("贴图文件名不合法：$name")
                        val dest = File(skinsStage, leaf)
                        val written = copyLimited(zip, dest, MAX_SINGLE_IMAGE_BYTES, totalBytes)
                        totalBytes += written
                        totalImageBytes += written
                        require(totalImageBytes <= MAX_TOTAL_IMAGE_BYTES) { "贴图总大小超过 32 MB 上限" }
                        require(verifyImage(dest)) { "贴图文件损坏或格式无效：$leaf" }
                        imageNames.add(leaf)
                    }
                    name.startsWith(DIR_FONTS) -> {
                        val leaf = sanitizeLeafName(name.removePrefix(DIR_FONTS))
                            ?: error("字体文件名不合法：$name")
                        val lower = leaf.lowercase(Locale.ROOT)
                        require(lower.endsWith(".ttf") || lower.endsWith(".otf") || lower.endsWith(".ttc")) {
                            "不支持的字体格式：$leaf"
                        }
                        val dest = File(fontsStage, leaf)
                        val written = copyLimited(zip, dest, MAX_SINGLE_FONT_BYTES, totalBytes)
                        totalBytes += written
                        require(written >= 128L && verifyFont(dest)) { "字体文件损坏或无法解析：$leaf" }
                        fontNames.add(leaf)
                    }
                    else -> {
                        // 忽略未知辅助文件，但不放任超大条目
                        val skipped = readLimited(zip, MAX_JSON_BYTES, totalBytes)
                        totalBytes += skipped.size
                    }
                }
                zip.closeEntry()
            }
        }

        val parsedLayouts = customLayoutsRaw?.let { raw ->
            runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { i -> ExportedCustomLayout.fromJson(arr.optJSONObject(i)) }
            }.getOrDefault(emptyList())
        }.orEmpty()
        val rawStyle = styleRaw ?: if (parsedLayouts.isNotEmpty()) null else error("这不是有效的 CyIME 配置包（缺少 style.json）")
        val manifestObj = manifestRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
        val version = manifestObj?.optInt("formatVersion", FORMAT_VERSION) ?: FORMAT_VERSION
        require(version in 1..FORMAT_VERSION) { "该配置包版本较新（v$version），请更新输入法后再导入" }
        val skinName = manifestObj?.optString("skinName")?.trim()?.takeIf { it.isNotEmpty() } ?: "导入的配置包"
        val createdAtMs = manifestObj?.optLong("createdAtMs", 0L) ?: 0L
        val decodedStyle = rawStyle?.let { KeyCustomStyleStore.decode(it) } ?: KeyCustomStyleConfig.EMPTY
        val appearance = appearanceRaw?.let { runCatching { SkinPackageAppearance.fromJson(JSONObject(it)) }.getOrNull() }

        return SkinImportPreview(
            stagingDir = stagingDir,
            skinName = skinName,
            formatVersion = version,
            createdAtMs = createdAtMs,
            style = decodedStyle,
            appearance = appearance,
            imageFiles = imageNames.sorted(),
            fontFiles = fontNames.sorted(),
            customLayouts = parsedLayouts,
        )
    }

    /** 原子应用已校验的暂存皮肤/配置包，并清理临时目录。 */
    fun applyImportedPackage(
        context: Context,
        preview: SkinImportPreview,
        options: SkinImportOptions,
    ): Result<KeyCustomStyleConfig> = applyImportedPackageDetailed(context, preview, options).map { it.config }

    fun applyImportedPackageDetailed(
        context: Context,
        preview: SkinImportPreview,
        options: SkinImportOptions,
    ): Result<SkinApplyResult> = runCatching {
        try {
            val current = KeyCustomStyleStore.load(context)
            val stamp = System.currentTimeMillis()
            val shouldApplyStyle = options.applyStyle && (preview.hasStyle || !options.preserveLocalKeyHabits)
            val shouldApplyGeometry = options.applyGeometry && (preview.hasGeometry || !options.preserveLocalKeyHabits)
            val shouldApplyFonts = options.applyFonts
            val shouldTouchStyleStore = shouldApplyStyle || shouldApplyGeometry || shouldApplyFonts

            var finalConfig = current
            if (shouldTouchStyleStore) {
                val skinsDestDir = StudioSkinImageManager.skinsDir(context)
                val skinMap = linkedMapOf<String, String>()
                if (shouldApplyStyle) {
                    var imgIndex = 0
                    for (leaf in preview.imageFiles) {
                        val src = File(File(preview.stagingDir, "skins"), leaf)
                        if (!src.isFile) continue
                        val ext = leaf.substringAfterLast('.', "webp").lowercase(Locale.ROOT)
                        val base = leaf.substringBeforeLast('.').take(24)
                        val targetName = "imp_${stamp}_${imgIndex++}_$base.$ext"
                        val dest = File(skinsDestDir, targetName)
                        src.copyTo(dest, overwrite = true)
                        skinMap[leaf] = targetName
                    }
                }

                val fontMap = linkedMapOf<String, String>()
                if (shouldApplyFonts) {
                    val fontsDestDir = StudioFontManager.fontsDir(context)
                    for (leaf in preview.fontFiles) {
                        val src = File(File(preview.stagingDir, "fonts"), leaf)
                        if (!src.isFile) continue
                        val direct = File(fontsDestDir, leaf)
                        val targetName = if (direct.isFile && direct.length() == src.length()) {
                            leaf
                        } else if (!direct.exists()) {
                            src.copyTo(direct, overwrite = true)
                            leaf
                        } else {
                            val ext = leaf.substringAfterLast('.', "ttf")
                            val base = leaf.substringBeforeLast('.').take(32)
                            val alt = "${base}_${stamp % 10000}.$ext"
                            src.copyTo(File(fontsDestDir, alt), overwrite = true)
                            alt
                        }
                        fontMap[leaf] = targetName
                    }
                }

                val incoming = preview.style
                val baseTypography = if (shouldApplyStyle) incoming.typography else current.typography
                val mergedTypography = if (shouldApplyFonts) {
                    val remapped = remapTypographyFonts(
                        baseTypography.copy(
                            globalFontFile = incoming.typography.globalFontFile,
                            keyFontFile = incoming.typography.keyFontFile,
                            keyLabelFontFile = incoming.typography.keyLabelFontFile,
                            candidateFontFile = incoming.typography.candidateFontFile,
                            commentFontFile = incoming.typography.commentFontFile,
                        ),
                    ) { fontMap[it] }
                    // 导入外部包且对方未指定字根字体时保留本机字根字体；在自己保存的皮肤槽位间切换时完整还原槽位字体（不互相串字）。
                    if (options.preserveLocalKeyHabits && remapped.keyLabelFontFile == null && current.typography.keyLabelFontFile != null) {
                        remapped.copy(keyLabelFontFile = current.typography.keyLabelFontFile)
                    } else {
                        remapped
                    }
                } else {
                    baseTypography.copy(
                        globalFontFile = current.typography.globalFontFile,
                        keyFontFile = current.typography.keyFontFile,
                        keyLabelFontFile = current.typography.keyLabelFontFile,
                        candidateFontFile = current.typography.candidateFontFile,
                        commentFontFile = current.typography.commentFontFile,
                    )
                }

                val mergedGeometry = when {
                    !shouldApplyGeometry -> current.geometry
                    shouldApplyStyle -> incoming.geometry
                    else -> current.geometry + incoming.geometry
                }
                val mergedRowHeights = when {
                    !shouldApplyGeometry -> current.rowHeightWeights
                    shouldApplyStyle -> incoming.rowHeightWeights
                    incoming.rowHeightWeights.isEmpty() -> current.rowHeightWeights
                    else -> current.rowHeightWeights + incoming.rowHeightWeights
                }
                val mergedGlobalCorner = when {
                    !shouldApplyGeometry -> current.globalCornerRadiusDp
                    shouldApplyStyle -> incoming.globalCornerRadiusDp
                    else -> incoming.globalCornerRadiusDp ?: current.globalCornerRadiusDp
                }

                finalConfig = if (shouldApplyStyle) {
                    incoming.copy(
                        enabled = true,
                        globalCornerRadiusDp = mergedGlobalCorner,
                        rowHeightWeights = mergedRowHeights,
                        geometry = mergedGeometry,
                        typography = mergedTypography,
                        skinImages = remapSkinImages(incoming.skinImages) { skinMap[it] },
                        stickers = remapStickers(incoming.stickers) { skinMap[it] },
                        lightSkins = remapKeySkins(incoming.lightSkins) { skinMap[it] },
                        darkSkins = remapKeySkins(incoming.darkSkins) { skinMap[it] },
                        dockedPreedit = remapPreedit(incoming.dockedPreedit, shouldApplyFonts, { skinMap[it] }, { fontMap[it] }, current.dockedPreedit.fontFile),
                        floatingPreedit = remapPreedit(incoming.floatingPreedit, shouldApplyFonts, { skinMap[it] }, { fontMap[it] }, current.floatingPreedit.fontFile),
                        // 底排隐藏键始终保留本机设置；空格与删除键的文字颜色/透明度/图标显隐属于皮肤视觉样式，始终按新皮肤完整替换，避免上一套皮肤的 0% 隐藏残留到新皮肤。
                        hiddenKeys = current.hiddenKeys,
                        customSpaceLabel = if (options.preserveLocalKeyHabits) (incoming.customSpaceLabel ?: current.customSpaceLabel) else incoming.customSpaceLabel,
                        customEnglishSpaceLabel = if (options.preserveLocalKeyHabits) (incoming.customEnglishSpaceLabel ?: current.customEnglishSpaceLabel) else incoming.customEnglishSpaceLabel,
                        spaceLabelColorArgb = incoming.spaceLabelColorArgb,
                        spaceLabelAlpha = incoming.spaceLabelAlpha,
                        showSpaceIcon = incoming.showSpaceIcon,
                        customDeleteLabel = if (options.preserveLocalKeyHabits) (incoming.customDeleteLabel ?: current.customDeleteLabel) else incoming.customDeleteLabel,
                        deleteLabelAlpha = incoming.deleteLabelAlpha,
                        showDeleteIcon = incoming.showDeleteIcon,
                        upCornerAlign = if (shouldApplyGeometry) (incoming.upCornerAlign ?: current.upCornerAlign) else current.upCornerAlign,
                        downCornerAlign = if (shouldApplyGeometry) (incoming.downCornerAlign ?: current.downCornerAlign) else current.downCornerAlign,
                        row2LeftGapMode = if (shouldApplyGeometry) incoming.row2LeftGapMode else current.row2LeftGapMode,
                        row2RightGapMode = if (shouldApplyGeometry) incoming.row2RightGapMode else current.row2RightGapMode,
                    )
                } else {
                    current.copy(
                        enabled = true,
                        globalCornerRadiusDp = mergedGlobalCorner,
                        rowHeightWeights = mergedRowHeights,
                        geometry = mergedGeometry,
                        typography = mergedTypography,
                        upCornerAlign = if (shouldApplyGeometry) (incoming.upCornerAlign ?: current.upCornerAlign) else current.upCornerAlign,
                        downCornerAlign = if (shouldApplyGeometry) (incoming.downCornerAlign ?: current.downCornerAlign) else current.downCornerAlign,
                        row2LeftGapMode = if (shouldApplyGeometry) incoming.row2LeftGapMode else current.row2LeftGapMode,
                        row2RightGapMode = if (shouldApplyGeometry) incoming.row2RightGapMode else current.row2RightGapMode,
                    )
                }

                // 先落地新配置，再清理不再被引用的旧贴图，避免中间态丢失资源
                val oldImages = referencedSkinImageNames(current)
                val newImages = referencedSkinImageNames(finalConfig)
                KeyCustomStyleStore.save(context, finalConfig)
                if (shouldApplyStyle) {
                    for (obsolete in oldImages - newImages) {
                        StudioSkinImageManager.deleteFile(context, obsolete)
                    }
                    StudioSkinImageManager.clearMemoryCache()
                }
            }

            // 应用可选配套基础外观（主题 / 按键形状 / 玻璃 / 字号）与底部留白设置
            val app = preview.appearance
            if (app != null && (options.applyAppearance || options.applyBottomLift)) {
                var curInput = KeyboardInputPreferences.read(context)
                var inputDirty = false
                if (options.applyAppearance) {
                    app.themeId?.let { id ->
                        if (KeyboardThemes.themes.any { it.id == id }) {
                            SettingsPreferences.setKeyboardTheme(context, id)
                        }
                    }
                    app.visualStyle?.let { vsName ->
                        runCatching { com.kingzcheung.xime.ui.theme.VisualStyle.valueOf(vsName) }.getOrNull()?.let { vs ->
                            SettingsPreferences.setVisualStyle(context, vs)
                            com.kingzcheung.xime.ui.theme.VisualStyles.current = vs
                        }
                    }
                    app.keyShape?.let { shapeName ->
                        runCatching { KeyShape.valueOf(shapeName) }.getOrNull()?.let { shape ->
                            SettingsPreferences.setKeyShape(context, shape)
                            KeyShapes.current = shape
                        }
                    }
                    if (app.frostedEnabled != null) {
                        val existing = FrostedGlassPreferences.readProfiles(context)
                        val light = existing.light.copy(
                            enabled = app.frostedEnabled,
                            blurRadiusDp = app.frostedLightBlur ?: existing.light.blurRadiusDp,
                            backgroundOpacity = app.frostedLightBgOpacity ?: existing.light.backgroundOpacity,
                            keyOpacity = app.frostedLightKeyOpacity ?: existing.light.keyOpacity,
                            lightPanelCustom = app.frostedLightPanelCustom ?: existing.light.lightPanelCustom,
                        )
                        val dark = existing.dark.copy(
                            enabled = app.frostedEnabled,
                            blurRadiusDp = app.frostedDarkBlur ?: existing.dark.blurRadiusDp,
                            backgroundOpacity = app.frostedDarkBgOpacity ?: existing.dark.backgroundOpacity,
                            keyOpacity = app.frostedDarkKeyOpacity ?: existing.dark.keyOpacity,
                        )
                        FrostedGlassPreferences.saveProfiles(context, FrostedGlassProfiles(light = light, dark = dark))
                    }
                    app.liquidGlass?.let { SettingsPreferences.setGlassLiquid(context, it) }
                    app.preeditStyle?.let { SettingsPreferences.setPreeditStyle(context, it) }
                    curInput = curInput.copy(
                        keyTextScale = app.keyTextScale ?: curInput.keyTextScale,
                        emojiSizeScale = app.emojiSizeScale ?: curInput.emojiSizeScale,
                        uppercaseKeyLabels = app.uppercaseKeyLabels ?: curInput.uppercaseKeyLabels,
                        chineseUppercaseKeyLabels = app.chineseUppercaseKeyLabels ?: curInput.chineseUppercaseKeyLabels,
                        cornerHintOpacity = app.cornerHintOpacity ?: curInput.cornerHintOpacity,
                    )
                    inputDirty = true
                }
                if (options.applyBottomLift && app.hasBottomLiftSettings) {
                    app.bottomPosition?.let { posName ->
                        runCatching { SettingsPreferences.KeyboardBottomPosition.valueOf(posName) }.getOrNull()?.let { pos ->
                            SettingsPreferences.setKeyboardBottomPosition(context, pos)
                        }
                    }
                    app.bottomAdjustmentDp?.let { adj ->
                        SettingsPreferences.setKeyboardBottomAdjustmentDp(context, adj)
                    }
                    curInput = curInput.copy(
                        bottomLiftActions = app.bottomLiftActions ?: curInput.bottomLiftActions,
                        bottomLiftLeftAction = app.bottomLiftLeftAction?.let {
                            com.kingzcheung.xime.ui.keyboard.BottomLiftAction.fromId(it, curInput.bottomLiftLeftAction)
                        } ?: curInput.bottomLiftLeftAction,
                        bottomLiftRightAction = app.bottomLiftRightAction?.let {
                            com.kingzcheung.xime.ui.keyboard.BottomLiftAction.fromId(it, curInput.bottomLiftRightAction)
                        } ?: curInput.bottomLiftRightAction,
                        bottomLiftCursor = app.bottomLiftCursor ?: curInput.bottomLiftCursor,
                        bottomLiftCursorLongPressSelect = app.bottomLiftCursorLongPressSelect ?: curInput.bottomLiftCursorLongPressSelect,
                    )
                    inputDirty = true
                }
                if (inputDirty) curInput.save(context)
                if (options.applyAppearance) KeyboardThemes.reload(context)
            }

            // 导入勾选的自定义布局（自动新 ID + 自动重名去重 + 同步 Rime 方案与自定义符号）
            val importedNames = mutableListOf<String>()
            if (options.applyCustomLayouts && preview.customLayouts.isNotEmpty()) {
                val chosen = preview.customLayouts.filterIndexed { idx, _ ->
                    options.selectedLayoutIndices == null || idx in options.selectedLayoutIndices
                }
                if (chosen.isNotEmpty()) {
                    val existingNames = runCatching { CustomKeyboardLayouts.load(context).map { it.name }.toMutableSet() }
                        .getOrDefault(mutableSetOf())
                    for (entry in chosen) {
                        val uniqueName = uniqueImportedLayoutName(entry.layout.name, existingNames)
                        val freshLayout = entry.layout.copy(
                            id = CustomKeyboardLayout.fresh().id,
                            name = uniqueName,
                        )
                        CustomKeyboardLayouts.save(context, freshLayout)
                        existingNames.add(uniqueName)
                        importedNames.add(uniqueName)
                        if (entry.symbols.isNotEmpty() && CustomLayoutSymbols.editable(freshLayout)) {
                            CustomLayoutSymbols.save(context, freshLayout, entry.symbols)
                        }
                    }
                }
            }

            if (shouldTouchStyleStore) {
                val activeTypo = finalConfig.activeTypography()
                AppFonts.setStudioFontOverride(
                    keyFontFile = activeTypo.resolvedKeyFont(),
                    candidateFontFile = activeTypo.resolvedCandidateFont(),
                    commentFontFile = activeTypo.resolvedCommentFont(),
                    keyLabelFontFile = activeTypo.resolvedKeyLabelFont(),
                    forceReload = true,
                )
            }
            SkinApplyResult(config = finalConfig, importedLayoutNames = importedNames)
        } finally {
            preview.stagingDir.deleteRecursively()
        }
    }

    internal fun uniqueImportedLayoutName(baseName: String, existingNames: Set<String>): String {
        val clean = baseName.trim().take(32).ifEmpty { "导入的布局" }
        if (clean !in existingNames) return clean
        var n = 2
        while (n < 1000) {
            val suffix = " $n"
            val candidate = clean.take(32 - suffix.length).trimEnd() + suffix
            if (candidate !in existingNames) return candidate
            n++
        }
        return clean.take(24) + "_" + (System.currentTimeMillis() % 100000)
    }

    fun discardPreview(preview: SkinImportPreview?) {
        preview?.stagingDir?.deleteRecursively()
    }

    private fun savedSlotsDir(context: Context): File =
        File(context.filesDir, "studio_saved_skins").apply { mkdirs() }

    private fun slotZipFile(context: Context, slotId: String): File =
        File(savedSlotsDir(context), "slot_${sanitizeSlotId(slotId)}.zip")

    private fun slotMetaFile(context: Context, slotId: String): File =
        File(savedSlotsDir(context), "slot_${sanitizeSlotId(slotId)}.meta.json")

    private fun sanitizeSlotId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "").take(40).ifEmpty { "s${System.currentTimeMillis()}" }

    /** 列出所有应用内本地皮肤保存位（按最近保存倒序）。 */
    fun listSavedSlots(context: Context): List<SavedSkinSlot> {
        val dir = savedSlotsDir(context)
        val metas = dir.listFiles { f -> f.isFile && f.name.startsWith("slot_") && f.name.endsWith(".meta.json") }
            .orEmpty()
        return metas.mapNotNull { metaFile ->
            runCatching {
                val parsed = SavedSkinSlot.fromMetaJson(JSONObject(metaFile.readText(Charsets.UTF_8))) ?: return@mapNotNull null
                val zip = slotZipFile(context, parsed.id)
                if (!zip.isFile) null else parsed.copy(sizeBytes = zip.length())
            }.getOrNull()
        }.sortedByDescending { it.updatedAtMs }
    }

    /** 将当前键盘外观、配色、贴图、圆角与字体保存到本地皮肤槽位（支持新建或覆盖）。 */
    fun saveCurrentToSlot(
        context: Context,
        style: KeyCustomStyleConfig,
        slotName: String,
        overwriteSlotId: String? = null,
    ): Result<SavedSkinSlot> = runCatching {
        val cleanName = slotName.trim().ifEmpty { "我的皮肤" }.take(32)
        val id = overwriteSlotId?.let(::sanitizeSlotId) ?: "skin_${System.currentTimeMillis()}"
        val zipFile = slotZipFile(context, id)
        val tmpZip = File(zipFile.parentFile, "${zipFile.name}.tmp")
        val appearance = SkinPackageAppearance.captureCurrent(context)
        val options = SkinExportOptions(
            skinName = cleanName,
            includeStyle = true,
            includeAppearance = true,
            includeGeometry = true,
            includeFonts = referencedFontNames(style).isNotEmpty(),
        )
        val stats = try {
            tmpZip.outputStream().use { stream ->
                writePackageZip(
                    output = stream,
                    style = style,
                    appearance = appearance,
                    options = options,
                    resolveSkinFile = { StudioSkinImageManager.resolveFile(context, it) },
                    resolveFontFile = { StudioFontManager.resolveFile(context, it) },
                )
            }
            if (zipFile.exists()) zipFile.delete()
            if (!tmpZip.renameTo(zipFile)) {
                tmpZip.copyTo(zipFile, overwrite = true)
                tmpZip.delete()
            }
            statsFromCounts(style, zipFile.length())
        } catch (t: Throwable) {
            tmpZip.delete()
            throw t
        }
        val baseScheme = appearance.themeId?.let { KeyboardThemes.getThemeById(it) } ?: KeyboardThemes.getThemeById(SettingsPreferences.getKeyboardTheme(context))
        val lightPal = style.lightPalette
        val darkPal = style.darkPalette
        val slot = SavedSkinSlot(
            id = id,
            name = cleanName,
            updatedAtMs = System.currentTimeMillis(),
            sizeBytes = zipFile.length(),
            imageCount = stats.first,
            fontCount = stats.second,
            themeId = appearance.themeId,
            lightBgArgb = lightPal.keyboardBgArgb ?: baseScheme.keyboardBgLight.toArgbCompat(),
            lightKeyBgArgb = lightPal.keyBgArgb ?: baseScheme.keyBgLight.toArgbCompat(),
            lightAccentArgb = lightPal.accentArgb ?: baseScheme.accentLight.toArgbCompat(),
            darkBgArgb = darkPal.keyboardBgArgb ?: baseScheme.keyboardBgDark.toArgbCompat(),
            darkKeyBgArgb = darkPal.keyBgArgb ?: baseScheme.keyBgDark.toArgbCompat(),
            darkAccentArgb = darkPal.accentArgb ?: baseScheme.accentDark.toArgbCompat(),
        )
        slotMetaFile(context, id).writeText(slot.toMetaJson().toString(2), Charsets.UTF_8)
        setActiveSavedSlotId(context, id)
        slot
    }

    private const val KEY_ACTIVE_SAVED_SLOT_ID = "studio_active_saved_skin_slot_id"

    fun getActiveSavedSlotId(context: Context): String? =
        SettingsPreferences.getPrefsPublic(context).getString(KEY_ACTIVE_SAVED_SLOT_ID, null)
            ?.takeIf { it.isNotBlank() }

    fun setActiveSavedSlotId(context: Context, slotId: String?) {
        val editor = SettingsPreferences.getPrefsPublic(context).edit()
        if (slotId.isNullOrBlank()) editor.remove(KEY_ACTIVE_SAVED_SLOT_ID)
        else editor.putString(KEY_ACTIVE_SAVED_SLOT_ID, slotId)
        editor.apply()
    }

    /** 直接套用本地保存的皮肤槽位（供键盘内快速切换面板调用，无需先打开设置页）。 */
    fun applySavedSlot(context: Context, slotId: String): Result<SkinApplyResult> {
        val inspected = inspectSavedSlot(context, slotId).getOrElse { return Result.failure(it) }
        return try {
            applyImportedPackageDetailed(
                context = context,
                preview = inspected,
                options = SkinImportOptions(
                    applyStyle = true,
                    applyAppearance = inspected.appearance != null,
                    applyBottomLift = false,
                    applyGeometry = inspected.hasGeometry,
                    applyFonts = true,
                    applyCustomLayouts = false,
                    preserveLocalKeyHabits = false,
                ),
            ).onSuccess {
                setActiveSavedSlotId(context, slotId)
            }
        } finally {
            discardPreview(inspected)
        }
    }

    private fun androidx.compose.ui.graphics.Color.toArgbCompat(): Int {
        val a = (alpha * 255f + 0.5f).toInt().coerceIn(0, 255)
        val r = (red * 255f + 0.5f).toInt().coerceIn(0, 255)
        val g = (green * 255f + 0.5f).toInt().coerceIn(0, 255)
        val b = (blue * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun statsFromCounts(style: KeyCustomStyleConfig, @Suppress("UNUSED_PARAMETER") bytes: Long): Pair<Int, Int> =
        referencedSkinImageNames(style).size to referencedFontNames(style).size

    /** 解包本地保存槽位，供可视化预览界面展示或套用。 */
    fun inspectSavedSlot(context: Context, slotId: String): Result<SkinImportPreview> = runCatching {
        val zipFile = slotZipFile(context, slotId)
        require(zipFile.isFile) { "该本地皮肤槽位不存在或已被删除" }
        val stagingRoot = File(context.cacheDir, "studio_skin_import").apply { mkdirs() }
        stagingRoot.listFiles()?.filter { it.isDirectory && System.currentTimeMillis() - it.lastModified() > 30 * 60_000L }
            ?.forEach { it.deleteRecursively() }
        val staging = File(stagingRoot, "slot_${System.nanoTime()}").apply { mkdirs() }
        try {
            val preview = zipFile.inputStream().use { input ->
                inspectPackageZip(
                    input = input,
                    stagingDir = staging,
                    verifyImage = { f ->
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(f.absolutePath, opts)
                        opts.outWidth > 0 && opts.outHeight > 0
                    },
                    verifyFont = { f ->
                        runCatching { Typeface.createFromFile(f) != null }.getOrDefault(false)
                    },
                )
            }
            val metaName = runCatching {
                SavedSkinSlot.fromMetaJson(JSONObject(slotMetaFile(context, slotId).readText(Charsets.UTF_8)))?.name
            }.getOrNull()
            if (!metaName.isNullOrBlank()) preview.copy(skinName = metaName) else preview
        } catch (e: Throwable) {
            staging.deleteRecursively()
            throw e
        }
    }

    fun renameSavedSlot(context: Context, slotId: String, newName: String): Result<SavedSkinSlot> = runCatching {
        val clean = newName.trim().take(32)
        require(clean.isNotEmpty()) { "皮肤名称不能为空" }
        val metaFile = slotMetaFile(context, slotId)
        require(metaFile.isFile) { "槽位不存在" }
        val old = SavedSkinSlot.fromMetaJson(JSONObject(metaFile.readText(Charsets.UTF_8))) ?: error("槽位数据损坏")
        val updated = old.copy(name = clean, updatedAtMs = System.currentTimeMillis())
        metaFile.writeText(updated.toMetaJson().toString(2), Charsets.UTF_8)
        updated
    }

    fun deleteSavedSlot(context: Context, slotId: String): Boolean {
        val a = slotZipFile(context, slotId).delete()
        val b = slotMetaFile(context, slotId).delete()
        if (getActiveSavedSlotId(context) == slotId) {
            setActiveSavedSlotId(context, null)
        }
        return a || b
    }

    fun shareSavedSlot(context: Context, slot: SavedSkinSlot): Result<Uri> = runCatching {
        val src = slotZipFile(context, slot.id)
        require(src.isFile) { "该本地皮肤文件不存在" }
        val shareDir = File(context.cacheDir, "stats_share").apply { mkdirs() }
        shareDir.listFiles { f -> f.isFile && f.name.startsWith("cjime-skin-") && f.name.endsWith(".zip") }
            ?.forEach { it.delete() }
        val dst = File(shareDir, suggestedFileName(slot.name))
        src.copyTo(dst, overwrite = true)
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dst)
    }

    internal fun referencedSkinImageNames(style: KeyCustomStyleConfig): Set<String> = linkedSetOf<String>().apply {
        val s = style.skinImages
        listOf(
            s.keyboardBgLightFile,
            s.keyboardBgDarkFile,
            s.letterKeyImageFile,
            s.functionKeyImageFile,
            s.spaceKeyImageFile,
            s.enterKeyImageFile,
        ).forEach { name -> name?.trim()?.takeIf { it.isNotEmpty() }?.let(::add) }
        style.lightSkins.values.forEach { it.imageFile?.trim()?.takeIf { n -> n.isNotEmpty() }?.let(::add) }
        style.darkSkins.values.forEach { it.imageFile?.trim()?.takeIf { n -> n.isNotEmpty() }?.let(::add) }
        listOf(
            style.dockedPreedit.bgImageLightFile,
            style.dockedPreedit.bgImageDarkFile,
            style.floatingPreedit.bgImageLightFile,
            style.floatingPreedit.bgImageDarkFile,
        ).forEach { name -> name?.trim()?.takeIf { it.isNotEmpty() }?.let(::add) }
        style.stickers.forEach { st -> st.imageFile.trim().takeIf { it.isNotEmpty() }?.let(::add) }
    }

    internal fun referencedFontNames(style: KeyCustomStyleConfig): Set<String> = linkedSetOf<String>().apply {
        val t = style.typography
        listOf(
            t.globalFontFile,
            t.keyFontFile,
            t.keyLabelFontFile,
            t.candidateFontFile,
            t.commentFontFile,
            style.dockedPreedit.fontFile,
            style.floatingPreedit.fontFile,
        ).forEach { name -> name?.trim()?.takeIf { it.isNotEmpty() }?.let(::add) }
    }

    private fun remapPreedit(
        p: StudioPreeditStyleConfig,
        includeFonts: Boolean,
        mapSkin: (String) -> String?,
        mapFont: (String) -> String?,
        fallbackFont: String? = null,
    ): StudioPreeditStyleConfig = p.copy(
        bgImageLightFile = p.bgImageLightFile?.let(mapSkin),
        bgImageDarkFile = p.bgImageDarkFile?.let(mapSkin),
        fontFile = if (includeFonts) p.fontFile?.let(mapFont) else fallbackFont,
    )

    private fun remapStickers(
        stickers: List<StudioStickerItem>,
        map: (String) -> String?,
    ): List<StudioStickerItem> = stickers.mapNotNull { st ->
        val mapped = map(st.imageFile) ?: return@mapNotNull null
        st.copy(imageFile = mapped).normalized()
    }

    private fun remapSkinImages(s: StudioSkinImagesConfig, map: (String) -> String?): StudioSkinImagesConfig = s.copy(
        keyboardBgLightFile = s.keyboardBgLightFile?.let(map),
        keyboardBgDarkFile = s.keyboardBgDarkFile?.let(map),
        letterKeyImageFile = s.letterKeyImageFile?.let(map),
        functionKeyImageFile = s.functionKeyImageFile?.let(map),
        spaceKeyImageFile = s.spaceKeyImageFile?.let(map),
        enterKeyImageFile = s.enterKeyImageFile?.let(map),
    )

    private fun remapKeySkins(
        skins: Map<String, KeySkinOverride>,
        map: (String) -> String?,
    ): Map<String, KeySkinOverride> = buildMap {
        for ((k, v) in skins) {
            val mapped = v.copy(imageFile = v.imageFile?.let(map))
            if (!mapped.isEmpty) put(k, mapped)
        }
    }

    private fun remapTypographyFonts(
        t: StudioTypographyConfig,
        map: (String) -> String?,
    ): StudioTypographyConfig = t.copy(
        globalFontFile = t.globalFontFile?.let(map),
        keyFontFile = t.keyFontFile?.let(map),
        keyLabelFontFile = t.keyLabelFontFile?.let(map),
        candidateFontFile = t.candidateFontFile?.let(map),
        commentFontFile = t.commentFontFile?.let(map),
    )

    private fun sanitizeLeafName(name: String): String? {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || '/' in trimmed || '\\' in trimmed || ".." in trimmed || trimmed == ".") return null
        return trimmed
    }

    private fun writeJsonEntry(zip: ZipOutputStream, entryName: String, content: String) {
        zip.putNextEntry(ZipEntry(entryName))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun writeFileEntry(zip: ZipOutputStream, entryName: String, file: File) {
        zip.putNextEntry(ZipEntry(entryName))
        file.inputStream().use { input -> input.copyTo(zip, bufferSize = 16 * 1024) }
        zip.closeEntry()
    }

    private fun readLimited(input: InputStream, maxSingle: Long, currentTotal: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var readTotal = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            readTotal += n
            require(readTotal <= maxSingle && currentTotal + readTotal <= MAX_TOTAL_BYTES) {
                "皮肤包体积超出安全上限"
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun copyLimited(input: InputStream, dest: File, maxSingle: Long, currentTotal: Long): Long {
        val buf = ByteArray(16 * 1024)
        var readTotal = 0L
        dest.outputStream().use { out ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                readTotal += n
                require(readTotal <= maxSingle && currentTotal + readTotal <= MAX_TOTAL_BYTES) {
                    "皮肤包内单个资源体积超出安全上限"
                }
                out.write(buf, 0, n)
            }
            out.fd.sync()
        }
        return readTotal
    }
}
