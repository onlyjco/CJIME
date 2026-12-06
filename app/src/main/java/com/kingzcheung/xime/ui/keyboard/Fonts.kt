package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Typeface
import android.os.Build
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.kingzcheung.xime.settings.KeyboardFontConfig
import com.kingzcheung.xime.settings.SchemaFontBinding
import com.kingzcheung.xime.settings.StudioFontManager
import java.io.File

/**
 * 字体管理器，管理键盘相关字体的加载、按方案隔离的形码字根字体回退链与缓存。
 *
 * 字体路径查找规则：
 * 1. 绝对路径（以 / 开头）：从应用数据根目录找起，如 /fonts/myfont.ttf
 * 2. rime/ 开头：相对于应用数据根目录，如 rime/fonts/myfont.ttf
 * 3. 其他相对路径（包含 /）：相对于 rime/ 目录，如 fonts/myfont.ttf
 * 4. 仅文件名（不包含 /）：相对于 rime/ 目录查找，如 myfont.ttf
 */
object AppFonts {
    private const val TAG = "AppFonts"
    private const val CHAI_PUA_FONT = "ChaiPUA-0.2.7-snow.ttf"

    private var initialized = false
    private lateinit var assetManager: AssetManager
    private lateinit var filesDir: File
    private lateinit var rimeDir: File

    // 复合回退链字体缓存：切换方案或重组时零磁盘 IO
    private val chainCache = object : LruCache<String, Pair<Typeface, FontFamily>>(16) {}

    // 当前输入源配置（全部保存，统一通过 rebuildEffectiveFonts() 合成生效字体）
    private var globalFontConfig: KeyboardFontConfig = KeyboardFontConfig()
    private var activeSchemaId: String = ""
    private var activeSchemaBinding: SchemaFontBinding? = null
    private var studioKeyFontName: String? = null
    private var studioKeyLabelFontName: String? = null
    private var studioCandidateFontName: String? = null
    private var studioCommentFontName: String? = null
    private var lastAppliedSignature: String = ""

    /** ChaiPUA 字体，用于显示 CJK 扩展区字符（如五笔字根） */
    val chaiPuaTypeface: Typeface by lazy {
        Typeface.createFromAsset(assetManager, CHAI_PUA_FONT)
    }

    /** ChaiPUA FontFamily，用于 Compose Text */
    val chaiPuaFontFamily: FontFamily by lazy {
        FontFamily(Font(CHAI_PUA_FONT, assetManager))
    }

    // ── 最终生效字体缓存 ──
    private var fontRevision by mutableIntStateOf(0)
    private var _keyTypeface: Typeface? = null
    private var _keyLabelTypeface: Typeface? = null
    private var _candidateTypeface: Typeface? = null
    private var _commentTypeface: Typeface? = null

    private var _keyFontFamily: FontFamily? = null
    private var _keyLabelFontFamily: FontFamily? = null
    private var _candidateFontFamily: FontFamily? = null
    private var _commentFontFamily: FontFamily? = null
    private var _keyBoldTypeface: Typeface? = null

    /** 按键主字 Typeface */
    val keyTypeface: Typeface get() = _keyTypeface ?: Typeface.DEFAULT

    /** 按键主字粗体 Typeface（用于编辑键盘方向标签等） */
    val keyFontTypeface: Typeface
        get() {
            val cached = _keyBoldTypeface
            if (cached != null) return cached
            val created = Typeface.create(keyTypeface, Typeface.BOLD)
            _keyBoldTypeface = created
            return created
        }

    /** 字根标签 Typeface */
    val keyLabelTypeface: Typeface get() = _keyLabelTypeface ?: chaiPuaTypeface

    /** 候选项 Typeface */
    val candidateTypeface: Typeface get() = _candidateTypeface ?: Typeface.DEFAULT

    /** 注释 Typeface */
    val commentTypeface: Typeface get() = _commentTypeface ?: Typeface.DEFAULT

