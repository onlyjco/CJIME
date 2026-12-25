package com.kingzcheung.xime.settings

import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream

internal interface BackupPreferenceStore {
    fun validate(json: ByteArray)
    fun snapshot(name: String): ByteArray
    fun restore(name: String, json: ByteArray, replace: Boolean = false)
}

/** Validate the complete archive, then commit files and preferences with rollback. */
internal object BackupRestoreTransaction {
    @Synchronized
    fun restore(
        filesDir: File,
        preferences: BackupPreferenceStore,
        bytes: ByteArray,
        options: BackupManager.BackupOptions = BackupManager.BackupOptions(includePersonal = true),
    ): Result<Unit> =
        restoreInternal(filesDir, preferences, options) { bytes.inputStream() }

    @Synchronized
    fun restore(
        filesDir: File,
        preferences: BackupPreferenceStore,
        archiveFile: File,
        options: BackupManager.BackupOptions = BackupManager.BackupOptions(includePersonal = true),
    ): Result<Unit> =
        restoreInternal(filesDir, preferences, options) { archiveFile.inputStream().buffered() }

    private fun restoreInternal(
        filesDir: File,
        preferences: BackupPreferenceStore,
        options: BackupManager.BackupOptions,
        openStream: () -> InputStream,
    ): Result<Unit> {
        val staging = File(filesDir, ".restore-${UUID.randomUUID()}")
        val changes = mutableListOf<Pair<File, File>>()
        val oldFiles = linkedMapOf<File, File?>()
        val settings = linkedMapOf<String, ByteArray>()
        val oldSettings = linkedMapOf<String, ByteArray>()
        val newerCustomTargets = hashSetOf<File>()
        var preserveRecovery = false
        fun target(base: File, relative: String): File {
            require(relative.isNotBlank() && !relative.startsWith("/") && !relative.contains('\\') &&
                !Regex("^[A-Za-z]:").containsMatchIn(relative) && relative.split('/').none { it == ".." }) {
                "备份包包含非法路径: $relative"
            }
            val file = File(base, relative).canonicalFile
            require(file.path.startsWith(base.canonicalPath + File.separator)) { "备份包路径越界: $relative" }
            return file
        }
        try {
            check(staging.mkdirs()) { "无法创建恢复暂存目录" }
            var count = 0
            var stagedBytes = 0L
            val seen = hashSetOf<String>()
            val budget = BackupManager.ArchiveBudget()
            ZipInputStream(openStream()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    budget.nextEntry()
                    if (entry.isDirectory) { input.closeEntry(); continue }
                    // 以后的版本写的备份包用新前缀，当成这一版的
                    val name = BackupManager.incomingEntry(entry.name)
                    require(seen.add(name)) { "备份包包含重复条目: $name" }
                    val category = BackupManager.categoryOfArchiveEntry(name)
                    val selected = category == null || options.accepts(category)
                    val rel = name.removePrefix(BackupManager.META_PREFIX)
                    val metadata = name.startsWith(BackupManager.META_PREFIX)
                    val prefsName = when {
                        metadata && rel == "settings.json" -> "kime_settings"
                        metadata && rel.startsWith("plugin_configs/") && rel.endsWith(".json") -> {
                            // 拒绝路径穿越，但不再恢复已废弃且明文存储的 v1 插件配置（S-02）。
                            val id = rel.removePrefix("plugin_configs/").removeSuffix(".json")
                            require(id.isNotBlank() && !id.contains('/') && !id.contains('\\') && id != "..") {
                                "插件配置标识无效"
                            }
                            null
                        }
                        metadata && rel.startsWith("prefs/") && rel.endsWith(".json") ->
                            rel.removePrefix("prefs/").removeSuffix(".json")
                                .takeIf {
                                    it in BackupManager.SETTINGS_PREFS ||
                                        it in BackupManager.CLIPBOARD_PREFS ||
                                        it in BackupManager.PERSONAL_PREFS ||
                                        it in BackupManager.PERSONAL_HISTORY_PREFS ||
                                        it in BackupManager.PARTIAL_PREFS
                                }
                        else -> null
                    }
                    if (prefsName != null) {
                        val needSettingsSelectively = metadata && rel == "settings.json" &&
                            (options.includeSettings || options.includeAppearanceMedia || options.includePersonal)
                        val needVoicePadMediaSelectively = prefsName == FloatingVoicePadPreferences.PREFS_NAME &&
                            options.includeAppearanceMedia
                        if (selected || needSettingsSelectively || needVoicePadMediaSelectively) {
                            val data = budget.readBytes(input, BackupManager.MAX_PREFS_ENTRY_BYTES)
                            preferences.validate(data)
                            // 主设置的值里以后的版本换了名字的，换回这一版的
                            settings[prefsName] = if (metadata && rel == "settings.json") NewerBackupNames.incomingSettings(data) else data
                        } else {
                            budget.drain(input, BackupManager.MAX_PREFS_ENTRY_BYTES)
                        }
                    } else {
                        // 以后的版本写的键盘配置文件（新文件名）落到这一版的名字上
                        val newerCustom = !metadata && name == NewerBackupNames.KEYBOARD_CUSTOM_FILE
                        val allowedRimeRoot = newerCustom ||
                            BackupManager.isRimeSettingsFile(name) ||
                            BackupManager.isRimePersonalFile(name)
                        val destination = when {
                            !metadata -> {
                                val resolved = target(
                                    File(filesDir, "rime"),
                                    if (newerCustom) KeysConfigHelper.XIME_CUSTOM_CONFIG_FILE else name,
                                )
                                // 仅恢复与导出白名单一致的设置/个人数据文件，禁止借普通备份包篡改 default.yaml / xime.yaml / *.lua（S-02）。
                                if (allowedRimeRoot) resolved else null
                            }
                            rel == "plugins.xml" -> null
                            rel.startsWith("plugins/") -> {
                                // 仍校验路径防穿越，但忽略已废弃的 v1 插件包写盘恢复（S-02）。
                                target(File(filesDir, "plugins"), rel.removePrefix("plugins/"))
                                null
                            }
                            rel.startsWith("files/") -> rel.removePrefix("files/").let { path ->
                                if (BackupManager.isTempBackupJunk(path)) {
                                    null
                                } else {
                                    require(BackupManager.isFilesEntry(path, personal = true)) { "备份包包含未知文件: $path" }
                                    target(filesDir, path)
                                }
                            }
                            rel.startsWith("cells/") -> rel.removePrefix("cells/").let { file ->
                                require(BackupManager.isCellEntry(file)) { "备份包包含未知文件: $file" }
                                target(File(filesDir, BackupManager.CELLS_DIR), file)
                            }
                            else -> null
                        }
                        if (destination != null && selected) {
                            val clash = changes.indexOfFirst { it.first == destination }
                            // 键盘配置新旧两个名字都在：这一版读的是自己名字的那个，留它，新名字的那个不收。
                            require(clash < 0 || newerCustom || destination in newerCustomTargets) { "备份包目标重复" }
                            if (clash < 0 || !newerCustom) {
                                if (clash >= 0) changes.removeAt(clash)
                                if (newerCustom) newerCustomTargets += destination
                                val staged = File(staging, "new-$count")
                                val copied = staged.outputStream().buffered().use { out ->
                                    budget.copyTo(input, out, BackupManager.MAX_SINGLE_FILE_BYTES)
                                }
                                stagedBytes += copied
                                changes += destination to staged
                            } else {
                                budget.drain(input, BackupManager.MAX_SINGLE_FILE_BYTES)
                            }
                        } else {
                            budget.drain(input, BackupManager.MAX_SINGLE_FILE_BYTES)
                        }
                    }
                    count++
                    input.closeEntry()
                }
            }
            require(count > 0) { "备份包为空" }
            // 提交前检查剩余空间是否足够存放旧文件回滚副本与覆盖写入，避免半途写满存储。
            val existingOldBytes = changes.sumOf { (dest, _) ->
                if (dest.isFile) dest.length().coerceAtLeast(0L) else 0L
            }
            val usable = runCatching { filesDir.usableSpace }.getOrDefault(0L)
            if (usable > 0L) {
                val needed = stagedBytes + existingOldBytes + 4L * 1024 * 1024
                check(usable >= needed) {
                    "设备剩余存储空间不足，无法安全恢复（约需 ${needed / (1024 * 1024) + 1} MB）"
                }
            }
            settings.keys.forEach { oldSettings[it] = preferences.snapshot(it) }
            changes.forEachIndexed { index, (destination, _) ->
                require(!destination.exists() || destination.isFile) { "恢复目标不是文件: ${destination.name}" }
                oldFiles[destination] = if (destination.exists()) File(staging, "old-$index").also {
                    destination.copyTo(it)
                } else null
            }
            // 备份里带了的用户词库（leveldb 目录）整个换成备份里的：本机多出来的 .log/.ldb/MANIFEST 不删的话，
            // leveldb 打开时会把多出来的 .log 重放回去，恢复后的词库又带上备份之后学的词（11-04 平板实测）。
            val rimeDir = File(filesDir, "rime").canonicalFile
            val restored = changes.map { it.first }.toSet()
            val strays = changes.map { it.first.parentFile }
                .filter { it.name.endsWith(".userdb") && it.parentFile?.canonicalFile == rimeDir }
                .distinct()
                .flatMap { dir -> dir.listFiles().orEmpty().filter { it.isFile && it !in restored && it.name !in LEVELDB_RUNTIME } }
            val removed = strays.mapIndexed { index, file -> file to File(staging, "stray-$index").also { file.copyTo(it) } }
            try {
                changes.forEach { (destination, staged) ->
                    check(destination.parentFile.isDirectory || destination.parentFile.mkdirs()) { "无法创建恢复目录" }
                    staged.copyTo(destination, overwrite = true)
                }
                strays.forEach { check(!it.exists() || it.delete()) { "无法清理旧词库文件: ${it.name}" } }
                settings.forEach { (name, data) -> preferences.restore(name, data) }
            } catch (failure: Exception) {
                oldFiles.entries.toList().asReversed().forEach { (destination, old) ->
                    try {
                        if (old == null) { if (destination.isFile) check(destination.delete()) }
                        else old.copyTo(destination, overwrite = true)
                    } catch (rollback: Exception) { failure.addSuppressed(rollback); preserveRecovery = true }
                }
                removed.forEach { (file, copy) ->
                    try { if (!file.exists()) copy.copyTo(file) }
                    catch (rollback: Exception) { failure.addSuppressed(rollback); preserveRecovery = true }
                }
                oldSettings.forEach { (name, data) ->
                    try { preferences.restore(name, data, replace = true) }
                    catch (rollback: Exception) { failure.addSuppressed(rollback); preserveRecovery = true }
                }
                throw failure
            }
            return Result.success(Unit)
        } catch (failure: Exception) {
            return Result.failure(failure)
        } finally {
            // Only this transaction's unique, app-private directory may be deleted.
            if (!preserveRecovery) staging.deleteRecursively()
        }
    }

    /** leveldb 的锁和运行日志不是数据，备份里也不带（见 [BackupManager.isRimePersonalFile]），留着不动。 */
    private val LEVELDB_RUNTIME = setOf("LOCK", "LOG", "LOG.old")
}
