package com.kingzcheung.xime.clipboard

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import com.kingzcheung.xime.clipboard.sync.FavoritesSnapshot
import com.kingzcheung.xime.clipboard.sync.SyncedFavoriteEntry
import com.kingzcheung.xime.clipboard.sync.mergeFavoritesSnapshots
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * 剪贴板收藏夹的独立存储。
 * 与剪贴板历史（Room）和最近图片完全隔离：不会跟随剪贴板自动清理或容量限制被删除，
 * 新增的收藏也不会进入正常剪贴板历史列表；并独立保存收藏夹自己的固定状态。
 */
internal class ClipboardFavoriteStore private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val ioDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val ioScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val nextId = AtomicLong(1L)
    private val _items = MutableStateFlow<List<ClipboardCard>>(emptyList())
    val items: StateFlow<List<ClipboardCard>> = _items.asStateFlow()

    private val _pinnedKeys = MutableStateFlow<Set<String>>(emptySet())
    val pinnedKeys: StateFlow<Set<String>> = _pinnedKeys.asStateFlow()

    /** 本地文字常用语的跨设备同步元数据（仅内存与 clipboard_favorites 偏好保存，不改变 ClipboardItem 接口）。 */
    private data class SyncMeta(val syncId: String, val updatedAt: Long, val updatedBy: String)
    private val syncMetaById = HashMap<Long, SyncMeta>()
    private val syncTombstones = LinkedHashMap<String, SyncedFavoriteEntry>()
    private var orderUpdatedAt: Long = 0L
    private var orderUpdatedBy: String = ""

    @Volatile
    var onLocalTextFavoritesChanged: (() -> Unit)? = null

    @Volatile
    var localDeviceIdProvider: () -> String = { "local" }

    private fun currentDeviceId(): String = runCatching { localDeviceIdProvider() }.getOrDefault("local").ifBlank { "local" }

    private fun ensureSyncMetaLocked(item: ClipboardItem): Pair<SyncMeta, Boolean> {
        syncMetaById[item.id]?.let { return it to false }
        val created = SyncMeta(UUID.randomUUID().toString(), item.timestamp.coerceAtLeast(0L), currentDeviceId())
        syncMetaById[item.id] = created
        return created to true
    }

    private fun recordTombstoneLocked(item: ClipboardItem, now: Long, deviceId: String) {
        val (meta, _) = ensureSyncMetaLocked(item)
        syncTombstones[meta.syncId] = SyncedFavoriteEntry(
            syncId = meta.syncId,
            text = "",
            deleted = true,
            updatedAt = now,
            updatedBy = deviceId,
            timestamp = item.timestamp.coerceAtLeast(0L),
        )
        syncMetaById.remove(item.id)
    }

    private fun buildSnapshotLocked(nowMs: Long = System.currentTimeMillis()): Pair<FavoritesSnapshot, Boolean> {
        val pinned = _pinnedKeys.value
        val entries = ArrayList<SyncedFavoriteEntry>()
        val order = ArrayList<String>()
        var assignedNewId = false
        for (card in _items.value) {
            if (card !is ClipboardCard.Text) continue
            val (meta, created) = ensureSyncMetaLocked(card.item)
            if (created) assignedNewId = true
            order.add(meta.syncId)
            entries.add(
                SyncedFavoriteEntry(
                    syncId = meta.syncId,
                    text = card.item.text,
                    title = card.item.title,
                    code = card.item.code,
                    pinned = card.key in pinned,
                    deleted = false,
                    updatedAt = meta.updatedAt,
                    updatedBy = meta.updatedBy,
                    timestamp = card.item.timestamp.coerceAtLeast(0L),
                ),
            )
        }
        val keptTombstones = syncTombstones.values.filter { entry ->
            entry.updatedAt == 0L || nowMs - entry.updatedAt <= com.kingzcheung.xime.clipboard.sync.FAVORITES_TOMBSTONE_RETENTION_MS
        }
        entries.addAll(keptTombstones)
        val snapshot = FavoritesSnapshot(
            version = 1,
            orderUpdatedAt = orderUpdatedAt,
            orderUpdatedBy = orderUpdatedBy,
            order = order,
            items = entries.sortedBy { it.syncId },
        )
        return snapshot to assignedNewId
    }

    /** 导出文字常用语同步快照；若老条目首次分配了 syncId，则顺带落盘固定该 UUID 防止重启后漂移。 */
    fun exportSyncSnapshot(nowMs: Long = System.currentTimeMillis()): FavoritesSnapshot = synchronized(lock) {
        val (snapshot, assignedNewId) = buildSnapshotLocked(nowMs)
        if (assignedNewId) {
            persistAndPublishLocked(_items.value, _pinnedKeys.value)
        }
        snapshot
    }

    /** 将远端合并结果再次与最新本地状态做锁内合并，避免网络请求期间并发本地编辑被覆盖。不会回触发上传回调。 */
    fun applyRemoteSyncSnapshot(remote: FavoritesSnapshot, nowMs: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        val (localSnapshot, _) = buildSnapshotLocked(nowMs)
        val merged = mergeFavoritesSnapshots(localSnapshot, listOf(remote), nowMs)
        if (!merged.changed) return@synchronized false

        val existingTextBySyncId = HashMap<String, ClipboardCard.Text>()
        val existingTextByBody = HashMap<String, ClipboardCard.Text>()
        for (card in _items.value) {
            if (card !is ClipboardCard.Text) continue
            syncMetaById[card.item.id]?.let { existingTextBySyncId[it.syncId] = card }
            existingTextByBody.putIfAbsent(card.item.text, card)
        }
        val liveBySyncId = merged.snapshot.liveItems.associateBy { it.syncId }
        val nextTextCards = ArrayList<ClipboardCard.Text>(liveBySyncId.size)
        val nextPins = _pinnedKeys.value.toMutableSet()
        // 先移除旧文字项置顶标记，下面按合并后的 pinned 重建；图片置顶原样保留。
        _items.value.filterIsInstance<ClipboardCard.Text>().forEach { nextPins.remove(it.key) }

        val prevMeta = HashMap(syncMetaById)
        val prevTombstones = HashMap(syncTombstones)
        val prevOrderAt = orderUpdatedAt
        val prevOrderBy = orderUpdatedBy

        val nextMeta = HashMap<Long, SyncMeta>()
        val reservedIds = HashSet<Long>()
        val orderedIds = merged.snapshot.order.filter { it in liveBySyncId } +
            liveBySyncId.keys.filter { it !in merged.snapshot.order }

        for (syncId in orderedIds) {
            val entry = liveBySyncId[syncId] ?: continue
            val existing = existingTextBySyncId[syncId] ?: existingTextByBody[entry.text]
            val id = if (existing != null && reservedIds.add(existing.item.id)) {
                existing.item.id
            } else {
                var candidate = allocateIdLocked()
                while (!reservedIds.add(candidate)) candidate = allocateIdLocked()
                candidate
            }
            val card = ClipboardCard.Text(
                ClipboardItem(
                    id = id,
                    text = entry.text,
                    code = entry.code,
                    isPinned = false,
                    timestamp = if (entry.timestamp > 0L) entry.timestamp else entry.updatedAt.coerceAtLeast(nowMs),
                    sensitive = false,
                    title = normalizeFavoriteTitle(entry.title),
                ),
            )
            nextTextCards.add(card)
            nextMeta[id] = SyncMeta(entry.syncId, entry.updatedAt, entry.updatedBy)
            if (entry.pinned) nextPins.add(card.key)
        }

        // 图片常用语不参与文字同步，保持原位置留在文字列表后。
        val existingImages = _items.value.filterIsInstance<ClipboardCard.Image>()
        val nextList = ArrayList<ClipboardCard>(nextTextCards.size + existingImages.size)
        nextList.addAll(nextTextCards)
        nextList.addAll(existingImages)

        syncMetaById.clear()
        syncMetaById.putAll(nextMeta)
        syncTombstones.clear()
        merged.snapshot.items.filter { it.deleted }.forEach { syncTombstones[it.syncId] = it }
        orderUpdatedAt = merged.snapshot.orderUpdatedAt
        orderUpdatedBy = merged.snapshot.orderUpdatedBy

        val committed = persistAndPublishLocked(nextList, nextPins)
        if (!committed) {
            syncMetaById.clear()
            syncMetaById.putAll(prevMeta)
            syncTombstones.clear()
            syncTombstones.putAll(prevTombstones)
            orderUpdatedAt = prevOrderAt
            orderUpdatedBy = prevOrderBy
        }
        committed
    }

    private fun notifyLocalChanged() {
        onLocalTextFavoritesChanged?.invoke()
    }

    @Volatile
    private var searchInFavorites: Boolean = false

    /** 上屏文本 -> 匹配到的常用语触发项（内存不可变哈希表，仅在收藏/置顶变更时重建，上屏零 IO/零 IPC）。 */
    @Volatile
    private var triggerIndex: Map<String, List<FavoriteTriggerMatch>> = emptyMap()

    /** 按正文缓存拼音首字母与九键码检索键；随正文更新/删除自动失效，避免每次搜索重算。 */
    private val searchKeyCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>()

    init {
        load()
    }

    /** 无锁读取不可变 StateFlow 快照，避免主线程卡片渲染期被后台磁盘 commit 锁阻塞。 */
    fun isFavorited(card: ClipboardCard): Boolean {
        val snapshot = _items.value
        return when (card) {
            is ClipboardCard.Text -> snapshot.any { it is ClipboardCard.Text && it.item.text == card.item.text }
            is ClipboardCard.Image -> snapshot.any { it is ClipboardCard.Image && sameFavoriteImage(it.item, card.item) }
        }
    }

    /** 无锁导出当前文字常用语（按固定优先、界面显示顺序排列），供手动导出使用。 */
    fun exportTextFavorites(): List<ExportedFavorite> {
        val pinned = _pinnedKeys.value
        val texts = _items.value.filterIsInstance<ClipboardCard.Text>()
        val ordered = texts.sortedByDescending { it.key in pinned }
        return ordered.map { card ->
            ExportedFavorite(
                text = card.item.text,
                code = card.item.code,
                pinned = card.key in pinned,
                timestamp = card.item.timestamp,
                title = card.item.title,
            )
        }
    }

    /** 批量导入文字常用语（单次事务落盘）：已有相同文本不重复添加，仅按需补齐缺失编码与固定状态。返回 (added, existing)。 */
    suspend fun importTextFavorites(clips: List<ImportedClip>): Pair<Int, Int> = withContext(ioDispatcher) {
        if (clips.isEmpty()) return@withContext 0 to 0
        synchronized(lock) {
            val current = _items.value.toMutableList()
            val nextPins = _pinnedKeys.value.toMutableSet()
            var added = 0
            var existing = 0
            var changed = false
            val now = System.currentTimeMillis()
            val devId = currentDeviceId()
            for (clip in clips) {
                if (clip.text.isEmpty()) continue
                val trimmedCode = clip.code.trim()
                val trimmedTitle = normalizeFavoriteTitle(clip.title)
                val idx = current.indexOfFirst { it is ClipboardCard.Text && it.item.text == clip.text }
                if (idx >= 0) {
                    existing++
                    val old = current[idx] as ClipboardCard.Text
                    val fillCode = old.item.code.isEmpty() && trimmedCode.isNotEmpty()
                    val fillTitle = old.item.title.isEmpty() && trimmedTitle.isNotEmpty()
                    val addPin = clip.pinned && nextPins.add(old.key)
                    if (fillCode || fillTitle || addPin) {
                        val (meta, _) = ensureSyncMetaLocked(old.item)
                        syncMetaById[old.item.id] = meta.copy(updatedAt = now, updatedBy = devId)
                        if (fillCode || fillTitle) {
                            current[idx] = ClipboardCard.Text(
                                old.item.copy(
                                    code = if (fillCode) trimmedCode else old.item.code,
                                    title = if (fillTitle) trimmedTitle else old.item.title,
                                ),
                            )
                        }
                        changed = true
                    }
                } else {
                    val id = allocateIdLocked()
                    val ts = if (clip.timestamp > 0L) clip.timestamp else now
                    val card = ClipboardCard.Text(
                        ClipboardItem(
                            id = id,
                            text = clip.text,
                            code = trimmedCode,
                            isPinned = false,
                            timestamp = ts,
                            sensitive = false,
                            title = trimmedTitle,
                        ),
                    )
                    syncMetaById[id] = SyncMeta(UUID.randomUUID().toString(), now, devId)
                    current.add(card)
                    if (clip.pinned) nextPins.add(card.key)
                    added++
                    changed = true
                }
            }
            if (changed) {
                orderUpdatedAt = now
                orderUpdatedBy = devId
                if (!persistAndPublishLocked(current, nextPins)) {
                    error("写入常用语失败")
                }
                notifyLocalChanged()
            }
            added to existing
        }
    }

    fun addCard(card: ClipboardCard): Boolean = when (card) {
        is ClipboardCard.Text -> if (card.item.sensitive) false else addText(card.item.text, card.item.code, card.item.title)
        is ClipboardCard.Image -> addImage(card.item)
    }

    fun addText(text: String, code: String = "", title: String = ""): Boolean =
        addTextLocked(text, code, title) == ClipboardDraftSaveResult.SAVED

    /** 在 IO 单写者线程串行持久化新增常用语，单批 commit 成功后才发布新快照，失败返回 FAILED 且不污染内存。 */
    suspend fun addTextDraft(text: String, code: String = "", title: String = ""): ClipboardDraftSaveResult =
        withContext(ioDispatcher) { addTextLocked(text, code, title) }

    private fun addTextLocked(text: String, code: String = "", title: String = ""): ClipboardDraftSaveResult {
        if (text.isEmpty()) return ClipboardDraftSaveResult.EMPTY_TEXT
        val trimmedCode = code.trim()
        val trimmedTitle = normalizeFavoriteTitle(title)
        val now = System.currentTimeMillis()
        val devId = currentDeviceId()
        return synchronized(lock) {
            val current = _items.value.toMutableList()
            val existingIndex = current.indexOfFirst { it is ClipboardCard.Text && it.item.text == text }
            if (existingIndex >= 0) {
                val old = current[existingIndex] as ClipboardCard.Text
                val (meta, _) = ensureSyncMetaLocked(old.item)
                syncMetaById[old.item.id] = meta.copy(updatedAt = now, updatedBy = devId)
                val updated = ClipboardCard.Text(
                    old.item.copy(
                        code = trimmedCode.ifEmpty { old.item.code },
                        title = trimmedTitle.ifEmpty { old.item.title },
                        isPinned = false,
                        timestamp = now,
                        sensitive = false,
                    )
                )
                current.removeAt(existingIndex)
                current.add(0, updated)
            } else {
                val id = allocateIdLocked()
                syncMetaById[id] = SyncMeta(UUID.randomUUID().toString(), now, devId)
                current.add(
                    0,
                    ClipboardCard.Text(
                        ClipboardItem(
                            id = id,
                            text = text,
                            code = trimmedCode,
                            isPinned = false,
                            timestamp = now,
                            sensitive = false,
                            title = trimmedTitle,
                        )
                    )
                )
            }
            orderUpdatedAt = now
            orderUpdatedBy = devId
            if (persistAndPublishLocked(current, _pinnedKeys.value)) {
                notifyLocalChanged()
                ClipboardDraftSaveResult.SAVED
            } else ClipboardDraftSaveResult.FAILED
        }
    }

    fun updateText(id: Long, newText: String, newCode: String? = null, newTitle: String? = null): Boolean =
        updateTextLocked(id, newText, newCode, newTitle) == ClipboardDraftSaveResult.SAVED

    /** 在 IO 单写者线程串行持久化编辑常用语，条目与置顶集合一次编码同批 commit 后发布快照。 */
    suspend fun updateTextDraft(id: Long, newText: String, newCode: String? = null, newTitle: String? = null): ClipboardDraftSaveResult =
        withContext(ioDispatcher) { updateTextLocked(id, newText, newCode, newTitle) }

    private fun updateTextLocked(id: Long, newText: String, newCode: String? = null, newTitle: String? = null): ClipboardDraftSaveResult {
        if (newText.isEmpty()) return ClipboardDraftSaveResult.EMPTY_TEXT
        val now = System.currentTimeMillis()
        val devId = currentDeviceId()
        return synchronized(lock) {
            val current = _items.value.toMutableList()
            val index = current.indexOfFirst { it is ClipboardCard.Text && it.item.id == id }
            if (index < 0) return@synchronized ClipboardDraftSaveResult.MISSING_ITEM
            val old = current[index] as ClipboardCard.Text
            val duplicateTitle = current.withIndex().firstNotNullOfOrNull { (i, entry) ->
                if (i != index && entry is ClipboardCard.Text && entry.item.text == newText) {
                    entry.item.title.takeIf { it.isNotEmpty() }
                } else null
            }
            val resolvedTitle = (newTitle?.let(::normalizeFavoriteTitle) ?: old.item.title)
                .ifEmpty { duplicateTitle.orEmpty() }
            val updated = ClipboardCard.Text(
                old.item.copy(
                    text = newText,
                    code = newCode?.trim() ?: old.item.code,
                    title = resolvedTitle,
                    isPinned = false,
                    timestamp = now,
                    sensitive = false,
                )
            )
            current[index] = updated
            // 若编辑成另一条已收藏文本，合并保留一条（被合并记录如已固定，保留固定，并为被合并记录写墓碑）。
            val duplicateCards = current.withIndex().filter { (i, entry) ->
                i != index && entry is ClipboardCard.Text && entry.item.text == newText
            }.map { it.value as ClipboardCard.Text }
            val duplicatePinned = duplicateCards.any { it.key in _pinnedKeys.value }
            val deduplicated = current.filterIndexed { i, entry ->
                i == index || entry !is ClipboardCard.Text || entry.item.text != newText
            }
            val (meta, _) = ensureSyncMetaLocked(old.item)
            syncMetaById[id] = meta.copy(updatedAt = now, updatedBy = devId)
            duplicateCards.forEach { dup -> recordTombstoneLocked(dup.item, now, devId) }
            val nextPins = if (duplicatePinned) _pinnedKeys.value + updated.key else _pinnedKeys.value
            if (persistAndPublishLocked(deduplicated, nextPins)) {
                notifyLocalChanged()
                ClipboardDraftSaveResult.SAVED
            } else ClipboardDraftSaveResult.FAILED
        }
    }

    fun addImage(image: ClipboardImage): Boolean {
        val now = System.currentTimeMillis()
        val storedUri = copyLocalImageIfOwned(image.uri) ?: image.uri
        val favoriteImage = image.copy(uri = storedUri, timestamp = now)
        return synchronized(lock) {
            val current = _items.value.toMutableList()
            val existingIndex = current.indexOfFirst {
                it is ClipboardCard.Image && sameFavoriteImage(it.item, favoriteImage)
            }
            val existingKey = if (existingIndex >= 0) current[existingIndex].key else null
            val wasPinned = existingKey != null && existingKey in _pinnedKeys.value
            val card = ClipboardCard.Image(favoriteImage)
            if (existingIndex >= 0) {
                current.removeAt(existingIndex)
            }
            current.add(0, card)
            val nextPins = if (wasPinned && existingKey != card.key) {
                _pinnedKeys.value - existingKey + card.key
            } else {
                _pinnedKeys.value
            }
            val committed = persistAndPublishLocked(current, nextPins)
            if (!committed && storedUri != image.uri) {
                deleteOwnedFavoriteFile(storedUri)
            }
            committed
        }
    }

    fun setPinnedKeys(updated: Set<String>) {
        synchronized(lock) {
            val validKeys = _items.value.mapTo(mutableSetOf()) { it.key }
            val filtered = updated.intersect(validKeys)
            val prevPins = _pinnedKeys.value
            val changedKeys = (prevPins - filtered) + (filtered - prevPins)
            var textChanged = false
            if (changedKeys.isNotEmpty()) {
                val now = System.currentTimeMillis()
                val devId = currentDeviceId()
                _items.value.filterIsInstance<ClipboardCard.Text>().forEach { card ->
                    if (card.key in changedKeys) {
                        val (meta, _) = ensureSyncMetaLocked(card.item)
                        syncMetaById[card.item.id] = meta.copy(updatedAt = now, updatedBy = devId)
                        textChanged = true
                    }
                }
            }
            if (textChanged) {
                if (persistAndPublishLocked(_items.value, filtered)) notifyLocalChanged()
            } else if (prefs.edit().putStringSet(KEY_PINNED, filtered).commit()) {
                _pinnedKeys.value = filtered
                triggerIndex = buildFavoriteTriggerIndex(_items.value, filtered)
            }
        }
    }

    /** 供主线程 UI 点击事件调用，在 IO 单写者锁内执行，避免主线程序列化全量 JSON 与文件复制。 */
    fun addCardAsync(card: ClipboardCard) {
        ioScope.launch { addCard(card) }
    }

    fun setPinnedKeysAsync(updated: Set<String>) {
        ioScope.launch { setPinnedKeys(updated) }
    }

    /** 单条常用语增量固定/取消固定：在单写者锁内基于最新 _pinnedKeys 计算，避免连点两次时旧快照互盖。 */
    fun togglePinnedKeyAsync(key: String) {
        ioScope.launch {
            synchronized(lock) {
                val validKeys = _items.value.mapTo(mutableSetOf()) { it.key }
                if (key !in validKeys) return@synchronized
                val current = _pinnedKeys.value.intersect(validKeys)
                val next = if (key in current) current - key else current + key
                val textCard = _items.value.firstOrNull { it.key == key } as? ClipboardCard.Text
                if (textCard != null) {
                    val (meta, _) = ensureSyncMetaLocked(textCard.item)
                    syncMetaById[textCard.item.id] = meta.copy(updatedAt = System.currentTimeMillis(), updatedBy = currentDeviceId())
                    if (persistAndPublishLocked(_items.value, next)) notifyLocalChanged()
                } else if (prefs.edit().putStringSet(KEY_PINNED, next).commit()) {
                    _pinnedKeys.value = next
                    triggerIndex = buildFavoriteTriggerIndex(_items.value, next)
                }
            }
        }
    }

    fun reorderAsync(orderedKeys: List<String>) {
        ioScope.launch { reorder(orderedKeys) }
    }

    fun removeMatchingAsync(card: ClipboardCard) {
        ioScope.launch { removeMatching(card) }
    }

    fun removeCardsAsync(cards: List<ClipboardCard>) {
        ioScope.launch { removeCards(cards) }
    }

    /** 按用户拖动结果持久化常用语显示顺序；仅调整传入集合的相对槽位，未参与排序的条目保持原位。 */
    fun reorder(orderedKeys: List<String>) {
        if (orderedKeys.size < 2) return
        synchronized(lock) {
            val current = _items.value
            val byKey = current.associateBy { it.key }
            val orderedPresent = orderedKeys.distinct().mapNotNull { byKey[it] }
            if (orderedPresent.size < 2) return
            val movedKeys = orderedPresent.mapTo(hashSetOf()) { it.key }
            val iterator = orderedPresent.iterator()
            val updated = current.map { card -> if (card.key in movedKeys) iterator.next() else card }
            if (updated != current) {
                orderUpdatedAt = System.currentTimeMillis()
                orderUpdatedBy = currentDeviceId()
                if (persistAndPublishLocked(updated, _pinnedKeys.value)) notifyLocalChanged()
            }
        }
    }

    fun removeMatching(card: ClipboardCard) {
        synchronized(lock) {
            val current = _items.value
            val remaining = current.filterNot {
                when {
                    card is ClipboardCard.Text && it is ClipboardCard.Text -> it.item.text == card.item.text
                    card is ClipboardCard.Image && it is ClipboardCard.Image -> sameFavoriteImage(it.item, card.item)
                    else -> false
                }
            }
            val removed = current.filter { it !in remaining }
            if (removed.isNotEmpty()) {
                val now = System.currentTimeMillis()
                val devId = currentDeviceId()
                val removedTexts = removed.filterIsInstance<ClipboardCard.Text>()
                removedTexts.forEach { recordTombstoneLocked(it.item, now, devId) }
                if (persistAndPublishLocked(remaining, _pinnedKeys.value)) {
                    removed.filterIsInstance<ClipboardCard.Image>().forEach {
                        deleteOwnedFavoriteFile(it.item.uri)
                    }
                    if (removedTexts.isNotEmpty()) notifyLocalChanged()
                }
            }
        }
    }

    fun removeCards(cards: List<ClipboardCard>) {
        if (cards.isEmpty()) return
        val keys = cards.mapTo(mutableSetOf()) { it.key }
        synchronized(lock) {
            val current = _items.value
            val remaining = current.filterNot { it.key in keys }
            val removed = current.filter { it.key in keys }
            if (removed.isNotEmpty()) {
                val now = System.currentTimeMillis()
                val devId = currentDeviceId()
                val removedTexts = removed.filterIsInstance<ClipboardCard.Text>()
                removedTexts.forEach { recordTombstoneLocked(it.item, now, devId) }
                if (persistAndPublishLocked(remaining, _pinnedKeys.value)) {
                    removed.filterIsInstance<ClipboardCard.Image>().forEach {
                        deleteOwnedFavoriteFile(it.item.uri)
                    }
                    if (removedTexts.isNotEmpty()) notifyLocalChanged()
                }
            }
        }
    }

    /** 上屏后快速查询标题或触发编码命中的文字常用语（无匹配或无索引时零分配直接返回）。 */
    fun matchCommitted(committedText: String): List<FavoriteTriggerMatch> =
        matchFavoriteTrigger(triggerIndex, committedText)

    fun setSearchInFavorites(active: Boolean) {
        searchInFavorites = active
    }

    fun isSearchInFavorites(): Boolean = searchInFavorites

    private fun searchSource(item: ClipboardItem): String =
        if (item.title.isEmpty()) item.text else "${item.title}\n${item.text}"

    private fun cachedSearchKey(item: ClipboardItem): Pair<String, String> =
        searchKeyCache.computeIfAbsent(searchSource(item)) { source ->
            val key = ClipboardSearch.key(source, AndroidPinyinInitials::initialOf)
            key to ClipboardSearch.t9Digits(key)
        }

    private fun pruneSearchKeyCache(list: List<ClipboardCard>) {
        val activeKeys = list.mapNotNullTo(hashSetOf()) { (it as? ClipboardCard.Text)?.item?.let(::searchSource) }
        searchKeyCache.keys.retainAll(activeKeys)
    }

    /**
     * 按正常剪贴板一致的口径搜索收藏内容（标题、原文、拼音首字母、T9 数字、编码或图片标签）。
     */
    @Volatile internal var lastSearchCache: Pair<String, List<ClipboardCard>>? = null

    fun search(query: ClipboardLiveQuery): List<ClipboardCard> {
        val current = _items.value
        if (query.isBlank) return current
        val textPart = query.text.trim()
        val composingPart = ClipboardSearch.composingInitials(query.composing, AndroidPinyinInitials::initialOf)
        val combinedKey = (ClipboardSearch.key(query.text, AndroidPinyinInitials::initialOf)
            .takeIf { it != ClipboardSearch.EMPTY_KEY }.orEmpty() + composingPart).trim()
        val display = query.display
        val t9Key = if (query.t9) ClipboardSearch.t9Digits(combinedKey) else ""
        val found = current.filter { card ->
            when (card) {
                is ClipboardCard.Text -> {
                    val text = card.item.text
                    val title = card.item.title
                    if (display.isNotEmpty() && (title.contains(display, ignoreCase = true) ||
                            text.contains(display, ignoreCase = true) ||
                            card.item.code.contains(display, ignoreCase = true))) return@filter true
                    if (textPart.isNotEmpty() && (title.contains(textPart, ignoreCase = true) ||
                            text.contains(textPart, ignoreCase = true))) return@filter true
                    val (recordKey, recordT9) = cachedSearchKey(card.item)
                    (combinedKey.isNotEmpty() && recordKey.contains(combinedKey, ignoreCase = true)) ||
                        (t9Key.isNotEmpty() && recordT9.contains(t9Key))
                }
                is ClipboardCard.Image -> display.isNotEmpty() && card.item.label.contains(display, ignoreCase = true)
            }
        }
        if (query.composing.isBlank() && textPart.isNotEmpty()) {
            lastSearchCache = textPart to found
        }
        return found
    }

    private fun allocateIdLocked(): Long {
        var candidate = -nextId.getAndIncrement()
        val used = _items.value.mapNotNullTo(mutableSetOf()) { (it as? ClipboardCard.Text)?.item?.id }
        while (candidate in used || candidate >= 0L) {
            candidate = -nextId.getAndIncrement()
        }
        return candidate
    }

    private fun sameFavoriteImage(a: ClipboardImage, b: ClipboardImage): Boolean {
        if (a.uri == b.uri) return true
        if (!a.sha256.isNullOrBlank() && a.sha256 == b.sha256) return true
        if (!a.source.isNullOrBlank() && (a.source == b.source || a.source == b.uri)) return true
        if (!b.source.isNullOrBlank() && b.source == a.uri) return true
        return false
    }

    private fun copyLocalImageIfOwned(uriString: String): String? {
        val dir = File(context.filesDir, FAVORITE_IMAGES_DIR).apply { mkdirs() }
        val ownProviderPrefix = "content://${context.packageName}.fileprovider/clipboard_images/"
        val legacyProviderPrefix = "content://${context.packageName}.fileprovider/files/clipboard_images/"
        val sourceFile = when {
            uriString.startsWith("file://") ->
                runCatching { File(android.net.Uri.parse(uriString).path ?: return null) }.getOrNull()
            uriString.startsWith(ownProviderPrefix) || uriString.startsWith(legacyProviderPrefix) -> {
                val name = android.net.Uri.parse(uriString).lastPathSegment ?: return null
                File(File(context.filesDir, "clipboard_images"), name).takeIf { it.isFile }
                    ?: File(File(context.cacheDir, "clipboard_images"), name)
            }
            else -> null
        }
        if (sourceFile != null) {
            if (!sourceFile.isFile || sourceFile.length() <= 0L) return null
            if (sourceFile.parentFile?.canonicalPath == dir.canonicalPath) return uriString
            val ext = sourceFile.extension.takeIf { it.isNotBlank() }?.let { ".$it" } ?: ".jpg"
            val dest = File(dir, "fav_${System.currentTimeMillis()}_${sourceFile.name.hashCode().toUInt()}$ext")
            return runCatching {
                sourceFile.copyTo(dest, overwrite = true)
                android.net.Uri.fromFile(dest).toString()
            }.getOrNull()
        }
        if (uriString.startsWith("content://")) {
            val parsed = runCatching { android.net.Uri.parse(uriString) }.getOrNull() ?: return null
            val mime = runCatching { context.contentResolver.getType(parsed) }.getOrNull()
            val ext = when (mime) {
                "image/png" -> ".png"
                "image/webp" -> ".webp"
                "image/gif" -> ".gif"
                "image/heic" -> ".heic"
                "image/avif" -> ".avif"
                else -> ".jpg"
            }
            val dest = File(dir, "fav_${System.currentTimeMillis()}_${uriString.hashCode().toUInt()}$ext")
            return runCatching {
                val copied = context.contentResolver.openInputStream(parsed)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } ?: 0L
                if (copied > 0L) android.net.Uri.fromFile(dest).toString()
                else {
                    dest.delete()
                    null
                }
            }.onFailure { dest.delete() }.getOrNull()
        }
        return null
    }

    private fun isLocalImageMissing(uriString: String): Boolean {
        val parsed = runCatching { android.net.Uri.parse(uriString) }.getOrNull() ?: return true
        val ownProviderPrefix = "content://${context.packageName}.fileprovider/clipboard_images/"
        val legacyProviderPrefix = "content://${context.packageName}.fileprovider/files/clipboard_images/"
        return when {
            uriString.startsWith("file://") -> {
                val file = parsed.path?.let(::File) ?: return true
                !file.isFile || file.length() <= 0L
            }
            uriString.startsWith(ownProviderPrefix) || uriString.startsWith(legacyProviderPrefix) -> {
                val name = parsed.lastPathSegment ?: return true
                val primary = File(File(context.filesDir, "clipboard_images"), name)
                val legacy = File(File(context.cacheDir, "clipboard_images"), name)
                !(primary.isFile && primary.length() > 0L) && !(legacy.isFile && legacy.length() > 0L)
            }
            else -> false
        }
    }

    /** 常用语/收藏图片解码失败时核实是否已失效，失效则从列表移除避免显示空白卡片。 */
    fun pruneUnavailable(uriString: String) {
        if (uriString.isBlank()) return
        val missing = isLocalImageMissing(uriString) || (uriString.startsWith("content://") && runCatching {
            val parsed = android.net.Uri.parse(uriString)
            context.contentResolver.openAssetFileDescriptor(parsed, "r")?.use { it.length == 0L } ?: true
        }.getOrDefault(true))
        if (!missing) return
        synchronized(lock) {
            val current = _items.value
            val remaining = current.filterNot { it is ClipboardCard.Image && it.item.uri == uriString }
            if (remaining.size != current.size) {
                persistAndPublishLocked(remaining, _pinnedKeys.value)
            }
        }
    }

    fun reload() {
        synchronized(lock) {
            load()
        }
    }

    private fun deleteOwnedFavoriteFile(uriString: String) {
        if (!uriString.startsWith("file://")) return
        val file = runCatching { File(android.net.Uri.parse(uriString).path ?: return) }.getOrNull() ?: return
        val dir = File(context.filesDir, FAVORITE_IMAGES_DIR)
        if (runCatching { file.parentFile?.canonicalPath == dir.canonicalPath }.getOrDefault(false)) {
            runCatching { file.delete() }
        }
    }

    private fun load() {
        syncMetaById.clear()
        syncTombstones.clear()
        orderUpdatedAt = prefs.getLong(KEY_ORDER_UPDATED_AT, 0L).coerceAtLeast(0L)
        orderUpdatedBy = prefs.getString(KEY_ORDER_UPDATED_BY, "").orEmpty()
        prefs.getString(KEY_TOMBSTONES, null)?.takeIf { it.isNotEmpty() }?.let { rawTombstones ->
            runCatching {
                val arr = JSONArray(rawTombstones)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    SyncedFavoriteEntry.fromJson(obj)?.takeIf { it.deleted }?.let { entry ->
                        syncTombstones[entry.syncId] = entry
                    }
                }
            }
        }
        val raw = prefs.getString(KEY_ITEMS, null)
        val parsed = if (raw.isNullOrEmpty()) emptyList() else runCatching {
            val array = JSONArray(raw)
            buildList {
                var maxAbsId = 0L
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val type = obj.optString("type")
                    val timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                    when (type) {
                        TYPE_TEXT -> {
                            val rawId = obj.optLong("id", 0L)
                            val id = if (rawId < 0L) rawId else -(i + 1L)
                            maxAbsId = maxOf(maxAbsId, -id)
                            val text = obj.optString("text", "")
                            if (text.isNotEmpty()) {
                                val syncId = obj.optString("syncId", "").trim()
                                if (syncId.isNotEmpty()) {
                                    syncMetaById[id] = SyncMeta(
                                        syncId = syncId,
                                        updatedAt = obj.optLong("updatedAt", timestamp).coerceAtLeast(0L),
                                        updatedBy = obj.optString("updatedBy", ""),
                                    )
                                }
                                add(
                                    ClipboardCard.Text(
                                        ClipboardItem(
                                            id = id,
                                            text = text,
                                            code = obj.optString("code", ""),
                                            isPinned = false,
                                            timestamp = timestamp,
                                            sensitive = false,
                                            title = normalizeFavoriteTitle(obj.optString("title", "")),
                                        )
                                    )
                                )
                            }
                        }
                        TYPE_IMAGE -> {
                            val rawUri = obj.optString("uri", "")
                            val uri = normalizeRestoredImageUri(rawUri)
                            if (uri.isNotEmpty() && !isLocalImageMissing(uri)) {
                                add(
                                    ClipboardCard.Image(
                                        ClipboardImage(
                                            uri = uri,
                                            mimeType = obj.optString("mimeType", "image/*"),
                                            timestamp = timestamp,
                                            label = obj.optString("label", "图片"),
                                            source = obj.optString("source", "").takeIf { it.isNotEmpty() },
                                            sha256 = obj.optString("sha256", "").takeIf { it.isNotEmpty() },
                                        )
                                    )
                                )
                            }
                        }
                    }
                }
                nextId.set(maxAbsId + 1L)
            }
        }.getOrDefault(emptyList())
        _items.value = parsed
        pruneSearchKeyCache(parsed)
        val validKeys = parsed.mapTo(mutableSetOf()) { it.key }
        val loadedPins = prefs.getStringSet(KEY_PINNED, emptySet()).orEmpty().intersect(validKeys)
        _pinnedKeys.value = loadedPins
        triggerIndex = buildFavoriteTriggerIndex(parsed, loadedPins)
        val seedItems = ClipboardOnboardingDefaults.consumeFavoritesSeed(context, parsed.isEmpty())
        if (seedItems.isNotEmpty()) {
            val now = System.currentTimeMillis()
            val seeded = seedItems.mapIndexed { index, text ->
                ClipboardCard.Text(
                    ClipboardItem(
                        id = allocateIdLocked(),
                        text = text,
                        code = "",
                        isPinned = false,
                        timestamp = now - index * 1_000L,
                        sensitive = false,
                    )
                )
            }
            persistAndPublishLocked(seeded, _pinnedKeys.value)
        }
    }

    private fun normalizeRestoredImageUri(rawUri: String): String {
        if (!rawUri.startsWith("file://")) return rawUri
        val path = runCatching { android.net.Uri.parse(rawUri).path }.getOrNull() ?: return rawUri
        val marker = "/$FAVORITE_IMAGES_DIR/"
        val idx = path.lastIndexOf(marker)
        if (idx < 0) return rawUri
        val name = path.substring(idx + marker.length)
        if (name.isEmpty() || name.contains('/') || name.contains('\\')) return rawUri
        val local = File(File(context.filesDir, FAVORITE_IMAGES_DIR), name)
        return if (local.isFile) android.net.Uri.fromFile(local).toString() else rawUri
    }

    /** 一次编码条目、同步元数据与置顶集合并在同一批 commit 确认落盘后才发布内存快照，消除撕裂。 */
    private fun persistAndPublishLocked(list: List<ClipboardCard>, desiredPins: Set<String>): Boolean {
        val validKeys = list.mapTo(mutableSetOf()) { it.key }
        val filteredPins = desiredPins.intersect(validKeys)
        val encoded = encodeItemsJson(list)
        val tombstoneArr = JSONArray()
        syncTombstones.values.forEach { tombstoneArr.put(it.toJson()) }
        val committed = prefs.edit()
            .putString(KEY_ITEMS, encoded)
            .putStringSet(KEY_PINNED, filteredPins)
            .putString(KEY_TOMBSTONES, tombstoneArr.toString())
            .putLong(KEY_ORDER_UPDATED_AT, orderUpdatedAt)
            .putString(KEY_ORDER_UPDATED_BY, orderUpdatedBy)
            .commit()
        if (!committed) return false
        _items.value = list
        _pinnedKeys.value = filteredPins
        triggerIndex = buildFavoriteTriggerIndex(list, filteredPins)
        pruneSearchKeyCache(list)
        return true
    }

    private fun encodeItemsJson(list: List<ClipboardCard>): String {
        val array = JSONArray()
        list.forEach { card ->
            val obj = JSONObject()
            when (card) {
                is ClipboardCard.Text -> {
                    obj.put("type", TYPE_TEXT)
                    obj.put("id", card.item.id)
                    obj.put("text", card.item.text)
                    obj.put("code", card.item.code)
                    if (card.item.title.isNotEmpty()) obj.put("title", card.item.title)
                    obj.put("timestamp", card.item.timestamp)
                    syncMetaById[card.item.id]?.let { meta ->
                        obj.put("syncId", meta.syncId)
                        obj.put("updatedAt", meta.updatedAt)
                        if (meta.updatedBy.isNotEmpty()) obj.put("updatedBy", meta.updatedBy)
                    }
                }
                is ClipboardCard.Image -> {
                    obj.put("type", TYPE_IMAGE)
                    obj.put("uri", card.item.uri)
                    obj.put("mimeType", card.item.mimeType)
                    obj.put("timestamp", card.item.timestamp)
                    obj.put("label", card.item.label)
                    card.item.source?.let { obj.put("source", it) }
                    card.item.sha256?.let { obj.put("sha256", it) }
                }
            }
            array.put(obj)
        }
        return array.toString()
    }

    companion object {
        private const val PREFS_NAME = "clipboard_favorites"
        private const val KEY_ITEMS = "items_json"
        private const val KEY_PINNED = "pinned_keys"
        private const val KEY_TOMBSTONES = "sync_tombstones_json"
        private const val KEY_ORDER_UPDATED_AT = "sync_order_updated_at"
        private const val KEY_ORDER_UPDATED_BY = "sync_order_updated_by"
        private const val TYPE_TEXT = "text"
        private const val TYPE_IMAGE = "image"
        private const val FAVORITE_IMAGES_DIR = "clipboard_favorites"

        @Volatile
        private var instance: ClipboardFavoriteStore? = null

        fun getInstance(context: Context): ClipboardFavoriteStore =
            instance ?: synchronized(this) {
                instance ?: ClipboardFavoriteStore(context.applicationContext).also { instance = it }
            }
    }
}

