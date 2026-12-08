package com.kingzcheung.xime.settings

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import android.net.Uri
import com.kingzcheung.xime.BuildConfig
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 本地备份与恢复：备份包只写到用户用系统文件选择器选定的位置，不经过插件或服务器。
 *
 * 备份包格式（v2，兼容 v1：`_xime_backup/` 前缀外的条目一律视为 rime 目录相对路径）：
 * - `_xime_backup/manifest.json`                    格式版本、应用版本、是否含个人数据
 * - `_xime_backup/settings.json`                    设置项（kime_settings，类型保留，剔除设备状态键）
 * - `_xime_backup/prefs/<name>.json`                其他设置文件（[SETTINGS_PREFS]）
 * - `_xime_backup/files/<path>`                     filesDir 下的设置/学习文件（[isFilesEntry]）
 * - `_xime_backup/cells/<name>`                     导入、下载的分类词库（[isCellEntry]），不论是否勾选个人数据
 * - `_xime_backup/clipboard.json`                   剪贴板文字记录（[ClipboardExport] 的 JSON，见 [clipboardBackupItems]），
 *   恢复时合并进剪贴板，已有的不重复；旧版恢复不认识这个条目，会跳过
 * - 包根的 rime 文件：`*.custom.yaml`、自定义布局方案、themes/ 背景图；
 *   勾选个人数据时另含 userdb（自造词与调频）、自定义短语与个人词库
 * - v1 的插件条目（plugin_configs/、plugins.xml、plugins/）仍可恢复，本地备份不再生成
 * - 以后的版本换了前缀和几个名字（[NewerBackupNames]）：读备份包的地方都先经过 [incomingEntry]，那样的备份包这一版也恢复得了
 *
 * 恢复走 [BackupRestoreTransaction]：先完整校验再落盘，失败回滚。
 */
object BackupManager {

    private const val TAG = "BackupManager"

    /** 备份包内元数据条目前缀（保留字，rime 目录不应有同名顶层文件）。 */
    const val META_PREFIX = "_xime_backup/"

    /** 备份包里的条目名：以后的版本用新前缀（[NewerBackupNames.META_PREFIX]）写的元数据条目当成 [META_PREFIX] 的，别的原样。读备份包的地方都先经过它。 */
    internal fun incomingEntry(name: String): String =
        if (name.startsWith(NewerBackupNames.META_PREFIX)) META_PREFIX + name.removePrefix(NewerBackupNames.META_PREFIX) else name

    const val FORMAT_VERSION = 2

    /** 设置项 SharedPreferences 文件名（SettingsPreferences.PREFS_NAME，此处避免依赖私有常量）。 */
    private const val PREFS_NAME_SETTINGS = "kime_settings"

    /** 除 kime_settings 外随备份保存的设置文件（字幕显示、手写公式模式、模型下载源、收藏夹、语音模型与纠错选择）。 */
    internal val SETTINGS_PREFS = listOf("caption_mode", "handwriting", "model_download_source", "clipboard_favorites", "asr_model")

    /** 含敏感配置（如在线语音 API 密钥）的设置文件：仅在勾选「包含个人词库与学习数据」时打包。 */
    internal val PERSONAL_PREFS = listOf("online_speech_api")

    /** 只带其中几个键的设置文件：clipboard_board 里还存着固定条目（pins），备份只带面板设置键。 */
    internal val PARTIAL_PREFS = mapOf("clipboard_board" to setOf("card_max_lines", "image_height", "recent_image_count", "list_layout", "image_cache_mb", "close_after_paste", "show_in_candidate_bar"))

    /** 只留 [keys] 里的键（[prefsToJson] 格式）。 */
    internal fun keepKeys(json: String, keys: Set<String>): String {
        val root = org.json.JSONObject(json)
        root.keys().asSequence().toList().filter { it !in keys }.forEach { root.remove(it) }
        return root.toString()
    }

    /** 描述本机部署/安装状态或指向未备份插件的键：导出不写，导入不覆盖（另含 `device_` 前缀的本机硬件判定）。 */
    internal val DEVICE_STATE_KEYS = setOf(
        "deployment_done", "builtin_schemas_merged", "deployment_hash", "rime_assets_version",
        "setup_completed", "installed_market_ids", "stt_online_plugin_id",
        "clipboard_sync_enabled", "clipboard_sync_plugin_id", "backup_plugin_id"
    )

