package com.kingzcheung.xime.clipboard.sync

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import com.kingzcheung.xime.clipboard.ClipboardFavoriteStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/**
 * 文字常用语跨网络同步通道：
 * - 复用 [ClipboardRelayChannel] 的 WebDAV 账号、同步组 ID 与端到端 AES-256-GCM 密钥（不新增第二套配置或开关）；
 * - 仅在本地常用语变动（2.5 秒防抖）、打开键盘且距上次拉取满 [POLL_COOLDOWN_MS]（5 分钟）、或用户点「立即同步常用语」时联网，
 *   远端按 ETag 缓存增量读取，最大限度节省坚果云免费版请求额度；
 * - 图片常用语不上传，继续随整包备份恢复。
 */
object FavoritesSyncChannel {
    private const val TAG = "FavoritesSync"
    private const val UPLOAD_DEBOUNCE_MS = 2_500L
    private const val POLL_COOLDOWN_MS = 5 * 60_000L
    private const val ERROR_BACKOFF_MS = 60_000L
    private const val KEY_VERSIONS = "favorites_versions_json"
    private const val KEY_LAST_DIGEST = "favorites_last_digest"

    private lateinit var appContext: Context
    private lateinit var prefs: SharedPreferences
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Mutex()
    private var sync: FavoritesRelaySync? = null
    private var uploadJob: Job? = null
    private var activeGroup: String = ""
    private var lastPullAt = Long.MIN_VALUE
    private var retryAt = Long.MIN_VALUE
    private var enabled = false

    private val _status = MutableStateFlow("未开启")
    val status = _status.asStateFlow()
    private val _failed = MutableStateFlow(false)
    val failed = _failed.asStateFlow()

    fun initialize(context: Context) {
        if (::prefs.isInitialized) return
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences("clipboard_relay", Context.MODE_PRIVATE)
        val favStore = ClipboardFavoriteStore.getInstance(appContext)
        favStore.localDeviceIdProvider = { ClipboardRelayChannel.localDeviceId(appContext) }
        favStore.onLocalTextFavoritesChanged = { scheduleUpload() }
        refreshConfigState()
    }

    fun reconfigure(context: Context) {
        initialize(context)
        uploadJob?.cancel()
        uploadJob = null
        scope.launch {
            lock.withLock {
                refreshConfigState()
            }
        }
    }

    fun setEnabled(context: Context, on: Boolean) {
        initialize(context)
        enabled = on && ClipboardRelayChannel.relayParams(appContext) != null
        uploadJob?.cancel()
        uploadJob = null
        lastPullAt = Long.MIN_VALUE
        retryAt = Long.MIN_VALUE
        if (!enabled) {
            sync = null
            _failed.value = false
            _status.value = "未开启"
        } else {
            refreshConfigState()
            _status.value = "已随网盘同步开启"
        }
    }

    fun attach(context: Context) {
        initialize(context)
        refreshConfigState()
    }

    fun detach() {
        uploadJob?.cancel()
        uploadJob = null
        sync = null
        enabled = false
    }

    private fun refreshConfigState() {
        val params = ClipboardRelayChannel.relayParams(appContext)
        if (params == null) {
            enabled = false
            sync = null
            activeGroup = ""
            _failed.value = false
            _status.value = "未开启"
            return
        }
        if (activeGroup.isNotEmpty() && activeGroup != params.groupId) {
            prefs.edit().remove(KEY_VERSIONS).remove(KEY_LAST_DIGEST).apply()
            lastPullAt = Long.MIN_VALUE
            retryAt = Long.MIN_VALUE
        }
        activeGroup = params.groupId
        enabled = true
        val store = runCatching {
            WebDavRelayStore(
                root = params.url,
                groupId = params.groupId,
                user = params.user,
                password = params.password,
                subfolder = "favorites",
                maxFileBytes = FavoritesEnvelope.MAX_FILE_BYTES,
            )
        }.getOrNull()
        sync = store?.let {
            FavoritesRelaySync(
                store = it,
                key = params.key,
                groupId = params.groupId,
                deviceId = params.deviceId,
                initialVersions = loadVersions(),
            )
        }
        if (sync == null) {
            _failed.value = true
            _status.value = "常用语同步配置无效"
        } else if (!_failed.value && _status.value == "未开启") {
            _status.value = "已随网盘同步开启"
        }
    }

    /** 键盘打开时按 5 分钟冷却期低频拉取一次远端变化（ETag 没变只耗 1 次 PROPFIND，不下载文件）。 */
    fun pollIfDue() {
        if (!::prefs.isInitialized) return
        if (!enabled) refreshConfigState()
        if (!enabled || sync == null) return
        val now = SystemClock.elapsedRealtime()
        if (retryAt != Long.MIN_VALUE && now < retryAt) return
        if (lastPullAt != Long.MIN_VALUE && now - lastPullAt < POLL_COOLDOWN_MS) return
        scope.launch {
            runCatching { syncInternal(force = false) }
        }
    }

