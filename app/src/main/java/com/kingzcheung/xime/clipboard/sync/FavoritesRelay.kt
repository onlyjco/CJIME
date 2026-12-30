package com.kingzcheung.xime.clipboard.sync

import com.kingzcheung.xime.plugin.core.api.ClipboardProfile
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 常用语（仅文字）跨网络同步协议 v1。
 * 存放在 <WebDAV>/CyIME-Sync/<组>/favorites/<设备>.cyr，与剪贴板 clip/ 目录隔离。
 * 每台设备只写自己的加密快照文件，拉取其他设备变动的 ETag 文件后做确定性 LWW 合并，避免双写覆盖与 If-Match 兼容问题。
 */
data class SyncedFavoriteEntry(
    val syncId: String,
    val text: String,
    val title: String = "",
    val code: String = "",
    val pinned: Boolean = false,
    val deleted: Boolean = false,
    val updatedAt: Long = 0L,
    val updatedBy: String = "",
    val timestamp: Long = 0L,
) {
    val valid: Boolean get() = syncId.isNotBlank() && updatedAt >= 0L && (deleted || text.isNotEmpty())

    fun toJson(): JSONObject = JSONObject()
        .put("syncId", syncId)
        .put("text", if (deleted) "" else text)
        .put("title", if (deleted) "" else title)
        .put("code", if (deleted) "" else code)
        .put("pinned", !deleted && pinned)
        .put("deleted", deleted)
        .put("updatedAt", updatedAt)
        .put("updatedBy", updatedBy)
        .put("timestamp", timestamp)

    companion object {
        fun fromJson(obj: JSONObject): SyncedFavoriteEntry? {
            val syncId = obj.optString("syncId", "").trim()
            val deleted = obj.optBoolean("deleted", false)
            val text = obj.optString("text", "")
            val updatedAt = obj.optLong("updatedAt", 0L)
            if (syncId.isEmpty() || updatedAt < 0L || (!deleted && text.isEmpty())) return null
            return SyncedFavoriteEntry(
                syncId = syncId,
                text = if (deleted) "" else text,
                title = if (deleted) "" else obj.optString("title", ""),
                code = if (deleted) "" else obj.optString("code", ""),
                pinned = !deleted && obj.optBoolean("pinned", false),
                deleted = deleted,
                updatedAt = updatedAt,
                updatedBy = obj.optString("updatedBy", ""),
                timestamp = obj.optLong("timestamp", updatedAt),
            )
        }
    }
}

data class FavoritesSnapshot(
    val version: Int = 1,
    val orderUpdatedAt: Long = 0L,
    val orderUpdatedBy: String = "",
    val order: List<String> = emptyList(),
    val items: List<SyncedFavoriteEntry> = emptyList(),
) {
    val liveItems: List<SyncedFavoriteEntry> get() = items.filter { !it.deleted }

    /** 按确定性顺序序列化，确保同样逻辑状态得到一致 JSON 与摘要。 */
    fun toJsonBytes(): ByteArray {
        val sortedItems = items.sortedBy { it.syncId }
        val arr = JSONArray()
        for (entry in sortedItems) arr.put(entry.toJson())
        val orderArr = JSONArray()
        for (id in order) orderArr.put(id)
        return JSONObject()
            .put("v", version)
            .put("orderUpdatedAt", orderUpdatedAt)
            .put("orderUpdatedBy", orderUpdatedBy)
            .put("order", orderArr)
            .put("items", arr)
            .toString()
            .toByteArray(Charsets.UTF_8)
    }

    fun canonicalDigest(): String = ClipboardProfile.sha256Hex(toJsonBytes())

    companion object {
        const val MAX_ITEMS = 2000

        fun fromJsonBytes(bytes: ByteArray): FavoritesSnapshot? = try {
            val obj = JSONObject(String(bytes, Charsets.UTF_8))
            if (obj.optInt("v", 0) != 1) return null
            val itemsArr = obj.optJSONArray("items") ?: JSONArray()
            if (itemsArr.length() > MAX_ITEMS) return null
            val items = ArrayList<SyncedFavoriteEntry>(itemsArr.length())
            for (i in 0 until itemsArr.length()) {
                val entryObj = itemsArr.optJSONObject(i) ?: continue
                SyncedFavoriteEntry.fromJson(entryObj)?.let(items::add)
            }
            val orderArr = obj.optJSONArray("order") ?: JSONArray()
            val order = ArrayList<String>(orderArr.length())
            val seen = HashSet<String>(orderArr.length())
            for (i in 0 until orderArr.length()) {
                val id = orderArr.optString(i, "").trim()
                if (id.isNotEmpty() && seen.add(id)) order.add(id)
            }
            FavoritesSnapshot(
                version = 1,
                orderUpdatedAt = obj.optLong("orderUpdatedAt", 0L).coerceAtLeast(0L),
                orderUpdatedBy = obj.optString("orderUpdatedBy", ""),
                order = order,
                items = items,
            )
        } catch (_: JSONException) {
            null
        }
    }
}

