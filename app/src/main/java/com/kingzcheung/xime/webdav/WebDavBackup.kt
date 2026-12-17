package com.kingzcheung.xime.webdav

import android.content.Context
import com.kingzcheung.xime.settings.BackupManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** WebDAV 上的备份：上传「导出备份」同一个包，列出、下载恢复、删除。都在后台线程调。 */
object WebDavBackup {
    const val DIR = "backups/"
    private const val PREFIX = "CJ输入法备份-"
    private const val AUTO_PREFIX = "CJ输入法自动备份-"
    private val uploadLock = Any()

    data class Entry(val name: String, val size: Long, val modifiedAt: Long)

    fun fileName(now: Date = Date()): String =
        PREFIX + SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.ROOT).format(now) + ".zip"

    fun autoFileName(now: Date = Date()): String =
        AUTO_PREFIX + SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.ROOT).format(now) + ".zip"

    fun isAutoBackupName(name: String): Boolean =
        name.startsWith(AUTO_PREFIX) && name.endsWith(".zip", ignoreCase = true)

    /** 选出超过保留上限的旧自动备份（永远不动手动上传的备份）；返回待删条目。 */
    internal fun selectAutoBackupsToDelete(entries: List<Entry>, keepCount: Int): List<Entry> {
        if (keepCount <= 0) return emptyList()
        val autoSorted = entries
            .filter { isAutoBackupName(it.name) }
            .sortedWith(compareByDescending<Entry> { it.modifiedAt }.thenByDescending { it.name })
        return if (autoSorted.size <= keepCount) emptyList() else autoSorted.drop(keepCount)
    }

    /** 上传一份新备份（流式打包至临时文件并流式 PUT），返回文件名（云端上传默认剥离在线语音 API 密钥等敏感配置）。 */
    fun upload(
        context: Context,
        includePersonal: Boolean,
        includeClipboardHistory: Boolean,
        includeAppearanceMedia: Boolean = com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context)
            .getBoolean("backup_include_appearance_media", true),
        includeCellDictionaries: Boolean = com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context)
            .getBoolean("backup_include_cell_dictionaries", true),
        targetName: String = fileName(),
    ): String = synchronized(uploadLock) {
        BackupManager.cleanupStalePendingBackups(context.cacheDir)
        val options = BackupManager.BackupOptions(
            includeSettings = true,
            includeAppearanceMedia = includeAppearanceMedia,
            includeCellDictionaries = includeCellDictionaries,
            includePersonal = includePersonal,
            includeClipboard = true,
            includeClipboardHistory = includeClipboardHistory,
        )
        val staged = java.io.File(context.cacheDir, "webdav-backup-up-${java.util.UUID.randomUUID()}.zip")
        try {
            BackupManager.writeArchiveToFile(
                context = context,
                targetFile = staged,
                options = options,
                includeSensitivePrefs = false,
                failOnClipboardError = true,
            )
            val response = WebDavClient(WebDav.config(context)).putFile(DIR + targetName, staged, "application/zip")
            if (!response.ok) throw DavException(davStatusMessage(response.status), response.status)
            targetName
        } finally {
            BackupManager.discardStagedBackup(staged)
        }
    }

    /** 按保留份数清理云端最早的自动备份（仅清理 `CJIME自动备份-*.zip`，绝不删除手动备份）。 */
    fun pruneOldAutoBackups(context: Context, keepCount: Int): Int {
        if (keepCount <= 0) return 0
        val toDelete = selectAutoBackupsToDelete(list(context), keepCount)
        var deleted = 0
        for (entry in toDelete) {
            if (runCatching { delete(context, entry.name) }.isSuccess) deleted++
        }
        return deleted
    }

    /** 远端的备份，新的在前。 */
    fun list(context: Context): List<Entry> = WebDavClient(WebDav.config(context)).list(DIR)
        .filter { it.name.endsWith(".zip", ignoreCase = true) }
        .map { Entry(it.name, it.size, it.modifiedAt) }
        .sortedWith(compareByDescending<Entry> { it.modifiedAt }.thenByDescending { it.name })

    /** 流式下载一份备份到私有暂存文件，边下边校验体积，校验通过后交给 [BackupManager.importBackup]。 */
    fun downloadToFile(context: Context, name: String): java.io.File {
        BackupManager.cleanupStalePendingBackups(context.cacheDir)
        val config = WebDav.config(context)
        val staged = java.io.File(context.cacheDir, "webdav-backup-dl-${java.util.UUID.randomUUID()}.zip")
        return try {
            val status = WebDavClient(config).downloadToFile(
                url = config.resolve(DIR + name),
                target = staged,
                maxBytes = BackupManager.MAX_ARCHIVE_BYTES,
            )
            if (status !in 200..299) throw DavException(davStatusMessage(status), status)
            BackupManager.checkDownloadedBackup(staged)
        } catch (t: Throwable) {
            BackupManager.discardStagedBackup(staged)
            throw t
        }
    }

    /** 兼容旧调用：下载一份备份字节。 */
    fun download(context: Context, name: String): ByteArray {
        val file = downloadToFile(context, name)
        return try {
            file.readBytes()
        } finally {
            BackupManager.discardStagedBackup(file)
        }
    }

    fun delete(context: Context, name: String) {
        val config = WebDav.config(context)
        val status = WebDavClient(config).request("DELETE", config.resolve(DIR + name)).status
        if (status !in 200..299 && status != 404) throw DavException(davStatusMessage(status), status)
    }
}
