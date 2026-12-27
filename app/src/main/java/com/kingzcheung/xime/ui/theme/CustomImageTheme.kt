package com.kingzcheung.xime.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.kingzcheung.xime.settings.BackgroundConfig
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import java.io.File

/**
 * 「我的图片」：用户自选一张图片做键盘背景。
 *
 * 配色沿用选图时正在用的主题，图片上压一层该主题的底色（与大漠流金同一做法），
 * 按键、候选字与原主题的对比度相近；深浅色、玻璃都按原主题走。
 * 图片转成 JPEG 存在 rime/themes/，备份恢复一并带上；换图用新文件名，键盘按文件名重新解码。
 * 选图后先进调整页（拖动、缩放、吸附边缘），确认才存；摆放存成与键盘尺寸无关的 [ThemeImagePlacement]。
 */
object CustomImageTheme {
    const val ID = "custom_image"
    private const val NAME = "我的图片"
    private const val KEY_SRC = "custom_theme_image_src"
    private const val KEY_SRC_DARK = "custom_theme_image_src_dark"
    private const val KEY_DARK_SEPARATE = "custom_theme_image_dark_separate"
    private const val KEY_BASE = "custom_theme_image_base"
    private const val KEY_PLACEMENT = "custom_theme_image_placement"
    // 最多 1 张主图 + 8 张轮播，备份整体上限为 256 MiB。
    private const val MAX_GIF_BYTES = 24 * 1024 * 1024
    private const val FILE_PREFIX = "custom-keyboard-bg-"
    /** 深色模式专用图：同一前缀，换主图或轮播时不误删。 */
    private const val DARK_PREFIX = FILE_PREFIX + "dark-"
    /** 动态背景的轮播图片：同一前缀（[isCustomImage] 照样认、删除图片时一起删），换主图时留着。 */
    private const val SLIDE_PREFIX = FILE_PREFIX + "slide-"
    /**
     * 遮罩强度，与大漠流金一致。照片纯黑（浅色）或纯白（深色）处压过之后，
     * 按键文字对底仍有 6:1 以上，次要的候选文字约 3.5:1。
     */
    private const val OVERLAY_ALPHA = 0.72f
    /** 用户调过的遮罩（背景图片 › 浅色遮罩／深色遮罩）；没调过按 [OVERLAY_ALPHA]。 */
    private const val KEY_VEIL_LIGHT = "custom_theme_image_veil_light"
    private const val KEY_VEIL_DARK = "custom_theme_image_veil_dark"
    /** 遮罩最高 90%：再高图片几乎看不见，和不用图片一样。 */
    const val MAX_VEIL = 0.9f
    internal const val DEFAULT_VEIL = OVERLAY_ALPHA

    /** 当前沿用的主题；桌面图标配色按它走（[ThemeIconColors.forTheme]）。 */
    @Volatile var baseThemeId: String = SoftBlueTheme.ID
        private set

    private fun themesDir(context: Context) = File(SchemaManager.getRimeDir(context), "themes")

    fun hasImage(context: Context): Boolean = imageSource(context) != null

    /** 这张背景是不是用户自己选的图（按存图的文件名认，允许裸文件名、`themes/…` 和 `rime/themes/…` 等路径）。 */
    fun isCustomImage(background: BackgroundConfig?): Boolean {
        if (background?.type != "image") return false
        val names = listOfNotNull(background.src, background.srcDark)
            .map { it.substringAfterLast('/').substringAfterLast('\\') }
        return names.any { it.startsWith(FILE_PREFIX) }
    }

    /** 已存的主图（themes/…），没有时为 null。 */
    fun imageSource(context: Context): String? {
        val src = SettingsPreferences.getPrefsPublic(context).getString(KEY_SRC, null) ?: return null
        return src.takeIf { File(themesDir(context), src.removePrefix("themes/")).isFile }
    }

    /** 是否开启「深色模式单独使用另一张背景图」（默认关，浅/深共用主图）。 */
    fun isDarkSeparateEnabled(context: Context): Boolean =
        SettingsPreferences.getPrefsPublic(context).getBoolean(KEY_DARK_SEPARATE, false)

    fun setDarkSeparateEnabled(context: Context, enabled: Boolean) {
        SettingsPreferences.getPrefsPublic(context).edit().putBoolean(KEY_DARK_SEPARATE, enabled).apply()
    }

