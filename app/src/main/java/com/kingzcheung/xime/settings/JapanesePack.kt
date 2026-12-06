package com.kingzcheung.xime.settings

import android.content.Context
import com.kingzcheung.xime.model.BuiltinModelCatalog
import com.kingzcheung.xime.model.ModelManager
import com.kingzcheung.xime.model.ModelStorage
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileNotFoundException

/**
 * 精简版可导入日语 26 键方案（azooKey 假名汉字转换）资源管理：
 * - 方案包 zip 可直接自带 `azookey/dictionary.zip` 与 `azookey/libCyAzooKey.so`（离线一键导入，零 APK 体积负担）；
 * - 导入后自动把 `libCyAzooKey.so` 安装到 `files/models/japanese-engine/libCyAzooKey.so`（只读可执行）并写入 `CYIME_AZOOKEY_LIBRARY`；
 * - 自动校验并解压 `dictionary.zip` 到 `rime/azookey/dictionary`，随后清理压缩包避免重复占空间；
 * - 若导入的仅为轻量 schema 包，也支持通过模型目录按需下载补齐。
 */
object JapanesePack {
    const val DICTIONARY_VERSION = "7776faa0dc60bea48b2e24824d6e45924bed3a85a0b8263d7d4859d39f9a9745"
    private const val TAG = "JapanesePack"
    private const val LIBRARY = "libCyAzooKey.so"
    private const val LIBRARY_ENV = "CYIME_AZOOKEY_LIBRARY"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun rimeDir(context: Context) = File(context.filesDir, "rime")

    private fun importedAzooKeyDir(context: Context) = File(rimeDir(context), "azookey")

    private fun engineLibraryFile(context: Context) =
        File(ModelStorage.getModelDir(context, BuiltinModelCatalog.JAPANESE_ENGINE), LIBRARY)

    /** 是否已导入任一日语方案文件（26 键罗马音或 12 键假名）。 */
    fun isSchemaInstalled(context: Context): Boolean =
        JapaneseSchemas.ids.any { id -> File(rimeDir(context), "$id.schema.yaml").isFile }

    private fun dictionaryUnpacked(context: Context): Boolean = runCatching {
        File(importedAzooKeyDir(context), "dictionary/.cyime-version").readText().trim() == DICTIONARY_VERSION
    }.getOrDefault(false)

    private fun engineBundled(context: Context): Boolean =
        context.applicationInfo.nativeLibraryDir?.let { File(it, LIBRARY).isFile } == true

    fun engineReady(context: Context): Boolean =
        engineBundled(context) || engineLibraryFile(context).isFile

    fun dictionaryReady(context: Context): Boolean = dictionaryUnpacked(context)

    /**
     * 把随方案包导入到 `rime/azookey/libCyAzooKey.so` 的原生转换库安装到模型目录，并导出 `CYIME_AZOOKEY_LIBRARY`。
     * Android 10+ 要求动态加载的 `.so` 为只读（且可执行），安装后删除 `rime/azookey/libCyAzooKey.so` 避免重复占空间。
     */
    fun exportLibraryPath(context: Context) {
        val target = engineLibraryFile(context)
        val stagedSo = File(importedAzooKeyDir(context), LIBRARY)
        if (stagedSo.isFile) {
            runCatching {
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, "$LIBRARY.installing")
                stagedSo.inputStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
                if (target.exists()) {
                    target.setWritable(true, false)
                    target.delete()
                }
                check(tmp.renameTo(target)) { "Cannot move $LIBRARY into ${target.parent}" }
                target.setReadable(true, false)
                target.setExecutable(true, false)
                target.setWritable(false, false)
                stagedSo.delete()
                FileLogger.i(TAG, "Installed imported $LIBRARY -> ${target.absolutePath}")
            }.onFailure { FileLogger.e(TAG, "安装导入的日语转换引擎失败", it) }
        } else if (target.isFile) {
            runCatching {
                target.setReadable(true, false)
                target.setExecutable(true, false)
                target.setWritable(false, false)
            }
        }
        val path = target.absolutePath
        runCatching {
            if (android.system.Os.getenv(LIBRARY_ENV) != path) {
                android.system.Os.setenv(LIBRARY_ENV, path, true)
            }
        }.onFailure { FileLogger.e(TAG, "设置日语引擎路径失败", it) }
    }

    /**
     * 解压 azooKey 词典到 `rime/azookey/dictionary`：
     * 优先使用随方案包导入的 `rime/azookey/dictionary.zip`，其次使用模型目录已下载的词典包。
     */
    fun installDictionary(context: Context) {
        val rime = rimeDir(context)
        val importedZip = File(importedAzooKeyDir(context), "dictionary.zip")
        if (importedZip.isFile) {
            JapaneseSchemas.installAzooKeyDictionary(rime) { name ->
                when (name) {
                    "azookey/dictionary.version" -> DICTIONARY_VERSION.byteInputStream()
                    "azookey/dictionary.zip" -> importedZip.inputStream()
                    else -> throw FileNotFoundException(name)
                }
            }
            if (dictionaryUnpacked(context)) {
                importedZip.delete()
            }
            return
        }
        if (dictionaryUnpacked(context)) return
        if (!ModelManager.isModelDownloaded(context, BuiltinModelCatalog.JAPANESE_DICTIONARY)) return
        val dir = ModelManager.getModelStorageDir(context, BuiltinModelCatalog.JAPANESE_DICTIONARY) ?: return
        val zip = File(dir, "dictionary.zip")
        if (!zip.isFile) return
        JapaneseSchemas.installAzooKeyDictionary(rime) { name ->
            when (name) {
                "azookey/dictionary.version" -> DICTIONARY_VERSION.byteInputStream()
                "azookey/dictionary.zip" -> zip.inputStream()
                else -> throw FileNotFoundException(name)
            }
        }
    }

    /** 导入日语方案包后立即安装原生库并解压词典（后台安全可重入）。 */
    fun prepareImportedAsync(context: Context) {
        val app = context.applicationContext ?: context
        exportLibraryPath(app)
        scope.launch {
            runCatching { installDictionary(app) }
                .onFailure { FileLogger.e(TAG, "导入日语词库解压失败", it) }
        }
    }

    /** 模型目录下载完成回调（若用户通过模型目录补下）。 */
    internal fun afterInstall(context: Context, id: String) {
        val app = context.applicationContext ?: context
        when (id) {
            BuiltinModelCatalog.JAPANESE_DICTIONARY -> scope.launch {
                runCatching { installDictionary(app) }.onFailure { FileLogger.e(TAG, "日语词库解压失败", it) }
            }
            BuiltinModelCatalog.JAPANESE_ENGINE -> exportLibraryPath(app)
        }
    }

    /** 卸载日语方案包时清理词典与引擎库，保留学习记录 `rime/azookey/memory`。 */
    internal fun removeImportedResources(context: Context) {
        val azooDir = importedAzooKeyDir(context)
        File(azooDir, "dictionary").deleteRecursively()
        File(azooDir, "dictionary.zip").takeIf { it.isFile }?.delete()
        File(azooDir, LIBRARY).takeIf { it.isFile }?.delete()
        val lib = engineLibraryFile(context)
        if (lib.isFile) {
            runCatching {
                lib.setWritable(true, false)
                lib.delete()
            }
        }
        for (id in listOf(BuiltinModelCatalog.JAPANESE_DICTIONARY, BuiltinModelCatalog.JAPANESE_ENGINE)) {
            if (ModelManager.getModel(id) != null && ModelManager.isModelDownloaded(context, id)) {
                ModelManager.deleteModel(context, id)
            }
        }
    }
}
