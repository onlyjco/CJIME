package com.kingzcheung.xime.settings

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.Locale

data class ImportedStudioFont(
    val fileName: String,
    val displayName: String,
    val sizeBytes: Long,
    val isRimeFont: Boolean = false,
) {
    val formattedSize: String
        get() = when {
            sizeBytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", sizeBytes / (1024.0 * 1024.0))
            sizeBytes >= 1024L -> String.format(Locale.US, "%.0f KB", sizeBytes / 1024.0)
            else -> "$sizeBytes B"
        }
}

/**
 * 视觉工坊自定义字体管理器：
 * - 统一存放在私有目录 `filesDir/studio_fonts/`，与主线 `rime/fonts/` 隔离；
 * - 导入前使用 `Typeface.createFromFile` 校验有效性，拒绝损坏或非字体文件；
 * - 仅允许单段安全文件名，防止路径穿越。
 */
object StudioFontManager {
    const val DIR_NAME = "studio_fonts"
    /** 指向 `rime/fonts/` 下 Rime 方案字体的前缀（形码字根字体等无需重复拷贝即可直接选用）。 */
    const val RIME_FONT_PREFIX = "rime:"
    private const val MAX_FONT_BYTES = 64L * 1024L * 1024L // 64 MB 合理上限

    fun fontsDir(context: Context): File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    fun rimeFontsDir(context: Context): File = File(SchemaManager.getRimeDir(context), "fonts")

    fun resolveFile(context: Context, fileName: String?): File? {
        if (fileName.isNullOrBlank()) return null
        val trimmed = fileName.trim()
        if (trimmed.startsWith(RIME_FONT_PREFIX)) {
            val clean = sanitizeStoredName(trimmed.removePrefix(RIME_FONT_PREFIX)) ?: return null
            return File(rimeFontsDir(context), clean).takeIf { it.isFile }
        }
        val clean = sanitizeStoredName(trimmed) ?: return null
        val studioFile = File(fontsDir(context), clean)
        if (studioFile.isFile) return studioFile
        return File(rimeFontsDir(context), clean).takeIf { it.isFile }
    }

    fun listFonts(context: Context): List<ImportedStudioFont> {
        val studioFiles = fontsDir(context).listFiles()?.filter { it.isFile && isSupportedFontExt(it.name) }.orEmpty()
            .sortedBy { it.name.lowercase(Locale.ROOT) }
            .map { file ->
                ImportedStudioFont(
                    fileName = file.name,
                    displayName = file.name.substringBeforeLast('.'),
                    sizeBytes = file.length(),
                    isRimeFont = false,
                )
            }
        val rimeDir = rimeFontsDir(context)
        val rimeFiles = if (rimeDir.isDirectory) {
            rimeDir.listFiles()?.filter { it.isFile && isSupportedFontExt(it.name) }.orEmpty()
                .sortedBy { it.name.lowercase(Locale.ROOT) }
                .map { file ->
                    ImportedStudioFont(
                        fileName = "$RIME_FONT_PREFIX${file.name}",
                        displayName = file.name.substringBeforeLast('.'),
                        sizeBytes = file.length(),
                        isRimeFont = true,
                    )
                }
        } else emptyList()
        return studioFiles + rimeFiles
    }

    /**
     * 从系统文件选择器 Uri 导入 `.ttf` / `.otf` 字体文件并验证可读性。
     */
    fun importFont(context: Context, uri: Uri): Result<ImportedStudioFont> = runCatching {
        val rawName = queryDisplayName(context, uri) ?: "custom_font.ttf"
        val ext = rawName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        require(ext == "ttf" || ext == "otf" || ext == "ttc") { "仅支持 .ttf / .otf / .ttc 字体文件" }
        val base = rawName.substringBeforeLast('.')
            .replace(Regex("[^\\p{L}\\p{N}_\\- ]"), "_")
            .trim()
            .ifEmpty { "font_${System.currentTimeMillis()}" }
            .take(48)
        val targetName = "$base.$ext"
        val dir = fontsDir(context)
        val tempFile = File(dir, ".import_${System.nanoTime()}.$ext")
        try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("无法读取所选文件")
            var total = 0L
            stream.use { input ->
                tempFile.outputStream().use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_FONT_BYTES) error("字体文件超过 64 MB 上限")
                        output.write(buf, 0, n)
                    }
                    output.fd.sync()
                }
            }
            require(total >= 128L) { "字体文件内容为空或已损坏" }
            // 实际解析验证是否为有效字体
            val tf = Typeface.createFromFile(tempFile)
            require(tf != null) { "无法解析该字体文件" }

            val dest = File(dir, targetName)
            if (dest.exists()) dest.delete()
            check(tempFile.renameTo(dest)) { "保存字体文件失败" }
            ImportedStudioFont(
                fileName = dest.name,
                displayName = dest.name.substringBeforeLast('.'),
                sizeBytes = dest.length(),
            )
        } finally {
            if (tempFile.exists()) tempFile.delete()
        }
    }

    fun deleteFont(context: Context, fileName: String): Boolean {
        if (fileName.startsWith(RIME_FONT_PREFIX)) return false
        val file = resolveFile(context, fileName) ?: return false
        return file.delete()
    }

    private fun isSupportedFontExt(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".ttf") || lower.endsWith(".otf") || lower.endsWith(".ttc")
    }

    private fun sanitizeStoredName(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val trimmed = name.trim()
        if (trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains("..")) return null
        return trimmed
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}