    /** 本地常用语变动后 2.5 秒防抖上传（仅当摘要变化时发 PUT）。 */
    private fun scheduleUpload() {
        if (!::prefs.isInitialized || !enabled) return
        uploadJob?.cancel()
        uploadJob = scope.launch {
            delay(UPLOAD_DEBOUNCE_MS)
            runCatching { uploadIfChanged() }
        }
    }

    /** 用户手动点「立即同步常用语」：忽略冷却期，拉取并合并后如有差异立即上传。 */
    suspend fun syncNow(context: Context): String {
        initialize(context)
        refreshConfigState()
        if (!enabled || sync == null) {
            throw IllegalArgumentException("请先开启「通过网盘同步」并完成网盘连接。")
        }
        return syncInternal(force = true)
    }

    private suspend fun uploadIfChanged() {
        val current = sync ?: return
        if (!enabled) return
        lock.withLock {
            if (sync !== current || !enabled) return@withLock
            val snapshot = ClipboardFavoriteStore.getInstance(appContext).exportSyncSnapshot()
            val digest = snapshot.canonicalDigest()
            if (digest == prefs.getString(KEY_LAST_DIGEST, null)) return@withLock
            try {
                current.upload(snapshot)
                prefs.edit().putString(KEY_LAST_DIGEST, digest).apply()
                retryAt = Long.MIN_VALUE
                _failed.value = false
                _status.value = "常用语已上传（${snapshot.liveItems.size} 条）"
            } catch (e: RelayFailure) {
                Log.w(TAG, "favorites upload failed (HTTP-${e.status})")
                fail(e.message ?: "上传失败")
            } catch (e: IllegalArgumentException) {
                fail(e.message ?: "上传失败")
            }
        }
    }

    private suspend fun syncInternal(force: Boolean): String = lock.withLock {
        val current = sync ?: throw IllegalArgumentException("常用语同步未连接。")
        if (!enabled) throw IllegalArgumentException("常用语同步未开启。")
        val now = SystemClock.elapsedRealtime()
        if (!force) {
            if (retryAt != Long.MIN_VALUE && now < retryAt) return@withLock _status.value
            if (lastPullAt != Long.MIN_VALUE && now - lastPullAt < POLL_COOLDOWN_MS) return@withLock _status.value
        }
        lastPullAt = now
        val favStore = ClipboardFavoriteStore.getInstance(appContext)
        try {
            val localBefore = favStore.exportSyncSnapshot()
            val pull = current.pull(localBefore)
            saveVersions(pull.versions)
            val changedLocally = if (pull.changed) favStore.applyRemoteSyncSnapshot(pull.merged) else false
            val finalSnapshot = if (changedLocally) favStore.exportSyncSnapshot() else localBefore
            val digest = finalSnapshot.canonicalDigest()
            val uploaded = if (digest != prefs.getString(KEY_LAST_DIGEST, null)) {
                current.upload(finalSnapshot)
                prefs.edit().putString(KEY_LAST_DIGEST, digest).apply()
                true
            } else false
            retryAt = Long.MIN_VALUE
            _failed.value = false
            val msg = when {
                changedLocally && uploaded -> "已同步并合并常用语（${finalSnapshot.liveItems.size} 条）"
                changedLocally -> "已拉取最新常用语（${finalSnapshot.liveItems.size} 条）"
                uploaded -> "常用语已上传（${finalSnapshot.liveItems.size} 条）"
                else -> "常用语已是最新（${finalSnapshot.liveItems.size} 条）"
            }
            _status.value = msg
            msg
        } catch (e: RelayFailure) {
            Log.w(TAG, "favorites sync failed (HTTP-${e.status})")
            fail(e.message ?: "同步失败")
            if (force) throw e
            _status.value
        } catch (e: IllegalArgumentException) {
            fail(e.message ?: "同步失败")
            if (force) throw e
            _status.value
        }
    }

    private fun fail(message: String) {
        retryAt = SystemClock.elapsedRealtime() + ERROR_BACKOFF_MS
        _failed.value = true
        _status.value = "常用语同步失败：$message"
    }

    private fun loadVersions(): Map<String, String> {
        val raw = prefs.getString(KEY_VERSIONS, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            obj.keys().asSequence().associateWith { obj.getString(it) }
        }.getOrDefault(emptyMap())
    }

    private fun saveVersions(versions: Map<String, String>) {
        prefs.edit().putString(KEY_VERSIONS, JSONObject(versions).toString()).apply()
    }
}
