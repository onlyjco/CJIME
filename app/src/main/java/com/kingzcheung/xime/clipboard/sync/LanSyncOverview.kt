package com.kingzcheung.xime.clipboard.sync

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 对端反向推送能力诊断状态（避免把「对方未开接收」「注册失败」等全误报成「旧版轮询」）。 */
enum class PeerPushState {
    UNKNOWN,
    BIDIRECTIONAL,
    PEER_PUSH_OFF,
    REGISTER_FAILED,
    PEER_PUSH_FAILED,
    LEGACY_POLL,
}

/** 单台设备最近一次成功同步的方向与时间。 */
data class PeerSyncEvent(
    val peerName: String,
    val incoming: Boolean,
    val timestampMs: Long,
)

/** 剪贴板同步页合并展示的局域网设备行（合并「本机推送目标」与「允许连入本机的设备」）。 */
data class LanSyncPeerRow(
    val key: String,
    val name: String,
    val online: Boolean?,
    val direction: String,
    val detail: String?,
    val savedPeer: WindowsPeer?,
    val hostedDevices: List<HostedDevice>,
)

internal fun formatSyncTime(timestampMs: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestampMs))

internal fun formatSyncEventLabel(event: PeerSyncEvent): String =
    "${formatSyncTime(event.timestampMs)} ${if (event.incoming) "收到" else "已发"}"

/**
 * 将「我保存并推送的设备」（[saved]）与「允许连入本机的授权」（[hosted]）按稳定 ID 去重合并，
 * 避免同一台手机或平板在界面上出现两次（包含配对授权与反向推送授权两条记录），
 * 并准确标出双向直推 / 未开接收 / 反向注册失败 / 旧版轮询等真实状态。
 */
internal fun mergeLanSyncPeerRows(
    saved: List<WindowsPeer>,
    hosted: List<HostedDevice>,
    reachable: Map<String, Boolean>,
    pushStates: Map<String, PeerPushState>,
    lastErrors: Map<String, String>,
    syncEvents: Map<String, PeerSyncEvent>,
    syncEnabled: Boolean,
): List<LanSyncPeerRow> {
    val matchedHostedIds = HashSet<String>()
    val rows = ArrayList<LanSyncPeerRow>(saved.size + hosted.size)

    for (peer in saved) {
        val pairedHosts = hosted.filter { h ->
            h.clientId == peer.id ||
                (peer.clientId.isNotEmpty() && h.clientId == peer.clientId) ||
                h.deviceId == peer.id
        }
        pairedHosts.forEach { matchedHostedIds.add(it.deviceId) }
        val online = reachable[peer.id]
        val pushState = pushStates[peer.id] ?: PeerPushState.UNKNOWN
        val direction = when (pushState) {
            PeerPushState.BIDIRECTIONAL -> "双向直推"
            PeerPushState.PEER_PUSH_OFF -> "对方未开接收"
            PeerPushState.REGISTER_FAILED -> "反向注册失败"
            PeerPushState.PEER_PUSH_FAILED -> "对方推送失败"
            PeerPushState.LEGACY_POLL -> "旧版轮询"
            PeerPushState.UNKNOWN -> if (pairedHosts.isNotEmpty()) "双向直推" else "本机推送"
        }
        val event = buildList {
            syncEvents[peer.id]?.let(::add)
            pairedHosts.forEach { h ->
                syncEvents[h.clientId]?.let(::add)
                syncEvents[h.deviceId]?.let(::add)
            }
        }.maxByOrNull { it.timestampMs }
        val error = lastErrors[peer.id]?.takeIf { it.isNotBlank() }
        val detail = when {
            !syncEnabled -> "同步已暂停"
            online == false -> error ?: "不在当前 Wi-Fi"
            event != null -> formatSyncEventLabel(event)
            online == null -> "待检查"
            else -> null
        }
        rows += LanSyncPeerRow(
            key = "saved:${peer.id}",
            name = peer.name,
            online = online,
            direction = direction,
            detail = detail,
            savedPeer = peer,
            hostedDevices = pairedHosts,
        )
    }

    for (device in hosted) {
        if (device.deviceId in matchedHostedIds) continue
        val event = syncEvents[device.clientId] ?: syncEvents[device.deviceId]
        val detail = when {
            !syncEnabled -> "同步已暂停"
            event != null -> formatSyncEventLabel(event)
            else -> null
        }
        rows += LanSyncPeerRow(
            key = "host:${device.deviceId}",
            name = device.name,
            online = null,
            direction = "仅对方连入",
            detail = detail,
            savedPeer = null,
            hostedDevices = listOf(device),
        )
    }
    return rows
}
