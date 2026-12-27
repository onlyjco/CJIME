package com.kingzcheung.xime.clipboard.sync

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    val hostedDevice: HostedDevice?,
)

internal fun formatSyncTime(timestampMs: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestampMs))

internal fun formatSyncEventLabel(event: PeerSyncEvent): String =
    "${formatSyncTime(event.timestampMs)} ${if (event.incoming) "收到" else "已发"}"

/**
 * 将「我保存并推送的设备」（[saved]）与「允许连入本机的授权」（[hosted]）按稳定 ID 去重合并，
 * 避免同一台手机或平板在界面上出现两次，并准确标出双向直推 / 仅本机推送 / 仅对方连入 / 旧版轮询。
 */
internal fun mergeLanSyncPeerRows(
    saved: List<WindowsPeer>,
    hosted: List<HostedDevice>,
    reachable: Map<String, Boolean>,
    pushReady: Map<String, Boolean>,
    lastErrors: Map<String, String>,
    syncEvents: Map<String, PeerSyncEvent>,
    syncEnabled: Boolean,
): List<LanSyncPeerRow> {
    val matchedHostedIds = HashSet<String>()
    val rows = ArrayList<LanSyncPeerRow>(saved.size + hosted.size)

    for (peer in saved) {
        val pairedHost = hosted.firstOrNull { h ->
            h.clientId == peer.id ||
                (peer.clientId.isNotEmpty() && h.clientId == peer.clientId) ||
                h.deviceId == peer.id
        }
        if (pairedHost != null) matchedHostedIds.add(pairedHost.deviceId)
        val online = reachable[peer.id]
        val pushesBack = pushReady[peer.id]
        val direction = when {
            pushesBack == false -> "旧版轮询"
            pushesBack == true || pairedHost != null -> "双向直推"
            else -> "本机推送"
        }
        val event = syncEvents[peer.id]
            ?: pairedHost?.let { syncEvents[it.clientId] ?: syncEvents[it.deviceId] }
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
            hostedDevice = pairedHost,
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
            hostedDevice = device,
        )
    }
    return rows
}