    private const val MAX_ARCHIVE_BYTES = 256L * 1024 * 1024

    private val BACKUP_SUBDIRS = setOf(
        "learning-profiles",
        "handwriting_templates",
        "handwriting_training",
        "clipboard_favorites",
        "studio_skins",
        "studio_fonts",
        "studio_saved_skins",
    )

    private val HANDWRITING_FILES = setOf(
        "handwriting_templates/latin.json", "handwriting_templates/kana_och.json", "handwriting_training/samples.jsonl")

    /** filesDir 下允许经 `_xime_backup/files/` 往返的文件。 */
    internal fun isFilesEntry(relative: String, personal: Boolean): Boolean = when {
        relative == "custom-keyboard-layouts.json" -> true
        relative == DoublePinyinSchemes.FILE -> true
        relative == "typing_stats.txt" -> true
        relative.startsWith("clipboard_favorites/") && relative.count { it == '/' } == 1 -> true
        relative.startsWith("studio_skins/") && relative.count { it == '/' } == 1 -> true
        relative.startsWith("studio_fonts/") && relative.count { it == '/' } == 1 -> true
        relative.startsWith("studio_saved_skins/") && relative.count { it == '/' } == 1 -> true
        relative == "user_ngram_cache.json" -> personal
        relative.startsWith("learning-profiles/") && relative.endsWith(".json") &&
            relative.count { it == '/' } == 1 -> personal
        // 联想个人反馈、九键/26键滑行个人校准
        relative == "personal_assoc_boosts.tsv" || relative == "personal_assoc_penalties.tsv" ||
            relative == "t9_glide_choices.txt" ||
            relative == "personal_glide_offsets.tsv" || relative == "personal_glide_phrases.tsv" ||
            relative == "personal_glide_confusions.tsv" || relative == "personal_glide_samples.tsv" ||
            relative == "personal_glide_params.properties" ||
            relative == "personal_glide_params_dp.properties" ||
            relative == "personal_glide_params_pinyin.properties" -> personal
        // 手写：边写边学的模板和训练页录的样本
        relative in HANDWRITING_FILES -> personal
        else -> false
    }

    /** 剪贴板记录在备份包里的条目。 */
    internal const val CLIPBOARD_ENTRY = META_PREFIX + "clipboard.json"

    /**
     * 备份带哪些剪贴板记录（用户 11-11 转述「备份不包括剪贴板」）：固定的和分组里的总是带；普通历史只在打开
     * 「包含剪贴板历史」时带。记下的密码（敏感）一律不带；图片不带（存在缓存目录，系统随时可能清）。
     */
    internal fun clipboardBackupItems(items: List<com.kingzcheung.xime.clipboard.ClipboardItem>, includeHistory: Boolean,
        inGroup: (com.kingzcheung.xime.clipboard.ClipboardItem) -> Boolean = { false }): List<com.kingzcheung.xime.clipboard.ClipboardItem> =
        com.kingzcheung.xime.clipboard.ClipboardExport.order(
            items.filter { !it.sensitive && (includeHistory || it.isPinned || inGroup(it)) }, includePinned = true)

    internal sealed interface ClipboardEntryRead {
        data object Absent : ClipboardEntryRead
        data object TooLarge : ClipboardEntryRead
        data class Present(val json: String) : ClipboardEntryRead
    }

    sealed interface ClipboardRestoreStatus {
        data object Absent : ClipboardRestoreStatus
        data class Imported(
            val added: Int,
            val pinned: Int,
            val existing: Int,
            val notSaved: Int,
            val trimmed: Int,
        ) : ClipboardRestoreStatus
        data object TooLarge : ClipboardRestoreStatus
        data class Failed(val reason: String?) : ClipboardRestoreStatus
    }

    data class BackupExportReport(
        val fileCount: Int,
        val clipboardWarning: String? = null,
    )

    data class BackupImportReport(
        val clipboardStatus: ClipboardRestoreStatus = ClipboardRestoreStatus.Absent,
    )

    /** 本机要备份的剪贴板记录，写成 JSON；没有可带的返回 null，读取失败返回错误说明。 */
    private fun clipboardBackupJson(context: Context, includeHistory: Boolean): Pair<String?, String?> = runCatching {
        val all = kotlinx.coroutines.runBlocking {
            com.kingzcheung.xime.clipboard.ClipboardManager.getInstance(context).exportItems()
        }
        val items = clipboardBackupItems(all, includeHistory)
        if (items.isEmpty()) return@runCatching null to null
        java.io.StringWriter().also { out ->
            com.kingzcheung.xime.clipboard.ClipboardExport.write(items,
                com.kingzcheung.xime.clipboard.ClipboardExportFormat.JSON, out, System.currentTimeMillis())
        }.toString() to null
    }.getOrElse {
        Log.w(TAG, "clipboard backup skipped", it)
        null to "剪贴板记录读取失败，未包含在本次备份中"
    }

