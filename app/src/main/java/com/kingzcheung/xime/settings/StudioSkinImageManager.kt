package com.kingzcheung.xime.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 视觉工坊自定义皮肤图片管理器：
 * - 独立存放在 `filesDir/studio_skins/`，不碰主线 `rime/themes/`；
 * - 导入裁剪时统一降采样并编码为 WebP（键盘底图 ≤ 1080×720，普通键 ≤ 240×280，空格 ≤ 560×160），
 *   保留透明通道且大幅控制磁盘与内存开销；
 * - 共享小容量 `LruCache<String, ImageBitmap>`（同图 26 键共用只解码一次，避免重复占内存）。
 */
object StudioSkinImageManager {
    const val DIR_NAME = "studio_skins"

    private val cache = object : LruCache<String, ImageBitmap>(24) {}

    fun skinsDir(context: Context): File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    fun resolveFile(context: Context, fileName: String?): File? {
        val clean = sanitize(fileName) ?: return null
        return File(skinsDir(context), clean).takeIf { it.isFile }
    }

    fun getCached(fileName: String?): ImageBitmap? {
        val clean = sanitize(fileName) ?: return null
        return synchronized(cache) { cache.get(clean) }
    }

    fun loadImageBitmap(context: Context, fileName: String?): ImageBitmap? {
        val clean = sanitize(fileName) ?: return null
        synchronized(cache) { cache.get(clean) }?.let { return it }
        val file = resolveFile(context, clean) ?: return null
        val bmp = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() ?: return null
        val img = bmp.asImageBitmap()
        synchronized(cache) { cache.put(clean, img) }
        return img
    }

    fun clearMemoryCache() {
        synchronized(cache) { cache.evictAll() }
    }

    fun deleteFile(context: Context, fileName: String?) {
        val clean = sanitize(fileName) ?: return
        synchronized(cache) { cache.remove(clean) }
        resolveFile(context, clean)?.delete()
    }