    /** 已存的深色专用背景图（themes/…），未单独设置时为 null。 */
    fun darkImageSource(context: Context): String? {
        val src = SettingsPreferences.getPrefsPublic(context).getString(KEY_SRC_DARK, null) ?: return null
        return src.takeIf { File(themesDir(context), src.removePrefix("themes/")).isFile }
    }

    /** 将 `themes/...` 相对路径解析为本地真实文件。 */
    fun resolveFile(context: Context, src: String?): File? {
        val clean = src?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val leaf = clean.removePrefix("themes/")
        if ('/' in leaf || '\\' in leaf || ".." in leaf) return null
        return File(themesDir(context), leaf).takeIf { it.isFile }
    }

    /** 当前实际生效的自定义背景图文件（仅当主题已启用「我的图片」时返回；供设置预览与贴纸编辑同步显示）。 */
    fun activeDisplayFile(context: Context, isDark: Boolean): File? {
        if (SettingsPreferences.getKeyboardTheme(context) != ID) return null
        val effectiveDark = com.kingzcheung.xime.settings.KeyCustomStyleStore.load(context).effectiveSkinDark(isDark)
        val src = if (effectiveDark && isDarkSeparateEnabled(context)) {
            darkImageSource(context) ?: imageSource(context)
        } else {
            imageSource(context)
        }
        return resolveFile(context, src)
    }

    /** 当前实际生效的自定义背景遮罩（仅当主题已启用「我的图片」时返回）。 */
    fun activeDisplayVeil(context: Context, isDark: Boolean): Float {
        if (SettingsPreferences.getKeyboardTheme(context) != ID) return 0f
        val effectiveDark = com.kingzcheung.xime.settings.KeyCustomStyleStore.load(context).effectiveSkinDark(isDark)
        return veil(context, effectiveDark)
    }

    fun isGifSource(src: String?): Boolean =
        src?.endsWith(".gif", ignoreCase = true) == true

    /** 是否为动图背景（GIF 或动态 WebP）。 */
    fun isAnimatedSource(context: Context, src: String?): Boolean {
        if (src.isNullOrBlank()) return false
        if (src.endsWith(".gif", ignoreCase = true)) return true
        val file = resolveFile(context, src) ?: return false
        return com.kingzcheung.xime.settings.StudioSkinImageManager.detectAnimatedFile(file) != null
    }

    fun activeSlideCount(context: Context): Int =
        slides(context, com.kingzcheung.xime.settings.BackgroundMotionPreferences.read(context).slides).size

    /**
     * iOS 渐变和自身不能做底：它们没有固定的底色可压在图片上。
     * 莫奈取色可以（11-03）：取当下壁纸色做遮罩和键色，换壁纸后由 [KeyboardThemes.refreshDynamicSchemes] 重算。
     */
    private fun usableBase(theme: KeyboardColorScheme) =
        theme.id != ID && theme.id != TransparentGlassTheme.ID

    /** 这套配色能不能垫在图片下面（iOS 渐变没有固定底色，不能）。 */
    fun canUnderlay(theme: KeyboardColorScheme): Boolean = usableBase(theme)

    /**
     * 开着图片时换配色：只换图片下面的配色，图片留着（11-09 用户：图片和配色是两个系统，
     * 原来要先选配色再选图片才记得住）。在主线程调用也可以，只写一项设置。
     */
    fun setBase(context: Context, baseThemeId: String) {
        check(SettingsPreferences.getPrefsPublic(context).edit().putString(KEY_BASE, baseThemeId).commit()) { "无法保存设置" }
    }

    /** 选图时要沿用的主题：当前就是「我的图片」时沿用它原来的底。 */
    fun baseFor(context: Context, currentThemeId: String): String =
        if (currentThemeId == ID) SettingsPreferences.getPrefsPublic(context).getString(KEY_BASE, null) ?: SoftBlueTheme.ID
        else currentThemeId

    /** 图片上压的遮罩（0 不压，越大图片越淡、按键文字越清楚）；浅色、深色各自一份。 */
    fun veil(context: Context, dark: Boolean): Float =
        SettingsPreferences.getPrefsPublic(context).getFloat(if (dark) KEY_VEIL_DARK else KEY_VEIL_LIGHT, OVERLAY_ALPHA)
            .takeIf { it.isFinite() }?.coerceIn(0f, MAX_VEIL) ?: OVERLAY_ALPHA