data class FavoriteTriggerMatch(
    val id: Long,
    val label: String,
    val text: String,
    val matchedToken: String,
    val isCode: Boolean,
)

/**
 * 为带标题或触发编码的文字常用语构建 O(1) 触发索引（置顶项排前）。
 * - 标题按原文精确匹配，避免常见拼音误触发；
 * - 触发编码按小写索引、忽略大小写匹配；
 * - 正文与触发词相同时跳过，避免无效自替换。
 */
internal fun buildFavoriteTriggerIndex(
    items: List<ClipboardCard>,
    pinnedKeys: Set<String>,
): Map<String, List<FavoriteTriggerMatch>> {
    val ordered = items.filterIsInstance<ClipboardCard.Text>()
        .filter { !it.item.sensitive && it.item.text.isNotEmpty() }
        .sortedByDescending { it.key in pinnedKeys }
    if (ordered.isEmpty()) return emptyMap()
    val map = LinkedHashMap<String, MutableList<FavoriteTriggerMatch>>()
    fun addEntry(key: String, match: FavoriteTriggerMatch) {
        val list = map.getOrPut(key) { ArrayList(2) }
        if (list.none { it.id == match.id }) list.add(match)
    }
    for (card in ordered) {
        val item = card.item
        val title = item.title.trim()
        val code = item.code.trim()
        if (title.isNotEmpty() && item.text != title) {
            addEntry(title, FavoriteTriggerMatch(item.id, title, item.text, title, isCode = false))
        }
        if (code.isNotEmpty() && !item.text.equals(code, ignoreCase = true)) {
            val lowerCode = code.lowercase(java.util.Locale.ROOT)
            addEntry(
                lowerCode,
                FavoriteTriggerMatch(
                    id = item.id,
                    label = title.ifEmpty { code },
                    text = item.text,
                    matchedToken = code,
                    isCode = true,
                ),
            )
        }
    }
    return map
}

internal fun matchFavoriteTrigger(
    index: Map<String, List<FavoriteTriggerMatch>>,
    committedText: String,
): List<FavoriteTriggerMatch> {
    if (index.isEmpty() || committedText.isEmpty()) return emptyList()
    val exact = index[committedText]
    val lower = committedText.lowercase(java.util.Locale.ROOT)
    val candidates = if (exact != null || lower == committedText) exact else index[lower]
    if (candidates == null) return emptyList()
    return candidates.mapNotNull { hit ->
        val ok = if (hit.isCode) committedText.equals(hit.matchedToken, ignoreCase = true)
        else committedText == hit.matchedToken
        if (!ok || hit.text == committedText) null
        else if (hit.matchedToken == committedText) hit
        else hit.copy(matchedToken = committedText)
    }
}
