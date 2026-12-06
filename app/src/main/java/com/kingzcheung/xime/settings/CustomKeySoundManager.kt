package com.kingzcheung.xime.settings

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * 自定义按键音效槽位。
 *
 * 格式规范（[CustomKeySoundManager] 统一校验）：
 * - 支持格式：`.wav`（推荐，PCM 16-bit，44.1kHz / 48kHz）、`.ogg`、`.mp3`、`.m4a`
 * - 单文件大小：≤ 512 KB（建议 5–80 KB，避免超出 Android SoundPool 1 MB 解码缓存）
 * - 音频时长：≤ 1500 ms（建议 30–250 ms 短促按键音）
 * - `.zip` 音效包约定文件名：`standard`（或 `normal`）、`space`、`delete`（或 `backspace`）、`enter`（或 `return`），扩展名同上
 */
enum class CustomKeySoundSlot(
    val key: String,
    val label: String,
    val description: String,
    val zipAliases: Set<String>,
) {
    STANDARD(
        key = "standard",
        label = "普通按键音",
        description = "字母、数字、符号及未单独设置的按键共用",
        zipAliases = setOf("standard", "normal", "key", "default", "kbsdefault"),
    ),
    SPACE(
        key = "space",
        label = "空格键音",
        description = "未单独设置时自动复用普通按键音",
        zipAliases = setOf("space", "spacebar", "kbs32"),
    ),
    DELETE(
        key = "delete",
        label = "删除键音",
        description = "退格与连删音效，未设置时复用普通按键音",
        zipAliases = setOf("delete", "backspace", "del", "kbs8"),
    ),
    ENTER(
        key = "enter",
        label = "回车键音",
        description = "回车、发送与剪贴板上屏音效，未设置时复用普通按键音",
        zipAliases = setOf("enter", "return", "kbs13"),
    );

    companion object {
        fun fromKey(key: String): CustomKeySoundSlot? = entries.firstOrNull { it.key == key }

        fun matchZipBaseName(baseName: String): CustomKeySoundSlot? {
            val clean = baseName.trim().lowercase(Locale.US)
            return entries.firstOrNull { clean in it.zipAliases }
        }
    }
}

data class CustomKeySoundSlotInfo(
    val slot: CustomKeySoundSlot,
    val fileName: String,
    val displayName: String,
    val sizeBytes: Long,
    val durationMs: Long?,
)

sealed class CustomKeySoundValidation {
    data class Valid(val normalizedExt: String) : CustomKeySoundValidation()
    data class Invalid(val reason: String) : CustomKeySoundValidation()
}

data class CustomSoundPackImportResult(
    val importedSlots: List<CustomKeySoundSlot>,
    val skippedReasons: List<String>,
    val packId: String = "",
    val packName: String = "",
)

data class CustomKeySoundPack(
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val slots: Map<CustomKeySoundSlot, CustomKeySoundSlotInfo>,
)

/**
 * 自定义按键音效接口与本地多方案存储管理。
 *
 * 每套方案的音频文件独立保存在 `filesDir/custom_key_sounds/packs/<packId>/` 下，
 * 方案列表、当前激活方案 ID 与变更版本号保存在 `SettingsPreferences` 中，
 * 供 `FeedbackManager` 即时热重载。旧版单套数据会自动无缝迁移为第一套方案。
 */
object CustomKeySoundManager {
    const val STYLE_CUSTOM = "custom"
    const val KEY_CUSTOM_SOUND_REVISION = "custom_key_sound_revision"
    private const val KEY_CUSTOM_SOUND_META = "custom_key_sound_meta_v1"
    private const val KEY_CUSTOM_SOUND_PACKS_V2 = "custom_key_sound_packs_v2"
    private const val DIR_NAME = "custom_key_sounds"
    private const val PACKS_DIR_NAME = "packs"
    private const val LEGACY_PACK_ID = "pack_legacy"

    /** 支持的音频扩展名（小写，不含点）。 */
    val SUPPORTED_EXTENSIONS: Set<String> = setOf("wav", "ogg", "mp3", "m4a")

    /** 支持的 MIME 类型前缀或精确值。 */
    val SUPPORTED_MIME_TYPES: Array<String> = arrayOf(
        "audio/wav",
        "audio/x-wav",
        "audio/ogg",
        "application/ogg",
        "audio/mpeg",
        "audio/mp4",
        "audio/x-m4a",
        "audio/*",
    )