    fun setVeil(context: Context, dark: Boolean, value: Float) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putFloat(if (dark) KEY_VEIL_DARK else KEY_VEIL_LIGHT, value.coerceIn(0f, MAX_VEIL)).apply()
    }

    /** 已存的摆放；旧版本没有这一项，按原来的居中铺满。 */
    internal fun placement(context: Context): ThemeImagePlacement =
        ThemeImagePlacement.decode(SettingsPreferences.getPrefsPublic(context).getString(KEY_PLACEMENT, null))

    internal fun build(context: Context, themes: List<KeyboardColorScheme>): KeyboardColorScheme? {
        val src = imageSource(context) ?: return null
        val baseId = SettingsPreferences.getPrefsPublic(context).getString(KEY_BASE, null)
        val base = resolveBase(themes, baseId) ?: return null
        baseThemeId = base.id
        val style = com.kingzcheung.xime.settings.KeyCustomStyleStore.load(context)
        val darkSrcRaw = if (isDarkSeparateEnabled(context)) darkImageSource(context) else null
        val veilL = veil(context, false)
        val veilD = veil(context, true)
        return if (style.shareLightDarkSkin) {
            val sharedSrc = if (style.sharedSkinBaseDark) darkSrcRaw ?: src else src
            val sharedVeil = if (style.sharedSkinBaseDark) veilD else veilL
            scheme(base, sharedSrc, sharedSrc, placement(context), sharedVeil, sharedVeil)
        } else {
            scheme(base, src, darkSrcRaw, placement(context), veilL, veilD)
        }
    }

    /** 调整页预览用：[baseId] 的配色加上还没存的 [src] 与 [placement]，遮罩用已存的 [veilLight]/[veilDark]。 */
    internal fun preview(themes: List<KeyboardColorScheme>, baseId: String, src: String, placement: ThemeImagePlacement,
        veilLight: Float = OVERLAY_ALPHA, veilDark: Float = OVERLAY_ALPHA) =
        resolveBase(themes, baseId)?.let { scheme(it, src, null, placement, veilLight, veilDark) }

    /**
     * 调整页预览取键色、字色用的主题 id：预览主题还没存进主题表，按 [ID] 取色会落到全局默认色；
     * 它的键色、字色都抄自沿用的主题，按那个主题取色与存好后的键盘一致。
     */
    internal fun previewColorThemeId(themes: List<KeyboardColorScheme>, baseId: String): String =
        resolveBase(themes, baseId)?.id ?: ID

    private fun resolveBase(themes: List<KeyboardColorScheme>, baseId: String?) =
        themes.firstOrNull { it.id == baseId && usableBase(it) } ?: themes.firstOrNull { it.id == SoftBlueTheme.ID }

    private fun scheme(base: KeyboardColorScheme, src: String, srcDark: String?, placement: ThemeImagePlacement,
        veilLight: Float, veilDark: Float): KeyboardColorScheme {
        fun Color.rgb() = (toArgb() and 0xFFFFFF).toLong()
        return base.copy(
            id = ID, name = NAME,
            // 莫奈取色做底时，「我的图片」本身只是这一刻壁纸色的快照：不能再被当成动态主题按壁纸整体重建
            // （那样会丢掉图片），但取色规则仍按完整主题走。
            isDynamic = false, useThemeColors = base.useThemeColors || base.isDynamic,
            keyboardBackground = BackgroundConfig(type = "image", src = src, srcDark = srcDark, fit = placement.fit,
                zoom = placement.zoom, alignX = placement.alignX, alignY = placement.alignY,
                overlayAlpha = veilLight, overlayAlphaDark = veilDark,
                overlayColor = base.keyboardBgLight.rgb(), overlayColorDark = base.keyboardBgDark.rgb()),
            candidateBarBackground = null,
        )
    }

    /**
     * 读入 [uri]（按 EXIF 摆正、长边缩到 2048），存成新的 JPEG 或保留 GIF，返回它的 themes/… 路径。
     * 还不启用：调整页确认后 [commit]，取消时 [discard]。
     * 在 IO 线程调用；读不出图片时抛异常，原来的图片和设置不变。
     */
    fun importImage(context: Context, uri: Uri): String = importAs(context, uri, FILE_PREFIX)

    /** 导入深色模式专用背景图（与主图独立存储，支持静态图或 GIF）。在 IO 线程调用。 */
    fun importDarkImage(context: Context, uri: Uri): String = importAs(context, uri, DARK_PREFIX)

    private fun importAs(context: Context, uri: Uri, prefix: String): String {
        val dir = themesDir(context).apply { mkdirs() }
        // 相册、文件管理器可能只给 image/*，按文件头识别。GIF 与动态 WebP 一旦转成 Bitmap 就只剩第一帧。
        val animatedFormat = com.kingzcheung.xime.settings.StudioSkinImageManager.detectAnimatedUri(context, uri)
        if (animatedFormat != null) {
            val file = File.createTempFile(prefix, ".${animatedFormat.extension}", dir)
            try {
                context.contentResolver.openInputStream(uri)?.buffered()?.use { input ->
                    file.outputStream().use { out ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= MAX_GIF_BYTES) { "动图文件过大（上限 24 MB）" }
                            out.write(buffer, 0, count)
                        }
                    }
                } ?: error("无法读取所选动图")
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(file.path, bounds)
                require(bounds.outWidth > 0 && bounds.outHeight > 0 &&
                    bounds.outWidth.toLong() * bounds.outHeight <= 2048L * 2048L) { "动图尺寸无效或过大" }
                val probe = android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 }
                requireNotNull(android.graphics.BitmapFactory.decodeFile(file.path, probe)) { "动图读取失败" }.recycle()
                return "themes/${file.name}"
            } catch (e: Exception) {
                file.delete()
                throw e
            }
        }
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val maxSide = maxOf(info.size.width, info.size.height)
            val ratio = minOf(1f, 2048f / maxSide)
            decoder.setTargetSize((info.size.width * ratio).toInt().coerceAtLeast(1), (info.size.height * ratio).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        // 轮播图片一次选好几张，同一毫秒里也不能重名。
        val name = if (prefix == SLIDE_PREFIX) "$prefix${System.currentTimeMillis()}-${(0..99999).random()}.jpg"
            else "$prefix${System.currentTimeMillis()}.jpg"
        val target = File(dir, name)
        try {
            target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) { "无法保存图片" } }
        } catch (e: Exception) {
            target.delete()
            throw e
        } finally {
            bitmap.recycle()
        }
        return "themes/$name"
    }

    /** 启用 [src] 和它的摆放，记下沿用的主题，删掉其他旧主图（保留轮播与深色专用图）。在 IO 线程调用。 */
    internal fun commit(context: Context, src: String, baseThemeId: String, placement: ThemeImagePlacement) {
        check(SettingsPreferences.getPrefsPublic(context).edit()
            .putString(KEY_SRC, src).putString(KEY_BASE, baseThemeId)
            .putString(KEY_PLACEMENT, placement.encode()).commit()) { "无法保存设置" }
        val keep = src.removePrefix("themes/")
        themesDir(context).listFiles()?.filter {
            it.name.startsWith(FILE_PREFIX) &&
                !it.name.startsWith(SLIDE_PREFIX) &&
                !it.name.startsWith(DARK_PREFIX) &&
                it.name != keep
        }?.forEach { it.delete() }
    }

    /** 启用深色模式专用背景图 [src]，删掉旧的深色专用图（保留主图与轮播图）。在 IO 线程调用。 */
    internal fun commitDark(context: Context, src: String) {
        check(SettingsPreferences.getPrefsPublic(context).edit()
            .putString(KEY_SRC_DARK, src)
            .putBoolean(KEY_DARK_SEPARATE, true)
            .commit()) { "无法保存设置" }
        val keep = src.removePrefix("themes/")
        themesDir(context).listFiles()?.filter { it.name.startsWith(DARK_PREFIX) && it.name != keep }
            ?.forEach { it.delete() }
    }

    /** 清除深色模式专用背景图（主图与轮播不动）。在 IO 线程调用。 */
    fun clearDarkImage(context: Context) {
        SettingsPreferences.getPrefsPublic(context).edit().remove(KEY_SRC_DARK).apply()
        themesDir(context).listFiles()?.filter { it.name.startsWith(DARK_PREFIX) }?.forEach { it.delete() }
    }

    /** 从皮肤包/本地保存槽位还原统一背景图配置，并写入主题目录。在 IO 线程调用。
     *  [slideEntries] 为 null 时保留现有轮播图（兼容旧版皮肤包）；非 null 时按顺序整体替换（空列表表示清空）。 */
    internal fun restoreFromPackage(
        context: Context,
        mainImageFile: File?,
        darkImageFile: File?,
        darkSeparateEnabled: Boolean,
        placementEncoded: String?,
        veilLight: Float?,
        veilDark: Float?,
        baseThemeId: String?,
        slideEntries: List<Pair<File, String?>>? = null,
    ): Boolean {
        if (mainImageFile == null || !mainImageFile.isFile) return false
        val dir = themesDir(context).apply { mkdirs() }
        val stamp = System.currentTimeMillis()
        val mainExt = mainImageFile.extension.lowercase().takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") } ?: "jpg"
        val mainName = "${FILE_PREFIX}${stamp}.$mainExt"
        val mainDest = File(dir, mainName)
        mainImageFile.copyTo(mainDest, overwrite = true)

        var darkSrc: String? = null
        if (darkImageFile != null && darkImageFile.isFile) {
            val darkExt = darkImageFile.extension.lowercase().takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") } ?: "jpg"
            val darkName = "${DARK_PREFIX}${stamp}.$darkExt"
            val darkDest = File(dir, darkName)
            darkImageFile.copyTo(darkDest, overwrite = true)
            darkSrc = "themes/$darkName"
        }

        val restoredSlideSrcs = mutableListOf<String>()
        val restoredSlidePlacements = linkedMapOf<String, ThemeImagePlacement>()
        val keepSlides = linkedSetOf<String>()
        if (slideEntries != null) {
            slideEntries.take(com.kingzcheung.xime.settings.BackgroundMotionPreferences.MAX_SLIDES)
                .forEachIndexed { index, (slideFile, placementRaw) ->
                    if (!slideFile.isFile) return@forEachIndexed
                    val slideExt = slideFile.extension.lowercase().takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") } ?: "jpg"
                    val slideName = "${SLIDE_PREFIX}${stamp}-${index}.$slideExt"
                    val slideDest = File(dir, slideName)
                    slideFile.copyTo(slideDest, overwrite = true)
                    val slideSrc = "themes/$slideName"
                    restoredSlideSrcs.add(slideSrc)
                    keepSlides.add(slideName)
                    if (!placementRaw.isNullOrBlank()) {
                        val decoded = ThemeImagePlacement.decode(placementRaw)
                        if (decoded != ThemeImagePlacement.DEFAULT) {
                            restoredSlidePlacements[slideSrc] = decoded
                        }
                    }
                }
        }

        val prefs = SettingsPreferences.getPrefsPublic(context)
        val resolvedBase = baseThemeId?.takeIf { it.isNotBlank() && it != ID }
            ?: prefs.getString(KEY_BASE, null)
            ?: SoftBlueTheme.ID
        val editor = prefs.edit()
            .putString(KEY_SRC, "themes/$mainName")
            .putString(KEY_BASE, resolvedBase)
            .putString(KEY_PLACEMENT, ThemeImagePlacement.decode(placementEncoded).encode())
            .putBoolean(KEY_DARK_SEPARATE, darkSeparateEnabled && darkSrc != null)
        if (darkSrc != null) editor.putString(KEY_SRC_DARK, darkSrc) else editor.remove(KEY_SRC_DARK)
        veilLight?.takeIf { it.isFinite() }?.let { editor.putFloat(KEY_VEIL_LIGHT, it.coerceIn(0f, MAX_VEIL)) }
        veilDark?.takeIf { it.isFinite() }?.let { editor.putFloat(KEY_VEIL_DARK, it.coerceIn(0f, MAX_VEIL)) }
        if (slideEntries != null) {
            val motion = com.kingzcheung.xime.settings.BackgroundMotionPreferences
            if (restoredSlideSrcs.isEmpty()) {
                editor.remove(motion.KEY_SLIDES)
                editor.remove(motion.KEY_SLIDE_PLACEMENTS)
            } else {
                editor.putString(motion.KEY_SLIDES, motion.encodeSlides(restoredSlideSrcs))
                if (restoredSlidePlacements.isEmpty()) {
                    editor.remove(motion.KEY_SLIDE_PLACEMENTS)
                } else {
                    editor.putString(motion.KEY_SLIDE_PLACEMENTS, motion.encodePlacements(restoredSlidePlacements))
                }
            }
        }
        check(editor.commit()) { "无法保存背景图设置" }

        val keepMain = mainName
        val keepDark = darkSrc?.removePrefix("themes/")
        dir.listFiles()?.forEach { f ->
            if (!f.name.startsWith(FILE_PREFIX)) return@forEach
            if (f.name.startsWith(SLIDE_PREFIX)) {
                if (slideEntries != null && f.name !in keepSlides) f.delete()
                return@forEach
            }
            if (f.name == keepMain || f.name == keepDark) return@forEach
            f.delete()
        }
        return true
    }

    /** 皮肤包导入事务前像：备份统一背景图偏好与背景文件（可选含轮播图，记录精确字节长度），供失败时无损回滚。 */
    internal data class RollbackSnapshot(
        val src: String?,
        val srcDark: String?,
        val base: String?,
        val placement: String?,
        val darkSeparate: Boolean,
        val hasVeilLight: Boolean,
        val veilLight: Float,
        val hasVeilDark: Boolean,
        val veilDark: Float,
        val includesSlides: Boolean,
        val hasSlides: Boolean,
        val slides: String?,
        val hasSlidePlacements: Boolean,
        val slidePlacements: String?,
        val backupDir: File,
        val backedUpFiles: Map<String, Long>,
    ) {
        fun cleanup() {
            runCatching { backupDir.deleteRecursively() }
        }
    }

    /** 严格备份自定义背景图；[includeSlides] 为 true 时一并备份轮播图与摆放偏好。任一文件复制或校验失败立即抛错并清理临时目录。 */
    internal fun captureRollbackSnapshot(context: Context, includeSlides: Boolean = false): RollbackSnapshot {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val motion = com.kingzcheung.xime.settings.BackgroundMotionPreferences
        val backupDir = File(context.cacheDir, "custom_bg_rollback_${System.nanoTime()}").apply { mkdirs() }
        val backedUp = linkedMapOf<String, Long>()
        try {
            themesDir(context).listFiles()?.forEach { f ->
                val isSlide = f.name.startsWith(SLIDE_PREFIX)
                if (f.isFile && f.name.startsWith(FILE_PREFIX) && (includeSlides || !isSlide)) {
                    val expectedLen = f.length()
                    val dest = File(backupDir, f.name)
                    f.copyTo(dest, overwrite = true)
                    if (!dest.isFile || dest.length() != expectedLen) {
                        throw java.io.IOException("自定义背景图备份不完整：${f.name}")
                    }
                    backedUp[f.name] = expectedLen
                }
            }
        } catch (t: Throwable) {
            runCatching { backupDir.deleteRecursively() }
            throw t
        }
        return RollbackSnapshot(
            src = prefs.getString(KEY_SRC, null),
            srcDark = prefs.getString(KEY_SRC_DARK, null),
            base = prefs.getString(KEY_BASE, null),
            placement = prefs.getString(KEY_PLACEMENT, null),
            darkSeparate = prefs.getBoolean(KEY_DARK_SEPARATE, false),
            hasVeilLight = prefs.contains(KEY_VEIL_LIGHT),
            veilLight = prefs.getFloat(KEY_VEIL_LIGHT, 0f),
            hasVeilDark = prefs.contains(KEY_VEIL_DARK),
            veilDark = prefs.getFloat(KEY_VEIL_DARK, 0f),
            includesSlides = includeSlides,
            hasSlides = prefs.contains(motion.KEY_SLIDES),
            slides = prefs.getString(motion.KEY_SLIDES, null),
            hasSlidePlacements = prefs.contains(motion.KEY_SLIDE_PLACEMENTS),
            slidePlacements = prefs.getString(motion.KEY_SLIDE_PLACEMENTS, null),
            backupDir = backupDir,
            backedUpFiles = backedUp,
        )
    }

    /** 先校验备份完整性并全部写回验证，再清理本次导入多出的新背景图，绝不先删原图造成永久丢失。 */
    internal fun restoreRollbackSnapshot(context: Context, snapshot: RollbackSnapshot) {
        val dir = themesDir(context).apply { mkdirs() }
        // 1. 先核实备份目录内所有原图完好
        for ((name, expectedLen) in snapshot.backedUpFiles) {
            val src = File(snapshot.backupDir, name)
            check(src.isFile && src.length() == expectedLen) { "背景图备份缺失或损坏：$name" }
        }
        // 2. 先恢复全部原图到目标目录并逐个核对长度（不先删除原图）
        for ((name, expectedLen) in snapshot.backedUpFiles) {
            val src = File(snapshot.backupDir, name)
            val dest = File(dir, name)
            if (!dest.isFile || dest.length() != expectedLen) {
                val tmp = File(dir, "$name.restore.tmp")
                src.copyTo(tmp, overwrite = true)
                check(tmp.isFile && tmp.length() == expectedLen) { "背景图恢复写入不完整：$name" }
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                check(dest.isFile && dest.length() == expectedLen) { "背景图恢复校验失败：$name" }
            }
        }
        // 3. 原图全部核对完好后，再恢复偏好并删除不属于原集合的新背景图
        val motion = com.kingzcheung.xime.settings.BackgroundMotionPreferences
        val editor = SettingsPreferences.getPrefsPublic(context).edit()
        if (snapshot.src != null) editor.putString(KEY_SRC, snapshot.src) else editor.remove(KEY_SRC)
        if (snapshot.srcDark != null) editor.putString(KEY_SRC_DARK, snapshot.srcDark) else editor.remove(KEY_SRC_DARK)
        if (snapshot.base != null) editor.putString(KEY_BASE, snapshot.base) else editor.remove(KEY_BASE)
        if (snapshot.placement != null) editor.putString(KEY_PLACEMENT, snapshot.placement) else editor.remove(KEY_PLACEMENT)
        editor.putBoolean(KEY_DARK_SEPARATE, snapshot.darkSeparate)
        if (snapshot.hasVeilLight) editor.putFloat(KEY_VEIL_LIGHT, snapshot.veilLight) else editor.remove(KEY_VEIL_LIGHT)
        if (snapshot.hasVeilDark) editor.putFloat(KEY_VEIL_DARK, snapshot.veilDark) else editor.remove(KEY_VEIL_DARK)
        if (snapshot.includesSlides) {
            if (snapshot.hasSlides && snapshot.slides != null) editor.putString(motion.KEY_SLIDES, snapshot.slides)
            else editor.remove(motion.KEY_SLIDES)
            if (snapshot.hasSlidePlacements && snapshot.slidePlacements != null) editor.putString(motion.KEY_SLIDE_PLACEMENTS, snapshot.slidePlacements)
            else editor.remove(motion.KEY_SLIDE_PLACEMENTS)
        }
        check(editor.commit()) { "无法回滚背景图偏好" }

        dir.listFiles()?.forEach { f ->
            val isSlide = f.name.startsWith(SLIDE_PREFIX)
            if (f.isFile && f.name.startsWith(FILE_PREFIX) && (snapshot.includesSlides || !isSlide) &&
                f.name !in snapshot.backedUpFiles) {
                runCatching { f.delete() }
            }
        }
    }

    /** 当前有效的轮播图片及其摆放（按顺序，缺文件的跳过）。 */
    internal fun slideEntries(context: Context): List<Pair<File, String?>> {
        val motion = com.kingzcheung.xime.settings.BackgroundMotionPreferences.read(context)
        return slides(context, motion.slides).mapNotNull { src ->
            val file = resolveFile(context, src) ?: return@mapNotNull null
            file to motion.slidePlacements[src]
        }
    }

    /** 这张轮播图片调过的摆放；没调过是铺满居中。 */
    internal fun slidePlacement(context: Context, src: String): ThemeImagePlacement =
        ThemeImagePlacement.decode(com.kingzcheung.xime.settings.BackgroundMotionPreferences.read(context).slidePlacements[src])

    /** 还在的轮播图片（themes/…）；文件没了的跳过。 */
    fun slides(context: Context, stored: List<String>): List<String> =
        stored.filter { it.removePrefix("themes/").startsWith(SLIDE_PREFIX) && File(themesDir(context), it.removePrefix("themes/")).isFile }

    /**
     * 加几张轮播图片（按 EXIF 摆正、长边缩到 2048，和主图同样存成 JPEG），连同已有的最多 [BackgroundMotionPreferences.MAX_SLIDES] 张。
     * 读不出的图片跳过；返回加进去的张数。在 IO 线程调用。
     */
    fun addSlides(context: Context, uris: List<Uri>): Int {
        val existing = slides(context, com.kingzcheung.xime.settings.BackgroundMotionPreferences.read(context).slides)
        val room = (com.kingzcheung.xime.settings.BackgroundMotionPreferences.MAX_SLIDES - existing.size).coerceAtLeast(0)
        val added = uris.take(room).mapNotNull { uri ->
            runCatching { importAs(context, uri, SLIDE_PREFIX) }
                .onFailure { com.kingzcheung.xime.util.FileLogger.e("Appearance", "Slide image failed", it) }.getOrNull()
        }
        if (added.isNotEmpty()) com.kingzcheung.xime.settings.BackgroundMotionPreferences.setSlides(context, existing + added)
        return added.size
    }

    /**
     * 去掉第一张（主图）而后面还有图：下一张顶上来做主图，按铺满居中摆放（和它轮播时显示的一样），
     * 其余的顺序不变；沿用的配色不变。没有别的图时什么也不做，返回 false（整个删掉走 [delete]）。在 IO 线程调用。
     */
    fun promoteNextSlide(context: Context): Boolean {
        val motion = com.kingzcheung.xime.settings.BackgroundMotionPreferences
        val stored = motion.read(context).slides
        val next = slides(context, stored).firstOrNull() ?: return false
        val dir = themesDir(context)
        // 改成主图的文件名：之后再换主图时 [commit] 会把它当旧主图删掉，不会留成没人管的轮播文件。
        val extension = when {
            next.endsWith(".gif", ignoreCase = true) -> "gif"
            next.endsWith(".webp", ignoreCase = true) -> "webp"
            else -> "jpg"
        }
        val name = "$FILE_PREFIX${System.currentTimeMillis()}-${(0..99999).random()}.$extension"
        check(File(dir, next.removePrefix("themes/")).renameTo(File(dir, name))) { "无法保存图片" }
        val base = SettingsPreferences.getPrefsPublic(context).getString(KEY_BASE, null) ?: SoftBlueTheme.ID
        // 这张调过摆放就照它调的，没调过铺满居中：顶上来以后和它轮播时看起来一样。
        val placement = ThemeImagePlacement.decode(motion.read(context).slidePlacements[next])
        commit(context, "themes/$name", base, placement)
        motion.setSlides(context, stored.filter { it != next })
        motion.forgetSlidePlacements(context, listOf(next))
        return true
    }

    /** 清空轮播图片（主图不动）。在 IO 线程调用。 */
    fun clearSlides(context: Context) {
        com.kingzcheung.xime.settings.BackgroundMotionPreferences.setSlides(context, emptyList())
        com.kingzcheung.xime.settings.BackgroundMotionPreferences.forgetSlidePlacements(context)
        themesDir(context).listFiles()?.filter { it.name.startsWith(SLIDE_PREFIX) }?.forEach { it.delete() }
    }

    /** 去掉一张轮播图片，文件一起删；其余的顺序不变。在 IO 线程调用。 */
    fun removeSlide(context: Context, src: String) {
        val prefs = com.kingzcheung.xime.settings.BackgroundMotionPreferences
        prefs.setSlides(context, prefs.read(context).slides.filter { it != src })
        prefs.forgetSlidePlacements(context, listOf(src))
        File(themesDir(context), src.removePrefix("themes/")).takeIf { it.name.startsWith(SLIDE_PREFIX) }?.delete()
    }

    /**
     * 设置页的小图：主图或轮播图（themes/…）按 [maxPx] 降采样读入，不整张解码。
     * 文件没了或读不出时 null。在 IO 线程调用。
     */
    fun thumbnail(context: Context, src: String, maxPx: Int): Bitmap? {
        val file = File(themesDir(context), src.removePrefix("themes/"))
        if (!file.name.startsWith(FILE_PREFIX) || !file.isFile) return null
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx.coerceAtLeast(1)) sample *= 2
        return android.graphics.BitmapFactory.decodeFile(file.path,
            android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** 调整页取消：删掉刚导入、没启用的图片；已在用的主图与深色图不动。 */
    fun discard(context: Context, src: String) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        if (src == prefs.getString(KEY_SRC, null) || src == prefs.getString(KEY_SRC_DARK, null)) return
        File(themesDir(context), src.removePrefix("themes/")).takeIf { it.name.startsWith(FILE_PREFIX) }?.delete()
    }

    /**
     * 删除「我的图片」：清掉设置和图片文件，主题列表里不再有它。
     * 返回原来沿用的主题，正在用「我的图片」时换回它。在 IO 线程调用。
     */
    fun delete(context: Context): String {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val base = prefs.getString(KEY_BASE, null) ?: SoftBlueTheme.ID
        check(prefs.edit().remove(KEY_SRC).remove(KEY_SRC_DARK).remove(KEY_DARK_SEPARATE)
            .remove(KEY_BASE).remove(KEY_PLACEMENT)
            .remove(com.kingzcheung.xime.settings.BackgroundMotionPreferences.KEY_SLIDES)
            .remove(com.kingzcheung.xime.settings.BackgroundMotionPreferences.KEY_SLIDE_PLACEMENTS).commit()) { "无法保存设置" }
        themesDir(context).listFiles()?.filter { it.name.startsWith(FILE_PREFIX) }?.forEach { it.delete() }
        return base
    }
}