    /** 区分旧备份无剪贴板条目、条目过大超限、以及正常读取三种情况。 */
    internal fun readClipboardEntry(bytes: ByteArray): ClipboardEntryRead =
        readClipboardEntry(bytes.inputStream())

    internal fun readClipboardEntry(archiveFile: File): ClipboardEntryRead =
        readClipboardEntry(archiveFile.inputStream().buffered())

    private fun readClipboardEntry(stream: java.io.InputStream): ClipboardEntryRead = ZipInputStream(stream).use { input ->
        generateSequence { input.nextEntry }.firstOrNull { incomingEntry(it.name) == CLIPBOARD_ENTRY }
            ?: return ClipboardEntryRead.Absent
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(chunk)
            if (read < 0) break
            out.write(chunk, 0, read)
            if (out.size() > com.kingzcheung.xime.clipboard.ClipboardImport.MAX_FILE_BYTES) {
                return ClipboardEntryRead.TooLarge
            }
        }
        ClipboardEntryRead.Present(out.toString(Charsets.UTF_8.name()))
    }

    /** 备份包里的剪贴板记录；没有（旧备份）或太大时为 null。 */
    internal fun clipboardEntry(bytes: ByteArray): String? =
        (readClipboardEntry(bytes) as? ClipboardEntryRead.Present)?.json

    /** 分类词库目录（[CellDictionaryManager.store]）。 */
    internal const val CELLS_DIR = "cell-dictionaries"

    /**
     * 导入、下载的分类词库：词库文件、英文词表、启用状态和词条更新。随 APK 的内置词库不带，装好会自己补上。
     * 放在 `_xime_backup/cells/` 下：旧版恢复不认识这个目录会跳过，新备份在旧版上其余内容照样能恢复。
     */
    internal fun isCellEntry(name: String): Boolean =
        !name.contains('/') && !name.contains('\\') && !name.startsWith("cell_builtin_") && (name == "state.json" ||
            (name.startsWith("cell_") && (name.endsWith(".dict.yaml") || name.endsWith(".en.txt"))) ||
            (name.startsWith("word-updates-") && name.endsWith(".json")))

    /** rime 目录中属于设置（总是导出）的文件。 */
    internal fun isRimeSettingsFile(relative: String): Boolean =
        (!relative.contains('/') && relative.endsWith(".custom.yaml")) ||
            (!relative.contains('/') && relative.startsWith("custom_pinyin_") && relative.endsWith(".schema.yaml")) ||
            relative.startsWith("themes/") ||
            relative.startsWith("fonts/")

    /** rime 目录中属于个人词库与学习数据的文件。 */
    internal fun isRimePersonalFile(relative: String): Boolean {
        val first = relative.substringBefore('/')
        // leveldb 的锁和运行日志不是数据，恢复时覆盖反而有害
        if (first.endsWith(".userdb")) return relative.substringAfterLast('/') !in setOf("LOCK", "LOG", "LOG.old")
        // 日语 azooKey 的学习记录（词典本身随 APK，不备份）
        if (relative.startsWith("azookey/memory/")) return true
        if (relative.contains('/')) return false
        return relative.endsWith(".userdb.txt") ||
            (relative.startsWith("custom_phrase") && relative.endsWith(".txt")) ||
            relative == EnglishWordMemory.FILE_NAME ||
            relative == EnglishWordMemory.FREQ_FILE_NAME ||
            relative == EnglishWordMemory.OBSERVED_FILE_NAME ||
            relative == EnglishWordMemory.DEMOTED_FILE_NAME ||
            // 设置页「删掉的候选」：旧版本长按删掉、现在还屏蔽着的候选（九键、26 键各一份）
            relative == "t9-suppressed-v1.txt" || relative == "cyime-hidden-candidates.txt" ||
            relative == "cyime_zh_word_freq.txt" ||
            relative == "cyime_zh_demoted.txt" ||
            relative == com.kingzcheung.xime.service.SentenceEditPairLearning.FILE_NAME ||
            relative == "cyime_pins.txt" ||
            relative == "cylm_learned.tsv" ||
            // 补充词库生成的 user_cyime_cells_* 由补充词库设置重建，不算个人词库
            (relative.startsWith("user_") && !relative.startsWith("user_cyime_cells_") && relative.endsWith(".dict.yaml"))
    }

    /** 列出本地备份要写入的文件：条目名 → 源文件（纯 JVM，便于单测）。 */
    internal fun localBackupFiles(filesDir: File, includePersonal: Boolean): List<Pair<String, File>> {
        val result = mutableListOf<Pair<String, File>>()
        val rimeDir = File(filesDir, "rime")
        rimeDir.walkTopDown().filter { it.isFile }.forEach { file ->
            val relative = file.relativeTo(rimeDir).path.replace('\\', '/')
            if (isRimeSettingsFile(relative) || (includePersonal && isRimePersonalFile(relative))) {
                result += relative to file
            }
        }
        filesDir.walkTopDown()
            .onEnter { it == filesDir || (it.parentFile == filesDir && it.name in BACKUP_SUBDIRS) }
            .filter { it.isFile }
            .forEach { file ->
                val relative = file.relativeTo(filesDir).path.replace('\\', '/')
                if (isFilesEntry(relative, includePersonal)) result += (META_PREFIX + "files/" + relative) to file
            }
        File(filesDir, CELLS_DIR).listFiles().orEmpty()
            .filter { it.isFile && isCellEntry(it.name) }
            .forEach { result += (META_PREFIX + "cells/" + it.name) to it }
        return result.sortedBy { it.first }
    }

    internal fun stripDeviceState(json: String, preserveBuiltinOnlineStt: Boolean = false): String {
        val root = org.json.JSONObject(json)
        root.keys().asSequence().toList()
            .filter { key ->
                if (preserveBuiltinOnlineStt && key == SettingsPreferences.KEY_STT_ONLINE_PLUGIN_ID) {
                    val value = root.optJSONObject(key)?.optString("v")
                    value != com.kingzcheung.xime.speech.OnlineSpeechApi.BUILTIN_ID
                } else {
                    key in DEVICE_STATE_KEYS || key.startsWith("device_")
                }
            }
            .forEach { root.remove(it) }
        return root.toString()
    }

    /** 写本地备份包到 [output]，返回写入的文件数（不含设置 JSON）。[clipboard]：剪贴板记录 JSON，null 不写。 */
    fun writeLocalBackup(context: Context, output: OutputStream, includePersonal: Boolean, clipboard: String? = null): Int {
        runCatching { com.kingzcheung.xime.stats.TypingStats.flushSync(context) }
        val files = localBackupFiles(context.filesDir, includePersonal)
        ZipOutputStream(output).use { zos ->
            fun put(name: String, bytes: ByteArray) {
                zos.putNextEntry(ZipEntry(name)); zos.write(bytes); zos.closeEntry()
            }
            put(META_PREFIX + "manifest.json", org.json.JSONObject()
                .put("app", "CJIME")
                .put("format", FORMAT_VERSION)
                .put("versionName", BuildConfig.VERSION_NAME)
                .put("versionCode", BuildConfig.VERSION_CODE)
                .put("createdAt", System.currentTimeMillis())
                .put("personalData", includePersonal)
                .toString(2).toByteArray(Charsets.UTF_8))
            val settings = prefsToJson(context.getSharedPreferences(PREFS_NAME_SETTINGS, Context.MODE_PRIVATE))
            put(META_PREFIX + "settings.json", stripDeviceState(settings, preserveBuiltinOnlineStt = includePersonal).toByteArray(Charsets.UTF_8))
            SETTINGS_PREFS.forEach { name ->
                val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                if (prefs.all.isNotEmpty()) put(META_PREFIX + "prefs/$name.json", prefsToJson(prefs).toByteArray(Charsets.UTF_8))
            }
            if (includePersonal) {
                PERSONAL_PREFS.forEach { name ->
                    val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                    if (prefs.all.isNotEmpty()) put(META_PREFIX + "prefs/$name.json", prefsToJson(prefs).toByteArray(Charsets.UTF_8))
                }
            }
            PARTIAL_PREFS.forEach { (name, keys) ->
                val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                if (prefs.all.keys.any { it in keys })
                    put(META_PREFIX + "prefs/$name.json", keepKeys(prefsToJson(prefs), keys).toByteArray(Charsets.UTF_8))
            }
            clipboard?.let { put(CLIPBOARD_ENTRY, it.toByteArray(Charsets.UTF_8)) }
            files.forEach { (name, file) ->
                zos.putNextEntry(ZipEntry(name))
                file.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        Log.i(TAG, "Local backup written: files=${files.size} personal=$includePersonal")
        return files.size
    }

    /** 导出到用户选择的文档 Uri。 */
    fun exportTo(context: Context, uri: Uri, includePersonal: Boolean, includeClipboardHistory: Boolean = false): Result<BackupExportReport> = runCatching {
        val (clipboard, clipboardWarning) = clipboardBackupJson(context, includeClipboardHistory)
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: error("无法写入所选位置")
        val count = output.use { writeLocalBackup(context, it, includePersonal, clipboard) }
        BackupExportReport(fileCount = count, clipboardWarning = clipboardWarning)
    }.onFailure { Log.e(TAG, "exportTo failed", it) }

    /** 备份包字节，内容和「导出备份」一样（WebDAV 上传用）。 */
    fun archiveBytes(context: Context, includePersonal: Boolean, includeClipboardHistory: Boolean): ByteArray {
        val (clipboard, _) = clipboardBackupJson(context, includeClipboardHistory)
        return java.io.ByteArrayOutputStream().also { writeLocalBackup(context, it, includePersonal, clipboard) }.toByteArray()
    }

    /** 从别处（WebDAV）下载的备份包：太大或不是 CJIME 备份时拒绝，和 [readBackup] 同一条规矩。 */
    fun checkDownloadedBackup(bytes: ByteArray): ByteArray {
        require(bytes.size <= MAX_ARCHIVE_BYTES) { "备份文件过大" }
        require(isCyimeBackup(bytes)) { "这个文件不是 CJIME 备份" }
        return bytes
    }

    /** 流式暂存用户选择的备份包到私有缓存文件，避免大型备份占满应用堆内存；不是 CJIME 备份时拒绝并清理暂存。 */
    fun stageBackup(context: Context, uri: Uri): Result<File> {
        val staged = File(context.cacheDir, "pending-backup-${java.util.UUID.randomUUID()}.zip")
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                staged.outputStream().buffered().use { output ->
                    val chunk = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(chunk)
                        if (read < 0) break
                        total += read
                        require(total <= MAX_ARCHIVE_BYTES) { "备份文件过大" }
                        output.write(chunk, 0, read)
                    }
                }
            } ?: error("无法读取所选文件")
            require(isCyimeBackup(staged)) { "所选文件不是 CJIME 备份" }
            staged
        }.onFailure {
            discardStagedBackup(staged)
        }
    }

    /** 清理取消、失败或已完成的暂存备份文件。 */
    fun discardStagedBackup(file: File?) {
        runCatching { if (file != null && file.isFile) file.delete() }
    }

    /** 读取用户选择的备份包；不是 CyIME 备份时拒绝，避免把任意 zip 解进 rime 目录。 */
    fun readBackup(context: Context, uri: Uri): Result<ByteArray> = runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(chunk)
                if (read < 0) break
                total += read
                require(total <= MAX_ARCHIVE_BYTES) { "备份文件过大" }
                buffer.write(chunk, 0, read)
            }
            buffer.toByteArray()
        } ?: error("无法读取所选文件")
        require(isCyimeBackup(bytes)) { "所选文件不是 CJIME 备份" }
        bytes
    }

    internal fun isCyimeBackup(bytes: ByteArray): Boolean = isCyimeBackup(bytes.inputStream())

    internal fun isCyimeBackup(archiveFile: File): Boolean = runCatching {
        isCyimeBackup(archiveFile.inputStream().buffered())
    }.getOrDefault(false)

    private fun isCyimeBackup(stream: java.io.InputStream): Boolean = runCatching {
        ZipInputStream(stream).use { input ->
            generateSequence { input.nextEntry }.any { incomingEntry(it.name) == META_PREFIX + "settings.json" }
        }
    }.getOrDefault(false)

    /** 从暂存文件恢复备份并在结束时清理暂存，保持低堆内存峰值。 */
    suspend fun importBackup(context: Context, archiveFile: File): Result<BackupImportReport> = try {
        restoreArchive(context, archiveFile).onFailure { return Result.failure(it) }
        val clipboardStatus = importClipboardEntry(context) { readClipboardEntry(archiveFile) }
        finalizeImport(context, clipboardStatus)
    } finally {
        discardStagedBackup(archiveFile)
    }

    /** 恢复后重新部署 Rime 并刷新自定义布局缓存，使设置立即生效。 */
    suspend fun importBackup(context: Context, bytes: ByteArray): Result<BackupImportReport> {
        restoreArchive(context, bytes).onFailure { return Result.failure(it) }
        val clipboardStatus = importClipboardEntry(context) { readClipboardEntry(bytes) }
        return finalizeImport(context, clipboardStatus)
    }

    private suspend fun importClipboardEntry(
        context: Context,
        readEntry: () -> ClipboardEntryRead,
    ): ClipboardRestoreStatus = runCatching {
        when (val entry = readEntry()) {
            ClipboardEntryRead.Absent -> ClipboardRestoreStatus.Absent
            ClipboardEntryRead.TooLarge -> ClipboardRestoreStatus.TooLarge
            is ClipboardEntryRead.Present -> {
                val imported = com.kingzcheung.xime.clipboard.ClipboardManager.getInstance(context)
                    .importItems(com.kingzcheung.xime.clipboard.ClipboardImport.parse(entry.json))
                ClipboardRestoreStatus.Imported(
                    added = imported.added,
                    pinned = imported.pinned,
                    existing = imported.existing,
                    notSaved = imported.notSaved,
                    trimmed = imported.trimmed,
                )
            }
        }
    }.getOrElse {
        Log.w(TAG, "restore clipboard failed", it)
        ClipboardRestoreStatus.Failed(it.message)
    }

    private suspend fun finalizeImport(
        context: Context,
        clipboardStatus: ClipboardRestoreStatus,
    ): Result<BackupImportReport> {
        runCatching { CustomKeyboardLayouts.load(context) }
            .onFailure { Log.w(TAG, "reload custom layouts failed", it) }
        runCatching { com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.getInstance(context).reload() }
            .onFailure { Log.w(TAG, "reload clipboard favorites failed", it) }
        runCatching { com.kingzcheung.xime.stats.TypingStats.reload(context) }
            .onFailure { Log.w(TAG, "reload typing stats failed", it) }
        // 刷新视觉工坊贴图/字体缓存、基础主题与按键配置，确保恢复后立即生效。
        runCatching { StudioSkinImageManager.clearMemoryCache() }
            .onFailure { Log.w(TAG, "clear studio skin cache failed", it) }
        runCatching {
            val activeTypo = KeyCustomStyleStore.load(context).activeTypography()
            com.kingzcheung.xime.ui.keyboard.AppFonts.setStudioFontOverride(
                keyFontFile = activeTypo.resolvedKeyFont(),
                candidateFontFile = activeTypo.resolvedCandidateFont(),
                commentFontFile = activeTypo.resolvedCommentFont(),
                keyLabelFontFile = activeTypo.resolvedKeyLabelFont(),
                forceReload = true,
            )
        }.onFailure { Log.w(TAG, "reload studio fonts failed", it) }
        runCatching { com.kingzcheung.xime.ui.theme.KeyboardThemes.reload(context) }
            .onFailure { Log.w(TAG, "reload keyboard themes failed", it) }
        runCatching { KeysConfigHelper.loadConfig(context) }
            .onFailure { Log.w(TAG, "reload keys config failed", it) }
        // 自定义双拼只备份键位表，方案文件按它重新生成。
        runCatching { DoublePinyinSchemes.install(context, SchemaManager.getRimeDir(context)) }
            .onFailure { Log.w(TAG, "regenerate double pinyin schemes failed", it) }
        val deployed = runCatching { com.kingzcheung.xime.rime.RimeConfigHelper.redeploy(context) }.getOrDefault(false)
        return if (deployed) Result.success(BackupImportReport(clipboardStatus = clipboardStatus))
        else Result.failure(Exception("设置已恢复，但输入方案重新部署失败，请在方案设置中重新部署"))
    }

    /** 校验 zip 条目路径并解压覆盖（rime 文件 + META 元数据路由），Android 入口。 */
    fun restoreArchive(context: Context, bytes: ByteArray): Result<Unit> =
        restoreArchiveInternal(context) { filesDir, store ->
            BackupRestoreTransaction.restore(filesDir, store, bytes)
        }

    fun restoreArchive(context: Context, archiveFile: File): Result<Unit> =
        restoreArchiveInternal(context) { filesDir, store ->
            BackupRestoreTransaction.restore(filesDir, store, archiveFile)
        }

    private fun restoreArchiveInternal(
        context: Context,
        execute: (File, BackupPreferenceStore) -> Result<Unit>,
    ): Result<Unit> {
        val filesDir = context.filesDir
        val store = object : BackupPreferenceStore {
            override fun validate(json: ByteArray) { parsePrefs(json) }
            override fun snapshot(name: String) = prefsToJson(context.getSharedPreferences(name, Context.MODE_PRIVATE)).toByteArray()
            override fun restore(name: String, json: ByteArray, replace: Boolean) {
                // 回滚快照（replace）原样写回；备份内容不覆盖本机部署状态
                val data = when {
                    replace -> json
                    name == PREFS_NAME_SETTINGS -> stripDeviceState(json.toString(Charsets.UTF_8), preserveBuiltinOnlineStt = true).toByteArray(Charsets.UTF_8)
                    // 只认允许的键，备份包写不进固定条目
                    name in PARTIAL_PREFS -> keepKeys(json.toString(Charsets.UTF_8), PARTIAL_PREFS.getValue(name)).toByteArray(Charsets.UTF_8)
                    else -> json
                }
                restorePrefsJson(context.getSharedPreferences(name, Context.MODE_PRIVATE), data, replace)
            }
        }
        return com.kingzcheung.xime.rime.RimeEngine.getInstance().restoreUserData {
            execute(filesDir, store)
        }.onSuccess {
            Log.i(TAG, "Restore done -> ${filesDir.path}")
        }.onFailure { e ->
            Log.e(TAG, "restoreArchive failed", e)
        }
    }

    // ---- prefs 备份/恢复（JSON，类型保留：b/i/l/f/s/ss） ----

    /** 序列化 prefs 全部键值（插件配置值为密文字符串，原样存取，不在备份链路解密）。 */
    fun prefsToJson(prefs: SharedPreferences): String {
        val root = org.json.JSONObject()
        for ((key, value) in prefs.all) {
            val entry = org.json.JSONObject()
            when (value) {
                is Boolean -> entry.put("t", "b").put("v", value)
                is Int -> entry.put("t", "i").put("v", value)
                is Long -> entry.put("t", "l").put("v", value)
                is Float -> entry.put("t", "f").put("v", value.toDouble())
                is String -> entry.put("t", "s").put("v", value)
                is Set<*> -> entry.put("t", "ss").put("v", org.json.JSONArray(value))
                else -> continue
            }
            root.put(key, entry)
        }
        return root.toString()
    }

    /** 按 [prefsToJson] 的类型标注恢复 prefs（合并写，不删除备份中不存在的新增键）。 */
    internal fun parsePrefs(json: ByteArray): Map<String, Any> {
        val root = org.json.JSONObject(json.toString(Charsets.UTF_8))
        return root.keys().asSequence().associateWith { key ->
            val entry = root.getJSONObject(key)
            when (entry.getString("t")) {
                "b" -> entry.getBoolean("v")
                "i" -> entry.getInt("v")
                "l" -> entry.getLong("v")
                "f" -> entry.getDouble("v").toFloat()
                "s" -> entry.getString("v")
                "ss" -> entry.getJSONArray("v").let { arr ->
                    (0 until arr.length()).mapTo(mutableSetOf()) { arr.getString(it) }
                }
                else -> error("不支持的设置类型: $key")
            }
        }
    }

    fun restorePrefsJson(prefs: SharedPreferences, json: ByteArray, replace: Boolean = false) {
        val values = parsePrefs(json)
        val editor = prefs.edit()
        if (replace) editor.clear()
        values.forEach { (key, value) ->
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is String -> editor.putString(key, value)
                is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
        check(editor.commit()) { "写入设置失败" }
    }

    /** 文件管理导出的设置条目；插件配置可能含密码，插件及其注册表一律不打包。 */
    internal fun collectMetaEntries(context: Context): List<Pair<String, ByteArray>> {
        val entries = mutableListOf<Pair<String, ByteArray>>()
        val settingsPrefs = context.getSharedPreferences(PREFS_NAME_SETTINGS, Context.MODE_PRIVATE)
        entries += (META_PREFIX + "settings.json") to
            stripDeviceState(prefsToJson(settingsPrefs)).toByteArray(Charsets.UTF_8)
        return entries
    }
}
