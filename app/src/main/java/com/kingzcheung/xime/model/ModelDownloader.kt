package com.kingzcheung.xime.model

import android.content.Context
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** GitHub's immutable release-asset endpoint otherwise returns JSON rather than model bytes. */
internal fun modelDownloadRequest(url: String): Request.Builder {
    val builder = Request.Builder().url(url)
    val parsed = builder.build().url
    if (parsed.host == "api.github.com" &&
        Regex("/repos/[^/]+/[^/]+/releases/assets/[0-9]+").matches(parsed.encodedPath)) {
        builder.header("Accept", "application/octet-stream")
    }
    return builder
}

/** 把下载/安装失败换成用户看得懂、知道下一步做什么的一句话。 */
internal fun modelFailureText(error: Throwable): String {
    val chain = generateSequence(error) { it.cause }.take(8).toList()
    val text = chain.mapNotNull { it.message }.joinToString(" ")
    return when {
        chain.any { it is java.net.UnknownHostException || it is java.net.ConnectException ||
            it is java.net.SocketTimeoutException || it is javax.net.ssl.SSLException } ->
            "连不上下载服务器，请检查网络后点重试"
        "ENOSPC" in text || "No space left" in text -> "存储空间不够，清理一些空间后点重试"
        // 这条的 cause 是旧文件的校验失败，要先于“不完整”判断。
        "保留已有不同版本" in text -> "输入法目录里已有一份同名的自定义文件，为免覆盖没有安装；移走它后点重试"
        "校验失败" in text || "不完整" in text -> "下载的文件不完整，请点重试重新下载"
        else -> "下载失败：${chain.firstNotNullOfOrNull { it.message } ?: "未知原因"}。可点重试"
    }
}

private const val PROGRESS_EMIT_INTERVAL_MS = 150L
private val SHA256_HEX = Regex("^[0-9a-fA-F]{64}$")

/** 计算多文件下载的真实字节进度（钳制到 0f..1f）。 */
internal fun computeModelByteProgress(
    completedBytes: Long,
    currentFileBytes: Long,
    totalModelBytes: Long,
): Triple<Float, Long, Long> {
    val done = (completedBytes.coerceAtLeast(0L) + currentFileBytes.coerceAtLeast(0L))
    if (totalModelBytes <= 0L) return Triple(0f, done, -1L)
    val clamped = done.coerceAtMost(totalModelBytes)
    return Triple((clamped.toFloat() / totalModelBytes.toFloat()).coerceIn(0f, 1f), clamped, totalModelBytes)
}

private fun linkOrCopyFile(source: File, target: File): Boolean {
    target.parentFile?.mkdirs()
    val tmp = File(target.parentFile, ".tmp-${UUID.randomUUID()}")
    val linked = runCatching {
        java.nio.file.Files.createLink(tmp.toPath(), source.toPath())
        true
    }.getOrDefault(false)
    if (!linked) {
        runCatching { source.copyTo(tmp, overwrite = true) }.onFailure {
            tmp.delete()
            return false
        }
    }
    if (tmp.renameTo(target)) return true
    if (target.delete() && tmp.renameTo(target)) return true
    tmp.delete()
    return false
}

/** 将已通过 SHA-256 校验的文件原子放入 .verified 缓存，避免后续小文件失败导致大文件重下。 */
internal fun persistVerifiedModelFile(source: File, cacheFile: File, expectedSha256: String): Boolean {
    if (!SHA256_HEX.matches(expectedSha256) || !source.isFile || source.length() == 0L) return false
    if (cacheFile.isFile && cacheFile.length() == source.length() &&
        runCatching { verifyModelDigest(cacheFile, expectedSha256) }.isSuccess) {
        return true
    }
    return linkOrCopyFile(source, cacheFile)
}

/** 校验并复用指定路径的完整已验证文件（硬链接优先，失败则复制）。 */
internal fun reuseVerifiedAbsoluteFile(existing: File, file: ModelFile, target: File): Boolean {
    if (!SHA256_HEX.matches(file.sha256) || !existing.isFile || existing.length() == 0L) return false
    if (file.sizeBytes > 0 && existing.length() != file.sizeBytes) return false
    if (runCatching { verifyModelDigest(existing, file.sha256) }.isFailure) return false
    return linkOrCopyFile(existing, target)
}