/** .cyr 常用语加密信封：「CYF1」+ 12 字节 nonce + AES-256-GCM 密文 + 16 字节 tag。 */
object FavoritesEnvelope {
    private val MAGIC = "CYF1".toByteArray(Charsets.US_ASCII)
    const val KEY_SIZE = RelayEnvelope.KEY_SIZE
    const val NONCE_SIZE = RelayEnvelope.NONCE_SIZE
    const val TAG_SIZE = RelayEnvelope.TAG_SIZE
    const val MAX_FILE_BYTES = 2 * 1024 * 1024
    private val random = SecureRandom()

    private fun associated(groupId: String, deviceId: String): ByteArray =
        "CYF1\n$groupId\n$deviceId".toByteArray(Charsets.UTF_8)

    fun seal(key: ByteArray, groupId: String, deviceId: String, snapshot: FavoritesSnapshot): ByteArray {
        require(key.size == KEY_SIZE) { "favorites key must be 32 bytes" }
        val plain = snapshot.toJsonBytes()
        if (plain.size > MAX_FILE_BYTES - MAGIC.size - NONCE_SIZE - TAG_SIZE) {
            plain.fill(0)
            throw IllegalArgumentException("文字常用语超过 2 MiB，未同步。")
        }
        val nonce = ByteArray(NONCE_SIZE).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_SIZE * 8, nonce))
        cipher.updateAAD(associated(groupId, deviceId))
        val sealed = cipher.doFinal(plain)
        plain.fill(0)
        return MAGIC + nonce + sealed
    }

    fun open(key: ByteArray, groupId: String, deviceId: String, file: ByteArray): FavoritesSnapshot? {
        if (key.size != KEY_SIZE || file.size < MAGIC.size + NONCE_SIZE + TAG_SIZE || file.size > MAX_FILE_BYTES ||
            !file.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)
        ) return null
        val plain = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(TAG_SIZE * 8, file, MAGIC.size, NONCE_SIZE),
            )
            cipher.updateAAD(associated(groupId, deviceId))
            cipher.doFinal(file, MAGIC.size + NONCE_SIZE, file.size - MAGIC.size - NONCE_SIZE)
        } catch (_: AEADBadTagException) {
            return null
        } catch (_: java.security.GeneralSecurityException) {
            return null
        }
        return try {
            FavoritesSnapshot.fromJsonBytes(plain)
        } finally {
            plain.fill(0)
        }
    }
}

/** 常用语合并结果；[changed] 表示逻辑内容（活跃列表、置顶、排序或墓碑）与 local 不同。 */
data class FavoritesMergeResult(
    val snapshot: FavoritesSnapshot,
    val changed: Boolean,
)

internal const val FAVORITES_TOMBSTONE_RETENTION_MS = 30L * 24L * 60L * 60L * 1000L

private fun compareStamp(timeA: Long, byA: String, timeB: Long, byB: String): Int {
    val t = timeA.compareTo(timeB)
    if (t != 0) return t
    return byA.compareTo(byB)
}

/** 同一 syncId 的条目比较：先比 (updatedAt, updatedBy)，完全相同时删除态胜出，确保跨端幂等收敛。 */
private fun winsSameId(candidate: SyncedFavoriteEntry, current: SyncedFavoriteEntry): Boolean {
    val cmp = compareStamp(candidate.updatedAt, candidate.updatedBy, current.updatedAt, current.updatedBy)
    if (cmp != 0) return cmp > 0
    return candidate.deleted && !current.deleted
}

/** 不同 syncId 但正文完全相同时的胜负比较：全序 (updatedAt, updatedBy, syncId)。 */
private fun winsDuplicateText(candidate: SyncedFavoriteEntry, current: SyncedFavoriteEntry): Boolean {
    val cmp = compareStamp(candidate.updatedAt, candidate.updatedBy, current.updatedAt, current.updatedBy)
    if (cmp != 0) return cmp > 0
    return candidate.syncId > current.syncId
}

/**
 * 确定性、可交换的常用语快照合并：
 * 1. 按 syncId 做 LWW 合并（含删除墓碑）；
 * 2. 若多条活跃记录正文完全相同（如双端各自新建或旧数据迁移），保留全序胜出者，其余转成同戳墓碑避免重复；
 * 3. 排序按 (orderUpdatedAt, orderUpdatedBy) 全序胜出，新增但未进 order 的条目按 timestamp 倒序插在最前；
 * 4. 清理超过 30 天的旧墓碑。
 */