    /** 按键主字 FontFamily（读取 fontRevision 以便切方案/换字体后 Compose 立即重组） */
    val keyFontFamily: FontFamily
        get() {
            @Suppress("UNUSED_VARIABLE") val rev = fontRevision
            return _keyFontFamily ?: FontFamily.Default
        }

    /** 字根标签 FontFamily */
    val keyLabelFontFamily: FontFamily
        get() {
            @Suppress("UNUSED_VARIABLE") val rev = fontRevision
            return _keyLabelFontFamily ?: chaiPuaFontFamily
        }

    /** 候选项 FontFamily */
    val candidateFontFamily: FontFamily
        get() {
            @Suppress("UNUSED_VARIABLE") val rev = fontRevision
            return _candidateFontFamily ?: FontFamily.Default
        }

    /** 注释 FontFamily */
    val commentFontFamily: FontFamily
        get() {
            @Suppress("UNUSED_VARIABLE") val rev = fontRevision
            return _commentFontFamily ?: FontFamily.Default
        }

    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        assetManager = context.assets
        filesDir = context.filesDir
        rimeDir = File(filesDir, "rime")
    }

    /** 加载来自 xime.yaml / 全局 xime.custom.yaml 的基础字体配置。 */
    fun loadCustomFonts(config: KeyboardFontConfig) {
        if (!initialized) return
        globalFontConfig = config
        rebuildEffectiveFonts(forceReload = false)
    }

    /**
     * 按当前激活方案切换其所属方案包自带的字体配置与 `rime/fonts/` 字根字体回退链。
     * 内置拼音/双拼/英文等无自定义字体的方案传 null，直接回退零开销默认路径。
     */
    fun setActiveSchemaFonts(schemaId: String, binding: SchemaFontBinding?) {
        if (!initialized) return
        if (schemaId == activeSchemaId && binding == activeSchemaBinding) return
        activeSchemaId = schemaId
        activeSchemaBinding = binding
        rebuildEffectiveFonts(forceReload = false)
    }

    /**
     * 同步视觉工坊自定义字体覆盖层；支持 `studio_fonts/` 与 `rime/fonts/`（`rime:` 前缀）。
     * 即使设置了全局美化字体，仍通过多字体回退链保留当前形码方案的字根 PUA 字体与内置 ChaiPUA。
     */
    fun setStudioFontOverride(
        keyFontFile: String?,
        candidateFontFile: String?,
        commentFontFile: String?,
        keyLabelFontFile: String? = null,
        forceReload: Boolean = false,
    ) {
        if (!initialized) return
        studioKeyFontName = keyFontFile?.trim()?.takeIf { it.isNotEmpty() }
        studioKeyLabelFontName = keyLabelFontFile?.trim()?.takeIf { it.isNotEmpty() }
        studioCandidateFontName = candidateFontFile?.trim()?.takeIf { it.isNotEmpty() }
        studioCommentFontName = commentFontFile?.trim()?.takeIf { it.isNotEmpty() }
        rebuildEffectiveFonts(forceReload = forceReload)
    }

    private fun rebuildEffectiveFonts(forceReload: Boolean) {
        val explicit = activeSchemaBinding?.explicit
        val bundled = activeSchemaBinding?.bundledFonts.orEmpty()
        val sig = buildString {
            append(globalFontConfig.hashCode()).append('|')
            append(activeSchemaId).append('|')
            append(explicit?.keyFont.orEmpty()).append(',')
            append(explicit?.keyLabelFont.orEmpty()).append(',')
            append(explicit?.candidateFont.orEmpty()).append(',')
            append(explicit?.commentFont.orEmpty()).append('|')
            append(bundled.joinToString(",")).append('|')
            append(studioKeyFontName.orEmpty()).append(',')
            append(studioKeyLabelFontName.orEmpty()).append(',')
            append(studioCandidateFontName.orEmpty()).append(',')
            append(studioCommentFontName.orEmpty())
        }
        if (!forceReload && sig == lastAppliedSignature) return
        lastAppliedSignature = sig
        if (forceReload) {
            synchronized(chainCache) { chainCache.evictAll() }
        }

        val bundledFiles = bundled.mapNotNull { resolveExistingRimeFont(it) }

        val keyPrimary = resolveStudioFont(studioKeyFontName)
            ?: resolveExistingRimeFont(explicit?.keyFont)
            ?: resolveExistingRimeFont(globalFontConfig.keyFont)
        val keyLabelPrimary = resolveStudioFont(studioKeyLabelFontName)
            ?: resolveExistingRimeFont(explicit?.keyLabelFont)
            ?: resolveExistingRimeFont(globalFontConfig.keyLabelFont)
        val candPrimary = resolveStudioFont(studioCandidateFontName)
            ?: resolveExistingRimeFont(explicit?.candidateFont)
            ?: resolveExistingRimeFont(globalFontConfig.candidateFont)
        val commentPrimary = resolveStudioFont(studioCommentFontName)
            ?: resolveExistingRimeFont(explicit?.commentFont)
            ?: resolveExistingRimeFont(globalFontConfig.commentFont)

        // 主字槽位（按键 / 候选词）：主字体在前，方案字根字体在后兜底；无主字体且无方案自带字体时保持 null（零开销）。
        val keyPair = buildSlotFont(primary = keyPrimary, fallbacks = bundledFiles, includeChaiPua = false)
        // 字根角标与拆字注释：主字体在前，方案字根字体 + 内置 ChaiPUA 依次兜底，彻底杜绝 PUA 豆腐块。
        val keyLabelPair = buildSlotFont(primary = keyLabelPrimary, fallbacks = bundledFiles, includeChaiPua = true)
        val candPair = buildSlotFont(primary = candPrimary, fallbacks = bundledFiles, includeChaiPua = false)
        val commentPair = buildSlotFont(primary = commentPrimary, fallbacks = bundledFiles, includeChaiPua = true)

        _keyTypeface = keyPair?.first
        _keyFontFamily = keyPair?.second
        _keyLabelTypeface = keyLabelPair?.first
        _keyLabelFontFamily = keyLabelPair?.second
        _candidateTypeface = candPair?.first
        _candidateFontFamily = candPair?.second
        _commentTypeface = commentPair?.first
        _commentFontFamily = commentPair?.second
        _keyBoldTypeface = null
        fontRevision++

        Log.d(
            TAG,
            "Effective fonts updated: schema=$activeSchemaId, key=${keyPrimary?.name}, " +
                "label=${keyLabelPrimary?.name}, cand=${candPrimary?.name}, comment=${commentPrimary?.name}, " +
                "bundled=${bundledFiles.map { it.name }}",
        )
    }

    /**
     * 构造单个槽位的 Typeface + FontFamily。
     * - 若主字体和方案自带字体均为空，直接返回 null（沿用默认 FontFamily.Default / chaiPuaFontFamily，零开销）。
     * - Android 10+ (API 29+) 通过 [Typeface.CustomFallbackBuilder] 串接主字体 -> 方案字根字体 -> ChaiPUA -> 系统默认，
     *   避免 PUA 字根字体缺普通汉字、或美化主字体把形码字根覆盖成豆腐块。
     */
    private fun buildSlotFont(
        primary: File?,
        fallbacks: List<File>,
        includeChaiPua: Boolean,
    ): Pair<Typeface, FontFamily>? {
        val ordered = ArrayList<File>(1 + fallbacks.size)
        val seenPaths = HashSet<String>()
        if (primary != null && seenPaths.add(primary.absolutePath)) ordered.add(primary)
        for (f in fallbacks) {
            if (seenPaths.add(f.absolutePath)) ordered.add(f)
        }
        if (ordered.isEmpty()) return null

        val cacheKey = ordered.joinToString("|") { "${it.absolutePath}:${it.lastModified()}:${it.length()}" } +
            if (includeChaiPua) "|chai" else "|plain"
        synchronized(chainCache) { chainCache.get(cacheKey) }?.let { return it }

        val tf = buildFallbackTypeface(ordered, includeChaiPua) ?: return null
        val pair = tf to FontFamily(tf)
        synchronized(chainCache) { chainCache.put(cacheKey, pair) }
        return pair
    }

    private fun buildFallbackTypeface(orderedFiles: List<File>, includeChaiPua: Boolean): Typeface? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val built = runCatching {
                var builder: Typeface.CustomFallbackBuilder? = null
                for (file in orderedFiles) {
                    val family = runCatching {
                        val f = android.graphics.fonts.Font.Builder(file).build()
                        android.graphics.fonts.FontFamily.Builder(f).build()
                    }.onFailure {
                        Log.w(TAG, "Skip unreadable font in fallback chain: ${file.name}", it)
                    }.getOrNull() ?: continue
                    if (builder == null) {
                        builder = Typeface.CustomFallbackBuilder(family)
                    } else {
                        builder.addCustomFallback(family)
                    }
                }
                if (builder == null) return@runCatching null
                if (includeChaiPua) {
                    runCatching {
                        val chai = android.graphics.fonts.Font.Builder(assetManager, CHAI_PUA_FONT).build()
                        builder.addCustomFallback(android.graphics.fonts.FontFamily.Builder(chai).build())
                    }
                }
                builder.setSystemFallback("sans-serif").build()
            }.onFailure {
                Log.w(TAG, "CustomFallbackBuilder failed, falling back to single font", it)
            }.getOrNull()
            if (built != null) return built
        }
        for (file in orderedFiles) {
            val tf = runCatching { Typeface.createFromFile(file) }.getOrNull()
            if (tf != null) return tf
        }
        return null
    }

    private fun resolveStudioFont(name: String?): File? {
        if (name.isNullOrBlank()) return null
        val trimmed = name.trim()
        if (trimmed.startsWith(StudioFontManager.RIME_FONT_PREFIX)) {
            val rel = trimmed.removePrefix(StudioFontManager.RIME_FONT_PREFIX)
            if (rel.isBlank() || '/' in rel || '\\' in rel || ".." in rel) return null
            return File(File(rimeDir, "fonts"), rel).takeIf { it.isFile }
        }
        if ('/' in trimmed || '\\' in trimmed || ".." in trimmed) return null
        val studioFile = File(File(filesDir, StudioFontManager.DIR_NAME), trimmed)
        if (studioFile.isFile) return studioFile
        return File(File(rimeDir, "fonts"), trimmed).takeIf { it.isFile }
    }

    private fun resolveExistingRimeFont(fontPath: String?): File? {
        if (fontPath.isNullOrBlank()) return null
        val file = resolveFontPath(fontPath.trim())
        if (!file.isFile) {
            Log.w(TAG, "Font file not found: ${file.absolutePath}")
            return null
        }
        return file
    }

    /**
     * 解析字体路径为 File 对象。
     * 支持四种格式：
     * - 绝对路径（以 / 开头）：相对于应用数据根目录，如 /fonts/myfont.ttf → files/fonts/myfont.ttf
     * - rime/ 开头：相对于应用数据根目录，如 rime/fonts/myfont.ttf → files/rime/fonts/myfont.ttf
     * - 其他相对路径（包含 /）：相对于 rime/ 目录，如 fonts/myfont.ttf → files/rime/fonts/myfont.ttf
     * - 仅文件名（不包含 /）：优先在 rime/ 目录查找，若不存在则回退 rime/fonts/ 目录
     */
    private fun resolveFontPath(fontPath: String): File {
        return when {
            fontPath.startsWith("/") -> File(filesDir, fontPath.removePrefix("/"))
            fontPath.startsWith("rime/") -> File(filesDir, fontPath)
            fontPath.contains("/") -> File(rimeDir, fontPath)
            else -> {
                val direct = File(rimeDir, fontPath)
                if (direct.isFile) direct else File(File(rimeDir, "fonts"), fontPath)
            }
        }
    }
}