/** 本地存储类不可恢复错误（空间不足、只读文件系统等），不应切线路或反复联网重下。 */
internal fun isNonRetryableLocalError(error: Throwable): Boolean {
    val text = generateSequence(error) { it.cause }.take(8).mapNotNull { it.message }.joinToString(" ")
    return "ENOSPC" in text || "No space left" in text || "EDQUOT" in text || "EROFS" in text || "Disk full" in text
}

private class DownloadPausedByPolicyException : IOException("Download paused by network policy")

/** 这条线路明显太慢，还有没试过的线路时先换过去（见 [SlowRouteGuard]）。 */
internal class SlowRouteException(message: String) : IOException(message)

/**
 * 下载头 [WINDOW_MS] 毫秒的平均速度低于 [MIN_BYTES_PER_SECOND] 时判为慢线路。
 * 只看大文件（小文件慢几秒无所谓）；只在 [enabled]（后面还有没试过的线路）时生效，最后一条线路照常下完。
 */
internal class SlowRouteGuard(
    private val enabled: Boolean,
    private val totalBytes: Long,
    private val startMs: Long,
) {
    private var checked = false

    /** 返回 true 表示该放弃这条线路。 */
    fun isSlow(downloadedBytes: Long, nowMs: Long): Boolean {
        if (!enabled || checked || totalBytes in 0 until MIN_FILE_BYTES) return false
        val elapsed = nowMs - startMs
        if (elapsed < WINDOW_MS) return false
        checked = true
        return downloadedBytes * 1000 < MIN_BYTES_PER_SECOND * elapsed
    }

    companion object {
        const val WINDOW_MS = 15_000L
        /** 150 KB/s：200 多 MB 的语音模型按这个速度要二十多分钟。 */
        const val MIN_BYTES_PER_SECOND = 150L * 1024
        const val MIN_FILE_BYTES = 8L * 1024 * 1024
    }
}

object ModelDownloader {

    private const val TAG = "ModelDownloader"
    private const val CONNECT_TIMEOUT = 30L
    private const val READ_TIMEOUT = 300L
    private const val MAX_RETRIES = 3