fun mergeFavoritesSnapshots(
    local: FavoritesSnapshot,
    remotes: List<FavoritesSnapshot>,
    nowMs: Long = System.currentTimeMillis(),
): FavoritesMergeResult {
    val byId = LinkedHashMap<String, SyncedFavoriteEntry>()
    var orderTime = local.orderUpdatedAt
    var orderBy = local.orderUpdatedBy
    var winningOrder = local.order

    fun absorb(snapshot: FavoritesSnapshot) {
        for (entry in snapshot.items) {
            if (!entry.valid) continue
            val existing = byId[entry.syncId]
            if (existing == null || winsSameId(entry, existing)) {
                byId[entry.syncId] = entry
            }
        }
        val orderCmp = compareStamp(snapshot.orderUpdatedAt, snapshot.orderUpdatedBy, orderTime, orderBy)
        if (orderCmp > 0 || (orderCmp == 0 && snapshot.order.size > winningOrder.size)) {
            orderTime = snapshot.orderUpdatedAt
            orderBy = snapshot.orderUpdatedBy
            winningOrder = snapshot.order
        }
    }

    absorb(local)
    for (remote in remotes) absorb(remote)

    // 正文去重：双端各自添加相同文字时，保留全序胜出者，其余 syncId 转为同戳删除墓碑。
    val liveByText = HashMap<String, SyncedFavoriteEntry>()
    for (entry in byId.values.toList()) {
        if (entry.deleted) continue
        val prev = liveByText[entry.text]
        if (prev == null) {
            liveByText[entry.text] = entry
        } else if (winsDuplicateText(entry, prev)) {
            liveByText[entry.text] = entry
            byId[prev.syncId] = prev.copy(
                text = "",
                title = "",
                code = "",
                pinned = false,
                deleted = true,
                updatedAt = entry.updatedAt,
                updatedBy = entry.updatedBy,
            )
        } else {
            byId[entry.syncId] = entry.copy(
                text = "",
                title = "",
                code = "",
                pinned = false,
                deleted = true,
                updatedAt = prev.updatedAt,
                updatedBy = prev.updatedBy,
            )
        }
    }

    // 清理过期墓碑（保留未过期的墓碑继续向离线设备传播删除）。
    val kept = byId.values.filter { entry ->
        !entry.deleted || entry.updatedAt == 0L || nowMs - entry.updatedAt <= FAVORITES_TOMBSTONE_RETENTION_MS
    }

    val liveIds = kept.filter { !it.deleted }.associateBy { it.syncId }
    val seenOrder = HashSet<String>(liveIds.size)
    val tail = ArrayList<String>(liveIds.size)
    for (id in winningOrder) {
        if (id in liveIds && seenOrder.add(id)) tail.add(id)
    }
    val head = liveIds.values
        .filter { it.syncId !in seenOrder }
        .sortedWith(compareByDescending<SyncedFavoriteEntry> { it.timestamp }.thenBy { it.syncId })
        .map { it.syncId }
    val finalOrder = head + tail

    val merged = FavoritesSnapshot(
        version = 1,
        orderUpdatedAt = orderTime,
        orderUpdatedBy = orderBy,
        order = finalOrder,
        items = kept.sortedBy { it.syncId },
    )
    val changed = merged.canonicalDigest() != local.canonicalDigest()
    return FavoritesMergeResult(merged, changed)
}

data class FavoritesPullResult(
    val merged: FavoritesSnapshot,
    val changed: Boolean,
    val fetchedCount: Int,
    val versions: Map<String, String>,
)

/** 常用语同步控制器（纯逻辑，便于单测）。 */
class FavoritesRelaySync(
    private val store: RelayStore,
    private val key: ByteArray,
    private val groupId: String,
    private val deviceId: String,
    initialVersions: Map<String, String> = emptyMap(),
) {
    private val versions = HashMap<String, String>(initialVersions)
    private var ready = false

    suspend fun upload(snapshot: FavoritesSnapshot) {
        val sealed = FavoritesEnvelope.seal(key, groupId, deviceId, snapshot)
        if (!ready) {
            store.ensureFolder()
            ready = true
        }
        store.put(deviceId, sealed)
    }

    suspend fun pull(local: FavoritesSnapshot, nowMs: Long = System.currentTimeMillis()): FavoritesPullResult {
        val entries = store.list()
        val present = HashSet<String>(entries.size)
        val remotes = ArrayList<FavoritesSnapshot>()
        var fetched = 0
        for (entry in entries) {
            present.add(entry.deviceId)
            if (entry.deviceId.equals(deviceId, ignoreCase = true)) continue
            if (entry.length > FavoritesEnvelope.MAX_FILE_BYTES) continue
            if (versions[entry.deviceId] == entry.version) continue
            val bytes = store.get(entry.deviceId)
            versions[entry.deviceId] = entry.version
            if (bytes == null) continue
            fetched++
            FavoritesEnvelope.open(key, groupId, entry.deviceId, bytes)?.let(remotes::add)
        }
        if (entries.size < MAX_RELAY_LIST_ENTRIES && versions.isNotEmpty()) {
            versions.keys.retainAll(present)
        }
        val merge = if (remotes.isEmpty()) FavoritesMergeResult(local, changed = false)
        else mergeFavoritesSnapshots(local, remotes, nowMs)
        return FavoritesPullResult(merge.snapshot, merge.changed, fetched, HashMap(versions))
    }
}