    /** 单文件最大体积：512 KB（SoundPool 解码后 PCM 缓冲区上限约 1 MB）。 */
    const val MAX_FILE_BYTES: Long = 512L * 1024L

    /** 单文件最大时长：1.5 秒（按键音建议 30–250 ms）。 */
    const val MAX_DURATION_MS: Long = 1500L

    /** ZIP 音效包最大体积：2 MB。 */
    const val MAX_PACK_ZIP_BYTES: Long = 2L * 1024L * 1024L

    /** 面向用户与皮肤作者公开声明的格式规范摘要。 */
    const val FORMAT_REQUIREMENT_TEXT: String =
        "格式要求：支持 WAV（推荐，PCM 16-bit / 44.1kHz 或 48kHz）、OGG、MP3、M4A；单文件 ≤ 512 KB，时长 ≤ 1.5 秒（建议 30–250 ms 短促音）。\n" +
            "ZIP 音效包约定：包内放 standard(或 normal)、space、delete(或 backspace)、enter(或 return) 同名音频文件，导入后自动保存为独立音效方案，可随时切换、重命名或删除。"

    fun soundDir(context: Context): File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    private fun packDir(context: Context, packId: String): File {
        val safeId = sanitizePackId(packId)
        return File(File(soundDir(context), PACKS_DIR_NAME), safeId).apply { mkdirs() }
    }