    private val client = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun downloadModel(
        context: Context,
        modelInfo: ModelInfo,
        onProgress: (ModelDownloadState) -> Unit,
        version: ModelVersion? = null,
        install: (File, File) -> Boolean = { staging, destination -> installDownloadedModel(staging, destination); true },
        shouldContinue: () -> Boolean = { true },
    ) = withContext(Dispatchers.IO) {
        FileLogger.i(TAG, "Starting download: ${modelInfo.id}")

        val target = version ?: modelInfo.resolvedVersion()
        if (target == null) {
            onProgress(ModelDownloadState.Error("模型没有可用版本"))
            return@withContext
        }

        val storageDir = getStorageDir(context, modelInfo)
        // 暂存在数据目录里：缓存目录里写出的文件挪进模型目录后，系统仍按缓存统计它，模型会被算成几百 MB 的“缓存”。
        val staging = File(ModelStorage.getModelsRoot(context), ".download-${modelInfo.id}-${UUID.randomUUID()}").apply { mkdirs() }

        try {
            if (!shouldContinue()) throw DownloadPausedByPolicyException()
            val cacheDir = verifiedModelDir(context, modelInfo.id)
            if (target.archiveUrl != null) {
                downloadAndExtractArchive(
                    context = context,
                    modelId = modelInfo.id,
                    archiveUrls = DownloadMirrors.candidates(context, target.archiveUrl, target.archiveMirrors),
                    targetDir = staging,
                    onProgress = onProgress,
                    sha256 = target.sha256,
                    verifiedDir = cacheDir,
                    shouldContinue = shouldContinue,
                )
            } else {
                downloadFiles(
                    context = context,
                    files = target.files,
                    targetDir = staging,
                    onProgress = onProgress,
                    existingDir = storageDir,
                    verifiedDir = cacheDir,
                    shouldContinue = shouldContinue,
                )
            }
            validateDownloadedModel(staging, target)
            currentCoroutineContext().ensureActive()
            if (!install(staging, storageDir)) {
                onProgress(ModelDownloadState.Idle)
                return@withContext
            }
            clearVerifiedCache(context, modelInfo.id)
            FileLogger.i(TAG, "Download complete: ${modelInfo.id}")
            onProgress(ModelDownloadState.Complete)
        } catch (e: CancellationException) {
            throw e
        } catch (_: DownloadPausedByPolicyException) {
            FileLogger.i(TAG, "Download paused by policy: ${modelInfo.id}")
            onProgress(ModelDownloadState.Idle)
        } catch (e: Exception) {
            FileLogger.e(TAG, "Download failed: ${modelInfo.id}: ${e.message}", e)
            onProgress(ModelDownloadState.Error(modelFailureText(e)))
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun getStorageDir(context: Context, modelInfo: ModelInfo): File {
        // 统一规则：所有模型一律存 filesDir/models/<id>/
        return ModelStorage.getModelDir(context, modelInfo.id)
    }

    private fun verifiedModelDir(context: Context, modelId: String): File {
        val safe = modelId.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifEmpty { "model" }
        return File(ModelStorage.getModelsRoot(context), ".verified/$safe")
    }

    internal fun clearVerifiedCache(context: Context, modelId: String) {
        runCatching { verifiedModelDir(context, modelId).deleteRecursively() }
    }

    private suspend fun downloadFiles(
        context: Context,
        files: List<ModelFile>,
        targetDir: File,
        onProgress: (ModelDownloadState) -> Unit,
        existingDir: File? = null,
        verifiedDir: File? = null,
        shouldContinue: () -> Boolean = { true },
    ) {
        val totalFiles = files.size
        val knownTotalBytes = if (files.isNotEmpty() && files.all { it.sizeBytes > 0L }) {
            files.sumOf { it.sizeBytes }
        } else -1L
        var completedBytes = 0L

        fun emitFileProgress(index: Int, downloadedInFile: Long, responseTotalBytes: Long) {
            if (knownTotalBytes > 0L) {
                val (progress, done, total) = computeModelByteProgress(completedBytes, downloadedInFile, knownTotalBytes)
                onProgress(ModelDownloadState.Downloading(progress, done, total))
            } else {
                val fileFraction = if (responseTotalBytes > 0L) {
                    (downloadedInFile.toFloat() / responseTotalBytes.toFloat()).coerceIn(0f, 1f)
                } else 0f
                val overall = ((index.toFloat() + fileFraction) / totalFiles.coerceAtLeast(1)).coerceIn(0f, 1f)
                onProgress(ModelDownloadState.Downloading(overall, completedBytes + downloadedInFile, -1L))
            }
        }

        files.forEachIndexed { index, file ->
            if (!shouldContinue()) throw DownloadPausedByPolicyException()
            val target = modelDownloadFile(targetDir, file.name)
            val cachedVerified = if (verifiedDir != null && SHA256_HEX.matches(file.sha256)) {
                File(verifiedDir, "${file.sha256.lowercase()}.complete")
            } else null
            val reusedFromExisting = existingDir != null && reuseVerifiedLocalFile(existingDir, file, target)
            val reusedFromCache = !reusedFromExisting && cachedVerified != null &&
                reuseVerifiedAbsoluteFile(cachedVerified, file, target)
            if (reusedFromExisting || reusedFromCache) {
                completedBytes += if (file.sizeBytes > 0L) file.sizeBytes else target.length()
                FileLogger.i(TAG, "Reused verified local file ${file.name} (${index + 1}/$totalFiles)")
                emitFileProgress(index + 1, 0L, -1L)
                return@forEachIndexed
            }
            FileLogger.i(TAG, "Downloading ${file.name} (${index + 1}/$totalFiles)")
            val urls = DownloadMirrors.candidates(context, file.downloadUrl, file.mirrors)
            if (urls.isEmpty()) throw IOException("缺少下载地址：${file.name}")
            var lastError: Exception? = null
            // 慢线路先跳过、排到最后再试：只按地区排序时，一条能连上但很慢的线路会一直下到底，不会换到快的。
            val pending = ArrayDeque(urls)
            val slow = ArrayDeque<String>()
            while (pending.isNotEmpty() || slow.isNotEmpty()) {
                if (!shouldContinue()) throw DownloadPausedByPolicyException()
                val url = pending.removeFirstOrNull() ?: slow.removeFirst()
                currentCoroutineContext().ensureActive()
                try {
                    val fileBytes = downloadSingleFile(url, target, skipIfSlow = pending.isNotEmpty()) { done, total ->
                        emitFileProgress(index, done, total)
                    }
                    // 换线路的前提是内容一致：每条线路下载完都按目录哈希校验。
                    verifyModelDigest(target, file.sha256)
                    if (cachedVerified != null) {
                        persistVerifiedModelFile(target, cachedVerified, file.sha256)
                    }
                    completedBytes += if (file.sizeBytes > 0L) file.sizeBytes else fileBytes
                    emitFileProgress(index + 1, 0L, -1L)
                    lastError = null
                    break
                } catch (e: CancellationException) {
                    target.delete()
                    throw e
                } catch (e: SlowRouteException) {
                    FileLogger.w(TAG, "${file.name} 从 $url 下载太慢（${e.message}），先换下一条线路")
                    target.delete()
                    slow.addLast(url)
                } catch (e: Exception) {
                    target.delete()
                    if (isNonRetryableLocalError(e)) throw e
                    FileLogger.w(TAG, "${file.name} 从 $url 下载失败，尝试下一条线路：${e.message}")
                    lastError = e
                }
            }
            lastError?.let { throw it }
        }
    }

    private suspend fun downloadSingleFile(
        url: String,
        targetFile: File,
        skipIfSlow: Boolean = false,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Long {
        val request = modelDownloadRequest(url).build()
        var totalBytes = -1L
        var downloadedBytes = 0L
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }

            val body = response.body ?: throw IOException("Response body is null")
            totalBytes = body.contentLength()
            val startMs = System.nanoTime() / 1_000_000L
            var lastEmitMs = 0L
            val guard = SlowRouteGuard(skipIfSlow, totalBytes, startMs)

            targetFile.parentFile?.mkdirs()
            body.byteStream().use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(8192)
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        downloadedBytes += bytesRead
                        val nowMs = System.nanoTime() / 1_000_000L
                        if (nowMs - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS ||
                            (totalBytes > 0L && downloadedBytes >= totalBytes)) {
                            lastEmitMs = nowMs
                            onProgress(downloadedBytes, totalBytes)
                        }
                        if (guard.isSlow(downloadedBytes, nowMs)) {
                            throw SlowRouteException("${downloadedBytes / 1024} KB / ${SlowRouteGuard.WINDOW_MS / 1000} s")
                        }
                    }
                }
            }
        }

        if (totalBytes > 0 && downloadedBytes != totalBytes) {
            targetFile.delete()
            throw IOException("Download incomplete: $downloadedBytes/$totalBytes bytes")
        }

        FileLogger.i(TAG, "Downloaded ${targetFile.name}: $downloadedBytes bytes")
        return downloadedBytes
    }

    private suspend fun downloadArchive(
        url: String,
        tmpFile: File,
        onProgress: (ModelDownloadState) -> Unit
    ) {
        val request = modelDownloadRequest(url).build()
        var totalBytes = -1L
        var downloadedBytes = 0L
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }

            val body = response.body ?: throw IOException("Response body is null")
            totalBytes = body.contentLength()
            var lastEmitMs = 0L

            tmpFile.parentFile?.mkdirs()
            body.byteStream().use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buffer = ByteArray(8192)
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        downloadedBytes += bytesRead
                        val nowMs = System.nanoTime() / 1_000_000L
                        if (nowMs - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS ||
                            (totalBytes > 0L && downloadedBytes >= totalBytes)) {
                            lastEmitMs = nowMs
                            val progress = if (totalBytes > 0L) {
                                (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            onProgress(ModelDownloadState.Downloading(progress, downloadedBytes, totalBytes))
                        }
                    }
                }
            }
        }

        if (totalBytes > 0 && downloadedBytes != totalBytes) {
            throw IOException("Download incomplete: $downloadedBytes/$totalBytes bytes")
        }
        if (downloadedBytes == 0L) {
            throw IOException("Downloaded file is empty")
        }

        FileLogger.i(TAG, "Archive downloaded: $downloadedBytes bytes")
    }

    private suspend fun downloadAndExtractArchive(
        context: Context,
        modelId: String,
        archiveUrls: List<String>,
        targetDir: File,
        onProgress: (ModelDownloadState) -> Unit,
        sha256: String = "",
        verifiedDir: File? = null,
        shouldContinue: () -> Boolean = { true },
    ) {
        if (archiveUrls.isEmpty()) throw IOException("缺少下载地址")
        val safeId = modelId.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifEmpty { "model" }
        val tmpFile = File(context.cacheDir, "model-archive-$safeId-${UUID.randomUUID()}.tar.bz2")
        val cachedArchive = if (verifiedDir != null && SHA256_HEX.matches(sha256)) {
            File(verifiedDir, "${sha256.lowercase()}.archive")
        } else null

        if (cachedArchive != null && cachedArchive.isFile && cachedArchive.length() > 0L &&
            runCatching { verifyModelDigest(cachedArchive, sha256) }.isSuccess) {
            targetDir.listFiles()?.forEach { it.deleteRecursively() }
            extractTarBz2(cachedArchive, targetDir)
            return
        }

        // 每轮先试偏好线路，失败换下一条；重试次数不少于线路数，保证每条至少试一次。
        val attempts = maxOf(MAX_RETRIES, archiveUrls.size)
        for (attempt in 1..attempts) {
            if (!shouldContinue()) throw DownloadPausedByPolicyException()
            val archiveUrl = archiveUrls[(attempt - 1) % archiveUrls.size]
            try {
                if (attempt > 1) {
                    tmpFile.delete()
                    onProgress(ModelDownloadState.Downloading(0f, 0, -1))
                }

                downloadArchive(archiveUrl, tmpFile, onProgress)
                verifyModelDigest(tmpFile, sha256)
                val extractSource = if (cachedArchive != null && persistVerifiedModelFile(tmpFile, cachedArchive, sha256)) {
                    tmpFile.delete()
                    cachedArchive
                } else tmpFile
                targetDir.listFiles()?.forEach { it.deleteRecursively() }
                extractTarBz2(extractSource, targetDir)
                tmpFile.delete()
                return
            } catch (e: CancellationException) {
                tmpFile.delete()
                throw e
            } catch (e: Exception) {
                tmpFile.delete()
                if (isNonRetryableLocalError(e)) throw e
                FileLogger.e(TAG, "Attempt $attempt/$attempts ($archiveUrl) failed: ${e.message}")
                if (attempt < attempts) {
                    val delayMs = 1000L * (1L shl (attempt - 1))
                    delay(delayMs)
                } else {
                    throw e
                }
            }
        }
    }

    internal fun extractTarBz2(archiveFile: File, targetDir: File) {
        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis, 65536).use { bis ->
                BZip2CompressorInputStream(bis).use { bzIn ->
                    TarArchiveInputStream(bzIn).use { tarIn ->
                        var entry = tarIn.nextEntry
                        while (entry != null) {
                            val rawName = entry.name
                            val parts = rawName.split("/", limit = 2)
                            val entryName = if (parts.size > 1) parts[1] else rawName

                            if (entryName.isNotEmpty() && !entry.isDirectory) {
                                if (!entry.isFile) throw IOException("不支持的模型归档条目")
                                val outputFile = modelDownloadFile(targetDir, entryName)
                                outputFile.parentFile?.mkdirs()
                                FileOutputStream(outputFile).use { out ->
                                    val buffer = ByteArray(8192)
                                    var len: Int
                                    while (tarIn.read(buffer).also { len = it } != -1) {
                                        out.write(buffer, 0, len)
                                    }
                                }
                            }
                            entry = tarIn.nextEntry
                        }
                    }
                }
            }
        }
    }

    /**
     * 同模型切换平行版本（如 v10d-dr5pro 与 v10d-r6pro 共用 190 MB 的 t9_ngram.lm）时，
     * 如果现有目录里已有大小与 SHA-256 完全一致的同名文件，直接硬链接（或拷贝）进 staging，跳过重复下载。
     */
    internal fun reuseVerifiedLocalFile(existingDir: File, file: ModelFile, target: File): Boolean {
        if (!existingDir.isDirectory) return false
        val existing = runCatching { modelDownloadFile(existingDir, file.name) }.getOrNull() ?: return false
        return reuseVerifiedAbsoluteFile(existing, file, target)
    }

    suspend fun getDownloadSize(modelInfo: ModelInfo, version: ModelVersion? = null): Long {
        val target = version ?: modelInfo.resolvedVersion()
        if (target != null && target.archiveUrl == null && target.files.isNotEmpty() && target.files.all { it.sizeBytes > 0L }) {
            return target.files.sumOf { it.sizeBytes }
        }
        val url = target?.archiveUrl ?: target?.files?.firstOrNull()?.downloadUrl ?: return -1
        return try {
            val request = modelDownloadRequest(url).head().build()
            client.newCall(request).execute().use { response ->
                response.body?.contentLength() ?: -1
            }
        } catch (e: Exception) {
            -1
        }
    }
}