    /**
     * 安全读取相册/文件图片用于编辑器预览：
     * - API 28+ 优先使用与 CustomImageTheme 相同的 ImageDecoder（单次打开 URI，自动处理 EXIF 旋转与 HEIC/WebP/PNG）；
     * - 失败或旧版兜底为单次 readBytes + BitmapFactory.decodeByteArray（避免二次 openInputStream 在部分 ROM 失败）。
     */
    fun decodePreviewBitmap(context: Context, uri: Uri, maxSide: Int = 1440): Result<Bitmap> = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val viaDecoder = runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    val largest = max(info.size.width, info.size.height).coerceAtLeast(1)
                    val ratio = minOf(1f, maxSide.toFloat() / largest.toFloat())
                    decoder.setTargetSize(
                        (info.size.width * ratio).roundToInt().coerceAtLeast(1),
                        (info.size.height * ratio).roundToInt().coerceAtLeast(1),
                    )
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrNull()
            if (viaDecoder != null) return@runCatching viaDecoder
        }

        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("无法读取所选图片")
        require(bytes.isNotEmpty()) { "所选图片内容为空" }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "所选文件不是有效的图片" }
        var sample = 1
        while (max(bounds.outWidth / sample, bounds.outHeight / sample) > maxSide * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: error("图片解码失败")
    }

    /**
     * 按用户在简易编辑器中选定的缩放与偏移，裁剪并输出适配键盘/键帽比例的 WebP 文件。
     *
     * @param scale 用户附加缩放（1.0f 表示恰好铺满目标框，范围 1.0f..3.0f）
     * @param panXFraction 水平偏移占可平移余量的比例（-1f..1f，0 为居中）
     * @param panYFraction 垂直偏移占可平移余量的比例（-1f..1f，0 为居中）
     */
    fun renderAndSaveCropped(
        context: Context,
        source: Bitmap,
        targetWidth: Int,
        targetHeight: Int,
        scale: Float,
        panXFraction: Float,
        panYFraction: Float,
        prefix: String,
        preserveTransparency: Boolean,
    ): Result<String> = runCatching {
        val outW = targetWidth.coerceIn(64, 1280)
        val outH = targetHeight.coerceIn(64, 960)
        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val srcW = source.width.toFloat().coerceAtLeast(1f)
        val srcH = source.height.toFloat().coerceAtLeast(1f)
        // center-crop 基线缩放：确保 scale=1 时完全铺满无白边
        val baseScale = max(outW / srcW, outH / srcH)
        val finalScale = baseScale * scale.coerceIn(1f, 3f)
        val drawW = srcW * finalScale
        val drawH = srcH * finalScale
        val extraX = ((drawW - outW) / 2f).coerceAtLeast(0f)
        val extraY = ((drawH - outH) / 2f).coerceAtLeast(0f)
        val dx = (outW - drawW) / 2f + panXFraction.coerceIn(-1f, 1f) * extraX
        val dy = (outH - drawH) / 2f + panYFraction.coerceIn(-1f, 1f) * extraY
        val matrix = Matrix().apply {
            postScale(finalScale, finalScale)
            postTranslate(dx, dy)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)

        val safePrefix = prefix.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifEmpty { "skin" }
        val fileName = "${safePrefix}_${System.currentTimeMillis()}.webp"
        val dir = skinsDir(context)
        val temp = File(dir, ".tmp_$fileName")
        val dest = File(dir, fileName)
        try {
            temp.outputStream().use { out ->
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    if (preserveTransparency) Bitmap.CompressFormat.WEBP_LOSSLESS
                    else Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                val quality = if (preserveTransparency) 92 else 86
                check(output.compress(format, quality, out)) { "保存皮肤图片失败" }
                out.fd.sync()
            }
            if (dest.exists()) dest.delete()
            check(temp.renameTo(dest)) { "写入皮肤图片失败" }
        } finally {
            output.recycle()
            if (temp.exists()) temp.delete()
        }
        // 立刻刷新缓存，确保返回页面时首帧可见
        loadImageBitmap(context, fileName)
        fileName
    }

    /**
     * 导入键盘装饰贴纸：按原宽高比等比缩放至 maxSide 以内并以无损透明 WebP 保存，完整保留 PNG/WebP 透明通道。
     */
    fun importStickerImage(
        context: Context,
        uri: Uri,
        maxSide: Int = 512,
    ): Result<String> = runCatching {
        val decoded = decodePreviewBitmap(context, uri, maxSide = maxSide).getOrThrow()
        val srcW = decoded.width.coerceAtLeast(1)
        val srcH = decoded.height.coerceAtLeast(1)
        val largest = max(srcW, srcH)
        val ratio = minOf(1f, maxSide.toFloat() / largest.toFloat())
        val outW = (srcW * ratio).roundToInt().coerceAtLeast(1)
        val outH = (srcH * ratio).roundToInt().coerceAtLeast(1)
        val output = if (outW != srcW || outH != srcH) {
            Bitmap.createScaledBitmap(decoded, outW, outH, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }
        val fileName = "sticker_${System.currentTimeMillis()}.webp"
        val dir = skinsDir(context)
        val temp = File(dir, ".tmp_$fileName")
        val dest = File(dir, fileName)
        try {
            temp.outputStream().use { out ->
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSLESS
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                check(output.compress(format, 94, out)) { "保存贴纸图片失败" }
                out.fd.sync()
            }
            if (dest.exists()) dest.delete()
            check(temp.renameTo(dest)) { "写入贴纸图片失败" }
        } finally {
            output.recycle()
            if (temp.exists()) temp.delete()
        }
        loadImageBitmap(context, fileName)
        fileName
    }

    private fun sanitize(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val t = name.trim()
        if (t.contains('/') || t.contains('\\') || t.contains("..")) return null
        return t
    }
}

@Composable
fun rememberStudioSkinImage(fileName: String?): ImageBitmap? {
    val context = LocalContext.current
    var image by remember(fileName) { mutableStateOf(StudioSkinImageManager.getCached(fileName)) }
    LaunchedEffect(fileName) {
        if (fileName.isNullOrBlank()) {
            image = null
            return@LaunchedEffect
        }
        val cached = StudioSkinImageManager.getCached(fileName)
        if (cached != null) {
            image = cached
        } else {
            image = withContext(Dispatchers.IO) {
                StudioSkinImageManager.loadImageBitmap(context, fileName)
            }
        }
    }
    return image
}