    internal fun sanitizePackId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(48)
        return cleaned.ifBlank { "pack_${System.currentTimeMillis()}" }
    }

    internal fun defaultPackNameFromZip(displayName: String?): String {
        val base = displayName?.substringAfterLast('/')?.substringAfterLast('\\')
            ?.substringBeforeLast('.')?.trim().orEmpty()
        return base.take(32).ifBlank { "导入音效包" }
    }

    internal fun uniquePackName(baseName: String, existingNames: Collection<String>): String {
        val clean = baseName.trim().take(32).ifBlank { "自定义音效" }
        val existing = existingNames.map { it.trim() }.toSet()
        if (clean !in existing) return clean
        var idx = 2
        while ("$clean $idx" in existing) idx++
        return "$clean $idx"
    }

    /**
     * 校验待导入音频文件名、体积与（可选）时长。纯函数，便于单元测试。
     */
    fun validateAudioFile(
        fileName: String?,
        sizeBytes: Long,
        durationMs: Long? = null,
    ): CustomKeySoundValidation {
        if (sizeBytes <= 0L) return CustomKeySoundValidation.Invalid("音频文件为空，请选择有效文件")
        if (sizeBytes > MAX_FILE_BYTES) {
            return CustomKeySoundValidation.Invalid(
                "音频文件超过 ${MAX_FILE_BYTES / 1024} KB 上限（当前 ${(sizeBytes + 1023) / 1024} KB），请裁剪或压缩后再导入"
            )
        }
        val ext = fileName?.substringAfterLast('.', "")?.trim()?.lowercase(Locale.US).orEmpty()
        if (ext !in SUPPORTED_EXTENSIONS) {
            return CustomKeySoundValidation.Invalid(
                "不支持的音频格式（仅支持 WAV、OGG、MP3、M4A）"
            )
        }
        if (durationMs != null && durationMs > MAX_DURATION_MS) {
            return CustomKeySoundValidation.Invalid(
                "音频时长超过 1.5 秒（当前 ${String.format(Locale.US, "%.2f", durationMs / 1000.0)} 秒），按键音建议控制在 0.3 秒以内"
            )
        }
        return CustomKeySoundValidation.Valid(ext)
    }

    /** 按文件真实字节头嗅探音频格式，兼容第三方音效包把 OGG/MP3 改后缀成 .wav 的常见情况。 */
    fun detectAudioExtension(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        return when {
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() && bytes[9] == 'A'.code.toByte() &&
                bytes[10] == 'V'.code.toByte() && bytes[11] == 'E'.code.toByte() -> "wav"
            bytes[0] == 'O'.code.toByte() && bytes[1] == 'g'.code.toByte() &&
                bytes[2] == 'g'.code.toByte() && bytes[3] == 'S'.code.toByte() -> "ogg"
            (bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) ||
                (bytes[0] == 0xFF.toByte() && (bytes[1].toInt() and 0xE0) == 0xE0) -> "mp3"
            bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() &&
                bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte() -> "m4a"
            else -> null
        }
    }

    /** 校验音频字节头，拦截把非音频文件强行改后缀的情况；若内容本身是受支持的音频（如伪 WAV 实为 OGG）则放行。 */
    fun hasPlausibleAudioHeader(bytes: ByteArray, ext: String): Boolean {
        val detected = detectAudioExtension(bytes) ?: return false
        return detected == ext.lowercase(Locale.US) || detected in SUPPORTED_EXTENSIONS
    }

    fun listPacks(context: Context): List<CustomKeySoundPack> {
        val state = readOrMigrateState(context)
        return state.packs.map { record ->
            val dir = packDir(context, record.id)
            val slots = resolveSlotsInDir(dir, record.slots)
            CustomKeySoundPack(
                id = record.id,
                name = record.name,
                createdAtMs = record.createdAtMs,
                slots = slots,
            )
        }
    }

    fun activePackId(context: Context): String? {
        val state = readOrMigrateState(context)
        val active = state.activeId
        return when {
            active != null && state.packs.any { it.id == active } -> active
            state.packs.isNotEmpty() -> state.packs.first().id
            else -> null
        }
    }

    fun activePack(context: Context): CustomKeySoundPack? {
        val packs = listPacks(context)
        if (packs.isEmpty()) return null
        val id = activePackId(context)
        return packs.firstOrNull { it.id == id } ?: packs.first()
    }

    fun selectPack(context: Context, packId: String): Boolean {
        val state = readOrMigrateState(context)
        if (state.packs.none { it.id == packId }) return false
        if (state.activeId == packId) return true
        writeStateAndBumpRevision(context, state.copy(activeId = packId))
        return true
    }

    fun createPack(context: Context, requestedName: String, activate: Boolean = true): CustomKeySoundPack {
        val state = readOrMigrateState(context)
        val id = "pack_${System.currentTimeMillis()}_${(Math.random() * 10000).toInt()}"
        val name = uniquePackName(requestedName, state.packs.map { it.name })
        val created = System.currentTimeMillis()
        packDir(context, id)
        val record = StoredPackRecord(id = id, name = name, createdAtMs = created, slots = JSONObject())
        val nextPacks = state.packs + record
        val nextActive = if (activate || state.activeId == null) id else state.activeId
        writeStateAndBumpRevision(context, StoredPacksState(nextActive, nextPacks))
        return CustomKeySoundPack(id = id, name = name, createdAtMs = created, slots = emptyMap())
    }

    /** 将当前方案的已配置槽位克隆另存为一套新的命名方案，并自动切换生效。 */
    fun saveActiveAsNewPack(context: Context, requestedName: String): CustomKeySoundPack {
        val state = readOrMigrateState(context)
        val sourceRecord = state.packs.firstOrNull { it.id == state.activeId } ?: state.packs.firstOrNull()
        val id = "pack_${System.currentTimeMillis()}_${(Math.random() * 10000).toInt()}"
        val name = uniquePackName(requestedName, state.packs.map { it.name })
        val created = System.currentTimeMillis()
        val targetDir = packDir(context, id)
        val clonedSlots = JSONObject()
        if (sourceRecord != null) {
            val sourceDir = packDir(context, sourceRecord.id)
            for (slot in CustomKeySoundSlot.entries) {
                val obj = sourceRecord.slots.optJSONObject(slot.key) ?: continue
                val fileName = obj.optString("file").takeIf { it.isNotBlank() } ?: continue
                val srcFile = File(sourceDir, fileName)
                if (!srcFile.exists() || srcFile.length() <= 0L) continue
                srcFile.copyTo(File(targetDir, fileName), overwrite = true)
                clonedSlots.put(slot.key, JSONObject(obj.toString()))
            }
        }
        val newRecord = StoredPackRecord(id = id, name = name, createdAtMs = created, slots = clonedSlots)
        writeStateAndBumpRevision(context, StoredPacksState(id, state.packs + newRecord))
        return CustomKeySoundPack(
            id = id,
            name = name,
            createdAtMs = created,
            slots = resolveSlotsInDir(targetDir, clonedSlots),
        )
    }

    fun renamePack(context: Context, packId: String, newName: String): Boolean {
        val clean = newName.trim().take(32)
        if (clean.isEmpty()) return false
        val state = readOrMigrateState(context)
        val idx = state.packs.indexOfFirst { it.id == packId }
        if (idx < 0) return false
        val nextPacks = state.packs.toMutableList()
        nextPacks[idx] = nextPacks[idx].copy(name = clean)
        writeStateAndBumpRevision(context, state.copy(packs = nextPacks))
        return true
    }

    fun deletePack(context: Context, packId: String): Boolean {
        val state = readOrMigrateState(context)
        val target = state.packs.firstOrNull { it.id == packId } ?: return false
        packDir(context, target.id).deleteRecursively()
        val remaining = state.packs.filterNot { it.id == packId }
        val nextActive = when {
            state.activeId != packId && remaining.any { it.id == state.activeId } -> state.activeId
            remaining.isNotEmpty() -> remaining.first().id
            else -> null
        }
        writeStateAndBumpRevision(context, StoredPacksState(nextActive, remaining))
        return true
    }

    fun listConfiguredSlots(context: Context): Map<CustomKeySoundSlot, CustomKeySoundSlotInfo> {
        return activePack(context)?.slots.orEmpty()
    }

    fun hasAnyConfiguredSound(context: Context): Boolean = listConfiguredSlots(context).isNotEmpty()

    fun resolveSlotFile(context: Context, slot: CustomKeySoundSlot): File? {
        val pack = activePack(context) ?: return null
        val info = pack.slots[slot] ?: return null
        return File(packDir(context, pack.id), info.fileName).takeIf { it.exists() && it.length() > 0L }
    }

    /**
     * 导入单个音频文件到当前方案的指定槽位（若尚未建方案则自动新建一套）。
     * 成功返回 [CustomKeySoundSlotInfo]，失败抛 [IllegalArgumentException]（带明确中文原因）。
     */
    fun importFromUri(context: Context, slot: CustomKeySoundSlot, uri: Uri): CustomKeySoundSlotInfo {
        val displayName = queryDisplayName(context, uri) ?: uri.lastPathSegment ?: "custom.wav"
        val bytes = context.contentResolver.openInputStream(uri)?.use { readBounded(it, MAX_FILE_BYTES + 1L) }
            ?: throw IllegalArgumentException("无法读取所选音频文件")
        return importBytes(context, slot, displayName, bytes)
    }

    fun importBytes(
        context: Context,
        slot: CustomKeySoundSlot,
        displayName: String,
        bytes: ByteArray,
        targetPackId: String? = null,
    ): CustomKeySoundSlotInfo {
        val preCheck = validateAudioFile(displayName, bytes.size.toLong(), durationMs = null)
        if (preCheck is CustomKeySoundValidation.Invalid) {
            throw IllegalArgumentException(preCheck.reason)
        }
        val declaredExt = (preCheck as CustomKeySoundValidation.Valid).normalizedExt
        val ext = detectAudioExtension(bytes)
            ?: throw IllegalArgumentException("文件头校验未通过，请确认「$displayName」是有效的 WAV/OGG/MP3/M4A 音频文件")
        if (ext != declaredExt && !hasPlausibleAudioHeader(bytes, declaredExt)) {
            throw IllegalArgumentException("文件头校验未通过，请确认「$displayName」是有效的 ${declaredExt.uppercase(Locale.US)} 音频文件")
        }

        val state = readOrMigrateState(context)
        val ensuredPackId = targetPackId?.takeIf { id -> state.packs.any { it.id == id } }
            ?: activePackId(context)
            ?: createPack(context, "自定义音效", activate = true).id
        val latestState = readOrMigrateState(context)
        val packIdx = latestState.packs.indexOfFirst { it.id == ensuredPackId }
        if (packIdx < 0) throw IllegalStateException("找不到目标自定义音效方案")

        val dir = packDir(context, ensuredPackId)
        val tempFile = File(dir, ".tmp_${slot.key}_${System.currentTimeMillis()}.$ext")
        try {
            tempFile.writeBytes(bytes)
            val durationMs = probeDurationMs(tempFile)
            val durCheck = validateAudioFile(displayName, bytes.size.toLong(), durationMs = durationMs)
            if (durCheck is CustomKeySoundValidation.Invalid) {
                throw IllegalArgumentException(durCheck.reason)
            }
            val targetName = "slot_${slot.key}.$ext"
            val targetFile = File(dir, targetName)
            dir.listFiles()?.forEach { existing ->
                if (existing.name.startsWith("slot_${slot.key}.") && existing.name != targetName) {
                    existing.delete()
                }
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            val updatedSlots = JSONObject(latestState.packs[packIdx].slots.toString())
            updatedSlots.put(
                slot.key,
                JSONObject().apply {
                    put("file", targetName)
                    put("name", displayName)
                    if (durationMs != null && durationMs > 0L) put("dur", durationMs)
                },
            )
            val nextPacks = latestState.packs.toMutableList()
            nextPacks[packIdx] = nextPacks[packIdx].copy(slots = updatedSlots)
            writeStateAndBumpRevision(context, latestState.copy(packs = nextPacks))
            return CustomKeySoundSlotInfo(
                slot = slot,
                fileName = targetName,
                displayName = displayName,
                sizeBytes = targetFile.length(),
                durationMs = durationMs,
            )
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    /**
     * 一键导入 `.zip` 自定义音效包：自动保存为独立命名方案并立即生效，不覆盖已保存的旧方案。
     */
    fun importPackZipFromUri(context: Context, uri: Uri): CustomSoundPackImportResult {
        val displayName = queryDisplayName(context, uri) ?: uri.lastPathSegment
        val rawZip = context.contentResolver.openInputStream(uri)?.use { readBounded(it, MAX_PACK_ZIP_BYTES + 1L) }
            ?: throw IllegalArgumentException("无法读取所选音效包文件")
        if (rawZip.size.toLong() > MAX_PACK_ZIP_BYTES) {
            throw IllegalArgumentException("音效包超过 ${MAX_PACK_ZIP_BYTES / (1024 * 1024)} MB 上限")
        }
        return importPackZipBytes(context, rawZip, packName = defaultPackNameFromZip(displayName))
    }

    fun importPackZipBytes(
        context: Context,
        zipBytes: ByteArray,
        packName: String? = null,
    ): CustomSoundPackImportResult {
        val prevActive = activePackId(context)
        val createdPack = createPack(context, packName ?: "导入音效包", activate = true)
        val imported = mutableListOf<CustomKeySoundSlot>()
        val skipped = mutableListOf<String>()
        try {
            val entries = readZipAudioEntries(zipBytes)
            for ((fileName, data) in entries) {
                val baseName = fileName.substringBeforeLast('.', "")
                val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
                val slot = CustomKeySoundSlot.matchZipBaseName(baseName)
                if (slot == null || ext !in SUPPORTED_EXTENSIONS) continue
                runCatching {
                    importBytes(context, slot, fileName, data, targetPackId = createdPack.id)
                    imported += slot
                }.onFailure { err ->
                    skipped += "$fileName：${err.message ?: "格式校验失败"}"
                }
            }
            if (imported.isEmpty()) {
                val detail = if (skipped.isNotEmpty()) "\n" + skipped.joinToString("\n") else ""
                throw IllegalArgumentException(
                    "未在音效包中找到符合命名的音频（支持 standard/space/delete/enter 或 kbsdefault 的 wav/ogg/mp3/m4a）$detail"
                )
            }
            return CustomSoundPackImportResult(
                importedSlots = imported.distinct(),
                skippedReasons = skipped,
                packId = createdPack.id,
                packName = createdPack.name,
            )
        } catch (t: Throwable) {
            // 导入失败时回滚新建的空方案并恢复原先激活方案
            deletePack(context, createdPack.id)
            if (prevActive != null) selectPack(context, prevActive)
            throw t
        }
    }

    /** 兼容 Windows 打包的 GBK 中文目录名：UTF-8 解压遇到 MALFORMED 时自动回退 GBK / ISO-8859-1。 */
    internal fun readZipAudioEntries(zipBytes: ByteArray): List<Pair<String, ByteArray>> {
        val charsets = buildList {
            add(Charsets.UTF_8)
            runCatching { Charset.forName("GBK") }.getOrNull()?.let(::add)
            add(Charsets.ISO_8859_1)
        }
        var lastErr: Throwable? = null
        for (cs in charsets) {
            try {
                val result = mutableListOf<Pair<String, ByteArray>>()
                ZipInputStream(zipBytes.inputStream(), cs).use { zis ->
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        if (entry.isDirectory) {
                            zis.closeEntry()
                            continue
                        }
                        val entryName = entry.name
                        if (entryName.contains("..") || entryName.startsWith("/") || entryName.startsWith("\\")) {
                            zis.closeEntry()
                            throw IllegalArgumentException("音效包包含非法路径：$entryName")
                        }
                        val fileName = entryName.substringAfterLast('/').substringAfterLast('\\')
                        if (fileName.startsWith(".") || fileName.isBlank()) {
                            zis.closeEntry()
                            continue
                        }
                        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
                        if (ext !in SUPPORTED_EXTENSIONS) {
                            zis.closeEntry()
                            continue
                        }
                        val data = readBounded(zis, MAX_FILE_BYTES + 1L)
                        zis.closeEntry()
                        result += fileName to data
                    }
                }
                return result
            } catch (e: IllegalArgumentException) {
                // 非法路径直接抛出，仅编码畸形（MALFORMED）尝试回退编码
                if (e.message?.startsWith("音效包包含非法路径") == true) throw e
                lastErr = e
            }
        }
        throw lastErr ?: IllegalArgumentException("无法解析所选音效压缩包")
    }

    fun clearSlot(context: Context, slot: CustomKeySoundSlot) {
        val packId = activePackId(context) ?: return
        val state = readOrMigrateState(context)
        val idx = state.packs.indexOfFirst { it.id == packId }
        if (idx < 0) return
        val dir = packDir(context, packId)
        dir.listFiles()?.forEach { file ->
            if (file.name.startsWith("slot_${slot.key}.")) file.delete()
        }
        val updatedSlots = JSONObject(state.packs[idx].slots.toString())
        updatedSlots.remove(slot.key)
        val nextPacks = state.packs.toMutableList()
        nextPacks[idx] = nextPacks[idx].copy(slots = updatedSlots)
        writeStateAndBumpRevision(context, state.copy(packs = nextPacks))
    }

    /** 清空当前方案的全部槽位（保留方案本身与其他已保存方案）。 */
    fun clearActivePackSlots(context: Context) {
        val packId = activePackId(context) ?: return
        val state = readOrMigrateState(context)
        val idx = state.packs.indexOfFirst { it.id == packId }
        if (idx < 0) return
        packDir(context, packId).listFiles()?.forEach { it.delete() }
        val nextPacks = state.packs.toMutableList()
        nextPacks[idx] = nextPacks[idx].copy(slots = JSONObject())
        writeStateAndBumpRevision(context, state.copy(packs = nextPacks))
    }

    /** 清空全部已保存的自定义音效方案与音频文件。 */
    fun clearAll(context: Context) {
        soundDir(context).listFiles()?.forEach { it.deleteRecursively() }
        writeStateAndBumpRevision(context, StoredPacksState(activeId = null, packs = emptyList()))
    }

    private data class StoredPackRecord(
        val id: String,
        val name: String,
        val createdAtMs: Long,
        val slots: JSONObject,
    )

    private data class StoredPacksState(
        val activeId: String?,
        val packs: List<StoredPackRecord>,
    )

    private fun resolveSlotsInDir(dir: File, slotsJson: JSONObject): Map<CustomKeySoundSlot, CustomKeySoundSlotInfo> {
        val result = linkedMapOf<CustomKeySoundSlot, CustomKeySoundSlotInfo>()
        for (slot in CustomKeySoundSlot.entries) {
            val obj = slotsJson.optJSONObject(slot.key) ?: continue
            val fileName = obj.optString("file").takeIf { it.isNotBlank() } ?: continue
            val file = File(dir, fileName)
            if (!file.exists() || file.length() <= 0L) continue
            val displayName = obj.optString("name").ifBlank { fileName }
            val durationMs = if (obj.has("dur")) obj.optLong("dur").takeIf { it > 0L } else null
            result[slot] = CustomKeySoundSlotInfo(
                slot = slot,
                fileName = fileName,
                displayName = displayName,
                sizeBytes = file.length(),
                durationMs = durationMs,
            )
        }
        return result
    }

    private fun readOrMigrateState(context: Context): StoredPacksState {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val rawV2 = prefs.getString(KEY_CUSTOM_SOUND_PACKS_V2, null)
        if (!rawV2.isNullOrBlank()) {
            return parseStateV2(rawV2)
        }
        // 自动迁移旧版单套自定义音效到 v2 多方案存储
        val legacyRaw = prefs.getString(KEY_CUSTOM_SOUND_META, null)
        if (legacyRaw.isNullOrBlank()) {
            return StoredPacksState(activeId = null, packs = emptyList())
        }
        val legacyMeta = runCatching { JSONObject(legacyRaw) }.getOrNull()
            ?: return StoredPacksState(activeId = null, packs = emptyList())
        val legacyDir = soundDir(context)
        val targetDir = packDir(context, LEGACY_PACK_ID)
        val migratedSlots = JSONObject()
        for (slot in CustomKeySoundSlot.entries) {
            val obj = legacyMeta.optJSONObject(slot.key) ?: continue
            val fileName = obj.optString("file").takeIf { it.isNotBlank() } ?: continue
            val oldFile = File(legacyDir, fileName)
            if (!oldFile.exists() || oldFile.length() <= 0L) continue
            val newFile = File(targetDir, fileName)
            if (!oldFile.renameTo(newFile)) {
                oldFile.copyTo(newFile, overwrite = true)
                oldFile.delete()
            }
            migratedSlots.put(slot.key, JSONObject(obj.toString()))
        }
        val migratedState = if (migratedSlots.length() > 0) {
            StoredPacksState(
                activeId = LEGACY_PACK_ID,
                packs = listOf(
                    StoredPackRecord(
                        id = LEGACY_PACK_ID,
                        name = "默认自定义音效",
                        createdAtMs = System.currentTimeMillis(),
                        slots = migratedSlots,
                    )
                ),
            )
        } else {
            StoredPacksState(activeId = null, packs = emptyList())
        }
        val encoded = encodeStateV2(migratedState)
        prefs.edit()
            .putString(KEY_CUSTOM_SOUND_PACKS_V2, encoded)
            .remove(KEY_CUSTOM_SOUND_META)
            .apply()
        return migratedState
    }

    private fun parseStateV2(raw: String): StoredPacksState {
        val root = runCatching { JSONObject(raw) }.getOrNull()
            ?: return StoredPacksState(activeId = null, packs = emptyList())
        val activeId = root.optString("activeId").takeIf { it.isNotBlank() }
        val arr = root.optJSONArray("packs")
        val list = mutableListOf<StoredPackRecord>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name").ifBlank { "自定义音效" }
                val createdAt = obj.optLong("createdAt", 0L)
                val slots = obj.optJSONObject("slots") ?: JSONObject()
                list += StoredPackRecord(id = id, name = name, createdAtMs = createdAt, slots = slots)
            }
        }
        return StoredPacksState(activeId = activeId, packs = list)
    }

    private fun encodeStateV2(state: StoredPacksState): String {
        val root = JSONObject()
        if (!state.activeId.isNullOrBlank()) root.put("activeId", state.activeId)
        val arr = org.json.JSONArray()
        for (pack in state.packs) {
            arr.put(
                JSONObject().apply {
                    put("id", pack.id)
                    put("name", pack.name)
                    put("createdAt", pack.createdAtMs)
                    put("slots", pack.slots)
                }
            )
        }
        root.put("packs", arr)
        return root.toString()
    }

    private fun writeStateAndBumpRevision(context: Context, state: StoredPacksState) {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val nextRev = prefs.getLong(KEY_CUSTOM_SOUND_REVISION, 0L) + 1L
        prefs.edit()
            .putString(KEY_CUSTOM_SOUND_PACKS_V2, encodeStateV2(state))
            .remove(KEY_CUSTOM_SOUND_META)
            .putLong(KEY_CUSTOM_SOUND_REVISION, nextRev)
            .apply()
    }

    private fun probeDurationMs(file: File): Long? = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull()

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun readBounded(input: InputStream, limit: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > limit) {
                out.write(buf, 0, (n - (total - limit)).toInt().coerceAtLeast(0))
                break
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
