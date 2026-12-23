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

    /** 除 kime_settings 外随基础设置保存的设置文件（字幕显示、手写公式模式、模型下载源、语音模型与纠错选择、悬浮语音键盘）。 */
    internal val SETTINGS_PREFS = listOf(
        "caption_mode",
        "handwriting",
        "model_download_source",
        "asr_model",
        FloatingVoicePadPreferences.PREFS_NAME,
    )

    /** 随「剪贴板与常用语」保存的设置文件（常用语与收藏图片索引）。 */
    internal val CLIPBOARD_PREFS = listOf("clipboard_favorites")

    /** 含敏感配置（如在线语音 API 密钥）的设置文件：仅在本地勾选「包含个人词库与学习数据」时打包，云端上传自动剔除。 */
    internal val PERSONAL_PREFS = listOf("online_speech_api")

    /** 不含敏感密钥的个人习惯偏好（最近使用的表情、颜文字、符号与手写个人题库进度）：随「包含个人词库与学习数据」在本地与云端均同步。 */
    internal val PERSONAL_HISTORY_PREFS = listOf("recent_usage", "handwriting_training")

    /** 存在 kime_settings 内、但属于个人学习数据的键：导出与导入均受「个人词库与学习数据」开关控制。 */
    internal val PERSONAL_SETTINGS_KEYS = setOf(
        com.kingzcheung.xime.service.EnglishAutoCorrect.REJECTED_PAIRS_PREF_KEY,
    )

    /** 存在 kime_settings 内、直接指向本机外观媒体文件的引用键：仅恢复基础设置而不恢复外观媒体时保留目标机原值。 */
    internal val APPEARANCE_MEDIA_REF_KEYS = setOf(
        "custom_key_sound_packs_v2",
        "custom_key_sound_meta_v1",
        CustomKeySoundManager.KEY_CUSTOM_SOUND_REVISION,
        "studio_active_saved_skin_slot_id",
        "custom_theme_image_src",
        "custom_theme_image_src_dark",
        "custom_theme_image_dark_separate",
        "custom_theme_image_base",
        "custom_theme_image_placement",
        "custom_theme_image_veil_light",
        "custom_theme_image_veil_dark",
        BackgroundMotionPreferences.KEY_SLIDES,
        BackgroundMotionPreferences.KEY_SLIDE_PLACEMENTS,
    )

    /** 只带其中几个键的设置文件：避开本机运行态/权限/固定条目，只同步显式用户开关。 */
    internal val PARTIAL_PREFS = mapOf(
        "clipboard_board" to setOf(
            "card_max_lines", "image_height", "recent_image_count", "list_layout",
            "image_cache_mb", "close_after_paste", "show_in_candidate_bar", "keep_bar_on_delete",
            "card_text_percent", "paste_to_top",
            "favorites_last_tab", "split_links_in_candidate_bar", "favorite_trigger_capsule", "split_words_hint_shown_count",
        ),
        "clipboard_images" to setOf("recent_photos", "recent_photos_all"),
        "model_auto_update" to setOf("enabled"),
        "app_update" to setOf("auto_check"),
    )

    /** 只留 [keys] 里的键（[prefsToJson] 格式）。 */
    internal fun keepKeys(json: String, keys: Set<String>): String {
        val root = org.json.JSONObject(json)
        root.keys().asSequence().toList().filter { it !in keys }.forEach { root.remove(it) }
        return root.toString()
    }

    /** 描述本机部署/安装状态、临时运行态或指向未备份插件的键：导出不写，导入不覆盖（另含本机屏幕测量前缀）。 */
    internal val DEVICE_STATE_KEYS = setOf(
        "deployment_done", "builtin_schemas_merged", "deployment_hash", "rime_assets_version",
        "setup_completed", "installed_market_ids", "stt_online_plugin_id",
        "clipboard_sync_enabled", "clipboard_sync_plugin_id", "backup_plugin_id",
        "incognito_initialized_install",
        "keyboard_bottom_diagnostic",
        "keyboard_bottom_lowering_limit_dp",
        "stt_music_muted_by_voice",
        "stt_music_volume_before_voice",
        "stt_pill_resume_persisted_armed",
    )

    internal val DEVICE_STATE_PREFIXES = listOf(
        "device_",
        "orientation_screen_",
        "fixed_geometry_screen",
        "keyboard_height_screen",
        "backup_include_",
    )

    internal const val MAX_ARCHIVE_BYTES = 256L * 1024 * 1024
    internal const val MAX_ARCHIVE_ENTRIES = 4096
    internal const val MAX_PREFS_ENTRY_BYTES = 16L * 1024 * 1024
    internal const val MAX_SINGLE_FILE_BYTES = 128L * 1024 * 1024
    internal const val MAX_UNCOMPRESSED_TOTAL_BYTES = 512L * 1024 * 1024

    /** 预览与恢复共用的 ZIP 解压预算计数器（条目数、单条目大小、累计展开字节统一受限）。 */
    internal class ArchiveBudget(
        private val maxEntries: Int = MAX_ARCHIVE_ENTRIES,
        private val maxTotalBytes: Long = MAX_UNCOMPRESSED_TOTAL_BYTES,
    ) {
        var entries: Int = 0
            private set
        var totalBytes: Long = 0L
            private set

        fun nextEntry() {
            entries++
            require(entries <= maxEntries) { "备份包内文件数量超过上限（$maxEntries）" }
        }

        private fun account(bytes: Long, entryBytes: Long, maxEntryBytes: Long) {
            require(entryBytes <= maxEntryBytes) { "备份包内单个条目超过体积上限" }
            totalBytes += bytes
            require(totalBytes <= maxTotalBytes) { "备份包解压总大小超过 ${maxTotalBytes / (1024 * 1024)} MB 上限" }
        }

        fun readBytes(input: java.io.InputStream, maxEntryBytes: Long): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var entryBytes = 0L
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                entryBytes += read
                account(read.toLong(), entryBytes, maxEntryBytes)
                out.write(buf, 0, read)
            }
            return out.toByteArray()
        }

        fun copyTo(input: java.io.InputStream, output: OutputStream, maxEntryBytes: Long): Long {
            val buf = ByteArray(32 * 1024)
            var entryBytes = 0L
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                entryBytes += read
                account(read.toLong(), entryBytes, maxEntryBytes)
                output.write(buf, 0, read)
            }
            return entryBytes
        }

        fun drain(input: java.io.InputStream, maxEntryBytes: Long = MAX_SINGLE_FILE_BYTES): Long {
            val buf = ByteArray(16 * 1024)
            var entryBytes = 0L
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                entryBytes += read
                account(read.toLong(), entryBytes, maxEntryBytes)
            }
            return entryBytes
        }
    }

    /** 限制导出 ZIP 最终体积不超过 [MAX_ARCHIVE_BYTES]，确保自己导出的包一定能被自己打开。 */
    private class BoundedCountingOutputStream(
        private val delegate: OutputStream,
        private val maxBytes: Long = MAX_ARCHIVE_BYTES,
    ) : OutputStream() {
        var written: Long = 0L
            private set

        private fun checkAdd(n: Int) {
            written += n
            require(written <= maxBytes) {
                "备份文件超过 ${maxBytes / (1024 * 1024)} MB 上限，请取消勾选部分大体积项后重试"
            }
        }

        override fun write(b: Int) {
            checkAdd(1)
            delegate.write(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            checkAdd(len)
            delegate.write(b, off, len)
        }

        override fun flush() = delegate.flush()
        override fun close() = delegate.close()
    }

    internal fun isTempBackupJunk(relative: String): Boolean {
        val leaf = relative.substringAfterLast('/')
        return leaf.endsWith(".tmp", ignoreCase = true) ||
            leaf.endsWith(".bak", ignoreCase = true) ||
            leaf.startsWith(".tmp_") ||
            leaf.startsWith(".import_")
    }

    internal fun isClipboardFilesEntry(relative: String): Boolean =
        !isTempBackupJunk(relative) &&
            relative.startsWith("clipboard_favorites/") &&
            relative.count { it == '/' } == 1

    private val BACKUP_SUBDIRS = setOf(
        "learning-profiles",
        "handwriting_templates",
        "handwriting_training",
        "clipboard_favorites",
        "studio_skins",
        "studio_fonts",
        "studio_saved_skins",
        "custom_key_sounds",
    )

    private val HANDWRITING_FILES = setOf(
        "handwriting_templates/latin.json",
        "handwriting_templates/kana_och.json",
        "handwriting_training/samples.jsonl",
        "handwriting_training/formula_bank.jsonl",
        "handwriting_training/misses.jsonl",
    )

    /** filesDir 下允许经 `_xime_backup/files/` 往返的文件。 */
    internal fun isFilesEntry(relative: String, personal: Boolean): Boolean {
        if (isTempBackupJunk(relative)) return false
        return when {
            relative == "custom-keyboard-layouts.json" -> true
            relative == DoublePinyinSchemes.FILE -> true
            relative == "typing_stats.txt" -> true
            relative.startsWith("clipboard_favorites/") && relative.count { it == '/' } == 1 -> true
            relative.startsWith("studio_skins/") && relative.count { it == '/' } == 1 -> true
            relative.startsWith("studio_fonts/") && relative.count { it == '/' } == 1 -> true
            relative.startsWith("studio_saved_skins/") && relative.count { it == '/' } == 1 -> true
            relative.startsWith("custom_key_sounds/packs/") && relative.count { it == '/' } == 3 -> true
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
                relative == "personal_glide_params_pinyin.properties" ||
                relative == com.kingzcheung.xime.keyboard.PersonalTapCalibration.OFFSETS_FILE -> personal
            // 手写：边写边学的模板和训练页录的样本
            relative in HANDWRITING_FILES -> personal
            else -> false
        }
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
            (!relative.contains('/') && relative.startsWith(SpellingPatches.AUX_SCHEMA_PREFIX) &&
                (relative.endsWith(".schema.yaml") || relative.endsWith(".dict.yaml"))) ||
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
            relative == EnglishWordMemory.DEMOTED_FILE_NAME ||
            relative == EnglishCandidatePins.FILE_NAME ||
            // 设置页「删掉的候选」：旧版本长按删掉、现在还屏蔽着的候选（九键、26 键各一份）
            relative == "t9-suppressed-v1.txt" || relative == "cyime-hidden-candidates.txt" ||
            relative == "cyime_zh_word_freq.txt" ||
            relative == "cyime_zh_demoted.txt" ||
            relative == com.kingzcheung.xime.service.SentenceEditPairLearning.FILE_NAME ||
            relative == "cyime_pins.txt" ||
            // 删掉的现算整句（同一串编码不再首选，SentenceBlockList）
            relative == SentenceBlockList.FILE_NAME ||
            relative == "cylm_learned.tsv" ||
            // 补充词库生成的 user_cyime_cells_* 由补充词库设置重建，不算个人词库
            (relative.startsWith("user_") && !relative.startsWith("user_cyime_cells_") && relative.endsWith(".dict.yaml"))
    }

    enum class BackupCategory {
        SETTINGS,
        APPEARANCE_MEDIA,
        CELL_DICTIONARIES,
        PERSONAL,
        CLIPBOARD,
    }

    /** 整机备份导出/导入的分项开关。 */
    data class BackupOptions(
        val includeSettings: Boolean = true,
        val includeAppearanceMedia: Boolean = true,
        val includeCellDictionaries: Boolean = true,
        val includePersonal: Boolean = false,
        val includeClipboard: Boolean = true,
        val includeClipboardHistory: Boolean = false,
    ) {
        fun accepts(category: BackupCategory): Boolean = when (category) {
            BackupCategory.SETTINGS -> includeSettings
            BackupCategory.APPEARANCE_MEDIA -> includeAppearanceMedia
            BackupCategory.CELL_DICTIONARIES -> includeCellDictionaries
            BackupCategory.PERSONAL -> includePersonal
            BackupCategory.CLIPBOARD -> includeClipboard
        }
    }

    data class BackupSizeSummary(
        val settingsBytes: Long = 0L,
        val appearanceMediaBytes: Long = 0L,
        val cellDictionariesBytes: Long = 0L,
        val personalBytes: Long = 0L,
    )

    data class BackupArchivePreview(
        val hasSettings: Boolean = false,
        val settingsBytes: Long = 0L,
        val hasAppearanceMedia: Boolean = false,
        val appearanceMediaBytes: Long = 0L,
        val hasCellDictionaries: Boolean = false,
        val cellDictionariesBytes: Long = 0L,
        val hasPersonal: Boolean = false,
        val personalBytes: Long = 0L,
        val hasClipboard: Boolean = false,
        val clipboardBytes: Long = 0L,
    )

    internal fun isAppearanceMediaFilesEntry(relative: String): Boolean =
        !isTempBackupJunk(relative) && (
            (relative.startsWith("studio_skins/") && relative.count { it == '/' } == 1) ||
                (relative.startsWith("studio_fonts/") && relative.count { it == '/' } == 1) ||
                (relative.startsWith("studio_saved_skins/") && relative.count { it == '/' } == 1) ||
                (relative.startsWith("custom_key_sounds/packs/") && relative.count { it == '/' } == 3)
        )

    internal fun isAppearanceMediaRimeEntry(relative: String): Boolean =
        relative.startsWith("themes/") || relative.startsWith("fonts/")

    internal fun categoryOfArchiveEntry(rawName: String): BackupCategory? {
        val name = incomingEntry(rawName)
        val metadata = name.startsWith(META_PREFIX)
        val rel = name.removePrefix(META_PREFIX)
        return when {
            metadata && rel == "manifest.json" -> null
            metadata && rel == "clipboard.json" -> BackupCategory.CLIPBOARD
            metadata && rel == "settings.json" -> BackupCategory.SETTINGS
            metadata && rel.startsWith("prefs/") && rel.endsWith(".json") -> {
                val pref = rel.removePrefix("prefs/").removeSuffix(".json")
                when {
                    pref in PERSONAL_PREFS || pref in PERSONAL_HISTORY_PREFS -> BackupCategory.PERSONAL
                    pref in CLIPBOARD_PREFS -> BackupCategory.CLIPBOARD
                    else -> BackupCategory.SETTINGS
                }
            }
            metadata && rel.startsWith("cells/") -> BackupCategory.CELL_DICTIONARIES
            metadata && rel.startsWith("files/") -> {
                val path = rel.removePrefix("files/")
                when {
                    isClipboardFilesEntry(path) -> BackupCategory.CLIPBOARD
                    isAppearanceMediaFilesEntry(path) -> BackupCategory.APPEARANCE_MEDIA
                    isFilesEntry(path, personal = false) -> BackupCategory.SETTINGS
                    isFilesEntry(path, personal = true) -> BackupCategory.PERSONAL
                    else -> BackupCategory.SETTINGS
                }
            }
            metadata -> BackupCategory.SETTINGS
            isAppearanceMediaRimeEntry(name) -> BackupCategory.APPEARANCE_MEDIA
            isRimePersonalFile(name) -> BackupCategory.PERSONAL
            else -> BackupCategory.SETTINGS
        }
    }

    /** 估算当前本机各备份模块的未压缩体积（字节），供备份页直观展示大体积项。 */
    fun estimateLocalSizes(filesDir: File): BackupSizeSummary {
        var settingsBytes = 0L
        var mediaBytes = 0L
        var cellsBytes = 0L
        var personalBytes = 0L
        val all = localBackupFiles(filesDir, BackupOptions(
            includeSettings = true,
            includeAppearanceMedia = true,
            includeCellDictionaries = true,
            includePersonal = true,
            includeClipboard = false,
        ))
        all.forEach { (entryName, file) ->
            val len = runCatching { file.length() }.getOrDefault(0L).coerceAtLeast(0L)
            when (categoryOfArchiveEntry(entryName)) {
                BackupCategory.APPEARANCE_MEDIA -> mediaBytes += len
                BackupCategory.CELL_DICTIONARIES -> cellsBytes += len
                BackupCategory.PERSONAL -> personalBytes += len
                BackupCategory.SETTINGS -> settingsBytes += len
                else -> Unit
            }
        }
        return BackupSizeSummary(settingsBytes, mediaBytes, cellsBytes, personalBytes)
    }

    /** 扫描暂存备份包内各模块的包含情况与体积，供导入弹窗分项勾选；损坏或超预算时直接抛错而非返回半份结果。 */
    fun inspectArchive(archiveFile: File): BackupArchivePreview {
        require(archiveFile.isFile && archiveFile.length() <= MAX_ARCHIVE_BYTES) { "备份文件无效或超过体积上限" }
        var hasSettings = false; var settingsBytes = 0L
        var hasMedia = false; var mediaBytes = 0L
        var hasCells = false; var cellsBytes = 0L
        var hasPersonal = false; var personalBytes = 0L
        var hasClipboard = false; var clipboardBytes = 0L
        val budget = ArchiveBudget()
        ZipInputStream(archiveFile.inputStream().buffered()).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                budget.nextEntry()
                if (!entry.isDirectory) {
                    val size = budget.drain(input, MAX_SINGLE_FILE_BYTES)
                    when (categoryOfArchiveEntry(entry.name)) {
                        BackupCategory.SETTINGS -> { hasSettings = true; settingsBytes += size }
                        BackupCategory.APPEARANCE_MEDIA -> { hasMedia = true; mediaBytes += size }
                        BackupCategory.CELL_DICTIONARIES -> { hasCells = true; cellsBytes += size }
                        BackupCategory.PERSONAL -> { hasPersonal = true; personalBytes += size }
                        BackupCategory.CLIPBOARD -> { hasClipboard = true; clipboardBytes += size }
                        null -> Unit
                    }
                }
                input.closeEntry()
            }
        }
        require(budget.entries > 0) { "备份包为空" }
        return BackupArchivePreview(
            hasSettings = hasSettings, settingsBytes = settingsBytes,
            hasAppearanceMedia = hasMedia, appearanceMediaBytes = mediaBytes,
            hasCellDictionaries = hasCells, cellDictionariesBytes = cellsBytes,
            hasPersonal = hasPersonal, personalBytes = personalBytes,
            hasClipboard = hasClipboard, clipboardBytes = clipboardBytes,
        )
    }

    /** 列出本地备份要写入的文件：条目名 → 源文件（纯 JVM，便于单测）。 */
    internal fun localBackupFiles(filesDir: File, includePersonal: Boolean): List<Pair<String, File>> =
        localBackupFiles(filesDir, BackupOptions(includePersonal = includePersonal))

    /** 按分项开关列出本地备份要写入的文件。 */
    internal fun localBackupFiles(filesDir: File, options: BackupOptions): List<Pair<String, File>> {
        val result = mutableListOf<Pair<String, File>>()
        val rimeDir = File(filesDir, "rime")
        rimeDir.walkTopDown().filter { it.isFile }.forEach { file ->
            val relative = file.relativeTo(rimeDir).path.replace('\\', '/')
            val include = when {
                isAppearanceMediaRimeEntry(relative) -> options.includeAppearanceMedia
                isRimeSettingsFile(relative) -> options.includeSettings
                isRimePersonalFile(relative) -> options.includePersonal
                else -> false
            }
            if (include) result += relative to file
        }
        filesDir.walkTopDown()
            .onEnter { dir ->
                dir == filesDir ||
                    (dir.parentFile == filesDir && dir.name in BACKUP_SUBDIRS) ||
                    (dir.parentFile?.name == "custom_key_sounds" && dir.name == "packs") ||
                    (dir.parentFile?.name == "packs" && dir.parentFile?.parentFile?.name == "custom_key_sounds")
            }
            .filter { it.isFile }
            .forEach { file ->
                val relative = file.relativeTo(filesDir).path.replace('\\', '/')
                val include = when {
                    isClipboardFilesEntry(relative) -> options.includeClipboard
                    isAppearanceMediaFilesEntry(relative) -> options.includeAppearanceMedia
                    isFilesEntry(relative, personal = false) -> options.includeSettings
                    isFilesEntry(relative, personal = true) -> options.includePersonal
                    else -> false
                }
                if (include) result += (META_PREFIX + "files/" + relative) to file
            }
        if (options.includeCellDictionaries) {
            File(filesDir, CELLS_DIR).listFiles().orEmpty()
                .filter { it.isFile && isCellEntry(it.name) }
                .forEach { result += (META_PREFIX + "cells/" + it.name) to it }
        }
        return result.sortedBy { it.first }
    }

    internal fun stripDeviceState(
        json: String,
        preserveBuiltinOnlineStt: Boolean = false,
        includePersonalKeys: Boolean = true,
    ): String {
        val root = org.json.JSONObject(json)
        root.keys().asSequence().toList()
            .filter { key ->
                if (preserveBuiltinOnlineStt && key == SettingsPreferences.KEY_STT_ONLINE_PLUGIN_ID) {
                    val value = root.optJSONObject(key)?.optString("v")
                    value != com.kingzcheung.xime.speech.OnlineSpeechApi.BUILTIN_ID
                } else if (!includePersonalKeys && key in PERSONAL_SETTINGS_KEYS) {
                    true
                } else {
                    key in DEVICE_STATE_KEYS || DEVICE_STATE_PREFIXES.any { key.startsWith(it) }
                }
            }
            .forEach { root.remove(it) }
        return root.toString()
    }

    /**
     * 恢复主设置 `kime_settings` 前的过滤与合并：
     * - 始终剥离设备状态键；
     * - 未勾选「个人词库与学习数据」时剥离个人学习键（如英文纠错拒绝词对）；
     * - 未勾选「外观媒体」时保留目标机当前的贴图、字体、自定义背景、音效索引与活动槽位引用，仅恢复纯色/几何/功能配置。
     */
    internal fun prepareSettingsForRestore(
        incomingJson: String,
        currentJson: String?,
        includePersonalKeys: Boolean,
        includeAppearanceMedia: Boolean,
        includeSettings: Boolean = true,
    ): String {
        val stripped = stripDeviceState(
            incomingJson,
            preserveBuiltinOnlineStt = true,
            includePersonalKeys = includePersonalKeys,
        )
        val root = org.json.JSONObject(stripped)
        val currentRoot = currentJson?.takeIf { it.isNotBlank() }
            ?.let { runCatching { org.json.JSONObject(it) }.getOrNull() }
        if (!includeSettings) {
            val selective = org.json.JSONObject()
            if (includePersonalKeys) {
                PERSONAL_SETTINGS_KEYS.forEach { key ->
                    root.optJSONObject(key)?.let { selective.put(key, it) }
                }
            }
            if (includeAppearanceMedia) {
                APPEARANCE_MEDIA_REF_KEYS.forEach { key ->
                    root.optJSONObject(key)?.let { selective.put(key, it) }
                }
                val incomingTheme = root.optJSONObject("keyboard_theme")?.optString("v")
                val incomingHasBg = root.optJSONObject("custom_theme_image_src")?.optString("v")?.isNotBlank() == true
                if (incomingTheme == com.kingzcheung.xime.ui.theme.CustomImageTheme.ID && incomingHasBg) {
                    root.optJSONObject("keyboard_theme")?.let { selective.put("keyboard_theme", it) }
                }
                val incomingStyleRaw = root.optJSONObject(KeyCustomStyleStore.PREF_KEY)?.optString("v")
                if (incomingStyleRaw != null) {
                    val currentStyleRaw = currentRoot?.optJSONObject(KeyCustomStyleStore.PREF_KEY)?.optString("v")
                    val currentStyle = KeyCustomStyleStore.decode(currentStyleRaw)
                    val incomingStyle = KeyCustomStyleStore.decode(incomingStyleRaw)
                    val merged = KeyCustomStyleStore.mergeSettingsPreservingLocalMedia(
                        incoming = currentStyle,
                        current = incomingStyle,
                    ).copy(enabled = currentStyle.enabled || incomingStyle.enabled)
                    selective.put(
                        KeyCustomStyleStore.PREF_KEY,
                        org.json.JSONObject().put("t", "s").put("v", KeyCustomStyleStore.encode(merged)),
                    )
                }
            }
            return selective.toString()
        }
        if (includeAppearanceMedia) return stripped
        APPEARANCE_MEDIA_REF_KEYS.forEach { root.remove(it) }
        // 若源机启用了「我的图片」但目标机本次未恢复外观媒体且本机无背景图，保留目标机当前主题。
        val incomingTheme = root.optJSONObject("keyboard_theme")?.optString("v")
        if (incomingTheme == com.kingzcheung.xime.ui.theme.CustomImageTheme.ID) {
            val targetHasBg = currentRoot?.optJSONObject("custom_theme_image_src")
                ?.optString("v")?.isNotBlank() == true
            if (!targetHasBg) root.remove("keyboard_theme")
        }
        val incomingStyleRaw = root.optJSONObject(KeyCustomStyleStore.PREF_KEY)?.optString("v")
        if (incomingStyleRaw != null) {
            val currentStyleRaw = currentRoot?.optJSONObject(KeyCustomStyleStore.PREF_KEY)?.optString("v")
            val merged = KeyCustomStyleStore.mergeSettingsPreservingLocalMedia(
                incoming = KeyCustomStyleStore.decode(incomingStyleRaw),
                current = KeyCustomStyleStore.decode(currentStyleRaw),
            )
            root.put(
                KeyCustomStyleStore.PREF_KEY,
                org.json.JSONObject().put("t", "s").put("v", KeyCustomStyleStore.encode(merged)),
            )
        }
        return root.toString()
    }

    /**
     * 恢复悬浮语音键盘配置 `xime_settings` 前的过滤：
     * - 勾选基础设置但未勾选外观媒体时，剔除贴图文件引用键，避免指向目标机不存在的贴图文件；
     * - 未勾选基础设置但勾选外观媒体时，仅恢复贴图文件引用键（配合已恢复的 `studio_skins/` 生效）。
     */
    internal fun prepareFloatingVoicePadPrefsForRestore(
        incomingJson: String,
        includeSettings: Boolean,
        includeAppearanceMedia: Boolean,
    ): String {
        if (includeSettings && includeAppearanceMedia) return incomingJson
        val root = org.json.JSONObject(incomingJson)
        if (!includeSettings) {
            return if (includeAppearanceMedia) {
                keepKeys(incomingJson, FloatingVoicePadPreferences.SKIN_IMAGE_REF_KEYS)
            } else {
                "{}"
            }
        }
        FloatingVoicePadPreferences.SKIN_IMAGE_REF_KEYS.forEach { root.remove(it) }
        return root.toString()
    }

    /** 写本地备份包到 [output]，返回写入的文件数（不含设置 JSON）。[clipboard]：剪贴板记录 JSON，null 不写。[includeSensitivePrefs]：云端上传时置 false，不带 API 密钥等敏感配置。 */
    fun writeLocalBackup(
        context: Context,
        output: OutputStream,
        includePersonal: Boolean,
        clipboard: String? = null,
        includeSensitivePrefs: Boolean = true,
    ): Int = writeLocalBackup(
        context = context,
        output = output,
        options = BackupOptions(includePersonal = includePersonal),
        clipboard = clipboard,
        includeSensitivePrefs = includeSensitivePrefs,
    )

    fun writeLocalBackup(
        context: Context,
        output: OutputStream,
        options: BackupOptions,
        clipboard: String? = null,
        includeSensitivePrefs: Boolean = true,
    ): Int {
        runCatching { com.kingzcheung.xime.stats.TypingStats.flushSync(context) }
        if (options.includeAppearanceMedia || options.includeSettings) {
            // 导出前触发一次 V1 根目录自定义音效自动迁移，避免老版本升级后直接备份漏掉音频。
            runCatching { CustomKeySoundManager.listPacks(context) }
        }
        val files = localBackupFiles(context.filesDir, options)
        require(files.size + 16 <= MAX_ARCHIVE_ENTRIES) {
            "待备份文件数量超过上限（$MAX_ARCHIVE_ENTRIES），请取消勾选部分大体积项后重试"
        }
        var plannedUncompressed = 0L
        for ((_, file) in files) {
            val len = runCatching { file.length() }.getOrDefault(0L).coerceAtLeast(0L)
            require(len <= MAX_SINGLE_FILE_BYTES) {
                "文件 ${file.name} 超过单文件备份上限（${MAX_SINGLE_FILE_BYTES / (1024 * 1024)} MB）"
            }
            plannedUncompressed += len
            require(plannedUncompressed <= MAX_UNCOMPRESSED_TOTAL_BYTES) {
                "备份内容总大小超过 ${MAX_UNCOMPRESSED_TOTAL_BYTES / (1024 * 1024)} MB 上限，请取消勾选部分大体积项后重试"
            }
        }
        val allowSensitive = options.includePersonal && includeSensitivePrefs
        val boundedOut = BoundedCountingOutputStream(output, MAX_ARCHIVE_BYTES)
        ZipOutputStream(boundedOut).use { zos ->
            fun put(name: String, bytes: ByteArray) {
                zos.putNextEntry(ZipEntry(name)); zos.write(bytes); zos.closeEntry()
            }
            put(META_PREFIX + "manifest.json", org.json.JSONObject()
                .put("app", "CJIME")
                .put("format", FORMAT_VERSION)
                .put("versionName", BuildConfig.VERSION_NAME)
                .put("versionCode", BuildConfig.VERSION_CODE)
                .put("createdAt", System.currentTimeMillis())
                .put("personalData", options.includePersonal)
                .put("appearanceMedia", options.includeAppearanceMedia)
                .put("cellDictionaries", options.includeCellDictionaries)
                .toString(2).toByteArray(Charsets.UTF_8))
            val settings = prefsToJson(context.getSharedPreferences(PREFS_NAME_SETTINGS, Context.MODE_PRIVATE))
            put(
                META_PREFIX + "settings.json",
                stripDeviceState(
                    settings,
                    preserveBuiltinOnlineStt = allowSensitive,
                    includePersonalKeys = options.includePersonal,
                ).toByteArray(Charsets.UTF_8),
            )
            SETTINGS_PREFS.forEach { name ->
                val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                if (prefs.all.isNotEmpty()) put(META_PREFIX + "prefs/$name.json", prefsToJson(prefs).toByteArray(Charsets.UTF_8))
            }
            if (options.includeClipboard) {
                CLIPBOARD_PREFS.forEach { name ->
                    val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                    if (prefs.all.isNotEmpty()) put(META_PREFIX + "prefs/$name.json", prefsToJson(prefs).toByteArray(Charsets.UTF_8))
                }
            }
            if (options.includePersonal) {
                PERSONAL_HISTORY_PREFS.forEach { name ->
                    val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                    if (prefs.all.isNotEmpty()) put(META_PREFIX + "prefs/$name.json", prefsToJson(prefs).toByteArray(Charsets.UTF_8))
                }
            }
            if (allowSensitive) {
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
            if (options.includeClipboard) clipboard?.let { put(CLIPBOARD_ENTRY, it.toByteArray(Charsets.UTF_8)) }

            val (_, normalFiles) = files.partition { (name, _) ->
                !name.startsWith(META_PREFIX) && name.substringBefore('/').endsWith(".userdb")
            }
            normalFiles.forEach { (name, file) ->
                zos.putNextEntry(ZipEntry(name))
                file.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
            if (options.includePersonal) {
                // 在词库备份锁内重新枚举并暂存 LevelDB 个人词库文件，避免锁外枚举与锁内复制之间的快照时间差；
                // 压缩与写流仍在锁外执行，避免阻塞按键输入。
                withStagedUserDbSnapshot(File(context.filesDir, "rime"), context.cacheDir) { stagedUserDb ->
                    require(normalFiles.size + stagedUserDb.size + 16 <= MAX_ARCHIVE_ENTRIES) {
                        "待备份文件数量超过上限（$MAX_ARCHIVE_ENTRIES），请取消勾选部分大体积项后重试"
                    }
                    var totalBytes = normalFiles.sumOf { (_, f) -> runCatching { f.length() }.getOrDefault(0L).coerceAtLeast(0L) }
                    stagedUserDb.forEach { (name, stagedFile) ->
                        val len = runCatching { stagedFile.length() }.getOrDefault(0L).coerceAtLeast(0L)
                        require(len <= MAX_SINGLE_FILE_BYTES) {
                            "文件 ${stagedFile.name} 超过单文件备份上限（${MAX_SINGLE_FILE_BYTES / (1024 * 1024)} MB）"
                        }
                        totalBytes += len
                        require(totalBytes <= MAX_UNCOMPRESSED_TOTAL_BYTES) {
                            "备份内容总大小超过 ${MAX_UNCOMPRESSED_TOTAL_BYTES / (1024 * 1024)} MB 上限，请取消勾选部分大体积项后重试"
                        }
                        zos.putNextEntry(ZipEntry(name))
                        stagedFile.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
            }
        }
        Log.i(TAG, "Local backup written: files=${files.size} zipBytes=${boundedOut.written} personal=${options.includePersonal} media=${options.includeAppearanceMedia} cells=${options.includeCellDictionaries}")
        return files.size
    }

    /** 导出到用户选择的文档 Uri。 */
    fun exportTo(context: Context, uri: Uri, includePersonal: Boolean, includeClipboardHistory: Boolean = false): Result<BackupExportReport> =
        exportTo(context, uri, BackupOptions(includePersonal = includePersonal, includeClipboardHistory = includeClipboardHistory))

    fun exportTo(context: Context, uri: Uri, options: BackupOptions): Result<BackupExportReport> {
        var opened = false
        return runCatching {
            val (clipboard, clipboardWarning) = if (options.includeClipboard) {
                clipboardBackupJson(context, options.includeClipboardHistory)
            } else null to null
            val output = context.contentResolver.openOutputStream(uri, "wt") ?: error("无法写入所选位置")
            opened = true
            val count = output.use { writeLocalBackup(context, it, options, clipboard) }
            BackupExportReport(fileCount = count, clipboardWarning = clipboardWarning)
        }.onFailure {
            Log.e(TAG, "exportTo failed", it)
            if (opened) {
                // 写到一半超限或中断时尽力删除半截 SAF 文档，避免留下一份打不开的损坏包。
                runCatching {
                    if (!android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri)) {
                        context.contentResolver.delete(uri, null, null)
                    }
                }
            }
        }
    }

    /** 备份包字节（WebDAV 上传用，默认剔除在线语音 API 密钥等敏感配置）。 */
    fun archiveBytes(
        context: Context,
        includePersonal: Boolean,
        includeClipboardHistory: Boolean,
        includeSensitivePrefs: Boolean = false,
    ): ByteArray = archiveBytes(
        context = context,
        options = BackupOptions(includePersonal = includePersonal, includeClipboardHistory = includeClipboardHistory),
        includeSensitivePrefs = includeSensitivePrefs,
    )

    fun archiveBytes(
        context: Context,
        options: BackupOptions,
        includeSensitivePrefs: Boolean = false,
    ): ByteArray {
        val (clipboard, _) = if (options.includeClipboard) {
            clipboardBackupJson(context, options.includeClipboardHistory)
        } else null to null
        return java.io.ByteArrayOutputStream().also {
            writeLocalBackup(context, it, options, clipboard, includeSensitivePrefs = includeSensitivePrefs)
        }.toByteArray()
    }

    /** 流式写出备份包到临时文件（供 WebDAV 流式上传，避免把大包整份放进堆内存）。 */
    fun writeArchiveToFile(
        context: Context,
        targetFile: File,
        options: BackupOptions,
        includeSensitivePrefs: Boolean = false,
        failOnClipboardError: Boolean = false,
    ): File {
        val (clipboard, clipboardWarning) = if (options.includeClipboard) {
            clipboardBackupJson(context, options.includeClipboardHistory)
        } else null to null
        if (failOnClipboardError && clipboardWarning != null) {
            throw IllegalStateException(clipboardWarning)
        }
        targetFile.outputStream().buffered().use { out ->
            writeLocalBackup(context, out, options, clipboard, includeSensitivePrefs = includeSensitivePrefs)
        }
        return targetFile
    }

    /** 从别处（WebDAV）下载的备份包：太大或不是 CJ输入法 备份时拒绝，和 [readBackup] 同一条规矩。 */
    fun checkDownloadedBackup(bytes: ByteArray): ByteArray {
        require(bytes.size <= MAX_ARCHIVE_BYTES) { "备份文件过大" }
        require(isCyimeBackup(bytes)) { unrecognizedBackupMessage(bytes, downloaded = true) }
        return bytes
    }

    /** 校验流式下载到本地缓存的云端备份文件，不把整个 ZIP 读入内存。 */
    fun checkDownloadedBackup(archiveFile: File): File {
        require(archiveFile.isFile && archiveFile.length() <= MAX_ARCHIVE_BYTES) { "备份文件过大" }
        require(isCyimeBackup(archiveFile)) { unrecognizedBackupMessage(archiveFile, downloaded = true) }
        return archiveFile
    }

    /** 清扫上次异常退出遗留在 cacheDir 中超过 [maxAgeMs] 的暂存备份包，避免长期占用存储。 */
    fun cleanupStalePendingBackups(cacheDir: File, maxAgeMs: Long = 60L * 60_000L) {
        val now = System.currentTimeMillis()
        runCatching {
            cacheDir.listFiles { f ->
                f.isFile && (f.name.startsWith("pending-backup-") || f.name.startsWith("webdav-backup-")) &&
                    f.name.endsWith(".zip") && (now - f.lastModified() > maxAgeMs)
            }?.forEach { it.delete() }
        }
    }

    /** 流式暂存用户选择的备份包到私有缓存文件，避免大型备份占满应用堆内存；不是 CJ输入法 备份时拒绝并清理暂存。 */
    fun stageBackup(context: Context, uri: Uri): Result<File> {
        cleanupStalePendingBackups(context.cacheDir)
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
            require(isCyimeBackup(staged)) { unrecognizedBackupMessage(staged) }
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
        require(isCyimeBackup(bytes)) { unrecognizedBackupMessage(bytes) }
        bytes
    }

    private const val MAX_JSON_PROBE_BYTES = 4 * 1024 * 1024

    internal fun isSkinPackageZip(bytes: ByteArray): Boolean = runCatching {
        isSkinPackageZip(bytes.inputStream())
    }.getOrDefault(false)

    internal fun isSkinPackageZip(archiveFile: File): Boolean = runCatching {
        isSkinPackageZip(archiveFile.inputStream().buffered())
    }.getOrDefault(false)

    private fun isSkinPackageZip(input: java.io.InputStream): Boolean {
        var hasManifest = false
        var hasBackupMeta = false
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = incomingEntry(entry.name) ?: continue
                if (name == META_PREFIX + "settings.json") hasBackupMeta = true
                if (name == "manifest.json") hasManifest = true
            }
        }
        return hasManifest && !hasBackupMeta
    }

    private val KEY_BACKUP_MARKER_REGEX = Regex(""""format"\s*:\s*"cyime-key-settings"""")
    private val PORTABLE_SCHEMA_REGEX = Regex(""""schema"\s*:\s*\d+""")
    private val PORTABLE_PHRASES_REGEX = Regex(""""phrases"\s*:\s*\[""")

    /**
     * 流式探测输入流是否为 JSON 备份（自定义按键或跨端备份）：
     * 非 `{` 开头（如 ZIP `PK` 头）在首批非空白字节即返回 `null`；固定 8 KB 窗口扫描，支持任意大小 JSON。
     */
    internal fun probeJsonBackupKind(
        input: java.io.InputStream,
        maxScanBytes: Long = MAX_JSON_PROBE_BYTES.toLong(),
    ): String? {
        val chunk = ByteArray(8 * 1024)
        var startedJson = false
        var bomState = 0
        var scanned = 0L
        var tail = ""
        var sawSchema = false
        var sawPhrases = false
        while (scanned < maxScanBytes) {
            val toRead = minOf(chunk.size.toLong(), maxScanBytes - scanned).toInt()
            val n = input.read(chunk, 0, toRead)
            if (n < 0) break
            if (n == 0) continue
            var offset = 0
            if (!startedJson) {
                while (offset < n) {
                    val b = chunk[offset].toInt() and 0xFF
                    if (bomState == 0 && b == 0xEF) { bomState = 1; offset++; continue }
                    if (bomState == 1 && b == 0xBB) { bomState = 2; offset++; continue }
                    if (bomState == 2 && b == 0xBF) { bomState = 3; offset++; continue }
                    if (bomState in 1..2) return null
                    bomState = 3
                    if (b == ' '.code || b == '\n'.code || b == '\r'.code || b == '\t'.code) {
                        offset++
                        continue
                    }
                    if (b != '{'.code) return null
                    startedJson = true
                    break
                }
            }
            scanned += n
            if (!startedJson) continue
            val piece = tail + String(chunk, offset, n - offset, Charsets.UTF_8)
            if (KEY_BACKUP_MARKER_REGEX.containsMatchIn(piece)) return "cyime-key-settings"
            if (!sawSchema && PORTABLE_SCHEMA_REGEX.containsMatchIn(piece)) sawSchema = true
            if (!sawPhrases && PORTABLE_PHRASES_REGEX.containsMatchIn(piece)) sawPhrases = true
            if (sawSchema && sawPhrases) return "cyime-portable"
            tail = if (piece.length > 128) piece.substring(piece.length - 128) else piece
        }
        return null
    }

    internal fun unrecognizedBackupMessage(bytes: ByteArray, downloaded: Boolean = false): String {
        if (isSkinPackageZip(bytes)) {
            return "所选文件是「皮肤与布局配置包」，请使用页面中的「导入皮肤/布局配置包」入口"
        }
        return unrecognizedMessageForKind(probeJsonBackupKind(bytes.inputStream()), downloaded)
    }

    internal fun unrecognizedBackupMessage(archiveFile: File, downloaded: Boolean = false): String {
        if (isSkinPackageZip(archiveFile)) {
            return "所选文件是「皮肤与布局配置包」，请使用页面中的「导入皮肤/布局配置包」入口"
        }
        val kind = if (archiveFile.isFile && archiveFile.length() > 0L) {
            runCatching { archiveFile.inputStream().buffered().use { probeJsonBackupKind(it) } }.getOrNull()
        } else null
        return unrecognizedMessageForKind(kind, downloaded)
    }

    private fun unrecognizedMessageForKind(kind: String?, downloaded: Boolean): String = when (kind) {
        "cyime-key-settings" -> "所选文件是「自定义按键备份」（JSON），暂不支持在完整备份恢复中导入"
        "cyime-portable" -> "所选文件是「跨端备份」（JSON），暂不支持在完整备份恢复中导入"
        else -> if (downloaded) "这个文件不是 CJ输入法 备份" else "所选文件不是 CJ输入法 备份"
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

    /** 从暂存文件恢复备份并在结束时清理暂存，保持低堆内存峰值；若重部署失败则自动回滚至恢复前状态。 */
    suspend fun importBackup(
        context: Context,
        archiveFile: File,
        options: BackupOptions = BackupOptions(includePersonal = true),
    ): Result<BackupImportReport> {
        val rollbackOptions = options.copy(includeClipboard = false, includeClipboardHistory = false)
        val rollbackSnapshot = runCatching {
            val dir = File(context.cacheDir, "backup-rollback").apply { mkdirs() }
            val file = File(dir, "pre-restore-${System.nanoTime()}.zip")
            writeArchiveToFile(context, file, rollbackOptions, includeSensitivePrefs = true)
        }.getOrNull()
        return try {
            restoreArchive(context, archiveFile, options).onFailure { return Result.failure(it) }
            finalizeImport(context, rollbackSnapshot, rollbackOptions) {
                if (options.includeClipboard) {
                    importClipboardEntry(context) { readClipboardEntry(archiveFile) }
                } else ClipboardRestoreStatus.Absent
            }
        } finally {
            discardStagedBackup(archiveFile)
            rollbackSnapshot?.delete()
        }
    }

    /** 恢复后重新部署 Rime 并刷新自定义布局缓存，使设置立即生效；若重部署失败则自动回滚至恢复前状态。 */
    suspend fun importBackup(
        context: Context,
        bytes: ByteArray,
        options: BackupOptions = BackupOptions(includePersonal = true),
    ): Result<BackupImportReport> {
        val rollbackOptions = options.copy(includeClipboard = false, includeClipboardHistory = false)
        val rollbackSnapshot = runCatching {
            val dir = File(context.cacheDir, "backup-rollback").apply { mkdirs() }
            val file = File(dir, "pre-restore-${System.nanoTime()}.zip")
            writeArchiveToFile(context, file, rollbackOptions, includeSensitivePrefs = true)
        }.getOrNull()
        return try {
            restoreArchive(context, bytes, options).onFailure { return Result.failure(it) }
            finalizeImport(context, rollbackSnapshot, rollbackOptions) {
                if (options.includeClipboard) {
                    importClipboardEntry(context) { readClipboardEntry(bytes) }
                } else ClipboardRestoreStatus.Absent
            }
        } finally {
            rollbackSnapshot?.delete()
        }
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

    private fun reloadRestoredCaches(context: Context) {
        runCatching { CustomKeyboardLayouts.load(context) }
            .onFailure { Log.w(TAG, "reload custom layouts failed", it) }
        runCatching { com.kingzcheung.xime.clipboard.ClipboardFavoriteStore.getInstance(context).reload() }
            .onFailure { Log.w(TAG, "reload clipboard favorites failed", it) }
        runCatching { com.kingzcheung.xime.stats.TypingStats.reload(context) }
            .onFailure { Log.w(TAG, "reload typing stats failed", it) }
        // 刷新本地学习/联想/滑行校准内存缓存，防止旧内存状态写回覆盖刚恢复的磁盘文件。
        runCatching { com.kingzcheung.xime.association.AssociationManager.reloadLearning() }
            .onFailure { Log.w(TAG, "reload association learning failed", it) }
        runCatching { com.kingzcheung.xime.association.PersonalAssociationBooster.reload(context.filesDir) }
            .onFailure { Log.w(TAG, "reload personal association booster failed", it) }
        runCatching { com.kingzcheung.xime.glide.PersonalGlideCalibration.reload(context.filesDir) }
            .onFailure { Log.w(TAG, "reload personal glide calibration failed", it) }
        runCatching { com.kingzcheung.xime.glide.T9GlideMemory.reload(context.filesDir) }
            .onFailure { Log.w(TAG, "reload t9 glide memory failed", it) }
        runCatching { com.kingzcheung.xime.keyboard.PersonalTapCalibration.reload(context.filesDir) }
            .onFailure { Log.w(TAG, "reload personal tap calibration failed", it) }
        // 刷新视觉工坊贴图/字体缓存、槽位摘要缓存、基础主题与按键配置，确保恢复后立即生效。
        runCatching { StudioSkinImageManager.clearMemoryCache() }
            .onFailure { Log.w(TAG, "clear studio skin cache failed", it) }
        runCatching { StudioSkinPackageManager.invalidateSavedSlotsCache() }
            .onFailure { Log.w(TAG, "invalidate saved skin slots cache failed", it) }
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
        runCatching { FloatingVoicePadPreferences.notifyChanged() }
            .onFailure { Log.w(TAG, "notify floating voice pad reload failed", it) }
        runCatching { CustomKeySoundManager.bumpRevision(context) }
            .onFailure { Log.w(TAG, "bump custom key sound revision failed", it) }
        runCatching { com.kingzcheung.xime.clipboard.ClipboardImages.getInstance(context).refresh() }
            .onFailure { Log.w(TAG, "refresh clipboard images failed", it) }
        // 自定义双拼只备份键位表，方案文件按它重新生成。
        runCatching { DoublePinyinSchemes.install(context, SchemaManager.getRimeDir(context)) }
            .onFailure { Log.w(TAG, "regenerate double pinyin schemes failed", it) }
    }

    private suspend fun finalizeImport(
        context: Context,
        rollbackSnapshot: File?,
        rollbackOptions: BackupOptions,
        importClipboard: suspend () -> ClipboardRestoreStatus,
    ): Result<BackupImportReport> {
        reloadRestoredCaches(context)
        val deployed = runCatching { com.kingzcheung.xime.rime.RimeConfigHelper.redeploy(context) }.getOrDefault(false)
        if (!deployed) {
            val rolledBack = rollbackSnapshot != null && rollbackSnapshot.isFile && runCatching {
                restoreArchive(context, rollbackSnapshot, rollbackOptions).isSuccess && run {
                    reloadRestoredCaches(context)
                    com.kingzcheung.xime.rime.RimeConfigHelper.redeploy(context)
                }
            }.getOrDefault(false)
            val suffix = if (rolledBack) "（已自动回滚至恢复前状态）" else "，请在方案设置中重新部署"
            return Result.failure(Exception("输入方案重新部署失败$suffix"))
        }
        // 仅在文件、配置加载与引擎部署全部成功后合并剪贴板记录。
        val clipboardStatus = importClipboard()
        return Result.success(BackupImportReport(clipboardStatus = clipboardStatus))
    }

    /** 校验 zip 条目路径并解压覆盖（rime 文件 + META 元数据路由），Android 入口。 */
    fun restoreArchive(
        context: Context,
        bytes: ByteArray,
        options: BackupOptions = BackupOptions(includePersonal = true),
    ): Result<Unit> =
        restoreArchiveInternal(context, options) { filesDir, store ->
            BackupRestoreTransaction.restore(filesDir, store, bytes, options)
        }

    fun restoreArchive(
        context: Context,
        archiveFile: File,
        options: BackupOptions = BackupOptions(includePersonal = true),
    ): Result<Unit> =
        restoreArchiveInternal(context, options) { filesDir, store ->
            BackupRestoreTransaction.restore(filesDir, store, archiveFile, options)
        }

    private fun restoreArchiveInternal(
        context: Context,
        options: BackupOptions,
        execute: (File, BackupPreferenceStore) -> Result<Unit>,
    ): Result<Unit> {
        val filesDir = context.filesDir
        val store = object : BackupPreferenceStore {
            override fun validate(json: ByteArray) { parsePrefs(json) }
            override fun snapshot(name: String) = prefsToJson(context.getSharedPreferences(name, Context.MODE_PRIVATE)).toByteArray()
            override fun restore(name: String, json: ByteArray, replace: Boolean) {
                val targetPrefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                // 回滚快照（replace）原样写回；正常恢复按开关过滤设备状态、个人学习键与未恢复的媒体引用。
                val data = when {
                    replace -> json
                    name == PREFS_NAME_SETTINGS -> prepareSettingsForRestore(
                        incomingJson = json.toString(Charsets.UTF_8),
                        currentJson = prefsToJson(targetPrefs),
                        includePersonalKeys = options.includePersonal,
                        includeAppearanceMedia = options.includeAppearanceMedia,
                        includeSettings = options.includeSettings,
                    ).toByteArray(Charsets.UTF_8)
                    name == FloatingVoicePadPreferences.PREFS_NAME -> prepareFloatingVoicePadPrefsForRestore(
                        incomingJson = json.toString(Charsets.UTF_8),
                        includeSettings = options.includeSettings,
                        includeAppearanceMedia = options.includeAppearanceMedia,
                    ).toByteArray(Charsets.UTF_8)
                    // 只认允许的键，备份包写不进固定条目
                    name in PARTIAL_PREFS -> keepKeys(json.toString(Charsets.UTF_8), PARTIAL_PREFS.getValue(name)).toByteArray(Charsets.UTF_8)
                    else -> json
                }
                restorePrefsJson(targetPrefs, data, replace)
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

    /**
     * 在 [com.kingzcheung.xime.rime.RimeEngine.withPersonalBackupLock] 保护下重新枚举并复制
     * rime 目录中各 `.userdb` 文件夹内有效数据文件（跳过 LOCK / LOG / LOG.old）到临时快照目录，
     * 释放锁后再把暂存列表交给 [block] 执行压缩或上传，结束后统一清理临时目录。
     */
    internal inline fun <T> withStagedUserDbSnapshot(
        rimeDir: File,
        cacheDir: File,
        block: (List<Pair<String, File>>) -> T,
    ): T {
        val snapshotDir = File(cacheDir, "userdb-backup-${java.util.UUID.randomUUID()}")
        return try {
            val staged = com.kingzcheung.xime.rime.RimeEngine.getInstance().withPersonalBackupLock {
                if (!rimeDir.isDirectory) return@withPersonalBackupLock emptyList()
                val candidates = rimeDir.listFiles().orEmpty()
                    .filter { it.isDirectory && it.name.endsWith(".userdb") }
                    .sortedBy { it.name }
                    .flatMap { dbDir ->
                        dbDir.walkTopDown()
                            .filter { it.isFile }
                            .map { file -> file.relativeTo(rimeDir).path.replace('\\', '/') to file }
                            .filter { (rel, _) -> rel.substringAfterLast('/') !in setOf("LOCK", "LOG", "LOG.old") }
                            .sortedBy { it.first }
                            .toList()
                    }
                if (candidates.isEmpty()) return@withPersonalBackupLock emptyList()
                check(snapshotDir.mkdirs()) { "无法创建词库备份暂存目录" }
                candidates.mapIndexedNotNull { idx, (rel, file) ->
                    if (!file.isFile) null else {
                        val copy = File(snapshotDir, "db-$idx")
                        file.copyTo(copy, overwrite = true)
                        rel to copy
                    }
                }
            }
            block(staged)
        } finally {
            runCatching { snapshotDir.deleteRecursively() }
        }
    }

    /** 文件管理导出的设置条目；插件配置可能含密码，插件及其注册表一律不打包。 */
    internal fun collectMetaEntries(
        context: Context,
        includePersonal: Boolean = false,
    ): List<Pair<String, ByteArray>> {
        val entries = mutableListOf<Pair<String, ByteArray>>()
        val settingsPrefs = context.getSharedPreferences(PREFS_NAME_SETTINGS, Context.MODE_PRIVATE)
        entries += (META_PREFIX + "settings.json") to
            stripDeviceState(
                prefsToJson(settingsPrefs),
                preserveBuiltinOnlineStt = false,
                includePersonalKeys = includePersonal,
            ).toByteArray(Charsets.UTF_8)
        return entries
    }
}
